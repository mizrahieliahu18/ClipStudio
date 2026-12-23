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
        // Which engine translates books: Gemini Flash (default) or MiniMax M3 (free, with an OpenRouter key).
        boolean mm = !"gemini".equals(GeminiWriter.bookEngine(a)) && !GeminiWriter.routerKey(a).isEmpty();
        boolean mix = mm && "mix".equals(GeminiWriter.bookEngine(a));
        box.addView(row(a, "Motor de traducción", mix ? "Mezcla: Gemini + " + GeminiWriter.routerName(GeminiWriter.routerModel(a)) : mm ? GeminiWriter.routerName(GeminiWriter.routerModel(a)) + " (gratis, OpenRouter)" : "Gemini Flash" + (GeminiWriter.routerKey(a).isEmpty() ? " · toca para probar otra IA gratis" : ""),
                () -> { sheet[0].dismiss(); engine(a); }));
        int lexN = BookTranslation.lexiconSize(a);
        box.addView(row(a, "Mi léxico", lexN == 0 ? "Se arma solo de tus libros con la próxima traducción (una vez)" : lexN + " expresiones tuyas · toca para ver y corregir",
                () -> { sheet[0].dismiss(); lexiconEditor(a); }));
        String active = activePromptName(a);
        box.addView(row(a, "Mis prompts", active.isEmpty() ? "Ninguno en uso" : "En uso: " + active, () -> { sheet[0].dismiss(); instructions(a); }));
        String ex = BookTranslation.examples(a).trim();
        box.addView(row(a, "Ejemplos de mi estilo", ex.isEmpty() ? "Pega páginas tuyas (hebreo y tu español) para que escriba como tú" : "Guardados · " + ex.length() + " letras", () -> { sheet[0].dismiss(); examples(a); }));
        int voice = BookTranslation.voiceCount(a);
        box.addView(row(a, "Aprender de mi libro publicado", voice == 0 ? "Sube el Word de un libro tuyo en español: la app aprende cómo escribes, para libros, Word y folletos" : voice + " pasajes tuyos aprendidos · sube otro Word para sumar más",
                () -> { sheet[0].dismiss(); learnAsk(a); }));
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
        // The book file is big: read it off the screen's thread, then show the menu (opening stuttered).
        new Thread(() -> { BookTranslation f = fresh(stale); a.runOnUiThread(() -> menu(a, f, parent)); }).start();
    }

    private static void menu(MainActivity a, BookTranslation b, Sheet parent) {
        CharSequence[] what = b.finished() ? new CharSequence[]{"Leer y editar", "Guardar el Word", "Cambiar nombre"}
                : new CharSequence[]{"Leer y editar (lo traducido hasta ahora)", "Guardar el Word (lo traducido hasta ahora)", "Cambiar nombre", "Seguir traduciendo"};
        new Sheet(a).setTitle(b.title()).setItems(what, (d, w) -> {
            if (w == 0) read(a, b);
            else if (w == 1) { pendingSave = b.folder; save(a, b); }
            else if (w == 2) renameAsk(a, b);
            else { if (parent != null) parent.dismiss(); start(a, b); }
        }).show();
    }

    /**
     * The translation read inside the app like a Word. Pages are built only as they come on screen (a list, not
     * 465 pages at once: it opened slowly and stuttered), with the same grab bar as the Word screen.
     * Header: back · title · on the right the redo icon over the small "1 / 465".
     */
    static void read(MainActivity a, BookTranslation stale) {
        final BookTranslation b = stale; // already read fresh by the menu
        b.fixTitles();
        android.app.Dialog d = new android.app.Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(a);
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(0xFF3A3A3E);
        frame.addView(root);
        LinearLayout bar = new LinearLayout(a); bar.setGravity(android.view.Gravity.CENTER_VERTICAL); bar.setBackgroundColor(StudioUi.BG);
        android.widget.ImageView back = new android.widget.ImageView(a); back.setImageResource(R.drawable.ic_back);
        back.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.TEXT)); back.setPadding(StudioUi.dp(a, 8), StudioUi.dp(a, 8), StudioUi.dp(a, 8), StudioUi.dp(a, 8));
        back.setBackground(StudioUi.shape(a, StudioUi.SURFACE, StudioUi.BORDER, 18)); back.setOnClickListener(v -> d.dismiss());
        bar.addView(back, new LinearLayout.LayoutParams(StudioUi.dp(a, 36), StudioUi.dp(a, 36)));
        TextView title = new TextView(a); title.setText(b.title()); title.setTextColor(StudioUi.TEXT); title.setTextSize(15);
        title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); title.setGravity(android.view.Gravity.CENTER);
        title.setPadding(StudioUi.dp(a, 10), 0, StudioUi.dp(a, 10), 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        org.json.JSONArray done = b.state.optJSONArray("done"), flags = b.state.optJSONArray("flags");
        LinearLayout right = new LinearLayout(a); right.setOrientation(LinearLayout.VERTICAL); right.setGravity(android.view.Gravity.END);
        android.widget.ImageView redo = new android.widget.ImageView(a); redo.setImageResource(R.drawable.ic_redo_page);
        redo.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.ACCENT)); redo.setPadding(StudioUi.dp(a, 4), StudioUi.dp(a, 4), StudioUi.dp(a, 4), StudioUi.dp(a, 4));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(StudioUi.dp(a, 32), StudioUi.dp(a, 32)); rp.gravity = android.view.Gravity.END;
        right.addView(redo, rp);
        LinearLayout nums = new LinearLayout(a); nums.setGravity(android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.END);
        // The page on screen; tapping it asks which page to go to (in its own little window: nothing on the
        // reader can take the typing away from it).
        TextView box = new TextView(a); box.setText(done.length() > 0 ? "1" : "0"); box.setSingleLine(true);
        box.setTextColor(StudioUi.TEXT); box.setTextSize(13); box.setGravity(android.view.Gravity.CENTER);
        box.setBackground(StudioUi.shape(a, StudioUi.SURFACE, StudioUi.BORDER, 8));
        box.setPadding(StudioUi.dp(a, 6), StudioUi.dp(a, 2), StudioUi.dp(a, 6), StudioUi.dp(a, 2));
        nums.addView(box, new LinearLayout.LayoutParams(-2, -2));
        TextView of = new TextView(a); of.setText(" / " + done.length()); of.setTextColor(StudioUi.MUTED); of.setTextSize(12); of.setSingleLine(true);
        nums.addView(of, new LinearLayout.LayoutParams(-2, -2));
        right.addView(nums);
        // A fixed column, wide enough for "999 / 999": nothing gets cut on any phone.
        bar.addView(right, new LinearLayout.LayoutParams(StudioUi.dp(a, 92), -2));
        root.addView(bar);
        java.util.Map<Integer, String> why = new java.util.HashMap<>();
        for (int i = 0; i < flags.length(); i++) why.put(flags.optJSONObject(i).optInt("page"), flags.optJSONObject(i).optString("why"));
        android.graphics.Typeface serif = android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL);
        int pageW = a.getResources().getDisplayMetrics().widthPixels - StudioUi.dp(a, 24);
        float inch = pageW / 8.5f, pt = inch / 72f;
        android.widget.ListView list = new android.widget.ListView(a);
        list.setDivider(null); list.setVerticalScrollBarEnabled(false);
        list.setPadding(StudioUi.dp(a, 12), StudioUi.dp(a, 12), StudioUi.dp(a, 12), StudioUi.dp(a, 24)); list.setClipToPadding(false);
        // Pages are kept once built (an edited paragraph must not be rebuilt under the finger when the keyboard opens).
        java.util.Map<Integer, android.view.View> built = new java.util.HashMap<>();
        InlineBar[] ibar = {null};
        // Search: the word asked, which match is shown (page, n-th on it) and the paragraph / place where it fell.
        String[] fq = {null}; int[] fpage = {-1}, fnth = {-1}, fat = {-1};
        TextView[] hitView = {null}; int[] hitOff = {-1};

        list.setItemsCanFocus(true); list.setDescendantFocusability(android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS);
        list.setAdapter(new android.widget.BaseAdapter() {
            public int getCount() { return done.length(); }
            public Object getItem(int i) { return i; }
            public long getItemId(int i) { return i; }
            public android.view.View getView(int i, android.view.View old, android.view.ViewGroup parent) {
                android.view.View have = built.get(i);
                if (have != null) { if (have.getParent() instanceof android.view.ViewGroup && have.getParent() != parent) ((android.view.ViewGroup) have.getParent()).removeView(have); return have; }
                LinearLayout pg = new LinearLayout(a); pg.setOrientation(LinearLayout.VERTICAL); pg.setBackgroundColor(0xFFFFFFFF);
                pg.setMinimumHeight((int) (inch * 11)); pg.setPadding((int) inch, (int) inch, (int) inch, (int) (inch * 0.6f));
                if (why.containsKey(i + 1)) { TextView w = new TextView(a); w.setText("Revisar: " + why.get(i + 1)); w.setTextColor(0xFFC62828); w.setTextSize(12); w.setPadding(0, 0, 0, StudioUi.dp(a, 10)); pg.addView(w); }
                for (String para : BookTranslation.polish(done.optString(i)).split("\\n\\s*\\n")) {
                    if (para.trim().isEmpty()) continue;
                    pg.addView(paragraphView(a, b, i, pg, para.trim(), serif, pt, ibar[0]));
                }
                if (fq[0] != null) {
                    int[] seen = {0};
                    for (int k = 0; k < pg.getChildCount(); k++) {
                        android.view.View c = pg.getChildAt(k);
                        if (!(c instanceof TextView) || c instanceof android.widget.EditText || !(c.getTag() instanceof String)) continue;
                        android.text.SpannableString sp = new android.text.SpannableString(((TextView) c).getText());
                        int at = DocPages.mark(sp, fq[0], seen, i == fpage[0] ? fnth[0] : -1);
                        ((TextView) c).setText(sp);
                        if (at >= 0) { hitView[0] = (TextView) c; hitOff[0] = at; }
                    }
                }
                TextView n = new TextView(a); n.setText(b.labelOf(i));
                String before = b.previousOf(i);
                if (!before.isEmpty()) {
                    // Retranslated page: "Ver la anterior" shows the version it had, to compare.
                    android.text.SpannableString lbl = new android.text.SpannableString(b.labelOf(i) + "  ·  Ver la anterior");
                    lbl.setSpan(new android.text.style.ForegroundColorSpan(StudioUi.ACCENT), lbl.length() - "Ver la anterior".length(), lbl.length(), 0);
                    n.setText(lbl);
                    int pageNo = i + 1;
                    n.setOnClickListener(v -> {
                        TextView prior = new TextView(a); prior.setText(before); prior.setTextSize(15); prior.setTextColor(StudioUi.TEXT);
                        prior.setPadding(StudioUi.dp(a, 4), StudioUi.dp(a, 4), StudioUi.dp(a, 4), StudioUi.dp(a, 4));
                        prior.setTextIsSelectable(true);
                        android.widget.ScrollView sv = new android.widget.ScrollView(a); sv.addView(prior);
                        sv.setLayoutParams(new android.view.ViewGroup.LayoutParams(-1, (int) (a.getResources().getDisplayMetrics().heightPixels * 0.6f)));
                        Sheet sh = new Sheet(a); sh.setTitle("Página " + pageNo + " · versión anterior"); sh.setView(sv); sh.setPositiveButton("Cerrar", null); sh.show();
                    });
                } n.setTextColor(0xFF888888); n.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, pt * 10);
                n.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1)); n.setGravity(android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL); pg.addView(n);
                android.widget.FrameLayout holder = new android.widget.FrameLayout(a);
                android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-1, -2); lp.bottomMargin = StudioUi.dp(a, 14);
                holder.addView(pg, lp);
                built.put(i, holder);
                return holder;
            }
        });
        if (done.length() == 0) { TextView e = new TextView(a); e.setText("Todavía no hay páginas traducidas."); e.setTextColor(0xFFDDDDDD); e.setPadding(StudioUi.dp(a, 20), StudioUi.dp(a, 20), 0, 0); root.addView(e); }
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        readerFrame = frame; readerList = list;
        // While a paragraph is being typed the pages hold still (the paragraph sits on top of them, not inside the list).
        list.setOnTouchListener((v, ev) -> ibar[0] != null && ibar[0].editing() && ev.getActionMasked() == android.view.MotionEvent.ACTION_MOVE);
        ReaderScroller.attach(a, frame, list, done.length());
        ibar[0] = new InlineBar(a, frame, new InlineBar.Finder() {
            public int count(String q) { return b.countPlain(q); }
            public int go(String q, int dir) {
                // Every match in the book, in order: (page, n-th on that page).
                String k = q.toLowerCase();
                java.util.List<int[]> hits = new java.util.ArrayList<>();
                for (int pgi = 0; pgi < done.length(); pgi++) {
                    String t = done.optString(pgi).toLowerCase(); int nth = 0;
                    for (int f = t.indexOf(k); f >= 0; f = t.indexOf(k, f + k.length())) hits.add(new int[]{pgi, nth++});
                }
                if (hits.isEmpty()) { clear(); return 0; }
                if (!q.equals(fq[0])) {
                    // A new word: start from the page on screen.
                    int from = list.getFirstVisiblePosition(), at = 0;
                    while (at < hits.size() && hits.get(at)[0] < from) at++;
                    fat[0] = dir > 0 ? at - 1 : at;
                }
                fat[0] = ((fat[0] + dir) % hits.size() + hits.size()) % hits.size();
                fq[0] = q; fpage[0] = hits.get(fat[0])[0]; fnth[0] = hits.get(fat[0])[1];
                hitView[0] = null; built.clear(); list.invalidateViews();
                int page = fpage[0];
                list.setSelection(page); box.setText(String.valueOf(page + 1));
                // Once the page is built: scroll so the orange word sits near the top, under the header.
                list.postDelayed(() -> {
                    TextView hv = hitView[0];
                    if (hv == null || hv.getLayout() == null) return;
                    int y = hv.getTop() + hv.getLayout().getLineTop(hv.getLayout().getLineForOffset(Math.max(0, hitOff[0])));
                    list.setSelectionFromTop(page, StudioUi.dp(a, 120) - y);
                }, 120);
                return fat[0] + 1;
            }
            public void clear() { if (fq[0] != null) { fq[0] = null; fat[0] = -1; hitView[0] = null; built.clear(); list.invalidateViews(); } }
            public Object snapshot() { return b.snapshot(); }
            public void restore(Object copy) {
                try { b.restore((String[]) copy); } catch (Exception x) { toast(a, "No se pudo: " + x.getMessage()); }
                fq[0] = null; built.clear(); list.invalidateViews();
            }
            public int replaceAll(String q, String with) {
                try {
                    int r = b.replacePlain(q, with);
                    fq[0] = null; built.clear(); list.invalidateViews(); return r;
                } catch (Exception x) { return 0; }
            }
        }, true);
        int listBottom = StudioUi.dp(a, 24);
        // While editing, the page can scroll above the floating bar, and the line being typed is kept in sight.
        ibar[0].onHeight(h -> list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), listBottom + h));
        ibar[0].scrollBy(dy -> list.smoothScrollBy(dy, 160));
        d.setOnDismissListener(x -> { if (ibar[0].on()) ibar[0].stop(); });
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            public void onScrollStateChanged(android.widget.AbsListView v, int st) { }
            public void onScroll(android.widget.AbsListView v, int first, int count, int total) {
                if (total > 0) { String n = String.valueOf(first + 1); if (!n.contentEquals(box.getText())) box.setText(n); }
                ReaderScroller.moved(frame);
            }
        });
        nums.setOnClickListener(v -> {
            if (ibar[0].on()) ibar[0].finish();
            android.widget.EditText n = StudioUi.edit(a);
            n.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); n.setSingleLine(true);
            n.setHint("Del 1 al " + done.length());
            Runnable jump = () -> {
                int to;
                try { to = Integer.parseInt(n.getText().toString().trim()); } catch (Exception x) { return; }
                to = Math.max(1, Math.min(done.length(), to));
                int at = to - 1;
                list.post(() -> { list.setSelectionFromTop(at, 0); box.setText(String.valueOf(at + 1)); });
            };
            android.app.Dialog[] sd = {null};
            n.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
            n.setOnEditorActionListener((x, act, ev) -> { jump.run(); if (sd[0] != null) sd[0].dismiss(); return true; });
            Sheet sh = new Sheet(a); sh.setTitle("Ir a la página"); sh.setView(n); sh.setNegativeButton("Cancelar", null);
            sh.setPositiveButton("Ir", (dd, w) -> jump.run());
            sd[0] = sh; sh.show();
            n.requestFocus();
            n.postDelayed(() -> ((android.view.inputmethod.InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).showSoftInput(n, 0), 200);
        });
        redo.setOnClickListener(v -> redoAsk(a, b, d, done.length()));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
            int ime = in.getInsets(android.view.WindowInsets.Type.ime()).bottom;
            bar.setPadding(StudioUi.dp(a, 12), bars.top + StudioUi.dp(a, 6), StudioUi.dp(a, 12), StudioUi.dp(a, 6));
            // Keyboard open: the pages end right at it (the bar floats above it, over the page, no grey gap).
            v.setPadding(0, 0, 0, Math.max(bars.bottom, ime));
            return in;
        });
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setContentView(frame); d.show();
    }

    /** "Rehacer": the whole book, or some pages: a range (10-30) or a list (5, 20, 54). */
    /** Only the Spanish is rewritten, so it flows like his books: far fewer requests than translating again. The version before stays to compare. */
    static void polishAsk(MainActivity a, BookTranslation b, android.app.Dialog reader, int total) {
        android.widget.EditText e = StudioUi.edit(a); e.setHint("Ej.: 11-13  (vacío = todo el libro)"); e.setSingleLine(true);
        e.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        new Sheet(a).setTitle("¿Qué páginas pulo?").setView(e).setNegativeButton("Cancelar", null).setPositiveButton("Pulir", (y, z) -> {
            String t = e.getText().toString().trim();
            java.util.List<Integer> pages = BookTranslation.parsePages(t.isEmpty() ? "1-" + total : t, total);
            if (pages.isEmpty()) { a.note("Escribe páginas como 5, 20, 54 o 10-30."); return; }
            try { b.queuePolish(pages); reader.dismiss(); start(a, b); a.note("Puliendo " + pages.size() + (pages.size() == 1 ? " página." : " páginas.")); }
            catch (Exception x2) { a.note(x2.getMessage()); }
        }).show();
    }
    static void redoAsk(MainActivity a, BookTranslation b, android.app.Dialog reader, int total) {
        java.util.List<Integer> weak = b.notPro();
        new Sheet(a).setTitle("Mejorar el texto").setItems(new CharSequence[]{"Pulir la redacción (sin volver a traducir)", "Volver a traducir todo el libro", "Volver a traducir algunas páginas", "Volver a traducir las que salieron con Flash-Lite o son de antes (" + weak.size() + ")"}, (x, chosen) -> {
            if (chosen == 0) { polishAsk(a, b, reader, total); return; }
            int w = chosen - 1;
            if (w == 2) {
                if (weak.isEmpty()) { a.note("Ninguna página salió con Flash-Lite."); return; }
                try { b.queueRedo(weak); reader.dismiss(); start(a, b); a.note("Retraduciendo " + weak.size() + " páginas."); }
                catch (Exception x2) { a.note(x2.getMessage()); }
                return;
            }
            if (w == 0) {
                Popup.show(a, false, "Volver a traducir todo", "Se traducen otra vez las " + total + " páginas, con el glosario nuevo.", "Retraducir",
                        () -> { try { b.redoFrom(1); reader.dismiss(); start(a, b); } catch (Exception e) { a.note(e.getMessage()); } }, "Cancelar", null);
                return;
            }
            android.widget.EditText e = StudioUi.edit(a); e.setHint("Ej.: 5, 20, 54  o  10-30"); e.setSingleLine(true);
            e.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
            new Sheet(a).setTitle("¿Qué páginas?").setView(e).setNegativeButton("Cancelar", null).setPositiveButton("Retraducir", (y, z) -> {
                java.util.List<Integer> pages = BookTranslation.parsePages(e.getText().toString(), total);
                if (pages.isEmpty()) { a.note("Escribe páginas como 5, 20, 54 o 10-30."); return; }
                try { b.queueRedo(pages); reader.dismiss(); start(a, b); a.note("Retraduciendo " + pages.size() + (pages.size() == 1 ? " página." : " páginas.")); }
                catch (Exception x2) { a.note(x2.getMessage()); }
            }).show();
        }).show();
    }

    /** The paragraph in a box to correct it; the whole page is then saved from what the sheet shows. */
    static void editParagraph(MainActivity a, BookTranslation b, int page, LinearLayout pageView, TextView para) {
        android.widget.EditText e = StudioUi.edit(a); e.setText(para.getText()); e.setMinLines(4); e.setGravity(android.view.Gravity.TOP);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new Sheet(a).setTitle("Corregir párrafo · página " + (page + 1)).setView(e).setNegativeButton("Cancelar", null)
                .setNeutralButton("Copiar", (d, w) -> {
                    ((android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE))
                            .setPrimaryClip(android.content.ClipData.newPlainText("párrafo", para.getText()));
                    toast(a, "Copiado.");
                })
                .setPositiveButton("Guardar", (d, w) -> {
                    final String oldText = para.getText().toString(), newText = e.getText().toString();
                    BookTranslation.learnCorrection(a, oldText, newText);
                    para.setText(e.getText().toString().trim());
                    StringBuilder text = new StringBuilder();
                    for (int k = 0; k < pageView.getChildCount(); k++) {
                        android.view.View v = pageView.getChildAt(k);
                        if (!(v instanceof TextView) || !(v.getTag() instanceof Boolean)) continue;
                        String p = ((TextView) v).getText().toString().trim(); if (p.isEmpty()) continue;
                        if (text.length() > 0) text.append("\n\n");
                        text.append((Boolean) v.getTag() ? "## " : "").append(p);
                    }
                    try { b.setPage(page, text.toString()); toast(a, "Guardado · la app aprende de tu corrección (" + BookTranslation.corrections(a) + ")."); } catch (Exception x) { toast(a, "No se pudo guardar: " + x.getMessage()); }
                    offerEverywhere(a, b, oldText, newText);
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

    /** How a paragraph looks on the page (heading, alignment, direction), for both its read and edit forms. */
    private static void look(TextView t, String raw, android.graphics.Typeface serif, float pt) {
        ParaFormat pf = ParaFormat.of(raw);
        boolean head = pf.text.trim().startsWith("#");
        t.setTextColor(0xFF111111); t.setTypeface(head ? android.graphics.Typeface.create(serif, android.graphics.Typeface.BOLD) : serif);
        boolean title = head && WordText.level(raw) == 1; // the title of a class: bigger and centered; a subtitle, to the left
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, pt * (title ? 18 : head ? 13.5f : 12)); t.setLineSpacing(0, 1.15f);
        int g = pf.align == 'c' || (title && pf.align == 0) ? android.view.Gravity.CENTER_HORIZONTAL : pf.align == 'd' ? android.view.Gravity.END : android.view.Gravity.START;
        t.setGravity(g | android.view.Gravity.TOP);
        t.setTextDirection(pf.rtl ? android.view.View.TEXT_DIRECTION_RTL : android.view.View.TEXT_DIRECTION_FIRST_STRONG);
        t.setJustificationMode(!head && (pf.align == 0 || pf.align == 'j') ? android.text.Layout.JUSTIFICATION_MODE_INTER_WORD : android.text.Layout.JUSTIFICATION_MODE_NONE);
        t.setPadding(0, title ? (int) (pt * 14) : 0, 0, (int) (pt * (title ? 10 : 8)));
    }

    /**
     * One paragraph on the page. Tap it and it becomes editable right there (same letter, same place, a thin blue
     * line around), with the floating bar below; "Listo" or tapping another paragraph saves the page.
     */
    private static android.widget.FrameLayout readerFrame;
    private static android.widget.ListView readerList;

    static android.view.View paragraphView(MainActivity a, BookTranslation b, int page, LinearLayout pg, String raw,
                                           android.graphics.Typeface serif, float pt, InlineBar bar) {
        TextView t = new TextView(a);
        t.setText(rich(ParaFormat.of(raw).text.replaceAll("^#+\\s*", "")));
        t.setTag(raw);
        look(t, raw, serif, pt);
        float[] tap = {-1, -1};
        t.setOnTouchListener((v, ev) -> { if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { tap[0] = ev.getX(); tap[1] = ev.getY(); } return false; });
        // Held down: say what this line is, when the app took it for something else.
        t.setOnLongClickListener(v -> {
            if (bar != null && bar.editing()) return false;
            new Sheet(a).setTitle("Este renglón es…").setItems(new CharSequence[]{"Título de una clase", "Subtítulo", "Texto normal"}, (x, w) -> {
                int idx = pg.indexOfChild(t); if (idx < 0) return;
                String now = (w == 0 ? "# " : w == 1 ? "## " : "") + DocStructure.bare(raw);
                pg.removeViewAt(idx); pg.addView(paragraphView(a, b, page, pg, now, serif, pt, bar), idx);
                try { savePage(b, page, pg); toast(a, "Guardado."); } catch (Exception e) { toast(a, "No se pudo guardar: " + e.getMessage()); }
            }).show();
            return true;
        });
        t.setOnClickListener(v -> {
            if (bar == null || !bar.on()) return; // preview: the pencil starts editing, like Google Docs
            android.widget.FrameLayout frame = readerFrame; android.widget.ListView list = readerList;
            if (frame == null || list == null) return;
            bar.finish();
            // 1) The paragraph is brought up, just under the top bar, so it stays above the keyboard.
            android.view.View holder = (android.view.View) pg.getParent();
            int want = StudioUi.dp(a, 120);
            int[] tf = new int[2], lf = new int[2]; t.getLocationOnScreen(tf); list.getLocationOnScreen(lf);
            int now = tf[1] - lf[1];
            if (Math.abs(now - want) > StudioUi.dp(a, 8) && holder != null) list.setSelectionFromTop(page, holder.getTop() - (now - want));
            // 2) Once in place: a box for typing goes right on top of it (same letter, same size, same spot).
            t.postDelayed(() -> {
                if (!t.isAttachedToWindow() || bar.editing()) return;
                int[] at = new int[2], fr = new int[2]; t.getLocationOnScreen(at); frame.getLocationOnScreen(fr);
                android.widget.EditText e = new android.widget.EditText(a);
                look(e, raw, serif, pt);
                e.setPadding(0, 0, 0, 0);
                e.setBackground(StudioUi.shape(a, 0xFFFFFFFF, 0xff8ab4f8, 4));
                e.setElevation(StudioUi.dp(a, 4));
                e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(t.getWidth(), -2);
                lp.leftMargin = at[0] - fr[0]; lp.topMargin = at[1] - fr[1];
                frame.addView(e, lp);
                t.setVisibility(android.view.View.INVISIBLE);
                boolean head = ParaFormat.of(raw).text.trim().startsWith("#");
                bar.edit(e, raw, WordText.level(raw) == 1 ? 'c' : head ? 'i' : 'j', done -> {
                    frame.removeView(e);
                    int idx = pg.indexOfChild(t);
                    if (idx < 0) return;
                    pg.removeViewAt(idx);
                    if (!done.isEmpty()) pg.addView(paragraphView(a, b, page, pg, done, serif, pt, bar), idx);
                    if (done.equals(raw)) return;
                    try { savePage(b, page, pg); } catch (Exception x) { toast(a, "No se pudo guardar: " + x.getMessage()); return; }
                    BookTranslation.learnCorrection(a, ParaFormat.of(raw).text, ParaFormat.of(done).text);
                    toast(a, "Guardado · la app aprende de tu corrección (" + BookTranslation.corrections(a) + ").");
                    offerEverywhere(a, b, raw, done);
                }, true);
                // The cursor goes where the finger touched, like in Word.
                e.post(() -> { if (tap[0] >= 0 && e.getLayout() != null) e.setSelection(Math.max(0, Math.min(e.length(), e.getOffsetForPosition(tap[0], tap[1])))); });
            }, 60);
        });
        return t;
    }

    /** The page as it is on the screen, saved. */
    private static void savePage(BookTranslation b, int page, LinearLayout pg) throws Exception {
        StringBuilder text = new StringBuilder();
        for (int k = 0; k < pg.getChildCount(); k++) {
            Object tag = pg.getChildAt(k).getTag();
            if (!(tag instanceof String)) continue;
            if (text.length() > 0) text.append("\n\n");
            text.append((String) tag);
        }
        b.setPage(page, text.toString());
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
        new Sheet(a).setTitle("Motor de traducción").setItems(items.toArray(new CharSequence[0]), (d, w) -> {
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
            b.fixTitles();
            EditorialDocx.STRAIGHT.set(true);
            try { EditorialDocx.write(out, b.title(), "", "", b.body(), false); } finally { EditorialDocx.STRAIGHT.remove(); }
            a.note("Word guardado.");
        } catch (Exception e) { a.note("No se pudo guardar: " + e.getMessage()); }
    }
}
