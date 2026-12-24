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
    // Palette C · "Estudio Contraste": pure black, white text, one mint accent.
    // Palette: set by applyTheme() before any screen is built (dark by default).
    static int BG = 0xff000000;
    static int SURFACE = 0xff141414;
    static int SURFACE_HI = 0xff1f1f1f;
    static int TEXT = 0xffffffff;
    static int MUTED = 0xffa3a3a3;
    static int ACCENT = 0xff5ef0dd;
    static int ACCENT_PRESSED = 0xff3fd6c2;
    static int ON_ACCENT = 0xff00201c;
    static int BRAND_LIGHT = 0xffffffff;
    static int BRAND_MINT = ACCENT;
    static int BORDER = 0xff262626;
    static int TRACK = 0xff3a3a3a;
    static int GLASS = 0xd91a1a1a;
    static boolean LIGHT;

    /** 0 = follow the phone, 1 = dark, 2 = light. */
    static int appearance(Context c) { return c.getSharedPreferences("appearance", Context.MODE_PRIVATE).getInt("mode", 0); }
    static void setAppearance(Context c, int mode) { c.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putInt("mode", mode).apply(); }

    static void applyTheme(android.app.Activity a) {
        weight(a, 600); weight(a, 700);
        int mode = appearance(a);
        boolean systemDark = (a.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        LIGHT = mode == 2 || (mode == 0 && !systemDark);
        if (LIGHT) {
            BG = 0xfff4f4f6; SURFACE = 0xffffffff; SURFACE_HI = 0xffebebef; TEXT = 0xff111113; MUTED = 0xff6b6b72;
            ACCENT = 0xff0b9e8f; ACCENT_PRESSED = 0xff08887b; ON_ACCENT = 0xffffffff; BRAND_LIGHT = 0xff111113;
            BORDER = 0xffe2e2e7; TRACK = 0xffd5d5db; GLASS = 0xe6ffffff;
        } else {
            BG = 0xff000000; SURFACE = 0xff141414; SURFACE_HI = 0xff1f1f1f; TEXT = 0xffffffff; MUTED = 0xffa3a3a3;
            ACCENT = 0xff5ef0dd; ACCENT_PRESSED = 0xff3fd6c2; ON_ACCENT = 0xff00201c; BRAND_LIGHT = 0xffffffff;
            BORDER = 0xff262626; TRACK = 0xff3a3a3a; GLASS = 0xd91a1a1a;
        }
        BRAND_MINT = ACCENT;
        android.view.Window w = a.getWindow();
        w.setStatusBarColor(BG); w.setNavigationBarColor(BG); w.getDecorView().setBackgroundColor(BG);
        int flags = w.getDecorView().getSystemUiVisibility();
        if (LIGHT) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        w.getDecorView().setSystemUiVisibility(flags);
    }
    static final int RADIUS = 16;
    /** Every screen's big title. */
    static final int PAGE = 30;

    // Motion tokens (see design canvas, board 4).
    static final android.view.animation.Interpolator EASE =
            new android.view.animation.PathInterpolator(0.2f, 0.8f, 0.2f, 1f);
    static final android.view.animation.Interpolator EASE_OUT =
            new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f); // answers at once, settles softly
    /** Sheets coming up and going down. */
    static final android.view.animation.Interpolator DRAWER =
            new android.view.animation.PathInterpolator(0.32f, 0.72f, 0f, 1f);
    /** Something that is already there changing place. */
    static final android.view.animation.Interpolator EASE_IN_OUT =
            new android.view.animation.PathInterpolator(0.77f, 0f, 0.175f, 1f);

    /** One of the app's own icons inside a line of text (instead of signs like › or ⋮, drawn differently by each phone). */
    static CharSequence icon(Context c, int drawable, int size, int color) { return withIcon(c, "", drawable, size, color); }
    static CharSequence withIcon(Context c, String text, int drawable, int size, int color) {
        android.graphics.drawable.Drawable d = c.getDrawable(drawable).mutate(); d.setTint(color); d.setBounds(0, 0, dp(c, size), dp(c, size));
        android.text.SpannableString s = new android.text.SpannableString(text + "\u00a0");
        s.setSpan(new android.text.style.ImageSpan(d, android.text.style.DynamicDrawableSpan.ALIGN_CENTER), text.length(), text.length() + 1, 0); return s;
    }


    private static Typeface display;
    /** Montserrat (variable, bundled under OFL) at weight 800 for titles; system sans if unavailable. */
    static synchronized Typeface display(Context c) {
        if (display == null) {
            try {
                display = new Typeface.Builder(c.getApplicationContext().getAssets(), "fonts/Montserrat.ttf")
                        .setFontVariationSettings("'wght' 800").build();
            } catch (Exception e) { display = null; }
            if (display == null) display = Typeface.create("sans-serif", Typeface.BOLD);
        }
        return display;
    }
    private static final android.util.SparseArray<Typeface> weights = new android.util.SparseArray<>();
    /** Montserrat at any weight (500 text, 600 buttons, 700 titles). */
    static synchronized Typeface weight(Context c, int w) {
        Typeface t = weights.get(w);
        if (t == null) {
            try { t = new Typeface.Builder(c.getApplicationContext().getAssets(), "fonts/Montserrat.ttf").setFontVariationSettings("'wght' " + w).build(); } catch (Exception e) { t = null; }
            if (t == null) t = Typeface.create("sans-serif", w >= 600 ? Typeface.BOLD : Typeface.NORMAL);
            weights.put(w, t);
        }
        return t;
    }
    /** Buttons and names; the plain letter of the phone only until the first screen has loaded ours. */
    static synchronized Typeface medium() { Typeface t = weights.get(600); return t != null ? t : Typeface.DEFAULT_BOLD; }
    static synchronized Typeface strong() { Typeface t = weights.get(700); return t != null ? t : Typeface.DEFAULT_BOLD; }
    private static Typeface black;
    /** Montserrat 900 for captions; null before the first Activity has loaded it. */
    static synchronized Typeface black(Context c) {
        if (black == null && c != null) {
            try {
                black = new Typeface.Builder(c.getApplicationContext().getAssets(), "fonts/Montserrat.ttf")
                        .setFontVariationSettings("'wght' 900").build();
            } catch (Exception e) { black = null; }
        }
        return black;
    }
    static Typeface blackIfLoaded() { synchronized (StudioUi.class) { return black; } }

    /** Respects the system "remove animations" setting. */
    static boolean motion() {
        return android.animation.ValueAnimator.areAnimatorsEnabled();
    }
    static boolean hapticsOn(Context c) { return c.getSharedPreferences("home", Context.MODE_PRIVATE).getBoolean("haptics", true); }
    static void setHaptics(Context c, boolean on) { c.getSharedPreferences("home", Context.MODE_PRIVATE).edit().putBoolean("haptics", on).apply(); }
    /**
     * A short, clearly felt click. Uses the vibrator directly: many phones (Samsung included) mute
     * View haptics unless "touch feedback" is on, so the app's own switch decides instead.
     */
    static void haptic(View v, boolean strong) {
        Context c = v.getContext();
        if (!hapticsOn(c)) return;
        try {
            android.os.Vibrator vib;
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                vib = ((android.os.VibratorManager) c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator();
            } else vib = (android.os.Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (vib == null || !vib.hasVibrator()) return;
            if (android.os.Build.VERSION.SDK_INT >= 29)
                vib.vibrate(android.os.VibrationEffect.createPredefined(strong ? android.os.VibrationEffect.EFFECT_HEAVY_CLICK : android.os.VibrationEffect.EFFECT_CLICK));
            else vib.vibrate(android.os.VibrationEffect.createOneShot(strong ? 30 : 18, 200));
        } catch (Exception ignored) { }
    }
    /** Button press: scale 0.97 in 100 ms + light haptic. Never consumes the touch. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    static void pressable(View v) { pressable(v, false); }
    /** @param feel vibrate on press: only for main actions (switches, ticks and drags vibrate on their own). */
    static void pressable(View v, boolean feel) {
        v.setOnTouchListener((view, e) -> {
            if (!view.isEnabled()) return false;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    if (feel) haptic(view, false);
                    if (motion()) view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(100).setInterpolator(EASE_OUT).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(100).setInterpolator(EASE_OUT).start();
                    break;
                default: break;
            }
            return false;
        });
    }
    /** Screen change: slide 24 dp + fade in 250 ms; backwards slides the other way. */
    static void enter(View v, boolean forward) {
        if (!motion()) { v.setAlpha(1f); v.setTranslationX(0f); return; }
        v.animate().cancel();
        // Short iOS-like slide: starts fast, settles softly; never feels slow.
        v.setAlpha(0f);
        v.setTranslationX(dp(v.getContext(), forward ? 36 : -36));
        v.setScaleX(0.985f); v.setScaleY(0.985f);
        v.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(EASE_OUT).start();
    }
    /** Cards arriving one after another, rising 8 dp. From the sixth on they come together: a long list is never waited for. */
    static void stagger(ViewGroup group) {
        if (!motion()) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            child.animate().cancel();
            child.setAlpha(0f);
            child.setTranslationY(dp(child.getContext(), 8));
            child.animate().alpha(1f).translationY(0f).setStartDelay(40L * Math.min(i, 6))
                    .setDuration(240).setInterpolator(EASE_OUT).start();
        }
    }
    /** Something finished well: short confirm vibration + a gentle pulse. */
    static void success(View v) {
        haptic(v, true);
        if (!motion()) return;
        v.animate().cancel();
        v.setScaleX(0.98f); v.setScaleY(0.98f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(400)
                .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
    }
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
                new int[]{0xff6b6b6b, primary ? ON_ACCENT : TEXT}));
        b.setTypeface(medium());
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{-android.R.attr.state_enabled}, shape(c, SURFACE, 0, RADIUS));
        bg.addState(new int[]{android.R.attr.state_pressed}, shape(c, primary ? ACCENT_PRESSED : SURFACE_HI, 0, RADIUS));
        bg.addState(new int[]{}, shape(c, primary ? ACCENT : SURFACE, primary ? 0 : BORDER, RADIUS));
        b.setBackground(bg);
        b.setElevation(0);
        b.setStateListAnimator(null);
        pressable(b, primary);
    }
    /** Text box that never takes part in autofill ("save as profile / password"). */
    static EditText edit(Context c) {
        // Samsung Pass still offered passwords here: the box now says it holds nothing to autofill at all.
        EditText e = new EditText(c) {
            @Override public int getAutofillType() { return View.AUTOFILL_TYPE_NONE; }
            @Override public void onProvideAutofillStructure(android.view.ViewStructure s, int flags) { }
            @Override public void autofill(android.view.autofill.AutofillValue v) { }
        };
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        e.setImeOptions(e.getImeOptions() | android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        return e;
    }
    /** Drops any pending autofill session so no "save?" prompt appears when leaving a screen. */
    static void cancelAutofill(android.app.Activity a) {
        try { android.view.autofill.AutofillManager m = a.getSystemService(android.view.autofill.AutofillManager.class); if (m != null) m.cancel(); }
        catch (Exception ignored) { }
    }
    static void field(EditText e) {
        Context c = e.getContext();
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(15);
        e.setMinHeight(dp(c, 48));
        e.setBackground(shape(c, SURFACE, BORDER, RADIUS));
        e.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
    }
    static void decorate(View view) {
        if (view instanceof Button && !(view instanceof CompoundButton)) button((Button)view, false);
        else if (view instanceof EditText) field((EditText)view);
        else if (view instanceof Switch) {
            ((Switch)view).setTextColor(TEXT);
            styleSwitch((Switch) view);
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
        // The "D" is the one of the app icon (the open D with the mint play inside), not a plain letter.
        try {
            android.graphics.drawable.Drawable outer = c.getDrawable(R.drawable.wordmark_d_outer).mutate(), inner = c.getDrawable(R.drawable.wordmark_d_inner).mutate();
            outer.setTint(BRAND_LIGHT); inner.setTint(BRAND_MINT);
            android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{outer, inner});
            // Drawn exactly as tall as a capital letter of the font, standing on the line, with a small gap after it
            // (it sat low and pressed against the "e").
            name.setSpan(new android.text.style.ReplacementSpan() {
                private final android.graphics.Rect cap = new android.graphics.Rect();
                private int capHeight(android.graphics.Paint p) { p.getTextBounds("D", 0, 1, cap); return Math.max(1, cap.height()); }
                @Override public int getSize(android.graphics.Paint p, CharSequence t, int start, int end, android.graphics.Paint.FontMetricsInt fm) {
                    if (fm != null) p.getFontMetricsInt(fm);
                    int h = capHeight(p); return Math.round(h * 44f / 50f + h * .14f);
                }
                @Override public void draw(android.graphics.Canvas cv, CharSequence t, int start, int end, float x, int top, int y, int bottom, android.graphics.Paint p) {
                    int h = capHeight(p), w = Math.round(h * 44f / 50f);
                    d.setBounds(Math.round(x), y - h, Math.round(x) + w, y);
                    d.draw(cv);
                }
            }, 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } catch (Exception ignored) { }
        view.setText(name);
        view.setTextSize(size);
        view.setTypeface(display(c));
        view.setLetterSpacing(-0.02f);
        view.setSingleLine(true);
        return view;
    }
    /** Back: a round button with an arrow, then where it goes, in the same size as the options. */
    static LinearLayout back(Context c, String label, Runnable action) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 48));
        ImageView arrow = new ImageView(c);
        arrow.setImageResource(R.drawable.ic_back);
        arrow.setImageTintList(ColorStateList.valueOf(TEXT));
        arrow.setPadding(dp(c, 9), dp(c, 9), dp(c, 9), dp(c, 9));
        arrow.setBackground(shape(c, SURFACE, BORDER, 20));
        row.addView(arrow, new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)));
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(17);
        t.setTextColor(TEXT);
        t.setTypeface(medium());
        t.setPadding(dp(c, 12), 0, dp(c, 8), 0);
        row.addView(t);
        row.setClickable(true);
        row.setContentDescription("Volver a " + label);
        row.setOnClickListener(v -> action.run());
        pressable(row);
        return row;
    }
    /** Round icon button (undo, redo…). */
    static ImageView iconButton(Context c, int icon, String label, Runnable action) {
        ImageView b = new ImageView(c);
        b.setImageResource(icon);
        b.setImageTintList(ColorStateList.valueOf(TEXT));
        b.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        b.setBackground(shape(c, SURFACE, BORDER, 22));
        b.setContentDescription(label);
        b.setOnClickListener(v -> action.run());
        pressable(b);
        return b;
    }

    static void heading(LinearLayout parent, String text) {
        TextView t = new TextView(parent.getContext());
        t.setText(text);
        t.setTextSize(PAGE);
        t.setTextColor(TEXT);
        t.setTypeface(display(parent.getContext()));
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

    /** Stopped or failed work. */
    static final int ALERT = 0xffe5383b;

    /** Progress remains above the scrolling content. Percentages come only from real counters. */
    static final class ProgressPanel extends LinearLayout {
        final TextView message;
        final ProgressBar bar;
        final TextView cancel;
        /** Mini bar: what kind of state (working / stopped) on the left, pause or resume on the right. */
        final ImageView icon, action;
        private Runnable onCancel, onAction;
        /** Cancel lives in the panel that opens with a tap; the bar itself keeps one button: pause or resume. */
        void onCancel(Runnable r) { onCancel = r; }
        void onAction(Runnable r) { onAction = r; action.setOnClickListener(r == null ? null : v -> { haptic(v, false); r.run(); }); }
        void cancelVisible(boolean on) { action.setVisibility(on && onAction != null ? VISIBLE : GONE); }
        private void paintIcons() {
            // Paused: the pause sign; only an error gets the warning triangle (a paused job looked like a failure).
            boolean failed = alerting && message != null && message.getText().toString().toLowerCase(java.util.Locale.ROOT).matches("(?s).*(falló|falta tu|no sirve|no hay espacio|se interrumpi).*");
            icon.setImageResource(!alerting ? R.drawable.ic_sync : failed ? R.drawable.ic_alert : R.drawable.ic_pause);
            icon.setImageTintList(ColorStateList.valueOf(alerting ? ALERT : ACCENT));
            action.setImageResource(alerting ? R.drawable.ic_play : R.drawable.ic_pause);
            action.setContentDescription(alerting ? "Reanudar" : "Pausar");
            spin();
        }
        /** The arrows turn while work goes on (they stood still before), and stop when it is paused or failed. */
        private android.animation.ObjectAnimator spinner;
        private void spin() {
            boolean on = busy && !alerting && motion();
            if (on && spinner == null) {
                spinner = android.animation.ObjectAnimator.ofFloat(icon, View.ROTATION, 0f, 360f);
                spinner.setDuration(1100); spinner.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                spinner.setInterpolator(new android.view.animation.LinearInterpolator());
                spinner.start();
            } else if (!on && spinner != null) { spinner.cancel(); spinner = null; icon.setRotation(0); }
        }
        /** Nothing left to show (the job was discarded or finished): the red stopped card goes away. */
        void clearStopped() { if (alerting || waits) { waits = false; alert(false); cancelVisible(false); if (!busy) setVisibility(GONE); } }
        private boolean busy;
        private static final Pattern PERCENT = Pattern.compile("(?<!\\d)(\\d{1,3})\\s*%");
        ProgressPanel(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 12));
            // A raised card that never melts into the page: its own fill and a visible border.
            setBackground(shape(c, LIGHT ? 0xffffffff : 0xff1c1c1e, LIGHT ? 0xffcfcfd6 : 0xff3a3a3c, 16));
            setElevation(dp(c, LIGHT ? 3 : 0));
            message = new TextView(c);
            message.setTextSize(13);
            message.setTextColor(TEXT);
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            message.setMaxLines(2);
            message.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout top = new LinearLayout(c);
            top.setGravity(Gravity.CENTER_VERTICAL);
            icon = new ImageView(c);
            LayoutParams icp = new LayoutParams(dp(c, 20), dp(c, 20));
            icp.rightMargin = dp(c, 10);
            top.addView(icon, icp);
            top.addView(message, new LayoutParams(0, -2, 1));
            action = new ImageView(c);
            action.setPadding(dp(c, 10), dp(c, 10), dp(c, 6), dp(c, 10));
            action.setImageTintList(ColorStateList.valueOf(TEXT));
            action.setVisibility(GONE);
            top.addView(action, new LayoutParams(dp(c, 40), dp(c, 40)));
            // "Cancelar" right on the bar: stops the job and throws it away (asks first).
            cancel = new TextView(c);
            cancel.setText("Cancelar"); cancel.setTextSize(13); cancel.setTextColor(ALERT);
            cancel.setTypeface(medium());
            cancel.setPadding(dp(c, 12), dp(c, 6), 0, dp(c, 6));
            cancel.setVisibility(GONE);
            paintIcons();
            addView(top, new LayoutParams(-1, -2));
            bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            bar.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(TRACK)); // visible track on black
            LayoutParams p = new LayoutParams(-1, dp(c, 4));
            p.topMargin = dp(c, 6);
            addView(bar, p);
            bar.setVisibility(GONE);
            setVisibility(GONE); // only shows when there is something to say
        }
        // A job still running in the background keeps the bar (it went away while a clip was being redone).
        private final Runnable hide = () -> { if (!busy && !com.clipstudio.local.ProcessingService.running) setVisibility(GONE); };
        void busy(boolean active) {
            if(busy==active)return;
            busy = active; waits = false;
            spin();
            removeCallbacks(hide);
            if (active) setVisibility(VISIBLE); else postDelayed(hide, 4000);
            bar.setVisibility(active ? VISIBLE : GONE);
            icon.setVisibility(active || alerting ? VISIBLE : GONE);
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
        /** Paused job: stays on screen, grey bar frozen at its percent, until resumed or discarded. */
        void paused(String text, int percent) {
            busy = false; waits = false;
            spin();
            removeCallbacks(hide);
            setVisibility(VISIBLE);
            message.setText(text);
            icon.setVisibility(VISIBLE);
            bar.setVisibility(VISIBLE);
            bar.setIndeterminate(false);
            // Stopped (paused or error) stands out in red: intense red edge, pale red inside.
            alert(true);
            paintIcons();
            bar.setProgressTintList(ColorStateList.valueOf(ALERT));
            bar.setProgress(Math.max(0, Math.min(100, percent)));
        }
        /** Stopped until its hour, and nothing to do about it: calm, not red. */
        void waiting(String text, int percent) {
            paused(text, percent); alert(false); waits = true; bar.setProgressTintList(ColorStateList.valueOf(MUTED)); icon.setImageTintList(ColorStateList.valueOf(MUTED));
            action.setVisibility(GONE); // nothing to pause; the panel it opens has "Intentar ya"
        }
        private boolean waits;
        /** The clip editor wants the room: there the bar only shows for the editor's own work. */
        private int wanted = GONE;
        private java.util.function.BooleanSupplier hiddenWhen;
        void hideWhen(java.util.function.BooleanSupplier s) { hiddenWhen = s; }
        @Override public void setVisibility(int v) { wanted = v; super.setVisibility(hiddenWhen != null && hiddenWhen.getAsBoolean() ? GONE : v); }
        void recheck() { setVisibility(wanted); }
        private long noteAt = -10000;
        /** A short message just said (like "MP4 guardado"): it shows even in the editor. */
        boolean noting() { return !busy && !alerting && !waits && android.os.SystemClock.uptimeMillis() - noteAt < 4500; }
        private boolean alerting;
        private void alert(boolean on) {
            if (alerting == on) return;
            alerting = on;
            Context c = getContext();
            setBackground(on ? shape(c, LIGHT ? 0xffffecec : 0xff3a1416, ALERT, 16)
                    : shape(c, LIGHT ? 0xffffffff : 0xff1c1c1e, LIGHT ? 0xffcfcfd6 : 0xff3a3a3c, 16));
            if (on) ((GradientDrawable) getBackground()).setStroke(dp(c, 2), ALERT);
            paintIcons();
        }
        void show(String text, int percent) {
            if ((text == null || text.trim().isEmpty()) && !busy) { setVisibility(GONE); return; }
            if (!busy) noteAt = android.os.SystemClock.uptimeMillis();
            alert(false); if (waits) { waits = false; paintIcons(); }
            icon.setVisibility(busy ? VISIBLE : GONE);
            bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
            setVisibility(VISIBLE);
            removeCallbacks(hide);
            if (!busy) postDelayed(hide, 4000);
            message.setText(percent>=0 && !String.valueOf(text).contains("%")?text+" ("+Math.min(100,percent)+"%)":text);
            if (!busy) return;
            bar.setIndeterminate(percent < 0);
            if (percent >= 0) bar.setProgress(Math.min(100, percent), motion());
        }
    }

    /** Bottom navigation: one place to move between sections, like a native app. */
    static final class TabBar extends LinearLayout {
        private final java.util.List<LinearLayout> tabs = new java.util.ArrayList<>();
        TabBar(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setBackgroundColor(BG);
            setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
        }
        View addTab(String label, int icon, Runnable action) {
            Context c = getContext();
            LinearLayout tab = new LinearLayout(c);
            tab.setOrientation(VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setMinimumHeight(dp(c, 56));
            tab.setClickable(true);
            tab.setFocusable(true);
            tab.setContentDescription(label);
            ImageView image = new ImageView(c);
            image.setImageResource(icon);
            LayoutParams ip = new LayoutParams(dp(c, 24), dp(c, 24));
            ip.gravity = Gravity.CENTER_HORIZONTAL;
            tab.addView(image, ip);
            TextView text = new TextView(c);
            text.setText(label);
            text.setTextSize(12); text.setTypeface(medium());
            text.setPadding(0, dp(c, 5), 0, 0);
            text.setGravity(Gravity.CENTER);
            text.setSingleLine(true);
            LayoutParams tp = new LayoutParams(-2, -2);
            tp.gravity = Gravity.CENTER_HORIZONTAL;
            tab.addView(text, tp);
            tab.setOnClickListener(v -> action.run());
            pressable(tab);
            addView(tab, new LayoutParams(0, -2, 1));
            tabs.add(tab);
            select(-1);
            return tab;
        }
        private final android.graphics.Paint glow = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float at = -1; private android.animation.ValueAnimator run;
        /** A soft pill behind the icon of the tab you are in; it glides to the next one. */
        @Override protected void dispatchDraw(android.graphics.Canvas k) {
            if (at >= 0 && !tabs.isEmpty()) {
                int i = (int) Math.floor(at), next = Math.min(tabs.size() - 1, i + 1); float x = middle(i) + (middle(next) - middle(i)) * (at - i), w = dp(getContext(), 28), h = dp(getContext(), 15);
                View icon = tabs.get(i).getChildAt(0); float y = tabs.get(i).getTop() + icon.getTop() + icon.getHeight() / 2f;
                glow.setColor(ACCENT); glow.setAlpha(LIGHT ? 34 : 38); k.drawRoundRect(x - w, y - h, x + w, y + h, h, h, glow);
            }
            super.dispatchDraw(k);
        }
        private float middle(int i) { View t = tabs.get(i); return t.getLeft() + t.getWidth() / 2f; }
        void select(int index) {
            if (run != null) run.cancel();
            if (index < 0 || at < 0 || !isLaidOut() || !motion()) { at = index; invalidate(); }
            else if (at != index) {
                run = android.animation.ValueAnimator.ofFloat(at, index); run.setDuration(220); run.setInterpolator(EASE_OUT);
                run.addUpdateListener(v -> { at = (float) v.getAnimatedValue(); invalidate(); }); run.start();
            }
            for (int i = 0; i < tabs.size(); i++) {
                int color = i == index ? ACCENT : MUTED;
                LinearLayout tab = tabs.get(i);
                ((ImageView) tab.getChildAt(0)).setImageTintList(ColorStateList.valueOf(color));
                ((TextView) tab.getChildAt(1)).setTextColor(color);
                tab.setSelected(i == index);
            }
        }
    }

    /** Compact tappable row: title, optional detail, chevron. For secondary actions. */
    static LinearLayout row(Context c, String title, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 16), dp(c, 14), dp(c, 12), dp(c, 14));
        row.setMinimumHeight(dp(c, 64));
        row.setBackground(shape(c, SURFACE, 0, 16));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setTypeface(medium());
        texts.addView(t);
        TextView d = new TextView(c);
        d.setTextSize(13);
        d.setTextColor(MUTED);
        d.setMaxLines(2);
        d.setEllipsize(android.text.TextUtils.TruncateAt.END);
        d.setPadding(0, dp(c, 2), 0, 0);
        texts.addView(d);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView chevron = new ImageView(c);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setImageTintList(ColorStateList.valueOf(MUTED));
        row.addView(chevron, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        pressable(row);
        rowDetail(row, detail);
        return row;
    }
    /** Sets the grey explanation line of a section item/toggle row, adding it if the row had none. */
    static void rowDetailIn(LinearLayout row, String detail) {
        LinearLayout texts = (LinearLayout) row.getChildAt(0);
        TextView d;
        if (texts.getChildCount() > 1) d = (TextView) texts.getChildAt(1);
        else {
            d = new TextView(row.getContext());
            d.setTextSize(13); d.setTextColor(MUTED); d.setPadding(0, dp(row.getContext(), 2), 0, 0);
            texts.addView(d);
        }
        d.setText(detail == null ? "" : detail);
        d.setVisibility(detail == null || detail.isEmpty() ? View.GONE : View.VISIBLE);
    }
    static void rowDetail(LinearLayout row, String detail) {
        TextView d = (TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(1);
        d.setText(detail == null ? "" : detail);
        d.setVisibility(detail == null || detail.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---------- grouped settings ----------

    /** A titled group: small caption above, items inside one rounded card separated by hairlines. */
    static LinearLayout section(LinearLayout parent, String title, String caption) {
        Context c = parent.getContext();
        // Clear order of sizes: page title > section title (18, bold) > option (16) > explanation (13).
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(18);
        t.setAllCaps(false);
        t.setTextColor(TEXT);
        t.setTypeface(strong());
        t.setPadding(dp(c, 4), dp(c, 26), 0, dp(c, caption == null ? 10 : 2));
        parent.addView(t);
        if (caption != null) {
            TextView d = new TextView(c);
            d.setText(caption);
            d.setTextSize(14);
            d.setTextColor(MUTED);
            d.setPadding(dp(c, 4), 0, 0, dp(c, 10));
            parent.addView(d);
        }
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(shape(c, SURFACE, 0, 16));
        parent.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    /**
     * How many pages: "−  3  +" and, on the same line, "Sin límite" (0). One number instead of a row of choices.
     */
    static void pages(LinearLayout card, String title, int value, java.util.function.IntConsumer changed) {
        Context c = card.getContext();
        if (card.getChildCount() > 0) divider(card);
        LinearLayout box = new LinearLayout(c); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        TextView t = new TextView(c); t.setText(title); t.setTextSize(16); t.setTextColor(TEXT); box.addView(t);
        LinearLayout row = new LinearLayout(c); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(c, 8), 0, 0);
        final int[] v = {value < 0 ? 0 : value}, last = {value > 0 ? value : 2};
        TextView minus = new TextView(c), number = new TextView(c), plus = new TextView(c), none = new TextView(c);
        for (TextView b : new TextView[]{minus, plus}) {
            b.setTextSize(20); b.setGravity(Gravity.CENTER); b.setTextColor(TEXT);
            b.setBackground(shape(c, SURFACE_HI, 0, 24)); pressable(b);
        }
        minus.setText(icon(c, R.drawable.ic_minus, 20, TEXT)); plus.setText(icon(c, R.drawable.ic_plus, 20, TEXT)); minus.setContentDescription("Menos"); plus.setContentDescription("Más");
        minus.setContentDescription("Una hoja menos"); plus.setContentDescription("Una hoja más");
        number.setTextSize(18); number.setGravity(Gravity.CENTER); number.setTextColor(TEXT);
        number.setTypeface(medium());
        none.setText("Sin límite"); none.setTextSize(14); none.setGravity(Gravity.CENTER);
        none.setPadding(dp(c, 16), 0, dp(c, 16), 0); pressable(none);
        Runnable paint = () -> {
            boolean unlimited = v[0] == 0;
            number.setText(unlimited ? "–" : String.valueOf(v[0]));
            number.setAlpha(unlimited ? .4f : 1f);
            none.setBackground(shape(c, unlimited ? ACCENT : SURFACE_HI, 0, 20));
            none.setTextColor(unlimited ? ON_ACCENT : TEXT);
        };
        minus.setOnClickListener(x -> { v[0] = v[0] == 0 ? last[0] : Math.max(1, v[0] - 1); last[0] = v[0]; paint.run(); changed.accept(v[0]); haptic(x, false); });
        plus.setOnClickListener(x -> { v[0] = v[0] == 0 ? last[0] : Math.min(20, v[0] + 1); last[0] = v[0]; paint.run(); changed.accept(v[0]); haptic(x, false); });
        none.setOnClickListener(x -> { if (v[0] != 0) last[0] = v[0]; v[0] = 0; paint.run(); changed.accept(0); haptic(x, false); });
        row.addView(minus, new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44)));
        row.addView(number, new LinearLayout.LayoutParams(dp(c, 52), -2));
        row.addView(plus, new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44)));
        View gap = new View(c); row.addView(gap, new LinearLayout.LayoutParams(0, 1, 1));
        row.addView(none, new LinearLayout.LayoutParams(-2, dp(c, 40)));
        box.addView(row);
        card.addView(box);
        paint.run();
    }

    static void divider(LinearLayout card) {
        if (card.getChildCount() == 0) return;
        Context c = card.getContext();
        View line = new View(c);
        line.setBackgroundColor(BORDER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, 1) / 2));
        p.leftMargin = dp(c, 16);
        card.addView(line, p);
    }

    private static LinearLayout texts(Context c, String title, String detail) {
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(16);
        t.setTextColor(TEXT);
        texts.addView(t);
        if (detail != null && !detail.isEmpty()) {
            TextView d = new TextView(c);
            d.setText(detail);
            d.setTextSize(13);
            d.setTextColor(MUTED);
            d.setPadding(0, dp(c, 2), 0, 0);
            texts.addView(d);
        }
        return texts;
    }

    /** Title + one-line explanation on the left, switch on the right. The whole row toggles. */
    static void toggle(LinearLayout card, String title, String detail, android.widget.CompoundButton toggle) {
        Context c = card.getContext();
        divider(card);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 64));
        row.setPadding(dp(c, 16), dp(c, 12), dp(c, 12), dp(c, 12));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.rightMargin = dp(c, 12);
        row.addView(texts(c, title, detail), tp);
        toggle.setText("");
        if (toggle instanceof android.widget.Switch) styleSwitch((android.widget.Switch) toggle);
        if (toggle.getParent() != null) ((ViewGroup) toggle.getParent()).removeView(toggle);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.gravity = Gravity.CENTER_VERTICAL;
        row.addView(toggle, sp);
        pressable(row); row.setOnClickListener(v -> { haptic(v, false); toggle.toggle(); });
        card.addView(row);
    }

    /** A tick-box row; {@code sub} indents it under the row above (an option of that option). */
    /** The app's one "chosen" mark: turquoise circle with a white ✓; an empty ring when not chosen. */
    static android.graphics.drawable.Drawable circleMark(Context c, boolean on) {
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        if (!on) { ring.setColor(0x00000000); ring.setStroke(dp(c, 2), TRACK); return ring; }
        ring.setColor(ACCENT);
        android.graphics.drawable.Drawable tick = c.getDrawable(R.drawable.ic_check).mutate();
        tick.setTint(ON_ACCENT);
        android.graphics.drawable.LayerDrawable both = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{ring, tick});
        int inset = dp(c, 3);
        both.setLayerInset(1, inset, inset, inset, inset);
        return both;
    }
    /** Same mark as a check box button (checked / not checked). */
    static android.graphics.drawable.Drawable circleCheck(Context c) {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_checked}, circleMark(c, true));
        s.addState(new int[]{}, circleMark(c, false));
        return s;
    }
    /** Puts the mark on a small view (lists of options). */
    static void mark(View v, boolean on) { v.setBackground(circleMark(v.getContext(), on)); }

    static void check(LinearLayout card, String title, String detail, CheckBox box, boolean sub) {
        Context c = card.getContext();
        divider(card);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // The box sits on the same line as the title (not centered between title and explanation).
        row.setGravity(Gravity.TOP);
        row.setMinimumHeight(dp(c, 60));
        row.setPadding(dp(c, 10), dp(c, 12), dp(c, 16), dp(c, 12)); // all boxes in one column
        box.setText("");
        box.setButtonTintList(null);
        box.setButtonDrawable(null);
        box.setBackground(circleCheck(c));
        box.setClickable(false);
        box.setMinWidth(0); box.setMinHeight(0); box.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24));
        bp.topMargin = 0; bp.leftMargin = dp(c, 4); bp.rightMargin = dp(c, 12);
        row.addView(box, bp);
        row.addView(texts(c, title, detail), new LinearLayout.LayoutParams(0, -2, 1));
        row.setClickable(true);
        pressable(row); row.setOnClickListener(v -> { haptic(v, false); box.toggle(); });
        card.addView(row);
    }
    /** Label + explanation above a text box, inside a card. */
    static void fieldRow(LinearLayout card, String title, String detail, EditText field) {
        Context c = card.getContext();
        divider(card);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 14));
        box.addView(texts(c, title, detail));
        field(field);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(c, 10);
        box.addView(field, p);
        card.addView(box);
    }

    /**
     * A select that looks like the rest of the app: a field with the current value and a chevron,
     * opening a Sheet. The hidden Spinner keeps the old API (positions, listeners) working.
     */
    static final class Picker extends android.widget.Spinner {
        final TextView selector;
        private final String[] options;
        Picker(Context c, String title, String[] options) {
            super(c);
            this.options = options;
            setAdapter(new android.widget.ArrayAdapter<>(c, android.R.layout.simple_spinner_dropdown_item, options));
            selector = new TextView(c);
            selector.setTextSize(16);
            selector.setTextColor(TEXT);
            selector.setGravity(Gravity.CENTER_VERTICAL);
            selector.setMinHeight(dp(c, 54));
            selector.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
            selector.setBackground(shape(c, SURFACE, BORDER, RADIUS));
            selector.setCompoundDrawablePadding(dp(c, 8));
            selector.setClickable(true);
            selector.setOnClickListener(v -> {
                if (!isEnabled()) return;
                new Sheet(c).setTitle(title == null ? "Elige una opción" : title).setItems(options, (d, i) -> {
                    setSelection(i);
                    OnItemSelectedListener l = getOnItemSelectedListener();
                    if (l != null) l.onItemSelected(this, null, i, i);
                }).show();
            });
            pressable(selector);
            super.setVisibility(GONE);
            paint(0);
        }
        private void paint(int p) {
            if (selector == null || p < 0 || p >= options.length) return;
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(options[p]);
            selector.setText(b);
            selector.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, chevron(getContext()), null);
        }
        @Override public void setSelection(int position) { super.setSelection(position); paint(position); }
        @Override public void setSelection(int position, boolean animate) { super.setSelection(position, animate); paint(position); }
        @Override public void setVisibility(int v) { super.setVisibility(GONE); if (selector != null) selector.setVisibility(v); }
        @Override public void setEnabled(boolean e) { super.setEnabled(e); if (selector != null) selector.setAlpha(e ? 1f : 0.45f); }
    }
    static android.graphics.drawable.Drawable chevron(Context c) {
        android.graphics.drawable.Drawable d = new android.graphics.drawable.Drawable() {
            final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(android.graphics.Canvas canvas) {
                p.setColor(MUTED); p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(dp(c, 2));
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                android.graphics.Rect r = getBounds(); float cx = r.exactCenterX(), cy = r.exactCenterY(), k = dp(c, 4);
                canvas.drawLine(cx - k, cy - k / 2f, cx, cy + k / 2f, p); canvas.drawLine(cx, cy + k / 2f, cx + k, cy - k / 2f, p);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
        d.setBounds(0, 0, dp(c, 20), dp(c, 20));
        return d;
    }

    /**
     * iPhone-style switch: a white round knob on a grey (off) or turquoise (on) track.
     * In light mode the knob has a thin border so the white never melts into the page.
     */
    static void styleSwitch(android.widget.Switch sw) {
        Context c = sw.getContext();
        int onTrack = 0xff0b9e8f, offTrack = LIGHT ? 0xffc9c9cf : 0xff4a4a4f;
        android.graphics.drawable.StateListDrawable track = new android.graphics.drawable.StateListDrawable();
        GradientDrawable on = shape(c, onTrack, 0, 16); on.setSize(dp(c, 52), dp(c, 32));
        GradientDrawable off = shape(c, offTrack, 0, 16); off.setSize(dp(c, 52), dp(c, 32));
        track.addState(new int[]{android.R.attr.state_checked}, on); track.addState(new int[]{}, off);
        android.graphics.drawable.StateListDrawable thumb = new android.graphics.drawable.StateListDrawable();
        GradientDrawable kOn = new GradientDrawable(); kOn.setShape(GradientDrawable.OVAL); kOn.setColor(0xffffffff);
        kOn.setSize(dp(c, 26), dp(c, 26));
        GradientDrawable kOff = new GradientDrawable(); kOff.setShape(GradientDrawable.OVAL); kOff.setColor(0xffffffff);
        kOff.setSize(dp(c, 26), dp(c, 26));
        if (LIGHT) { kOn.setStroke(Math.max(1, dp(c, 1)) + 1, 0xff08887b); kOff.setStroke(Math.max(1, dp(c, 1)) + 1, 0xff9a9aa2); }
        thumb.addState(new int[]{android.R.attr.state_checked}, new android.graphics.drawable.InsetDrawable(kOn, dp(c, 3)));
        thumb.addState(new int[]{}, new android.graphics.drawable.InsetDrawable(kOff, dp(c, 3)));
        sw.setTrackDrawable(track); sw.setThumbDrawable(thumb);
        sw.setTrackTintList(null); sw.setThumbTintList(null);
        sw.setShowText(false);
        sw.setSwitchMinWidth(dp(c, 52));
        sw.setOnClickListener(v -> haptic(v, false));
    }

    /** Rounded search field with a magnifier; calls back on every change (accent-insensitive callers). */
    static EditText search(Context c, String hint, java.util.function.Consumer<String> changed) {
        EditText e = edit(c);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setTextSize(16);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        e.setBackground(shape(c, SURFACE, 0, 24));
        e.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        e.setMinHeight(dp(c, 48));
        android.graphics.drawable.Drawable icon = c.getDrawable(R.drawable.ic_search).mutate();
        icon.setTint(MUTED);
        icon.setBounds(0, 0, dp(c, 20), dp(c, 20));
        e.setCompoundDrawablesRelative(icon, null, null, null);
        e.setCompoundDrawablePadding(dp(c, 10));
        e.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence t, int a, int b, int d) { }
            public void onTextChanged(CharSequence t, int a, int b, int d) { }
            public void afterTextChanged(android.text.Editable t) { changed.accept(t.toString()); }
        });
        return e;
    }

    /** Lowercase without accents, for searching "Itzjak" with "itzjak" or "Pesaj" with "pésaj". */
    static String fold(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{Mn}+", "");
    }

    /** Tappable item that opens something: title, explanation, chevron. */
    static void item(LinearLayout card, String title, String detail, Runnable action) {
        Context c = card.getContext();
        divider(card);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 64));
        row.setPadding(dp(c, 16), dp(c, 12), dp(c, 12), dp(c, 12));
        row.addView(texts(c, title, detail), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView chevron = new ImageView(c);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setImageTintList(ColorStateList.valueOf(MUTED));
        row.addView(chevron, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
        row.setClickable(true);
        pressable(row); row.setOnClickListener(v -> action.run());
        card.addView(row);
    }

    /** One-of-several choice shown as pills (replaces dropdowns). */
    /** @return repaints the pills when the value is restored from outside. */
    static java.util.function.IntConsumer choice(LinearLayout card, String title, String detail, String[] options, int selected, java.util.function.IntConsumer picked) {
        Context c = card.getContext();
        divider(card);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 14));
        box.addView(texts(c, title, detail));
        // Pills per row: as many as fit with their full text at 14 sp; the rest wrap to new rows.
        float scale = c.getResources().getConfiguration().fontScale;
        int widthDp = Math.min(640, c.getResources().getConfiguration().screenWidthDp) - 64;
        android.graphics.Paint measure = new android.graphics.Paint();
        measure.setTypeface(medium()); measure.setTextSize(14 * scale * c.getResources().getDisplayMetrics().density);
        float widest = 0;
        for (String o : options) widest = Math.max(widest, measure.measureText(o));
        int pillPx = Math.round(widest) + dp(c, 28);
        int availPx = dp(c, Math.max(200, widthDp));
        int perRow = options.length;
        while (perRow > 1 && perRow * pillPx + (perRow - 1) * dp(c, 8) > availPx) perRow--;
        // All of them fit in one row when each takes only what its own word needs (three used to break into 2 + 1).
        float sum = (options.length - 1) * dp(c, 8); for (String o : options) sum += measure.measureText(o) + dp(c, 24);
        final boolean own = perRow < options.length && sum <= availPx; if (own) perRow = options.length;
        int rows = (options.length + perRow - 1) / perRow;
        perRow = (options.length + rows - 1) / rows; // balanced rows: 2+2, not 3+1
        LinearLayout pills = null;
        java.util.List<TextView> all = new java.util.ArrayList<>();
        for (int i = 0; i < options.length; i++) {
            if (i % perRow == 0) {
                pills = new LinearLayout(c);
                pills.setOrientation(LinearLayout.HORIZONTAL);
                pills.setPadding(0, dp(c, i == 0 ? 10 : 8), 0, 0);
                box.addView(pills);
            }
            final int index = i;
            TextView pill = new TextView(c);
            pill.setText(options[i]);
            pill.setTextSize(14);
            pill.setGravity(Gravity.CENTER);
            pill.setMaxLines(2);
            pill.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
            pill.setMinHeight(dp(c, 44));
            pill.setClickable(true);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, own ? measure.measureText(options[i]) + dp(c, 24) : 1);
            if (own) pill.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
            if (i % perRow > 0) p.leftMargin = dp(c, 8);
            pills.addView(pill, p);
            all.add(pill);
            if (i == options.length - 1) for (int k = (i % perRow) + 1; k < perRow; k++) {
                View spacer = new View(c); LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1); sp.leftMargin = dp(c, 8); pills.addView(spacer, sp);
            }
            pressable(pill); pill.setTypeface(medium()); pill.setOnClickListener(v -> { paintPills(all, index); picked.accept(index); });
            pressable(pill);
        }
        paintPills(all, selected);
        card.addView(box);
        return index -> paintPills(all, index);
    }

    private static void paintPills(java.util.List<TextView> all, int selected) {
        for (int i = 0; i < all.size(); i++) {
            TextView p = all.get(i);
            Context c = p.getContext();
            boolean on = i == selected;
            p.setBackground(shape(c, on ? ACCENT : SURFACE_HI, 0, 22));
            p.setTextColor(on ? ON_ACCENT : TEXT); p.setSelected(on);
        }
    }

    private static LinearLayout.LayoutParams cardParams(Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.leftMargin = dp(c, 12); p.rightMargin = dp(c, 12); p.topMargin = dp(c, 6); p.bottomMargin = dp(c, 6);
        return p;
    }
    static LinearLayout shell(android.app.Activity a, ScrollView scroll, ProgressPanel progress, View bottom) {
        LinearLayout root = shell(a, scroll, progress);
        if (bottom != null) {
            // Progress sits right above the tab bar, where the thumb already is.
            root.removeView(progress);
            root.addView(progress, cardParams(a));
            View line = new View(a);
            line.setBackgroundColor(BORDER);
            root.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(a, 1) / 2)));
            root.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        }
        return root;
    }

    static LinearLayout shell(android.app.Activity a, ScrollView scroll, ProgressPanel progress) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(progress, cardParams(a));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        // Class details are not a login: never offer to save them as a profile or password.
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        a.getWindow().getDecorView().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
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
    /** Opens by growing from 0 to its height (what is below slides down), no fly-in. */
    static void expand(android.view.View v){
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(((android.view.View)v.getParent()).getWidth()-dp(v.getContext(),32),android.view.View.MeasureSpec.AT_MOST),android.view.View.MeasureSpec.UNSPECIFIED);
        int target=v.getMeasuredHeight();
        v.getLayoutParams().height=0;v.setAlpha(0f);v.setVisibility(android.view.View.VISIBLE);v.requestLayout();
        android.animation.ValueAnimator a=android.animation.ValueAnimator.ofInt(0,target);a.setDuration(220);a.setInterpolator(StudioUi.EASE_OUT);
        a.addUpdateListener(x->{v.getLayoutParams().height=(int)x.getAnimatedValue();v.setAlpha(x.getAnimatedFraction());v.requestLayout();});
        a.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator an){v.getLayoutParams().height=-2;v.requestLayout();}});
        a.start();
    }
    static void collapse(android.view.View v){
        int from=v.getHeight();
        android.animation.ValueAnimator a=android.animation.ValueAnimator.ofInt(from,0);a.setDuration(180);a.setInterpolator(StudioUi.EASE_OUT);
        a.addUpdateListener(x->{v.getLayoutParams().height=(int)x.getAnimatedValue();v.setAlpha(1f-x.getAnimatedFraction());v.requestLayout();});
        a.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator an){v.setVisibility(android.view.View.GONE);v.getLayoutParams().height=-2;}});
        a.start();
    }
}
