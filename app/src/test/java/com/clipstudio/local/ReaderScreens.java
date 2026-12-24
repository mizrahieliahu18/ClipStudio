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
    private static boolean says(View v, String words) {
        if (v instanceof TextView && v.isShown() && ((TextView) v).getText().toString().contains(words)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (says(((ViewGroup) v).getChildAt(i), words)) return true;
        return false;
    }
    private static void tapExact(View root, String what) {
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
        tap(root, "Más"); shot(top(), "word-3-mas"); assertNotNull("nada pendiente", text(top(), "No hay nada pendiente")); assertNull("Guardar ya está arriba", text(top(), "Guardar o abrir")); ShadowDialog.getLatestDialog().dismiss(); idle();
        tap(root, "Rehacer"); shot(top(), "word-4-rehacer"); assertNotNull(text(top(), "Rehacer el Word")); assertNotNull(text(top(), "Pulir la redacción")); assertNotNull(text(top(), "Escribirlo de nuevo")); assertNotNull("la clave falta y lo dice", text(top(), "Falta tu clave de Gemini")); ShadowDialog.getLatestDialog().dismiss(); idle();
        tap(root, "Tema 1"); shot(root, "word-5-parrafo"); tap(root, "Es texto normal"); assertTrue(a.docText().startsWith("Tema 1"));
        tap(root, "Editar"); tap(root, "Tema 2"); shot(root, "word-6-editar"); a.onBackPressed(); idle();
        tap(root, "Folleto"); shot(root, "word-7-folleto"); assertTrue("el folleto muestra su propio texto", a.docText().startsWith("## Folleto"));
        tapExact(root, "Word"); assertTrue("y el Word el suyo", a.docText().startsWith("Tema 1") && !a.docText().contains("Folleto"));
        EditorialProject saved = EditorialProject.byFolder(c, p.folder.getName()).get(0); assertFalse("nada se guardó encima del folleto", saved.text("briefEdited").contains("Tema")); assertEquals("full", a.selectedOutput);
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
                .put("full", "## Uno\n\n" + PROSE + "\n\n!! Un relato que nadie contó en la clase.\n\n" + PROSE); p.save();
        assertEquals("oír, rojo, idea y cita", 4, p.toReview("full"));
        EditorialActivity a = Robolectric.buildActivity(EditorialActivity.class, new android.content.Intent(c, EditorialActivity.class).putExtra("completedFolder", p.folder.getName())).setup().get(); View root = a.getWindow().getDecorView();
        shot(root, "revisar-1-aviso"); assertNotNull(text(root, "Hay 4 cosas que solo tú puedes decidir")); assertTrue(says(root, "se terminan solas"));
        tap(root, "Más"); shot(top(), "revisar-2-mas"); tap(top(), "Revisar · 4"); shot(top(), "revisar-3-lista"); assertNotNull(text(top(), "Palabras por oír · 1")); assertNotNull(text(top(), "Lugares que quité · 1"));
        tap(top(), "Ideas que pueden faltar · 1"); shot(top(), "revisar-4-ideas"); tap(top(), "Ya lo vi"); idle(); assertNull("ya no está en la lista", text(top(), "Ideas que pueden faltar")); assertNotNull(text(top(), "Citas por comparar · 1"));
        tap(top(), "Párrafos en rojo · 1"); shot(top(), "revisar-5-rojo"); assertTrue(says(top(), "no lo encontré en lo que se dijo")); tap(top(), "Quitarlo"); idle();
        assertFalse(a.docText().contains("nadie contó")); assertEquals(2, EditorialProject.byFolder(c, p.folder.getName()).get(0).toReview("full"));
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
