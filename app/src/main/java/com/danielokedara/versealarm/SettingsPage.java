package com.danielokedara.versealarm;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Page 3: settings. */
class SettingsPage extends MainActivity.Page {
    private LinearLayout body;
    private TextToSpeech tts;
    private final List<String> voiceNames = new ArrayList<>();

    SettingsPage(MainActivity act) { super(act); }

    private int dp(float v) { return Theme.dp(act, v); }

    @Override
    View build() {
        ScrollView scroll = new ScrollView(act);
        scroll.setBackgroundColor(Theme.BG);
        body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), 0, dp(16), dp(28));
        scroll.addView(body);
        return scroll;
    }

    @Override
    void onShow() {
        view();
        body.removeAllViews();

        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(4), dp(20), dp(4), dp(16));
        header.addView(Theme.text(act, "Settings", 28, Theme.NAVY, true));
        header.addView(Theme.text(act, "Make Verse Alarm yours", 14, Theme.MUTED, false));
        body.addView(header);

        // You
        LinearLayout you = section("👤  YOU");
        you.addView(caption("What should we call you?"));
        LinearLayout nameRow = new LinearLayout(act);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText name = new EditText(act);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        name.setHint("Your first name");
        name.setText(Prefs.name(act));
        nameRow.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView save = Theme.text(act, "✓", 22, Theme.WHITE, true);
        save.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(Theme.GOLD);
        save.setBackground(Theme.ripple(circle, 0x33FFFFFF));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(44), dp(44));
        sp.leftMargin = dp(10);
        nameRow.addView(save, sp);
        Runnable saveName = () -> {
            String n = name.getText().toString().trim();
            Prefs.get(act).edit().putString(Prefs.NAME, n).apply();
            android.view.inputmethod.InputMethodManager imm = act.getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (imm != null) imm.hideSoftInputFromWindow(name.getWindowToken(), 0);
            name.clearFocus();
            Toast.makeText(act, n.isEmpty() ? "Name cleared" : "Saved ✓  Nice to meet you, " + n + "!", Toast.LENGTH_SHORT).show();
        };
        save.setOnClickListener(v -> saveName.run());
        name.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                saveName.run();
                return true;
            }
            return false;
        });
        you.addView(nameRow);

        // Reading plan
        LinearLayout plan = section("📅  READING PLAN");
        plan.addView(caption("Pace for reading the whole Bible"));
        plan.addView(choices(new String[]{"1 year", "2 years", "3 years"}, Prefs.paceYears(act) - 1, i -> {
            Prefs.get(act).edit().putInt(Prefs.PACE_YEARS, i + 1).apply();
            Toast.makeText(act, "New pace starts with tomorrow's reading", Toast.LENGTH_SHORT).show();
        }));
        double perDay = PlanMath.versesPerDay(Prefs.paceYears(act));
        plan.addView(hint(String.format(Locale.US, "About %d verses (1–2 chapters) a day.", Math.round(perDay))));

        // Alarm
        LinearLayout alarm = section("⏰  ALARM");
        alarm.addView(toggle("Read today's full passage at the alarm",
                "Otherwise it reads the key verse, explanation and prayer", Prefs.FULL_PASSAGE, Prefs.fullPassage(act)));
        alarm.addView(toggle("Read the explanation & prayer", "After the verse", Prefs.EXPLAIN, Prefs.explain(act)));
        alarm.addView(toggle("Gentle wake", "Starts the chime softly", Prefs.GENTLE, Prefs.gentle(act)));
        alarm.addView(toggle("Vibrate", "A short buzz when the alarm starts", Prefs.VIBRATE, Prefs.vibrate(act)));
        alarm.addView(caption("Snooze length"));
        int[] snoozes = {5, 10, 15, 20};
        int snoozeIdx = 1;
        for (int i = 0; i < snoozes.length; i++) if (snoozes[i] == Prefs.snoozeMinutes(act)) snoozeIdx = i;
        alarm.addView(choices(new String[]{"5 min", "10 min", "15 min", "20 min"}, snoozeIdx,
                i -> Prefs.get(act).edit().putInt(Prefs.SNOOZE_MIN, snoozes[i]).apply()));
        alarm.addView(caption("If you don't stop it, repeat the verse"));
        alarm.addView(choices(new String[]{"Once", "Twice", "3 times"}, Prefs.rounds(act) - 1,
                i -> Prefs.get(act).edit().putInt(Prefs.ROUNDS, i + 1).apply()));

        // Morning devotion
        LinearLayout devo = section("🎵  MORNING DEVOTION");
        devo.addView(hint("Good morning → welcome → hymn → today's reading → explanation → prayer."));
        devo.addView(caption("Hymn"));
        final int[] hymnModes = {0, 1, 3, 2}; // stored values: 0 full, 1 two minutes, 3 one minute, 2 none
        int hymnSel = 0;
        for (int i = 0; i < hymnModes.length; i++) if (hymnModes[i] == Prefs.hymnMode(act)) hymnSel = i;
        devo.addView(choices(new String[]{"Full", "2 min", "1 min", "No hymn"}, hymnSel,
                i -> Prefs.get(act).edit().putInt(Prefs.HYMN_MODE, hymnModes[i]).apply()));
        int hymnCount = Hymns.list(act).size();
        devo.addView(hint(hymnCount == 0
                ? "No hymn recordings yet, so the hymn words are read aloud. Recordings added to the app's hymns folder on GitHub appear here automatically."
                : hymnCount + " hymn recordings. A different one plays each morning, with no repeats until all have played."));
        devo.addView(toggle("Prayer time", "\"Now, let us pray\", an encouragement, a prayer and committing the day to God",
                Prefs.PRAYER, Prefs.prayer(act)));

        // Voice
        LinearLayout voice = section("🗣️  VOICE");
        voice.addView(caption("Voice style"));
        voice.addView(choices(Devotion.STYLE_NAMES, Prefs.voiceStyle(act), i -> {
            Prefs.get(act).edit().putInt(Prefs.VOICE_STYLE, i).apply();
            speakSample();
        }));
        voice.addView(hint("Deep & strong sounds best with a male voice; pick one below."));
        voice.addView(caption("Bible version read at the alarm"));
        List<String> codes = Versions.forVoice(act);
        List<String> labels = new ArrayList<>();
        for (String c : codes) labels.add(c + " – " + Versions.name(c));
        Spinner versions = spinner(labels, Math.max(0, codes.indexOf(Prefs.version(act))),
                i -> Prefs.get(act).edit().putString(Prefs.VERSION, codes.get(i)).apply());
        voice.addView(versions);
        voice.addView(caption("Speaking speed"));
        SeekBar speed = new SeekBar(act);
        speed.setMax(100);
        speed.setProgress(Prefs.rate(act) - 50);
        TextView speedLabel = hint(speedText(Prefs.rate(act)));
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                Prefs.get(act).edit().putInt(Prefs.RATE, p + 50).apply();
                speedLabel.setText(speedText(p + 50));
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        voice.addView(speed);
        voice.addView(speedLabel);
        voice.addView(caption("Voice"));
        LinearLayout voiceHolder = new LinearLayout(act);
        voiceHolder.setOrientation(LinearLayout.VERTICAL);
        voiceHolder.addView(hint("Loading voices…"));
        voice.addView(voiceHolder);
        loadVoices(voiceHolder);
        android.widget.Button test = Theme.button(act, "▶  Hear a sample", 2);
        test.setOnClickListener(v -> speakSample());
        voice.addView(test, Theme.matchWrap(act, 10));

        // Bible reader
        LinearLayout reader = section("📖  BIBLE READER");
        reader.addView(caption("Text size"));
        SeekBar size = new SeekBar(act);
        size.setMax(12);
        size.setProgress(Prefs.textSize(act) - 14);
        TextView sample = Theme.serif(act, "In the beginning was the Word…", Prefs.textSize(act), Theme.TEXT, false);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                Prefs.get(act).edit().putInt(Prefs.TEXT_SIZE, p + 14).apply();
                sample.setTextSize(p + 14);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        reader.addView(size);
        reader.addView(sample);

        // Progress
        LinearLayout progress = section("🏆  YOUR JOURNEY");
        int read = Reading.versesRead(act);
        progress.addView(stat("Verses read", String.format(Locale.US, "%,d of %,d", read, PlanMath.TOTAL_VERSES)));
        progress.addView(stat("Current streak", Reading.streak(act) + " days 🔥"));
        progress.addView(stat("Best streak", Reading.bestStreak(act) + " days"));
        progress.addView(stat("Saved verses", Prefs.saved(act).size() + " ⭐"));
        progress.addView(stat("Times through the Bible", String.valueOf(Reading.cycle(act) - 1)));
        android.widget.Button reset = Theme.button(act, "Start my journey over", 2);
        reset.setOnClickListener(v -> new AlertDialog.Builder(act)
                .setTitle("Start over?")
                .setMessage("This clears your reading progress and streak. Your settings and saved verses stay.")
                .setPositiveButton("Start over", (d, w) -> {
                    Reading.resetProgress(act);
                    act.refreshAll();
                    onShow();
                    Toast.makeText(act, "Fresh start! 🌅", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show());
        progress.addView(reset, Theme.matchWrap(act, 12));

        // About
        LinearLayout about = section("ℹ️  ABOUT");
        String libraryLine;
        if (!Library.configured()) libraryLine = "Not set up in this build";
        else if (Library.complete(act)) libraryLine = "Ready for every verse ✓";
        else libraryLine = Library.percentDone(act) + "% written so far";
        about.addView(stat("Explanations", libraryLine));
        about.addView(stat("Version", BuildConfig.VERSION_NAME));
        android.widget.Button shareApp = Theme.button(act, "💌  Share Verse Alarm with friends", 1);
        shareApp.setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            String link = BuildConfig.LIBRARY_REPO.isEmpty() ? ""
                    : " Download it here: https://github.com/" + BuildConfig.LIBRARY_REPO + "/releases/latest";
            send.putExtra(Intent.EXTRA_TEXT, "I wake up to a Bible verse every morning with Verse Alarm 🙏." + link);
            act.startActivity(Intent.createChooser(send, "Share Verse Alarm"));
        });
        about.addView(shareApp, Theme.matchWrap(act, 12));
        if (!BuildConfig.LIBRARY_REPO.isEmpty()) {
            android.widget.Button privacy = Theme.button(act, "Privacy policy", 2);
            privacy.setOnClickListener(v -> {
                try {
                    act.startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/" + BuildConfig.LIBRARY_REPO + "/blob/main/PRIVACY.md")));
                } catch (Exception ignored) {
                }
            });
            about.addView(privacy, Theme.matchWrap(act, 8));
        }
        TextView foot = hint("Explanations are written by AI from the KJV text and may contain mistakes. "
                + "Always read Scripture in context. KJV, ASV and WEB are public domain.");
        foot.setPadding(0, dp(12), 0, 0);
        about.addView(foot);
    }

    // ------------------------------------------------------------------ Voice

    private void loadVoices(LinearLayout holder) {
        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
        final TextToSpeech[] mine = new TextToSpeech[1];
        mine[0] = new TextToSpeech(act, status -> act.main.post(() -> {
            if (tts != mine[0]) return; // an older voice list finished loading; ignore it
            holder.removeAllViews();
            if (status != TextToSpeech.SUCCESS || tts == null) {
                holder.addView(hint("No text-to-speech voice found. Install \"Speech Services by Google\" from the Play Store."));
                return;
            }
            voiceNames.clear();
            List<String> labels = new ArrayList<>();
            voiceNames.add("");
            labels.add("Phone default");
            int offline = 0, online = 0;
            try {
                if (tts.getVoices() != null) {
                    List<Voice> list = new ArrayList<>();
                    for (Voice v : tts.getVoices()) {
                        if (v.getLocale() == null || !"en".equals(v.getLocale().getLanguage())) continue;
                        if (v.getFeatures() != null && v.getFeatures().contains("notInstalled")) continue;
                        list.add(v);
                    }
                    // Offline voices first, then by country, then by name.
                    list.sort((a, b) -> {
                        if (a.isNetworkConnectionRequired() != b.isNetworkConnectionRequired()) {
                            return a.isNetworkConnectionRequired() ? 1 : -1;
                        }
                        int c = a.getLocale().getDisplayCountry().compareTo(b.getLocale().getDisplayCountry());
                        return c != 0 ? c : a.getName().compareTo(b.getName());
                    });
                    java.util.Map<String, Integer> perCountry = new java.util.HashMap<>();
                    for (Voice v : list) {
                        String country = v.getLocale().getDisplayCountry();
                        if (country.isEmpty()) country = "English";
                        int n = perCountry.containsKey(country) ? perCountry.get(country) + 1 : 1;
                        perCountry.put(country, n);
                        voiceNames.add(v.getName());
                        labels.add(country + " · voice " + n
                                + (v.getQuality() >= Voice.QUALITY_HIGH ? " ★" : "")
                                + (v.isNetworkConnectionRequired() ? "  (needs internet)" : ""));
                        if (v.isNetworkConnectionRequired()) online++; else offline++;
                    }
                }
            } catch (Exception ignored) {
            }
            int sel = Math.max(0, voiceNames.indexOf(Prefs.voice(act)));
            final List<String> names = new ArrayList<>(voiceNames);
            final boolean[] first = {true};
            holder.addView(spinner(labels, sel, i -> {
                Prefs.get(act).edit().putString(Prefs.VOICE, names.get(i)).apply();
                if (first[0]) {
                    first[0] = false; // the initial selection isn't a tap
                } else {
                    speakSample();
                }
            }));
            holder.addView(hint((offline + online) + " English voices on this phone. Pick one to hear it."
                    + (offline + online < 10 ? " Tap below to download more." : "")));
            android.widget.Button more = Theme.button(act, "⬇  Get more voices", 2);
            more.setOnClickListener(v -> installVoices());
            holder.addView(more, Theme.matchWrap(act, 8));
        }));
        tts = mine[0];
    }

    @Override
    void onDestroy() {
        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
    }

    /** Opens the phone's voice download screen (Google's has many English voices, including Nigerian, UK and US). */
    private void installVoices() {
        try {
            Intent i = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
            Toast.makeText(act, "Choose English (Nigeria), (United States), (United Kingdom) and others, then come back.",
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            try {
                act.startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
            } catch (Exception e2) {
                Toast.makeText(act, "Open Settings and search \"Text-to-speech\" to download more voices.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void speakSample() {
        if (tts == null) return;
        int style = Prefs.voiceStyle(act);
        tts.setSpeechRate(Prefs.rate(act) / 100f * Devotion.rateFactor(style));
        tts.setPitch(Devotion.pitch(style));
        String name = Prefs.voice(act);
        try {
            if (!name.isEmpty() && tts.getVoices() != null) {
                for (Voice v : tts.getVoices()) if (v.getName().equals(name)) tts.setVoice(v);
            } else {
                tts.setLanguage(Locale.US);
            }
        } catch (Exception ignored) {
        }
        tts.speak("Good morning. Welcome to the morning devotion for today. The Lord is my shepherd; I shall not want.", TextToSpeech.QUEUE_FLUSH, null, "sample");
    }

    // ------------------------------------------------------------------ Helpers

    private interface OnPick {
        void pick(int index);
    }

    private LinearLayout section(String title) {
        body.addView(Theme.label(act, title));
        return Theme.card(act, body);
    }

    private TextView caption(String s) {
        TextView t = Theme.text(act, s, 15, Theme.NAVY, true);
        t.setPadding(0, dp(10), 0, dp(6));
        return t;
    }

    private TextView hint(String s) {
        return Theme.text(act, s, 13, Theme.MUTED, false);
    }

    private View stat(String label, String value) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.addView(Theme.text(act, label, 15, Theme.TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Theme.text(act, value, 15, Theme.BLUE, true));
        return row;
    }

    private View toggle(String title, String sub, String key, boolean value) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Theme.text(act, title, 15, Theme.TEXT, true));
        texts.addView(hint(sub));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch s = new Switch(act);
        s.setChecked(value);
        s.setOnCheckedChangeListener((b, on) -> Prefs.get(act).edit().putBoolean(key, on).apply());
        row.addView(s);
        return row;
    }

    private View choices(String[] options, int selected, OnPick onPick) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < options.length; i++) {
            final int index = i;
            TextView chip = Theme.chip(act, options[i], i == selected);
            chip.setOnClickListener(v -> {
                for (int k = 0; k < chips.size(); k++) Theme.styleChip(act, chips.get(k), k == index);
                onPick.pick(index);
            });
            chips.add(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(chip, lp);
        }
        return row;
    }

    private Spinner spinner(List<String> labels, int selected, OnPick onPick) {
        Spinner s = new Spinner(act);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(act, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(adapter);
        s.setSelection(selected);
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                onPick.pick(position);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        return s;
    }

    private static String speedText(int rate) {
        if (rate < 80) return "Slow (" + rate + "%)";
        if (rate > 120) return "Fast (" + rate + "%)";
        return "Normal (" + rate + "%)";
    }
}
