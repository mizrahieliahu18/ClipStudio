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
 * Editing on the page the way Google Docs does it on a phone.
 * <ul>
 * <li>Preview: only the pages, no bars. A round pencil button (bottom right) starts editing.</li>
 * <li>Editing: a bar on top (✓ to finish, undo, redo, search) and, while a paragraph is being typed, a format strip
 * stuck to the keyboard (bold, italic and the four alignments). Tap any paragraph to type in it, in its place.</li>
 * </ul>
 * What you see is what you get: bold / italic show for real (no marks in the text), the alignment changes the paragraph
 * at once and the lit button is the one it has. Undo walks back typing, formats, saved paragraphs and "Reemplazar
 * todo", like in Docs. The paragraph goes back to the document with its marks (**bold**, *italic*, ⟦j⟧…).
 */
final class InlineBar {
    /** What the host does for the bar: search, replace, and keeping copies of the whole document for undo. */
    interface Finder {
        int count(String q);
        /** Goes to the next (1) or previous (-1) place where it appears and marks it on the page; which one (1, 2…), 0 = none. */
        int go(String q, int dir);
        int replaceAll(String q, String with);
        /** The search marks are taken off the pages. */
        void clear();
        /** A copy of the whole document now, and putting one back (for undo / redo across paragraphs). */
        Object snapshot();
        void restore(Object copy);
    }

    /** One undo step inside the paragraph: the text with its bold / italic, and the alignment. */
    private static final class Step { final CharSequence text; final char align; final int cursor; Step(CharSequence t, char a, int c) { text = t; align = a; cursor = c; } }

    private final Activity a;
    private final FrameLayout host;
    private final Finder finder;
    private final LinearLayout top, tools, search, strip;
    private final View fab;
    private boolean on;
    private Runnable onStart, onStop;
    private EditText current;
    private Consumer<String> onDone;
    private String prefix = "", original = "", originalBody = "";
    private char align, startAlign; private boolean rtl;
    private final List<Step> undo = new ArrayList<>(), redo = new ArrayList<>();
    private final List<Object> docUndo = new ArrayList<>(), docRedo = new ArrayList<>();
    private String last = "";
    private boolean quiet, pinned;
    private final EditText query;
    private final TextView found;
    private final ImageView boldB, italicB;
    private final ImageView[] aligns = new ImageView[4];
    private static final char[] HOW = {'i', 'c', 'd', 'j'};
    private static final int[] ICONS = {R.drawable.ic_align_left, R.drawable.ic_align_center, R.drawable.ic_align_right, R.drawable.ic_align_justify};
    private static final String[] NAMES = {"Alinear a la izquierda", "Centrar", "Alinear a la derecha", "Justificar"};
    private IntConsumer onHeight, scrollBy;

