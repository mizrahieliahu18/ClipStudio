package com.clipstudio.local;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * One large drawing per tutorial page, showing what the text explains:
 * 0 = a vertical clip with subtitles, 1 = the class as a written page, 2 = the Gemini spark writing.
 * Drawn in code so it follows the light/dark theme and stays sharp on every screen.
 */
final class OnboardingArt extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int page;

    OnboardingArt(Context c) { super(c); }

    void page(int index) { page = index; invalidate(); }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float size = Math.min(w, h);
        float cx = w / 2f, cy = h / 2f;
        // Soft accent glow behind every drawing.
        p.setStyle(Paint.Style.FILL);
        p.setColor((StudioUi.ACCENT & 0x00ffffff) | (StudioUi.LIGHT ? 0x22000000 : 0x26000000));
        canvas.drawCircle(cx, cy, size * 0.46f, p);
        if (page == 0) clip(canvas, cx, cy, size);
        else if (page == 1) document(canvas, cx, cy, size);
        else if (page == 2) spark(canvas, cx, cy, size);
        else archive(canvas, cx, cy, size);
    }

    private void round(Canvas c, float l, float t, float r, float b, float rad, int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        c.drawRoundRect(new RectF(l, t, r, b), rad, rad, p);
    }

    /** A phone-shaped vertical clip: speaker silhouette, subtitle block, play button, two clips behind. */
    private void clip(Canvas c, float cx, float cy, float s) {
        float ph = s * 0.78f, pw = ph * 9f / 16f;
        // Two smaller clips fanned out behind.
        for (int side = -1; side <= 1; side += 2) {
            c.save();
            c.rotate(side * 10f, cx, cy);
            round(c, cx - pw / 2f + side * pw * 0.42f, cy - ph / 2f + dp(10), cx + pw / 2f + side * pw * 0.42f, cy + ph / 2f - dp(10), dp(16),
                    StudioUi.LIGHT ? 0xffd9dde3 : 0xff2a2a2e);
            c.restore();
        }
        float l = cx - pw / 2f, t = cy - ph / 2f, r = cx + pw / 2f, b = cy + ph / 2f;
        round(c, l, t, r, b, dp(18), 0xff1d2530);
        // Background of the "video": warm room light.
        round(c, l + dp(5), t + dp(5), r - dp(5), b - dp(5), dp(14), 0xff3b4656);
        // Speaker.
        p.setColor(0xff0f141b);
        c.drawCircle(cx, t + ph * 0.36f, pw * 0.13f, p);
        c.drawRoundRect(new RectF(cx - pw * 0.26f, t + ph * 0.47f, cx + pw * 0.26f, b - dp(5)), dp(26), dp(26), p);
        // Subtitle block.
        float sy = t + ph * 0.66f;
        round(c, l + pw * 0.12f, sy, r - pw * 0.12f, sy + ph * 0.1f, dp(6), 0xe6000000);
        round(c, l + pw * 0.2f, sy + ph * 0.025f, cx + pw * 0.05f, sy + ph * 0.045f, dp(3), 0xffffffff);
        round(c, cx + pw * 0.08f, sy + ph * 0.025f, r - pw * 0.2f, sy + ph * 0.045f, dp(3), StudioUi.ACCENT);
        round(c, l + pw * 0.28f, sy + ph * 0.06f, r - pw * 0.28f, sy + ph * 0.08f, dp(3), 0xffffffff);
        // Play badge.
        p.setColor(StudioUi.ACCENT);
        float bx = r - dp(4), by = t + dp(4), br = pw * 0.16f;
        c.drawCircle(bx, by, br, p);
        Path tri = new Path();
        tri.moveTo(bx - br * 0.3f, by - br * 0.42f); tri.lineTo(bx + br * 0.45f, by); tri.lineTo(bx - br * 0.3f, by + br * 0.42f); tri.close();
        p.setColor(StudioUi.ON_ACCENT); c.drawPath(tri, p);
    }

    /** A printed page with a title, paragraphs and a heading, with a Word badge. */
    private void document(Canvas c, float cx, float cy, float s) {
        float ph = s * 0.8f, pw = ph * 0.72f;
        float l = cx - pw / 2f, t = cy - ph / 2f, r = cx + pw / 2f, b = cy + ph / 2f;
        // A second page behind.
        c.save(); c.rotate(-7f, cx, cy);
        round(c, l + dp(12), t + dp(6), r + dp(12), b + dp(6), dp(10), StudioUi.LIGHT ? 0xffd9dde3 : 0xff2a2a2e);
        c.restore();
        round(c, l, t, r, b, dp(10), 0xfffbfaf7);
        float m = pw * 0.12f, y = t + ph * 0.12f, line = ph * 0.028f;
        round(c, l + m, y, r - m * 2.2f, y + line * 1.6f, dp(3), 0xff1d2530); // title
        y += ph * 0.1f;
        for (int block = 0; block < 2; block++) {
            for (int i = 0; i < 4; i++) {
                float end = i == 3 ? cx : r - m;
                round(c, l + m, y, end, y + line, dp(2), 0xff9aa1ab);
                y += line * 2.1f;
            }
            y += line * 1.2f;
            if (block == 0) { round(c, l + m, y, cx + pw * 0.05f, y + line * 1.3f, dp(3), StudioUi.ACCENT); y += line * 2.6f; }
        }
        // Word badge.
        float bs = pw * 0.34f, bl = r - bs * 0.6f, bt = b - bs * 0.75f;
        round(c, bl, bt, bl + bs, bt + bs, dp(10), 0xff2b579a);
        p.setColor(0xffffffff); p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(true);
        p.setTextSize(bs * 0.62f);
        c.drawText("W", bl + bs / 2f, bt + bs * 0.72f, p);
        p.setFakeBoldText(false);
    }

    /** The Gemini spark turning loose words into neat lines. */
    private void spark(Canvas c, float cx, float cy, float s) {
        float r = s * 0.2f, sx = cx, sy = cy - s * 0.14f;
        Path star = new Path();
        star.moveTo(sx, sy - r);
        star.quadTo(sx, sy, sx + r, sy);
        star.quadTo(sx, sy, sx, sy + r);
        star.quadTo(sx, sy, sx - r, sy);
        star.quadTo(sx, sy, sx, sy - r);
        star.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new android.graphics.LinearGradient(sx - r, sy - r, sx + r, sy + r,
                new int[]{0xff4f8cf7, 0xff9b6cf0, StudioUi.ACCENT}, null, android.graphics.Shader.TileMode.CLAMP));
        c.drawPath(star, p);
        p.setShader(null);
        // Small sparkles.
        p.setColor(StudioUi.ACCENT);
        c.drawCircle(sx + r * 1.3f, sy - r * 0.9f, dp(5), p);
        c.drawCircle(sx - r * 1.4f, sy + r * 0.5f, dp(4), p);
        // Neat lines it writes.
        float top = cy + s * 0.16f, w = s * 0.62f, line = s * 0.032f;
        int text = StudioUi.LIGHT ? 0xff9aa1ab : 0xff5c6370;
        for (int i = 0; i < 3; i++) {
            float end = cx + w / 2f - (i == 2 ? w * 0.35f : 0);
            round(c, cx - w / 2f, top + i * line * 2.2f, end, top + i * line * 2.2f + line, dp(3), i == 0 ? StudioUi.TEXT : text);
        }
    }

    /** A project card with its ⋮ menu open and «Archivar proyecto» marked. */
    private void archive(Canvas c, float cx, float cy, float s) {
        float cw = s * 0.82f, ch = s * 0.34f;
        float l = cx - cw / 2f, t = cy - s * 0.36f, r = cx + cw / 2f, b = t + ch;
        int card = StudioUi.LIGHT ? 0xffffffff : 0xff1c1c1e, line = StudioUi.LIGHT ? 0xff9aa1ab : 0xff5c6370;
        round(c, l, t, r, b, dp(16), card);
        // Cover picture and two lines of text.
        round(c, l + dp(10), t + dp(10), l + cw * 0.36f, b - dp(10), dp(10), 0xff3b4656);
        p.setColor(0xff0f141b);
        float px = l + cw * 0.2f;
        c.drawCircle(px, t + ch * 0.42f, ch * 0.11f, p);
        c.drawRoundRect(new RectF(px - ch * 0.2f, t + ch * 0.58f, px + ch * 0.2f, b - dp(10)), dp(10), dp(10), p);
        float tx = l + cw * 0.42f;
        round(c, tx, t + ch * 0.3f, r - cw * 0.2f, t + ch * 0.3f + dp(7), dp(3), StudioUi.TEXT);
        round(c, tx, t + ch * 0.55f, r - cw * 0.3f, t + ch * 0.55f + dp(6), dp(3), line);
        // The ⋮ button, pressed.
        float dx = r - cw * 0.08f, dy = t + ch * 0.38f;
        p.setColor((StudioUi.ACCENT & 0x00ffffff) | 0x44000000);
        c.drawCircle(dx, dy + dp(4), dp(16), p);
        p.setColor(StudioUi.TEXT);
        for (int i = -1; i <= 1; i++) c.drawCircle(dx, dy + dp(4) + i * dp(6), dp(2.4f), p);
        // The menu below it, with «Archivar proyecto» highlighted.
        float ml = cx - cw * 0.08f, mt = b + dp(10), mr = r, row = s * 0.09f;
        round(c, ml, mt, mr, mt + row * 4 + dp(12), dp(14), card);
        for (int i = 0; i < 4; i++) {
            float y = mt + dp(6) + i * row;
            if (i == 2) round(c, ml + dp(6), y, mr - dp(6), y + row, dp(10), (StudioUi.ACCENT & 0x00ffffff) | 0x33000000);
            round(c, ml + dp(16), y + row * 0.4f, i == 2 ? mr - dp(22) : mr - (i + 2) * dp(14), y + row * 0.6f, dp(3), i == 2 ? StudioUi.ACCENT : line);
        }
        // A finger pointing at it.
        p.setColor(StudioUi.ACCENT);
        float fy = mt + dp(6) + row * 2.5f;
        c.drawCircle(ml - dp(14), fy, dp(7), p);
        c.drawRoundRect(new RectF(ml - dp(40), fy - dp(3), ml - dp(14), fy + dp(3)), dp(3), dp(3), p);
    }
}
