package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One grammar question on a card, for the daily grammar review, "My mistakes" and "Find my level": pick an
 * answer (or tap the words in order, or type the answer), then right or wrong with the right answer, and a
 * link to the lesson. After a wrong answer also why ({@link GrammarWhy}) and the lesson's note on the mistake
 * ({@link CommonMistake}), in the explanation language. The screen is told the answer once (to record a mistake,
 * count, show Next).
 */
final class GrammarQuiz {
    private GrammarQuiz() { }

    interface Answered {
        /** {@code given}: the learner's answer as text; {@code correct}: the right one. */
        void answered(boolean ok, String given, String correct);

        /** "My order is right too" after a wrong order: counts it as right; null where that is not offered. */
        default Runnable rightAfterAll() {
            return null;
        }
    }

    /**
     * The question as kept in "My mistakes": the prompt, and its hint on a second line. An order question
     * lists its words in alphabetical order ("Put the words in order: er / geht / heute"), so the same sentence
     * is the same question however its words were shuffled.
     */
    static String questionText(Exercises.Question q) {
        return q.text();
    }

    /** The right answer as text. */
    static String correctText(Exercises.Question q) {
        if (q.type == Exercises.Question.ORDER) return q.explain;
        return q.answer >= 0 && q.answer < q.options.size() ? q.options.get(q.answer) : "";
    }

    static int green(Ui ui) {
        return GrammarViews.green(ui);
    }

    /**
     * The card of a question. {@code head}: a small line on top ("Question 1 of 3"); {@code lesson}: the lesson
     * it is from (its title and an "Open lesson" link are shown), may be null; {@code explain}: the language of
     * the lesson titles.
     */
    static LinearLayout card(Activity a, Ui ui, Exercises.Question q, String head, Grammar.Lesson lesson, Lang explain,
                             Answered done) {
        LinearLayout b = box(a, ui);
        header(a, ui, b, head, lesson, explain);
        TextView p = ui.text(18, ui.text, Ui.MEDIUM);
        Lang own = lang(q);
        p.setText(ScreenReader.prompt(q, own));
        p.setLineSpacing(0, 1.2f);
        GrammarViews.direction(p, Lang.EN);
        p.setTag("question");
        b.addView(p, Page.full(ui.dp(8), 0));
        if (!q.hint.isEmpty()) {
            TextView h = ui.text(14, ui.sub, Ui.REGULAR);
            GrammarViews.show(h, q.hint, Text.hasPersian(q.hint) ? Lang.FA : Lang.EN);
            b.addView(h, Page.full(ui.dp(4), 0));
        }
        TextView result = result(a, ui);
        LinearLayout why = whyBox(a);
        Answered reveal = (ok, given, correct) -> {
            show(a, ui, result, ok, ok ? "" : correct);
            if (!ok) {
                View link = b.findViewWithTag("lesson");
                if (link != null) link.setVisibility(View.VISIBLE);
                // why, and the lesson's note on the mistake (also when the lesson's title is not shown: the level test)
                GrammarViews.afterWrong(a, ui, why, q, lesson != null ? lesson : lessonOf(q), given, explain);
            }
            done.answered(ok, given, correct);
            Runnable mine = ok || q.type != Exercises.Question.ORDER ? null : done.rightAfterAll();
            if (mine != null) GrammarViews.mineRight(a, ui, why, () -> {
                mine.run();
                why.removeAllViews();
                show(a, ui, result, true, "");
                View link = b.findViewWithTag("lesson"), built = b.findViewWithTag("order");
                if (link != null) link.setVisibility(View.GONE);
                if (built instanceof TextView) {
                    ((TextView) built).setTextColor(green(ui));
                    Feel.right(built);
                }
            });
        };
        if (q.type == Exercises.Question.ORDER) order(a, ui, b, q, reveal);
        else choice(a, ui, b, q.options, q.answer, own, reveal);
        b.addView(result, Page.full(ui.dp(10), 0));
        b.addView(why, Page.full());
        lessonLink(a, ui, b, lesson, explain, true);
        return b;
    }

