package com.clipstudio.local;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;

/** Subtitle colors: a neutral-first palette, colors saved by the user and any hex code. */
final class CaptionColors {
    static final int[] PALETTE = {Color.WHITE, 0xffd6d6d6, 0xff8a8a8a, 0xff000000, StudioUi.ACCENT,
            0xffffe14d, 0xffe6c47d, 0xff67d8ff, 0xffff92bb, 0xffff5a5a};
    private static final String[] NAMES = {"Blanco", "Gris claro", "Gris", "Negro", "Menta",
            "Amarillo", "Dorado", "Celeste", "Rosa", "Rojo"};
    /** Colors of the old 6-item list, so existing projects keep their look. */
    static final int[] LEGACY = {Color.WHITE, Color.YELLOW, Color.GREEN, 0xffe6c47d, 0xff67d8ff, 0xffff92bb};

    static int resolve(Bundle state) {
        if (state.containsKey("colorValue")) return state.getInt("colorValue");
        return LEGACY[Math.max(0, Math.min(LEGACY.length - 1, state.getInt("color", 0)))];
    }

    static List<Integer> saved(Context c) { return saved(c, "saved"); }
    static List<Integer> saved(Context c, String key) {
        List<Integer> out = new ArrayList<>();
        for (String v : prefs(c).getString(key, "").split(",")) {
            try { if (!v.isEmpty()) out.add((int) Long.parseLong(v, 16)); } catch (NumberFormatException ignored) { }
        }
        return out;
    }
    static void save(Context c, int color) { save(c, "saved", color); }
    static void save(Context c, String key, int color) {
        List<Integer> list = saved(c, key);
        list.remove(Integer.valueOf(color));
        list.add(0, color);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(8, list.size()); i++) b.append(i > 0 ? "," : "").append(Integer.toHexString(list.get(i)));
        prefs(c).edit().putString(key, b.toString()).apply();
    }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("colors", Context.MODE_PRIVATE); }

    static String hex(int color) { return String.format(Locale.ROOT, "#%06X", color & 0xffffff); }

    /** Horizontal row of swatches + "+" for a hex code. */
    static final class Row extends HorizontalScrollView {
        interface Listener { void picked(int color); }
        private final LinearLayout row;
        private final Listener listener;
        private int selected = Color.WHITE;
        private final int[] palette;
        private final String[] names;
        private final String key;

        Row(Context c, Listener listener) { this(c, PALETTE, NAMES, "saved", listener); }
        /** Same row with another palette; codes typed with "+" are kept under {@code key}. */
        Row(Context c, int[] palette, String[] names, String key, Listener listener) {
            super(c);
            this.listener = listener;
            this.palette = palette; this.names = names; this.key = key;
            setHorizontalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            addView(row);
            rebuild();
        }

        void select(int color) { selected = color; rebuild(); }
        /** Nothing chosen (e.g. "Sin fondo"). */
        void selectNone() { selected = NONE; rebuild(); }
        private static final int NONE = 0x00123456;

        private void rebuild() {
            Context c = getContext();
            row.removeAllViews();
            List<Integer> all = new ArrayList<>();
            for (int v : palette) all.add(v);
            List<Integer> mine = saved(c, key);
            for (int v : mine) if (!all.contains(v)) all.add(v);
            if (selected != NONE && !all.contains(selected)) all.add(selected);
            for (int i = 0; i < all.size(); i++) {
                int value = all.get(i);
                String name = i < names.length ? names[i] : "Color " + hex(value);
                row.addView(swatch(c, value, name, value == selected));
            }
            FrameLayout add = new FrameLayout(c);
            add.setContentDescription("Elegir color por código");
            TextView plus = new TextView(c);
            plus.setText(StudioUi.icon(plus.getContext(), R.drawable.ic_plus, 20, StudioUi.TEXT));
            plus.setTextSize(20);
            plus.setTextColor(StudioUi.TEXT);
            plus.setGravity(Gravity.CENTER);
            plus.setBackground(StudioUi.shape(c, StudioUi.SURFACE, StudioUi.BORDER, 16));
            add.addView(plus, new FrameLayout.LayoutParams(StudioUi.dp(c, 32), StudioUi.dp(c, 32), Gravity.CENTER));
            add.setOnClickListener(v -> custom());
            StudioUi.pressable(add);
            row.addView(add, new LinearLayout.LayoutParams(StudioUi.dp(c, 48), StudioUi.dp(c, 48)));
        }

        private View swatch(Context c, int value, String name, boolean on) {
            FrameLayout hit = new FrameLayout(c);
            hit.setContentDescription(name);
            hit.setClickable(true);
            View dot = new View(c);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(value);
            d.setStroke(StudioUi.dp(c, 1), StudioUi.TRACK);
            dot.setBackground(d);
            if (on) {
                // A white ring with a black gap: visible on every color, turquoise included.
                View ring = new View(c);
                GradientDrawable r = new GradientDrawable();
                r.setShape(GradientDrawable.OVAL);
                r.setColor(0x00000000);
                r.setStroke(StudioUi.dp(c, 2), StudioUi.TEXT);
                ring.setBackground(r);
                hit.addView(ring, new FrameLayout.LayoutParams(StudioUi.dp(c, 40), StudioUi.dp(c, 40), Gravity.CENTER));
            }
            hit.addView(dot, new FrameLayout.LayoutParams(StudioUi.dp(c, on ? 28 : 32), StudioUi.dp(c, on ? 28 : 32), Gravity.CENTER));
            hit.setOnClickListener(v -> { selected = value; rebuild(); listener.picked(value); });
            StudioUi.pressable(hit);
            hit.setLayoutParams(new LinearLayout.LayoutParams(StudioUi.dp(c, 48), StudioUi.dp(c, 48)));
            return hit;
        }

        private void custom() {
            Context c = getContext();
            LinearLayout form = new LinearLayout(c);
            form.setOrientation(LinearLayout.HORIZONTAL);
            form.setGravity(Gravity.CENTER_VERTICAL);
            form.setPadding(StudioUi.dp(c, 20), StudioUi.dp(c, 8), StudioUi.dp(c, 20), 0);
            View preview = new View(c);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(selected);
            d.setStroke(StudioUi.dp(c, 1), StudioUi.TRACK);
            preview.setBackground(d);
            form.addView(preview, new LinearLayout.LayoutParams(StudioUi.dp(c, 40), StudioUi.dp(c, 40)));
            EditText code = StudioUi.edit(c);
            code.setSingleLine(true);
            code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            code.setText(hex(selected));
            code.setSelectAllOnFocus(true);
            StudioUi.field(code);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
            cp.leftMargin = StudioUi.dp(c, 12);
            form.addView(code, cp);
            code.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
                public void onTextChanged(CharSequence s, int a, int b, int n) { }
                public void afterTextChanged(Editable e) {
                    Integer v = parse(e.toString());
                    if (v != null) d.setColor(v);
                }
            });
            Sheet dialog = new Sheet(c);
            dialog.setTitle("Color por código")
                    .setMessage("Escribe un código como #FFFFFF (blanco) o #1E1E1E. Se guarda en tus colores.")
                    .setView(form).setNegativeButton("Cancelar", null).setPositiveManual("Usar color", () -> {
                Integer v = parse(code.getText().toString());
                if (v == null) { code.setError("Usa 6 caracteres, por ejemplo #FFD700"); return; }
                save(c, key, v);
                selected = v;
                rebuild();
                listener.picked(v);
                dialog.dismiss();
            });
            dialog.show();
        }
    }

    static Integer parse(String text) {
        String t = text.trim().replace("#", "");
        if (!t.matches("[0-9a-fA-F]{6}")) return null;
        return 0xff000000 | Integer.parseInt(t, 16);
    }
}
