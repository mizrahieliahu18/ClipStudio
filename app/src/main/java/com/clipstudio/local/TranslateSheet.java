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
            row.setOnClickListener(v -> {
                CharSequence[] what = b.finished() ? new CharSequence[]{"Guardar el Word"}
                        : new CharSequence[]{"Guardar el Word (lo traducido hasta ahora)", "Seguir traduciendo"};
                new Sheet(a).setTitle(b.title()).setItems(what, (d, w) -> {
                    if (w == 0) { pendingSave = b.folder; save(a, b); }
                    else { if (sheet[0] != null) sheet[0].dismiss(); start(a, b); }
                }).show();
            });
            StudioUi.pressable(row);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = StudioUi.dp(a, 8);
            box.addView(row, rp);
        }
        ScrollView scroll = new ScrollView(a); scroll.addView(box);
        sheet[0] = new Sheet(a).setTitle("Traducir un libro (hebreo → español)").setView(scroll)
                .setPositiveButton("Subir un Word", (d, w) -> pick(a)).setNeutralButton("Mis instrucciones", (d, w) -> instructions(a)).setNegativeButton("Cerrar", null);
        sheet[0].show();
    }

    /** "Mis instrucciones": his own way of translating, written once; every page follows it first. */
    static void instructions(MainActivity a) {
        android.widget.EditText field = StudioUi.edit(a);
        field.setText(BookTranslation.instructions(a));
        field.setHint("Ejemplo: traduce \"Hakadosh Baruj Hu\" como Hashem; usa tú y no usted; no traduzcas los títulos de los capítulos…");
        field.setMinLines(8); field.setGravity(android.view.Gravity.TOP);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new Sheet(a).setTitle("Mis instrucciones para traducir").setMessage("Pega aquí tu prompt o escribe cómo traduces. Se envía primero con cada página y tiene prioridad.")
                .setView(field).setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (d, w) -> { BookTranslation.setInstructions(a, field.getText().toString()); a.note("Instrucciones guardadas."); }).show();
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
