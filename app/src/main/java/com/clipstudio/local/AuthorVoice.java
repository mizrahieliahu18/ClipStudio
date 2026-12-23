package com.clipstudio.local;

import java.util.*;
import java.util.regex.*;

/**
 * One way of writing for everything the app writes in Spanish: translated books, the Word of a class and its folleto.
 * It holds the rules of flow that go in every request, points at the driest paragraphs (the answer stuck to its
 * question, chopped sentences, ideas with no link) without spending a request, and checks paragraph by paragraph that
 * the rewritten text kept everything. Pure Java, so it is tested without Android or Gemini.
 */
final class AuthorVoice {
    private AuthorVoice() { }

    /** What makes the text flow. The example is one the author read and approved (22 Dec 2026). */
    static final String FLOW = "CÓMO FLUYE EL TEXTO (es lo más importante de la redacción):\n"
            + "- Una pregunta nunca lleva la respuesta pegada y suelta. La pregunta se prepara y la respuesta se da en una oración completa que retoma lo que se preguntó y dice el porqué, si el original lo da. Prohibido responder con \"No.\", \"Claro que no.\", \"La respuesta es no.\" o una frase de tres palabras.\n"
            + "- Entre una idea y la siguiente se dice qué las une: causa, consecuencia, contraste, ejemplo, prueba o conclusión. El enlace nace de lo que dicen esas dos ideas y va dentro de la oración, no como una muletilla al principio.\n"
            + "- Las frases cortas que hablan de lo mismo se unen en una oración con cuerpo. Una frase breve se deja sola solo cuando remata una idea ya desarrollada.\n"
            + "- Cada cita se presenta antes y después se retoma lo que enseña.\n"
            + "- Enlazar y dar cuerpo es explicar mejor lo que YA está: nunca es agregar una enseñanza, una historia, una fuente, un dato o un sentimiento que el original no trae.\n"
            + "- Trabaja el párrafo completo, no cambies palabras sueltas: puedes reordenar las oraciones de una misma idea y volver a construirlas. Si al leerlo en voz alta suena a apuntes o a traducción, todavía no está.\n"
            + "- No repitas el mismo enlace en párrafos cercanos ni uses frases de oficina (\"cabe destacar\", \"en este sentido\", \"bajo esta perspectiva\").\n"
            + "ASÍ NO: ¿Acaso conserva alguna clase de santidad? La respuesta es no. No queda en él ninguna santidad. Está permitido subir, dormir e incluso hacer fuego sobre él.\n"
            + "ASÍ SÍ: Cabría pensar que un monte que fue testigo de semejante revelación conservaría algo de su santidad. Sin embargo, no es así: una vez que la revelación concluyó, no quedó en él santidad alguna, al grado de que está permitido subir, dormir e incluso hacer fuego sobre él.\n";

    private static final Pattern LINK = Pattern.compile("(?iu)(?<!\\p{L})(sin embargo|no obstante|por eso|por ello|por esta raz[oó]n|por lo tanto|por consiguiente|por el contrario|en cambio|de este modo|de esta (manera|forma)|"
            + "de la misma (manera|forma)|del mismo modo|es decir|adem[aá]s|de hecho|m[aá]s a[uú]n|as[ií]|entonces|porque|ya que|puesto que|pues|aunque|mientras|sino|a pesar de|debido a|gracias a|cuando|si bien|"
            + "al grado de|de modo que|para que|a su vez|asimismo|tambi[eé]n|incluso|por tanto|en consecuencia|pero|como|hasta que|a trav[eé]s de)(?!\\p{L})");

    /** The sentences outside quotation marks ("..." is somebody's words, not the writing), without [sources]. */
    static List<String> sentences(String paragraph) {
        String t = paragraph.replace('“', '"').replace('”', '"').replaceAll("\\[[^\\]]*\\]", "").replaceAll("\"[^\"]*\"", "«»");
        List<String> out = new ArrayList<>();
        for (String s : t.split("(?<=[.!?…])\\s+")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }
    private static int words(String s) { String x = s.replace("«»", " cita cita cita cita cita ").replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); return x.isEmpty() ? 0 : x.split(" ").length; }

