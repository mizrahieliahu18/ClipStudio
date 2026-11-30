package com.clipstudio.local;

import android.content.Context;

/** The author's own writing voice, learned from his "N.O." documents. Editable in Ajustes. */
final class WritingStyle {
    // Short and without examples on purpose: small models copy any example literally
    // (tested on Android: they pasted "[Tehilim 126, 1]" and invented "daily life" stories).
    static final String DEFAULT =
        "ESTILO: español formal, cálido y claro, como una clase de Torá escrita para leer. "
        + "Primera persona del plural. Mayúscula en los pronombres referidos a Hashem. "
        + "Si la fuente cita un Pasuk, Midrash o Guemará, escríbelo entre comillas tal como se dijo. "
        + "Si la fuente plantea una pregunta, plantéala y respóndela como lo hace la fuente. "
        + "Párrafos claros; una idea importante puede cerrar con una frase breve en su propio párrafo.";

    private static final String PREFS = "writing", KEY = "style";

    static String get(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, DEFAULT);
    }
    static void set(Context c, String value) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, value == null || value.trim().isEmpty() ? DEFAULT : value.trim()).apply();
    }
    static void reset(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }
}
