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

    @Test public void foneticaStartsWithCapital() {
        assertEquals("dijo el Rambam que la Teshubá y el Shabat", CaptionDictionary.applyText("dijo el rambam que la teshubá y el shabat", "", "es"));
        assertEquals("la casa de Torá", CaptionDictionary.capitalizeTerms("la casa de TORÁ", ""));
        assertEquals("saber dar Tob Umetiv y la ONU", CaptionDictionary.calm("saber dar TOB UMETIV y la ONU"));
        assertEquals("una sara cosa", CaptionDictionary.capitalizeTerms("una sara cosa", ""));
    }

    @Test public void hebrewAlwaysUsesTheHebrewModel() {
        assertEquals(WhisperEngine.Model.HEBREW, WhisperEngine.Model.SMALL.forLanguage("he"));
        assertEquals(WhisperEngine.Model.TURBO, WhisperEngine.Model.TURBO.forLanguage("es"));
        assertEquals(WhisperEngine.Model.TURBO, WhisperEngine.Model.HEBREW.forLanguage("en"));
        assertEquals(WhisperEngine.Model.TURBO, WhisperEngine.Model.SMALL.forLanguage("es"));
    }

    @Test public void languageNamesForPrompts() {
        assertEquals("inglés", ClassLanguage.word("en"));
        assertEquals("hebreo", ClassLanguage.word("he"));
        assertEquals("español", ClassLanguage.word("es"));
        assertEquals(2, ClassLanguage.indexOf("he"));
    }

    @Test public void wordTextTurnsMarksIntoFormatting() {
        java.util.List<WordText.Piece> p = WordText.pieces("Es una *Segulá* y «bueno» **mucho**");
        StringBuilder all = new StringBuilder();
        boolean italicSegula = false, boldMucho = false;
        for (WordText.Piece x : p) { all.append(x.text); if (x.text.equals("Segulá") && x.italic) italicSegula = true; if (x.text.equals("mucho") && x.bold) boldMucho = true; }
        org.junit.Assert.assertEquals("Es una Segulá y “bueno” mucho", all.toString());
        org.junit.Assert.assertTrue(italicSegula && boldMucho);
        org.junit.Assert.assertEquals("1. Saber perdonar", WordText.heading("### 1. Saber *perdonar*"));
        org.junit.Assert.assertNull(WordText.heading("#hashtag"));
        boolean hebrewApart = false;
        for (WordText.Piece x : WordText.pieces("Dios (הקדוש ברוך הוא) creó")) if (x.hebrew && x.text.equals("הקדוש ברוך הוא")) hebrewApart = true;
        org.junit.Assert.assertTrue(hebrewApart);
        org.junit.Assert.assertEquals("“hola”", WordText.quotes("\"hola\""));
    }
}
