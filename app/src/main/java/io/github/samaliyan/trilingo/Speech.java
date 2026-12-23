package io.github.samaliyan.trilingo;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One text-to-speech voice for the whole app, made the first time something is read aloud and kept for
 * the life of the process (so the many small speaker buttons do not each start the engine). All calls
 * come from the screen thread.
 * <p>
 * The engine can also stop working after it started (its service crashed, was updated or was killed to free
 * memory): then every request is refused and the app would stay silent. A refused text is therefore said once
 * more with a fresh engine, and if that fails too, the screen that asked shows a message with a button to the
 * phone's voice settings ({@link SpeechRetry} decides which, and that the message is not repeated on every
 * tap). The screen is the context the caller passed; it is only held weakly while the engine restarts.
 */
final class Speech {
    private static TextToSpeech tts;
    private static Context appContext;                  // for a message when no screen is known
    private static boolean ready, failed;
    private static final Set<Lang> available = EnumSet.noneOf(Lang.class);
    /** Asked for before the engine was ready: said as soon as it is. */
    private static Runnable pending;
    /** Told once the engine has answered (whether it works and which languages it has). */
    private static final List<Runnable> waiting = new ArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Speech() {
    }

    static Locale locale(Lang l) {
        switch (l) {
            case DE: return Locale.GERMANY;
            case FA: return new Locale("fa", "IR");
            default: return Locale.US;
        }
    }

    /** Starts the engine early (optional): the first tap then speaks without waiting. */
    static void warmUp(Context c) {
        init(c);
    }

    /** Runs {@code r} on the screen thread once the engine has answered (at once if it already has). */
    static void whenReady(Context c, Runnable r) {
        init(c);
        if (ready || failed) r.run();
        else if (!waiting.contains(r)) waiting.add(r);       // asked again (see recheck): told once
    }

    /** The engine has answered and has a voice for this language. */
    static boolean has(Lang l) {
        return ready && available.contains(l);
    }

    /** The engine has not answered yet: whether there is a voice is not known. */
    static boolean starting() {
        return !ready && !failed;
    }

    /** Takes {@code r} (given to {@link #whenReady}) off the waiting list: its screen has closed. */
    static void cancel(Runnable r) {
        waiting.remove(r);
    }

    /**
     * When the engine last failed to start; it is tried again on a later call after
     * {@link SpeechRetry#START_RETRY_MS}, or at once when the learner comes back to a screen ({@link #recheck}).
     */
    private static long failedAt;
    /** Counts the engine's starts: the answer (or time-out) of an engine dropped meanwhile is ignored. */
    private static int starts;

    private static void init(Context c) {
        init(c, false);
    }

    /** {@code userBack}: see {@link SpeechRetry#startAgain}. */
    private static void init(Context c, boolean userBack) {
        appContext = c.getApplicationContext();
        if (tts != null) return;
        if (failed) {
            // a voice installed or an engine updated meanwhile: tried once more, not on every tap
            if (!SpeechRetry.startAgain(failedAt, android.os.SystemClock.elapsedRealtime(), userBack)) return;
            failed = false;
            ready = false;
        }
        final int mine = ++starts;
        try {
            tts = new TextToSpeech(c.getApplicationContext(), status -> MAIN.post(() -> onInit(mine, status)));
        } catch (RuntimeException e) {
            tts = null;
            failed = true;
            failedAt = android.os.SystemClock.elapsedRealtime();
            return;
        }
        // an engine whose service never answers (its bind hangs) would keep every screen that waits for it on
        // "Loading…": after a while it counts as failed, and is tried again later
        MAIN.postDelayed(() -> {
            if (mine == starts && tts != null && !ready && !failed) onInit(mine, TextToSpeech.ERROR);
        }, SpeechRetry.START_TIMEOUT_MS);
    }

