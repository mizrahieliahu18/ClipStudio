package com.clipstudio.local;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Unfinished "Nuevo proyecto" forms the user chose to keep. Shown in Proyectos with a grey "Borrador" cover. */
final class CreateDrafts {
    private static final String PREFS = "createDrafts";

    static List<JSONObject> all(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i));
        } catch (Exception ignored) { }
        out.sort((x, y) -> Long.compare(y.optLong("created"), x.optLong("created")));
        return out;
    }

    static void save(Context c, JSONObject draft) {
        List<JSONObject> list = all(c);
        list.removeIf(d -> d.optString("id").equals(draft.optString("id")));
        list.add(draft);
        write(c, list);
    }

    static void delete(Context c, String id) {
        if (id == null) return;
        List<JSONObject> list = all(c);
        list.removeIf(d -> d.optString("id").equals(id));
        write(c, list);
    }

    private static void write(Context c, List<JSONObject> list) {
        JSONArray a = new JSONArray();
        for (JSONObject d : list) a.put(d);
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", a.toString()).apply();
    }

    /** YouTube's own title for a link (oEmbed, no key). Blocking; null if offline or not found. */
    static String youtubeTitle(String url) {
        try {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(
                    "https://www.youtube.com/oembed?format=json&url=" + java.net.URLEncoder.encode(url.trim(), "UTF-8")).openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(8000);
            if (h.getResponseCode() != 200) return null;
            try (java.io.InputStream in = h.getInputStream()) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                String t = new JSONObject(b.toString("UTF-8")).optString("title").trim();
                return t.isEmpty() ? null : t;
            }
        } catch (Exception e) { return null; }
    }
}
