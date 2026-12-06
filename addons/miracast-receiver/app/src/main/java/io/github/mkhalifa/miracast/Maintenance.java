package io.github.mkhalifa.miracast;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.os.SystemClock;

import java.time.Instant;
import java.time.ZonedDateTime;

/** Weekly maintenance reboot: stage A alarm checks the TV is idle, stage B (RebootActivity) reboots, stage C taps the post-boot dialog. */
final class Maintenance {
    static final String ACTION_STAGE_A = "io.github.mkhalifa.miracast.REBOOT_STAGE_A";
    static final String EXTRA_SCHEDULED = "scheduled";
    static final String EXTRA_TRIGGER = "trigger";
    static final String EXTRA_SKIP_UPTIME = "skip_uptime";
    static final long STAGE_B_DELAY_MS = 5_000;
    static final long PENDING_WINDOW_MS = 30 * 60_000L;
    private static final int RC_WEEKLY = 1;
    private static final int RC_TEST = 2;
    private static final int RC_RETRY = 3;
    private static final int RC_STAGE_B = 4;
    private static final int RC_SHOW = 5;

    private Maintenance() {
    }

    /** Arms the stage A alarm for the next Wednesday 03:30. */
    static void armWeekly(Context c) {
        ZonedDateTime next = RebootPlan.next(ZonedDateTime.now());
        long at = next.toInstant().toEpochMilli();
        armStageA(c, RC_WEEKLY, at, at, false);
        SessionLog.i("maintenance reboot armed for " + next);
    }

    /** Arms the weekly alarm unless one is already set. */
    static void armWeeklyIfMissing(Context c) {
        PendingIntent existing = PendingIntent.getBroadcast(c, RC_WEEKLY, stageAIntent(c),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (existing != null) return;
        armWeekly(c);
    }

    /** Test hook: stage A in {@code seconds}, treating that time as the scheduled time and skipping the uptime guard. */
    static void armTest(Context c, long seconds) {
        long at = System.currentTimeMillis() + seconds * 1000;
        armStageA(c, RC_TEST, at, at, true);
        SessionLog.i("maintenance reboot test armed in " + seconds + " s");
    }

    private static Intent stageAIntent(Context c) {
        return new Intent(c, MaintenanceReceiver.class).setAction(ACTION_STAGE_A);
    }

    private static void armStageA(Context c, int code, long scheduledMs, long triggerMs, boolean skipUptime) {
        Intent i = stageAIntent(c)
                .putExtra(EXTRA_SCHEDULED, scheduledMs)
                .putExtra(EXTRA_TRIGGER, triggerMs)
                .putExtra(EXTRA_SKIP_UPTIME, skipUptime);
        PendingIntent pi = PendingIntent.getBroadcast(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            c.getSystemService(AlarmManager.class).setAlarmClock(new AlarmManager.AlarmClockInfo(triggerMs, showIntent(c)), pi);
        } catch (RuntimeException e) {
            SessionLog.w("maintenance alarm not set", e);
        }
    }

    /** Only setAlarmClock alarms fire while this TV is in standby. */
    private static PendingIntent showIntent(Context c) {
        return PendingIntent.getActivity(c, RC_SHOW, new Intent(c, SettingsActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }

    /** Stage A: re-arm next week, then reboot only when nobody is watching and cast is off. */
    static void onStageA(Context c, long scheduledMs, long triggerMs, boolean skipUptime) {
        armWeekly(c);
        Prefs prefs = new Prefs(c);
        String skip = RebootPlan.stageASkip(SystemClock.elapsedRealtime(), skipUptime,
                !prefs.shizukuAuth().isEmpty(), prefs.enabled(),
                c.getSystemService(PowerManager.class).isInteractive());
        if (skip == null) {
            armStageB(c, triggerMs, skipUptime);
            return;
        }
        if (!RebootPlan.retryable(skip)) {
            SessionLog.i("maintenance reboot skipped (" + skip + "): next try next week");
            return;
        }
        armRetry(c, skip, scheduledMs, skipUptime);
    }

    /** Arms the next 30-min retry of stage A, or logs that the week is dropped when the window is over. */
    static void armRetry(Context c, String skip, long scheduledMs, boolean skipUptime) {
        ZonedDateTime now = ZonedDateTime.now();
        ZonedDateTime scheduled = Instant.ofEpochMilli(scheduledMs).atZone(now.getZone());
        ZonedDateTime retry = RebootPlan.retry(scheduled, now);
        if (retry == null) {
            SessionLog.i("maintenance reboot skipped (" + skip + "): next try next week");
            return;
        }
        armStageA(c, RC_RETRY, scheduledMs, retry.toInstant().toEpochMilli(), skipUptime);
        SessionLog.i("maintenance reboot skipped (" + skip + "): retry at " + retry);
    }

    /** Alarm-clock alarms start an activity that turns the screen on and keeps the TV awake. */
    private static void armStageB(Context c, long triggerMs, boolean skipUptime) {
        Intent i = new Intent(c, RebootActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_SCHEDULED, triggerMs)
                .putExtra(EXTRA_SKIP_UPTIME, skipUptime);
        PendingIntent run = PendingIntent.getActivity(c, RC_STAGE_B, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long at = System.currentTimeMillis() + STAGE_B_DELAY_MS;
        try {
            c.getSystemService(AlarmManager.class).setAlarmClock(new AlarmManager.AlarmClockInfo(at, showIntent(c)), run);
            SessionLog.i("maintenance reboot stage B armed");
        } catch (RuntimeException e) {
            SessionLog.w("maintenance stage B alarm not set", e);
        }
    }

    /** Clears the pending flag and says whether this boot follows a maintenance reboot. */
    static boolean consumePending(Context c) {
        Prefs prefs = new Prefs(c);
        long at = prefs.rebootPendingAt();
        if (at == 0) return false;
        long markElapsed = prefs.rebootPendingElapsed();
        prefs.setRebootPending(0, 0);
        boolean fresh = RebootPlan.pendingValid(at, System.currentTimeMillis(), markElapsed, SystemClock.elapsedRealtime());
        SessionLog.i(fresh ? "boot after maintenance reboot" : "stale maintenance reboot flag ignored");
        return fresh;
    }
}
