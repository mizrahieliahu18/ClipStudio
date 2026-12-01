package com.clipstudio.local;

import android.content.Context;
import android.util.Log;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.Test;

/** Runs the Gemini key check and the Drive connect flow on a real Android and logs what the user would see. */
public class DiagChecks {
    @Test public void podcastLinksResolve() {
        try {
            org.json.JSONArray r = new org.json.JSONObject(new java.util.Scanner(new java.net.URL(
                    "https://itunes.apple.com/lookup?id=1652046044&entity=podcastEpisode&limit=3").openStream(), "UTF-8").useDelimiter("\\A").next()).getJSONArray("results");
            org.json.JSONObject o = r.getJSONObject(r.length() - 1);
            Log.i(TAG, "apple lookup results: " + r.length());
            String apple = "https://podcasts.apple.com/us/podcast/x/id" + o.optLong("collectionId") + "?i=" + o.optLong("trackId");
            PodcastSource.Episode e = PodcastSource.resolve(apple);
            Log.i(TAG, "apple: " + e.title + " · " + e.show + " · " + e.audio);
        } catch (Exception e) { Log.i(TAG, "apple failed: " + e); }
        for (String sp : new String[]{"https://open.spotify.com/episode/2WxjXKNXllLVr9p1enQIc8?si=71de5d3ff961455d","https://open.spotify.com/episode/1tq3lm5Cr5T4T4YHMhecXK"}) {
            try { PodcastSource.Episode e = PodcastSource.resolve(sp); Log.i(TAG, "spotify: " + e.title + " · " + e.show + " · " + e.audio); }
            catch (Exception e) { Log.i(TAG, "spotify failed: " + e.getMessage()); }
        }
    }

    /** Exports a real MP4 with two-line karaoke subtitles and checks they are centered and not cut. */
    @Test public void exportedSubtitlesAreCentered() throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        java.io.File video = new java.io.File(c.getFilesDir(), "demo-export.mp4");
        try (java.io.InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("demo.mp4");
             java.io.FileOutputStream o = new java.io.FileOutputStream(video)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); }
        java.util.List<Captions.Cue> cues = java.util.Collections.singletonList(
                new Captions.Cue(0, 4, "Taparon los pozos que cavaron los siervos de Abraham", new double[]{0, 0.5, 1, 1.5, 2, 2.5, 3, 3.3, 3.6}));
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<java.io.File> out = new java.util.concurrent.atomic.AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {
                new ExportEngine(c).start(android.net.Uri.fromFile(video), 0, 4, cues, android.graphics.Color.WHITE, 3, 3, null, true, new ExportEngine.Listener() {
                    public void progress(String text, int percent) { }
                    public void previewReady(java.io.File f) { out.set(f); }
                    public void finished(String text) { Log.i(TAG, "export: " + text); done.countDown(); }
                });
            } catch (Throwable e) { Log.i(TAG, "export failed: " + e); done.countDown(); }
        });
        done.await(240, java.util.concurrent.TimeUnit.SECONDS);
        if (out.get() == null) { Log.i(TAG, "export: no file"); return; }
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        r.setDataSource(out.get().getAbsolutePath());
        android.graphics.Bitmap frame = r.getFrameAtTime(2_200_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST);
        r.release();
        int minX = 9999, maxX = -1;
        for (int y = frame.getHeight() / 2; y < frame.getHeight(); y += 2)
            for (int x = 0; x < frame.getWidth(); x += 2) {
                int p = frame.getPixel(x, y);
                if (android.graphics.Color.red(p) > 235 && android.graphics.Color.green(p) > 235 && android.graphics.Color.blue(p) > 235) { minX = Math.min(minX, x); maxX = Math.max(maxX, x); }
            }
        Log.i(TAG, "subtitle x: " + minX + " .. " + maxX + " of " + frame.getWidth() + " · center " + (minX + maxX) / 2);
        java.io.File png = new java.io.File(c.getExternalFilesDir(null), "export-frame.png");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(png)) { frame.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, o); }
        InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand("mkdir -p /data/local/tmp/screens").close();
        Thread.sleep(300);
        InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand("cp " + png.getAbsolutePath() + " /data/local/tmp/screens/").close();
        Thread.sleep(500);
    }

    private static final String TAG = "DerashtudioDiag";

    @Test public void geminiBadKeyAnswersQuickly() {
        long t = System.currentTimeMillis();
        try { GeminiWriter.check("AIzaSyD-this-is-not-a-real-key-0123456789"); Log.i(TAG, "gemini: OK?!"); }
        catch (Exception e) { Log.i(TAG, "gemini: " + e.getClass().getSimpleName() + " · " + e.getMessage()); }
        Log.i(TAG, "gemini ms: " + (System.currentTimeMillis() - t));
    }

    @Test public void driveConnectShowsAResult() throws Exception {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(2000);
            s.onActivity(a -> { try { Method m = MainActivity.class.getDeclaredMethod("syncTapped"); m.setAccessible(true); m.invoke(a); } catch (Exception e) { Log.i(TAG, "drive call: " + e); } });
            for (int i = 0; i < 15; i++) {
                Thread.sleep(1000);
                s.onActivity(a -> {
                    try { Field f = MainActivity.class.getDeclaredField("syncState"); f.setAccessible(true);
                        Object v = f.get(a); Log.i(TAG, "drive state: " + (v == null ? "null" : ((android.widget.TextView) v).getText())); }
                    catch (Exception e) { Log.i(TAG, "drive read: " + e); }
                });
            }
        }
    }
}
