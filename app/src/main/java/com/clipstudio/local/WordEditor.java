package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.Layout;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.AlignmentSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Word's editor inside the app, close to a simple document editor: white page, bold, italic, paragraph alignment
 * (left, center, right, justified), right-to-left, search with next/previous and replace all, undo/redo and pinch zoom.
 * Everything stays in the text as small marks (**bold**, *italic*, ⟦c⟧ at the start of a paragraph), which the Word
 * export and the page view already understand; in the editor the marks are shown faint and the effect is shown for real.
 */
final class WordEditor {
    private final Activity a;
    private final EditText body;
    private final LinearLayout bar, find;
    private final List<String> undo = new ArrayList<>(), redo = new ArrayList<>();
    private boolean restoring, styling;
    private String last = "";
    private float size = 16;
    private EditText query;
    private TextView found;
    private int hit = -1;

    private WordEditor(Activity a, ViewGroup parent, EditText body) {
        this.a = a; this.body = body;
        this.restyle = () -> style(body.getText());
        // White page with dark letters, like a Word document (the dark field was hard to read).
        body.setBackground(StudioUi.shape(a, 0xffffffff, 0xffdadce0, 4));
        body.setTextColor(0xff202124); body.setHintTextColor(0xff9aa0a6);
        body.setTypeface(Typeface.SERIF); body.setTextSize(size); body.setLineSpacing(0, 1.3f);
        int pad = StudioUi.dp(a, 22); body.setPadding(pad, pad, pad, pad);

        bar = new LinearLayout(a); bar.setGravity(Gravity.CENTER_VERTICAL);
        // Same line icons and colors as the bar for editing on the page (no emoji, no text glyphs).
        bar.setBackground(StudioUi.shape(a, StudioUi.SURFACE, StudioUi.BORDER, 18));
        bar.setPadding(StudioUi.dp(a, 4), StudioUi.dp(a, 2), StudioUi.dp(a, 4), StudioUi.dp(a, 2));
        tool(R.drawable.ic_undo, "Deshacer", this::undo);
        tool(R.drawable.ic_redo, "Rehacer", this::redoStep);
        tool(R.drawable.ic_fmt_bold, "Negrita", () -> wrap("**"));
        tool(R.drawable.ic_fmt_italic, "Itálica", () -> wrap("*"));
        tool(R.drawable.ic_align_left, "Alinear a la izquierda", () -> align('i'));
        tool(R.drawable.ic_align_center, "Centrar", () -> align('c'));
        tool(R.drawable.ic_align_right, "Alinear a la derecha", () -> align('d'));
        tool(R.drawable.ic_align_justify, "Justificar", () -> align('j'));
        tool(R.drawable.ic_rtl, "Escribir de derecha a izquierda", this::toggleRtl);
        tool(R.drawable.ic_search, "Buscar y reemplazar", this::toggleFind);
        HorizontalScrollView hs = new HorizontalScrollView(a); hs.setHorizontalScrollBarEnabled(false); hs.addView(bar);

        find = new LinearLayout(a); find.setOrientation(LinearLayout.VERTICAL); find.setVisibility(View.GONE);
        find.setBackground(StudioUi.shape(a, StudioUi.SURFACE, StudioUi.BORDER, 18));
        find.setPadding(StudioUi.dp(a, 10), StudioUi.dp(a, 6), StudioUi.dp(a, 10), StudioUi.dp(a, 6));
        LinearLayout r1 = new LinearLayout(a); r1.setGravity(Gravity.CENTER_VERTICAL);
        query = light(new EditText(a), "Buscar en el documento");
        r1.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        found = new TextView(a); found.setTextColor(StudioUi.MUTED); found.setTextSize(13); found.setPadding(StudioUi.dp(a, 6), 0, StudioUi.dp(a, 6), 0);
        r1.addView(found);
        r1.addView(iconSmall(R.drawable.ic_up, "Anterior", () -> jump(-1))); r1.addView(iconSmall(R.drawable.ic_down, "Siguiente", () -> jump(1)));
        find.addView(r1);
        LinearLayout r2 = new LinearLayout(a); r2.setGravity(Gravity.CENTER_VERTICAL);
        EditText with = light(new EditText(a), "Reemplazar por");
        r2.addView(with, new LinearLayout.LayoutParams(0, -2, 1));
        TextView all = small("Reemplazar todo", () -> replaceAll(with.getText().toString()));
        all.setTextSize(13); r2.addView(all);
        find.addView(r2);
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(Editable e) { hit = -1; highlight(); jump(1); }
        });

        int at = parent.indexOfChild(body);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2); bp.bottomMargin = StudioUi.dp(a, 6);
        parent.addView(hs, at, bp);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2); fp.bottomMargin = StudioUi.dp(a, 6);
        parent.addView(find, at + 1, fp);
        hs.setVisibility(View.GONE);

        body.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(Editable e) {
                if (styling) return;
                String now = e.toString();
                if (!restoring && !now.equals(last)) {
                    // One undo step per pause in typing, not per letter.
                    if (undo.isEmpty() || Math.abs(now.length() - last.length()) > 12 || !now.startsWith(last.substring(0, Math.min(last.length(), Math.max(0, now.length() - 12))))) undo.add(last);
                    if (undo.size() > 100) undo.remove(0);
                    redo.clear();
                }
                last = now;
                // Restyled after a short pause in typing (a long Word would stutter on every letter).
                body.removeCallbacks(restyle); body.postDelayed(restyle, 350);
            }
        });
        // Two fingers: bigger or smaller letters (only on screen; the Word keeps its size).
        ScaleGestureDetector zoom = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                size = Math.max(11, Math.min(30, size * d.getScaleFactor())); body.setTextSize(size); return true;
            }
        });
        body.setOnTouchListener((v, ev) -> { zoom.onTouchEvent(ev); return ev.getPointerCount() > 1; });
        this.toolbar = hs;
    }
    private final View toolbar;
    private final Runnable restyle;

    static WordEditor attach(Activity a, ViewGroup parent, EditText body) { return new WordEditor(a, parent, body); }

    /** Shown with "Editar"; the text is restyled each time it opens. */
    void show(boolean on) {
        toolbar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) { find.setVisibility(View.GONE); clearHighlight(); }
        else { last = body.getText().toString(); undo.clear(); redo.clear(); style(body.getText()); }
    }

    private android.widget.ImageView tool(int icon, String what, Runnable r) {
        android.widget.ImageView v = iconSmall(icon, what, r);
        bar.addView(v, new LinearLayout.LayoutParams(StudioUi.dp(a, 42), StudioUi.dp(a, 42)));
        return v;
    }
    private android.widget.ImageView iconSmall(int icon, String what, Runnable r) {
        android.widget.ImageView v = new android.widget.ImageView(a); v.setImageResource(icon);
        v.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.TEXT));
        int p = StudioUi.dp(a, 10); v.setPadding(p, p, p, p);
        v.setContentDescription(what); v.setTooltipText(what);
        v.setOnClickListener(x -> { StudioUi.haptic(x, false); r.run(); });
        StudioUi.pressable(v);
        v.setLayoutParams(new LinearLayout.LayoutParams(StudioUi.dp(a, 40), StudioUi.dp(a, 40)));
        return v;
    }
    private TextView small(String label, Runnable r) {
        TextView t = new TextView(a); t.setText(label); t.setTextSize(14); t.setTextColor(StudioUi.ACCENT); t.setTypeface(StudioUi.display(a));
        t.setPadding(StudioUi.dp(a, 8), StudioUi.dp(a, 4), StudioUi.dp(a, 8), StudioUi.dp(a, 4));
        t.setOnClickListener(v -> r.run());
        return t;
    }
    private EditText light(EditText e, String hint) {
        e.setHint(hint); e.setSingleLine(true); e.setTextSize(15); e.setTextColor(0xff202124); e.setHintTextColor(0xff9aa0a6);
        e.setBackground(StudioUi.shape(a, 0xffffffff, 0xffdadce0, 10));
        e.setPadding(StudioUi.dp(a, 10), StudioUi.dp(a, 6), StudioUi.dp(a, 10), StudioUi.dp(a, 6));
        return e;
    }

    // ---- formatting -------------------------------------------------------------------------------------------

    /** Bold or italic on the selection (or off, when it already has it). */
    private void wrap(String m) { wrap(a, body, m); }
    static void wrap(Activity a, EditText body, String m) {
        int s = Math.min(body.getSelectionStart(), body.getSelectionEnd()), e = Math.max(body.getSelectionStart(), body.getSelectionEnd());
        if (s < 0 || e <= s) { android.widget.Toast.makeText(a, "Primero selecciona el texto.", android.widget.Toast.LENGTH_SHORT).show(); return; }
        Editable t = body.getText();
        String sel = t.subSequence(s, e).toString();
        int n = m.length();
        boolean has = s >= n && e + n <= t.length() && t.subSequence(s - n, s).toString().equals(m) && t.subSequence(e, e + n).toString().equals(m)
                && !(m.equals("*") && s >= 2 && t.charAt(s - 2) == '*' && !(s >= 3 && t.charAt(s - 3) == '*'));
        if (has) { t.delete(e, e + n); t.delete(s - n, s); body.setSelection(s - n, e - n); }
        else if (sel.startsWith(m) && sel.endsWith(m) && sel.length() > 2 * n) { t.replace(s, e, sel.substring(n, sel.length() - n)); body.setSelection(s, e - 2 * n); }
        else { t.insert(e, m); t.insert(s, m); body.setSelection(s + n, e + n); }
    }

    /** The paragraphs the cursor or selection touches. */
    private int[] paragraphs() {
        String t = body.getText().toString();
        int s = Math.max(0, Math.min(body.getSelectionStart(), body.getSelectionEnd())), e = Math.max(s, Math.max(body.getSelectionStart(), body.getSelectionEnd()));
        int from = t.lastIndexOf('\n', Math.max(0, s - 1)) + 1; if (s == 0) from = 0;
        int to = t.indexOf('\n', e); if (to < 0) to = t.length();
        return new int[]{from, to};
    }

    private void align(char how) { reformat(pf -> ParaFormat.mark(pf.align == how ? 0 : how, pf.rtl)); }
    private void toggleRtl() { reformat(pf -> ParaFormat.mark(pf.align, !pf.rtl)); }

    private interface Marker { String mark(ParaFormat pf); }
    private void reformat(Marker m) {
        int[] r = paragraphs();
        Editable t = body.getText();
        String block = t.subSequence(r[0], r[1]).toString();
        StringBuilder out = new StringBuilder();
        for (String line : block.split("\n", -1)) {
            if (out.length() > 0) out.append('\n');
            if (line.trim().isEmpty()) { out.append(line); continue; }
            ParaFormat pf = ParaFormat.of(line);
            out.append(m.mark(pf)).append(pf.text);
        }
        int keep = body.getSelectionStart();
        t.replace(r[0], r[1], out);
        body.setSelection(Math.min(t.length(), Math.max(0, keep + (out.length() - block.length()))));
    }

    /** Shows bold, italic and alignment for real; the marks stay, faint and small. */
    private void style(Editable e) { styling = true; try { paint(e); } finally { styling = false; } }
    static void paint(Editable e) {
        try {
            for (Object o : e.getSpans(0, e.length(), StyleSpan.class)) e.removeSpan(o);
            for (Object o : e.getSpans(0, e.length(), RelativeSizeSpan.class)) e.removeSpan(o);
            for (Object o : e.getSpans(0, e.length(), ForegroundColorSpan.class)) e.removeSpan(o);
            for (Object o : e.getSpans(0, e.length(), AlignmentSpan.class)) e.removeSpan(o);
            String t = e.toString();
            Matcher b = BOLD.matcher(t);
            while (b.find()) { span(e, new StyleSpan(Typeface.BOLD), b.start(1), b.end(1)); faint(e, b.start(), b.start(1)); faint(e, b.end(1), b.end()); }
            Matcher i = ITALIC.matcher(t);
            while (i.find()) { span(e, new StyleSpan(Typeface.ITALIC), i.start(1), i.end(1)); faint(e, i.start(), i.start(1)); faint(e, i.end(1), i.end()); }
            int start = 0;
            for (String line : t.split("\n", -1)) {
                int end = start + line.length();
                ParaFormat pf = ParaFormat.of(line);
                if (pf.align != 0 || pf.rtl) {
                    int markEnd = start + (line.length() - pf.text.length());
                    faint(e, start, markEnd);
                    Layout.Alignment al = pf.align == 'c' ? Layout.Alignment.ALIGN_CENTER : pf.align == 'd' ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL;
                    if (pf.rtl && pf.align != 'c') al = pf.align == 'd' ? Layout.Alignment.ALIGN_NORMAL : Layout.Alignment.ALIGN_OPPOSITE;
                    if (end > start) e.setSpan(new AlignmentSpan.Standard(al), start, end, Spanned.SPAN_PARAGRAPH);
                }
                if (WordText.heading(line) != null) span(e, new StyleSpan(Typeface.BOLD), start, end);
                start = end + 1;
            }
        } catch (Exception ignored) { }
    }
    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*"), ITALIC = Pattern.compile("(?<!\\*)\\*(?!\\*)(.+?)(?<!\\*)\\*(?!\\*)");
    private static void span(Editable e, Object s, int from, int to) { if (to > from) e.setSpan(s, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
    private static void faint(Editable e, int from, int to) {
        if (to <= from) return;
        e.setSpan(new ForegroundColorSpan(0xffbdc1c6), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        e.setSpan(new RelativeSizeSpan(0.6f), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    // ---- undo / redo ------------------------------------------------------------------------------------------

    private void undo() {
        if (undo.isEmpty()) return;
        redo.add(body.getText().toString());
        set(undo.remove(undo.size() - 1));
    }
    private void redoStep() {
        if (redo.isEmpty()) return;
        undo.add(body.getText().toString());
        set(redo.remove(redo.size() - 1));
    }
    private void set(String t) {
        restoring = true;
        int c = body.getSelectionStart();
        body.setText(t); last = t;
        body.setSelection(Math.max(0, Math.min(t.length(), c)));
        restoring = false;
    }

    // ---- search -----------------------------------------------------------------------------------------------

    private void toggleFind() {
        boolean on = find.getVisibility() != View.VISIBLE;
        find.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) { query.requestFocus(); highlight(); } else clearHighlight();
    }
    private List<Integer> hits() {
        List<Integer> out = new ArrayList<>();
        String q = query.getText().toString();
        if (q.isEmpty()) return out;
        String t = body.getText().toString().toLowerCase(), k = q.toLowerCase();
        for (int i = t.indexOf(k); i >= 0; i = t.indexOf(k, i + k.length())) out.add(i);
        return out;
    }
    private void clearHighlight() { Editable e = body.getText(); for (Object o : e.getSpans(0, e.length(), BackgroundColorSpan.class)) e.removeSpan(o); }
    private void highlight() {
        clearHighlight();
        List<Integer> h = hits();
        int n = query.getText().length();
        for (int i : h) body.getText().setSpan(new BackgroundColorSpan(0xfffde293), i, i + n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        found.setText(h.isEmpty() ? (n == 0 ? "" : "0") : ((hit >= 0 ? hit + 1 : 0) + "/" + h.size()));
    }
    private void jump(int dir) {
        List<Integer> h = hits();
        if (h.isEmpty()) { found.setText(query.getText().length() == 0 ? "" : "0"); return; }
        hit = ((hit + dir) % h.size() + h.size()) % h.size();
        int at = h.get(hit);
        body.requestFocus(); body.setSelection(at, at + query.getText().length());
        if (body.getLayout() != null) body.bringPointIntoView(at);
        found.setText((hit + 1) + "/" + h.size());
        query.requestFocus();
    }
    private void replaceAll(String with) {
        String q = query.getText().toString();
        if (q.isEmpty()) return;
        List<Integer> h = hits();
        if (h.isEmpty()) return;
        Editable e = body.getText();
        for (int i = h.size() - 1; i >= 0; i--) e.replace(h.get(i), h.get(i) + q.length(), with);
        android.widget.Toast.makeText(a, "Reemplazado " + h.size() + (h.size() == 1 ? " vez." : " veces."), android.widget.Toast.LENGTH_SHORT).show();
        hit = -1; highlight();
    }
}
