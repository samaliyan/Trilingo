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
import java.util.Collections;
import java.util.List;

/**
 * Flashcards with spaced repetition: the word first, the translation after "Show answer".
 * "Again" brings it back in 10 minutes; "Good" and "Easy" push it further each time.
 */
public final class ReviewActivity extends Activity {
    /** Folder to review; {@link #ALL_SAVED} = all saved words; missing = saved and recently looked-up words. */
    static final String EXTRA_FOLDER = "folder";
    static final String ALL_SAVED = "\u0001all";
    /** True: the cards of the folder even if none is due ("Review these words" in Saved words). */
    static final String EXTRA_ANYWAY = "anyway";
    /** True: only the hard words of the folder ({@link Notebook#hard}), from the Hard words filter. */
    static final String EXTRA_HARD = "hard";
    /** Cards in one session at most. */
    static final int SESSION = 20;

    private Ui ui;
    private Notebook nb;
    private Page page;
    private final List<Notebook.Card> queue = new ArrayList<>();
    private int done, total;

    /** Answers and saved words change what the Word card widget shows. */
    @Override protected void onPause() {
        super.onPause();
        WidgetProvider.updateAll(this);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        nb = Store.notebook(this);
        page = new Page(this, ui, getString(R.string.review));
        Speech.warmUp(this);        // the app-wide voice (one engine, so voices of two screens do not overlap)
        // the word lists decide which recent words are real words: loaded first (at once when already loaded);
        // meanwhile a word that something is coming, not a blank page (start() clears it)
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        wait.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.content.addView(wait);
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (!isDestroyed()) start(getIntent().getBooleanExtra(EXTRA_ANYWAY, false));
        }));
    }

    @Override protected void onDestroy() {
        Speech.stop();
        super.onDestroy();
    }

    /** Opened from Practice (not from a folder of Saved words): the words to review can be chosen. */
    private boolean fromHome() {
        return getIntent().getStringExtra(EXTRA_FOLDER) == null;
    }

    /** The chosen scope ("" all, "lang:de", "folder:Class"), from Practice only. */
    private String scope() {
        if (!fromHome()) return "";
        String sc = new Store(this).reviewScope();
        // a folder deleted since: all words again
        if (sc.startsWith("folder:") && !nb.folders().contains(sc.substring(7))) return "";
        return sc;
    }

    private boolean hardOnly() {
        return !fromHome() && getIntent().getBooleanExtra(EXTRA_HARD, false);
    }

    private String folder() {
        String sc = scope();
        if (sc.startsWith("folder:")) return sc.substring(7);
        String f = getIntent().getStringExtra(EXTRA_FOLDER);
        return ALL_SAVED.equals(f) ? null : f;
    }

    private Lang lang() {
        String sc = scope();
        return sc.startsWith("lang:") ? Lang.of(sc.substring(5)) : null;
    }

    private List<Lookup> recent() {
        // one folder: only its saved words
        return fromHome() && !scope().startsWith("folder:") && new Store(this).reviewRecent()
                ? Notebook.reviewable(Store.history(this).items(), Lexicon.resolver()::isWord) : null;
    }

    private List<Lookup> allRecent() {
        return fromHome() && new Store(this).reviewRecent()
                ? Notebook.reviewable(Store.history(this).items(), Lexicon.resolver()::isWord) : null;
    }

    /**
     * Which words to review, above the card: All, German, English and each folder, with the words due in each
     * (as Anki's decks). Shown from Practice when there is a choice; the choice is kept for next time.
     */
    private View scopeRow() {
        if (!fromHome()) return null;
        long now = System.currentTimeMillis();
        String cur = scope();
        // the words due in every scope, counted in one pass over the "All" list: a language's are its words in
        // that list, a folder's its saved words there (a folder's review leaves Recent out, and the recent words
        // in the list are not saved). The same numbers as one due() per chip, which with thousands of cards
        // was a pass over the notebook (and a sort) for each folder.
        List<Notebook.Card> dueAll = nb.due(null, null, allRecent(), now, Integer.MAX_VALUE);
        java.util.Map<Lang, Integer> byLang = new java.util.HashMap<>();
        java.util.Map<String, Integer> byFolder = new java.util.HashMap<>();
        for (Notebook.Card c : dueAll) {
            byLang.merge(c.lang, 1, Integer::sum);
            if (c.saved) byFolder.merge(c.folder, 1, Integer::sum);
        }
        List<String[]> opts = new ArrayList<>();       // scope, label
        opts.add(new String[]{"", getString(R.string.review_all, dueAll.size())});
        int langs = 0;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            Integer due = byLang.get(l);
            int n = due == null ? 0 : due;
            if (n > 0) langs++;
            if (n > 0 || cur.equals("lang:" + l.code)) opts.add(new String[]{"lang:" + l.code, l.label + " · " + n});
        }
        int folders = 0;
        for (String f : nb.folders()) {
            Integer due = byFolder.get(f);
            int n = due == null ? 0 : due;
            if (n > 0) folders++;
            if (n > 0 || cur.equals("folder:" + f)) opts.add(new String[]{"folder:" + f, f + " · " + n});
        }
        if (langs < 2 && folders == 0 && cur.isEmpty()) return null;      // nothing to choose
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (String[] o : opts) {
            boolean on = o[0].equals(cur);
            TextView chip = ui.pill(o[1], on);
            chip.setAllCaps(false);
            chip.setSelected(on);
            Ui.bidi(chip);
            chip.setContentDescription(getString(on ? R.string.review_scope_on : R.string.review_scope, o[1]));
            chip.setOnClickListener(v -> {
                if (o[0].equals(scope())) return;
                new Store(this).setReviewScope(o[0]);
                Feel.tick(v);
                start(false);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40));
            lp.rightMargin = ui.dp(8);
            row.addView(chip, lp);
        }
        hs.addView(row);
        return hs;
    }

    /** Fills the queue with the cards due now; {@code anyway}: the oldest cards even if not due. */
    private void start(boolean anyway) {
        queue.clear();
        done = 0;
        long now = System.currentTimeMillis();
        queue.addAll(hardOnly() ? nb.hardDue(folder(), anyway ? Long.MAX_VALUE : now, SESSION)
                : nb.due(folder(), lang(), recent(), anyway ? Long.MAX_VALUE : now, SESSION));
        for (Notebook.Card c : queue) dueHere.put(c.key(), c.due);
        if (anyway) Collections.shuffle(queue);
        total = queue.size();
        if (queue.isEmpty()) empty();
        else front();
    }

    private void empty() {
        LinearLayout c = page.content;
        c.removeAllViews();
        page.title.setText(R.string.review);
        View scopes = scopeRow();
        if (scopes != null) c.addView(scopes, Page.full(0, ui.dp(4)));
        TextView t = ui.text(20, ui.text, Ui.MEDIUM);
        t.setText(done > 0 ? getResources().getQuantityString(R.plurals.reviewed_n, done, done) : getString(R.string.review_nothing));
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(48), ui.dp(16), 0);
        c.addView(t, Page.full());
        TextView h = ui.text(15, ui.sub, Ui.REGULAR);
        int learned = nb.learned();
        h.setText(getResources().getQuantityString(R.plurals.learned_n, learned, learned));
        h.setGravity(Gravity.CENTER);
        h.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0);
        c.addView(h, Page.full());
        View grammar = grammarCard();
        if (grammar != null) c.addView(grammar, Page.full(ui.dp(24), 0));
        if (hardOnly() ? nb.hardDue(folder(), Long.MAX_VALUE, 1).isEmpty()
                : nb.due(folder(), lang(), recent(), Long.MAX_VALUE, 1).isEmpty()) {
            TextView hint = ui.text(14, ui.sub, Ui.REGULAR);
            hint.setText(R.string.review_empty_hint);
            hint.setGravity(Gravity.CENTER);
            hint.setLineSpacing(0, 1.25f);
            hint.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), 0);
            c.addView(hint, Page.full());
            return;
        }
        TextView anyway = ui.pill(getString(R.string.review_anyway), false);
        anyway.setOnClickListener(v -> start(true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = ui.dp(24);
        c.addView(anyway, lp);
    }

    /** Back from today's grammar review: the summary without its card. */
    @Override protected void onRestart() {
        super.onRestart();
        if (queue.isEmpty() && page != null && Lexicon.grammar() != null) empty();
    }

    /**
     * "Grammar: 3 questions" when grammar lessons are due for review and today's grammar review is not done
     * yet (only in the review of all words, not of one folder). Null otherwise.
     */
    private View grammarCard() {
        if (getIntent().getStringExtra(EXTRA_FOLDER) != null && !ALL_SAVED.equals(getIntent().getStringExtra(EXTRA_FOLDER))
                || !scope().isEmpty() || hardOnly()) return null;
        int n = GrammarReviewActivity.plan(this).size();
        if (n == 0) return null;
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.ripple(ui.outline(GrammarViews.orangeSoft(ui), GrammarViews.orangeLine(ui), 18), 18));
        b.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(16));
        TextView t = ui.text(17, ui.text, Ui.MEDIUM);
        t.setText(getResources().getQuantityString(R.plurals.gx_daily_questions, n, n));
        b.addView(t, Page.full());
        TextView s = ui.text(14, ui.sub, Ui.REGULAR);
        s.setText(R.string.gx_daily_review_note);
        s.setLineSpacing(0, 1.2f);
        b.addView(s, Page.full(ui.dp(4), ui.dp(12)));
        TextView go = ui.pill(getString(R.string.gx_daily_start), true);
        go.setOnClickListener(Ui.once(v -> startActivity(new android.content.Intent(this, GrammarReviewActivity.class))));
        b.addView(go, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46)));
        b.setOnClickListener(Ui.once(v -> startActivity(new android.content.Intent(this, GrammarReviewActivity.class))));
        return b;
    }

    private LinearLayout card(Notebook.Card c) {
        page.title.setText(getString(R.string.review_progress, done + 1, total));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(ui.round(ui.surface, 22));
        box.setPadding(ui.dp(20), ui.dp(28), ui.dp(20), ui.dp(24));
        box.setMinimumHeight(ui.dp(220));
        TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
        String level = Lexicon.level(c.word, c.lang);
        meta.setText(c.lang.label + (level == null ? "" : " · " + level) + (c.isNew() ? " · " + getString(R.string.new_word) : ""));
        box.addView(meta);
        TextView word = ui.text(30, ui.text, Ui.MEDIUM);
        word.setText(c.word);
        word.setGravity(Gravity.CENTER);
        Ui.bidi(word);
        word.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(word, Page.full(ui.dp(14), 0));
        Nouns n = Lexicon.nouns();
        if (c.lang == Lang.DE && n != null && !c.word.isEmpty() && Character.isUpperCase(c.word.charAt(0))) {
            Nouns.Info info = n.lookup(c.word);
            if (info != null && info.genders.size() == 1) {
                TextView art = ui.text(16, ui.sub, Ui.MEDIUM);
                art.setText(Nouns.article(info.genders.get(0)) + " " + info.noun);
                art.setGravity(Gravity.CENTER);
                box.addView(art, Page.full(ui.dp(4), 0));
            }
        }
        if (Speech.canSpeak(c.lang)) {
            ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.accent, getString(R.string.speak_lang, c.lang.label));
            say.setOnClickListener(v -> speak(c));
            box.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        }
        return box;
    }

    /** Tapped: said, or the app's message when there is no voice for the language. */
    private void speak(Notebook.Card c) {
        Speech.speak(this, c.word, c.lang);
    }

    // ------------------------------------------------------------------ review modes

    /** The chosen way to review (see {@link ReviewModes}). */
    private int mode() {
        return new Store(this).reviewMode();
    }

    /**
     * How to review, under the words to review: flashcards, meaning first, type the word, listen and type,
     * a word in a sentence, or mixed. Kept for next time.
     */
    private View modeRow() {
        int[] names = {R.string.rm_flash, R.string.rm_reverse, R.string.rm_type, R.string.rm_listen, R.string.rm_sentence, R.string.rm_mixed};
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        int cur = mode();
        for (int i = 0; i < ReviewModes.COUNT; i++) {
            final int m = i;
            boolean on = m == cur;
            TextView chip = ui.pill(getString(names[i]), on);
            chip.setAllCaps(false);
            chip.setSelected(on);
            chip.setContentDescription(getString(on ? R.string.review_scope_on : R.string.review_scope, getString(names[i])));
            chip.setOnClickListener(v -> {
                if (m == mode()) return;
                new Store(this).setReviewMode(m);
                Feel.tick(v);
                front();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(40));
            lp.rightMargin = ui.dp(8);
            row.addView(chip, lp);
        }
        hs.addView(row);
        if (cur >= 3) hs.post(() -> hs.scrollTo(row.getChildAt(cur).getLeft() - ui.dp(16), 0));
        return hs;
    }

    /** Cards for which no sentence was found this session (not asked again). */
    private final java.util.Set<String> noSentence = new java.util.HashSet<>();

    /**
     * Sentences found this session for cards whose own sentence does not show the word as it is written (a word
     * saved from "Er ging nach Hause"): the card keeps its own sentence, this one is only used here.
     */
    private final java.util.Map<String, String[]> found = new java.util.HashMap<>();

    /** The card's sentence with the word to fill in: its own, else one found this session; null when none. */
    private ReviewModes.Cloze cloze(Notebook.Card c) {
        ReviewModes.Cloze z = c.example.isEmpty() ? null : ReviewModes.cloze(c.example, c.word, c.lang);
        if (z != null) return z;
        String[] f = found.get(c.key());
        return f == null ? null : ReviewModes.cloze(f[0], c.word, c.lang);
    }

    /** The translation of the sentence {@link #cloze} gives. */
    private String clozeTr(Notebook.Card c) {
        if (!c.example.isEmpty() && ReviewModes.cloze(c.example, c.word, c.lang) != null) return c.exampleTr;
        String[] f = found.get(c.key());
        return f != null ? f[1] : "";
    }

    private boolean online() {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        android.net.Network n = cm == null ? null : cm.getActiveNetwork();
        return n != null;
    }

    private void front() {
        if (queue.isEmpty()) return;
        Notebook.Card c = queue.get(0);
        LinearLayout content = page.content;
        content.removeAllViews();
        // the choice of words and of the way to review, before the first card of a session
        View scopes = done == 0 ? scopeRow() : null;
        if (scopes != null) content.addView(scopes, Page.full(0, ui.dp(4)));
        if (done == 0) content.addView(modeRow(), Page.full(ui.dp(4), ui.dp(4)));
        boolean sentence = cloze(c) != null || (!noSentence.contains(c.key()) && online() && c.lang != Lang.FA);
        int m = ReviewModes.forCard(mode(), c, Speech.has(c.lang), sentence);
        if (m == ReviewModes.SENTENCE && cloze(c) == null) {
            findSentence(c);
            return;
        }
        View front;
        if (m == ReviewModes.FLASH) front = card(c);
        else if (m == ReviewModes.LISTEN) front = listenCard(c);
        else if (m == ReviewModes.SENTENCE) front = sentenceCard(c, cloze(c));
        else front = meaningCard(c);
        content.addView(front, Page.full(ui.dp(8), 0));
        Feel.appear(front);
        if (ReviewModes.typed(m)) {
            ReviewModes.Cloze z = m == ReviewModes.SENTENCE ? cloze(c) : null;
            content.addView(answerRow(c, z == null ? c.word : z.answer, z == null ? null : c.word),
                    Page.full(ui.dp(16), 0));
            if (m == ReviewModes.LISTEN) speak(c);
            return;
        }
        TextView hint = ui.text(14, ui.sub, Ui.REGULAR);
        hint.setText(m == ReviewModes.REVERSE ? R.string.rm_which_word : R.string.review_think);
        hint.setGravity(Gravity.CENTER);
        content.addView(hint, Page.full(ui.dp(16), 0));
        TextView show = ui.pill(getString(R.string.show_answer), true);
        show.setOnClickListener(v -> back(Notebook.GOOD, null, 0));
        content.addView(show, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52)));
        ((LinearLayout.LayoutParams) show.getLayoutParams()).topMargin = ui.dp(20);
    }

    /** A real sentence with the word, from Tatoeba, kept on the card; without one the card is typed instead. */
    private void findSentence(Notebook.Card c) {
        LinearLayout content = page.content;
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.rm_finding_sentence);
        wait.setGravity(Gravity.CENTER);
        content.addView(wait, Page.full(ui.dp(48), 0));
        final String key = c.key();
        Net.run(() -> {
            for (String f : new String[]{Examples.FILTERS[1], Examples.FILTERS[2]}) {
                List<Examples.Candidate> all = Examples.parse(Engine.NET.get(Examples.url(c.word, c.lang, f), Engine.TIMEOUT), c.lang);
                for (Examples.Example e : Examples.select(all, c.lang, null, 6)) {
                    if (ReviewModes.cloze(e.text, c.word, c.lang) == null) continue;
                    String tr = e.translations.get(Lang.FA);
                    if (tr == null) tr = e.translations.get(c.lang == Lang.EN ? Lang.DE : Lang.EN);
                    return new String[]{e.text, tr == null ? "" : tr};
                }
            }
            return null;
        }, (sentence, err) -> {
            if (isDestroyed() || queue.isEmpty() || !queue.get(0).key().equals(key)) return;
            if (sentence == null) noSentence.add(key);
            else if (c.example.isEmpty()) nb.setExample(c, sentence[0], sentence[1]);
            else found.put(key, sentence);      // the learner's own sentence stays on the card
            front();
        });
    }

    /** The meaning, to recall the word from (meaning first, type the word). */
    private LinearLayout meaningCard(Notebook.Card c) {
        page.title.setText(getString(R.string.review_progress, done + 1, total));
        LinearLayout box = frontBox();
        TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
        meta.setText(getString(R.string.rm_word_in, c.lang.label));
        box.addView(meta);
        String[] lines = c.back.split("\n");
        for (int i = 0; i < lines.length && i < 3; i++) {
            TextView t = ui.text(i == 0 ? 24 : 18, i == 0 ? ui.text : ui.sub, i == 0 ? Ui.MEDIUM : Ui.REGULAR);
            t.setText(lines[i]);
            t.setGravity(Gravity.CENTER);
            Ui.bidi(t);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            box.addView(t, Page.full(ui.dp(i == 0 ? 14 : 6), 0));
        }
        return box;
    }

    /** A speaker to hear the word again (listen and type). */
    private LinearLayout listenCard(Notebook.Card c) {
        page.title.setText(getString(R.string.review_progress, done + 1, total));
        LinearLayout box = frontBox();
        TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
        meta.setText(getString(R.string.rm_listen_hint, c.lang.label));
        box.addView(meta);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        LinearLayout play = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.listen));
        play.setOnClickListener(v -> speak(c));
        row.addView(play);
        LinearLayout slow = ui.actionPill(Icons.Kind.PLAY, getString(R.string.slowly));
        slow.setOnClickListener(v -> Speech.speak(this, c.word, c.lang, 0.6f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = ui.dp(10);
        row.addView(slow, sp);
        box.addView(row, Page.full(ui.dp(18), 0));
        return box;
    }

    /** The sentence with a gap, and its translation as the hint. */
    private LinearLayout sentenceCard(Notebook.Card c, ReviewModes.Cloze z) {
        page.title.setText(getString(R.string.review_progress, done + 1, total));
        LinearLayout box = frontBox();
        TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
        meta.setText(getString(R.string.rm_fill_gap, c.lang.label));
        box.addView(meta);
        TextView t = ui.text(21, ui.text, Ui.REGULAR);
        t.setText(z.gapped());
        t.setLineSpacing(0, 1.25f);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(t, Page.full(ui.dp(14), 0));
        String tr = clozeTr(c);
        String hint = tr.isEmpty() ? c.back.split("\n")[0] : tr;
        TextView h = ui.text(15, ui.sub, Ui.REGULAR);
        h.setText(hint);
        Ui.bidi(h);
        h.setGravity(Gravity.CENTER);
        h.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        h.setLineSpacing(0, 1.2f);
        box.addView(h, Page.full(ui.dp(10), 0));
        return box;
    }

    private LinearLayout frontBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(ui.round(ui.surface, 22));
        box.setPadding(ui.dp(20), ui.dp(28), ui.dp(20), ui.dp(24));
        box.setMinimumHeight(ui.dp(200));
        return box;
    }

    /** The field to type the word in, with Check; "I don't know" shows the answer as wrong. */
    private View answerRow(Notebook.Card c, String expected, String base) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.EditText in = new android.widget.EditText(this);
        in.setHint(R.string.rm_type_word);
        in.setHintTextColor(ui.sub);
        in.setTextColor(ui.text);
        ui.textSize(in, 18);
        in.setSingleLine(true);
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        in.setBackground(ui.outline(ui.bg, ui.line, 12));
        in.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        in.setContentDescription(getString(R.string.rm_type_word));
        row.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView check = ui.pill(getString(R.string.check), true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48));
        cp.leftMargin = ui.dp(10);
        row.addView(check, cp);
        col.addView(row, Page.full());
        TextView skip = ui.text(14, ui.accent, Ui.MEDIUM);
        skip.setText(R.string.rm_dont_know);
        skip.setPadding(ui.dp(4), ui.dp(14), ui.dp(4), ui.dp(8));
        skip.setGravity(Gravity.CENTER);
        col.addView(skip, Page.full());
        boolean[] went = {false};
        Runnable run = () -> {
            if (went[0]) return;
            String typed = in.getText().toString();
            if (Text.clean(typed).isEmpty()) {
                in.requestFocus();
                Feel.wrong(in);
                return;
            }
            went[0] = true;
            hideKeyboard(in);
            Dictation.Result r = ReviewModes.check(expected, base, typed, c.lang, Lexicon.nouns());
            boolean ok = r.grade == Dictation.Grade.RIGHT;
            if (ok) Feel.right(col);
            else Feel.wrong(col);
            CharSequence msg = ok ? getString(R.string.correct)
                    : r.grade == Dictation.Grade.ALMOST ? getString(R.string.almost, note(r.note))
                    : getString(R.string.rm_you_typed, typed.trim());
            int color = ok ? green() : r.grade == Dictation.Grade.ALMOST ? ui.accent : ui.danger;
            back(ReviewModes.suggested(r.grade), msg, color);
        };
        check.setOnClickListener(v -> run.run());
        in.setOnEditorActionListener((v, id, ev) -> {
            run.run();
            return true;
        });
        skip.setOnClickListener(v -> {
            if (went[0]) return;
            went[0] = true;
            hideKeyboard(in);
            back(Notebook.AGAIN, getString(R.string.rm_now_you_know), ui.sub);
        });
        in.requestFocus();
        in.postDelayed(() -> {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null && !isDestroyed()) im.showSoftInput(in, 0);
        }, 200);
        return col;
    }

    private void hideKeyboard(View v) {
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private int green() {
        return ui.dark ? 0xFF4ADE80 : 0xFF16A34A;
    }

    private String note(String n) {
        switch (n) {
            case Dictation.NOTE_CAPITAL: return getString(R.string.note_capital);
            case Dictation.NOTE_UMLAUT: return getString(R.string.note_umlaut);
            case Dictation.NOTE_TYPO: return getString(R.string.note_typo);
            case "article": return getString(R.string.note_article);
            case ReviewModes.NOTE_FORM: return getString(R.string.rm_note_form);
            default:
                if (n.startsWith(ReviewModes.NOTE_ARTICLE)) return getString(R.string.rm_note_article, n.substring(ReviewModes.NOTE_ARTICLE.length()));
                return n;
        }
    }

    /**
     * The whole card: the word (with its article and voice), its meaning and the sentence it was asked in.
     * {@code suggested}: the answer button shown as the main one (what a typed answer earned);
     * {@code result}: how the typed answer was judged, above the card (null for flashcards).
     */
    private void back(int suggested, CharSequence result, int resultColor) {
        Notebook.Card c = queue.get(0);
        LinearLayout content = page.content;
        content.removeAllViews();
        if (result != null) {
            TextView r = ui.text(16, resultColor, Ui.MEDIUM);
            r.setText(result);
            r.setGravity(Gravity.CENTER);
            Ui.bidi(r);
            r.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            content.addView(r, Page.full(ui.dp(8), ui.dp(4)));
        }
        LinearLayout box = card(c);
        View sep = new View(this);
        sep.setBackgroundColor(ui.line);
        box.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(1)));
        ((LinearLayout.LayoutParams) sep.getLayoutParams()).topMargin = ui.dp(16);
        for (String line : c.back.split("\n")) {
            TextView t = ui.text(18, ui.text, Ui.REGULAR);
            t.setText(line);
            t.setGravity(Gravity.CENTER);
            Ui.bidi(t);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            box.addView(t, Page.full(ui.dp(12), 0));
        }
        ReviewModes.Cloze z = cloze(c);
        if (z != null || !c.example.isEmpty()) {
            // the sentence, the word in it in bold (the card's own sentence also when the word is not found in it)
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(z == null ? c.example : z.before);
            if (z != null) {
                int at = sb.length();
                sb.append(z.answer);
                sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), at, sb.length(), 0);
                sb.append(z.after);
            }
            TextView ex = ui.text(15, ui.sub, Ui.REGULAR);
            ex.setText(sb);
            ex.setLineSpacing(0, 1.2f);
            ex.setGravity(Gravity.CENTER);
            ex.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            box.addView(ex, Page.full(ui.dp(16), 0));
            String sTr = z == null ? c.exampleTr : clozeTr(c);
            if (!sTr.isEmpty()) {
                TextView tr = ui.text(14, ui.sub, Ui.REGULAR);
                tr.setText(sTr);
                Ui.bidi(tr);
                tr.setGravity(Gravity.CENTER);
                tr.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                box.addView(tr, Page.full(ui.dp(4), 0));
            }
        }
        content.addView(box, Page.full(ui.dp(8), 0));
        flip(box);
        if (Speech.has(c.lang)) speak(c);       // said by itself only when there is a voice

        TextView q = ui.text(14, ui.sub, Ui.REGULAR);
        q.setText(R.string.review_how);
        q.setGravity(Gravity.CENTER);
        content.addView(q, Page.full(ui.dp(18), ui.dp(8)));
        String[] when = Notebook.preview(c, System.currentTimeMillis());
        int[] names = {R.string.again, R.string.good, R.string.easy};
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < 3; i++) {
            final int answer = i;
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setMinimumHeight(ui.dp(64));
            boolean main = i == suggested;
            b.setBackground(ui.ripple(main ? ui.round(ui.accent, 18) : ui.outline(ui.surface, ui.line, 18), 18));
            TextView n = ui.text(16, main ? ui.onAccent : i == 0 ? ui.danger : ui.text, Ui.MEDIUM);
            n.setText(names[i]);
            n.setGravity(Gravity.CENTER);
            b.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView w = ui.text(12, main ? ui.onAccent : ui.sub, Ui.REGULAR);
            w.setText(when[i]);
            w.setGravity(Gravity.CENTER);
            b.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            b.setContentDescription(getString(names[i]) + ", " + when[i]);
            b.setClickable(true);
            b.setFocusable(true);
            b.setOnClickListener(v -> {
                if (answer == Notebook.AGAIN) Feel.wrong(v);
                else Feel.tick(v);
                answer(answer);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = ui.dp(10);
            row.addView(b, lp);
        }
        content.addView(row, Page.full());
        answerRow = row;
    }

    /** The row of answer buttons of the card on the screen. */
    private View answerRow;
    /** Hard words already helped with in this session (the line comes once per word). */
    private final java.util.Set<String> helped = new java.util.HashSet<>();

    /**
     * A hard word ({@link Notebook#hard}) answered "Again": instead of going on at once, a line under the answer
     * offers the word's own page (examples, picture, word family): seeing it in sentences helps more than one more
     * card. Its schedule is not changed.
     */
    private void hardHelp(Notebook.Card c) {
        if (answerRow != null) page.content.removeView(answerRow);
        TextView help = ui.text(15, ui.accent, Ui.MEDIUM);
        help.setText(R.string.review_hard_help);
        help.setGravity(Gravity.CENTER);
        help.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        help.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 18), 18));
        help.setOnClickListener(Ui.once(v -> startActivity(MainActivity.internal(this)
                .putExtra(MainActivity.EXTRA_TEXT, c.word).putExtra(MainActivity.EXTRA_LANG, c.lang.code))));
        // no CLEAR_TOP: a Translate screen under this one would close the review; Back comes back to it
        page.content.addView(help, Page.full(ui.dp(4), ui.dp(10)));
        TextView next = ui.text(16, ui.onAccent, Ui.MEDIUM);
        next.setText(R.string.next);
        next.setGravity(Gravity.CENTER);
        next.setMinHeight(ui.dp(56));
        next.setBackground(ui.ripple(ui.round(ui.accent, 18), 18));
        next.setOnClickListener(Ui.once(v -> goOn()));
        page.content.addView(next, Page.full());
        answerRow = null;
    }

    private void goOn() {
        if (queue.isEmpty()) empty();
        else front();
    }

    /** The card turns over to its back. */
    private void flip(View card) {
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        card.setCameraDistance(card.getResources().getDisplayMetrics().density * 8000);
        card.setRotationY(-90);
        card.setAlpha(0.4f);
        card.animate().rotationY(0).alpha(1f).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    /** The due time of each card as this screen last left it: a change means the card was answered elsewhere. */
    private final java.util.Map<String, Long> dueHere = new java.util.HashMap<>();

    private void answer(int a) {
        Notebook.Card c = queue.remove(0);
        Long was = dueHere.get(c.key());
        // already answered on the Word card widget meanwhile: not graded a second time
        if (was == null || was == c.due) nb.answer(c, a, System.currentTimeMillis());
        dueHere.put(c.key(), c.due);
        if (a == Notebook.AGAIN) queue.add(c);         // once more in this session
        else done++;
        if (a == Notebook.AGAIN && Notebook.hard(c) && helped.add(c.key())) {
            hardHelp(c);
            return;
        }
        goOn();
    }
}
