package com.danielokedara.versealarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Random;

/**
 * Today's reading.
 * Sections: a passage of whole chapters, sized so the whole Bible takes the chosen number of years
 * (2 by default, about 43 verses a day), read in order. A key verse from it is read at the alarm.
 * Themes: one verse a day from the theme.
 * Nothing repeats until the whole Bible is done; then a fresh cycle starts.
 */
public final class Reading {
    private Reading() {}

    private static final String READ_CHAPTERS = "rd_read_chapters";
    private static final String HEARD_VERSES = "rd_heard_verses";
    private static final String CYCLE = "rd_cycle";
    private static final String DAY = "rd_day";
    private static final String PLAN = "rd_plan";
    private static final String CHAPTERS = "rd_chapters";
    private static final String KEY = "rd_key";
    private static final String NOTE = "rd_note";
    private static final String RANG_DAY = "rd_rang_day";
    private static final String LAST_ACTIVE = "rd_last_active";
    private static final String STREAK = "rd_streak";
    private static final String BEST = "rd_best";

    public static final class Today {
        public final Plans.Plan plan;
        public final int[] chapters;   // empty for themes
        public final Bible.Verse key;
        public final String note;

        Today(Plans.Plan plan, int[] chapters, Bible.Verse key, String note) {
            this.plan = plan;
            this.chapters = chapters;
            this.key = key;
            this.note = note;
        }

        public boolean isPassage() { return chapters.length > 0; }
    }

    public static synchronized Today today(Context ctx) {
        SharedPreferences p = Prefs.get(ctx);
        if (!LocalDate.now().toString().equals(p.getString(DAY, null))) pickNew(ctx, p);
        Plans.Plan plan = Plans.byId(ctx, p.getString(PLAN, Plans.WHOLE));
        int[] chapters = parseInts(p.getString(CHAPTERS, ""));
        Bible.Verse key = Bible.verse(ctx, p.getInt(KEY, 0));
        return new Today(plan, chapters, key, p.getString(NOTE, null));
    }

    private static void pickNew(Context ctx, SharedPreferences p) {
        Random random = new SecureRandom();
        BitSet read = readChapters(ctx);
        BitSet heard = heardVerses(ctx);
        int cycle = p.getInt(CYCLE, 1);
        Plans.Plan plan = Plans.current(ctx);
        String note = null;

        if (Plans.finished(ctx, plan, read, heard)) {
            Plans.Plan next = Plans.next(ctx, plan, read, heard);
            note = "Well done! You've finished " + plan.name + ". Today you start " + next.name + ".";
            plan = next;
            Plans.setCurrent(ctx, plan.id);
            if (Plans.finished(ctx, plan, read, heard)) { // the whole Bible is done
                read.clear();
                heard.clear();
                cycle++;
                note = "Amazing! You've read the whole Bible. A fresh journey starts today.";
            }
        }

        int[] chapters = new int[0];
        int key;
        if (plan.isTheme) {
            key = Picker.pick(Plans.themeVerses(ctx, plan), heard, Library.explainedVerses(ctx), random);
            if (key < 0) { // theme still growing and everything ready so far has been heard
                note = "You've heard every " + plan.name + " verse ready so far. More are being added, "
                        + "so today's verse is from the whole Bible.";
                key = Picker.pick(allVerses(ctx), heard, Library.explainedVerses(ctx), random);
            }
            if (key < 0) key = random.nextInt(PlanMath.TOTAL_VERSES);
            heard.set(key);
        } else {
            double perDay = PlanMath.versesPerDay(Prefs.paceYears(ctx));
            chapters = PlanMath.portion(Plans.chapters(ctx, plan), Bible.chapterVerseCounts(ctx), read, perDay);
            if (chapters.length == 0) { // shouldn't happen, but never leave the day empty
                read.clear();
                chapters = PlanMath.portion(Plans.chapters(ctx, plan), Bible.chapterVerseCounts(ctx), read, perDay);
            }
            for (int c : chapters) read.set(c);
            key = keyVerse(ctx, chapters, random);
        }

        p.edit()
                .putString(READ_CHAPTERS, encode(read))
                .putString(HEARD_VERSES, encode(heard))
                .putInt(CYCLE, cycle)
                .putString(DAY, LocalDate.now().toString())
                .putString(PLAN, plan.id)
                .putString(CHAPTERS, joinInts(chapters))
                .putInt(KEY, key)
                .putString(NOTE, note)
                .commit();
    }

