package io.github.mkhalifa.miracast;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Stage C: after a maintenance reboot, taps "Allow" on the log-access dialog and puts the TV back to sleep. */
public final class MaintenanceService extends Service {
    private static final String CHANNEL = "maintenance";
    private static final int NOTIFICATION_ID = 2;
    private static final String DUMP = "/data/local/tmp/maint_ui.xml";
    private static final long START_DELAY_MS = 45_000;
    private static final long SHIZUKU_TOTAL_MS = 120_000;
    private static final long SHIZUKU_FIRST_MS = 60_000;
    private static final String LAUNCHER_PACKAGE = "com.gathin.tvhome";
    private static final long BIND_WAIT_MS = 15_000;
    private static final int BIND_ATTEMPTS = 2;
    private static final long TOTAL_MS = START_DELAY_MS + SHIZUKU_TOTAL_MS + BIND_ATTEMPTS * BIND_WAIT_MS + 45_000;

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
            Map<String, String> homes = homeApps();
            if (!startShizuku(prefs)) {
                SessionLog.i("post-reboot cleanup failed: Shizuku not ready, screen may stay on");
                return;
            }
            if (!bindRunner(sc)) {
                SessionLog.i("post-reboot cleanup failed: shell runner not connected, screen may stay on");
                return;
            }
            if (finished.get()) return;
            int[] xy = RebootPlan.allowButtonCenter(sc.run("uiautomator dump " + DUMP + " && cat " + DUMP), new ArrayList<>(homes.values()));
            if (finished.get()) return;
            if (xy == null) {
                homeCheck(sc, new ArrayList<>(homes.keySet()));
                return;
            }
            SessionLog.i("post-reboot: tapping allow at " + xy[0] + "," + xy[1]);
            sc.run("input tap " + xy[0] + " " + xy[1]);
            Thread.sleep(2_000);
            if (!finished.get() && getSystemService(PowerManager.class).isInteractive()) sc.run("input keyevent KEYCODE_SLEEP");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            finish("done");
        }
    }

    /** Package to application label of the default Home app (not the system chooser) and the cleanyourtv launcher, when installed. */
    private Map<String, String> homeApps() {
        PackageManager pm = getPackageManager();
        Map<String, String> apps = new LinkedHashMap<>();
        ResolveInfo ri = pm.resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        if (ri != null && ri.activityInfo != null && !"android".equals(ri.activityInfo.packageName)) {
            addApp(pm, apps, ri.activityInfo.packageName);
        }
        addApp(pm, apps, LAUNCHER_PACKAGE);
        return apps;
    }

    private static void addApp(PackageManager pm, Map<String, String> apps, String pkg) {
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            apps.put(pkg, String.valueOf(ai.loadLabel(pm)));
        } catch (PackageManager.NameNotFoundException e) {
            SessionLog.i("post-reboot: " + pkg + " not installed");
        }
    }

    /** No dialog to tap: sleeps the TV only when Home is in front, so nobody's app is interrupted. */
    private void homeCheck(ShellClient sc, List<String> homePackages) {
        if (homePackages.isEmpty()) {
            SessionLog.i("post-reboot: no dialog, home app unknown, TV left as is");
            return;
        }
        String out = sc.run("dumpsys activity activities | grep -m1 mResumedActivity");
        if (finished.get()) return;
        if (RebootPlan.homeInFront(out, homePackages) && getSystemService(PowerManager.class).isInteractive()) {
            sc.run("input keyevent KEYCODE_SLEEP");
            SessionLog.i("post-reboot: no dialog, Home in front, TV put to sleep");
            return;
        }
        String shown = out == null ? "" : out.trim();
        SessionLog.i("post-reboot: no dialog, " + shown.substring(0, Math.min(120, shown.length())) + ", TV left as is");
    }

    private boolean startShizuku(Prefs prefs) throws InterruptedException {
        long end = SystemClock.elapsedRealtime() + SHIZUKU_TOTAL_MS;
        CastSwitch.sendShizuku(this, "START", prefs.shizukuAuth());
        if (ShellClient.awaitShizuku(Math.min(SHIZUKU_FIRST_MS, SHIZUKU_TOTAL_MS))) return true;
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        long left = end - SystemClock.elapsedRealtime();
        if (left <= 0) return false;
        SessionLog.i("post-reboot: Shizuku not ready, resending START once");
        CastSwitch.sendShizuku(this, "START", prefs.shizukuAuth());
        if (ShellClient.awaitShizuku(Math.min(left, end - SystemClock.elapsedRealtime()))) return true;
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        return false;
    }

    private boolean bindRunner(ShellClient sc) {
        for (int i = 1; i <= BIND_ATTEMPTS; i++) {
            if (sc.bind(BIND_WAIT_MS)) return true;
            if (Thread.currentThread().isInterrupted()) return false;
            if (i < BIND_ATTEMPTS) SessionLog.i("post-reboot: shell runner not connected, retrying bind");
        }
        return false;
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
