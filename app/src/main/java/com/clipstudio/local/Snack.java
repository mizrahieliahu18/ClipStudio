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

    static void show(Activity a, String text, String action, Runnable onAction) {
        if (a == null || a.isFinishing()) return;
        a.runOnUiThread(() -> {
            FrameLayout root = a.findViewById(android.R.id.content);
            if (root == null) return;
            if (current != null) root.removeView(current);
            LinearLayout bar = new LinearLayout(a);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setBackground(StudioUi.shape(a, StudioUi.GLASS, StudioUi.LIGHT ? 0x14000000 : 0x33ffffff, 16));
            bar.setElevation(StudioUi.dp(a, 8));
            int p = StudioUi.dp(a, 14);
            bar.setPadding(p, StudioUi.dp(a, 8), StudioUi.dp(a, 6), StudioUi.dp(a, 8));
            bar.setMinimumHeight(StudioUi.dp(a, 52));
            TextView t = new TextView(a);
            t.setText(text); t.setTextSize(14); t.setTextColor(StudioUi.TEXT); t.setMaxLines(3);
            bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (action != null && onAction != null) {
                TextView b = new TextView(a);
                b.setText(action); b.setTextSize(14); b.setTextColor(StudioUi.ACCENT); b.setGravity(Gravity.CENTER);
                b.setPadding(StudioUi.dp(a, 12), 0, StudioUi.dp(a, 12), 0); b.setMinHeight(StudioUi.dp(a, 44));
                b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
                b.setOnClickListener(v -> { dismiss(root, bar); onAction.run(); });
                bar.addView(b);
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
            int m = StudioUi.dp(a, 12);
            lp.setMargins(m, 0, m, StudioUi.dp(a, 96));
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
