package io.github.mkhalifa.miracast;

import android.app.Activity;
import android.os.Bundle;

/** Launcher entry point: extra "on" true/false switches casting, absent toggles. Does its work and finishes. */
public final class CastSwitchActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean now = new Prefs(this).enabled();
        boolean want = getIntent().hasExtra("on") ? getIntent().getBooleanExtra("on", !now) : !now;
        SessionLog.i("switch request: " + (want ? "on" : "off"));
        if (want) CastSwitch.on(this);
        else CastSwitch.off(this, "button", true);
        finish();
    }
}
