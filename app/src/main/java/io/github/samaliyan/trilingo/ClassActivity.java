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
import android.widget.HorizontalScrollView;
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
 * do before and after class, its words by theme (save one, "Learn 8 new words", "Quiz me"), its grammar lessons,
 * its questions, notes and writing tasks (checked as the grammar's "Now you" is); a short quiz over its words, and
 * three drills of one kind each (meanings, der · die · das, plurals) over its words or the whole book's. Only the
 * book is here: its words have cards of their own ({@link ClassWords}), reviewed here and not with the saved words. The plan and the data files are read in the background; the page is drawn again
 * when the learner comes back from a lesson. {@link #homeCard} is the "Lektion N — continue" card of Home.
 */
public final class ClassActivity extends Activity {
    private UndoBar undoBar;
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
    static void load(Context c, Runnable done) {
        Context app = c.getApplicationContext();
        Runnable then = () -> Lexicon.load(app, () -> new Handler(Looper.getMainLooper()).post(done));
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
                        Store.classWords(app);          // (and the saved words)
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

    /** The Lektion numbered {@code n} once the plan is read ({@link #load}); null before, or when there is none. */
    static ClassBook.Lektion lektionOf(int n) {
        synchronized (ClassActivity.class) {
            return book == null ? null : ClassBook.byNumber(book, n);
        }
    }

    /** The plan once read ({@link #load}); null before, or when it could not be read. */
    static List<ClassBook.Lektion> plan() {
        synchronized (ClassActivity.class) {
            return book;
        }
    }

    /**
     * The Lektion's words Learn can still teach, in the plan's order ({@link ClassPlan#toLearn}): what "Learn N new
     * words" counts and the lesson takes. Not a word whose letters Learn holds for another word ("Leben" met,
     * "leben" not).
     */
    static List<ClassBook.Word> toLearn(Course course, Notebook nb, List<ClassBook.Word> words) {
        return ClassPlan.toLearn(words, w -> status(course, nb, w), w -> ClassPlan.taken(course, w));
    }

    /**
     * Where the learner is with a word ({@link ClassPlan#status}): the course (Learn) and the saved words, under
     * any of the word's spellings ({@link ClassPlan#forms}: "Name", "der Name"; "sich freuen", "freuen").
     */
    static int status(Course course, Notebook nb, ClassBook.Word w) {
        int stage = -1;
        for (String f : ClassPlan.forms(w)) {
            Course.WordState s = course.state(Lang.DE, f);
            if (s != null && ClassPlan.fits(w, s.word)) stage = Math.max(stage, s.stage);
        }
        Notebook.Card c = ClassPlan.card(w, f -> nb.taught(Lang.DE, f, ClassPlan.back(w)));
        return ClassPlan.status(stage, c != null && c.saved, c == null ? 0 : c.reps, c == null ? 0 : c.interval);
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
    /** Opened at a Lektion (the "continue" card of Home): Back from it returns to where it was opened from. */
    private boolean openedAtLektion;
    /** Counts the loads: an older answer does not draw. */
    private int gen;
    private int themeAtStart, scaleAtStart;
    /** Themes whose words are all shown ("Show all"). */
    private final Set<String> openThemes = new HashSet<>();
    /** The part of a Lektion page shown: its overview (what to do next), words, grammar, reading, writing. */
    private int part;
    private static final int OVERVIEW = 0, WORDS = 1, GRAMMAR = 2, WRITING = 4, QUESTIONS = 5, NOTES = 6;
    /** The kind of words the Words part shows ({@link ClassPlan#kind}; -1: all). */
    private int wordKind = -1;
    /** The search of the list (the book's words, questions, subjects …): its field, kept while the list is drawn anew. */
    private EditText search;
    private LinearLayout found, lektionList;
    private String query = "";
    /** The whole book by kind shown in place of the list ({@link ClassPlan#ALL_QUESTIONS} …); -1: the list. */
    private int allKind = -1;
    /** Where the page of the book by kind was scrolled to when a Lektion was opened from it. */
    private int allY;
    /** Lektionen whose words are all shown on the page of the book by kind ("Show all"). */
    private final Set<Integer> allOpen = new HashSet<>();
    /** The notes in one place: only of this kind ("": all), and only the ones not ticked yet. */
    private String noteKind = "";
    private boolean notesOpen;
    /** How many of each kind the book has (as {@link ClassPlan#everything} finds them), counted once. */
    private int[] allCounts;
    private final Runnable searchNow = this::showFound;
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

    // Quiz me: running, its questions (from the seed and what the phone could do when it began: say words aloud,
    // hear the learner), where it is, the answer (-1 none yet; a button's index, a typed word's grade, a said word
    // right or wrong), the misses, what was typed (the draft before Check) and what the recogniser heard last
    private boolean quizOn, quizSpeak, quizHear;
    private long quizSeed;
    private int quizAt, quizRight, quizChosen = -1;
    private ArrayList<Integer> quizMissed = new ArrayList<>();
    private String quizTyped = "", quizHeard = "";
    private List<ClassPlan.Question> quiz;
    /**
     * Each word's status when the quiz began, a digit a word in the Lektion's order: the questions' order rests on
     * it, so a word saved during the quiz does not reorder them (and the misses) when the screen is made anew.
     */
    private String quizStatus;
    /** What is asked: -1 a mix of a Lektion's words ("Quiz me"), else one kind ({@link ClassWords#DRILLS}); on the list: of the whole book. */
    private int quizKind = -1;
    /** The question the speech recogniser was started for: its answer counts only while that one is shown. */
    private int quizSayingAt = -1;
    /** The question last said aloud by itself (a word to hear is said once when its question is shown). */
    private int quizSpokenAt = -1;
    /** What the recogniser heard while the plan was still loading (after the screen was made again): used once read. */
    private ArrayList<String> pendingHeard;
    private Boolean canHear;
    private static final int SPEECH = 7;
    /**
     * When the question shown was answered, and when Next was tapped: Next takes no tap just after an answer, and
     * the next question no answer just after Next (a double tap's second one lands on the page drawn anew).
     */
    private long quizAnsweredAt, quizNextAt;
    /**
     * "Quiz me" was tapped: the quiz begins once the voice engine has answered (its words to hear need a German
     * voice), or after a moment without them when it is slow.
     */
    private boolean quizWaiting;
    private final Runnable quizVoice = () -> {
        if (!quizWaiting) return;
        quizWaiting = false;
        page.content.removeCallbacks(this.quizVoice);
        if (!isFinishing() && !isDestroyed()) beginQuiz();
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        explain = store.explainLang();
        themeAtStart = store.look();             // the light/dark choice and the style
        scaleAtStart = store.textScale();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        page = new Page(this, ui, getString(R.string.class_title));
        undoBar = new UndoBar(this, ui, page.root);     // "Removed from your words · Undo" after a star is tapped off
        if (saved != null) {
            shown = saved.getInt("shown", 0);
            part = saved.getInt("part", OVERVIEW);
            wordKind = saved.getInt("wordKind", -1);
            query = saved.getString("query", "");
            allKind = saved.getInt("allKind", -1);
            if (allKind >= ClassPlan.ALL_KINDS) allKind = -1;
            allY = saved.getInt("allY");
            noteKind = saved.getString("noteKind", "");
            notesOpen = saved.getBoolean("notesOpen");
            ArrayList<Integer> ao = saved.getIntegerArrayList("allOpen");
            if (ao != null) allOpen.addAll(ao);
            quizOn = saved.getBoolean("quizOn");
            quizSeed = saved.getLong("quizSeed");
            quizStatus = saved.getString("quizStatus");
            quizKind = saved.getInt("quizKind", -1);
            quizAt = saved.getInt("quizAt");
            quizRight = saved.getInt("quizRight");
            quizChosen = saved.getInt("quizChosen", -1);
            ArrayList<Integer> m = saved.getIntegerArrayList("quizMissed");
            if (m != null) quizMissed = m;
            quizSpeak = saved.getBoolean("quizSpeak");
            quizHear = saved.getBoolean("quizHear");
            quizTyped = saved.getString("quizTyped", "");
            quizHeard = saved.getString("quizHeard", "");
            quizSayingAt = saved.getInt("quizSayingAt", -1);
            pendingHeard = saved.getStringArrayList("pendingHeard");
            quizSpokenAt = quizAt;                      // said before the screen turned: not again by itself
            ArrayList<String> open = saved.getStringArrayList("openThemes");
            if (open != null) openThemes.addAll(open);
            listY = saved.getInt("listY");
            lektionY = saved.getInt("lektionY");
            restoreY = saved.getInt("scrollY", -1);
            openedAtLektion = saved.getBoolean("openedAtLektion");
        } else {
            shown = Math.max(0, getIntent().getIntExtra(EXTRA_LEKTION, 0));
            openedAtLektion = shown > 0;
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
            nb = Store.classWords(this);
            course = Store.course(this);
            gp = Store.grammarProgress(this);
            log = Store.writing(this);
            ready = true;
            tidyShared();
            if (shown > 0 && lektion(shown) != null) store.setClassLektion(shown);
            if (pendingHeard != null) {
                List<String> h = pendingHeard;
                pendingHeard = null;
                heard(h);
            }
            int y = Math.max(0, restoreY);
            restoreY = -1;
            drawAt(y);
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("shown", shown);
        out.putInt("part", part);
        out.putInt("wordKind", wordKind);
        out.putString("query", query);
        out.putBoolean("quizOn", quizOn);
        out.putLong("quizSeed", quizSeed);
        out.putString("quizStatus", quizStatus);
        out.putInt("quizKind", quizKind);
        out.putInt("quizAt", quizAt);
        out.putInt("quizRight", quizRight);
        out.putInt("quizChosen", quizChosen);
        out.putIntegerArrayList("quizMissed", quizMissed);
        out.putBoolean("quizSpeak", quizSpeak);
        out.putBoolean("quizHear", quizHear);
        out.putString("quizTyped", quizTyped);
        out.putString("quizHeard", quizHeard);
        if (pendingHeard != null) out.putStringArrayList("pendingHeard", pendingHeard);
        out.putInt("quizSayingAt", quizSayingAt);
        out.putStringArrayList("openThemes", new ArrayList<>(openThemes));
        out.putInt("listY", listY);
        out.putInt("allKind", allKind);
        out.putInt("allY", allY);
        out.putString("noteKind", noteKind);
        out.putBoolean("notesOpen", notesOpen);
        out.putIntegerArrayList("allOpen", new ArrayList<>(allOpen));
        out.putInt("lektionY", lektionY);
        out.putBoolean("openedAtLektion", openedAtLektion);
        // not drawn yet (turned again while loading): the place it was to be drawn at
        out.putInt("scrollY", ready ? page.scroll.getScrollY() : Math.max(0, restoreY));
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.look() != themeAtStart || store.textScale() != scaleAtStart) {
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
        // a quiz still waiting for the voice engine does not begin behind another screen: "Quiz me" is tapped again
        quizWaiting = false;
        page.content.removeCallbacks(quizVoice);
        handler.removeCallbacks(saveDraft);
        if (log != null) log.save();
    }

    @Override protected void onDestroy() {
        if (undoBar != null) undoBar.hide();
        handler.removeCallbacks(searchNow);             // a search typed just before the screen closed
        Speech.cancel(quizVoice);
        Speech.stop();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        quizWaiting = false;                            // a quiz still waiting for the voice engine is not wanted now
        if (quizOn) {
            ClassBook.Lektion k = ready ? lektion(shown) : null;
            int last = !ready || k == null && quizKind < 0 ? -1 : questions(k).size() - 1;
            boolean begun = quizAt > 0 || quizChosen >= 0, over = quizAt > last || quizAt == last && quizChosen >= 0;
            // (its score is not kept: only the words practised count)
            LeaveRound.ask(this, ui, begun && !over, R.string.round_quit_lost, () -> {
                hideKeyboard(page.content);             // the top bar's arrow leaves a typed answer's keyboard open
                quizOn = false;
                quiz = null;
                if (ready) drawAt(lektionY);         // the Lektion page where the quiz was started
            });
            return;
        }
        // opened at a Lektion from Home: back to Home (the list is a tap away in the Learn tab)
        if (shown != 0 && ready && !openedAtLektion) {
            shown = 0;
            drawAt(allKind >= 0 ? allY : listY);     // the list (or the book by kind) where the Lektion was opened
            return;
        }
        // the book by kind: back to the list
        if (shown == 0 && allKind >= 0 && ready) {
            allKind = -1;
            allOpen.clear();
            drawAt(listY);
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
        marks.clear();
        ClassBook.Lektion k = lektion(shown);
        if (shown != 0 && k == null) shown = 0;
        if (k == null) openedAtLektion = false;         // on the list now: Back from a Lektion comes back to it
        if (quizOn && book != null && (k != null || quizKind >= 0)) quizStep(k);
        else if (k == null && allKind >= 0 && book != null) allPage(allKind);
        else if (k == null) list();
        else lektionPage(k);
        drawnState = drawnFrom();
        page.scroll.post(() -> page.scroll.scrollTo(0, y));
    }

    /**
     * What the page shown is drawn from, in one string: each word's state and whether it is saved, the grammar
     * lessons' states, the writing tasks, the drills, the folder's review (or, on the
     * list, each Lektion's progress). Back from another screen the page is drawn again only when this changed.
     */
    private String drawnFrom() {
        if (!ready) return "";
        StringBuilder b = new StringBuilder();
        long now = System.currentTimeMillis();
        ClassBook.Lektion k = lektion(shown);
        b.append(shown).append(quizOn).append('|').append(store.classLektion()).append(store.classCard()).append('|');
        if (k == null && allKind >= 0) {
            // the book by kind: its words' states and stars
            b.append(allKind).append('|');
            if (ClassPlan.wordKind(allKind) >= 0 || allKind == ClassPlan.ALL_PREFIXES || allKind == ClassPlan.ALL_PLURALS)
                for (ClassPlan.Hit h : ClassPlan.everything(book, allKind)) b.append(status(h.word)).append(isSaved(h.word) ? 's' : '-');
            return b.toString();
        }
        if (k == null) {
            if (book != null) for (ClassBook.Lektion x : book) {
                ClassPlan.Progress p = progress(x);
                b.append(p.known).append(',').append(p.lessonsDone).append(',').append(p.writingDone).append(';');
            }
            grammarState(b, ClassPlan.WHICH_WORD, now);      // the row of "Everything in one place"
            drillState(b);
            b.append(nb.count(null)).append(',').append(nb.due(null, Lang.DE, null, now, Integer.MAX_VALUE).size());
            return b.toString();
        }
        for (ClassBook.Word w : k.words) {
            Notebook.Card c = card(w);
            b.append(status(w)).append(c != null && c.saved ? 's' : '-');
        }
        b.append('|');
        for (String id : k.grammar) grammarState(b, id, now);
        for (int i = 0; i < k.writing.size(); i++) b.append(log.done(ClassPlan.writingId(k, i)) ? 'w' : '-');
        b.append('|');
        drillState(b);
        String folder = ClassPlan.folder(k);
        int saved = nb.count(folder);
        b.append('|').append(saved).append(',').append(saved == 0 ? 0 : nb.due(folder, Lang.DE, null, now, 1000).size())
                .append('|').append(store.learning().code);
        return b.toString();
    }

    /** What the rows of the drills show. */
    private void drillState(StringBuilder b) {
        b.append(store.classDrill(true).size()).append(',').append(store.classDrill(false).size()).append('|');
    }

    private void open(int number) {
        open(number, OVERVIEW);
    }

    private void open(int number, int which) {
        open(number, which, null);
    }

    /** Opens a Lektion at a part; {@code theme}: a word group shown whole (the Words part), or null. */
    private void open(int number, int which, String theme) {
        if (shown == 0 && !quizOn) {
            if (allKind >= 0) allY = page.scroll.getScrollY();
            else listY = page.scroll.getScrollY();
        }
        shown = number;
        part = which;
        wordKind = -1;
        quizOn = false;
        quiz = null;
        openThemes.clear();
        if (theme != null) openThemes.add(theme);
        store.setClassLektion(number);
        draw(false);
    }

    // ------------------------------------------------------------------ what the learner has done

    /** Where the learner is with a word ({@link #status(Course, Notebook, ClassBook.Word)}). */
    private int status(ClassBook.Word w) {
        return status(course, nb, w);
    }

    /** Shared nouns' cards under their article ({@link ClassPlan#tidyShared}). On the main thread, as the saved words are. */
    private void tidyShared() {
        if (book == null || nb == null) return;            // the plan could not be read: nothing to tidy
        ClassPlan.tidyShared(nb, book);
        // a word of the book the learner saved elsewhere comes here too (once; looked for when the saved words changed)
        Notebook own = Store.notebook(this);
        if (own.changes == cameAt) return;
        Set<String> came = ClassWords.adopt(own, nb, book, store.classCame());
        if (!came.isEmpty()) store.addClassCame(came);
        cameAt = own.changes;
    }

    /** {@link Notebook#changes} of the saved words when they were looked through for words of the book; -1: not yet. */
    private static int cameAt = -1;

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
        return ClassPlan.card(w, f -> nb.taught(Lang.DE, f, ClassPlan.back(w)));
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
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ap.topMargin = ui.dp(12);
            c.addView(again, ap);
            return;
        }
        c.addView(searchField(), Page.full(0, ui.dp(10)));
        found = new LinearLayout(this);
        found.setOrientation(LinearLayout.VERTICAL);
        c.addView(found, Page.full());
        lektionList = new LinearLayout(this);
        lektionList.setOrientation(LinearLayout.VERTICAL);
        c.addView(lektionList, Page.full());
        c = lektionList;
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
            LinearLayout.LayoutParams gp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gp2.topMargin = ui.dp(12);
            box.addView(go, gp2);
            c.addView(box, Page.full(0, ui.dp(14)));
        }
        c.addView(practiceBox(null), Page.full(0, ui.dp(14)));
        c.addView(allBox(), Page.full(0, ui.dp(14)));
        for (ClassBook.Lektion k : book) c.addView(lektionRow(k, cont != null && k.number == cont.number), Page.full(0, ui.dp(8)));
        footer(c);
        showFound();
    }

    // ------------------------------------------------------------------ the search of the book

    /** The search field of the list: made once, so a redraw keeps what is typed (and the keyboard). */
    private View searchField() {
        if (search != null) {
            View f = (View) search.getParent();
            if (f.getParent() != null) ((ViewGroup) f.getParent()).removeView(f);
            return f;
        }
        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setBackground(ui.outline(ui.surface, ui.fieldLine, 22));
        field.setPadding(ui.dp(14), 0, ui.dp(2), 0);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(Icons.Kind.SEARCH, ui.sub));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        field.addView(icon, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        search = new EditText(this);
        search.setId(R.id.class_search);
        search.setSaveEnabled(false);                   // the query is kept by the activity (it is made anew)
        search.setBackground(null);
        search.setHint(R.string.class_search_hint);
        search.setHintTextColor(ui.sub);
        search.setTextColor(ui.text);
        ui.textSize(search, 16);
        search.setSingleLine(true);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(ui.dp(10), ui.dp(10), ui.dp(6), ui.dp(10));
        Ui.bidi(search);
        search.setText(query);
        field.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton clear = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.clear));
        clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        clear.setOnClickListener(v -> search.setText(""));
        field.addView(clear, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                ClassActivity.this.query = e.toString();
                clear.setVisibility(e.length() == 0 ? View.GONE : View.VISIBLE);
                ClassActivity.this.handler.removeCallbacks(ClassActivity.this.searchNow);
                // the results once typing pauses; an emptied field shows the Lektionen at once
                if (e.length() == 0) ClassActivity.this.showFound();
                else ClassActivity.this.handler.postDelayed(ClassActivity.this.searchNow, 250);
            }
        });
        search.setOnEditorActionListener((v, id, ev) -> {
            hideKeyboard(search);
            return true;
        });
        return field;
    }

    /** What the query finds in the book, in place of the Lektionen (which come back when the field is empty). */
    private void showFound() {
        if (found == null || lektionList == null || shown != 0 || quizOn) return;
        found.removeAllViews();
        marks.clear();                                  // the list's only word rows are the found ones
        String q = query.trim();
        // one letter (or only signs) is no search yet: the Lektionen stay
        if (!ClassPlan.searchable(q) || book == null) {
            lektionList.setVisibility(View.VISIBLE);
            return;
        }
        lektionList.setVisibility(View.GONE);
        final int max = ClassPlan.PER_KIND;
        Grammar g = Lexicon.grammar();
        List<ClassPlan.Hit> hits = ClassPlan.search(book, q, id -> {
            Grammar.Lesson l = g == null ? null : g.get(id);
            return l == null ? null : l.title(explain);
        }, id -> lessonLines(g, id), max);
        if (hits.isEmpty()) {
            TextView none = ui.text(15, ui.sub, Ui.REGULAR);
            none.setText(getString(R.string.class_search_none, q));
            Ui.bidi(none);
            found.addView(none, Page.full(ui.dp(4), 0));
            return;
        }
        int kind = -1, inKind = 0;
        boolean more = false;
        LinearLayout box = null;
        for (ClassPlan.Hit h : hits) {
            if (h.kind != kind) {
                kind = h.kind;
                inKind = 0;
                found.addView(section(getString(foundTitle(kind))));
                box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setBackground(ui.round(ui.surface, 18));
                box.setClipToOutline(true);
                found.addView(box, Page.full(0, ui.dp(4)));
            }
            // one more than shown of a kind: there are more of it
            if (++inKind > max) more = true;
            else box.addView(hitRow(h, g));
        }
        if (more) {
            TextView note = ui.text(13, ui.sub, Ui.REGULAR);
            note.setText(getString(R.string.class_search_more, max));
            found.addView(note, Page.full(ui.dp(10), 0));
        }
    }

    /** A grammar lesson's text as the search reads it: the explanation's lines and the rows of its tables. */
    private List<String> lessonLines(Grammar g, String id) {
        Grammar.Lesson l = g == null ? null : g.get(id);
        if (l == null) return java.util.Collections.emptyList();
        List<String> out = new ArrayList<>(l.body(explain));
        for (List<String[]> table : l.tables) for (String[] row : table) out.add(String.join(" – ", row));
        return out;
    }

    private static int foundTitle(int kind) {
        switch (kind) {
            case ClassPlan.HIT_LEKTION: return R.string.class_found_lektionen;
            case ClassPlan.HIT_GROUP: return R.string.class_found_groups;
            case ClassPlan.HIT_CAN: return R.string.class_found_can;
            case ClassPlan.HIT_QUESTION: return R.string.class_found_questions;
            case ClassPlan.HIT_WORD: return R.string.class_found_words;
            case ClassPlan.HIT_GRAMMAR: return R.string.class_found_grammar;
            default: return R.string.class_found_tips;
        }
    }

    // ------------------------------------------------------------------ the whole book by kind

    /** The kinds of the book by kind, in the order the chips show them. */
    private static final int[] ALL_ORDER = {ClassPlan.ALL_TIPS, ClassPlan.ALL_GRAMMAR, ClassPlan.ALL_QUESTIONS, ClassPlan.ALL_CAN,
            ClassPlan.ALL_GROUPS, ClassPlan.ALL_DER, ClassPlan.ALL_DIE, ClassPlan.ALL_DAS,
            ClassPlan.ALL_PLURALS, ClassPlan.ALL_VERBS, ClassPlan.ALL_PREFIXES, ClassPlan.ALL_PHRASES, ClassPlan.ALL_OTHER};

    /** A chip's text: the kind and how many the book has of it ("Questions · 282"). */
    private String allChipText(int what) {
        if (allCounts == null) {
            allCounts = new int[ClassPlan.ALL_KINDS];
            for (int i = 0; i < ClassPlan.ALL_KINDS; i++) allCounts[i] = ClassPlan.everything(book, i).size();
        }
        int n = allCounts[what];
        switch (what) {
            case ClassPlan.ALL_QUESTIONS: return getString(R.string.class_all_questions, n);
            case ClassPlan.ALL_CAN: return getString(R.string.class_all_can, n);
            case ClassPlan.ALL_TIPS: return getString(R.string.class_all_tips, n);
            case ClassPlan.ALL_GRAMMAR: return getString(R.string.class_all_grammar, n);
            case ClassPlan.ALL_GROUPS: return getString(R.string.class_all_groups, n);
            case ClassPlan.ALL_DER: return getString(R.string.class_kind_der, n);
            case ClassPlan.ALL_DIE: return getString(R.string.class_kind_die, n);
            case ClassPlan.ALL_DAS: return getString(R.string.class_kind_das, n);
            case ClassPlan.ALL_VERBS: return getString(R.string.class_kind_verbs, n);
            case ClassPlan.ALL_PREFIXES: return getString(R.string.class_all_prefixes, n);
            case ClassPlan.ALL_PLURALS: return getString(R.string.class_all_plurals, n);
            case ClassPlan.ALL_PHRASES: return getString(R.string.class_kind_phrases, n);
            default: return getString(R.string.class_kind_other, n);
        }
    }

    /** A chip of the book by kind; a tap shows that kind of all the Lektionen. */
    private TextView allChip(int what, boolean on) {
        TextView chip = ui.pill(allChipText(what), on);
        int wk = ClassPlan.wordKind(what);
        if (!on && wk >= ClassPlan.KIND_DER && wk <= ClassPlan.KIND_DAS) {
            chip.setTextColor(WordSheet.articleColor(ui, wk == ClassPlan.KIND_DER ? "der" : wk == ClassPlan.KIND_DIE ? "die" : "das"));
        }
        chip.setSelected(on);
        chip.setContentDescription(chip.getText());
        chip.setOnClickListener(v -> {
            if (allKind == what) return;
            if (allKind < 0) listY = page.scroll.getScrollY();
            hideKeyboard(v);
            allKind = what;
            allOpen.clear();
            drawAt(0);
        });
        return chip;
    }

    /**
     * The kinds of the book in one row that moves sideways, {@code what} chosen (-1: none, the list's box); the
     * chosen one is scrolled into view.
     */
    private HorizontalScrollView chipRow(int what) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        LinearLayout tabs = new LinearLayout(this);
        TextView on = null;
        for (int x : ALL_ORDER) {
            TextView chip = allChip(x, x == what);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ui.dp(8);
            tabs.addView(chip, lp);
            if (x == what) on = chip;
        }
        hsv.addView(tabs);
        TextView chosen = on;
        if (chosen != null) hsv.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                int want = chosen.getRight() + ClassActivity.this.ui.dp(16) - v.getWidth();
                if (want > 0) v.scrollTo(want, 0);
            }
        });
        return hsv;
    }

    /** The box of the list that opens the book by kind: every question, word of an article, tip … of all Lektionen. */
    private View allBox() {
        LinearLayout box = box(ui.surface);
        TextView t = ui.text(17, ui.text, Ui.MEDIUM);
        t.setText(R.string.class_all_title);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        box.addView(t);
        TextView s = ui.text(13, ui.sub, Ui.REGULAR);
        s.setText(R.string.class_all_sub);
        s.setLineSpacing(0, 1.2f);
        box.addView(s, Page.full(ui.dp(3), ui.dp(10)));
        // one row that moves sideways: the kinds wrapped in lines took most of the screen and hid the Lektionen
        box.addView(chipRow(-1), Page.full());
        // and the one page with every "which word with what" of the book (um, am, im, bei, als, nach, zu …)
        Grammar g = Lexicon.grammar();
        Grammar.Lesson which = g == null ? null : g.get(ClassPlan.WHICH_WORD);
        if (which != null) box.addView(grammarRow(which, System.currentTimeMillis()), Page.full(ui.dp(12), 0));
        return box;
    }

    /**
     * One kind of the whole book: all its questions (or words of an article, tips …) from every Lektion, under
     * the Lektion each is of; the grammar lessons once each, with the Lektionen they are in; the verbs with a
     * prefix by their prefix. A tap opens the Lektion at it; Back comes back here.
     */
    private void allPage(int what) {
        page.title.setText(R.string.class_all_title);
        LinearLayout c = page.content;
        c.addView(chipRow(what), Page.full(0, ui.dp(10)));

        List<ClassPlan.Hit> hits = ClassPlan.everything(book, what);
        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(getString(allIntro(what), hits.size()));
        intro.setLineSpacing(0, 1.25f);
        Ui.bidi(intro);
        c.addView(intro, Page.full(0, ui.dp(6)));
        Grammar g = Lexicon.grammar();
        if (what == ClassPlan.ALL_TIPS) {
            allNotes(c);
            return;
        }
        if (what == ClassPlan.ALL_GRAMMAR) {
            LinearLayout list = allList(c);
            for (ClassPlan.Hit h : hits) {
                List<Integer> in = ClassPlan.lektionenOf(book, h.text);
                StringBuilder nums = new StringBuilder();
                for (int n : in) nums.append(nums.length() == 0 ? "" : ", ").append(n);
                list.addView(hitRow(h, g, getString(R.string.class_all_in, nums.toString())));
            }
            return;
        }
        if (what == ClassPlan.ALL_PREFIXES) {
            // the separable prefixes, then the ones that stay on; under each prefix its verbs
            int rank = -1;
            String prefix = null;
            LinearLayout list = null;
            for (ClassPlan.Hit h : hits) {
                if (h.rank != rank) {
                    rank = h.rank;
                    prefix = null;
                    c.addView(section(getString(rank == 0 ? R.string.class_prefix_off : R.string.class_prefix_on)));
                    TextView how = ui.text(13, ui.sub, Ui.REGULAR);
                    how.setText(rank == 0 ? R.string.class_prefix_off_how : R.string.class_prefix_on_how);
                    how.setLineSpacing(0, 1.2f);
                    c.addView(how, Page.full(0, ui.dp(4)));
                }
                if (!h.text.equals(prefix)) {
                    prefix = h.text;
                    TextView ph = ui.text(15, ui.text, Ui.MEDIUM);
                    ph.setText(prefix + "-");
                    ph.setTextDirection(View.TEXT_DIRECTION_LTR);
                    if (android.os.Build.VERSION.SDK_INT >= 28) ph.setAccessibilityHeading(true);
                    c.addView(ph, Page.full(ui.dp(10), ui.dp(6)));
                    list = allList(c);
                }
                list.addView(wordRow(h.word, ClassPlan.folder(h.lektion),
                        getString(R.string.class_found_in, h.lektion.number, h.lektion.title)));
            }
            return;
        }
        if (what == ClassPlan.ALL_PLURALS) {
            // the nouns by how their plural is made (-e, -en, -s …), each group a few at first ("Show all")
            int i = 0;
            while (i < hits.size()) {
                int pattern = hits.get(i).rank;
                int end = i;
                while (end < hits.size() && hits.get(end).rank == pattern) end++;
                int n = end - i;
                c.addView(section(getString(PLURAL_TITLES[pattern], n)));
                TextView how = ui.text(13, ui.sub, Ui.REGULAR);
                how.setText(PLURAL_HOW[pattern]);
                how.setLineSpacing(0, 1.2f);
                c.addView(how, Page.full(0, ui.dp(6)));
                LinearLayout list = allList(c);
                boolean all = allOpen.contains(pattern) || n <= ClassPlan.SHOWN_PER_THEME + 2;
                int shownHere = all ? n : ClassPlan.SHOWN_PER_THEME;
                for (int j = i; j < i + shownHere; j++) {
                    ClassPlan.Hit x = hits.get(j);
                    list.addView(wordRow(x.word, ClassPlan.folder(x.lektion),
                            getString(R.string.class_found_in, x.lektion.number, x.lektion.title)));
                }
                if (!all) {
                    TextView more = ui.pill(getString(R.string.class_show_all, n), false);
                    more.setOnClickListener(v -> {
                        allOpen.add(pattern);
                        draw(true);
                    });
                    c.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                i = end;
            }
            return;
        }
        // the rest under the Lektion each is of; a Lektion's many words a few at first ("Show all")
        boolean words = ClassPlan.wordKind(what) >= 0;
        int i = 0;
        while (i < hits.size()) {
            ClassBook.Lektion k = hits.get(i).lektion;
            int end = i;
            while (end < hits.size() && hits.get(end).lektion == k) end++;
            TextView h = ui.text(15, ui.text, Ui.MEDIUM);
            h.setText(getString(R.string.class_found_in, k.number, k.title) + "  ·  " + (end - i));
            if (android.os.Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
            c.addView(h, Page.full(ui.dp(12), ui.dp(6)));
            LinearLayout list = allList(c);
            int n = end - i;
            boolean all = !words || allOpen.contains(k.number) || n <= ClassPlan.SHOWN_PER_THEME + 2;
            int shownHere = all ? n : ClassPlan.SHOWN_PER_THEME;
            for (int j = i; j < i + shownHere; j++) {
                ClassPlan.Hit x = hits.get(j);
                list.addView(words ? wordRow(x.word, ClassPlan.folder(k)) : hitRow(x, g, null));
            }
            if (!all) {
                TextView more = ui.pill(getString(R.string.class_show_all, n), false);
                more.setOnClickListener(v -> {
                    allOpen.add(k.number);
                    draw(true);
                });
                c.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            i = end;
        }
    }

    /** The groups of "Plurals", by {@link ClassPlan#PL_E} …: a title with the count, and how such a plural is made. */
    private static final int[] PLURAL_TITLES = {R.string.class_pl_e, R.string.class_pl_uml_e, R.string.class_pl_er,
            R.string.class_pl_uml_er, R.string.class_pl_en, R.string.class_pl_nen, R.string.class_pl_s, R.string.class_pl_same,
            R.string.class_pl_uml, R.string.class_pl_other, R.string.class_pl_none};
    private static final int[] PLURAL_HOW = {R.string.class_pl_e_how, R.string.class_pl_uml_e_how, R.string.class_pl_er_how,
            R.string.class_pl_uml_er_how, R.string.class_pl_en_how, R.string.class_pl_nen_how, R.string.class_pl_s_how,
            R.string.class_pl_same_how, R.string.class_pl_uml_how, R.string.class_pl_other_how, R.string.class_pl_none_how};

    /** A rounded list for rows, added to {@code c}. */
    private LinearLayout allList(LinearLayout c) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(ui.round(ui.surface, 18));
        list.setClipToOutline(true);
        c.addView(list, Page.full(0, ui.dp(4)));
        return list;
    }

    private static int allIntro(int what) {
        switch (what) {
            case ClassPlan.ALL_QUESTIONS: return R.string.class_all_intro_questions;
            case ClassPlan.ALL_CAN: return R.string.class_all_intro_can;
            case ClassPlan.ALL_TIPS: return R.string.class_all_intro_tips;
            case ClassPlan.ALL_GRAMMAR: return R.string.class_all_intro_grammar;
            case ClassPlan.ALL_GROUPS: return R.string.class_all_intro_groups;
            case ClassPlan.ALL_PREFIXES: return R.string.class_all_intro_prefixes;
            case ClassPlan.ALL_PLURALS: return R.string.class_all_intro_plurals;
            default: return R.string.class_all_intro_words;
        }
    }

    /** A found item: what it is and where (Lektion N · title); a tap opens it, or the Lektion's part with it. */
    private View hitRow(ClassPlan.Hit h, Grammar g) {
        return hitRow(h, g, getString(R.string.class_found_in, h.lektion.number, h.lektion.title));
    }

    /** An item of the book (found, or of the book by kind); {@code where}: the line saying where it is, or null. */
    private View hitRow(ClassPlan.Hit h, Grammar g, String where) {
        ClassBook.Lektion k = h.lektion;
        if (h.kind == ClassPlan.HIT_WORD) return wordRow(h.word, ClassPlan.folder(k), where);
        CharSequence title;
        String note = where;
        Runnable go;
        switch (h.kind) {
            case ClassPlan.HIT_LEKTION:
                title = k.subject(explain);
                note = getString(R.string.class_lektion_row, k.number, k.title);
                go = () -> open(k.number);
                break;
            case ClassPlan.HIT_GROUP: {
                ClassBook.Prompt name = k.group(h.text);
                title = h.text;
                if (name != null) note = lines(name.in(explain), where);
                go = () -> {
                    hideKeyboard(page.content);
                    open(k.number, WORDS, h.text);
                    scrollToTag(themeTag(h.text));
                };
                break;
            }
            case ClassPlan.HIT_QUESTION:
                title = h.question.de + "\n" + getString(R.string.class_answer, h.question.answer);
                note = lines(h.question.meaning(explain), where);
                go = () -> openAt(k.number, QUESTIONS);
                break;
            case ClassPlan.HIT_GRAMMAR: {
                Grammar.Lesson l = g == null ? null : g.get(h.text);
                title = l == null ? h.text : l.title(explain);
                if (!h.line.isEmpty()) note = lines(ClassPlan.around(h.line, query, 140), where);
                go = () -> {
                    if (l != null) GrammarViews.open(this, l);
                };
                break;
            }
            default: {
                ClassBook.Prompt pr = null;
                for (ClassBook.Prompt x : h.kind == ClassPlan.HIT_CAN ? k.can : k.tips) if (x.en.equals(h.text)) pr = x;
                title = pr == null ? h.text : pr.in(explain);
                go = () -> {
                    openAt(k.number, h.kind == ClassPlan.HIT_CAN ? OVERVIEW : NOTES);
                    if (h.kind == ClassPlan.HIT_CAN) scrollToView(R.id.class_can_box);
                    else scrollToTag(noteTag(h.text));
                };
                break;
            }
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
        row.setMinimumHeight(ui.dp(56));
        row.setBackground(ui.ripple(ui.round(ui.surface, 0), 0));
        boolean tip = h.kind == ClassPlan.HIT_TIP;         // a text to read, with examples in it: not a title
        TextView t = ui.text(tip ? 15 : 16, ui.text, tip ? Ui.REGULAR : Ui.MEDIUM);
        if (tip) {
            t.setLineSpacing(0, 1.3f);
            GrammarViews.prose(t, title.toString(), explain, ui.accent);
        } else {
            t.setText(title);
            Ui.bidi(t);
        }
        row.addView(t);
        if (note != null && !note.isEmpty()) {
            TextView n = ui.text(13, ui.sub, Ui.REGULAR);
            n.setText(note);
            Ui.bidi(n);
            row.addView(n, Page.full(ui.dp(3), 0));
        }
        row.setContentDescription(note == null || note.isEmpty() ? title : title + ". " + note);
        Runnable then = go;
        row.setOnClickListener(Ui.once(v -> {
            hideKeyboard(v);
            then.run();
        }));
        return row;
    }

    /** Two lines, the second one left out when null. */
    private static String lines(String a, String b) {
        return b == null || b.isEmpty() ? a : a + "\n" + b;
    }

    /** Opens a Lektion at one of its parts (drawn once). */
    private void openAt(int number, int which) {
        hideKeyboard(page.content);
        open(number, which);
    }

    /** Scrolls the page to the view {@code id} once it is laid out (a box of the Lektion's overview). */
    private void scrollToView(int id) {
        scrollTo(() -> page.content.findViewById(id));
    }

    /** Scrolls the page to the view tagged {@code tag} once it is laid out (a word group's header). */
    private void scrollToTag(String tag) {
        scrollTo(() -> page.content.findViewWithTag(tag));
    }

    /** The tag of a word group's header in the Words part. */
    private static String themeTag(String theme) {
        return "theme:" + theme;
    }

    private void scrollTo(java.util.function.Supplier<View> find) {
        page.scroll.post(() -> {
            View v = find.get();
            if (v == null) return;
            int y = 0;
            for (View x = v; x != null && x != page.scroll; x = x.getParent() instanceof View ? (View) x.getParent() : null) y += x.getTop();
            page.scroll.smoothScrollTo(0, Math.max(0, y - ui.dp(8)));
        });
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
        num.setBackground(ui.roundFull(complete ? GrammarViews.green(ui) : current ? ui.accent : ui.line, 20));
        num.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(num, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.class_lektion_row, k.number, k.title));
        texts.addView(t);
        TextView s = ui.text(13, ui.sub, Ui.REGULAR);
        s.setText(k.subject(explain));
        s.setMaxLines(2);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.bidi(s);
        texts.addView(s, Page.full(ui.dp(2), 0));
        TextView pr = ui.lines(2, 12, ui.sub, Ui.REGULAR);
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
        c.addView(home, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        c.addView(head, Page.full(0, ui.dp(10)));

        Grammar g = Lexicon.grammar();
        // the parts of the page, as tabs: a Lektion has over a hundred words, fifteen lessons, and tasks
        List<int[]> parts = new ArrayList<>();
        parts.add(new int[]{OVERVIEW, 0});
        if (!k.tips.isEmpty()) parts.add(new int[]{NOTES, k.tips.size()});
        parts.add(new int[]{WORDS, k.words.size()});
        if (!k.ask.isEmpty()) parts.add(new int[]{QUESTIONS, k.ask.size()});
        if (g != null && !k.grammar.isEmpty()) parts.add(new int[]{GRAMMAR, k.grammar.size()});
        if (!k.writing.isEmpty()) parts.add(new int[]{WRITING, k.writing.size()});
        boolean known = false;
        for (int[] x : parts) known |= x[0] == part;
        if (!known) part = OVERVIEW;
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        LinearLayout tabs = new LinearLayout(this);
        TextView on = null;
        for (int[] x : parts) {
            TextView chip = partChip(x[0], x[1]);
            tabs.addView(chip);
            if (x[0] == part) on = chip;
        }
        hsv.addView(tabs);
        // the chosen part's chip in view (the five chips are wider than a phone; the page is drawn anew at each)
        TextView chosen = on;
        if (chosen != null && part != OVERVIEW) hsv.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                int want = chosen.getRight() + ClassActivity.this.ui.dp(16) - v.getWidth();
                if (want > 0) v.scrollTo(want, 0);
            }
        });
        c.addView(hsv, Page.full(0, ui.dp(8)));

        if (part == WORDS) {
            words(c, k, folder, p);
            return;
        }
        if (part == NOTES) {
            notes(c, k);
            return;
        }
        if (part == QUESTIONS) {
            questions(c, k);
            return;
        }
        if (part == GRAMMAR) {
            for (String id : k.grammar) {
                Grammar.Lesson l = g == null ? null : g.get(id);
                if (l != null) c.addView(grammarRow(l, now), Page.full(0, ui.dp(8)));
            }
            return;
        }
        if (part == WRITING) {
            for (int i = 0; i < k.writing.size(); i++) c.addView(writingCard(k, i), Page.full(0, ui.dp(10)));
            return;
        }

        // the overview: what the Lektion teaches to do, before class (the new words, the first grammar lesson),
        // after class, the two actions, and the notes on its words
        if (!k.can.isEmpty()) c.addView(canBox(k), Page.full(0, ui.dp(10)));
        ClassPlan.Before before = ClassPlan.before(k, this::status, gp::done, w -> ClassPlan.taken(course, w));
        LinearLayout bb = box(ui.surface);
        bb.addView(heading(getString(R.string.class_before)), Page.full(0, ui.dp(6)));
        bb.addView(stepRow(before.newWords > 0
                ? getResources().getQuantityString(R.plurals.class_before_words, before.newWords, before.newWords)
                : getString(R.string.class_before_words_done), before.newWords == 0,
                before.newWords > 0 ? Ui.once(v -> learnNow(k)) : v -> showPart(WORDS)), Page.full(0, ui.dp(4)));
        Grammar.Lesson first = g == null || before.lesson == null ? null : g.get(before.lesson);
        if (first != null) {
            bb.addView(stepRow(Grammar.ownLine(getString(R.string.class_before_grammar, first.title(explain)), first.title(explain)), before.lessonsDone,
                    v -> GrammarViews.open(this, first)), Page.full(0, ui.dp(4)));
        }
        c.addView(bb, Page.full(0, ui.dp(10)));

        // after class: review the words (the Review of the Lektion's folder; when it is empty but words of the
        // Lektion are in the folder of another Lektion, the Review of the whole book), a grammar quiz, the writing task
        int saved = nb.count(folder);
        int due = saved == 0 ? 0 : nb.due(folder, Lang.DE, null, now, 1000).size();
        ClassPlan.After after = ClassPlan.after(k, saved, due, ClassPlan.savedCount(k.words, this::isSaved), gp::done,
                id -> gp.due(id, now), gp::stars, i -> log.done(ClassPlan.writingId(k, i)));
        LinearLayout ab = box(ui.surface);
        ab.addView(heading(getString(R.string.class_after)), Page.full(0, ui.dp(6)));
        if (after.review == ClassPlan.REVIEW_NONE) {
            ab.addView(stepRow(getString(R.string.class_after_review_none), false,
                    before.newWords > 0 ? Ui.once(v -> learnNow(k)) : v -> showPart(WORDS)), Page.full(0, ui.dp(4)));
        } else if (after.review == ClassPlan.REVIEW_ALL) {
            ab.addView(stepRow(getString(R.string.class_after_review_all), false,
                    v -> review(ReviewActivity.ALL_SAVED, false)), Page.full(0, ui.dp(4)));
        } else if (after.due > 0) {
            ab.addView(stepRow(getResources().getQuantityString(R.plurals.class_after_review, after.due, after.due), false,
                    v -> review(folder, false)),
                    Page.full(0, ui.dp(4)));
        } else {
            ab.addView(stepRow(getString(R.string.class_after_review_done), true,
                    v -> review(folder, true)), Page.full(0, ui.dp(4)));
        }
        Grammar.Lesson quizLesson = g == null || after.quizLesson == null ? null : g.get(after.quizLesson);
        if (quizLesson != null) {
            ab.addView(stepRow(Grammar.ownLine(getString(R.string.class_after_quiz, quizLesson.title(explain)), quizLesson.title(explain)), gp.mastered(quizLesson.id),
                    v -> startActivity(new Intent(this, PracticeActivity.class)
                            .putExtra(PracticeActivity.EXTRA_MODE, PracticeActivity.MODE_PRACTICE)
                            .putExtra(PracticeActivity.EXTRA_LESSON, quizLesson.id))), Page.full(0, ui.dp(4)));
        }
        if (after.writing >= 0) {
            ab.addView(stepRow(getString(after.writingDone ? R.string.class_after_writing_done : R.string.class_after_writing),
                    after.writingDone, v -> showPart(WRITING)), Page.full(0, ui.dp(4)));
        }
        if (!k.tips.isEmpty()) {
            int open = ClassPlan.notes(k, "", store.classNotes()).size();
            ab.addView(stepRow(open == 0 ? getString(R.string.class_after_notes_done)
                    : getResources().getQuantityString(R.plurals.class_after_notes, open, open), open == 0, v -> showPart(NOTES)), Page.full(0, ui.dp(4)));
        }
        c.addView(ab, Page.full(0, ui.dp(10)));
        c.addView(practiceBox(k), Page.full(0, ui.dp(10)));
        c.addView(actions(k), Page.full(0, ui.dp(6)));
        footer(c);
    }

    /** The Review of My class's own cards: of a Lektion's folder, or of them all ({@link ReviewActivity#ALL_SAVED}). */
    private void review(String folder, boolean anyway) {
        startActivity(new Intent(this, ReviewActivity.class).putExtra(ReviewActivity.EXTRA_CLASS, true)
                .putExtra(ReviewActivity.EXTRA_FOLDER, folder).putExtra(ReviewActivity.EXTRA_ANYWAY, anyway));
    }

    // ------------------------------------------------------------------ the three drills

    private static final int[] DRILL_NAMES = {R.string.class_drill_meanings, R.string.class_drill_articles, R.string.class_drill_plurals};

    /**
     * Meanings, der · die · das and plurals, each practised by itself, over the words of a Lektion, or of the whole book
     * ({@code k} null: then with the review of all its cards). Each row says how many were answered right last.
     */
    private View practiceBox(ClassBook.Lektion k) {
        LinearLayout box = box(ui.surface);
        box.addView(heading(k == null ? getString(R.string.class_drill_book) : getString(R.string.class_drill_lektion, k.number)),
                Page.full(0, ui.dp(6)));
        if (k == null && nb.count(null) > 0) {
            int due = nb.due(null, Lang.DE, null, System.currentTimeMillis(), Integer.MAX_VALUE).size();
            box.addView(stepRow(due == 0 ? getString(R.string.class_review_book_done)
                            : getResources().getQuantityString(R.plurals.class_review_book, due, due), due == 0,
                    v -> review(ReviewActivity.ALL_SAVED, due == 0)), Page.full(0, ui.dp(4)));
        }
        Set<String> right = store.classDrill(true), wrong = store.classDrill(false);
        for (int i = 0; i < ClassWords.DRILLS.length; i++) {
            int kind = ClassWords.DRILLS[i];
            List<ClassBook.Word> words = drillWords(k, kind);
            if (words.isEmpty()) continue;
            int n = known(words, kind, right, wrong);
            box.addView(stepRow(getString(DRILL_NAMES[i]) + ": " + getString(R.string.class_drill_count, n, words.size()),
                    n == words.size(), v -> startDrill(kind)), Page.full(0, ui.dp(4)));
        }
        return box;
    }

    private static int known(List<ClassBook.Word> words, int kind, Set<String> right, Set<String> wrong) {
        int n = 0;
        for (ClassBook.Word w : words) if (ClassWords.rank(kind, w, right, wrong) == ClassPlan.KNOWN) n++;
        return n;
    }

    /** The words a drill can ask of the Lektion, or of the whole book (null), each once; worked out once. */
    private List<ClassBook.Word> drillWords(ClassBook.Lektion k, int kind) {
        return drillWords.computeIfAbsent((k == null ? 0 : k.number) + ":" + kind, x -> {
            List<ClassBook.Word> all = new ArrayList<>();
            for (ClassBook.Lektion l : book) if (k == null || l == k) all.addAll(l.words);
            Nouns nouns = Lexicon.nouns();
            return ClassPlan.drillable(all, explain, w -> ClassPlan.severalArticles(nouns, w), nouns, kind);
        });
    }

    private final Map<String, List<ClassBook.Word>> drillWords = new HashMap<>();

    /** Starts a drill of one kind, of the Lektion shown or (on the list) of the whole book. */
    private void startDrill(int kind) {
        quizWaiting = false;                             // nothing to hear or say: no wait for the voice engine
        page.content.removeCallbacks(quizVoice);
        hideKeyboard(page.content);
        quizKind = kind;
        beginQuiz();
    }

    /** The folder of the first Lektion with this word. */
    private String folderOf(ClassBook.Word w) {
        for (ClassBook.Lektion l : book) for (ClassBook.Word x : l.words) if (x.de.equals(w.de)) return ClassPlan.folder(l);
        return "";
    }

    /** "In this Lektion you learn to": the Lektion's can-do lines, each ticked by the learner once they can do it. */
    private View canBox(ClassBook.Lektion k) {
        LinearLayout b = box(ui.surface);
        b.setId(R.id.class_can_box);
        Set<String> ticked = store.classCan();
        int done = 0;
        for (ClassBook.Prompt x : k.can) if (ticked.contains(canKey(k, x))) done++;
        b.addView(heading(getString(R.string.class_can_title)), Page.full(0, ui.dp(2)));
        TextView count = ui.text(13, ui.sub, Ui.REGULAR);
        count.setText(getString(R.string.class_can_count, done, k.can.size()));
        b.addView(count, Page.full(0, ui.dp(6)));
        for (ClassBook.Prompt x : k.can) {
            String key = canKey(k, x);
            boolean on = ticked.contains(key);
            View row = stepRow(x.in(explain), on, v -> {
                boolean now = !store.classCan().contains(key);
                store.setClassCan(key, now);
                // the row and the count change in place: the page stays where it is (and TalkBack on the row)
                showStep(v, now);
                canState(v, x, now);
                int n = 0;
                Set<String> all = store.classCan();
                for (ClassBook.Prompt y : k.can) if (all.contains(canKey(k, y))) n++;
                count.setText(getString(R.string.class_can_count, n, k.can.size()));
                drawnState = drawnFrom();
            });
            canState(row, x, on);
            b.addView(row, Page.full(0, ui.dp(2)));
        }
        return b;
    }

    /** A can-do row's description and its checked state for TalkBack. */
    private void canState(View row, ClassBook.Prompt x, boolean on) {
        checkable(row, getString(R.string.class_can_desc, x.in(explain),
                getString(on ? R.string.class_can_done : R.string.class_can_open)), on);
    }

    /** A row that is ticked by a tap: what TalkBack says of it, and whether it is ticked. */
    private static void checkable(View row, String said, boolean on) {
        row.setContentDescription(said);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setCheckable(true);
                info.setChecked(on);
            }
        });
    }

    /** A can-do line's key in the settings: the Lektion and its English (a line moved in the file keeps its tick). */
    private static String canKey(ClassBook.Lektion k, ClassBook.Prompt x) {
        return k.number + ":" + x.en;
    }

    // ------------------------------------------------------------------ the notes

    /** The Notes part: every small thing the Lektion teaches, each ticked by the learner once it is known. */
    private void notes(LinearLayout c, ClassBook.Lektion k) {
        TextView intro = ui.text(13, ui.sub, Ui.REGULAR);
        intro.setText(R.string.class_notes_intro);
        intro.setLineSpacing(0, 1.25f);
        c.addView(intro, Page.full(ui.dp(2), ui.dp(8)));
        TextView count = ui.line(13, ui.accent, Ui.MEDIUM);
        Runnable counted = () -> count.setText(getString(R.string.class_notes_count,
                k.tips.size() - ClassPlan.notes(k, "", store.classNotes()).size(), k.tips.size()));
        counted.run();
        c.addView(count, Page.full(0, ui.dp(8)));
        LinearLayout b = box(ui.surface);
        for (ClassBook.Prompt t : k.tips) b.addView(noteRow(k, t, true, counted), Page.full(ui.dp(2), ui.dp(2)));
        c.addView(b, Page.full());
    }

    /**
     * All the notes of the book: how many are ticked, a chip for each kind and one for the open ones only, and the
     * notes under their Lektion.
     */
    private void allNotes(LinearLayout c) {
        int total = 0, open = 0;
        Set<String> known = store.classNotes();
        java.util.Map<String, Integer> of = new java.util.HashMap<>();
        for (ClassBook.Lektion k : book) {
            total += k.tips.size();
            open += ClassPlan.notes(k, "", known).size();
            for (ClassBook.Prompt t : k.tips) of.merge(t.kind, 1, Integer::sum);
        }
        final int all = total;
        TextView count = ui.line(13, ui.accent, Ui.MEDIUM);
        count.setText(getString(R.string.class_notes_count, all - open, all));
        c.addView(count, Page.full(0, ui.dp(6)));
        ProgressBar bar = bar(all == 0 ? 0 : (all - open) * 100 / all);
        c.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(6)));

        PracticeActivity.Flow kinds = new PracticeActivity.Flow(this, ui.dp(8));
        List<String> names = new ArrayList<>();
        names.add("");
        names.addAll(ClassBook.NOTE_KINDS);
        for (String kind : names) {
            boolean on = kind.equals(noteKind);
            TextView chip = ui.pill(getString(noteKindName(kind), kind.isEmpty() ? all : of.getOrDefault(kind, 0)), on);
            chip.setSelected(on);
            chip.setOnClickListener(v -> {
                if (kind.equals(noteKind)) return;
                noteKind = kind;
                draw(true);
            });
            kinds.addView(chip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        c.addView(kinds, Page.full(ui.dp(12), ui.dp(4)));
        View only = stepRow(getString(R.string.class_notes_open_only), notesOpen, v -> {
            notesOpen = !notesOpen;
            draw(true);
        });
        checkable(only, getString(R.string.class_notes_open_only), notesOpen);
        c.addView(only, Page.full(0, ui.dp(4)));

        Runnable counted = () -> {
            Set<String> now = store.classNotes();
            int left = 0;
            for (ClassBook.Lektion k : book) left += ClassPlan.notes(k, "", now).size();
            count.setText(getString(R.string.class_notes_count, all - left, all));
            bar.setProgress(all == 0 ? 0 : (all - left) * 100 / all);
        };
        boolean any = false;
        for (ClassBook.Lektion k : book) {
            List<ClassBook.Prompt> shownHere = ClassPlan.notes(k, noteKind, notesOpen ? known : null);
            if (shownHere.isEmpty()) continue;
            any = true;
            TextView h = ui.text(15, ui.text, Ui.MEDIUM);
            h.setText(getString(R.string.class_found_in, k.number, k.title) + "  ·  " + shownHere.size());
            if (android.os.Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
            c.addView(h, Page.full(ui.dp(12), ui.dp(6)));
            LinearLayout b = box(ui.surface);
            for (ClassBook.Prompt t : shownHere) b.addView(noteRow(k, t, noteKind.isEmpty(), counted), Page.full(ui.dp(2), ui.dp(2)));
            c.addView(b, Page.full(0, ui.dp(4)));
        }
        if (!any) {
            TextView none = ui.text(15, ui.sub, Ui.REGULAR);
            none.setText(R.string.class_notes_none_open);
            c.addView(none, Page.full(ui.dp(12), 0));
        }
    }

    /** A chip's text of a kind of notes, with how many there are ({@link ClassBook#NOTE_KINDS}; "": all). */
    private static int noteKindName(String kind) {
        switch (kind) {
            case "prep": return R.string.class_note_prep;
            case "grammar": return R.string.class_note_grammar;
            case "nouns": return R.string.class_note_nouns;
            case "time": return R.string.class_note_time;
            case "words": return R.string.class_note_words;
            case "life": return R.string.class_note_life;
            default: return R.string.class_kind_all;
        }
    }

    /**
     * A note with its tick: a tap ticks it as known, or opens it again; {@code withKind}: its kind above it.
     * {@code changed} runs after a tap. The row changes in place, so the page and TalkBack stay where they are.
     */
    private View noteRow(ClassBook.Lektion k, ClassBook.Prompt note, boolean withKind, Runnable changed) {
        String key = ClassPlan.noteKey(k, note), said = note.in(explain);
        boolean on = store.classNotes().contains(key);
        LinearLayout r = new LinearLayout(this);
        r.setTag(noteTag(note.en));
        r.setMinimumHeight(ui.dp(48));
        r.setBackground(ui.ripple(null, 12));
        r.setPadding(0, ui.dp(8), ui.dp(4), ui.dp(8));
        TextView tick = ui.line(13, ui.onAccent, Ui.MEDIUM);
        tick.setGravity(Gravity.CENTER);
        tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24));
        kp.topMargin = ui.dp(1);
        r.addView(tick, kp);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        if (withKind && !note.kind.isEmpty()) {
            TextView kind = ui.line(12, ui.sub, Ui.MEDIUM);
            kind.setText(noteKindShort(note.kind));
            texts.addView(kind, Page.full(0, ui.dp(2)));
        }
        TextView t = ui.text(15, ui.text, Ui.REGULAR);
        t.setLineSpacing(0, 1.3f);
        GrammarViews.prose(t, said, explain, ui.accent);
        texts.addView(t);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        r.addView(texts, tp);
        showTick(tick, on);
        t.setTextColor(on ? ui.sub : ui.text);         // known: quieter, but readable
        noteState(r, said, on);
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(v -> {
            boolean now = !store.classNotes().contains(key);
            store.setClassNote(key, now);
            Feel.tick(v);
            showTick(tick, now);
            t.setTextColor(now ? ui.sub : ui.text);
            noteState(r, said, now);
            changed.run();
            drawnState = drawnFrom();
        });
        return r;
    }

    private void noteState(View row, String said, boolean on) {
        checkable(row, getString(R.string.class_can_desc, said, getString(on ? R.string.class_note_known : R.string.class_note_open)), on);
    }

    private static String noteTag(String en) {
        return "note:" + en;
    }

    private static int noteKindShort(String kind) {
        switch (kind) {
            case "prep": return R.string.class_note_prep_one;
            case "grammar": return R.string.class_note_grammar_one;
            case "nouns": return R.string.class_note_nouns_one;
            case "time": return R.string.class_note_time_one;
            case "words": return R.string.class_note_words_one;
            default: return R.string.class_note_life_one;
        }
    }

    /** The Questions part: each question with its meaning and an answer, both to hear. */
    private void questions(LinearLayout c, ClassBook.Lektion k) {
        TextView intro = ui.text(13, ui.sub, Ui.REGULAR);
        intro.setText(R.string.class_questions_intro);
        intro.setLineSpacing(0, 1.2f);
        c.addView(intro, Page.full(0, ui.dp(8)));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(ui.round(ui.surface, 18));
        list.setClipToOutline(true);
        for (int i = 0; i < k.ask.size(); i++) {
            ClassBook.Question q = k.ask.get(i);
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(ui.dp(16), ui.dp(10), ui.dp(4), ui.dp(10));
            if (i > 0) {
                View rule = new View(this);
                rule.setBackgroundColor(ui.line);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1) / 2));
                rp.leftMargin = ui.dp(16);
                list.addView(rule, rp);
            }
            TextView de = ui.text(17, ui.text, Ui.MEDIUM);
            de.setText(q.de);
            de.setTextDirection(View.TEXT_DIRECTION_LTR);
            item.addView(ui.withSpeaker(de, q.de, Lang.DE));
            TextView mean = ui.text(14, ui.sub, Ui.REGULAR);
            mean.setText(q.meaning(explain));
            Ui.bidi(mean);
            item.addView(mean, Page.full(ui.dp(2), ui.dp(4)));
            TextView ans = ui.text(15, ui.text, Ui.REGULAR);
            ans.setText(getString(R.string.class_answer, q.answer));
            ans.setTextDirection(View.TEXT_DIRECTION_LTR);
            // the answer said without its gaps ("Ich heiße …." → "Ich heiße") and its slashes ("Gute Idee! / Na ja" as two)
            String say = q.answer.replace(" / ", ". ").replace("…", " ").replaceAll("\\s+([.,!?])", "$1")
                    .replaceAll("([.!?])\\.", "$1").replaceAll("\\s+", " ").trim();
            item.addView(ui.withSpeaker(ans, say, Lang.DE));
            list.addView(item, Page.full());
        }
        c.addView(list, Page.full(0, ui.dp(6)));
    }

    /** A tab of the Lektion page: "Overview", "Words  116", "Grammar  15" … (the count in a lighter colour). */
    private TextView partChip(int which, int count) {
        boolean on = which == part;
        int name = which == NOTES ? R.string.class_part_notes : which == WORDS ? R.string.class_part_words : which == QUESTIONS ? R.string.class_part_questions
                : which == GRAMMAR ? R.string.class_part_grammar
                : which == WRITING ? R.string.class_part_writing
                : R.string.class_part_overview;
        String label = getString(name);
        TextView t = ui.text(14, on ? ui.onAccent : ui.text, Ui.MEDIUM);
        if (which == OVERVIEW) t.setText(label);
        else {
            android.text.SpannableString sp = new android.text.SpannableString(label + "  " + count);
            sp.setSpan(new android.text.style.ForegroundColorSpan(on ? ui.onAccent : ui.sub), label.length() + 2, sp.length(), 0);
            sp.setSpan(new android.text.style.RelativeSizeSpan(0.9f), label.length() + 2, sp.length(), 0);
            t.setText(sp);
        }
        t.setContentDescription(which == OVERVIEW ? label : label + ", " + count);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(48));                    // a finger-sized target around the 38dp chip
        t.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        t.setBackground(ui.touchInset(ui.ripple(on ? ui.round(ui.accent, 19) : ui.outline(ui.surface, ui.line, 19), 19), 0, 5));
        t.setSelected(on);
        t.setOnClickListener(v -> showPart(which));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = ui.dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    /** Shows another part of the Lektion page, from its top. */
    private void showPart(int which) {
        if (part == which) return;
        hideKeyboard(page.content);                     // a writing task's keyboard does not stay over the next part
        part = which;
        draw(false);
    }

    /** "Learn 8 new words" (Learn's lesson on the Lektion's next words not met yet) and "Quiz me". */
    private View actions(ClassBook.Lektion k) {
        int fresh = toLearn(course, nb, k.words).size();
        int n = Math.min(fresh, ClassPlan.LEARN_AT_ONCE);
        PracticeActivity.Flow actions = new PracticeActivity.Flow(this, ui.dp(8));
        LinearLayout learn = ui.actionPill(fresh > 0 ? Icons.Kind.PLUS : Icons.Kind.CHECK,
                fresh > 0 ? getResources().getQuantityString(R.plurals.class_learn_n, n, n) : getString(R.string.class_learn_all_met));
        // all met: the pill says so and opens the words (on the Words part itself it is no button)
        if (fresh > 0 || part != WORDS) learn.setOnClickListener(Ui.once(v -> {
            if (toLearn(course, nb, k.words).isEmpty()) showPart(WORDS);
            else learnNow(k);
        }));
        else {
            learn.setClickable(false);
            learn.setFocusable(false);
        }
        actions.addView(learn, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout quizMe = ui.actionPill(Icons.Kind.CARDS, getString(R.string.class_quiz_me));
        quizMe.setOnClickListener(Ui.once(v -> {
            quizKind = -1;
            startQuiz();
        }));
        actions.addView(quizMe, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return actions;
    }

    /**
     * Learn's lesson on the Lektion's next words not met yet ({@link ClassPlan#LEARN_AT_ONCE}): each introduced and
     * practised; met, it joins the Lektion's folder of the saved words, so Review brings it back in time.
     */
    private void learnNow(ClassBook.Lektion k) {
        if (toLearn(course, nb, k.words).isEmpty()) {
            Toast.makeText(this, R.string.class_learn_all_met, Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(this, LearnActivity.class).putExtra(LearnActivity.EXTRA_CLASS, k.number));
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
        tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(tick, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        TextView t = ui.text(15, ui.text, Ui.REGULAR);
        t.setText(text);
        Ui.bidi(t);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        r.addView(t, tp);
        showStep(r, done);
        r.setContentDescription(text.replace('\n', ' ') + ", " + getString(done ? R.string.learn_step_done : R.string.learn_step_todo));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(Ui.once(click));
        return r;
    }

    /** A step row ({@link #stepRow}) shown done or not: its tick and its text's colour. */
    private void showStep(View row, boolean done) {
        LinearLayout r = (LinearLayout) row;
        TextView tick = (TextView) r.getChildAt(0), t = (TextView) r.getChildAt(1);
        showTick(tick, done);
        t.setTextColor(done ? ui.sub : ui.text);
    }

    private void showTick(TextView tick, boolean done) {
        tick.setText(done ? "✓" : "");
        tick.setBackground(done ? ui.roundFull(ui.accent, 12) : ui.outlineFull(ui.surface, ui.line, 12));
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
        // the Lektion's words saved in any folder (as the stars count them)
        int savedWords = ClassPlan.savedCount(k.words, this::isSaved);
        TextView st = ui.text(13, ui.sub, Ui.REGULAR);
        st.setText(getString(R.string.class_words_status, p.known, p.words, savedWords));
        c.addView(st, Page.full(0, ui.dp(8)));
        c.addView(actions(k), Page.full(0, ui.dp(10)));
        c.addView(kindChips(k), Page.full(0, ui.dp(10)));

        List<ClassBook.Word> shownWords = ClassPlan.ofKind(k.words, wordKind);
        if (shownWords.isEmpty()) {
            TextView none = ui.text(14, ui.sub, Ui.REGULAR);
            none.setText(R.string.class_kind_none);
            c.addView(none, Page.full(0, ui.dp(8)));
        }
        List<ClassPlan.Group> groups = ClassPlan.byTheme(shownWords);
        boolean headers = groups.size() > 1 || !groups.isEmpty() && !groups.get(0).theme.isEmpty();
        for (ClassPlan.Group gr : groups) {
            String name = gr.theme.isEmpty() ? getString(R.string.class_other_words) : gr.theme;
            if (headers) {
                // the group's German name, and under it what it is called in Persian or English
                ClassBook.Prompt called = k.group(gr.theme);
                String meaning = called == null ? "" : called.in(explain);
                TextView h = ui.text(15, ui.text, Ui.MEDIUM);
                h.setText(name + "  ·  " + gr.words.size());
                h.setTag(themeTag(gr.theme));
                h.setContentDescription(name + (meaning.isEmpty() ? "" : ", " + meaning) + ", "
                        + getString(R.string.topic_count, gr.words.size()));
                if (android.os.Build.VERSION.SDK_INT >= 28) h.setAccessibilityHeading(true);
                c.addView(h, Page.full(ui.dp(8), meaning.isEmpty() ? ui.dp(6) : 0));
                if (!meaning.isEmpty()) {
                    TextView m = ui.text(13, ui.sub, Ui.REGULAR);
                    m.setText(meaning);
                    Ui.bidi(m);
                    m.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    c.addView(m, Page.full(ui.dp(2), ui.dp(6)));
                }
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
                c.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
    }

    /** The filter of the Words part: All, der, die, das, Verbs, Phrases, Other, each with its count (none: no chip). */
    private View kindChips(ClassBook.Lektion k) {
        int[] kinds = {-1, ClassPlan.KIND_DER, ClassPlan.KIND_DIE, ClassPlan.KIND_DAS, ClassPlan.KIND_VERB,
                ClassPlan.KIND_PHRASE, ClassPlan.KIND_OTHER};
        int[] names = {R.string.class_kind_all, R.string.class_kind_der, R.string.class_kind_die, R.string.class_kind_das,
                R.string.class_kind_verbs, R.string.class_kind_phrases, R.string.class_kind_other};
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        for (int i = 0; i < kinds.length; i++) {
            int kind = kinds[i];
            int n = ClassPlan.ofKind(k.words, kind).size();
            if (n == 0) continue;
            boolean on = kind == wordKind;
            TextView chip = ui.pill(getString(names[i], n), on);
            if (kind >= ClassPlan.KIND_DER && kind <= ClassPlan.KIND_DAS && !on) {
                chip.setTextColor(WordSheet.articleColor(ui, kind == ClassPlan.KIND_DER ? "der" : kind == ClassPlan.KIND_DIE ? "die" : "das"));
            }
            chip.setSelected(on);
            chip.setOnClickListener(v -> {
                if (wordKind == kind) return;
                wordKind = kind;
                draw(true);
            });
            row.addView(chip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return row;
    }

    /** The word with its article in its gender's colour, and its plural in grey: "der Name · die Namen". */
    private CharSequence shownWord(ClassBook.Word w) {
        return shownWord(w, true);
    }

    /** The word with its article in its colour, and with {@code withPlural} its plural after it. */
    private CharSequence shownWord(ClassBook.Word w, boolean withPlural) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        String art = w.article();
        if (!art.isEmpty()) {
            b.append(art);
            b.setSpan(new android.text.style.ForegroundColorSpan(WordSheet.articleColor(ui, art)), 0, art.length(), 0);
            b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, art.length(), 0);
            b.append(' ');
        }
        b.append(w.bare());
        String pl = withPlural ? plural(w) : "";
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
        return wordRow(w, folder, null);
    }

    /**
     * The stars of the page's word rows, by the word's key: a word in two Lektionen (der Bus) has a row under each
     * on the book by kind and in the search, and saving it on one fills the star of the other too.
     */
    private final Map<String, List<Runnable>> marks = new HashMap<>();

    /** What a grammar row shows of a lesson (done, due, stars, how far), for a redraw key. */
    private void grammarState(StringBuilder b, String id, long now) {
        GrammarProgress.State st = gp.get(id);
        b.append(gp.done(id)).append(gp.due(id, now)).append(gp.mastered(id)).append(gp.stars(id))
                .append(st == null ? -1 : st.pos).append(',').append(st == null ? 0 : st.cards).append(';');
    }

    /** Shows the saved state of the word with this key on every row of the page. */
    private void markAll(String key) {
        List<Runnable> rows = marks.get(key);
        if (rows != null) for (Runnable r : new ArrayList<>(rows)) r.run();
    }

    /** A word of the plan, its meaning under it, and {@code where} (a search's "Lektion 3 · …") under that. */
    private View wordRow(ClassBook.Word w, String folder, String where) {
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
        if (where != null) {
            TextView in = ui.text(12, ui.sub, Ui.REGULAR);
            in.setText(where);
            texts.addView(in, Page.full(ui.dp(2), 0));
        }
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
        marks.computeIfAbsent(key, x -> new ArrayList<>()).add(mark);
        // as the lesson's stars: saved (a card the learner had comes back with its own translation and folder);
        // again: taken off, with Undo (its translation, example, folder and review progress come back with it)
        star.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            boolean room = makeRoom(w);             // leben / das Leben: first each card under its own letters
            Notebook.Card c = card(w);
            if (c != null && c.saved) {
                Notebook.Removed removed = nb.remove(Lang.DE, c.word, now);
                if (removed != null) undoBar.show(getString(R.string.removed_word, c.word), c.key(), () -> {
                    if (isFinishing() || isDestroyed()) return;
                    nb.undoRemove(removed);
                    // the page may have been drawn again since the tap: then this star is no longer on it
                    if (ready && !quizOn && !drawnFrom().equals(drawnState)) draw(true);
                    else markAll(key);
                });
            } else {
                ClassPlan.Save sv = ClassPlan.saveAs(w, c, folder);
                if (sv != null && !room) {
                    sameLetters(w);
                } else if (sv != null && undoBar.takeBack(Notebook.Card.key(Lang.DE, sv.word))) {
                    return;                              // just taken off: back as it was
                } else if (sv != null) {
                    nb.save(Lang.DE, sv.word, sv.back, sv.folder, now);
                    Toast.makeText(this, sv.folder.isEmpty() ? getString(R.string.saved_word)
                            : getString(R.string.saved_to, sv.folder), Toast.LENGTH_SHORT).show();
                }
            }
            markAll(key);                            // and the same word's star in another Lektion of the page
        });
        row.addView(star, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        String pl = plural(w);
        row.setContentDescription(w.de + (pl.isEmpty() ? "" : ", " + getString(R.string.class_plural_desc, pl)) + ". "
                + ClassPlan.meaning(w, explain) + (known ? ". " + getString(R.string.class_known) : "")
                + (where == null ? "" : ". " + where));
        row.setOnClickListener(Ui.once(v -> {
            WordSheet.Extra x = new WordSheet.Extra();
            x.notebook = nb;                         // saved among the book's cards, not the saved words
            x.onChange = () -> markAll(key);         // saved from the sheet: the star fills, on every row of the word
            // the plan's meaning first (also of a word the dictionary lacks: Gleis, okay), and saved with the word
            KeyWords gloss = new KeyWords(java.util.Collections.emptyList());
            for (String f : ClassPlan.forms(w)) gloss.add(f, new Stories.Keyword(w.de, w.fa, w.en));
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
        task.setLineSpacing(0, 1.25f);
        GrammarViews.prose(task, k.writing.get(i).in(explain), explain, ui.accent);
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
        in.setBackground(ui.outline(ui.bg, ui.fieldLine, 14));
        in.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        // no content description: TalkBack reads the typed text (the hint when empty), and the task labels it
        in.setId(View.generateViewId());
        task.setLabelFor(in.getId());
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(WritingActivity.MAX_TEXT)});
        in.setText(log.draft(id));
        card.addView(in, Page.full(ui.dp(10), 0));
        TextView check = ui.pill(getString(R.string.check), true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
        SentenceCheck.show(this, ui, results, s, Lang.DE, got, (issue, r) -> {
            String fixed = Exercises.applyFix(in.getText().toString(), s, issue.offset, issue.length, r);
            if (fixed == null) return;           // changed since (the results went then)
            in.setText(fixed);
            in.setSelection(in.getText().length());
            check(id, in, results);
        }, () -> g == checkGen.getOrDefault(id, 0));
        if (got.partial) SentenceCheck.note(this, ui, results, SentenceCheck.why(this, got, R.string.sentence_check_partial), ui.sub);
    }

    // ------------------------------------------------------------------ Quiz me

    private void startQuiz() {
        quizWaiting = true;
        Speech.whenReady(this, quizVoice);               // at once when the engine has answered already
        if (quizWaiting) page.content.postDelayed(quizVoice, 1500);
    }

    private void beginQuiz() {
        if (!quizOn) lektionY = page.scroll.getScrollY();
        quizSeed = System.nanoTime();
        quizAt = 0;
        quizRight = 0;
        quizChosen = -1;
        quizMissed = new ArrayList<>();
        quizTyped = "";
        quizHeard = "";
        quizSayingAt = -1;
        quizSpokenAt = -1;
        // kept for the whole quiz: a turned screen makes the same questions from the seed
        quizSpeak = Speech.has(Lang.DE);
        quizHear = canHear();
        quiz = null;
        ClassBook.Lektion k = lektion(shown);
        if (k == null && quizKind < 0 || book == null) return;
        StringBuilder st = new StringBuilder();
        Set<String> right = store.classDrill(true), wrong = store.classDrill(false);
        for (ClassBook.Word w : quizWords(k)) st.append((char) ('0' + (quizKind < 0 ? status(w) : ClassWords.rank(quizKind, w, right, wrong))));
        quizStatus = st.toString();
        if (questions(k).isEmpty()) {
            Toast.makeText(this, R.string.class_quiz_none, Toast.LENGTH_LONG).show();
            return;
        }
        quizOn = true;
        draw(false);
        ScreenReader.focus(page.content.findViewWithTag("question"));
    }

    /** Whether the phone has speech recognition (the quiz asks no word to be said without it). */
    private boolean canHear() {
        if (canHear == null) {
            Intent it = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            canHear = it.resolveActivity(getPackageManager()) != null;
        }
        return canHear;
    }

    /** The words the quiz asks from: the Lektion's, or the ones of the drill. */
    private List<ClassBook.Word> quizWords(ClassBook.Lektion k) {
        return quizKind < 0 ? k.words : drillWords(k, quizKind);
    }

    /** The questions of the quiz over the Lektion ({@code k} null: a drill over the whole book). */
    private List<ClassPlan.Question> questions(ClassBook.Lektion k) {
        // a noun with two articles in the noun data (der / die See, der / das Joghurt) is asked for its meaning
        Nouns nouns = Lexicon.nouns();
        if (quiz != null) return quiz;
        // the statuses the quiz began with (a quiz from before them: as they are now)
        String began = quizStatus;
        List<ClassBook.Word> words = quizWords(k);
        java.util.function.ToIntFunction<ClassBook.Word> now = quizKind < 0 ? this::status : w -> ClassPlan.NEW, status = now;
        if (began != null && began.length() == words.size()) {
            Map<ClassBook.Word, Integer> at = new java.util.IdentityHashMap<>();
            for (int i = 0; i < words.size(); i++) at.put(words.get(i), i);
            status = w -> {
                Integer i = at.get(w);
                return i == null ? now.applyAsInt(w) : began.charAt(i) - '0';
            };
        }
        java.util.function.Predicate<ClassBook.Word> several = w -> ClassPlan.severalArticles(nouns, w);
        quiz = quizKind < 0
                ? ClassPlan.quiz(words, status, explain, quizSeed, ClassPlan.QUIZ, several, new ClassPlan.Can(quizSpeak, quizHear), nouns)
                : ClassPlan.drill(words, status, explain, quizSeed, ClassWords.ROUND, several, nouns, quizKind);
        return quiz;
    }

    private int drillAt() {
        for (int i = 0; i < ClassWords.DRILLS.length; i++) if (ClassWords.DRILLS[i] == quizKind) return i;
        return 0;
    }

    private void quizStep(ClassBook.Lektion k) {
        page.title.setText(quizKind < 0 ? getString(R.string.class_quiz_title, k.number)
                : getString(R.string.class_drill_title, getString(DRILL_NAMES[drillAt()]),
                        k == null ? ClassBook.BOOK : getString(R.string.class_lektion, k.number)));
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
        int kind = q.kind;
        boolean answered = quizChosen >= 0;
        boolean heard = kind == ClassPlan.Question.LISTEN || kind == ClassPlan.Question.TYPE;
        Dictation.Result typed = kind == ClassPlan.Question.TYPE && answered ? ClassPlan.typed(q.word, quizTyped) : null;
        if (!answered && kind == ClassPlan.Question.SAY) {
            // the meaning, to say the word for
            TextView big = ui.text(26, ui.text, Ui.MEDIUM);
            big.setText(ScreenReader.own(ClassPlan.meaning(q.word, explain), explain));
            big.setTag("question");
            Ui.bidi(big);
            c.addView(big, Page.full(ui.dp(24), ui.dp(6)));
        } else if (!answered && heard) {
            // the word only heard: said once by itself, and again at a tap
            if (quizSpokenAt != quizAt) {
                quizSpokenAt = quizAt;
                if (!Feel.screenReader(this)) Speech.speak(this, q.word.de, Lang.DE);     // (its button has the focus then)
            }
            c.addView(listenRow(q.word.de), Page.full(ui.dp(24), ui.dp(6)));
        } else {
            TextView big = ui.text(30, ui.text, Ui.MEDIUM);
            // the article is the question of ARTICLE, the plural of PLURAL: shown once answered
            big.setTag("question");
            if (kind == ClassPlan.Question.ARTICLE && !answered) big.setText(q.word.bare());
            else if (kind == ClassPlan.Question.PLURAL && !answered) big.setText(shownWord(q.word, false));
            else if (typed != null && typed.grade != Dictation.Grade.RIGHT && !quizTyped.isEmpty())
                big.setText(marked(q.word.de, typed.missed));       // the letters missed in red
            else big.setText(shownWord(q.word));
            big.setText(Ui.in(Lang.DE, big.getText()));
            big.setTextDirection(View.TEXT_DIRECTION_LTR);
            String spoken = kind == ClassPlan.Question.ARTICLE && !answered ? q.word.bare() : q.word.de;
            c.addView(ui.withSpeaker(big, spoken, Lang.DE), Page.full(ui.dp(24), ui.dp(6)));
            if (answered && (heard || kind == ClassPlan.Question.SAY)) {
                // a word heard or said: its meaning too, once answered
                TextView m = ui.text(15, ui.sub, Ui.REGULAR);
                m.setText(ScreenReader.own(ClassPlan.meaning(q.word, explain), explain));
                Ui.bidi(m);
                c.addView(m, Page.full(0, ui.dp(6)));
            }
        }
        TextView ask = ui.text(15, ui.sub, Ui.REGULAR);
        switch (kind) {
            case ClassPlan.Question.ARTICLE: ask.setText(R.string.class_quiz_article); break;
            case ClassPlan.Question.PLURAL: ask.setText(R.string.class_quiz_plural); break;
            case ClassPlan.Question.LISTEN: ask.setText(R.string.class_quiz_listen); break;
            case ClassPlan.Question.TYPE:
                ask.setText(q.word.article().isEmpty() ? R.string.class_quiz_type : R.string.class_quiz_type_noun);
                break;
            case ClassPlan.Question.SAY: ask.setText(getString(R.string.rv_say_hint, Lang.DE.label)); break;
            default: ask.setText(R.string.class_quiz_meaning);
        }
        if (!answered || q.choose()) c.addView(ask, Page.full(0, ui.dp(16)));
        int green = GrammarViews.green(ui);
        if (q.choose()) choices(q, answered);
        else if (!answered && kind == ClassPlan.Question.TYPE) typeRow(q);
        else if (!answered) sayRow(q);
        if (!answered && kind == ClassPlan.Question.LISTEN) dontKnow(() -> answer(q, q.choices.size()));
        if (answered) {
            boolean right = q.right(quizChosen);
            boolean almost = typed != null && typed.grade == Dictation.Grade.ALMOST;
            TextView fb = ui.text(17, right ? green : almost ? ui.almost() : ui.danger, Ui.MEDIUM);
            String rightOne = q.choose() && kind != ClassPlan.Question.ARTICLE ? q.choices.get(q.answer) : q.word.de;
            if (right && kind == ClassPlan.Question.SAY && !quizHeard.isEmpty()) fb.setText(getString(R.string.rv_heard_right, quizHeard));
            else if (right) fb.setText(R.string.class_quiz_right);
            else if (almost) fb.setText(getString(R.string.almost, note(typed.note, q.word)));
            else fb.setText(getString(R.string.class_quiz_wrong, rightOne));
            Ui.bidi(fb);
            fb.setTag("verdict");
            c.addView(fb, Page.full(ui.dp(8), ui.dp(4)));
            if (typed != null && !right && !quizTyped.isEmpty()) {
                TextView you = ui.text(14, ui.sub, Ui.REGULAR);
                you.setText(getString(R.string.class_quiz_you_wrote, quizTyped));
                Ui.bidi(you);
                c.addView(you, Page.full(0, ui.dp(4)));
            }
            if (kind == ClassPlan.Question.PLURAL && q.plural != null) {
                // the rule behind the plural, so the next noun can be guessed
                TextView rule = ui.text(14, ui.sub, Ui.REGULAR);
                GrammarViews.explain(rule, PluralDrill.rule(q.plural, explain));
                rule.setLineSpacing(0, 1.25f);
                c.addView(rule, Page.full(0, ui.dp(4)));
            }
            TextView next = ui.pill(getString(R.string.next), true);
            next.setOnClickListener(v -> {
                if (android.os.SystemClock.uptimeMillis() - quizAnsweredAt < 500) return;   // the answer's own tap, twice
                quizNextAt = android.os.SystemClock.uptimeMillis();
                quizAt++;
                quizChosen = -1;
                quizTyped = "";
                quizHeard = "";
                quizSayingAt = -1;
                draw(false);
                ScreenReader.focus(page.content.findViewWithTag("question"));
            });
            next.setMinHeight(ui.dp(50));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            np.topMargin = ui.dp(10);
            c.addView(next, np);
        }
    }

    /** The buttons of a question with choices; once answered, the right one and the one chosen marked. */
    private void choices(ClassPlan.Question q, boolean answered) {
        LinearLayout c = page.content;
        for (int i = 0; i < q.choices.size(); i++) {
            int idx = i;
            boolean german = q.kind == ClassPlan.Question.ARTICLE || q.kind == ClassPlan.Question.PLURAL;
            TextView b = ui.pill(ScreenReader.own(q.choices.get(i), german ? Lang.DE : explain), false);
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
                    b.setBackground(ui.outline(ui.surface, ui.line, 20));
                    b.setTextColor(ui.sub);
                }
                b.setClickable(false);
            } else {
                b.setOnClickListener(v -> answer(q, idx));
            }
            c.addView(b, Page.full(0, ui.dp(8)));
        }
    }

    /** "Listen again" and "Slowly" for a word heard but not shown. */
    private View listenRow(String word) {
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(10));       // under each other with a large font
        LinearLayout again = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.listen_again));
        again.setOnClickListener(v -> Speech.speak(this, word, Lang.DE));
        again.setTag("question");
        row.addView(again);
        LinearLayout slow = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.slowly));
        slow.setOnClickListener(v -> Speech.speak(this, word, Lang.DE, 0.6f));
        row.addView(slow);
        return row;
    }

    /** The field to type a heard word in, with Check, and "I don't know" under it. */
    private void typeRow(ClassPlan.Question q) {
        LinearLayout c = page.content;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        EditText in = new EditText(this);
        in.setHint(R.string.write_what_you_hear);
        in.setHintTextColor(ui.sub);
        in.setTextColor(ui.text);
        ui.textSize(in, 17);
        in.setSingleLine(true);
        // no autocorrect: it would hide the learner's own mistakes
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        in.setTextDirection(View.TEXT_DIRECTION_LTR);
        in.setBackground(ui.outline(ui.bg, ui.fieldLine, 12));
        in.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        in.setText(quizTyped);
        in.setSelection(in.getText().length());
        in.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int b, int n) { }

            @Override public void onTextChanged(CharSequence t, int a, int b, int n) { }

            @Override public void afterTextChanged(android.text.Editable e) {
                if (quizChosen < 0) quizTyped = e.toString();       // kept when the screen turns
            }
        });
        row.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView check = ui.pill(getString(R.string.check), true);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = ui.dp(10);
        row.addView(check, cp);
        Runnable run = () -> {
            String t = in.getText().toString().trim();
            if (t.isEmpty()) {
                in.requestFocus();
                android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (im != null) im.showSoftInput(in, 0);
                return;
            }
            hideKeyboard(in);
            quizTyped = t;
            answer(q, ClassPlan.typed(q.word, t).grade.ordinal());
        };
        check.setOnClickListener(v -> run.run());
        in.setOnEditorActionListener((v, id, ev) -> {
            run.run();
            return true;
        });
        c.addView(row, Page.full(0, ui.dp(4)));
        dontKnow(() -> {
            hideKeyboard(in);
            quizTyped = "";
            answer(q, Dictation.Grade.WRONG.ordinal());
        });
    }

    /** "Say it" (the speech recogniser), what it heard when that was not the word, and "I don't know". */
    private void sayRow(ClassPlan.Question q) {
        LinearLayout c = page.content;
        LinearLayout mic = ui.actionPill(Icons.Kind.MIC, getString(R.string.rv_say_now));
        mic.setOnClickListener(Ui.once(v -> listenFor(q)));     // one recogniser, not two on a double tap
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.gravity = Gravity.CENTER_HORIZONTAL;
        c.addView(mic, mp);
        if (!quizHeard.isEmpty()) {
            TextView h = ui.text(15, ui.danger, Ui.MEDIUM);
            h.setText(getString(R.string.rv_heard_try, quizHeard));
            h.setGravity(Gravity.CENTER);
            Ui.bidi(h);
            h.setTag("verdict");
            c.addView(h, Page.full(ui.dp(10), 0));
        }
        dontKnow(() -> answer(q, WordQuiz.WRONG));
    }

    /** "I don't know – show me": the question answered as missed. */
    private void dontKnow(Runnable then) {
        TextView skip = ui.text(14, ui.accent, Ui.MEDIUM);
        skip.setText(R.string.rm_dont_know);
        skip.setGravity(Gravity.CENTER);
        skip.setMinHeight(ui.dp(48));
        skip.setOnClickListener(Ui.once(v -> then.run()));
        page.content.addView(skip, Page.full(ui.dp(8), 0));
    }

    private void hideKeyboard(View v) {
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    /** Why a typed word is only almost right, in words. */
    private String note(String n, ClassBook.Word w) {
        switch (n) {
            case Dictation.NOTE_CAPITAL: return getString(R.string.note_capital);
            case Dictation.NOTE_UMLAUT: return getString(R.string.note_umlaut);
            case Dictation.NOTE_TYPO: return getString(R.string.note_typo);
            case ClassPlan.NOTE_ARTICLE: return getString(R.string.note_article);
            case ClassPlan.NOTE_OTHER_ARTICLE: return getString(R.string.class_quiz_other_article, w.article());
            default: return n;
        }
    }

    /** The right word with the letters that were missed in red on a soft background. */
    private CharSequence marked(String text, boolean[] missed) {
        SpannableStringBuilder b = new SpannableStringBuilder(text);
        for (int i = 0; i < text.length() && i < missed.length; i++) {
            if (!missed[i]) continue;
            b.setSpan(new android.text.style.ForegroundColorSpan(ui.danger), i, i + 1, 0);
            b.setSpan(new android.text.style.BackgroundColorSpan(ui.danger & 0x26FFFFFF), i, i + 1, 0);
        }
        return b;
    }

    /** Starts the phone's speech recogniser in German for the SAY question shown; its answer comes to onActivityResult. */
    @SuppressWarnings("deprecation")
    private void listenFor(ClassPlan.Question q) {
        if (justNext()) return;
        Intent it = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        if (it.resolveActivity(getPackageManager()) == null) {
            Toast.makeText(this, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "de-DE");
        it.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "de-DE");
        it.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        it.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, ClassPlan.meaning(q.word, explain));
        quizSayingAt = quizAt;
        try {
            startActivityForResult(it, SPEECH);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SPEECH) return;
        ArrayList<String> got = Heard.of(this, result, data);
        if (got == null) return;
        if (!ready) {
            pendingHeard = got;                         // the screen was made again: used once the plan is read
            return;
        }
        if (heard(got)) {
            draw(true);
            ScreenReader.focus(page.content.findViewWithTag("verdict"));
        }
    }

    /**
     * What the recogniser heard for the SAY question shown: right (the question answered), or kept to show "Heard
     * … Try again." False when that question is no longer shown.
     */
    private boolean heard(List<String> got) {
        ClassBook.Lektion k = lektion(shown);
        if (k == null || !quizOn || quizChosen >= 0 || quizSayingAt != quizAt) return false;
        List<ClassPlan.Question> qs = questions(k);
        if (quizAt >= qs.size() || qs.get(quizAt).kind != ClassPlan.Question.SAY) return false;
        ClassPlan.Question q = qs.get(quizAt);
        String as = ClassPlan.heardAs(q.word, got);
        quizHeard = as != null ? as : got.get(0);       // the guess that was the word, else the recogniser's best
        if (as != null) {
            record(q, WordQuiz.RIGHT);
            if (!Feel.screenReader(this)) Speech.speak(this, q.word.de, Lang.DE);
        }
        return true;
    }

    /** Whether Next was tapped a moment ago: a second tap of it is not an answer to the question it brought. */
    private boolean justNext() {
        return android.os.SystemClock.uptimeMillis() - quizNextAt < 500;
    }

    /** The answer to the question shown, counted and drawn. */
    private void answer(ClassPlan.Question q, int choice) {
        if (quizChosen >= 0 || justNext()) return;
        record(q, choice);
        draw(true);
        ScreenReader.focus(page.content.findViewWithTag("verdict"));
        if (Feel.screenReader(this)) return;
        // the right word said again; a heard word also after a miss, now that it is shown
        int kind = q.kind;
        boolean right = q.right(choice);
        if (right || kind == ClassPlan.Question.LISTEN || kind == ClassPlan.Question.TYPE)
            Speech.speak(this, kind == ClassPlan.Question.PLURAL ? q.choices.get(q.answer) : q.word.de, Lang.DE);
    }

    private void record(ClassPlan.Question q, int choice) {
        quizChosen = choice;
        quizAnsweredAt = android.os.SystemClock.uptimeMillis();
        boolean right = q.right(choice);
        if (right) quizRight++;
        else quizMissed.add(quizAt);
        if (quizKind >= 0) store.setClassDrill(ClassWords.answer(quizKind, q.word), right);      // a miss comes first next time
        nb.practiced(right, System.currentTimeMillis());      // the progress page and the streak count it
    }

    private void quizSummary(ClassBook.Lektion k, List<ClassPlan.Question> qs) {
        LinearLayout c = page.content;
        LinearLayout box = box(ui.accentSoft);
        TextView t = ui.text(24, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.class_quiz_done, quizRight, qs.size()));
        Ui.heading(t);
        t.setTag("question");                                    // (where Next leads after the last one)
        box.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        if (quizKind < 0) n.setText(R.string.class_quiz_note);
        else {
            List<ClassBook.Word> all = drillWords(k, quizKind);
            n.setText(getString(R.string.class_drill_note, known(all, quizKind, store.classDrill(true), store.classDrill(false)), all.size()));
            n.setLineSpacing(0, 1.2f);
        }
        box.addView(n, Page.full(ui.dp(6), 0));
        c.addView(box, Page.full(0, ui.dp(14)));
        List<ClassBook.Word> missed = new ArrayList<>();
        for (int i : quizMissed) if (i >= 0 && i < qs.size() && !missed.contains(qs.get(i).word)) missed.add(qs.get(i).word);
        if (!missed.isEmpty()) {
            c.addView(section(getString(R.string.class_quiz_missed)));
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setBackground(ui.round(ui.surface, 18));
            list.setClipToOutline(true);
            for (ClassBook.Word w : missed) list.addView(wordRow(w, k == null ? folderOf(w) : ClassPlan.folder(k)));
            c.addView(list, Page.full(0, ui.dp(10)));
            boolean any = false;
            for (ClassBook.Word w : missed) if (!isSaved(w)) any = true;
            if (any) {
                TextView add = ui.pill(getString(R.string.class_quiz_add_missed), false);
                add.setOnClickListener(Ui.once(v -> {
                    // a word with a card already (reviewed before, or taken off) keeps its own translation and folder
                    int added = 0;
                    if (k != null) added = saveWords(missed, ClassPlan.folder(k));
                    else for (ClassBook.Word w : missed) added += saveWords(Collections.singletonList(w), folderOf(w));
                    Toast.makeText(this, getResources().getQuantityString(R.plurals.class_added, added, added,
                            k == null ? ClassBook.BOOK : ClassPlan.folder(k)),
                            Toast.LENGTH_LONG).show();
                    draw(true);
                }));
                c.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
        TextView again = ui.pill(getString(quizKind < 0 ? R.string.class_quiz_again : R.string.class_drill_more), true);
        again.setOnClickListener(Ui.once(v -> {
            if (quizKind < 0) startQuiz();
            else startDrill(quizKind);
        }));
        again.setMinHeight(ui.dp(50));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = ui.dp(10);
        c.addView(again, ap);
        TextView back = ui.pill(k == null ? getString(R.string.class_drill_back) : getString(R.string.class_quiz_back, k.number), false);
        back.setOnClickListener(Ui.once(v -> onBackPressed()));     // to the place of the page the quiz began at
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = ui.dp(8);
        c.addView(back, bp);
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
