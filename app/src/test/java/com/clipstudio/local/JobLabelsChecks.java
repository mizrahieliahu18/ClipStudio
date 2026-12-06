package com.clipstudio.local;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class JobLabelsChecks {
    @Test public void jobsSayWhatTheyAre() throws Exception {
        assertEquals("Word y folleto · La ultima guerra", JobLabels.label(new JSONObject().put("kind", "word").put("brief", true).put("wantWord", true).put("title", "La ultima guerra")));
        assertEquals("Folleto · Bueno X3", JobLabels.label(new JSONObject().put("kind", "word").put("brief", true).put("title", "Bueno X3")));
        assertEquals("Word", JobLabels.label(new JSONObject().put("kind", "word")));
        assertEquals("Rehacer clip · El rencor", JobLabels.label(new JSONObject().put("kind", "redo").put("title", "Rehacer clip · El rencor")));
    }
}
