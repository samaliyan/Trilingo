package io.github.samaliyan.trilingo;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.SystemClock;

/**
 * Other apps' sound for as long as this app speaks or records (audio focus): music is turned down while a voice or
 * a recording plays, paused while the learner is recorded, and goes on as before when all of them have ended: the
 * phone's voice ({@link Speech}), the player and recorder of a screen ({@link Voice}). They take turns: who starts
 * stops the other ({@link SoundTurns}). Screen thread only.
 */
final class Quiet {
    private Quiet() {
    }

    private static AudioFocusRequest held;
    private static AudioManager manager;
    private static int gain;
    /** Counts the requests: what an older one is told does not concern the one held now. */
    private static int number;
    /** Who speaks, plays or records, and how to stop it when another one or another app takes over (a call, a video). */
    private static final SoundTurns holders = new SoundTurns();
    /** When the sound is given back at the latest (uptime ms). */
    private static long until;
    private static final Runnable RELEASE = Quiet::timeUp;
    /** Between two words or lines said one after the other the music stays down. */
    private static final int GAP_MS = 400;

    /**
     * {@code who} starts to speak or play, or to record ({@code recording}), for at most {@code maxMs}: then the sound is
     * given back even if nobody told that it ended. {@code stop} is run when another app, or another voice of this
     * one, needs the sound; whoever spoke, played or recorded until now is stopped.
     */
    static void take(Context c, Object who, boolean recording, long maxMs, Runnable stop) {
        int want = recording ? AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE : AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK;
        Net.MAIN.removeCallbacks(RELEASE);
        if (held != null && gain != want) release();
        holders.start(who, stop);
        until = SystemClock.uptimeMillis() + maxMs;
        if (held == null) {
            int mine = ++number;
            try {
                manager = (AudioManager) c.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
                AudioFocusRequest r = new AudioFocusRequest.Builder(want)
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setOnAudioFocusChangeListener(change -> changed(mine, change), Net.MAIN).build();
                // refused (during a call): said all the same, as before
                if (manager != null && manager.requestAudioFocus(r) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    held = r;
                    gain = want;
                }
            } catch (RuntimeException ignored) {
                // no audio service: said without it
            }
        }
        Net.MAIN.postDelayed(RELEASE, until - SystemClock.uptimeMillis());
    }

    /** {@code who} has ended; the sound is given back when no other one goes on. */
    static void give(Object who) {
        if (!holders.end(who)) return;
        until = 0;
        Net.MAIN.removeCallbacks(RELEASE);
        Net.MAIN.postDelayed(RELEASE, GAP_MS);
    }

    /** Changes with every sound that starts. */
    static int count() {
        return holders.count();
    }

    private static void timeUp() {
        holders.clear();
        until = 0;
        release();
    }

    private static void release() {
        AudioFocusRequest r = held;
        held = null;
        if (r == null) return;
        try {
            manager.abandonAudioFocusRequest(r);
        } catch (RuntimeException ignored) {
            // the service is gone
        }
    }

    private static void changed(int request, int change) {
        // turned down for a notification: goes on
        if (held == null || request != number || change != AudioManager.AUDIOFOCUS_LOSS && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) return;
        holders.stopAll();
        // lost: the next voice asks anew
        release();
    }
}
