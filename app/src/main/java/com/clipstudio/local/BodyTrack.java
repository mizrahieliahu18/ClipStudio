package com.clipstudio.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.core.Delegate;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult;
import java.util.List;

/**
 * Follows one person through a clip by their whole body (Google's MediaPipe pose model, on the phone): it keeps
 * seeing them in profile, from the back or walking, where a face detector loses them. The person is the one you
 * chose (nearest to {@code person}); from then on it stays with the body that is close to where they were and
 * dressed like them, so a screen or someone else in the background does not pull the box away.
 */
final class BodyTrack {
    /** One look at the clip. */
    static final class Samples {
        long[] times;          // microseconds from the clip start
        float[] x, y;          // head (0..1 of the video), y = face height
        float[] left, right;   // shoulders, elbows and hands, left- and rightmost (0..1)
        boolean[] seen;
        float aspect = 16f / 9f;
        int found;
    }

    private static final String MODEL = "pose_landmarker_lite.task";
    /** Why the body model could not run the last time (shown in the editor), or "". */
    static volatile String lastError = "";

    /** @return null when the body model can't run here (then the face detector is used). */
    static Samples scan(Context context, Uri uri, double start, double end, float person, YouTubeEngine.Status status) {
        return scan(context, uri, start, end, person, status, null);
    }
    /** @param partial gets what is known so far every few seconds of the clip (the preview follows while it looks). */
    static Samples scan(Context context, Uri uri, double start, double end, float person, YouTubeEngine.Status status,
                        java.util.function.Consumer<Samples> partial) {
        lastError = "";
        PoseLandmarker marker;
        try {
            BaseOptions base = BaseOptions.builder().setModelAssetPath(MODEL).setDelegate(Delegate.CPU).build();
            marker = PoseLandmarker.createFromOptions(context, PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(base).setRunningMode(RunningMode.VIDEO).setNumPoses(4)
                    .setMinPoseDetectionConfidence(.4f).setMinPosePresenceConfidence(.4f).setMinTrackingConfidence(.4f)
                    .build());
        } catch (Throwable e) { lastError = String.valueOf(e.getMessage()); return null; }
        double length = Math.max(.1, end - start);
        // Four looks a second (enough to follow someone walking), at most 240 in a clip.
        int count = Math.max(2, Math.min(240, (int) Math.ceil(length / .25) + 1));
        Samples s = new Samples();
        s.times = new long[count]; s.x = new float[count]; s.y = new float[count];
        s.left = new float[count]; s.right = new float[count]; s.seen = new boolean[count];
        float lastX = person >= 0 ? person : -1, lastWidth = -1;
        double lastSeen = -10;
        float[] signature = null;
        try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
            retriever.setDataSource(context, uri);
            for (int i = 0; i < count; i++) {
                double t = Math.min(Math.max(0, length - .04), i * length / (count - 1));
                s.times[i] = Math.round(t * 1000000);
                status.set("Siguiendo a la persona · " + (i + 1) + "/" + count + " (" + (100 * i / count) + "%)");
                if (partial != null && i > 0 && i % 12 == 0 && s.found >= 2) partial.accept(copy(s, i));
                Bitmap frame = null;
                try {
                    frame = retriever.getScaledFrameAtTime(Math.round((start + t) * 1000000), MediaMetadataRetriever.OPTION_CLOSEST, 640, 640);
                    if (frame == null) continue;
                    if (frame.getConfig() != Bitmap.Config.ARGB_8888) { Bitmap c = frame.copy(Bitmap.Config.ARGB_8888, false); frame.recycle(); frame = c; }
                    s.aspect = frame.getWidth() / (float) frame.getHeight();
                    MPImage image = new BitmapImageBuilder(frame).build();
                    PoseLandmarkerResult r = marker.detectForVideo(image, Math.round(t * 1000));
                    List<List<NormalizedLandmark>> poses = r.landmarks();
                    if (poses == null || poses.isEmpty()) continue;
                    // Each body: where its head is, how wide its shoulders are, the colors of its clothes.
                    int best = -1, second = -1;
                    float bestCost = Float.MAX_VALUE, secondCost = Float.MAX_VALUE;
                    float[][] info = new float[poses.size()][];
                    float[][] colors = new float[poses.size()][];
                    for (int p = 0; p < poses.size(); p++) {
                        info[p] = describe(poses.get(p));
                        if (info[p] == null) continue;
                        colors[p] = clothes(frame, poses.get(p));
                        float cost;
                        if (lastX < 0) cost = -info[p][4];  // nothing chosen: the biggest (closest) body
                        else {
                            // How far a person can move since they were last seen.
                            float reach = (float) (.12 + .5 * Math.min(3, t - lastSeen));
                            if (signature == null) reach = .2f;
                            float dx = Math.abs(info[p][0] - lastX);
                            if (dx > reach) continue;
                            cost = dx / reach;
                            if (signature != null && colors[p] != null) {
                                float diff = distance(signature, colors[p]);
                                if (diff > .55f) continue;   // dressed differently: someone else
                                cost += 2 * diff;
                            }
                            if (lastWidth > 0) cost += Math.abs(info[p][4] - lastWidth) / Math.max(info[p][4], lastWidth);
                        }
                        if (cost < bestCost) { second = best; secondCost = bestCost; best = p; bestCost = cost; }
                        else if (cost < secondCost) { second = p; secondCost = cost; }
                    }
                    if (best < 0) continue;
                    // Two bodies that fit almost equally well: wait (the box holds) rather than jump to the wrong one.
                    if (second >= 0 && signature != null && secondCost - bestCost < .15f) continue;
                    float[] b = info[best];
                    s.x[i] = b[0]; s.y[i] = b[1]; s.left[i] = b[2]; s.right[i] = b[3]; s.seen[i] = true; s.found++;
                    lastX = b[0]; lastWidth = b[4]; lastSeen = t;
                    if (colors[best] != null) {
                        if (signature == null) signature = colors[best];
                        else for (int k = 0; k < signature.length; k++) signature[k] = .9f * signature[k] + .1f * colors[best][k];
                    }
                } catch (java.util.concurrent.CancellationException e) { throw e;
                } catch (Exception e) { if (lastError.isEmpty()) lastError = String.valueOf(e.getMessage());
                } finally { if (frame != null) frame.recycle(); }
            }
        } catch (java.util.concurrent.CancellationException e) { marker.close(); throw e;
        } catch (Exception e) { marker.close(); lastError = String.valueOf(e.getMessage()); return null; }
        marker.close();
        return s;
    }

    /** The first {@code n} looks. */
    private static Samples copy(Samples s, int n) {
        Samples c = new Samples();
        c.times = java.util.Arrays.copyOf(s.times, n); c.x = java.util.Arrays.copyOf(s.x, n); c.y = java.util.Arrays.copyOf(s.y, n);
        c.left = java.util.Arrays.copyOf(s.left, n); c.right = java.util.Arrays.copyOf(s.right, n); c.seen = java.util.Arrays.copyOf(s.seen, n);
        c.aspect = s.aspect; c.found = 0; for (int i = 0; i < n; i++) if (c.seen[i]) c.found++;
        return c;
    }

    private static boolean ok(NormalizedLandmark l) {
        return l != null && l.visibility().orElse(1f) > .5f && l.x() > -0.05f && l.x() < 1.05f;
    }

    /** {headX, faceY, leftmost, rightmost, shoulderWidth}, or null if too little of the body is seen. */
    private static float[] describe(List<NormalizedLandmark> pose) {
        if (pose == null || pose.size() < 25) return null;
        NormalizedLandmark ls = pose.get(11), rs = pose.get(12);
        boolean shoulders = ok(ls) && ok(rs);
        // The head from the nose and ears (whatever is visible: profile shows one ear).
        float hx = 0, hy = 0; int n = 0;
        for (int k : new int[]{0, 7, 8}) if (ok(pose.get(k))) { hx += pose.get(k).x(); hy += pose.get(k).y(); n++; }
        float width = shoulders ? Math.abs(ls.x() - rs.x()) : 0;
        if (n == 0 && !shoulders) return null;
        float x, y;
        if (n > 0) { x = hx / n; y = hy / n; }
        else {
            // From the back: the head sits above the middle of the shoulders.
            x = (ls.x() + rs.x()) / 2;
            y = Math.min(ls.y(), rs.y()) - Math.max(.04f, width * .6f);
        }
        float min = x, max = x;
        for (int k : new int[]{11, 12, 13, 14, 15, 16}) {
            NormalizedLandmark l = pose.get(k);
            if (!ok(l)) continue;
            min = Math.min(min, l.x()); max = Math.max(max, l.x());
        }
        if (width <= 0) width = Math.max(.03f, (max - min) * .5f);
        return new float[]{clamp(x), Math.max(0, Math.min(1, y)), clamp(min), clamp(max), width};
    }

    /** Colors of the clothes between shoulders and hips (64 bins), or null. */
    private static float[] clothes(Bitmap frame, List<NormalizedLandmark> pose) {
        NormalizedLandmark ls = pose.get(11), rs = pose.get(12), lh = pose.get(23), rh = pose.get(24);
        if (!ok(ls) || !ok(rs)) return null;
        float x0 = Math.min(ls.x(), rs.x()), x1 = Math.max(ls.x(), rs.x());
        float y0 = Math.min(ls.y(), rs.y());
        float y1 = ok(lh) && ok(rh) ? Math.max(lh.y(), rh.y()) : y0 + (x1 - x0) * 1.2f;
        // A little inside the outline, so the wall around is not counted.
        float mx = (x1 - x0) * .15f;
        x0 += mx; x1 -= mx; y0 += (y1 - y0) * .1f;
        int w = frame.getWidth(), h = frame.getHeight();
        float[] bins = new float[64];
        int total = 0;
        for (int gy = 0; gy < 12; gy++) for (int gx = 0; gx < 12; gx++) {
            int px = Math.round((x0 + (x1 - x0) * (gx + .5f) / 12) * w), py = Math.round((y0 + (y1 - y0) * (gy + .5f) / 12) * h);
            if (px < 0 || py < 0 || px >= w || py >= h) continue;
            int c = frame.getPixel(px, py);
            bins[((c >> 22) & 3) * 16 + ((c >> 14) & 3) * 4 + ((c >> 6) & 3)]++;
            total++;
        }
        if (total < 20) return null;
        for (int k = 0; k < 64; k++) bins[k] /= total;
        return bins;
    }

    /** 0 = same clothes, 1 = nothing in common. */
    private static float distance(float[] a, float[] b) {
        float common = 0;
        for (int k = 0; k < a.length; k++) common += Math.min(a[k], b[k]);
        return 1 - common;
    }

    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
}
