package com.clipstudio.local;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Keeps phone and tablet in step through a hidden folder of the user's own Google Drive
 * (appDataFolder: only Derashtudio can see it). Syncs the light data — clips with their
 * subtitles, project folders, Word/folleto and transcripts, dictionary and style; then {@link CloudMedia}
 * moves each clip's own piece of video. Never whole classes or AI models. Three-way: each file remembers how it was at the last sync, so edits on either
 * side and deletions travel; when both changed, folders merge and anything else keeps the newest.
 */
final class DriveSync {
    static final String SCOPE = "https://www.googleapis.com/auth/drive.appdata";
    static final int REQUEST = 4410;
    private static final String API = "https://www.googleapis.com/drive/v3/files";
    private static final String UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";
    private static final String PREFS_FILE = "sync-prefs.json";
    private static volatile boolean running;

    enum Action { NONE, UPLOAD, DOWNLOAD, DELETE_LOCAL, DELETE_REMOTE, MERGE }

    /**
     * @param local      local mtime, or -1 if the file does not exist here
     * @param remote     remote modifiedTime, or null if not in Drive
     * @param lastLocal  local mtime at the last sync, or -1 if never synced
     * @param lastRemote remote modifiedTime at the last sync, or null
     * @param remoteWhen local mtime the other device recorded when it uploaded
     */
    static Action decide(long local, String remote, long lastLocal, String lastRemote, long remoteWhen, boolean mergeable) {
        boolean known = lastRemote != null;
        if (local < 0 && remote == null) return Action.NONE;
        if (remote == null) return known && local == lastLocal ? Action.DELETE_LOCAL : Action.UPLOAD;
        if (local < 0) return known && remote.equals(lastRemote) ? Action.DELETE_REMOTE : Action.DOWNLOAD;
        boolean localChanged = !known || local != lastLocal;
        boolean remoteChanged = !known || !remote.equals(lastRemote);
        if (!localChanged && !remoteChanged) return Action.NONE;
        if (localChanged && !remoteChanged) return Action.UPLOAD;
        if (!localChanged) return Action.DOWNLOAD;
        if (mergeable) return Action.MERGE;
        return local >= remoteWhen ? Action.UPLOAD : Action.DOWNLOAD;
    }

    // ---------- account ----------

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("sync", Context.MODE_PRIVATE); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", false); }
    static void disable(Context c) { prefs(c).edit().putBoolean("enabled", false).apply(); }

    interface Done { void done(boolean ok, String message); }

    /** Asks for Drive access. With {@code interactive}, shows Google's account screen if needed. */
    static void connect(Activity a, boolean interactive, Done done) {
        com.google.android.gms.auth.api.identity.AuthorizationRequest request =
                com.google.android.gms.auth.api.identity.AuthorizationRequest.builder()
                        .setRequestedScopes(Collections.singletonList(new com.google.android.gms.common.api.Scope(SCOPE))).build();
        com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(a).authorize(request)
                .addOnSuccessListener(result -> {
                    if (result.hasResolution()) {
                        if (!interactive) { done.done(false, "Vuelve a conectar Google Drive en Ajustes."); return; }
                        try {
                            a.startIntentSenderForResult(result.getPendingIntent().getIntentSender(), REQUEST, null, 0, 0, 0);
                        } catch (Exception e) { done.done(false, "No se pudo abrir la cuenta de Google."); }
                        return;
                    }
                    prefs(a).edit().putBoolean("enabled", true).apply();
                    run(a, result.getAccessToken(), done);
                })
                .addOnFailureListener(e -> done.done(false, explain(e)));
    }

    /** Turns Google's error codes into something a person can act on. */
    static String explain(Exception e) {
        int code = e instanceof com.google.android.gms.common.api.ApiException
                ? ((com.google.android.gms.common.api.ApiException) e).getStatusCode() : -1;
        switch (code) {
            case 10: return "Falta terminar la configuración en Google Cloud: revisa que el ID de cliente Android tenga el paquete com.clipstudio.local y la huella SHA-1 correcta, y que tu correo esté en «Usuarios de prueba».";
            case 7: return "Sin internet. Conéctate y vuelve a intentarlo.";
            case 12501: case 16: return "Cancelaste el permiso de Google.";
            case 17: return "Este teléfono no tiene Google Play Services actualizado.";
            default: return "Google no permitió la conexión" + (code >= 0 ? " (código " + code + ")" : "") + ": " + e.getMessage();
        }
    }

