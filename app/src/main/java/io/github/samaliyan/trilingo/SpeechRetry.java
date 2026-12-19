package io.github.samaliyan.trilingo;

/**
 * Decides what to do when the phone's voice fails to read a text after it had started (the engine's service
 * died or was updated, so every request is refused): try once more with a fresh engine, and if that fails
 * too, tell the user how to fix it — but at most once every {@link #TELL_EVERY_MS}, so that a learner
 * tapping speaker buttons is not shown the same message on every tap. Pure Java (no Android), kept apart
 * from {@link Speech} so the rule can be tested.
 */
final class SpeechRetry {
    /** What {@link Speech} does about one failed attempt to read a text. */
    enum Step {
        /** Start the engine anew and read the same text again. */
        RETRY,
        /** The fresh engine failed as well: show the message with the way to the phone's voice settings. */
        TELL,
        /** Failed again, but the user was told a moment ago: say nothing. */
        QUIET
    }

    /** The shortest time between two messages (ms of the phone's uptime clock). */
    static final long TELL_EVERY_MS = 30_000;

    private boolean told;
    /** When the last message was shown (uptime ms); meaningful only once {@link #told}. */
    private long toldAt;

    /**
     * One attempt to read a text failed at {@code now} (uptime ms). {@code secondTry}: this text was already
     * the one try again with a fresh engine. A first failure is always tried again, even right after a
     * message, because the engine may have come back since (an update finished, a voice was installed).
     */
    Step failed(boolean secondTry, long now) {
        if (!secondTry) return Step.RETRY;
        // a flag, not a starting value of toldAt: the uptime clock starts at 0 after a reboot
        if (told && now - toldAt < TELL_EVERY_MS) return Step.QUIET;
        told = true;
        toldAt = now;
        return Step.TELL;
    }
}
