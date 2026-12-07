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
    /** Closer than the full height when the face sits low (a wall above the head otherwise). */
    private float zoom = 1f;
    /** The face goes this far above the center of the vertical clip (a third from the top). */
    static final float HEADROOM = .17f;

    /** 1 when the face is in the upper part of the picture; up to 1.25× closer the lower it is. -1 = not known. */
    static float zoomFor(float faceY) { return faceY < 0 ? 1f : Math.max(1f, Math.min(1.25f, 1f + (faceY - .35f) * 1.2f)); }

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
                         YouTubeEngine.Status status) throws Exception { return scan(context, uri, start, end, person, status, null); }
    /** How the person was followed: "cuerpo", "cara" (the body model didn't find them) or "" (nobody). */
    String how = "";
    static FaceCrop scan(Context context, Uri uri, double start, double end, float person,
                         YouTubeEngine.Status status, java.util.function.Consumer<FaceCrop> partial) throws Exception {
        // First the whole body (profile, back, walking): the face detector below only sees faces from the front.
        BodyTrack.Samples body = BodyTrack.scan(context, uri, start, end, person, status,
                partial == null ? null : p -> partial.accept(follow(p)));
        // A sparse but confirmed body path is safer than switching to a different, larger face.
        if (body != null && (body.found >= Math.max(2, body.times.length * .3) || (person >= 0 && body.found >= 2))) {
            FaceCrop f = follow(body); f.how = "cuerpo"; return f;
        }
        if (body != null && BodyTrack.lastError.isEmpty()) BodyTrack.lastError = "lo vio en " + body.found + " de " + body.times.length + " momentos";
        List<Long> times = new ArrayList<>();
        List<Float> xs = new ArrayList<>(), ys = new ArrayList<>(), seen = new ArrayList<>();
        float x = person >= 0 ? person : .5f, y = .5f;
        boolean found = person >= 0;
        float lastSize = -1;
        boolean detected = false;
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
                                float best = -1, second = -1;
                                PointF point = new PointF();
                                float nx = x, ny = y, ns = lastSize;
                                for (int j = 0; j < total; j++) {
                                    FaceDetector.Face f = faces[j];
                                    if (f == null || f.confidence() < .35f) continue;
                                    f.getMidPoint(point);
                                    float fx = point.x / width;
                                    float fy = point.y / height;
                                    float size = f.eyesDistance() / width;
                                    float dx = Math.abs(fx - x), dy = Math.abs(fy - y);
                                    // The fallback has no clothing evidence: do not chase a distant new face.
                                    if (found && dx > (detected ? .18f : .20f)) continue;
                                    if (detected && (dy > .18f || Math.abs(size-lastSize)/Math.max(size,lastSize) > .55f)) continue;
                                    float score = found ? 1f / (1f + 7f*dx + (detected ? 3f*dy : 0f)) : size;
                                    if (score > best) {
                                        second = best; best = score;
                                        nx = fx; ny = fy; ns = size;
                                    } else if (score > second) second = score;
                                }
                                // Where the face is now (smoothed afterwards without lag, see below).
                                if (best >= 0 && (!found || second < 0 || best-second > .10f)) {
                                    x = nx; y = ny; lastSize = ns; detected = true; found = true; seen.add(ny);
                                }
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
        FaceCrop crop = new FaceCrop(ts, px, py, found);
        crop.how = found ? "cara" : "";
        // How low the face usually is decides how close the camera comes.
        if (!seen.isEmpty()) { java.util.Collections.sort(seen); crop.zoom = zoomFor(seen.get(seen.size() / 2)); }
        return crop;
    }

    /**
     * A camera path like a gimbal operator who knows the scene: the clip is already recorded, so the box starts
     * moving a moment before the person does (centered smoothing), stays still for small sways (dead zone),
     * glides to where they reappear when they were hidden, and keeps both hands inside when they gesture.
     */
    static FaceCrop follow(BodyTrack.Samples b) {
        int n = b.times.length;
        float[] x = new float[n], y = new float[n], lo = new float[n], hi = new float[n];
        // Moments the person was not seen: from where they were to where they show up again.
        int prev = -1;
        for (int i = 0; i <= n; i++) {
            if (i < n && !b.seen[i]) continue;
            int from = prev < 0 ? i : prev, to = i < n ? i : prev;
            if (to < 0) break;
            for (int k = prev + 1; k < Math.min(i + 1, n); k++) {
                float f = to == from ? 0 : (k - from) / (float) (to - from);
                f = Math.max(0, Math.min(1, f));
                x[k] = b.x[from] + (b.x[to] - b.x[from]) * f;
                y[k] = b.y[from] + (b.y[to] - b.y[from]) * f;
                lo[k] = b.left[from] + (b.left[to] - b.left[from]) * f;
                hi[k] = b.right[from] + (b.right[to] - b.right[from]) * f;
            }
            prev = i;
        }
        // Hands inside: the head is the center, moved just enough to fit the arms when they fit at all.
        float window = Math.min(1f, (9f / 16f) / b.aspect) / 1.15f, margin = .02f;
        for (int i = 0; i < n; i++) {
            if (hi[i] - lo[i] + 2 * margin <= window)
                x[i] = Math.max(hi[i] - window / 2 + margin, Math.min(lo[i] + window / 2 - margin, x[i]));
        }
        double step = n > 1 ? (b.times[n - 1] - b.times[0]) / 1e6 / (n - 1) : .25;
        float[] px = deadZone(smooth(x, .3 / step), .035f);
        px = smooth(px, .2 / step);
        float[] py = deadZone(smooth(y, .5 / step), .03f);
        py = smooth(py, .3 / step);
        FaceCrop crop = new FaceCrop(b.times.clone(), px, py, true);
        java.util.List<Float> seen = new ArrayList<>();
        for (int i = 0; i < n; i++) if (b.seen[i]) seen.add(b.y[i]);
        if (!seen.isEmpty()) { java.util.Collections.sort(seen); crop.zoom = zoomFor(seen.get(seen.size() / 2)); }
        return crop;
    }
    /** Gaussian smoothing over both directions (no lag), sigma in samples. */
    private static float[] smooth(float[] v, double sigma) {
        if (sigma < .5) return v.clone();
        int r = (int) Math.ceil(sigma * 2.5);
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            double sum = 0, wsum = 0;
            for (int k = -r; k <= r; k++) {
                int j = Math.max(0, Math.min(v.length - 1, i + k));
                double w = Math.exp(-k * k / (2 * sigma * sigma));
                sum += v[j] * w; wsum += w;
            }
            out[i] = (float) (sum / wsum);
        }
        return out;
    }
    /** The camera only moves when the person leaves a small middle zone; forward and back, so it is not late. */
    private static float[] deadZone(float[] v, float zone) {
        float[] f = new float[v.length], g = new float[v.length];
        float cam = v.length > 0 ? v[0] : 0;
        for (int i = 0; i < v.length; i++) { float d = v[i] - cam; if (Math.abs(d) > zone) cam += d - Math.signum(d) * zone; f[i] = cam; }
        cam = v.length > 0 ? v[v.length - 1] : 0;
        for (int i = v.length - 1; i >= 0; i--) { float d = v[i] - cam; if (Math.abs(d) > zone) cam += d - Math.signum(d) * zone; g[i] = cam; }
        for (int i = 0; i < v.length; i++) f[i] = (f[i] + g[i]) / 2;
        return f;
    }

    /** A still crop centered on {@code x} (0 = left edge, 1 = right edge of the video), face at height {@code y}. */
    static FaceCrop fixed(float x) { return fixed(x, -1); }
    static FaceCrop fixed(float x, float y) {
        FaceCrop f = new FaceCrop(new long[]{0}, new float[]{x}, new float[]{y < 0 ? .5f : y}, true);
        f.zoom = zoomFor(y);
        return f;
    }

    /** Height of the face nearest to {@code x} in this picture (0..1), or -1. */
    static float faceYNear(Bitmap frame, float x) {
        try {
            int w = Math.min(800, frame.getWidth()) & ~1, h = Math.round(frame.getHeight() * (w / (float) frame.getWidth()));
            Bitmap small = Bitmap.createScaledBitmap(frame, w, h, true);
            Bitmap rgb = small.copy(Bitmap.Config.RGB_565, false);
            if (small != frame) small.recycle();
            FaceDetector.Face[] faces = new FaceDetector.Face[5];
            int n = new FaceDetector(w, h, 5).findFaces(rgb, faces);
            rgb.recycle();
            float best = Float.MAX_VALUE, y = -1;
            PointF p = new PointF();
            for (int i = 0; i < n; i++) {
                if (faces[i] == null || faces[i].confidence() < .3f) continue;
                faces[i].getMidPoint(p);
                float d = Math.abs(p.x / w - x);
                if (d < best) { best = d; y = p.y / h; }
            }
            return best < .2f ? y : -1;
        } catch (Exception e) { return -1; }
    }

    float zoom() { return zoom; }
    /** Kept on disk so a clip is followed once, not every time it is opened or exported. */
    String save() {
        StringBuilder b = new StringBuilder();
        b.append(how).append('\n').append(zoom).append('\n').append(foundFace).append('\n');
        for (int i = 0; i < times.length; i++) b.append(times[i]).append(',').append(xs[i]).append(',').append(ys[i]).append('\n');
        return b.toString();
    }
    static FaceCrop load(String text) {
        try {
            String[] lines = text.split("\n");
            int n = lines.length - 3;
            if (n < 1) return null;
            long[] t = new long[n]; float[] x = new float[n], y = new float[n];
            for (int i = 0; i < n; i++) { String[] p = lines[i + 3].split(","); t[i] = Long.parseLong(p[0]); x[i] = Float.parseFloat(p[1]); y[i] = Float.parseFloat(p[2]); }
            FaceCrop f = new FaceCrop(t, x, y, Boolean.parseBoolean(lines[2]));
            f.how = lines[0]; f.zoom = Float.parseFloat(lines[1]);
            return f;
        } catch (Exception e) { return null; }
    }
    /** The same path for an export, with its own closeness (the preview's copy stays as it is). */
    FaceCrop copyWithZoom(float z) { FaceCrop f = new FaceCrop(times, xs, ys, foundFace); f.zoom = zoom; f.how = how; return f.zoom(z); }
    /** The closeness you chose with the box (wins over the automatic one). */
    FaceCrop zoom(float z) { if (z > 0) zoom = Math.max(1f, Math.min(2f, z)); return this; }
    /** Face height at this moment (0..1), for the preview. */
    float yAt(long timeUs) {
        int i = 0;
        while (i + 1 < times.length && times[i + 1] <= timeUs) i++;
        float y = ys[i];
        if (i + 1 < times.length && times[i + 1] > times[i]) {
            float f = Math.max(0, Math.min(1, (float) (timeUs - times[i]) / (times[i + 1] - times[i])));
            y += (ys[i + 1] - y) * f;
        }
        return y;
    }

    /**
     * Where the speaker usually is, left to right (0..1), from a few frames of the clip; -2 if no face was seen.
     * A wide class video cropped to vertical used to keep the middle, which is often the wall next to the rabbi.
     */
    static float findX(Context context, Uri uri, double start, double end) { return findFace(context, uri, start, end)[0]; }

    /** {x, y} of the speaker's face (median of a few moments); {-2, -1} when nobody was seen. */
    static float[] findFace(Context context, Uri uri, double start, double end) {
        List<Float> found = new ArrayList<>();
        List<float[]> pairs = new ArrayList<>();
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
                    float best = -1, bx = -1, by = -1;
                    PointF point = new PointF();
                    for (int j = 0; j < total; j++) {
                        FaceDetector.Face f = faces[j];
                        if (f == null || f.confidence() < .3f) continue;
                        // The biggest face: the one speaking at the front, not the audience.
                        if (f.eyesDistance() > best) { best = f.eyesDistance(); f.getMidPoint(point); bx = point.x / width; by = point.y / height; }
                    }
                    if (bx >= 0) { found.add(bx); pairs.add(new float[]{bx, by}); }
                } catch (Exception ignored) {
                } finally {
                    if (rgb != null) rgb.recycle();
                    if (frame != null) frame.recycle();
                }
            }
        } catch (Exception e) { return new float[]{-2, -1}; }
        if (pairs.isEmpty()) return new float[]{-2, -1};
        pairs.sort((a, b) -> Float.compare(a[0], b[0]));
        return pairs.get(pairs.size() / 2);
    }

    @Override public Size configure(int width, int height) {
        float aspect = (float) width / height;
        float target = 9f / 16f;
        cropX = Math.min(1, target / aspect) / zoom;
        cropY = Math.min(1, aspect / target) / zoom;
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
        float cy = Math.max(cropY - 1, Math.min(1 - cropY, 1 - 2 * (y + HEADROOM * cropY)));
        Matrix matrix = new Matrix();
        matrix.postTranslate(-cx, -cy);
        matrix.postScale(1 / cropX, 1 / cropY);
        return matrix;
    }
}
