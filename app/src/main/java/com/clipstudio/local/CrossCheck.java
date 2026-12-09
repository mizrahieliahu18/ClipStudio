package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A second ear: compares what Gemini (or Whisper) heard with YouTube's own subtitles of the same class, line by line.
 *
 * Where they write different words, one of two things happens:
 *  - YouTube has a known term (built-in, from the dictionary) and ours has something that is not Spanish nor a term:
 *    the term goes in, since two engines heard it and only one of them got it wrong;
 *  - otherwise, if either side has a word that is not plain Spanish, it is kept as a doubt for the review screen,
 *    with both versions and the second where it was said.
 * Differences between ordinary Spanish words (a "de" or "que" more or less) are ignored: they are not where mistakes hurt.
 */
final class CrossCheck {
    private CrossCheck() { }

    static final class Word { final double t; final String text; Word(double t, String text) { this.t = t; this.text = text; } }
    static final class Doubt {
        final double t; final String ours, theirs;
        Doubt(double t, String ours, String theirs) { this.t = t; this.ours = ours; this.theirs = theirs; }
    }
    static final class Result {
        final String line; final List<Doubt> doubts; final int fixed;
        Result(String line, List<Doubt> doubts, int fixed) { this.line = line; this.doubts = doubts; this.fixed = fixed; }
    }

    static String norm(String w) {
        return FuzzyTerms.strip(w.toLowerCase(Locale.ROOT)).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /**
     * One line of ours (said from {@code start} to {@code end}) against YouTube's words. Returns the line, possibly
     * with terms put right, and the doubts found in it.
     */
    static Result line(String text, double start, double end, List<Word> theirs, String rules) {
        List<String> a = new ArrayList<>();
        for (String w : text.trim().split("\\s+")) if (!w.isEmpty()) a.add(w);
        List<String> b = new ArrayList<>();
        for (Word w : theirs) if (w.t >= start - 2.5 && w.t <= end + 2.5) b.add(w.text);
        List<Doubt> doubts = new ArrayList<>();
        if (a.isEmpty() || b.size() < 2) return new Result(text, doubts, 0);
        int n = a.size(), m = b.size();
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) for (int j = m - 1; j >= 0; j--)
            lcs[i][j] = norm(a.get(i)).equals(norm(b.get(j))) ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
        // YouTube's window is wider than the line: only differences between two matched words count, so the
        // words before and after the line in YouTube's text never show up as "missing".
        List<String> out = new ArrayList<>();
        int i = 0, j = 0, fixed = 0;
        boolean anchored = false;
        while (i < n) {
            if (j < m && norm(a.get(i)).equals(norm(b.get(j)))) { out.add(a.get(i)); i++; j++; anchored = true; continue; }
            // A run of differences: ours [i, i2), theirs [j, j2).
            int i2 = i, j2 = j;
            while (i2 < n || j2 < m) {
                if (i2 < n && j2 < m && norm(a.get(i2)).equals(norm(b.get(j2)))) break;
                if (j2 < m && (i2 >= n || lcs[i2][j2 + 1] >= lcs[i2 + 1][j2])) j2++; else i2++;
            }
            String ours = String.join(" ", a.subList(i, i2));
            boolean closed = i2 < n && j2 < m;
            String other = anchored && closed ? String.join(" ", b.subList(j, j2)) : "";
            if (!other.isEmpty() && i2 - i <= 3 && j2 - j <= 3) {
                String term = SoundAlike.known(stripPunct(other), rules);
                boolean oursForeign = foreign(ours), otherForeign = foreign(other);
                if (term != null && oursForeign && SoundAlike.known(stripPunct(ours), rules) == null) {
                    out.add(keepPunct(ours, term)); fixed++;
                    i = i2; j = j2; continue;
                }
                // Ours is not a word at all and theirs is the Spanish word it sounds like ("juvíos" / "judíos",
                // "difrasar" / "disfrazar"): theirs goes in.
                if (oursForeign && !otherForeign && i2 - i == j2 - j && close(stripPunct(ours), stripPunct(other))) {
                    out.add(keepPunct(ours, matchCase(stripPunct(ours), stripPunct(other)))); fixed++;
                    i = i2; j = j2; continue;
                }
                // Numbers are where engines slip most ("57" / "47", years, amounts): any disagreement on one is a doubt.
                boolean numbers = ours.matches(".*\\d.*") || other.matches(".*\\d.*");
                if ((oursForeign || otherForeign || numbers) && !stripPunct(ours).isEmpty()) doubts.add(new Doubt(start, stripPunct(ours), stripPunct(other)));
            }
            out.addAll(a.subList(i, i2));
            i = i2; j = j2;
        }
        return new Result(String.join(" ", out), doubts, fixed);
    }

    private static boolean close(String a, String b) {
        String x = a.replaceAll("\\s+", ""), y = b.replaceAll("\\s+", "");
        String ka = FuzzyTerms.key(x), kb = FuzzyTerms.key(y);
        int d = lev(ka, kb);
        return d <= (Math.max(ka.length(), kb.length()) >= 8 ? 2 : 1);
    }
    private static int lev(String a, String b) {
        int[] p = new int[b.length() + 1], c = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) { c[0] = i;
            for (int j = 1; j <= b.length(); j++) c[j] = Math.min(Math.min(c[j - 1] + 1, p[j] + 1), p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = p; p = c; c = t; }
        return p[b.length()];
    }
    private static String matchCase(String ours, String theirs) {
        return !ours.isEmpty() && Character.isUpperCase(ours.charAt(0)) && !theirs.isEmpty() ? Character.toUpperCase(theirs.charAt(0)) + theirs.substring(1) : theirs;
    }
    private static boolean foreign(String words) {
        for (String w : words.split("\\s+")) { String s = stripPunct(w); if (s.length() >= 4 && !SoundAlike.isSpanish(s)) return true; }
        return false;
    }
    private static String stripPunct(String s) { return s.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", ""); }
    /** The term, with the punctuation our words had around them. */
    private static String keepPunct(String ours, String term) {
        java.util.regex.Matcher lead = java.util.regex.Pattern.compile("^[^\\p{L}\\p{N}]*").matcher(ours), tail = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]*$").matcher(ours);
        String l = lead.find() ? lead.group() : "", t = tail.find() ? tail.group() : "";
        return l + term + t;
    }
}
