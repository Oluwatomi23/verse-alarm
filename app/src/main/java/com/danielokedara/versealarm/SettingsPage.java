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
        alarm.addView(caption("Alarm late or not ringing?"));
        alarm.addView(hint("Some phones pause apps to save battery. Open Verse Alarm's settings, tap Battery "
                + "(or App battery usage) and choose Unrestricted or No restrictions."));
        android.widget.Button appSettings = Theme.button(act, "Open Verse Alarm's phone settings", 2);
        appSettings.setOnClickListener(v -> {
            try {
                act.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + act.getPackageName())));
            } catch (Exception ignored) {
            }
        });
        alarm.addView(appSettings, Theme.matchWrap(act, 8));

        // Morning devotion
        LinearLayout devo = section("🎵  MORNING DEVOTION");
        devo.addView(hint("Good morning → welcome → hymn → today's reading → explanation → prayer."));
        devo.addView(caption("Hymn"));
        final int[] hymnModes = {0, 1, 3, 2}; // stored values: 0 full, 1 two minutes, 3 one minute, 2 none
        int hymnSel = 0;
        for (int i = 0; i < hymnModes.length; i++) if (hymnModes[i] == Prefs.hymnMode(act)) hymnSel = i;
        devo.addView(choices(new String[]{"Full", "2 min", "1 min", "No hymn"}, hymnSel,
                i -> Prefs.get(act).edit().putInt(Prefs.HYMN_MODE, hymnModes[i]).apply()));
        int appCount = Hymns.appHymns(act).size();
        List<Hymns.Hymn> mine = MyHymns.list(act);
        devo.addView(hint(appCount + " hymns from the app and " + mine.size() + " of your own. A different one plays each "
                + "morning, with no repeats until all have played. With none, the hymn words are read aloud."));
        devo.addView(caption("Play"));
        devo.addView(choices(new String[]{"All hymns", "Only mine", "App's hymns"}, Prefs.hymnSource(act),
                i -> Prefs.get(act).edit().putInt(Prefs.HYMN_SOURCE, i).apply()));

        devo.addView(caption("My hymns"));
        if (mine.isEmpty()) {
            devo.addView(hint("Add your favourite hymns from your phone (MP3 or other audio). They stay on this phone only."));
        }
        for (Hymns.Hymn h : mine) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            row.addView(Theme.text(act, "🎵  " + h.title, 15, Theme.TEXT, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView remove = Theme.text(act, "✕", 18, Theme.MUTED, true);
            remove.setPadding(dp(14), dp(6), dp(6), dp(6));
            remove.setOnClickListener(v -> new AlertDialog.Builder(act)
                    .setTitle("Remove \"" + h.title + "\"?")
                    .setPositiveButton("Remove", (d, w) -> {
                        MyHymns.remove(act, h.id);
                        onShow();
                    })
                    .setNegativeButton("Cancel", null)
                    .show());
            row.addView(remove);
            devo.addView(row);
        }
        android.widget.Button addHymns = Theme.button(act, "＋  Add hymns from my phone", 1);
        addHymns.setOnClickListener(v -> act.pickAudio(uris -> {
            Toast.makeText(act, "Adding " + uris.size() + (uris.size() == 1 ? " hymn…" : " hymns…"), Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                int ok = 0;
                for (android.net.Uri u : uris) if (MyHymns.add(act, u) != null) ok++;
                final int added = ok;
                act.main.post(() -> {
                    Toast.makeText(act, added == uris.size() ? "Added ✓" : "Added " + added + " of " + uris.size()
                            + ". Some files couldn't be read.", Toast.LENGTH_LONG).show();
                    onShow();
                });
            }).start();
        }));
        devo.addView(addHymns, Theme.matchWrap(act, 8));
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
        android.widget.Button credits = Theme.button(act, "Voice credits & licences", 2);
        credits.setOnClickListener(v -> new AlertDialog.Builder(act)
                .setTitle("Credits")
                .setMessage(BuiltInVoices.credits())
                .setPositiveButton("OK", null)
                .show());
        about.addView(credits, Theme.matchWrap(act, 8));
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
        final String engine = Prefs.engine(act);
        final TextToSpeech[] mine = new TextToSpeech[1];
        TextToSpeech.OnInitListener listener = status -> act.main.post(() -> {
            if (tts != mine[0]) return; // an older voice list finished loading; ignore it
            holder.removeAllViews();
            if (status != TextToSpeech.SUCCESS || tts == null) {
                if (!engine.isEmpty() && !"builtin".equals(engine)) { // the chosen voice app is gone: go back to the phone default
                    Prefs.get(act).edit().putString(Prefs.ENGINE, "").apply();
                    loadVoices(holder);
                    return;
                }
                holder.addView(hint("No text-to-speech voice found. Install \"Speech Services by Google\" from the Play Store."));
                holder.addView(findVoiceAppsButton());
                return;
            }

            // Voice app (engine)
            List<TextToSpeech.EngineInfo> engines = new ArrayList<>();
            try {
                engines.addAll(tts.getEngines());
            } catch (Exception ignored) {
            }
            final List<String> enginePkgs = new ArrayList<>();
            List<String> engineLabels = new ArrayList<>();
            enginePkgs.add("builtin");
            engineLabels.add("✨ Verse Alarm voices (free, built in)");
            enginePkgs.add("");
            engineLabels.add("Phone default");
            for (TextToSpeech.EngineInfo e : engines) {
                enginePkgs.add(e.name);
                engineLabels.add(e.label);
            }
            holder.addView(caption("Voice app"));
            final boolean[] firstEngine = {true};
            holder.addView(spinner(engineLabels, Math.max(0, enginePkgs.indexOf(engine)), i -> {
                if (firstEngine[0]) {
                    firstEngine[0] = false;
                    return;
                }
                if (!enginePkgs.get(i).equals(Prefs.engine(act))) {
                    Prefs.get(act).edit().putString(Prefs.ENGINE, enginePkgs.get(i)).putString(Prefs.VOICE, "").apply();
                    loadVoices(holder);
                }
            }));
            holder.addView(hint(engines.size() + (engines.size() == 1 ? " voice app" : " voice apps")
                    + " on this phone, plus Verse Alarm's own voices. Install more from the Play Store and they'll appear here."));

            if ("builtin".equals(engine)) {
                builtInList(holder);
                return;
            }

            // Voices of that app
            voiceNames.clear();
            List<String> labels = new ArrayList<>();
            voiceNames.add("");
            labels.add("Default voice");
            int count = 0;
            try {
                if (tts.getVoices() != null) {
                    List<Voice> list = new ArrayList<>();
                    for (Voice v : tts.getVoices()) {
                        if (v.getLocale() == null) continue;
                        String lang = v.getLocale().getLanguage();
                        if (!lang.equals("en") && !lang.equals("eng") && !lang.equals("yo") && !lang.equals("yor")) continue;
                        if (v.getFeatures() != null && v.getFeatures().contains("notInstalled")) continue;
                        list.add(v);
                    }
                    // Nigerian voices first, then offline voices, then by country and name.
                    list.sort((x, y) -> {
                        boolean nx = "NG".equals(x.getLocale().getCountry()), ny = "NG".equals(y.getLocale().getCountry());
                        if (nx != ny) return nx ? -1 : 1;
                        if (x.isNetworkConnectionRequired() != y.isNetworkConnectionRequired()) {
                            return x.isNetworkConnectionRequired() ? 1 : -1;
                        }
                        int c = x.getLocale().getDisplayCountry().compareTo(y.getLocale().getDisplayCountry());
                        return c != 0 ? c : x.getName().compareTo(y.getName());
                    });
                    java.util.Map<String, Integer> perCountry = new java.util.HashMap<>();
                    for (Voice v : list) {
                        String country = v.getLocale().getDisplayCountry();
                        String lang = v.getLocale().getLanguage();
                        if (lang.startsWith("yo")) country = "Yoruba";
                        if (country.isEmpty()) country = "English";
                        if ("NG".equals(v.getLocale().getCountry())) country = "🇳🇬 Nigeria";
                        int n = perCountry.containsKey(country) ? perCountry.get(country) + 1 : 1;
                        perCountry.put(country, n);
                        voiceNames.add(v.getName());
                        labels.add(country + " · voice " + n
                                + (v.getQuality() >= Voice.QUALITY_HIGH ? " ★" : "")
                                + (v.isNetworkConnectionRequired() ? "  (needs internet)" : ""));
                        count++;
                    }
                }
            } catch (Exception ignored) {
            }
            holder.addView(caption("Voice"));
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
            holder.addView(hint(count + " voices in this app. Pick one to hear it."));
            android.widget.Button more = Theme.button(act, "⬇  Download more voices (incl. Nigerian English)", 2);
            more.setOnClickListener(v -> installVoices());
            holder.addView(more, Theme.matchWrap(act, 8));
            holder.addView(findVoiceAppsButton());
        });
        mine[0] = (engine.isEmpty() || "builtin".equals(engine))
                ? new TextToSpeech(act, listener) : new TextToSpeech(act, listener, engine);
        tts = mine[0];
    }

    // ------------------------------------------------------------------ Built-in voices

    private BuiltInSpeaker sampleSpeaker;
    private String sampleVoiceId;
    private int sampleLoad;      // increases with each load, so slow loads that arrive late are discarded
    private boolean destroyed;

    private void builtInList(LinearLayout holder) {
        holder.addView(caption("Verse Alarm voices"));
        holder.addView(hint("Free, natural voices that work offline. Tap one to download it (about 20 MB, once; Wi-Fi "
                + "recommended), then tap again to hear it. The British and American packs hold 12 voices each, "
                + "so one download unlocks all 12. Long-press a voice to delete its download."));
        String selected = Prefs.builtInVoice(act);
        String lastPack = "";
        for (BuiltInVoices.Voice v : BuiltInVoices.all()) {
            if (!v.pack.equals(lastPack) && (v.id.startsWith("vctk_") || v.id.startsWith("libri_"))) {
                TextView group = Theme.label(act, v.id.startsWith("vctk_") ? "BRITISH VOICE PACK (12 VOICES)" : "AMERICAN VOICE PACK (12 VOICES)");
                group.setPadding(0, dp(12), 0, dp(4));
                holder.addView(group);
            }
            lastPack = v.pack;
            boolean ready = BuiltInVoices.isDownloaded(act, v);
            boolean isSel = v.id.equals(selected) && ready;
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            android.graphics.drawable.GradientDrawable bg = Theme.rounded(isSel ? Theme.GOLD_LIGHT : Theme.SKY, dp(12));
            if (isSel) bg.setStroke(dp(1.5f), Theme.GOLD);
            row.setBackground(Theme.ripple(bg, Theme.alpha(Theme.BLUE, 0.15f)));
            TextView name = Theme.text(act, (isSel ? "✓  " : "") + v.label, 15, Theme.NAVY, isSel);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView status = Theme.text(act, ready ? (isSel ? "Selected" : "Ready ▶") : "⬇ " + v.sizeMb + " MB",
                    13, ready ? Theme.BLUE : Theme.GOLD_DARK, true);
            row.addView(status);
            row.setOnClickListener(x -> {
                if (BuiltInVoices.isDownloaded(act, v)) {
                    Prefs.get(act).edit().putString(Prefs.BUILTIN_VOICE, v.id).apply();
                    playBuiltInSample(v);
                    loadVoices(holder);
                } else {
                    new AlertDialog.Builder(act)
                            .setTitle("Download " + v.label + "?")
                            .setMessage("About " + v.sizeMb + " MB, downloaded once. It then works without internet."
                                    + (v.id.startsWith("vctk_") || v.id.startsWith("libri_") ? " This pack also unlocks 11 more voices." : ""))
                            .setPositiveButton("Download", (d, w) -> downloadVoice(v, status, holder))
                            .setNegativeButton("Cancel", null)
                            .show();
                }
            });
            row.setOnLongClickListener(x -> {
                if (!BuiltInVoices.isDownloaded(act, v)) return false;
                new AlertDialog.Builder(act)
                        .setTitle("Delete this download?")
                        .setMessage("Frees about " + v.sizeMb + " MB. You can download it again any time.")
                        .setPositiveButton("Delete", (d, w) -> {
                            BuiltInVoices.delete(act, v);
                            loadVoices(holder);
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                return true;
            });
            LinearLayout.LayoutParams lp = Theme.matchWrap(act, 6);
            holder.addView(row, lp);
        }
        long used = BuiltInVoices.usedBytes(act);
        if (used > 0) holder.addView(hint(String.format(Locale.US, "Downloaded voices use %.0f MB.", used / 1048576.0)));
    }

    private void downloadVoice(BuiltInVoices.Voice v, TextView status, LinearLayout holder) {
        status.setText("Starting…");
        new Thread(() -> {
            try {
                BuiltInVoices.download(act, v, (percent, what) -> act.main.post(() -> status.setText(percent + "%")));
                act.main.post(() -> {
                    Prefs.get(act).edit().putString(Prefs.BUILTIN_VOICE, v.id).apply();
                    Toast.makeText(act, v.label + " is ready ✓", Toast.LENGTH_SHORT).show();
                    loadVoices(holder);
                    playBuiltInSample(v);
                });
            } catch (Exception e) {
                act.main.post(() -> {
                    status.setText("⬇ Retry");
                    Toast.makeText(act, "Download failed: " + e.getMessage() + ". Check your internet and try again.",
                            Toast.LENGTH_LONG).show();
                });
            }
        }, "voice-download").start();
    }

    private void playBuiltInSample(BuiltInVoices.Voice v) {
        final String text = "Good morning. Welcome to the morning devotion for today. The Lord is my shepherd; I shall not want.";
        if (sampleSpeaker != null && v.id.equals(sampleVoiceId)) {
            sampleSpeaker.stop();
            sampleSpeaker.speak(text, "sample");
            return;
        }
        Toast.makeText(act, "Loading " + v.label + "…", Toast.LENGTH_SHORT).show();
        final BuiltInSpeaker old = sampleSpeaker;
        sampleSpeaker = null;
        sampleVoiceId = null;
        int style = Prefs.voiceStyle(act);
        final float speed = Prefs.rate(act) / 100f * Devotion.rateFactor(style);
        final int load = ++sampleLoad;
        new Thread(() -> {
            if (old != null) old.shutdown();
            try {
                BuiltInSpeaker sp = BuiltInSpeaker.create(act, v, speed, false, null);
                act.main.post(() -> {
                    if (destroyed || load != sampleLoad) { // a newer voice was picked, or the app closed
                        new Thread(sp::shutdown).start();
                        return;
                    }
                    if (sampleSpeaker != null) {
                        final BuiltInSpeaker prev = sampleSpeaker;
                        new Thread(prev::shutdown).start();
                    }
                    sampleSpeaker = sp;
                    sampleVoiceId = v.id;
                    sp.speak(text, "sample");
                });
            } catch (Throwable e) {
                act.main.post(() -> Toast.makeText(act, "Couldn't start this voice on your phone.", Toast.LENGTH_LONG).show());
            }
        }, "voice-sample").start();
    }

    @Override
    void onDestroy() {
        destroyed = true;
        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
        if (sampleSpeaker != null) {
            final BuiltInSpeaker sp = sampleSpeaker;
            sampleSpeaker = null;
            new Thread(sp::shutdown).start();
        }
    }

    private View findVoiceAppsButton() {
        android.widget.Button b = Theme.button(act, "🔎  Find voice apps in the Play Store", 2);
        b.setOnClickListener(v -> {
            try {
                act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=text%20to%20speech%20voices&c=apps")));
            } catch (Exception e) {
                try {
                    act.startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://play.google.com/store/search?q=text%20to%20speech%20voices&c=apps")));
                } catch (Exception e2) {
                    Toast.makeText(act, "Open the Play Store and search \"text to speech voices\".", Toast.LENGTH_LONG).show();
                }
            }
        });
        b.setLayoutParams(Theme.matchWrap(act, 8));
        return b;
    }

    /** Opens the phone's voice download screen (Google's has many English voices, including Nigerian, UK and US). */
    private void installVoices() {
        try {
            Intent i = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            String engine = Prefs.engine(act);
            if (!engine.isEmpty()) i.setPackage(engine);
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
        if ("builtin".equals(Prefs.engine(act))) {
            BuiltInVoices.Voice v = BuiltInVoices.selected(act);
            if (v != null) {
                sampleVoiceId = null; // reload with the current speed and style
                playBuiltInSample(v);
            } else {
                Toast.makeText(act, "Pick and download a Verse Alarm voice first.", Toast.LENGTH_SHORT).show();
            }
            return;
        }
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
