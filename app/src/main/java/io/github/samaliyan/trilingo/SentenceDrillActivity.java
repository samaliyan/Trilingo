package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Two drills on whole sentences of the graded stories and the situation phrases, eight at a time:
 * <ul>
 * <li>Word order: the meaning is shown, the sentence's words are tiles to tap in order (a tap on a placed
 * tile takes it back). German puts the verb second or at the end, which Persian does not: this is where it is
 * learned. A sentence put wrong comes back at the end of the round; and since a sentence can often be said in
 * another right order (the most common complaint about such drills), "My order is right too" counts it.</li>
 * <li>Listening: the sentence is said (again, or slowly, with a tap), four meanings to choose from; the
 * sentence is shown after the answer.</li>
 * </ul>
 * The sentences of one story or one situation, or of all stories up to the learner's level and all phrases;
 * about half of a round with the learner's own saved words when there are such sentences ({@link OwnWords}).
 * A wrong word order is explained ({@link OrderHelp}): the tiles out of place are marked, the conjugated verb
 * is shown in the right sentence, the rule is said in one line (after weil the verb goes to the end, like in
 * Persian; in a main clause it comes second), with a button to its grammar lesson.
 */
public final class SentenceDrillActivity extends Activity {
    static final String EXTRA_MODE = "mode", EXTRA_STORY = "story", EXTRA_SITUATION = "situation";
    static final String MODE_ORDER = "order", MODE_LISTEN = "listen";
    private static final int N = 8;

