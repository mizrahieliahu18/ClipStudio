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
        java.util.List<String> all = DocStructure.lines(text); int[] lv = DocStructure.levels(all);
        for (int at = 0; at < all.size(); at++) {
            String p = (lv[at] == DocStructure.OPEN ? "+ " : DocStructure.mark(lv[at])) + DocStructure.bare(all.get(at));
            if (lv[at] == DocStructure.PROSE) p = all.get(at);
            if (page.length() > 0 && page.length() + p.length() > PAGE) {
                // A title never stays alone at the foot of a page: it goes with what it opens.
                String foot = "", whole = page.toString().trim();
                for (int cut; (cut = whole.lastIndexOf("\n\n")) > 0 && whole.substring(cut + 2).matches("(?s)[#+].*"); whole = whole.substring(0, cut)) foot = whole.substring(cut + 2) + "\n\n" + foot;
                pages.put(whole); page.setLength(0); page.append(foot);
            }
            page.append(p).append("\n\n");
        }
        if (page.length() > 0) pages.put(page.toString().trim());
        if (pages.length() == 0) throw new IOException("El Word está vacío.");
        JSONObject s = new JSONObject().put("title", title).put("created", System.currentTimeMillis())
                .put("pages", pages).put("done", new JSONArray()).put("glossary", new JSONObject()).put("flags", new JSONArray()).put("titles", 2);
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
    /** How page {@code i} (0-based) was made: "Pulida" or "Sin pulir", shown in the reader. */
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
        if (m.contains("helium")) return "Helium";
        if (m.contains("hydrogen")) return "Gemini 4";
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
    /**
     * When to go on with the free Gemini: it comes back at midnight in California (2:00 in Mexico) for everybody at once, and it is
     * already morning in Europe. His diagnoses show the servers full from 2:05 to 3:00; what is free lasts all day, so an hour and ten minutes later loses nothing.
     */
    static long nextGeminiDay() {
        java.util.Calendar k = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("America/Los_Angeles"));
        k.add(java.util.Calendar.DAY_OF_MONTH, 1);
        k.set(java.util.Calendar.HOUR_OF_DAY, 1); k.set(java.util.Calendar.MINUTE, 10); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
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
                    if (busy(e)) restIfFull(c, m, wait, "armando tu léxico");
                    if ((wait >= 14 || m.startsWith(GeminiWriter.DAILY)) && (m.contains("Límite") || m.contains("429") || m.contains("cuota"))) {
                        // The day's free Gemini is used up: wait for it (3:10) and go on with the same batch.
                        long until = nextGeminiDay();
                        String at = new java.text.SimpleDateFormat("H:mm", java.util.Locale.US).format(new java.util.Date(until));
                        throw new WakeUp.Tomorrow(until, "Se acabó Gemini gratis por hoy · sigo solo a las " + at + " · armando tu léxico");
                    }
                    if (wait >= 14) throw e;
                    for (int s = 60; s > 0; s--) {
                        status.set(GeminiWriter.reason(m, "Gemini") + " · sigo en " + s + " s · armando tu léxico");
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
            if (AuthorVoice.dry(hp.optJSONObject(i).optString("es"), null) != null) score[i] = 0; // a dry one teaches to write dry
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
    /** His own Hebrew → Spanish closest to these pages, written out. */
    static String pairsFor(Context c, String hebrew, int block, int n) {
        StringBuilder s = new StringBuilder();
        try {
            org.json.JSONArray hp = new org.json.JSONArray(asset(c, "pares_hebreo.json"));
            if (hp.length() > 0) for (int idx : similarPairs(hp, hebrew, block, n)) { org.json.JSONObject o = hp.getJSONObject(idx); s.append("HEBREO: ").append(o.optString("he")).append("\nEL AUTOR: ").append(o.optString("es")).append("\n\n"); }
        } catch (Exception ignored) { }
        return s.toString();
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
        // The strongest lesson: his own Hebrew → Spanish, paragraph by paragraph (Netive Or tomo 3, Vida de Torá).
        String pairs = pairsFor(c, hebrew, block, 5);
        if (!pairs.isEmpty()) s.append("\n\nASÍ TRADUJO EL AUTOR DEL HEBREO (pares reales de su libro, los más parecidos a estas páginas; traduce así las mismas expresiones, con su libertad y su voz, sin copiar el contenido):\n").append(pairs);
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
    static String voiceFor(Context c, int part) { return voiceFor(c, part, ""); }
    /** {@code text}: what is going to be written; the passages of his that go with it are the ones built most like it. */
    static String voiceFor(Context c, int part, String text) { return voiceFor(c, part, text, true); }
    /** {@code manual}: with the whole list of rules. Whoever tells a class goes without it: so many of them left it stiff. */
    static String voiceFor(Context c, int part, String text, boolean manual) { return voiceFor(c, part, text, manual, null); }
    /** {@code folder}: the class being told. With another one that he finished himself, that is the example, and not his books: those are translated, and there the voice is half of somebody else. */
    static String voiceFor(Context c, int part, String text, boolean manual, String folder) {
        String whole = folder == null ? "" : HisWord.model(hisClasses(c), folder);
        if (!whole.isEmpty()) return whole + fromHisWords(c, text);
        StringBuilder s = new StringBuilder("\n\nVOZ DEL AUTOR PARA REDACTAR (solo cómo escribe: los hechos salen únicamente de la transcripción, nunca de estos textos):\n");
        s.append(manual ? asset(c, "manual_editorial.txt") : asset(c, "estilo_ejemplo.txt"));
        java.util.List<String> pool = voicePool(c);
        if (pool.size() > 1) {
            s.append("\n\nPASAJES DEL AUTOR (imita su voz; NO tomes de aquí ninguna historia, fuente ni idea):\n");
            if (!text.isEmpty()) s.append(AuthorVoice.model(pool, text, 3)).append("\n");
            else for (int k = 0; k < 3; k++) s.append("---\n").append(pool.get((part * 3 + k * 17 + 7) % pool.size())).append("\n\n");
        }
        try {
            org.json.JSONArray fx = new org.json.JSONArray(c.getSharedPreferences("translation", Context.MODE_PRIVATE).getString("corrections", "[]"));
            if (fx.length() > 0) {
                s.append("\nCORRECCIONES DEL AUTOR (así NO / así SÍ):\n");
                for (int k = fx.length() - 1, n = 0; k >= 0 && n < 4; k--, n++)
                    s.append("ASÍ NO: ").append(fx.getJSONObject(k).optString("from")).append("\nASÍ SÍ: ").append(fx.getJSONObject(k).optString("to")).append("\n\n");
            }
        } catch (Exception ignored) { }
        s.append(fromHisWords(c, text));
        return s.toString();
    }
    /** What the Words he corrected outside the app teach for this text: three paragraphs like it, and the words he always changes. */
    static String fromHisWords(Context c, String text) {
        StringBuilder s = new StringBuilder();
        try {
            android.content.SharedPreferences p = c.getSharedPreferences("hisWords", Context.MODE_PRIVATE); org.json.JSONArray a = new org.json.JSONArray(p.getString("pairs", "[]"));
            java.util.List<String[]> kept = new java.util.ArrayList<>(); for (int i = 0; i < a.length(); i++) kept.add(new String[]{a.getJSONObject(i).optString("from"), a.getJSONObject(i).optString("to")});
            if (!kept.isEmpty()) { s.append("\nASÍ CORRIGIÓ EL AUTOR OTRAS CLASES (aprende el modo; de aquí no tomes ninguna idea, relato ni fuente):\n"); for (String[] x : HisWord.near(kept, text, 3)) s.append("ASÍ NO: ").append(x[0]).append("\nASÍ SÍ: ").append(x[1]).append("\n\n"); }
            org.json.JSONObject w = new org.json.JSONObject(p.getString("swaps", "{}")); java.util.List<String> often = new java.util.ArrayList<>();
            for (java.util.Iterator<String> i = w.keys(); i.hasNext(); ) { String k = i.next(); if (w.optInt(k) >= 2) often.add(k); }
            often.sort((x, y) -> w.optInt(y) - w.optInt(x));
            if (!often.isEmpty()) { s.append("\nPALABRAS QUE EL AUTOR CAMBIA (escribe la segunda, si dice lo mismo ahí):\n"); for (String k : often.subList(0, Math.min(12, often.size()))) s.append("- ").append(k.replace("\t", " → ")).append('\n'); }
        } catch (Exception ignored) { }
        return s.toString();
    }
    /** The classes he finished himself (only on this phone), the newest first. */
    static synchronized java.util.List<String[]> hisClasses(Context c) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        try { org.json.JSONArray a = new org.json.JSONArray(c.getSharedPreferences("hisWords", Context.MODE_PRIVATE).getString("classes", "[]")); for (int i = a.length() - 1; i >= 0; i--) { org.json.JSONObject o = a.getJSONObject(i); out.add(new String[]{o.optString("folder"), o.optString("said"), o.optString("his")}); } } catch (Exception ignored) { }
        return out;
    }
    static synchronized void keepHisClass(Context c, String folder, String said, String his) {
        try {
            android.content.SharedPreferences p = c.getSharedPreferences("hisWords", Context.MODE_PRIVATE); org.json.JSONArray a = new org.json.JSONArray(p.getString("classes", "[]")), b = new org.json.JSONArray();
            for (int i = 0; i < a.length(); i++) if (!folder.equals(a.getJSONObject(i).optString("folder"))) b.put(a.get(i));
            b.put(new org.json.JSONObject().put("folder", folder).put("said", said).put("his", his)); while (b.length() > 4) b.remove(0);
            p.edit().putString("classes", b.toString()).apply();
        } catch (Exception e) { Diag.note("No se pudo guardar tu clase como ejemplo: " + e.getMessage()); }
    }
    /** Keeps what he changed in a Word of his (the last 300 paragraphs). The same Word twice teaches once. Returns how many are new. */
    static synchronized int learnHisWord(Context c, java.util.List<String[]> changed) {
        try {
            android.content.SharedPreferences p = c.getSharedPreferences("hisWords", Context.MODE_PRIVATE);
            org.json.JSONArray a = new org.json.JSONArray(p.getString("pairs", "[]")), seen = new org.json.JSONArray(p.getString("seen", "[]")); org.json.JSONObject w = new org.json.JSONObject(p.getString("swaps", "{}"));
            java.util.Set<String> have = new java.util.HashSet<>(); for (int i = 0; i < seen.length(); i++) have.add(seen.optString(i));
            java.util.List<String[]> fresh = new java.util.ArrayList<>(); for (String[] x : changed) { String k = Integer.toHexString((x[0] + "\t" + x[1]).hashCode()); if (have.add(k)) { fresh.add(x); seen.put(k); } }
            java.util.List<String[]> good = HisWord.lessons(fresh);
            for (String[] x : good) a.put(new org.json.JSONObject().put("from", x[0]).put("to", x[1]));
            for (java.util.Map.Entry<String, Integer> e : HisWord.swaps(fresh).entrySet()) w.put(e.getKey(), w.optInt(e.getKey()) + e.getValue());
            while (a.length() > 300) a.remove(0); while (seen.length() > 1500) seen.remove(0);
            p.edit().putString("pairs", a.toString()).putString("seen", seen.toString()).putString("swaps", w.toString()).apply(); return good.size();
        } catch (Exception e) { return 0; }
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
            for (int i : similarEdits(pairs, draft, 9)) {
                JSONObject o = pairs.getJSONObject(i);
                s.append("EJEMPLO ").append(++n).append(", BORRADOR DE LA APP:\n").append(o.optString("from").trim())
                 .append("\nEJEMPLO ").append(n).append(", COMO LO DEJÓ EL AUTOR:\n").append(o.optString("to").trim()).append("\n\n");
            }
            return s.toString();
        } catch (Exception e) { return ""; }
    }
    /** Books: a semicolon becomes a comma, so the sentence stays whole (his rule is no semicolons, not short sentences). */
    static String commas(String t) { return t.replaceAll("[ \\t]*;[ \\t]*", ", "); }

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
    static int learnedCount(Context c) {
        try { return new JSONArray(learnedRaw(c)).length(); }
        catch (Exception e) { return 0; }
    }

    static int corrections(Context c) {
        try { return new org.json.JSONArray(c.getSharedPreferences("translation", Context.MODE_PRIVATE).getString("corrections", "[]")).length(); }
        catch (Exception e) { return 0; }
    }

    static void setExamples(Context c, String t) { c.getSharedPreferences("translation", Context.MODE_PRIVATE).edit().putString("examples", t).apply(); }

    /** Letters of prose per request of the last hand, about two pages: in small pieces each paragraph gets more care (it was 12,000). */
    static final int HAND = 7000;
    /**
     * The last hand over pages already in Spanish (a book, a class, a folleto): his flow, his real edits as examples,
     * his expressions and spellings. Changes {@code pages} in place, paragraph by paragraph: one that loses or adds
     * something stays as it was, and the rest of the page still improves. Returns how many paragraphs changed.
     */
    static int lastHand(Context c, String key, String[] pages, String previous, String known, String dictionary, String mine,
                        boolean keepLength, YouTubeEngine.Status status, String where) throws Exception {
        return lastHand(c, key, pages, null, previous, known, dictionary, mine, keepLength, status, where, null, false);
    }
    /**
     * {@code source}: the Hebrew of each page, or null when there is none (a class). {@code lost}: the ideas of the Hebrew that page k does
     * not say, to be put back where they belong. {@code onlyLost}: just those paragraphs, the rest is not touched.
     */
    static int lastHand(Context c, String key, String[] pages, String[] source, String previous, String heard, String dictionary, String mine,
                        boolean keepLength, YouTubeEngine.Status status, String where, java.util.Map<Integer, java.util.List<Judge.Lost>> lost, boolean onlyLost) throws Exception {
        return lastHand(c, key, pages, source, previous, heard, dictionary, mine, keepLength, status, where, lost, onlyLost, false);
    }
    /** {@code spoken}: {@code source} is what was said in a class. The judge reads it; Gemini does not get it here, so the way of speaking does not come back. */
    static int lastHand(Context c, String key, String[] pages, String[] source, String previous, String heard, String dictionary, String mine,
                        boolean keepLength, YouTubeEngine.Status status, String where, java.util.Map<Integer, java.util.List<Judge.Lost>> lost, boolean onlyLost, boolean spoken) throws Exception {
        String[] shown = spoken ? null : source;
        // A paragraph may name somebody from the ones around it ("Moshé", where it only said "él"): linking needs it, and it is not invented.
        String known = heard + "\n" + (previous == null ? "" : previous) + "\n" + String.join("\n", pages);
        java.util.List<AuthorVoice.Spot> all = AuthorVoice.spots(pages), marked = new java.util.ArrayList<>();
        if (lost != null) for (java.util.Map.Entry<Integer, java.util.List<Judge.Lost>> e : lost.entrySet()) marked.addAll(AuthorVoice.point(all, e.getKey(), pages, e.getValue(), spoken));
        java.util.List<java.util.List<AuthorVoice.Spot>> groups = AuthorVoice.batches(onlyLost ? marked : all, HAND);
        Judge judge = new Judge((text, q) -> { status.set("Revisando que no falte ni sobre nada " + where); return GeminiWriter.decide(key, text, q, false); }, source, spoken);
        int changed = 0, total = 0; java.util.List<String> pool = voicePool(c); java.util.List<AuthorVoice.Spot> again = new java.util.ArrayList<>();
        for (int g = 0; g < groups.size(); g++) {
            java.util.List<AuthorVoice.Spot> group = groups.get(g);
            StringBuilder text = new StringBuilder(); for (AuthorVoice.Spot s : group) text.append(s.text).append("\n");
            String answer = waiting(status, "Puliendo la redacción " + where, key, AuthorVoice.prompt(group, authorEdits(c, text.toString()), linkingFor(c), dictionary == null ? "" : dictionary,
                    recentCorrections(c), g == 0 && previous != null ? previous : "", AuthorVoice.model(pool, text.toString(), 3), keepLength, AuthorVoice.originalOf(group, shown)), mine);
            int n = AuthorVoice.place(pages, group, answer, known, judge);
            changed += n; total += group.size();
            int told = 0; for (AuthorVoice.Spot s : group) if (s.fault != null && told++ < 3) Diag.note("Regresado: " + (s.fault.length() > 260 ? s.fault.substring(0, 260) + "…" : s.fault));
            for (AuthorVoice.Spot s : group) if (s.fault != null) { s.why = (s.grows ? s.why + ". Además, " : "") + "tu versión anterior no sirvió porque " + s.fault; s.told = true; again.add(s); }
            again.addAll(AuthorVoice.stillDry(pages, group));
        }
        // The ones that came back with something lost, or still dry, get one more chance, all together, told what went wrong.
        if (again.size() >= 2 || !again.isEmpty() && onlyLost) try {
            java.util.List<AuthorVoice.Spot> group = AuthorVoice.batches(again, HAND).get(0);
            StringBuilder text = new StringBuilder(); for (AuthorVoice.Spot s : group) text.append(s.text).append("\n");
            String answer = waiting(status, "Repasando lo que quedó seco " + where, key, AuthorVoice.prompt(group, authorEdits(c, text.toString()), "", dictionary == null ? "" : dictionary, "", "", "", keepLength, AuthorVoice.originalOf(group, shown))
                    .replace("Estos párrafos van seguidos", "Estos párrafos van sueltos"), mine);
            changed = Math.min(total, changed + AuthorVoice.place(pages, group, answer, known, judge));
        } catch (java.io.InterruptedIOException e) { throw e; }
        catch (Exception e) { Diag.note("Segundo intento del pulido " + where + ": " + e.getMessage()); }
        if (total > 0) Diag.note("Pulido " + where + ": " + changed + " de " + total + " párrafos" + (judge.read > 0 ? "; el juez leyó " + judge.read + " y regresó " + judge.refused : "; sin juez") + ".");
        return changed;
    }
    /** Asks for the last hand and says meanwhile how long Gemini has been at it: it thinks for minutes, and a line that never moved looked stuck. */
    private static String waiting(YouTubeEngine.Status status, String what, String key, String prompt, String mine) throws Exception {
        status.set(what);
        long start = android.os.SystemClock.elapsedRealtime(); java.util.concurrent.atomic.AtomicBoolean over = new java.util.concurrent.atomic.AtomicBoolean();
        Thread clock = new Thread(() -> {
            try {
                while (true) {
                    Thread.sleep(15000); long s = (android.os.SystemClock.elapsedRealtime() - start) / 1000;
                    synchronized (over) { if (over.get()) return; status.set(what + " · Gemini está pensando, lleva " + (s < 60 ? s + " s" : s / 60 + " min")); }
                }
            } catch (Exception ignored) { }
        }, "pulido-reloj");
        clock.setDaemon(true); clock.start();
        try { return GeminiWriter.lastHand(key, prompt, mine); }
        finally { synchronized (over) { over.set(true); } clock.interrupt(); Diag.note(what + ": Gemini tardó " + (android.os.SystemClock.elapsedRealtime() - start) / 1000 + " s."); }
    }
    /** Passages of his published books: the ones in the app, and the ones of the Word he gave it (kept only on this phone). */
    static File voiceFile(Context c) { return new File(c.getFilesDir(), "mi_voz.txt"); }
    private static java.util.List<String> voice; private static long voiceStamp = -1;
    static synchronized java.util.List<String> voicePool(Context c) {
        File f = voiceFile(c); long stamp = f.exists() ? f.lastModified() + f.length() : 0;
        if (voice != null && voiceStamp == stamp) return voice;
        java.util.List<String> out = new java.util.ArrayList<>();
        try { if (f.exists()) out.addAll(passagesIn(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8))); } catch (Exception ignored) { }
        // His own whole book is the better model: the short samples in the app only fill in when there is little of it.
        if (out.size() < 60) out.addAll(passagesIn(asset(c, "estilo_muestras.txt")));
        voice = out; voiceStamp = stamp; return out;
    }
    private static java.util.List<String> passagesIn(String text) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String p : text.split("\n\\s*=====\\s*\n")) { String x = p.trim(); if (x.length() > 2200) { int cut = x.lastIndexOf("\n", 2200); x = x.substring(0, cut > 700 ? cut : 2200); } if (!x.isEmpty()) out.add(x); }
        return out;
    }
    /** Adds the passages of a Word written by him. Returns how many there are now. */
    static synchronized int learnVoice(Context c, String book) throws Exception {
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
        File f = voiceFile(c); if (f.exists()) all.addAll(passagesIn(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
        int had = all.size(); all.addAll(AuthorVoice.passages(book));
        if (all.size() > had) {
            java.util.List<String> keep = new java.util.ArrayList<>(all); if (keep.size() > 1500) keep = keep.subList(keep.size() - 1500, keep.size());
            AtomicFile a = new AtomicFile(f); java.io.FileOutputStream o = a.startWrite();
            try { o.write(String.join("\n=====\n", keep).getBytes(StandardCharsets.UTF_8)); a.finishWrite(o); } catch (Exception e) { a.failWrite(o); throw e; }
        }
        return all.size();
    }
    static int voiceCount(Context c) { return voiceFile(c).exists() ? voicePool(c).size() : 0; }
    static String linkingFor(Context c) {
        JSONObject e = lexicon(c).optJSONObject("entries"); if (e == null) return "";
        java.util.List<String> es = new java.util.ArrayList<>();
        for (java.util.Iterator<String> k = e.keys(); k.hasNext(); ) es.add(e.optString(k.next()));
        return AuthorVoice.linking(es);
    }
    private static boolean limited(String m) { return m.contains("Límite") || m.contains("429") || m.contains("cuota"); }
    /** Another engine that is full (OpenRouter): half an hour, then an hour, then two. For the Geminis it is {@link Turns} who knows. */
    static int restMinutes(int round) { return round <= 0 ? 30 : round == 1 ? 60 : 120; }
    /**
     * Gemini's servers are full (not his quota): asking every minute gets nowhere, seems to eat the day's free requests, and after
     * 15 tries the job used to end in an error. When it will not be asked again in a while it stops, and the alarm goes on by itself later.
     */
    private static void restIfFull(Context c, String m, int wait, String where) throws IOException {
        if (limited(m) || wait < 2) return;
        if (gemini() && wait < 10 && Turns.next(GeminiWriter.BOOK_MODELS) - System.currentTimeMillis() < Turns.HERE) return;
        rest(c, m, where);
    }
    private static boolean gemini() { return GeminiWriter.ROUTER.get() == null && GeminiWriter.MIX.get() == null; }
    /** Stops here and comes back alone when one of them can be asked again. */
    static void rest(Context c, String m, String where) throws IOException {
        android.content.SharedPreferences p = c.getSharedPreferences("gemini_full", Context.MODE_PRIVATE); long now = System.currentTimeMillis();
        int round = now - p.getLong("last", 0) < 6 * 60 * 60_000L ? p.getInt("round", 0) : 0;
        long next = gemini() ? Turns.next(GeminiWriter.BOOK_MODELS) : 0, until = next > 0 ? Math.max(next + 1000, now + 5 * 60_000L) : now + restMinutes(round) * 60_000L; p.edit().putLong("last", now).putInt("round", round + 1).apply();
        Diag.note("Gemini saturado en " + where + " (" + m + "); descanso hasta las " + WakeUp.hour(until) + ".\n" + Usage.report(c));
        throw new WakeUp.Tomorrow(until, "Los servidores de Gemini están saturados · sigo solo a las " + new java.text.SimpleDateFormat("H:mm", java.util.Locale.US).format(new java.util.Date(until)) + " · " + where);
    }
    /** It answered: the next time it is full starts again from half an hour. */
    static void answered(Context c) { c.getSharedPreferences("gemini_full", Context.MODE_PRIVATE).edit().clear().apply(); }
    private static boolean busy(IOException e) {
        String m = String.valueOf(e.getMessage());
        return m.contains("Límite") || m.contains("429") || m.contains("cuota") || m.contains("503") || m.contains("ocupado") || m.contains("no respondió") || m.contains("tardó demasiado");
    }
    /** A page as it is kept: titles as ## (never &, + or =), his punctuation and terms, the words changed in the whole book. */
    private String finish(Context c, int i, String text) {
        String p = replaced(polish(EditorialProtocol.typography(commas(signs(text.trim())))));
        return titled(i, eliStyle(c) ? BookEliStyle.polishEli(p) : p);
    }
    static String signs(String t) { return t.replaceAll("(?m)^&\\s*(?=[^&\\s])", "# ").replaceAll("(?m)^[=%]\\s*(?=[^=\\s])", "## ").replaceAll("(?m)^\\+\\s*", "").replaceAll("(?m)^#+ (?=#+ )", ""); }

    // ---- Titles and subtitles ------------------------------------------------------------------------------------------
    /** What each line of the original is (title of a class, its Pasuk, subtitle, prose), page by page; it never changes. */
    private java.util.List<int[]> levels;
    private synchronized int[] levelsOf(int i) {
        if (levels == null) {
            java.util.List<String> all = new java.util.ArrayList<>(); JSONArray p = state.optJSONArray("pages");
            for (int k = 0; k < p.length(); k++) all.add(p.optString(k));
            levels = DocStructure.pages(all);
        }
        return i >= 0 && i < levels.size() ? levels.get(i) : new int[0];
    }
    /** The original page with "# ", "## " and "+ " in front of its titles, as Gemini gets it. */
    String original(int i) { return DocStructure.marked(state.optJSONArray("pages").optString(i), levelsOf(i)); }
    private String titled(int i, String page) { return DocStructure.apply(state.optJSONArray("pages").optString(i), levelsOf(i), page); }
    /** Once per book: the pages translated before the app told titles from subtitles get their marks (no request spent). */
    synchronized void fixTitles() {
        int was = state.optInt("titles"); if (was >= 2) return;
        try {
            JSONArray done = state.getJSONArray("done"), flags = state.getJSONArray("flags"), keep = new JSONArray();
            JSONArray he = state.getJSONArray("pages");
            for (int i = 0; i < done.length(); i++) done.put(i, was < 1 ? titled(i, signs(done.getString(i))) : DocStructure.questions(he.optString(i), levelsOf(i), done.getString(i)));
            for (int k = 0; k < flags.length(); k++) {
                JSONObject f = flags.getJSONObject(k); int i = f.optInt("page") - 1;
                if (f.optString("why").startsWith("Faltan subtítulos") && i >= 0 && i < done.length()) { String why = check(original(i), done.getString(i)); if (why == null) continue; f.put("why", why); }
                keep.put(f);
            }
            state.put("flags", keep); state.put("titles", 2); save();
        } catch (Exception e) { Diag.log("Títulos del libro", e); }
    }

    // ---- Polishing pages already translated (no Hebrew, no new translation) -------------------------------------------
    synchronized void queuePolish(List<Integer> pages) throws Exception { JSONArray q = new JSONArray(); for (int p : new java.util.TreeSet<>(pages)) q.put(p); state.put("polish", q); state.put("polishTotal", q.length()); save(); }
    private synchronized void addPolish(int page) throws Exception { JSONArray q = state.optJSONArray("polish"); if (q == null) { q = new JSONArray(); state.put("polish", q); } if (q.length() == 0) state.put("polishTotal", 0); q.put(page); state.put("polishTotal", Math.max(q.length(), state.optInt("polishTotal") + 1)); }
    private synchronized int[] nextPolish(boolean single) {
        JSONArray q = state.optJSONArray("polish"), done = state.optJSONArray("done"); if (q == null) return new int[0];
        java.util.List<Integer> out = new java.util.ArrayList<>(); int n = 0;
        for (int k = 0; k < q.length(); k++) {
            int len = done.optString(q.optInt(k) - 1).length();
            if (!out.isEmpty() && (single || n + len > HAND)) break;
            out.add(q.optInt(k)); n += len;
        }
        int[] r = new int[out.size()]; for (int k = 0; k < r.length; k++) r[k] = out.get(k); return r;
    }
    static int percentPolished(int left, int total) { return total < left || total <= 0 ? 0 : 100 * (total - left) / total; }
    private void polishQueue(Context c, String key, String rules, YouTubeEngine.Status status) throws Exception {
        JSONArray done = state.getJSONArray("done");
        boolean[] single = {false};
        next: for (int[] take = nextPolish(single[0]); take.length > 0 && !trialWaiting(); take = nextPolish(single[0])) {
            int left = state.getJSONArray("polish").length();
            String where = (take.length == 1 ? "página " + take[0] : "páginas " + take[0] + " a " + take[take.length - 1]) + " (faltan " + left + ")"
                    + " (" + percentPolished(left, state.optInt("polishTotal")) + "%)";
            String[] was = new String[take.length], now = new String[take.length], he = new String[take.length];
            for (int k = 0; k < take.length; k++) { was[k] = now[k] = done.optString(take[k] - 1); he[k] = original(take[k] - 1); }
            for (int wait = 0; ; wait++) {
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Traducción pausada.");
                try { lastHand(c, key, now, he, take[0] < 2 ? "" : last(done.optString(take[0] - 2)), "", rules, instructions(c), false, status, where, null, false); break; }
                catch (java.io.InterruptedIOException e) { throw e; }
                catch (EditorialProtocol.IncompleteException e) { Diag.note("Pulido " + where + ": " + e.getMessage()); break; } // these pages stay as they are
                catch (IOException e) {
                    if (!busy(e)) throw e;
                    restIfFull(c, String.valueOf(e.getMessage()), wait, where);
                    pauseOrTomorrow(String.valueOf(e.getMessage()), wait, status, where);
                    if (take.length > 1 && !limited(String.valueOf(e.getMessage()))) { single[0] = true; continue next; } // a shorter request gets through more easily
                    for (int k = 0; k < take.length; k++) now[k] = was[k];
                }
            }
            answered(c);
            synchronized (this) {
                for (int k = 0; k < take.length; k++) {
                    int i = take[k] - 1;
                    // Corrected by hand in the meantime: his correction stays.
                    if (now[k].equals(was[k]) || !done.optString(i).equals(was[k])) continue;
                    String page = finish(c, i, now[k]); if (page.isEmpty()) continue;
                    keepPrevious(i, was[k]); done.put(i, page); markHow(i, "Pulida");
                }
                JSONArray q = state.getJSONArray("polish"); for (int k = 0; k < take.length && q.length() > 0; k++) q.remove(0);
            }
            save();
        }
    }
    /** The version a page had stays, to compare old and new side by side. */
    private void keepPrevious(int i, String old) throws Exception {
        JSONObject pv = state.optJSONObject("previous"); if (pv == null) { pv = new JSONObject(); state.put("previous", pv); }
        pv.put(String.valueOf(i), old);
    }
    /** Gemini has no room: waits a minute, or after 15 tries on its limit stops until the free quota is back. */
    private static void pauseOrTomorrow(String m, int wait, YouTubeEngine.Status status, String where) throws IOException {
        Diag.note("Reintento en " + where + ": " + m);
        if (wait >= 14 || m.startsWith(GeminiWriter.DAILY)) {
            if (!(m.contains("Límite") || m.contains("429") || m.contains("cuota"))) throw new IOException(m);
            boolean router = GeminiWriter.ROUTER.get() != null;
            long until = router ? nextUtcDay() : nextGeminiDay();
            throw new WakeUp.Tomorrow(until, "Se acabó " + (router ? GeminiWriter.routerName(GeminiWriter.ROUTER_MODEL.get()) : "Gemini") + " gratis por hoy · sigo solo a las "
                    + new java.text.SimpleDateFormat("H:mm", java.util.Locale.US).format(new java.util.Date(until)) + " · " + where);
        }
        for (int s = 60; s > 0; s--) {
            status.set(GeminiWriter.reason(m, engineName()) + " · sigo en " + s + " s · " + where);
            try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Traducción pausada."); }
        }
    }
    /**
     * What comes right after writing a block: the ideas of the Hebrew that did not make it are put back, and in the way of the two
     * hands every paragraph is written again. No room in Gemini now: the page is kept and polished later by itself.
     */
    private boolean polishNew(Context c, String key, String way, String[] pages, String[] source, String before, String rules, YouTubeEngine.Status status, String where) throws java.io.InterruptedIOException {
        doubts.clear(); boolean hands = BookWays.HANDS.equals(way), ok = true;
        java.util.Map<Integer, java.util.List<Judge.Lost>> lost = lostIdeas(key, pages, source, null, status, where);
        if (hands || !lost.isEmpty()) {
            String[] now = pages.clone();
            try { lastHand(c, key, now, source, before, "", rules, instructions(c), false, status, where, lost, !hands); System.arraycopy(now, 0, pages, 0, pages.length); }
            catch (java.io.InterruptedIOException e) { throw e; }
            catch (Exception e) { Diag.note("Sin pulir " + where + ": " + e.getMessage()); ok = !hands; }
        }
        // Still not there after asking for it: he is told which one, to look at it himself.
        if (!lost.isEmpty()) for (java.util.Map.Entry<Integer, java.util.List<Judge.Lost>> e : lostIdeas(key, pages, source, lost, status, where).entrySet())
            doubts.put(e.getKey(), "Puede faltar esta idea del hebreo: «" + e.getValue().get(0).idea + "»");
        return ok;
    }
    /** For the last block written: page of the block → what he should look at. */
    private final java.util.Map<Integer, String> doubts = new java.util.HashMap<>();
    /** Page of the block → ideas of its Hebrew that the Spanish does not say. {@code only}: just the pages and ideas that were missing before. */
    private static java.util.Map<Integer, java.util.List<Judge.Lost>> lostIdeas(String key, String[] pages, String[] source, java.util.Map<Integer, java.util.List<Judge.Lost>> only, YouTubeEngine.Status status, String where) throws java.io.InterruptedIOException {
        java.util.Map<Integer, java.util.List<Judge.Lost>> out = new java.util.TreeMap<>(); Judge judge = new Judge((text, q) -> GeminiWriter.decide(key, text, q, true), null);
        for (int k = 0; k < pages.length; k++) {
            if (only != null && !only.containsKey(k)) continue;
            status.set("Buscando si falta alguna idea del hebreo · " + where);
            try {
                java.util.List<Judge.Lost> l = judge.missing(source[k], pages[k]);
                if (only != null) { java.util.Set<String> was = new java.util.HashSet<>(); for (Judge.Lost x : only.get(k)) was.add(x.idea); l.removeIf(x -> !was.contains(x.idea)); }
                if (!l.isEmpty()) { out.put(k, l); Diag.note((only == null ? "Faltaban " : "Siguen faltando ") + l.size() + " ideas en " + where + ", hoja " + (k + 1) + ": " + l.get(0).idea); }
            } catch (java.io.InterruptedIOException e) { throw e; }
            catch (Exception e) { if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Traducción pausada."); Diag.note("Ideas de " + where + ": " + e.getMessage()); }
        }
        return out;
    }

    // ---- The way of writing this book ----------------------------------------------------------------------------------
    /** Which of the {@link BookWays} writes this book: the one he picked, or the two hands until he does. */
    synchronized String way() { String w = state.optString("way"); return java.util.Arrays.asList(BookWays.ALL).contains(w) ? w : BookWays.HANDS; }
    private static String howName(String way, boolean polished) { return BookWays.DIRECT.equals(way) ? "Directa" : BookWays.IDEAS.equals(way) ? "Por ideas" : polished ? "Pulida" : "Sin pulir"; }
    private String outlineOf = "", outline = "";
    /** Pages {@code from}… written from the Hebrew in one of the three ways. Returns the answer with its page marks and the glossary line. */
    private String write(Context c, String key, String way, int from, java.util.List<String> block, JSONObject glossary, String rules, String style, String before, YouTubeEngine.Status status, String where) throws Exception {
        String he = String.join("\n", block), terms = glossaryFor(glossary, he), mine = instructions(c), lex = lexiconFor(c, he); boolean own = !mine.trim().isEmpty();
        String[] rest = restOfClass(from, block.size());
        if (BookWays.DIRECT.equals(way)) return GeminiWriter.write(key, BookWays.direct(block, rest[0], rest[1], pairsFor(c, he, from / BLOCK, 8) + recentCorrections(c), AuthorVoice.model(voicePool(c), he, 3),
                (lex.isEmpty() ? "" : lex.replace(" => ", " = ")) + terms, rules, style, before, own), mine);
        if (BookWays.IDEAS.equals(way)) {
            String id = from + ":" + block.size() + ":" + he.hashCode();
            if (!id.equals(outlineOf)) { status.set("Sacando las ideas del hebreo · " + where); outline = GeminiWriter.write(key, BookWays.outline(block, rest[0], rest[1], (lex.isEmpty() ? "" : lex.replace(" => ", " = ")) + terms), ""); outlineOf = id; }
            String[] parts = splitGlossary(outline); status.set("Escribiendo con tu estilo · " + where);
            String text = GeminiWriter.write(key, BookWays.fromIdeas(parts[0], block.size(), recentCorrections(c), AuthorVoice.model(voicePool(c), he, 4), linkingFor(c), rules, style, before), mine);
            return splitGlossary(text)[0] + "\n" + MARK + parts[1];
        }
        return GeminiWriter.write(key, BookWays.translate(block, rest[0], rest[1], styleFor(c, from / BLOCK, he), terms, rules, style, before, own), mine);
    }
    /** The rest of the class these pages belong to, in Hebrew: what comes before and what follows (at most 12 and 8 pages). */
    private String[] restOfClass(int from, int n) {
        int total = pages(), start = from, end = from + n;
        while (start > 0 && from - start < 12 && !opens(start, true)) { start--; if (opens(start, false)) break; }
        while (end < total && end - from - n < 8 && !opens(end, true)) { boolean last = opens(end, false); end++; if (last) break; }
        StringBuilder a = new StringBuilder(), b = new StringBuilder();
        for (int k = start; k < from; k++) a.append(original(k)).append("\n\n"); for (int k = from + n; k < end; k++) b.append(original(k)).append("\n\n");
        return new String[]{a.toString().trim(), b.toString().trim()};
    }
    /** A class begins on this page ({@code first}: right at its top). */
    private boolean opens(int page, boolean first) {
        int[] l = levelsOf(page); if (first) return l.length > 0 && l[0] == DocStructure.TITLE;
        for (int x : l) if (x == DocStructure.TITLE) return true; return false;
    }

    // ---- One page in three ways, for him to choose ---------------------------------------------------------------------
    /** Asks for page {@code page} (1-based) written in the three ways. The next run of the book does only that. */
    synchronized void queueTrial(int page) throws Exception {
        java.util.List<String> order = new java.util.ArrayList<>(java.util.Arrays.asList(BookWays.ALL)); java.util.Collections.shuffle(order);
        state.put("trial", new JSONObject().put("page", page).put("order", new JSONArray(order)).put("texts", new JSONObject())); save();
    }
    private synchronized JSONObject trial() { return state.optJSONObject("trial"); }
    synchronized int trialPage() { JSONObject t = trial(); return t == null ? 0 : t.optInt("page"); }
    synchronized boolean trialReady() { JSONObject t = trial(); return t != null && t.optJSONObject("texts").length() == BookWays.ALL.length; }
    synchronized boolean trialWaiting() { return trial() != null && !trialReady(); }
    /** The three texts, in the order he sees them (nothing says which is which). */
    synchronized String[] trialTexts() {
        JSONObject t = trial(); if (!trialReady()) return new String[0]; JSONArray o = t.optJSONArray("order"); String[] out = new String[o.length()];
        for (int k = 0; k < out.length; k++) out[k] = t.optJSONObject("texts").optString(o.optString(k)); return out;
    }
    synchronized void dropTrial() throws Exception { state.remove("trial"); save(); }
    /** The {@code k}-th one he saw is his: it takes the page's place and that way writes the book from now on. Returns the way. */
    synchronized String choose(int k) throws Exception {
        JSONObject t = trial(); String way = t.getJSONArray("order").getString(k), text = t.getJSONObject("texts").getString(way); int i = t.getInt("page") - 1; JSONArray done = state.getJSONArray("done");
        if (i < done.length()) {
            String was = done.optString(i); if (!was.isEmpty() && !was.equals(text)) keepPrevious(i, was);
            done.put(i, text); GeminiWriter.BEST_USED.set(t.optString("model")); markModel(i); GeminiWriter.BEST_USED.remove(); markHow(i, "La que elegiste");
            // The notice in red was about the version it had: this one is looked at on its own.
            JSONArray flags = state.getJSONArray("flags"), kept = new JSONArray(); for (int n = 0; n < flags.length(); n++) if (flags.optJSONObject(n).optInt("page") != i + 1) kept.put(flags.get(n));
            String why = check(original(i), text); if (why != null) kept.put(new JSONObject().put("page", i + 1).put("why", why)); state.put("flags", kept);
            JSONArray q = state.optJSONArray("polish"), keep = new JSONArray(); for (int n = 0; q != null && n < q.length(); n++) if (q.optInt(n) != i + 1) keep.put(q.optInt(n)); if (q != null) state.put("polish", keep);
        }
        state.put("way", way); state.remove("trial"); save(); return way;
    }
    /** Runs {@code go} until Gemini has room, or stops the job until it does. */
    private static <T> T patiently(Context c, YouTubeEngine.Status status, String where, java.util.concurrent.Callable<T> go) throws Exception {
        for (int wait = 0; ; wait++) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Traducción pausada.");
            try { T r = go.call(); answered(c); return r; }
            catch (java.io.InterruptedIOException e) { throw e; }
            catch (IOException e) { if (!busy(e)) throw e; String m = String.valueOf(e.getMessage()); restIfFull(c, m, wait, where); pauseOrTomorrow(m, wait, status, where); }
        }
    }
    private void runTrial(Context c, String key, String rules, String style, YouTubeEngine.Status status) throws Exception {
        JSONObject t = trial(), texts = t.getJSONObject("texts"); int i = t.getInt("page") - 1; JSONArray done = state.getJSONArray("done"); String[] he = {original(i)}, only = GeminiWriter.ONLY.get();
        String before = i == 0 ? "" : last(done.optString(i - 1));
        try {
            for (int n = 0; n < BookWays.ALL.length; n++) {
                String way = BookWays.ALL[n]; if (texts.has(way)) continue;
                String where = "página " + (i + 1) + ", versión " + (n + 1) + " de " + BookWays.ALL.length + " (" + 100 * n / BookWays.ALL.length + "%)";
                // The same Gemini writes the three: what he compares is the way, not the engine.
                if (!t.optString("model").isEmpty()) GeminiWriter.ONLY.set(new String[]{t.optString("model")});
                status.set("Escribiendo la " + where);
                String answer = patiently(c, status, where, () -> write(c, key, way, i, java.util.Collections.singletonList(he[0]), state.getJSONObject("glossary"), rules, style, before, status, where));
                String used = GeminiWriter.BEST_USED.get(); if (t.optString("model").isEmpty() && used != null && used.startsWith("gemini")) { synchronized (this) { t.put("model", used); } GeminiWriter.ONLY.set(new String[]{used}); }
                String[] split = splitGlossary(answer), one = GeminiWriter.pagesOf(split[0], 1), made = {(one == null ? split[0] : one[0]).trim()};
                java.util.Map<Integer, java.util.List<Judge.Lost>> lost = lostIdeas(key, made, he, null, status, where); boolean hands = BookWays.HANDS.equals(way);
                if (hands || !lost.isEmpty()) patiently(c, status, where, () -> { String[] now = made.clone(); int k = lastHand(c, key, now, he, before, "", rules, instructions(c), false, status, where, lost, !hands); made[0] = now[0]; return k; });
                String page = finish(c, i, made[0]); if (page.isEmpty()) throw new IOException("Una de las versiones quedó vacía. Inténtalo otra vez.");
                synchronized (this) { if (state.optJSONObject("trial") != t) return; texts.put(way, page); }
                save();
            }
        } finally { GeminiWriter.ONLY.set(only); }
        status.set("Las tres versiones están listas (100%)");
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
    synchronized void clearRedo() throws Exception { state.put("redo", new JSONArray()); state.put("polish", new JSONArray()); if (trialWaiting()) state.remove("trial"); save(); }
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
    /** "Volver a esta": the earlier version comes back, and the one there was takes its place (so it can be undone). */
    synchronized void swapPrevious(int i) throws Exception {
        String old = previousOf(i); if (old.isEmpty()) return;
        String now = state.getJSONArray("done").optString(i); state.getJSONArray("done").put(i, old); keepPrevious(i, now); save();
    }
    /** Another version of one paragraph, asked by him. Fails with the reason when the new one lost something. */
    static String another(Context c, String raw, String around, String hebrew) throws Exception {
        int here = around.indexOf(raw.trim()); String before = here > 0 ? last(around.substring(0, here)) : "";
        String key = GeminiWriter.key(c); if (key.isEmpty()) throw new IOException("Pon tu clave de Gemini en Ajustes.");
        AuthorVoice.Spot s = new AuthorVoice.Spot(); s.text = ParaFormat.of(raw).text.trim(); String mark = raw.trim().substring(0, raw.trim().length() - s.text.length());
        s.why = "al autor no le gustó cómo suena; escribe otra versión que se note distinta y mejor"; s.told = true; Judge judge = new Judge((text, q) -> GeminiWriter.decide(key, text, q, false), new String[]{hebrew});
        java.util.List<AuthorVoice.Spot> one = java.util.Collections.singletonList(s); String dictionary = c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE).getString("dictionary", "");
        for (int go = 0; ; go++) {
            String answer;
            try { answer = GeminiWriter.lastHand(key, AuthorVoice.prompt(one, authorEdits(c, s.text), linkingFor(c), dictionary, recentCorrections(c), before, AuthorVoice.model(voicePool(c), s.text, 3), false, hebrew), instructions(c)); }
            catch (IOException e) { String m = String.valueOf(e.getMessage()); throw new IOException(m.startsWith(GeminiWriter.DAILY) ? "Se acabó el Gemini gratis de hoy. Vuelve a las 2:05." : busy(e) ? GeminiWriter.reason(m, "Gemini") + ". Intenta otra vez en un minuto." : m); }
            String[] pages = {s.text};
            if (AuthorVoice.place(pages, one, answer, around, judge) == 1) return mark + polish(EditorialProtocol.typography(commas(pages[0])));
            if (go >= 1) throw new IOException(s.fault == null ? "Gemini no encontró una versión distinta." : "La versión nueva no servía: " + s.fault + ".");
            if (s.fault != null) s.why = "tu versión anterior no sirvió porque " + s.fault;
        }
    }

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
    boolean finished() { return !trialWaiting() && done() >= pages() && waiting("redo") == 0 && waiting("polish") == 0; }
    /** What is left to do, in his words ("Faltan 3 páginas por pulir"), or "". */
    synchronized String pendingWork() {
        int p = waiting("polish"), r = waiting("redo");
        if (trialReady()) return "Elige entre tres versiones de la página " + trialPage(); if (trialWaiting()) return "Escribiendo tres versiones de la página " + trialPage();
        return p > 0 ? (p == 1 ? "Falta 1 página" : "Faltan " + p + " páginas") + " por pulir" : r > 0 ? (r == 1 ? "Falta 1 página" : "Faltan " + r + " páginas") + " por traducir otra vez" : "";
    }
    private int waiting(String list) { JSONArray q = state.optJSONArray(list); return q == null ? 0 : q.length(); }
    String title() { return state.optString("title"); }

    /** Translates the pages still missing. Stops cleanly when paused; what was translated stays. */
    void run(Context c, String rules, YouTubeEngine.Status status) throws Exception {
        // Books never use Flash-Lite (the smallest, it translates word for word). Pro is not in the free tier, so the
        // free Flash models translate; when they run out for the day the book waits (3:10) instead of going on worse.
        GeminiWriter.ONLY.set(GeminiWriter.BOOK_MODELS);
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
            boolean translating = !trialWaiting() && (done() < pages() || waiting("redo") > 0); // polishing alone does not need it
            if (translating && GeminiWriter.ROUTER.get() == null) { String k = GeminiWriter.key(c); if (!k.isEmpty()) buildLexicon(c, k, st); }
            runPro(c, rules, st); } finally { GeminiWriter.PHASE.remove(); GeminiWriter.ONLY.remove(); GeminiWriter.THINK_HIGH.remove(); GeminiWriter.ROUTER.remove(); GeminiWriter.ROUTER_MODEL.remove(); GeminiWriter.MIX.remove(); }
    }
    private void runPro(Context c, String rules, YouTubeEngine.Status status) throws Exception {
        String key = GeminiWriter.key(c);
        if (key.isEmpty()) throw new IOException("Para traducir, pon tu clave de Gemini en Ajustes.");
        String style = WritingStyle.get(c);
        JSONArray pages = state.getJSONArray("pages"), done = state.getJSONArray("done");
        JSONObject glossary = state.getJSONObject("glossary");
        fixTitles();
        String way = way();
        polishQueue(c, key, rules, status);
        if (trialWaiting()) { runTrial(c, key, rules, style, status); return; } // he chooses before the book goes on
        // Blocks of up to BLOCK pages in one request: Gemini sees the whole argument (not a loose sheet), and
        // the book spends a quarter of the requests. Each page still comes back on its own and is saved.
        // Pages asked again ("5, 20, 54"): one by one, with the page before as context, each replacing the old one.
        JSONArray queue = state.optJSONArray("redo");
        while (queue != null && queue.length() > 0) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Traducción pausada.");
            if (trialWaiting()) { runTrial(c, key, rules, style, status); return; }
            int i = queue.getInt(0) - 1;
            if (i < 0 || i >= done.length()) { queue.remove(0); save(); continue; }
            String where = "página " + (i + 1) + " otra vez (faltan " + queue.length() + ")";
            status.set("Retraduciendo " + where);
            String answer = null;
            for (int wait = 0; answer == null; wait++) {
                try {
                    answer = write(c, key, way, i, java.util.Collections.singletonList(original(i)), glossary, rules, style, i == 0 ? "" : last(done.getString(i - 1)), status, where); }
                catch (java.io.InterruptedIOException e) { throw e; }
                catch (IOException e) {
                    String m = String.valueOf(e.getMessage());
                    if (!busy(e)) throw e;
                    restIfFull(c, m, wait, where);
                    if ((wait >= 14 || m.startsWith(GeminiWriter.DAILY)) && (m.contains("Límite") || m.contains("429") || m.contains("cuota"))) {
                        // Today's quota is gone: stop and go on by itself when it is back (same as the rest of the book).
                        boolean mm = GeminiWriter.ROUTER.get() != null || (GeminiWriter.MIX.get() != null && m.contains("OpenRouter"));
                        long until = mm ? nextUtcDay() : nextGeminiDay();
                        String at = new java.text.SimpleDateFormat("H:mm", java.util.Locale.US).format(new java.util.Date(until));
                        throw new WakeUp.Tomorrow(until, "Se acabó " + (mm ? GeminiWriter.routerName(GeminiWriter.ROUTER_MODEL.get()) : "Gemini") + " gratis por hoy · sigo solo a las " + at + " · " + where);
                    }
                    if (wait >= 14) throw e;
                    Diag.note("Reintento en " + where + ": " + m);
                    for (int s = 60; s > 0; s--) {
                        status.set(GeminiWriter.reason(m, engineName()) + " · sigo en " + s + " s · " + where);
                        try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Traducción pausada."); }
                    }
                    status.set(engineName() + " está traduciendo… · " + where);
                }
            }
            String[] split = splitGlossary(answer);
            String[] one = GeminiWriter.pagesOf(split[0], 1);
            String[] made = {(one == null ? split[0] : one[0]).trim()};
            mergeGlossary(glossary, split[1]);
            boolean polished = polishNew(c, key, way, made, new String[]{original(i)}, i == 0 ? "" : last(done.getString(i - 1)), rules, status, where);
            String page = finish(c, i, made[0]);
            if (!page.isEmpty()) synchronized (this) {
                // The version it had stays, to compare old and new side by side.
                String old = done.optString(i);
                if (!old.isEmpty() && !old.equals(page)) keepPrevious(i, old);
                done.put(i, page); markModel(i); markHow(i, howName(way, polished)); if (!polished) addPolish(i + 1);
            }
            String problem = check(original(i), page); if (problem == null) problem = doubts.get(0);
            if (problem != null) state.getJSONArray("flags").put(new JSONObject().put("page", i + 1).put("why", problem));
            queue.remove(0); save();
        }
        while (done.length() < pages.length()) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Traducción pausada.");
            if (trialWaiting()) { runTrial(c, key, rules, style, status); return; }
            int from = done.length(), to = Math.min(pages.length(), from + BLOCK);
            String where = (to - from == 1 ? "página " + (from + 1) : "páginas " + (from + 1) + " a " + to) + " de " + pages.length() + " (" + (100 * from / pages.length()) + "%)";
            status.set("Traduciendo " + where);
            String before = from == 0 ? "" : last(done.getString(from - 1));
            java.util.List<String> block = new java.util.ArrayList<>();
            for (int k = from; k < to; k++) block.add(original(k));
            String[] result = null;
            for (int wait = 0; result == null; wait++) {
                try {
                    // On the second try (a Hebrew subtitle was left), a little freer and with another seed: the same request would give the same answer.
                    if (wait > 0) GeminiWriter.TEMP.set(0.5);
                    String answer;
                    try { answer = write(c, key, way, from, block, glossary, rules, style, before, status, where); }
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
                    if (!busy(e)) throw e;
                    restIfFull(c, m, wait, where);
                    if (wait >= 14 && !quota) throw e;
                    if (wait >= 14 || m.startsWith(GeminiWriter.DAILY)) {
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
                        status.set(GeminiWriter.reason(m, engineName()) + " · sigo en " + s + " s · " + where);
                        try { Thread.sleep(1000); } catch (InterruptedException x) { throw new java.io.InterruptedIOException("Traducción pausada."); }
                    }
                    status.set(engineName() + " está traduciendo… · " + where);
                }
            }
            String[] he = new String[result.length]; for (int k = 0; k < he.length; k++) he[k] = original(from + k);
            boolean polished = polishNew(c, key, way, result, he, before, rules, status, where);
            for (int k = 0; k < result.length; k++) {
                int i = from + k;
                String page = finish(c, i, result[k]);
                if (page.isEmpty()) throw new IOException("La página " + (i + 1) + " quedó vacía.");
                String problem = check(original(i), page); if (problem == null) problem = doubts.get(k);
                synchronized (this) {
                    if (problem != null) state.getJSONArray("flags").put(new JSONObject().put("page", i + 1).put("why", problem));
                    done.put(page);
                    markModel(i);
                    markHow(i, howName(way, polished)); if (!polished) addPolish(i + 1);
                }
            }
            save();
        }
        polishQueue(c, key, rules, status); // pages Gemini had no room to polish on the way
        if (trialWaiting()) { runTrial(c, key, rules, style, status); return; }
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
        state.put("done", keep); state.put("flags", keepFlags); state.put("polish", new JSONArray()); save();
    }

    /** The whole translation, with the pages to review marked red. */
    String body() {
        JSONArray done = state.optJSONArray("done"), flags = state.optJSONArray("flags");
        java.util.Set<Integer> red = new java.util.HashSet<>();
        for (int i = 0; i < flags.length(); i++) red.add(flags.optJSONObject(i).optInt("page"));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < done.length(); i++) {
            String page = polish(done.optString(i)); // pages from before a rule get it too
            if (red.contains(i + 1)) {
                // Titles keep their look also on a page to review (with "!! " in front they turned into plain text).
                StringBuilder r = new StringBuilder();
                for (String l : page.split("\n")) r.append(l.trim().isEmpty() || l.startsWith("#") || l.startsWith("⟦") ? l : "!! " + l).append("\n");
                page = r.toString().trim();
            }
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
        // The original comes with its titles marked: each must still be one in Spanish.
        int heads = 0, got = 0;
        for (String l : hebrew.split("\n")) if (l.trim().startsWith("#")) heads++;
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
