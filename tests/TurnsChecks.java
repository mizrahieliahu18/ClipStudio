package com.clipstudio.local;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Full servers must not eat the day's requests: how many each situation costs. */
public final class TurnsChecks {
    private static void ok(boolean v, String what) { if (!v) throw new AssertionError(what); }
    private static final String[] FOUR = {"a", "b", "c", "d"};
    private static String no(String[] models, Turns.Ask ask) throws Exception { try { Turns.ask(models, ask); } catch (Turns.Refused e) { return e.getMessage(); } return "contestó"; }

    public static void main(String[] args) throws Exception {
        long[] now = {1_000_000_000_000L}; Turns.clock = () -> now[0];
        // The night of 24-12-2026: every server full, eleven parts, three at a time, four rounds each. It was up to 132 requests.
        Turns.fresh(); AtomicInteger asked = new AtomicInteger(); ExecutorService pool = Executors.newFixedThreadPool(3); List<Future<String>> all = new ArrayList<>();
        for (int p = 0; p < 11; p++) all.add(pool.submit(() -> { String m = ""; for (int go = 0; go < 4; go++) m = no(FOUR, x -> { asked.incrementAndGet(); Thread.sleep(5); throw new Turns.Refused("Gemini ocupado (503)"); }); return m; }));
        for (Future<String> f : all) ok(f.get().equals("Gemini ocupado (503)"), "dice que está lleno: " + f.get());
        ok(asked.get() == 4, "todo lleno cuesta una petición por Gemini: " + asked.get());
        ok(Turns.next(FOUR) - now[0] == 2 * 60_000L, "la primera vez, dos minutos");
        // Then each one is asked once more, not before.
        now[0] += 119_000; no(FOUR, x -> { asked.incrementAndGet(); return ""; }); ok(asked.get() == 4, "todavía no"); now[0] += 2000;
        ok(Turns.ask(FOUR, x -> { asked.incrementAndGet(); return x; }).equals("a") && asked.get() == 5, "ya se puede");
        // Full again and again: two minutes, four, eight, a quarter of an hour, half; then what is left of the day, shared among what is left to ask.
        Turns.fresh(); long begin = now[0]; int[] n2 = {0}; StringBuilder gaps = new StringBuilder(); Turns.today = m -> n2[0];
        while (now[0] < Turns.midnight(begin)) { no(new String[]{"a"}, x -> { n2[0]++; throw new Turns.Refused("Gemini ocupado (503)"); }); long g = Turns.next(new String[]{"a"}) - now[0]; if (n2[0] <= 6) gaps.append(g / 60_000L).append(' '); now[0] += g; if (Turns.why("a") != null && Turns.why("a").startsWith(Turns.DAILY)) break; }
        ok(gaps.toString().startsWith("2 4 8 15 30 "), "cada vez más: " + gaps); ok(n2[0] <= Turns.DAY, "nunca más de las del día: " + n2[0]); Turns.today = m -> 0;
        ok(Turns.rest(6, 15, 0, 15 * 3600_000L) == 60 * 60_000L && Turns.rest(6, 1, 0, 20 * 3600_000L) == 90 * 60_000L && Turns.rest(9, 19, 0, 3600_000L) == 30 * 60_000L, "repartido");
        // An answer forgets the times it was full; so does a new day.
        Turns.fresh(); no(new String[]{"a"}, x -> { throw new Turns.Refused("Gemini ocupado (503)"); }); now[0] += 121_000; Turns.ask(new String[]{"a"}, x -> x); no(new String[]{"a"}, x -> { throw new Turns.Refused("Gemini ocupado (503)"); }); ok(Turns.next(new String[]{"a"}) - now[0] == 120_000L, "vuelve a empezar");
        // The app is closed while it waits: what was full or used up is still known when it comes back.
        String[] kept = {""}; Turns.memory = new Turns.Memory() { public String load() { return kept[0]; } public void save(String all) { kept[0] = all; } };
        Turns.fresh(); no(FOUR, x -> { throw new Turns.Refused(x.equals("a") ? "Gemini ocupado (503)" : Turns.SPENT); }); Turns.forget(); ok("Gemini ocupado (503)".equals(Turns.why("a")) && Turns.SPENT.equals(Turns.why("b")) && Turns.next(FOUR) - now[0] == 120_000L, "se acuerda: " + kept[0]);
        now[0] += 120_001; ok(Turns.ask(FOUR, x -> x).equals("a"), "solo se le pide al que estaba lleno"); Turns.forget(); ok(Turns.why("a") == null && Turns.why("c") != null, "guardado");
        Turns.memory = null;
        // One answers and the rest are full: the parts go on with that one, three at a time.
        Turns.fresh(); Map<String, AtomicInteger> n = new ConcurrentHashMap<>(); for (String m : FOUR) n.put(m, new AtomicInteger()); AtomicInteger open = new AtomicInteger(), most = new AtomicInteger(); all.clear();
        for (int p = 0; p < 11; p++) all.add(pool.submit(() -> Turns.ask(FOUR, x -> { n.get(x).incrementAndGet(); most.accumulateAndGet(open.incrementAndGet(), Math::max); Thread.sleep(20); open.decrementAndGet(); if (x.equals("a")) throw new Turns.Refused("Gemini ocupado (503)"); return x; })));
        for (Future<String> f : all) ok(f.get().equals("b"), "contesta el segundo"); ok(n.get("a").get() == 1 && n.get("b").get() == 11 && n.get("c").get() == 0, "una sola perdida: " + n); ok(most.get() == 3, "de tres en tres: " + most.get());
        pool.shutdown();
        // Used up for the day: not asked again until midnight in California; the others go on, and a job that begins asks again.
        Turns.fresh(); asked.set(0); Turns.Ask day = x -> { asked.incrementAndGet(); if (x.equals("a")) throw new Turns.Refused(Turns.SPENT); return x; };
        ok(Turns.ask(FOUR, day).equals("b") && Turns.ask(FOUR, day).equals("b") && asked.get() == 3, "el gastado se salta: " + asked.get());
        ok(no(new String[]{"a"}, day).equals(Turns.SPENT) && asked.get() == 3, "solo ese: hasta mañana"); long until = Turns.midnight(now[0]); ok(until > now[0] && until - now[0] <= 25 * 3600_000L, "medianoche");
        now[0] = until + 1; Turns.ask(new String[]{"a", "b"}, day); ok(asked.get() == 5, "al día siguiente se le pregunta"); Turns.fresh(); ok(Turns.why("a") == null, "tarea nueva");
        // What is said when each one fails for a reason of its own: what can be waited for comes first.
        Map<String, String> why = new HashMap<>(); why.put("a", Turns.SPENT); why.put("b", "Gemini ocupado (500)"); why.put("c", Turns.MINUTE); why.put("d", Turns.GONE); Turns.Ask each = x -> { throw new Turns.Refused(why.get(x)); };
        ok(Turns.times(FOUR) == 0, "nadie descansa"); ok(no(FOUR, each).equals(Turns.MINUTE), "el minuto"); Turns.fresh(); ok(no(new String[]{"a", "b", "d"}, each).equals("Gemini ocupado (500)"), "lleno"); Turns.fresh(); ok(no(new String[]{"d", "a"}, each).equals(Turns.SPENT), "el día"); Turns.fresh(); ok(no(new String[]{"d"}, each).equals(Turns.GONE), "no existe");
        Turns.fresh(); ok(no(new String[]{"a"}, x -> { throw new Turns.Refused("El servidor tardó demasiado en contestar."); }).startsWith("Gemini ocupado") && Turns.why("a") != null, "tardar es estar lleno"); Turns.fresh();
        // One that does not take this request is not left out of the others.
        Turns.fresh(); ok(no(new String[]{"a"}, x -> { throw new Turns.Refused("no aceptó la petición"); }).contains("aceptó") && Turns.why("a") == null, "solo esa petición");
        // A real error is not hidden, and the door does not stay shut after it.
        try { Turns.ask(FOUR, x -> { throw new java.io.IOException("La clave de Gemini no es válida."); }); ok(false, "clave"); } catch (java.io.IOException e) { ok(e.getMessage().contains("clave"), "clave"); }
        ok(Turns.ask(FOUR, x -> x).equals("a"), "la puerta queda abierta");
        // The stretches of the last hearing, with what was already heard left out.
        StringBuilder s = new StringBuilder(); for (int[] x : Turns.stretches(Arrays.asList(1), 11, 2)) s.append(x[0]).append('-').append(x[1]).append(' ');
        ok(s.toString().equals("0-0 2-3 4-5 6-7 8-9 10-10 "), s.toString()); ok(Turns.stretches(Collections.emptyList(), 11, 1).size() == 11 && Turns.stretches(Collections.emptyList(), 11, 2).size() == 6 && Turns.stretches(Arrays.asList(0, 1), 2, 2).isEmpty(), "cuántas");
        System.out.println("Turns OK");
    }
}
