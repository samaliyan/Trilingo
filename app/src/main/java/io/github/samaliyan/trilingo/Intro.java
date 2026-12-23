package io.github.samaliyan.trilingo;

/**
 * The rules of the introduction ({@link OnboardingActivity}): who sees it, and that its questions (language, level,
 * language of the explanations) come first and are never left out. Three pages about the app follow; Skip leaves those.
 */
final class Intro {
    private Intro() { }

    /** The first page asks; {@link #PAGES} counts it and the pages about the app. */
    static final int QUESTIONS = 0, PAGES = 4;
    /** What {@link #next} and {@link #back} answer besides a page: the introduction is done; the app is left. */
    static final int DONE = -1, LEAVE = -2;

    /**
     * A new learner, who has to be asked. {@code pending}: asked before, not answered yet (the app was closed on the
     * questions, or opened the first time with a text from another app) — also when the app was updated since.
     * Whoever used the app before ({@code onboarded}, or an updated app with data) is not asked again.
     */
    static boolean asks(boolean onboarded, boolean pending, boolean neverUpdated, boolean unused) {
        return !onboarded && (pending || neverUpdated || unused);
    }

    /** The page after {@code page}. */
    static int next(int page) {
        return page < PAGES - 1 ? page + 1 : DONE;
    }

    /** The questions are answered by going on from them, not before. */
    static boolean answers(int from, int to) {
        return from == QUESTIONS && to != QUESTIONS && to != LEAVE;
    }

    /**
     * Back: the page before; on the questions a new learner leaves the app and is asked the next time. {@code first}: it
     * came by itself, at the first start; opened in Settings, Back goes to Settings, answered or not.
     */
    static int back(int page, boolean answered, boolean first) {
        return page > QUESTIONS ? page - 1 : answered || !first ? DONE : LEAVE;
    }

    /** Skip is offered on the pages about the app only, after the questions. */
    static boolean skippable(int page) {
        return page != QUESTIONS;
    }
}
