package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Graded stories in the language being learned, A1 to B1, as in the reading apps learners like (LingQ,
 * Beelinguapp, Duolingo Stories): sentence by sentence, each with a speaker (normal or slow); a tap on a word
 * gives its meaning from the built-in dictionary with Save and Open in Translate; a tap on a sentence shows its
 * translation (or all translations at once); questions at the end check the story was understood; then
 * the story's sentences can be put in order or heard in the sentence drills.
 */
public final class StoriesActivity extends Activity {
    private static final String STATE_STORY = "story";

    private Ui ui;
    private Store store;
    private Page page;
    private Lang lang;
    /** The story being read, or null for the list. */
    private Stories.Story story;
    private boolean slow;
    /** The answer chosen for each question of the story being read (-1 none yet). */
    private int[] answers = new int[0];
    private String restore;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        lang = store.learning();
        page = new Page(this, ui, getString(R.string.stories));
        restore = saved == null ? null : saved.getString(STATE_STORY);
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Speech.warmUp(this);
        // the dictionary (a tapped word's meaning) and the stories
        Lexicon.load(this, () -> runOnUiThread(() -> Content.load(this, () -> {
            if (isDestroyed()) return;
            if (restore != null) for (Stories.Story s : Content.stories(lang)) if (s.key().equals(restore)) story = s;
            if (story != null) open(story);
            else list();
        })));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (story != null) out.putString(STATE_STORY, story.key());
    }

    @Override protected void onStop() {
        Speech.stop();
        super.onStop();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (story != null) {
            Speech.stop();
            story = null;
            list();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ the list

    private void list() {
        page.title.setText(R.string.stories);
        clearActions();
        LinearLayout c = page.content;
        c.removeAllViews();
        List<Stories.Story> all = Stories.upTo(Content.stories(lang), "C2");
        if (all.isEmpty()) {
            TextView t = ui.text(15, ui.sub, Ui.REGULAR);
            t.setText(R.string.stories_none);
            c.addView(t);
            return;
        }
        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(getString(R.string.stories_intro, lang.label));
        intro.setLineSpacing(0, 1.2f);
        c.addView(intro, Page.full(0, ui.dp(8)));
        Set<String> read = store.storiesRead();
        String mine = store.myLevel(lang), level = null;
        Lang explain = explain();
        for (Stories.Story s : all) {
            if (!s.level.equals(level)) {
                level = s.level;
                TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
                h.setText(level + " · " + Grammar.levelName(level, Lang.EN)
                        + (level.equals(mine) ? " · " + getString(R.string.your_level) : ""));
                h.setPadding(ui.dp(4), 0, 0, 0);
                c.addView(h, Page.full(ui.dp(12), ui.dp(6)));
            }
            boolean done = read.contains(readKey(s));
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
            r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
            r.setMinimumHeight(ui.dp(60));
            TextView t = ui.line(16, ui.text, Ui.MEDIUM);
            t.setText(s.title);
            r.addView(t);
            TextView n = ui.text(13, ui.sub, Ui.REGULAR);
            String note = s.title(explain) + "  ·  " + getResources().getQuantityString(R.plurals.n_sentences, s.lines.size(), s.lines.size())
                    + (done ? "  ·  " + getString(R.string.story_read) : "");
            n.setText(note);
            Ui.bidi(n);
            r.addView(n);
            r.setContentDescription(s.title + ". " + note);
            r.setOnClickListener(Ui.once(v -> open(s)));
            c.addView(r, Page.full(0, ui.dp(8)));
        }
    }

    /** The story's key with its language: the same title may be a German and an English story. */
    private String readKey(Stories.Story s) {
        return lang.code + ":" + s.key();
    }

    /** Persian, or the other language (English for German stories, German for English ones). */
    private Lang explain() {
        return store.explainLang() == Lang.FA ? Lang.FA : lang == Lang.DE ? Lang.EN : Lang.DE;
    }

    private void clearActions() {
        while (page.bar.getChildCount() > 2) page.bar.removeViewAt(2);
    }

    // ------------------------------------------------------------------ reading

    private void open(Stories.Story s) {
        story = s;
        answers = new int[s.questions.size()];
        java.util.Arrays.fill(answers, -1);
        if (s.questions.isEmpty()) store.setStoryRead(readKey(s));
        page.title.setText(s.title);
        clearActions();
        ImageButton all = ui.iconButton(Icons.Kind.PLAY, ui.text, getString(R.string.story_play_all));
        all.setOnClickListener(v -> say(s.text()));
        page.action(all);
        render();
        page.scroll.post(() -> page.scroll.scrollTo(0, 0));
    }

    private void render() {
        Stories.Story s = story;
        LinearLayout c = page.content;
        c.removeAllViews();
        Lang explain = explain();
        boolean showAll = store.storyTranslations();

        TextView sub = ui.text(14, ui.sub, Ui.REGULAR);
        sub.setText(s.level + " · " + s.title(explain));
        Ui.bidi(sub);
        c.addView(sub, Page.full(0, ui.dp(8)));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView tr = ui.pill(getString(R.string.story_translations), showAll);
        tr.setOnClickListener(v -> {
            store.setStoryTranslations(!store.storyTranslations());
            int y = page.scroll.getScrollY();
            render();
            page.scroll.post(() -> page.scroll.scrollTo(0, y));
        });
        tr.setContentDescription(getString(R.string.story_translations) + ", " + getString(showAll ? R.string.on : R.string.off));
        controls.addView(tr);
        TextView sl = ui.pill(getString(R.string.slow), slow);
        sl.setOnClickListener(v -> {
            slow = !slow;
            sl.setTextColor(slow ? ui.onAccent : ui.accent);
            sl.setBackground(ui.ripple(ui.round(slow ? ui.accent : ui.accentSoft, 20), 20));
            sl.setContentDescription(getString(R.string.slow) + ", " + getString(slow ? R.string.on : R.string.off));
        });
        sl.setContentDescription(getString(R.string.slow) + ", " + getString(slow ? R.string.on : R.string.off));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = ui.dp(8);
        controls.addView(sl, sp);
        c.addView(controls, Page.full(0, ui.dp(6)));
        TextView hint = ui.text(13, ui.sub, Ui.REGULAR);
        hint.setText(showAll ? R.string.story_hint_words : R.string.story_hint);
        c.addView(hint, Page.full(0, ui.dp(10)));

        for (Stories.Line l : s.lines) c.addView(sentence(l, explain, showAll), Page.full(0, ui.dp(8)));

        if (!s.questions.isEmpty()) {
            TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
            h.setText(R.string.story_questions);
            h.setPadding(ui.dp(4), 0, 0, 0);
            c.addView(h, Page.full(ui.dp(14), ui.dp(6)));
            for (int i = 0; i < s.questions.size(); i++) c.addView(question(i), Page.full(0, ui.dp(10)));
            int done = 0, right = 0;
            for (int i = 0; i < answers.length; i++) {
                if (answers[i] < 0) continue;
                done++;
                if (answers[i] == 0) right++;
            }
            if (done == answers.length) {
                TextView score = ui.text(15, ui.text, Ui.MEDIUM);
                score.setText(getString(R.string.score, right, answers.length));
                c.addView(score, Page.full(0, ui.dp(8)));
            }
        }

        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(R.string.story_practise);
        h.setPadding(ui.dp(4), 0, 0, 0);
        c.addView(h, Page.full(ui.dp(14), ui.dp(6)));
        LinearLayout row = new LinearLayout(this);
        View order = ui.actionPill(Icons.Kind.PEN, getString(R.string.word_order));
        order.setOnClickListener(Ui.once(v -> drill(SentenceDrillActivity.MODE_ORDER)));
        row.addView(order, sp(0));
        View listen = ui.actionPill(Icons.Kind.EAR, getString(R.string.listening));
        listen.setOnClickListener(Ui.once(v -> drill(SentenceDrillActivity.MODE_LISTEN)));
        row.addView(listen, sp(ui.dp(8)));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        c.addView(hs, Page.full(0, ui.dp(10)));

        Stories.Story next = next(s);
        if (next != null) {
            TextView n = ui.pill(getString(R.string.story_next, next.title), true);
            n.setOnClickListener(Ui.once(v -> open(next)));
            c.addView(n, Page.full(ui.dp(4), 0));
        }
    }

    private LinearLayout.LayoutParams sp(int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = left;
        return p;
    }

    /** The next story to read: the next one of the list not read yet, else the next one. */
    private Stories.Story next(Stories.Story s) {
        List<Stories.Story> all = Stories.upTo(Content.stories(lang), "C2");
        int at = all.indexOf(s);
        Set<String> read = store.storiesRead();
        for (int i = 1; i < all.size(); i++) {
            Stories.Story x = all.get((at + i) % all.size());
            if (!read.contains(readKey(x))) return x;
        }
        return at >= 0 && at + 1 < all.size() ? all.get(at + 1) : null;
    }

    private void drill(String mode) {
        startActivity(new Intent(this, SentenceDrillActivity.class).putExtra(SentenceDrillActivity.EXTRA_MODE, mode)
                .putExtra(SentenceDrillActivity.EXTRA_STORY, story.key()));
    }

    private void say(String text) {
        Speech.speak(this, text, lang, slow ? Ui.SLOW_RATE : 1f);
    }

    /** A sentence: its words to tap, a speaker, and its translation (shown, or shown on a tap). */
    private View sentence(Stories.Line l, Lang explain, boolean showAll) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.ripple(ui.round(ui.surface, 16), 16));
        card.setPadding(ui.dp(14), ui.dp(6), ui.dp(4), ui.dp(10));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = ui.text(18, ui.text, Ui.REGULAR);
        t.setText(tappable(l.text));
        t.setMovementMethod(LinkMovementMethod.getInstance());
        t.setHighlightColor(ui.accentSoft);
        t.setLineSpacing(0, 1.25f);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton speak = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.speak_short, lang.label));
        speak.setOnClickListener(v -> say(l.text));
        top.addView(speak, ui.speakParams());
        card.addView(top, Page.full());
        TextView m = ui.text(15, ui.sub, Ui.REGULAR);
        m.setText(l.meaning(explain));
        m.setLineSpacing(0, 1.2f);
        Ui.bidi(m);
        m.setPadding(0, 0, ui.dp(10), 0);
        m.setVisibility(showAll ? View.VISIBLE : View.GONE);
        card.addView(m, Page.full());
        // a tap on the sentence (not on a word) shows or hides its translation
        View.OnClickListener toggle = v -> m.setVisibility(m.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        card.setOnClickListener(toggle);
        t.setOnClickListener(toggle);
        card.setContentDescription(l.text);
        return card;
    }

    /** The sentence with each word a link to its meaning. */
    private CharSequence tappable(String text) {
        SpannableString s = new SpannableString(text);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*").matcher(text);
        while (m.find()) {
            String w = m.group();
            if (w.matches("\\d+")) continue;
            s.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) {
                    // the tap is a word's, not the sentence's (the TextView's own click would hide the translation)
                    v.cancelPendingInputEvents();
                    WordSheet.show(StoriesActivity.this, ui, w.replace('’', '\''), lang, getString(R.string.stories));
                }

                @Override public void updateDrawState(TextPaint p) {
                    p.setColor(ui.text);
                    p.setUnderlineText(false);
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    /** A question with its answers in an order of its own (the right one is not always first). */
    private View question(int qi) {
        Stories.Question q = story.questions.get(qi);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        box.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(q.question);
        box.addView(t, Page.full(0, ui.dp(8)));
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < q.answers.size(); i++) order.add(i);
        Collections.shuffle(order, new Random(story.key().hashCode() * 31L + qi));
        int chosen = answers[qi];
        for (int i : order) {
            TextView a = ui.text(15, ui.text, Ui.REGULAR);
            a.setText(q.answers.get(i));
            a.setMinHeight(ui.dp(44));
            a.setGravity(Gravity.CENTER_VERTICAL);
            a.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
            if (chosen < 0) {
                a.setBackground(ui.ripple(ui.outline(ui.bg, ui.line, 12), 12));
                a.setOnClickListener(v -> {
                    answers[qi] = i;
                    Store.notebook(this).practiced(i == 0, System.currentTimeMillis());
                    boolean all = true;
                    for (int x : answers) all &= x >= 0;
                    if (all) store.setStoryRead(readKey(story));
                    int y = page.scroll.getScrollY();
                    render();
                    page.scroll.post(() -> page.scroll.scrollTo(0, y));
                });
            } else {
                boolean right = i == 0, picked = i == chosen;
                a.setBackground(right ? ui.outline(ui.accentSoft, ui.accent, 12)
                        : picked ? ui.outline(ui.bg, ui.danger, 12) : ui.outline(ui.bg, ui.line, 12));
                if (picked && !right) a.setTextColor(ui.danger);
                a.setContentDescription(q.answers.get(i) + (right ? ". " + getString(R.string.right_answer) : picked ? ". " + getString(R.string.wrong) : ""));
            }
            box.addView(a, Page.full(0, ui.dp(6)));
        }
        return box;
    }
}
