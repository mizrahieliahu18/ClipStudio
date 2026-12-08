package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Groq Whisper Large V3, using the existing durable five-minute part store. */
final class GroqSpeech {
    private static String key(Context c) {
        return SecretStore.get(c.getSharedPreferences("gemini", Context.MODE_PRIVATE), "freeGroq").trim();
    }
    static boolean ready(Context c) { return !key(c).isEmpty() && GeminiWriter.online(c); }

    static Set<Integer> listenParts(Context c, Uri uri, double duration, String language,
                                    YouTubeEngine.Status status, Set<Integer> skip,
                                    GeminiWriter.PartSink sink) throws Exception {
        String token = key(c);
        int count = GeminiWriter.parts(duration);
        Set<Integer> missing = new TreeSet<>();
        boolean exhausted = false;
        String why = "";
        for (int p = 0; p < count; p++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
            if (skip.contains(p)) continue;
            if (exhausted) { missing.add(p); continue; }
            double a = GeminiWriter.partStart(p), b = GeminiWriter.partEnd(p, duration);
            File f = File.createTempFile("groq-audio-", ".part", c.getCacheDir());
            try {
                status.set("Whisper Large V3 · Groq · parte " + (p + 1) + " de " + count + " (" + (100 * p / count) + "%)");
                String mime = AudioCut.cut(c, uri, a, b, f);
                if (mime == null) { missing.add(p); why = "Formato de audio no compatible con el corte directo"; continue; }
                if (f.length() > 24_000_000L) { missing.add(p); why = "Fragmento superior al límite gratuito"; continue; }
                List<GeminiWriter.Line> lines = request(c, token, f, mime, a, b, language);
                if (lines.isEmpty()) { missing.add(p); why = "Fragmento sin texto; verificar en el teléfono"; continue; }
                sink.done(p, lines);
            } catch (HttpError e) {
                missing.add(p); why = "Groq HTTP " + e.code;
                if (e.code == 401 || e.code == 402 || e.code == 403 || e.code == 429) exhausted = true;
            } catch (InterruptedIOException e) {
                if (Thread.currentThread().isInterrupted()) throw e;
                missing.add(p); why = "Tiempo de espera de Groq agotado";
            } catch (java.util.concurrent.CancellationException e) { throw e;
            } catch (Exception e) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
                missing.add(p); why = "No se pudo verificar el fragmento de Groq";
            } finally { f.delete(); }
        }
        if (!missing.isEmpty()) GeminiWriter.LAST_PART_ERROR = why;
        return missing;
    }

    private static final class HttpError extends IOException {
        final int code;
        HttpError(int code) { super("Groq HTTP " + code); this.code = code; }
    }

    private static List<GeminiWriter.Line> request(Context c, String token, File f, String mime,
                                                   double a, double b, String language) throws Exception {
        String boundary = "DeraStudio" + UUID.randomUUID().toString().replace("-", "");
        HttpURLConnection h = (HttpURLConnection) new URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection();
        h.setInstanceFollowRedirects(false);
        h.setRequestMethod("POST"); h.setDoOutput(true);
        h.setConnectTimeout(20000); h.setReadTimeout(180000);
        h.setRequestProperty("Authorization", "Bearer " + token);
        h.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        h.setChunkedStreamingMode(16384);
        GeminiWriter.OPEN.add(h);
        try {
            try (OutputStream out = h.getOutputStream()) {
                field(out, boundary, "model", "whisper-large-v3");
                field(out, boundary, "response_format", "verbose_json");
                field(out, boundary, "timestamp_granularities[]", "segment");
                field(out, boundary, "temperature", "0");
                if (language.matches("es|en|he")) field(out, boundary, "language", language);
                String prompt = ClassLanguage.whisperPrompt(c, language);
                if (prompt.length() > 550) {
                    int cut=prompt.lastIndexOf(", ",550);
                    prompt=prompt.substring(0,cut>0?cut:550).trim();
                }
                field(out, boundary, "prompt", prompt);
                String ext = mime.equals("audio/webm") ? "webm" : "m4a";
                write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"part." + ext + "\"\r\nContent-Type: " + mime + "\r\n\r\n");
                try (InputStream in = new FileInputStream(f)) {
                    byte[] buf = new byte[16384]; int n;
                    while ((n = in.read(buf)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
                        out.write(buf, 0, n);
                    }
                }
                write(out, "\r\n--" + boundary + "--\r\n");
            }
            int code = h.getResponseCode();
            if (code < 200 || code >= 300) throw new HttpError(code);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
                    out.write(buf, 0, n);
                    if (out.size() > 4_000_000) throw new IOException("Respuesta demasiado grande.");
                }
            }
            return parse(new JSONObject(out.toString("UTF-8")), a, b);
        } finally { GeminiWriter.OPEN.remove(h); h.disconnect(); }
    }
    static List<GeminiWriter.Line> parse(JSONObject result, double a, double b) throws Exception {
        JSONArray segments = result.getJSONArray("segments");
        List<GeminiWriter.Line> lines = new ArrayList<>();
        double previous = -1;
        Set<String> seen = new HashSet<>();
        int repeats = 0;
        for (int i = 0; i < segments.length(); i++) {
            JSONObject segment = segments.getJSONObject(i);
            double start = segment.getDouble("start");
            String text = segment.getString("text").trim();
            if (!Double.isFinite(start) || start < 0 || start > b-a+1 || start < previous)
                throw new IOException("Tiempos de Groq inválidos.");
            previous = start;
            if (text.isEmpty() || start >= b-a) continue;
            String normalized = text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
            if (normalized.length() >= 12 && !seen.add(normalized)) repeats++;
            lines.add(new GeminiWriter.Line(a + start, text));
        }
        if (repeats > Math.max(2, lines.size()/5)) throw new IOException("Repetición sospechosa de Groq.");
        return lines;
    }
    private static void field(OutputStream out, String boundary, String name, String value) throws IOException {
        write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
    }
    private static void write(OutputStream out, String value) throws IOException {
        out.write(value.getBytes(StandardCharsets.UTF_8));
    }
}