    /** The engine of start {@code mine} answered (or timed out: ERROR). */
    private static void onInit(int mine, int status) {
        // an engine replaced or given up meanwhile: its late answer is not this engine's
        if (tts == null || mine != starts || ready || failed) return;
        if (status != TextToSpeech.SUCCESS) {
            failed = true;
            failedAt = android.os.SystemClock.elapsedRealtime();
            try {
                tts.shutdown();
            } catch (RuntimeException ignored) {
                // engine already gone
            }
            tts = null;
        } else {
            ready = true;
            findVoices();
            listen();
        }
        List<Runnable> told = new ArrayList<>(waiting);
        waiting.clear();
        for (Runnable r : told) r.run();
        if (pending != null) {
            Runnable r = pending;
            pending = null;
            r.run();
        }
    }

    private static void findVoices() {
        available.clear();
        for (Lang l : Lang.values()) {
            try {
                if (tts.isLanguageAvailable(locale(l)) >= TextToSpeech.LANG_AVAILABLE) available.add(l);
            } catch (RuntimeException ignored) {
                // engine without this language
            }
        }
    }

    /**
     * Asks the engine again which languages it has (a voice may have been installed meanwhile, e.g. from
     * "Install voice"), for a screen the learner came back to. An engine that failed to start (no engine, or
     * one that never answered) is started again at once: the learner may have installed or updated it. Returns
     * true when it is being started: its answer comes as for {@link #whenReady}, which the screen calls again.
     * Does nothing while the engine is still starting.
     */
    static boolean recheck(Context c) {
        if (tts != null && ready) {
            findVoices();
            return false;
        }
        if (tts != null || !failed) return false;
        init(c, true);
        return tts != null && !ready;
    }

    /** False only once the engine has answered and has no voice for this language. */
    static boolean canSpeak(Lang l) {
        return !failed && (!ready || available.contains(l));
    }

    /** Reads {@code text} aloud in {@code l}, stopping anything said before. */
    static void speak(Context c, String text, Lang l) {
        speak(c, text, l, 1f);
    }

    /**
     * Reads {@code text} aloud in {@code l} at {@code rate} (1 = normal, 0.6 = slow), stopping anything said
     * before. The rate is for this text only: the next one is said at the normal rate again.
     */
    static void speak(Context c, String text, Lang l, float rate) {
        speak(c, text, l, rate, null);
    }

    /** As above, with an accent of the language when the phone has a voice for it (Locale.UK, Locale.US). */
    static void speak(Context c, String text, Lang l, float rate, Locale accent) {
        speak(c.getApplicationContext(), screenOf(c), text, l, rate, accent, false);
    }

