package com.clipstudio.local;

import java.util.ArrayList;
import java.util.List;

final class Captions {
    static final class Cue {
        final double start;
        final double end;
        final String text;
        Cue(double start, double end, String text) {
            this.start = start;
            this.end = end;
            this.text = text;
        }
    }

    static List<Cue> parse(String raw, double duration) {
        List<Cue> cues = new ArrayList<>();
        raw = raw.trim();
        if (raw.isEmpty()) return cues;
        if (!raw.contains("|")) {
            cues.add(new Cue(0, duration, raw));
            return cues;
        }
        double previous = 0;
        for (String line : raw.split("\\r?\\n")) {
            if (line.trim().isEmpty()) continue;
            String[] parts = line.split("\\|", 3);
            if (parts.length != 3) throw new IllegalArgumentException("Usa inicio | fin | texto.");
            double a = Double.parseDouble(parts[0].trim());
            double b = Double.parseDouble(parts[1].trim());
            if (!Double.isFinite(a) || !Double.isFinite(b) || a < previous || b <= a
                    || b > duration + 0.011 || parts[2].trim().isEmpty()) {
                throw new IllegalArgumentException("Revisa los tiempos de las frases.");
            }
            cues.add(new Cue(a, Math.min(b, duration), parts[2].trim()));
            previous = b;
        }
        return cues;
    }

    static String at(List<Cue> cues, double seconds) {
        for (Cue cue : cues) {
            if (seconds >= cue.start && seconds < cue.end) return cue.text;
        }
        return "";
    }

    static String wrap(String text) {
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (String word : text.split("\\s+")) {
            if (n > 0 && n + 1 + word.length() > 23) {
                out.append('\n');
                n = 0;
            }
            if (n > 0) {
                out.append(' ');
                n++;
            }
            out.append(word);
            n += word.length();
        }
        return out.toString();
    }
}
