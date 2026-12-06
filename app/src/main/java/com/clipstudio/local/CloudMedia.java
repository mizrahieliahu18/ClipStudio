package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The video side of the cloud: every clip keeps its own piece of the class (the clip plus a margin on each side,
 * compressed to 720p) in the same hidden Drive folder as the projects. The device that has the original video
 * makes and uploads the piece; any other device downloads it and plays the clip from it. Clip times always stay
 * in the original video's timeline; {@link Local#offset} converts.
 */
final class CloudMedia {
    /** Seconds kept before and after the clip, so it can still be trimmed a little wider on the other device. */
    static final double PAD = 20;
    private static final String API = "https://www.googleapis.com/drive/v3/files";
    private static final String UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";
    private static final int CHUNK = 8 * 1024 * 1024;

    enum State { OFF, DONE, UPLOADING, IN_CLOUD, MISSING }

    /** What the cloud piece of a clip is: where it sits in the original video and which video it came from. */
    static final class Remote { String id; double a, b; String hash; long v; }
    /** A piece already on this device. */
    static final class Local { File file; double offset, end; }

    private static volatile String status = "";
    private static volatile boolean busy;
    private static volatile Runnable listener;
    static String status() { return status; }
    static boolean busy() { return busy; }
    /** Called on the main thread whenever a piece finished uploading or downloading. */
    static void listen(Runnable r) { listener = r; }

    // ---------- state per clip ----------

    /** Archived clips are not downloaded again in the background, only when you open them. */
    static boolean archived(Context c, String clip) { return prefs(c).getBoolean("archived_" + clip, false); }
    static void archived(Context c, String clip, boolean on) {
        if (on) prefs(c).edit().putBoolean("archived_" + clip, true).apply(); else prefs(c).edit().remove("archived_" + clip).apply();
    }

