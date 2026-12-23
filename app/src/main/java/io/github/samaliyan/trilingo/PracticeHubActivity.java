package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The Practice tab. On top, Today: the words and grammar questions due, with one button to start (or "All
 * caught up" and when the next ones come). Then My mistakes with their number. Then the drills as tiles in
 * four groups: words, listening and speaking, reading and writing, grammar. Last, the tools that are not
 * drills (your own texts, phrases, letters). Practices that have a language start in the language being
 * learned (the profile).
 */
public final class PracticeHubActivity extends Activity implements DueCount.Listener {
    private Ui ui;
    private Page page;
    private Store store;
    private int themeAtStart, scaleAtStart;
    /** My mistakes: words of the language learned and grammar questions; -1 while not read yet. */
    private int wordMistakes = -1, grammarMistakes = -1;
    /** Whether the phone has a speech recogniser (asked once): without one, Say it is left out. */
    private Boolean canHear;
    /** Where the Today card and the My mistakes row are: drawn again alone when their numbers change. */
    private android.widget.FrameLayout todayBox, mistakesBox;
    /** The numbers the Today card shows (to draw it again only when they change). */
    private int shownWords = -2, shownGrammar = -2, shownAll = -2;
    private boolean resumed;
    private ScrollPlace place;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        themeAtStart = store.look();             // the light/dark choice and the style
        scaleAtStart = store.textScale();
        page = new Page(this, ui, getString(R.string.tab_practice));
        boolean over = TabBar.overAnother(getIntent());         // above a test: Back leads there, no tab bar
        place = new ScrollPlace(page, saved);
        page.showBack(over);
        if (!over) page.root.addView(new TabBar(this, ui, TabBar.PRACTICE));
        DueCount.listen(this);      // (drawn and counted in onResume, which follows)
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.look() != themeAtStart || store.textScale() != scaleAtStart) {
            recreate();
            return;
        }
        resumed = true;
        build();                    // the profile may have changed in Me
        // the counts (a review done) are counted again by the tab bar as the screen comes to the front
        countMistakes();
        DataNotice.onResume(this, ui);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        place.save(out);
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
    }

    /** A new count: the Today card alone is drawn again, when its numbers changed (and only while on the screen). */
    @Override public void dueCounted() {
        if (!resumed || isFinishing() || isDestroyed() || todayBox == null) return;
        if (DueCount.words() == shownWords && DueCount.grammar() == shownGrammar && DueCount.wordsAll() == shownAll) return;
        todayBox.removeAllViews();
        todayBox.addView(today());
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        DataNotice.onActivityResult(this, request, result, data);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (TabBar.openedAsTab(this)) {
            TabBar.open(this, TabBar.TRANSLATE);       // this tab stays as it is; Translate comes to the front
            return;
        }
        super.onBackPressed();
    }

    private void build() {
        place.keep();
        LinearLayout c = page.content;
        c.removeAllViews();
        Lang lang = store.learning();

        todayBox = new android.widget.FrameLayout(this);
        todayBox.addView(today());
        c.addView(todayBox, Page.full(ui.dp(4), ui.dp(10)));
        mistakesBox = new android.widget.FrameLayout(this);
        mistakesBox.addView(mistakesRow());
        c.addView(mistakesBox, Page.full(0, ui.dp(4)));

        // words
        List<View> words = new ArrayList<>();
        if (lang == Lang.DE) {
            words.add(tile(Icons.Kind.TABLE, getString(R.string.practice_article), getString(R.string.tile_articles_note),
                    v -> drill(Course.ARTICLE)));
            words.add(tile(Icons.Kind.FAMILY, getString(R.string.plurals), getString(R.string.tile_plurals_note),
                    v -> open(PluralActivity.class)));
        }
        words.add(tile(Icons.Kind.SORT, getString(R.string.practice_verbs), getString(R.string.tile_verbs_note),
                v -> drill(Course.FORM)));
        words.add(tile(Icons.Kind.PEN, getString(R.string.listen_write), getString(R.string.tile_listen_write_note),
                v -> open(DictationActivity.class)));
        group(c, R.string.hub_words, words);

        // listening and speaking
        List<View> ears = new ArrayList<>();
        ears.add(tile(Icons.Kind.EAR, getString(R.string.listening), getString(R.string.tile_listening_note),
                v -> startActivity(new Intent(this, SentenceDrillActivity.class)
                        .putExtra(SentenceDrillActivity.EXTRA_MODE, SentenceDrillActivity.MODE_LISTEN))));
        ears.add(tile(Icons.Kind.PLAY, getString(R.string.sounds_title), getString(R.string.tile_sounds_note),
                v -> open(SoundPairsActivity.class)));
        if (canHear())
            ears.add(tile(Icons.Kind.MIC, getString(R.string.practice_say), getString(R.string.tile_say_note),
                    v -> drill(Course.SPEAKING)));
        ears.add(tile(Icons.Kind.SPEAK, getString(R.string.shadow_title), getString(R.string.tile_shadow_note),
                v -> open(ShadowingActivity.class)));
        ears.add(tile(Icons.Kind.BUBBLE, getString(R.string.dialogue_title), getString(R.string.tile_dialogue_note),
                v -> open(DialogueActivity.class)));
        ears.add(tile(Icons.Kind.PERSON, getString(R.string.phrases), getString(R.string.tile_phrases_note),
                v -> open(PhrasesActivity.class)));
        group(c, R.string.hub_listen_speak, ears);

        // reading and writing
        List<View> reading = new ArrayList<>();
        reading.add(tile(Icons.Kind.GLOBE, getString(R.string.reader_tile), getString(R.string.tile_reader_note),
                v -> open(ReaderActivity.class)));
        reading.add(tile(Icons.Kind.BOOK, getString(R.string.stories), getString(R.string.tile_stories_note),
                v -> open(StoriesActivity.class)));
        reading.add(tile(Icons.Kind.LIST, getString(R.string.word_order), getString(R.string.tile_order_note),
                v -> startActivity(new Intent(this, SentenceDrillActivity.class)
                        .putExtra(SentenceDrillActivity.EXTRA_MODE, SentenceDrillActivity.MODE_ORDER))));
        reading.add(tile(Icons.Kind.EXAMPLES, getString(R.string.writing_title), getString(R.string.tile_writing_note),
                v -> open(WritingActivity.class)));
        reading.add(tile(Icons.Kind.PROOF, getString(R.string.check_sentence), getString(R.string.tile_check_note),
                v -> open(CheckActivity.class)));
        reading.add(tile(Icons.Kind.SHARE, getString(R.string.letter_title), getString(R.string.tile_letter_note),
                v -> open(LetterActivity.class)));
        group(c, R.string.hub_read_write, reading);

        // grammar (the same screens the Grammar reference opens, in the language being learned)
        List<View> grammar = new ArrayList<>();
        grammar.add(tile(Icons.Kind.CARDS, getString(R.string.hub_drills), getString(R.string.tile_drills_note, myLevel(lang)),
                v -> startActivity(new Intent(this, PracticeActivity.class)
                        .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_PRACTICE)
                        .putExtra(PracticeActivity.EXTRA_LANG, lang.code)
                        .putExtra(PracticeActivity.EXTRA_LEVEL, myLevel(lang)))));
        grammar.add(tile(Icons.Kind.CHECK, getString(R.string.find_mistake), getString(R.string.hub_find_mistake_note),
                v -> startActivity(new Intent(this, PracticeActivity.class)
                        .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_MISTAKES)
                        .putExtra(PracticeActivity.EXTRA_LANG, lang.code)
                        .putExtra(PracticeActivity.EXTRA_LEVEL, myLevel(lang)))));
        grammar.add(tile(Icons.Kind.FOLDER, getString(R.string.hub_reference), getString(R.string.tile_reference_note),
                v -> open(GrammarActivity.class)));
        group(c, R.string.hub_grammar, grammar);

        // the exam practice (German only)
        if (lang == Lang.DE) add(c, row(Icons.Kind.CHECK, getString(R.string.exam_title), getString(R.string.exam_entry_note), v -> open(ExamActivity.class)));
    }

    /**
     * Today: "16 words to review · 3 grammar questions" and Start review (the grammar questions follow at the
     * end of the review); only grammar: its questions at once, and Extra practice. Nothing due: "All caught up",
     * when the next words come, and Extra practice (words not due yet) when there are words at all. The chosen
     * scope (one language or folder) has nothing left while other words are due: "Review all words · 12".
     */
    private View today() {
        int words = DueCount.words(), grammar = Math.max(0, DueCount.grammar()), all = DueCount.wordsAll();
        shownWords = words;
        shownGrammar = DueCount.grammar();
        shownAll = all;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.accentSoft, 22));
        box.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(18));
        TextView head = ui.lines(2, 13, ui.accent, Ui.MEDIUM);
        head.setText(R.string.hub_today);
        box.addView(head);
        TextView big = ui.text(22, ui.text, Ui.MEDIUM);
        Ui.heading(big);
        box.addView(big, Page.full(ui.dp(4), 0));
        if (words < 0) {
            big.setText(R.string.hub_counting);
            return box;
        }
        Notebook nb = Store.notebook(this);
        String sc = ReviewActivity.savedScope(store, nb);
        String folder = ReviewActivity.scopeFolder(sc);
        Lang in = ReviewActivity.scopeLang(sc);
        List<Lookup> recent = ReviewActivity.recentFor(sc, DueCount.recent());
        // words to practise at all in the scope Review opens with (Extra practice), recent words included as there
        boolean any = !nb.due(folder, in, recent, Long.MAX_VALUE, 1).isEmpty();
        if (words + grammar > 0) {
            List<String> parts = new ArrayList<>();
            if (words > 0) parts.add(getResources().getQuantityString(R.plurals.hub_due_words, words, words));
            if (grammar > 0) parts.add(getResources().getQuantityString(R.plurals.hub_due_grammar, grammar, grammar));
            big.setText(TextUtils.join(" · ", parts));
            TextView go = ui.pill(getString(words > 0 ? R.string.hub_today_start : R.string.hub_today_grammar), true);
            go.setOnClickListener(Ui.once(v -> open(words > 0 ? ReviewActivity.class : GrammarReviewActivity.class)));
            go.setMinHeight(ui.dp(52));
            box.addView(go, Page.full(ui.dp(14), 0));
            if (words == 0) secondWay(box, all, any);
            return box;
        }
        big.setText(R.string.hub_caught_up);
        // the forecast of the scope; with no word in it, how words come to Review, unless words elsewhere are
        // due (then "Review all words" below says it, and "save words" would read as if there were none)
        if (any || all <= 0) {
            TextView note = ui.text(14, ui.sub, Ui.REGULAR);
            if (any) note.setText(ReviewActivity.nextText(this, nb.forecast(folder, in, recent, System.currentTimeMillis(), 7)));
            else note.setText(R.string.hub_review_none);
            note.setLineSpacing(0, 1.2f);
            box.addView(note, Page.full(ui.dp(4), 0));
        }
        secondWay(box, all, any);
        return box;
    }

    /**
     * The other way into Review when the chosen scope has no word due: all words, when some are due there (the
     * scope goes back to All, which Review shows), else Extra practice when there are words at all.
     */
    private void secondWay(LinearLayout box, int all, boolean any) {
        if (all > 0) {
            TextView rest = ui.pill(getString(R.string.hub_review_all, all), false);
            rest.setOnClickListener(Ui.once(v -> {
                store.setReviewScope("");
                open(ReviewActivity.class);
            }));
            box.addView(rest, Page.full(ui.dp(10), 0));
        } else if (any) {
            TextView extra = ui.pill(getString(R.string.review_extra), false);
            extra.setContentDescription(getString(R.string.review_extra_desc));
            extra.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ReviewActivity.class)
                    .putExtra(ReviewActivity.EXTRA_ANYWAY, true))));
            box.addView(extra, Page.full(ui.dp(10), 0));
        }
    }

    /** My mistakes: "12 words · 3 grammar", or nothing to fix. */
    private View mistakesRow() {
        String note;
        if (wordMistakes < 0) note = getString(R.string.hub_mistakes_note);
        else if (wordMistakes + grammarMistakes == 0) note = getString(R.string.hub_mistakes_none);
        else {
            List<String> parts = new ArrayList<>();
            if (wordMistakes > 0) parts.add(getResources().getQuantityString(R.plurals.words_n, wordMistakes, wordMistakes));
            if (grammarMistakes > 0)
                parts.add(getResources().getQuantityString(R.plurals.hub_due_grammar, grammarMistakes, grammarMistakes));
            note = TextUtils.join(" · ", parts);
        }
        return row(Icons.Kind.MISTAKE, getString(R.string.gx_mistakes), note, v -> open(MistakesActivity.class));
    }

    /**
     * Reads the course away from the screen's thread (the first time in a process it comes from the disk), then
     * counts the mistakes on the main thread, where the course is changed.
     */
    private void countMistakes() {
        android.content.Context app = getApplicationContext();
        Net.run(() -> Store.course(app), (course, err) -> {
            if (isFinishing() || isDestroyed() || course == null) return;
            Lang lang = store.learning();
            int w = course.weak(lang).size(), g = Store.grammarProgress(this).mistakeCount();
            String level = Profile.level(this, lang);              // the course is read now: no wait for the disk
            boolean newLevel = !level.equals(levelFor(lang));
            if (w == wordMistakes && g == grammarMistakes && !newLevel) return;
            wordMistakes = w;
            grammarMistakes = g;
            levels.put(lang, level);
            if (newLevel || mistakesBox == null) build();       // the grammar drills' tile names the level
            else {
                mistakesBox.removeAllViews();
                mistakesBox.addView(mistakesRow());
            }
        });
    }

    /** The learner's level in each language, as Learn has it ({@link Profile#level}), once the course is read. */
    private final java.util.Map<Lang, String> levels = new java.util.EnumMap<>(Lang.class);

    private String levelFor(Lang lang) {
        return levels.get(lang);
    }

    /** The learner's level in {@code lang} (the grammar drills start there; they can change it there). */
    private String myLevel(Lang lang) {
        String l = levels.get(lang);
        return l != null ? l : store.myLevel(lang);
    }

    private boolean canHear() {
        if (canHear == null)
            canHear = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(getPackageManager()) != null;
        return canHear;
    }

    private void open(Class<?> screen) {
        startActivity(new Intent(this, screen));
    }

    /** A word drill of the plan (Learn) in the language being learned: articles, verb forms or saying. */
    private void drill(int skill) {
        startActivity(new Intent(this, LearnActivity.class).putExtra(LearnActivity.EXTRA_DRILL, skill));
    }

    /** A row of its own width between the groups. */
    private void add(LinearLayout c, View row) {
        c.addView(row, Page.full(ui.dp(8), ui.dp(8)));
    }

    private TextView header(String text) {
        TextView h = ui.lines(2, 13, ui.accent, Ui.MEDIUM);
        h.setText(text);
        h.setPadding(ui.dp(4), 0, 0, 0);
        Ui.heading(h);
        return h;
    }

    /** A group: its name, then its tiles side by side (two on a phone, three on a wide screen, one on a narrow one). */
    private void group(LinearLayout c, int name, List<View> tiles) {
        c.addView(header(getString(name)), Page.full(ui.dp(18), ui.dp(6)));
        int width = getResources().getConfiguration().screenWidthDp;
        int cols = width >= 600 ? 3 : width >= 340 ? 2 : 1;
        for (int i = 0; i < tiles.size(); i += cols) {
            LinearLayout r = new LinearLayout(this);
            for (int k = 0; k < cols; k++) {
                View t = i + k < tiles.size() ? tiles.get(i + k) : new View(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
                if (k > 0) lp.leftMargin = ui.dp(10);
                r.addView(t, lp);
            }
            c.addView(r, Page.full(0, ui.dp(10)));
        }
    }

    /** A drill as a tile: its icon beside its name, and a short note under them (three lines; whole with a large font). */
    private View tile(Icons.Kind icon, String title, String note, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        t.setPadding(ui.dp(14), ui.dp(12), ui.dp(12), ui.dp(14));
        t.setMinimumHeight(ui.dp(84));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView i = new ImageView(this);
        i.setImageDrawable(Icons.of(icon, ui.accent));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        head.addView(i, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        TextView name = ui.text(15, ui.text, Ui.MEDIUM);
        name.setText(title);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        np.setMarginStart(ui.dp(10));
        head.addView(name, np);
        t.addView(head, Page.full());
        TextView n = ui.text(12, ui.sub, Ui.REGULAR);
        n.setText(note);
        n.setMaxLines(getResources().getConfiguration().fontScale > 1.2f ? 8 : 3);
        n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n, Page.full(ui.dp(6), 0));
        t.setContentDescription(title + ". " + note);
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(Ui.once(click));
        return t;
    }

    /** A row: icon, title, a short note; at least 60 dp tall. */
    private LinearLayout row(Icons.Kind icon, String title, String note, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        r.setMinimumHeight(ui.dp(60));
        ImageView i = new ImageView(this);
        i.setImageDrawable(Icons.of(icon, ui.accent));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        t.setText(title);
        texts.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(note);
        texts.addView(n);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        r.addView(texts, tp);
        r.setContentDescription(title + ". " + note);
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(Ui.once(click));
        return r;
    }
}
