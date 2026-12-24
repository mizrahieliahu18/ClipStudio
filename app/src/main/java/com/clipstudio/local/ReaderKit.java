package com.clipstudio.local;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * What the two readers share (a translated book and the Word of a class): how the text looks, the rail on top to move
 * through it, the four big buttons below, and their sheets. Moving is on top and acting is below on purpose: "Rehacer"
 * used to sit against the page number and the scroll bar, and one was tapped for the other.
 */
final class ReaderKit {
    private ReaderKit() { }
    /** The green of the book covers: each class opens with it. */
    static final int COVER = 0xff0d1f1d, COVER_LINE = 0xff4b6b67, COVER_SOFT = 0xffd5e6e3;

    /** How it is read, kept for both readers: letter size, light or dark, and as flowing text or as the sheets of the Word. */
    static final class Look {
        final SharedPreferences p; int size; boolean dark, cream, word;
        Look(Context c) { p = c.getSharedPreferences("reader", Context.MODE_PRIVATE); size = p.getInt("size", 18); dark = p.getBoolean("dark", false); cream = p.getBoolean("cream", false); word = p.getBoolean("word", false); }
        void save() { p.edit().putInt("size", size).putBoolean("dark", dark).putBoolean("cream", cream).putBoolean("word", word).apply(); }
        int paper() { return word ? 0xffffffff : dark ? 0xff0b0b0b : cream ? 0xfff8f1e3 : 0xffffffff; }
        int ink() { return word ? 0xff161616 : dark ? 0xffe6e6e6 : cream ? 0xff2b2118 : 0xff161616; }
        int picked() { return word ? 0xffc9f7f0 : dark ? 0xff12403a : cream ? 0xffcfe9dc : 0xffc9f7f0; }
    }
    /** Where he was in each book and class: a 465-page book does not open on page 1 every time. */
    static int place(Context c, String key) { return c.getSharedPreferences("reader_place", Context.MODE_PRIVATE).getInt(key, 0); }
    static void place(Context c, String key, int at) { c.getSharedPreferences("reader_place", Context.MODE_PRIVATE).edit().putInt(key, at).apply(); }
    /** The empty side on a wide screen: a line longer than some 70 letters is hard to follow. */
    static int gutter(Context c, int width) { return Math.max(0, (width - StudioUi.dp(c, 680)) / 2); }
    /** The phone's own bars with icons that can be seen over the app's color, light or dark. */
    static void bars(android.app.Dialog d) {
        android.view.Window w = d.getWindow(); if (w == null) return; w.setStatusBarColor(StudioUi.BG); w.setNavigationBarColor(StudioUi.BG); View v = w.getDecorView();
        int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR; v.setSystemUiVisibility(StudioUi.LIGHT ? v.getSystemUiVisibility() | light : v.getSystemUiVisibility() & ~light);
    }
    /** Read aloud as a button (they are drawn by the app, and TalkBack called them "text"). */
    static <T extends View> T role(T v) {
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() { @Override public void onInitializeAccessibilityNodeInfo(View h, android.view.accessibility.AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(h, i); i.setClassName("android.widget.Button"); } });
        return v;
    }
    /** Something that takes the place of the buttons: it comes up from where they were. */
    static void rise(View v) {
        if (!StudioUi.motion()) return; v.animate().cancel(); v.setAlpha(0f); v.setTranslationY(StudioUi.dp(v.getContext(), 28));
        v.animate().alpha(1f).translationY(0).setDuration(220).setInterpolator(StudioUi.EASE_OUT).start();
    }
    /** A bar at the bottom whose content stays together in the middle on a tablet. */
    static final class Dock extends LinearLayout {
        private final int side; Dock(Context c, int side) { super(c); this.side = side; }
        @Override protected void onMeasure(int w, int h) {
            int s = Math.max(StudioUi.dp(getContext(), side), (MeasureSpec.getSize(w) - StudioUi.dp(getContext(), 600)) / 2);
            if (getPaddingLeft() != s || getPaddingRight() != s) setPadding(s, getPaddingTop(), s, getPaddingBottom());
            super.onMeasure(w, h);
        }
    }

    static Typeface serif(boolean bold, boolean italic) { return Typeface.create(Typeface.SERIF, (bold ? Typeface.BOLD : 0) | (italic ? Typeface.ITALIC : 0)); }

    /** A paragraph of flowing text: subtitle or prose, with the reader's letter. */
    static void dress(TextView t, String raw, Look look) {
        Context c = t.getContext(); ParaFormat pf = ParaFormat.of(raw); boolean sub = WordText.level(raw) > 0;
        t.setTextColor(look.ink());
        t.setTypeface(sub ? StudioUi.weight(c, 700) : serif(false, false));
        t.setTextSize(sub ? look.size + 1.5f : look.size); t.setLineSpacing(0, sub ? 1.05f : 1.22f);
        t.setGravity((pf.align == 'c' ? Gravity.CENTER_HORIZONTAL : pf.align == 'd' ? Gravity.END : Gravity.START) | Gravity.TOP);
        t.setTextDirection(pf.rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_FIRST_STRONG);
        t.setPadding(StudioUi.dp(c, 10), StudioUi.dp(c, sub ? 16 : 5), StudioUi.dp(c, 10), StudioUi.dp(c, sub ? 6 : 9));
    }
    /** A line on the cover a class opens with: its title, or the Pasuk (and the perashá, small, when it comes first). */
    static void dressCover(TextView t, boolean title, boolean small) {
        Context c = t.getContext();
        t.setGravity(Gravity.CENTER_HORIZONTAL); t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        if (title && !small) { t.setTypeface(StudioUi.display(c)); t.setTextSize(26); t.setTextColor(0xffffffff); t.setLineSpacing(0, 1f); }
        else if (small) { t.setTypeface(StudioUi.weight(c, 600)); t.setTextSize(14); t.setTextColor(StudioUi.BRAND_MINT); }
        else { t.setTypeface(serif(false, true)); t.setTextSize(16); t.setTextColor(COVER_SOFT); t.setLineSpacing(0, 1.2f); }
        t.setPadding(StudioUi.dp(c, 8), StudioUi.dp(c, 6), StudioUi.dp(c, 8), StudioUi.dp(c, 6));
    }
    /** The cover itself (dark green with a thin frame, like the book on the shelf); {@code inside} gets its lines. */
    static View cover(Context c, LinearLayout inside, int gutter) {
        inside.setOrientation(LinearLayout.VERTICAL); inside.setGravity(Gravity.CENTER_HORIZONTAL);
        inside.setBackground(StudioUi.shape(c, COVER, COVER_LINE, 6));
        inside.setPadding(StudioUi.dp(c, 12), StudioUi.dp(c, 28), StudioUi.dp(c, 12), StudioUi.dp(c, 26));
        FrameLayout out = new FrameLayout(c); out.setBackgroundColor(COVER);
        out.setPadding(StudioUi.dp(c, 24) + gutter, StudioUi.dp(c, 36), StudioUi.dp(c, 24) + gutter, StudioUi.dp(c, 34));
        out.addView(inside, new FrameLayout.LayoutParams(-1, -2));
        return out;
    }

    /** The rail: the whole text from left to right, a tick where each class (or section) begins. Drag it to move. */
    static final class Rail extends View {
        interface Moved { void to(int page, boolean released); }
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int total = 1, page = 1; private int[] marks = {}; private Moved moved; private boolean dragging;
        Rail(Context c) { super(c); setContentDescription("Barra para moverte por las páginas"); }
        void set(int total, int[] marks, Moved m) { this.total = Math.max(1, total); this.marks = marks; moved = m; invalidate(); }
        void page(int n) { if (!dragging && n != page) { page = n; invalidate(); } }
        private float x(int n) { float r = StudioUi.dp(getContext(), 8); return r + (getWidth() - 2 * r) * (total < 2 ? 0 : (n - 1) / (float) (total - 1)); }
        @Override protected void onDraw(Canvas c) {
            Context k = getContext(); float base = getHeight() - StudioUi.dp(k, 15), thin = StudioUi.dp(k, 2);
            p.setColor(StudioUi.TRACK); c.drawRect(x(1), base - thin / 2, x(total), base + thin / 2, p);
            int now = -1; for (int i = 0; i < marks.length; i++) if (marks[i] <= page) now = i;
            for (int i = 0; i < marks.length; i++) {
                p.setColor(i == now ? StudioUi.ACCENT : i < now ? StudioUi.TEXT : StudioUi.MUTED); p.setAlpha(i == now ? 255 : i < now ? 200 : 130);
                float h = StudioUi.dp(k, i == now ? 20 : 11), at = x(marks[i]); c.drawRect(at - thin / 2, base - h, at + thin / 2, base, p);
            }
            p.setAlpha(255);
            p.setColor(StudioUi.BG); c.drawCircle(x(page), base, StudioUi.dp(k, dragging ? 15 : 12), p);
            p.setColor(StudioUi.ACCENT); c.drawCircle(x(page), base, StudioUi.dp(k, dragging ? 11 : 8), p);
        }
        /** Without dragging: TalkBack moves it with a swipe up or down, a page (or a twentieth of a long text) at a time. */
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i); i.setClassName("android.widget.SeekBar"); if (total < 2) return;
            i.setRangeInfo(android.view.accessibility.AccessibilityNodeInfo.RangeInfo.obtain(android.view.accessibility.AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 1, total, page));
            i.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); i.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }
        @Override public boolean performAccessibilityAction(int action, android.os.Bundle b) {
            int way = action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -1 : 0;
            if (way == 0 || moved == null) return super.performAccessibilityAction(action, b);
            page = Math.max(1, Math.min(total, page + way * (total >= 1000 ? total / 20 : 1))); invalidate(); moved.to(page, true); return true;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (total < 2 || moved == null) return false;
            float r = StudioUi.dp(getContext(), 8);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: dragging = true; getParent().requestDisallowInterceptTouchEvent(true); StudioUi.haptic(this, false); // falls through
                case MotionEvent.ACTION_MOVE: {
                    float f = Math.max(0, Math.min(1, (e.getX() - r) / Math.max(1, getWidth() - 2 * r)));
                    int was = page; page = 1 + Math.round(f * (total - 1)); if (page != was) for (int m : marks) if (m > Math.min(was, page) && m <= Math.max(was, page)) { StudioUi.haptic(this, false); break; } // felt: a class goes by
                    invalidate(); moved.to(page, false); return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: dragging = false; invalidate(); moved.to(page, true); return true;
                default: return true;
            }
        }
    }

    /** The big buttons at the bottom, one of them the main one. */
    static LinearLayout dock(Activity a, Object[][] items) {
        LinearLayout d = new Dock(a, 8); d.setBackgroundColor(StudioUi.BG); d.setClickable(true); d.setElevation(StudioUi.dp(a, 6));
        d.setPadding(StudioUi.dp(a, 8), StudioUi.dp(a, 8), StudioUi.dp(a, 8), StudioUi.dp(a, 8));
        for (int i = 0; i < items.length; i++) {
            boolean main = i == items.length - 1; Runnable go = (Runnable) items[i][2];
            LinearLayout b = new LinearLayout(a); b.setOrientation(LinearLayout.VERTICAL); b.setGravity(Gravity.CENTER);
            int color = main ? StudioUi.ON_ACCENT : StudioUi.TEXT;
            if (main) b.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 16));
            ImageView ic = new ImageView(a); ic.setImageResource((Integer) items[i][0]); ic.setImageTintList(ColorStateList.valueOf(color));
            b.addView(ic, new LinearLayout.LayoutParams(StudioUi.dp(a, 24), StudioUi.dp(a, 24)));
            TextView t = new TextView(a); t.setText((String) items[i][1]); t.setTextSize(12); t.setTextColor(color); t.setTypeface(StudioUi.weight(a, main ? 700 : 600)); t.setPadding(0, StudioUi.dp(a, 4), 0, 0);
            t.setSingleLine(true); t.setGravity(Gravity.CENTER); b.addView(t, new LinearLayout.LayoutParams(-2, -2)); b.setContentDescription((String) items[i][1]);
            StudioUi.pressable(b, true); role(b); b.setOnClickListener(v -> go.run());
            d.addView(b, new LinearLayout.LayoutParams(0, StudioUi.dp(a, 60), 1));
        }
        return d;
    }
    /** A full-width or half pill button. */
    static TextView pill(Context c, String label, boolean main, Runnable go) {
        TextView t = new TextView(c); t.setText(label); t.setGravity(Gravity.CENTER); t.setTextSize(main ? 16 : 14); t.setTypeface(StudioUi.weight(c, main ? 700 : 600));
        t.setTextColor(main ? StudioUi.ON_ACCENT : StudioUi.TEXT); t.setBackground(StudioUi.shape(c, main ? StudioUi.ACCENT : StudioUi.SURFACE_HI, 0, 27));
        StudioUi.pressable(t, main); t.setOnClickListener(v -> go.run()); return role(t);
    }
    /** The rounded box for the lines of a sheet (a section's own box has the sheet's colour and is not seen there). */
    static LinearLayout list(LinearLayout parent, String title) {
        Context c = parent.getContext(); if (title != null) { TextView t = words(c, title, 15, StudioUi.MUTED, 600); t.setPadding(StudioUi.dp(c, 4), StudioUi.dp(c, 22), 0, StudioUi.dp(c, 10)); parent.addView(t); }
        LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); l.setBackground(StudioUi.shape(c, StudioUi.SURFACE_HI, 0, 20)); l.setClipToOutline(true); parent.addView(l, new LinearLayout.LayoutParams(-1, -2)); return l;
    }
    static LinearLayout.LayoutParams wide(Context c, int height, int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, StudioUi.dp(c, height)); p.topMargin = StudioUi.dp(c, top); return p; }
    static TextView words(Context c, String s, float size, int color, int weight) { TextView t = new TextView(c); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setTypeface(StudioUi.weight(c, weight)); return t; }

    /** Everything inside in the app's own letter (the old rows came with the phone's). */
    static void letter(View v) {
        if (v instanceof TextView) { TextView t = (TextView) v; t.setTypeface(StudioUi.weight(v.getContext(), t.getTypeface() != null && t.getTypeface().getWeight() >= 700 ? 700 : t instanceof android.widget.Button || t.getTextSize() >= StudioUi.dp(v.getContext(), 15) ? 600 : 500)); }
        else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) letter(((ViewGroup) v).getChildAt(i));
    }

    interface Name { String of(int page); }
    /** "Ir a la página": its own big keys, and the class it falls in, before going. */
    static void goTo(Activity a, int now, int total, Name name, IntConsumer go) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        TextView n = new TextView(a); n.setTypeface(StudioUi.display(a)); n.setTextSize(52); n.setGravity(Gravity.CENTER); box.addView(n, new LinearLayout.LayoutParams(-1, -2));
        TextView in = words(a, "", 14, StudioUi.MUTED, 500); in.setGravity(Gravity.CENTER); in.setMinLines(2); box.addView(in, new LinearLayout.LayoutParams(-1, -2));
        String[] typed = {""}; Sheet[] sheet = {null};
        Runnable show = () -> { boolean e = typed[0].isEmpty(); int p = e ? now : Math.min(total, Integer.parseInt(typed[0])); n.setText(e ? String.valueOf(now) : typed[0]); n.setTextColor(e ? StudioUi.MUTED : StudioUi.TEXT); in.setText(name == null ? "" : name.of(p)); };
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "Borrar", "0", "Ir"};
        for (int r = 0; r < 4; r++) {
            LinearLayout line = new LinearLayout(a);
            for (int k = 0; k < 3; k++) {
                String key = keys[r * 3 + k]; boolean ir = key.equals("Ir"), del = key.equals("Borrar");
                TextView b = pill(a, key, ir, () -> {
                    if (ir) { int p = typed[0].isEmpty() ? now : Math.min(total, Integer.parseInt(typed[0])); sheet[0].dismiss(); go.accept(p); return; }
                    if (del) typed[0] = typed[0].isEmpty() ? "" : typed[0].substring(0, typed[0].length() - 1);
                    else if (typed[0].length() < String.valueOf(total).length()) typed[0] = (typed[0] + key).replaceFirst("^0+", "");
                    show.run();
                });
                if (!ir) b.setBackground(StudioUi.shape(a, del ? 0 : StudioUi.SURFACE_HI, 0, 16)); else b.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 16));
                b.setTextSize(del ? 14 : 21);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, StudioUi.dp(a, 54), 1); if (k > 0) p.leftMargin = StudioUi.dp(a, 8); line.addView(b, p);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = StudioUi.dp(a, 8); box.addView(line, lp);
        }
        show.run(); sheet[0] = new Sheet(a).setTitle("Ir a la página").setView(box); sheet[0].show();
    }

    /** One line of the index. */
    static final class Entry { final int page; final String title; final boolean group; Entry(int page, String title, boolean group) { this.page = page; this.title = title; this.group = group; } }
    /** {@code go} gets the place in the list that was tapped. */
    static void index(Activity a, List<Entry> all, int now, String none, IntConsumer go) {
        if (all.isEmpty()) { new Sheet(a).setTitle("Índice").setMessage(none).setNegativeButton("Cerrar", null).show(); return; }
        Sheet[] sheet = {null}; LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); View[] here = {null};
        int at = -1; for (int i = 0; i < all.size(); i++) if (!all.get(i).group && all.get(i).page <= now) at = i;
        for (int i = 0; i < all.size(); i++) {
            int k = i; Entry e = all.get(i); LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(StudioUi.dp(a, e.group ? 44 : 54));
            row.setPadding(StudioUi.dp(a, 8), StudioUi.dp(a, 8), StudioUi.dp(a, 8), StudioUi.dp(a, 8));
            row.addView(words(a, e.title, e.group ? 13 : 15, e.group ? StudioUi.ACCENT : StudioUi.TEXT, 600), new LinearLayout.LayoutParams(0, -2, 1));
            TextView p = words(a, String.valueOf(e.page), 14, StudioUi.MUTED, 500); p.setPadding(StudioUi.dp(a, 14), 0, 0, 0); if (!e.group) row.addView(p);
            if (i == at) { row.setBackground(StudioUi.shape(a, StudioUi.LIGHT ? 0xffd9f5f0 : 0xff16332f, 0, 12)); here[0] = row; }
            StudioUi.pressable(row); row.setOnClickListener(v -> { sheet[0].dismiss(); go.accept(k); }); box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView s = new ScrollView(a); s.addView(box);
        s.setLayoutParams(new android.view.ViewGroup.LayoutParams(-1, Math.round(a.getResources().getDisplayMetrics().heightPixels * .62f)));
        sheet[0] = new Sheet(a).setTitle("Índice").setView(s); sheet[0].show();
        if (here[0] != null) s.post(() -> s.scrollTo(0, Math.max(0, here[0].getTop() - StudioUi.dp(a, 140))));
    }

    /** Letter size, light or dark, and the sheets of the Word. */
    static void lookSheet(Activity a, Look look, Runnable changed, Runnable saveWord) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); Sheet[] sheet = {null};
        LinearLayout size = new LinearLayout(a); size.setGravity(Gravity.CENTER_VERTICAL);
        size.addView(words(a, "A", 15, StudioUi.TEXT, 700));
        SeekBar bar = new SeekBar(a); bar.setMax(9); bar.setProgress(look.size - 15); bar.setProgressTintList(ColorStateList.valueOf(StudioUi.ACCENT)); bar.setThumbTintList(ColorStateList.valueOf(StudioUi.ACCENT)); bar.setContentDescription("Tamaño de la letra");
        size.addView(bar, new LinearLayout.LayoutParams(0, StudioUi.dp(a, 48), 1)); size.addView(words(a, "A", 25, StudioUi.TEXT, 700)); box.addView(size);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) { if (user) look.size = 15 + v; }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { look.save(); changed.run(); }
        });
        LinearLayout tone = new LinearLayout(a); TextView[] two = new TextView[3]; int[] papers = {0xffffffff, 0xfff8f1e3, 0xff0b0b0b};
        Runnable paint = () -> { int on = look.dark ? 2 : look.cream ? 1 : 0; for (int i = 0; i < 3; i++) { android.graphics.drawable.GradientDrawable g = StudioUi.shape(a, papers[i], 0, 16); g.setStroke(StudioUi.dp(a, i == on ? 3 : 1), i == on ? StudioUi.ACCENT : StudioUi.TRACK); two[i].setBackground(g); two[i].setSelected(i == on); } };
        for (int i = 0; i < 3; i++) {
            int k = i; two[i] = role(words(a, new String[]{"Claro", "Crema", "Oscuro"}[i], 15, i == 2 ? 0xffececec : i == 1 ? 0xff2b2118 : 0xff161616, 700)); two[i].setGravity(Gravity.CENTER); StudioUi.pressable(two[i]);
            two[i].setOnClickListener(v -> { look.dark = k == 2; look.cream = k == 1; look.save(); paint.run(); changed.run(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, StudioUi.dp(a, 60), 1); if (i > 0) p.leftMargin = StudioUi.dp(a, 10); tone.addView(two[i], p);
        }
        paint.run(); LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2); tp.topMargin = StudioUi.dp(a, 12); 
        if (look.word) { size.setVisibility(View.GONE); tone.setVisibility(View.GONE); }
        box.addView(tone, tp);
        box.addView(pill(a, look.word ? "Volver a la vista de lectura" : "Ver como hoja de Word", false, () -> { look.word = !look.word; look.save(); sheet[0].dismiss(); changed.run(); }), wide(a, 52, 14));
        if (saveWord != null) box.addView(pill(a, "Guardar el Word", false, () -> { sheet[0].dismiss(); saveWord.run(); }), wide(a, 52, 10));
        sheet[0] = new Sheet(a).setTitle("Letra y vista").setView(box); sheet[0].show();
    }

    /** Two big answers to pick from; {@code picked} hears which. */
    static LinearLayout answers(Activity a, String[][] options, int first, IntConsumer picked) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); List<LinearLayout> all = new ArrayList<>(); int[] on = {first};
        Runnable paint = () -> { for (int i = 0; i < all.size(); i++) { android.graphics.drawable.GradientDrawable g = StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 16); g.setStroke(StudioUi.dp(a, 2), i == on[0] ? StudioUi.ACCENT : StudioUi.SURFACE_HI); all.get(i).setBackground(g); all.get(i).setSelected(i == on[0]); StudioUi.mark(((ViewGroup) all.get(i)).getChildAt(1), i == on[0]); } };
        for (int i = 0; i < options.length; i++) {
            int k = i; LinearLayout w = new LinearLayout(a), r = role(new LinearLayout(a)); w.setOrientation(LinearLayout.VERTICAL); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(StudioUi.dp(a, 16), StudioUi.dp(a, 14), StudioUi.dp(a, 16), StudioUi.dp(a, 14));
            w.addView(words(a, options[i][0], 17, StudioUi.TEXT, 700)); TextView d = words(a, options[i][1], 14, StudioUi.MUTED, 500); d.setPadding(0, StudioUi.dp(a, 4), 0, 0); d.setLineSpacing(0, 1.12f); w.addView(d); r.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(StudioUi.dp(a, 24), StudioUi.dp(a, 24)); mp.leftMargin = StudioUi.dp(a, 12); r.addView(new View(a), mp);
            StudioUi.pressable(r); r.setOnClickListener(v -> { on[0] = k; paint.run(); picked.accept(k); }); all.add(r);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); if (i > 0) p.topMargin = StudioUi.dp(a, 10); box.addView(r, p);
        }
        paint.run(); return box;
    }
    /** The white pill that slides under the one chosen (it jumped). */
    static final class Slider extends LinearLayout {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); int fill = StudioUi.TEXT, round = 22; private float at; private android.animation.ValueAnimator run;
        Slider(Context c, int first) { super(c); at = first; }
        void to(int k) {
            if (run != null) run.cancel(); if (!StudioUi.motion() || !isLaidOut()) { at = k; invalidate(); return; }
            run = android.animation.ValueAnimator.ofFloat(at, k); run.setDuration(200); run.setInterpolator(StudioUi.EASE_OUT); run.addUpdateListener(x -> { at = (float) x.getAnimatedValue(); invalidate(); }); run.start();
        }
        @Override protected void dispatchDraw(Canvas c) {
            float w = (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) Math.max(1, getChildCount()), x = getPaddingLeft() + w * at, r = StudioUi.dp(getContext(), round);
            p.setColor(fill); c.drawRoundRect(x, getPaddingTop(), x + w, getHeight() - getPaddingBottom(), r, r, p); super.dispatchDraw(c);
        }
    }
    /** "Esta página · Algunas · Todo" in one pill. */
    static LinearLayout segments(Activity a, String[] names, int first, IntConsumer picked) {
        Slider s = new Slider(a, first); s.setBackground(StudioUi.shape(a, StudioUi.BG, 0, 26)); int in = StudioUi.dp(a, 4); s.setPadding(in, in, in, in); TextView[] all = new TextView[names.length]; int[] on = {first};
        Runnable paint = () -> { for (int i = 0; i < all.length; i++) { all[i].setTextColor(i == on[0] ? StudioUi.BG : StudioUi.MUTED); all[i].setSelected(i == on[0]); } };
        for (int i = 0; i < names.length; i++) { int k = i; all[i] = role(words(a, names[i], 14, StudioUi.TEXT, 600)); all[i].setGravity(Gravity.CENTER); all[i].setOnClickListener(v -> { on[0] = k; s.to(k); paint.run(); picked.accept(k); }); s.addView(all[i], new LinearLayout.LayoutParams(0, StudioUi.dp(a, 44), 1)); }
        paint.run(); return s;
    }

    /** What can be done with the paragraph that was tapped; it takes the place of the big buttons. */
    static void panel(Activity a, LinearLayout box, String title, Runnable better, Runnable fix, String kindName, Runnable kind, Runnable close, int bottom) {
        int m = StudioUi.dp(a, 16); box.removeAllViews(); box.setOrientation(LinearLayout.VERTICAL); box.setBackgroundColor(StudioUi.BG); box.setClickable(true); box.setPadding(m, StudioUi.dp(a, 8), m, m + bottom);
        LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.addView(words(a, title, 15, StudioUi.TEXT, 700), new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = role(words(a, "Cerrar", 14, StudioUi.MUTED, 600)); x.setGravity(Gravity.CENTER); x.setPadding(m, 0, 0, 0); x.setOnClickListener(v -> close.run()); top.addView(x, new LinearLayout.LayoutParams(-2, StudioUi.dp(a, 44))); box.addView(top);
        if (better != null) box.addView(pill(a, "Rehacer este párrafo", true, () -> { close.run(); better.run(); }), wide(a, 52, 2));
        LinearLayout two = new LinearLayout(a); two.addView(pill(a, "Corregir a mano", false, () -> { close.run(); fix.run(); }), new LinearLayout.LayoutParams(0, StudioUi.dp(a, 48), 1));
        LinearLayout.LayoutParams r = new LinearLayout.LayoutParams(0, StudioUi.dp(a, 48), 1); r.leftMargin = StudioUi.dp(a, 10); two.addView(pill(a, kindName, false, () -> { close.run(); kind.run(); }), r);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2); tp.topMargin = StudioUi.dp(a, 10); box.addView(two, tp); box.setVisibility(View.VISIBLE);
    }

    interface Rewrite { String now() throws Exception; }
    /** Another version of one paragraph: written while he waits, shown next to the one he has; he decides. */
    static void another(Activity a, String old, Rewrite write, java.util.function.Consumer<String> use) {
        boolean[] gone = {false};
        LinearLayout wait = new LinearLayout(a); wait.setOrientation(LinearLayout.VERTICAL);
        android.widget.ProgressBar p = new android.widget.ProgressBar(a); p.setIndeterminateTintList(ColorStateList.valueOf(StudioUi.ACCENT)); wait.addView(p, new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 44)));
        TextView say = words(a, "Puede tardar uno o dos minutos.", 14, StudioUi.MUTED, 500); say.setGravity(Gravity.CENTER); say.setPadding(0, StudioUi.dp(a, 12), 0, StudioUi.dp(a, 4)); wait.addView(say);
        Sheet w = new Sheet(a).setTitle("Escribiendo otra versión").setView(wait).setNegativeButton("Cancelar", null);
        w.setOnDismissListener(x -> gone[0] = true); w.show();
        new Thread(() -> {
            String now = null, why = null;
            try { now = write.now(); } catch (Exception e) { why = String.valueOf(e.getMessage()); }
            final String text = now, problem = why;
            a.runOnUiThread(() -> {
                if (gone[0] || a.isFinishing()) return;
                w.setOnDismissListener(null); w.dismiss();
                if (text == null) { new Sheet(a).setTitle("Se queda la tuya").setMessage(problem).setPositiveButton("Entendido", null).show(); return; }
                LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
                TextView[] ts = {words(a, "La de ahora", 13, StudioUi.MUTED, 600), new TextView(a), words(a, "La nueva", 13, StudioUi.ACCENT, 600), new TextView(a)};
                ts[1].setText(old); ts[1].setTextColor(StudioUi.MUTED); ts[1].setTextSize(15); ts[3].setText(text); ts[3].setTextColor(StudioUi.TEXT); ts[3].setTextSize(16);
                for (int i = 1; i < 4; i += 2) { ts[i].setTypeface(serif(false, false)); ts[i].setLineSpacing(0, 1.18f); ts[i].setPadding(0, StudioUi.dp(a, 6), 0, StudioUi.dp(a, 16)); }
                for (TextView t : ts) box.addView(t);
                ScrollView s = new ScrollView(a); s.addView(box);
                new Sheet(a).setTitle("¿Cuál te gusta más?").setView(s).setPositiveButton("Usar la nueva", (d, x) -> use.accept(text)).setNegativeButton("Dejar la de ahora", null).show();
            });
        }, "otra-version").start();
    }
}
