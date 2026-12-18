package com.clipstudio.local;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * The free quota is gone for the day: instead of keeping the app awake for up to a day (Android stops that after
 * about 6 hours), the job stops and an alarm starts it again when the quota is back. Also after a restart of the phone.
 */
@androidx.media3.common.util.UnstableApi
public final class WakeUp extends BroadcastReceiver {
    /** Thrown by the book when it has to wait for tomorrow's quota: when, and what for the screen. */
    static final class Tomorrow extends java.io.IOException {
        final long at;
        Tomorrow(long at, String message) { super(message); this.at = at; }
    }

    static void schedule(Context c, long at) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = intent(c);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }
    static void cancel(Context c) { try { c.getSystemService(AlarmManager.class).cancel(intent(c)); } catch (Exception ignored) { } }
    private static PendingIntent intent(Context c) {
        return PendingIntent.getBroadcast(c, 7, new Intent(c, WakeUp.class).setAction("com.clipstudio.local.WAKE"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public void onReceive(Context c, Intent i) {
        ProcessingJob job = ProcessingJob.read(c);
        long at = job == null ? 0 : job.data.optLong("wakeAt");
        // Only a job that stopped to wait for the quota (not one you paused yourself).
        if (at <= 0 || !"paused".equals(job.data.optString("state"))) return;
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || System.currentTimeMillis() < at - 60_000) {
            schedule(c, Math.max(at, System.currentTimeMillis() + 60_000)); return;
        }
        try { ProcessingService.start(c); }
        catch (Exception e) { Diag.log("No se pudo seguir solo a la hora", e); }
    }
}
