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

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Rings the alarm: a soft chime, then today's reading read aloud (the key verse, or the whole passage),
 * the explanation and a prayer. Repeats the chime and key verse a few times, then stops on its own.
 * ACTION_LISTEN reads without the chime (the Listen button); ACTION_REPLAY reads it all again.
 */
public class AlarmService extends Service implements TextToSpeech.OnInitListener {
    public static final String ACTION_START = "com.danielokedara.versealarm.START";
    public static final String ACTION_LISTEN = "com.danielokedara.versealarm.LISTEN";
    public static final String ACTION_REPLAY = "com.danielokedara.versealarm.REPLAY";
    public static final String ACTION_STOP = "com.danielokedara.versealarm.STOP";
    public static final String ACTION_SNOOZE = "com.danielokedara.versealarm.SNOOZE";

    public static final String CHANNEL_ALARM = "verse_alarm_ringing";
    public static final String CHANNEL_INFO = "verse_alarm_info";
    private static final int NOTIF_RINGING = 1;
    private static final int NOTIF_SUMMARY = 2;
    private static final long ROUND_GAP_MS = 30_000;
    private static final long AUTO_STOP_MS = 15 * 60_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoStop = () -> finishAlarm(false);
    private Runnable nextRound;
    private MediaPlayer player;
    private TextToSpeech tts;
    private PowerManager.WakeLock wakeLock;

    private boolean started, finished, listenOnly;
    private boolean ttsReady, ttsFailed, chimeDone, contentReady;
    private boolean explanationDone, mainSpoken, explanationSpoken;
    private int round = 0;
    private int maxRounds = 3;
    private int pendingUtterances = 0;
    private int utteranceCounter = 0;
    private int generation = 0;

    private Reading.Today today;
    private ContentFetcher.VerseText keyText;
    private List<String> passageLines;    // full passage text, or null
    private String explanation;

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
        safeStartForeground(buildRinging(listenOnly ? "Today's reading" : "Good morning", "Preparing today's reading…"));

        PowerManager pm = getSystemService(PowerManager.class);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VerseAlarm:ringing");
        wakeLock.acquire(AUTO_STOP_MS + 60_000);

        AlarmState.reset();
        AlarmState.listenOnly = listenOnly;
        tts = new TextToSpeech(this, this);
        if (listenOnly) {
            chimeDone = true;
        } else {
            ensureAudible();
            if (Prefs.vibrate(this)) vibrateOnce();
            playChime(Prefs.gentle(this) ? 0.35f : 1f, () -> {
                chimeDone = true;
                maybeSpeakMain();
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
                String v = kt.version;
                for (int c : t.chapters) {
                    int first = Bible.chapterFirstVerse(this, c);
                    int count = Bible.chapterVerseCounts(this)[c];
                    lines.add("§" + Bible.spokenBookName(Bible.bookOfChapter(this, c).name) + ", chapter "
                            + Bible.chapterNumber(this, c) + ".");
                    lines.addAll(Bible.isBundled(v) ? Bible.lines(this, v, first, first + count - 1)
                            : Bible.lines(this, "KJV", first, first + count - 1));
                }
            }
            final List<String> passage = lines;
            handler.post(() -> {
                today = t;
                keyText = kt;
                passageLines = passage;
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
                maybeSpeakMain();
            });
            String ex = Prefs.explain(this) ? Library.explanation(this, t.key) : null;
            handler.post(() -> {
                explanation = ex;
                explanationDone = true;
                AlarmState.explanation = ex;
                AlarmState.status = (Prefs.explain(this) && ex == null)
                        ? "The explanation for this verse isn't ready yet. Explanations are still being written "
                        + "for some parts of the Bible, or there's no internet right now."
                        : null;
                AlarmState.changed();
                maybeSpeakExplanation();
            });
        } catch (Exception e) {
            Log.e("VerseAlarm", "Loading content failed", e);
            handler.post(() -> {
                explanationDone = true;
                explanationSpoken = true;
                mainSpoken = true;
                round = maxRounds;
                AlarmState.status = "Something went wrong loading today's reading.";
                AlarmState.changed();
                onSpeechFinished();
            });
        }
    }

    private static String join(String a, String b) {
        if (a == null) return b;
        if (b == null) return a;
        return a + "\n" + b;
    }

    // ------------------------------------------------------------------ Speech

