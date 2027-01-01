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
    /** True: the cards of My class ({@link ClassWords}), not the saved words; with {@link #EXTRA_FOLDER}. */
    static final String EXTRA_CLASS = "class";
    /** Cards in one session at most. */
    static final int SESSION = 20;

    private Ui ui;
    private Notebook nb;
    private Page page;
    private final List<Notebook.Card> queue = new ArrayList<>();
    private int done, total;
    /** Card fronts shown in this session (the options line goes above the first one only). */
    private int fronts;
    /** The front on the screen was counted in {@link #fronts} (not while a sentence is still looked for). */
    private boolean frontCounted;
    /** A card's front is on the screen (a new way to review asks it anew); false on its back, the end, a drill. */
    private boolean onFront;
    /** Nothing on this card to count as right: "I don't know" (no word was given). */
    private boolean nothingToCount;
    /** When Show answer or the grades were put in the footer (uptime): a tap sooner is a double tap's second. */
    private long footerAt;

    /** A tap within 300 ms of the footer's change: the second tap of a double tap on the button before. */
    private boolean tooSoon() {
        return android.os.SystemClock.uptimeMillis() - footerAt < 300;
    }
    /** The way the card on the screen is asked ({@link ReviewModes}: also PLURAL and SPEAK in Mixed). */
    private int curMode;
    /** The words answered "Again" this session, in order, for the summary at its end (key → card). */
    private final java.util.LinkedHashMap<String, Notebook.Card> missed = new java.util.LinkedHashMap<>();
    /** The short typing round of the missed words (not graded), or null; where it is, and how many were right. */
    private List<Notebook.Card> drill;
    private int drillAt, drillRight;
    /** The speech recogniser's answer comes to this request. */
    private static final int SPEECH = 71;
    /** Whether the phone has a speech recogniser (asked once). */
    private Boolean canHear;
    /** Where "Heard … try again" is shown on the card being said. */
    private TextView heardLine;
    /** Whether the course (My mistakes) has been read; until then mistakes wait in {@link #courseWaiting}. */
    private boolean courseReady;
    private final List<Runnable> courseWaiting = new ArrayList<>();

    /** Answers and saved words change what the Word card widget shows. */
    @Override protected void onPause() {
        super.onPause();
        WidgetProvider.updateAll(this);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Net.start(this);                                 // the disk caches for pictures and meanings
        ui = Ui.of(this);
        ui.applyWindow(this);
        nb = ofClass() ? Store.classWords(this) : Store.notebook(this);
        page = new Page(this, ui, getString(R.string.review));
        android.widget.ImageButton opts = ui.iconButton(Icons.Kind.SETTINGS, ui.text, getString(R.string.review_options));
        opts.setOnClickListener(Ui.once(v -> options()));
        undoButton = ui.iconButton(Icons.Kind.UNDO, ui.text, getString(R.string.review_undo));
        undoButton.setTooltipText(getString(R.string.review_undo));
        undoButton.setVisibility(View.GONE);
        undoButton.setOnClickListener(v -> undo());
        page.action(undoButton);
        page.action(opts);
        Speech.warmUp(this);        // the app-wide voice (one engine, so voices of two screens do not overlap)
        // opened by the reminder's "Review now": its notification has done its work
        if (saved == null && getIntent().getBooleanExtra(Reminder.EXTRA_FROM_REMINDER, false)) Reminder.cancel(this);
        // the course, read away from the screen's thread (a fresh process from the widget or the reminder has
        // not read course.json yet): a mistake made meanwhile is noted once it is read. No view is touched, so
        // this also runs when the screen has closed meanwhile: a mistake made is not lost.
        android.content.Context app = getApplicationContext();
        new Thread(() -> {
            Store.course(app);
            runOnUiThread(() -> {
                courseReady = true;
                for (Runnable r : courseWaiting) r.run();
                courseWaiting.clear();
            });
        }, "course").start();
        // the word lists decide which recent words are real words: loaded first (at once when already loaded);
        // meanwhile a word that something is coming, not a blank page (start() clears it)
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        wait.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.content.addView(wait);
        waiting = saved == null ? null : saved.getBundle("session");
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            // "Listen and write it" waits for the voice, at most three seconds: whether there is one is not known yet
            if (mode() == ReviewModes.LISTEN && Speech.starting()) {
                Speech.whenReady(this, begin);
                page.content.postDelayed(begin, SENTENCE_WAIT);
            } else begin.run();
        }));
    }

    /** The session begins (or goes on), once. */
    private final Runnable begin = new Runnable() {
        private boolean begun;

        @Override public void run() {
            if (begun || isDestroyed()) return;
            begun = true;
            Bundle was = waiting;
            waiting = null;
            if (was == null || !resume(was)) start(getIntent().getBooleanExtra(EXTRA_ANYWAY, false));
        }
    };

    /** Asked for again from outside (a widget, the reminder): a review begun goes on; after its end the words due now begin. */
    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        TabBar.tabNow(this, false, intent, false);      // above a test now: its "Open Translate" stays above it too
        if (waiting != null || shown == 0 || !queue.isEmpty() || drill != null) return;
        setIntent(intent);
        start(false);
    }

    @Override protected void onDestroy() {
        Speech.stop();
        Speech.cancel(begin);
        Sheet.closeAll(this);       // the options sheet: no window left behind
        super.onDestroy();
    }

    /** Opened from Practice (not from a folder of Saved words): the words to review can be chosen. */
    private boolean fromHome() {
        return getIntent().getStringExtra(EXTRA_FOLDER) == null;
    }

    /** Opened from My class: its cards are reviewed. */
    private boolean ofClass() {
        return getIntent().getBooleanExtra(EXTRA_CLASS, false) && !fromHome();
    }

    /** The chosen scope ("" all, "lang:de", "folder:Class"), from Practice only. */
    private String scope() {
        return fromHome() ? savedScope(new Store(this), nb) : "";
    }

    /** The scope last chosen on this screen ("" all, "lang:de", "folder:Class"); a folder deleted since: all words. */
    static String savedScope(Store store, Notebook nb) {
        String sc = store.reviewScope();
        if (sc.startsWith("folder:") && !nb.folders().contains(sc.substring(7))) return "";
        return sc;
    }

    /** The folder of a scope ({@link #savedScope}), null for none (all words). */
    static String scopeFolder(String sc) {
        return sc.startsWith("folder:") ? sc.substring(7) : null;
    }

    /** The language of a scope ({@link #savedScope}), null for all languages. */
    static Lang scopeLang(String sc) {
        return sc.startsWith("lang:") ? Lang.of(sc.substring(5)) : null;
    }

    /**
     * The saved words due now in a review opened from Practice, as this screen counts them: of the chosen scope,
     * with the recent words ({@code recent}, already {@link Notebook#reviewable}) unless the scope is a folder.
     */
    static int dueFromHome(Store store, Notebook nb, List<Lookup> recent, long now) {
        String sc = savedScope(store, nb);
        return nb.due(scopeFolder(sc), scopeLang(sc), recentFor(sc, recent), now, Integer.MAX_VALUE).size();
    }

    /** The recent words a review of the scope {@code sc} takes: none for one folder (only its saved words). */
    static List<Lookup> recentFor(String sc, List<Lookup> recent) {
        return sc.startsWith("folder:") ? null : recent;
    }

    /**
     * "Next: 5 later today, 12 tomorrow." for a review with nothing due now: {@code f} is a
     * {@link Notebook#forecast} of 7 days ([0]: the rest of today).
     */
    static String nextText(android.content.Context c, int[] f) {
        int[] n = Notebook.nextUp(f);
        if (n[1] < 0) return c.getString(R.string.review_next_none);
        if (n[1] == 0) return f.length > 1 && f[1] > 0 ? c.getString(R.string.review_next_both, f[0], f[1])
                : c.getString(R.string.review_next_today, f[0]);
        return n[1] == 1 ? c.getString(R.string.review_next_tomorrow, n[0]) : c.getString(R.string.review_next_days, n[0], n[1]);
    }

    private boolean hardOnly() {
        return !fromHome() && getIntent().getBooleanExtra(EXTRA_HARD, false);
    }

    private String folder() {
        String sc = scope();
        if (sc.startsWith("folder:")) return scopeFolder(sc);
        String f = getIntent().getStringExtra(EXTRA_FOLDER);
        return ALL_SAVED.equals(f) ? null : f;
    }

    private Lang lang() {
        return scopeLang(scope());
    }

    private List<Lookup> recent() {
        // one folder: only its saved words
        return fromHome() && !scope().startsWith("folder:") && new Store(this).recentInReview()
                ? Notebook.reviewable(Store.history(this).items(), Lexicon.resolver()::isWord) : null;
    }

    private List<Lookup> allRecent() {
        return fromHome() && new Store(this).recentInReview()
                ? Notebook.reviewable(Store.history(this).items(), Lexicon.resolver()::isWord) : null;
    }

    /**
     * Which words to review, above the card: All, German, English and each folder, with the words due in each
     * (as Anki's decks). Shown from Practice when there is a choice; the choice is kept for next time.
     */
    private View scopeRow() {
        List<String[]> opts = scopeOptions();
        if (opts == null) return null;
        String cur = scope();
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
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            row.addView(chip, lp);
        }
        hs.addView(row);
        return hs;
    }

    /**
     * The scopes to choose from, each {scope, label with its due words}: All, German, English and each folder
     * (one with no word due only when it is the chosen one); null when there is nothing to choose.
     */
    private List<String[]> scopeOptions() {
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
        return opts;
    }

    /** A session kept that waits for the word lists. */
    private Bundle waiting;

    /** The session goes on after a change of dark mode or font size, or when Android had closed the app. */
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (waiting != null) out.putBundle("session", waiting);     // closed again before it went on
        if (waiting != null || total == 0) return;                  // (nothing begun)
        Bundle b = new Bundle();
        ArrayList<String> keys = new ArrayList<>();
        long[] due = new long[queue.size()];
        for (int i = 0; i < queue.size(); i++) {
            Notebook.Card c = queue.get(i);
            keys.add(c.key());
            Long d = dueHere.get(c.key());
            due[i] = d == null ? c.due : d;
        }
        b.putStringArrayList("queue", keys);
        b.putLongArray("due", due);
        b.putStringArrayList("missed", new ArrayList<>(missed.keySet()));
        b.putStringArrayList("extra", new ArrayList<>(extra));
        b.putInt("done", done);
        b.putInt("total", total);
        if (judged != SELF && !onFront && !queue.isEmpty()) b.putInt("judged", judged);     // answered, its result on screen
        b.putInt("fronts", frontCounted && onFront ? fronts - 1 : fronts);       // the card shown is asked anew
        b.putLong("at", System.currentTimeMillis());
        out.putBundle("session", b);
    }

    /** Goes on with a session kept by {@link #onSaveInstanceState}; false when it is too old or its words are gone. */
    private boolean resume(Bundle b) {
        ArrayList<String> keys = b.getStringArrayList("queue"), miss = b.getStringArrayList("missed"), ex = b.getStringArrayList("extra");
        long[] due = b.getLongArray("due");
        long now = System.currentTimeMillis();
        if (keys == null || due == null || due.length != keys.size() || miss == null || ex == null
                || Math.abs(now - b.getLong("at")) > 6 * 3600_000L) return false;
        // the cards as they are now (a recent word not reviewed yet has none in the notebook: from Recent)
        java.util.Map<String, Notebook.Card> cards = new java.util.HashMap<>();
        for (Notebook.Card c : nb.due(null, null, allRecent(), Long.MAX_VALUE, Integer.MAX_VALUE)) cards.put(c.key(), c);
        queue.clear();
        missed.clear();
        extra.clear();
        for (int i = 0; i < keys.size(); i++) {
            Notebook.Card c = cards.get(keys.get(i));
            if (c == null) continue;                    // removed meanwhile
            queue.add(c);
            dueHere.put(c.key(), due[i]);
        }
        for (String k : miss) if (cards.get(k) != null) missed.put(k, cards.get(k));
        extra.addAll(ex);
        done = b.getInt("done");
        total = b.getInt("total");
        fronts = Math.max(0, b.getInt("fronts"));
        if (queue.isEmpty() && done == 0) return false;
        int given = b.getInt("judged", SELF);
        // an answer the app had judged counts (its mistake did at once): the word is not asked again
        if (given != SELF && !queue.isEmpty() && queue.get(0).key().equals(keys.get(0))) {
            page.content.removeAllViews();              // "Loading…", which a hard word's help would leave above it
            answer(given);
        } else goOn();
        return true;
    }

    /** Fills the queue with the cards due now; {@code anyway}: the oldest cards even if not due. */
    private void start(boolean anyway) {
        queue.clear();
        done = 0;
        fronts = 0;
        missed.clear();
        drill = null;
        noUndo();
        takeBack = new ArrayList<>();
        extra.clear();
        long now = System.currentTimeMillis();
        queue.addAll(hardOnly() ? nb.hardDue(folder(), anyway ? Long.MAX_VALUE : now, SESSION)
                : nb.due(folder(), lang(), recent(), anyway ? Long.MAX_VALUE : now, SESSION));
        for (Notebook.Card c : queue) {
            dueHere.put(c.key(), c.due);
            if (c.due > now) extra.add(c.key());
        }
        if (anyway) Collections.shuffle(queue);
        total = queue.size();
        if (queue.isEmpty()) empty();
        else front();
    }

    /**
     * The end of a session, or nothing due when the screen opened. Words still due: "Continue · 30 more due" first,
     * "Stop for now" second. None due: "All caught up" with when the next ones come, "Done" first, and "Extra
     * practice" (words not due yet) second. No words at all: how words come here.
     */
    private void empty() {
        onFront = false;
        page.clearFooter();
        shown++;
        LinearLayout c = page.content;
        c.removeAllViews();
        page.title.setText(R.string.review);
        long now = System.currentTimeMillis();
        boolean finished = done > 0;
        View scopes = scopeRow();
        if (scopes != null) c.addView(scopes, Page.full(0, ui.dp(4)));
        int more = hardOnly() ? nb.hardDue(folder(), now, Integer.MAX_VALUE).size()
                : nb.due(folder(), lang(), recent(), now, Integer.MAX_VALUE).size();
        boolean any = more > 0 || (hardOnly() ? !nb.hardDue(folder(), Long.MAX_VALUE, 1).isEmpty()
                : !nb.due(folder(), lang(), recent(), Long.MAX_VALUE, 1).isEmpty());
        TextView t = ui.text(22, ui.text, Ui.MEDIUM);
        // (opened with nothing due, a word came due meanwhile, as after the grammar questions: it says so)
        t.setText(finished ? getResources().getQuantityString(R.plurals.reviewed_n, done, done)
                : more > 0 ? getResources().getQuantityString(R.plurals.hub_due_words, more, more)
                : getString(any ? R.string.hub_caught_up : R.string.review_nothing));
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(40), ui.dp(16), 0);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        c.addView(t, Page.full());
        if (finished && total > 0) {
            int first = Math.max(0, total - missed.size());
            line(c, getString(R.string.review_first_try, first, total), ui.text, ui.dp(10));
        }
        if (more == 0 && any) {
            if (finished) line(c, getString(R.string.hub_caught_up), ui.accent, ui.dp(16));
            // when the next words come (the hard words: whenever they are due, no forecast of their own)
            if (!hardOnly()) line(c, nextText(this, nb.forecast(folder(), lang(), recent(), now, 7)), ui.sub, ui.dp(finished ? 4 : 10));
        }
        int learned = nb.learned();
        if (learned > 0) line(c, getResources().getQuantityString(R.plurals.learned_n, learned, learned), ui.sub, ui.dp(10));
        if (finished && !missed.isEmpty()) c.addView(recap(), Page.full(ui.dp(20), 0));
        View grammar = grammarCard();
        if (grammar != null) c.addView(grammar, Page.full(ui.dp(24), 0));
        if (!any) {
            TextView hint = ui.text(14, ui.sub, Ui.REGULAR);
            hint.setText(new Store(this).recentInReview() ? R.string.review_empty_hint : R.string.hub_review_none);
            hint.setGravity(Gravity.CENTER);
            hint.setLineSpacing(0, 1.25f);
            hint.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), 0);
            c.addView(hint, Page.full());
        }
        // the way on: the first button is the one to take
        if (more > 0) {
            button(c, getString(R.string.review_continue_n, more), true, v -> start(false));
            button(c, getString(R.string.review_stop), false, v -> finish());
        } else {
            // nothing to review at all: words are looked up and saved in Translate
            if (!any && !finished) button(c, getString(R.string.drill_none_open), true, v -> {
                TabBar.open(this, TabBar.TRANSLATE);
                finish();
            });
            button(c, getString(R.string.done), any || finished, v -> finish());
            if (any) {
                TextView extra = button(c, getString(R.string.review_extra), false, v -> start(true));
                extra.setContentDescription(getString(R.string.review_extra_desc));
            }
        }
        undoLine(c);
        if (shown > 1) ScreenReader.focus(t);
    }

    /** A centred line of the summary. */
    private void line(LinearLayout c, String text, int color, int top) {
        TextView h = ui.text(15, color, Ui.REGULAR);
        h.setText(text);
        h.setGravity(Gravity.CENTER);
        h.setPadding(ui.dp(16), top, ui.dp(16), 0);
        c.addView(h, Page.full());
    }

    /** A full-width button at the end of the summary: filled for the way on, outlined for the other one. */
    private TextView button(LinearLayout c, String text, boolean main, View.OnClickListener click) {
        TextView b = ui.pill(text, main);
        b.setOnClickListener(Ui.once(click));
        b.setMinHeight(ui.dp(main ? 52 : 48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(main ? 24 : 10);
        c.addView(b, lp);
        return b;
    }

    /** Back from today's grammar review: the summary without its card. */
    @Override protected void onRestart() {
        super.onRestart();
        if (queue.isEmpty() && drill == null && page != null && Lexicon.grammar() != null) empty();
    }

    /**
     * "Grammar: 3 questions" when grammar lessons are due for review and today's grammar review is not done
     * yet (in a review opened from Practice or of all saved words, not of one folder of Saved words). Null otherwise.
     */
    private View grammarCard() {
        if (ofClass()) return null;
        if (getIntent().getStringExtra(EXTRA_FOLDER) != null && !ALL_SAVED.equals(getIntent().getStringExtra(EXTRA_FOLDER))
                || hardOnly()) return null;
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
        b.addView(go, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        b.setOnClickListener(Ui.once(v -> startActivity(new android.content.Intent(this, GrammarReviewActivity.class))));
        return b;
    }

    private LinearLayout card(Notebook.Card c, boolean front) {
        showProgress();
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
        word.setText(Ui.in(c.lang, c.word));
        word.setTag("question");
        word.setGravity(Gravity.CENTER);
        Ui.bidi(word);
        word.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(word, Page.full(ui.dp(14), 0));
        Nouns n = Lexicon.nouns();
        // the front of a flashcard keeps the article to itself: it is chosen (der, die or das) before the back
        if (!front && c.lang == Lang.DE && n != null && !c.word.isEmpty() && Character.isUpperCase(c.word.charAt(0))) {
            Nouns.Info info = n.lookup(c.word);
            if (info != null && info.genders.size() == 1) {
                String a = Nouns.article(info.genders.get(0));
                if (info.noun.equals(c.word)) word.setText(Ui.in(c.lang, colored(a, c.word)));      // once, with its article
                else {                                 // a form: its noun under it
                    TextView art = ui.text(16, ui.sub, Ui.MEDIUM);
                    art.setText(Ui.in(c.lang, colored(a, info.noun)));
                    art.setGravity(Gravity.CENTER);
                    box.addView(art, Page.full(ui.dp(4), 0));
                }
                String pl = curMode == ReviewModes.PLURAL ? ReviewModes.pluralOf(c.word, n) : null;
                if (pl != null) {
                    TextView plural = ui.text(15, ui.sub, Ui.REGULAR);
                    plural.setText(new android.text.SpannableStringBuilder(getString(R.string.plural)).append(": die ").append(pl));
                    plural.setGravity(Gravity.CENTER);
                    box.addView(plural, Page.full(ui.dp(2), 0));
                }
            }
        }
        if (Speech.canSpeak(c.lang)) {
            ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.accent, getString(R.string.speak_lang, c.lang.label));
            say.setOnClickListener(v -> speak(c));
            box.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        }
        return box;
    }

    /** "der Tisch" with the article in its colour (der blue, die red, das green, as everywhere in the app). */
    private CharSequence colored(String article, String noun) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(article);
        b.setSpan(new android.text.style.ForegroundColorSpan(MainActivity.articleColor(article, ui.dark)), 0, b.length(), 0);
        b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, b.length(), 0);
        return b.append(' ').append(noun);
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

    /** The ways to review, by direction, in {@link ReviewModes} order, and what each asks. */
    private static final int[] MODE_NAMES = {R.string.rm_flash, R.string.rm_reverse, R.string.rm_type, R.string.rm_listen,
            R.string.rm_sentence, R.string.rm_mixed};
    private static final int[] MODE_NOTES = {R.string.rm_flash_note, R.string.rm_reverse_note, R.string.rm_type_note,
            R.string.rm_listen_note, R.string.rm_sentence_note, R.string.rm_mixed_note};

    /**
     * Review options (the top bar's button, and the line above a session's first card): which words and the way
     * to review, in a sheet, so the card itself has only the question. Both are kept for next time.
     */
    private void options() {
        Sheet sheet = new Sheet(this, ui, getString(R.string.review_options), null);
        List<String[]> scopes = scopeOptions();
        if (scopes != null) {
            sheet.body.addView(sectionHead(R.string.review_options_words), Page.full(ui.dp(4), ui.dp(4)));
            String cur = scope();
            for (String[] o : scopes) {
                sheet.body.addView(optionRow(o[1], null, o[0].equals(cur), () -> {
                    sheet.dismiss();
                    if (o[0].equals(scope())) return;
                    new Store(this).setReviewScope(o[0]);
                    start(false);
                }), Page.full(ui.dp(4), 0));
            }
        }
        sheet.body.addView(sectionHead(R.string.review_options_way), Page.full(ui.dp(scopes != null ? 18 : 4), ui.dp(4)));
        int cur = mode();
        for (int k = 0; k < ReviewModes.COUNT; k++) {
            final int i = k == 0 ? ReviewModes.MIXED : k - 1, m = i;           // the recommended way first
            sheet.body.addView(optionRow(getString(MODE_NAMES[i]), getString(MODE_NOTES[i]), m == cur, () -> {
                sheet.dismiss();
                if (m == mode()) return;
                new Store(this).setReviewMode(m);
                if (onFront && !queue.isEmpty()) {
                    if (frontCounted) fronts--;         // the same card asked anew, with its line if it had one
                    front();
                }
            }), Page.full(ui.dp(4), 0));
        }
        sheet.show();
    }

    private TextView sectionHead(int text) {
        TextView t = ui.line(13, ui.accent, Ui.MEDIUM);
        t.setText(text);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return t;
    }

    /** A choice in the options sheet: its name, a note under it, marked when it is the chosen one. */
    private View optionRow(String name, String note, boolean on, Runnable pick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(56));
        row.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
        row.setBackground(ui.ripple(on ? ui.round(ui.accentSoft, 16) : ui.outline(ui.surface, ui.line, 16), 16));
        TextView n = ui.text(16, on ? ui.accent : ui.text, Ui.MEDIUM);
        n.setText(name);
        Ui.bidi(n);
        row.addView(n);
        if (note != null) {
            TextView t = ui.text(13, ui.sub, Ui.REGULAR);
            t.setText(note);
            row.addView(t, Page.full(ui.dp(2), 0));
        }
        row.setContentDescription(getString(on ? R.string.review_scope_on : R.string.review_scope, name)
                + (note != null ? ". " + note : ""));
        row.setSelected(on);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            Feel.tick(v);
            pick.run();
        });
        return row;
    }

    /**
     * Above a session's first card: the words and the way chosen ("German · Mixed · Change"), which opens the
     * options.
     */
    private View optionsLine() {
        String words;
        if (!fromHome()) {                      // one folder of Saved words ("" without one), or all of them
            String f = folder();
            String in = f == null ? null : f.isEmpty() ? getString(R.string.no_folder) : f;
            words = hardOnly() ? (in == null ? getString(R.string.review_hard_words) : getString(R.string.review_hard_in, in))
                    : in == null ? ofClass() ? ClassBook.BOOK : getString(R.string.review_all_words) : in;
        } else {
            String sc = scope();
            words = sc.isEmpty() ? getString(R.string.review_all_words)
                    : sc.startsWith("lang:") ? scopeLang(sc).label : sc.substring(7);
        }
        TextView t = ui.line(14, ui.accent, Ui.MEDIUM);
        t.setText(getString(R.string.review_options_line, words, getString(mode() == ReviewModes.MIXED ? R.string.rm_mixed_short : MODE_NAMES[mode()])));
        Ui.bidi(t);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(ui.dp(48));
        t.setBackground(ui.ripple(null, 12));
        t.setOnClickListener(Ui.once(v -> options()));
        return t;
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
        frontCard();
        undoLine(page.content);
        if (shown > 1) ScreenReader.focus(page.content.findViewWithTag("question"));     // (the first page says its own name)
    }

    /**
     * The same as the top bar's Undo, in words and next to where the wrong button was tapped: "Undo: Tisch – Again".
     * Without the word when that very word is asked again now.
     */
    private void undoLine(LinearLayout content) {
        if (last == null) return;
        String grade = getString(last.answer == Notebook.AGAIN ? R.string.again : last.answer == Notebook.EASY ? R.string.easy : R.string.good);
        TextView t = ui.text(14, ui.accent, Ui.MEDIUM);
        t.setText(!queue.isEmpty() && queue.get(0) == last.card ? getString(R.string.review_undo_grade, grade)
                : getString(R.string.review_undo_line, last.card.word, grade));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(48));
        t.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        t.setBackground(ui.ripple(null, 12));
        t.setOnClickListener(Ui.once(v -> undo()));
        content.addView(t, Page.full(ui.dp(12), 0));
        undoText = t;
    }

    private void frontCard() {
        onFront = true;
        judged = SELF;
        nothingToCount = false;
        frontCounted = false;
        page.clearFooter();
        shown++;
        heardLine = null;
        Notebook.Card c = queue.get(0);
        LinearLayout content = page.content;
        content.removeAllViews();
        boolean sentence = !ReviewModes.sentence(c.word)
                && (cloze(c) != null || (ReviewModes.gapWord(c.word, c.lang) && !noSentence.contains(c.key()) && online() && c.lang != Lang.FA));
        Nouns nouns = Lexicon.nouns();
        String plural = c.lang == Lang.DE ? ReviewModes.pluralOf(c.word, nouns) : null;
        int m = ReviewModes.forCard(mode(), c, Speech.has(c.lang), sentence, plural != null,
                c.lang != Lang.FA && !quiet && canHear());
        curMode = m;
        afterArticle = 0;
        if (m == ReviewModes.SENTENCE && cloze(c) == null) {
            findSentence(c);
            return;
        }
        // the words and the way chosen, before the first card of a session (once: not again after an Again)
        frontCounted = true;
        if (fronts++ == 0) content.addView(optionsLine(), Page.full(0, 0));
        if (mode() == ReviewModes.LISTEN && m != ReviewModes.LISTEN && !Speech.has(c.lang) && !Speech.starting()) {
            TextView silent = ui.text(14, ui.sub, Ui.REGULAR);
            silent.setText(getString(R.string.rv_listen_no_voice, c.lang.label));
            silent.setLineSpacing(0, 1.2f);
            content.addView(silent, Page.full(ui.dp(4), 0));
        }
        View front;
        if (m == ReviewModes.FLASH) front = card(c, true);
        else if (m == ReviewModes.LISTEN) front = listenCard(c);
        else if (m == ReviewModes.SENTENCE) front = sentenceCard(c, cloze(c));
        else if (m == ReviewModes.PLURAL) front = pluralCard(c, nouns);
        else front = meaningCard(c);
        content.addView(front, Page.full(ui.dp(8), 0));
        Feel.appear(front);
        if (m == ReviewModes.SPEAK) {
            sayRow(c, content);
            return;
        }
        if (ReviewModes.typed(m)) {
            ReviewModes.Cloze z = m == ReviewModes.SENTENCE ? cloze(c) : null;
            String expected = m == ReviewModes.PLURAL ? plural : z == null ? c.word : z.answer;
            content.addView(answerRow(c, expected, z == null ? null : c.word, m), Page.full(ui.dp(16), 0));
            if (m == ReviewModes.LISTEN && !Feel.screenReader(this)) speak(c);      // (its Listen button has the focus then)
            return;
        }
        // a German noun's flashcard: der, die or das first, then the back
        String article = m == ReviewModes.FLASH && c.lang == Lang.DE ? ReviewModes.articleOf(c.word, nouns) : null;
        if (article != null) {
            articleChips(c, article, content);
            return;
        }
        TextView hint = ui.text(14, ui.sub, Ui.REGULAR);
        hint.setText(m == ReviewModes.REVERSE ? R.string.rm_which_word : R.string.review_think);
        hint.setGravity(Gravity.CENTER);
        content.addView(hint, Page.full(ui.dp(16), 0));
        TextView show = ui.pill(getString(R.string.show_answer), true);
        // the grades take this button's place: a double tap here (or on Continue before it) turns or grades nothing
        show.setOnClickListener(v -> {
            if (!tooSoon()) back(SELF, null, 0);    // graded by the learner: none suggested
        });
        show.setMinHeight(ui.dp(52));
        page.footer().addView(show, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        footerAt = android.os.SystemClock.uptimeMillis();
    }

    // ------------------------------------------------------------------ der, die, das

    /** The article of the card shown was chosen: 1 right, -1 wrong; 0 when it was not asked. */
    private int afterArticle;

    /**
     * Under a German noun's flashcard: der, die, das to choose (48dp each, in their colours); a tap answers at once
     * and turns the card. The article is only a part of the word: the learner then says how well the meaning was
     * known, as on any flashcard. A wrong article is shown with the rule that would have told it and goes to
     * My mistakes.
     */
    private void articleChips(Notebook.Card c, String article, LinearLayout content) {
        TextView hint = ui.text(14, ui.sub, Ui.REGULAR);
        hint.setText(R.string.rv_article_hint);
        hint.setGravity(Gravity.CENTER);
        content.addView(hint, Page.full(ui.dp(16), 0));
        LinearLayout row = new LinearLayout(this);
        boolean[] answered = {false};
        int gen = shown;
        for (String a : Course.ARTICLES) {
            int color = MainActivity.articleColor(a, ui.dark);
            TextView chip = ui.text(17, color, Ui.MEDIUM);
            chip.setText(a);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(ui.dp(48));
            chip.setBackground(ui.ripple(ui.outline(ui.surface, color, 18), 18));
            chip.setContentDescription(getString(R.string.rv_article_chip, a));
            chip.setClickable(true);
            chip.setFocusable(true);
            // once: a quick double tap would count the mistake twice
            chip.setOnClickListener(v -> {
                if (answered[0] || gen != shown) return;
                answered[0] = true;
                chip.setBackground(ui.round(color, 18));
                chip.setTextColor(Ui.onColor(color));
                String noun = article + " " + c.word;
                if (a.equals(article)) {
                    Feel.right(v);
                    afterArticle = 1;
                    back(SELF, getString(R.string.rv_article_right, noun), ui.good);
                } else {
                    Feel.wrong(v);
                    mistake(c, Course.ARTICLE, false);
                    afterArticle = -1;
                    back(SELF, getString(R.string.rv_article_wrong, noun, a), ui.danger, genderRule(c.word), null, null);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (row.getChildCount() > 0) lp.leftMargin = ui.dp(10);
            row.addView(chip, lp);
        }
        content.addView(row, Page.full(ui.dp(12), 0));
    }

    /**
     * Why a German noun has its gender, in the explanation language: its ending's rule, an exception, the last
     * part of a compound, or "learn it with its article" (see {@link ReviewGender}). Null for no known noun.
     */
    private String genderRule(String word) {
        Nouns n = Lexicon.nouns();
        String w = SentenceFinder.stripArticle(word, Lang.DE);
        if (n == null || ReviewModes.singular(w, n) == null) return null;       // no noun, or a plural form
        Compounds.Split split = null;
        try {
            Resolver r = Lexicon.resolver();
            split = r == null || r.compounds == null ? null : r.compounds.split(w, true);
        } catch (RuntimeException | StackOverflowError x) {
            split = null;                                   // no compound line then
        }
        Words de = Lexicon.words(Lang.DE);
        Dict dict = Lexicon.dict(Lang.DE);
        return ReviewGender.forWord(w, n, split, de, dict, GenderTip.infinitive(dict, de), new Store(this).explainLang() == Lang.FA);
    }

    // ------------------------------------------------------------------ the plural, and saying the word

    /** "das Haus → die ___?": a well-known German noun asked as its plural (Mixed). */
    private LinearLayout pluralCard(Notebook.Card c, Nouns nouns) {
        showProgress();
        LinearLayout box = frontBox();
        TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
        meta.setText(getString(R.string.rv_plural_hint, c.lang.label));
        box.addView(meta);
        TextView w = ui.text(28, ui.text, Ui.MEDIUM);
        String a = ReviewModes.articleOf(c.word, nouns);
        w.setText(Ui.in(c.lang, colored(a == null ? "" : a, c.word)));
        w.setTag("question");
        w.setGravity(Gravity.CENTER);
        box.addView(w, Page.full(ui.dp(14), 0));
        TextView q = ui.text(22, ui.sub, Ui.MEDIUM);
        q.setText(R.string.rv_plural_question);
        q.setGravity(Gravity.CENTER);
        box.addView(q, Page.full(ui.dp(6), 0));
        TextView m = ui.text(15, ui.sub, Ui.REGULAR);
        m.setText(WordQuiz.shown(Notebook.asked(c)));
        Ui.bidi(m);
        m.setGravity(Gravity.CENTER);
        m.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(m, Page.full(ui.dp(10), 0));
        return box;
    }

    /** Whether the phone has speech recognition (the Say mode is left out without it). */
    private boolean canHear() {
        if (canHear == null) {
            android.content.Intent it = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            canHear = it.resolveActivity(getPackageManager()) != null;
        }
        return canHear;
    }

    /** "I can't speak now" was tapped: no card is asked to be said until the screen is opened again. */
    private boolean quiet;

    /**
     * Under the meaning: "Say it" (the speech recogniser), the line for what was heard, "I can't speak now" (the same
     * word is asked in another way, nothing is counted) and "I don't know".
     */
    private void sayRow(Notebook.Card c, LinearLayout content) {
        TextView hint = ui.text(14, ui.sub, Ui.REGULAR);
        hint.setText(getString(R.string.rv_say_hint, c.lang.label));
        hint.setGravity(Gravity.CENTER);
        content.addView(hint, Page.full(ui.dp(16), 0));
        LinearLayout mic = ui.actionPill(Icons.Kind.MIC, getString(R.string.rv_say_now));
        mic.setOnClickListener(v -> listenFor(c));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.gravity = Gravity.CENTER_HORIZONTAL;
        mp.topMargin = ui.dp(12);
        content.addView(mic, mp);
        TextView heard = ui.text(15, ui.danger, Ui.MEDIUM);
        heard.setGravity(Gravity.CENTER);
        heard.setVisibility(View.GONE);
        heard.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(heard, Page.full(ui.dp(10), 0));
        heardLine = heard;
        TextView cant = ui.pill(getString(R.string.learn_cant_speak), false);
        cant.setOnClickListener(Ui.once(v -> {
            quiet = true;
            if (frontCounted) fronts--;                 // the same card asked anew
            front();
        }));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.gravity = Gravity.CENTER_HORIZONTAL;
        np.topMargin = ui.dp(12);
        content.addView(cant, np);
        TextView skip = ui.text(14, ui.accent, Ui.MEDIUM);
        skip.setText(R.string.rm_dont_know);
        skip.setGravity(Gravity.CENTER);
        skip.setMinHeight(ui.dp(48));
        skip.setOnClickListener(Ui.once(v -> {
            nothingToCount = true;
            back(Notebook.AGAIN, getString(R.string.rm_now_you_know), ui.sub, null,
                    typed -> ReviewModes.check(c.word, null, typed, c.lang, Lexicon.nouns()), Text.clean(c.word));
        }));
        content.addView(skip, Page.full(ui.dp(4), 0));
    }

    /** Starts the phone's speech recognition in the card's language; its answer comes to {@link #onActivityResult}. */
    @SuppressWarnings("deprecation")
    private void listenFor(Notebook.Card c) {
        android.content.Intent it = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        if (it.resolveActivity(getPackageManager()) == null) {
            android.widget.Toast.makeText(this, R.string.voice_unavailable, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String tag = c.lang == Lang.DE ? "de-DE" : "en-US";
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, tag);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, WordQuiz.shown(Notebook.asked(c)));
        sayingGen = shown;
        try {
            startActivityForResult(it, SPEECH);
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(this, R.string.voice_unavailable, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** The front the speech recogniser was started on (its answer counts only while that card is shown). */
    private int sayingGen = -1;

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SPEECH || queue.isEmpty() || sayingGen != shown || curMode != ReviewModes.SPEAK || heardLine == null) return;
        List<String> heard = Heard.of(this, result, data);
        if (heard == null) return;
        Notebook.Card c = queue.get(0);
        WordQuiz.Question q = new WordQuiz.Question(WordQuiz.SAY, c.lang, "", "", c.word,
                ReviewModes.sayable(c.word, c.lang, Lexicon.nouns()), new ArrayList<>(), c.word);
        int v = WordQuiz.heard(q, heard);
        if (v == WordQuiz.WRONG) {
            heardLine.setText(getString(R.string.rv_heard_try, heard.get(0)));     // no speaker here: no "listen"
            heardLine.setVisibility(View.VISIBLE);
            Feel.wrong(heardLine);
            return;
        }
        Feel.right(heardLine);
        back(Notebook.GOOD, getString(R.string.rv_heard_right, heard.get(0)), ui.good);
    }

    /** How long a card waits for a sentence from the internet (ms). */
    private static final int SENTENCE_WAIT = 3000;

    /** A real sentence with the word, from Tatoeba, kept on the card; without one the card is typed instead. */
    private void findSentence(Notebook.Card c) {
        page.clearFooter();
        LinearLayout content = page.content;
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.rm_finding_sentence);
        wait.setGravity(Gravity.CENTER);
        content.addView(wait, Page.full(ui.dp(48), 0));
        final String key = c.key();
        final int at = shown;                   // this wait on the screen (front() counted it)
        // not kept waiting: after three seconds, or at a tap, the card is asked another way; a sentence that comes
        // later is there for the next time
        Runnable otherWay = () -> {
            if (isDestroyed() || shown != at || queue.isEmpty() || !queue.get(0).key().equals(key)) return;
            noSentence.add(key);
            front();
        };
        TextView skip = ui.text(15, ui.accent, Ui.MEDIUM);
        skip.setText(R.string.rm_other_way);
        skip.setGravity(Gravity.CENTER);
        skip.setMinHeight(ui.dp(48));
        skip.setBackground(ui.ripple(null, 12));
        skip.setOnClickListener(Ui.once(v -> otherWay.run()));
        content.addView(skip, Page.full(ui.dp(8), 0));
        content.postDelayed(otherWay, SENTENCE_WAIT);
        final Lang own = Profile.translationLang(new Store(this), c.lang);
        Net.run(() -> {
            for (String f : new String[]{Examples.FILTERS[1], Examples.FILTERS[2]}) {
                List<Examples.Candidate> all = Examples.parse(Engine.NET.get(Examples.url(c.word, c.lang, f), Engine.TIMEOUT), c.lang);
                for (Examples.Example e : Examples.select(all, c.lang, null, 6)) {
                    if (ReviewModes.cloze(e.text, c.word, c.lang) == null) continue;
                    String tr = e.translations.get(own);
                    if (tr == null) tr = e.translations.get(Lang.FA);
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
            // asked meanwhile in another way (Review options) and maybe turned: kept for later, not shown now
            if (shown == at) front();
        });
    }

    /** The meaning, to recall the word from (meaning first, type the word). */
    private LinearLayout meaningCard(Notebook.Card c) {
        showProgress();
        LinearLayout box = frontBox();
        TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
        meta.setText(getString(R.string.rm_word_in, c.lang.label));
        box.addView(meta);
        String[] lines = c.back.split("\n");
        for (int i = 0; i < lines.length && i < 3; i++) {
            TextView t = ui.text(i == 0 ? 24 : 18, i == 0 ? ui.text : ui.sub, i == 0 ? Ui.MEDIUM : Ui.REGULAR);
            t.setText(ScreenReader.own(lines[i], Profile.translationLang(new Store(this), c.lang)));
            if (i == 0) t.setTag("question");
            t.setGravity(Gravity.CENTER);
            Ui.bidi(t);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            box.addView(t, Page.full(ui.dp(i == 0 ? 14 : 6), 0));
        }
        return box;
    }

    /** A speaker to hear the word again (listen and type). */
    private LinearLayout listenCard(Notebook.Card c) {
        showProgress();
        LinearLayout box = frontBox();
        TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
        meta.setText(getString(R.string.rm_listen_hint, c.lang.label));
        box.addView(meta);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        LinearLayout play = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.listen));
        play.setOnClickListener(v -> speak(c));
        play.setTag("question");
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
        showProgress();
        LinearLayout box = frontBox();
        TextView meta = ui.line(13, ui.sub, Ui.MEDIUM);
        meta.setText(getString(R.string.rm_fill_gap, c.lang.label));
        box.addView(meta);
        TextView t = ui.text(21, ui.text, Ui.REGULAR);
        t.setText(Ui.in(c.lang, z.gapped()));
        t.setTag("question");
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
    private View answerRow(Notebook.Card c, String expected, String base, int m) {
        // meaning first: a German noun is typed with its article (it is learned with it)
        String article = m == ReviewModes.TYPE && c.lang == Lang.DE ? ReviewModes.articleOf(expected, Lexicon.nouns()) : null;
        boolean needArticle = article != null;
        // what typing it once more after a miss asks for: what this judge wants ("der Tisch", "die Häuser")
        String form = ReviewModes.retypeForm(expected, m, article);
        java.util.function.Function<String, Dictation.Result> judge = m == ReviewModes.PLURAL
                ? typed -> ReviewModes.checkPlural(c.word, expected, typed)
                : m == ReviewModes.LISTEN ? typed -> ReviewModes.heard(expected, base, typed, c.lang, Lexicon.nouns())
                : typed -> ReviewModes.check(expected, base, typed, c.lang, Lexicon.nouns(), needArticle);
        return typeRow(getString(needArticle ? R.string.rv_type_with_article : m == ReviewModes.PLURAL ? R.string.rv_type_plural
                : R.string.rm_type_word), R.string.rm_dont_know, typed -> {
            hideKeyboard(page.content);
            Dictation.Result r = judge.apply(typed);
            boolean ok = r.grade == Dictation.Grade.RIGHT;
            if (ok) Feel.right(page.content);
            else Feel.wrong(page.content);
            String msg = ok ? getString(R.string.correct)
                    : r.grade == Dictation.Grade.ALMOST ? getString(R.string.almost, note(r.note))
                    : youTyped(typed, r);
            String explain = null;
            if (r.grade == Dictation.Grade.WRONG && m != ReviewModes.PLURAL) {
                String con = contrastFor(c, typed);
                if (con != null) msg = msg + "\n" + con;
            }
            if (ReviewModes.articleMiss(r)) {
                explain = genderRule(expected);
                mistake(c, Course.ARTICLE, false);
            } else if (m == ReviewModes.PLURAL && !ok) {
                // not a Course mistake (FORM is practised for verbs only, so it would never clear): the noun
                // goes to the plural drill's missed words, asked first in its next round
                pluralMissed(c);
            } else if (r.grade == Dictation.Grade.ALMOST && !ReviewModes.NOTE_FORM.equals(r.note)) {
                mistake(c, Course.SPELLING, true);              // a slip: capital, umlaut, one letter
            } else if (r.grade == Dictation.Grade.WRONG && m == ReviewModes.LISTEN) {
                // heard, but not written; "das Kinder" for "Kinder" is an article slip, not spelling
                boolean plural = r.note != null && r.note.startsWith(ReviewModes.NOTE_PLURAL);
                mistake(c, plural ? Course.ARTICLE : Course.SPELLING, false);
            }
            int color = ok ? ui.good : r.grade == Dictation.Grade.ALMOST ? ui.almost() : ui.danger;
            back(ReviewModes.suggested(r), msg, color, explain, r.grade == Dictation.Grade.WRONG ? judge : null, form);
            return true;
        }, () -> {
            hideKeyboard(page.content);
            nothingToCount = true;
            back(Notebook.AGAIN, getString(R.string.rm_now_you_know), ui.sub, null, judge, form);
        });
    }

    /**
     * A field to type in with Check, and a link under it ("I don't know", "Skip"). {@code check} gets the typed
     * text (never empty) and says whether it is done; after that, and after the link, the row does nothing more.
     */
    private View typeRow(String hint, int linkText, java.util.function.Predicate<String> check, Runnable link) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.EditText in = new android.widget.EditText(this);
        in.setHint(hint);
        in.setHintTextColor(ui.sub);
        in.setTextColor(ui.text);
        ui.textSize(in, 18);
        in.setSingleLine(true);
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        in.setBackground(ui.outline(ui.bg, ui.fieldLine, 12));
        in.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        in.setMinHeight(ui.dp(48));
        in.setContentDescription(hint);
        row.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView ok = ui.pill(getString(R.string.check), true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = ui.dp(10);
        row.addView(ok, cp);
        col.addView(row, Page.full());
        TextView skip = ui.text(14, ui.accent, Ui.MEDIUM);
        skip.setText(linkText);
        skip.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        skip.setMinHeight(ui.dp(48));
        skip.setGravity(Gravity.CENTER);
        col.addView(skip, Page.full(ui.dp(6), 0));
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
            if (!check.test(typed)) went[0] = false;
        };
        ok.setOnClickListener(v -> run.run());
        in.setOnEditorActionListener((v, id, ev) -> {
            run.run();
            return true;
        });
        skip.setOnClickListener(v -> {
            if (went[0]) return;
            went[0] = true;
            link.run();
        });
        if (Feel.screenReader(this)) return col;       // the question (or the verdict) is read first
        in.requestFocus();
        in.postDelayed(() -> {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null && !isDestroyed() && in.isAttachedToWindow()) im.showSoftInput(in, 0);
        }, 200);
        return col;
    }

    /**
     * A wrong typed word that is another word (a saved card, or in the dictionary): "Hause = home · Haus =
     * house", so the two are told apart. Null when it is no word known.
     */
    private String contrastFor(Notebook.Card c, String typed) {
        String t = Text.clean(typed);
        if (c.lang == Lang.DE) t = t.replaceFirst("(?i)^(der|die|das) ", "");
        if (t.isEmpty() || t.split(" ").length > 3) return null;
        String meaning = null;
        Notebook.Card other = nb.get(c.lang, t);
        if (other == null && c.lang == Lang.DE) other = nb.get(c.lang, Lexicon.germanCase(t));
        if (other != null && !other.key().equals(c.key()) && !other.back.isEmpty()) meaning = firstSense(WordQuiz.shown(Notebook.asked(other)));
        if (meaning == null || meaning.isEmpty()) {
            Dict d = Lexicon.dict(c.lang);
            String s = d == null ? "" : d.summary(c.lang == Lang.DE ? Lexicon.germanCase(t) : t);
            meaning = firstSense(WordQuiz.shown(s));
        }
        return ReviewModes.contrast(t, meaning, SentenceFinder.stripArticle(c.word, c.lang), firstSense(WordQuiz.shown(Notebook.asked(c))));
    }

    /** The first meaning of a line of meanings ("house، home" → "house"). */
    private static String firstSense(String line) {
        String m = line == null ? "" : line;
        for (char sep : new char[]{'\u060C', ',', ';'}) {
            int cut = m.indexOf(sep);
            if (cut > 0) m = m.substring(0, cut);
        }
        return Text.clean(m);
    }

    /**
     * A mistake made in Review goes to My mistakes, as Learn's do: the word joins the course (as an own saved
     * word practised in a lesson) with a mistake of that kind. {@code slip}: a small one (an umlaut, a capital):
     * kept once, not counted up.
     */
    private void mistake(Notebook.Card c, int skill, boolean slip) {
        if (c.lang != Lang.DE && c.lang != Lang.EN) return;
        if (!courseReady) {
            // counted when the course has been read, into the same list of what Undo takes back
            List<Runnable> back = takeBack;
            Runnable later = () -> mistake(c, skill, slip, back);
            courseWaiting.add(later);
            back.add(() -> courseWaiting.remove(later));
            return;
        }
        mistake(c, skill, slip, takeBack);
    }

    /** What the answers of the card on screen added to My mistakes and to the plural drill: Undo takes it back. */
    private List<Runnable> takeBack = new ArrayList<>();

    private void mistake(Notebook.Card c, int skill, boolean slip, List<Runnable> back) {
        String w = SentenceFinder.stripArticle(c.word, c.lang), its = Course.courseWord(c, Lexicon.nouns(), Lexicon.dict(c.lang));
        if (!Notebook.bareNoun(c.lang, its).equals(its)) w = its;            // der See, which is not the course's See
        if (w.isEmpty() || w.split(" ").length > 3) return;
        String a = c.lang == Lang.DE ? ReviewModes.articleOf(w, Lexicon.nouns()) : null;
        Course course = Store.course(this);
        boolean met = course.state(c.lang, w) != null;
        if (ofClass()) {
            // a mistake with the book's words is practised in My class: its drill asks the word first; not in My mistakes
            classMiss(c, skill == Course.ARTICLE ? ClassPlan.Question.ARTICLE : ClassPlan.Question.MEANING);
            if (met && !course.state(c.lang, w).book) return;
        }
        // a recent word that is not saved is only borrowed, as a word of a drill: Learn still introduces it
        Course.WordState s = met || c.saved ? course.adopt(c.lang, w, a != null ? a + " " + w : w, c.back, a != null, false)
                : course.visitor(c.lang, new Course.Entry(w, a != null ? a + " " + w : w, c.back, a != null, false));
        boolean book = s.book;
        s.book = ofClass();
        s.seen = System.currentTimeMillis();
        int wrong = s.wrong, before = s.mistakes[skill];
        if (slip) {
            s.mistakes[skill] = Math.max(1, s.mistakes[skill]);
        } else {
            s.wrong++;
            s.mistakes[skill]++;
        }
        course.keep(s);
        course.save();
        int moreWrong = s.wrong - wrong, more = s.mistakes[skill] - before;
        back.add(() -> {
            s.book = book;
            s.wrong = Math.max(0, s.wrong - moreWrong);
            s.mistakes[skill] = Math.max(0, s.mistakes[skill] - more);
            if (!met) course.unadopt(s);                    // it joined the course only by this mistake
            course.keep(s);
            course.save();
        });
    }

    /** The plural drill's kept missed nouns: PluralActivity's own record. */
    private static final String PLURAL_PREFS = PluralActivity.PREFS, PLURAL_MISSED = PluralActivity.MISSED;

    /** A word of the book missed in the Review of My class comes first in its drill of this kind. */
    private void classMiss(Notebook.Card c, int kind) {
        List<ClassBook.Lektion> book = ClassActivity.plan();
        if (book == null || c.lang != Lang.DE) return;
        for (ClassBook.Lektion k : book) for (ClassBook.Word w : k.words) if (ClassWords.is(w, c.word)) {
            new Store(this).setClassDrill(ClassWords.answer(kind, w), false);
            return;
        }
    }

    /** A German noun whose plural was missed joins the plural drill's missed nouns. */
    private void pluralMissed(Notebook.Card c) {
        if (ofClass()) {
            classMiss(c, ClassPlan.Question.PLURAL);
            return;
        }
        String noun = Text.clean(SentenceFinder.stripArticle(c.word, Lang.DE));
        if (noun.isEmpty()) return;
        android.content.SharedPreferences p = getSharedPreferences(PLURAL_PREFS, MODE_PRIVATE);
        String before = p.getString(PLURAL_MISSED, "");
        p.edit().putString(PLURAL_MISSED, PluralDrill.addMissed(before, noun)).apply();
        if (!PluralDrill.missed(before).contains(noun)) takeBack.add(() ->
                p.edit().putString(PLURAL_MISSED, PluralDrill.removeMissed(p.getString(PLURAL_MISSED, ""), noun)).apply());
    }

    private void hideKeyboard(View v) {
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    /** "Not quite – you typed …" for a wrong answer, and why for a plural form typed with der or das. */
    private String youTyped(String typed, Dictation.Result r) {
        String s = getString(R.string.rm_you_typed, typed.trim());
        if (!r.note.startsWith(ReviewModes.NOTE_PLURAL)) return s;
        return s + "\n" + getString(R.string.rm_note_plural, r.note.substring(ReviewModes.NOTE_PLURAL.length()));
    }

    private String note(String n) {
        switch (n) {
            case Dictation.NOTE_CAPITAL: return getString(R.string.note_capital);
            case Dictation.NOTE_UMLAUT: return getString(R.string.note_umlaut);
            case Dictation.NOTE_TYPO: return getString(R.string.note_typo);
            case Dictation.NOTE_NUMBER: return getString(R.string.note_number);
            case "article": return getString(R.string.note_article);
            case ReviewModes.NOTE_FORM: return getString(R.string.rm_note_form);
            default:
                if (n.startsWith(ReviewModes.NOTE_NO_ARTICLE)) return getString(R.string.rv_note_no_article, n.substring(ReviewModes.NOTE_NO_ARTICLE.length()));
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
        back(suggested, result, resultColor, null, null, null);
    }

    /**
     * As above; {@code explain}: a line in the explanation language under the result (why the article is so),
     * or null; {@code retype}: after a miss, the word is typed once more (judged by it) before the answer
     * buttons, or null; {@code form}: how it is to be typed then ("der Tisch", "die Häuser").
     */
    private void back(int suggested, CharSequence result, int resultColor, String explain,
                      java.util.function.Function<String, Dictation.Result> retype, String form) {
        onFront = false;
        judged = suggested;
        page.clearFooter();
        Notebook.Card c = queue.get(0);
        int gen = ++shown;
        LinearLayout content = page.content;
        content.removeAllViews();
        page.scroll.scrollTo(0, 0);                    // the verdict stands at the top
        TextView r = null;
        if (result != null) {
            r = ui.text(16, resultColor, Ui.MEDIUM);
            r.setText(result);
            r.setGravity(Gravity.CENTER);
            Ui.bidi(r);
            r.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            content.addView(r, Page.full(ui.dp(8), ui.dp(4)));
        }
        if (explain != null && !explain.isEmpty()) {
            Lang el = new Store(this).explainLang();
            TextView e = ui.text(14, ui.text, Ui.REGULAR);
            GrammarViews.prose(e, explain, el, ui.accent);
            e.setLineSpacing(0, 1.25f);
            e.setBackground(ui.round(ui.accentSoft, 12));
            e.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
            content.addView(e, Page.full(ui.dp(4), ui.dp(6)));
        }
        LinearLayout box = card(c, false);
        View sep = new View(this);
        sep.setBackgroundColor(ui.line);
        box.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(1)));
        ((LinearLayout.LayoutParams) sep.getLayoutParams()).topMargin = ui.dp(16);
        View meaning = null;
        for (String line : c.back.split("\n")) {
            TextView t = ui.text(18, ui.text, Ui.REGULAR);
            t.setText(ScreenReader.own(line, Profile.translationLang(new Store(this), c.lang)));
            if (meaning == null) meaning = t;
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
            ex.setText(Ui.in(c.lang, sb));
            ex.setLineSpacing(0, 1.2f);
            ex.setGravity(Gravity.CENTER);
            ex.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            box.addView(ex, Page.full(ui.dp(16), 0));
            View says = sentenceSpeakers(sb.toString(), c.lang);
            if (says != null) box.addView(says, Page.full(ui.dp(2), 0));
            String sTr = z == null ? c.exampleTr : clozeTr(c);
            if (!sTr.isEmpty()) {
                TextView tr = ui.text(14, ui.sub, Ui.REGULAR);
                tr.setText(sTr);
                Ui.bidi(tr);
                tr.setGravity(Gravity.CENTER);
                tr.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                box.addView(tr, Page.full(ui.dp(4), 0));
            }
        } else {
            appSentence(c, box, gen);
        }
        picture(c, box, sep, gen);
        content.addView(box, Page.full(ui.dp(8), 0));
        flip(box);
        if (r != null) ScreenReader.verdict(r, result);
        else ScreenReader.focus(meaning);
        // said by itself only when there is a voice, and not while a screen reader speaks
        if (Speech.has(c.lang) && !Feel.screenReader(this)) speak(c);
        if (retype != null) {
            // in the fixed bar above the keyboard: the field never scrolls what was wrong ("Not quite – you typed …")
            // and the card's word out of sight
            page.footer().addView(retypeRow(c, suggested, retype, form == null ? Text.clean(c.word) : form), Page.full());
            return;
        }
        grades(c, suggested);
    }

    /**
     * After a miss: "Type it once" in the bar under the card, before the answer buttons (writing the word right once fixes
     * it better than reading it); Skip goes straight to them.
     */
    private View retypeRow(Notebook.Card c, int suggested, java.util.function.Function<String, Dictation.Result> judge, String form) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.text(14, ui.sub, Ui.REGULAR);
        t.setText(R.string.rv_retype);
        t.setGravity(Gravity.CENTER);
        col.addView(t, Page.full(0, ui.dp(8)));
        int gen = shown;
        String key = c.key();
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        // the hint says what the check wants: the article or the plural too, as on the card
        col.addView(typeRow(getString(R.string.rv_retype_as, form), R.string.rv_retype_skip, typed -> {
            if (gen != shown || queue.isEmpty() || !queue.get(0).key().equals(key)) return true;
            Dictation.Result r = judge.apply(typed);
            if (r.grade == Dictation.Grade.WRONG || ReviewModes.articleMiss(r)) {
                Feel.wrong(col);
                t.setText(ReviewModes.articleMiss(r) ? getString(R.string.rv_retype_article, form)
                        : getString(R.string.rv_retype_again_as, form));
                t.setTextColor(ui.danger);
                return false;
            }
            Feel.right(col);
            hideKeyboard(page.content);
            page.clearFooter();
            grades(c, suggested);
            return true;
        }, () -> {
            if (gen != shown) return;
            hideKeyboard(page.content);
            page.clearFooter();
            grades(c, suggested);
        }), Page.full());
        return col;
    }

    /** No grade suggested: the learner judges the card (a flashcard turned with Show answer). */
    private static final int SELF = -1;

    /**
     * "How well did you know it?" and Again, Good, Easy with when each brings the word back, none suggested; for
     * an answer the app has judged ({@code suggested} a grade), one Continue instead ({@link #judged}).
     */
    private void grades(Notebook.Card c, int suggested) {
        if (suggested != SELF) {
            judged(c, suggested);
            return;
        }
        boolean practice = extra.contains(c.key());
        TextView q = ui.text(14, ui.sub, Ui.REGULAR);
        q.setText(afterArticle != 0 ? R.string.review_how_meaning : R.string.review_how);
        q.setGravity(Gravity.CENTER);
        LinearLayout foot = page.footer();
        foot.addView(q, Page.full(0, ui.dp(8)));
        String[] when = Notebook.preview(c, System.currentTimeMillis());
        int[] names = {R.string.again, R.string.good, R.string.easy};
        LinearLayout row = new LinearLayout(this);
        // no Easy after a wrong article (the word would be away for weeks with it), nor in extra practice, where
        // the answer sets no date
        int buttons = practice || afterArticle < 0 ? 2 : 3;
        for (int i = 0; i < buttons; i++) {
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
            if (!practice) {
                TextView w = ui.text(12, main ? ui.onAccent : ui.sub, Ui.REGULAR);
                w.setText(when[i]);
                w.setGravity(Gravity.CENTER);
                b.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            b.setContentDescription(practice ? getString(names[i]) : getString(names[i]) + ", " + when[i]);
            b.setClickable(true);
            b.setFocusable(true);
            b.setOnClickListener(v -> {
                if (tooSoon()) return;                   // the second tap of "Show answer"
                if (answer == Notebook.AGAIN) Feel.wrong(v);
                else Feel.tick(v);
                answer(answer);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = ui.dp(10);
            row.addView(b, lp);
        }
        foot.addView(row, Page.full());
        if (practice) foot.addView(extraNote(), Page.full(ui.dp(8), 0));
        footerAt = android.os.SystemClock.uptimeMillis();
    }

    /** Under the answer buttons of a word that is not due yet: what the answer does not do. */
    private TextView extraNote() {
        TextView t = ui.text(12, ui.sub, Ui.REGULAR);
        t.setText(R.string.review_extra_note);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /**
     * An answer the app has judged (typed, said, an article chosen, "I don't know"): one Continue gives its grade,
     * with when the word comes back. A line under it changes the grade: Too easy (or Again, for a lucky guess)
     * after a right answer; Count it as right after a wrong one, for a right word the check did not take.
     */
    private void judged(Notebook.Card c, int suggested) {
        boolean practice = extra.contains(c.key());
        String[] when = Notebook.preview(c, System.currentTimeMillis());
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout go = new LinearLayout(this);
        go.setOrientation(LinearLayout.VERTICAL);
        go.setGravity(Gravity.CENTER);
        go.setMinimumHeight(ui.dp(64));
        go.setBackground(ui.ripple(ui.round(ui.accent, 18), 18));
        TextView n = ui.text(16, ui.onAccent, Ui.MEDIUM);
        n.setText(R.string.review_continue);
        go.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!practice) {
            TextView w = ui.text(12, ui.onAccent, Ui.REGULAR);
            w.setText(getString(R.string.review_back_in, when[suggested]));
            go.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        go.setContentDescription(practice ? getString(R.string.review_continue) : getString(R.string.review_continue) + ", " + when[suggested]);
        go.setClickable(true);
        go.setFocusable(true);
        go.setOnClickListener(Ui.once(v -> {
            Feel.tick(v);
            answer(suggested);
        }));
        col.addView(go, Page.full());
        ViewGroup other = new PracticeActivity.Flow(this, 0, true);       // side by side, or under each other
        if (suggested == Notebook.AGAIN) {
            // after "I don't know": nothing to count as right
            if (!nothingToCount) otherGrade(other, practice ? getString(R.string.review_count_right_extra)
                    : getString(R.string.review_count_right, when[Notebook.GOOD]), Notebook.GOOD);
        } else if (!practice) {
            otherGrade(other, getString(R.string.review_again_instead, when[Notebook.AGAIN]), Notebook.AGAIN);
            if (suggested == Notebook.GOOD) otherGrade(other, getString(R.string.review_too_easy, when[Notebook.EASY]), Notebook.EASY);
        }
        col.addView(other, Page.full(ui.dp(4), 0));
        if (practice) col.addView(extraNote(), Page.full(ui.dp(4), 0));
        page.footer().addView(col, Page.full());
    }

    /** A small link under Continue that answers the card with another grade. */
    private void otherGrade(ViewGroup row, String label, int grade) {
        TextView t = ui.text(14, grade == Notebook.AGAIN ? ui.danger : ui.accent, Ui.MEDIUM);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(48));
        t.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        t.setBackground(ui.ripple(null, 12));
        t.setOnClickListener(Ui.once(v -> {
            if (grade == Notebook.AGAIN) Feel.wrong(v);
            else Feel.tick(v);
            answer(grade);
        }));
        row.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * What is on the screen: counted up each time a card's front, its back or the summary is shown, so a
     * sentence or picture found for a card shown before is not put on another.
     */
    private int shown;

    /** Whether the back of the card {@code key} shown as {@code gen} is still on the screen. */
    private boolean still(int gen, String key) {
        return !isFinishing() && !isDestroyed() && gen == shown && !queue.isEmpty() && queue.get(0).key().equals(key);
    }

    /**
     * A card with no sentence of its own: one with the word from the app's own phrases, conversations and
     * stories (offline, as the word of the day's card finds it), under the translation. Nothing is shown while
     * it is looked for, nor when none fits.
     */
    private void appSentence(Notebook.Card c, LinearLayout box, int gen) {
        if (c.lang != Lang.DE && c.lang != Lang.EN) return;
        Store st = new Store(this);
        Lang lang = c.lang;
        String level = st.myLevel(lang);
        Lang explain = st.explainLang();
        String word = SentenceFinder.stripArticle(c.word, lang);
        if (word.isEmpty()) return;
        LinearLayout ex = new LinearLayout(this);
        ex.setOrientation(LinearLayout.VERTICAL);
        ex.setVisibility(View.GONE);
        // the space above it is the box's own: none is kept while there is no sentence
        ex.setPadding(0, ui.dp(16), 0, 0);
        box.addView(ex, Page.full());
        String key = c.key();
        boolean[] now = {true};
        DayExample.find(this, SentenceFinder.key(lang, level, word), lang, level, () -> reviewForms(lang, word), f -> {
            if (f.line == null || !still(gen, key)) return;
            DayExample.fill(ui, ex, f.line, f.forms, lang, explain, true);
            View says = sentenceSpeakers(f.line.text, lang);
            if (says != null) ex.addView(says, Page.full(ui.dp(2), 0));
            ex.setVisibility(View.VISIBLE);
            if (!now[0]) {
                // found later: under everything, so the answer buttons do not move under the finger
                box.removeView(ex);
                ex.setPadding(0, 0, 0, 0);
                lateBelow(ex);
            }
        });
        now[0] = false;
    }

    /**
     * The forms of a card's word to find in a sentence: the word, a German noun's plural, an English noun's
     * regular plural, a verb's forms. Off the main thread (the dictionary and the verb tables are read).
     */
    private static List<String> reviewForms(Lang lang, String word) {
        Dict dict = Lexicon.dict(lang);
        String w = lang == Lang.DE ? Lexicon.germanCase(word) : word;
        Lookup l = dict == null ? null : dict.lookup(w, System.currentTimeMillis());
        String kind = WordOfDay.kind(l);
        String plural = null, enPlural = null;
        List<String> verb = null;
        boolean noun = kind.startsWith("noun");
        if (lang == Lang.DE && (noun || kind.isEmpty() && !w.isEmpty() && Character.isUpperCase(w.charAt(0)))) {
            Nouns n = Lexicon.nouns();
            Nouns.Info info = n == null || w.contains(" ") ? null : n.lookup(w);
            if (info != null && !info.pluralOnly) plural = info.plural();
        }
        if (lang == Lang.EN && noun && !w.contains(" ")) enPlural = WordOfDay.englishPlural(w);
        if (kind.startsWith("verb")) verb = WordOfDay.verbForms(Conjugation.of(lang, w));
        return SentenceFinder.forms(w, plural, enPlural, verb);
    }

    /**
     * The word's picture above its translation, when pictures are on for the word of the day: the one the day
     * card and the meaning page would show, small, with who it is by. Nothing is kept free for it: one that
     * comes later (from the network) fades in under everything ({@link #lateBelow}), if the card is still shown.
     */
    private void picture(Notebook.Card c, LinearLayout box, View sep, int gen) {
        if (c.lang != Lang.DE && c.lang != Lang.EN || !new Store(this).dailyPictures()) return;
        String word = SentenceFinder.stripArticle(c.word, c.lang);
        if (word.isEmpty()) return;
        String key = c.key();
        boolean[] now = {true};
        WordPicture.forWord(c.lang, word, online(), (b, url, source) -> {
            if (!still(gen, key) || box.indexOfChild(sep) < 0) return;
            View pic = pictureView(b, url, source, word);
            if (now[0]) box.addView(pic, box.indexOfChild(sep) + 1, Page.full(ui.dp(14), 0));
            else lateBelow(pic);
        });
        now[0] = false;
    }

    /**
     * Something for the card that came after it was shown (a picture, a sentence): in its own box at the end of
     * the page, fading in. Put into the card it would push the answer buttons down just as they are tapped.
     */
    private void lateBelow(View v) {
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setBackground(ui.round(ui.surface, 18));
        holder.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        holder.addView(v, Page.full());
        page.content.addView(holder, Page.full(ui.dp(14), 0));
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            holder.setAlpha(0f);
            holder.animate().alpha(1f).setDuration(250).start();
        }
    }

    /** A picture about 120dp tall, whole and with round corners, and its source's line under it. */
    private View pictureView(android.graphics.Bitmap b, String url, String source, String word) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        android.widget.ImageView img = new android.widget.ImageView(this);
        img.setImageBitmap(b);
        img.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        img.setAdjustViewBounds(true);
        boolean drawing = Pictograms.SOURCE.equals(source);
        // a drawing on white, as on the day card; a photo cut to the round corners
        img.setBackground(ui.round(drawing ? 0xFFFFFFFF : ui.bg, 12));
        if (drawing) img.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        img.setClipToOutline(true);
        img.setContentDescription(getString(R.string.review_picture, word));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(120));
        ip.gravity = Gravity.CENTER_HORIZONTAL;
        col.addView(img, ip);
        TextView credit = ui.line(10, ui.sub, Ui.REGULAR);
        MeaningView.showCredit(credit, url, source);
        credit.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.CENTER_HORIZONTAL;
        cp.topMargin = ui.dp(4);
        col.addView(credit, cp);
        return col;
    }

    /** Two 48dp speakers under an example: the sentence at normal speed and slowly; null without a voice. */
    private View sentenceSpeakers(String sentence, Lang lang) {
        if (!Speech.has(lang) || sentence == null || sentence.trim().isEmpty()) return null;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.accent, getString(R.string.rv_say_sentence));
        say.setOnClickListener(v -> Speech.speak(this, sentence, lang));
        row.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton slow = ui.iconButton(Icons.Kind.PLAY, ui.accent, getString(R.string.rv_say_sentence_slow));
        slow.setOnClickListener(v -> Speech.speak(this, sentence, lang, 0.6f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
        sp.leftMargin = ui.dp(8);
        row.addView(slow, sp);
        return row;
    }

    // ------------------------------------------------------------------ the session's end

    /** Most missed words listed at the end of a session. */
    private static final int RECAP_MAX = 12;

    /**
     * The end of a session: the words answered "Again" in it, with their meaning (and sentence), and "Type
     * these again now" for a short round of typing them.
     */
    private View recap() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.surface, 18));
        b.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(16));
        TextView h = ui.text(17, ui.text, Ui.MEDIUM);
        h.setText(getResources().getQuantityString(R.plurals.rv_recap_title, missed.size(), missed.size()));
        if (android.os.Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
        b.addView(h, Page.full());
        Nouns n = Lexicon.nouns();
        int i = 0;
        for (Notebook.Card c : missed.values()) {
            if (i++ >= RECAP_MAX) break;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            TextView w = ui.text(16, ui.text, Ui.MEDIUM);
            String a = c.lang == Lang.DE ? ReviewModes.articleOf(c.word, n) : null;
            CharSequence word = a != null ? colored(a, c.word) : c.word;
            String meaning = WordQuiz.shown(Notebook.asked(c));
            w.setText(new android.text.SpannableStringBuilder(word).append(" — ").append(meaning));
            Ui.bidi(w);
            row.addView(w, Page.full());
            String said = word + ", " + meaning;
            if (!c.example.isEmpty()) {
                TextView ex = ui.text(13, ui.sub, Ui.REGULAR);
                ex.setText(c.example);
                ex.setLineSpacing(0, 1.15f);
                row.addView(ex, Page.full(ui.dp(2), 0));
                said += ". " + c.example;
            }
            row.setContentDescription(said);
            row.setFocusable(true);
            b.addView(row, Page.full(ui.dp(10), 0));
        }
        TextView go = ui.pill(getString(R.string.rv_recap_type), true);
        go.setOnClickListener(Ui.once(v -> startDrill()));
        b.addView(go, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) go.getLayoutParams()).topMargin = ui.dp(14);
        TextView note = ui.text(12, ui.sub, Ui.REGULAR);
        note.setText(R.string.rv_recap_note);
        note.setLineSpacing(0, 1.2f);
        b.addView(note, Page.full(ui.dp(6), 0));
        return b;
    }

    /**
     * A short round of typing the missed words from their meaning. Not graded: each was answered "Again" a
     * moment ago and is due again in minutes; a second grade now would count the same lapse twice and push
     * its schedule from a few seconds' memory.
     */
    private void startDrill() {
        noUndo();
        drill = new ArrayList<>(missed.values());
        if (drill.size() > RECAP_MAX) drill = new ArrayList<>(drill.subList(0, RECAP_MAX));
        Collections.shuffle(drill);
        drillAt = 0;
        drillRight = 0;
        drillFront();
    }

    private void drillFront() {
        onFront = false;
        page.clearFooter();
        shown++;
        LinearLayout content = page.content;
        content.removeAllViews();
        if (drill == null) return;
        if (drillAt >= drill.size()) {
            drillEnd();
            return;
        }
        Notebook.Card c = drill.get(drillAt);
        LinearLayout box = meaningCard(c);
        page.title.setText(getString(R.string.rv_drill_progress, drillAt + 1, drill.size()));
        content.addView(box, Page.full(ui.dp(8), 0));
        boolean needArticle = c.lang == Lang.DE && ReviewModes.articleOf(c.word, Lexicon.nouns()) != null;
        int gen = shown;
        content.addView(typeRow(getString(needArticle ? R.string.rv_type_with_article : R.string.rm_type_word), R.string.rm_dont_know,
                typed -> {
                    if (gen != shown) return true;
                    hideKeyboard(content);
                    Dictation.Result r = ReviewModes.check(c.word, null, typed, c.lang, Lexicon.nouns(), needArticle);
                    boolean ok = r.grade != Dictation.Grade.WRONG && !ReviewModes.articleMiss(r);
                    if (ok) drillRight++;
                    drillAnswer(c, ok ? (r.grade == Dictation.Grade.RIGHT ? getString(R.string.correct) : getString(R.string.almost, note(r.note)))
                            : r.grade == Dictation.Grade.ALMOST ? getString(R.string.almost, note(r.note))
                            : youTyped(typed, r), ok ? ui.good : ui.danger);
                    return true;
                }, () -> {
                    if (gen != shown) return;
                    hideKeyboard(content);
                    drillAnswer(c, getString(R.string.rm_now_you_know), ui.sub);
                }), Page.full(ui.dp(16), 0));
        ScreenReader.focus(box.findViewWithTag("question"));
    }

    /** How the round's word went, the word itself, and Next. */
    private void drillAnswer(Notebook.Card c, CharSequence result, int color) {
        onFront = false;
        page.clearFooter();
        shown++;
        LinearLayout content = page.content;
        content.removeAllViews();
        TextView r = ui.text(16, color, Ui.MEDIUM);
        r.setText(result);
        r.setGravity(Gravity.CENTER);
        Ui.bidi(r);
        r.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        content.addView(r, Page.full(ui.dp(8), ui.dp(4)));
        LinearLayout box = frontBox();
        TextView w = ui.text(28, ui.text, Ui.MEDIUM);
        String a = c.lang == Lang.DE ? ReviewModes.articleOf(c.word, Lexicon.nouns()) : null;
        w.setText(Ui.in(c.lang, a != null ? colored(a, c.word) : c.word));
        w.setGravity(Gravity.CENTER);
        Ui.bidi(w);
        box.addView(w, Page.full());
        TextView m = ui.text(16, ui.sub, Ui.REGULAR);
        m.setText(WordQuiz.shown(Notebook.asked(c)));
        m.setGravity(Gravity.CENTER);
        Ui.bidi(m);
        m.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(m, Page.full(ui.dp(8), 0));
        content.addView(box, Page.full(ui.dp(8), 0));
        ScreenReader.verdict(r, result + ". " + c.word);
        if (Speech.has(c.lang) && !Feel.screenReader(this)) speak(c);
        TextView next = ui.pill(getString(R.string.next), true);
        next.setOnClickListener(Ui.once(v -> {
            drillAt++;
            drillFront();
        }));
        next.setMinHeight(ui.dp(52));
        page.footer().addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** "4 of 5 right" and back to the session's summary. */
    private void drillEnd() {
        onFront = false;
        page.clearFooter();
        int all = drill.size();
        drill = null;
        LinearLayout content = page.content;
        page.title.setText(R.string.review);
        TextView t = ui.text(20, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.rv_drill_done, drillRight, all));
        t.setGravity(Gravity.CENTER);
        t.setPadding(ui.dp(16), ui.dp(48), ui.dp(16), 0);
        content.addView(t, Page.full());
        TextView back = ui.pill(getString(R.string.done), true);
        back.setOnClickListener(Ui.once(v -> empty()));
        back.setMinHeight(ui.dp(52));
        content.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) back.getLayoutParams()).topMargin = ui.dp(24);
    }

    /** Hard words already helped with in this session (the line comes once per word). */
    private final java.util.Set<String> helped = new java.util.HashSet<>();

    /**
     * A hard word ({@link Notebook#hard}) answered "Again": instead of going on at once, a line under the answer
     * offers the word's own page (examples, picture, word family): seeing it in sentences helps more than one more
     * card. Its schedule is not changed.
     */
    private void hardHelp(Notebook.Card c) {
        onFront = false;
        shown++;
        page.clearFooter();
        TextView help = ui.text(15, ui.accent, Ui.MEDIUM);
        help.setText(R.string.review_hard_help);
        help.setGravity(Gravity.CENTER);
        help.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        help.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 18), 18));
        help.setOnClickListener(Ui.once(v -> startActivity(MainActivity.internal(this)
                .putExtra(MainActivity.EXTRA_TEXT, c.word).putExtra(MainActivity.EXTRA_LANG, c.lang.code)
                .putExtra(MainActivity.EXTRA_MEANING, c.back))));
        // no CLEAR_TOP: a Translate screen under this one would close the review; Back comes back to it
        page.content.addView(help, Page.full(ui.dp(4), ui.dp(10)));
        undoLine(page.content);
        ScreenReader.focus(help);
        TextView next = ui.text(16, ui.onAccent, Ui.MEDIUM);
        next.setText(R.string.next);
        next.setGravity(Gravity.CENTER);
        next.setMinHeight(ui.dp(56));
        next.setBackground(ui.ripple(ui.round(ui.accent, 18), 18));
        next.setOnClickListener(Ui.once(v -> goOn()));
        page.footer().addView(next, Page.full());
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

    private void showProgress() {
        page.title.setText(progressTitle());
        setTitle(R.string.review);
    }

    /** "12 left · 2 again": the cards still to answer in this session (the card shown included), and how many of them came back after Again. */
    private String progressTitle() {
        int again = 0;
        for (Notebook.Card c : queue) if (missed.containsKey(c.key())) again++;
        return again > 0 ? getString(R.string.review_left_again, queue.size(), again) : getString(R.string.review_left, queue.size());
    }

    /** The due time of each card as this screen last left it: a change means the card was answered elsewhere. */
    private final java.util.Map<String, Long> dueHere = new java.util.HashMap<>();

    /**
     * The words of this session that are not due yet (Extra practice): an answer to one is counted as practice and
     * leaves its schedule alone. Four right answers in one evening would else send a word days away.
     */
    private final java.util.Set<String> extra = new java.util.HashSet<>();

    /** An answer that Undo (top bar) can take back. */
    private static final class Last {
        final Notebook.Card card;
        final int answer;
        /** What the answer changed in the notebook; null for extra practice. */
        final Notebook.Answered answered;
        /** Whether the word joined the session's missed words with this answer. */
        final boolean newMiss;
        final long at;
        /** Takes the mistakes counted for this answer out of My mistakes and the plural drill. */
        final List<Runnable> takeBack;

        Last(Notebook.Card card, int answer, Notebook.Answered answered, boolean newMiss, long at, List<Runnable> takeBack) {
            this.card = card;
            this.answer = answer;
            this.answered = answered;
            this.newMiss = newMiss;
            this.at = at;
            this.takeBack = takeBack;
        }
    }

    private Last last;
    private ImageButton undoButton;

    /** The same in words, on the page ({@link #undoLine}). */
    private TextView undoText;

    private void noUndo() {
        last = null;
        if (undoText != null) undoText.setVisibility(View.GONE);
        if (undoButton != null) undoButton.setVisibility(View.GONE);
    }

    /** The last answer is taken back (a tap on the wrong button) and its card asked again. */
    private void undo() {
        Last l = last;
        noUndo();
        if (l == null) return;
        if (l.answered != null) {
            if (!nb.undoAnswer(l.answered)) return;         // answered on the widget since: that answer stands
        } else nb.undoPracticed(l.answer != Notebook.AGAIN, l.at);
        for (Runnable r : l.takeBack) r.run();
        for (Runnable r : takeBack) r.run();               // of the card now on screen, answered but not yet graded
        takeBack = new ArrayList<>();
        Notebook.Card c = l.card;
        dueHere.put(c.key(), c.due);
        if (l.answer == Notebook.AGAIN) {
            queue.remove(c);                                // the one put at the end
            if (l.newMiss) missed.remove(c.key());
        } else done--;
        queue.add(0, c);
        Speech.stop();
        hideKeyboard(page.content);
        front();
        page.content.announceForAccessibility(getString(R.string.review_undone));
    }

    /**
     * The answer the app gave the card on screen (typed, said: its mistake is counted at once), not confirmed yet
     * with a button; {@link #SELF}: none.
     */
    private int judged = SELF;

    /** Left with Back while a judged answer is on screen: it counts as judged, as its mistake did. */
    @Override public void finish() {
        if (judged != SELF && !onFront && !queue.isEmpty()) {
            Notebook.Card c = queue.get(0);
            Long was = dueHere.get(c.key());
            long now = System.currentTimeMillis();
            if (extra.contains(c.key())) nb.practiced(judged != Notebook.AGAIN, now);
            else if (was == null || was == c.due) nb.answer(c, judged, now);
            judged = SELF;
        }
        super.finish();
    }

    private void answer(int a) {
        judged = SELF;
        Notebook.Card c = queue.remove(0);
        long now = System.currentTimeMillis();
        boolean again = a == Notebook.AGAIN, newMiss = again && !missed.containsKey(c.key());
        Long was = dueHere.get(c.key());
        if (extra.contains(c.key())) {
            nb.practiced(!again, now);
            last = new Last(c, a, null, newMiss, now, takeBack);
        } else if (was == null || was == c.due) {
            last = new Last(c, a, nb.answer(c, a, now), newMiss, now, takeBack);
        } else last = null;                            // answered on the Word card widget meanwhile: not graded twice
        takeBack = new ArrayList<>();                  // the next card's
        undoButton.setVisibility(last == null ? View.GONE : View.VISIBLE);
        dueHere.put(c.key(), c.due);
        if (again) {
            queue.add(c);                              // once more in this session
            missed.put(c.key(), c);                    // and in the summary at its end
        }
        else done++;
        if (again && Notebook.hard(c) && helped.add(c.key())) {
            hardHelp(c);
            return;
        }
        goOn();
    }
}
