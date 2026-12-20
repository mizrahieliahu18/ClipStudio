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
    static String instructions(Context c) { return BookEliStyle.instructions(Prompts.activeId(c), Prompts.activeText(c)); }
    /** Prueba "estilo de Eli" encendida: su prompt es el que está en uso en "Mis prompts". */
    static boolean eliStyle(Context c) { Prompts.activeText(c); return BookEliStyle.enabled(Prompts.activeId(c)); }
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
        synchronized (OPEN) { OPEN.put(folder.getAbsolutePath(), b); }
        b.save();
        return b;
    }
    static final int PAGE = 2500;
    /** Pages per request. */
    static final int BLOCK = 4;

    /** His own Hebrew → Spanish examples ("así escribo yo"), shown to Gemini as the model of style. */
    static String examples(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("translation", Context.MODE_PRIVATE);
        if (p.contains("examples") && !p.getString("examples", "").trim().isEmpty()) return p.getString("examples", "");
        // Until he saves his own: a sample of how he writes, from his own book (Netibé Or, Jukat).
        try (java.io.InputStream in = c.getAssets().open("estilo_ejemplo.txt")) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        catch (Exception e) { return ""; }
    }
    /**
     * What goes with each block so Gemini writes like him: his editorial manual (voice, how a section moves,
     * his connectors, how he cites, his spellings) and two passages of his books, a different pair each block.
     */
    static String styleFor(Context c, int block) { return styleFor(c, block, ""); }
    /** Which model translated page {@code i} (0-based): "pro", "flash"…, shown in the reader. */
    private void markModel(int i) throws Exception {
        String m = GeminiWriter.BEST_USED.get();
        if (m == null) return;
        JSONObject k = state.optJSONObject("models"); if (k == null) { k = new JSONObject(); state.put("models", k); }
        k.put(String.valueOf(i), m);
    }
    /** How page {@code i} (0-based) was made: "Contada de nuevo", "Editada", "Borrador", shown in the reader. */
    private void markHow(int i, String how) throws Exception {
        if (how == null) return;
        JSONObject k = state.optJSONObject("how"); if (k == null) { k = new JSONObject(); state.put("how", k); }
        k.put(String.valueOf(i), how);
    }
    synchronized String howOf(int i) { JSONObject k = state.optJSONObject("how"); return k == null ? "" : k.optString(String.valueOf(i)); }
    /** The reader's line over a page: number · model · how it was made. */
    String labelOf(int i) {
        String m = modelOf(i), h = howOf(i);
        return (i + 1) + (m.isEmpty() ? "" : "  ·  " + m) + (h.isEmpty() ? "" : "  ·  " + h);
    }
    /** The model of a page, short: "Pro", "Flash", "Flash-Lite", or "" when not known (translated before this was kept). */
    synchronized String modelOf(int i) {
        JSONObject k = state.optJSONObject("models"); String m = k == null ? "" : k.optString(String.valueOf(i));
        if (m.startsWith("mezcla")) return "Mezcla";
        return m.contains("glm") ? "GLM" : m.contains("nemotron") ? "Nemotron" : m.contains("minimax") ? "MiniMax" : m.contains("lite") ? "Flash-Lite" : m.contains("pro") ? "Pro" : m.contains("flash") ? "Flash" : m.isEmpty() ? "" : m;
    }
    /** The version page {@code i} (0-based) had before it was translated again, or "". */
    synchronized String previousOf(int i) { JSONObject pv = state.optJSONObject("previous"); return pv == null ? "" : pv.optString(String.valueOf(i)); }
    /** Pages translated by Flash-Lite (or not known): to translate them again. 1-based. */
    synchronized java.util.List<Integer> notPro() {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        JSONArray done = state.optJSONArray("done");
        for (int i = 0; done != null && i < done.length(); i++) { String m = modelOf(i); if (m.isEmpty() || m.equals("Flash-Lite")) out.add(i + 1); }
        return out;
    }
    /** The engine translating on this thread, by name ("Gemini", "GLM 5.3"…), for the status line. */
    static String engineName() { if (GeminiWriter.MIX.get() != null) return "La mezcla"; return GeminiWriter.ROUTER.get() != null ? GeminiWriter.routerName(GeminiWriter.ROUTER_MODEL.get()) : "Gemini"; }
    /** OpenRouter's free requests come back at midnight UTC (18:00 in Mexico), plus 5 minutes. */
    static long nextUtcDay() {
        java.util.Calendar k = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        k.add(java.util.Calendar.DAY_OF_MONTH, 1);
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 5); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }
    /** When Google gives the free Gemini back: midnight in California (2:00 in Mexico), plus 5 minutes. */
    static long nextGeminiDay() {
        java.util.Calendar k = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("America/Los_Angeles"));
        k.add(java.util.Calendar.DAY_OF_MONTH, 1);
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 5); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }
    // ---- His lexicon ------------------------------------------------------------------------------------------------
    /** His lexicon: Hebrew expression → his Spanish (built once from his own paragraphs, editable). */
    static File lexiconFile(Context c) { return new File(c.getFilesDir(), "lexico.json"); }
    static synchronized JSONObject lexicon(Context c) {
        try { File f = lexiconFile(c); if (f.exists()) return new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); }
        catch (Exception ignored) { }
        return new JSONObject();
    }
    static synchronized void saveLexicon(Context c, JSONObject l) throws Exception {
        AtomicFile f = new AtomicFile(lexiconFile(c)); java.io.FileOutputStream o = f.startWrite();
        try { o.write(l.toString().getBytes(StandardCharsets.UTF_8)); f.finishWrite(o); } catch (Exception e) { f.failWrite(o); throw e; }
    }
    static int lexiconSize(Context c) { JSONObject e = lexicon(c).optJSONObject("entries"); return e == null ? 0 : e.length(); }
    /** Hebrew without vowel points and with one kind of space, to find an expression in a page. */
    static String plainHebrew(String t) { return t.replaceAll("[\u0591-\u05C7]", "").replaceAll("[\"'״׳]", "").replaceAll("\\s+", " ").trim(); }
    /** The entries whose Hebrew is in these pages (and only those), at most ~4,000 letters. */
    static String lexiconFor(Context c, String hebrew) {
        JSONObject e = lexicon(c).optJSONObject("entries"); if (e == null || e.length() == 0) return "";
        String page = " " + plainHebrew(hebrew) + " ";
        java.util.List<String> keys = new java.util.ArrayList<>();
        for (java.util.Iterator<String> k = e.keys(); k.hasNext(); ) keys.add(k.next());
        keys.sort((x, y) -> y.length() - x.length()); // longer expressions first
        StringBuilder b = new StringBuilder();
        for (String he : keys) {
            String p = plainHebrew(he);
            if (p.length() < 2 || !page.contains(p)) continue;
            String line = he + " => " + e.optString(he) + "\n";
            if (b.length() + line.length() > 4000) break;
            b.append(line);
        }
        return b.toString();
    }
    /** Lines "HEBREO => ESPAÑOL" added to the lexicon (the first version of an expression stays, unless replace). */
    static int addLexicon(JSONObject entries, String lines, boolean replace) throws Exception {
        int n = 0;
        for (String line : lines.split("\n")) {
            int at = line.indexOf("=>"); if (at <= 0) continue;
            String he = line.substring(0, at).replaceAll("^[\\s\\-*•\\d.)]+", "").trim(), es = line.substring(at + 2).trim();
            if (he.isEmpty() || es.isEmpty() || !he.matches(".*[\u05D0-\u05EA].*")) continue;
            if (replace || !entries.has(he)) { entries.put(he, es); n++; }
        }
        return n;
    }
    /**
     * Builds his lexicon from his 1,259 Hebrew → Spanish paragraphs, 25 at a time (about 50 Gemini requests, once).
     * It goes on where it stopped: the next translation finishes it before translating.
     */
    static void buildLexicon(Context c, String key, YouTubeEngine.Status status) throws Exception {
        JSONObject l = lexicon(c);
        int doneUpTo = l.optInt("built", 0);
        org.json.JSONArray hp;
        try { hp = new org.json.JSONArray(asset(c, "pares_hebreo.json")); } catch (Exception e) { return; }
        if (doneUpTo >= hp.length()) return;
        JSONObject entries = l.optJSONObject("entries"); if (entries == null) { entries = new JSONObject(); l.put("entries", entries); }
        int per = 25, batches = (hp.length() + per - 1) / per;
        for (int from = doneUpTo; from < hp.length(); from += per) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Pausado.");
            StringBuilder pairs = new StringBuilder();
            for (int i = from; i < Math.min(hp.length(), from + per); i++) {
                JSONObject o = hp.getJSONObject(i);
                pairs.append("HEBREO: ").append(o.optString("he")).append("\nAUTOR: ").append(o.optString("es")).append("\n\n");
            }
            String out = null;
            for (int wait = 0; out == null; wait++) {
                status.set("Armando tu léxico (lote " + (from / per + 1) + " de " + batches + ") · " + lexiconSize(c) + " expresiones");
                try { out = GeminiWriter.lexiconFrom(key, pairs.toString()); }
                catch (java.io.InterruptedIOException e) { throw e; }
                catch (IOException e) {
                    String m = String.valueOf(e.getMessage());
                    Diag.note("Léxico, lote " + (from / per + 1) + ": " + m);
                    if (wait >= 14 && (m.contains("Límite") || m.contains("429") || m.contains("cuota"))) {
                        // The day's free Gemini is used up: wait for it (2:05) and go on with the same batch.
                        long until = nextGeminiDay();
                        String at = new java.text.SimpleDateFormat("H:mm", java.util.Locale.US).format(new java.util.Date(until));
                        throw new WakeUp.Tomorrow(until, "Se acabó Gemini gratis por hoy · sigo solo a las " + at + " · armando tu léxico");
                    }
                    if (wait >= 14) throw e;
                    for (int s = 60; s > 0; s--) {
                        status.set("Gemini pide una pausa · sigo en " + s + " s · armando tu léxico");
                        try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Pausado."); }
                    }
                }
            }
            // Only what is truly his: the Spanish has to be in his paragraphs, word for word.
            StringBuilder kept = new StringBuilder();
            for (String line : out.split("\n")) {
                int at = line.indexOf("=>"); if (at <= 0) continue;
                String es = line.substring(at + 2).trim().replaceAll("^\"|\"$", "");
                if (es.length() >= 2 && pairs.indexOf(es) >= 0) kept.append(line.substring(0, at).trim()).append(" => ").append(es).append('\n');
            }
            synchronized (BookTranslation.class) {
                addLexicon(entries, kept.toString(), false);
                l.put("built", Math.min(hp.length(), from + per));
                saveLexicon(c, l);
            }
        }
    }

    /** Hebrew words of 3+ letters, without vowel points (to compare a page with his translated paragraphs). */
    static java.util.Set<String> hebrewWords(String t) {
        java.util.Set<String> w = new java.util.HashSet<>();
        for (String x : t.replaceAll("[\u0591-\u05C7]", "").split("[^\u05D0-\u05EA]+")) {
            // Hebrew glues small words to the front (ו ה ב ל מ ש כ): "ובמדבר" is still "מדבר".
            for (int k = 0; k <= 2 && x.length() - k >= 3; k++) {
                if (k > 0 && "והבלמשכ".indexOf(x.charAt(k - 1)) < 0) break;
                w.add(x.substring(k));
            }
        }
        return w;
    }
    private static java.util.List<java.util.Set<String>> pairWords;
    /**
     * Which of his own Hebrew → Spanish paragraphs look most like these pages (shared words): those teach best,
     * because they show how he rendered the same expressions. Falls back to a rotation when nothing matches.
     */
    static int[] similarPairs(org.json.JSONArray hp, String hebrew, int block, int n) {
        int[] pick = new int[Math.min(n, hp.length())];
        java.util.Set<String> here = hebrewWords(hebrew);
        synchronized (BookTranslation.class) {
            if (pairWords == null || pairWords.size() != hp.length()) {
                pairWords = new java.util.ArrayList<>();
                for (int i = 0; i < hp.length(); i++) pairWords.add(hebrewWords(hp.optJSONObject(i).optString("he")));
            }
        }
        double[] score = new double[hp.length()];
        for (int i = 0; i < hp.length(); i++) {
            int shared = 0; for (String w : pairWords.get(i)) if (here.contains(w)) shared++;
            score[i] = shared / Math.sqrt(1 + pairWords.get(i).size());
        }
        boolean[] used = new boolean[hp.length()];
        for (int k = 0; k < pick.length; k++) {
            int best = -1;
            for (int i = 0; i < hp.length(); i++) if (!used[i] && score[i] > 0 && (best < 0 || score[i] > score[best])) best = i;
            if (best < 0) best = (block * n + k) % hp.length();
            while (used[best]) best = (best + 1) % hp.length();
            used[best] = true; pick[k] = best;
        }
        return pick;
    }
    static String styleFor(Context c, int block, String hebrew) {
        StringBuilder s = new StringBuilder(asset(c, "manual_editorial.txt"));
        android.content.SharedPreferences p = c.getSharedPreferences("translation", Context.MODE_PRIVATE);
        String own = p.getString("examples", "").trim();
        // Short on purpose: with tens of thousands of letters of rules and samples the model got lost and fell back
        // on word for word. Kept: his manual, his latest corrections and his own Hebrew → Spanish closest to the page.
        // His own corrections in the reader, the newest first: "Gemini wrote → he left it".
        try {
            org.json.JSONArray fx = new org.json.JSONArray(p.getString("corrections", "[]"));
            if (fx.length() > 0) {
                s.append("\n\nCORRECCIONES RECIENTES DEL AUTOR a traducciones anteriores (aprende de ellas: así NO / así SÍ):\n");
                for (int k = fx.length() - 1, n = 0; k >= 0 && n < 5; k--, n++) {
                    org.json.JSONObject o = fx.getJSONObject(k);
                    s.append("ASÍ NO: ").append(o.optString("from")).append("\nASÍ SÍ: ").append(o.optString("to")).append("\n\n");
                }
            }
        } catch (Exception ignored) { }
        // The strongest lesson: his own Hebrew → Spanish, paragraph by paragraph (Netive Or tomo 3, Vida de Torá),
        // three different pairs each block.
        try {
            org.json.JSONArray hp = new org.json.JSONArray(asset(c, "pares_hebreo.json"));
            if (hp.length() > 0) {
                s.append("\n\nASÍ TRADUJO EL AUTOR DEL HEBREO (pares reales de su libro, los más parecidos a estas páginas; traduce así las mismas expresiones, con su libertad y su voz, sin copiar el contenido):\n");
                for (int idx : similarPairs(hp, hebrew, block, 5)) {
                    org.json.JSONObject o = hp.getJSONObject(idx);
                    s.append("HEBREO: ").append(o.optString("he")).append("\nEL AUTOR: ").append(o.optString("es")).append("\n\n");
                }
            }
        } catch (Exception ignored) { }
        String lex = lexiconFor(c, hebrew);
        if (!lex.isEmpty()) s.append("\n\nLÉXICO DEL AUTOR (estas expresiones aparecen en estas páginas; él siempre las escribe así: úsalas tal cual, adaptando solo género y número):\n").append(lex);
        if (!own.isEmpty()) s.append("\n\nEJEMPLOS QUE EL AUTOR ELIGIÓ (imita su voz, no copies el contenido):\n").append(own).append("\n\n");
        s.append("\n\nCÓMO TRABAJAR CADA PÁRRAFO: primero entiende qué enseña y por qué; luego escríbelo como el autor se lo explicaría a sus lectores, con sus enlaces y su ritmo, sin quitar ni agregar contenido. No traduzcas palabra por palabra.");
        return s.toString();
    }
    /**
     * The same voice for the class Word: his manual, two passages of his books and his latest corrections. Only how
     * he writes: the facts still come only from the class (the protocol and the meaning check stay above this).
     */
    static String voiceFor(Context c, int part) {
        StringBuilder s = new StringBuilder("\n\nVOZ DEL AUTOR PARA REDACTAR (solo cómo escribe: los hechos salen únicamente de la transcripción, nunca de estos textos):\n");
        s.append(asset(c, "manual_editorial.txt"));
        String[] pool = asset(c, "estilo_muestras.txt").split("\n\\s*=====\\s*\n");
        if (pool.length > 1) {
            s.append("\n\nPASAJES DEL AUTOR (imita su voz; NO tomes de aquí ninguna historia, fuente ni idea):\n");
            for (int k = 0; k < 2; k++) s.append("---\n").append(pool[(part * 2 + k + 7) % pool.length].trim()).append("\n\n");
        }
        try {
            org.json.JSONArray fx = new org.json.JSONArray(c.getSharedPreferences("translation", Context.MODE_PRIVATE).getString("corrections", "[]"));
            if (fx.length() > 0) {
                s.append("\nCORRECCIONES DEL AUTOR (así NO / así SÍ):\n");
                for (int k = fx.length() - 1, n = 0; k >= 0 && n < 4; k--, n++)
                    s.append("ASÍ NO: ").append(fx.getJSONObject(k).optString("from")).append("\nASÍ SÍ: ").append(fx.getJSONObject(k).optString("to")).append("\n\n");
            }
        } catch (Exception ignored) { }
        return s.toString();
    }

    static String asset(Context c, String name) {
        try (java.io.InputStream in = c.getAssets().open(name)) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        catch (Exception e) { return ""; }
    }

    /** A paragraph he corrected in the reader: kept (last 40) so the next blocks learn from it. */
    static void learnCorrection(Context c, String from, String to) {
        if (from == null || to == null || from.trim().equals(to.trim()) || to.trim().isEmpty()) return;
        android.content.SharedPreferences p = c.getSharedPreferences("translation", Context.MODE_PRIVATE);
        try {
            org.json.JSONArray a = new org.json.JSONArray(p.getString("corrections", "[]"));
            a.put(new org.json.JSONObject().put("from", from.trim()).put("to", to.trim()));
            while (a.length() > 40) a.remove(0);
            p.edit().putString("corrections", a.toString()).apply();
        } catch (Exception ignored) { }
    }
    /**
     * His published Word against the app's translation of the same Hebrew: each of his paragraphs is paired with the
     * app's paragraph that shares the most content words (both say the same thing). Good pairs become "así lo tradujo
     * la app → así lo publicó él" examples, hundreds at once, with no request to Gemini.
     */
    static int learnFromPublished(Context c, BookTranslation b, String published) throws Exception {
        java.util.List<String> mine = new java.util.ArrayList<>(), app = new java.util.ArrayList<>();
        for (String p : published.split("\n")) { String x = p.trim(); if (x.length() > 140) mine.add(x); }
        JSONArray done = b.state.getJSONArray("done");
        for (int i = 0; i < done.length(); i++) for (String p : polish(done.getString(i)).split("\n\\s*\n")) { String x = p.trim(); if (x.length() > 140 && !x.startsWith("#")) app.add(x); }
        java.util.List<java.util.Set<String>> appWords = new java.util.ArrayList<>();
        for (String p : app) appWords.add(words(p));
        JSONArray learned = new JSONArray(learnedRaw(c));
        java.util.Set<String> have = new java.util.HashSet<>(); for (int i = 0; i < learned.length(); i++) have.add(learned.getJSONObject(i).optString("to"));
        int added = 0;
        for (String p : mine) {
            if (have.contains(p)) continue;
            java.util.Set<String> w = words(p); if (w.size() < 8) continue;
            int best = -1; double score = 0;
            for (int k = 0; k < app.size(); k++) {
                java.util.Set<String> o = appWords.get(k); int common = 0;
                for (String x : w) if (o.contains(x)) common++;
                double s = common / (double) Math.max(1, Math.min(w.size(), o.size()));
                if (s > score) { score = s; best = k; }
            }
            if (best < 0 || score < 0.35) continue;
            double ratio = p.length() / (double) app.get(best).length();
            if (ratio < 0.6 || ratio > 2.5 || app.get(best).equals(p)) continue;
            learned.put(new JSONObject().put("from", app.get(best)).put("to", p)); added++;
        }
        while (learned.length() > 1500) learned.remove(0);
        c.getSharedPreferences("translation", Context.MODE_PRIVATE).edit().putString("learned", learned.toString()).apply();
        return added;
    }
    private static java.util.Set<String> words(String t) {
        java.util.Set<String> s = new java.util.HashSet<>();
        for (String w : java.text.Normalizer.normalize(t.toLowerCase(), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").split("[^\\p{L}\\d]+"))
            if (w.length() > 4) s.add(w);
        return s;
    }
    /** His pairs: the ones the app learned on this phone, or to start, the 748 taken from his 7 published Netibé Or. */
    static String learnedRaw(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences("translation", Context.MODE_PRIVATE);
        return p.contains("learned") ? p.getString("learned", "[]") : asset(c, "pares_autor.json");
    }
    /**
     * Which of his "app draft → his published version" pairs look most like this draft (shared Spanish words), short
     * ones only (a paragraph, not a page): several small real edits teach his moves better than one long example.
     */
    static int[] similarEdits(JSONArray pairs, String draft, int n) {
        java.util.Set<String> here = words(draft);
        java.util.List<double[]> scored = new java.util.ArrayList<>();
        for (int i = 0; i < pairs.length(); i++) {
            JSONObject o = pairs.optJSONObject(i); if (o == null) continue;
            String from = o.optString("from"), to = o.optString("to");
            if (from.length() < 150 || to.length() < 150 || to.length() > 1200) continue;
            java.util.Set<String> w = words(from); if (w.isEmpty()) continue;
            int shared = 0; for (String x : w) if (here.contains(x)) shared++;
            scored.add(new double[]{shared / Math.sqrt(w.size()), i});
        }
        scored.sort((a, b) -> Double.compare(b[0], a[0]));
        int[] out = new int[Math.min(n, scored.size())];
        for (int k = 0; k < out.length; k++) out[k] = (int) scored.get(k)[1];
        return out;
    }
    /** His real edits closest to this draft, written out as ANTES / DESPUÉS for the editing pass. */
    static String authorEdits(Context c, String draft) {
        try {
            JSONArray pairs = new JSONArray(learnedRaw(c));
            StringBuilder s = new StringBuilder();
            int n = 0;
            for (int i : similarEdits(pairs, draft, 7)) {
                JSONObject o = pairs.getJSONObject(i);
                s.append("EJEMPLO ").append(++n).append(", BORRADOR DE LA APP:\n").append(o.optString("from").trim())
                 .append("\nEJEMPLO ").append(n).append(", COMO LO DEJÓ EL AUTOR:\n").append(o.optString("to").trim()).append("\n\n");
            }
            return s.toString();
        } catch (Exception e) { return ""; }
    }
    /** Books: a semicolon becomes a comma, so the sentence stays whole (his rule is no semicolons, not short sentences). */
    static String commas(String t) { return t.replaceAll("[ \\t]*;[ \\t]*", ", "); }

    // ---- Retelling: notes, then his own text from the notes ----------------------------------------------------------
    /** A block retold: its pages, how each was made, and what the notes check found missing (null = nothing). */
    static final class Retold { String[] pages, missing; String glossary; }
    /** The reader's word for a retold page: checked and complete, checked with something missing, or not checked. */
    static String howRetold(String missing) { return missing == null ? "Contada de nuevo" : missing.isEmpty() ? "Contada de nuevo, sin revisar" : "Contada de nuevo, revisar"; }
    static String lostNotes(String numbers) { return "La revisión no encontró algunas ideas del original en esta página (notas " + numbers + "). Compárala con el hebreo."; }

    /** Only his Spanish side of the lexicon lines for these pages (the writer never sees Hebrew). */
    static String expressions(String lexiconLines) {
        StringBuilder b = new StringBuilder();
        for (String l : lexiconLines.split("\n")) { int at = l.indexOf("=>"); if (at > 0) { String es = l.substring(at + 2).trim(); if (!es.isEmpty()) b.append("- ").append(es).append("\n"); } }
        return b.toString();
    }
    /** Two of his own passages (his books, written in Spanish) closest to these notes, each up to ~3,500 letters. */
    static String passagesFor(Context c, String notes) {
        String[] pool = asset(c, "estilo_muestras.txt").split("\n\\s*=====\\s*\n");
        if (pool.length == 0) return "";
        java.util.Set<String> here = words(notes);
        Integer[] order = new Integer[pool.length]; double[] score = new double[pool.length];
        for (int i = 0; i < pool.length; i++) {
            order[i] = i;
            java.util.Set<String> w = words(pool[i]); int shared = 0; for (String x : w) if (here.contains(x)) shared++;
            score[i] = w.isEmpty() ? 0 : shared / Math.sqrt(w.size());
        }
        java.util.Arrays.sort(order, (a, b) -> Double.compare(score[b], score[a]));
        StringBuilder s = new StringBuilder();
        for (int k = 0; k < Math.min(2, order.length); k++) {
            String t = pool[order[k]].trim(); if (t.length() > 3500) t = t.substring(0, t.lastIndexOf("\n", 3500) > 1000 ? t.lastIndexOf("\n", 3500) : 3500);
            s.append("---\n").append(t).append("\n\n");
        }
        return s.toString();
    }
    /** His latest corrections in the reader, as "así NO / así SÍ". */
    static String recentCorrections(Context c) {
        try {
            JSONArray fx = new JSONArray(c.getSharedPreferences("translation", Context.MODE_PRIVATE).getString("corrections", "[]"));
            if (fx.length() == 0) return "";
            StringBuilder s = new StringBuilder("TUS CORRECCIONES RECIENTES (así NO / así SÍ):\n");
            for (int k = fx.length() - 1, n = 0; k >= 0 && n < 5; k--, n++)
                s.append("ASÍ NO: ").append(fx.getJSONObject(k).optString("from")).append("\nASÍ SÍ: ").append(fx.getJSONObject(k).optString("to")).append("\n\n");
            return s.toString().trim();
        } catch (Exception e) { return ""; }
    }
    /**
     * A block through the new path: Gemini notes what each page says, then writes each page from those notes in his
     * voice (without the Hebrew in front), then Gemma checks that no note was lost. Null when an answer does not split
     * back into its pages (the block then goes the old way: translation and edit).
     */
    static Retold retell(Context c, String key, java.util.List<String> block, JSONObject glossary, String dictionary, String before,
                         YouTubeEngine.Status status, String where) throws Exception {
        String joined = String.join("\n", block);
        status.set("Leyendo y anotando " + where);
        String[] n1 = splitGlossary(GeminiWriter.notesBlock(key, block, glossaryFor(glossary, joined), dictionary));
        String[] notes = GeminiWriter.pagesOf(n1[0], block.size());
        if (notes == null) { Diag.note("Notas sin separar en páginas en " + where + "; va por traducción y edición."); return null; }
        StringBuilder marked = new StringBuilder();
        for (int k = 0; k < notes.length; k++) marked.append("=== PÁGINA ").append(k + 1).append(" ===\n").append(notes[k].trim()).append("\n\n");
        status.set("Escribiendo como el autor " + where);
        String text = GeminiWriter.writeFromNotes(key, marked.toString(), block.size(), before, passagesFor(c, marked.toString()),
                expressions(lexiconFor(c, joined)), asset(c, "manual_editorial.txt"), recentCorrections(c), dictionary, instructions(c));
        String[] pages = GeminiWriter.pagesOf(splitGlossary(text)[0], block.size());
        if (pages == null) { Diag.note("Texto sin separar en páginas en " + where + "; va por traducción y edición."); return null; }
        Retold r = new Retold(); r.pages = pages; r.glossary = n1[1]; r.missing = new String[pages.length];
        for (int k = 0; k < pages.length; k++) {
            status.set("Revisando que no falte nada " + where);
            r.missing[k] = GeminiWriter.notesCheck(key, notes[k], pages[k]);
        }
        return r;
    }

    static int learnedCount(Context c) {
        try { return new JSONArray(learnedRaw(c)).length(); }
        catch (Exception e) { return 0; }
    }

    static int corrections(Context c) {
        try { return new org.json.JSONArray(c.getSharedPreferences("translation", Context.MODE_PRIVATE).getString("corrections", "[]")).length(); }
        catch (Exception e) { return 0; }
    }

    static void setExamples(Context c, String t) { c.getSharedPreferences("translation", Context.MODE_PRIVATE).edit().putString("examples", t).apply(); }

    /**
     * The author's editing pass over translated pages. Kept only page by page when it keeps the content (about as long,
     * every number and [source]); if Gemini has no room left or the answer does not split back, the draft stays.
     */
    String[] edited(Context c, String key, String[] draft, String before, YouTubeEngine.Status status, String where, String hebrew) throws java.io.InterruptedIOException {
        StringBuilder w = new StringBuilder();
        for (int k = 0; k < draft.length; k++) w.append("=== PÁGINA ").append(k + 1).append(" ===\n").append(draft[k].trim()).append("\n\n");
        // Prueba "estilo de Eli": la edición también ve el hebreo, para saber qué puente es fiel y cuál sería invento.
        String examples = authorEdits(c, String.join("\n", draft));
        if (eliStyle(c) && hebrew != null && !hebrew.trim().isEmpty())
            examples += "\nORIGINAL EN HEBREO DE ESTAS PÁGINAS (para verificar qué puente es fiel; no copies su orden ni su longitud):\n" + hebrew.trim() + "\n";
        for (int wait = 0; ; wait++) {
        status.set("Editando como el autor " + where);
        try {
            String answer = GeminiWriter.editAsAuthor(key, w.toString(), draft.length, before, examples, asset(c, "manual_editorial.txt"), instructions(c));
            String[] out = GeminiWriter.pagesOf(splitGlossary(answer)[0], draft.length);
            if (out == null) return draft;
            String[] keep = draft.clone();
            for (int k = 0; k < draft.length; k++) if (keepsContent(draft[k], out[k]) && !hebrewLeft(out[k])) keep[k] = out[k];
            return keep;
        } catch (java.io.InterruptedIOException e) { throw e; }
        catch (Exception e) {
            // Out of Gemini for a moment: wait like the translation does (up to ~6 min), then keep the draft.
            String m = String.valueOf(e.getMessage());
            if (wait >= 5 || !(m.contains("Límite") || m.contains("429") || m.contains("503") || m.contains("ocupado"))) return draft;
            for (int s = 60; s > 0; s--) {
                status.set(engineName() + " pide una pausa · sigo en " + s + " s · editando " + where);
                try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Traducción pausada."); }
            }
        }
        }
    }

    /** A whole line in Hebrew letters left in the Spanish (a heading Gemini did not translate). */
    static boolean hebrewLeft(String t) {
        for (String l : t.split("\n")) { String x = l.trim(); if (x.length() > 4 && x.replaceAll("[^\u05D0-\u05EA]", "").length() > x.length() / 2) return true; }
        return false;
    }

    /** "5, 20, 54" or "10-30" (or both) → page numbers 1..total, in order, without repeats. */
    static List<Integer> parsePages(String text, int total) {
        java.util.TreeSet<Integer> out = new java.util.TreeSet<>();
        for (String part : text.split("[,;\\s]+")) {
            String p = part.trim(); if (p.isEmpty()) continue;
            try {
                int dash = p.indexOf('-');
                int from = Integer.parseInt(dash < 0 ? p : p.substring(0, dash).trim()), to = dash < 0 ? from : Integer.parseInt(p.substring(dash + 1).trim());
                for (int n = Math.min(from, to); n <= Math.max(from, to); n++) if (n >= 1 && n <= total) out.add(n);
            } catch (NumberFormatException ignored) { }
        }
        return new ArrayList<>(out);
    }

    /** These pages (1-based) are translated again first, the rest of the book stays as it is. */
    synchronized void clearRedo() throws Exception { state.put("redo", new JSONArray()); save(); }
    synchronized void queueRedo(List<Integer> pages) throws Exception {
        // Exactly the pages asked now: whatever was still waiting from an earlier request is replaced, not added.
        JSONArray q = new JSONArray();
        java.util.Set<Integer> have = new java.util.HashSet<>();
        for (int p : pages) if (have.add(p)) q.put(p);
        state.put("redo", q);
        JSONArray flags = state.getJSONArray("flags"), keep = new JSONArray();
        for (int i = 0; i < flags.length(); i++) if (!pages.contains(flags.optJSONObject(i).optInt("page"))) keep.put(flags.get(i));
        state.put("flags", keep); save();
    }

    /** The words that differ between the two versions of a paragraph, when it is one small swap (up to 4 words each side). */
    static String[] changedWords(String before, String after) {
        String[] x = before.trim().split("\\s+"), y = after.trim().split("\\s+");
        int s = 0; while (s < x.length && s < y.length && x[s].equals(y[s])) s++;
        int ex = x.length - 1, ey = y.length - 1;
        while (ex >= s && ey >= s && x[ex].equals(y[ey])) { ex--; ey--; }
        if (ex < s || ey < s || ex - s > 3 || ey - s > 3) return null;
        String from = String.join(" ", java.util.Arrays.copyOfRange(x, s, ex + 1)).replaceAll("^[\\p{P}]+|[\\p{P}]+$", "");
        String to = String.join(" ", java.util.Arrays.copyOfRange(y, s, ey + 1)).replaceAll("^[\\p{P}]+|[\\p{P}]+$", "");
        if (from.length() < 3 || to.isEmpty() || from.equalsIgnoreCase(to)) return null;
        return new String[]{from, to};
    }
    private static Pattern whole(String w) { return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(w) + "(?![\\p{L}\\p{N}])"); }

    /** How many times these words appear in the translated pages. */
    synchronized int count(String w) {
        JSONArray done = state.optJSONArray("done"); int n = 0;
        for (int i = 0; done != null && i < done.length(); i++) { Matcher m = whole(w).matcher(done.optString(i)); while (m.find()) n++; }
        return n;
    }

    /** Replaced in every page, and remembered for the pages still to come. */
    synchronized int replaceEverywhere(String from, String to) throws Exception {
        JSONArray done = state.getJSONArray("done"); int n = 0;
        for (int i = 0; i < done.length(); i++) {
            Matcher m = whole(from).matcher(done.getString(i)); StringBuffer sb = new StringBuffer();
            while (m.find()) { m.appendReplacement(sb, Matcher.quoteReplacement(to)); n++; }
            m.appendTail(sb); done.put(i, sb.toString());
        }
        JSONObject rep = state.optJSONObject("replace"); if (rep == null) rep = new JSONObject();
        rep.put(from, to); state.put("replace", rep); save();
        return n;
    }

    /** Plain text search in the translated pages (any case). */
    synchronized int countPlain(String q) {
        JSONArray done = state.optJSONArray("done"); int n = 0; String k = q.toLowerCase();
        for (int i = 0; done != null && i < done.length(); i++) { String t = done.optString(i).toLowerCase(); for (int f = t.indexOf(k); f >= 0; f = t.indexOf(k, f + k.length())) n++; }
        return n;
    }
    /** "Reemplazar todo" from the search bar: exact text, in every page. */
    synchronized int replacePlain(String q, String with) throws Exception {
        JSONArray done = state.getJSONArray("done"); int n = 0;
        for (int i = 0; i < done.length(); i++) {
            Matcher m = Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(done.getString(i)); StringBuffer sb = new StringBuffer();
            while (m.find()) { m.appendReplacement(sb, Matcher.quoteReplacement(with)); n++; }
            m.appendTail(sb); done.put(i, sb.toString());
        }
        save(); return n;
    }

    /** His "change everywhere" choices, applied to each new page. */
    String replaced(String page) {
        JSONObject rep = state.optJSONObject("replace"); if (rep == null) return page;
        for (java.util.Iterator<String> it = rep.keys(); it.hasNext(); ) { String k = it.next(); page = whole(k).matcher(page).replaceAll(Matcher.quoteReplacement(rep.optString(k))); }
        return page;
    }

    /** A new name for the book. */
    synchronized void rename(String t) throws Exception { state.put("title", t.trim()); save(); }

    /** One page changed by hand in the reader. */
    /** All translated pages as they are now (to undo a "Reemplazar todo"). */
    synchronized String[] snapshot() {
        JSONArray done = state.optJSONArray("done"); String[] out = new String[done == null ? 0 : done.length()];
        for (int i = 0; i < out.length; i++) out[i] = done.optString(i);
        return out;
    }
    /** Puts the pages back as a snapshot had them (pages translated since then stay). */
    synchronized void restore(String[] pages) throws Exception {
        JSONArray done = state.getJSONArray("done");
        for (int i = 0; i < pages.length && i < done.length(); i++) done.put(i, pages[i]);
        save();
    }
    synchronized void setPage(int index, String text) throws Exception { state.getJSONArray("done").put(index, text); save(); }

    /**
     * One book = one copy in memory, shared by the translation running in the background and the reader. (With two
     * copies, the translation saving its next pages wrote over the corrections and "Reemplazar todo" done in the reader.)
     */
    private static final java.util.Map<String, BookTranslation> OPEN = new java.util.HashMap<>();
    static BookTranslation open(File folder) throws Exception {
        String k = folder.getAbsolutePath();
        synchronized (OPEN) {
            BookTranslation b = OPEN.get(k);
            if (b != null && new File(folder, "book.json").exists()) return b;
            AtomicFile f = new AtomicFile(new File(folder, "book.json"));
            b = new BookTranslation(folder, new JSONObject(new String(f.readFully(), StandardCharsets.UTF_8)));
            OPEN.put(k, b);
            return b;
        }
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
    boolean finished() { JSONArray q = state.optJSONArray("redo"); return done() >= pages() && (q == null || q.length() == 0); }
    String title() { return state.optString("title"); }

    /** Translates the pages still missing. Stops cleanly when paused; what was translated stays. */
    void run(Context c, String rules, YouTubeEngine.Status status) throws Exception {
        // Books never use Flash-Lite (the smallest, it translates word for word). Pro is not in the free tier, so the
        // free Flash models translate; when they run out for the day the book waits (2:05) instead of going on worse.
        GeminiWriter.ONLY.set(new String[]{"gemini-3.8-flash", "gemini-flash-latest"});
        GeminiWriter.THINK_HIGH.set(true);
        // MiniMax M3 (free, through OpenRouter) when chosen and its key is there.
        String router = GeminiWriter.routerKey(c);
        String engine = GeminiWriter.bookEngine(c);
        if (!router.isEmpty() && "mix".equals(engine)) { GeminiWriter.MIX.set(router); GeminiWriter.ROUTER_MODEL.set(GeminiWriter.routerModel(c)); }
        else if (!router.isEmpty() && !"gemini".equals(engine)) { GeminiWriter.ROUTER.set(router); GeminiWriter.ROUTER_MODEL.set(GeminiWriter.routerModel(c)); }
        // The status line remembers its page ("página 11 otra vez…") so each step can say what it waits for.
        final String[] shown = {""};
        YouTubeEngine.Status st = x -> { shown[0] = x; status.set(x); };
        GeminiWriter.PHASE.set(what -> { String now = shown[0]; int dot = now.lastIndexOf(" · "); status.set(what + "…" + (dot >= 0 ? now.substring(dot) : "")); });
        try {
            // His lexicon is built once (about 50 requests), before translating; it goes on where it stopped.
            if (GeminiWriter.ROUTER.get() == null) { String k = GeminiWriter.key(c); if (!k.isEmpty()) buildLexicon(c, k, st); }
            runPro(c, rules, st); } finally { GeminiWriter.PHASE.remove(); GeminiWriter.ONLY.remove(); GeminiWriter.THINK_HIGH.remove(); GeminiWriter.ROUTER.remove(); GeminiWriter.ROUTER_MODEL.remove(); GeminiWriter.MIX.remove(); }
    }
    private void runPro(Context c, String rules, YouTubeEngine.Status status) throws Exception {
        String key = GeminiWriter.key(c);
        if (key.isEmpty()) throw new IOException("Para traducir, pon tu clave de Gemini en Ajustes.");
        String style = WritingStyle.editorialHints(c);
        JSONArray pages = state.getJSONArray("pages"), done = state.getJSONArray("done");
        JSONObject glossary = state.getJSONObject("glossary");
        // Blocks of up to BLOCK pages in one request: Gemini sees the whole argument (not a loose sheet), and
        // the book spends a quarter of the requests. Each page still comes back on its own and is saved.
        // Pages asked again ("5, 20, 54"): one by one, with the page before as context, each replacing the old one.
        JSONArray queue = state.optJSONArray("redo");
        while (queue != null && queue.length() > 0) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Traducción pausada.");
            int i = queue.getInt(0) - 1;
            if (i < 0 || i >= done.length()) { queue.remove(0); save(); continue; }
            String where = "página " + (i + 1) + " otra vez (faltan " + queue.length() + ")";
            status.set("Retraduciendo " + where);
            String answer = null;
            Retold rt = null; boolean retelling = BookEliStyle.retellingAllowed(Prompts.activeId(c)); // prueba Eli: con el hebreo delante, no desde notas
            for (int wait = 0; answer == null && rt == null; wait++) {
                try {
                    // New path first: notes, then his own text from them. If it does not split back, the old way.
                    if (retelling) { rt = retell(c, key, java.util.Collections.singletonList(pages.getString(i)), glossary, rules, i == 0 ? "" : last(done.getString(i - 1)), status, where); if (rt == null) retelling = false; continue; }
                    answer = GeminiWriter.translateBlock(key, java.util.Collections.singletonList(pages.getString(i)), glossaryFor(glossary, pages.getString(i)), rules, style,
                        i == 0 ? "" : last(done.getString(i - 1)), instructions(c), styleFor(c, i, pages.getString(i))); }
                catch (java.io.InterruptedIOException e) { throw e; }
                catch (IOException e) {
                    String m = String.valueOf(e.getMessage());
                    if (!(m.contains("Límite") || m.contains("429") || m.contains("503") || m.contains("ocupado") || m.contains("no respondió"))) throw e;
                    if (wait >= 14 && (m.contains("Límite") || m.contains("429") || m.contains("cuota"))) {
                        // Today's quota is gone: stop and go on by itself when it is back (same as the rest of the book).
                        boolean mm = GeminiWriter.ROUTER.get() != null || (GeminiWriter.MIX.get() != null && m.contains("OpenRouter"));
                        long until = mm ? nextUtcDay() : nextGeminiDay();
                        String at = new java.text.SimpleDateFormat("H:mm", java.util.Locale.US).format(new java.util.Date(until));
                        throw new WakeUp.Tomorrow(until, "Se acabó " + (mm ? GeminiWriter.routerName(GeminiWriter.ROUTER_MODEL.get()) : "Gemini") + " gratis por hoy · sigo solo a las " + at + " · " + where);
                    }
                    if (wait >= 14) throw e;
                    Diag.note("Reintento en " + where + ": " + m);
                    for (int s = 60; s > 0; s--) {
                        status.set(engineName() + " pide una pausa · sigo en " + s + " s · " + where);
                        try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Traducción pausada."); }
                    }
                    status.set(engineName() + " está traduciendo… · " + where);
                }
            }
            String page, how, missing = null;
            if (rt != null) {
                page = replaced(polish(EditorialProtocol.typography(commas(rt.pages[0].trim()))));
                mergeGlossary(glossary, rt.glossary);
                missing = rt.missing[0]; how = howRetold(missing);
            } else {
                String[] split = splitGlossary(answer);
                String[] one = GeminiWriter.pagesOf(split[0], 1);
                String draft1 = (one == null ? split[0] : one[0]).trim();
                // Second pass: edited the way he edits the app's drafts (the draft stays if the edit loses anything).
                String[] ed1 = edited(c, key, new String[]{draft1}, i == 0 ? "" : last(done.getString(i - 1)), status, where, pages.getString(i));
                page = replaced(polish(EditorialProtocol.typography(commas(ed1[0].trim()))));
                if (eliStyle(c)) page = BookEliStyle.polishEli(page);
                how = ed1[0].equals(draft1) ? "Borrador" : "Editada";
                mergeGlossary(glossary, split[1]);
            }
            if (!page.isEmpty()) synchronized (this) {
                // The version it had stays, to compare old and new side by side.
                String old = done.optString(i);
                if (!old.isEmpty() && !old.equals(page)) { JSONObject pv = state.optJSONObject("previous"); if (pv == null) { pv = new JSONObject(); state.put("previous", pv); } pv.put(String.valueOf(i), old); }
                done.put(i, page); markModel(i); markHow(i, how);
            }
            String problem = check(pages.getString(i), page);
            if (problem != null) state.getJSONArray("flags").put(new JSONObject().put("page", i + 1).put("why", problem));
            if (missing != null && !missing.isEmpty()) state.getJSONArray("flags").put(new JSONObject().put("page", i + 1).put("why", lostNotes(missing)));
            queue.remove(0); save();
        }
        while (done.length() < pages.length()) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Traducción pausada.");
            int from = done.length(), to = Math.min(pages.length(), from + BLOCK);
            String where = (to - from == 1 ? "página " + (from + 1) : "páginas " + (from + 1) + " a " + to) + " de " + pages.length() + " (" + (100 * from / pages.length()) + "%)";
            status.set("Traduciendo " + where);
            String before = from == 0 ? "" : last(done.getString(from - 1));
            java.util.List<String> block = new java.util.ArrayList<>();
            for (int k = from; k < to; k++) block.add(pages.getString(k));
            String[] result = null, how = null, missing = null;
            boolean retelling = BookEliStyle.retellingAllowed(Prompts.activeId(c)); // prueba Eli: con el hebreo delante, no desde notas
            for (int wait = 0; result == null; wait++) {
                try {
                    // New path first: notes, then his own text from them. If it does not split back, the old way.
                    if (retelling) {
                        Retold rt = retell(c, key, block, glossary, rules, before, status, where);
                        if (rt == null) { retelling = false; continue; }
                        result = rt.pages; missing = rt.missing; mergeGlossary(glossary, rt.glossary);
                        how = new String[result.length]; for (int k = 0; k < how.length; k++) how[k] = howRetold(missing[k]);
                        continue;
                    }
                    // On the second try (a Hebrew subtitle was left), a little freer and with another seed: the same request would give the same answer.
                    if (wait > 0) GeminiWriter.TEMP.set(0.5);
                    String answer;
                    try { answer = GeminiWriter.translateBlock(key, block, glossaryFor(glossary, String.join("\n", block)), rules, style, before, instructions(c), styleFor(c, from / BLOCK, String.join("\n", block))); }
                    finally { GeminiWriter.TEMP.remove(); }
                    String[] split = splitGlossary(answer);
                    // A subtitle left in Hebrew (Gemini copied it): one more try for the block.
                    if (hebrewLeft(split[0]) && wait < 1) { wait++; continue; }
                    result = GeminiWriter.pagesOf(split[0], block.size());
                    if (result == null && block.size() > 1) { block = block.subList(0, 1); to = from + 1; result = null; continue; }
                    if (result == null) result = new String[]{split[0]};
                    mergeGlossary(glossary, split[1]);
                } catch (java.io.InterruptedIOException e) { throw e; }
                catch (IOException e) {
                    String m = String.valueOf(e.getMessage());
                    boolean quota = m.contains("Límite") || m.contains("429") || m.contains("cuota");
                    if (!(quota || m.contains("503") || m.contains("no respondió") || m.contains("ocupado"))) throw e;
                    if (wait >= 14 && !quota) throw e;
                    if (wait >= 14) {
                        // 15 minutes without quota: the day's free Gemini is used up. Wait for it to come back (midnight in
                        // California, 2:00 in Mexico) and go on by itself; nothing is lost.
                        Diag.note("Gemini sin cuota del día en " + where + "; espero a que se renueve.");
                        boolean mm = GeminiWriter.ROUTER.get() != null || (GeminiWriter.MIX.get() != null && m.contains("OpenRouter"));
                        long until = mm ? nextUtcDay() : nextGeminiDay();
                        String at = new java.text.SimpleDateFormat("H:mm", java.util.Locale.US).format(new java.util.Date(until));
                        throw new WakeUp.Tomorrow(until, "Se acabó " + (mm ? GeminiWriter.routerName(GeminiWriter.ROUTER_MODEL.get()) : "Gemini") + " gratis por hoy · sigo solo a las " + at + " · " + where);
                    }
                    Diag.note("Reintento en " + where + ": " + m);
                    for (int s = 60; s > 0; s--) {
                        status.set(engineName() + " pide una pausa · sigo en " + s + " s · " + where);
                        try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Traducción pausada."); }
                    }
                    status.set(engineName() + " está traduciendo… · " + where);
                }
            }
            // Second pass: edited the way he edits the app's drafts (each page keeps its draft if the edit loses anything).
            if (how == null) {
                // Old way: second pass, edited the way he edits the app's drafts (each page keeps its draft if the edit loses anything).
                String[] draft = result;
                result = edited(c, key, result, before, status, where, String.join("\n\n", block));
                how = new String[result.length];
                for (int k = 0; k < how.length; k++) how[k] = result[k].equals(draft[k]) ? "Borrador" : "Editada";
            }
            for (int k = 0; k < result.length; k++) {
                int i = from + k;
                String page = replaced(polish(EditorialProtocol.typography(commas(result[k].trim()))));
                if (eliStyle(c)) page = BookEliStyle.polishEli(page);
                if (page.isEmpty()) throw new IOException("La página " + (i + 1) + " quedó vacía.");
                String problem = check(pages.getString(i), page);
                synchronized (this) {
                    if (problem != null) state.getJSONArray("flags").put(new JSONObject().put("page", i + 1).put("why", problem));
                    if (missing != null && missing[k] != null && !missing[k].isEmpty()) state.getJSONArray("flags").put(new JSONObject().put("page", i + 1).put("why", lostNotes(missing[k])));
                    done.put(page);
                    markModel(i);
                    markHow(i, how[k]);
                }
            }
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
            {"\\bMoisés\\b", "Moshé"}, {"\\b[Ee]l Santo,? [Bb]endito [Ss]ea\\b", "Hashem"}, {"\\bal Santo,? [Bb]endito [Ss]ea\\b", "a Hashem"}, {"\\bdel Santo,? [Bb]endito [Ss]ea\\b", "de Hashem"},
            {"\\bse merita\\b", "se merece"}, {"\\bmeritar\\b", "merecer"}, {"\\bCerta vez\\b", "Cierta vez"}, {"\\bun adam\\b", "una persona"}, {"\\bel adam\\b", "la persona"},
            {"\\bHaz[oó]n Ish\\b", "Jazón Ish"}, {"\\bJerusalén\\b", "Yerushalaim"}, {"\\bYerushalayim\\b", "Yerushalaim"}, {"\\b(monte |de )Sinaí\\b", "$1Sinai"}, {"\\bZohar HaKadosh\\b", "Zohar"}, {"\\bhijos de Adam\\b", "seres humanos"}, {"\\b[Mm]ar Rojo\\b", "Yam Suf"}, {"\\bmar de (Iam|Yam) Suf\\b", "Yam Suf"},
            {"\\bDios (nos )?libre\\b", "Hashem nos libre"}, {"\\bDios no lo (permita|quiera)\\b", "Hashem no lo permita"},
            {"\\b(?<!Hashem (tu|su|nuestro|vuestro) )(?<!Hashem, (tu|su|nuestro) )Dios\\b", "Hashem"},
            {"\\b[Hh]ijos? de adam\\b", "ser humano"}, {"\\b(al|del) adam\\b", "$1 ser humano"}, {"\\bun adam\\b", "una persona"},
            {"\\[(\\p{L}[^\\]]*?) (\\d+), ([AB])\\]", "[$1 $2$3]"}, {"\\bhijos de adam\\b", "seres humanos"}, {"\\bversículos\\b", "Pesukim"}, {"\\bversículo\\b", "Pasuk"}, {"\\bD-os\\b", "Hashem"},
            {",?\\s*de bendita memoria,?", ""}, {",\\s*bendito sea( Él)?\\b,?", ""}, {"\\s*;\\s*", ", "}, {"\\s*[—–]\\s*", ", "}, {"[“”«»]", "\""}, {"[‘’]", "'"},
        };
        for (String[] x : r) t = t.replaceAll(edges(x[0]), x[1]);
        t = t.replaceAll("(?m)^(Ahora bien|Ahora),\\s*(\\p{L})", "$2");
        // A question with no opening ¿ gets it at the start of its sentence (after . ! ? : or an opening quote).
        java.util.regex.Matcher q = java.util.regex.Pattern.compile("(^|[.!?:]\\s+|(?:^|\\s)[\"(]\\s*)([^.!?:¿\"'(\\n]+\\?)", java.util.regex.Pattern.MULTILINE).matcher(t);
        StringBuffer qb = new StringBuffer();
        while (q.find()) q.appendReplacement(qb, java.util.regex.Matcher.quoteReplacement(q.group(1) + "¿" + q.group(2).replaceFirst("^\\s+", "")));
        q.appendTail(qb); t = qb.toString();
        t = java.util.regex.Pattern.compile("(?m)^(\\p{Ll})").matcher(t).replaceAll(m -> m.group(1).toUpperCase());
        // Capital after a sentence end, also behind ¡ ¿ ("… [Mishlé 16, 5]. ¡quien" → "¡Quien").
        t = java.util.regex.Pattern.compile("([.!?]\"?\\s+[¡¿]?)(\\p{Ll})").matcher(t).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(m.group(1) + m.group(2).toUpperCase()));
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
    static String glossaryText(JSONObject glossary) { return glossaryFor(glossary, ""); }
    /**
     * The glossary for one block: first EVERY term that appears in these Hebrew pages (however old: the book stays the
     * same from the first page to the last), then the others, newest first, up to about 6,000 letters, always whole
     * lines (before, the oldest terms were dropped and one could arrive cut in half).
     */
    static String glossaryFor(JSONObject glossary, String hebrew) {
        StringBuilder here = new StringBuilder();
        java.util.List<String> rest = new java.util.ArrayList<>();
        for (java.util.Iterator<String> k = glossary.keys(); k.hasNext(); ) {
            String he = k.next(), line = he + " = " + glossary.optString(he) + "\n";
            if (!hebrew.isEmpty() && hebrew.contains(he)) here.append(line); else rest.add(line);
        }
        StringBuilder b = new StringBuilder(here);
        for (int i = rest.size() - 1; i >= 0 && b.length() + rest.get(i).length() <= Math.max(6000, here.length()); i--) b.append(rest.get(i));
        return b.toString();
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
        if (hebrewLeft(spanish)) return "Quedó texto en hebreo sin traducir (un subtítulo).";
        // Subtitles: short Hebrew lines with no sentence end. Each must still be a ## line in Spanish.
        int heads = 0, got = 0;
        for (String l : hebrew.split("\n")) { String x = l.trim(); if (!x.isEmpty() && x.length() < 60 && !x.matches(".*[.:?!]$")) heads++; }
        for (String l : spanish.split("\n")) if (l.trim().startsWith("#")) got++;
        if (heads > 0 && got < heads) return "Faltan subtítulos: el original tiene " + heads + " y la traducción " + got + ".";
        double ratio = spanish.length() / (double) Math.max(1, hebrew.length());
        if (ratio < .8) return "La traducción es mucho más corta que el original: puede faltar texto.";
        if (ratio > 2.6) return "La traducción es mucho más larga que el original: puede haber texto agregado.";
        return null;
    }

    /** What came just before: the last paragraphs (up to ~1,500 letters), so the next pages go on from the same thread. */
    static String last(String text) {
        String[] p = text.trim().split("\n+");
        StringBuilder b = new StringBuilder();
        for (int i = p.length - 1; i >= 0 && p.length - i <= 3; i--) {
            String x = p[i].trim(); if (x.isEmpty()) continue;
            if (b.length() > 0 && b.length() + x.length() > 1500) break;
            b.insert(0, x + (b.length() > 0 ? "\n\n" : ""));
        }
        return b.toString();
    }
}
