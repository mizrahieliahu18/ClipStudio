package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import android.media.MediaMetadataRetriever;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

/** Each source has its own durable checkpoint; source transcript and editorial text are independent. */
final class EditorialProject {
    private final Context context;
    final File folder;
    final String key;
    private final AtomicFile stateFile;
    JSONObject state;

    EditorialProject(Context c, String source, boolean fromYoutube, String method,
                     WhisperEngine.Model model, String dictionary) throws Exception {
        this(c, source, fromYoutube, method, model, dictionary, ClassLanguage.current(c));
    }

    EditorialProject(Context c, String source, boolean fromYoutube, String method,
                     WhisperEngine.Model model, String dictionary, String language) throws Exception {
        context = c.getApplicationContext();
        key = source;
        folder = new File(context.getFilesDir(), "editorial/" + projectId(source, method, model, language));
        if (!folder.exists() && !folder.mkdirs()) throw new IOException("No se pudo crear proyecto.");
        stateFile = new AtomicFile(new File(folder, "project.json"));
        if (stateFile.getBaseFile().exists()) {
            state = new JSONObject(new String(stateFile.readFully(), StandardCharsets.UTF_8));
        } else {
            state = new JSONObject();
            state.put("source", source);
            state.put("youtube", fromYoutube);
            state.put("method", method);
            state.put("model", model.name());
            state.put("dictionary", dictionary);
            state.put("language", language);
            state.put("blocks", new JSONArray());
            state.put("timelineVersion", 1);
            state.put("drafts", new JSONArray());
            state.put("briefs", new JSONArray());
            save();
        }
    }

    static String projectId(String source, String method, WhisperEngine.Model model) throws Exception {
        return projectId(source, method, model, "es");
    }

