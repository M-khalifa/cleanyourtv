package io.github.mkhalifa.miracast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Test hook: adb shell am broadcast -n io.github.mkhalifa.miracast/.TestRebootReceiver -a io.github.mkhalifa.miracast.TEST_REBOOT --ei in_seconds 30 */
public final class TestRebootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Maintenance.armTest(c, Math.max(1, i.getIntExtra("in_seconds", 30)));
    }
}
