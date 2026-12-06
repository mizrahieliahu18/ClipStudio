package com.clipstudio.local;

import android.content.Context;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * "Papelera y versiones": a copy of every project file just before sync overwrites or deletes it, and of what you
 * delete yourself. Kept on this device only (it doesn't travel), the last 8 per file and 60 days at most.
 * Restoring puts the copy back as the current one (and it syncs again).
 */
final class History {
    static final class Entry { File file; String path, why, name; long when; }

    private static File dir(Context c) { File d = new File(c.getFilesDir(), "history"); d.mkdirs(); return d; }
    private static String code(String path) { return path.replace('/', '~'); }

    /** Copies the file at {@code root/path} into the history, if it exists. */
    static void keep(Context c, File root, String path, String why) {
        File f = new File(root, path);
        if (f.isFile()) keepFile(c, path, f, why);
    }
    static void keepFile(Context c, String path, File f, String why) {
        try {
            File to = new File(dir(c), System.currentTimeMillis() + "_" + why + "_" + code(path));
            Files.copy(f.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            trim(c, path);
        } catch (Exception ignored) { }
    }
    private static void trim(Context c, String path) {
        List<Entry> mine = new ArrayList<>();
        long old = System.currentTimeMillis() - 60L * 24 * 3600 * 1000;
        for (Entry e : all(c)) { if (e.when < old) e.file.delete(); else if (e.path.equals(path)) mine.add(e); }
        for (int i = 8; i < mine.size(); i++) mine.get(i).file.delete();
    }

    /** Newest first. */
    static List<Entry> all(Context c) {
        List<Entry> out = new ArrayList<>();
        File[] files = dir(c).listFiles();
        if (files == null) return out;
        for (File f : files) {
            String[] p = f.getName().split("_", 3);
            if (p.length < 3) continue;
            Entry e = new Entry();
            try { e.when = Long.parseLong(p[0]); } catch (Exception x) { continue; }
            e.file = f; e.why = p[1]; e.path = p[2].replace('~', '/'); e.name = describe(f, e.path);
            out.add(e);
        }
        out.sort((x, y) -> Long.compare(y.when, x.when));
        return out;
    }
    /** What the file is, in words: the clip's title or the class's name. */
    private static String describe(File f, String path) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(new String(Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8));
            if (path.startsWith("projects/")) {
                String t = o.optString("clipTitle", o.optString("title", ""));
                if (t.isEmpty()) { String cap = o.optString("caption", ""); t = cap.length() > 40 ? cap.substring(0, 40) + "…" : cap; }
                return "Clip · " + (t.isEmpty() ? "sin título" : t);
            }
            if (path.startsWith("editorial/")) return "Word / folleto · " + o.optString("title", "clase");
            if (path.equals("folders.json")) return "Lista de proyectos";
        } catch (Exception ignored) { }
        return path;
    }
    /** Puts the copy back as the current file (the current one is kept in the history first). */
    static void restore(Context c, Entry e) throws Exception {
        File target = new File(c.getFilesDir(), e.path);
        if (target.isFile()) keepFile(c, e.path, target, "antes");
        target.getParentFile().mkdirs();
        Files.copy(e.file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        target.setLastModified(System.currentTimeMillis());
    }
}
