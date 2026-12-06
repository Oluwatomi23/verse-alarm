package com.danielokedara.versealarm;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.BitSet;

/**
 * The explanation library: written in advance by Gemini on GitHub (see tools/build_library.py)
 * and downloaded from the public repository. No API keys are needed in the app.
 */
public final class Library {
    private Library() {}

    private static final String TAG = "VerseAlarm";
    private static final long REFRESH_MS = 6 * 60 * 60 * 1000L;

    private static long parsedAt = -1;
    private static BitSet explained;
    private static boolean complete;
    private static int versesDone;
    private static JSONObject themes;

    public static boolean configured() {
        return !BuildConfig.LIBRARY_REPO.isEmpty();
    }

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "library");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    // ------------------------------------------------------------------ Status & themes

    /** Downloads the latest status.json and themes.json if ours are older than 6 hours. Call off the main thread. */
    public static void refresh(Context ctx, boolean force) {
        refresh(ctx, force, 8000, 20000);
    }

    /** Short timeouts, for use while the alarm is ringing. */
    public static void refreshQuick(Context ctx) {
        refresh(ctx, false, 3000, 5000);
    }

    private static final Object FILE_LOCK = new Object();

    private static void refresh(Context ctx, boolean force, int connectMs, int readMs) {
        if (!configured()) return;
        File status = new File(dir(ctx), "status.json");
        if (!force && status.exists() && System.currentTimeMillis() - status.lastModified() < REFRESH_MS) return;
        try {
            byte[] s = download("status.json", connectMs, readMs);
            byte[] t = download("themes.json", connectMs, readMs);
            synchronized (FILE_LOCK) {
                write(new File(dir(ctx), "themes.json"), t);
                write(status, s);
            }
            synchronized (Library.class) {
                parsedAt = -1;
            }
        } catch (Exception e) {
            Log.w(TAG, "Library refresh failed", e);
        }
    }

    private static synchronized void parse(Context ctx) {
        File status = new File(dir(ctx), "status.json");
        long mod = status.exists() ? status.lastModified() : 0;
        if (mod == parsedAt) return;
        parsedAt = mod;
        explained = null;
        complete = false;
        versesDone = 0;
        themes = null;
        if (!status.exists()) return;
        try {
            JSONObject s = new JSONObject(readFile(status));
            versesDone = s.optInt("verses_done", 0);
            complete = versesDone >= s.optInt("verses_total", 31102);
            BitSet bits = new BitSet(Bible.total(ctx));
            JSONArray chapters = s.optJSONArray("chapters");
            if (chapters != null) {
                for (int i = 0; i < chapters.length(); i++) {
                    String[] parts = chapters.getString(i).split("\\.");
                    int start = Bible.chapterStart(ctx, parts[0], Integer.parseInt(parts[1]));
                    int count = Bible.chapterLength(ctx, parts[0], Integer.parseInt(parts[1]));
                    if (start >= 0) bits.set(start, start + count);
                }
            }
            explained = bits;
            File t = new File(dir(ctx), "themes.json");
            if (t.exists()) themes = new JSONObject(readFile(t));
        } catch (Exception e) {
            Log.w(TAG, "Could not read library status", e);
        }
    }

    /** Verses whose explanation is ready, or null if we don't know yet. */
    public static synchronized BitSet explainedVerses(Context ctx) {
        parse(ctx);
        return explained;
    }

    public static synchronized boolean complete(Context ctx) {
        parse(ctx);
        return complete;
    }

    public static synchronized int versesDone(Context ctx) {
        parse(ctx);
        return versesDone;
    }

    public static synchronized int[] themePool(Context ctx, String id) {
        parse(ctx);
        if (themes == null) return new int[0];
        JSONArray a = themes.optJSONArray(id);
        if (a == null) return new int[0];
        int[] out = new int[a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.optInt(i);
        return out;
    }

    // ------------------------------------------------------------------ Explanations

    /**
     * Returns the explanation as four labelled lines (Context/Meaning/Impact today/Prayer),
     * or null if it isn't written yet or can't be downloaded. Call off the main thread.
     */
    public static String explanation(Context ctx, Bible.Verse v) {
        if (!configured()) return null;
        File f = new File(dir(ctx), v.book.usfm + "_" + v.chapter + ".json");
        String key = String.valueOf(v.verse);
        try {
            JSONObject chapter = f.exists() ? new JSONObject(readFile(f)) : null;
            boolean stale = !f.exists() || System.currentTimeMillis() - f.lastModified() > REFRESH_MS;
            if ((chapter == null || !chapter.has(key)) && stale) {
                byte[] data = download("explanations/" + v.book.usfm + "/" + v.chapter + ".json", 6000, 12000);
                synchronized (FILE_LOCK) {
                    write(f, data);
                }
                chapter = new JSONObject(new String(data, StandardCharsets.UTF_8));
            }
            if (chapter == null) return null;
            JSONObject e = chapter.optJSONObject(key);
            if (e == null) return null;
            return "Context: " + e.optString("c") + "\n"
                    + "Meaning: " + e.optString("m") + "\n"
                    + "Impact today: " + e.optString("i") + "\n"
                    + "Prayer: " + e.optString("p");
        } catch (Exception ex) {
            Log.w(TAG, "No explanation for " + v.reference() + ": " + ex.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------ Files & HTTP

    /** Tries raw.githubusercontent.com first (fresh), then the jsDelivr CDN. */
    private static byte[] download(String path, int connectMs, int readMs) throws IOException {
        String repo = BuildConfig.LIBRARY_REPO;
        String[] urls = {
                "https://raw.githubusercontent.com/" + repo + "/main/library/" + path,
                "https://cdn.jsdelivr.net/gh/" + repo + "@main/library/" + path,
        };
        IOException last = null;
        for (String u : urls) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(connectMs);
                c.setReadTimeout(readMs);
                c.setRequestProperty("User-Agent", "VerseAlarm/1.0 (Android)");
                int code = c.getResponseCode();
                if (code == 404) throw new IOException("not written yet");
                if (code >= 400) throw new IOException("server replied " + code);
                return readAll(c.getInputStream());
            } catch (IOException e) {
                last = e;
                if ("not written yet".equals(e.getMessage())) throw e;
            } finally {
                if (c != null) c.disconnect();
            }
        }
        throw last != null ? last : new IOException("download failed");
    }

    private static void write(File f, byte[] data) throws IOException {
        File tmp = File.createTempFile(f.getName(), ".tmp", f.getParentFile());
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
        }
        if (!tmp.renameTo(f)) {
            tmp.delete();
            throw new IOException("could not save " + f.getName());
        }
    }

    private static String readFile(File f) throws IOException {
        return new String(readAll(new FileInputStream(f)), StandardCharsets.UTF_8);
    }

    private static byte[] readAll(InputStream is) throws IOException {
        try (InputStream in = is) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
