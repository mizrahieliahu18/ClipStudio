package com.clipstudio.local;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class EditorialMapRecoveryTest {
    static JSONObject source(int id,String text)throws Exception{return new JSONObject().put("id",id).put("text",text);}
    static JSONObject row(int id,String quote)throws Exception{return new JSONObject().put("id",id).put("kind","contenido")
            .put("items",new JSONArray().put(new JSONObject().put("quote",quote).put("idea","Enseñanza del bloque")));}
    static JSONObject map(JSONObject... rows)throws Exception{
        JSONArray array=new JSONArray();for(JSONObject row:rows)array.put(row);
        return new JSONObject().put("blocks",array);
    }
    @Test public void repairsOnlyInvalidRowAndPreservesSource()throws Exception{
        JSONArray input=new JSONArray().put(source(7,"La gratitud se expresa con acciones.")).put(source(8,"El respeto empieza en casa."));
        String original=input.toString();
        JSONObject good=row(7,"La gratitud se expresa");
        JSONObject candidate=map(good,row(8,"La gratitud se expresa"));
        AtomicInteger requests=new AtomicInteger(),saves=new AtomicInteger();
        JSONObject saved=new JSONObject();
        JSONObject result=EditorialMapRecovery.recover(input,candidate,saved,one->{
            assertEquals(1,one.length());assertEquals(8,one.getJSONObject(0).getInt("id"));
            assertTrue(saved.has("7"));requests.incrementAndGet();return map(row(8,"El respeto empieza en casa"));
        },()->{saves.incrementAndGet();});
        EditorialProject.validateMap(input,result);
        assertEquals(1,requests.get());assertTrue(saves.get()>=2);
        assertEquals(good.toString(),result.getJSONArray("blocks").getJSONObject(0).toString());
        assertEquals(original,input.toString());
        assertEquals(0,EditorialMapRecovery.unresolved(result).length());
    }
    @Test public void persistentlyUnsupportedQuoteIsNotAccepted()throws Exception{
        JSONArray input=new JSONArray().put(source(12,"No cambiar las palabras de la fuente."));
        AtomicInteger attempts=new AtomicInteger();
        JSONObject result=EditorialMapRecovery.recover(input,map(row(12,"Enseñanza que nunca se dijo")),new JSONObject(),one->{
            attempts.incrementAndGet();return map(row(12,"Enseñanza que nunca se dijo"));
        },()->{});
        JSONObject actual=result.getJSONArray("blocks").getJSONObject(0);
        assertEquals(2,attempts.get());assertEquals("duda",actual.getString("kind"));
        assertEquals(0,actual.getJSONArray("items").length());assertTrue(actual.getBoolean("unresolved"));
        assertEquals(12,EditorialMapRecovery.unresolved(result).getInt(0));
        EditorialProject.validateMap(input,result);
    }
    @Test public void interruptionAndQuotaKeepValidRowsAndResumeOnlyMissing()throws Exception{
        JSONArray input=new JSONArray().put(source(3,"Una enseñanza que permanece.")).put(source(4,"Otra enseñanza que debe conservarse."));
        JSONObject candidate=map(row(3,"Una enseñanza que permanece"),row(4,"Cita inexistente"));
        JSONObject saved=new JSONObject();
        try{EditorialMapRecovery.recover(input,candidate,saved,one->{throw new IOException("HTTP 429");},()->{});fail("No debe ocultar una cuota agotada");}
        catch(IOException expected){assertEquals("HTTP 429",expected.getMessage());}
        assertTrue(saved.has("3"));assertFalse(saved.has("4"));
        JSONObject result=EditorialMapRecovery.recover(input,candidate,saved,one->{
            assertEquals(4,one.getJSONObject(0).getInt("id"));return map(row(4,"Otra enseñanza que debe conservarse"));
        },()->{});
        EditorialProject.validateMap(input,result);
    }
    @Test public void strictValidatorRejectsInventedOrWrongBlockEvidence()throws Exception{
        JSONArray input=new JSONArray().put(source(2,"Una fuente literal y completa."));
        try{EditorialProject.validateMap(input,map(row(2,"Una fuente distinta y completa")));fail("Cita alterada");}
        catch(IOException expected){}
    }
}
