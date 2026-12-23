package com.clipstudio.local;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * Derashtudio's own bottom sheet. Same calls as AlertDialog.Builder so every dialog in the app
 * looks the same: dark sheet, display title, full-width pill buttons, rows instead of radio lists.
 */
final class Sheet extends Dialog {
    static final int DANGER = 0xffff6b6b;

    private final Context c;
    private CharSequence title, message;
    private View custom;
    private CharSequence[] items;
    private DialogInterface.OnClickListener itemListener;
    private boolean[] checked;
    private DialogInterface.OnMultiChoiceClickListener multiListener;
    private final List<Object[]> buttons = new ArrayList<>(); // {label, listener, which, autoDismiss}
    private LinearLayout panel;
    private boolean closing;
    private boolean cancelable = true;
    @Override public void setCancelable(boolean flag) { cancelable = flag; super.setCancelable(flag); }

    Sheet(Context context) {
        super(context);
        c = context;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
    }

    Sheet setTitle(String t) { title = t; return this; }
    @Override public void setTitle(CharSequence t) { title = t; }
    Sheet setMessage(CharSequence m) { message = m; return this; }
    Sheet setView(View v) { custom = v; return this; }
    Sheet setItems(CharSequence[] list, DialogInterface.OnClickListener l) { items = list; itemListener = l; return this; }
    /** The first {@code count} items are options to pick from: a ring on the right, filled with ✓ on the chosen one. */
    Sheet setChoices(int count, int selected) { choiceCount = count; choiceSelected = selected; return this; }
    private int choiceCount = 0, choiceSelected = -1;
    Sheet setMultiChoiceItems(CharSequence[] list, boolean[] state, DialogInterface.OnMultiChoiceClickListener l) {
        items = list; checked = state; multiListener = l; return this;
    }
    Sheet setPositiveButton(CharSequence label, DialogInterface.OnClickListener l) { return button(label, l, BUTTON_POSITIVE, true); }
    Sheet setNegativeButton(CharSequence label, DialogInterface.OnClickListener l) { return button(label, l, BUTTON_NEGATIVE, true); }
    Sheet setNeutralButton(CharSequence label, DialogInterface.OnClickListener l) { return button(label, l, BUTTON_NEUTRAL, true); }
    /** Primary action that decides itself when to close (validation). */
    Sheet setPositiveManual(CharSequence label, Runnable action) {
        return button(label, (d, w) -> action.run(), BUTTON_POSITIVE, false);
    }

    private Sheet button(CharSequence label, DialogInterface.OnClickListener l, int which, boolean dismiss) {
        buttons.removeIf(b -> (int) b[2] == which);
        buttons.add(new Object[]{label, l, which, dismiss});
        return this;
    }

    private static boolean danger(CharSequence label) {
        String s = label.toString().toLowerCase(java.util.Locale.ROOT);
        return s.startsWith("eliminar") || s.startsWith("descartar") || s.startsWith("borrar") || s.startsWith("liberar");
    }

