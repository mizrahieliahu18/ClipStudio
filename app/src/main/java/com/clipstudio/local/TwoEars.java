package com.clipstudio.local;

import java.util.*;

/**
 * A poor recording is misheard with full confidence: the text looks fine and says something else. Two different ears seldom
 * mishear the same thing, so where they disagree is where to listen again. This finds those places (leaving out what does not
 * matter: a filler word, an accent, "a donde" and "adonde"), and puts in what the third hearing settled. Plain Java.
 */
final class TwoEars {
    /** Words [i, i2) of the first ear, against what the other wrote there. */
    static final class Spot {
        final int i, i2; final String ours, theirs, before, after; final double from, to; final boolean name;
        /** What goes in instead of ours; null = stays. */
        String now;
        Spot(int i, int i2, String ours, String theirs, String before, String after, double from, double to, boolean name) { this.i = i; this.i2 = i2; this.ours = ours; this.theirs = theirs; this.before = before; this.after = after; this.from = from; this.to = to; this.name = name; }
    }
    /** One word of the first ear: its line and when it was said. */
    static final class Word { final String text, is; final int line; final double at; Word(String t, int l, double a) { text = t; is = plain(t); line = l; at = a; } }

    static String plain(String w) { return java.text.Normalizer.normalize(w.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("[^\\p{L}\\p{N}]+", ""); }
    /** Said while thinking, or so small that one more or less changes nothing. "No" is not here: it changes everything. */
    private static final Set<String> SMALL = new HashSet<>(Arrays.asList(("a al ante con de del desde e el ella ellos en era es esa ese eso esta este esto fue ha hay la las le les lo los me mi mas nos o para pero por porque pues que se si su sus te tu un una uno unos unas y ya "
            + "eh ah em mmm este osea sea bueno verdad entonces asi aqui ahi alli tambien como cuando muy ok okey aja hm digamos mira fijense miren ven saben entienden cierto").split(" ")));

    /** Each line's words, with the moment of each one. */
    static List<Word> words(List<? extends Seam.Said> lines, double end) {
        List<Word> out = new ArrayList<>();
        for (int l = 0; l < lines.size(); l++) {
            String[] w = lines.get(l).text.trim().split("\\s+");
            double start = lines.get(l).start, next = l + 1 < lines.size() ? lines.get(l + 1).start : end, each = Math.min(.55, Math.max(.1, (next - start) / w.length));
            for (int k = 0; k < w.length; k++) if (!w[k].isEmpty()) out.add(new Word(w[k], l, start + k * each));
        }
        return out;
    }

    /** Where the two disagree in something that matters, in order; null when the other text is not of the same audio or is no use. */
    static List<Spot> differ(List<Word> a, String other) {
        List<String> theirs = new ArrayList<>(), b = new ArrayList<>();
        for (String w : other.trim().split("\\s+")) { String p = plain(w); if (!p.isEmpty()) { theirs.add(w); b.add(p); } }
        int n = a.size(), m = b.size();
        if (n == 0 || m == 0) return null;
        int[][] same = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) for (int j = m - 1; j >= 0; j--) same[i][j] = a.get(i).is.equals(b.get(j)) ? same[i + 1][j + 1] + 1 : Math.max(same[i + 1][j], same[i][j + 1]);
        if (same[0][0] < Math.min(n, m) * .5) return null;
        List<int[]> gaps = new ArrayList<>(); // {i, i2, j, j2}, only between two agreements: the other ear heard a little more at each end
        int i = 0, j = 0; boolean begun = false;
        while (i < n && j < m) {
            if (a.get(i).is.equals(b.get(j))) { i++; j++; begun = true; continue; }
            int i2 = i, j2 = j;
            while (i2 < n && j2 < m && !a.get(i2).is.equals(b.get(j2))) { if (same[i2 + 1][j2] >= same[i2][j2 + 1]) i2++; else j2++; }
            if (i2 >= n || j2 >= m) break;
            if (begun) {
                int[] last = gaps.isEmpty() ? null : gaps.get(gaps.size() - 1);
                // Two differences with one or two words between them are one: that is a phrase heard in another way.
                if (last != null && i - last[1] <= 2 && j - last[3] <= 2) { last[1] = i2; last[3] = j2; } else gaps.add(new int[]{i, i2, j, j2});
            }
            i = i2; j = j2;
        }
        List<Spot> out = new ArrayList<>();
        for (int[] g : gaps) {
            List<String> x = new ArrayList<>(); for (int k = g[0]; k < g[1]; k++) x.add(a.get(k).is);
            if (!matters(x, b.subList(g[2], g[3]))) continue;
            StringBuilder ours = new StringBuilder(), before = new StringBuilder(), after = new StringBuilder();
            for (int k = g[0]; k < g[1]; k++) ours.append(k > g[0] ? " " : "").append(a.get(k).text);
            for (int k = Math.max(0, g[0] - 8); k < g[0]; k++) before.append(a.get(k).text).append(' ');
            for (int k = g[1]; k < Math.min(n, g[1] + 8); k++) after.append(a.get(k).text).append(' ');
            String t = String.join(" ", theirs.subList(g[2], g[3])).replaceAll("^[^\\p{L}\\p{N}¿¡\"“]+|[,;:.]+$", "");
            double from = a.get(Math.min(n - 1, g[0])).at, to = g[1] < n ? a.get(g[1]).at : from + 1;
            boolean name = false; for (String w : (ours + " " + t).split("\\s+")) { String c = w.replaceAll("[^\\p{L}\\p{N}]", ""); if (!c.isEmpty() && (Character.isDigit(c.charAt(0)) || Character.isUpperCase(c.charAt(0)) && c.length() > 3)) name = true; }
            out.add(new Spot(g[0], g[1], ours.toString(), t, before.toString().trim(), after.toString().trim(), from, Math.max(to, from + (g[3] - g[2]) * .35), name));
        }
        return out;
    }
    private static boolean matters(List<String> x, List<String> y) {
        String one = String.join("", x), two = String.join("", y);
        if (one.equals(two) || sound(one).equals(sound(two)) && x.contains("no") == y.contains("no")) return false;
        // Without meaning or negation on either side, or the same content words: nothing to listen to again.
        List<String> cx = content(x), cy = content(y);
        if (cx.isEmpty() && cy.isEmpty()) return x.contains("no") != y.contains("no") || x.contains("nunca") != y.contains("nunca");
        if (new HashSet<>(cx).equals(new HashSet<>(cy))) return false;
        // The same name written another way ("Akiva", "Akibá"): the dictionary sees to it.
        if (cx.size() == cy.size()) { boolean alike = true; for (int k = 0; k < cx.size(); k++) if (!sound(cx.get(k)).equals(sound(cy.get(k)))) { alike = false; break; } if (alike) return false; }
        // Said by one alone: a word or two is a stumble the other tidied; a phrase may be lost, or made up.
        if (x.isEmpty()) return cy.size() >= 2; if (y.isEmpty()) return x.size() >= 6;
        return true;
    }
    private static List<String> content(List<String> w) { List<String> o = new ArrayList<>(); for (String s : w) if (!SMALL.contains(s) && (s.length() > 2 || Character.isDigit(s.charAt(0)) || s.equals("no"))) o.add(s); return o; }
    private static String sound(String w) {
        return w.replace("sh", "s").replace("tz", "s").replace("ts", "s").replace("ch", "j").replace("kh", "j").replace("ph", "f").replace("qu", "k").replace("gue", "ge").replace("gui", "gi")
                .replace("v", "b").replace("w", "u").replace("z", "s").replace("y", "i").replace("ll", "i").replaceAll("c(?=[ei])", "s").replace("c", "k").replace("q", "k").replaceAll("h", "").replaceAll("(.)\\1+", "$1").replaceAll("(?<=.)s$", "");
    }

