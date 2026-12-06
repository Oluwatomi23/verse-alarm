package com.danielokedara.versealarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetFileDescriptor;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Log;

import java.io.File;
import java.security.SecureRandom;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The morning devotion:
 *   chime → "Good morning, Name. Welcome to the morning devotion for today." → a hymn (random recording,
 *   or the words read aloud) → today's reading and key verse → the explanation → "Now, let us pray",
 *   an encouragement, a prayer and committing the day to God. Then the chime and key verse repeat a few
 *   times until stopped.
 * ACTION_LISTEN reads the reading without chime, greeting or hymn; ACTION_REPLAY reads it again.
 */
public class AlarmService extends Service implements TextToSpeech.OnInitListener {
    public static final String ACTION_START = "com.danielokedara.versealarm.START";
    public static final String ACTION_LISTEN = "com.danielokedara.versealarm.LISTEN";
    public static final String ACTION_REPLAY = "com.danielokedara.versealarm.REPLAY";
    public static final String ACTION_SKIP_HYMN = "com.danielokedara.versealarm.SKIP_HYMN";
    public static final String ACTION_STOP = "com.danielokedara.versealarm.STOP";
    public static final String ACTION_SNOOZE = "com.danielokedara.versealarm.SNOOZE";

    public static final String CHANNEL_ALARM = "verse_alarm_ringing";
    public static final String CHANNEL_INFO = "verse_alarm_info";
    private static final int NOTIF_RINGING = 1;
    private static final int NOTIF_SUMMARY = 2;
    private static final long ROUND_GAP_MS = 30_000;
    private static final long AUTO_STOP_MS = 30 * 60_000;
    private static final long TWO_MINUTES_MS = 120_000;
    private static final long ONE_MINUTE_MS = 60_000;

    // Stages of the devotion
    private static final int S_WAITING = 0, S_GREETING = 1, S_HYMN = 2, S_READING = 3, S_ROUNDS = 4;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoStop = () -> finishAlarm(false);
    private final Random random = new SecureRandom();
    private Runnable nextRound;
    private Runnable hymnLimit;
    private MediaPlayer player;
    private TextToSpeech tts;
    private PowerManager.WakeLock wakeLock;

    private boolean started, finished, listenOnly;
    private boolean ttsReady, ttsFailed, chimeDone, contentReady, explanationDone;
    private boolean readingQueued, closingQueued;
    private int stage = S_WAITING;
    private int round = 0;
    private int maxRounds = 3;
    private int pendingUtterances = 0;
    private int utteranceCounter = 0;
    private int generation = 0;
    private float pauseFactor = 1f;
    private boolean triedDefaultEngine;
    private BuiltInSpeaker builtin;

