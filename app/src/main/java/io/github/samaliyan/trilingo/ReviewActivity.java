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
        // the word lists decide which recent words are real words: loaded first (at once when already loaded)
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
        List<Lookup> rec = allRecent();
        List<String[]> opts = new ArrayList<>();       // scope, label
        opts.add(new String[]{"", getString(R.string.review_all, nb.due(null, null, rec, now, Integer.MAX_VALUE).size())});
        int langs = 0;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            int n = nb.due(null, l, rec, now, Integer.MAX_VALUE).size();
            if (n > 0) langs++;
            if (n > 0 || scope().equals("lang:" + l.code)) opts.add(new String[]{"lang:" + l.code, l.label + " · " + n});
        }
        int folders = 0;
        for (String f : nb.folders()) {
            int n = nb.due(f, null, null, now, Integer.MAX_VALUE).size();
            if (n > 0) folders++;
            if (n > 0 || scope().equals("folder:" + f)) opts.add(new String[]{"folder:" + f, f + " · " + n});
        }
        if (langs < 2 && folders == 0 && scope().isEmpty()) return null;      // nothing to choose
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        String cur = scope();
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
        queue.addAll(nb.due(folder(), lang(), recent(), anyway ? Long.MAX_VALUE : now, SESSION));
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
        h.setText(getResources().getQuantityString(R.plurals.learned_n, nb.learned(), nb.learned()));
        h.setGravity(Gravity.CENTER);
        h.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0);
        c.addView(h, Page.full());
        View grammar = grammarCard();
        if (grammar != null) c.addView(grammar, Page.full(ui.dp(24), 0));
        if (nb.due(folder(), lang(), recent(), Long.MAX_VALUE, 1).isEmpty()) {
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
                || !scope().isEmpty()) return null;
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
        if (c.lang == Lang.DE && n != null && Character.isUpperCase(c.word.charAt(0))) {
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

    private void front() {
        Notebook.Card c = queue.get(0);
        LinearLayout content = page.content;
        content.removeAllViews();
        // the choice of words before the first card of a session
        View scopes = done == 0 ? scopeRow() : null;
        if (scopes != null) content.addView(scopes, Page.full(0, ui.dp(4)));
        View front = card(c);
        content.addView(front, Page.full(ui.dp(8), 0));
        Feel.appear(front);
        TextView hint = ui.text(14, ui.sub, Ui.REGULAR);
        hint.setText(R.string.review_think);
        hint.setGravity(Gravity.CENTER);
        content.addView(hint, Page.full(ui.dp(16), 0));
        TextView show = ui.pill(getString(R.string.show_answer), true);
        show.setOnClickListener(v -> back());
        content.addView(show, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(52)));
        ((LinearLayout.LayoutParams) show.getLayoutParams()).topMargin = ui.dp(20);
    }

    private void back() {
        Notebook.Card c = queue.get(0);
        LinearLayout content = page.content;
        content.removeAllViews();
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
        content.addView(box, Page.full(ui.dp(8), 0));
        flip(box);
        if (Speech.has(c.lang)) speak(c);       // said by itself only when there is a voice

        TextView q = ui.text(14, ui.sub, Ui.REGULAR);
        q.setText(R.string.review_how);
        q.setGravity(Gravity.CENTER);
        content.addView(q, Page.full(ui.dp(18), ui.dp(8)));
        String[] when = Notebook.preview(c);
        int[] names = {R.string.again, R.string.good, R.string.easy};
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < 3; i++) {
            final int answer = i;
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setMinimumHeight(ui.dp(64));
            boolean main = i == 1;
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
        if (queue.isEmpty()) empty();
        else front();
    }
}
