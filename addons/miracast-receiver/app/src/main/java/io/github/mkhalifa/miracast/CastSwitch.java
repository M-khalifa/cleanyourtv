package io.github.mkhalifa.miracast;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** On/off for casting: the receiver service plus the Shizuku server it depends on. */
public final class CastSwitch {
    private static final Uri STATE_URI = Uri.parse("content://io.github.mkhalifa.miracast.state");
    private static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";

    private CastSwitch() {
    }

    public static void on(Context c) {
        Context app = c.getApplicationContext();
        Prefs prefs = new Prefs(app);
        prefs.setEnabled(true);
        String auth = prefs.shizukuAuth();
        if (auth.isEmpty()) {
            SessionLog.i("Shizuku token missing: cannot start Shizuku");
            Toast.makeText(app, "Shizuku token missing: run the one-time adb setup", Toast.LENGTH_LONG).show();
        } else {
            sendShizuku(app, "START", auth);
        }
        SessionService.listen(app);
        HelperClient.get(app).bindIfAllowed();
        notifyState(app);
        SessionLog.i("cast on");
        Toast.makeText(app, "Cast on: press Win+K on the laptop", Toast.LENGTH_LONG).show();
    }

    /** Stops the helper before Shizuku, otherwise the shell-user helper outlives the server. */
    public static void off(Context c, String reason, boolean toast) {
        Context app = c.getApplicationContext();
        Prefs prefs = new Prefs(app);
        prefs.setEnabled(false);
        HelperClient.get(app).stopHelper();
        SessionService.disable(app);
        String auth = prefs.shizukuAuth();
        if (!auth.isEmpty()) sendShizuku(app, "STOP", auth);
        notifyState(app);
        SessionLog.i("cast off: " + reason);
        if (toast) Toast.makeText(app, "Cast off", Toast.LENGTH_SHORT).show();
    }

    static void sendShizuku(Context c, String verb, String auth) {
        Intent i = new Intent(SHIZUKU_PKG + "." + verb)
                .setPackage(SHIZUKU_PKG)
                .putExtra("auth", auth)
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        try {
            c.sendBroadcast(i);
            SessionLog.i("Shizuku " + verb + " sent");
        } catch (RuntimeException e) {
            SessionLog.w("Shizuku " + verb + " broadcast failed", e);
        }
    }

    /** Boot: cast always starts off, whatever the flag said before the reboot. */
    static void reset(Context c) {
        Context app = c.getApplicationContext();
        new Prefs(app).setEnabled(false);
        notifyState(app);
    }

    private static void notifyState(Context c) {
        c.getContentResolver().notifyChange(STATE_URI, null);
    }
}