    /** The lesson a question is from (read already), or null. */
    private static Grammar.Lesson lessonOf(Exercises.Question q) {
        Grammar g = Lexicon.grammar();
        return g == null || q == null || q.lessonId == null ? null : g.get(q.lessonId);
    }

    /** The language a question's sentence and answers are in: its lesson's, or null when that is not known. */
    private static Lang lang(Exercises.Question q) {
        Grammar.Lesson l = lessonOf(q);
        return l == null ? null : l.lang;
    }

    /** Where the why and the lesson's note go under a wrong answer. */
    private static LinearLayout whyBox(Activity a) {
        LinearLayout w = new LinearLayout(a);
        w.setOrientation(LinearLayout.VERTICAL);
        return w;
    }

    /**
     * A card that asks for a typed answer (a kept mistake with no other answers to choose from). Checked
     * without case and the spaces around.
     */
    static LinearLayout typing(Activity a, Ui ui, String question, String correct, String head, Grammar.Lesson lesson,
                               Lang explain, Answered done) {
        LinearLayout b = box(a, ui);
        header(a, ui, b, head, lesson, explain);
        TextView p = ui.text(18, ui.text, Ui.MEDIUM);
        p.setText(question);
        p.setLineSpacing(0, 1.2f);
        Ui.bidi(p);
        p.setTag("question");
        b.addView(p, Page.full(ui.dp(8), 0));
        EditText field = new EditText(a);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setTextColor(ui.text);
        field.setHint(R.string.gq_type_answer);
        field.setHintTextColor(ui.sub);
        field.setContentDescription(a.getString(R.string.gq_type_answer));
        field.setBackground(ui.outline(ui.surface, ui.fieldLine, 14));
        field.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        b.addView(field, Page.full(ui.dp(10), 0));
        TextView check = ui.pill(a.getString(R.string.gq_check), true);
        TextView result = result(a, ui);
        LinearLayout why = whyBox(a);
        // answered once: a hardware Enter sends the editor action on key down and on key up, a quick second tap
        // on Check comes before it is hidden
        boolean[] answered = {false};
        Runnable go = () -> {
            String given = field.getText().toString().trim();
            if (given.isEmpty() || answered[0]) return;
            answered[0] = true;
            boolean ok = Exercises.foldAnswer(given, false).equals(Exercises.foldAnswer(correct, false));
            field.setEnabled(false);
            check.setEnabled(false);
            check.setVisibility(View.GONE);
            if (ok) Feel.right(field);
            else Feel.wrong(field);
            show(a, ui, result, ok, ok ? "" : correct);
            if (!ok) {
                View link = b.findViewWithTag("lesson");
                if (link != null) link.setVisibility(View.VISIBLE);
                GrammarViews.afterWrong(a, ui, why, null, explain, CommonMistake.note(lesson, explain, correct, given));
            }
            done.answered(ok, given, correct);
        };
        check.setOnClickListener(v -> go.run());
        field.setOnEditorActionListener((v, id, ev) -> {
            if (ev == null || ev.getAction() == KeyEvent.ACTION_DOWN) go.run();
            return true;
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = ui.dp(10);
        b.addView(check, cp);
        b.addView(result, Page.full(ui.dp(10), 0));
        b.addView(why, Page.full());
        lessonLink(a, ui, b, lesson, explain, true);
        return b;
    }

    /** A card with the answers {@code options} ({@code answer}: the right one's index) for a question in text. */
    static LinearLayout choiceCard(Activity a, Ui ui, String question, List<String> options, int answer, String head,
                                   Grammar.Lesson lesson, Lang explain, Answered done) {
        LinearLayout b = box(a, ui);
        header(a, ui, b, head, lesson, explain);
        TextView p = ui.text(18, ui.text, Ui.MEDIUM);
        p.setText(question);
        p.setLineSpacing(0, 1.2f);
        Ui.bidi(p);
        p.setTag("question");
        b.addView(p, Page.full(ui.dp(8), 0));
        TextView result = result(a, ui);
        LinearLayout why = whyBox(a);
        choice(a, ui, b, options, answer, lesson == null ? null : lesson.lang, (ok, given, correct) -> {
            show(a, ui, result, ok, ok ? "" : correct);
            if (!ok) {
                View link = b.findViewWithTag("lesson");
                if (link != null) link.setVisibility(View.VISIBLE);
                GrammarViews.afterWrong(a, ui, why, null, explain, CommonMistake.note(lesson, explain, correct, given));
            }
            done.answered(ok, given, correct);
        });
        b.addView(result, Page.full(ui.dp(10), 0));
        b.addView(why, Page.full());
        lessonLink(a, ui, b, lesson, explain, true);
        return b;
    }

    static String norm(String s) {
        return Text.clean(s).toLowerCase(Locale.ROOT).replaceAll("[.!?]+$", "").trim();
    }

    private static LinearLayout box(Activity a, Ui ui) {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.surface, 18));
        b.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        return b;
    }

