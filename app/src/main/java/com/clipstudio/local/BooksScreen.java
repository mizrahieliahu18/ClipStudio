package com.clipstudio.local;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/**
 * "Traducir": his books, one button for a new one, and a single line to "Mi redacción", where everything that teaches the
 * app how he writes lives together (it was five options here and two in Ajustes, all for the same thing).
 */
final class BooksScreen {
    private BooksScreen() { }

    /** A full screen with its arrow and big title; {@code page} is filled by whoever asks. */
    private static Dialog screen(MainActivity a, String title, LinearLayout page) {
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(StudioUi.dp(a, 20), StudioUi.dp(a, 8), StudioUi.dp(a, 20), StudioUi.dp(a, 24));
        ImageView back = new ImageView(a); back.setImageResource(R.drawable.ic_back); back.setImageTintList(ColorStateList.valueOf(StudioUi.TEXT)); int p = StudioUi.dp(a, 10); back.setPadding(p, p, p, p);
        back.setContentDescription("Volver"); StudioUi.pressable(back); back.setOnClickListener(v -> d.dismiss());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(StudioUi.dp(a, 44), StudioUi.dp(a, 44)); bp.leftMargin = -StudioUi.dp(a, 10); page.addView(back, bp);
        TextView t = new TextView(a); t.setText(title); t.setTypeface(StudioUi.display(a)); t.setTextSize(StudioUi.PAGE); t.setTextColor(StudioUi.TEXT); t.setPadding(0, StudioUi.dp(a, 12), 0, 0); page.addView(t);
        ScrollView s = new ScrollView(a); s.setFillViewport(true); s.setBackgroundColor(StudioUi.BG); s.setClipToPadding(false); FrameLayout center = new FrameLayout(a);
        // On a tablet the page keeps a comfortable width instead of stretching.
        int wide = Math.min(a.getResources().getDisplayMetrics().widthPixels, StudioUi.dp(a, 640)); center.addView(page, new FrameLayout.LayoutParams(wide, -1, Gravity.CENTER_HORIZONTAL)); s.addView(center, new ScrollView.LayoutParams(-1, -1));
        s.setOnApplyWindowInsetsListener((v, in) -> { android.graphics.Insets i = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout()); page.setPadding(StudioUi.dp(a, 20), i.top + StudioUi.dp(a, 8), StudioUi.dp(a, 20), i.bottom + StudioUi.dp(a, 24)); return in; });
        d.setContentView(s); ReaderKit.bars(d); return d;
    }

    static void open(MainActivity a) {
        LinearLayout page = new LinearLayout(a); Dialog d = screen(a, "Mis libros", page); LinearLayout shelf = new LinearLayout(a); shelf.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2); sp.topMargin = StudioUi.dp(a, 24); page.addView(shelf, sp);
        page.addView(ReaderKit.pill(a, "Traducir un libro nuevo", true, () -> { d.dismiss(); TranslateSheet.pick(a); }), ReaderKit.wide(a, 58, 10));
        page.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1));
        View line = new View(a); line.setBackgroundColor(StudioUi.BORDER); page.addView(line, ReaderKit.wide(a, 1, 30));
        LinearLayout mine = new LinearLayout(a); mine.setGravity(Gravity.CENTER_VERTICAL); mine.setPadding(0, StudioUi.dp(a, 20), 0, StudioUi.dp(a, 6)); LinearLayout w = new LinearLayout(a); w.setOrientation(LinearLayout.VERTICAL);
        w.addView(ReaderKit.words(a, "Mi redacción", 18, StudioUi.TEXT, 700)); int n = BookTranslation.voiceCount(a);
        TextView h = ReaderKit.words(a, (n > 0 ? "Aprendió de " + n + " pasajes tuyos." : "Enséñale cómo escribes.") + " Vale para libros, Word y folletos.", 14, StudioUi.MUTED, 500); h.setPadding(0, StudioUi.dp(a, 5), StudioUi.dp(a, 12), 0); w.addView(h);
        mine.addView(w, new LinearLayout.LayoutParams(0, -2, 1)); ImageView go = new ImageView(a); go.setImageResource(R.drawable.ic_chevron); go.setImageTintList(ColorStateList.valueOf(StudioUi.MUTED)); mine.addView(go, new LinearLayout.LayoutParams(StudioUi.dp(a, 22), StudioUi.dp(a, 22)));
        StudioUi.pressable(mine); ReaderKit.role(mine); mine.setOnClickListener(v -> writing(a)); page.addView(mine);
        // The books are big files: read off the screen's thread.
        // Their place is kept meanwhile, so nothing jumps under the finger when they arrive.
        LinearLayout hold = new LinearLayout(a); hold.setGravity(Gravity.BOTTOM); View ghost = new View(a); ghost.setBackground(StudioUi.shape(a, StudioUi.SURFACE, 0, 10)); hold.addView(ghost, new LinearLayout.LayoutParams(StudioUi.dp(a, 152), StudioUi.dp(a, 224)));
        TextView wait = ReaderKit.words(a, "Abriendo tus libros…", 15, StudioUi.MUTED, 500); wait.setPadding(StudioUi.dp(a, 18), 0, 0, StudioUi.dp(a, 12)); hold.addView(wait); hold.setPadding(0, 0, 0, StudioUi.dp(a, 24)); shelf.addView(hold);
        new Thread(() -> { List<BookTranslation> all = BookTranslation.all(a); a.runOnUiThread(() -> {
            if (!d.isShowing()) return; shelf.removeAllViews(); for (BookTranslation b : all) shelf.addView(book(a, b, d));
            if (all.isEmpty()) { TextView none = ReaderKit.words(a, "Aquí van a estar tus libros. Sube uno en hebreo y la app lo traduce con tu manera de escribir.", 16, StudioUi.MUTED, 500); none.setLineSpacing(0, 1.2f); none.setPadding(0, 0, 0, StudioUi.dp(a, 20)); shelf.addView(none); }
            if (StudioUi.motion()) { shelf.setAlpha(0f); shelf.animate().alpha(1f).setDuration(200).setInterpolator(StudioUi.EASE_OUT).start(); }
        }); }).start();
        d.show();
    }

    private static View book(MainActivity a, BookTranslation b, Dialog d) {
        LinearLayout r = new LinearLayout(a); r.setGravity(Gravity.BOTTOM); r.setPadding(0, 0, 0, StudioUi.dp(a, 24)); String name = b.title().replaceAll("[\\s\\u200e\\u200f\\u202a-\\u202e]+", " ").trim();
        FrameLayout cover = new FrameLayout(a); cover.setBackground(StudioUi.shape(a, ReaderKit.COVER, 0, 10)); View frame = new View(a); frame.setBackground(StudioUi.shape(a, 0, ReaderKit.COVER_LINE, 5));
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(-1, -1); int m = StudioUi.dp(a, 9); fp.setMargins(m, m, m, m); cover.addView(frame, fp);
        TextView t = new TextView(a); t.setText(name); t.setTextColor(0xffffffff); t.setTextSize(21); t.setTypeface(Typeface.create("serif", Typeface.BOLD)); t.setGravity(Gravity.CENTER); t.setLineSpacing(0, 1.12f); t.setMaxLines(6); t.setPadding(m * 2, m * 2, m * 2, m * 2); cover.addView(t, new FrameLayout.LayoutParams(-1, -1));
        r.addView(cover, new LinearLayout.LayoutParams(StudioUi.dp(a, 152), StudioUi.dp(a, 224)));
        LinearLayout w = new LinearLayout(a); w.setOrientation(LinearLayout.VERTICAL); w.setPadding(StudioUi.dp(a, 18), 0, 0, 0);
        TextView n = ReaderKit.words(a, String.valueOf(b.done()), 34, StudioUi.TEXT, 800); w.addView(n); boolean all = b.done() >= b.pages();
        w.addView(ReaderKit.words(a, all ? "páginas traducidas" : "de " + b.pages() + " páginas", 15, StudioUi.MUTED, 500));
        int at = ReaderKit.place(a, b.folder.getName()); if (at > 1 && at <= b.done()) { TextView p = ReaderKit.words(a, "Vas en la " + at, 15, StudioUi.TEXT, 600); p.setPadding(0, StudioUi.dp(a, 6), 0, 0); w.addView(p); }
        String now = b.pendingWork(); if (!now.isEmpty()) { TextView s = ReaderKit.words(a, now, 14, StudioUi.ACCENT, 600); s.setPadding(0, StudioUi.dp(a, 12), 0, 0); w.addView(s); }
        TextView more = ReaderKit.pill(a, "Opciones", false, () -> TranslateSheet.options(a, b, null)); LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, StudioUi.dp(a, 44)); mp.topMargin = StudioUi.dp(a, 16); more.setPadding(StudioUi.dp(a, 18), 0, StudioUi.dp(a, 18), 0); w.addView(more, mp);
        r.addView(w, new LinearLayout.LayoutParams(0, -2, 1)); r.setContentDescription("Abrir " + name); StudioUi.pressable(r); ReaderKit.role(r); r.setOnClickListener(v -> BookReader.open(a, b)); return r;
    }

    /** "Mi redacción": his books, his words, his instructions. */
    static void writing(MainActivity a) {
        LinearLayout page = new LinearLayout(a); Dialog d = screen(a, "Mi redacción", page);
        TextView sub = ReaderKit.words(a, "Así escribe la app en tus libros, Word y folletos.", 15, StudioUi.MUTED, 500); sub.setPadding(0, StudioUi.dp(a, 8), 0, StudioUi.dp(a, 6)); page.addView(sub);
        int n = BookTranslation.voiceCount(a), lex = BookTranslation.lexiconSize(a);
        part(a, page, "Mis libros", n > 0 ? n + " pasajes tuyos. De aquí aprende tu manera de escribir." : "Sube un Word tuyo en español: de ahí aprende tu manera de escribir.", false,
                new String[]{n > 0 ? "Subir otro Word" : "Subir un Word", "Pegar un ejemplo"}, () -> { d.dismiss(); TranslateSheet.learnAsk(a); }, () -> TranslateSheet.examples(a));
        part(a, page, "Mis palabras", "Cómo escribes cada nombre y término" + (lex > 0 ? ", y " + lex + " expresiones del hebreo a tu español." : "."), true,
                new String[]{"Nombres y términos", "Del hebreo"}, a::editDictionary, () -> TranslateSheet.lexiconEditor(a));
        part(a, page, "Mis instrucciones", "Lo que siempre quieres que cumpla, con tus palabras.", true, new String[]{"Para libros", "Para Word y folletos"}, () -> TranslateSheet.instructions(a), a::editWritingStyle);
        d.show();
    }
    private static void part(MainActivity a, LinearLayout page, String title, String about, boolean line, String[] names, Runnable one, Runnable two) {
        if (line) { View l = new View(a); l.setBackgroundColor(StudioUi.BORDER); page.addView(l, ReaderKit.wide(a, 1, 24)); }
        TextView t = ReaderKit.words(a, title, 19, StudioUi.TEXT, 700); t.setPadding(0, StudioUi.dp(a, 24), 0, 0); page.addView(t);
        TextView h = ReaderKit.words(a, about, 14, StudioUi.MUTED, 500); h.setLineSpacing(0, 1.12f); h.setPadding(0, StudioUi.dp(a, 7), 0, StudioUi.dp(a, 14)); page.addView(h);
        LinearLayout r = new LinearLayout(a); TextView x = ReaderKit.pill(a, names[0], !line, one), y = ReaderKit.pill(a, names[1], false, two); x.setTextSize(14); y.setTextSize(14);
        r.addView(x, new LinearLayout.LayoutParams(0, StudioUi.dp(a, 48), 1)); LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(0, StudioUi.dp(a, 48), 1); yp.leftMargin = StudioUi.dp(a, 10); r.addView(y, yp); page.addView(r);
    }
}
