package com.clipstudio.local;

import static org.junit.Assert.*;

import android.view.View;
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
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get(); View root = a.getWindow().getDecorView();
        a.showPage(a.homePage); ReaderScreens.shot(root, name + "-1-inicio");
        a.showPage(a.createPage); ReaderScreens.shot(root, name + "-2-nuevo");
        a.clearCreateForm(); a.showFolders(); ReaderScreens.shot(root, name + "-3-proyectos");
        a.showPage(a.editPage);
        for (int k = 0; k < 3; k++) { a.editTab(k); ReaderScreens.shot(root, name + "-4-editor-" + (k + 1)); assertTrue(a.editTabs[k].isSelected()); }
        for (int k = 1; k < a.styleTopics.length; k++) { a.styleTopics[k].performClick(); ReaderScreens.shot(root, name + "-4-estilo-" + (k + 1)); assertTrue(a.styleTopics[k].isSelected()); }
        a.showPage(a.settingsPage); ReaderScreens.shot(root, name + "-5-ajustes");
        a.scroll.scrollTo(0, 1500); ReaderScreens.shot(root, name + "-6-ajustes-abajo");
    }
    @Test public void phone() throws Exception { tour("app"); }
    @Test @Config(sdk = 34, qualifiers = "w412dp-h915dp-notnight-xxhdpi") public void phoneLight() throws Exception { tour("claro"); }
}