    /** Call from onActivityResult when request == REQUEST. */
    static void onResult(Activity a, android.content.Intent data, Done done) {
        try {
            com.google.android.gms.auth.api.identity.AuthorizationResult r =
                    com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(a).getAuthorizationResultFromIntent(data);
            prefs(a).edit().putBoolean("enabled", true).apply();
            run(a, r.getAccessToken(), done);
        } catch (Exception e) {
            done.done(false, explain(e));
        }
    }

    /** Quiet sync (app opened, closed, task finished). Does nothing when it is off. */
    static void quiet(Activity a, Done done) {
        if (!enabled(a) || running) return;
        connect(a, false, done);
    }

    private static void run(Context context, String token, Done done) {
        if (running || token == null) { if (token == null) done.done(false, "Sin acceso a Drive."); return; }
        running = true;
        Context c = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String message;
            boolean ok;
            try {
                int changed = new DriveSync(c, token).sync();
                prefs(c).edit().putLong("last", System.currentTimeMillis()).apply();
                ok = true;
                message = changed == 0 ? "Todo al día." : "Sincronizado · " + changed + (changed == 1 ? " cambio" : " cambios");
            } catch (Exception e) {
                ok = false;
                message = "No se pudo sincronizar: " + (e.getMessage() == null ? "sin conexión" : e.getMessage());
            } finally { running = false; }
            final boolean result = ok; final String text = message;
            main.post(() -> done.done(result, text));
            // Then the videos: each clip's piece goes up from the device that has the class and down to the others.
            if (ok && !CloudMedia.busy()) new Thread(() -> CloudMedia.sync(c, token), "cloud-media").start();
        }, "drive-sync").start();
    }

    interface Token { void token(String token, String error); }

    /** A Drive access token without showing anything (for downloading one clip on demand). */
    static void token(Activity a, Token t) {
        if (!enabled(a)) { t.token(null, "La sincronización está apagada."); return; }
        com.google.android.gms.auth.api.identity.AuthorizationRequest request =
                com.google.android.gms.auth.api.identity.AuthorizationRequest.builder()
                        .setRequestedScopes(Collections.singletonList(new com.google.android.gms.common.api.Scope(SCOPE))).build();
        com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(a).authorize(request)
                .addOnSuccessListener(result -> {
                    if (result.hasResolution() || result.getAccessToken() == null) t.token(null, "Vuelve a conectar Google Drive en Ajustes.");
                    else t.token(result.getAccessToken(), null);
                })
                .addOnFailureListener(e -> t.token(null, explain(e)));
    }

    // ---------- sync ----------

    private final Context c;
    private final String token;
    private final File root;
    private int conflicts;
    private DriveSync(Context c, String token) { this.c = c; this.token = token; this.root = c.getFilesDir(); }

    /** Relative paths of everything that travels between devices. */
    private Set<String> localPaths() {
        Set<String> out = new HashSet<>();
        File[] clips = new File(root, "projects").listFiles();
        if (clips != null) for (File f : clips) if (f.getName().matches("clip_[0-9]+\\.json")) out.add("projects/" + f.getName());
        File[] docs = new File(root, "editorial").listFiles();
        if (docs != null) for (File d : docs) if (new File(d, "project.json").isFile()) out.add("editorial/" + d.getName() + "/project.json");
        if (new File(root, "folders.json").isFile()) out.add("folders.json");
        if (new File(root, PREFS_FILE).isFile()) out.add(PREFS_FILE);
        return out;
    }

    private static boolean allowed(String path) {
        return path.matches("projects/clip_[0-9]+\\.json") || path.matches("editorial/[0-9a-f]{64}/project\\.json")
                || path.equals("folders.json") || path.equals(PREFS_FILE);
    }

    int sync() throws Exception {
        exportPrefs();
        JSONObject state = readState();
        // Another Google account than last time: what this device remembers about "the cloud" belongs to the other
        // account, so nothing is deleted on either side because of it; everything is compared as new.
        String account = account();
        String before = prefs(c).getString("account", "");
        if (account != null && !before.isEmpty() && !before.equalsIgnoreCase(account)) state = new JSONObject();
        if (account != null) prefs(c).edit().putString("account", account).apply();
        Map<String, JSONObject> remote = listRemote();
        Set<String> paths = new HashSet<>(localPaths());
        paths.addAll(remote.keySet());
        paths.addAll(keys(state));
        int changed = 0;
        // A listing from Drive that came back short (a dropped page, a hiccup) must not look like "deleted on the
        // other device": if many files we had synced are suddenly missing there, nothing local is deleted this time.
        int known = 0, gone = 0;
        for (String path : keys(state)) if (allowed(path)) { known++; if (!remote.containsKey(path)) gone++; }
        boolean deletionsOk = gone <= Math.max(3, known * 3 / 10);
        for (String path : paths) {
            if (!allowed(path)) continue;
            File file = new File(root, path);
            JSONObject r = remote.get(path), s = state.optJSONObject(path);
            long local = file.isFile() ? file.lastModified() : -1;
            String remoteTime = r == null ? null : r.optString("modifiedTime");
            long remoteWhen = r == null ? 0 : r.optJSONObject("appProperties") == null ? 0
                    : Long.parseLong(r.optJSONObject("appProperties").optString("mtime", "0"));
            Action action = decide(local, remoteTime, s == null ? -1 : s.optLong("local", -1),
                    s == null ? null : s.optString("remote", null), remoteWhen, path.equals("folders.json"));
            switch (action) {
                case NONE: continue;
                case UPLOAD:
                    // Both changed and this device's version wins: the other one is kept too, never just overwritten.
                    if (r != null && s != null && !r.optString("modifiedTime").equals(s.optString("remote", null))) {
                        File other = new File(c.getCacheDir(), "sync-other");
                        // If the other version could not be kept, this one is not uploaded over it (next time).
                        boolean kept = false;
                        try { download(r.getString("id"), other); kept = History.keepFile(c, path, other, "conflicto"); if (kept) conflicts++; }
                        catch (Exception ignored) { } finally { other.delete(); }
                        if (!kept) continue;
                    }
                    r = upload(path, file, r == null ? null : r.optString("id"));
                    break;
                case DOWNLOAD:
                    // Both devices changed it: the version that loses is kept in "Papelera y versiones".
                    boolean conflict = s != null && local >= 0 && local != s.optLong("local", -1);
                    // No copy, no overwrite: if the copy can't be made (full storage...), this file waits.
                    if (local >= 0 && !History.keep(c, root, path, conflict ? "conflicto" : "reemplazado")) continue;
                    if (conflict) conflicts++;
                    download(r.getString("id"), file);
                    break;
                case MERGE:
                    File incoming = new File(c.getCacheDir(), "sync-folders.json");
                    download(r.getString("id"), incoming);
                    ProjectFolders.mergeFrom(c, incoming);
                    incoming.delete();
                    r = upload(path, file, r.getString("id"));
                    break;
                case DELETE_LOCAL:
                    if (!deletionsOk) continue;
                    // Deleted on the other device: kept here in "Papelera y versiones" before it goes.
                    if (!History.keep(c, root, path, "eliminado")) continue;
                    file.delete();
                    File parent = file.getParentFile();
                    if (path.startsWith("editorial/") && parent != null) wipe(parent);
                    state.remove(path);
                    changed++;
                    continue;
                case DELETE_REMOTE:
                    delete(r.getString("id"));
                    state.remove(path);
                    changed++;
                    continue;
            }
            changed++;
            JSONObject entry = new JSONObject();
            entry.put("local", file.lastModified());
            entry.put("remote", r.optString("modifiedTime"));
            state.put(path, entry);
        }
        writeState(state);
        importPrefs();
        if (conflicts > 0) Notices.add(c, "conflict-" + System.currentTimeMillis(), "Sincronización",
                conflicts + (conflicts == 1 ? " cambio hecho" : " cambios hechos") + " en los dos aparatos a la vez. Se guardó la otra versión en Ajustes · Papelera.", false, null);
        return changed;
    }

    private static List<String> keys(JSONObject o) {
        List<String> out = new ArrayList<>();
        for (Iterator<String> it = o.keys(); it.hasNext(); ) out.add(it.next());
        return out;
    }
    private static void wipe(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (f.isFile()) f.delete();
        dir.delete();
    }

    private JSONObject readState() {
        try { return new JSONObject(prefs(c).getString("state", "{}")); } catch (Exception e) { return new JSONObject(); }
    }
    private void writeState(JSONObject s) { prefs(c).edit().putString("state", s.toString()).apply(); }

    /** Dictionary, writing style and saved colors as one small file; rewritten only when they change. */
    private void exportPrefs() throws Exception {
        JSONObject p = new JSONObject();
        p.put("dictionary", c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE).getString("dictionary", ""));
        p.put("ownStyle", WritingStyle.own(c));
        p.put("useOwn", WritingStyle.usesOwn(c));
        p.put("colors", new JSONObject(c.getSharedPreferences("colors", Context.MODE_PRIVATE).getAll()).toString());
        File f = new File(root, PREFS_FILE);
        String text = p.toString();
        if (f.isFile() && new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).equals(text)) return;
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
    private void importPrefs() {
        try {
            File f = new File(root, PREFS_FILE);
            if (!f.isFile()) return;
            JSONObject p = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE).edit().putString("dictionary", p.optString("dictionary")).apply();
            if (p.has("ownStyle")) WritingStyle.setOwn(c, p.optBoolean("useOwn"), p.optString("ownStyle"));
            JSONObject colors = new JSONObject(p.optString("colors", "{}"));
            SharedPreferences.Editor e = c.getSharedPreferences("colors", Context.MODE_PRIVATE).edit();
            for (String k : keys(colors)) {
                Object v = colors.get(k);
                if (v instanceof Integer) e.putInt(k, (Integer) v);
                else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
                else if (v instanceof Long) e.putLong(k, (Long) v);
                else e.putString(k, String.valueOf(v));
            }
            e.apply();
        } catch (Exception ignored) { }
    }

    // ---------- Drive REST ----------

    private HttpURLConnection open(String url, String method) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setRequestMethod(method.equals("PATCH") ? "POST" : method);
        if (method.equals("PATCH")) h.setRequestProperty("X-HTTP-Method-Override", "PATCH");
        h.setRequestProperty("Authorization", "Bearer " + token);
        h.setConnectTimeout(20000);
        h.setReadTimeout(60000);
        return h;
    }
    private static String read(HttpURLConnection h) throws Exception {
        int code = h.getResponseCode();
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) out.write(b, 0, n); }
        String body = out.toString("UTF-8");
        if (code == 401) throw new java.io.IOException("la sesión de Google venció");
        if (code >= 400) throw new java.io.IOException("Drive respondió " + code);
        return body;
    }

    /** The signed-in Google account's email, or null if Drive did not say. */
    private String account() {
        try { return new JSONObject(read(open("https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)", "GET")))
                .getJSONObject("user").optString("emailAddress", null); }
        catch (Exception e) { return null; }
    }
    private Map<String, JSONObject> listRemote() throws Exception {
        Map<String, JSONObject> out = new HashMap<>();
        String page = null;
        do {
            String url = API + "?spaces=appDataFolder&pageSize=1000&fields="
                    + URLEncoder.encode("nextPageToken,files(id,name,modifiedTime,appProperties)", "UTF-8")
                    + (page == null ? "" : "&pageToken=" + URLEncoder.encode(page, "UTF-8"));
            JSONObject res = new JSONObject(read(open(url, "GET")));
            JSONArray files = res.optJSONArray("files");
            if (files != null) for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String name = f.optString("name");
                JSONObject old = out.get(name);
                // Duplicate names (two devices uploaded at once): keep the newest, remove the other.
                if (old != null) {
                    JSONObject drop = old.optString("modifiedTime").compareTo(f.optString("modifiedTime")) >= 0 ? f : old;
                    try { delete(drop.getString("id")); } catch (Exception ignored) { }
                    if (drop == old) out.put(name, f);
                } else out.put(name, f);
            }
            page = res.optString("nextPageToken", null);
            if (page != null && page.isEmpty()) page = null;
        } while (page != null);
        return out;
    }

    private JSONObject upload(String path, File file, String id) throws Exception {
        String boundary = "derash" + System.nanoTime();
        JSONObject meta = new JSONObject();
        JSONObject props = new JSONObject();
        props.put("mtime", String.valueOf(file.lastModified()));
        meta.put("appProperties", props);
        if (id == null) { meta.put("name", path); meta.put("parents", new JSONArray().put("appDataFolder")); }
        HttpURLConnection h = open(UPLOAD + (id == null ? "" : "/" + id) + "?uploadType=multipart&fields=id,name,modifiedTime,appProperties",
                id == null ? "POST" : "PATCH");
        h.setDoOutput(true);
        h.setRequestProperty("Content-Type", "multipart/related; boundary=" + boundary);
        try (OutputStream out = h.getOutputStream()) {
            out.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + meta + "\r\n--" + boundary
                    + "\r\nContent-Type: application/json\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            Files.copy(file.toPath(), out);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }
        return new JSONObject(read(h));
    }

    private void download(String id, File target) throws Exception {
        HttpURLConnection h = open(API + "/" + id + "?alt=media", "GET");
        int code = h.getResponseCode();
        if (code == 401) throw new java.io.IOException("la sesión de Google venció");
        if (code >= 400) throw new java.io.IOException("Drive respondió " + code);
        File parent = target.getParentFile();
        if (parent != null) parent.mkdirs();
        File part = new File(target.getPath() + ".sync");
        try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
            byte[] b = new byte[16384]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n);
        }
        if (!part.renameTo(target)) { target.delete(); if (!part.renameTo(target)) throw new java.io.IOException("no se pudo guardar"); }
    }

    private void delete(String id) throws Exception {
        HttpURLConnection h = open(API + "/" + id, "DELETE");
        int code = h.getResponseCode();
        if (code >= 400 && code != 404) throw new java.io.IOException("Drive respondió " + code);
    }
}
