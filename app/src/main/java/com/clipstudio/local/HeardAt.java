package com.clipstudio.local;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where in the class each paragraph of the Word was said. The Word is written with other words, so no phrase can be searched:
 * each paragraph is compared with about a minute of the class at a time, by the uncommon words they share, and the paragraphs
 * are placed together, because the Word follows the order of the class. No Gemini, no internet: it works on any Word already made.
 */
final class HeardAt {
    private HeardAt() { }
    private static final double WINDOW = 60;

    /** For each paragraph {from, to} in seconds, or null when nothing in the class resembles it. {@code at} are the starts of the lines. */
    static double[][] find(double[] at, String[] lines, String[] paras) { return find(at, lines, paras, false); }
    /** {@code moved}: a Word written with a plan ({@link ClassPlan}) does not follow the order of the class, so a jump costs the same however far. */
    static double[][] find(double[] at, String[] lines, String[] paras, boolean moved) {
        int n = lines.length, m = paras.length; double[][] out = new double[m][]; if (n == 0 || m == 0) return out;
        List<Set<String>> said = new ArrayList<>(); Map<String, Integer> df = new HashMap<>();
        for (String l : lines) { Set<String> s = stems(l); said.add(s); for (String w : s) df.merge(w, 1, Integer::sum); }
        int[] end = new int[n]; for (int i = 0, j = 0; i < n; i++) { while (j < n && at[j] < at[i] + WINDOW) j++; end[i] = Math.max(j, i + 1); }
        double[][] score = new double[m][n];
        for (int p = 0; p < m; p++) {
            Map<String, Double> key = new HashMap<>(); double all = 0;
            for (String w : stems(paras[p])) { Integer d = df.get(w); if (d != null) { double v = Math.log(1 + n / (double) d); v *= v; key.put(w, v); all += v; } }
            if (all == 0) continue;
            Map<String, Integer> in = new HashMap<>(); double sum = 0; int j = 0;
            for (int i = 0; i < n; i++) {
                for (; j < end[i]; j++) for (String w : said.get(j)) if (key.containsKey(w) && in.merge(w, 1, Integer::sum) == 1) sum += key.get(w);
                score[p][i] = sum / all;
                for (String w : said.get(i)) if (key.containsKey(w) && in.merge(w, -1, Integer::sum) == 0) sum -= key.get(w);
            }
        }
        // Best path: going forward is free for what the paragraphs in between take; far jumps cost, and going back costs more.
        double[][] best = new double[m][n]; int[][] from = new int[m][n];
        for (int p = 0; p < m; p++) for (int i = 0; i < n; i++) {
            if (p == 0) { best[p][i] = score[p][i] - (moved ? 0 : .0004 * (at[i] - at[0])); continue; }
            double top = -1e9; int who = 0;
            for (int k = 0; k < n; k++) { double gap = at[i] - at[k], cost = gap < 0 ? .03 + .0025 * -gap : .0005 * Math.max(0, gap - 90), v = best[p - 1][k] - (moved ? Math.min(cost, .07) : cost); if (v > top) { top = v; who = k; } }
            best[p][i] = top + score[p][i]; from[p][i] = who;
        }
        int i = 0; for (int k = 1; k < n; k++) if (best[m - 1][k] > best[m - 1][i]) i = k;
        for (int p = m - 1; p >= 0; p--) { if (score[p][i] >= .12) out[p] = tight(at, said, stems(paras[p]), df, i, end[i]); i = from[p][i]; }
        return out;
    }

    /** The window cut to where the paragraph's own words begin and end (a short paragraph does not take the whole minute). */
    private static double[] tight(double[] at, List<Set<String>> said, Set<String> mine, Map<String, Integer> df, int a, int b) {
        int first = -1, last = a, rare = Math.max(3, at.length / 40);
        for (int i = a; i < b; i++) for (String w : said.get(i)) if (mine.contains(w) && df.get(w) <= rare) { if (first < 0) first = i; last = i; break; }
        if (first < 0) first = a;
        return new double[]{at[first], last + 1 < at.length ? at[last + 1] : at[last] + 5};
    }

    static Set<String> stems(String s) {
        Set<String> out = new HashSet<>(); String t = java.text.Normalizer.normalize(s.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        for (String w : t.split("[^\\p{L}\\p{N}]+")) if (w.length() >= 4) out.add(w.length() > 5 ? w.substring(0, 5) : w);
        return out;
    }
}
