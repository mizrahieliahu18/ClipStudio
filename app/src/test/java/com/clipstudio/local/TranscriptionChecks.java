package com.clipstudio.local;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Transcription by parts: what is kept, what counts as a loop. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TranscriptionChecks {
    private static GeminiWriter.Line l(double t, String s) { return new GeminiWriter.Line(t, s); }

    @Test public void theRabRepeatingHimselfIsKept() {
        List<GeminiWriter.Line> in = new ArrayList<>();
        in.add(l(10, "Bueno, bueno y bueno: así lo dice el versículo."));
        in.add(l(40, "Otra idea en medio."));
        in.add(l(70, "Bueno, bueno y bueno: así lo dice el versículo."));
        assertEquals(3, GeminiWriter.join(in).size());
    }

    @Test public void anAiStutterAtTheSameSecondGoes() {
        List<GeminiWriter.Line> in = new ArrayList<>();
        in.add(l(12, "Que los jajamim tenían una tradición."));
        in.add(l(12.5, "Que los jajamim tenían una tradición."));
        in.add(l(15, "Y entonces dijo."));
        assertEquals(2, GeminiWriter.join(in).size());
    }

    /** Gemini full or too many requests in a minute: it waits and asks again. The day's allowance used up: it doesn't. */
    @Test public void onlyWhatPassesSoonIsWaitedFor() {
        assertTrue(GeminiWriter.passing("Gemini ocupado (503)"));
        assertTrue(GeminiWriter.passing(GeminiWriter.limit("{}")));
        assertFalse(GeminiWriter.passing(GeminiWriter.limit("quotaId: GenerateRequestsPerDayPerProject")));
        assertFalse(GeminiWriter.passing("La clave de Gemini no es válida."));
        assertFalse(GeminiWriter.passing(null));
    }

    /** What the phone heard before is used again, only where it covers the whole part. */
    @Test public void whatThePhoneHeardIsNotHeardAgain() throws Exception {
        org.json.JSONArray blocks = new org.json.JSONArray();
        for (int i = 0; i < 5; i++) blocks.put(new org.json.JSONObject().put("start", i * 90).put("end", (i + 1) * 90)
                .put("timed", new org.json.JSONArray().put(new org.json.JSONObject().put("a", i * 90 + 10).put("b", i * 90 + 15).put("text", "frase " + i))));
        org.json.JSONArray first = EditorialProject.heardBefore(blocks, 0, 300);
        assertEquals(4, first.length());
        assertEquals("frase 3", first.getJSONArray(3).getString(1));
        assertNull(EditorialProject.heardBefore(blocks, 300, 600));
        assertNull(EditorialProject.heardBefore(null, 0, 300));
    }

    @Test public void partsCoverTheWholeClass() {
        double duration = 3509; // 58:29
        int n = GeminiWriter.parts(duration);
        assertEquals(12, n);
        assertEquals(0, GeminiWriter.partStart(0), 0);
        assertEquals(duration, GeminiWriter.partEnd(n - 1, duration), 0);
        for (int p = 1; p < n; p++) assertEquals(GeminiWriter.partEnd(p - 1, duration), GeminiWriter.partStart(p), 0);
    }

    @Test public void missingTeachingGoesAfterItsParagraph() throws Exception {
        String doc = "## Inicio\n\nPrimera idea de la clase sobre el rencor.\n\nSegunda idea sobre el perdón.";
        org.json.JSONArray m = new org.json.JSONArray().put(new org.json.JSONObject().put("after", "Primera idea de la clase").put("text", "La historia del veneno."));
        String out = EditorialProject.insertMissing(doc, m);
        assertTrue(out.indexOf("La historia del veneno.") > out.indexOf("Primera idea"));
        assertTrue(out.indexOf("La historia del veneno.") < out.indexOf("Segunda idea"));
    }

    @Test public void missingTeachingWithUnknownPlaceIsKeptAtTheEnd() throws Exception {
        String doc = "Una idea.";
        org.json.JSONArray m = new org.json.JSONArray().put(new org.json.JSONObject().put("after", "no existe").put("text", "Lo que faltaba."));
        assertTrue(EditorialProject.insertMissing(doc, m).endsWith("Lo que faltaba."));
    }
    @Test public void teachingPutBackMustHaveBeenSaid() {
        String source = "El rabino contó la historia del veneno y explicó que el rencor envenena primero al que lo guarda.";
        assertTrue(EditorialProject.said("La historia del veneno enseña que el rencor envenena al que lo guarda.", source));
        org.junit.Assert.assertFalse(EditorialProject.said("Maimónides escribió sobre la caridad anónima en Egipto.", source));
    }
    @Test public void sentenceHeardByBothPartsAtTheBorderIsKeptOnce() {
        java.util.List<GeminiWriter.Line> in = new java.util.ArrayList<>();
        in.add(new GeminiWriter.Line(296, "Desde el primer día lo hubieran dicho que no."));
        in.add(new GeminiWriter.Line(299, "No voy a aceptar que me hagas cambios en la Torá."));
        in.add(new GeminiWriter.Line(300, "No voy a aceptar que me hagas cambio en la Torá."));
        in.add(new GeminiWriter.Line(305, "Si desde el primer día lo hubieran puesto el tache."));
        assertEquals(3, GeminiWriter.join(in).size());
        // In the middle of a part, a phrase said twice stays twice.
        java.util.List<GeminiWriter.Line> mid = new java.util.ArrayList<>();
        mid.add(new GeminiWriter.Line(150, "Tenemos que saber una cosa importante hoy."));
        mid.add(new GeminiWriter.Line(153, "Tenemos que saber una cosa importante hoy."));
        assertEquals(2, GeminiWriter.join(mid).size());
    }
}
