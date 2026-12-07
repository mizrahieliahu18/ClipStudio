package com.clipstudio.local;

import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class DraftStore {
    private final File folder;
    private final Context context;
    /** Keys saved in their own fields; the rest go in the typed "x" extras. */
    private static final Set<String> FIXED = new HashSet<>(Arrays.asList("source", "start", "end", "caption", "youtube", "activeUrl",
            "clipTitle", "clipReason", "clipGroup", "openProjectName", "exportUri", "color", "style", "model", "position", "faceTracking",
            "font", "duration", "interrupted", "semanticResult", "suggestions"));

    DraftStore(Context context) {
        this.context = context.getApplicationContext();
        folder = new File(context.getFilesDir(), "projects");
        folder.mkdirs();
    }

    void save(String name, Bundle state) throws Exception {
        if (!name.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("Nombre inválido");
        JSONObject json = new JSONObject();
        for (String key : new String[]{"source", "start", "end", "caption", "youtube", "activeUrl", "clipTitle", "clipReason", "clipGroup", "openProjectName", "exportUri"}) {
            String value = state.getString(key);
            if (value != null) json.put(key, value);
        }
        for (String key : new String[]{"color", "style", "model", "position", "faceTracking", "font"}) {
            json.put(key, state.getInt(key));
        }
        json.put("duration", state.getDouble("duration"));
        json.put("interrupted", state.getBoolean("interrupted"));
        json.put("semanticResult", state.getBoolean("semanticResult"));
        JSONArray suggestions = new JSONArray();
        ArrayList<Bundle> list = state.getParcelableArrayList("suggestions");
        if (list != null) {
            for (Bundle b : list) {
                JSONObject item = new JSONObject();
                item.put("a", b.getDouble("a"));
                item.put("b", b.getDouble("b"));
                item.put("text", b.getString("text", ""));
                item.put("score", b.getDouble("score"));
                suggestions.put(item);
            }
        }
        json.put("suggestions", suggestions);
        // Everything else the editor keeps (title, speed, letter size and position, background, the class the
        // clip came from...) travels as typed extras, so nothing set in the editor is lost on reopening.
        JSONObject extras = new JSONObject();
        for (String key : state.keySet()) {
            if (FIXED.contains(key)) continue;
            Object v = state.get(key);
            String t = v instanceof String ? "s" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Float ? "f"
                    : v instanceof Double ? "d" : v instanceof Boolean ? "b" : null;
            if (t == null) continue;
            extras.put(key, new JSONArray().put(t).put(v instanceof Float ? (double) (Float) v : v));
        }
        json.put("x", extras);
        android.util.AtomicFile file = new android.util.AtomicFile(new File(folder, name + ".json"));
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (Exception e) {
            if (out != null) file.failWrite(out);
            throw e;
        }
    }

    Bundle load(String name) throws Exception {
        if (!name.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("Nombre inválido");
        android.util.AtomicFile file = new android.util.AtomicFile(new File(folder, name + ".json"));
        if (!file.getBaseFile().exists()) return null;
        JSONObject json = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
        Bundle state = new Bundle();
        for (String key : new String[]{"source", "start", "end", "caption", "youtube", "activeUrl", "clipTitle", "clipReason", "clipGroup", "openProjectName", "exportUri"}) {
            if (json.has(key)) state.putString(key, json.getString(key));
        }
        for (String key : new String[]{"color", "style", "model", "position", "faceTracking", "font"}) {
            state.putInt(key, json.optInt(key));
        }
        state.putDouble("duration", json.optDouble("duration", 0));
        state.putBoolean("interrupted", json.optBoolean("interrupted"));
        state.putBoolean("semanticResult", json.optBoolean("semanticResult"));
        JSONArray values = json.optJSONArray("suggestions");
        if (values != null && state.containsKey("activeUrl")) {
            ArrayList<Bundle> list = new ArrayList<>();
            for (int i = 0; i < values.length(); i++) {
                JSONObject item = values.getJSONObject(i);
                Bundle b = new Bundle();
                b.putDouble("a", item.getDouble("a"));
                b.putDouble("b", item.getDouble("b"));
                b.putString("text", item.optString("text"));
                b.putDouble("score", item.optDouble("score", 0));
                list.add(b);
            }
            state.putParcelableArrayList("suggestions", list);
        }
        JSONObject extras = json.optJSONObject("x");
        if (extras != null) for (Iterator<String> it = extras.keys(); it.hasNext(); ) {
            String key = it.next();
            JSONArray v = extras.optJSONArray(key);
            if (v == null || v.length() < 2 || FIXED.contains(key)) continue;
            switch (v.optString(0)) {
                case "s": state.putString(key, v.optString(1)); break;
                case "i": state.putInt(key, v.optInt(1)); break;
                case "l": state.putLong(key, v.optLong(1)); break;
                case "f": state.putFloat(key, (float) v.optDouble(1)); break;
                case "d": state.putDouble(key, v.optDouble(1)); break;
                case "b": state.putBoolean(key, v.optBoolean(1)); break;
                default: break;
            }
        }
        return state;
    }

    String[] names() {
        String[] files = folder.list((dir, name) -> name.startsWith("clip_") && name.endsWith(".json"));
        if (files == null) return new String[0];
        Arrays.sort(files, Collections.reverseOrder());
        for (int i = 0; i < files.length; i++) files[i] = files[i].substring(0, files[i].length() - 5);
        return files;
    }

    /** Removes a saved clip (its edits and subtitles). Exported MP4 files in the gallery are kept. */
    void delete(String name) {
        // Kept in "Papelera y versiones" first: a deleted clip can be brought back.
        History.keep(context, context.getFilesDir(), "projects/" + name + ".json", "eliminado");
        History.keepCover(context, "projects/" + name + ".json", ProjectFolders.thumbFile(context, "clip-" + name));
        new android.util.AtomicFile(new File(folder, name + ".json")).delete();
    }
}