    private static void header(Activity a, Ui ui, LinearLayout b, String head, Grammar.Lesson lesson, Lang explain) {
        if (head != null) {
            TextView num = ui.line(12, ui.accent, Ui.MEDIUM);
            num.setText(head);
            b.addView(num);
        }
        if (lesson != null) {
            TextView t = ui.text(13, ui.sub, Ui.MEDIUM);
            GrammarViews.show(t, lesson.title(explain) + " · " + lesson.level, explain);
            b.addView(t, Page.full(ui.dp(4), 0));
        }
    }

    private static TextView result(Activity a, Ui ui) {
        TextView r = ui.text(14, ui.sub, Ui.REGULAR);
        r.setVisibility(View.GONE);
        r.setLineSpacing(0, 1.2f);
        Ui.bidi(r);
        return r;
    }

    private static void show(Activity a, Ui ui, TextView result, boolean ok, String right) {
        result.setText(ok ? a.getString(R.string.correct) : a.getString(R.string.wrong));
        result.setTextColor(ok ? green(ui) : ui.danger);
        result.setVisibility(View.VISIBLE);
        ScreenReader.verdict(result, ok || right == null || right.isEmpty() ? result.getText()
                : result.getText() + ". " + a.getString(R.string.gq_right_answer, right));
        if (!ok && right != null && !right.isEmpty()) {
            TextView r = ui.text(15, green(ui), Ui.MEDIUM);
            r.setText(a.getString(R.string.gq_right_answer, right));
            Ui.bidi(r);
            ViewGroup parent = (ViewGroup) result.getParent();
            if (parent != null) parent.addView(r, parent.indexOfChild(result) + 1, Page.full(ui.dp(4), 0));
            else result.setText(a.getString(R.string.wrong) + "  " + right);
        }
    }

