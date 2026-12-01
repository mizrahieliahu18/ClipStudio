package com.clipstudio.local;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Home illustration of what the app does: a class (sound wave) becomes a vertical clip and a written page. */
final class HeroArt extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;

    HeroArt(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        // Sound wave of the class, top left.
        float[] bars = {0.35f, 0.7f, 0.5f, 1f, 0.6f, 0.85f, 0.4f};
        float bx = 4 * d, mid = h * 0.30f, bw = 4 * d, gap = 4 * d;
        fill.setColor(StudioUi.ACCENT);
        for (int i = 0; i < bars.length; i++) {
            float bh = bars[i] * 22 * d, x = bx + i * (bw + gap);
            c.drawRoundRect(new RectF(x, mid - bh / 2, x + bw, mid + bh / 2), bw / 2, bw / 2, fill);
        }
        // Two soft arrows from the wave to the results.
        line.setColor(0x885ef0dd);
        line.setStrokeWidth(1.6f * d);
        line.setPathEffect(new android.graphics.DashPathEffect(new float[]{3 * d, 4 * d}, 0));
        float sx = bx + bars.length * (bw + gap) + 2 * d;
        Path p1 = new Path(); p1.moveTo(sx, mid); p1.cubicTo(sx + 18 * d, mid, sx + 14 * d, h * 0.18f, w * 0.52f, h * 0.18f);
        Path p2 = new Path(); p2.moveTo(sx, mid); p2.cubicTo(sx + 18 * d, mid, sx + 10 * d, h * 0.72f, w * 0.62f, h * 0.72f);
        c.drawPath(p1, line); c.drawPath(p2, line);
        line.setPathEffect(null);

        // Vertical clip: rounded frame, play button, caption pill.
        RectF clip = new RectF(w * 0.52f, h * 0.04f, w * 0.52f + 46 * d, h * 0.04f + 80 * d);
        fill.setColor(0xff1f3d39); c.drawRoundRect(clip, 10 * d, 10 * d, fill);
        line.setColor(0xaa5ef0dd); line.setStrokeWidth(1.2f * d); c.drawRoundRect(clip, 10 * d, 10 * d, line);
        float cx = clip.centerX(), cy = clip.top + clip.height() * 0.38f;
        fill.setColor(0x33ffffff); c.drawCircle(cx, cy, 10 * d, fill);
        Path play = new Path(); play.moveTo(cx - 3 * d, cy - 5 * d); play.lineTo(cx + 5 * d, cy); play.lineTo(cx - 3 * d, cy + 5 * d); play.close();
        fill.setColor(0xffffffff); c.drawPath(play, fill);
        fill.setColor(0xffffffff); c.drawRoundRect(new RectF(clip.left + 8 * d, clip.bottom - 20 * d, clip.right - 8 * d, clip.bottom - 15 * d), 3 * d, 3 * d, fill);
        fill.setColor(StudioUi.ACCENT); c.drawRoundRect(new RectF(clip.left + 12 * d, clip.bottom - 12 * d, clip.centerX() + 4 * d, clip.bottom - 8 * d), 2 * d, 2 * d, fill);

        // Written page, slightly rotated behind-right.
        c.save();
        c.rotate(6, w * 0.80f, h * 0.62f);
        RectF page = new RectF(w * 0.66f, h * 0.36f, w * 0.66f + 50 * d, h * 0.36f + 64 * d);
        fill.setColor(0xffeae6dc); c.drawRoundRect(page, 6 * d, 6 * d, fill);
        fill.setColor(0xff2b2b2b);
        c.drawRoundRect(new RectF(page.left + 8 * d, page.top + 9 * d, page.right - 14 * d, page.top + 13 * d), 2 * d, 2 * d, fill);
        fill.setColor(0xff9a958a);
        for (int i = 0; i < 5; i++) {
            float y = page.top + 21 * d + i * 7.5f * d;
            float right = i == 4 ? page.centerX() : page.right - 8 * d;
            c.drawRoundRect(new RectF(page.left + 8 * d, y, right, y + 2.6f * d), 1.3f * d, 1.3f * d, fill);
        }
        c.restore();
    }
}
