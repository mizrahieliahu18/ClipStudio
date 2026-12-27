package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/**
 * The credit his Google plan gives every month for Gemini in one's own apps (or money he puts), with a key of its own: only for
 * classes, only when the free Geminis are full twice in a row or used up for the day (to write, as soon as the best ones can't), and never over the limit he set. The key
 * is another one on purpose: a Google project with payments has no free requests, so his free key must stay in a project without them.
 */
final class Credit {
    private Credit() { }
    /** Dollars a million tokens, written and read: the full price of the four good ones (some cost half until the end of 2026: better to count too much). */
    private static final double READ = 1.5, WRITTEN = 7.5;
    /** What one request may cost at most, more or less: with less than this left it is not asked. */
    static final double ONE = .25;
    static final String[] MODELS = {"gemini-helium", "gemini-4-hydrogen", "gemini-3.8-flash"};
    private static volatile String cached; private static volatile long off;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("gemini_credit", Context.MODE_PRIVATE); }
    static String key(Context c) { String k = cached; if (k == null) { k = SecretStore.get(prefs(c), "credit").trim(); if (!k.isEmpty()) cached = k; } return k; }
    /** @param limit dollars a month. An empty key takes it away. */
    static void set(Context c, String key, int limit) {
        String k = key == null ? "" : key.trim(); SecretStore.put(prefs(c), "credit", k); cached = k; off = 0;
        prefs(c).edit().putInt("limit", Math.max(1, Math.min(500, limit))).remove("trouble").apply();
    }
    static int limit(Context c) { return prefs(c).getInt("limit", 8); }
    private static String month() { return "usd." + Usage.today().substring(0, 7); }
    /** Dollars this month, counted by the app from what Google says each answer took. */
    static double spent(Context c) { return Double.longBitsToDouble(prefs(c).getLong(month(), 0)); }
    /** Can the next request be paid with it? */
    static boolean ready(Context c) { return !key(c).isEmpty() && off <= System.currentTimeMillis() && spent(c) + ONE <= limit(c) && today(c) + .10 <= share(c); }
    /** Half of the day's share is kept for telling the chapter: ideas, plan and polish used it up first, and there was none left to write with (27-12-2026). */
    static boolean ready(Context c, boolean telling) { return ready(c) && (telling || today(c) + .10 <= share(c) / 2); }
    /**
     * He makes 15 to 20 classes a month: a day may take a twentieth of his limit (40 cents of 8 dollars), and what is missing waits for the free
     * ones. Without this, one class written only with credit took 2.79 dollars, and three of them the whole month.
     */
    static double share(Context c) { return Math.max(.40, limit(c) / 20.0); }
    private static String day() { return "day." + Usage.today(); }
    static double today(Context c) { return Double.longBitsToDouble(prefs(c).getLong(day(), 0)); }
    /** What an answer took. Without the count it is taken as a whole request: never less than it was. */
    static double cost(JSONObject usage) {
        if (usage == null) return ONE;
        return (usage.optLong("promptTokenCount") * READ + (usage.optLong("candidatesTokenCount") + usage.optLong("thoughtsTokenCount")) * WRITTEN) / 1e6;
    }
    static synchronized void paid(Context c, JSONObject usage) {
        double now = spent(c) + cost(usage), day = today(c) + cost(usage); String m = month(); SharedPreferences p = prefs(c);
        p.edit().putLong(day(), Double.doubleToRawLongBits(day)).putLong(m, Double.doubleToRawLongBits(now)).putInt(m.replace("usd.", "n."), p.getInt(m.replace("usd.", "n."), 0) + 1).remove("trouble").apply();
    }
    /** It is not asked for a while; {@code trouble} is for him to read, null when it is only full. */
    static void rest(Context c, long time, String trouble) { off = System.currentTimeMillis() + time; if (trouble != null) { prefs(c).edit().putString("trouble", trouble).apply(); Diag.note("Crédito: " + trouble); } }
    /** For Ajustes, in one line. */
    static String line(Context c) {
        if (key(c).isEmpty()) return "No lo usas. Sirve para que una clase no espere cuando Google está lleno.";
        String t = prefs(c).getString("trouble", ""); if (!t.isEmpty()) return t;
        return "Este mes: " + dollars(spent(c)) + " de " + limit(c) + " dólares." + (spent(c) + ONE > limit(c) ? " Llegó a tu tope: vuelve a esperar a lo gratis." : today(c) + .10 > share(c) ? " Lo de hoy ya se usó: hasta mañana, solo lo gratis." : "");
    }
    static String report(Context c) { return key(c).isEmpty() ? "Crédito: no lo usa" : "Crédito: " + prefs(c).getInt(month().replace("usd.", "n."), 0) + " peticiones, " + dollars(spent(c)) + " de " + limit(c) + " dólares este mes" + (prefs(c).getString("trouble", "").isEmpty() ? "" : " · " + prefs(c).getString("trouble", "")); }
    static String dollars(double d) { return String.format(java.util.Locale.US, "%.2f", d); }
}
