package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * The floating bar for editing right on the page: one paragraph at a time is editable in its place, and this bar
 * (at the bottom of the screen) gives undo, bold, italic, the four alignments, right-to-left, search and "Listo".
 * The paragraph keeps its marks (**bold**, *italic*, ⟦c⟧…), shown faint while editing.
 */
final class InlineBar {
    /** Search across the whole document; the host jumps to the page and opens the paragraph. */
    interface Finder { int count(String q); void go(String q, int dir); int replaceAll(String q, String with); }

    private final Activity a;
    private final LinearLayout panel, find;
    private final Finder finder;
    private EditText current;
    private Runnable onDone;
    private final List<String> undo = new ArrayList<>();
    private String last = "";
    private boolean styling;
    private EditText query;
    private TextView found;

    InlineBar(Activity a, FrameLayout host, Finder finder) {
        this.a = a; this.finder = finder;
        panel = new LinearLayout(a); panel.setOrientation(LinearLayout.VERTICAL); panel.setVisibility(View.GONE);
        panel.setBackground(StudioUi.shape(a, 0xfff8f9fa, 0xffdadce0, 18)); panel.setElevation(StudioUi.dp(a, 8));
        panel.setPadding(StudioUi.dp(a, 6), StudioUi.dp(a, 4), StudioUi.dp(a, 6), StudioUi.dp(a, 4));
        find = new LinearLayout(a); find.setGravity(Gravity.CENTER_VERTICAL); find.setVisibility(View.GONE);
        query = new EditText(a); query.setHint("Buscar en todo el documento"); query.setSingleLine(true); query.setTextSize(15);
        query.setTextColor(0xff202124); query.setHintTextColor(0xff9aa0a6);
        query.setBackground(StudioUi.shape(a, 0xffffffff, 0xffdadce0, 10));
        query.setPadding(StudioUi.dp(a, 10), StudioUi.dp(a, 6), StudioUi.dp(a, 10), StudioUi.dp(a, 6));
        find.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        found = new TextView(a); found.setTextColor(0xff5f6368); found.setTextSize(13); found.setPadding(StudioUi.dp(a, 6), 0, StudioUi.dp(a, 4), 0);
        find.addView(found);
        find.addView(link("‹", () -> go(-1))); find.addView(link("›", () -> go(1)));
        find.addView(link("Reemplazar", this::replaceAsk));
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(Editable e) { int n = e.length() == 0 ? 0 : finder.count(e.toString()); found.setText(e.length() == 0 ? "" : String.valueOf(n)); }
        });
        panel.addView(find);
        LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL);
        tool(row, "↶", "Deshacer", this::undo);
        tool(row, "B", "Negrita", () -> { if (current != null) WordEditor.wrap(a, current, "**"); }).setTypeface(Typeface.DEFAULT_BOLD);
        tool(row, "I", "Itálica", () -> { if (current != null) WordEditor.wrap(a, current, "*"); }).setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
        tool(row, "≡←", "Alinear a la izquierda", () -> align('i'));
        tool(row, "≡", "Centrar", () -> align('c'));
        tool(row, "→≡", "Alinear a la derecha", () -> align('d'));
        tool(row, "☰", "Justificar", () -> align('j'));
        tool(row, "⇄", "De derecha a izquierda", this::rtl);
        tool(row, "🔍", "Buscar", () -> { boolean on = find.getVisibility() != View.VISIBLE; find.setVisibility(on ? View.VISIBLE : View.GONE); if (on) query.requestFocus(); });
        TextView done = tool(row, "Listo", "Terminar de editar", this::done);
        done.setTextColor(0xff1a73e8); done.setTypeface(Typeface.DEFAULT_BOLD);
        HorizontalScrollView hs = new HorizontalScrollView(a); hs.setHorizontalScrollBarEnabled(false); hs.addView(row);
        panel.addView(hs);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMargins(StudioUi.dp(a, 8), 0, StudioUi.dp(a, 8), StudioUi.dp(a, 10));
        host.addView(panel, lp);
    }

    /** The bar's height, so the host can keep the paragraph above it. */
    View view() { return panel; }

    /** Editing starts on this paragraph; {@code done} saves it. */
    void edit(EditText e, Runnable done) {
        if (current != null && current != e) finishCurrent();
        current = e; onDone = done; undo.clear(); last = e.getText().toString();
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) { }
            public void afterTextChanged(Editable ed) {
                if (styling || current != e) return;
                String now = ed.toString();
                if (!now.equals(last)) { undo.add(last); if (undo.size() > 80) undo.remove(0); last = now; }
                styling = true; WordEditor.paint(ed); styling = false;
            }
        });
        styling = true; WordEditor.paint(e.getText()); styling = false;
        panel.setVisibility(View.VISIBLE);
        e.requestFocus();
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
    }

    boolean editing() { return current != null; }

    /** Saves the paragraph being edited (if any) and closes the bar. */
    void done() { finishCurrent(); panel.setVisibility(View.GONE); find.setVisibility(View.GONE); }

    private void finishCurrent() {
        if (current == null) return;
        EditText e = current; Runnable r = onDone;
        current = null; onDone = null;
        ((InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(), 0);
        if (r != null) r.run();
    }

    private TextView tool(LinearLayout row, String label, String what, Runnable r) {
        TextView t = new TextView(a); t.setText(label); t.setTextSize(17); t.setTextColor(0xff202124); t.setGravity(Gravity.CENTER);
        t.setMinWidth(StudioUi.dp(a, 42)); t.setContentDescription(what);
        t.setPadding(StudioUi.dp(a, 8), StudioUi.dp(a, 6), StudioUi.dp(a, 8), StudioUi.dp(a, 6));
        t.setOnClickListener(v -> { StudioUi.haptic(v, false); r.run(); });
        t.setOnLongClickListener(v -> { android.widget.Toast.makeText(a, what, android.widget.Toast.LENGTH_SHORT).show(); return true; });
        row.addView(t, new LinearLayout.LayoutParams(-2, StudioUi.dp(a, 46)));
        return t;
    }
    private TextView link(String label, Runnable r) {
        TextView t = new TextView(a); t.setText(label); t.setTextSize(label.length() == 1 ? 20 : 14); t.setTextColor(0xff1a73e8);
        t.setPadding(StudioUi.dp(a, 8), StudioUi.dp(a, 4), StudioUi.dp(a, 8), StudioUi.dp(a, 4));
        t.setOnClickListener(v -> r.run());
        return t;
    }

    private void align(char how) {
        if (current == null) return;
        ParaFormat pf = ParaFormat.of(current.getText().toString());
        set(ParaFormat.mark(pf.align == how ? 0 : how, pf.rtl) + pf.text);
    }
    private void rtl() {
        if (current == null) return;
        ParaFormat pf = ParaFormat.of(current.getText().toString());
        set(ParaFormat.mark(pf.align, !pf.rtl) + pf.text);
    }
    private void set(String t) {
        int c = current.getSelectionStart(), before = current.length();
        current.setText(t);
        current.setSelection(Math.max(0, Math.min(t.length(), c + (t.length() - before))));
    }
    private void undo() {
        if (current == null || undo.isEmpty()) return;
        String t = undo.remove(undo.size() - 1);
        styling = true; current.setText(t); last = t; WordEditor.paint(current.getText()); styling = false;
        current.setSelection(t.length());
    }

    private void go(int dir) { String q = query.getText().toString(); if (!q.isEmpty()) { finishCurrent(); finder.go(q, dir); } }
    private void replaceAsk() {
        String q = query.getText().toString(); if (q.isEmpty()) return;
        EditText with = new EditText(a); with.setHint("Reemplazar \"" + q + "\" por…"); with.setSingleLine(true);
        new Sheet(a).setTitle("Reemplazar en todo el documento").setView(with).setNegativeButton("Cancelar", null)
                .setPositiveButton("Reemplazar todo", (d, w) -> {
                    finishCurrent();
                    int n = finder.replaceAll(q, with.getText().toString());
                    android.widget.Toast.makeText(a, "Reemplazado " + n + (n == 1 ? " vez." : " veces."), android.widget.Toast.LENGTH_LONG).show();
                }).show();
    }
}
