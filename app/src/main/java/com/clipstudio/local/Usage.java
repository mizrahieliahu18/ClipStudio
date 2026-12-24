package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What this phone asked of Gemini today, and at which hours Google answers: it doesn't say what is left, nor whether a request
 * it turned away counts. Goes at the head of the diagnosis.
 */
final class Usage {
    private Usage() { }
    static Context app;
    /** Google's day starts at midnight Pacific time (2:00 in Mexico City). */
    static String today() {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("America/Los_Angeles"));
        return f.format(new java.util.Date());
    }
    private static SharedPreferences prefs(String name) { return app == null ? null : app.getSharedPreferences(name, Context.MODE_PRIVATE); }
    static void asked(String model) { add(model, "a."); }
    static void answered(String model) {
        add(model, "ok.");
        // One answered: the notice that today there is no Gemini left is not true any more.
        if (app != null && Turns.good(model) && WakeUp.spentUntil(app) > 0) WakeUp.spent(app, 0);
    }
    private static synchronized void add(String model, String what) {
        SharedPreferences p = prefs("gemini_usage"), h = prefs("gemini_hours"); if (p == null || h == null) return;
        String d = today(); if (!d.equals(p.getString("day", ""))) p.edit().clear().putString("day", d).commit();
        p.edit().putInt(what + model, p.getInt(what + model, 0) + 1).apply();
        if (!Turns.good(model)) return; // only the good ones: the small one nearly always answers
        String hour = what + new java.util.GregorianCalendar().get(java.util.Calendar.HOUR_OF_DAY); h.edit().putInt(hour, h.getInt(hour, 0) + 1).apply();
    }
    /** Two lines: today by model, and by the hour since it began to count; answered of asked. */
    static String report(Context c) {
        if (app == null) app = c.getApplicationContext();
        SharedPreferences p = prefs("gemini_usage"), h = prefs("gemini_hours"); StringBuilder b = new StringBuilder("Gemini hoy (contestadas de pedidas):"); boolean any = false;
        if (today().equals(p.getString("day", ""))) for (String k : new java.util.TreeSet<>(p.getAll().keySet())) if (k.startsWith("a.")) { b.append(any ? " · " : " ").append(k.substring(2)).append(' ').append(p.getInt("ok." + k.substring(2), 0)).append(" de ").append(p.getInt(k, 0)); any = true; }
        if (!any) b.append(" nada todavía");
        b.append("\nPor hora, los Gemini buenos:"); any = false;
        for (int i = 0; i < 24; i++) if (h.getInt("a." + i, 0) > 0) { b.append(any ? " · " : " ").append(i).append(":00 ").append(h.getInt("ok." + i, 0)).append(" de ").append(h.getInt("a." + i, 0)); any = true; }
        return b.append(any ? "" : " nada todavía").toString();
    }
}
