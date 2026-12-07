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
    /** True when the copy is safely made (or there was nothing to copy); false means: don't overwrite or delete. */
    static boolean keep(Context c, File root, String path, String why) {
        File f = new File(root, path);
        return !f.isFile() || keepFile(c, path, f, why);
    }
    static boolean keepFile(Context c, String path, File f, String why) {
        File to = new File(dir(c), System.currentTimeMillis() + "_" + why + "_" + code(path));
        try {
            Files.copy(f.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            if (to.length() != f.length()) { to.delete(); return false; }
        } catch (Exception e) { to.delete(); return false; }
        try { trim(c, path); } catch (Exception ignored) { }
        return true;
    }
    private static void trim(Context c, String path) {
        List<Entry> mine = new ArrayList<>();
        long old = System.currentTimeMillis() - 60L * 24 * 3600 * 1000;
        for (Entry e : all(c)) { if (e.when < old) e.file.delete(); else if (e.path.equals(path)) mine.add(e); }
        for (int i = 8; i < mine.size(); i++) mine.get(i).file.delete();
    }

    /** The clip's cover, kept beside its copy so the list can show which clip it is. */
    private static File thumb(Context c, String path) { File d = new File(dir(c), "covers"); d.mkdirs(); return new File(d, code(path) + ".jpg"); }
    static void keepCover(Context c, String path, File cover) {
        try { if (cover.isFile()) Files.copy(cover.toPath(), thumb(c, path).toPath(), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) { }
    }
    static File cover(Context c, Entry e) { File f = thumb(c, e.path); return f.isFile() ? f : null; }

    /** Newest first. */
    static List<Entry> all(Context c) {
        List<Entry> out = new ArrayList<>();
        File[] files = dir(c).listFiles();
        if (files == null) return out;
        for (File f : files) {
            if (!f.isFile()) continue;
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
        // It is back, so it leaves the list (it used to stay, and looked like a second copy).
        e.file.delete();
        if (e.path.startsWith("projects/") && e.path.endsWith(".json")) {
            String name = e.path.substring(9, e.path.length() - 5);
            File cover = cover(c, e), to = ProjectFolders.thumbFile(c, "clip-" + name);
            if (cover != null && !to.isFile()) try { Files.copy(cover.toPath(), to.toPath()); } catch (Exception ignored) { }
        }
    }
}