    /** Why this paragraph reads dry, or null when it does not. {@code previous} is the paragraph before it. */
    static String dry(String paragraph, String previous) {
        String p = paragraph == null ? "" : paragraph.trim();
        if (p.isEmpty() || p.startsWith("#") || p.startsWith("!! ")) return null;
        List<String> s = sentences(p);
        if (previous != null && !previous.startsWith("#") && previous.trim().endsWith("?") && !s.isEmpty() && !s.get(0).endsWith("?") && words(s.get(0)) <= 7) return "respuesta pegada a la pregunta";
        for (int i = 1; i < s.size(); i++)
            if (s.get(i - 1).endsWith("?") && !s.get(i).endsWith("?") && words(s.get(i)) <= 9) return "respuesta pegada a la pregunta";
        int run = 0, total = 0, links = 0;
        for (String x : s) {
            int w = words(x); total += w;
            run = w <= 9 ? run + 1 : 0;
            if (run >= 3) return "frases cortadas";
        }
        Matcher m = LINK.matcher(String.join(" ", s)); while (m.find()) links++;
        if (s.size() >= 3 && total / (double) s.size() < 12) return "frases cortadas";
        if (s.size() >= 3 && links == 0) return "ideas sin enlace";
        if (s.size() >= 5 && links < s.size() / 4) return "ideas sin enlace";
        return null;
    }

    /** The lines of a text that read dry: line number → why. */
    static Map<Integer, String> dryLines(String text) {
        Map<Integer, String> out = new LinkedHashMap<>();
        String[] l = text.split("\n", -1); String previous = null;
        for (int i = 0; i < l.length; i++) {
            if (l[i].trim().isEmpty()) continue;
            String why = dry(l[i], previous);
            if (why != null) out.put(i, why);
            previous = l[i].trim();
        }
        return out;
    }

