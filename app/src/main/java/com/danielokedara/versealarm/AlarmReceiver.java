package com.danielokedara.versealarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Called by AlarmManager when it's time to ring. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent.getAction();
        if (AlarmScheduler.ACTION_FIRE.equals(action)) {
            AlarmScheduler.scheduleNext(ctx); // line up tomorrow's alarm straight away
        } else if (AlarmScheduler.ACTION_SNOOZE_FIRE.equals(action)) {
            Prefs.get(ctx).edit().remove(Prefs.SNOOZE_UNTIL).apply();
        } else {
            return;
        }
        Intent s = new Intent(ctx, AlarmService.class).setAction(AlarmService.ACTION_START);
        try {
            ctx.startForegroundService(s);
        } catch (Exception e) {
            android.util.Log.w("VerseAlarm", "Android refused to start the alarm service", e);
        }
    }
}
