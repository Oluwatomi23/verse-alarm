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
import android.util.Log;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Rings the alarm: soft chime, then reads today's verse (and the explanation and prayer) aloud.
 * Repeats the chime and verse up to 3 times, then stops on its own.
 */
public class AlarmService extends Service implements TextToSpeech.OnInitListener {
    public static final String ACTION_START = "com.danielokedara.versealarm.START";
    public static final String ACTION_STOP = "com.danielokedara.versealarm.STOP";
    public static final String ACTION_SNOOZE = "com.danielokedara.versealarm.SNOOZE";

    public static final String CHANNEL_ALARM = "verse_alarm_ringing";
    public static final String CHANNEL_INFO = "verse_alarm_info";
    private static final int NOTIF_RINGING = 1;
    private static final int NOTIF_SUMMARY = 2;
    private static final int SNOOZE_MINUTES = 10;
    private static final int MAX_ROUNDS = 3;
    private static final long ROUND_GAP_MS = 30_000;
    private static final long AUTO_STOP_MS = 10 * 60_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private TextToSpeech tts;
    private PowerManager.WakeLock wakeLock;

    private boolean started, finished;
    private boolean ttsReady, ttsFailed, chimeDone, contentReady;
    private boolean explanationDone, verseSpoken, explanationSpoken;
    private int round = 0;
    private int pendingUtterances = 0;
    private int utteranceCounter = 0;

    private Bible.Verse verse;
    private ContentFetcher.VerseText verseText;
    private String explanation;
    private String planNote;

    private static String join(String a, String b) {
        if (a == null) return b;
        if (b == null) return a;
        return a + "\n" + b;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            safeStartForeground(buildRinging("Stopping…", null));
            finishAlarm(false);
            return START_NOT_STICKY;
        }
        if (ACTION_SNOOZE.equals(action)) {
            safeStartForeground(buildRinging("Snoozing…", null));
            AlarmScheduler.snooze(this, SNOOZE_MINUTES);
            finishAlarm(true);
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

        createChannels(this);
        startForegroundCompat(buildRinging("Good morning", "Preparing today's verse…"));

        PowerManager pm = getSystemService(PowerManager.class);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VerseAlarm:ringing");
        wakeLock.acquire(AUTO_STOP_MS + 60_000);

        AlarmState.reset();
        ensureAudible();
        vibrateOnce();
        tts = new TextToSpeech(this, this);
        playChime(() -> {
            chimeDone = true;
            maybeSpeakVerse();
        });
        new Thread(this::loadContent, "verse-loader").start();
        handler.postDelayed(() -> finishAlarm(false), AUTO_STOP_MS);
        return START_NOT_STICKY;
    }

    // ------------------------------------------------------------------ Content

