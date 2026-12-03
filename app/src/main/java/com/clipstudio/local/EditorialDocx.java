package com.clipstudio.local;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Standards-based Office Open XML, without Android or office-server dependencies. */
final class EditorialDocx {
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";

    static void write(OutputStream output, String title, String author, String date,
                      String body, boolean booklet) throws IOException {
        write(output, title, author, date, body, booklet, null);
    }

    /** With a design, the folleto gets a cover band, logo, colored headings and a footer with page numbers. */
    static void write(OutputStream output, String title, String author, String date,
                      String body, boolean booklet, Design design) throws IOException {
        if (design != null) { designed(output, title, author, date, body, design); return; }
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            put(zip, "[Content_Types].xml", XML +
                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                    "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
                    "</Types>");
            put(zip, "_rels/.rels", XML +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
            put(zip, "word/_rels/document.xml.rels", XML +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>");
            String styles = XML + "<w:styles xmlns:w=\"" + W + "\">"
                    + "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Georgia\" w:hAnsi=\"Georgia\" w:cs=\"Arial\"/><w:sz w:val=\"23\"/><w:lang w:val=\"es-MX\" w:bidi=\"he-IL\"/></w:rPr></w:rPrDefault>"
                    + "<w:pPrDefault><w:pPr><w:spacing w:after=\"140\" w:line=\"300\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                    + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:spacing w:after=\"260\"/><w:jc w:val=\"center\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"10253B\"/><w:sz w:val=\"46\"/></w:rPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Subtitle\"><w:name w:val=\"Subtitle\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:jc w:val=\"center\"/></w:pPr><w:rPr><w:i/><w:color w:val=\"926D35\"/><w:sz w:val=\"24\"/></w:rPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:keepLines/><w:spacing w:before=\"320\" w:after=\"100\"/><w:outlineLvl w:val=\"0\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"10253B\"/><w:sz w:val=\"30\"/></w:rPr></w:style>"
                    + "</w:styles>";
            put(zip, "word/styles.xml", styles);
            StringBuilder doc = new StringBuilder(XML).append("<w:document xmlns:w=\"").append(W).append("\"><w:body>");
            paragraph(doc, "Title", title);
            if (!author.trim().isEmpty()) paragraph(doc, "Subtitle", author);
            if (!date.trim().isEmpty()) paragraph(doc, "Subtitle", date);
            for (String line : body.split("\\r?\\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                if (s.startsWith("# ")) paragraph(doc, "Heading1", s.substring(2));
                else if (s.startsWith("## ")) paragraph(doc, "Heading1", s.substring(3));
                else paragraph(doc, "Normal", s);
            }
            doc.append("<w:sectPr><w:pgSz w:w=\"").append(booklet ? "8391" : "12240")
                    .append("\" w:h=\"").append(booklet ? "11906" : "15840")
                    .append("\"/><w:pgMar w:top=\"1080\" w:right=\"1080\" w:bottom=\"1080\" w:left=\"1080\" w:header=\"480\" w:footer=\"480\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");
            put(zip, "word/document.xml", doc.toString());
        }
    }

    /** Folleto look: color (ARGB), letter (0 Georgia, 1 Garamond, 2 Calibri), footer and optional PNG logo. */
    static class Design {
        static final String[] FONT_WORD = {"Georgia", "Garamond", "Calibri"};
        int color = 0xff10253b;
        int font = 0;
        String footer = "";
        byte[] logo;
        int logoW, logoH;
        String hex() { return String.format("%06X", color & 0xffffff); }
        String fontName() { return FONT_WORD[Math.max(0, Math.min(FONT_WORD.length - 1, font))]; }
    }

    private static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private static void designed(OutputStream output, String title, String author, String date,
                                 String body, Design d) throws IOException {
        String color = d.hex(), font = d.fontName();
        boolean logo = d.logo != null && d.logoW > 0 && d.logoH > 0;
        boolean footer = true;
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            put(zip, "[Content_Types].xml", XML +
                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Default Extension=\"png\" ContentType=\"image/png\"/>" +
                    "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                    "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
                    "<Override PartName=\"/word/footer1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml\"/>" +
                    "</Types>");
            put(zip, "_rels/.rels", XML +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
            put(zip, "word/_rels/document.xml.rels", XML +
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"" + R + "/styles\" Target=\"styles.xml\"/>" +
                    "<Relationship Id=\"rId3\" Type=\"" + R + "/footer\" Target=\"footer1.xml\"/>" +
                    (logo ? "<Relationship Id=\"rId2\" Type=\"" + R + "/image\" Target=\"media/logo.png\"/>" : "") +
                    "</Relationships>");
            if (logo) {
                zip.putNextEntry(new ZipEntry("word/media/logo.png")); zip.write(d.logo); zip.closeEntry();
            }
            put(zip, "word/styles.xml", XML + "<w:styles xmlns:w=\"" + W + "\">"
                    + "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"" + font + "\" w:hAnsi=\"" + font + "\" w:cs=\"Arial\"/><w:color w:val=\"262626\"/><w:sz w:val=\"21\"/><w:lang w:val=\"es-MX\" w:bidi=\"he-IL\"/></w:rPr></w:rPrDefault>"
                    + "<w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"288\" w:lineRule=\"auto\"/><w:jc w:val=\"both\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                    + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:pPr><w:widowControl/></w:pPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:spacing w:before=\"120\" w:after=\"120\" w:line=\"240\" w:lineRule=\"auto\"/><w:jc w:val=\"center\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"" + color + "\"/><w:sz w:val=\"44\"/></w:rPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Subtitle\"><w:name w:val=\"Subtitle\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:spacing w:after=\"40\"/><w:jc w:val=\"center\"/></w:pPr><w:rPr><w:i/><w:color w:val=\"6B6B6B\"/><w:sz w:val=\"20\"/></w:rPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Rule\"><w:name w:val=\"Rule\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"12\" w:space=\"1\" w:color=\"" + color + "\"/></w:pBdr><w:spacing w:after=\"280\"/><w:ind w:left=\"2200\" w:right=\"2200\"/></w:pPr><w:rPr><w:sz w:val=\"8\"/></w:rPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:keepLines/><w:pBdr><w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"2\" w:color=\"" + color + "\"/></w:pBdr><w:spacing w:before=\"300\" w:after=\"120\"/><w:jc w:val=\"left\"/><w:outlineLvl w:val=\"0\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"" + color + "\"/><w:sz w:val=\"26\"/></w:rPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Footer\"><w:name w:val=\"footer\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"0\"/></w:pPr><w:rPr><w:color w:val=\"8A8A8A\"/><w:sz w:val=\"16\"/></w:rPr></w:style>"
                    + "</w:styles>");
            StringBuilder f = new StringBuilder(XML).append("<w:ftr xmlns:w=\"").append(W).append("\"><w:p><w:pPr><w:pStyle w:val=\"Footer\"/></w:pPr>");
            if (d.footer != null && !d.footer.trim().isEmpty())
                f.append("<w:r><w:t xml:space=\"preserve\">").append(escape(d.footer.trim())).append("  ·  </w:t></w:r>");
            f.append("<w:r><w:fldChar w:fldCharType=\"begin\"/></w:r><w:r><w:instrText xml:space=\"preserve\"> PAGE </w:instrText></w:r>")
                    .append("<w:r><w:fldChar w:fldCharType=\"separate\"/></w:r><w:r><w:t>1</w:t></w:r><w:r><w:fldChar w:fldCharType=\"end\"/></w:r></w:p></w:ftr>");
            put(zip, "word/footer1.xml", f.toString());

            StringBuilder doc = new StringBuilder(XML).append("<w:document xmlns:w=\"").append(W)
                    .append("\" xmlns:r=\"").append(R)
                    .append("\" xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><w:body>");
            if (logo) {
                long w = 1188720L; // 1.3 in
                long h = Math.round(w * (double) d.logoH / d.logoW);
                if (h > 1005840L) { h = 1005840L; w = Math.round(h * (double) d.logoW / d.logoH); }
                doc.append("<w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"160\"/></w:pPr><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
                        .append("<wp:extent cx=\"").append(w).append("\" cy=\"").append(h).append("\"/><wp:docPr id=\"1\" name=\"Logo\"/>")
                        .append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic>")
                        .append("<pic:nvPicPr><pic:cNvPr id=\"1\" name=\"logo.png\"/><pic:cNvPicPr/></pic:nvPicPr>")
                        .append("<pic:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                        .append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(w).append("\" cy=\"").append(h)
                        .append("\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>");
            }
            paragraph(doc, "Title", title);
            if (!author.trim().isEmpty()) paragraph(doc, "Subtitle", author);
            if (!date.trim().isEmpty()) paragraph(doc, "Subtitle", date);
            paragraph(doc, "Rule", "");
            for (String line : body.split("\\r?\\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                if (s.startsWith("# ")) paragraph(doc, "Heading1", s.substring(2));
                else if (s.startsWith("## ")) paragraph(doc, "Heading1", s.substring(3));
                else paragraph(doc, "Normal", s);
            }
            doc.append("<w:sectPr>");
            if (footer) doc.append("<w:footerReference w:type=\"default\" r:id=\"rId3\"/>");
            doc.append("<w:pgSz w:w=\"8391\" w:h=\"11906\"/><w:pgMar w:top=\"900\" w:right=\"900\" w:bottom=\"1000\" w:left=\"900\" w:header=\"400\" w:footer=\"450\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");
            put(zip, "word/document.xml", doc.toString());
        }
    }

    private static void paragraph(StringBuilder out, String style, String text) {
        boolean rtl = rtl(text);
        out.append("<w:p><w:pPr><w:pStyle w:val=\"").append(style).append("\"/>")
                .append(rtl ? "<w:bidi/>" : "")
                .append("</w:pPr><w:r>").append(rtl ? "<w:rPr><w:rtl/></w:rPr>" : "")
                .append("<w:t xml:space=\"preserve\">")
                .append(escape(text)).append("</w:t></w:r></w:p>");
    }

    /** Hebrew paragraphs read right to left in Word. Decided by the first letter of the paragraph. */
    static boolean rtl(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 0x0590 && ch <= 0x05FF) return true;
            if (Character.isLetter(ch)) return false;
        }
        return false;
    }

    private static String escape(String text) {
        StringBuilder result = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if (cp == '&') result.append("&amp;");
            else if (cp == '<') result.append("&lt;");
            else if (cp == '>') result.append("&gt;");
            else if (cp == 9 || cp == 10 || cp == 13 || (cp >= 32 && cp <= 0xd7ff)
                    || (cp >= 0xe000 && cp <= 0xfffd) || (cp >= 0x10000 && cp <= 0x10ffff)) result.appendCodePoint(cp);
        });
        return result.toString();
    }

    private static void put(ZipOutputStream zip, String name, String value) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
