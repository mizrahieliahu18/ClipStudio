package com.clipstudio.local;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A book (Word, in Hebrew) translated into Spanish page by page, in his style and vocabulary.
 *
 * Each page is translated on its own and saved the moment it is ready, so a pause, a crash or Gemini's daily limit
 * never loses work: the next run continues at the next page. A glossary grows with the book (each Hebrew term and
 * how it was rendered), and every page gets it, so a term reads the same on page 3 and on page 250. Each page is
 * then checked: numbers and sources of the original must be in the translation, and its length must be reasonable;
 * a page that fails is marked for review.
 */
final class BookTranslation {
    final File folder;
    final JSONObject state;
    private final AtomicFile file;

    private BookTranslation(File folder, JSONObject state) {
        this.folder = folder; this.state = state; this.file = new AtomicFile(new File(folder, "book.json"));
    }

    /** His own instructions for translating (Traducir › Instrucciones), sent first with every page. */
    static String instructions(Context c) { return Prompts.activeText(c); }
    static void setInstructions(Context c, String text) { c.getSharedPreferences("translation", Context.MODE_PRIVATE).edit().putString("instructions", text).apply(); }

    static File root(Context c) { File r = new File(c.getFilesDir(), "translations"); r.mkdirs(); return r; }

    /** A new book from the text of a Word: split into pages of about 2,500 letters at paragraph ends. */
    static BookTranslation create(Context c, String title, String text) throws Exception {
        File folder = new File(root(c), Long.toString(System.currentTimeMillis()));
        if (!folder.mkdirs()) throw new IOException("Sin espacio para el libro.");
        JSONArray pages = new JSONArray();
        StringBuilder page = new StringBuilder();
        for (String para : text.split("\n")) {
            String p = para.trim();
            if (p.isEmpty()) continue;
            if (page.length() > 0 && page.length() + p.length() > PAGE) { pages.put(page.toString().trim()); page.setLength(0); }
            page.append(p).append("\n\n");
        }
        if (page.length() > 0) pages.put(page.toString().trim());
        if (pages.length() == 0) throw new IOException("El Word está vacío.");
        JSONObject s = new JSONObject().put("title", title).put("created", System.currentTimeMillis())
                .put("pages", pages).put("done", new JSONArray()).put("glossary", new JSONObject()).put("flags", new JSONArray());
        BookTranslation b = new BookTranslation(folder, s);
        b.save();
        return b;
    }
    static final int PAGE = 2500;

    static BookTranslation open(File folder) throws Exception {
        AtomicFile f = new AtomicFile(new File(folder, "book.json"));
        return new BookTranslation(folder, new JSONObject(new String(f.readFully(), StandardCharsets.UTF_8)));
    }

    static List<BookTranslation> all(Context c) {
        List<BookTranslation> out = new ArrayList<>();
        File[] dirs = root(c).listFiles(File::isDirectory);
        if (dirs == null) return out;
        java.util.Arrays.sort(dirs, (x, y) -> y.getName().compareTo(x.getName()));
        for (File d : dirs) try { out.add(open(d)); } catch (Exception ignored) { }
        return out;
    }

    synchronized void save() throws Exception {
        FileOutputStream out = file.startWrite();
        try { out.write(state.toString().getBytes(StandardCharsets.UTF_8)); file.finishWrite(out); }
        catch (Exception e) { file.failWrite(out); throw e; }
    }

    int pages() { return state.optJSONArray("pages").length(); }
    int done() { return state.optJSONArray("done").length(); }
    boolean finished() { return done() >= pages(); }
    String title() { return state.optString("title"); }

