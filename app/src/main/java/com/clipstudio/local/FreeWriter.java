package com.clipstudio.local;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Opt-in free-account editorial routing. Never selects a paid OpenRouter model. */
final class FreeWriter {
    private static final String PREFS = "gemini"; // existing encrypted, excluded-from-backup preferences
    private static final String GROQ = "freeGroq", ROUTER = "freeRouter", CF = "freeCloudflare";
    static final ThreadLocal<FreeWriter> ACTIVE = new ThreadLocal<>();
    private final String groq, router, cf, account;
    private final java.util.Set<String> exhausted = new java.util.HashSet<>();
    private FreeWriter(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        groq = SecretStore.get(p, GROQ).trim();
        router = SecretStore.get(p, ROUTER).trim();
        cf = SecretStore.get(p, CF).trim();
        account = p.getString("freeCloudflareAccount", "").trim();
    }
    static FreeWriter load(Context c) { return new FreeWriter(c); }
    boolean configured() { return !groq.isEmpty() || !router.isEmpty() || (!cf.isEmpty() && account.matches("[a-fA-F0-9]{32}")); }
    static boolean ready(Context c) { return load(c).configured(); }
    static void settings(android.app.Activity c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        android.widget.LinearLayout box = new android.widget.LinearLayout(c);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = StudioUi.dp(c, 20); box.setPadding(pad, 0, pad, 0);
        android.widget.TextView info = new android.widget.TextView(c);
        info.setText("Usa exclusivamente cuentas gratuitas sin facturación, créditos ni recargas. Configura uno o varios proveedores. El texto de la clase se envía solo a los proveedores que habilites. Si configuras Groq, también se enviarán fragmentos de audio a Groq para transcribirlos. OpenRouter usa exclusivamente openrouter/free. Las claves se guardan cifradas.");
        box.addView(info);
        android.widget.EditText g = field(c, box, "Groq · clave API", SecretStore.get(p, GROQ), true);
        android.widget.EditText r = field(c, box, "OpenRouter · clave API", SecretStore.get(p, ROUTER), true);
        android.widget.EditText a = field(c, box, "Cloudflare · ID de cuenta", p.getString("freeCloudflareAccount", ""), false);
        android.widget.EditText f = field(c, box, "Cloudflare · token Workers AI", SecretStore.get(p, CF), true);
        android.widget.ScrollView scroll = new android.widget.ScrollView(c); scroll.addView(box);
        new Sheet(c).setTitle("IA gratuita · configurar proveedores").setView(scroll)
            .setNegativeButton("Cancelar", null).setPositiveButton("Guardar", (d,w) -> {
                SecretStore.put(p, GROQ, g.getText().toString().trim());
                SecretStore.put(p, ROUTER, r.getText().toString().trim());
                SecretStore.put(p, CF, f.getText().toString().trim());
                p.edit().putString("freeCloudflareAccount", a.getText().toString().trim()).apply();
            }).show();
    }
    private static android.widget.EditText field(Context c, android.widget.LinearLayout box, String label, String value, boolean secret) {
        android.widget.TextView t = new android.widget.TextView(c); t.setText(label); box.addView(t);
        android.widget.EditText e = new android.widget.EditText(c);
        e.setSingleLine(true); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
                (secret ? android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD : android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        e.setText(value); box.addView(e); return e;
    }

    String generate(String prompt) throws Exception {
        // Groq's free per-minute limit is smaller than many complete classes. Prefer the
        // long-context alternatives for long requests; preserve the intact editorial prompt.
        String[] order = prompt.length() > 12000 ? new String[]{"Cloudflare", "OpenRouter", "Groq"}
                : new String[]{"Groq", "Cloudflare", "OpenRouter"};
        java.util.ArrayList<String> errors = new java.util.ArrayList<>();
        for (String name : order) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
            if (exhausted.contains(name)) continue;
            String key, url, model;
            switch (name) {
                case "Groq": key = groq; url = "https://api.groq.com/openai/v1/chat/completions"; model = "openai/gpt-oss-120b"; break;
                case "Cloudflare": key = cf; if (!account.matches("[a-fA-F0-9]{32}")) continue;
                    url = "https://api.cloudflare.com/client/v4/accounts/" + account + "/ai/v1/chat/completions"; model = "@cf/openai/gpt-oss-120b"; break;
                default: key = router; url = "https://openrouter.ai/api/v1/chat/completions"; model = "openrouter/free";
            }
            if (key.isEmpty()) continue;
            try { return request(name, url, key, model, prompt); }
            catch (InterruptedIOException e) { if (Thread.currentThread().isInterrupted()) throw e; errors.add(name + ": tiempo agotado"); }
            catch (java.util.concurrent.CancellationException e) { throw e; }
            catch (HttpError e) { if (e.code == 401 || e.code == 403 || e.code == 402 || e.code == 429) exhausted.add(name); errors.add(name + ": HTTP " + e.code); }
            catch (Exception e) { if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada."); errors.add(name + ": respuesta incompleta o no disponible"); }
        }
        throw new IOException("IA gratuita no disponible. " + String.join("; ", errors) + ". Se conserva el avance; no se usarán modelos de pago.");
    }
    private static final class HttpError extends IOException {
        final int code; HttpError(int code) { super("HTTP " + code); this.code = code; }
    }
    private static String request(String name, String url, String key, String model, String prompt) throws Exception {
        GeminiWriter.FINISH.remove();
        JSONObject body = new JSONObject().put("model", model).put("stream", false)
            .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", prompt)));
        if ("Groq".equals(name)) {
            body.put("max_completion_tokens", Math.min(6000, Math.max(768, 6500 - prompt.length()/3)));
            body.put("reasoning_effort", "low");
        } else body.put("max_tokens", 32768);
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setInstanceFollowRedirects(false); h.setRequestMethod("POST"); h.setDoOutput(true);
        h.setConnectTimeout(20000); h.setReadTimeout(180000);
        h.setRequestProperty("Content-Type", "application/json");
        h.setRequestProperty("Authorization", "Bearer " + key);
        GeminiWriter.OPEN.add(h);
        try {
            try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = h.getResponseCode();
            if (code < 200 || code >= 300) throw new HttpError(code);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
                    buf.write(b, 0, n);
                    if (buf.size() > 8_000_000) throw new IOException("Respuesta demasiado grande.");
                }
            }
            JSONObject response = new JSONObject(buf.toString("UTF-8"));
            if (response.has("error")) throw new IOException("Error del proveedor.");
            JSONObject choice = response.getJSONArray("choices").getJSONObject(0);
            if (!"stop".equals(choice.optString("finish_reason"))) throw new IOException("Respuesta incompleta.");
            String text = choice.getJSONObject("message").optString("content", "").trim();
            if (text.isEmpty() || "null".equals(text)) throw new IOException("Respuesta vacía.");
            GeminiWriter.FINISH.set("STOP");
            java.util.function.IntConsumer progress = GeminiWriter.PROGRESS.get();
            if (progress != null) progress.accept(text.length());
            return text;
        } finally { GeminiWriter.OPEN.remove(h); h.disconnect(); }
    }
}
