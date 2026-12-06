package com.danielokedara.versealarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import java.time.ZonedDateTime;

/** Schedules the daily alarm (and snoozes) with Android's AlarmManager. */
public final class AlarmScheduler {
    private AlarmScheduler() {}

    public static final String ACTION_FIRE = "com.danielokedara.versealarm.FIRE";
    public static final String ACTION_SNOOZE_FIRE = "com.danielokedara.versealarm.SNOOZE_FIRE";
    private static final int RC_DAILY = 100;
    private static final int RC_SHOW = 101;
    private static final int RC_SNOOZE = 102;

    /** Schedules the next daily alarm, or cancels it if the alarm is switched off. */
    public static void scheduleNext(Context ctx) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        PendingIntent op = broadcast(ctx, ACTION_FIRE, RC_DAILY);
        if (!Prefs.enabled(ctx)) {
            am.cancel(op);
            return;
        }
        set(ctx, am, nextTrigger(Prefs.hour(ctx), Prefs.minute(ctx), Prefs.days(ctx)), op);
    }

    public static void snooze(Context ctx, int minutes) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        long at = System.currentTimeMillis() + minutes * 60_000L;
        Prefs.get(ctx).edit().putLong(Prefs.SNOOZE_UNTIL, at).apply();
        set(ctx, am, at, broadcast(ctx, ACTION_SNOOZE_FIRE, RC_SNOOZE));
    }

    public static void cancelSnooze(Context ctx) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        am.cancel(broadcast(ctx, ACTION_SNOOZE_FIRE, RC_SNOOZE));
        Prefs.get(ctx).edit().remove(Prefs.SNOOZE_UNTIL).apply();
    }

    /** Next time the alarm will ring, in millis, or -1 if it's off. */
    public static long nextTriggerMillis(Context ctx) {
        if (!Prefs.enabled(ctx)) return -1;
        return nextTrigger(Prefs.hour(ctx), Prefs.minute(ctx), Prefs.days(ctx));
    }

    /** Next time at hour:minute on one of the chosen weekdays (bit 0 = Monday … bit 6 = Sunday). */
    static long nextTrigger(int hour, int minute, int dayMask) {
        if ((dayMask & 0x7F) == 0) dayMask = 0x7F;
        // +30 s so an alarm that has just fired never reschedules itself for the same minute.
        ZonedDateTime now = ZonedDateTime.now().plusSeconds(30);
        ZonedDateTime t = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0);
        for (int i = 0; i < 8; i++) {
            int bit = 1 << (t.getDayOfWeek().getValue() - 1);
            if (t.isAfter(now) && (dayMask & bit) != 0) break;
            t = t.plusDays(1).withHour(hour).withMinute(minute);
        }
        return t.toInstant().toEpochMilli();
    }

    public static boolean canScheduleExact(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return true;
        return ctx.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private static void set(Context ctx, AlarmManager am, long at, PendingIntent op) {
        try {
            if (canScheduleExact(ctx)) {
                Intent show = new Intent(ctx, MainActivity.class);
                PendingIntent showPi = PendingIntent.getActivity(ctx, RC_SHOW, show,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, showPi), op);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op);
            }
        } catch (SecurityException e) {
            Log.w("VerseAlarm", "Exact alarm not allowed, using inexact", e);
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op);
        }
    }

    private static PendingIntent broadcast(Context ctx, String action, int requestCode) {
        Intent i = new Intent(ctx, AlarmReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(ctx, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
