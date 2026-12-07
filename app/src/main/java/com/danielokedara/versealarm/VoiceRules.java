package com.danielokedara.versealarm;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which phone voices Verse Alarm offers: only American and Nigerian English voices that are already on the
 * phone and work without internet (internet voices can stall at alarm time).
 */
final class VoiceRules {
    private VoiceRules() {}

    static boolean isNigerian(Voice v) {
        return v.getLocale() != null && "NG".equals(v.getLocale().getCountry());
    }

    static boolean isAmerican(Voice v) {
        return v.getLocale() != null && "US".equals(v.getLocale().getCountry());
    }

    /** American or Nigerian English, installed, and works offline. */
    static boolean allowed(Voice v) {
        if (v == null || v.getLocale() == null) return false;
        String lang = v.getLocale().getLanguage();
        if (!lang.equals("en") && !lang.equals("eng")) return false;
        if (!isNigerian(v) && !isAmerican(v)) return false;
        if (v.isNetworkConnectionRequired()) return false;
        Set<String> f = v.getFeatures();
        return f == null || !f.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
    }

    /** Allowed voices, Nigerian first, then American; best quality first within each. */
    static List<Voice> list(TextToSpeech tts) {
        List<Voice> out = new ArrayList<>();
        try {
            Set<Voice> all = tts.getVoices();
            if (all != null) for (Voice v : all) if (allowed(v)) out.add(v);
        } catch (Exception ignored) {
        }
        out.sort((x, y) -> {
            boolean nx = isNigerian(x), ny = isNigerian(y);
            if (nx != ny) return nx ? -1 : 1;
            if (x.getQuality() != y.getQuality()) return y.getQuality() - x.getQuality();
            return x.getName().compareTo(y.getName());
        });
        return out;
    }

    static Voice find(TextToSpeech tts, String name) {
        if (name == null || name.isEmpty()) return null;
        for (Voice v : list(tts)) if (v.getName().equals(name)) return v;
        return null;
    }

    /**
     * Sets the chosen voice if it's still allowed; otherwise an offline American voice, or the phone's
     * default English. Returns the voice used, or null for the default.
     */
    static Voice apply(TextToSpeech tts, String name) {
        Voice chosen = find(tts, name);
        try {
            if (chosen != null && tts.setVoice(chosen) == TextToSpeech.SUCCESS) return chosen;
        } catch (Exception ignored) {
        }
        return applySafe(tts);
    }

    /** The safest voice: an offline American English voice, otherwise plain US English. */
    static Voice applySafe(TextToSpeech tts) {
        try {
            for (Voice v : list(tts)) {
                if (isAmerican(v) && tts.setVoice(v) == TextToSpeech.SUCCESS) return v;
            }
        } catch (Exception ignored) {
        }
        try {
            int r = tts.setLanguage(Locale.US);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.ENGLISH);
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Frees the space used by the old downloadable voices (removed in this version). */
    static void removeOldDownloads(Context ctx) {
        deleteTree(new File(ctx.getFilesDir(), "tts"));
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
