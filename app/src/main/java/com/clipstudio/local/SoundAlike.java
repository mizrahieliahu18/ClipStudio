package com.clipstudio.local;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Catches Hebrew terms that were misheard into something that is not Spanish at all ("Jutslares" → "Jutz Laaretz",
 * "Teodoro Ersel" → "Teodoro Herzl"). It compares how one, two or three words in a row sound against a list of known
 * terms (the built-in ones and the user's dictionary), allowing one or two letters of difference.
 *
 * It can only ever put in one of those known terms, so it cannot invent anything, and it never touches a real
 * Spanish word (checked against a list of 74,000 Spanish words): "cabaña", "toda" or "sábado" stay as they are.
 */
final class SoundAlike {
    private SoundAlike() { }

    private static volatile Set<String> spanish;

    /** Loads the Spanish word list once (from the app's assets, or from a stream in tests). */
    static void load(InputStream in) {
        if (spanish != null) return;
        Set<String> words = new HashSet<>(80000);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) if (!line.isEmpty()) words.add(line);
        } catch (Exception ignored) { }
        spanish = words;
    }

    /**
     * Words that are right as they are. A term well heard must never become another that sounds close: "Bet Hamikdash" came out
     * as "Bet Hamidrash", "Metzorá" as "Menorá" and "Talmid Jajam" as "Talmud Jatam" in every class.
     */
    private static volatile Set<String> right = new HashSet<>();
    /** The names of the classes ("subject: a, b, c") and the terms seen in the author's books (one per line). */
    static void loadNames(String text) {
        Set<String> all = new HashSet<>(right);
        for (String line : text.split("\\r?\\n")) words(line.substring(line.indexOf(':') + 1), all);
        right = all;
    }
    private static void words(String text, Set<String> to) { for (String w : text.split("[^\\p{L}]+")) if (w.length() >= 4) to.add(FuzzyTerms.strip(w.toLowerCase(java.util.Locale.ROOT))); }
    private static Set<String> built(String rules) {
        Set<String> all = new HashSet<>();
        for (String t : FoneticTerms.ALL) words(t, all); for (String t : FuzzyTerms.canonicals()) words(t, all); for (String t : EXTRA) words(t, all); for (String t : CaptionDictionary.extraTerms()) words(t, all);
        for (String line : (rules == null ? "" : rules).split("\\r?\\n")) { int i = line.indexOf('='); if (i > 0) words(line.substring(i + 1), all); }
        return all;
    }
    private static volatile Set<String> builtIn = new HashSet<>();
    private static boolean isRight(String word) { String w = FuzzyTerms.strip(word.toLowerCase(java.util.Locale.ROOT)); return right.contains(w) || builtIn.contains(w); }
    /** Ordinary Spanish that slipped into the list of terms: never the "term" that something sounded like. */
    private static final Set<String> NOT_TERMS = new HashSet<>(java.util.Arrays.asList("Derramaré", "Irrumpirás", "Júramelo", "Caminaré", "Clamaron", "Conócelo", "Reprensión", "Recitamos"));

    /** Known terms that are commonly misheard, beyond the built-in and dictionary ones. */
    private static final String[] EXTRA = {"Jutz Laaretz", "Herzl", "Eretz Israel", "Moray Verabotay", "Bet Hamidrash", "Kal Vajomer",
            "Gzerá Shavá", "Sheker", "Naví Sheker", "Yimaj Shemó", "Shemó", "Moshé Rabenu", "Goyim", "Jajamim", "Yeshu", "Mitzvot", "Mitzvá", "Tzadik", "Tzadikim", "Rashá", "Reshaim", "Am Israel", "Klal Israel", "Yeshivot", "Yeshivá"};

    private static final class Term { final String text, key; final int words; Term(String t, String k, int w) { text = t; key = k; words = w; } }

    private static volatile String indexedFor;
    private static volatile Map<Character, List<Term>> indexed;
    /** Terms by the first letter of their sound key (built once per dictionary). */
    private static Map<Character, List<Term>> index(String rules) {
        String r = rules == null ? "" : rules;
        Map<Character, List<Term>> m = indexed;
        if (m != null && r.equals(indexedFor)) return m;
        m = build(r); builtIn = built(r); indexed = m; indexedFor = r; return m;
    }
    /** The known term these words are (same sound), or null. */
    static String known(String words, String rules) {
        if (words == null || words.trim().isEmpty()) return null;
        String k = key(words);
        if (k.length() < 4) return null;
        List<Term> pool = index(rules).get(k.charAt(0));
        if (pool != null) for (Term t : pool) if (t.key.equals(k)) return t.text;
        return null;
    }
    private static Map<Character, List<Term>> build(String rules) {
        Set<String> all = new HashSet<>();
        for (String t : EXTRA) all.add(t);
        all.addAll(FuzzyTerms.canonicals());
        all.removeAll(NOT_TERMS);
        all.addAll(CaptionDictionary.extraTerms());
        if (rules != null) for (String line : rules.split("\\r?\\n")) {
            int i = line.indexOf('=');
            String to = (i < 1 ? "" : line.substring(i + 1)).trim();
            if (to.length() >= 4) all.add(to);
        }
        Map<Character, List<Term>> out = new HashMap<>();
        for (String t : all) {
            String k = key(t);
            if (k.length() < 5) continue;
            Term term = new Term(t, k, t.trim().split("\\s+").length);
            out.computeIfAbsent(k.charAt(0), x -> new ArrayList<>()).add(term);
            // Terms that start with H are also looked up without it.
            if (k.charAt(0) == 'j' && k.length() >= 5) out.computeIfAbsent(k.charAt(1), x -> new ArrayList<>()).add(term);
        }
        return out;
    }

    private static String key(String words) {
        StringBuilder b = new StringBuilder();
        for (String w : words.trim().split("\\s+")) b.append(FuzzyTerms.key(w));
        return b.toString();
    }

    static boolean isSpanish(String word) {
        Set<String> s = spanish;
        if (s == null) return false;
        String w = FuzzyTerms.strip(word.toLowerCase(java.util.Locale.ROOT));
        // "messías" is "mesías" with one letter doubled by mistake: still Spanish.
        return s.contains(w) || s.contains(w.replaceAll("(.)\\1", "$1"));
    }

    private static int distance(String a, String b, int max) {
        if (Math.abs(a.length() - b.length()) > max) return max + 1;
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i; int best = cur[0];
            for (int j = 1; j <= b.length(); j++) {
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                best = Math.min(best, cur[j]);
            }
            if (best > max) return max + 1;
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }

    /** Returns the text with misheard terms put right. Without the Spanish list loaded it changes nothing. */
    static String apply(String text, String rules) {
        if (spanish == null || text == null || text.isEmpty()) return text;
        Map<Character, List<Term>> terms = index(rules);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\p{L}+").matcher(text);
        List<int[]> spans = new ArrayList<>();
        while (m.find()) spans.add(new int[]{m.start(), m.end()});
        StringBuilder out = new StringBuilder();
        int copied = 0;
        for (int i = 0; i < spans.size(); ) {
            Term hit = null; int used = 0;
            // Longest window first: "Teodoro Ersel" as two words beats "Ersel" alone only if it matches better.
            for (int n = 3; n >= 1 && hit == null; n--) {
                if (i + n > spans.size()) continue;
                // Words in a row only (no punctuation between them).
                boolean joined = true;
                for (int k = i; k < i + n - 1; k++) if (!text.substring(spans.get(k)[1], spans.get(k + 1)[0]).trim().isEmpty()) joined = false;
                if (!joined) continue;
                boolean foreign = false, allLong = true, wrong = false;
                StringBuilder window = new StringBuilder();
                for (int k = i; k < i + n; k++) {
                    String w = text.substring(spans.get(k)[0], spans.get(k)[1]);
                    window.append(w).append(' ');
                    if (w.length() >= 4 && !isSpanish(w)) { foreign = true; if (!isRight(w)) wrong = true; }
                    // A short word inside the window is fine ("Mosher a Venus" → "Moshé Rabenu"); at its ends it is
                    // a neighbour being swallowed ("minián y").
                    if (w.length() < 4 && (k == i || k == i + n - 1)) allLong = false;
                }
                // At least one word has to be non-Spanish: real Spanish phrases are never "corrected".
                if (!foreign) continue;
                String wk = key(window.toString());
                if (wk.length() < 5) continue;
                List<Term> pool = terms.get(wk.charAt(0));
                if (pool == null) continue;
                // All its words are terms already well written: only another spelling of the same sound counts.
                int allowed = !wrong ? 0 : wk.length() >= 9 ? 2 : 1, best = allowed + 1, hitLen = 0;
                for (Term t : pool) {
                    // One word heard as two ("Jutz Laaretz" → "Jutslares") is fine; swallowing a short word next to the
                    // term ("minián y", "Guemara de") is not.
                    if (n > t.words && (n > t.words + 1 || !allLong)) continue;
                    if (n < t.words - 1) continue;
                    // A first H (key "j") is often not heard at all: "Ersel" for "Herzl".
                    String tk = t.key.startsWith("j") && !wk.startsWith("j") ? t.key.substring(1) : t.key;
                    if (tk.isEmpty() || tk.charAt(0) != wk.charAt(0)) continue;
                    int d = distance(wk, tk, allowed);
                    // Ties go to the term of the same length, then alphabetically: the same text always gives the
                    // same result, whatever order the terms were loaded in.
                    if (d < best || d == best && hit != null && (Math.abs(tk.length() - wk.length()) < Math.abs(hitLen - wk.length())
                            || Math.abs(tk.length() - wk.length()) == Math.abs(hitLen - wk.length()) && t.text.compareTo(hit.text) < 0)) {
                        best = d; hit = t; hitLen = tk.length(); }
                }
                if (hit != null) {
                    String original = window.toString().trim();
                    if (FuzzyTerms.strip(original).equalsIgnoreCase(FuzzyTerms.strip(hit.text))) hit = null;
                    else used = n;
                }
            }
            if (hit != null) {
                out.append(text, copied, spans.get(i)[0]).append(hit.text);
                copied = spans.get(i + used - 1)[1];
                i += used;
            } else i++;
        }
        out.append(text.substring(copied));
        return out.toString();
    }
}