    /** What the third hearing said of one spot. {@code swapped}: "A" was the other ear's. @return false when it is still a doubt. */
    static boolean settle(Spot s, String answer, boolean swapped) {
        String x = answer == null ? "?" : answer.trim();
        if (x.matches("(?i)[AB]([^\\p{L}\\s].*)?")) { boolean ours = Character.toUpperCase(x.charAt(0)) == 'A' != swapped; s.now = ours ? null : s.theirs; return true; }
        if (!x.startsWith("=")) return false;
        String said = x.substring(1).trim().replaceAll("^[\"“«\\[]+|[\"”»\\]]+$", "").trim();
        if (said.isEmpty() || said.equals("?") || said.contains("inaudible")) return false;
        if (plain(said).equals(plain(s.ours))) { s.now = null; return true; }
        if (plain(said).equals(plain(s.theirs))) { s.now = s.theirs; return true; }
        // Something new is believed only if it is like one of the two (as long, and sharing words or sound).
        String a = sound(plain(said)); double like = Math.max(close(a, sound(plain(s.ours))), close(a, sound(plain(s.theirs))));
        if (like < .5) return false;
        s.now = said; return true;
    }
    private static double close(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        int[] p = new int[b.length() + 1]; for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) { int diag = p[0]; p[0] = i; for (int j = 1; j <= b.length(); j++) { int up = p[j]; p[j] = Math.min(Math.min(p[j], p[j - 1]) + 1, diag + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1)); diag = up; } }
        return 1 - p[b.length()] / (double) Math.max(a.length(), b.length());
    }

    /** The lines with what was settled. Punctuation and the capital of the place stay. */
    static String[] apply(List<Word> a, List<Spot> spots, int lines) {
        String[] w = new String[a.size()]; for (int k = 0; k < w.length; k++) w[k] = a.get(k).text;
        for (Spot s : spots) {
            if (s.now == null) continue;
            String now = s.now.trim();
            if (s.i2 > s.i) {
                String first = a.get(s.i).text, last = a.get(s.i2 - 1).text, tail = last.replaceAll("^.*?([,;:.?!…\"”)]*)$", "$1"), lead = first.replaceAll("^([¿¡\"“(]*).*$", "$1");
                if (!now.isEmpty() && starts(a, s.i)) now = Character.toUpperCase(now.charAt(0)) + now.substring(1);
                now = (now.startsWith(lead) ? "" : lead) + now.replaceAll("[,;:.]+$", "") + tail;
                for (int k = s.i; k < s.i2; k++) w[k] = "";
                w[s.i] = now;
            } else if (s.i > 0) w[s.i - 1] = w[s.i - 1] + " " + now; // said, and missing in the first
        }
        StringBuilder[] b = new StringBuilder[lines]; for (int k = 0; k < lines; k++) b[k] = new StringBuilder();
        for (int k = 0; k < w.length; k++) if (!w[k].isEmpty()) b[a.get(k).line].append(b[a.get(k).line].length() > 0 ? " " : "").append(w[k]);
        String[] out = new String[lines]; for (int k = 0; k < lines; k++) out[k] = b[k].toString(); return out;
    }
    private static boolean starts(List<Word> a, int i) { return Character.isUpperCase(a.get(i).text.replaceAll("^[^\\p{L}]+", "x").charAt(0)) && (i == 0 || a.get(i - 1).line != a.get(i).line || a.get(i - 1).text.matches(".*[.?!…][\"”)]*$")); }
}
