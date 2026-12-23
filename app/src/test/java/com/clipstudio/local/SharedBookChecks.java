package com.clipstudio.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.io.File;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The reader and the translation running in the background share one copy of the book: nothing they save is lost. */
@RunWith(RobolectricTestRunner.class)
public class SharedBookChecks {
    @Test public void oneCopyPerBookAndReplaceIsKept() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        BookTranslation made = BookTranslation.create(c, "Prueba", "שלום עולם\n\nעוד פסקה");
        File folder = made.folder;
        BookTranslation reader = BookTranslation.open(folder), service = BookTranslation.open(folder);
        assertSame(reader, service);
        made.state.getJSONArray("done").put("El Rab dijo hola.");
        made.save();
        assertEquals(1, reader.replacePlain("hola", "shalom"));
        service.save(); // the translation saving its next pages must not undo the replacement
        org.json.JSONObject onDisk = new org.json.JSONObject(new String(new android.util.AtomicFile(new File(folder, "book.json")).readFully(), "UTF-8"));
        assertEquals("El Rab dijo shalom.", onDisk.getJSONArray("done").getString(0));
    }

    /** A book translated before: titles and subtitles come back from the Hebrew, the false warning goes, and the Word gets both sizes. */
    @Test public void oldBookGetsItsTitles() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        String prose = "זהו מקום שבו אי אפשר לחיות כי ביום שורר חום נורא כמו תנור ובלילה קור גדול מאוד עד שאנשים קופאים שם ואין שום דבר.";
        BookTranslation b = BookTranslation.create(c, "Títulos", "התורה ניתנה במדבר\nוידבר ה' אל משה במדבר סיני (א, א)\nשלוש הכנות לזכות בתורה\n" + prose);
        assertEquals("# התורה ניתנה במדבר", b.original(0).split("\n")[0]);
        b.state.remove("titles");
        String es = "Es un lugar donde no se puede vivir, porque de día impera un calor terrible como el de un horno y de noche un frío tan grande que la gente se congela ahí y no hay nada.";
        b.state.getJSONArray("done").put("La Torá fue entregada en el desierto\n\n\"Habló Hashem a Moshé en el desierto de Sinai\" [1, 1]\n\nTres preparaciones para merecer la Torá\n\n" + es);
        b.state.getJSONArray("flags").put(new org.json.JSONObject().put("page", 1).put("why", "Faltan subtítulos: el original tiene 3 y la traducción 0."));
        b.fixTitles();
        String page = b.state.getJSONArray("done").getString(0);
        org.junit.Assert.assertTrue(page, page.startsWith("# La Torá fue entregada en el desierto\n\n⟦c⟧ \"Habló"));
        org.junit.Assert.assertTrue(page, page.contains("\n\n## Tres preparaciones para merecer la Torá\n\n" + es));
        assertEquals(0, b.state.getJSONArray("flags").length());
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        EditorialDocx.write(o, "Títulos", "", "", b.body(), false);
        String back = DocStructure.word(new java.io.ByteArrayInputStream(o.toByteArray()));
        org.junit.Assert.assertTrue(back, back.contains("# La Torá fue entregada") && back.contains("## Tres preparaciones"));
    }
    @Test public void hisOwnWordTeachesTheVoice() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        String p = "El Midrash enseña que la Torá se entregó en el desierto, y por eso conviene detenerse a pensar qué representa ese lugar para cada persona que quiere merecerla en su vida diaria, porque no se trata de un simple dato geográfico sino de una condición.";
        assertEquals(1, BookTranslation.learnVoice(c, p + "\n" + p + "\n" + p + "\n" + p));
        assertEquals(1, BookTranslation.learnVoice(c, p + "\n" + p + "\n" + p + "\n" + p));
        org.junit.Assert.assertTrue(BookTranslation.voicePool(c).size() > 1);
    }

    /** The notice over a Word says what is really pending; a check that could not run is never shown as passed. */
    @org.junit.Test public void whatIsPending() throws Exception {
        org.json.JSONObject r = new org.json.JSONObject().put("missing", new org.json.JSONArray().put(new org.json.JSONObject().put("source", "x"))).put("unread", 2).put("unpolished", 1);
        String s = EditorialActivity.pending(r);
        org.junit.Assert.assertTrue(s, s.contains("Puede faltar 1 idea") && s.contains("2 secciones no se pudieron revisar") && s.contains("1 sección quedó sin pulir"));
        org.junit.Assert.assertTrue(EditorialActivity.pending(new org.json.JSONObject()).startsWith("Word pendiente"));
        String dark = EditorialActivity.pending(new org.json.JSONObject().put("unheard", new org.json.JSONArray().put(new org.json.JSONArray().put(750).put(790)).put(new org.json.JSONArray().put(1500).put(1530))));
        org.junit.Assert.assertEquals("En el minuto 12:30 y 25:00 se oye algo que no se pudo escribir: escúchalo.", dark);
    }
}
