package com.clipstudio.local;

import java.util.*;

/** Where two hearings of a class disagree in something that matters, and how what was settled goes in; and which names each class is told. */
public final class TwoEarsChecks {
    private static void ok(boolean v, String what) { if (!v) throw new AssertionError(what); }
    private static List<Seam.Said> l(Object... x) { List<Seam.Said> o = new ArrayList<>(); for (int i = 0; i < x.length; i += 2) o.add(new Seam.Said(((Number) x[i]).doubleValue(), (String) x[i + 1])); return o; }

    public static void main(String[] args) throws Exception {
        List<Seam.Said> ours = l(0, "Entonces dijo Rabí Akiva que todo lo que hace Hashem es para bien.", 7, "Y estuvo cuarenta años con el rebaño de Kalbasa boa, no, y después se fue a estudiar.",
                15, "La Guemará en la página 57 dice que tuvo veinticuatro mil alumnos.", 23, "Y no se respetaban uno al otro.");
        String other = "bueno entonces dijo Rabí Akibá que todo lo que hace Hashem es para bien y estuvo cuarenta años con el rebaño de Kalba Sabúa y después se fue a estudiar la Guemará en la página 62 dice que tuvo veinticuatro mil alumnos cada uno más grande que el otro y no se respetaban uno al otro gracias";
        List<TwoEars.Word> w = TwoEars.words(ours, 30);
        List<TwoEars.Spot> s = TwoEars.differ(w, other);
        ok(s != null && s.size() == 3, "tres lugares: " + (s == null ? "nada" : s.size()));
        ok(s.get(0).theirs.equals("Kalba Sabúa") && s.get(0).name && s.get(0).from > 7 && s.get(0).from < 15, "el nombre: " + s.get(0).ours + "/" + s.get(0).theirs);
        ok(s.get(1).ours.equals("57") && s.get(1).theirs.equals("62"), "el número");
        ok(s.get(2).ours.isEmpty() && s.get(2).theirs.startsWith("cada uno"), "lo que solo oyó uno: " + s.get(2).theirs);
        // Third hearing: the other ear's name, ours for the number (asked with the two swapped), and the sentence that was missing.
        ok(TwoEars.settle(s.get(0), "B", false) && TwoEars.settle(s.get(1), "B", true) && TwoEars.settle(s.get(2), "= cada uno más grande que el otro", false), "respuestas");
        String[] now = TwoEars.apply(w, s, ours.size());
        ok(now[0].equals(ours.get(0).text) && now[3].equals(ours.get(3).text), "lo que no cambia queda igual");
        ok(now[1].equals("Y estuvo cuarenta años con el rebaño de Kalba Sabúa, y después se fue a estudiar."), now[1]);
        ok(now[2].equals("La Guemará en la página 57 dice que tuvo veinticuatro mil alumnos. cada uno más grande que el otro"), now[2]);
        // What nobody can tell stays a doubt, and something that looks like neither is not believed.
        TwoEars.Spot d = TwoEars.differ(w, other).get(0);
        ok(!TwoEars.settle(d, "?", false) && !TwoEars.settle(d, "= los comerciantes de la ciudad vecina", false) && d.now == null, "duda");
        ok(TwoEars.settle(d, "= Kalba Sabua", false) && d.now.startsWith("Kalba"), "casi igual");
        // Accents, filler words and other spellings are not worth listening to again; a "no" is.
        List<TwoEars.Word> x = TwoEars.words(l(0, "Bueno, entonces Yaakov Avinu fue adonde estaba su hermano, ¿no?, y le mandó regalos muy grandes a Esav."), 12);
        ok(TwoEars.differ(x, "Entonces Yaakob Abinu fue a donde estaba su hermano y le mandó regalos muy grandes a Esav").isEmpty(), "sin importancia");
        ok(TwoEars.differ(TwoEars.words(l(0, "Porque el hombre que sí estudia Torá sabe responder siempre bien."), 8), "porque el hombre que no estudia Torá sabe responder siempre bien").size() == 1, "un no");
        ok(TwoEars.differ(x, "Este audio es de otra cosa que no tiene nada que ver con lo anterior") == null, "otro audio");

        // Eighty made-up classes, each ear mishearing one word in 25 on its own. The third hearing answers what was said.
        int wrong = 0, left = 0, asked = 0, total = 0, broken = 0;
        String[] syl = "ba be bi bo bu ka ke ki ko ku da de di do du la le li lo lu ma me mi mo mu na ne ni no nu pa pe pi po pu ra re ri ro ru sa se si so su ta te ti to tu".split(" ");
        for (int c = 0; c < 80; c++) {
            Random r = new Random(c); int n = 700; String[] said = new String[n];
            for (int i = 0; i < n; i++) { Random v = new Random((long) Math.pow(2500, r.nextDouble())); StringBuilder b = new StringBuilder(); for (int k = 0; k < 3 + v.nextInt(2); k++) b.append(syl[v.nextInt(syl.length)]); said[i] = b.toString(); }
            List<Seam.Said> one = new ArrayList<>(); StringBuilder line = new StringBuilder(), two = new StringBuilder(); double start = 0; String[] first = new String[n];
            for (int i = 0; i < n; i++) {
                first[i] = r.nextInt(25) == 0 ? "xx" + r.nextInt(900) + "xx" : said[i]; line.append(first[i]).append(' ');
                two.append(r.nextInt(25) == 0 ? "zz" + r.nextInt(900) + "zz" : said[i]).append(' ');
                if (i % 12 == 11 || i == n - 1) { one.add(new Seam.Said(start, line.toString().trim() + ".")); line.setLength(0); start += 5; }
            }
            List<TwoEars.Word> a = TwoEars.words(one, start); List<TwoEars.Spot> spots = TwoEars.differ(a, two.toString());
            for (TwoEars.Spot q : spots) { asked++; TwoEars.settle(q, "= " + String.join(" ", Arrays.copyOfRange(said, q.i, q.i2)), false); if (q.now == null && !q.ours.replace(".", "").equals(String.join(" ", Arrays.copyOfRange(said, q.i, q.i2)))) left++; }
            String[] fin = String.join(" ", TwoEars.apply(a, spots, one.size())).replace(".", "").split(" ");
            total += n; for (int i = 0; i < n; i++) if (!first[i].equals(said[i])) wrong++;
            if (fin.length != n) { broken++; continue; } for (int i = 0; i < n; i++) if (!fin[i].equals(said[i]) && first[i].equals(said[i])) broken++;
        }
        System.out.println("TwoEarsChecks: bien · " + wrong + " palabras mal oídas de " + total + "; lugares que se vuelven a oír " + asked + ", sin resolver " + left + ", estropeadas " + broken);
        ok(left < wrong * .06 && broken == 0, "simulación");

        // The names each class is told.
        String file = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/assets/nombres_clases.txt")), "UTF-8");
        List<String> elul = ClassNames.pick(file, "ELUL - YO PARA MI QUERIDO", "", Arrays.asList("Rab Shaul"), 100);
        ok(elul.size() > 80 && elul.size() <= 100 && elul.get(0).equals("Rab Shaul") && elul.contains("Selijot") && elul.contains("Yalkut Shimoní") && !elul.contains("Hamán"), "nombres de Elul");
        List<String> koraj = ClassNames.pick(file, "Clase 14", "y entonces Koraj dijo a Moshé, Datán y Abiram no subieron, y vino Pinjas y los espías", Collections.emptyList(), 100);
        ok(koraj.contains("On ben Pélet") && koraj.contains("Tzelofjad") && !koraj.contains("Etrog"), "nombres por lo que se oyó");
        ok(!ClassNames.pick(file, "Clase 3", "", Collections.emptyList(), 100).contains("Selijot"), "sin tema, solo los de siempre");
    }
}
