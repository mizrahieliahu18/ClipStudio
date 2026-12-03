package com.clipstudio.local;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Ajustes › Diseño del folleto: a live page preview with logo, color, letter and footer. */
final class BookletEditor {
    static final int PICK_LOGO = 91;
    private static Runnable onLogo;

    static void open(Activity a) {
        BookletDesign.Design d = BookletDesign.load(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        Page page = new Page(a, d);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 300));
        box.addView(page, pp);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(StudioUi.shape(a, StudioUi.SURFACE_HI, 0, 18));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = StudioUi.dp(a, 14);
        box.addView(card, cp);

        String[] logoLabel = {d.logo == null ? "Elegir imagen" : "Cambiar o quitar"};
        StudioUi.item(card, "Logo", d.logo == null ? "Sin logo. Toca para elegir una imagen." : "Arriba del título.", () -> {
            if (BookletDesign.logoFile(a).isFile()) {
                new Sheet(a).setTitle("Logo").setItems(new CharSequence[]{"Cambiar imagen", "Quitar logo"}, (x, w) -> {
                    if (w == 0) pick(a, () -> { reload(a, d); page.invalidate(); });
                    else { BookletDesign.removeLogo(a); reload(a, d); page.invalidate(); }
                }).show();
            } else pick(a, () -> { reload(a, d); page.invalidate(); });
        });

