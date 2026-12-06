package com.danielokedara.versealarm;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** All saved settings live here. */
public final class Prefs {
    private Prefs() {}

    public static final String ENABLED = "enabled";
    public static final String HOUR = "hour";
    public static final String MINUTE = "minute";
    public static final String DAYS = "days";                 // bitmask, bit 0 = Monday … bit 6 = Sunday
    public static final String VERSION = "version";           // version read by the alarm
    public static final String EXPLAIN = "explain";           // alarm reads explanation + prayer
    public static final String RATE = "speech_rate";
    public static final String VOICE = "voice_name";
    public static final String SNOOZE_MIN = "snooze_minutes";
    public static final String ROUNDS = "rounds";
    public static final String VIBRATE = "vibrate";
    public static final String GENTLE = "gentle_wake";
    public static final String FULL_PASSAGE = "full_passage";  // alarm reads the whole day's passage
    public static final String PACE_YEARS = "pace_years";
    public static final String NAME = "user_name";
    public static final String TEXT_SIZE = "text_size";
    public static final String READER_VERSIONS = "reader_versions";
    public static final String READER_EXPLAIN = "reader_show_explanations"; // off by default
    public static final String READER_CHAPTER = "reader_chapter";
    public static final String SAVED = "saved_verses";
    public static final String SNOOZE_UNTIL = "snooze_until";
    public static final String HYMN_MODE = "hymn_mode";        // 0 = full, 1 = first 2 minutes, 3 = first minute, 2 = no hymn
    public static final String PRAYER = "prayer";              // include the prayer section
    public static final String VOICE_STYLE = "voice_style";    // index into Devotion.STYLE_NAMES
    public static final String HYMN_SOURCE = "hymn_source";    // 0 = all hymns, 1 = only mine, 2 = only the app's
    public static final String ENGINE = "tts_engine";          // voice app package, "" = phone default, "builtin" = Verse Alarm voices
    public static final String BUILTIN_VOICE = "builtin_voice"; // id from BuiltInVoices

    public static SharedPreferences get(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("verse_alarm", Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) { return get(c).getBoolean(ENABLED, false); }
    public static int hour(Context c) { return get(c).getInt(HOUR, 6); }
    public static int minute(Context c) { return get(c).getInt(MINUTE, 0); }
    public static int days(Context c) {
        int d = get(c).getInt(DAYS, 0x7F);
        return d == 0 ? 0x7F : d;
    }
    public static String version(Context c) {
        String v = get(c).getString(VERSION, "KJV");
        return Versions.available(c).contains(v) ? v : "KJV";
    }
    public static boolean explain(Context c) { return get(c).getBoolean(EXPLAIN, true); }
    /** Speech rate in percent, 100 = normal. */
    public static int rate(Context c) { return get(c).getInt(RATE, 90); }
    public static String voice(Context c) { return get(c).getString(VOICE, ""); }
    public static int snoozeMinutes(Context c) { return get(c).getInt(SNOOZE_MIN, 10); }
    public static int rounds(Context c) { return Math.max(1, Math.min(3, get(c).getInt(ROUNDS, 3))); }
    public static boolean vibrate(Context c) { return get(c).getBoolean(VIBRATE, true); }
    public static boolean gentle(Context c) { return get(c).getBoolean(GENTLE, true); }
    public static boolean fullPassage(Context c) { return get(c).getBoolean(FULL_PASSAGE, false); }
    public static int paceYears(Context c) { return Math.max(1, Math.min(3, get(c).getInt(PACE_YEARS, 2))); }
    public static String name(Context c) { return get(c).getString(NAME, "").trim(); }
    public static int textSize(Context c) { return get(c).getInt(TEXT_SIZE, 18); }
    public static int hymnMode(Context c) { return get(c).getInt(HYMN_MODE, 0); }
    public static boolean prayer(Context c) { return get(c).getBoolean(PRAYER, true); }
    public static int voiceStyle(Context c) { return get(c).getInt(VOICE_STYLE, 0); }
    public static int hymnSource(Context c) { return get(c).getInt(HYMN_SOURCE, 0); }
    public static String engine(Context c) { return get(c).getString(ENGINE, ""); }
    public static String builtInVoice(Context c) { return get(c).getString(BUILTIN_VOICE, ""); }
    public static boolean readerExplain(Context c) { return get(c).getBoolean(READER_EXPLAIN, false); }

    /** Versions shown side by side in the Bible reader (at least one). */
    public static List<String> readerVersions(Context c) {
        List<String> out = new ArrayList<>();
        List<String> available = Versions.available(c);
        for (String v : get(c).getString(READER_VERSIONS, "KJV").split(",")) {
            if (available.contains(v.trim()) && !out.contains(v.trim())) out.add(v.trim());
        }
        if (out.isEmpty()) out.add("KJV");
        return out;
    }

    public static void setReaderVersions(Context c, List<String> versions) {
        get(c).edit().putString(READER_VERSIONS, android.text.TextUtils.join(",", versions)).apply();
    }

    /** Saved (bookmarked) verse indexes, most recent first. */
    public static List<Integer> saved(Context c) {
        List<Integer> out = new ArrayList<>();
        for (String s : get(c).getString(SAVED, "").split(",")) {
            try {
                if (!s.trim().isEmpty()) out.add(Integer.parseInt(s.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public static boolean isSaved(Context c, int verse) { return saved(c).contains(verse); }

    public static void toggleSaved(Context c, int verse) {
        Set<Integer> set = new LinkedHashSet<>();
        boolean was = saved(c).contains(verse);
        if (!was) set.add(verse);
        for (int v : saved(c)) if (v != verse) set.add(v);
        get(c).edit().putString(SAVED, android.text.TextUtils.join(",", set)).apply();
    }
}
