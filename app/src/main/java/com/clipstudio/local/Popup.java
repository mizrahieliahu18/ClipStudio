package com.clipstudio.local;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A card in the middle of the screen for news you must not miss: a Word ready, a job stopped by an error. */
final class Popup {
    private Popup() { }

    /** {@code ok}: green ✓ (finished). Otherwise red (stopped). Second button optional. */
    static void show(Activity a, boolean ok, String title, String message,
                     String main, Runnable onMain, String other, Runnable onOther) {
        if (a.isFinishing() || a.isDestroyed()) return;
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = StudioUi.dp(a, 24);
        card.setPadding(p, p, p, StudioUi.dp(a, 18));
        card.setBackground(StudioUi.shape(a, StudioUi.SURFACE | 0xff000000, ok ? StudioUi.BORDER : StudioUi.ALERT, 24));

        View icon = new View(a);
        if (ok) StudioUi.mark(icon, true);
        else {
            TextView bang = new TextView(a);
            bang.setText(StudioUi.icon(a, R.drawable.ic_alert, 24, 0xffffffff)); bang.setGravity(Gravity.CENTER); bang.setTextColor(0xffffffff);
            bang.setTypeface(Typeface.DEFAULT_BOLD);
            bang.setBackground(StudioUi.shape(a, StudioUi.ALERT, 0, 24));
            icon = bang;
        }
        card.addView(icon, new LinearLayout.LayoutParams(StudioUi.dp(a, 48), StudioUi.dp(a, 48)));

        TextView t = new TextView(a);
        t.setText(title); t.setTextSize(21); t.setTextColor(StudioUi.TEXT); t.setGravity(Gravity.CENTER);
        t.setTypeface(StudioUi.display(a));
        t.setPadding(0, StudioUi.dp(a, 14), 0, StudioUi.dp(a, 6));
        card.addView(t);
        if (message != null && !message.trim().isEmpty()) {
            TextView m = new TextView(a);
            m.setText(message.trim()); m.setTextSize(15); m.setTypeface(StudioUi.weight(a, 500)); m.setTextColor(StudioUi.MUTED); m.setGravity(Gravity.CENTER);
            m.setLineSpacing(0, 1.15f);
            card.addView(m);
        }
        Button b = new Button(a);
        b.setText(main); StudioUi.button(b, true); StudioUi.pressable(b, true);
        b.setOnClickListener(v -> { d.dismiss(); if (onMain != null) onMain.run(); });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 50));
        bp.topMargin = StudioUi.dp(a, 20);
        card.addView(b, bp);
        if (other != null) {
            Button o = new Button(a);
            o.setText(other); StudioUi.button(o, false); StudioUi.pressable(o);
            o.setOnClickListener(v -> { d.dismiss(); if (onOther != null) onOther.run(); });
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 50));
            op.topMargin = StudioUi.dp(a, 8);
            card.addView(o, op);
        }
        d.setContentView(card);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels - StudioUi.dp(a, 48), StudioUi.dp(a, 380)), -2);
            w.setGravity(Gravity.CENTER);
            w.setDimAmount(0.45f);
        }
        StudioUi.haptic(card, true);
        d.show();
        if (StudioUi.motion()) { card.setScaleX(.96f); card.setScaleY(.96f); card.setAlpha(0f); card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200).setInterpolator(StudioUi.EASE_OUT).start(); }
    }
}
