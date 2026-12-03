package com.clipstudio.local;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.Test;

/** Not a check: runs a real class from YouTube through transcription, Word and folleto and logs everything. */
public class RealClassCheck {
    private static final String TAG = "DerashtudioReal";

    private static void print(String label, String text) {
        Log.i(TAG, "===== " + label + " =====");
        for (int i = 0; i < text.length(); i += 3000) Log.i(TAG, text.substring(i, Math.min(text.length(), i + 3000)));
    }

    @Test public void realClass() throws Exception {
        String url = InstrumentationRegistry.getArguments().getString("url");
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        c.getSharedPreferences("writing", Context.MODE_PRIVATE).edit().putBoolean("fineWriter", false).putBoolean("strict", false).commit();
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("ggml-base-q5_1.bin");
             OutputStream out = new FileOutputStream(new File(c.getFilesDir(), "ggml-base-q5_1.bin"))) {
            byte[] b = new byte[131072]; int n; while ((n = in.read(b)) != -1) out.write(b, 0, n);
        }
        List<String> log = Collections.synchronizedList(new ArrayList<>());
        final long[] last = {0};
        YouTubeEngine.Status status = text -> {
            log.add(text);
            long now = SystemClock.elapsedRealtime();
            if (now - last[0] > 60000) { last[0] = now; Log.i(TAG, "progress: " + text); }
        };
        c.getSharedPreferences("yt_dlp", Context.MODE_PRIVATE).edit().clear().commit();
        YouTubeEngine.updateDaily(c);
        android.os.Bundle args = androidx.test.platform.app.InstrumentationRegistry.getArguments();
        String lang = args.getString("lang", "es");
        ClassLanguage.set(c, ClassLanguage.indexOf(lang));
        NetworkGate.setMobileAllowed(c, true);
        Log.i(TAG, "language: " + lang);
        GemmaWriter.setChoice(c, Integer.parseInt(args.getString("engine", "0")));
        EditorialProject p;
        if (PodcastSource.isPodcast(url)) {
            PodcastSource.Episode ep = PodcastSource.resolve(url);
            Log.i(TAG, "title: " + ep.title + " · " + ep.show);
            File audio = PodcastSource.download(ep, PodcastSource.folderFor(c, url), status::set);
            p = new EditorialProject(c, android.net.Uri.fromFile(audio).toString(), false, "whisper", WhisperEngine.Model.BASE, "");
        } else {
            Log.i(TAG, "title: " + CreateDrafts.youtubeTitle(url));
            p = new EditorialProject(c, YouTubeEngine.checkUrl(url), true, "whisper", WhisperEngine.Model.BASE, "");
        }
        int minutes = Integer.parseInt(args.getString("minutes", "0"));
        if (minutes > 0) { p.state.put("maxSeconds", minutes * 60); p.save(); Log.i(TAG, "only first " + minutes + " min"); }
        long t0 = SystemClock.elapsedRealtime();
        try { p.transcribe(status); }
        catch (Exception e) { print("ERROR", android.util.Log.getStackTraceString(e)); throw e; }
        long t1 = SystemClock.elapsedRealtime();
        WhisperEngine.release();
        Log.i(TAG, "transcription " + (t1 - t0) / 1000 + " s");
        StringBuilder tr = new StringBuilder();
        org.json.JSONArray blocks = p.state.getJSONArray("blocks");
        for (int i = 0; i < blocks.length() && tr.length() < 6000; i++) tr.append(blocks.getJSONObject(i).optString("raw")).append("\n");
        Log.i(TAG, "duration " + p.state.optDouble("duration") + " s · blocks " + blocks.length());
        print("TRANSCRIPT (first part)", tr.length() > 6000 ? tr.substring(0, 6000) : tr.toString());
        String full = p.draft(false, status);
        long t2 = SystemClock.elapsedRealtime();
        Log.i(TAG, "word " + (t2 - t1) / 1000 + " s");
        print("WORD", full);
        Log.i(TAG, "writer engine: " + p.state.optString("writerEngine"));
        Log.i(TAG, "pieces polished by AI: " + p.state.optInt("piecesPolished") + " · kept as said: " + p.state.optInt("piecesKept"));
        String brief = p.draft(true, status);
        long t3 = SystemClock.elapsedRealtime();
        Log.i(TAG, "folleto " + (t3 - t2) / 1000 + " s");
        print("FOLLETO", brief);
    }
}
