package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * "Listen and write": the phone says a word or a sentence, you write it. Five at a time, with
 * "5 new" for more. Words come from your saved words or a level's word list; sentences from the
 * grammar lessons (about half of them with the learner's own saved words, {@link OwnWords}). Each answer shows
 * the right spelling with the missed letters marked, and the meaning. The items not written right come back
 * once at the end of the round, with the letters missed left as gaps ({@link DictationRetry}). A word written
 * wrong becomes a spelling mistake of the course ("My mistakes", Learn's weak words); a saved word written
 * counts as its review (wrong: again soon; right, when due: on to its next review).
 */
public final class DictationActivity extends Activity {
    private static final int N = 5;
    static final String SAVED = "saved", SENTENCES = "sentences";
    private static final String[] SOURCES = {SAVED, "A1", "A2", "B1", "B2", "C1", SENTENCES};
    /** Shown recently (while the app runs), so a new set brings other items. */
    private static final Set<String> recent = new HashSet<>();
    /** The words chosen for each language while the app runs; none: the learner's level of that language. */
    private static final Map<Lang, String> chosen = new java.util.EnumMap<>(Lang.class);
    private String source = "A1";

    private Ui ui;
    private Store store;
    private Page page;
    /** The app-wide voice ({@link Speech}) has answered: it works (with or without this language) or not. */
    private boolean voiceAnswered;
    private Lang lang;
    private final Random random = new Random();
    private int checked, right;

    /** An item: what is said and written, and its meaning (shown after the answer). */
    private static final class Item {
        final String text, meaning;
        /** The word as saved or in the dictionary ("Tisch" for "der Tisch"); null for a sentence. */
        final String word;
        /** Asked again at the end of the round (not counted in the score), with its {@link #hint}. */
        final boolean again;
        final String hint;

        Item(String text, String meaning, String word, boolean again, String hint) {
            this.text = text;
            this.meaning = meaning;
            this.word = word;
            this.again = again;
            this.hint = hint == null ? "" : hint;
        }
    }

    /** Counts the rounds asked for: the sentences picked for an older one are not shown. */
    private int picking;
    /** The sentences with the learner's own words are being looked for (the page shows it is loading). */
    private boolean pickingNow;

    private final List<Item> items = new ArrayList<>();
    /** What was typed for each item, and whether it was checked: kept so a screen made anew shows them again. */
    private String[] typed = new String[0];
    private boolean[] done = new boolean[0];
    /**
     * The word lists have been read (also when some could not be): {@link Lexicon#grammar()} stays null when the
     * loading failed before it, and the page must not wait for it forever.
     */
    private boolean lexiconLoaded;
    /** The round of before the screen was made anew (dark mode, process death); null: none. */
    private Bundle savedRound;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        // opened anew, the language being learned; the language chosen here is kept while the screen is open
        lang = saved == null ? store.learning() : store.dictationLang();
        if (saved == null) store.setDictationLang(lang);
        if (saved != null && saved.getStringArray("texts") != null) {
            savedRound = saved;
            String src = saved.getString("source");
            for (String k : SOURCES) if (k.equals(src)) chosen.put(lang, k);
        }
        source = sourceOf(lang);
        page = new Page(this, ui, getString(R.string.listen_write));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        // the app-wide voice; once it has answered, the page shows the questions or "Install voice"
        Speech.whenReady(this, voiceReady);
        // the course, read away from the screen's thread: a word written wrong is noted there
        android.content.Context app = getApplicationContext();
        new Thread(() -> Store.course(app), "course").start();
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            lexiconLoaded = true;
            if (!restore()) next();
        }));
    }

    /** Kept, so that a closed screen can be taken off the voice's waiting list. */
    private final Runnable voiceReady = () -> {
        if (isDestroyed()) return;
        voiceAnswered = true;
        if (lexiconLoaded) render();
    };

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (!lexiconLoaded) {
            // made anew again before the lists were read: the round of before is kept as it was
            if (savedRound != null) out.putAll(savedRound);
            return;
        }
        String[] texts = new String[items.size()], meanings = new String[items.size()], words = new String[items.size()],
                hints = new String[items.size()];
        boolean[] again = new boolean[items.size()];
        for (int i = 0; i < items.size(); i++) {
            texts[i] = items.get(i).text;
            meanings[i] = items.get(i).meaning == null ? "" : items.get(i).meaning;
            words[i] = items.get(i).word == null ? "" : items.get(i).word;
            hints[i] = items.get(i).hint;
            again[i] = items.get(i).again;
        }
        out.putStringArray("words", words);
        out.putStringArray("hints", hints);
        out.putBooleanArray("again", again);
        out.putString("source", source);
        out.putStringArray("texts", texts);
        out.putStringArray("meanings", meanings);
        out.putStringArray("typed", typed);
        out.putBooleanArray("done", done);
    }

    /**
     * The round of before the screen was made anew (a switch to dark mode, or the app closed in the background):
     * the same items, with what was typed and checked. False when there is none (or it does not fit, or has no
     * items).
     */
    private boolean restore() {
        Bundle b = savedRound;
        savedRound = null;
        if (b == null) return false;
        String[] texts = b.getStringArray("texts"), meanings = b.getStringArray("meanings"), t = b.getStringArray("typed");
        boolean[] d = b.getBooleanArray("done");
        // no items: the screen was turned while the sentences were being picked; a round is made again
        if (texts == null || texts.length == 0 || meanings == null || t == null || d == null || meanings.length != texts.length
                || t.length != texts.length || d.length != texts.length) return false;
        String[] words = b.getStringArray("words"), hints = b.getStringArray("hints");
        boolean[] again = b.getBooleanArray("again");
        boolean extra = words != null && hints != null && again != null && words.length == texts.length
                && hints.length == texts.length && again.length == texts.length;
        items.clear();
        for (int i = 0; i < texts.length; i++) {
            String w = extra && !words[i].isEmpty() ? words[i] : null;
            items.add(new Item(texts[i], meanings[i], w, extra && again[i], extra ? hints[i] : ""));
        }
        typed = t;
        done = d;
        checked = 0;
        right = 0;
        for (int i = 0; i < items.size(); i++) {
            if (!done[i]) continue;
            checked++;
            if (!items.get(i).again && grade(items.get(i).text, typed[i] == null ? "" : typed[i]).grade == Dictation.Grade.RIGHT) right++;
        }
        render();
        return true;
    }

    /** Back within the round asks: what was checked counts, the rest is not asked any more. */
    @Override public void onBackPressed() {
        LeaveRound.ask(this, ui, checked > 0 && checked < items.size(), R.string.round_quit_kept, this::finish);
    }

    private boolean resumedOnce;

    @Override protected void onResume() {
        super.onResume();
        // back from "Install voice": the voice may have the language now
        if (resumedOnce && voiceAnswered) {
            boolean had = canSpeak();
            // a voice that had failed to start is started again: the page is drawn again when it answers
            if (Speech.recheck(this)) Speech.whenReady(this, voiceReady);
            else if (had != canSpeak() && lexiconLoaded) render();
        }
        resumedOnce = true;
    }

    @Override protected void onStop() {
        Speech.stop();          // not said on behind another screen
        super.onStop();
    }

    @Override protected void onDestroy() {
        Speech.cancel(voiceReady);
        super.onDestroy();
    }

    private boolean canSpeak() {
        return voiceAnswered && Speech.has(lang);
    }

    private void say(String text, boolean slow) {
        if (!canSpeak()) return;
        Speech.speak(this, text, lang, slow ? 0.6f : 0.95f);
    }

    // ------------------------------------------------------------------ choosing items

    /** What a language is practised with: the words chosen last, else those of the learner's level. */
    private String sourceOf(Lang l) {
        String s = chosen.get(l);
        if (s != null) return s;
        String level = store.myLevel(l);
        return java.util.Arrays.asList(SOURCES).contains(level) ? level : "A1";
    }

    private void next() {
        int ticket = ++picking;
        Map<String, String> words = new LinkedHashMap<>();
        Map<String, String> pool = pool(words);
        pickingNow = false;
        if (SENTENCES.equals(source) && pool.size() > N) {
            // about half the sentences with the learner's own words: looked for away from the screen's thread
            set(new ArrayList<>());
            pickingNow = true;
            render();
            List<String> texts = new ArrayList<>(pool.keySet());
            ShadowingActivity.matchOwn(this, lang, texts, own -> {
                if (ticket != picking) return;
                pickingNow = false;
                List<String> mine = new ArrayList<>(), rest = new ArrayList<>();
                for (int i = 0; i < texts.size(); i++) (own.contains(i) ? mine : rest).add(texts.get(i));
                List<String> chosen = Dictation.pick(mine, N / 2, random, recent);
                chosen.addAll(Dictation.pick(rest, N - chosen.size(), random, recent));
                if (chosen.size() < N) for (String x : Dictation.pick(mine, N, random, recent)) if (chosen.size() < N && !chosen.contains(x)) chosen.add(x);
                java.util.Collections.shuffle(chosen, random);
                set(items(chosen, pool, words));
                render();
            });
            return;
        }
        set(items(Dictation.pick(new ArrayList<>(pool.keySet()), N, random, recent), pool, words));
        render();
    }

    /** A new round of these items. */
    private void set(List<Item> chosen) {
        items.clear();
        items.addAll(chosen);
        for (Item i : items) recent.add(i.text);
        if (recent.size() > 300) recent.clear();
        typed = new String[items.size()];
        java.util.Arrays.fill(typed, "");
        done = new boolean[items.size()];
        checked = 0;
        right = 0;
    }

    private static List<Item> items(List<String> chosen, Map<String, String> pool, Map<String, String> words) {
        List<Item> out = new ArrayList<>();
        for (String t : chosen) out.add(new Item(t, pool.get(t), words.get(t), false, ""));
        return out;
    }

    /** What can be asked: text → meaning; {@code words} gets each word's own form (text → word). */
    private Map<String, String> pool(Map<String, String> words) {
        Map<String, String> pool = new LinkedHashMap<>();         // text → meaning
        Dict dict = Lexicon.dict(lang);
        if (SAVED.equals(source)) {
            for (Notebook.Card c : Store.notebook(this).saved(null))
                if (c.lang == lang && c.word.split(" ").length <= 3) {
                    pool.put(spoken(c.word), c.back);
                    words.put(spoken(c.word), c.word);
                }
        } else if (SENTENCES.equals(source)) {
            Grammar g = Lexicon.grammar();
            if (g != null) {
                // sentences up to the learner's level (B2 at most: those of C1 are too long to write down)
                int top = Math.max(0, Math.min(3, java.util.Arrays.asList(Grammar.LEVELS).indexOf(store.myLevel(lang))));
                for (Grammar.Lesson l : g.of(lang)) {
                    if (l.levelIndex() > top) continue;
                    for (String[] ex : l.examples) {
                        if (ex.length < 3 || ex[0].length() > 70 || ex[0].length() < 8) continue;
                        // a number is heard as a word and may be written either way: not for a dictation
                        if (ex[0].matches(".*\\d.*")) continue;
                        pool.put(ex[0], ex[2] + "\n" + ex[1]);
                    }
                }
            }
        } else {
            Levels lv = Lexicon.levels(lang);
            if (lv != null && dict != null) {
                for (String w : lv.words(source)) {
                    Dict.Entry e = dict.find(w);
                    if (e == null || w.length() < 3 || w.contains(" ")) continue;
                    pool.put(spoken(e.word), dict.summary(e.word));
                    words.put(spoken(e.word), e.word);
                }
            }
        }
        return pool;
    }

    /** A German noun is said and written with its article ("der Tisch"). */
    private String spoken(String word) {
        if (lang != Lang.DE || word.isEmpty() || !Character.isUpperCase(word.charAt(0)) || word.contains(" ")) return word;
        Nouns n = Lexicon.nouns();
        Nouns.Info i = n == null ? null : n.lookup(word);
        if (i == null || i.genders.size() != 1 || !i.noun.equals(word)) return word;
        return Nouns.article(i.genders.get(0)) + " " + word;
    }

    // ------------------------------------------------------------------ screen

    private void render() {
        LinearLayout c = page.content;
        c.removeAllViews();
        c.addView(chips(new String[]{Lang.DE.label, Lang.EN.label}, lang == Lang.DE ? 0 : 1, i -> {
            lang = i == 0 ? Lang.DE : Lang.EN;
            store.setDictationLang(lang);
            source = sourceOf(lang);
            next();
        }));
        String[] names = new String[SOURCES.length];
        int sel = 0;
        for (int i = 0; i < SOURCES.length; i++) {
            names[i] = SAVED.equals(SOURCES[i]) ? getString(R.string.saved_words)
                    : SENTENCES.equals(SOURCES[i]) ? getString(R.string.sentences) : getString(R.string.level_words, SOURCES[i]);
            if (SOURCES[i].equals(source)) sel = i;
        }
        c.addView(chips(names, sel, i -> {
            source = SOURCES[i];
            chosen.put(lang, source);
            next();
        }));

        if (!canSpeak()) {
            LinearLayout b = box();
            TextView t = ui.text(16, ui.text, Ui.MEDIUM);
            t.setText(voiceAnswered ? getString(R.string.no_voice, lang.label) : getString(R.string.loading));
            b.addView(t);
            if (voiceAnswered) {
                TextView h = ui.text(14, ui.sub, Ui.REGULAR);
                h.setText(R.string.no_voice_hint);
                h.setLineSpacing(0, 1.2f);
                b.addView(h, Page.full(ui.dp(6), 0));
                TextView install = ui.pill(getString(R.string.install_voice), true);
                install.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
                    } catch (RuntimeException e) {
                        android.widget.Toast.makeText(this, R.string.no_voice_settings, android.widget.Toast.LENGTH_LONG).show();
                    }
                });
                b.addView(install, Page.full(ui.dp(14), 0));
            }
            c.addView(b);
            return;
        }
        if (items.isEmpty()) {
            TextView t = ui.text(16, ui.text, Ui.MEDIUM);
            t.setText(pickingNow ? getString(R.string.loading) : SAVED.equals(source) ? getString(R.string.dictation_no_saved, lang.label) : getString(R.string.practice_none));
            t.setLineSpacing(0, 1.2f);
            c.addView(t, Page.full(ui.dp(20), 0));
            return;
        }
        TextView how = ui.text(14, ui.sub, Ui.REGULAR);
        how.setText(R.string.dictation_how);
        c.addView(how, Page.full(ui.dp(4), ui.dp(10)));
        for (int i = 0; i < items.size(); i++) c.addView(question(i, items.get(i)));
        TextView score = ui.text(16, ui.text, Ui.MEDIUM);
        score.setGravity(Gravity.CENTER);
        score.setTag("score");
        score.setVisibility(View.GONE);
        if (checked == items.size()) {
            // all checked before the page was drawn again
            score.setText(scoreText());
            score.setVisibility(View.VISIBLE);
        }
        c.addView(score, Page.full(ui.dp(8), ui.dp(8)));
        TextView more = ui.pill(getString(R.string.five_new), true);
        more.setOnClickListener(v -> {
            next();
            page.scroll.scrollTo(0, 0);
            ScreenReader.focus(page.content.findViewWithTag("play0"));
        });
        more.setMinHeight(ui.dp(52));
        c.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    interface Pick {
        void on(int i);
    }

    private View chips(String[] names, int selected, Pick pick) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, ui.dp(2), 0, ui.dp(8));
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            boolean on = i == selected;
            TextView t = ui.text(14, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(48));
            t.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            t.setBackground(ui.ripple(on ? ui.round(ui.accent, 24) : ui.outline(ui.surface, ui.line, 24), 24));
            t.setSelected(on);
            t.setOnClickListener(v -> {
                if (k != selected) pick.on(k);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            row.addView(t, lp);
        }
        hs.addView(row);
        // the chosen one in sight, also when it is far to the right (Sentences)
        View sel = selected >= 0 && selected < row.getChildCount() ? row.getChildAt(selected) : null;
        if (sel != null) hs.post(() -> {
            if (sel.getRight() > hs.getWidth()) hs.scrollTo(sel.getRight() - hs.getWidth() + ui.dp(8), 0);
        });
        return hs;
    }

    private LinearLayout box() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.surface, 18));
        b.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        b.setLayoutParams(Page.full(0, ui.dp(12)));
        return b;
    }

    /** The items of the first pass (those asked again are not counted twice). */
    private int firstPass() {
        int n = 0;
        for (Item i : items) if (!i.again) n++;
        return n;
    }

    /** The round's score; with the items asked again, how many were right the second time. */
    private String scoreText() {
        String s = getString(R.string.score, right, firstPass());
        int again = 0, againRight = 0;
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).again) continue;
            again++;
            if (done[i] && grade(items.get(i).text, typed[i] == null ? "" : typed[i]).grade == Dictation.Grade.RIGHT) againRight++;
        }
        return again == 0 ? s : s + "\n" + getString(R.string.dictation_again_score, againRight, again);
    }

    /**
     * The first pass is all checked: the items not written right come once more at the end, with their missed
     * letters as gaps. True when there are such items (the page is drawn again with them).
     */
    private boolean askAgain() {
        boolean[] wrong = new boolean[items.size()], again = new boolean[items.size()];
        for (int i = 0; i < items.size(); i++) {
            again[i] = items.get(i).again;
            wrong[i] = done[i] && !again[i] && grade(items.get(i).text, typed[i] == null ? "" : typed[i]).grade != Dictation.Grade.RIGHT;
        }
        List<Integer> ask = DictationRetry.toAsk(wrong, again);
        if (ask.isEmpty()) return false;
        int first = items.size();
        for (int i : ask) {
            Item it = items.get(i);
            Dictation.Result r = grade(it.text, typed[i] == null ? "" : typed[i]);
            items.add(new Item(it.text, it.meaning, it.word, true, DictationRetry.hint(it.text, r.missed)));
        }
        typed = java.util.Arrays.copyOf(typed, items.size());
        for (int i = first; i < typed.length; i++) typed[i] = "";
        done = java.util.Arrays.copyOf(done, items.size());
        render();
        // on to the first item asked again
        page.scroll.post(() -> {
            View v = page.content.findViewWithTag("again" + first);
            if (v != null) page.scroll.smoothScrollTo(0, Math.max(0, v.getTop() - ui.dp(8)));
            EditText e = v instanceof ViewGroup ? findEdit((ViewGroup) v) : null;
            if (e != null) e.requestFocus();
        });
        return true;
    }

    /**
     * A first-pass answer counts beyond the round: a saved word written is its review (wrong: again soon;
     * right, when due: on to its next review); a word written wrong becomes a spelling mistake of the course.
     */
    private void noteAnswer(Item item, Dictation.Result r) {
        if (item.again) return;
        long now = System.currentTimeMillis();
        boolean wrong = r.grade == Dictation.Grade.WRONG;
        // each answer counts once for the streak and the progress page: as the word's review, else as practice
        Notebook nb = Store.notebook(this);
        Notebook.Card card = SAVED.equals(source) && item.word != null ? nb.get(lang, item.word) : null;
        if (card != null && (wrong || card.due <= now)) nb.answer(card, wrong ? Notebook.AGAIN : Notebook.GOOD, now);
        else nb.practiced(!wrong, now);
        if (!wrong || item.word == null) return;
        Dict d = Lexicon.dict(lang);
        Dict.Entry e = SkillNotes.entry(d, item.word, Lexicon.resolver().forms(item.word, lang));
        if (e == null) return;
        Course course = Store.course(this);
        if (SkillNotes.note(course, lang, d, Lexicon.nouns(), e, item.meaning, Course.SPELLING, now,
                Store.notebook(this).isSaved(lang, e.word)) != null) course.save();
    }

    private View question(int index, Item item) {
        LinearLayout b = box();
        b.setTag("again" + index);
        TextView num = ui.line(12, ui.accent, Ui.MEDIUM);
        num.setText(item.again ? getString(R.string.dictation_again_n, index + 1) : getString(R.string.question_n, index + 1));
        b.addView(num);

        PracticeActivity.Flow buttons = new PracticeActivity.Flow(this, ui.dp(10));
        // the same icons as Shadowing and the listening drill: play to listen, the speaker to hear it slowly
        LinearLayout play = ui.actionPill(Icons.Kind.PLAY, getString(R.string.listen));
        play.setOnClickListener(v -> say(item.text, false));
        play.setTag("play" + index);
        buttons.addView(play);
        LinearLayout slow = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.slowly));
        slow.setOnClickListener(v -> say(item.text, true));
        buttons.addView(slow);
        b.addView(buttons, Page.full(ui.dp(10), 0));
        String twin = item.word == null ? null : Homophones.of(lang, item.text);
        if (twin != null && item.meaning != null && !item.meaning.isEmpty()) {
            // meat or meet: the ear cannot tell them apart, the meaning does
            TextView two = ui.text(14, ui.sub, Ui.REGULAR);
            two.setText(getString(R.string.dictation_sounds_like, twin));
            two.setLineSpacing(0, 1.2f);
            b.addView(two, Page.full(ui.dp(10), 0));
            TextView which = ui.text(16, ui.text, Ui.MEDIUM);
            which.setText(item.meaning);
            which.setLineSpacing(0, 1.2f);
            Ui.bidi(which);
            b.addView(which, Page.full(ui.dp(2), 0));
        }
        if (item.again && !item.hint.isEmpty()) {
            // the right spelling with the letters missed the first time as gaps
            TextView hint = ui.text(16, ui.sub, Ui.MEDIUM);
            hint.setText(getString(R.string.dictation_hint, item.hint));
            hint.setContentDescription(getString(R.string.dictation_hint_desc) + " " + item.hint);
            b.addView(hint, Page.full(ui.dp(10), 0));
        }

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText in = new EditText(this);
        in.setHint(R.string.write_what_you_hear);
        in.setHintTextColor(ui.sub);
        in.setTextColor(ui.text);
        ui.textSize(in, 17);
        in.setSingleLine(true);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setBackground(ui.outline(ui.bg, ui.fieldLine, 12));
        in.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        in.setMinHeight(ui.dp(48));
        in.setContentDescription(getString(R.string.answer_n, index + 1));
        inputRow.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView check = ui.pill(getString(R.string.check), true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = ui.dp(10);
        inputRow.addView(check, cp);
        b.addView(new LetterKeys(this, ui, in, () -> lang == Lang.DE), Page.full(ui.dp(12), 0));
        b.addView(inputRow, Page.full(ui.dp(12), 0));

        TextView result = ui.text(15, ui.text, Ui.MEDIUM);
        result.setVisibility(View.GONE);
        b.addView(result, Page.full(ui.dp(12), 0));
        TextView rightIs = ui.text(13, ui.sub, Ui.MEDIUM);
        rightIs.setText(R.string.dictation_right_is);
        rightIs.setVisibility(View.GONE);
        b.addView(rightIs, Page.full(ui.dp(8), 0));
        TextView answer = ui.text(19, ui.text, Ui.REGULAR);
        answer.setVisibility(View.GONE);
        answer.setTextIsSelectable(true);
        b.addView(answer, Page.full(ui.dp(4), 0));
        TextView meaning = ui.text(14, ui.sub, Ui.REGULAR);
        meaning.setVisibility(View.GONE);
        meaning.setLineSpacing(0, 1.25f);
        Ui.bidi(meaning);
        b.addView(meaning, Page.full(ui.dp(6), 0));

        // the answer shown under the question; true when it was right
        java.util.function.BooleanSupplier reveal = () -> {
            Dictation.Result r = grade(item.text, typed[index] == null ? "" : typed[index]);
            in.setEnabled(false);
            check.setVisibility(View.GONE);
            boolean ok = r.grade == Dictation.Grade.RIGHT;
            result.setText(ok ? getString(R.string.correct)
                    : r.grade == Dictation.Grade.ALMOST ? getString(R.string.almost, note(r.note)) : getString(R.string.wrong));
            result.setTextColor(ok ? ui.good : r.grade == Dictation.Grade.ALMOST ? ui.almost() : ui.danger);
            result.setVisibility(View.VISIBLE);
            answer.setText(Ui.in(lang, marked(item.text, ok ? new boolean[item.text.length()] : r.missed)));
            answer.setVisibility(View.VISIBLE);
            rightIs.setVisibility(ok ? View.GONE : View.VISIBLE);
            if (twin == null && item.meaning != null && !item.meaning.isEmpty()) {
                meaning.setText(item.meaning);
                meaning.setVisibility(View.VISIBLE);
            }
            return ok;
        };
        in.setText(typed[index]);
        in.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int b2, int n) {
            }

            @Override public void onTextChanged(CharSequence t, int a, int b2, int n) {
            }

            @Override public void afterTextChanged(android.text.Editable e) {
                if (!done[index]) typed[index] = e.toString();
            }
        });
        // checked before the page was drawn again (dark mode, a voice that answered late): shown as it was
        if (done[index]) reveal.getAsBoolean();
        Runnable run = () -> {
            if (done[index]) return;
            String t = in.getText().toString();
            if (Text.clean(t).isEmpty()) {
                in.requestFocus();
                Feel.wrong(in);
                return;
            }
            typed[index] = t;
            done[index] = true;
            boolean ok = reveal.getAsBoolean();
            noteAnswer(item, grade(item.text, t));
            CharSequence verdict = ok ? result.getText() : result.getText() + ". " + getString(R.string.gq_right_answer, item.text);
            // (the last one of the first pass: the page is drawn again with the ones to write once more)
            if (checked + 1 < items.size() || item.again) ScreenReader.verdict(result, verdict);
            else Feel.say(b, verdict);
            if (ok) {
                if (!item.again) right++;
                Feel.right(b);
            } else {
                Feel.wrong(b);
            }
            checked++;
            if (checked == items.size() && askAgain()) return;
            if (checked == items.size()) {
                View s = page.content.findViewWithTag("score");
                if (s instanceof TextView) {
                    ((TextView) s).setText(scoreText());
                    s.setVisibility(View.VISIBLE);
                }
                InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (im != null) im.hideSoftInputFromWindow(in.getWindowToken(), 0);
            } else if (!Feel.screenReader(this)) {
                focusNext(index);
            }
        };
        check.setOnClickListener(v -> run.run());
        in.setOnEditorActionListener((v, id, ev) -> {
            run.run();
            return true;
        });
        return b;
    }

    /** German nouns: the article counts, but forgetting it is only "almost". */
    private Dictation.Result grade(String expected, String typed) {
        Dictation.Result r = Dictation.heard(expected, typed, lang);
        if (r.grade == Dictation.Grade.WRONG && lang == Lang.DE && expected.matches("(der|die|das) .+")) {
            String noun = expected.substring(4);
            Dictation.Result without = Dictation.check(noun, typed, lang);
            if (without.grade == Dictation.Grade.RIGHT) return new Dictation.Result(Dictation.Grade.ALMOST, "article", Dictation.missed(expected, typed));
        }
        return r;
    }

    private String note(String n) {
        switch (n) {
            case Dictation.NOTE_CAPITAL: return getString(R.string.note_capital);
            case Dictation.NOTE_UMLAUT: return getString(R.string.note_umlaut);
            case Dictation.NOTE_TYPO: return getString(R.string.note_typo);
            case Dictation.NOTE_NUMBER: return getString(R.string.note_number);
            case Dictation.NOTE_OLD: return getString(R.string.note_old);
            case Dictation.NOTE_APOSTROPHE: return getString(R.string.note_apostrophe);
            case Dictation.NOTE_SHORT: return getString(R.string.note_short);
            case Dictation.NOTE_SPACES: return getString(R.string.note_spaces);
            case "article": return getString(R.string.note_article);
            default: return n;
        }
    }

    /** The right answer with the letters that were missed marked (bold on the highlighter): right letters are never red. */
    private CharSequence marked(String text, boolean[] missed) {
        SpannableStringBuilder b = new SpannableStringBuilder(text);
        for (int i = 0; i < text.length() && i < missed.length; i++) {
            if (!missed[i]) continue;
            b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), i, i + 1, 0);
            b.setSpan(new BackgroundColorSpan(ui.highlight), i, i + 1, 0);
        }
        return b;
    }

    private void focusNext(int index) {
        LinearLayout c = page.content;
        int seen = -1;
        for (int i = 0; i < c.getChildCount(); i++) {
            View v = c.getChildAt(i);
            EditText e = v instanceof ViewGroup ? findEdit((ViewGroup) v) : null;
            if (e == null) continue;
            seen++;
            if (seen > index && e.isEnabled()) {
                e.requestFocus();
                return;
            }
        }
    }

    private static EditText findEdit(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof EditText) return (EditText) v;
            if (v instanceof ViewGroup) {
                EditText e = findEdit((ViewGroup) v);
                if (e != null) return e;
            }
        }
        return null;
    }
}
