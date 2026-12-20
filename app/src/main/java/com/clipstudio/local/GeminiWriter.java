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
        if (Usage.app == null) Usage.app = c.getApplicationContext();
        if (k == null) { k = SecretStore.get(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE), "key").trim(); cachedKey = k; }
        return k;
    }
    static void setKey(Context c, String key) {
        String k = key == null ? "" : key.trim();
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
        return new Retry("El servidor tardó demasiado en contestar.");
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
            if (code == 429) throw new Retry("Límite de solicitudes gratis de " + name + " (OpenRouter).");
            // OpenRouter's own words, so the cause is clear (a model with no free server, a privacy setting…).
            if (code == 404) throw new java.io.IOException("OpenRouter no encontró dónde correr " + name + " gratis: " + routerMessage(text));
            if (code >= 500) throw new Retry(name + " ocupado");
            if (code >= 400) throw new java.io.IOException("OpenRouter respondió " + code + ": " + text.substring(0, Math.min(200, text.length())));
            JSONObject res = new JSONObject(text);
            if (res.has("error")) throw new Retry(name + " ocupado: " + routerMessage(text));
            JSONArray ch = res.optJSONArray("choices");
            if (ch == null || ch.length() == 0) throw new Retry(name + " no devolvió texto");
            JSONObject c0 = ch.getJSONObject(0);
            FINISH.set("length".equals(c0.optString("finish_reason")) ? "MAX_TOKENS" : "STOP");
            String out = c0.optJSONObject("message") == null ? "" : c0.getJSONObject("message").optString("content", "");
            // Some models put their thinking between <think> tags: only the answer stays.
            out = out.replaceAll("(?s)<think>.*?</think>", "").trim();
            if (out.isEmpty()) throw new Retry(name + " no devolvió texto");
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

    /**
     * A second reader for a translated page: Gemma (same key, its own free allowance, so Gemini's is not spent)
     * compares the Hebrew with the Spanish and lists only what is missing, added or changed in meaning.
     * Returns null when the page is faithful, or the problems in a few words.
     */
    static String reviewTranslation(String key, String hebrew, String spanish) {
        try {
            String prompt = "Compara esta página en hebreo con su traducción al español. No corrijas el estilo. Responde SOLO \"OK\" si la traducción "
                    + "contiene todas las ideas, nombres, fuentes y números del original sin agregar nada. Si no, responde en una o dos líneas qué falta, "
                    + "qué se agregó o qué cambió de sentido.\n\nHEBREO:\n" + hebrew + "\n\nESPAÑOL:\n" + spanish;
            if (prompt.length() > GEMMA_MAX_CHARS) return null;
            String r = call(key, GEMMA, prompt, 400).trim();
            return r.isEmpty() || r.toUpperCase(java.util.Locale.ROOT).startsWith("OK") ? null : r;
        } catch (Exception e) { return null; }
    }

    /**
     * The meaning check of one written section: Gemma (its own free allowance) reads the stretch of the class and
     * the section, and copies back, word for word, only the sentences whose content was not said there (a story,
     * a person, a source, a claim). Rewording is fine. Returns those sentences; empty when all is faithful or when
     * the check could not run (better no red than red everywhere).
     */
    static java.util.List<String> unsupported(String key, String stretch, String section) {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            String prompt = "Eres revisor de fidelidad. Abajo está un FRAGMENTO de una clase (transcripción, con errores de oído) y la REDACCIÓN de ese fragmento. "
                    + "Que la redacción use otras palabras, ordene o resuma está bien. Busca solo frases de la REDACCIÓN cuyo CONTENIDO no está en el fragmento: "
                    + "historias, personas, lugares, fuentes, números o afirmaciones que la clase no dijo. "
                    + "Si todo está en el fragmento responde solo: NINGUNA. Si no, copia cada frase inventada EXACTAMENTE como está en la redacción, una por línea, sin explicar."
                    + "\n\nFRAGMENTO:\n" + stretch + "\n\nREDACCIÓN:\n" + section;
            if (prompt.length() > GEMMA_MAX_CHARS) return out;
            String r = call(key, GEMMA, prompt, 1200).trim();
            if (r.toUpperCase(java.util.Locale.ROOT).startsWith("NINGUNA")) return out;
            for (String line : r.split("\n")) {
                String s = line.replaceAll("^[\\s•*\\-\\d.)]+", "").replaceAll("^\"|\"$", "").trim();
                if (s.length() >= 25 && section.contains(s)) out.add(s);
            }
        } catch (Exception ignored) { }
        return out;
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

    static String translateBlock(String key, java.util.List<String> pages, String glossary, String dictionary, String style,
                                 String before, String mine, String examples) throws Exception {
        StringBuilder he = new StringBuilder();
        for (int k = 0; k < pages.size(); k++) he.append("=== PÁGINA ").append(k + 1).append(" ===\n").append(pages.get(k)).append("\n\n");
        boolean own = mine != null && !mine.trim().isEmpty();
        String prompt = "Escribe en español estas " + pages.size() + " páginas de un libro de Torá en hebreo, como un autor que escribe directamente en español para lectores de México y Latinoamérica.\n"
                + "TRABAJA ASÍ (en tu cabeza, no lo escribas):\n"
                + "1. Lee todas las páginas y entiende el argumento: qué pregunta se plantea, qué responde, cómo se conecta cada idea con la siguiente.\n"
                + "2. Redacta cada idea en español natural, con frases completas y conectores (porque, por eso, sin embargo, es decir, así), nunca palabra por palabra ni con el orden del hebreo.\n"
                + "3. Revisa tu borrador y corrige: frases que suenan a traducción; ideas sueltas sin lógica; citas en hebreo o arameo sin traducir; palabras hebreas comunes que debían ir en español; nombres mal escritos; algo omitido o agregado.\n"
                + "4. Entrega SOLO la versión corregida.\n"
                + "REGLAS: completo y en orden, sin omitir ni inventar nada. Los Pesukim, Midrashim y frases del Talmud citados se TRADUCEN al español entre comillas, con su fuente entre corchetes en fonética ([Bamidbar 20, 12], [Taanit 24B]). "
                + "Palabras hebreas comunes en español (adam = la persona, ger = extranjero, kohen = sacerdote, salvo como título). Solo quedan en hebreo los términos que el lector usa así (Hashem, Rab, Pasuk, Shabat, Bet Hamidrash, Jajamim, Teshubá, Mitzvot, Tzadik, Guemará, Midrash, Perashá), en *cursiva* si son transliteración. "
                + "Nombres en fonética: Moshé, Aharón, Yaakob, Itzjak, Rabí Israel Salanter, el Netziv, el Jatam Sofer, Raba. Nunca \"Dios\": Hashem. Toda pregunta con ¿ y toda exclamación con ¡ al inicio. "
                + "Los corchetes [ ] son SOLO para fuentes; una aclaración o relato entre paréntesis del original va entre paréntesis o integrada en la frase. Folios sin coma: [Zohar, Bamidbar 219B]. Lugares: Yerushalaim, Yam Suf, Mitzráyim. \"Dios\" solo dentro de un Pasuk que dice \"Hashem tu Dios\"; expresiones como \"Dios nos libre\" van como \"Hashem nos libre\". TONO: claro, cálido y con vocabulario rico de libro; palabras expresivas como \"impera\", \"abrasador\" o \"paraje\" son bienvenidas cuando suenan naturales; evita solo el relleno vacío que no presenta nada. ENLACES: el texto debe fluir como un libro. En cada cambio de idea, antes de una cita, de una pregunta, de su respuesta, de un relato y de la conclusión, escribe una frase de enlace propia que nazca del contenido de ESE momento (qué se va a citar, qué se pregunta, qué se responde). Nunca copies frases hechas ni fórmulas de ejemplo, y nunca pongas una frase de enlace que no corresponda a lo que sigue. Cada párrafo retoma algo del anterior. LÉXICO: no repitas la misma palabra en oraciones seguidas; alterna sinónimos naturales (enseñar, explicar, mostrar; decir, afirmar), sin tocar Hashem, Torá, Pasuk, Mitzvá. Verbos precisos. Ningún párrafo empieza igual que el anterior. CONSERVA LA ESTRUCTURA: cada subtítulo del original se TRADUCE al español y sale solo en su línea con ## delante (jamás dejes una línea en hebreo) (nunca lo conviertas en una oración del texto), mismos párrafos y mismo orden. Las citas de Pesukim dentro del Midrash llevan su fuente si el original la da. Subtítulos del original solos en su línea con ## delante. Comillas dobles rectas. Sin punto y coma, guiones ni rayas.\n"
                + (examples == null || examples.trim().isEmpty() ? "" : "\n" + examples.trim() + "\n")
                + "\nGlosario del libro (para traducir igual los mismos términos; si una entrada es transliteración literal, tradúcela mejor):\n" + (glossary == null ? "" : glossary)
                + "\nDiccionario del lector (grafías):\n" + (dictionary == null ? "" : dictionary)
                + "\nPreferencias de estilo: " + (style == null ? "" : style)
                + (before == null || before.isEmpty() ? "" : "\nCómo termina la página anterior (para enlazar, no lo repitas):\n" + before)
                + "\n\nFORMATO DE RESPUESTA: cada página empieza con su marca exacta (=== PÁGINA 1 ===, === PÁGINA 2 ===...) y respeta dónde termina cada página del original. "
                + "Al final, una línea que empiece con GLOSARIO: con los términos importantes y cómo los tradujiste, así: término hebreo = traducción; término hebreo = traducción"
                + (own ? "\nSigue además tus instrucciones de sistema; la marca de página y la línea GLOSARIO: son la única excepción a \"solo el texto final\"." : "")
                + "\n\nPÁGINAS EN HEBREO:\n" + he;
        if (own) SYSTEM.set(mine.trim());
        try { return EditorialProtocol.checked(generateBest(key, prompt), FINISH.get()); }
        finally { SYSTEM.remove(); }
    }

    /**
     * Second pass, the author's own editing: the draft (already faithful) is rewritten the way he turned the app's
     * drafts into his published books. He is shown several short real pairs BORRADOR → COMO LO DEJÓ, the ones closest
     * to this draft, so the model copies his editing moves (frame each source, explain what it teaches, link the
     * paragraphs, a touch of tone and scene) and not a list of rules.
     */
    static String editAsAuthor(String key, String draftWithMarkers, int pages, String previous, String examples, String manual, String mine) throws Exception {
        String prompt = "Eres el autor de este libro de Torá en español y estás editando el borrador de una traducción para dejarlo listo para publicar.\n"
                + "El borrador es fiel pero suena seco y cortante: frases breves una tras otra, ideas que se dicen sin presentarlas ni explicarlas. "
                + "Abajo tienes EJEMPLOS REALES de cómo editaste tú borradores de la app. Fíjate en lo que haces al editar:\n"
                + "- presentas cada fuente y cada cita, y después de citarla explicas con tus palabras qué enseña;\n"
                + "- unes frases cortas en oraciones con hilo (que, porque, por eso, es decir, así), y cada párrafo retoma algo del anterior;\n"
                + "- das tono y escena a los relatos (cómo habló alguien, qué sintió, qué gesto hizo) cuando el sentido lo pide;\n"
                + "- el vocabulario es más rico y preciso y el ritmo natural, como un libro escrito en español desde el principio; tu versión suele quedar algo más larga que el borrador;\n"
                + "- conservas todas las ideas, fuentes, citas, nombres y números, y no agregas enseñanzas, historias, fuentes ni datos nuevos.\n\n"
                + (examples == null || examples.trim().isEmpty() ? "" : examples.trim() + "\n\n")
                + (manual == null || manual.isEmpty() ? "" : "Tu manual editorial (para recordar tu voz y tus grafías):\n" + manual + "\n\n")
                + (previous == null || previous.isEmpty() ? "" : "CÓMO TERMINA LA PÁGINA ANTERIOR (para enlazar, no la repitas):\n" + previous + "\n\n")
                + "AHORA EDITA ASÍ ESTE BORRADOR NUEVO (" + pages + (pages == 1 ? " página" : " páginas") + "). Conserva exactamente las marcas === PÁGINA n === y que cada página tenga lo suyo. "
                + "Subtítulos solos en su línea con ##. Comillas dobles rectas. Sin punto y coma ni rayas. Responde solo con el texto editado.\n\nBORRADOR:\n" + draftWithMarkers;
        if (mine != null && !mine.trim().isEmpty()) SYSTEM.set(mine.trim());
        TEMP.set(0.6);
        String mix = MIX.get(); MIX.remove(); // one engine edits (the mix would spend three requests per block)
        try { return EditorialProtocol.checked(generateBest(key, prompt), FINISH.get()); }
        finally { SYSTEM.remove(); TEMP.remove(); if (mix != null) MIX.set(mix); }
    }

    // ---- Retelling (books): notes first, then his own text from the notes, never from the Hebrew -------------------
    /** The fixed word rules both steps share (names, terms, punctuation). */
    static final String BOOK_TERMS = "Pesukim, Midrashim y frases del Talmud citados se TRADUCEN al español (nunca transliterados), con su fuente entre corchetes en fonética ([Bamidbar 20, 12], [Taanit 24B], folios sin coma: [Zohar, Bamidbar 219B]). "
            + "Palabras hebreas comunes en español (adam = la persona, ger = extranjero, kohen = sacerdote, salvo como título). Solo quedan en hebreo los términos que el lector usa así (Hashem, Rab, Pasuk, Shabat, Bet Hamidrash, Jajamim, Teshubá, Mitzvot, Tzadik, Guemará, Midrash, Perashá). "
            + "Nombres en fonética: Moshé, Aharón, Yaakob, Itzjak, Rabí Israel Salanter, el Netziv, el Jatam Sofer, Raba. Lugares: Yerushalaim, Yam Suf, Mitzráyim. Nunca \"Dios\": Hashem (salvo dentro de un Pasuk que dice \"Hashem tu Dios\"). ";

    /**
     * Step 1 of a retold block: what each page says, as numbered notes in Spanish (no prose). The writer gets only
     * these, so the Hebrew sentence order has nothing to pull on. Quotes come already translated, to be kept word
     * for word; subtitles as ## lines; a GLOSARIO line at the end.
     */
    static String notesBlock(String key, java.util.List<String> pages, String glossary, String dictionary) throws Exception {
        StringBuilder he = new StringBuilder();
        for (int k = 0; k < pages.size(); k++) he.append("=== PÁGINA ").append(k + 1).append(" ===\n").append(pages.get(k)).append("\n\n");
        String prompt = "Lee estas " + pages.size() + (pages.size() == 1 ? " página" : " páginas") + " de un libro de Torá en hebreo y escribe, en español, las NOTAS DE CONTENIDO de cada página, "
                + "para que un escritor pueda contarla de nuevo sin ver el hebreo. NO redactes prosa ni traduzcas frase por frase: anota lo que se dice.\n"
                + "- Una nota por línea, numeradas desde 1 en cada página (1. 2. 3.), en el orden del original.\n"
                + "- Cada nota dice UNA cosa: una idea, un argumento, una pregunta, su respuesta, un paso de un relato (quién, qué hizo, qué dijo), un ejemplo, una comparación, una conclusión, una exhortación.\n"
                + "- Anota TODO, también los detalles pequeños, números, nombres, matices y el tono (\"lo dice con asombro\", \"lo compara con\", \"lo cuenta en primera persona\"). Nada puede faltar ni sobrar.\n"
                + "- Subtítulos del original: una línea que empiece con ## y el subtítulo traducido al español.\n"
                + "- Citas (Pasuk, Mishná, Guemará, Midrash, Zohar, comentaristas): una línea CITA: \"la cita completa traducida al español\" [Fuente]. Si el original no da la fuente, sin corchetes.\n"
                + "TÉRMINOS: " + BOOK_TERMS + "\n"
                + "Glosario del libro (para traducir igual los mismos términos):\n" + (glossary == null ? "" : glossary)
                + "\nDiccionario del lector (grafías):\n" + (dictionary == null ? "" : dictionary)
                + "\n\nFORMATO DE RESPUESTA: cada página empieza con su marca exacta (=== PÁGINA 1 ===, === PÁGINA 2 ===...). "
                + "Al final, una línea que empiece con GLOSARIO: con los términos importantes y cómo los tradujiste, así: término hebreo = traducción; término hebreo = traducción"
                + "\n\nPÁGINAS EN HEBREO:\n" + he;
        String mix = MIX.get(); MIX.remove(); // one engine (the mix would spend three requests)
        try { return EditorialProtocol.checked(generateBest(key, prompt), FINISH.get()); }
        finally { if (mix != null) MIX.set(mix); }
    }

    /**
     * Step 2: each page written by him from its notes, in his voice (his own passages as the model), not translated.
     * Every note stays and in its order, quotes word for word, subtitles as they are; nothing that is not in the notes.
     */
    static String writeFromNotes(String key, String notesWithMarkers, int pages, String previous, String passages,
                                 String expressions, String manual, String corrections, String dictionary, String mine) throws Exception {
        String prompt = "Eres el autor de este libro de Torá en español. Abajo están las NOTAS de " + pages + (pages == 1 ? " página" : " páginas")
                + ": todo lo que dice cada página, en orden. Escribe cada página como tú se la contarías a tus lectores, con tu voz, como en TUS PASAJES de abajo. "
                + "No es una traducción: es tu propio texto de libro, escrito a partir de las notas.\n"
                + "CÓMO ESCRIBES (míralo en tus pasajes):\n"
                + "- presentas cada idea antes de decirla y anuncias las preguntas antes de hacerlas;\n"
                + "- unes varias notas en un mismo párrafo con hilo, y después de cada cita explicas con tus palabras qué enseña;\n"
                + "- frases completas y fluidas, conectores naturales, vocabulario rico y ritmo de libro; los relatos con escena y tono;\n"
                + "- cada párrafo retoma algo del anterior; nada suena a lista ni a traducción.\n"
                + "LO QUE NO CAMBIA:\n"
                + "- Todas las notas tienen que estar, en su orden. Puedes unir dos notas en una frase, nunca saltarte una.\n"
                + "- No agregues enseñanzas, relatos, fuentes, datos ni ejemplos que no estén en las notas.\n"
                + "- Cada CITA va con sus palabras exactas entre comillas y su fuente entre corchetes.\n"
                + "- Cada línea ## sale igual, sola en su línea con ## delante.\n"
                + "- Nunca menciones las notas ni que esto es un texto reescrito.\n"
                + "TÉRMINOS: " + BOOK_TERMS + "Toda pregunta con ¿ y toda exclamación con ¡ al inicio. Comillas dobles rectas. Sin punto y coma, guiones ni rayas.\n\n"
                + (passages == null || passages.trim().isEmpty() ? "" : "TUS PASAJES (imita su voz y su manera de desarrollar; NO tomes de aquí ninguna idea, relato ni fuente):\n" + passages.trim() + "\n\n")
                + (expressions == null || expressions.trim().isEmpty() ? "" : "EXPRESIONES TUYAS que corresponden a estas páginas (úsalas donde encajen):\n" + expressions.trim() + "\n\n")
                + (manual == null || manual.isEmpty() ? "" : "Tu manual editorial:\n" + manual + "\n\n")
                + (corrections == null || corrections.isEmpty() ? "" : corrections + "\n\n")
                + (dictionary == null || dictionary.isEmpty() ? "" : "Diccionario del lector (grafías):\n" + dictionary + "\n\n")
                + (previous == null || previous.isEmpty() ? "" : "CÓMO TERMINA LA PÁGINA ANTERIOR (para enlazar, no la repitas):\n" + previous + "\n\n")
                + "FORMATO DE RESPUESTA: cada página empieza con su marca exacta (=== PÁGINA 1 ===, === PÁGINA 2 ===...) y tiene solo lo de sus notas. Responde solo con el texto.\n\n"
                + "NOTAS:\n" + notesWithMarkers;
        if (mine != null && !mine.trim().isEmpty()) SYSTEM.set(mine.trim());
        TEMP.set(0.7);
        String mix = MIX.get(); MIX.remove();
        try { return EditorialProtocol.checked(generateBest(key, prompt), FINISH.get()); }
        finally { SYSTEM.remove(); TEMP.remove(); if (mix != null) MIX.set(mix); }
    }

    /**
     * Step 3, on Gemma (same key, its own and much larger free allowance): is every note of the page in the text?
     * null = all there; "" = could not check; otherwise the numbers of the notes it did not find ("3, 7").
     */
    static String notesCheck(String key, String notes, String text) throws java.io.InterruptedIOException {
        String prompt = "Abajo están las NOTAS numeradas de una página y el TEXTO que se escribió a partir de ellas. Revisa nota por nota si su contenido está en el TEXTO "
                + "(con otras palabras está bien; unida a otra nota también). Responde SOLO \"OK\" si están todas, o \"FALTAN: \" y los números de las que no están (por ejemplo FALTAN: 3, 7). Nada más.\n\n"
                + "NOTAS:\n" + notes + "\n\nTEXTO:\n" + text;
        if (prompt.length() > GEMMA_MAX_CHARS) return "";
        try { return missingNotes(call(key, GEMMA, prompt, 200)); }
        catch (java.io.InterruptedIOException e) { throw e; }
        catch (Exception e) { return ""; }
    }
    /** Gemma's answer read: null when OK, the note numbers when some are missing, "" when it said neither. */
    static String missingNotes(String answer) {
        String a = answer == null ? "" : answer.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)FALTAN\\s*:?\\s*([\\d ,y]+)").matcher(a);
        if (m.find()) {
            java.util.List<String> n = new java.util.ArrayList<>();
            java.util.regex.Matcher d = java.util.regex.Pattern.compile("\\d+").matcher(m.group(1));
            while (d.find()) n.add(d.group());
            if (!n.isEmpty()) return String.join(", ", n);
        }
        return a.replaceAll("[^A-Za-z]", "").equalsIgnoreCase("OK") ? null : "";
    }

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
    private static final java.util.Map<String, Long> SPENT = new java.util.concurrent.ConcurrentHashMap<>();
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
            Usage.count(m); BEST_USED.set(m); return r;
        }
        Exception last = null;
        String[] models = ONLY.get() != null ? ONLY.get() : BEST;
        // Books (a short list of their own) never skip a model: skipping every one of them for an hour after one
        // "límite" made each try fail at once without even asking Gemini ("Gemini no respondió", again and again).
        boolean skip = ONLY.get() == null;
        for (String model : models) {
            Long until = SPENT.get(model);
            if (skip && models.length > 1 && until != null && until > System.currentTimeMillis()) continue;
            try { String r = call(key, model, prompt); Usage.count(model); BEST_USED.set(model); return r; }
            catch (Retry e) {
                last = e;
                // The stronger model out of use for a while: skip it for an hour instead of asking each block.
                if (e.getMessage().startsWith("Límite") && !model.equals(BEST[BEST.length - 1])) SPENT.put(model, System.currentTimeMillis() + 60 * 60_000L);
            }
        }
        if (last == null) {
            // All of them were set aside for a while: ask the last one anyway rather than fail without asking.
            String model = models[models.length - 1];
            String r = call(key, model, prompt); Usage.count(model); BEST_USED.set(model); return r;
        }
        Usage.limited();
        throw last;
    }

    /** One stretch of the class, written up on its own: only this stretch is in front of Gemini. */
    static String section(String key, String stretch, String dictionary, String style, String title, int index, int total, String before) throws Exception {
        String prompt = EditorialProtocol.RULES
                + "\nESTA ES LA SECCIÓN " + (index + 1) + " DE " + total + " DE LA CLASE. Redacta SOLO lo que dice este fragmento, completo y en su orden. "
                + "No agregues nada que no esté en él: ni historias, ni personas, ni fuentes, ni conclusiones de otras partes. "
                + (index == 0 ? "" : "No pongas introducción: continúa el capítulo. ")
                + (index + 1 == total ? "" : "No cierres el capítulo ni pongas conclusión: sigue otra sección. ")
                + "\nDiccionario de grafía (no fuente de hechos):\n" + (dictionary == null ? "" : dictionary)
                + "\nPreferencias de estilo, subordinadas al protocolo (no son fuente de hechos): " + (style == null ? "" : style)
                + "\nTítulo de la clase: " + (title == null ? "" : title)
                + (before == null || before.isEmpty() ? "" : "\nÚltimo párrafo ya redactado (solo para continuar con naturalidad; no lo repitas):\n" + before)
                + "\n\nFRAGMENTO DE LA TRANSCRIPCIÓN:\n" + stretch;
        return EditorialProtocol.checked(generate(key, prompt), FINISH.get());
    }

    /** How the text may be marked: the Word turns *x* into italics; nothing else should appear as symbols. */
    static final String FORMAT = "- Formato: solo '## ' para subtítulos y *asteriscos* para cursiva de palabras en hebreo transliterado (*Tov*). "
            + "No uses ###, negritas, listas con guiones ni otros símbolos. Comillas siempre “ ”, nunca « ».\n"
            + "- No escribas letras hebreas: solo la transliteración. Si de verdad hace falta el hebreo, va después y entre paréntesis: *Hakadosh Baruj Hu* (הקדוש ברוך הוא).\n"
            + "- Escribe siempre «Rab» con B (Rab Shaul, el Rab), nunca «Rav».\n";

    static String brief(String key, String full) throws Exception { return brief(key, full, "es", 0); }
    static String brief(String key, String full, String language) throws Exception { return brief(key, full, language, 0); }

    /** A folleto over its page limit, brought down to at most {@code words} words (the essential teachings stay). */
    static String shorten(String key, String text, int words, String language) throws Exception {
        return generate(key, "Escribe en " + ClassLanguage.word(language) + ". Este folleto es demasiado largo. Reescríbelo con un MÁXIMO ESTRICTO de " + words
                + " palabras (cuenta las palabras: no pases de " + words + "). Quita repeticiones y detalles secundarios; deja las enseñanzas principales con su explicación. "
                + "No agregues nada que no esté en el texto. Conserva los títulos con ## y el mismo estilo.\n\nFOLLETO:\n" + text);
    }

    /** @param words most words the folleto may have (0 = as long as it needs). */
    static String brief(String key, String full, String language, int words) throws Exception {
        // "Sin límite" used to come back as three short points: without a number Gemini keeps a folleto tiny. Now it
        // gets a real size (about half the class as written) and is told to keep every teaching.
        int fullWords = full.trim().isEmpty() ? 0 : full.trim().split("\\s+").length;
        int floor = Math.max(500, Math.round(fullWords * .45f));
        String length = words > 0 ? "de unas " + words + " palabras"
                : "SIN límite de hojas: haz una redacción completa de la clase, no un resumen. De al menos " + floor
                  + " palabras (más si hace falta), con TODAS las enseñanzas, explicaciones, historias y pruebas, una por una";
        return generate(key, "Escribe en " + ClassLanguage.word(language) + ". Con base en esta clase ya redactada, escribe un folleto semanal " + length + ".\n\n"
                + "Reglas:\n"
                + "- Cada enseñanza va SIEMPRE con su explicación: el porqué, la prueba, la historia o el ejemplo que la sostiene. "
                + "Quien no escuchó la clase debe entender cada idea completa.\n"
                + "- Nunca quites una idea importante." + (words > 0 ? " Si con todas pasarías de " + words + " palabras, pon primero lo esencial y "
                + "empieza con '!! ' cada párrafo que sobraría (así la persona decide después si lo deja)." : "") + "\n"
                + "- Sigue el orden de la clase, con subtítulos '## '. Bien redactado, sin repeticiones.\n"
                + FORMAT
                + "- No agregues nada que no esté en el texto. Responde solo con el folleto.\n\nCLASE:\n" + full);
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
    static final class Line { final double start; final String text; Line(double s, String t) { start = s; text = t; } }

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
            for (int part = 0; part < parts; part++) if (got[part] != null) lines.addAll(got[part]);
            lines = join(lines);
            if (lines.size() < 3) throw new java.io.IOException("Gemini no devolvió la transcripción.");
            return lines;
        } finally {
            try { HttpURLConnection d = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/" + name).openConnection();
                d.setRequestMethod("DELETE"); d.setRequestProperty("x-goog-api-key", key); d.getResponseCode(); } catch (Exception ignored) { }
        }
    }

    /** Gets each part as soon as Gemini finishes it, so it is saved right away. */
    interface PartSink { void done(int part, java.util.List<Line> lines) throws Exception; }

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
        status.set("Gemini está escuchando la clase · " + (parts - todo.size()) + " de " + parts + " partes (" + (100 * (parts - todo.size()) / parts) + "%)");
        try {
            for (int p0 : todo) {
                final int p = p0;
                done.submit(() -> {
                    double a = p * PART, b = Math.min(duration, a + PART);
                    // Each part is heard with a few seconds of the parts beside it, so a sentence cut by the border is
                    // heard whole; then only the lines that start inside the part itself are kept (no repeats).
                    double ca = Math.max(0, a - OVERLAP), cb = Math.min(duration, b + OVERLAP);
                    File f = new File(dir, "part" + p);
                    try {
                        String t = AudioCut.cut(c, audio, ca, cb, f);
                        if (t == null) throw new java.io.IOException("No se pudo cortar el audio.");
                        byte[] bytes = java.nio.file.Files.readAllBytes(f.toPath());
                        java.util.List<Line> heard = listenInline(key, t, android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), ca, cb, terms, language);
                        java.util.List<Line> got = heard == null ? null : inside(heard, a, b, b >= duration);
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
                if (f == null) continue;
                try { f.get(); } catch (java.util.concurrent.ExecutionException e) {
                    Throwable cause = e.getCause();
                    throw cause instanceof Exception ? (Exception) cause : new java.io.IOException(String.valueOf(cause));
                }
                finished++;
                int have = parts - todo.size() + finished;
                status.set("Gemini está escuchando la clase · " + have + " de " + parts + " partes (" + (100 * have / parts) + "%)"
                        + (missing.isEmpty() ? "" : " · " + missing.size() + " para el teléfono"));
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
     * Lines put together in order. Nothing is dropped for being said again (the Rab may repeat himself on purpose);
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
    private static boolean nearBorder(double t) { double r = t % PART; return r < OVERLAP + 3 || r > PART - OVERLAP - 3; }
    /** Mostly the same words (the two parts may write a word differently). */
    static boolean same(String x, String y) {
        java.util.Set<String> a = new java.util.HashSet<>(), b = new java.util.HashSet<>();
        for (String w : norm(x).split("\\s+")) if (w.length() > 2) a.add(w);
        for (String w : norm(y).split("\\s+")) if (w.length() > 2) b.add(w);
        if (a.size() < 3 || b.size() < 3) return norm(x).equals(norm(y));
        java.util.Set<String> both = new java.util.HashSet<>(a); both.retainAll(b);
        return both.size() >= .7 * Math.min(a.size(), b.size());
    }

    /** One stretch sent as its own audio; times come back from its start and are moved to the class's clock. */
    private static java.util.List<Line> listenInline(String key, String mime, String base64, double a, double b, String terms, String language) throws Exception {
        for (int attempt = 0; attempt < 4; attempt++) {
            String prompt = "Transcribe en " + ClassLanguage.word(language) + " (el idioma de la clase, sin traducir), palabra por palabra y sin resumir, todo este audio. "
                    + "Es un trozo de una clase de Torá: escribe los términos hebreos con esta grafía cuando aparezcan: " + (terms == null ? "" : terms) + ". "
                    + "No completes lo que no se oye, ni inventes palabras o historias durante silencios. Si una palabra no se entiende, escribe [inaudible]. "
                    + "Una frase por línea, cada una con su tiempo desde el inicio de ESTE audio, así: [mm:ss] texto. "
                    + "No agregues nada más: ni títulos, ni notas, ni comentarios.";
            JSONObject body = new JSONObject()
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                            .put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime).put("data", base64)))
                            .put(new JSONObject().put("text", prompt)))))
                    .put("generationConfig", new JSONObject().put("maxOutputTokens", 32768).put("temperature", 0).put("seed", 7));
            String text;
            try { text = EditorialProtocol.checked(generateBody(key, body), FINISH.get()); }
            catch (java.io.IOException e) {
                // The free allowance per minute ran out with three at once: wait a little and ask again.
                if (String.valueOf(e.getMessage()).contains("uso gratuito") && attempt < 3) { Thread.sleep(20000L * (attempt + 1)); continue; }
                throw e;
            }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*\\[(?:(\\d{1,2}):)?(\\d{1,3}):(\\d{2})(?:\\.\\d+)?\\]\\s*(.+)$", java.util.regex.Pattern.MULTILINE).matcher(text);
            java.util.List<Line> these = new java.util.ArrayList<>();
            double len = b - a;
            while (m.find()) {
                double t = (m.group(1) == null ? 0 : Integer.parseInt(m.group(1)) * 3600) + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
                if (t > len + 5) continue;
                String line = m.group(4).trim();
                if (!line.isEmpty()) these.add(new Line(a + Math.min(t, len), line));
            }
            if (!looping(these, a, b)) return these;
            if (attempt >= 1) return null; // still in a loop: the phone hears this part instead
        }
        return null;
    }

    /** One five-minute part, asked again once if it comes back in a loop. */
    private static java.util.List<Line> listenPart(String key, String mime, String fileUri, int part, double duration, String terms, String language) throws Exception {
        double a = part * PART, b = Math.min(duration, a + PART);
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
    static final double OVERLAP = 10.0;
    /** The lines that start inside [a, b) (the last part keeps its end too). */
    static java.util.List<Line> inside(java.util.List<Line> lines, double a, double b, boolean last) {
        java.util.List<Line> out = new java.util.ArrayList<>();
        for (Line l : lines) if (l.start >= a - .5 && (l.start < b || last)) out.add(l);
        return out;
    }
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

    private static String clock(double s) { int t = (int) s; return String.format(java.util.Locale.US, "%02d:%02d", t / 60, t % 60); }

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
        Exception last = null;
        for (String model : MODELS) {
            try { return callBody(key, model, body); } catch (Retry e) { if (last == null || !last.getMessage().startsWith("Límite de solicitudes")) last = e; }
        }
        throw last == null ? new java.io.IOException("Gemini no respondió") : last;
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

    /** A red part of the folleto said in one or two sentences, same voice, nothing invented. */
    static String shorten(String key, String paragraph) throws Exception {
        return generate(key, "Resume este párrafo de un folleto de Torá en una o dos oraciones, en español, con el mismo tono. "
                + "Conserva la idea principal; no agregues nada. Sin comillas ni símbolos de formato, salvo *cursiva* para palabras en hebreo transliterado. "
                + "Escribe «Rab» con B. Responde solo con el texto.\n\n" + paragraph).trim();
    }

    private static String generate(String key, String prompt) throws Exception { return generate(key, prompt, true); }
    private static String generate(String key, String prompt, boolean gemma) throws Exception {
        LAST_MODEL.remove();
        Exception last = null;
        for (String model : MODELS) {
            try { return call(key, model, prompt); }
            catch (Retry e) { if (last == null || !last.getMessage().startsWith("Límite de solicitudes")) last = e; }
        }
        // Text work only (never listening): when every Gemini model is out of free use, Gemma, on the same key and
        // with a much larger free allowance per day, writes it, so the job keeps going instead of waiting.
        if (gemma && prompt.length() < GEMMA_MAX_CHARS) try { String r = call(key, GEMMA, prompt, 8192); LAST_MODEL.set(GEMMA); return r; }
        catch (Exception e) { if (e instanceof java.io.InterruptedIOException) throw e; }
        throw last == null ? new java.io.IOException("Gemini no respondió") : last;
    }
    static final String GEMMA = "gemma-3-27b-it";
    /** Gemma's free use counts 15,000 tokens a minute: a prompt has to fit well inside that. */
    static final int GEMMA_MAX_CHARS = 36000;
    /** Which model wrote the last answer on this thread, when it was not Gemini. */
    static final ThreadLocal<String> LAST_MODEL = new ThreadLocal<>();

    /** A different temperature for the next calls on this thread (the writer's pass is freer). */
    static final ThreadLocal<Double> TEMP = new ThreadLocal<>();

    /** A system instruction for the next calls on this thread (his translation prompt). */
    static final ThreadLocal<String> SYSTEM = new ThreadLocal<>();

    private static final class Retry extends java.io.IOException { Retry(String m) { super(m); } }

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
        if (SYSTEM.get() != null && model.startsWith("gemini"))
            body.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", SYSTEM.get()))));
        // Books: Flash thinks as much as it can before writing (free: still one request, only slower). Understanding
        // the Hebrew and planning how the author would say it is what keeps it from translating word for word.
        if (Boolean.TRUE.equals(THINK_HIGH.get()) && model.startsWith("gemini-3")) {
            body.getJSONObject("generationConfig").put("thinkingConfig", new JSONObject().put("thinkingLevel", "high"));
            try { return callBody(key, model, body); }
            catch (Retry e) { throw e; }
            catch (Exception e) {
                // A model that does not take the setting: the same request without it.
                String m = String.valueOf(e.getMessage()).toLowerCase();
                if (m.contains("think") || m.contains("400")) { body.getJSONObject("generationConfig").remove("thinkingConfig"); return callBody(key, model, body); }
                throw e;
            }
        }
        return callBody(key, model, body);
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
        try { return callBodyOnce(key, model, body); } catch (java.net.SocketTimeoutException e) { throw slow(e); }
    }
    private static String callBodyOnce(String key, String model, JSONObject body) throws Exception {
        FINISH.remove();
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
        if (code == 404) throw new Retry("modelo no disponible");
        if (code == 400 && text.contains("API_KEY")) throw new java.io.IOException("La clave de Gemini no es válida.");
        if (code == 401 || code == 403) throw new java.io.IOException("La clave de Gemini no tiene permiso.");
        if (code == 429) throw new Retry("Límite de solicitudes de Gemini para este modelo.");
        if (code >= 500) throw new Retry("Gemini ocupado");
        if (code >= 400) throw new java.io.IOException("Gemini respondió " + code);
        JSONObject res = new JSONObject(text);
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
            if (code == 404) throw new Retry("modelo no disponible");
            if (code == 400 && text.contains("API_KEY")) throw new java.io.IOException("La clave de Gemini no es válida.");
            if (code == 401 || code == 403) throw new java.io.IOException("La clave de Gemini no tiene permiso.");
            if (code == 429) throw new Retry("Límite de solicitudes de Gemini para este modelo.");
            if (code >= 500) throw new Retry("Gemini ocupado");
            throw new java.io.IOException("Gemini respondió " + code);
        }
        StringBuilder out = new StringBuilder();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.startsWith("data:")) continue;
                String data = line.substring(5).trim();
                if (data.isEmpty() || data.equals("[DONE]")) continue;
                JSONObject res;
                try { res = new JSONObject(data); } catch (Exception e) { continue; }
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
        }
        // The stream ended without saying it finished: the connection was cut mid-answer.
        if (FINISH.get() == null) FINISH.set("CUT");
        if (out.toString().trim().isEmpty()) throw new java.io.IOException("Gemini no devolvió texto.");
        return out.toString().trim();
        } finally { OPEN.remove(h); }
    }
}
