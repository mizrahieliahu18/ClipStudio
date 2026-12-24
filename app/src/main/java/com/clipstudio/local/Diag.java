package com.clipstudio.local;

import android.content.Context;
import android.content.Intent;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * What went wrong, kept on the phone: every crash and every failed job, with when, where and the full trace, so the
 * cause can be read instead of guessed. "Enviar diagnóstico" (Ajustes) shares it. Only the last ~200 KB are kept.
 * Nothing private goes in: no keys, no texts of the user, only where the app failed.
 */
final class Diag {
    private Diag() { }
    private static File file;
    private static String version = "?";
    private static final int MAX = 200_000;

    /** Once per process: remember crashes too (then Android shows its own message as always). */
    static synchronized void install(Context c) {
        if (file != null) return;
        file = new File(c.getApplicationContext().getFilesDir(), "diagnostico.txt");
        try { version = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Throwable ignored) { }
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            log("CIERRE INESPERADO (hilo " + t.getName() + ")", e);
            if (before != null) before.uncaughtException(t, e);
        });
    }

    static void log(String where, Throwable e) {
        StringWriter w = new StringWriter();
        if (e != null) e.printStackTrace(new PrintWriter(w));
        note(where + (e == null ? "" : "\n" + w));
    }

    static synchronized void note(String what) {
        if (file == null) return;
        try {
            String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
            String entry = "=== " + stamp + " · v" + version + " · Android " + android.os.Build.VERSION.RELEASE
                    + " · " + android.os.Build.MODEL + "\n" + what + "\n\n";
            try (FileOutputStream o = new FileOutputStream(file, true)) { o.write(entry.getBytes(StandardCharsets.UTF_8)); }
            if (file.length() > MAX) {
                byte[] all = Files.readAllBytes(file.toPath());
                String keep = new String(all, StandardCharsets.UTF_8);
                keep = keep.substring(Math.max(0, keep.length() - MAX / 2));
                int cut = keep.indexOf("=== ");
                Files.write(file.toPath(), (cut > 0 ? keep.substring(cut) : keep).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) { }
    }

    static synchronized String text() {
        try { return file != null && file.exists() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : ""; }
        catch (Throwable e) { return ""; }
    }

    /** Opens "Compartir" with the last errors (to send them by WhatsApp, mail…). */
    static void share(Context c) {
        install(c);
        String t = text();
        if (t.trim().isEmpty()) { android.widget.Toast.makeText(c, "No hay errores guardados. Todo bien.", android.widget.Toast.LENGTH_LONG).show(); return; }
        if (t.length() > 60_000) t = t.substring(t.length() - 60_000);
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico de Derashtudio")
                .putExtra(Intent.EXTRA_TEXT, "Diagnóstico de Derashtudio v" + version + "\n" + Usage.report(c) + "\n" + Credit.report(c) + "\n\n" + t);
        c.startActivity(Intent.createChooser(i, "Enviar diagnóstico"));
    }
}
