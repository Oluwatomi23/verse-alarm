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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
        SharedPreferences p = Prefs.get(ctx);
        String cacheKey = "text_" + code;
        String cached = p.getString(cacheKey, null);
        String prefix = VerseOfDay.today() + "|" + v.index + "|";
        if (cached != null && cached.startsWith(prefix)) {
            return new VerseText(code, cached.substring(prefix.length()), null);
        }

        if (code.equals("KJV")) return new VerseText("KJV", v.kjv, null);

        String reason;
        try {
            String text;
            if (code.equals("WEB")) {
                text = fetchWeb(v);
            } else {
                String key = BuildConfig.YV_KEY;
                if (key.isEmpty()) throw new IOException("this version isn't available in this build");
                text = fetchYouVersion(ctx, key, v, code);
            }
            text = clean(text);
            if (text.isEmpty()) throw new IOException("the verse came back empty");
            p.edit().putString(cacheKey, prefix + text).apply();
            return new VerseText(code, text, null);
        } catch (Exception e) {
            Log.w(TAG, "Could not fetch " + code, e);
            reason = e.getMessage() == null ? "no internet connection" : e.getMessage();
        }
        String note = "Couldn't load the " + Versions.name(code) + " (" + reason + "), so here is the King James Version.";
        return new VerseText("KJV", v.kjv, note);
    }

    private static String fetchWeb(Bible.Verse v) throws IOException {
        String ref = URLEncoder.encode(v.reference(), "UTF-8");
        String body = http("GET", "https://bible-api.com/" + ref + "?translation=web", null, null);
        try {
            return new JSONObject(body).getString("text");
        } catch (Exception e) {
            throw new IOException("unexpected reply from bible-api.com");
        }
    }

    private static String fetchYouVersion(Context ctx, String key, Bible.Verse v, String code) throws IOException {
        Map<String, String> h = new HashMap<>();
        h.put("X-YVP-App-Key", key);
        int id = youVersionId(ctx, key, code);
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

    /** Looks up the version's ID for this key once, then remembers it. */
    private static int youVersionId(Context ctx, String key, String code) {
        SharedPreferences p = Prefs.get(ctx);
        String cacheKey = "yv_id_" + code + "_" + key.hashCode();
        int cached = p.getInt(cacheKey, -1);
        if (cached > 0) return cached;
        int found = -1;
        try {
            Map<String, String> h = new HashMap<>();
            h.put("X-YVP-App-Key", key);
            String token = null;
            for (int page = 0; page < 20 && found < 0; page++) {
                String url = YV_BASE + "/bibles?language_ranges[]=en&page_size=99";
                if (token != null) url += "&page_token=" + URLEncoder.encode(token, "UTF-8");
                JSONObject json = new JSONObject(http("GET", url, h, null));
                JSONArray data = json.optJSONArray("data");
                if (data != null) {
                    for (int i = 0; i < data.length(); i++) {
                        JSONObject b = data.getJSONObject(i);
                        if (code.equalsIgnoreCase(b.optString("abbreviation"))) {
                            found = b.getInt("id");
                            break;
                        }
                    }
                }
                token = json.optString("next_page_token", null);
                if (token == null || token.isEmpty() || token.equals("null")) break;
            }
        } catch (Exception e) {
            Log.w(TAG, "YouVersion lookup failed", e);
        }
        if (found > 0) {
            p.edit().putInt(cacheKey, found).apply();
            return found;
        }
        return Versions.defaultYouVersionId(code);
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

    private static String http(String method, String url, Map<String, String> headers, String body) throws IOException {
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
