package com.clipstudio.local;

import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * "Oír en la clase": a paragraph of the Word, and the moment of the recording it was written from. It plays from there, and
 * shows what the app heard, line by line, so he can compare. A line tapped is played. It costs nothing (no Gemini).
 */
final class HearSheet {
    private HearSheet() { }

    private static final class Said { double a; String text; }
    private static List<Said> said(EditorialProject p) {
        List<Said> out = new ArrayList<>(); JSONArray blocks = p == null ? null : p.state.optJSONArray("blocks");
        for (int i = 0; blocks != null && i < blocks.length(); i++) {
            JSONObject b = blocks.optJSONObject(i); JSONArray timed = b == null ? null : b.optJSONArray("timed");
            for (int k = 0; timed != null && k < timed.length(); k++) {
                JSONObject c = timed.optJSONObject(k); if (c == null || c.optString("text").trim().isEmpty() || !(c.optDouble("a", -1) >= 0)) continue;
                Said s = new Said(); s.a = c.optDouble("a"); s.text = c.optString("text").trim(); out.add(s);
            }
        }
        out.sort((x, y) -> Double.compare(x.a, y.a)); return out;
    }
    /** Whether this Word has the times of its class (a Word opened from a file has none). */
    static boolean can(EditorialProject p) { return !said(p).isEmpty(); }

    private static boolean moved(EditorialProject p) { return p.state.optBoolean("planned"); }
    /** {@code line}: the paragraph's place among the document's lines. */
    static void open(EditorialActivity a, EditorialProject p, String doc, int line, Runnable closed) {
        List<Said> all = said(p); String[] lines = doc.split("\\r?\\n", -1); List<String> paras = new ArrayList<>(); int mine = -1;
        for (int i = 0; i < lines.length; i++) { String l = lines[i].trim(); if (l.isEmpty() || WordText.level(l) > 0) continue; if (i == line) mine = paras.size(); paras.add(WordText.marksOff(l.replaceFirst("^!! ", ""))); }
        if (mine < 0 || all.isEmpty()) return;
        double[] at = new double[all.size()]; String[] text = new String[at.length]; for (int i = 0; i < at.length; i++) { at[i] = all.get(i).a; text[i] = all.get(i).text; }
        int me = mine;
        // A long class takes a moment to go through.
        new Thread(() -> {
            double[][] found = null; try { found = HeardAt.find(at, text, paras.toArray(new String[0]), moved(p)); } catch (Exception e) { Diag.log("Oír en la clase", e); }
            double[][] f = found; a.runOnUiThread(() -> { if (!a.isFinishing()) show(a, p, paras.get(me), at, text, f, me, closed); });
        }, "hear-at").start();
    }

