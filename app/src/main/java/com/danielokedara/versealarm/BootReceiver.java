package com.danielokedara.versealarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarms are wiped when the phone restarts or the time changes, so put the alarm back. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        AlarmScheduler.scheduleNext(ctx);
        long snoozeUntil = Prefs.get(ctx).getLong(Prefs.SNOOZE_UNTIL, 0);
        if (snoozeUntil > System.currentTimeMillis()) {
            int minutes = (int) Math.max(1, (snoozeUntil - System.currentTimeMillis()) / 60_000L);
            AlarmScheduler.snooze(ctx, minutes);
        }
    }
}
