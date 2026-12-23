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

    /**
     * What the check found; {@code partial}: LanguageTool did not check (all of) it, only the app's own rules did;
     * {@code busy}: not because the phone is offline, but because the service refused (too many requests).
     */
    static final class Checked {
        final List<Exercises.Issue> issues;
        final boolean partial, busy;
        /** LanguageTool's own findings, before the app's were added. */
        private final List<Exercises.Issue> online;

        Checked(List<Exercises.Issue> issues, boolean partial, boolean busy, List<Exercises.Issue> online) {
            this.issues = issues;
            this.partial = partial;
            this.busy = busy;
            this.online = online;
        }
    }

    /**
     * After a correction was tapped: the text it makes and what is left of the service's findings, so {@link #run}
     * for that text needs no request while mistakes are left (ten corrections made eleven requests in a few
     * seconds, and the service refuses then). The last correction has the whole text checked again.
     */
    private static final class Left {
        final String text;
        final Lang lang;
        final List<Exercises.Issue> online;
        final boolean partial, busy;

        Left(Checked got, String s, Lang l, Exercises.Issue fixed, String r) {
            text = OnlineCheck.fixed(s, fixed, r);
            lang = l;
            online = OnlineCheck.left(s, got.online, fixed, r);
            partial = got.partial;
            busy = got.busy;
        }
    }

    private static volatile Left left;

    /**
     * Checks {@code s} (call it away from the main thread: it waits for the network and the dictionary). Null
     * when LanguageTool could not be reached and the app's own rules found nothing (nothing can be said);
     * partial when only some of the text (or none) was checked online.
     */
    static Checked run(Context app, String s, Lang l) {
        LearnerCheck.Words w = l == Lang.DE ? words(app) : null;
        List<Exercises.Issue> ours = LearnerCheck.check(s, l, w);
        Left known = left;
        left = null;
        if (known != null && known.lang == l && known.text.equals(s)) {
            List<Exercises.Issue> all = LearnerCheck.merge(s, known.online, ours, l, w);
            if (!all.isEmpty()) return new Checked(all, known.partial, known.busy, known.online);
        }
        List<Exercises.Issue> lt = new ArrayList<>();
        boolean failed = false, busy = false;
        String code = OnlineCheck.code(s, l);
        List<Integer> starts = TextChunks.starts(s, PART);
        // after a failure no more requests: offline or too many checks, the next part would fail the same way;
        // the parts already checked keep their results
        for (int k = 0; k < starts.size() && !failed; k++) {
            String part = TextChunks.part(s, starts, k);
            List<Exercises.Issue> found;
            try {
                found = Exercises.parseCheck(Net.post(Exercises.checkUrl(), Exercises.checkBody(part, code)));
            } catch (java.io.IOException | RuntimeException e) {
                found = null;
                busy = OnlineCheck.busy(e);
            }
            if (found == null) {
                failed = true;
            } else {
                int at = starts.get(k);
                for (Exercises.Issue i : found) lt.add(i.at(i.offset + at));
            }
        }
        if (l == Lang.EN) lt = OnlineCheck.english(s, lt);
        if (failed && !busy && lt.isEmpty() && ours.isEmpty()) return null;
        return new Checked(LearnerCheck.merge(s, lt, ours, l, w), failed, busy, lt);
    }

    /** What the app's own German rules need: the built-in dictionary (waits for it); null if it cannot be read. */
    private static LearnerCheck.Words words(Context app) {
        java.util.concurrent.CountDownLatch loaded = new java.util.concurrent.CountDownLatch(1);
        Lexicon.load(app, loaded::countDown);
        try {
            loaded.await(20, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Lexicon.dict(Lang.DE) == null ? null : LearnerCheck.words(Lexicon.dict(Lang.DE), Lexicon.nouns());
    }

    /** Why a check is {@code partial}: the service is busy, or else {@code offline} (a string of the screen's own). */
    static String why(Context c, Checked got, int offline) {
        return c.getString(!got.busy ? offline : got.issues.isEmpty() ? R.string.check_busy_none : R.string.check_busy);
    }

    /** What a screen reader says when the result is there: "2 possible mistakes", and whether the check was complete. */
    static String said(Context c, Lang l, Checked got, int offline) {
        int n = got.issues.size();
        String s = n > 0 ? c.getResources().getQuantityString(R.plurals.mistakes_found, n, n) : got.partial ? ""
                : c.getString(l == Lang.FA ? R.string.check_ok_persian : R.string.check_ok);
        return got.partial ? (s.isEmpty() ? "" : s + ". ") + why(c, got, offline) : s;
    }

    /** Where the result comes, while the text is being checked. */
    static android.view.View busy(Activity a, Ui ui) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.ProgressBar p = new android.widget.ProgressBar(a);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        p.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(p, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(R.string.check_busy_now);
        t.setPadding(ui.dp(10), 0, 0, 0);
        row.addView(t);
        return row;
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
    static void show(Activity a, Ui ui, LinearLayout results, String s, Lang l, Checked got, Fixer fixer, Current current) {
        new Shown(a, ui, results).show(s, l, got, fixer, current);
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

    void show(String s, Lang l, Checked got, Fixer fixer, Current current) {
        int green = ui.dark ? 0xFF4ADE80 : 0xFF15803D;
        List<Exercises.Issue> issues = got.issues;
        if (issues.isEmpty()) {
            if (got.partial) return;                         // not checked in full: the screen says why, nothing is "right"
            // for Persian the service has a handful of rules and the app none: finding nothing says little
            if (l == Lang.FA) note(getString(R.string.check_ok_persian), ui.sub);
            else note(getString(R.string.check_ok), green);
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
            // (a stronger red than elsewhere: it stands on a red tint)
            b.setSpan(new ForegroundColorSpan(ui.dark ? 0xFFF58F8A : 0xFFB2241D), a, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView marked = ui.text(18, ui.text, Ui.REGULAR);
        marked.setText(Ui.in(l, b));
        marked.setLineSpacing(0, 1.3f);
        GrammarViews.direction(marked, l);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        card.addView(ui.withSpeaker(marked, s, l));
        results.addView(card, Page.full(0, ui.dp(12)));
        note(getResources().getQuantityString(R.plurals.mistakes_found, issues.size(), issues.size()), ui.text);
        Ui.heading(results.getChildAt(results.getChildCount() - 1));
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
            w.setText(Ui.in(l, wrong));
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
                GrammarViews.explain(p, fa);
                p.setLineSpacing(0, 1.25f);
                c.addView(p, Page.full(ui.dp(4), 0));
            }
            if (!i.replacements.isEmpty()) {
                PracticeActivity.Flow fixes = new PracticeActivity.Flow(a, ui.dp(8));
                for (String r : i.replacements) {
                    TextView chip = ui.pill(r, false);
                    chip.setAllCaps(false);
                    chip.setContentDescription(Said.with(a, R.string.use_fix, l, r));
                    chip.setOnClickListener(v -> {
                        left = new Left(got, s, l, i, r);
                        fixer.fix(i, r);
                    });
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
                open.setGravity(android.view.Gravity.CENTER_VERTICAL);
                open.setMinHeight(ui.dp(48));
                open.setOnClickListener(Ui.once(v -> GrammarViews.open(a, lesson)));
                c.addView(open, Page.full());
            }
            results.addView(c, Page.full(ui.dp(4), ui.dp(8)));
        }
    }
    }
}