    private static void show(EditorialActivity a, EditorialProject p, String para, double[] at, String[] text, double[][] found, int me, Runnable closed) {
        double[] here = found == null ? null : found[me]; boolean sure = here != null; double from = 0;
        if (sure) from = here[0];
        else for (int k = me - 1; found != null && k >= 0; k--) if (found[k] != null) { from = found[k][1]; break; }
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        if (!sure) { TextView no = ReaderKit.words(a, "No encontré dónde se dijo esto. Te dejo donde termina el párrafo anterior.", 14, StudioUi.ALERT, 600); no.setPadding(0, 0, 0, StudioUi.dp(a, 10)); box.addView(no); }
        TextView wrote = ReaderKit.words(a, para.length() > 260 ? para.substring(0, 260).trim() + "…" : para, 14, StudioUi.MUTED, 500); wrote.setLineSpacing(0, 1.15f); wrote.setPadding(0, 0, 0, StudioUi.dp(a, 12)); box.addView(wrote);

        // What was heard: the stretch itself, and half a minute around it, fainter.
        LinearLayout heard = new LinearLayout(a); heard.setOrientation(LinearLayout.VERTICAL); List<TextView> rows = new ArrayList<>(); List<Double> times = new ArrayList<>();
        double lo = from - 30, hi = (sure ? here[1] : from + 30) + 30; int[] firstRow = {0};
        Player player = new Player(a, p);
        for (int i = 0; i < at.length; i++) {
            if (at[i] < lo || at[i] > hi) continue;
            boolean in = sure && at[i] >= here[0] && at[i] < here[1]; double t = at[i];
            SpannableStringBuilder b = new SpannableStringBuilder(GeminiWriter.clock(t)).append("   "); int cut = b.length(); b.append(text[i]);
            b.setSpan(new android.text.style.ForegroundColorSpan(StudioUi.MUTED), 0, cut, 0); b.setSpan(new android.text.style.RelativeSizeSpan(.8f), 0, cut, 0);
            TextView v = ReaderKit.words(a, "", 16, in ? StudioUi.TEXT : StudioUi.MUTED, 500); v.setText(b); v.setLineSpacing(0, 1.12f); v.setPadding(StudioUi.dp(a, 8), StudioUi.dp(a, 7), StudioUi.dp(a, 8), StudioUi.dp(a, 7));
            v.setOnClickListener(x -> player.from(t)); if (t < from) firstRow[0] = rows.size() + 1; rows.add(v); times.add(t); heard.addView(v);
        }
        ScrollView s = new ScrollView(a); s.addView(heard); s.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 16)); int m = StudioUi.dp(a, 6); s.setPadding(m, m, m, m);
        box.addView(s, new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 260)));

        TextView[] play = new TextView[1]; LinearLayout keys = new LinearLayout(a); keys.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = ReaderKit.pill(a, "Atrás 10 s", false, () -> player.move(-10)), next = ReaderKit.pill(a, "Adelante 10 s", false, () -> player.move(10));
        play[0] = ReaderKit.pill(a, "Oír", true, player::toggle);
        for (TextView k : new TextView[]{back, next}) { k.setTextSize(13); k.setPadding(0, 0, 0, 0); k.setBackground(StudioUi.shape(a, StudioUi.TRACK, 0, 27)); }
        int h = StudioUi.dp(a, 50); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, h, 1), c = new LinearLayout.LayoutParams(0, h, 1), r = new LinearLayout.LayoutParams(0, h, 1); c.leftMargin = c.rightMargin = StudioUi.dp(a, 8);
        keys.addView(back, l); keys.addView(play[0], c); keys.addView(next, r); LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(-1, -2); kp.topMargin = StudioUi.dp(a, 12); box.addView(keys, kp);

        int[] lit = {-1};
        player.tell = () -> {
            play[0].setText(player.playing() ? "Pausar" : "Oír"); double now = player.now(); int k = -1; for (int i = 0; i < times.size(); i++) if (times.get(i) <= now + .2) k = i;
            if (k == lit[0]) return; if (lit[0] >= 0) rows.get(lit[0]).setBackground(null); lit[0] = k;
            if (k >= 0) { TextView v = rows.get(k); v.setBackground(StudioUi.shape(a, StudioUi.TRACK, 0, 10)); if (player.playing()) s.smoothScrollTo(0, Math.max(0, v.getTop() - s.getHeight() / 3)); }
        };
        Sheet sheet = new Sheet(a).setTitle(sure ? "Minuto " + GeminiWriter.clock(from) : "Oír en la clase").setView(box).setNegativeButton("Cerrar", null);
        sheet.setOnDismissListener(x -> { player.close(); if (closed != null) closed.run(); }); sheet.show();
        s.post(() -> { if (firstRow[0] < rows.size()) s.scrollTo(0, Math.max(0, rows.get(firstRow[0]).getTop() + m)); });
        player.start(Math.max(0, from - 1.5));
    }

    /** The recording kept in the phone, played from any second for as long as he wants. */
    private static final class Player {
        private final EditorialActivity a; private MediaPlayer m; private boolean ready, gone; private double at; private final Handler tick = new Handler(Looper.getMainLooper()); Runnable tell = () -> { }; private final EditorialProject p;
        Player(EditorialActivity a, EditorialProject p) { this.a = a; this.p = p; }
        void start(double t) {
            at = t; Uri uri = ReviewSheet.recording(p);
            if (uri == null) { Snack.show(a, "El audio de esta clase ya no está en el teléfono. Abajo queda lo que se oyó.", null, null); tell.run(); return; }
            try {
                m = new MediaPlayer(); m.setDataSource(a, uri); m.setOnCompletionListener(x -> tell.run());
                m.setOnErrorListener((x, w, e) -> { ready = false; if (!gone) Snack.show(a, "No se pudo reproducir el audio.", null, null); return true; });
                m.setOnPreparedListener(x -> { if (gone) return; ready = true; from(at); }); m.prepareAsync();
            } catch (Exception e) { Diag.log("Oír en la clase", e); Snack.show(a, "No se pudo reproducir el audio.", null, null); }
        }
        boolean playing() { return ready && m.isPlaying(); }
        double now() { return ready ? m.getCurrentPosition() / 1000.0 : at; }
        /** By the exact second: the usual seek of some formats lands several seconds away. */
        void from(double t) { at = Math.max(0, t); if (!ready) return; m.seekTo((long) (at * 1000), MediaPlayer.SEEK_CLOSEST); m.start(); tick.removeCallbacks(beat); tick.post(beat); }
        void move(double by) { from(now() + by); }
        void toggle() { if (!ready) return; if (m.isPlaying()) m.pause(); else m.start(); tell.run(); tick.removeCallbacks(beat); tick.post(beat); }
        private final Runnable beat = new Runnable() { @Override public void run() { if (gone) return; tell.run(); if (playing()) tick.postDelayed(this, 300); } };
        void close() { gone = true; ready = false; tick.removeCallbacksAndMessages(null); if (m != null) try { m.release(); } catch (Exception ignored) { } m = null; }
    }
}