    /** Translates the pages still missing. Stops cleanly when paused; what was translated stays. */
    void run(Context c, String rules, YouTubeEngine.Status status) throws Exception {
        String key = GeminiWriter.key(c);
        if (key.isEmpty()) throw new IOException("Para traducir, pon tu clave de Gemini en Ajustes.");
        String style = WritingStyle.editorialHints(c);
        JSONArray pages = state.getJSONArray("pages"), done = state.getJSONArray("done");
        JSONObject glossary = state.getJSONObject("glossary");
        for (int i = done.length(); i < pages.length(); i++) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Traducción pausada.");
            status.set("Traduciendo página " + (i + 1) + " de " + pages.length() + " (" + (100 * i / pages.length()) + "%)");
            String before = i == 0 ? "" : last(done.getString(i - 1));
            // Gemini's free use allows only a few requests a minute: on its limit the book waits and tries again
            // (up to ~15 minutes) instead of stopping every few pages.
            String answer = null;
            for (int wait = 0; answer == null; wait++) {
                try { answer = GeminiWriter.translatePage(key, pages.getString(i), glossaryText(glossary), rules, style, before, instructions(c)); }
                catch (java.io.InterruptedIOException e) { throw e; }
                catch (IOException e) {
                    String m = String.valueOf(e.getMessage());
                    if (wait >= 14 || !(m.contains("Límite") || m.contains("429") || m.contains("cuota") || m.contains("503") || m.contains("no respondió"))) throw e;
                    for (int s = 60; s > 0; s--) {
                        status.set("Gemini pide una pausa · sigo en " + s + " s · página " + (i + 1) + " de " + pages.length() + " (" + (100 * i / pages.length()) + "%)");
                        try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Traducción pausada."); }
                    }
                }
            }
            String[] split = splitGlossary(answer);
            String draft = EditorialProtocol.typography(split[0].trim());
            // Second pass: a writer rewrites the Spanish alone (no Hebrew pulling on it). If it fails or loses
            // content (much shorter, numbers or sources missing), the first version stays.
            String written = draft;
            status.set("Redactando la página " + (i + 1) + " de " + pages.length() + " como escritor (" + (100 * i / pages.length()) + "%)");
            for (int wait = 0; wait < 6; wait++) {
                try {
                    String w = GeminiWriter.rewriteAsWriter(key, draft, before, instructions(c)).trim();
                    if (keepsContent(draft, w)) written = w;
                    break;
                } catch (java.io.InterruptedIOException e) { throw e; }
                catch (IOException e) {
                    String m = String.valueOf(e.getMessage());
                    if (!(m.contains("Límite") || m.contains("429") || m.contains("503"))) break;
                    for (int s = 60; s > 0; s--) {
                        status.set("Gemini pide una pausa · sigo en " + s + " s · página " + (i + 1) + " de " + pages.length() + " (" + (100 * i / pages.length()) + "%)");
                        try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Traducción pausada."); }
                    }
                }
            }
            String page = polish(EditorialProtocol.typography(written));
            if (page.isEmpty()) throw new IOException("La página " + (i + 1) + " quedó vacía.");
            mergeGlossary(glossary, split[1]);
            String problem = check(pages.getString(i), page);
            // Second reader (Gemma, its own free allowance): meaning lost or added, which a count cannot see.
            if (problem == null) {
                status.set("Revisando la página " + (i + 1) + " de " + pages.length() + " contra el hebreo (" + (100 * i / pages.length()) + "%)");
                // The second reader is extra: if its limit runs out, the page stays (unreviewed) instead of stopping the book.
                try { problem = GeminiWriter.reviewTranslation(key, pages.getString(i), page); }
                catch (Exception e) { problem = null; }
            }
            if (problem != null) state.getJSONArray("flags").put(new JSONObject().put("page", i + 1).put("why", problem));
            done.put(page);
            save();
        }
        status.set("Traducción terminada (100%)");
    }

    /** The writer's version keeps everything: about as long (70%+), every number and every [source] of the draft. */
    static boolean keepsContent(String draft, String written) {
        if (written.isEmpty() || written.length() < draft.length() * 0.7) return false;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[[^\\]]+\\]|\\d+").matcher(draft);
        while (m.find()) if (!written.contains(m.group())) return false;
        return true;
    }

    /** The word rules that are certain, applied after Gemini (it sometimes slips): his prompt's obligatory terms. */
    static String polish(String t) {
        String[][] r = {
            {"\\bAllí\\b", "Ahí"}, {"\\ballí\\b", "ahí"}, {"\\bRav\\b", "Rab"}, {"\\b([Ee]n|[Dd]e|[Pp]ara|[Pp]or) el Shabat\\b", "$1 Shabat"}, {"\\b[Ee]l Shabat\\b", "Shabat"},
            {"\\b([Ee]l|[Uu]n) (coche|auto)\\b", "$1 carro"}, {"\\b(coches|autos)\\b", "carros"}, {"\\bcoche\\b", "carro"},
            {"\\bMoisés\\b", "Moshé"}, {"\\bhijos de adam\\b", "seres humanos"}, {"\\bversículos\\b", "Pesukim"}, {"\\bversículo\\b", "Pasuk"}, {"\\bD-os\\b", "Hashem"},
            {",?\\s*de bendita memoria,?", ""}, {",\\s*bendito sea( Él)?\\b,?", ""}, {"\\s*;\\s*", ", "}, {"\\s*[—–]\\s*", ", "}, {"[“”«»]", "\""}, {"[‘’]", "'"},
        };
        for (String[] x : r) t = t.replaceAll(edges(x[0]), x[1]);
        t = t.replaceAll("(?m)^(Ahora bien|Ahora),\\s*(\\p{L})", "$2");
        // A question with no opening ¿ gets it at the start of its sentence (after . ! ? : or an opening quote).
        java.util.regex.Matcher q = java.util.regex.Pattern.compile("(^|[.!?:]\\s+|[\"'(]\\s*)([^.!?:¿\"'(\\n]+\\?)", java.util.regex.Pattern.MULTILINE).matcher(t);
        StringBuffer qb = new StringBuffer();
        while (q.find()) q.appendReplacement(qb, java.util.regex.Matcher.quoteReplacement(q.group(1) + "¿" + q.group(2).replaceFirst("^\\s+", "")));
        q.appendTail(qb); t = qb.toString();
        t = java.util.regex.Pattern.compile("(?m)^(\\p{Ll})").matcher(t).replaceAll(m -> m.group(1).toUpperCase());
        return t.replaceAll(" ,", ",").replaceAll(",\\s*,", ",");
    }

    /** Android's regex has no Unicode \\b (nor (?U)): each \\b becomes "no letter before" or "no letter after". */
    static String edges(String re) {
        StringBuilder o = new StringBuilder(); int i, from = 0;
        while ((i = re.indexOf("\\b", from)) >= 0) {
            boolean after = i > 0 && (Character.isLetterOrDigit(re.charAt(i - 1)) || re.charAt(i - 1) == ')');
            o.append(re, from, i).append(after ? "(?![\\p{L}\\p{N}_])" : "(?<![\\p{L}\\p{N}_])"); from = i + 2;
        }
        return o.append(re.substring(from)).toString();
    }

    /** Pages from {@code page} (1-based) on are translated again (their glossary entries stay). */
    synchronized void redoFrom(int page) throws Exception {
        JSONArray done = state.getJSONArray("done"), keep = new JSONArray(), flags = state.getJSONArray("flags"), keepFlags = new JSONArray();
        for (int i = 0; i < Math.min(page - 1, done.length()); i++) keep.put(done.get(i));
        for (int i = 0; i < flags.length(); i++) if (flags.optJSONObject(i).optInt("page") < page) keepFlags.put(flags.get(i));
        // Retranslating from the start: the old glossary (built from the stiff pages) would pull it back to them.
        if (page <= 1 && state.has("glossary")) state.put("glossary", state.get("glossary") instanceof JSONArray ? new JSONArray() : new org.json.JSONObject());
        state.put("done", keep); state.put("flags", keepFlags); save();
    }

    /** The whole translation, with the pages to review marked red. */
    String body() {
        JSONArray done = state.optJSONArray("done"), flags = state.optJSONArray("flags");
        java.util.Set<Integer> red = new java.util.HashSet<>();
        for (int i = 0; i < flags.length(); i++) red.add(flags.optJSONObject(i).optInt("page"));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < done.length(); i++) {
            String page = polish(done.optString(i)); // pages from before a rule get it too
            if (red.contains(i + 1)) page = "!! " + page.replace("\n\n", "\n\n!! ");
            b.append(page).append("\n\n");
        }
        return b.toString().trim();
    }

    // ---- the glossary: "Hebrew = Spanish" pairs the model reports after each page ----

    private static final String MARK = "GLOSARIO:";
    static String[] splitGlossary(String answer) {
        int i = answer.lastIndexOf(MARK);
        return i < 0 ? new String[]{answer, ""} : new String[]{answer.substring(0, i), answer.substring(i + MARK.length())};
    }
    static void mergeGlossary(JSONObject glossary, String lines) throws Exception {
        for (String line : lines.split("[\\n;]")) {
            int eq = line.indexOf('=');
            if (eq < 1) continue;
            String he = line.substring(0, eq).replaceAll("^[\\s•*\\-]+", "").trim(), es = line.substring(eq + 1).trim();
            // The first rendering wins: the book stays consistent even if a later page tries another one.
            if (!he.isEmpty() && !es.isEmpty() && he.length() < 60 && es.length() < 60 && !glossary.has(he)) glossary.put(he, es);
        }
    }
    static String glossaryText(JSONObject glossary) {
        StringBuilder b = new StringBuilder();
        for (java.util.Iterator<String> k = glossary.keys(); k.hasNext(); ) { String he = k.next(); b.append(he).append(" = ").append(glossary.optString(he)).append('\n'); }
        // The newest terms last; past about 6,000 letters only the newest are sent.
        String s = b.toString();
        return s.length() > 6000 ? s.substring(s.length() - 6000) : s;
    }

    private static final Pattern NUMBER = Pattern.compile("\\d+");
    /**
     * What a translation must keep: every number of the original (verses, pages, years) and a reasonable length
     * (Spanish runs about 1.3 times the Hebrew in letters). Returns why the page needs review, or null.
     */
    static String check(String hebrew, String spanish) {
        Matcher m = NUMBER.matcher(hebrew);
        java.util.List<String> missing = new java.util.ArrayList<>();
        while (m.find()) if (!Pattern.compile("(?<!\\d)" + m.group() + "(?!\\d)").matcher(spanish).find()) missing.add(m.group());
        if (!missing.isEmpty()) return "Faltan números del original: " + String.join(", ", missing.subList(0, Math.min(5, missing.size())));
        double ratio = spanish.length() / (double) Math.max(1, hebrew.length());
        if (ratio < .8) return "La traducción es mucho más corta que el original: puede faltar texto.";
        if (ratio > 2.6) return "La traducción es mucho más larga que el original: puede haber texto agregado.";
        return null;
    }

    private static String last(String text) {
        String[] p = text.trim().split("\n+");
        return p.length == 0 ? "" : p[p.length - 1].trim();
    }
}
