package com.clipstudio.local;

import java.util.*;
import java.util.regex.*;

/**
 * Reads a paragraph before and after it was rewritten and says, sentence by sentence, whether every idea is still there and
 * nothing was made up. That is what the author asked for (23 Dec 2026): the words may change, no idea (big or small) may be
 * left out, the message stays and nothing is invented. Comparing words could not tell that, and threw good prose away.
 * Who answers is somebody else ({@link Ask}), so this is tested without Android or Gemini.
 */
final class Judge implements AuthorVoice.Reader {
    interface Ask { /** How sure "yes" is for each question about the text (0 to 1), or null when nobody can answer now. */ double[] yes(String text, List<String> questions) throws Exception; }
    /** An idea of the Hebrew that is not in the Spanish, and how far into the page it comes (0 to 1). */
    static final class Lost { final String idea; final double at; Lost(String idea, double at) { this.idea = idea; this.at = at; } }

    /** Under this, the answer is taken as "no". */
    static final double SURE = .5, LOOSE = .35;
    private final Ask ask; private final String[] source; private final boolean spoken; int read, refused;
    /** {@code source}: the Hebrew of each page, or null. */
    Judge(Ask ask, String[] source) { this(ask, source, false); }
    /** {@code spoken}: the source is what was said in a class (its transcript), not a Hebrew page. */
    Judge(Ask ask, String[] source, boolean spoken) { this.ask = ask; this.source = source; this.spoken = spoken; }

    /** A text in ideas: its sentences, and the long ones cut where they join two things (a detail lost in a long sentence is lost too). */
    static List<String> ideas(String text) {
        List<String> out = new ArrayList<>(); String carry = "";
        for (String s : text.replaceAll("\\s+", " ").trim().split("(?<=[.!?…][\"”'’)\\]]{0,2})\\s+(?=[\\p{Lu}¿¡\"“'(\\[\\u05D0-\\u05EA])")) {
            List<String> pieces = new ArrayList<>();
            if (s.length() <= 190) pieces.add(s);
            else { StringBuilder b = new StringBuilder(); for (String x : s.split("(?<=[,:])\\s+(?=(?:y|e|pero|porque|aunque|mientras|sino|ya que|pues|de modo que|al grado|cuando|para que|así como|sin embargo|además)\\s)|(?<=:)\\s+")) { if (b.length() > 70) { pieces.add(b.toString().trim()); b.setLength(0); } b.append(x).append(' '); } if (b.toString().trim().length() < 30 && !pieces.isEmpty()) pieces.set(pieces.size() - 1, pieces.get(pieces.size() - 1) + " " + b.toString().trim()); else pieces.add(b.toString().trim()); }
            for (String p : pieces) { String x = (carry + " " + p).trim(); if (x.length() < 22) { carry = x; continue; } carry = ""; out.add(x); }
        }
        if (!carry.isEmpty()) { if (out.isEmpty()) out.add(carry); else out.set(out.size() - 1, out.get(out.size() - 1) + " " + carry); }
        return out;
    }
    private static String quoted(String s) { return "«" + (s.length() > 600 ? s.substring(0, 600) : s) + "»"; }
    private static String brief(String s) { return s.length() > 170 ? s.substring(0, 170) + "…" : s; }