    private Ui ui;
    private Store store;
    private Page page;
    private Lang lang, explain;
    private boolean order;
    /** Sentences to ask, in order; one answered wrong is added again at the end (once). */
    private final List<Stories.Line> queue = new ArrayList<>();
    private final Set<Stories.Line> again = new HashSet<>();
    /** Other sentences, for the wrong meanings of the listening drill. */
    private final List<Stories.Line> others = new ArrayList<>();
    private List<Stories.Line> pool = new ArrayList<>();
    private int at, right;
    /** The answer shown, recorded for the progress page when the next sentence comes ("My order is right too" may change it). */
    private Boolean unrecorded;
    /** The sentence (its place in the round) whose wrong answer is already recorded. */
    private int recordedWrong = -1;
    private long seed;
    /** Word order: the tiles' words, and the indices of the tiles placed so far. */
    private List<String> tiles = new ArrayList<>();
    private final List<Integer> placed = new ArrayList<>();
    /** Word order: the other right orders of the sentence (Heute gehe ich …, Ich gehe heute …). */
    private List<List<String>> also = new ArrayList<>();
    private boolean answered, voiceAnswered;
    /** The places in {@link #pool} of the sentences with the learner's own words. */
    private Set<Integer> own = java.util.Collections.emptySet();
    /** Counts the matchings of the learner's words (a result for another build is dropped). */
    private int matching;
    /** The round of before the screen was made anew, until it is shown again (saved again if turned meanwhile). */
    private Bundle restoring;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        lang = store.learning();
        explain = Profile.translationLang(store, lang);
        order = !MODE_LISTEN.equals(getIntent().getStringExtra(EXTRA_MODE));
        page = new Page(this, ui, getString(order ? R.string.word_order : R.string.listening));
        seed = saved == null ? System.nanoTime() : saved.getLong("seed");
        restoring = saved != null && saved.getIntArray("queue") != null ? saved : null;
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Speech.whenReady(this, voiceReady);
        // the tables of the first sentence are built while the texts are read
        if (order) Lexicon.load(this, () -> new Thread(() -> WordOrders.warmUp(lang, Lexicon.dict(lang), Lexicon.nouns()), "orders").start());
        Lexicon.load(this, () -> runOnUiThread(() -> Content.load(this, () -> {
            if (isDestroyed()) return;
            build();
            List<String> texts = new ArrayList<>();
            for (Stories.Line l : pool) texts.add(l.text);
            int ticket = ++matching;
            ShadowingActivity.matchOwn(this, lang, texts, got -> {
                if (ticket != matching) return;
                own = got;
                Bundle r = restoring;
                restoring = null;
                if (r == null || !restore(r)) start();
            });
        })));
    }

    private final Runnable voiceReady = () -> {
        if (isDestroyed()) return;
        voiceAnswered = true;
        // the listening drill waits for the voice: it is said as soon as there is one
        if (!order && Content.loaded() && !queue.isEmpty() && !answered) {
            render();
            sayByItself();
        }
    };

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("seed", seed);
        if (queue.isEmpty()) {
            // turned again before the round of before was shown (the own words still being matched): kept as it was
            Bundle r = restoring;
            if (r == null) return;
            out.putIntArray("queue", r.getIntArray("queue"));
            out.putIntArray("again", r.getIntArray("again"));
            out.putInt("at", r.getInt("at"));
            out.putInt("right", r.getInt("right"));
            out.putInt("unrecorded", r.getInt("unrecorded", -1));
            out.putBoolean("answered", r.getBoolean("answered"));
            out.putIntArray("placed", r.getIntArray("placed"));
            return;
        }
        // the round (by place in the sentence list, which is built again the same way)
        out.putIntArray("queue", indices(queue));
        out.putIntArray("again", indices(new ArrayList<>(again)));
        out.putInt("at", at);
        out.putInt("right", right);
        out.putInt("unrecorded", unrecorded == null ? -1 : unrecorded ? 1 : 0);
        out.putBoolean("answered", answered);
        int[] tapped = new int[answered ? 0 : placed.size()];
        for (int i = 0; i < tapped.length; i++) tapped[i] = placed.get(i);
        out.putIntArray("placed", tapped);
    }

    /** Back within the round asks (its answers count); before the first answer and after the last one it leaves. */
    @Override public void onBackPressed() {
        int answers = at + (answered ? 1 : 0);
        LeaveRound.ask(this, ui, answers > 0 && answers < queue.size(), R.string.round_quit_kept, this::finish);
    }

    private int[] indices(List<Stories.Line> lines) {
        int[] out = new int[lines.size()];
        for (int i = 0; i < out.length; i++) out[i] = pool.indexOf(lines.get(i));
        return out;
    }

    /** The round as it was before Android closed the app in the background; false when it cannot be. */
    private boolean restore(Bundle in) {
        int[] q = in.getIntArray("queue"), a = in.getIntArray("again");
        if (q == null || a == null) return false;
        List<Stories.Line> lines = new ArrayList<>();
        for (int i : q) {
            if (i < 0 || i >= pool.size()) return false;
            lines.add(pool.get(i));
        }
        queue.clear();
        queue.addAll(lines);
        again.clear();
        for (int i : a) if (i >= 0 && i < pool.size()) again.add(pool.get(i));
        at = Math.max(0, Math.min(in.getInt("at"), queue.size()));
        right = in.getInt("right");
        int u = in.getInt("unrecorded", -1);
        unrecorded = u < 0 ? null : u == 1;
        // an answered sentence is not asked again (it would count twice): on to the next one
        if (in.getBoolean("answered") && at < queue.size()) {
            record();
            at++;
        }
        show();
        // the tiles of the sentence being built (the same seed gives the same tiles)
        int[] tapped = in.getBoolean("answered") ? null : in.getIntArray("placed");
        if (order && tapped != null && tapped.length > 0 && at < queue.size()) {
            for (int i : tapped) if (i >= 0 && i < tiles.size() && !placed.contains(i)) placed.add(i);
            render();
        }
        return true;
    }

    /** Between onStart and onStop: a sentence ready while the app is in the background is not said then. */
    private boolean onScreen, startedOnce;

    @Override protected void onStart() {
        super.onStart();
        onScreen = true;
        if (startedOnce && !order && !queue.isEmpty() && !answered) sayByItself();       // back: said now
        startedOnce = true;
    }

    @Override protected void onStop() {
        onScreen = false;
        Speech.stop();
        super.onStop();
    }

    @Override protected void onPause() {
        // (the answer counts now: the app may be closed from the recents; "My order is right too" adds to it)
        record();
        super.onPause();
    }

    private void record() {
        if (unrecorded == null) return;
        if (!unrecorded) recordedWrong = at;
        Store.notebook(this).practiced(unrecorded, System.currentTimeMillis());
        unrecorded = null;
    }

    @Override protected void onDestroy() {
        Speech.cancel(voiceReady);
        super.onDestroy();
    }

    /** The sentences to practise and the sentences for wrong meanings. */
    private void build() {
        String storyKey = getIntent().getStringExtra(EXTRA_STORY), situation = getIntent().getStringExtra(EXTRA_SITUATION);
        List<Stories.Story> stories = Content.stories(lang);
        List<Stories.Line> chosen = new ArrayList<>(), all = new ArrayList<>();
        String level = store.myLevel(lang);
        all.addAll(Stories.sentences(stories, level, 2, 14));
        all.addAll(Phrases.lines(Content.phrases(), lang));
        if (storyKey != null) {
            for (Stories.Story s : stories) if (s.key().equals(storyKey)) chosen.addAll(s.lines);
        } else if (situation != null) {
            for (Phrases.Situation s : Content.phrases())
                if (s.name.equals(situation)) for (Phrases.Phrase p : s.phrases) chosen.add(p.asLine(lang));
        } else {
            chosen.addAll(all);
        }
        // a sentence of 3 to 12 words: shorter is no drill, longer too many tiles for a phone
        pool = new ArrayList<>();
        for (Stories.Line l : chosen) {
            int n = l.words();
            if (n >= 3 && n <= 12) pool.add(l);
        }
        others.clear();
        others.addAll(all);
        for (Stories.Story s : stories) others.addAll(s.lines);
    }

    private void start() {
        queue.clear();
        again.clear();
        for (int i : OwnWords.round(pool.size(), N, seed, own)) queue.add(pool.get(i));
        at = 0;
        right = 0;
        show();
    }

    private void show() {
        answered = false;
        placed.clear();
        if (at < queue.size()) {
            Stories.Line l = queue.get(at);
            also = order ? WordOrders.others(l.text, lang, Lexicon.dict(lang), Lexicon.nouns()) : new ArrayList<>();
            tiles = SentenceDrills.shuffled(l.text, seed + at, also);
        }
        render();
        if (!order && at < queue.size()) sayByItself();
    }

    /** The sentence to hear, said without a tap: not over a screen reader, whose user taps "Listen again". */
    private void sayByItself() {
        if (!Feel.screenReader(this)) say(false);
    }

    /** A screen reader goes on with {@code tag}'s view of the page drawn anew. */
    private void focus(String tag) {
        ScreenReader.focus(page.content.findViewWithTag(tag));
    }

    private void say(boolean slow) {
        if (at >= queue.size() || !voiceAnswered || !Speech.has(lang) || !onScreen) return;
        Speech.speak(this, queue.get(at).text, lang, slow ? Ui.SLOW_RATE : 1f);
    }

    private void render() {
        LinearLayout c = page.content;
        c.removeAllViews();
        if (pool.isEmpty()) {
            TextView t = ui.text(15, ui.sub, Ui.REGULAR);
            t.setText(R.string.drill_no_sentences);
            c.addView(t);
            return;
        }
        if (at >= queue.size()) {
            done(c);
            return;
        }
        TextView count = ui.text(13, ui.sub, Ui.REGULAR);
        count.setText(getString(R.string.n_of_m, Math.min(at + 1, queue.size()), queue.size()));
        c.addView(count, Page.full(0, ui.dp(8)));
        if (order) renderOrder(c);
        else renderListen(c);
    }

    // ------------------------------------------------------------------ word order

    private void renderOrder(LinearLayout c) {
        Stories.Line l = queue.get(at);
        TextView task = ui.text(14, ui.sub, Ui.REGULAR);
        task.setText(R.string.order_task);
        c.addView(task, Page.full(0, ui.dp(4)));
        TextView meaning = ui.text(19, ui.text, Ui.MEDIUM);
        meaning.setText(l.meaning(explain));
        meaning.setLineSpacing(0, 1.2f);
        Ui.bidi(meaning);
        meaning.setTag("question");
        c.addView(meaning, Page.full(0, ui.dp(12)));

        // the sentence being built
        PracticeActivity.Flow built = new PracticeActivity.Flow(this, ui.dp(8));
        built.setMinimumHeight(ui.dp(52));
        built.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        built.setBackground(ui.outline(ui.bg, answered ? (orderRight() ? ui.good : ui.danger) : ui.fieldLine, 14));
        // a wrong order: the tiles out of place are marked
        boolean[] off = null;
        // the right order the learner came closest to, when it is another one than the sentence's and can be shown
        String near = null;
        if (answered && !placed.isEmpty() && !orderRight()) {
            List<String> closest = OrderHelp.closest(chosen(), l.text, also);
            if (WordOrders.among(closest, also)) near = WordOrders.written(closest, l.text, lang, Lexicon.dict(lang));
            off = near == null ? OrderHelp.outOfPlace(chosen(), l.text) : OrderHelp.outOfPlace(chosen(), closest);
        }
        for (int k = 0; k < placed.size(); k++) {
            int idx = placed.get(k);
            TextView t = tile(tiles.get(idx), true);
            if (off != null && k < off.length && off[k]) {
                t.setTextColor(ui.danger);
                t.setBackground(ui.outline(ui.surface, ui.danger, 12));
                t.setContentDescription(tiles.get(idx) + ". " + getString(R.string.order_out_of_place));
            }
            if (!answered) {
                int pos = k;
                t.setOnClickListener(v -> {
                    placed.remove(pos);
                    render();
                    focus(placed.isEmpty() ? "question" : "built");
                });
                t.setContentDescription(tiles.get(idx) + ". " + getString(R.string.tile_remove));
            }
            built.addView(t);
        }
        built.setTag("built");
        if (!placed.isEmpty()) built.setContentDescription(Ui.in(lang, String.join(" ", chosen())));
        c.addView(built, Page.full(0, ui.dp(14)));

        if (!answered) {
            PracticeActivity.Flow bank = new PracticeActivity.Flow(this, ui.dp(8));
            for (int i = 0; i < tiles.size(); i++) {
                if (placed.contains(i)) continue;
                int idx = i;
                TextView t = tile(tiles.get(i), false);
                t.setOnClickListener(v -> {
                    placed.add(idx);
                    render();
                    focus("built");
                });
                bank.addView(t);
            }
            c.addView(bank, Page.full(0, ui.dp(16)));
            PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
            TextView check = ui.pill(getString(R.string.check), true);
            boolean full = placed.size() == tiles.size();
            check.setEnabled(full);
            check.setAlpha(full ? 1f : 0.4f);
            check.setOnClickListener(v -> {
                answered = true;
                boolean ok = orderRight();
                count(ok);
                render();
                ScreenReader.verdict(page.content.findViewWithTag("verdict"), ok ? inOrder() ? getString(R.string.correct) : getString(R.string.order_right_too) + " " + l.text : getString(R.string.wrong) + ". " + getString(R.string.gq_right_answer, l.text));
                if (voiceAnswered && Speech.has(lang)) sayByItself();
            });
            row.addView(check);
            TextView skip = ui.pill(getString(R.string.skip), false);
            skip.setOnClickListener(v -> {
                answered = true;
                placed.clear();
                count(false);
                render();
                focus("verdict");
            });
            row.addView(skip);
            c.addView(row, Page.full());
            return;
        }
        boolean ok = orderRight();
        TextView verdict = ui.text(17, ok ? ui.good : ui.danger, Ui.MEDIUM);
        verdict.setTag("verdict");
        verdict.setText(!ok ? R.string.wrong : inOrder() ? R.string.correct : R.string.order_right_too);
        c.addView(verdict, Page.full(0, ui.dp(6)));
        Lang why = store.explainLang() == Lang.FA ? Lang.FA : Lang.EN;
        OrderHelp.Help help = ok ? null : OrderHelp.explain(chosen(), l.text, lang, why, Lexicon.dict(lang), Lexicon.nouns());
        c.addView(answer(l, help == null ? -1 : help.verb), Page.full(0, ui.dp(12)));
        if (near != null) {
            TextView t = ui.text(15, ui.text, Ui.REGULAR);
            t.setText(getString(R.string.order_also_right, near));
            c.addView(t, Page.full(0, ui.dp(12)));
        }
        if (help != null) c.addView(why(help, why), Page.full(0, ui.dp(12)));
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        TextView next = ui.pill(getString(R.string.next), true);
        next.setOnClickListener(Ui.once(v -> next()));
        row.addView(next);
        if (!ok && !placed.isEmpty() && queue.indexOf(l) == at) {
            // another right order (German often allows one: "Heute gehe ich …" and "Ich gehe heute …")
            TextView mine = ui.pill(getString(R.string.order_mine_right), false);
            mine.setOnClickListener(v -> {
                right++;
                again.remove(l);
                if (queue.lastIndexOf(l) > at) queue.remove(queue.lastIndexOf(l));
                if (unrecorded != null) unrecorded = true;
                else if (recordedWrong == at) Store.notebook(this).rightAfterAll(System.currentTimeMillis());
                next();
            });
            row.addView(mine);
        }
        c.addView(row, Page.full());
    }

    private List<String> chosen() {
        List<String> chosen = new ArrayList<>();
        for (int i : placed) chosen.add(tiles.get(i));
        return chosen;
    }

    /** The sentence's own order. */
    private boolean inOrder() {
        return SentenceDrills.inOrder(chosen(), queue.get(at).text);
    }

    /** The sentence's own order or another right one. */
    private boolean orderRight() {
        return inOrder() || WordOrders.among(chosen(), also);
    }

    private TextView tile(String word, boolean placedTile) {
        TextView t = ui.text(17, ui.text, Ui.MEDIUM);
        t.setText(Ui.in(lang, word));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(48));
        t.setMinWidth(ui.dp(48));
        t.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        t.setBackground(ui.ripple(ui.outline(placedTile ? ui.accentSoft : ui.surface, ui.line, 12), 12));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    // ------------------------------------------------------------------ listening

    private SentenceDrills.Choice choice;
    private int picked = -1;

    private void renderListen(LinearLayout c) {
        Stories.Line l = queue.get(at);
        if (!answered || choice == null || choice.line != l) {
            // the sentence first in the list, then the others for the wrong meanings
            List<Stories.Line> list = new ArrayList<>();
            list.add(l);
            for (Stories.Line o : others) if (o != l) list.add(o);
            choice = SentenceDrills.listening(list, 0, explain, seed + at);
            picked = -1;
        }
        boolean voice = voiceAnswered && Speech.has(lang);
        TextView task = ui.text(14, ui.sub, Ui.REGULAR);
        task.setText(voice ? R.string.listen_task : voiceAnswered ? R.string.listen_no_voice : R.string.loading);
        c.addView(task, Page.full(0, ui.dp(8)));
        if (voice) {
            PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
            View play = ui.actionPill(Icons.Kind.PLAY, getString(R.string.listen_again));
            play.setOnClickListener(v -> say(false));
            play.setTag("question");
            row.addView(play);
            View slowly = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.slow));
            slowly.setOnClickListener(v -> say(true));
            row.addView(slowly);
            c.addView(row, Page.full(0, ui.dp(14)));
        } else if (voiceAnswered) {
            // no voice for the language: the sentence is read instead of heard
            TextView t = ui.text(19, ui.text, Ui.MEDIUM);
            t.setText(Ui.in(lang, l.text));
            t.setTag("question");
            c.addView(t, Page.full(0, ui.dp(14)));
        }
        if (choice == null) {
            // too few sentences for four meanings: the sentence and its meaning, then on
            c.addView(answer(l), Page.full(ui.dp(6), ui.dp(12)));
            TextView next = ui.pill(getString(R.string.next), true);
            next.setOnClickListener(Ui.once(v -> next()));
            c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        for (int i = 0; i < choice.options.size(); i++) {
            TextView o = ui.text(16, ui.text, Ui.REGULAR);
            o.setText(choice.options.get(i));
            Ui.bidi(o);
            o.setMinHeight(ui.dp(52));
            o.setGravity(Gravity.CENTER_VERTICAL);
            o.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
            int idx = i;
            if (!answered) {
                o.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 14), 14));
                o.setOnClickListener(v -> {
                    answered = true;
                    picked = idx;
                    count(idx == choice.answer);
                    render();
                    // the answer tapped is read again, now with how it was judged
                    ScreenReader.verdict(page.content.findViewWithTag("verdict"), idx == choice.answer ? getString(R.string.correct)
                            : getString(R.string.wrong) + ". " + getString(R.string.gq_right_answer, choice.options.get(choice.answer)));
                });
            } else {
                boolean isRight = i == choice.answer, isPicked = i == picked;
                o.setBackground(isRight ? ui.outline(ui.goodSoft, ui.good, 14)          // right: green, as in every drill
                        : isPicked ? ui.outline(ui.surface, ui.danger, 14) : ui.outline(ui.surface, ui.line, 14));
                if (isPicked && !isRight) o.setTextColor(ui.danger);
                if (isPicked) o.setTag("verdict");
                o.setContentDescription(choice.options.get(i) + (isRight ? ". " + getString(R.string.right_answer)
                        : isPicked ? ". " + getString(R.string.wrong) : ""));
            }
            c.addView(o, Page.full(0, ui.dp(8)));
        }
        if (!answered) return;
        c.addView(answer(l), Page.full(ui.dp(6), ui.dp(12)));
        TextView next = ui.pill(getString(R.string.next), true);
        next.setOnClickListener(Ui.once(v -> next()));
        c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ------------------------------------------------------------------ both

    /** Why the order is what it is: the rule in one line and a button to its lesson. */
    private View why(OrderHelp.Help help, Lang in) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.outline(ui.surface, ui.line, 14));
        box.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        TextView t = ui.text(15, ui.text, Ui.REGULAR);
        GrammarViews.explain(t, help.text);
        t.setLineSpacing(0, 1.25f);
        box.addView(t, Page.full());
        Grammar g = Lexicon.grammar();
        Grammar.Lesson lesson = g == null ? null : g.get(help.lesson);
        if (lesson != null) {
            TextView open = ui.pill(getString(R.string.open_lesson, lesson.title(in)), false);
            open.setMinHeight(ui.dp(48));
            Ui.bidi(open);
            open.setOnClickListener(Ui.once(v -> GrammarViews.open(this, lesson)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(8);
            box.addView(open, lp);
        }
        return box;
    }

    /** The sentence (its words tap to their meaning) with a speaker. */
    private View answer(Stories.Line l) {
        return answer(l, -1);
    }

    /** The sentence with a speaker; {@code verb}: the place of the conjugated verb among its pieces, shown (or -1). */
    private View answer(Stories.Line l, int verb) {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(ui.round(ui.surface, 14));
        box.setPadding(ui.dp(14), ui.dp(6), ui.dp(4), ui.dp(6));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.text(17, ui.text, Ui.MEDIUM);
        t.setText(Ui.in(lang, withVerb(l.text, verb)));
        t.setTextIsSelectable(true);
        texts.addView(t);
        if (verb >= 0 && verb < SentenceDrills.pieces(l.text).size()) {
            TextView v = ui.text(13, ui.accent, Ui.MEDIUM);
            v.setText(getString(R.string.order_the_verb, SentenceDrills.pieces(l.text).get(verb)));
            texts.addView(v, Page.full(ui.dp(2), 0));
        }
        TextView m = ui.text(14, ui.sub, Ui.REGULAR);
        m.setText(l.meaning(explain));
        Ui.bidi(m);
        texts.addView(m, Page.full());
        box.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton speak = ui.speakButton(l.text, lang);
        box.addView(speak, ui.speakParams());
        return box;
    }

    /** The sentence with its {@code verb}-th piece bold in the accent colour (as is when -1 or not found). */
    private CharSequence withVerb(String text, int verb) {
        List<String> p = SentenceDrills.pieces(text);
        if (verb < 0 || verb >= p.size()) return text;
        int from = 0;
        for (int i = 0; i < verb; i++) {
            int f = text.indexOf(p.get(i), from);
            if (f < 0) return text;
            from = f + p.get(i).length();
        }
        int at = text.indexOf(p.get(verb), from);
        if (at < 0) return text;
        android.text.SpannableString s = new android.text.SpannableString(text);
        s.setSpan(new android.text.style.ForegroundColorSpan(ui.accent), at, at + p.get(verb).length(), 0);
        s.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, at + p.get(verb).length(), 0);
        return s;
    }

    /** An answer: counted for the progress page; a wrong one is asked again at the end of the round (once). */
    private void count(boolean ok) {
        record();
        Stories.Line l = queue.get(at);
        if (ok) {
            if (!again.contains(l)) right++;
        } else if (again.add(l)) {
            queue.add(l);
        }
        unrecorded = ok;
    }

    private void next() {
        record();
        at++;
        show();
        page.scroll.post(() -> page.scroll.scrollTo(0, 0));
        focus(at < queue.size() ? "question" : "score");
    }

    private void done(LinearLayout c) {
        int first = queue.size() - again.size();
        TextView t = ui.text(20, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.score, right, first));
        t.setTag("score");
        c.addView(t, Page.full(ui.dp(8), ui.dp(6)));
        TextView n = ui.text(14, ui.sub, Ui.REGULAR);
        n.setText(again.isEmpty() ? getString(R.string.drill_all_right) : getString(R.string.drill_repeated, again.size()));
        c.addView(n, Page.full(0, ui.dp(16)));
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        TextView more = ui.pill(getString(R.string.drill_more), true);
        more.setOnClickListener(v -> {
            seed++;
            start();
            focus("question");
        });
        row.addView(more);
        TextView close = ui.pill(getString(R.string.done), false);
        close.setOnClickListener(v -> finish());
        row.addView(close);
        c.addView(row, Page.full());
    }
}
