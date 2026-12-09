package com.clipstudio.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.regex.Matcher;
import org.junit.Test;

/** Quoted sources in his format become Sefaria's names (the lookup itself needs internet and is not tested here). */
public class SourcesChecks {
    private static String of(String quoted) {
        Matcher m = Sources.REF.matcher(quoted);
        assertTrue(quoted, m.find());
        return Sources.sefaria(m.group(1), m.group(2), m.group(3));
    }
    @Test public void hisFormatMapsToSefaria() {
        assertEquals("Shabbat 88b", of("como dice [Shabat 88B] así"));
        assertEquals("Genesis 5:7", of("[Bereshit 5, 7]"));
        assertEquals("Pirkei Avot 1:2", of("[Pirké Abot 1, 2]"));
        assertEquals("Bava Kamma 10a", of("[Babá Kamá 10a]"));
        assertEquals("Psalms 23:1", of("[Tehilim 23, 1]"));
    }
    @Test public void unknownBooksAreLeftAlone() {
        assertNull(of("[Mesilat Yesharim 3]"));
    }
}
