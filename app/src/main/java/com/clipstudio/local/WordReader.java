package com.clipstudio.local;

import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Word or folleto of a class, read like a book: the same top bar, rail and big buttons as {@link BookReader}, over
 * the document screen. The text flows at the size he likes, or shows as the sheets it will be printed on ("Aa").
 * Everything that used to pile up under the document is behind "Más".
 */
final class WordReader {
    private final EditorialActivity a; private final ReaderKit.Look look;
    final LinearLayout text, more; private final LinearLayout top, tabs, dock, chosen; private final TextView name, who, count; private final ReaderKit.Rail rail;
    private final Map<Integer, TextView> views = new HashMap<>(); private List<ReaderKit.Entry> heads = new ArrayList<>(); private final List<Integer> headLines = new ArrayList<>();
    private TextView picked, hit; private int hitOff; private boolean typing, on = true, moving; private Sheet moreSheet; private String tabsFor = "";
    private int dp(int n) { return StudioUi.dp(a, n); }

    WordReader(EditorialActivity a) {
        this.a = a; look = new ReaderKit.Look(a); text = new LinearLayout(a); text.setOrientation(LinearLayout.VERTICAL); more = new LinearLayout(a); more.setOrientation(LinearLayout.VERTICAL);
        top = new LinearLayout(a); top.setOrientation(LinearLayout.VERTICAL); top.setVisibility(View.GONE); LinearLayout head = new LinearLayout(a); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(dp(6), dp(6), dp(4), dp(4));
        ImageView back = new ImageView(a); back.setImageResource(R.drawable.ic_back); back.setImageTintList(ColorStateList.valueOf(StudioUi.TEXT)); back.setPadding(dp(10), dp(10), dp(10), dp(10)); back.setContentDescription("Volver"); StudioUi.pressable(back);
        back.setOnClickListener(v -> a.leaveDocument()); head.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout names = new LinearLayout(a); names.setOrientation(LinearLayout.VERTICAL); names.setPadding(dp(4), 0, dp(10), 0); who = ReaderKit.words(a, "", 12, StudioUi.MUTED, 500); name = ReaderKit.words(a, "", 15, StudioUi.TEXT, 700);
        for (TextView t : new TextView[]{who, name}) { t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); names.addView(t); } head.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        count = ReaderKit.words(a, "", 14, StudioUi.TEXT, 700); count.setGravity(Gravity.CENTER); count.setSingleLine(true); count.setPadding(dp(14), 0, dp(14), 0); count.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 22)); StudioUi.pressable(count); count.setContentDescription("Ir a una página");
        count.setOnClickListener(v -> { unpick(); ReaderKit.goTo(a, page(), pages(), null, p -> to(pages() < 2 ? 0 : (p - 1) / (float) (pages() - 1))); }); head.addView(count, new LinearLayout.LayoutParams(-2, dp(44)));
        TextView aa = ReaderKit.words(a, "Aa", 18, StudioUi.TEXT, 700); aa.setGravity(Gravity.CENTER); aa.setContentDescription("Letra y vista"); StudioUi.pressable(aa); aa.setOnClickListener(v -> { unpick(); ReaderKit.lookSheet(a, look, this::redraw, null); }); head.addView(aa, new LinearLayout.LayoutParams(dp(52), dp(44)));
        top.addView(head); tabs = new LinearLayout(a); tabs.setGravity(Gravity.CENTER_VERTICAL); LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2); tp.setMargins(dp(16), dp(4), dp(16), dp(4)); top.addView(tabs, tp);
        rail = new ReaderKit.Rail(a); LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(48)); rp.topMargin = -dp(6); rp.leftMargin = rp.rightMargin = dp(12); top.addView(rail, rp);
        dock = ReaderKit.dock(a, new Object[][]{
                {R.drawable.ic_index, "Índice", (Runnable) () -> ReaderKit.index(a, heads, page(), "Este documento no tiene subtítulos.", this::toHead)},
                {R.drawable.ic_improve, "Rehacer", (Runnable) () -> { if (free()) a.redoMenu(); }},
                {R.drawable.ic_more, "Más", (Runnable) this::openMore},
                {R.drawable.ic_edit, "Editar", (Runnable) () -> { if (free()) a.bar().start(); }}});
        dock.setVisibility(View.GONE); chosen = new ReaderKit.Dock(a, 16); chosen.setVisibility(View.GONE);
        a.shell.addView(top, 0, new LinearLayout.LayoutParams(-1, -2)); a.shell.addView(dock, new LinearLayout.LayoutParams(-1, -2)); a.shell.addView(chosen, new LinearLayout.LayoutParams(-1, -2));
        a.editorialScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> place());
        a.editorialScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l == width || r <= l) return; boolean first = width == 0; width = r - l; if (first || !a.documentShown() || a.bar() != null && a.bar().editing()) return; a.editorialScroll.post(() -> { a.sheetWidth(width); redraw(); }); });
    }
    private int width; private int gutter() { return ReaderKit.gutter(a, width > 0 ? width : a.getResources().getDisplayMetrics().widthPixels); }
    /** Leaving: where he was, with the length of the text (written again, it starts from the top). */
    void remember() { if (a.documentShown() && !a.docKey().isEmpty()) { ReaderKit.place(a, a.docKey(), Math.round(fraction() * 1000)); ReaderKit.place(a, a.docKey() + "#", a.docText().length()); } }
    void restore() {
        int at = ReaderKit.place(a, a.docKey()), size = ReaderKit.place(a, a.docKey() + "#"), now = a.docText().length();
        if (a.docKey().isEmpty() || at < 5 || Math.abs(size - now) > now / 20) { a.editorialScroll.scrollTo(0, 0); return; } to(at / 1000f);
    }
    /** The text goes from edge to edge (the screen has its own margins). */
    LinearLayout.LayoutParams wide() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.leftMargin = p.rightMargin = -dp(16); return p; }
    /** Lets the text reach the edges: the boxes around it would cut it at their own margins. */
    void edges(ViewGroup box) { for (View v = box; v instanceof ViewGroup && v != a.editorialScroll; v = v.getParent() instanceof View ? (View) v.getParent() : null) { ((ViewGroup) v).setClipChildren(false); ((ViewGroup) v).setClipToPadding(false); } }
    private boolean free() { if (!a.isWorking()) return true; Snack.show(a, "Espera a que termine lo que se está haciendo.", null, null); return false; }

    /** The bars show only over a finished document; the logo and the form title make room for them. */
    void chrome() {
        boolean doc = a.documentShown(); if ((top.getVisibility() == View.VISIBLE) != doc) { top.setVisibility(doc ? View.VISIBLE : View.GONE); LinearLayout page = (LinearLayout) a.editorialScroll.getChildAt(0); for (int i = 0; i < a.brand; i++) page.getChildAt(i).setVisibility(doc ? View.GONE : View.VISIBLE); page.setPadding(page.getPaddingLeft(), doc ? 0 : dp(12), page.getPaddingRight(), page.getPaddingBottom()); }
        a.editorialScroll.setVerticalScrollBarEnabled(!doc);
        if (!doc) unpick(); dock.setVisibility(doc && !typing && picked == null ? View.VISIBLE : View.GONE); if (!doc) return;
        String t = a.docTitle(), by = a.docAuthor(); if (!t.contentEquals(name.getText())) name.setText(t); if (!by.contentEquals(who.getText())) who.setText(by); who.setVisibility(by.isEmpty() ? View.GONE : View.VISIBLE); tabs();
        // Still being written: to read, hear and correct. What needs the whole Word comes when it is whole.
        int whole = a.going() ? View.GONE : View.VISIBLE; tabs.setVisibility(whole); dock.getChildAt(1).setVisibility(whole); dock.getChildAt(2).setVisibility(whole);
    }
    private void tabs() {
        String is = a.selectedOutput + a.hasOutput("full") + a.hasOutput("brief"); if (is.equals(tabsFor)) return; tabsFor = is; tabs.removeAllViews();
        tabs.addView(ReaderKit.segments(a, new String[]{"Word", "Folleto"}, a.briefShown() ? 1 : 0, k -> {
            String kind = k == 1 ? "brief" : "full"; tabsFor = ""; if (kind.equals(a.selectedOutput)) return;
            if (!free()) { tabs(); return; }
            if (a.hasOutput(kind)) { a.showOutput(kind); return; }
            tabs(); a.make(k == 1);
        }), new LinearLayout.LayoutParams(0, -2, 1));
        TextView save = ReaderKit.pill(a, "Guardar", false, () -> { if (free()) a.saveOrOpen(); }); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(48)); p.leftMargin = dp(10); save.setPadding(dp(20), 0, dp(20), 0); tabs.addView(save, p);
    }
    void show(boolean visible) { on = visible; text.setVisibility(on && !look.word ? View.VISIBLE : View.GONE); a.pagesBox.setVisibility(on && look.word ? View.VISIBLE : View.GONE); }
    void typing(boolean now) { typing = now; unpick(); chrome(); }
    private void redraw() { float f = fraction(); show(on); a.renderPaper(); a.editorialScroll.post(() -> to(f)); }

    // ---- the text ---------------------------------------------------------------------------------------------------
    void render() {
        unpick(); text.removeAllViews(); views.clear(); hit = null; heads = new ArrayList<>(); headLines.clear(); show(on); text.setBackgroundColor(look.paper());
        String body = a.docText(); String[] lines = body.split("\\r?\\n", -1); int total = Math.max(1, body.length()), at = 0; List<Integer> marks = new ArrayList<>();
        LinearLayout in = new LinearLayout(a); TextView t = new TextView(a); t.setText(a.docTitle()); ReaderKit.dressCover(t, true, false); in.addView(t);
        String by = (a.docAuthor() + (a.docDate().isEmpty() ? "" : "  ·  " + a.docDate())).trim(); if (!by.isEmpty()) { TextView w = new TextView(a); w.setText(by); ReaderKit.dressCover(w, true, true); in.addView(w); }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2); cp.bottomMargin = dp(10); if (!body.trim().isEmpty()) text.addView(ReaderKit.cover(a, in, gutter()), cp);
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i].trim();
            if (!raw.isEmpty()) {
                if (WordText.level(raw) > 0) { marks.add(1 + Math.round(999f * at / total)); headLines.add(i); heads.add(new ReaderKit.Entry(1 + Math.round((pages() - 1) * (float) at / total), WordText.heading(raw), false)); }
                TextView v = line(i, raw); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.leftMargin = p.rightMargin = dp(14) + gutter(); text.addView(v, p); views.put(i, v);
            }
            at += lines[i].length() + 1;
        }
        text.addView(new View(a), new LinearLayout.LayoutParams(1, dp(28)));
        int[] m = new int[marks.size()]; for (int i = 0; i < m.length; i++) m[i] = marks.get(i);
        rail.set(1000, m, (to, released) -> { unpick(); moving = !released; to((to - 1) / 999f); }); a.editorialScroll.post(this::place);
    }
    private TextView line(int i, String raw) {
        TextView v = new TextView(a); boolean red = raw.startsWith("!! "); String shown = red ? raw.substring(3) : raw;
        v.setText(TranslateSheet.rich(ParaFormat.of(shown).text.replaceAll("^#+\\s*", ""))); ReaderKit.dress(v, shown, look); if (red) v.setTextColor(look.dark ? 0xffff8a80 : 0xffb3261e);
        if (DocPages.findQ != null) { android.text.SpannableString sp = new android.text.SpannableString(v.getText()); int at = DocPages.mark(sp, DocPages.findQ, new int[]{0}, i == DocPages.findLine ? DocPages.findNth : -1); for (android.text.style.BackgroundColorSpan b : sp.getSpans(0, sp.length(), android.text.style.BackgroundColorSpan.class)) sp.setSpan(new android.text.style.ForegroundColorSpan(0xff161616), sp.getSpanStart(b), sp.getSpanEnd(b), 0); v.setText(sp); if (at >= 0) { hit = v; hitOff = at; } }
        float[] tap = {-1, -1}; v.setOnTouchListener((x, e) -> { if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { tap[0] = e.getX(); tap[1] = e.getY(); } return false; });
        v.setOnClickListener(x -> { if (a.isWorking()) { free(); return; } if (a.bar().on()) type(i, tap[0], tap[1]); else if (red) a.redMenu(i, false); else if (picked == v) unpick(); else pick(i, v, raw); });
        return v;
    }
    /** The word found is brought near the top; false when the sheets are the ones on screen. */
    boolean find() {
        if (look.word) return false;
        a.editorialScroll.post(() -> { if (hit != null && hit.getLayout() != null) a.editorialScroll.smoothScrollTo(0, Math.max(0, y(hit) + hit.getLayout().getLineTop(hit.getLayout().getLineForOffset(hitOff)) - dp(120))); }); return true;
    }

    // ---- where he is ------------------------------------------------------------------------------------------------
    private int pages() { return Math.max(1, a.pageCount); }
    private int y(View v) { int y = 0; for (View x = v; x != null && x != a.editorialScroll; x = x.getParent() instanceof View ? (View) x.getParent() : null) y += x.getTop(); return y; }
    private View doc() { return look.word ? a.pagesBox : text; }
    private int range() { return Math.max(1, doc().getHeight() - a.editorialScroll.getHeight()); }
    private float fraction() { return Math.max(0, Math.min(1, (a.editorialScroll.getScrollY() - y(doc())) / (float) range())); }
    private int page() { return 1 + Math.round(fraction() * (pages() - 1)); }
    private void to(float f) { a.editorialScroll.scrollTo(0, y(doc()) + Math.round(f * range())); place(); }
    private void place() { if (!moving) rail.page(1 + Math.round(fraction() * 999)); int p = page(); android.text.SpannableString s = new android.text.SpannableString(p + " / " + pages()); int cut = String.valueOf(p).length(); s.setSpan(new android.text.style.ForegroundColorSpan(StudioUi.MUTED), cut, s.length(), 0); if (!s.toString().contentEquals(count.getText())) count.setText(s); }
    private void toHead(int k) { toLine(headLines.get(k)); }
    void line(int ln) { a.editorialScroll.post(() -> { toLine(ln); unpick(); tapped(ln); }); }
    private void toLine(int ln) {
        if (!look.word) { TextView v = views.get(ln); if (v != null) a.editorialScroll.smoothScrollTo(0, Math.max(0, y(v) - dp(8))); return; }
        for (int i = 0; i < a.pagesBox.getChildCount(); i++) { View h = a.pagesBox.getChildAt(i); if (h.getTag() instanceof View && DocPages.pageShows((View) h.getTag(), ln)) { a.editorialScroll.smoothScrollTo(0, y(h)); return; } }
    }

    // ---- one paragraph ----------------------------------------------------------------------------------------------
    private void unpick() { if (picked == null) return; picked.setBackground(null); picked = null; chosen.setVisibility(View.GONE); chrome(); }
    /** A paragraph touched on the sheets. */
    void tapped(int i) {
        TextView v = views.get(i); String[] ls = a.docText().split("\\r?\\n", -1); if (v == null || i >= ls.length) return;
        if (picked == v) unpick(); else pick(i, v, ls[i].trim());
    }
    private void pick(int i, TextView v, String raw) {
        boolean was = picked != null; unpick(); picked = v; v.setBackground(StudioUi.shape(a, look.picked(), 0, 8)); dock.setVisibility(View.GONE); boolean head = WordText.level(raw) > 0; String whole = a.docText();
        ReaderKit.panel(a, chosen, head ? "Este subtítulo" : "Este párrafo", !head && raw.length() > 60 && a.spanish() && !a.going() ? () -> ReaderKit.another(a, ParaFormat.of(raw).text.replace("*", ""), () -> BookTranslation.another(a, raw, whole, ""), now -> put(i, raw, now, false)) : null,
                () -> { a.bar().start(); if (!look.word) type(i, -1, -1); }, head ? "Es texto normal" : "Es un subtítulo", () -> put(i, raw, (head ? "" : "## ") + DocStructure.bare(raw), false), this::unpick, 0);
        if (!head && a.canHear()) chosen.addView(ReaderKit.pill(a, "Oír en la clase", false, () -> { unpick(); a.hear(i, null); }), chosen.getChildCount() - 1, ReaderKit.wide(a, 48, 10));
        if (!was) ReaderKit.rise(chosen);
    }
    private void put(int i, String raw, String now, boolean learn) {
        String[] ls = a.docText().split("\\r?\\n", -1); if (i >= ls.length || !ls[i].trim().equals(raw)) return; ls[i] = now; String before = a.docText();
        if (learn) BookTranslation.learnCorrection(a, ParaFormat.of(raw).text, ParaFormat.of(now).text); a.setDocText(String.join("\n", ls)); Snack.show(a, learn ? "Guardado · la app aprende de tu corrección." : "Guardado.", learn ? null : "Deshacer", learn ? null : () -> a.setDocText(before));
    }
    /** Typing in the paragraph's own place. */
    private void type(int i, float x, float y) {
        InlineBar bar = a.bar(); bar.finish(); TextView v = views.get(i); if (v == null || !(v.getParent() instanceof ViewGroup)) return; String[] ls = a.docText().split("\\r?\\n", -1); if (i >= ls.length) return; String raw = ls[i].trim(), mark = raw.startsWith("!! ") ? "!! " : "", clean = raw.substring(mark.length());
        EditText e = new EditText(a); ReaderKit.dress(e, clean, look); int l = e.getPaddingLeft(), t = e.getPaddingTop(), r = e.getPaddingRight(), b = e.getPaddingBottom(); android.graphics.drawable.GradientDrawable g = StudioUi.shape(a, look.paper(), 0, 4); g.setStroke(dp(2), 0xff2bb8a6); e.setBackground(g); e.setPadding(l, t, r, b);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        ViewGroup in = (ViewGroup) v.getParent(); int k = in.indexOfChild(v); ViewGroup.LayoutParams p = v.getLayoutParams(); in.removeViewAt(k); in.addView(e, k, p);
        bar.edit(e, clean, 'i', now -> { if (now.equals(clean)) { int j = text.indexOfChild(e); if (j >= 0) { text.removeViewAt(j); text.addView(v, j, p); } } else put(i, raw, now.isEmpty() ? "" : mark + now, true); });
        if (x >= 0) e.post(() -> { if (e.getLayout() != null) e.setSelection(Math.max(0, Math.min(e.length(), e.getOffsetForPosition(x, y)))); });
    }

    // ---- Más --------------------------------------------------------------------------------------------------------
    private void openMore() {
        unpick(); a.fillMore(); if (more.getParent() instanceof ViewGroup) ((ViewGroup) more.getParent()).removeView(more); ScrollView s = new ScrollView(a); s.addView(more); s.setVerticalScrollBarEnabled(false); ReaderKit.letter(more);
        moreSheet = new Sheet(a).setTitle("Más").setView(s); moreSheet.show();
    }
    /** Called before anything in there runs: what it opens is not left behind the sheet. */
    void closeMore() { if (moreSheet != null) { moreSheet.dismiss(); moreSheet = null; } }
}
