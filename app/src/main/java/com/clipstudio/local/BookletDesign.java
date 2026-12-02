package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** How the printed folleto looks: logo, color, letter and footer. Stays on this device. */
final class BookletDesign {
    static final String[] FONT_NAMES = {"Clásica", "Elegante", "Moderna"};
    static final String[] FONT_WORD = {"Georgia", "Garamond", "Calibri"};
    static final int[] COLORS = {0xff10253b, 0xff0b7e74, 0xff7a1f2b, 0xff926d35, 0xff2f5d3a, 0xff222222};
    static final String[] COLOR_NAMES = {"Azul noche", "Turquesa", "Vino", "Dorado", "Verde", "Negro"};

    /** Plain data so the Word writer can be tested without Android. */
    static final class Design {
        int color = COLORS[0];
        int font = 0;
        String footer = "";
        byte[] logo;        // PNG, or null
        int logoW, logoH;   // pixels
        String hex() { return String.format("%06X", color & 0xffffff); }
        String fontName() { return FONT_WORD[Math.max(0, Math.min(FONT_WORD.length - 1, font))]; }
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("booklet", Context.MODE_PRIVATE); }
    static File logoFile(Context c) { return new File(c.getFilesDir(), "booklet_logo.png"); }

    static Design load(Context c) {
        SharedPreferences p = prefs(c);
        Design d = new Design();
        d.color = p.getInt("color", COLORS[0]);
        d.font = p.getInt("font", 0);
        d.footer = p.getString("footer", "");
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
        return d;
    }

    static void save(Context c, Design d) {
        prefs(c).edit().putInt("color", d.color).putInt("font", d.font).putString("footer", d.footer == null ? "" : d.footer.trim()).apply();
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
}
