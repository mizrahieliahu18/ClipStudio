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
        write(output, title, author, date, body, booklet, design, false);
    }

    static void write(OutputStream output, String title, String author, String date,
                      String body, boolean booklet, Design design, boolean editorial) throws IOException {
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
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:keepLines/><w:spacing w:before=\"640\" w:after=\"160\"/><w:jc w:val=\"center\"/><w:outlineLvl w:val=\"0\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"10253B\"/><w:sz w:val=\"38\"/></w:rPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Heading2\"><w:name w:val=\"heading 2\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:keepLines/><w:spacing w:before=\"320\" w:after=\"100\"/><w:outlineLvl w:val=\"1\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"10253B\"/><w:sz w:val=\"30\"/></w:rPr></w:style>"
                    + "</w:styles>";
            put(zip, "word/styles.xml", styles);
            StringBuilder doc = new StringBuilder(XML).append("<w:document xmlns:w=\"").append(W).append("\"><w:body>");
            // No &, + or = marks in the Word: titles and headings go plain, with their Word style.
            paragraph(doc, "Title", title, editorial || STRAIGHT.get() != null);
            if (!author.trim().isEmpty()) paragraph(doc, "Subtitle", author, editorial || STRAIGHT.get() != null);
            if (!date.trim().isEmpty()) paragraph(doc, "Subtitle", date, editorial || STRAIGHT.get() != null);
            for (String line : body.split("\\r?\\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                String h = WordText.heading(s);
                if (h != null) paragraph(doc, "Heading" + WordText.level(s), h, editorial || STRAIGHT.get() != null);
                else paragraph(doc, "Normal", s, editorial || STRAIGHT.get() != null);
            }
            doc.append("<w:sectPr><w:pgSz w:w=\"").append(booklet ? "8391" : "12240")
                    .append("\" w:h=\"").append(booklet ? "11906" : "15840")
                    .append("\"/><w:pgMar w:top=\"1080\" w:right=\"1080\" w:bottom=\"1080\" w:left=\"1080\" w:header=\"480\" w:footer=\"480\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");
            put(zip, "word/document.xml", doc.toString());
        }
    }

    /** Folleto look: color (ARGB), letter (0 Georgia, 1 Garamond, 2 Calibri), footer and optional PNG logo. */
    static class Design {
        /** Real font names, written as-is into the Word file. */
        static final String[] FONT_WORD = {"Georgia", "Garamond", "Calibri", "Times New Roman", "Arial", "Cambria", "Book Antiqua", "Palatino Linotype"};
        static final String[] PAPER_NAMES = {"A5", "Carta", "Media carta", "A4"};
        /** Twips (1/1440 in), portrait. */
        static final int[][] PAPER = {{8391, 11906}, {12240, 15840}, {7920, 12240}, {11906, 16838}};
        int color = 0xff10253b;
        int font = 0;
        /** Any font typed by hand; wins over {@link #font} when not empty. */
        String customFont = "";
        String footer = "";
        byte[] logo;
        int logoW, logoH;
        /** Logo across the text width: 0 = left, 0.5 = center, 1 = right. Size relative to 1.3 in. */
        float logoX = 0.5f, logoScale = 1f;
        /** Full-page picture behind the text on every page (frame, ornaments…). */
        byte[] background;
        String backgroundExt = "jpg";
        int paper = 0;
        boolean landscape;
        /** Margins as a fraction of the page: left/right of the width, top/bottom of the height. */
        float marginLeft = 0.107f, marginRight = 0.107f, marginTop = 0.0756f, marginBottom = 0.084f;
        /** 0 = as long as needed; otherwise the most pages the folleto may take. */
        int maxPages = 0;
        /** Text columns; 0 = automatic (two on a landscape sheet, one otherwise). */
        int columns = 0;
        int columnCount() { return columns > 0 ? Math.min(3, columns) : landscape ? 2 : 1; }
        String hex() { return String.format("%06X", color & 0xffffff); }
        String fontName() {
            if (customFont != null && !customFont.trim().isEmpty()) return customFont.trim().replaceAll("[\"<>&]", "");
            return FONT_WORD[Math.max(0, Math.min(FONT_WORD.length - 1, font))];
        }
        int pageW() { int[] p = PAPER[Math.max(0, Math.min(3, paper))]; return landscape ? p[1] : p[0]; }
        int pageH() { int[] p = PAPER[Math.max(0, Math.min(3, paper))]; return landscape ? p[0] : p[1]; }
        /** Rough words that fit on one page with these margins (11 pt body, headings included). */
        int wordsPerPage() {
            double w = pageW() * (1 - marginLeft - marginRight) / 1440.0, h = pageH() * (1 - marginTop - marginBottom) / 1440.0;
            return (int) Math.max(80, Math.round(w * h * 11.5));
        }
    }

    private static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private static void designed(OutputStream output, String title, String author, String date,
                                 String body, Design d) throws IOException {
        String color = d.hex(), font = d.fontName();
        boolean logo = d.logo != null && d.logoW > 0 && d.logoH > 0;
        boolean footer = true;
        boolean back = d.background != null && d.background.length > 0;
        int pw = d.pageW(), ph = d.pageH();
        int mL = Math.round(pw * d.marginLeft), mR = Math.round(pw * d.marginRight), mT = Math.round(ph * d.marginTop), mB = Math.round(ph * d.marginBottom);
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            put(zip, "[Content_Types].xml", XML +
                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Default Extension=\"png\" ContentType=\"image/png\"/>" +
                    "<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
                    (back ? "<Override PartName=\"/word/header1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml\"/>" : "") +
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
                    (back ? "<Relationship Id=\"rId4\" Type=\"" + R + "/header\" Target=\"header1.xml\"/>" : "") +
                    "</Relationships>");
            if (back) {
                String media = "media/background." + ("png".equals(d.backgroundExt) ? "png" : "jpg");
                zip.putNextEntry(new ZipEntry("word/" + media)); zip.write(d.background); zip.closeEntry();
                put(zip, "word/_rels/header1.xml.rels", XML +
                        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                        "<Relationship Id=\"rId1\" Type=\"" + R + "/image\" Target=\"" + media + "\"/></Relationships>");
                long cx = pw * 635L, cy = ph * 635L; // twips → EMU
                put(zip, "word/header1.xml", XML + "<w:hdr xmlns:w=\"" + W + "\" xmlns:r=\"" + R + "\""
                        + " xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">"
                        + "<w:p><w:pPr><w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/></w:pPr><w:r><w:drawing>"
                        + "<wp:anchor distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\" simplePos=\"0\" relativeHeight=\"0\" behindDoc=\"1\" locked=\"1\" layoutInCell=\"1\" allowOverlap=\"1\">"
                        + "<wp:simplePos x=\"0\" y=\"0\"/><wp:positionH relativeFrom=\"page\"><wp:posOffset>0</wp:posOffset></wp:positionH>"
                        + "<wp:positionV relativeFrom=\"page\"><wp:posOffset>0</wp:posOffset></wp:positionV>"
                        + "<wp:extent cx=\"" + cx + "\" cy=\"" + cy + "\"/><wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/><wp:wrapNone/>"
                        + "<wp:docPr id=\"2\" name=\"Fondo\"/><a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic>"
                        + "<pic:nvPicPr><pic:cNvPr id=\"2\" name=\"fondo\"/><pic:cNvPicPr/></pic:nvPicPr>"
                        + "<pic:blipFill><a:blip r:embed=\"rId1\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>"
                        + "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"" + cx + "\" cy=\"" + cy + "\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>"
                        + "</pic:pic></a:graphicData></a:graphic></wp:anchor></w:drawing></w:r></w:p></w:hdr>");
            }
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
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:keepLines/><w:pBdr><w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"2\" w:color=\"" + color + "\"/></w:pBdr><w:spacing w:before=\"560\" w:after=\"160\"/><w:jc w:val=\"center\"/><w:outlineLvl w:val=\"0\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"" + color + "\"/><w:sz w:val=\"34\"/></w:rPr></w:style>"
                    + "<w:style w:type=\"paragraph\" w:styleId=\"Heading2\"><w:name w:val=\"heading 2\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:keepLines/><w:pBdr><w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"2\" w:color=\"" + color + "\"/></w:pBdr><w:spacing w:before=\"300\" w:after=\"120\"/><w:jc w:val=\"left\"/><w:outlineLvl w:val=\"1\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"" + color + "\"/><w:sz w:val=\"26\"/></w:rPr></w:style>"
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
                float scale = Math.max(0.3f, Math.min(3f, d.logoScale));
                long w = Math.round(1188720L * scale); // 1.3 in × size
                long h = Math.round(w * (double) d.logoH / d.logoW);
                long maxH = Math.round(1005840L * scale);
                if (h > maxH) { h = maxH; w = Math.round(h * (double) d.logoW / d.logoH); }
                long textW = (long) (pw - mL - mR) * 635L;
                if (w > textW) { h = Math.round(h * (double) textW / w); w = textW; }
                // Position across the text width, as an indent from the left margin.
                long indent = Math.round(Math.max(0, textW - w) * Math.max(0f, Math.min(1f, d.logoX)) / 635.0);
                doc.append("<w:p><w:pPr><w:spacing w:after=\"160\"/><w:ind w:left=\"").append(indent).append("\"/><w:jc w:val=\"left\"/></w:pPr><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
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
            // Shared page setup; a landscape folleto puts the text in two columns under a full-width title.
            StringBuilder ps = new StringBuilder();
            if (back) ps.append("<w:headerReference w:type=\"default\" r:id=\"rId4\"/>");
            if (footer) ps.append("<w:footerReference w:type=\"default\" r:id=\"rId3\"/>");
            int footerAt = Math.max(200, Math.min(450, mB - 250));
            ps.append("<w:pgSz w:w=\"").append(pw).append("\" w:h=\"").append(ph).append("\"")
                    .append(d.landscape ? " w:orient=\"landscape\"" : "").append("/>")
                    .append("<w:pgMar w:top=\"").append(mT).append("\" w:right=\"").append(mR).append("\" w:bottom=\"").append(mB)
                    .append("\" w:left=\"").append(mL).append("\" w:header=\"0\" w:footer=\"").append(footerAt).append("\" w:gutter=\"0\"/>");
            String page = ps.toString();
            int cols = d.columnCount();
            if (cols > 1) doc.append("<w:p><w:pPr><w:spacing w:after=\"0\"/><w:sectPr>").append(page).append("</w:sectPr></w:pPr></w:p>");
            for (String line : body.split("\\r?\\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                String h = WordText.heading(s);
                if (h != null) paragraph(doc, "Heading" + WordText.level(s), h);
                else paragraph(doc, "Normal", s);
            }
            doc.append("<w:sectPr>").append(page).append(cols > 1 ? "<w:type w:val=\"continuous\"/><w:cols w:num=\"" + cols + "\" w:space=\"454\"/>" : "")
                    .append("</w:sectPr></w:body></w:document>");
            put(zip, "word/document.xml", doc.toString());
        }
    }

    private static void paragraph(StringBuilder out, String style, String text) {
        paragraph(out, style, text, STRAIGHT.get() != null);
    }

    /** Set on the saving thread when the quotes must stay straight (his translations: comillas rectas). */
    static final ThreadLocal<Boolean> STRAIGHT = new ThreadLocal<>();

    private static void paragraph(StringBuilder out, String style, String text, boolean straightQuotes) {
        // "!! " marks a part that does not fit the page limit: written in red, for the person to decide.
        // Alignment / direction chosen in the editor ("⟦c⟧ ", "⟦j,rtl⟧ "…).
        ParaFormat pf = ParaFormat.of(text);
        text = pf.text;
        boolean red = text.startsWith("!! ");
        if (red) text = text.substring(3);
        boolean rtl = pf.rtl || rtl(text);
        out.append("<w:p><w:pPr><w:pStyle w:val=\"").append(style).append("\"/>")
                .append(rtl ? "<w:bidi/>" : "").append(pf.jc() == null ? "" : "<w:jc w:val=\"" + pf.jc() + "\"/>").append("</w:pPr>");
        // The AI's *cursiva* / **negrita** marks become real formatting, « » become “ ”, Hebrew gets its own piece.
        boolean plainStyle = style.equals("Normal");
        for (WordText.Piece p : WordText.piecesWithQuotes(plainStyle ? text : WordText.marksOff(text), straightQuotes)) {
            String rPr = (p.hebrew || rtl ? "<w:rtl/>" : "") + (p.bold && plainStyle ? "<w:b/>" : "") + (p.italic && plainStyle ? "<w:i/>" : "")
                    + (red ? "<w:color w:val=\"C00000\"/>" : "");
            out.append("<w:r>").append(rPr.isEmpty() ? "" : "<w:rPr>" + rPr + "</w:rPr>")
                    .append("<w:t xml:space=\"preserve\">").append(escape(p.text)).append("</w:t></w:r>");
        }
        out.append("</w:p>");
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
