package com.clipstudio.local;

import android.content.Context;

/** Language spoken in the class: Spanish, English or Hebrew. Transcription and the Word use it. */
final class ClassLanguage {
    static final String[] CODES = {"es", "en", "he"};
    static final String[] NAMES = {"Español", "Inglés", "Hebreo"};

    static String current(Context c) {
        String code = c.getSharedPreferences("language", Context.MODE_PRIVATE).getString("class", "es");
        CaptionDictionary.classLanguage = code;
        return code;
    }
    static int index(Context c) { return indexOf(current(c)); }
    static int indexOf(String code) { for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return i; return 0; }
    static void set(Context c, int i) {
        c.getSharedPreferences("language", Context.MODE_PRIVATE).edit().putString("class", CODES[Math.max(0, Math.min(2, i))]).apply();
    }
    /** "español", "inglés", "hebreo" for prompts. */
    static String word(String code) { return code.equals("en") ? "inglés" : code.equals("he") ? "hebreo" : "español"; }

    /** Spelling hint so Whisper writes Torah terms correctly in that language. */
    /**
     * The spelling hint plus the user's own words (Ajustes › Diccionario de palabras), theirs first:
     * Whisper then writes those names the way this person does. Kept short (Whisper reads ~200 tokens).
     */
    static String whisperPrompt(Context c, String code) {
        String base = whisperPrompt(code);
        if (c == null || "he".equals(code)) return base;
        String rules = c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE).getString("dictionary", "");
        java.util.LinkedHashSet<String> mine = new java.util.LinkedHashSet<>();
        for (String line : rules.split("\\r?\\n")) {
            int i = line.indexOf('=');
            String to = i < 0 ? "" : line.substring(i + 1).trim();
            if (to.length() > 1 && to.length() < 30 && !base.contains(to)) mine.add(to);
        }
        if (mine.isEmpty()) return base;
        String extra = String.join(", ", mine);
        if (extra.length() > 380) extra = extra.substring(0, extra.lastIndexOf(", ", 380));
        int dot = base.indexOf(". ");
        return dot < 0 ? extra + ". " + base : base.substring(0, dot + 2) + extra + ", " + base.substring(dot + 2);
    }

    static String whisperPrompt(String code) {
        switch (code) {
            case "en": return "Torah class in English. Hashem, Torah, Parasha, Haftarah, Sefardim, Ashkenazim, Chazal, Rashi, Rambam, Ramban, "
                    + "Midrash, Gemara, Mishna, Navi, Nevi'im, Tehillim, Mitzvah, Mitzvot, Tefillah, Teshuvah, Emunah, Mashiach, Tzaddik, "
                    + "Shabbat, Beit Hamikdash, Yaakov, Esav, Edom, Ovadiah, Avraham, Yitzchak, Moshe, Yerushalayim, Bavel, Nevuchadnetzar.";
            case "he": return "שיעור תורה. השם, תורה, פרשה, הפטרה, חז\"ל, רש\"י, רמב\"ם, מדרש, גמרא, משנה, נביאים, תהלים, מצוה, תפילה, "
                    + "תשובה, אמונה, משיח, צדיק, שבת, בית המקדש, יעקב, עשו, אדום, עובדיה, אברהם, יצחק, משה, ירושלים.";
            default: return "Clase de Torá en español, con términos y citas en hebreo. Hashem, Moray Verabotay, Minián, Berajá, Kavaná, Amidá, Guemará, Babá Kamá, Berajot, Torá, Pasuk, Perashá, Jajamim, Rabí, Midrash, Mishná, "
                    + "Tehilim, Mitzvá, Mitzvot, Tefilá, Berajá, Teshubá, Tzedaká, Emuná, Mashíaj, Tzadik, Tzadikim, Shabat, Pésaj, "
                    + "Bet Hamikdash, Bet Hakenéset, Yeshibá, Abrej, Gan Eden, Lashón Hará, Yetzer Hará, Rashi, Rambam, Zóhar, Bereshit, "
                    + "Abraham, Sará, Itzjak, Ribká, Yaakob, Esav, Rajel, Leá, Labán, Yosef, Moshé, Aharón, Kóraj, Nóaj, Eliahu, "
                    + "Shemuel, Shaul, Yehudá, Shelomó, Yehoshúa, Akibá, Yojanán, Sedom, Kenaan, Mitzráim, Yerushaláim, Pelishtim, Abimélej, "
                    + "Yehudim, Steipler, Jazón Ish, Gaón de Vilna.";
        }
    }

    /** Row for the bottom of the video card: "Idioma de la clase · Español ⌄". */
    static android.view.View row(android.content.Context c) {
        android.widget.LinearLayout r = new android.widget.LinearLayout(c);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.setPadding(StudioUi.dp(c, 16), 0, StudioUi.dp(c, 14), 0);
        r.setMinimumHeight(StudioUi.dp(c, 52));
        android.widget.TextView t = new android.widget.TextView(c);
        t.setText("Idioma de la clase"); t.setTextSize(15); t.setTextColor(StudioUi.MUTED);
        r.addView(t, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        android.widget.TextView v = new android.widget.TextView(c);
        v.setTextSize(15); v.setTextColor(StudioUi.TEXT);
        v.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        v.setText(NAMES[index(c)]);
        r.addView(v);
        // Same chevron as every other row in the app.
        android.widget.ImageView chev = new android.widget.ImageView(c);
        chev.setImageResource(R.drawable.ic_chevron);
        chev.setImageTintList(android.content.res.ColorStateList.valueOf(StudioUi.MUTED));
        android.widget.LinearLayout.LayoutParams cp = new android.widget.LinearLayout.LayoutParams(StudioUi.dp(c, 20), StudioUi.dp(c, 20));
        cp.leftMargin = StudioUi.dp(c, 6);
        r.addView(chev, cp);
        r.setContentDescription("Idioma de la clase");
        r.setClickable(true);
        r.setOnClickListener(x -> new Sheet(c).setTitle("¿En qué idioma se da la clase?")
                .setItems(NAMES, (d, i) -> { set(c, i); v.setText(NAMES[i]); }).show());
        StudioUi.pressable(r);
        return r;
    }
}
