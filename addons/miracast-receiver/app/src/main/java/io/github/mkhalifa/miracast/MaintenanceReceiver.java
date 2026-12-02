package io.github.mkhalifa.miracast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Stage A alarm target for the weekly maintenance reboot. */
public final class MaintenanceReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!Maintenance.ACTION_STAGE_A.equals(i.getAction())) return;
        long now = System.currentTimeMillis();
        long scheduled = i.getLongExtra(Maintenance.EXTRA_SCHEDULED, now);
        long trigger = i.getLongExtra(Maintenance.EXTRA_TRIGGER, scheduled);
        SessionLog.i("maintenance reboot stage A");
        Maintenance.onStageA(c, scheduled, trigger, i.getBooleanExtra(Maintenance.EXTRA_SKIP_UPTIME, false));
    }
}
