package com.clipstudio.local;

import java.io.IOException;
import java.util.*;

/**
 * Which Gemini is asked, and when none is. Each good one gives some twenty free requests a day, and one that Google turns away
 * because its servers are full seems to count too: on 24-12-2026 a class spent the whole day in 17 minutes (three parts at a
 * time, three Geminis for each, four rounds) and got one part of eleven. So a Gemini that was full is left alone for a while by
 * everybody, and one that has not answered lately is tried by a single request while the others wait to see. Plain Java.
 * How long it is left alone grows each time: two minutes, four, eight… (1.9.75 went to rest half an hour at the first no, with
 * Helium answering every other time), and in the end what is left of the day is shared among the requests that are left.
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

    /** How long one that had its limit of a minute is left alone; how long an answer is a good sign; and how long it is worth waiting without stopping the job. */
    static final long MINUTE_REST = 65_000L, LATELY = 10 * 60_000L, HERE = 10 * 60_000L;
    /** Minutes for one that was full the first time in a row, the second… */
    private static final int[] FULL = {2, 4, 8, 15, 30};
    /** The free requests a day of each good one, and who knows how many were asked today. */
    static final int DAY = 20; static java.util.function.ToIntFunction<String> today = model -> 0;
    /** Where this is kept when the job stops and comes back by itself (nowhere, in the checks). */
    interface Memory { String load(); void save(String all); }
    static Memory memory;
    static java.util.function.LongSupplier clock = System::currentTimeMillis;
    private static final class Off { final long until, day; final String why; final int times; Off(long u, String w, int n, long d) { until = u; why = w; times = n; day = d; } }
    private static final Map<String, Off> off = new HashMap<>();
    private static final Map<String, Long> answered = new HashMap<>();
    private static final java.util.concurrent.locks.ReentrantLock door = new java.util.concurrent.locks.ReentrantLock(true);

    /** He pressed the button: every Gemini may be asked again. A job that wakes up by itself remembers which ones were full. */
    static void fresh() { synchronized (off) { off.clear(); answered.clear(); read = true; keep(); } }
    private static boolean read;
    /** The app was closed in between: what was known is read again. */
    private static void recall() {
        if (read || memory == null) return; read = true; String all = memory.load();
        for (String l : (all == null ? "" : all).split("\n")) { String[] x = l.split("\t"); if (x.length == 5) try { off.put(x[0], new Off(Long.parseLong(x[1]), x[2], Integer.parseInt(x[3]), Long.parseLong(x[4]))); } catch (NumberFormatException ignored) { } }
    }
    private static void keep() {
        if (memory == null) return; StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Off> e : off.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue().until).append('\t').append(e.getValue().why).append('\t').append(e.getValue().times).append('\t').append(e.getValue().day).append('\n');
        memory.save(b.toString());
    }
    /** For the checks: as if the app had been closed. */
    static void forget() { synchronized (off) { off.clear(); answered.clear(); read = false; } }

    /** Asks the first of these that can be asked now, then the next. With none left it says why, without asking anybody. */
    static String ask(String[] models, Ask ask) throws Exception {
        IOException odd = null;
        for (String model : models) {
            if (why(model) != null) continue;
            boolean alone = enter(model);
            try {
                if (why(model) != null) continue; // somebody else found out while this one waited
                String r = ask.to(model);
                synchronized (off) { answered.put(model, clock.getAsLong()); if (off.remove(model) != null) keep(); }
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
    static String why(String model) { synchronized (off) { recall(); Off o = off.get(model); return o == null || o.until <= clock.getAsLong() ? null : o.why; } }
    /** When the first of these that is only full, or at its limit of a minute, can be asked again; 0 when none is. */
    static long next(String[] models) {
        long at = 0;
        synchronized (off) { for (String m : models) { String w = why(m); if (w == null || !w.startsWith(BUSY) && !w.equals(MINUTE)) continue; long u = off.get(m).until; if (at == 0 || u < at) at = u; } }
        return at;
    }
    /** The most times in a row that one of these, resting now, was full. */
    static int times(String[] models) { int n = 0; synchronized (off) { for (String m : models) if (why(m) != null) n = Math.max(n, off.get(m).times); } return n; }
    /** How long to leave alone one that was full {@code times} times in a row, with {@code left} requests until {@code end} of its day. */
    static long rest(int times, int left, long now, long end) {
        if (times <= FULL.length - 1) return FULL[times - 1] * 60_000L;
        return Math.max(30 * 60_000L, Math.min(90 * 60_000L, (end - now) / Math.max(1, left)));
    }
    /** @return false when it only did not take this request (another one may be fine). */
    private static boolean refused(String model, String why) {
        if (why.contains("tardó")) why = BUSY + " (tardó demasiado)"; // it kept the request ten minutes without answering
        long now = clock.getAsLong(), end = midnight(now), until;
        synchronized (off) {
            Off was = off.get(model); int times = was != null && was.why.startsWith(BUSY) && was.day == end ? was.times : 0;
            if (why.startsWith(DAILY)) until = end; else if (why.equals(MINUTE)) until = now + MINUTE_REST; else if (why.equals(GONE)) until = now + 6 * 60 * 60_000L;
            else if (why.startsWith(BUSY)) until = now + rest(++times, DAY - today.applyAsInt(model), now, end); else return false;
            off.put(model, new Off(until, why, times, end)); answered.remove(model); keep(); return true;
        }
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
