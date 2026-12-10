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
        TextView help = new TextView(a);
        help.setText("Sube un libro en Word, en hebreo. Se traduce al español página por página, con tu estilo y tu diccionario, "
                + "y cada página se guarda al terminar: si se acaba el uso de Gemini del día, sigue después donde se quedó.");
        help.setTextColor(StudioUi.MUTED); help.setTextSize(13); help.setPadding(0, 0, 0, StudioUi.dp(a, 12));
        box.addView(help);
        List<BookTranslation> books = BookTranslation.all(a);
        final Sheet[] sheet = new Sheet[1];
        for (BookTranslation b : books) {
            TextView row = new TextView(a);
            int flags = b.state.optJSONArray("flags").length();
            row.setText(b.title() + "\n" + (b.finished() ? "Lista · " + b.pages() + " páginas" : b.done() + " de " + b.pages() + " páginas (" + (100 * b.done() / Math.max(1, b.pages())) + "%)")
                    + (flags > 0 ? " · " + flags + (flags == 1 ? " página para revisar" : " páginas para revisar") : ""));
            row.setTextColor(StudioUi.TEXT); row.setTextSize(15);
            row.setPadding(StudioUi.dp(a, 12), StudioUi.dp(a, 10), StudioUi.dp(a, 12), StudioUi.dp(a, 10));
            row.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 12));
            row.setOnClickListener(v -> options(a, b, sheet[0]));
            StudioUi.pressable(row);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = StudioUi.dp(a, 8);
            box.addView(row, rp);
        }
        ScrollView scroll = new ScrollView(a); scroll.addView(box);
        sheet[0] = new Sheet(a).setTitle("Traducir un libro (hebreo → español)").setView(scroll)
                .setPositiveButton("Subir un Word", (d, w) -> pick(a)).setNeutralButton("Mis prompts", (d, w) -> instructions(a)).setNegativeButton("Cerrar", null);
        sheet[0].show();
    }

    /** One translation's actions (from this sheet or from Proyectos). */
    static void options(MainActivity a, BookTranslation b, Sheet parent) {
        CharSequence[] what = b.finished() ? new CharSequence[]{"Leer aquí", "Guardar el Word"}
                : new CharSequence[]{"Leer aquí (lo traducido hasta ahora)", "Guardar el Word (lo traducido hasta ahora)", "Seguir traduciendo"};
        new Sheet(a).setTitle(b.title()).setItems(what, (d, w) -> {
            if (w == 0) read(a, b);
            else if (w == 1) { pendingSave = b.folder; save(a, b); }
            else { if (parent != null) parent.dismiss(); start(a, b); }
        }).show();
    }

    /** The translation read inside the app, page by page; pages to review in red with the reason. */
    static void read(MainActivity a, BookTranslation b) {
        android.app.Dialog d = new android.app.Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(StudioUi.BG);
        root.setPadding(StudioUi.dp(a, 16), StudioUi.dp(a, 12), StudioUi.dp(a, 16), 0);
        root.addView(StudioUi.back(a, b.title(), d::dismiss));
        TextView sub = new TextView(a); sub.setText(progress(b)); sub.setTextColor(StudioUi.MUTED); sub.setTextSize(13);
        sub.setPadding(0, 0, 0, StudioUi.dp(a, 10)); root.addView(sub);
        LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL);
        org.json.JSONArray done = b.state.optJSONArray("done"), flags = b.state.optJSONArray("flags");
        java.util.Map<Integer, String> why = new java.util.HashMap<>();
        for (int i = 0; i < flags.length(); i++) why.put(flags.optJSONObject(i).optInt("page"), flags.optJSONObject(i).optString("why"));
        for (int i = 0; i < done.length(); i++) {
            TextView h = new TextView(a); h.setText("Página " + (i + 1) + (why.containsKey(i + 1) ? " · revisar: " + why.get(i + 1) : ""));
            h.setTextColor(why.containsKey(i + 1) ? 0xFFFF6B6B : StudioUi.MUTED); h.setTextSize(12);
            h.setPadding(0, StudioUi.dp(a, 14), 0, StudioUi.dp(a, 6)); list.addView(h);
            TextView t = new TextView(a); t.setText(done.optString(i).replace("## ", "")); t.setTextColor(StudioUi.TEXT); t.setTextSize(16);
            t.setLineSpacing(0, 1.25f); t.setTextIsSelectable(true); list.addView(t);
        }
        if (done.length() == 0) { TextView e = new TextView(a); e.setText("Todavía no hay páginas traducidas."); e.setTextColor(StudioUi.MUTED); list.addView(e); }
        ScrollView sc = new ScrollView(a); sc.addView(list);
        root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        d.setContentView(root); d.show();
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
                BookTranslation b = BookTranslation.create(a, name, text);
                a.runOnUiThread(() -> start(a, b));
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
            EditorialDocx.write(out, b.title(), "", "", b.body(), false);
            a.note("Word guardado.");
        } catch (Exception e) { a.note("No se pudo guardar: " + e.getMessage()); }
    }
}
