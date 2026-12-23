package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** A class heard in parts: at the borders nothing is lost and nothing is said twice; a stretch nobody wrote is found. */
public final class SeamChecks {
    private static void ok(boolean v, String what) { if (!v) throw new AssertionError(what); }
    private static List<Seam.Said> l(Object... x) { List<Seam.Said> o = new ArrayList<>(); for (int i = 0; i < x.length; i += 2) o.add(new Seam.Said(((Number) x[i]).doubleValue(), (String) x[i + 1])); return o; }
    private static String text(List<Seam.Said> s) { StringBuilder b = new StringBuilder(); for (Seam.Said x : s) b.append(b.length() == 0 ? "" : " ").append(x.text); return b.toString(); }
    private static List<Seam.Said> join(List<Seam.Said> p, List<Seam.Said> q) { return Seam.join(p, q, 300, 15, Seam.Said::new); }

    public static void main(String[] args) {
        // The sentence at the border has another minute in each part: before, both left it out.
        String all = "Dijo Rashí que el hombre sabio escucha primero. Y por eso Moshé Rabenu esperó siete días completos. Después de eso subió al monte Sinai.";
        List<Seam.Said> r = join(l(288, "Dijo Rashí que el hombre sabio escucha primero.", 301, "Y por eso Moshé Rabenu esperó siete días completos."),
                l(290, "que el hombre sabio escucha primero.", 298, "Y por eso Moshé Rabenu esperó siete días completos.", 306, "Después de eso subió al monte Sinai."));
        ok(text(r).equals(all), "frase en la orilla: " + text(r));
        // A long sentence: the first part has only its beginning, the second only its end.
        r = join(l(280, "Había una vez un rey que tenía tres hijos y a cada uno le dio un campo para que lo trabajara y"),
                l(285, "un rey que tenía tres hijos y a cada uno le dio un campo para que lo trabajara y lo cuidara todos los días.", 320, "El mayor no hizo nada."));
        ok(text(r).equals("Había una vez un rey que tenía tres hijos y a cada uno le dio un campo para que lo trabajara y lo cuidara todos los días. El mayor no hizo nada."), "frase larga: " + text(r));
        // One of the two skipped a sentence: it stays.
        r = join(l(285, "Primero hay que entender la pregunta del Midrash.", 292, "Esta frase la oyó solamente la primera.", 303, "Contesta el Maharal de Praga que son dos cosas."),
                l(286, "Primero hay que entender la pregunta del Midrash.", 303, "Contesta el Maharal de Praga que son dos cosas.", 311, "La primera es el tiempo."));
        ok(text(r).contains("solamente la primera") && text(r).endsWith("La primera es el tiempo.") && text(r).split("Maharal").length == 2, "frase que saltó una: " + text(r));
        // Nothing in common: everything of both stays.
        r = join(l(290, "Hasta aquí la primera idea."), l(305, "Otro tema distinto empieza ahora."));
        ok(r.size() == 2, "sin nada en común");
        // What the Rab repeats on purpose stays repeated.
        r = join(l(286, "Escucha bien, escucha bien, escucha bien.", 294, "No es lo mismo dar que recibir."), l(286, "Escucha bien, escucha bien, escucha bien.", 294, "No es lo mismo dar que recibir.", 302, "Escucha bien, escucha bien."));
        ok(text(r).equals("Escucha bien, escucha bien, escucha bien. No es lo mismo dar que recibir. Escucha bien, escucha bien."), "repetición a propósito: " + text(r));

        // Holes: a minute without text is found; the normal pace of a class has none.
        List<Seam.Said> h = new ArrayList<>();
        for (int t = 0; t < 300; t += 6) if (t < 120 || t >= 180) h.add(new Seam.Said(t, normal(t)));
        List<double[]> holes = Seam.holes(h, 0, 300);
        ok(holes.size() == 1 && Math.abs(holes.get(0)[0] - 120) < 6 && holes.get(0)[1] == 180, "hueco de un minuto");
        ok(Seam.holes(h.subList(0, 20), 0, 300).size() == 1, "se detuvo antes del final");
        List<Seam.Said> back = new ArrayList<>();
        for (int t = 114; t < 192; t += 6) back.add(new Seam.Said(t, t < 120 || t >= 180 ? normal(t) : "minuto " + t + " recuperado con todas sus palabras dentro del hueco"));
        List<Seam.Said> whole = Seam.patch(h, back, 120, 180, 6, Seam.Said::new);
        ok(Seam.holes(whole, 0, 300).isEmpty() && text(whole).split("recuperado").length == 11, "hueco llenado");

        // Voice against silence; the quietest moment.
        int rate = 16000; Random rnd = new Random(3);
        float[] near = new float[rate * 10], silent = new float[rate * 30], spoken = new float[rate * 30], piece = new float[rate * 15];
        for (int i = 0; i < near.length; i++) near[i] = (float) (rnd.nextGaussian() * (i / 4000 % 4 == 3 ? .002 : .1));
        for (int i = 0; i < silent.length; i++) { silent[i] = (float) (rnd.nextGaussian() * .003); spoken[i] = (float) (rnd.nextGaussian() * (i / 4000 % 4 == 3 ? .002 : .09)); }
        ok(!Seam.voice(silent, near, rate) && Seam.voice(spoken, near, rate), "voz y silencio");
        for (int i = 0; i < piece.length; i++) piece[i] = (float) (rnd.nextGaussian() * (i > rate * 9 && i < rate * 9.5 ? .001 : .1));
        ok(Math.abs(Seam.quiet(piece, rate) - 9.25) < .15, "pausa");

        ok(Seam.believable(l(0, "Y entonces le dijo su padre que fuera al campo a buscar a sus hermanos", 6, "porque hacía muchos días que no sabía nada de ellos"), 12), "voz de verdad");
        ok(!Seam.believable(l(0, "Subtítulos realizados por la comunidad de Amara.org"), 8) && !Seam.believable(l(0, "la la la la la la la la la la la la"), 10) && !Seam.believable(l(0, "Gracias."), 30), "inventos con música");

        // A hundred made-up classes with the words of real speech (few, and repeated all the time), minutes off by up to
        // three seconds, 3 of each 100 words misheard and sentences split differently in each part.
        int said = 0, lost = 0, extra = 0, lostBefore = 0, extraBefore = 0;
        for (int c = 0; c < 100; c++) {
            Random x = new Random(c);
            int total = 1700; double[] at = new double[total]; String[] w = new String[total]; double t = 0;
            for (int i = 0; i < total; i++) { at[i] = t; w[i] = "p" + (int) Math.pow(3000, x.nextDouble()); t += .25 + x.nextDouble() * .35 + (x.nextInt(12) == 0 ? .8 : 0); }
            List<List<Seam.Said>> parts = new ArrayList<>();
            for (double a = 0; a < t; a += 300) parts.add(hear(w, at, Math.max(0, a - 15), a + 315, x));
            List<Seam.Said> now = parts.get(0), before = new ArrayList<>();
            for (int p = 0; p < parts.size(); p++) {
                if (p > 0) now = Seam.join(now, parts.get(p), p * 300, 15, Seam.Said::new);
                for (Seam.Said s : parts.get(p)) if (s.start >= p * 300 - .5 && (s.start < p * 300 + 300 || p == parts.size() - 1)) before.add(s);
            }
            said += total;
            int[] n = against(w, text(now)), b = against(w, text(before));
            lost += n[0]; extra += n[1]; lostBefore += b[0]; extraBefore += b[1];
        }
        System.out.println("SeamChecks: bien · de " + said + " palabras se perdieron en las uniones " + lost + " (antes " + lostBefore + ") y sobran " + extra + " (antes " + extraBefore + ")");
        ok(lost < 20 && extra < 20, "uniones");
    }
    /** Words of the class that are not in the text, and words of the text that are not in the class (in order). */
    private static int[] against(String[] a, String text) {
        String[] b = text.replace(".", "").split(" ");
        int[] row = new int[b.length + 1];
        for (int i = a.length - 1; i >= 0; i--) { int diag = 0; for (int j = b.length - 1; j >= 0; j--) { int up = row[j]; row[j] = a[i].equals(b[j]) ? diag + 1 : Math.max(up, row[j + 1]); diag = up; } }
        int misheard = 0; for (String x : b) if (x.startsWith("mal")) misheard++; // written, though wrong: neither lost nor added
        return new int[]{a.length - row[0] - misheard, b.length - row[0] - misheard};
    }
    private static String normal(int t) { return "frase " + t + " con unas diez palabras dichas al paso normal " + (t * 7); }
    /** What one part writes. */
    private static List<Seam.Said> hear(String[] w, double[] at, double a, double b, Random x) {
        List<Seam.Said> out = new ArrayList<>(); StringBuilder line = new StringBuilder(); double start = 0; int left = 0;
        for (int i = 0; i < at.length; i++) {
            if (at[i] < a || at[i] >= b) continue;
            if (left == 0) { if (line.length() > 0) out.add(new Seam.Said(start, line.toString().trim() + ".")); line.setLength(0); start = Math.max(a, at[i] + x.nextDouble() * 6 - 3); left = 4 + x.nextInt(40); if (!out.isEmpty()) start = Math.max(start, out.get(out.size() - 1).start); }
            line.append(x.nextInt(100) < 3 ? "mal" + x.nextInt(500) : w[i]).append(' '); left--;
        }
        if (line.length() > 0) out.add(new Seam.Said(start, line.toString().trim() + "."));
        return out;
    }
}
