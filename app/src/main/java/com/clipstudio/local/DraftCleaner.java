package com.clipstudio.local;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Last line of defence against what small local models do wrong, found by running the whole
 * pipeline on Android: invented bracket references, repeated paragraphs, several headings per
 * section and template text copied from the instructions. Pure Java so it is unit tested.
 */
final class DraftCleaner {
    private static final Pattern BRACKET = Pattern.compile("\\s*\\[([^\\]\\n]{1,60})\\]");
    private static final Pattern STAMP = Pattern.compile("\\[\\d{1,2}:\\d{2}(?::\\d{2})?\\]\\s*");

    private static String plain(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{Mn}+", "").replaceAll("[^\\p{L}\\p{N} ]+", " ").replaceAll("\\s+", " ").trim();
    }

    /**
     * @param text   what the model wrote for one section
     * @param source what was actually said in that section
     * @param seen   normalized paragraphs and sentences already in the document (updated)
     */
    static String clean(String text, String source, Set<String> seen) { return clean(text, source, seen, 1); }

    static String clean(String text, String source, Set<String> seen, int maxHeadings) {
        String src = plain(source);
        String t = STAMP.matcher(text).replaceAll("");
        // References in brackets survive only if they are really in the source.
        Matcher m = BRACKET.matcher(t);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String inside = plain(m.group(1));
            boolean real = !inside.isEmpty() && src.contains(inside) && !inside.matches("revisar");
            m.appendReplacement(b, Matcher.quoteReplacement(real || m.group(1).equals("revisar") ? m.group() : ""));
        }
        m.appendTail(b);
        t = b.toString();

        List<String> out = new ArrayList<>();
        int headings = 0;
        String lastHeading = "";
        for (String paragraph : t.split("\\n\\s*\\n")) {
            String p = paragraph.trim();
            if (p.isEmpty() || p.matches("[¡!.\\s]*\\.\\.\\.[!.\\s]*") || plain(p).isEmpty()) continue;
            if (p.startsWith("#")) {
                String title = p.replaceFirst("^#+\\s*", "").trim();
                // One short heading per section at most.
                if (headings >= maxHeadings || title.split("\\s+").length > 9 || title.isEmpty()
                        || !seen.add("h:" + plain(title)) || !lastHeading.isEmpty() && out.get(out.size() - 1).equals(lastHeading)) continue;
                headings++;
                lastHeading = "## " + title;
                out.add("## " + title);
                continue;
            }
            String key = plain(p);
            if (key.length() > 30 && !seen.add("p:" + key)) continue;
            StringBuilder kept = new StringBuilder();
            for (String sentence : p.split("(?<=[.!?…])\\s+")) {
                String k = plain(sentence);
                if (k.length() >= 25 && !seen.add("s:" + k)) continue;
                if (kept.length() > 0) kept.append(' ');
                kept.append(sentence.trim());
            }
            if (kept.length() > 0) out.add(kept.toString());
        }
        // A heading with nothing under it is dropped.
        while (!out.isEmpty() && out.get(out.size() - 1).startsWith("## ")) out.remove(out.size() - 1);
        return String.join("\n\n", out).trim();
    }

    /** Output budget: about as long as what was said, never a runaway. */
    static int limit(String source) {
        return Math.max(220, Math.min(1100, (int) (source.length() / 3.2)));
    }
}