    /**
     * {@code app}: the application context (kept by the waiting request, which may outlive a screen);
     * {@code screen}: the screen that asked, for the message when the engine keeps failing (null: none);
     * {@code secondTry}: this is the one new attempt with a fresh engine after a refusal.
     */
    private static void speak(Context app, WeakReference<Activity> screen, String text, Lang l, float rate, Locale accent,
                              boolean secondTry) {
        endRun(false);
        saying = null;
        refused = null;
        if (text == null || l == null) return;
        final String said = accepted(text);
        if (said.isEmpty()) return;
        init(app);
        if (failed || tts == null) {
            // the fresh engine did not even start: the voice is broken, not just this text
            if (secondTry) failedToSay(app, screen, true, null);
            else Toast.makeText(app, R.string.speak_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ready) {
            pending = () -> speak(app, screen, said, l, rate, accent, secondTry);
            saying = said;
            return;
        }
        if (!available.contains(l)) {
            Toast.makeText(app, app.getString(R.string.speak_no_voice, l.label), Toast.LENGTH_SHORT).show();
            return;
        }
        Runnable again = () -> failedToSay(app, screen, secondTry, () -> speak(app, screen, said, l, rate, accent, true));
        boolean otherRate = rate != 1f;
        // setSpeechRate replaces the rate chosen in the phone's settings: the rate asked for is relative to it,
        // and that rate (not 1) is set back afterwards
        float normal = otherRate ? systemRate(app) : 1f;
        int queued;
        try {
            Locale use = accent != null && tts.isLanguageAvailable(accent) >= TextToSpeech.LANG_COUNTRY_AVAILABLE ? accent : locale(l);
            tts.setLanguage(use);
            // the engine takes the rate with the text when it is queued, so it is set back right after
            if (otherRate) tts.setSpeechRate(rate * normal);
            quiet(app, said.length(), rate);
            queued = tts.speak(said, TextToSpeech.QUEUE_FLUSH, null, ONE + ++one);
        } catch (RuntimeException e) {
            queued = TextToSpeech.ERROR;
        } finally {
            if (otherRate) {
                try {
                    tts.setSpeechRate(normal);
                } catch (RuntimeException ignored) {
                    // engine gone
                }
            }
        }
        // ERROR here means the engine lost its service: nothing is said, and no listener would ever be told
        if (queued == TextToSpeech.ERROR) {
            said();
            again.run();
        } else {
            saying = said;
            refused = again;
        }
    }

    /** {@code text} without spaces around it, no longer than an engine accepts. */
    private static String accepted(String text) {
        String t = text.trim();
        return t.length() > 3900 ? t.substring(0, 3900) : t;
    }

    /** The single text being said, or waiting for the engine to start (null: none). */
    private static String saying;
    /** What to do when the engine reports that it could not say {@link #saying} after all (null: nothing). */
    private static Runnable refused;

    /** Whether {@code text} is being said now: a tap on its speaker can stop it. */
    static boolean saying(String text) {
        if (saying == null || text == null || !accepted(text).equals(saying)) return false;
        if (pending != null) return true;
        try {
            return tts != null && tts.isSpeaking();
        } catch (RuntimeException e) {
            return false;                              // engine gone
        }
    }

    /** The id of a single text, with its number: the end of an older one says nothing about the one being said. */
    private static final String ONE = "trilingo-speech:";
    private static int one;

    /**
     * Other apps' music is turned down while {@code letters} letters are said: to their end, or as long as they can take.
     * Meanwhile the voice also stops when the earphones are pulled out.
     */
    private static void quiet(Context app, int letters, float rate) {
        long most = 10_000 + (long) (letters * 200 / Math.max(0.3f, rate));
        Quiet.take(app, Speech.class, false, most, Speech::stop);
        MAIN.removeCallbacks(SAID);
        MAIN.postDelayed(SAID, most);
        phone = app;
        UNPLUGGED.begins();
    }

    /** The text or the reading has ended, or was stopped (also when an engine never told its end). */
    private static void said() {
        MAIN.removeCallbacks(SAID);
        UNPLUGGED.ends();
        Quiet.give(Speech.class);
    }

    private static final Runnable SAID = Speech::said;
    /** The application context {@link #UNPLUGGED} listens with. */
    private static Context phone;
    private static final Unplugged UNPLUGGED = new Unplugged(new Unplugged.Phone() {
        private final BroadcastReceiver told = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                UNPLUGGED.pulledOut(Speech::stop);
            }
        };

        @Override @SuppressLint("InlinedApi") public boolean listen() {
            try {
                phone.registerReceiver(told, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), Context.RECEIVER_NOT_EXPORTED);
                return true;
            } catch (RuntimeException e) {
                return false;                         // too many receivers: read on without it
            }
        }

