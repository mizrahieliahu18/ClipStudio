package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;

/**
 * A class is heard in parts. Where one part ends and the next begins nothing may be lost: both hear the same seconds, and
 * here the two texts are sewn at words both wrote. Before, only the minute of each sentence decided which part kept it, and
 * a minute off by one second could leave a sentence out of both, or cut the end of a long one. When in doubt a sentence is
 * said twice, never lost. It also finds the stretches of a part that nobody wrote. Plain Java.
 */
final class Seam {
    /** One sentence and the second it starts. */
    static class Said { final double start; final String text; Said(double s, String t) { start = s; text = t; } }
    interface Make<T> { T line(double start, String text); }

    private static final class Word { final String is; final int line, at; final double time; Word(String w, int l, int a, double t) { is = w; line = l; at = a; time = t; } }

    /** Lower case, without accents, vowels doubled or signs: "Yaakov," and "yaacov" are not the same word, "Rashí." and "Rashi" are. */
    private static String plain(String w) {
        return java.text.Normalizer.normalize(w.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("[^\\p{L}\\p{N}]+", "");
    }
    private static String[] split(String t) { return t.trim().split("\\s+"); }
    private static <T extends Said> List<Word> words(List<T> lines, int from, int to) {
        List<Word> out = new ArrayList<>();
        for (int i = from; i < to; i++) {
            String[] w = split(lines.get(i).text);
            double start = lines.get(i).start, each = i + 1 < lines.size() ? Math.min(.6, Math.max(0, lines.get(i + 1).start - start) / w.length) : .4;
            for (int k = 0; k < w.length; k++) { String p = plain(w[k]); if (!p.isEmpty()) out.add(new Word(p, i, k, start + k * each)); }
        }
        return out;
    }
    private static String rest(String text, int from, int to) { String[] w = split(text); return String.join(" ", java.util.Arrays.copyOfRange(w, Math.max(0, from), Math.min(w.length, to))); }

    /**
     * @param before what was heard up to here, to {@code overlap} seconds after the border
     * @param after the next part, from {@code overlap} seconds before the border
     * @return both, with what the two heard written once.
     */
    static <T extends Said> List<T> join(List<T> before, List<T> after, double border, double overlap, Make<T> make) {
        if (before.isEmpty()) return new ArrayList<>(after);
        if (after.isEmpty()) return new ArrayList<>(before);
        // The minutes Gemini writes may be some seconds off, and a line may start well before the border.
        double slack = overlap + 12;
        int from = before.size(), to = 0;
        while (from > 0 && before.get(from - 1).start >= border - slack) from--;
        if (from > 0) from--;
        while (to < after.size() && after.get(to).start <= border + slack) to++;
        List<Word> p = words(before, from, before.size()), q = words(after, 0, to);
        int n = p.size(), m = q.size();
        // Stretches both wrote with the same words, at about the same moment (small words repeat all the time: one alone
        // proves nothing). Three words in a row, or two long ones; the longer the surer.
        int[][] run = new int[n + 1][m + 1];
        double[][] sum = new double[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) for (int j = m - 1; j >= 0; j--) {
            Word x = p.get(i), y = q.get(j);
            double off = Math.abs(x.time - y.time);
            sum[i][j] = Math.max(sum[i + 1][j], sum[i][j + 1]);
            if (off > 12 || !x.is.equals(y.is)) continue;
            int k = run[i][j] = run[i + 1][j + 1] + 1;
            if (k >= 3 || k == 2 && x.is.length() > 4 && p.get(i + 1).is.length() > 4) sum[i][j] = Math.max(sum[i][j], k * k * (1 - off / 24) + sum[i + k][j + k]);
        }
        List<int[]> pairs = new ArrayList<>(); // where each one starts, and its length
        for (int i = 0, j = 0; i < n && j < m; ) {
            if (sum[i][j] == sum[i + 1][j]) i++; else if (sum[i][j] == sum[i][j + 1]) j++;
            else { int k = run[i][j]; pairs.add(new int[]{i, j, k}); i += k; j += k; }
        }
        int bestI = -1, bestJ = -1, bestKept = -1; boolean bestClean = false;
        for (int[] pair : pairs) for (int k = 0; k < pair[2]; k++) {
            // Sewn before this word: the first part up to it, the second from it on. The seam that keeps more words wins
            // (one of the two may have skipped a sentence); then one that falls between two sentences.
            int i = pair[0] + k, j = pair[1] + k, kept = i + (m - j);
            boolean clean = p.get(i).at == 0 && q.get(j).at == 0;
            if (kept > bestKept || kept == bestKept && clean && !bestClean) { bestI = i; bestJ = j; bestKept = kept; bestClean = clean; }
        }
        List<T> out = new ArrayList<>();
        if (bestI < 0) { out.addAll(before); out.addAll(after); } // nothing in common: all of both
        else {
            Word a = p.get(bestI), b = q.get(bestJ);
            out.addAll(before.subList(0, a.line));
            T left = before.get(a.line), right = after.get(b.line);
            if (a.at == 0) out.add(b.at == 0 ? right : make.line(right.start, rest(right.text, b.at, Integer.MAX_VALUE)));
            else if (b.at == 0) { out.add(make.line(left.start, rest(left.text, 0, a.at))); out.add(right); }
            else out.add(make.line(left.start, rest(left.text, 0, a.at) + " " + rest(right.text, b.at, Integer.MAX_VALUE)));
            out.addAll(after.subList(b.line + 1, after.size()));
        }
        // The minutes never go back.
        for (int i = 1; i < out.size(); i++) if (out.get(i).start < out.get(i - 1).start) out.set(i, make.line(out.get(i - 1).start, out.get(i).text));
        return out;
    }

    /** Stretches of over 15 seconds between a and b that the text can't fill, however slowly it was said. */
    static List<double[]> holes(List<? extends Said> lines, double a, double b) {
        List<double[]> out = new ArrayList<>();
        double end = a;
        for (int i = 0; i <= lines.size(); i++) {
            double next = i < lines.size() ? lines.get(i).start : b;
            if (next - end > 15) out.add(new double[]{end, next});
            if (i == lines.size()) break;
            // Said slowly (a hundred words a minute), and from there on nobody wrote anything.
            double said = next + split(lines.get(i).text).length * .6;
            end = Math.max(end, said);
        }
        return out;
    }

    /** What was heard again in a hole (with {@code overlap} seconds around it) put in its place. */
    static <T extends Said> List<T> patch(List<T> lines, List<T> more, double from, double to, double overlap, Make<T> make) {
        List<T> left = new ArrayList<>(), right = new ArrayList<>();
        for (T l : lines) (l.start < to - .01 ? left : right).add(l);
        return join(join(left, more, from, overlap, make), right, to, overlap, make);
    }
    static int count(List<? extends Said> lines) { int n = 0; for (Said l : lines) n += split(l.text).length; return n; }

    /** With music or noise the phone's ear invents ("Subtítulos realizados por…", the same words again and again): that is not put in. */
    static boolean believable(List<? extends Said> lines, double seconds) {
        java.util.Set<String> different = new java.util.HashSet<>(); int n = 0; StringBuilder all = new StringBuilder();
        for (Said l : lines) for (String w : split(l.text)) { String p = plain(w); if (p.isEmpty()) continue; n++; different.add(p); all.append(p).append(' '); }
        return n >= seconds * .7 && different.size() >= n * .4 && !all.toString().matches(".*(subtitulos (realizados|por|de la)|amara org|suscribete|gracias por ver).*");
    }

    /** Is there a voice in the stretch? Compared with how loud the class is just before (both at the same rate). */
    static boolean voice(float[] stretch, float[] near, int rate) {
        double[] here = loud(stretch, rate), ref = loud(near, rate);
        if (here.length == 0) return false;
        double[] sorted = ref.clone(); java.util.Arrays.sort(sorted);
        double level = sorted.length == 0 ? .02 : Math.max(.003, sorted[(int) (sorted.length * .8)] * .3);
        int over = 0;
        for (double x : here) if (x > level) over++;
        return over > here.length * .2;
    }
    private static double[] loud(float[] s, int rate) {
        int w = rate / 20; double[] out = new double[s.length / w];
        for (int i = 0; i < out.length; i++) { double e = 0; for (int k = i * w; k < (i + 1) * w; k++) e += s[k] * (double) s[k]; out[i] = Math.sqrt(e / w); }
        return out;
    }

    /** The middle of the quietest third of a second, in seconds: the phone's ear is cut there, never in the middle of a word. */
    static double quiet(float[] s, int rate) {
        double[] l = loud(s, rate);
        double best = Double.MAX_VALUE, at = s.length / (double) rate;
        for (int i = 0; i + 6 <= l.length; i++) {
            double e = 0; for (int k = i; k < i + 6; k++) e += l[k];
            if (e <= best) { best = e; at = (i + 3) / 20.0; } // the last one of equal ones: longer pieces
        }
        return at;
    }
}
