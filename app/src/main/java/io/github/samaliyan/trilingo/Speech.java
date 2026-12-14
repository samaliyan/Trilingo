package io.github.samaliyan.trilingo;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One text-to-speech voice for the whole app, made the first time something is read aloud and kept for
 * the life of the process (so the many small speaker buttons do not each start the engine). All calls
 * come from the screen thread.
 */
final class Speech {
    private static TextToSpeech tts;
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
        else waiting.add(r);
    }

    /** The engine has answered and has a voice for this language. */
    static boolean has(Lang l) {
        return ready && available.contains(l);
    }

    /** Takes {@code r} (given to {@link #whenReady}) off the waiting list: its screen has closed. */
    static void cancel(Runnable r) {
        waiting.remove(r);
    }

    /** When the engine last failed to start; it is tried again on a later call after {@link #RETRY_MS}. */
    private static long failedAt;
    private static final long RETRY_MS = 30_000;

    private static void init(Context c) {
        if (tts != null) return;
        if (failed) {
            // a voice installed or an engine updated meanwhile: tried once more, not on every tap
            if (android.os.SystemClock.elapsedRealtime() - failedAt < RETRY_MS) return;
            failed = false;
            ready = false;
        }
        try {
            tts = new TextToSpeech(c.getApplicationContext(), status -> MAIN.post(() -> onInit(status)));
        } catch (RuntimeException e) {
            tts = null;
            failed = true;
            failedAt = android.os.SystemClock.elapsedRealtime();
        }
    }

    private static void onInit(int status) {
        if (tts == null) return;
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
     * "Install voice"). Does nothing before the engine has answered.
     */
    static void recheck() {
        if (tts != null && ready) findVoices();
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
        if (text == null || l == null) return;
        String t = text.trim();
        if (t.isEmpty()) return;
        if (t.length() > 3900) t = t.substring(0, 3900);   // longer than the engine accepts
        Context app = c.getApplicationContext();
        init(app);
        if (failed || tts == null) {
            Toast.makeText(app, R.string.speak_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ready) {
            final String said = t;
            pending = () -> speak(app, said, l, rate, accent);
            return;
        }
        if (!available.contains(l)) {
            Toast.makeText(app, app.getString(R.string.speak_no_voice, l.label), Toast.LENGTH_SHORT).show();
            return;
        }
        boolean otherRate = rate != 1f;
        // setSpeechRate replaces the rate chosen in the phone's settings: the rate asked for is relative to it,
        // and that rate (not 1) is set back afterwards
        float normal = otherRate ? systemRate(app) : 1f;
        try {
            Locale use = accent != null && tts.isLanguageAvailable(accent) >= TextToSpeech.LANG_COUNTRY_AVAILABLE ? accent : locale(l);
            tts.setLanguage(use);
            // the engine takes the rate with the text when it is queued, so it is set back right after
            if (otherRate) tts.setSpeechRate(rate * normal);
            tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "trilingo-speech");
        } catch (RuntimeException e) {
            Toast.makeText(app, R.string.speak_failed, Toast.LENGTH_SHORT).show();
        } finally {
            if (otherRate) {
                try {
                    tts.setSpeechRate(normal);
                } catch (RuntimeException ignored) {
                    // engine gone
                }
            }
        }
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
        if (tts == null || !ready) return;
        try {
            tts.stop();
        } catch (RuntimeException ignored) {
            // engine gone
        }
    }
}
