package com.clipstudio.local;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.Layout;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * The floating format bar for editing right on the page: one paragraph at a time is editable in its place, and this
 * bar floats just above the keyboard with undo, bold, italic, the four alignments, right-to-left, search and "Listo".
 * Drawn with the app's own line icons and colors (no emoji, no text glyphs). The paragraph keeps its marks
 * (**bold**, *italic*, ⟦c⟧…), shown faint while editing.
 */
final class InlineBar {
    /** Search across the whole document; the host jumps to the page with the match. */
    interface Finder {
        int count(String q);
        /** Goes to the next (1) or previous (-1) place where it appears and marks it on the page. */
        int go(String q, int dir); // which one it is now (1, 2…), 0 when it does not appear
        int replaceAll(String q, String with);
        /** Undo / redo of the whole-document changes (Reemplazar todo); false when there is none. */
        boolean undoAll();
        boolean redoAll();
        /** The search marks are taken off the pages. */
        void clear();
    }

    private final Activity a;
    private final FrameLayout host;
    private final LinearLayout panel, find;
    private final Finder finder;
    private EditText current;
    private Runnable onDone;
    private final List<String> undo = new ArrayList<>(), redo = new ArrayList<>();
    private String last = "";
    private boolean styling;
    private final EditText query;
    private final TextView found;
    private final ImageView[] aligns = new ImageView[4];
    private ImageView rtlButton, findButton;
    private IntConsumer onHeight, scrollBy;

