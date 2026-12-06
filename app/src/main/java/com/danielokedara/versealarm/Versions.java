package com.danielokedara.versealarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bible versions. KJV, WEB and ASV are built in. Others (NIV, NASB, AMP, TPT…) come from YouVersion,
 * and only the ones the app's YouVersion key is actually licensed for are offered.
 */
public final class Versions {
    private Versions() {}

    private static final String[] BUNDLED = {"KJV", "WEB", "ASV"};
    private static final Map<String, String> NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    static {
        NAMES.put("KJV", "King James Version");
        NAMES.put("WEB", "World English Bible");
        NAMES.put("ASV", "American Standard Version");
        NAMES.put("NIV", "New International Version");
        NAMES.put("NIRV", "New International Reader's Version");
        NAMES.put("NLT", "New Living Translation");
        NAMES.put("MSG", "The Message");
        NAMES.put("ESV", "English Standard Version");
        NAMES.put("NKJV", "New King James Version");
        NAMES.put("AMP", "Amplified Bible");
        NAMES.put("NASB", "New American Standard Bible");
        NAMES.put("TPT", "The Passion Translation");
        NAMES.put("CSB", "Christian Standard Bible");
        NAMES.put("NET", "New English Translation");
        NAMES.put("EASY", "Easy English Bible");
    }

    /** YouVersion versions we offer if the key is licensed for them, in display order. */
    private static final String[] WANTED = {"NIV", "NLT", "MSG", "ESV", "NKJV", "AMP", "NASB", "TPT", "CSB", "NET", "NIRV", "EASY"};

    private static final String PREF_LIST = "yv_licensed";      // JSON {"NIV": 111, ...} in display order
    private static final String PREF_CHECKED = "yv_checked_at_v2"; // v2: also looks for Yoruba Bibles
    private static final long RECHECK_MS = 24 * 60 * 60 * 1000L;

    private static LinkedHashMap<String, Integer> licensed;      // code -> YouVersion bible id
    private static final java.util.Set<String> YORUBA = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final int MAX_YORUBA = 2;

    public static boolean hasYouVersionKey() { return !BuildConfig.YV_KEY.isEmpty(); }

    private static synchronized LinkedHashMap<String, Integer> licensed(Context ctx) {
        if (licensed != null) return licensed;
        LinkedHashMap<String, Integer> map = new LinkedHashMap<>();
        YORUBA.clear();
        if (hasYouVersionKey()) {
            try {
                // saved as {"NIV": {"id": 111, "name": "...", "lang": "en"}, ...} in display order
                JSONObject o = new JSONObject(Prefs.get(ctx).getString(PREF_LIST, "{}"));
                java.util.Iterator<String> keys = o.keys();
                while (keys.hasNext()) {
                    String code = keys.next();
                    JSONObject info = o.optJSONObject(code);
                    if (info == null) {
                        map.put(code, o.optInt(code)); // older format: just the id
                        continue;
                    }
                    map.put(code, info.optInt("id"));
                    String name = info.optString("name", "");
                    if (!name.isEmpty() && !NAMES.containsKey(code)) NAMES.put(code, name);
                    if ("yo".equals(info.optString("lang"))) YORUBA.add(code);
                }
            } catch (Exception ignored) {
            }
        }
        licensed = map;
        return map;
    }

    /** Versions offered in the app: the built-in ones, then licensed YouVersion ones. */
    public static List<String> available(Context ctx) {
        List<String> out = new ArrayList<>();
        for (String b : BUNDLED) out.add(b);
        out.addAll(licensed(ctx).keySet());
        return out;
    }

    /** Versions the voice can read well (Yoruba is shown in the reader but read with an English voice). */
    public static List<String> forVoice(Context ctx) {
        List<String> out = new ArrayList<>();
        licensed(ctx);
        for (String c : available(ctx)) if (!YORUBA.contains(c)) out.add(c);
        return out;
    }

    public static boolean isYoruba(String code) { return YORUBA.contains(code); }

    public static String name(String code) {
        String n = NAMES.get(code);
        return n != null ? n : code;
    }

    public static boolean needsYouVersion(String code) {
        return !Bible.isBundled(code);
    }

