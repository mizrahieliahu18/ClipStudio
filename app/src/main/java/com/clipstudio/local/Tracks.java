package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.util.UnstableApi;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Following the person in each clip, once, in the background: the clips of a project are looked at one after the
 * other while you browse, the result is kept on disk, and the preview, the cover and the export all use it. While a
 * clip is still being looked at, its cover shows how far along it is.
 */
@UnstableApi
final class Tracks {
    private static final Map<String, Integer> progress = new LinkedHashMap<>();   // clip → 0..99 (waiting = 0)
    private static final List<Runnable> listeners = new ArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Thread worker;
    private static String current;

    /** The same key the editor uses: video, trim and chosen person. */
    static String key(String source, double a, double b, float person) {
        return "follow-v2|" + source + "|" + Math.round(a * 10) + "|" + Math.round(b * 10) + "|" + Math.round(person * 100);
    }
    private static File file(Context c, String clip) {
        File dir = new File(c.getFilesDir(), "tracks");
        dir.mkdirs();
        return new File(dir, clip.replaceAll("[^A-Za-z0-9._-]", "_") + ".trk");
    }
    /** The kept path for exactly this key, or null. */
    static FaceCrop stored(Context c, String clip, String key) {
        if (clip == null) return null;
        try {
            File f = file(c, clip);
            if (!f.isFile()) return null;
            String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            int nl = text.indexOf('\n');
            if (nl < 0 || !text.substring(0, nl).equals(key)) return null;
            return FaceCrop.load(text.substring(nl + 1));
        } catch (Exception e) { return null; }
    }
    static void store(Context c, String clip, String key, FaceCrop crop) {
        if (clip == null || crop == null) return;
        try { java.nio.file.Files.write(file(c, clip).toPath(), (key + "\n" + crop.save()).getBytes(StandardCharsets.UTF_8)); }
        catch (Exception ignored) { }
    }
    static void forget(Context c, String clip) { if (clip != null) file(c, clip).delete(); }

    /** 0..99 while the clip waits or is being looked at; -1 when it is ready (or never needed it). */
    /**
     * 0..99 while the clip waits or is being looked at; -1 when it is ready (or never needed it). While a heavy job
     * runs, the clips only waiting count as ready (they can be opened; the editor follows the person itself).
     */
    static synchronized int progress(String clip) {
        Integer p = progress.get(clip);
        if (p == null) return -1;
        if (ProcessingService.running && !clip.equals(current)) return -1;
        return p;
    }
    static synchronized boolean busy(String clip) { return progress.containsKey(clip) && !(ProcessingService.running && !clip.equals(current)); }
    static synchronized void listen(Runnable r) { if (!listeners.contains(r)) listeners.add(r); }
    private static void changed() {
        List<Runnable> copy;
        synchronized (Tracks.class) { copy = new ArrayList<>(listeners); }
        main.post(() -> { for (Runnable r : copy) r.run(); });
    }

    /** What the clip will be followed with: playable video, trim and person; null if it needs no following. */
    static Object[] plan(Context c, String clip, Bundle state) {
        if (state == null || state.getInt("faceTracking", 0) == 0) return null;
        Bundle play = CloudMedia.forPlayback(c, clip, state);
        String source = play.getString("source", "");
        if (source.isEmpty()) return null;
        double a = CloudMedia.num(play.getString("start", "0")), b = CloudMedia.num(play.getString("end", "0"));
        if (b <= a) return null;
        float person = state.getFloat("frameX", -1f);
        return new Object[]{source, a, b, person, key(source, a, b, person)};
    }

    /** Puts the clip in line if it was not followed yet with its current trim and person. */
    static void want(Context context, String clip, Bundle state) {
        Context c = context.getApplicationContext();
        Object[] plan;
        try { plan = plan(c, clip, state); } catch (Exception e) { return; }
        if (plan == null || stored(c, clip, (String) plan[4]) != null) return;
        synchronized (Tracks.class) {
            if (progress.containsKey(clip)) return;
            progress.put(clip, 0);
            if (worker == null) { worker = new Thread(() -> run(c), "follow-person"); worker.setPriority(Thread.MIN_PRIORITY); worker.start(); }
        }
        changed();
    }

    private static void run(Context c) {
        DraftStore drafts = new DraftStore(c);
        while (true) {
            // A big job (transcribing, writing, exporting) goes first: following waits, so the phone isn't doing
            // two heavy things at once (heat, battery).
            int waited = 0;
            while (ProcessingService.running && waited < 3600) { try { Thread.sleep(5000); } catch (InterruptedException e) { return; } waited += 5; }
            String clip;
            synchronized (Tracks.class) {
                clip = null;
                for (String k : progress.keySet()) { clip = k; break; }
                if (clip == null) { worker = null; current = null; return; }
                current = clip;
            }
            try {
                Bundle state = drafts.load(clip);
                Object[] plan = plan(c, clip, state);
                if (plan != null && stored(c, clip, (String) plan[4]) == null) {
                    final String name = clip;
                    final int[] last = {-1};
                    java.util.regex.Pattern pct = java.util.regex.Pattern.compile("(\\d+)%");
                    FaceCrop crop = FaceCrop.scan(c, Uri.parse((String) plan[0]), (double) plan[1], (double) plan[2], (float) plan[3], text -> {
                        java.util.regex.Matcher m = pct.matcher(text);
                        if (!m.find()) return;
                        int p = Math.min(99, Integer.parseInt(m.group(1)));
                        if (p == last[0]) return;
                        last[0] = p;
                        synchronized (Tracks.class) { if (progress.containsKey(name)) progress.put(name, p); }
                        changed();
                    });
                    // Nobody found is kept too (a still crop on the person you chose): it is not looked at again.
                    if (crop == null || !crop.foundFace()) crop = FaceCrop.fixed(Math.max(0, (float) plan[3] < 0 ? .5f : (float) plan[3]));
                    store(c, clip, (String) plan[4], crop);
                    // The cover is made again, framed on the person.
                    ProjectFolders.thumbFile(c, "clip-" + clip).delete();
                }
            } catch (Throwable ignored) { }
            synchronized (Tracks.class) { progress.remove(clip); }
            changed();
        }
    }
}
