package com.clipstudio.local;

import java.io.IOException;
import org.json.*;

/** Repairs only invalid map rows. The original transcript is never edited or replaced. */
final class EditorialMapRecovery {
    interface Analyze { JSONObject run(JSONArray input) throws Exception; }
    interface Save { void run() throws Exception; }
    private EditorialMapRecovery() {}

    static boolean valid(JSONObject original, JSONObject row) {
        if(original==null||row==null||row.optInt("id",-1)!=original.optInt("id",-2))return false;
        String kind=row.optString("kind");
        if(!kind.equals("contenido")&&!kind.equals("circunstancial")&&!kind.equals("duda"))return false;
        JSONArray items=row.optJSONArray("items");
        if(items==null || ("contenido".equals(kind)&&items.length()==0))return false;
        if(row.optBoolean("unresolved")&&(!"duda".equals(kind)||items.length()!=0))return false;
        for(int j=0;j<items.length();j++){
            JSONObject item=items.optJSONObject(j);
            if(item==null || !EditorialProtocol.literal(original.optString("text"),item.optString("quote"))
                    || item.optString("idea").trim().isEmpty())return false;
        }
        return true;
    }
    private static JSONObject find(JSONArray rows,int id){
        JSONObject found=null;
        if(rows!=null)for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);
            if(r!=null&&r.optInt("id",-1)==id){if(found!=null)return null;found=r;}
        }
        return found;
    }
    static JSONObject recover(JSONArray input,JSONObject candidate,JSONObject saved,Analyze analyze,Save save) throws Exception {
        JSONArray rows=candidate==null?null:candidate.optJSONArray("blocks");
        // Save every valid row before the next API call: a pause cannot lose that work.
        for(int i=0;i<input.length();i++){
            JSONObject original=input.getJSONObject(i);
            String id=String.valueOf(original.getInt("id"));
            JSONObject existing=saved.optJSONObject(id);
            if(valid(original,existing))continue;
            saved.remove(id);
            JSONObject row=find(rows,original.getInt("id"));
            if(valid(original,row)&&!row.optBoolean("unresolved"))saved.put(id,row);
        }
        save.run();
        for(int i=0;i<input.length();i++){
            JSONObject original=input.getJSONObject(i);
            String id=String.valueOf(original.getInt("id"));
            if(valid(original,saved.optJSONObject(id)))continue;
            JSONObject repaired=null;
            for(int attempt=0;attempt<2;attempt++){
                // A connection/quota error propagates. A structurally invalid reply can be corrected locally.
                JSONObject answer;
                try { answer=analyze.run(new JSONArray().put(original)); }
                catch(JSONException malformed) { continue; }
                JSONArray returned=answer==null?null:answer.optJSONArray("blocks");
                JSONObject row=find(returned,original.getInt("id"));
                if(returned!=null&&returned.length()==1&&valid(original,row)&&!row.optBoolean("unresolved")){
                    repaired=row;break;
                }
            }
            if(repaired==null)repaired=new JSONObject().put("id",original.getInt("id"))
                    .put("kind","duda").put("items",new JSONArray()).put("unresolved",true);
            saved.put(id,repaired);save.run();
        }
        JSONArray result=new JSONArray();
        for(int i=0;i<input.length();i++){
            JSONObject original=input.getJSONObject(i);
            JSONObject row=saved.optJSONObject(String.valueOf(original.getInt("id")));
            if(!valid(original,row))throw new IOException("No se pudo recuperar el bloque "+original.getInt("id"));
            result.put(row);
        }
        return new JSONObject().put("blocks",result);
    }
    static JSONArray unresolved(JSONObject map) throws JSONException {
        JSONArray ids=new JSONArray(), rows=map.getJSONArray("blocks");
        for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).optBoolean("unresolved"))ids.put(rows.getJSONObject(i).getInt("id"));
        return ids;
    }
}
