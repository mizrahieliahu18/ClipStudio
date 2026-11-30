package com.clipstudio.local;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;

/**
 * Style step shown with the generated clips: a live 9:16 preview of the first clip with its real
 * subtitles, plus style, color and font choices. "Aplicar a todos" writes them into every draft.
 */
final class CaptionStudio extends LinearLayout {
    interface Store { Bundle load(String name) throws Exception; void save(String name, Bundle state) throws Exception; }

    static final int[] COLORS = {Color.WHITE, Color.YELLOW, Color.GREEN, 0xffe6c47d, 0xff67d8ff, 0xffff92bb};
    private static final String[] COLOR_NAMES = {"Blanco", "Amarillo", "Verde", "Dorado", "Celeste", "Rosa"};
    // Indexes into the editor's style list: 0 Clásico, 1 Negrita, 2 Bloque oscuro, 3 Karaoke, 4 Pop.
    private static final int[] STYLE_IDS = {3, 4, 1, 2, 0};
    private static final String[] STYLE_NAMES = {"Karaoke", "Pop", "Impacto", "Bloque", "Clásico"};
    private static final int[] FONT_IDS = {3, 1, 2, 0};
    private static final String[] FONT_NAMES = {"Montserrat", "Condensada", "Serif", "Normal"};

    private final Store store;
    private final VideoView video;
    private final TextView overlay;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<TextView> styleChips = new ArrayList<>(), fontChips = new ArrayList<>();
    private final List<View> swatches = new ArrayList<>();
    private final Button apply;
    private List<String> names = Collections.emptyList();
    private List<Captions.Cue> cues = Collections.emptyList();
    private double start, end;
    private int style = 3, color = 0, font = 3;
    private long fakeClock;
    private boolean videoReady, running;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            double t;
            if (videoReady && video.isPlaying()) {
                double pos = video.getCurrentPosition() / 1000.0;
                if (pos >= end - 0.05) { video.seekTo((int) (start * 1000)); pos = start; }
                t = pos - start;
            } else {
                double len = Math.max(1, end - start);
                t = ((android.os.SystemClock.uptimeMillis() - fakeClock) / 1000.0) % len;
            }
            overlay.setText(CaptionStyle.render(cues, t, COLORS[color], style, 0, font));
            handler.postDelayed(this, 60);
        }
    };

    CaptionStudio(Context c, Store store) {
        super(c);
        this.store = store;
        setOrientation(VERTICAL);
        setPadding(0, StudioUi.dp(c, 4), 0, StudioUi.dp(c, 16));

        TextView title = new TextView(c);
        title.setText("Estilo de subtítulos");
        title.setTextSize(18);
        title.setTextColor(StudioUi.TEXT);
        title.setTypeface(StudioUi.display(c));
        addView(title);
        TextView hint = new TextView(c);
        hint.setText("Así se verán tus clips. Elige y aplícalo a todos.");
        hint.setTextSize(13);
        hint.setTextColor(StudioUi.MUTED);
        hint.setPadding(0, StudioUi.dp(c, 2), 0, StudioUi.dp(c, 12));
        addView(hint);

        FrameLayout frame = new FrameLayout(c);
        frame.setBackground(StudioUi.shape(c, Color.BLACK, StudioUi.BORDER, 16));
        frame.setClipToOutline(true);
        video = new VideoView(c);
        frame.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        overlay = new TextView(c);
        overlay.setGravity(Gravity.CENTER);
        overlay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        overlay.setPadding(StudioUi.dp(c, 14), 0, StudioUi.dp(c, 14), 0);
        FrameLayout.LayoutParams op = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        op.bottomMargin = StudioUi.dp(c, 64); // stays clear of the Reels/TikTok button zone
        frame.addView(overlay, op);
        LayoutParams fp = new LayoutParams(StudioUi.dp(c, 216), StudioUi.dp(c, 384));
        fp.gravity = Gravity.CENTER_HORIZONTAL;
        fp.bottomMargin = StudioUi.dp(c, 16);
        addView(frame, fp);

        addView(label(c, "Estilo"));
        addView(chips(c, STYLE_NAMES, styleChips, i -> { style = STYLE_IDS[i]; refresh(); }));
        addView(label(c, "Color"));
        LinearLayout colorRow = new LinearLayout(c);
        colorRow.setOrientation(HORIZONTAL);
        for (int i = 0; i < COLORS.length; i++) {
            final int index = i;
            FrameLayout hit = new FrameLayout(c);
            hit.setContentDescription(COLOR_NAMES[i]);
            hit.setClickable(true);
            hit.setFocusable(true);
            View dot = new View(c);
            hit.addView(dot, new FrameLayout.LayoutParams(StudioUi.dp(c, 32), StudioUi.dp(c, 32), Gravity.CENTER));
            hit.setOnClickListener(v -> { color = index; refresh(); });
            StudioUi.pressable(hit);
            colorRow.addView(hit, new LayoutParams(StudioUi.dp(c, 48), StudioUi.dp(c, 48)));
            swatches.add(dot);
        }
        addView(colorRow);
        addView(label(c, "Letra"));
        addView(chips(c, FONT_NAMES, fontChips, i -> { font = FONT_IDS[i]; refresh(); }));

        apply = new Button(c);
        apply.setText("Aplicar a todos los clips");
        StudioUi.button(apply, true);
        LayoutParams ap = new LayoutParams(-1, -2);
        ap.topMargin = StudioUi.dp(c, 16);
        addView(apply, ap);
        apply.setOnClickListener(v -> applyAll());
        refresh();
    }

    private interface Pick { void at(int index); }

    private TextView label(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(StudioUi.MUTED);
        t.setPadding(0, StudioUi.dp(c, 12), 0, StudioUi.dp(c, 6));
        return t;
    }

    private HorizontalScrollView chips(Context c, String[] labels, List<TextView> out, Pick pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView chip = new TextView(c);
            chip.setText(labels[i]);
            chip.setTextSize(14);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(StudioUi.dp(c, 44));
            chip.setPadding(StudioUi.dp(c, 16), 0, StudioUi.dp(c, 16), 0);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> pick.at(index));
            StudioUi.pressable(chip);
            LayoutParams p = new LayoutParams(-2, -2);
            p.rightMargin = StudioUi.dp(c, 8);
            row.addView(chip, p);
            out.add(chip);
        }
        scroll.addView(row);
        return scroll;
    }

    private void refresh() {
        Context c = getContext();
        for (int i = 0; i < styleChips.size(); i++) chip(styleChips.get(i), STYLE_IDS[i] == style);
        for (int i = 0; i < fontChips.size(); i++) chip(fontChips.get(i), FONT_IDS[i] == font);
        for (int i = 0; i < swatches.size(); i++) {
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            d.setColor(COLORS[i]);
            d.setStroke(StudioUi.dp(c, i == color ? 3 : 1), i == color ? StudioUi.ACCENT : StudioUi.BORDER);
            swatches.get(i).setBackground(d);
        }
        Typeface black = font == 3 ? StudioUi.black(c) : null;
        if (black != null) overlay.setTypeface(black);
    }

    private void chip(TextView chip, boolean selected) {
        Context c = getContext();
        chip.setBackground(StudioUi.shape(c, selected ? StudioUi.ACCENT : StudioUi.SURFACE, selected ? 0 : StudioUi.BORDER, 22));
        chip.setTextColor(selected ? StudioUi.ON_ACCENT : StudioUi.TEXT);
        chip.setSelected(selected);
    }

    /** Shows the first clip that loads; returns false when no clip is usable (the panel then hides). */
    boolean bind(List<String> clipNames) {
        names = new ArrayList<>(clipNames);
        stop();
        for (String name : names) {
            try {
                Bundle state = store.load(name);
                if (state == null) continue;
                start = Double.parseDouble(state.getString("start", "0"));
                end = Double.parseDouble(state.getString("end", "0"));
                if (end <= start) continue;
                cues = Captions.parse(state.getString("caption", ""), end - start);
                if (cues.isEmpty()) continue;
                style = state.getInt("style", 3);
                color = Math.max(0, Math.min(COLORS.length - 1, state.getInt("color", 0)));
                font = state.getInt("font", 3);
                refresh();
                videoReady = false;
                String source = state.getString("source", "");
                if (!source.isEmpty()) {
                    video.setOnPreparedListener(mp -> {
                        mp.setVolume(0f, 0f);
                        videoReady = true;
                        video.seekTo((int) (start * 1000));
                        video.start();
                    });
                    video.setOnErrorListener((mp, what, extra) -> { videoReady = false; return true; });
                    video.setVideoURI(Uri.parse(source));
                }
                fakeClock = android.os.SystemClock.uptimeMillis();
                running = true;
                handler.post(tick);
                return true;
            } catch (Exception ignored) { }
        }
        return false;
    }

    void stop() {
        running = false;
        handler.removeCallbacks(tick);
        try { video.stopPlayback(); } catch (Exception ignored) { }
        videoReady = false;
    }

    private void applyAll() {
        int done = 0;
        for (String name : names) {
            try {
                Bundle state = store.load(name);
                if (state == null) continue;
                state.putInt("style", style);
                state.putInt("color", color);
                state.putInt("font", font);
                store.save(name, state);
                done++;
            } catch (Exception ignored) { }
        }
        apply.setText(done == 0 ? "No se pudo aplicar" : "Aplicado a " + done + (done == 1 ? " clip" : " clips"));
        if (done > 0) StudioUi.success(apply);
        handler.postDelayed(() -> apply.setText("Aplicar a todos los clips"), 2200);
    }
}