        @Override public void leave() {
            try {
                phone.unregisterReceiver(told);
            } catch (RuntimeException ignored) {
                // gone already
            }
        }
    });

    /** The screen behind {@code c} (weakly: a restart that never answers must not keep a closed screen). */
    private static WeakReference<Activity> screenOf(Context c) {
        return c instanceof Activity ? new WeakReference<>((Activity) c) : null;
    }

    /** Decides, for the whole app, whether a failure is tried again or reported (see {@link SpeechRetry}). */
    private static final SpeechRetry retry = new SpeechRetry();

    /**
     * Reading a text failed on an engine that had started. The first time, the engine is replaced and
     * {@code again} (the same text, marked as the second try) runs once the new one is ready; a second
     * failure shows the message, at most once in a while.
     */
    private static void failedToSay(Context app, WeakReference<Activity> screen, boolean secondTry, Runnable again) {
        SpeechRetry.Step step = retry.failed(secondTry, android.os.SystemClock.elapsedRealtime());
        if (step == SpeechRetry.Step.RETRY && again != null) {
            restart(app);
            // a new engine that could not even be made answers nothing: the second try runs (and fails) at once
            if (tts == null) again.run();
            else pending = again;
        } else if (step == SpeechRetry.Step.TELL) {
            tellBroken(app, screen == null ? null : screen.get());
        }
    }

    /** Drops the engine that stopped working and starts a new one (its answer comes to {@link #onInit}). */
    private static void restart(Context app) {
        TextToSpeech old = tts;
        tts = null;
        ready = false;
        failed = false;
        if (old != null) {
            try {
                old.shutdown();
            } catch (RuntimeException ignored) {
                // its service is already gone
            }
        }
        init(app);
    }

    /**
     * Says that the phone's voice does not work, with a button to its settings (where the engine can be
     * chosen, updated or its voice data installed). Only a screen that is still open can show that; otherwise
     * (the text was asked for without a screen, or it closed meanwhile) a toast says where to look.
     */
    private static void tellBroken(Context app, Activity a) {
        if (a != null && !a.isFinishing() && !a.isDestroyed()) {
            try {
                new AlertDialog.Builder(a, Ui.of(a).dialogTheme())
                        .setTitle(R.string.speak_broken_title)
                        .setMessage(R.string.speak_broken)
                        .setPositiveButton(R.string.speak_voice_settings, (d, w) -> openVoiceSettings(a))
                        .setNegativeButton(R.string.close, null)
                        .show();
                return;
            } catch (RuntimeException ignored) {
                // the screen's window went away between the check and the dialog: the toast below says it
            }
        }
        Toast.makeText(app, R.string.speak_broken_toast, Toast.LENGTH_LONG).show();
    }

    /** Opens the phone's text-to-speech settings; some phones have no such page, then the main settings. */
    private static void openVoiceSettings(Activity a) {
        try {
            a.startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
            return;
        } catch (RuntimeException ignored) {
            // no text-to-speech page on this phone (ActivityNotFoundException) or it is not allowed
        }
        try {
            a.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
        } catch (RuntimeException e) {
            Toast.makeText(a, R.string.speak_broken_toast, Toast.LENGTH_LONG).show();
        }
    }

    /** For a speaker shown although the phone has no voice for {@code l}: says so, with a button that installs one. */
    static void offerVoice(Activity a, Lang l) {
        new AlertDialog.Builder(a, Ui.of(a).dialogTheme())
                .setTitle(a.getString(R.string.no_voice, l.label))
                .setMessage(R.string.no_voice_page)
                .setPositiveButton(R.string.install_voice, (d, w) -> {
                    try {
                        a.startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
                    } catch (RuntimeException e) {
                        openVoiceSettings(a);
                    }
                })
                .setNegativeButton(R.string.close, null)
                .show();
    }

    /** The speech rate chosen in the phone's text-to-speech settings (1 = normal). */
    private static float systemRate(Context c) {
        int r = 100;
        try {
            r = android.provider.Settings.Secure.getInt(c.getContentResolver(), "tts_default_rate", 100);
        } catch (RuntimeException ignored) {
            // not readable: normal
        }
        return r > 0 ? r / 100f : 1f;
    }

    /** Stops what is being said (e.g. when a screen closes). */
    static void stop() {
        pending = null;
        saying = null;
        refused = null;
        endRun(false);
        if (tts == null || !ready) return;
        try {
            tts.stop();
        } catch (RuntimeException ignored) {
            // engine gone
        }
        said();
    }

    /** Told, on the screen thread, which line of {@link #speakAll} is being said and when it has ended. */
    interface Progress {
        void onLine(int index);

        /** {@code finished}: the last line was said; false when it was stopped or failed. */
        void onDone(boolean finished);
    }

    /** The reading of {@link #speakAll} going on (its number, lines and listener); a newer one replaces it. */
    private static int run;
    private static int runLines;
    private static Progress progress;
    private static final String RUN = "trilingo-run:";

    /** Ends the reading going on, telling its listener (when it has one) that it did not finish. */
    private static void endRun(boolean finished) {
        Progress p = progress;
        progress = null;
        run++;
        if (p != null) p.onDone(finished);
    }

    private static void listen() {
        try {
            tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                    MAIN.post(() -> heard(id, false, 0));
                }

                @Override
                public void onDone(String id) {
                    MAIN.post(() -> heard(id, true, 0));
                }

                @Override
                @SuppressWarnings("deprecation")
                public void onError(String id) {
                    MAIN.post(() -> heard(id, true, TextToSpeech.ERROR));
                }

                @Override
                public void onError(String id, int code) {
                    MAIN.post(() -> heard(id, true, code == 0 ? TextToSpeech.ERROR : code));
                }
            });
        } catch (RuntimeException ignored) {
            // engine without progress: lines are still said, without following them
        }
    }

    /** An utterance started or ended ({@code error}: 0, or why it was not said); one of an older reading is ignored. */
    private static void heard(String id, boolean ended, int error) {
        if (ended && (ONE + one).equals(id) && progress == null) {
            said();
            Runnable again = refused;
            refused = null;
            saying = null;
            // the engine took the text and then could not say it: as when it does not take it, tried once more, then told
            if (error != 0 && again != null && !needsNet(error)) again.run();
        }
        if (id == null || !id.startsWith(RUN) || progress == null) return;
        String[] c = id.substring(RUN.length()).split(":");
        int r, i;
        try {
            r = Integer.parseInt(c[0]);
            i = Integer.parseInt(c[1]);
        } catch (RuntimeException e) {
            return;
        }
        if (r != run) return;
        if (error != 0) {
            needsNet(error);
            // the lines queued after it are not said either: the reading ends here
            try {
                tts.stop();
            } catch (RuntimeException ignored) {
                // engine gone
            }
            said();
            endRun(false);
        } else if (!ended) progress.onLine(i);
        else if (i == runLines - 1) {
            said();
            endRun(true);
        }
    }

    /** A voice that speaks only online, without a connection: a new engine would not help, so that is said. */
    private static boolean needsNet(int error) {
        if (error != TextToSpeech.ERROR_NETWORK && error != TextToSpeech.ERROR_NETWORK_TIMEOUT || appContext == null) return false;
        Toast.makeText(appContext, R.string.speak_needs_net, Toast.LENGTH_LONG).show();
        return true;
    }

    /**
     * Reads {@code lines} aloud one after another in {@code l} at {@code rate} (stopping anything said before),
     * telling {@code p} which line is being said and when the reading ends. Another call to speak or
     * {@link #stop} ends it (p is told {@code onDone(false)}).
     */
    static void speakAll(Context c, List<String> lines, Lang l, float rate, Progress p) {
        speakAll(c.getApplicationContext(), screenOf(c), lines, l, rate, p, false);
    }

    /**
     * As above; {@code screen} as for {@link #speak(Context, WeakReference, String, Lang, float, Locale, boolean)},
     * {@code secondTry}: this is the one new attempt with a fresh engine (see {@link #failedToSay}).
     */
    private static void speakAll(Context app, WeakReference<Activity> screen, List<String> lines, Lang l, float rate,
                                 Progress p, boolean secondTry) {
        endRun(false);
        saying = null;
        refused = null;
        if (lines == null || lines.isEmpty() || l == null) {
            if (p != null) p.onDone(false);
            return;
        }
        init(app);
        if (failed || tts == null) {
            if (secondTry) failedToSay(app, screen, true, null);
            else Toast.makeText(app, R.string.speak_failed, Toast.LENGTH_SHORT).show();
            if (p != null) p.onDone(false);
            return;
        }
        if (!ready) {
            waitThenRead(app, screen, lines, l, rate, p, secondTry);
            return;
        }
        if (!available.contains(l)) {
            Toast.makeText(app, app.getString(R.string.speak_no_voice, l.label), Toast.LENGTH_SHORT).show();
            if (p != null) p.onDone(false);
            return;
        }
        boolean otherRate = rate != 1f;
        float normal = otherRate ? systemRate(app) : 1f;
        int mine = run;
        progress = p;
        runLines = lines.size();
        int letters = 0;
        for (String s : lines) letters += s == null ? 0 : s.length() + 10;
        quiet(app, letters, rate);
        // the engine refused a line or threw: it is replaced and the reading tried once more
        boolean refused = false;
        try {
            tts.setLanguage(locale(l));
            if (otherRate) tts.setSpeechRate(rate * normal);
            for (int i = 0; i < lines.size(); i++) {
                String t = lines.get(i) == null ? "" : lines.get(i).trim();
                if (t.isEmpty()) t = " ";
                if (t.length() > 3900) t = t.substring(0, 3900);
                if (tts.speak(t, i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, RUN + mine + ":" + i)
                        == TextToSpeech.ERROR) {
                    // the engine lost its service: nothing will be said, nor reported
                    refused = true;
                    break;
                }
            }
        } catch (RuntimeException e) {
            refused = true;
        } finally {
            if (otherRate) {
                try {
                    tts.setSpeechRate(normal);
                } catch (RuntimeException ignored) {
                    // engine gone
                }
            }
        }
        if (!refused || run != mine) return;
        said();
        // the lines queued before the refused one went to the same dying engine and may never be said: the
        // fresh engine reads the text from its start
        SpeechRetry.Step step = retry.failed(secondTry, android.os.SystemClock.elapsedRealtime());
        if (step == SpeechRetry.Step.RETRY) {
            restart(app);
            if (tts != null) {
                waitThenRead(app, screen, lines, l, rate, p, true);
                return;
            }
            step = retry.failed(true, android.os.SystemClock.elapsedRealtime());
        }
        if (step == SpeechRetry.Step.TELL) tellBroken(app, screen == null ? null : screen.get());
        endRun(false);
    }

    /**
     * Keeps the reading {@code p} waiting for the engine to answer, then reads {@code lines}. The
     * listener is told if the reading is stopped or replaced meanwhile. A new reading number is taken so that
     * late callbacks of an engine that was just dropped cannot end this reading.
     */
    private static void waitThenRead(Context app, WeakReference<Activity> screen, List<String> lines, Lang l, float rate,
                                     Progress p, boolean secondTry) {
        run++;
        progress = p;
        int waitingRun = run;
        pending = () -> {
            if (run != waitingRun || progress != p) return;
            progress = null;
            speakAll(app, screen, lines, l, rate, p, secondTry);
        };
    }

    /** Whether the phone's screen is on (for {@link ReadOn}); also true when the phone does not say. */
    static boolean screenOn(Context c) {
        android.os.PowerManager m = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return m == null || m.isInteractive();
    }

    /** Whether the lock screen is shown. */
    static boolean locked(Context c) {
        android.app.KeyguardManager m = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        return m != null && m.isKeyguardLocked();
    }

    /** Whether a reading of {@link #speakAll} is going on. */
    static boolean reading() {
        return progress != null;
    }
}
