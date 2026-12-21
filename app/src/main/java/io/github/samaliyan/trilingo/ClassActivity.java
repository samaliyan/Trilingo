package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "My class": the study plan of the learner's course book ("Starten wir! A1", {@link ClassBook}). First the list of
 * its Lektionen (all open) with each one's progress and "Continue with Lektion N"; then a Lektion's page: what to
 * do before and after class, its grammar lessons, its words by theme (save one, "Learn these words", "Quiz me"),
 * its conversations and stories, word groups and writing tasks (checked as the grammar's "Now you" is); and a
 * short quiz over its words. The plan and the data files are read in the background; the page is drawn again
 * when the learner comes back from a lesson. {@link #homeCard} is the "Lektion N — continue" card of Home.
 */
public final class ClassActivity extends Activity {
    /** The Lektion to open (its number); none: the list. */
    static final String EXTRA_LEKTION = "lektion";

    // ------------------------------------------------------------------ the plan (read once per process)

    private static List<ClassBook.Lektion> book;
    private static boolean reading;
    private static final List<Runnable> WAITING = new ArrayList<>();

    /**
     * Reads the plan in the background once (and the data files the screen uses: the course, the saved words,
     * the grammar progress, the writing drafts), then waits for the dictionaries and the conversations;
     * {@code done} runs on the main thread when all are there. A plan that could not be read is not kept: the
     * next call ("Try again", the screen opened again) reads it again.
     */
    private static void load(Context c, Runnable done) {
        Context app = c.getApplicationContext();
        Runnable then = () -> Lexicon.load(app, () -> new Handler(Looper.getMainLooper()).post(() -> Content.load(app, done)));
        synchronized (ClassActivity.class) {
            if (book == null) {
                WAITING.add(then);
                if (reading) return;
                reading = true;
                new Thread(() -> {
                    List<ClassBook.Lektion> got = null;
                    try (InputStream in = app.getAssets().open(ClassBook.FILE)) {
                        got = Collections.unmodifiableList(new ArrayList<>(ClassBook.read(in).lektionen));
                    } catch (java.io.IOException | RuntimeException ignored) {
                        // null: the screen says the plan could not be read, and offers to try again
                    }
                    try {
                        Store.notebook(app);
                        Store.course(app);
                        Store.grammarProgress(app);
                        Store.writing(app);
                    } catch (RuntimeException ignored) {
                        // a file that cannot be read starts empty (each class keeps a damaged file aside)
                    }
                    List<Runnable> run;
                    synchronized (ClassActivity.class) {
                        book = got;
                        reading = false;
                        run = new ArrayList<>(WAITING);
                        WAITING.clear();
                    }
                    for (Runnable r : run) r.run();
                }, "class").start();
                return;
            }
        }
        then.run();
    }

    // ------------------------------------------------------------------ the screen

    private Ui ui;
    private Page page;
    private Store store;
    private Notebook nb;
    private Course course;
    private GrammarProgress gp;
    private WritingLog log;
    private Lang explain;
    private boolean ready;
    /** The Lektion shown (0: the list). */
    private int shown;
    /** Counts the loads: an older answer does not draw. */
    private int gen;
    private int themeAtStart, scaleAtStart;
    /** Themes whose words are all shown ("Show all"). */
    private final Set<String> openThemes = new HashSet<>();
    /** Where the Lektion page's sections start (to scroll to them from Before / After class). */
    private View wordsAt, writingAt;
    /**
     * Where the list was scrolled to when a Lektion was opened, and the Lektion page when its quiz started: Back
     * returns there. {@code restoreY}: the place to draw at first after a turn (-1: none).
     */
    private int listY, lektionY, restoreY = -1;
    /** What the page shown was drawn from ({@link #drawnFrom}): back from another screen, drawn again only if it changed. */
    private String drawnState;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saveDraft = () -> {
        if (log != null) log.save();
    };
    /** The text of each writing task checked last, and what the check found (null: offline, nothing found). */
    private final Map<String, String> checkedText = new HashMap<>();
    private final Map<String, SentenceCheck.Checked> checkedResult = new HashMap<>();
    /** Counts each writing task's checks and changes: an older check's answer does not draw. */
    private final Map<String, Integer> checkGen = new HashMap<>();

    // Quiz me: running, its questions (from the seed), where it is, the answer chosen (-1 none yet), the misses
    private boolean quizOn;
    private long quizSeed;
    private int quizAt, quizRight, quizChosen = -1;
    private ArrayList<Integer> quizMissed = new ArrayList<>();
    private List<ClassPlan.Question> quiz;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        explain = store.explainLang();
        themeAtStart = store.theme();
        scaleAtStart = store.textScale();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        page = new Page(this, ui, getString(R.string.class_title));
        page.root.addView(buildUndoBar());              // "Removed from your words · Undo" after a star is tapped off
        if (saved != null) {
            shown = saved.getInt("shown", 0);
            quizOn = saved.getBoolean("quizOn");
            quizSeed = saved.getLong("quizSeed");
            quizAt = saved.getInt("quizAt");
            quizRight = saved.getInt("quizRight");
            quizChosen = saved.getInt("quizChosen", -1);
            ArrayList<Integer> m = saved.getIntegerArrayList("quizMissed");
            if (m != null) quizMissed = m;
            ArrayList<String> open = saved.getStringArrayList("openThemes");
            if (open != null) openThemes.addAll(open);
            listY = saved.getInt("listY");
            lektionY = saved.getInt("lektionY");
            restoreY = saved.getInt("scrollY", -1);
        } else {
            shown = Math.max(0, getIntent().getIntExtra(EXTRA_LEKTION, 0));
        }
        Speech.warmUp(this);
        Net.start(this);
        start();
    }

    /** Reads the plan and the data (once per process), then draws; "Try again" after a failed read calls it again. */
    private void start() {
        ready = false;
        page.content.removeAllViews();
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        wait.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.content.addView(wait);
        int g = ++gen;
        load(this, () -> {
            if (isFinishing() || isDestroyed() || g != gen) return;
            nb = Store.notebook(this);
            course = Store.course(this);
            gp = Store.grammarProgress(this);
            log = Store.writing(this);
            ready = true;
            tidyShared();
            if (shown > 0 && lektion(shown) != null) store.setClassLektion(shown);
            int y = Math.max(0, restoreY);
            restoreY = -1;
            drawAt(y);
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("shown", shown);
        out.putBoolean("quizOn", quizOn);
        out.putLong("quizSeed", quizSeed);
        out.putInt("quizAt", quizAt);
        out.putInt("quizRight", quizRight);
        out.putInt("quizChosen", quizChosen);
        out.putIntegerArrayList("quizMissed", quizMissed);
        out.putStringArrayList("openThemes", new ArrayList<>(openThemes));
        out.putInt("listY", listY);
        out.putInt("lektionY", lektionY);
        // not drawn yet (turned again while loading): the place it was to be drawn at
        out.putInt("scrollY", ready ? page.scroll.getScrollY() : Math.max(0, restoreY));
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.theme() != themeAtStart || store.textScale() != scaleAtStart) {
            recreate();
            return;
        }
        // back from a lesson, a review or a conversation: the progress is drawn again, in the same place, when
        // something it shows changed (a Lektion page has hundreds of views; a typed text keeps its place)
        if (ready) tidyShared();                // "Leben" saved meanwhile from the dictionary
        if (ready && !quizOn && !drawnFrom().equals(drawnState)) draw(true);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(saveDraft);
        if (log != null) log.save();
    }

    @Override protected void onDestroy() {
        if (undoBar != null) undoBar.removeCallbacks(hideUndo);
        Speech.stop();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (quizOn) {
            quizOn = false;
            quiz = null;
            drawAt(lektionY);                        // the Lektion page where the quiz was started
            return;
        }
        if (shown != 0 && ready) {
            shown = 0;
            drawAt(listY);                           // the list where the Lektion was opened
            return;
        }
        super.onBackPressed();
    }

    private ClassBook.Lektion lektion(int n) {
        return book == null ? null : ClassBook.byNumber(book, n);
    }

    /** Draws the list, the Lektion or the quiz; {@code keepPlace}: at the same scroll position as before. */
    private void draw(boolean keepPlace) {
        drawAt(keepPlace ? page.scroll.getScrollY() : 0);
    }

    /** Draws the list, the Lektion or the quiz, scrolled to {@code y}. */
    private void drawAt(int y) {
        page.content.removeAllViews();
        wordsAt = writingAt = null;
        ClassBook.Lektion k = lektion(shown);
        if (shown != 0 && k == null) shown = 0;
        if (k == null) list();
        else if (quizOn) quizStep(k);
        else lektionPage(k);
        drawnState = drawnFrom();
        page.scroll.post(() -> page.scroll.scrollTo(0, y));
    }

    /**
     * What the page shown is drawn from, in one string: each word's state and whether it is saved, the grammar
     * lessons' states, the writing tasks, the conversations and stories done, the folder's review (or, on the
     * list, each Lektion's progress). Back from another screen the page is drawn again only when this changed.
     */
    private String drawnFrom() {
        if (!ready) return "";
        StringBuilder b = new StringBuilder();
        long now = System.currentTimeMillis();
        ClassBook.Lektion k = lektion(shown);
        b.append(shown).append(quizOn).append('|').append(store.classLektion()).append(store.classCard()).append('|');
        if (k == null) {
            if (book != null) for (ClassBook.Lektion x : book) {
                ClassPlan.Progress p = progress(x);
                b.append(p.known).append(',').append(p.lessonsDone).append(',').append(p.writingDone).append(';');
            }
            return b.toString();
        }
        for (ClassBook.Word w : k.words) {
            Notebook.Card c = card(w);
            b.append(status(w)).append(c != null && c.saved ? 's' : '-');
        }
        b.append('|');
        for (String id : k.grammar) {
            GrammarProgress.State st = gp.get(id);
            b.append(gp.done(id)).append(gp.due(id, now)).append(gp.mastered(id)).append(gp.stars(id))
                    .append(st == null ? -1 : st.pos).append(',').append(st == null ? 0 : st.cards).append(';');
        }
        for (int i = 0; i < k.writing.size(); i++) b.append(log.done(ClassPlan.writingId(k, i)) ? 'w' : '-');
        b.append('|');
        DialogueBest best = store.dialogueBest();
        for (String id : k.dialogues) {
            b.append(best.get(id, Dialogues.A, Lang.DE)).append(',').append(best.get(id, Dialogues.B, Lang.DE)).append(';');
        }
        StoryProgress sp = store.storyProgress();
        for (Stories.Story x : Content.stories(Lang.DE)) {
            if (!k.stories.contains(x.title)) continue;
            StoryProgress.Entry e = sp.get(x.key());
            b.append(e != null && e.done ? 'r' : '-');
        }
        String folder = ClassPlan.folder(k);
        int saved = nb.count(folder);
        b.append('|').append(saved).append(',').append(saved == 0 ? 0 : nb.due(folder, Lang.DE, null, now, 1000).size())
                .append('|').append(store.learning().code);
        return b.toString();
    }

    private void open(int number) {
        if (shown == 0 && !quizOn) listY = page.scroll.getScrollY();
        shown = number;
        quizOn = false;
        quiz = null;
        openThemes.clear();
        store.setClassLektion(number);
        draw(false);
    }

    // ------------------------------------------------------------------ what the learner has done

    /**
     * Where the learner is with a word ({@link ClassPlan#status}): the course (Learn) and the saved words, under
     * any of the word's spellings ({@link ClassPlan#forms}: "Name", "der Name"; "sich freuen", "freuen").
     */
    private int status(ClassBook.Word w) {
        int stage = -1;
        for (String f : ClassPlan.forms(w)) {
            Course.WordState s = course.state(Lang.DE, f);
            if (s != null && ClassPlan.fits(w, s.word)) stage = Math.max(stage, s.stage);
        }
        Notebook.Card c = card(w);
        return ClassPlan.status(stage, c != null && c.saved, c == null ? 0 : c.reps, c == null ? 0 : c.interval);
    }

    /** Shared nouns' cards under their article ({@link ClassPlan#tidyShared}). On the main thread, as the saved words are. */
    private void tidyShared() {
        if (book == null || nb == null) return;            // the plan could not be read: nothing to tidy
        ClassPlan.tidyShared(nb, book);
    }

    /** Before {@code w} is saved: its letters freed of the other word's card ({@link ClassPlan#makeRoom}). */
    private boolean makeRoom(ClassBook.Word w) {
        return book == null || ClassPlan.makeRoom(nb, book, w);
    }

    /** Says that {@code w} was not saved: its letters hold a card of the other word ({@link #makeRoom}). */
    private void sameLetters(ClassBook.Word w) {
        Notebook.Card there = nb.get(Lang.DE, ClassPlan.key(w));
        Toast.makeText(this, getString(R.string.class_same_letters, w.de, there == null ? "" : there.word),
                Toast.LENGTH_LONG).show();
    }

    /** The learner's card of the word, under any of its spellings (a saved one first); null when none. */
    private Notebook.Card card(ClassBook.Word w) {
        return ClassPlan.card(w, f -> nb.get(Lang.DE, f));
    }

    private boolean isSaved(ClassBook.Word w) {
        Notebook.Card c = card(w);
        return c != null && c.saved;
    }

    /**
     * Saves the words to review in the Lektion's {@code folder}, with one write of the file: a word the learner
     * had a card for keeps its own translation and folder ({@link ClassPlan#saveAs}); words saved already are
     * left as they are. Returns how many were saved now.
     */
    private int saveWords(List<ClassBook.Word> words, String folder) {
        long now = System.currentTimeMillis();
        int added = 0;
        Set<String> done = new HashSet<>();
        for (ClassBook.Word w : words) {
            if (!makeRoom(w)) continue;             // first: a card of the other word moves off its letters
            ClassPlan.Save sv = ClassPlan.saveAs(w, card(w), folder);
            if (sv == null || !done.add(Text.key(sv.word))) continue;
            String back = sv.back;
            added += nb.saveAll(Lang.DE, Collections.singletonList(sv.word), x -> back, sv.folder, now - added, false);
        }
        nb.save();
        return added;
    }

    private ClassPlan.Progress progress(ClassBook.Lektion k) {
        return ClassPlan.progress(k, this::status, gp::done, i -> log.done(ClassPlan.writingId(k, i)));
    }

    // ------------------------------------------------------------------ the list of Lektionen

    private void list() {
        page.title.setText(R.string.class_title);
        LinearLayout c = page.content;
        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(getString(R.string.class_intro, ClassBook.BOOK));
        intro.setLineSpacing(0, 1.25f);
        c.addView(intro, Page.full(0, ui.dp(12)));
        if (book == null || book.isEmpty()) {
            TextView none = ui.text(16, ui.text, Ui.REGULAR);
            none.setText(R.string.class_none);
            c.addView(none, Page.full());
            TextView again = ui.pill(getString(R.string.retry), true);
            again.setOnClickListener(Ui.once(v -> start()));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48));
            ap.topMargin = ui.dp(12);
            c.addView(again, ap);
            return;
        }
        int last = store.classLektion();
        ClassBook.Lektion cont = last > 0 ? lektion(last) : null;
        if (cont != null) {
            LinearLayout box = box(ui.accentSoft);
            TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
            h.setText(getString(R.string.class_continue, cont.number));
            box.addView(h);
            TextView t = ui.text(20, ui.text, Ui.MEDIUM);
            t.setText(cont.title);
            box.addView(t, Page.full(ui.dp(4), 0));
            TextView s = ui.text(14, ui.sub, Ui.REGULAR);
            s.setText(cont.subject(explain));
            Ui.bidi(s);
            box.addView(s, Page.full(ui.dp(2), 0));
            TextView go = ui.pill(getString(R.string.class_continue_button), true);
            go.setContentDescription(getString(R.string.class_continue, cont.number) + ". " + cont.title);
            go.setOnClickListener(Ui.once(v -> open(cont.number)));
            LinearLayout.LayoutParams gp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
            gp2.topMargin = ui.dp(12);
            box.addView(go, gp2);
            c.addView(box, Page.full(0, ui.dp(14)));
        }
        for (ClassBook.Lektion k : book) c.addView(lektionRow(k, cont != null && k.number == cont.number), Page.full(0, ui.dp(8)));
        footer(c);
    }

    private View lektionRow(ClassBook.Lektion k, boolean current) {
        ClassPlan.Progress p = progress(k);
        boolean complete = p.complete() && p.words > 0;
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(current ? ui.outline(ui.surface, ui.accent, 18) : ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(14), ui.dp(12), ui.dp(16), ui.dp(12));
        r.setMinimumHeight(ui.dp(64));
        TextView num = ui.line(16, complete || current ? ui.onAccent : ui.text, Ui.MEDIUM);
        num.setText(complete ? "✓" : String.valueOf(k.number));
        num.setGravity(Gravity.CENTER);
        num.setBackground(ui.round(complete ? GrammarViews.green(ui) : current ? ui.accent : ui.line, 20));
        num.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(num, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.line(16, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.class_lektion_row, k.number, k.title));
        texts.addView(t);
        TextView s = ui.text(13, ui.sub, Ui.REGULAR);
        s.setText(k.subject(explain));
        s.setMaxLines(2);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.bidi(s);
        texts.addView(s, Page.full(ui.dp(2), 0));
        TextView pr = ui.line(12, ui.sub, Ui.REGULAR);
        pr.setText(getString(R.string.class_row_progress, p.known, p.words, p.lessonsDone, p.lessons, p.writingDone, p.writing));
        texts.addView(pr, Page.full(ui.dp(4), 0));
        ProgressBar pb = bar(p.percent());
        texts.addView(pb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(6)));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        r.addView(texts, tp);
        r.setContentDescription(getString(R.string.class_row_desc, k.number, k.title, k.subject(explain), p.known, p.words,
                p.lessonsDone, p.lessons, p.writingDone, p.writing));
        r.setOnClickListener(Ui.once(v -> open(k.number)));
        return r;
    }

    private ProgressBar bar(int percent) {
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(Math.max(0, Math.min(100, percent)));
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        pb.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return pb;
    }

    /** The note on where the plan comes from, and the choice of the Home card. */
    private void footer(LinearLayout c) {
        TextView note = ui.text(12, ui.sub, Ui.REGULAR);
        note.setText(getString(R.string.class_note, ClassBook.BOOK));
        note.setLineSpacing(0, 1.25f);
        c.addView(note, Page.full(ui.dp(16), ui.dp(4)));
        boolean on = store.classCard();
        TextView home = ui.pill(getString(on ? R.string.class_home_hide : R.string.class_home_show), false);
        home.setOnClickListener(v -> {
            boolean now = !store.classCard();
            store.setClassCard(now);
            home.setText(now ? R.string.class_home_hide : R.string.class_home_show);
            home.setContentDescription(home.getText());
        });
        home.setContentDescription(home.getText());
        c.addView(home, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
    }

    // ------------------------------------------------------------------ a Lektion

    private void lektionPage(ClassBook.Lektion k) {
        page.title.setText(getString(R.string.class_lektion, k.number));
        LinearLayout c = page.content;
        String folder = ClassPlan.folder(k);
        long now = System.currentTimeMillis();
        ClassPlan.Progress p = progress(k);

        // the Lektion: its title, its subject, how far the learner is
        LinearLayout head = box(ui.accentSoft);
        TextView ht = ui.text(22, ui.text, Ui.MEDIUM);
        ht.setText(k.title);
        head.addView(ht);
        TextView hs = ui.text(15, ui.text, Ui.REGULAR);
        hs.setText(k.subject(explain));
        hs.setLineSpacing(0, 1.2f);
        Ui.bidi(hs);
        head.addView(hs, Page.full(ui.dp(6), 0));
        TextView hp = ui.text(13, ui.sub, Ui.REGULAR);
        hp.setText(getString(R.string.class_progress, p.known, p.words, p.lessonsDone, p.lessons, p.writingDone, p.writing));
        head.addView(hp, Page.full(ui.dp(10), ui.dp(4)));
        head.addView(bar(p.percent()), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(6)));
        c.addView(head, Page.full(0, ui.dp(14)));

        Grammar g = Lexicon.grammar();
        // before class: the new words, the first grammar lesson
        ClassPlan.Before before = ClassPlan.before(k, this::status, gp::done);
        LinearLayout bb = box(ui.surface);
        bb.addView(heading(getString(R.string.class_before)), Page.full(0, ui.dp(6)));
        bb.addView(stepRow(before.newWords > 0
                ? getResources().getQuantityString(R.plurals.class_before_words, before.newWords, before.newWords)
                : getString(R.string.class_before_words_done), before.newWords == 0, v -> scrollTo(wordsAt)), Page.full(0, ui.dp(4)));
        Grammar.Lesson first = g == null || before.lesson == null ? null : g.get(before.lesson);
        if (first != null) {
            bb.addView(stepRow(getString(R.string.class_before_grammar, first.title(explain)), before.lessonsDone,
                    v -> GrammarViews.open(this, first)), Page.full(0, ui.dp(4)));
        }
        c.addView(bb, Page.full(0, ui.dp(10)));

        // after class: review the words (the Review of the Lektion's folder; when it is empty but words of the
        // Lektion are saved in other folders, the Review of all words), a grammar quiz, the writing task
        int saved = nb.count(folder);
        int due = saved == 0 ? 0 : nb.due(folder, Lang.DE, null, now, 1000).size();
        ClassPlan.After after = ClassPlan.after(k, saved, due, ClassPlan.savedCount(k.words, this::isSaved), gp::done,
                id -> gp.due(id, now), gp::stars, i -> log.done(ClassPlan.writingId(k, i)));
        LinearLayout ab = box(ui.surface);
        ab.addView(heading(getString(R.string.class_after)), Page.full(0, ui.dp(6)));
        if (after.review == ClassPlan.REVIEW_NONE) {
            ab.addView(stepRow(getString(R.string.class_after_review_none), false, v -> scrollTo(wordsAt)), Page.full(0, ui.dp(4)));
        } else if (after.review == ClassPlan.REVIEW_ALL) {
            ab.addView(stepRow(getString(R.string.class_after_review_all), false,
                    v -> startActivity(new Intent(this, ReviewActivity.class)
                            .putExtra(ReviewActivity.EXTRA_FOLDER, ReviewActivity.ALL_SAVED))), Page.full(0, ui.dp(4)));
        } else if (after.due > 0) {
            ab.addView(stepRow(getResources().getQuantityString(R.plurals.class_after_review, after.due, after.due), false,
                    v -> startActivity(new Intent(this, ReviewActivity.class).putExtra(ReviewActivity.EXTRA_FOLDER, folder))),
                    Page.full(0, ui.dp(4)));
        } else {
            ab.addView(stepRow(getString(R.string.class_after_review_done), true,
                    v -> startActivity(new Intent(this, ReviewActivity.class).putExtra(ReviewActivity.EXTRA_FOLDER, folder)
                            .putExtra(ReviewActivity.EXTRA_ANYWAY, true))), Page.full(0, ui.dp(4)));
        }
        Grammar.Lesson quizLesson = g == null || after.quizLesson == null ? null : g.get(after.quizLesson);
        if (quizLesson != null) {
            ab.addView(stepRow(getString(R.string.class_after_quiz, quizLesson.title(explain)), gp.mastered(quizLesson.id),
                    v -> startActivity(new Intent(this, PracticeActivity.class)
                            .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_PRACTICE)
                            .putExtra(PracticeActivity.EXTRA_LESSON, quizLesson.id))), Page.full(0, ui.dp(4)));
        }
        if (after.writing >= 0) {
            ab.addView(stepRow(getString(after.writingDone ? R.string.class_after_writing_done : R.string.class_after_writing),
                    after.writingDone, v -> scrollTo(writingAt)), Page.full(0, ui.dp(4)));
        }
        c.addView(ab, Page.full(0, ui.dp(6)));

        // grammar
        if (g != null && !k.grammar.isEmpty()) {
            c.addView(section(getString(R.string.class_grammar)));
            for (String id : k.grammar) {
                Grammar.Lesson l = g.get(id);
                if (l != null) c.addView(grammarRow(l, now), Page.full(0, ui.dp(8)));
            }
        }

        // words
        wordsAt = section(getResources().getQuantityString(R.plurals.class_words, k.words.size(), k.words.size()));
        c.addView(wordsAt);
        words(c, k, folder, p);

        // conversations and stories
        List<View> reading = new ArrayList<>();
        DialogueBest best = store.dialogueBest();
        for (String id : k.dialogues) {
            Dialogues.Dialogue d = null;
            for (Dialogues.Dialogue x : Content.dialogues()) if (x.id.equals(id)) d = x;
            if (d == null) continue;
            int b = Math.max(best.get(d.id, Dialogues.A, Lang.DE), best.get(d.id, Dialogues.B, Lang.DE));
            String title = explain == Lang.FA && !d.nameFa.isEmpty() ? d.nameFa : d.name;
            String note = getString(R.string.class_conversation, d.level) + (b >= 0 ? "  ·  " + getString(R.string.dialogue_best, b) : "");
            String did = d.id;
            reading.add(itemRow(Icons.Kind.BUBBLE, title, note, b >= 0, v -> startActivity(new Intent(this, DialogueActivity.class)
                    .putExtra(DialogueActivity.EXTRA_ID, did).putExtra(DialogueActivity.EXTRA_LANG, Lang.DE.code))));
        }
        StoryProgress sp = store.storyProgress();
        for (String title : k.stories) {
            Stories.Story s = null;
            for (Stories.Story x : Content.stories(Lang.DE)) if (x.title.equals(title)) s = x;
            if (s == null) continue;
            StoryProgress.Entry e = sp.get(s.key());
            String note = getString(R.string.class_story, s.level) + "  ·  " + s.title(explain)
                    + (e != null && e.done ? "  ·  " + getString(R.string.class_story_read) : "");
            String key = s.key();
            reading.add(itemRow(Icons.Kind.BOOK, s.title, note, e != null && e.done, v -> {
                if (store.learning() != Lang.DE) {
                    Toast.makeText(this, R.string.class_story_german, Toast.LENGTH_LONG).show();
                    return;
                }
                startActivity(new Intent(this, StoriesActivity.class).putExtra(StoriesActivity.EXTRA_STORY, key));
            }));
        }
        if (!reading.isEmpty()) {
            c.addView(section(getString(R.string.class_reading)));
            for (View v : reading) c.addView(v, Page.full(0, ui.dp(8)));
        }

        // word groups
        Topics topics = Topics.get();
        List<View> groups = new ArrayList<>();
        if (topics != null) for (String id : k.topics) {
            Topics.Topic t = null;
            for (Topics.Topic x : topics.all) if (x.id.equals(id)) t = x;
            if (t == null) continue;
            Topics.Topic topic = t;
            String name = t.name.get(Lang.DE);
            String other = t.name.get(explain == Lang.FA ? Lang.FA : Lang.EN);
            groups.add(itemRow(Icons.Kind.LIST, name, other + "  ·  " + getString(R.string.topic_count, t.words.size()), false,
                    v -> TopicSheet.show(this, ui, topic, null, Lang.DE, (w, l) -> WordSheet.show(this, ui, w, l, folder))));
        }
        if (!groups.isEmpty()) {
            c.addView(section(getString(R.string.class_groups)));
            for (View v : groups) c.addView(v, Page.full(0, ui.dp(8)));
        }

        // writing
        if (!k.writing.isEmpty()) {
            writingAt = section(getString(R.string.class_writing));
            c.addView(writingAt);
            for (int i = 0; i < k.writing.size(); i++) c.addView(writingCard(k, i), Page.full(0, ui.dp(10)));
        }
        footer(c);
    }

    private void scrollTo(View v) {
        if (v == null) return;
        page.scroll.smoothScrollTo(0, Math.max(0, v.getTop() - ui.dp(8)));
    }

    private TextView heading(String s) {
        TextView t = ui.line(13, ui.accent, Ui.MEDIUM);
        t.setText(s);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return t;
    }

    private TextView section(String s) {
        TextView t = heading(s);
        t.setLayoutParams(Page.full(ui.dp(14), ui.dp(8)));
        return t;
    }

    private LinearLayout box(int color) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(color, 20));
        b.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(14));
        return b;
    }

    /** A step of Before / After class: a tick (done) or an empty circle, and its text (as Learn's today). */
    private View stepRow(String text, boolean done, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(ui.dp(48));
        r.setBackground(ui.ripple(null, 12));
        r.setPadding(0, ui.dp(4), ui.dp(4), ui.dp(4));
        TextView tick = ui.line(13, ui.onAccent, Ui.MEDIUM);
        tick.setGravity(Gravity.CENTER);
        tick.setText(done ? "✓" : "");
        tick.setBackground(done ? ui.round(ui.accent, 12) : ui.outline(ui.surface, ui.line, 12));
        tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(tick, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        TextView t = ui.text(15, done ? ui.sub : ui.text, Ui.REGULAR);
        t.setText(text);
        Ui.bidi(t);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        r.addView(t, tp);
        r.setContentDescription(text + ", " + getString(done ? R.string.learn_step_done : R.string.learn_step_todo));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(Ui.once(click));
        return r;
    }

    /** A row with an icon, a title, a note and a tick when done (a conversation, a story, a word group). */
    private View itemRow(Icons.Kind icon, String title, String note, boolean done, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        r.setMinimumHeight(ui.dp(60));
        ImageView i = new ImageView(this);
        i.setImageDrawable(Icons.of(done ? Icons.Kind.CHECK : icon, done ? GrammarViews.green(ui) : ui.accent));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(title);
        Ui.bidi(t);
        texts.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(note);
        Ui.bidi(n);
        texts.addView(n, Page.full(ui.dp(2), 0));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        r.addView(texts, tp);
        r.setContentDescription(title + ". " + note);
        r.setOnClickListener(Ui.once(click));
        return r;
    }

    /** A grammar lesson of the Lektion: its state in a circle (as on Learn's path), its title, state and stars. */
    private View grammarRow(Grammar.Lesson l, long now) {
        GrammarProgress.State s = gp.get(l.id);
        boolean done = gp.done(l.id), due = gp.due(l.id, now), mastered = gp.mastered(l.id);
        boolean going = s != null && s.inProgress();
        int stars = mastered ? 3 : gp.stars(l.id);
        int green = GrammarViews.green(ui), orange = GrammarViews.orange(ui), white = ui.dark ? ui.bg : 0xFFFFFFFF;
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(14), ui.dp(12), ui.dp(16), ui.dp(12));
        r.setMinimumHeight(ui.dp(64));
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        int iconColor;
        if (due) {
            d.setColor(GrammarViews.orangeSoft(ui));
            d.setStroke(ui.dp(2), orange);
            iconColor = orange;
        } else if (mastered) {
            d.setColor(green);
            iconColor = white;
        } else if (done) {
            d.setColor(ui.dark ? 0xFF1F4D33 : 0xFFBBF7D0);
            d.setStroke(ui.dp(2), green);
            iconColor = ui.dark ? 0xFFBBF7D0 : 0xFF166534;
        } else {
            d.setColor(ui.surface);
            d.setStroke(ui.dp(2), going ? ui.accent : ui.line);
            iconColor = going ? ui.accent : ui.sub;
        }
        FrameLayout node = new FrameLayout(this);
        FrameLayout circle = new FrameLayout(this);
        circle.setBackground(d);
        ImageView bookIcon = new ImageView(this);
        bookIcon.setImageDrawable(Icons.of(Icons.Kind.BOOK, iconColor));
        circle.addView(bookIcon, new FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER));
        node.addView(circle, new FrameLayout.LayoutParams(ui.dp(40), ui.dp(40), Gravity.CENTER));
        if (done || due) {
            ImageView badge = new ImageView(this);
            badge.setImageDrawable(GrammarBadge.badge(due ? GrammarBadge.Kind.CLOCK : GrammarBadge.Kind.TICK, white,
                    due ? orange : green, ui.bg));
            node.addView(badge, new FrameLayout.LayoutParams(ui.dp(17), ui.dp(17), Gravity.BOTTOM | Gravity.END));
        }
        node.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        r.addView(node, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        String state, stateDesc;
        int stateColor = ui.sub;
        if (due) {
            state = stateDesc = getString(R.string.grammar_review_due);
            stateColor = GrammarViews.orangeText(ui);
        } else if (mastered) {
            state = getString(R.string.learn_g_mastered);
            stateDesc = state + ", " + getString(R.string.grammar_stars_desc, 3);
            stateColor = green;
        } else if (done) {
            state = getString(R.string.learn_g_done);
            stateDesc = stars > 0 ? state + ", " + getString(R.string.grammar_stars_desc, stars) : state;
            stateColor = green;
        } else if (going) {
            state = stateDesc = getString(R.string.grammar_in_progress, s.pos, s.cards);
        } else {
            state = stateDesc = getString(R.string.learn_g_todo);
        }
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = ui.text(16, ui.text, Ui.MEDIUM);
        GrammarViews.show(title, l.title(explain), explain);
        title.setLineSpacing(0, 1.2f);
        texts.addView(title);
        TextView n = ui.line(13, stateColor, Ui.REGULAR);
        n.setText(state);
        texts.addView(n, Page.full(ui.dp(2), 0));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(10);
        r.addView(texts, tp);
        if (done && stars > 0) {
            TextView sv = ui.line(13, green, Ui.MEDIUM);
            sv.setText(LessonCards.starText(stars));
            sv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(sv);
        }
        r.setContentDescription(getString(R.string.learn_grammar_row, l.title(explain), stateDesc));
        r.setOnClickListener(Ui.once(v -> {
            if (due) GrammarViews.openReview(this, l);
            else GrammarViews.open(this, l);
        }));
        return r;
    }

    // ------------------------------------------------------------------ the words

    private void words(LinearLayout c, ClassBook.Lektion k, String folder, ClassPlan.Progress p) {
        // the Lektion's words saved in any folder (as the stars, "Before class" and "Learn these words" count them)
        int savedWords = ClassPlan.savedCount(k.words, this::isSaved);
        TextView st = ui.text(13, ui.sub, Ui.REGULAR);
        st.setText(getString(R.string.class_words_status, p.known, p.words, savedWords));
        c.addView(st, Page.full(0, ui.dp(8)));
        int fresh = ClassPlan.newWords(k.words, this::status).size();
        PracticeActivity.Flow actions = new PracticeActivity.Flow(this, ui.dp(8));
        LinearLayout learn = ui.actionPill(fresh > 0 ? Icons.Kind.PLUS : Icons.Kind.CHECK,
                fresh > 0 ? getString(R.string.class_learn_words) : getString(R.string.class_learn_words_done));
        learn.setOnClickListener(Ui.once(v -> learnWords(k)));
        actions.addView(learn, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout quizMe = ui.actionPill(Icons.Kind.CARDS, getString(R.string.class_quiz_me));
        quizMe.setOnClickListener(Ui.once(v -> startQuiz()));
        actions.addView(quizMe, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(actions, Page.full(0, ui.dp(10)));

        List<ClassPlan.Group> groups = ClassPlan.byTheme(k.words);
        boolean headers = groups.size() > 1 || !groups.isEmpty() && !groups.get(0).theme.isEmpty();
        for (ClassPlan.Group gr : groups) {
            String name = gr.theme.isEmpty() ? getString(R.string.class_other_words) : gr.theme;
            if (headers) {
                TextView h = ui.text(15, ui.text, Ui.MEDIUM);
                h.setText(name + "  ·  " + gr.words.size());
                h.setContentDescription(name + ", " + getString(R.string.topic_count, gr.words.size()));
                if (android.os.Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
                c.addView(h, Page.full(ui.dp(8), ui.dp(6)));
            }
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setBackground(ui.round(ui.surface, 18));
            list.setClipToOutline(true);
            boolean all = openThemes.contains(gr.theme) || gr.words.size() <= ClassPlan.SHOWN_PER_THEME + 2;
            int n = all ? gr.words.size() : ClassPlan.SHOWN_PER_THEME;
            for (int i = 0; i < n; i++) list.addView(wordRow(gr.words.get(i), folder));
            c.addView(list, Page.full(0, ui.dp(6)));
            if (!all) {
                TextView more = ui.pill(getString(R.string.class_show_all, gr.words.size()), false);
                more.setOnClickListener(v -> {
                    openThemes.add(gr.theme);
                    draw(true);
                });
                c.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
            }
        }
    }

    /** The word with its article in its gender's colour, and its plural in grey: "der Name · die Namen". */
    private CharSequence shownWord(ClassBook.Word w) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        String art = w.article();
        if (!art.isEmpty()) {
            b.append(art);
            b.setSpan(new android.text.style.ForegroundColorSpan(WordSheet.articleColor(ui, art)), 0, art.length(), 0);
            b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, art.length(), 0);
            b.append(' ');
        }
        b.append(w.bare());
        String pl = plural(w);
        if (!pl.isEmpty()) {
            int st = b.length();
            b.append("  ·  ").append(pl);
            b.setSpan(new android.text.style.ForegroundColorSpan(ui.sub), st, b.length(), 0);
        }
        return b;
    }

    /** "die Namen", "no plural", or "" when the plan does not say. */
    private String plural(ClassBook.Word w) {
        if (w.hasPlural()) return "die " + w.plural;
        return "-".equals(w.plural) && !w.article().isEmpty() ? getString(R.string.class_no_plural) : "";
    }

    private View wordRow(ClassBook.Word w, String folder) {
        String key = ClassPlan.key(w);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(16), ui.dp(8), ui.dp(4), ui.dp(8));
        row.setMinimumHeight(ui.dp(56));
        row.setBackground(ui.ripple(ui.round(ui.surface, 0), 0));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView word = ui.text(17, ui.text, Ui.MEDIUM);
        word.setText(shownWord(w));
        word.setTextDirection(View.TEXT_DIRECTION_LTR);
        texts.addView(word);
        TextView mean = ui.text(14, ui.sub, Ui.REGULAR);
        mean.setText(ClassPlan.meaning(w, explain));
        Ui.bidi(mean);
        texts.addView(mean, Page.full(ui.dp(3), 0));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        boolean known = status(w) == ClassPlan.KNOWN;
        if (known) {
            ImageView tick = new ImageView(this);
            tick.setImageDrawable(Icons.of(Icons.Kind.CHECK, GrammarViews.green(ui)));
            tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
            kp.leftMargin = ui.dp(6);
            row.addView(tick, kp);
        }
        ImageButton star = ui.iconButton(Icons.Kind.STAR, ui.accent, "");
        Runnable mark = () -> {
            boolean on = isSaved(w);
            star.setImageDrawable(Icons.of(on ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent));
            String d = getString(on ? R.string.class_unsave_desc : R.string.class_save_desc, w.de);
            star.setContentDescription(d);
            star.setTooltipText(d);
        };
        mark.run();
        // as the lesson's stars: saved (a card the learner had comes back with its own translation and folder);
        // again: taken off, with Undo (its translation, example, folder and review progress come back with it)
        star.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            boolean room = makeRoom(w);             // leben / das Leben: first each card under its own letters
            Notebook.Card c = card(w);
            if (c != null && c.saved) {
                Notebook.Removed removed = nb.remove(Lang.DE, c.word, now);
                if (removed != null) showUndo(getString(R.string.removed_word, c.word), () -> {
                    if (isFinishing() || isDestroyed()) return;
                    nb.undoRemove(removed);
                    // the page may have been drawn again since the tap: then this star is no longer on it
                    if (ready && !quizOn && !drawnFrom().equals(drawnState)) draw(true);
                    else mark.run();
                });
            } else {
                ClassPlan.Save sv = ClassPlan.saveAs(w, c, folder);
                if (sv != null && !room) {
                    sameLetters(w);
                } else if (sv != null) {
                    nb.save(Lang.DE, sv.word, sv.back, sv.folder, now);
                    Toast.makeText(this, sv.folder.isEmpty() ? getString(R.string.saved_word)
                            : getString(R.string.saved_to, sv.folder), Toast.LENGTH_SHORT).show();
                }
            }
            mark.run();
        });
        row.addView(star, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        String pl = plural(w);
        row.setContentDescription(w.de + (pl.isEmpty() ? "" : ", " + getString(R.string.class_plural_desc, pl)) + ". "
                + ClassPlan.meaning(w, explain) + (known ? ". " + getString(R.string.class_known) : ""));
        row.setOnClickListener(Ui.once(v -> {
            WordSheet.Extra x = new WordSheet.Extra();
            x.onChange = mark;                       // saved from the sheet: the star fills
            // a word the dictionary lacks (Gleis, Lebenslauf, okay): the plan's meaning, and Save, in the sheet
            Map<String, String> gloss = new HashMap<>();
            for (String f : ClassPlan.forms(w)) gloss.put(Stories.glossaryKey(f), ClassPlan.back(w));
            x.glossary = gloss;
            if (w.shared) {
                makeRoom(w);                    // the sheet then shows whether this word, not the other, is saved
                // leben / das Leben: the sheet saves this word, with its own meaning, not the other one
                x.saveAs = key;
                x.meaning = ClassPlan.back(w);
                x.canSave = () -> {
                    if (makeRoom(w)) return true;
                    sameLetters(w);
                    return false;
                };
            }
            WordSheet.show(this, ui, w.bare(), Lang.DE, folder, x);
        }));
        return row;
    }

    /** "Learn these words": the Lektion's words not met yet go to the saved words, in the Lektion's folder. */
    private void learnWords(ClassBook.Lektion k) {
        List<ClassBook.Word> add = ClassPlan.newWords(k.words, this::status);
        String folder = ClassPlan.folder(k);
        if (add.isEmpty()) {
            Toast.makeText(this, R.string.class_learn_words_done, Toast.LENGTH_SHORT).show();
            return;
        }
        int n = add.size();
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(getResources().getQuantityString(R.plurals.class_learn_title, n, n))
                .setMessage(getString(R.string.class_learn_message, folder))
                .setPositiveButton(R.string.class_learn_add, (d, which) -> {
                    if (isFinishing() || isDestroyed()) return;
                    // asked again now: a word saved meanwhile (from its sheet) is not added twice
                    int added = saveWords(ClassPlan.newWords(k.words, this::status), folder);
                    Toast.makeText(this, getResources().getQuantityString(R.plurals.class_added, added, added, folder),
                            Toast.LENGTH_LONG).show();
                    draw(true);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ the writing tasks

    private View writingCard(ClassBook.Lektion k, int i) {
        String id = ClassPlan.writingId(k, i);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        TextView h = ui.text(15, ui.text, Ui.MEDIUM);
        h.setText(getString(R.string.class_writing_task, i + 1) + (log.done(id) ? "  ✓" : ""));
        h.setContentDescription(getString(R.string.class_writing_task, i + 1)
                + (log.done(id) ? ", " + getString(R.string.learn_step_done) : ""));
        card.addView(h, Page.full());
        TextView task = ui.text(15, ui.text, Ui.REGULAR);
        task.setText(k.writing.get(i).in(explain));
        task.setLineSpacing(0, 1.25f);
        Ui.bidi(task);
        card.addView(task, Page.full(ui.dp(6), 0));
        EditText in = new EditText(this);
        in.setHint(R.string.class_writing_hint);
        in.setHintTextColor(ui.sub);
        in.setTextColor(ui.text);
        ui.textSize(in, 16);
        // no autocorrect: it would hide the learner's own mistakes (as on the Check screen)
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setMinLines(4);
        in.setGravity(Gravity.TOP | Gravity.START);
        in.setTextDirection(View.TEXT_DIRECTION_LTR);
        in.setBackground(ui.outline(ui.bg, ui.line, 14));
        in.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        // no content description: TalkBack reads the typed text (the hint when empty), and the task labels it
        in.setId(View.generateViewId());
        task.setLabelFor(in.getId());
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(WritingActivity.MAX_TEXT)});
        in.setText(log.draft(id));
        card.addView(in, Page.full(ui.dp(10), 0));
        TextView check = ui.pill(getString(R.string.check), true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
        cp.topMargin = ui.dp(10);
        card.addView(check, cp);
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(results, Page.full(ui.dp(8), 0));
        TextView note = ui.text(12, ui.sub, Ui.REGULAR);
        note.setText(R.string.class_writing_note);
        note.setLineSpacing(0, 1.2f);
        card.addView(note, Page.full(ui.dp(6), 0));
        in.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence t, int a, int b, int c) { }

            @Override public void afterTextChanged(android.text.Editable t) {
                String now = t.toString();
                log.setDraft(id, now, System.currentTimeMillis());
                handler.removeCallbacks(saveDraft);
                handler.postDelayed(saveDraft, 1500);
                // the results belong to the text as it was checked
                String was = checkedText.get(id);
                if (was != null && Exercises.stale(now, was)) {
                    checkedText.remove(id);
                    checkedResult.remove(id);
                    checkGen.merge(id, 1, Integer::sum);
                    results.removeAllViews();
                }
            }
        });
        check.setOnClickListener(v -> check(id, in, results));
        // drawn again (back from another screen, a turn): the results of the text checked stay
        String was = checkedText.get(id);
        if (was != null && was.equals(in.getText().toString().trim())) showChecked(id, in, results, was, checkedResult.get(id));
        return card;
    }

    /** The sentence check (the app's own rules offline, LanguageTool online), as the grammar's "Now you". */
    private void check(String id, EditText in, LinearLayout results) {
        String s = in.getText().toString().trim();
        if (s.isEmpty()) {
            in.requestFocus();
            return;
        }
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(in.getWindowToken(), 0);
        int g = checkGen.merge(id, 1, Integer::sum);
        results.removeAllViews();
        ProgressBar p = new ProgressBar(this);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        p.setContentDescription(getString(R.string.loading));
        results.addView(p, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        Context app = getApplicationContext();
        Net.run(() -> SentenceCheck.run(app, s, Lang.DE), (got, err) -> {
            if (g != checkGen.getOrDefault(id, 0) || isFinishing() || isDestroyed()) return;
            if (got == null && err != null) {
                if (!results.isAttachedToWindow()) return;
                results.removeAllViews();
                SentenceCheck.note(this, ui, results, getString(R.string.sentence_check_failed), ui.danger);
                return;
            }
            long now = System.currentTimeMillis();
            boolean first = !log.done(id);
            log.markChecked(id, now);
            log.markDone(id, now);
            log.save();
            checkedText.put(id, s);
            checkedResult.put(id, got);
            // the page was drawn again meanwhile (back from another screen): drawn once more, with the results
            // (and the first check of a task: its tick, and After class's, show)
            if (first || !results.isAttachedToWindow()) {
                if (ready && !quizOn) draw(true);
                return;
            }
            showChecked(id, in, results, s, got);
        });
    }

    private void showChecked(String id, EditText in, LinearLayout results, String s, SentenceCheck.Checked got) {
        results.removeAllViews();
        if (got == null) {
            // offline, and the app's own rules found nothing: right as far as can be said
            SentenceCheck.note(this, ui, results, getString(R.string.lesson_now_you_offline), ui.sub);
            return;
        }
        int g = checkGen.getOrDefault(id, 0);
        SentenceCheck.show(this, ui, results, s, Lang.DE, got.issues, (issue, r) -> {
            String fixed = Exercises.applyFix(in.getText().toString(), s, issue.offset, issue.length, r);
            if (fixed == null) return;           // changed since (the results went then)
            in.setText(fixed);
            in.setSelection(in.getText().length());
            check(id, in, results);
        }, () -> g == checkGen.getOrDefault(id, 0));
        if (got.partial) SentenceCheck.note(this, ui, results, getString(R.string.sentence_check_partial), ui.sub);
    }

    // ------------------------------------------------------------------ Quiz me

    private void startQuiz() {
        if (!quizOn) lektionY = page.scroll.getScrollY();
        quizSeed = System.nanoTime();
        quizAt = 0;
        quizRight = 0;
        quizChosen = -1;
        quizMissed = new ArrayList<>();
        quiz = null;
        ClassBook.Lektion k = lektion(shown);
        if (k == null) return;
        if (questions(k).isEmpty()) {
            Toast.makeText(this, R.string.class_quiz_none, Toast.LENGTH_LONG).show();
            return;
        }
        quizOn = true;
        draw(false);
    }

    private List<ClassPlan.Question> questions(ClassBook.Lektion k) {
        // a noun with two articles in the noun data (der / die See, der / das Joghurt) is asked for its meaning
        Nouns nouns = Lexicon.nouns();
        if (quiz == null) quiz = ClassPlan.quiz(k.words, this::status, explain, quizSeed, ClassPlan.QUIZ,
                w -> ClassPlan.severalArticles(nouns, w));
        return quiz;
    }

    private void quizStep(ClassBook.Lektion k) {
        page.title.setText(getString(R.string.class_quiz_title, k.number));
        List<ClassPlan.Question> qs = questions(k);
        LinearLayout c = page.content;
        if (qs.isEmpty() || quizAt >= qs.size()) {
            quizSummary(k, qs);
            return;
        }
        ClassPlan.Question q = qs.get(quizAt);
        TextView count = ui.line(13, ui.accent, Ui.MEDIUM);
        count.setText(getString(R.string.class_quiz_count, quizAt + 1, qs.size()));
        c.addView(count, Page.full(0, ui.dp(6)));
        ProgressBar pb = bar(100 * quizAt / qs.size());
        c.addView(pb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(6)));
        boolean article = q.kind == ClassPlan.Question.ARTICLE;
        boolean answered = quizChosen >= 0;
        TextView big = ui.text(30, ui.text, Ui.MEDIUM);
        // the article is the question: shown once answered
        big.setText(article && !answered ? q.word.bare() : shownWord(q.word));
        big.setTextDirection(View.TEXT_DIRECTION_LTR);
        String spoken = article && !answered ? q.word.bare() : q.word.de;
        c.addView(ui.withSpeaker(big, spoken, Lang.DE), Page.full(ui.dp(24), ui.dp(6)));
        TextView ask = ui.text(15, ui.sub, Ui.REGULAR);
        ask.setText(article ? R.string.class_quiz_article : R.string.class_quiz_meaning);
        c.addView(ask, Page.full(0, ui.dp(16)));
        int green = GrammarViews.green(ui);
        for (int i = 0; i < q.choices.size(); i++) {
            int idx = i;
            TextView b = ui.pill(q.choices.get(i), false);
            Ui.bidi(b);
            b.setGravity(Gravity.CENTER);
            b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);      // after bidi, whose start alignment would win
            b.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
            if (answered) {
                if (i == q.answer) {
                    b.setBackground(ui.round(GrammarViews.greenSoft(ui), 20));
                    b.setTextColor(ui.text);
                    b.setContentDescription(q.choices.get(i) + ", " + getString(R.string.class_quiz_right_one));
                } else if (i == quizChosen) {
                    b.setBackground(ui.round(GrammarViews.redSoft(ui), 20));
                    b.setTextColor(ui.text);
                    b.setContentDescription(q.choices.get(i) + ", " + getString(R.string.class_quiz_your_choice));
                } else {
                    b.setAlpha(0.6f);
                }
                b.setClickable(false);
            } else {
                b.setOnClickListener(v -> answer(q, idx));
            }
            c.addView(b, Page.full(0, ui.dp(8)));
        }
        if (answered) {
            boolean right = q.right(quizChosen);
            TextView fb = ui.text(17, right ? green : ui.danger, Ui.MEDIUM);
            fb.setText(right ? getString(R.string.class_quiz_right)
                    : getString(R.string.class_quiz_wrong, article ? q.word.de : q.choices.get(q.answer)));
            Ui.bidi(fb);
            fb.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            c.addView(fb, Page.full(ui.dp(8), ui.dp(10)));
            TextView next = ui.pill(getString(R.string.next), true);
            next.setOnClickListener(v -> {
                quizAt++;
                quizChosen = -1;
                draw(false);
            });
            c.addView(next, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50)));
        }
    }

    private void answer(ClassPlan.Question q, int choice) {
        if (quizChosen >= 0) return;
        quizChosen = choice;
        boolean right = q.right(choice);
        if (right) quizRight++;
        else quizMissed.add(quizAt);
        nb.practiced(right, System.currentTimeMillis());      // the progress page and the streak count it
        draw(true);
        if (right) Speech.speak(this, q.word.de, Lang.DE);
    }

    private void quizSummary(ClassBook.Lektion k, List<ClassPlan.Question> qs) {
        LinearLayout c = page.content;
        LinearLayout box = box(ui.accentSoft);
        TextView t = ui.text(24, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.class_quiz_done, quizRight, qs.size()));
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(R.string.class_quiz_note);
        box.addView(n, Page.full(ui.dp(6), 0));
        c.addView(box, Page.full(0, ui.dp(14)));
        List<ClassBook.Word> missed = new ArrayList<>();
        for (int i : quizMissed) if (i >= 0 && i < qs.size() && !missed.contains(qs.get(i).word)) missed.add(qs.get(i).word);
        String folder = ClassPlan.folder(k);
        if (!missed.isEmpty()) {
            c.addView(section(getString(R.string.class_quiz_missed)));
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setBackground(ui.round(ui.surface, 18));
            list.setClipToOutline(true);
            for (ClassBook.Word w : missed) list.addView(wordRow(w, folder));
            c.addView(list, Page.full(0, ui.dp(10)));
            boolean any = false;
            for (ClassBook.Word w : missed) if (!isSaved(w)) any = true;
            if (any) {
                TextView add = ui.pill(getString(R.string.class_quiz_add_missed), false);
                add.setOnClickListener(Ui.once(v -> {
                    // a word with a card already (reviewed before, or taken off) keeps its own translation and folder
                    int added = saveWords(missed, folder);
                    Toast.makeText(this, getResources().getQuantityString(R.plurals.class_added, added, added, folder),
                            Toast.LENGTH_LONG).show();
                    draw(true);
                }));
                c.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48)));
            }
        }
        TextView again = ui.pill(getString(R.string.class_quiz_again), true);
        again.setOnClickListener(Ui.once(v -> startQuiz()));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(50));
        ap.topMargin = ui.dp(10);
        c.addView(again, ap);
        TextView back = ui.pill(getString(R.string.class_quiz_back, k.number), false);
        back.setOnClickListener(Ui.once(v -> onBackPressed()));     // to the place of the page the quiz began at
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(48));
        bp.topMargin = ui.dp(8);
        c.addView(back, bp);
    }

    // ------------------------------------------------------------------ Undo

    private LinearLayout undoBar;
    private TextView undoText;
    private Runnable undoAction;
    private final Runnable hideUndo = () -> {
        if (undoBar != null) undoBar.setVisibility(View.GONE);
        undoAction = null;
    };

    /** Shows {@code text} with Undo for 8 seconds (as in a lesson and in Saved words). */
    private void showUndo(String text, Runnable undo) {
        undoText.setText(text);
        undoAction = undo;
        undoBar.setVisibility(View.VISIBLE);
        Feel.appear(undoBar);
        undoBar.announceForAccessibility(text);
        undoBar.removeCallbacks(hideUndo);
        undoBar.postDelayed(hideUndo, 8000);
    }

    private View buildUndoBar() {
        undoBar = new LinearLayout(this);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setPadding(ui.dp(18), ui.dp(4), ui.dp(6), ui.dp(4));
        undoBar.setMinimumHeight(ui.dp(52));
        undoBar.setBackground(ui.round(ui.dark ? 0xFFE6E9EE : 0xFF232A33, 14));
        undoText = ui.line(14, ui.dark ? 0xFF12161C : 0xFFF2F4F7, Ui.REGULAR);
        undoBar.addView(undoText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView undo = ui.text(14, ui.dark ? 0xFF2563EB : 0xFF7AB0FF, Ui.MEDIUM);
        undo.setText(R.string.undo);
        undo.setGravity(Gravity.CENTER);
        undo.setMinHeight(ui.dp(48));
        undo.setMinWidth(ui.dp(48));
        undo.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        undo.setBackground(ui.ripple(null, 0));
        undo.setOnClickListener(v -> {
            Runnable r = undoAction;
            hideUndo.run();
            if (r != null) r.run();
        });
        undoBar.addView(undo);
        undoBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(ui.sidePadding(640, 12), 0, ui.sidePadding(640, 12), ui.dp(12));
        undoBar.setLayoutParams(lp);
        return undoBar;
    }

    // ------------------------------------------------------------------ the card on Home

    /**
     * Home's "My class · Lektion N — continue" card, or null: shown once a Lektion was opened, while German is
     * being learned and the card is not hidden. Its × hides it (it can be shown again at the end of My class).
     */
    static View homeCard(Activity a, Ui ui, Store store) {
        int n = store.classLektion();
        // a Lektion of the book only (Store takes 1 to ClassPlan.MAX_LEKTION; the plan checks it has no more)
        if (n <= 0 || n > ClassPlan.MAX_LEKTION || !store.classCard() || store.learning() != Lang.DE) return null;
        LinearLayout card = new LinearLayout(a);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(ui.ripple(ui.round(ui.surface, 20), 20));
        card.setPadding(ui.dp(16), ui.dp(6), ui.dp(4), ui.dp(6));
        card.setMinimumHeight(ui.dp(64));
        ImageView icon = new ImageView(a);
        icon.setImageDrawable(Icons.of(Icons.Kind.BOOK, ui.accent));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(icon, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.line(13, ui.accent, Ui.MEDIUM);
        t.setText(a.getString(R.string.class_home_title, ClassBook.BOOK));
        texts.addView(t);
        TextView s = ui.line(17, ui.text, Ui.MEDIUM);
        s.setText(a.getString(R.string.class_home_text, n));
        texts.addView(s, Page.full(ui.dp(3), 0));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        card.addView(texts, tp);
        ImageButton hide = ui.iconButton(Icons.Kind.CLOSE, ui.sub, a.getString(R.string.class_home_hide_card));
        hide.setOnClickListener(v -> {
            store.setClassCard(false);
            if (card.getParent() instanceof ViewGroup) ((ViewGroup) card.getParent()).removeView(card);
            Toast.makeText(a, R.string.class_home_hidden, Toast.LENGTH_LONG).show();
        });
        card.addView(hide, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.setContentDescription(a.getString(R.string.class_home_title, ClassBook.BOOK) + ". " + a.getString(R.string.class_home_text, n));
        card.setOnClickListener(Ui.once(v -> a.startActivity(new Intent(a, ClassActivity.class).putExtra(EXTRA_LEKTION, n))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(8);
        card.setLayoutParams(lp);
        return card;
    }
}
