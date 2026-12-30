package com.clipstudio.local;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The plan of the chapter, before writing it. Written by stretches of time, a class began with whatever the Rab said first (an
 * aeroplane, with nobody told what the class was about) and squeezed two or three ideas in each paragraph. The version he took as
 * the model did the opposite: first the theme, then each idea where the reader is ready for it, and the examples next to what they
 * explain. So the ideas of the whole class ({@link ClassWays#outline}) are put in the order of a chapter, and each section is
 * written from its own. No idea may be lost: one the plan forgets goes back beside the one it was said with. Plain Java.
 */
final class ClassPlan {
    /** One idea of the class: its number, the stretch where it was said, and what it says. */
    static final class Idea { final int id, part; final String text; Idea(int id, int part, String text) { this.id = id; this.part = part; this.text = text; } }
    /** One theme: its subtitle, how it is joined to what comes before, and its ideas in order. */
    static final class Theme { final String name; String link = ""; final List<Integer> ids = new ArrayList<>(); Theme(String name) { this.name = name; } }

    /** The question that moves the chapter, what it opens with, what is not told ahead and how it ends. */
    /** How a chapter opens, step by step, with the opening he chose himself (27-12-2026). When the second trial began with the Bet Hamikdash: "me perdió". */
    static final String OPENING = "CÓMO ABRE EL CAPÍTULO (es lo que decide si alguien sigue leyendo). El primer párrafo da estos pasos, en este orden:\n"
            + "1. Algo que todos hemos vivido o sentido, dicho en \"nosotros\", sin nombrar todavía ningún Pasuk, libro, época, mes, fecha ni personaje.\n"
            + "2. Lo que nos decimos en ese momento para quedarnos tranquilos.\n"
            + "3. El giro: detrás de eso, tan común, hay algo mucho más grande y más antiguo.\n"
            + "4. La pregunta que mueve el capítulo, con todas sus letras. Lo vivido y la pregunta son LA MISMA COSA, vista primero en nosotros y luego en grande: en el ejemplo, esperar a que llegue la inspiración ya es esperar a que Hashem empiece, y por eso la pregunta es quién empieza. El giro la prepara, para que no caiga de golpe. Corta y sencilla: una sola oración, sin \"Si...\" por delante ni \"sin...\" por detrás. El giro ya dice de qué se trata, no solo que hay \"algo más profundo\". Si lo vivido habla de una cosa y la pregunta de otra, cambia lo vivido.\n"
            + "Este es el inicio que el autor eligió para otra clase. Aprende los pasos y el tono. No copies sus frases ni empieces igual (nada de \"Hay momentos en la vida\"):\n"
            + "\"Hay momentos en la vida en que sabemos perfectamente lo que deberíamos hacer, pero nos quedamos inmóviles esperando a que algo dentro de nosotros cambie primero. Nos decimos que cuando llegue la inspiración, cuando sintamos ese impulso genuino en el pecho, entonces daremos el paso con alegría y entrega. "
            + "Sin embargo, esa espera cómoda esconde una discusión antigua y profunda entre nosotros y el Creador, una disputa que atraviesa toda nuestra historia y que hoy sigue tan viva como el primer día: ¿quién tiene que empezar primero, Hashem o el pueblo de Israel?\"\n";
    String phrase = "", about = "", opens = "", keeps = "", closes = ""; final List<List<Theme>> sections = new ArrayList<>(); private final Map<Integer, Idea> all = new LinkedHashMap<>(); private final int[] said;
    /** Ideas the plan forgot and were put back. */
    int back;
    private ClassPlan(int[] said) { this.said = said; }

    private static final Pattern NUMBER = Pattern.compile("^\\W{0,4}(\\d{1,3})\\W{0,3}[.):]\\s*(.+)$");
    /** The list as it came, each idea with its number; what the judge added gets the next ones. Null when the numbers repeat. */
    static List<Idea> ideas(String[] parts) {
        List<Object[]> raw = new ArrayList<>(); Set<Integer> seen = new HashSet<>(); int top = 0;
        for (int p = 0; p < parts.length; p++) {
            boolean more = false;
            for (String l : parts[p].split("\n")) {
                String s = l.trim(); if (s.isEmpty()) continue;
                if (s.startsWith("TAMBIÉN SE DIJO AQUÍ")) { more = true; continue; }
                Matcher m = NUMBER.matcher(s);
                if (more) raw.add(new Object[]{0, p, "SE DIJO (toma la idea, no las palabras): " + s.replaceFirst("^-\\s*", "")});
                else if (m.matches()) { int id = Integer.parseInt(m.group(1)); if (!seen.add(id)) return null; top = Math.max(top, id); raw.add(new Object[]{id, p, m.group(2).trim()}); }
                else if (!raw.isEmpty() && (int) raw.get(raw.size() - 1)[1] == p) raw.get(raw.size() - 1)[2] += " " + s;
                else raw.add(new Object[]{0, p, s});
            }
        }
        List<Idea> out = new ArrayList<>(); for (Object[] r : raw) out.add(new Idea((int) r[0] > 0 ? (int) r[0] : ++top, (int) r[1], (String) r[2])); return out;
    }

    static String ask(String[] parts, String title) {
        List<Idea> all = ideas(parts); if (all == null || all.size() < 4) return null; int n = parts.length;
        StringBuilder b = new StringBuilder("Eres el editor de un libro de Torá. Estas son TODAS las ideas de una clase, numeradas en el orden en que se dijeron. Hablando, el orden es el de quien habla: a veces empieza por un ejemplo sin decir de qué va a tratar, deja una pregunta abierta o vuelve atrás. "
                + "Todavía no redactes. Haz el PLAN DEL CAPÍTULO: encuentra su HILO, para que un escritor lo cuente y quien no oyó la clase no pueda soltarlo. ¿Qué le daría curiosidad? ¿Qué necesita saber antes de cada cosa? ¿Qué conviene que descubra solo más adelante?\n"
                + "- El capítulo abre con algo que el lector ya vivió y reconoce (una frase que todos decimos, una situación de todos los días, una dificultad), sacado de lo que enseña la clase, y de ahí nace la pregunta que lo mueve. No abre con datos, fechas ni nombres. Sin la respuesta. Nunca con un ejemplo que todavía no se puede entender, ni contando la conclusión.\n"
                + "- Cada tema deja una duda, y el siguiente nace de ella.\n"
                + "- Cada ejemplo, relato o comparación va junto a la idea que explica, cuando el lector ya la conoce. La respuesta va con su pregunta, y la prueba con lo que prueba.\n"
                + "- Las líneas de un mismo relato van juntas y en su orden. No partas una comparación en dos lugares.\n"
                + "- Si el orden del Rab ya se entiende, respétalo: cambia de lugar solo lo que haga falta.\n"
                + "- Si una comparación del Rab responde la duda más grande, puede guardarse para el final: primero la duda, después la comparación que la resuelve.\n"
                + "- Lo que concluye, lo que resume el trabajo de la persona y la bendición final van al final.\n"
                + "- Cada número va UNA sola vez y no puede faltar ninguno. No agregues ideas.\n"
                + "RESPUESTA, sin nada más y con esta forma exacta. Son " + n + (n == 1 ? " parte" : " partes de tamaño parecido") + ", y cada parte lleva de uno a tres temas:\n"
                + "ABRE: qué cosa que todos hemos vivido o sentido lleva a esa pregunta, y qué nos decimos entonces. Sin Pesukim, libros, épocas, meses ni nombres\nPREGUNTA: la pregunta que mueve todo el capítulo, sin la respuesta. Primero mira qué es lo que de verdad responde esta clase, y pregunta eso. Una sola pregunta, corta, con palabras de todos los días, que sea lo mismo que se vive en la situación con la que abre, visto más a fondo. Que solo sirva para esta clase: si le quedaría a otra (\"¿cómo acercarnos a lo espiritual?\", \"¿cómo prepararse de verdad?\"), busca otra\nFRASE: la frase más fuerte o más sorprendente del Rab, casi con sus palabras, y dónde va\nSE GUARDA: lo que el lector descubre más adelante y no se le adelanta\nCIERRA: cómo el final vuelve a la pregunta, con lo que dijo el Rab\n=== PARTE 1 ===\n## subtítulo breve que dé curiosidad, sin contar la respuesta\nDUDA: qué trae el lector en la cabeza al llegar aquí, en una oración\nIDEAS: 3, 1, 4-6\n"
                + (n > 1 ? "=== PARTE 2 ===\n...\n" : "") + (title == null || title.trim().isEmpty() ? "" : "\nTÍTULO DE LA CLASE: " + title.trim() + "\n") + "\nIDEAS DE LA CLASE:\n");
        for (Idea i : all) b.append(i.id).append(". ").append(i.text).append('\n');
        return b.toString();
    }

    /** The plan in that answer, or null when it can't be used. {@code said}: how many words were spoken in each stretch. */
    static ClassPlan read(String answer, String[] parts, int[] said) {
        List<Idea> all = ideas(parts); if (answer == null || all == null) return null; int n = parts.length;
        ClassPlan p = new ClassPlan(said); for (Idea i : all) p.all.put(i.id, i); for (int i = 0; i < n; i++) p.sections.add(new ArrayList<>());
        Set<Integer> placed = new HashSet<>(); int at = -1; Theme now = null;
        for (String l : answer.split("\n")) {
            String s = l.replace("*", "").trim(); if (s.isEmpty()) continue; Matcher m = Pattern.compile("^\\W*PARTE\\s+(\\d+)\\W*$").matcher(s);
            if (m.matches()) { at = Integer.parseInt(m.group(1)) - 1; now = null; if (at < 0 || at >= n) return null; continue; }
            if (at < 0) { if (s.startsWith("PREGUNTA:")) p.about = s.substring(9).trim(); else if (s.startsWith("ABRE:")) p.opens = s.substring(5).trim(); else if (s.startsWith("SE GUARDA:")) p.keeps = s.substring(10).trim(); else if (s.startsWith("FRASE:")) p.phrase = s.substring(6).trim(); else if (s.startsWith("CIERRA:")) p.closes = s.substring(7).trim(); }
            if (at < 0) continue;
            if (s.startsWith("#")) { now = new Theme(s.replaceFirst("^#+\\s*", "").trim()); p.sections.get(at).add(now); continue; }
            if (now == null) continue;
            if (s.startsWith("DUDA:")) now.link = s.substring(5).trim();
            else if (s.startsWith("IDEAS:")) { Matcher k = Pattern.compile("(\\d{1,3})(?:\\s*[-–]\\s*(\\d{1,3}))?").matcher(s); while (k.find()) { int a = Integer.parseInt(k.group(1)), z = k.group(2) == null ? a : Integer.parseInt(k.group(2)); for (int i = a; i <= z; i++) if (p.all.containsKey(i) && placed.add(i)) now.ids.add(i); } }
        }
        if (p.about.length() < 15 || all.size() - placed.size() > Math.max(1, all.size() / 5)) return null;
        Idea before = null;
        for (Idea i : all) {
            if (!placed.contains(i.id)) {
                Theme home = null; int where = 0;
                for (List<Theme> x : p.sections) for (Theme t : x) { int k = before == null ? -1 : t.ids.indexOf(before.id); if (k >= 0) { home = t; where = k + 1; } }
                if (home == null) for (List<Theme> x : p.sections) for (Theme t : x) if (home == null && !t.ids.isEmpty()) home = t;
                if (home == null) return null; home.ids.add(where, i.id); placed.add(i.id); p.back++;
            }
            before = i;
        }
        double total = 0, most = 0; for (int i = 0; i < n; i++) { p.sections.get(i).removeIf(t -> t.ids.isEmpty()); if (p.sections.get(i).isEmpty()) return null; double w = p.words(i); total += w; most = Math.max(most, w); }
        return n > 1 && most > total / n * 2.6 ? null : p;
    }

    private List<Idea> of(int section) { List<Idea> out = new ArrayList<>(); for (Theme t : sections.get(section)) for (int id : t.ids) out.add(all.get(id)); return out; }
    /** The stretches of the class where the ideas of this section were said. */
    TreeSet<Integer> from(int section) { TreeSet<Integer> out = new TreeSet<>(); for (Idea i : of(section)) out.add(i.part); return out; }
    /** About how many of the words that were spoken are these ideas. */
    int words(int section) {
        double[] size = new double[said.length]; for (Idea i : all.values()) size[i.part] += i.text.length();
        double w = 0; for (Idea i : of(section)) w += said[i.part] * i.text.length() / Math.max(1, size[i.part]); return (int) Math.round(w);
    }
    /** What this section has to say, for whoever looks for what is missing: the ideas without their labels. */
    String said(int section) {
        StringBuilder b = new StringBuilder();
        for (Idea i : of(section)) { String t = i.text.replaceFirst("^SE DIJO \\([^)]*\\): ", "").replaceFirst("^\\p{Lu}{4,}[^:]{0,60}:\\s*", "").replace("(DUDA)", "").replaceAll("[«»]", "").trim(); b.append(t).append(t.matches(".*[.!?…][\"”)]?$") ? "\n" : ".\n"); }
        return b.toString().trim();
    }
    /**
     * What whoever writes the section gets: the thread, its ideas, and what was said, as it was said. Written only from the ideas it
     * was a report ("demasiado directo, sin darle vida ni narrativa"): what makes a story alive is in the way the Rab told it.
     */
    String forSection(int section, String heard) {
        boolean first = section == 0, last = section + 1 == sections.size(); StringBuilder b = new StringBuilder("\nEL HILO DEL CAPÍTULO (síguelo, no lo copies ni lo menciones)\nLa pregunta que lo mueve: ").append(about).append('\n');
        if (first && !opens.isEmpty()) b.append("Abre con: ").append(opens).append('\n'); if (first) b.append('\n').append(OPENING); if (!phrase.isEmpty()) b.append("\nLa frase más fuerte del Rab, que no se pierde ni se suaviza (solo donde toca, una vez en el capítulo): ").append(phrase).append('\n');
        if (!last && !keeps.isEmpty()) b.append("No lo adelantes todavía: ").append(keeps).append('\n');
        if (last && !closes.isEmpty()) b.append("Cierra así: ").append(closes).append('\n');
        b.append("\nLO QUE SE CUENTA AQUÍ: estos subtítulos y estas ideas, en este orden. Que no falte ninguna. No pongas los números ni las palabras PREGUNTA, RELATO, DUDA, etc.\n");
        for (Theme t : sections.get(section)) { b.append("\n## ").append(t.name).append('\n'); if (!t.link.isEmpty()) b.append("DUDA que trae el lector: ").append(t.link).append('\n'); for (int id : t.ids) b.append(id).append(". ").append(all.get(id).text).append('\n'); }
        if (!first) b.append("\nYA SE CONTÓ ANTES (el lector ya lo sabe: no lo repitas ni lo vuelvas a presentar):\n").append(names(0, section));
        if (!last) b.append("\nSE CUENTA DESPUÉS (no lo adelantes):\n").append(names(section + 1, sections.size()));
        return b.append("\nASÍ LO DIJO EL RAB (transcripción de esa parte de la clase). De aquí toma los detalles, las comparaciones, el humor y las frases vivas de esas ideas. Lo que aquí se diga y no esté en las ideas de arriba va en otra sección: no lo cuentes.\n").append(heard).append('\n').toString();
    }
    private String names(int a, int z) { StringBuilder b = new StringBuilder(); for (int i = a; i < z; i++) for (Theme t : sections.get(i)) { String first = all.get(t.ids.get(0)).text; b.append("- ").append(t.name).append(": ").append(first.length() > 160 ? first.substring(0, 160) + "…" : first).append('\n'); } return b.toString(); }

    /** What is asked of this section, last of all. */
    String how(int section) {
        int w = words(section); boolean last = section + 1 == sections.size();
        return "\nEscribe ahora la parte " + (section + 1) + " de " + sections.size() + " del capítulo. "
                + (section == 0 ? "Empieza directamente con el primer párrafo, sin subtítulo, con los cuatro pasos de CÓMO ABRE EL CAPÍTULO. Los Pesukim, las épocas y los nombres empiezan en el segundo párrafo. El primer subtítulo va donde empieza el primer tema después de esa entrada. " : "Empieza con su primer subtítulo y sigue la misma voz: el capítulo ya va empezado. ")
                + (last ? "Aquí termina: el final vuelve a la pregunta del principio, que ahora se entiende de otra manera, con lo que dijo el Rab. " : "No cierres el capítulo ni saques la conclusión: termina donde nace la duda que lleva a lo que sigue. ")
                + "LARGO: el Rab usó unas " + w + " palabras para esto. Tu texto tiene entre " + least(w) + " y " + most(w) + ": con cuerpo, no apretado. Si te queda más corto es que resumiste. Si te pasas, estás repitiendo. Solo el texto.";
    }
    static int least(int words) { return Math.round(words * .9f); }
    /** He wants body: the sample he chose had a third more words than what was said. */
    static int most(int words) { return Math.round(words * 1.3f); }
    /** Ideas squeezed: a section of "0456" came out in less than half of what was said. */
    static boolean squeezed(int said, String written) { return said >= 250 && ClassWays.words(written) < said * .75; }
    static String fuller(String written, int said) {
        return "\n\nYA LO ESCRIBISTE UNA VEZ Y QUEDÓ EN " + ClassWays.words(written) + " PALABRAS: resumiste. Escríbelo otra vez completo, entre " + least(said) + " y " + most(said) + " palabras, con todos los momentos de cada relato y cada idea con su preparación y su porqué, con lo que dijo el Rab y sin repetir.";
    }
    /** So much longer than what was said that it is not body any more: it repeats. */
    static boolean dressed(int said, String written) { return said >= 250 && ClassWays.words(written) > said * 1.5; }
    /** Pesukim left in phonetics: they go in Spanish. Where the Hebrew words themselves are explained (initials, a play on words) they stay. */
    static List<String> phonetic(String written) {
        List<String> out = new ArrayList<>(); Matcher m = Pattern.compile("\\*([^*\\n]{12,})\\*").matcher(written);
        while (m.find()) if (ClassWays.words(m.group(1)) >= 3) {
            String near = written.substring(Math.max(0, m.start() - 160), Math.min(written.length(), m.end() + 160)).toLowerCase(Locale.ROOT);
            if (!near.matches("(?s).*(hebreo|inicial|letras|juego de palabras|literalmente|no significa|se lee|leerse).*")) out.add(m.group(1).trim());
        }
        return out;
    }
    /** Once more over what is written: what was made up goes, the Pesukim in phonetics go to Spanish. The voice and the body stay. */
    static String trim(String written, int said, List<String> madeUp, String heard) {
        StringBuilder b = new StringBuilder("Este es un fragmento de un libro de Torá, escrito a partir de lo que dijo un Rab en una clase. Su voz y su ambiente están bien y no se tocan. Corrige solo lo que se indica aquí.\n");
        if (!madeUp.isEmpty()) { b.append("\nESTAS FRASES AGREGAN UNA ENSEÑANZA O UN HECHO QUE ÉL NO DIJO. Quítalas, o déjalas en lo que sí dijo, y que el párrafo siga bien unido:\n"); for (String m : madeUp) b.append("- ").append(m).append('\n'); }
        if (dressed(said, written)) b.append("\nTiene ").append(ClassWays.words(written)).append(" palabras y debe quedar en unas ").append(most(said)).append(": quita lo que se dice dos veces con otras palabras.\n");
        List<String> he = phonetic(written); if (!he.isEmpty()) { b.append("\nESTOS PESUKIM VAN SOLO EN ESPAÑOL. Quita la fonética y deja la traducción, bien unida a la oración. Entre comillas va solo un Pasuk o una frase citada completa, nunca una palabra suelta ni cada cosa de una lista:\n"); for (String h : he) b.append("- ").append(h).append('\n'); }
        return b.append("\nNo quites NINGUNA idea, pregunta, ejemplo, relato, detalle ni fuente que él sí haya dicho. No resumas los relatos, no agregues nada, no cambies los Pesukim ni los subtítulos. Los párrafos que empiezan con !! se quedan. Los párrafos que ya están bien, déjalos iguales. Responde solo con el texto completo.\n\nLO QUE DIJO EL RAB:\n").append(heard).append("\n\nTEXTO:\n").append(written).toString();
    }
    /** One line for the diagnosis: whether the order changed. */
    String note() { int moved = 0, last = 0; for (int i = 0; i < sections.size(); i++) for (Idea x : of(i)) { if (x.id < last) moved++; last = Math.max(last, x.id); } int t = 0; for (List<Theme> s : sections) t += s.size(); return all.size() + " ideas en " + t + " temas, " + moved + " cambiadas de lugar" + (back > 0 ? ", " + back + " que faltaban en el plan" : ""); }
}
