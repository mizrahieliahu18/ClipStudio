package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The bell's list: one notice per finished or failed job. A notice you open or clear is gone for good (its id is
 * remembered, so the same job never brings it back), and the same job never makes two.
 */
final class Notices {
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("notices", Context.MODE_PRIVATE); }

    static synchronized JSONArray all(Context c) {
        try { return new JSONArray(prefs(c).getString("list", "[]")); } catch (Exception e) { return new JSONArray(); }
    }
    /** Notices that arrived since the bell was last opened (the badge); opening it marks them all seen. */
    static int count(Context c) {
        long read = prefs(c).getLong("readAt", 0);
        JSONArray list = all(c); int n = 0;
        for (int i = 0; i < list.length(); i++) if (list.optJSONObject(i) != null && list.optJSONObject(i).optLong("time") > read) n++;
        return n;
    }
    static void markRead(Context c) { prefs(c).edit().putLong("readAt", System.currentTimeMillis()).apply(); }

    /** Independent of the dismissible bell notices; the last measured run remains consultable. */
    static synchronized void rememberTiming(Context c,String id,String title,String elapsed){
        try{
            JSONObject n=new JSONObject().put("id",id).put("title",title).put("text",elapsed);
            prefs(c).edit().putString("lastTiming",n.toString()).apply();
        }catch(Exception ignored){}
    }
    static synchronized JSONObject lastTiming(Context c){
        try{return new JSONObject(prefs(c).getString("lastTiming","{}"));}catch(Exception e){return new JSONObject();}
    }

    /** @param error shown in red. @param job what opening it leads to (the job's data). */
    static synchronized void add(Context c, String id, String title, String text, boolean error, JSONObject job) {
        try {
            JSONArray seen = new JSONArray(prefs(c).getString("seen", "[]"));
            for (int i = 0; i < seen.length(); i++) if (id.equals(seen.optString(i))) return;
            JSONArray list = all(c);
            for (int i = 0; i < list.length(); i++) if (id.equals(list.getJSONObject(i).optString("id"))) return;
            JSONObject n = new JSONObject().put("id", id).put("title", title).put("text", text).put("error", error)
                    .put("time", System.currentTimeMillis()).put("job", job == null ? new JSONObject() : job);
            JSONArray out = new JSONArray().put(n);
            for (int i = 0; i < list.length() && out.length() < 30; i++) out.put(list.get(i));
            prefs(c).edit().putString("list", out.toString()).apply();
        } catch (Exception ignored) { }
    }

    static synchronized void remove(Context c, String id) {
        try {
            JSONArray list = all(c), out = new JSONArray();
            for (int i = 0; i < list.length(); i++) if (!id.equals(list.getJSONObject(i).optString("id"))) out.put(list.get(i));
            JSONArray seen = new JSONArray(prefs(c).getString("seen", "[]")), keep = new JSONArray().put(id);
            for (int i = 0; i < seen.length() && keep.length() < 300; i++) if (!id.equals(seen.optString(i))) keep.put(seen.get(i));
            prefs(c).edit().putString("list", out.toString()).putString("seen", keep.toString()).apply();
        } catch (Exception ignored) { }
    }

    static synchronized void clear(Context c) {
        JSONArray list = all(c);
        for (int i = 0; i < list.length(); i++) remove(c, list.optJSONObject(i) == null ? "" : list.optJSONObject(i).optString("id"));
    }
}