    @Override public String fault(String old, String now, int page) throws Exception {
        String he = source != null && page >= 0 && page < source.length && source[page] != null ? source[page].trim() : "";
        return compare(old, now, he);
    }
    /** "" when the new version is right, what is wrong with it when not, null when nobody answered. */
    String compare(String old, String now, String hebrew) throws Exception {
        List<String> before = ideas(old), after = ideas(now), q = new ArrayList<>();
        for (String s : before) q.add("¿La VERSIÓN NUEVA conserva esta idea del ORIGINAL con todos sus detalles, aunque la diga con otras palabras o en otro lugar? Idea: " + quoted(s));
        for (String s : after) q.add("¿Lo que afirma esta frase de la VERSIÓN NUEVA ya está en el ORIGINAL, aunque ahí se diga con otras palabras? Si la frase solo enlaza, presenta, pregunta o resume lo que dice el ORIGINAL, la respuesta es sí. Frase: " + quoted(s));
        q.add("¿La VERSIÓN NUEVA deja el mismo mensaje que el ORIGINAL, sin contradecirlo, sin exagerarlo y sin cambiar quién dice o hace cada cosa?");
        double[] y = ask.yes("ORIGINAL:\n" + old + (hebrew.isEmpty() ? "" : (spoken ? "\n\nORIGINAL, lo que se dijo en la clase (transcripción del audio):\n" : "\n\nORIGINAL, la página completa en hebreo:\n") + hebrew) + "\n\nVERSIÓN NUEVA:\n" + now, q);
        if (y == null || y.length != q.size()) return null;
        read++; List<String> lost = new ArrayList<>(), more = new ArrayList<>();
        for (int i = 0; i < before.size(); i++) if (y[i] < SURE) lost.add("«" + brief(before.get(i)) + "»");
        for (int i = 0; i < after.size(); i++) if (y[before.size() + i] < SURE) more.add("«" + brief(after.get(i)) + "»");
        StringBuilder b = new StringBuilder();
        if (!lost.isEmpty()) b.append("le falta ").append(lost.size() == 1 ? "esta idea: " : "esto: ").append(String.join(" y ", lost.subList(0, Math.min(3, lost.size()))));
        if (!more.isEmpty()) b.append(b.length() > 0 ? "; además " : "").append("dice algo que no está en el original: ").append(String.join(" y ", more.subList(0, Math.min(2, more.size()))));
        if (b.length() == 0 && y[y.length - 1] < SURE) b.append("cambia el mensaje del original");
        if (b.length() > 0) refused++;
        return b.toString();
    }

