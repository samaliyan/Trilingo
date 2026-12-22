package io.github.samaliyan.trilingo;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;

/**
 * Other apps' sound for as long as this app speaks or records (audio focus): music is turned down while a voice or
 * a recording plays, paused while the learner is recorded, and goes on as before after that. One holder at a
 * time: the phone's voice ({@link Speech}) or the player and recorder of a screen ({@link Voice}). Screen thread only.
 */
final class Quiet {
    private Quiet() {
    }

    private static AudioFocusRequest held;
    private static AudioManager manager;
    private static int gain;
    private static Object holder;
    /** Stops the holder's sound when another app takes over (a call, a video). */
    private static Runnable stop;
    private static final Runnable RELEASE = Quiet::release;
    /** Between two words or lines said one after the other the music stays down. */
    private static final int GAP_MS = 400;

    /**
     * {@code who} starts to speak or play, or to record ({@code recording}), for at most {@code maxMs}: then the sound is
     * given back even if nobody told that it ended. {@code stop} is run when another app needs the sound.
     */
    static void take(Context c, Object who, boolean recording, long maxMs, Runnable stop) {
        int want = recording ? AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE : AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK;
        Net.MAIN.removeCallbacks(RELEASE);
        if (held != null && gain != want) release();
        holder = who;
        Quiet.stop = stop;
        if (held == null) {
            try {
                manager = (AudioManager) c.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
                AudioFocusRequest r = new AudioFocusRequest.Builder(want)
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setOnAudioFocusChangeListener(change -> Net.MAIN.post(() -> changed(change)), Net.MAIN).build();
                // refused (during a call): said all the same, as before
                if (manager != null && manager.requestAudioFocus(r) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    held = r;
                    gain = want;
                }
            } catch (RuntimeException ignored) {
                // no audio service: said without it
            }
        }
        if (held != null) Net.MAIN.postDelayed(RELEASE, maxMs);
    }

    /** {@code who} has ended; nothing happens when another one took over meanwhile. */
    static void give(Object who) {
        if (holder != who) return;
        holder = null;
        stop = null;
        Net.MAIN.removeCallbacks(RELEASE);
        if (held != null) Net.MAIN.postDelayed(RELEASE, GAP_MS);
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

    private static void changed(int change) {
        // turned down for a notification: goes on
        if (held == null || change != AudioManager.AUDIOFOCUS_LOSS && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) return;
        Runnable s = stop;
        if (s != null) s.run();
    }
}
