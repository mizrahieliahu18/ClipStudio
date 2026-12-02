package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 👍/👎 on clips. The ratings teach the clip picker what this person likes. Stays on the device. */
final class ClipFeedback {
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("feedback", Context.MODE_PRIVATE); }

    static int vote(Context c, String clip) {
        try { return new JSONObject(prefs(c).getString(clip, "{}")).optInt("vote", 0); } catch (Exception e) { return 0; }
    }

    /** vote: 1 good, -1 bad, 0 clear. */
    static void rate(Context c, String clip, Bundle state, int vote) {
        if (vote == 0) { prefs(c).edit().remove(clip).apply(); return; }
        try {
            double a = Double.parseDouble(state.getString("start", "0")), b = Double.parseDouble(state.getString("end", "0"));
            StringBuilder text = new StringBuilder();
            for (Captions.Cue q : Captions.parse(state.getString("caption", ""), b - a)) {
                if (text.length() > 0) text.append(' ');
                text.append(q.text);
                if (text.length() > 280) break;
            }
            JSONObject o = new JSONObject();
            o.put("vote", vote); o.put("text", text.toString()); o.put("seconds", Math.round(b - a));
            o.put("at", System.currentTimeMillis());
            prefs(c).edit().putString(clip, o.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** A few recent examples for the picker's prompt; empty when there are no ratings yet. */
    static String hints(Context c) {
        List<JSONObject> good = new ArrayList<>(), bad = new ArrayList<>();
        for (Map.Entry<String, ?> e : prefs(c).getAll().entrySet()) {
            try {
                JSONObject o = new JSONObject(String.valueOf(e.getValue()));
                if (o.optString("text").trim().isEmpty()) continue;
                (o.optInt("vote") > 0 ? good : bad).add(o);
            } catch (Exception ignored) { }
        }
        java.util.Comparator<JSONObject> recent = (x, y) -> Long.compare(y.optLong("at"), x.optLong("at"));
        good.sort(recent); bad.sort(recent);
        StringBuilder s = new StringBuilder();
        if (!good.isEmpty()) {
            s.append("A esta persona LE GUSTARON clips como estos (busca momentos parecidos en estilo y tipo de idea):\n");
            for (int i = 0; i < Math.min(6, good.size()); i++) s.append("- (").append(good.get(i).optInt("seconds")).append(" s) ").append(good.get(i).optString("text")).append('\n');
        }
        if (!bad.isEmpty()) {
            s.append("NO LE GUSTARON clips como estos (evita momentos parecidos):\n");
            for (int i = 0; i < Math.min(6, bad.size()); i++) s.append("- (").append(bad.get(i).optInt("seconds")).append(" s) ").append(bad.get(i).optString("text")).append('\n');
        }
        return s.toString();
    }
}
