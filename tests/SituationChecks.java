package com.clipstudio.local;

/** Every way a job can stop says what happens, what to do, and never a technical word. */
public final class SituationChecks {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    private static Situation s(String state, String m, long at) { return Situation.of(state, m, false, at, "2:05"); }
    public static void main(String[] args) {
        Situation x = s("paused", "Se acabó Gemini gratis por hoy · sigo solo a las 2:05 · redactando el Word (3 secciones listas)", 9);
        check(x.title.equals("Esperando a Gemini") && x.what == Situation.Do.NOTHING && x.text.contains("a las 2:05") && x.text.contains("No toques nada") && x.text.endsWith("Iba redactando el Word (3 secciones listas)."), x.line());
        check(s("paused", "Se acabó MiniMax M3 gratis por hoy · sigo solo a las 2:05 · página 3", 9).title.equals("Esperando a MiniMax M3"), "otro traductor");
        x = s("paused", "Los servidores de Gemini están saturados · sigo solo a las 2:05 · página 54", 9); check(x.text.contains("llenos") && x.text.endsWith("Iba en: página 54."), x.line());
        x = s("paused", "Se acabó Gemini gratis por hoy · sigo solo a las 2:05 · última escucha de la clase (1 de 11 partes)", 9); check(x.text.endsWith("Iba en: última escucha de la clase (1 de 11 partes)."), x.line());
        x = s("paused", "No hay internet · sigo solo a las 2:05 · escuchando la clase", 9); check(x.title.equals("Sin internet") && x.text.contains("Wi-Fi"), x.line());
        x = Situation.of("paused", "Se acabó Gemini", false, 9, ""); check(x.title.equals("Ya puede seguir") && x.what == Situation.Do.RESUME, x.line());
        x = s("paused", "Tarea pausada. Reanuda desde Inicio.", 0); check(x.title.equals("En pausa") && x.what == Situation.Do.RESUME, x.line());
        x = s("paused", "Android limitó el tiempo de procesamiento. Abre Derashtudio para reanudar.", 0); check(x.title.contains("teléfono"), x.line());
        x = s("running", "Redactando", 0); check(x.title.equals("Se interrumpió"), x.line());
        x = s("error", "Error: " + Situation.NO_KEY + " · Puedes reanudar desde Inicio.", 0); check(x.what == Situation.Do.KEY && x.button().equals("Poner la clave"), x.line());
        x = s("error", "Error: La clave de Gemini no es válida. · Puedes reanudar desde Inicio.", 0); check(x.title.contains("no sirve") && x.what == Situation.Do.KEY, x.line());
        x = s("error", "Error: write failed: ENOSPC (No space left on device)", 0); check(x.title.contains("espacio"), x.line());
        x = s("error", "Error: Video no disponible · Puedes reanudar desde Inicio.", 0); check(x.text.startsWith("Video no disponible. Lo avanzado"), x.line());
        check(s("error", "Error: null · Puedes reanudar desde Inicio.", 0).text.startsWith("Lo avanzado"), "null");
        check(Situation.onlyHim("La clave de Gemini no tiene permiso.") && Situation.onlyHim("Para traducir, pon tu clave de Gemini en Ajustes.") && !Situation.onlyHim("Gemini ocupado (503)"), "onlyHim");
        check(Situation.of("running", "x", true, 0, "").text.contains("cerrar la app"), "running");
        check(Situation.ready(0, "", 0, "").equals("No quedó nada pendiente: léelo y guárdalo."), "0");
        check(Situation.ready(1, "", 0, "").contains("1 cosa que"), "1"); check(Situation.ready(4, "", 2, "2:05").endsWith("Falta pulir 2 secciones: se terminan solas a las 2:05. No lo rehagas antes."), Situation.ready(4, "", 2, "2:05"));
        check(Situation.ready(0, "1 sección no se pudo comparar con la clase: léela con calma.", 0, "").equals("1 sección no se pudo comparar con la clase: léela con calma."), "lo que no se comprobó no pasa por bueno");
        System.out.println("Situation OK");
    }
}