    /** YouVersion bible id for a licensed version, or -1. */
    public static int youVersionId(Context ctx, String code) {
        Integer id = licensed(ctx).get(code);
        return id == null ? -1 : id;
    }

    /** Text for pickers, e.g. "WEB – World English Bible (modern English, offline)". */
    public static String label(String code) {
        String note = code.equals("WEB") ? "modern English, offline" : Bible.isBundled(code) ? "offline" : "needs internet";
        return code + " – " + name(code) + " (" + note + ")";
    }

    /**
     * Asks YouVersion which English Bibles this app's key may use (at most once a day). Call off the main thread.
     * Returns true if the list changed.
     */
    public static boolean refresh(Context ctx, boolean force) {
        if (!hasYouVersionKey()) return false;
        SharedPreferences p = Prefs.get(ctx);
        if (!force && System.currentTimeMillis() - p.getLong(PREF_CHECKED, 0) < RECHECK_MS) return false;
        try {
            Map<String, String> h = new HashMap<>();
            h.put("X-YVP-App-Key", BuildConfig.YV_KEY);
            Map<String, JSONObject> found = new HashMap<>();
            List<String> yorubaCodes = new ArrayList<>();
            for (String lang : new String[]{"en", "yo"}) {
              try {
                String token = null;
                for (int page = 0; page < 30; page++) {
                    String url = "https://api.youversion.com/v1/bibles?language_ranges[]=" + lang + "&page_size=99";
                    if (token != null) url += "&page_token=" + URLEncoder.encode(token, "UTF-8");
                    JSONObject json = new JSONObject(ContentFetcher.http("GET", url, h, null));
                    JSONArray data = json.optJSONArray("data");
                    if (data != null) {
                        for (int i = 0; i < data.length(); i++) {
                            JSONObject b = data.getJSONObject(i);
                            if (!b.has("id")) continue;
                            String abbr = b.optString("abbreviation").trim();
                            String title = firstNonEmpty(b.optString("local_title"), b.optString("title"), b.optString("name"), abbr);
                            if (lang.equals("en")) {
                                String code = match(abbr);
                                if (code != null && !found.containsKey(code)) {
                                    found.put(code, new JSONObject().put("id", b.getInt("id")).put("name", name(code)).put("lang", "en"));
                                }
                            } else if (yorubaCodes.size() < MAX_YORUBA && !abbr.isEmpty()) {
                                String code = abbr.toUpperCase(java.util.Locale.US);
                                if (!found.containsKey(code) && !Bible.isBundled(code)) {
                                    found.put(code, new JSONObject().put("id", b.getInt("id")).put("name", title).put("lang", "yo"));
                                    yorubaCodes.add(code);
                                }
                            }
                        }
                    }
                    token = json.optString("next_page_token", "");
                    if (token.isEmpty() || token.equals("null")) break;
                }
              } catch (Exception e) {
                if (lang.equals("en")) throw e; // English is required; Yoruba is optional
                Log.w("VerseAlarm", "No Yoruba Bibles available: " + e.getMessage());
              }
            }
            JSONObject out = new JSONObject();
            for (String code : WANTED) if (found.containsKey(code)) out.put(code, found.get(code));
            for (String code : yorubaCodes) out.put(code, found.get(code));
            String before = p.getString(PREF_LIST, "{}");
            p.edit().putString(PREF_LIST, out.toString()).putLong(PREF_CHECKED, System.currentTimeMillis()).apply();
            synchronized (Versions.class) {
                licensed = null;
            }
            return !before.equals(out.toString());
        } catch (Exception e) {
            Log.w("VerseAlarm", "Could not check YouVersion licences", e);
            return false;
        }
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) if (v != null && !v.trim().isEmpty() && !v.equals("null")) return v.trim();
        return "";
    }

    /** Maps a YouVersion abbreviation (e.g. "NASB2020", "AMP", "NIrV") to one of our codes, or null. */
    static String match(String abbreviation) {
        if (abbreviation == null) return null;
        String a = abbreviation.trim().toUpperCase(java.util.Locale.US);
        for (String w : WANTED) {
            if (a.equals(w)) return w;
            if (a.startsWith(w) && a.substring(w.length()).matches("\\d{2,4}")) return w; // e.g. NASB2020, NIV2011
        }
        return null;
    }
}
