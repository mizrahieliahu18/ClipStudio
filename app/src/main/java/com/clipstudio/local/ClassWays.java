package com.clipstudio.local;

import java.util.*;

/**
 * From somebody speaking to a page of a book, in two steps. Whoever speaks repeats, goes back, corrects himself and leaves a
 * question open for ten minutes; writing straight from that, its order and its turns stay in the text. So first everything the
 * class teaches is taken out, idea by idea and joined ("answers 3"), over the whole class at once; and each section is then
 * written from its ideas, with the words of the class next to them only to be faithful. Only the requests: plain Java.
 */
final class ClassWays {
    private ClassWays() { }

    /** First step, over the whole class: {@code parts} is what was said, in stretches. */
    static String outline(List<String> parts, String title, String names) {
        StringBuilder said = new StringBuilder(); for (int i = 0; i < parts.size(); i++) said.append("=== PARTE ").append(i + 1).append(" ===\n").append(parts.get(i).trim()).append("\n\n");
        return "Esta es la transcripción de una clase de Torá: una persona hablando, grabada, con vueltas, repeticiones, frases a medias y alguna palabra mal oída. "
                + "Lee la clase COMPLETA y entiende el argumento: qué se pregunta, qué se responde, con qué se prueba y a dónde lleva. Luego saca TODO lo que enseña o cuenta, para que otra persona pueda escribirlo en un libro.\n"
                + "- Una línea numerada por cada idea, con numeración seguida en toda la clase. Cada línea empieza con lo que hace: PREGUNTA, RESPUESTA, PRUEBA, PASUK, CITA, RELATO, EJEMPLO, CONTRASTE, CONSEJO o CONCLUSIÓN.\n"
                + "- Di con cuál se une y cómo (\"responde a la 3\", \"prueba la 5\", \"sigue el relato de la 8\"), también cuando la pregunta quedó abierta en una parte y se contestó en otra.\n"
                + "- Lo que dijo en pedazos o repitió va junto, una sola vez, con todos sus detalles. Si se corrigió a sí mismo (\"no, perdón, fue Itzjak\"), va solo lo corregido.\n"
                + "- Relatos y ejemplos: todos sus momentos, quién dice qué y las frases que dijo cada uno.\n"
                + "- Los Pesukim y las citas, como los dijo, y su fuente SOLO si él la dijo: [Bereshit 5, 7], [Shabat 88B]. No la completes ni la busques.\n"
                + "- No van saludos, avisos, bromas sueltas ni muletillas. Sí va todo lo demás, aunque parezca un detalle.\n"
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
        StringBuilder b = new StringBuilder("\nESCRIBE A PARTIR DE ESTAS IDEAS. Son todo lo que se enseñó en este fragmento, ya en orden y unido. Escríbelas completas, en párrafos con cuerpo, donde cada una nace de la anterior. "
                + "No es una lista: no pongas los números ni las palabras PREGUNTA, RESPUESTA, etc. El fragmento de la transcripción va al final solo para que seas fiel: de ahí tomas los detalles y lo que dijo cada quien, nunca el orden ni la forma de hablar.\n");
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
