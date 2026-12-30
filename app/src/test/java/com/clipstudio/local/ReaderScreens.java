package com.clipstudio.local;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

/** The two readers and "Traducir" opened for real, tapped, and drawn to build/shots (looked at before publishing). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-night-xxhdpi")
public class ReaderScreens {
    static final String PROSE = "El desierto es un entorno hostil para la vida humana. Durante el día el calor resulta sofocante, semejante al interior de un horno, mientras que de noche se desata un frío implacable, y por eso nadie puede sobrevivir en él sin ayuda.";
    private static void idle() { Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(900)); }
    static void shot(View v, String name) throws Exception {
        idle(); View r = v.getRootView(); int w = Math.max(1, r.getWidth()), h = Math.max(1, r.getHeight()); Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); r.draw(new Canvas(b));
        b = Bitmap.createScaledBitmap(b, 618, 618 * h / w, true); File f = new File("build/shots/" + name + ".jpg"); f.getParentFile().mkdirs(); try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 72, o); }
    }
    static TextView text(View v, String starts) {
        if (v instanceof TextView && v.isShown() && ((TextView) v).getText().toString().startsWith(starts)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView t = text(((ViewGroup) v).getChildAt(i), starts); if (t != null) return t; }
        return null;
    }
    /** The words anywhere in a text that is on screen. */
    static boolean says(View v, String words) {
        if (v instanceof TextView && v.isShown() && ((TextView) v).getText().toString().contains(words)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (says(((ViewGroup) v).getChildAt(i), words)) return true;
        return false;
    }
    static void tapExact(View root, String what) {
        java.util.ArrayList<View> all = new java.util.ArrayList<>(); root.findViewsWithText(all, what, View.FIND_VIEWS_WITH_TEXT);
        for (View v : all) if (((TextView) v).getText().toString().equals(what)) { v.performClick(); idle(); return; }
        fail("no está el botón «" + what + "»");
    }
    private static View top() { return ShadowDialog.getLatestDialog().getWindow().getDecorView(); }
    private static void tap(View root, String starts) {
        View t = text(root, starts); assertNotNull("no está «" + starts + "»", t);
        while (!t.hasOnClickListeners() && t.getParent() instanceof View) t = (View) t.getParent();
        t.performClick(); idle();
    }

    static BookTranslation book(android.content.Context c) throws Exception {
        BookTranslation b = BookTranslation.create(c, "פרשת שבוע ספר במדבר", "שלום עולם זה הוא ספר\n\nעוד פסקה");
        org.json.JSONArray done = b.state.getJSONArray("done");
        done.put("# La Torá fue entregada en el desierto\n\n⟦c⟧ \"Habló Hashem a Moshé en el desierto de Sinai\" [1, 1]\n\n## Tres preparaciones para merecer la Torá\n\n" + PROSE + "\n\nCorto y claro.\n\n" + PROSE);
        for (int i = 2; i < 30; i++) done.put((i % 7 == 0 ? "# Clase de la página " + i + "\n\n" : "") + "## Subtítulo " + i + "\n\n" + PROSE + "\n\n" + PROSE + "\n\n" + PROSE);
        b.state.put("titles", 1); b.state.put("previous", new org.json.JSONObject().put("0", "Como estaba antes.")); b.save(); return b;
    }

    @Test public void theBook() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).get(); a.getTheme(); BookTranslation b = book(a);
        BookReader.open(a, b); android.app.Dialog d = ShadowDialog.getLatestDialog(); View root = d.getWindow().getDecorView();
        shot(root, "libro-1-lectura"); assertNotNull(text(root, "1 / 29")); assertNotNull(text(root, "Rehacer"));
        tap(root, "Corto y claro"); shot(root, "libro-2-parrafo"); assertNotNull(text(root, "Es un título"));
        tap(root, "Es un título"); shot(top(), "libro-3-que-es"); tap(top(), "Subtítulo");
        assertTrue(b.state.getJSONArray("done").getString(0).contains("\n\n## Corto y claro."));
        assertTrue("lo demás sigue igual", b.state.getJSONArray("done").getString(0).startsWith("# La Torá fue entregada en el desierto\n\n⟦c⟧ \"Habló"));
        shot(root, "libro-3b-deshacer"); tapExact(root, "Deshacer"); assertFalse("deshacer devuelve la página", b.state.getJSONArray("done").getString(0).contains("## Corto y claro."));
        tap(root, "Índice"); shot(top(), "libro-4-indice"); tap(top(), "Clase de la página 14"); shot(root, "libro-5-pagina-14"); assertNotNull(text(root, "14 / 29"));
        tap(root, "14 / 29"); tap(top(), "2"); tap(top(), "1"); shot(top(), "libro-6-ir"); tapExact(top(), "Ir"); idle(); assertNotNull(text(root, "21 / 29"));
        tap(root, "Rehacer"); shot(top(), "libro-7-rehacer"); assertNotNull(text(top(), "Pulir la página 21")); tap(top(), "Traducir de nuevo"); assertNotNull(text(top(), "Traducir de nuevo la página 21")); ShadowDialog.getLatestDialog().dismiss(); idle();
        tap(root, "Aa"); shot(top(), "libro-8-letra"); tap(top(), "Ver como hoja"); shot(root, "libro-9-hoja"); assertNotNull(text(root, "21 / 29"));
        new ReaderKit.Look(a).p.edit().clear().commit();
        d.dismiss(); idle(); BookReader.open(a, b); d = ShadowDialog.getLatestDialog(); root = d.getWindow().getDecorView(); idle(); assertNotNull("abre donde se quedó", text(root, "21 / 29")); shot(root, "libro-11-sigue");
        tap(root, "Aa"); tapExact(top(), "Crema"); shot(top(), "libro-8-letra"); ShadowDialog.getLatestDialog().dismiss(); idle(); shot(root, "libro-12-crema");
        tap(root, "Editar"); tap(root, "Subtítulo 21"); idle(); shot(root, "libro-10-editar");
    }
    @Test public void translateScreens() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).get(); BookTranslation b = book(a); b.queuePolish(java.util.Arrays.asList(1, 2, 3));
        BooksScreen.open(a); Thread.sleep(1500); shot(top(), "traducir-1"); assertNotNull(text(top(), "Traducir un libro nuevo")); assertNotNull(text(top(), "Faltan 3 páginas"));
        BooksScreen.writing(a); shot(top(), "traducir-2-mi-redaccion"); assertNotNull(text(top(), "Mis instrucciones"));
    }
    /** One page in three ways: asked for, read, chosen; the book goes on in the chosen way and what it had can come back. */
    @Test public void threeWays() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).get(); BookTranslation b = book(a); b.queuePolish(java.util.Arrays.asList(1, 2, 3)); assertEquals(BookWays.HANDS, b.way());
        BookReader.open(a, b); View root = top(); tap(root, "Rehacer"); tap(top(), "Elegir otro estilo"); shot(top(), "tres-1-pedir"); assertNotNull(text(top(), "Escribir tres versiones de la página 1")); assertNull("solo esta página", text(top(), "Algunas")); ShadowDialog.getLatestDialog().dismiss(); idle();
        b.queueTrial(2); assertTrue(b.trialWaiting()); assertFalse(b.finished()); assertEquals("Escribiendo tres versiones de la página 2", b.pendingWork());
        org.json.JSONObject t = b.state.getJSONObject("trial"); int n = 0; for (String w : BookWays.ALL) t.getJSONObject("texts").put(w, "## Subtítulo 2\n\nEscrita " + w + ". " + PROSE + "\n\n" + PROSE + (n++ == 1 ? "\n\n" + PROSE : "")); t.put("model", "gemini-4-hydrogen"); b.save();
        b.state.getJSONArray("flags").put(new org.json.JSONObject().put("page", 2).put("why", "Faltan subtítulos: el original tiene 4 y la traducción 3.")); b.save();
        assertTrue(b.trialReady()); BookReader.open(a, b); idle(); View three = top(); shot(three, "tres-2-leer"); assertNotNull(text(three, "Página 2 · ¿cuál suena a ti?"));
        String second = t.getJSONArray("order").getString(1); tap(three, "Segunda"); assertNotNull("se lee la segunda", text(three, "Escrita " + second)); assertNull("no dice cuál es", text(three, BookWays.name(second)));
        shot(three, "tres-3-segunda"); tap(three, "Esta suena a mí"); shot(top(), "tres-4-elegida"); assertNotNull("ahora sí", text(top(), BookWays.name(second)));
        assertEquals(second, b.way()); assertTrue(b.state.getJSONArray("done").getString(1).contains("Escrita " + second)); assertEquals("2  ·  Gemini 4  ·  La que elegiste", b.labelOf(1)); assertFalse("la de antes se guarda", b.previousOf(1).isEmpty());
        for (int k = 0; k < b.state.getJSONArray("flags").length(); k++) assertFalse("el aviso rojo era de la otra versión", b.state.getJSONArray("flags").getJSONObject(k).getString("why").startsWith("Faltan subtítulos: el original tiene 4"));
        assertEquals("esa página ya no se pule", 2, b.state.getJSONArray("polish").length()); assertFalse(b.trialReady());
        b.queueTrial(3); b.clearRedo(); assertFalse("cancelar la tarea también quita la prueba", b.trialWaiting());
    }
    @Test public void theWordOfAClass() throws Exception {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        EditorialProject p = new EditorialProject(c, "https://youtu.be/abc", true, "whisper", WhisperEngine.Model.BASE, "");
        p.state.put("title", "Bueno X3").put("author", "Rab Shaul Maleh").put("transcribed", true).put("blocks", new org.json.JSONArray().put(new org.json.JSONObject().put("raw", "[00:00:01] hola")));
        StringBuilder t = new StringBuilder(); for (int i = 1; i < 9; i++) t.append("## Tema ").append(i).append("\n\n").append(PROSE).append("\n\n").append(PROSE).append("\n\n");
        p.state.put("full", t.toString()).put("brief", "## Folleto\n\n" + PROSE); p.save();
        android.content.Intent in = new android.content.Intent(c, EditorialActivity.class).putExtra("completedFolder", p.folder.getName());
        EditorialActivity a = Robolectric.buildActivity(EditorialActivity.class, in).setup().get(); View root = a.getWindow().getDecorView();
        shot(root, "word-1-lectura"); assertNotNull(text(root, "Bueno X3")); assertNotNull(text(root, "Guardar"));
        tap(root, "Índice"); tap(top(), "Tema 5"); shot(root, "word-2-tema-5");
        tap(root, "Más"); shot(top(), "word-3-mas"); assertNotNull("repite el mismo texto y lo dice", text(top(), "Revisar · ")); assertNull("Guardar ya está arriba", text(top(), "Guardar o abrir")); ShadowDialog.getLatestDialog().dismiss(); idle();
        tap(root, "Rehacer"); shot(top(), "word-4-rehacer"); assertNotNull(text(top(), "Rehacer el Word")); assertNotNull(text(top(), "Pulir la redacción")); assertNotNull(text(top(), "Escribirlo de nuevo")); assertNotNull("la clave falta y lo dice", text(top(), "Falta tu clave de Gemini")); ShadowDialog.getLatestDialog().dismiss(); idle();
        tap(root, "Tema 1"); shot(root, "word-5-parrafo"); tap(root, "Es texto normal"); assertTrue(a.docText().startsWith("Tema 1"));
        tap(root, "Editar"); tap(root, "Tema 2"); shot(root, "word-6-editar"); a.onBackPressed(); idle();
        tap(root, "Folleto"); shot(root, "word-7-folleto"); assertTrue("el folleto muestra su propio texto", a.docText().startsWith("## Folleto"));
        tapExact(root, "Word"); assertTrue("y el Word el suyo", a.docText().startsWith("Tema 1") && !a.docText().contains("Folleto"));
        EditorialProject saved = EditorialProject.byFolder(c, p.folder.getName()).get(0); assertFalse("nada se guardó encima del folleto", saved.text("briefEdited").contains("Tema")); assertEquals("full", a.selectedOutput);
    }
    /** "Trabajando ahora" moves with the work: it used to stay as it was when it opened. */
    @Test public void theProgressPanelMoves() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).get(); a.getTheme();
        ProcessingJob j = ProcessingJob.create(a, new org.json.JSONObject().put("kind", "word").put("title", "Elul").put("overallPercent", 5)); j.update("running", "Gemini está escuchando la clase · 0 de 12 partes");
        ProcessingService.running = true;
        try {
            TaskPanel.show(a, new TaskPanel.Host() { public void pause() { } public void start() { } public void cancel() { } public void refresh() { } public void again() { } public void note(String m) { } });
            idle(); assertTrue(says(top(), "5%")); assertTrue(says(top(), "0 de 12 partes"));
            j.data.put("overallPercent", 31); j.update("running", "Gemini está escuchando la clase · 7 de 12 partes"); idle(); idle(); shot(top(), "avance-se-mueve");
            assertTrue("el número avanza solo", says(top(), "31%")); assertTrue(says(top(), "7 de 12 partes"));
        } finally { ProcessingService.running = false; ProcessingJob.discard(a); }
        idle(); idle(); assertFalse("sin trabajo se cierra solo", ShadowDialog.getLatestDialog().isShowing() && says(top(), "31%"));
    }
    /** A paragraph that is not clear, or red, goes to the moment of the class it was written from (a stretch of the real one, ELUL). */
    @Test public void aParagraphAndItsMinute() throws Exception {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication(); Object[] said = {
                0.0, "y cuando el segundo Bet Hamikdash,",
                4.0, "que se encuentran",
                6.0, "el pueblo de Israel con Hakadosh Baruj Hu.",
                10.0, "Hay discusiones ya, no hay como saber por qué es esto.",
                15.0, "Hay un versículo que dice,",
                18.0, "el profeta, el naví,",
                20.0, "dice: \"Shubu elay",
                22.0, "veashuba alejem\".",
                25.0, "Retornen a Mí,",
                28.0, "y Yo retornaré a ustedes.",
                32.0, "Ustedes hagan el primer paso,",
                34.0, "Yo haré el segundo.",
                38.0, "El pueblo de Israel le contesta a Hashem:",
                41.0, "\"Hashibenu Hashem eleja",
                43.0, "venashuba\".",
                45.0, "Tú primero retorna a nosotros,",
                49.0, "y acércanos a nosotros y luego nosotros vamos a regresar.",
                54.0, "La discusión aquí es quién tiene que empezar.",
                58.0, "Dios dice: \"Ustedes empiecen,",
                60.0, "Yo les sigo\".",
                61.0, "Y el pueblo de Israel le dice: \"Tú empieza y nosotros",
                64.0, "seguimos\".",
                65.0, "Y esta es la discusión,",
                68.0, "una discusión muy grande y ¿por qué digo que es histórica?",
                71.0, "Porque también es muy actual,",
                73.0, "muy actual, nada más que",
                75.0, "en cada generación le buscan otra fraseología, otras frases,",
                79.0, "cómo expresar la discusión.",
                81.0, "Cuando se destruyó el Bet Hamikdash,",
                83.0, "esto se expresaba, el pueblo de Israel decía: \"Primero Tú danos el Bet Hamikdash",
                88.0, "y después vamos a ser bien Tzadikim\".",
                91.0, "Dios les dijo: \"Primero sean Tzadikim",
                93.0, "y Yo después les voy a dar el Bet Hamikdash\". Esa es la discusión",
                97.0, "que sucedió",
                99.0, "a lo largo del Galut.",
                102.0, "Durante todas las persecuciones,",
                104.0, "las inquisiciones,",
                106.0, "las situaciones difíciles que sufrió, sufrió el pueblo de Israel a través, por el Galut,",
                111.0, "'Am Israel seguía con este pretexto:",
                114.0, "\"Cuando Tú nos lleves a la tierra de Israel, cuando tengamos nuestra propia patria,",
                118.0, "en su lugar, entonces ahí vamos a ser Tzadikim\".",
                122.0, "En esta generación,",
                124.0, "que",
                126.0, "aparentemente, según muchos ya hay patria,",
                129.0, "según algunos ya es el principio de la Gueulá, aunque no es cierto, pero así algunos opinan,",
                135.0, "se transformó",
                136.0, "la discusión de Dios con el pueblo de otra manera. ¿Cómo se maneja la discusión?",
                143.0, "Hakadosh Baruj Hu,",
                145.0, "vamos a empezar por el pueblo, el pueblo le dice a Hakadosh Baruj Hu:",
                150.0, "\"Hashibenu Hashem eleja venashuba\",",
                152.0, "que quiere decir: \"Cuando me nazca, lo voy a hacer\".",
                156.0, "¿Qué quiere decir: \"Cuando me nazca, lo voy a hacer\"?",
                158.0, "¿Cómo te va a nacer?",
                160.0, "¿Cómo, cómo cree una persona, esta gente que dice cuando me nazca, cómo creen que le va a nacer?",
                164.0, "De repente Dios le meta en el corazón, estamos sentados en la playa",
                168.0, "tomando solecito y de repente le entra un amor y unas ganas de respetar, unas ganas de ser Tzadik, algo y ¿cómo le puede entrar esas ganas? Nada más que Dios haga un milagro,",
                177.0, "que le meta en su corazón.",
                179.0, "Eso se llama",
                180.0, "que Dios empieza",
                182.0, "y luego la persona ya, a través de eso la persona sigue y empieza a respetar todo, ¿verdad o no?",
                187.0, "Entonces el judío, el Yehudí dice:",
                189.0, "\"Si a mí me nacen las cosas,",
                192.0, "si Dios hace, si Él quiere que yo las haga, primero que Él se meta en mi corazón",
                195.0, "y luego yo con mucho gusto voy a hacer todo, ¿verdad o no?\".",
                199.0, "Viene Hashem y dice: \"No.",
                200.0, "Shubu elay",
                202.0, "veashuba alejem.",
                203.0, "Ustedes primero empiezan a hacer las cosas aunque no las sientan,",
                206.0, "aunque no les nazca.",
                208.0, "Y después que ustedes hagan el primer paso,",
                210.0, "van a ver cómo Yo me voy a meter en los corazones de ustedes y las cosas les van a nacer\".",
                214.0, "Esa es la discusión eterna",
                216.0, "que hay entre el pueblo de Israel y Hakadosh Baruj Hu.",
                222.0, "Cuando llega el mes de Elul,",
                224.0, "¿qué es el mes de Elul?",
                226.0, "El mes de Elul todos sabemos que es un mes de piedad, un mes de Teshubá,",
                230.0, "todos saben que hay muchos,"};
        org.json.JSONArray timed = new org.json.JSONArray(); for (int i = 0; i < said.length; i += 2) timed.put(new org.json.JSONObject().put("a", said[i]).put("b", said[i]).put("text", said[i + 1]));
        EditorialProject p = new EditorialProject(c, "https://youtu.be/oir", true, "whisper", WhisperEngine.Model.TURBO, "");
        String red = "Los planetas giran alrededor de estrellas lejanas.";
        p.state.put("title", "Elul").put("transcribed", true).put("lastEar", "ok").put("blocks", new org.json.JSONArray().put(new org.json.JSONObject().put("raw", "[00:00:01] hola").put("timed", timed)))
                .put("full", "## Tema\n\n" + "Lo mismo ocurrió a lo largo del *Galut*. En medio de todas las persecuciones, inquisiciones y dificultades que atravesaron, los hijos de Israel sostenían un pretexto semejante: afirmaban que serían Tzadikim en cuanto Hashem los llevara a la tierra de Israel y pudieran contar con su propia patria en su lugar. Las adversidades servían así para postergar el momento de dar ese primer paso." + "\n\n!! " + red + "\n\n" + "Esta misma actitud llega hasta nuestra generación, en la que muchos consideran que ya existe una patria y algunos opinan que vivimos el principio de la *Gueulá*, aunque aclaro que esto último no es cierto. Hoy el pueblo traduce \"Hashibenu Hashem Eleja Venashuba\" como \"cuando me nazca, lo voy a hacer\", esperando que Hashem realice un milagro e introduzca de repente en el corazón el deseo de respetar y de ser Tzadik, como si eso pudiera ocurrir estando sentado en la playa tomando sol. Hashem, en cambio, responde con \"Shubu Elay Veashuba Alejem\": primero hay que comenzar a hacer las cosas aunque no se sientan ni nazcan, y tras ese primer paso Él se meterá en los corazones y hará que nazcan."); p.save();
        EditorialActivity a = Robolectric.buildActivity(EditorialActivity.class, new android.content.Intent(c, EditorialActivity.class).putExtra("completedFolder", p.folder.getName())).setup().get(); View root = a.getWindow().getDecorView(); String before = a.docText();
        tap(root, "Esta misma actitud"); shot(root, "oir-1-parrafo"); tap(root, "Oír en la clase"); Thread.sleep(700); idle(); shot(top(), "oir-2-minuto");
        assertTrue(says(top(), "aparentemente, según muchos ya hay patria")); assertTrue(says(top(), "Minuto 0")); assertNotNull(text(top(), "Atrás 10 s")); tapExact(top(), "Cerrar");
        tap(root, "Los planetas"); shot(top(), "oir-3-rojo"); tap(top(), "Oír en la clase"); Thread.sleep(700); idle(); shot(top(), "oir-4-sin-encontrar");
        assertTrue(says(top(), "No encontré dónde se dijo esto")); tapExact(top(), "Cerrar"); idle(); assertNotNull("al cerrar vuelve a preguntar", text(top(), "Está bien, dejarlo")); assertEquals("oír no cambia nada", before, a.docText()); ShadowDialog.getLatestDialog().dismiss(); idle();
        // The same on the sheets: a finger on the paragraph.
        tap(root, "Aa"); tap(top(), "Ver como hoja"); idle(); View page = ((ViewGroup) a.pagesBox.getChildAt(0)).getChildAt(0);
        for (int y = page.getHeight() / 10; y < page.getHeight() && text(root, "Oír en la clase") == null; y += 20) for (int k = 0; k < 2; k++) { android.view.MotionEvent e = android.view.MotionEvent.obtain(0, 0, k == 0 ? android.view.MotionEvent.ACTION_DOWN : android.view.MotionEvent.ACTION_UP, page.getWidth() / 2f, y, 0); page.dispatchTouchEvent(e); idle(); if (ShadowDialog.getLatestDialog().isShowing()) ShadowDialog.getLatestDialog().dismiss(); }
        shot(root, "oir-5-hoja"); assertNotNull("en la hoja también", text(root, "Oír en la clase")); tap(root, "Oír en la clase"); Thread.sleep(700); idle(); assertNotNull(text(top(), "Atrás 10 s")); ShadowDialog.getLatestDialog().dismiss();
        new ReaderKit.Look(a).p.edit().clear().commit();
    }
    /** Everything only he can decide is in one list, and what he settles goes off it. */
    @Test public void whatIsLeftToDecide() throws Exception {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        EditorialProject p = new EditorialProject(c, "https://youtu.be/xyz", true, "whisper", WhisperEngine.Model.TURBO, "");
        org.json.JSONObject rv = new org.json.JSONObject().put("verified", false).put("unpolished", 2)
                .put("missing", new org.json.JSONArray().put(new org.json.JSONObject().put("time", "00:12:03 a 00:12:40").put("reason", "La pregunta del Rab sobre Yom Kipur.").put("source", "¿Y si Yom Kipur ya nos perdonó, qué falta?")))
                .put("quotes", new org.json.JSONArray().put(new org.json.JSONObject().put("place", "[Bereshit 1, 1]").put("quote", "En el fin").put("pasuk", "En el principio creó Hashem los cielos y la tierra.")))
                .put("unsaid", new org.json.JSONArray().put("[Eyob 11, 17]"));
        p.state.put("title", "Elul").put("author", "Rab Shaul Maleh").put("transcribed", true).put("lastEar", "ok").put("reviewWord", rv).put("blocks", new org.json.JSONArray().put(new org.json.JSONObject().put("raw", "[00:00:01] hola")))
                .put("doubts", new org.json.JSONArray().put(new org.json.JSONObject().put("t", 30).put("ours", "Dodi").put("theirs", "Dodí").put("block", 0)).put(new org.json.JSONObject().put("t", 50).put("ours", "x").put("done", true)))
                .put("full", "## Uno\n\n" + PROSE + "\n\n!! Un relato que nadie contó en la clase.\n\nCuando el campesino termina la cosecha, da gracias por cada espiga."); p.save();
        assertEquals("oír, rojo, idea y cita", 4, p.toReview("full"));
        EditorialActivity a = Robolectric.buildActivity(EditorialActivity.class, new android.content.Intent(c, EditorialActivity.class).putExtra("completedFolder", p.folder.getName())).setup().get(); View root = a.getWindow().getDecorView();
        shot(root, "revisar-1-aviso"); assertNotNull(text(root, "Hay 4 cosas que solo tú puedes decidir")); assertTrue(says(root, "se terminan solas"));
        tap(root, "Más"); shot(top(), "revisar-2-mas"); tap(top(), "Revisar · 4"); shot(top(), "revisar-3-lista"); assertNotNull(text(top(), "Palabras por oír · 1")); assertNotNull(text(top(), "Lugares que quité · 1"));
        tap(top(), "Ideas que pueden faltar · 1"); shot(top(), "revisar-4-ideas"); tap(top(), "Ya lo vi"); idle(); assertNull("ya no está en la lista", text(top(), "Ideas que pueden faltar")); assertNotNull(text(top(), "Citas por comparar · 1"));
        tap(top(), "Párrafos en rojo · 1"); shot(top(), "revisar-5-rojo"); assertTrue(says(top(), "no lo encontré en lo que se dijo")); tap(top(), "Quitarlo"); idle();
        assertFalse(a.docText().contains("nadie contó")); assertEquals(2, EditorialProject.byFolder(c, p.folder.getName()).get(0).toReview("full"));
    }
    /** Said twice, or only for that day: pointed out, never taken away. (Two paragraphs of a real class, 0456.) */
    @Test public void saidTwiceIsOnlyPointedOut() throws Exception {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication(); EditorialProject p = new EditorialProject(c, "https://youtu.be/dos", true, "whisper", WhisperEngine.Model.TURBO, "");
        String word = "## El viaje\n\nSi al llegar a Grecia dedicara esos días únicamente a la emoción, se vería obligado a abordar sin haber obtenido beneficio alguno, de modo que al regresar a su hogar el único recuerdo que conservaría sería el de los hoteles.\n\n"
                + "Por más que protestara, no quedaría más remedio que volver a subir al autobús, de modo que, al regresar a su hogar, el único recuerdo que conservaría sería el de los hoteles, limitándose a comentar cómo eran.\n\n" + PROSE
                + "\n\nCon la ayuda de Hashem, la próxima semana explicaremos a fondo el verdadero sentido de la Teshubá.";
        p.state.put("title", "Elul").put("transcribed", true).put("lastEar", "ok").put("blocks", new org.json.JSONArray().put(new org.json.JSONObject().put("raw", "[00:00:01] hola"))).put("full", word); p.save();
        assertEquals(1, p.echoes(false).size()); assertEquals(1, p.echoes(true).size());
        EditorialActivity a = Robolectric.buildActivity(EditorialActivity.class, new android.content.Intent(c, EditorialActivity.class).putExtra("completedFolder", p.folder.getName())).setup().get(); View root = a.getWindow().getDecorView();
        tap(root, "Más"); tap(top(), "Revisar · 2"); shot(top(), "eco-1-lista"); tap(top(), "Dicho dos veces · 1"); shot(top(), "eco-2-dos"); tap(top(), "Ir al segundo"); idle(); shot(root, "eco-3-ahi"); assertNotNull("con sus opciones", text(root, "Corregir a mano"));
        tap(root, "Cerrar"); tap(root, "Más"); tap(top(), "Revisar · 2"); tap(top(), "Cosas de aquel día · 1"); shot(top(), "eco-4-dia"); tap(top(), "Está bien así"); idle();
        assertEquals("no se quitó nada", word, a.docText()); assertEquals("lo que ya vio no vuelve", 1, EditorialProject.byFolder(c, p.folder.getName()).get(0).toReview("full"));
    }
    private static android.net.Uri file(android.content.Context c, String name, String title, String body) throws Exception {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); EditorialDocx.write(o, title, "Rab Shaul Maleh", "", body, false, null, true); android.net.Uri u = android.net.Uri.parse("content://his/" + name);
        Shadows.shadowOf(c.getContentResolver()).registerInputStream(u, new java.io.ByteArrayInputStream(o.toByteArray())); return u;
    }
    private static void waitFor(String title) throws Exception { for (int i = 0; i < 60; i++) { idle(); android.app.Dialog d = ShadowDialog.getLatestDialog(); if (d != null && d.isShowing() && text(top(), title) != null) return; Thread.sleep(100); } fail("no salió «" + title + "»"); }
    /** The Word he corrected outside comes back: compared, put in place only when he says so, and learned from. */
    @Test public void hisCorrectedWordComesBack() throws Exception {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication(); EditorialProject p = new EditorialProject(c, "https://youtu.be/mio", true, "whisper", WhisperEngine.Model.TURBO, "");
        String two = "El Pasuk enseña que *Hakadosh Baruj Hu* espera de cada persona un primer paso, por pequeño que sea, y que después de ese paso Él abre todas las puertas.", three = "Los Jajamim explican que quien se prepara durante todo el mes de Elul llega a Rosh Hashaná con el corazón dispuesto a escuchar el Shofar.";
        String word = "## El primer paso\n\n" + PROSE + "\n\n" + two + "\n\n!! " + three;
        p.state.put("title", "Elul").put("transcribed", true).put("blocks", new org.json.JSONArray().put(new org.json.JSONObject().put("raw", "[00:00:01] hola"))).put("full", word); p.save();
        EditorialActivity a = Robolectric.buildActivity(EditorialActivity.class, new android.content.Intent(c, EditorialActivity.class).putExtra("completedFolder", p.folder.getName())).setup().get(); View root = a.getWindow().getDecorView(); idle();
        tap(root, "Más"); shot(top(), "mio-1-mas"); assertNotNull(text(top(), "Subir mi clase corregida")); ShadowDialog.getLatestDialog().dismiss();
        a.hisWord(file(c, "otro", "Otra", "Receta de pan casero con harina, agua, sal y levadura fresca del mercado.\n\nSe deja reposar la masa cuatro horas dentro de un recipiente tapado.")); waitFor("Ese archivo no parece"); shot(top(), "mio-2-otro"); assertEquals(word, a.docText()); ShadowDialog.getLatestDialog().dismiss();
        String mine = "## El primer paso\n\n" + PROSE + "\n\n" + two.replace("abre todas las puertas", "le abre todas las puertas del cielo") + "\n\n" + three + "\n\nEste párrafo lo agregué yo.";
        a.hisWord(file(c, "mio", "Elul, el primer paso", mine)); waitFor("¿Usar tu versión?"); shot(top(), "mio-3-comparar"); assertTrue(says(top(), "1 párrafo corregido")); assertTrue(says(top(), "1 párrafo nuevo")); assertEquals("nada cambia sin su sí", word, a.docText());
        tap(top(), "Usar el mío"); shot(root, "mio-4-listo"); assertEquals(mine, a.docText());
        EditorialProject q = EditorialProject.byFolder(c, p.folder.getName()).get(0); assertEquals(mine, q.state.optString("fullEdited")); assertEquals("Elul, el primer paso", q.state.optString("title")); assertEquals("el de antes se guarda", word, q.state.getJSONArray("versions_full").getJSONObject(0).optString("text"));
        assertTrue("lo aprendido llega a la próxima clase", BookTranslation.voiceFor(c, 0, "la clase habla del primer paso").contains("puertas del cielo"));
        String next = BookTranslation.voiceFor(c, 0, "otra clase", false, "otra"); assertTrue("la clase entera es el ejemplo de la próxima", next.contains("CÓMO LO ESCRIBIÓ ÉL") && next.contains("Este párrafo lo agregué yo") && next.contains("hola") && !next.contains("[00:00:01]"));
        assertFalse("nunca de sí misma", BookTranslation.voiceFor(c, 0, "la misma", false, p.folder.getName()).contains("CÓMO LO ESCRIBIÓ ÉL"));
        // The same thing saved as PDF.
        String pdf = "%PDF-1.4\n1 0 obj <</Type/Catalog/Pages 2 0 R>> endobj\n2 0 obj <</Type/Pages/Kids[3 0 R]/Count 1>> endobj\n3 0 obj <</Type/Page/Parent 2 0 R/Contents 4 0 R/Resources<</Font<</F 5 0 R/B 6 0 R>>>>>> endobj\n"
                + "5 0 obj <</Type/Font/Subtype/TrueType/BaseFont/Arial/Encoding/WinAnsiEncoding>> endobj\n6 0 obj <</Type/Font/Subtype/TrueType/BaseFont/Arial-Bold/Encoding/WinAnsiEncoding>> endobj\n";
        StringBuilder page = new StringBuilder("BT /B 14 Tf 50 780 Td (Elul, el primer paso) Tj 0 -30 Td /B 12 Tf (El primer paso) Tj /F 11 Tf 0 -26 Td "); for (String para : new String[]{WordText.marksOff(PROSE), WordText.marksOff(two), WordText.marksOff(three)}) { StringBuilder row = new StringBuilder(); for (String w : (para + " \u0000").replace("\n", " ").split(" ")) { if (w.equals("\u0000") || row.length() + w.length() > 88) { page.append("(").append(row.toString().trim().replace("(", "\\(").replace(")", "\\)")).append(") Tj 0 -14 Td "); row.setLength(0); } row.append(w).append(" "); } page.append("0 -12 Td "); }
        byte[] ink = page.append("ET").toString().getBytes("windows-1252"); java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); o.write((pdf + "4 0 obj <</Length " + ink.length + ">> stream\n").getBytes("ISO-8859-1")); o.write(ink); o.write("\nendstream endobj\ntrailer <</Root 1 0 R>>\n%%EOF".getBytes("ISO-8859-1"));
        android.net.Uri u = android.net.Uri.parse("content://his/pdf"); Shadows.shadowOf(c.getContentResolver()).registerInputStream(u, new java.io.ByteArrayInputStream(o.toByteArray())); HisWord.Doc read = PdfWords.read(o.toByteArray());
        assertEquals("Elul, el primer paso", read.title); assertEquals("## El primer paso", read.lines.get(0)); assertEquals(WordText.marksOff(three), read.lines.get(read.lines.size() - 1)); a.hisWord(u); waitFor("¿Usar tu versión?"); shot(top(), "mio-5-pdf"); ShadowDialog.getLatestDialog().dismiss();
        a.hisWord(file(c, "igual", "Elul, el primer paso", mine)); waitFor("Es igual al que ya está aquí");
    }
    /** What a stopped job says, in the panel he opens by tapping the bar. */
    @Test public void whatAStoppedJobSays() throws Exception {
        org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("home", 0).edit().putBoolean("onboarded", true).commit();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get(); long at = System.currentTimeMillis() + 3 * 60 * 60_000L;
        ProcessingJob j = ProcessingJob.create(a, new org.json.JSONObject().put("kind", "word").put("title", "Elul").put("overallPercent", 42));
        j.data.put("wakeAt", at); j.update("paused", "Se acabó Gemini gratis por hoy · sigo solo a las 2:05 · redactando el Word (3 secciones listas)");
        a.refreshJob(); shot(a.getWindow().getDecorView(), "aviso-1-inicio-espera"); a.taskPanel(); idle(); shot(top(), "aviso-2-espera"); assertNotNull(text(top(), "Esperando a Gemini")); assertTrue(says(top(), "No toques nada")); assertNotNull(text(top(), "Intentar ya")); ShadowDialog.getLatestDialog().dismiss(); idle();
        j.data.remove("wakeAt"); j.update("error", "Error: " + Situation.NO_KEY); a.refreshJob(); idle(); shot(top(), "aviso-3-sin-clave"); assertNotNull(text(top(), "Falta tu clave de Gemini")); assertNotNull(text(top(), "Poner la clave")); ShadowDialog.getLatestDialog().dismiss(); idle();
        ProcessingJob.discard(a);
    }
    @Test @Config(sdk = 34, qualifiers = "w1280dp-h800dp-land-night-xhdpi") public void theTablet() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).get(); BookTranslation b = book(a);
        BookReader.open(a, b); View root = top(); shot(root, "tablet-1-libro"); tap(root, "Corto y claro"); shot(root, "tablet-2-parrafo");
        TextView t = text(root, "El desierto"); assertTrue("renglones cómodos: " + t.getWidth(), t.getWidth() <= StudioUi.dp(a, 690));
        BooksScreen.open(a); Thread.sleep(1500); shot(top(), "tablet-3-mis-libros");
    }
}
