package com.clipstudio.local;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Updates the app from its GitHub releases: on opening, at most every few hours, it looks for a newer build and
 * offers it and opens its download.
 */
final class Updater {
    private static final String LATEST = "https://api.github.com/repos/mizrahieliahu18/ClipStudio/releases/latest";
    private static final long EVERY = 4L * 60 * 60 * 1000;
    private static volatile boolean busy;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("updater", Context.MODE_PRIVATE); }

    /** This copy's build number (the GitHub build that made it). */
    static long installed(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); }
        catch (Exception e) { return 0; }
    }

    /** 177 → "1.7.7". */
    /** "v1.9.5-build196" → "1.9.5": the release's own name (a version can keep its name across builds). */
    static String nameOf(Release r) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^v(.+)-build\\d+$").matcher(r.tag == null ? "" : r.tag);
        return m.find() ? m.group(1) : dotted(r.build);
    }
    /** The installed version's name, as it was built. */
    static String installedName(android.content.Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return dotted(installed(c)); }
    }
    static String dotted(long build) { return build >= 190 ? "1.9." + (build - 190) : String.join(".", String.valueOf(build).split("")); }

    static final class Release { long build; String url; long size; String tag; }

    static long buildOf(String tag) {
        Matcher m = Pattern.compile("build([0-9]+)").matcher(tag == null ? "" : tag);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }

    /** On opening: quiet, and only when a newer build exists. {@code manual}: from Ajustes, always answers. */
    static void check(Activity a, boolean manual) {
        if (busy) return;
        long now = System.currentTimeMillis();
        if (!manual && now - prefs(a).getLong("checked", 0) < EVERY) return;
        // Test copies (built for the automatic screen checks) never offer updates on their own.
        if (!manual && (a.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) return;
        busy = true;
        Context c = a.getApplicationContext();
        new Thread(() -> {
            Release r = null;
            try { r = latest(); prefs(c).edit().putLong("checked", now).apply(); }
            catch (Exception ignored) { }
            busy = false;
            final Release found = r;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (found == null) { if (manual) Snack.show(a, "No se pudo revisar. Revisa tu internet.", null, null); return; }
                if (found.build <= installed(c)) { if (manual) Snack.show(a, "Ya tienes la versión más nueva.", null, null); return; }
                // Offered once a day per version, unless asked from Ajustes.
                String key = "offered_" + found.build;
                if (!manual && now - prefs(c).getLong(key, 0) < 24L * 60 * 60 * 1000) return;
                prefs(c).edit().putLong(key, now).apply();
                new Sheet(a).setTitle("Hay una versión nueva")
                        .setMessage("Versión " + nameOf(found) + " · " + Math.max(1, Math.round(found.size / 1_000_000.0)) + " MB. Toca Actualizar, espera la descarga y toca el archivo. Tus proyectos se quedan igual.")
                        .setNegativeButton("Ahora no", null)
                        .setPositiveButton("Actualizar", (d, w) -> download(a, found)).show();
            });
        }, "updater").start();
    }

    private static Release latest() throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(LATEST).openConnection();
        h.setRequestProperty("Accept", "application/vnd.github+json");
        h.setConnectTimeout(15000); h.setReadTimeout(20000);
        if (h.getResponseCode() != 200) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = h.getInputStream()) { byte[] b = new byte[16384]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
        JSONObject o = new JSONObject(out.toString("UTF-8"));
        JSONArray assets = o.optJSONArray("assets");
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject x = assets.getJSONObject(i);
            if (!x.optString("name").endsWith(".apk")) continue;
            Release r = new Release();
            r.tag = o.optString("tag_name");
            r.build = buildOf(r.tag);
            r.url = x.optString("browser_download_url");
            r.size = x.optLong("size");
            return r.build > 0 && !r.url.isEmpty() ? r : null;
        }
        return null;
    }

    /**
     * Opens the new version's download in the browser; tapping the downloaded file installs it.
     * (The app does not install itself: Google Play Protect treats apps that can install apps as dangerous.)
     */
    private static void download(Activity a, Release r) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.url))); }
        catch (Exception e) { Snack.show(a, "No se pudo abrir la descarga.", null, null); }
        Snack.show(a, "Al terminar de bajar, toca el archivo para instalar.", null, null);
    }

    static void resume(Activity a) { }
}
