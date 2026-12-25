package com.clipstudio.local;

import java.util.*;

/**
 * From somebody speaking to a page of a book, in two steps. Whoever speaks repeats, goes back, corrects himself and leaves a
 * question open for ten minutes; writing straight from that, its order and its turns stay in the text. So first everything the
 * class teaches is taken out, idea by idea and joined ("answers 3"), over the whole class at once; and each section is then
 * written from its ideas. Only the requests: plain Java.
 *
 * <p>The words of the class are not in front of whoever writes (since 1.9.77). He preferred the first Word of "ELUL" to the third:
 * with a poor transcript Gemini had to write from the idea (8,221 words said, 6,739 written); with a good one next to it, it
 * dressed up what was said (9,315 written, three times the dialogue). What was said is still what everything is checked against.
 */
final class ClassWays {
    private ClassWays() { }

    /** What went wrong in his first class (ELUL, 23-12-2026): a "no es cierto" left out, a story hung on somebody else, a name guessed. */
    static final String CARE = "Si el Rab aclara que algo no es así, que él no opina eso o que solo es una opinión, esa aclaración va siempre. "
            + "Cada relato y cada frase es de quien él dijo: si no queda claro de quién habla, déjalo sin nombre (\"un gran Rab\", \"una persona\"), nunca lo adivines ni se lo pongas a otro. "
            + "Los dichos y juegos de palabras van con su remate, y quién los dijo si él lo mencionó. "
            + "Una palabra de la transcripción que no significa nada está mal oída: no la copies ni le inventes un sentido; escribe la idea sin ella, y si sin ella se pierde la idea, o donde dice [inaudible] en algo importante, empieza el párrafo con !!. "
            + "Las palabras hebreas en fonética empiezan con mayúscula (Teshubá, Tefilá, Tzadikim), también dentro de una frase citada. \"Él\" va con mayúscula cuando habla de Hashem. "
            + "Lo que anuncia la institución (su página, sus libros, sus grabaciones, dónde se consiguen) no es parte de la clase y no va. ";

