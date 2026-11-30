package com.clipstudio.local;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared, neutral studio design. Layout changes do not recreate the editor or player. */
final class StudioUi {
    static final int BG = 0xff101113;
    static final int SURFACE = 0xff1d1f22;
    static final int TEXT = 0xfff5f5f6;
    static final int MUTED = 0xffaeb2b9;
    static final int ACCENT = 0xffa9f0e8;
    static final int BRAND_LIGHT = 0xffe4e6e8;
    static final int BRAND_MINT = 0xff79e3d5;
    static final int BORDER = 0xff34373c;
    static int dp(Context c, int n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }
    static GradientDrawable shape(Context c, int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radius));
        if (stroke != 0) d.setStroke(dp(c, 1), stroke);
        return d;
    }
    static void button(Button b, boolean primary) {
        Context c = b.getContext();
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xff777a80, primary ? BG : TEXT}));
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{-android.R.attr.state_enabled}, shape(c, SURFACE, BORDER, 12));
        bg.addState(new int[]{android.R.attr.state_pressed}, shape(c, primary ? 0xff85d5cb : 0xff32363a, 0, 12));
        bg.addState(new int[]{}, shape(c, primary ? ACCENT : SURFACE, primary ? 0 : BORDER, 12));
        b.setBackground(bg);
        b.setElevation(0);
    }
    static void field(EditText e) {
        Context c = e.getContext();
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(15);
        e.setMinHeight(dp(c, 48));
        e.setBackground(shape(c, SURFACE, BORDER, 10));
        e.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
    }
    static void decorate(View view) {
        if (view instanceof Button && !(view instanceof CompoundButton)) button((Button)view, false);
        else if (view instanceof EditText) field((EditText)view);
        else if (view instanceof Switch) {
            ((Switch)view).setTextColor(TEXT);
            view.setMinimumHeight(dp(view.getContext(), 48));
        }
        else if (view instanceof Spinner) {
            view.setMinimumHeight(dp(view.getContext(), 48));
            view.setBackgroundTintList(ColorStateList.valueOf(MUTED));
        }
        else if (view instanceof SeekBar) {
            ((SeekBar)view).setProgressTintList(ColorStateList.valueOf(ACCENT));
            ((SeekBar)view).setThumbTintList(ColorStateList.valueOf(ACCENT));
        }
    }
    static void add(LinearLayout parent, View child) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(parent.getContext(), 8);
        parent.addView(child, p);
    }
    /** Approved wordmark: Dera + h in gray-white; s + tudio in turquoise. */
    static TextView wordmark(Context c, float size) {
        TextView view = new TextView(c);
        android.text.SpannableString name = new android.text.SpannableString("Derashtudio");
        name.setSpan(new android.text.style.ForegroundColorSpan(BRAND_MINT), 4, 5,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        name.setSpan(new android.text.style.ForegroundColorSpan(BRAND_MINT), 6, name.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setTextColor(BRAND_LIGHT);
        view.setText(name);
        view.setTextSize(size);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setLetterSpacing(-0.035f);
        view.setSingleLine(true);
        return view;
    }
    static void heading(LinearLayout parent, String text) {
        TextView t = new TextView(parent.getContext());
        t.setText(text);
        t.setTextSize(19);
        t.setTextColor(TEXT);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, dp(parent.getContext(), 14), 0, dp(parent.getContext(), 4));
        add(parent, t);
    }

    /** Two equal-width panes on expanded windows; one ordered column on compact windows. */
    static final class Workspace extends LinearLayout {
        final LinearLayout first, second;
        private boolean wide;
        private boolean configured;
        Workspace(Context c) {
            super(c);
            setGravity(Gravity.TOP);
            first = pane(c);
            second = pane(c);
            addView(first);
            addView(second);
            configure(false);
            addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
                if (r > l) configure(r - l >= dp(c, 720));
            });
        }
        private LinearLayout pane(Context c) {
            LinearLayout p = new LinearLayout(c);
            p.setOrientation(VERTICAL);
            p.setGravity(Gravity.TOP);
            return p;
        }
        private void configure(boolean expanded) {
            if (configured && wide == expanded) return;
            configured = true;
            wide = expanded;
            setOrientation(wide ? HORIZONTAL : VERTICAL);
            int gap = dp(getContext(), 20);
            LayoutParams a = wide ? new LayoutParams(0, -2, 1) : new LayoutParams(-1, -2);
            LayoutParams b = wide ? new LayoutParams(0, -2, 1) : new LayoutParams(-1, -2);
            if (wide) a.rightMargin = gap;
            else a.bottomMargin = gap;
            first.setLayoutParams(a);
            second.setLayoutParams(b);
        }
    }

    /** Progress remains above the scrolling content. Percentages come only from real counters. */
    static final class ProgressPanel extends LinearLayout {
        final TextView message;
        final ProgressBar bar;
        private boolean busy;
        private static final Pattern PERCENT = Pattern.compile("(?<!\\d)(\\d{1,3})\\s*%");
        ProgressPanel(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
            setBackgroundColor(SURFACE);
            message = new TextView(c);
            message.setTextSize(15);
            message.setTextColor(TEXT);
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            addView(message, new LayoutParams(-1, -2));
            bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            bar.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
            LayoutParams p = new LayoutParams(-1, dp(c, 8));
            p.topMargin = dp(c, 6);
            addView(bar, p);
            bar.setVisibility(GONE);
        }
        void busy(boolean active) {
            if(busy==active)return;
            busy = active;
            bar.setVisibility(active ? VISIBLE : GONE);
            if (active) { bar.setProgress(0); bar.setIndeterminate(true); }
        }
        void show(String text) {
            int percent = -1;
            Matcher m = PERCENT.matcher(text == null ? "" : text);
            while (m.find()) {
                int p = Integer.parseInt(m.group(1));
                if (p <= 100) percent = p;
            }
            show(text, percent);
        }
        void show(String text, int percent) {
            message.setText(percent>=0 && !String.valueOf(text).contains("%")?text+" ("+Math.min(100,percent)+"%)":text);
            if (!busy) return;
            bar.setIndeterminate(percent < 0);
            if (percent >= 0) bar.setProgress(Math.min(100, percent));
        }
    }

    static LinearLayout shell(android.app.Activity a, ScrollView scroll, ProgressPanel progress) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(progress, new LinearLayout.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        scroll.setFillViewport(true);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        a.setContentView(root);
        root.requestApplyInsets();
        return root;
    }
}
