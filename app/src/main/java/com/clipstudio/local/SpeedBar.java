package com.clipstudio.local;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Speed from 1× to 2×: a wide track with a dot at each usual speed (1×, 1.25×, 1.5×, 1.75×, 2×) and its name under
 * it. Tap a name or a dot to jump there, or slide the thumb anywhere in between (steps of 0.05; 1.2× sounds natural).
 */
final class SpeedBar extends View {
    interface Listener { void changed(float speed, boolean done); }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            dot = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG), thumb = new Paint(Paint.ANTI_ALIAS_FLAG),
            ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float speed = 1f;
    private Listener listener;
    private float lastHaptic = -1;

    SpeedBar(Context c) {
        super(c);
        track.setColor(StudioUi.TRACK);
        fill.setColor(StudioUi.ACCENT);
        label.setTextSize(StudioUi.dp(c, 13));
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        thumb.setColor(0xffffffff);
        thumb.setShadowLayer(StudioUi.dp(c, 3), 0, StudioUi.dp(c, 1), 0x55000000);
        setLayerType(LAYER_TYPE_SOFTWARE, thumb);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f * c.getResources().getDisplayMetrics().density);
        ring.setColor(StudioUi.ACCENT);
        setContentDescription("Velocidad");
    }

    void listen(Listener l) { listener = l; }
    void set(float s) { speed = Math.max(1f, Math.min(2f, s)); invalidate(); }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), StudioUi.dp(getContext(), 70));
    }

    private float left() { return StudioUi.dp(getContext(), 22); }
    private float right() { return getWidth() - StudioUi.dp(getContext(), 22); }
    private float xOf(float s) { return left() + (right() - left()) * (s - 1f); }
    private float trackY() { return StudioUi.dp(getContext(), 24); }

    @Override protected void onDraw(Canvas c) {
        float y = trackY(), h = StudioUi.dp(getContext(), 3);
        float d = getResources().getDisplayMetrics().density, out = 10 * d;
        // The track reaches a little past 1× and 2×, so the end dots sit on it and show.
        c.drawRoundRect(left() - out, y - h, right() + out, y + h, h, h, track);
        c.drawRoundRect(left() - out, y - h, xOf(speed), y + h, h, h, fill);
        for (float p : ClipLook.SPEEDS) {
            float x = xOf(p);
            boolean on = Math.abs(p - speed) < 0.001f, passed = p <= speed;
            label.setColor(on ? StudioUi.ACCENT : StudioUi.MUTED);
            c.drawText(ClipLook.speedLabel(p), x, y + StudioUi.dp(getContext(), 34), label);
            if (on) continue;
            // A clear dot with an edge: white on the colored part, gray on the rest.
            dot.setStyle(Paint.Style.FILL);
            dot.setColor(passed ? 0xffffffff : StudioUi.SURFACE);
            c.drawCircle(x, y, 5.5f * d, dot);
            dot.setStyle(Paint.Style.STROKE); dot.setStrokeWidth(2 * d);
            dot.setColor(passed ? StudioUi.ACCENT : StudioUi.MUTED);
            c.drawCircle(x, y, 5.5f * d, dot);
        }
        float tx = xOf(speed), r = StudioUi.dp(getContext(), 13);
        c.drawCircle(tx, y, r, thumb);
        c.drawCircle(tx, y, r - 1.25f * getResources().getDisplayMetrics().density, ring);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // On the names: jump straight to that speed.
                if (e.getY() > trackY() + StudioUi.dp(getContext(), 14)) {
                    float best = 1f, dist = Float.MAX_VALUE;
                    for (float p : ClipLook.SPEEDS) { float d = Math.abs(xOf(p) - x); if (d < dist) { dist = d; best = p; } }
                    if (dist < StudioUi.dp(getContext(), 36)) { pick(best, true); StudioUi.haptic(this, false); return true; }
                }
                pick(fromX(x), false);
                return true;
            case MotionEvent.ACTION_MOVE:
                pick(fromX(x), false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pick(fromX(x), true);
                return true;
            default: return true;
        }
    }

    private float fromX(float x) {
        float f = (x - left()) / Math.max(1, right() - left());
        float s = Math.round((1f + Math.max(0, Math.min(1, f))) * 20f) / 20f;
        // Settles on a usual speed when passing close by.
        for (float p : ClipLook.SPEEDS) if (Math.abs(s - p) < 0.021f) return p;
        return s;
    }

    private void pick(float s, boolean done) {
        boolean changed = s != speed;
        speed = s;
        invalidate();
        if (changed) for (float p : ClipLook.SPEEDS) if (p == s && p != lastHaptic) { lastHaptic = p; StudioUi.haptic(this, false); }
        if (listener != null && (changed || done)) listener.changed(s, done);
    }
}
