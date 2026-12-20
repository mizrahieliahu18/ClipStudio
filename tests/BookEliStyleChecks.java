package com.clipstudio.local;

/** Checks puros de la prueba "estilo de Eli": reglas en el prompt y modo apagado sin cambios. */
public final class BookEliStyleChecks {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("Falla: " + what);
    }

    public static void main(String[] args) {
        String p = BookEliStyle.PROMPT;

        // La regla principal y el permiso de expansión.
        check(p.contains("Escribe como Eli, no como traductor literal"), "regla principal");
        check(p.contains("Expandir la misma idea está permitido y es necesario"), "permiso de expansión");
        check(p.contains("Inventar ideas nuevas está prohibido"), "no inventar ideas");
        check(p.contains("70% más largo que el hebreo"), "longitud como Eli");
        check(p.contains("no conserves la cantidad de párrafos ni de frases"), "fidelidad estructural suavizada");
        check(p.contains("Respeta el orden de las ideas"), "orden de ideas sí");

        // Puentes y citas como Eli.
        check(p.contains("Por consiguiente"), "conector por consiguiente");
        check(p.contains("Sin embargo"), "conector sin embargo");
        check(p.contains("No se trata simplemente de"), "puente no se trata");
        check(p.contains("¿Cómo sabemos que fue con fuego? Porque está escrito en el Pasuk"), "pregunta y fuente");
        check(p.contains("El Midrash [Bamidbar Rabá 1, 7] enseña:"), "cita anunciada");
        check(p.contains("[Tehilim 63, 2]"), "referencia entre corchetes");

        // Grafías de Eli.
        for (String w : new String[]{"Sinai", "Habló Hashem a Moshé", "rey David", "Abot", "Zóhar",
                "Mishnayot", "Tehilim", "Yerushalaim", "Trono Celestial", "hilo de gracia divina"})
            check(p.contains(w), "grafía " + w);
        check(p.contains("nunca salmos"), "nunca salmos");
        check(p.contains("& para el título principal"), "marcador &");
        check(p.contains("+ para el versículo de apertura"), "marcador +");
        check(p.contains("= para cada subtítulo"), "marcador =");

        // Modo apagado: el prompt actual pasa intacto y se sigue contando desde notas.
        check(!BookEliStyle.enabled("0escritor"), "apagado con el prompt de siempre");
        check(!BookEliStyle.enabled(""), "apagado sin prompt");
        check(!BookEliStyle.enabled(null), "apagado con null");
        check("mi prompt de siempre".equals(BookEliStyle.instructions("0escritor", "mi prompt de siempre")),
                "apagado no altera el prompt actual");
        check("".equals(BookEliStyle.instructions("", null)), "apagado sin texto queda vacío");
        check(BookEliStyle.retellingAllowed("0escritor"), "apagado sigue contando desde notas");

        // Modo encendido: manda el texto guardado (editable por Eli); vacío cae a las reglas sembradas.
        check(BookEliStyle.enabled(BookEliStyle.ID), "encendido con su prompt");
        check(!BookEliStyle.retellingAllowed(BookEliStyle.ID), "encendido no cuenta desde notas");
        check("reglas corregidas por Eli".equals(BookEliStyle.instructions(BookEliStyle.ID, "reglas corregidas por Eli")),
                "encendido respeta el texto editado");
        check(p.equals(BookEliStyle.instructions(BookEliStyle.ID, "  ")), "encendido vacío usa las reglas");

        // Grafías seguras después de Gemini, solo en la prueba.
        String fixed = BookEliStyle.polishEli("Hashem habló a Moshé en el monte Sinaí. David Hamélej en Avot, "
                + "el Zohar Hakadosh y las mishnayot; capítulos de salmos.");
        check(fixed.contains("Habló Hashem a Moshé"), "polish Habló Hashem");
        check(fixed.contains("monte Sinai"), "polish Sinai");
        check(fixed.contains("el rey David"), "polish rey David");
        check(fixed.contains("en Abot"), "polish Abot");
        check(fixed.contains("el Zóhar"), "polish Zóhar");
        check(fixed.contains("las Mishnayot"), "polish Mishnayot");
        check(fixed.contains("capítulos de Tehilim"), "polish Tehilim");
        check(!fixed.contains("salmos"), "polish sin salmos");

        System.out.println("Book Eli style checks passed.");
    }
}
