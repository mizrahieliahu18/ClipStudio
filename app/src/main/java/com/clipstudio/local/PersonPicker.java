package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import java.io.File;
import java.io.FileOutputStream;

/**
 * The first rule when making clips: while the class is processed, you are asked once to tap the person who speaks.
 * A picture of the class is prepared in the background; your tap becomes the center of every vertical clip of that
 * job (and the person that "Seguir a la persona" follows).
 */
final class PersonPicker {
    private PersonPicker() { }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("person", Context.MODE_PRIVATE); }
    static File frame(Context c, String jobId) { File d = new File(c.getFilesDir(), "person"); d.mkdirs(); return new File(d, jobId + ".jpg"); }

    /** -1 not answered yet; -2 skipped (automatic); 0..1 the chosen spot, left to right. */
    static float answer(Context c, String jobId) { return prefs(c).getFloat(jobId, -1f); }
    static boolean answered(Context c, String jobId) { return answer(c, jobId) != -1f; }

    /** Saves the answer and centers the job's clips already made on it. */
    static void choose(Context c, String jobId, float x, float y) { choose(c, jobId, x, y, -1f); }
    static void choose(Context c, String jobId, float x, float y, float zoom) {
        prefs(c).edit().putFloat(jobId, x).putFloat("y_" + jobId, y).putFloat("z_" + jobId, zoom).apply();
        if (x < 0) return;
        DraftStore store = new DraftStore(c);
        for (String name : store.names()) {
            try {
                Bundle s = store.load(name);
                if (s == null || !jobId.equals(s.getString("clipGroup"))) continue;
                s.putFloat("frameX", x);
                s.putFloat("frameY", y);
                s.putFloat("zoom", zoom);
                s.putInt("faceTracking", 1);
                store.save(name, s);
            } catch (Exception ignored) { }
        }
    }

    /** Where a new clip of this job is centered: your tap, or the face search when you skipped. */
    /** The closeness chosen with the box for this job, -1 = automatic. */
    static float zoomFor(Context c, String jobId) { return prefs(c).getFloat("z_" + jobId, -1f); }

    static float[] frameFor(Context c, String jobId, Uri uri, double a, double b) {
        float x = answer(c, jobId);
        if (x >= 0) {
            float y = prefs(c).getFloat("y_" + jobId, -1f);
            return new float[]{x, y >= 0 ? y : FaceCrop.findFace(c, uri, a, b)[1]};
        }
        return FaceCrop.findFace(c, uri, a, b);
    }

    private static File numbered(Context c, String jobId, int i, String ext) {
        return new File(frame(c, jobId).getPath().replace(".jpg", "_" + i + ext));
    }

    /** The pictures ready so far, the ones with a face first (more keep arriving while the question is open). */
    static java.util.List<File> frames(Context c, String jobId) {
        java.util.List<File> faces = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
        if (!new File(frame(c, jobId).getPath() + ".done").isFile()) return faces;
        for (int i = 0; i < 6; i++) {
            File f = numbered(c, jobId, i, ".jpg");
            if (!f.isFile()) continue;
            (numbered(c, jobId, i, ".face").isFile() ? faces : rest).add(f);
        }
        faces.addAll(rest);
        return faces;
    }

    /**
     * Pictures from several moments of the class, so an intro or a title card does not leave you without the speaker:
     * the video at 15 %, 30 %, 45 %, 60 % and 75 % (a few seconds downloaded each time for YouTube). The question opens
     * as soon as one picture shows a face; the others keep coming for «Otra imagen». Background thread.
     */
    static void prepare(Context c, String jobId, Uri local, String url) {
        File done = new File(frame(c, jobId).getPath() + ".done");
        if (done.isFile() || answered(c, jobId)) return;
        double duration = local != null ? CloudMedia.duration(c, local) : -1;
        double[] moments = duration > 0
                ? new double[]{duration * .15, duration * .30, duration * .45, duration * .60, duration * .75}
                : new double[]{300, 90, 600, 900, 1500};
        int saved = 0;
        for (double at : moments) {
            if (answered(c, jobId)) return;
            File piece = null;
            try {
                Uri source = local;
                double t = at;
                if (source == null) {
                    if (url == null || url.isEmpty()) return;
                    try { piece = YouTubeEngine.download(c, url, at, at + 3, x -> { }); } catch (Exception e) { continue; }
                    source = Uri.fromFile(piece);
                    t = 1;
                }
                Bitmap frame;
                try (MediaMetadataRetriever m = new MediaMetadataRetriever()) {
                    m.setDataSource(c, source);
                    frame = m.getScaledFrameAtTime(Math.round(t * 1000000), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1280, 1280);
                }
                if (frame == null) continue;
                // A vertical video has nothing to choose: the whole picture is the clip.
                if (frame.getWidth() <= frame.getHeight()) { frame.recycle(); prefs(c).edit().putFloat(jobId, -2f).apply(); return; }
                boolean face = hasFace(frame);
                try (FileOutputStream o = new FileOutputStream(numbered(c, jobId, saved, ".jpg"))) { frame.compress(Bitmap.CompressFormat.JPEG, 85, o); }
                frame.recycle();
                if (face) numbered(c, jobId, saved, ".face").createNewFile();
                saved++;
                if (face && !done.isFile()) done.createNewFile();
            } catch (Exception ignored) {
            } finally { if (piece != null) piece.delete(); }
        }
        try { if (saved > 0 && !done.isFile()) done.createNewFile(); } catch (Exception ignored) { }
    }

    private static boolean hasFace(Bitmap frame) {
        try {
            int w = Math.min(800, frame.getWidth()) & ~1;
            int h = Math.round(frame.getHeight() * (w / (float) frame.getWidth()));
            Bitmap small = Bitmap.createScaledBitmap(frame, w, h, true);
            Bitmap rgb = small.copy(Bitmap.Config.RGB_565, false);
            if (small != frame) small.recycle();
            android.media.FaceDetector.Face[] faces = new android.media.FaceDetector.Face[3];
            int n = new android.media.FaceDetector(w, h, 3).findFaces(rgb, faces);
            rgb.recycle();
            return n > 0;
        } catch (Exception e) { return false; }
    }
}
