package com.clipstudio.local;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The second and the third hearing of a class, inside its saved project; and what Google answers, read. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SecondEarChecks {
    private static JSONObject block(double a, double b, Object... cues) throws Exception {
        JSONArray timed = new JSONArray(); StringBuilder raw = new StringBuilder();
        for (int i = 0; i < cues.length; i += 2) { timed.put(new JSONObject().put("a", ((Number) cues[i]).doubleValue()).put("b", ((Number) cues[i]).doubleValue() + 5).put("text", cues[i + 1])); raw.append(cues[i + 1]).append('\n'); }
        return new JSONObject().put("start", a).put("end", b).put("timed", timed).put("raw", raw.toString().trim());
    }

    @Test public void whatIsSettledGoesInAndTheRestIsAsked() throws Exception {
        EditorialProject p = new EditorialProject(RuntimeEnvironment.getApplication(), "file:///clase.mp3", false, "whisper", WhisperEngine.Model.TURBO, "");
        p.state.put("duration", 400).put("blocks", new JSONArray()
                .put(block(0, 90, 2, "Y estuvo cuarenta años con el rebaño de Kalbasa boa, y después se fue a estudiar.", 12, "La Guemará en la página 57 dice que tuvo veinticuatro mil alumnos."))
                .put(block(290, 400, 310, "El fuego purifica el metal y lo deja limpio de toda mancha.", 320, "Así también la Torá limpia a quien la estudia con Rabí Mayer todos los días.")));
        JSONObject heard = new JSONObject().put("0", "y estuvo cuarenta años con el rebaño de Kalba Sabúa y después se fue a estudiar la Guemará en la página 62 dice que tuvo veinticuatro mil alumnos")
                .put("1", "el fuego purifica el metal y lo deja limpio de toda mancha así también la Torá limpia a quien la estudia con Rabí Meír todos los días");
        int[] asked = {0};
        p.settle(heard, new JSONObject(), 2, 400, s -> { }, spots -> { asked[0] += spots.size(); String[] out = new String[spots.size()]; for (int i = 0; i < out.length; i++) out[i] = spots.get(i).theirs.contains("Kalba") ? "B" : spots.get(i).ours.equals("57") ? "?" : "A"; return out; });
        assertTrue("" + asked[0], asked[0] >= 2 && asked[0] <= 3);
        JSONArray blocks = p.state.getJSONArray("blocks");
        assertEquals("Y estuvo cuarenta años con el rebaño de Kalba Sabúa, y después se fue a estudiar.", blocks.getJSONObject(0).getJSONArray("timed").getJSONObject(0).getString("text"));
        assertTrue(blocks.getJSONObject(0).getString("raw"), blocks.getJSONObject(0).getString("raw").contains("[00:00:02] Y estuvo cuarenta años con el rebaño de Kalba Sabúa,"));
        assertEquals("El fuego purifica el metal y lo deja limpio de toda mancha.", blocks.getJSONObject(1).getJSONArray("timed").getJSONObject(0).getString("text"));
        JSONArray doubts = p.state.getJSONArray("doubts");
        assertEquals(1, doubts.length());
        assertEquals("57", doubts.getJSONObject(0).getString("ours")); assertEquals("62", doubts.getJSONObject(0).getString("theirs"));
        assertEquals(12, doubts.getJSONObject(0).getDouble("t"), .001);
    }

    @Test public void theLastEarDecidesItsPart() throws Exception {
        EditorialProject p = new EditorialProject(RuntimeEnvironment.getApplication(), "file:///clase2.mp3", false, "whisper", WhisperEngine.Model.TURBO, "");
        p.state.put("duration", 400).put("blocks", new JSONArray()
                .put(block(0, 90, 2, "Dodi shalaje adón, mi amor extendió su mano por la anilla.", 8, "Antes las manillas eran un poco más grandes, y metió la mano por ahí.", 14, "Dijo el Rab Chaquia que en Elul hay que buscar a Hashem con todo el corazón."))
                .put(block(290, 400, 310, "El fuego purifica el metal y lo deja limpio de toda mancha.", 320, "Así también la Torá limpia a quien la estudia con Rabí Mayer todos los días.")));
        JSONObject heard = new JSONObject().put("0", "Dodí shalaj yadó mi amor extendió su mano por la manilla antes las manillas eran un poco más grandes y metió la mano por ahí dijo el Rab Jatzkal que en Elul hay que buscar a Hashem con todo el corazón")
                .put("1", "el fuego purifica el metal y lo deja limpio de toda mancha así también la Torá limpia a quien la estudia con Rabí Meír todos los días");
        JSONObject last = new JSONObject().put("0", "Dodí shalaj yadó min hajor, mi amor extendió su mano por la manilla. Antes las manillas eran un poco más grandes y metió la mano por ahí. Dijo el Rab [inaudible] que en Elul hay que buscar a Hashem con todo el corazón.");
        int[] asked = {0};
        p.settle(heard, last, 2, 400, s -> { }, spots -> { asked[0] += spots.size(); String[] out = new String[spots.size()]; java.util.Arrays.fill(out, "B"); return out; });
        assertEquals("solo se pregunta lo de la parte sin última escucha", 1, asked[0]);
        JSONArray first = p.state.getJSONArray("blocks").getJSONObject(0).getJSONArray("timed");
        assertTrue(first.getJSONObject(0).getString("text"), first.getJSONObject(0).getString("text").contains("shalaj yadó min hajor") && first.getJSONObject(0).getString("text").contains("manilla"));
        assertTrue(first.getJSONObject(2).getString("text"), first.getJSONObject(2).getString("text").contains("[inaudible]"));
        assertTrue(p.state.getJSONArray("blocks").getJSONObject(1).getString("raw"), p.state.getJSONArray("blocks").getJSONObject(1).getString("raw").contains("Meír"));
        JSONArray doubts = p.state.getJSONArray("doubts"); int open = 0;
        for (int i = 0; i < doubts.length(); i++) if (doubts.getJSONObject(i).getString("ours").contains("[inaudible]")) { open++; assertEquals(14, doubts.getJSONObject(i).getDouble("t"), .001); assertEquals("Chaquia", doubts.getJSONObject(i).getString("theirs")); }
        assertEquals(1, open);
    }

    @Test public void twoPartsHeardTogether() throws Exception {
        EditorialProject p = new EditorialProject(RuntimeEnvironment.getApplication(), "file:///clase5.mp3", false, "whisper", WhisperEngine.Model.TURBO, "");
        p.state.put("duration", 850).put("blocks", new JSONArray()
                .put(block(0, 90, 2, "Dodi shalaje adón, mi amor extendió su mano por la anilla.", 8, "Antes las manillas eran un poco más grandes, y metió la mano por ahí."))
                .put(block(290, 400, 296, "Y así termina la primera parte de lo que quería decir.", 310, "El fuego purifica el metal y lo deja limpio de toda mancha.", 320, "Así también la Torá limpia a quien la estudia con Rabí Mayer todos los días."))
                .put(block(600, 850, 610, "Por eso en Elul se toca el Shofar cada mañana.", 620, "Porque el corazón está dormido y hay que despertarlo.")));
        // What Gemini has in front: the minutes of its own audio, with the seconds beside it.
        String two = p.written(1, 2, 3, 850, 295); assertTrue(two, two.startsWith("[00:01] Y así termina") && two.contains("[05:15] Por eso en Elul") && !two.contains("manillas"));
        assertEquals("Dodi shalaje adón, mi amor extendió su mano por la anilla. Antes las manillas eran un poco más grandes, y metió la mano por ahí. Y así termina la primera parte de lo que quería decir.", p.written(0, 0, 3, 850, -1));
        JSONObject heard = new JSONObject().put("0", "Dodí shalaj yadó mi amor extendió su mano por la manilla antes las manillas eran un poco más grandes y metió la mano por ahí y así termina la primera parte de lo que quería decir")
                .put("1", "el fuego purifica el metal y lo deja limpio de toda mancha así también la Torá limpia a quien la estudia con Rabí Meír todos los días").put("2", "por eso en Elul se toca el Shofar cada mañana porque el corazón está dormido y hay que despertarlo");
        JSONObject last = new JSONObject();
        EditorialProject.keep(last, 0, 1, "Dodí shalaj yadó min hajor, mi amor extendió su mano por la manilla. Antes las manillas eran un poco más grandes y metió la mano por ahí. Y así termina la primera parte de lo que quería decir. El fuego purifica el metal y lo deja limpio de toda mancha. Así también la Torá limpia a quien la estudia con Rabí Meír todos los días.");
        assertEquals("cuentan las dos", 2, last.length());
        EditorialProject.keep(last, 2, 2, "Por eso en Elul se toca el Shofar cada mañana. Porque el corazón está dormido y hay que despertarlo.");
        p.settle(heard, last, 3, 850, s -> { }, spots -> { fail("nada que preguntar"); return null; });
        JSONArray b = p.state.getJSONArray("blocks");
        assertTrue(b.toString(), b.getJSONObject(0).getString("raw").contains("shalaj yadó min hajor") && b.getJSONObject(1).getString("raw").contains("Meír") && !b.getJSONObject(1).getString("raw").contains("Mayer"));
        assertEquals("Por eso en Elul se toca el Shofar cada mañana.", b.getJSONObject(2).getJSONArray("timed").getJSONObject(0).getString("text"));
        assertFalse(b.toString(), b.toString().contains("=0"));
    }

    @Test public void passagesGoWithTheirPart() throws Exception {
        JSONArray all = new JSONArray().put(new JSONObject().put("part", 5).put("place", "Shir Hashirim 5, 4").put("he", "דודי שלח ידו")).put(new JSONObject().put("part", 6).put("place", "Yeshayahu 51, 12").put("he", "אנכי אנכי"))
                .put(new JSONObject().put("part", 9).put("place", "Tehilim 27, 8").put("he", "לך אמר לבי"));
        String t = EditorialProject.passagesOf(all, 5, 7, 6, 6000);
        assertEquals("[Yeshayahu 51, 12]\nאנכי אנכי\n[Shir Hashirim 5, 4]\nדודי שלח ידו", t);
        assertEquals("", EditorialProject.passagesOf(null, 0, 3, 0, 100));
        String ask = GeminiWriter.lastPrompt("[00:01] Dodi shalaje adón", "Dodí shalaj", t, java.util.Arrays.asList("Rab Maleh"), "ELUL", "es");
        assertTrue(ask, ask.contains("דודי שלח ידו") && ask.contains("[00:01] Dodi shalaje adón") && ask.contains("Rab Maleh"));
    }

    @Test public void aClassWaitsForTheGoodGemini() throws Exception {
        EditorialProject p = new EditorialProject(RuntimeEnvironment.getApplication(), "file:///clase4.mp3", false, "whisper", WhisperEngine.Model.TURBO, "");
        long now = System.currentTimeMillis();
        try { p.waitIfFull(new java.io.IOException(GeminiWriter.DAILY), "redactando el Word"); org.junit.Assert.fail("debe esperar"); }
        catch (WakeUp.Tomorrow e) { assertTrue(e.at > now && e.at < now + 25 * 3_600_000L); assertTrue(e.getMessage(), e.getMessage().contains("sigo solo a las") && e.getMessage().contains("redactando el Word")); }
        try { p.waitIfFull(new java.io.IOException("Gemini ocupado (503)"), "última escucha"); org.junit.Assert.fail("debe descansar"); }
        catch (WakeUp.Tomorrow e) { assertTrue(e.at >= now + 29 * 60_000L && e.at < now + 125 * 60_000L); }
        p.waitIfFull(new java.io.IOException("No se pudo cortar el audio."), "x"); // any other error is still an error
        assertTrue(p.hearsAgain()); p.state.put("lastEar", "ok"); assertTrue(!p.hearsAgain()); p.state.put("lastEar", "0 de 11"); assertTrue(p.hearsAgain());
        assertEquals("Este Pasuk y los Pesukim. Pasuk", EditorialProject.pasuk("Este versículo y los versículos. Versículo"));
    }

    @Test public void aWordLeftHalfPolishedComesBackAlone() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        EditorialProject p = new EditorialProject(c, "file:///clase3.mp3", false, "whisper", WhisperEngine.Model.TURBO, "");
        long at = System.currentTimeMillis() + 3_600_000;
        p.state.put("title", "Elul").put("full", "El Word de antes.").put("later", new JSONObject().put("work", new JSONObject().put("unpolished", 2)).put("text", "El Word de antes.").put("tries", 0).put("at", at)); p.save();
        assertEquals(at, p.later()); assertEquals(2, p.laterSections());
        ProcessingJob.finishLater(c, p); ProcessingJob.finishLater(c, p);
        assertEquals("uno por Word", 1, ProcessingJob.queue(c).length()); assertEquals(at, ProcessingJob.nextAt(c));
        assertNull("todavía no le toca", ProcessingJob.promote(c)); assertEquals(1, ProcessingJob.queue(c).length());
        ProcessingJob.enqueue(c, new JSONObject().put("kind", "word").put("title", "Otra"));
        ProcessingJob next = ProcessingJob.promote(c); assertEquals("la otra pasa antes", "Otra", next.data.getString("title")); next.update("done", "");
        assertEquals(1, ProcessingJob.queue(c).length()); assertEquals("Terminar de pulir", JobLabels.kind(ProcessingJob.queue(c).getJSONObject(0)));
        // He changed it by hand: it is his.
        p.state.put("fullEdited", "Como yo lo dejé."); p.save();
        assertTrue(p.finish(s -> { }).contains("editado")); assertEquals(0, p.later()); assertEquals("Como yo lo dejé.", p.text("fullEdited"));
    }

    @Test public void answersAreRead() throws Exception {
        assertArrayEquals(new String[]{"A", "= Kalba Sabúa", "?", null}, GeminiWriter.answers("1: A\n**2: = Kalba Sabúa**\nTROZO 3: ?\n", 4));
        assertEquals("Hola a todos", GeminiWriter.spoken(new JSONObject("{\"steps\":[{\"type\":\"thought\"},{\"type\":\"model_output\",\"content\":[{\"type\":\"text\",\"text\":\"Hola a todos\"}]}]}")));
        assertEquals("", GeminiWriter.spoken(new JSONObject("{\"status\":\"completed\"}")));
    }

    @Test public void partsAreSewnAndOldOnesStayAsTheyWere() throws Exception {
        JSONObject parts = new JSONObject()
                .put("0", new JSONArray().put(new JSONArray().put(288).put("Dijo Rashí que el hombre sabio escucha primero.")).put(new JSONArray().put(301).put("Y por eso Moshé Rabenu esperó siete días completos."))).put("wide0", true)
                .put("1", new JSONArray().put(new JSONArray().put(298).put("Y por eso Moshé Rabenu esperó siete días completos.")).put(new JSONArray().put(306).put("Después de eso subió al monte Sinai."))).put("wide1", true);
        java.util.List<GeminiWriter.Line> all = EditorialProject.sewn(parts, 2);
        assertEquals(3, all.size()); assertEquals("Después de eso subió al monte Sinai.", all.get(2).text);
        parts.remove("wide0"); parts.remove("wide1");
        assertEquals(3, EditorialProject.sewn(parts, 2).size());
    }

    @Test public void pesukimQuotedWithTheirPlace() {
        java.util.List<String[]> q = Sources.quotes("El Pasuk dice: \"Y vivió Shet después de engendrar a Enosh\" [Bereshit 5, 7]. La Guemará enseña: \"Todo el que se esfuerza en la Torá lo ayudan\" [Shabat 88B]. Y \"no\" [Bereshit 1, 1].");
        assertEquals(1, q.size());
        assertEquals("Genesis 5:7", q.get(0)[2]); assertEquals("[Bereshit 5, 7]", q.get(0)[1]);
        q = Sources.quotes("Dice el Pasuk [Shir Hashirim 2, 16]: \"Yo para mi querido y mi querido para mí\". Y sigue [Tehilim 119, 3]. Otra frase con \"algo que no es de ese lugar\" y \"Hashem es mi luz y mi salvación\" [Tehilim 27, 1].");
        assertEquals(2, q.size()); assertEquals("Song of Songs 2:16", q.get(0)[2]); assertEquals("Yo para mi querido y mi querido para mí", q.get(0)[0]); assertEquals("Hashem es mi luz y mi salvación", q.get(1)[0]);
        assertEquals("ויחי שת אחרי הולידו את אנוש", Sources.bare("וַֽיְחִי־שֵׁ֗ת אַֽחֲרֵי֙ הוֹלִיד֣וֹ אֶת־אֱנ֔וֹשׁ׃"));
        assertNull(Sources.bare(null));
    }
}
