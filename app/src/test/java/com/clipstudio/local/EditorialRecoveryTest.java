package com.clipstudio.local;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.List;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class EditorialRecoveryTest {
    @Test public void savedTranscriptIsReusedEvenWhenLanguageSettingsChange() throws Exception {
        Context context=RuntimeEnvironment.getApplication();
        ClassLanguage.set(context,0);
        EditorialProject original=new EditorialProject(context,"file:///not-on-device-recovery-test.m4a",false,"whisper",
                WhisperEngine.Model.BASE,"","es");
        JSONArray blocks=new JSONArray().put(new JSONObject().put("start",0).put("end",10)
                .put("raw","[00:00:00] La enseñanza original permanece.").put("timed",new JSONArray()));
        original.state.put("blocks",blocks).put("transcribed",true).put("writerChoice","gemini");
        original.save();
        ClassLanguage.set(context,1);
        List<EditorialProject> saved=EditorialProject.byFolder(context,original.folder.getName());
        assertEquals(1,saved.size());
        EditorialProject reopened=saved.get(0);
        assertEquals("es",reopened.language());
        reopened.state.put("writerChoice","groq");
        reopened.save();
        reopened.transcribe(message->{throw new AssertionError("No debe descargar ni transcribir otra vez.");});
        assertEquals(blocks.toString(),reopened.state.getJSONArray("blocks").toString());
        assertEquals("groq",EditorialProject.byFolder(context,original.folder.getName()).get(0).state.optString("writerChoice"));
    }

    @Test public void groqTimestampsAreRelativeToOriginalAudio() throws Exception {
        JSONObject response=new JSONObject().put("segments",new JSONArray()
                .put(new JSONObject().put("start",1.25).put("text","Primera enseñanza"))
                .put(new JSONObject().put("start",4.5).put("text","Segunda enseñanza")));
        List<GeminiWriter.Line> lines=GroqSpeech.parse(response,300,600);
        assertEquals(2,lines.size());
        assertEquals(301.25,lines.get(0).start,.001);
        assertEquals(304.5,lines.get(1).start,.001);
        assertEquals("Segunda enseñanza",lines.get(1).text);
    }

    @Test public void invalidGroqTimestampsCannotBecomeSavedTranscript() throws Exception {
        JSONObject response=new JSONObject().put("segments",new JSONArray()
                .put(new JSONObject().put("start",9).put("text","Primero"))
                .put(new JSONObject().put("start",2).put("text","Desordenado")));
        try { GroqSpeech.parse(response,300,600); fail("Se aceptaron tiempos desordenados"); }
        catch(java.io.IOException expected) {}
    }
}
