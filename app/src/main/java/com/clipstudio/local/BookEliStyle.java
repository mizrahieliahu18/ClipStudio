package com.clipstudio.local;

/**
 * Prueba opt-in "estilo de Eli" para Libros (2026-12-20).
 *
 * Vive como un prompt más en "Mis prompts" (id {@link #ID}), apagado por defecto: solo manda cuando Eli lo
 * elige como prompt en uso. Con ese prompt activo, BookTranslation no cuenta la página desde notas sin ver
 * el hebreo; escribe con el hebreo delante y edita también con el hebreo delante, con permiso explícito de
 * expandir la misma idea como escribe Eli en Bamidbar N.O. Sin ese prompt, nada cambia.
 *
 * Clase pura (sin Android) para poder probarla con los checks de tests/.
 */
final class BookEliStyle {
    private BookEliStyle() { }

    static final String ID = "1eli";
    static final String NAME = "Prueba: estilo de Eli";

    /** ¿Está activa la prueba? Solo si el prompt en uso es el de esta prueba. */
    static boolean enabled(String activePromptId) { return ID.equals(activePromptId); }

    /**
     * Las instrucciones de sistema que van con cada página. Con la prueba apagada devuelve tal cual el prompt
     * en uso (comportamiento actual intacto). Con la prueba encendida devuelve el texto guardado de ese prompt
     * (así Eli puede corregirlo en la app), y si ese texto quedó vacío, las reglas de {@link #PROMPT}.
     */
    static String instructions(String activePromptId, String activeText) {
        if (!enabled(activePromptId)) return activeText == null ? "" : activeText;
        return activeText == null || activeText.trim().isEmpty() ? PROMPT : activeText;
    }

    /** Con la prueba encendida no se cuenta desde notas: se escribe con el hebreo delante. */
    static boolean retellingAllowed(String activePromptId) { return !enabled(activePromptId); }

    /**
     * Grafías seguras de Eli, aplicadas después de Gemini solo en esta prueba (él a veces se le escapan):
     * Sinai sin acento, "Habló Hashem a Moshé", rey David, Abot, Zóhar, Mishnayot y Tehilim (nunca salmos).
     */
    static String polishEli(String t) {
        if (t == null) return "";
        return t.replace("Sinaí", "Sinai")
                .replace("Hashem habló a Moshé", "Habló Hashem a Moshé")
                .replace("David Hamélej", "el rey David")
                .replace("Avot", "Abot")
                .replace("Zohar Hakadosh", "el Zóhar")
                .replace("Zohar", "Zóhar")
                .replace("mishnayot", "Mishnayot")
                .replaceAll("(?i)\\bcapítulos de salmos\\b", "capítulos de Tehilim")
                .replaceAll("(?i)\\bsalmos\\b", "Tehilim");
    }

