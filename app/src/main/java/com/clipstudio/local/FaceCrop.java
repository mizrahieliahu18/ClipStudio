package com.clipstudio.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.media.FaceDetector;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.MatrixTransformation;
import java.util.ArrayList;
import java.util.List;

/** Samples frontal faces locally; interpolates a smooth portrait crop. */
@UnstableApi
final class FaceCrop implements MatrixTransformation {
    private final long[] times;
    private final float[] xs, ys;
    private float cropX = 1, cropY = 1;
    private final boolean foundFace;

    private FaceCrop(long[] times, float[] xs, float[] ys, boolean foundFace) {
        this.times = times;
        this.xs = xs;
        this.ys = ys;
        this.foundFace = foundFace;
    }

    boolean foundFace() { return foundFace; }

    static FaceCrop scan(Context context, Uri uri, double start, double end,
                         YouTubeEngine.Status status) throws Exception { return scan(context, uri, start, end, -1, status); }

    /** @param person where the chosen person is (0..1, -1 = not chosen): the face nearest to them is followed. */
    static FaceCrop scan(Context context, Uri uri, double start, double end, float person,
                         YouTubeEngine.Status status) throws Exception {
        List<Long> times = new ArrayList<>();
        List<Float> xs = new ArrayList<>(), ys = new ArrayList<>();
        float x = person >= 0 ? person : .5f, y = .5f;
        boolean found = person >= 0;
        try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
            retriever.setDataSource(context, uri);
            double length = end - start;
            // A look every half second, at the exact moment (not the nearest keyframe, which can be seconds away
            // and left the box behind the person).
            int count = Math.max(2, Math.min(240, (int)Math.ceil(length / 0.5) + 1));
            for (int i = 0; i < count; i++) {
                double t = Math.min(Math.max(0, length - .04), i * length / (count - 1));
                status.set("Reencuadrando rostro · " + (i + 1) + "/" + count + " (" + (100 * i / count) + "%)");
                Bitmap frame = null, rgb = null;
                try {
                    frame = retriever.getScaledFrameAtTime(Math.round((start + t) * 1000000),
                            MediaMetadataRetriever.OPTION_CLOSEST, 800, 800);
                    if (frame != null) {
                        int width = frame.getWidth() & ~1;
                        int height = frame.getHeight();
                        if (width >= 2 && height >= 2) {
                            Bitmap resized = frame;
                            if (width != frame.getWidth()) {
                                resized = Bitmap.createScaledBitmap(frame, width, height, true);
                            }
                            try { rgb = resized.copy(Bitmap.Config.RGB_565, false); }
                            finally { if (resized != frame) resized.recycle(); }
                            if (rgb != null) {
                                FaceDetector detector = new FaceDetector(width, height, 5);
                                FaceDetector.Face[] faces = new FaceDetector.Face[5];
                                int total = detector.findFaces(rgb, faces);
                                float best = -1;
                                PointF point = new PointF();
                                float nx = x, ny = y;
                                for (int j = 0; j < total; j++) {
                                    FaceDetector.Face f = faces[j];
                                    if (f == null || f.confidence() < .35f) continue;
                                    f.getMidPoint(point);
                                    float fx = point.x / width;
                                    float fy = point.y / height;
                                    float distance = found ? Math.abs(fx - x) + Math.abs(fy - y) : 0;
                                    float score = (f.eyesDistance() / width) / (1 + 3 * distance);
                                    if (score > best) {
                                        best = score;
                                        nx = fx;
                                        ny = Math.min(1, fy + .13f);
                                    }
                                }
                                // Where the face is now (smoothed afterwards without lag, see below).
                                if (best >= 0) { x = nx; y = ny; found = true; }
                            }
                        }
                    }
                } finally {
                    if (rgb != null) rgb.recycle();
                    if (frame != null) frame.recycle();
                }
                times.add(Math.round(t * 1000000));
                xs.add(x);
                ys.add(y);
            }
        }
        long[] ts = new long[times.size()];
        float[] px = new float[ts.length], py = new float[ts.length];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = times.get(i);
            // Centered average of the moments around (before and after): steady, and centered on the person
            // instead of trailing behind them.
            float sx = 0, sy = 0; int n = 0;
            for (int k = Math.max(0, i - 2); k <= Math.min(ts.length - 1, i + 2); k++) { sx += xs.get(k); sy += ys.get(k); n++; }
            px[i] = sx / n; py[i] = sy / n;
        }
        // Small wobbles (under 3 % of the width) do not move the box.
        for (int i = 1; i < px.length; i++) if (Math.abs(px[i] - px[i - 1]) < .03f) px[i] = px[i - 1];
        return new FaceCrop(ts, px, py, found);
    }

    /** A still crop centered on {@code x} (0 = left edge, 1 = right edge of the video). */
    static FaceCrop fixed(float x) {
        return new FaceCrop(new long[]{0}, new float[]{x}, new float[]{.5f}, true);
    }

    /**
     * Where the speaker usually is, left to right (0..1), from a few frames of the clip; -2 if no face was seen.
     * A wide class video cropped to vertical used to keep the middle, which is often the wall next to the rabbi.
     */
    static float findX(Context context, Uri uri, double start, double end) {
        List<Float> found = new ArrayList<>();
        try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
            retriever.setDataSource(context, uri);
            int count = 12;
            for (int i = 0; i < count; i++) {
                double t = start + (end - start) * (i + .5) / count;
                Bitmap frame = null, rgb = null;
                try {
                    frame = retriever.getScaledFrameAtTime(Math.round(t * 1000000), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 800, 800);
                    if (frame == null) continue;
                    int width = frame.getWidth() & ~1, height = frame.getHeight();
                    if (width < 2 || height < 2) continue;
                    Bitmap even = width == frame.getWidth() ? frame : Bitmap.createScaledBitmap(frame, width, height, true);
                    rgb = even.copy(Bitmap.Config.RGB_565, false);
                    if (even != frame) even.recycle();
                    if (rgb == null) continue;
                    FaceDetector.Face[] faces = new FaceDetector.Face[5];
                    int total = new FaceDetector(width, height, 5).findFaces(rgb, faces);
                    float best = -1, bx = -1;
                    PointF point = new PointF();
                    for (int j = 0; j < total; j++) {
                        FaceDetector.Face f = faces[j];
                        if (f == null || f.confidence() < .3f) continue;
                        // The biggest face: the one speaking at the front, not the audience.
                        if (f.eyesDistance() > best) { best = f.eyesDistance(); f.getMidPoint(point); bx = point.x / width; }
                    }
                    if (bx >= 0) found.add(bx);
                } catch (Exception ignored) {
                } finally {
                    if (rgb != null) rgb.recycle();
                    if (frame != null) frame.recycle();
                }
            }
        } catch (Exception e) { return -2; }
        if (found.isEmpty()) return -2;
        java.util.Collections.sort(found);
        return found.get(found.size() / 2);
    }

    @Override public Size configure(int width, int height) {
        float aspect = (float) width / height;
        float target = 9f / 16f;
        cropX = Math.min(1, target / aspect);
        cropY = Math.min(1, aspect / target);
        return new Size(1080, 1920);
    }

    /** Where the followed face is at this moment of the clip (0..1, left to right); for the editor's preview. */
    float xAt(long timeUs) {
        int i = 0;
        while (i + 1 < times.length && times[i + 1] <= timeUs) i++;
        float x = xs[i];
        if (i + 1 < times.length && times[i + 1] > times[i]) {
            float f = Math.max(0, Math.min(1, (float) (timeUs - times[i]) / (times[i + 1] - times[i])));
            x += (xs[i + 1] - x) * f;
        }
        return x;
    }

    @Override public Matrix getMatrix(long timeUs) {
        int i = 0;
        while (i + 1 < times.length && times[i + 1] <= timeUs) i++;
        float x = xs[i], y = ys[i];
        if (i + 1 < times.length && times[i + 1] > times[i]) {
            float f = Math.max(0, Math.min(1, (float)(timeUs - times[i]) / (times[i + 1] - times[i])));
            x += (xs[i + 1] - x) * f;
            y += (ys[i + 1] - y) * f;
        }
        float cx = Math.max(cropX - 1, Math.min(1 - cropX, 2 * x - 1));
        float cy = Math.max(cropY - 1, Math.min(1 - cropY, 1 - 2 * y));
        Matrix matrix = new Matrix();
        matrix.postTranslate(-cx, -cy);
        matrix.postScale(1 / cropX, 1 / cropY);
        return matrix;
    }
}
