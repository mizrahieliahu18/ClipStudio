package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One progress number for the whole project. Each stage reports its own 0–100 (download, listening,
 * writing…); here they are placed on a single line with fixed weights, and the number never goes
 * back. Also estimates the time left from the real pace. Pure Java, unit tested.
 */
final class JobProgress {
    private static final Pattern PERCENT = Pattern.compile("(?<!\\d)(\\d{1,3})\\s*%");
    private static final Pattern OF = Pattern.compile("(\\d+)\\s*(?:/|de)\\s*(\\d+)");

    private final List<String> phases = new ArrayList<>();
    private final List<Double> weights = new ArrayList<>();
    private double best;
    private long startedAt = -1, lastAt;
    private double startedFrom;

    private String part = "c.";

    /**
     * @param online YouTube: the clips may come from YouTube's own subtitles, so the Word still has
     *               to listen to the class; a local video is listened to once and shared.
     */
    JobProgress(boolean clips, boolean word, boolean brief, boolean export, boolean online) {
        if (clips) { add("c.audio", 6); add("c.listen", online ? 12 : 40); add("c.find", 4); add("c.clips", 14); }
        if (word) {
            add("w.audio", clips ? 1 : 4);
            add("w.listen", clips && !online ? 1 : 32);
            add("w.write", 34);
            if (brief) add("w.brief", 10);
        }
        if (export) add("export", 8);
        double total = 0; for (double w : weights) total += w;
        for (int i = 0; i < weights.size(); i++) weights.set(i, weights.get(i) / total);
        if (!clips) part = "w.";
    }

    /** Call when the clips are finished and the Word starts. */
    void wordPart() { part = "w."; }

    private void add(String phase, double weight) {
        int i = phases.indexOf(phase);
        if (i >= 0) weights.set(i, weights.get(i) + weight); else { phases.add(phase); weights.add(weight); }
    }

    static String phase(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        if (t.startsWith("exportando") || t.startsWith("guardando")) return "export";
        if (t.contains("folleto")) return "brief";
        if (t.contains("redactando") || t.contains("revisando fidelidad")) return "write";
        if (t.startsWith("clip ") || t.startsWith("preparados")) return "clips";
        if (t.contains("buscando enseñanzas") || t.contains("clasificando")) return "find";
        if (t.contains("escuchando") || t.contains("transcrib") || t.contains("transcripción guardada")) return "listen";
        if (t.contains("descargando audio") || t.contains("extrayendo audio") || t.contains("audio extraído")
                || t.contains("preparando descarga")) return "audio";
        return null; // model downloads, checks…: keep the current number
    }

    /** 0..1 inside the phase, or -1 when the text does not say. */
    static double local(String phase, String text) {
        int percent = -1;
        Matcher m = PERCENT.matcher(text);
        while (m.find()) { int p = Integer.parseInt(m.group(1)); if (p <= 100) percent = p; }
        Matcher of = OF.matcher(text);
        if ((phase.equals("clips") || phase.equals("export")) && of.find()) {
            int i = Integer.parseInt(of.group(1)), n = Math.max(1, Integer.parseInt(of.group(2)));
            if (text.toLowerCase(Locale.ROOT).startsWith("preparados")) return Math.min(1, i / (double) n);
            double inner = percent >= 0 ? percent / 100.0 : 0;
            return Math.min(1, (i - 1 + inner) / n);
        }
        // "Redactando el Word · sección 3 de 8": the sections count even before their own percent arrives
        // (without it the number stood still for minutes and the time left never came).
        if (phase.equals("write")) {
            Matcher sec = OF.matcher(text);
            if (sec.find()) {
                int i = Integer.parseInt(sec.group(1)), n = Math.max(1, Integer.parseInt(sec.group(2)));
                boolean ready = text.toLowerCase(Locale.ROOT).contains("lista");
                double inner = !ready && percent >= 0 ? percent / 100.0 : 0;
                return Math.min(1, ((ready ? i : i - 1) + inner) / n);
            }
        }
        if (phase.equals("brief") && text.toLowerCase(Locale.ROOT).contains("uniendo"))
            return 0.7 + 0.3 * Math.max(0, percent) / 100.0;
        if (phase.equals("brief") && percent >= 0) return 0.7 * percent / 100.0;
        return percent >= 0 ? percent / 100.0 : -1;
    }

    /** @return overall 0..100, never lower than before */
    int update(String text, long nowMs) {
        String phase = phase(text == null ? "" : text);
        int index = phase == null ? -1 : phases.indexOf(phase.equals("export") ? phase : part + phase);
        if (index >= 0) {
            double before = 0;
            for (int i = 0; i < index; i++) before += weights.get(i);
            double l = local(phase, text);
            double value = before + weights.get(index) * Math.max(0, l);
            // A whole stage skipped at once (the class was already transcribed, so it starts at 51%): that jump is not
            // speed, so the time left is measured from here. Counting it made "faltan 2 min" grow to 6.
            if (value - best > .1 && startedAt >= 0 && nowMs - lastAt < 20_000) { startedAt = nowMs; startedFrom = Math.min(0.99, value); }
            if (value > best) best = Math.min(0.99, value);
        }
        lastAt = nowMs;
        if (startedAt < 0) { startedAt = nowMs; startedFrom = best; }
        return (int) Math.floor(best * 100);
    }

    /** Minutes left from the real pace since this run started, or -1 while it is too early to know. */
    int minutesLeft(long nowMs) {
        double done = best - startedFrom;
        long elapsed = nowMs - startedAt;
        if (startedAt < 0 || elapsed < 45_000 || done < 0.02) return -1;
        double left = elapsed * (1 - best) / done;
        return (int) Math.max(1, Math.round(left / 60_000.0));
    }

    /** Minutes since this run started (shown while the time left is not known yet). */
    int elapsedMinutes(long nowMs) { return startedAt < 0 ? 0 : (int) ((nowMs - startedAt) / 60_000); }

    /** Time left, or how long it has been working when that is not known yet. */
    static String eta(int minutes, int elapsed) {
        if (minutes < 0 && elapsed >= 3) return "lleva " + elapsed + " min";
        return eta(minutes);
    }

    static String eta(int minutes) {
        if (minutes < 0) return "calculando tiempo";
        if (minutes < 2) return "falta 1 min";
        if (minutes < 60) return "faltan unos " + minutes + " min";
        int h = minutes / 60, m = minutes % 60;
        return (h == 1 ? "falta 1 h" : "faltan " + h + " h") + (m >= 5 ? " " + (m / 5 * 5) + " min" : "");
    }

    double fraction() { return best; }
    void restore(double value) { best = Math.max(best, Math.min(0.99, value)); }
}
