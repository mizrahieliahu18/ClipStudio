package com.clipstudio.local;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The same page written in three ways, one at a time and read like the book, without saying which is which: he chooses by how
 * it sounds. Changing from one to another keeps the place, so the same passage can be compared.
 */
final class ThreeWays {
    private ThreeWays() { }
    static final String[] NAMES = {"Primera", "Segunda", "Tercera"};

    static void open(MainActivity a, BookTranslation b, Runnable changed) {
        String[] texts = b.trialTexts(); if (texts.length == 0) return; int page = b.trialPage(); ReaderKit.Look look = new ReaderKit.Look(a); int[] on = {0};
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(StudioUi.BG);
        LinearLayout head = new LinearLayout(a); head.setGravity(Gravity.CENTER_VERTICAL); ImageView back = new ImageView(a); back.setImageResource(R.drawable.ic_back); back.setImageTintList(ColorStateList.valueOf(StudioUi.TEXT)); int p = StudioUi.dp(a, 10); back.setPadding(p, p, p, p);
        back.setContentDescription("Volver"); StudioUi.pressable(back); back.setOnClickListener(v -> d.dismiss()); head.addView(back, new LinearLayout.LayoutParams(StudioUi.dp(a, 44), StudioUi.dp(a, 44)));
        TextView title = ReaderKit.words(a, "Página " + page + " · ¿cuál suena a ti?", 16, StudioUi.TEXT, 700); title.setPadding(StudioUi.dp(a, 4), 0, StudioUi.dp(a, 12), 0); head.addView(title, new LinearLayout.LayoutParams(0, -2, 1)); root.addView(head);

        ScrollView scroll = new ScrollView(a); scroll.setBackgroundColor(look.paper()); LinearLayout text = new LinearLayout(a); text.setOrientation(LinearLayout.VERTICAL);
        int side = StudioUi.dp(a, 14) + ReaderKit.gutter(a, a.getResources().getDisplayMetrics().widthPixels); text.setPadding(side, StudioUi.dp(a, 12), side, StudioUi.dp(a, 32)); scroll.addView(text);
        Runnable fill = () -> {
            text.removeAllViews();
            for (String raw : texts[on[0]].split("\\n\\s*\\n")) { if (raw.trim().isEmpty()) continue; TextView t = new TextView(a); t.setText(TranslateSheet.rich(ParaFormat.of(raw.trim()).text.replaceAll("^#+\\s*", ""))); ReaderKit.dress(t, raw.trim(), look); text.addView(t); }
        };
        LinearLayout tabs = ReaderKit.segments(a, NAMES, 0, k -> {
            if (k == on[0]) return; float at = scroll.getScrollY() / (float) Math.max(1, text.getHeight()); on[0] = k; fill.run();
            scroll.post(() -> scroll.scrollTo(0, Math.round(at * text.getHeight())));
            if (StudioUi.motion()) { text.setAlpha(0f); text.animate().alpha(1f).setDuration(160).setInterpolator(StudioUi.EASE_OUT).start(); }
        });
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2); tp.setMargins(StudioUi.dp(a, 16), StudioUi.dp(a, 4), StudioUi.dp(a, 16), StudioUi.dp(a, 12)); tabs.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 26)); root.addView(tabs, tp);
        fill.run(); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout foot = new LinearLayout(a); foot.setOrientation(LinearLayout.VERTICAL);
        foot.addView(ReaderKit.pill(a, "Esta suena a mí", true, () -> {
            try { String way = b.choose(on[0]); d.dismiss(); changed.run(); chosen(a, b, way, page); } catch (Exception e) { TranslateSheet.toast(a, "No se pudo guardar: " + e.getMessage()); }
        }), ReaderKit.wide(a, 54, 0));
        foot.addView(ReaderKit.pill(a, "Ninguna me gusta", false, () -> new Sheet(a).setTitle("¿Quito las tres?").setMessage("Se queda la página que ya tenías y el libro sigue como hasta ahora.")
                .setNegativeButton("Seguir leyendo", null).setPositiveButton("Quitarlas", (x, w) -> { try { b.dropTrial(); d.dismiss(); changed.run(); } catch (Exception e) { TranslateSheet.toast(a, "No se pudo: " + e.getMessage()); } }).show()), ReaderKit.wide(a, 48, 10));
        root.addView(foot);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout()); int m = StudioUi.dp(a, 16);
            head.setPadding(StudioUi.dp(a, 6), s.top + StudioUi.dp(a, 6), 0, StudioUi.dp(a, 6)); foot.setPadding(m, StudioUi.dp(a, 12), m, StudioUi.dp(a, 12) + s.bottom); return in;
        });
        foot.setPadding(StudioUi.dp(a, 16), StudioUi.dp(a, 12), StudioUi.dp(a, 16), StudioUi.dp(a, 12));
        d.setContentView(new FrameLayout(a) {{ addView(root, new FrameLayout.LayoutParams(-1, -1)); }}); ReaderKit.bars(d); d.show();
    }

    /** He chose: now he is told what it was, and what to do with the rest of the book. */
    private static void chosen(MainActivity a, BookTranslation b, String way, int page) {
        java.util.List<Integer> rest = new java.util.ArrayList<>(); for (int i = 1; i <= b.done(); i++) if (i != page) rest.add(i); int n = rest.size();
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); Sheet[] sheet = {null};
        TextView t = ReaderKit.words(a, BookWays.name(way), 15, StudioUi.TEXT, 500); t.setLineSpacing(0, 1.15f); box.addView(t);
        TextView s = ReaderKit.words(a, "Desde ahora este libro se escribe así.", 14, StudioUi.MUTED, 500); s.setPadding(0, StudioUi.dp(a, 8), 0, 0); box.addView(s);
        box.addView(ReaderKit.pill(a, "Seguir con el libro", true, () -> { sheet[0].dismiss(); TranslateSheet.start(a, b); }), ReaderKit.wide(a, 54, 20));
        if (n > 0) box.addView(ReaderKit.pill(a, n == 1 ? "Rehacer también la otra página" : "Rehacer también las otras " + n + " páginas", false, () -> { sheet[0].dismiss(); try { b.queueRedo(rest); TranslateSheet.start(a, b); } catch (Exception e) { TranslateSheet.toast(a, "No se pudo: " + e.getMessage()); } }), ReaderKit.wide(a, 48, 10));
        box.addView(ReaderKit.pill(a, "Después", false, () -> sheet[0].dismiss()), ReaderKit.wide(a, 48, 10));
        sheet[0] = new Sheet(a).setTitle("Así la escribió").setView(box); sheet[0].show();
    }
}
