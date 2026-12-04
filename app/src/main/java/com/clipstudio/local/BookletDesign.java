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
        String id = DEFAULT;
        String name = "Mi folleto";
    }

    /**
     * Several saved designs ("La fuerza de la Emuná", "Parashá"…), each with its own logo, sheet and settings.
     * The first one keeps the original storage, so nothing made before is lost.
     */
    static final String DEFAULT = "default";
    private static SharedPreferences registry(Context c) { return c.getSharedPreferences("booklets", Context.MODE_PRIVATE); }
    private static SharedPreferences prefs(Context c, String id) {
        return c.getSharedPreferences(DEFAULT.equals(id) ? "booklet" : "booklet_" + id, Context.MODE_PRIVATE);
    }
    static File logoFile(Context c) { return logoFile(c, active(c)); }
    static File backgroundFile(Context c) { return backgroundFile(c, active(c)); }
    static File logoFile(Context c, String id) { return new File(c.getFilesDir(), DEFAULT.equals(id) ? "booklet_logo.png" : "booklet_logo_" + id + ".png"); }
    static File backgroundFile(Context c, String id) { return new File(c.getFilesDir(), DEFAULT.equals(id) ? "booklet_background.jpg" : "booklet_background_" + id + ".jpg"); }

    /** Saved designs, in order: [id, name]. */
    static java.util.List<String[]> list(Context c) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(registry(c).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(new String[]{a.getJSONObject(i).getString("id"), a.getJSONObject(i).getString("name")});
        } catch (Exception ignored) { }
        if (out.isEmpty()) out.add(new String[]{DEFAULT, "Mi folleto"});
        return out;
    }
    private static void store(Context c, java.util.List<String[]> l) {
        org.json.JSONArray a = new org.json.JSONArray();
        try { for (String[] x : l) a.put(new org.json.JSONObject().put("id", x[0]).put("name", x[1])); } catch (Exception ignored) { }
        registry(c).edit().putString("list", a.toString()).apply();
    }
    static String active(Context c) {
        String id = registry(c).getString("active", DEFAULT);
        for (String[] x : list(c)) if (x[0].equals(id)) return id;
        return list(c).get(0)[0];
    }
    static void setActive(Context c, String id) { registry(c).edit().putString("active", id).apply(); }
    static String name(Context c, String id) { for (String[] x : list(c)) if (x[0].equals(id)) return x[1]; return "Mi folleto"; }
    /** A new design, starting as a copy of {@code from} (logo, sheet and settings). */
    static String create(Context c, String name, String from) {
        String id = Long.toString(System.currentTimeMillis(), 36);
        Design d = load(c, from);
        d.id = id; d.name = name;
        save(c, d);
        copy(logoFile(c, from), logoFile(c, id));
        copy(backgroundFile(c, from), backgroundFile(c, id));
        java.util.List<String[]> l = list(c); l.add(new String[]{id, name}); store(c, l);
        return id;
    }
    static void rename(Context c, String id, String name) {
        java.util.List<String[]> l = list(c);
        for (String[] x : l) if (x[0].equals(id)) x[1] = name;
        store(c, l);
    }
    static void delete(Context c, String id) {
        java.util.List<String[]> l = list(c);
        if (l.size() <= 1) return;
        l.removeIf(x -> x[0].equals(id)); store(c, l);
        prefs(c, id).edit().clear().apply();
        logoFile(c, id).delete(); backgroundFile(c, id).delete();
        if (id.equals(registry(c).getString("active", DEFAULT))) setActive(c, l.get(0)[0]);
    }
    private static void copy(File a, File b) {
        if (!a.isFile()) { b.delete(); return; }
        try { java.nio.file.Files.copy(a.toPath(), b.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) { }
    }

    static Design load(Context c) { return load(c, active(c)); }
    /** The design with this id, or the active one if it no longer exists. */
    static Design load(Context c, String id) {
        boolean known = false;
        for (String[] x : list(c)) if (x[0].equals(id)) known = true;
        if (id == null || id.isEmpty() || !known) id = active(c);
        SharedPreferences p = prefs(c, id);
        Design d = new Design();
        d.id = id; d.name = name(c, id);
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
        // Counts up from 2 pages; "Sin límite" comes after 8 (0 = no limit).
        d.maxPages = p.getInt("pages", 2);
        d.columns = p.getInt("columns", 0);
        File f = logoFile(c, id);
        if (f.isFile() && !p.getBoolean("logoTrimmed", false)) { trim(f); p.edit().putBoolean("logoTrimmed", true).apply(); }
        if (f.isFile()) {
            try {
                d.logo = java.nio.file.Files.readAllBytes(f.toPath());
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                d.logoW = o.outWidth; d.logoH = o.outHeight;
                if (d.logoW <= 0 || d.logoH <= 0) d.logo = null;
            } catch (Exception e) { d.logo = null; }
        }
        File b = backgroundFile(c, id);
        if (b.isFile()) {
            try { d.background = java.nio.file.Files.readAllBytes(b.toPath()); d.backgroundExt = "jpg"; }
            catch (Exception e) { d.background = null; }
        }
        return d;
    }

    static void save(Context c, Design d) {
        prefs(c, d.id).edit().putInt("color", d.color).putInt("font", d.font)
                .putString("customFont", d.customFont == null ? "" : d.customFont.trim())
                .putString("footer", d.footer == null ? "" : d.footer.trim())
                .putFloat("logoX", d.logoX).putFloat("logoScale", d.logoScale)
                .putInt("paper", d.paper).putBoolean("landscape", d.landscape)
                .putFloat("mL", d.marginLeft).putFloat("mR", d.marginRight).putFloat("mT", d.marginTop).putFloat("mB", d.marginBottom)
                .putBoolean("symmetric", d.symmetric).putInt("pages", d.maxPages).putInt("columns", d.columns).apply();
    }

    /** Copies the chosen picture as a small PNG (max 700 px), keeping transparency. */
    static boolean setLogo(Context c, Uri uri) { return setLogo(c, active(c), uri); }
    static boolean setLogo(Context c, String id, Uri uri) {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            Bitmap b = BitmapFactory.decodeStream(in);
            if (b == null) return false;
            float k = Math.min(1f, 700f / Math.max(b.getWidth(), b.getHeight()));
            if (k < 1f) b = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
            b = cropped(b);
            try (FileOutputStream out = new FileOutputStream(logoFile(c, id))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
            prefs(c, id).edit().putBoolean("logoTrimmed", true).apply();
            return true;
        } catch (Exception e) { return false; }
    }

    static void removeLogo(Context c, String id) { logoFile(c, id).delete(); }

    /** Cuts away empty (transparent or white) borders, so the frame on the page hugs the logo itself. */
    static Bitmap cropped(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        int l = w, t = h, r = -1, bo = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = px[y * w + x];
            int a = p >>> 24, rr = (p >> 16) & 255, gg = (p >> 8) & 255, bb = p & 255;
            boolean empty = a < 16 || (rr > 245 && gg > 245 && bb > 245);
            if (!empty) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bo) bo = y; }
        }
        if (r < l || bo < t) return b;
        int pad = Math.max(2, Math.min(w, h) / 50);
        l = Math.max(0, l - pad); t = Math.max(0, t - pad); r = Math.min(w - 1, r + pad); bo = Math.min(h - 1, bo + pad);
        if (l == 0 && t == 0 && r == w - 1 && bo == h - 1) return b;
        return Bitmap.createBitmap(b, l, t, r - l + 1, bo - t + 1);
    }
    private static void trim(File f) {
        try {
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b == null) return;
            Bitmap c = cropped(b);
            if (c != b) try (FileOutputStream out = new FileOutputStream(f)) { c.compress(Bitmap.CompressFormat.PNG, 100, out); }
        } catch (Exception | OutOfMemoryError ignored) { }
    }

    /**
     * The design sheet: a picture (PNG/JPG) or the first page of a PDF, kept as a JPG of at most 2000 px.
     * Transparent parts become white, like paper.
     */
    static boolean setBackground(Context c, String id, Uri uri) { return setBackground(c, uri, backgroundFile(c, id)); }
    static boolean setBackground(Context c, Uri uri) { return setBackground(c, uri, backgroundFile(c)); }
    private static boolean setBackground(Context c, Uri uri, File target) {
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
            try (FileOutputStream out = new FileOutputStream(target)) { b.compress(Bitmap.CompressFormat.JPEG, 88, out); }
            return true;
        } catch (Exception | OutOfMemoryError e) { return false; }
    }

    static void removeBackground(Context c, String id) { backgroundFile(c, id).delete(); }
}