    @Override public void show() {
        build();
        super.show();
        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            // Phones: full width. Tablets: a centered sheet of comfortable width.
            int screen = c.getResources().getDisplayMetrics().widthPixels;
            w.setLayout(Math.min(screen, StudioUi.dp(c, 600)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(android.os.Build.VERSION.SDK_INT >= 31 ? 0.35f : 0.65f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                w.getAttributes().setBlurBehindRadius(StudioUi.dp(c, 18));
                w.setAttributes(w.getAttributes());
            }
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.getDecorView().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
        if (StudioUi.motion()) {
            // From just below the edge: its own height, so a short one does not fly in and a tall one does not appear halfway.
            panel.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    panel.getViewTreeObserver().removeOnPreDrawListener(this);
                    panel.setTranslationY(panel.getHeight());
                    panel.animate().translationY(0).setDuration(300).setInterpolator(StudioUi.DRAWER).start();
                    return true;
                }
            });
        }
    }

    @Override public void dismiss() {
        if (closing || panel == null || !StudioUi.motion() || !isShowing()) { super.dismiss(); return; }
        closing = true;
        panel.animate().translationY(panel.getHeight()).setDuration(200).setInterpolator(StudioUi.DRAWER)
                .withEndAction(() -> { try { Sheet.super.dismiss(); } catch (Exception ignored) { } }).start();
    }

    private void build() {
        int pad = StudioUi.dp(c, 22);
        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        // Solid panel: with the blur off (battery saver, some Samsung settings) a see-through panel let the
        // screen behind show through the text.
        bg.setColor(StudioUi.SURFACE | 0xff000000);
        bg.setStroke(Math.max(1, StudioUi.dp(c, 1) / 2), StudioUi.LIGHT ? 0x14000000 : 0x24ffffff);
        float r = StudioUi.dp(c, 28);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        panel.setBackground(bg);
        panel.setPadding(pad, StudioUi.dp(c, 10), pad, StudioUi.dp(c, 18));

        // The bar on top: drag it (or the title) down to close, like any bottom sheet.
        FrameLayout grip = new FrameLayout(c);
        View handle = new View(c);
        handle.setBackground(StudioUi.shape(c, StudioUi.TRACK, 0, 3));
        grip.addView(handle, new FrameLayout.LayoutParams(StudioUi.dp(c, 36), StudioUi.dp(c, 4), Gravity.CENTER));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, StudioUi.dp(c, 30));
        hp.bottomMargin = StudioUi.dp(c, 4);
        panel.addView(grip, hp);
        dragToClose(grip);

        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        if (title != null) {
            TextView t = new TextView(c);
            t.setText(title);
            t.setTextSize(22);
            t.setTextColor(StudioUi.TEXT);
            t.setTypeface(StudioUi.display(c));
            body.addView(t);
            dragToClose(t);
        }
        if (message != null && message.length() > 0) {
            TextView m = new TextView(c);
            m.setText(message);
            m.setTextSize(15); m.setTypeface(StudioUi.weight(c, 500));
            m.setLineSpacing(0, 1.2f);
            m.setTextColor(StudioUi.MUTED);
            m.setPadding(0, StudioUi.dp(c, 8), 0, 0);
            body.addView(m);
        }
        if (custom != null) {
            if (custom.getParent() instanceof ViewGroup) ((ViewGroup) custom.getParent()).removeView(custom);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.topMargin = StudioUi.dp(c, 18);
            body.addView(custom, cp);
        }
        if (items != null) {
            LinearLayout list = new LinearLayout(c);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setBackground(StudioUi.shape(c, StudioUi.SURFACE_HI, 0, 20));
            list.setClipToOutline(true);
            List<TextView> marks = new ArrayList<>();
            for (int i = 0; i < items.length; i++) {
                final int index = i;
                if (i > 0) {
                    View line = new View(c);
                    line.setBackgroundColor(StudioUi.BORDER);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
                    lp.leftMargin = StudioUi.dp(c, 16);
                    list.addView(line, lp);
                }
                LinearLayout row = new LinearLayout(c);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(StudioUi.dp(c, 56));
                row.setPadding(StudioUi.dp(c, 16), StudioUi.dp(c, 12), StudioUi.dp(c, 16), StudioUi.dp(c, 12));
                TextView label = new TextView(c);
                label.setText(items[i]);
                label.setTextSize(16); label.setTypeface(StudioUi.weight(c, 500));
                label.setTextColor(danger(items[i]) ? DANGER : StudioUi.TEXT);
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                if (checked != null) {
                    TextView mark = new TextView(c);
                    mark.setGravity(Gravity.CENTER);
                    mark.setTextSize(13);
                    row.addView(mark, new LinearLayout.LayoutParams(StudioUi.dp(c, 24), StudioUi.dp(c, 24)));
                    marks.add(mark);
                    paint(mark, checked[i]);
                } else if (i < choiceCount) {
                    View ring = new View(c);
                    boolean on = i == choiceSelected;
                    StudioUi.mark(ring, on);
                    row.addView(ring, new LinearLayout.LayoutParams(StudioUi.dp(c, 24), StudioUi.dp(c, 24)));
                    if (on) label.setTypeface(StudioUi.weight(c, 700));
                } else {
                    android.widget.ImageView chevron = new android.widget.ImageView(c);
                    chevron.setImageResource(R.drawable.ic_chevron);
                    chevron.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.MUTED));
                    row.addView(chevron, new LinearLayout.LayoutParams(StudioUi.dp(c, 20), StudioUi.dp(c, 20)));
                }
                row.setClickable(true);
                row.setBackground(StudioUi.shape(c, 0x00000000, 0, 0));
                row.setOnClickListener(v -> {
                    if (checked != null) {
                        checked[index] = !checked[index];
                        paint(marks.get(index), checked[index]);
                        if (multiListener != null) multiListener.onClick(this, index, checked[index]);
                    } else {
                        dismiss();
                        if (itemListener != null) itemListener.onClick(this, index);
                    }
                });
                StudioUi.pressable(row);
                list.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = StudioUi.dp(c, 18);
            body.addView(list, lp);
        }

        // Body scrolls if it is tall; buttons always stay visible.
        ScrollView scroll = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) {
                int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.62f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER); scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        if (!buttons.isEmpty()) {
            Object[] neutral = null, negative = null, positive = null;
            for (Object[] b : buttons) {
                int which = (int) b[2];
                if (which == BUTTON_NEUTRAL) neutral = b; else if (which == BUTTON_NEGATIVE) negative = b; else positive = b;
            }
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, StudioUi.dp(c, 22), 0, 0);
            if (negative != null) row.addView(pill(negative, false), weight(positive != null));
            if (positive != null) row.addView(pill(positive, true), weight(false));
            if (row.getChildCount() > 0) panel.addView(row);
            if (neutral != null) {
                TextView link = pill(neutral, false);
                link.setBackground(null);
                link.setTextColor(StudioUi.ACCENT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, StudioUi.dp(c, 48));
                lp.topMargin = StudioUi.dp(c, 6);
                panel.addView(link, lp);
            }
        }
        FrameLayout root = new FrameLayout(c);
        root.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void dragToClose(View area) {
        final float[] start = new float[2];
        area.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    start[0] = e.getRawY(); start[1] = System.nanoTime();
                    panel.animate().cancel();
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    panel.setTranslationY(Math.max(0, e.getRawY() - start[0]));
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    float dy = Math.max(0, e.getRawY() - start[0]);
                    double ms = Math.max(1, (System.nanoTime() - start[1]) / 1e6);
                    // A long pull or a quick flick closes; a small pull springs back.
                    if (dy > panel.getHeight() * 0.25f || (dy > StudioUi.dp(c, 24) && dy / ms > 0.6)) {
                        if (cancelable) { cancel(); return true; }
                    }
                    panel.animate().translationY(0).setDuration(200).setInterpolator(StudioUi.EASE_OUT).start();
                    return true;
                }
                default: return false;
            }
        });
    }

    private LinearLayout.LayoutParams weight(boolean gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, StudioUi.dp(c, 52), 1);
        if (gap) p.rightMargin = StudioUi.dp(c, 10);
        return p;
    }

    private TextView pill(Object[] b, boolean primary) {
        CharSequence label = (CharSequence) b[0];
        boolean red = danger(label);
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(StudioUi.dp(c, 12), 0, StudioUi.dp(c, 12), 0);
        t.setAutoSizeTextTypeUniformWithConfiguration(11, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setTypeface(StudioUi.weight(c, primary ? 700 : 600));
        if (primary) {
            t.setBackground(StudioUi.shape(c, red ? DANGER : StudioUi.ACCENT, 0, 26));
            t.setTextColor(red ? 0xff2a0000 : StudioUi.ON_ACCENT);
        } else {
            t.setBackground(StudioUi.shape(c, StudioUi.SURFACE_HI, 0, 26));
            t.setTextColor(red ? DANGER : StudioUi.TEXT);
        }
        t.setClickable(true);
        t.setOnClickListener(v -> {
            if ((boolean) b[3]) dismiss();
            DialogInterface.OnClickListener l = (DialogInterface.OnClickListener) b[1];
            if (l != null) l.onClick(this, (int) b[2]);
        });
        StudioUi.pressable(t);
        return t;
    }

    private void paint(TextView mark, boolean on) { mark.setText(""); StudioUi.mark(mark, on); }
}
