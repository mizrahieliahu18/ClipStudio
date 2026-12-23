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
        p.settle(heard, 2, 400, s -> { }, spots -> { asked[0] += spots.size(); String[] out = new String[spots.size()]; for (int i = 0; i < out.length; i++) out[i] = spots.get(i).theirs.contains("Kalba") ? "B" : spots.get(i).ours.equals("57") ? "?" : "A"; return out; });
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
        assertEquals("ויחי שת אחרי הולידו את אנוש", Sources.bare("וַֽיְחִי־שֵׁ֗ת אַֽחֲרֵי֙ הוֹלִיד֣וֹ אֶת־אֱנ֔וֹשׁ׃"));
        assertNull(Sources.bare(null));
    }
}
