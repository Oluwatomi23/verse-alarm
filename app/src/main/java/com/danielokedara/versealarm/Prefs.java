package com.danielokedara.versealarm;

import android.content.Context;
import android.content.SharedPreferences;

/** All saved settings live here. */
public final class Prefs {
    private Prefs() {}

    public static final String ENABLED = "enabled";
    public static final String HOUR = "hour";
    public static final String MINUTE = "minute";
    public static final String VERSION = "version";
    public static final String EXPLAIN = "explain";
    public static final String RATE = "speech_rate";
    public static final String SNOOZE_UNTIL = "snooze_until";

    public static SharedPreferences get(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("verse_alarm", Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) { return get(c).getBoolean(ENABLED, false); }
    public static int hour(Context c) { return get(c).getInt(HOUR, 6); }
    public static int minute(Context c) { return get(c).getInt(MINUTE, 0); }
    public static String version(Context c) {
        String v = get(c).getString(VERSION, "KJV");
        return Versions.available().contains(v) ? v : "KJV";
    }
    public static boolean explain(Context c) { return get(c).getBoolean(EXPLAIN, true); }
    /** Speech rate in percent, 100 = normal. */
    public static int rate(Context c) { return get(c).getInt(RATE, 90); }
}
