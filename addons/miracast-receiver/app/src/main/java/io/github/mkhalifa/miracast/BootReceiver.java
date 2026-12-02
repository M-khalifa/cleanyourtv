package io.github.mkhalifa.miracast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Boot: cast off, weekly reboot armed, post-reboot cleanup. Update: re-arms and restarts the listener when cast is on. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        SessionLog.i("broadcast " + i.getAction());
        Maintenance.armWeekly(c);
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) {
            CastSwitch.reset(c);
            if (Maintenance.consumePending(c)) MaintenanceService.start(c);
            return;
        }
        if (!new Prefs(c).enabled()) return;
        SessionService.listen(c);
        HelperClient.get(c).bindIfAllowed();
    }
}
