package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;

/** The same grab bar as the Word screen (thin thumb on the right, "Página 3 de 465" while dragging), for the book reader. */
final class ReaderScroller {
    private ReaderScroller() { }

    static void attach(Activity a, FrameLayout frame, ListView list, int pages) {
        View thumb = new View(a);
        thumb.setBackground(StudioUi.shape(a, (StudioUi.MUTED & 0x00ffffff) | 0xcc000000, 0, 4));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(StudioUi.dp(a, 6), StudioUi.dp(a, 56), Gravity.TOP | Gravity.END);
        tp.rightMargin = StudioUi.dp(a, 3);
        FrameLayout grip = new FrameLayout(a); grip.addView(thumb, tp);
        TextView bubble = new TextView(a);
        bubble.setTextColor(StudioUi.ON_ACCENT); bubble.setTextSize(14); bubble.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bubble.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 16));
        bubble.setPadding(StudioUi.dp(a, 14), StudioUi.dp(a, 6), StudioUi.dp(a, 14), StudioUi.dp(a, 6)); bubble.setVisibility(View.GONE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END); bp.rightMargin = StudioUi.dp(a, 28);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(StudioUi.dp(a, 28), -1, Gravity.END);
        frame.addView(grip, gp); frame.addView(bubble, bp);
        thumb.setAlpha(0f);
        boolean[] dragging = {false};
        Runnable hide = () -> { if (!dragging[0]) { thumb.animate().alpha(0f).setDuration(250).start(); bubble.setVisibility(View.GONE); } };
        Runnable place = () -> {
            int count = list.getCount(); if (count < 2) return;
            float track = Math.max(1, grip.getHeight() - thumb.getHeight());
            View first = list.getChildAt(0);
            float part = first == null || first.getHeight() == 0 ? 0 : -first.getTop() / (float) first.getHeight();
            float f = Math.max(0, Math.min(1, (list.getFirstVisiblePosition() + part) / Math.max(1, count - 1)));
            thumb.setTranslationY(f * track);
            bubble.setText("Página " + (list.getFirstVisiblePosition() + 1) + " de " + pages);
            bubble.setTranslationY(f * track + thumb.getHeight() / 2f - StudioUi.dp(a, 16));
        };
        frame.setTag(new Runnable[]{place, () -> {
            if (pages < 2) return;
            thumb.animate().cancel(); thumb.setAlpha(1f);
            if (dragging[0]) bubble.setVisibility(View.VISIBLE);
            thumb.removeCallbacks(hide); thumb.postDelayed(hide, 1500);
        }});
        grip.setOnTouchListener((v, e) -> {
            if (pages < 2) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (Math.abs(e.getY() - (thumb.getTranslationY() + thumb.getHeight() / 2f)) > StudioUi.dp(a, 48)) return false;
                    dragging[0] = true; moved(frame); StudioUi.haptic(thumb, false); return true;
                case MotionEvent.ACTION_MOVE: {
                    float track = Math.max(1, v.getHeight() - thumb.getHeight());
                    float f = Math.max(0, Math.min(1, (e.getY() - thumb.getHeight() / 2f) / track));
                    list.setSelection(Math.round(f * (list.getCount() - 1)));
                    moved(frame); return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    dragging[0] = false; thumb.postDelayed(hide, 1200); return true;
                default: return true;
            }
        });
    }

    /** The list moved: thumb to its place, shown for a moment. */
    static void moved(FrameLayout frame) {
        if (!(frame.getTag() instanceof Runnable[])) return;
        Runnable[] r = (Runnable[]) frame.getTag(); r[0].run(); r[1].run();
    }
}
