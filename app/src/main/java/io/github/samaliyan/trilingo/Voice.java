package io.github.samaliyan.trilingo;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;

/**
 * Pronunciation practice: plays a real recording of the word (from the dictionary), records the user saying it
 * and plays that back, so both can be compared. One recording is kept (in the cache folder).
 */
final class Voice {
    static final int PERMISSION_REQUEST = 41;
    private static final int MAX_MS = 6000;

    interface Listener {
        /** Recording started or stopped, or a recording became available. */
        void changed();
    }

    private final Activity act;
    private final File mine;
    private MediaPlayer player;
    private MediaRecorder recorder;
    private Listener listener;
    /**
     * Recording was asked for and waits for the microphone permission. Kept by the screen across a rotation
     * ({@link #waitingForPermission}, {@link #setWaitingForPermission}): the answer to the question reaches
     * the new screen, which then starts recording.
     */
    private boolean recordAfterPermission;
    /**
     * Allowed after a rotation, before the new screen has its Record button (building it clears the old
     * recording): recording starts when the button is there, if that is soon (uptime ms; 0 = none).
     */
    private long recordWhenShownUntil;
    /** The word whose Record button asked for the microphone (null: none): only its button starts recording. */
    private String askedFor;
    /** The word of the Record button now shown (see {@link #setListener(Listener, String)}). */
    private String shownFor;
    private final Runnable autoStop = this::stopRecording;

    Voice(Activity act) {
        this.act = act;
        this.mine = new File(act.getCacheDir(), "my_voice.m4a");
    }

    /** The Record button of the word {@code key} is shown and listens. */
    void setListener(Listener l, String key) {
        listener = l;
        shownFor = key;
        if (l != null && recordWhenShownUntil != 0) {
            boolean soon = android.os.SystemClock.uptimeMillis() < recordWhenShownUntil;
            recordWhenShownUntil = 0;
            // only the button of the word that asked: another word's Record button does not start by itself
            if (soon && recorder == null && key != null && key.equals(askedFor)) startRecording();
        }
    }

    boolean isRecording() {
        return recorder != null;
    }

    boolean hasRecording() {
        return mine.exists() && mine.length() > 0 && recorder == null;
    }

    /** Forgets the recording (a new word was looked up). */
    void clear() {
        stopRecording();
        mine.delete();
    }

    void play(String url) {
        stopPlaying();
        MediaPlayer p = new MediaPlayer();
        player = p;
        try {
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            p.setDataSource(url);
            p.setOnPreparedListener(MediaPlayer::start);
            p.setOnCompletionListener(mp -> stopPlaying());
            p.setOnErrorListener((mp, what, extra) -> {
                stopPlaying();
                Toast.makeText(act, R.string.speak_failed, Toast.LENGTH_SHORT).show();
                return true;
            });
            p.prepareAsync();
        } catch (IOException | RuntimeException e) {
            stopPlaying();
            Toast.makeText(act, R.string.speak_failed, Toast.LENGTH_SHORT).show();
        }
    }

    void playMine() {
        if (hasRecording()) play(mine.getAbsolutePath());
    }

    /** Starts recording (asks for the microphone first if needed); a second call stops it. */
    void toggleRecording() {
        if (recorder != null) {
            stopRecording();
            return;
        }
        if (act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            recordAfterPermission = true;
            askedFor = shownFor;
            act.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST);
            return;
        }
        startRecording();
    }

    /** From the activity's onRequestPermissionsResult. */
    void permissionResult(boolean granted) {
        boolean wanted = recordAfterPermission;
        recordAfterPermission = false;
        if (granted && wanted && recorder == null) {
            if (listener != null) {
                if (askedFor != null && askedFor.equals(shownFor)) startRecording();
            }
            else recordWhenShownUntil = android.os.SystemClock.uptimeMillis() + 10_000;     // the screen is still being made
        } else if (!granted) Toast.makeText(act, R.string.mic_denied, Toast.LENGTH_LONG).show();
    }

    /** True while the microphone question is open (for the screen's saved state). */
    boolean waitingForPermission() {
        return recordAfterPermission;
    }

    /** The word whose Record button asked (for the screen's saved state; null: none). */
    String askedFor() {
        return askedFor;
    }

    /** The screen was made anew while the microphone question was open (asked by the word {@code key}). */
    void setWaitingForPermission(boolean waiting, String key) {
        recordAfterPermission = waiting;
        askedFor = waiting ? key : null;
    }

    @SuppressWarnings("deprecation")
    private void startRecording() {
        stopPlaying();
        mine.delete();
        MediaRecorder r = android.os.Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(act) : new MediaRecorder();
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioSamplingRate(44100);
            r.setAudioEncodingBitRate(64000);
            r.setOutputFile(mine.getAbsolutePath());
            r.prepare();
            r.start();
            recorder = r;
            Net.MAIN.postDelayed(autoStop, MAX_MS);
        } catch (IOException | RuntimeException e) {
            r.release();
            recorder = null;
            Toast.makeText(act, R.string.record_failed, Toast.LENGTH_SHORT).show();
        }
        if (listener != null) listener.changed();
    }

    private void stopRecording() {
        Net.MAIN.removeCallbacks(autoStop);
        MediaRecorder r = recorder;
        recorder = null;
        if (r != null) {
            try {
                r.stop();
            } catch (RuntimeException e) {
                mine.delete();                 // stopped too early: nothing usable was recorded
            }
            r.release();
            if (listener != null) listener.changed();
        }
    }

    private void stopPlaying() {
        MediaPlayer p = player;
        player = null;
        if (p != null) {
            try {
                p.release();
            } catch (RuntimeException ignored) {
                // already released
            }
        }
    }

    void release() {
        stopRecording();
        stopPlaying();
    }
}
