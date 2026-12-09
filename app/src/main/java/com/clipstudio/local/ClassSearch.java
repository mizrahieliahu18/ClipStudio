package com.clipstudio.local;

import android.app.Activity;
import android.content.Intent;
import android.util.AtomicFile;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * "Buscar en mis clases": a word or name ("Herzl", "teshubá") across everything the Rab said in every class, with the
 * class and the minute. Accents and capitals do not matter. Tapping a result opens that class.
 */
final class ClassSearch {
    private ClassSearch() { }

    static final class Hit { String title; File folder; double t; String line; }

    static String norm(String s) { return FuzzyTerms.strip(s.toLowerCase(Locale.ROOT)); }

    /** Every line that contains the words searched for, newest classes first (at most 200). */
    static List<Hit> find(Activity a, String query) {
        List<Hit> out = new ArrayList<>();
        String q = norm(query.trim());
        if (q.length() < 2) return out;
        for (EditorialProject.Summary s : EditorialProject.summaries(a)) {
            try {
                JSONObject data = new JSONObject(new String(new AtomicFile(new File(s.folder, "project.json")).readFully(), StandardCharsets.UTF_8));
                JSONArray blocks = data.optJSONArray("blocks");
                if (blocks == null) continue;
                for (int i = 0; i < blocks.length(); i++) {
                    JSONArray timed = blocks.getJSONObject(i).optJSONArray("timed");
                    if (timed == null) continue;
                    for (int k = 0; k < timed.length(); k++) {
                        JSONObject cue = timed.getJSONObject(k);
                        String text = cue.optString("text");
                        if (!norm(text).contains(q)) continue;
                        Hit h = new Hit(); h.title = s.title.isEmpty() ? "Clase sin título" : s.title; h.folder = s.folder;
                        h.t = cue.optDouble("a"); h.line = text;
                        out.add(h);
                        if (out.size() >= 200) return out;
                    }
                }
            } catch (Exception ignored) { }
        }
        return out;
    }

    static void show(Activity a) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        EditText field = StudioUi.edit(a);
        field.setHint("Una palabra o un nombre"); field.setSingleLine(true);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        box.addView(field);
        LinearLayout results = new LinearLayout(a); results.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(a); scroll.addView(results);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 420)); sp.topMargin = StudioUi.dp(a, 10);
        box.addView(scroll, sp);
        Runnable run = () -> {
            String q = field.getText().toString();
            results.removeAllViews();
            TextView wait = new TextView(a); wait.setText("Buscando…"); wait.setTextColor(StudioUi.MUTED); results.addView(wait);
            new Thread(() -> {
                List<Hit> hits = find(a, q);
                a.runOnUiThread(() -> {
                    results.removeAllViews();
                    if (hits.isEmpty()) { TextView none = new TextView(a); none.setText("No aparece en ninguna clase."); none.setTextColor(StudioUi.MUTED); results.addView(none); return; }
                    TextView count = new TextView(a); count.setTextColor(StudioUi.MUTED); count.setTextSize(13);
                    count.setText(hits.size() + (hits.size() == 1 ? " vez" : " veces") + (hits.size() >= 200 ? " (las primeras 200)" : ""));
                    results.addView(count);
                    for (Hit h : hits) {
                        TextView row = new TextView(a);
                        int s = (int) Math.max(0, h.t);
                        row.setText(h.title + " · " + (s / 3600 > 0 ? s / 3600 + ":" : "") + String.format(Locale.ROOT, "%02d:%02d", s / 60 % 60, s % 60) + "\n" + h.line);
                        row.setTextColor(StudioUi.TEXT); row.setTextSize(14);
                        row.setPadding(StudioUi.dp(a, 12), StudioUi.dp(a, 10), StudioUi.dp(a, 12), StudioUi.dp(a, 10));
                        row.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 12));
                        row.setOnClickListener(v -> a.startActivity(new Intent(a, EditorialActivity.class).putExtra("completedFolder", h.folder.getName())));
                        StudioUi.pressable(row);
                        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.topMargin = StudioUi.dp(a, 8);
                        results.addView(row, rp);
                    }
                });
            }).start();
        };
        field.setOnEditorActionListener((v, id, e) -> { run.run(); return true; });
        new Sheet(a).setTitle("Buscar en mis clases").setView(box).setPositiveManual("Buscar", run).show();
    }
}