    /** {@code withFab}: the round pencil button to start editing (when the screen has no "Editar" of its own). */
    InlineBar(Activity a, FrameLayout host, Finder finder, boolean withFab) {
        this.a = a; this.host = host; this.finder = finder;

        // ---- top bar: ✓ · · · undo redo search   (or, searching: field, count, ↑ ↓ replace ✕)
        top = new LinearLayout(a); top.setOrientation(LinearLayout.VERTICAL); top.setVisibility(View.GONE);
        top.setBackgroundColor(StudioUi.SURFACE); top.setElevation(StudioUi.dp(a, 8)); top.setClickable(true);
        tools = new LinearLayout(a); tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(StudioUi.dp(a, 6), 0, StudioUi.dp(a, 6), 0);
        ImageView check = button(R.drawable.ic_check, "Terminar de editar", this::stop);
        check.setImageTintList(ColorStateList.valueOf(StudioUi.ACCENT));
        tools.addView(check);
        TextView label = new TextView(a); label.setText("Editando"); label.setTextColor(StudioUi.TEXT); label.setTextSize(16);
        label.setTypeface(StudioUi.display(a)); label.setPadding(StudioUi.dp(a, 6), 0, 0, 0);
        tools.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        tools.addView(button(R.drawable.ic_undo, "Deshacer", this::undo));
        tools.addView(button(R.drawable.ic_redo, "Rehacer", this::redo));
        tools.addView(button(R.drawable.ic_search, "Buscar y reemplazar", this::openSearch));
        top.addView(tools, new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 56)));

        search = new LinearLayout(a); search.setGravity(Gravity.CENTER_VERTICAL); search.setVisibility(View.GONE);
        search.setPadding(StudioUi.dp(a, 6), 0, StudioUi.dp(a, 6), 0);
        search.addView(button(R.drawable.ic_back, "Cerrar la búsqueda", this::closeSearch));
        query = new EditText(a); query.setHint("Buscar en el documento"); query.setSingleLine(true); query.setTextSize(16);
        query.setTextColor(StudioUi.TEXT); query.setHintTextColor(StudioUi.MUTED); query.setBackground(null);
        query.setPadding(StudioUi.dp(a, 6), 0, StudioUi.dp(a, 4), 0);
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, act, ev) -> { go(1); return true; });
        search.addView(query, new LinearLayout.LayoutParams(0, -1, 1));
        found = new TextView(a); found.setTextColor(StudioUi.MUTED); found.setTextSize(13); found.setPadding(0, 0, StudioUi.dp(a, 4), 0);
        search.addView(found);
        search.addView(button(R.drawable.ic_up, "Anterior", () -> go(-1)));
        search.addView(button(R.drawable.ic_down, "Siguiente", () -> go(1)));
        search.addView(button(R.drawable.ic_replace, "Reemplazar", this::replaceAsk));
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(Editable e) {
                if (e.length() == 0) { found.setText(""); return; }
                int n = finder.count(e.toString());
                found.setText(n == 0 ? "0" : String.valueOf(n));
                found.setTextColor(n == 0 ? StudioUi.ALERT : StudioUi.MUTED);
            }
        });
        top.addView(search, new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 56)));
        View line = new View(a); line.setBackgroundColor(StudioUi.BORDER);
        top.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, StudioUi.dp(a, 1) / 2)));
        host.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // ---- format strip stuck to the keyboard: B I | ≡ ≡ ≡ ≡
        strip = new LinearLayout(a); strip.setGravity(Gravity.CENTER); strip.setVisibility(View.GONE);
        strip.setBackgroundColor(StudioUi.SURFACE); strip.setElevation(StudioUi.dp(a, 8)); strip.setClickable(true);
        boldB = button(R.drawable.ic_fmt_bold, "Negrita", () -> style(Typeface.BOLD)); strip.addView(boldB, weight());
        italicB = button(R.drawable.ic_fmt_italic, "Cursiva", () -> style(Typeface.ITALIC)); strip.addView(italicB, weight());
        strip.addView(divider());
        for (int k = 0; k < 4; k++) { char h = HOW[k]; aligns[k] = button(ICONS[k], NAMES[k], () -> setAlign(h)); strip.addView(aligns[k], weight()); }
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, StudioUi.dp(a, 48), Gravity.BOTTOM);
        host.addView(strip, sp);

        // ---- the pencil, in preview
        if (withFab) {
            FrameLayout f = new FrameLayout(a);
            f.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 20)); f.setElevation(StudioUi.dp(a, 6));
            ImageView pen = new ImageView(a); pen.setImageResource(R.drawable.ic_edit); pen.setImageTintList(ColorStateList.valueOf(StudioUi.ON_ACCENT));
            f.addView(pen, new FrameLayout.LayoutParams(StudioUi.dp(a, 24), StudioUi.dp(a, 24), Gravity.CENTER));
            f.setContentDescription("Editar"); f.setTooltipText("Editar");
            f.setOnClickListener(v -> { StudioUi.haptic(v, false); start(); });
            StudioUi.pressable(f);
            FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(StudioUi.dp(a, 56), StudioUi.dp(a, 56), Gravity.BOTTOM | Gravity.END);
            fp.rightMargin = StudioUi.dp(a, 18); fp.bottomMargin = StudioUi.dp(a, 24);
            host.addView(f, fp);
            fab = f;
        } else fab = null;

        // Bars follow the status bar on top and the keyboard below (on Android 15+ the window no longer shrinks for it).
        host.getViewTreeObserver().addOnGlobalLayoutListener(this::follow);
        strip.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> tellHeight());
    }
    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, StudioUi.dp(a, 44), 1); }

    /** Told the format strip's height while it shows (0 when it hides), so the page can scroll a little further down. */
    void onHeight(IntConsumer c) { onHeight = c; }
    /** How the host scrolls its pages by some pixels (to keep the line being typed in sight). */
    void scrollBy(IntConsumer c) { scrollBy = c; }
    /** Told when editing starts / ends (e.g. to hide the host's own header). */
    void onMode(Runnable started, Runnable stopped) { onStart = started; onStop = stopped; }

    /** In editing mode (paragraphs open on a tap); otherwise the pages are only a preview. */
    boolean on() { return on; }
    boolean editing() { return current != null; }

    /** Only looking for something, from the reader's "Buscar": closing the search goes back to reading. */
    void search() { searching = true; start(); openSearch(); }
    private boolean searching;
    void start() {
        if (on) return;
        on = true;
        top.setVisibility(View.VISIBLE); tools.setVisibility(View.VISIBLE); search.setVisibility(View.GONE);
        top.setAlpha(0f); top.animate().alpha(1f).setDuration(160).start();
        if (fab != null) fab.setVisibility(View.GONE);
        follow();
        if (onStart != null) onStart.run();
        if (!searching) say("Toca el párrafo que quieras cambiar.");
    }
    /** ✓: the paragraph being typed is saved and the pages go back to preview. */
    void stop() {
        finish();
        if (search.getVisibility() == View.VISIBLE) finder.clear();
        on = false; searching = false;
        top.setVisibility(View.GONE); strip.setVisibility(View.GONE);
        if (fab != null) fab.setVisibility(View.VISIBLE);
        tellHeight();
        if (onStop != null) onStop.run();
    }

    /**
     * A paragraph opens for typing: {@code e} sits on the page where it is; {@code raw} is the paragraph with its marks;
     * {@code shown} the alignment it has on the page now ('i', 'c', 'd', 'j'). {@code done} gets the paragraph back
     * with its marks, as the user left it.
     */
    void edit(EditText e, String raw, char shown, Consumer<String> done) { edit(e, raw, shown, done, false); }
    /**
     * {@code pinned}: the box sits fixed on top of the pages (the book): instead of scrolling the pages, it grows down
     * to the format strip and then scrolls inside itself, so the cursor is always in sight.
     */
    void edit(EditText e, String raw, char shown, Consumer<String> done, boolean pinned) {
        if (current != null && current != e) finish();
        this.pinned = pinned;
        if (!on) start();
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
                states();
                e.post(InlineBar.this::keepCaretVisible);
            }
        });
        // Bold / italic light up for the text where the cursor is.
        e.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void sendAccessibilityEvent(View v, int type) {
                super.sendAccessibilityEvent(v, type);
                if (type == android.view.accessibility.AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) states();
            }
        });
        strip.setVisibility(View.VISIBLE);
        states();
        e.requestFocus();
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
        follow(); tellHeight();
        // The keyboard takes a moment to come up: then the line with the cursor is brought into sight.
        for (int ms : new int[]{250, 500, 800}) strip.postDelayed(() -> { follow(); keepCaretVisible(); }, ms);
    }

    /** The paragraph being typed (if any) goes back to the document; editing mode stays on. */
    void finish() {
        if (current == null) return;
        EditText e = current; Consumer<String> r = onDone;
        current = null; onDone = null;
        strip.setVisibility(View.GONE); tellHeight();
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(), 0);
        String text = toMarks(e.getText()).trim();
        // The alignment is written only when it was there already or was changed here.
        char keep = align == startAlign && ParaFormat.of(original).align == 0 ? 0 : align;
        String out = text.isEmpty() ? "" : ParaFormat.mark(keep, rtl) + prefix + text;
        // Nothing really changed: the paragraph goes back exactly as it was (no false "saved").
        boolean same = align == startAlign && text.equals(toMarks(fromMarks(originalBody)).trim());
        if (same) out = original;
        else { docUndo.add(finder.snapshot()); docRedo.clear(); if (docUndo.size() > 50) docUndo.remove(0); }
        if (r != null) r.accept(out);
    }

    // ---- what you see is what you get --------------------------------------------------------------------------

    /** "a **b** *c*" → "a b c" with real bold / italic. */
    static SpannableStringBuilder fromMarks(String t) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        boolean bold = false, italic = false; int bs = 0, is = 0;
        for (int i = 0; i < t.length(); i++) {
            if (t.startsWith("**", i) && (bold || t.indexOf("**", i + 2) > i + 2)) {
                if (bold) b.setSpan(new StyleSpan(Typeface.BOLD), bs, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); else bs = b.length();
                bold = !bold; i++; continue;
            }
            if (t.charAt(i) == '*' && (italic || t.indexOf('*', i + 1) > i + 1)) {
                if (italic) b.setSpan(new StyleSpan(Typeface.ITALIC), is, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); else is = b.length();
                italic = !italic; continue;
            }
            b.append(t.charAt(i));
        }
        // Built closed (otherwise each one grew over all the text after it); now open at the end, like Word:
        // typing right after a bold word goes on in bold.
        for (StyleSpan sp : b.getSpans(0, b.length(), StyleSpan.class)) b.setSpan(sp, b.getSpanStart(sp), b.getSpanEnd(sp), Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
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
        boolean had = has(t, s, en, what);
        // Take the style off the range (keeping it outside), then put it on when it was not there.
        for (StyleSpan sp : t.getSpans(s, en, StyleSpan.class)) {
            if ((sp.getStyle() & what) == 0) continue;
            int a0 = t.getSpanStart(sp), a1 = t.getSpanEnd(sp); int rest = sp.getStyle() & ~what;
            t.removeSpan(sp);
            if (a0 < s) t.setSpan(new StyleSpan(sp.getStyle()), a0, s, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
            if (a1 > en) t.setSpan(new StyleSpan(sp.getStyle()), en, a1, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
            if (rest != 0) t.setSpan(new StyleSpan(rest), Math.max(a0, s), Math.min(a1, en), Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
        if (!had) t.setSpan(new StyleSpan(what), s, en, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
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
    /** The paragraph shows its alignment for real while typing. */
    private void showAlign() {
        EditText e = current; if (e == null) return;
        int g = align == 'c' ? Gravity.CENTER_HORIZONTAL : align == 'd' ? Gravity.END : Gravity.START;
        e.setGravity(g | Gravity.TOP);
        e.setJustificationMode(align == 'j' ? Layout.JUSTIFICATION_MODE_INTER_WORD : Layout.JUSTIFICATION_MODE_NONE);
        // Left to right unless the paragraph is marked right-to-left: guessing from the first letter turned a
        // paragraph that starts with Hebrew around, and then delete took the letter on the other side of the cursor.
        e.setTextDirection(rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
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

    /** Undo: first inside the paragraph being typed; then whole saved changes (paragraphs, "Reemplazar todo"). */
    private void undo() {
        if (current != null && !undo.isEmpty()) { redo.add(step()); put(undo.remove(undo.size() - 1)); return; }
        finish();
        if (docUndo.isEmpty()) { say("No hay nada que deshacer."); return; }
        docRedo.add(finder.snapshot());
        finder.restore(docUndo.remove(docUndo.size() - 1));
    }
    private void redo() {
        if (current != null && !redo.isEmpty()) { undo.add(step()); put(redo.remove(redo.size() - 1)); return; }
        finish();
        if (docRedo.isEmpty()) { say("No hay nada que rehacer."); return; }
        docUndo.add(finder.snapshot());
        finder.restore(docRedo.remove(docRedo.size() - 1));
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
        for (int k = 0; k < 4; k++) lit(aligns[k], HOW[k] == align);
    }
    private void lit(ImageView v, boolean on) {
        v.setImageTintList(ColorStateList.valueOf(on ? StudioUi.ACCENT : StudioUi.TEXT));
        v.setBackground(on ? StudioUi.shape(a, (StudioUi.ACCENT & 0x00ffffff) | 0x26000000, 0, 12) : null);
    }

    // ---- status bar, keyboard and scrolling ----------------------------------------------------------------------

    private void follow() {
        View root = host.getRootView();
        WindowInsets in = root.getRootWindowInsets();
        int[] at = new int[2]; host.getLocationInWindow(at);
        int statusTop = 0, ime = 0;
        if (in != null) {
            statusTop = in.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top;
            ime = in.getInsets(WindowInsets.Type.ime()).bottom;
            int nav = in.getInsets(WindowInsets.Type.navigationBars()).bottom;
            int below = root.getHeight() - (at[1] + host.getHeight());
            ime = Math.max(ime, nav) - Math.max(0, below);
        }
        int pad = Math.max(0, statusTop - at[1]);
        if (top.getPaddingTop() != pad) top.setPadding(0, pad, 0, 0);
        float want = -Math.max(0, ime);
        if (strip.getTranslationY() != want) strip.setTranslationY(want);
        // A pinned box ends just above the format strip and scrolls inside itself.
        if (pinned && current != null) {
            int[] es = new int[2], w = new int[2]; current.getLocationOnScreen(es); host.getLocationOnScreen(w);
            int limit = w[1] + host.getHeight() - Math.max(0, ime) - (strip.getVisibility() == View.VISIBLE ? strip.getHeight() : 0) - StudioUi.dp(a, 8);
            int max = Math.max(StudioUi.dp(a, 80), limit - es[1]);
            if (current.getMaxHeight() != max) current.setMaxHeight(max);
        }
    }
    private void tellHeight() {
        if (onHeight != null) onHeight.accept(strip.getVisibility() == View.VISIBLE ? strip.getHeight() + StudioUi.dp(a, 16) : 0);
    }

    /** The line with the cursor stays in sight while typing: above the format strip and below the top bar. */
    private void keepCaretVisible() {
        EditText e = current;
        if (e == null || pinned || scrollBy == null || strip.getVisibility() != View.VISIBLE) return;
        Layout l = e.getLayout(); if (l == null) return;
        int off = Math.max(0, e.getSelectionEnd());
        int ln = l.getLineForOffset(Math.min(off, e.length()));
        int[] at = new int[2]; e.getLocationOnScreen(at);
        int lineTop = at[1] + e.getTotalPaddingTop() + l.getLineTop(ln), lineBottom = at[1] + e.getTotalPaddingTop() + l.getLineBottom(ln);
        int[] s = new int[2]; strip.getLocationOnScreen(s);
        int limit = s[1] - StudioUi.dp(a, 16);
        if (lineBottom > limit) { scrollBy.accept(lineBottom - limit + StudioUi.dp(a, 24)); return; }
        int[] tp = new int[2]; top.getLocationOnScreen(tp);
        int ceiling = tp[1] + top.getHeight() + StudioUi.dp(a, 12);
        if (lineTop < ceiling) scrollBy.accept(lineTop - ceiling - StudioUi.dp(a, 12));
    }

    // ---- pieces --------------------------------------------------------------------------------------------------

    private ImageView button(int res, String what, Runnable r) {
        ImageView v = new ImageView(a); v.setImageResource(res); v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageTintList(ColorStateList.valueOf(StudioUi.TEXT));
        int p = StudioUi.dp(a, 11); v.setPadding(p, p, p, p);
        v.setContentDescription(what); v.setTooltipText(what);
        v.setOnClickListener(x -> { StudioUi.haptic(x, false); r.run(); });
        StudioUi.pressable(v);
        v.setLayoutParams(new LinearLayout.LayoutParams(StudioUi.dp(a, 46), StudioUi.dp(a, 46)));
        return v;
    }
    private View divider() {
        View d = new View(a); d.setBackgroundColor(StudioUi.BORDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, StudioUi.dp(a, 1)), StudioUi.dp(a, 24));
        lp.leftMargin = lp.rightMargin = StudioUi.dp(a, 4);
        d.setLayoutParams(lp);
        return d;
    }

    private void openSearch() {
        finish();
        tools.setVisibility(View.GONE); search.setVisibility(View.VISIBLE);
        query.requestFocus();
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
    }
    private void closeSearch() {
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(), 0);
        search.setVisibility(View.GONE); tools.setVisibility(View.VISIBLE);
        found.setText("");
        finder.clear();
        if (searching) stop();
    }

    private void go(int dir) {
        String q = query.getText().toString(); if (q.isEmpty()) return;
        finish();
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(), 0);
        int at = finder.go(q, dir), n = finder.count(q);
        found.setText(at > 0 ? at + " de " + n : "0");
        found.setTextColor(at > 0 ? StudioUi.MUTED : StudioUi.ALERT);
    }
    private void replaceAsk() {
        String q = query.getText().toString(); if (q.isEmpty()) { say("Primero escribe qué buscar."); return; }
        EditText with = StudioUi.edit(a); with.setHint("Reemplazar \"" + q + "\" por…"); with.setSingleLine(true);
        new Sheet(a).setTitle("Reemplazar en todo el documento").setView(with).setNegativeButton("Cancelar", null)
                .setPositiveButton("Reemplazar todo", (d, w) -> {
                    finish();
                    Object before = finder.snapshot();
                    int n = finder.replaceAll(q, with.getText().toString());
                    if (n > 0) { docUndo.add(before); docRedo.clear(); }
                    found.setText("");
                    say("Reemplazado " + n + (n == 1 ? " vez." : " veces.") + (n > 0 ? " Con deshacer lo regresas." : ""));
                }).show();
    }
}
