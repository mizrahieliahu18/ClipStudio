package com.clipstudio.local;

import android.app.Activity;
import android.media.MediaPlayer;
import android.net.Uri;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * "Revisar dudas": only the spots where the two ears did not agree. Each one plays its own seconds of the class, and
 * is settled with one tap (leave it, take the other version) or a correction typed in. A correction goes into the
 * transcript and into the dictionary, so the next classes already come out right: the app learns from each review.
 */
final class ReviewSheet {
    private ReviewSheet() { }

    /** Calls {@code changed} when anything was corrected, so the Word can be written again. */
    static void show(Activity a, EditorialProject project, Runnable changed) {
        JSONArray doubts = project.state.optJSONArray("doubts");
        if (doubts == null || doubts.length() == 0) {
            String why = project.state.optString("secondEar", project.state.optString("crossChecked", ""));
            Snack.show(a, why.isEmpty() ? "Las dudas salen al oír la clase dos veces. Esta es de antes: rehazla para tenerlas."
                    : why.equals("ok") ? "No quedan dudas por revisar." : "No se pudo comparar: " + why, null, null);
            return;
        }
        final MediaPlayer[] player = new MediaPlayer[1];
        final boolean[] edited = {false};
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        TextView help = new TextView(a);
        help.setText("Lo que un oído escuchó distinto que el otro. Toca Oír para escuchar ese momento. Lo que corrijas se guarda en tu diccionario para las próximas clases.");
        help.setTextColor(StudioUi.MUTED); help.setTextSize(13); help.setPadding(0, 0, 0, StudioUi.dp(a, 10));
        box.addView(help);
        final Sheet[] sheet = new Sheet[1];
        for (int i = 0; i < doubts.length(); i++) {
            JSONObject d = doubts.optJSONObject(i);
            if (d == null || d.optBoolean("done")) continue;
            LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(StudioUi.dp(a, 12), StudioUi.dp(a, 10), StudioUi.dp(a, 12), StudioUi.dp(a, 10));
            row.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 12));
            TextView what = new TextView(a);
            String theirs = d.optString("theirs");
            what.setText(clock(d.optDouble("t")) + "   «" + d.optString("ours") + "»" + (theirs.isEmpty() ? "" : "\nOtro oído: «" + theirs + "»"));
            what.setTextColor(StudioUi.TEXT); what.setTextSize(15);
            row.addView(what);
            LinearLayout buttons = new LinearLayout(a);
            Button play = button(a, "Oír", false), keep = button(a, "Dejar", false),
                    other = button(a, "Usar la otra", false), fix = button(a, "Corregir", true);
            add(a, buttons, play); add(a, buttons, keep);
            if (!theirs.isEmpty()) add(a, buttons, other);
            add(a, buttons, fix);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2); bp.topMargin = StudioUi.dp(a, 8);
            row.addView(buttons, bp);
            Runnable gone = () -> { row.setVisibility(android.view.View.GONE); };
            play.setOnClickListener(v -> play(a, project, d.optDouble("t"), player));
            keep.setOnClickListener(v -> { settle(project, d, null); gone.run(); });
            other.setOnClickListener(v -> { if (settle(project, d, theirs)) edited[0] = true; gone.run(); });
            fix.setOnClickListener(v -> {
                EditText field = StudioUi.edit(a);
                field.setText(theirs.isEmpty() ? d.optString("ours") : theirs);
                field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                new Sheet(a).setTitle("¿Qué se dijo?").setMessage("Se oyó «" + d.optString("ours") + "».").setView(field)
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Guardar", (x, y) -> {
                            String said = field.getText().toString().trim();
                            if (said.isEmpty()) return;
                            if (settle(project, d, said)) edited[0] = true;
                            learn(a, project, d.optString("ours"), said);
                            int more = everywhere(project, d.optString("ours"), said);
                            if (more > 0) { edited[0] = true; Snack.show(a, "Corregido también en " + more + (more == 1 ? " lugar más." : " lugares más."), null, null); }
                            gone.run();
                        }).show();
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = StudioUi.dp(a, 8);
            box.addView(row, rp);
        }
        ScrollView scroll = new ScrollView(a); scroll.addView(box);
        sheet[0] = new Sheet(a).setTitle("Revisar dudas").setView(scroll)
                .setPositiveButton("Listo", (x, y) -> {
                    stop(player);
                    if (edited[0]) changed.run();
                });
        sheet[0].setOnDismissListener(x -> stop(player));
        sheet[0].show();
    }

    private static Button button(Activity a, String text, boolean primary) {
        Button b = new Button(a); b.setText(text); b.setAllCaps(false); StudioUi.button(b, primary); StudioUi.pressable(b); return b;
    }
    private static void add(Activity a, LinearLayout row, Button b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.rightMargin = StudioUi.dp(a, 6); row.addView(b, p);
    }
    private static String clock(double s) { int t = (int) Math.max(0, s); return (t / 3600 > 0 ? t / 3600 + ":" : "") + String.format(java.util.Locale.ROOT, "%02d:%02d", t / 60 % 60, t % 60); }

    /** Puts the answer into the transcript line (or leaves it) and marks the doubt settled. */
    private static boolean settle(EditorialProject p, JSONObject d, String said) {
        boolean changed = false;
        try {
            if (said != null && !said.equals(d.optString("ours"))) {
                JSONArray blocks = p.state.getJSONArray("blocks");
                JSONObject block = blocks.getJSONObject(d.optInt("block"));
                JSONArray timed = block.optJSONArray("timed");
                String ours = d.optString("ours");
                double t = d.optDouble("t");
                if (timed != null) for (int k = 0; k < timed.length(); k++) {
                    JSONObject cue = timed.getJSONObject(k);
                    if (Math.abs(cue.optDouble("a") - t) > .01 || !cue.optString("text").contains(ours)) continue;
                    cue.put("text", cue.optString("text").replace(ours, said));
                    block.put("raw", block.optString("raw").replace(ours, said));
                    changed = true;
                    break;
                }
            }
            d.put("done", true);
            p.save();
        } catch (Exception ignored) { }
        return changed;
    }

    /**
     * The same misheard word, put right everywhere else in this class too (and its other doubts settled). Only for
     * words that are not ordinary Spanish: correcting one "todo" must never change every "todo" of the class.
     */
    private static int everywhere(EditorialProject p, String heard, String said) {
        if (heard.contains("[inaudible]") || heard.isEmpty() || said.isEmpty() || heard.equals(said) || heard.split("\\s+").length > 3) return 0;
        boolean foreign = false;
        for (String w : heard.split("\\s+")) if (w.length() >= 4 && !SoundAlike.isSpanish(w)) foreign = true;
        if (!foreign) return 0;
        java.util.regex.Pattern word = java.util.regex.Pattern.compile("(?<![\\p{L}\\p{M}])" + java.util.regex.Pattern.quote(heard) + "(?![\\p{L}\\p{M}])",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
        int count = 0;
        try {
            JSONArray blocks = p.state.getJSONArray("blocks");
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject block = blocks.getJSONObject(i);
                JSONArray timed = block.optJSONArray("timed");
                if (timed != null) for (int k = 0; k < timed.length(); k++) {
                    JSONObject cue = timed.getJSONObject(k);
                    java.util.regex.Matcher m = word.matcher(cue.optString("text"));
                    int n = 0; while (m.find()) n++;
                    if (n > 0) { cue.put("text", word.matcher(cue.optString("text")).replaceAll(java.util.regex.Matcher.quoteReplacement(said))); count += n; }
                }
                block.put("raw", word.matcher(block.optString("raw")).replaceAll(java.util.regex.Matcher.quoteReplacement(said)));
            }
            JSONArray doubts = p.state.optJSONArray("doubts");
            if (doubts != null) for (int i = 0; i < doubts.length(); i++) {
                JSONObject d = doubts.getJSONObject(i);
                if (!d.optBoolean("done") && d.optString("ours").equalsIgnoreCase(heard)) d.put("done", true);
            }
            p.save();
        } catch (Exception ignored) { }
        // The spot just corrected was already counted by settle().
        return Math.max(0, count);
    }

    /** The correction goes into the dictionary (the class's and the app's), so it comes out right next time. */
    private static void learn(Activity a, EditorialProject p, String heard, String said) {
        if (heard.contains("[inaudible]") || heard.isEmpty() || heard.equalsIgnoreCase(said) || heard.split("\\s+").length > 3) return;
        // Only what is not ordinary Spanish: "de" → "la" would spoil every class.
        boolean foreign = false;
        for (String w : heard.split("\\s+")) if (w.length() >= 4 && !SoundAlike.isSpanish(w)) foreign = true;
        if (!foreign) return;
        String rule = heard + "=" + said;
        try {
            android.content.SharedPreferences prefs = a.getSharedPreferences("MainActivity", Activity.MODE_PRIVATE);
            String all = prefs.getString("dictionary", "");
            if (!("\n" + all + "\n").contains("\n" + rule + "\n")) prefs.edit().putString("dictionary", (all.trim().isEmpty() ? "" : all.trim() + "\n") + rule).apply();
            String mine = p.state.optString("dictionary");
            if (!("\n" + mine + "\n").contains("\n" + rule + "\n")) p.state.put("dictionary", (mine.trim().isEmpty() ? "" : mine.trim() + "\n") + rule);
            p.save();
        } catch (Exception ignored) { }
    }

    private static void play(Activity a, EditorialProject p, double t, MediaPlayer[] player) {
        stop(player);
        File audio = new File(p.folder, "conference.audio"), local = new File(p.folder, "local.media");
        Uri uri = audio.isFile() ? Uri.fromFile(audio) : local.isFile() ? Uri.fromFile(local) : p.state.optBoolean("youtube") ? null : Uri.parse(p.key);
        if (uri == null) { Snack.show(a, "El audio de esta clase ya no está en el teléfono.", null, null); return; }
        try {
            MediaPlayer m = new MediaPlayer();
            m.setDataSource(a, uri);
            m.setOnPreparedListener(x -> { x.seekTo((int) Math.max(0, (t - 1.5) * 1000)); x.start(); });
            m.prepareAsync();
            player[0] = m;
            // About eight seconds: the spot and a little around it.
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> { if (player[0] == m) stop(player); }, 9000);
        } catch (Exception e) { Snack.show(a, "No se pudo reproducir: " + e.getMessage(), null, null); }
    }

    private static void stop(MediaPlayer[] player) {
        MediaPlayer m = player[0]; player[0] = null;
        if (m != null) try { m.release(); } catch (Exception ignored) { }
    }
}
