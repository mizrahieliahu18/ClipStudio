package com.clipstudio.local;
import android.os.Bundle;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class EditHistoryChecks {
    private static Bundle state(String caption) { Bundle b = new Bundle(); b.putString("start", "0"); b.putString("end", "10"); b.putString("caption", caption); return b; }

    @Test public void undoAndRedoWalkTheEdits() {
        EditHistory h = new EditHistory();
        h.record(state("uno"));
        assertFalse(h.canUndo());
        assertFalse(h.record(state("uno")));          // same state: not a step
        h.record(state("dos"));
        assertTrue(h.canUndo());
        Bundle back = h.undo();
        assertEquals("uno", back.getString("caption"));
        h.applied(back);
        assertTrue(h.canRedo());
        Bundle again = h.redo();
        assertEquals("dos", again.getString("caption"));
    }
}
