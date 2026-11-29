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
        System.out.println("DOCX package and XML verified.");
    }
}
