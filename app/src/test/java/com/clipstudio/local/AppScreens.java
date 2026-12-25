package com.clipstudio.local;

import static org.junit.Assert.*;

import android.view.View;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Inicio, Nuevo proyecto, Proyectos, the clip editor's three tabs and Ajustes, drawn to build/shots to be looked at. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-night-xxhdpi")
public class AppScreens {
    private static void tour(String name) throws Exception {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        c.getSharedPreferences("home", 0).edit().putBoolean("onboarded", true).commit();
        MainActivity seed = Robolectric.buildActivity(MainActivity.class).get(); ReaderScreens.book(seed);
        String url = "https://youtu.be/bbbbbbbbbbb"; ProjectFolders.Folder f = ProjectFolders.ensure(c, url, "Parashat Bamidbar: el valor de cada persona");
        ProjectFolders.ensure(c, "https://youtu.be/aaaaaaaaaaa", "Shabat Shalom");
        for (int i = 1; i < 4; i++) {
            android.os.Bundle s = new android.os.Bundle(); s.putString("source", "file:///no.mp4"); s.putString("youtube", url); s.putString("start", "10"); s.putString("end", "52");
            s.putString("caption", "0 | 3 | Cada persona cuenta\n3 | 6 | y por eso Hashem nos cuenta"); s.putString("clipTitle", "Por qué Hashem nos cuenta uno por uno " + i); new DraftStore(c).save("clip_" + i, s);
        }
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get(); View root = a.getWindow().getDecorView();
        a.showPage(a.homePage); ReaderScreens.shot(root, name + "-1-inicio");
        a.showPage(a.createPage); ReaderScreens.shot(root, name + "-2-nuevo");
        // A class that is only text stands with the books; the one with clips keeps its picture below.
        for (int i = 1; i < 12; i++) { String only = "https://youtu.be/ccccccccc" + (char) ('a' + i) + "x"; ProjectFolders.ensure(c, only, "Elul, clase " + i); EditorialProject w = new EditorialProject(c, only, true, "whisper", WhisperEngine.Model.TURBO, ""); w.state.put("title", "Elul, clase " + i).put("full", "## Tema\n\nTexto."); w.save(); }
        a.clearCreateForm(); a.showFolders(); ReaderScreens.shot(root, name + "-3-proyectos");
        assertNotNull(ReaderScreens.text(root, "Libros y Word")); assertNotNull(ReaderScreens.text(root, "Elul, clase")); assertNotNull(ReaderScreens.text(root, "Parashat Bamidbar"));
        TextView more = ReaderScreens.text(root, "Ver "); assertNotNull("lo que no cabe se puede ver", more); ReaderScreens.tapExact(root, more.getText().toString()); assertNull(ReaderScreens.text(root, "Ver "));
        a.showFolder(f); ReaderScreens.shot(root, name + "-3b-proyecto"); assertEquals("los clips a la vista", View.VISIBLE, a.folderClipList.getVisibility());
        a.showPage(a.editPage);
        for (int k = 0; k < 3; k++) { a.editTab(k); ReaderScreens.shot(root, name + "-4-editor-" + (k + 1)); assertTrue(a.editTabs[k].isSelected()); }
        for (int k = 1; k < a.styleTopics.length; k++) { a.styleTopics[k].performClick(); ReaderScreens.shot(root, name + "-4-estilo-" + (k + 1)); assertTrue(a.styleTopics[k].isSelected()); }
        a.showPage(a.settingsPage); ReaderScreens.shot(root, name + "-5-ajustes");
        a.scroll.scrollTo(0, 1500); ReaderScreens.shot(root, name + "-6-ajustes-abajo");
        a.editCredit(); ReaderScreens.shot(org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView(), name + "-7-credito"); org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss();
    }
    @Test public void phone() throws Exception { tour("app"); }
    @Test @Config(sdk = 34, qualifiers = "w412dp-h915dp-notnight-xxhdpi") public void phoneLight() throws Exception { tour("claro"); }
    /** On 24-12-2026 his free key was gone after he put the one of his credit: «Quitar clave» was where «Cancelar» always is. */
    @Test public void aKeyIsNotLostByMistake() throws Exception {
        String free = "AIzaClaveGratisDeMentiraPrueba", paid = "AQ.ClaveDelCreditoDeMentiraPrueba"; android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        c.getSharedPreferences("home", 0).edit().putBoolean("onboarded", true).commit(); GeminiWriter.setKey(c, free); Credit.set(c, paid, 8);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        a.editGemini(); press("Cancelar"); assertEquals(free, GeminiWriter.key(c)); a.editCredit(); press("Cancelar"); assertEquals(paid, Credit.key(c));
        // The one of the credit does not go in the place of the free one: everything would cost money.
        a.editGemini(); type(free, paid); press("Guardar"); assertTrue(ReaderScreens.says(sheet(), "aquí gastaría dinero")); assertEquals(free, GeminiWriter.key(c));
        // Empty and saved: it asks first.
        type(paid, ""); press("Guardar"); assertTrue(ReaderScreens.says(sheet(), "¿Quitar tu clave de Gemini?")); assertEquals(free, GeminiWriter.key(c)); press("Quitar"); assertEquals("", GeminiWriter.key(c)); assertEquals("la otra sigue", paid, Credit.key(c));
        // Saved, but this phone can't read it: it is not said that there is none.
        c.getSharedPreferences("gemini", 0).edit().putString("keyEnc", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA").commit(); assertTrue(GeminiWriter.keyLocked(c)); assertEquals("", GeminiWriter.key(c));
        c.getSharedPreferences("gemini", 0).edit().remove("keyEnc").commit(); assertFalse(GeminiWriter.keyLocked(c)); Credit.set(c, "", 8);
    }
    private static View sheet() { return org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView(); }
    private static void press(String what) { ReaderScreens.tapExact(sheet(), what); org.robolectric.shadows.ShadowLooper.idleMainLooper(); }
    private static void type(String was, String now) {
        java.util.ArrayList<View> all = new java.util.ArrayList<>(java.util.Collections.singletonList(sheet()));
        for (int i = 0; i < all.size(); i++) { View v = all.get(i); if (v instanceof android.widget.EditText && ((android.widget.EditText) v).getText().toString().equals(was)) { ((android.widget.EditText) v).setText(now); return; } if (v instanceof android.view.ViewGroup) for (int k = 0; k < ((android.view.ViewGroup) v).getChildCount(); k++) all.add(((android.view.ViewGroup) v).getChildAt(k)); }
        fail("no está el espacio de la clave");
    }

    @Test public void bookletAndForm() throws Exception {
        BookletEditor b = Robolectric.buildActivity(BookletEditor.class).setup().get(); ReaderScreens.shot(b.getWindow().getDecorView(), "folleto-1-diseno");
        EditorialActivity e = Robolectric.buildActivity(EditorialActivity.class).setup().get(); ReaderScreens.shot(e.getWindow().getDecorView(), "word-0-clase-escrita");
    }
}
