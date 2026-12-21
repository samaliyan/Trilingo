package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Checking a text the learner wrote, shared by "Check a sentence" and the writing practice: LanguageTool (the
 * text in parts no longer than it takes in one request) together with the app's own rules for the mistakes
 * learners make most, and the results shown as on the Check screen (the text with its mistakes marked, each
 * with its explanation in English and Persian, the corrections to tap and the grammar lesson).
 */
final class SentenceCheck {
    private SentenceCheck() {
    }

    /** The most characters sent to LanguageTool in one request (its free service takes more; a margin). */
    static final int PART = 6000;

    /** What the check found; {@code partial}: LanguageTool could not be reached, only the app's own rules. */
    static final class Checked {
        final List<Exercises.Issue> issues;
        final boolean partial;

        Checked(List<Exercises.Issue> issues, boolean partial) {
            this.issues = issues;
            this.partial = partial;
        }
    }

    /**
     * Checks {@code s} (call it away from the main thread: it waits for the network and the dictionary). Null
     * when LanguageTool could not be reached and the app's own rules found nothing (nothing can be said);
     * partial when only some of the text (or none) was checked online.
     */
    static Checked run(Context app, String s, Lang l) {
        List<Exercises.Issue> lt = new ArrayList<>();
        boolean failed = false;
        List<Integer> starts = TextChunks.starts(s, PART);
        // after a failure no more requests: offline or too many checks, the next part would fail the same way;
        // the parts already checked keep their results
        for (int k = 0; k < starts.size() && !failed; k++) {
            String part = TextChunks.part(s, starts, k);
            List<Exercises.Issue> found;
            try {
                found = Exercises.parseCheck(Net.post(Exercises.checkUrl(), Exercises.checkBody(part, l)));
            } catch (java.io.IOException | RuntimeException e) {
                found = null;
            }
            if (found == null) {
                failed = true;
            } else {
                int at = starts.get(k);
                for (Exercises.Issue i : found) lt.add(i.at(i.offset + at));
            }
        }
        // the app's own rules for the mistakes learners make most (they need the built-in dictionary)
        LearnerCheck.Words w = null;
        if (l == Lang.DE) {
            java.util.concurrent.CountDownLatch loaded = new java.util.concurrent.CountDownLatch(1);
            Lexicon.load(app, loaded::countDown);
            try {
                loaded.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (Lexicon.dict(Lang.DE) != null) w = LearnerCheck.words(Lexicon.dict(Lang.DE), Lexicon.nouns());
        }
        List<Exercises.Issue> ours = LearnerCheck.check(s, l, w);
        if (failed && lt.isEmpty()) return ours.isEmpty() ? null : new Checked(ours, true);
        return new Checked(LearnerCheck.merge(s, lt, ours, l, w), failed);
    }

    /** Takes a correction: the text with {@code replacement} for the mistake (the screen then checks again). */
    interface Fixer {
        void fix(Exercises.Issue issue, String replacement);
    }

    /** Whether the results being shown still belong to the text on screen (checked again or changed: not). */
    interface Current {
        boolean still();
    }

    /** Shows the results under {@code results}, as the Check screen does. */
    static void show(Activity a, Ui ui, LinearLayout results, String s, Lang l, List<Exercises.Issue> issues, Fixer fixer,
                     Current current) {
        new Shown(a, ui, results).show(s, l, issues, fixer, current);
    }

    /** A line of text under the results (a check that failed, or offline). */
    static void note(Activity a, Ui ui, LinearLayout results, String msg, int color) {
        new Shown(a, ui, results).note(msg, color);
    }

    /** The views of one result (the code as it was in CheckActivity). */
    private static final class Shown {
        private final Activity a;
        private final Ui ui;
        private final LinearLayout results;

        Shown(Activity a, Ui ui, LinearLayout results) {
            this.a = a;
            this.ui = ui;
            this.results = results;
        }

        private String getString(int id, Object... args) {
            return a.getString(id, args);
        }

        private android.content.res.Resources getResources() {
            return a.getResources();
        }

        void note(String msg, int color) {
        TextView t = ui.text(16, color, Ui.MEDIUM);
        t.setText(msg);
        t.setLineSpacing(0, 1.2f);
        results.addView(t, Page.full(ui.dp(4), 0));
    }

    /**
     * Suggests the lesson of the first mistake that has one. A mistake counts once: checking the same sentence
     * again (or after taking a fix for another mistake) does not count it twice.
     */
    void suggest(String s, Lang l, List<Exercises.Issue> issues) {
        Grammar g = Lexicon.grammar();
        if (g == null) return;
        for (Exercises.Issue i : issues) {
            String id = i.rule.startsWith(LearnerCheck.PREFIX) ? LearnerCheck.lesson(i.rule) : Exercises.lessonFor(i, l);
            if (id != null && g.get(id) != null) {
                String key = l.code + "|" + i.rule + "|" + i.offset + "|" + Integer.toHexString(s.hashCode());
                Store.grammarProgress(a).suggest(id, key, System.currentTimeMillis());
                break;
            }
        }
    }

    void show(String s, Lang l, List<Exercises.Issue> issues, Fixer fixer, Current current) {
        int green = ui.dark ? 0xFF4ADE80 : 0xFF15803D;
        if (issues.isEmpty()) {
            note(getString(R.string.check_ok), green);
            // the sentence, right as it is: hear how it sounds
            if (Speech.canSpeak(l)) {
                TextView said = ui.text(16, ui.text, Ui.REGULAR);
                said.setText(s);
                said.setLineSpacing(0, 1.2f);
                GrammarViews.direction(said, l);
                results.addView(ui.withSpeaker(said, s, l), Page.full(ui.dp(8), 0));
            }
            return;
        }
        // the sentence with the mistakes marked
        SpannableStringBuilder b = new SpannableStringBuilder(s);
        for (Exercises.Issue i : issues) {
            int a = Math.max(0, Math.min(s.length(), i.offset)), e = Math.max(a, Math.min(s.length(), i.offset + i.length));
            b.setSpan(new BackgroundColorSpan(ui.dark ? 0x55F0605A : 0x33DC3B33), a, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new ForegroundColorSpan(ui.danger), a, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView marked = ui.text(18, ui.text, Ui.REGULAR);
        marked.setText(b);
        marked.setLineSpacing(0, 1.3f);
        GrammarViews.direction(marked, l);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        card.addView(ui.withSpeaker(marked, s, l));
        results.addView(card, Page.full(0, ui.dp(12)));
        note(getResources().getQuantityString(R.plurals.mistakes_found, issues.size(), issues.size()), ui.text);
        // the lesson for the first mistake that has one is suggested on the Grammar screen (once the lessons are read)
        if (Lexicon.grammar() != null) suggest(s, l, issues);
        else {
            Lexicon.load(a, () -> a.runOnUiThread(() -> {
                if (current.still() && !a.isDestroyed()) suggest(s, l, issues);
            }));
        }

        for (Exercises.Issue i : issues) {
            LinearLayout c = new LinearLayout(a);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackground(ui.round(ui.surface, 18));
            c.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(14));
            // (numbers from the service: a negative or huge one must not end the app)
            int wa = Math.max(0, Math.min(s.length(), i.offset));
            int wb = Math.max(wa, (int) Math.min(s.length(), (long) i.offset + i.length));
            String wrong = s.substring(wa, wb);
            TextView w = ui.text(16, ui.danger, Ui.MEDIUM);
            w.setText(wrong);
            GrammarViews.direction(w, l);
            c.addView(w);
            TextView m = ui.text(15, ui.text, Ui.REGULAR);
            m.setText(i.message);
            m.setLineSpacing(0, 1.2f);
            GrammarViews.direction(m, l == Lang.FA ? Lang.FA : Lang.EN);
            c.addView(m, Page.full(ui.dp(4), 0));
            String fa = !i.persian.isEmpty() ? i.persian : CheckMessages.persian(i);
            if (fa != null && !fa.isEmpty() && l != Lang.FA) {
                TextView p = ui.text(15, ui.sub, Ui.REGULAR);
                p.setText(fa);
                p.setLineSpacing(0, 1.25f);
                GrammarViews.direction(p, Lang.FA);
                c.addView(p, Page.full(ui.dp(4), 0));
            }
            if (!i.replacements.isEmpty()) {
                PracticeActivity.Flow fixes = new PracticeActivity.Flow(a, ui.dp(8));
                for (String r : i.replacements) {
                    TextView chip = ui.pill(r, false);
                    chip.setAllCaps(false);
                    chip.setContentDescription(getString(R.string.use_fix, r));
                    chip.setOnClickListener(v -> fixer.fix(i, r));
                    fixes.addView(chip);
                }
                c.addView(fixes, Page.full(ui.dp(8), 0));
            }
            String lessonId = i.rule.startsWith(LearnerCheck.PREFIX) ? LearnerCheck.lesson(i.rule) : Exercises.lessonFor(i, l);
            Grammar g = Lexicon.grammar();
            if (lessonId != null && g != null && g.get(lessonId) != null) {
                Grammar.Lesson lesson = g.get(lessonId);
                TextView open = ui.text(14, ui.accent, Ui.MEDIUM);
                open.setText(getString(R.string.open_lesson, lesson.title(Lang.EN)));
                open.setPadding(0, ui.dp(10), 0, 0);
                open.setOnClickListener(v -> GrammarViews.open(a, lesson));
                c.addView(open, Page.full());
            }
            results.addView(c, Page.full(ui.dp(4), ui.dp(8)));
        }
    }
    }
}
