package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Shadowing, as speaking coaches teach it: a sentence is said by the voice (also slowly), the learner says it
 * right after, the phone's speech recognition writes what it understood and every word of the sentence is
 * marked: understood (green), nearly (amber) or not understood (red, with a tap to hear it alone). Each
 * sentence can be tried again; its best try counts, also one scored after the learner moved on. The text can be
 * hidden, to repeat from the ear only.
 * Eight sentences of the graded stories and the situation phrases up to the learner's level (about half of them
 * with the learner's own saved words, {@link OwnWords}), or the one sentence it was opened with
 * ({@link #EXTRA_SENTENCE}), or all the sentences of one situation of the phrases, in their order
 * ({@link #EXTRA_SITUATION}).
 * <p>
 * "From Persian": only the meaning is shown; the learner says the sentence first, then hears it and sees it
 * scored and written. A sentence said badly notes its missed words as speaking mistakes ("My mistakes", Learn's
 * weak words); a missed word with a sound Persian speakers find hard (ü, sch, th …) shows that sound's tip and
 * opens its sound pairs ({@link SoundTips}). "Show me" shows and plays the sentence without a try (the recogniser
 * did not understand, or the learner does not know it). Opened From Persian by another screen
 * ({@link #EXTRA_FROM_MEANING}) on a phone without speech recognition, the learner says each sentence from its
 * meaning, taps "Show me" to see and hear it, then "I said it": no score.
 */
public final class ShadowingActivity extends Activity {
    static final String EXTRA_SENTENCE = "sentence", EXTRA_MEANING = "meaning", EXTRA_LANG = "lang";
    /** The English name of a situation of the phrases: its sentences, all of them in their order. */
    static final String EXTRA_SITUATION = "situation";
    /** Start From Persian (the meaning), whatever the learner chose last time here; also without a recogniser. */
    static final String EXTRA_FROM_MEANING = "fromMeaning";
    private static final int N = 8, SPEECH = 52;

    private Ui ui;
    private Store store;
    private Page page;
    private Lang lang, explain;
    private List<Stories.Line> pool = new ArrayList<>();
    private final List<Stories.Line> queue = new ArrayList<>();
    private int at;
    /** The best score of each sentence of the round (-1: not tried, or only tries the app could not judge). */
    private int[] best = new int[0];
    /**
     * How each sentence of the round counts on the progress page: {@link #NOT_YET}, {@link #SAID_BADLY} or
     * {@link #SAID_WELL}. A sentence counts once; a better try scored after that (it was still on the way, or the
     * learner came back to the screen) turns "said badly" into "said well", never the other way.
     */
    private int[] recorded = new int[0];
    private static final int NOT_YET = 0, SAID_BADLY = 1, SAID_WELL = 2;
    /** Each sentence of the round with a try scored, also one the app could not judge (it was tried all the same). */
    private boolean[] tried = new boolean[0];
    /** The last try of the sentence shown (null: none yet). */
    private Shadowing.Result last;
    private boolean hideText, voiceAnswered;
    /** The speech recogniser is open over this screen (a try is under way: not recorded yet). */
    private boolean listening;
    /**
     * The learner left the screen for another app (Home): it may be closed in the background without another
     * call, so a try scored meanwhile counts its sentence at once.
     */
    private boolean stopped;
    private long seed;
    /** Counts the tries scored: a score that comes back after another try, or another sentence, is not shown. */
    private int scoring;
    /** Counts the rounds: a score that comes back after a new round began belongs to no sentence of it. */
    private int round;
    /** The sentences have been read and the round set up ({@link #start}). */
    private boolean loaded;
    /**
     * The recogniser's guesses that came back before the sentences were read again (the screen was made anew
     * while it was open: dark mode, or the app closed in the background): scored once they are there.
     */
    private ArrayList<String> heardEarly;
    /** The state of before the screen was made anew, kept as it was while the sentences are read again. */
    private Bundle savedBefore;
    /** From Persian (the meaning): the learner says the sentence before hearing or seeing it. */
    private boolean fromMeaning;
    /** The places in {@link #pool} of the sentences with one of the learner's own words. */
    private java.util.Set<Integer> own = java.util.Collections.emptySet();
    /** Counts the matchings of the learner's words: one that ends after the screen was closed is dropped. */
    private int matching;
    /** The words missed in each sentence's best try (one a line): noted as speaking mistakes when it counts badly. */
    private String[] missedBest = new String[0];
    /** The situation of the phrases the screen was opened with (null: none). */
    private String situationName;
    /** Opened From Persian by another screen ({@link #EXTRA_FROM_MEANING}). */
    private boolean askedFromMeaning;
    /** From Persian: the sentence shown was shown and played ("Show me") before a try. */
    private boolean revealed;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        Lang asked = Lang.of(getIntent().getStringExtra(EXTRA_LANG));
        lang = asked == Lang.DE || asked == Lang.EN ? asked : store.learning();
        explain = Profile.translationLang(store, lang);
        page = new Page(this, ui, getString(R.string.shadow_title));
        seed = saved == null ? System.nanoTime() : saved.getLong("seed");
        hideText = getPreferences(MODE_PRIVATE).getBoolean("hide", false);
        situationName = getIntent().getStringExtra(EXTRA_SITUATION);
        askedFromMeaning = getIntent().getBooleanExtra(EXTRA_FROM_MEANING, false);
        fromMeaning = saved != null && saved.containsKey("fromMeaning") ? saved.getBoolean("fromMeaning")
                : askedFromMeaning || getPreferences(MODE_PRIVATE).getBoolean("fromMeaning", false);
        savedBefore = saved;
        // made anew while the recogniser was open: its answer comes to this screen
        listening = saved != null && saved.getBoolean("listening");
        if (saved != null) heardEarly = saved.getStringArrayList("heardEarly");
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Speech.whenReady(this, voiceReady);
        Lexicon.load(this, () -> runOnUiThread(() -> Content.load(this, () -> {
            if (isDestroyed()) return;
            build();
            preferOwn(() -> {
                start(saved);
                savedBefore = null;
                loaded = true;
                if (heardEarly != null) {
                    List<String> h = heardEarly;
                    heardEarly = null;
                    if (at < queue.size()) heard(h);
                }
            });
        })));
        // the sound groups, for a missed word's sound tip (read in the background once)
        SoundPairsActivity.load(this, () -> {
            if (!isFinishing() && !isDestroyed() && loaded && last != null && at < queue.size()) render();
        });
    }

    /**
     * The learner's own words (saved, or due for review) in a language, as single lower-case words to match
     * ({@link OwnWords#of}). Read from the notebook: on the screen's thread.
     */
    static java.util.Set<String> ownWords(Activity a, Lang l) {
        Notebook nb = Store.notebook(a);
        List<String> words = new ArrayList<>();
        for (Notebook.Card c : nb.saved(null)) if (c.lang == l) words.add(c.word);
        for (Notebook.Card c : nb.due(null, l, null, System.currentTimeMillis(), 200)) words.add(c.word);
        return OwnWords.of(words);
    }

    /**
     * Finds the sentences of the pool with the learner's own words, away from the screen's thread (a pool has
     * hundreds of sentences, each word looked up), then runs {@code then} on it; a screen closed meanwhile is not
     * drawn. The course is read there too, so that noting a mistake later does not read the disk.
     */
    private void preferOwn(Runnable then) {
        if (pool.size() <= 1 || situationName != null) {
            then.run();
            return;
        }
        List<String> texts = new ArrayList<>();
        for (Stories.Line l : pool) texts.add(l.text);
        int ticket = ++matching;
        matchOwn(this, lang, texts, got -> {
            if (ticket != matching) return;
            own = got;
            then.run();
        });
    }

    /**
     * The places of {@code texts} with one of the learner's own words: the words are read here (the screen's
     * thread), matched on another thread, and {@code done} gets them on the screen's thread, unless the screen
     * was closed meanwhile. The course is read on that thread too, so that noting a mistake later does not wait
     * for the disk.
     */
    static void matchOwn(Activity a, Lang lang, List<String> texts, java.util.function.Consumer<java.util.Set<Integer>> done) {
        java.util.Set<String> words = ownWords(a, lang);
        List<String> copy = new ArrayList<>(texts);
        android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            java.util.Set<Integer> found;
            try {
                Store.course(app);
                Resolver r = Lexicon.resolver();
                found = OwnWords.matching(copy, words, w -> r.forms(w, lang));
            } catch (RuntimeException e) {
                found = java.util.Collections.emptySet();        // any sentences then, as before
            }
            java.util.Set<Integer> got = found;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                done.accept(got);
            });
        }, "own-words").start();
    }

    private final Runnable voiceReady = () -> {
        if (isDestroyed()) return;
        boolean first = !voiceAnswered;
        voiceAnswered = true;
        if (first && at < queue.size() && last == null) {
            render();
            sayFirst();
        }
    };

    @Override protected void onSaveInstanceState(Bundle out) {
        // before Android 9 this runs before onStop: the sentence counted there would be saved as not counted yet,
        // and the screen made again would count it a second time. Not when turned, nor while listening (as onStop)
        if (!isChangingConfigurations() && !listening) record();
        super.onSaveInstanceState(out);
        out.putBoolean("listening", listening);
        out.putBoolean("fromMeaning", fromMeaning);
        out.putBoolean("revealed", revealed);
        if (!loaded) {
            // made anew again before the sentences were read: what was saved before is kept as it was
            if (savedBefore != null) out.putAll(savedBefore);
            out.putBoolean("listening", listening);
            out.putStringArrayList("heardEarly", heardEarly);
            return;
        }
        // the try shown, so a screen made anew shows it again
        if (last != null && at < queue.size()) {
            out.putStringArrayList("lastWords", new ArrayList<>(last.words));
            out.putIntArray("lastMarks", last.marks);
            out.putString("lastHeard", last.heard);
            out.putStringArrayList("lastExtra", new ArrayList<>(last.extra));
            out.putBoolean("lastOpposite", last.opposite);
        }
        out.putLong("seed", seed);
        out.putInt("at", at);
        out.putIntArray("best", best);
        out.putIntArray("queue", queueIndices());
        out.putStringArray("missedBest", missedBest);
        // what counts already: a screen made again (turned, or the app reopened) must not count a sentence twice
        out.putIntArray("recorded", recorded);
        out.putBooleanArray("tried", tried);
    }

    @Override protected void onStart() {
        super.onStart();
        stopped = false;
    }

    @Override protected void onStop() {
        // left for another app (it may be closed in the background): the tries so far count
        if (!isChangingConfigurations() && !listening) {
            record();
            stopped = true;
        }
        Speech.stop();
        super.onStop();
    }

    @Override protected void onDestroy() {
        Speech.cancel(voiceReady);
        super.onDestroy();
    }

    private void build() {
        String one = getIntent().getStringExtra(EXTRA_SENTENCE);
        pool = new ArrayList<>();
        if (one != null && !Text.clean(one).isEmpty()) {
            String meaning = getIntent().getStringExtra(EXTRA_MEANING);
            pool.add(new Stories.Line(Text.clean(one), meaning == null ? "" : meaning, ""));
            return;
        }
        if (situationName != null) {
            for (Phrases.Situation s : Content.phrases()) {
                if (!s.name.equals(situationName)) continue;
                for (Phrases.Phrase p : s.phrases) pool.add(p.asLine(lang));
                page.title.setText(store.explainLang() == Lang.FA ? s.nameFa : s.name);
                break;
            }
            return;
        }
        List<Stories.Line> all = new ArrayList<>(Stories.sentences(Content.stories(lang), store.myLevel(lang), 3, 12));
        for (Stories.Line l : Phrases.lines(Content.phrases(), lang)) if (l.words() >= 3 && l.words() <= 12) all.add(l);
        pool = all;
    }

    /** The round's sentences by their place in the pool (built again the same way after a rotation). */
    private int[] queueIndices() {
        int[] out = new int[queue.size()];
        for (int i = 0; i < out.length; i++) out[i] = pool.indexOf(queue.get(i));
        return out;
    }

    private void start(Bundle saved) {
        scoring++;
        round++;
        queue.clear();
        int[] kept = saved == null ? null : saved.getIntArray("queue");
        boolean fits = kept != null && kept.length > 0;
        if (fits) for (int i : kept) if (i < 0 || i >= pool.size()) fits = false;
        if (fits) for (int i : kept) queue.add(pool.get(i));
        else if (situationName != null) queue.addAll(pool);
        else for (int i : OwnWords.round(pool.size(), Math.min(N, pool.size()), seed, own)) queue.add(pool.get(i));
        best = new int[queue.size()];
        recorded = new int[queue.size()];
        tried = new boolean[queue.size()];
        missedBest = new String[queue.size()];
        java.util.Arrays.fill(best, -1);
        at = 0;
        if (saved != null) {
            int[] b = saved.getIntArray("best"), r = saved.getIntArray("recorded");
            boolean[] t = saved.getBooleanArray("tried");
            String[] mb = saved.getStringArray("missedBest");
            if (b != null && b.length == best.length) best = b;
            if (r != null && r.length == recorded.length) recorded = r;
            if (t != null && t.length == tried.length) tried = t;
            if (mb != null && mb.length == missedBest.length) missedBest = mb;
            at = Math.max(0, Math.min(saved.getInt("at"), queue.size()));
        }
        last = null;
        revealed = saved != null && saved.getBoolean("revealed") && at < queue.size();
        if (saved != null && at < queue.size()) {
            ArrayList<String> w = saved.getStringArrayList("lastWords");
            int[] m = saved.getIntArray("lastMarks");
            String h = saved.getString("lastHeard");
            ArrayList<String> x = saved.getStringArrayList("lastExtra");
            if (w != null && m != null && h != null && m.length == w.size()) last = new Shadowing.Result(w, m, h, x == null ? new ArrayList<>() : x, saved.getBoolean("lastOpposite"));
        }
        render();
        if (saved == null) sayFirst();
    }

    /** A new sentence is said, unless the learner says it first (From Persian). */
    private void sayFirst() {
        if (!saysFirst()) say(false);
    }

    /** The sentence shown is said by the learner before it is heard: From Persian, with a meaning and a recogniser. */
    private boolean saysFirst() {
        return last == null && !revealed && fromMeaningHere();
    }

    /**
     * From Persian works for the sentence shown: it has a meaning to show, and the phone can listen (or another
     * screen opened this one From Persian: then the learner says it unscored).
     */
    private boolean fromMeaningHere() {
        if (!fromMeaning || at >= queue.size()) return false;
        String m = queue.get(at).meaning(explain);
        return m != null && !m.isEmpty() && (askedFromMeaning || canListen());
    }

    /** "Show me": the sentence is shown and played before a try (From Persian). */
    private void reveal() {
        if (at >= queue.size() || revealed) return;
        revealed = true;
        render();
        page.scroll.post(() -> page.scroll.scrollTo(0, 0));
        say(false);
    }

    /** "I said it" (no recogniser): the sentence counts as tried, unscored, and the next one is shown. */
    private void saidAlone() {
        if (at < tried.length) tried[at] = true;
        next();
    }

    private void say(boolean slow) {
        if (at >= queue.size() || !voiceAnswered || !Speech.has(lang)) return;
        Speech.speak(this, queue.get(at).text, lang, slow ? Ui.SLOW_RATE : 1f);
    }

    private boolean canListen() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(getPackageManager()) != null;
    }

    @SuppressWarnings("deprecation")
    private void listen() {
        // a second tap while the recogniser opens would open another one and count the sentence twice
        if (listening || at >= queue.size()) return;
        Speech.stop();
        String tag = lang == Lang.DE ? "de-DE" : "en-US";
        Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        it.putExtra(RecognizerIntent.EXTRA_PROMPT, fromMeaningHere() ? queue.get(at).meaning(explain)
                : hidden() ? getString(R.string.shadow_prompt_hidden) : queue.get(at).text);
        try {
            startActivityForResult(it, SPEECH);
            listening = true;
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(this, R.string.voice_unavailable, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SPEECH) listening = false;
        if (request != SPEECH) return;
        ArrayList<String> heard = Heard.of(this, result, data);
        if (heard == null) return;                             // nothing heard is no try (not a 0%)
        // the screen was made anew while the recogniser was open: scored once the sentences are read again
        if (!loaded) {
            heardEarly = heard;
            return;
        }
        if (at >= queue.size()) return;
        heard(heard);
    }

    /**
     * The recogniser's guesses for the sentence shown. Scored away from the screen's thread: five guesses of a
     * sentence full of numbers take a few milliseconds once the code is compiled, but far longer the first
     * time on a slow phone, and the screen must not stall meanwhile.
     */
    void heard(List<String> guesses) {
        if (guesses == null || guesses.isEmpty()) return;       // nothing heard is no try (not a 0%)
        int ticket = ++scoring, sentence = at, ofRound = round;
        String text = queue.get(at).text;
        Lang l = lang;
        List<String> g = new ArrayList<>(guesses);
        new Thread(() -> {
            Shadowing.Result r = scoreSafely(text, g, l);
            if (r != null) runOnUiThread(() -> scored(r, ticket, ofRound, sentence));
        }, "shadowing").start();
    }

    /**
     * The score of a try, never an exception: anything thrown here, on its own thread, would close the app
     * (an error as much as an exception, hence Throwable). Should scoring by readings fail (it should not), the
     * words are compared as written; should that fail too, the try shows every word missed; should even that
     * fail, null: no try, as when nothing was heard.
     */
    static Shadowing.Result scoreSafely(String text, List<String> guesses, Lang l) {
        try {
            return Shadowing.score(text, guesses, l);
        } catch (Throwable e) {
            System.err.println("Trilingo: shadowing scoring failed: " + e);
        }
        try {
            return Shadowing.plain(text, guesses, l);
        } catch (Throwable e) {
            System.err.println("Trilingo: shadowing plain scoring failed: " + e);
        }
        try {
            return Shadowing.plain(text, null, l);
        } catch (Throwable e) {
            System.err.println("Trilingo: shadowing could not be scored at all: " + e);
            return null;
        }
    }

    /** A try's score, back on the screen's thread. */
    private void scored(Shadowing.Result r, int ticket, int ofRound, int sentence) {
        if (ofRound != round || sentence >= best.length) return;               // a new round: no sentence of it
        if (!isFinishing() && !isDestroyed() && ticket == scoring && sentence == at) {
            last = r;
            tried[at] = true;
            // a try the app cannot judge (nothing in the sentence it can score) is shown, but neither passes nor fails
            keepBest(at, r);
            if (r.judged && r.percent >= Shadowing.GOOD) Feel.right(page.content);
            // scored after the learner left with Home: it counts now, as the tries before it did in onStop
            if (stopped) record(at);
            // counted already (the learner left the app and came back): a good try now counts as said well
            better(at);
            render();
            // TalkBack does not find the result by itself
            Feel.say(page.content, !r.judged ? understood(r) : getString(R.string.shadow_score, r.percent, verdict(r)) + ". " + described(this, queue.get(at).text, r));
            page.scroll.post(() -> page.scroll.scrollTo(0, 0));
            // From Persian: said first, now heard as it should be (not over TalkBack, which says the result: Play is there)
            if (fromMeaningHere() && !Feel.screenReader(this)) say(false);
            return;
        }
        // turned: the new screen keeps the best scores saved before this try, and counts its own
        if (isChangingConfigurations()) return;
        // the learner moved on (Next, or left the screen) while it was scored: the try still counts for its sentence
        tried[sentence] = true;
        keepBest(sentence, r);
        // it counts now if the screen will not count it: another sentence is shown, or the screen is gone or
        // stopped (Home: it may be closed in the background); the verdict of one counted already improves
        if (sentence != at || isFinishing() || isDestroyed() || stopped) record(sentence);
        better(sentence);
        // the round's summary is on the screen already: it shows this try too
        if (at >= queue.size() && !isFinishing() && !isDestroyed()) render();
    }

    /** A judged try's score counts when it is the sentence's best; the words it missed are kept with it. */
    private void keepBest(int sentence, Shadowing.Result r) {
        if (!r.judged || sentence >= best.length) return;
        if (r.percent >= best[sentence] && sentence < missedBest.length) {
            missedBest[sentence] = android.text.TextUtils.join("\n",
                    Shadowing.wordsMarked(queue.get(sentence).text, r.marks, Shadowing.MISSED));
        }
        best[sentence] = Math.max(best[sentence], r.percent);
    }

    /**
     * A sentence said badly: the words of its best try the recogniser did not understand become speaking
     * mistakes of course words (a few at most; only words with a meaning of their own), for "My mistakes" and
     * Learn's weak words.
     */
    private void noteSpoken(int sentence) {
        if (sentence >= missedBest.length || missedBest[sentence] == null || missedBest[sentence].isEmpty()) return;
        Dict d = Lexicon.dict(lang);
        if (d == null) return;
        Resolver r = Lexicon.resolver();
        Course course = Store.course(this);
        long now = System.currentTimeMillis();
        boolean any = false;
        for (String w : SkillNotes.distinct(java.util.Arrays.asList(missedBest[sentence].split("\n")), SkillNotes.MAX_PER_SENTENCE)) {
            Dict.Entry e = SkillNotes.entry(d, w, r.forms(w, lang));
            if (e != null && SkillNotes.note(course, lang, d, Lexicon.nouns(), e, null, Course.SPEAKING, now, Store.notebook(this).isSaved(lang, e.word)) != null) any = true;
        }
        if (any) course.save();
    }

    private void next() {
        record();
        scoring++;
        at++;
        last = null;
        revealed = false;
        render();
        page.scroll.post(() -> page.scroll.scrollTo(0, 0));
        sayFirst();
    }

    /** The sentence shown counts on the progress page, if tried. */
    private void record() {
        record(at);
    }

    /**
     * A sentence tried counts once on the progress page: said well when its best try was good. One whose tries
     * the app could not judge does not count: it was neither said well nor badly.
     */
    private void record(int sentence) {
        if (sentence >= queue.size() || sentence >= best.length || recorded[sentence] != NOT_YET || best[sentence] < 0) return;
        boolean well = best[sentence] >= Shadowing.GOOD;
        recorded[sentence] = well ? SAID_WELL : SAID_BADLY;
        Store.notebook(this).practiced(well, System.currentTimeMillis());
        if (!well) noteSpoken(sentence);
    }

    /**
     * A sentence counted as said badly whose best try is good now: it counts as said well instead (still once).
     * Its tries are not counted again: only the verdict changes, as a word answered wrong that was right after all.
     */
    private void better(int sentence) {
        if (sentence >= recorded.length || recorded[sentence] != SAID_BADLY || best[sentence] < Shadowing.GOOD) return;
        recorded[sentence] = SAID_WELL;
        Store.notebook(this).rightAfterAll(System.currentTimeMillis());
    }

    /** Back in a round with a sentence tried asks first; not on the last one once it is tried: nothing is cut short. */
    @Override public void onBackPressed() {
        boolean begun = false;
        for (boolean t : tried) begun |= t;
        boolean over = at >= queue.size() || at == queue.size() - 1 && tried[at];
        LeaveRound.ask(this, ui, loaded && begun && !over, R.string.round_quit_kept, super::onBackPressed);
    }

    @Override protected void onPause() {
        // not when the speech recogniser opens over this screen: a better try may still come
        if (isFinishing()) record();
        super.onPause();
    }

    /** The phone has no voice for the language: the sentence cannot be heard, only read. */
    private boolean noVoice() {
        return voiceAnswered && !Speech.has(lang);
    }

    /** The text is hidden: the learner repeats from the ear (never without a voice to hear it from). */
    private boolean hidden() {
        return hideText && !noVoice() && !fromMeaningHere();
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
        Stories.Line l = queue.get(at);
        if (queue.size() > 1) {
            TextView count = ui.text(13, ui.sub, Ui.REGULAR);
            count.setText(getString(R.string.n_of_m, at + 1, queue.size()));
            c.addView(count, Page.full(0, ui.dp(8)));
        }
        boolean first = saysFirst();
        boolean canListen = canListen();
        TextView task = ui.text(14, ui.sub, Ui.REGULAR);
        task.setText(first ? canListen ? R.string.shadow_from_task : R.string.shadow_from_task_alone : R.string.shadow_task);
        task.setLineSpacing(0, 1.2f);
        c.addView(task, Page.full(0, ui.dp(10)));

        // the sentence: marked after a try; hidden (until a try) when the learner repeats from the ear
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        card.setBackground(ui.outline(ui.surface, ui.line, 16));
        TextView sentence = ui.text(21, ui.text, Ui.MEDIUM);
        sentence.setLineSpacing(0, 1.25f);
        String meaning = l.meaning(explain);
        if (last != null) {
            mark(ui, sentence, l.text, last, lang, w -> {
                if (Speech.has(lang)) Speech.speak(this, w, lang, Ui.SLOW_RATE);
            });
        } else if (first) {
            // From Persian: only the meaning, the sentence comes after the learner's try
            sentence.setText(Ui.in(explain, meaning));
            Ui.bidi(sentence);
        } else if (hidden()) {
            sentence.setText(R.string.shadow_hidden);
            sentence.setTextColor(ui.sub);
            sentence.setTextSize(16);
        } else {
            sentence.setText(Ui.in(lang, l.text));
        }
        card.addView(sentence, Page.full());
        if (!first && meaning != null && !meaning.isEmpty() && (!hidden() || last != null)) {
            TextView m = ui.text(14, ui.sub, Ui.REGULAR);
            m.setText(Ui.in(explain, meaning));
            Ui.bidi(m);
            card.addView(m, Page.full(ui.dp(6), 0));
        }
        c.addView(card, Page.full(0, ui.dp(12)));

        // the buttons wrap onto a second line on a narrow screen (a row scrolling sideways hid the last ones)
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        boolean voice = voiceAnswered && Speech.has(lang) && !first;
        if (voice) {
            View play = ui.actionPill(Icons.Kind.PLAY, getString(R.string.listen_again));
            play.setOnClickListener(v -> say(false));
            row.addView(play);
            View slowly = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.slow));
            slowly.setOnClickListener(v -> say(true));
            row.addView(slowly);
        }
        // From Persian: the learner says it from the meaning (needs a meaning and the recogniser)
        String m0 = l.meaning(explain);
        if (canListen() && m0 != null && !m0.isEmpty()) {
            TextView from = ui.pill(getString(fromMeaning ? R.string.shadow_from_off
                    : explain == Lang.FA ? R.string.shadow_from_fa : R.string.shadow_from_meaning), fromMeaning);
            from.setMinHeight(ui.dp(48));
            from.setOnClickListener(v -> {
                fromMeaning = !fromMeaning;
                revealed = false;
                // the learner's own choice here, not one another screen asked for
                if (!askedFromMeaning) getPreferences(MODE_PRIVATE).edit().putBoolean("fromMeaning", fromMeaning).apply();
                Speech.stop();
                render();
                // back to repeating: the sentence is heard; From Persian: the learner speaks first
                if (last == null) sayFirst();
            });
            row.addView(from);
        }
        // without a voice the text cannot be hidden: there would be nothing to repeat
        if (!noVoice() && !fromMeaningHere()) {
            TextView hide = ui.pill(getString(hideText ? R.string.shadow_show : R.string.shadow_hide), false);
            hide.setOnClickListener(v -> {
                hideText = !hideText;
                getPreferences(MODE_PRIVATE).edit().putBoolean("hide", hideText).apply();
                render();
            });
            row.addView(hide);
        }
        if (row.getChildCount() > 0) c.addView(row, Page.full(0, ui.dp(16)));
        if (noVoice()) {
            TextView t = ui.text(13, ui.sub, Ui.REGULAR);
            t.setText(R.string.shadow_no_voice);
            c.addView(t, Page.full(0, ui.dp(12)));
        }

        if (last != null) result(c);

        // without a recogniser, From Persian (opened so by another screen) is said unscored
        boolean alone = !canListen && fromMeaningHere();
        if (!canListen) {
            TextView t = ui.text(14, ui.sub, Ui.REGULAR);
            t.setText(alone ? R.string.shadow_no_recognizer_alone : R.string.shadow_no_recognizer);
            c.addView(t, Page.full(0, ui.dp(12)));
        }
        PracticeActivity.Flow actions = new PracticeActivity.Flow(this, ui.dp(8));
        if (canListen) {
            LinearLayout mic = ui.actionPill(Icons.Kind.MIC, getString(last == null ? R.string.practice_say : R.string.shadow_again));
            if (last == null || last.judged && last.percent < Shadowing.GOOD) mic.setBackground(ui.ripple(ui.outline(ui.accentSoft, ui.accent, 24), 24));
            mic.setOnClickListener(Ui.once(v -> listen()));
            actions.addView(mic);
        }
        // From Persian: see and hear the sentence without a try (not understood, or not known)
        if (first) {
            TextView show = ui.pill(getString(R.string.shadow_show_me), !canListen);
            show.setContentDescription(getString(R.string.shadow_show_me_desc));
            show.setOnClickListener(v -> reveal());
            actions.addView(show);
        }
        boolean lastOne = at == queue.size() - 1;
        boolean saidIt = alone && !first;
        TextView next = ui.pill(getString(saidIt ? R.string.shadow_said_it : (last == null && canListen) || first ? R.string.skip
                        : lastOne ? R.string.done : R.string.next),
                !first && (last != null && (last.percent >= Shadowing.GOOD || !last.judged) || !canListen));
        next.setOnClickListener(v -> {
            if (saidIt) saidAlone();
            else next();
        });
        actions.addView(next);
        c.addView(actions, Page.full(0, ui.dp(8)));
    }

    private String verdict(Shadowing.Result r) {
        int[] verdicts = {R.string.shadow_v0, R.string.shadow_v1, R.string.shadow_v2, R.string.shadow_v3};
        return getString(verdicts[Shadowing.band(r.percent)]);
    }

    private String understood(Shadowing.Result r) {
        return r.heard.isEmpty() ? getString(R.string.shadow_nothing) : getString(R.string.shadow_heard, r.heard);
    }

    /** The score, its verdict, what was heard and the marks' meaning. */
    private void result(LinearLayout c) {
        if (!last.judged) {
            // nothing in the sentence the app can judge ("B2 C1 3a."): what was understood, no score
            TextView heard = ui.text(14, ui.sub, Ui.REGULAR);
            heard.setText(understood(last));
            c.addView(heard, Page.full(0, ui.dp(14)));
            return;
        }
        int band = Shadowing.band(last.percent);
        TextView score = ui.text(22, band >= 2 ? ui.good : band == 1 ? ui.almost() : ui.danger, Ui.MEDIUM);
        score.setText(getString(R.string.shadow_score, last.percent, verdict(last)));
        score.setContentDescription(score.getText() + ". " + described(this, queue.get(at).text, last));
        c.addView(score, Page.full(0, ui.dp(4)));
        if (best[at] > last.percent) {
            TextView b = ui.text(13, ui.sub, Ui.REGULAR);
            b.setText(getString(R.string.shadow_best, best[at]));
            c.addView(b, Page.full(0, ui.dp(4)));
        }
        TextView heard = ui.text(14, ui.sub, Ui.REGULAR);
        heard.setText(understood(last));
        c.addView(heard, Page.full(0, ui.dp(6)));
        if (!last.extra.isEmpty()) {
            TextView more = ui.text(14, ui.sub, Ui.REGULAR);
            more.setText(getString(R.string.shadow_extra, android.text.TextUtils.join(", ", last.extra)));
            c.addView(more, Page.full(0, ui.dp(6)));
        }
        // a word left out of the score (the app is not sure how it is said) needs no legend
        if (last.count(Shadowing.RIGHT) + last.count(Shadowing.SKIPPED) < last.words.size()) {
            TextView legend = ui.text(13, ui.sub, Ui.REGULAR);
            legend.setText(R.string.shadow_legend);
            c.addView(legend, Page.full(0, ui.dp(14)));
        }
        soundTip(c);
    }

    /**
     * A missed word with a sound Persian speakers find hard (ü, sch, z, th, w …): that sound's tip, in the
     * explanation language, and a button that opens its sound pairs.
     */
    private void soundTip(LinearLayout c) {
        List<SoundPairs.Group> all = SoundPairsActivity.groups();
        if (all == null || all.isEmpty() || last == null || at >= queue.size()) return;
        List<String> missed = Shadowing.wordsMarked(queue.get(at).text, last.marks, Shadowing.MISSED);
        if (missed.isEmpty()) return;
        java.util.Map<String, SoundPairs.Group> mine = new java.util.HashMap<>();
        for (SoundPairs.Group g : SoundPairs.of(all, lang)) mine.put(g.id, g);
        SoundTips.Tip tip = SoundTips.pick(missed, lang, mine.keySet());
        if (tip == null) return;
        SoundPairs.Group g = mine.get(tip.group);
        boolean fa = store.explainLang() == Lang.FA;
        String how = fa ? g.how : SoundTips.english(g.id);
        if (how.isEmpty()) how = g.how;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        box.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        TextView head = ui.text(14, ui.accent, Ui.MEDIUM);
        head.setText(getString(R.string.shadow_sound_tip, tip.word, fa ? g.nameFa : g.name));
        Ui.bidi(head);
        box.addView(head, Page.full());
        TextView t = ui.text(14, ui.text, Ui.REGULAR);
        GrammarViews.explain(t, how);
        t.setLineSpacing(0, 1.25f);
        box.addView(t, Page.full(ui.dp(6), 0));
        TextView go = ui.pill(getString(R.string.shadow_practise_sound, g.name), false);
        go.setMinHeight(ui.dp(48));
        String key = g.lang.code + "/" + g.id;
        go.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, SoundPairsActivity.class)
                .putExtra(SoundPairsActivity.EXTRA_GROUP, key))));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = ui.dp(10);
        box.addView(go, gp);
        c.addView(box, Page.full(0, ui.dp(14)));
    }

    /**
     * The words the sentence's marks are on, said in words for TalkBack (which does not see them). On the
     * score, not the sentence: the sentence keeps its taps on the words not said right.
     */
    static String described(Activity a, String text, Shadowing.Result r) {
        StringBuilder d = new StringBuilder();
        List<String> missed = Shadowing.wordsMarked(text, r.marks, Shadowing.MISSED);
        List<String> close = Shadowing.wordsMarked(text, r.marks, Shadowing.CLOSE);
        if (!missed.isEmpty()) d.append(' ').append(a.getString(R.string.shadow_desc_missed, android.text.TextUtils.join(", ", missed)));
        if (!close.isEmpty()) d.append(' ').append(a.getString(R.string.shadow_desc_close, android.text.TextUtils.join(", ", close)));
        if (!r.extra.isEmpty()) d.append(' ').append(a.getString(R.string.shadow_extra, android.text.TextUtils.join(", ", r.extra))).append('.');
        else if (missed.isEmpty() && close.isEmpty()) d.append(' ').append(a.getString(R.string.shadow_desc_all));
        return d.toString().trim();
    }

    /**
     * Shows a sentence said: a word understood in green, dots under one nearly understood, a line under one that was not.
     * With {@code tap} (else null) a word with a mark can be tapped, to hear it alone.
     */
    static void mark(Ui ui, TextView t, String text, Shadowing.Result r, Lang lang, java.util.function.Consumer<String> tap) {
        SpannableStringBuilder b = new SpannableStringBuilder(Ui.in(lang, text));
        List<int[]> marks = new ArrayList<>();
        java.util.regex.Matcher m = Shadowing.MARKED_WORD.matcher(text);
        int i = 0;
        while (m.find() && i < r.marks.length) {
            int mark = r.marks[i++];
            // not scored: left in the text's own colour, neither right nor wrong
            if (mark == Shadowing.SKIPPED) continue;
            int colour = mark == Shadowing.RIGHT ? ui.good : mark == Shadowing.CLOSE ? ui.almost() : ui.danger;
            b.setSpan(new ForegroundColorSpan(colour), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (mark == Shadowing.RIGHT) continue;
            marks.add(new int[]{m.start(), m.end(), mark});
            String word = m.group();
            if (tap != null) b.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) {
                    tap.accept(word);
                }

                @Override public void updateDrawState(TextPaint ds) {
                    ds.setColor(colour);
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.setText(b, TextView.BufferType.SPANNABLE);
        if (tap != null) {
            t.setMovementMethod(LinkMovementMethod.getInstance());
            t.setHighlightColor(0);
        }
        TextMarks said = TextMarks.said(t, ui);
        for (int[] w : marks) said.word(w[0], w[1], w[2] == Shadowing.CLOSE);
    }

    /**
     * The round's summary: the average of the sentences the app could judge, and how many of the sentences tried
     * were said well. A sentence whose tries could not be judged was tried all the same (it counts among the
     * tried, never as said well), but has no score to average.
     */
    private void done(LinearLayout c) {
        int count = 0, judged = 0, sum = 0, well = 0;
        for (int i = 0; i < best.length; i++) {
            if (best[i] >= 0 || i < tried.length && tried[i]) count++;
            if (best[i] < 0) continue;
            judged++;
            sum += best[i];
            if (best[i] >= Shadowing.GOOD) well++;
        }
        // said From Persian without a recogniser: how many were said, no score
        boolean alone = judged == 0 && count > 0 && askedFromMeaning && !canListen();
        TextView t = ui.text(20, ui.text, Ui.MEDIUM);
        t.setText(count == 0 ? getString(R.string.shadow_none_tried) : alone ? getString(R.string.shadow_said_n, count, queue.size())
                : judged == 0 ? getString(R.string.shadow_none_judged)
                : getString(R.string.shadow_average, Math.round(sum / (float) judged)));
        c.addView(t, Page.full(ui.dp(8), ui.dp(6)));
        if (count > 0 && !alone) {
            TextView n = ui.text(14, ui.sub, Ui.REGULAR);
            n.setText(getString(R.string.shadow_well, well, count));
            c.addView(n, Page.full(0, ui.dp(16)));
        }
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        if (pool.size() > 1) {
            // a situation is said again in its order; otherwise eight other sentences
            TextView more = ui.pill(getString(situationName != null ? R.string.again : R.string.drill_more), true);
            more.setOnClickListener(v -> {
                seed++;
                start(null);
            });
            row.addView(more);
        }
        TextView close = ui.pill(getString(R.string.done), pool.size() <= 1);
        close.setOnClickListener(v -> finish());
        row.addView(close);
        c.addView(row, Page.full());
    }
}
