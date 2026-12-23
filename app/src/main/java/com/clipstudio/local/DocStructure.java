package com.clipstudio.local;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * What each line of a book is: the title of a class ("# "), the Pasuk that opens it, a subtitle ("## ") or prose.
 * Known from the Word itself (styles, his own signs & + = %, bold and size) and, when the file has none of that, from
 * how his books are built: the title of a class is the short line right before its opening Pasuk with its reference
 * (45 of the 46 classes of his Netibé Or). Then the Spanish pages get the same marks, line by line, whatever the AI
 * did with them. Pure Java: no request is spent on this.
 */
final class DocStructure {
    private DocStructure() { }
    static final int PROSE = 0, TITLE = 1, SUB = 2, OPEN = 3;

    /** Hebrew without vowels. */
    static String plain(String t) { return t.replaceAll("[\\u0591-\\u05BD\\u05BF-\\u05C7\\u200b-\\u200f\\u202a-\\u202e\\ufeff]", "").trim(); }
    /** The line without its marks: "## x", "& x", "⟦c⟧ x" → "x". */
    static String bare(String line) { return ParaFormat.of(line).text.trim().replaceFirst("^(#{1,6}\\s+|[&+=%]\\s*(?=[^=\\s]))", "").trim(); }

    private static final String HE = "[\\u05D0-\\u05EA\"'׳״”“]";
    private static final Pattern HE_REF = Pattern.compile("[(\\[]\\s*(?:" + HE + "+\\s+){0,3}" + HE + "{1,5}\\s*,\\s*" + HE + "{1,5}(?:\\s*[-–]\\s*" + HE + "{1,5})?\\s*[)\\]]\\s*[.:]?$");
    private static final Pattern ES_REF = Pattern.compile("^[\"“'].{4,260}[\"”']\\s*[\\[(][^\\])]{3,40}[\\])]\\s*\\.?$");
    private static final Pattern PERASHA = Pattern.compile("^(פרשת(\\s+[\\u05D0-\\u05EA]+){1,3}|(?i:(pe|pa)rash[aá]t?)\\s+\\S.{1,24})$");

    /** A Pasuk alone on its line with its reference: how his classes open. */
    static boolean opener(String line) {
        String p = plain(bare(line));
        return p.length() >= 8 && p.length() <= 260 && (ES_REF.matcher(p).find() || (HE_REF.matcher(p).find() && p.length() <= 170 && p.split("\\s+").length <= 30));
    }
    /** "Perashá Koraj": the part of the book, over its classes. */
    static boolean perasha(String line) { return PERASHA.matcher(plain(bare(line))).matches(); }
    private static boolean shortLine(String p) {
        return p.length() >= 2 && p.length() <= 90 && p.split("\\s+").length <= 16 && p.matches("(?s).*\\p{L}.*") && !p.matches("(?s).*[.:;,…]$") && !p.matches("(?s)^[-–—•*].*");
    }

    /** What each line is; blank lines are prose. */
    static int[] levels(List<String> lines) {
        int n = lines.size(); int[] out = new int[n];
        boolean titles = false; int marks = 0;
        for (String l : lines) { String s = ParaFormat.of(l).text.trim(); if (s.startsWith("# ")) { titles = true; marks++; } else if (s.startsWith("## ")) marks++; }
        int before = -1;
        for (int i = 0; i < n; i++) {
            String raw = ParaFormat.of(lines.get(i)).text.trim();
            if (raw.isEmpty()) continue;
            int next = i + 1; while (next < n && lines.get(next).trim().isEmpty()) next++;
            String p = plain(bare(raw)), prev = before < 0 ? "" : plain(bare(lines.get(before)));
            boolean opens = next < n && opener(lines.get(next)), quoted = prev.endsWith(":") || prev.endsWith(",");
            if (raw.startsWith("# ")) out[i] = TITLE;
            else if (raw.startsWith("+ ") || (before >= 0 && out[before] == TITLE && opener(raw))) out[i] = OPEN;
            else if (opener(raw)) out[i] = PROSE;
            else if (PERASHA.matcher(p).matches()) out[i] = TITLE;
            else if (raw.startsWith("## ")) out[i] = !titles && opens ? TITLE : SUB;
            else if (next < n && !quoted && shortLine(p)) {
                if (opens && !titles) out[i] = TITLE;
                // The Word already told which lines are headings: nothing is guessed on top of it. A question alone on its line is how he
                // speaks ("מהו מדבר?"), not a subtitle: in a whole book of his, 29 of the 30 taken for one were wrong. One marked in the Word stays.
                else if (marks < 5 && p.length() <= 75 && !p.matches("(?s).*[!?\"”]$")) out[i] = SUB;
            }
            before = i;
        }
        return out;
    }
    static String mark(int level) { return level == TITLE ? "# " : level == SUB ? "## " : ""; }

