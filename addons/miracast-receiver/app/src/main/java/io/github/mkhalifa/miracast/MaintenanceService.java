package io.github.mkhalifa.miracast;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.concurrent.atomic.AtomicBoolean;

/** Stage C: after a maintenance reboot, taps "Allow" on the log-access dialog and puts the TV back to sleep. */
public final class MaintenanceService extends Service {
    private static final String CHANNEL = "maintenance";
    private static final int NOTIFICATION_ID = 2;
    private static final String DUMP = "/data/local/tmp/maint_ui.xml";
    private static final long START_DELAY_MS = 45_000;
    private static final long SHIZUKU_WAIT_MS = 60_000;
    private static final long BIND_WAIT_MS = 15_000;
    private static final long TOTAL_MS = 180_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean finished = new AtomicBoolean();
    private volatile ShellClient shell;
    private volatile Thread worker;

    static void start(Context c) {
        try {
            c.startForegroundService(new Intent(c, MaintenanceService.class));
        } catch (RuntimeException e) {
            SessionLog.w("cannot start MaintenanceService", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (worker != null) return START_NOT_STICKY;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.maintenance_channel_name),
                NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_cast)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notif_maintenance))
                .setOngoing(true)
                .build();
        try {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } catch (RuntimeException e) {
            SessionLog.w("startForeground failed (maintenance)", e);
        }
        main.postDelayed(() -> finish("timeout"), TOTAL_MS);
        Thread t = new Thread(this::run, "maintenance-boot");
        worker = t;
        t.start();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void run() {
        Prefs prefs = new Prefs(this);
        ShellClient sc = new ShellClient(this);
        shell = sc;
        try {
            Thread.sleep(START_DELAY_MS);
            if (prefs.shizukuAuth().isEmpty()) {
                SessionLog.i("post-reboot cleanup skipped: Shizuku token missing");
                return;
            }
            CastSwitch.sendShizuku(this, "START", prefs.shizukuAuth());
            if (!ShellClient.awaitShizuku(SHIZUKU_WAIT_MS)) {
                SessionLog.i("post-reboot cleanup skipped: Shizuku not ready");
                return;
            }
            if (!sc.bind(BIND_WAIT_MS)) {
                SessionLog.i("post-reboot cleanup skipped: shell runner not connected");
                return;
            }
            int[] xy = RebootPlan.allowButtonCenter(sc.run("uiautomator dump " + DUMP + " && cat " + DUMP));
            if (xy == null) {
                SessionLog.i("post-reboot: log-access dialog not found");
            } else {
                SessionLog.i("post-reboot: tapping allow at " + xy[0] + "," + xy[1]);
                sc.run("input tap " + xy[0] + " " + xy[1]);
            }
            Thread.sleep(2_000);
            if (getSystemService(PowerManager.class).isInteractive()) sc.run("input keyevent KEYCODE_SLEEP");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            finish("done");
        }
    }

    /** Runs once, from the worker or the timeout: releases the runner, stops Shizuku, stops the service. */
    private void finish(String why) {
        if (!finished.compareAndSet(false, true)) return;
        SessionLog.i("post-reboot cleanup finished: " + why);
        ShellClient sc = shell;
        if (sc != null) sc.unbind();
        Prefs prefs = new Prefs(this);
        if (!prefs.enabled() && !prefs.shizukuAuth().isEmpty()) {
            CastSwitch.sendShizuku(this, "STOP", prefs.shizukuAuth());
        }
        Thread t = worker;
        if (t != null && t != Thread.currentThread()) t.interrupt();
        main.post(() -> {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        });
    }
}