    InlineBar(Activity a, FrameLayout host, Finder finder) {
        this.a = a; this.host = host; this.finder = finder;
        panel = new LinearLayout(a); panel.setOrientation(LinearLayout.VERTICAL); panel.setVisibility(View.GONE);
        panel.setBackground(StudioUi.shape(a, StudioUi.SURFACE, StudioUi.BORDER, 20));
        panel.setElevation(StudioUi.dp(a, 12));
        panel.setPadding(StudioUi.dp(a, 6), StudioUi.dp(a, 5), StudioUi.dp(a, 6), StudioUi.dp(a, 5));
        panel.setClickable(true); // taps on the bar never reach the page under it

        // Search row (hidden until the magnifier is tapped).
        find = new LinearLayout(a); find.setGravity(Gravity.CENTER_VERTICAL); find.setVisibility(View.GONE);
        find.setPadding(StudioUi.dp(a, 4), 0, 0, StudioUi.dp(a, 4));
        LinearLayout field = new LinearLayout(a); field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(StudioUi.shape(a, StudioUi.BG, StudioUi.BORDER, 14));
        field.setPadding(StudioUi.dp(a, 10), 0, StudioUi.dp(a, 10), 0);
        ImageView lens = icon(R.drawable.ic_search); lens.setImageTintList(ColorStateList.valueOf(StudioUi.MUTED));
        field.addView(lens, new LinearLayout.LayoutParams(StudioUi.dp(a, 16), StudioUi.dp(a, 16)));
        query = new EditText(a); query.setHint("Buscar en todo el documento"); query.setSingleLine(true); query.setTextSize(14);
        query.setTextColor(StudioUi.TEXT); query.setHintTextColor(StudioUi.MUTED); query.setBackground(null);
        query.setPadding(StudioUi.dp(a, 8), StudioUi.dp(a, 8), StudioUi.dp(a, 4), StudioUi.dp(a, 8));
        field.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        found = new TextView(a); found.setTextColor(StudioUi.MUTED); found.setTextSize(12);
        field.addView(found);
        find.addView(field, new LinearLayout.LayoutParams(0, StudioUi.dp(a, 38), 1));
        find.addView(button(R.drawable.ic_up, "Anterior", () -> go(-1)));
        find.addView(button(R.drawable.ic_down, "Siguiente", () -> go(1)));
        find.addView(button(R.drawable.ic_replace, "Reemplazar en todo", this::replaceAsk));
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(Editable e) {
                if (e.length() == 0) { found.setText(""); return; }
                int n = finder.count(e.toString());
                found.setText(n == 0 ? "Sin resultados" : n == 1 ? "1 vez" : n + " veces");
                found.setTextColor(n == 0 ? StudioUi.ALERT : StudioUi.MUTED);
            }
        });
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, act, ev) -> { go(1); return true; });
        panel.addView(find);

        // Tools: they scroll sideways on a narrow phone; "Listo" always stays at the right.
        LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tools = new LinearLayout(a); tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.addView(button(R.drawable.ic_undo, "Deshacer", this::undo));
        tools.addView(button(R.drawable.ic_redo, "Rehacer", this::redo));
        tools.addView(divider());
        tools.addView(button(R.drawable.ic_fmt_bold, "Negrita", () -> { if (current != null) WordEditor.wrap(a, current, "**"); }));
        tools.addView(button(R.drawable.ic_fmt_italic, "Itálica", () -> { if (current != null) WordEditor.wrap(a, current, "*"); }));
        tools.addView(divider());
        int[] ic = {R.drawable.ic_align_left, R.drawable.ic_align_center, R.drawable.ic_align_right, R.drawable.ic_align_justify};
        String[] names = {"Alinear a la izquierda", "Centrar", "Alinear a la derecha", "Justificar"};
        char[] how = {'i', 'c', 'd', 'j'};
        for (int k = 0; k < 4; k++) { char h = how[k]; aligns[k] = button(ic[k], names[k], () -> align(h)); tools.addView(aligns[k]); }
        tools.addView(divider());
        rtlButton = button(R.drawable.ic_rtl, "Escribir de derecha a izquierda", this::rtl); tools.addView(rtlButton);
        findButton = button(R.drawable.ic_search, "Buscar y reemplazar", this::toggleFind); tools.addView(findButton);
        HorizontalScrollView hs = new HorizontalScrollView(a); hs.setHorizontalScrollBarEnabled(false); hs.setFadingEdgeLength(StudioUi.dp(a, 16));
        hs.setHorizontalFadingEdgeEnabled(true); hs.addView(tools);
        row.addView(hs, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout done = new LinearLayout(a); done.setGravity(Gravity.CENTER);
        done.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 16));
        done.setPadding(StudioUi.dp(a, 10), 0, StudioUi.dp(a, 14), 0);
        ImageView ok = icon(R.drawable.ic_check); ok.setImageTintList(ColorStateList.valueOf(StudioUi.ON_ACCENT));
        done.addView(ok, new LinearLayout.LayoutParams(StudioUi.dp(a, 18), StudioUi.dp(a, 18)));
        TextView dt = new TextView(a); dt.setText("Listo"); dt.setTextSize(14); dt.setTextColor(StudioUi.ON_ACCENT);
        dt.setTypeface(StudioUi.display(a)); dt.setPadding(StudioUi.dp(a, 5), 0, 0, 0);
        done.addView(dt);
        done.setContentDescription("Terminar de editar"); done.setOnClickListener(v -> { StudioUi.haptic(v, false); done(); });
        StudioUi.pressable(done);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-2, StudioUi.dp(a, 36)); dp.leftMargin = StudioUi.dp(a, 6);
        row.addView(done, dp);
        panel.addView(row);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMargins(StudioUi.dp(a, 10), 0, StudioUi.dp(a, 10), StudioUi.dp(a, 10));
        host.addView(panel, lp);
        // Always just above the keyboard (on Android 15+ the window no longer shrinks for it by itself).
        host.getViewTreeObserver().addOnGlobalLayoutListener(this::follow);
        panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (b - t != ob - ot) tellHeight(); });
    }

    /** Told the bar's height while it shows (0 when it hides), so the page can scroll a little further down. */
    void onHeight(IntConsumer c) { onHeight = c; }
    /** How the host scrolls its pages by some pixels (to keep the line being typed above the bar). */
    void scrollBy(IntConsumer c) { scrollBy = c; }

    /** Editing starts on this paragraph; {@code done} saves it. */
    void edit(EditText e, Runnable done) {
        if (current != null && current != e) finishCurrent();
        current = e; onDone = done; undo.clear(); redo.clear(); last = e.getText().toString();
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(Editable ed) {
                if (styling || current != e) return;
                String now = ed.toString();
                if (!now.equals(last)) { undo.add(last); if (undo.size() > 80) undo.remove(0); redo.clear(); last = now; }
                styling = true; WordEditor.paint(ed); styling = false;
                states();
                e.post(InlineBar.this::keepCaretVisible);
            }
        });
        styling = true; WordEditor.paint(e.getText()); styling = false;
        panel.setVisibility(View.VISIBLE);
        panel.setAlpha(0f); panel.setTranslationY(panel.getTranslationY() + StudioUi.dp(a, 12));
        follow();
        panel.animate().alpha(1f).translationY(-covered()).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        states();
        e.requestFocus();
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
        tellHeight();
        // The keyboard takes a moment to come up: then the line with the cursor is brought above the bar.
        for (int ms : new int[]{250, 500, 800}) panel.postDelayed(() -> { follow(); keepCaretVisible(); }, ms);
    }

    boolean editing() { return current != null; }

    /** Saves the paragraph being edited (if any) and closes the bar. */
    void done() {
        finishCurrent();
        if (find.getVisibility() == View.VISIBLE) finder.clear();
        panel.setVisibility(View.GONE); find.setVisibility(View.GONE); findButton.setImageTintList(ColorStateList.valueOf(StudioUi.TEXT));
        findButton.setBackground(null);
        tellHeight();
    }

    private void finishCurrent() {
        if (current == null) return;
        EditText e = current; Runnable r = onDone;
        current = null; onDone = null;
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(), 0);
        if (r != null) r.run();
    }

    /** How much of the host the keyboard covers at the bottom. */
    private int covered() {
        View root = host.getRootView();
        WindowInsets in = root.getRootWindowInsets();
        if (in == null) return 0;
        int ime = in.getInsets(WindowInsets.Type.ime()).bottom;
        if (ime <= 0) return 0;
        int[] at = new int[2]; host.getLocationInWindow(at);
        int below = root.getHeight() - (at[1] + host.getHeight());
        return Math.max(0, ime - Math.max(0, below));
    }
    private void follow() {
        if (panel.getVisibility() != View.VISIBLE) return;
        float want = -covered();
        if (panel.getAlpha() >= 1f && panel.getTranslationY() != want) panel.setTranslationY(want);
    }
    private void tellHeight() {
        if (onHeight != null) onHeight.accept(panel.getVisibility() == View.VISIBLE ? panel.getHeight() + StudioUi.dp(a, 20) : 0);
    }

    /** The line with the cursor stays above the bar while typing (the page scrolls up a little when it would go under). */
    private void keepCaretVisible() {
        EditText e = current;
        if (e == null || scrollBy == null || panel.getVisibility() != View.VISIBLE) return;
        Layout l = e.getLayout(); if (l == null) return;
        int off = Math.max(0, e.getSelectionEnd());
        int line = l.getLineForOffset(Math.min(off, e.length()));
        int[] at = new int[2]; e.getLocationOnScreen(at);
        int top = at[1] + e.getTotalPaddingTop() + l.getLineTop(line), bottom = at[1] + e.getTotalPaddingTop() + l.getLineBottom(line);
        int[] bar = new int[2]; panel.getLocationOnScreen(bar);
        int limit = bar[1] - StudioUi.dp(a, 16);
        if (bottom > limit) { scrollBy.accept(bottom - limit + StudioUi.dp(a, 24)); return; }
        int[] h = new int[2]; host.getLocationOnScreen(h);
        int ceiling = h[1] + StudioUi.dp(a, 90);
        if (top < ceiling) scrollBy.accept(top - ceiling - StudioUi.dp(a, 12));
    }

    /** The buttons light up for what the paragraph has now (its alignment and direction). */
    private void states() {
        if (current == null) return;
        ParaFormat pf = ParaFormat.of(current.getText().toString());
        char[] how = {'i', 'c', 'd', 'j'};
        char now = pf.align == 0 ? (pf.rtl ? 'd' : 'i') : pf.align;
        for (int k = 0; k < 4; k++) lit(aligns[k], how[k] == now);
        lit(rtlButton, pf.rtl);
    }
    private void lit(ImageView v, boolean on) {
        v.setImageTintList(ColorStateList.valueOf(on ? StudioUi.ACCENT : StudioUi.TEXT));
        v.setBackground(on ? StudioUi.shape(a, (StudioUi.ACCENT & 0x00ffffff) | 0x26000000, 0, 12) : null);
    }

    private ImageView icon(int res) {
        ImageView v = new ImageView(a); v.setImageResource(res); v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return v;
    }
    private ImageView button(int res, String what, Runnable r) {
        ImageView v = icon(res);
        v.setImageTintList(ColorStateList.valueOf(StudioUi.TEXT));
        int p = StudioUi.dp(a, 9); v.setPadding(p, p, p, p);
        v.setContentDescription(what); v.setTooltipText(what);
        v.setOnClickListener(x -> { StudioUi.haptic(x, false); r.run(); });
        StudioUi.pressable(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(StudioUi.dp(a, 40), StudioUi.dp(a, 40));
        lp.leftMargin = lp.rightMargin = StudioUi.dp(a, 1);
        v.setLayoutParams(lp);
        return v;
    }
    private View divider() {
        View d = new View(a); d.setBackgroundColor(StudioUi.BORDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, StudioUi.dp(a, 1)), StudioUi.dp(a, 20));
        lp.leftMargin = lp.rightMargin = StudioUi.dp(a, 4);
        d.setLayoutParams(lp);
        return d;
    }

    private void toggleFind() {
        boolean on = find.getVisibility() != View.VISIBLE;
        find.setVisibility(on ? View.VISIBLE : View.GONE);
        lit(findButton, on);
        if (on) {
            query.requestFocus();
            ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
        } else { finder.clear(); if (current != null) current.requestFocus(); }
    }

    private void align(char how) {
        if (current == null) return;
        ParaFormat pf = ParaFormat.of(current.getText().toString());
        set(ParaFormat.mark(pf.align == how ? 0 : how, pf.rtl) + pf.text);
        states();
    }
    private void rtl() {
        if (current == null) return;
        ParaFormat pf = ParaFormat.of(current.getText().toString());
        set(ParaFormat.mark(pf.align, !pf.rtl) + pf.text);
        current.setTextDirection(!pf.rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_FIRST_STRONG);
        states();
    }
    private void set(String t) {
        int c = current.getSelectionStart(), before = current.length();
        current.setText(t);
        current.setSelection(Math.max(0, Math.min(t.length(), c + (t.length() - before))));
    }
    /** Undo: first what was typed in this paragraph; then the last "Reemplazar todo". */
    private void undo() {
        if (current != null && !undo.isEmpty()) { redo.add(current.getText().toString()); put(undo.remove(undo.size() - 1)); return; }
        if (current != null) finishCurrent();
        say(finder.undoAll() ? "Se deshizo el reemplazo." : "No hay nada que deshacer.");
    }
    private void redo() {
        if (current != null && !redo.isEmpty()) { undo.add(current.getText().toString()); put(redo.remove(redo.size() - 1)); return; }
        if (current != null) finishCurrent();
        say(finder.redoAll() ? "Se rehízo el reemplazo." : "No hay nada que rehacer.");
    }
    private void put(String t) {
        styling = true; current.setText(t); last = t; WordEditor.paint(current.getText()); styling = false;
        current.setSelection(t.length());
        states();
    }
    private void say(String t) { android.widget.Toast.makeText(a, t, android.widget.Toast.LENGTH_SHORT).show(); }

    private void go(int dir) {
        String q = query.getText().toString(); if (q.isEmpty()) return;
        finishCurrent();
        int at = finder.go(q, dir), n = finder.count(q);
        found.setText(at > 0 ? at + " de " + n : "Sin resultados");
        found.setTextColor(at > 0 ? StudioUi.MUTED : StudioUi.ALERT);
    }
    private void replaceAsk() {
        String q = query.getText().toString(); if (q.isEmpty()) return;
        EditText with = StudioUi.edit(a); with.setHint("Reemplazar \"" + q + "\" por…"); with.setSingleLine(true);
        new Sheet(a).setTitle("Reemplazar en todo el documento").setView(with).setNegativeButton("Cancelar", null)
                .setPositiveButton("Reemplazar todo", (d, w) -> {
                    finishCurrent();
                    int n = finder.replaceAll(q, with.getText().toString());
                    found.setText("");
                    android.widget.Toast.makeText(a, "Reemplazado " + n + (n == 1 ? " vez." : " veces."), android.widget.Toast.LENGTH_LONG).show();
                }).show();
    }
}
