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
    public static volatile String reference;
    public static volatile String versionCode;
    public static volatile String text;
    public static volatile String note;
    public static volatile String partName;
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
