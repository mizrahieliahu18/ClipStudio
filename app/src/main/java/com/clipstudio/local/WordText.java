package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the AI's chat-style marks into real Word formatting: *cursiva*, **negrita** and "### Subtítulo" lines no
 * longer reach the document as symbols; « » become curly quotes “ ”; and Hebrew inside a Spanish sentence gets its own
 * right-to-left piece, so parentheses around it stay in place. Plain Java (checked by the unit tests).
 */
final class WordText {
    private WordText() { }

    /** A piece of a paragraph with one look. */
    static final class Piece {
        final String text; final boolean italic, bold, hebrew;
        Piece(String text, boolean italic, boolean bold, boolean hebrew) { this.text = text; this.italic = italic; this.bold = bold; this.hebrew = hebrew; }
    }

    /** "### 1. Saber perdonar" → "1. Saber perdonar" when the line is a heading of any level; null if it is not. */
    static String heading(String line) {
        String s = line.trim();
        if (!s.startsWith("#")) return null;
        int i = 0;
        while (i < s.length() && s.charAt(i) == '#') i++;
        if (i > 6 || i >= s.length() || s.charAt(i) != ' ') return null;
        return marksOff(s.substring(i + 1).trim());
    }

    /** Curly quotes: « » and straight " become “ ”; ‹ › become ‘ ’. */
    static String quotes(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean open = true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '«') out.append('“');
            else if (c == '»') out.append('”');
            else if (c == '‹') out.append('‘');
            else if (c == '›') out.append('’');
            else if (c == '"') {
                // Opening after a space, a bracket or at the start; closing otherwise.
                char before = i == 0 ? ' ' : text.charAt(i - 1);
                boolean opening = Character.isWhitespace(before) || "([{—–-“‘".indexOf(before) >= 0 || (open && i == 0);
                out.append(opening ? '“' : '”');
                open = !opening;
            } else out.append(c);
        }
        return out.toString();
    }

    /** Text without any * marks (for headings and titles, which have their own look). */
    static String marksOff(String text) { return text.replace("**", "").replace("*", ""); }

    /** The paragraph split into pieces: italic / bold where the marks were, Hebrew apart. */
    static List<Piece> pieces(String text) {
        List<Piece> out = new ArrayList<>();
        String t = quotes(text);
        boolean italic = false, bold = false;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '*') {
                boolean two = i + 1 < t.length() && t.charAt(i + 1) == '*';
                // A mark only counts when it has its partner later in the paragraph; a lone * is just dropped.
                String mark = two ? "**" : "*";
                boolean closing = two ? bold : italic;
                if (closing || t.indexOf(mark, i + mark.length()) > 0) {
                    flush(out, run, italic, bold);
                    if (two) bold = !bold; else italic = !italic;
                }
                if (two) i++;
                continue;
            }
            run.append(c);
        }
        flush(out, run, italic, bold);
        return out;
    }

    private static void flush(List<Piece> out, StringBuilder run, boolean italic, boolean bold) {
        if (run.length() == 0) return;
        String s = run.toString();
        run.setLength(0);
        // Hebrew words (with the spaces and maqaf between them) go in their own right-to-left piece.
        int i = 0, n = s.length();
        StringBuilder plain = new StringBuilder();
        while (i < n) {
            if (hebrew(s.charAt(i))) {
                int j = i;
                while (j < n && (hebrew(s.charAt(j)) || ((s.charAt(j) == ' ' || s.charAt(j) == '־' || s.charAt(j) == '\'' || s.charAt(j) == '"')
                        && j + 1 < n && hebrew(s.charAt(j + 1))))) j++;
                if (plain.length() > 0) { out.add(new Piece(plain.toString(), italic, bold, false)); plain.setLength(0); }
                out.add(new Piece(s.substring(i, j), italic, bold, true));
                i = j;
            } else plain.append(s.charAt(i++));
        }
        if (plain.length() > 0) out.add(new Piece(plain.toString(), italic, bold, false));
    }

    static boolean hebrew(char c) { return c >= 0x0590 && c <= 0x05FF; }
}