    /** "Open lesson" under a card: shown at once ({@code always}) or after a wrong answer. */
    private static void lessonLink(Activity a, Ui ui, LinearLayout b, Grammar.Lesson lesson, Lang explain, boolean always) {
        if (lesson == null) return;
        TextView open = ui.text(14, ui.accent, Ui.MEDIUM);
        open.setText(R.string.gq_open_lesson);
        open.setContentDescription(a.getString(R.string.gq_open_lesson_desc, lesson.title(explain)));
        open.setPadding(0, ui.dp(12), 0, ui.dp(4));
        open.setMinHeight(ui.dp(48));
        open.setGravity(Gravity.CENTER_VERTICAL);
        open.setTag("lesson");
        open.setVisibility(always ? View.VISIBLE : View.GONE);
        open.setOnClickListener(Ui.once(v -> GrammarViews.open(a, lesson)));
        b.addView(open, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void choice(Activity a, Ui ui, LinearLayout b, List<String> options, int answer, Lang lang, Answered done) {
        List<TextView> buttons = new ArrayList<>();
        for (int i = 0; i < options.size(); i++) {
            final int k = i;
            TextView o = ui.text(16, ui.text, Ui.REGULAR);
            o.setText(options.get(i));
            o.setContentDescription(ScreenReader.with(a, R.string.lesson_option_desc, options.get(i), lang));
            o.setMinHeight(ui.dp(48));
            o.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
            o.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 14), 14));
            o.setClickable(true);
            o.setFocusable(true);
            Ui.bidi(o);
            o.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            buttons.add(o);
            b.addView(o, Page.full(ui.dp(8), 0));
            o.setOnClickListener(v -> {
                for (TextView x : buttons) x.setClickable(false);
                boolean ok = k == answer;
                if (answer >= 0 && answer < buttons.size()) {
                    buttons.get(answer).setBackground(ui.outline(ui.surface, green(ui), 14));
                    buttons.get(answer).setTextColor(green(ui));
                }
                if (!ok) {
                    o.setBackground(ui.outline(ui.surface, ui.danger, 14));
                    o.setTextColor(ui.danger);
                    Feel.wrong(o);
                } else {
                    Feel.right(o);
                }
                done.answered(ok, options.get(k), answer >= 0 && answer < options.size() ? options.get(answer) : "");
            });
        }
    }

    /** Tap the words in order; tap the sentence to take the last word back. Checked when all are placed. */
    private static void order(Activity a, Ui ui, LinearLayout b, Exercises.Question q, Answered done) {
        TextView built = ui.text(17, ui.text, Ui.MEDIUM);
        built.setMinHeight(ui.dp(48));
        built.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        built.setBackground(ui.round(ui.bg, 12));
        built.setTag("order");
        built.setHint(R.string.order_hint);
        built.setHintTextColor(ui.sub);
        Lang lang = lang(q);
        ScreenReader.order(built, lang, false);
        b.addView(built, Page.full(ui.dp(10), 0));
        PracticeActivity.Flow words = new PracticeActivity.Flow(a, ui.dp(8));
        b.addView(words, Page.full(ui.dp(10), 0));
        List<String> placed = new ArrayList<>();
        List<TextView> chips = new ArrayList<>();
        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            built.setText(String.join(" ", placed));
            if (placed.size() < q.options.size()) {
                ScreenReader.order(built, lang, false);
                ScreenReader.focus(built);                 // the word tapped is gone from under the finger
            } else {
                for (TextView t : chips) t.setClickable(false);
                built.setClickable(false);
                String given = String.join(" ", placed);
                boolean ok = Exercises.ordered(q, given);
                built.setTextColor(ok ? green(ui) : ui.danger);
                if (ok) {
                    built.setText(q.explain);          // with its capital and full stop
                    Feel.right(built);
                } else Feel.wrong(built);
                ScreenReader.order(built, lang, true);
                done.answered(ok, given, q.explain);
            }
        };
        for (String w : q.options) {
            TextView chip = ui.pill(w, false);
            chip.setAllCaps(false);
            chip.setContentDescription(ScreenReader.with(a, R.string.lesson_word_desc, w, lang));
            chip.setOnClickListener(v -> {
                placed.add(w);
                chip.setVisibility(View.INVISIBLE);
                chip.setClickable(false);
                refresh[0].run();
            });
            chips.add(chip);
            words.addView(chip);
        }
        built.setOnClickListener(v -> {
            if (placed.isEmpty() || placed.size() == q.options.size()) return;
            String last = placed.remove(placed.size() - 1);
            for (TextView t : chips) if (t.getVisibility() == View.INVISIBLE && t.getText().toString().equals(last)) {
                t.setVisibility(View.VISIBLE);
                t.setClickable(true);
                break;
            }
            refresh[0].run();
        });
    }
}
