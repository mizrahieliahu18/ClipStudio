package com.clipstudio.local;

import org.junit.Test;
import static org.junit.Assert.*;

public class EditorialOutputTest {
    @Test public void threeChoicesNeverDisappear() {
        assertArrayEquals(new String[]{"Word completo","Folleto","Word y folleto"},EditorialOutput.labels());
        assertEquals(EditorialOutput.WORD,EditorialOutput.at(0));
        assertEquals(EditorialOutput.BOOKLET,EditorialOutput.at(1));
        assertEquals(EditorialOutput.BOTH,EditorialOutput.at(2));
    }
    @Test public void createAndRedoRoundTripToSameServiceFlags() {
        for(EditorialOutput selected:EditorialOutput.values()){
            assertEquals(selected,EditorialOutput.fromCode(selected.code));
            assertEquals(selected,EditorialOutput.fromFlags(selected.word,selected.brief));
        }
        assertTrue(EditorialOutput.BOTH.word);
        assertTrue(EditorialOutput.BOTH.brief);
        assertFalse(EditorialOutput.WORD.brief);
        assertFalse(EditorialOutput.BOOKLET.word);
    }
}
