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
    static final int PICK = 97, SAVE = 98, LEARN = 96;
    private static String learnFolder;
    /** The book waiting for "Guardar Word" to choose where to save. */
    static File pendingSave;

    /** Which book the published Word belongs to, then the Word itself. */
    static void learnAsk(MainActivity a) {
        new Thread(() -> {
            List<BookTranslation> books = BookTranslation.all(a);
            a.runOnUiThread(() -> {
                CharSequence[] names = new CharSequence[books.size() + 1];
                names[0] = "Es otro libro mío (aprender cómo escribo)";
                for (int k = 0; k < books.size(); k++) names[k + 1] = books.get(k).title() + " · comparar con lo que tradujo la app";
                new Sheet(a).setTitle("¿Qué Word vas a subir?").setItems(names, (d, w) -> {
                    learnFolder = w == 0 ? "" : books.get(w - 1).folder.getAbsolutePath();
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
                    try { a.startActivityForResult(i, LEARN); } catch (Exception e) { a.note("No se pudo abrir el selector de archivos."); }
                }).show();
            });
        }).start();
    }

    /** His published Word read and matched paragraph by paragraph against the app's translation of the same book. */
    static void learnPicked(MainActivity a, android.net.Uri uri) {
        String folder = learnFolder; if (folder == null) return;
        a.note("Leyendo tu Word…");
        new Thread(() -> {
            try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) {
                String his = LearnFromWord.text(in);
                int voice = BookTranslation.learnVoice(a, his);
                int n = folder.isEmpty() ? 0 : BookTranslation.learnFromPublished(a, BookTranslation.open(new java.io.File(folder)), his);
                a.runOnUiThread(() -> Popup.show(a, voice > 0 || n > 0, voice > 0 || n > 0 ? "Aprendido" : "No encontré texto para aprender",
                        voice > 0 || n > 0 ? "Tengo " + voice + " pasajes tuyos como modelo de redacción para libros, Word y folletos. Se quedan solo en este dispositivo."
                                + (folder.isEmpty() ? "" : "\n\nAdemás emparejé " + n + " párrafos con lo que tradujo la app.")
                              : "Ese Word no tiene párrafos en español de donde aprender.",
                        "Listo", null, null, null));
            } catch (Exception e) { a.runOnUiThread(() -> a.note("No se pudo leer el Word: " + e.getMessage())); }
        }).start();
    }

    /** A tappable two-line card, like the rest of the app. */
    static android.view.View row(MainActivity a, String title, String sub, Runnable tap) {
        LinearLayout r = new LinearLayout(a); r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(StudioUi.dp(a, 14), StudioUi.dp(a, 12), StudioUi.dp(a, 14), StudioUi.dp(a, 12));
        r.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 16));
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
        TextView l2 = new TextView(a); l2.setText("Instrucciones"); l2.setTextColor(StudioUi.MUTED); l2.setTextSize(13); l2.setPadding(0, StudioUi.dp(a, 14), 0, 0); box.addView(l2);
        java.util.List<Prompts.Prompt> all = Prompts.all(a);
        java.util.List<String> names = new java.util.ArrayList<>(); names.add("Solo lo que aprendió de tus libros");
        int sel = 0; String act = Prompts.activeId(a);
        for (int k = 0; k < all.size(); k++) { names.add(all.get(k).name); if (all.get(k).id.equals(act)) sel = k + 1; }
        android.widget.Spinner sp = new android.widget.Spinner(a);
        sp.setAdapter(new android.widget.ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, names)); sp.setSelection(sel); box.addView(sp);
        TextView info = new TextView(a);
        String now = WakeUp.geminiNow(a); info.setText(now.isEmpty() ? pages + " páginas. Tarda varios días con Gemini gratis: avanza sola y puedes leer lo que ya esté." : now);
        info.setTextColor(StudioUi.MUTED); info.setTextSize(14); info.setLineSpacing(0, 1.15f); info.setPadding(0, StudioUi.dp(a, 14), 0, 0); box.addView(info);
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
        // The book file is big: read it off the screen's thread, then show the menu (opening stuttered).
        new Thread(() -> { BookTranslation f = fresh(stale); a.runOnUiThread(() -> menu(a, f, parent)); }).start();
    }

    private static void menu(MainActivity a, BookTranslation b, Sheet parent) {
        CharSequence[] what = b.finished() ? new CharSequence[]{"Leer y editar", "Guardar en Word", "Cambiar nombre", "IA que traduce"}
                : new CharSequence[]{"Leer y editar", "Guardar en Word lo que va", "Cambiar nombre", "IA que traduce", "Seguir traduciendo"};
        new Sheet(a).setTitle(b.title()).setItems(what, (d, w) -> {
            if (w == 0) BookReader.open(a, b);
            else if (w == 1) { pendingSave = b.folder; save(a, b); }
            else if (w == 2) renameAsk(a, b);
            else if (w == 3) engine(a);
            else { if (parent != null) parent.dismiss(); start(a, b); }
        }).show();
    }

    static BookTranslation fresh(BookTranslation b) { try { return BookTranslation.open(b.folder); } catch (Exception e) { return b; } }

    /**
     * A word or short phrase changed in a paragraph ("sacerdotes" → "Cohanim"): offered for the whole book, and kept
     * so the pages still to be translated come out the same way.
     */
    /** **bold** and *italic* shown for real (the marks hidden). */
    static CharSequence rich(String t) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        for (WordText.Piece p : WordText.pieces(t)) {
            int st = sb.length(); sb.append(p.text);
            int f = (p.bold ? android.graphics.Typeface.BOLD : 0) | (p.italic ? android.graphics.Typeface.ITALIC : 0);
            if (f != 0) sb.setSpan(new android.text.style.StyleSpan(f), st, sb.length(), 0);
        }
        return sb;
    }

    /** Shown above the reader (a.note sits behind the full-screen window). */
    static void toast(MainActivity a, String t) { android.widget.Toast.makeText(a, t, android.widget.Toast.LENGTH_LONG).show(); }

    static void offerEverywhere(MainActivity a, BookTranslation b, String before, String after) {
        String[] ch = BookTranslation.changedWords(before, after);
        if (ch == null) return;
        new Thread(() -> {
            int n = b.count(ch[0]);
            if (n == 0) return;
            // A Sheet (a window of its own) so it shows above the full-screen reader; the old card stayed behind it.
            a.runOnUiThread(() -> new Sheet(a).setTitle("¿Cambiar en todo el libro?")
                    .setMessage("\"" + ch[0] + "\" → \"" + ch[1] + "\"\n\nAparece " + n + (n == 1 ? " vez" : " veces") + " más en el libro. También se aplicará a las páginas que falten por traducir. Lo verás al volver a abrir el libro.")
                    .setNegativeButton("Solo aquí", null)
                    .setPositiveButton("Cambiar todas", (d, w) -> new Thread(() -> {
                        try { int done = b.replaceEverywhere(ch[0], ch[1]); a.runOnUiThread(() -> android.widget.Toast.makeText(a, "Cambiado " + done + (done == 1 ? " vez." : " veces."), android.widget.Toast.LENGTH_LONG).show()); }
                        catch (Exception x) { a.runOnUiThread(() -> android.widget.Toast.makeText(a, "No se pudo: " + x.getMessage(), android.widget.Toast.LENGTH_LONG).show()); }
                    }).start()).show());
        }).start();
    }

    /** One line under the title: how far it went. */
    static String progress(BookTranslation b) {
        int flags = b.state.optJSONArray("flags").length();
        return (b.finished() ? "Lista · " + b.pages() + " páginas" : b.done() + " de " + b.pages() + " páginas (" + (100 * b.done() / Math.max(1, b.pages())) + "%)")
                + (flags > 0 ? " · " + flags + " para revisar" : "");
    }

    /** His lexicon as text, one "HEBREO => ESPAÑOL" per line: he reads it, fixes it, adds or deletes lines. */
    static void lexiconEditor(MainActivity a) {
        org.json.JSONObject l = BookTranslation.lexicon(a);
        org.json.JSONObject e = l.optJSONObject("entries");
        StringBuilder text = new StringBuilder();
        if (e != null) for (java.util.Iterator<String> k = e.keys(); k.hasNext(); ) { String he = k.next(); text.append(he).append(" => ").append(e.optString(he)).append('\n'); }
        android.widget.EditText box = StudioUi.edit(a);
        box.setSingleLine(false); box.setMinLines(10); box.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        box.setText(text); box.setHint("Una expresión por línea:\nוזו כונת הפסוק => A esto se refiere precisamente el Pasuk");
        box.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        android.widget.ScrollView sv = new android.widget.ScrollView(a); sv.addView(box);
        sv.setLayoutParams(new android.view.ViewGroup.LayoutParams(-1, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.55f)));
        Sheet sh = new Sheet(a);
        sh.setTitle("Mi léxico · " + (e == null ? 0 : e.length()) + " expresiones");
        sh.setView(sv);
        sh.setNegativeButton("Cancelar", null);
        sh.setPositiveButton("Guardar", (d, w) -> {
            try {
                org.json.JSONObject fresh = new org.json.JSONObject();
                BookTranslation.addLexicon(fresh, box.getText().toString(), true);
                l.put("entries", fresh);
                if (!l.has("built")) l.put("built", 0);
                BookTranslation.saveLexicon(a, l);
                a.note("Léxico guardado · " + fresh.length() + " expresiones. Se usa desde la siguiente página.");
            } catch (Exception x) { a.note("No se pudo guardar: " + x.getMessage()); }
        });
        sh.show();
    }

    /** Choose the engine; MiniMax asks for the OpenRouter key the first time (it can be changed or removed later). */
    static void engine(MainActivity a) {
        boolean has = !GeminiWriter.routerKey(a).isEmpty();
        String[][] rm = GeminiWriter.ROUTER_MODELS;
        java.util.List<CharSequence> items = new java.util.ArrayList<>();
        items.add("Gemini Flash");
        for (String[] m : rm) items.add(m[1] + " (gratis, OpenRouter)");
        items.add("Mezcla: Gemini + " + GeminiWriter.routerName(GeminiWriter.routerModel(a)) + " (toma lo mejor de cada uno)");
        if (has) items.add("Cambiar o quitar la clave de OpenRouter");
        new Sheet(a).setTitle("IA que traduce tus libros").setItems(items.toArray(new CharSequence[0]), (d, w) -> {
            if (w == 0) { GeminiWriter.setBookEngine(a, "gemini"); a.note("Los libros se traducen con Gemini Flash."); return; }
            if (w == rm.length + 1) {
                if (!has) { askRouterKey(a, null, null, false); return; }
                GeminiWriter.setBookEngine(a, "mix");
                a.note("Mezcla: Gemini y " + GeminiWriter.routerName(GeminiWriter.routerModel(a)) + " traducen cada tanda y se queda lo mejor de cada uno. Retraduce unas páginas para comparar.");
                return;
            }
            if (w <= rm.length) {
                String id = rm[w - 1][0], name = rm[w - 1][1];
                if (has) { GeminiWriter.setRouterModel(a, id); GeminiWriter.setBookEngine(a, "router"); a.note("Los libros se traducen con " + name + ". Retraduce unas páginas para comparar."); return; }
                askRouterKey(a, id, name, false);
                return;
            }
            askRouterKey(a, null, null, true);
        }).show();
    }
    /** The OpenRouter key (sk-or-…): saved, and then that model translates. */
    private static void askRouterKey(MainActivity a, String id, String name, boolean has) {
        android.widget.EditText k = StudioUi.edit(a); k.setHint("Pega aquí tu clave de OpenRouter (sk-or-…)"); k.setSingleLine(true);
        k.setText(GeminiWriter.routerKey(a));
        Sheet s = new Sheet(a); s.setTitle("Clave de OpenRouter"); s.setView(k);
        s.setNegativeButton(has ? "Quitar clave" : "Cancelar", (x, y) -> { if (has) { GeminiWriter.setRouterKey(a, ""); GeminiWriter.setBookEngine(a, "gemini"); a.note("Clave quitada. Se usa Gemini Flash."); } });
        s.setPositiveButton("Guardar", (x, y) -> {
            String v = k.getText().toString().trim();
            if (!v.startsWith("sk-or-")) { a.note("Esa no parece una clave de OpenRouter: empieza con sk-or-"); return; }
            GeminiWriter.setRouterKey(a, v);
            if (id != null) { GeminiWriter.setRouterModel(a, id); GeminiWriter.setBookEngine(a, "router"); a.note("Listo: los libros se traducen con " + name + ". Retraduce unas páginas para comparar."); }
            else a.note("Clave guardada.");
        });
        s.show();
    }

    /** "Mis prompts": named instructions for translating; one is in use. Each can be renamed, edited or deleted. */
    static void instructions(MainActivity a) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        TextView help = new TextView(a);
        help.setText("Las que están en uso van con cada página y mandan sobre todo lo demás. Toca una para usarla, editarla o borrarla.");
        help.setTextColor(StudioUi.MUTED); help.setTextSize(13); help.setPadding(0, 0, 0, StudioUi.dp(a, 10));
        box.addView(help);
        final Sheet[] sheet = new Sheet[1];
        String active = Prompts.activeId(a);
        java.util.List<Prompts.Prompt> all = Prompts.all(a);
        if (all.isEmpty()) { TextView none = new TextView(a); none.setText("Todavía no tienes instrucciones."); none.setTextColor(StudioUi.MUTED); box.addView(none); }
        for (Prompts.Prompt p : all) {
            TextView row = new TextView(a);
            String first = p.text.trim().replace('\n', ' ');
            row.setText(p.name + (p.id.equals(active) ? " · en uso" : "") + "\n" + (first.length() > 80 ? first.substring(0, 80) + "…" : first));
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
                                try { Prompts.delete(a, p); a.note("Quedaron en la papelera."); } catch (Exception e) { a.note(e.getMessage()); }
                                instructions(a); }).show();
                } catch (Exception e) { a.note(e.getMessage()); }
            }).show());
            StudioUi.pressable(row);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2); rp.bottomMargin = StudioUi.dp(a, 8);
            box.addView(row, rp);
        }
        ScrollView scroll = new ScrollView(a); scroll.addView(box);
        sheet[0] = new Sheet(a).setTitle("Instrucciones para libros").setView(scroll)
                .setPositiveButton("Escribir nuevas", (d, w) -> { Prompts.Prompt p = new Prompts.Prompt(); p.name = ""; p.text = ""; name(a, p); })
                .setNegativeButton("Cerrar", null);
        sheet[0].show();
    }

    /** Name first (a new prompt then goes on to its text). */
    private static void name(MainActivity a, Prompts.Prompt p) {
        android.widget.EditText field = StudioUi.edit(a);
        field.setText(p.name); field.setHint("Por ejemplo: Libros de Musar"); field.setSingleLine(true);
        new Sheet(a).setTitle(p.id == null ? "Nombre" : "Cambiar nombre").setView(field).setNegativeButton("Cancelar", null)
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
        field.setHint("Escribe cómo quieres que traduzca.");
        field.setMinLines(8); field.setGravity(android.view.Gravity.TOP);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new Sheet(a).setTitle(p.name).setView(field).setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (d, w) -> {
                    boolean fresh = p.id == null;
                    p.text = field.getText().toString();
                    try { Prompts.save(a, p); if (fresh) Prompts.setActive(a, p.id); a.note(fresh ? "Guardadas y en uso." : "Guardadas."); }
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
                try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) { text = DocStructure.word(in); }
                if (!text.matches("(?s).*[\\u0590-\\u05FF].*")) throw new java.io.IOException("Ese Word no tiene texto en hebreo.");
                final String n = name, t = text;
                final int count = Math.max(1, text.length() / BookTranslation.PAGE);
                a.runOnUiThread(() -> setup(a, n, t, count));
            } catch (Exception e) { a.runOnUiThread(() -> a.note("No se pudo leer el Word: " + e.getMessage())); }
        }).start();
    }

    static void start(MainActivity a, BookTranslation b) {
        try {
            // Three versions asked while this same book is stopped or being worked on: that job writes them first, no second one in line.
            ProcessingJob now = ProcessingJob.occupied(a) ? ProcessingJob.read(a) : null;
            if (now != null && b.trialWaiting() && b.folder.getPath().equals(now.data.optString("book"))) {
                if (!ProcessingService.running) a.home.startProcessing();
                a.note(ProcessingService.running ? "Escribo las tres versiones en cuanto termine lo que está haciendo." : "Escribiendo las tres versiones."); a.refreshJob(); return;
            }
            org.json.JSONObject options = new org.json.JSONObject().put("kind", "translate").put("book", b.folder.getPath()).put("title", b.title());
            a.home.submit(options);
            a.note("Trabajando en «" + b.title() + "».");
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
            b.fixTitles();
            EditorialDocx.STRAIGHT.set(true);
            try { EditorialDocx.write(out, b.title(), "", "", b.body(), false); } finally { EditorialDocx.STRAIGHT.remove(); }
            a.note("Word guardado.");
        } catch (Exception e) { a.note("No se pudo guardar: " + e.getMessage()); }
    }
}
