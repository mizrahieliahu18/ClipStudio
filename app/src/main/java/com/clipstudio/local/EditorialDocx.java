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

    private static void paragraph(StringBuilder out, String style, String text) {
        out.append("<w:p><w:pPr><w:pStyle w:val=\"").append(style)
                .append("\"/></w:pPr><w:r><w:t xml:space=\"preserve\">")
                .append(escape(text)).append("</w:t></w:r></w:p>");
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