    /** The levels of every page of a book (a title at the end of a page is known by the Pasuk on the next one). */
    static List<int[]> pages(List<String> pages) {
        List<String> all = new ArrayList<>(); List<Integer> count = new ArrayList<>();
        for (String p : pages) { List<String> l = lines(p); all.addAll(l); count.add(l.size()); }
        int[] lv = levels(all); List<int[]> out = new ArrayList<>(); int at = 0;
        for (int c : count) { out.add(Arrays.copyOfRange(lv, at, at + c)); at += c; }
        return out;
    }
    /** The lines of a page that have something. */
    static List<String> lines(String page) { List<String> out = new ArrayList<>(); for (String l : page.split("\n")) if (!l.trim().isEmpty()) out.add(l.trim()); return out; }

    /** The original page with its marks, as the AI gets it. */
    static String marked(String page, int[] lv) {
        List<String> l = lines(page); StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) b.append(i == 0 ? "" : "\n\n").append(i < lv.length && lv[i] == OPEN ? "+ " : i < lv.length ? mark(lv[i]) : "").append(bare(l.get(i)));
        return b.toString();
    }

    /** The Spanish page with the titles and subtitles of its original, found by position and length. */
    static String apply(String hebrew, int[] lv, String spanish) {
        List<String> he = lines(hebrew), es = lines(spanish); int n = he.size(), m = es.size();
        if (n == 0 || m == 0 || n > 400 || m > 400) return spanish;
        double[] hl = new double[n], el = new double[m]; double hs = 0, ss = 0; boolean[] head = new boolean[m], asks = new boolean[n], asked = new boolean[m];
        for (int i = 0; i < n; i++) { String b = plain(bare(he.get(i))); hs += hl[i] = b.length() + 4; asks[i] = b.endsWith("?"); }
        for (int j = 0; j < m; j++) { String b = bare(es.get(j)); ss += el[j] = b.length() + 4; asked[j] = b.endsWith("?"); head[j] = ParaFormat.of(es.get(j)).text.trim().startsWith("#") || (b.length() <= 120 && !b.matches("(?s).*[.:;,?]$")); }
        double r = ss / hs; double[][] c = new double[n + 1][m + 1]; int[][] from = new int[n + 1][m + 1];
        for (double[] x : c) Arrays.fill(x, 1e9); c[0][0] = 0;
        int[][] steps = {{1, 1}, {1, 0}, {0, 1}, {1, 2}, {2, 1}};
        for (int i = 0; i <= n; i++) for (int j = 0; j <= m; j++) {
            if (c[i][j] >= 1e9) continue;
            for (int s = 0; s < steps.length; s++) {
                int a = i + steps[s][0], b = j + steps[s][1]; if (a > n || b > m) continue;
                double cost;
                if (s == 1 || s == 2) cost = 2.2;
                else {
                    double x = 0, y = 0; boolean h = false; for (int k = i; k < a; k++) { x += hl[k]; h |= lv[k] == TITLE || lv[k] == SUB; } for (int k = j; k < b; k++) y += el[k];
                    cost = Math.abs(Math.log((y + 12) / (x * r + 12))) + (s == 0 ? 0 : h ? 2 : .7);
                    // A question is the question of the original, whatever mark the AI gave it.
                    if (s == 0 && asks[i] != asked[j]) cost += 1; if (s == 0 && h != head[j] && !(asks[i] && asked[j])) cost += 1.2;
                }
                if (c[i][j] + cost < c[a][b]) { c[a][b] = c[i][j] + cost; from[a][b] = s; }
            }
        }
        int[] level = new int[m]; Arrays.fill(level, -1);
        for (int i = n, j = m; i > 0 || j > 0; ) { int s = from[i][j]; if (s == 0) level[j - 1] = lv[i - 1]; i -= steps[s][0]; j -= steps[s][1]; }
        StringBuilder out = new StringBuilder();
        for (int j = 0; j < m; j++) {
            String line = es.get(j), b = bare(line); boolean was = ParaFormat.of(line).text.trim().startsWith("#");
            String made;
            if ((level[j] == TITLE || level[j] == SUB) && b.length() <= 160) made = mark(level[j]) + b;
            else if (level[j] == OPEN && b.length() <= 400) made = ParaFormat.mark('c', false) + b;
            else if (was && b.endsWith("?")) made = b; // the original has no question for a heading here
            else if (was) made = b.length() <= 120 && level[j] != PROSE ? "## " + b : b.length() <= 120 ? line : b;
            else made = line;
            out.append(j == 0 ? "" : "\n\n").append(made);
        }
        return out.toString();
    }

    /** A page kept from when a question alone on its line was taken for a subtitle: those become prose again, nothing else is touched. */
    static String questions(String hebrew, int[] lv, String spanish) {
        List<String> he = lines(hebrew);
        for (int i = 0; i < he.size() && i < lv.length; i++) if ((lv[i] == TITLE || lv[i] == SUB) && plain(bare(he.get(i))).endsWith("?")) return spanish; // he does have one
        return spanish.replaceAll("(?m)^#{1,6}\\s+(?=\\S.*\\?\\s*$)", "");
    }

    // ---- The Word -----------------------------------------------------------------------------------------------------
    /** The text of a .docx, one paragraph per line, its headings marked with "# ", "## " and "+ ". */
    static String word(InputStream docx) throws Exception {
        String doc = null, styles = "";
        try (ZipInputStream zip = new ZipInputStream(docx)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                boolean d = e.getName().equals("word/document.xml"), s = e.getName().equals("word/styles.xml");
                if (!d && !s) continue;
                ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] buf = new byte[8192];
                for (int k; (k = zip.read(buf)) > 0; ) o.write(buf, 0, k);
                String x = new String(o.toByteArray(), StandardCharsets.UTF_8); if (d) doc = x; else styles = x;
            }
        }
        if (doc == null) throw new IOException("No parece un archivo de Word (.docx).");
        // Style → outline level (0 = the biggest heading), whatever the language of the Word.
        Map<String, Integer> outline = new HashMap<>();
        Matcher st = Pattern.compile("<w:style [^>]*w:styleId=\"([^\"]+)\"[^>]*>(.*?)</w:style>", Pattern.DOTALL).matcher(styles);
        while (st.find()) {
            Matcher lv = Pattern.compile("<w:outlineLvl w:val=\"(\\d)\"").matcher(st.group(2)), nm = Pattern.compile("<w:name w:val=\"heading (\\d)\"", Pattern.CASE_INSENSITIVE).matcher(st.group(2));
            if (nm.find()) outline.put(st.group(1), Integer.parseInt(nm.group(1)) - 1); else if (lv.find()) outline.put(st.group(1), Integer.parseInt(lv.group(1)));
        }
        List<String> text = new ArrayList<>(); List<Integer> depth = new ArrayList<>(), size = new ArrayList<>(); List<Boolean> bold = new ArrayList<>();
        for (String p : doc.split("</w:p>")) {
            StringBuilder b = new StringBuilder(); int big = 0; boolean all = true, any = false;
            int start = Math.max(p.lastIndexOf("<w:p>"), p.lastIndexOf("<w:p ")); if (start >= 0) p = p.substring(start);
            for (String run : p.split("</w:r>")) {
                Matcher t = Pattern.compile("<w:t(?: [^>]*)?>([^<]*)</w:t>|<w:(?:tab|br)/>").matcher(run); StringBuilder x = new StringBuilder();
                while (t.find()) x.append(t.group(1) == null ? " " : t.group(1));
                if (x.toString().trim().isEmpty()) { b.append(x); continue; }
                b.append(x); any = true;
                all &= Pattern.compile("<w:bC?s?(?:/>| w:val=\"(?:1|true)\"/>)").matcher(run).find();
                Matcher z = Pattern.compile("<w:sz(?:Cs)? w:val=\"(\\d+)\"").matcher(run); while (z.find()) big = Math.max(big, Integer.parseInt(z.group(1)));
            }
            String line = b.toString().replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("\u200b", "").trim();
            Matcher ps = Pattern.compile("<w:pStyle w:val=\"([^\"]+)\"").matcher(p), ol = Pattern.compile("<w:outlineLvl w:val=\"(\\d)\"").matcher(p);
            Integer d = ol.find() ? (Integer) Integer.parseInt(ol.group(1)) : ps.find() ? outline.get(ps.group(1)) : null;
            text.add(line); depth.add(d == null || d > 8 ? -1 : d); size.add(big); bold.add(any && all);
        }
        int n = text.size(); int[] lv = new int[n];
        // 1) His own signs. 2) Heading styles: the first depth in use is the title, the rest subtitles. 3) Short bold lines, by size.
        int signs = 0, styled = 0, strong = 0; TreeSet<Integer> depths = new TreeSet<>(), sizes = new TreeSet<>();
        for (int i = 0; i < n; i++) {
            String t = text.get(i); if (t.isEmpty()) continue;
            if (t.matches("(?s)^[&%=+]\\s*[^=\\s].*") && t.length() < 300) signs++;
            boolean s = shortLine(plain(t)) || (t.length() <= 90 && t.endsWith("…"));
            if (depth.get(i) >= 0 && t.length() <= 160) { styled++; depths.add(depth.get(i)); }
            if (bold.get(i) && s) { strong++; sizes.add(size.get(i)); }
        }
        for (int i = 0; i < n; i++) {
            String t = text.get(i); if (t.isEmpty()) continue;
            if (signs >= 3) { char c = t.charAt(0); if (t.length() < 300 && !t.startsWith("==")) lv[i] = c == '&' ? TITLE : c == '+' ? OPEN : c == '%' || c == '=' ? SUB : PROSE; }
            else if (styled >= 2) { if (depth.get(i) >= 0 && t.length() <= 160) lv[i] = depths.size() > 1 && depth.get(i).equals(depths.first()) ? TITLE : SUB; }
            else if (strong >= 2 && strong < n / 2) { if (bold.get(i) && (shortLine(plain(t)) || t.endsWith("…")) && t.length() <= 90) lv[i] = sizes.size() > 1 && size.get(i).equals(sizes.last()) ? TITLE : SUB; }
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < n; i++) out.append(lv[i] == OPEN ? "+ " : mark(lv[i])).append(lv[i] == PROSE ? text.get(i) : bare(text.get(i))).append("\n");
        return out.toString();
    }
}
