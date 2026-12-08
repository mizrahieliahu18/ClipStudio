package com.clipstudio.local;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Measures active wall-clock time in milliseconds; no change to the work being measured. */
final class JobTiming {
    private final Map<String, Long> elapsed = new LinkedHashMap<>();
    private String current;
    private long since;
    JobTiming(Map<String, Long> saved, long now) {
        for (Map.Entry<String, Long> e : saved.entrySet())
            if (e.getValue() >= 0) elapsed.put(e.getKey(), e.getValue());
        current = "Preparación"; since = now;
    }
    void move(String stage, long now) {
        if (current != null) elapsed.merge(current, Math.max(0L, now - since), Long::sum);
        if (stage != null) current = stage;
        since = now;
    }
    Map<String, Long> snapshot() { return new LinkedHashMap<>(elapsed); }

    /** Full status before progress throttling: do not lose the 1/2/3 editorial stages. */
    static String stage(String message) {
        String t = (message == null ? "" : message).toLowerCase(Locale.ROOT).trim();
        if (t.startsWith("exportando") || t.startsWith("guardando documento") || t.startsWith("guardando folleto"))
            return "Exportación";
        if (t.startsWith("clip ") || t.startsWith("preparados")) return "Preparación de clips";
        if (t.contains("modelo") && (t.contains("bajando") || t.contains("descargando") || t.contains("verificando") || t.contains("primera vez")))
            return "Preparación de modelos";
        if (t.contains("folleto")) return "Folleto";
        if ((t.contains("analizando todas las enseñanzas") || t.contains("analizando sección"))) return "Análisis editorial";
        if (t.contains("auditando sección") || t.contains("comprobando la fidelidad") || t.contains("revisando que no falte") || t.contains("corrigiendo únicamente") || t.contains("revisando fidelidad"))
            return "Revisión editorial";
        if (t.contains("redactando") || t.contains("redacta en el teléfono")) return "Redacción";
        if (t.contains("eligiendo los mejores momentos") || t.contains("completando los") || t.contains("buscando enseñanzas") || t.contains("clasificando"))
            return "Selección de clips";
        if (t.contains("descargando") || t.contains("preparando descarga") || t.contains("extrayendo audio") || t.contains("buscando duración y subtítulos") || t.contains("obteniendo subtítulos"))
            return "Descarga y audio";
        if (t.contains("escuchando") || t.contains("escuchando la clase") || t.contains("transcrib") || t.contains("analizando audio completo"))
            return "Transcripción";
        if (t.contains("escribiendo los subtítulos") || t.contains("leyendo el audio")) return "Preparación de clips";
        return null; // generic status updates retain the previous stage
    }

    static String duration(long ms) {
        long seconds = Math.round(ms / 1000.0);
        long h = seconds / 3600, m = seconds / 60 % 60, s = seconds % 60;
        return (h > 0 ? h + " h " : "") + (m > 0 || h > 0 ? m + " min " : "") + s + " s";
    }
    static String summary(Map<String, Long> times) {
        long total = 0L;
        for (long ms : times.values()) total += ms;
        if (times.isEmpty()) return "";
        StringBuilder b = new StringBuilder("Tiempo activo total: ").append(duration(total));
        for (Map.Entry<String, Long> e : times.entrySet())
            if (e.getValue() > 0) b.append("\n").append(e.getKey()).append(": ").append(duration(e.getValue()));
        return b.toString();
    }
}
