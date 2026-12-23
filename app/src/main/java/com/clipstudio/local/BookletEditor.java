package com.clipstudio.local;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Ajustes › Diseño del folleto, as a full screen: the page on top (drag the logo, pinch to resize it,
 * drag the dotted lines to set where the text goes) and every option below, always visible.
 */
public final class BookletEditor extends Activity {
    static final int PICK_LOGO = 91, PICK_BACKGROUND = 93;

    static void open(Activity a) { a.startActivity(new Intent(a, BookletEditor.class)); }
    /** Kept for older callers: the logo is now picked inside this screen. */
    static void picked(Activity a, android.net.Uri uri) { if (uri != null) BookletDesign.setLogo(a, BookletDesign.active(a), uri); }

    private BookletDesign.Design d;
    private Page page;
    private LinearLayout logoRow, backRow;
    private TextView pagesValue;
    private Runnable paintFonts;

    @Override protected void onCreate(Bundle state) {
        setTheme(R.style.ClipStudioTheme);
        super.onCreate(state);
        StudioUi.applyTheme(this);
        d = BookletDesign.load(this, BookletDesign.active(this));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(StudioUi.BG);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(4), dp(16), dp(4));
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.NO_GRAVITY);
        bar.setPadding(dp(16), dp(8), dp(16), dp(4));
        bar.addView(StudioUi.back(this, "Ajustes", this::close));
        TextView title = new TextView(this);
        title.setText("Diseño del folleto"); title.setTextSize(StudioUi.PAGE); title.setTextColor(StudioUi.TEXT);
        title.setTypeface(StudioUi.display(this)); title.setPadding(dp(2), dp(10), 0, 0);
        bar.addView(title);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        page = new Page(this, d, () -> BookletDesign.save(this, d));
        page.onLongLogo = this::logoMenu;
        int pageH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.42f);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, pageH);
        pp.topMargin = dp(4);
        root.addView(page, pp);
        TextView hint = new TextView(this);
        hint.setText("Arrastra el logo o jala sus esquinas · mueve las líneas punteadas para acomodar el texto");
        hint.setTextSize(12); hint.setTextColor(StudioUi.MUTED); hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(20), dp(8), dp(20), dp(4));
        root.addView(hint);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), 0, dp(16), dp(32));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        build(list);
        // Like the clip editor: scrolling down the settings shrinks the page, so more of the menu shows.
        // Two sizes with a short animation (following every pixel made the page and the list push each other and shake):
        // small as soon as you scroll down, full again only back at the very top.
        final int fullH = pageH, smallH = Math.round(pageH * 0.45f);
        final boolean[] small = {false};
        scroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
            boolean want = small[0] ? sy > 0 : sy > dp(24);
            if (want == small[0]) return;
            small[0] = want;
            int from = page.getHeight(), to = want ? smallH : fullH;
            android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofInt(from, to);
            anim.setDuration(220);
            anim.setInterpolator(StudioUi.EASE_OUT);
            anim.addUpdateListener(x -> {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) page.getLayoutParams();
                lp.height = (int) x.getAnimatedValue(); page.setLayoutParams(lp);
            });
            anim.start();
            hint.setVisibility(want ? View.GONE : View.VISIBLE);
        });

        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            } else v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.requestApplyInsets();
    }

    @Override protected void onPause() { super.onPause(); StudioUi.cancelAutofill(this); BookletDesign.save(this, d); }

    private int dp(int v) { return StudioUi.dp(this, v); }
    private void changed() { BookletDesign.save(this, d); page.invalidate(); }

    private LinearLayout designRow;
    /** Which saved design is being edited, plus new / rename / delete. */
    private void designMenu() {
        java.util.List<String[]> all = BookletDesign.list(this);
        java.util.List<CharSequence> items = new java.util.ArrayList<>();
        int selected = 0;
        for (int i = 0; i < all.size(); i++) { items.add(all.get(i)[1]); if (all.get(i)[0].equals(d.id)) selected = i; }
        items.add("Nuevo diseño");
        items.add("Cambiar el nombre de «" + d.name + "»");
        if (all.size() > 1) items.add("Borrar «" + d.name + "»");
        new Sheet(this).setTitle("Tus diseños").setChoices(all.size(), selected).setItems(items.toArray(new CharSequence[0]), (x, w) -> {
            if (w < all.size()) { if (!all.get(w)[0].equals(d.id)) { BookletDesign.save(this, d); BookletDesign.setActive(this, all.get(w)[0]); recreate(); } return; }
            int k = w - all.size();
            if (k == 0) askName("Nombre del nuevo diseño", "", name -> { BookletDesign.save(this, d);
                String id = BookletDesign.create(this, name, d.id); BookletDesign.setActive(this, id); recreate(); });
            else if (k == 1) askName("Nombre del diseño", d.name, name -> { BookletDesign.rename(this, d.id, name); d.name = name; paintDesignRow(); });
            else new Sheet(this).setTitle("¿Borrar «" + d.name + "»?").setMessage("Se borra este diseño con su logo y su hoja de fondo.")
                    .setNegativeButton("Cancelar", null).setPositiveButton("Borrar", (y, z) -> { BookletDesign.delete(this, d.id); recreate(); }).show();
        }).show();
    }
    private void askName(String title, String value, java.util.function.Consumer<String> done) {
        EditText field = StudioUi.edit(this);
        field.setSingleLine(true); field.setText(value); field.setSelectAllOnFocus(true);
        StudioUi.field(field);
        new Sheet(this).setTitle(title).setView(field).setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", (x, w) -> { String n = field.getText().toString().trim(); if (!n.isEmpty()) done.accept(n); }).show();
    }
    private void paintDesignRow() {
        if (designRow == null) return;
        ((TextView) ((LinearLayout) designRow.getChildAt(0)).getChildAt(0)).setText(d.name);
        StudioUi.rowDetailIn(designRow, "Cambiar, crear o renombrar");
    }

    private void build(LinearLayout list) {
        LinearLayout which = StudioUi.section(list, "Diseño", null);
        StudioUi.item(which, d.name, "", this::designMenu);
        designRow = (LinearLayout) which.getChildAt(which.getChildCount() - 1);
        paintDesignRow();
        // Logo and background sheet.
        LinearLayout images = StudioUi.section(list, "Imágenes", null);
        StudioUi.item(images, "Logo", "", this::logoMenu);
        logoRow = (LinearLayout) images.getChildAt(images.getChildCount() - 1);
        StudioUi.item(images, "Hoja de fondo", "", () -> {
            if (d.background != null) new Sheet(this).setTitle("Hoja de fondo").setItems(new CharSequence[]{"Cambiar diseño", "Quitar fondo"}, (x, w) -> {
                if (w == 0) pickBackground(); else { BookletDesign.removeBackground(this, d.id); reload(); }
            }).show();
            else pickBackground();
        });
        backRow = (LinearLayout) images.getChildAt(images.getChildCount() - 1);
        paintImageRows();

        // Where the text goes.
        LinearLayout margins = StudioUi.section(list, "Márgenes", null);
        Switch sym = new Switch(this);
        sym.setChecked(d.symmetric);
        sym.setOnCheckedChangeListener((v, on) -> {
            d.symmetric = on;
            if (on) { float lr = (d.marginLeft + d.marginRight) / 2f, tb = (d.marginTop + d.marginBottom) / 2f;
                d.marginLeft = d.marginRight = lr; d.marginTop = d.marginBottom = tb; }
            changed();
        });
        StudioUi.toggle(margins, "Simétrico", "Al mover un lado, el lado contrario se mueve igual.", sym);
        StudioUi.item(margins, "Restablecer márgenes", "Vuelve a los márgenes normales.", () -> {
            BookletDesign.Design n = new BookletDesign.Design();
            d.marginLeft = n.marginLeft; d.marginRight = n.marginRight; d.marginTop = n.marginTop; d.marginBottom = n.marginBottom;
            changed();
        });

        // Paper.
        LinearLayout paper = StudioUi.section(list, "Hoja", null);
        StudioUi.choice(paper, "Tamaño", null, EditorialDocx.Design.PAPER_NAMES, d.paper, i -> { d.paper = i; changed(); });
        StudioUi.choice(paper, "Orientación", null, new String[]{"Vertical", "Horizontal"}, d.landscape ? 1 : 0, i -> { d.landscape = i == 1; changed(); });
        StudioUi.choice(paper, "Columnas", null, new String[]{"1", "2", "3"}, d.columnCount() - 1, i -> { d.columns = i + 1; changed(); });
        LinearLayout pages = new LinearLayout(this);
        pages.setOrientation(LinearLayout.VERTICAL);
        pages.setPadding(dp(16), dp(12), dp(16), dp(14));
        TextView pt = new TextView(this); pt.setText("Máximo de páginas"); pt.setTextSize(16); pt.setTextColor(StudioUi.TEXT); pages.addView(pt);
        TextView pd = new TextView(this); pd.setText("Si algo importante no cabe, sale en rojo para que tú decidas.");
        pd.setTextSize(13); pd.setTextColor(StudioUi.MUTED); pd.setPadding(0, dp(2), 0, dp(10)); pages.addView(pd);
        LinearLayout steps = new LinearLayout(this);
        steps.setGravity(Gravity.CENTER_VERTICAL);
        TextView minus = stepper(""), plus = stepper(""); minus.setText(StudioUi.icon(this, R.drawable.ic_minus, 20, StudioUi.TEXT)); plus.setText(StudioUi.icon(this, R.drawable.ic_plus, 20, StudioUi.TEXT)); minus.setContentDescription("Una página menos"); plus.setContentDescription("Una página más");
        pagesValue = new TextView(this);
        pagesValue.setTextSize(17); pagesValue.setTextColor(StudioUi.TEXT); pagesValue.setGravity(Gravity.CENTER);
        pagesValue.setTypeface(StudioUi.medium());
        steps.addView(minus, new LinearLayout.LayoutParams(dp(48), dp(48)));
        steps.addView(pagesValue, new LinearLayout.LayoutParams(0, -2, 1));
        steps.addView(plus, new LinearLayout.LayoutParams(dp(48), dp(48)));
        pages.addView(steps, new LinearLayout.LayoutParams(-1, -2));
        // 1 → 8 hojas, then "Sin límite" as the top step.
        minus.setOnClickListener(v -> { d.maxPages = d.maxPages == 0 ? 8 : Math.max(1, d.maxPages - 1); paintPages(); BookletDesign.save(this, d); });
        plus.setOnClickListener(v -> { if (d.maxPages != 0) d.maxPages = d.maxPages >= 8 ? 0 : d.maxPages + 1; paintPages(); BookletDesign.save(this, d); });
        StudioUi.divider(paper);
        paper.addView(pages);
        paintPages();

        // Color.
        LinearLayout colorCard = StudioUi.section(list, "Color de títulos", null);
        // Ready colors, the codes you saved, and "+" to type any HEX code (it stays saved).
        CaptionColors.Row colors = new CaptionColors.Row(this, BookletDesign.COLORS, BookletDesign.COLOR_NAMES, "booklet",
                value -> { d.color = value; changed(); });
        colors.select(d.color);
        colors.setPadding(dp(8), dp(8), dp(8), dp(8));
        colorCard.addView(colors);

        // Letter: real names, each shown in its own style.
        LinearLayout fonts = StudioUi.section(list, "Letra", "Se verá así solo si la computadora o el teléfono que abre el Word tiene esa letra. Si no, Word pone una parecida.");
        java.util.List<TextView> marks = new java.util.ArrayList<>();
        String[] names = EditorialDocx.Design.FONT_WORD;
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            StudioUi.divider(fonts);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), 0, dp(16), 0);
            row.setMinimumHeight(dp(56));
            TextView name = new TextView(this);
            name.setText(names[i]); name.setTextSize(18); name.setTextColor(StudioUi.TEXT);
            name.setTypeface(preview(names[i]));
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            TextView mark = new TextView(this);
            row.addView(mark, new LinearLayout.LayoutParams(dp(24), dp(24)));
            marks.add(mark);
            row.setClickable(true);
            row.setOnClickListener(v -> { StudioUi.haptic(v, false); d.font = k; d.customFont = ""; changed(); paintFonts.run(); });
            StudioUi.pressable(row);
            fonts.addView(row);
        }
        StudioUi.item(fonts, "Otra letra…", "", () -> {
            EditText field = StudioUi.edit(this);
            field.setSingleLine(true); field.setHint("Nombre de la letra");
            field.setText(d.customFont);
            StudioUi.field(field);
            new Sheet(this).setTitle("Escribe el nombre exacto de la letra").setMessage("Como aparece en Word. Si la computadora no la tiene, Word pone una parecida.")
                    .setView(field).setNegativeButton("Cancelar", null)
                    .setPositiveButton("Usar", (x, w) -> { d.customFont = field.getText().toString().trim(); changed(); paintFonts.run(); }).show();
        });
        LinearLayout otherRow = (LinearLayout) fonts.getChildAt(fonts.getChildCount() - 1);
        paintFonts = () -> {
            boolean custom = d.customFont != null && !d.customFont.trim().isEmpty();
            for (int i = 0; i < marks.size(); i++) StudioUi.mark(marks.get(i), !custom && i == d.font);
            StudioUi.rowDetailIn(otherRow, custom ? "Usando: " + d.customFont : "Escribe el nombre de cualquier letra");
        };
        paintFonts.run();

        // Footer.
        LinearLayout foot = StudioUi.section(list, "Pie de página", null);
        EditText field = StudioUi.edit(this);
        field.setSingleLine(true); field.setText(d.footer);
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int b, int c, int e) { }
            public void onTextChanged(CharSequence s, int b, int c, int e) { }
            public void afterTextChanged(Editable s) { d.footer = s.toString(); changed(); }
        });
        StudioUi.fieldRow(foot, "Texto", "Sale abajo en cada hoja, junto al número de página.", field);

        // Done: saves and goes back to Ajustes with a soft fade.
        android.widget.Button save = new android.widget.Button(this);
        save.setText("Guardar diseño");
        StudioUi.button(save, true);
        StudioUi.pressable(save, true);
        save.setOnClickListener(v -> {
            BookletDesign.save(this, d);
            Snack.show(this, "Diseño guardado", null, null);
            v.postDelayed(this::close, 350);
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(52));
        sp.topMargin = dp(28);
        list.addView(save, sp);
    }

    private void close() {
        finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private TextView stepper(String label) {
        TextView t = new TextView(this);
        t.setText(label); t.setTextSize(20); t.setGravity(Gravity.CENTER); t.setTextColor(StudioUi.TEXT);
        t.setBackground(StudioUi.shape(this, StudioUi.SURFACE_HI, StudioUi.BORDER, 22));
        StudioUi.pressable(t);
        return t;
    }

    private void paintPages() { pagesValue.setText(d.maxPages == 0 ? "Sin límite" : d.maxPages + (d.maxPages == 1 ? " hoja" : " hojas")); }

    private void paintImageRows() {
        StudioUi.rowDetailIn(logoRow, d.logo == null ? "Sin logo · toca para elegir una imagen" : "Toca para cambiarlo o quitarlo");
        StudioUi.rowDetailIn(backRow, d.background == null ? "Sube tu diseño con marco (PNG, JPG o PDF). Va detrás del texto en cada hoja."
                : "Toca para cambiarlo o quitarlo");
    }

    private static Typeface preview(String font) {
        String f = font.toLowerCase(java.util.Locale.ROOT);
        if (f.contains("calibri") || f.contains("arial")) return Typeface.create("sans-serif", Typeface.NORMAL);
        if (f.contains("garamond") || f.contains("palatino") || f.contains("antiqua")) return Typeface.create("serif", Typeface.ITALIC);
        return Typeface.create("serif", Typeface.NORMAL);
    }

    private void logoMenu() {
        if (d.logo != null) new Sheet(this).setTitle("Logo").setItems(new CharSequence[]{"Cambiar imagen", "Quitar logo"}, (x, w) -> {
            if (w == 0) pick(PICK_LOGO, "image/*"); else { BookletDesign.removeLogo(this, d.id); reload(); }
        }).show();
        else pick(PICK_LOGO, "image/*");
    }

    private void reload() {
        BookletDesign.Design n = BookletDesign.load(this, d.id);
        d.logo = n.logo; d.logoW = n.logoW; d.logoH = n.logoH; d.background = n.background;
        page.reset();
        paintImageRows();
        page.invalidate();
    }

    private void pick(int request, String type) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType(type);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, request == PICK_LOGO ? "Elige tu logo" : "Elige tu hoja de diseño"), request);
    }
    private void pickBackground() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "application/pdf"});
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(i, "Elige tu hoja de diseño"), PICK_BACKGROUND);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        if (request == PICK_LOGO) {
            if (!BookletDesign.setLogo(this, d.id, uri)) Snack.show(this, "No se pudo usar esa imagen. Prueba con otra.", null, null);
            reload();
        } else if (request == PICK_BACKGROUND) {
            new Thread(() -> {
                boolean ok = BookletDesign.setBackground(this, d.id, uri);
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    if (!ok) { Snack.show(this, "No se pudo usar ese archivo. Prueba con una imagen o un PDF.", null, null); return; }
                    // A wide design means a landscape sheet.
                    BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(BookletDesign.backgroundFile(this, d.id).getAbsolutePath(), o);
                    if (o.outWidth > 0 && o.outHeight > 0) d.landscape = o.outWidth > o.outHeight * 1.05f;
                    BookletDesign.save(this, d);
                    reload();
                    Snack.show(this, "Ahora mueve las líneas punteadas para que el texto quede dentro del marco.", null, null);
                });
            }, "booklet-background").start();
        }
    }

    /** The page as it will print: background, guides for the text area, logo, sample text, footer. */
    static final class Page extends View {
        private final BookletDesign.Design d;
        private final Runnable saved;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap logo, background; private byte[] logoBytes, backBytes;
        private final RectF sheet = new RectF(), logoRect = new RectF();
        private final ScaleGestureDetector pinch;
        /** 0 none, 1 left, 2 right, 3 top, 4 bottom, 5 logo. */
        private int dragging;
        private float lastX, startScale = 1f, startW = 1f, startX, anchorX;
        private boolean anchorLeft;
        /** Holding a finger on the logo: change it or remove it. */
        Runnable onLongLogo;
        private float downX, downY;
        private final Runnable longPress = () -> {
            if (dragging != 5 && dragging != 6) return;
            dragging = 0;
            StudioUi.haptic(this, true);
            invalidate();
            if (onLongLogo != null) onLongLogo.run();
        };

        Page(Context c, BookletDesign.Design d, Runnable saved) {
            super(c); this.d = d; this.saved = saved;
            pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector g) {
                    if (d.logo == null) return false;
                    d.logoScale = Math.max(0.3f, Math.min(3f, d.logoScale * g.getScaleFactor()));
                    invalidate(); return true;
                }
            });
        }
        /** Forget the drawn images (also when one was removed: the old picture used to stay on the page). */
        void reset() { logoBytes = null; backBytes = null; logo = null; background = null; }

        private float px(float dpv) { return dpv * getResources().getDisplayMetrics().density; }

        private Typeface face(boolean bold) {
            Typeface base = preview(d.fontName());
            return Typeface.create(base, bold ? Typeface.BOLD : base.getStyle());
        }

        private void layoutSheet() {
            float ratio = (float) d.pageW() / d.pageH();
            float pad = px(12), maxH = getHeight() - pad * 2, maxW = getWidth() - pad * 2;
            float h = maxH, w = h * ratio;
            if (w > maxW) { w = maxW; h = w / ratio; }
            float left = (getWidth() - w) / 2f, top = (getHeight() - h) / 2f;
            sheet.set(left, top, left + w, top + h);
        }

        @Override protected void onDraw(Canvas c) {
            layoutSheet();
            float w = sheet.width(), h = sheet.height(), s = w / 300f;
            p.setStyle(Paint.Style.FILL); p.setColor(0x33000000);
            c.drawRect(sheet.left + 2 * s, sheet.top + 3 * s, sheet.right + 2 * s, sheet.bottom + 3 * s, p);
            p.setColor(0xffffffff); c.drawRect(sheet, p);
            if (d.background != backBytes) { backBytes = d.background; background = d.background == null ? null : decode(d.background, 1400); }
            if (background != null) c.drawBitmap(background, null, sheet, new Paint(Paint.FILTER_BITMAP_FLAG));
            float l = sheet.left + w * d.marginLeft, r = sheet.right - w * d.marginRight;
            float t = sheet.top + h * d.marginTop, b = sheet.bottom - h * d.marginBottom;
            float y = t + 4 * s;
            if (d.logo != logoBytes) { logoBytes = d.logo; logo = d.logo == null ? null : decode(d.logo, 700); }
            if (logo != null) {
                float textW = r - l;
                float lw = 1.3f * 1440f / d.pageW() * w * Math.max(0.3f, Math.min(3f, d.logoScale));
                float lh = lw * logo.getHeight() / logo.getWidth();
                float maxH = 1.1f * 1440f / d.pageW() * w * Math.max(0.3f, Math.min(3f, d.logoScale));
                if (lh > maxH) { lh = maxH; lw = lh * logo.getWidth() / logo.getHeight(); }
                if (lw > textW) { lh = lh * textW / lw; lw = textW; }
                float lx = l + (textW - lw) * Math.max(0f, Math.min(1f, d.logoX));
                logoRect.set(lx, y, lx + lw, y + lh);
                c.drawBitmap(logo, null, logoRect, p);
                // Frame with four corner handles: drag a corner out to enlarge, in to shrink.
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(px(1.2f)); p.setColor(StudioUi.ACCENT);
                c.drawRect(logoRect, p); p.setStyle(Paint.Style.FILL);
                float hr = px(dragging == 6 ? 7 : 5.5f);
                for (float[] k : new float[][]{{logoRect.left, logoRect.top}, {logoRect.right, logoRect.top}, {logoRect.left, logoRect.bottom}, {logoRect.right, logoRect.bottom}}) {
                    p.setColor(0xffffffff); c.drawCircle(k[0], k[1], hr + px(1.5f), p);
                    p.setColor(StudioUi.ACCENT); c.drawCircle(k[0], k[1], hr, p);
                }
                y += lh + 10 * s;
            } else { logoRect.setEmpty(); y += 6 * s; }
            c.save();
            c.clipRect(l, t, r, b);
            // The text reflows inside the margins (title and headings wrap); landscape uses two columns.
            float textW = r - l;
            android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(d.color); tp.setTypeface(face(true)); tp.setTextSize(Math.min(16 * s, textW / 9f));
            android.text.StaticLayout titleL = android.text.StaticLayout.Builder.obtain("La fuerza de la Emuná", 0, 21, tp, (int) Math.max(1, textW))
                    .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).build();
            c.save(); c.translate(l, y); titleL.draw(c); c.restore();
            y += titleL.getHeight() + 4 * s;
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xff6b6b6b); p.setTypeface(Typeface.create(face(false), Typeface.ITALIC)); p.setTextSize(Math.min(8 * s, textW / 16f));
            c.drawText("Parashat Vayetzé", (l + r) / 2f, y + p.getTextSize(), p); y += p.getTextSize() + 6 * s;
            p.setColor(d.color); p.setStrokeWidth(1.4f * s);
            c.drawLine((l + r) / 2f - Math.min(30 * s, textW / 4), y, (l + r) / 2f + Math.min(30 * s, textW / 4), y, p); y += 14 * s;
            p.setTextAlign(Paint.Align.LEFT);
            int cols = d.columnCount();
            float gap = cols > 1 ? 8 * s : 0, colW = (textW - gap * (cols - 1)) / cols, top0 = y;
            String[] heads = {"Una misión única", "La fuerza para cumplirla"};
            for (int col = 0; col < cols; col++) {
                float cx = l + col * (colW + gap), cy = top0;
                for (int sec = 0; cy < b - 10 * s; sec++) {
                    tp.setColor(d.color); tp.setTypeface(face(true)); tp.setTextSize(Math.min(10 * s, colW / 10f));
                    String hd = heads[(sec + col) % 2];
                    android.text.StaticLayout hl = android.text.StaticLayout.Builder.obtain(hd, 0, hd.length(), tp, (int) Math.max(1, colW)).build();
                    c.save(); c.translate(cx, cy); hl.draw(c); c.restore();
                    cy += hl.getHeight() + 2 * s;
                    p.setColor(d.color); p.setStrokeWidth(0.7f * s); c.drawLine(cx, cy, cx + colW, cy, p); cy += 8 * s;
                    p.setColor(0xffbfbfbf);
                    for (int k = 0; k < 6 && cy < b; k++) {
                        float end = k == 5 ? cx + colW * 0.6f : cx + colW;
                        c.drawRect(cx, cy - 3.5f * s, end, cy, p); cy += 8 * s;
                    }
                    cy += 10 * s;
                }
            }
            c.restore();
            p.setTextAlign(Paint.Align.CENTER); p.setColor(0xff8a8a8a); p.setTypeface(face(false)); p.setTextSize(7 * s);
            String f = d.footer == null || d.footer.trim().isEmpty() ? "1" : d.footer.trim() + "  ·  1";
            c.drawText(f, sheet.centerX(), sheet.bottom - Math.max(6 * s, h * d.marginBottom * 0.4f), p);
            // Guides: where the text may go.
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(px(1.5f)); p.setColor(StudioUi.ACCENT);
            p.setPathEffect(new DashPathEffect(new float[]{px(6), px(4)}, 0));
            c.drawRect(l, t, r, b, p);
            p.setPathEffect(null); p.setStyle(Paint.Style.FILL);
            float hr = px(dragging >= 1 && dragging <= 4 ? 8 : 6);
            c.drawCircle(l, (t + b) / 2f, dragging == 1 ? hr * 1.3f : hr, p);
            c.drawCircle(r, (t + b) / 2f, dragging == 2 ? hr * 1.3f : hr, p);
            c.drawCircle((l + r) / 2f, t, dragging == 3 ? hr * 1.3f : hr, p);
            c.drawCircle((l + r) / 2f, b, dragging == 4 ? hr * 1.3f : hr, p);
        }

        private static Bitmap decode(byte[] bytes, int max) {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= max) sample *= 2;
            BitmapFactory.Options real = new BitmapFactory.Options(); real.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, real);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            pinch.onTouchEvent(e);
            float x = e.getX(), y = e.getY();
            float w = sheet.width(), h = sheet.height();
            float l = sheet.left + w * d.marginLeft, r = sheet.right - w * d.marginRight;
            float t = sheet.top + h * d.marginTop, b = sheet.bottom - h * d.marginBottom;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    float near = px(22);
                    float[] dist = {Math.abs(x - l), Math.abs(x - r), Math.abs(y - t), Math.abs(y - b)};
                    boolean inV = y > t - near && y < b + near, inH = x > l - near && x < r + near;
                    int best = 0; float bestD = near;
                    for (int i = 0; i < 4; i++) {
                        boolean along = i < 2 ? inV : inH;
                        if (along && dist[i] < bestD) { bestD = dist[i]; best = i + 1; }
                    }
                    if (!logoRect.isEmpty()) {
                        float cr = px(26);
                        for (float[] k : new float[][]{{logoRect.left, logoRect.top}, {logoRect.right, logoRect.top}, {logoRect.left, logoRect.bottom}, {logoRect.right, logoRect.bottom}})
                            if (Math.hypot(x - k[0], y - k[1]) < cr) { best = 6; startScale = d.logoScale;
                                // The opposite side stays still; only the side you pull moves.
                                anchorLeft = k[0] > logoRect.centerX(); anchorX = anchorLeft ? logoRect.left : logoRect.right;
                                startW = logoRect.width(); startX = x; break; }
                    }
                    // Touching the logo moves the logo, even where it touches a margin line.
                    if (best != 6 && !logoRect.isEmpty() && logoRect.contains(x, y)) best = 5;
                    dragging = best; lastX = x; downX = x; downY = y;
                    removeCallbacks(longPress);
                    if (best == 5 || best == 6) postDelayed(longPress, android.view.ViewConfiguration.getLongPressTimeout());
                    if (best != 0) StudioUi.haptic(this, false);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (Math.hypot(x - downX, y - downY) > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()) removeCallbacks(longPress);
                    if (e.getPointerCount() > 1 || pinch.isInProgress()) { removeCallbacks(longPress); dragging = 0; invalidate(); return true; }
                    // Limits: the text always keeps at least 55% of the width and 55% of the height of the page.
                    float min = 0.02f, side = 0.25f, together = 0.45f;
                    switch (dragging) {
                        case 1: d.marginLeft = clamp((x - sheet.left) / w, min, d.symmetric ? together / 2 : Math.min(side, together - d.marginRight)); if (d.symmetric) d.marginRight = d.marginLeft; break;
                        case 2: d.marginRight = clamp((sheet.right - x) / w, min, d.symmetric ? together / 2 : Math.min(side, together - d.marginLeft)); if (d.symmetric) d.marginLeft = d.marginRight; break;
                        case 3: d.marginTop = clamp((y - sheet.top) / h, min, d.symmetric ? together / 2 : Math.min(side, together - d.marginBottom)); if (d.symmetric) d.marginBottom = d.marginTop; break;
                        case 4: d.marginBottom = clamp((sheet.bottom - y) / h, min, d.symmetric ? together / 2 : Math.min(side, together - d.marginTop)); if (d.symmetric) d.marginTop = d.marginBottom; break;
                        case 6: {
                            float textW = r - l;
                            float newW = clamp(startW + (anchorLeft ? x - startX : startX - x), px(18), textW);
                            d.logoScale = clamp(startScale * newW / startW, 0.3f, 3f);
                            float realW = startW * d.logoScale / startScale;
                            float left = anchorLeft ? anchorX : anchorX - realW;
                            float free = textW - realW;
                            if (free > 1) d.logoX = clamp((left - l) / free, 0f, 1f);
                            break;
                        }
                        case 5: {
                            float free = Math.max(1f, (r - l) - logoRect.width());
                            d.logoX = clamp(d.logoX + (x - lastX) / free, 0f, 1f);
                            lastX = x;
                            break;
                        }
                        default: return true;
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPress);
                    getParent().requestDisallowInterceptTouchEvent(false);
                    // Snap the logo to left / center / right when it is close.
                    if (dragging == 5) for (float snap : new float[]{0f, 0.5f, 1f}) if (Math.abs(d.logoX - snap) < 0.04f) d.logoX = snap;
                    dragging = 0;
                    saved.run();
                    invalidate();
                    return true;
                default: return true;
            }
        }
        private static float clamp(float v, float a, float b) { return Math.max(a, Math.min(b, v)); }
    }
}
