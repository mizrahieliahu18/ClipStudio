package com.clipstudio.local;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * The floating format bar for editing right on the page, like a simple Word: one paragraph at a time becomes editable
 * in its place and the bar floats just above the keyboard. What you see is what you get: bold and italic show as real
 * bold / italic (no marks in the text), the alignment changes the paragraph at once, and the button of the alignment it
 * has now is the lit one. Few buttons: undo, redo, bold, italic, alignment (opens the four choices with their names),
 * search, and "Listo". The paragraph goes back to the document with its marks (**bold**, *italic*, ⟦j⟧…).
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

    /** One undo step: the text with its bold / italic, and the alignment. */
    private static final class Step { final CharSequence text; final char align; final int cursor; Step(CharSequence t, char a, int c) { text = t; align = a; cursor = c; } }

    private final Activity a;
    private final FrameLayout host;
    private final LinearLayout panel, find, alignRow;
    private final Finder finder;
    private EditText current;
    private Consumer<String> onDone;
    private String prefix = "", original = "", originalBody = "";
    private char align, startAlign; private boolean rtl;
    private final List<Step> undo = new ArrayList<>(), redo = new ArrayList<>();
    private String last = "";
    private boolean quiet;
    private final EditText query;
    private final TextView found;
    private final ImageView boldB, italicB, alignB, findB;
    private final ImageView[] aligns = new ImageView[4];
    private static final char[] HOW = {'i', 'c', 'd', 'j'};
    private static final int[] ICONS = {R.drawable.ic_align_left, R.drawable.ic_align_center, R.drawable.ic_align_right, R.drawable.ic_align_justify};
    private static final String[] NAMES = {"Izquierda", "Centrado", "Derecha", "Justificado"};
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
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, act, ev) -> { go(1); return true; });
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
        panel.addView(find);

        // Alignment choices, each with its name (opened from the alignment button).
        alignRow = new LinearLayout(a); alignRow.setGravity(Gravity.CENTER_VERTICAL); alignRow.setVisibility(View.GONE);
        alignRow.setPadding(0, 0, 0, StudioUi.dp(a, 4));
        for (int k = 0; k < 4; k++) {
            char h = HOW[k];
            LinearLayout opt = new LinearLayout(a); opt.setOrientation(LinearLayout.VERTICAL); opt.setGravity(Gravity.CENTER);
            opt.setPadding(0, StudioUi.dp(a, 6), 0, StudioUi.dp(a, 6));
            aligns[k] = icon(ICONS[k]);
            opt.addView(aligns[k], new LinearLayout.LayoutParams(StudioUi.dp(a, 22), StudioUi.dp(a, 22)));
            TextView name = new TextView(a); name.setText(NAMES[k]); name.setTextSize(11); name.setTextColor(StudioUi.MUTED);
            name.setPadding(0, StudioUi.dp(a, 3), 0, 0); name.setTag("name");
            opt.addView(name);
            opt.setContentDescription(NAMES[k]);
            opt.setOnClickListener(v -> { StudioUi.haptic(v, false); setAlign(h); alignRow.setVisibility(View.GONE); lit(alignB, false); });
            StudioUi.pressable(opt);
            alignRow.addView(opt, new LinearLayout.LayoutParams(0, -2, 1));
        }
        panel.addView(alignRow);

        // The bar: undo, redo | bold, italic | alignment | search ……… Listo
        LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(button(R.drawable.ic_undo, "Deshacer", this::undo));
        row.addView(button(R.drawable.ic_redo, "Rehacer", this::redo));
        row.addView(divider());
        boldB = button(R.drawable.ic_fmt_bold, "Negrita", () -> style(Typeface.BOLD)); row.addView(boldB);
        italicB = button(R.drawable.ic_fmt_italic, "Itálica", () -> style(Typeface.ITALIC)); row.addView(italicB);
        row.addView(divider());
        alignB = button(R.drawable.ic_align_justify, "Alineación", this::toggleAlign); row.addView(alignB);
        findB = button(R.drawable.ic_search, "Buscar y reemplazar", this::toggleFind); row.addView(findB);
        row.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
        LinearLayout done = new LinearLayout(a); done.setGravity(Gravity.CENTER);
        done.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 16));
        done.setPadding(StudioUi.dp(a, 10), 0, StudioUi.dp(a, 14), 0);
        ImageView ok = icon(R.drawable.ic_check); ok.setImageTintList(ColorStateList.valueOf(StudioUi.ON_ACCENT));
        done.addView(ok, new LinearLayout.LayoutParams(StudioUi.dp(a, 18), StudioUi.dp(a, 18)));
        TextView dt = new TextView(a); dt.setText("Listo"); dt.setTextSize(14); dt.setTextColor(StudioUi.ON_ACCENT);
        dt.setTypeface(StudioUi.display(a)); dt.setPadding(StudioUi.dp(a, 5), 0, 0, 0);
        done.addView(dt);
        done.setContentDescription("Guardar y terminar"); done.setOnClickListener(v -> { StudioUi.haptic(v, false); done(); });
        StudioUi.pressable(done);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-2, StudioUi.dp(a, 36)); dp.leftMargin = StudioUi.dp(a, 4);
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

    /**
     * Editing starts: {@code e} sits on the page where the paragraph is; {@code raw} is the paragraph with its marks;
     * {@code shown} the alignment it has on the page now ('i', 'c', 'd', 'j'). {@code done} gets the paragraph back
     * with its marks, as the user left it.
     */
    void edit(EditText e, String raw, char shown, Consumer<String> done) {
        if (current != null && current != e) finishCurrent();
        original = raw;
        ParaFormat pf = ParaFormat.of(raw);
        String body = pf.text;
        prefix = "";
        java.util.regex.Matcher hh = java.util.regex.Pattern.compile("^(#+\\s*)").matcher(body);
        if (hh.find()) { prefix = hh.group(1); body = body.substring(hh.end()); }
        originalBody = body;
        rtl = pf.rtl;
        align = startAlign = pf.align != 0 ? pf.align : shown;
        current = e; onDone = done; undo.clear(); redo.clear();
        quiet = true;
        e.setText(fromMarks(body));
        quiet = false;
        last = e.getText().toString();
        showAlign();
        e.addTextChangedListener(new TextWatcher() {
            private Step before;
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { if (!quiet && current == e) before = step(); }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(Editable ed) {
                if (quiet || current != e) return;
                String now = ed.toString();
                // One undo step per word or pause, not per letter.
                if (before != null && !now.equals(last) && (undo.isEmpty() || Math.abs(now.length() - last.length()) > 1 || now.endsWith(" ") || now.length() < last.length())) push(before);
                last = now; before = null;
                e.post(InlineBar.this::keepCaretVisible);
            }
        });
        e.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void sendAccessibilityEvent(View host, int type) {
                super.sendAccessibilityEvent(host, type);
                if (type == android.view.accessibility.AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) states();
            }
        });
        panel.setVisibility(View.VISIBLE); alignRow.setVisibility(View.GONE); lit(alignB, false);
        panel.setAlpha(0f); panel.setTranslationY(StudioUi.dp(a, 12) - covered());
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
        panel.setVisibility(View.GONE); find.setVisibility(View.GONE); alignRow.setVisibility(View.GONE);
        lit(findB, false); lit(alignB, false);
        tellHeight();
    }

    private void finishCurrent() {
        if (current == null) return;
        EditText e = current; Consumer<String> r = onDone;
        current = null; onDone = null;
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(), 0);
        String text = toMarks(e.getText()).trim();
        // The alignment is written only when it was there already or was changed here.
        char keep = align == startAlign && ParaFormat.of(original).align == 0 ? 0 : align;
        String out = text.isEmpty() ? "" : ParaFormat.mark(keep, rtl) + prefix + text;
        // Nothing really changed: the paragraph goes back exactly as it was (no false "saved").
        if (align == startAlign && text.equals(toMarks(fromMarks(originalBody)).trim())) out = original;
        if (r != null) r.accept(out);
    }

    // ---- what you see is what you get --------------------------------------------------------------------------

    /** "a **b** *c*" → "a b c" with real bold / italic. */
    static SpannableStringBuilder fromMarks(String t) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        boolean bold = false, italic = false; int bs = 0, is = 0;
        for (int i = 0; i < t.length(); i++) {
            if (t.startsWith("**", i) && (bold || t.indexOf("**", i + 2) > i + 2)) {
                if (bold) b.setSpan(new StyleSpan(Typeface.BOLD), bs, b.length(), Spanned.SPAN_EXCLUSIVE_INCLUSIVE); else bs = b.length();
                bold = !bold; i++; continue;
            }
            if (t.charAt(i) == '*' && (italic || t.indexOf('*', i + 1) > i + 1)) {
                if (italic) b.setSpan(new StyleSpan(Typeface.ITALIC), is, b.length(), Spanned.SPAN_EXCLUSIVE_INCLUSIVE); else is = b.length();
                italic = !italic; continue;
            }
            b.append(t.charAt(i));
        }
        return b;
    }

    /** Real bold / italic → "**b**" / "*c*" marks, the way the Word and the pages read them. */
    static String toMarks(CharSequence t) {
        Spanned sp = t instanceof Spanned ? (Spanned) t : new SpannableStringBuilder(t);
        StringBuilder out = new StringBuilder();
        boolean bold = false, italic = false;
        for (int i = 0; i <= t.length(); i++) {
            boolean b = false, it = false;
            if (i < t.length()) for (StyleSpan s : sp.getSpans(i, i + 1, StyleSpan.class)) {
                if (sp.getSpanStart(s) > i || sp.getSpanEnd(s) <= i) continue;
                if ((s.getStyle() & Typeface.BOLD) != 0) b = true;
                if ((s.getStyle() & Typeface.ITALIC) != 0) it = true;
            }
            // Marks close before spaces, so "**word** next" and never "**word **next".
            if (italic && !it) { trimInto(out, "*"); italic = false; }
            if (bold && !b) { trimInto(out, "**"); bold = false; }
            if (i == t.length()) break;
            char c = t.charAt(i);
            if (b && !bold && c != ' ') { out.append("**"); bold = true; }
            if (it && !italic && c != ' ') { out.append("*"); italic = true; }
            out.append(c);
        }
        return out.toString();
    }
    private static void trimInto(StringBuilder out, String mark) {
        int end = out.length(); while (end > 0 && out.charAt(end - 1) == ' ') end--;
        out.insert(end, mark);
    }

    /** Bold or italic on the selection; with nothing selected, on the word under the cursor. Again = off. */
    private void style(int what) {
        EditText e = current; if (e == null) return;
        int s = Math.min(e.getSelectionStart(), e.getSelectionEnd()), en = Math.max(e.getSelectionStart(), e.getSelectionEnd());
        Editable t = e.getText();
        if (s < 0) return;
        if (s == en) { // the word under the cursor
            while (s > 0 && Character.isLetterOrDigit(t.charAt(s - 1))) s--;
            while (en < t.length() && Character.isLetterOrDigit(t.charAt(en))) en++;
            if (s == en) { say("Selecciona el texto o pon el cursor en una palabra."); return; }
        }
        push(step());
        boolean on = has(t, s, en, what);
        // Take the style off the range (keeping it outside), then put it back on when it was not there.
        for (StyleSpan sp : t.getSpans(s, en, StyleSpan.class)) {
            if ((sp.getStyle() & what) == 0) continue;
            int a0 = t.getSpanStart(sp), a1 = t.getSpanEnd(sp); int rest = sp.getStyle() & ~what;
            t.removeSpan(sp);
            if (a0 < s) t.setSpan(new StyleSpan(sp.getStyle()), a0, s, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
            if (a1 > en) t.setSpan(new StyleSpan(sp.getStyle()), en, a1, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
            if (rest != 0) t.setSpan(new StyleSpan(rest), Math.max(a0, s), Math.min(a1, en), Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
        if (!on) t.setSpan(new StyleSpan(what), s, en, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        last = t.toString();
        states();
    }
    private static boolean has(Spanned t, int s, int e, int what) {
        boolean any = false;
        for (int i = s; i < e; i++) {
            if (Character.isWhitespace(t.charAt(i))) continue;
            any = true;
            boolean got = false;
            for (StyleSpan sp : t.getSpans(i, i + 1, StyleSpan.class)) if ((sp.getStyle() & what) != 0 && t.getSpanStart(sp) <= i && t.getSpanEnd(sp) > i) got = true;
            if (!got) return false;
        }
        return any;
    }

    private void setAlign(char how) { if (current == null || how == align) return; push(step()); align = how; showAlign(); }
    /** The paragraph shows its alignment for real while editing. */
    private void showAlign() {
        EditText e = current; if (e == null) return;
        int g = align == 'c' ? Gravity.CENTER_HORIZONTAL : align == 'd' ? Gravity.END : Gravity.START;
        e.setGravity(g | Gravity.TOP);
        e.setJustificationMode(align == 'j' ? Layout.JUSTIFICATION_MODE_INTER_WORD : Layout.JUSTIFICATION_MODE_NONE);
        e.setTextDirection(rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_FIRST_STRONG);
        for (int k = 0; k < 4; k++) if (HOW[k] == align) alignB.setImageResource(ICONS[k]);
        states();
    }

    private Step step() {
        EditText e = current;
        return new Step(new SpannableStringBuilder(e.getText()), align, Math.max(0, e.getSelectionEnd()));
    }
    private void push(Step s) { undo.add(s); if (undo.size() > 100) undo.remove(0); redo.clear(); }
    private void put(Step s) {
        quiet = true;
        current.setText(new SpannableStringBuilder(s.text));
        quiet = false;
        last = current.getText().toString();
        align = s.align; showAlign();
        current.setSelection(Math.min(s.cursor, current.length()));
    }

    /** Undo: first what was done in this paragraph; then the last "Reemplazar todo". */
    private void undo() {
        if (current != null && !undo.isEmpty()) { redo.add(step()); put(undo.remove(undo.size() - 1)); return; }
        if (current != null) finishCurrent();
        say(finder.undoAll() ? "Se deshizo el reemplazo." : "No hay nada que deshacer.");
    }
    private void redo() {
        if (current != null && !redo.isEmpty()) { undo.add(step()); put(redo.remove(redo.size() - 1)); return; }
        if (current != null) finishCurrent();
        say(finder.redoAll() ? "Se rehízo el reemplazo." : "No hay nada que rehacer.");
    }
    private void say(String t) { android.widget.Toast.makeText(a, t, android.widget.Toast.LENGTH_SHORT).show(); }

    /** The buttons light up for what the text has where the cursor is, and for the paragraph's alignment. */
    private void states() {
        EditText e = current;
        if (e == null) return;
        int s = Math.min(e.getSelectionStart(), e.getSelectionEnd()), en = Math.max(e.getSelectionStart(), e.getSelectionEnd());
        Editable t = e.getText();
        if (s >= 0 && s == en) { s = Math.max(0, s - 1); en = Math.min(t.length(), s + 1); }
        lit(boldB, s >= 0 && en > s && has(t, s, en, Typeface.BOLD));
        lit(italicB, s >= 0 && en > s && has(t, s, en, Typeface.ITALIC));
        for (int k = 0; k < 4; k++) {
            boolean on = HOW[k] == align;
            aligns[k].setImageTintList(ColorStateList.valueOf(on ? StudioUi.ACCENT : StudioUi.TEXT));
            View opt = (View) aligns[k].getParent();
            opt.setBackground(on ? StudioUi.shape(a, (StudioUi.ACCENT & 0x00ffffff) | 0x26000000, 0, 12) : null);
            View name = opt.findViewWithTag("name");
            if (name instanceof TextView) ((TextView) name).setTextColor(on ? StudioUi.ACCENT : StudioUi.MUTED);
        }
    }
    private void lit(ImageView v, boolean on) {
        v.setImageTintList(ColorStateList.valueOf(on ? StudioUi.ACCENT : StudioUi.TEXT));
        v.setBackground(on ? StudioUi.shape(a, (StudioUi.ACCENT & 0x00ffffff) | 0x26000000, 0, 12) : null);
    }

    // ---- keyboard and scrolling ----------------------------------------------------------------------------------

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

    // ---- pieces --------------------------------------------------------------------------------------------------

    private ImageView icon(int res) {
        ImageView v = new ImageView(a); v.setImageResource(res); v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageTintList(ColorStateList.valueOf(StudioUi.TEXT));
        return v;
    }
    private ImageView button(int res, String what, Runnable r) {
        ImageView v = icon(res);
        int p = StudioUi.dp(a, 9); v.setPadding(p, p, p, p);
        v.setContentDescription(what); v.setTooltipText(what);
        v.setOnClickListener(x -> { StudioUi.haptic(x, false); r.run(); });
        StudioUi.pressable(v);
        v.setLayoutParams(new LinearLayout.LayoutParams(StudioUi.dp(a, 40), StudioUi.dp(a, 40)));
        return v;
    }
    private View divider() {
        View d = new View(a); d.setBackgroundColor(StudioUi.BORDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, StudioUi.dp(a, 1)), StudioUi.dp(a, 20));
        lp.leftMargin = lp.rightMargin = StudioUi.dp(a, 4);
        d.setLayoutParams(lp);
        return d;
    }

    private void toggleAlign() {
        boolean on = alignRow.getVisibility() != View.VISIBLE;
        if (on) { find.setVisibility(View.GONE); lit(findB, false); }
        alignRow.setVisibility(on ? View.VISIBLE : View.GONE);
        lit(alignB, on);
        states();
    }
    private void toggleFind() {
        boolean on = find.getVisibility() != View.VISIBLE;
        if (on) { alignRow.setVisibility(View.GONE); lit(alignB, false); }
        find.setVisibility(on ? View.VISIBLE : View.GONE);
        lit(findB, on);
        if (on) {
            query.requestFocus();
            ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
        } else { finder.clear(); if (current != null) current.requestFocus(); }
    }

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
                    say("Reemplazado " + n + (n == 1 ? " vez." : " veces.") + (n > 0 ? " Con deshacer lo regresas." : ""));
                }).show();
    }
}
