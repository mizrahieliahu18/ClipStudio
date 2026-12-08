package com.clipstudio.local;

import java.io.IOException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Spanish book-editorial protocol. Pure Java so the guards can be tested without Gemini or Android. */
final class EditorialProtocol {
    private EditorialProtocol() {}
    static final String RULES = """
        Redacta un capítulo de Torá publicable en español mexicano/latinoamericano. Habla con la voz del Rab: primera persona plural para enseñanzas y singular para sus vivencias. No escribas como reportero ni resumas.
        FUENTE ÚNICA: la transcripción del encargo. Conserva en orden cada enseñanza, matiz, argumento, ejemplo, historia, diálogo, pregunta y respuesta. No añadas hechos, explicaciones, interpretaciones, citas, referencias ni traducciones que no consten ahí. El mapa orienta; no sustituye la fuente. Si el mapa discrepa, manda la fuente.
        PRIMERO comprende cada argumento completo, su prueba y su relación con lo anterior. DESPUÉS redacta párrafos fluidos y conectados, no listas de frases. Elimina muletillas, saludos y pedidos técnicos sin enseñanza; no elimines una historia o el calendario cuando sustentan el tema. Mantén la intención del Rab y sus preguntas retóricas. No cierres cada fragmento con un resumen.
        Hebreo: usa las grafías aprobadas del diccionario únicamente para términos reconocibles. No traduzcas, completes ni interpretes una frase mal oída. Si es dudosa, conserva lo reconocible y señala el párrafo completo con !! al principio, sin explicación editorial dentro del capítulo. Las observaciones del modelo pertenecen a la auditoría, nunca al texto.
        Números y fuentes: coteja fechas, cantidades, nombres, negaciones y relaciones de causa con el contexto inmediato. Distingue número de palabra, día, hora, capítulo y folio. No conviertas uno en otro. Cita solo fuentes efectivamente mencionadas y números explícitos de la fuente. Referencias entre corchetes: nombre del texto, espacio y capítulo, coma, versículo; o tratado, folio y lado en mayúscula. No inventes referencias ni uses números de ejemplo o tiempos.
        Formato: el título ya lo añade la aplicación. Pocos subtítulos temáticos con ## y espacio. No repitas título, no añadas subtítulos vacíos ni signos aislados. Solo usa + para un Pasuk que el Rab cite expresamente como epígrafe del título; nunca para una cita de una conversación ni para indicar que falta una referencia.
        Tono cálido, culto, natural y profundo, párrafos equilibrados. Hashem, Pasuk, ahí, Rab, carro, Bet Hamidrash o Bet Midrash, Shabat sin artículo. Sin aumentativos innecesarios, calcos, redundancias, punto y coma, guiones ni rayas; comillas dobles rectas. Asteriscos emparejados solo para cursiva de hebreo transliterado.
        Revisa antes de responder: cada idea y ejemplo de la fuente sigue presente, no cambiaste los números ni el sentido, no añadiste nada, no hay notas del modelo ni repeticiones. Devuelve únicamente la redacción de esta fuente.
        """;

    static final String AUDIT = """
        Audita la totalidad de este capítulo frente a la transcripción con tiempos. No redactes ni insertes nuevas enseñanzas. La coincidencia de palabras sueltas no prueba que una afirmación exista. Comprueba cada enseñanza, matiz, analogía, historia, persona, cita, pregunta, respuesta, fuente, diálogo y conclusión. Examina también negaciones, fechas, números, unidades, secuencia y relaciones de causa. Una fecha no es una hora; el número de una palabra no es el día del calendario. Señala omisiones, cambios de sentido, invenciones, repeticiones, desorden y dudas. Distingue entre reformulación legítima e información añadida.
        Para cada omisión devuelve una cita CONTIGUA Y LITERAL de la transcripción sin tiempos, suficientemente específica, y una explicación breve de lo que falta. Para cada invención copia exactamente el párrafo completo del DOCUMENTO, sin reescribirlo. Para cada duda copia exactamente el párrafo completo del DOCUMENTO, una cita literal de la fuente si existe, y el motivo. Incluye los párrafos que empiezan con !! y cualquier nota del redactor dentro del capítulo. Verifica la voz narrativa, los títulos y las referencias contra la fuente. No declares válido un pasaje solo porque aparece en el mapa. No inventes citas ni tiempos; la app verificará las citas contra la fuente y localizará el audio. Si la transcripción misma es sospechosa, indica una duda, no la trates como confirmación del audio. No devuelvas párrafos listos para insertar. No declares verificado algo que no has podido comprobar.
        Responde exclusivamente JSON con las tres listas, incluso vacías:
        {"missing":[{"source":"cita literal","reason":"qué enseñanza falta"}],"invented":["párrafo exacto"],"doubts":[{"paragraph":"párrafo exacto","source":"cita literal o vacío","reason":"motivo"}]}
        """;

    static final class IncompleteException extends IOException {
        IncompleteException(String why) { super("La IA no terminó el Word (" + why + "). Reintenta sin perder la transcripción."); }
    }

    static String checked(String text, String finish) throws IncompleteException {
        if (!"STOP".equals(finish)) throw new IncompleteException(finish == null || finish.isEmpty() ? "sin confirmación de final" : finish);
        if (text == null || text.trim().isEmpty()) throw new IncompleteException("respuesta vacía");
        return text;
    }

    static String normalize(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** A real consecutive quotation, not a bag of common words. No semantic guarantee is implied. */
    static boolean supported(String source, String quote) {
        String q = normalize(quote);
        if (q.length() < 12 || q.split(" ").length < 3) return false;
        return (" " + normalize(source) + " ").contains(" " + q + " ");
    }

    static String mark(String doc, String paragraph) {
        String q = normalize(paragraph);
        if (q.isEmpty()) return doc;
        String[] lines = doc.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i].trim();
            if (s.isEmpty() || s.startsWith("!! ") || s.startsWith("## ")) continue;
            String n = normalize(s);
            if (n.equals(q) || (q.length() >= 12 && (" " + n + " ").contains(" " + q + " ")))
                lines[i] = "!! " + s;
        }
        return String.join("\n", lines);
    }

    static List<String> redParagraphs(String doc) {
        List<String> out = new ArrayList<>();
        for (String line : doc.split("\\r?\\n")) {
            String s = line.trim();
            if (s.startsWith("!! ")) out.add(s.substring(3));
        }
        return out;
    }

    /** Exact, unique paragraph anchors prevent replacement of unrelated or repeated passages. */
    static String replaceUnique(String doc, String old, String replacement) {
        if (old == null || old.trim().isEmpty() || old.contains("\n") || old.startsWith("## ") || old.startsWith("!! ")) return null;
        String[] lines = doc.split("\\r?\\n", -1);
        int at = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].equals(old)) {
                if (at >= 0) return null;
                at = i;
            }
        }
        if (at < 0) return null;
        lines[at] = replacement;
        return String.join("\n", lines);
    }

    static boolean literal(String source, String quote) {
        String q = normalize(quote), s = normalize(source);
        return !q.isEmpty() && (s.equals(q) || supported(source, quote));
    }

    /** Only editorial punctuation, never add/delete facts or remove a meaningful clause. */
    static String typography(String doc) {
        return doc.replace('“', '"').replace('”', '"').replace('«', '"').replace('»', '"')
                .replaceAll("[ \\t]*;[ \\t]*", ". ")
                .replaceAll("(?m)^=\\s+", "## ");
    }
}
