package com.clipstudio.local;

import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class DraftStore {
    private final File folder;

    DraftStore(Context context) {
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
        new android.util.AtomicFile(new File(folder, name + ".json")).delete();
    }
}
