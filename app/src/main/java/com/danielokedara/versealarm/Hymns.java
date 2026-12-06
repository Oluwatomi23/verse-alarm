package com.danielokedara.versealarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Morning hymns. Recordings live in the repository's hymns/ folder (prepared by GitHub) and are listed in
 * hymns/hymns.json. Each morning a random one plays; none repeats until all have been played.
 * The next hymn is downloaded in advance so it plays even without internet.
 */
public final class Hymns {
    private Hymns() {}

    private static final String TAG = "VerseAlarm";
    private static final String NEXT = "hymn_next";
    private static final String PLAYED = "hymn_played";
    private static final long REFRESH_MS = 3 * 60 * 60 * 1000L;

    public static final class Hymn {
        public final String id, title, file;
        public final int seconds;

        public Hymn(String id, String title, String file, int seconds) {
            this.id = id;
            this.title = title;
            this.file = file;
            this.seconds = seconds;
        }
    }

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "hymns");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** All hymns the morning devotion can choose from, depending on the "Play" setting (no network). */
    public static List<Hymn> list(Context ctx) {
        int source = Prefs.hymnSource(ctx); // 0 = all, 1 = only mine, 2 = only the app's
        List<Hymn> out = new ArrayList<>();
        if (source != 1) out.addAll(appHymns(ctx));
        if (source != 2) out.addAll(MyHymns.list(ctx));
        return out;
    }

    /** Hymns from the app's GitHub hymns folder, as listed in the saved hymns.json. */
    public static List<Hymn> appHymns(Context ctx) {
        List<Hymn> out = new ArrayList<>();
        File f = new File(dir(ctx), "hymns.json");
        if (!f.exists()) return out;
        try {
            JSONObject o = new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            JSONArray a = o.optJSONArray("hymns");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                JSONObject h = a.getJSONObject(i);
                out.add(new Hymn(h.getString("id"), h.optString("title", h.getString("id")),
                        h.getString("file"), h.optInt("seconds", 0)));
            }
        } catch (Exception e) {
            Log.w(TAG, "Bad hymns.json", e);
        }
        return out;
    }

    /** Downloads the latest hymn list and the next hymn's recording. Call off the main thread. */
    public static void refresh(Context ctx, boolean force) {
        if (!Library.configured()) return;
        File f = new File(dir(ctx), "hymns.json");
        if (force || !f.exists() || System.currentTimeMillis() - f.lastModified() > REFRESH_MS) {
            try {
                byte[] data = Library.downloadRepo("hymns/hymns.json", 8000, 20000);
                write(f, data);
            } catch (Exception e) {
                Log.w(TAG, "Hymn list not available yet: " + e.getMessage());
            }
        }
        prefetchNext(ctx);
    }

    /** The hymn chosen for the next devotion, or null if there are none. */
    public static synchronized Hymn next(Context ctx) {
        List<Hymn> all = list(ctx);
        if (all.isEmpty()) return null;
        SharedPreferences p = Prefs.get(ctx);
        String id = p.getString(NEXT, null);
        for (Hymn h : all) if (h.id.equals(id)) return h;
        Hymn pick = pickRandom(ctx, all, null);
        p.edit().putString(NEXT, pick.id).apply();
        return pick;
    }

    /** The saved recording for a hymn, or null if it hasn't been downloaded yet. */
    public static File file(Context ctx, Hymn h) {
        if (h == null) return null;
        if (MyHymns.isMine(h)) return MyHymns.file(ctx, h);
        File f = new File(dir(ctx), h.id + ".mp3");
        return f.exists() && f.length() > 1000 ? f : null;
    }

    /** Downloads the next hymn's recording if we don't have it. Call off the main thread. */
    public static void prefetchNext(Context ctx) {
        Hymn h = next(ctx);
        if (h == null || MyHymns.isMine(h) || file(ctx, h) != null) return;
        try {
            byte[] data = Library.downloadRepo("hymns/" + h.file, 10000, 90000);
            write(new File(dir(ctx), h.id + ".mp3"), data);
            cleanUp(ctx, h.id);
        } catch (Exception e) {
            Log.w(TAG, "Couldn't download hymn " + h.title + ": " + e.getMessage());
        }
    }

    /** Call after a hymn has played: remembers it and chooses a different one for next time. */
    public static synchronized void markPlayed(Context ctx, Hymn h) {
        if (h == null) return;
        SharedPreferences p = Prefs.get(ctx);
        Set<String> played = new HashSet<>(Arrays.asList(p.getString(PLAYED, "").split(",")));
        played.remove("");
        played.add(h.id);
        List<Hymn> all = list(ctx);
        Set<String> ids = new HashSet<>();
        for (Hymn x : all) ids.add(x.id);
        played.retainAll(ids);
        if (played.size() >= all.size()) { // everyone has had a turn: start a new round
            played.clear();
            played.add(h.id);
        }
        p.edit().putString(PLAYED, android.text.TextUtils.join(",", played)).apply();
        Hymn nextHymn = all.isEmpty() ? null : pickRandom(ctx, all, h.id);
        if (nextHymn != null) p.edit().putString(NEXT, nextHymn.id).apply();
    }

    private static Hymn pickRandom(Context ctx, List<Hymn> all, String avoid) {
        Set<String> played = new HashSet<>(Arrays.asList(Prefs.get(ctx).getString(PLAYED, "").split(",")));
        List<Hymn> fresh = new ArrayList<>();
        for (Hymn h : all) if (!played.contains(h.id) && !h.id.equals(avoid)) fresh.add(h);
        if (fresh.isEmpty()) for (Hymn h : all) if (!h.id.equals(avoid)) fresh.add(h);
        if (fresh.isEmpty()) fresh.addAll(all);
        return fresh.get(new SecureRandom().nextInt(fresh.size()));
    }

    /** Keeps storage small: deletes saved recordings except the next one and the one just played. */
    private static void cleanUp(Context ctx, String keepId) {
        File[] files = dir(ctx).listFiles();
        if (files == null || files.length < 6) return;
        Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        int mp3s = 0;
        for (File f : files) if (f.getName().endsWith(".mp3")) mp3s++;
        for (File f : files) {
            if (mp3s <= 4) break;
            if (f.getName().endsWith(".mp3") && !f.getName().equals(keepId + ".mp3")) {
                if (f.delete()) mp3s--;
            }
        }
    }

    private static void write(File f, byte[] data) throws java.io.IOException {
        File tmp = File.createTempFile(f.getName(), ".tmp", f.getParentFile());
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
        }
        if (!tmp.renameTo(f)) {
            tmp.delete();
            throw new java.io.IOException("could not save " + f.getName());
        }
    }

    // ------------------------------------------------------------------ Built-in hymn words (public domain)

    /** Used when no recording is available: the voice announces the hymn and reads its first verse. */
    public static final String[][] BUILT_IN = {
            {"Awake, My Soul, and with the Sun",
                    "Awake, my soul, and with the sun thy daily stage of duty run; shake off dull sloth, and joyful rise to pay thy morning sacrifice."},
            {"Amazing Grace",
                    "Amazing grace! How sweet the sound that saved a wretch like me! I once was lost, but now am found; was blind, but now I see."},
            {"Blessed Assurance",
                    "Blessed assurance, Jesus is mine! O what a foretaste of glory divine! Heir of salvation, purchase of God, born of His Spirit, washed in His blood. This is my story, this is my song, praising my Saviour all the day long."},
            {"It Is Well with My Soul",
                    "When peace like a river attendeth my way, when sorrows like sea billows roll; whatever my lot, Thou hast taught me to say, it is well, it is well with my soul."},
            {"Holy, Holy, Holy",
                    "Holy, holy, holy! Lord God Almighty! Early in the morning our song shall rise to Thee. Holy, holy, holy! Merciful and mighty! God in three Persons, blessed Trinity!"},
            {"What a Friend We Have in Jesus",
                    "What a friend we have in Jesus, all our sins and griefs to bear! What a privilege to carry everything to God in prayer!"},
            {"To God Be the Glory",
                    "To God be the glory, great things He hath done; so loved He the world that He gave us His Son, who yielded His life an atonement for sin, and opened the life gate that all may go in."},
            {"Rock of Ages",
                    "Rock of Ages, cleft for me, let me hide myself in Thee; let the water and the blood, from Thy wounded side which flowed, be of sin the double cure; save from wrath and make me pure."},
            {"Come, Thou Fount of Every Blessing",
                    "Come, Thou Fount of every blessing, tune my heart to sing Thy grace; streams of mercy, never ceasing, call for songs of loudest praise."},
            {"Trust and Obey",
                    "When we walk with the Lord in the light of His word, what a glory He sheds on our way! While we do His good will, He abides with us still, and with all who will trust and obey."},
            {"Count Your Blessings",
                    "When upon life's billows you are tempest tossed, when you are discouraged, thinking all is lost, count your many blessings, name them one by one, and it will surprise you what the Lord hath done."},
            {"Abide with Me",
                    "Abide with me; fast falls the eventide; the darkness deepens; Lord, with me abide. When other helpers fail and comforts flee, Help of the helpless, O abide with me."},
    };

    public static String[] randomBuiltIn(Random r) {
        return BUILT_IN[r.nextInt(BUILT_IN.length)];
    }
}
