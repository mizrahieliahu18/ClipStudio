package com.clipstudio.local;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Lines from a real class: misheard terms are put right, Spanish words are left alone. */
public class SoundAlikeChecks {
    static { try { SoundAlike.load(new java.io.FileInputStream("src/main/assets/es_words.txt")); } catch (Exception e) { throw new RuntimeException(e); } }

    @Test public void misheardTermsComeBack() {
        assertEquals("En Jutz Laaretz éramos comunidad.", SoundAlike.apply("En Jutslares éramos comunidad.", ""));
        assertEquals("Su idea de Teodoro Herzl, de darle un Estado", SoundAlike.apply("Su idea de Teodoro Ersel, de darle un Estado", ""));
        assertEquals("David Hamelej dijo", SoundAlike.apply("David Amélez dijo", ""));
        assertEquals("porque Moshé Rabenu sabía", SoundAlike.apply("porque Mosher a Venus sabía", ""));
        assertEquals("nosotros los Yehudim", SoundAlike.apply("nosotros los Yehudín", ""));
        assertEquals("el Rab Obadiá Yosef", SoundAlike.apply("el Rab Ovadia Yosef", "Ovadia=Obadiá"));
    }

    /** Right as they are: before, each of these came out as another term that sounds close. */
    @Test public void termsWellHeardStayAsTheyAre() throws Exception {
        SoundAlike.loadNames(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/assets/nombres_clases.txt")), "UTF-8"));
        for (String s : new String[]{"Cuando estaba el Bet Hamikdash, entraba el Kohén Gadol", "Un Talmid Jajam estudia Kabalá", "El Metzorá salía del campamento", "Llegó Eliyahu Hanabí al Séder",
                "En el Hesped dijeron que era un Jajam", "Simjat Torá, Sinat Jinam y los Malajim", "En Motzaé Shabat, el mes de Siván"})
            assertEquals(s, SoundAlike.apply(s, ""));
    }

    @Test public void spanishStaysAsItIs() {
        for (String s : new String[]{"toda la Torá dice que el sábado descansamos", "se quedó sin minián y fue a la cabaña",
                "Vuelven a surgir messías falsos", "Asesinos, ladrones, delincuentes, drogaditos, todo", "En la Guemara de Berajot"})
            assertEquals(s, SoundAlike.apply(s, ""));
    }
}
