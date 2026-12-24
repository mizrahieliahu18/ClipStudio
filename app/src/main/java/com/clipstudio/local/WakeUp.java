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
    /** The jobs in line that wait for their hour: an alarm of their own for the first one. */
    static void scheduleQueue(Context c) {
        long at = ProcessingJob.nextAt(c); AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 8, new Intent(c, WakeUp.class).setAction(LINE), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (at <= 0) { am.cancel(pi); return; }
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }
    private static final String LINE = "com.clipstudio.local.LINE";
    static void cancel(Context c) { try { c.getSystemService(AlarmManager.class).cancel(intent(c)); } catch (Exception ignored) { } }
    private static PendingIntent intent(Context c) {
        return PendingIntent.getBroadcast(c, 7, new Intent(c, WakeUp.class).setAction("com.clipstudio.local.WAKE"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public void onReceive(Context c, Intent i) {
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(i.getAction());
        if (boot || LINE.equals(i.getAction())) {
            long due = ProcessingJob.nextAt(c);
            // With another job going (or paused) it stays in line: it follows when that one ends.
            if (due > System.currentTimeMillis() + 30_000) scheduleQueue(c);
            else if (due > 0 && !ProcessingJob.occupied(c)) try { ProcessingService.start(c); } catch (Exception e) { Diag.log("No se pudo terminar solo un Word", e); }
            if (!boot) return;
        }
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
