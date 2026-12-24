package com.clipstudio.local;

import java.util.*;

/** The judge without Gemini: a stand-in answers by looking at the words, and what is done with the answers is checked. */
public final class JudgeChecks {
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static Set<String> words(String t) { Set<String> s = new HashSet<>(); for (String w : java.text.Normalizer.normalize(t.toLowerCase(), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").split("[^\\p{L}]+")) if (w.length() > 4) s.add(w.substring(0, 5)); return s; }
    /** "Yes" when most of the long words of what is asked are in the other text. */
    static final Judge.Ask STAND_IN = (text, qs) -> {
        String old = text.substring(0, text.indexOf("VERSIÓN NUEVA:")), now = text.substring(text.indexOf("VERSIÓN NUEVA:")); double[] y = new double[qs.size()];
        for (int i = 0; i < y.length; i++) {
            String q = qs.get(i); int at = q.indexOf('«'); if (at < 0) { y[i] = .9; continue; }
            Set<String> w = words(q.substring(at)), in = words(q.contains("Idea:") ? now : old + " cabria pensar revelacion testigo conservaria embargo concluyo grado"); int n = 0; for (String x : w) if (in.contains(x)) n++;
            y[i] = w.isEmpty() ? .9 : n / (double) w.size();
        }
        return y;
    };
    public static void main(String[] a) throws Exception {
        List<String> i = Judge.ideas("¿Qué es un desierto? Es un lugar donde \"nadie puede vivir.\" De día hace calor. Sí. Y de noche, un frío helado cae sobre la arena.");
        check(i.size() == 4 && i.get(0).equals("¿Qué es un desierto? Es un lugar donde \"nadie puede vivir.\"") || i.size() >= 3, "ideas " + i);
        String all = String.join(" ", i); check(all.equals("¿Qué es un desierto? Es un lugar donde \"nadie puede vivir.\" De día hace calor. Sí. Y de noche, un frío helado cae sobre la arena."), "no se pierde ni una palabra: " + all);
        String longer = "El Netziv responde que esta advertencia va dirigida a quienes cuidan las Mitzvot, a personas estudiosas de la Torá y rectas que buscan elevarse, pero que al inventar prácticas adicionales terminan descuidando lo que Hashem les pidió, porque nadie puede con todo a la vez.";
        check(Judge.ideas(longer).size() >= 2 && String.join(" ", Judge.ideas(longer)).equals(longer), "una oración larga se revisa por partes: " + Judge.ideas(longer));

        String was = "El fuego purifica el metal y lo deja limpio. También el agua limpia las manos del sacerdote.", good = "Así como el fuego purifica el metal hasta dejarlo limpio, el agua limpia también las manos del sacerdote.";
        Judge j = new Judge(STAND_IN, null);
        check("".equals(j.fault(was, good, 0)), "lo dice todo con otras palabras: " + j.fault(was, good, 0));
        String lost = j.fault(was, "Así como el fuego purifica el metal hasta dejarlo limpio.", 0); check(lost.contains("le falta esta idea") && lost.contains("sacerdote"), "dice qué falta: " + lost);
        String more = j.fault(was, good + " Los comerciantes levantaron ahí un mercado enorme.", 0); check(more.contains("no está en el original") && more.contains("mercado"), "dice qué sobra: " + more);
        check(new Judge((t, q) -> { double[] y = new double[q.size()]; Arrays.fill(y, .9); y[y.length - 1] = .1; return y; }, null).fault(was, good, 0).contains("mensaje"), "cambia el mensaje");
        check(new Judge((t, q) -> null, null).fault(was, good, 0) == null, "sin juez no opina");
        check(j.read >= 3 && j.refused >= 2, "lleva la cuenta");

        // Placed in the page: accepted with other words, refused when something is missing, and with no judge the old careful way.
        String he = "האש מטהרת את המתכת ומנקה אותה היטב. גם המים מנקים את ידי הכהן בכל יום. וכך גם התורה מטהרת את לב האדם. לכן צריך ללמוד בכל יום.";
        for (int go = 0; go < 3; go++) {
            String[] page = {was + "\n\n" + "Por eso la Torá se compara con los dos, porque limpia el corazón de quien la estudia todos los días."}; List<AuthorVoice.Spot> s = AuthorVoice.spots(page);
            int n = AuthorVoice.place(page, s, "=== PÁRRAFO 1 ===\n" + (go == 1 ? "Así como el fuego purifica el metal hasta dejarlo limpio, y reluciente como debe ser." : good), "", go == 2 ? null : new Judge(STAND_IN, new String[]{he}));
            check(n == (go == 1 ? 0 : 1), "caso " + go + ": " + n + " " + s.get(0).fault); if (go == 1) check(s.get(0).fault.contains("sacerdote") && page[0].startsWith(was), "se queda como estaba");
        }
        // The Hebrew: the sentence left out, and where it goes.
        Judge.Ask last = (t, q) -> { double[] y = new double[q.size()]; Arrays.fill(y, .9); y[y.length - 1] = .1; return y; };
        List<Judge.Lost> l = new Judge(last, null).missing("# כותרת של השיעור הזה\n\n" + he, was); check(l.size() == 1 && l.get(0).idea.startsWith("לכן צריך") && l.get(0).at > .7, "la idea que falta en hebreo");
        check(new Judge((t, q) -> new double[q.size()], null).missing(he, was).isEmpty(), "si dice que falta todo, no se le cree");
        // The test a judge has to pass first.
        check(Judge.proves((x, q) -> { double[] y = new double[q.size()]; String now = x.substring(x.indexOf("VERSIÓN NUEVA:")); for (int k = 0; k < y.length; k++) y[k] = q.get(k).contains("Idea:") && q.get(k).contains("fuego") && !now.contains("fuego") || q.get(k).contains("mercado") ? .1 : .9; return y; }), "un buen juez pasa la prueba"); check(!Judge.proves((t, q) -> { double[] y = new double[q.size()]; Arrays.fill(y, .9); return y; }), "uno que siempre dice que sí, no");
        check(!Judge.provesHebrew((t, q) -> { double[] y = new double[q.size()]; Arrays.fill(y, .9); return y; }), "tampoco en hebreo");
        check(Judge.provesHebrew((t, q) -> { double[] y = new double[q.size()]; Arrays.fill(y, .9); if (!t.contains("Todo lo demás")) y[y.length - 1] = .1; return y; }), "y uno bueno sí");

        // A class: what was said against what was written. The stand-in says no only to what the test wants.
        String said = "Buenas noches a todos, apaguen los teléfonos. El fuego purifica el metal y lo deja limpio. También el agua limpia las manos del sacerdote. Y por eso la Torá se compara con los dos. Hay que estudiar todos los días sin falta.";
        String wrote = "## El fuego y el agua\nAsí como el fuego purifica el metal hasta dejarlo limpio, la Torá limpia a quien la estudia.\n!! Un comerciante de Damasco vendía ese metal en el mercado.";
        java.util.function.Function<String[], Judge.Ask> no = bad -> (x, q) -> { double[] y = new double[q.size()]; Arrays.fill(y, .9); for (int k = 0; k < y.length; k++) for (String w : bad) if (q.get(k).substring(q.get(k).indexOf('«')).contains(w)) y[k] = .1; return y; };
        List<Judge.Lost> out = new Judge(no.apply(new String[]{"sacerdote"}), null, true).missed(said, wrote);
        check(out.size() == 1 && out.get(0).idea.equals("También el agua limpia las manos del sacerdote.") && out.get(0).at > .3 && out.get(0).at < .7, "lo que se dijo y falta, y dónde va");
        List<String> made = new Judge(no.apply(new String[]{"Damasco"}), null, true).invented(said, wrote);
        check(made.size() == 1 && wrote.contains(made.get(0)), "lo inventado, copiado tal cual para marcar su párrafo: " + made);
        check(new Judge((x, q) -> null, null, true).missed(said, wrote) == null && new Judge((x, q) -> null, null, true).invented(said, wrote) == null, "si nadie contesta, no cuenta como revisado");
        check(new Judge((x, q) -> new double[q.size()], null, true).missed(said, wrote) == null, "si dice que falta todo, tampoco");
        check(new Judge((x, q) -> { check(q.size() == 2, "los títulos no se revisan " + q.size()); return new double[]{.9, .9}; }, null, true).invented(said, wrote).isEmpty(), "nada inventado");
        check(!Judge.provesSpoken((x, q) -> { double[] y = new double[q.size()]; Arrays.fill(y, .9); return y; }), "el que siempre dice que sí no pasa");
        check(Judge.provesSpoken((x, q) -> { double[] y = new double[q.size()]; Arrays.fill(y, .9); String w = x.substring(x.indexOf("REDACCIÓN:")); for (int k = 0; k < y.length; k++) { String f = q.get(k).substring(q.get(k).indexOf('«')); if (f.contains("distracciones") && !w.contains("distracciones") || f.contains("camellos")) y[k] = .1; } return y; }), "uno bueno sí");
        String[] seen = {""}; new Judge((x, q) -> { seen[0] = x; double[] y = new double[q.size()]; Arrays.fill(y, .9); return y; }, new String[]{said}, true).fault(was, good, 0);
        check(seen[0].contains("lo que se dijo en la clase") && !seen[0].contains("hebreo"), "el juez sabe que es una clase");

        // The three requests carry what they need.
        List<String> pages = Arrays.asList("# כותרת\n\nפסקה אחת", "פסקה שתיים");
        String t = BookWays.translate(pages, "לפני", "אחרי", "MI MANUAL", "תורה = Torá", "Yaakob", "", "Así termina.", true), d = BookWays.direct(pages, "", "", "PARES", "PASAJES", "", "", "", "", false), o = BookWays.outline(pages, "לפני", "", ""), f = BookWays.fromIdeas("1. PREGUNTA: …", 2, "", "PASAJES", "", "", "", "");
        for (String x : new String[]{t, d, o}) check(x.contains("=== PÁGINA 1 ===\n# כותרת") && x.contains("=== PÁGINA 2 ===\nפסקה שתיים") && x.contains("GLOSARIO:"), "las páginas y el glosario");
        check(t.contains("MI MANUAL") && t.contains("LO QUE VIENE ANTES EN ESTA CLASE") && t.contains("LO QUE SIGUE EN ESTA CLASE") && t.contains("instrucciones de sistema"), "traducir");
        check(d.contains("PARES") && d.contains("PASAJES") && !d.contains("LO QUE VIENE ANTES"), "directo"); check(f.contains("1. PREGUNTA") && !f.matches("(?s).*[\\u05D0-\\u05EA].*"), "por ideas se escribe sin ver el hebreo");
        for (String w : BookWays.ALL) check(!BookWays.name(w).isEmpty(), w);
        // A Pasuk quoted: only a judge that reads, and says no, counts.
        check(new Judge((x, q) -> new double[]{.9, .05}, null).quotes("בראשית ברא", "En el principio"), "la cita corresponde");
        check(!new Judge((x, q) -> new double[]{.1, .05}, null).quotes("בראשית ברא", "Subió Moshé al monte"), "la cita es de otro lugar");
        check(new Judge((x, q) -> new double[]{.1, .9}, null).quotes("בראשית ברא", "x") && new Judge((x, q) -> null, null).quotes("בראשית ברא", "x"), "si no se sabe, no se acusa");
        // A page nobody said: it stays only when it was read and says it.
        check(new Judge((x, q) -> { check(x.contains("שטן") && q.get(0).contains("Yom Kipur"), "la página y el párrafo"); return new double[]{.9}; }, null).says("שטן ביומא דכיפורי", "En Yom Kipur no acusa"), "la página lo dice");
        check(!new Judge((x, q) -> new double[]{.2}, null).says("א", "b") && new Judge((x, q) -> null, null).says("א", "b") == null, "no lo dice, o no se sabe");
        // The Pesukim found for a class: the ones it does not quote go; a judge that says no to nearly all is not reading.
        check(Arrays.equals(new Judge((x, q) -> { check(x.contains("Dodí shalaj") && q.size() == 2, "la clase y los pasajes"); return new double[]{.9, .1}; }, null, true).cites("Dodí shalaj yadó", Arrays.asList("דודי שלח ידו", "בראשית ברא")), new boolean[]{true, false}), "cuáles cita");
        check(new Judge((x, q) -> new double[]{.1, .1, .1, .9}, null, true).cites("clase", Arrays.asList("א", "ב", "ג", "ד")) == null && new Judge((x, q) -> null, null, true).cites("clase", Arrays.asList("א")) == null, "si no se sabe, se quedan");
        System.out.println("JudgeChecks: OK");
    }
}