    /** A verse from the passage to read aloud: one tagged with a theme and explained if possible. */
    private static int keyVerse(Context ctx, int[] chapters, Random random) {
        BitSet themed = Library.themedVerses(ctx);
        BitSet explained = Library.explainedVerses(ctx);
        List<Integer> best = new ArrayList<>(), good = new ArrayList<>(), any = new ArrayList<>();
        int[] cv = Bible.chapterVerseCounts(ctx);
        for (int c : chapters) {
            int start = Bible.chapterFirstVerse(ctx, c);
            for (int v = start; v < start + cv[c]; v++) {
                boolean ex = explained != null && explained.get(v);
                boolean th = themed != null && themed.get(v);
                if (ex && th) best.add(v);
                else if (ex) good.add(v);
                any.add(v);
            }
        }
        List<Integer> from = !best.isEmpty() ? best : !good.isEmpty() ? good : any;
        return from.get(random.nextInt(from.size()));
    }

    private static int[] allVerses(Context ctx) {
        int[] a = new int[PlanMath.TOTAL_VERSES];
        for (int i = 0; i < a.length; i++) a[i] = i;
        return a;
    }

    /**
     * When the user switches parts, today's reading is picked again from the new part,
     * unless the alarm has already rung today. Returns true if today's reading changes.
     */
    public static synchronized boolean repickToday(Context ctx) {
        SharedPreferences p = Prefs.get(ctx);
        String today = LocalDate.now().toString();
        if (!today.equals(p.getString(DAY, null))) return true;
        if (today.equals(p.getString(RANG_DAY, null))) return false;
        BitSet read = readChapters(ctx);
        for (int c : parseInts(p.getString(CHAPTERS, ""))) read.clear(c);
        BitSet heard = heardVerses(ctx);
        if (Plans.byId(ctx, p.getString(PLAN, Plans.WHOLE)).isTheme) heard.clear(p.getInt(KEY, 0));
        p.edit().putString(READ_CHAPTERS, encode(read)).putString(HEARD_VERSES, encode(heard)).remove(DAY).commit();
        return true;
    }

    public static void markRang(Context ctx) {
        Prefs.get(ctx).edit().putString(RANG_DAY, LocalDate.now().toString()).apply();
        markActive(ctx);
    }

    // ------------------------------------------------------------------ Streak

    public static synchronized void markActive(Context ctx) {
        SharedPreferences p = Prefs.get(ctx);
        long today = LocalDate.now().toEpochDay();
        long last = p.getLong(LAST_ACTIVE, Long.MIN_VALUE / 2);
        int streak = PlanMath.nextStreak(last, p.getInt(STREAK, 0), today);
        p.edit().putLong(LAST_ACTIVE, today).putInt(STREAK, streak)
                .putInt(BEST, Math.max(streak, p.getInt(BEST, 0))).apply();
    }

    public static int streak(Context ctx) {
        SharedPreferences p = Prefs.get(ctx);
        return PlanMath.shownStreak(p.getLong(LAST_ACTIVE, Long.MIN_VALUE / 2), p.getInt(STREAK, 0),
                LocalDate.now().toEpochDay());
    }

    public static int bestStreak(Context ctx) { return Prefs.get(ctx).getInt(BEST, 0); }

    public static int cycle(Context ctx) { return Prefs.get(ctx).getInt(CYCLE, 1); }

    /** Clears all reading progress (keeps settings). */
    public static synchronized void resetProgress(Context ctx) {
        Prefs.get(ctx).edit().remove(READ_CHAPTERS).remove(HEARD_VERSES).remove(CYCLE).remove(DAY)
                .remove(PLAN).remove(CHAPTERS).remove(KEY).remove(NOTE).remove(RANG_DAY)
                .remove(LAST_ACTIVE).remove(STREAK).commit();
    }

