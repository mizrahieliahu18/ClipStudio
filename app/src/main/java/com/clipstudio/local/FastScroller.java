package com.clipstudio.local;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The thin bar on the right of the document: grab it to go from the first page to the last at once.
 * While you drag, "Página 3 de 5" shows next to it. It hides by itself when not used.
 */
final class FastScroller {
    private final ScrollView scroll;
    private final LinearLayout pagesBox;
    private final View thumb;
    private final TextView bubble, counter;
    private final FrameLayout root;
    private int pages;
    private boolean enabled = true, dragging;
    private final Runnable hide;

    private FastScroller(Activity a, ScrollView scroll, LinearLayout pagesBox) {
        this.scroll = scroll; this.pagesBox = pagesBox;
        root = a.findViewById(android.R.id.content);
        thumb = new View(a);
        thumb.setBackground(StudioUi.shape(a, (StudioUi.MUTED & 0x00ffffff) | 0xcc000000, 0, 4));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(StudioUi.dp(a, 6), StudioUi.dp(a, 56), Gravity.TOP | Gravity.END);
        tp.rightMargin = StudioUi.dp(a, 3);
        // A wider invisible strip to grab it easily.
        FrameLayout grip = new FrameLayout(a);
        grip.addView(thumb, tp);
        bubble = new TextView(a);
        bubble.setTextColor(StudioUi.ON_ACCENT); bubble.setTextSize(14); bubble.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bubble.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 16));
        bubble.setPadding(StudioUi.dp(a, 14), StudioUi.dp(a, 6), StudioUi.dp(a, 14), StudioUi.dp(a, 6));
        bubble.setVisibility(View.GONE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        bp.rightMargin = StudioUi.dp(a, 28);
        root.addView(bubble, bp);
        // Always on while the pages are on screen, like the book: "3 / 12" at the top right.
        counter = new TextView(a);
        counter.setTextColor(StudioUi.TEXT); counter.setTextSize(12); counter.setTypeface(StudioUi.display(a));
        counter.setBackground(StudioUi.shape(a, (StudioUi.SURFACE & 0x00ffffff) | 0xe6000000, StudioUi.BORDER, 14));
        counter.setPadding(StudioUi.dp(a, 10), StudioUi.dp(a, 4), StudioUi.dp(a, 10), StudioUi.dp(a, 4));
        counter.setVisibility(View.GONE); counter.setElevation(StudioUi.dp(a, 4));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        cp.rightMargin = StudioUi.dp(a, 14);
        root.addView(counter, cp);
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(this::place);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(StudioUi.dp(a, 28), -1, Gravity.END);
        root.addView(grip, gp);
        thumb.setAlpha(0f);
        hide = () -> { if (!dragging) { thumb.animate().alpha(0f).setDuration(250).start(); bubble.setVisibility(View.GONE); } };
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> { place(); show(); });
        grip.setOnTouchListener((v, e) -> {
            if (!active()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // Only the thumb itself starts a drag; the rest of the strip lets the page scroll as usual.
                    if (Math.abs(e.getY() - (thumb.getTranslationY() + thumb.getHeight() / 2f)) > StudioUi.dp(a, 48)) return false;
                    dragging = true; show(); StudioUi.haptic(thumb, false);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float track = Math.max(1, v.getHeight() - thumb.getHeight());
                    float f = Math.max(0, Math.min(1, (e.getY() - thumb.getHeight() / 2f) / track));
                    int range = Math.max(0, scroll.getChildAt(0).getHeight() - scroll.getHeight());
                    scroll.scrollTo(0, Math.round(f * range));
                    return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    dragging = false; thumb.postDelayed(hide, 1200); return true;
                default: return true;
            }
        });
    }

    static FastScroller attach(Activity a, ScrollView scroll, LinearLayout pagesBox) { return new FastScroller(a, scroll, pagesBox); }

    void pages(int n) { pages = n; place(); }
    void setEnabled(boolean on) { enabled = on; if (!on) { thumb.setAlpha(0f); bubble.setVisibility(View.GONE); counter.setVisibility(View.GONE); } else place(); }

    private boolean active() { return enabled && pages > 1 && pagesBox.isShown(); }

    private void show() {
        if (!active()) return;
        thumb.animate().cancel(); thumb.setAlpha(1f);
        if (dragging) bubble.setVisibility(View.VISIBLE);
        thumb.removeCallbacks(hide);
        thumb.postDelayed(hide, 1500);
    }

    /** Thumb where the reading is; the bubble says which page is on screen. */
    private void place() {
        View content = scroll.getChildAt(0);
        if (content == null) return;
        int range = Math.max(1, content.getHeight() - scroll.getHeight());
        View grip = (View) thumb.getParent();
        float track = Math.max(1, grip.getHeight() - thumb.getHeight());
        float f = Math.max(0, Math.min(1, scroll.getScrollY() / (float) range));
        thumb.setTranslationY(f * track);
        // Which page sits in the middle of the screen.
        int middle = scroll.getScrollY() + scroll.getHeight() / 2, page = 1;
        int[] box = new int[2], sc = new int[2];
        scroll.getLocationOnScreen(sc);
        for (int i = 0; i < pagesBox.getChildCount(); i++) {
            View p = pagesBox.getChildAt(i);
            p.getLocationOnScreen(box);
            int top = box[1] - sc[1] + scroll.getScrollY();
            if (top <= middle) page = i + 1;
        }
        bubble.setText("Página " + page + " de " + pages);
        // The fixed counter: only while some page is on screen.
        pagesBox.getLocationOnScreen(box);
        int[] rt = new int[2]; root.getLocationOnScreen(rt);
        boolean seen = enabled && pages > 0 && pagesBox.isShown() && box[1] < sc[1] + scroll.getHeight() && box[1] + pagesBox.getHeight() > sc[1];
        counter.setVisibility(seen ? View.VISIBLE : View.GONE);
        if (seen) {
            String t = page + " / " + pages;
            if (!t.contentEquals(counter.getText())) counter.setText(t);
            counter.setTranslationY(sc[1] - rt[1] + StudioUi.dp(scroll.getContext(), 10));
        }
        bubble.setTranslationY(f * track + thumb.getHeight() / 2f - StudioUi.dp(scroll.getContext(), 16));
    }
}
