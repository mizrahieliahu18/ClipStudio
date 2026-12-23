package com.clipstudio.local;

import java.util.List;

/**
 * Three truly different ways of getting from the Hebrew to his Spanish. The author reads the same page written in the three,
 * without knowing which is which, and the one he picks writes the whole book:
 * HANDS, translate faithfully and then rewrite it small piece by small piece as he would; DIRECT, write it at once with his
 * own pages next to it; IDEAS, take out what the page teaches, idea by idea, and write from that list without the
 * Hebrew sentences in front, so their order cannot leak into the Spanish. Only the requests: pure Java.
 */
final class BookWays {
    private BookWays() { }
    static final String HANDS = "manos", DIRECT = "directo", IDEAS = "ideas";
    static final String[] ALL = {HANDS, DIRECT, IDEAS};
    /** For when he has chosen: what the app will do from now on. */
    static String name(String way) {
        return DIRECT.equals(way) ? "Escribe directo en español, con tus páginas al lado, sin pasar por una traducción." : IDEAS.equals(way) ? "Primero saca lo que enseña la página, idea por idea, y luego lo escribe como tú, sin las frases del hebreo enfrente."
                : "Primero traduce con cuidado y después vuelve a escribir cada párrafo como tú.";
    }

    /** What holds whatever the way: what may not be lost or changed, his terms, the marks of the titles. */
    static final String ALWAYS = "SIEMPRE SE CUMPLE:\n"
            + "1. Está todo lo que dice el original, también los detalles que parecen menores. No agregas ninguna enseñanza, historia, dato, nombre ni fuente.\n"
            + "2. Los Pesukim se traducen fieles y van entre comillas dobles rectas. Lo que dicen el Midrash, la Guemará o una persona puede decirse con otras palabras, si dice lo mismo. "
            + "Cada fuente va entre corchetes y en fonética: [Bamidbar 20, 12], [Taanit 24B], [Zohar, Bamidbar 219B]. Los corchetes son solo para fuentes.\n"
            + "3. Nunca \"Dios\": Hashem (salvo dentro de un Pasuk que dice \"Hashem tu Dios\"). Nombres y términos en fonética: Moshé, Aharón, Yaakob, Itzjak, Rabí Akibá, el Netziv, Yerushalaim, Yam Suf, Pasuk, Jajamim, Guemará. "
            + "Las palabras hebreas comunes van en español (adam = la persona). Una transliteración va en *cursiva*. Nada queda en letras hebreas.\n"
            + "4. Preguntas con ¿ y exclamaciones con ¡. Sin punto y coma, guiones ni rayas.\n"
            + "5. En el original, la línea que empieza con # es el título de una clase, con ## un subtítulo y con + el Pasuk que abre la clase: cada una va traducida, sola en su línea y con su MISMA marca, y esas marcas no van en ninguna otra línea.\n";

    private static String part(String title, String text) { return text == null || text.trim().isEmpty() ? "" : "\n" + title + "\n" + text.trim() + "\n"; }
    static String hebrew(List<String> pages) {
        StringBuilder he = new StringBuilder(); for (int k = 0; k < pages.size(); k++) he.append("=== PÁGINA ").append(k + 1).append(" ===\n").append(pages.get(k)).append("\n\n"); return he.toString();
    }
    /** {@code earlier}, {@code later}: the rest of the class in Hebrew. With only four pages in front, the question of page 2 and its answer on page 7 did not know of each other. */
    private static String around(String earlier, String later) {
        return part("LO QUE VIENE ANTES EN ESTA CLASE, en hebreo (para entender el argumento; no lo escribas):", earlier) + part("LO QUE SIGUE EN ESTA CLASE, en hebreo (para saber a dónde va; no lo escribas):", later);
    }
    private static String shared(String glossary, String dictionary, String style, String before) {
        return part("GLOSARIO DEL LIBRO (para que el mismo término quede siempre igual):", glossary) + part("DICCIONARIO (grafías obligatorias):", dictionary) + part("PREFERENCIAS DEL AUTOR:", style) + part("CÓMO TERMINA LO ANTERIOR, ya en español (para enlazar, no lo repitas):", before);
    }
    private static String format(int pages, boolean own) {
        return "\nRESPUESTA: cada página empieza con su marca exacta (=== PÁGINA 1 ===" + (pages > 1 ? ", === PÁGINA 2 ===..." : "") + ") y termina donde termina la del original. "
                + "Al final, una línea que empiece con GLOSARIO: con los términos importantes y cómo quedaron, así: término hebreo = traducción; término hebreo = traducción"
                + (own ? "\nSigue además tus instrucciones de sistema; las marcas de página y la línea GLOSARIO: son la única excepción a \"solo el texto final\"." : "") + "\n";
    }

