package com.clipstudio.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Lines heard by one engine against another's words for the same seconds (real lines of a class). */
public class CrossCheckChecks {
    static { try { SoundAlike.load(new java.io.FileInputStream("src/main/assets/es_words.txt")); } catch (Exception e) { throw new RuntimeException(e); } }

    private static List<CrossCheck.Word> words(double t, String s) {
        List<CrossCheck.Word> out = new ArrayList<>();
        for (String w : s.split("\\s+")) out.add(new CrossCheck.Word(t, w));
        return out;
    }

    @Test public void nonWordsTakeTheOtherEarsWord() {
        assertEquals("que sí los judíos, el sanedrín lo colgaron",
                CrossCheck.line("que sí los juvíos, el sanedrín lo colgaron", 10, 14, words(11, "que sí los judíos, el Sanedrín, lo colgaron"), "").line);
        assertEquals("Pero cuando empezó a disfrazar sus atrocidades",
                CrossCheck.line("Pero cuando empezó a difrasar sus atrocidades", 10, 14, words(11, "Pero cuando empezó a disfrazar sus atrocidades"), "").line);
    }

    @Test public void unclearSpotsBecomeDoubtsNotChanges() {
        CrossCheck.Result r = CrossCheck.line("en comunidad no puede averbar Minián un asesinato", 10, 14,
                words(11, "En comunidad no puede haber barminam, asesinato."), "");
        assertEquals("en comunidad no puede averbar Minián un asesinato", r.line);
        assertTrue(r.doubts.size() >= 1);
    }

    @Test public void sameWordsNothingHappens() {
        CrossCheck.Result r = CrossCheck.line("La Guemará dice que cuarenta días anunciaron", 10, 14, words(11, "La Guemará dice que cuarenta días anunciaron"), "");
        assertEquals(0, r.fixed); assertTrue(r.doubts.isEmpty());
    }
    @Test public void numbersThatDisagreeAreDoubts() {
        CrossCheck.Result r = CrossCheck.line("cada 57 horas un judío mata a otro", 10, 14, words(11, "cada 47 horas un judío mata a otro"), "");
        assertEquals(1, r.doubts.size());
        assertEquals("57", r.doubts.get(0).ours);
    }
}