    private Reading.Today today;
    private ContentFetcher.VerseText keyText;
    private List<String> passageLines;
    private String explanation;
    private Hymns.Hymn hymn;
    private File hymnFileToPlay;   // set while the hymn's introduction is being spoken

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null || intent.getAction() == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            safeStartForeground(buildRinging("Stopping…", null));
            finishAlarm(false);
            return START_NOT_STICKY;
        }
        if (ACTION_SNOOZE.equals(action)) {
            safeStartForeground(buildRinging("Snoozing…", null));
            AlarmScheduler.snooze(this, Prefs.snoozeMinutes(this));
            finishAlarm(true);
            return START_NOT_STICKY;
        }
        if (ACTION_SKIP_HYMN.equals(action)) {
            if (started && !finished && stage == S_HYMN) afterHymn();
            else if (!started) {
                safeStartForeground(buildRinging("Verse Alarm", null));
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        if (ACTION_REPLAY.equals(action) && started && !finished) {
            safeStartForeground(buildRinging("Today's reading", AlarmState.reference));
            replay();
            return START_NOT_STICKY;
        }
        if (started) {
            if (finished) { // a new start arrived while this instance was shutting down
                safeStartForeground(buildRinging("Stopping…", null));
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        started = true;
        listenOnly = ACTION_LISTEN.equals(action) || ACTION_REPLAY.equals(action);
        maxRounds = listenOnly ? 1 : Prefs.rounds(this);

        createChannels(this);
        safeStartForeground(buildRinging(listenOnly ? "Today's reading" : "Good morning", "Preparing today's devotion…"));

        PowerManager pm = getSystemService(PowerManager.class);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VerseAlarm:ringing");
        wakeLock.acquire(AUTO_STOP_MS + 60_000);

        AlarmState.reset();
        AlarmState.listenOnly = listenOnly;
        startVoice();
        if (listenOnly) {
            chimeDone = true;
        } else {
            ensureAudible();
            if (Prefs.vibrate(this)) vibrateOnce();
            playChime(Prefs.gentle(this) ? 0.35f : 1f, () -> {
                chimeDone = true;
                begin();
            });
        }
        new Thread(this::loadContent, "verse-loader").start();
        handler.postDelayed(autoStop, AUTO_STOP_MS);
        return START_NOT_STICKY;
    }

    // ------------------------------------------------------------------ Content

    private void loadContent() {
        try {
            if (!listenOnly) Library.refreshQuick(this);
            Reading.Today t = Reading.today(this);
            if (listenOnly) Reading.markActive(this); else Reading.markRang(this);
            String version = Prefs.version(this);
            ContentFetcher.VerseText kt = ContentFetcher.verseText(this, t.key, version);
            List<String> lines = null;
            if (t.isPassage() && Prefs.fullPassage(this)) {
                lines = new ArrayList<>();
                String v = Bible.isBundled(kt.version) ? kt.version : "KJV";
                for (int c : t.chapters) {
                    int first = Bible.chapterFirstVerse(this, c);
                    int count = Bible.chapterVerseCounts(this)[c];
                    lines.add("§" + Bible.spokenBookName(Bible.bookOfChapter(this, c).name) + ", chapter "
                            + Bible.chapterNumber(this, c) + ".");
                    lines.addAll(Bible.lines(this, v, first, first + count - 1));
                }
            }
            Hymns.Hymn h = (!listenOnly && Prefs.hymnMode(this) != 2) ? Hymns.next(this) : null;
            final List<String> passage = lines;
            handler.post(() -> {
                today = t;
                keyText = kt;
                passageLines = passage;
                hymn = h;
                contentReady = true;
                AlarmState.reference = t.key.reference();
                AlarmState.verseIndex = t.key.index;
                AlarmState.passage = t.isPassage() ? Reading.passageTitle(this, t.chapters) : null;
                AlarmState.versionCode = kt.version;
                AlarmState.text = kt.text;
                AlarmState.note = join(t.note, kt.note);
                AlarmState.partName = t.plan.emoji + " " + t.plan.name;
                AlarmState.status = Prefs.explain(this) ? "Preparing the explanation…" : null;
                AlarmState.changed();
                updateRinging(t.key.reference(), kt.text);
                begin();
            });
            String ex = Prefs.explain(this) ? Library.explanation(this, t.key) : null;
            handler.post(() -> {
                explanation = ex;
                explanationDone = true;
                AlarmState.explanation = ex;
                AlarmState.status = (Prefs.explain(this) && ex == null)
                        ? "The explanation for this verse isn't ready yet, or there's no internet right now."
                        : null;
                AlarmState.changed();
                maybeQueueClosing();
            });
        } catch (Exception e) {
            Log.e("VerseAlarm", "Loading content failed", e);
            handler.post(() -> {
                AlarmState.status = "Something went wrong loading today's reading.";
                AlarmState.changed();
                finishAlarm(false);
            });
        }
    }

    private static String join(String a, String b) {
        if (a == null) return b;
        if (b == null) return a;
        return a + "\n" + b;
    }

    // ------------------------------------------------------------------ Speech setup

    @Override
    public void onInit(int status) {
        handler.post(() -> {
            if (finished || tts == null) return;
            if (status != TextToSpeech.SUCCESS) {
                if (!triedDefaultEngine) { // the chosen voice app failed: fall back to the phone's default voice
                    triedDefaultEngine = true;
                    try {
                        tts.shutdown();
                    } catch (Exception ignored) {
                    }
                    tts = new TextToSpeech(this, this);
                    return;
                }
                ttsFailed = true;
                Log.w("VerseAlarm", "Text-to-speech is not available");
                begin();
                return;
            }
            String voiceName = Prefs.voice(this);
            boolean voiceSet = false;
            try {
                if (!voiceName.isEmpty() && tts.getVoices() != null) {
                    for (Voice v : tts.getVoices()) {
                        if (v.getName().equals(voiceName)) {
                            if (!v.isNetworkConnectionRequired() || online()) {
                                voiceSet = tts.setVoice(v) == TextToSpeech.SUCCESS;
                            }
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            if (!voiceSet) {
                int lang = tts.setLanguage(Locale.US);
                if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.ENGLISH);
                }
            }
            tts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            int style = Prefs.voiceStyle(this);
            tts.setSpeechRate(Prefs.rate(this) / 100f * Devotion.rateFactor(style));
            tts.setPitch(Devotion.pitch(style));
            pauseFactor = Devotion.pauseFactor(style);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { handler.post(() -> utteranceFinished(id)); }
                @Override public void onError(String id) { handler.post(() -> utteranceFinished(id)); }
            });
            ttsReady = true;
            begin();
        });
    }

    /** True if the phone has a working internet connection (for voices that need it). */
    private boolean online() {
        try {
            android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return false;
        }
    }

    /** Starts the chosen voice: a built-in Verse Alarm voice, another voice app, or the phone's default. */
    private void startVoice() {
        String engine = Prefs.engine(this);
        BuiltInVoices.Voice builtInVoice = "builtin".equals(engine) ? BuiltInVoices.selected(this) : null;
        if (builtInVoice != null) {
            int style = Prefs.voiceStyle(this);
            final float speed = Prefs.rate(this) / 100f * Devotion.rateFactor(style);
            pauseFactor = Devotion.pauseFactor(style);
            final BuiltInVoices.Voice v = builtInVoice;
            new Thread(() -> {
                BuiltInSpeaker sp = null;
                try {
                    sp = BuiltInSpeaker.create(getApplicationContext(), v, speed, true,
                            id -> handler.post(() -> utteranceFinished(id)));
                } catch (Throwable e) {
                    Log.w("VerseAlarm", "Built-in voice failed; using the phone's voice", e);
                }
                final BuiltInSpeaker ready = sp;
                handler.post(() -> {
                    if (finished) {
                        if (ready != null) new Thread(ready::shutdown).start();
                        return;
                    }
                    if (ready != null) {
                        builtin = ready;
                        ttsReady = true;
                        begin();
                    } else {
                        triedDefaultEngine = true;
                        tts = new TextToSpeech(this, this);
                    }
                });
            }, "voice-load").start();
            return;
        }
        boolean custom = !engine.isEmpty() && !"builtin".equals(engine);
        tts = custom ? new TextToSpeech(this, this, engine) : new TextToSpeech(this, this);
        triedDefaultEngine = !custom;
    }

    private void stopSpeech() {
        if (builtin != null) builtin.stop();
        if (tts != null) tts.stop();
    }

    private boolean canSpeak() { return builtin != null || (ttsReady && !ttsFailed && tts != null); }

    private void speak(String text) {
        if (!canSpeak() || text == null || text.trim().isEmpty()) return;
        pendingUtterances++;
        String id = "g" + generation + "_u" + (utteranceCounter++);
        if (builtin != null) builtin.speak(text.trim(), id);
        else tts.speak(text.trim(), TextToSpeech.QUEUE_ADD, null, id);
    }

    private void pause(long ms) {
        if (!canSpeak()) return;
        pendingUtterances++;
        String id = "g" + generation + "_u" + (utteranceCounter++);
        if (builtin != null) builtin.silence(Math.round(ms * pauseFactor), id);
        else tts.playSilentUtterance(Math.round(ms * pauseFactor), TextToSpeech.QUEUE_ADD, id);
    }

    private void utteranceFinished(String id) {
        if (finished || id == null || !id.startsWith("g" + generation + "_")) return;
        pendingUtterances = Math.max(0, pendingUtterances - 1);
        if (pendingUtterances == 0) onQueueEmpty();
    }

    /** If nothing was queued (e.g. no voice available), move on as if it had been spoken. */
    private boolean idlePosted;

    private void advanceIfIdle() {
        if (pendingUtterances == 0 && !idlePosted) {
            idlePosted = true;
            final int gen = generation;
            handler.post(() -> {
                idlePosted = false;
                if (gen == generation && pendingUtterances == 0) onQueueEmpty();
            });
        }
    }

    /** Everything queued has been spoken: move to the next stage. */
    private void onQueueEmpty() {
        if (finished) return;
        switch (stage) {
            case S_GREETING:
                startHymn();
                break;
            case S_HYMN:
                if (hymnFileToPlay != null) { // introduction spoken: now play the recording
                    File f = hymnFileToPlay;
                    hymnFileToPlay = null;
                    playHymnFile(f);
                } else if (player == null) {
                    afterHymn(); // the spoken hymn words have finished
                }
                break;
            case S_READING:
                if (closingQueued) {
                    stage = S_ROUNDS;
                    round = 1;
                    scheduleNextRound();
                }
                break;
            case S_ROUNDS:
                scheduleNextRound();
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ The devotion

    /** Starts once the chime has played, the reading is loaded and the voice is ready. */
    private void begin() {
        if (finished || stage != S_WAITING || !chimeDone || !contentReady || (!ttsReady && !ttsFailed)) return;
        if (listenOnly) {
            speakReading();
            return;
        }
        stage = S_GREETING;
        speak(Devotion.greeting(Prefs.name(this)));
        pause(700);
        if (today.note != null) {
            speak(today.note);
            pause(600);
        }
        advanceIfIdle();
    }

    private void startHymn() {
        stage = S_HYMN;
        if (Prefs.hymnMode(this) == 2) {
            afterHymn();
            return;
        }
        File f = Hymns.file(this, hymn);
        if (f != null) {
            hymnFileToPlay = f;
            speak(Devotion.pick(Devotion.HYMN_INTROS, random) + " " + hymn.title + ".");
            pause(400);
            advanceIfIdle();
        } else {
            String[] h = Hymns.randomBuiltIn(random);
            AlarmState.hymnTitle = h[0];
            AlarmState.changed();
            speak(Devotion.pick(Devotion.HYMN_INTROS, random) + " Let us sing, " + h[0] + ".");
            pause(800);
            for (String line : h[1].split("(?<=[;!?.])\\s+")) {
                speak(line);
                pause(350);
            }
            pause(800);
            advanceIfIdle();
        }
    }

    private void playHymnFile(File file) {
        if (finished || stage != S_HYMN) return;
        AlarmState.hymnTitle = hymn.title;
        AlarmState.changed();
        updateRinging("🎵 " + hymn.title, "Morning hymn");
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            player.setDataSource(file.getAbsolutePath());
            player.setOnCompletionListener(mp -> handler.post(this::afterHymn));
            player.setOnErrorListener((mp, what, extra) -> {
                handler.post(this::afterHymn);
                return true;
            });
            player.prepare();
            player.start();
            int mode = Prefs.hymnMode(this);
            if (mode == 1 || mode == 3) {
                hymnLimit = this::fadeOutHymn;
                handler.postDelayed(hymnLimit, mode == 1 ? TWO_MINUTES_MS : ONE_MINUTE_MS);
            }
        } catch (Exception e) {
            Log.w("VerseAlarm", "Hymn failed", e);
            afterHymn();
        }
    }

    private void fadeOutHymn() {
        final int[] step = {10};
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (finished || stage != S_HYMN || player == null) return;
                step[0]--;
                float v = Math.max(0f, step[0] / 10f);
                try {
                    player.setVolume(v, v);
                } catch (Exception ignored) {
                }
                if (step[0] <= 0) afterHymn();
                else handler.postDelayed(this, 400);
            }
        });
    }

    private void afterHymn() {
        if (finished || stage != S_HYMN) return;
        if (hymnLimit != null) handler.removeCallbacks(hymnLimit);
        releasePlayer();
        hymnFileToPlay = null;
        generation++;                    // forget anything still being said about the hymn
        stopSpeech();
        final Hymns.Hymn played = hymn;
        if (played != null && Hymns.file(this, played) != null) {
            new Thread(() -> {
                Hymns.markPlayed(getApplicationContext(), played);
                Hymns.prefetchNext(getApplicationContext());
            }).start();
        }
        AlarmState.hymnTitle = null;
        AlarmState.changed();
        if (today != null && keyText != null) updateRinging(today.key.reference(), keyText.text);
        pendingUtterances = 0;
        pause(500);
        speakReading();
    }

    private void speakReading() {
        stage = S_READING;
        readingQueued = true;
        if (keyText.note != null) {
            speak("I couldn't load the " + Versions.name(Prefs.version(this)) + ", so here is the King James Version.");
        }
        String version = Versions.name(keyText.version);
        if (today.isPassage()) {
            speak("Today's reading is " + Reading.spokenPassage(this, today.chapters) + ".");
            pause(600);
            if (passageLines != null) {
                for (String line : passageLines) {
                    if (line.startsWith("§")) {
                        pause(500);
                        speak(line.substring(1));
                        pause(400);
                    } else if (!line.isEmpty()) {
                        speak(line);
                    }
                }
                pause(900);
                speak("Today's key verse is " + today.key.spokenReference() + ".");
            } else {
                speak("Here is today's key verse, from " + today.key.spokenReference() + ", in the " + version + ".");
            }
        } else {
            speak("Today's verse is " + today.key.spokenReference() + ", from the " + version + ".");
        }
        pause(700);
        speak(keyText.text);
        pause(1200);
        maybeQueueClosing();
        advanceIfIdle();
    }

    /** The explanation (if ready) and the prayer section, queued after the reading. */
    private void maybeQueueClosing() {
        if (finished || !readingQueued || closingQueued || !explanationDone) return;
        closingQueued = true;
        String prayerLine = null;
        if (explanation != null) {
            speak("Here is what this word means for you today.");
            pause(600);
            for (String line : explanation.split("\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                if (s.startsWith("Prayer:")) {
                    prayerLine = s.substring("Prayer:".length()).trim();
                    continue;
                }
                s = s.replaceFirst("^Impact today:", "Impact for today.")
                        .replaceFirst("^Context:", "Context.")
                        .replaceFirst("^Meaning:", "Meaning.");
                speak(s);
                pause(700);
            }
        }
        if (Prefs.prayer(this)) {
            pause(500);
            speak("Now, let us pray.");
            pause(600);
            speak(Devotion.pick(Devotion.PRAYER_ENCOURAGEMENTS, random));
            pause(1500);
            speak(prayerLine != null && !prayerLine.isEmpty() ? prayerLine : Devotion.pick(Devotion.GENERIC_PRAYERS, random));
            pause(500);
            speak(Devotion.pick(Devotion.CLOSINGS, random));
            pause(700);
        }
        String name = Prefs.name(this);
        speak("Have a blessed day" + (name.isEmpty() ? "." : ", " + name + "."));
        if (pendingUtterances == 0) advanceIfIdle();
    }

    /** Reads the reading again from the start, without chime, greeting or hymn. */
    private void replay() {
        chimeDone = true; // stopping the chime below means its finish callback won't run
        handler.removeCallbacks(autoStop);
        if (nextRound != null) handler.removeCallbacks(nextRound);
        if (hymnLimit != null) handler.removeCallbacks(hymnLimit);
        handler.postDelayed(autoStop, AUTO_STOP_MS);
        releasePlayer();
        hymnFileToPlay = null;
        generation++;
        stopSpeech();
        pendingUtterances = 0;
        AlarmState.hymnTitle = null;
        AlarmState.ringing = true;
        AlarmState.changed();
        if (stage == S_WAITING || !contentReady || (!ttsReady && !ttsFailed)) {
            listenOnly = true;     // begin() will read it (without greeting or hymn) once ready
            stage = S_WAITING;
            begin();
            return;
        }
        stage = S_READING;
        readingQueued = false;
        closingQueued = false;
        maxRounds = Math.max(maxRounds, 1);
        speakReading();
    }

    private void scheduleNextRound() {
        if (finished) return;
        if (round >= maxRounds) {
            finishAlarm(false);
            return;
        }
        nextRound = () -> {
            if (finished) return;
            round++;
            playChime(1f, () -> {
                if (finished) return;
                speak("Today's verse: " + today.key.spokenReference() + ".");
                pause(500);
                speak(keyText.text);
                advanceIfIdle();
            });
        };
        handler.postDelayed(nextRound, ROUND_GAP_MS);
    }

    // ------------------------------------------------------------------ Sound

    private void playChime(float volume, Runnable onDone) {
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            AssetFileDescriptor afd = getResources().openRawResourceFd(R.raw.chime);
            player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            player.setVolume(volume, volume);
            player.setOnCompletionListener(mp -> handler.post(onDone));
            player.prepare();
            player.start();
        } catch (Exception e) {
            Log.w("VerseAlarm", "Chime failed", e);
            handler.post(onDone);
        }
    }

    /** If the alarm volume is at zero the alarm would be silent, so bring it up to half. */
    private void ensureAudible() {
        AudioManager am = getSystemService(AudioManager.class);
        int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        if (am.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            try {
                am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, max / 2), 0);
            } catch (SecurityException ignored) {
                // Do Not Disturb can block volume changes.
            }
        }
    }

    private void vibrateOnce() {
        try {
            Vibrator v = getSystemService(Vibrator.class);
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createWaveform(new long[]{0, 400, 300, 400}, -1));
            }
        } catch (Exception ignored) {
        }
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            player.release();
            player = null;
        }
    }

    // ------------------------------------------------------------------ Finish

    private void finishAlarm(boolean snoozed) {
        if (finished) {
            stopSelf();
            return;
        }
        finished = true;
        handler.removeCallbacksAndMessages(null);
        releasePlayer();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        if (builtin != null) {
            final BuiltInSpeaker b = builtin;
            builtin = null;
            new Thread(b::shutdown, "voice-close").start();
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();

        AlarmState.ringing = false;
        AlarmState.hymnTitle = null;
        AlarmState.changed();
        stopForeground(STOP_FOREGROUND_REMOVE);

        NotificationManager nm = getSystemService(NotificationManager.class);
        if (snoozed) {
            String at = DateFormat.getTimeInstance(DateFormat.SHORT)
                    .format(new Date(System.currentTimeMillis() + Prefs.snoozeMinutes(this) * 60_000L));
            nm.notify(NOTIF_SUMMARY, infoNotification("Snoozed until " + at, "Your devotion will play again then."));
        } else if (today != null && keyText != null && !listenOnly) {
            String title = today.isPassage()
                    ? "📖 Today: " + Reading.passageTitle(this, today.chapters)
                    : "📖 " + today.key.reference();
            nm.notify(NOTIF_SUMMARY, infoNotification(title, "“" + keyText.text + "” — " + today.key.reference()));
        }
        // get tomorrow's hymn ready
        final Context app = getApplicationContext();
        new Thread(() -> Hymns.refresh(app, false)).start();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (!finished) finishAlarm(false);
        super.onDestroy();
    }

    // ------------------------------------------------------------------ Notifications

    public static void createChannels(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        NotificationChannel alarm = new NotificationChannel(CHANNEL_ALARM, "Alarm ringing", NotificationManager.IMPORTANCE_HIGH);
        alarm.setDescription("Shows while the morning devotion is playing");
        alarm.setSound(null, null);
        alarm.enableVibration(false);
        alarm.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        alarm.setBypassDnd(true);
        nm.createNotificationChannel(alarm);
        NotificationChannel info = new NotificationChannel(CHANNEL_INFO, "Today's verse", NotificationManager.IMPORTANCE_DEFAULT);
        info.setDescription("Today's reading after the alarm has finished");
        info.setSound(null, null);
        nm.createNotificationChannel(info);
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_RINGING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_RINGING, n);
        }
    }

    /** Stop/Snooze can start a fresh service instance; Android requires startForeground() but may refuse it. */
    private void safeStartForeground(Notification n) {
        try {
            startForegroundCompat(n);
        } catch (Exception e) {
            Log.w("VerseAlarm", "startForeground refused", e);
        }
    }

    private Notification buildRinging(String title, String text) {
        createChannels(this);
        Intent full = new Intent(this, AlarmActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent fullPi = PendingIntent.getActivity(this, 200, full,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Icon icon = Icon.createWithResource(this, R.drawable.ic_stat_cross);
        Notification.Builder b = new Notification.Builder(this, CHANNEL_ALARM)
                .setSmallIcon(R.drawable.ic_stat_cross)
                .setColor(Theme.BLUE)
                .setContentTitle(title)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setContentIntent(fullPi)
                .addAction(new Notification.Action.Builder(icon, "Stop", servicePi(ACTION_STOP, 201)).build());
        if (!listenOnly) {
            b.setFullScreenIntent(fullPi, true);
            b.addAction(new Notification.Action.Builder(icon, "Snooze " + Prefs.snoozeMinutes(this) + " min",
                    servicePi(ACTION_SNOOZE, 202)).build());
        }
        if (text != null) {
            b.setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text));
        }
        return b.build();
    }

    private void updateRinging(String title, String text) {
        if (finished) return;
        getSystemService(NotificationManager.class).notify(NOTIF_RINGING, buildRinging(title, text));
    }

    private Notification infoNotification(String title, String text) {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, 203, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_INFO)
                .setSmallIcon(R.drawable.ic_stat_cross)
                .setColor(Theme.BLUE)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
    }

    private PendingIntent servicePi(String action, int requestCode) {
        Intent i = new Intent(this, AlarmService.class).setAction(action);
        return PendingIntent.getService(this, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
