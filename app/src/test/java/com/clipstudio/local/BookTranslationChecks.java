package com.clipstudio.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The checks of a translated page, and the glossary that keeps a term the same through the whole book. */
@RunWith(RobolectricTestRunner.class)
public class BookTranslationChecks {
    @Test public void missingNumberOrShortPageIsFlagged() {
        String he = "אמר רבי עקיבא בפרק 5 פסוק 7 שהתורה היא אור לעולם וכל מי שלומד אותה זוכה לחיים";
        assertNull(BookTranslation.check(he, "Dijo Rabí Akibá en el capítulo 5, versículo 7, que la Torá es luz para el mundo y todo el que la estudia merece la vida."));
        assertTrue(BookTranslation.check(he, "Dijo Rabí Akibá en el capítulo 5 que la Torá es luz para el mundo y todo el que la estudia merece la vida.").contains("7"));
        assertTrue(BookTranslation.check(he, "Dijo Rabí Akibá 5 7.").contains("más corta"));
    }
    @Test public void firstRenderingOfATermStays() throws Exception {
        JSONObject g = new JSONObject();
        BookTranslation.mergeGlossary(g, " תשובה = Teshubá; צדיק = Tzadik");
        BookTranslation.mergeGlossary(g, "תשובה = arrepentimiento");
        assertEquals("Teshubá", g.getString("תשובה"));
        assertEquals("Tzadik", g.getString("צדיק"));
        String[] split = BookTranslation.splitGlossary("Texto traducido.\nGLOSARIO: תשובה = Teshubá");
        assertEquals("Texto traducido.\n", split[0]);
    }
    @Test public void glossaryKeepsOldTermsOfThisPageAndWholeLines() throws Exception {
        JSONObject g = new JSONObject();
        g.put("תשובה", "Teshubá");
        for (int i = 0; i < 400; i++) g.put("מילה" + i, "palabra número " + i);
        String sent = BookTranslation.glossaryFor(g, "דף עם תשובה בתוכו");
        assertTrue(sent.startsWith("תשובה = Teshubá\n"));
        assertTrue(sent.length() <= 6100);
        for (String line : sent.split("\n")) assertTrue(line, line.contains(" = "));
    }
    @Test public void contextIsTheLastParagraphs() {
        String t = "Uno.\n\nDos.\n\nTres.\n\nCuatro.";
        assertEquals("Dos.\n\nTres.\n\nCuatro.", BookTranslation.last(t));
    }
    @Test public void similarPairsComeFirst() throws Exception {
        org.json.JSONArray hp = new org.json.JSONArray();
        hp.put(new JSONObject().put("he", "שמש ירח כוכבים").put("es", "a"));
        hp.put(new JSONObject().put("he", "תורה מדבר אש מים").put("es", "b"));
        hp.put(new JSONObject().put("he", "בית ספר").put("es", "c"));
        int[] p = BookTranslation.similarPairs(hp, "התורה ניתנה במדבר באש ובמים ובמדבר", 0, 2);
        assertEquals(1, p[0]);
        assertTrue(p[1] != 1);
    }
    @Test public void geminiComesBackAfterMidnightInCalifornia() {
        long at = BookTranslation.nextGeminiDay(), now = System.currentTimeMillis();
        assertTrue(at > now && at - now <= 24L * 3_600_000 + 6 * 60_000);
    }
    @Test public void lexiconLinesAreReadAndOnlyThisPageIsSent() throws Exception {
        JSONObject e = new JSONObject();
        int n = BookTranslation.addLexicon(e, "1. וזו כונת הפסוק => A esto se refiere precisamente el Pasuk\nbasura sin flecha\nונמצא => Resulta entonces\nhola => adiós", false);
        assertEquals(2, n);
        assertEquals("Resulta entonces", e.getString("ונמצא"));
        assertEquals("וזו כונת הפסוק", BookTranslation.plainHebrew("וְזוֹ כַּוָּנַת  הַפָּסוּק"));
    }
    @Test public void closestShortEditsComeFirstAndSemicolonsBecomeCommas() throws Exception {
        String pad = " con palabras suficientes para que el párrafo tenga el largo de un párrafo de verdad en el libro del autor, como los que él publica";
        org.json.JSONArray p = new org.json.JSONArray();
        p.put(new JSONObject().put("from", "El plomero contestó que el trabajo era malo" + pad).put("to", "El plomero respondió con fastidio que el trabajo era pésimo" + pad));
        p.put(new JSONObject().put("from", "Moshé subió al monte Sinai para recibir la Torá" + pad).put("to", "Moshé ascendió al monte Sinai para recibir la Torá" + pad));
        p.put(new JSONObject().put("from", "corto").put("to", "corto"));
        int[] k = BookTranslation.similarEdits(p, "Entonces Moshé subió otra vez al monte Sinai", 2);
        assertEquals(2, k.length);
        assertEquals(1, k[0]);
        assertEquals("Dijo esto, y luego aquello.", BookTranslation.commas("Dijo esto ; y luego aquello."));
    }
    @Test public void retellingHelpers() {
        assertNull(GeminiWriter.missingNotes("OK"));
        assertNull(GeminiWriter.missingNotes(" ok. "));
        assertEquals("3, 7", GeminiWriter.missingNotes("FALTAN: 3, 7"));
        assertEquals("2, 5", GeminiWriter.missingNotes("Faltan 2 y 5"));
        assertEquals("", GeminiWriter.missingNotes("No sé"));
        assertEquals("- A esto se refiere el Pasuk\n- Resulta entonces\n", BookTranslation.expressions("וזו כונת => A esto se refiere el Pasuk\nונמצא => Resulta entonces\nbasura"));
        assertEquals("Contada de nuevo", BookTranslation.howRetold(null));
        assertEquals("Contada de nuevo, sin revisar", BookTranslation.howRetold(""));
        assertTrue(BookTranslation.lostNotes("3").contains("notas 3"));
    }
}
