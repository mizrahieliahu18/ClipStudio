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
        context = c.getApplicationContext();
        key = source;
        folder = new File(context.getFilesDir(), "editorial/" + projectId(source, method, model));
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
            state.put("blocks", new JSONArray());
            state.put("timelineVersion", 1);
            state.put("drafts", new JSONArray());
            state.put("briefs", new JSONArray());
            save();
        }
    }

    static String projectId(String source, String method, WhisperEngine.Model model) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                (source + "\n" + method + "\n" + model.name()).getBytes(StandardCharsets.UTF_8));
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
                        data.optString("dictionary", "")));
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
        double duration;
        try (MediaMetadataRetriever meta = new MediaMetadataRetriever()) {
            meta.setDataSource(context, uri);
            duration = Long.parseLong(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000.0;
        }
        if (!Double.isFinite(duration) || duration <= 0) throw new IOException("Duración desconocida.");
        JSONArray blocks = state.getJSONArray("blocks");
        state.put("duration", duration);
        state.put("durationVerified", true);
        // Gemini listens to the class (much faster, better with Hebrew) when there is a key and internet,
        // unless the user chose the phone. Any failure falls back to Whisper below.
        String geminiKey = GeminiWriter.key(context);
        if (blocks.length() == 0 && !geminiKey.isEmpty() && !"phone".equals(state.optString("writerChoice")) && GeminiWriter.online(context)) {
            try {
                java.util.List<GeminiWriter.Line> lines = GeminiWriter.transcribe(context, geminiKey, uri, duration, glossary(), status);
                double a0 = -1, last = 0;
                StringBuilder text = new StringBuilder();
                JSONArray timed = new JSONArray();
                for (int i = 0; i < lines.size(); i++) {
                    GeminiWriter.Line l = lines.get(i);
                    double end = i + 1 < lines.size() ? Math.max(l.start + 0.5, lines.get(i + 1).start) : Math.min(duration, l.start + 6);
                    String clean = CaptionDictionary.applyText(l.text, state.optString("dictionary"));
                    if (a0 < 0) a0 = l.start;
                    if (l.start - a0 >= 90 || text.length() > 2000) { appendBlock(blocks, a0, last, text.toString(), timed); timed = new JSONArray(); text.setLength(0); a0 = l.start; }
                    text.append("[").append(time(l.start)).append("] ").append(clean).append('\n');
                    timed.put(timedCue(l.start, end, clean));
                    last = end;
                }
                if (text.length() > 0) appendBlock(blocks, a0, last, text.toString(), timed);
                state.put("transcriber", "gemini");
                state.put("transcribed", true);
                save();
                return;
            } catch (java.io.InterruptedIOException e) { throw e; }
            catch (Exception e) {
                state.put("blocks", new JSONArray()); blocks = state.getJSONArray("blocks");
                status.set("Gemini no pudo escuchar la clase (" + e.getMessage() + "). Se escucha en el teléfono…");
            }
        }
        if (blocks.length() == 0) state.put("timelineVersion", 1);
        double a = blocks.length() == 0 ? 0 : blocks.getJSONObject(blocks.length() - 1).getDouble("end");
        WhisperEngine.Model model = WhisperEngine.Model.valueOf(state.getString("model"));
        while (a + .02 < duration) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
            double b = Math.min(duration, a + 90);
            String prefix = "Escuchando la clase · " + shortTime(a, duration) + " de " + shortTime(duration, duration) + " ";
            final int done = (int)Math.floor(100 * a / duration);
            status.set(prefix + "(" + done + "%)");
            final double blockStart = a, blockEnd = b;
            String raw = WhisperEngine.transcribe(context, uri, a, b, model, s -> {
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
        for (String rules : new String[]{state.optString("dictionary"), CaptionDictionary.DEFAULT_RULES})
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
        if (!state.optBoolean("transcribed")) throw new IllegalStateException("Primero termina la transcripción.");
        String cached = text(brief ? "brief" : "full");
        if (STAMP.matcher(cached).find()) { // an older draft copied the transcript with times: write it again
            state.put("drafts", new JSONArray()); state.put("briefs", new JSONArray());
            state.put("full", ""); state.put("brief", ""); save(); cached = "";
        }
        if (!cached.trim().isEmpty()) return cached;
        // Optional: the user's own Gemini key writes the whole class at once (book quality).
        String geminiKey = GeminiWriter.key(context);
        if (!geminiKey.isEmpty() && !"phone".equals(state.optString("writerChoice")) && GeminiWriter.online(context)) {
            try {
                String full = text("full");
                if (full.trim().isEmpty()) {
                    StringBuilder all = new StringBuilder();
                    JSONArray bl = state.getJSONArray("blocks");
                    for (int i = 0; i < bl.length(); i++) all.append(prose(bl.getJSONObject(i).optString("raw"))).append("\n\n");
                    status.set("Redactando el Word con Gemini…");
                    full = clean(GeminiWriter.full(geminiKey, all.toString(), glossary(),
                            WritingStyle.get(context), state.optString("title")));
                    state.put("full", full); state.put("writer", "gemini"); save();
                }
                if (!brief) return full;
                status.set("Preparando el folleto con Gemini…");
                String b = clean(GeminiWriter.brief(geminiKey, full));
                state.put("brief", b); save();
                return b;
            } catch (java.util.concurrent.CancellationException e) { throw e; }
            catch (Exception e) {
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
        try (EditorialModel editor = new EditorialModel(context, status, !fine)) {
            for (int i = drafts.length(); i < blocks.length(); i++) {
                JSONObject block = blocks.getJSONObject(i);
                String raw = prose(block.optString("raw"));
                final int section = i, sections = blocks.length();
                final boolean strict = context.getSharedPreferences("writing", Context.MODE_PRIVATE).getBoolean("strict", false);
                status.set("Redactando el Word · sección " + (i + 1) + " de " + sections);
                editor.onProgress(p -> status.set("Redactando el Word · sección " + (section + 1) + " de " + sections
                        + " (" + (100 * section + p / (strict ? 2 : 1)) / sections + "%)"), raw.length() / 4);
                String result = "";
                if (!raw.trim().isEmpty()) {
                    result = editor.generate("Redacta este fragmento como sección de una conferencia escrita. "
                            + "Escríbelo como texto de libro en párrafos corridos: no copies la transcripción frase por frase, "
                            + "no incluyas tiempos ni marcas, corrige la gramática del habla oral. "
                            + "Conserva los argumentos, historias y ejemplos QUE ESTÁN EN LA FUENTE, sin resumir en exceso y sin agregar nada. "
                            + "Elimina muletillas, no inventes introducción ni cierre. Escribe párrafos completos. "
                            + "Incluye un subtítulo con ## solamente si hay un tema claramente nuevo. "
                            + "Diccionario de grafías (no son hechos): " + dictionary, raw, DraftCleaner.limit(raw));
                    if (strict) {
                    editor.onProgress(p -> status.set("Revisando fidelidad · sección " + (section + 1) + " de " + sections
                            + " (" + (100 * section + 50 + p / 2) / sections + "%)"), raw.length() / 4);
                    String previous = i > 0 ? drafts.optString(i - 1) : "";
                    if (previous.length() > 350) previous = previous.substring(previous.length() - 350);
                    result = editor.generate("Revisa la REDACCIÓN contra la FUENTE ORIGINAL. "
                            + "Elimina afirmaciones no sustentadas, recupera enseñanzas, ejemplos y argumentos omitidos, "
                            + "corrige solo errores evidentes de redacción; conserva grafías hebreas y marca dudas. "
                            + "No reproduzcas la sección anterior ni inventes enlaces. Devuelve la sección revisada completa, "
                            + "con subtítulo ## si procede. "
                            + "Diccionario de grafías: " + dictionary,
                            "FINAL DE LA SECCIÓN ANTERIOR (solo contexto):\n" + previous
                            + "\n\nFUENTE ORIGINAL:\n" + raw + "\n\nREDACCIÓN A REVISAR:\n" + result, 1200);
                    }
                }
                drafts.put(DraftCleaner.clean(clean(result), raw, seen));
                save();
                status.set("Redactando el Word · sección " + (i + 1) + " de " + blocks.length() + " lista (" + (100 * drafts.length() / blocks.length()) + "%)");
            }
            String full = join(drafts);
            state.put("full", full);
            state.put("reviewedByModel", true);
            save();
            if (!brief) return full;
            for (int i = briefs.length(); i < drafts.length(); i++) {
                final int part = i, parts = drafts.length();
                status.set("Preparando el folleto · parte " + (i + 1) + " de " + parts);
                editor.onProgress(p -> status.set("Preparando el folleto · parte " + (part + 1) + " de " + parts
                        + " (" + (100 * part + p) / parts + "%)"), 120);
                String value = drafts.optString(i);
                briefs.put(value.trim().isEmpty() ? "" : editor.generate(
                        "Extrae las enseñanzas centrales y ejemplos esenciales en un párrafo breve de hasta 60 palabras. "
                                + "No agregues información ni citas.", value, 180));
                save();
            }
            // Hierarchical synthesis, never truncate a long conference to the first N characters.
            List<String> level = new ArrayList<>();
            for (int i = 0; i < briefs.length(); i++) {
                if (!briefs.optString(i).trim().isEmpty()) level.add(briefs.optString(i));
            }
            if (level.isEmpty()) throw new IOException("No hay contenido para el folleto.");
            while (level.size() > 1) {
                List<String> next = new ArrayList<>();
                // Groups sized by length (not by count) so long classes never overflow the model's memory.
                for (int i = 0; i < level.size(); ) {
                    int j = i, chars = 0;
                    while (j < level.size() && (j - i < 2 || chars + level.get(j).length() <= 4200)) chars += level.get(j++).length();
                    String source = String.join("\n\n", level.subList(i, j));
                    i = j;
                    status.set("Integrando secciones del folleto…");
                    editor.onProgress(p -> status.set("Uniendo el folleto (" + p + "%)"), 500);
                    next.add(editor.generate("Integra estas enseñanzas en español editorial, en orden lógico. "
                            + "Conserva los puntos centrales y evita repeticiones. No inventes citas, referencias ni ejemplos, "
                            + "y no agregues reflexiones, conclusiones ni explicaciones propias. "
                            + "Usa subtítulos ## cuando proceda.", source, 700));
                }
                level = next;
            }
            String result = DraftCleaner.clean(clean(level.get(0)), join(drafts), new java.util.HashSet<>(), 6);
            state.put("brief", result);
            save();
            return result;
        }
    }

    private static final java.util.regex.Pattern STAMP = java.util.regex.Pattern.compile("\\[\\d{1,2}:\\d{2}(?::\\d{2})?\\]\\s*");
    /** What the writer sees: the spoken text as one flowing paragraph, corrected, without timestamps. */
    private String prose(String raw) {
        String text = STAMP.matcher(raw).replaceAll("").replaceAll("\\s*\\n\\s*", " ").trim();
        return CaptionDictionary.applyText(text, state.optString("dictionary"));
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
