package com.danielokedara.versealarm;

import java.util.BitSet;
import java.util.Random;

/** Pure-Java verse picking, kept free of Android classes so it can be unit-tested. */
public final class Picker {
    private Picker() {}

    /**
     * Picks a random verse from {@code pool} that is not in {@code used}.
     * Verses that already have an explanation ready ({@code explained}, may be null) are preferred.
     * Returns -1 if every verse in the pool has been used.
     */
    public static int pick(int[] pool, BitSet used, BitSet explained, Random random) {
        if (pool == null || pool.length == 0) return -1;
        if (explained != null) {
            int n = 0;
            for (int v : pool) if (!used.get(v) && explained.get(v)) n++;
            if (n > 0) {
                int k = random.nextInt(n);
                for (int v : pool) if (!used.get(v) && explained.get(v) && k-- == 0) return v;
            }
        }
        int n = 0;
        for (int v : pool) if (!used.get(v)) n++;
        if (n == 0) return -1;
        int k = random.nextInt(n);
        for (int v : pool) if (!used.get(v) && k-- == 0) return v;
        return -1;
    }

    /** How many verses in the pool have been used. */
    public static int countUsed(int[] pool, BitSet used) {
        if (pool == null) return 0;
        int n = 0;
        for (int v : pool) if (used.get(v)) n++;
        return n;
    }

    /** Plain-English time to finish at one verse a day, e.g. "about 3 years". */
    public static String timeToFinish(int remainingVerses) {
        if (remainingVerses <= 0) return "finished";
        if (remainingVerses == 1) return "1 day left";
        if (remainingVerses < 60) return remainingVerses + " days left";
        if (remainingVerses < 730) return "about " + Math.round(remainingVerses / 30.4) + " months left";
        return "about " + Math.round(remainingVerses / 365.25) + " years left";
    }
}
