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
    private final String groq, router, cf, account, selected;
    private final java.util.Map<String,String> exhausted = new java.util.HashMap<>();
    private static final GroqBudget GROQ_BUDGET = new GroqBudget();
    private YouTubeEngine.Status status;
    void progress(YouTubeEngine.Status status) { this.status=status; }
    private FreeWriter(Context c, String selected) {
        this.selected = selected;
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        groq = SecretStore.get(p, GROQ).trim();
        router = SecretStore.get(p, ROUTER).trim();
        cf = SecretStore.get(p, CF).trim();
        account = p.getString("freeCloudflareAccount", "").trim();
    }
    static FreeWriter load(Context c) { return new FreeWriter(c, "free"); }
    static FreeWriter load(Context c, String selected) { return new FreeWriter(c, selected); }
    private boolean hasGroq() { return !groq.isEmpty(); }
    private boolean hasRouter() { return !router.isEmpty(); }
    private boolean hasCloudflare() { return !cf.isEmpty() && account.matches("[a-fA-F0-9]{32}"); }
    boolean configured() {
        switch (selected) {
            case "groq": return hasGroq();
            case "router": return hasRouter();
            case "cloudflare": return hasCloudflare();
            default: return hasGroq() || hasRouter() || hasCloudflare();
        }
    }
    boolean groqOnly() { return "groq".equals(selected) || ("free".equals(selected) && hasGroq() && !hasRouter() && !hasCloudflare()); }
    static boolean cloudMode(String mode) { return "free".equals(mode) || "groq".equals(mode) || "router".equals(mode) || "cloudflare".equals(mode); }
    static boolean ready(Context c) { return load(c).configured(); }
    static boolean available(Context c, String mode) {
        if ("phone".equals(mode)) return true;
        if ("gemini".equals(mode)) return !GeminiWriter.key(c).isEmpty();
        return cloudMode(mode) && load(c, mode).configured();
    }
    static String[] modes(Context c) {
        java.util.ArrayList<String> modes = new java.util.ArrayList<>();
        if (ready(c)) modes.add("free");
        if (available(c, "groq")) modes.add("groq");
        if (available(c, "gemini")) modes.add("gemini");
        if (available(c, "router")) modes.add("router");
        if (available(c, "cloudflare")) modes.add("cloudflare");
        modes.add("phone");
        return modes.toArray(new String[0]);
    }
    static String label(String mode) {
        switch (mode) {
            case "free": return "Automático · IA gratuita";
            case "groq": return "Groq";
            case "gemini": return "Gemini";
            case "router": return "OpenRouter";
            case "cloudflare": return "Cloudflare";
            default: return "IA del teléfono";
        }
    }
    static String summary(Context c) {
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        for (String mode : modes(c)) if (!"free".equals(mode) && !"phone".equals(mode)) names.add(label(mode));
        return names.isEmpty() ? "Agrega tus claves gratuitas" : String.join(" · ", names);
    }
    static StudioUi.Picker picker(Context c, String current, java.util.function.Consumer<String> picked) {
        String[] modes = modes(c);
        String[] labels = new String[modes.length];
        for (int i=0;i<modes.length;i++) labels[i]=label(modes[i]);
        int index=java.util.Arrays.asList(modes).indexOf(current);
        StudioUi.Picker p=new StudioUi.Picker(c,"Motor de IA",labels);
        p.setSelection(Math.max(0,index));
        picked.accept(modes[Math.max(0,index)]);
        p.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View v,int i,long id) { if(i>=0 && i<modes.length) picked.accept(modes[i]); }
            public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        return p;
    }
    static void settings(android.app.Activity c, Runnable changed) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        android.widget.LinearLayout box = new android.widget.LinearLayout(c);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = StudioUi.dp(c, 20); box.setPadding(pad, 0, pad, 0);
        android.widget.TextView info = new android.widget.TextView(c);
        info.setText("Usa exclusivamente cuentas gratuitas sin facturación, créditos ni recargas. Configura uno o varios proveedores. El texto de la clase se envía solo a los proveedores que habilites. Si configuras Groq, también se enviarán fragmentos de audio a Groq para transcribirlos. OpenRouter usa exclusivamente openrouter/free. Las claves se guardan cifradas.");
        box.addView(info);
        android.widget.EditText gemini = field(c, box, "Gemini · clave API", GeminiWriter.key(c), true);
        android.widget.EditText g = field(c, box, "Groq · clave API", SecretStore.get(p, GROQ), true);
        android.widget.EditText r = field(c, box, "OpenRouter · clave API", SecretStore.get(p, ROUTER), true);
        android.widget.EditText a = field(c, box, "Cloudflare · ID de cuenta", p.getString("freeCloudflareAccount", ""), false);
        android.widget.EditText f = field(c, box, "Cloudflare · token Workers AI", SecretStore.get(p, CF), true);
        android.widget.Button verify = new android.widget.Button(c);
        verify.setText("Comprobar claves"); StudioUi.button(verify, false); box.addView(verify);
        android.widget.TextView result = new android.widget.TextView(c); result.setTextColor(StudioUi.MUTED); box.addView(result);
        verify.setOnClickListener(v -> {
            final String gm = gemini.getText().toString().trim(), gg = g.getText().toString().trim(),
                    rr = r.getText().toString().trim(), aa = a.getText().toString().trim(), ff = f.getText().toString().trim();
            verify.setEnabled(false); result.setText("Comprobando acceso y una respuesta breve de Groq…");
            new Thread(() -> {
                java.util.ArrayList<String> checks = new java.util.ArrayList<>();
                if (!gm.isEmpty()) { try { GeminiWriter.check(gm); checks.add("Gemini: clave aceptada"); } catch (Exception e) { checks.add("Gemini: acceso no confirmado"); } }
                if (!gg.isEmpty()) checks.add(checkGroq(gg));
                if (!rr.isEmpty()) checks.add(checkAccess("OpenRouter", "https://openrouter.ai/api/v1/key", rr));
                if (!ff.isEmpty() || !aa.isEmpty()) checks.add(aa.matches("[a-fA-F0-9]{32}") && !ff.isEmpty()
                    ? checkAccess("Cloudflare", "https://api.cloudflare.com/client/v4/user/tokens/verify", ff)
                    : "Cloudflare: falta ID de cuenta o token");
                final String message = checks.isEmpty() ? "Todavía no hay claves." : String.join("\n", checks)
                    + "\nLa comprobación no garantiza cuota disponible ni permisos de generación.";
                c.runOnUiThread(() -> { if (!c.isDestroyed()) { result.setText(message); verify.setEnabled(true); } });
            }, "ai-key-check").start();
        });
        android.widget.ScrollView scroll = new android.widget.ScrollView(c); scroll.addView(box);
        new Sheet(c).setTitle("APIs de IA").setView(scroll)
            .setNegativeButton("Cancelar", null).setPositiveButton("Guardar", (d,w) -> {
                GeminiWriter.setKey(c, gemini.getText().toString().trim());
                SecretStore.put(p, GROQ, g.getText().toString().trim());
                SecretStore.put(p, ROUTER, r.getText().toString().trim());
                SecretStore.put(p, CF, f.getText().toString().trim());
                p.edit().putString("freeCloudflareAccount", a.getText().toString().trim()).apply();
                changed.run();
            }).show();
    }
    private static String checkGroq(String key) {
        try {
            String response=request("Groq","https://api.groq.com/openai/v1/chat/completions",key,"openai/gpt-oss-120b",
                    "Responde únicamente OK, sin explicaciones.",512,false,null);
            return "Groq: " + (response.trim().equalsIgnoreCase("OK")?"redacción de prueba correcta":"respondió, pero el formato de prueba no fue exacto");
        } catch(Exception e) { return "Groq: "+(e instanceof IOException?String.valueOf(e.getMessage()):"no se pudo generar una respuesta"); }
    }
    private static String checkAccess(String name, String url, String key) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setInstanceFollowRedirects(false); h.setConnectTimeout(10000); h.setReadTimeout(15000);
            h.setRequestProperty("Authorization", "Bearer " + key);
            int code = h.getResponseCode();
            return name + (code >= 200 && code < 300 ? ": acceso aceptado" : ": acceso no confirmado (HTTP " + code + ")");
        } catch (Exception e) { return name + ": no se pudo comprobar"; }
        finally { if (h != null) h.disconnect(); }
    }
    private static android.widget.EditText field(Context c, android.widget.LinearLayout box, String label, String value, boolean secret) {
        android.widget.TextView t = new android.widget.TextView(c); t.setText(label); box.addView(t);
        android.widget.EditText e = new android.widget.EditText(c);
        e.setSingleLine(true); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT |
                (secret ? android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD : android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        e.setText(value); box.addView(e); return e;
    }

    String generate(String prompt) throws Exception { return generate(prompt,false); }
    String generate(String prompt, boolean json) throws Exception {
        // Groq's free per-minute limit is smaller than many complete classes. Prefer the
        // long-context alternatives for long requests; preserve the intact editorial prompt.
        String[] order = prompt.length() > 12000 ? new String[]{"Cloudflare", "OpenRouter", "Groq"}
                : new String[]{"Groq", "Cloudflare", "OpenRouter"};
        if ("groq".equals(selected)) order = new String[]{"Groq"};
        else if ("router".equals(selected)) order = new String[]{"OpenRouter"};
        else if ("cloudflare".equals(selected)) order = new String[]{"Cloudflare"};
        java.util.ArrayList<String> errors = new java.util.ArrayList<>();
        for (String name : order) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada.");
            if (exhausted.containsKey(name)) { errors.add(name + ": " + exhausted.get(name)); continue; }
            String key, url, model;
            switch (name) {
                case "Groq": key = groq; url = "https://api.groq.com/openai/v1/chat/completions"; model = "openai/gpt-oss-120b"; break;
                case "Cloudflare": key = cf; if (!hasCloudflare()) continue;
                    url = "https://api.cloudflare.com/client/v4/accounts/" + account + "/ai/v1/chat/completions"; model = "@cf/openai/gpt-oss-120b"; break;
                default: key = router; url = "https://openrouter.ai/api/v1/chat/completions"; model = "openrouter/free";
            }
            if (key.isEmpty()) continue;
            try {
                if ("Groq".equals(name)) {
                    if (!GroqBudget.fits(prompt)) throw new IOException("La petición supera el presupuesto de Groq gratuito; se necesita dividir más el texto.");
                    int output=GroqBudget.output(prompt);
                    for(int attempt=0;;attempt++) {
                        GroqBudget.Ticket ticket=reserveGroq(GroqBudget.input(prompt)+output);
                        try {
                            return request(name,url,key,model,prompt,output,json,used->GROQ_BUDGET.actual(ticket,used));
                        } catch(HttpError e) {
                            if(e.code!=429 || attempt!=0 || e.retryAfter<0 || e.retryAfter>65)throw e;
                            waitGroq((e.retryAfter+1)*1000L);
                        }
                    }
                }
                return request(name,url,key,model,prompt,32768,false,null);
            }
            catch (InterruptedIOException e) { if (Thread.currentThread().isInterrupted()) throw e; errors.add(name + ": tiempo agotado"); }
            catch (java.util.concurrent.CancellationException e) { throw e; }
            catch (HttpError e) { if (e.code == 401 || e.code == 403 || e.code == 402 || e.code == 429) exhausted.put(name,e.getMessage()); errors.add(name + ": " + e.getMessage()); }
            catch (Exception e) { if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Redacción pausada."); errors.add(name + ": " + (e instanceof IOException ? String.valueOf(e.getMessage()) : "respuesta inválida (" + e.getClass().getSimpleName() + ")")); }
        }
        throw new IOException("IA gratuita no disponible. " + String.join("; ", errors) + ". Se conserva el avance; no se usarán modelos de pago.");
    }
    private static final class HttpError extends IOException {
        final int code, retryAfter;
        HttpError(int code, String detail, int retryAfter) { super("HTTP " + code + " · " + detail); this.code=code; this.retryAfter=retryAfter; }
    }
    private void waitGroq(long millis) throws IOException {
        long end=android.os.SystemClock.elapsedRealtime()+Math.max(0,millis);
        try {
            while (true) {
                long remain=end-android.os.SystemClock.elapsedRealtime();
                if(remain<=0)break;
                if(status!=null)status.set("Groq · límite temporal · próxima petición en "+((remain+999)/1000)+" s. Avance guardado.");
                Thread.sleep(Math.min(5000,remain));
            }
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt(); throw new InterruptedIOException("Redacción pausada.");
        }
    }
    private GroqBudget.Ticket reserveGroq(int amount) throws IOException {
        while(true){
            long delay;
            synchronized(GROQ_BUDGET){
                long now=android.os.SystemClock.elapsedRealtime();
                delay=GROQ_BUDGET.waitMillis(now,amount);
                if(delay==0)return GROQ_BUDGET.reserve(now,amount);
            }
            waitGroq(delay);
        }
    }
    private static String request(String name, String url, String key, String model, String prompt, int output, boolean json,
                                  java.util.function.IntConsumer measured) throws Exception {
        GeminiWriter.FINISH.remove();
        JSONObject body = new JSONObject().put("model", model).put("stream", false)
            .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", prompt)));
        if ("Groq".equals(name)) {
            body.put("max_completion_tokens", output);
            body.put("reasoning_effort", "low").put("reasoning_format", "hidden");
            if(json) body.put("response_format",new JSONObject().put("type","json_object"));
        } else body.put("max_tokens", output);
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setInstanceFollowRedirects(false); h.setRequestMethod("POST"); h.setDoOutput(true);
        h.setConnectTimeout(20000); h.setReadTimeout(180000);
        h.setRequestProperty("Content-Type", "application/json");
        h.setRequestProperty("Authorization", "Bearer " + key);
        GeminiWriter.OPEN.add(h);
        try {
            try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = h.getResponseCode();
            if (code < 200 || code >= 300) {
                String detail; int retryAfter=-1;
                switch (code) {
                    case 400: detail="petición rechazada o modelo no compatible"; break;
                    case 401: detail="clave inválida"; break;
                    case 402: detail="requiere saldo o facturación"; break;
                    case 403: detail="sin permiso para el modelo"; break;
                    case 413: detail="petición demasiado grande"; break;
                    case 429: detail="límite de uso alcanzado"; String after=h.getHeaderField("Retry-After"); if(after!=null && after.matches("[0-9]{1,8}")) { retryAfter=Integer.parseInt(after); detail+="; reintentar después de "+after+" s"; } break;
                    default: detail="servicio no disponible";
                }
                throw new HttpError(code, detail,retryAfter);
            }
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
            JSONObject usage=response.optJSONObject("usage");
            if(measured!=null && usage!=null)measured.accept(usage.optInt("total_tokens",0));
            if (response.has("error")) throw new IOException("Error del proveedor.");
            JSONObject choice = response.getJSONArray("choices").getJSONObject(0);
            if (!"stop".equals(choice.optString("finish_reason"))) throw new IOException("Respuesta incompleta: " + ("length".equals(choice.optString("finish_reason")) ? "límite de salida" : "final no confirmado"));
            String text = choice.getJSONObject("message").optString("content", "").trim();
            if (text.isEmpty() || "null".equals(text)) throw new IOException("Respuesta vacía.");
            GeminiWriter.FINISH.set("STOP");
            java.util.function.IntConsumer progress = GeminiWriter.PROGRESS.get();
            if (progress != null) progress.accept(text.length());
            return text;
        } finally { GeminiWriter.OPEN.remove(h); h.disconnect(); }
    }
}
