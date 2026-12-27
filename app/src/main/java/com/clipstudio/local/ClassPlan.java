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

    String about = ""; final List<List<Theme>> sections = new ArrayList<>(); private final Map<Integer, Idea> all = new LinkedHashMap<>(); private final int[] said;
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
                + "Todavía no redactes. Haz el PLAN DEL CAPÍTULO: en qué orden las necesita alguien que no oyó la clase.\n"
                + "- Primero entiende a dónde va la clase completa y dilo en una sola oración: de qué trata y qué enseña.\n"
                + "- El capítulo empieza por lo que presenta ese tema. Nunca por un ejemplo, una anécdota o una comparación que el lector todavía no puede entender.\n"
                + "- Cada ejemplo, relato o comparación va junto a la idea que explica, cuando el lector ya la conoce. La respuesta va con su pregunta, y la prueba con lo que prueba.\n"
                + "- Las líneas de un mismo relato van juntas y en su orden. No partas una comparación en dos lugares.\n"
                + "- Si el orden del Rab ya se entiende, respétalo: cambia de lugar solo lo que haga falta.\n"
                + "- Lo que concluye, lo que resume el trabajo de la persona y la bendición final van al final.\n"
                + "- Cada número va UNA sola vez y no puede faltar ninguno. No agregues ideas.\n"
                + "RESPUESTA, sin nada más y con esta forma exacta. Son " + n + (n == 1 ? " parte" : " partes de tamaño parecido") + ", y cada parte lleva de uno a tres temas:\n"
                + "TEMA: de qué trata toda la clase, en una oración\n=== PARTE 1 ===\n## subtítulo breve y concreto\nENLACE: cómo se une con lo anterior, en una oración (en el primero, cómo se presenta el tema)\nIDEAS: 3, 1, 4-6\n"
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
            if (s.startsWith("TEMA:") && at < 0) { p.about = s.substring(5).trim(); continue; }
            if (at < 0) continue;
            if (s.startsWith("#")) { now = new Theme(s.replaceFirst("^#+\\s*", "").trim()); p.sections.get(at).add(now); continue; }
            if (now == null) continue;
            if (s.startsWith("ENLACE:")) now.link = s.substring(7).trim();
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
    /** What whoever writes the section gets. */
    String forSection(int section, String examples) {
        StringBuilder b = new StringBuilder("\nTEMA DE TODA LA CLASE: " + about + "\n\nESCRIBE A PARTIR DE ESTAS IDEAS, en este orden y con estos subtítulos. Son lo único que tienes: donde se te pida ser fiel a la transcripción, es a estas líneas. Escríbelas todas, donde cada una nace de la anterior. "
                + "No es una lista: no pongas los números ni las palabras PREGUNTA, RESPUESTA, ENLACE, etc. Si una línea no alcanza para saber algo, no lo completes tú. Una línea que termina con (DUDA) va en un párrafo que empieza con !!.\n");
        for (Theme t : sections.get(section)) { b.append("\n## ").append(t.name).append('\n'); if (!t.link.isEmpty()) b.append("ENLACE: ").append(t.link).append('\n'); for (int id : t.ids) b.append(id).append(". ").append(all.get(id).text).append('\n'); }
        if (section > 0) b.append("\nYA QUEDÓ ESCRITO ANTES (el lector ya lo sabe: no lo repitas ni lo vuelvas a presentar):\n").append(names(0, section));
        if (section + 1 < sections.size()) b.append("\nVIENE DESPUÉS (no lo adelantes):\n").append(names(section + 1, sections.size()));
        if (examples != null && !examples.isEmpty()) b.append("\nASÍ PASA EL AUTOR DE LO HABLADO A LO ESCRITO (aprende el modo; de aquí no tomes ninguna idea, relato ni fuente):\n").append(examples).append('\n');
        return b.toString();
    }
    private String names(int a, int z) { StringBuilder b = new StringBuilder(); for (int i = a; i < z; i++) for (Theme t : sections.get(i)) { String first = all.get(t.ids.get(0)).text; b.append("- ").append(t.name).append(": ").append(first.length() > 160 ? first.substring(0, 160) + "…" : first).append('\n'); } return b.toString(); }

    /** How it is asked to be written when there is a plan. */
    String how(int section) {
        int w = words(section); boolean last = section + 1 == sections.size();
        return (section == 0 ? "Empieza con el primer subtítulo. El primer párrafo le dice a quien no oyó la clase de qué trata y a dónde va (el TEMA), y de ahí nace la primera idea: no empieces por un ejemplo, y no anuncies una pregunta o una discusión sin decir cuál es. " : "No pongas introducción: continúa el capítulo con el primer subtítulo. ")
                + "Usa los subtítulos del plan y ninguno más. Cada idea grande tiene su propio párrafo: no aprietes dos o tres en uno. Antes de un ejemplo o un relato, que se entienda qué va a mostrar, y al terminar, que quede unido a la idea. "
                + "Lo hablado de estas ideas fueron unas " + w + " palabras; escrito queda entre " + least(w) + " y " + w + ". Si quedan muchas menos, apretaste las ideas; si te pasas, estás repitiendo o rellenando. No rellenes: ni frases que solo anuncian, ni moralejas que no estén. "
                + (last ? "Aquí termina el capítulo: cierra con lo que concluye el Rab, sin agregarle nada. " : "No cierres el capítulo ni pongas conclusión: sigue otra sección. ");
    }
    static int least(int words) { return Math.round(words * .8f); }
    /** Ideas squeezed: a section of "0456" came out in less than half of what was said. */
    static boolean squeezed(int said, String written) { return said >= 250 && ClassWays.words(written) < said * .62; }
    static String fuller(int section, String written, int said) {
        return "\n\nYA LO ESCRIBISTE UNA VEZ Y QUEDÓ EN " + ClassWays.words(written) + " PALABRAS: apretaste las ideas. Escríbelo otra vez completo, entre " + least(said) + " y " + said + " palabras, dándole a cada idea su lugar, su porqué y todos los detalles que trae su línea. No agregues nada que no esté en las ideas ni repitas.\n";
    }
    /** One line for the diagnosis: whether the order changed. */
    String note() { int moved = 0, last = 0; for (int i = 0; i < sections.size(); i++) for (Idea x : of(i)) { if (x.id < last) moved++; last = Math.max(last, x.id); } int t = 0; for (List<Theme> s : sections) t += s.size(); return all.size() + " ideas en " + t + " temas, " + moved + " cambiadas de lugar" + (back > 0 ? ", " + back + " que faltaban en el plan" : ""); }
}
