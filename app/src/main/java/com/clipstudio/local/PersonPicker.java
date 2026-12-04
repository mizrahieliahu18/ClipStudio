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
    static void choose(Context c, String jobId, float x) {
        prefs(c).edit().putFloat(jobId, x).apply();
        if (x < 0) return;
        DraftStore store = new DraftStore(c);
        for (String name : store.names()) {
            try {
                Bundle s = store.load(name);
                if (s == null || !jobId.equals(s.getString("clipGroup"))) continue;
                s.putFloat("frameX", x);
                store.save(name, s);
            } catch (Exception ignored) { }
        }
    }

    /** Where a new clip of this job is centered: your tap, or the face search when you skipped. */
    static float frameFor(Context c, String jobId, Uri uri, double a, double b) {
        float x = answer(c, jobId);
        return x >= 0 ? x : FaceCrop.findX(c, uri, a, b);
    }

    /** A picture of the class for the question: from the video, or a few seconds downloaded from YouTube. Background. */
    static void prepare(Context c, String jobId, Uri local, String url) {
        File out = frame(c, jobId);
        if (out.isFile() || answered(c, jobId)) return;
        File piece = null;
        try {
            Uri source = local;
            double at;
            if (source == null) {
                if (url == null || url.isEmpty()) return;
                piece = YouTubeEngine.download(c, url, 90, 93, t -> { });
                source = Uri.fromFile(piece);
                at = 1;
            } else {
                double duration = CloudMedia.duration(c, source);
                at = duration > 0 ? duration * 0.3 : 60;
            }
            Bitmap frame;
            try (MediaMetadataRetriever m = new MediaMetadataRetriever()) {
                m.setDataSource(c, source);
                frame = m.getScaledFrameAtTime(Math.round(at * 1000000), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1280, 1280);
            }
            if (frame == null) return;
            // A vertical video has nothing to choose: the whole picture is the clip.
            if (frame.getWidth() <= frame.getHeight()) { prefs(c).edit().putFloat(jobId, -2f).apply(); frame.recycle(); return; }
            File tmp = new File(out.getPath() + ".part");
            try (FileOutputStream o = new FileOutputStream(tmp)) { frame.compress(Bitmap.CompressFormat.JPEG, 88, o); }
            frame.recycle();
            tmp.renameTo(out);
        } catch (Exception ignored) {
        } finally { if (piece != null) piece.delete(); }
    }
}
