package io.github.mkhalifa.miracast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires when the idle auto-off alarm goes off. */
public final class IdleReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        CastSwitch.off(c, "idle timeout", false);
    }
}
