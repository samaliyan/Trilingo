package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One sound at a time: the phone's voice, a recording that plays and the microphone take turns. Who starts stops
 * the others, so two voices never talk over each other and the voice is never on the learner's recording. Pure Java.
 */
final class SoundTurns {
    /** Who makes a sound now, and how to stop it. */
    private final Map<Object, Runnable> now = new LinkedHashMap<>();
    /** Counts the starts: a recording that arrives from the network after a newer sound started is not played. */
    private int count;

    /** {@code who} starts: everyone else is stopped first ({@code stop} is how to stop {@code who} later). */
    void start(Object who, Runnable stop) {
        List<Runnable> others = new ArrayList<>();
        for (Map.Entry<Object, Runnable> e : now.entrySet()) if (!e.getKey().equals(who)) others.add(e.getValue());
        now.clear();
        now.put(who, stop);
        count++;
        for (Runnable r : others) r.run();
    }

    /** {@code who} has ended; true when it was its turn and nobody else goes on. */
    boolean end(Object who) {
        return now.remove(who) != null && now.isEmpty();
    }

    /** Stops everyone (a call, a video in another app). */
    void stopAll() {
        for (Runnable r : new ArrayList<>(now.values())) r.run();
    }

    void clear() {
        now.clear();
    }

    int count() {
        return count;
    }

    /** What a tap on a speaker button does. */
    static final int SAY = 0, SLOW = 1, STOP = 2;
    /** From this many letters on, a tap while the text is being said stops it (a word is over before that). */
    static final int LONG = 40;

    /**
     * A tap on the speaker of a text of {@code letters} letters: a long one being said is stopped; a second tap soon
     * after the first (within {@code againMs}) says it slowly, as a language course does.
     */
    static int tap(boolean saying, int letters, long sinceLast, long againMs) {
        if (saying && letters >= LONG) return STOP;
        return sinceLast >= 0 && sinceLast < againMs ? SLOW : SAY;
    }
}
