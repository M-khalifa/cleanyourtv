package io.github.mkhalifa.miracast;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.SystemClock;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.github.mkhalifa.miracast.helper.IShellRunner;
import io.github.mkhalifa.miracast.helper.ShellRunnerService;
import rikka.shizuku.Shizuku;

/** Blocking client for the Shizuku shell runner; call from a background thread only. */
final class ShellClient {
    private final Shizuku.UserServiceArgs args;
    private final CountDownLatch connected = new CountDownLatch(1);
    private volatile IShellRunner runner;
    private boolean bound;

    ShellClient(Context c) {
        args = new Shizuku.UserServiceArgs(new ComponentName(c.getPackageName(), ShellRunnerService.class.getName()))
                .daemon(false)
                .processNameSuffix("maint")
                .tag("miracast-maint")
                .debuggable(BuildConfig.DEBUG)
                .version(ShellRunnerService.VERSION);
    }

    /** Waits until Shizuku runs and has granted us. */
    static boolean awaitShizuku(long timeoutMs) {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (true) {
            if (HelperClient.shizukuGranted()) return true;
            if (SystemClock.elapsedRealtime() >= end) return false;
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    boolean bind(long timeoutMs) {
        try {
            Shizuku.bindUserService(args, conn);
            bound = true;
            return connected.await(timeoutMs, TimeUnit.MILLISECONDS) && runner != null;
        } catch (RuntimeException e) {
            SessionLog.w("shell runner bind failed", e);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    boolean isBound() {
        return runner != null;
    }

    /** Command output ending in {@code exit=N}, or null when the runner is gone. */
    String run(String command) {
        IShellRunner r = runner;
        if (r == null) return null;
        try {
            return r.run(command);
        } catch (RemoteException e) {
            SessionLog.w("shell run failed: " + command, e);
            return null;
        }
    }

    static boolean exitedOk(String out) {
        return out != null && (out.equals("exit=0") || out.endsWith("\nexit=0"));
    }

    void unbind() {
        if (!bound) return;
        bound = false;
        runner = null;
        try {
            if (HelperClient.shizukuRunning()) Shizuku.unbindUserService(args, conn, true);
        } catch (RuntimeException e) {
            SessionLog.w("shell runner unbind failed", e);
        }
    }

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (binder == null || !binder.pingBinder()) return;
            runner = IShellRunner.Stub.asInterface(binder);
            SessionLog.i("shell runner connected");
            connected.countDown();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            runner = null;
        }
    };
}
