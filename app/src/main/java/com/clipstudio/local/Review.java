package com.clipstudio.local;

import android.media.MediaPlayer;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * "Revisar": one list with everything in this document that only he can decide, each with how many there are. (It was spread
 * over "Revisar dudas", "Comprobar fidelidad", the red card and a long text.) What he settles goes off the list.
 */
final class Review {
    private Review() { }

    static void open(EditorialActivity a, EditorialProject p, String kind) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); Sheet[] sheet = {null}; boolean word = kind.equals("full");
        Runnable again = () -> { a.renderPaper(); if (p.toReview(kind) > 0) open(a, p, kind); else Snack.show(a, "Ya no queda nada por revisar.", null, null); };
        LinearLayout todo = ReaderKit.list(box, null); int reds = a.redLines().size(), ears = word ? p.openDoubts() : 0;
        JSONObject rv = p.review(kind); String dark = p.unchecked(kind);
        if (ears > 0) row(todo, "Palabras por oír", ears, "No se oyeron claro. Escucha cada una y elige.", () -> { sheet[0].dismiss(); ReviewSheet.show(a, p, () -> a.corrected(again), again); });
        if (reds > 0) row(todo, "Párrafos en rojo", reds, word ? "Dicen algo que no encontré en la clase. Decide si se quedan." : "No cupieron en las hojas que elegiste. Decide si se quedan.", () -> { sheet[0].dismiss(); a.reviewReds(); });
        if (word && size(rv, "missing") > 0) row(todo, "Ideas que pueden faltar", size(rv, "missing"), "Se dijeron en la clase y no las encontré en el Word.", () -> { sheet[0].dismiss(); missing(a, p, again); });
        if (word && size(rv, "quotes") > 0) row(todo, "Citas por comparar", size(rv, "quotes"), "No parecen decir lo que dice el Pasuk.", () -> { sheet[0].dismiss(); quotes(a, p, again); });
        if (word && size(rv, "unheard") > 0) row(todo, "Minutos que no se entendieron", size(rv, "unheard"), "Se oye una voz y no se pudo escribir. Escúchalos.", () -> { sheet[0].dismiss(); unheard(a, p, again); });
        if (word) for (boolean day : new boolean[]{false, true}) { int n = p.echoes(day).size(); if (n > 0) row(todo, day ? "Cosas de aquel día" : "Dicho dos veces", n, day ? "Fechas y avisos que solo valían ese día. Déjalos o cámbialos." : "No quité nada. Decide si se quedan los dos.", () -> { sheet[0].dismiss(); echoes(a, p, day, again); }); }
        if (!word && size(rv, "invented") > 0) row(todo, "Frases por comprobar", size(rv, "invented"), "No las encontré en el Word de esta clase.", () -> { sheet[0].dismiss(); invented(a, p, again); });
        if (todo.getChildCount() == 0 || !dark.isEmpty()) { TextView none = ReaderKit.words(a, dark.isEmpty() ? "No hay nada pendiente." : dark, 16, StudioUi.TEXT, 600); int m = StudioUi.dp(a, 16); none.setPadding(m, m, m, m); todo.addView(none); }
        LinearLayout look = ReaderKit.list(box, "Para consultar");
        StudioUi.item(look, "Comparar con la clase", "Cada parte: cómo quedó escrita y qué se dijo.", () -> { sheet[0].dismiss(); a.reviewSections(); });
        if (word && size(rv, "unsaid") > 0) StudioUi.item(look, "Lugares que quité · " + size(rv, "unsaid"), "Gemini los puso, el Rab no los dijo y no se pudieron comprobar.", () -> {
            StringBuilder b = new StringBuilder(); JSONArray u = rv.optJSONArray("unsaid"); for (int i = 0; i < u.length(); i++) b.append(i > 0 ? "\n" : "").append(u.optString(i));
            new Sheet(a).setTitle("Lugares que quité").setMessage(b).setPositiveButton("Cerrar", null).show(); });
        ScrollView s = new ScrollView(a); s.addView(box); sheet[0] = new Sheet(a).setTitle("Revisar el " + (word ? "Word" : "folleto")).setView(s).setNegativeButton("Cerrar", null); sheet[0].show();
    }
    private static void row(LinearLayout card, String title, int n, String what, Runnable go) { StudioUi.item(card, title + " · " + n, what, go); }
    private static int size(JSONObject rv, String key) { JSONArray a = rv == null ? null : rv.optJSONArray(key); return a == null ? 0 : a.length(); }

    private static void missing(EditorialActivity a, EditorialProject p, Runnable again) {
        List<String[]> all = new ArrayList<>(); JSONArray m = list(p, "missing");
        for (int i = 0; i < m.length(); i++) { JSONObject o = m.optJSONObject(i); if (o == null) o = new JSONObject(); all.add(new String[]{o.optString("time"), o.optString("reason"), o.optString("source"), String.valueOf(seconds(o.optString("time")))}); }
        cards(a, p, "Ideas que pueden faltar", "Oye el momento. Si falta de verdad, agrégala con Editar en el Word.", all, "missing", again);
    }
    private static void quotes(EditorialActivity a, EditorialProject p, Runnable again) {
        List<String[]> all = new ArrayList<>(); JSONArray m = list(p, "quotes");
        for (int i = 0; i < m.length(); i++) { JSONObject o = m.optJSONObject(i); if (o == null) o = new JSONObject(); all.add(new String[]{o.optString("place"), "En el Word: \"" + o.optString("quote") + "\"", o.optString("pasuk"), "-1"}); }
        cards(a, p, "Citas por comparar", "Arriba lo que quedó escrito; abajo, el Pasuk.", all, "quotes", again);
    }
    private static void unheard(EditorialActivity a, EditorialProject p, Runnable again) {
        List<String[]> all = new ArrayList<>(); JSONArray m = list(p, "unheard");
        for (int i = 0; i < m.length(); i++) { JSONArray o = m.optJSONArray(i); double at = o == null ? 0 : o.optDouble(0); all.add(new String[]{"Minuto " + GeminiWriter.clock(at), o == null ? "" : Math.round(o.optDouble(1) - at) + " segundos sin escribir.", "", String.valueOf(at)}); }
        cards(a, p, "Minutos que no se entendieron", "Si dice algo importante, agrégalo con Editar en el Word.", all, "unheard", again);
    }
    private static void invented(EditorialActivity a, EditorialProject p, Runnable again) {
        List<String[]> all = new ArrayList<>(); JSONArray m = list(p, "invented"); for (int i = 0; i < m.length(); i++) all.add(new String[]{"", m.optString(i), "", "-1"});
        cards(a, p, "Frases por comprobar", "Si alguna no es cierta, quítala con Editar en el folleto.", all, "invented", again);
    }
    /** The two places together, or the words of that day. "Ir ahí" leaves him on the paragraph, with its options open. */
    private static void echoes(EditorialActivity a, EditorialProject p, boolean day, Runnable again) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); Sheet[] sheet = {null}; int[] went = {-1}; int[] left = {0};
        TextView h = ReaderKit.words(a, day ? "Quien lo lea en otro año puede confundirse." : "A veces el Rab repite a propósito.", 14, StudioUi.MUTED, 500); h.setPadding(0, 0, 0, StudioUi.dp(a, 12)); box.addView(h);
        for (Echoes.Found f : p.echoes(day)) {
            left[0]++; LinearLayout r = new LinearLayout(a); r.setOrientation(LinearLayout.VERTICAL); int m = StudioUi.dp(a, 14); r.setPadding(m, m, m, m); r.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 16));
            r.addView(ReaderKit.words(a, f.title, 16, StudioUi.TEXT, 700));
            for (String s : new String[]{f.first, f.second}) if (!s.isEmpty()) { TextView t = ReaderKit.words(a, s, 15, s.equals(f.first) ? StudioUi.TEXT : StudioUi.MUTED, 500); t.setLineSpacing(0, 1.15f); t.setPadding(0, StudioUi.dp(a, 8), 0, 0); r.addView(t); }
            LinearLayout b = new LinearLayout(a); LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 48)); bp.topMargin = StudioUi.dp(a, 12);
            TextView go = ReaderKit.pill(a, day ? "Ir ahí" : "Ir al segundo", false, () -> { went[0] = day ? f.line : f.other; sheet[0].dismiss(); }); go.setBackground(StudioUi.shape(a, StudioUi.TRACK, 0, 27)); b.addView(go, new LinearLayout.LayoutParams(0, -1, 1));
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(0, -1, 1); dp.leftMargin = StudioUi.dp(a, 10);
            b.addView(ReaderKit.pill(a, "Está bien así", true, () -> { if (r.getVisibility() == View.GONE) return; try { p.echoSeen(f); } catch (Exception e) { Diag.log("Revisar", e); } r.setVisibility(View.GONE); if (--left[0] == 0) sheet[0].dismiss(); }), dp);
            r.addView(b, bp); LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = StudioUi.dp(a, 10); box.addView(r, rp);
        }
        ScrollView s = new ScrollView(a); s.addView(box); sheet[0] = new Sheet(a).setTitle(day ? "Cosas de aquel día" : "Dicho dos veces").setView(s).setNegativeButton("Cerrar", null); sheet[0].setOnDismissListener(x -> { if (went[0] < 0) again.run(); else a.showLine(went[0]); }); sheet[0].show();
    }
    private static JSONArray list(EditorialProject p, String key) { JSONObject rv = p.review(key.equals("invented") ? "brief" : "full"); JSONArray a = rv == null ? null : rv.optJSONArray(key); return a == null ? new JSONArray() : a; }

    /** Each one: {what, why, the text to compare, the second to hear or -1}. "Ya lo vi" takes it off the list. */
    private static void cards(EditorialActivity a, EditorialProject p, String title, String help, List<String[]> all, String key, Runnable again) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); TextView h = ReaderKit.words(a, help, 14, StudioUi.MUTED, 500); h.setPadding(0, 0, 0, StudioUi.dp(a, 12)); box.addView(h);
        MediaPlayer[] player = {null}; List<String[]> left = new ArrayList<>(all); Sheet[] sheet = {null};
        for (String[] c : all) {
            LinearLayout r = new LinearLayout(a); r.setOrientation(LinearLayout.VERTICAL); int m = StudioUi.dp(a, 14); r.setPadding(m, m, m, m); r.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 16));
            if (!c[0].isEmpty()) r.addView(ReaderKit.words(a, c[0], 16, StudioUi.TEXT, 700));
            for (int k = 1; k < 3; k++) if (!c[k].trim().isEmpty()) { TextView t = ReaderKit.words(a, c[k].trim(), 15, k == 1 ? StudioUi.TEXT : StudioUi.MUTED, 500); t.setLineSpacing(0, 1.15f); t.setTextIsSelectable(true); t.setPadding(0, StudioUi.dp(a, 6), 0, 0); r.addView(t); }
            LinearLayout b = new LinearLayout(a); LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 48)); bp.topMargin = StudioUi.dp(a, 12); double at = Double.parseDouble(c[3]);
            if (at >= 0) { TextView play = ReaderKit.pill(a, "Oír", false, () -> ReviewSheet.play(a, p, at, player)); play.setBackground(StudioUi.shape(a, StudioUi.TRACK, 0, 27)); b.addView(play, new LinearLayout.LayoutParams(0, -1, 1)); }
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(0, -1, 1); if (at >= 0) dp.leftMargin = StudioUi.dp(a, 10);
            b.addView(ReaderKit.pill(a, "Ya lo vi", true, () -> { int i = left.indexOf(c); if (i < 0) return; left.remove(i); try { list(p, key).remove(i); p.save(); } catch (Exception e) { Diag.log("Revisar", e); } r.setVisibility(View.GONE); if (left.isEmpty()) sheet[0].dismiss(); }), dp);
            r.addView(b, bp); LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = StudioUi.dp(a, 10); box.addView(r, rp);
        }
        ScrollView s = new ScrollView(a); s.addView(box); sheet[0] = new Sheet(a).setTitle(title).setView(s).setNegativeButton("Cerrar", null); sheet[0].setOnDismissListener(x -> { ReviewSheet.stop(player); again.run(); }); sheet[0].show();
    }
    /** "00:12:03 a 00:12:40" → 723; -1 when it has no time. */
    static double seconds(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})").matcher(t == null ? "" : t);
        return m.find() ? (m.group(1) == null ? 0 : Integer.parseInt(m.group(1)) * 3600) + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3)) : -1;
    }
}
