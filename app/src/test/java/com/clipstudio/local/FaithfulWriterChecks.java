package com.clipstudio.local;

import static org.junit.Assert.*;
import org.junit.Test;

public class FaithfulWriterChecks {
    private static final String SRC = "Bueno, eh, la Torá nos enseña que que cada persona tiene una misión, ¿no? Una misión única que nadie más puede cumplir. "
            + "Y por eso el trabajo de cada día no se mide con los otros, sino con lo que uno mismo puede llegar a ser.";

    @Test public void tidyRemovesFillersAndStutters() {
        String t = FaithfulWriter.tidy(SRC, "es");
        assertFalse(t, t.contains("que que"));
        assertFalse(t, t.contains(" eh"));
        assertTrue(t, t.startsWith("La Torá"));
        assertTrue(t, t.contains("misión única"));
    }

    @Test public void acceptsFaithfulPolish() {
        assertTrue(FaithfulWriter.faithful(SRC, "La Torá nos enseña que cada persona tiene una misión única que nadie más puede cumplir. "
                + "Por eso el trabajo de cada día no se mide con los otros, sino con lo que uno mismo puede llegar a ser."));
    }

    @Test public void rejectsInventedContent() {
        assertFalse(FaithfulWriter.faithful(SRC, "El Rambam explica en Hiljot Teshubá que la redención depende de la caridad, "
                + "como enseñaba el Baal Shem Tov en Mezhibuzh durante el siglo dieciocho a sus alumnos jasídicos."));
    }

    @Test public void rejectsLoopsAndShortAnswers() {
        assertFalse(FaithfulWriter.faithful(SRC, "que se va a hacer, que se va a hacer, que se va a hacer, que se va a hacer, que se va a hacer, la Torá enseña misión"));
        assertFalse(FaithfulWriter.faithful(SRC, "La misión."));
    }

    @Test public void chunksCutAtSentences() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 40; i++) b.append("Esta es la frase número ").append(i).append(" de la clase. ");
        java.util.List<String> c = FaithfulWriter.chunks(b.toString(), 60);
        assertTrue(c.size() >= 4);
        for (String x : c) assertTrue(x, x.endsWith("."));
    }

    @Test public void headingMustComeFromSource() {
        assertEquals("Una misión única", FaithfulWriter.heading(SRC, "## Una misión única"));
        assertEquals("", FaithfulWriter.heading(SRC, "Los secretos de la Cabalá luriánica"));
        assertEquals("", FaithfulWriter.heading(SRC, "Aquí tienes un subtítulo apropiado para este fragmento que habla de la misión de cada persona"));
    }
}
