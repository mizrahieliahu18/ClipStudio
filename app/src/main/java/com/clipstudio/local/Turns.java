package com.clipstudio.local;

import java.io.IOException;
import java.util.*;

/**
 * Which Gemini is asked, and when none is. Each good one gives some twenty free requests a day, and one that Google turns away
 * because its servers are full seems to count too: on 24-12-2026 a class spent the whole day in 17 minutes (three parts at a
 * time, three Geminis for each, four rounds) and got one part of eleven. So a Gemini that was full is left alone for a while by
 * everybody, and one that has not answered lately is tried by a single request while the others wait to see. Plain Java.
 */
final class Turns {
    private Turns() { }
    static final String DAILY = "Límite diario", GONE = "modelo no disponible";
    static final String BUSY = "Gemini ocupado", MINUTE = "Límite de solicitudes por minuto de Gemini.", SPENT = DAILY + " de Gemini alcanzado.";
    /** Gemini did not take the request; the message says why. */
    static class Refused extends IOException { Refused(String m) { super(m); } }
    interface Ask { String to(String model) throws Exception; }
    /** One of those with few free requests a day (the small one has five hundred). */
    static boolean good(String model) { return model.startsWith("gemini") && !model.contains("lite") && !model.contains("transcribe") && !model.contains("decision"); }

    /** How long one that was full, or had its limit of a minute, is left alone; and how long an answer is a good sign. */
    static final long REST = 150_000L, MINUTE_REST = 65_000L, LATELY = 10 * 60_000L;
    static java.util.function.LongSupplier clock = System::currentTimeMillis;
    private static final class Off { final long until; final String why; Off(long u, String w) { until = u; why = w; } }
    private static final Map<String, Off> off = new HashMap<>();
    private static final Map<String, Long> answered = new HashMap<>();
    private static final java.util.concurrent.locks.ReentrantLock door = new java.util.concurrent.locks.ReentrantLock(true);

    /** A job begins (alone, or because he pressed the button): every Gemini may be asked again. */
    static void fresh() { synchronized (off) { off.clear(); answered.clear(); } }

    /** Asks the first of these that can be asked now, then the next. With none left it says why, without asking anybody. */
    static String ask(String[] models, Ask ask) throws Exception {
        IOException odd = null;
        for (String model : models) {
            if (why(model) != null) continue;
            boolean alone = enter(model);
            try {
                if (why(model) != null) continue; // somebody else found out while this one waited
                String r = ask.to(model);
                synchronized (off) { answered.put(model, clock.getAsLong()); off.remove(model); }
                return r;
            } catch (Refused e) {
                if (!refused(model, String.valueOf(e.getMessage()))) odd = e;
            } finally { if (alone) door.unlock(); }
        }
        // What can be waited for comes first: the limit of a minute, then full servers, then the one of the day.
        String all = null; for (String model : models) { String w = why(model); if (w != null && (all == null || weight(w) < weight(all))) all = w; }
        if (all != null) throw new Refused(all);
        throw odd != null ? odd : new Refused(BUSY);
    }
    private static int weight(String why) { return why.equals(MINUTE) ? 0 : why.startsWith(BUSY) ? 1 : why.startsWith(DAILY) ? 2 : 3; }
    /** Why this one is not to be asked now; null when it can be. */
    static String why(String model) { synchronized (off) { Off o = off.get(model); if (o != null && o.until <= clock.getAsLong()) { off.remove(model); o = null; } return o == null ? null : o.why; } }
    /** @return false when it only did not take this request (another one may be fine). */
    private static boolean refused(String model, String why) {
        if (why.contains("tardó")) why = BUSY + " (tardó demasiado)"; // it kept the request ten minutes without answering
        long now = clock.getAsLong(), until = why.startsWith(DAILY) ? midnight(now) : why.equals(MINUTE) ? now + MINUTE_REST : why.startsWith(BUSY) ? now + REST : why.equals(GONE) ? now + 6 * 60 * 60_000L : 0;
        if (until == 0) return false;
        synchronized (off) { off.put(model, new Off(until, why)); answered.remove(model); } return true;
    }
    /** One at a time through the door while nobody knows if this Gemini is answering. */
    private static boolean enter(String model) throws IOException {
        if (lately(model)) return false;
        try { door.lockInterruptibly(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new java.io.InterruptedIOException("Tarea pausada."); }
        if (!lately(model)) return true;
        door.unlock(); return false;
    }
    private static boolean lately(String model) { synchronized (off) { Long t = answered.get(model); return t != null && clock.getAsLong() - t < LATELY; } }
    /** When Google counts a new day: midnight in California. */
    static long midnight(long now) {
        Calendar k = Calendar.getInstance(TimeZone.getTimeZone("America/Los_Angeles")); k.setTimeInMillis(now); k.add(Calendar.DAY_OF_MONTH, 1);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 1); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); return k.getTimeInMillis();
    }

    /** The parts not heard yet, put together in stretches of up to {@code most} that follow each other: {first, last}. */
    static List<int[]> stretches(Collection<Integer> have, int count, int most) {
        List<int[]> out = new ArrayList<>();
        for (int p = 0; p < count; p++) {
            if (have.contains(p)) continue;
            int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last[1] == p - 1 && p - last[0] < most) last[1] = p; else out.add(new int[]{p, p});
        }
        return out;
    }
}
