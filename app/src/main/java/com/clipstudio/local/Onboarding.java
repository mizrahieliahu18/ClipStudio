package com.clipstudio.local;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Three short screens the first time the app opens. Can be skipped. */
final class Onboarding {
    private static final String[][] PAGES = {
            {"Clips con subtítulos", "Pega una clase de YouTube o elige un video. La app encuentra los mejores momentos y los convierte en clips verticales con subtítulos."},
            {"La clase, escrita", "Convierte la clase en un Word claro y ordenado, listo para leer o imprimir. También un folleto corto."},
            {"Mejor con Gemini", "Opcional: conecta tu clave gratuita de Gemini y la redacción queda como libro. Sin internet, todo sigue funcionando en tu teléfono."}};

    static boolean needed(Context c) { return !c.getSharedPreferences("home", Context.MODE_PRIVATE).getBoolean("onboarded", false); }

    static void show(Activity a) {
        FrameLayout root = a.findViewById(android.R.id.content);
        FrameLayout layer = new FrameLayout(a);
        layer.setBackgroundColor(StudioUi.BG);
        layer.setClickable(true);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = StudioUi.dp(a, 28);
        box.setPadding(p, StudioUi.dp(a, 56), p, StudioUi.dp(a, 40));
        layer.addView(box, new FrameLayout.LayoutParams(-1, -1));

        TextView skip = new TextView(a);
        skip.setText("Saltar"); skip.setTextSize(15); skip.setTextColor(StudioUi.MUTED); skip.setGravity(Gravity.END);
        skip.setPadding(0, 0, 0, StudioUi.dp(a, 8));
        box.addView(skip, new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 44)));

        HeroArt art = new HeroArt(a);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(StudioUi.dp(a, 200), StudioUi.dp(a, 170));
        ap.gravity = Gravity.CENTER_HORIZONTAL; ap.topMargin = StudioUi.dp(a, 24);
        box.addView(art, ap);
        View space = new View(a);
        box.addView(space, new LinearLayout.LayoutParams(1, 0, 1));
        TextView title = new TextView(a);
        title.setTextSize(30); title.setTextColor(StudioUi.TEXT); title.setTypeface(StudioUi.display(a));
        box.addView(title);
        TextView body = new TextView(a);
        body.setTextSize(17); body.setTextColor(StudioUi.MUTED); body.setLineSpacing(0, 1.25f);
        body.setPadding(0, StudioUi.dp(a, 12), 0, StudioUi.dp(a, 28));
        box.addView(body);
        LinearLayout dots = new LinearLayout(a);
        dots.setPadding(0, 0, 0, StudioUi.dp(a, 24));
        box.addView(dots);
        TextView next = new TextView(a);
        next.setTextSize(17); next.setGravity(Gravity.CENTER); next.setTextColor(StudioUi.ON_ACCENT);
        next.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        next.setBackground(StudioUi.shape(a, StudioUi.ACCENT, 0, 28));
        box.addView(next, new LinearLayout.LayoutParams(-1, StudioUi.dp(a, 56)));
        StudioUi.pressable(next);

        int[] page = {0};
        Runnable paint = () -> {
            title.setText(PAGES[page[0]][0]);
            body.setText(PAGES[page[0]][1]);
            next.setText(page[0] == PAGES.length - 1 ? "Empezar" : "Siguiente");
            dots.removeAllViews();
            for (int i = 0; i < PAGES.length; i++) {
                View d = new View(a);
                d.setBackground(StudioUi.shape(a, i == page[0] ? StudioUi.ACCENT : StudioUi.TRACK, 0, 4));
                LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(StudioUi.dp(a, i == page[0] ? 22 : 8), StudioUi.dp(a, 8));
                dp.rightMargin = StudioUi.dp(a, 6);
                dots.addView(d, dp);
            }
            StudioUi.enter(title, true); StudioUi.enter(body, true);
        };
        Runnable close = () -> {
            a.getSharedPreferences("home", Context.MODE_PRIVATE).edit().putBoolean("onboarded", true).apply();
            layer.animate().alpha(0f).setDuration(200).withEndAction(() -> root.removeView(layer)).start();
        };
        next.setOnClickListener(v -> { if (page[0] < PAGES.length - 1) { page[0]++; paint.run(); } else close.run(); });
        skip.setOnClickListener(v -> close.run());
        paint.run();
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
    }
}
