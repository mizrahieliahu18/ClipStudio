package com.clipstudio.local;
import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** "Papelera y versiones": a deleted clip comes back as it was. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class HistoryChecks {
    @Test public void deletedClipCanBeRestored() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        File clip = new File(c.getFilesDir(), "projects/clip_1.json");
        clip.getParentFile().mkdirs();
        Files.write(clip.toPath(), "{\"clipTitle\":\"El rencor\"}".getBytes(StandardCharsets.UTF_8));
        new DraftStore(c).delete("clip_1");
        assertFalse(clip.isFile());
        History.Entry e = History.all(c).get(0);
        assertEquals("projects/clip_1.json", e.path);
        assertEquals("Clip · El rencor", e.name);
        History.restore(c, e);
        assertTrue(new String(Files.readAllBytes(clip.toPath()), StandardCharsets.UTF_8).contains("El rencor"));
        assertTrue("restored copy leaves the list", History.all(c).isEmpty());
    }
}
