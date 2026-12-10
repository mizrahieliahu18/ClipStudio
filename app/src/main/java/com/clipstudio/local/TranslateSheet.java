package com.clipstudio.local;

import android.content.Intent;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.List;

/** "Traducir un libro": the books being translated, and starting a new one from a Hebrew Word. */
final class TranslateSheet {
    private TranslateSheet() { }
    static final int PICK = 97, SAVE = 98;
    /** The book waiting for "Guardar Word" to choose where to save. */
    static File pendingSave;

    static void show(MainActivity a) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        final Sheet[] sheet = new Sheet[1];
        TextView help = new TextView(a);
        help.setText("Sube un libro en Word, en hebreo. Se traduce al español con tu prompt y tus ejemplos, y se guarda página por página: si se acaba el uso de Gemini, sigue después donde se quedó.");
        help.setTextColor(StudioUi.MUTED); help.setTextSize(13); help.setPadding(0, 0, 0, StudioUi.dp(a, 12)); box.addView(help);
        android.widget.Button up = new android.widget.Button(a); up.setText("Subir un Word en hebreo"); StudioUi.button(up, true);
        up.setOnClickListener(v -> { if (sheet[0] != null) sheet[0].dismiss(); pick(a); });
        box.addView(up, new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 52)));
        TextView use = new TextView(a); use.setText(Usage.line(a)); use.setTextColor(StudioUi.MUTED); use.setTextSize(12);
        use.setPadding(StudioUi.dp(a, 4), StudioUi.dp(a, 10), 0, StudioUi.dp(a, 14)); box.addView(use);
        String active = activePromptName(a);
        box.addView(row(a, "Mis prompts", active.isEmpty() ? "Ninguno en uso" : "En uso: " + active, () -> { sheet[0].dismiss(); instructions(a); }));
        String ex = BookTranslation.examples(a).trim();
        box.addView(row(a, "Ejemplos de mi estilo", ex.isEmpty() ? "Pega páginas tuyas (hebreo y tu español) para que escriba como tú" : "Guardados · " + ex.length() + " letras", () -> { sheet[0].dismiss(); examples(a); }));
        List<BookTranslation> books = BookTranslation.all(a);
        if (!books.isEmpty()) {
            TextView h = new TextView(a); h.setText("Mis libros"); h.setTextColor(StudioUi.TEXT); h.setTextSize(15);
            h.setPadding(StudioUi.dp(a, 4), StudioUi.dp(a, 14), 0, StudioUi.dp(a, 8)); box.addView(h);
        }
        for (BookTranslation b : books) box.addView(row(a, b.title(), progress(b), () -> options(a, b, sheet[0])));
        ScrollView scroll = new ScrollView(a); scroll.addView(box);
        sheet[0] = new Sheet(a).setTitle("Traducir un libro").setView(scroll).setNegativeButton("Cerrar", null);
        sheet[0].show();
    }

    /** A tappable two-line card, like the rest of the app. */
    static android.view.View row(MainActivity a, String title, String sub, Runnable tap) {
        LinearLayout r = new LinearLayout(a); r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(StudioUi.dp(a, 14), StudioUi.dp(a, 12), StudioUi.dp(a, 14), StudioUi.dp(a, 12));
        r.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 14));
        TextView t = new TextView(a); t.setText(title); t.setTextColor(StudioUi.TEXT); t.setTextSize(15); r.addView(t);
        TextView u = new TextView(a); u.setText(sub); u.setTextColor(StudioUi.MUTED); u.setTextSize(12); r.addView(u);
        r.setOnClickListener(v -> tap.run()); StudioUi.pressable(r);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = StudioUi.dp(a, 8); r.setLayoutParams(lp);
        return r;
    }

    static String activePromptName(MainActivity a) {
        Prompts.activeText(a);
        String id = Prompts.activeId(a);
        for (Prompts.Prompt p : Prompts.all(a)) if (p.id.equals(id)) return p.name;
        return "";
    }

    /** His own pages (Hebrew and his Spanish), pasted once: Gemini imitates how he writes. */
    static void examples(MainActivity a) {
        android.widget.EditText e = StudioUi.edit(a); e.setText(BookTranslation.examples(a)); e.setMinLines(10); e.setGravity(android.view.Gravity.TOP);
        e.setHint("HEBREO:\n(un párrafo del libro)\n\nMI TRADUCCIÓN:\n(cómo lo escribiste tú)\n\n…2 o 3 ejemplos así");
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        new Sheet(a).setTitle("Ejemplos de mi estilo").setView(e).setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (d, w) -> { BookTranslation.setExamples(a, e.getText().toString()); a.note("Ejemplos guardados."); }).show();
    }

    /** Before starting: the name of the book and the prompt to use, like the other creations. */
    static void setup(MainActivity a, String name, String text, int pages) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        TextView l1 = new TextView(a); l1.setText("Nombre del libro"); l1.setTextColor(StudioUi.MUTED); l1.setTextSize(13); box.addView(l1);
        android.widget.EditText title = StudioUi.edit(a); title.setText(name); title.setSingleLine(true); box.addView(title);
        TextView l2 = new TextView(a); l2.setText("Prompt"); l2.setTextColor(StudioUi.MUTED); l2.setTextSize(13); l2.setPadding(0, StudioUi.dp(a, 14), 0, 0); box.addView(l2);
        java.util.List<Prompts.Prompt> all = Prompts.all(a);
        java.util.List<String> names = new java.util.ArrayList<>(); names.add("Sin prompt (solo las reglas de la app)");
        int sel = 0; String act = Prompts.activeId(a);
        for (int k = 0; k < all.size(); k++) { names.add(all.get(k).name); if (all.get(k).id.equals(act)) sel = k + 1; }
        android.widget.Spinner sp = new android.widget.Spinner(a);
        sp.setAdapter(new android.widget.ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, names)); sp.setSelection(sel); box.addView(sp);
        TextView info = new TextView(a);
        info.setText(pages + " páginas · se traducen de " + BookTranslation.BLOCK + " en " + BookTranslation.BLOCK + " · " + Usage.line(a));
        info.setTextColor(StudioUi.MUTED); info.setTextSize(12); info.setPadding(0, StudioUi.dp(a, 14), 0, 0); box.addView(info);
        new Sheet(a).setTitle("Nueva traducción").setView(box).setNegativeButton("Cancelar", null).setPositiveButton("Traducir", (d, w) -> {
            int p = sp.getSelectedItemPosition();
            Prompts.setActive(a, p == 0 ? null : all.get(p - 1).id);
            String t = title.getText().toString().trim();
            new Thread(() -> {
                try { BookTranslation b = BookTranslation.create(a, t.isEmpty() ? name : t, text); a.runOnUiThread(() -> start(a, b)); }
                catch (Exception e) { a.runOnUiThread(() -> a.note("No se pudo crear: " + e.getMessage())); }
            }).start();
        }).show();
    }

    static void renameAsk(MainActivity a, BookTranslation b) {
        android.widget.EditText e = StudioUi.edit(a); e.setText(b.title()); e.setSingleLine(true); e.setSelectAllOnFocus(true);
        new Sheet(a).setTitle("Nombre del libro").setView(e).setNegativeButton("Cancelar", null).setPositiveButton("Guardar", (d, w) -> {
            String t = e.getText().toString().trim(); if (t.isEmpty()) return;
            try { b.rename(t); a.showFolders(); } catch (Exception x) { a.note(x.getMessage()); }
        }).show();
    }

    /** One translation's actions (from this sheet or from Proyectos). */
    static void options(MainActivity a, BookTranslation stale, Sheet parent) {
        final BookTranslation b = fresh(stale);
        CharSequence[] what = b.finished() ? new CharSequence[]{"Leer y editar", "Guardar el Word", "Cambiar nombre"}
                : new CharSequence[]{"Leer y editar (lo traducido hasta ahora)", "Guardar el Word (lo traducido hasta ahora)", "Cambiar nombre", "Seguir traduciendo"};
        new Sheet(a).setTitle(b.title()).setItems(what, (d, w) -> {
            if (w == 0) read(a, b);
            else if (w == 1) { pendingSave = b.folder; save(a, b); }
            else if (w == 2) renameAsk(a, b);
            else { if (parent != null) parent.dismiss(); start(a, b); }
        }).show();
    }

    /** The translation read inside the app like a Word: white pages, a box to jump to a page, and redo from a page. */
    static void read(MainActivity a, BookTranslation stale) {
        // Always from disk: the book keeps growing while it translates.
        final BookTranslation b = fresh(stale);
        // Not full screen: the status bar (and the camera hole) stays above, on every phone.
        android.app.Dialog d = new android.app.Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(0xFF3A3A3E);
        LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.VERTICAL); bar.setBackgroundColor(StudioUi.BG);
        bar.setPadding(StudioUi.dp(a, 14), StudioUi.dp(a, 6), StudioUi.dp(a, 14), StudioUi.dp(a, 4));
        LinearLayout top = StudioUi.back(a, b.title(), d::dismiss);
        // A smaller arrow and title than the other screens: the page is what matters here.
        android.view.View arrow = top.getChildAt(0); arrow.getLayoutParams().width = StudioUi.dp(a, 34); arrow.getLayoutParams().height = StudioUi.dp(a, 34);
        if (top.getChildAt(1) instanceof TextView) { ((TextView) top.getChildAt(1)).setTextSize(15); ((TextView) top.getChildAt(1)).setSingleLine(true); }
        bar.addView(top);
        org.json.JSONArray done = b.state.optJSONArray("done"), flags = b.state.optJSONArray("flags");
        // "1 / 465 páginas": the 1 is the box to choose the page (underlined, a little greyer than the rest).
        LinearLayout go = new LinearLayout(a); go.setGravity(android.view.Gravity.CENTER);
        android.widget.EditText box = new android.widget.EditText(a); box.setText(done.length() > 0 ? "1" : "0"); box.setSingleLine(true);
        box.setTextColor(0xFF9A9AA0); box.setTextSize(14); box.setGravity(android.view.Gravity.CENTER); box.setMinEms(2);
        box.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF9A9AA0)); box.setPadding(StudioUi.dp(a, 4), 0, StudioUi.dp(a, 4), StudioUi.dp(a, 6));
        box.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); box.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO); box.setSelectAllOnFocus(true);
        go.addView(box, new LinearLayout.LayoutParams(-2, -2));
        TextView of = new TextView(a); of.setText(" / " + done.length() + " páginas"); of.setTextColor(StudioUi.TEXT); of.setTextSize(16);
        of.setTextSize(14); go.addView(of, new LinearLayout.LayoutParams(-2, -2));
        android.view.View gapR = new android.view.View(a); go.addView(gapR, new LinearLayout.LayoutParams(StudioUi.dp(a, 24), 1));
        TextView redo = new TextView(a); redo.setText("Retraducir"); redo.setTextColor(StudioUi.ACCENT); redo.setTextSize(14);
        redo.setPadding(StudioUi.dp(a, 10), StudioUi.dp(a, 8), 0, StudioUi.dp(a, 8)); go.addView(redo);
        // Its own row, well below the back arrow, with a finger-sized box.
        box.setMinHeight(StudioUi.dp(a, 36)); box.setMinWidth(StudioUi.dp(a, 44));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 40)); gp.topMargin = 0;
        bar.addView(go, gp); root.addView(bar);
        LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(StudioUi.dp(a, 12), StudioUi.dp(a, 12), StudioUi.dp(a, 12), StudioUi.dp(a, 24));
        java.util.Map<Integer, String> why = new java.util.HashMap<>();
        for (int i = 0; i < flags.length(); i++) why.put(flags.optJSONObject(i).optInt("page"), flags.optJSONObject(i).optString("why"));
        android.graphics.Typeface serif = android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL);
        java.util.List<android.view.View> sheets = new java.util.ArrayList<>();
        // Like Word's print layout: a letter page (8.5 x 11 in) scaled to the screen, 1-inch margins, Times 12 pt.
        int pageW = a.getResources().getDisplayMetrics().widthPixels - StudioUi.dp(a, 24);
        float inch = pageW / 8.5f, pt = inch / 72f, sp = a.getResources().getDisplayMetrics().scaledDensity;
        for (int i = 0; i < done.length(); i++) {
            LinearLayout pg = new LinearLayout(a); pg.setOrientation(LinearLayout.VERTICAL); pg.setBackgroundColor(0xFFFFFFFF);
            pg.setMinimumHeight((int) (inch * 11)); pg.setPadding((int) inch, (int) inch, (int) inch, (int) (inch * 0.6f)); pg.setElevation(StudioUi.dp(a, 2));
            if (why.containsKey(i + 1)) { TextView w = new TextView(a); w.setText("Revisar: " + why.get(i + 1)); w.setTextColor(0xFFC62828); w.setTextSize(12); w.setPadding(0, 0, 0, StudioUi.dp(a, 10)); pg.addView(w); }
            for (String para : BookTranslation.polish(done.optString(i)).split("\\n\\s*\\n")) {
                String p = para.trim(); if (p.isEmpty()) continue;
                boolean head = p.startsWith("#");
                TextView t = new TextView(a); t.setText(p.replaceAll("^#+\\s*", "").replace("*", ""));
                t.setTag(head);
                t.setTextColor(0xFF111111); t.setTypeface(head ? android.graphics.Typeface.create(serif, android.graphics.Typeface.BOLD) : serif);
                t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, pt * (head ? 14 : 12)); t.setLineSpacing(0, 1.15f);
                // Tap a paragraph to correct it; the page is saved as it now reads.
                final int pageIndex = i; final LinearLayout pageView = pg;
                t.setOnClickListener(v -> editParagraph(a, b, pageIndex, pageView, t));
                t.setGravity(head ? android.view.Gravity.CENTER : android.view.Gravity.START);
                if (!head) t.setJustificationMode(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD);
                t.setPadding(0, 0, 0, (int) (pt * 8)); pg.addView(t);
            }
            TextView n = new TextView(a); n.setText(String.valueOf(i + 1)); n.setTextColor(0xFF888888); n.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, pt * 10);
            n.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1)); n.setGravity(android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL); pg.addView(n);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = StudioUi.dp(a, 14);
            list.addView(pg, lp); sheets.add(pg);
        }
        if (done.length() == 0) { TextView e = new TextView(a); e.setText("Todavía no hay páginas traducidas."); e.setTextColor(0xFFDDDDDD); list.addView(e); }
        ScrollView sc = new ScrollView(a); sc.addView(list);
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        sc.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (box.hasFocus()) return;
            for (int i = sheets.size() - 1; i >= 0; i--) if (sheets.get(i).getTop() <= y + StudioUi.dp(a, 80)) { String n = String.valueOf(i + 1); if (!n.contentEquals(box.getText())) box.setText(n); break; }
        });
        java.util.function.IntSupplier wanted = () -> { try { return Integer.parseInt(box.getText().toString().trim()); } catch (Exception e) { return 0; } };
        box.setOnEditorActionListener((v, act, ev) -> {
            int n = wanted.getAsInt();
            if (n >= 1 && n <= sheets.size()) sc.smoothScrollTo(0, sheets.get(n - 1).getTop());
            box.clearFocus(); ((android.view.inputmethod.InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(box.getWindowToken(), 0);
            return true;
        });
        redo.setOnClickListener(v -> {
            int n = wanted.getAsInt();
            if (n < 1 || n > done.length()) { android.widget.Toast.makeText(a, "Escribe la página arriba.", android.widget.Toast.LENGTH_SHORT).show(); return; }
            d.dismiss();
            Popup.show(a, false, "Retraducir desde la página " + n, "Se traducen otra vez de la " + n + " a la " + done.length() + " (solo con Gemini).",
                    "Retraducir", () -> { try { b.redoFrom(n); start(a, b); } catch (Exception e) { a.note(e.getMessage()); } }, "Cancelar", null);
        });
        // Android 15+ draws the dialog under the status bar: push the header down by exactly the bar (and camera)
        // height of this phone, and keep the pages above the navigation bar.
        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
            bar.setPadding(StudioUi.dp(a, 14), bars.top + StudioUi.dp(a, 6), StudioUi.dp(a, 14), StudioUi.dp(a, 2));
            v.setPadding(0, 0, 0, bars.bottom);
            return in;
        });
        d.setContentView(root); d.show();
    }

    static BookTranslation fresh(BookTranslation b) { try { return BookTranslation.open(b.folder); } catch (Exception e) { return b; } }

    /** The paragraph in a box to correct it; the whole page is then saved from what the sheet shows. */
    static void editParagraph(MainActivity a, BookTranslation b, int page, LinearLayout pageView, TextView para) {
        android.widget.EditText e = StudioUi.edit(a); e.setText(para.getText()); e.setMinLines(4); e.setGravity(android.view.Gravity.TOP);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new Sheet(a).setTitle("Corregir párrafo · página " + (page + 1)).setView(e).setNegativeButton("Cancelar", null)
                .setNeutralButton("Copiar", (d, w) -> {
                    ((android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE))
                            .setPrimaryClip(android.content.ClipData.newPlainText("párrafo", para.getText()));
                    a.note("Copiado.");
                })
                .setPositiveButton("Guardar", (d, w) -> {
                    para.setText(e.getText().toString().trim());
                    StringBuilder text = new StringBuilder();
                    for (int k = 0; k < pageView.getChildCount(); k++) {
                        android.view.View v = pageView.getChildAt(k);
                        if (!(v instanceof TextView) || !(v.getTag() instanceof Boolean)) continue;
                        String p = ((TextView) v).getText().toString().trim(); if (p.isEmpty()) continue;
                        if (text.length() > 0) text.append("\n\n");
                        text.append((Boolean) v.getTag() ? "## " : "").append(p);
                    }
                    try { b.setPage(page, text.toString()); a.note("Guardado."); } catch (Exception x) { a.note("No se pudo guardar: " + x.getMessage()); }
                }).show();
    }

    /** One line under the title: how far it went. */
    static String progress(BookTranslation b) {
        int flags = b.state.optJSONArray("flags").length();
        return (b.finished() ? "Lista · " + b.pages() + " páginas" : b.done() + " de " + b.pages() + " páginas (" + (100 * b.done() / Math.max(1, b.pages())) + "%)")
                + (flags > 0 ? " · " + flags + " para revisar" : "");
    }

    /** "Mis prompts": named instructions for translating; one is in use. Each can be renamed, edited or deleted. */
    static void instructions(MainActivity a) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        TextView help = new TextView(a);
        help.setText("El prompt en uso se envía primero con cada página y tiene prioridad. Toca uno para usarlo, editarlo, cambiarle el nombre o borrarlo.");
        help.setTextColor(StudioUi.MUTED); help.setTextSize(13); help.setPadding(0, 0, 0, StudioUi.dp(a, 10));
        box.addView(help);
        final Sheet[] sheet = new Sheet[1];
        String active = Prompts.activeId(a);
        java.util.List<Prompts.Prompt> all = Prompts.all(a);
        if (all.isEmpty()) { TextView none = new TextView(a); none.setText("Todavía no tienes prompts."); none.setTextColor(StudioUi.MUTED); box.addView(none); }
        for (Prompts.Prompt p : all) {
            TextView row = new TextView(a);
            String first = p.text.trim().replace('\n', ' ');
            row.setText((p.id.equals(active) ? "✓ " : "") + p.name + "\n" + (first.length() > 80 ? first.substring(0, 80) + "…" : first));
            row.setTextColor(StudioUi.TEXT); row.setTextSize(15);
            row.setPadding(StudioUi.dp(a, 12), StudioUi.dp(a, 10), StudioUi.dp(a, 12), StudioUi.dp(a, 10));
            row.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 12));
            row.setOnClickListener(v -> new Sheet(a).setTitle(p.name).setItems(new CharSequence[]{
                    p.id.equals(active) ? "Dejar de usarlo" : "Usar este", "Editar", "Cambiar nombre", "Borrar"}, (d, w) -> {
                if (sheet[0] != null) sheet[0].dismiss();
                try {
                    if (w == 0) { Prompts.setActive(a, p.id.equals(active) ? null : p.id); instructions(a); }
                    else if (w == 1) edit(a, p);
                    else if (w == 2) name(a, p);
                    else new Sheet(a).setTitle("¿Borrar «" + p.name + "»?").setMessage("Se va a la papelera; de ahí lo puedes recuperar.")
                            .setNegativeButton("Cancelar", null).setPositiveButton("Borrar", (x, y) -> {
                                try { Prompts.delete(a, p); a.note("Prompt en la papelera."); } catch (Exception e) { a.note(e.getMessage()); }
                                instructions(a); }).show();
                } catch (Exception e) { a.note(e.getMessage()); }
            }).show());
            StudioUi.pressable(row);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = StudioUi.dp(a, 8);
            box.addView(row, rp);
        }
        ScrollView scroll = new ScrollView(a); scroll.addView(box);
        sheet[0] = new Sheet(a).setTitle("Mis prompts para traducir").setView(scroll)
                .setPositiveButton("Nuevo prompt", (d, w) -> { Prompts.Prompt p = new Prompts.Prompt(); p.name = ""; p.text = ""; name(a, p); })
                .setNegativeButton("Cerrar", null);
        sheet[0].show();
    }

    /** Name first (a new prompt then goes on to its text). */
    private static void name(MainActivity a, Prompts.Prompt p) {
        android.widget.EditText field = StudioUi.edit(a);
        field.setText(p.name); field.setHint("Por ejemplo: Libros de Musar"); field.setSingleLine(true);
        new Sheet(a).setTitle(p.id == null ? "Nombre del prompt" : "Cambiar nombre").setView(field).setNegativeButton("Cancelar", null)
                .setPositiveButton(p.id == null ? "Siguiente" : "Guardar", (d, w) -> {
                    String n = field.getText().toString().trim();
                    if (n.isEmpty()) { a.note("Ponle un nombre."); return; }
                    p.name = n;
                    if (p.id == null) { edit(a, p); return; }
                    try { Prompts.save(a, p); } catch (Exception e) { a.note(e.getMessage()); }
                    instructions(a);
                }).show();
    }

    private static void edit(MainActivity a, Prompts.Prompt p) {
        android.widget.EditText field = StudioUi.edit(a);
        field.setText(p.text);
        field.setHint("Pega tu prompt o escribe cómo traduces.");
        field.setMinLines(8); field.setGravity(android.view.Gravity.TOP);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new Sheet(a).setTitle(p.name).setView(field).setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (d, w) -> {
                    boolean fresh = p.id == null;
                    p.text = field.getText().toString();
                    try { Prompts.save(a, p); if (fresh) Prompts.setActive(a, p.id); a.note(fresh ? "Prompt guardado y en uso." : "Prompt guardado."); }
                    catch (Exception e) { a.note(e.getMessage()); }
                    instructions(a);
                }).show();
    }

    static void pick(MainActivity a) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        try { a.startActivityForResult(i, PICK); } catch (Exception e) { a.note("No se pudo abrir el selector de archivos."); }
    }

    /** The Word chosen: its text becomes a new book, and the translation goes into the line of jobs. */
    static void picked(MainActivity a, android.net.Uri uri) {
        new Thread(() -> {
            try {
                String name = "Libro";
                try (android.database.Cursor c = a.getContentResolver().query(uri, null, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        int col = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if (col >= 0) name = c.getString(col).replaceFirst("\\.docx?$", "");
                    }
                } catch (Exception ignored) { }
                String text;
                try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) { text = LearnFromWord.text(in); }
                if (!text.matches("(?s).*[\\u0590-\\u05FF].*")) throw new java.io.IOException("Ese Word no tiene texto en hebreo.");
                final String n = name, t = text;
                final int count = Math.max(1, text.length() / BookTranslation.PAGE);
                a.runOnUiThread(() -> setup(a, n, t, count));
            } catch (Exception e) { a.runOnUiThread(() -> a.note("No se pudo leer el Word: " + e.getMessage())); }
        }).start();
    }

    static void start(MainActivity a, BookTranslation b) {
        try {
            org.json.JSONObject options = new org.json.JSONObject().put("kind", "translate").put("book", b.folder.getPath()).put("title", b.title());
            a.home.submit(options);
            a.note("Traduciendo «" + b.title() + "»: " + b.pages() + " páginas.");
        } catch (Exception e) { a.note("No se pudo empezar: " + e.getMessage()); }
    }

    static void save(MainActivity a, BookTranslation b) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        i.putExtra(Intent.EXTRA_TITLE, b.title() + " (español).docx");
        try { a.startActivityForResult(i, SAVE); } catch (Exception e) { a.note("No se pudo abrir dónde guardar."); }
    }

    static void saveTo(MainActivity a, android.net.Uri uri) {
        File f = pendingSave; pendingSave = null;
        if (f == null) return;
        try (java.io.OutputStream out = a.getContentResolver().openOutputStream(uri)) {
            BookTranslation b = BookTranslation.open(f);
            EditorialDocx.STRAIGHT.set(true);
            try { EditorialDocx.write(out, b.title(), "", "", b.body(), false); } finally { EditorialDocx.STRAIGHT.remove(); }
            a.note("Word guardado.");
        } catch (Exception e) { a.note("No se pudo guardar: " + e.getMessage()); }
    }
}
