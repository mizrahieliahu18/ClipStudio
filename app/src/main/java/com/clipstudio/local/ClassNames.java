package com.clipstudio.local;

import java.util.*;

/**
 * The names and terms each class is likely to have, for whoever listens to it. With a poor recording a name is guessed, and
 * it is guessed right when it is expected; but a long list makes the ear hear names that nobody said. So every class gets a
 * short one: his own words, those of its subject, and the ones of every class. Plain Java.
 */
final class ClassNames {
    private ClassNames() { }
    private static String plain(String s) { return java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); }

    /**
     * @param file  each line "words that give the subject away: names", and one "siempre: names"
     * @param title of the class (counts most)
     * @param heard what was already written of it, or ""
     * @param own   the author's dictionary
     */
    static List<String> pick(String file, String title, String heard, Collection<String> own, int max) {
        String t = " " + plain(title) + " ", h = " " + plain(heard) + " ";
        List<String> always = new ArrayList<>(); List<Object[]> subjects = new ArrayList<>();
        for (String line : file.split("\\r?\\n")) {
            int i = line.indexOf(':'); if (i < 0) continue;
            List<String> names = new ArrayList<>(); for (String n : line.substring(i + 1).split(",")) if (!n.trim().isEmpty()) names.add(n.trim());
            if (line.startsWith("siempre")) { always = names; continue; }
            double score = 0;
            for (String w : line.substring(0, i).split(",")) { String k = " " + plain(w) + " "; if (t.contains(k)) score += 100; score += Math.min(12, times(h, k)); }
            // What was heard also tells the subject by the names themselves.
            for (String n : names) score += Math.min(3, times(h, " " + plain(n) + " "));
            if (score >= (h.trim().isEmpty() ? 1 : 4)) subjects.add(new Object[]{score, names});
        }
        subjects.sort((a, b) -> Double.compare((double) b[0], (double) a[0]));
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        for (String n : own) if (out.size() < max / 3) out.putIfAbsent(plain(n), n);
        // The three subjects it is most about, leaving room for the names of every class.
        int room = max - Math.min(always.size(), max / 2);
        for (int s = 0; s < Math.min(3, subjects.size()); s++) { @SuppressWarnings("unchecked") List<String> names = (List<String>) subjects.get(s)[1]; for (String n : names) if (out.size() < room) out.putIfAbsent(plain(n), n); }
        for (String n : always) if (out.size() < max) out.putIfAbsent(plain(n), n);
        return new ArrayList<>(out.values());
    }
    private static int times(String text, String word) { int n = 0; for (int i = text.indexOf(word); i >= 0; i = text.indexOf(word, i + word.length() - 1)) n++; return n; }
}
