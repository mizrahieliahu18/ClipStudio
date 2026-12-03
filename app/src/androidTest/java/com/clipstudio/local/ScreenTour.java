package com.clipstudio.local;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ScrollView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.Test;

/** Not a check: walks the real app on an emulator and saves screenshots for design review. */
public class ScreenTour {
    private File out;

    @Test public void tour() throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String label = InstrumentationRegistry.getArguments().getString("label", "telefono");
        out = new File(new File(c.getExternalFilesDir(null), "screens"), label);
        out.mkdirs();
        seed(c);
        boolean dark = "si".equals(InstrumentationRegistry.getArguments().getString("dark", "no"));
        c.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putInt("mode", dark ? 1 : 2).commit();
        c.getSharedPreferences("home", Context.MODE_PRIVATE).edit().putBoolean("onboarded", false).commit();
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            pause(2000); shot("00-tutorial");
        }
        c.getSharedPreferences("home", Context.MODE_PRIVATE).edit().putBoolean("onboarded", true).commit();
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            pause(2500);
            shot("01-inicio");
            scroll(s, 900); shot("02-inicio-abajo"); scroll(s, 0);
            call(s, "showPage", field(s, "createPage")); pause(800); shot("03-crear");
            scroll(s, 1100); pause(500); shot("03b-crear-abajo"); scroll(s, 0);
            call(s, "showFolders"); pause(1500); shot("04-proyectos");
            s.onActivity(a -> {
                try {
                    DraftStore d = new DraftStore(a);
                    for (ProjectFolders.Folder f : ProjectFolders.all(a, d)) if (f.name.startsWith("Parashat")) {
                        Method m = MainActivity.class.getDeclaredMethod("showFolder", ProjectFolders.Folder.class);
                        m.setAccessible(true); m.invoke(a, f); break;
                    }
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            pause(1500); shot("05-carpeta");
            s.onActivity(a -> {
                try {
                    Bundle st = new DraftStore(a).load("clip_1001");
                    set(a, "openProjectName", "clip_1001");
                    Method r = MainActivity.class.getDeclaredMethod("restore", Bundle.class); r.setAccessible(true); r.invoke(a, st);
                    Method p = MainActivity.class.getDeclaredMethod("showPage", android.widget.LinearLayout.class); p.setAccessible(true);
                    p.invoke(a, get(a, "editPage"));
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            pause(3500); shot("06-editar");
            call(s, "editTab", 1); pause(700); shot("07-editar-subtitulos");
            call(s, "editTab", 2); pause(700); shot("08-editar-estilo");
            scroll(s, 1400); pause(500); shot("08b-editar-estilo-abajo"); scroll(s, 0);
            call(s, "showPage", field(s, "settingsPage")); pause(800); shot("09-ajustes");
            scroll(s, 1400); pause(500); shot("10-ajustes-abajo");
            scroll(s, 2800); pause(500); shot("10b-ajustes-final");
            call(s, "editDictionary"); pause(1200); shot("11-diccionario");
            pressBack(); pause(800);
            call(s, "editGemini"); pause(1200); shot("12-gemini");
            pressBack(); pause(800);
            s.onActivity(BookletEditor::open); pause(1200); shot("13-folleto");
        }
        EditorialProject ep = new EditorialProject(c, "https://youtu.be/demoTour", true, "auto", WhisperEngine.Model.values()[0], "");
        ep.state.put("transcribed", true); ep.state.put("title", "La fuerza de la Emuná"); ep.state.put("author", "");
        ep.state.put("date", "Parashat Vayetzé");
        ep.state.put("full", "## Una misión única\nLa Torá nos enseña que cada persona llega al mundo con una misión que nadie más puede cumplir. No es casualidad dónde nacimos ni qué pruebas nos tocan.\nPor eso el trabajo de cada día no se mide comparándonos con otros, sino con lo que nosotros mismos podemos llegar a ser.\n## La fuerza para cumplirla\nLa Emuná no es solo creer: es saber que cada paso está acompañado. Cuando lo vivimos así, el miedo deja de mandar.");
        ep.save();
        android.content.Intent wi = new android.content.Intent(c, EditorialActivity.class).putExtra("completedFolder", ep.folder.getName());
        try (ActivityScenario<EditorialActivity> w = ActivityScenario.launch(wi)) {
            pause(2000); shot("14-word");
            w.onActivity(a -> { try { Method m = EditorialActivity.class.getDeclaredMethod("setEditing", boolean.class); m.setAccessible(true); m.invoke(a, true); } catch (Exception e) { throw new RuntimeException(e); } });
            pause(800); shot("15-word-editar");
        }
        // The app (and its files) is uninstalled after the test: copy the shots where adb can pull them.
        android.os.ParcelFileDescriptor pfd = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("mkdir -p /data/local/tmp/screens");
        try (InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd)) { while (in.read() >= 0) { } }
        pfd = InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .executeShellCommand("cp -r " + out.getAbsolutePath() + " /data/local/tmp/screens/");
        try (InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd)) { while (in.read() >= 0) { } }
    }

    private void seed(Context c) throws Exception {
        c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE).edit().putBoolean("batteryAsked", true)
                .putString("dictionary", "atzlaja = Hatzlajá\nmidot = Midot\nyetser ara = Yetzer Hará\nbitajon = Bitajón\njesed = Jésed").commit();
        File video = new File(c.getFilesDir(), "demo.mp4");
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("demo.mp4");
             FileOutputStream o = new FileOutputStream(video)) { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); }
        String src = Uri.fromFile(video).toString();
        DraftStore d = new DraftStore(c);
        String[] titles = {"La fuerza de la Emuná", "Por qué tapaban los pozos", "El valor de una lágrima"};
        for (int i = 0; i < 3; i++) {
            Bundle s = new Bundle();
            s.putString("source", src); s.putString("origin", src);
            s.putString("start", String.valueOf(i * 20)); s.putString("end", String.valueOf(i * 20 + 18));
            s.putString("clipTitle", titles[i]);
            s.putString("caption", Captions.serialize(java.util.Arrays.asList(
                    new Captions.Cue(0, 3, "Taparon los pozos que cavaron", null),
                    new Captions.Cue(3, 6, "los siervos de Abraham", null),
                    new Captions.Cue(6, 9, "¿Por qué taparon una fuente de agua?", null),
                    new Captions.Cue(9, 12, "Ellos también pueden usarla", null))));
            s.putInt("style", 3); s.putInt("font", 3);
            d.save("clip_100" + (i + 1), s);
        }
        ProjectFolders.ensure(c, src, "Parashat Toledot 5787");
        ProjectFolders.ensure(c, "https://youtu.be/AAAAAAAAAA1", "Clase de Emuná · Martes");
        ProjectFolders.ensure(c, "https://youtu.be/AAAAAAAAAA2", "Pirké Abot · capítulo 2");
        ProjectFolders.ensure(c, "https://youtu.be/AAAAAAAAAA3", "Shabat Shuvá");
        int[][] colors = {{0xff1d3b36, 0xffb08850}, {0xff2a2440, 0xff6a5acd}, {0xff40261d, 0xffd0703a}, {0xff1a2f45, 0xff4aa0d0}};
        int k = 0;
        for (ProjectFolders.Folder f : ProjectFolders.all(c, d)) {
            Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(b);
            int[] col = colors[k++ % colors.length];
            android.graphics.Paint p = new android.graphics.Paint();
            p.setShader(new android.graphics.LinearGradient(0, 0, 640, 360, col[0], col[1], android.graphics.Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, 640, 360, p);
            try (FileOutputStream o = new FileOutputStream(ProjectFolders.thumbFile(c, "folder-" + f.key()))) {
                b.compress(Bitmap.CompressFormat.JPEG, 90, o);
            }
        }
    }

    private void shot(String name) throws Exception {
        // Emulator-only "System UI isn't responding" popups would cover the screen.
        InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS").close();
        pause(400);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        Bitmap b = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        if (b == null) return;
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
    private static void pressBack() { InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK); }
    private static void pause(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }

    private static Object get(Object o, String name) throws Exception { Field f = MainActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(o); }
    private static void set(Object o, String name, Object v) throws Exception { Field f = MainActivity.class.getDeclaredField(name); f.setAccessible(true); f.set(o, v); }
    private static Object field(ActivityScenario<MainActivity> s, String name) {
        Object[] r = new Object[1];
        s.onActivity(a -> { try { r[0] = get(a, name); } catch (Exception e) { throw new RuntimeException(e); } });
        return r[0];
    }
    private static void call(ActivityScenario<MainActivity> s, String method, Object... args) {
        s.onActivity(a -> {
            try {
                for (Method m : MainActivity.class.getDeclaredMethods()) {
                    if (!m.getName().equals(method) || m.getParameterCount() != args.length) continue;
                    m.setAccessible(true); m.invoke(a, args); return;
                }
                throw new NoSuchMethodException(method);
            } catch (Exception e) { throw new RuntimeException(e); }
        });
    }
    private static void scroll(ActivityScenario<MainActivity> s, int y) {
        s.onActivity(a -> { try { ((ScrollView) get(a, "scroll")).scrollTo(0, y); } catch (Exception e) { throw new RuntimeException(e); } });
        pause(500);
    }
}
