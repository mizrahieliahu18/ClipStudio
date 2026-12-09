package com.clipstudio.local;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

import java.util.List;
import org.junit.Test;

/** His polished Word teaches the app his terms; everyday Spanish is never taken as a term. */
public class LearnFromWordChecks {
    static {
        try {
            SoundAlike.load(new java.io.FileInputStream("src/main/assets/es_words.txt"));
            LearnFromWord.loadCommon(new java.io.FileInputStream("src/main/assets/es_common.txt"));
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    @Test public void termsUsedTwiceAreLearned() {
        String text = "Moshé Rabenu enseñó en la Guemará de Babá Kamá que los Jajamim decían.\n"
                + "Entonces Moshé Rabenu dijo a los Jajamim: Hashem es grande.\n"
                + "En Babá Kamá se explica el Pasuk y Hashem ayuda.\n";
        List<String> t = LearnFromWord.terms(text);
        assertTrue(t.toString(), t.contains("Moshé Rabenu"));
        assertTrue(t.toString(), t.contains("Babá Kamá"));
        assertTrue(t.toString(), t.contains("Jajamim"));
        assertFalse(t.toString(), t.contains("Entonces"));
        assertFalse(t.toString(), t.contains("Pasuk")); // only once
    }
}
