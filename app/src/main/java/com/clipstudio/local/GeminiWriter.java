package com.clipstudio.local;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Optional cloud writer. With the user's own Gemini key (Ajustes) and internet, the whole class is
 * written in one pass by a large model; any failure falls back to the on-device writer.
 * The key stays only on this phone (never synced, never in backups).
 */
final class GeminiWriter {
    private static final String[] MODELS = {"gemini-flash-latest", "gemini-3.8-flash", "gemini-2.5-flash"};
    private static final String PREFS = "gemini";

    static String key(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("key", "").trim(); }
    static void setKey(Context c, String key) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("key", key == null ? "" : key.trim()).apply();
    }

    static boolean online(Context c) {
        android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
        if (cm == null) return false;
        android.net.NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return n != null && n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    static String full(String key, String transcript, String dictionary, String style, String title) throws Exception {
        String prompt = "Redacta toda esta clase de Torá sin omitir ningún detalle. La redacción debe ser como para hacer un libro: "
                + "clara y ordenada, con cuerpo, estructura y redacción clara, sin redundancias.\n\n"
                + "Reglas:\n"
                + "- Usa solo lo que se dijo en la clase: no agregues citas, fuentes, ejemplos ni ideas que no estén.\n"
                + "- Conserva todas las enseñanzas, preguntas, respuestas, historias y ejemplos, en su orden.\n"
                + "- Corrige el habla oral (muletillas, repeticiones, frases cortadas) sin cambiar el sentido.\n"
                + "- Organiza en secciones con subtítulos en formato '## Subtítulo'. Sin tiempos ni marcas.\n"
                + "- Respeta la escritura de los términos hebreos según este diccionario (forma correcta a la derecha):\n"
                + (dictionary == null ? "" : dictionary) + "\n"
                + (style == null || style.trim().isEmpty() ? "" : "- Estilo: " + style.trim() + "\n")
                + "- Responde solo con el texto final, sin introducción ni comentarios.\n\n"
                + (title == null || title.trim().isEmpty() ? "" : "Título de la clase: " + title.trim() + "\n\n")
                + "TRANSCRIPCIÓN:\n" + transcript;
        return generate(key, prompt);
    }

    static String brief(String key, String full) throws Exception {
        return generate(key, "Con base en esta clase ya redactada, escribe un folleto semanal de una a dos páginas: "
                + "las enseñanzas centrales en orden, claras y bien redactadas, con subtítulos '## '. "
                + "No agregues nada que no esté en el texto. Responde solo con el folleto.\n\nCLASE:\n" + full);
    }

    /** Tests the key with a tiny request. */
    /**
     * Picks the best Shorts moments from a timed transcript. Returns [{start,end,title,reason}] in seconds.
     * Each one must stand alone: a clear hook at the start and a closed idea at the end.
     */
    static JSONArray pickClips(String key, String timedTranscript, int count, int maxSeconds, String focus) throws Exception {
        String prompt = "Eres editor de videos cortos (Shorts/Reels) de clases de Torá. Abajo está la transcripción con el segundo exacto "
                + "en que empieza cada frase, en formato [segundos] texto.\n\n"
                + "Elige los " + count + " mejores momentos para Shorts. Cada uno:\n"
                + "- dura entre 20 y " + maxSeconds + " segundos;\n"
                + "- empieza al inicio de una frase con algo que atrape (una pregunta, una idea fuerte, el inicio de una historia);\n"
                + "- termina cuando la idea queda cerrada, nunca a media frase ni a media explicación;\n"
                + "- se entiende solo, sin haber visto el resto de la clase;\n"
                + "- no se encima con los otros.\n"
                + (focus == null || focus.trim().isEmpty() ? "" : "- Da prioridad a este tema: " + focus.trim() + "\n")
                + "Responde SOLO con un arreglo JSON: [{\"start\": segundos, \"end\": segundos, \"title\": \"título corto y atractivo\", "
                + "\"reason\": \"por qué funciona\"}], usando los segundos de las frases.\n\nTRANSCRIPCIÓN:\n" + timedTranscript;
        String text = generate(key, prompt).trim();
        if (text.startsWith("```")) text = text.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```\\s*$", "").trim();
        int a = text.indexOf('['), b = text.lastIndexOf(']');
        if (a < 0 || b <= a) throw new java.io.IOException("Gemini no devolvió la lista de clips.");
        return new JSONArray(text.substring(a, b + 1));
    }

    /** Turns a few loose notes ("tuteo, párrafos cortos…") into clear style instructions for the writer. */
    static String improveStyle(String key, String notes) throws Exception {
        return generate(key, "Una persona quiere que una IA redacte sus clases de Torá en su propio estilo. Estas son sus notas:\n\n"
                + notes + "\n\nConviértelas en instrucciones de estilo claras y breves (máximo 8 líneas), en segunda persona, "
                + "para que una IA escriba así. No agregues ejemplos concretos, citas ni fuentes. Responde solo con las instrucciones.");
    }

    /** Validates the key instantly by listing models (no text generation, so no waiting on the model). */
    static void check(String key) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1").openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(15000);
        h.setRequestProperty("x-goog-api-key", key);
        int code;
        try { code = h.getResponseCode(); }
        catch (java.net.SocketTimeoutException e) { throw new java.io.IOException("Google no respondió. Revisa tu internet."); }
        catch (java.net.UnknownHostException e) { throw new java.io.IOException("Sin internet. Conéctate y vuelve a intentar."); }
        if (code == 200) return;
        if (code == 400 || code == 401 || code == 403) throw new java.io.IOException("La clave no es válida. Cópiala completa desde AI Studio (empieza con AIza).");
        if (code == 429) throw new java.io.IOException("Se acabó el uso gratuito de Gemini por ahora.");
        throw new java.io.IOException("Google respondió " + code + ". Intenta en un momento.");
    }
    private static volatile boolean quick;

    private static String generate(String key, String prompt) throws Exception {
        Exception last = null;
        for (String model : MODELS) {
            try { return call(key, model, prompt); }
            catch (Retry e) { last = e; }
        }
        throw last == null ? new java.io.IOException("Gemini no respondió") : last;
    }

    private static final class Retry extends java.io.IOException { Retry(String m) { super(m); } }

    private static String call(String key, String model, String prompt) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent").openConnection();
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setConnectTimeout(20000);
        h.setReadTimeout(quick ? 45000 : 600000);
        h.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        h.setRequestProperty("x-goog-api-key", key);
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                        .put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))))
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 32768));
        try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = h.getResponseCode();
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) buf.write(b, 0, n); }
        String text = buf.toString("UTF-8");
        if (code == 404) throw new Retry("modelo no disponible");
        if (code == 400 && text.contains("API_KEY")) throw new java.io.IOException("La clave de Gemini no es válida.");
        if (code == 401 || code == 403) throw new java.io.IOException("La clave de Gemini no tiene permiso.");
        if (code == 429) throw new java.io.IOException("Se acabó el uso gratuito de Gemini por ahora.");
        if (code >= 500) throw new Retry("Gemini ocupado");
        if (code >= 400) throw new java.io.IOException("Gemini respondió " + code);
        JSONObject res = new JSONObject(text);
        JSONArray candidates = res.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) throw new java.io.IOException("Gemini no devolvió texto.");
        JSONArray parts = candidates.getJSONObject(0).optJSONObject("content") == null ? null
                : candidates.getJSONObject(0).getJSONObject("content").optJSONArray("parts");
        StringBuilder out = new StringBuilder();
        if (parts != null) for (int i = 0; i < parts.length(); i++) {
            JSONObject p = parts.getJSONObject(i);
            if (p.optBoolean("thought")) continue;
            out.append(p.optString("text"));
        }
        if (out.toString().trim().isEmpty()) throw new java.io.IOException("Gemini no devolvió texto.");
        return out.toString().trim();
    }
}
