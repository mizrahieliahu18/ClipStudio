package com.clipstudio.local;

import static org.junit.Assert.*;

import android.content.Context;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** His money: when his credit may be used, how much is counted, and where it stops. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CreditChecks {
    private static JSONObject took(long read, long written, long thought) throws Exception { return new JSONObject().put("promptTokenCount", read).put("candidatesTokenCount", written).put("thoughtsTokenCount", thought); }

    private static void tomorrow(Context c) { c.getSharedPreferences("gemini_credit", Context.MODE_PRIVATE).edit().remove("day." + Usage.today()).commit(); }

    @Test public void itStopsAtHisLimit() throws Exception {
        Context c = RuntimeEnvironment.getApplication(); GeminiWriter.key(c); Credit.set(c, "", 8);
        assertFalse("sin clave no se usa", Credit.ready(c)); assertTrue(Credit.line(c), Credit.line(c).startsWith("No lo usas"));
        Credit.set(c, "AIzaClaveDeMentiraParaLaPrueba", 1); assertTrue(Credit.ready(c)); assertEquals("Este mes: 0.00 de 1 dólares.", Credit.line(c));
        // Ten minutes of class and its two texts, a page written, and what it thought: what is thought is paid as written.
        assertEquals(.030 + .015 + .060, Credit.cost(took(20_000, 2_000, 8_000)), 1e-9); assertEquals("sin cuenta de Google, de más y no de menos", Credit.ONE, Credit.cost(null), 0);
        Credit.set(c, "AIzaClaveDeMentiraParaLaPrueba", 8); Credit.paid(c, took(20_000, 2_000, 8_000)); assertTrue(Credit.ready(c, true)); assertFalse("la mitad del día se guarda para redactar", Credit.ready(c, false));
        c.getSharedPreferences("gemini_credit", Context.MODE_PRIVATE).edit().clear().commit(); Credit.set(c, "AIzaClaveDeMentiraParaLaPrueba", 1);
        int n = 0; while (Credit.ready(c)) { Credit.paid(c, took(20_000, 2_000, 8_000)); n++; }
        // One day takes only its part, so twenty classes fit in the month; the next day there is more.
        assertEquals("lo de un día", 3, n); assertTrue(Credit.today(c) <= Credit.share(c)); assertTrue(Credit.line(c), Credit.line(c).contains("hasta mañana"));
        assertFalse("el tope del mes todavía no", Credit.line(c).contains("Llegó a tu tope"));
        for (int day = 0; day < 9; day++) { tomorrow(c); while (Credit.ready(c)) { Credit.paid(c, took(20_000, 2_000, 8_000)); n++; } }
        assertTrue(n + " y " + Credit.spent(c), n == 8 && Credit.spent(c) <= 1); assertTrue(Credit.line(c), Credit.line(c).contains("Llegó a tu tope")); assertTrue(Credit.report(c), Credit.report(c).contains("8 peticiones"));
        // With a higher limit it goes on from what was spent; another month starts from nothing.
        tomorrow(c); Credit.set(c, "AIzaClaveDeMentiraParaLaPrueba", 5); assertTrue(Credit.ready(c)); assertEquals(.84, Credit.spent(c), 1e-9);
        // Google does not take the key: he is told, and it is not asked again for a while.
        Credit.rest(c, 60_000, "Google no aceptó la clave de tu crédito. Revísala en Ajustes."); assertFalse(Credit.ready(c)); assertTrue(Credit.line(c).contains("Revísala"));
        Credit.set(c, "", 5); assertFalse(Credit.ready(c));
    }

    @Test public void aClassWithCreditIsNotToldToWait() throws Exception {
        Context c = RuntimeEnvironment.getApplication(); GeminiWriter.setKey(c, "AIzaClaveGratisDeMentiraPrueba"); WakeUp.spent(c, System.currentTimeMillis() + 3_600_000);
        assertTrue(WakeUp.forClass(c), WakeUp.forClass(c).contains("ya no queda Gemini gratis"));
        Credit.set(c, "AIzaClaveDeMentiraParaLaPrueba", 8); if (GeminiWriter.online(c)) assertEquals("", WakeUp.forClass(c));
        assertTrue("el libro sí espera", WakeUp.geminiNow(c).contains("ya no queda Gemini gratis"));
        Credit.set(c, "", 8); GeminiWriter.setKey(c, ""); WakeUp.spent(c, 0);
    }
}
