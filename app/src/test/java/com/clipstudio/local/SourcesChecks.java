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
    @Test public void placesOfTheClass() {
        org.junit.Assert.assertArrayEquals(new String[]{"Shir Hashirim 5, 2-8", "Song of Songs 5:2-8"}, Sources.place("Shir Hashirim 5, 2-8"));
        org.junit.Assert.assertArrayEquals(new String[]{"Yeshayahu 51, 12", "Isaiah 51:12"}, Sources.place("[Yeshayahu 51, 12]"));
        org.junit.Assert.assertArrayEquals(new String[]{"Shemuel 1 17, 4-15", "I Samuel 17:4-15"}, Sources.place("Shemuel 1 17, 4-40"));
        org.junit.Assert.assertArrayEquals(new String[]{"Pirke Abot 2, 4", "Pirkei Avot 2:4"}, Sources.place("Pirke Abot 2, 4"));
        assertNull(Sources.place("Shabat 88, 2")); assertNull(Sources.place("Tehilim 23")); assertNull(Sources.place("Zohar 3, 12"));
        assertEquals("I Samuel 17:4", of("[Shemuel 1 17, 4]"));
        // The letters and vowels of what Sefaria sends (marks for singing, tags and entities go).
        assertEquals("אֲנִי יְשֵׁנָה וְלִבִּי עֵר קוֹל דּוֹדִי", Sources.vowels("אֲנִ֥י יְשֵׁנָ֖ה וְלִבִּ֣י עֵ֑ר ק֣וֹל&thinsp;<b>׀</b> דּוֹדִ֣י"));
        assertEquals("מִן הַחֹר", Sources.vowels("מִן־הַחֹ֔ר׃"));
    }
    @Test public void placesNobodySaidAreFound() {
        String said = "Como dice la Guemará en Masejet Yoma 20, el Satán no tiene permiso. Dijo Iyob...", doc = "El amado llama [Shir Hashirim 5, 4].\n!! El pasado ya no está [Eyob 11, 17], y así [Bamidbar Rabá 1, 7].\nNo acusa [Yoma 20A]. Otra vez [Shir Hashirim 5, 4] y [Shir Hashirim 6, 3].";
        java.util.List<String[]> x = Sources.unsaid(doc, said, java.util.Arrays.asList("Song of Songs 5:2-8", "Isaiah 51:12"));
        assertEquals(3, x.size()); assertEquals("[Eyob 11, 17]", x.get(0)[0]); assertEquals("Job 11:17", x.get(0)[1]); assertEquals("El pasado ya no está [Eyob 11, 17], y así [Bamidbar Rabá 1, 7].", x.get(0)[2]);
        assertEquals("[Bamidbar Rabá 1, 7]", x.get(1)[0]); assertNull(x.get(1)[1]); assertEquals("[Shir Hashirim 6, 3]", x.get(2)[0]);
        org.junit.Assert.assertTrue(Sources.covers("Song of Songs 5:2-8", "Song of Songs 5:8") && !Sources.covers("Song of Songs 5:2-8", "Song of Songs 5:9") && !Sources.covers("Isaiah 5:2", "Song of Songs 5:2"));
    }
    @Test public void aBookWrittenWrongIsNoticed() {
        org.junit.Assert.assertNotNull(Sources.meant("Elijá")); assertNull(Sources.meant("Mishná Berurá")); assertNull(Sources.meant("Tehilim")); assertNull(Sources.meant("Mesilat Yesharim")); assertNull(Sources.meant("Zohar")); assertNull(Sources.meant("Rambam")); assertNull(Sources.meant("Shuljan Aruj")); assertNull(Sources.meant("Midrash Tehilim"));
    }
    @Test public void unknownBooksAreLeftAlone() {
        assertNull(of("[Mesilat Yesharim 3]"));
    }
}