    /** The ideas of a Hebrew page that its Spanish does not say. Empty also when nobody answered or the answer cannot be trusted. */
    List<Lost> missing(String hebrew, String spanish) throws Exception {
        List<String> all = new ArrayList<>(); List<Double> at = new ArrayList<>(); double total = Math.max(1, hebrew.length()), done = 0;
        for (String line : hebrew.split("\n")) {
            String l = line.trim(); double start = done; done += line.length() + 1;
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("+")) continue;
            double in = 0; for (String s : l.split("(?<=[.!?:])\\s+")) { double middle = start + in + s.length() / 2.0; in += s.length() + 1; if (s.replaceAll("[^\\u05D0-\\u05EA]", "").length() < 14) continue; all.add(s.trim()); at.add(Math.min(1, middle / total)); }
        }
        List<Lost> out = new ArrayList<>(); if (all.isEmpty()) return out;
        List<String> q = new ArrayList<>(); for (String s : all) q.add("¿El TEXTO EN ESPAÑOL dice la idea de esta frase del ORIGINAL EN HEBREO, aunque sea con otras palabras? Frase: " + quoted(s));
        double[] y = ask.yes("ORIGINAL EN HEBREO:\n" + hebrew + "\n\nTEXTO EN ESPAÑOL:\n" + spanish, q);
        if (y == null || y.length != q.size()) return out;
        for (int i = 0; i < y.length; i++) if (y[i] < LOOSE) out.add(new Lost(all.get(i), at.get(i)));
        // Half a page "missing" is the judge not following the Hebrew, not the translation.
        if (all.size() >= 4 && out.size() > all.size() * .4) out.clear();
        return out;
    }

    // ---- A class: what was said against what was written -------------------------------------------------------------
    /** What was taught in this stretch of the class and is not in what was written; null when nobody answered or the answer cannot be trusted. */
    List<Lost> missed(String said, String written) throws Exception {
        List<String> all = ideas(said), q = new ArrayList<>(); List<Lost> out = new ArrayList<>(); if (all.isEmpty()) return out;
        for (String s : all) q.add("¿La REDACCIÓN recoge lo que enseña o cuenta esta frase de la CLASE, aunque lo diga con otras palabras o en otro lugar? "
                + "Si la frase es un saludo, un aviso, una muletilla, algo que ya se dijo o no enseña nada, la respuesta es sí. Frase: " + quoted(s));
        double[] y = ask.yes("CLASE (transcripción del audio; puede traer palabras mal oídas):\n" + said + "\n\nREDACCIÓN:\n" + written, q);
        if (y == null || y.length != q.size()) return null;
        double at = 0, total = 1; for (String s : all) total += s.length() + 1;
        for (int i = 0; i < y.length; i++) { double middle = at + all.get(i).length() / 2.0; at += all.get(i).length() + 1; if (y[i] < LOOSE) out.add(new Lost(all.get(i), Math.min(1, middle / total))); }
        return all.size() >= 5 && out.size() > all.size() * .5 ? null : out;
    }
    /** The sentences of what was written that the class did not say; null when nobody answered or the answer cannot be trusted. */
    List<String> invented(String said, String written) throws Exception { return invented(said, written, false); }
    /** {@code told}: written with body, as he asked (27-12-2026): the scene, the mood and explaining a little more are not made up; a teaching or a fact is. */
    List<String> invented(String said, String written, boolean told) throws Exception {
        List<String> all = new ArrayList<>(), q = new ArrayList<>(), out = new ArrayList<>();
        for (String line : written.split("\n")) { String l = line.trim(); if (!l.isEmpty() && !l.startsWith("#")) all.addAll(ideas(l.replaceFirst("^!! ", ""))); }
        if (all.isEmpty()) return out;
        for (String s : all) q.add(told ? "¿Esta frase de la REDACCIÓN respeta la CLASE? La respuesta es sí si lo que dice se dijo ahí con otras palabras, y también si solo enlaza, prepara, pregunta, explica un poco más, describe la escena o le pone ambiente a algo que sí se dijo. "
                + "La respuesta es no solo si agrega una enseñanza, un hecho importante, una persona, una fuente, una cita o una conclusión que en la CLASE no están, o si cambia lo que pasó. Frase: " + quoted(s) : "¿Lo que afirma esta frase de la REDACCIÓN se dijo en la CLASE, aunque ahí se diga con otras palabras? "
                + "Si la frase solo enlaza, presenta, pregunta o resume lo que se dijo, la respuesta es sí. Frase: " + quoted(s));
        double[] y = ask.yes("CLASE (transcripción del audio; puede traer palabras mal oídas):\n" + said + "\n\nREDACCIÓN:\n" + written, q);
        if (y == null || y.length != q.size()) return null;
        for (int i = 0; i < y.length; i++) if (y[i] < LOOSE) out.add(all.get(i));
        return all.size() >= 5 && out.size() > all.size() * .5 ? null : out;
    }

    /** Does this page say what the paragraph attributes to it? null when nobody answered. */
    Boolean says(String page, String paragraph) throws Exception {
        double[] y = ask.yes("PÁGINA (hebreo o arameo):\n" + (page.length() > 24000 ? page.substring(0, 24000) : page), java.util.Collections.singletonList("¿Esta página contiene el pasaje o la enseñanza que este párrafo le atribuye? Párrafo: " + quoted(paragraph)));
        return y == null || y.length != 1 ? null : y[0] >= SURE;
    }
    /** Which of these Pesukim the class does quote, translate or explain; null when nobody answered or the answer cannot be trusted. */
    boolean[] cites(String said, List<String> verses) throws Exception {
        if (verses.isEmpty()) return new boolean[0]; List<String> q = new ArrayList<>();
        for (String v : verses) q.add("¿En la CLASE se cita, se traduce o se explica este pasaje, completo o una parte? El hebreo de la clase está escrito como suena y puede estar mal oído. Pasaje: " + quoted(v));
        double[] y = ask.yes("CLASE (transcripción del audio):\n" + said, q);
        if (y == null || y.length != q.size()) return null;
        boolean[] out = new boolean[y.length]; int no = 0; for (int i = 0; i < y.length; i++) if (!(out[i] = y[i] >= LOOSE)) no++;
        return y.length >= 4 && no > y.length * .6 ? null : out;
    }
    /** Does the Spanish quote say what the Pasuk says? True also when it can't be told: only a sure "no" counts. */
    boolean quotes(String pasuk, String quote) throws Exception {
        double[] y = ask.yes("PASUK, EN HEBREO:\n" + pasuk, Arrays.asList(
                "¿Esta cita dice lo que dice el PASUK, completo o solo una parte, aunque la traducción sea libre o esté en fonética? Cita: " + quoted(quote),
                "¿Esta cita dice lo que dice el PASUK, completo o solo una parte, aunque la traducción sea libre? Cita: «El comerciante cerró su tienda temprano y pagó los impuestos de la ciudad»"));
        // The second one is never in a Pasuk: a judge that says yes to it is not reading.
        return y == null || y.length != 2 || y[1] >= SURE || y[0] >= LOOSE;
    }

    // ---- Is this judge any good? Three known cases before trusting it with a book ------------------------------------
    private static final String WAS = "¿Acaso conserva el monte alguna clase de santidad? La respuesta es no. No queda en él ninguna santidad. Está permitido subir, dormir e incluso hacer fuego sobre él.",
            SHORT = "Cabría pensar que un monte que fue testigo de semejante revelación conservaría algo de su santidad. Sin embargo, no es así: una vez que la revelación concluyó, no quedó en él santidad alguna",
            GOOD = SHORT + ", al grado de que está permitido subir, dormir e incluso hacer fuego sobre él.";
    /** It accepts a good version, and notices an idea left out and one made up. */
    static boolean proves(Ask ask) throws Exception {
        Judge j = new Judge(ask, null);
        String a = j.compare(WAS, GOOD, ""), b = j.compare(WAS, SHORT + ".", ""), c = j.compare(WAS, GOOD + " Por eso los comerciantes de la región levantaron en su cima un mercado que abría todos los días.", "");
        if (a == null || b == null || c == null) throw new java.io.IOException("El juez no respondió.");
        return a.isEmpty() && b.contains("le falta") && c.contains("no está en el original");
    }
    private static final String SAID = "Buenas noches a todos, gracias por venir, apaguen por favor los teléfonos. La Torá se entregó en el desierto. ¿Por qué en el desierto? Porque el desierto no es de nadie, no tiene dueño, nadie puede decir esto es mío. "
            + "Así también la Torá, cualquiera que quiera puede venir y tomarla. Y otra cosa, en el desierto no hay distracciones, no hay tiendas ni ruido, y por eso ahí el pueblo pudo escuchar.",
            PART = "La Torá fue entregada en el desierto, y no por casualidad: el desierto no tiene dueño, y nadie puede decir que es suyo. Lo mismo ocurre con la Torá, que está abierta a todo el que quiera acercarse y tomarla.",
            WHOLE = PART + " Además, en el desierto no hay distracciones, ni tiendas ni ruido, y por eso el pueblo pudo escuchar ahí.";
    /** The same for a class: a greeting is not a teaching, a teaching left out is noticed, and so is a story nobody told. */
    static boolean provesSpoken(Ask ask) throws Exception {
        Judge j = new Judge(ask, null, true); List<Lost> cut = j.missed(SAID, PART), none = j.missed(SAID, WHOLE);
        List<String> clean = j.invented(SAID, WHOLE), story = j.invented(SAID, WHOLE + " Rabí Akibá contaba que su abuelo vendía camellos en ese mismo lugar.");
        if (cut == null || none == null || clean == null || story == null) return false;
        return none.isEmpty() && clean.isEmpty() && cut.size() >= 1 && cut.get(cut.size() - 1).idea.contains("distracciones") && story.size() == 1 && story.get(0).contains("camellos");
    }
    private static final String HE = "כל מה שנדרש מן האדם הוא הרצון. אם הרצון הפנימי המפעם בלבו הוא אמתי והוא ממלא כל ישותו, די בזה. את כל השאר הקדוש ברוך הוא כבר יעשה לו.",
            ES = "Todo lo que se exige al ser humano es la voluntad sincera. Si ese anhelo interior que late en su corazón es genuino y colma por completo todo su ser, eso basta.";
    /** The same for Hebrew: nothing missing in a whole translation, and the sentence left out found. */
    static boolean provesHebrew(Ask ask) throws Exception {
        Judge j = new Judge(ask, null); List<Lost> cut = j.missing(HE, ES);
        return cut.size() == 1 && cut.get(0).idea.startsWith("את כל השאר") && j.missing(HE, ES + " Todo lo demás, Hashem mismo se encargará de realizarlo por él.").isEmpty();
    }
}
