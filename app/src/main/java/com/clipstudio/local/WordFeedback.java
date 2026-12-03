package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 👍/👎 on a written Word, with an optional note ("faltó la cita", "nombre mal escrito"). The notes are
 * passed as instructions to the next Word, with Gemini and with the phone's AI. Stays on the device.
 */
final class WordFeedback {
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("feedback", Context.MODE_PRIVATE); }

    static int vote(Context c, String project) {
        try { return new JSONObject(prefs(c).getString("word:" + project, "{}")).optInt("vote", 0); } catch (Exception e) { return 0; }
    }

    static void rate(Context c, String project, int vote, String note) {
        try {
            JSONObject o = new JSONObject();
            o.put("vote", vote); o.put("note", note == null ? "" : note.trim()); o.put("at", System.currentTimeMillis());
            prefs(c).edit().putString("word:" + project, o.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** The most recent notes, newest first, as short instructions. Empty when there are none. */
    static String hints(Context c) {
        java.util.List<JSONObject> notes = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            if (!e.getKey().startsWith("word:")) continue;
            try { JSONObject o = new JSONObject(String.valueOf(e.getValue())); if (!o.optString("note").isEmpty()) notes.add(o); }
            catch (Exception ignored) { }
        }
        notes.sort((x, y) -> Long.compare(y.optLong("at"), x.optLong("at")));
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Math.min(8, notes.size()); i++) s.append("- ").append(notes.get(i).optString("note")).append('\n');
        return s.length() == 0 ? "" : "Correcciones que esta persona pidió en Words anteriores (tenlas en cuenta):\n" + s;
    }

    /** One short line for the phone's small AI: only the first notes, so its instruction stays short. */
    static String shortHints(Context c) {
        String h = hints(c);
        if (h.isEmpty()) return "";
        String body = h.substring(h.indexOf('\n') + 1).replace('\n', ' ').replace("- ", "").trim();
        return body.length() > 260 ? body.substring(0, 260) : body;
    }

}
