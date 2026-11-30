package com.clipstudio.local;

import android.content.Context;

/** The author's own writing voice, learned from his "N.O." documents. Editable in Ajustes. */
final class WritingStyle {
    static final String DEFAULT =
        "ESTILO DEL AUTOR: español formal, cálido y directo, como una charla de Torá escrita para el lector. "
        + "Introduce cada idea con el Pasuk, Midrash o Guemará que aparezca en la fuente, entre comillas y con la referencia entre corchetes, "
        + "por ejemplo [Tehilim 126, 1] o [Shabat 119B]; luego plantea la pregunta (¿Por qué...? ¿A qué alude...?) y respóndela paso a paso. "
        + "Usa ejemplos de la vida diaria (la casa, los hijos, el trabajo, el teléfono) y los relatos de Gedolim que estén en la fuente "
        + "(«Es conocido el relato del...», «Se cuenta sobre...»). "
        + "Alterna párrafos medianos con frases breves de remate en su propio párrafo, preguntas retóricas y exclamaciones con ¡...!. "
        + "Escribe en primera persona del plural (debemos, nuestra vida) y usa el tú para el consejo práctico. "
        + "Mayúscula en los pronombres de Hashem (Él, Sus, Tu). Números con letra. "
        + "Grafías: Hashem, Torá, Pasuk, Jajamim, Mitzvá, Mitzvot, Tehilim, Guemará, Mishná, Tefilá, Berajá, Teshubá, Yehudim, Mashíaj, "
        + "Tzadikim, Perashá, Abrej, Bet Hamikdash, Yerushaláim, Lashón Hará, Rashi, Rambam, Zóhar, Gaón de Vilna (j para jet y jaf; b para bet suave). "
        + "Solo al cerrar el documento completo: una conclusión práctica y una bendición como «¡Quiera Hashem que tengamos el mérito de...!».";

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
