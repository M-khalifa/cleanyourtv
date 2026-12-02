package io.github.mkhalifa.miracast;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.WindowManager;

/** Stage B: black screen that wakes the TV, then reboots it through the Shizuku shell runner. */
public final class RebootActivity extends Activity {
    private static final long MAX_SKEW_MS = 10 * 60_000L;
    private static final long SHIZUKU_WAIT_MS = 60_000;
    private static final long BIND_WAIT_MS = 15_000;
    private static final long REBOOT_GRACE_MS = 60_000;
    private static final long SLEEP_WAIT_MS = 20_000;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setBackgroundColor(Color.BLACK);
        long scheduled = getIntent().getLongExtra(Maintenance.EXTRA_SCHEDULED, 0);
        new Thread(() -> {
            try {
                work(scheduled);
            } finally {
                runOnUiThread(this::finish);
            }
        }, "maintenance-reboot").start();
    }

    private String refusal(Prefs prefs, long scheduled) {
        if (Math.abs(System.currentTimeMillis() - scheduled) > MAX_SKEW_MS) return "not within 10 min of scheduled time";
        if (prefs.enabled()) return "cast is on";
        return null;
    }

    private void work(long scheduled) {
        Prefs prefs = new Prefs(this);
        ShellClient shell = new ShellClient(this);
        String why = refusal(prefs, scheduled);
        if (why != null) {
            SessionLog.i("maintenance reboot refused: " + why);
            putToSleep(prefs, shell);
            return;
        }
        prefs.setRebootPendingAt(System.currentTimeMillis());
        CastSwitch.sendShizuku(this, "START", prefs.shizukuAuth());
        if (!ShellClient.awaitShizuku(SHIZUKU_WAIT_MS)) {
            abort(prefs, shell, "Shizuku not ready");
            return;
        }
        if (!shell.bind(BIND_WAIT_MS)) {
            abort(prefs, shell, "shell runner not connected");
            return;
        }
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
        prefs.setRebootPendingAt(0);
        SessionLog.i("maintenance reboot aborted: " + reason);
        putToSleep(prefs, shell);
    }

    /** Stage B turned the screen on: sleeps it again through the runner, then stops Shizuku unless cast is on. */
    private void putToSleep(Prefs prefs, ShellClient shell) {
        String auth = prefs.shizukuAuth();
        if (auth.isEmpty()) {
            SessionLog.i("maintenance: cannot sleep the TV without a Shizuku token");
            return;
        }
        if (!shell.isBound()) {
            CastSwitch.sendShizuku(this, "START", auth);
            if (!ShellClient.awaitShizuku(SLEEP_WAIT_MS) || !shell.bind(BIND_WAIT_MS)) {
                SessionLog.i("maintenance: runner unavailable, TV left awake");
            }
        }
        if (shell.isBound()) shell.run("input keyevent KEYCODE_SLEEP");
        shell.unbind();
        if (!prefs.enabled()) CastSwitch.sendShizuku(this, "STOP", auth);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
