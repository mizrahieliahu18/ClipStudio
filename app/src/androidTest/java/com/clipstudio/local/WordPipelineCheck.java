package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

/**
 * End to end on a real Android system: a three-minute spoken class → Whisper → light writer →
 * Word and folleto. Fails on timestamps, repetition loops, empty or truncated output.
 */
@RunWith(AndroidJUnit4.class)
public class WordPipelineCheck {
    private static final String TAG = "DerashtudioE2E";

    private File asset(String name, File dest) throws Exception {
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name);
             OutputStream out = new FileOutputStream(dest)) {
            byte[] b = new byte[131072]; int n;
            while ((n = in.read(b)) != -1) out.write(b, 0, n);
        }
        return dest;
    }

    private static void print(String label, String text) {
        Log.i(TAG, "===== " + label + " =====");
        for (int i = 0; i < text.length(); i += 3000) Log.i(TAG, text.substring(i, Math.min(text.length(), i + 3000)));
    }

    @Test public void lectureBecomesWordAndFolleto() throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        NetworkGate.setMobileAllowed(c, true); GemmaWriter.setChoice(c, 2); // fast light model: this checks the pipeline, not Gemma
        c.getSharedPreferences("writing", Context.MODE_PRIVATE).edit()
                .putBoolean("needsCharger", false).putBoolean("fineWriter", false).putBoolean("strict", false).commit();
        File audio = asset("lecture.m4a", new File(c.getCacheDir(), "lecture.m4a"));
        asset("ggml-tiny-q5_1.bin", new File(c.getFilesDir(), "ggml-tiny-q5_1.bin"));
        List<String> log = Collections.synchronizedList(new ArrayList<>());
        EditorialProject p = new EditorialProject(c, Uri.fromFile(audio).toString(), false, "whisper", WhisperEngine.Model.TINY, "");

        long t0 = SystemClock.elapsedRealtime();
        p.transcribe(log::add);
        long t1 = SystemClock.elapsedRealtime();
        WhisperEngine.release();
        String full = p.draft(false, log::add);
        long t2 = SystemClock.elapsedRealtime();
        String brief = p.draft(true, log::add);
        long t3 = SystemClock.elapsedRealtime();

        Log.i(TAG, "transcription " + (t1 - t0) / 1000 + " s · word " + (t2 - t1) / 1000 + " s · folleto " + (t3 - t2) / 1000 + " s");
        print("WORD", full);
        print("FOLLETO", brief);
        print("PROGRESS (last 15)", String.join("\n", log.subList(Math.max(0, log.size() - 15), log.size())));

        assertFalse("Word has timestamps", full.matches("(?s).*\\[\\d{1,2}:\\d{2}.*"));
        assertTrue("Word too short: " + full.length(), Captions.words(full).length >= 120);
        assertTrue("Folleto empty", Captions.words(brief).length >= 40);
        Map<String, Integer> seen = new HashMap<>();
        for (String sentence : full.split("(?<=[.!?])\\s+")) {
            String k = sentence.trim().toLowerCase(Locale.ROOT);
            if (k.length() < 25) continue;
            int n = seen.merge(k, 1, Integer::sum);
            assertTrue("Repetition loop: " + k, n < 3);
        }
        assertTrue("Progress never reported", log.stream().anyMatch(s -> s.contains("Redactando el Word")));
    }

    @Test public void deletingAProjectRemovesEverything() throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        NetworkGate.setMobileAllowed(c, true); GemmaWriter.setChoice(c, 2); // fast light model: this checks the pipeline, not Gemma
        DraftStore drafts = new DraftStore(c);
        android.os.Bundle s = new android.os.Bundle();
        s.putString("youtube", "https://youtu.be/AAAAAAAAAAA"); s.putString("start", "0"); s.putString("end", "10");
        drafts.save("clip_e2e", s);
        ProjectFolders.Folder f = ProjectFolders.ensure(c, "https://www.youtube.com/watch?v=AAAAAAAAAAA", "Prueba");
        assertEquals(1, ProjectFolders.clips(drafts, f).size());
        ProjectFolders.delete(c, drafts, f);
        assertEquals(0, ProjectFolders.clips(drafts, f).size());
        for (ProjectFolders.Folder x : ProjectFolders.all(c, drafts)) assertNotEquals("Prueba", x.name);
    }
}
