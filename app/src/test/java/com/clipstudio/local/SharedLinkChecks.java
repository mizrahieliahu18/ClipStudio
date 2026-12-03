package com.clipstudio.local;

import static org.junit.Assert.*;
import org.junit.Test;

public class SharedLinkChecks {
    @Test public void findsTheLinkInsideSharedText() {
        assertEquals("https://youtu.be/wCxmjAi_Z1M", SharedLink.from("Mira esta clase: https://youtu.be/wCxmjAi_Z1M."));
        assertEquals("https://open.spotify.com/episode/abc?si=1", SharedLink.from("https://open.spotify.com/episode/abc?si=1"));
    }
    @Test public void rejectsTextWithoutWebLinks() {
        assertNull(SharedLink.from("hola"));
        assertNull(SharedLink.from(null));
        assertNull(SharedLink.from("file:///sdcard/x.mp4"));
        assertNull(SharedLink.from("javascript:alert(1)"));
    }
}
