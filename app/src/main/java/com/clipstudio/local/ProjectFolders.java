package com.clipstudio.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.util.AtomicFile;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * One folder per source video: its name, thumbnail, clips, Word and folleto.
 * Clips and documents are matched to a folder by their source (YouTube id or local file).
 */
final class ProjectFolders {
    static final class Folder {
        String id, name, source;
        long created;
        String key() { return ProjectFolders.key(source); }
    }

    private static final Pattern YT = Pattern.compile("(?:v=|youtu\\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})");

    static String youtubeId(String url) {
        if (url == null) return null;
        Matcher m = YT.matcher(url);
        return m.find() ? m.group(1) : null;
    }
    static String key(String source) {
        if (source == null) return "";
        String id = youtubeId(source);
        return id != null ? "yt:" + id : source.trim();
    }
    /** Source of a clip draft: its YouTube link, or the local video it was cut from. */
    static String draftKey(Bundle state) {
        String yt = state.getString("youtube", "");
        if (!yt.isEmpty()) return key(yt);
        String origin = state.getString("origin", "");
        return key(origin.isEmpty() ? state.getString("source", "") : origin);
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "folders.json"); }

    private static List<Folder> read(Context c) {
        List<Folder> out = new ArrayList<>();
        try {
            AtomicFile f = new AtomicFile(file(c));
            if (!file(c).isFile()) return out;
            JSONArray a = new JSONArray(new String(f.readFully(), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Folder x = new Folder();
                x.id = o.getString("id"); x.name = o.getString("name"); x.source = o.getString("source");
                x.created = o.optLong("created");
                out.add(x);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static void write(Context c, List<Folder> list) throws Exception {
        JSONArray a = new JSONArray();
        for (Folder x : list) a.put(new JSONObject().put("id", x.id).put("name", x.name).put("source", x.source).put("created", x.created));
        AtomicFile f = new AtomicFile(file(c));
        FileOutputStream out = f.startWrite();
        try { out.write(a.toString().getBytes(StandardCharsets.UTF_8)); f.finishWrite(out); }
        catch (Exception e) { f.failWrite(out); throw e; }
    }

    /** Sync: both devices changed their folders; keep every project from both (same id keeps this device's name). */
    static synchronized void mergeFrom(Context c, File incoming) throws Exception {
        List<Folder> mine = read(c);
        JSONArray a = new JSONArray(new String(java.nio.file.Files.readAllBytes(incoming.toPath()), StandardCharsets.UTF_8));
        java.util.Set<String> ids = new java.util.HashSet<>(), keys = new java.util.HashSet<>();
        for (Folder f : mine) { ids.add(f.id); keys.add(f.key()); }
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Folder x = new Folder();
            x.id = o.getString("id"); x.name = o.getString("name"); x.source = o.getString("source"); x.created = o.optLong("created");
            if (ids.contains(x.id) || keys.contains(x.key())) continue;
            mine.add(x);
        }
        write(c, mine);
    }

    /** Creates the folder for this source, or renames it if it exists. */
    static synchronized Folder ensure(Context c, String source, String name) throws Exception {
        List<Folder> list = read(c);
        String k = key(source);
        for (Folder x : list) if (x.key().equals(k)) {
            if (name != null && !name.trim().isEmpty() && !name.trim().equals(x.name)) { x.name = name.trim(); write(c, list); }
            return x;
        }
        Folder x = new Folder();
        x.id = Long.toString(System.currentTimeMillis());
        x.name = name == null || name.trim().isEmpty() ? "Proyecto sin nombre" : name.trim();
        x.source = source;
        x.created = System.currentTimeMillis();
        list.add(x);
        write(c, list);
        return x;
    }

    static synchronized void rename(Context c, String id, String name) throws Exception {
        List<Folder> list = read(c);
        for (Folder x : list) if (x.id.equals(id)) x.name = name.trim();
        write(c, list);
    }

    /** All folders, newest first. Older clips and documents without a folder get one automatically. */
    static synchronized List<Folder> all(Context c, DraftStore drafts) {
        List<Folder> list = read(c);
        Set<String> known = new HashSet<>();
        for (Folder x : list) known.add(x.key());
        boolean changed = false;
        int unnamed = 1;
        for (EditorialProject.Summary p : EditorialProject.summaries(c)) {
            String k = key(p.key);
            if (k.isEmpty() || known.contains(k)) continue;
            Folder x = new Folder();
            x.id = "auto-" + Math.abs(k.hashCode());
            String title = p.title;
            x.name = title.isEmpty() || title.equals("Conferencia") ? "Conferencia " + (unnamed++) : title;
            x.source = p.key; x.created = p.folder.lastModified();
            list.add(x); known.add(k); changed = true;
        }
        // Repair: a clip that lost its class link (older versions) goes back with the clips made with it.
        Map<String, String[]> groupSource = new HashMap<>();
        Map<String, Bundle> loaded = new LinkedHashMap<>();
        for (String name : drafts.names()) { try { Bundle b = drafts.load(name); if (b != null) loaded.put(name, b); } catch (Exception ignored) { } }
        List<String> names = new ArrayList<>(loaded.keySet());
        for (String name : names) {
            try {
                Bundle s = loaded.get(name);
                if (s.getString("clipGroup", "").isEmpty()) continue;
                if (!s.getString("youtube", "").isEmpty() || !s.getString("origin", "").isEmpty())
                    groupSource.put(s.getString("clipGroup"), new String[]{s.getString("youtube", ""), s.getString("origin", "")});
            } catch (Exception ignored) { }
        }
        Set<String> used = new HashSet<>();
        for (String name : names) {
            try {
                Bundle s = loaded.get(name);
                String[] home = groupSource.get(s.getString("clipGroup", ""));
                if (home != null && s.getString("youtube", "").isEmpty() && s.getString("origin", "").isEmpty()) {
                    s.putString("youtube", home[0]);
                    if (!home[1].isEmpty()) s.putString("origin", home[1]);
                    drafts.save(name, s);
                }
                used.add(draftKey(s));
            } catch (Exception ignored) { }
        }
        for (EditorialProject.Summary p : EditorialProject.summaries(c)) used.add(key(p.key));
        // Folders the app made by itself that ended up empty go away.
        for (Iterator<Folder> it = list.iterator(); it.hasNext(); ) {
            Folder f = it.next();
            if (f.id.startsWith("auto-") && f.name.startsWith("Video ") && !used.contains(f.key())) { it.remove(); known.remove(f.key()); changed = true; }
        }
        for (String name : names) {
            try {
                Bundle s = loaded.get(name);
                String k = draftKey(s);
                if (k.isEmpty() || known.contains(k)) continue;
                Folder x = new Folder();
                x.id = "auto-" + Math.abs(k.hashCode());
                x.name = autoName(c, s, unnamed++);
                String yt = s.getString("youtube", "");
                x.source = yt.isEmpty() ? (s.getString("origin", "").isEmpty() ? s.getString("source", "") : s.getString("origin", "")) : yt;
                x.created = System.currentTimeMillis();
                list.add(x); known.add(k); changed = true;
            } catch (Exception ignored) { }
        }
        if (changed) try { write(c, list); } catch (Exception ignored) { }
        list.sort((a, b) -> Long.compare(b.created, a.created));
        return list;
    }

    /** A real name for a project the app found by itself: the video's title or file name, else the date. */
    private static String autoName(Context c, Bundle s, int n) {
        String title = s.getString("clipTitle", "").trim();
        String src = s.getString("origin", "").isEmpty() ? s.getString("source", "") : s.getString("origin", "");
        try {
            Uri u = Uri.parse(src);
            String file = null;
            if ("content".equals(u.getScheme())) try (android.database.Cursor q = c.getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (q != null && q.moveToFirst()) file = q.getString(0);
            }
            if (file == null && u.getLastPathSegment() != null && !"file".equals(u.getScheme())) file = u.getLastPathSegment();
            if (file != null && !file.matches("(?i)(clip|audio|video)[-_]?\\d.*")) return file.replaceAll("\\.[A-Za-z0-9]{2,4}$", "").replace('_', ' ').trim();
        } catch (Exception ignored) { }
        if (!title.isEmpty()) return title;
        return "Clase del " + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(new java.util.Date());
    }

    static List<String> clips(DraftStore drafts, Folder f) {
        List<String> out = new ArrayList<>();
        String k = f.key();
        for (String name : drafts.names()) {
            try { Bundle s = drafts.load(name); if (s != null && draftKey(s).equals(k)) out.add(name); }
            catch (Exception ignored) { }
        }
        Collections.sort(out);
        return out;
    }

    /** The document project for this folder; prefers one that already has the requested text. */
    static EditorialProject document(Context c, Folder f, String output) {
        EditorialProject.Summary best = null;
        for (EditorialProject.Summary p : EditorialProject.summaries(c)) {
            if (!key(p.key).equals(f.key())) continue;
            if ("brief".equals(output) ? p.brief : p.full) { best = p; break; }
            if (best == null || p.folder.lastModified() > best.folder.lastModified()) best = p;
        }
        if (best == null) return null;
        List<EditorialProject> one = EditorialProject.byFolder(c, best.folder.getName());
        return one.isEmpty() ? null : one.get(0);
    }

    /** The class of this folder while its Word is being written, when some of it can already be read. */
    static File advance(Context c, Folder f) {
        for (EditorialProject.Summary p : EditorialProject.summaries(c)) if (key(p.key).equals(f.key()) && !p.full && !Advance.sections(p.folder).isEmpty()) return p.folder;
        return null;
    }

    /** Whether the folder already has its Word (or folleto), without opening the project. */
    static boolean hasDocument(Context c, Folder f, String output) {
        for (EditorialProject.Summary p : EditorialProject.summaries(c))
            if (key(p.key).equals(f.key()) && ("brief".equals(output) ? p.brief : p.full)) return true;
        return false;
    }

    // ---------- Archivar: free the space a finished project takes, keeping everything you made ----------

    /** Files of this project that can be brought back later: clip video pieces, cloud copies, the downloaded class audio. */
    private static List<File> archivable(Context c, DraftStore drafts, Folder f) {
        List<File> out = new ArrayList<>();
        File app = c.getFilesDir();
        for (String name : clips(drafts, f)) {
            try {
                android.os.Bundle s = drafts.load(name);
                if (s == null) continue;
                String src = s.getString("source", "");
                Uri u = Uri.parse(src);
                // Only a piece downloaded from YouTube (kept with where it is in the class), never your own videos.
                boolean canComeBack = s.containsKey("segA") || CloudMedia.remote(c, name) != null;
                if ("file".equals(u.getScheme()) && u.getPath() != null && u.getPath().startsWith(app.getPath()) && canComeBack) {
                    File piece = new File(u.getPath());
                    if (piece.isFile()) out.add(piece);
                }
                CloudMedia.Local l = CloudMedia.local(c, name);
                if (l != null && CloudMedia.remote(c, name) != null) out.add(l.file);
            } catch (Exception ignored) { }
        }
        for (EditorialProject.Summary p : EditorialProject.summaries(c))
            if (key(p.key).equals(f.key())) { File audio = new File(p.folder, "conference.audio"); if (audio.isFile()) out.add(audio); }
        return out;
    }

    /** What archiving would free, in bytes. */
    static long archivableBytes(Context c, DraftStore drafts, Folder f) {
        long total = 0;
        for (File x : archivable(c, drafts, f)) total += x.length();
        return total;
    }

    /** Deletes the heavy files; on opening a clip again, its piece downloads by itself (YouTube or your Drive). */
    static synchronized long archive(Context c, DraftStore drafts, Folder f) {
        long freed = 0;
        for (String name : clips(drafts, f)) CloudMedia.archived(c, name, true);
        for (File x : archivable(c, drafts, f)) {
            long size = x.length();
            if (x.delete()) freed += size;
            File parent = x.getParentFile();
            if (parent != null && parent.getName().startsWith("clip-")) { String[] left = parent.list(); if (left == null || left.length == 0) parent.delete(); }
        }
        return freed;
    }

    static String megabytes(long bytes) {
        return bytes >= 1_000_000_000L ? String.format(java.util.Locale.US, "%.1f GB", bytes / 1e9) : Math.max(1, Math.round(bytes / 1e6)) + " MB";
    }

    /** Only the project's Word ("full") or folleto ("brief"); clips and transcription stay. */
    static synchronized void deleteDocument(Context c, Folder f, String output) throws Exception {
        for (EditorialProject.Summary p : EditorialProject.summaries(c)) if (key(p.key).equals(f.key()))
            for (EditorialProject e : EditorialProject.byFolder(c, p.folder.getName())) e.clearOutput(output);
    }

    /** Only the project's clips (and their pictures). */
    static synchronized void deleteClips(Context c, DraftStore drafts, Folder f) {
        for (String name : clips(drafts, f)) { drafts.delete(name); thumbFile(c, "clip-" + name).delete(); }
    }

    /** Deletes the folder with its clips, Word, folleto, transcripts and thumbnails. Gallery MP4s stay. */
    static synchronized void delete(Context c, DraftStore drafts, Folder f) throws Exception {
        History.startGroup();
        // The project's picture is kept beside it, so the trash shows which project it was.
        File cover = new File(c.getCacheDir(), "deleted-cover.jpg");
        try { java.nio.file.Files.copy(thumbFile(c, "folder-" + f.key()).toPath(), cover.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); } catch (Exception e) { cover.delete(); }
        try { deleteAll(c, drafts, f); }
        finally { try { History.endGroup(c, new JSONObject().put("id", f.id).put("name", f.name).put("source", f.source).put("created", f.created), cover); } catch (Exception ignored) { History.endGroup(c, null); } cover.delete(); }
    }
    /** Puts a deleted project's folder back in the list (its clips and documents come back from the trash). */
    static synchronized void bringBack(Context c, JSONObject o) throws Exception {
        if (o == null) return;
        List<Folder> list = read(c);
        for (Folder x : list) if (x.id.equals(o.getString("id"))) return;
        Folder x = new Folder(); x.id = o.getString("id"); x.name = o.getString("name"); x.source = o.getString("source"); x.created = o.optLong("created");
        list.add(x); write(c, list);
    }
    private static void deleteAll(Context c, DraftStore drafts, Folder f) throws Exception {
        for (String name : clips(drafts, f)) {
            drafts.delete(name);
            thumbFile(c, "clip-" + name).delete();
        }
        for (EditorialProject.Summary p : EditorialProject.summaries(c)) if (key(p.key).equals(f.key())) {
            History.keep(c, c.getFilesDir(), "editorial/" + p.folder.getName() + "/project.json", "eliminado");
            wipe(p.folder);
        }
        History.keep(c, c.getFilesDir(), "folders.json", "eliminado");
        thumbFile(c, "folder-" + f.key()).delete();
        List<Folder> list = read(c);
        list.removeIf(x -> x.id.equals(f.id) || x.key().equals(f.key()));
        write(c, list);
    }
    private static void wipe(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) wipe(child);
        file.delete();
    }

    // ---------- thumbnails ----------

    static File thumbFile(Context c, String id) {
        File dir = new File(c.getFilesDir(), "thumbs");
        dir.mkdirs();
        return new File(dir, id.replaceAll("[^A-Za-z0-9_-]", "_") + ".jpg");
    }

    /** Folder cover: YouTube's own thumbnail, or a frame of the local video. Blocking; call off the main thread. */
    static Bitmap cover(Context c, Folder f) {
        File cache = thumbFile(c, "folder-" + f.key());
        Bitmap cached = cache.isFile() ? BitmapFactory.decodeFile(cache.getAbsolutePath()) : null;
        if (cached != null) return cached;
        Bitmap made = null;
        String id = youtubeId(f.source);
        if (id != null) {
            for (String size : new String[]{"hqdefault", "mqdefault"}) {
                try {
                    HttpURLConnection http = (HttpURLConnection) new URL("https://i.ytimg.com/vi/" + id + "/" + size + ".jpg").openConnection();
                    http.setConnectTimeout(10000); http.setReadTimeout(15000);
                    if (http.getResponseCode() == 200) try (InputStream in = http.getInputStream()) { made = BitmapFactory.decodeStream(in); }
                    http.disconnect();
                    if (made != null) break;
                } catch (Exception ignored) { }
            }
        } else made = frame(c, f.source, 5);
        if (made != null) save(made, cache);
        return made;
    }

    /** Clip thumbnail: the frame where the clip starts. */
    static Bitmap clipCover(Context c, String name, Bundle state) {
        File cache = thumbFile(c, "clip-" + name);
        Bitmap cached = cache.isFile() ? BitmapFactory.decodeFile(cache.getAbsolutePath()) : null;
        if (cached != null) return cached;
        Bundle here = CloudMedia.forPlayback(c, name, state);
        double start = 0;
        try { start = Double.parseDouble(here.getString("start", "0")); } catch (Exception ignored) { }
        Bitmap made = frame(c, here.getString("source", ""), start + 1);
        // Framed like the clip: on the person (where the follow found them, or the one you chose), not the middle.
        if (made != null && made.getWidth() > made.getHeight()) {
            float x = state.getFloat("frameX", -1f);
            try {
                Object[] plan = Tracks.plan(c, name, state);
                FaceCrop track = plan == null ? null : Tracks.stored(c, name, (String) plan[4]);
                if (track != null) x = track.xAt(1_000_000);
            } catch (Exception ignored) { }
            if (x < 0) x = .5f;
            int w = Math.min(made.getWidth(), Math.round(made.getHeight() * 9f / 16f));
            int left = Math.max(0, Math.min(made.getWidth() - w, Math.round(x * made.getWidth() - w / 2f)));
            Bitmap cut = Bitmap.createBitmap(made, left, 0, w, made.getHeight());
            if (cut != made) { made.recycle(); made = cut; }
        }
        if (made != null) save(made, cache);
        return made;
    }

    private static Bitmap frame(Context c, String source, double seconds) {
        if (source == null || source.isEmpty()) return null;
        try (MediaMetadataRetriever r = new MediaMetadataRetriever()) {
            r.setDataSource(c, Uri.parse(source));
            Bitmap b = r.getScaledFrameAtTime((long) (seconds * 1_000_000), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 480);
            return b != null ? b : r.getFrameAtTime();
        } catch (Exception e) { return null; }
    }

    private static void save(Bitmap b, File f) {
        try (FileOutputStream out = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 85, out); }
        catch (Exception ignored) { }
    }
}
