package com.danielokedara.versealarm;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Pure-Java maths for the reading plan, kept free of Android classes so it can be unit-tested. */
public final class PlanMath {
    private PlanMath() {}

    public static final int TOTAL_VERSES = 31102;

    /** Verses per day needed to read the whole Bible in the given number of years. */
    public static double versesPerDay(int years) {
        return TOTAL_VERSES / (365.0 * Math.max(1, years));
    }

    /**
     * Today's portion: whole chapters, starting at the first unread chapter of {@code order},
     * adding more unread chapters while that keeps the total closer to {@code target} verses.
     * Returns chapter ordinals in reading order; empty if every chapter has been read.
     */
    public static int[] portion(int[] order, int[] chapterVerses, BitSet readChapters, double target) {
        List<Integer> out = new ArrayList<>();
        int total = 0;
        for (int c : order) {
            if (readChapters.get(c)) continue;
            int n = chapterVerses[c];
            if (out.isEmpty()) {
                out.add(c);
                total = n;
                continue;
            }
            if (Math.abs(total + n - target) <= Math.abs(total - target)) {
                out.add(c);
                total += n;
            } else {
                break;
            }
        }
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    public static int unreadVerses(int[] order, int[] chapterVerses, BitSet readChapters) {
        int n = 0;
        for (int c : order) if (!readChapters.get(c)) n += chapterVerses[c];
        return n;
    }

    public static int totalVerses(int[] order, int[] chapterVerses) {
        int n = 0;
        for (int c : order) n += chapterVerses[c];
        return n;
    }

    /** Days left at the plan's pace, at least 1 if anything is unread. */
    public static int daysLeft(int unreadVerses, double perDay) {
        if (unreadVerses <= 0) return 0;
        return (int) Math.max(1, Math.round(unreadVerses / perDay));
    }

    /** Plain-English duration, e.g. "about 8 months". */
    public static String duration(int days) {
        if (days <= 0) return "finished";
        if (days == 1) return "1 day";
        if (days < 60) return days + " days";
        if (days < 700) return "about " + Math.round(days / 30.4) + " months";
        double years = days / 365.25;
        return years < 2.25 ? "about 2 years" : "about " + Math.round(years) + " years";
    }

    /** Streak after being active today, given the last active day (epoch days) and current streak. */
    public static int nextStreak(long lastActiveDay, int streak, long today) {
        if (lastActiveDay == today) return Math.max(1, streak);
        if (lastActiveDay == today - 1) return streak + 1;
        return 1;
    }

    /** Streak to display: it lapses if the user missed yesterday. */
    public static int shownStreak(long lastActiveDay, int streak, long today) {
        return (lastActiveDay == today || lastActiveDay == today - 1) ? streak : 0;
    }
}
