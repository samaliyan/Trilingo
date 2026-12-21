package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The Practice tab: every way to practise in one list — review of the saved words, listening and writing,
 * the word drills of the plan (and German plurals), graded stories with the word-order and listening drills,
 * situation phrases and the official-letter explainer, the grammar drills, Find the mistake, Check a sentence, My mistakes, and the
 * grammar reference. Practices that have a language start in the language being learned (the profile).
 */
public final class PracticeHubActivity extends Activity {
    private Ui ui;
    private Page page;
    private Store store;
    private int themeAtStart, scaleAtStart;
    /** Saved words due ({@link #countDue}); -1 while not known yet. */
    private int dueCount = -1;
    /** Counts the counts asked for: only the newest one's answer is shown. */
    private int dueGen;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        themeAtStart = store.look();             // the light/dark choice and the style
        scaleAtStart = store.textScale();
        page = new Page(this, ui, getString(R.string.tab_practice));
        page.showBack(false);
        page.root.addView(new TabBar(this, ui, TabBar.PRACTICE));
        // (drawn in onResume, which follows) the number of saved words due needs the word lists, loaded once
        // per process: counted again once they are
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (!isDestroyed()) countDue();
        }));
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.look() != themeAtStart || store.textScale() != scaleAtStart) {
            recreate();
            return;
        }
        build();                    // the profile may have changed in Me
        countDue();                 // and the count (a review done): counted once each time the tab comes back
        DataNotice.onResume(this, ui);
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
        int scrollY = page.scroll.getScrollY();
        LinearLayout c = page.content;
        c.removeAllViews();
        Lang lang = store.learning();

        // words
        c.addView(header(getString(R.string.hub_words)), Page.full(ui.dp(4), ui.dp(6)));
        int due = Math.max(0, dueCount);
        LinearLayout review = row(Icons.Kind.CARDS, due > 0 ? getString(R.string.review_n, due) : getString(R.string.review),
                getString(due > 0 ? R.string.hub_review_note : R.string.hub_review_none));
        review.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ReviewActivity.class))));
        add(c, review);
        LinearLayout listen = row(Icons.Kind.EAR, getString(R.string.listen_write), getString(R.string.hub_listen_note));
        listen.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, DictationActivity.class))));
        add(c, listen);
        if (lang == Lang.DE) {
            LinearLayout articles = row(Icons.Kind.TABLE, getString(R.string.practice_article), getString(R.string.learn_drill_articles));
            articles.setOnClickListener(Ui.once(v -> drill(Course.ARTICLE)));
            add(c, articles);
        }
        if (lang == Lang.DE) {
            LinearLayout plurals = row(Icons.Kind.CARDS, getString(R.string.plurals), getString(R.string.hub_plurals_note));
            plurals.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, PluralActivity.class))));
            add(c, plurals);
        }
        LinearLayout verbs = row(Icons.Kind.PEN, getString(R.string.practice_verbs), getString(R.string.learn_drill_verbs));
        verbs.setOnClickListener(Ui.once(v -> drill(Course.FORM)));
        add(c, verbs);
        LinearLayout say = row(Icons.Kind.MIC, getString(R.string.practice_say), getString(R.string.learn_drill_speaking));
        say.setOnClickListener(Ui.once(v -> drill(Course.SPEAKING)));
        add(c, say);
        LinearLayout shadow = row(Icons.Kind.EAR, getString(R.string.shadow_title), getString(R.string.shadow_tile_note));
        shadow.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ShadowingActivity.class))));
        add(c, shadow);
        LinearLayout talk = row(Icons.Kind.BUBBLE, getString(R.string.dialogue_title), getString(R.string.hub_dialogue_note));
        talk.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, DialogueActivity.class))));
        add(c, talk);

        // reading and listening: graded stories, and drills on their sentences and the phrases
        c.addView(header(getString(R.string.hub_reading)), Page.full(ui.dp(14), ui.dp(6)));
        LinearLayout stories = row(Icons.Kind.BOOK, getString(R.string.stories), getString(R.string.hub_stories_note, lang.label));
        stories.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, StoriesActivity.class))));
        add(c, stories);
        LinearLayout reader = row(Icons.Kind.GLOBE, getString(R.string.reader_tile), getString(R.string.reader_tile_note));
        reader.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ReaderActivity.class))));
        add(c, reader);
        LinearLayout order = row(Icons.Kind.LIST, getString(R.string.word_order), getString(R.string.hub_order_note));
        order.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, SentenceDrillActivity.class)
                .putExtra(SentenceDrillActivity.EXTRA_MODE, SentenceDrillActivity.MODE_ORDER))));
        add(c, order);
        LinearLayout hear = row(Icons.Kind.EAR, getString(R.string.listening), getString(R.string.hub_listening_note));
        hear.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, SentenceDrillActivity.class)
                .putExtra(SentenceDrillActivity.EXTRA_MODE, SentenceDrillActivity.MODE_LISTEN))));
        add(c, hear);
        LinearLayout sounds = row(Icons.Kind.EAR, getString(R.string.sounds_title), getString(R.string.hub_sounds_note));
        sounds.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, SoundPairsActivity.class))));
        add(c, sounds);

        // everyday life: ready sentences for situations, and official letters explained
        c.addView(header(getString(R.string.hub_everyday)), Page.full(ui.dp(14), ui.dp(6)));
        LinearLayout phrases = row(Icons.Kind.BUBBLE, getString(R.string.phrases), getString(R.string.hub_phrases_note));
        phrases.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, PhrasesActivity.class))));
        add(c, phrases);
        LinearLayout letter = row(Icons.Kind.EXAMPLES, getString(R.string.letter_title), getString(R.string.hub_letter_note));
        letter.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, LetterActivity.class))));
        add(c, letter);

        // grammar (the same screens the Grammar reference opens, in the language being learned)
        c.addView(header(getString(R.string.hub_grammar)), Page.full(ui.dp(14), ui.dp(6)));
        LinearLayout drills = row(Icons.Kind.PEN, getString(R.string.hub_drills), getString(R.string.hub_drills_note, lang.label));
        drills.setOnClickListener(v -> grammarDrills(lang));
        add(c, drills);
        LinearLayout find = row(Icons.Kind.CHECK, getString(R.string.find_mistake), getString(R.string.hub_find_mistake_note));
        find.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, PracticeActivity.class)
                .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_MISTAKES)
                .putExtra(PracticeActivity.EXTRA_LANG, lang.code))));
        add(c, find);
        LinearLayout check = row(Icons.Kind.TABLE, getString(R.string.check_sentence), getString(R.string.hub_check_note));
        check.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, CheckActivity.class))));
        add(c, check);
        LinearLayout writing = row(Icons.Kind.PEN, getString(R.string.writing_title), getString(R.string.hub_writing_note));
        writing.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, WritingActivity.class))));
        add(c, writing);
        LinearLayout mistakes = row(Icons.Kind.LIST, getString(R.string.gx_mistakes), getString(R.string.hub_mistakes_note));
        mistakes.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, MistakesActivity.class))));
        add(c, mistakes);
        LinearLayout reference = row(Icons.Kind.BOOK, getString(R.string.hub_reference), getString(R.string.hub_reference_note));
        reference.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, GrammarActivity.class))));
        add(c, reference);
        page.scroll.post(() -> page.scroll.scrollTo(0, scrollY));
    }

    /**
     * Counts the saved words due now (and recent words, when Review takes them too), as on the Review screen,
     * and draws the tab again when the count changed. Telling the recent words from sentences (word lists, for
     * hundreds of lookups) is done in the background; the count itself on the main thread, where the notebook
     * is changed.
     */
    private void countDue() {
        int gen = ++dueGen;
        boolean withRecent = store.reviewRecent() && Lexicon.dict(Lang.DE) != null;
        List<Lookup> history = withRecent ? new java.util.ArrayList<>(Store.history(this).items()) : null;
        Net.run(() -> history == null ? null : Notebook.reviewable(history, Lexicon.resolver()::isWord), (recent, err) -> {
            if (isFinishing() || isDestroyed() || gen != dueGen) return;
            int n = Store.notebook(this).due(null, err != null ? null : recent, System.currentTimeMillis(), Integer.MAX_VALUE).size();
            if (n == dueCount) return;
            dueCount = n;
            build();
        });
    }

    /** A word drill of the plan (Learn) in the language being learned: articles, verb forms or saying. */
    private void drill(int skill) {
        startActivity(new Intent(this, LearnActivity.class).putExtra(LearnActivity.EXTRA_DRILL, skill));
    }

    /** Grammar drills up to a level, as the Grammar screen's Practice. */
    private void grammarDrills(Lang lang) {
        String[] levels = new String[Grammar.LEVELS.length];
        for (int j = 0; j < levels.length; j++)
            levels[j] = getString(R.string.up_to_level, Grammar.LEVELS[j]) + "  ·  " + Grammar.levelName(Grammar.LEVELS[j], store.explainLang());
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.practice_which)
                .setItems(levels, (d, j) -> startActivity(new Intent(this, PracticeActivity.class)
                        .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_PRACTICE)
                        .putExtra(PracticeActivity.EXTRA_LANG, lang.code)
                        .putExtra(PracticeActivity.EXTRA_LEVEL, Grammar.LEVELS[j])))
                .show();
    }

    private void add(LinearLayout c, View row) {
        c.addView(row, Page.full(0, ui.dp(8)));
    }

    private TextView header(String text) {
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(text);
        h.setPadding(ui.dp(4), 0, 0, 0);
        return h;
    }

    /** A row as in Learn: icon, title, a short note; at least 60 dp tall. */
    private LinearLayout row(Icons.Kind icon, String title, String note) {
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
        TextView t = ui.line(16, ui.text, Ui.MEDIUM);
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
        return r;
    }
}
