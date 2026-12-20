package io.github.samaliyan.trilingo;

/**
 * Voice and microphone (1.76). The phone's voice stopping after it started: what is done when reading aloud
 * fails — try once more with a new engine, then tell the user (at most once every 30 seconds), else stay
 * quiet. And when a refused microphone is "refused for good", so that the app's settings are offered instead
 * of a toast. No Android.
 */
public class SpeechRetryTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    public static void main(String[] args) {
        firstFailureRetries();
        secondFailureTells();
        tellsAtMostEvery30s();
        retryNeverCountsAsTold();
        earlyClock();
        micRefusedForGood();
        startAgainRule();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void firstFailureRetries() {
        SpeechRetry r = new SpeechRetry();
        eq(SpeechRetry.Step.RETRY, r.failed(false, 1_000), "a first failure is tried again");
        eq(SpeechRetry.Step.RETRY, r.failed(false, 1_001), "every new text is tried again once");
        // even right after a message: a new tap still gets its one new try (the engine may be back)
        r.failed(true, 2_000);
        eq(SpeechRetry.Step.RETRY, r.failed(false, 2_001), "a new text after a message is tried again");
    }

    static void secondFailureTells() {
        SpeechRetry r = new SpeechRetry();
        eq(SpeechRetry.Step.TELL, r.failed(true, 5_000), "the second try failing tells the user");
    }

    static void tellsAtMostEvery30s() {
        SpeechRetry r = new SpeechRetry();
        eq(SpeechRetry.Step.TELL, r.failed(true, 10_000), "first message");
        eq(SpeechRetry.Step.QUIET, r.failed(true, 10_001), "not on the next tap");
        eq(SpeechRetry.Step.QUIET, r.failed(true, 10_000 + SpeechRetry.TELL_EVERY_MS - 1), "not before 30 s");
        eq(SpeechRetry.Step.TELL, r.failed(true, 10_000 + SpeechRetry.TELL_EVERY_MS), "again after 30 s");
        eq(SpeechRetry.Step.QUIET, r.failed(true, 10_000 + SpeechRetry.TELL_EVERY_MS + 5), "the 30 s count again from there");
        eq(30_000L, SpeechRetry.TELL_EVERY_MS, "the pause between messages is 30 seconds");
    }

    static void retryNeverCountsAsTold() {
        SpeechRetry r = new SpeechRetry();
        for (int i = 0; i < 5; i++) r.failed(false, 100 + i);
        eq(SpeechRetry.Step.TELL, r.failed(true, 200), "retries alone do not use up the message");
    }

    static void earlyClock() {
        // the phone's uptime clock starts at 0: a message is still given in the first 30 s after boot
        SpeechRetry r = new SpeechRetry();
        eq(SpeechRetry.Step.TELL, r.failed(true, 0), "a message at uptime 0");
        eq(SpeechRetry.Step.QUIET, r.failed(true, 1), "then quiet");
        SpeechRetry s = new SpeechRetry();
        ok(s.failed(true, 3) == SpeechRetry.Step.TELL, "a message shortly after boot");
    }

    static void micRefusedForGood() {
        // the first refusal: Android may ask again (8–10 without the checkbox, 11+ after one refusal), or the
        // question was only dismissed — the short note, not "go to settings"
        ok(!PermissionAsk.blocked(false, true), "first refusal, will ask again: no dialog");
        ok(!PermissionAsk.blocked(false, false), "first question dismissed (11+): no dialog");
        // refused before, and Android would ask again: still the note
        ok(!PermissionAsk.blocked(true, true), "refused again without 'don't ask again': no dialog");
        // refused before, and Android will not ask again: ticked "don't ask again", the second refusal on 11+,
        // or Android answered at once without showing anything (the Record button seemed dead)
        ok(PermissionAsk.blocked(true, false), "refused for good: the settings dialog");
        // sequences, with what is remembered between them
        boolean before = false;
        // dismissed twice (11+): the hint stays false, nothing is remembered, never the dialog
        for (int i = 0; i < 2; i++) {
            ok(!PermissionAsk.blocked(before, false), "dismissed, time " + (i + 1) + ": no dialog");
            before = PermissionAsk.remember(before, false);
        }
        ok(!before, "a dismissal is not remembered as a refusal");
        // refused, then refused again (11+: Android stops asking after the second)
        ok(!PermissionAsk.blocked(before, true), "first real refusal: no dialog");
        before = PermissionAsk.remember(before, true);
        ok(before, "a real refusal is remembered");
        ok(PermissionAsk.blocked(before, false), "second refusal, Android will not ask again: the dialog");
        ok(PermissionAsk.remember(before, false), "stays remembered");
    }

    /**
     * fix-r6: an engine that failed to start (or never answered: it then counts as failed after the time-out)
     * is started again on a later call after 30 s, but at once when the learner comes back to a screen (from
     * installing a voice), so that "no voice" does not stay after the voice was installed.
     */
    static void startAgainRule() {
        ok(!SpeechRetry.startAgain(10_000, 10_000 + SpeechRetry.START_RETRY_MS - 1, false), "not on every tap");
        ok(SpeechRetry.startAgain(10_000, 10_000 + SpeechRetry.START_RETRY_MS, false), "after the wait");
        ok(SpeechRetry.startAgain(10_000, 10_001, true), "at once when the learner comes back");
        ok(SpeechRetry.START_TIMEOUT_MS >= 15_000 && SpeechRetry.START_TIMEOUT_MS <= 30_000, "a start answers within 15-30 s (a slow phone is not given up)");
    }
}