    /** Spanish keeps the old id, so classes made before the language choice are found again. */
    static String projectId(String source, String method, WhisperEngine.Model model, String language) throws Exception {
        String lang = language == null || language.equals("es") ? "" : "\n" + language;
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                (source + "\n" + method + "\n" + model.name() + lang).getBytes(StandardCharsets.UTF_8));
        StringBuilder id = new StringBuilder();
        for (byte b : digest) id.append(String.format(Locale.ROOT, "%02x", b & 255));
        return id.toString();
    }

    synchronized void save() throws Exception {
        FileOutputStream out = null;
        try {
            out = stateFile.startWrite();
            out.write(state.toString().getBytes(StandardCharsets.UTF_8));
            stateFile.finishWrite(out);
        } catch (Exception e) {
            if (out != null) stateFile.failWrite(out);
            throw e;
        }
    }

    String text(String name) { return state.optString(name, ""); }

    /** Deletes the Word ("full") or the folleto ("brief") with its edits; the transcription stays for "Rehacer". */
    void clearOutput(String output) throws Exception {
        // The Word or folleto deleted is kept in "Papelera y versiones" first.
        if (!History.keep(context, context.getFilesDir(), "editorial/" + folder.getName() + "/project.json", "eliminado"))
            throw new IOException("No se pudo respaldar el documento. No se modificó.");
        if ("brief".equals(output)) { state.put("brief", ""); state.put("briefs", new JSONArray()); state.remove("briefEdited"); }
        else { state.put("full", ""); state.put("drafts", new JSONArray()); state.remove("fullEdited");
            state.remove("editorialProtocol"); state.remove("reviewWord"); state.remove("cutWord"); state.remove("editorialWork"); }
        save();
    }
    String language() { return state.optString("language", "es"); }

    /** Light view of a saved class: source and title only. */
    static final class Summary { String key, title; File folder; boolean full, brief; }
    private static final java.util.Map<String, Object[]> SUMMARIES = new java.util.HashMap<>();

    /** Source and title of every class, re-reading only the files that changed (the home screen calls this often). */
    static synchronized List<Summary> summaries(Context c) {
        List<Summary> out = new ArrayList<>();
        File[] children = new File(c.getFilesDir(), "editorial").listFiles(File::isDirectory);
        if (children == null) return out;
        Arrays.sort(children, (a, b) -> Long.compare(new File(b, "project.json").lastModified(), new File(a, "project.json").lastModified()));
        for (File folder : children) {
            File f = new File(folder, "project.json");
            Object[] hit = SUMMARIES.get(folder.getPath());
            if (hit == null || (long) hit[0] != f.lastModified() || (long) hit[1] != f.length()) {
                try {
                    JSONObject data = new JSONObject(new String(new AtomicFile(f).readFully(), StandardCharsets.UTF_8));
                    hit = new Object[]{f.lastModified(), f.length(), data.getString("source"), data.optString("title", ""),
                            !data.optString("full").trim().isEmpty(), !data.optString("brief").trim().isEmpty()};
                    SUMMARIES.put(folder.getPath(), hit);
                } catch (Exception e) { continue; }
            }
            Summary s = new Summary(); s.folder = folder; s.key = (String) hit[2]; s.title = (String) hit[3]; s.full = (boolean) hit[4]; s.brief = (boolean) hit[5];
            out.add(s);
        }
        return out;
    }

    /** Opens one saved class by its folder name, without reading all the others. */
    static List<EditorialProject> byFolder(Context c, String name) {
        List<EditorialProject> out = new ArrayList<>();
        if (name == null || name.isEmpty() || name.contains("/") || name.contains("..")) return out;
        File f = new File(new File(new File(c.getFilesDir(), "editorial"), name), "project.json");
        if (!f.isFile()) return out;
        try {
            JSONObject data = new JSONObject(new String(new AtomicFile(f).readFully(), StandardCharsets.UTF_8));
            EditorialProject p = new EditorialProject(c, data.getString("source"), data.getBoolean("youtube"),
                    data.getString("method"), WhisperEngine.Model.valueOf(data.getString("model")),
                    data.optString("dictionary", ""), data.optString("language", "es"));
            if (p.folder.getName().equals(name)) out.add(p);
        } catch (Exception ignored) { }
        return out;
    }

    static List<EditorialProject> library(Context c) {
        List<EditorialProject> result = new ArrayList<>();
        File parent = new File(c.getFilesDir(), "editorial");
        File[] children = parent.listFiles(File::isDirectory);
        if (children == null) return result;
        Arrays.sort(children, (a,b) -> Long.compare(new File(b, "project.json").lastModified(),
                new File(a, "project.json").lastModified()));
        for (File folder : children) {
            try {
                AtomicFile file = new AtomicFile(new File(folder, "project.json"));
                JSONObject data = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
                result.add(new EditorialProject(c, data.getString("source"), data.getBoolean("youtube"),
                        data.getString("method"), WhisperEngine.Model.valueOf(data.getString("model")),
                        data.optString("dictionary", ""), data.optString("language", "es")));
            } catch (Exception e) {
                android.util.Log.w("ClipStudio", "No se pudo abrir proyecto editorial " + folder.getName(), e);
            }
        }
        return result;
    }

    String sectionReview(int index) throws Exception {
        JSONArray blocks = state.getJSONArray("blocks");
        JSONArray drafts = state.getJSONArray("drafts");
        JSONObject b = blocks.getJSONObject(index);
        return "[" + time(b.getDouble("start")) + " – " + time(b.getDouble("end")) + "]\n\n"
                + "FUENTE ORIGINAL\n" + b.optString("raw") + "\n\nREDACCIÓN GENERADA\n"
                + drafts.optString(index, "Pendiente de redactar.");
    }

    String transcript() throws Exception {
        StringBuilder out = new StringBuilder();
        JSONArray blocks = state.getJSONArray("blocks");
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject block = blocks.getJSONObject(i);
            out.append("[").append(time(block.getDouble("start"))).append(" – ")
                    .append(time(block.getDouble("end"))).append("]\n")
                    .append(block.optString("raw")).append("\n\n");
        }
        return out.toString().trim();
    }

    private static String time(double seconds) {
        long s = (long) seconds;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }
    /** For progress text: 3:25 / 8:03 on short videos; hours appear only when the video has them. */
    private static String shortTime(double x, double total) {
        long s = Math.max(0, (long) x);
        return total >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                             : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    void transcribe(YouTubeEngine.Status status) throws Exception {
        if (state.optBoolean("transcribed")) return;
        if (state.optString("method").equals("captions")) {
            List<YouTubeEngine.Suggestion> cues = YouTubeEngine.editorialCaptions(context, key, status);
            if (cues.isEmpty()) throw new IOException("No se encontraron subtítulos en español. Elige Whisper.");
            JSONArray blocks = new JSONArray();
            double a = -1, b = 0;
            StringBuilder text = new StringBuilder();
            JSONArray timed = new JSONArray();
            for (YouTubeEngine.Suggestion cue : cues) {
                if (a < 0) a = cue.a;
                if (cue.a - a >= 100 || text.length() > 2000) {
                    appendBlock(blocks, a, b, text.toString(), timed);
                    timed = new JSONArray();
                    text.setLength(0);
                    a = cue.a;
                }
                text.append(cue.text).append(' ');
                timed.put(timedCue(cue.a, cue.b, cue.text));
                b = Math.max(b, cue.b);
            }
            if (text.length() > 0) appendBlock(blocks, a, b, text.toString(), timed);
            state.put("timelineVersion", 1);
            state.put("duration", b);
            state.put("blocks", blocks);
            state.put("transcribed", true);
            save();
            return;
        }
        Uri uri;
        if (state.optBoolean("youtube")) {
            uri=Uri.fromFile(YouTubeEngine.editorialAudio(context,key,folder,status));
        } else {
            File saved=new File(folder,"local.media");
            uri=saved.isFile()?Uri.fromFile(saved):Uri.parse(key);
        }
        double measured;
        try (MediaMetadataRetriever meta = new MediaMetadataRetriever()) {
            meta.setDataSource(context, uri);
            measured = Long.parseLong(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000.0;
        }
        final double duration = state.optDouble("maxSeconds", 0) > 0 ? Math.min(measured, state.optDouble("maxSeconds")) : measured; // limit: checks only
        if (!Double.isFinite(duration) || duration <= 0) throw new IOException("Duración desconocida.");
        JSONArray blocks = state.getJSONArray("blocks");
        state.put("duration", duration);
        state.put("durationVerified", true);
        // Gemini listens to the class (much faster, better with Hebrew) when there is a key and internet,
        // unless the user chose the phone. Any failure falls back to Whisper below.
        String geminiKey = GeminiWriter.key(context);
        String mode = state.optString("writerChoice");
        boolean freeMode = FreeWriter.cloudMode(mode);
        boolean groqOk = ("free".equals(mode) || "groq".equals(mode)) && GroqSpeech.ready(context);
        boolean geminiOk = !geminiKey.isEmpty() && !"phone".equals(state.optString("writerChoice")) && !freeMode && GeminiWriter.online(context);
        // Gemini hears the class in five-minute parts; each part is saved the moment it is ready, so a pause, a crash
        // or a quota stop never makes it hear the same minutes again. Parts Gemini could not hear are heard by the
        // phone (Whisper), only those.
        org.json.JSONObject saved = state.optJSONObject("parts");
        if (blocks.length() == 0 && (groqOk || geminiOk || saved != null)) {
            if (saved == null) { saved = new org.json.JSONObject(); state.put("parts", saved); }
            final org.json.JSONObject parts = saved;
            java.util.Set<Integer> have = new java.util.HashSet<>();
            for (java.util.Iterator<String> it = parts.keys(); it.hasNext(); ) { String k = it.next(); if (k.matches("\\d+")) have.add(Integer.parseInt(k)); }
            java.util.Set<Integer> missing = null;
            boolean cuttable = !have.isEmpty();
            if (groqOk) {
                try {
                    missing = GroqSpeech.listenParts(context, uri, duration, language(), status, have, (p, lines) -> {
                        org.json.JSONArray arr = new org.json.JSONArray();
                        for (GeminiWriter.Line l : lines) arr.put(new org.json.JSONArray().put(l.start).put(l.text));
                        synchronized (EditorialProject.this) { parts.put(String.valueOf(p), arr); parts.put("by" + p, "groq"); save(); }
                    });
                    cuttable = true;
                } catch (java.io.InterruptedIOException | java.util.concurrent.CancellationException e) { throw e;
                } catch (Exception e) { state.put("geminiFailed", "Groq: " + String.valueOf(e.getMessage())); }
            } else if (geminiOk) {
                try {
                    missing = GeminiWriter.listenParts(context, geminiKey, uri, duration, glossary(), language(), status, have, (p, lines) -> {
                        org.json.JSONArray arr = new org.json.JSONArray();
                        for (GeminiWriter.Line l : lines) arr.put(new org.json.JSONArray().put(l.start).put(l.text));
                        synchronized (EditorialProject.this) { parts.put(String.valueOf(p), arr); parts.put("by" + p, "gemini"); save(); }
                    });
                    cuttable |= missing != null;
                } catch (java.io.InterruptedIOException e) { throw e;
                } catch (Exception e) { state.put("geminiFailed", String.valueOf(e.getMessage())); }
            }
            int count = GeminiWriter.parts(duration);
            // Audio Gemini can't take in parts and nothing heard yet: the older ways below (whole file, then phone).
            if (!cuttable) { state.remove("parts"); saved = null; }
            else {
            if (missing == null) { missing = new java.util.TreeSet<>(); for (int p = 0; p < count; p++) if (!parts.has(String.valueOf(p))) missing.add(p); }
            {
                // The phone hears only what is still missing.
                if (!missing.isEmpty() && !GeminiWriter.LAST_PART_ERROR.isEmpty()) state.put("geminiFailed", GeminiWriter.LAST_PART_ERROR);
                WhisperEngine.Model model = WhisperEngine.Model.valueOf(state.getString("model"));
                int n = 0;
                for (int p : missing) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
                    double a = GeminiWriter.partStart(p), b = GeminiWriter.partEnd(p, duration);
                    final String prefix = "Escuchando en el teléfono la parte " + (++n) + " de " + missing.size() + " pendientes del motor en línea"
                            + (state.optString("geminiFailed").isEmpty() ? "" : " (" + state.optString("geminiFailed") + ")") + " ";
                    status.set(prefix + "(0%)");
                    String raw = WhisperEngine.transcribe(context, uri, a, b, model, language(), x -> {
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\((\\d+)%\\)").matcher(x);
                        if (m.find()) status.set(prefix + "(" + m.group(1) + "%)");
                    });
                    org.json.JSONArray arr = new org.json.JSONArray();
                    for (Captions.Cue cue : Captions.parse(raw, b - a)) arr.put(new org.json.JSONArray().put(a + cue.start).put(cue.text));
                    parts.put(String.valueOf(p), arr); parts.put("by" + p, "whisper"); save();
                }
                // Everything heard: the parts become the class's blocks (the parts stay as the original copy).
                java.util.List<GeminiWriter.Line> lines = new java.util.ArrayList<>();
                for (int p = 0; p < count; p++) {
                    org.json.JSONArray arr = parts.optJSONArray(String.valueOf(p));
                    if (arr == null) continue;
                    for (int k = 0; k < arr.length(); k++) { org.json.JSONArray l = arr.getJSONArray(k); lines.add(new GeminiWriter.Line(l.getDouble(0), l.getString(1))); }
                }
                lines = GeminiWriter.join(lines);
                double a0 = -1, last = 0;
                StringBuilder text = new StringBuilder();
                JSONArray timed = new JSONArray();
                for (int i = 0; i < lines.size(); i++) {
                    GeminiWriter.Line l = lines.get(i);
                    double end = i + 1 < lines.size() ? Math.max(l.start + 0.5, lines.get(i + 1).start) : Math.min(duration, l.start + 6);
                    String clean = CaptionDictionary.applyText(l.text, state.optString("dictionary"), language());
                    if (a0 < 0) a0 = l.start;
                    if (l.start - a0 >= 90 || text.length() > 2000) { appendBlock(blocks, a0, last, text.toString(), timed); timed = new JSONArray(); text.setLength(0); a0 = l.start; }
                    text.append("[").append(time(l.start)).append("] ").append(clean).append('\n');
                    timed.put(timedCue(l.start, end, clean));
                    last = end;
                }
                if (text.length() > 0) appendBlock(blocks, a0, last, text.toString(), timed);
                if (blocks.length() > 0) {
                    java.util.Set<String> engines = new java.util.LinkedHashSet<>();
                    for (int p = 0; p < count; p++) { String engine = parts.optString("by" + p); if (!engine.isEmpty()) engines.add(engine); }
                    state.put("transcriber", engines.isEmpty() ? "whisper" : String.join("+", engines));
                    state.put("transcribed", true);
                    save();
                    return;
                }
            }
            }
        }
        // Audio that can't be cut: the whole-file way (Gemini), then the phone.
        if (blocks.length() == 0 && geminiOk && state.optJSONObject("parts") == null) {
            try {
                java.util.List<GeminiWriter.Line> lines = GeminiWriter.transcribe(context, geminiKey, uri, duration, glossary(), language(), status);
                double a0 = -1, last = 0;
                StringBuilder text = new StringBuilder();
                JSONArray timed = new JSONArray();
                for (int i = 0; i < lines.size(); i++) {
                    GeminiWriter.Line l = lines.get(i);
                    double end = i + 1 < lines.size() ? Math.max(l.start + 0.5, lines.get(i + 1).start) : Math.min(duration, l.start + 6);
                    String clean = CaptionDictionary.applyText(l.text, state.optString("dictionary"), language());
                    if (a0 < 0) a0 = l.start;
                    if (l.start - a0 >= 90 || text.length() > 2000) { appendBlock(blocks, a0, last, text.toString(), timed); timed = new JSONArray(); text.setLength(0); a0 = l.start; }
                    text.append("[").append(time(l.start)).append("] ").append(clean).append('\n');
                    timed.put(timedCue(l.start, end, clean));
                    last = end;
                }
                if (text.length() > 0) appendBlock(blocks, a0, last, text.toString(), timed);
                state.put("transcriber", "gemini"); state.remove("geminiFailed");
                state.put("transcribed", true);
                save();
                return;
            } catch (java.io.InterruptedIOException e) { throw e; }
            catch (Exception e) {
                state.put("blocks", new JSONArray()); blocks = state.getJSONArray("blocks");
                status.set("Gemini no pudo escuchar la clase (" + e.getMessage() + "). Se escucha en el teléfono…");
                state.put("geminiFailed", String.valueOf(e.getMessage()));
            }
        }
        if (blocks.length() == 0) state.put("timelineVersion", 1);
        double a = blocks.length() == 0 ? 0 : blocks.getJSONObject(blocks.length() - 1).getDouble("end");
        WhisperEngine.Model model = WhisperEngine.Model.valueOf(state.getString("model"));
        while (a + .02 < duration) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
            double b = Math.min(duration, a + 90);
            String why = state.optString("geminiFailed");
            String prefix = "Escuchando la clase en el teléfono" + (why.isEmpty() ? "" : " (Gemini: " + why + ")") + " · " + shortTime(a, duration) + " de " + shortTime(duration, duration) + " ";
            final int done = (int)Math.floor(100 * a / duration);
            status.set(prefix + "(" + done + "%)");
            final double blockStart = a, blockEnd = b;
            String raw = WhisperEngine.transcribe(context, uri, a, b, model, language(), s -> {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("Whisper: transcribiendo bloque \\((\\d+)%\\)").matcher(s);
                if (m.find()) {
                    double fraction = Math.min(100, Integer.parseInt(m.group(1))) / 100.0;
                    int overall = (int)Math.floor(100 * (blockStart + fraction * (blockEnd - blockStart)) / duration);
                    status.set(prefix + "(" + overall + "%)");
                } else status.set(prefix + s);
            });
            StringBuilder original = new StringBuilder();
            JSONArray timed = new JSONArray();
            for (Captions.Cue cue : Captions.parse(raw, b - a)) {
                original.append("[").append(time(a + cue.start)).append("] ").append(cue.text).append('\n');
                timed.put(timedCue(a + cue.start, a + cue.end, cue.text));
            }
            appendBlock(blocks, a, b, original.toString(), timed);
            save();
            a = b;
            status.set("Transcripción guardada (" + (int)Math.floor(100 * a / duration) + "%)");
        }
        state.put("transcribed", true);
        save();
    }

    /** Hebrew terms with their correct spelling, for Gemini (user's own words first). */
    private String glossary() {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String rules : language().equals("es") ? new String[]{state.optString("dictionary"), CaptionDictionary.DEFAULT_RULES} : new String[]{state.optString("dictionary")})
            for (String line : rules.split("\\r?\\n")) { int i = line.indexOf('='); if (i > 0) { String t = line.substring(i + 1).trim(); if (!t.isEmpty()) out.add(t); } }
        return String.join(", ", out);
    }

    private static void appendBlock(JSONArray blocks, double a, double b, String raw, JSONArray timed) throws JSONException {
        JSONObject item = new JSONObject();
        item.put("start", a);
        item.put("end", b);
        item.put("raw", raw.trim());
        item.put("timed", timed);
        blocks.put(item);
    }


    private static JSONObject timedCue(double a, double b, String text) throws JSONException {
        JSONObject cue = new JSONObject();
        cue.put("a", a);
        cue.put("b", b);
        cue.put("text", text);
        return cue;
    }

    static final class Timeline {
        final double duration;
        final List<YouTubeEngine.Suggestion> cues;
        Timeline(double duration, List<YouTubeEngine.Suggestion> cues) {
            this.duration = duration;
            this.cues = cues;
        }
    }

    /** A complete, chronological source transcript, never an AI-rewritten draft. */
    static Timeline savedTimeline(Context c, String url) {
        File parent = new File(c.getFilesDir(), "editorial");
        File[] folders = parent.listFiles(File::isDirectory);
        if (folders == null) return null;
        Arrays.sort(folders, (a,b) -> Long.compare(new File(b, "project.json").lastModified(),
                new File(a, "project.json").lastModified()));
        Timeline alternative = null;
        for (File folder : folders) {
            try {
                AtomicFile file = new AtomicFile(new File(folder, "project.json"));
                JSONObject data = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
                if (!data.optBoolean("transcribed") || !data.optBoolean("youtube")
                        || data.optInt("timelineVersion") != 1
                        || !YouTubeEngine.sameVideo(url, data.optString("source"))) continue;
                JSONArray blocks = data.getJSONArray("blocks");
                List<YouTubeEngine.Suggestion> cues = new ArrayList<>();
                double duration = data.optDouble("duration", 0);
                boolean complete = true;
                for (int i = 0; i < blocks.length(); i++) {
                    JSONObject block = blocks.getJSONObject(i);
                    JSONArray timed = block.optJSONArray("timed");
                    if (timed == null) { complete = false; break; }
                    duration = Math.max(duration, block.getDouble("end"));
                    for (int j = 0; j < timed.length(); j++) {
                        JSONObject cue = timed.getJSONObject(j);
                        double a = cue.getDouble("a"), b = cue.getDouble("b");
                        String text = cue.optString("text");
                        if (Double.isFinite(a) && Double.isFinite(b) && a >= 0 && b > a && !text.trim().isEmpty()) {
                            cues.add(new YouTubeEngine.Suggestion(a, b, text, 0));
                        }
                    }
                }
                if (!complete || cues.isEmpty() || !Double.isFinite(duration) || duration <= 0) continue;
                Timeline value = new Timeline(duration, cues);
                if (data.optString("method").equals("whisper")) return value;
                if (data.optBoolean("durationVerified") && alternative == null) alternative = value;
            } catch (Exception e) {
                android.util.Log.w("ClipStudio", "No se pudo reutilizar la transcripción", e);
            }
        }
        return alternative;
    }

    Timeline timeline() throws Exception {
        if(!state.optBoolean("transcribed"))throw new IOException("La conferencia aún no está transcrita.");
        List<YouTubeEngine.Suggestion> cues=new ArrayList<>();
        JSONArray blocks=state.getJSONArray("blocks");
        for(int i=0;i<blocks.length();i++) {
            JSONArray values=blocks.getJSONObject(i).optJSONArray("timed");
            if(values==null)throw new IOException("Esta transcripción antigua no tiene tiempos.");
            for(int j=0;j<values.length();j++) {
                JSONObject v=values.getJSONObject(j);
                double a=v.getDouble("a"),b=v.getDouble("b");
                if(b>a&&!v.optString("text").trim().isEmpty())cues.add(new YouTubeEngine.Suggestion(a,b,v.optString("text"),0));
            }
        }
        return new Timeline(state.optDouble("duration",0),cues);
    }

    String draft(boolean brief, YouTubeEngine.Status status) throws Exception {
        String mode = state.optString("writerChoice");
        if (!FreeWriter.cloudMode(mode)) return draftInternal(brief, status);
        FreeWriter free = FreeWriter.load(context, mode);
        if (!free.configured()) throw new EditorialProtocol.IncompleteException("configura una clave de IA gratuita");
        if (!GeminiWriter.online(context)) throw new EditorialProtocol.IncompleteException("sin conexión; se conserva el avance");
        free.progress(status);
        FreeWriter.ACTIVE.set(free);
        try { return draftInternal(brief, status); }
        finally { FreeWriter.ACTIVE.remove(); }
    }

    private String draftInternal(boolean brief, YouTubeEngine.Status status) throws Exception {
        final boolean freeMode = FreeWriter.ACTIVE.get() != null;
        if (!state.optBoolean("transcribed")) throw new IllegalStateException("Primero termina la transcripción.");
        String cached = text(brief ? "brief" : "full");
        if (STAMP.matcher(cached).find()) { // an older draft copied the transcript with times: write it again
            // Rebuild only the requested output; never erase the other document as a side effect.
            if(brief){state.put("briefs",new JSONArray());state.put("brief","");state.remove("bookletWork");}
            else{state.put("drafts",new JSONArray());state.put("full","");state.remove("editorialWork");}
            save(); cached = "";
        }
        if (!cached.trim().isEmpty()) return cached;
        if ("es".equals(language()) && state.has("editorialWork") && !"phone".equals(state.optString("writerChoice"))
                && !freeMode && (GeminiWriter.key(context).isEmpty() || !GeminiWriter.online(context)))
            throw new EditorialProtocol.IncompleteException("sin conexión o clave de Gemini; se conserva el avance");
        // Optional: the user's own Gemini key writes the whole class at once (book quality).
        String geminiKey = freeMode ? "" : GeminiWriter.key(context);
        if (freeMode || (!geminiKey.isEmpty() && !"phone".equals(state.optString("writerChoice")) && GeminiWriter.online(context))) {
            try {
                String full = text("full");
                if (full.trim().isEmpty()) {
                    StringBuilder all = new StringBuilder();
                    JSONArray bl = state.getJSONArray("blocks");
                    for (int i = 0; i < bl.length(); i++) all.append(prose(bl.getJSONObject(i).optString("raw"))).append("\n\n");
                    final boolean editorialSpanish = "es".equals(language());
                    final String source = editorialSpanish ? transcript() : all.toString();
                    if (editorialSpanish) full = freeMode && FreeWriter.ACTIVE.get().groqOnly() ? draftSpanishGroq(geminiKey, source, status) : draftSpanishWord(geminiKey, source, status);
                    else {
                        full = clean(ticking(status, "Redactando el Word con " + FreeWriter.label(state.optString("writerChoice", "gemini")), Math.round(source.length() * .8f), () -> GeminiWriter.full(geminiKey, source, glossary(),
                                WritingStyle.get(context) + "\n" + WordFeedback.hints(context), state.optString("title"), language())));
                        full = completed(geminiKey, source, full, "Word", status);
                    }
                    state.put("full", full); state.put("writer", freeMode ? state.optString("writerChoice") : "gemini");
                    if (editorialSpanish) { state.put("editorialProtocol", 1); state.remove("editorialWork"); }
                    save();
                }
                if (!brief) return full;
                final String written = full;
                int target = briefWords() > 0 ? briefWords() : Math.max(500, Math.round(written.trim().split("\\s+").length * .45f));
                if("es".equals(language()))return draftSpanishBooklet(geminiKey,written,status,freeMode&&FreeWriter.ACTIVE.get().groqOnly());
                String b = clean(ticking(status, "Preparando el folleto con " + FreeWriter.label(state.optString("writerChoice", "gemini")), target * 6, () -> GeminiWriter.brief(geminiKey, written, language(), briefWords())));
                // Without a page limit the folleto must keep every teaching too (with a limit, what doesn't fit goes red).
                if (briefWords() <= 0) b = completed(geminiKey, written, b, "folleto", status);
                state.put("brief", b); save();
                return b;
            } catch (java.util.concurrent.CancellationException e) { throw e; }
            catch (Exception e) {
                if (freeMode || "es".equals(language())) throw e;
                status.set("Gemini no disponible (" + e.getMessage() + "). Se redacta en el teléfono…");
            }
        }
        JSONArray blocks = state.getJSONArray("blocks");
        JSONArray drafts = state.getJSONArray("drafts");
        JSONArray briefs = state.getJSONArray("briefs");
        String dictionary = state.optString("dictionary");
        android.content.SharedPreferences writing = context.getSharedPreferences("writing", Context.MODE_PRIVATE);
        // Light writer (Qwen 1.7B) by default: ~2.5x faster and far less battery than the 4B model.
        boolean fine = writing.getBoolean("fineWriter", false);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < drafts.length(); i++) DraftCleaner.clean(drafts.optString(i), drafts.optString(i), seen);
        try (EditorialModel editor = EditorialModel.forWriting(context, status, !fine)) {
            state.put("writerEngine", editor.usesGemma() ? "gemma" : "qwen");
            // Faithful mode: the small AI only polishes short pieces; each answer is checked and,
            // if it strays, the cleaned words of the class are kept instead. Headings every ~4-5 minutes.
            String lang = language(), langWord = ClassLanguage.word(lang);
            String feedback = WordFeedback.shortHints(context);
            String carry = state.optString("carry", "");
            for (int i = drafts.length(); i < blocks.length(); i++) {
                // Blocks are cut every 90 s, often mid-sentence: the unfinished end moves to the next block.
                String joined = (carry + " " + prose(blocks.getJSONObject(i).optString("raw"))).trim();
                carry = "";
                if (i + 1 < blocks.length()) {
                    int cut = Math.max(Math.max(joined.lastIndexOf(". "), joined.lastIndexOf("? ")), Math.max(joined.lastIndexOf("! "), joined.lastIndexOf("… ")));
                    if (joined.matches("(?s).*[.!?…]['\"»”)]*$")) cut = -1;
                    else if (cut > 0 && joined.length() - cut < 600) { carry = joined.substring(cut + 2); joined = joined.substring(0, cut + 1); }
                }
                String raw = FaithfulWriter.tidy(joined, lang);
                final int section = i, sections = blocks.length();
                StringBuilder out = new StringBuilder();
                if (!raw.trim().isEmpty()) {
                    if (i % 3 == 0) {
                        StringBuilder topic = new StringBuilder(raw);
                        for (int k = i + 1; k < Math.min(blocks.length(), i + 3) && topic.length() < 2400; k++)
                            topic.append(' ').append(prose(blocks.getJSONObject(k).optString("raw")));
                        String src = topic.length() > 2400 ? topic.substring(0, 2400) : topic.toString();
                        status.set("Redactando el Word · sección " + (i + 1) + " de " + sections);
                        editor.onProgress(p -> { }, 20);
                        try {
                            String h = FaithfulWriter.heading(src, editor.polish("Escribe un subtítulo de 3 a 7 palabras, en " + langWord
                                    + ", que nombre el tema principal de este fragmento. Usa solo palabras e ideas del fragmento. Responde solo el subtítulo.", src, 24, lang));
                            if (!h.isEmpty()) out.append("## ").append(h).append("\n\n");
                        } catch (java.util.concurrent.CancellationException e) { throw e; }
                        catch (java.io.InterruptedIOException e) { throw e; }
                        catch (Exception ignored) { }
                    }
                    List<String> pieces = FaithfulWriter.chunks(raw, 110);
                    for (int c = 0; c < pieces.size(); c++) {
                        String piece = pieces.get(c);
                        final int pc = c, pn = pieces.size();
                        editor.onProgress(p -> status.set("Redactando el Word · sección " + (section + 1) + " de " + sections
                                + " (" + (100 * section + (100 * pc + p) / pn) / sections + "%)"), piece.length() / 3);
                        String polished = piece;
                        try {
                            String got = clean(editor.polish("Corrige este fragmento de una clase hablada para que se lea bien escrito, en " + langWord + ": "
                                    + "puntuación, mayúsculas, quita muletillas, repeticiones y frases cortadas. "
                                    + "NO resumas, NO agregues nada, NO cambies el sentido ni el orden, NO traduzcas. "
                                    + "Respeta estas grafías: " + dictionary + ". " + (feedback.isEmpty() ? "" : "Ten en cuenta: " + feedback + ". ")
                                    + "Devuelve solo el texto corregido.", piece, piece.length() / 3 + 60, lang));
                            if (FaithfulWriter.faithful(piece, got)) { polished = got.replaceAll("\\s*\\n+\\s*", " "); state.put("piecesPolished", state.optInt("piecesPolished") + 1); }
                            else state.put("piecesKept", state.optInt("piecesKept") + 1);
                        } catch (java.util.concurrent.CancellationException e) { throw e; }
                        catch (java.io.InterruptedIOException e) { throw e; }
                        catch (Exception ignored) { }
                        out.append(polished).append("\n\n");
                    }
                }
                drafts.put(DraftCleaner.clean(out.toString().trim(), raw, seen));
                state.put("carry", carry);
                save();
                status.set("Redactando el Word · sección " + (i + 1) + " de " + blocks.length() + " lista (" + (100 * drafts.length() / blocks.length()) + "%)");
            }
            String full = FaithfulWriter.onlyScript(join(drafts), lang);
            state.put("full", full);
            state.put("reviewedByModel", true);
            save();
            if (!brief) return full;
            // Each part keeps its ideas WITH their explanations. With a page limit, every part gets its share;
            // without one, about 40% of its length. No second "merge" pass that would squeeze it again.
            int budget = briefWords();
            int totalWords = 0;
            for (int i = 0; i < drafts.length(); i++) totalWords += FaithfulWriter.count(drafts.optString(i));
            for (int i = briefs.length(); i < drafts.length(); i++) {
                final int part = i, parts = drafts.length();
                status.set("Preparando el folleto · parte " + (i + 1) + " de " + parts);
                editor.onProgress(p -> status.set("Preparando el folleto · parte " + (part + 1) + " de " + parts
                        + " (" + (100 * part + p) / parts + "%)"), 120);
                String value = drafts.optString(i);
                String body = value.replaceAll("(?m)^##.*$", "").trim();
                int words = FaithfulWriter.count(body);
                int share = budget > 0 ? Math.max(40, (int) Math.round((double) budget * words / Math.max(1, totalWords))) : 0;
                int target = Math.max(70, Math.min(260, Math.round(words * 0.4f)));
                String summary = body.isEmpty() ? "" : clean(editor.generate(
                        "Escribe en " + ClassLanguage.word(language()) + " un resumen de hasta " + target + " palabras de esta parte de una clase. "
                                + "Cada enseñanza va con su explicación: el porqué, la prueba o el ejemplo que la sostiene, para que se entienda sin haber escuchado la clase. "
                                + "Si no cabe todo, quita ideas secundarias completas; nunca la explicación de una idea que sí incluyes. "
                                + "No agregues información ni citas. Responde solo el texto.", body, target * 2 + 60));
                java.util.regex.Matcher heading = java.util.regex.Pattern.compile("(?m)^##\\s*(.+)$").matcher(value);
                // Over the page limit: nothing is dropped; what does not fit goes in red ("!! ") for the person to decide.
                if (share > 0 && FaithfulWriter.count(summary) > share * 1.1) {
                    String[] sentences = summary.split("(?<=[.!?…])\\s+");
                    StringBuilder keep = new StringBuilder(), extra = new StringBuilder();
                    int n = 0;
                    for (String sentence : sentences) {
                        if (n < share || keep.length() == 0) { keep.append(sentence).append(' '); n += FaithfulWriter.count(sentence); }
                        else extra.append(sentence).append(' ');
                    }
                    summary = keep.toString().trim() + (extra.length() > 0 ? "\n\n!! " + extra.toString().trim() : "");
                }
                String withHeading = heading.find() && !summary.isEmpty() ? "## " + heading.group(1).trim() + "\n\n" + summary : summary;
                briefs.put(withHeading);
                save();
            }
            StringBuilder joined = new StringBuilder();
            for (int i = 0; i < briefs.length(); i++) {
                String part = briefs.optString(i).trim();
                if (!part.isEmpty()) joined.append(part).append("\n\n");
            }
            if (joined.length() == 0) throw new IOException("No hay contenido para el folleto.");
            String result = FaithfulWriter.onlyScript(DraftCleaner.clean(joined.toString().trim(), join(drafts), new java.util.HashSet<>(), 6), language());
            state.put("brief", result);
            save();
            return result;
        }
    }

    /** Most words the folleto may have, from Ajustes › Diseño del folleto (0 = no limit). */
    /**
     * Gemini answers in one go (one to several minutes, with nothing to count meanwhile): the status says how long it
     * has been writing every 15 s, so the screen never sits on the same frozen line.
     */
    private static String ticking(YouTubeEngine.Status status, String what, int expectedChars, java.util.concurrent.Callable<String> call) throws Exception {
        // Gemini's answer arrives in pieces: how much is written against how long it should be is the percent.
        status.set(what + " (0%)");
        final int[] shown = {0};
        GeminiWriter.PROGRESS.set(chars -> {
            int p = (int) Math.min(99, Math.round(100.0 * chars / Math.max(1, expectedChars)));
            if (p == shown[0]) return;
            shown[0] = p;
            try { status.set(what + " (" + p + "%)"); } catch (RuntimeException e) { throw e; }
        });
        try { String r = call.call(); status.set(what + " (100%)");
            // Gemini stopped before the end (too long, blocked, connection cut): kept, but marked so it is said.
            WAS_CUT.set(GeminiWriter.cutShort() ? GeminiWriter.FINISH.get() : null);
            return r; }
        finally { GeminiWriter.PROGRESS.remove(); }
    }

    /**
     * Gemini compares the document with what was said and the teachings left out are put back, each after the
     * paragraph it belongs to (written only from the class). Sentences the class never said are listed for review.
     * A failed check keeps the document as it was (never worse).
     */
    private String completed(String key, String source, String doc, String what, YouTubeEngine.Status status) {
        try { String cut = WAS_CUT.get(); WAS_CUT.remove(); if (cut != null) state.put("cut" + what, cut); else state.remove("cut" + what); } catch (Exception ignored) { }
        try {
            String line = "Revisando que no falte ninguna enseñanza en el " + what + "…";
            status.set(line);
            // Streamed, so a pause stops it right away instead of waiting for Gemini's whole answer.
            GeminiWriter.PROGRESS.set(chars -> status.set(line));
            org.json.JSONObject r;
            try { r = GeminiWriter.review(key, source, doc, language()); } finally { GeminiWriter.PROGRESS.remove(); }
            JSONArray missing = r.optJSONArray("missing"), invented = r.optJSONArray("invented");
            // Each teaching put back is checked against the class itself: one whose words the class didn't say is
            // left out (the check could invent too).
            JSONArray kept = new JSONArray(); int dropped = 0;
            if (missing != null) for (int i = 0; i < missing.length(); i++) {
                org.json.JSONObject m = missing.optJSONObject(i);
                if (m != null && said(m.optString("text"), source)) kept.put(m); else dropped++;
            }
            missing = kept;
            state.put("review" + what, new org.json.JSONObject().put("added", missing.length()).put("dropped", dropped)
                    .put("complete", !GeminiWriter.cutShort())
                    .put("invented", invented == null ? new JSONArray() : invented));
            if (missing.length() == 0) return doc;
            status.set("Agregando " + missing.length() + (missing.length() == 1 ? " parte que faltaba" : " partes que faltaban") + " al " + what + "…");
            return clean(insertMissing(doc, missing));
        } catch (java.util.concurrent.CancellationException e) { throw e;
        } catch (Exception e) {
            // The check could not finish: the document stays as it was, and the screen says it was not checked.
            try { state.put("review" + what, new org.json.JSONObject().put("complete", false).put("error", String.valueOf(e.getMessage()))); } catch (Exception ignored) { }
            return doc; }
    }
    /** Groq's free token window is much smaller than a long lecture. Keep every block, map all
     * sections first, and persist each analysis, draft and local audit. No global audit is claimed. */
    private String draftSpanishGroq(String key, String source, YouTubeEngine.Status status) throws Exception {
        String style = WritingStyle.editorialHints(context), title = state.optString("title"), dictionary = glossary();
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(("groq-sections-v2\n" + source + "\n" + style + "\n" + title + "\n" + dictionary).getBytes(StandardCharsets.UTF_8));
        StringBuilder fingerprint = new StringBuilder();
        for (byte b : digest) fingerprint.append(String.format(Locale.ROOT, "%02x", b & 255));
        JSONObject work = state.optJSONObject("editorialWork");
        if (work == null || !fingerprint.toString().equals(work.optString("fingerprint"))) {
            work = new JSONObject().put("fingerprint", fingerprint.toString()).put("sections", new JSONObject());
            state.put("editorialWork", work); save();
        }
        JSONObject cache = work.getJSONObject("sections");
        JSONArray blocks = state.getJSONArray("blocks");
        List<JSONArray> inputs = new ArrayList<>();
        List<String> sources = new ArrayList<>();
        JSONArray input = new JSONArray();
        StringBuilder section = new StringBuilder();
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject block = blocks.getJSONObject(i);
            String raw = block.optString("raw");
            if (input.length() > 0 && section.length() + raw.length() > 2800) {
                inputs.add(input); sources.add(section.toString()); input = new JSONArray(); section = new StringBuilder();
            }
            input.put(new JSONObject().put("id", i + 1).put("text", STAMP.matcher(raw).replaceAll("").trim()));
            section.append("[").append(time(block.getDouble("start"))).append(" – ").append(time(block.getDouble("end"))).append("]\n").append(raw).append("\n\n");
        }
        if (input.length() > 0) { inputs.add(input); sources.add(section.toString()); }
        int count = inputs.size();
        if (count == 0) throw new IOException("No hay bloques transcritos.");
        StringBuilder outline = new StringBuilder();
        for (int i = 0; i < count; i++) {
            String id = String.valueOf(i);
            JSONObject part = cache.optJSONObject(id);
            if (part == null) { part = new JSONObject(); cache.put(id, part); }
            JSONObject map = part.optJSONObject("map");
            if (map == null) {
                status.set("Groq · 1 de 3 · Analizando sección " + (i+1) + " de " + count + " (" + (100*i/(3*count)) + "%)");
                map = recoverEditorialMap(key, inputs.get(i), part, status);
            } else {
                try { validateMap(inputs.get(i), map); }
                catch(Exception invalid) { map = recoverEditorialMap(key, inputs.get(i), part, status); }
            }
            JSONArray rows = map.getJSONArray("blocks");
            String hint = "";
            for (int j=0;j<rows.length() && hint.isEmpty();j++) {
                JSONArray items=rows.getJSONObject(j).getJSONArray("items");
                if (items.length()>0) hint=items.getJSONObject(0).optString("idea");
            }
            if (!hint.isEmpty()) outline.append(i+1).append(": ").append(hint.substring(0,Math.min(100,hint.length()))).append('\n');
        }
        String overview=outline.toString();
        if (overview.length()>1600) overview=overview.substring(0,1600);
        StringBuilder combined = new StringBuilder();
        JSONArray missing=new JSONArray(), invented=new JSONArray(), doubts=new JSONArray(), mapUnresolved=new JSONArray();
        for (int i=0;i<count;i++) {
            JSONObject part=cache.getJSONObject(String.valueOf(i));
            JSONObject map=part.getJSONObject("map");
            JSONArray unresolved=EditorialMapRecovery.unresolved(map);
            for(int u=0;u<unresolved.length();u++)mapUnresolved.put(unresolved.getInt(u));
            String raw=sources.get(i), plan=map.toString();
            final int iForStatus=i+1;
            JSONArray rows=map.getJSONArray("blocks");
            boolean substance=false;
            for (int j=0;j<rows.length();j++) if (!"circunstancial".equals(rows.getJSONObject(j).getString("kind"))) substance=true;
            String doc=part.optString("draft");
            if (!part.has("draft")) {
                status.set("Groq · 2 de 3 · Redactando sección " + (i+1) + " de " + count + " (" + (100*(count+2*i)/(3*count)) + "%)");
                if (substance) {
                    String contextStyle=style+"\nEs la sección "+(i+1)+" de "+count+" de un mismo capítulo. Conserva el hilo narrativo y todas las enseñanzas de ESTA fuente. No introduzcas ni concluyas artificialmente cada sección. No repitas el título. El mapa general es solo orientación. No copies sus frases, fuentes o hechos de otras secciones. Continúa el argumento de este fragmento sin recapitulaciones.\nMapa general orientativo (no copiar):\n"+overview;
                    doc=EditorialProtocol.typography(clean(GeminiWriter.full(key,raw,dictionary,contextStyle,title,"es",plan)));
                    if (doc.trim().isEmpty()) throw new IOException("Groq devolvió una sección vacía.");
                }
                part.put("draft",doc); save();
            }
            JSONObject review=part.optJSONObject("review");
            String marked=part.optString("marked");
            if (review==null || !review.optBoolean("complete")) {
                status.set("Groq · 3 de 3 · Auditando sección "+(i+1)+" de "+count+" ("+(100*(count+2*i+1)/(3*count))+"%)");
                marked=auditAndRepair(key,raw,doc,plan,message -> status.set("Groq · auditando sección "+(iForStatus)+": "+message));
                review=state.optJSONObject("reviewWord");
                if (review==null || !review.optBoolean("complete")) {
                    save(); throw new EditorialProtocol.IncompleteException("Groq: auditoría de sección "+(i+1)+": "+(review==null?"sin respuesta":review.optString("error")));
                }
                part.put("review",review).put("marked",marked); save();
            }
            for (String name:new String[]{"missing","invented","doubts"}) {
                JSONArray items=review.getJSONArray(name), dest=name.equals("missing")?missing:name.equals("invented")?invented:doubts;
                for (int j=0;j<items.length();j++) dest.put(items.get(j));
            }
            if (!marked.trim().isEmpty()) {
                combined.append(marked.trim()).append("\n\n");

            }
        }
        if (combined.toString().trim().isEmpty()) throw new IOException("No se obtuvo contenido editorial.");
        EditorialQuality.Result globalQuality=EditorialQuality.inspect(source,combined.toString());
        for(EditorialQuality.Finding finding:globalQuality.findings)doubts.put(new JSONObject().put("paragraph",finding.paragraph).put("reason",finding.reason).put("time","Cotejar con la fuente"));
        state.put("reviewWord",new JSONObject().put("complete",true)
                .put("verified",false).put("scope","sections").put("sections",count).put("mapUnresolved",mapUnresolved)
                .put("missing",missing).put("invented",invented).put("doubts",doubts).put("added",0)
                .put("error","Auditoría por secciones; falta comprobación global del capítulo."));
        save();
        return globalQuality.text;
    }

    /** Three durable roles: map the original, write with the original and map, audit against both. */
    private String draftSpanishWord(String key, String source, YouTubeEngine.Status status) throws Exception {
        try {
            String style = WritingStyle.editorialHints(context), title = state.optString("title"), dictionary = glossary();
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(("editorial-v3\n" + source + "\n" + style + "\n" + title + "\n" + dictionary).getBytes(StandardCharsets.UTF_8));
            StringBuilder fingerprint = new StringBuilder();
            for (byte b : digest) fingerprint.append(String.format(Locale.ROOT, "%02x", b & 255));
            JSONObject work = state.optJSONObject("editorialWork");
            if (work == null || !fingerprint.toString().equals(work.optString("fingerprint"))) {
                work = new JSONObject().put("fingerprint", fingerprint.toString());
                state.put("editorialWork", work);
                save();
            }
            JSONArray input = new JSONArray(), blocks = state.getJSONArray("blocks");
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject b = blocks.getJSONObject(i);
                input.put(new JSONObject().put("id", i + 1).put("text", STAMP.matcher(b.optString("raw")).replaceAll("").trim()));
            }
            JSONObject map = work.optJSONObject("map");
            if (map == null) {
                String step = "1 de 3 · Analizando todas las enseñanzas…";
                status.set(step);
                GeminiWriter.PROGRESS.set(chars -> status.set(step));
                try { map = recoverEditorialMap(key, input, work, status); } finally { GeminiWriter.PROGRESS.remove(); }
            } else {
                try { validateMap(input, map); }
                catch(Exception invalid) { map = recoverEditorialMap(key,input,work,status); }
            }
            final String plan = map.toString();
            String doc = work.optString("draft");
            if (doc.trim().isEmpty()) {
                doc = EditorialProtocol.typography(clean(ticking(status, "2 de 3 · Redactando el capítulo", Math.round(source.length() * .8f),
                        () -> GeminiWriter.full(key, source, dictionary, style, title, language(), plan))));
                if (doc.trim().isEmpty()) throw new IOException("La redacción quedó vacía.");
                work.put("draft", doc); save();
            }
            status.set("3 de 3 · Comprobando la fidelidad editorial…");
            String marked = auditAndRepair(key, source, doc, plan, status);
            JSONObject review = state.optJSONObject("reviewWord");
            if (review == null || !review.optBoolean("complete")) {
                save(); throw new EditorialProtocol.IncompleteException("la auditoría no terminó: "+(review==null?"sin respuesta":review.optString("error")));
            }
            return marked;
        } catch (java.util.concurrent.CancellationException ex) { throw ex; }
        catch (InterruptedIOException ex) { throw ex; }
        catch (EditorialProtocol.IncompleteException ex) { throw ex; }
        catch (Exception ex) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
            throw new EditorialProtocol.IncompleteException(String.valueOf(ex.getMessage()));
        }
    }

    /** Reuse valid rows and ask only for missing/invalid source blocks. */
    private JSONObject recoverEditorialMap(String key, JSONArray input, JSONObject checkpoint, YouTubeEngine.Status status) throws Exception {
        JSONObject rows=checkpoint.optJSONObject("mapRows");
        if(rows==null){rows=new JSONObject();checkpoint.put("mapRows",rows);}
        JSONObject candidate=checkpoint.optJSONObject("map");
        if(candidate==null && !checkpoint.optBoolean("mapInitialFetched")){
            try { candidate=GeminiWriter.analyzeWord(key,input); }
            catch(JSONException malformed) { candidate=new JSONObject().put("blocks",new JSONArray()); }
            checkpoint.put("mapCandidate",candidate).put("mapInitialFetched",true);save();
        }else if(candidate==null)candidate=checkpoint.optJSONObject("mapCandidate");
        JSONObject map=EditorialMapRecovery.recover(input,candidate,rows,one->{
            status.set("Analizando sección · corrigiendo cita del bloque "+one.getJSONObject(0).getInt("id")+"; avance guardado.");
            return GeminiWriter.analyzeWord(key,one);
        },this::save);
        validateMap(input,map);
        checkpoint.put("map",map);checkpoint.remove("mapCandidate");checkpoint.remove("mapRows");checkpoint.remove("mapInitialFetched");save();
        return map;
    }

    /** Every original block must be represented; evidence must belong to that same block. */
    static void validateMap(JSONArray input, JSONObject map) throws Exception {
        JSONArray rows = map.getJSONArray("blocks");
        if (rows.length() != input.length()) throw new IOException("El mapa editorial omitió bloques de la clase.");
        for (int i = 0; i < input.length(); i++) {
            JSONObject row = rows.getJSONObject(i), original = input.getJSONObject(i);
            if (row.getInt("id") != original.getInt("id")) throw new IOException("El mapa editorial está desordenado.");
            String kind = row.getString("kind");
            if (!kind.equals("contenido") && !kind.equals("circunstancial") && !kind.equals("duda"))
                throw new IOException("Clasificación editorial desconocida.");
            JSONArray items = row.getJSONArray("items");
            if (row.optBoolean("unresolved") && (!"duda".equals(kind) || items.length()!=0))
                throw new IOException("Bloque pendiente mal identificado.");
            if (kind.equals("contenido") && items.length() == 0) throw new IOException("Faltan enseñanzas en el mapa.");
            for (int j = 0; j < items.length(); j++) {
                JSONObject item = items.getJSONObject(j);
                if (!EditorialProtocol.literal(original.getString("text"), item.getString("quote")))
                    throw new IOException("El mapa contiene una cita sin respaldo en su bloque.");
                if (item.getString("idea").trim().isEmpty()) throw new IOException("Enseñanza editorial vacía.");
            }
        }
    }

    private String applyEditorialEdits(String doc, String source, JSONObject review, JSONArray edits, boolean transcriptAnchor) throws Exception {
        if (edits.length() == 0 || edits.length() > 12) return null;
        String candidate = doc;
        Set<String> used = new HashSet<>();
        JSONArray inventions = review.getJSONArray("invented");
        for (int i = 0; i < edits.length(); i++) {
            JSONObject edit = edits.getJSONObject(i);
            String old = edit.getString("old"), replacement = edit.getString("replacement").trim(), quote = edit.getString("source");
            if (!used.add(old) || EditorialProtocol.replaceUnique(doc, old, old) == null) return null;
            if (replacement.isEmpty()) {
                boolean flagged = false;
                for (int j = 0; j < inventions.length(); j++) if (old.equals(inventions.getString(j))) flagged = true;
                if (!flagged) return null;
            } else if (!EditorialProtocol.literal(EditorialQuality.sourceText(source),quote) || (transcriptAnchor && evidenceTime(quote).isEmpty())) return null;
            candidate = EditorialProtocol.replaceUnique(candidate, old, EditorialProtocol.typography(replacement));
            if (candidate == null) return null;
        }
        return candidate.trim().isEmpty() ? null : clean(candidate);
    }

    /** A durable booklet run uses the finished Word as its only source. The Word audit is never overwritten. */
    private String draftSpanishBooklet(String key,String written,YouTubeEngine.Status status,boolean bounded)throws Exception{
        int words=briefWords();
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(("booklet-v2\n"+written+"\n"+words+"\n"+bounded+"\n"+state.optString("writerChoice")).getBytes(StandardCharsets.UTF_8));
        StringBuilder fingerprint=new StringBuilder();
        for(byte b:hash)fingerprint.append(String.format(Locale.ROOT,"%02x",b&255));
        JSONObject work=state.optJSONObject("bookletWork");
        if(work==null||!fingerprint.toString().equals(work.optString("fingerprint"))){
            work=new JSONObject().put("fingerprint",fingerprint.toString()).put("parts",new JSONObject());
            state.put("bookletWork",work);save();
        }
        JSONObject parts=work.getJSONObject("parts");
        boolean segmented=bounded||!EditorialProtocol.redParagraphs(written).isEmpty();
        List<String> sections=segmented?EditorialQuality.sections(written,2200):Collections.singletonList(written);
        int totalWords=Math.max(1,written.trim().split("\\s+").length);
        StringBuilder result=new StringBuilder();
        JSONArray missing=new JSONArray(),invented=new JSONArray(),doubts=new JSONArray();
        for(int i=0;i<sections.size();i++){
            String source=sections.get(i),index=String.valueOf(i);
            JSONObject part=parts.optJSONObject(index);
            if(part==null){part=new JSONObject();parts.put(index,part);}
            String finalText=part.optString("text");
            JSONObject review=part.optJSONObject("review");
            if(review==null||!review.optBoolean("complete")){
                status.set("Preparando el folleto · sección "+(i+1)+" de "+sections.size()+" ("+(100*i/sections.size())+"%)");
                if(source.startsWith("!! ")&&segmented){
                    // Do not turn unresolved text into apparently certain content.
                    finalText=source;
                    review=new JSONObject().put("complete",true).put("verified",false).put("missing",new JSONArray()).put("invented",new JSONArray())
                            .put("doubts",new JSONArray().put(new JSONObject().put("paragraph",source).put("reason","Duda conservada del Word").put("time","Cotejar con la fuente")));
                }else{
                    int share=words<=0?0:Math.max(1,(int)Math.round((double)words*source.trim().split("\\s+").length/totalWords));
                    String doc=part.optString("draft");
                    if(doc.trim().isEmpty()){
                        doc=EditorialProtocol.typography(clean(GeminiWriter.briefSection(key,source,share,i+1,sections.size())));
                        part.put("draft",doc);save();
                    }
                    finalText=auditAndRepair(key,source,doc,"",status,"reviewfolleto");
                    review=state.optJSONObject("reviewfolleto");
                    if(review==null||!review.optBoolean("complete"))throw new EditorialProtocol.IncompleteException("auditoría del folleto pendiente; se conserva el Word");
                }
                part.put("text",finalText).put("review",review);save();
            }
            for(String name:new String[]{"missing","invented","doubts"}){
                JSONArray items=review.getJSONArray(name),dest=name.equals("missing")?missing:name.equals("invented")?invented:doubts;
                for(int j=0;j<items.length();j++)dest.put(items.get(j));
            }
            if(!finalText.trim().isEmpty())result.append(finalText.trim()).append("\n\n");
        }
        if(result.toString().trim().isEmpty())throw new EditorialProtocol.IncompleteException("folleto vacío");
        state.put("reviewfolleto",new JSONObject().put("complete",true).put("verified",false).put("scope","word").put("missing",missing).put("invented",invented).put("doubts",doubts).put("added",0));
        state.put("brief",result.toString().trim());state.remove("bookletWork");save();
        return state.getString("brief");
    }

    /** Same bounded correction loop for every cloud provider. Never trust an unaudited replacement. */
    private String auditAndRepair(String key,String source,String doc,String plan,YouTubeEngine.Status status)throws Exception{
        return auditAndRepair(key,source,doc,plan,status,"reviewWord");
    }
    private String auditAndRepair(String key,String source,String doc,String plan,YouTubeEngine.Status status,String reviewKey)throws Exception{
        String marked=completedWord(key,source,doc,plan,status,reviewKey);
        JSONObject first=state.optJSONObject(reviewKey);
        if(first==null||!first.optBoolean("complete"))return marked;
        int before=editorialIssues(first);
        if(before==0)return marked;
        try{
            status.set("Corrigiendo fragmentos señalados; se conserva el borrador anterior…");
            JSONObject edits=GeminiWriter.repairWord(key,source,doc,plan,first);
            String candidate=applyEditorialEdits(doc,source,first,edits.getJSONArray("changes"),"reviewWord".equals(reviewKey));
            if(candidate!=null&&!candidate.equals(doc)){
                String revised=completedWord(key,source,candidate,plan,status,reviewKey);
                JSONObject check=state.optJSONObject(reviewKey);
                if(check!=null&&check.optBoolean("complete")&&editorialIssues(check)<before
                        && check.getJSONArray("invented").length()<=first.getJSONArray("invented").length()
                        && check.getJSONArray("missing").length()<=first.getJSONArray("missing").length()
                        && check.getJSONArray("doubts").length()<=first.getJSONArray("doubts").length()){
                    check.put("corrected",true);save();return revised;
                }
            }
        }catch(java.util.concurrent.CancellationException e){throw e;}
        catch(InterruptedIOException e){throw e;}
        catch(Exception e){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Redacción pausada.");
            first.put("correctionError",e.getClass().getSimpleName());
        }
        state.put(reviewKey,first);save();return marked;
    }
    private static int editorialIssues(JSONObject review)throws JSONException{
        return review.getJSONArray("missing").length()+review.getJSONArray("invented").length()+review.getJSONArray("doubts").length();
    }

    /** Report missing content rather than append paragraphs written by the auditing model. */
    private String completedWord(String key, String source, String doc, String plan, YouTubeEngine.Status status,String reviewKey) {
        WAS_CUT.remove();
        state.remove("reviewWord".equals(reviewKey)?"cutWord":"cutfolleto");
        JSONArray missing = new JSONArray(), doubts = new JSONArray(), invented = new JSONArray();
        boolean complete = false;
        EditorialQuality.Result quality=EditorialQuality.inspect(source,doc);
        String marked = quality.text, failure = "";
        try {
            String line = "Comprobando la fidelidad editorial del "+("reviewWord".equals(reviewKey)?"Word":"folleto")+"…";
            status.set(line);
            GeminiWriter.PROGRESS.set(chars -> status.set(line));
            JSONObject r;
            try { r = GeminiWriter.reviewWord(key, source, quality.text, plan); } finally { GeminiWriter.PROGRESS.remove(); }
            JSONArray m = r.getJSONArray("missing"), inv = r.getJSONArray("invented"), d = r.getJSONArray("doubts");
            for (int i = 0; i < m.length(); i++) {
                JSONObject item = m.getJSONObject(i);
                String quote = item.getString("source");
                String when = evidenceTime(quote);
                if(!EditorialProtocol.literal(EditorialQuality.sourceText(source),quote)){
                    doubts.put(new JSONObject().put("paragraph",quote).put("reason","El hallazgo de omisión no tiene respaldo literal en esta sección: "+item.optString("reason")).put("time","Cotejar con la fuente"));
                    continue;
                }
                missing.put(new JSONObject().put("source", quote).put("reason", item.optString("reason"))
                        .put("time", when.isEmpty() ? "Sin respaldo literal: verificar" : when));
            }
            for (int i = 0; i < inv.length(); i++) {
                String paragraph = inv.getString(i);
                if (paragraph.trim().isEmpty()) throw new IOException("Hallazgo editorial vacío.");
                invented.put(paragraph);
                marked = EditorialProtocol.mark(marked, paragraph);
            }
            for (int i = 0; i < d.length(); i++) {
                JSONObject item = d.getJSONObject(i);
                String paragraph = item.getString("paragraph");
                if (paragraph.trim().isEmpty()) throw new IOException("Duda editorial vacía.");
                String when = evidenceTime(item.optString("source"));
                doubts.put(new JSONObject().put("paragraph", paragraph).put("reason", item.optString("reason"))
                        .put("time", when.isEmpty() ? "Minuto por confirmar" : when));
                marked = EditorialProtocol.mark(marked, paragraph);
            }
            complete = true;
        } catch (java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) { failure = String.valueOf(e.getMessage()); }
        for(EditorialQuality.Finding finding:quality.findings)try{
            doubts.put(new JSONObject().put("paragraph",finding.paragraph).put("reason",finding.reason).put("time","Cotejar con la fuente"));
        }catch(JSONException ignored){}
        for (String paragraph : EditorialProtocol.redParagraphs(marked)) {
            boolean exists = false;
            for (int i = 0; i < doubts.length(); i++) {
                JSONObject item = doubts.optJSONObject(i);
                if (item != null && EditorialProtocol.normalize(item.optString("paragraph").replaceFirst("^!! ", ""))
                        .equals(EditorialProtocol.normalize(paragraph))) { exists = true; break; }
            }
            if (!exists) try {
                String when = evidenceTime(paragraph);
                doubts.put(new JSONObject().put("paragraph", paragraph).put("reason", "Revisar fragmento marcado")
                        .put("time", when.isEmpty() ? "Minuto por confirmar" : when));
            } catch (JSONException ignored) { }
        }
        try {
            JSONArray mapUnresolved=plan.trim().isEmpty()?new JSONArray():EditorialMapRecovery.unresolved(new JSONObject(plan));
            state.put(reviewKey, new JSONObject().put("complete", complete)
                    .put("mapUnresolved",mapUnresolved)
                    .put("verified", complete && mapUnresolved.length()==0 && missing.length() == 0 && doubts.length() == 0 && invented.length() == 0)
                    .put("missing", missing).put("doubts", doubts).put("invented", invented)
                    .put("added", 0).put("error", failure));
        } catch (JSONException ignored) { }
        return marked;
    }

    /** Locate only a real, unique source interval; an AI-supplied time is never used. */
    private String evidenceTime(String quote) {
        JSONArray blocks = state.optJSONArray("blocks");
        if (blocks == null || quote == null || quote.trim().isEmpty()) return "";
        String found = "";
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject block = blocks.optJSONObject(i);
            if (block == null) continue;
            String raw = STAMP.matcher(block.optString("raw")).replaceAll("");
            if (!EditorialProtocol.supported(raw, quote)) continue;
            String inBlock = "";
            JSONArray timed = block.optJSONArray("timed");
            if (timed != null) for (int j = 0; j < timed.length(); j++) {
                JSONObject cue = timed.optJSONObject(j);
                if (cue == null || !EditorialProtocol.supported(cue.optString("text"), quote)) continue;
                double a = cue.optDouble("a", -1), b = cue.optDouble("b", -1);
                if (!Double.isFinite(a) || !Double.isFinite(b) || a < 0 || b < a) continue;
                String interval = time(a) + " a " + time(b);
                if (!inBlock.isEmpty() && !inBlock.equals(interval)) return "";
                inBlock = interval;
            }
            if (inBlock.isEmpty()) {
                double a = block.optDouble("start", -1), b = block.optDouble("end", -1);
                if (Double.isFinite(a) && Double.isFinite(b) && a >= 0 && b >= a) inBlock = time(a) + " a " + time(b);
            }
            if (!inBlock.isEmpty()) {
                if (!found.isEmpty() && !found.equals(inBlock)) return "";
                found = inBlock;
            }
        }
        return found;
    }

    /** Most of the longer words of this paragraph were said in the class (by their first letters, to allow for
     *  endings that change when the text is written up). */
    /** Set by ticking() when Gemini's answer came back cut; read where the document is finished. */
    static final ThreadLocal<String> WAS_CUT = new ThreadLocal<>();
    static boolean said(String text, String source) {
        java.util.Set<String> heard = new java.util.HashSet<>();
        for (String w : source.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (w.length() >= 4) heard.add(w.substring(0, Math.min(5, w.length())));
        int words = 0, found = 0;
        for (String w : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() < 4) continue;
            words++; if (heard.contains(w.substring(0, Math.min(5, w.length())))) found++;
        }
        return words > 0 && found >= Math.ceil(words * .6);
    }
    /** Each missing paragraph after the one whose first words Gemini named; unmatched ones at the end of the text. */
    static String insertMissing(String doc, JSONArray missing) {
        java.util.List<String> lines = new java.util.ArrayList<>(java.util.Arrays.asList(doc.split("\n", -1)));
        java.util.List<String> tail = new java.util.ArrayList<>();
        for (int i = 0; i < missing.length(); i++) {
            org.json.JSONObject m = missing.optJSONObject(i);
            if (m == null) continue;
            String text = m.optString("text").trim(), after = key(m.optString("after"));
            if (text.isEmpty()) continue;
            int at = -1;
            if (!after.isEmpty()) for (int k = 0; k < lines.size(); k++) if (key(lines.get(k)).startsWith(after)) { at = k; break; }
            if (at < 0) { tail.add(text); continue; }
            lines.add(at + 1, ""); lines.add(at + 2, text);
        }
        StringBuilder out = new StringBuilder(String.join("\n", lines).trim());
        for (String t : tail) out.append("\n\n").append(t);
        return out.toString();
    }
    /** First words, lowercase, letters only (to find a paragraph by how it starts). */
    private static String key(String s) {
        String[] w = s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N} ]", " ").trim().split("\\s+");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(5, w.length); i++) { if (b.length() > 0) b.append(' '); b.append(w[i]); }
        return b.toString();
    }

    private int briefWords() {
        BookletDesign.Design d = BookletDesign.load(context, state.optString("design"));
        return d.maxPages <= 0 ? 0 : Math.round(d.maxPages * d.wordsPerPage() * 0.85f);
    }

    private static final java.util.regex.Pattern STAMP = java.util.regex.Pattern.compile("\\[\\d{1,2}:\\d{2}(?::\\d{2})?\\]\\s*");
    /** What the writer sees: the spoken text as one flowing paragraph, corrected, without timestamps. */
    private String prose(String raw) {
        String text = STAMP.matcher(raw).replaceAll("").replaceAll("\\s*\\n\\s*", " ").trim();
        return CaptionDictionary.applyText(text, state.optString("dictionary"), language());
    }
    /** Small models sometimes copy timestamps; they never belong in the document. */
    private static String clean(String text) {
        return STAMP.matcher(text).replaceAll("").replaceAll("(?m)^\\s+$", "").trim();
    }

    private static String join(JSONArray array) {
        List<String> sections = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            String s = array.optString(i);
            if (!s.trim().isEmpty()) sections.add(s);
        }
        return String.join("\n\n", sections);
    }
}
