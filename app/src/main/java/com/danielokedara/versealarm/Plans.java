package com.danielokedara.versealarm;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The parts of the Bible a user can choose to work through: sections (from plans.json) and themes. */
public final class Plans {
    private Plans() {}

    public static final String WHOLE = "whole";
    private static final String CURRENT = "plan_current";

    public static final class Plan {
        public final String id;
        public final String name;
        public final String desc;
        public final boolean isTheme;
        final List<String> books;

        Plan(String id, String name, String desc, boolean isTheme, List<String> books) {
            this.id = id;
            this.name = name;
            this.desc = desc;
            this.isTheme = isTheme;
            this.books = books;
        }
    }

    private static List<Plan> sections;
    private static List<Plan> themes;
    private static final Map<String, int[]> sectionPools = new HashMap<>();

    private static synchronized void load(Context ctx) {
        if (sections != null) return;
        sections = new ArrayList<>();
        themes = new ArrayList<>();
        try (InputStream in = ctx.getAssets().open("plans.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            JSONObject json = new JSONObject(out.toString("UTF-8"));
            JSONArray s = json.getJSONArray("sections");
            for (int i = 0; i < s.length(); i++) {
                JSONObject o = s.getJSONObject(i);
                JSONArray b = o.getJSONArray("books");
                List<String> books = new ArrayList<>();
                for (int j = 0; j < b.length(); j++) books.add(b.getString(j));
                sections.add(new Plan(o.getString("id"), o.getString("name"), o.getString("desc"), false, books));
            }
            JSONArray t = json.getJSONArray("themes");
            for (int i = 0; i < t.length(); i++) {
                JSONObject o = t.getJSONObject(i);
                themes.add(new Plan(o.getString("id"), o.getString("name"), o.getString("desc"), true, null));
            }
        } catch (Exception e) {
            throw new RuntimeException("Could not read plans.json", e);
        }
    }

    public static List<Plan> sections(Context ctx) {
        load(ctx);
        return sections;
    }

    public static List<Plan> themes(Context ctx) {
        load(ctx);
        return themes;
    }

    /** Sections first, then themes. */
    public static List<Plan> all(Context ctx) {
        List<Plan> all = new ArrayList<>(sections(ctx));
        all.addAll(themes(ctx));
        return all;
    }

    public static Plan byId(Context ctx, String id) {
        for (Plan p : all(ctx)) if (p.id.equals(id)) return p;
        return sections(ctx).get(0);
    }

    public static Plan current(Context ctx) {
        return byId(ctx, Prefs.get(ctx).getString(CURRENT, WHOLE));
    }

    public static void setCurrent(Context ctx, String id) {
        Prefs.get(ctx).edit().putString(CURRENT, id).apply();
    }

    /** Verse indexes in this plan. Themes come from the downloaded library and grow over time. */
    public static int[] pool(Context ctx, Plan p) {
        if (p.isTheme) return Library.themePool(ctx, p.id);
        synchronized (sectionPools) {
            int[] cached = sectionPools.get(p.id);
            if (cached != null) return cached;
            List<Bible.Book> books = Bible.books(ctx);
            List<int[]> ranges = new ArrayList<>();
            int total = 0;
            for (int i = 0; i < books.size(); i++) {
                Bible.Book b = books.get(i);
                if (includes(p.books, b.usfm, i)) {
                    ranges.add(new int[]{b.startIndex, b.totalVerses});
                    total += b.totalVerses;
                }
            }
            int[] pool = new int[total];
            int k = 0;
            for (int[] r : ranges) for (int j = 0; j < r[1]; j++) pool[k++] = r[0] + j;
            sectionPools.put(p.id, pool);
            return pool;
        }
    }

    private static boolean includes(List<String> books, String usfm, int bookNumber) {
        for (String b : books) {
            if (b.equals("*") || b.equals(usfm)) return true;
            if (b.equals("OT") && bookNumber < 39) return true;
            if (b.equals("NT") && bookNumber >= 39) return true;
        }
        return false;
    }

    /** The next plan (after {@code finished}) that still has verses left, for when a part is completed. */
    public static Plan nextWithVersesLeft(Context ctx, Plan finished, java.util.BitSet used) {
        List<Plan> list = finished.isTheme ? themes(ctx) : sections(ctx);
        int start = list.indexOf(finished);
        for (int step = 1; step <= list.size(); step++) {
            Plan p = list.get((start + step) % list.size());
            if (p.id.equals(finished.id)) continue;
            int[] pool = pool(ctx, p);
            if (pool.length > Picker.countUsed(pool, used)) return p;
        }
        return byId(ctx, WHOLE);
    }
}
