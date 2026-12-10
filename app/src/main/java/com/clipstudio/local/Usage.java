package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;

/** How much Gemini this phone has used today (Google does not say what is left, so the app counts). */
final class Usage {
    private Usage() { }
    static Context app;
    /** Google's day starts at midnight Pacific time (2:00 in Mexico City). */
    static String today() {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("America/Los_Angeles"));
        return f.format(new java.util.Date());
    }
    private static SharedPreferences prefs() { return app == null ? null : app.getSharedPreferences("gemini_usage", Context.MODE_PRIVATE); }
    static void count(String model) {
        SharedPreferences p = prefs(); if (p == null) return;
        String d = today();
        if (!d.equals(p.getString("day", ""))) p.edit().clear().putString("day", d).apply();
        p.edit().putInt("n", p.getInt("n", 0) + 1).putInt("m." + model, p.getInt("m." + model, 0) + 1).remove("limited").apply();
    }
    static void limited() {
        SharedPreferences p = prefs(); if (p == null) return;
        String d = today();
        if (!d.equals(p.getString("day", ""))) p.edit().clear().putString("day", d).apply();
        p.edit().putLong("limited", System.currentTimeMillis()).apply();
    }
    /** "Gemini hoy: 37 solicitudes (≈148 páginas)" / "... sin cuota por ahora: se renueva a las 2:00". */
    static String line(Context c) {
        app = c.getApplicationContext();
        SharedPreferences p = prefs();
        if (!today().equals(p.getString("day", ""))) return "Gemini hoy: sin uso todavía · cuota completa";
        int n = p.getInt("n", 0);
        String s = "Gemini hoy: " + n + (n == 1 ? " solicitud" : " solicitudes") + " (≈" + n * BookTranslation.BLOCK + " páginas)";
        long l = p.getLong("limited", 0);
        if (l > 0 && System.currentTimeMillis() - l < 30 * 60_000L) s += " · sin cuota por ahora: si es la del día, se renueva a las 2:00 (hora de México)";
        return s;
    }
}
