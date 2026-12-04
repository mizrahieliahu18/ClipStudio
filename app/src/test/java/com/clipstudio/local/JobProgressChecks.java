package com.clipstudio.local;

import static org.junit.Assert.*;
import org.junit.Test;

public class JobProgressChecks {
    @Test public void neverGoesBackAcrossStages() {
        JobProgress p = new JobProgress(true, true, true, true, true);
        int a = p.update("Descargando audio (100%)", 0);
        int b = p.update("Escuchando la clase · 10 min de 58 min (17%)", 1000);
        int c = p.update("Clip 1/4 · Descargando video (100%)", 2000);
        int d = p.update("Clip 2/4 · Descargando video (5%)", 3000);
        int e = p.update("Descargando modelo editorial: 40%", 4000);
        p.wordPart();
        int f = p.update("Redactando el Word · sección 1 de 12 (3%)", 5000);
        assertTrue(a <= b && b <= c && c <= d && d <= e && e <= f);
        assertEquals(d, e);
        assertTrue("never reaches 100 before the end", p.update("Exportando clip 4/4 · Codificando (100%)", 6000) < 100);
    }

    @Test public void stagePercentDoesNotJumpTheBar() {
        JobProgress p = new JobProgress(true, false, false, false, false);
        int x = p.update("Descargando audio (100%)", 0);
        assertTrue("download alone is a small part: " + x, x < 10);
    }

    @Test public void etaFromPace() {
        JobProgress p = new JobProgress(false, true, false, false, true);
        p.update("Escuchando la clase · 0 min de 58 min (0%)", 0);
        p.update("Escuchando la clase · 29 min de 58 min (50%)", 10 * 60_000);
        int m = p.minutesLeft(10 * 60_000);
        assertTrue("minutes " + m, m > 15 && m < 60);
        assertEquals("falta 1 h 10 min", JobProgress.eta(70));
        assertEquals("calculando tiempo", JobProgress.eta(-1));
    }

    @Test public void wordSectionsMoveTheBar() {
        JobProgress p = new JobProgress(false, true, false, false, true);
        int a = p.update("Redactando el Word · sección 2 de 8", 0);
        int b = p.update("Redactando el Word · sección 5 de 8", 1000);
        assertTrue("sections count: " + a + " → " + b, b > a);
        assertEquals("lleva 4 min", JobProgress.eta(-1, 4));
    }
}
