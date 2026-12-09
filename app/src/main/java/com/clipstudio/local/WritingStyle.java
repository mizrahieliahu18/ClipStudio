package com.clipstudio.local;

import android.content.Context;

/** Base editorial voice for Torah classes. Each user can replace it in Ajustes. */
final class WritingStyle {
    // Short and without examples on purpose: small models copy any example literally
    // (tested on Android: they pasted "[Tehilim 126, 1]" and invented "daily life" stories).
    static final String DEFAULT =
        "ESTILO: español formal, cálido y claro, como una clase de Torá escrita para leer. "
        + "Primera persona del plural. Mayúscula en los pronombres referidos a Hashem. "
        + "Si la fuente cita un Pasuk, Midrash o Guemará, escríbelo entre comillas tal como se dijo. "
        + "Si la fuente plantea una pregunta, plantéala y respóndela como lo hace la fuente. "
        + "Párrafos claros; una idea importante puede cerrar con una frase breve en su propio párrafo.";

    private static final String PREFS = "writing", OLD = "style", OWN = "ownStyle", USE = "useOwn";

    /** The style the writer uses: the user's own when they switched it on, otherwise the app's hidden base. */
    static String get(Context c) {
        migrate(c);
        android.content.SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String own = p.getString(OWN, "").trim();
        return p.getBoolean(USE, false) && !own.isEmpty() ? own : DEFAULT;
    }
    static boolean usesOwn(Context c) { migrate(c); return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(USE, false); }
    static String own(Context c) { migrate(c); return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(OWN, ""); }
    static void setOwn(Context c, boolean use, String text) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(USE, use && text != null && !text.trim().isEmpty())
                .putString(OWN, text == null ? "" : text.trim()).apply();
    }
    static final int EXAMPLE_LIMIT = 8000;
    static String examples(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("approvedExamples", "");
    }
    static boolean learns(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("learnApprovedNotes", true);
    }
    static void setEditorial(Context c, String examples, boolean learn) {
        if (examples.length() > EXAMPLE_LIMIT) throw new IllegalArgumentException("Demasiados ejemplos de estilo");
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("approvedExamples", examples.trim())
                .putBoolean("learnApprovedNotes", learn).apply();
    }
    /** Examples are approved reference style only, never additional source material. */
    static String editorialHints(Context c) {
        // Only written rules reach Gemini. The pasted examples and the notes from other classes held real stories,
        // and Gemini carried one of them into a class where it was never said: they stay here for reference only.
        if (true) return get(c);
        StringBuilder b = new StringBuilder(get(c));
        if (learns(c)) b.append("\nUsa las notas anteriores SOLO como preferencias generales de redacción. No copies hechos, nombres, fuentes ni relatos de otra clase.\n").append(WordFeedback.hints(c));
        if (!examples(c).trim().isEmpty()) b.append("\nEJEMPLOS APROBADOS DE ESTILO (solo ritmo, tono, estructura y forma; prohibido trasladar sus hechos, citas o enseñanzas):\n")
                .append(examples(c)).append("\nFIN DE EJEMPLOS");
        return b.toString();
    }
    /** Older versions kept one editable text: if it was changed, it becomes the user's own style. */
    private static void migrate(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!p.contains(OLD)) return;
        String old = p.getString(OLD, "").trim();
        android.content.SharedPreferences.Editor e = p.edit().remove(OLD);
        if (!old.isEmpty() && !old.equals(DEFAULT.trim()) && !old.startsWith("ESTILO: español formal")) e.putString(OWN, old).putBoolean(USE, true);
        e.apply();
    }
}
