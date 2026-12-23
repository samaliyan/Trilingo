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
        asked++;            // its sound still on its way, or playing, is the old word's
        stopRecording();
        stopPlaying();
        mine.delete();
    }

    /** Plays a recording: a file, or a link (downloaded first); a toast when it cannot be played. */
    void play(String url) {
        play(url, null);
    }

    /**
     * Plays the recording at {@code url}. A link is downloaded by the app itself first (a server that answers the
     * phone's player with a redirect to another protocol or a refusal still answers the app), then played from
     * the cache; when that fails, {@code otherwise} runs (the phone's voice), else a toast says so.
     */
    void play(String url, Runnable otherwise) {
        if (url == null || url.isEmpty()) {
            failed(otherwise);
            return;
        }
        if (!url.startsWith("http") && !url.startsWith("//")) {
            asked++;            // a download still on its way is not played over this file
            playFile(url, otherwise);
            return;
        }
        stopPlaying();
        stopRecording();
        Speech.stop();      // (what the phone's voice waits to say, too)
        final int ask = ++asked, turn = Quiet.count();
        File f = new File(act.getCacheDir(), "sound_" + Integer.toHexString(url.hashCode()) + ".mp3");
        if (f.length() > 0) {
            f.setLastModified(System.currentTimeMillis());          // used now: among the last to go (trimSounds)
            playFile(f.getAbsolutePath(), otherwise);
            return;
        }
        Net.run(() -> {
            byte[] b = Net.bytes(url, 4 * 1024 * 1024);
            File tmp = new File(f.getPath() + ".part");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
                o.write(b);
            }
            if (!tmp.renameTo(f)) throw new IOException("not saved");
            trimSounds(act.getCacheDir());
            return f;
        }, (file, e) -> {
            // another sound was asked for meanwhile
            if (ask != asked || turn != Quiet.count() || act.isFinishing() || act.isDestroyed()) return;
            if (file == null) failed(otherwise);
            else playFile(file.getAbsolutePath(), otherwise);
        });
    }

    /** The kept recordings may take this much room (some thousand words); then the least recently played go. */
    private static final long SOUNDS_MAX = 20L * 1024 * 1024, SOUNDS_TRIM_TO = 15L * 1024 * 1024;

    private static File[] sounds(File dir) {
        File[] f = dir.listFiles((d, n) -> n.startsWith("sound_"));
        return f == null ? new File[0] : f;
    }

    private static void trimSounds(File dir) {
        java.util.List<PictureFiles.Info> have = new java.util.ArrayList<>();
        for (File f : sounds(dir)) have.add(new PictureFiles.Info(f.getName(), f.length(), f.lastModified()));
        for (String n : PictureFiles.toDelete(have, SOUNDS_MAX, SOUNDS_TRIM_TO)) new File(dir, n).delete();
    }

    /** Deletes the kept recordings (Clear history: their words were looked up). Not on the main thread. */
    static void clearSounds(File dir) {
        for (File f : sounds(dir)) f.delete();
    }

    /** The number of the last sound asked for: a download that ends after another was asked is not played. */
    private int asked;

    private void failed(Runnable otherwise) {
        if (otherwise != null) otherwise.run();
        else Toast.makeText(act, R.string.speak_failed, Toast.LENGTH_SHORT).show();
    }

    private void playFile(String path, Runnable otherwise) {
        stopPlaying();
        stopRecording();
        Speech.stop();
        final int turn = Quiet.count();
        MediaPlayer p = new MediaPlayer();
        player = p;
        try {
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            p.setDataSource(path);
            p.setOnPreparedListener(mp -> {
                if (player != mp) return;
                if (turn != Quiet.count()) {        // another sound has begun meanwhile: this one is not wanted any more
                    stopPlaying();
                    return;
                }
                Quiet.take(act, this, false, Math.max(0, mp.getDuration()) + 5_000L, this::stopPlaying);
                mp.start();
            });
            p.setOnCompletionListener(mp -> stopPlaying());
            p.setOnErrorListener((mp, what, extra) -> {
                stopPlaying();
                // a file that cannot be played is not kept
                if (path.contains("/sound_")) new File(path).delete();
                failed(otherwise);
                return true;
            });
            p.prepareAsync();
        } catch (IOException | RuntimeException e) {
            stopPlaying();
            failed(otherwise);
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

    /**
     * From the activity's onRequestPermissionsResult. {@code answered}: false when the question was cancelled
     * (Android gives no answer then); a refusal that Android will not ask again offers the app's settings.
     */
    void permissionResult(boolean granted, boolean answered) {
        boolean wanted = recordAfterPermission;
        recordAfterPermission = false;
        if (granted) Permissions.granted(act, Manifest.permission.RECORD_AUDIO);
        if (granted && wanted && recorder == null) {
            if (listener != null) {
                if (askedFor != null && askedFor.equals(shownFor)) startRecording();
            }
            else recordWhenShownUntil = android.os.SystemClock.uptimeMillis() + 10_000;     // the screen is still being made
        } else if (!granted) {
            // a cancelled question says nothing about "don't ask again": only the short note then
            if (answered) Permissions.refused(act, Manifest.permission.RECORD_AUDIO, R.string.mic_denied, R.string.mic_denied_forever);
            else if (!act.isFinishing()) Toast.makeText(act, R.string.mic_denied, Toast.LENGTH_LONG).show();
        }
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
        // a dictionary sound still downloading must not start over the recording, nor the phone's voice be recorded
        asked++;
        Speech.stop();
        mine.delete();
        // music would be on the recording
        Quiet.take(act, this, true, MAX_MS + 1_000, this::stopRecording);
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
            Quiet.give(this);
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
            Quiet.give(this);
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
            if (recorder == null) Quiet.give(this);
        }
    }

    void release() {
        asked++;            // the screen is closing: a download that ends later plays nothing
        stopRecording();
        stopPlaying();
    }
}
