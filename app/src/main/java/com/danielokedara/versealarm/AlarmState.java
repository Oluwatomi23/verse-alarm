package com.danielokedara.versealarm;

import android.os.Handler;
import android.os.Looper;

/** What the ringing alarm is currently showing, shared between the service and the alarm screen. */
public final class AlarmState {
    private AlarmState() {}

    public interface Listener {
        void onAlarmStateChanged();
    }

    public static volatile boolean ringing;
    /** True when reading on request (Listen/Replay) rather than as a wake-up alarm. */
    public static volatile boolean listenOnly;
    public static volatile String reference;
    public static volatile String versionCode;
    public static volatile String text;
    public static volatile String note;
    public static volatile String partName;
    public static volatile String passage;
    /** Title of the hymn playing now, or null. */
    public static volatile String hymnTitle;
    public static volatile int verseIndex = -1;
    public static volatile String explanation;
    public static volatile String status;

    private static Listener listener;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void reset() {
        ringing = true;
        reference = null;
        versionCode = null;
        text = null;
        note = null;
        partName = null;
        passage = null;
        hymnTitle = null;
        verseIndex = -1;
        explanation = null;
        status = "Preparing today's verse…";
        changed();
    }

    public static void setListener(Listener l) {
        listener = l;
    }

    public static void changed() {
        MAIN.post(() -> {
            Listener l = listener;
            if (l != null) l.onAlarmStateChanged();
        });
    }
}
