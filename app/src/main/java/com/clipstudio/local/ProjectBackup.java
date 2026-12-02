package com.clipstudio.local;

import android.content.Context;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.*;

/** Portable backup of project data, personal dictionary and referenced media, never model weights.
 * Import is staged, strictly allowlisted, and never overwrites existing named projects. */
final class ProjectBackup {
    private static final long MAX_JSON = 32L * 1024 * 1024;
    private static final long MAX_MEDIA = 32L * 1024 * 1024 * 1024;
    private static final int MAX_ENTRIES = 10000;
    private static final String MAGIC = "ClipStudio backup v1";
    private static final String PROJECT = "projects/(autosave|clip_[0-9]+)\\.json";
    private static final String MEDIA = "media/[0-9]+\\.bin";
    private static final String EDITORIAL = "editorial/[0-9a-f]{64}/(project\\.json|local\\.media|conference\\.audio)";

    static final class Summary {
        int clips, conferences, skipped, unavailable;
        String message() {
            return clips + " proyectos audiovisuales · " + conferences + " conferencias"
                    + (skipped > 0 ? " · " + skipped + " existentes omitidos" : "")
                    + (unavailable > 0 ? " · " + unavailable + " fuentes no disponibles" : "");
        }
    }

    static Summary exportAll(Context c, OutputStream destination, String dictionary,
                             YouTubeEngine.Status status) throws Exception {
        File root = c.getFilesDir();
        Summary summary = new Summary();
        Map<String,String> sources = new HashMap<>();
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(destination))) {
            zip.setLevel(1);
            putText(zip, "format.txt", MAGIC);
            putText(zip, "dictionary.txt", dictionary == null ? "" : dictionary);
            File[] clips = new File(root, "projects").listFiles();
            if (clips != null) for (File f : clips) {
                String entry = "projects/" + f.getName();
                if (!entry.matches(PROJECT)) continue;
                JSONObject data = json(f);
                String source = data.optString("source");
                if (!source.isEmpty()) {
                    String media = sources.get(source);
                    if (media == null) {
                        media = "media/" + sources.size() + ".bin";
                        Uri uri = Uri.parse(source);
                        InputStream in = null;
                        try {
                            if ("file".equals(uri.getScheme())) {
                                File file = new File(uri.getPath());
                                if (file.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) {
                                    in = new FileInputStream(file);
                                }
                            } else if ("content".equals(uri.getScheme())) {
                                in = c.getContentResolver().openInputStream(uri);
                            }
                        } catch (Exception ignored) {}
                        if (in == null) {
                            data.remove("source");
                            summary.unavailable++;
                        } else {
                            try (InputStream input = in) { putStream(zip, media, input, status); }
                            sources.put(source, media);
                            data.put("source", media);
                        }
                    } else data.put("source", media);
                }
                data.put("interrupted", false);
                putText(zip, entry, data.toString());
                summary.clips++;
            }
            File[] conferences = new File(root, "editorial").listFiles(File::isDirectory);
            if (conferences != null) for (File dir : conferences) {
                String prefix = "editorial/" + dir.getName() + "/";
                if (!(prefix + "project.json").matches(EDITORIAL)) continue;
                File state = new File(dir, "project.json");
                if (!state.isFile()) continue;
                JSONObject data = json(state);
                // The original state remains unchanged; local media travels alongside it.
                for (String name : new String[]{"local.media","conference.audio"}) {
                    File f = new File(dir,name);
                    if (f.isFile()) try (InputStream in = new FileInputStream(f)) {
                        putStream(zip, prefix + name, in, status);
                    }
                }
                if (!data.optBoolean("youtube") && !new File(dir,"local.media").isFile()
                        && !data.optBoolean("transcribed")) {
                    InputStream in = null;
                    try { in = c.getContentResolver().openInputStream(Uri.parse(data.optString("source"))); }
                    catch (Exception ignored) {}
                    if (in == null) summary.unavailable++;
                    else try (InputStream input = in) { putStream(zip,prefix+"local.media",input,status); }
                }
                putText(zip, prefix + "project.json", data.toString());
                summary.conferences++;
            }
        }
        return summary;
    }

    static Summary importAll(Context c, InputStream source, YouTubeEngine.Status status,
                             android.content.SharedPreferences preferences) throws Exception {
        File root = c.getFilesDir();
        File stage = new File(root,"restore-" + UUID.randomUUID());
        if (!stage.mkdirs()) throw new IOException("Sin espacio para restaurar.");
        Summary result = new Summary();
        try {
            Set<String> names = new HashSet<>();
            long total = 0;
            try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(source))) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    String name = entry.getName();
                    if (entry.isDirectory() || !allowed(name) || !names.add(name) || names.size() > MAX_ENTRIES) {
                        throw new IOException("Copia no válida: " + name);
                    }
                    File target = new File(stage,name);
                    if (!target.getCanonicalPath().startsWith(stage.getCanonicalPath() + File.separator)) {
                        throw new IOException("Ruta no válida.");
                    }
                    File parent = target.getParentFile();
                    if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("No se pudo preparar copia.");
                    long limit = name.endsWith(".json") || name.endsWith(".txt") ? MAX_JSON : MAX_MEDIA;
                    long written = 0;
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                        byte[] buffer = new byte[131072];
                        int n;
                        while ((n = zip.read(buffer)) != -1) {
                            written += n; total += n;
                            if (written > limit || total > MAX_MEDIA || root.getUsableSpace() < 32*1024*1024L) {
                                throw new IOException("Copia demasiado grande o sin espacio.");
                            }
                            out.write(buffer,0,n);
                        }
                    }
                    zip.closeEntry();
                    status.set("Comprobando copia · " + names.size() + " archivos");
                }
            }
            File format = new File(stage,"format.txt");
            if (!format.isFile() || !MAGIC.equals(read(format))) throw new IOException("Formato de copia no reconocido.");
            // Validate all project records and references before moving any data into the library.
            File[] clips = new File(stage,"projects").listFiles();
            if (clips != null) for (File f : clips) {
                JSONObject data = json(f);
                String media = data.optString("source");
                if (!media.isEmpty() && (!media.matches(MEDIA) || !new File(stage,media).isFile())) {
                    throw new IOException("Falta el archivo fuente de " + f.getName());
                }
                if (data.has("caption")) {
                    double a = Double.parseDouble(data.optString("start","0"));
                    double b = Double.parseDouble(data.optString("end","60"));
                    Captions.parse(data.optString("caption"),b-a);
                }
            }
            File[] conferences = new File(stage,"editorial").listFiles(File::isDirectory);
            if (conferences != null) for (File dir : conferences) {
                JSONObject data = json(new File(dir,"project.json"));
                if (!EditorialProject.projectId(data.getString("source"),data.getString("method"),
                        WhisperEngine.Model.valueOf(data.getString("model")),data.optString("language","es")).equals(dir.getName())
                        || data.optJSONArray("blocks") == null || data.optJSONArray("drafts") == null
                        || data.optJSONArray("briefs") == null) throw new IOException("Proyecto editorial no válido.");
            }
            File clipFolder = new File(root,"projects");
            File editorialFolder = new File(root,"editorial");
            clipFolder.mkdirs(); editorialFolder.mkdirs();
            File portable = new File(root,"clip-import-" + UUID.randomUUID());
            File stagedMedia = new File(stage,"media");
            if (stagedMedia.isDirectory() && !stagedMedia.renameTo(portable)) throw new IOException("No se pudo mover multimedia.");
            long id = System.currentTimeMillis();
            if (clips != null) for (File f : clips) {
                JSONObject data = json(f);
                String media = data.optString("source");
                if (!media.isEmpty()) {
                    File local = new File(portable,new File(media).getName());
                    data.put("source",Uri.fromFile(local).toString());
                } else result.unavailable++;
                File target;
                do { target = new File(clipFolder,"clip_" + id++ + ".json"); } while (target.exists());
                atomic(target,data.toString());
                result.clips++;
            }
            if (conferences != null) for (File dir : conferences) {
                File target = new File(editorialFolder,dir.getName());
                if (target.exists()) { result.skipped++; continue; }
                if (!dir.renameTo(target)) throw new IOException("No se pudo incorporar conferencia.");
                result.conferences++;
            }
            File dictionary = new File(stage,"dictionary.txt");
            if (dictionary.isFile()) {
                String old = preferences.getString("dictionary","");
                String imported = read(dictionary);
                // Preserve the current dictionary; import only new exact rules.
                LinkedHashSet<String> lines = new LinkedHashSet<>(Arrays.asList(old.split("\\r?\\n")));
                lines.addAll(Arrays.asList(imported.split("\\r?\\n")));
                lines.remove("");
                preferences.edit().putString("dictionary",String.join("\n",lines)).apply();
            }
            return result;
        } finally { delete(stage); }
    }

    private static boolean allowed(String name) {
        return name.equals("format.txt") || name.equals("dictionary.txt") || name.matches(PROJECT)
                || name.matches(MEDIA) || name.matches(EDITORIAL);
    }
    private static void putText(ZipOutputStream zip,String entry,String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_JSON) throw new IOException("Documento demasiado grande.");
        zip.putNextEntry(new ZipEntry(entry));
        zip.write(bytes);
        zip.closeEntry();
    }
    private static void putStream(ZipOutputStream zip,String entry,InputStream in,YouTubeEngine.Status status) throws IOException {
        status.set("Respaldando multimedia · " + entry);
        zip.putNextEntry(new ZipEntry(entry));
        byte[] buf = new byte[131072];
        long total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > MAX_MEDIA) throw new IOException("Archivo multimedia demasiado grande.");
            zip.write(buf,0,n);
        }
        zip.closeEntry();
    }
    private static JSONObject json(File file) throws Exception { return new JSONObject(read(file)); }
    private static String read(File f) throws IOException {
        if (!f.isFile() || f.length() > MAX_JSON) throw new IOException("Archivo de proyecto inválido.");
        try (InputStream in = new FileInputStream(f)) { return new String(in.readAllBytes(),StandardCharsets.UTF_8); }
    }
    private static void atomic(File file,String text) throws IOException {
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream out = null;
        try {
            out = atomic.startWrite();
            out.write(text.getBytes(StandardCharsets.UTF_8));
            atomic.finishWrite(out);
        } catch(IOException e) {
            if(out!=null) atomic.failWrite(out);
            throw e;
        }
    }
    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        file.delete();
    }
}
