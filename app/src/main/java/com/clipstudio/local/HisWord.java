package com.clipstudio.local;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The Word of a class he corrected outside the app (Word, Google Docs, WPS), brought back: read into the app's own
 * marks and compared, paragraph by paragraph, with what the app had written. All on the phone, no request to Gemini.
 */
final class HisWord {
    private HisWord() { }

    /** A Word file as the app writes documents: one paragraph per line, "## " headings, *cursiva*, **negrita**, "!! " red. */
    static final class Doc { String title = ""; final List<String> lines = new ArrayList<>(); }

    /** What he left alone, what he corrected (was → is), what he added and what he took out. */
    static final class Diff {
        String text = ""; int same, added; final List<String[]> changed = new ArrayList<>(); final List<String> gone = new ArrayList<>();
        int all() { return same + changed.size() + added; }
        /** Hardly anything in common: another class, or another document. */
        boolean stranger() { return all() == 0 || same + changed.size() < all() * .3; }
        boolean untouched() { return changed.isEmpty() && added == 0 && gone.isEmpty(); }
    }

    private static final Pattern XML = Pattern.compile("<(/?)([A-Za-z0-9]+:[A-Za-z0-9]+)([^>]*?)(/?)>|([^<]+)");
    private static String val(String attrs) { Matcher m = Pattern.compile("w:val=\"([^\"]*)\"").matcher(attrs); return m.find() ? m.group(1) : ""; }
    private static boolean on(String attrs) { String v = val(attrs); return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("none")); }
    private static String plain(String xml) { return xml.replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&#160;", " ").replace("&amp;", "&").replace('\u00a0', ' '); }

    static Doc read(InputStream docx) throws Exception {
        String body = null, styles = "";
        try (ZipInputStream zip = new ZipInputStream(docx)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                boolean doc = e.getName().equals("word/document.xml"); if (!doc && !e.getName().equals("word/styles.xml")) continue;
                ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; for (int n; (n = zip.read(buf)) > 0; ) out.write(buf, 0, n);
                if (doc) body = out.toString("UTF-8"); else styles = out.toString("UTF-8");
            }
        }
        if (body == null) throw new java.io.IOException("No parece un archivo de Word (.docx).");
        // Each app names its styles its own way ("Ttulo2"); the real name inside is the same everywhere ("heading 2").
        Map<String, String> names = new HashMap<>();
        Matcher s = Pattern.compile("<w:style [^>]*w:styleId=\"([^\"]+)\"[^>]*>(.*?)</w:style>", Pattern.DOTALL).matcher(styles);
        while (s.find()) { Matcher n = Pattern.compile("<w:name w:val=\"([^\"]*)\"").matcher(s.group(2)); if (n.find()) names.put(s.group(1), n.group(1).toLowerCase(Locale.ROOT)); }
        Doc d = new Doc(); Matcher m = XML.matcher(body);
        List<Object[]> runs = new ArrayList<>(); String style = "", jc = ""; int skip = 0; boolean pPr = false, rPr = false, t = false, b = false, i = false, red = false;
        while (m.find()) {
            if (m.group(5) != null) { if (t && skip == 0) run(runs, plain(m.group(5)), b, i, red); continue; }
            boolean close = !m.group(1).isEmpty(), alone = !m.group(4).isEmpty(); String tag = m.group(2), at = m.group(3);
            switch (tag) {
                case "w:del": case "w:moveFrom": case "mc:Fallback": if (!alone && !pPr && !rPr) skip += close ? -1 : 1; break;
                case "w:pPr": pPr = !close && !alone; break;
                case "w:rPr": if (!pPr) rPr = !close && !alone; break;
                case "w:p": if (close) { paragraph(d, runs, names.containsKey(style) ? names.get(style) : style.toLowerCase(Locale.ROOT), jc); } runs.clear(); if (!close) { style = ""; jc = ""; pPr = false; } break;
                case "w:pStyle": style = val(at); break;
                case "w:jc": if (pPr) jc = val(at); break;
                case "w:r": if (!close) { b = i = red = false; } break;
                case "w:b": if (rPr) b = on(at); break;
                case "w:i": if (rPr) i = on(at); break;
                case "w:color": if (rPr) red = val(at).equalsIgnoreCase("C00000"); break;
                case "w:t": t = !close && !alone; break;
                case "w:tab": if (!pPr && skip == 0) run(runs, " ", b, i, red); break;
                case "w:br": case "w:cr": if (skip == 0) run(runs, "\n", b, i, red); break;
                default:
            }
        }
        return d;
    }
    private static void run(List<Object[]> runs, String text, boolean b, boolean i, boolean red) {
        Object[] last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
        // A space between two italics is part of them; Word cuts one phrase into many pieces.
        if (last != null && ((boolean) last[1] == b && (boolean) last[2] == i || text.trim().isEmpty() && !text.contains("\n"))) { last[0] = (String) last[0] + text; if (!red && !text.trim().isEmpty()) last[3] = false; }
        else runs.add(new Object[]{text, b, i, red});
    }
    private static void paragraph(Doc d, List<Object[]> runs, String style, String jc) {
        boolean title = style.equals("title") || style.equals("subtitle"), heading = style.matches("(heading|título|titulo) ?\\d");
        StringBuilder out = new StringBuilder(); int letters = 0, reds = 0;
        for (Object[] r : runs) {
            String text = (String) r[0]; int n = text.trim().length(); letters += n; if ((boolean) r[3]) reds += n;
            String mark = title || heading || n == 0 || text.contains("\n") ? "" : ((boolean) r[1] ? "**" : "") + ((boolean) r[2] ? "*" : "");
            if (mark.isEmpty()) { out.append(text); continue; }
            int from = 0, to = text.length(); while (text.charAt(from) == ' ') from++; while (text.charAt(to - 1) == ' ') to--;
            out.append(text, 0, from).append(mark).append(text, from, to).append(mark).append(text, to, text.length());
        }
        for (String part : out.toString().split("\n")) {
            String p = part.replaceAll(" {2,}", " ").trim(); if (p.isEmpty()) continue;
            if (title) { if (style.equals("title") && d.title.isEmpty()) d.title = p; continue; }
            if (heading) { d.lines.add((style.endsWith("1") ? "# " : "## ") + p); continue; }
            char align = jc.equals("center") ? 'c' : jc.equals("right") || jc.equals("end") ? 'd' : 0;
            d.lines.add(ParaFormat.mark(align, false) + (letters > 0 && reds * 2 > letters ? "!! " : "") + p);
        }
    }

    /** Only the words: marks, layout and the shape of the quotes do not count as a correction. */
    static String words(String line) {
        String s = WordText.marksOff(ParaFormat.of(line).text.trim()).replaceFirst("^!! ", "").replaceFirst("^#+ ", "");
        return s.replaceAll("[«»“”„]", "\"").replaceAll("[‘’‹›]", "'").replace("…", "...").replaceAll("\\s+", " ").trim();
    }
    private static final Pattern SPLIT = Pattern.compile("[^\\p{L}\\p{N}\\p{M}]+");
    private static Set<String> bag(String line) { Set<String> w = new HashSet<>(); for (String x : SPLIT.split(line.toLowerCase(Locale.ROOT))) if (x.length() > 2) w.add(x); return w; }
    private static int shared(Set<String> a, Set<String> b) { int n = 0; for (String x : a) if (b.contains(x)) n++; return n; }

    /** His Word against one text of the app. That text first goes through the app's own Word, so only what he changed is different. */
    static Diff compare(String app, List<String> his) throws Exception {
        List<String> original = new ArrayList<>(); for (String l : app.split("\\r?\\n")) if (!l.trim().isEmpty()) original.add(l.trim());
        ByteArrayOutputStream file = new ByteArrayOutputStream(); EditorialDocx.write(file, "T", "", "", app, false, null, true);
        List<String> was = read(new ByteArrayInputStream(file.toByteArray())).lines; boolean aligned = was.size() == original.size();
        int n = was.size(), k = his.size(); String[] w = new String[n], h = new String[k]; for (int i = 0; i < n; i++) w[i] = words(was.get(i)); for (int i = 0; i < k; i++) h[i] = words(his.get(i));
        int[] mate = new int[k]; java.util.Arrays.fill(mate, -1); boolean[] used = new boolean[n];
        Map<String, java.util.ArrayDeque<Integer>> at = new HashMap<>(); for (int i = 0; i < n; i++) at.computeIfAbsent(w[i], x -> new java.util.ArrayDeque<>()).add(i);
        for (int i = 0; i < k; i++) { java.util.ArrayDeque<Integer> q = at.get(h[i]); if (q != null && !q.isEmpty()) { mate[i] = q.poll(); used[mate[i]] = true; } }
        // The rest: the most alike first, each one of his with one of the app's.
        List<Set<String>> wb = new ArrayList<>(), hb = new ArrayList<>(); for (String x : w) wb.add(bag(x)); for (String x : h) hb.add(bag(x));
        List<double[]> alike = new ArrayList<>();
        for (int i = 0; i < k; i++) if (mate[i] < 0) for (int j = 0; j < n; j++) if (!used[j] && was.get(j).startsWith("#") == his.get(i).startsWith("#")) {
            int c = shared(hb.get(i), wb.get(j)), big = Math.max(hb.get(i).size(), wb.get(j).size()); double s = big == 0 ? 0 : c / (double) big; if (s >= .4) alike.add(new double[]{s, i, j});
        }
        alike.sort((x, y) -> Double.compare(y[0], x[0]));
        for (double[] x : alike) { int i = (int) x[1], j = (int) x[2]; if (mate[i] < 0 && !used[j]) { mate[i] = j; used[j] = true; } }
        Diff d = new Diff(); StringBuilder text = new StringBuilder();
        for (int i = 0; i < k; i++) {
            int j = mate[i]; String line = his.get(i);
            if (j < 0) d.added++;
            else if (w[j].equals(h[i])) { d.same++; if (aligned && line.equals(was.get(j))) line = original.get(j); }
            else d.changed.add(new String[]{w[j], h[i]});
            text.append(text.length() == 0 ? "" : "\n\n").append(line);
        }
        // Joined to another paragraph is not taken out.
        for (int j = 0; j < n; j++) if (!used[j]) { boolean inside = false; int size = wb.get(j).size(); for (Set<String> x : hb) if (size > 5 && shared(wb.get(j), x) >= size * .8) { inside = true; break; } if (!inside) d.gone.add(w[j]); }
        d.text = text.toString(); return d;
    }
    /** Against every version the class has: he may have corrected one from before. The closest one counts. */
    static Diff closest(List<String> texts, List<String> his) throws Exception {
        Diff best = null; Set<String> seen = new HashSet<>();
        for (String t : texts) { if (t == null || t.trim().isEmpty() || !seen.add(t)) continue; Diff d = compare(t, his); if (best == null || d.same * 2 + d.changed.size() > best.same * 2 + best.changed.size()) best = d; }
        return best;
    }

    /** The same class written again from the start: hardly a paragraph matches, but the words do. Measured with "La energía del 1 de Elul": .36 to .43 against its own versions, .20 and .22 against two other classes of Elul. */
    static boolean sameClass(String app, List<String> his) {
        Set<String> a = longWords(app), b = longWords(String.join(" ", his)); if (a.size() < 60 || b.size() < 60) return false;
        int n = shared(a, b); return n / Math.sqrt((double) a.size() * b.size()) >= .3;
    }
    private static Set<String> longWords(String t) { Set<String> w = new HashSet<>(); for (String x : bag(t)) if (x.length() > 5) w.add(x); return w; }

    /** A whole class of his next to what was said in it: how he orders it, his terms, his way of saying it. {folder, said, his}, the newest first. */
    static String model(List<String[]> classes, String folder) {
        for (String[] c : classes) {
            if (c[0].equals(folder) || c[2].trim().isEmpty()) continue;
            return "\n\nASÍ ESCRIBE EL AUTOR UNA CLASE. Es OTRA clase, terminada por él. Aprende de ella tres cosas: qué palabras usa, en qué orden pone las ideas aunque se hayan dicho en otro, y cómo las redacta. De aquí NO tomes ninguna idea, relato, ejemplo, fuente ni frase.\n"
                    + (c[1].trim().isEmpty() ? "" : "\nLO QUE SE DIJO:\n" + cut(c[1], 24000) + "\n") + "\nCÓMO LO ESCRIBIÓ ÉL:\n" + cut(c[2], 24000) + "\n\nHASTA AQUÍ LA OTRA CLASE.\n";
        }
        return "";
    }
    private static String cut(String t, int most) { t = t.trim(); if (t.length() <= most) return t; int at = t.lastIndexOf('\n', most); return t.substring(0, at > most / 2 ? at : most) + "\n[…]"; }

    /** The corrections that teach how he writes. One that mostly cuts or adds is left out: it would teach to skip ideas or to invent. */
    static List<String[]> lessons(List<String[]> changed) {
        List<String[]> out = new ArrayList<>();
        for (String[] c : changed) { double r = c[1].length() / (double) Math.max(1, c[0].length()); if (c[0].length() >= 60 && c[1].length() >= 60 && r >= .75 && r <= 1.5) out.add(c); }
        return out;
    }

    /** The words he put in place of others ("Rabí Akivá" → "Rabí Akibá"), with how many paragraphs have it. */
    static Map<String, Integer> swaps(List<String[]> changed) {
        Map<String, Integer> count = new LinkedHashMap<>();
        for (String[] c : changed) {
            String[] a = c[0].split(" "), b = c[1].split(" "); int[][] l = new int[a.length + 1][b.length + 1];
            for (int i = a.length - 1; i >= 0; i--) for (int j = b.length - 1; j >= 0; j--) l[i][j] = a[i].equals(b[j]) ? l[i + 1][j + 1] + 1 : Math.max(l[i + 1][j], l[i][j + 1]);
            Set<String> here = new HashSet<>(); int i = 0, j = 0;
            while (i < a.length && j < b.length) {
                if (a[i].equals(b[j])) { i++; j++; continue; }
                int i0 = i, j0 = j; while (i < a.length && j < b.length && !a[i].equals(b[j])) { if (l[i + 1][j] >= l[i][j + 1]) i++; else j++; }
                if (i == a.length || j == b.length) { i = a.length; j = b.length; }
                if (i > i0 && j > j0 && i - i0 <= 3 && j - j0 <= 3) {
                    String from = bare(String.join(" ", java.util.Arrays.copyOfRange(a, i0, i))), to = bare(String.join(" ", java.util.Arrays.copyOfRange(b, j0, j)));
                    if (!from.equals(to) && longest(from) >= 4 && longest(to) >= 4 && here.add(from + "\t" + to)) count.merge(from + "\t" + to, 1, Integer::sum);
                }
            }
        }
        return count;
    }
    private static String bare(String s) { return s.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}\\p{M}]+$", ""); }
    private static int longest(String s) { int n = 0; for (String x : SPLIT.split(s)) if (!x.matches(".*\\d.*")) n = Math.max(n, x.length()); return n; }

    /** Of the corrections kept, the ones on paragraphs most like this text. */
    static List<String[]> near(List<String[]> kept, String text, int n) {
        Set<String> here = bag(text); List<double[]> order = new ArrayList<>();
        for (int i = 0; i < kept.size(); i++) { Set<String> b = bag(kept.get(i)[0]); order.add(new double[]{shared(b, here) / Math.sqrt(1 + b.size()), i}); }
        order.sort((x, y) -> x[0] != y[0] ? Double.compare(y[0], x[0]) : Double.compare(y[1], x[1]));
        List<String[]> out = new ArrayList<>(); for (int i = 0; i < Math.min(n, order.size()); i++) out.add(kept.get((int) order.get(i)[1])); return out;
    }
}
