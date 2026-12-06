package com.danielokedara.versealarm;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Hymns the user adds from their own phone. They're copied into the app's private storage,
 * stay on this phone only, and join the random morning hymns.
 */
public final class MyHymns {
    private MyHymns() {}

    private static final String PREF = "my_hymns"; // JSON array of {id, title, file}
    private static final String PREFIX = "my-";
    private static final long MAX_BYTES = 60L * 1024 * 1024;

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "myhymns");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static boolean isMine(Hymns.Hymn h) {
        return h != null && h.id.startsWith(PREFIX);
    }

    public static synchronized List<Hymns.Hymn> list(Context ctx) {
        List<Hymns.Hymn> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.get(ctx).getString(PREF, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Hymns.Hymn(o.getString("id"), o.optString("title", "My hymn"), o.getString("file"), 0));
            }
        } catch (Exception e) {
            Log.w("VerseAlarm", "Bad my_hymns list", e);
        }
        return out;
    }

    public static File file(Context ctx, Hymns.Hymn h) {
        File f = new File(dir(ctx), h.file);
        return f.exists() && f.length() > 1000 ? f : null;
    }

    /**
     * Copies a picked audio file into the app and adds it to the list. Call off the main thread.
     * Returns the hymn's title, or null if it couldn't be added.
     */
    public static String add(Context ctx, Uri uri) {
        String name = displayName(ctx, uri);
        String title = cleanTitle(name);
        String ext = ".audio";
        int dot = name.lastIndexOf('.');
        if (dot > 0 && name.length() - dot <= 5) ext = name.substring(dot).toLowerCase(java.util.Locale.US);
        String id = PREFIX + System.currentTimeMillis() + "-" + Math.abs(name.hashCode() % 10000);
        File out = new File(dir(ctx), id + ext);
        long copied = 0;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            try (OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                copied += n;
                if (copied > MAX_BYTES) throw new java.io.IOException("file is too big");
                os.write(buf, 0, n);
            }
            }
        } catch (Exception e) {
            Log.w("VerseAlarm", "Couldn't add hymn " + name, e);
            out.delete();
            return null;
        }
        synchronized (MyHymns.class) {
            try {
                JSONArray a = new JSONArray(Prefs.get(ctx).getString(PREF, "[]"));
                a.put(new JSONObject().put("id", id).put("title", title).put("file", out.getName()));
                Prefs.get(ctx).edit().putString(PREF, a.toString()).apply();
            } catch (Exception e) {
                out.delete();
                return null;
            }
        }
        return title;
    }

    public static synchronized void remove(Context ctx, String id) {
        try {
            JSONArray a = new JSONArray(Prefs.get(ctx).getString(PREF, "[]"));
            JSONArray keep = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (o.getString("id").equals(id)) {
                    new File(dir(ctx), o.getString("file")).delete();
                } else {
                    keep.put(o);
                }
            }
            Prefs.get(ctx).edit().putString(PREF, keep.toString()).apply();
        } catch (Exception e) {
            Log.w("VerseAlarm", "Couldn't remove hymn", e);
        }
    }

    private static String displayName(Context ctx, Uri uri) {
        try (Cursor c = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) return n;
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? "My hymn" : last;
    }

    /** "01 - Amazing_Grace (Official Audio).mp3" -> "Amazing Grace". */
    static String cleanTitle(String fileName) {
        String t = fileName;
        int dot = t.lastIndexOf('.');
        if (dot > 0) t = t.substring(0, dot);
        t = t.replaceAll("^\\d+[\\s._-]+", "")
                .replace('_', ' ')
                .replaceAll("(?i)\\s*[(\\[][^)\\]]*(official|lyric|audio|video|hd)[^)\\]]*[)\\]]", "")
                .replaceAll("\\s+", " ")
                .trim();
        return t.isEmpty() ? "My hymn" : t;
    }
}
