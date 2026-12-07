package com.clipstudio.local;

import java.io.IOException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Spanish book-editorial protocol. Pure Java so the guards can be tested without Gemini or Android. */
final class EditorialProtocol {
    private EditorialProtocol() {}
    static final String RULES = """
        Eres redactor editorial profesional de literatura judía, Torá y conferencias del Rab. Escribe un capítulo publicable en español mexicano/latinoamericano, no un resumen ni una transcripción literal. No eres autor de las enseñanzas.
        FIDELIDAD ABSOLUTA: usa exclusivamente la transcripción original. No inventes enseñanzas, historias, personas, emociones, acontecimientos, circunstancias, fuentes, referencias, diálogos, conclusiones, interpretaciones religiosas ni traducciones de hebreo. No completes audio dudoso ni confundas términos hebreos con palabras españolas. No uses hechos de otras conferencias ni de ejemplos de estilo. La libertad editorial es de expresión, conexión y organización, no de contenido.
        Antes de redactar, analiza internamente TODA la clase: tema, hilo conductor, enseñanzas, preguntas, respuestas, pruebas, historias, ejemplos, fuentes, diálogos, conclusiones y dudas. Conserva cada enseñanza y cada matiz; no redactes fragmentos aislados. Elimina saludos, horarios, avisos técnicos, publicidad y muletillas solo si no contienen enseñanza. Conserva calendario y festividades cuando sean parte del argumento. Reorganiza selectivamente sin separar historias de su función ni alterar el sentido.
        Desarrolla las ideas con el cuerpo y profundidad que requieran, sin añadir premisas ni alargar por rellenar. Quita repeticiones orales vacías, conserva las enfáticas, pedagógicas y los matices distintos. Tono cálido, respetuoso, culto, accesible y espiritualmente profundo; suaviza expresiones ofensivas sin perder fuerza. Primera persona singular para vivencias del conferencista y preferentemente plural para enseñanzas generales. No escribas como comentarista externo.
        Integra hebreo con naturalidad; explica únicamente lo sustentado por la conferencia, sin inventar definiciones ni fonética. Respeta el diccionario aprobado. Conserva las fuentes tal como se citan, sin investigar ni completar referencias. Marca una referencia dudosa para revisión.
        Conserva título original; ya se incorpora al Word por separado, no lo repitas. Subtítulos pocos, con unidad temática: usa el marcador interno ## seguido de espacio (se convierte en = al exportar). Si el Rab cita un Pasuk para acompañar el título, usa + seguido del Pasuk y solo capítulo y número, sin nombre del Jumash. No inventes ese Pasuk. El título se exporta con &. Referencias internas entre corchetes: [Bereshit 5, 7], [Shabat 88B], [Yeshayá 57, 20]; folios del Talmud en mayúscula. No confundas referencias con las marcas de tiempo de la fuente.
        Historias con continuidad, riqueza y extensión proporcional a la enseñanza; no inventes detalles ni sentimientos. Alterna diálogo directo e indirecto, conservando citas relevantes y respuestas fieles. Si la introducción solo contiene avisos, empieza con una enseñanza real. No fuerces moralejas, introducciones ni conclusiones. No limites ni infles la extensión del capítulo.
        Cada frase debe surgir de la anterior; párrafos conectados, narración fluida, claridad y precisión. Evita calcos hebreos, ideas telegráficas, explicaciones pobres, conectores artificiales, redundancias, calificativos innecesarios, gigantesco, muchísimo, enorme, grandísimo, español peninsular y coloquialismos descuidados. Utiliza Hashem (salvo cita editorial expresamente aprobada), Pasuk, ahí, Rab al dirigirse al maestro, carro, Bet Hamidrash o Bet Midrash, Shabat sin artículo. No unifiques grafías hebreas dudosas.
        No uses punto y coma, guiones ni rayas en la redacción. Comillas dobles rectas. Usa puntuación natural, párrafos equilibrados y asteriscos emparejados solo para cursiva de términos hebreos transliterados.
        Cuando un término, fuente o fragmento sea incomprensible, conserva sus palabras reconocibles y marca el párrafo con !! seguido de espacio para revisión en rojo. No inventes una interpretación. No copies tiempos al cuerpo del capítulo; la auditoría localizará el audio.
        Antes de devolver el texto revisa internamente contenido, fidelidad, frase por frase, terminología, tipografía e integridad. No omitas el final ni repitas párrafos. Devuelve únicamente el capítulo, sin notas del modelo.
        """;

    static final String AUDIT = """
        Audita la totalidad de este capítulo frente a la transcripción con tiempos. No redactes ni insertes nuevas enseñanzas. La coincidencia de palabras sueltas no prueba que una afirmación exista. Comprueba cada enseñanza, matiz, historia, persona, cita, pregunta, respuesta, fuente, diálogo y conclusión, y detecta omisiones, cambios de sentido, invenciones, repeticiones, desorden y fragmentos dudosos. Distingue entre reformulación legítima e información añadida.
        Para cada omisión devuelve una cita CONTIGUA Y LITERAL de la transcripción sin tiempos, suficientemente específica, y una explicación breve de lo que falta. Para cada invención copia exactamente el párrafo completo del DOCUMENTO, sin reescribirlo. Para cada duda copia exactamente el párrafo completo del DOCUMENTO, una cita literal de la fuente si existe, y el motivo. Incluye los párrafos que empiezan con !!. No inventes citas ni tiempos; la app verificará las citas contra la fuente y localizará el audio. Si la transcripción misma es sospechosa, indica una duda, no la trates como confirmación del audio. No devuelvas párrafos listos para insertar. No declares verificado algo que no has podido comprobar.
        Responde exclusivamente JSON con las tres listas, incluso vacías:
        {"missing":[{"source":"cita literal","reason":"qué enseñanza falta"}],"invented":["párrafo exacto"],"doubts":[{"paragraph":"párrafo exacto","source":"cita literal o vacío","reason":"motivo"}]}
        """;

    static final class IncompleteException extends IOException {
        IncompleteException(String why) { super("Gemini no terminó el Word (" + why + "). Reintenta sin perder la transcripción."); }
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