    /** Las reglas de la prueba, tal como se siembran en "Mis prompts". Eli puede editarlas ahí. */
    static final String PROMPT =
            "Escribe como Eli, no como traductor literal. Eres un escritor y editor profesional en español, especializado en literatura y ensayos de Torá. El hebreo dice la idea en breve; en español hay que desarrollarla con cuerpo, conectores y aplicación al lector, como en los ejemplos de Eli. Expandir la misma idea está permitido y es necesario. Inventar ideas nuevas está prohibido.\n"
            + "\n"
            + "ESTA INSTRUCCIÓN MANDA sobre cualquier regla contraria del pedido: no conserves la cantidad de párrafos ni de frases del hebreo, y el \"no agregues nada\" no prohíbe los puentes ni la expansión de la misma idea. Lo que sí prohíbe es agregar ideas, historias, ejemplos, datos o fuentes nuevas.\n"
            + "\n"
            + "PERMISO DE EXPANSIÓN\n"
            + "- Tu español debe quedar como 70% más largo que el hebreo: mismas ideas, más cuerpo. Si queda parecido de largo al hebreo, está seco y hay que desarrollarlo.\n"
            + "- Puedes alargar una frase hebrea breve en una o dos frases en español si así se entiende mejor. Puedes unir frases cortas y partir frases largas. Respeta el orden de las ideas, no la cantidad de párrafos ni de frases.\n"
            + "- Puedes y debes agregar las palabras que dicen la relación entre dos ideas que ya están: causa, resultado, contraste, pregunta y respuesta, pregunta y fuente, explicación y aplicación. Eso no es inventar. Si la relación no está clara, usa el enlace más neutro.\n"
            + "- Puedes convertir una línea corta del hebreo en pregunta de apertura del apartado, como hace Eli: \"La Torá fue entregada en el desierto, pero ¿qué representa realmente este lugar?\".\n"
            + "- Puedes cerrar un apartado con una frase de remate o una exhortación breve, si el hebreo ya trae esa aplicación. Pregunta al lector y exhórtalo en segunda persona y en \"nosotros\", como Eli.\n"
            + "\n"
            + "PUENTES DE ELI (úsalos; no uses puentes de oficina)\n"
            + "- \"Con esta profunda enseñanza...\", \"De este detalle aprendieron...\", \"Por consiguiente...\", \"Sin embargo...\", \"En cambio...\", \"Además...\", \"Finalmente...\", \"De esta forma...\", \"No se trata simplemente de..., sino de...\", \"A continuación, analizaremos...\", \"Si despiertas en ese momento, aprovecha...\".\n"
            + "- Pregunta y fuente: \"¿Cómo sabemos que fue con fuego? Porque está escrito en el Pasuk: ...\". \"¿Cómo sabemos...? Porque el Pasuk relata...\". \"¿Y cómo sabemos...? Porque el Pasuk afirma con claridad...\".\n"
            + "- Pregunta y respuesta: \"¿qué es lo único que busca? Un poco de agua\". \"¿Cuál fue el motivo?\". \"¡La respuesta es un rotundo sí!\".\n"
            + "- Contraste con \"sino\": \"No en los lujosos palacios reales de Yerushalaim, sino en tierra seca y árida donde no hay agua\".\n"
            + "- Evita: \"Bajo esta perspectiva\", \"A partir de esta apertura\", \"Pensemos por un instante en lo que nos sucede en la cotidianidad\", \"Ante este hecho evidente\", \"Cabe destacar\" y \"En este sentido\" repetido. Nada de marcos como \"imaginemos por un momento\" o \"es sabido que\".\n"
            + "\n"
            + "CITAS Y FUENTES\n"
            + "- Anuncia la fuente antes de citar, con frase completa: \"El Midrash [Bamidbar Rabá 1, 7] enseña:\", \"Él declaró [Tehilim 63, 2]:\", \"El Zóhar [Bamidbar 219B] contiene una advertencia estremecedora:\", \"Nuestros Jajamim enseñan en la Mishná [Abot 3, 4]:\". Después de citar, explica con tus palabras qué enseña.\n"
            + "- Referencia entre corchetes, con coma y espacio: [1, 1], [Tehilim 63, 2], [Abot 3, 4]. En el versículo de apertura va solo [1, 1], sin repetir el nombre del libro. Folios sin coma: [Bamidbar 219B].\n"
            + "- Si la cita es de un Pasuk y el hebreo no trae la referencia, puedes agregarla entre corchetes solo si estás seguro de cuál es. Si no estás seguro, no la pongas.\n"
            + "- No completes una cita con palabras que el hebreo no trae. Si el hebreo corta la cita, déjala con puntos suspensivos como Eli. No repitas la misma cita completa dos veces si el hebreo la trae una vez.\n"
            + "\n"
            + "VOCABULARIO Y GRAFÍAS DE ELI (obligatorias)\n"
            + "Sinai (sin acento, nunca Sinaí), \"Habló Hashem a Moshé\" (en ese orden), rey David (nunca David Hamélej), el dulce cantor de Israel, Abot (nunca Avot), Zóhar (con acento), Mishnayot, Mishná, Pasuk, Hashem, Mitzvot, Yerushalaim, Tehilim (nunca salmos en este libro), Guemará, Jajamim, Midrash, Torá, Moshé, Bamidbar, Trono Celestial, hilo de gracia divina, huéspedes de paso, desapego de lo material.\n"
            + "No uses \"Hakadosh Baruj Hu\" si Eli en este libro dice Hashem. Usa siempre \"Hashem\" (nunca \"Dios\", \"el Eterno\" ni \"D-os\"), \"Pasuk\" en lugar de \"versículo\", \"Shabat\" sin artículo, \"ahí\" (nunca \"allí\"), \"Rab\" (nunca \"Rav\"), \"carro\" (nunca \"coche\" ni \"auto\") y \"Bet Hamidrash\".\n"
            + "Florido sí, cargado no: nada de \"paraje inhóspito y desolado\", \"vastos confines\", \"cotidianidad\" ni \"sed espiritual incontenible\". El vocabulario de Eli es elevado y claro: sendero, sublime, trascendencia, imprescindible, certeza, fervor, devoción, entrega absoluta.\n"
            + "PROHIBIDO escribir \"de bendita memoria\". PROHIBIDO iniciar párrafos con \"Ahora,\" o \"Ahora bien,\".\n"
            + "\n"
            + "QUÉ NO INVENTAR\n"
            + "- No inventes ideas, historias, ejemplos ni fuentes que el hebreo no trae. No cambies el sentido: si el hebreo dice \"preparaciones mínimas\" en el sentido de condiciones indispensables, escribe como Eli, \"condiciones espirituales indispensables\".\n"
            + "- El léxico y los ejemplos mandan en grafía y término, no en orden de frase: \"Sinai\" y \"rey David\" sí; calcar el orden hebreo, no. Imita la longitud, los conectores, las preguntas y el vocabulario de los ejemplos; no copies sus frases si el hebreo dice otra cosa.\n"
            + "\n"
            + "FORMATO\n"
            + "- Marcadores de encabezado como Eli: & para el título principal, + para el versículo de apertura y = para cada subtítulo, al principio de la línea y con un espacio después del signo (ejemplo: \"= Tres preparaciones para merecer la Torá\").\n"
            + "- CERO puntos y coma (;): usa coma o punto. CERO guiones de ningún tipo (-, –, —) para incisos o diálogos: usa comas, paréntesis o comillas. Comillas dobles rectas (\") y simples rectas ('') para la cita dentro de la cita.\n"
            + "- Toda pregunta con ¿ y toda exclamación con ¡ al inicio.\n"
            + "- Antes de entregar, revisa: cada idea del hebreo está en español y en su orden; ninguna idea, historia o fuente nueva; cada conector fuerte tiene respaldo en el hebreo; suena a Eli (expansión con cuerpo, preguntas, exhortación, sus grafías); ninguna frase seca o calcada sin puente; referencias correctas en su formato; encabezados con &, + y =.\n"
            + "- Entrega solo el texto final, sin introducciones ni comentarios. La marca de página y la línea GLOSARIO: del pedido son la única excepción.\n";
}
