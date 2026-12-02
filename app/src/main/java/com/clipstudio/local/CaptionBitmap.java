package com.clipstudio.local;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.text.Layout;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;

/** Renders one subtitle into a bitmap as wide as the video, every line centered. */
final class CaptionBitmap {
    static Bitmap draw(SpannableString text, int frameWidth, int textSize) {
        if (text == null || text.toString().trim().isEmpty()) {
            Bitmap empty = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
            empty.eraseColor(0);
            return empty;
        }
        TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        paint.setTextSize(textSize);
        paint.setColor(0xffffffff);
        int margin = Math.round(frameWidth * 0.05f);
        int width = frameWidth - 2 * margin;
        StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true).build();
        int pad = Math.round(textSize * 0.3f); // room for shadows and the "Pop" block
        Bitmap b = Bitmap.createBitmap(frameWidth, layout.getHeight() + 2 * pad, Bitmap.Config.ARGB_8888);
        b.eraseColor(0);
        Canvas c = new Canvas(b);
        c.translate(margin, pad);
        layout.draw(c);
        return b;
    }

    /** The hook title: big, white, shadowed, centered, wrapped within the frame. */
    static Bitmap title(String text, int frameWidth, int textSize, android.graphics.Typeface face) {
        TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        paint.setTextSize(textSize);
        paint.setColor(0xffffffff);
        paint.setTypeface(face != null ? face : android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL));
        paint.setShadowLayer(textSize * 0.12f, 0, textSize * 0.05f, 0xcc000000);
        int margin = Math.round(frameWidth * 0.08f);
        StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, frameWidth - 2 * margin)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0, 1.05f).build();
        int pad = Math.round(textSize * 0.4f);
        Bitmap b = Bitmap.createBitmap(frameWidth, layout.getHeight() + 2 * pad, Bitmap.Config.ARGB_8888);
        b.eraseColor(0);
        Canvas c = new Canvas(b);
        c.translate(margin, pad);
        layout.draw(c);
        return b;
    }
}
