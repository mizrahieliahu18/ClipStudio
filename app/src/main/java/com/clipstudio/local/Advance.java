package com.clipstudio.local;

import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A Word that is still being written, to be read and corrected meanwhile: a class may take two days. Only whole sections, already
 * looked over, are here. Two files, each with one writer, so the work behind and the screen never step on each other: "avance.json"
 * (the work: the sections ready and how many there will be) and "avance-mio.json" (the screen: the ones he changed). What he
 * changed goes into the finished Word exactly as he left it.
 */
final class Advance {
    private Advance() { }

    private static JSONObject read(File folder, String name) {
        try { return new JSONObject(new String(new AtomicFile(new File(folder, name)).readFully(), StandardCharsets.UTF_8)); } catch (Exception e) { return null; }
    }
    private static void write(File folder, String name, JSONObject o) throws Exception {
        AtomicFile f = new AtomicFile(new File(folder, name)); FileOutputStream out = f.startWrite();
        try { out.write(o.toString().getBytes(StandardCharsets.UTF_8)); f.finishWrite(out); } catch (Exception e) { f.failWrite(out); throw e; }
    }

    static void publish(File folder, List<String> ready, int of) throws Exception { write(folder, "avance.json", new JSONObject().put("of", of).put("ready", new JSONArray(ready))); }
    /** The Word is whole: it is read from its own place. His sections stay, for when the rest is finished later. */
    static void done(File folder) { new AtomicFile(new File(folder, "avance.json")).delete(); }
    /** Written again from the start. */
    static void clear(File folder) { done(folder); new AtomicFile(new File(folder, "avance-mio.json")).delete(); }

    /** The sections ready, his where he changed them. Empty when there is nothing to show. */
    static List<String> sections(File folder) {
        List<String> out = new ArrayList<>(); JSONObject o = read(folder, "avance.json"), mine = read(folder, "avance-mio.json"); JSONArray a = o == null ? null : o.optJSONArray("ready");
        for (int i = 0; a != null && i < a.length(); i++) out.add(mine != null && mine.has(String.valueOf(i)) ? mine.optString(String.valueOf(i)) : a.optString(i));
        return out;
    }
    static int of(File folder) { JSONObject o = read(folder, "avance.json"); return o == null ? 0 : o.optInt("of"); }
    /** His text of that section, or null when he did not touch it. */
    static String mine(File folder, int i) { JSONObject m = read(folder, "avance-mio.json"); return m == null || !m.has(String.valueOf(i)) ? null : m.optString(String.valueOf(i)); }

    static String join(List<String> sections) { StringBuilder b = new StringBuilder(); for (String s : sections) { if (b.length() > 0) b.append("\n\n"); b.append(s.trim()); } return b.toString(); }

    /** The document on the screen, changed by him: what he touched goes back to its section. {@code were}: the sections it was made of. */
    static List<String> split(List<String> were, String now) {
        String old = join(were); if (old.equals(now)) return were;
        String[] a = old.split("\n", -1), b = now.split("\n", -1); int n = were.size(); int[] end = new int[n]; // the line after each section (its blank line goes with it)
        for (int i = 0, at = 0; i < n; i++) { at += were.get(i).trim().split("\n", -1).length + 1; end[i] = i == n - 1 ? a.length : at; }
        int head = 0; while (head < a.length && head < b.length && a[head].equals(b[head])) head++;
        int tail = 0; while (tail < a.length - head && tail < b.length - head && a[a.length - 1 - tail].equals(b[b.length - 1 - tail])) tail++;
        int first = 0; while (first < n - 1 && end[first] <= head) first++;
        int last = first; while (last < n - 1 && end[last] < a.length - tail) last++;
        List<String> out = new ArrayList<>(were); int grown = b.length - a.length;
        for (int i = first; i <= last; i++) {
            // Changed in several at once ("Reemplazar todo") each keeps its lines; when lines were added too, all goes to the first: nothing is lost.
            int from = i == 0 ? 0 : end[i - 1], to = end[i];
            if (first != last && grown != 0) { from = i == first ? from : 0; to = i == first ? end[last] + grown : 0; } else if (first == last) to += grown;
            out.set(i, String.join("\n", Arrays.asList(b).subList(from, Math.max(from, to))).trim());
        }
        return out;
    }
    /** Keeps what he changed. {@code were}: the sections as they were shown. @return the sections now. */
    static List<String> keep(File folder, List<String> were, String now) throws Exception {
        List<String> all = split(were, now); JSONObject mine = read(folder, "avance-mio.json"); if (mine == null) mine = new JSONObject(); boolean any = false;
        for (int i = 0; i < all.size(); i++) if (!all.get(i).equals(were.get(i))) { mine.put(String.valueOf(i), all.get(i)); any = true; }
        if (any) write(folder, "avance-mio.json", mine); return all;
    }

    /** The class of this job, when some of it can already be read; else null. */
    static File of(android.content.Context c, JSONObject job) {
        String name = job == null ? "" : job.optString("writingFolder"); if (name.isEmpty()) return null;
        File f = new File(new File(c.getFilesDir(), "editorial"), name); return sections(f).isEmpty() ? null : f;
    }
    static String count(File folder) { return sections(folder).size() + " de " + of(folder); }
    static void open(android.app.Activity a, File folder) { a.startActivity(new android.content.Intent(a, EditorialActivity.class).putExtra("completedFolder", folder.getName())); }
    /**
     * The work ended while a paragraph was open: what he changed at the last moment goes into the finished text, in the place of what
     * that section said before. {@code was}: for each section, the texts it has had. @return the text, or null when one has no place.
     */
    static String late(File folder, String full, List<List<String>> was) {
        for (int i = 0; i < was.size(); i++) {
            String m = mine(folder, i); if (m == null || full.contains(m.trim())) continue; boolean in = false;
            for (int k = was.get(i).size() - 1; k >= 0 && !in; k--) { String old = was.get(i).get(k).trim(); if (!old.isEmpty() && full.contains(old)) { full = full.replace(old, m.trim()); in = true; } }
            if (!in) return null;
        }
        return full;
    }

    private static final String MARK = "\u2063\u2063";
    static String mark(int i) { return MARK + i + MARK; }
    /** The finished document, with his sections in their place and the marks gone. */
    static String whole(File folder, String doc) {
        String[] p = doc.split(MARK); if (p.length < 3) return doc; StringBuilder b = new StringBuilder(p[0].trim()); JSONObject mine = read(folder, "avance-mio.json");
        for (int k = 1; k + 1 < p.length; k += 2) { String s = mine != null && mine.has(p[k]) ? mine.optString(p[k]) : p[k + 1]; if (!s.trim().isEmpty()) b.append(b.length() > 0 ? "\n\n" : "").append(s.trim()); }
        return b.toString();
    }
}
