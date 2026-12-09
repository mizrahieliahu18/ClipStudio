package com.clipstudio.local;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Learns his spellings from a Word he already polished: the words (and pairs of words) written with a capital that
 * are not Spanish, seen at least twice ("Moshé Rabenu", "Babá Kamá", "Jajamim"). They become known terms, so the
 * sound corrector brings misheard versions back to exactly his spelling.
 */
final class LearnFromWord {
    private LearnFromWord() { }

    private static volatile java.util.Set<String> common;
    /** The ~33,000 everyday Spanish words (a name like "Moshé" or "Hashem" is not one of them). */
    static void loadCommon(InputStream in) {
        if (common != null) return;
        java.util.Set<String> w = new java.util.HashSet<>(40000);
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) if (!l.isEmpty()) w.add(l);
        } catch (Exception ignored) { }
        common = w;
    }
    private static boolean everyday(String word) {
        java.util.Set<String> c = common;
        String w = FuzzyTerms.strip(word.toLowerCase(java.util.Locale.ROOT));
        return c != null ? c.contains(w) : SoundAlike.isSpanish(word);
    }

    /** The plain text of a .docx (paragraphs one per line). */
    static String text(InputStream docx) throws Exception {
        try (ZipInputStream zip = new ZipInputStream(docx)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (!e.getName().equals("word/document.xml")) continue;
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = zip.read(buf)) > 0; ) out.write(buf, 0, n);
                String xml = out.toString("UTF-8");
                xml = xml.replaceAll("</w:p>", "\n").replaceAll("<w:tab/>", " ");
                StringBuilder b = new StringBuilder();
                Matcher m = Pattern.compile("<w:t(?: [^>]*)?>([^<]*)</w:t>|\n").matcher(xml);
                while (m.find()) b.append(m.group(1) == null ? "\n" : m.group(1));
                return b.toString().replace("&amp;", "&").replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">");
            }
        }
        throw new java.io.IOException("No parece un archivo de Word (.docx).");
    }

    private static final Pattern WORD = Pattern.compile("\\p{Lu}[\\p{L}\\p{M}'’]+");

    /** His terms, most used first. */
    static List<String> terms(String text) {
        Map<String, Integer> count = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            Matcher m = WORD.matcher(line);
            List<int[]> spans = new ArrayList<>();
            while (m.find()) spans.add(new int[]{m.start(), m.end()});
            for (int i = 0; i < spans.size(); i++) {
                String w = line.substring(spans.get(i)[0], spans.get(i)[1]);
                boolean foreign = w.length() >= 4 && !everyday(w);
                // Two capitalized words in a row, one of them not Spanish: a name or term of two words.
                if (i + 1 < spans.size() && line.substring(spans.get(i)[1], spans.get(i + 1)[0]).equals(" ")) {
                    String w2 = line.substring(spans.get(i + 1)[0], spans.get(i + 1)[1]);
                    if (foreign || w2.length() >= 4 && !everyday(w2)) count.merge(w + " " + w2, 1, Integer::sum);
                }
                if (foreign) count.merge(w, 1, Integer::sum);
            }
        }
        List<Map.Entry<String, Integer>> all = new ArrayList<>(count.entrySet());
        all.sort((x, y) -> y.getValue() - x.getValue());
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : all) if (e.getValue() >= 2) out.add(e.getKey());
        // A pair only stays if it is used about as much as its first word alone (a real compound, not a coincidence).
        List<String> keep = new ArrayList<>();
        for (String t : out) {
            if (!t.contains(" ")) { keep.add(t); continue; }
            Integer pair = count.get(t), first = count.get(t.substring(0, t.indexOf(' ')));
            if (first == null || pair >= first * .6) keep.add(t);
        }
        return keep;
    }

    /** Dictionary lines for the new terms ("Term=Term": nothing is replaced, the term becomes known). */
    static String merge(String dictionary, List<String> terms) {
        StringBuilder b = new StringBuilder(dictionary == null ? "" : dictionary.trim());
        String lower = "\n" + b.toString().toLowerCase(java.util.Locale.ROOT) + "\n";
        for (String t : terms) {
            String line = t + "=" + t;
            if (lower.contains("\n" + line.toLowerCase(java.util.Locale.ROOT) + "\n") || lower.contains("=" + t.toLowerCase(java.util.Locale.ROOT) + "\n")) continue;
            if (b.length() > 0) b.append('\n');
            b.append(line);
        }
        return b.toString();
    }
}
