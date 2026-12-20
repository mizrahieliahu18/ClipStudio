package com.clipstudio.local;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * His saved prompts (instructions for translating), each with a name, one file each in prompts/. One of them is in
 * use. Deleting one sends it to the Papelera, from where it comes back like a clip or a Word.
 */
final class Prompts {
    private Prompts() { }

    static final class Prompt { String id, name, text; }

    static File dir(Context c) { File d = new File(c.getFilesDir(), "prompts"); d.mkdirs(); return d; }
    static String path(String id) { return "prompts/" + id + ".json"; }

    static List<Prompt> all(Context c) {
        List<Prompt> out = new ArrayList<>();
        File[] files = dir(c).listFiles((d, n) -> n.endsWith(".json"));
        if (files == null) return out;
        java.util.Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
        for (File f : files) try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            Prompt p = new Prompt(); p.id = f.getName().replace(".json", ""); p.name = o.optString("name"); p.text = o.optString("text");
            out.add(p);
        } catch (Exception ignored) { }
        return out;
    }

    static void save(Context c, Prompt p) throws Exception {
        if (p.id == null) p.id = Long.toString(System.currentTimeMillis());
        JSONObject o = new JSONObject().put("name", p.name).put("text", p.text);
        Files.write(new File(dir(c), p.id + ".json").toPath(), o.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** To the Papelera first; only then off the list. */
    static void delete(Context c, Prompt p) throws Exception {
        if (!History.keep(c, c.getFilesDir(), path(p.id), "eliminado")) throw new java.io.IOException("No se pudo guardar en la papelera.");
        new File(dir(c), p.id + ".json").delete();
        if (p.id.equals(activeId(c))) setActive(c, null);
    }

    static String activeId(Context c) { return c.getSharedPreferences("translation", Context.MODE_PRIVATE).getString("activePrompt", ""); }
    static void setActive(Context c, String id) { c.getSharedPreferences("translation", Context.MODE_PRIVATE).edit().putString("activePrompt", id == null ? "" : id).apply(); }

    /** The text of the prompt in use (or the single old instructions box, if he had written there before). */
    static String activeText(Context c) {
        seed(c);
        String id = activeId(c);
        for (Prompt p : all(c)) if (p.id.equals(id)) return p.text;
        return c.getSharedPreferences("translation", Context.MODE_PRIVATE).getString("instructions", "");
    }

    /** His own prompt "Escritor editorial de Torá" comes with the app once, and is the one in use if none was chosen. */
    static void seed(Context c) {
        android.content.SharedPreferences sp = c.getSharedPreferences("translation", Context.MODE_PRIVATE);
        if (!sp.getBoolean("seededEscritor", false)) {
            try (java.io.InputStream in = c.getAssets().open("prompt_escritor.txt")) {
                Prompt p = new Prompt(); p.id = "0escritor"; p.name = "Escritor editorial de Torá";
                p.text = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
                save(c, p);
                if (activeId(c).isEmpty()) setActive(c, p.id);
                sp.edit().putBoolean("seededEscritor", true).apply();
            } catch (Exception ignored) { }
        }
        // Prueba "estilo de Eli": viene sembrada pero apagada; solo manda si Eli la elige en "Mis prompts".
        if (!sp.getBoolean("seededEli", false)) {
            try {
                Prompt p = new Prompt(); p.id = BookEliStyle.ID; p.name = BookEliStyle.NAME; p.text = BookEliStyle.PROMPT;
                save(c, p);
                sp.edit().putBoolean("seededEli", true).apply();
            } catch (Exception ignored) { }
        }
    }

    /** The title shown in the Papelera for a prompt's copy. */
    static String nameOf(File copy) {
        try { return new JSONObject(new String(Files.readAllBytes(copy.toPath()), StandardCharsets.UTF_8)).optString("name", "Prompt"); }
        catch (Exception e) { return "Prompt"; }
    }
}
