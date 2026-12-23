package com.clipstudio.local;

import java.io.*;
import java.util.*;
import java.util.zip.*;

public final class DocStructureChecks {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static String p(String style, String text) { return "<w:p>" + (style.isEmpty() ? "" : "<w:pPr><w:pStyle w:val=\"" + style + "\"/></w:pPr>") + "<w:r><w:t>" + text + "</w:t></w:r></w:p>"; }
    static InputStream docx(String body, String styles) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            z.putNextEntry(new ZipEntry("word/document.xml")); z.write(("<w:document><w:body>" + body + "</w:body></w:document>").getBytes("UTF-8")); z.closeEntry();
            z.putNextEntry(new ZipEntry("word/styles.xml")); z.write(("<w:styles>" + styles + "</w:styles>").getBytes("UTF-8")); z.closeEntry();
        }
        return new ByteArrayInputStream(o.toByteArray());
    }
    static final String LONG = "זהו מקום שבו אי אפשר לחיות כי ביום שורר חום נורא כמו תנור ובלילה קור גדול מאוד עד שאנשים קופאים שם ואין שום דבר.";
    public static void main(String[] a) throws Exception {
        // His Hebrew with no styles at all: the title is the line before the opening Pasuk.
        String he = "הַתּוֹרָה נִתְּנָה בַּמִּדְבָּר\nוַיְדַבֵּר ה' אֶל מֹשֶׁה בְּמִדְבַּר סִינַי (א, א)\nשָׁלוֹשׁ הֲכָנוֹת לִזְכּוֹת בְּתוֹרָה\n" + LONG + "\nמִדְבָּר - נִתּוּק מֵהַגַּשְׁמִיּוּת\n" + LONG + "\nוכך כתוב:\nצמאה לך נפשי\n" + LONG;
        int[] lv = DocStructure.levels(DocStructure.lines(he));
        check(Arrays.equals(lv, new int[]{1, 3, 2, 0, 2, 0, 0, 0, 0}), Arrays.toString(lv));
        // The Spanish gets the same marks, even where the AI made everything alike or nothing at all.
        String prose = "Es un lugar donde resulta imposible vivir, porque de día impera un calor terrible como el de un horno y de noche un frío tan grande que la gente se congela, y no hay nada.";
        String es = "## La Torá fue entregada en el desierto\n\n\"Habló Hashem a Moshé en el desierto de Sinai\" [1, 1]\n\nTres preparaciones para merecer la Torá\n\n" + prose + "\n\nEl desierto: el desapego de lo material\n\n" + prose + "\n\nY así está escrito:\n\n\"Mi alma tiene sed de Ti\"\n\n" + prose;
        String done = DocStructure.apply(he, lv, es);
        List<String> l = DocStructure.lines(done);
        check(l.get(0).equals("# La Torá fue entregada en el desierto"), l.get(0));
        check(l.get(1).startsWith("⟦c⟧ \"Habló"), l.get(1));
        check(l.get(2).equals("## Tres preparaciones para merecer la Torá"), l.get(2));
        check(l.get(4).startsWith("## El desierto"), l.get(4));
        check(l.get(3).equals(prose) && l.get(7).equals("\"Mi alma tiene sed de Ti\""), "la prosa y las citas quedan igual");
        check(DocStructure.apply(he, lv, done).equals(done), "aplicarlo dos veces no cambia nada");
        // The AI split a paragraph in two: the headings still land in their place.
        String split = es.replaceFirst("y de noche", "\n\nY de noche");
        check(DocStructure.apply(he, lv, split).contains("\n\n## El desierto"), "párrafo partido");
        // His own signs, heading styles, and one heading style for everything.
        String signs = DocStructure.word(docx(p("", "&amp;La Torá") + p("", "+“En el principio” [1, 1]") + p("", "%La finalidad") + p("", "Texto."), ""));
        check(signs.equals("# La Torá\n+ “En el principio” [1, 1]\n## La finalidad\nTexto.\n") || signs.startsWith("# La Torá\n+ “En el principio” [1, 1]\n## La finalidad\nTexto."), signs);
        String st = "<w:style w:type=\"paragraph\" w:styleId=\"Ttulo1\"><w:name w:val=\"heading 1\"/></w:style><w:style w:type=\"paragraph\" w:styleId=\"Ttulo2\"><w:name w:val=\"heading 2\"/></w:style>";
        String two = DocStructure.word(docx(p("Ttulo1", "Clase") + p("Ttulo2", "Tema") + p("", "Texto."), st));
        check(two.startsWith("# Clase\n## Tema\nTexto."), two);
        String one = DocStructure.word(docx(p("Ttulo1", "הַתּוֹרָה") + p("", "וַיְדַבֵּר ה' אֶל מֹשֶׁה (א, א)") + p("Ttulo1", "שלוש הכנות") + p("", LONG), st));
        check(one.startsWith("## "), one);
        lv = DocStructure.levels(DocStructure.lines(one));
        check(lv[0] == 1 && lv[1] == 3 && lv[2] == 2, "un solo estilo: el Pasuk dice cuál es el título " + Arrays.toString(lv));
        // Title at the end of a page, Pasuk on the next.
        List<int[]> pg = DocStructure.pages(Arrays.asList(LONG + "\nהתורה ניתנה במדבר", "וידבר ה' אל משה (א, א)\n" + LONG));
        check(pg.get(0)[1] == 1 && pg.get(1)[0] == 3, "entre páginas");
        System.out.println("DocStructureChecks: OK");
    }
}
