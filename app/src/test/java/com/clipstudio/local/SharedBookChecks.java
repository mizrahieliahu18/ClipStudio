package com.clipstudio.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.io.File;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/** The reader and the translation running in the background share one copy of the book: nothing they save is lost. */
@RunWith(RobolectricTestRunner.class)
public class SharedBookChecks {
    @Test public void oneCopyPerBookAndReplaceIsKept() throws Exception {
        android.content.Context c = RuntimeEnvironment.getApplication();
        BookTranslation made = BookTranslation.create(c, "Prueba", "שלום עולם\n\nעוד פסקה");
        File folder = made.folder;
        BookTranslation reader = BookTranslation.open(folder), service = BookTranslation.open(folder);
        assertSame(reader, service);
        made.state.getJSONArray("done").put("El Rab dijo hola.");
        made.save();
        assertEquals(1, reader.replacePlain("hola", "shalom"));
        service.save(); // the translation saving its next pages must not undo the replacement
        org.json.JSONObject onDisk = new org.json.JSONObject(new String(new android.util.AtomicFile(new File(folder, "book.json")).readFully(), "UTF-8"));
        assertEquals("El Rab dijo shalom.", onDisk.getJSONArray("done").getString(0));
    }
}
