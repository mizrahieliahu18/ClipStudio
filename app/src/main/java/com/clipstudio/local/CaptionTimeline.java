package com.clipstudio.local;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.List;

/**
 * The subtitles as a strip under a ruler of seconds, like a video editor: each phrase is a block with
 * its own text, as long as it lasts. Opens showing the whole clip; pinch to zoom in, swipe to move,
 * drag the edge between two phrases to move where one ends and the next starts, tap a phrase to hear
 * and edit it, tap the ruler to jump there. The red line is where the video is.
 */
final class CaptionTimeline extends View {
    interface Listener { void edit(int index); }

    private final CaptionEditor.Host host;
    private final Listener listener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final OverScroller scroller;
    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    private List<Captions.Cue> cues = new ArrayList<>();
    private double duration = 1, viewStart = 0;
    /** Pixels per second; 0 = not laid out yet (fit the whole clip). */
    private float pps = 0;
    private double playhead = 0;
    /** Edge being dragged: cue index and which side (0 start, 1 end); -1 none. */
    private int dragCue = -1, dragSide = 0;
    private boolean userMoved;

    CaptionTimeline(Context c, CaptionEditor.Host host, Listener listener) {
        super(c);
        this.host = host;
        this.listener = listener;
        scroller = new OverScroller(c);
        tp.setTextSize(StudioUi.dp(c, 13));
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { scroller.forceFinished(true); return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (dragCue >= 0) return false;
                viewStart = clampStart(viewStart + dx / pps);
                userMoved = true;
                invalidate();
                return true;
            }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (dragCue >= 0) return false;
                scroller.fling((int) (viewStart * pps), 0, (int) -vx, 0, 0, (int) Math.max(0, maxStart() * pps), 0, 0);
                userMoved = true;
                postInvalidateOnAnimation();
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                double t = timeAt(e.getX());
                if (e.getY() < rulerHeight()) { host.seek(Math.max(0, Math.min(duration, t))); return true; }
                for (int i = 0; i < cues.size(); i++) {
                    Captions.Cue c = cues.get(i);
                    if (t >= c.start && t <= c.end) { host.seek(c.start); listener.edit(i); return true; }
                }
                host.seek(Math.max(0, Math.min(duration, t)));
                return true;
            }
        });
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector g) {
                double focus = timeAt(g.getFocusX());
                pps = Math.max(fitPps(), Math.min(StudioUi.dp(getContext(), 420), pps * g.getScaleFactor()));
                viewStart = clampStart(focus - (g.getFocusX() - pad()) / pps);
                invalidate();
                return true;
            }
        });
        setMinimumHeight(StudioUi.dp(c, 112));
    }

    void refresh() {
        try { cues = new ArrayList<>(host.read()); } catch (Exception e) { cues = new ArrayList<>(); }
        double d = host.duration();
        if (d > 0 && Math.abs(d - duration) > 0.01) { duration = d; pps = 0; viewStart = 0; }
        invalidate();
    }

    /** Called often with the playing position: keeps the red line in view while playing. */
    void follow(double seconds) {
        playhead = seconds;
        if (pps > 0 && dragCue < 0 && !userMoved) {
            double visible = (getWidth() - 2 * pad()) / pps;
            if (seconds < viewStart || seconds > viewStart + visible) viewStart = clampStart(seconds - visible * 0.2);
        }
        invalidate();
    }

    private float pad() { return StudioUi.dp(getContext(), 12); }
    private float rulerHeight() { return StudioUi.dp(getContext(), 26); }
    private float fitPps() { return (float) ((getWidth() - 2 * pad()) / Math.max(0.5, duration)); }
    private double maxStart() { return Math.max(0, duration - (getWidth() - 2 * pad()) / pps); }
    private double clampStart(double s) { return Math.max(0, Math.min(maxStart(), s)); }
    private double timeAt(float x) { return viewStart + (x - pad()) / pps; }
    private float xAt(double t) { return (float) (pad() + (t - viewStart) * pps); }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) { viewStart = clampStart(scroller.getCurrX() / pps); postInvalidateOnAnimation(); }
    }

    @Override protected void onDraw(Canvas c) {
        if (getWidth() == 0) return;
        if (pps <= 0) pps = fitPps();
        float w = getWidth(), h = getHeight(), ruler = rulerHeight();
        // Background.
        p.setStyle(Paint.Style.FILL);
        p.setColor(StudioUi.SURFACE);
        c.drawRoundRect(new RectF(0, 0, w, h), StudioUi.dp(getContext(), 14), StudioUi.dp(getContext(), 14), p);
        // Ruler: a tick every second (or every 5 s when zoomed out), numbers where they fit.
        double step = pps >= StudioUi.dp(getContext(), 36) ? 1 : pps >= StudioUi.dp(getContext(), 12) ? 5 : 10;
        p.setColor(StudioUi.MUTED);
        p.setTextSize(StudioUi.dp(getContext(), 10));
        p.setTextAlign(Paint.Align.CENTER);
        for (double t = Math.floor(viewStart / step) * step; t <= duration + 0.001; t += step) {
            float x = xAt(t);
            if (x < -20) continue;
            if (x > w + 20) break;
            c.drawRect(x - 0.5f, ruler - StudioUi.dp(getContext(), 6), x + 0.5f, ruler, p);
            c.drawText(clock(t), x, ruler - StudioUi.dp(getContext(), 9), p);
        }
        // Phrase blocks.
        float top = ruler + StudioUi.dp(getContext(), 6), bottom = h - StudioUi.dp(getContext(), 10);
        float r = StudioUi.dp(getContext(), 8);
        for (int i = 0; i < cues.size(); i++) {
            Captions.Cue q = cues.get(i);
            float l = xAt(q.start), rr = xAt(q.end);
            if (rr < 0 || l > w) continue;
            boolean active = playhead >= q.start && playhead < q.end;
            p.setColor(active ? StudioUi.ACCENT : StudioUi.SURFACE_HI);
            RectF box = new RectF(l + 1, top, rr - 1, bottom);
            c.drawRoundRect(box, r, r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(StudioUi.dp(getContext(), 1));
            p.setColor(StudioUi.LIGHT ? 0xffc9c9d0 : 0xff3a3a3c);
            c.drawRoundRect(box, r, r, p);
            p.setStyle(Paint.Style.FILL);
            // Edge handles.
            p.setColor(dragCue == i ? StudioUi.ACCENT : StudioUi.MUTED);
            float hh = (bottom - top) * 0.36f, mid = (top + bottom) / 2f;
            c.drawRoundRect(new RectF(l + 3, mid - hh / 2, l + 3 + StudioUi.dp(getContext(), 3), mid + hh / 2), 4, 4, p);
            c.drawRoundRect(new RectF(rr - 3 - StudioUi.dp(getContext(), 3), mid - hh / 2, rr - 3, mid + hh / 2), 4, 4, p);
            // The phrase's own text, cut to the block.
            float tw = box.width() - StudioUi.dp(getContext(), 16);
            if (tw > StudioUi.dp(getContext(), 14)) {
                tp.setColor(active ? StudioUi.ON_ACCENT : StudioUi.TEXT);
                CharSequence fit = TextUtils.ellipsize(q.text, tp, tw, TextUtils.TruncateAt.END);
                c.drawText(fit, 0, fit.length(), l + StudioUi.dp(getContext(), 8), mid + tp.getTextSize() / 3f, tp);
            }
        }
        // Playhead.
        float x = xAt(playhead);
        if (x >= 0 && x <= w) {
            p.setColor(0xffff4d4f);
            c.drawRect(x - StudioUi.dp(getContext(), 1), 0, x + StudioUi.dp(getContext(), 1), h, p);
            c.drawCircle(x, StudioUi.dp(getContext(), 4), StudioUi.dp(getContext(), 4), p);
        }
        if (cues.isEmpty()) {
            tp.setColor(StudioUi.MUTED);
            String m = "Sin subtítulos todavía";
            c.drawText(m, (w - tp.measureText(m)) / 2f, (top + bottom) / 2f, tp);
        }
    }

    private static String clock(double s) {
        int m = (int) (s / 60), sec = (int) Math.round(s - m * 60);
        if (sec == 60) { m++; sec = 0; }
        return m + ":" + (sec < 10 ? "0" : "") + sec;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            dragCue = -1;
            if (e.getY() > rulerHeight()) {
                float near = StudioUi.dp(getContext(), 14), best = near;
                for (int i = 0; i < cues.size(); i++) {
                    float dl = Math.abs(e.getX() - xAt(cues.get(i).start)), dr = Math.abs(e.getX() - xAt(cues.get(i).end));
                    if (dl < best) { best = dl; dragCue = i; dragSide = 0; }
                    if (dr < best) { best = dr; dragCue = i; dragSide = 1; }
                }
                if (dragCue >= 0) { host.pause(); StudioUi.haptic(this, false); invalidate(); }
            }
        }
        if (dragCue >= 0 && e.getPointerCount() == 1) {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) { moveEdge(timeAt(e.getX())); return true; }
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                getParent().requestDisallowInterceptTouchEvent(false);
                try { Captions.parse(Captions.serialize(cues), duration); host.write(new ArrayList<>(cues)); } catch (Exception ignored) { refresh(); }
                dragCue = -1; invalidate();
                return true;
            }
        }
        if (e.getPointerCount() > 1) dragCue = -1;
        if (!pinch.isInProgress()) gestures.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);
            postDelayed(() -> userMoved = false, 2500);
        }
        return true;
    }

    /**
     * Moves the dragged edge. If the neighbour touches it (one phrase ends where the next starts),
     * both move together, so there is never a gap or an overlap.
     */
    private void moveEdge(double t) {
        Captions.Cue c = cues.get(dragCue);
        double min = 0.25;
        if (dragSide == 0) {
            Captions.Cue prev = dragCue > 0 ? cues.get(dragCue - 1) : null;
            boolean joined = prev != null && Math.abs(prev.end - c.start) < 0.06;
            double lo = prev == null ? 0 : joined ? prev.start + min : prev.end;
            t = Math.max(lo, Math.min(c.end - min, t));
            cues.set(dragCue, Captions.retime(c, t, c.end));
            if (joined) cues.set(dragCue - 1, Captions.retime(prev, prev.start, t));
            host.peek(t);
        } else {
            Captions.Cue next = dragCue + 1 < cues.size() ? cues.get(dragCue + 1) : null;
            boolean joined = next != null && Math.abs(next.start - c.end) < 0.06;
            double hi = next == null ? duration : joined ? next.end - min : next.start;
            t = Math.max(c.start + min, Math.min(hi, t));
            cues.set(dragCue, Captions.retime(c, c.start, t));
            if (joined) cues.set(dragCue + 1, Captions.retime(next, t, next.end));
            host.peek(t);
        }
        invalidate();
    }
}
