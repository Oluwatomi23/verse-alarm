package com.danielokedara.versealarm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Feeds the voice one sentence at a time, so nothing gets skipped.
 *
 * Earlier the whole devotion was handed to the voice at once; if the voice app hiccupped on one sentence
 * (an error, or it simply never answered), that sentence was lost or the alarm stalled. Now each sentence
 * is checked off only when the voice says it has finished it. If it reports an error or goes quiet for too
 * long, the same sentence is tried again (after switching to a safe offline voice), so the order is kept
 * and nothing is missed. Pauses are timed here rather than by the voice app.
 *
 * Everything runs on one thread (the main thread in the app).
 */
final class SpeechQueue {

    /** The voice. Return false if the text couldn't even be handed over. */
    interface Engine {
        boolean say(String text, String id);

        void stop();

        /** Switch to the safest offline voice available (called once, after a problem). */
        void useSafeVoice();
    }

    interface Clock {
        void postDelayed(Runnable r, long ms);

        void cancel(Runnable r);
    }

    interface Listener {
        /** Everything queued has been said. */
        void onEmpty();
    }

    static final int MAX_TRIES = 8;          // a sentence is tried up to 8 times before giving up on it
    static final int MAX_CHUNK = 900;          // characters per piece of text handed to the voice
    static final long START_GRACE_MS = 12_000; // time allowed for the voice to start a sentence
    static final long RETRY_DELAY_MS = 300;
    static final long BROKEN_GRACE_MS = 4_000; // once the voice seems dead, don't wait long on each sentence

    private static final class Item {
        final String text;      // null for a pause
        final long pauseMs;
        int tries;

        Item(String text, long pauseMs) {
            this.text = text;
            this.pauseMs = pauseMs;
        }
    }

    private final Engine engine;
    private final Clock clock;
    private final Listener listener;
    private final ArrayDeque<Item> queue = new ArrayDeque<>();
    private Item current;
    private String currentId;
    private boolean started;
    private int seq;
    private float rate = 1f;
    private boolean usedSafeVoice;
    private int skipped;
    private int givenUpInARow;
    private boolean broken;

    private final Runnable watchdog = this::onTimeout;
    private final Runnable pauseDone = this::onPauseDone;
    private final Runnable retry = this::issueCurrent;

    SpeechQueue(Engine engine, Clock clock, Listener listener) {
        this.engine = engine;
        this.clock = clock;
        this.listener = listener;
    }

    void setRate(float rate) {
        this.rate = Math.max(0.3f, rate);
    }

    /** Queues text, split into pieces the voice can handle. */
    void say(String text) {
        if (text == null) return;
        for (String piece : split(text.trim())) queue.add(new Item(piece, 0));
        pump();
    }

    void pause(long ms) {
        if (ms > 0) queue.add(new Item(null, ms));
        pump();
    }

    /** Number of items waiting or being said. */
    int pending() {
        return queue.size() + (current != null ? 1 : 0);
    }

    boolean isIdle() {
        return pending() == 0;
    }

    /** How many sentences had to be given up on (for testing; should stay 0). */
    int skipped() {
        return skipped;
    }

    /** Forgets everything queued and stops talking. Late answers from the voice are ignored. */
    void clear() {
        queue.clear();
        boolean talking = current != null && current.text != null;
        dropCurrent();
        if (talking) engine.stop();
    }

    // ------------------------------------------------------------------ Answers from the voice

    void onStart(String id) {
        if (id == null || !id.equals(currentId)) return;
        started = true; // (some voice apps never report the start, so the time limit doesn't depend on it)
    }

    void onDone(String id) {
        if (id == null || !id.equals(currentId)) return;
        givenUpInARow = 0;  // the voice is working
        broken = false;
        finishCurrent();
    }

    void onError(String id) {
        if (id == null || !id.equals(currentId)) return;
        failCurrent();
    }

    // ------------------------------------------------------------------ Inside

    private void pump() {
        if (current != null || queue.isEmpty()) return;
        current = queue.poll();
        issueCurrent();
    }

    private void issueCurrent() {
        if (current == null) return;
        if (current.text == null) {
            currentId = "p" + (seq++);
            clock.postDelayed(pauseDone, current.pauseMs);
            return;
        }
        currentId = "s" + (seq++);
        started = false;
        clock.postDelayed(watchdog, broken ? BROKEN_GRACE_MS : START_GRACE_MS + speakingTime(current.text));
        boolean ok;
        try {
            ok = engine.say(current.text, currentId);
        } catch (RuntimeException e) {
            ok = false;
        }
        if (!ok) failCurrent();
    }

    private void onPauseDone() {
        if (current != null && current.text == null) finishCurrent();
    }

    private void onTimeout() {
        if (current == null || current.text == null) return;
        engine.stop(); // whatever it was doing, start this sentence again
        failCurrent();
    }

    private void failCurrent() {
        if (current == null) return;
        clock.cancel(watchdog);
        currentId = null; // ignore anything more the voice says about the failed attempt
        current.tries++;
        if (current.tries >= (broken ? 1 : MAX_TRIES)) {
            skipped++;
            if (++givenUpInARow >= 2) broken = true; // the voice has stopped working altogether
            finishCurrent();
            return;
        }
        if (!usedSafeVoice) {
            usedSafeVoice = true;
            try {
                engine.useSafeVoice();
            } catch (RuntimeException ignored) {
            }
        }
        clock.postDelayed(retry, RETRY_DELAY_MS);
    }

    private void finishCurrent() {
        dropCurrent();
        if (queue.isEmpty()) listener.onEmpty();
        else pump();
    }

    private void dropCurrent() {
        clock.cancel(watchdog);
        clock.cancel(pauseDone);
        clock.cancel(retry);
        current = null;
        currentId = null;
        started = false;
    }

    /** Generous time for a sentence once it has started: about 14 characters a second at normal speed. */
    long speakingTime(String text) {
        int n = text == null ? 0 : text.length();
        return 10_000 + (long) (n * 75 / rate) * 2;
    }

    static List<String> split(String text) {
        List<String> out = new ArrayList<>();
        if (text.isEmpty()) return out;
        String rest = text;
        while (rest.length() > MAX_CHUNK) {
            int cut = -1;
            for (String mark : new String[]{". ", "; ", "! ", "? ", ", ", " "}) {
                int i = rest.lastIndexOf(mark, MAX_CHUNK);
                if (i > MAX_CHUNK / 3) {
                    cut = i + 1;
                    break;
                }
            }
            if (cut <= 0) cut = MAX_CHUNK;
            out.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) out.add(rest);
        return out;
    }
}