    private void loadContent() {
        try {
            if (!VerseOfDay.pickedToday(this)) Library.refreshQuick(this);
            Bible.Verse v = VerseOfDay.today(this);
            VerseOfDay.markRang(this);
            String note = VerseOfDay.todayNote(this);
            String partName = VerseOfDay.todayPlanName(this);
            ContentFetcher.VerseText vt = ContentFetcher.verseText(this, v, Prefs.version(this));
            handler.post(() -> {
                verse = v;
                verseText = vt;
                planNote = note;
                contentReady = true;
                AlarmState.reference = v.reference();
                AlarmState.versionCode = vt.version;
                AlarmState.text = vt.text;
                AlarmState.note = join(note, vt.note);
                AlarmState.partName = partName;
                AlarmState.status = Prefs.explain(this) ? "Preparing the explanation…" : null;
                AlarmState.changed();
                updateRinging(v.reference(), vt.text);
                maybeSpeakVerse();
            });
            String ex = Prefs.explain(this) ? Library.explanation(this, v) : null;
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
                verseSpoken = true;
                round = MAX_ROUNDS;
                AlarmState.status = "Something went wrong loading today's verse.";
                AlarmState.changed();
                onSpeechFinished();
            });
        }
    }

    // ------------------------------------------------------------------ Speech

    @Override
    public void onInit(int status) {
        handler.post(() -> {
            if (finished || tts == null) return;
            if (status != TextToSpeech.SUCCESS) {
                ttsFailed = true;
                Log.w("VerseAlarm", "Text-to-speech is not available");
                maybeSpeakVerse();
                return;
            }
            int lang = tts.setLanguage(Locale.US);
            if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.ENGLISH);
            }
            tts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            tts.setSpeechRate(Prefs.rate(this) / 100f);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { handler.post(AlarmService.this::utteranceFinished); }
                @Override public void onError(String id) { handler.post(AlarmService.this::utteranceFinished); }
            });
            ttsReady = true;
            maybeSpeakVerse();
        });
    }

    private void maybeSpeakVerse() {
        if (finished || verseSpoken || !chimeDone || !contentReady) return;
        if (ttsFailed) {
            verseSpoken = true;
            round = 1;
            onSpeechFinished();
            return;
        }
        if (!ttsReady) return;
        verseSpoken = true;
        round = 1;
        if (verseText.note != null) {
            speak("I couldn't load the " + Versions.name(Prefs.version(this)) + " this morning, so here is the King James Version.");
        }
        if (planNote != null) {
            speak("Good morning. " + planNote);
            pause(500);
            speak("Today's verse is " + verse.spokenReference() + ", from the " + Versions.name(verseText.version) + ".");
        } else {
            speak("Good morning. Today's verse is " + verse.spokenReference() + ", from the " + Versions.name(verseText.version) + ".");
        }
        pause(700);
        speak(verseText.text);
        pause(1200);
        if (explanationDone) maybeSpeakExplanation();
    }

    private void maybeSpeakExplanation() {
        if (finished || !verseSpoken || explanationSpoken || !explanationDone) return;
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

    private void speak(String text) {
        if (tts == null) return;
        pendingUtterances++;
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "u" + (utteranceCounter++));
    }

    private void pause(long ms) {
        if (tts == null) return;
        pendingUtterances++;
        tts.playSilentUtterance(ms, TextToSpeech.QUEUE_ADD, "u" + (utteranceCounter++));
    }

    private void utteranceFinished() {
        if (finished) return;
        pendingUtterances = Math.max(0, pendingUtterances - 1);
        if (pendingUtterances == 0) onSpeechFinished();
    }

    /** Called when everything queued so far has been read. */
    private void onSpeechFinished() {
        if (finished) return;
        if (round == 1 && Prefs.explain(this) && !explanationSpoken) return; // still waiting for the explanation
        if (round >= MAX_ROUNDS) {
            finishAlarm(false);
            return;
        }
        handler.postDelayed(() -> {
            if (finished) return;
            round++;
            playChime(() -> {
                if (finished) return;
                if (ttsReady && verseText != null) {
                    speak("Today's verse: " + verse.spokenReference() + ".");
                    pause(500);
                    speak(verseText.text);
                } else {
                    onSpeechFinished();
                }
            });
        }, ROUND_GAP_MS);
    }

    // ------------------------------------------------------------------ Sound

    private void playChime(Runnable onDone) {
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
                    .format(new Date(System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L));
            nm.notify(NOTIF_SUMMARY, infoNotification("Snoozed until " + at, "Your verse will play again then."));
        } else if (verse != null && verseText != null) {
            nm.notify(NOTIF_SUMMARY, infoNotification(verse.reference() + " (" + verseText.version + ")", verseText.text));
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
        info.setDescription("The verse after the alarm has finished");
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
                .setContentTitle(title)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setContentIntent(fullPi)
                .setFullScreenIntent(fullPi, true)
                .addAction(new Notification.Action.Builder(icon, "Stop", servicePi(ACTION_STOP, 201)).build())
                .addAction(new Notification.Action.Builder(icon, "Snooze " + SNOOZE_MINUTES + " min", servicePi(ACTION_SNOOZE, 202)).build());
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
