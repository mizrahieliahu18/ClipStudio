package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** How the printed folleto looks: logo, background sheet, margins, paper, color, letter and footer. Stays on this device. */
final class BookletDesign {
    static final String[] FONT_NAMES = EditorialDocx.Design.FONT_WORD;
    static final int[] COLORS = {0xff10253b, 0xff0b7e74, 0xff7a1f2b, 0xff926d35, 0xff2f5d3a, 0xff222222};
    static final String[] COLOR_NAMES = {"Azul noche", "Turquesa", "Vino", "Dorado", "Verde", "Negro"};

    /** The design data lives in EditorialDocx so the Word writer stays free of Android. */
    static final class Design extends EditorialDocx.Design {
        boolean symmetric = true;
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("booklet", Context.MODE_PRIVATE); }
    static File logoFile(Context c) { return new File(c.getFilesDir(), "booklet_logo.png"); }
    static File backgroundFile(Context c) { return new File(c.getFilesDir(), "booklet_background.jpg"); }

    static Design load(Context c) {
        SharedPreferences p = prefs(c);
        Design d = new Design();
        d.color = p.getInt("color", COLORS[0]);
        d.font = p.getInt("font", 0);
        d.customFont = p.getString("customFont", "");
        d.footer = p.getString("footer", "");
        d.logoX = p.getFloat("logoX", 0.5f);
        d.logoScale = p.getFloat("logoScale", 1f);
        d.paper = p.getInt("paper", 0);
        d.landscape = p.getBoolean("landscape", false);
        d.marginLeft = p.getFloat("mL", d.marginLeft);
        d.marginRight = p.getFloat("mR", d.marginRight);
        d.marginTop = p.getFloat("mT", d.marginTop);
        d.marginBottom = p.getFloat("mB", d.marginBottom);
        d.symmetric = p.getBoolean("symmetric", true);
        // Older versions allowed very wide margins: keep the text area at least 55% of the page.
        d.marginLeft = Math.min(0.25f, d.marginLeft); d.marginRight = Math.min(0.25f, d.marginRight);
        d.marginTop = Math.min(0.25f, d.marginTop); d.marginBottom = Math.min(0.25f, d.marginBottom);
        if (d.marginLeft + d.marginRight > 0.45f) { float k = 0.45f / (d.marginLeft + d.marginRight); d.marginLeft *= k; d.marginRight *= k; }
        if (d.marginTop + d.marginBottom > 0.45f) { float k = 0.45f / (d.marginTop + d.marginBottom); d.marginTop *= k; d.marginBottom *= k; }
        d.maxPages = p.getInt("maxPages", 0);
        d.columns = p.getInt("columns", 0);
        File f = logoFile(c);
        if (f.isFile()) {
            try {
                d.logo = java.nio.file.Files.readAllBytes(f.toPath());
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                d.logoW = o.outWidth; d.logoH = o.outHeight;
                if (d.logoW <= 0 || d.logoH <= 0) d.logo = null;
            } catch (Exception e) { d.logo = null; }
        }
        File b = backgroundFile(c);
        if (b.isFile()) {
            try { d.background = java.nio.file.Files.readAllBytes(b.toPath()); d.backgroundExt = "jpg"; }
            catch (Exception e) { d.background = null; }
        }
        return d;
    }

    static void save(Context c, Design d) {
        prefs(c).edit().putInt("color", d.color).putInt("font", d.font)
                .putString("customFont", d.customFont == null ? "" : d.customFont.trim())
                .putString("footer", d.footer == null ? "" : d.footer.trim())
                .putFloat("logoX", d.logoX).putFloat("logoScale", d.logoScale)
                .putInt("paper", d.paper).putBoolean("landscape", d.landscape)
                .putFloat("mL", d.marginLeft).putFloat("mR", d.marginRight).putFloat("mT", d.marginTop).putFloat("mB", d.marginBottom)
                .putBoolean("symmetric", d.symmetric).putInt("maxPages", d.maxPages).putInt("columns", d.columns).apply();
    }

    /** Copies the chosen picture as a small PNG (max 700 px), keeping transparency. */
    static boolean setLogo(Context c, Uri uri) {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            Bitmap b = BitmapFactory.decodeStream(in);
            if (b == null) return false;
            float k = Math.min(1f, 700f / Math.max(b.getWidth(), b.getHeight()));
            if (k < 1f) b = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
            try (FileOutputStream out = new FileOutputStream(logoFile(c))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
            return true;
        } catch (Exception e) { return false; }
    }

    static void removeLogo(Context c) { logoFile(c).delete(); }

    /**
     * The design sheet: a picture (PNG/JPG) or the first page of a PDF, kept as a JPG of at most 2000 px.
     * Transparent parts become white, like paper.
     */
    static boolean setBackground(Context c, Uri uri) {
        Bitmap b = null;
        try {
            String type = c.getContentResolver().getType(uri);
            if (type != null && type.contains("pdf")) {
                try (android.os.ParcelFileDescriptor fd = c.getContentResolver().openFileDescriptor(uri, "r");
                     android.graphics.pdf.PdfRenderer r = new android.graphics.pdf.PdfRenderer(fd)) {
                    if (r.getPageCount() == 0) return false;
                    try (android.graphics.pdf.PdfRenderer.Page page = r.openPage(0)) {
                        float k = 2000f / Math.max(page.getWidth(), page.getHeight());
                        b = Bitmap.createBitmap(Math.round(page.getWidth() * k), Math.round(page.getHeight() * k), Bitmap.Config.ARGB_8888);
                        b.eraseColor(0xffffffff);
                        page.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                    }
                }
            } else {
                try (InputStream in = c.getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in); }
                if (b == null) return false;
                float k = Math.min(1f, 2000f / Math.max(b.getWidth(), b.getHeight()));
                Bitmap flat = Bitmap.createBitmap(Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), Bitmap.Config.ARGB_8888);
                flat.eraseColor(0xffffffff);
                new android.graphics.Canvas(flat).drawBitmap(b, null, new android.graphics.Rect(0, 0, flat.getWidth(), flat.getHeight()),
                        new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                b = flat;
            }
            try (FileOutputStream out = new FileOutputStream(backgroundFile(c))) { b.compress(Bitmap.CompressFormat.JPEG, 88, out); }
            return true;
        } catch (Exception | OutOfMemoryError e) { return false; }
    }

    static void removeBackground(Context c) { backgroundFile(c).delete(); }
}
