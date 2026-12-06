package com.clipstudio.local;

import android.content.Context;
import android.content.ContentValues;
import android.graphics.Color;
import android.graphics.Typeface;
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
        default void previewReady(File file) { }
        default void saved(Uri uri) { }
    }
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Transformer transformer;
    private File output;
    private String outputName;
    private Listener listener;
    private volatile boolean canceled;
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

    private static final int OUTPUT_WIDTH = 1080;
    private static final int OUTPUT_HEIGHT = 1920;
    private static final int CAPTION_FONT_SIZE = 64;

    private ClipLook look = new ClipLook();
    /** Old callers: a big title over the first 2 seconds (empty = none). */
    ExportEngine hook(String title) {
        look = new ClipLook();
        look.title = title == null ? "" : title.trim();
        look.titleMode = look.title.isEmpty() ? ClipLook.TITLE_OFF : ClipLook.TITLE_START;
        return this;
    }
    /** Title (start / end / always), positions, darkening and subtitle background. */
    ExportEngine look(ClipLook value) { look = value == null ? new ClipLook() : value; return this; }

    void start(Uri source, double start, double end, List<Captions.Cue> cues,
               int tint, int mode, int font, FaceCrop crop, boolean preview, Listener callback) throws Exception {
        startNamed(source,start,end,cues,tint,mode,font,crop,preview,null,callback);
    }
    void startNamed(Uri source,double start,double end,List<Captions.Cue> cues,int tint,int mode,int font,FaceCrop crop,boolean preview,String name,Listener callback)throws Exception{
        if(cues.isEmpty())throw new IllegalArgumentException("Faltan subtítulos.");
        outputName=name;
        listener = callback;
        canceled = false;
        output = new File(context.getCacheDir(), "clip-" + System.nanoTime() + ".mp4");
        MediaItem item = new MediaItem.Builder().setUri(source)
                .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(Math.round(start * 1000))
                        .setEndPositionMs(Math.round(end * 1000)).build()).build();
        List<Effect> effects = new ArrayList<>();
        List<androidx.media3.common.audio.AudioProcessor> audio = new ArrayList<>();
        final float speed = look.speed > 0 ? look.speed : 1f;
        if (speed != 1f) {
            // Faster video, and the audio time-stretched (Sonic) so the voice keeps its natural pitch.
            effects.add(new androidx.media3.effect.SpeedChangeEffect(speed));
            androidx.media3.common.audio.SonicAudioProcessor sonic = new androidx.media3.common.audio.SonicAudioProcessor();
            sonic.setSpeed(speed); sonic.setPitch(1f);
            audio.add(sonic);
        }
        // Not following the face: still centered on the speaker (found when the clip was made), not on the middle.
        if ((crop == null || !crop.foundFace()) && look.frameX >= 0) crop = FaceCrop.fixed(look.frameX, look.frameY).zoom(look.zoom);
        if (crop != null && look.zoom > 0) crop.zoom(look.zoom);
        if (crop != null && crop.foundFace()) effects.add(crop);
        else effects.add(Presentation.createForWidthAndHeight(OUTPUT_WIDTH, OUTPUT_HEIGHT,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP));
        if (!cues.isEmpty()) {
            // Drawn by us at the full frame width and centered, exactly like the preview.
            // (Media3's TextOverlay measured the spans differently and shifted lines off the left edge.)
            final ClipLook l = look;
            final double duration = end - start;
            final android.graphics.Bitmap empty = android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888);
            empty.eraseColor(0);
            androidx.media3.effect.BitmapOverlay dynamic = new androidx.media3.effect.BitmapOverlay() {
                private String lastKey;
                private android.graphics.Bitmap last;
                @Override public android.graphics.Bitmap getBitmap(long us) {
                    double t = us / 1000000.0 * speed;
                    if (l.titleAlone(t, duration)) return empty;
                    int px = Math.round(CAPTION_FONT_SIZE * l.captionScale);
                    SpannableString text = CaptionStyle.render(cues, t, tint, mode, px, font, l.captionBackground, l.captionAlpha);
                    Captions.Cue now = Captions.current(cues, t);
                    String key = text.toString() + "|" + (now == null ? -1 : Captions.activeWord(now, t));
                    if (last != null && key.equals(lastKey)) return last;
                    lastKey = key;
                    last = CaptionBitmap.draw(text, OUTPUT_WIDTH, px);
                    return last;
                }
                @Override public OverlaySettings getOverlaySettings(long us) {
                    return new OverlaySettings.Builder().setBackgroundFrameAnchor(0f, ClipLook.safe(l.captionPos)).build();
                }
            };
            androidx.media3.effect.BitmapOverlay title = new androidx.media3.effect.BitmapOverlay() {
                private android.graphics.Bitmap plain, darkened;
                private boolean dark(double t) { return l.dim && l.titleAlone(t, duration); }
                @Override public android.graphics.Bitmap getBitmap(long us) {
                    double t = us / 1000000.0 * speed;
                    if (!l.titleVisible(t, duration)) return empty;
                    if (plain == null) plain = CaptionBitmap.title(l.title, OUTPUT_WIDTH, 92, StudioUi.blackIfLoaded());
                    if (!dark(t)) return plain;
                    if (darkened == null) {
                        // Full frame: a soft dark veil with the title where it was placed.
                        darkened = android.graphics.Bitmap.createBitmap(OUTPUT_WIDTH, OUTPUT_HEIGHT, android.graphics.Bitmap.Config.ARGB_8888);
                        darkened.eraseColor(0x8c000000);
                        float cy = OUTPUT_HEIGHT / 2f * (1 - ClipLook.safe(l.titlePos));
                        new android.graphics.Canvas(darkened).drawBitmap(plain, 0, cy - plain.getHeight() / 2f, null);
                    }
                    return darkened;
                }
                @Override public OverlaySettings getOverlaySettings(long us) {
                    double t = us / 1000000.0 * speed;
                    float y = l.titleVisible(t, duration) && !dark(t) ? ClipLook.safe(l.titlePos) : 0f;
                    return new OverlaySettings.Builder().setBackgroundFrameAnchor(0f, y).build();
                }
            };
            effects.add(new OverlayEffect(java.util.Arrays.<androidx.media3.effect.TextureOverlay>asList(dynamic, title)));
        }
        EditedMediaItem edited = new EditedMediaItem.Builder(item)
                .setEffects(new Effects(audio, effects)).build();
        transformer = new Transformer.Builder(context)
                .setVideoMimeType(androidx.media3.common.MimeTypes.VIDEO_H264)
                .setAudioMimeType(androidx.media3.common.MimeTypes.AUDIO_AAC)
                .addListener(new Transformer.Listener() {
            @Override public void onCompleted(Composition composition, ExportResult result) {
                handler.removeCallbacks(poll);
                transformer = null;
                File completed = output;
                try {
                    verifyVideo(completed);
                } catch (Exception e) {
                    completed.delete();
                    finish("El MP4 no pasó la validación: " + e.getMessage());
                    return;
                }
                if (preview) {
                    listener.previewReady(completed);
                    finish("Muestra de video lista.");
                } else {
                    listener.progress("Guardando en Galería…", 100);
                    new Thread(() -> save(completed), "clip-save").start();
                }
            }
            @Override public void onError(Composition composition, ExportResult result, ExportException error) {
                handler.removeCallbacks(poll);
                transformer = null;
                output.delete();
                finish("Error de exportación: " + error.getMessage());
            }
        }).build();
        callback.progress("Exportando " + OUTPUT_WIDTH + " × " + OUTPUT_HEIGHT, -1);
        try {
            transformer.start(edited, output.getAbsolutePath());
            handler.post(poll);
        } catch (RuntimeException e) {
            cancel();
            throw e;
        }
    }

    private void verifyVideo(File file) throws Exception {
        try (android.media.MediaMetadataRetriever meta = new android.media.MediaMetadataRetriever()) {
            meta.setDataSource(file.getAbsolutePath());
            int width = Integer.parseInt(meta.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int height = Integer.parseInt(meta.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String angle = meta.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (angle != null && Integer.parseInt(angle) % 180 != 0) {
                int tmp = width;
                width = height;
                height = tmp;
            }
            if (width != OUTPUT_WIDTH || height != OUTPUT_HEIGHT) {
                throw new IOException("Resolución recibida " + width + " × " + height
                        + "; se esperaba 1080 × 1920.");
            }
            if (Long.parseLong(meta.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)) <= 0) {
                throw new IOException("Duración inválida.");
            }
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
            v.put(MediaStore.Video.Media.DISPLAY_NAME, outputName==null?file.getName():outputName);
            v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Derashtudio");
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
            if (context.getContentResolver().update(dest, v, null, null) <= 0) {
                throw new IOException("No se pudo publicar el video en Galería.");
            }
            file.delete();
            final Uri saved=dest;handler.post(()->{if(!canceled&&listener!=null)listener.saved(saved);});
            finish("Guardado en Galería / Derashtudio");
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
