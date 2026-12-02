package io.github.mkhalifa.miracast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** One-time setup: adb shell am broadcast -n io.github.mkhalifa.miracast/.AuthReceiver -a io.github.mkhalifa.miracast.SET_SHIZUKU_AUTH --es auth TOKEN */
public final class AuthReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String auth = i.getStringExtra("auth");
        if (auth == null || auth.isEmpty()) {
            SessionLog.i("Shizuku token not stored: empty");
            return;
        }
        new Prefs(c).setShizukuAuth(auth);
        SessionLog.i("Shizuku token stored");
    }
}
