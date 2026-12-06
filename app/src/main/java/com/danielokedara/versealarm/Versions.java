package com.danielokedara.versealarm;

import java.util.ArrayList;
import java.util.List;

/** The Bible versions the user can choose from. */
public final class Versions {
    private Versions() {}

    public static final String[] CODES = {"KJV", "WEB", "NIV", "NLT", "MSG", "ESV", "NKJV", "AMP"};

    private static final String[] NAMES = {
            "King James Version",
            "World English Bible",
            "New International Version",
            "New Living Translation",
            "The Message",
            "English Standard Version",
            "New King James Version",
            "Amplified Bible",
    };

    /** YouVersion version IDs, used when the app can't look them up from the API. */
    private static final int[] DEFAULT_YV_IDS = {1, 0, 111, 116, 97, 59, 114, 1588};

    public static int indexOf(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return i;
        return 0;
    }

    public static String name(String code) { return NAMES[indexOf(code)]; }

    public static boolean needsYouVersion(String code) {
        return !code.equals("KJV") && !code.equals("WEB");
    }

    /** Versions offered in this build. NIV, NLT etc. appear only when the app was built with a YouVersion key. */
    public static List<String> available() {
        List<String> out = new ArrayList<>();
        for (String c : CODES) {
            if (!needsYouVersion(c) || !BuildConfig.YV_KEY.isEmpty()) out.add(c);
        }
        return out;
    }

    /** Text for the version picker, e.g. "WEB – World English Bible (modern English, needs internet)". */
    public static String label(String code) {
        String note = code.equals("KJV") ? "works offline" : code.equals("WEB") ? "modern English, needs internet" : "needs internet";
        return code + " – " + name(code) + " (" + note + ")";
    }

    public static int defaultYouVersionId(String code) { return DEFAULT_YV_IDS[indexOf(code)]; }
}
