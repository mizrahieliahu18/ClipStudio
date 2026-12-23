package com.clipstudio.local;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;

/**
 * A translated book, to read and to correct. Moving is on top (the class being read, the page, the rail), acting is
 * at the bottom (Índice, Buscar, Mejorar, Editar). Each class opens with its cover. Tap a paragraph for another version
 * of it, to correct it, or to say it is a title. The sheets of the Word are one tap away in "Aa".
 * Pages are built only as they come on screen (a list, not 465 pages at once).
 */
final class BookReader {
    private final MainActivity a; private final BookTranslation b; private final JSONArray done;
    private final ReaderKit.Look look; private final Dialog d; private final FrameLayout frame; private final ListView list;
    private final TextView name, count; private final ReaderKit.Rail rail; private final LinearLayout dock, chosen, bubble; private final TextView bubblePage, bubbleName;
    private final InlineBar bar; private final Map<Integer, View> built = new HashMap<>(); private final Map<Integer, String> why = new HashMap<>();
    private List<ReaderKit.Entry> classes = new ArrayList<>(); private int page = 1; private TextView picked; private int bottomInset; private boolean dockShown = true;
    private float inch, pt;
    // Search: the word asked, which match is shown (page, n-th on it) and where it fell.
    private String find; private int findPage = -1, findNth = -1, findAt = -1, hitOff; private TextView hit;

    static void open(MainActivity a, BookTranslation b) { b.fixTitles(); new BookReader(a, b); }
    private int dp(int n) { return StudioUi.dp(a, n); }

