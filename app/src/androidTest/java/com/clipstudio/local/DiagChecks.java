package com.clipstudio.local;

import android.content.Context;
import android.util.Log;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.junit.Test;

/** Runs the Gemini key check and the Drive connect flow on a real Android and logs what the user would see. */
public class DiagChecks {
    private static final String TAG = "DerashtudioDiag";

    @Test public void geminiBadKeyAnswersQuickly() {
        long t = System.currentTimeMillis();
        try { GeminiWriter.check("AIzaSyD-this-is-not-a-real-key-0123456789"); Log.i(TAG, "gemini: OK?!"); }
        catch (Exception e) { Log.i(TAG, "gemini: " + e.getClass().getSimpleName() + " · " + e.getMessage()); }
        Log.i(TAG, "gemini ms: " + (System.currentTimeMillis() - t));
    }

    @Test public void driveConnectShowsAResult() throws Exception {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            Thread.sleep(2000);
            s.onActivity(a -> { try { Method m = MainActivity.class.getDeclaredMethod("syncTapped"); m.setAccessible(true); m.invoke(a); } catch (Exception e) { Log.i(TAG, "drive call: " + e); } });
            for (int i = 0; i < 15; i++) {
                Thread.sleep(1000);
                s.onActivity(a -> {
                    try { Field f = MainActivity.class.getDeclaredField("syncState"); f.setAccessible(true);
                        Object v = f.get(a); Log.i(TAG, "drive state: " + (v == null ? "null" : ((android.widget.TextView) v).getText())); }
                    catch (Exception e) { Log.i(TAG, "drive read: " + e); }
                });
            }
        }
    }
}
