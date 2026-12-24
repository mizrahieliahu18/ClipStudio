package com.clipstudio.local;

import java.util.Locale;

/**
 * What is happening with a job, what he has to do and what not to do, in plain words. The bar, the panel, the card, the
 * pop-ups, the bell and the phone's notification all read it here, so the same thing is never said in two ways.
 */
final class Situation {
    static final String NO_KEY = "Falta tu clave de Gemini.";
    /** What a job says when it stops to go on by itself (WakeUp.Tomorrow): how the reason is known afterwards. */
    static final String SPENT = "Se acabó ", FULL = "Los servidores de Gemini", OFFLINE = "No hay internet";
    enum Do { NOTHING, RESUME, KEY }

    final String title, text; final Do what;
    private Situation(String title, String text, Do what) { this.title = title; this.text = text; this.what = what; }
    /** The button that solves it. */
    String button() { return what == Do.KEY ? "Poner la clave" : what == Do.RESUME ? "Reanudar" : "Entendido"; }
    /** In one line, for the bar and the phone's notification. */
    String line() { return title + " · " + text; }

    /** {@code wakeAt}: when it goes on by itself (0 = it does not); {@code hour}: that moment as he reads it, empty when it has passed. */
    static Situation of(String state, String message, boolean running, long wakeAt, String hour) {
        String m = message == null ? "" : message.trim(), low = m.toLowerCase(Locale.ROOT);
        if (running) return new Situation("Trabajando", "Puedes cerrar la app: sigue sola.", Do.NOTHING);
        if ("paused".equals(state) && wakeAt > 0 && hour.isEmpty()) return new Situation("Ya puede seguir", "El teléfono no la despertó a su hora. Toca Reanudar: sigue desde donde iba.", Do.RESUME);
        if ("paused".equals(state) && wakeAt > 0) {
            String at = "Sigue sola a las " + hour + ", desde donde iba. No toques nada: puedes cerrar la app." + place(m);
            if (m.startsWith(OFFLINE)) return new Situation("Sin internet", "Revisa tu Wi-Fi o tus datos. Lo intenta otra vez sola a las " + hour + ", desde donde iba." + place(m), Do.NOTHING);
            int k = m.indexOf(" gratis"); // "Se acabó MiniMax gratis por hoy" when another one translates
            if (m.startsWith(SPENT)) return new Situation("Esperando a " + (k > SPENT.length() ? m.substring(SPENT.length(), k) : "Gemini"), "Se acabó el uso gratis de hoy. " + at, Do.NOTHING);
            return new Situation("Esperando a Gemini", "Los servidores de Google están llenos ahora. " + at, Do.NOTHING);
        }
        if ("paused".equals(state)) return low.contains("android") ? new Situation("El teléfono la detuvo", "Llevaba muchas horas seguidas. Toca Reanudar: sigue desde donde iba.", Do.RESUME)
                : new Situation("En pausa", "La pausaste tú y así se queda. Toca Reanudar: sigue desde donde iba.", Do.RESUME);
        if (!"error".equals(state)) return new Situation("Se interrumpió", "El teléfono cerró la app a la mitad. Toca Reanudar: sigue desde donde iba.", Do.RESUME);
        if (noKey(low)) return new Situation("Falta tu clave de Gemini", "Sin ella no se puede escribir ni traducir. Ponla y sigue sola desde donde iba.", Do.KEY);
        if (badKey(low)) return new Situation("Tu clave de Gemini no sirve", "Google la rechazó. Crea otra y ponla: sigue sola desde donde iba.", Do.KEY);
        if (low.contains("enospc") || low.contains("no space") || low.contains("espacio")) return new Situation("No hay espacio en el teléfono", "Borra videos o apps que no uses y toca Reanudar: sigue desde donde iba.", Do.RESUME);
        return new Situation("Algo falló", why(m) + "Lo avanzado está guardado: toca Reanudar. Si vuelve a pasar, manda el diagnóstico (Ajustes, Enviar diagnóstico).", Do.RESUME);
    }
    /** It will not get better by trying again: only he can fix it. */
    static boolean onlyHim(String message) { String low = String.valueOf(message).toLowerCase(Locale.ROOT); return noKey(low) || badKey(low); }
    private static boolean noKey(String low) { return low.contains("falta tu clave") || low.contains("pon tu clave"); }
    private static boolean badKey(String low) { return low.contains("la clave") && (low.contains("no es válida") || low.contains("no tiene permiso")); }

    /** "· sigo solo a las 2:05 · redactando el Word (3 secciones listas)": what it was doing, for the end of the notice. */
    private static String place(String m) {
        int k = m.lastIndexOf(" · "); if (k < 0) return "";
        String p = m.substring(k + 3).trim(); if (p.isEmpty() || p.startsWith("sigo solo") || p.length() > 90) return "";
        return " Iba " + (p.matches("(?i)(página|páginas|del |de la ).*") ? "en: " : "") + p + ".";
    }
    /** The error without the parts that were for the program, and with its full stop. */
    private static String why(String m) {
        String t = m.replace("Tarea pausada.", "").replaceFirst("^(Error: )+", "").replaceAll("\\s*·\\s*Puedes reanudar desde Inicio\\.?", "").replaceAll("\\s+", " ").trim();
        if (t.isEmpty() || t.equals("null")) return "";
        if (t.length() > 220) t = t.substring(0, 220).trim() + "…";
        return t + (t.matches(".*[.!?…]") ? " " : ". ");
    }

    /**
     * A document is done. {@code review}: things only he can decide; {@code left}: sections still to be polished, which finish by
     * themselves at {@code hour}; {@code unchecked}: what could not be compared with the class.
     */
    static String ready(int review, String unchecked, int left, String hour) {
        return (unchecked.isEmpty() ? "" : unchecked + (review == 0 ? "" : " ")) + (review == 0 ? !unchecked.isEmpty() ? "" : "No quedó nada pendiente: léelo y guárdalo." : review == 1 ? "Hay 1 cosa que solo tú puedes decidir: ábrelo y toca Revisar." : "Hay " + review + " cosas que solo tú puedes decidir: ábrelo y toca Revisar.")
                + (left <= 0 ? "" : " " + (left == 1 ? "Falta pulir 1 sección: se termina sola" : "Falta pulir " + left + " secciones: se terminan solas") + (hour == null || hour.isEmpty() ? "" : " a las " + hour) + ". No lo rehagas antes.");
    }
}