    private BookReader(MainActivity a, BookTranslation b) {
        this.a = a; this.b = b; done = b.state.optJSONArray("done"); look = new ReaderKit.Look(a);
        d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); frame = new FrameLayout(a); frame.setBackgroundColor(StudioUi.BG);
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); frame.addView(root, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(a); head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = new ImageView(a); back.setImageResource(R.drawable.ic_back); back.setImageTintList(ColorStateList.valueOf(StudioUi.TEXT)); back.setPadding(dp(10), dp(10), dp(10), dp(10));
        back.setContentDescription("Volver"); StudioUi.pressable(back); back.setOnClickListener(v -> d.dismiss()); head.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        name = ReaderKit.words(a, b.title(), 15, StudioUi.TEXT, 700); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); name.setPadding(dp(4), 0, dp(10), 0);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        count = ReaderKit.words(a, "", 14, StudioUi.TEXT, 700); count.setGravity(Gravity.CENTER); count.setSingleLine(true); count.setPadding(dp(14), 0, dp(14), 0);
        count.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 22)); StudioUi.pressable(count); head.addView(count, new LinearLayout.LayoutParams(-2, dp(44)));
        TextView aa = ReaderKit.words(a, "Aa", 18, StudioUi.TEXT, 700); aa.setGravity(Gravity.CENTER); aa.setContentDescription("Letra y vista"); StudioUi.pressable(aa); head.addView(aa, new LinearLayout.LayoutParams(dp(52), dp(44)));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));
        rail = new ReaderKit.Rail(a); LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(40)); rp.leftMargin = rp.rightMargin = dp(12); root.addView(rail, rp); rp.height = dp(48); rp.topMargin = -dp(6);
        // The class name is also the way to the others.
        ReaderKit.role(name); name.setMinHeight(dp(44)); name.setGravity(Gravity.CENTER_VERTICAL); name.setOnClickListener(v -> index());

        FrameLayout stage = new FrameLayout(a); root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        list = new ListView(a); list.setDivider(null); list.setSelector(new android.graphics.drawable.ColorDrawable(0)); list.setVerticalScrollBarEnabled(false); list.setClipToPadding(false);
        list.setItemsCanFocus(true); list.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS); stage.addView(list, new FrameLayout.LayoutParams(-1, -1));
        if (done.length() == 0) { TextView e = ReaderKit.words(a, "Todavía no hay páginas traducidas.", 16, StudioUi.MUTED, 500); e.setGravity(Gravity.CENTER); stage.addView(e, new FrameLayout.LayoutParams(-1, -1)); }
        bubble = new LinearLayout(a); bubble.setOrientation(LinearLayout.VERTICAL); bubble.setGravity(Gravity.CENTER_HORIZONTAL); bubble.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 16)); bubble.setPadding(dp(16), dp(12), dp(16), dp(12)); bubble.setVisibility(View.GONE); bubble.setElevation(dp(8));
        bubblePage = ReaderKit.words(a, "", 13, StudioUi.ON_ACCENT, 600); bubbleName = ReaderKit.words(a, "", 16, StudioUi.ON_ACCENT, 700); bubbleName.setGravity(Gravity.CENTER); bubble.addView(bubblePage); bubble.addView(bubbleName);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-1, -2); bp.setMargins(dp(16), dp(10), dp(16), 0); stage.addView(bubble, bp);

        InlineBar[] self = {null};
        dock = ReaderKit.dock(a, new Object[][]{
                {R.drawable.ic_index, "Índice", (Runnable) this::index},
                {R.drawable.ic_search, "Buscar", (Runnable) () -> self[0].search()},
                {R.drawable.ic_improve, "Mejorar", (Runnable) this::improve},
                {R.drawable.ic_edit, "Editar", (Runnable) () -> self[0].start()}});
        frame.addView(dock, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        chosen = new ReaderKit.Dock(a, 16); chosen.setOrientation(LinearLayout.VERTICAL); chosen.setBackgroundColor(StudioUi.BG); chosen.setClickable(true); chosen.setElevation(dp(8)); chosen.setVisibility(View.GONE); frame.addView(chosen, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        bar = self[0] = new InlineBar(a, frame, finder(), false);
        bar.onMode(() -> { unpick(); dock.setVisibility(View.GONE); }, () -> { dock.setVisibility(View.VISIBLE); showDock(true); });
        bar.onHeight(h -> list.setPadding(0, list.getPaddingTop(), 0, foot() + h)); bar.scrollBy(dy -> list.smoothScrollBy(dy, 160));

        JSONArray flags = b.state.optJSONArray("flags"); for (int i = 0; flags != null && i < flags.length(); i++) why.put(flags.optJSONObject(i).optInt("page"), flags.optJSONObject(i).optString("why"));
        list.setAdapter(new android.widget.BaseAdapter() {
            public int getCount() { return done.length(); }
            public Object getItem(int i) { return i; }
            public long getItemId(int i) { return i; }
            @Override public int getItemViewType(int i) { return IGNORE_ITEM_VIEW_TYPE; } // each page is its own view, never recycled into another
            public View getView(int i, View old, ViewGroup parent) {
                View v = built.get(i);
                if (v == null) { if (!bar.editing()) built.keySet().removeIf(k -> Math.abs(k - i) > 8); v = page(i); built.put(i, v); }
                if (v.getParent() instanceof ViewGroup && v.getParent() != parent) ((ViewGroup) v.getParent()).removeView(v);
                return v;
            }
        });
        // While a paragraph is being typed the pages hold still (it sits on top of them, not inside the list).
        list.setOnTouchListener((v, e) -> bar.editing() && e.getActionMasked() == MotionEvent.ACTION_MOVE);
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            private int item, top;
            public void onScrollStateChanged(android.widget.AbsListView v, int s) { }
            public void onScroll(android.widget.AbsListView v, int first, int n, int total) {
                View c = v.getChildAt(0); if (c == null) return;
                int y = c.getTop(), move = first == item ? top - y : (first - item) * dp(100); 
                if (Math.abs(move) > dp(6)) { showDock(move < 0 || first == 0 && y > -dp(40)); item = first; top = y; }
                at(first + (c.getBottom() < v.getHeight() / 3 && first + 1 < total ? 2 : 1));
            }
        });
        count.setOnClickListener(v -> ReaderKit.goTo(a, page, Math.max(1, done.length()), this::nameAt, this::go)); count.setContentDescription("Ir a una página");
        aa.setOnClickListener(v -> { unpick(); ReaderKit.lookSheet(a, look, this::redraw, () -> { TranslateSheet.pendingSave = b.folder; TranslateSheet.save(a, b); }); });
        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
            head.setPadding(dp(6), s.top + dp(6), dp(4), dp(4)); bottomInset = s.bottom; dock.setPadding(dp(8), dp(8), dp(8), dp(8) + s.bottom);
            list.setPadding(0, list.getPaddingTop(), 0, foot()); return in;
        });
        d.setOnDismissListener(x -> { if (bar.on()) bar.stop(); });
        // Turned sideways (or a window made narrower): the pages are laid out again for the new width.
        list.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> { if (r - l != wide && r > l && !bar.editing()) { boolean first = wide == 0; wide = r - l; if (first && ReaderKit.gutter(a, wide) == ReaderKit.gutter(a, a.getResources().getDisplayMetrics().widthPixels)) return; measure(); list.post(this::redraw); } });
        // Atrás closes what is open first: the typing, the search, the chosen paragraph; only then the book.
        d.setOnKeyListener((x, code, e) -> {
            if (code != KeyEvent.KEYCODE_BACK || (!bar.on() && picked == null)) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) { if (bar.on()) bar.stop(); else unpick(); } return true;
        });
        measure(); classes(); int left = Math.min(done.length(), ReaderKit.place(a, b.folder.getName())); at(Math.max(1, left)); redraw();
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); d.setContentView(frame); ReaderKit.bars(d); d.show();
        if (b.trialReady()) list.post(this::three);
        else if (left > 1) say("Sigues en la página " + left + ".", "Ir al principio", () -> go(1));
    }
    private void index() { unpick(); ReaderKit.index(a, classes, page, "Este libro todavía no tiene títulos de clase. Toca el renglón que sea un título y elige \"Es un título\".", k -> go(classes.get(k).page)); }
    private int foot() { return dp(76) + bottomInset + dp(20); }
    private int wide; private int gutter() { return look.word ? 0 : ReaderKit.gutter(a, wide > 0 ? wide : a.getResources().getDisplayMetrics().widthPixels); }
    private void measure() { inch = (Math.min(a.getResources().getDisplayMetrics().widthPixels, dp(760)) - dp(20)) / 8.5f; pt = inch / 72f; }

    // ---- where he is ------------------------------------------------------------------------------------------------
    private void classes() {
        classes = new ArrayList<>(); List<Integer> marks = new ArrayList<>();
        for (int i = 0; i < done.length(); i++) for (String l : done.optString(i).split("\n")) {
            if (WordText.level(l) != 1) continue;
            String t = WordText.heading(l); boolean group = DocStructure.perasha(t); classes.add(new ReaderKit.Entry(i + 1, t, group)); if (!group) marks.add(i + 1);
        }
        int[] m = new int[marks.size()]; for (int i = 0; i < m.length; i++) m[i] = marks.get(i);
        rail.set(done.length(), m, (to, released) -> {
            unpick(); page = to; paintPlace(); if (!released && bubble.getVisibility() != View.VISIBLE && StudioUi.motion()) { bubble.setAlpha(0f); bubble.setTranslationY(-dp(8)); bubble.animate().alpha(1f).translationY(0).setDuration(150).setInterpolator(StudioUi.EASE_OUT).start(); } bubble.setVisibility(released ? View.GONE : View.VISIBLE); bubblePage.setText("Página " + to); String n = nameAt(to); bubbleName.setText(n); bubbleName.setVisibility(n.isEmpty() ? View.GONE : View.VISIBLE);
            if (released) go(to);
        });
    }
    private String nameAt(int p) { String n = ""; for (ReaderKit.Entry e : classes) if (!e.group && e.page <= p) n = e.title; return n; }
    private void at(int p) { if (bubble.getVisibility() == View.VISIBLE || p == page && count.length() > 0) return; page = Math.max(1, Math.min(Math.max(1, done.length()), p)); ReaderKit.place(a, b.folder.getName(), page); paintPlace(); }
    private void paintPlace() {
        String n = nameAt(page); name.setText(n.isEmpty() ? b.title() : n); rail.page(page);
        android.text.SpannableString s = new android.text.SpannableString(page + " / " + done.length()); int cut = String.valueOf(page).length(); s.setSpan(new android.text.style.ForegroundColorSpan(StudioUi.MUTED), cut, s.length(), 0); count.setText(s);
    }
    private void go(int p) { unpick(); list.setSelectionFromTop(p - 1, 0); page = 0; at(p); showDock(true); }
    private void showDock(boolean on) {
        if (on == dockShown) return; dockShown = on; float y = on ? 0 : dock.getHeight();
        if (StudioUi.motion()) dock.animate().translationY(y).setDuration(200).setInterpolator(StudioUi.EASE_OUT).start(); else dock.setTranslationY(y);
    }
    private void redraw() {
        int p = Math.max(1, page); built.clear(); list.setBackgroundColor(look.word ? 0xff2a2a2a : look.paper());
        ((android.widget.BaseAdapter) list.getAdapter()).notifyDataSetChanged(); list.post(() -> list.setSelectionFromTop(p - 1, 0));
    }

    // ---- a page -----------------------------------------------------------------------------------------------------
    private View page(int i) {
        LinearLayout pg = new LinearLayout(a); pg.setOrientation(LinearLayout.VERTICAL); List<String> ps = new ArrayList<>();
        for (String s : BookTranslation.polish(done.optString(i)).split("\\n\\s*\\n")) if (!s.trim().isEmpty()) ps.add(s.trim());
        if (look.word) { pg.setBackgroundColor(0xffffffff); pg.setMinimumHeight((int) (inch * 11)); pg.setPadding((int) inch, (int) inch, (int) inch, (int) (inch * .6f)); } else pg.setPadding(0, 0, 0, dp(6));
        if (why.containsKey(i + 1)) { TextView w = ReaderKit.words(a, "Revisar: " + why.get(i + 1), look.word ? 12 : 14, look.dark && !look.word ? 0xffff8a80 : 0xffb3261e, 600); w.setPadding(look.word ? 0 : dp(24) + gutter(), dp(14), look.word ? 0 : dp(24) + gutter(), dp(8)); pg.addView(w); }
        for (int k = 0; k < ps.size(); k++) {
            if (look.word || WordText.level(ps.get(k)) != 1) { pg.addView(paragraph(i, ps.get(k), 0), side()); continue; }
            // The cover: the perashá (if it comes first), the title and its Pasuk.
            LinearLayout in = new LinearLayout(a);
            for (; k < ps.size() && WordText.level(ps.get(k)) == 1; k++) in.addView(paragraph(i, ps.get(k), DocStructure.perasha(WordText.heading(ps.get(k))) ? 3 : 1));
            if (k < ps.size() && DocStructure.opener(ps.get(k))) in.addView(paragraph(i, ps.get(k), 2)); else k--;
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2); cp.bottomMargin = dp(14); if (pg.getChildCount() > 0) cp.topMargin = dp(20); pg.addView(ReaderKit.cover(a, in, gutter()), cp);
        }
        pg.addView(foot(i), new LinearLayout.LayoutParams(-1, look.word ? 0 : -2, look.word ? 1 : 0));
        if (find != null) mark(pg, i, new int[]{0});
        if (!look.word) return pg;
        FrameLayout holder = new FrameLayout(a); FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(inch * 8.5f), -2, Gravity.CENTER_HORIZONTAL); lp.topMargin = dp(10); lp.bottomMargin = dp(4); holder.addView(pg, lp); return holder;
    }
    private LinearLayout.LayoutParams side() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); if (!look.word) p.leftMargin = p.rightMargin = dp(14) + gutter(); return p; }
    /** The page's number, how it was made, and the version it had before. */
    private View foot(int i) {
        String prior = b.previousOf(i), l = b.labelOf(i) + (prior.isEmpty() ? "" : "  ·  Ver la anterior"); android.text.SpannableString s = new android.text.SpannableString(l);
        int soft = look.dark && !look.word ? 0xff9a9a9a : 0xff626262, link = look.dark && !look.word ? StudioUi.BRAND_MINT : 0xff00695c;
        if (!prior.isEmpty()) s.setSpan(new android.text.style.ForegroundColorSpan(link), l.length() - "Ver la anterior".length(), l.length(), 0);
        TextView n = ReaderKit.words(a, "", 12, soft, 600); n.setText(s); n.setGravity(look.word ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL : Gravity.CENTER); n.setMinHeight(dp(look.word ? 20 : 48)); n.setPadding(dp(24), dp(8), dp(24), dp(8));
        if (look.word) n.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, pt * 10);
        if (!prior.isEmpty()) n.setOnClickListener(v -> before(i, prior)); return n;
    }
    private void before(int i, String prior) {
        TextView t = new TextView(a); t.setText(TranslateSheet.rich(prior.replaceAll("(?m)^#+\\s*", "").replaceAll("⟦[^⟧]*⟧ ?", ""))); t.setTextSize(16); t.setTypeface(ReaderKit.serif(false, false)); t.setLineSpacing(0, 1.2f); t.setTextColor(StudioUi.TEXT); t.setTextIsSelectable(true);
        android.widget.ScrollView s = new android.widget.ScrollView(a); s.addView(t); s.setLayoutParams(new ViewGroup.LayoutParams(-1, (int) (a.getResources().getDisplayMetrics().heightPixels * .55f)));
        new Sheet(a).setTitle("Página " + (i + 1) + ", como estaba").setView(s).setPositiveButton("Volver a esta", (x, w) -> { try { b.swapPrevious(i); again(i); say("Volvió la de antes.", "Deshacer", () -> { try { b.swapPrevious(i); again(i); } catch (Exception e) { say("No se pudo: " + e.getMessage()); } }); } catch (Exception e) { say("No se pudo: " + e.getMessage()); } }).setNegativeButton("Cerrar", null).show();
    }
    private void again(int i) { built.remove(i); classes(); ((android.widget.BaseAdapter) list.getAdapter()).notifyDataSetChanged(); }
    private void say(String t) { say(t, null, null); }
    private void say(String t, String action, Runnable run) { if (d.isShowing()) Snack.show(a, frame, t, action, run); else TranslateSheet.toast(a, t); }

    /** {@code role}: 0 in the text; on a cover, 1 the title, 2 the Pasuk, 3 the perashá. */
    private void dress(TextView t, String raw, int role) {
        if (role > 0) ReaderKit.dressCover(t, role != 2, role == 3); else if (look.word) sheet(t, raw); else ReaderKit.dress(t, raw, look);
    }
    /** As on the sheet of the Word. */
    private void sheet(TextView t, String raw) {
        ParaFormat pf = ParaFormat.of(raw); int lv = WordText.level(raw); t.setTextColor(lv > 0 ? 0xff10253b : 0xff111111); t.setTypeface(ReaderKit.serif(lv > 0, false));
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, pt * (lv == 1 ? 19 : lv == 2 ? 15 : 11.5f)); t.setLineSpacing(0, 1.12f);
        t.setGravity((pf.align == 'c' || lv == 1 && pf.align == 0 ? Gravity.CENTER_HORIZONTAL : pf.align == 'd' ? Gravity.END : Gravity.START) | Gravity.TOP);
        t.setTextDirection(pf.rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_FIRST_STRONG);
        t.setJustificationMode(lv == 0 && (pf.align == 0 || pf.align == 'j') ? android.text.Layout.JUSTIFICATION_MODE_INTER_WORD : android.text.Layout.JUSTIFICATION_MODE_NONE);
        t.setPadding(0, (int) (pt * (lv > 0 ? 6 : 0)), 0, (int) (pt * 7));
    }
    private TextView paragraph(int i, String raw, int role) {
        TextView t = new TextView(a); t.setText(TranslateSheet.rich(ParaFormat.of(raw).text.replaceAll("^#+\\s*", ""))); t.setTag(raw); dress(t, raw, role);
        float[] tap = {-1, -1}; t.setOnTouchListener((v, e) -> { if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { tap[0] = e.getX(); tap[1] = e.getY(); } return false; });
        t.setOnClickListener(v -> { if (bar.on()) type(i, t, raw, role, tap[0], tap[1]); else if (picked == t) unpick(); else pick(i, t, raw, role); });
        return t;
    }

    // ---- one paragraph ----------------------------------------------------------------------------------------------
    private void unpick() { if (picked == null) return; picked.setBackground(null); picked = null; chosen.setVisibility(View.GONE); if (!bar.on()) dock.setVisibility(View.VISIBLE); }
    private void pick(int i, TextView t, String raw, int role) {
        boolean was = picked != null; unpick(); picked = t; t.setBackground(StudioUi.shape(a, role > 0 ? 0xff1d4a44 : look.picked(), 0, 8)); dock.setVisibility(View.GONE);
        boolean head = WordText.level(raw) > 0, prose = !head && raw.length() > 60 && role == 0;
        ReaderKit.panel(a, chosen, head ? "Este título" : "Este párrafo", prose ? () -> another(i, t, raw) : null, () -> { bar.start(); type(i, t, raw, role, -1, -1); }, head ? "Qué es" : "Es un título", () -> kind(i, t, raw), this::unpick, bottomInset); if (!was) ReaderKit.rise(chosen);
        // Behind the panel: the paragraph is brought above it.
        chosen.post(() -> { int[] p = new int[2], c = new int[2]; t.getLocationOnScreen(p); chosen.getLocationOnScreen(c); int over = Math.min(p[1] + t.getHeight(), p[1] + dp(220)) + dp(16) - c[1]; if (over > 0) list.smoothScrollBy(over, 220); });
    }
    private void kind(int i, TextView t, String raw) {
        new Sheet(a).setTitle("Este renglón es…").setItems(new CharSequence[]{"Título de una clase", "Subtítulo", "Texto normal"}, (x, w) -> replace(i, t, raw, (w == 0 ? "# " : w == 1 ? "## " : "") + DocStructure.bare(raw), false)).show();
    }
    private void another(int i, TextView t, String raw) {
        ReaderKit.another(a, ParaFormat.of(raw).text.replace("*", ""), () -> BookTranslation.another(a, raw, b.state.optJSONArray("done").optString(i), b.original(i)), now -> replace(i, t, raw, now, false));
    }
    /** The paragraph changed: the page is saved from what is on the screen ("" removes it). */
    private void replace(int i, TextView t, String raw, String now, boolean learn) {
        if (now.equals(raw)) return; t.setTag(now); String before = done.optString(i);
        View pg = built.get(i); if (pg == null) return;
        try { b.setPage(i, collect((ViewGroup) pg, new StringBuilder()).toString()); } catch (Exception e) { say("No se pudo guardar: " + e.getMessage()); return; }
        again(i);
        if (learn) { BookTranslation.learnCorrection(a, ParaFormat.of(raw).text, ParaFormat.of(now).text); say("Guardado · la app aprende de tu corrección (" + BookTranslation.corrections(a) + ")."); TranslateSheet.offerEverywhere(a, b, raw, now); }
        else say("Guardado.", "Deshacer", () -> { try { b.setPage(i, before); again(i); } catch (Exception e) { say("No se pudo: " + e.getMessage()); } });
    }
    private static StringBuilder collect(ViewGroup g, StringBuilder out) {
        for (int k = 0; k < g.getChildCount(); k++) {
            View v = g.getChildAt(k);
            if (v.getTag() instanceof String) { if (!((String) v.getTag()).isEmpty()) out.append(out.length() > 0 ? "\n\n" : "").append((String) v.getTag()); }
            else if (v instanceof ViewGroup) collect((ViewGroup) v, out);
        }
        return out;
    }
    /** Typing right on the page: a box goes on top of the paragraph, same letter and place. */
    private void type(int i, TextView t, String raw, int role, float x, float y) {
        bar.finish(); int want = dp(96); int[] tf = new int[2], lf = new int[2]; t.getLocationOnScreen(tf); list.getLocationOnScreen(lf); View item = built.get(i); int now = tf[1] - lf[1];
        if (item != null && Math.abs(now - want) > dp(8)) list.setSelectionFromTop(i, item.getTop() - list.getPaddingTop() - (now - want));
        t.postDelayed(() -> {
            if (!t.isAttachedToWindow() || bar.editing()) return;
            int[] at = new int[2], fr = new int[2]; t.getLocationOnScreen(at); frame.getLocationOnScreen(fr);
            EditText e = new EditText(a); dress(e, raw, role); android.graphics.drawable.GradientDrawable g = StudioUi.shape(a, role > 0 ? ReaderKit.COVER : look.word ? 0xffffffff : look.paper(), 0, 4); g.setStroke(dp(2), 0xff2bb8a6); int[] pad = {t.getPaddingLeft(), t.getPaddingTop(), t.getPaddingRight(), t.getPaddingBottom()}; e.setBackground(g); e.setPadding(pad[0], pad[1], pad[2], pad[3]); e.setElevation(dp(4));
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(t.getWidth(), -2); lp.leftMargin = at[0] - fr[0]; lp.topMargin = at[1] - fr[1]; frame.addView(e, lp); t.setVisibility(View.INVISIBLE);
            char shown = role > 0 || look.word && WordText.level(raw) == 1 ? 'c' : look.word && WordText.level(raw) == 0 ? 'j' : 'i';
            bar.edit(e, raw, shown, out -> { frame.removeView(e); t.setVisibility(View.VISIBLE); replace(i, t, raw, out, true); }, true);
            if (x >= 0) e.post(() -> { if (e.getLayout() != null) e.setSelection(Math.max(0, Math.min(e.length(), e.getOffsetForPosition(x, y)))); });
        }, 60);
    }

    // ---- Mejorar ----------------------------------------------------------------------------------------------------
    private void three() { ThreeWays.open(a, b, () -> { classes(); redraw(); }); }
    private void improve() {
        if (done.length() == 0) return; if (b.trialReady()) { three(); return; }
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); int[] what = {0}, scope = {0}; Sheet[] sheet = {null}; TextView[] go = {null};
        EditText some = StudioUi.edit(a); some.setHint("Ej.: 5, 20, 54  o  10-30"); some.setSingleLine(true); some.setInputType(android.text.InputType.TYPE_CLASS_PHONE); some.setVisibility(View.GONE);
        LinearLayout[] where = {null};
        Runnable paint = () -> {
            boolean three = what[0] == 2; where[0].setVisibility(three ? View.GONE : View.VISIBLE); some.setVisibility(!three && scope[0] == 1 ? View.VISIBLE : View.GONE);
            go[0].setText(three ? "Escribir tres versiones de la página " + page : (what[0] == 0 ? "Pulir " : "Traducir de nuevo ") + (scope[0] == 0 ? "la página " + page : scope[0] == 1 ? "esas páginas" : "todo el libro"));
        };
        box.addView(ReaderKit.answers(a, new String[][]{{"Suena mal", "Dice lo correcto, pero está seco o cortado. Se reescribe con tu estilo."}, {"Está mal traducido", "Se vuelve a leer el hebreo y se traduce de nuevo."},
                {"No suena a mí", "Escribe esta página de tres maneras. Tú eliges una y todo el libro sigue así."}}, 0, k -> { what[0] = k; paint.run(); }));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2); sp.topMargin = dp(14); where[0] = ReaderKit.segments(a, new String[]{"Esta página", "Algunas", "Todo"}, 0, k -> { scope[0] = k; paint.run(); }); box.addView(where[0], sp);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-1, dp(52)); ep.topMargin = dp(12); box.addView(some, ep);
        go[0] = ReaderKit.pill(a, "", true, () -> {
            if (what[0] == 2) { sheet[0].dismiss(); try { b.queueTrial(page); d.dismiss(); TranslateSheet.start(a, b); } catch (Exception e) { say(e.getMessage()); } return; }
            List<Integer> ps = scope[0] == 0 ? java.util.Collections.singletonList(page) : BookTranslation.parsePages(scope[0] == 2 ? "1-" + done.length() : some.getText().toString(), done.length());
            if (ps.isEmpty()) { some.setError("Escribe páginas como 5, 20, 54 o 10-30."); return; }
            sheet[0].dismiss(); Runnable start = () -> { try { if (what[0] == 0) b.queuePolish(ps); else b.queueRedo(ps); d.dismiss(); TranslateSheet.start(a, b); } catch (Exception e) { say(e.getMessage()); } };
            if (ps.size() < 30) start.run(); else Popup.show(a, false, what[0] == 0 ? "¿Pulo " + ps.size() + " páginas?" : "¿Traduzco otra vez " + ps.size() + " páginas?", "Puede tardar varios días con Gemini gratis. Lo que ya está no se pierde: se guarda para comparar.", "Empezar", start, "Cancelar", null);
        });
        box.addView(go[0], ReaderKit.wide(a, 54, 16)); TextView keep = ReaderKit.words(a, "La versión de ahora se guarda para comparar.", 13, StudioUi.MUTED, 500); keep.setGravity(Gravity.CENTER); keep.setPadding(0, dp(12), 0, 0); box.addView(keep, new LinearLayout.LayoutParams(-1, -2));
        paint.run(); sheet[0] = new Sheet(a).setTitle("¿Qué le falta?").setView(box); sheet[0].show();
    }

    // ---- search -----------------------------------------------------------------------------------------------------
    private void mark(ViewGroup g, int i, int[] seen) {
        for (int k = 0; k < g.getChildCount(); k++) {
            View c = g.getChildAt(k);
            if (c instanceof TextView && c.getTag() instanceof String) {
                android.text.SpannableString sp = new android.text.SpannableString(((TextView) c).getText()); int at = DocPages.mark(sp, find, seen, i == findPage ? findNth : -1);
                for (android.text.style.BackgroundColorSpan m : sp.getSpans(0, sp.length(), android.text.style.BackgroundColorSpan.class)) sp.setSpan(new android.text.style.ForegroundColorSpan(0xff161616), sp.getSpanStart(m), sp.getSpanEnd(m), 0);
                ((TextView) c).setText(sp); if (at >= 0) { hit = (TextView) c; hitOff = at; }
            } else if (c instanceof ViewGroup) mark((ViewGroup) c, i, seen);
        }
    }
    private void refind() { built.clear(); hit = null; ((android.widget.BaseAdapter) list.getAdapter()).notifyDataSetChanged(); }
    private InlineBar.Finder finder() {
        return new InlineBar.Finder() {
            public int count(String q) { return b.countPlain(q); }
            public int go(String q, int dir) {
                String k = q.toLowerCase(); List<int[]> hits = new ArrayList<>(); // every match in the book: (page, n-th on it)
                for (int i = 0; i < done.length(); i++) { String t = done.optString(i).toLowerCase(); int nth = 0; for (int f = t.indexOf(k); f >= 0; f = t.indexOf(k, f + k.length())) hits.add(new int[]{i, nth++}); }
                if (hits.isEmpty()) { clear(); return 0; }
                if (!q.equals(find)) { int at = 0; while (at < hits.size() && hits.get(at)[0] < page - 1) at++; findAt = dir > 0 ? at - 1 : at; } // a new word starts from this page
                findAt = ((findAt + dir) % hits.size() + hits.size()) % hits.size(); find = q; findPage = hits.get(findAt)[0]; findNth = hits.get(findAt)[1]; refind(); list.setSelection(findPage);
                list.postDelayed(() -> { // built by now: the word goes near the top, under the bar
                    if (hit == null || hit.getLayout() == null) return; int[] h = new int[2], l = new int[2]; hit.getLocationOnScreen(h); list.getLocationOnScreen(l);
                    list.scrollListBy(h[1] + hit.getLayout().getLineTop(hit.getLayout().getLineForOffset(hitOff)) - l[1] - dp(110));
                }, 140);
                return findAt + 1;
            }
            public void clear() { if (find != null) { find = null; findAt = -1; refind(); } }
            public Object snapshot() { return b.snapshot(); }
            public void restore(Object copy) { try { b.restore((String[]) copy); } catch (Exception e) { say("No se pudo: " + e.getMessage()); } find = null; refind(); classes(); }
            public int replaceAll(String q, String with) { try { int n = b.replacePlain(q, with); find = null; refind(); classes(); return n; } catch (Exception e) { return 0; } }
        };
    }
}
