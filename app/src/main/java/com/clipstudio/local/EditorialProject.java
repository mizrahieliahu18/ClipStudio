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

    /** True while a Word already given is being finished: he may be changing it meanwhile, so nothing is written until the end. */
    private boolean aside;
    synchronized void save() throws Exception {
        if (aside || reading) return;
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

    /** Opened only to read what is already written while the work goes on behind: this copy is never saved over the one at work. */
    boolean reading;

    String text(String name) { return state.optString(name, ""); }

    /** Deletes the Word ("full") or the folleto ("brief") with its edits; the transcription stays for "Rehacer". */
    void clearOutput(String output) throws Exception {
        // The Word or folleto deleted is kept in "Papelera y versiones" first.
        if (!History.keep(context, context.getFilesDir(), "editorial/" + folder.getName() + "/project.json", "brief".equals(output) ? "eliminado-folleto" : "eliminado-word"))
            throw new IOException("No se pudo respaldar el documento. No se modificó.");
        // The text being replaced stays among this class's versions (the last five), to go back to it from the screen.
        String kind = "brief".equals(output) ? "brief" : "full";
        String was = state.has(kind + "Edited") ? state.optString(kind + "Edited") : state.optString(kind);
        if (!was.trim().isEmpty()) {
            JSONArray versions = state.optJSONArray("versions_" + kind);
            if (versions == null) versions = new JSONArray();
            versions.put(new JSONObject().put("when", System.currentTimeMillis()).put("text", was));
            while (versions.length() > 5) versions.remove(0);
            state.put("versions_" + kind, versions);
        }
        if ("brief".equals(output)) { state.put("brief", ""); state.put("briefs", new JSONArray()); state.remove("briefEdited"); state.remove("reviewfolleto"); state.remove("cutfolleto"); }
        else { state.put("full", ""); state.put("drafts", new JSONArray()); state.remove("fullEdited");
            state.remove("editorialProtocol"); state.remove("reviewWord"); state.remove("cutWord"); state.remove("editorialWork"); state.remove("later"); Advance.clear(folder); }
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

    /** For clips: heard once. The Word asks for more ({@link #hear}). */
    void transcribe(YouTubeEngine.Status status) throws Exception { hear(status, false); }
    /** {@code twice}: a second ear goes over it, for what is going to be written and published. */
    void hear(YouTubeEngine.Status status, boolean twice) throws Exception {
        forWord = twice;
        boolean es = language().equals("es") && !state.optString("method").equals("captions");
        // Said before anything is downloaded.
        if (twice && !state.optString("method").equals("captions") && !state.optBoolean("transcribed")) needGemini(GeminiWriter.key(context), "");
        // Its clips were made with what the phone heard: a Word needs Gemini's ear (unless he has already corrected it).
        if (twice && state.optBoolean("transcribed") && !state.optString("method").equals("captions") && !corrected() && text("full").trim().isEmpty()
                && ("phone".equals(state.optString("transcriber")) || !state.optString("geminiFailed").isEmpty() && !"gemini".equals(state.optString("transcriber")))) {
            JSONObject parts = state.optJSONObject("parts"); java.util.List<String> all = new java.util.ArrayList<>();
            if (parts != null) for (java.util.Iterator<String> k = parts.keys(); k.hasNext(); ) all.add(k.next());
            for (String k : all) if (k.startsWith("by") && "whisper".equals(parts.optString(k))) { String p = k.substring(2); parts.remove(k); parts.remove("wide" + p); parts.remove(p); }
            state.put("transcribed", false).put("blocks", new JSONArray()); for (String k : new String[]{"geminiFailed", "transcriber", "crossChecked", "doubts", "unheard"}) state.remove(k); save();
        }
        // The class is heard three times for a Word: the first one is half of the way, so the number does not stop at the end of it.
        if (!state.optBoolean("transcribed")) listen(!twice || !es || GeminiWriter.key(context).isEmpty() ? status : s -> {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\((\\d{1,3})%\\)").matcher(s); status.set(m.find() ? s.substring(0, m.start(1)) + Integer.parseInt(m.group(1)) / 2 + s.substring(m.end(1)) : s); });
        // Up to 1.9.71 the corrector by sound changed terms that were right ("Bet Hamikdash" into "Bet Hamidrash"). What Gemini
        // wrote is still kept in its parts: the class is taken from there again, before the second ear goes over it.
        boolean ears = !state.has("secondEar") || "ok".equals(state.optString("secondEar")) && !state.has("lastEar") && text("full").trim().isEmpty(); // heard by 1.9.72, and written again now
        if (twice && state.optBoolean("transcribed") && es && ears && !corrected() && "gemini".equals(state.optString("transcriber")) && !state.optBoolean("patched") && state.optJSONObject("parts") != null && state.optDouble("duration", 0) > 0) {
            JSONArray again = new JSONArray(); double duration = state.optDouble("duration"); write(sewn(state.getJSONObject("parts"), GeminiWriter.parts(duration)), again, duration);
            if (again.length() > 0) { state.put("blocks", again); state.remove("crossChecked"); state.remove("doubts"); save(); }
        }
        if (twice && state.optBoolean("transcribed") && es && ears && !corrected()) {
            try { secondEar(status); }
            catch (java.util.concurrent.CancellationException | InterruptedIOException | WakeUp.Tomorrow e) { throw e; }
            catch (Exception e) { state.put("secondEar", "no: " + e.getMessage()); Diag.note("Segundo oído: " + e.getMessage()); save(); }
        }
        // A class from YouTube gets a second ear (also classes heard before this existed, on their next redo): YouTube's own subtitles, compared line by line.
        if (state.optBoolean("transcribed") && state.optBoolean("youtube") && !state.optString("method").equals("captions")
                && language().equals("es") && !state.has("crossChecked")) {
            try { crossCheck(status); }
            catch (java.util.concurrent.CancellationException | InterruptedIOException e) { throw e; }
            catch (Exception e) { state.put("crossChecked", "sin subtítulos: " + e.getMessage()); save(); }
        }
    }

    /** Writing the Word again also hears the class again: its last hearing was never finished (and he corrected nothing by ear). */
    boolean hearsAgain() { return "es".equals(language()) && !"captions".equals(state.optString("method")) && !"ok".equals(state.optString("lastEar")) && !corrected(); }
    /** What only he can decide in this document: words not heard clearly, red paragraphs, ideas that may be missing, quotes to compare, minutes nobody could write. */
    int toReview(String kind) {
        int n = 0; for (String l : (state.has(kind + "Edited") ? text(kind + "Edited") : text(kind)).split("\\r?\\n")) if (l.trim().startsWith("!! ")) n++;
        JSONObject rv = review(kind);
        if (kind.equals("brief")) { JSONArray a = rv == null ? null : rv.optJSONArray("invented"); return n + (a == null ? 0 : a.length()); }
        n += openDoubts() + echoes(false).size() + echoes(true).size();
        if (rv != null) for (String k : REVIEW) { JSONArray a = rv.optJSONArray(k); n += a == null ? 0 : a.length(); }
        return n;
    }
    private String echoed; private java.util.List<Echoes.Found> twice, thatDay;
    /** What the Word says twice, or ({@code day}) what was only for the day of the class, except what he already saw. */
    java.util.List<Echoes.Found> echoes(boolean day) {
        String now = state.has("fullEdited") ? text("fullEdited") : text("full"); java.util.List<Echoes.Found> out = new java.util.ArrayList<>(); if (!"es".equals(language()) || now.isEmpty()) return out;
        if (!now.equals(echoed)) { twice = Echoes.twice(now); thatDay = Echoes.ofThatDay(now); echoed = now; }
        JSONObject seen = state.optJSONObject("echoSeen"); for (Echoes.Found f : day ? thatDay : twice) if (seen == null || !seen.has(f.key)) out.add(f); return out;
    }
    void echoSeen(Echoes.Found f) throws Exception { JSONObject seen = state.optJSONObject("echoSeen"); if (seen == null) state.put("echoSeen", seen = new JSONObject()); seen.put(f.key, 1); save(); }
    /** (A place that does not exist and a sentence the class never said already have their paragraph in red.) */
    static final String[] REVIEW = {"missing", "quotes", "unheard"};
    JSONObject review(String kind) { return state.optJSONObject(kind.equals("brief") ? "reviewfolleto" : "reviewWord"); }
    /** What could not be checked: a check that did not run is never shown as passed. Empty when all of it was. */
    String unchecked(String kind) {
        String what = kind.equals("brief") ? "folleto" : "Word"; JSONObject rv = review(kind);
        if (state.has("cut" + what)) return "Gemini cortó el " + what + " antes del final: toca Rehacer, Escribirlo de nuevo.";
        int n = rv == null ? 0 : rv.optInt("unread"); if (n > 0) return n == 1 ? "1 sección no se pudo comparar con la clase: léela con calma." : n + " secciones no se pudieron comparar con la clase: léelas con calma.";
        return rv != null && !rv.optBoolean("complete", true) ? "No se pudo comparar entero con la clase: léelo con calma." : "";
    }
    int openDoubts() { JSONArray d = state.optJSONArray("doubts"); int n = 0; for (int i = 0; d != null && i < d.length(); i++) if (d.optJSONObject(i) != null && !d.optJSONObject(i).optBoolean("done")) n++; return n; }

    /** The class is heard for a Word: only by the good Geminis. */
    private boolean forWord;
    /**
     * The good Gemini can't go on now (the day's free use, or its servers full). The class is not heard or written by the weak
     * one instead: it stops with all it has and goes on alone when the good one is back. Any other error goes on being an error.
     */
    void waitIfFull(Throwable e, String where) throws IOException {
        if (e instanceof WakeUp.Tomorrow) throw (WakeUp.Tomorrow) e;
        String m = String.valueOf(e.getMessage());
        if (m.startsWith(GeminiWriter.DAILY)) {
            long at = BookTranslation.nextGeminiDay(); String hour = new java.text.SimpleDateFormat("H:mm", Locale.US).format(new java.util.Date(at));
            Diag.note("Se acabó Gemini gratis por hoy, " + where + ": la clase sigue sola a las " + hour + "\n" + Usage.report(context));
            throw new WakeUp.Tomorrow(at, "Se acabó Gemini gratis por hoy · sigo solo a las " + hour + " · " + where);
        }
        if (GeminiWriter.passing(m)) BookTranslation.rest(context, m, where);
    }

    /** A Word is only made with Gemini: without his key it says so; without internet it waits and tries again alone. */
    private void needGemini(String key, String where) throws IOException {
        if (key.isEmpty()) throw new IOException(Situation.NO_KEY);
        if (!GeminiWriter.online(context)) WakeUp.offline(context, where);
    }

    /** Compares the transcript with YouTube's subtitles: sure fixes go in, the rest are kept as doubts to review. */
    private void crossCheck(YouTubeEngine.Status status) throws Exception {
        try { SoundAlike.load(context.getAssets().open("es_words.txt")); SoundAlike.loadNames(BookTranslation.asset(context, "nombres_clases.txt") + "\n" + BookTranslation.asset(context, "terminos_vistos.txt")); } catch (Exception ignored) { }
        List<YouTubeEngine.Suggestion> cues = YouTubeEngine.editorialCaptions(context, key, status);
        if (cues.isEmpty()) { state.put("crossChecked", "sin subtítulos"); save(); return; }
        status.set("Comparando con los subtítulos de YouTube…");
        List<CrossCheck.Word> words = new java.util.ArrayList<>();
        for (YouTubeEngine.Suggestion c : cues) {
            String[] w = c.text.trim().split("\\s+");
            for (int i = 0; i < w.length; i++) words.add(new CrossCheck.Word(c.a + (c.b - c.a) * i / Math.max(1, w.length), w[i]));
        }
        String rules = state.optString("dictionary");
        JSONArray blocks = state.getJSONArray("blocks"), doubts = new JSONArray();
        int fixed = 0;
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject block = blocks.getJSONObject(i);
            JSONArray timed = block.optJSONArray("timed");
            if (timed == null) continue;
            StringBuilder raw = new StringBuilder();
            for (int k = 0; k < timed.length(); k++) {
                JSONObject cue = timed.getJSONObject(k);
                CrossCheck.Result r = CrossCheck.line(cue.optString("text"), cue.optDouble("a"), cue.optDouble("b"), words, rules);
                if (r.fixed > 0) { cue.put("text", r.line); fixed += r.fixed; }
                for (CrossCheck.Doubt d : r.doubts) doubts.put(new JSONObject().put("t", d.t).put("ours", d.ours).put("theirs", d.theirs).put("block", i));
                raw.append("[").append(time(cue.optDouble("a"))).append("] ").append(cue.optString("text")).append('\n');
            }
            block.put("raw", raw.toString().trim());
        }
        // Those the second and third hearing left open stay; the same moment is not asked twice.
        JSONArray open = state.optJSONArray("doubts");
        if (open != null) for (int i = 0; i < doubts.length(); i++) {
            JSONObject d = doubts.getJSONObject(i); boolean there = false;
            for (int k = 0; k < open.length(); k++) if (Math.abs(open.getJSONObject(k).optDouble("t") - d.optDouble("t")) < .01 && open.getJSONObject(k).optString("ours").contains(d.optString("ours"))) there = true;
            if (!there) open.put(d);
        }
        state.put("doubts", open == null ? doubts : open);
        state.put("crossChecked", "ok");
        state.put("crossFixed", fixed);
        save();
    }

    /** The parts as one text: where two of them heard the same seconds, sewn at words both wrote (nothing lost, nothing twice). */
    static java.util.List<GeminiWriter.Line> sewn(JSONObject parts, int count) throws JSONException {
        java.util.List<GeminiWriter.Line> lines = new java.util.ArrayList<>();
        for (int p = 0; p < count; p++) {
            JSONArray arr = parts.optJSONArray(String.valueOf(p));
            if (arr == null) continue;
            java.util.List<GeminiWriter.Line> part = new java.util.ArrayList<>();
            for (int k = 0; k < arr.length(); k++) { JSONArray l = arr.getJSONArray(k); part.add(new GeminiWriter.Line(l.getDouble(0), l.getString(1))); }
            // A part heard up to 1.9.70 has no shared seconds: sewn if its neighbour has them, or put after it.
            if (parts.optBoolean("wide" + p) || parts.optBoolean("wide" + (p - 1))) lines = Seam.join(lines, part, GeminiWriter.partStart(p), GeminiWriter.OVERLAP, GeminiWriter.Line::new);
            else lines.addAll(part);
        }
        return GeminiWriter.join(lines);
    }
    /** Where Gemini heard a voice and wrote nothing, also the second time, the phone listens (if its ear is already downloaded). */
    private java.util.List<GeminiWriter.Line> otherEar(Uri uri, java.util.List<GeminiWriter.Line> lines, double duration, YouTubeEngine.Status status) throws Exception {
        JSONArray holes = state.optJSONArray("unheard"), left = new JSONArray();
        if (holes == null || holes.length() == 0) return lines;
        WhisperEngine.Model model = WhisperEngine.Model.TURBO.forLanguage(language());
        boolean here = new File(context.getFilesDir(), model.fileName).isFile();
        double budget = 300; // a minute of class takes the phone about four
        for (int i = 0; i < holes.length(); i++) {
            double from = holes.getJSONArray(i).getDouble(0), to = holes.getJSONArray(i).getDouble(1), x = Math.max(0, from - 5), y = Math.min(duration, to + 5);
            int had = Seam.count(lines);
            if (here && (budget -= y - x) >= 0) try {
                status.set("Escuchando en el teléfono lo que Gemini no escribió · " + GeminiWriter.clock(from) + " (99%)");
                java.util.List<GeminiWriter.Line> more = new java.util.ArrayList<>();
                for (double next = x; next + .02 < y; ) {
                    double x0 = next, x1 = pause(uri, x0, y); next = x1;
                    for (Captions.Cue cue : Captions.parse(WhisperEngine.transcribe(context, uri, x0, x1, model, language(), s -> { }), x1 - x0)) more.add(new GeminiWriter.Line(x0 + cue.start, cue.text));
                }
                if (Seam.believable(more, y - x)) { lines = Seam.patch(lines, more, from, to, 5, GeminiWriter.Line::new); state.put("patched", true); } // not in the parts
            } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; } catch (Exception e) { Diag.log("El teléfono no pudo oír un hueco", e); }
            boolean open = false;
            for (double[] g : Seam.holes(lines, 0, duration)) if (Math.min(g[1], to) - Math.max(g[0], from) > 15) open = true;
            Diag.note("Hueco " + GeminiWriter.clock(from) + ": el teléfono agregó " + (Seam.count(lines) - had) + " palabras" + (open ? "; sigue abierto" : ""));
            if (open) left.put(holes.getJSONArray(i));
        }
        state.put("unheard", left);
        return lines;
    }
    /** The lines as the class's blocks, in his spelling. */
    private void write(java.util.List<GeminiWriter.Line> lines, JSONArray blocks, double duration) throws JSONException {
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
    }
    /** Seconds with a voice that nobody could write: kept to be told with the Word. */
    private void unheard(double from, double to) throws JSONException {
        JSONArray h = state.optJSONArray("unheard"); if (h == null) state.put("unheard", h = new JSONArray());
        for (int i = 0; i < h.length(); i++) if (h.getJSONArray(i).optDouble(0) < to && h.getJSONArray(i).optDouble(1) > from) return;
        h.put(new JSONArray().put(from).put(to));
    }
    /** Where the phone's ear ends this piece: up to 90 seconds on, at the quietest moment of the last fifteen (no word is cut). */
    private double pause(Uri uri, double from, double end) throws Exception {
        if (from + 90 >= end) return end;
        try { return from + 75 + Math.max(1, Seam.quiet(AudioDecoder.read(context, uri, from + 75, from + 90, x -> { }), 16000)); }
        catch (InterruptedIOException e) { throw e; } catch (Exception e) { return from + 90; }
    }
    /** Whisper's own number for the piece it is hearing. */
    private static final java.util.regex.Pattern BLOCK = java.util.regex.Pattern.compile("Whisper: transcribiendo bloque \\((\\d+)%\\)");

    /** The names this class is likely to have, in his spelling. {@code heard}: what is already written of it, or "". */
    private java.util.List<String> names(String heard, int max) {
        java.util.List<String> own = new java.util.ArrayList<>(), out = new java.util.ArrayList<>(); String rules = state.optString("dictionary");
        for (String line : rules.split("\\r?\\n")) { int i = line.indexOf('='); if (i > 0 && !line.substring(i + 1).trim().isEmpty()) own.add(line.substring(i + 1).trim()); }
        String who = state.optString("author").trim(); if (!who.isEmpty()) own.add(0, who);
        for (String n : ClassNames.pick(BookTranslation.asset(context, "nombres_clases.txt"), state.optString("title"), heard, own, max)) { String x = CaptionDictionary.applyText(n, rules, "es"); if (!out.contains(x)) out.add(x); }
        return out;
    }
    /** Where the audio of this class is (downloaded again from YouTube if it was cleaned up). */
    private Uri audio(YouTubeEngine.Status status) throws Exception {
        if (state.optBoolean("youtube")) return Uri.fromFile(YouTubeEngine.editorialAudio(context, key, folder, status));
        File saved = new File(folder, "local.media");
        return saved.isFile() ? Uri.fromFile(saved) : Uri.parse(key);
    }

    /** One stretch of the class (parts {@code p} to {@code q}), already cut into {@code f} with five seconds more at each end. */
    private interface Part { void hear(int p, int q, double a, double b, File f, String type) throws Exception; }
    /** Google takes 20 MB in a request, and the audio grows by a third inside it. */
    private static final long MOST = 13_500_000L;
    /**
     * The parts not in {@code have} yet, up to {@code together} in each request, three requests at a time.
     * @return how many parts failed, why the last one did, and what Gemini said if it was full (else "").
     */
    private Object[] each(JSONObject have, int count, int together, double duration, Uri uri, File dir, String says, int base, YouTubeEngine.Status status, Part task) throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3); int bad = 0; String why = "", full = "";
        try {
            java.util.concurrent.ExecutorCompletionService<Integer> done = new java.util.concurrent.ExecutorCompletionService<>(pool); java.util.Map<java.util.concurrent.Future<Integer>, Integer> size = new java.util.HashMap<>();
            java.util.Set<Integer> had = new java.util.HashSet<>(); for (int p = 0; p < count; p++) if (have.has(String.valueOf(p))) had.add(p); int went = had.size();
            for (int[] r : Turns.stretches(had, count, together)) size.put(done.submit(() -> { stretch(r[0], r[1], duration, uri, dir, task); return r[1] - r[0] + 1; }), r[1] - r[0] + 1);
            for (int n = 0; n < size.size(); ) {
                status.set(says + went + " de " + count + " partes (" + (base + 25 * went / count) + "%)");
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
                java.util.concurrent.Future<Integer> f; try { f = done.poll(2, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { throw new InterruptedIOException("Transcripción pausada."); }
                if (f == null) continue;
                n++; went += size.get(f); try { f.get(); } catch (java.util.concurrent.ExecutionException e) {
                    bad += size.get(f); why = String.valueOf(e.getCause() == null ? e : e.getCause().getMessage());
                    if (why.startsWith(GeminiWriter.DAILY) || full.isEmpty() && GeminiWriter.passing(why)) full = why;
                    // Nothing more today, or it fails every time: the rest are not asked for nothing.
                    if (why.startsWith(GeminiWriter.DAILY) || bad >= 4 && have.length() == 0) { bad = count - have.length(); break; }
                }
            }
        } finally { pool.shutdownNow(); }
        return new Object[]{bad, why, full};
    }
    private void stretch(int p, int q, double duration, Uri uri, File dir, Part task) throws Exception {
        File f = new File(dir, "part" + p); double a = Math.max(0, GeminiWriter.partStart(p) - 5), b = Math.min(duration, GeminiWriter.partEnd(q, duration) + 5);
        try {
            String type = AudioCut.cut(context, uri, a, b, f);
            if (type == null) throw new IOException("no se pudo cortar el audio");
            if (q == p || f.length() <= MOST) { task.hear(p, q, a, b, f, type); return; }
        } finally { f.delete(); }
        for (int k = p; k <= q; k++) stretch(k, k, duration, uri, dir, task); // too heavy to go together
    }

    /**
     * The whole class is heard again by another model; then the Pesukim it quotes are looked for and brought from Sefaria; and
     * a last ear hears each part with the two texts and those Pesukim in front, and writes what is really said. (Up to 1.9.72
     * only sixty places of a class were heard again, and a single word left out was not even one of them: the Hebrew came out
     * as nonsense, "Dodí shalaj yadó" as "Dodi shalaje adón", and the Word guessed.) What nobody can tell stays in "Revisar".
     */
    private void secondEar(YouTubeEngine.Status status) throws Exception {
        String key = GeminiWriter.key(context); double duration = state.optDouble("duration", 0);
        if (key.isEmpty() || !GeminiWriter.online(context) || duration <= 0) return;
        JSONArray blocks = state.getJSONArray("blocks"); StringBuilder all = new StringBuilder();
        for (int i = 0; i < blocks.length(); i++) { if (blocks.getJSONObject(i).optJSONArray("timed") == null) return; all.append(STAMP.matcher(blocks.getJSONObject(i).optString("raw")).replaceAll("")).append(' '); } // null: a class of an older version
        if (all.toString().trim().isEmpty()) return;
        Uri uri = audio(status); int count = GeminiWriter.parts(duration); java.util.List<String> names = names(all.toString(), 100);
        JSONObject saved = state.optJSONObject("ear2"); if (saved == null) state.put("ear2", saved = new JSONObject()); final JSONObject heard = saved;
        File dir = new File(context.getCacheDir(), "second-ear"); dir.mkdirs();
        Object[] went = each(heard, count, 1, duration, uri, dir, "Escuchando la clase otra vez para comparar · ", 50, status, (p, q, a, b, f, type) -> {
            String t = GeminiWriter.hearAgain(key, f, type, names, language());
            synchronized (EditorialProject.this) { heard.put(String.valueOf(p), t); save(); }
        });
        if ((int) went[0] > 0) Diag.note("Segundo oído: " + went[0] + " de " + count + " partes sin oír (" + went[1] + ")");
        // The last ear works also with one text alone, so a second ear that didn't answer does not stop it.
        final JSONObject last = lastEar(key, uri, heard, count, duration, names, dir, status);
        if (heard.length() == 0 && last.length() == 0) throw new IOException(String.valueOf(went[1]).isEmpty() ? "no respondió" : String.valueOf(went[1]));
        File piece = new File(dir, "trozo");
        settle(heard, last, count, duration, status, some -> {
            java.util.List<TwoEars.Spot> asked = new java.util.ArrayList<>(); java.util.List<byte[]> clips = new java.util.ArrayList<>(); String type = null;
            for (TwoEars.Spot s : some) {
                // The minutes are not exact: some seconds more on each side.
                String t = AudioCut.cut(context, uri, Math.max(0, s.from - 7), Math.min(duration, Math.min(s.to, s.from + 20) + 7), piece);
                if (t != null) { type = t; asked.add(s); clips.add(java.nio.file.Files.readAllBytes(piece.toPath())); }
            }
            piece.delete(); String[] out = new String[some.size()]; if (asked.isEmpty()) return out;
            String[] said = GeminiWriter.hearSpots(key, clips, type, asked, names, language());
            for (int k = 0; k < said.length; k++) out[some.indexOf(asked.get(k))] = said[k] != null && k % 2 == 1 && said[k].matches("(?i)[AB]([^\\p{L}\\s].*)?") ? Character.toUpperCase(said[k].charAt(0)) == 'A' ? "B" : "A" : said[k];
            return out;
        });
        onlyQuoted(key, status);
        // Kept while the last ear is not done, so writing the class again another day only asks for what is missing.
        boolean whole = last.length() >= count; state.put("secondEar", "ok").put("lastEar", whole ? "ok" : last.length() + " de " + count);
        if (whole) { state.remove("ear2"); state.remove("ear3"); }
        save();
    }
    /** What the class says now from part {@code p} to {@code q}, with the minute counted from {@code start} on, or only the words when that is negative. */
    synchronized String written(int p, int q, int count, double duration, double start) throws JSONException {
        StringBuilder b = new StringBuilder(); JSONArray blocks = state.getJSONArray("blocks"); double a = GeminiWriter.partStart(p), z = GeminiWriter.partEnd(q, duration);
        for (int i = 0; i < blocks.length(); i++) {
            JSONArray timed = blocks.getJSONObject(i).getJSONArray("timed");
            for (int k = 0; k < timed.length(); k++) {
                double t = timed.getJSONObject(k).optDouble("a"); String x = timed.getJSONObject(k).optString("text").trim(); if (x.isEmpty()) continue;
                if (start < 0 ? t >= a && (t < z || q == count - 1) : t >= a - 5 && t < z + 5) b.append(start < 0 ? "" : "[" + GeminiWriter.clock(Math.max(0, t - start)) + "] ").append(x).append(start < 0 ? " " : "\n");
            }
        }
        return b.toString().trim();
    }
    /** What the second ear heard from part {@code p} to {@code q}. */
    private static String said(JSONObject heard, int p, int q) { StringBuilder b = new StringBuilder(); for (int k = p; k <= q; k++) b.append(b.length() > 0 ? " " : "").append(heard.optString(String.valueOf(k), "")); return b.toString().trim(); }
    /** The last hearing keeps two parts heard together under the first one; the other only says with which ("=3"). */
    static void keep(JSONObject last, int p, int q, String text) throws JSONException { last.put(String.valueOf(p), text); for (int k = p + 1; k <= q; k++) last.put(String.valueOf(k), "=" + p); }
    /** The Pesukim this class quotes, with their Hebrew from Sefaria: for the last ear to recognize them, and for the Word to give the right place. */
    private JSONArray passages(String key, java.util.List<String> one, java.util.List<String> two, YouTubeEngine.Status status) throws Exception {
        JSONArray kept = state.optJSONArray("passages"); if (kept != null) return kept;
        JSONArray out = new JSONArray(); status.set("Buscando qué Pesukim cita la clase");
        try {
            java.util.List<String[]> found = ClassWays.found(GeminiWriter.ideas(key, ClassWays.quoted(one, two, state.optString("title"))), one.size()); java.util.Map<String, String> seen = new java.util.HashMap<>(); int not = 0;
            for (String[] x : found) {
                String[] place = Sources.place(x[1]); if (place == null) { not++; continue; }
                if (!seen.containsKey(place[1])) seen.put(place[1], Sources.verses(place[1])); String he = seen.get(place[1]);
                if (he == null) { not++; continue; }
                out.put(new JSONObject().put("part", Integer.parseInt(x[0])).put("place", place[0]).put("ref", place[1]).put("he", he).put("words", x[2]));
            }
            Diag.note("Pesukim de la clase: " + out.length() + " traídos de Sefaria" + (not > 0 ? ", " + not + " que no existen o no respondió" : ""));
            state.put("passages", out); save();
        } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) { if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada."); waitIfFull(e, "buscando los Pesukim de la clase"); Diag.note("Pesukim de la clase: " + e.getMessage()); }
        return out;
    }
    /** Now that the class is well written, a judge says which of those Pesukim it really quotes: one that is only like the subject would end up between brackets in the Word. */
    private void onlyQuoted(String key, YouTubeEngine.Status status) throws Exception {
        JSONArray all = state.optJSONArray("passages"); if (all == null || all.length() == 0 || state.optBoolean("passagesRead")) return;
        try {
            status.set("Comprobando qué Pesukim se citan de verdad"); java.util.List<String> he = new java.util.ArrayList<>();
            for (int i = 0; i < all.length(); i++) { String v = all.getJSONObject(i).optString("he").replace('\n', ' '); he.add(v.length() > 400 ? v.substring(0, 400) : v); }
            StringBuilder said = new StringBuilder(); JSONArray blocks = state.getJSONArray("blocks"); for (int i = 0; i < blocks.length(); i++) said.append(STAMP.matcher(blocks.getJSONObject(i).optString("raw")).replaceAll("")).append('\n');
            boolean[] yes = said(key).cites(said.toString(), he); if (yes == null) { Diag.note("Pesukim de la clase: el juez no los pudo comprobar."); return; }
            JSONArray kept = new JSONArray(); StringBuilder out = new StringBuilder(); for (int i = 0; i < yes.length; i++) if (yes[i]) kept.put(all.get(i)); else out.append(out.length() > 0 ? ", " : "").append(all.getJSONObject(i).optString("place"));
            state.put("passages", kept).put("passagesRead", true); Diag.note("Pesukim de la clase: el juez dejó " + kept.length() + " de " + yes.length + (out.length() > 0 ? "; fuera: " + out : ""));
        } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) { if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada."); Diag.note("Pesukim de la clase: " + e.getMessage()); }
    }
    /** Those of parts {@code from} to {@code to}, the ones of {@code first} before the rest; "place: Hebrew", up to so many letters. */
    static String passagesOf(JSONArray all, int from, int to, int first, int max) {
        StringBuilder b = new StringBuilder(); java.util.Set<String> seen = new java.util.HashSet<>();
        for (int go = 0; go < 2; go++) for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject x = all.optJSONObject(i); if (x == null || x.optInt("part") < from || x.optInt("part") > to || (x.optInt("part") == first) != (go == 0) || seen.contains(x.optString("place"))) continue;
            String he = x.optString("he"); if (b.length() + he.length() > max) continue;
            seen.add(x.optString("place")); b.append(b.length() > 0 ? "\n" : "").append('[').append(x.optString("place")).append("]\n").append(he);
        }
        return b.toString();
    }
    private JSONObject lastEar(String key, Uri uri, JSONObject heard, int count, double duration, java.util.List<String> names, File dir, YouTubeEngine.Status status) throws Exception {
        JSONObject saved = state.optJSONObject("ear3"); if (saved == null) state.put("ear3", saved = new JSONObject()); final JSONObject last = saved;
        java.util.List<String> one = new java.util.ArrayList<>(), two = new java.util.ArrayList<>(); for (int p = 0; p < count; p++) { one.add(written(p, p, count, duration, -1)); two.add(said(heard, p, p)); }
        final JSONArray verses = passages(key, one, two, status); final String title = state.optString("title");
        // Ten minutes in each request, not five: a class used eleven of the twenty that a good Gemini gives in a day only for this.
        // (Not more: with twenty it wrote the same sentences over and over.) Two that come back wrong are heard one by one.
        Object[] went = each(last, count, 2, duration, uri, dir, "Escuchando por última vez, con los Pesukim enfrente · ", 74, status, new Part() {
            @Override public void hear(int p, int q, double a, double b, File f, String type) throws Exception {
                java.util.List<GeminiWriter.Line> l = GeminiWriter.hearLast(key, java.nio.file.Files.readAllBytes(f.toPath()), type, a, b, written(p, q, count, duration, a), said(heard, p, q), passagesOf(verses, p - 1, q + 1, p, 6000 * (q - p + 1)), names, title, language());
                if (l == null || l.isEmpty()) { if (q == p) throw new IOException("se repitió"); for (int k = p; k <= q; k++) stretch(k, k, duration, uri, dir, this); return; }
                StringBuilder t = new StringBuilder(); for (GeminiWriter.Line x : l) t.append(t.length() > 0 ? " " : "").append(x.text);
                synchronized (EditorialProject.this) { keep(last, p, q, t.toString()); save(); }
            }
        });
        Diag.note("Última escucha: " + last.length() + " de " + count + " partes" + ((int) went[0] > 0 ? " (" + went[1] + ")" : ""));
        // This hearing is what the Word depends on: it waits for it. After many times with the servers full, it goes on with what there is.
        String full = String.valueOf(went[2]);
        if (last.length() < count && !full.isEmpty() && (full.startsWith(GeminiWriter.DAILY) || last.length() > state.optInt("earHad") || state.optInt("earRests") < 12)) {
            state.put("earRests", last.length() > state.optInt("earHad") || full.startsWith(GeminiWriter.DAILY) ? 0 : state.optInt("earRests") + 1).put("earHad", last.length()); save(); waitIfFull(new IOException(full), "última escucha de la clase (" + last.length() + " de " + count + " partes)");
        }
        state.remove("earRests"); state.remove("earHad"); if (last.length() > 0) BookTranslation.answered(context);
        return last;
    }
    /** He already settled doubts of this class by ear: nobody goes over what he heard. */
    private boolean corrected() { JSONArray d = state.optJSONArray("doubts"); for (int i = 0; d != null && i < d.length(); i++) if (d.optJSONObject(i) != null && d.optJSONObject(i).optBoolean("done")) return true; return false; }
    /** Hears each spot again: "A" ours, "B" the other ear's, "= words", "?" or null. */
    interface Third { String[] hear(java.util.List<TwoEars.Spot> spots) throws Exception; }
    /** Compares the class with what the second ear heard ({@code heard}: part number to text) and the last one ({@code last}), and puts in what is settled; {@code third} hears single places where there was no last one. */
    void settle(JSONObject heard, JSONObject last, int count, double duration, YouTubeEngine.Status status, Third third) throws Exception {
        JSONArray blocks = state.getJSONArray("blocks"); java.util.List<GeminiWriter.Line> lines = new java.util.ArrayList<>(); java.util.List<int[]> place = new java.util.ArrayList<>();
        for (int i = 0; i < blocks.length(); i++) {
            JSONArray timed = blocks.getJSONObject(i).getJSONArray("timed");
            for (int k = 0; k < timed.length(); k++) { String t = timed.getJSONObject(k).optString("text"); if (t.trim().isEmpty()) continue; lines.add(new GeminiWriter.Line(timed.getJSONObject(k).optDouble("a"), t)); place.add(new int[]{i, k}); }
        }
        // Where they disagree, part by part.
        java.util.List<java.util.List<TwoEars.Word>> words = new java.util.ArrayList<>(); java.util.List<java.util.List<TwoEars.Spot>> spots = new java.util.ArrayList<>(); java.util.List<int[]> span = new java.util.ArrayList<>(); java.util.List<TwoEars.Spot> ask = new java.util.ArrayList<>(); int lost = 0;
        java.util.Set<TwoEars.Spot> sure = new java.util.HashSet<>(); int whole = 0, put = 0;
        for (int p = 0, q; p < count; p = q + 1) {
            q = p; while (q + 1 < count && last.optString(String.valueOf(q + 1)).equals("=" + p)) q++; // heard together
            String fin = last.optString(String.valueOf(p), ""), second = said(heard, p, q); if (!heard.has(String.valueOf(p)) && fin.isEmpty()) continue;
            int from = 0, to; double a = GeminiWriter.partStart(p), b = GeminiWriter.partEnd(q, duration);
            while (from < lines.size() && lines.get(from).start < a) from++; to = from; while (to < lines.size() && (lines.get(to).start < b || q == count - 1)) to++;
            if (to == from) continue;
            java.util.List<TwoEars.Word> w = TwoEars.words(lines.subList(from, to), to < lines.size() ? lines.get(to).start : duration);
            java.util.List<TwoEars.Spot> s = fin.isEmpty() ? null : TwoEars.last(w, second, fin); boolean decided = s != null;
            if (!decided) { if (!fin.isEmpty()) Diag.note("Última escucha: la parte " + (p + 1) + (q > p ? " a " + (q + 1) : "") + " salió muy distinta y no se usó."); s = second.isEmpty() ? null : TwoEars.differ(w, second); }
            if (s == null) { lost += q - p + 1; continue; }
            words.add(w); spots.add(s); span.add(new int[]{from, to});
            if (decided) { sure.addAll(s); whole += q - p + 1; for (TwoEars.Spot x : s) if (x.now != null) put++; } else ask.addAll(s);
        }
        // Names and numbers first: that is where a mistake hurts. The rest, as far as the free allowance reasonably goes.
        java.util.List<TwoEars.Spot> first = new java.util.ArrayList<>(ask); first.sort((x, y) -> Boolean.compare(y.name, x.name)); if (first.size() > 60) first = new java.util.ArrayList<>(first.subList(0, 60));
        first.sort((x, y) -> Double.compare(x.from, y.from));
        java.util.Set<TwoEars.Spot> settled = new java.util.HashSet<>(); int changed = 0;
        for (int at = 0; at < first.size(); at += 10) {
            status.set("Oyendo de nuevo " + first.size() + " lugares donde los dos oídos no coinciden · van " + at + " (99%)");
            java.util.List<TwoEars.Spot> some = first.subList(at, Math.min(first.size(), at + 10));
            try {
                String[] said = third.hear(some);
                for (int k = 0; k < said.length; k++) if (said[k] != null && TwoEars.settle(some.get(k), said[k], false)) { settled.add(some.get(k)); if (some.get(k).now != null) changed++; }
            } catch (InterruptedIOException e) { throw e; } catch (InterruptedException e) { throw new InterruptedIOException("Transcripción pausada."); }
            catch (Exception e) { Diag.note("Tercera escucha: " + e.getMessage()); if (String.valueOf(e.getMessage()).startsWith(GeminiWriter.DAILY)) break; }
        }
        // What was settled goes into the class; what was not, into the doubts (only names, numbers and whole phrases).
        JSONArray doubts = new JSONArray(); String rules = state.optString("dictionary"); java.util.Set<Integer> touched = new java.util.TreeSet<>();
        for (int g = 0; g < spots.size(); g++) {
            int from = span.get(g)[0], to = span.get(g)[1]; java.util.List<TwoEars.Word> w = words.get(g); String[] now = TwoEars.apply(w, spots.get(g), to - from);
            for (int k = 0; k < now.length; k++) {
                if (now[k].equals(String.join(" ", lines.get(from + k).text.trim().split("\\s+")))) continue;
                int[] x = place.get(from + k); blocks.getJSONObject(x[0]).getJSONArray("timed").getJSONObject(x[1]).put("text", now[k].isEmpty() ? "" : CaptionDictionary.applyText(now[k], rules, language())); touched.add(x[0]);
            }
            for (TwoEars.Spot s : spots.get(g)) {
                if (sure.contains(s)) {
                    if (!s.open) continue;
                    int line = w.get(s.i2 > s.i ? s.i : Math.max(0, s.i - 1)).line; int[] x = place.get(from + line); String text = blocks.getJSONObject(x[0]).getJSONArray("timed").getJSONObject(x[1]).optString("text");
                    String mine = (s.now != null ? s.now : s.ours).trim().replaceAll("[,;:.]+$", ""), theirs = s.now != null ? s.ours : s.theirs;
                    for (String form : new String[]{mine, mine.isEmpty() ? "" : Character.toUpperCase(mine.charAt(0)) + mine.substring(1), CaptionDictionary.applyText(mine, rules, language())})
                        if (!form.isEmpty() && text.contains(form)) { doubts.put(new JSONObject().put("t", lines.get(from + line).start).put("ours", form).put("theirs", theirs.trim()).put("block", x[0])); break; }
                    continue;
                }
                if (settled.contains(s) || !s.name && s.i2 > s.i) continue;
                // The review screen looks for our words in one line: a phrase we don't have hangs from the word before it.
                int line = w.get(s.i2 > s.i ? s.i : Math.max(0, s.i - 1)).line; StringBuilder ours = new StringBuilder();
                if (s.i2 > s.i) { for (int k = s.i; k < s.i2 && w.get(k).line == line; k++) ours.append(ours.length() > 0 ? " " : "").append(w.get(k).text); } else if (s.i > 0) ours.append(w.get(s.i - 1).text);
                String mine = ours.toString().replaceAll("[,;:.]+$", ""), theirs = s.i2 > s.i ? s.theirs : mine + " " + s.theirs; int[] x = place.get(from + line);
                if (!mine.isEmpty() && blocks.getJSONObject(x[0]).getJSONArray("timed").getJSONObject(x[1]).optString("text").contains(mine))
                    doubts.put(new JSONObject().put("t", lines.get(from + line).start).put("ours", mine).put("theirs", theirs).put("block", x[0]));
            }
        }
        // A line whose words all went to the one before it is gone.
        for (int i : touched) { JSONArray timed = blocks.getJSONObject(i).getJSONArray("timed"); for (int k = timed.length() - 1; k >= 0; k--) if (timed.getJSONObject(k).optString("text").trim().isEmpty()) timed.remove(k); StringBuilder raw = new StringBuilder(); for (int k = 0; k < timed.length(); k++) raw.append("[").append(time(timed.getJSONObject(k).optDouble("a"))).append("] ").append(timed.getJSONObject(k).optString("text")).append('\n'); blocks.getJSONObject(i).put("raw", raw.toString().trim()); }
        // Where it says [inaudible] nobody could write it: his ear can.
        for (int i = 0; i < blocks.length(); i++) { JSONArray timed = blocks.getJSONObject(i).getJSONArray("timed"); for (int k = 0; k < timed.length(); k++) {
            JSONObject cue = timed.getJSONObject(k); boolean there = !cue.optString("text").contains("[inaudible]"); for (int d = 0; !there && d < doubts.length(); d++) there = Math.abs(doubts.getJSONObject(d).optDouble("t") - cue.optDouble("a")) < .01 && doubts.getJSONObject(d).optString("ours").contains("[inaudible]");
            if (!there) doubts.put(new JSONObject().put("t", cue.optDouble("a")).put("ours", "[inaudible]").put("theirs", "").put("block", i));
        } }
        java.util.List<JSONObject> order = new java.util.ArrayList<>(); for (int i = 0; i < doubts.length(); i++) order.add(doubts.getJSONObject(i)); order.sort((x, y) -> Double.compare(x.optDouble("t"), y.optDouble("t"))); doubts = new JSONArray(order);
        state.put("doubts", doubts);
        if (whole > 0) Diag.note("Última escucha: " + whole + " partes usadas, " + put + " lugares corregidos, " + doubts.length() + " dudas en toda la clase");
        if (ask.size() > 0 || whole == 0) Diag.note("Segundo oído: " + heard.length() + " de " + count + " partes" + (lost > 0 ? " (" + lost + " no servían)" : "") + "; " + ask.size() + " diferencias, " + first.size() + " vueltas a oír, " + settled.size() + " resueltas, " + changed + " corregidas, " + doubts.length() + " dudas");
    }

    private void listen(YouTubeEngine.Status status) throws Exception {
        if (state.optString("method").equals("captions")) {
            List<YouTubeEngine.Suggestion> cues = YouTubeEngine.editorialCaptions(context, key, status);
            if (cues.isEmpty()) throw new IOException("Este video no tiene subtítulos en español.");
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
        Uri uri = audio(status);
        double measured;
        try (MediaMetadataRetriever meta = new MediaMetadataRetriever()) {
            meta.setDataSource(context, uri);
            measured = Long.parseLong(meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000.0;
        }
        // An MP3 of variable quality: Android guesses how long it is; its frames say it.
        double counted = AudioCut.mp3Seconds(context, uri);
        if (counted > 1) measured = counted;
        final double duration = state.optDouble("maxSeconds", 0) > 0 ? Math.min(measured, state.optDouble("maxSeconds")) : measured; // limit: checks only
        if (!Double.isFinite(duration) || duration <= 0) throw new IOException("Duración desconocida.");
        JSONArray blocks = state.getJSONArray("blocks");
        state.put("duration", duration);
        state.put("durationVerified", true);
        // Gemini hears the class (minutes, and right with Hebrew names): with no internet or no free use left it waits with all
        // it has. The phone takes four minutes for each minute of class: only for clips, and only without his key.
        String geminiKey = GeminiWriter.key(context);
        if (forWord || !geminiKey.isEmpty()) needGemini(geminiKey, "escuchando la clase");
        boolean geminiOk = !geminiKey.isEmpty() && GeminiWriter.online(context);
        // Half heard by the phone (for clips, or by an older version): for the Word, Gemini hears it from the start.
        if (forWord && blocks.length() > 0) { blocks = new JSONArray(); state.put("blocks", blocks); state.remove("geminiFailed"); save(); }
        // What it is told to expect: the names of this class's subject, instead of the same list for every class.
        final String expected = language().equals("es") ? String.join(", ", names("", 150)) : glossary();
        org.json.JSONObject saved = state.optJSONObject("parts");
        if (blocks.length() == 0 && (geminiOk || saved != null)) {
            if (saved == null) { saved = new org.json.JSONObject(); state.put("parts", saved); }
            final org.json.JSONObject parts = saved;
            java.util.Set<Integer> have = new java.util.HashSet<>();
            for (java.util.Iterator<String> it = parts.keys(); it.hasNext(); ) { String k = it.next(); if (k.matches("\\d+")) have.add(Integer.parseInt(k)); }
            java.util.Set<Integer> missing = null;
            boolean cuttable = !have.isEmpty();
            if (geminiOk) {
                try {
                    missing = GeminiWriter.listenParts(context, geminiKey, uri, duration, expected, language(), status, have, new GeminiWriter.PartSink() {
                        @Override public void done(int p, java.util.List<GeminiWriter.Line> lines) throws Exception {
                            org.json.JSONArray arr = new org.json.JSONArray();
                            for (GeminiWriter.Line l : lines) arr.put(new org.json.JSONArray().put(l.start).put(l.text));
                            synchronized (EditorialProject.this) { parts.put(String.valueOf(p), arr); parts.put("by" + p, "gemini"); parts.put("wide" + p, true); save(); }
                        }
                        @Override public boolean onlyGood() { return forWord; }
                        @Override public void unheard(double from, double to) {
                            synchronized (EditorialProject.this) { try { EditorialProject.this.unheard(from, to); } catch (JSONException ignored) { } }
                        }
                    });
                    cuttable |= missing != null;
                } catch (java.io.InterruptedIOException | WakeUp.Tomorrow e) { throw e;
                } catch (Exception e) { state.put("geminiFailed", String.valueOf(e.getMessage())); }
            }
            int count = GeminiWriter.parts(duration);
            // Audio Gemini can't take in parts and nothing heard yet: the older ways below (whole file, then phone).
            if (!cuttable) { state.remove("parts"); saved = null; }
            else {
            if (missing == null) { missing = new java.util.TreeSet<>(); for (int p = 0; p < count; p++) if (!parts.has(String.valueOf(p))) missing.add(p); }
            {
                // Gemini stopped halfway: the parts it heard are saved, and it goes on from there when it is back.
                if (!missing.isEmpty() && !geminiKey.isEmpty()) { save(); waitIfFull(new IOException(GeminiWriter.LAST_PART_ERROR), "escuchando la clase"); }
                if (!missing.isEmpty() && forWord) {
                    throw new IOException("Gemini no pudo escuchar " + (missing.size() == 1 ? "una parte" : missing.size() + " partes") + " de la clase (" + GeminiWriter.LAST_PART_ERROR + ").");
                }
                // Clips: the phone hears only what is still missing.
                // The phone's ear for what Gemini could not hear is the big Whisper (large-v3 turbo): in a test on an
                // old class it wrote "pogroms, minián, Yeshivot, Sanhedrín" where the small one wrote nonsense.
                WhisperEngine.Model model = WhisperEngine.Model.TURBO;
                int n = 0;
                for (int p : missing) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
                    // With the seconds it shares with the parts beside it, like Gemini: the texts are sewn below.
                    double a = Math.max(0, GeminiWriter.partStart(p) - GeminiWriter.OVERLAP), b = Math.min(duration, GeminiWriter.partEnd(p, duration) + GeminiWriter.OVERLAP);
                    final String prefix = "Escuchando en el teléfono la parte " + (++n) + " de " + missing.size() + " ";
                    // The number is of the whole class (that of each piece made the bar jump to the end and stay there).
                    final double before = count - missing.size() + n - 1;
                    status.set(prefix + "(" + (int) (100 * before / count) + "%)");
                    // Whisper takes at most three minutes at a time: the five-minute part is heard in pieces of up to 90
                    // seconds (asking for the whole part used to fail), each cut at a pause of the voice.
                    org.json.JSONArray arr = new org.json.JSONArray();
                    for (double next = a; next + .02 < b; ) {
                        final double x0 = next, x1 = pause(uri, x0, b); next = x1;
                        final double from = (x0 - a) / (b - a), wide = (x1 - x0) / (b - a);
                        String raw = WhisperEngine.transcribe(context, uri, x0, x1, model, language(), x -> {
                            java.util.regex.Matcher m = BLOCK.matcher(x);
                            if (m.find()) status.set(prefix + "(" + (int) (100 * (before + from + wide * Math.min(100, Integer.parseInt(m.group(1))) / 100) / count) + "%)");
                            else status.set(prefix + "· " + x.replace("%", " por ciento") + " (" + (int) (100 * (before + from) / count) + "%)");
                        });
                        for (Captions.Cue cue : Captions.parse(raw, x1 - x0)) arr.put(new org.json.JSONArray().put(x0 + cue.start).put(cue.text));
                    }
                    parts.put(String.valueOf(p), arr); parts.put("by" + p, "whisper"); parts.put("wide" + p, true); save();
                }
                // Everything heard: the parts become the class's blocks (the parts stay as the original copy).
                java.util.List<GeminiWriter.Line> lines = otherEar(uri, sewn(parts, count), duration, status);
                write(lines, blocks, duration);
                if (blocks.length() > 0) {
                    state.put("transcriber", missing.isEmpty() ? "gemini" : "gemini+whisper");
                    state.put("transcribed", true);
                    save();
                    return;
                }
            }
            }
        }
        // Audio that can't be cut goes to Gemini whole.
        if (blocks.length() == 0 && geminiOk && state.optJSONObject("parts") == null) {
            try {
                java.util.List<GeminiWriter.Line> lines = GeminiWriter.transcribe(context, geminiKey, uri, duration, expected, language(), status);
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
                blocks = new JSONArray(); state.put("blocks", blocks); state.put("geminiFailed", String.valueOf(e.getMessage())); save();
                waitIfFull(e, "escuchando la clase"); if (forWord) { throw new IOException("Gemini no pudo escuchar la clase (" + e.getMessage() + ")."); }
            }
        }
        // Only for clips: the phone hears it.
        if (blocks.length() == 0) state.put("timelineVersion", 1);
        double a = blocks.length() == 0 ? 0 : blocks.getJSONObject(blocks.length() - 1).getDouble("end");
        WhisperEngine.Model model = WhisperEngine.Model.valueOf(state.getString("model"));
        while (a + .02 < duration) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Transcripción pausada.");
            double b = pause(uri, a, duration);
            String prefix = "Escuchando la clase en el teléfono · " + shortTime(a, duration) + " de " + shortTime(duration, duration) + " ";
            final int done = (int)Math.floor(100 * a / duration);
            status.set(prefix + "(" + done + "%)");
            final double blockStart = a, blockEnd = b;
            String raw = WhisperEngine.transcribe(context, uri, a, b, model, language(), s -> {
                java.util.regex.Matcher m = BLOCK.matcher(s);
                if (m.find()) {
                    double fraction = Math.min(100, Integer.parseInt(m.group(1))) / 100.0;
                    int overall = (int)Math.floor(100 * (blockStart + fraction * (blockEnd - blockStart)) / duration);
                    status.set(prefix + "(" + overall + "%)");
                    // The download of the model has its own number: taken for the class's, the bar jumped to 51% and stayed.
                } else status.set(prefix + s.replace("%", " por ciento") + " (" + done + "%)");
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
        state.put("transcriber", "phone");
        state.put("transcribed", true);
        save();
    }

    /** Hebrew terms with their correct spelling, for Gemini (user's own words first). */
    /** His spellings for this class, as they go in every request. */
    String spelling() { return glossary(); }
    /** The text there was goes to "Versiones anteriores" (the last five). */
    void keepVersion(String kind, String was) throws Exception {
        JSONArray v = state.optJSONArray("versions_" + kind); if (v == null) v = new JSONArray();
        v.put(new JSONObject().put("when", System.currentTimeMillis()).put("text", was)); while (v.length() > 5) v.remove(0); state.put("versions_" + kind, v);
    }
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
        if (!state.optBoolean("transcribed")) throw new IllegalStateException("Primero termina la transcripción.");
        String cached = text(brief ? "brief" : "full");
        if (STAMP.matcher(cached).find()) { // an older draft copied the transcript with times: write it again
            state.put("drafts", new JSONArray()); state.put("briefs", new JSONArray());
            state.put("full", ""); state.put("brief", ""); save(); cached = "";
        }
        if (!cached.trim().isEmpty()) return cached;
        String geminiKey = GeminiWriter.key(context); needGemini(geminiKey, brief ? "haciendo el folleto" : "redactando el Word");
        try {
            String full = text("full");
            if (full.trim().isEmpty()) {
                StringBuilder all = new StringBuilder();
                JSONArray bl = state.getJSONArray("blocks");
                for (int i = 0; i < bl.length(); i++) all.append(prose(bl.getJSONObject(i).optString("raw"))).append("\n\n");
                final boolean editorialSpanish = "es".equals(language());
                final String source = editorialSpanish ? transcript() : all.toString();
                if (editorialSpanish) full = draftSpanishWord(geminiKey, source, status);
                else {
                    full = clean(ticking(status, "Redactando el Word con Gemini", Math.round(source.length() * .8f), () -> GeminiWriter.full(geminiKey, source, glossary(),
                            WritingStyle.get(context), state.optString("title"), language())));
                    full = completed(geminiKey, source, full, "Word", status);
                }
                state.put("full", full); state.put("writer", "gemini");
                if (editorialSpanish) { state.put("editorialProtocol", 1); keepForLater(full, 0); state.remove("editorialWork"); }
                save(); Advance.done(folder);
            }
            if (!brief) return full;
            // From the Word as he left it, with his corrections.
            final String written = text("fullEdited").trim().isEmpty() ? full : text("fullEdited");
            int target = briefWords() > 0 ? briefWords() : Math.max(500, Math.round(written.trim().split("\\s+").length * .45f));
            String b = clean(ticking(status, "Preparando el folleto con Gemini", target * 6, () -> GeminiWriter.brief(geminiKey, written, language(), briefWords(), "es".equals(language()) ? BookTranslation.voiceFor(context, 0, written.substring(0, Math.min(written.length(), SECTION_CHARS))) + "\nDICCIONARIO (grafías):\n" + glossary() : "")));
            if ("es".equals(language())) try {
                String[] one = {EditorialProtocol.typography(BookTranslation.commas(b))};
                BookTranslation.lastHand(context, geminiKey, one, "", written, glossary(), "", briefWords() > 0, status, "del folleto");
                b = BookTranslation.polish(one[0]).replaceAll("(?m)^# ", "## ");
            } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; }
            catch (Exception e) { Diag.note("Folleto sin pulir: " + e.getMessage()); }
            // The page limit is a limit: Gemini took "about N words" as a suggestion (7 pages for 3). Over by more
            // than 10%, it is asked to bring it down to the number, keeping the most important teachings.
            for (int tries = 0; briefWords() > 0 && tries < 2 && b.trim().split("\\s+").length > briefWords() * 1.1; tries++) {
                final String longer = b; final int max = briefWords();
                b = clean(ticking(status, "Ajustando el folleto a las hojas elegidas", max * 6, () -> GeminiWriter.shorten(geminiKey, longer, max, language())));
            }
            // Without a page limit the folleto must keep every teaching too (with a limit, what doesn't fit goes red).
            if (briefWords() <= 0) b = completed(geminiKey, written, b, "folleto", status);
            if ("es".equals(language())) notSaid(geminiKey, written, b, status);
            state.put("brief", b); save();
            return b;
        } catch (java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) {
            if ("es".equals(language()) && e instanceof EditorialProtocol.IncompleteException) throw e;
            waitIfFull(e, brief ? "haciendo el folleto" : "redactando el Word");
            throw e;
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
        // It thinks for a while before the first word: the line says how long, so it does not look stuck.
        final java.util.concurrent.atomic.AtomicBoolean writing = new java.util.concurrent.atomic.AtomicBoolean(); final long began = android.os.SystemClock.elapsedRealtime();
        Thread clock = new Thread(() -> {
            try {
                while (true) {
                    Thread.sleep(15000); long s = (android.os.SystemClock.elapsedRealtime() - began) / 1000;
                    synchronized (writing) { if (writing.get()) return; status.set(what + " (0%) · Gemini está pensando, lleva " + (s < 60 ? s + " s" : s / 60 + " min")); }
                }
            } catch (Exception ignored) { }
        }, "redaccion-reloj");
        clock.setDaemon(true); clock.start();
        GeminiWriter.PROGRESS.set(chars -> {
            if (chars > 0 && !writing.get()) synchronized (writing) { writing.set(true); }
            int p = (int) Math.min(99, Math.round(100.0 * chars / Math.max(1, expectedChars)));
            if (p == shown[0]) return;
            shown[0] = p;
            try { status.set(what + " (" + p + "%)"); } catch (RuntimeException e) { throw e; }
        });
        try { String r = call.call(); status.set(what + " (100%)");
            // Gemini stopped before the end (too long, blocked, connection cut): kept, but marked so it is said.
            WAS_CUT.set(GeminiWriter.cutShort() ? GeminiWriter.FINISH.get() : null);
            return r; }
        finally { synchronized (writing) { writing.set(true); } clock.interrupt(); GeminiWriter.PROGRESS.remove(); }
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
            // What may be missing is only reported (Comprobar fidelidad); it is never written into the document by itself.
            if (true) return doc;
            status.set("Agregando " + missing.length() + (missing.length() == 1 ? " parte que faltaba" : " partes que faltaban") + " al " + what + "…");
            return clean(insertMissing(doc, missing));
        } catch (java.util.concurrent.CancellationException e) { throw e;
        } catch (Exception e) {
            // The check could not finish: the document stays as it was, and the screen says it was not checked.
            try { state.put("review" + what, new org.json.JSONObject().put("complete", false).put("error", String.valueOf(e.getMessage()))); } catch (Exception ignored) { }
            return doc; }
    }
    /** Three durable roles: map the original, write with the original and map, audit against both. */
    /**
     * The Word, section by section. Gemini only ever sees one stretch of the class (about ten minutes) and writes that
     * stretch: with nothing else in front of it, it has nowhere to take a story from that wasn't said. Each finished
     * section is kept, so a pause or an error resumes at the next one. Then every paragraph is checked against its own
     * stretch: one whose words were not said there is marked red (!!) for the user to look at; nothing is added or
     * removed by itself.
     */
    private String draftSpanishWord(String key, String source, YouTubeEngine.Status status) throws Exception {
        try {
            String style = WritingStyle.get(context), title = state.optString("title"), dictionary = glossary();
            JSONArray blocks = state.getJSONArray("blocks");
            java.util.List<String> parts = new java.util.ArrayList<>();
            // Bigger parts than up to 1.9.80 (told in one go, a class of 17 minutes kept its thread, and it is half the requests); a Word already begun goes on with its own.
            JSONObject begun = state.optJSONObject("editorialWork"); boolean same = begun != null && (begun.optJSONArray("ideas") != null || begun.optJSONArray("sections") != null && begun.optJSONArray("sections").length() > 0); final int chars = same ? begun.optInt("chars", SECTION_CHARS) : WHOLE_CHARS;
            StringBuilder cur = new StringBuilder(); java.util.List<double[]> when = new java.util.ArrayList<>(); // when each section begins and ends in the class
            for (int i = 0; i < blocks.length(); i++) {
                String t = STAMP.matcher(blocks.getJSONObject(i).optString("raw")).replaceAll("").trim();
                if (t.isEmpty()) continue;
                if (cur.length() > 0 && cur.length() + t.length() > chars) { parts.add(cur.toString()); cur.setLength(0); }
                double a = blocks.getJSONObject(i).optDouble("start", 0), b = blocks.getJSONObject(i).optDouble("end", a);
                if (cur.length() == 0) when.add(new double[]{a, b}); else when.get(when.size() - 1)[1] = b;
                cur.append(t).append("\n\n");
            }
            if (cur.length() > 0) parts.add(cur.toString());
            if (parts.isEmpty()) throw new IOException("La transcripción está vacía.");
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(("sections-v3\n" + source + "\n" + style + "\n" + title + "\n" + dictionary).getBytes(StandardCharsets.UTF_8));
            StringBuilder fingerprint = new StringBuilder();
            for (byte b : digest) fingerprint.append(String.format(Locale.ROOT, "%02x", b & 255));
            JSONObject work = state.optJSONObject("editorialWork");
            // Finishing a Word already given: its sections stay, whatever changed in the settings since.
            if (work != null && work.optBoolean("finishing")) { if (work.optJSONArray("sections") == null || work.optJSONArray("sections").length() != parts.size()) throw new IOException(CHANGED); work.put("fingerprint", fingerprint.toString()); }
            // Half written, with the same class: a word learned from what he corrects meanwhile is for the sections to come, it does not start all over.
            String heard = Integer.toHexString(source.hashCode()) + "." + source.length(); JSONArray half = work == null ? null : work.optJSONArray("sections");
            if (half != null && half.length() > 0 && heard.equals(work.optString("heard"))) work.put("fingerprint", fingerprint.toString());
            if (work == null || !fingerprint.toString().equals(work.optString("fingerprint"))) {
                Advance.clear(folder); work = new JSONObject().put("fingerprint", fingerprint.toString()).put("sections", new JSONArray()).put("chars", chars);
                state.put("editorialWork", work); save();
            }
            work.put("heard", heard); JSONArray done = work.optJSONArray("sections"); Judge judge = said(key);
            if (done == null) { done = new JSONArray(); work.put("sections", done); }
            final String[] ideas = done.length() < parts.size() ? ideas(key, work, parts, title, dictionary, status) : null;
            final ClassPlan plan = plan(key, work, parts, title, done.length(), status); state.put("planned", plan != null); // "Oír en la clase" looks for each paragraph anywhere
            // With a plan the sections are themes and not stretches: what each one has to say are its ideas, and what it may say is what was said where they come from.
            final java.util.List<String> heardIn = plan == null ? parts : new java.util.ArrayList<>(), mustSay = plan == null ? parts : new java.util.ArrayList<>();
            if (plan != null) for (int i = 0; i < parts.size(); i++) { StringBuilder b = new StringBuilder(); for (int p : plan.from(i)) b.append(parts.get(p)).append("\n"); heardIn.add(b.toString().trim()); mustSay.add(plan.said(i)); }
            final String speech = BookTranslation.asset(context, "del_habla.txt");
            for (int i = done.length(); i < parts.size(); i++) {
                final int n = i;
                // The ones that already have the next one written are looked over and given to read; what one lacks may be in the next.
                polishSections(key, work, done, mustSay, source, dictionary, status, i - 1); publish(judge, work, done, heardIn, plan != null, status);
                final String before = i == 0 ? "" : lastParagraph(done.getString(i - 1)); final String soFar = i == 0 ? "" : done.getString(i - 1);
                String told = ideas == null || plan != null ? "" : ClassWays.forSection(ideas, n, ClassWays.examples(speech, ideas[n], n, 3));
                StringBuilder verses = new StringBuilder(); JSONArray known = state.optJSONArray("passages");
                for (int p : plan == null ? java.util.Collections.singleton(n) : plan.from(n)) { int a = (int) (when.get(p)[0] / 300), z = (int) (Math.max(0, when.get(p)[1] - 1) / 300); if (verses.length() < 9000) for (String v : passagesOf(known, a, z, a, 9000 - verses.length()).split("\n(?=\\[)")) if (!v.isEmpty() && verses.indexOf(v) < 0) verses.append(verses.length() > 0 ? "\n" : "").append(v); }
                final int spoken = plan == null ? ClassWays.words(parts.get(n)) : plan.words(n); String more = "", piece = null;
                for (int go = 0; go < 2; go++) {
                    final String extra = more; String now;
                    try {
                        now = pasuk(EditorialProtocol.typography(BookTranslation.commas(clean(ticking(status, (go == 0 ? "Redactando sección " : "Dándole su lugar a cada idea · sección ") + (i + 1) + " de " + parts.size(), spoken * 5,
                                () -> plan == null ? GeminiWriter.section(key, parts.get(n), dictionary, (style == null ? "" : style) + BookTranslation.voiceFor(context, n, parts.get(n)), title, n, parts.size(), before, told, ClassWays.sources(verses.toString()))
                                        : GeminiWriter.told(key, BookTranslation.asset(context, "narrador.txt") + (style == null || style.trim().isEmpty() ? "" : "\nPREFERENCIAS DEL AUTOR (no son fuente de hechos): " + style.trim() + "\n") + BookTranslation.voiceFor(context, n, plan.said(n), false, folder.getName())
                                                + "\n\nGRAFÍA DE NOMBRES Y TÉRMINOS (no es fuente de nada):\n" + dictionary + "\n\nTÍTULO DE LA CLASE: " + title + "\n" + (verses.length() == 0 ? "" : "\n" + ClassWays.sources(verses.toString()) + "\n")
                                                + plan.forSection(n, heardIn.get(n)) + (n == 0 ? "" : "\nASÍ VA EL CAPÍTULO HASTA AQUÍ (sigue desde el final, no lo repitas):\n" + soFar + "\n") + plan.how(n) + extra))))));
                    } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; }
                    catch (Exception e) { if (piece == null || Thread.currentThread().isInterrupted()) throw e; Diag.note("Sección " + (i + 1) + ": quedó corta y no hubo lugar para otra vez: " + e.getMessage()); break; }
                    if (piece == null || ClassWays.words(now) > ClassWays.words(piece)) { if (piece != null) Diag.note("Sección " + (i + 1) + ": de " + ClassWays.words(piece) + " a " + ClassWays.words(now) + " palabras."); piece = now; }
                    if (plan == null || !ClassPlan.squeezed(spoken, piece)) break;
                    more = ClassPlan.fuller(piece, spoken);
                }
                // Old habit of the model: & + = in front of titles, subtitles and pesukim. A subtitle stays a subtitle
                // (##), and the signs go.
                piece = piece.replaceAll("(?m)^[&=]\\s*", "## ").replaceAll("(?m)^\\+\\s*", "").replaceAll("(?m)^## ## ", "## ").replaceAll("(?m)^# ", "## ");
                if (piece.trim().isEmpty()) throw new IOException("La sección " + (i + 1) + " quedó vacía.");
                if (plan != null) piece = onlyWhatHeSaid(key, judge, heardIn.get(n), spoken, piece, "sección " + (i + 1) + " de " + parts.size(), status);
                else piece = ClassWays.once(notSwollen(key, spoken, piece, "sección " + (i + 1) + " de " + parts.size(), status));
                done.put(piece); save(); BookTranslation.answered(context);
            }
            polishSections(key, work, done, mustSay, source, dictionary, status, done.length()); if (!work.optBoolean("finishing")) publish(judge, work, done, heardIn, plan != null, status);
            // The meaning check: only sentences whose content the class did not say turn their paragraph red.
            // (Comparing words could not tell a faithful rewrite from an invented story: both matched 20-30%.)
            // It was asked to a Gemma that Google no longer serves, and a check that failed looked like one that passed. Now the
            // same judge as the books reads it, and a section nobody could read is said.
            int unread = 0; JSONArray invented = new JSONArray();
            StringBuilder doc = new StringBuilder();
            int flagged = 0, paragraphs = 0;
            for (int i = 0; i < parts.size(); i++) {
                status.set("Revisando que no haya nada inventado · sección " + (i + 1) + " de " + parts.size());
                java.util.List<String> bad = madeUp(judge, work, done, heardIn, i, plan != null);
                if (bad == null) { unread++; bad = new java.util.ArrayList<>(); }
                for (String b : bad) invented.put(b);
                doc.append(Advance.mark(i)).append("\n");
                for (String para : done.getString(i).split("\\n")) {
                    String s = para.trim();
                    if (s.isEmpty()) { doc.append("\n"); continue; }
                    if (!s.startsWith("## ")) paragraphs++;
                    boolean red = false; String flat = s.replaceAll("\\s+", " ");
                    for (String b : bad) if (flat.contains(b)) { red = true; break; }
                    if (red && !s.startsWith("!! ")) { doc.append("!! ").append(s).append("\n"); flagged++; }
                    else doc.append(s).append("\n");
                }
                doc.append("\n");
            }
            // Quoted sources checked against Sefaria: a page or verse that does not exist turns its paragraph red.
            status.set("Comprobando las fuentes citadas en Sefaria…");
            unsaid(key, doc, source, status);
            java.util.List<String> wrongSources = new java.util.ArrayList<>();
            try { Sources.check(doc, wrongSources); } catch (Exception ignored) { }
            JSONArray missing = work.optJSONArray("missing"); if (missing == null) missing = new JSONArray(); unread = Math.max(unread, work.optInt("unread"));
            Diag.note("Word revisado contra la clase: " + parts.size() + " secciones, " + unread + " sin revisar, " + flagged + " párrafos en rojo, " + missing.length() + " ideas que pueden faltar, " + work.optInt("unpolished") + " sin pulir.");
            JSONArray unheard = state.optJSONArray("unheard"), quotes = wrongQuotes(key, doc.toString(), status);
            state.put("reviewWord", new JSONObject().put("complete", unread == 0).put("verified", unread == 0 && missing.length() == 0 && flagged == 0 && wrongSources.isEmpty() && (unheard == null || unheard.length() == 0))
                    .put("unread", unread).put("unpolished", work.optInt("unpolished")).put("unheard", unheard)
                    .put("wrongSources", new JSONArray(wrongSources)).put("unsaid", work.optJSONArray("unsaid")).put("quotes", quotes)
                    .put("sections", parts.size()).put("paragraphs", paragraphs).put("flagged", flagged)
                    .put("missing", missing).put("invented", invented));
            return Advance.whole(folder, doc.toString()).replaceAll("\n{3,}", "\n\n").trim();
        } catch (java.util.concurrent.CancellationException ex) { throw ex; }
        catch (InterruptedIOException ex) { throw ex; }
        catch (EditorialProtocol.IncompleteException ex) { throw ex; }
        catch (Exception ex) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
            JSONObject at = state.optJSONObject("editorialWork"); waitIfFull(ex, "redactando el Word (" + (at == null || at.optJSONArray("sections") == null ? 0 : at.optJSONArray("sections").length()) + " secciones listas)");
            throw new EditorialProtocol.IncompleteException(String.valueOf(ex.getMessage()));
        }
    }
    /**
     * A place between brackets that is neither one of the Pesukim found for this class nor said by the Rab was put there by
     * Gemini, from memory. The page is read: if it does say that, it stays; if not, or it can't be read, the brackets go (the
     * sentence stays) and he is told. In "ELUL" they were [Eyob 11, 17], [Yoma 20B] and [Bamidbar Rabá 1, 7].
     */
    private void unsaid(String key, StringBuilder doc, String said, YouTubeEngine.Status status) throws Exception {
        java.util.List<String> known = new java.util.ArrayList<>(); JSONArray all = state.optJSONArray("passages"); for (int i = 0; all != null && i < all.length(); i++) known.add(all.getJSONObject(i).optString("ref"));
        Judge judge = new Judge((text, q) -> GeminiWriter.decide(key, text, q, "he"), null); JSONArray out = new JSONArray(); int n = 0;
        for (String[] p : Sources.unsaid(doc.toString(), said, known)) {
            if (n++ >= 25) break;
            status.set("Comprobando los lugares que el Rab no dijo · " + n); Boolean there = null;
            try { String page = p[1] == null ? null : Sources.pasuk(p[1]); if (page != null && !page.isEmpty()) there = judge.says(page, p[2]); }
            catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; } catch (Exception e) { Diag.note("Lugar " + p[0] + ": " + e.getMessage()); }
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
            if (there != null && there) continue;
            for (int at; (at = doc.indexOf(" " + p[0])) >= 0; ) doc.delete(at, at + p[0].length() + 1); for (int at; (at = doc.indexOf(p[0])) >= 0; ) doc.delete(at, at + p[0].length());
            out.put(p[0]);
        }
        JSONObject work = state.optJSONObject("editorialWork"); if (work != null) work.put("unsaid", out);
        if (n > 0) Diag.note("Lugares que el Rab no dijo: " + n + "; quitados " + out.length() + (out.length() > 0 ? ": " + out.join(" ").replace("\"", "") : ""));
    }
    /**
     * The Rab quotes by heart, and a poor recording does the rest: each Pasuk quoted with its place is compared with the
     * Hebrew of Sefaria. One that says something else is told, never changed.
     */
    private JSONArray wrongQuotes(String key, String doc, YouTubeEngine.Status status) throws Exception {
        JSONArray out = new JSONArray(); Judge judge = new Judge((text, q) -> GeminiWriter.decide(key, text, q, "he"), null); int n = 0;
        try {
            for (String[] q : Sources.quotes(doc)) {
                if (n++ >= 40) break;
                status.set("Comparando los Pesukim citados con Sefaria · " + n);
                String he = Sources.pasuk(q[2]);
                if (he != null && !judge.quotes(he, q[0])) out.put(new JSONObject().put("quote", q[0]).put("place", q[1]).put("pasuk", he));
            }
        } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; } catch (Exception e) { Diag.note("Pesukim: " + e.getMessage()); }
        if (n > 0) Diag.note("Pesukim comparados: " + n + ", no coinciden " + out.length());
        return out;
    }
    /**
     * The first of the two steps ({@link ClassWays}): what the whole class teaches, idea by idea, before writing a line. The
     * judge looks for what the list left out. Null when Gemini didn't give a list that can be used: then each section is
     * written straight from what was said, as before.
     */
    private String[] ideas(String key, JSONObject work, java.util.List<String> parts, String title, String names, YouTubeEngine.Status status) throws Exception {
        JSONArray kept = work.optJSONArray("ideas");
        if (kept != null) { if (kept.length() != parts.size()) return null; String[] out = new String[kept.length()]; for (int i = 0; i < out.length; i++) out[i] = kept.getString(i); return out; }
        int all = 0; for (String p : parts) all += p.length();
        String[] out = null;
        try { out = ClassWays.parts(ticking(status, "Redactando · paso 1 de " + (parts.size() + 2) + ", entendiendo toda la clase", Math.max(2000, all / 2), () -> GeminiWriter.ideas(key, ClassWays.outline(parts, title, names))), parts.size()); }
        catch (EditorialProtocol.IncompleteException e) { Diag.note("Ideas de la clase: " + e.getMessage()); }
        if (out == null) { Diag.note("Ideas de la clase: sin lista útil; se escribe directo."); work.put("ideas", new JSONArray()); save(); return null; }
        Judge judge = said(key); int lost = 0, unread = 0; String whole = String.join("\n", out);
        for (int i = 0; i < out.length; i++) {
            status.set("Redactando · paso 2 de " + (parts.size() + 2) + ", viendo que no falte ninguna idea"); java.util.List<Judge.Lost> l = null;
            try { l = judge.missed(parts.get(i), whole); } catch (InterruptedIOException e) { throw e; } catch (Exception e) { Diag.note("Ideas de la clase: " + e.getMessage()); }
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
            if (l == null) { unread++; continue; } if (l.isEmpty()) continue;
            StringBuilder b = new StringBuilder(out[i]).append("\nTAMBIÉN SE DIJO AQUÍ (así se habló: toma la idea, no las palabras, y ponla donde corresponda):"); for (int k = 0; k < Math.min(20, l.size()); k++) b.append("\n- «").append(l.get(k).idea).append("»");
            lost += Math.min(20, l.size()); out[i] = b.toString();
        }
        Diag.note("Ideas de la clase: " + whole.split("\n").length + " líneas en " + out.length + " partes; el juez agregó " + lost + (unread > 0 ? ", " + unread + " partes sin revisar" : ""));
        work.put("ideas", new JSONArray(java.util.Arrays.asList(out))); save();
        return out;
    }
    /** Told well, it says things that sound good and nobody said. They are looked for, and taken out in one request; what is still there goes in red, as always. */
    private String onlyWhatHeSaid(String key, Judge judge, String heard, int spoken, String piece, String where, YouTubeEngine.Status status) throws Exception {
        String by = GeminiWriter.BEST_USED.get(), note = "Redacción, " + where + ": " + spoken + " palabras habladas, " + ClassWays.words(piece) + " escritas, " + ClassWays.spoken(piece) + "% entre comillas" + (by == null ? "" : ", " + by); java.util.List<String> bad = null;
        try {
            status.set("Viendo que no diga nada de más · " + where); bad = judge.invented(heard, piece, true); if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
            java.util.List<String> more = bad == null ? new java.util.ArrayList<>() : bad; note += bad == null ? "; nadie la pudo revisar" : "; " + more.size() + " frases de más";
            if (!more.isEmpty() || ClassPlan.dressed(spoken, piece) || !ClassPlan.phonetic(piece).isEmpty()) {
                final String was = piece; String less = pasuk(EditorialProtocol.typography(BookTranslation.commas(clean(ticking(status, "Quitando lo que el Rab no dijo · " + where, piece.length(), () -> GeminiWriter.told(key, ClassPlan.trim(was, spoken, more, heard))))))).replaceAll("(?m)^# ", "## ");
                int now = ClassWays.words(less); boolean good = now >= Math.min(ClassWays.words(piece), spoken) * .75; note += "; otra vez, " + now + " palabras" + (good ? "" : ": no se usó"); if (good) piece = less;
            }
        } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) { if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada."); note += "; no se pudo repasar: " + e.getMessage(); }
        Diag.note(note + "."); return piece;
    }
    /** The order of the chapter ({@link ClassPlan}), asked once. Null: a Word begun without it, or an answer that can't be used; then it goes by stretches, as before. */
    private ClassPlan plan(String key, JSONObject work, java.util.List<String> parts, String title, int written, YouTubeEngine.Status status) throws Exception {
        JSONArray kept = work.optJSONArray("ideas"); if (kept == null || kept.length() != parts.size()) return null;
        String[] ideas = new String[kept.length()]; int[] said = new int[ideas.length]; for (int i = 0; i < ideas.length; i++) { ideas[i] = kept.getString(i); said[i] = ClassWays.words(parts.get(i)); }
        String answer = work.optString("plan", null);
        if (answer == null) {
            if (written > 0 || work.optBoolean("finishing")) return null;
            final String ideasAsk = ClassPlan.ask(ideas, title), ask = ideasAsk == null ? null : HisWord.model(BookTranslation.hisClasses(context), folder.getName()) + "\n" + ideasAsk; answer = "";
            if (ask != null) try { answer = ticking(status, "Redactando · poniendo en orden el capítulo", 1200, () -> GeminiWriter.ideas(key, ask)); } catch (EditorialProtocol.IncompleteException e) { Diag.note("Plan del capítulo: " + e.getMessage()); }
            ClassPlan p = ClassPlan.read(answer, ideas, said); Diag.note("Plan del capítulo: " + (p == null ? "no sirvió; se escribe en el orden de la clase." : p.note() + ".")); if (p == null) answer = "";
            work.put("plan", answer); save(); return p;
        }
        return answer.isEmpty() ? null : ClassPlan.read(answer, ideas, said);
    }
    /**
     * What none of the checks saw in "ELUL 3.0": everything was there and nothing was made up, and it was longer than what was
     * said. A section as long as the speaking is asked once more without the way of speaking; what may get lost is looked for right after.
     */
    private String notSwollen(String key, int said, String piece, String where, YouTubeEngine.Status status) throws Exception {
        String by = GeminiWriter.BEST_USED.get(), note = "Redacción, " + where + ": " + said + " palabras habladas, " + ClassWays.words(piece) + " escritas, " + ClassWays.spoken(piece) + "% entre comillas" + (by == null ? "" : ", " + by);
        if (said >= 300 && ClassWays.words(piece) > said * .95) try {
            int most = Math.round(said * .8f); final String long_ = piece;
            String less = pasuk(EditorialProtocol.typography(BookTranslation.commas(clean(ticking(status, "Quitando lo que quedó hablado · " + where, most * 6, () -> GeminiWriter.tighter(key, long_, most)))))).replaceAll("(?m)^# ", "## ");
            int now = ClassWays.words(less);
            if (now < ClassWays.words(piece) && now > most * .6) { piece = less; note += "; otra vez, " + now + " palabras, " + ClassWays.spoken(less) + "% entre comillas"; } else note += "; otra vez, " + now + " palabras: no se usó";
        } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; }
        catch (Exception e) { if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada."); note += "; no se pudo acortar: " + e.getMessage(); }
        Diag.note(note + "."); return piece;
    }
    /** Who reads what was written against what was said in the class. */
    private Judge said(String key) { return new Judge((text, q) -> GeminiWriter.decide(key, text, q, "voz"), null, true); }
    /** The folleto is written from the Word: what it says and the Word does not is listed in Comprobar fidelidad. */
    private void notSaid(String key, String word, String brief, YouTubeEngine.Status status) throws Exception {
        try {
            status.set("Revisando que el folleto no diga nada de más…");
            java.util.List<String> more = said(key).invented(word, brief); JSONObject rv = state.optJSONObject("reviewfolleto"); if (rv == null) rv = new JSONObject();
            if (more == null) rv.put("complete", false);
            else { JSONArray all = rv.optJSONArray("invented"); if (all == null) all = new JSONArray(); for (String m : more) if (!all.toString().contains(JSONObject.quote(m))) all.put(m); rv.put("invented", all); }
            state.put("reviewfolleto", rv);
        } catch (InterruptedIOException e) { throw e; }
        catch (Exception e) { Diag.note("Revisión del folleto: " + e.getMessage()); }
    }
    /** What was taught in each of these stretches and is not in its section; a stretch nobody could read counts as unread. */
    /** Each section with the ones beside it: what was said here may be written there, joined to its question, and it is not missing. */
    private static String[] beside(JSONArray done, int from, String[] some) {
        String[] out = new String[some.length];
        for (int k = 0; k < out.length; k++) {
            String before = k > 0 ? some[k - 1] : from > 0 ? done.optString(from - 1) : "", after = k + 1 < some.length ? some[k + 1] : done.optString(from + k + 1);
            out[k] = (before + "\n\n" + some[k] + "\n\n" + after).trim();
        }
        return out;
    }
    private java.util.Map<Integer, java.util.List<Judge.Lost>> missed(Judge judge, String[] stretches, String[] sections, int[] unread) throws Exception {
        java.util.Map<Integer, java.util.List<Judge.Lost>> out = new java.util.TreeMap<>();
        for (int k = 0; k < sections.length; k++) {
            java.util.List<Judge.Lost> l = null;
            try { l = judge.missed(stretches[k], sections[k]); }
            catch (InterruptedIOException e) { throw e; } catch (Exception e) { Diag.note("Ideas de la clase: " + e.getMessage()); }
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
            if (l == null) unread[0]++; else if (!l.isEmpty()) out.put(k, l);
        }
        return out;
    }
    /**
     * Looks for what was taught in the class and did not make it to the section, and writes again only those paragraphs, with it in
     * its place. The rest stays as it was written: up to 1.9.76 every paragraph went through a second hand that could add but never
     * take away, and the Word came out longer than the class. What is still not
     * there is listed in Comprobar fidelidad, with its minute. Runs before the check for invented content, so whatever this
     * step changed is checked too. With Gemini full it tries a few times; then the Word goes on as written, and says so.
     */
    private void polishSections(String key, JSONObject work, JSONArray done, java.util.List<String> parts, String source, String dictionary, YouTubeEngine.Status status, int until) throws Exception {
        Judge judge = said(key); JSONArray missing = work.optJSONArray("missing"); if (missing == null) { missing = new JSONArray(); work.put("missing", missing); }
        JSONArray left = work.optJSONArray("left"); if (left == null) { left = new JSONArray(); work.put("left", left); }
        boolean finishing = work.optBoolean("finishing");
        // What was missing in the sections that are done again is looked for again.
        for (int k = missing.length() - 1; finishing && k >= 0; k--) for (int i = 0; i < left.length(); i++) if (missing.getJSONObject(k).optInt("section", -1) == left.getInt(i)) { missing.remove(k); break; }
        java.util.List<Integer> pending = new java.util.ArrayList<>(); for (int i = 0; finishing && i < left.length(); i++) pending.add(left.getInt(i));
        for (int from = finishing ? pending.isEmpty() ? done.length() : pending.get(0) : work.optInt("polished"); from < until; ) {
            int to = from, size = 0;
            while (to < until && (to == from || !finishing && size + done.getString(to).length() <= BookTranslation.HAND)) size += done.getString(to++).length();
            String[] some = new String[to - from], heard = new String[to - from]; for (int k = 0; k < some.length; k++) { some[k] = done.getString(from + k); heard[k] = from + k < parts.size() ? parts.get(from + k) : ""; }
            String where = "· sección " + (from + 1) + (to - from > 1 ? " a " + to : "") + " de " + parts.size(); int[] unread = {0};
            status.set("Buscando si falta algo de lo que se dijo " + where);
            java.util.Map<Integer, java.util.List<Judge.Lost>> lost = missed(judge, heard, beside(done, from, some), unread);
            for (int go = 0; ; go++) {
                String[] now = some.clone();
                try {
                    BookTranslation.lastHand(context, key, now, heard, from == 0 ? "" : lastParagraph(done.getString(from - 1)), source, dictionary, "", false, status, where, lost, true, true);
                    for (int k = 0; k < now.length; k++) done.put(from + k, some[k] = BookTranslation.polish(now[k]));
                    if (finishing) for (int k = left.length() - 1; k >= 0; k--) if (left.getInt(k) == from) left.remove(k);
                    break;
                } catch (InterruptedIOException | java.util.concurrent.CancellationException e) { throw e; }
                catch (Exception e) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
                    String m = String.valueOf(e.getMessage());
                    if (GeminiWriter.patient(e, GeminiWriter.BOOK_MODELS, go)) continue;
                    Diag.note("Word sin completar " + where + ": " + m);
                    // There is still a part to write: that waits for Gemini too, and this section is not given half done.
                    if (until < parts.size() && (go >= 2 || GeminiWriter.passing(m) || m.startsWith(GeminiWriter.DAILY))) throw e;
                    if (go >= 2 || GeminiWriter.passing(m) || m.startsWith(GeminiWriter.DAILY)) { if (!finishing) for (int k = from; k < to; k++) left.put(k); work.put("noRoom", m.startsWith(GeminiWriter.DAILY) ? "day" : "busy"); break; }
                    status.set("Gemini está lleno, espero un momento " + where);
                    try { Thread.sleep(30000L * (go + 1)); } catch (InterruptedException x) { Thread.currentThread().interrupt(); throw new InterruptedIOException("Redacción pausada."); }
                }
            }
            // Only what was missing before counts: a second reading does not bring new complaints.
            if (!lost.isEmpty()) {
                int[] ignored = {0}; java.util.Map<Integer, java.util.List<Judge.Lost>> still = missed(judge, heard, beside(done, from, some), ignored);
                for (java.util.Map.Entry<Integer, java.util.List<Judge.Lost>> e : lost.entrySet()) for (Judge.Lost x : e.getValue()) {
                    boolean there = true; if (still.containsKey(e.getKey())) for (Judge.Lost y : still.get(e.getKey())) if (y.idea.equals(x.idea)) { there = false; break; }
                    if (there) continue;
                    String when = evidenceTime(x.idea); if (when.isEmpty() && work.has("plan")) when = nearTime(x.idea); missing.put(new JSONObject().put("source", x.idea).put("reason", "Se dijo en la clase y puede faltar en el Word").put("time", when.isEmpty() ? "Sección " + (from + e.getKey() + 1) : when).put("section", from + e.getKey()));
                }
            }
            work.put("unread", work.optInt("unread") + unread[0]);
            if (finishing) { pending.remove(0); from = pending.isEmpty() ? done.length() : pending.get(0); } else { from = to; work.put("polished", from); }
            save();
        }
        work.put("unpolished", left.length());
    }
    /** What a section says and the class does not; read once, and again only if the section changed since. Null: nobody could read it. */
    private java.util.List<String> madeUp(Judge judge, JSONObject work, JSONArray done, java.util.List<String> parts, int i, boolean planned) throws Exception {
        String text = done.getString(i), k = String.valueOf(i); JSONObject seen = work.optJSONObject("seen"); if (seen == null) { seen = new JSONObject(); work.put("seen", seen); }
        JSONObject s = seen.optJSONObject(k); java.util.List<String> bad = null;
        if (s != null && s.optString("text").equals(text)) { bad = new java.util.ArrayList<>(); JSONArray b = s.getJSONArray("bad"); for (int x = 0; x < b.length(); x++) bad.add(b.getString(x)); return bad; }
        // With what was said just before and after: an idea may be written where it is better explained.
        try { bad = judge.invented(planned ? parts.get(i) : (i > 0 ? parts.get(i - 1) + "\n" : "") + parts.get(i) + (i + 1 < parts.size() ? "\n" + parts.get(i + 1) : ""), text, planned); }
        catch (InterruptedIOException e) { throw e; } catch (Exception e) { Diag.note("Revisión de la sección " + (i + 1) + ": " + e.getMessage()); }
        if (bad != null) seen.put(k, new JSONObject().put("text", text).put("bad", new JSONArray(bad)));
        return bad;
    }
    /** The sections already looked over are given to read and correct while the others are written. */
    private void publish(Judge judge, JSONObject work, JSONArray done, java.util.List<String> parts, boolean planned, YouTubeEngine.Status status) throws Exception {
        int n = Math.min(work.optInt("polished"), done.length()); if (n <= 0 || n <= Advance.sections(folder).size()) return;
        java.util.List<String> ready = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            status.set("Revisando que no haya nada inventado · sección " + (i + 1) + " de " + parts.size());
            java.util.List<String> bad = madeUp(judge, work, done, parts, i, planned); StringBuilder b = new StringBuilder();
            for (String para : done.getString(i).split("\\n")) {
                String s = para.trim(), flat = s.replaceAll("\\s+", " "); boolean red = false; if (bad != null) for (String x : bad) if (flat.contains(x)) { red = true; break; }
                b.append(red && !s.startsWith("!! ") ? "!! " : "").append(s).append("\n");
            }
            ready.add(b.toString().replaceAll("\n{3,}", "\n\n").trim());
        }
        save(); Advance.publish(folder, ready, parts.size());
    }
    /** Sections that Gemini had no room to polish: the Word is given as it is, and what is needed to finish it is kept. */
    private void keepForLater(String full, int tries) throws JSONException {
        JSONObject work = state.optJSONObject("editorialWork"); state.remove("later");
        if (work == null || work.optInt("unpolished") == 0) return;
        // Five times without room: he is told how to do it.
        if (tries >= 5) { JSONObject rv = state.optJSONObject("reviewWord"); if (rv != null) rv.put("alone", true); return; }
        state.put("later", new JSONObject().put("work", new JSONObject(work.toString()).put("finishing", true)).put("text", full).put("tries", tries)
                .put("at", "day".equals(work.optString("noRoom")) ? BookTranslation.nextGeminiDay() : System.currentTimeMillis() + 45 * 60_000L));
    }
    private static final String CHANGED = "la transcripción cambió";
    /** When to come back to finish this Word (0: there is nothing to finish). */
    long later() { JSONObject l = state.optJSONObject("later"); return l == null ? 0 : l.optLong("at"); }
    int laterSections() { JSONObject l = state.optJSONObject("later"); return l == null || l.optJSONObject("work") == null ? 0 : l.optJSONObject("work").optInt("unpolished"); }
    /** Polishes the sections that were left. A Word he already changed by hand is his: it is not touched. @return what to tell him. */
    String finish(YouTubeEngine.Status status) throws Exception {
        JSONObject l = state.optJSONObject("later"); if (l == null) return "No había nada pendiente.";
        String was = state.optString("full");
        if (state.has("fullEdited") || !was.equals(l.optString("text"))) { state.remove("later"); save(); return "Ya lo habías editado, así que no lo toqué."; }
        String key = GeminiWriter.key(context); needGemini(key, "terminando de pulir");
        int had = laterSections(), still; String full; state.put("editorialWork", new JSONObject(l.getJSONObject("work").toString())); aside = true;
        try { full = draftSpanishWord(key, transcript(), status); keepForLater(full, l.optInt("tries") + 1); still = laterSections(); } catch (EditorialProtocol.IncompleteException e) {
            if (!String.valueOf(e.getMessage()).contains(CHANGED)) throw e;
            aside = false; for (EditorialProject p : byFolder(context, folder.getName())) { p.state.remove("later"); p.save(); } return "La clase cambió desde entonces, así que el Word quedó como estaba.";
        } finally { aside = false; }
        // The class as it is now, not as it was when this began: what he did meanwhile stays, and a Word he changed is his.
        java.util.List<EditorialProject> found = byFolder(context, folder.getName()); if (found.isEmpty()) return "Ese Word ya no está.";
        EditorialProject now = found.get(0);
        if (now.state.has("fullEdited") || !was.equals(now.state.optString("full"))) { now.state.remove("later"); now.save(); return "Lo editaste mientras tanto, así que quedó como tú lo dejaste."; }
        if (!full.equals(was)) { now.keepVersion("full", was); now.state.put("full", full); }
        now.state.put("reviewWord", state.opt("reviewWord")); if (state.has("later")) now.state.put("later", state.get("later")); else now.state.remove("later");
        now.save();
        return still == 0 ? "Ya están pulidas todas sus secciones. No tienes que hacer nada." : "Van " + (had - still) + " de " + had + " secciones pulidas. Las demás se terminan solas.";
    }
    /** His word is Pasuk: in his nine books "versículo" is not written once. */
    static String pasuk(String t) { return t.replaceAll("\\bversículos\\b", "Pesukim").replaceAll("\\bversículo\\b", "Pasuk").replaceAll("\\bVersículos\\b", "Pesukim").replaceAll("\\bVersículo\\b", "Pasuk")
            // Hashem in place of every "Dios" left "Hashem, su Hashem" in the Pesukim.
            .replaceAll("\\ballí\\b", "ahí").replaceAll("\\bAllí\\b", "Ahí").replaceAll("\\b([Ss]u|[Tt]u|[Nn]uestro) Hashem\\b", "$1 Dios").replaceAll("\\bvuestro Hashem\\b", "su Dios"); }
    /** About ten minutes of speech: short enough that Gemini keeps to it, long enough to keep a story whole. */
    static final int SECTION_CHARS = 9000, WHOLE_CHARS = 15000;
    private static String lastParagraph(String text) {
        String[] p = text.trim().split("\\n+");
        for (int i = p.length - 1; i >= 0; i--) { String s = p[i].trim(); if (!s.isEmpty() && !s.startsWith("## ")) return s.replaceFirst("^!! ", ""); }
        return "";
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
            if (kind.equals("contenido") && items.length() == 0) throw new IOException("Faltan enseñanzas en el mapa.");
            for (int j = 0; j < items.length(); j++) {
                JSONObject item = items.getJSONObject(j);
                if (!EditorialProtocol.literal(original.getString("text"), item.getString("quote")))
                    throw new IOException("El mapa contiene una cita sin respaldo en su bloque.");
                if (item.getString("idea").trim().isEmpty()) throw new IOException("Enseñanza editorial vacía.");
            }
        }
    }

    private String applyEditorialEdits(String doc, String source, JSONObject review, JSONArray edits) throws Exception {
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
            } else if (evidenceTime(quote).isEmpty()) return null;
            candidate = EditorialProtocol.replaceUnique(candidate, old, EditorialProtocol.typography(replacement));
            if (candidate == null) return null;
        }
        return candidate.trim().isEmpty() ? null : clean(candidate);
    }

    /** Report missing content rather than append paragraphs written by the auditing model. */
    private String completedWord(String key, String source, String doc, String plan, YouTubeEngine.Status status) {
        WAS_CUT.remove();
        state.remove("cutWord");
        JSONArray missing = new JSONArray(), doubts = new JSONArray(), invented = new JSONArray();
        boolean complete = false;
        String marked = doc, failure = "";
        try {
            String line = "Comprobando la fidelidad editorial del Word…";
            status.set(line);
            GeminiWriter.PROGRESS.set(chars -> status.set(line));
            JSONObject r;
            try { r = GeminiWriter.reviewWord(key, source, doc, plan); } finally { GeminiWriter.PROGRESS.remove(); }
            JSONArray m = r.getJSONArray("missing"), inv = r.getJSONArray("invented"), d = r.getJSONArray("doubts");
            for (int i = 0; i < m.length(); i++) {
                JSONObject item = m.getJSONObject(i);
                String quote = item.getString("source");
                String when = evidenceTime(quote);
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
            state.put("reviewWord", new JSONObject().put("complete", complete)
                    .put("verified", complete && missing.length() == 0 && doubts.length() == 0 && invented.length() == 0)
                    .put("missing", missing).put("doubts", doubts).put("invented", invented)
                    .put("added", 0).put("error", failure));
        } catch (JSONException ignored) { }
        return marked;
    }

    /** Locate only a real, unique source interval; an AI-supplied time is never used. */
    /** With the plan what is missing is told as an idea, not as it was said: its minute is found like the ones of the paragraphs. */
    private String nearTime(String idea) {
        try {
            JSONArray blocks = state.optJSONArray("blocks"); java.util.List<Double> at = new java.util.ArrayList<>(); java.util.List<String> lines = new java.util.ArrayList<>();
            for (int i = 0; blocks != null && i < blocks.length(); i++) { JSONArray t = blocks.getJSONObject(i).optJSONArray("timed"); for (int j = 0; t != null && j < t.length(); j++) { at.add(t.getJSONObject(j).optDouble("a", 0)); lines.add(t.getJSONObject(j).optString("text")); } }
            double[] a = new double[at.size()]; for (int i = 0; i < a.length; i++) a[i] = at.get(i);
            double[][] f = HeardAt.find(a, lines.toArray(new String[0]), new String[]{idea}, true); return f.length == 0 || f[0] == null ? "" : String.format(Locale.ROOT, "%02d:%02d", (int) f[0][0] / 60, (int) f[0][0] % 60);
        } catch (Exception e) { return ""; }
    }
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
    static boolean said(String text, String source) { return said(text, source, .6); }
    /**
     * A sentence slipped into a faithful paragraph (a story of someone else, a source never quoted) hides in the
     * paragraph's average: each sentence of seven or more words is checked on its own too. In a test on a real
     * class, faithful sentences matched 70% or more and hidden invented ones 18-36%.
     */
    static boolean everySentenceSaid(String paragraph, String source) {
        for (String sentence : paragraph.split("(?<=[.!?…])\\s+")) {
            int words = 0;
            for (String w : sentence.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (w.length() >= 4) words++;
            if (words >= 7 && !said(sentence, source, .45)) return false;
        }
        return true;
    }
    /** A rewritten paragraph keeps fewer of the spoken words (synonyms, connectors), so its bar is lower. */
    static boolean said(String text, String source, double share) {
        java.util.Set<String> heard = new java.util.HashSet<>();
        for (String w : source.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (w.length() >= 4) heard.add(w.substring(0, Math.min(5, w.length())));
        int words = 0, found = 0;
        for (String w : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() < 4) continue;
            words++; if (heard.contains(w.substring(0, Math.min(5, w.length())))) found++;
        }
        return words > 0 && found >= Math.ceil(words * share);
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
