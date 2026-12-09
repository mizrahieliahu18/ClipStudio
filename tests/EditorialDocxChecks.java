package com.clipstudio.local;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;

public final class EditorialDocxChecks {
    public static void main(String[] args) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        EditorialDocx.write(bytes, "Torá & enseñanza", "Rav", "2026", "## Sección\nEspañol y תורה <texto>", true);
        Set<String> files = new HashSet<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                files.add(e.getName());
                byte[] data = zip.readAllBytes();
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setNamespaceAware(true);
                factory.newDocumentBuilder().parse(new ByteArrayInputStream(data));
            }
        }
        if (!files.containsAll(Arrays.asList("[Content_Types].xml", "_rels/.rels",
                "word/document.xml", "word/styles.xml", "word/_rels/document.xml.rels"))) {
            throw new AssertionError("Incomplete DOCX");
        }
        if (EditorialProtocol.supported("Hay una persona que escucha a su hermano y habla con alegría.", "una hermana habla con su hermano"))
            throw new AssertionError("Word overlap accepted as evidence");
        if (!EditorialProtocol.supported("Dijo: la confianza en Hashem es importante.", "la confianza en Hashem es importante"))
            throw new AssertionError("Literal source rejected");
        try {
            EditorialProtocol.checked("Párrafo incompleto", "MAX_TOKENS");
            throw new AssertionError("Truncated Word accepted");
        } catch (EditorialProtocol.IncompleteException expected) {}
        try {
            EditorialProtocol.checked("Párrafo", null);
            throw new AssertionError("Missing STOP accepted");
        } catch (EditorialProtocol.IncompleteException expected) {}
        if (!EditorialProtocol.mark("Una enseñanza.\n\nLa hermana inventada.", "La hermana inventada.")
                .endsWith("!! La hermana inventada.")) throw new AssertionError("Invented paragraph not marked");
        ByteArrayOutputStream editorial = new ByteArrayOutputStream();
        EditorialDocx.write(editorial, "Clase", "", "", "## Enseñanza\n\"Texto literal\"\n!! Duda", false, null, true);
        String xml = "";
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(editorial.toByteArray()))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) if ("word/document.xml".equals(e.getName()))
                xml = new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        if (xml.contains("&amp; Clase") || xml.contains("= Enseñanza") || !xml.contains("Clase") || !xml.contains("Enseñanza") || !xml.contains("C00000")
                || xml.contains("“Texto literal”")) throw new AssertionError("Editorial Word format failed");
        if (!"Uno.\n\nCorregido.".equals(EditorialProtocol.replaceUnique("Uno.\n\nDos.", "Dos.", "Corregido.")))
            throw new AssertionError("Unique paragraph repair failed");
        if (EditorialProtocol.replaceUnique("Dos.\n\nDos.", "Dos.", "Otro.") != null)
            throw new AssertionError("Ambiguous paragraph replaced");
        if (EditorialProtocol.replaceUnique("Uno.\n\nDos.", "Uno", "Otro.") != null)
            throw new AssertionError("Partial paragraph replaced");
        if (!EditorialProtocol.literal("Shabat.", "Shabat.")) throw new AssertionError("Short exact source rejected");
        if (EditorialProtocol.literal("Una clase sobre Shabat.", "Una clase sobre una hermana."))
            throw new AssertionError("Invented quote accepted");
        System.out.println("DOCX package and editorial safeguards verified.");
    }
}