    // ------------------------------------------------------------------ Progress data

    public static BitSet readChapters(Context ctx) { return decode(Prefs.get(ctx).getString(READ_CHAPTERS, null)); }

    public static BitSet heardVerses(Context ctx) { return decode(Prefs.get(ctx).getString(HEARD_VERSES, null)); }

    /** Verses read so far across the whole Bible (chapters read plus theme verses outside them). */
    public static int versesRead(Context ctx) {
        BitSet read = readChapters(ctx);
        int[] cv = Bible.chapterVerseCounts(ctx);
        int n = 0;
        for (int c = read.nextSetBit(0); c >= 0 && c < cv.length; c = read.nextSetBit(c + 1)) n += cv[c];
        return n;
    }

    // ------------------------------------------------------------------ Text helpers

    /** e.g. "John 3–4", "Psalm 119", "Genesis 50 – Exodus 2". */
    public static String passageTitle(Context ctx, int[] chapters) {
        if (chapters.length == 0) return "";
        Bible.Book b1 = Bible.bookOfChapter(ctx, chapters[0]);
        Bible.Book b2 = Bible.bookOfChapter(ctx, chapters[chapters.length - 1]);
        int c1 = Bible.chapterNumber(ctx, chapters[0]);
        int c2 = Bible.chapterNumber(ctx, chapters[chapters.length - 1]);
        String n1 = displayName(b1, chapters.length == 1);
        if (chapters.length == 1) return n1 + " " + c1;
        if (b1 == b2) return n1 + " " + c1 + "–" + c2;
        return n1 + " " + c1 + " – " + b2.name + " " + c2;
    }

    /** e.g. "John chapters 3 and 4". */
    public static String spokenPassage(Context ctx, int[] chapters) {
        if (chapters.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        Bible.Book current = null;
        List<Integer> nums = new ArrayList<>();
        List<String> parts = new ArrayList<>();
        for (int c : chapters) {
            Bible.Book b = Bible.bookOfChapter(ctx, c);
            if (current != null && b != current) {
                parts.add(spokenBook(current, nums));
                nums.clear();
            }
            current = b;
            nums.add(Bible.chapterNumber(ctx, c));
        }
        parts.add(spokenBook(current, nums));
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(i == parts.size() - 1 ? ", and " : ", ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    private static String spokenBook(Bible.Book b, List<Integer> nums) {
        String name = Bible.spokenBookName(b.name);
        if (nums.size() == 1) return name + " chapter " + nums.get(0);
        StringBuilder sb = new StringBuilder(name).append(" chapters ");
        for (int i = 0; i < nums.size(); i++) {
            if (i > 0) sb.append(i == nums.size() - 1 ? " and " : ", ");
            sb.append(nums.get(i));
        }
        return sb.toString();
    }

    private static String displayName(Bible.Book b, boolean single) {
        return (single && b.name.equals("Psalms")) ? "Psalm" : b.name;
    }

    public static int passageVerses(Context ctx, int[] chapters) {
        int[] cv = Bible.chapterVerseCounts(ctx);
        int n = 0;
        for (int c : chapters) n += cv[c];
        return n;
    }

    // ------------------------------------------------------------------ Encoding

    private static String encode(BitSet b) {
        return Base64.encodeToString(b.toByteArray(), Base64.NO_WRAP);
    }

    private static BitSet decode(String s) {
        if (s == null || s.isEmpty()) return new BitSet();
        return BitSet.valueOf(Base64.decode(s, Base64.NO_WRAP));
    }

    private static String joinInts(int[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(a[i]);
        }
        return sb.toString();
    }

    private static int[] parseInts(String s) {
        if (s == null || s.trim().isEmpty()) return new int[0];
        String[] parts = s.split(",");
        int[] a = new int[parts.length];
        for (int i = 0; i < parts.length; i++) a[i] = Integer.parseInt(parts[i].trim());
        return a;
    }
}