    /** The first of the two hands: everything there and well understood. {@code voice}: his manual, his closest pairs, his expressions. */
    static String translate(List<String> pages, String earlier, String later, String voice, String glossary, String dictionary, String style, String before, boolean own) {
        return "Pasa al español estas " + pages.size() + " páginas de un libro de Torá, para lectores de México y Latinoamérica. Primero lee la clase completa y entiende el argumento: qué se pregunta, qué se responde, con qué se prueba y a dónde lleva. "
                + "Luego escribe idea por idea como se dice en español, nunca palabra por palabra ni con el orden del hebreo. Deja los mismos párrafos y en el mismo orden.\n\n" + ALWAYS
                + part("", voice) + shared(glossary, dictionary, style, before) + around(earlier, later) + format(pages.size(), own) + "\nPÁGINAS EN HEBREO:\n" + hebrew(pages);
    }
    /** Written at once. {@code pairs}: his Hebrew and what he made of it; {@code passages}: his published pages. */
    static String direct(List<String> pages, String earlier, String later, String pairs, String passages, String glossary, String dictionary, String style, String before, boolean own) {
        return "Eres el autor de este libro. Ya publicaste varios tomos y ahora escribes el siguiente, en español, para tu comunidad de México y Latinoamérica. Estas páginas en hebreo son lo que vas a enseñar. "
                + "No las traduzcas: léelas, entiéndelas y escríbelas como escribes tú, para que quien lea el libro nunca note que hubo otro idioma. Puedes unir o separar párrafos y rehacer las oraciones con libertad.\n"
                + part("ASÍ LO HACES TÚ (el hebreo y lo que escribiste):", pairs) + part("ASÍ SUENA TU LIBRO (de aquí no tomes ninguna idea, relato ni fuente):", passages) + "\n" + ALWAYS
                + shared(glossary, dictionary, style, before) + around(earlier, later) + format(pages.size(), own) + "\nPÁGINAS EN HEBREO:\n" + hebrew(pages);
    }
    /** First step of IDEAS: what the pages teach, as a numbered list in plain Spanish. */
    static String outline(List<String> pages, String earlier, String later, String glossary) {
        return "Lee estas páginas en hebreo de un libro de Torá y saca, en español, TODO lo que dicen, para que otra persona pueda escribirlas sin ver el hebreo.\n"
                + "Una línea numerada por cada idea, en su orden, sin saltarte ningún detalle, ejemplo, nombre ni matiz. Cada línea empieza con lo que hace: PREGUNTA, RESPUESTA, PRUEBA, PASUK, CITA, RELATO, EJEMPLO, CONTRASTE o CONCLUSIÓN. "
                + "Explica la idea con tus palabras y di con cuál se une y por qué (por ejemplo: \"responde a la 3\", \"prueba la 5\"). No copies la forma de las frases del hebreo.\n"
                + "Los Pesukim van traducidos fieles y completos entre comillas dobles, y todas las citas con su fuente en fonética entre corchetes ([Bamidbar 20, 12], [Taanit 24B]). Nada en letras hebreas.\n"
                + "Las líneas que empiezan con # (título), ## (subtítulo) o + (el Pasuk que abre) van en su lugar, traducidas, solas y con su misma marca.\n"
                + part("GLOSARIO DEL LIBRO:", glossary) + around(earlier, later)
                + "\nRESPUESTA: cada página empieza con su marca exacta (=== PÁGINA 1 ===...). Al final, una línea que empiece con GLOSARIO: término hebreo = traducción; término hebreo = traducción\n\nPÁGINAS EN HEBREO:\n" + hebrew(pages);
    }
    /** Second step: his page, from the list. */
    static String fromIdeas(String outline, int pages, String corrections, String passages, String expressions, String dictionary, String style, String before) {
        return "Eres el autor de este libro de Torá en español. Aquí está, idea por idea, lo que vas a enseñar en estas páginas. Escríbelas como escribes tú: un maestro que lleva a su comunidad de la mano, donde cada idea nace de la anterior, "
                + "la pregunta se prepara y la respuesta se explica. No es una lista ni un resumen: es la página del libro, completa, en párrafos con cuerpo.\n"
                + part("ASÍ SUENA TU LIBRO (de aquí no tomes ninguna idea, relato ni fuente):", passages) + part("", corrections) + part("EXPRESIONES TUYAS (solo donde encajen):", expressions) + "\n" + ALWAYS
                + shared("", dictionary, style, before)
                + "\nRESPUESTA: cada página empieza con su marca exacta (=== PÁGINA 1 ===" + (pages > 1 ? ", === PÁGINA 2 ===..." : "") + ") y lleva las ideas de esa página, todas. Sin números de lista ni las palabras PREGUNTA, RESPUESTA, etc. Solo el texto.\n\nLO QUE ENSEÑAN ESTAS PÁGINAS:\n" + outline;
    }
}
