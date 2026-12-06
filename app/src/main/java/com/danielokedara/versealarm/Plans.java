package com.danielokedara.versealarm;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The parts of the Bible a user can choose: sections (read passage by passage, in order)
 * and themes (one verse a day). Defined in assets/plans.json.
 */
public final class Plans {
    private Plans() {}

    public static final String WHOLE = "whole";
    private static final String CURRENT = "plan_current";

    public static final class Plan {
        public final String id;
        public final String name;
        public final String desc;
        public final String emoji;
        public final boolean isTheme;
        final List<String> books;

        Plan(String id, String name, String desc, String emoji, boolean isTheme, List<String> books) {
            this.id = id;
            this.name = name;
            this.desc = desc;
            this.emoji = emoji;
            this.isTheme = isTheme;
            this.books = books;
        }
    }

    private static List<Plan> sections;
    private static List<Plan> themes;
    private static final Map<String, int[]> chapterOrders = new HashMap<>();

    private static synchronized void load(Context ctx) {
        if (sections != null) return;
        List<Plan> s = new ArrayList<>();
        List<Plan> t = new ArrayList<>();
        try (InputStream in = ctx.getAssets().open("plans.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            JSONObject json = new JSONObject(out.toString("UTF-8"));
            JSONArray a = json.getJSONArray("sections");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                JSONArray b = o.getJSONArray("books");
                List<String> books = new ArrayList<>();
                for (int j = 0; j < b.length(); j++) books.add(b.getString(j));
                s.add(new Plan(o.getString("id"), o.getString("name"), o.getString("desc"),
                        o.optString("emoji", "📖"), false, books));
            }
            JSONArray th = json.getJSONArray("themes");
            for (int i = 0; i < th.length(); i++) {
                JSONObject o = th.getJSONObject(i);
                t.add(new Plan(o.getString("id"), o.getString("name"), o.getString("desc"),
                        o.optString("emoji", "✨"), true, null));
            }
        } catch (Exception e) {
            throw new RuntimeException("Could not read plans.json", e);
        }
        sections = s;
        themes = t;
    }

    public static List<Plan> sections(Context ctx) {
        load(ctx);
        return sections;
    }

    public static List<Plan> themes(Context ctx) {
        load(ctx);
        return themes;
    }

    public static Plan byId(Context ctx, String id) {
        for (Plan p : sections(ctx)) if (p.id.equals(id)) return p;
        for (Plan p : themes(ctx)) if (p.id.equals(id)) return p;
        return sections(ctx).get(0);
    }

    public static Plan current(Context ctx) {
        return byId(ctx, Prefs.get(ctx).getString(CURRENT, WHOLE));
    }

    public static void setCurrent(Context ctx, String id) {
        Prefs.get(ctx).edit().putString(CURRENT, id).apply();
    }

    /** Chapter ordinals of a section, in reading order. */
    public static int[] chapters(Context ctx, Plan p) {
        if (p.isTheme) return new int[0];
        synchronized (chapterOrders) {
            int[] cached = chapterOrders.get(p.id);
            if (cached != null) return cached;
            List<Bible.Book> books = Bible.books(ctx);
            List<Integer> list = new ArrayList<>();
            int ordinal = 0;
            for (int i = 0; i < books.size(); i++) {
                Bible.Book b = books.get(i);
                boolean in = includes(p.books, b.usfm, i);
                for (int c = 0; c < b.verseCounts.length; c++) {
                    if (in) list.add(ordinal);
                    ordinal++;
                }
            }
            int[] a = new int[list.size()];
            for (int i = 0; i < a.length; i++) a[i] = list.get(i);
            chapterOrders.put(p.id, a);
            return a;
        }
    }

    /** Verse indexes for a theme (grows as the explanation library is built). */
    public static int[] themeVerses(Context ctx, Plan p) {
        return p.isTheme ? Library.themePool(ctx, p.id) : new int[0];
    }

    private static boolean includes(List<String> books, String usfm, int bookNumber) {
        for (String b : books) {
            if (b.equals("*") || b.equals(usfm)) return true;
            if (b.equals("OT") && bookNumber < 39) return true;
            if (b.equals("NT") && bookNumber >= 39) return true;
        }
        return false;
    }

    /** 0..1 progress through a plan. */
    public static double progress(Context ctx, Plan p, BitSet readChapters, BitSet heardVerses) {
        if (p.isTheme) {
            int[] pool = themeVerses(ctx, p);
            return pool.length == 0 ? 0 : Picker.countUsed(pool, heardVerses) / (double) pool.length;
        }
        int[] order = chapters(ctx, p);
        int[] cv = Bible.chapterVerseCounts(ctx);
        int total = PlanMath.totalVerses(order, cv);
        return total == 0 ? 0 : 1.0 - PlanMath.unreadVerses(order, cv, readChapters) / (double) total;
    }

    public static boolean finished(Context ctx, Plan p, BitSet readChapters, BitSet heardVerses) {
        if (p.isTheme) {
            int[] pool = themeVerses(ctx, p);
            return pool.length > 0 && Library.complete(ctx) && Picker.countUsed(pool, heardVerses) >= pool.length;
        }
        return PlanMath.unreadVerses(chapters(ctx, p), Bible.chapterVerseCounts(ctx), readChapters) == 0;
    }

    /** The next plan of the same kind with something left, for when a part is completed. */
    public static Plan next(Context ctx, Plan done, BitSet readChapters, BitSet heardVerses) {
        List<Plan> list = done.isTheme ? themes(ctx) : sections(ctx);
        int start = list.indexOf(done);
        for (int step = 1; step < list.size(); step++) {
            Plan p = list.get((start + step) % list.size());
            if (p.isTheme && themeVerses(ctx, p).length == 0) continue;
            if (!finished(ctx, p, readChapters, heardVerses)) return p;
        }
        return byId(ctx, WHOLE);
    }
}
