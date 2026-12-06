package com.danielokedara.versealarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/** Gets the verse text in the chosen version. Results are cached for the day. */
public final class ContentFetcher {
    private ContentFetcher() {}

    private static final String TAG = "VerseAlarm";
    private static final String YV_BASE = "https://api.youversion.com/v1";

    public static final class VerseText {
        /** The version actually used (may be KJV if the chosen one failed). */
        public final String version;
        public final String text;
        /** A short message when we had to fall back, otherwise null. */
        public final String note;

        VerseText(String version, String text, String note) {
            this.version = version;
            this.text = text;
            this.note = note;
        }
    }

    // ------------------------------------------------------------------ Verse text

    public static VerseText verseText(Context ctx, Bible.Verse v, String code) {
        if (code.equals("KJV")) return new VerseText("KJV", v.kjv, null);
        if (Bible.isBundled(code)) { // ASV and WEB are built into the app
            String text = Bible.lines(ctx, code, v.index, v.index).get(0);
            if (!text.isEmpty()) return new VerseText(code, text, null);
            return new VerseText("KJV", v.kjv, "This verse isn't in the " + Versions.name(code) + ", so here is the King James Version.");
        }

        SharedPreferences p = Prefs.get(ctx);
        String cacheKey = "text_" + code + "_" + v.index;
        String cached = p.getString(cacheKey, null);
        if (cached != null) return new VerseText(code, cached, null);

        String reason;
        try {
            String key = BuildConfig.YV_KEY;
            if (key.isEmpty()) throw new IOException("this version isn't available in this build");
            String text = clean(fetchYouVersion(ctx, key, v, code));
            if (text.isEmpty()) throw new IOException("the verse came back empty");
            p.edit().putString(cacheKey, text).apply();
            return new VerseText(code, text, null);
        } catch (Exception e) {
            Log.w(TAG, "Could not fetch " + code, e);
            reason = e.getMessage() == null ? "no internet connection" : e.getMessage();
        }
        String note = "Couldn't load the " + Versions.name(code) + " (" + reason + "), so here is the King James Version.";
        return new VerseText("KJV", v.kjv, note);
    }

    private static String fetchYouVersion(Context ctx, String key, Bible.Verse v, String code) throws IOException {
        Map<String, String> h = new HashMap<>();
        h.put("X-YVP-App-Key", key);
        int id = Versions.youVersionId(ctx, code);
        if (id < 0) throw new IOException("your YouVersion key isn't licensed for " + code);
        String body;
        try {
            body = http("GET", YV_BASE + "/bibles/" + id + "/passages/" + v.usfmRef() + "?format=text", h, null);
        } catch (HttpException e) {
            if (e.code == 403 || e.code == 401) {
                throw new IOException("your YouVersion key isn't licensed for " + code + " yet");
            }
            if (e.code == 404) throw new IOException(code + " doesn't include this verse");
            throw e;
        }
        try {
            return new JSONObject(body).optString("content", "");
        } catch (Exception e) {
            throw new IOException("unexpected reply from YouVersion");
        }
    }

    /**
     * A whole chapter from YouVersion, one entry per verse ("" where missing), cached on the phone.
     * Fetches several verses at once to keep it quick. Call off the main thread.
     */
    public static List<String> chapterText(Context ctx, String code, String usfm, int chapter, int count) {
        java.io.File dir = new java.io.File(ctx.getFilesDir(), "yv");
        if (!dir.exists()) dir.mkdirs();
        java.io.File f = new java.io.File(dir, code + "_" + usfm + "_" + chapter + ".json");
        final String[] out = new String[count];
        java.util.Arrays.fill(out, "");
        try {
            if (f.exists()) {
                JSONArray a = new JSONArray(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
                boolean complete = a.length() == count;
                for (int i = 0; i < count && i < a.length(); i++) {
                    out[i] = a.optString(i, "");
                    if (out[i].isEmpty()) complete = false;
                }
                if (complete) return java.util.Arrays.asList(out);
            }
        } catch (Exception ignored) {
        }
        String key = BuildConfig.YV_KEY;
        int id = Versions.youVersionId(ctx, code);
        if (key.isEmpty() || id < 0) return java.util.Arrays.asList(out);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(6);
        for (int i = 0; i < count; i++) {
            if (!out[i].isEmpty()) continue;
            final int idx = i;
            pool.execute(() -> {
                try {
                    Map<String, String> h = new HashMap<>();
                    h.put("X-YVP-App-Key", key);
                    String body = http("GET", YV_BASE + "/bibles/" + id + "/passages/" + usfm + "." + chapter + "." + (idx + 1)
                            + "?format=text", h, null);
                    out[idx] = clean(new JSONObject(body).optString("content", ""));
                } catch (Exception e) {
                    out[idx] = "";
                }
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(60, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        try {
            JSONArray a = new JSONArray();
            for (String t : out) a.put(t == null ? "" : t);
            java.nio.file.Files.write(f.toPath(), a.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
        return java.util.Arrays.asList(out);
    }

    // ------------------------------------------------------------------ HTTP

    static final class HttpException extends IOException {
        final int code;
        final String body;

        HttpException(int code, String body) {
            super("server replied " + code);
            this.code = code;
            this.body = body;
        }
    }

    static String http(String method, String url, Map<String, String> headers, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(8000);
            c.setReadTimeout(25000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "VerseAlarm/1.0 (Android)");
            if (headers != null) for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
            if (body != null) {
                c.setDoOutput(true);
                try (OutputStream os = c.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = is == null ? "" : readAll(is);
            if (code >= 400) throw new HttpException(code, text);
            return text;
        } finally {
            c.disconnect();
        }
    }

    private static String readAll(InputStream is) throws IOException {
        try (InputStream in = is) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }
}
