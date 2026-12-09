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
}
