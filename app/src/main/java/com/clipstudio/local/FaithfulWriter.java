package com.clipstudio.local;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The phone's small AI only polishes short pieces of what was said (punctuation, fillers, broken phrases).
 * Every answer is checked against the source: if it invents, drops too much or loops, the cleaned source is used instead.
 * So the Word can be plainer than Gemini's, but never wrong.
 */
final class FaithfulWriter {
    private FaithfulWriter() { }

    /** Pieces of about {@code words} words, cut at the end of a sentence when possible. */
    static List<String> chunks(String text, int words) {
        List<String> out = new ArrayList<>();
        String[] parts = text.trim().split("\\s+");
        StringBuilder cur = new StringBuilder();
        int n = 0;
        for (String w : parts) {
            if (w.isEmpty()) continue;
            if (cur.length() > 0) cur.append(' ');
            cur.append(w); n++;
            boolean end = w.matches(".*[.!?…]['\"»”)]*$");
            if ((n >= words && end) || n >= words * 3 / 2) { out.add(cur.toString()); cur.setLength(0); n = 0; }
        }
        if (cur.length() > 0) {
            if (n < words / 3 && !out.isEmpty()) out.set(out.size() - 1, out.get(out.size() - 1) + " " + cur);
            else out.add(cur.toString());
        }
        return out;
    }

    private static String fold(String w) {
        String s = Normalizer.normalize(w.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return s.replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static List<String> words(String text) {
        List<String> out = new ArrayList<>();
        for (String w : text.split("\\s+")) { String f = fold(w); if (!f.isEmpty()) out.add(f); }
        return out;
    }

    /** True when the polished text is a faithful version of the source. */
    static int count(String text) { return text == null || text.trim().isEmpty() ? 0 : text.trim().split("\\s+").length; }

    static boolean faithful(String source, String polished) {
        if (polished == null) return false;
        String p = polished.trim();
        if (p.isEmpty() || p.startsWith("{") || p.contains("FUENTE")) return false;
        // Letters of another writing system that were not in the class (e.g. Arabic inside Hebrew) mean the AI drifted.
        if (foreignScript(source, p)) return false;
        List<String> src = words(source), out = words(p);
        if (out.size() < 4) return false;
        double ratio = out.size() / (double) Math.max(1, src.size());
        if (ratio < 0.45 || ratio > 1.35) return false;
        Set<String> known = new HashSet<>(src);
        Set<String> stems = new HashSet<>();
        for (String w : src) stems.add(w.length() > 5 ? w.substring(0, 5) : w);
        int content = 0, fresh = 0;
        for (String w : out) {
            if (w.length() < 5) continue;
            content++;
            if (!known.contains(w) && !stems.contains(w.substring(0, 5))) fresh++;
        }
        if (content > 0 && fresh > Math.max(2, content * 0.22)) return false;
        Map<String, Integer> grams = new HashMap<>();
        for (int i = 0; i + 4 <= out.size(); i++) {
            String g = out.get(i) + " " + out.get(i + 1) + " " + out.get(i + 2) + " " + out.get(i + 3);
            int c = grams.merge(g, 1, Integer::sum);
            if (c >= 3) return false;
        }
        return true;
    }

    private static final Pattern FILLERS_ES = Pattern.compile("(?i)(^|[\\s,])(eh+|em+|mm+|este,|o sea,|¿no\\?|¿sí\\?|¿verdad\\?|digamos,|bueno,)(?=[\\s,.]|$)");
    private static final Pattern FILLERS_EN = Pattern.compile("(?i)(^|[\\s,])(uh+|um+|erm|you know,|i mean,|okay so,)(?=[\\s,.]|$)");
    private static final Pattern NONE = Pattern.compile("(?!x)x");
    private static final Pattern NOTES = Pattern.compile("\\[(?:m[uú]sica|music|risas|laughter|aplausos|applause|silencio|silence)\\]|\\((?:m[uú]sica|music)\\)", Pattern.CASE_INSENSITIVE);

    /** Plain cleanup without AI: removes fillers, stutters and repeated phrases, fixes capitals. */
    private static Character.UnicodeScript script(int cp) {
        Character.UnicodeScript sc = Character.UnicodeScript.of(cp);
        return sc == Character.UnicodeScript.COMMON || sc == Character.UnicodeScript.INHERITED ? null : sc;
    }
    /** True when the text has letters from a writing system that the source never used. */
    static boolean foreignScript(String source, String text) {
        java.util.Set<Character.UnicodeScript> allowed = new java.util.HashSet<>();
        source.codePoints().filter(Character::isLetter).forEach(cp -> { Character.UnicodeScript s = script(cp); if (s != null) allowed.add(s); });
        allowed.add(Character.UnicodeScript.LATIN);
        return text.codePoints().filter(Character::isLetter).anyMatch(cp -> { Character.UnicodeScript s = script(cp); return s != null && !allowed.contains(s); });
    }
    /** A Hebrew class keeps only Hebrew (and Latin) letters: stray Arabic or other letters are removed. */
    static String onlyScript(String text, String language) {
        if (!"he".equals(language) || text == null) return text;
        StringBuilder b = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            Character.UnicodeScript s = Character.isLetter(cp) || Character.getType(cp) == Character.NON_SPACING_MARK ? script(cp) : null;
            if (s == null || s == Character.UnicodeScript.HEBREW || s == Character.UnicodeScript.LATIN) b.appendCodePoint(cp);
        });
        return b.toString();
    }
    static String tidy(String text, String language) {
        String s = NOTES.matcher(onlyScript(text, language)).replaceAll(" ");
        s = ("en".equals(language) ? FILLERS_EN : "he".equals(language) ? NONE : FILLERS_ES).matcher(s).replaceAll("$1");
        // stutters and repeated phrases: "que que", "lo que lo que"
        for (int k = 4; k >= 1; k--) {
            String rx = "(?iu)\\b((?:[\\p{L}\\p{N}'’]+[\\s,]+){" + (k - 1) + "}[\\p{L}\\p{N}'’]+)(?:[\\s,]+\\1\\b)+";
            s = s.replaceAll(rx, "$1");
        }
        s = s.replaceAll("\\s+([,.;:!?])", "$1").replaceAll(",\\s*,", ",").replaceAll("\\s{2,}", " ").trim();
        s = s.replaceAll("^[,.;:\\s]+", "");
        StringBuilder b = new StringBuilder(s);
        boolean cap = true;
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            if (cap && Character.isLetter(c)) { b.setCharAt(i, Character.toUpperCase(c)); cap = false; }
            else if (c == '.' || c == '!' || c == '?') cap = true;
            else if (!Character.isWhitespace(c) && c != '¿' && c != '¡' && c != '"' && c != '«') cap = false;
        }
        String r = b.toString().trim();
        if (!r.isEmpty() && !r.matches("(?s).*[.!?…»\"”]$")) r += ".";
        return r;
    }

    /** A short subtitle is usable only if it is short and talks about words that are in the source. */
    static String heading(String source, String proposal) {
        if (proposal == null) return "";
        String h = proposal.trim().replaceAll("^#+\\s*", "");
        if (h.contains("\n")) h = h.substring(0, h.indexOf('\n')).trim();
        h = h.replaceAll("^[\"«“*]+|[\"»”*.:]+$", "").trim();
        List<String> w = words(h);
        if (w.size() < 2 || w.size() > 9) return "";
        Set<String> src = new HashSet<>(words(source));
        int hits = 0;
        for (String x : w) if (x.length() >= 4 && src.contains(x)) hits++;
        return hits >= 1 ? h : "";
    }
}
