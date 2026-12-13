package com.clipstudio.local;

/**
 * How a paragraph is laid out, written as a small mark at its start so it survives plain text:
 * "⟦c⟧ " centered, "⟦d⟧ " right, "⟦j⟧ " justified, "⟦i⟧ " left, and ",rtl" for right-to-left ("⟦c,rtl⟧ ").
 * No mark = as the document normally puts it.
 */
final class ParaFormat {
    final char align; // 0 = default, 'i' left, 'c' center, 'd' right, 'j' justified
    final boolean rtl;
    final String text;

    private ParaFormat(char align, boolean rtl, String text) { this.align = align; this.rtl = rtl; this.text = text; }

    static ParaFormat of(String line) {
        String s = line == null ? "" : line;
        String lead = s.replaceFirst("^\\s+", "");
        if (!lead.startsWith("⟦")) return new ParaFormat((char) 0, false, s);
        int end = lead.indexOf('⟧');
        if (end < 0) return new ParaFormat((char) 0, false, s);
        String inside = lead.substring(1, end);
        char align = 0; boolean rtl = false;
        for (String part : inside.split(",")) {
            String p = part.trim();
            if (p.equals("rtl")) rtl = true;
            else if (p.length() == 1 && "icdj".indexOf(p.charAt(0)) >= 0) align = p.charAt(0);
        }
        return new ParaFormat(align, rtl, lead.substring(end + 1).replaceFirst("^ ", ""));
    }

    /** The mark for these settings ("" when nothing is set). */
    static String mark(char align, boolean rtl) {
        if (align == 0 && !rtl) return "";
        return "⟦" + (align == 0 ? "" : String.valueOf(align)) + (rtl ? (align == 0 ? "rtl" : ",rtl") : "") + "⟧ ";
    }

    /** Word's w:jc value, or null for the style's default. */
    String jc() {
        switch (align) { case 'i': return rtl ? "right" : "left"; case 'c': return "center"; case 'd': return rtl ? "left" : "right"; case 'j': return "both"; default: return null; }
    }
}