    static String remoteName(String clip) { return "media/" + clip + ".mp4"; }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("cloudmedia", Context.MODE_PRIVATE); }

    static Remote remote(Context c, String clip) {
        try {
            JSONObject o = new JSONObject(prefs(c).getString("remote", "{}")).optJSONObject(clip);
            if (o == null) return null;
            Remote r = new Remote();
            r.id = o.optString("id"); r.a = o.optDouble("a"); r.b = o.optDouble("b"); r.hash = o.optString("h"); r.v = o.optLong("v");
            return r;
        } catch (Exception e) { return null; }
    }

    private static void saveRemote(Context c, Map<String, Remote> all) {
        try {
            JSONObject out = new JSONObject();
            for (Map.Entry<String, Remote> e : all.entrySet()) {
                Remote r = e.getValue();
                out.put(e.getKey(), new JSONObject().put("id", r.id).put("a", r.a).put("b", r.b).put("h", r.hash).put("v", r.v));
            }
            prefs(c).edit().putString("remote", out.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static File folder(Context c) { File f = new File(c.getFilesDir(), "media"); f.mkdirs(); return f; }

    /** The piece of this clip already downloaded here, if any. */
    static Local local(Context c, String clip) {
        try {
            JSONObject o = new JSONObject(prefs(c).getString("local", "{}")).optJSONObject(clip);
            if (o == null) return null;
            File f = new File(folder(c), clip + "_" + o.optLong("v") + ".mp4");
            if (!f.isFile()) return null;
            Local l = new Local(); l.file = f; l.offset = o.optDouble("a"); l.end = o.optDouble("b");
            return l;
        } catch (Exception e) { return null; }
    }

    private static synchronized void saveLocal(Context c, String clip, Remote r) {
        try {
            JSONObject all = new JSONObject(prefs(c).getString("local", "{}"));
            if (r == null) all.remove(clip); else all.put(clip, new JSONObject().put("v", r.v).put("a", r.a).put("b", r.b));
            prefs(c).edit().putString("local", all.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** Is this video on this device? */
    static boolean available(Context c, String source) {
        if (source == null || source.isEmpty()) return false;
        try {
            Uri u = Uri.parse(source);
            if ("file".equals(u.getScheme())) return u.getPath() != null && new File(u.getPath()).isFile();
            try (android.os.ParcelFileDescriptor fd = c.getContentResolver().openFileDescriptor(u, "r")) { return fd != null; }
        } catch (Exception e) { return false; }
    }

    static String hash(String source) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(source.getBytes(StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 8; i++) s.append(String.format(Locale.US, "%02x", d[i]));
            return s.toString();
        } catch (Exception e) { return String.valueOf(source.hashCode()); }
    }

    /** Does the cloud piece cover this clip as it is now? */
    static boolean covers(Remote r, String source, double a, double b) {
        return r != null && r.hash.equals(hash(source)) && r.a <= a + 0.05 && r.b >= b - 0.05;
    }

    /** For the cloud icon on projects and clips. */
    static State state(Context c, String clip, Bundle s) {
        if (!DriveSync.enabled(c) || s == null) return State.OFF;
        String source = s.getString("source", "");
        if (available(c, source)) {
            double a = num(s.getString("start", "0")), b = num(s.getString("end", "0"));
            return covers(remote(c, clip), source, a, b) ? State.DONE : State.UPLOADING;
        }
        if (local(c, clip) != null) return State.DONE;
        return remote(c, clip) != null ? State.IN_CLOUD : State.MISSING;
    }

    /** The clip ready to play or export on this device: from its cloud piece when the original video is elsewhere. */
    static Bundle forPlayback(Context c, String clip, Bundle s) {
        if (s == null || available(c, s.getString("source", ""))) return s;
        Local l = local(c, clip);
        if (l == null) return s;
        Bundle out = new Bundle(s);
        out.putString("source", Uri.fromFile(l.file).toString());
        out.putString("start", String.valueOf(Math.max(0, num(s.getString("start", "0")) - l.offset)));
        out.putString("end", String.valueOf(Math.max(0, num(s.getString("end", "0")) - l.offset)));
        return out;
    }

    static double num(String v) { try { return Double.parseDouble(v.trim()); } catch (Exception e) { return 0; } }

    private static boolean networkOk(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        return cm == null || !cm.isActiveNetworkMetered() || NetworkGate.mobileAllowed(c);
    }

    // ---------- the sync pass ----------

    /** Uploads the pieces this device can make and downloads the ones it is missing. Runs after the project sync. */
    static void sync(Context context, String token) {
        if (busy) return;
        busy = true;
        Context c = context.getApplicationContext();
        try { new CloudMedia(c, token).run(); }
        catch (Exception e) { status = ""; }
        finally { busy = false; status = ""; notifyUi(); }
    }

    private static void notifyUi() {
        Runnable r = listener;
        if (r != null) new Handler(android.os.Looper.getMainLooper()).post(r);
    }

    private final Context c;
    private final String token;
    private CloudMedia(Context c, String token) { this.c = c; this.token = token; }

    private void run() throws Exception {
        Map<String, Remote> remote = list();
        saveRemote(c, remote);
        DraftStore drafts = new DraftStore(c);
        Set<String> clips = new HashSet<>();
        Collections.addAll(clips, drafts.names());
        // Clips deleted everywhere: their pieces go too.
        for (Map.Entry<String, Remote> e : new HashMap<>(remote).entrySet()) {
            if (clips.contains(e.getKey())) continue;
            try { delete(e.getValue().id); remote.remove(e.getKey()); } catch (Exception ignored) { }
        }
        File[] cached = folder(c).listFiles();
        if (cached != null) for (File f : cached) {
            String clip = f.getName().replaceAll("_[0-9]+\\.mp4$", "");
            Local l = local(c, clip);
            if (!clips.contains(clip) || l == null || !l.file.equals(f)) { f.delete(); if (!clips.contains(clip)) saveLocal(c, clip, null); }
        }
        saveRemote(c, remote);
        notifyUi();

        // What to upload (this device has the video) and what to download (it does not).
        List<String> up = new ArrayList<>(), down = new ArrayList<>();
        Map<String, Bundle> states = new HashMap<>();
        for (String clip : clips) {
            Bundle s;
            try { s = drafts.load(clip); } catch (Exception e) { continue; }
            if (s == null) continue;
            states.put(clip, s);
            String source = s.getString("source", "");
            if (source.isEmpty()) continue;
            double a = num(s.getString("start", "0")), b = num(s.getString("end", "0"));
            Remote r = remote.get(clip);
            if (available(c, source)) {
                if (!covers(r, source, a, b) && !failed(clip, source, a, b)) up.add(clip);
            } else if (r != null && !archived(c, clip)) {
                Local l = local(c, clip);
                if (l == null || !l.file.getName().equals(clip + "_" + r.v + ".mp4")) down.add(clip);
            }
        }
        int total = up.size() + down.size(), done = 0;
        for (String clip : up) {
            if (!networkOk(c)) { status = "Esperando Wi-Fi para subir a la nube"; notifyUi(); return; }
            done++;
            String prefix = total > 1 ? "Nube " + done + "/" + total + " · " : "Nube · ";
            Bundle s = states.get(clip);
            String source = s.getString("source", "");
            double a = num(s.getString("start", "0")), b = num(s.getString("end", "0"));
            File piece = null;
            try {
                double duration = duration(c, Uri.parse(source));
                double from = Math.max(0, a - PAD), to = duration > 0 ? Math.min(duration, b + PAD) : b + PAD;
                status = prefix + "preparando un clip"; notifyUi();
                piece = compress(c, Uri.parse(source), from, to);
                Remote fresh = new Remote();
                fresh.a = from; fresh.b = to; fresh.hash = hash(source); fresh.v = System.currentTimeMillis();
                status = prefix + "subiendo un clip"; notifyUi();
                String finalPrefix = prefix;
                fresh.id = upload(remoteName(clip), piece, fresh, p -> status = finalPrefix + "subiendo un clip · " + p + "%");
                prefs(c).edit().remove("strikes_" + clip).apply();
                Remote old = remote.put(clip, fresh);
                if (old != null) try { delete(old.id); } catch (Exception ignored) { }
                saveRemote(c, remote);
            } catch (IOException e) {
                if (e.getMessage() != null && e.getMessage().contains("venció")) return;
                // No connection or Drive busy: a passing problem, tried again on the next sync (not marked).
                if (temporary(e)) { status = "Sin conexión con Drive; se reintenta solo"; return; }
                strike(clip, source, a, b);
            } catch (Exception e) {
                strike(clip, source, a, b);
            } finally {
                if (piece != null) piece.delete();
                notifyUi();
            }
        }
        for (String clip : down) {
            if (!networkOk(c)) { status = "Esperando Wi-Fi para bajar de la nube"; notifyUi(); return; }
            done++;
            String prefix = total > 1 ? "Nube " + done + "/" + total + " · " : "Nube · ";
            try {
                fetchInto(clip, remote.get(clip), p -> status = prefix + "bajando un clip · " + p + "%");
            } catch (IOException e) {
                if (e.getMessage() != null && e.getMessage().contains("venció")) return;
            } catch (Exception ignored) { }
            notifyUi();
        }
    }

    /** A clip whose piece could not be made (the video is damaged, for example) is not retried until it changes. */
    private boolean failed(String clip, String source, double a, double b) {
        return prefs(c).getString("fail_" + clip, "").equals(hash(source) + "|" + a + "|" + b);
    }
    /** Network trouble (no signal, timeouts, Drive busy or over its limit) rather than a problem with the clip. */
    static boolean temporary(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.UnknownHostException || t instanceof java.net.SocketException || t instanceof java.io.InterruptedIOException
                    || t instanceof javax.net.ssl.SSLException || t instanceof java.net.ConnectException) return true;
            String m = String.valueOf(t.getMessage());
            if (m.contains(" 429") || m.contains(" 500") || m.contains(" 502") || m.contains(" 503") || m.contains(" 504")) return true;
        }
        return false;
    }
    /** A clip is only given up on after three failures in a row (then until it changes). */
    private void strike(String clip, String source, double a, double b) {
        int n = prefs(c).getInt("strikes_" + clip, 0) + 1;
        prefs(c).edit().putInt("strikes_" + clip, n).apply();
        if (n >= 3) { markFailed(clip, source, a, b); prefs(c).edit().remove("strikes_" + clip).apply(); }
    }
    private void markFailed(String clip, String source, double a, double b) {
        prefs(c).edit().putString("fail_" + clip, hash(source) + "|" + a + "|" + b).apply();
    }

    interface Progress { void percent(int p); }

    private void fetchInto(String clip, Remote r, Progress p) throws Exception {
        File target = new File(folder(c), clip + "_" + r.v + ".mp4");
        download(r.id, target, p);
        Local old = local(c, clip);
        saveLocal(c, clip, r);
        if (old != null && !old.file.equals(target)) old.file.delete();
    }

    /** Downloads one clip's piece now (the clip was just opened on this device). Runs on a background thread. */
    static Local fetchNow(Context context, String token, String clip, Progress p) throws Exception {
        Context c = context.getApplicationContext();
        CloudMedia m = new CloudMedia(c, token);
        Map<String, Remote> remote = m.list();
        saveRemote(c, remote);
        Remote r = remote.get(clip);
        if (r == null) return null;
        m.fetchInto(clip, r, p);
        return local(c, clip);
    }

    // ---------- making the piece ----------

    static double duration(Context c, Uri u) {
        try (android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever()) {
            m.setDataSource(c, u);
            return Long.parseLong(m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000.0;
        } catch (Exception e) { return -1; }
    }

    /** The part [from, to] of the video, at 720p on its short side and about 2.5 Mb/s. */
    static File compress(Context c, Uri source, double from, double to) throws Exception {
        int targetHeight = 0;
        try (android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever()) {
            m.setDataSource(c, source);
            int w = Integer.parseInt(m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String angle = m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (angle != null && Integer.parseInt(angle) % 180 != 0) { int t = w; w = h; h = t; }
            int shortSide = Math.min(w, h);
            if (shortSide > 720) targetHeight = h <= w ? 720 : (int) Math.round(h * 720.0 / w);
        } catch (Exception ignored) { }
        File out = new File(c.getCacheDir(), "cloud-" + System.nanoTime() + ".mp4");
        HandlerThread thread = new HandlerThread("cloud-compress");
        thread.start();
        CountDownLatch finished = new CountDownLatch(1);
        Exception[] error = {null};
        Transformer[] running = {null};
        final int height = targetHeight;
        new Handler(thread.getLooper()).post(() -> {
            try {
                MediaItem item = new MediaItem.Builder().setUri(source)
                        .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(Math.round(from * 1000)).setEndPositionMs(Math.round(to * 1000)).build()).build();
                List<Effect> effects = new ArrayList<>();
                // Keeps the shape of the video; only its size changes.
                if (height > 0) effects.add(Presentation.createForHeight(height));
                EditedMediaItem edited = new EditedMediaItem.Builder(item)
                        .setEffects(new Effects(Collections.emptyList(), effects)).build();
                running[0] = new Transformer.Builder(c)
                        .setLooper(thread.getLooper())
                        .setVideoMimeType(MimeTypes.VIDEO_H264)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .setEncoderFactory(new DefaultEncoderFactory.Builder(c)
                                .setRequestedVideoEncoderSettings(new VideoEncoderSettings.Builder().setBitrate(2_500_000).build())
                                .build())
                        .addListener(new Transformer.Listener() {
                            @Override public void onCompleted(Composition composition, ExportResult result) { finished.countDown(); }
                            @Override public void onError(Composition composition, ExportResult result, ExportException e) {
                                error[0] = e; finished.countDown();
                            }
                        }).build();
                running[0].start(edited, out.getAbsolutePath());
            } catch (Exception e) { error[0] = e; finished.countDown(); }
        });
        try {
            // A piece is a couple of minutes of video: half an hour means something is stuck.
            if (!finished.await(30, TimeUnit.MINUTES)) {
                new Handler(thread.getLooper()).post(() -> { if (running[0] != null) running[0].cancel(); });
                error[0] = new IOException("tardó demasiado");
            }
        } finally { thread.quitSafely(); }
        if (error[0] != null || !out.isFile() || out.length() == 0) {
            out.delete();
            throw error[0] != null ? error[0] : new IOException("no se pudo preparar el video");
        }
        return out;
    }

    // ---------- Drive REST ----------

    private HttpURLConnection open(String url, String method) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setRequestMethod(method);
        h.setRequestProperty("Authorization", "Bearer " + token);
        h.setConnectTimeout(20000);
        h.setReadTimeout(120000);
        return h;
    }

    private static String body(HttpURLConnection h, int code) throws Exception {
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) out.write(b, 0, n); }
        return out.toString("UTF-8");
    }

    private static void check(int code) throws IOException {
        if (code == 401) throw new IOException("la sesión de Google venció");
        if (code >= 400) throw new IOException("Drive respondió " + code);
    }

    private Map<String, Remote> list() throws Exception {
        Map<String, Remote> out = new HashMap<>();
        Map<String, Long> seen = new HashMap<>();
        String page = null;
        do {
            String url = API + "?spaces=appDataFolder&pageSize=1000"
                    + "&q=" + URLEncoder.encode("name contains 'media/'", "UTF-8")
                    + "&fields=" + URLEncoder.encode("nextPageToken,files(id,name,appProperties)", "UTF-8")
                    + (page == null ? "" : "&pageToken=" + URLEncoder.encode(page, "UTF-8"));
            HttpURLConnection h = open(url, "GET");
            int code = h.getResponseCode();
            String text = body(h, code);
            check(code);
            JSONObject res = new JSONObject(text);
            JSONArray files = res.optJSONArray("files");
            if (files != null) for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String name = f.optString("name");
                if (!name.matches("media/clip_[0-9]+\\.mp4")) continue;
                String clip = name.substring(6, name.length() - 4);
                JSONObject p = f.optJSONObject("appProperties");
                if (p == null) continue;
                Remote r = new Remote();
                r.id = f.optString("id"); r.a = num(p.optString("a")); r.b = num(p.optString("b"));
                r.hash = p.optString("h"); r.v = Long.parseLong(p.optString("v", "0"));
                // Two copies (two devices uploaded at once): keep the newest, remove the other.
                Long before = seen.get(clip);
                if (before != null) {
                    Remote older = before >= r.v ? r : out.get(clip);
                    try { delete(older.id); } catch (Exception ignored) { }
                    if (before >= r.v) continue;
                }
                seen.put(clip, r.v);
                out.put(clip, r);
            }
            page = res.optString("nextPageToken", null);
            if (page != null && page.isEmpty()) page = null;
        } while (page != null);
        return out;
    }

    /** Resumable upload in 8 MB parts, so a dropped connection only repeats the last part. */
    private String upload(String name, File file, Remote r, Progress p) throws Exception {
        JSONObject meta = new JSONObject();
        meta.put("name", name);
        meta.put("parents", new JSONArray().put("appDataFolder"));
        meta.put("appProperties", new JSONObject().put("a", String.valueOf(r.a)).put("b", String.valueOf(r.b))
                .put("h", r.hash).put("v", String.valueOf(r.v)));
        long total = file.length();
        HttpURLConnection start = open(UPLOAD + "?uploadType=resumable&fields=id", "POST");
        start.setDoOutput(true);
        start.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        start.setRequestProperty("X-Upload-Content-Type", "video/mp4");
        start.setRequestProperty("X-Upload-Content-Length", String.valueOf(total));
        try (OutputStream out = start.getOutputStream()) { out.write(meta.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = start.getResponseCode();
        body(start, code);
        check(code);
        String session = start.getHeaderField("Location");
        if (session == null) throw new IOException("Drive no abrió la subida");
        long sent = 0;
        int failures = 0;
        byte[] buffer = new byte[CHUNK];
        while (true) {
            int length = (int) Math.min(CHUNK, total - sent);
            try (java.io.RandomAccessFile in = new java.io.RandomAccessFile(file, "r")) { in.seek(sent); in.readFully(buffer, 0, length); }
            HttpURLConnection put = open(session, "PUT");
            put.setDoOutput(true);
            put.setFixedLengthStreamingMode(length);
            put.setRequestProperty("Content-Range", length == 0 ? "bytes */" + total : "bytes " + sent + "-" + (sent + length - 1) + "/" + total);
            try {
                try (OutputStream out = put.getOutputStream()) { out.write(buffer, 0, length); }
                code = put.getResponseCode();
            } catch (IOException e) {
                if (++failures > 4) throw e;
                Thread.sleep(3000L * failures);
                sent = received(session, total);
                continue;
            }
            String text = body(put, code);
            if (code == 200 || code == 201) { p.percent(100); return new JSONObject(text).getString("id"); }
            if (code == 308) {
                String range = put.getHeaderField("Range");
                sent = range == null ? 0 : Long.parseLong(range.substring(range.indexOf('-') + 1)) + 1;
                failures = 0;
                p.percent((int) (100 * sent / Math.max(1, total)));
                continue;
            }
            if (code >= 500 && ++failures <= 4) { Thread.sleep(3000L * failures); sent = received(session, total); continue; }
            check(code);
            throw new IOException("Drive respondió " + code);
        }
    }

    /** How much of an interrupted upload Drive already has. */
    private long received(String session, long total) throws Exception {
        HttpURLConnection h = open(session, "PUT");
        h.setDoOutput(true);
        h.setFixedLengthStreamingMode(0);
        h.setRequestProperty("Content-Range", "bytes */" + total);
        h.getOutputStream().close();
        int code = h.getResponseCode();
        body(h, code);
        if (code != 308) return 0;
        String range = h.getHeaderField("Range");
        return range == null ? 0 : Long.parseLong(range.substring(range.indexOf('-') + 1)) + 1;
    }

    private void download(String id, File target, Progress p) throws Exception {
        HttpURLConnection h = open(API + "/" + id + "?alt=media", "GET");
        int code = h.getResponseCode();
        if (code >= 400) { body(h, code); check(code); }
        long total = h.getContentLengthLong();
        File part = new File(target.getPath() + ".part");
        try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
            byte[] b = new byte[65536]; int n; long got = 0; int last = -1;
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n); got += n;
                int pct = total > 0 ? (int) (100 * got / total) : -1;
                if (pct != last) { last = pct; if (pct >= 0) p.percent(pct); }
            }
        }
        if (!part.renameTo(target)) { part.delete(); throw new IOException("no se pudo guardar"); }
    }

    private void delete(String id) throws Exception {
        HttpURLConnection h = open(API + "/" + id, "DELETE");
        int code = h.getResponseCode();
        if (code >= 400 && code != 404) throw new IOException("Drive respondió " + code);
    }
}
