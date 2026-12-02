package io.github.mkhalifa.miracast.helper;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** Shizuku UserService that runs one shell command at a time; starts no helper or Wi-Fi Direct code. */
public final class ShellRunnerService extends IShellRunner.Stub {
    public static final int VERSION = 1;
    private static final long TIMEOUT_SECONDS = 30;

    public ShellRunnerService() {
        HelperLog.i("ShellRunnerService created by Shizuku");
    }

    public ShellRunnerService(Context context) {
        this();
    }

    @Override
    public void destroy() {
        HelperLog.i("shell runner destroy requested");
        new Thread(() -> {
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                HelperLog.w("destroy wait interrupted", e);
            }
            System.exit(0);
        }).start();
    }

    /** Output (stdout and stderr) of {@code sh -c command}, then a last line {@code exit=N} or {@code exit=timeout}. */
    @Override
    public String run(String command) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        String exit;
        try {
            Process p = new ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start();
            Thread reader = new Thread(() -> drain(p.getInputStream(), out));
            reader.start();
            boolean done = p.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!done) p.destroyForcibly();
            reader.join(2000);
            exit = done ? String.valueOf(p.exitValue()) : "timeout";
        } catch (IOException | InterruptedException e) {
            HelperLog.w("run failed: " + command, e);
            exit = "error";
        }
        String text;
        synchronized (out) {
            text = new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
        return text + (text.isEmpty() || text.endsWith("\n") ? "" : "\n") + "exit=" + exit;
    }

    private static void drain(InputStream in, ByteArrayOutputStream out) {
        byte[] buf = new byte[4096];
        try {
            int n;
            while ((n = in.read(buf)) > 0) {
                synchronized (out) {
                    out.write(buf, 0, n);
                }
            }
        } catch (IOException e) {
            HelperLog.w("output read failed", e);
        }
    }
}
