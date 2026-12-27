package com.clipstudio.local;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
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
    // Aliases follow Google's current models; Flash-Lite has the largest free daily quota, so it is the last resort.
    private static final String[] MODELS = {"gemini-flash-latest", "gemini-3.8-flash", "gemini-flash-lite-latest"};
    private static final String PREFS = "gemini";

    /** The personal key, encrypted on the phone with the Android Keystore (read once, then kept in memory). */
    private static volatile String cachedKey;
    static String key(Context c) {
        String k = cachedKey;
        if (Usage.app == null) Usage.start(c);
        if (k == null) { k = SecretStore.get(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE), "key").trim(); if (!k.isEmpty()) cachedKey = k; } // not remembered when empty: the phone may be able to read it later
        return k;
    }
    /** Saved, but the phone can't read it. */
    static boolean keyLocked(Context c) { return key(c).isEmpty() && SecretStore.locked(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE), "key"); }
    static void setKey(Context c, String key) {
        String k = key == null ? "" : key.trim(); Diag.note(k.isEmpty() ? "Se quitó la clave de Gemini en Ajustes." : "Se guardó una clave de Gemini en Ajustes.");
        SecretStore.put(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE), "key", k);
        cachedKey = k;
    }

    /** OpenRouter (MiniMax M3, free): its own key, kept like Gemini's; and which engine translates books. */
    private static volatile String cachedRouter;
    static String routerKey(Context c) {
        String k = cachedRouter;
        if (k == null) { k = SecretStore.get(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE), "router").trim(); cachedRouter = k; }
        return k;
    }
    static void setRouterKey(Context c, String key) {
        String k = key == null ? "" : key.trim();
        SecretStore.put(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE), "router", k);
        cachedRouter = k;
    }
    static final String MINIMAX = "minimax/minimax-m3:free";
    /** Free models on OpenRouter that the book can use (same key): id and the name shown. */
    static final String[][] ROUTER_MODELS = {
        {"z-ai/glm-5.3:free", "GLM 5.3"},
        {"nvidia/nemotron-3-ultra-550b-a55b:free", "Nemotron 3 Ultra"},
        {MINIMAX, "MiniMax M3"},
    };
    /** The OpenRouter model chosen for books. */
    static String routerModel(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("routerModel", MINIMAX); }
    static void setRouterModel(Context c, String id) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("routerModel", id).apply(); }
    static String routerName(String id) { for (String[] m : ROUTER_MODELS) if (m[0].equals(id)) return m[1]; return id; }
    /** Set on the book thread for "Mezcla": the OpenRouter key; Gemini and that model each translate, then Gemini merges. */
    static final ThreadLocal<String> MIX = new ThreadLocal<>();
    /** Set on the book thread: says on screen what is being waited for ("Nemotron está traduciendo…"). */
    static final ThreadLocal<java.util.function.Consumer<String>> PHASE = new ThreadLocal<>();
    private static void phase(String what) { java.util.function.Consumer<String> p = PHASE.get(); if (p != null) p.accept(what); }
    /** Set on the book thread with ROUTER: which OpenRouter model. */
    static final ThreadLocal<String> ROUTER_MODEL = new ThreadLocal<>();
    /** "gemini" or "minimax": the engine that translates books. */
    static String bookEngine(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("bookEngine", "gemini"); }
    static void setBookEngine(Context c, String e) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("bookEngine", e).apply(); }
    /** Set on the book thread when MiniMax translates: its OpenRouter key. */
    static final ThreadLocal<String> ROUTER = new ThreadLocal<>();

    /** One request to MiniMax M3 through OpenRouter (same prompt and instructions as Gemini). */
    private static String callRouter(String key, String prompt) throws Exception {
        try { return callRouterOnce(key, prompt); } catch (java.net.SocketTimeoutException e) { throw slow(e); }
    }
    /** A server that never answered is not a pause: it becomes an ordinary "try again" (a timeout is an
     *  InterruptedIOException, which every loop treats as the user pausing, so the whole job used to fail). */
    private static java.io.IOException slow(java.net.SocketTimeoutException e) throws java.io.InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw e;
        return new Turns.Refused("El servidor tardó demasiado en contestar.");
    }
    private static String callRouterOnce(String key, String prompt) throws Exception {
        JSONArray msgs = new JSONArray();
        if (SYSTEM.get() != null) msgs.put(new JSONObject().put("role", "system").put("content", SYSTEM.get()));
        msgs.put(new JSONObject().put("role", "user").put("content", prompt));
        String model = ROUTER_MODEL.get() != null ? ROUTER_MODEL.get() : MINIMAX;
        String name = routerName(model);
        JSONObject body = new JSONObject().put("model", model).put("messages", msgs)
                .put("temperature", TEMP.get() != null ? TEMP.get() : 0.7).put("max_tokens", 32768);
        HttpURLConnection h = (HttpURLConnection) new URL("https://openrouter.ai/api/v1/chat/completions").openConnection();
        // 5 minutes at most: a saturated free server used to hold the book for a quarter of an hour per try.
        h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(20000); h.setReadTimeout(300000);
        h.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        h.setRequestProperty("Authorization", "Bearer " + key);
        h.setRequestProperty("X-Title", "Derashtudio");
        OPEN.add(h);
        try {
            try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) buf.write(b, 0, n); }
            String text = buf.toString("UTF-8");
            if (code == 401 || code == 403) throw new java.io.IOException("La clave de OpenRouter no es válida.");
            if (code == 429) throw new Turns.Refused("Límite de solicitudes gratis de " + name + " (OpenRouter).");
            // OpenRouter's own words, so the cause is clear (a model with no free server, a privacy setting…).
            if (code == 404) throw new java.io.IOException("OpenRouter no encontró dónde correr " + name + " gratis: " + routerMessage(text));
            if (code >= 500) throw new Turns.Refused(name + " ocupado");
            if (code >= 400) throw new java.io.IOException("OpenRouter respondió " + code + ": " + text.substring(0, Math.min(200, text.length())));
            JSONObject res = new JSONObject(text);
            if (res.has("error")) throw new Turns.Refused(name + " ocupado: " + routerMessage(text));
            JSONArray ch = res.optJSONArray("choices");
            if (ch == null || ch.length() == 0) throw new Turns.Refused(name + " no devolvió texto");
            JSONObject c0 = ch.getJSONObject(0);
            FINISH.set("length".equals(c0.optString("finish_reason")) ? "MAX_TOKENS" : "STOP");
            String out = c0.optJSONObject("message") == null ? "" : c0.getJSONObject("message").optString("content", "");
            // Some models put their thinking between <think> tags: only the answer stays.
            out = out.replaceAll("(?s)<think>.*?</think>", "").trim();
            if (out.isEmpty()) throw new Turns.Refused(name + " no devolvió texto");
            return out;
        } finally { OPEN.remove(h); }
    }
    /**
     * "Mezcla": the same block translated by Gemini and by the OpenRouter model, then Gemini writes the final version
     * taking, paragraph by paragraph, what each did best. Same instructions and output format as a normal block.
     */
    private static String mixed(String key, String prompt) throws Exception {
        String routerKey = MIX.get();
        MIX.remove();
        try {
            String name = routerName(ROUTER_MODEL.get() != null ? ROUTER_MODEL.get() : MINIMAX);
            phase("Gemini está traduciendo (1 de 3)");
            String a = generateBest(key, prompt);
            String b;
            phase(name + " está traduciendo (2 de 3)");
            ROUTER.set(routerKey);
            try { b = callRouter(routerKey, prompt); }
            catch (java.io.InterruptedIOException e) { throw e; }
            catch (Exception e) {
                // The free server is full or does not answer: this block stays with Gemini's version (nothing stops).
                Diag.note(name + " no respondió en la mezcla; se queda la versión de Gemini. " + e.getMessage());
                BEST_USED.set(BEST_USED.get());
                return a;
            } finally { ROUTER.remove(); }
            phase("Mezclando lo mejor de los dos (3 de 3)");
            String merge = prompt + "\n\n=====\nYA HAY DOS TRADUCCIONES DE ESTAS MISMAS PÁGINAS, hechas por dos traductores distintos. Cada una acierta en partes distintas: "
                    + "a veces una entendió mejor la idea del hebreo y la otra no; a veces una suena más natural y fluida, como escribe el autor.\n"
                    + "Tu trabajo: escribe la versión FINAL, párrafo por párrafo. En cada párrafo toma el sentido de la que entendió bien el hebreo (compruébalo contra el hebreo de arriba) "
                    + "y la redacción de la que suena más como el autor (su manual, sus correcciones y sus ejemplos de arriba). Puedes combinar frases de las dos y pulir, pero sin agregar ni quitar contenido. "
                    + "Respeta EXACTAMENTE el formato de salida que se pidió arriba (marcadores de página, subtítulos, línea de glosario).\n\n"
                    + "TRADUCCIÓN A:\n" + a + "\n\nTRADUCCIÓN B:\n" + b;
            String out = generateBest(key, merge);
            BEST_USED.set("mezcla:" + name);
            return out;
        } finally { MIX.set(routerKey); }
    }
    private static String routerMessage(String text) {
        try { JSONObject e = new JSONObject(text).optJSONObject("error"); if (e != null) return e.optString("message", text); } catch (Exception ignored) { }
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    static boolean online(Context c) {
        android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
        if (cm == null) return false;
        android.net.NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return n != null && n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    static String full(String key, String transcript, String dictionary, String style, String title) throws Exception {
        return full(key, transcript, dictionary, style, title, "es");
    }

    static String full(String key, String transcript, String dictionary, String style, String title, String language) throws Exception {
        return full(key, transcript, dictionary, style, title, language, "");
    }

    static String full(String key, String transcript, String dictionary, String style, String title, String language, String plan) throws Exception {
        if ("es".equals(language)) {
            String editorial = EditorialProtocol.RULES
                    + "\nDiccionario de grafía (no fuente de hechos):\n" + (dictionary == null ? "" : dictionary)
                    + "\nPreferencias de estilo, subordinadas al protocolo: " + (style == null ? "" : style)
                    + "\nTítulo original: " + (title == null ? "" : title)
                    + "\nMapa de contenido verificado (guía de cobertura, no fuente independiente):\n" + plan
                    + "\n\nTRANSCRIPCIÓN ORIGINAL:\n" + transcript;
            return EditorialProtocol.checked(generate(key, editorial), FINISH.get());
        }
        String prompt = "Redacta toda esta clase de Torá sin omitir ningún detalle. Escribe en " + ClassLanguage.word(language) + ", el idioma de la clase. La redacción debe ser como para hacer un libro: "
                + "clara y ordenada, con cuerpo, estructura y redacción clara, sin redundancias.\n\n"
                + "Reglas:\n"
                + "- Usa solo lo que se dijo en la clase: no agregues citas, fuentes, ejemplos ni ideas que no estén.\n"
                + "- Conserva todas las enseñanzas, preguntas, respuestas, historias y ejemplos, en su orden.\n"
                + "- Corrige el habla oral (muletillas, repeticiones, frases cortadas) sin cambiar el sentido.\n"
                + "- Organiza en secciones con subtítulos en formato '## Subtítulo'. Sin tiempos ni marcas.\n"
                + FORMAT
                + "- Respeta la escritura de los términos hebreos según este diccionario (forma correcta a la derecha):\n"
                + (dictionary == null ? "" : dictionary) + "\n"
                + (style == null || style.trim().isEmpty() ? "" : "- Estilo: " + style.trim() + "\n")
                + "- Responde solo con el texto final, sin introducción ni comentarios.\n\n"
                + (title == null || title.trim().isEmpty() ? "" : "Título de la clase: " + title.trim() + "\n\n")
                + "TRANSCRIPCIÓN:\n" + transcript;
        return generate(key, prompt);
    }

    /** One page of a Hebrew book, translated into Spanish in his editorial voice, then the terms it used. */
    static String translatePage(String key, String hebrew, String glossary, String dictionary, String style, String before) throws Exception {
        return translatePage(key, hebrew, glossary, dictionary, style, before, "");
    }
    static String translatePage(String key, String hebrew, String glossary, String dictionary, String style, String before, String mine) throws Exception {
        boolean own = mine != null && !mine.trim().isEmpty();
        // A writer, not a word-for-word translator (the first pages came out stiff and half in Hebrew).
        String prompt = (own ? "Sigue tus instrucciones de sistema: mandan sobre todo lo de abajo.\n" : "")
                + "Escribe en español esta página de un libro de Torá en hebreo, como un autor que escribe directamente en español para lectores de México y Latinoamérica: "
                + "entiende cada idea y redáctala con frases naturales, conectores y ritmo, nunca palabra por palabra ni con el orden del hebreo. "
                + "Completa y en su orden: cada idea de la página, sin omitir ni inventar nada. "
                + "Los Pesukim, Midrashim y frases del Talmud citados en hebreo o arameo se TRADUCEN al español entre comillas (nunca transliterados), con su fuente entre corchetes en fonética, por ejemplo [Bamidbar 1, 1] o [Shabat 88B]. "
                + "Palabras hebreas comunes van en español: adam = la persona o el hombre, ger tzedek = converso, kohen gadol = Kohen Gadol, Kedushá = santidad, etc. "
                + "Solo quedan en hebreo los términos que el lector usa así (Hashem, Rab, Pasuk, Shabat, Bet Hamidrash, Jajamim, Teshubá, Mitzvot, Tzadik), en *cursiva* si son transliteración, y sin agregarles \"bendito sea Él\". "
                + "Los subtítulos del original van solos en su línea con ## delante. Conserva los números y los párrafos del original. "
                + "Nombres propios en la fonética del lector, nunca la forma castellana: Moshé (no Moisés), Aharón, Yaakob, Itzjak, Abraham Abinu, David Hamelej. "
                + "Toda pregunta lleva ¿ al inicio y toda exclamación ¡ al inicio. "
                + "Comillas dobles rectas. Sin punto y coma, guiones ni rayas. "
                + "\nGlosario del libro (para que un término se traduzca igual en todo el libro; si una entrada es una transliteración literal, tradúcela mejor):\n" + (glossary == null ? "" : glossary)
                + "\nDiccionario del lector (grafías):\n" + (dictionary == null ? "" : dictionary)
                + "\nPreferencias de estilo: " + (style == null ? "" : style)
                + (before == null || before.isEmpty() ? "" : "\nÚltimo párrafo ya traducido (solo para continuar con naturalidad; no lo repitas):\n" + before)
                + "\n\nResponde con la traducción y, al final, una línea que empiece con GLOSARIO: con los términos hebreos importantes de esta página "
                + "y cómo los tradujiste, así: término hebreo = traducción; término hebreo = traducción"
                + (own ? "\n\nRECUERDA: sigue al pie de la letra tus instrucciones de sistema (escritor, no traductor literal; terminología y puntuación obligatorias). "
                        + "La única excepción a \"solo el texto final\" es la línea GLOSARIO: al final." : "")
                + "\n\nPÁGINA EN HEBREO:\n" + hebrew;
        // His prompt goes as the system instruction (Gemini follows it more than text inside the message).
        if (own) SYSTEM.set(mine.trim());
        try {
            // Only Gemini translates: Gemma's Spanish from Hebrew came out choppy. Out of Gemini, the book waits.
            return EditorialProtocol.checked(generate(key, prompt, false), FINISH.get());
        } finally { SYSTEM.remove(); }
    }

    /**
     * Second pass of a translated page, with no Hebrew in front: only the Spanish draft, rewritten as a writer would.
     * The Hebrew word order no longer pulls on the sentences, so they read as ideas, not word after word.
     */
    static String rewriteAsWriter(String key, String draft, String before, String mine) throws Exception {
        String own = mine == null || mine.trim().isEmpty() ? "Eres escritor y editor profesional de libros de Torá en español." : mine.trim();
        String prompt = "Este es el borrador de una página, traducido del hebreo. Está correcto en contenido pero suena a traducción: frases pegadas al hebreo, palabras sueltas sin hilo. "
                + "Reescríbelo como lo escribiría un autor que piensa en español: entiende cada idea y su razonamiento, y exprésalo con frases completas, conectores lógicos (porque, por eso, sin embargo, es decir, así), "
                + "transiciones entre párrafos y ritmo natural. Que el lector siga el argumento, no palabras. "
                + "Puedes reordenar las palabras dentro de cada oración, unir o partir oraciones y aclarar con naturalidad lo que el hebreo daba por entendido. "
                + "NO agregues enseñanzas, historias, fuentes ni datos, NO quites ninguna idea, conserva cada fuente entre corchetes, cada cita entre comillas, los números y los subtítulos con ##. "
                + "Responde solo con la página reescrita."
                + (before == null || before.isEmpty() ? "" : "\n\nCÓMO TERMINA LA PÁGINA ANTERIOR (para enlazar, no la repitas):\n" + before)
                + "\n\nBORRADOR:\n" + draft;
        SYSTEM.set(own); TEMP.set(0.7);
        try { return EditorialProtocol.checked(generate(key, prompt, false), FINISH.get()); }
        finally { SYSTEM.remove(); TEMP.remove(); }
    }

    /**
     * Up to four pages in one request, so Gemini follows the argument across them. Its instructions: understand,
     * draft, check the draft against a list of the usual faults (word for word, lost logic, untranslated quotes,
     * wrong names) and hand over only the corrected version, page by page between markers.
     */
    /**
     * His lexicon, from his own Hebrew → Spanish paragraphs: the expressions he always renders the same way (connectors,
     * formulas that open a quote or an idea, terms), each with his exact words. One line each: HEBREO => ESPAÑOL.
     */
    static String lexiconFrom(String key, String pairs) throws Exception {
        String prompt = "Estos son párrafos reales de un libro de Torá: el original en hebreo y la traducción publicada por su autor, un traductor editorial.\n"
                + "Saca su LÉXICO: las expresiones hebreas (de 1 a 8 palabras) que tienen una forma propia de él en español y que se repiten en libros de Torá: "
                + "conectores y transiciones (וזו כונת, ונמצא, והנה, ולכאורה…), fórmulas que abren una cita, una pregunta o una explicación, giros, y términos con su grafía.\n"
                + "REGLAS:\n- El español debe estar tal cual, palabra por palabra, en la traducción del autor (cópialo exacto, sin cambiar nada).\n"
                + "- El hebreo, tal como aparece en el original (sin nikud).\n- Nada de nombres propios sueltos ni frases que solo sirven en ese párrafo.\n"
                + "- Hasta 40 líneas. Una por línea, así: HEBREO => ESPAÑOL. Nada más: sin numerar, sin comentarios.\n\n" + pairs;
        String mix = MIX.get(); MIX.remove(); // only Gemini builds it
        Boolean think = THINK_HIGH.get(); THINK_HIGH.remove(); // copying expressions needs no long thinking
        try { return generateBest(key, prompt); } finally { if (mix != null) MIX.set(mix); if (think != null) THINK_HIGH.set(think); }
    }

    /** A request of a book ({@link BookWays}); {@code mine}: his own instructions, sent first ("" = none). */
    static String write(String key, String prompt, String mine) throws Exception {
        if (mine != null && !mine.trim().isEmpty()) SYSTEM.set(mine.trim());
        try { return EditorialProtocol.checked(generateBest(key, prompt), FINISH.get()); }
        finally { SYSTEM.remove(); }
    }

    /** The last hand over a text already in Spanish ({@link AuthorVoice#prompt}): Flash only, one engine, thinking as much as it can: how it reads is decided here. */
    static String lastHand(String key, String prompt, String mine) throws Exception {
        String mix = MIX.get(); MIX.remove();
        Boolean think = THINK_HIGH.get(); THINK_HIGH.set(true);
        String[] only = ONLY.get(); if (only == null) ONLY.set(BOOK_MODELS);
        String used = BEST_USED.get();
        if (mine != null && !mine.trim().isEmpty()) SYSTEM.set(mine.trim());
        TEMP.set(0.6);
        try { return EditorialProtocol.checked(generateBest(key, prompt), FINISH.get()); }
        finally {
            SYSTEM.remove(); TEMP.remove(); if (mix != null) MIX.set(mix); if (think != null) THINK_HIGH.set(think); else THINK_HIGH.remove(); if (only == null) ONLY.remove();
            if (used != null) BEST_USED.set(used); // the page keeps the name of the model that translated it
        }
    }
    /** Good prose needs these: Flash-Lite writes word for word, and Pro is not in the free tier. */
    // Each one has its own free requests a day (20 on 22 Dec 2026), and when one is full the next answers. A key without one of them goes on to the next.
    // Helium took Hydrogen's place on 18 Dec 2026 and is free too: twenty more a day, and the best of the four.
    static final String[] BOOK_MODELS = {"gemini-helium", "gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.6-flash"};


    /** The answer split back into its pages by the markers; null when the count does not match. */
    static String[] pagesOf(String answer, int count) {
        String[] parts = answer.split("(?m)^\\s*=+\\s*P[ÁA]GINA\\s*\\d+\\s*=+\\s*$");
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String p : parts) if (!p.trim().isEmpty()) out.add(p.trim());
        if (count == 1 && out.size() == 1) return new String[]{out.get(0)};
        return out.size() == count ? out.toArray(new String[0]) : null;
    }

    /** The strongest model the free key allows first; a model out of its day's allowance is skipped until tomorrow. */
    static final String[] BEST = {"gemini-pro-latest", "gemini-flash-latest", "gemini-3.8-flash", "gemini-flash-lite-latest"};
    /** Books: only these models (set on the translating thread). Pro only: the smaller ones translate word for word. */
    static final ThreadLocal<String[]> ONLY = new ThreadLocal<>();
    /** Set on the book thread: Gemini 3 Flash thinks at its highest level before translating. */
    static final ThreadLocal<Boolean> THINK_HIGH = new ThreadLocal<>();
    /** The model that wrote the last answer on this thread (for the book: which model translated each page). */
    static final ThreadLocal<String> BEST_USED = new ThreadLocal<>();
    private static String generateBest(String key, String prompt) throws Exception {
        if (MIX.get() != null) return mixed(key, prompt);
        if (ROUTER.get() != null) {
            String r = callRouter(ROUTER.get(), prompt);
            String m = ROUTER_MODEL.get() != null ? ROUTER_MODEL.get() : MINIMAX;
            BEST_USED.set(m); return r;
        }
        String[] who = ONLY.get() != null ? ONLY.get() : BEST; boolean mine = Boolean.TRUE.equals(CLASS.get()); Go go = (k, model) -> { String r = call(k, model, prompt); BEST_USED.set(model); return r; };
        // A class is written by the best ones: with his credit there, the last of the four (it gave 10 of the 23 answers behind "ELUL 3.0") is only asked when that fails too.
        if (mine && (who == BOOK_MODELS || who == NARRATORS) && Usage.app != null && Credit.ready(Usage.app, who == NARRATORS)) try { return asked(key, who == NARRATORS ? NARRATORS : Credit.MODELS, true, true, go); } catch (Turns.Refused e) { Diag.note("Sin los mejores para escribir: " + e.getMessage()); }
        return asked(key, who, mine, false, go);
    }
    /** Set on the thread that writes a class: only that may use his {@link Credit}. A whole book would finish it in a few pages. */
    static final ThreadLocal<Boolean> CLASS = new ThreadLocal<>();
    /** While a request is paid: it goes with the other key, and it is not one of the free ones. */
    private static final ThreadLocal<Boolean> PAYING = new ThreadLocal<>();
    private interface Go { String to(String key, String model) throws Exception; }
    /** The free Geminis; and for a class, when they were full twice in a row or have nothing left today, his credit. */
    private static String asked(String key, String[] models, boolean credit, Go go) throws Exception { return asked(key, models, credit, false, go); }
    /** {@code now}: the credit goes in the first time none of the free ones could. */
    private static String asked(String key, String[] models, boolean credit, boolean now, Go go) throws Exception {
        try { return Turns.ask(models, model -> go.to(key, model)); }
        catch (Turns.Refused e) {
            String m = String.valueOf(e.getMessage()); android.content.Context c = Usage.app;
            if (!credit || c == null || !(now || m.startsWith(DAILY) || m.startsWith(Turns.BUSY) && Turns.times(models) >= 2) || !Credit.ready(c, models == NARRATORS)) throw e;
            PAYING.set(true);
            try {
                for (String model : models == NARRATORS ? NARRATORS : Credit.MODELS) try { return go.to(Credit.key(c), model); } catch (Turns.Refused x) { Diag.note("Crédito, " + model + ": " + x.getMessage()); }
                Credit.rest(c, 2 * 60_000L, null);
            } catch (Denied x) { if (!x.getMessage().contains("clave")) throw e; Credit.rest(c, 24 * 60 * 60_000L, "Google no aceptó la clave de tu crédito. Revísala en Ajustes.");
            } catch (java.io.InterruptedIOException x) { throw x;
            } catch (java.io.IOException x) {
                if (!String.valueOf(x.getMessage()).endsWith(" 402")) throw x;
                Credit.rest(c, 12 * 60 * 60_000L, "Se acabó el saldo de tu cuenta de Google. Las clases vuelven a esperar a lo gratis.");
            } finally { PAYING.remove(); }
            throw e;
        }
    }

    /**
     * What a class is written with: the same Geminis and the same time to think as the books. With none of them free it says so
     * and the class waits ({@link EditorialProject}). Up to 1.9.73 the ones in reserve wrote it instead: on 23-12-2026 a whole
     * class came out with quotes nobody said and the same paragraph three times, worse than the Word it replaced.
     */
    private static String good(String key, String prompt) throws Exception { return good(key, prompt, BOOK_MODELS); }
    private static String good(String key, String prompt, String[] models) throws Exception {
        Boolean think = THINK_HIGH.get(); String[] only = ONLY.get(); String mix = MIX.get(); THINK_HIGH.set(true); ONLY.set(models); MIX.remove();
        try {
            for (int go = 0; ; go++) try { return generateBest(key, prompt); }
            catch (Turns.Refused e) {
                if (!patient(e, models, go)) throw e; // the class rests and comes back alone
            }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new java.io.InterruptedIOException("Redacción pausada."); }
        finally { if (think != null) THINK_HIGH.set(think); else THINK_HIGH.remove(); if (only != null) ONLY.set(only); else ONLY.remove(); if (mix != null) MIX.set(mix); }
    }

    /** Who tells a class best, in order. Tried with a real one (27-12-2026): this one, thinking less, gave the voice he chose; with all the time to think it did not even finish.
     * Only this one: that same night it was full, the credit of the day was gone, and the last of four wrote "La energía 3.0" without following what it was told. Without it the class waits. */
    static final String[] NARRATORS = {"gemini-4-hydrogen"};
    private static final ThreadLocal<Boolean> NARRATING = new ThreadLocal<>();
    /** A part of the chapter, told ({@link ClassPlan}). */
    static String told(String key, String prompt) throws Exception { NARRATING.set(true); try { return EditorialProtocol.checked(good(key, prompt, NARRATORS), FINISH.get()); } finally { NARRATING.remove(); } }

    /** What the whole class teaches, idea by idea ({@link ClassWays}). */
    static String ideas(String key, String prompt) throws Exception { return EditorialProtocol.checked(good(key, prompt), FINISH.get()); }

    /** One stretch of the class, written up on its own: only this stretch is in front of Gemini. */
    static String section(String key, String stretch, String dictionary, String style, String title, int index, int total, String before, String ideas, String sources) throws Exception {
        String prompt = EditorialProtocol.RULES
                + "\nPrimero entiende el fragmento: qué se pregunta, qué se responde, con qué se prueba y a dónde lleva. Luego escríbelo como se dice en un libro, nunca con el orden ni las vueltas de quien habla: que cada idea lleve a la siguiente, que la pregunta se prepare y la respuesta se explique.\n"
                + AuthorVoice.EXAMPLE + "\n" + ClassWays.PAGE
                + "\nESTA ES LA SECCIÓN " + (index + 1) + " DE " + total + " DE LA CLASE. Redacta SOLO lo que dice este fragmento, completo" + (ideas.isEmpty() ? " y en su orden. " : ". ")
                + "No agregues nada que no esté en él: ni historias, ni personas, ni fuentes, ni conclusiones de otras partes. "
                + ClassWays.CARE
                + ((index == 0 ? "Empieza con un subtítulo. " : "No pongas introducción: continúa el capítulo. ") + "Pon un subtítulo donde empieza otro tema, no más de dos en este fragmento. "
                + "Lo hablado fueron " + ClassWays.words(stretch) + " palabras; escrito en un libro queda en unas " + ClassWays.size(stretch) + ". Si te pasas, no son ideas: es la forma de hablar. "
                + (index + 1 == total ? "" : "No cierres el capítulo ni pongas conclusión: sigue otra sección. "))
                + "\nDiccionario de grafía (no fuente de hechos):\n" + (dictionary == null ? "" : dictionary)
                + "\nPreferencias de estilo, subordinadas al protocolo (no son fuente de hechos): " + (style == null ? "" : style)
                + "\nTítulo de la clase: " + (title == null ? "" : title)
                + (before == null || before.isEmpty() ? "" : "\nÚltimo párrafo ya redactado (solo para continuar con naturalidad; no lo repitas):\n" + before)
                + (ideas.isEmpty() ? "" : "\n" + ideas)
                + (sources.isEmpty() ? "" : "\n" + sources)
                // With the ideas there, what was said is not shown: next to it Gemini writes it as it was spoken ({@link ClassWays}).
                + (ideas.isEmpty() ? "\n\nFRAGMENTO DE LA TRANSCRIPCIÓN:\n" + stretch : "");
        return EditorialProtocol.checked(good(key, prompt), FINISH.get());
    }
    /** The section again, without the way of speaking. */
    static String tighter(String key, String written, int most) throws Exception { return EditorialProtocol.checked(good(key, ClassWays.tighter(written, most)), FINISH.get()); }

    /** How the text may be marked: the Word turns *x* into italics; nothing else should appear as symbols. */
    static final String FORMAT = "- Formato: solo '## ' para subtítulos y *asteriscos* para cursiva de palabras en hebreo transliterado (*Tov*). "
            + "No uses ###, negritas, listas con guiones ni otros símbolos. Comillas siempre “ ”, nunca « ».\n"
            + "- No escribas letras hebreas: solo la transliteración. Si de verdad hace falta el hebreo, va después y entre paréntesis: *Hakadosh Baruj Hu* (הקדוש ברוך הוא).\n"
            + "- Escribe siempre «Rab» con B (Rab Shaul, el Rab), nunca «Rav».\n";

    static String brief(String key, String full) throws Exception { return brief(key, full, "es", 0); }
    static String brief(String key, String full, String language) throws Exception { return brief(key, full, language, 0); }

    /** A folleto over its page limit, brought down to at most {@code words} words (the essential teachings stay). */
    static String shorten(String key, String text, int words, String language) throws Exception {
        return good(key, "Escribe en " + ClassLanguage.word(language) + ". Este folleto es demasiado largo. Reescríbelo con un MÁXIMO ESTRICTO de " + words
                + " palabras (cuenta las palabras: no pases de " + words + "). Quita repeticiones y detalles secundarios; deja las enseñanzas principales con su explicación. "
                + "No agregues nada que no esté en el texto. Conserva los títulos con ## y el mismo estilo.\n" + ("es".equals(language) ? "\n" + AuthorVoice.EXAMPLE : "") + "\nFOLLETO:\n" + text);
    }

    /** @param words most words the folleto may have (0 = as long as it needs). */
    static String brief(String key, String full, String language, int words) throws Exception { return brief(key, full, language, words, ""); }
    /** {@code voice}: how the author writes and his spellings, the same the Word gets ("" = none). */
    static String brief(String key, String full, String language, int words, String voice) throws Exception {
        // "Sin límite" used to come back as three short points: without a number Gemini keeps a folleto tiny. Now it
        // gets a real size (about half the class as written) and is told to keep every teaching.
        int fullWords = full.trim().isEmpty() ? 0 : full.trim().split("\\s+").length;
        int floor = Math.max(500, Math.round(fullWords * .45f));
        String length = words > 0 ? "de unas " + words + " palabras"
                : "SIN límite de hojas: haz una redacción completa de la clase, no un resumen. De al menos " + floor
                  + " palabras (más si hace falta), con TODAS las enseñanzas, explicaciones, historias y pruebas, una por una";
        return good(key, "Escribe en " + ClassLanguage.word(language) + ". Con base en esta clase ya redactada, escribe un folleto semanal " + length + ".\n\n"
                + "Reglas:\n"
                + "- Cada enseñanza va SIEMPRE con su explicación: el porqué, la prueba, la historia o el ejemplo que la sostiene. "
                + "Quien no escuchó la clase debe entender cada idea completa.\n"
                + "- Nunca quites una idea importante." + (words > 0 ? " Si con todas pasarías de " + words + " palabras, pon primero lo esencial y "
                + "empieza con '!! ' cada párrafo que sobraría (así la persona decide después si lo deja)." : "") + "\n"
                + "- Sigue el orden de la clase, con subtítulos '## '. Bien redactado, sin repeticiones.\n"
                + FORMAT
                + "- No agregues nada que no esté en el texto. Responde solo con el folleto.\n"
                + ("es".equals(language) ? "- Que cada idea lleve a la siguiente, que la pregunta se prepare y la respuesta se explique.\n" + AuthorVoice.EXAMPLE : "") + (voice == null ? "" : voice) + "\n\nCLASE:\n" + full);
    }

    /** Tests the key with a tiny request. */
    /**
     * Picks the best Shorts moments from a timed transcript. Returns [{start,end,title,reason}] in seconds.
     * Each one must stand alone: a clear hook at the start and a closed idea at the end.
     */
    static JSONArray pickClips(String key, String timedTranscript, int count, int maxSeconds, String focus) throws Exception {
        return pickClips(key, timedTranscript, count, maxSeconds, focus, "");
    }

    static JSONArray pickClips(String key, String timedTranscript, int count, int maxSeconds, String focus, String learned) throws Exception {
        String prompt = "Eres editor de videos cortos (Shorts/Reels) de clases de Torá. Abajo está la transcripción con el segundo exacto "
                + "en que empieza cada frase, en formato [segundos] texto.\n\n"
                + "Elige los " + count + " mejores momentos para Shorts. Cada uno:\n"
                + "- dura entre 20 y " + maxSeconds + " segundos;\n"
                + "- empieza al inicio de una frase con algo que atrape (una pregunta, una idea fuerte, el inicio de una historia);\n"
                + "- termina cuando la idea queda cerrada, nunca a media frase ni a media explicación;\n"
                + "- se entiende solo, sin haber visto el resto de la clase;\n"
                + "- no se encima con los otros.\n"
                + (focus == null || focus.trim().isEmpty() ? "" : "- Da prioridad a este tema: " + focus.trim() + "\n")
                + (learned == null || learned.trim().isEmpty() ? "" : "\n" + learned.trim() + "\n\n")
                + "Responde SOLO con un arreglo JSON: [{\"start\": segundos, \"end\": segundos, \"title\": \"título corto y atractivo\", "
                + "\"reason\": \"por qué funciona\"}], usando los segundos de las frases.\n\nTRANSCRIPCIÓN:\n" + timedTranscript;
        String text = generate(key, prompt).trim();
        if (text.startsWith("```")) text = text.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```\\s*$", "").trim();
        int a = text.indexOf('['), b = text.lastIndexOf(']');
        if (a < 0 || b <= a) throw new java.io.IOException("Gemini no devolvió la lista de clips.");
        return new JSONArray(text.substring(a, b + 1));
    }

    /**
     * Editorial check: what the class taught that the document left out (teachings, questions and answers, stories,
     * examples, proofs, conclusions), each with a paragraph written in the document's style using only what was said,
     * and the first words of the paragraph it goes after. Also sentences of the document that the class never said.
     * @return {"missing":[{"after":"…","text":"…"}], "invented":["…"]}
     */
    static JSONObject review(String key, String transcript, String document, String language) throws Exception {
        String prompt = "Eres editor de libros de Torá. Compara la CLASE (lo que se dijo) con el DOCUMENTO (su redacción en " + ClassLanguage.word(language) + ").\n\n"
                + "1) Encuentra cada enseñanza, pregunta y respuesta, historia, ejemplo, prueba, argumento o conclusión de la CLASE que NO esté en el DOCUMENTO "
                + "o que esté cambiada de sentido. No cuentes muletillas ni repeticiones sin contenido.\n"
                + "   Para cada una escribe un párrafo listo para el documento, con su mismo estilo, usando SOLO lo que se dijo (sin agregar fuentes, citas ni explicaciones), "
                + "y dónde va: las primeras 8 palabras EXACTAS del párrafo del DOCUMENTO después del cual debe ir.\n"
                + "2) Lista las frases del DOCUMENTO que afirman algo que NO se dijo en la CLASE (inventado o supuesto). Cópialas exactas.\n"
                + FORMAT
                + "Responde SOLO con JSON: {\"missing\":[{\"after\":\"…\",\"text\":\"…\"}],\"invented\":[\"…\"]}. Si no falta nada, listas vacías.\n\n"
                + "CLASE:\n" + transcript + "\n\nDOCUMENTO:\n" + document;
        String text = generate(key, prompt).trim();
        if (text.startsWith("```")) text = text.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```\\s*$", "").trim();
        int a = text.indexOf('{'), b = text.lastIndexOf('}');
        if (a < 0 || b <= a) throw new java.io.IOException("Gemini no devolvió la revisión.");
        return new JSONObject(text.substring(a, b + 1));
    }

    /** The Word audit reports source evidence; it cannot append invented paragraphs. */
    static JSONObject reviewWord(String key, String transcript, String document) throws Exception {
        return reviewWord(key, transcript, document, "");
    }

    static JSONObject reviewWord(String key, String transcript, String document, String plan) throws Exception {
        String text = EditorialProtocol.checked(generate(key, EditorialProtocol.AUDIT
                + "\nMapa de cobertura (comprueba también la transcripción, no solo el mapa):\n" + plan
                + "\n\nTRANSCRIPCIÓN ORIGINAL:\n" + transcript + "\n\nDOCUMENTO:\n" + document), FINISH.get()).trim();
        if (text.startsWith("\u0060\u0060\u0060")) text = text.replaceAll("^\u0060\u0060\u0060[a-zA-Z]*\\s*", "").replaceAll("\u0060\u0060\u0060\\s*$", "").trim();
        JSONObject result = new JSONObject(text);
        if (result.optJSONArray("missing") == null || result.optJSONArray("invented") == null
                || result.optJSONArray("doubts") == null) throw new java.io.IOException("Revisión editorial incompleta.");
        return result;
    }

    /** First editorial role: identify every source block and anchor teachings in literal quotations. */
    static JSONObject analyzeWord(String key, JSONArray source) throws Exception {
        String instruction = """
            Eres el analista editorial de una conferencia de Torá. Lee todos los bloques en conjunto y reconoce el hilo conductor.
            Devuelve un objeto JSON con una entrada por CADA bloque, en su orden, sin saltar ni repetir ids. Para cada entrada identifica las enseñanzas, matices, preguntas, respuestas, argumentos, historias, citas y diálogos que se deben conservar, incluso si continúan en otro bloque. Clasifica cada bloque como contenido, circunstancial (solo avisos, saludos sin enseñanza o silencio) o duda. No inventes ni completes palabras. Incluye citas contiguas literales exactas de ese bloque que respalden cada elemento sustantivo; no uses citas de otros bloques. En caso de duda, indica el problema sin inventar. No redactes todavía el libro.
            Formato exclusivo: {"blocks":[{"id":1,"kind":"contenido","items":[{"quote":"cita literal del bloque","idea":"enseñanza o función narrativa"}]}]}. Los bloques de contenido deben tener al menos un elemento.
            """;
        return editorialJson(key, instruction + "\nBLOQUES ORIGINALES:\n" + source.toString());
    }

    /** Editor proposes only local replacements; the caller checks anchors and audits again. */
    static JSONObject repairWord(String key, String source, String document, String plan, JSONObject findings) throws Exception {
        return editorialJson(key, EditorialProtocol.RULES + """
            Eres el editor final. No reescribas el capítulo completo. Corrige únicamente las omisiones o afirmaciones sin respaldo señaladas en la auditoría. Una omisión se integra reemplazando un párrafo existente por ese párrafo con la enseñanza faltante en el lugar apropiado. Conserva todo lo demás. Copia en old un párrafo completo EXACTO y único del documento. En replacement escribe el reemplazo completo. En source incluye una cita contigua literal de la transcripción que respalde la modificación. Solo si el párrafo completo es una invención señalada, puedes proponer replacement vacío y source vacío. No adivines dudas ni agregues fuentes externas. Si no puedes corregir con respaldo, devuelve changes vacío. Responde exclusivamente JSON {"changes":[{"old":"párrafo exacto","replacement":"párrafo corregido","source":"cita literal"}]}.
            """ + "\nMAPA:\n" + plan + "\nTRANSCRIPCIÓN:\n" + source + "\nDOCUMENTO:\n" + document + "\nAUDITORÍA:\n" + findings);
    }

    private static JSONObject editorialJson(String key, String prompt) throws Exception {
        String response = EditorialProtocol.checked(generate(key, prompt), FINISH.get()).trim();
        if (response.startsWith("\u0060\u0060\u0060"))
            response = response.replaceAll("^\u0060\u0060\u0060[a-zA-Z]*\\s*", "").replaceAll("\u0060\u0060\u0060\\s*$", "").trim();
        return new JSONObject(response);
    }

    /** Turns a few loose notes ("tuteo, párrafos cortos…") into clear style instructions for the writer. */
    static String improveStyle(String key, String notes) throws Exception {
        return generate(key, "Una persona quiere que una IA redacte sus clases de Torá en su propio estilo. Estas son sus notas:\n\n"
                + notes + "\n\nConviértelas en instrucciones de estilo claras y breves (máximo 8 líneas), en segunda persona, "
                + "para que una IA escriba así. No agregues ejemplos concretos, citas ni fuentes. Responde solo con las instrucciones.");
    }

    // ---------- listening: Gemini transcribes the audio itself ----------

    /** One phrase with its start time in seconds. */
    static final class Line extends Seam.Said { Line(double s, String t) { super(s, t); } }

    /**
     * Uploads the class audio (Files API), asks for a faithful transcription in 5-minute parts with
     * [mm:ss] marks, then deletes the file. Returns phrases with absolute times.
     */
    static java.util.List<Line> transcribe(Context c, String key, android.net.Uri audio, double duration, String terms, String language, YouTubeEngine.Status status) throws Exception {
        // First choice: each five-minute stretch cut into its own small file and sent alone (only those minutes count
        // against the free allowance, and three go at once). Audio that can't be cut uses the whole-file way below.
        String mime = c.getContentResolver().getType(audio);
        String path = audio.getPath() == null ? "" : audio.getPath().toLowerCase(java.util.Locale.ROOT);
        if (mime == null || mime.isEmpty()) mime = path.endsWith(".webm") ? "audio/webm" : path.endsWith(".mp3") || path.endsWith(".audio") ? "audio/mpeg" : path.endsWith(".mp4") ? "video/mp4" : "audio/mp4";
        if (mime.startsWith("video/")) mime = mime.replace("video/", "audio/");
        long size;
        try (android.os.ParcelFileDescriptor fd = c.getContentResolver().openFileDescriptor(audio, "r")) { size = fd.getStatSize(); }
        status.set("Gemini está escuchando la clase · subiendo el audio (0%)");
        // 1) start resumable upload
        HttpURLConnection h = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/upload/v1beta/files").openConnection();
        h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(20000); h.setReadTimeout(60000);
        h.setRequestProperty("x-goog-api-key", key);
        h.setRequestProperty("X-Goog-Upload-Protocol", "resumable");
        h.setRequestProperty("X-Goog-Upload-Command", "start");
        h.setRequestProperty("X-Goog-Upload-Header-Content-Length", String.valueOf(size));
        h.setRequestProperty("X-Goog-Upload-Header-Content-Type", mime);
        h.setRequestProperty("Content-Type", "application/json");
        try (OutputStream o = h.getOutputStream()) { o.write("{\"file\":{\"display_name\":\"clase\"}}".getBytes(StandardCharsets.UTF_8)); }
        if (h.getResponseCode() >= 400) throw new java.io.IOException("Gemini no aceptó el audio (" + h.getResponseCode() + ").");
        String uploadUrl = h.getHeaderField("X-Goog-Upload-URL");
        if (uploadUrl == null) throw new java.io.IOException("Gemini no dio dónde subir el audio.");
        // 2) upload the bytes
        HttpURLConnection u = (HttpURLConnection) new URL(uploadUrl).openConnection();
        u.setRequestMethod("POST"); u.setDoOutput(true); u.setFixedLengthStreamingMode(size);
        u.setConnectTimeout(20000); u.setReadTimeout(600000);
        u.setRequestProperty("X-Goog-Upload-Offset", "0");
        u.setRequestProperty("X-Goog-Upload-Command", "upload, finalize");
        try (InputStream in = c.getContentResolver().openInputStream(audio); OutputStream o = u.getOutputStream()) {
            byte[] b = new byte[262144]; int n; long sent = 0; int shown = -1;
            while ((n = in.read(b)) > 0) {
                o.write(b, 0, n); sent += n;
                int pct = (int) (sent * 100 / Math.max(1, size));
                if (pct != shown && pct % 5 == 0) { shown = pct; status.set("Gemini está escuchando la clase · subiendo el audio (" + Math.min(10, pct / 10) + "%)"); }
            }
        }
        JSONObject file = new JSONObject(read(u)).getJSONObject("file");
        String name = file.getString("name"), fileUri = file.getString("uri");
        try {
            // 3) wait until Google has processed the file
            for (int i = 0; i < 90 && !"ACTIVE".equals(file.optString("state")); i++) {
                if ("FAILED".equals(file.optString("state"))) throw new java.io.IOException("Google no pudo leer el audio.");
                Thread.sleep(2000);
                HttpURLConnection g = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/" + name).openConnection();
                g.setRequestProperty("x-goog-api-key", key); g.setConnectTimeout(20000); g.setReadTimeout(30000);
                file = new JSONObject(read(g));
            }
            // 4) transcribe in 5-minute parts: with 20-minute parts Gemini got into loops, writing the same sentences
            // again and again for ten minutes (whole stretches of the class lost). A part that still repeats itself is
            // asked again once, and repeated lines are dropped.
            java.util.List<Line> lines = new java.util.ArrayList<>();
            int parts = (int) Math.max(1, Math.ceil(duration / PART));
            // Three parts at a time (a one-hour class took a quarter of an hour one by one); the answers are put
            // back in order and checked for loops one by one.
            final String fMime = mime, fUri = fileUri;
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);
            java.util.concurrent.ExecutorCompletionService<Integer> done = new java.util.concurrent.ExecutorCompletionService<>(pool);
            @SuppressWarnings("unchecked") java.util.List<Line>[] got = new java.util.List[parts];
            try {
                for (int part = 0; part < parts; part++) {
                    final int p = part;
                    done.submit(() -> { got[p] = listenPart(key, fMime, fUri, p, duration, terms, language); return p; });
                }
                for (int finished = 0; finished < parts; ) {
                    if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Transcripción pausada.");
                    java.util.concurrent.Future<Integer> f = done.poll(2, java.util.concurrent.TimeUnit.SECONDS);
                    if (f == null) continue;
                    try { f.get(); } catch (java.util.concurrent.ExecutionException e) {
                        Throwable cause = e.getCause();
                        throw cause instanceof Exception ? (Exception) cause : new java.io.IOException(String.valueOf(cause));
                    }
                    finished++;
                    status.set("Gemini está escuchando la clase · " + finished + " de " + parts + " partes (" + (10 + 90 * finished / parts) + "%)");
                }
            } finally { pool.shutdownNow(); }
            for (int part = 0; part < parts; part++) if (got[part] != null) lines = Seam.join(lines, got[part], partStart(part), OVERLAP, Line::new);
            if (lines.size() < 3) throw new java.io.IOException("Gemini no devolvió la transcripción.");
            return lines;
        } finally {
            try { HttpURLConnection d = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/" + name).openConnection();
                d.setRequestMethod("DELETE"); d.setRequestProperty("x-goog-api-key", key); d.getResponseCode(); } catch (Exception ignored) { }
        }
    }

    /** Gets each part as soon as Gemini finishes it, so it is saved right away. */
    interface PartSink {
        /** The part's lines, with those of the seconds shared with the parts beside it (Seam sews them). */
        void done(int part, java.util.List<Line> lines) throws Exception;
        /** There is a voice here and nobody could write what it says. */
        default void unheard(double from, double to) { }
        /** True: it waits for the good Geminis; a part is never heard by the small one. */
        default boolean onlyGood() { return false; }
    }

    /**
     * Cut into five-minute files, three at a time. Each part is handed to {@code sink} the moment it is ready (and
     * saved there); parts in {@code skip} were heard before and are not asked again. A part that fails or keeps
     * coming back in a loop is left out (its text is never guessed or trimmed): the caller has the phone hear it.
     * @return null when this audio can't be cut (then the whole-file way is used); otherwise the parts still missing.
     */
    static java.util.Set<Integer> listenParts(Context c, String key, android.net.Uri audio, double duration, String terms, String language,
                                               YouTubeEngine.Status status, java.util.Set<Integer> skip, PartSink sink) throws Exception {
        int parts = parts(duration);
        File dir = new File(c.getCacheDir(), "gemini-parts");
        dir.mkdirs();
        File probe = new File(dir, "probe");
        String type = AudioCut.cut(c, audio, 0, Math.min(duration, 5), probe);
        probe.delete();
        if (type == null) return null;
        java.util.Set<Integer> missing = java.util.Collections.synchronizedSet(new java.util.TreeSet<>());
        java.util.List<Integer> todo = new java.util.ArrayList<>();
        for (int p = 0; p < parts; p++) if (!skip.contains(p)) todo.add(p);
        if (todo.isEmpty()) return missing;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);
        java.util.concurrent.ExecutorCompletionService<Integer> done = new java.util.concurrent.ExecutorCompletionService<>(pool);
        final String[] lastError = {""};
        String shown = "Gemini está escuchando la clase · " + (parts - todo.size()) + " de " + parts + " partes (" + (100 * (parts - todo.size()) / parts) + "%)";
        status.set(shown);
        boolean waiting = false;
        int kept = 0;
        try {
            for (int p0 : todo) {
                final int p = p0;
                done.submit(() -> {
                    double a = p * PART, b = Math.min(duration, a + PART);
                    // Each part is heard with some seconds of the parts beside it, and all of it is kept: the two texts
                    // are sewn later at words both wrote, so no sentence is lost at the border.
                    double ca = Math.max(0, a - OVERLAP), cb = Math.min(duration, b + OVERLAP);
                    File f = new File(dir, "part" + p);
                    try {
                        String t = AudioCut.cut(c, audio, ca, cb, f);
                        if (t == null) throw new java.io.IOException("No se pudo cortar el audio.");
                        byte[] bytes = java.nio.file.Files.readAllBytes(f.toPath());
                        java.util.List<Line> heard = listenInline(key, t, android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), ca, cb, terms, language, sink.onlyGood());
                        java.util.List<Line> got = heard == null || heard.isEmpty() ? null : fill(c, key, audio, f, dir, heard, ca, cb, terms, language, sink);
                        if (got == null || got.isEmpty()) { missing.add(p); lastError[0] = "se repitió"; }
                        else sink.done(p, got);
                    } catch (java.io.InterruptedIOException e) { throw e;
                    } catch (Exception e) { missing.add(p); lastError[0] = String.valueOf(e.getMessage()); }
                    finally { f.delete(); }
                    return p;
                });
            }
            for (int finished = 0; finished < todo.size(); ) {
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Transcripción pausada.");
                java.util.concurrent.Future<Integer> f = done.poll(2, java.util.concurrent.TimeUnit.SECONDS);
                if (waiting || WAITING.get() > 0) { waiting = WAITING.get() > 0; status.set(shown); }
                if (f == null) continue;
                try { if (!missing.contains(f.get())) kept++; } catch (java.util.concurrent.ExecutionException e) {
                    Throwable cause = e.getCause();
                    throw cause instanceof Exception ? (Exception) cause : new java.io.IOException(String.valueOf(cause));
                }
                finished++;
                int have = parts - todo.size() + kept;
                shown = "Gemini está escuchando la clase · " + have + " de " + parts + " partes (" + (100 * have / parts) + "%)"
                        + (missing.isEmpty() ? "" : " · " + missing.size() + " sin oír");
                status.set(shown);
            }
        } finally { pool.shutdownNow(); }
        if (!missing.isEmpty()) LAST_PART_ERROR = lastError[0];
        return missing;
    }
    /** Why the last missing part failed (shown when the phone completes it). */
    static volatile String LAST_PART_ERROR = "";
    static int parts(double duration) { return (int) Math.max(1, Math.ceil(duration / PART)); }
    static double partStart(int p) { return p * PART; }
    static double partEnd(int p, double duration) { return Math.min(duration, p * PART + PART); }

    /**
     * Lines put together in order (parts heard up to 1.9.70, kept without the seconds they shared). Nothing is dropped for being said again (the Rab may repeat himself on purpose);
     * only the very same line twice in a row at the same second, which is a stutter of the AI, not of the class.
     */
    static java.util.List<Line> join(java.util.List<Line> in) {
        java.util.List<Line> out = new java.util.ArrayList<>();
        for (Line l : in) {
            if (!out.isEmpty()) {
                Line prev = out.get(out.size() - 1);
                if (norm(prev.text).equals(norm(l.text)) && Math.abs(prev.start - l.start) < 1.5) continue;
                // At a border between parts both neighbours may have heard the same sentence (the parts overlap):
                // the second copy goes. Only there, so a phrase the Rab really repeats elsewhere stays.
                for (int k = out.size() - 1; k >= 0 && k >= out.size() - 3; k--) {
                    Line o = out.get(k);
                    if (l.start - o.start > 12) break;
                    if (nearBorder(l.start) && nearBorder(o.start) && same(o.text, l.text)) { l = null; break; }
                }
                if (l == null) continue;
            }
            out.add(l);
        }
        return out;
    }
    private static boolean nearBorder(double t) { double r = t % PART; return r < 13 || r > PART - 13; }
    /** Mostly the same words (the two parts may write a word differently). */
    static boolean same(String x, String y) {
        java.util.Set<String> a = new java.util.HashSet<>(), b = new java.util.HashSet<>();
        for (String w : norm(x).split("\\s+")) if (w.length() > 2) a.add(w);
        for (String w : norm(y).split("\\s+")) if (w.length() > 2) b.add(w);
        if (a.size() < 3 || b.size() < 3) return norm(x).equals(norm(y));
        java.util.Set<String> both = new java.util.HashSet<>(a); both.retainAll(b);
        return both.size() >= .7 * Math.min(a.size(), b.size());
    }

    /**
     * Gemini sometimes skips a stretch, or stops before the end of the part. Where the text can't fill the time and there
     * is a voice, those seconds are heard again alone and put in their place.
     */
    private static java.util.List<Line> fill(Context c, String key, android.net.Uri audio, File part, File dir, java.util.List<Line> lines, double a, double b,
                                             String terms, String language, PartSink sink) throws Exception {
        int asked = 0;
        for (double[] h : Seam.holes(lines, a, b)) {
            try {
                android.net.Uri own = android.net.Uri.fromFile(part);
                double near = Math.max(a, h[0] - 15);
                float[] s = AudioDecoder.read(c, own, near - a, Math.min(b, h[1]) - a, x -> { });
                int cut = Math.min(s.length, (int) ((h[0] - near) * 16000));
                float[] before = java.util.Arrays.copyOf(s, cut), hole = java.util.Arrays.copyOfRange(s, cut, s.length);
                if (!Seam.voice(hole, before.length < 16000 * 3 ? s : before, 16000)) { Diag.note("Hueco " + clock(h[0]) + " a " + clock(h[1]) + ": no se oye voz, se dejó así"); continue; } // a pause, or music
            } catch (java.io.InterruptedIOException e) { throw e; } catch (Exception e) { /* the sound could not be measured: it is asked anyway */ }
            double x = Math.max(a, h[0] - OVERLAP), y = Math.min(b, h[1] + OVERLAP);
            java.util.List<Line> more = null;
            File f = new File(dir, part.getName() + "-" + (int) h[0]);
            if (asked++ < 3) try {
                String t = AudioCut.cut(c, audio, x, y, f);
                if (t != null) more = listenInline(key, t, android.util.Base64.encodeToString(java.nio.file.Files.readAllBytes(f.toPath()), android.util.Base64.NO_WRAP), x, y, terms, language, sink.onlyGood());
            } catch (java.io.InterruptedIOException e) { throw e;
            } catch (java.io.IOException e) { Diag.note("Hueco sin volver a oír en " + clock(h[0]) + ": " + e.getMessage());
            } finally { f.delete(); }
            if (more != null && !more.isEmpty()) {
                int had = Seam.count(lines);
                lines = Seam.patch(lines, more, h[0], h[1], OVERLAP, Line::new);
                Diag.note("Hueco " + clock(h[0]) + " a " + clock(h[1]) + ": se volvió a oír y se agregaron " + (Seam.count(lines) - had) + " palabras");
            }
            boolean open = false;
            for (double[] g : Seam.holes(lines, a, b)) if (Math.min(g[1], h[1]) - Math.max(g[0], h[0]) > 15) open = true;
            if (open) { sink.unheard(h[0], h[1]); Diag.note("Hueco con voz sin escribir: " + clock(h[0]) + " a " + clock(h[1])); }
        }
        return lines;
    }

    /** Parts waiting for a full Gemini right now (the status line says so instead of looking stuck). */
    private static final java.util.concurrent.atomic.AtomicInteger WAITING = new java.util.concurrent.atomic.AtomicInteger();
    /** A refusal that goes away in a moment: Gemini full, or too many requests in one minute. */
    static boolean passing(String m) { return m != null && !m.startsWith(DAILY) && (m.contains("ocupado") || m.contains("por minuto")); }

    /** One stretch sent as its own audio; times come back from its start and are moved to the class's clock. */
    private static java.util.List<Line> listenInline(String key, String mime, String base64, double a, double b, String terms, String language, boolean onlyGood) throws Exception {
        int tries = 0;
        for (int attempt = 0; attempt < 2; attempt++) {
            String prompt = "Transcribe en " + ClassLanguage.word(language) + " (el idioma de la clase, sin traducir), palabra por palabra y sin resumir, todo este audio. "
                    + "Es un trozo de una clase de Torá: escribe los términos hebreos con esta grafía cuando aparezcan: " + (terms == null ? "" : terms) + ". "
                    + ("es".equals(language) ? "Cuando el Rab dice palabras, un Pasuk o una frase en hebreo, escríbelas como suenan, en letras latinas, completas: nunca te las saltes ni las cambies por palabras en español que suenen parecido. " : "")
                    + "No completes lo que no se oye, ni inventes palabras o historias durante silencios. Donde se dice algo que no se entiende, aunque sea una sola palabra, escribe [inaudible] en su lugar: no lo dejes fuera sin avisar. "
                    + "Una frase por línea, cada una con su tiempo desde el inicio de ESTE audio, así: [mm:ss] texto. "
                    + "No agregues nada más: ni títulos, ni notas, ni comentarios.";
            JSONObject body = new JSONObject()
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                            .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime).put("data", base64)))
                            .put(new JSONObject().put("text", prompt)))))
                    .put("generationConfig", new JSONObject().put("maxOutputTokens", 32768).put("temperature", 0).put("seed", 7));
            String text;
            // The small Gemini mishears far more: only when the good ones are still full after waiting, and it is told.
            boolean small = tries >= 3 && !onlyGood;
            try { text = EditorialProtocol.checked(small ? generateBody(key, body) : heard(key, body, EARS, onlyGood), FINISH.get()); if (small) Diag.note("Escuchado con el Gemini chico: " + clock(a) + " a " + clock(b)); }
            catch (java.io.IOException e) {
                // Gemini full, or the free allowance per minute ran out with three at once: a clip waits a little and asks
                // again. The day's allowance used up is not waited for here. A class for a Word waits for the good ones (it is
                // heard once and everything comes from there), but not here: it stops with all it has and comes back alone.
                if (String.valueOf(e.getMessage()).startsWith(DAILY) && !small && !onlyGood) { tries = 3; attempt--; continue; }
                if (onlyGood && patient(e, EARS, tries)) { tries++; attempt--; continue; }
                if (!onlyGood && passing(e.getMessage()) && tries < 3) {
                    WAITING.incrementAndGet();
                    try { Thread.sleep(new long[]{30000, 60000, 70000}[tries++]); } finally { WAITING.decrementAndGet(); }
                    attempt--; continue;
                }
                throw e;
            }
            java.util.List<Line> these = timed(text, a, b);
            if (!looping(these, a, b)) return these;
            if (attempt >= 1) return null; // still in a loop: the phone hears this part instead
        }
        return null;
    }

    /** The lines of an answer ("[mm:ss] words"), moved from the piece's clock to the class's. */
    private static java.util.List<Line> timed(String text, double a, double b) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*\\[(?:(\\d{1,2}):)?(\\d{1,3}):(\\d{2})(?:\\.\\d+)?\\]\\s*(.+)$", java.util.regex.Pattern.MULTILINE).matcher(text);
        java.util.List<Line> out = new java.util.ArrayList<>(); double len = b - a;
        while (m.find()) {
            double t = (m.group(1) == null ? 0 : Integer.parseInt(m.group(1)) * 3600) + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
            if (t > len + 5) continue;
            String line = m.group(4).trim();
            if (!line.isEmpty()) out.add(new Line(a + Math.min(t, len), line));
        }
        return out;
    }
    /**
     * Who hears the class first, and who hears it last with the two texts in front. Never the small one. The first hearing is the
     * longest and the last one corrects it: it begins with the older two, so the newest keep their free requests for the last one and for writing.
     */
    private static final String[] EARS = {"gemini-3.8-flash", "gemini-3.6-flash", "gemini-4-hydrogen", "gemini-helium"}, LAST_EARS = BOOK_MODELS;
    /** The same audio asked to these models in order. A model that doesn't take the request passes it to the next. */
    private static String heard(String key, JSONObject body, String[] models, boolean credit) throws Exception {
        return asked(key, models, credit, (k, model) -> {
            try { String t = callBody(k, model, forModel(model, body)); HEARD_BY.set(model); return t; }
            catch (java.io.IOException e) { if (String.valueOf(e.getMessage()).endsWith(" 400")) throw new Turns.Refused(model + " no aceptó este audio"); throw e; }
        });
    }
    /** From Gemini 4 on the model chooses its own temperature: it is not sent. */
    private static JSONObject forModel(String model, JSONObject body) throws Exception {
        JSONObject how = body.optJSONObject("generationConfig"); if (how == null || !own(model)) return body;
        how = new JSONObject(how.toString()); how.remove("temperature"); how.remove("seed"); return with(body, "generationConfig", how);
    }
    private static boolean own(String model) { return model.matches("gemini-(4|helium).*"); }
    /**
     * Full, or at the limit of a minute: when one of these can be asked again soon it is waited for here ({@link Turns} says how
     * long: each time more), without stopping the job. @return false when it is better to stop and come back later.
     */
    static boolean patient(Exception e, String[] models, int go) throws java.io.InterruptedIOException {
        if (go >= 12 || !passing(e.getMessage())) return false;
        long wait = Turns.next(models) - System.currentTimeMillis(); if (wait > Turns.HERE) return false;
        wait = Math.max(1000, wait + 500); until = System.currentTimeMillis() + wait;
        WAITING.incrementAndGet(); try { Thread.sleep(wait); } catch (InterruptedException x) { Thread.currentThread().interrupt(); throw new java.io.InterruptedIOException("Tarea pausada."); } finally { WAITING.decrementAndGet(); }
        return true;
    }
    private static volatile long until;
    /** The line of what is being done, while it waits for Google to have room: it says so, and when it asks again. */
    static String whileFull(String line) {
        long at = until; if (WAITING.get() <= 0 || at <= System.currentTimeMillis()) return line;
        return line.replaceAll("\\s*·\\s*Gemini está pensando.*$", "") + " · Google está lleno, lo intenta otra vez a las " + WakeUp.hour(at);
    }
    static final ThreadLocal<String> HEARD_BY = new ThreadLocal<>();

    // ---------- a second ear, and a last one that hears each part again with the two texts in front ----------
    /** Google's model made only to transcribe; if it can't be reached, the small Gemini. Neither is the first ear. */
    private static final String EAR = "gemini-3.5-transcribe";
    private static final String[] EAR_RESERVE = {"gemini-3.5-flash-lite", "gemini-3.1-flash-lite"};
    /** How the ear takes the audio: 0 inside the request, 1 uploaded, 2 uploaded (the other form); 3 it can't. The first that works is kept. */
    private static volatile int earForm;
    /** The Rab goes from Spanish to Hebrew in the same sentence: the ear is told both. False if Google doesn't take two. */
    private static volatile boolean both = true;
    /** What the second ear hears in this piece of a class: only the words, without times. */
    static String hearAgain(String key, File f, String mime, java.util.List<String> names, String language) throws Exception {
        byte[] bytes = java.nio.file.Files.readAllBytes(f.toPath());
        String b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), type = mime.equals("audio/mp4") ? "audio/m4a" : mime;
        String[] uploaded = null;
        try {
            for (int busy = 0; earForm < 3; ) {
                int form = earForm; JSONObject audio;
                if (form == 0) audio = new JSONObject().put("type", "audio").put("data", b64).put("mime_type", type);
                else { if (uploaded == null) uploaded = upload(key, bytes, type); audio = form == 1 ? new JSONObject().put("type", "file").put("file_uri", uploaded[1]) : new JSONObject().put("type", "audio").put("uri", uploaded[1]).put("mime_type", type); }
                JSONObject config = new JSONObject().put("custom_vocabulary", new JSONArray(names)).put("language_codes", "es".equals(language) ? both ? new JSONArray().put("es-419").put("he-IL") : new JSONArray().put("es-419") : new JSONArray().put(language)); boolean two = both && "es".equals(language);
                JSONObject body = new JSONObject().put("model", "models/" + EAR).put("input", new JSONArray().put(audio)).put("store", false)
                        .put("generation_config", new JSONObject().put("transcription_config", config));
                HttpURLConnection h = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/interactions").openConnection();
                h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(20000); h.setReadTimeout(300000);
                h.setRequestProperty("Content-Type", "application/json; charset=UTF-8"); h.setRequestProperty("x-goog-api-key", key);
                int code; String said;
                OPEN.add(h);
                try {
                    try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
                    code = h.getResponseCode(); InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream(); ByteArrayOutputStream buf = new ByteArrayOutputStream();
                    if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) buf.write(b, 0, n); }
                    said = buf.toString("UTF-8");
                } finally { OPEN.remove(h); }
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Transcripción pausada.");
                if ((code >= 500 || code == 429 && !said.contains("PerDay")) && busy < 3) { Thread.sleep(20000L * ++busy); continue; }
                if (code < 400) { String t = spoken(new JSONObject(said)); if (!t.isEmpty()) return t; Diag.note("Segundo oído " + EAR + ": no escribió nada"); break; }
                String why = "respondió " + code + " " + (said.length() > 200 ? said.substring(0, 200) : said).replaceAll("\\s+", " ");
                if (code == 429) { Diag.note("Segundo oído " + EAR + ": " + limit(said)); break; }
                if (code == 400 && two && why.toLowerCase(java.util.Locale.ROOT).contains("language")) { both = false; Diag.note("Segundo oído: solo un idioma a la vez (" + why + ")"); continue; }
                Diag.note("Segundo oído " + EAR + ", forma " + form + ": " + why);
                if (code >= 500) break;
                synchronized (GeminiWriter.class) { if (earForm == form) earForm = code == 400 ? form + 1 : 3; }
            }
        } finally { if (uploaded != null) forget(key, uploaded[0]); }
        // The reserve: another Gemini, with the same names.
        String prompt = "Transcribe en " + ClassLanguage.word(language) + ", palabra por palabra y sin resumir, este trozo de una clase de Torá grabada con ruido. Escribe solo lo que se oye, sin completar ni adivinar. "
                + "Si aparecen, estos nombres se escriben así: " + String.join(", ", names) + ". Responde solo con el texto, sin tiempos ni notas.";
        JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                        .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime).put("data", b64))).put(new JSONObject().put("text", prompt)))))
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 32768).put("temperature", 0).put("seed", 11));
        Exception last = null;
        for (String model : EAR_RESERVE) try { return EditorialProtocol.checked(callBody(key, model, body), FINISH.get()); } catch (java.io.InterruptedIOException e) { throw e; } catch (java.io.IOException e) { last = e; }
        throw last;
    }
    /** The text of an answer of the Interactions API. */
    static String spoken(JSONObject answer) {
        StringBuilder b = new StringBuilder(); JSONArray steps = answer.optJSONArray("steps");
        for (int i = 0; steps != null && i < steps.length(); i++) {
            JSONObject s = steps.optJSONObject(i); JSONArray content = s == null || !"model_output".equals(s.optString("type")) ? null : s.optJSONArray("content");
            for (int k = 0; content != null && k < content.length(); k++) { JSONObject x = content.optJSONObject(k); if (x != null && "text".equals(x.optString("type"))) b.append(b.length() > 0 ? " " : "").append(x.optString("text").trim()); }
        }
        return b.length() > 0 ? b.toString() : answer.optString("output_text", "").trim();
    }
    /** @return the file's name and address at Google. */
    private static String[] upload(String key, byte[] bytes, String mime) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/upload/v1beta/files").openConnection();
        h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(20000); h.setReadTimeout(60000);
        h.setRequestProperty("x-goog-api-key", key); h.setRequestProperty("X-Goog-Upload-Protocol", "resumable"); h.setRequestProperty("X-Goog-Upload-Command", "start");
        h.setRequestProperty("X-Goog-Upload-Header-Content-Length", String.valueOf(bytes.length)); h.setRequestProperty("X-Goog-Upload-Header-Content-Type", mime); h.setRequestProperty("Content-Type", "application/json");
        try (OutputStream o = h.getOutputStream()) { o.write("{\"file\":{\"display_name\":\"trozo\"}}".getBytes(StandardCharsets.UTF_8)); }
        String to = h.getResponseCode() >= 400 ? null : h.getHeaderField("X-Goog-Upload-URL");
        if (to == null) throw new java.io.IOException("Google no aceptó el audio (" + h.getResponseCode() + ").");
        HttpURLConnection u = (HttpURLConnection) new URL(to).openConnection();
        u.setRequestMethod("POST"); u.setDoOutput(true); u.setFixedLengthStreamingMode(bytes.length); u.setConnectTimeout(20000); u.setReadTimeout(300000);
        u.setRequestProperty("X-Goog-Upload-Offset", "0"); u.setRequestProperty("X-Goog-Upload-Command", "upload, finalize");
        try (OutputStream o = u.getOutputStream()) { o.write(bytes); }
        JSONObject file = new JSONObject(read(u)).getJSONObject("file");
        for (int i = 0; i < 60 && !"ACTIVE".equals(file.optString("state")); i++) {
            if ("FAILED".equals(file.optString("state"))) throw new java.io.IOException("Google no pudo leer el audio.");
            Thread.sleep(2000);
            HttpURLConnection g = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/" + file.getString("name")).openConnection();
            g.setRequestProperty("x-goog-api-key", key); g.setConnectTimeout(20000); g.setReadTimeout(30000); file = new JSONObject(read(g));
        }
        return new String[]{file.getString("name"), file.getString("uri")};
    }
    private static void forget(String key, String name) {
        try { HttpURLConnection d = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/" + name).openConnection(); d.setRequestMethod("DELETE"); d.setRequestProperty("x-goog-api-key", key); d.getResponseCode(); } catch (Exception ignored) { }
    }

    /**
     * The last hearing: a whole part of the class, with what the two ears wrote of it and the Hebrew of the Pesukim he is
     * talking about. With the text in front, a Pasuk said fast is recognized instead of written as Spanish that sounds alike.
     * @return its lines, or null when it came back in a loop or cut short.
     */
    static java.util.List<Line> hearLast(String key, byte[] audio, String mime, double a, double b, String one, String two, String passages, java.util.List<String> names, String title, String language) throws Exception {
        String prompt = lastPrompt(one, two, passages, names, title, language);
        JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                        .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime).put("data", android.util.Base64.encodeToString(audio, android.util.Base64.NO_WRAP)))).put(new JSONObject().put("text", prompt)))))
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 65536).put("temperature", 0).put("seed", 5).put("thinkingConfig", new JSONObject().put("thinkingLevel", "high")));
        String text = null;
        for (int go = 0; text == null; go++) try { text = EditorialProtocol.checked(heard(key, body, LAST_EARS, true), FINISH.get()); }
            catch (java.io.IOException e) { if (!patient(e, LAST_EARS, go)) throw e; }
        java.util.List<Line> lines = timed(text, a, b);
        // It said the same again and again, or stopped long before the end.
        return looping(lines, a, b) || b - a > 120 && lines.get(lines.size() - 1).start < a + (b - a) * .75 ? null : lines;
    }
    static String lastPrompt(String one, String two, String passages, java.util.List<String> names, String title, String language) {
        return "Vas a oír un trozo de una clase de Torá: un Rab que habla en " + ClassLanguage.word(language) + ", mezcla muchas palabras y Pesukim en hebreo, y está grabado con ruido." + (title == null || title.trim().isEmpty() ? "" : " La clase se llama \"" + title.trim() + "\".") + "\n"
                + "Abajo están dos transcripciones del mismo trozo. Las dos traen errores, sobre todo en el hebreo: palabras que no significan nada, español que solo suena parecido, frases cortadas y cosas que faltan. "
                + "Oye el audio completo con ellas delante, frase por frase, las veces que haga falta, y escribe la transcripción definitiva.\n"
                + "- Palabra por palabra lo que él dice, en su orden, sin resumir, sin corregir su manera de hablar y sin juntar repeticiones.\n"
                + "- Donde una transcripción no tiene sentido o las dos no coinciden, no escojas la que suena mejor: oye qué dice de verdad.\n"
                + "- Lo que dice en hebreo va como suena, en letras latinas, nunca en letras hebreas.\n"
                + "- Los pasajes de abajo son los que probablemente está citando o explicando. Úsalos para reconocer lo que dice, pero escribe solo las palabras que él pronuncia: si dice medio Pasuk, va medio Pasuk; si no lo dice, no lo pongas.\n"
                + "- Lo que de verdad no se entiende se escribe [inaudible]. Es mejor [inaudible] que una palabra sin sentido o un nombre adivinado.\n"
                + "- No inventes nada en los silencios, y no agregues títulos, notas ni comentarios.\n"
                + "FORMATO: una frase por línea, cada una con su tiempo desde el inicio de ESTE audio: [mm:ss] texto.\n"
                + "\nSi se oyen, estos nombres y términos se escriben así: " + String.join(", ", names) + ".\n"
                + (passages == null || passages.isEmpty() ? "" : "\nPASAJES (en hebreo):\n" + passages + "\n")
                + "\nTRANSCRIPCIÓN 1:\n" + one + (two == null || two.isEmpty() ? "" : "\n\nTRANSCRIPCIÓN 2 (sin tiempos):\n" + two);
    }

    /**
     * The third hearing: short pieces of the class, each with the two versions of what is said in one place. Which of the two
     * goes first alternates, because an ear that knows its own answer keeps it.
     * @return the answer for each spot, or null where there was none.
     */
    static String[] hearSpots(String key, java.util.List<byte[]> clips, String mime, java.util.List<TwoEars.Spot> spots, java.util.List<String> names, String language) throws Exception {
        JSONArray parts = new JSONArray().put(new JSONObject().put("text", "Vas a oír " + spots.size() + " trozos cortos de una clase de Torá en " + ClassLanguage.word(language) + ", grabada con ruido. Dos personas la transcribieron y en un lugar de cada trozo no coinciden. "
                + "Oye cada trozo con mucha atención, las veces que haga falta, y di qué se dice DE VERDAD en ese lugar. No escojas lo que suena mejor ni lo que tiene más sentido: solo lo que se oye."));
        for (int i = 0; i < spots.size(); i++) {
            TwoEars.Spot s = spots.get(i); boolean swap = i % 2 == 1; String a = swap ? s.theirs : s.ours, b = swap ? s.ours : s.theirs;
            parts.put(new JSONObject().put("text", "TROZO " + (i + 1) + ":")).put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime).put("data", android.util.Base64.encodeToString(clips.get(i), android.util.Base64.NO_WRAP))))
                    .put(new JSONObject().put("text", "Se dice: \"" + s.before + " [___] " + s.after + "\"\nEn [___], A: " + (a.isEmpty() ? "(nada)" : "\"" + a + "\"") + "  B: " + (b.isEmpty() ? "(nada)" : "\"" + b + "\"")));
        }
        parts.put(new JSONObject().put("text", "Contesta una línea por trozo, con su número y una de estas cuatro formas, sin nada más:\n1: A\n2: B\n3: = lo que se dice en ese lugar, si no es ni A ni B (solo esas palabras)\n4: ? si de verdad no se entiende\n\n"
                + "Si se oyen, estos nombres se escriben así: " + String.join(", ", names) + "."));
        JSONObject body = new JSONObject().put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 16384).put("temperature", 0).put("seed", 7));
        String answer = null;
        for (int go = 0; answer == null; go++) try { answer = EditorialProtocol.checked(generateBody(key, body), FINISH.get()); }
            catch (java.io.IOException e) { if (!patient(e, MODELS, go)) throw e; }
        return answers(answer, spots.size());
    }
    static String[] answers(String text, int n) {
        String[] out = new String[n];
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^\\W*(?:TROZO\\s*)?(\\d{1,2})\\s*[:.)-]\\s*(.+?)\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(text);
        while (m.find()) { int i = Integer.parseInt(m.group(1)); if (i >= 1 && i <= n && out[i - 1] == null) out[i - 1] = m.group(2).replaceAll("^\\*+|\\*+$", "").trim(); }
        return out;
    }

    /** One five-minute part, asked again once if it comes back in a loop. */
    private static java.util.List<Line> listenPart(String key, String mime, String fileUri, int part, double duration, String terms, String language) throws Exception {
        double a = Math.max(0, part * PART - OVERLAP), b = Math.min(duration, part * PART + PART + OVERLAP);
        java.util.List<Line> got = new java.util.ArrayList<>();
        for (int attempt = 0; attempt < 2; attempt++) {
            String prompt = "Transcribe en " + ClassLanguage.word(language) + " (el idioma de la clase, sin traducir), palabra por palabra y sin resumir, SOLO la parte del audio desde " + clock(a) + " hasta " + clock(b) + ". "
                    + "Es una clase de Torá: escribe los términos hebreos con esta grafía cuando aparezcan: " + (terms == null ? "" : terms) + ". "
                    + "No completes lo que no se oye, ni inventes palabras o historias durante silencios. Si una palabra no se entiende, escribe [inaudible]. "
                    + "Una frase por línea, cada una con su minuto de inicio en el audio completo, así: [mm:ss] texto. "
                    + "No agregues nada más: ni títulos, ni notas, ni comentarios.";
            JSONObject body = new JSONObject()
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                            .put(new JSONObject().put("file_data", new JSONObject().put("mime_type", mime).put("file_uri", fileUri)))
                            .put(new JSONObject().put("text", prompt)))))
                    .put("generationConfig", new JSONObject().put("maxOutputTokens", 32768).put("temperature", 0).put("seed", 7));
            String text = EditorialProtocol.checked(generateBody(key, body), FINISH.get());
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*\\[(?:(\\d{1,2}):)?(\\d{1,3}):(\\d{2})(?:\\.\\d+)?\\]\\s*(.+)$", java.util.regex.Pattern.MULTILINE).matcher(text);
            java.util.List<Line> these = new java.util.ArrayList<>();
            while (m.find()) {
                double t = (m.group(1) == null ? 0 : Integer.parseInt(m.group(1)) * 3600) + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
                if (t < a - 5 || t > b + 5) continue; // keep only this part
                String line = m.group(4).trim();
                if (!line.isEmpty()) these.add(new Line(t, line));
            }
            got = these;
            if (!looping(these, a, b)) break;
        }
        return got;
    }

    /** Five minutes of audio per request. */
    private static final double PART = 300.0;
    /** Seconds of the neighbouring parts heard with each part. */
    static final double OVERLAP = 15.0;
    private static String norm(String t) { return t.toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); }
    /** A part that repeats its own lines, or stops long before its end, came back in a loop. */
    private static boolean looping(java.util.List<Line> got, double a, double b) {
        if (got.size() < 3) return b - a > 60;
        java.util.Set<String> seen = new java.util.HashSet<>();
        int repeated = 0;
        for (Line l : got) { String n = norm(l.text); if (n.length() >= 12 && !seen.add(n)) repeated++; }
        double reached = got.get(got.size() - 1).start;
        return repeated > got.size() / 5 || (b - a > 120 && reached < a + (b - a) * .5);
    }

    static String clock(double s) { int t = (int) s; return String.format(java.util.Locale.US, "%02d:%02d", t / 60, t % 60); }

    private static String read(HttpURLConnection h) throws Exception {
        int code = h.getResponseCode();
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) buf.write(b, 0, n); }
        if (code == 429) throw new java.io.IOException("Se acabó el uso gratuito de Gemini por ahora.");
        if (code >= 400) throw new java.io.IOException("Gemini respondió " + code);
        return buf.toString("UTF-8");
    }

    /** generateContent with a ready body, trying the models in order. */
    private static String generateBody(String key, JSONObject body) throws Exception {
        return Turns.ask(MODELS, model -> callBody(key, model, forModel(model, body)));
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
        if (code == 400 || code == 401 || code == 403) throw new java.io.IOException("La clave no es válida. Cópiala completa desde AI Studio.");
        if (code == 429) throw new java.io.IOException("Se acabó el uso gratuito de Gemini por ahora.");
        throw new java.io.IOException("Google respondió " + code + ". Intenta en un momento.");
    }
    private static volatile boolean quick;

    /** A red part of the folleto said in one or two sentences, same voice, nothing invented. */
    static String shorten(String key, String paragraph) throws Exception {
        return generate(key, "Resume este párrafo de un folleto de Torá en una o dos oraciones, en español, con el mismo tono. "
                + "Conserva la idea principal; no agregues nada. Sin comillas ni símbolos de formato, salvo *cursiva* para palabras en hebreo transliterado. "
                + "Escribe «Rab» con B. Responde solo con el texto.\n\n" + paragraph).trim();
    }

    private static String generate(String key, String prompt) throws Exception { return generate(key, prompt, true); }
    private static String generate(String key, String prompt, boolean gemma) throws Exception {
        LAST_MODEL.remove(); Exception last;
        try { return Turns.ask(MODELS, model -> call(key, model, prompt)); } catch (Turns.Refused e) { last = e; }
        // Text work only (never listening): when every Gemini model is out of free use, Gemma, on the same key and
        // with a much larger free allowance per day, writes it, so the job keeps going instead of waiting.
        if (gemma && prompt.length() < GEMMA_MAX_CHARS) try { String r = call(key, GEMMA, prompt, 8192); LAST_MODEL.set(GEMMA); return r; }
        catch (Exception e) { if (e instanceof java.io.InterruptedIOException) throw e; }
        throw last;
    }
    static final String GEMMA = "gemma-4-31b-it"; // Gemma 3 is no longer served (it answered "not found")
    /** Gemma's free use counts 15,000 tokens a minute: a prompt has to fit well inside that. */
    static final int GEMMA_MAX_CHARS = 36000;
    /** Which model wrote the last answer on this thread, when it was not Gemini. */
    static final ThreadLocal<String> LAST_MODEL = new ThreadLocal<>();

    /** A different temperature for the next calls on this thread (the writer's pass is freer). */
    static final ThreadLocal<Double> TEMP = new ThreadLocal<>();

    /** A system instruction for the next calls on this thread (his translation prompt). */
    static final ThreadLocal<String> SYSTEM = new ThreadLocal<>();

    /** Set by the caller on its own thread: gets how many characters Gemini has written so far (streamed answer). */
    static final ThreadLocal<java.util.function.IntConsumer> PROGRESS = new ThreadLocal<>();

    private static String call(String key, String model, String prompt) throws Exception { return call(key, model, prompt, 32768); }
    private static String call(String key, String model, String prompt, int maxTokens) throws Exception {
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                        .put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))))
                // Low temperature and a fixed seed: the same class comes out (nearly) the same each time, and
                // there is little room for "creative" additions.
                .put("generationConfig", model.startsWith("gemini")
                        ? new JSONObject().put("maxOutputTokens", maxTokens).put("temperature", TEMP.get() != null ? TEMP.get() : 0.3).put("seed", TEMP.get() != null ? (int) (System.nanoTime() & 0xffff) : 7)
                        : new JSONObject().put("maxOutputTokens", maxTokens).put("temperature", 0.3));
        body = forModel(model, body);
        if (SYSTEM.get() != null && model.startsWith("gemini"))
            body.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", SYSTEM.get()))));
        // Books: Flash thinks as much as it can before writing (free: still one request, only slower). Understanding
        // the Hebrew and planning how the author would say it is what keeps it from translating word for word.
        if (Boolean.TRUE.equals(THINK_HIGH.get()) && model.matches("gemini-(helium|[3-9]).*")) {
            JSONObject how = body.getJSONObject("generationConfig");
            // What it thinks counts as written too: with room for 32,768 a long page could come back cut.
            how.put("thinkingConfig", new JSONObject().put("thinkingLevel", Boolean.TRUE.equals(NARRATING.get()) ? "medium" : "high")).put("maxOutputTokens", 65536);
            try { return callBody(key, model, body); }
            catch (Turns.Refused e) { throw e; }
            catch (Exception e) {
                // A model that does not take one of the settings: the same request without them.
                String m = String.valueOf(e.getMessage()).toLowerCase();
                if (!m.contains("think") && !m.contains("400")) throw e;
                body.put("generationConfig", new JSONObject().put("maxOutputTokens", maxTokens));
                try { return callBody(key, model, body); }
                catch (Turns.Refused x) { throw x; }
                catch (java.io.IOException x) { if (!String.valueOf(x.getMessage()).contains("400")) throw x; Diag.note(model + " no aceptó la petición."); throw new Turns.Refused(GONE); }
            }
        }
        return callBody(key, model, body);
    }

    // ---- Yes or no about a text ({@link Judge}): Google's own service for that (10,000 free a day), or the small Gemini --------
    private static final String[] JUDGES = {"gemini-decision-2", "gemini-decision-1", "gemini-3.5-flash-lite", "gemini-flash-lite-latest"};
    private static final java.util.Map<String, Long> JUDGE_OFF = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<String> PROVEN = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** How sure "yes" is for each question, from the first judge that passed its test; null when none can answer now. */
    static double[] decide(String key, String text, java.util.List<String> questions, boolean hebrew) throws Exception { return decide(key, text, questions, hebrew ? "he" : ""); }
    /** {@code kind}: "" Spanish against Spanish, "he" against the Hebrew, "voz" against what was said in a class. Each has its own test. */
    static double[] decide(String key, String text, java.util.List<String> questions, String kind) throws Exception {
        if (PRETEND != null) { double[] yes = new double[questions.size()]; java.util.Arrays.fill(yes, 1); return yes; }
        for (String model : JUDGES) {
            String id = kind.isEmpty() ? model : model + "·" + kind; Long off = JUDGE_OFF.get(id);
            if (off != null && off > System.currentTimeMillis()) continue;
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Pausado.");
            try {
                if (!PROVEN.contains(id)) {
                    Judge.Ask one = (t, q) -> answers(key, model, t, q);
                    if (!(kind.equals("he") ? Judge.provesHebrew(one) : kind.equals("voz") ? Judge.provesSpoken(one) : Judge.proves(one))) { Diag.note("Juez " + id + ": no pasó su prueba."); JUDGE_OFF.put(id, System.currentTimeMillis() + 24 * 60 * 60_000L); continue; }
                    PROVEN.add(id); Diag.note("Juez " + id + ": pasó su prueba.");
                }
                return answers(key, model, text, questions);
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Pausado.");
                String m = String.valueOf(e.getMessage()); boolean blocked = m.contains("no lo leyó");
                Diag.note("Juez " + id + ": " + m);
                if (!blocked) JUDGE_OFF.put(id, System.currentTimeMillis() + (m.startsWith(GONE) || m.startsWith(DAILY) ? 6 * 60 : 10) * 60_000L);
            }
        }
        return null;
    }
    private static double[] answers(String key, String model, String text, java.util.List<String> questions) throws Exception {
        if (!model.contains("decision")) return small(key, model, text, questions);
        JSONObject ask = new JSONObject();
        for (int i = 0; i < questions.size(); i++) ask.put("q" + i, new JSONObject().put("type", "noul").put("instructions", questions.get(i)));
        String body = new JSONObject().put("model", model).put("input", text).put("questions", ask).toString();
        for (int go = 0; ; go++) {
            HttpURLConnection h = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/decisions").openConnection();
            h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(20000); h.setReadTimeout(60000);
            h.setRequestProperty("Content-Type", "application/json; charset=UTF-8"); h.setRequestProperty("x-goog-api-key", key);
            OPEN.add(h);
            try {
                try (OutputStream o = h.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
                int code = h.getResponseCode(); InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream(); ByteArrayOutputStream buf = new ByteArrayOutputStream();
                if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) buf.write(b, 0, n); }
                String said = buf.toString("UTF-8");
                if ((code == 429 && !said.contains("PerDay") || code >= 500) && go < 2) { Thread.sleep(code == 429 ? 20000 : 4000); continue; }
                if (code == 404) throw new java.io.IOException(GONE);
                if (code == 429) throw new java.io.IOException(limit(said));
                if (code == 400 && (said.contains("safety") || said.contains("blocklist") || said.contains("prohibited") || said.contains("content_blocked"))) throw new java.io.IOException("no lo leyó");
                if (code >= 400) throw new java.io.IOException("respondió " + code + " " + (said.length() > 160 ? said.substring(0, 160) : said).replaceAll("\\s+", " "));
                JSONObject a = new JSONObject(said).getJSONObject("answers"); double[] y = new double[questions.size()];
                for (int i = 0; i < y.length; i++) y[i] = a.getJSONObject("q" + i).getDouble("noul");
                return y;
            } finally { OPEN.remove(h); }
        }
    }
    /** The same questions to the small Gemini, which answers 1 or 0. */
    private static double[] small(String key, String model, String text, java.util.List<String> questions) throws Exception {
        StringBuilder q = new StringBuilder("Lee los textos y contesta cada pregunta con 1 (sí) o 0 (no). Sé exigente: si falta un detalle o hay algo inventado, es 0. Responde SOLO con un arreglo JSON de ").append(questions.size()).append(" números, en orden.\n\n").append(text).append("\n\nPREGUNTAS:\n");
        for (int i = 0; i < questions.size(); i++) q.append(i + 1).append(". ").append(questions.get(i)).append('\n');
        Boolean think = THINK_HIGH.get(); String mine = SYSTEM.get(); Double temp = TEMP.get(); java.util.function.IntConsumer shown = PROGRESS.get(); THINK_HIGH.remove(); SYSTEM.remove(); TEMP.remove(); PROGRESS.remove();
        try {
            String r = call(key, model, q.toString(), 16384); int a = r.indexOf('['), b = r.lastIndexOf(']'); if (a < 0 || b <= a) throw new java.io.IOException("no contestó con números");
            JSONArray n = new JSONArray(r.substring(a, b + 1)); if (n.length() != questions.size()) throw new java.io.IOException("contestó " + n.length() + " de " + questions.size());
            double[] y = new double[n.length()]; for (int i = 0; i < y.length; i++) y[i] = n.getDouble(i); return y;
        } finally { FINISH.remove(); if (think != null) THINK_HIGH.set(think); if (mine != null) SYSTEM.set(mine); if (temp != null) TEMP.set(temp); if (shown != null) PROGRESS.set(shown); }
    }

    static final String DAILY = Turns.DAILY, GONE = Turns.GONE;
    /** Gemini says which limit it was: the one of the whole day, or the one of a minute (then trying again helps). */
    static String limit(String body) { return body != null && body.contains("PerDay") ? Turns.SPENT : Turns.MINUTE; }
    /** The same, for the status line. */
    static String reason(String m, String engine) {
        return m.contains("minuto") ? engine + " pide esperar un minuto" : m.contains("Límite") || m.contains("429") ? engine + " llegó a su límite" : m.contains("tardó") ? engine + " tardó demasiado" : engine + " está saturado";
    }
    /** Why Gemini stopped writing, for the last answer on this thread ("MAX_TOKENS" = cut off before the end). */
    static final ThreadLocal<String> FINISH = new ThreadLocal<>();
    /** Requests waiting on Gemini right now: a pause closes them so the job stops at once (a read never notices
     *  a thread interrupt by itself). */
    private static final java.util.Set<HttpURLConnection> OPEN = java.util.concurrent.ConcurrentHashMap.newKeySet();
    static void cancelAll() { for (HttpURLConnection h : OPEN) try { h.disconnect(); } catch (Exception ignored) { } }
    /** The answer came back cut (too long, or blocked): the text is kept, but whoever uses it is told. */
    static boolean cutShort() { String f = FINISH.get(); return f != null && !f.isEmpty() && !f.equals("STOP"); }
    private static String callBody(String key, String model, JSONObject body) throws Exception {
        if (Boolean.TRUE.equals(PAYING.get())) try { return callBodyOnce(key, model, body); } catch (java.net.SocketTimeoutException e) { throw slow(e); }
        Usage.asked(model);
        boolean first = Turns.good(model) && Usage.mayGoFirst();
        try {
            String r;
            // "priority" goes before the others when Google is full, and its price list gives it free of charge to a free key.
            // It is not sure that it does something for one; if Google does not take it, it is asked as always from then on.
            try { r = callBodyOnce(key, model, first ? with(body, "service_tier", "priority") : body); }
            catch (Denied e) { if (!first) throw e; Usage.asked(model); r = callBodyOnce(key, model, body); Usage.notFirst(); Diag.note("Google no acepta prioridad con esta clave (" + e.getMessage() + ")."); }
            Usage.answered(model); return r;
        } catch (java.net.SocketTimeoutException e) { Usage.refused(model, "tardó"); throw slow(e); }
        catch (Turns.Refused e) { Usage.refused(model, String.valueOf(e.getMessage())); throw e; }
    }
    /** Google understood the request and does not accept it (400, 401 or 403). */
    private static final class Denied extends java.io.IOException { Denied(String m) { super(m); } }
    private static JSONObject with(JSONObject body, String name, Object value) throws Exception {
        JSONObject out = new JSONObject(); for (java.util.Iterator<String> i = body.keys(); i.hasNext(); ) { String k = i.next(); out.put(k, body.get(k)); } return out.put(name, value);
    }
    /** What a paid answer took is added to the month as soon as Google says it, also when the text can't be used. */
    static volatile java.util.function.Consumer<JSONObject> METER; // only the test with a real class sets it, to stop at a cost
    private static void pay(JSONObject usage) { java.util.function.Consumer<JSONObject> m = METER; if (m != null) m.accept(usage); if (Boolean.TRUE.equals(PAYING.get()) && Usage.app != null) Credit.paid(Usage.app, usage); }
    private static void served(HttpURLConnection h, String model) { if ("priority".equalsIgnoreCase(h.getHeaderField("x-gemini-service-tier"))) Usage.first(model); }
    /** Only the tests set it: a class is written from beginning to end without asking Google. */
    interface Pretend { String write(String model, String body) throws Exception; }
    static volatile Pretend PRETEND;
    private static String callBodyOnce(String key, String model, JSONObject body) throws Exception {
        FINISH.remove(); Pretend no = PRETEND; if (no != null) { String t = no.write(model, body.toString()); FINISH.set("STOP"); return t; }
        java.util.function.IntConsumer progress = PROGRESS.get();
        if (progress != null) return stream(key, model, body, progress);
        HttpURLConnection h = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent").openConnection();
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setConnectTimeout(20000);
        h.setReadTimeout(600000);
        h.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        h.setRequestProperty("x-goog-api-key", key);
        OPEN.add(h);
        try {
        try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = h.getResponseCode();
        InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) buf.write(b, 0, n); }
        String text = buf.toString("UTF-8");
        if (code == 404) throw new Turns.Refused(GONE);
        if (code == 400 && text.contains("API_KEY")) throw new Denied("La clave de Gemini no es válida.");
        if (code == 401 || code == 403) throw new Denied("La clave de Gemini no tiene permiso.");
        if (code == 429) throw new Turns.Refused(limit(text));
        if (code >= 500) throw new Turns.Refused("Gemini ocupado (" + code + ")");
        if (code == 400) throw new Denied("Gemini respondió 400");
        if (code >= 400) throw new java.io.IOException("Gemini respondió " + code);
        served(h, model);
        JSONObject res = new JSONObject(text); pay(res.optJSONObject("usageMetadata"));
        JSONArray candidates = res.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) throw new java.io.IOException("Gemini no devolvió texto.");
        FINISH.set(candidates.getJSONObject(0).optString("finishReason", ""));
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
        } finally { OPEN.remove(h); }
    }

    /** The same request, answered piece by piece (server-sent events), so the length written so far is known. */
    private static String stream(String key, String model, JSONObject body, java.util.function.IntConsumer progress) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":streamGenerateContent?alt=sse").openConnection();
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setConnectTimeout(20000);
        h.setReadTimeout(180000);
        h.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        h.setRequestProperty("x-goog-api-key", key);
        OPEN.add(h);
        try {
        try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = h.getResponseCode();
        if (code >= 400) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            InputStream in = h.getErrorStream();
            if (in != null) try (InputStream i = in) { byte[] b = new byte[16384]; int n; while ((n = i.read(b)) > 0) buf.write(b, 0, n); }
            String text = buf.toString("UTF-8");
            if (code == 404) throw new Turns.Refused(GONE);
            if (code == 400 && text.contains("API_KEY")) throw new Denied("La clave de Gemini no es válida.");
            if (code == 401 || code == 403) throw new Denied("La clave de Gemini no tiene permiso.");
            if (code == 429) throw new Turns.Refused(limit(text));
            if (code >= 500) throw new Turns.Refused("Gemini ocupado (" + code + ")");
            throw code == 400 ? new Denied("Gemini respondió 400") : new java.io.IOException("Gemini respondió " + code);
        }
        served(h, model);
        StringBuilder out = new StringBuilder(); JSONObject took = null;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.startsWith("data:")) continue;
                String data = line.substring(5).trim();
                if (data.isEmpty() || data.equals("[DONE]")) continue;
                JSONObject res;
                try { res = new JSONObject(data); } catch (Exception e) { continue; }
                if (res.optJSONObject("usageMetadata") != null) took = res.optJSONObject("usageMetadata"); // the last one counts everything
                JSONArray candidates = res.optJSONArray("candidates");
                if (candidates == null || candidates.length() == 0) continue;
                String why = candidates.getJSONObject(0).optString("finishReason", "");
                if (!why.isEmpty()) FINISH.set(why);
                JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
                JSONArray parts = content == null ? null : content.optJSONArray("parts");
                if (parts == null) continue;
                for (int i = 0; i < parts.length(); i++) {
                    JSONObject p = parts.getJSONObject(i);
                    if (p.optBoolean("thought")) continue;
                    out.append(p.optString("text"));
                }
                progress.accept(out.length());
            }
        } finally { pay(took); }
        // The stream ended without saying it finished: the connection was cut mid-answer.
        if (FINISH.get() == null) FINISH.set("CUT");
        if (out.toString().trim().isEmpty()) throw new java.io.IOException("Gemini no devolvió texto.");
        return out.toString().trim();
        } finally { OPEN.remove(h); }
    }
}