    /** One paragraph to rewrite: where it is, and why it reads dry (null when nothing certain was seen). */
    static final class Spot { int page, line; String text, why; /** What was wrong with the version that came back, when it was not accepted. */ String fault; }
    /** The paragraphs of several pages, in order (no headings, no red ones, nothing too short to rewrite). */
    static List<Spot> spots(String[] pages) {
        List<Spot> out = new ArrayList<>();
        for (int k = 0; k < pages.length; k++) {
            Map<Integer, String> d = dryLines(pages[k]); String[] l = pages[k].split("\n", -1);
            for (int i = 0; i < l.length; i++) {
                String t = l[i].trim();
                if (t.startsWith("#") || t.startsWith("!! ") || t.startsWith("⟦") || DocStructure.opener(t) || (t.length() < 60 && !d.containsKey(i))) continue;
                Spot s = new Spot(); s.page = k; s.line = i; s.text = t; s.why = d.get(i); out.add(s);
            }
        }
        return out;
    }
    /** Groups of paragraphs of up to {@code max} letters: one request each. */
    static List<List<Spot>> batches(List<Spot> all, int max) {
        List<List<Spot>> out = new ArrayList<>(); List<Spot> cur = new ArrayList<>(); int n = 0;
        for (Spot s : all) {
            if (!cur.isEmpty() && n + s.text.length() > max) { out.add(cur); cur = new ArrayList<>(); n = 0; }
            cur.add(s); n += s.text.length();
        }
        if (!cur.isEmpty()) out.add(cur);
        return out;
    }
    static String numbered(List<Spot> spots) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < spots.size(); i++) {
            Spot s = spots.get(i);
            b.append("=== PÁRRAFO ").append(i + 1).append(" ===\n");
            if (s.why != null) b.append("(Problema: ").append(s.why).append(".)\n");
            b.append(s.text).append("\n\n");
        }
        return b.toString();
    }
    /** His own linking expressions out of the lexicon ("A esto se refiere…", "Por eso…"), the only part that helps when there is no Hebrew. */
    static String linking(Collection<String> spanish) {
        StringBuilder b = new StringBuilder(); int n = 0;
        for (String e : new TreeSet<>(spanish)) {
            String x = e.trim(); if (x.length() < 8 || x.length() > 60 || !LINK.matcher(x).find()) continue;
            b.append("- ").append(x).append("\n"); if (++n >= 40) break;
        }
        return b.toString();
    }
    /** Puts the rewritten paragraphs in their place; one that lost or added something stays as it was. Returns how many changed. */
    static int place(String[] pages, List<Spot> spots, String answer, String known) {
        Matcher m = Pattern.compile("(?m)^\\W*===\\s*P[ÁA]RRAFO\\s+(\\d+)\\s*===\\W*$").matcher(answer);
        List<int[]> at = new ArrayList<>();
        while (m.find()) at.add(new int[]{Integer.parseInt(m.group(1)), m.start(), m.end()});
        int changed = 0; Set<Integer> seen = new HashSet<>();
        for (int k = 0; k < at.size(); k++) {
            int n = at.get(k)[0] - 1; if (n < 0 || n >= spots.size() || !seen.add(n)) continue;
            Spot s = spots.get(n);
            String now = answer.substring(at.get(k)[2], k + 1 < at.size() ? at.get(k + 1)[1] : answer.length()).trim()
                    .replaceFirst("^\\(Problema:[^\\n]*\\)\\s*", "").replaceAll("\\s*\\n+\\s*", " ").replace('“', '"').replace('”', '"').trim();
            if (now.equals(s.text)) { s.fault = null; continue; }
            s.fault = fault(s.text, now, known);
            if (s.fault != null) continue;
            String[] l = pages[s.page].split("\n", -1);
            if (s.line >= l.length || !l[s.line].trim().equals(s.text)) continue;
            l[s.line] = now; pages[s.page] = String.join("\n", l); s.text = now; changed++;
        }
        return changed;
    }

    /** The accepted paragraphs that still read badly for sure (a bare answer, chopped sentences): they deserve the second try too. */
    static List<Spot> stillDry(String[] pages, List<Spot> spots) {
        List<Spot> out = new ArrayList<>();
        for (Spot s : spots) {
            if (s.fault != null) continue;
            String why = dryLines(pages[s.page]).get(s.line);
            if (why != null && !why.startsWith("ideas")) { s.why = "todavía suena seco, " + why; out.add(s); }
        }
        return out;
    }
    /** The Hebrew of the pages these paragraphs are on. */
    static String originalOf(List<Spot> spots, String[] source) {
        if (source == null) return "";
        StringBuilder b = new StringBuilder(); int last = -1;
        for (Spot s : spots) if (s.page != last) { last = s.page; if (last < source.length && source[last] != null) b.append(source[last].trim()).append("\n\n"); }
        return b.toString();
    }

    private static String plain(String t) {
        return java.text.Normalizer.normalize(t.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
    private static Set<String> found(String regex, String t) { Set<String> s = new HashSet<>(); Matcher m = Pattern.compile(regex).matcher(t); while (m.find()) s.add(m.group()); return s; }
    /** Names: words with a capital that do not open a sentence or a quotation. */
    static Set<String> names(String t) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = Pattern.compile("(?<=[\\p{L}\\p{N},)\\]] )\\p{Lu}\\p{L}{2,}").matcher(t);
        while (m.find()) out.add(plain(m.group()));
        return out;
    }
    private static final Set<String> COMMON = new HashSet<>(Arrays.asList(("hashem tora pasuk pesukim mitzva mitzvot jajamim guemara midrash mishna shabat rab rabi creador creacion israel el su sus mi mis tu ti nuestros nuestro "
            + "perasha talmud presencia divina cielo cielos tefila teshuba tzadik tzadikim yehudi yehudim halaja").split(" ")));

    static boolean keeps(String old, String now, String known) { return fault(old, now, known) == null; }
    /** What the rewritten paragraph lost or added (sources, numbers, quotations, names, length), or null when it kept everything. */
    static String fault(String old, String now, String known) {
        if (now.length() < old.length() * .75) return "quedó mucho más corto: falta contenido";
        if (now.length() > old.length() * 2.3 + 120) return "quedó demasiado largo: hay relleno";
        Pattern he = Pattern.compile("[\\u05D0-\\u05EA]{2,}");
        if (now.startsWith("#") || now.contains("===") || he.matcher(now).find() && !he.matcher(old).find()) return "trae marcas o hebreo que no van";
        if (!found("\\[[^\\]]+\\]", now).equals(found("\\[[^\\]]+\\]", old))) return "cambiaste las fuentes entre corchetes: van exactamente iguales y ninguna nueva";
        if (!found("\\d+", now).equals(found("\\d+", old))) return "cambiaste un número";
        String n = " " + plain(now) + " ", o = " " + plain(old) + " ";
        Matcher q = Pattern.compile("\"([^\"]+)\"").matcher(old.replace('“', '"').replace('”', '"'));
        while (q.find()) { String x = plain(q.group(1)); if (x.split(" ").length >= 4 && !n.contains(" " + x + " ")) return "cambiaste las palabras de una cita entre comillas"; }
        for (String x : names(old)) if (!n.contains(" " + x + " ")) return "falta el nombre «" + x + "»";
        String k = " " + plain(known == null ? "" : known) + " ";
        for (String x : names(now)) if (!o.contains(" " + x + " ") && !k.contains(" " + x + " ") && !COMMON.contains(x)) return "agregaste «" + x + "», que no está en el original";
        return null;
    }

    // ---- His own pages as a model of voice --------------------------------------------------------------------------
    /** His book in passages of a few paragraphs in a row (700 to 1,900 letters), without titles or Hebrew. */
    static List<String> passages(String book) {
        List<String> out = new ArrayList<>(); StringBuilder cur = new StringBuilder(); int dry = 0;
        for (String line : (book + "\n#").split("\n")) {
            String t = line.trim(); if (t.isEmpty()) continue;
            boolean prose = t.length() > 120 && !t.matches("(?s)^[#&+=%–—-].*") && !Pattern.compile("[\\u05D0-\\u05EA]{12,}").matcher(t).find();
            if (!prose || cur.length() + t.length() > 1900) {
                if (cur.length() >= 700 && dry == 0) out.add(cur.toString().trim());
                cur.setLength(0); dry = 0;
            }
            if (prose && t.length() <= 1900) { cur.append(t).append("\n\n"); if (dry(t, null) != null) dry++; }
        }
        return out;
    }
    /** How a text is made, not what it is about: questions, quotations, sources and dialogue for its length. */
    private static double[] shape(String t) {
        double n = Math.max(1, t.length()) / 1000.0;
        int q = 0, c = 0, f = 0, d = 0;
        for (int i = 0; i < t.length(); i++) { char x = t.charAt(i); if (x == '?') q++; else if (x == '"' || x == '“' || x == '”') c++; else if (x == '[') f++; }
        Matcher m = Pattern.compile("(?iu)(dijo|respondió|preguntó|contestó|le dije|exclamó|una vez|cierta ocasión|un día)").matcher(t); while (m.find()) d++;
        return new double[]{q / n, c / n / 2, f / n, d / n};
    }
    /** The passages of his built most like this text. Chosen by shape on purpose: one on the same subject would lend its ideas, not only its voice. */
    static String model(List<String> pool, String text, int n) {
        double[] here = shape(text); List<double[]> order = new ArrayList<>();
        for (int i = 0; i < pool.size(); i++) { double[] x = shape(pool.get(i)); double d = 0; for (int k = 0; k < x.length; k++) d += Math.abs(x[k] - here[k]) / (1 + here[k]); order.add(new double[]{d, i}); }
        order.sort((a, b) -> Double.compare(a[0], b[0]));
        // Among the closest ones, a different few each time, so the book does not copy the same three passages all along.
        int near = Math.min(order.size(), Math.max(n, 24)); StringBuilder s = new StringBuilder(); int from = Math.floorMod(text.hashCode(), Math.max(1, near));
        for (int k = 0; k < Math.min(n, near); k++) s.append("---\n").append(pool.get((int) order.get((from + k * Math.max(1, near / n)) % near)[1]).trim()).append("\n\n");
        return s.toString();
    }

    /** The request that gives the text its last hand. {@code previous}: how the text right before it ends, to link with it. */
    static String prompt(List<Spot> spots, String examples, String expressions, String dictionary, String corrections, String previous, String passages, boolean keepLength) {
        return prompt(spots, examples, expressions, dictionary, corrections, previous, passages, keepLength, "");
    }
    /** {@code original}: the Hebrew these paragraphs come from ("" when there is none). It shows why one idea leads to the next, which a dry translation loses. */
    static String prompt(List<Spot> spots, String examples, String expressions, String dictionary, String corrections, String previous, String passages, boolean keepLength, String original) {
        return "Eres el autor de este texto de Torá en español y le das la última mano. Estos párrafos van seguidos y dicen lo correcto, pero suenan secos. "
                + "Reescribe cada uno para que fluya como un libro escrito en español desde el principio, y para que cada párrafo retome el anterior. "
                + "Los que llevan (Problema: …) son los más secos: ahí el cambio tiene que notarse. Si un párrafo ya fluye, déjalo casi igual.\n\n" + FLOW
                + "\nLO QUE NO CAMBIA: todas las ideas y su orden, los nombres, los números, las fuentes entre corchetes tal cual y las citas entre comillas palabra por palabra. "
                + "Comillas dobles rectas. Sin punto y coma, guiones ni rayas. Cada párrafo sigue siendo UN párrafo. "
                + "Para enlazar puedes nombrar a quien ya apareció en los párrafos cercanos, solo si no hay duda de que se habla de él.\n"
                + (keepLength ? "El texto tiene límite de hojas: que ningún párrafo crezca más de una línea.\n" : "Puede quedar algo más largo (hasta la mitad más), nunca por relleno.\n")
                + (passages.trim().isEmpty() ? "" : "\nPÁGINAS PUBLICADAS DEL AUTOR (así suena su libro: imita el cuerpo de sus oraciones, su ritmo y cómo pasa de una idea a otra; NO tomes de aquí ninguna idea, relato ni fuente):\n" + passages.trim() + "\n")
                + (examples.trim().isEmpty() ? "" : "\nASÍ CORRIGE EL AUTOR (párrafos reales suyos; imita lo que hace, no copies su contenido):\n" + examples.trim() + "\n")
                + (corrections.trim().isEmpty() ? "" : "\n" + corrections.trim() + "\n")
                + (expressions.trim().isEmpty() ? "" : "\nEXPRESIONES DEL AUTOR (solo donde encajen):\n" + expressions.trim() + "\n")
                + (dictionary.trim().isEmpty() ? "" : "\nDICCIONARIO (grafías obligatorias):\n" + dictionary.trim() + "\n")
                + (previous.trim().isEmpty() ? "" : "\nCÓMO TERMINA LO ANTERIOR (para enlazar, no lo repitas):\n" + previous.trim() + "\n")
                + (original.trim().isEmpty() ? "" : "\nEL ORIGINAL EN HEBREO (solo para ver cómo se unen las ideas: qué es pregunta, respuesta, prueba, contraste o conclusión, y qué enlace se perdió al traducir. "
                    + "No lo traduzcas de nuevo, no copies su orden de palabras y no agregues nada de él que no esté en los párrafos: si difieren, manda el español, que ya lo corrigió el autor):\n" + original.trim() + "\n")
                + "\nRESPUESTA: cada párrafo empieza con su marca exacta (=== PÁRRAFO 1 ===, === PÁRRAFO 2 ===...) y debajo solo el párrafo reescrito, sin el problema ni comentarios.\n\n" + numbered(spots);
    }
}
