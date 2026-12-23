package com.clipstudio.local;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small notice that rises above the tab bar: "No se pudo sincronizar · Reintentar". Disappears by itself. */
final class Snack {
    private static View current;

    static void show(Activity a, String text, String action, Runnable onAction) { show(a, null, text, action, onAction); }
    /** {@code on}: a full-screen window over the activity (the book reader), or null for the screen itself. */
    static void show(Activity a, FrameLayout on, String text, String action, Runnable onAction) {
        if (a == null || a.isFinishing()) return;
        a.runOnUiThread(() -> {
            FrameLayout root = on != null ? on : a.findViewById(android.R.id.content);
            if (root == null) return;
            if (current != null && current.getParent() instanceof ViewGroup) ((ViewGroup) current.getParent()).removeView(current);
            LinearLayout bar = new LinearLayout(a);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setBackground(StudioUi.shape(a, StudioUi.LIGHT ? 0xffffffff : 0xff262626, StudioUi.LIGHT ? 0x1f000000 : 0x33ffffff, 16));
            bar.setElevation(StudioUi.dp(a, 8));
            int p = StudioUi.dp(a, 14);
            bar.setPadding(p, StudioUi.dp(a, 8), StudioUi.dp(a, 6), StudioUi.dp(a, 8));
            bar.setMinimumHeight(StudioUi.dp(a, 52));
            TextView t = new TextView(a);
            t.setText(text); t.setTextSize(14); t.setTextColor(StudioUi.TEXT); t.setMaxLines(3); t.setTypeface(StudioUi.weight(a, 500)); bar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (action != null && onAction != null) {
                TextView b = new TextView(a);
                b.setText(action); b.setTextSize(14); b.setTextColor(StudioUi.ACCENT); b.setGravity(Gravity.CENTER);
                b.setPadding(StudioUi.dp(a, 12), 0, StudioUi.dp(a, 12), 0); b.setMinHeight(StudioUi.dp(a, 44));
                b.setTypeface(StudioUi.weight(a, 700));
                b.setOnClickListener(v -> { dismiss(root, bar); onAction.run(); });
                bar.addView(b);
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.min(root.getWidth() > 0 ? root.getWidth() : a.getResources().getDisplayMetrics().widthPixels, StudioUi.dp(a, 560)) - StudioUi.dp(a, 24), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            int m = 0;
            android.view.WindowInsets in = on == null ? null : root.getRootWindowInsets(); // over the reader's bar, wherever the phone's own one leaves it
            lp.setMargins(m, 0, m, StudioUi.dp(a, 96) + (in == null || android.os.Build.VERSION.SDK_INT < 30 ? 0 : in.getInsets(android.view.WindowInsets.Type.systemBars()).bottom));
            root.addView(bar, lp);
            current = bar;
            bar.setTranslationY(StudioUi.dp(a, 24)); bar.setAlpha(0f);
            bar.animate().translationY(0).alpha(1f).setDuration(220).setInterpolator(StudioUi.EASE_OUT).start();
            bar.postDelayed(() -> dismiss(root, bar), action == null ? 3500 : 6000);
        });
    }

    private static void dismiss(FrameLayout root, View bar) {
        if (bar.getParent() == null) return;
        bar.animate().translationY(StudioUi.dp(bar.getContext(), 16)).alpha(0f).setDuration(160)
                .withEndAction(() -> { root.removeView(bar); if (current == bar) current = null; }).start();
    }
}
