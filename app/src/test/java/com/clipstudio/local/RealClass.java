package com.clipstudio.local;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowMediaExtractor;
import org.robolectric.shadows.ShadowMediaMetadataRetriever;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.shadows.util.DataSource;

/**
 * The app makes the Word of a real class, with the real Gemini, before he does (.github/workflows/lab.yml). Until 1.9.76 every
 * version was tried for the first time on his phone. Skipped everywhere else: it needs LAB_KEY and LAB_DIR.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RealClass {
    @Test public void word() throws Exception {
        String key = System.getenv("LAB_KEY"), at = System.getenv("LAB_DIR"); Assume.assumeTrue(key != null && !key.isEmpty() && at != null);
        String link = System.getenv("LAB_LINK"), title = System.getenv("LAB_TITLE"), author = System.getenv("LAB_AUTHOR"); double most = Double.parseDouble(System.getenv("LAB_DOLLARS"));
        File dir = new File(at); dir.mkdirs(); Context c = RuntimeEnvironment.getApplication(); Diag.install(c); Usage.app = c;
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class); NetworkCapabilities on = ShadowNetworkCapabilities.newInstance();
        shadowOf(on).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED); shadowOf(cm).setNetworkCapabilities(cm.getActiveNetwork(), on); assertTrue("internet", GeminiWriter.online(c));
        GeminiWriter.setKey(c, key.trim());

        // The audio, as the app finds it; kept between runs.
        File kept = new File(dir, "episode.audio"), folder = PodcastSource.folderFor(c, link), audio = new File(folder, "episode.audio");
        if (!kept.isFile()) { PodcastSource.Episode ep = PodcastSource.resolve(link); say("Episodio: " + ep.title + " · " + ep.show); Files.copy(PodcastSource.download(ep, folder, s -> { }).toPath(), kept.toPath()); }
        folder.mkdirs(); if (!audio.isFile()) Files.copy(kept.toPath(), audio.toPath());
        byte[] head = new byte[3]; try (java.io.InputStream in = Files.newInputStream(audio.toPath())) { in.read(head); }
        boolean mp3 = head[0] == 'I' && head[1] == 'D' && head[2] == '3' || (head[0] & 255) == 255 && (head[1] & 224) == 224; assertTrue("no es MP3: hace falta el teléfono virtual", mp3);
        Uri uri = Uri.parse(PodcastSource.localUri(c, link)); MediaFormat f = new MediaFormat(); f.setString(MediaFormat.KEY_MIME, "audio/mpeg");
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(c, uri, null), f, new byte[0]);
        shadowOf(c.getContentResolver()).registerInputStreamSupplier(uri, () -> { try { return new java.io.FileInputStream(audio); } catch (Exception e) { throw new IllegalStateException(e); } });
        ShadowMediaMetadataRetriever.addMetadata(DataSource.toDataSource(c, uri), MediaMetadataRetriever.METADATA_KEY_DURATION, "3600000");

        EditorialProject p = new EditorialProject(c, uri.toString(), false, "whisper", WhisperEngine.Model.TURBO, "", "es"); File mine = new File(p.folder, "project.json"), before = new File(dir, "project.json");
        if (before.isFile()) { Files.copy(before.toPath(), mine.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); p = new EditorialProject(c, uri.toString(), false, "whisper", WhisperEngine.Model.TURBO, "", "es"); }
        p.state.put("title", title).put("author", author).put("date", "");
        if (!p.text("full").trim().isEmpty()) p.clearOutput("full"); // heard already: "Rehacer"
        p.save();

        double[] spent = {0}; int[] asked = {0}; boolean[] over = {false}; Thread work = Thread.currentThread();
        GeminiWriter.METER = u -> { synchronized (spent) { asked[0]++; spent[0] += Credit.cost(u); if (spent[0] > most && !over[0]) { over[0] = true; work.interrupt(); } } };
        String last[] = {""}; YouTubeEngine.Status status = s -> { String x = s.replaceAll("\\s*\\(\\d+%\\).*$", "").replaceAll(" · Gemini está pensando.*$", ""); if (!x.equals(last[0])) { last[0] = x; say(x); } };
        String end = "terminó";
        for (int go = 0; go < 12; go++) try { p.hear(status, true); p.draft(false, status); break; }
            catch (WakeUp.Tomorrow e) { long wait = e.at - System.currentTimeMillis(); end = "espera: " + e.getMessage(); say(end); if (wait > 25 * 60_000L) break; Thread.sleep(Math.max(1000, wait)); end = "terminó"; }
            catch (Exception e) { end = "se detuvo: " + e; say(end); if (over[0] || !GeminiWriter.passing(String.valueOf(e.getMessage()))) break; Thread.sleep(60_000); end = "terminó"; }
        Thread.interrupted(); GeminiWriter.METER = null;
        Files.copy(mine.toPath(), before.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        String word = p.text("full"); JSONObject rv = p.review("full");
        put(dir, "word.txt", word); put(dir, "clase.txt", p.transcript()); put(dir, "diag.txt", Diag.text()); put(dir, "revision.json", rv == null ? "{}" : rv.toString(1));
        if (!word.trim().isEmpty()) try (java.io.OutputStream o = Files.newOutputStream(new File(dir, "word.docx").toPath())) { EditorialDocx.write(o, title, author, "", word, false, null, true); }
        say(String.format(java.util.Locale.US, "FIN: %s; %d respuestas, %.2f dólares, %d palabras", end, asked[0], spent[0], ClassWays.words(word)));
        assertFalse("sin Word: " + end, word.trim().isEmpty());
    }
    private static void put(File dir, String name, String text) throws Exception { Files.write(new File(dir, name).toPath(), text.getBytes(StandardCharsets.UTF_8)); }
    private static void say(String s) { System.out.println("CLASE " + new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date()) + " " + s); }
}
