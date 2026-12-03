package com.clipstudio.local;

import static org.junit.Assert.*;
import org.junit.Test;

public class LanguageChecks {
    @Test public void hebrewParagraphsAreRightToLeft() {
        assertTrue(EditorialDocx.rtl("בראשית ברא אלקים"));
        assertTrue(EditorialDocx.rtl("— «שמע ישראל»"));
        assertFalse(EditorialDocx.rtl("La Torá dice: שמע ישראל"));
        assertFalse(EditorialDocx.rtl("123"));
    }

    @Test public void spanishSpellingsOnlyForSpanishClasses() {
        String rules = "Ovadia=Obadiá";
        assertEquals("Obadiá dijo", CaptionDictionary.applyText("Ovadia dijo", rules, "es"));
        assertEquals("Obadiá dijo", CaptionDictionary.applyText("Ovadia dijo", rules, "en"));
        String plain = "Hashem said that Ovadiah was there";
        assertEquals(plain, CaptionDictionary.applyText(plain, "", "en"));
    }

    @Test public void hebrewAlwaysUsesTheHebrewModel() {
        assertEquals(WhisperEngine.Model.HEBREW, WhisperEngine.Model.SMALL.forLanguage("he"));
        assertEquals(WhisperEngine.Model.TURBO, WhisperEngine.Model.TURBO.forLanguage("es"));
        assertEquals(WhisperEngine.Model.SMALL, WhisperEngine.Model.HEBREW.forLanguage("en"));
    }

    @Test public void languageNamesForPrompts() {
        assertEquals("inglés", ClassLanguage.word("en"));
        assertEquals("hebreo", ClassLanguage.word("he"));
        assertEquals("español", ClassLanguage.word("es"));
        assertEquals(2, ClassLanguage.indexOf("he"));
    }
}
