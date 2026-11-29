package com.clipstudio.local;

import android.content.Context;
import android.content.ContentValues;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.SpannableString;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.OverlaySettings;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.TextOverlay;
import androidx.media3.transformer.*;
import java.io.*;
import java.util.*;

@UnstableApi
final class ExportEngine {
    interface Listener {
        void progress(String message, int percent);
        void finished(String message);
    }
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Transformer transformer;
    private File output;
    private Listener listener;
    private boolean canceled;
    private final ProgressHolder holder = new ProgressHolder();
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (transformer == null || canceled) return;
            int state = transformer.getProgress(holder);
            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                listener.progress("Exportando… " + holder.progress + "%", holder.progress);
            } else {
                listener.progress("Preparando exportación…", -1);
            }
            handler.postDelayed(this, 300);
        }
    };

    ExportEngine(Context context) {
        this.context = context.getApplicationContext();
    }

    static int[] outputSize(int width, int height) {
        int k = Math.min(120, Math.min(width / 9, height / 16));
        k -= k % 2;
        if (k < 2) throw new IllegalArgumentException("Resolución de video demasiado pequeña.");
        return new int[]{9 * k, 16 * k};
    }

    private int[] readSize(Uri source) throws Exception {
        try (MediaMetadataRetriever meta = new MediaMetadataRetriever()) {
            meta.setDataSource(context, source);
            int w = Integer.parseInt(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String rot = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            int rotation = rot == null ? 0 : Integer.parseInt(rot);
            if (rotation % 180 != 0) {
                int tmp = w;
                w = h;
                h = tmp;
            }
            return outputSize(w, h);
        }
    }

    void start(Uri source, double start, double end, List<Captions.Cue> cues,
               int tint, int mode, Listener callback) throws Exception {
        listener = callback;
        canceled = false;
        int[] size = readSize(source);
        output = new File(context.getCacheDir(), "clip-" + System.nanoTime() + ".mp4");
        MediaItem item = new MediaItem.Builder().setUri(source)
                .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(Math.round(start * 1000))
                        .setEndPositionMs(Math.round(end * 1000)).build()).build();
        List<Effect> effects = new ArrayList<>();
        effects.add(Presentation.createForWidthAndHeight(size[0], size[1],
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP));
        if (!cues.isEmpty()) {
            final int fontSize = Math.max(16, Math.round(64f * size[0] / 1080f));
            TextOverlay dynamic = new TextOverlay() {
                @Override public SpannableString getText(long us) {
                    String value = Captions.wrap(Captions.at(cues, us / 1000000.0));
                    boolean hidden = value.isEmpty();
                    SpannableString t = new SpannableString(hidden ? " " : value);
                    t.setSpan(new ForegroundColorSpan(hidden ? Color.TRANSPARENT : tint), 0, t.length(), 0);
                    t.setSpan(new AbsoluteSizeSpan(fontSize), 0, t.length(), 0);
                    if (mode == 1) t.setSpan(new StyleSpan(Typeface.BOLD), 0, t.length(), 0);
                    if (mode == 2 && !hidden) {
                        t.setSpan(new BackgroundColorSpan(0xbb000000), 0, t.length(), 0);
                    }
                    return t;
                }
                @Override public OverlaySettings getOverlaySettings(long us) {
                    return new OverlaySettings.Builder().setBackgroundFrameAnchor(0f, -0.65f).build();
                }
            };
            effects.add(new OverlayEffect(Collections.singletonList(dynamic)));
        }
        EditedMediaItem edited = new EditedMediaItem.Builder(item)
                .setEffects(new Effects(Collections.emptyList(), effects)).build();
        transformer = new Transformer.Builder(context).addListener(new Transformer.Listener() {
            @Override public void onCompleted(Composition composition, ExportResult result) {
                handler.removeCallbacks(poll);
                transformer = null;
                File completed = output;
                listener.progress("Guardando en Galería…", 100);
                new Thread(() -> save(completed), "clip-save").start();
            }
            @Override public void onError(Composition composition, ExportResult result, ExportException error) {
                handler.removeCallbacks(poll);
                transformer = null;
                output.delete();
                finish("Error de exportación: " + error.getMessage());
            }
        }).build();
        callback.progress("Exportando " + size[0] + " × " + size[1], -1);
        try {
            transformer.start(edited, output.getAbsolutePath());
            handler.post(poll);
        } catch (RuntimeException e) {
            cancel();
            throw e;
        }
    }

    private void finish(String message) {
        handler.post(() -> {
            if (!canceled && listener != null) listener.finished(message);
        });
    }

    private void save(File file) {
        Uri dest = null;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Video.Media.DISPLAY_NAME, file.getName());
            v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ClipStudio");
            v.put(MediaStore.Video.Media.IS_PENDING, 1);
            dest = context.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            if (dest == null) throw new IOException("No se pudo crear archivo");
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = context.getContentResolver().openOutputStream(dest)) {
                if (out == null) throw new IOException("Sin destino");
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            }
            v.clear();
            v.put(MediaStore.Video.Media.IS_PENDING, 0);
            context.getContentResolver().update(dest, v, null, null);
            file.delete();
            finish("Guardado en Galería / ClipStudio");
        } catch (Exception e) {
            if (dest != null) context.getContentResolver().delete(dest, null, null);
            finish("Error al guardar: " + e.getMessage());
        }
    }

    void cancel() {
        canceled = true;
        handler.removeCallbacks(poll);
        if (transformer != null) {
            transformer.cancel();
            transformer = null;
            if (output != null) output.delete();
        }
    }
}
