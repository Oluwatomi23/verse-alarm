package com.danielokedara.versealarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.BitSet;

/**
 * Picks one verse per calendar day from the part of the Bible the user has chosen.
 * Each user gets their own random order. A verse is never repeated (across all parts)
 * until the whole Bible has been heard. When a part is finished, the next one starts.
 */
public final class VerseOfDay {
    private VerseOfDay() {}

    private static final String USED = "vod_used";     // BitSet of heard verses, Base64
    private static final String CYCLE = "vod_cycle";
    private static final String DAY = "vod_day";
    private static final String INDEX = "vod_index";
    private static final String NOTE = "vod_note";
    private static final String PLAN_NAME = "vod_plan_name";
    private static final String RANG_DAY = "vod_rang_day";

    public static synchronized Bible.Verse today(Context ctx) {
        SharedPreferences p = Prefs.get(ctx);
        String day = LocalDate.now().toString();
        if (!day.equals(p.getString(DAY, null))) pickNew(ctx, p, day);
        return Bible.verse(ctx, p.getInt(INDEX, 0));
    }

    private static void pickNew(Context ctx, SharedPreferences p, String day) {
        SecureRandom random = new SecureRandom();
        BitSet used = used(ctx);
        BitSet explained = Library.explainedVerses(ctx);
        int cycle = p.getInt(CYCLE, 1);
        Plans.Plan plan = Plans.current(ctx);
        String note = null;

        int index = Picker.pick(Plans.pool(ctx, plan), used, explained, random);
        if (index < 0) {
            if (plan.isTheme && !Library.complete(ctx)) {
                note = "You've heard every " + plan.name + " verse ready so far. More are being added, "
                        + "so today's verse is from the whole Bible.";
                plan = Plans.byId(ctx, Plans.WHOLE);
                index = Picker.pick(Plans.pool(ctx, plan), used, explained, random);
            } else {
                Plans.Plan next = Plans.nextWithVersesLeft(ctx, plan, used);
                Plans.setCurrent(ctx, next.id);
                note = "Well done! You've finished " + plan.name + ". Today you start " + next.name + ".";
                plan = next;
                index = Picker.pick(Plans.pool(ctx, next), used, explained, random);
            }
        }
        if (index < 0) { // every verse in the Bible has been heard
            used.clear();
            cycle++;
            note = "Amazing! You've heard every verse in the Bible. Starting a fresh journey today.";
            index = Picker.pick(Plans.pool(ctx, plan), used, explained, random);
            if (index < 0) index = Picker.pick(Plans.pool(ctx, Plans.byId(ctx, Plans.WHOLE)), used, explained, random);
        }
        used.set(index);
        p.edit()
                .putString(USED, Base64.encodeToString(used.toByteArray(), Base64.NO_WRAP))
                .putInt(CYCLE, cycle)
                .putString(DAY, day)
                .putInt(INDEX, index)
                .putString(NOTE, note)
                .putString(PLAN_NAME, plan.name)
                .commit();
    }

    /** All verses heard so far in this cycle. */
    public static BitSet used(Context ctx) {
        String s = Prefs.get(ctx).getString(USED, null);
        if (s == null || s.isEmpty()) return new BitSet(31102);
        return BitSet.valueOf(Base64.decode(s, Base64.NO_WRAP));
    }

    /** A message for today, e.g. "You've finished the Gospels…", or null. */
    public static String todayNote(Context ctx) {
        SharedPreferences p = Prefs.get(ctx);
        if (!LocalDate.now().toString().equals(p.getString(DAY, null))) return null;
        return p.getString(NOTE, null);
    }

    /** Name of the part today's verse came from. */
    public static String todayPlanName(Context ctx) {
        return Prefs.get(ctx).getString(PLAN_NAME, null);
    }

    public static int heardTotal(Context ctx) { return used(ctx).cardinality(); }

    public static int cycle(Context ctx) { return Prefs.get(ctx).getInt(CYCLE, 1); }

    public static String today() { return LocalDate.now().toString(); }

    /**
     * Called when the user switches to a different part: today's verse is picked again from the new part,
     * unless the alarm has already read today's verse (then the new part starts tomorrow).
     * Returns true if today's verse will change.
     */
    public static synchronized boolean repickToday(Context ctx) {
        SharedPreferences p = Prefs.get(ctx);
        if (!pickedToday(ctx)) return true;
        if (LocalDate.now().toString().equals(p.getString(RANG_DAY, null))) return false;
        BitSet used = used(ctx);
        used.clear(p.getInt(INDEX, 0));
        p.edit()
                .putString(USED, Base64.encodeToString(used.toByteArray(), Base64.NO_WRAP))
                .remove(DAY)
                .commit();
        return true;
    }

    /** Remember that the alarm has read today's verse. */
    public static void markRang(Context ctx) {
        Prefs.get(ctx).edit().putString(RANG_DAY, LocalDate.now().toString()).apply();
    }

    /** True if today's verse has already been chosen. */
    public static boolean pickedToday(Context ctx) {
        return LocalDate.now().toString().equals(Prefs.get(ctx).getString(DAY, null));
    }
}
