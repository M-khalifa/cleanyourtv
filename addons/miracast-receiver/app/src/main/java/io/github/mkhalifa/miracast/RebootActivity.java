package io.github.mkhalifa.miracast;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.WindowManager;

/** Stage B: black screen that wakes the TV, then reboots it through the Shizuku shell runner. */
public final class RebootActivity extends Activity {
    private static final long MAX_SKEW_MS = 10 * 60_000L;
    private static final long SHIZUKU_WAIT_MS = 60_000;
    private static final long BIND_WAIT_MS = 15_000;
    private static final long REBOOT_GRACE_MS = 60_000;
    private static final long SLEEP_WAIT_MS = 20_000;
    private static final int SLEEP_ATTEMPTS = 2;
    private static final String TV_IN_USE = "TV in use";
    private static final String CAST_ON = "cast is on";

    private volatile boolean userActive;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        long scheduled = getIntent().getLongExtra(Maintenance.EXTRA_SCHEDULED, 0);
        String why = refusal(new Prefs(this), scheduled);
        if (why != null) {
            SessionLog.i("maintenance reboot refused: " + why);
            Maintenance.armRetry(this, why, scheduled, getIntent().getBooleanExtra(Maintenance.EXTRA_SKIP_UPTIME, false));
            finish();
            return;
        }
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setBackgroundColor(Color.BLACK);
        new Thread(() -> {
            try {
                work();
            } finally {
                runOnUiThread(this::finish);
            }
        }, "maintenance-reboot").start();
    }

    @Override
    public void onUserInteraction() {
        userActive = true;
    }

    @Override
    protected void onUserLeaveHint() {
        userActive = true;
    }

    private String refusal(Prefs prefs, long scheduled) {
        if (Math.abs(System.currentTimeMillis() - scheduled) > MAX_SKEW_MS) return "not within 10 min of scheduled time";
        if (prefs.enabled()) return CAST_ON;
        if (getSystemService(PowerManager.class).isInteractive()) return TV_IN_USE;
        return null;
    }

    /** Reason a person or cast now needs the TV, or null. */
    private String inUse(Prefs prefs) {
        if (userActive) return TV_IN_USE;
        return prefs.enabled() ? CAST_ON : null;
    }

    private void work() {
        Prefs prefs = new Prefs(this);
        ShellClient shell = new ShellClient(this);
        CastSwitch.sendShizuku(this, "START", prefs.shizukuAuth());
        if (!ShellClient.awaitShizuku(SHIZUKU_WAIT_MS)) {
            abort(prefs, shell, "Shizuku not ready");
            return;
        }
        if (!shell.bind(BIND_WAIT_MS)) {
            abort(prefs, shell, "shell runner not connected");
            return;
        }
        String busy = inUse(prefs);
        if (busy != null) {
            abort(prefs, shell, busy);
            return;
        }
        prefs.setRebootPending(System.currentTimeMillis(), SystemClock.elapsedRealtime());
        SessionLog.i("maintenance reboot: svc power reboot");
        String out = shell.run("svc power reboot");
        if (ShellClient.exitedOk(out)) {
            SessionLog.i("maintenance reboot requested");
            return;
        }
        if (out == null) sleep(REBOOT_GRACE_MS);
        abort(prefs, shell, "reboot command failed: " + out);
    }

    private void abort(Prefs prefs, ShellClient shell, String reason) {
        prefs.setRebootPending(0, 0);
        SessionLog.i("maintenance reboot aborted: " + reason);
        if (userActive || prefs.enabled()) release(prefs, shell);
        else putToSleep(prefs, shell);
    }

    /** Stage B turned the screen on: sleeps it again through the runner, then stops Shizuku unless cast is on. */
    private void putToSleep(Prefs prefs, ShellClient shell) {
        String auth = prefs.shizukuAuth();
        if (auth.isEmpty()) {
            SessionLog.i("maintenance: cannot sleep the TV without a Shizuku token");
            return;
        }
        for (int i = 1; i <= SLEEP_ATTEMPTS && !shell.isBound(); i++) {
            CastSwitch.sendShizuku(this, "START", auth);
            if (ShellClient.awaitShizuku(SLEEP_WAIT_MS) && shell.bind(BIND_WAIT_MS)) break;
            SessionLog.i("maintenance: runner unavailable (attempt " + i + ")");
        }
        if (shell.isBound()) shell.run("input keyevent KEYCODE_SLEEP");
        else SessionLog.i("maintenance: runner unavailable, TV left awake");
        release(prefs, shell);
    }

    private void release(Prefs prefs, ShellClient shell) {
        shell.unbind();
        String auth = prefs.shizukuAuth();
        if (!auth.isEmpty() && !prefs.enabled()) CastSwitch.sendShizuku(this, "STOP", auth);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
