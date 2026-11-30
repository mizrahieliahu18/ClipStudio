package com.clipstudio.local;

import static org.junit.Assert.*;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class DraftCleanerChecks {
    private static final String SOURCE = "Dice el Pasuk en Tehilim que los que siembran con lágrimas cosecharán con alegría. Rabí Akiva enseñaba esto.";

    @Test public void dropsInventedReferencesAndPlaceholders() {
        String out = DraftCleaner.clean("Los que siembran con lágrimas cosecharán con alegría [Tehilim 126, 1].\n\n¡...!\n\nFin [Shabat 119B].",
                SOURCE, new HashSet<>());
        assertFalse(out, out.contains("["));
        assertFalse(out, out.contains("..."));
        assertTrue(out, out.contains("cosecharán con alegría."));
    }

    @Test public void keepsReferencesThatWereSaid() {
        String out = DraftCleaner.clean("Así lo enseña [Tehilim] con claridad.", SOURCE, new HashSet<>());
        assertTrue(out, out.contains("[Tehilim]"));
    }

    @Test public void removesRepeatedParagraphsAcrossSections() {
        Set<String> seen = new HashSet<>();
        String p = "Rabí Akiva enseñaba a sus alumnos que cada lágrima tiene valor delante de Hashem.";
        String a = DraftCleaner.clean("## La siembra\n\n" + p, SOURCE, seen);
        String b = DraftCleaner.clean("## Otra vez\n\n" + p + "\n\n## Trabajo\n\n" + p, SOURCE, seen);
        assertTrue(a, a.contains("Rabí Akiva"));
        assertEquals("", b);
    }

    @Test public void oneHeadingPerSection() {
        String out = DraftCleaner.clean("## Uno\n\nTexto primero con contenido suficiente.\n\n## Dos\n\nTexto segundo con contenido distinto.", SOURCE, new HashSet<>());
        assertEquals(1, out.split("## ", -1).length - 1);
    }

    @Test public void limitStaysBounded() {
        assertEquals(220, DraftCleaner.limit("corto"));
        assertEquals(1100, DraftCleaner.limit(new String(new char[20000]).replace('\0', 'a')));
    }
}
