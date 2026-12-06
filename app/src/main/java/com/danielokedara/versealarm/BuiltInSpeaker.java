package com.danielokedara.versealarm;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Speaks with a built-in voice. Text is turned into audio on one thread (a sentence ahead) while another
 * thread plays it, so there are no long gaps. {@link Listener#onDone} is called as each item finishes.
 */
public final class BuiltInSpeaker {
    public interface Listener {
        void onDone(String id);
    }

    private static final class Item {
        final String text, id;
        final long silenceMs;
        final int token;
        float[] audio;

        Item(String text, String id, long silenceMs, int token) {
            this.text = text;
            this.id = id;
            this.silenceMs = silenceMs;
            this.token = token;
        }
    }

    private final OfflineTts tts;
    private final AudioTrack track;
    private final int sampleRate;
    private final int sid;
    private final float speed;
    private final Listener listener;
    private final LinkedBlockingQueue<Item> toGenerate = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<Item> toPlay = new LinkedBlockingQueue<>(3);
    private final Thread generator, player;
    private volatile int token = 0;
    private volatile boolean closed;
    private volatile boolean busy;
    private long framesWritten = 0;

    /** Loads the voice (takes a second or two). Call off the main thread. */
    private static boolean libLoaded;

    /** Loads the engine from the app's own libraries (the desktop loader in sherpa-onnx doesn't suit Android). */
    private static synchronized void loadEngine() {
        if (libLoaded) return;
        com.k2fsa.sherpa.onnx.LibraryLoader.setAutoLoadEnabled(false);
        System.loadLibrary("sherpa-onnx-jni");
        libLoaded = true;
    }

    public static BuiltInSpeaker create(Context ctx, BuiltInVoices.Voice v, float speed, boolean alarm, Listener l) {
        loadEngine();
        OfflineTtsVitsModelConfig vits = OfflineTtsVitsModelConfig.builder()
                .setModel(BuiltInVoices.model(ctx, v).getAbsolutePath())
                .setTokens(BuiltInVoices.tokens(ctx, v).getAbsolutePath())
                .setDataDir(BuiltInVoices.espeakDir(ctx).getAbsolutePath())
                .build();
        OfflineTtsModelConfig model = OfflineTtsModelConfig.builder()
                .setVits(vits)
                .setNumThreads(2)
                .setDebug(false)
                .setProvider("cpu")
                .build();
        OfflineTtsConfig config = OfflineTtsConfig.builder().setModel(model).build();
        return new BuiltInSpeaker(new OfflineTts(config), v.sid, speed, alarm, l);
    }

    private BuiltInSpeaker(OfflineTts tts, int sid, float speed, boolean alarm, Listener listener) {
        this.tts = tts;
        this.sid = Math.max(0, Math.min(sid, Math.max(0, tts.getNumSpeakers() - 1)));
        this.speed = Math.max(0.5f, Math.min(2f, speed));
        this.listener = listener;
        this.sampleRate = tts.getSampleRate();
        int min = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT);
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(alarm ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(Math.max(min, sampleRate * 4 / 2))
                .build();
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            try {
                track.setStartThresholdInFrames(Math.max(1, sampleRate / 50)); // start playing almost at once
            } catch (Exception ignored) {
            }
        }
        track.play();
        generator = new Thread(this::generateLoop, "voice-generate");
        player = new Thread(this::playLoop, "voice-play");
        generator.start();
        player.start();
    }

    public void speak(String text, String id) {
        if (!closed) toGenerate.add(new Item(text, id, 0, token));
    }

    public void silence(long ms, String id) {
        if (!closed) toGenerate.add(new Item(null, id, ms, token));
    }

    public boolean isSpeaking() {
        return busy || !toGenerate.isEmpty() || !toPlay.isEmpty();
    }

    /** Drops everything queued and stops the current sentence. */
    public void stop() {
        token++;
        toGenerate.clear();
        toPlay.clear();
        synchronized (track) {
            try {
                track.pause();
                track.flush();
                framesWritten = 0;
                track.play();
            } catch (Exception ignored) {
            }
        }
    }

    public void shutdown() {
        if (closed) return;
        closed = true;
        stop();
        generator.interrupt();
        player.interrupt();
        try {
            generator.join(); // let any sentence being generated finish before freeing the engine (runs off the main thread)
            player.join(3000);
        } catch (InterruptedException ignored) {
        }
        try {
            track.release();
        } catch (Exception ignored) {
        }
        try {
            tts.release();
        } catch (Exception ignored) {
        }
    }

    private void generateLoop() {
        try {
            while (!closed) {
                Item item = toGenerate.take();
                if (item.token != token) continue;
                if (item.text != null) {
                    try {
                        GeneratedAudio a = tts.generate(item.text, sid, speed);
                        float[] s = a.getSamples();
                        float[] padded = new float[s.length + sampleRate / 7]; // ~150 ms of silence after each sentence
                        System.arraycopy(s, 0, padded, 0, s.length);
                        item.audio = padded;
                    } catch (Exception e) {
                        Log.w("VerseAlarm", "Voice failed on: " + item.text, e);
                        item.audio = new float[0];
                    }
                } else {
                    item.audio = new float[(int) (sampleRate * item.silenceMs / 1000)];
                }
                if (item.token != token) continue;
                while (!closed && item.token == token && !toPlay.offer(item, 200, TimeUnit.MILLISECONDS)) {
                    // wait for the player to catch up
                }
            }
        } catch (InterruptedException ignored) {
        }
    }

    private void playLoop() {
        try {
            while (!closed) {
                Item item = toPlay.take();
                if (item.token != token) continue;
                busy = true;
                float[] a = item.audio;
                int pos = 0;
                while (pos < a.length && item.token == token && !closed) {
                    int n = Math.min(4096, a.length - pos);
                    int w = track.write(a, pos, n, AudioTrack.WRITE_BLOCKING);
                    if (w <= 0) break;
                    pos += w;
                    synchronized (track) {
                        framesWritten += w;
                    }
                }
                // wait until it has actually been heard (with a deadline, in case the track hasn't started)
                long deadline = System.currentTimeMillis() + 1000L * a.length / sampleRate + 400;
                while (item.token == token && !closed && System.currentTimeMillis() < deadline) {
                    synchronized (track) {
                        long head = track.getPlaybackHeadPosition() & 0xFFFFFFFFL;
                        if (head + sampleRate / 20 >= framesWritten) break;
                    }
                    Thread.sleep(25);
                }
                busy = false;
                if (item.token == token && !closed && listener != null) listener.onDone(item.id);
            }
        } catch (InterruptedException ignored) {
        } catch (Exception e) {
            Log.w("VerseAlarm", "Voice playback stopped", e);
        }
    }
}