    /** What makes it a page of a book and not somebody speaking in good clothes: what the first Word had and the third lost. */
    static final String PAGE = "CÓMO QUEDA EN EL LIBRO (es lo que más importa):\n"
            + "- Se cuenta, no se actúa. Lo que alguien dijo va contado dentro de la oración. Entre comillas solo van el Pasuk, el dicho y la frase que remata un relato o un ejemplo.\n"
            + "- Cada idea se dice una sola vez, completa y con sus detalles. No la anuncies antes ni la repitas después con otras palabras, tampoco para cerrar el párrafo.\n"
            + "- El Pasuk se dice una vez y su lugar entre corchetes también; luego sigue lo que enseña. La fonética va solo si es corto o si se explican esas mismas palabras, y enseguida la traducción entre paréntesis: \"Aní Ledodí Vedodí Li\" (\"Yo soy para mi amado y mi amado es para mí\"). Un Pasuk largo va directo en español.\n"
            + "- Nada de lo que se le dice a un público: \"imaginen ustedes\", \"como ya saben\", \"fijémonos\", \"pongan atención\", \"lo que mencionamos la semana pasada\", el nombre de quien estaba sentado enfrente, qué día es hoy.\n"
            + "- Una pregunta abre un tema o una dificultad de verdad, y no hay dos seguidas. No conviertas en pregunta lo que se puede decir.\n"
            + "- Un párrafo por idea, de 60 a 130 palabras. Palabras sencillas y exactas: nada de adjetivos para adornar.\n"
            + "ASÍ NO (se quedó la forma de hablar): Imaginen que esa persona anunciara: \"Yo voy a hacer la boda de mi hija\", y cuando le preguntaran: \"¿Quién es el novio?\", respondiera: \"No tiene novio, no importa, la boda se hace igual\". Evidentemente las cosas no son así. Lo primero de todo es salir a buscar novio.\n"
            + "ASÍ SÍ: Imaginemos a una persona que anuncia con entusiasmo la boda de su hija y, cuando le preguntan quién es el novio, responde muy tranquila que todavía no hay, pero que la fiesta se hará de todas maneras. Antes de festejar una boda es indispensable buscar al novio, pasar por el compromiso y cumplir con cada uno de los preparativos.\n";
    /** Written, a class takes about this much of what was said: speaking repeats. More than what was said is never the ideas. */
    static int size(String said) { return Math.round(words(said) * .8f); }
    static int words(String t) { String x = t == null ? "" : t.trim(); return x.isEmpty() ? 0 : x.split("\\s+").length; }
    static boolean swollen(String said, String written) { int n = words(said); return n >= 300 && words(written) > n * .95; }
    /** How much of it is between quotes, 0 to 100: a class told line by line is a script. */
    static int spoken(String t) {
        int in = 0; java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\"“]([^\"“”]*)[\"”]").matcher(t == null ? "" : t); while (m.find()) in += words(m.group(1));
        return Math.round(100f * in / Math.max(1, words(t)));
    }
    /** For a section that came out as long as what was said. */
    static String tighter(String written, int most) {
        return "Este fragmento de un libro de Torá tiene " + words(written) + " palabras y todavía se nota que alguien lo estaba hablando. Déjalo en unas " + most + " como máximo, sin perder NINGUNA idea, detalle, relato, ejemplo, nombre ni fuente: "
                + "lo que sobra son las repeticiones, los diálogos línea por línea, las preguntas de más y las frases que solo anuncian o cierran.\n" + PAGE
                + "Los Pesukim no cambian. Los subtítulos con ## y los párrafos que empiezan con !! se quedan. No agregues nada. Responde solo con el texto.\n\nTEXTO:\n" + written;
    }
    /** The place of a Pasuk that is being explained goes once under each subtitle, not each time a few of its words come back. */
    static String once(String text) {
        StringBuilder out = new StringBuilder(); Set<String> seen = new HashSet<>(); java.util.regex.Pattern place = java.util.regex.Pattern.compile(" ?\\[(\\p{Lu}[^\\[\\]\\n]{1,40} \\d[^\\[\\]\\n]{0,14})\\]");
        for (String line : text.split("\n", -1)) {
            if (line.startsWith("#")) seen.clear();
            java.util.regex.Matcher m = place.matcher(line); StringBuffer b = new StringBuffer();
            while (m.find()) m.appendReplacement(b, java.util.regex.Matcher.quoteReplacement(seen.add(m.group(1)) ? m.group() : "")); m.appendTail(b);
            out.append(b).append('\n');
        }
        out.setLength(out.length() - 1); return out.toString();
    }

    /** What the class quotes, to look for it before the last hearing: {@code one} and {@code two} are what each ear wrote, part by part. */
    static String quoted(List<String> one, List<String> two, String title) {
        StringBuilder said = new StringBuilder(); for (int i = 0; i < one.size(); i++) said.append("=== PARTE ").append(i + 1).append(" ===\n1) ").append(one.get(i).trim()).append(i < two.size() && !two.get(i).trim().isEmpty() ? "\n2) " + two.get(i).trim() : "").append("\n\n");
        return "Esta es la transcripción de una clase de Torá en español, hecha dos veces por oídos que no saben hebreo: los Pesukim que el Rab cita salieron escritos como suenan, cortados o convertidos en palabras españolas parecidas. "
                + "Reconoce qué pasajes del Tanaj, de Pirké Abot o de la Tefilá tomada de ellos cita, traduce o va explicando, por cómo suena el hebreo, por la traducción que da y por el tema.\n"
                + "Si explica un pasaje Pasuk por Pasuk, da el pasaje completo (por ejemplo Bereshit 22, 1-8). No pongas pasajes que solo tienen que ver con el tema: solo los que cita o explica. Si no estás seguro de cuál es, no lo pongas.\n"
                + "RESPUESTA: una línea por pasaje, sin nada más, con esta forma exacta:\nnúmero de la parte | libro en fonética capítulo, pesukim | las palabras de la transcripción donde lo cita\n"
                + "Libros: Bereshit, Shemot, Vayikra, Bamidbar, Debarim, Yehoshua, Shoftim, Shemuel 1, Shemuel 2, Melajim 1, Melajim 2, Yeshayahu, Yirmeyahu, Yejezkel, Hoshea, Yoel, Amos, Yona, Mija, Zejaria, Malaji, Tehilim, Mishle, Iyob, Shir Hashirim, Rut, Eja, Kohelet, Ester, Daniel, Ezra, Nejemia, Dibre Hayamim 1, Dibre Hayamim 2, Pirke Abot.\n"
                + (title == null || title.trim().isEmpty() ? "" : "\nTÍTULO DE LA CLASE: " + title.trim() + "\n") + "\nCLASE:\n" + said;
    }
    /** {part (from 0), place, the words} of each line of that answer. */
    static List<String[]> found(String answer, int parts) {
        List<String[]> out = new ArrayList<>(); Set<String> seen = new HashSet<>();
        for (String l : answer.split("\n")) {
            String[] x = l.replaceAll("^[\\s*•-]+", "").split("\\s*\\|\\s*"); if (x.length < 2) continue;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})").matcher(x[0]); if (!m.find()) continue;
            int p = Integer.parseInt(m.group(1)) - 1; String place = x[1].replaceAll("[\\[\\]*]", "").trim(); if (p < 0 || p >= parts || !seen.add(p + place)) continue;
            out.add(new String[]{String.valueOf(p), place, x.length > 2 ? x[2].replaceAll("^[\"“«]+|[\"”»]+$", "").trim() : ""}); if (out.size() >= 40) break;
        }
        return out;
    }
    /** The places a section may put between brackets, with the Hebrew they were checked against. */
    static String sources(String list) {
        return list == null || list.trim().isEmpty() ? "" : "PESUKIM DE ESTE FRAGMENTO (ya comprobados). Cuando escribas uno, pon su lugar exacto entre corchetes, y que la traducción diga lo que dice el hebreo sin quitar la explicación del Rab. "
                + "No pongas entre corchetes ningún otro lugar, salvo el que el Rab diga con todas sus palabras. Los que el Rab no cita en el fragmento no van:\n" + list.trim();
    }

    /** First step, over the whole class: {@code parts} is what was said, in stretches. */
    static String outline(List<String> parts, String title, String names) {
        StringBuilder said = new StringBuilder(); for (int i = 0; i < parts.size(); i++) said.append("=== PARTE ").append(i + 1).append(" ===\n").append(parts.get(i).trim()).append("\n\n");
        return "Esta es la transcripción de una clase de Torá: una persona hablando, grabada, con vueltas, repeticiones, frases a medias y alguna palabra mal oída. "
                + "Lee la clase COMPLETA y entiende el argumento: qué se pregunta, qué se responde, con qué se prueba y a dónde lleva. Luego saca TODO lo que enseña o cuenta, para que otra persona pueda escribirlo en un libro.\n"
                + "- Esa persona NO oyó la clase ni va a ver esta transcripción: solo tendrá tus líneas. Cada una lleva la idea entera, con su porqué y todos sus detalles, en oraciones claras tuyas, nunca copiando cómo se habló.\n"
                + "- Una línea numerada por cada idea, con numeración seguida en toda la clase. Cada línea empieza con lo que hace: PREGUNTA, RESPUESTA, PRUEBA, PASUK, CITA, RELATO, EJEMPLO, CONTRASTE, CONSEJO o CONCLUSIÓN.\n"
                + "- Di con cuál se une y cómo (\"responde a la 3\", \"prueba la 5\", \"sigue el relato de la 8\"), también cuando la pregunta quedó abierta en una parte y se contestó en otra.\n"
                + "- Lo que dijo en pedazos o repitió va junto, una sola vez, con todos sus detalles. Si se corrigió a sí mismo (\"no, perdón, fue Itzjak\"), va solo lo corregido.\n"
                + "- Relatos y ejemplos: todos sus momentos, en orden, y quién hace o dice cada cosa, contado. Entre comillas, palabra por palabra, solo la frase que los remata.\n"
                + "- Los Pesukim y las citas, como los dijo, y su fuente SOLO si él la dijo: [Bereshit 5, 7], [Shabat 88B]. No la completes ni la busques.\n"
                + "- Si aclara que algo no es así, que no está de acuerdo o que es solo una opinión, la línea lo dice. De quién es cada relato y cada frase: como él lo dijo; si no queda claro, \"alguien\", nunca un nombre adivinado.\n"
                + "- Los dichos y juegos de palabras, con su remate.\n"
                + "- No van saludos, avisos, anuncios de la institución (su página, sus libros, sus grabaciones), bromas sueltas ni muletillas. Tampoco lo que era solo de ese día (qué fecha es hoy, lo que se dijo la semana pasada, lo que le comenta a alguien que está enfrente, por su nombre o no), salvo que la enseñanza dependa de eso. Sí va todo lo demás, aunque parezca un detalle.\n"
                + "- No agregues nada: ni una explicación, ni un nombre, ni una conclusión que él no haya dicho. Si algo no se entiende, escribe la línea con lo que sí se entiende y termina con (DUDA).\n"
                + "RESPUESTA: por cada parte, su marca exacta (=== PARTE 1 ===, === PARTE 2 ===...) y debajo sus líneas. Cada idea va en la parte donde se dijo (si la repitió en varias, solo en la que mejor la explica), y ninguna parte queda vacía. Nada más.\n"
                + (title == null || title.trim().isEmpty() ? "" : "\nTÍTULO DE LA CLASE: " + title.trim() + "\n") + (names == null || names.isEmpty() ? "" : "\nGRAFÍA DE NOMBRES Y TÉRMINOS (no es fuente de nada): " + names + "\n")
                + "\nCLASE:\n" + said;
    }
    /** The ideas of each part, or null when the answer does not have them all. */
    static String[] parts(String answer, int n) {
        String[] out = new String[n]; java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^\\W*PARTE\\s+(\\d+)\\W*$").matcher(answer);
        int last = -1, from = 0;
        while (true) {
            boolean more = m.find(); int end = more ? m.start() : answer.length();
            if (last >= 1 && last <= n) out[last - 1] = ((out[last - 1] == null ? "" : out[last - 1] + "\n") + answer.substring(from, end)).trim();
            if (!more) break; last = Integer.parseInt(m.group(1)); from = m.end();
        }
        for (String s : out) if (s == null || s.length() < 20) return null;
        return out;
    }
    /** What one section gets: its ideas, how the class goes on around them, and the examples of how he turns speech into a page. */
    static String forSection(String[] ideas, int index, String examples) {
        StringBuilder b = new StringBuilder("\nESCRIBE A PARTIR DE ESTAS IDEAS. Son todo lo que se enseñó en este fragmento, ya en orden y unido, y lo único que tienes: donde se te pida ser fiel a la transcripción, es a estas líneas. Escríbelas todas, donde cada una nace de la anterior. "
                + "No es una lista: no pongas los números ni las palabras PREGUNTA, RESPUESTA, etc. Si una línea no alcanza para saber algo, no lo completes tú. Una línea que termina con (DUDA) va en un párrafo que empieza con !!.\n");
        b.append(ideas[index].trim()).append('\n');
        if (index > 0) b.append("\nYA QUEDÓ ESCRITO ANTES (para enlazar; no lo repitas):\n").append(tail(ideas[index - 1], 700)).append('\n');
        if (index + 1 < ideas.length) b.append("\nVIENE DESPUÉS (para saber a dónde va; no lo escribas):\n").append(head(ideas[index + 1], 700)).append('\n');
        if (examples != null && !examples.isEmpty()) b.append("\nASÍ PASA EL AUTOR DE LO HABLADO A LO ESCRITO (aprende el modo; de aquí no tomes ninguna idea, relato ni fuente):\n").append(examples).append('\n');
        return b.toString();
    }
    private static String head(String t, int max) { if (t.length() <= max) return t; int i = t.lastIndexOf('\n', max); return t.substring(0, i > 100 ? i : max); }
    private static String tail(String t, int max) { if (t.length() <= max) return t; int i = t.indexOf('\n', t.length() - max); return t.substring(i > 0 && i < t.length() - 100 ? i + 1 : t.length() - max); }

    /** The examples most like what is going to be written (a story next to a story, a question next to a question), never the same ones in every section. */
    static String examples(String file, String ideas, int section, int max) {
        List<String[]> all = new ArrayList<>(); for (String b : file.split("(?m)^### ")) { int i = b.indexOf('\n'); if (i > 0 && b.contains("HABLADO:") && b.contains("ESCRITO:")) all.add(new String[]{b.substring(0, i), b.substring(i + 1).trim()}); }
        if (all.isEmpty()) return "";
        String t = ideas.toUpperCase(Locale.ROOT); double story = part(t, "RELATO"), ask = part(t, "PREGUNTA") + part(t, "RESPUESTA"), verse = part(t, "PASUK") + part(t, "CITA") + part(t, "PRUEBA"), sample = part(t, "EJEMPLO") + part(t, "CONTRASTE"), moral = part(t, "CONCLUSI") + part(t, "CONSEJO");
        List<double[]> order = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            String k = all.get(i)[0].toLowerCase(Locale.ROOT); double s = 0;
            if (k.contains("relato") || k.contains("diálogo")) s += story; if (k.contains("pregunta") || k.contains("respuesta")) s += ask; if (k.contains("pasuk") || k.contains("pesukim") || k.contains("guemará") || k.contains("prueba")) s += verse;
            if (k.contains("ejemplo") || k.contains("parábola") || k.contains("contraste")) s += sample; if (k.contains("enseñanza") || k.contains("consejo") || k.contains("conclusión") || k.contains("ánimo")) s += moral;
            order.add(new double[]{s + ((i * 7 + section * 5) % all.size()) * .02, i});
        }
        order.sort((a, b) -> Double.compare(b[0], a[0])); StringBuilder out = new StringBuilder();
        LinkedHashSet<Integer> take = new LinkedHashSet<>(); for (int i = 0; i < order.size() && take.size() < max - 1; i++) take.add((int) order.get(i)[1]);
        for (int i = section * 5 + 3; take.size() < Math.min(max, all.size()); i++) take.add(i % all.size()); // the last one goes round, so the whole class does not copy the same three
        for (int i : take) out.append("---\n").append(all.get(i)[1]).append('\n');
        return out.toString();
    }
    private static double part(String t, String word) { int n = 0, all = 1; for (String l : t.split("\n")) { if (l.trim().isEmpty()) continue; all++; if (l.contains(word)) n++; } return n / (double) all; }
}
