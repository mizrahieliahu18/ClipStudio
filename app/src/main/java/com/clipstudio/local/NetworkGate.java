package com.clipstudio.local;

import android.content.Context;
import android.net.ConnectivityManager;

import java.io.InterruptedIOException;

/** Big AI downloads (hundreds of MB) wait for Wi-Fi unless the person allowed mobile data. */
final class NetworkGate {
    static final long BIG = 150L * 1024 * 1024;

    static boolean mobileAllowed(Context c) { return c.getSharedPreferences("network", Context.MODE_PRIVATE).getBoolean("mobileData", false); }
    static void setMobileAllowed(Context c, boolean on) { c.getSharedPreferences("network", Context.MODE_PRIVATE).edit().putBoolean("mobileData", on).apply(); }

    static void waitForWifi(Context c, long bytes, YouTubeEngine.Status status) throws InterruptedIOException {
        if (bytes < BIG) return;
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        boolean told = false;
        while (cm.isActiveNetworkMetered() && !mobileAllowed(c)) {
            if (!told) {
                status.set("Esperando Wi-Fi para descargar la IA (" + Math.round(bytes / 1_000_000.0) + " MB). "
                        + "Puedes permitir datos móviles en Ajustes.");
                told = true;
            }
            try { Thread.sleep(4000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new InterruptedIOException("Pausado."); }
        }
    }
}