        // Colors
        LinearLayout colors = new LinearLayout(a);
        colors.setPadding(StudioUi.dp(a, 16), StudioUi.dp(a, 8), StudioUi.dp(a, 16), StudioUi.dp(a, 14));
        colors.setGravity(Gravity.CENTER_VERTICAL);
        TextView colorTitle = new TextView(a);
        colorTitle.setText("Color"); colorTitle.setTextSize(16); colorTitle.setTextColor(StudioUi.TEXT);
        colorTitle.setPadding(StudioUi.dp(a, 16), StudioUi.dp(a, 12), 0, 0);
        card.addView(colorTitle);
        View[] dots = new View[BookletDesign.COLORS.length];
        Runnable paintDots = () -> {
            for (int i = 0; i < dots.length; i++) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                g.setColor(BookletDesign.COLORS[i]);
                if (BookletDesign.COLORS[i] == d.color) g.setStroke(StudioUi.dp(a, 3), StudioUi.TEXT);
                else g.setStroke(StudioUi.dp(a, 1), StudioUi.BORDER); // dark swatches stay visible in dark mode
                dots[i].setBackground(g);
            }
        };
        for (int i = 0; i < dots.length; i++) {
            final int k = i;
            View v = new View(a);
            v.setContentDescription(BookletDesign.COLOR_NAMES[i]);
            v.setOnClickListener(x -> { d.color = BookletDesign.COLORS[k]; BookletDesign.save(a, d); paintDots.run(); page.invalidate(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, StudioUi.dp(a, 40), 1);
            lp.leftMargin = lp.rightMargin = StudioUi.dp(a, 5);
            colors.addView(v, lp);
            dots[i] = v;
        }
        paintDots.run();
        card.addView(colors);

        StudioUi.choice(card, "Letra", null, BookletDesign.FONT_NAMES, d.font,
                i -> { d.font = i; BookletDesign.save(a, d); page.invalidate(); });

        LinearLayout foot = new LinearLayout(a);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setPadding(StudioUi.dp(a, 16), StudioUi.dp(a, 12), StudioUi.dp(a, 16), StudioUi.dp(a, 16));
        TextView ft = new TextView(a);
        ft.setText("Pie de página"); ft.setTextSize(16); ft.setTextColor(StudioUi.TEXT);
        foot.addView(ft);
        TextView fd = new TextView(a);
        fd.setText("Sale abajo en cada hoja, junto al número de página.");
        fd.setTextSize(13); fd.setTextColor(StudioUi.MUTED); fd.setPadding(0, StudioUi.dp(a, 2), 0, StudioUi.dp(a, 8));
        foot.addView(fd);
        EditText field = StudioUi.edit(a);
        field.setSingleLine(true); field.setText(d.footer); field.setHint("Ej.: nombre de tu kehilá");
        StudioUi.field(field);
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int b, int c, int e) { }
            public void onTextChanged(CharSequence s, int b, int c, int e) { }
            public void afterTextChanged(Editable s) { d.footer = s.toString(); BookletDesign.save(a, d); page.invalidate(); }
        });
        foot.addView(field, new LinearLayout.LayoutParams(-1, -2));
        card.addView(foot);

        new Sheet(a).setTitle("Diseño del folleto").setView(box).setPositiveButton("Listo", null).show();
    }

    private static void reload(Context c, BookletDesign.Design d) {
        BookletDesign.Design n = BookletDesign.load(c);
        d.logo = n.logo; d.logoW = n.logoW; d.logoH = n.logoH;
    }

    private static void pick(Activity a, Runnable done) {
        onLogo = done;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        a.startActivityForResult(Intent.createChooser(i, "Elige tu logo"), PICK_LOGO);
    }

    /** Called from the activity's onActivityResult. */
    static void picked(Activity a, android.net.Uri uri) {
        if (uri == null) return;
        if (!BookletDesign.setLogo(a, uri)) { Snack.show(a, "No se pudo usar esa imagen. Prueba con otra.", null, null); return; }
        if (onLogo != null) onLogo.run();
        onLogo = null;
    }

    /** A small A5 page drawn the same way the Word comes out. */
    static final class Page extends View {
        private final BookletDesign.Design d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap logo; private byte[] logoBytes;

        Page(Context c, BookletDesign.Design d) { super(c); this.d = d; }

        private Typeface face(boolean bold) {
            Typeface base = d.font == 2 ? Typeface.SANS_SERIF : Typeface.SERIF;
            return Typeface.create(base, bold ? Typeface.BOLD : (d.font == 1 ? Typeface.ITALIC : Typeface.NORMAL));
        }

        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = h * 8391f / 11906f;
            float left = (getWidth() - w) / 2f, s = w / 300f;
            RectF sheet = new RectF(left, 0, left + w, h);
            p.setStyle(Paint.Style.FILL); p.setColor(0x22000000);
            c.drawRoundRect(new RectF(sheet.left + 2 * s, sheet.top + 3 * s, sheet.right + 2 * s, sheet.bottom + 3 * s), 6 * s, 6 * s, p);
            p.setColor(0xffffffff); c.drawRoundRect(sheet, 6 * s, 6 * s, p);
            float x = left + 28 * s, right = left + w - 28 * s, y = 26 * s;
            if (d.logo != logoBytes) { logoBytes = d.logo; logo = d.logo == null ? null : BitmapFactory.decodeByteArray(d.logo, 0, d.logo.length); }
            if (logo != null) {
                float lh = 42 * s, lw = lh * logo.getWidth() / logo.getHeight();
                if (lw > 120 * s) { lw = 120 * s; lh = lw * logo.getHeight() / logo.getWidth(); }
                c.drawBitmap(logo, null, new RectF(left + (w - lw) / 2, y, left + (w + lw) / 2, y + lh), p);
                y += lh + 14 * s;
            } else y += 8 * s;
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(d.color); p.setTypeface(face(true)); p.setTextSize(20 * s);
            c.drawText("La fuerza de la Emuná", left + w / 2, y + 16 * s, p); y += 30 * s;
            p.setColor(0xff6b6b6b); p.setTypeface(Typeface.create(face(false), Typeface.ITALIC)); p.setTextSize(9 * s);
            c.drawText("Parashat Vayetzé", left + w / 2, y, p); y += 12 * s;
            p.setColor(d.color); p.setStrokeWidth(1.6f * s);
            c.drawLine(left + w / 2 - 40 * s, y, left + w / 2 + 40 * s, y, p); y += 22 * s;
            p.setTextAlign(Paint.Align.LEFT);
            for (int sec = 0; sec < 2 && y < h - 60 * s; sec++) {
                p.setColor(d.color); p.setTypeface(face(true)); p.setTextSize(12 * s);
                c.drawText(sec == 0 ? "Una misión única" : "La fuerza para cumplirla", x, y, p); y += 5 * s;
                p.setStrokeWidth(0.8f * s); c.drawLine(x, y, right, y, p); y += 13 * s;
                p.setColor(0xffcfcfcf);
                for (int l = 0; l < 6 && y < h - 40 * s; l++) {
                    float end = l == 5 ? x + (right - x) * 0.6f : right;
                    c.drawRoundRect(new RectF(x, y - 4 * s, end, y), 2 * s, 2 * s, p); y += 9 * s;
                }
                y += 12 * s;
            }
            p.setTextAlign(Paint.Align.CENTER); p.setColor(0xff8a8a8a); p.setTypeface(face(false)); p.setTextSize(8 * s);
            String f = d.footer == null || d.footer.trim().isEmpty() ? "1" : d.footer.trim() + "  ·  1";
            c.drawText(f, left + w / 2, h - 14 * s, p);
        }
    }
}
