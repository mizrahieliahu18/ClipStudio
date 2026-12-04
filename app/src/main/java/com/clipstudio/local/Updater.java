package com.clipstudio.local;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Updates the app from its GitHub releases: on opening, at most every few hours, it looks for a newer build and
 * offers it; one tap downloads it and Android asks for the usual install confirmation.
 */
final class Updater {
    private static final String LATEST = "https://api.github.com/repos/mizrahieliahu18/ClipStudio/releases/latest";
    private static final long EVERY = 4L * 60 * 60 * 1000;
    private static final String ACTION = "com.clipstudio.local.INSTALLED";
    private static volatile boolean busy;
    private static File pending;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("updater", Context.MODE_PRIVATE); }

    /** This copy's build number (the GitHub build that made it). */
    static long installed(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); }
        catch (Exception e) { return 0; }
    }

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
                        .setMessage("Versión " + found.build + " · " + Math.max(1, Math.round(found.size / 1_000_000.0)) + " MB. Se baja y se instala; tus proyectos se quedan igual.")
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

    private static void download(Activity a, Release r) {
        TextView text = new TextView(a);
        text.setTextSize(15); text.setTextColor(StudioUi.MUTED);
        text.setText("Bajando la versión nueva…");
        Sheet sheet = new Sheet(a);
        sheet.setTitle("Actualizando").setView(text).setPositiveButton("Seguir usando la app", null).show();
        Context c = a.getApplicationContext();
        new Thread(() -> {
            File apk = new File(c.getCacheDir(), "update-" + r.build + ".apk");
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(r.url).openConnection();
                h.setConnectTimeout(20000); h.setReadTimeout(60000);
                if (h.getResponseCode() != 200) throw new java.io.IOException("GitHub respondió " + h.getResponseCode());
                long total = h.getContentLengthLong() > 0 ? h.getContentLengthLong() : r.size;
                try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(apk)) {
                    byte[] b = new byte[65536]; int n; long got = 0; int last = -1;
                    while ((n = in.read(b)) > 0) {
                        out.write(b, 0, n); got += n;
                        int pct = total > 0 ? (int) (100 * got / total) : -1;
                        if (pct != last && pct >= 0) { last = pct; final int p = pct; a.runOnUiThread(() -> text.setText("Bajando la versión nueva… " + p + "%")); }
                    }
                }
                if (r.size > 0 && apk.length() != r.size) throw new java.io.IOException("la descarga llegó incompleta");
                a.runOnUiThread(() -> { sheet.dismiss(); install(a, apk); });
            } catch (Exception e) {
                apk.delete();
                a.runOnUiThread(() -> text.setText("No se pudo bajar: " + (e.getMessage() == null ? "sin conexión" : e.getMessage()) + ". Vuelve a intentarlo desde Ajustes."));
            }
        }, "updater-download").start();
    }

    /** Hands the APK to Android's installer; the person confirms with one tap. */
    private static void install(Activity a, File apk) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            pending = apk;
            new Sheet(a).setTitle("Un permiso, una sola vez")
                    .setMessage("Para actualizarse sola, Android pide permitir que Derashtudio instale apps. Activa «Permitir de esta fuente» y regresa.")
                    .setNegativeButton("Ahora no", null)
                    .setPositiveButton("Abrir el permiso", (d, w) -> a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + a.getPackageName())))).show();
            return;
        }
        Context c = a.getApplicationContext();
        try {
            PackageInstaller installer = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(c.getPackageName());
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            int id = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(id)) {
                try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("derashtudio.apk", 0, apk.length())) {
                    byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n);
                    session.fsync(out);
                }
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override public void onReceive(Context context, Intent intent) {
                        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                            if (confirm != null) { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(confirm); }
                            return;
                        }
                        try { context.unregisterReceiver(this); } catch (Exception ignored) { }
                        apk.delete();
                        if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED)
                            Snack.show(a, "No se pudo instalar la versión nueva.", null, null);
                    }
                };
                IntentFilter filter = new IntentFilter(ACTION);
                if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
                else c.registerReceiver(receiver, filter);
                Intent done = new Intent(ACTION).setPackage(c.getPackageName());
                PendingIntent sender = PendingIntent.getBroadcast(c, id, done, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                session.commit(sender.getIntentSender());
            }
        } catch (Exception e) {
            Snack.show(a, "No se pudo instalar: " + e.getMessage(), null, null);
        }
    }

    /** Back from the permission screen: continue the install that was waiting. */
    static void resume(Activity a) {
        File apk = pending;
        if (apk == null || !apk.isFile() || !a.getPackageManager().canRequestPackageInstalls()) return;
        pending = null;
        install(a, apk);
    }
}
