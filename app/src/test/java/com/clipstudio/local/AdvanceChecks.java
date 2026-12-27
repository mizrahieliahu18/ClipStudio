package com.clipstudio.local;

import static org.junit.Assert.*;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.view.View;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowNetworkCapabilities;

/** A Word that takes two days: its sections are read and corrected as they become ready, and what he corrected is in the finished one. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-night-xxhdpi")
public class AdvanceChecks {
    private static final String[] ABOUT = {"El sastre cosió un traje para su vecino", "El desierto enseña humildad a quien lo cruza", "El molino convierte el trigo en harina", "La nieve cubre los caminos del pueblo"};
    private static String page(int i) { StringBuilder b = new StringBuilder("## Tema " + (i + 1)); for (int k = 1; k < 5; k++) b.append("\n\n").append(ABOUT[i]).append(", y esta es la enseñanza número ").append(k).append(" que se aprende de ese relato, contada con calma y con todos sus detalles."); return b.toString(); }
    @After public void clean() { GeminiWriter.PRETEND = null; Turns.fresh(); }

    @Test public void whatHeChangesGoesToItsSection() {
        List<String> were = Arrays.asList("## A\n\nuno\n\ndos", "## B\n\ntres\n\ncuatro", "## C\n\ncinco"); String all = Advance.join(were);
        assertSame(were, Advance.split(were, all));
        assertEquals(Arrays.asList(were.get(0), "## B\n\ntres corregido\n\ncuatro", were.get(2)), Advance.split(were, all.replace("tres", "tres corregido")));
        assertEquals(Arrays.asList("## A\n\nuno\n\nnuevo\n\ndos", were.get(1), were.get(2)), Advance.split(were, all.replace("dos", "nuevo\n\ndos")));
        assertEquals(Arrays.asList(were.get(0), were.get(1), "## C\n\ncinco y más"), Advance.split(were, all + " y más"));
        assertEquals(Arrays.asList("## A\n\nuno", were.get(1), were.get(2)), Advance.split(were, all.replace("uno\n\ndos", "uno")));
        assertEquals("en varias a la vez", Arrays.asList("## X\n\nuno\n\ndos", "## X\n\ntres\n\ncuatro", "## X\n\ncinco"), Advance.split(were, all.replaceAll("## [ABC]", "## X")));
    }

    @Test public void readWhileItIsWritten() throws Exception {
        Context c = RuntimeEnvironment.getApplication(); ConnectivityManager cm = c.getSystemService(ConnectivityManager.class); NetworkCapabilities on = ShadowNetworkCapabilities.newInstance();
        Shadows.shadowOf(on).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED); Shadows.shadowOf(cm).setNetworkCapabilities(cm.getActiveNetwork(), on); GeminiWriter.setKey(c, "AIzaClaveDeMentiraParaLaPrueba"); Turns.fresh();
        EditorialProject p = new EditorialProject(c, "https://youtu.be/avance", true, "whisper", WhisperEngine.Model.TURBO, ""); JSONArray blocks = new JSONArray();
        for (int i = 0; i < 4; i++) { StringBuilder raw = new StringBuilder(); while (raw.length() < 8000) raw.append(ABOUT[i]).append(" y así lo contaba siempre el maestro a sus alumnos. "); blocks.put(new JSONObject().put("raw", raw.toString()).put("start", i * 600).put("end", i * 600 + 599).put("timed", new JSONArray().put(new JSONObject().put("a", i * 600).put("b", i * 600 + 9).put("text", ABOUT[i])))); }
        p.state.put("title", "Elul").put("transcribed", true).put("blocks", blocks); p.save();
        int[] asked = new int[4]; boolean[] full = {true};
        GeminiWriter.PRETEND = (model, body) -> {
            if (body.contains("=== PARTE 1 ===")) { StringBuilder b = new StringBuilder(); for (int i = 0; i < 4; i++) b.append("=== PARTE ").append(i + 1).append(" ===\n").append(i + 1).append(". RELATO: ").append(ABOUT[i]).append(", con todos sus detalles.\n"); return b.toString(); }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("ESTA ES LA SECCIÓN (\\d) DE 4").matcher(body); assertTrue("una petición que no esperaba: " + body.substring(0, Math.min(300, body.length())), m.find());
            int i = Integer.parseInt(m.group(1)) - 1; if (i == 2 && full[0]) throw new Turns.Refused(Turns.SPENT); asked[i]++; return page(i);
        };
        // The day ends with two sections written: the first one, looked over, can be read.
        try { p.draft(false, new YouTubeEngine.Status() { public void set(String s) { } }); fail("tenía que esperar"); } catch (Exception e) { assertTrue(String.valueOf(e), String.valueOf(e.getMessage()).contains("Se acabó Gemini gratis")); }
        assertEquals(1, Advance.sections(p.folder).size()); assertEquals(4, Advance.of(p.folder)); assertTrue(p.text("full").isEmpty());

        EditorialActivity a = Robolectric.buildActivity(EditorialActivity.class, new android.content.Intent(c, EditorialActivity.class).putExtra("completedFolder", p.folder.getName())).setup().get(); View root = a.getWindow().getDecorView();
        assertTrue(a.going()); assertTrue(ReaderScreens.says(root, "Van 1 de 4 secciones")); assertNull("nada de rehacer lo que no está", ReaderScreens.text(root, "Rehacer")); assertNull(ReaderScreens.text(root, "Folleto")); ReaderScreens.shot(root, "avance-1-leer");
        a.setDocText(a.docText().replace("enseñanza número 2", "lección número dos"));
        assertTrue(Advance.sections(p.folder).get(0).contains("lección número dos")); assertTrue("lo del trabajo no se toca", EditorialProject.byFolder(c, p.folder.getName()).get(0).text("fullEdited").isEmpty());

        // The next day it goes on where it was, also with a word he taught it meanwhile, and the screen follows.
        full[0] = false; Turns.fresh(); EditorialProject q = EditorialProject.byFolder(c, p.folder.getName()).get(0); q.state.put("dictionary", "sastre=Jayat"); q.draft(false, new YouTubeEngine.Status() { public void set(String s) { } });
        assertArrayEquals("nada se escribe dos veces", new int[]{1, 1, 1, 1}, asked); String word = q.text("full");
        assertTrue("su corrección está", word.contains("lección número dos")); assertEquals("una vez cada tema", 5, word.split("## Tema ").length); assertFalse(word.contains("\u2063")); assertTrue(Advance.sections(p.folder).isEmpty());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(2500));
        assertFalse(a.going()); assertEquals(word, a.docText()); ReaderScreens.shot(org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView(), "avance-2-completo");
    }

    /** The chapter in its own order: the plan is asked once, each section gets its ideas, and one that came out squeezed is asked again. */
    @Test public void theChapterFollowsAPlan() throws Exception {
        Context c = RuntimeEnvironment.getApplication(); ConnectivityManager cm = c.getSystemService(ConnectivityManager.class); NetworkCapabilities on = ShadowNetworkCapabilities.newInstance();
        Shadows.shadowOf(on).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED); Shadows.shadowOf(cm).setNetworkCapabilities(cm.getActiveNetwork(), on); GeminiWriter.setKey(c, "AIzaClaveDeMentiraParaLaPrueba"); Turns.fresh();
        EditorialProject p = new EditorialProject(c, "https://youtu.be/plan", true, "whisper", WhisperEngine.Model.TURBO, ""); JSONArray blocks = new JSONArray();
        for (int i = 0; i < 4; i++) { StringBuilder raw = new StringBuilder(); while (raw.length() < 8000) raw.append(ABOUT[i]).append(" y así lo contaba siempre el maestro a sus alumnos. "); blocks.put(new JSONObject().put("raw", raw.toString()).put("start", i * 600).put("end", i * 600 + 599)); }
        p.state.put("title", "Elul").put("transcribed", true).put("blocks", blocks); p.save(); int[] plans = {0}, asked = new int[4]; int[] order = {3, 0, 1, 2};
        GeminiWriter.PRETEND = (model, body) -> {
            if (body.contains("PLAN DEL CAPÍTULO")) { plans[0]++; StringBuilder b = new StringBuilder("ABRE: con el sastre\nPREGUNTA: ¿qué enseñan cuatro cosas del pueblo a quien las mira?\nSE GUARDA: la nieve\nCIERRA: vuelve al sastre\n"); for (int i = 0; i < 4; i++) b.append("=== PARTE ").append(i + 1).append(" ===\n## Tema ").append(i + 1).append("\nDUDA: por qué lo cuenta\nIDEAS: ").append(order[i] + 1).append("\n"); return b.toString(); }
            if (body.contains("=== PARTE 1 ===")) { StringBuilder b = new StringBuilder(); for (int i = 0; i < 4; i++) b.append("=== PARTE ").append(i + 1).append(" ===\n").append(i + 1).append(". RELATO: ").append(ABOUT[i]).append(", con todos sus detalles.\n"); return b.toString(); }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("Escribe ahora la parte (\\d) de 4").matcher(body); assertTrue("una petición que no esperaba: " + body.substring(0, Math.min(300, body.length())), m.find());
            int i = Integer.parseInt(m.group(1)) - 1; asked[i]++; assertTrue(body.contains("Eres escritor")); assertTrue(body.contains("La pregunta que lo mueve: ¿qué enseñan")); assertTrue("sus ideas", body.contains("RELATO: " + ABOUT[order[i]])); assertTrue("y cómo lo dijo", body.contains(ABOUT[order[i]] + " y así lo contaba siempre")); assertEquals("solo la primera abre", i == 0, body.contains("Abre con: ")); assertEquals("solo la última cierra", i == 3, body.contains("Cierra así: "));
            StringBuilder b = new StringBuilder(page(i)); if (i != 1 || body.contains("YA LO ESCRIBISTE UNA VEZ")) for (int k = 0; k < 70; k++) b.append("\n\nEl maestro volvía a contarlo a sus alumnos con otro ejemplo distinto, el número ").append(k).append('.'); return b.toString();
        };
        p.draft(false, new YouTubeEngine.Status() { public void set(String s) { } });
        assertEquals(1, plans[0]); assertArrayEquals("la que quedó apretada, otra vez", new int[]{1, 2, 1, 1}, asked); assertTrue(p.state.optBoolean("planned")); assertEquals(5, p.text("full").split("## Tema ").length);
    }

    @Test public void theLastChangeIsNotLost() throws Exception {
        Context c = RuntimeEnvironment.getApplication(); java.io.File f = new java.io.File(c.getFilesDir(), "avance-prueba"); f.mkdirs(); Advance.publish(f, Arrays.asList("uno viejo", "dos"), 2);
        List<String> now = Advance.keep(f, Advance.sections(f), "uno nuevo\n\ndos"); assertEquals("uno nuevo", now.get(0)); assertEquals("uno nuevo\n\ndos", Advance.whole(f, Advance.mark(0) + "\nuno viejo\n" + Advance.mark(1) + "\ndos"));
        List<List<String>> was = Arrays.asList(Arrays.asList("uno viejo"), Arrays.asList("dos")); assertEquals("uno nuevo\n\ndos", Advance.late(f, "uno viejo\n\ndos", was)); assertNull(Advance.late(f, "otra cosa", was));
    }
}