    @Override
    public void onInit(int status) {
        handler.post(() -> {
            if (finished || tts == null) return;
            if (status != TextToSpeech.SUCCESS) {
                ttsFailed = true;
                Log.w("VerseAlarm", "Text-to-speech is not available");
                maybeSpeakMain();
                return;
            }
            String voiceName = Prefs.voice(this);
            boolean voiceSet = false;
            try {
                if (!voiceName.isEmpty() && tts.getVoices() != null) {
                    for (Voice v : tts.getVoices()) {
                        if (v.getName().equals(voiceName)) {
                            voiceSet = tts.setVoice(v) == TextToSpeech.SUCCESS;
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
            tts.setSpeechRate(Prefs.rate(this) / 100f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { handler.post(() -> utteranceFinished(id)); }
                @Override public void onError(String id) { handler.post(() -> utteranceFinished(id)); }
            });
            ttsReady = true;
            maybeSpeakMain();
        });
    }

    private void maybeSpeakMain() {
        if (finished || mainSpoken || !chimeDone || !contentReady) return;
        if (ttsFailed) {
            mainSpoken = true;
            round = 1;
            onSpeechFinished();
            return;
        }
        if (!ttsReady) return;
        mainSpoken = true;
        round = 1;
        String name = Prefs.name(this);
        String hello = listenOnly ? "" : "Good morning" + (name.isEmpty() ? "." : ", " + name + ".");
        if (!listenOnly && today.note != null) {
            speak(hello + " " + today.note);
            hello = "";
            pause(500);
        }
        if (keyText.note != null) {
            speak("I couldn't load the " + Versions.name(Prefs.version(this)) + ", so here is the King James Version.");
        }
        String version = Versions.name(keyText.version);
        if (today.isPassage()) {
            speak(hello + " Today's reading is " + Reading.spokenPassage(this, today.chapters) + ".");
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
            speak(hello + " Today's verse is " + today.key.spokenReference() + ", from the " + version + ".");
        }
        pause(700);
        speak(keyText.text);
        pause(1200);
        if (explanationDone) maybeSpeakExplanation();
    }

    private void maybeSpeakExplanation() {
        if (finished || !mainSpoken || explanationSpoken || !explanationDone) return;
        explanationSpoken = true;
        if (explanation == null || !ttsReady) {
            if (pendingUtterances == 0) onSpeechFinished();
            return;
        }
        speak("Here is what this word means for you today.");
        pause(600);
        for (String line : explanation.split("\n")) {
            String s = line.trim();
            if (s.isEmpty()) continue;
            s = s.replaceFirst("^Impact today:", "Impact for today.")
                    .replaceFirst("^Context:", "Context.")
                    .replaceFirst("^Meaning:", "Meaning.")
                    .replaceFirst("^Prayer:", "Let's pray.");
            speak(s);
            pause(700);
        }
        speak("Amen. Have a blessed day.");
    }

    /** Reads everything again from the start, without the chime. */
    private void replay() {
        handler.removeCallbacks(autoStop);
        if (nextRound != null) handler.removeCallbacks(nextRound);
        handler.postDelayed(autoStop, AUTO_STOP_MS);
        releasePlayer();
        if (tts != null) tts.stop();
        pendingUtterances = 0;
        chimeDone = true;
        mainSpoken = false;
        explanationSpoken = false;
        round = 0;
        listenOnly = true; // skip the greeting on replay
        generation++;      // ignore "finished" callbacks from the speech we just stopped
        maxRounds = Math.max(maxRounds, 1);
        AlarmState.ringing = true;
        AlarmState.changed();
        maybeSpeakMain();
    }

    private void speak(String text) {
        if (tts == null || text == null || text.trim().isEmpty()) return;
        pendingUtterances++;
        tts.speak(text.trim(), TextToSpeech.QUEUE_ADD, null, "g" + generation + "_u" + (utteranceCounter++));
    }

    private void pause(long ms) {
        if (tts == null) return;
        pendingUtterances++;
        tts.playSilentUtterance(ms, TextToSpeech.QUEUE_ADD, "g" + generation + "_u" + (utteranceCounter++));
    }

    private void utteranceFinished(String id) {
        if (finished || id == null || !id.startsWith("g" + generation + "_")) return;
        pendingUtterances = Math.max(0, pendingUtterances - 1);
        if (pendingUtterances == 0) onSpeechFinished();
    }

    /** Called when everything queued so far has been read. */
    private void onSpeechFinished() {
        if (finished) return;
        if (round == 1 && Prefs.explain(this) && !explanationSpoken) return; // still waiting for the explanation
        if (round >= maxRounds) {
            finishAlarm(false);
            return;
        }
        nextRound = () -> {
            if (finished) return;
            round++;
            playChime(1f, () -> {
                if (finished) return;
                if (ttsReady && keyText != null) {
                    speak("Today's verse: " + today.key.spokenReference() + ".");
                    pause(500);
                    speak(keyText.text);
                } else {
                    onSpeechFinished();
                }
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
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();

        AlarmState.ringing = false;
        AlarmState.changed();
        stopForeground(STOP_FOREGROUND_REMOVE);

        NotificationManager nm = getSystemService(NotificationManager.class);
        if (snoozed) {
            String at = DateFormat.getTimeInstance(DateFormat.SHORT)
                    .format(new Date(System.currentTimeMillis() + Prefs.snoozeMinutes(this) * 60_000L));
            nm.notify(NOTIF_SUMMARY, infoNotification("Snoozed until " + at, "Your reading will play again then."));
        } else if (today != null && keyText != null && !listenOnly) {
            String title = today.isPassage()
                    ? "📖 Today: " + Reading.passageTitle(this, today.chapters)
                    : "📖 " + today.key.reference();
            nm.notify(NOTIF_SUMMARY, infoNotification(title, "“" + keyText.text + "” — " + today.key.reference()));
        }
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
        alarm.setDescription("Shows while the verse alarm is ringing");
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
