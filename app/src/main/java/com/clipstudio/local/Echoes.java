package com.clipstudio.local;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the Word of a class says twice, and what was only for the day it was given ("la próxima semana", "este año 5754"). It is
 * only pointed out in "Revisar": nothing is taken away, because the Rab may repeat on purpose. Read by the phone, without Gemini.
 */
final class Echoes {
    private Echoes() { }

    /** One to look at. {@code key} names it, so what he already saw does not come back; the lines are the document's. */
    static final class Found { final String key, title, first, second; final int line, other; Found(String k, String t, String a, String b, int l, int o) { key = k; title = t; first = a; second = b; line = l; other = o; } }

    private static final class Said { int line; String text, flat; Set<String> words, places; }
    /** This many words in a row, the same in two sentences, are not a coincidence. */
    private static final int ROW = 9;
    private static boolean row(String a, String b) {
        String[] w = a.split(" "); for (int i = 0; i + ROW <= w.length; i++) if ((" " + b + " ").contains(" " + String.join(" ", java.util.Arrays.asList(w).subList(i, i + ROW)) + " ")) return true; return false;
    }
    private static final Pattern PLACE = Pattern.compile("\\[(\\p{L}[\\p{L}\\s'’.\"]*?)\\s+(\\d+)\\s*[,:]\\s*(\\d+)[^\\]]*\\]");

    /** Sentences that say the same in two places, and each Pasuk quoted in more than one paragraph. */
    static List<Found> twice(String doc) {
        List<Found> out = new ArrayList<>(); List<Said> all = new ArrayList<>(); Map<String, Integer> df = new HashMap<>(); Map<String, List<int[]>> places = new LinkedHashMap<>(); String[] lines = doc.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = clean(lines[i]); if (l.isEmpty() || l.startsWith("#")) continue;
            Matcher m = PLACE.matcher(l); Set<String> here = new HashSet<>();
            while (m.find()) { String k = plain(m.group(1)).trim() + " " + m.group(2) + ", " + m.group(3); if (here.add(k)) places.computeIfAbsent(k, x -> new ArrayList<>()).add(new int[]{i, m.start(), m.end()}); }
            for (String s : l.split("(?<=[.?!…][\"”»)]?)\\s+(?=[¿¡\"“«\\p{Lu}])")) {
                Said a = new Said(); a.line = i; a.text = s.trim(); a.words = HeardAt.stems(s); a.flat = plain(s.replaceAll("[^\\p{L}\\p{N}]+", " ")).trim(); a.places = new HashSet<>(); Matcher q = PLACE.matcher(s); while (q.find()) a.places.add(plain(q.group(1)).trim() + q.group(2) + "," + q.group(3)); if (a.words.size() < 6) continue;
                for (String w : a.words) df.merge(w, 1, Integer::sum); all.add(a);
            }
        }
        for (Map.Entry<String, List<int[]>> e : places.entrySet()) {
            List<int[]> p = e.getValue(); if (p.size() < 2) continue; int[] a = p.get(0), b = p.get(1);
            String name = clean(lines[a[0]]).substring(a[1], a[2]);
            out.add(new Found("pasuk " + e.getKey(), name + " sale " + p.size() + " veces", around(clean(lines[a[0]]), a[1], a[2]), around(clean(lines[b[0]]), b[1], b[2]), a[0], b[0]));
        }
        double n = all.size(); Set<String> pairs = new HashSet<>();
        for (int i = 0; i < all.size(); i++) {
            Said a = all.get(i); Said best = null; double top = 0;
            for (int k = i + 1; k < all.size(); k++) {
                Said b = all.get(k); double both = 0, one = 0, two = 0; int shared = 0;
                for (String w : a.words) { double v = Math.log(1 + n / df.get(w)); one += v; if (b.words.contains(w)) { both += v; shared++; } }
                for (String w : b.words) two += Math.log(1 + n / df.get(w));
                // The shorter of the two has to be nearly all in the other one.
                double r = both / Math.min(one, two); if (r < .6 && row(a.flat, b.flat)) r = .6;
                if (!java.util.Collections.disjoint(a.places, b.places)) continue; // the Pasuk is already pointed out above
                if (shared >= 6 && r > top) { top = r; best = b; }
            }
            if (best == null || top < .6 || !pairs.add(a.line + "." + best.line)) continue;
            out.add(new Found("dos " + Integer.toHexString((a.text + "|" + best.text).hashCode()), a.line == best.line ? "Dos veces en el mismo párrafo" : "Se dice en dos lugares", a.text, best.text, a.line, best.line));
        }
        return out;
    }

    private static final String MONTHS = "enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|octubre|noviembre|diciembre";
    private static final Pattern DAY = Pattern.compile("(?<!\\p{L})(?:"
            + "(?:la |el )?(?:pr[oó]xim[ao]|siguiente) (?:semana|clase|conferencia|enseñanza|charla|martes|lunes|mi[eé]rcoles|jueves|domingo)|(?:la semana|la clase|el martes|el lunes|el mi[eé]rcoles) (?:pasad[ao]|que viene|entrante)"
            + "|(?:hoy|mañana|ayer) (?:es|fue|ser[aá]) (?:lunes|martes|mi[eé]rcoles|jueves|viernes|domingo|\\d+)|hoy en la noche|esta noche (?:vamos|vimos|veremos|hablaremos)|en esta (?:clase|conferencia|charla|grabaci[oó]n)"
            + "|(?:(?:este|el|del|al) )?año (?:saliente )?5[67]\\d\\d|(?:faltan|quedan|disponemos de|nos quedan)(?: todav[ií]a| apenas| solo| únicamente)* (?:\\d+|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|veinte) (?:d[ií]as|semanas)"
            + "|(?:estos|[uú]ltimos)(?: [uú]ltimos)? (?:\\d+|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|once|doce|trece|catorce|quince) d[ií]as|proceso electoral|las (?:pr[oó]ximas )?elecciones|" + "\\d{1,2} de (?:" + MONTHS + ") (?:de|del) (?:19|20)\\d\\d)(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** What was only for that day: each paragraph once, with the words that give it away. */
    static List<Found> ofThatDay(String doc) {
        List<Found> out = new ArrayList<>(); String[] lines = doc.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = clean(lines[i]); if (l.isEmpty() || l.startsWith("#")) continue; Matcher m = DAY.matcher(l); Set<String> words = new java.util.LinkedHashSet<>(); String where = "";
            while (m.find()) { if (words.isEmpty()) where = around(l, m.start(), m.end()); words.add("\"" + m.group().trim() + "\""); }
            if (!words.isEmpty()) out.add(new Found("dia " + Integer.toHexString((words + "|" + where).hashCode()), String.join(", ", words), where, "", i, -1));
        }
        return out;
    }

    private static String clean(String l) { return WordText.marksOff(l.trim().replaceFirst("^!! ", "")).trim(); }
    private static String plain(String s) { return java.text.Normalizer.normalize(s.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("[^\\p{L}\\p{N} ]+", ""); }
    /** The sentence of that place, or some words on each side when it is long. */
    private static String around(String l, int from, int to) {
        int a = Math.max(l.lastIndexOf(". ", from) + 1, 0), b = l.indexOf(". ", to); b = b < 0 ? l.length() : b + 1;
        boolean cutA = from - a > 160, cutB = b - to > 160; if (cutA) a = l.indexOf(' ', from - 160); if (cutB) b = l.lastIndexOf(' ', to + 160);
        return (cutA ? "…" : "") + l.substring(a, Math.max(b, to)).trim() + (cutB ? "…" : "");
    }
}
