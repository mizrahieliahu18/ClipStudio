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
}
