package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Learn: the course. The home of it shows today's plan (new words, the next grammar lesson, reviews, weak spots,
 * each ticked when done), the level, and its path: word units of eight words with the level's grammar lessons
 * among them ({@link LearnPath}), and the learner's weak spots. A lesson runs one
 * exercise at a time: new words are introduced and practised; due and weak words are asked the way they
 * need (meaning, writing, article, verb form, saying); a wrong answer comes back at the end. At the end:
 * the result, the words to practise again, and what comes tomorrow. Everything is kept ({@link Course}).
 */
public final class LearnActivity extends Activity {
    private static final int SPEECH = 91;
    /**
     * Opens Learn for one word drill only ({@link Course#ARTICLE}, {@link Course#FORM}, {@link Course#SPEAKING},
     * or -1 for the weak words), e.g. from the Practice tab: when it ends, the screen closes.
     */
    static final String EXTRA_DRILL = "io.github.samaliyan.trilingo.DRILL";
    private static final int NO_DRILL = Integer.MIN_VALUE;
    /**
     * Opens Learn for one lesson of a Lektion of My class (its number): the Lektion's next words not met yet
     * ({@link ClassPlan#LEARN_AT_ONCE}), introduced and practised, then saved in the Lektion's folder. When it
     * ends, the screen closes (back to the Lektion).
     */
    static final String EXTRA_CLASS = "io.github.samaliyan.trilingo.CLASS_LEKTION";
    /** The Learn tab, with today's next open step begun at once (from the first page's "To do today"). */
    static final String EXTRA_GO = "io.github.samaliyan.trilingo.GO";
    private boolean beginNow;

    private Ui ui;
    private Page page;
    private Store store;
    private Notebook nb;
    private Course course;
    private final Random random = new Random();
    /** The level's words (course order), per language and level. */
    private static final Map<String, List<Course.Entry>> ENTRIES = new HashMap<>();

    // the lesson running
    private List<Course.Exercise> lesson;
    private String lessonTitle;
    private int at, right, answeredCount;
    private boolean answered, noSpeaking;
    private final Set<String> movedOn = new HashSet<>();
    private final List<Course.WordState> newWords = new ArrayList<>(), troubles = new ArrayList<>();
    private TextView feedback, go;
    /** The feedback line, with a speaker for the right answer at its end (shown once answered). */
    private View feedbackBox;
    private EditText field;
    private ProgressBar bar;
    /** The big word or question of the step shown (a listening question shows its word there once answered). */
    private TextView promptView;
    /** Under the feedback: an "almost" spelling with the wrong and missing letters marked. */
    private TextView diffLine;
    /** Under the feedback: the gender tip after a wrong article (filled in the background). */
    private LinearLayout tipBox;
    /** What a wrong choice means ("You chose «X»: that means …"), for the feedback; null when not known. */
    private String chosenNote;
    /** This screen's own small store: the day the text with today's words was opened. */
    private static final String PREFS = "learn_extra", QUIET_UNTIL = "quietUntil";
    /** "I can't speak now": no word is asked to be said for an hour (on a bus, beside someone asleep). */
    private static final long QUIET_MS = 3_600_000L;

    /** The lesson running is the weak words' drill: done to the end, it ticks "weak spots" in today's plan. */
    private boolean weakRun;
    /** The lesson running is the review step of today's plan (only words due): ticked once it is done. */
    private boolean reviewRun;
    /** The lesson running is one on top of the plan ({@link #runExtra}). */
    private boolean extraRun;
    /** Today's plan as last drawn; null before (a lesson goes on after the screen was made anew). */
    private LearnDay day;
    /** The drill this screen was opened for ({@link #EXTRA_DRILL}), or {@link #NO_DRILL} for the plan. */
    private int drillOnly = NO_DRILL;
    /** The Lektion of My class whose new words this screen was opened for ({@link #EXTRA_CLASS}); 0: none. */
    private int classLektion;
    /** Opened as the Learn tab: the tab bar under the plan, and Back goes to Translate. */
    private boolean tabRoot;
    private TabBar tabBar;
    private int themeAtStart, scaleAtStart;
    /** The path's earlier steps, and the steps far ahead, are open. */
    private boolean pathBefore, pathAhead;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        nb = Store.notebook(this);
        course = Store.course(this);
        if (getIntent().getIntExtra(EXTRA_CLASS, 0) > 0) nb = Store.classWords(this);      // a lesson of My class: its cards
        // sentence questions use only examples already found (looked for in the background, see prefetchExamples);
        // the course outlives this screen, so the lookup holds the app's context only (not this activity)
        Context app = getApplicationContext();
        Store appStore = new Store(app);
        course.examples = s -> SentenceFinder.cached(SentenceFinder.key(s.lang, Profile.level(app, appStore.learning()), s.word));
        course.twoParts = s -> {
            Stories.Line[] kept = VerbGap.cached(SentenceFinder.key(s.lang, Profile.level(app, appStore.learning()), s.word));
            return kept == null ? null : kept[0];
        };
        page = new Page(this, ui, getString(R.string.learn));
        themeAtStart = store.look();             // the light/dark choice and the style
        scaleAtStart = store.textScale();
        pathBefore = saved != null && saved.getBoolean("pathBefore");
        pathAhead = saved != null && saved.getBoolean("pathAhead");
        drillOnly = getIntent().getIntExtra(EXTRA_DRILL, NO_DRILL);
        classLektion = Math.max(0, getIntent().getIntExtra(EXTRA_CLASS, 0));
        tabRoot = !openedForOne() && TabBar.openedAsTab(this, saved);
        beginNow = saved == null && !openedForOne() && getIntent().getBooleanExtra(EXTRA_GO, false);
        tabBar = new TabBar(this, ui, TabBar.LEARN);
        page.root.addView(tabBar);
        chrome();
        Speech.warmUp(this);        // the app-wide voice (one engine, so voices of two screens do not overlap)
        loading();
        // made anew (dark mode, language, text size switched, or the app closed by Android meanwhile):
        // the lesson running goes on where it was
        Bundle running = saved == null ? null : saved.getBundle("lesson");
        // the summary of a lesson just done stays on the screen too (it is not counted again)
        Bundle summary = saved == null ? null : saved.getBundle("summary");
        pendingLesson = running;
        pendingSummary = summary;
        Runnable ready = () -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            Runnable begin = () -> {
                if (lesson != null) return;
                if (classLektion > 0) classLesson();
                else if (drillOnly == NO_DRILL) home();
                else withEntries(() -> {
                    if (lesson == null && !onSummary) drill(drillOnly);   // nothing to drill: said on the screen
                });
            };
            // (the level's words first: the lesson and the summary use them; a Lektion's lesson has its own)
            Runnable restore = () -> {
                pendingLesson = null;
                pendingSummary = null;
                if (lesson != null) return;
                if (running != null && restoreLesson(running)) return;
                if (summary != null && restoreSummary(summary)) return;
                begin.run();
            };
            if (running == null && summary == null) begin.run();
            else if (classLektion > 0) restore.run();
            else withEntries(restore);
        });
        // a Lektion's words: the plan of My class is read first (it waits for the dictionaries too)
        if (classLektion > 0) ClassActivity.load(this, ready);
        else Lexicon.load(this, ready);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // brought to the front by the tab bar: from now on this screen is the Learn tab; above a page that was open
        // (the reminder, over a test) it is not: Back goes back to that page
        boolean tab = TabBar.tabNow(this, tabRoot, intent, false) && !openedForOne();
        if (tab != tabRoot) {
            tabRoot = tab;
            chrome();
        }
        beginNow = lesson == null && pendingLesson == null && pendingSummary == null && !openedForOne() && intent.getBooleanExtra(EXTRA_GO, false);
        if (beginNow) onSummary = false;                  // (onResume draws the plan, which begins the step)
    }

    /** Opened for one drill or one Lektion's words, not for the plan: the screen closes when it ends. */
    private boolean openedForOne() {
        return drillOnly != NO_DRILL || classLektion > 0;
    }

    /** Opened for one drill or one Lektion, and that is over: nothing on it is worth coming back to. */
    boolean oneIsDone() {
        return openedForOne() && lesson == null && pendingLesson == null;
    }

    /** The tab bar (the plan of the Learn tab, not during a lesson) and the Back button of the top bar. */
    private void chrome() {
        boolean plan = lesson == null && !onSummary;
        tabBar.setVisibility(tabRoot && lesson == null ? View.VISIBLE : View.GONE);
        page.showBack(!tabRoot || !plan);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(TabBar.EXTRA_TAB, tabRoot);
        out.putBoolean("pathBefore", pathBefore);
        out.putBoolean("pathAhead", pathAhead);
        if (lesson != null) out.putBundle("lesson", saveLesson());
        else if (onSummary && summaryState != null) out.putBundle("summary", summaryState);
        else {
            // turned again before it was put back: kept as it is
            if (pendingLesson != null) out.putBundle("lesson", pendingLesson);
            if (pendingSummary != null) out.putBundle("summary", pendingSummary);
        }
    }

    // ------------------------------------------------------------------ keeping a lesson over a recreation

    private Bundle saveLesson() {
        Bundle b = new Bundle();
        b.putString("title", lessonTitle);
        // an exercise already answered is counted: the lesson goes on with the next one
        b.putInt("at", answered ? at + 1 : at);
        b.putInt("right", right);
        b.putInt("answeredCount", answeredCount);
        b.putBoolean("noSpeaking", noSpeaking);
        b.putBoolean("weakRun", weakRun);
        b.putBoolean("reviewRun", reviewRun);
        b.putBoolean("extraRun", extraRun);
        // what was typed and not checked yet
        if (!answered && field != null) b.putString("typed", field.getText().toString());
        b.putStringArrayList("movedOn", new ArrayList<>(movedOn));
        ArrayList<Bundle> ex = new ArrayList<>();
        for (Course.Exercise e : lesson) {
            Bundle x = wordBundle(e.word);
            x.putInt("kind", e.kind);
            x.putStringArrayList("choices", e.choices == null ? new ArrayList<>() : new ArrayList<>(e.choices));
            x.putString("person", e.person);
            x.putString("tense", e.tense);
            x.putString("form", e.form);
            x.putBoolean("again", e.again);
            if (e.line != null) {
                x.putString("lineText", e.line.text);
                x.putString("lineFa", e.line.fa);
                x.putString("lineOther", e.line.other);
            }
            ex.add(x);
        }
        b.putParcelableArrayList("exercises", ex);
        b.putParcelableArrayList("newWords", wordBundles(newWords));
        b.putParcelableArrayList("troubles", wordBundles(troubles));
        return b;
    }

    private static ArrayList<Bundle> wordBundles(List<Course.WordState> ws) {
        ArrayList<Bundle> out = new ArrayList<>();
        for (Course.WordState w : ws) out.add(wordBundle(w));
        return out;
    }

    private static Bundle wordBundle(Course.WordState s) {
        Bundle x = new Bundle();
        x.putString("lang", s.lang.code);
        x.putString("word", s.word);
        x.putString("display", s.display);
        x.putString("back", s.back);
        x.putInt("stage", s.stage);
        x.putInt("wordRight", s.right);
        x.putInt("wordWrong", s.wrong);
        x.putIntArray("mistakes", s.mistakes.clone());
        x.putLong("introduced", s.introduced);
        x.putLong("seen", s.seen);
        x.putBoolean("noun", s.noun);
        x.putBoolean("verb", s.verb);
        x.putBoolean("visitor", s.visitor);
        return x;
    }

    /**
     * The word of a kept exercise: the course's own (so answers count on it), or — a new word not met yet —
     * made again from what was kept, once per word ({@code made}), as the lesson had it.
     */
    private Course.WordState wordOf(Bundle x, Map<String, Course.WordState> made) {
        Lang l = Lang.of(x.getString("lang"));
        String word = x.getString("word");
        if (l == null || word == null) return null;
        Course.WordState s = x.getBoolean("visitor") ? course.kept(l, word) : course.state(l, word);
        if (s != null) return s;
        String key = l.code + "|" + SameLetters.key(l, word);      // essen and Essen are two words of a lesson
        s = made.get(key);
        if (s != null) return s;
        s = new Course.WordState();
        s.lang = l;
        s.word = word;
        s.display = x.getString("display", word);
        s.back = x.getString("back", "");
        s.stage = x.getInt("stage");
        s.right = x.getInt("wordRight");
        s.wrong = x.getInt("wordWrong");
        int[] m = x.getIntArray("mistakes");
        if (m != null) System.arraycopy(m, 0, s.mistakes, 0, Math.min(m.length, s.mistakes.length));
        s.introduced = x.getLong("introduced");
        s.seen = x.getLong("seen");
        s.noun = x.getBoolean("noun");
        s.verb = x.getBoolean("verb");
        s.visitor = x.getBoolean("visitor");
        made.put(key, s);
        return s;
    }

    /** Puts back a lesson kept by {@link #saveLesson}; false when it cannot be (then the plan is shown). */
    @SuppressWarnings("deprecation")
    private boolean restoreLesson(Bundle b) {
        try {
            ArrayList<Bundle> ex = b.getParcelableArrayList("exercises");
            if (ex == null || ex.isEmpty()) return false;
            Map<String, Course.WordState> made = new HashMap<>();
            List<Course.Exercise> list = new ArrayList<>();
            for (Bundle x : ex) {
                Course.WordState w = wordOf(x, made);
                if (w == null) return false;
                List<String> choices = x.getStringArrayList("choices");
                int kind = x.getInt("kind");
                String lt = x.getString("lineText");
                Stories.Line line = lt == null ? null : new Stories.Line(lt, x.getString("lineFa", ""), x.getString("lineOther", ""));
                // a sentence question without its sentence: written instead
                if ((kind == Course.GAP_CHOOSE || kind == Course.GAP_WRITE) && (line == null || x.getString("form") == null)) kind = Course.WRITE;
                list.add(new Course.Exercise(kind, w, choices == null ? new ArrayList<>() : choices,
                        x.getString("person"), x.getString("tense"), x.getString("form"), x.getBoolean("again"), line));
            }
            List<Course.WordState> news = new ArrayList<>(), hard = new ArrayList<>();
            for (String k : new String[]{"newWords", "troubles"}) {
                ArrayList<Bundle> ws = b.getParcelableArrayList(k);
                if (ws == null) continue;
                for (Bundle x : ws) {
                    Course.WordState w = wordOf(x, made);
                    if (w != null) ("newWords".equals(k) ? news : hard).add(w);
                }
            }
            lesson = list;
            at = Math.max(0, b.getInt("at"));
            right = b.getInt("right");
            answeredCount = b.getInt("answeredCount");
            noSpeaking = b.getBoolean("noSpeaking");
            weakRun = b.getBoolean("weakRun");
            reviewRun = b.getBoolean("reviewRun");
            extraRun = b.getBoolean("extraRun");
            movedOn.clear();
            ArrayList<String> moved = b.getStringArrayList("movedOn");
            if (moved != null) movedOn.addAll(moved);
            newWords.clear();
            newWords.addAll(news);
            troubles.clear();
            troubles.addAll(hard);
            lessonTitle = b.getString("title", getString(R.string.learn));
            onSummary = false;
            page.title.setText(lessonTitle);
            ways();
            show();
            String typed = b.getString("typed", "");
            if (field != null && !typed.isEmpty()) {
                field.setText(typed);
                field.setSelection(typed.length());
            }
            chrome();
            return true;
        } catch (RuntimeException e) {
            lesson = null;
            return false;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.look() != themeAtStart || store.textScale() != scaleAtStart) {
            recreate();             // changed in Settings (Me tab) meanwhile; a running lesson is kept
            return;
        }
        DataNotice.onResume(this, ui);
        if (openedForOne()) return;
        // back from another app: the plan is drawn again, but the summary of a lesson just done stays
        // (not while a saved lesson is still to be restored: the plan would flash up before it)
        if (lesson == null && (!onSummary || !ofThePlan(summaryState)) && pendingLesson == null && pendingSummary == null
                && Lexicon.dict(Lang.DE) != null) home();
    }

    /** A lesson, or a summary, from the saved state waits for the dictionaries to be restored (see onCreate). */
    private Bundle pendingLesson, pendingSummary;

    /** The end-of-lesson summary is on the screen. */
    private boolean onSummary;

    @Override protected void onPause() {
        super.onPause();
        beginNow = false;                           // (left before the plan was there: nothing begins by itself later)
        course.save();
        WidgetProvider.updateAll(this);
    }

    @Override protected void onDestroy() {
        Speech.stop();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (lesson != null) {
            if (answered && at >= lesson.size() - 1) {        // all answered: the lesson counts as done
                at++;
                show();
                return;
            }
            LeaveRound.ask(this, ui, at > 0 || answered, R.string.learn_quit_question, () -> {
                lesson = null;
                course.save();
                if (openedForOne()) finish();
                else home();
            });
            return;
        }
        if (onSummary && !openedForOne()) {
            home();                 // the summary of a lesson: back to the plan
            return;
        }
        if (tabRoot && !openedForOne()) {
            TabBar.open(this, TabBar.TRANSLATE);       // the tab stays as it is, Translate comes to the front
            return;
        }
        super.onBackPressed();
    }

    private void loading() {
        page.content.removeAllViews();
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
    }

    /** The language being learned: the learning profile's (chosen in Me or in the introduction); German in My class. */
    private Lang lang() {
        return classLektion > 0 ? Lang.DE : store.learning();
    }

    private String level() {
        return Profile.level(this, lang());
    }

    /** The words the choices of a question come from: the Lektion's in a class lesson (made once), else the level's. */
    private List<Course.Entry> choicesFrom() {
        if (classLektion == 0) return day != null ? day.words : entries();
        if (classPool == null) {
            ClassBook.Lektion k = ClassActivity.lektionOf(classLektion);
            if (k == null) return new ArrayList<>();
            classPool = new ArrayList<>();
            for (ClassBook.Word w : k.words) classPool.add(classEntry(w));
        }
        return classPool;
    }

    private List<Course.Entry> classPool;

    /** The level's words once worked out ({@link #withEntries}); empty before. */
    private List<Course.Entry> entries() {
        return entries(lang(), level());
    }

    static List<Course.Entry> entries(Lang l, String level) {
        List<Course.Entry> e = ENTRIES.get(l.code + level);
        return e == null ? new ArrayList<>() : e;
    }

    /** Works out a level's words (a dictionary lookup for each: in the background); null when there was too little memory. */
    static List<Course.Entry> workOut(Lang l, String level) {
        try {
            return Course.entries(l, level, Lexicon.levels(l), Lexicon.words(l), Lexicon.dict(l), Lexicon.nouns(), Lexicon::mainlyVerb, Lexicon.themes());
        } catch (OutOfMemoryError | StackOverflowError x) {
            return null;                                 // the answer must still come, or "Loading" stays
        }
    }

    /** Keeps what {@link #workOut} found (on the main thread); nothing found is tried again the next time. */
    static void keep(Lang l, String level, List<Course.Entry> e) {
        if (e != null && !e.isEmpty()) ENTRIES.put(l.code + level, e);
    }

    /** The level whose words are being worked out in the background, and what runs once they are. */
    private String entriesPending;
    private Runnable entriesThen;
    /** Counts the requests: only the newest one's {@code then} runs (the level may have changed meanwhile). */
    private int entriesGen;

    /**
     * Runs {@code then} once the level's words are known ({@link #entries}). The first time for a level they are
     * worked out in the background (a dictionary lookup for each of up to some 5700 words): "Loading" meanwhile.
     */
    private void withEntries(Runnable then) {
        Lang l = lang();
        String lv = level(), k = l.code + lv;
        if (ENTRIES.containsKey(k)) {
            entriesThen = null;                          // a level still loading in the background no longer draws
            entriesPending = null;
            entriesGen++;
            then.run();
            return;
        }
        entriesThen = then;
        if (k.equals(entriesPending)) return;            // already on its way: only the newest then runs
        entriesPending = k;
        int gen = ++entriesGen;
        loading();
        Net.run(() -> workOut(l, lv), (e, err) -> {
            if (k.equals(entriesPending)) entriesPending = null;
            keep(l, lv, e);                              // right for its level, whichever request it was
            if (isFinishing() || isDestroyed() || gen != entriesGen) return;
            Runnable r = entriesThen;
            entriesThen = null;
            if (r != null) r.run();                      // a failure shows the plan without words (tried again next time)
        });
    }

    // ------------------------------------------------------------------ the plan

    /** The grammar lessons of the level, in the Grammar reference's order (the grammar of Learn's path). */
    private List<Grammar.Lesson> grammarLessons() {
        return grammarLessons(lang(), level());
    }

    static List<Grammar.Lesson> grammarLessons(Lang l, String level) {
        Grammar g = Lexicon.grammar();
        return g == null ? new ArrayList<>() : LearnPath.lessons(g.of(l), level);
    }

    /**
     * The plan: today's steps (new words, the next grammar lesson, reviews, weak spots) with Start / Continue,
     * the level, the path of the level (word units and grammar lessons, {@link LearnPath}) around the learner's
     * place, and the weak spots. Drawn again whenever the screen comes back (a lesson done elsewhere ticks its step).
     */
    private void home() {
        lesson = null;
        onSummary = false;
        summaryState = null;
        weakRun = false;
        page.title.setText(R.string.learn);
        chrome();
        withEntries(() -> {
            if (lesson != null || onSummary) return;       // a lesson was started meanwhile
            prefetchExamples(plan());
        });
    }

    /** Today's plan as it stands now; the level's words are known ({@link #withEntries}). The first page's "To do today" takes it too. */
    static LearnDay today(Context c, LearnDay.Due due, boolean readFound, long now) {
        Store store = new Store(c);
        Lang l = store.learning();
        String level = Profile.level(c, l);
        Notebook nb = Store.notebook(c);
        Course course = Store.course(c);
        GrammarProgress gp = Store.grammarProgress(c);
        LearnDay.Today t = new LearnDay.Today();
        t.due = due.reviews.size();
        t.own = due.own.size();
        t.grammarQuestions = GrammarReviewActivity.plan(c).size();
        // the review step: done once its lesson is done today (a backlog of 60 words does not keep the plan open)
        t.wordsReviewed = store.reviewLessonDay(l) == gp.dayKey(now);
        t.weakDone = store.weakDrillDay(l) == gp.dayKey(now);
        t.readFound = readFound;
        t.readDone = readToday(store, now) != null;
        // (a word known from My class is known here too; it is reviewed there)
        Notebook cls = l == Lang.DE ? Store.classWords(c) : null;
        t.card = w -> {
            Notebook.Card own = card(nb, course, l, w);
            return own != null || cls == null ? own : card(cls, course, l, w);
        };
        String folder = c.getString(R.string.learn_folder, l.label, level);
        t.formerly = w -> {
            // (its card may have been moved or the folder renamed since: then a word of this level's list)
            Notebook.Card k = card(nb, course, l, w);
            return k != null && folder.equals(k.folder)
                    || Lexicon.levels(l) != null && level.equals(Lexicon.levels(l).of(w, l, Lexicon.nouns()));
        };
        return new LearnDay(course, l, entries(l, level), grammarLessons(l, level), gp, t, now);
    }

    /** The card a word of the course is reviewed by, or null. */
    private static Notebook.Card card(Notebook nb, Course course, Lang l, String word) {
        Course.WordState s = course.state(l, word);
        return nb.taught(l, word, s == null ? null : s.back);
    }

    /** Draws the plan (see {@link #home}); the level's words are known. Returns the words due. */
    private List<Course.WordState> plan() {
        LinearLayout c = page.content;
        c.removeAllViews();
        long now = System.currentTimeMillis();
        ways();
        LearnDay.Due cards = dueCards(now, course.ownAskedOn(lang(), now));
        List<Course.WordState> due = states(cards);
        // a text with today's new words: looked for in the background; the plan is drawn again once found
        Object[] read = readPick(this, now, () -> {
            if (!isFinishing() && !isDestroyed() && lesson == null && !onSummary) plan();
        });
        day = today(this, cards, read != null, now);
        LearnDay day = this.day;
        List<Course.Entry> all = day.words;
        List<List<Course.Entry>> units = day.units;
        List<Grammar.Lesson> lessons = grammarLessons();
        List<LearnPath.Item> path = day.path;
        int cur = day.cur, here = day.here, gAt = day.grammarAt;
        Course.Track t = course.track(lang());
        GrammarProgress gp = Store.grammarProgress(this);
        List<LearnPath.Step> steps = day.steps;
        int open = day.open;
        boolean allDone = day.done();

        LinearLayout box = box(ui.accentSoft);
        TextView th = ui.line(13, ui.accent, Ui.MEDIUM);
        th.setText(allDone ? R.string.learn_today_done : R.string.learn_today);
        box.addView(th);
        TextView tt = ui.text(22, ui.text, Ui.MEDIUM);
        tt.setText(day.finished ? getString(R.string.learn_level_finished, level())
                : allDone ? getString(R.string.learn_today_done_title)
                : getString(R.string.learn_today_title, level(), unitTitle(cur, cur < day.units.size() ? day.units.get(cur) : new ArrayList<>())));
        box.addView(tt, Page.full(ui.dp(4), ui.dp(8)));
        Grammar.Lesson stepLesson = day.grammarToday != null ? day.grammarToday : day.nextGrammar;
        for (int i = 0; i < steps.size(); i++) {
            LearnPath.Step s = steps.get(i);
            String text;
            switch (s.kind) {
                case LearnPath.WORDS:
                    text = getString(R.string.learn_step_words, s.done ? t.newToday : day.fresh.size(), cur + 1);
                    break;
                case LearnPath.LESSON:
                    text = Grammar.ownLine(getString(R.string.learn_step_grammar, stepLesson.title(store.explainLang())), stepLesson.title(store.explainLang()));
                    break;
                case LearnPath.READ:
                    // done: the text read today, whichever it was
                    text = s.done ? readTitle(readToday(store, now)) : read == null ? getString(R.string.stories)
                            : getString(R.string.learn_step_read, (String) read[2], (Integer) read[3]);
                    break;
                case LearnPath.REVIEW: {
                    int g = GrammarReviewActivity.plan(this).size();
                    text = s.done ? getString(R.string.learn_step_review_done)
                            : day.reviewWords > 0 && g > 0 ? getString(R.string.learn_step_review, day.reviewWords, g)
                            : day.reviewWords > 0 ? getResources().getQuantityString(R.plurals.learn_step_review_words, day.reviewWords, day.reviewWords)
                            : getString(R.string.learn_step_review_grammar, g);
                    break;
                }
                default:
                    text = s.done ? getString(R.string.learn_step_weak_done) : getString(R.string.learn_step_weak, day.weak);
            }
            final int k = s.kind;
            // the grammar step opens its lesson: the next one, or the one done today (ticked)
            box.addView(stepRow(text, s.done, i == open, v -> {
                if (k == LearnPath.READ) openRead(s.done ? readText(readToday(store, now)) : read);
                else openStep(k, day, due, stepLesson);
            }), Page.full(0, ui.dp(2)));
        }
        // why there are fewer new words than chosen (the learner sees "5 new words a day" below)
        if (!allDone && (day.paused || day.fewer)) {
            TextView why = ui.text(13, ui.sub, Ui.REGULAR);
            why.setText(day.paused ? R.string.learn_new_paused : R.string.learn_new_fewer);
            why.setLineSpacing(0, 1.2f);
            box.addView(why, Page.full(ui.dp(4), 0));
        }
        boolean begin = beginNow;
        if (allDone || open < 0) beginNow = false;
        if (allDone) extras(box, day, due, cards.reviews.size(), !day.finished || levelDone(box, day, true));
        else if (open < 0) {
            // the level's words could not be worked out (too little memory just then): looked for again
            TextView missing = ui.text(15, ui.text, Ui.REGULAR);
            missing.setText(R.string.learn_words_missing);
            box.addView(missing, Page.full(0, 0));
            TextView again = ui.pill(getString(R.string.retry), true);
            again.setOnClickListener(Ui.once(v -> home()));
            box.addView(tall(again, 50), Page.full(ui.dp(10), 0));
        } else {
            TextView start = ui.pill(getString(LearnPath.anyDone(steps) ? R.string.learn_continue : R.string.learn_start), true);
            Runnable next = () -> {
                if (steps.get(open).kind == LearnPath.READ) openRead(read);
                else openStep(steps.get(open).kind, day, due, day.nextGrammar);
            };
            start.setOnClickListener(Ui.once(v -> next.run()));
            // (the plan may be drawn once more before the page is on the screen: only the button that stays begins)
            if (begin) start.post(() -> {
                if (!beginNow || isFinishing() || !start.isAttachedToWindow()) return;
                beginNow = false;
                if (lesson == null) next.run();
            });
            box.addView(tall(start, 50), Page.full(ui.dp(10), 0));
            if (day.finished) levelDone(box, day, false);
        }
        int streak = Streak.combined(nb.progress, gp, now);
        String perDay = t.dailyNew < t.most ? getString(R.string.learn_new_per_day_now, t.dailyNew, t.most)
                : getString(R.string.learn_new_per_day, t.dailyNew);
        TextView st = ui.text(13, ui.sub, Ui.REGULAR);
        st.setText(getResources().getQuantityString(R.plurals.streak_days, streak, streak) + " · " + perDay);
        // one streak in the whole app (a day with words or grammar counts), said as on Progress
        st.setContentDescription(getResources().getQuantityString(R.plurals.gx_streak_desc, streak, streak) + ". " + perDay);
        box.addView(st, Page.full(ui.dp(10), 0));
        c.addView(box, Page.full(0, ui.dp(14)));
        // My class: the learner's course book, Lektion by Lektion (German), right under today: a class student's
        // main way in, above the level of the general path
        if (lang() == Lang.DE) c.addView(classRow(), Page.full(0, ui.dp(14)));

        // level
        int met = day.met;
        LinearLayout lv = new LinearLayout(this);
        lv.setGravity(Gravity.CENTER_VERTICAL);
        TextView lvt = ui.lines(2, 15, ui.text, Ui.MEDIUM);
        lvt.setText(getString(R.string.learn_level, lang().label, level(), Levels.name(level())));
        lv.addView(lvt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView change = ui.pill(getString(R.string.learn_change_level), false);
        change.setOnClickListener(v -> Profile.chooseLevel(this, ui, this::home));
        lv.addView(change, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(lv, Page.full(ui.dp(4), ui.dp(6)));
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(Math.max(1, all.size()));
        pb.setProgress(met);
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        pb.setContentDescription(getString(R.string.learn_level_progress, met, all.size()));
        c.addView(pb, Page.full(0, 0));
        TextView lvp = ui.text(13, ui.sub, Ui.REGULAR);
        lvp.setText(getString(R.string.learn_level_progress, met, all.size()));
        c.addView(lvp, Page.full(ui.dp(2), ui.dp(14)));

        // not sure of the level: Find my level (while fewer than three things are done; not for a class student,
        // whose level is the book's: Find my level stays in Me › Level)
        int doneThings = 0;
        Grammar g = Lexicon.grammar();
        if (g != null) for (Grammar.Lesson l : g.of(lang())) if (gp.done(l.id)) doneThings++;
        doneThings += cur;                          // the units whose words are all met
        boolean inClass = lang() == Lang.DE && store.classLektion() > 0;
        if (doneThings < 3 && !inClass) c.addView(placementCard(), Page.full(0, ui.dp(14)));

        // the path of the level: word units and grammar lessons around the learner's place
        int[] w = LearnPath.window(path.size(), here);
        java.util.function.IntFunction<View> pathRow = i -> {
            LearnPath.Item it = path.get(i);
            return it.unit() ? unitRow(day, it.index) : grammarRow(lessons.get(it.index), gp, i == gAt, i > here, now);
        };
        if (w[0] > 0) morePath(c, true, 0, w[0], pathRow);
        for (int i = w[0]; i < w[1]; i++) c.addView(pathRow.apply(i), Page.full(0, ui.dp(8)));
        if (w[1] < path.size()) morePath(c, false, w[1], path.size(), pathRow);

        // weak spots: once there are mistakes (My mistakes is in the Practice tab all the time)
        List<Course.WordState> weakList = course.weak(lang());
        if (weakList.isEmpty()) return due;
        TextView wh = ui.line(13, ui.accent, Ui.MEDIUM);
        wh.setText(R.string.learn_weak_spots);
        c.addView(wh, Page.full(ui.dp(10), ui.dp(6)));
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < Math.min(3, weakList.size()); i++) {
            Course.WordState s = weakList.get(i);
            if (names.length() > 0) names.append(" · ");
            names.append(s.display).append(" (").append(skillName(s.weakest())).append(')');
        }
        LinearLayout wr = row(Icons.Kind.CARDS, getString(R.string.learn_weak_words, weakList.size()), names.toString());
        wr.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, MistakesActivity.class))));   // words and grammar, together
        c.addView(wr, Page.full(0, ui.dp(8)));
        // the word drills (articles, verb forms, saying) are in the Practice tab; Progress and the reminder in Me
        return due;
    }

    /**
     * A level finished (all words met, all grammar lessons done): said, with the way to the next one; returns false when
     * its button is the main one ({@code main}) of the box.
     */
    private boolean levelDone(LinearLayout box, LearnDay day, boolean main) {
        TextView n = ui.text(15, ui.text, Ui.REGULAR);
        n.setText(getString(R.string.learn_level_finished_note, day.words.size()));
        n.setLineSpacing(0, 1.25f);
        box.addView(n, Page.full(ui.dp(8), 0));
        int lv = java.util.Arrays.asList(Profile.LEVELS).indexOf(level());
        if (lv < 0 || lv + 1 >= Profile.LEVELS.length) return main;
        String next = Profile.LEVELS[lv + 1];
        return extra(box, getString(R.string.learn_level_next, next), main, v -> {
            Profile.setLevel(this, lang(), next);
            home();
        });
    }

    /**
     * Under a plan that is done: what else there is, never a button that finds nothing to do. The rest of the words due,
     * more new words, the words met practised again, a story to read; {@code reviews} of the words due were met before;
     * {@code first}: the first of them is the main button.
     */
    private void extras(LinearLayout box, LearnDay day, List<Course.WordState> due, int reviews, boolean first) {
        if (!due.isEmpty()) first = extra(box, getString(R.string.learn_more_review, due.size()), first, v ->
                runExtra(course.review(due(System.currentTimeMillis()), day.near(), random, LearnDay.REVIEW), R.string.review));
        List<Course.Entry> fresh = course.unmet(lang(), day.words, LearnDay.MORE);
        // not on top of a backlog: those words would only wait with the others
        if (!fresh.isEmpty() && reviews <= Course.FEW)
            first = extra(box, getResources().getQuantityString(R.plurals.learn_more_new, fresh.size(), fresh.size()), first, v ->
                    runExtra(course.newWordsLesson(lang(), fresh, day.near(), System.currentTimeMillis(), random), R.string.learn_today));
        List<Course.WordState> met = course.known(lang(), LearnDay.REVIEW);
        if (!met.isEmpty()) first = extra(box, getString(R.string.learn_more_practise), first, v ->
                runExtra(course.review(met, day.near(), random, LearnDay.REVIEW), R.string.learn_title_drill));
        extra(box, getString(R.string.learn_more_story), first, v -> startActivity(new Intent(this, StoriesActivity.class)));
    }

    /** A lesson on top of the plan, chosen by the learner: it changes neither the daily new words nor "Move up?". */
    private void runExtra(List<Course.Exercise> ex, int title) {
        if (ex.isEmpty()) {                          // (done elsewhere since the plan was drawn)
            home();
            return;
        }
        run(ex, getString(title));
        extraRun = true;
    }

    /** One button of {@link #extras}; returns false: the next one is not the main one. */
    private boolean extra(LinearLayout box, String label, boolean main, View.OnClickListener click) {
        TextView b = ui.pill(label, main);
        // (on the box in the soft accent colour, a button of that colour would not be seen)
        if (!main) b.setBackground(ui.ripple(ui.round(ui.surface, 20), 20));
        b.setOnClickListener(Ui.once(click));
        box.addView(tall(b, main ? 50 : 48), Page.full(ui.dp(main ? 10 : 8), 0));
        return false;
    }

    /** A button at least {@code dp} high, and higher when its label needs two lines (a large text size). */
    private TextView tall(TextView b, int dp) {
        b.setMinHeight(ui.dp(dp));
        b.setPadding(b.getPaddingLeft(), ui.dp(8), b.getPaddingRight(), ui.dp(8));
        return b;
    }

    /**
     * Opens a step of today: the word lesson (the next new words with the words due), the grammar lesson, the reviews
     * (words due first, then today's grammar questions), or the weak words.
     */
    private void openStep(int kind, LearnDay day, List<Course.WordState> due, Grammar.Lesson grammar) {
        if (kind == LearnPath.LESSON) {
            // (no lesson to name: the level's lessons are all done) the grammar lessons, not a word lesson
            if (grammar != null) GrammarViews.open(this, grammar);
            else startActivity(new Intent(this, GrammarActivity.class));
            return;
        }
        if (kind == LearnPath.REVIEW) {
            // the words due only (no new words), the oldest first; done or none: the grammar questions
            List<Course.Exercise> ex = day.reviewWords == 0 ? new ArrayList<>() : course.review(due, day.near(), random, day.reviewWords);
            if (ex.isEmpty()) {
                startActivity(new Intent(this, GrammarReviewActivity.class));
                return;
            }
            run(ex, getString(R.string.review));
            reviewRun = true;
            return;
        }
        if (kind == LearnPath.WEAK) {
            drill(-1);
            return;
        }
        List<Course.Exercise> ex = course.lesson(lang(), day.fresh, due, day.near(), System.currentTimeMillis(), random);
        if (ex.isEmpty()) {
            Toast.makeText(this, R.string.learn_nothing_now, Toast.LENGTH_LONG).show();
            return;
        }
        run(ex, getString(R.string.learn_today));
    }

    /** One step of today: a tick (done) or an empty circle (outlined for the step Continue opens), and its text. */
    private View stepRow(String text, boolean done, boolean next, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(ui.dp(48));
        r.setBackground(ui.ripple(ui.round(ui.accentSoft, 12), 12));
        r.setPadding(0, ui.dp(4), ui.dp(4), ui.dp(4));
        TextView tick = ui.line(13, ui.onAccent, Ui.MEDIUM);
        tick.setGravity(Gravity.CENTER);
        tick.setText(done ? "✓" : "");
        tick.setBackground(done ? ui.roundFull(ui.accent, 12) : ui.outlineFull(ui.surface, next ? ui.accent : ui.line, 12));
        tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(tick, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        TextView t = ui.text(15, done ? ui.sub : ui.text, next ? Ui.MEDIUM : Ui.REGULAR);
        t.setText(text);
        Ui.bidi(t);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(12);
        r.addView(t, tp);
        r.setContentDescription(text.replace('\n', ' ') + ", " + getString(done ? R.string.learn_step_done : R.string.learn_step_todo));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(Ui.once(click));
        return r;
    }

    /** "My class: Starten wir! A1": the plan of the learner's course book ({@link ClassActivity}), or where they were in it. */
    private View classRow() {
        int last = store.classLektion();
        LinearLayout r = row(Icons.Kind.BOOK, getString(R.string.class_entry, ClassBook.BOOK),
                last > 0 ? getString(R.string.class_continue, last) : getString(R.string.class_entry_note));
        r.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ClassActivity.class))));
        return r;
    }

    /** "Not sure of your level? Find my level" (while fewer than three things are done in this language). */
    private View placementCard() {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(ui.ripple(ui.outline(ui.accentSoft, ui.accent, 16), 16));
        c.setPadding(ui.dp(14), ui.dp(12), ui.dp(12), ui.dp(12));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.text(15, ui.text, Ui.MEDIUM);
        t.setText(R.string.gx_find_level_title);
        texts.addView(t, Page.full());
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(R.string.gx_find_level_note);
        n.setLineSpacing(0, 1.2f);
        texts.addView(n, Page.full(ui.dp(2), 0));
        c.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView go = ui.pill(getString(R.string.gx_find_level), true);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.leftMargin = ui.dp(10);
        c.addView(go, gp);
        View.OnClickListener open = Ui.once(v -> Profile.findLevel(this));
        go.setOnClickListener(open);
        c.setOnClickListener(open);
        return c;
    }

    /**
     * A grammar lesson on the path: a book in a circle that shows its state (grey: not started, outlined: the
     * next one, light green with a tick: done, green: mastered, orange with a clock: review due), "Grammar · A1",
     * its title in the explanation language, its state in words and its stars. Opens the lesson (or its review).
     */
    private View grammarRow(Grammar.Lesson l, GrammarProgress p, boolean next, boolean ahead, long now) {
        GrammarProgress.State s = p.get(l.id);
        boolean done = p.done(l.id), due = p.due(l.id, now), mastered = p.mastered(l.id);
        boolean going = s != null && s.inProgress();
        int stars = mastered ? 3 : p.stars(l.id);
        int green = GrammarViews.green(ui), orange = GrammarViews.orange(ui), white = ui.dark ? ui.bg : 0xFFFFFFFF;
        Lang explain = store.explainLang();
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(next ? ui.outline(ui.surface, ui.accent, 18) : ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(14), ui.dp(12), ui.dp(16), ui.dp(12));
        boolean far = ahead && !done && !going;          // still to come: quiet, but readable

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
            d.setStroke(ui.dp(2), next || going ? ui.accent : ui.line);
            iconColor = next || going ? ui.accent : ui.sub;
        }
        FrameLayout node = new FrameLayout(this);
        FrameLayout circle = new FrameLayout(this);
        circle.setBackground(d);
        ImageView book = new ImageView(this);
        book.setImageDrawable(Icons.of(Icons.Kind.BOOK, iconColor));
        if (far) book.setAlpha(0.55f);
        circle.addView(book, new FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER));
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
        TextView kind = ui.line(12, far ? ui.sub : ui.accent, Ui.MEDIUM);
        kind.setText(getString(R.string.learn_grammar_kind, l.level));
        texts.addView(kind);
        TextView title = ui.text(16, far ? ui.sub : ui.text, far ? Ui.REGULAR : Ui.MEDIUM);
        GrammarViews.show(title, l.title(explain), explain);
        title.setLineSpacing(0, 1.2f);
        texts.addView(title, Page.full(ui.dp(2), 0));
        TextView n = ui.lines(2, 13, stateColor, Ui.REGULAR);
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

    /**
     * "18 earlier steps" above the part of the path shown, or "30 more steps in this level" under it: a tap opens the
     * steps {@code from} to {@code to} below that line, and another one closes them. Kept over a turn.
     */
    private void morePath(LinearLayout c, boolean before, int from, int to, java.util.function.IntFunction<View> row) {
        TextView t = ui.text(14, ui.accent, Ui.MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(ui.dp(48));
        t.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        t.setBackground(ui.ripple(null, 12));
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        Runnable draw = () -> {
            boolean open = before ? pathBefore : pathAhead;
            t.setText(open ? getString(before ? R.string.learn_units_done_hide : R.string.learn_units_more_hide)
                    : getString(before ? R.string.learn_units_done : R.string.learn_units_more, to - from));
            if (open && rows.getChildCount() == 0) for (int i = from; i < to; i++) rows.addView(row.apply(i), Page.full(0, ui.dp(8)));
            rows.setVisibility(open ? View.VISIBLE : View.GONE);
        };
        t.setOnClickListener(v -> {
            if (before) pathBefore = !pathBefore;
            else pathAhead = !pathAhead;
            draw.run();
        });
        draw.run();
        c.addView(t, Page.full(0, ui.dp(8)));
        c.addView(rows, Page.full());
    }

    private LinearLayout box(int color) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(color, 20));
        b.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
        return b;
    }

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
        TextView t = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        t.setText(title);
        texts.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(note);
        Ui.bidi(n);
        texts.addView(n);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        r.addView(texts, tp);
        r.setContentDescription(title + ". " + note);
        return r;
    }

    /** A unit of the path: those up to the learner's are open (their words are met), the ones after it wait for theirs. */
    private View unitRow(LearnDay day, int i) {
        List<Course.Entry> u = day.units.get(i);
        int cur = day.cur, done = course.unitDone(lang(), u, w -> nb.isSaved(lang(), w));
        boolean finished = done == u.size(), current = i == cur, open = finished || i <= cur;
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(current ? ui.outline(ui.surface, ui.accent, 18) : ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(14), ui.dp(12), ui.dp(16), ui.dp(12));
        TextView num = ui.line(16, finished || current ? ui.onAccent : ui.sub, Ui.MEDIUM);
        num.setText(finished ? "✓" : String.valueOf(i + 1));
        num.setGravity(Gravity.CENTER);
        num.setBackground(ui.roundFull(finished || current ? ui.accent : ui.line, 20));
        num.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(num, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.lines(2, 16, open ? ui.text : ui.sub, open ? Ui.MEDIUM : Ui.REGULAR);     // (locked: quiet, but readable)
        t.setText(unitTitle(i, u));
        texts.addView(t);
        StringBuilder w = new StringBuilder();
        for (int k = 0; k < Math.min(4, u.size()); k++) w.append(k > 0 ? ", " : "").append(u.get(k).display);
        if (u.size() > 4) w.append(" …");
        TextView n = ui.line(13, ui.sub, Ui.REGULAR);
        n.setText(w);
        texts.addView(n);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        r.addView(texts, tp);
        TextView count = ui.line(13, current ? ui.accent : ui.sub, Ui.MEDIUM);
        count.setText(getString(R.string.learn_unit_count, done, u.size()));
        r.addView(count);
        r.setContentDescription(unitTitle(i, u) + ". " + w + ". "
                + getString(R.string.learn_unit_count, done, u.size()) + (open ? "" : ". " + getString(R.string.learn_unit_locked_short)));
        r.setOnClickListener(v -> {
            if (!open) {
                Toast.makeText(this, getString(R.string.learn_unit_locked, cur + 1), Toast.LENGTH_SHORT).show();
                return;
            }
            // a unit on its own: its new words (as many as today allows) and its words practised
            List<Course.Exercise> ex = new ArrayList<>(course.lesson(lang(), u, new ArrayList<>(), day.near(), System.currentTimeMillis(), random));
            ex.removeIf(e -> !inUnit(e.word, u));
            List<Course.WordState> met = new ArrayList<>();
            Set<String> asked = new HashSet<>();
            for (Course.Exercise e : ex) asked.add(e.word.key());         // (its weak words are in the lesson already)
            for (Course.Entry e : u) {
                Course.WordState s = course.state(lang(), e.word);
                if (s != null && !asked.contains(s.key())) met.add(s);
            }
            ex.addAll(course.review(met, day.near(), random, met.size()));
            if (ex.isEmpty()) {
                Toast.makeText(this, R.string.learn_nothing_now, Toast.LENGTH_LONG).show();
                return;
            }
            run(ex, unitTitle(i, u));
        });
        return r;
    }

    /** "Unit 4 · Family", or "Unit 60" where no theme has most of its words. */
    private String unitTitle(int i, List<Course.Entry> u) {
        String theme = CourseThemes.title(u);
        return theme.isEmpty() ? getString(R.string.learn_unit, i + 1) : getString(R.string.learn_unit_theme, i + 1, theme);
    }

    private static boolean inUnit(Course.WordState s, List<Course.Entry> u) {
        for (Course.Entry e : u) if (Course.WordState.key(s.lang, e.word).equals(s.key())) return true;     // not essen for das Essen
        return false;
    }

    /**
     * Due saved words of this language (the course's and the learner's own), as course words. An own word
     * joins the course only when it is answered in a lesson ({@link Course#candidate}).
     */
    private List<Course.WordState> due(long now) {
        return states(dueCards(now, course.ownAskedOn(lang(), now)));
    }

    /** The cards of {@link #due}: the words to review, and those saved and never reviewed that may come still. */
    private LearnDay.Due dueCards(long now, int asked) {
        return new LearnDay.Due(nb, lang(), now, asked, course, Lexicon.nouns());
    }

    private List<Course.WordState> states(LearnDay.Due due) {
        List<Course.WordState> out = new ArrayList<>();
        Dict d = Lexicon.dict(lang());
        for (Notebook.Card card : due.cards()) out.add(own(card, d));
        return out;
    }

    /** Which questions this phone and this moment allow: heard ones need a voice, spoken ones the speech recognition. */
    private void ways() {
        course.listening = Speech.has(lang());
        course.speaking = System.currentTimeMillis() >= getSharedPreferences(PREFS, MODE_PRIVATE).getLong(QUIET_UNTIL, 0)
                && new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(getPackageManager()) != null;
    }

    /** A saved word as a course word: the course's own state, else one that joins once it is answered. */
    private Course.WordState own(Notebook.Card card, Dict d) {
        return LearnDay.own(nb, course, card, Lexicon.nouns(), d, w -> Lexicon.mainlyVerb(lang(), w));
    }

    /** The words a drill from Practice asks first (after the mistakes): every saved one of this language, due or not. */
    private List<Course.WordState> savedWords() {
        List<Course.WordState> out = new ArrayList<>();
        Dict d = Lexicon.dict(lang());
        for (Notebook.Card card : nb.saved(null)) {
            if (card.lang != lang() || card.back == null || card.back.isEmpty() || ReviewModes.sentence(card.word)) continue;
            out.add(own(card, d));
        }
        return out;
    }

    /**
     * What it is filled up with besides the words met in Learn: the words of the learner's level ({@link #entries}).
     * One not met yet is only borrowed ({@link Course#visitor}): Learn still introduces it in its unit.
     */
    private List<Course.WordState> levelWords(int skill) {
        List<Course.WordState> out = new ArrayList<>();
        for (Course.Entry e : entries()) {
            // only what the drill can ask: nouns for the articles, verbs for the verb forms
            if (skill == Course.ARTICLE && !e.noun || skill == Course.FORM && !e.verb) continue;
            out.add(course.visitor(lang(), e));
        }
        return out;
    }

    /** Starts a drill of one skill (-1: the weak words); false (and a message) when there is nothing to drill. */
    private boolean drill(int skill) {
        ways();
        // from Practice: the saved words, then the level's; the weak words: those met only
        boolean practice = drillOnly != NO_DRILL && skill >= 0;
        List<Course.WordState> extra = practice ? levelWords(skill) : due(System.currentTimeMillis());
        List<Course.Exercise> ex = course.drill(lang(), skill, practice ? savedWords() : null, extra, day != null ? day.near() : entries(), random, LearnDay.WEAK);
        if (ex.isEmpty()) {
            if (drillOnly != NO_DRILL) noDrill(skill);
            else Toast.makeText(this, skill == Course.ARTICLE ? R.string.practice_no_nouns : skill == Course.FORM
                    ? R.string.practice_no_verbs : skill < 0 ? R.string.learn_weak_none : R.string.learn_nothing_now, Toast.LENGTH_LONG).show();
            return false;
        }
        run(ex, skill < 0 ? getString(R.string.learn_weak_spots) : drillTitle(skill));
        weakRun = skill < 0;
        return true;
    }

    /** The name of a drill: the one its tile in Practice has. */
    private String drillTitle(int skill) {
        return getString(skill == Course.ARTICLE ? R.string.practice_article : skill == Course.FORM ? R.string.practice_verbs
                : skill == Course.SPEAKING ? R.string.practice_say : R.string.learn_title_drill);
    }

    /** A drill from Practice with no word to use: why, and the way to words, on the screen (not a closing message). */
    private void noDrill(int skill) {
        page.title.setText(drillTitle(skill));
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView t = ui.text(22, ui.text, Ui.MEDIUM);
        t.setText(R.string.drill_none_title);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        c.addView(t, Page.full(ui.dp(24), ui.dp(8)));
        TextView why = ui.text(15, ui.sub, Ui.REGULAR);
        why.setText(skill == Course.ARTICLE ? R.string.drill_none_nouns : skill == Course.FORM ? R.string.drill_none_verbs
                : R.string.drill_none_words);
        why.setLineSpacing(0, 1.25f);
        c.addView(why, Page.full(0, ui.dp(20)));
        TextView go = ui.pill(getString(R.string.drill_none_open), true);
        go.setOnClickListener(Ui.once(v -> {
            TabBar.open(this, TabBar.TRANSLATE);
            finish();
        }));
        go.setMinHeight(ui.dp(52));
        c.addView(go, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView back = ui.pill(getString(R.string.learn_done), false);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = ui.dp(10);
        c.addView(back, bp);
    }

    private String skillName(int skill) {
        switch (skill) {
            case Course.SPELLING: return getString(R.string.learn_skill_spelling);
            case Course.ARTICLE: return getString(R.string.learn_skill_article);
            case Course.FORM: return getString(R.string.learn_skill_form);
            case Course.SPEAKING: return getString(R.string.learn_skill_speaking);
            default: return getString(R.string.learn_skill_meaning);
        }
    }

    // ------------------------------------------------------------------ a lesson

    private void run(List<Course.Exercise> ex, String title) {
        lesson = new ArrayList<>(ex);
        at = 0;
        right = 0;
        answeredCount = 0;
        noSpeaking = false;
        movedOn.clear();
        newWords.clear();
        troubles.clear();
        lessonTitle = title;
        weakRun = false;
        reviewRun = false;
        extraRun = false;
        page.title.setText(title);
        show();
        chrome();
    }

    private void show() {
        if (at >= lesson.size()) {
            finish(true);
            return;
        }
        // "I can't speak now": the words of this lesson that were to be said are typed
        if (noSpeaking) lesson.set(at, course.silent(lesson.get(at)));
        answered = false;
        chosenNote = null;
        Course.Exercise e = lesson.get(at);
        // the buttons below move on from this very step only: a second tap (queued before the next step was
        // drawn) would skip a step
        final List<Course.Exercise> thisLesson = lesson;
        final int step = at;
        LinearLayout c = page.content;
        c.removeAllViews();
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(lesson.size());
        bar.setProgress(at);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        bar.setContentDescription(getString(R.string.practice_count, at + 1, lesson.size()));
        c.addView(bar, Page.full(ui.dp(2), ui.dp(14)));

        Course.WordState w = e.word;
        LinearLayout card = box(ui.surface);
        TextView ask = ui.text(14, ui.sub, Ui.REGULAR);
        card.addView(ask);
        View first = ask;                                   // where a screen reader starts
        TextView prompt = ui.text(30, ui.text, Ui.MEDIUM);
        Ui.bidi(prompt);
        TextView hint = ui.text(15, ui.sub, Ui.REGULAR);
        hint.setLineSpacing(0, 1.25f);
        Ui.bidi(hint);
        field = null;
        promptView = prompt;
        // only heard: with no voice (gone since the lesson was made) the word is shown as a meaning question
        boolean heard = e.kind == Course.LISTEN && Speech.has(w.lang);
        Lang explain = store.explainLang();
        Lang meant = Lang.translation(explain, w.lang);
        boolean quiet = Feel.screenReader(this);            // the voice would talk over it; the Listen button has the word
        switch (e.kind) {
            case Course.INTRO:
                ask.setText(R.string.learn_new_word);
                prompt.setText(display(w));
                hint.setText(introText(w));
                if (!quiet) say(w.display, w.lang);
                break;
            case Course.LISTEN:
            case Course.CHOOSE_MEANING:
                ask.setText(heard ? R.string.learn_ask_listen : R.string.learn_ask_meaning);
                if (heard) {
                    prompt.setText("?");
                    prompt.setContentDescription(getString(R.string.learn_listen_hidden));
                } else prompt.setText(display(w));
                if (!quiet) say(w.display, w.lang);
                break;
            case Course.GAP_CHOOSE:
            case Course.GAP_WRITE: {
                boolean two = VerbGap.twoPart(e.form);
                ask.setText(e.kind == Course.GAP_CHOOSE ? getString(two ? R.string.learn_ask_gap_choose_two : R.string.learn_ask_gap_choose)
                        : getString(two ? R.string.learn_ask_gap_write_two : R.string.learn_ask_gap_write, w.lang.label));
                String gapped = Course.gapped(e.line == null ? "" : e.line.text, e.form);
                prompt.setText(Ui.in(w.lang, gapped));
                prompt.setTextLocale(w.lang == Lang.DE ? Locale.GERMAN : Locale.ENGLISH);
                prompt.setContentDescription(ScreenReader.with(this, R.string.learn_gap_desc, gapped.replace("___", "…"), w.lang));
                ui.textSize(prompt, 22);
                String m = e.line == null ? "" : e.line.meaning(meant);
                if (m.isEmpty() && e.line != null) m = e.line.other.isEmpty() ? e.line.fa : e.line.other;
                // a verb: which one, its form is asked
                hint.setText(e.kind == Course.GAP_WRITE && w.verb ? m + "\n(" + w.word + ")" : m);
                break;
            }
            case Course.CHOOSE_WORD:
                ask.setText(getString(R.string.learn_ask_word, w.lang.label));
                prompt.setText(ScreenReader.own(Course.meaning(w), meant));
                break;
            case Course.WRITE:
                ask.setText(getString(R.string.practice_write_task, w.lang.label));
                prompt.setText(ScreenReader.own(Course.meaning(w), meant));
                if (w.noun && w.lang == Lang.DE) hint.setText(R.string.learn_with_article);
                break;
            case Course.ARTICLE_Q:
                ask.setText(R.string.practice_article_task);
                prompt.setText(Ui.in(w.lang, w.word));
                hint.setText(ScreenReader.own(Course.meaning(w), meant));
                break;
            case Course.FORM_Q:
                ask.setText(R.string.practice_verb_task);
                prompt.setText(Ui.in(w.lang, e.person + " ___"));
                hint.setText(w.word + " · " + e.tense);
                break;
            case Course.SAY_MEANING:
                ask.setText(getString(R.string.rv_say_hint, w.lang.label));
                prompt.setText(ScreenReader.own(Course.meaning(w), meant));
                if (w.noun && w.lang == Lang.DE) hint.setText(R.string.learn_with_article);
                break;
            default:
                ask.setText(R.string.practice_say_task);
                prompt.setText(Ui.in(w.lang, w.display));
                hint.setText(ScreenReader.own(Course.meaning(w), meant));
        }
        if (e.again) ask.setText(getString(R.string.learn_again_prefix, ask.getText()));
        if (prompt.getText().length() > 22) ui.textSize(prompt, 22);
        card.addView(prompt, Page.full(ui.dp(6), 0));
        if (hint.getText().length() > 0) card.addView(hint, Page.full(ui.dp(6), 0));
        // the new word in a sentence, and for a noun the rule of its gender: filled in when found
        if (e.kind == Course.INTRO) {
            LinearLayout extra = new LinearLayout(this);
            extra.setOrientation(LinearLayout.VERTICAL);
            card.addView(extra, Page.full(ui.dp(8), 0));
            // a box each: the tip clears its own box when filled, never the example's
            LinearLayout exampleBox = new LinearLayout(this), genderBox = new LinearLayout(this);
            exampleBox.setOrientation(LinearLayout.VERTICAL);
            genderBox.setOrientation(LinearLayout.VERTICAL);
            extra.addView(exampleBox, Page.full());
            extra.addView(genderBox, Page.full());
            exampleFor(w, exampleBox, thisLesson, step);
            if (w.noun && w.lang == Lang.DE) genderTip(w, genderBox, thisLesson, step);
        }
        if (e.kind == Course.INTRO || e.kind == Course.CHOOSE_MEANING || e.kind == Course.SAY || e.kind == Course.ARTICLE_Q
                || e.kind == Course.LISTEN) {
            LinearLayout listen = ui.actionPill(Icons.Kind.SPEAK, getString(heard ? R.string.learn_listen_again : R.string.listen));
            // tapped: said, or a message when there is no voice for the language
            listen.setOnClickListener(v -> Speech.speak(this, e.kind == Course.ARTICLE_Q ? w.word : w.display, w.lang));
            card.addView(listen, Page.full(ui.dp(12), 0));
            if (heard) first = listen;
        }
        c.addView(card, Page.full());
        ScreenReader.focus(first);

        switch (e.kind) {
            case Course.INTRO: {
                TextView ok = ui.pill(getString(R.string.learn_got_it), true);
                ok.setOnClickListener(v -> {
                    if (lesson != thisLesson || at != step) return;
                    // a Lektion's word: not one of the path's new words of today (its daily number stays as it was)
                    course.met(w, System.currentTimeMillis(), classLektion == 0);
                    newWords.add(w);
                    // it joins the saved words (folder of the level), so Review and the widget bring it back; a word
                    // saved already keeps its folder and the translation the learner may have edited (an unsaved one takes the
                    // course's, with the line it teaches)
                    if (classLektion > 0) saveClassWord(w);
                    else {
                        Notebook.Card had = nb.taught(w.lang, w.word, w.back);
                        if (had == null || !had.saved)
                            nb.save(w.lang, w.word, w.back,
                                    getString(R.string.learn_folder, w.lang.label, level()), System.currentTimeMillis());
                    }
                    at++;
                    show();
                });
                c.addView(tall(ok, 50), Page.full(ui.dp(16), 0));
                return;
            }
            case Course.CHOOSE_MEANING:
            case Course.LISTEN:
            case Course.CHOOSE_WORD:
            case Course.GAP_CHOOSE:
            case Course.ARTICLE_Q: {
                String rightOne = e.kind == Course.CHOOSE_MEANING || e.kind == Course.LISTEN ? Course.meaning(w)
                        : e.kind == Course.CHOOSE_WORD ? w.display : e.kind == Course.GAP_CHOOSE ? e.form : w.display.split(" ")[0];
                LinearLayout grid = new LinearLayout(this);
                grid.setOrientation(LinearLayout.VERTICAL);
                List<TextView> buttons = new ArrayList<>();
                for (String choice : e.choices) {
                    TextView b = ui.pill(ScreenReader.own(choice, e.kind == Course.CHOOSE_MEANING || e.kind == Course.LISTEN ? meant : w.lang), false);
                    ui.textSize(b, 17);
                    Ui.bidi(b);
                    if (e.kind == Course.ARTICLE_Q) {
                        // der, die, das in their own colours, as everywhere in the app
                        int color = MainActivity.articleColor(choice, ui.dark);
                        b.setTextColor(color);
                        b.setBackground(ui.ripple(ui.outline(ui.surface, color, 20), 20));
                    }
                    b.setOnClickListener(v -> {
                        if (answered) return;
                        boolean ok = choice.equals(rightOne);
                        // white on darker green and red (at least 4.5:1); the feedback line says it in words too
                        for (TextView x : buttons) {
                            if (x.getText().toString().equals(rightOne)) x.setBackground(ui.round(GREEN_FILL, 20));
                            else if (x == b) x.setBackground(ui.round(RED_FILL, 20));
                            x.setTextColor(x.getText().toString().equals(rightOne) || x == b ? 0xFFFFFFFF : ui.sub);
                        }
                        // what the choice made means, to see the difference
                        if (!ok) {
                            String other = Course.meaningOfChoice(e.kind, choice, choicesFrom());
                            if (other != null) chosenNote = getString(e.kind == Course.CHOOSE_MEANING || e.kind == Course.LISTEN
                                    ? R.string.learn_chose_meaning : R.string.learn_chose_word, choice, other);
                        }
                        answer(ok ? WordQuiz.RIGHT : WordQuiz.WRONG, choice, rightOne);
                    });
                    buttons.add(b);
                    grid.addView(tall(b, 54), Page.full(0, ui.dp(10)));
                }
                c.addView(grid, Page.full(ui.dp(16), 0));
                break;
            }
            case Course.WRITE:
            case Course.GAP_WRITE:
            case Course.FORM_Q: {
                field = new EditText(this);
                field.setHint(e.kind == Course.GAP_WRITE && VerbGap.twoPart(e.form) ? getString(R.string.learn_type_two_parts)
                        : e.kind != Course.FORM_Q ? getString(R.string.practice_type_word, w.lang.label) : getString(R.string.practice_type_form));
                field.setHintTextColor(ui.sub);
                field.setTextColor(ui.text);
                ui.textSize(field, 19);
                field.setSingleLine(true);
                field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                field.setImeOptions(EditorInfo.IME_ACTION_DONE);
                field.setBackground(ui.outline(ui.bg, ui.fieldLine, 14));
                field.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
                field.setMinHeight(ui.dp(48));
                field.setContentDescription(getString(R.string.practice_answer));
                field.setOnEditorActionListener((v, id, ev) -> {
                    checkTyped(e);
                    return true;
                });
                c.addView(field, Page.full(ui.dp(16), 0));
                TextView check = ui.pill(getString(R.string.check), true);
                check.setOnClickListener(v -> checkTyped(e));
                c.addView(tall(check, 50), Page.full(ui.dp(10), 0));
                if (quiet) break;                       // the question is read first
                field.requestFocus();
                field.postDelayed(() -> {
                    InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (im != null && field != null) im.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
                }, 250);
                break;
            }
            default: {
                LinearLayout mic = ui.actionPill(Icons.Kind.MIC, getString(R.string.practice_say_now));
                mic.setOnClickListener(v -> listen(e));
                c.addView(mic, Page.full(ui.dp(16), 0));
                TextView cant = ui.pill(getString(R.string.learn_cant_speak), false);
                cant.setOnClickListener(v -> {
                    if (lesson != thisLesson || at != step || answered) return;
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().putLong(QUIET_UNTIL, System.currentTimeMillis() + QUIET_MS).apply();
                    course.speaking = false;
                    noSpeaking = true;
                    if (drillOnly == Course.SPEAKING) {
                        // the drill is about speaking: it ends here, with what was said so far
                        if (answeredCount > 0) finish(false);
                        else {
                            lesson = null;
                            finish();
                        }
                        return;
                    }
                    Toast.makeText(this, R.string.learn_quiet, Toast.LENGTH_LONG).show();
                    show();                          // the same word, typed
                });
                c.addView(tall(cant, 48), Page.full(ui.dp(10), 0));
                if (e.kind == Course.SAY_MEANING) {
                    TextView skip = ui.text(14, ui.accent, Ui.MEDIUM);
                    skip.setText(R.string.rm_dont_know);
                    skip.setGravity(Gravity.CENTER);
                    skip.setMinHeight(ui.dp(48));
                    skip.setOnClickListener(v -> {
                        if (lesson == thisLesson && at == step) answer(WordQuiz.WRONG, "", w.display);
                    });
                    c.addView(skip, Page.full(ui.dp(4), 0));
                }
            }
        }
        feedback = ui.text(16, ui.text, Ui.MEDIUM);
        feedback.setLineSpacing(0, 1.25f);
        Ui.bidi(feedback);
        feedbackBox = ui.withSpeaker(feedback, spoken(e), w.lang);
        feedbackBox.setVisibility(View.GONE);
        c.addView(feedbackBox, Page.full(ui.dp(14), 0));
        diffLine = ui.text(19, ui.text, Ui.MEDIUM);
        diffLine.setVisibility(View.GONE);
        c.addView(diffLine, Page.full(ui.dp(6), 0));
        tipBox = new LinearLayout(this);
        tipBox.setOrientation(LinearLayout.VERTICAL);
        tipBox.setVisibility(View.GONE);
        c.addView(tipBox, Page.full(ui.dp(8), 0));
        go = ui.pill(getString(R.string.learn_continue), true);
        go.setVisibility(View.GONE);
        go.setOnClickListener(v -> {
            if (lesson != thisLesson || at != step) return;
            at++;
            show();
        });
        c.addView(tall(go, 50), Page.full(ui.dp(12), ui.dp(20)));
    }

    // ------------------------------------------------------------------ examples, gender tips, the difference

    /** What the speaker of a step says: the sentence of a gap, the person and form of a verb form, else the word. */
    private static String spoken(Course.Exercise e) {
        if ((e.kind == Course.GAP_CHOOSE || e.kind == Course.GAP_WRITE) && e.line != null) return e.line.text;
        return e.kind == Course.FORM_Q ? e.person + " " + e.form : e.word.display;
    }

    /** The word as shown: a German noun with its article in its colour (der blue, die red, das green). */
    private CharSequence display(Course.WordState w) {
        if (!w.noun || w.lang != Lang.DE) return w.display;
        int sp = w.display.indexOf(' ');
        if (sp <= 0) return w.display;
        String article = w.display.substring(0, sp);
        if (!Course.ARTICLES.contains(article)) return w.display;
        android.text.SpannableString t = new android.text.SpannableString(w.display);
        t.setSpan(new android.text.style.ForegroundColorSpan(GenderTip.color(article, ui.dark)), 0, sp, 0);
        return t;
    }

    /** The forms a word is looked for with in sentences: the word, a noun's plural, a verb's forms. Any thread. */
    private static List<String> formsOf(Course.WordState w) {
        String plural = null;
        if (w.noun && w.lang == Lang.DE && Lexicon.nouns() != null) {
            Nouns.Info n = Lexicon.nouns().exact(w.word);
            if (n != null) plural = n.plural();
        }
        String en = w.lang == Lang.EN && !w.verb && !w.word.contains(" ") ? WordOfDay.englishPlural(w.word) : null;
        List<String> verb = w.verb ? WordOfDay.verbForms(Conjugation.of(w.lang, w.word.toLowerCase(Locale.ROOT))) : null;
        return SentenceFinder.forms(w.word, plural, en, verb);
    }

    /** Whether the step {@code step} of {@code thisLesson} is still the one on the screen. */
    private boolean still(List<Course.Exercise> thisLesson, int step) {
        return !isFinishing() && !isDestroyed() && lesson == thisLesson && at == step;
    }

    /**
     * The new word in a sentence of the app's own (phrases, conversations, stories), the word in bold, its
     * translation below and a speaker for the sentence: put into {@code box} once found (at once when found
     * before), only while this card is still shown.
     */
    private void exampleFor(Course.WordState w, LinearLayout box, List<Course.Exercise> thisLesson, int step) {
        String level = level();
        Lang explain = store.explainLang();
        DayExample.find(this, SentenceFinder.key(w.lang, level, w.word), w.lang, level, () -> formsOf(w), f -> {
            if (!still(thisLesson, step) || f.line == null || box.getParent() == null) return;
            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            String meaning = DayExample.fill(ui, inner, f.line, f.forms, w.lang, explain, false);
            LinearLayout holder = new LinearLayout(this);
            holder.setOrientation(LinearLayout.VERTICAL);
            holder.setBackground(ui.round(ui.bg, 14));
            holder.setPadding(ui.dp(12), ui.dp(8), ui.dp(4), ui.dp(8));
            TextView label = ui.line(12, ui.accent, Ui.MEDIUM);
            label.setText(R.string.learn_example);
            holder.addView(label);
            View row = ui.withSpeaker(inner, f.line.text, w.lang);
            inner.setContentDescription(f.line.text + (meaning.isEmpty() ? "" : ". " + meaning));
            holder.addView(row, Page.full(ui.dp(2), 0));
            box.addView(holder, 0, Page.full(ui.dp(4), 0));
        });
    }

    /** Gender tips found (or none: ""), per noun, for the app run. */
    private static final Map<String, String> TIPS = java.util.Collections.synchronizedMap(new HashMap<>());

    /**
     * The gender of a German noun: its article in colour and, when one fits, the rule behind it (from the
     * ending, or the last part of a compound), in the explanation language. Worked out in the background (a
     * compound is split with the word lists), put into {@code box} while the step is still shown.
     */
    private void genderTip(Course.WordState w, LinearLayout box, List<Course.Exercise> thisLesson, int step) {
        int sp = w.display.indexOf(' ');
        String article = sp > 0 ? w.display.substring(0, sp) : "";
        if (!Course.ARTICLES.contains(article)) return;
        Lang explain = store.explainLang() == Lang.FA ? Lang.FA : Lang.EN;
        String key = explain.code + "|" + w.display;
        boolean wrongAnswer = box == tipBox;
        String kept = TIPS.get(key);
        if (kept != null) {
            showTip(w, box, kept, explain, wrongAnswer);
            return;
        }
        Net.run(() -> {
            Nouns nouns = Lexicon.nouns();
            Words words = Lexicon.words(Lang.DE);
            Dict dict = Lexicon.dict(Lang.DE);
            String last = null;
            try {
                Resolver r = Lexicon.resolver();
                Compounds.Split split = r == null || r.compounds == null ? null : r.compounds.split(w.word, true);
                // only a real compound (not Pro + Gramm, Foto + Graf, a typo corrected) whose last part has the
                // noun's gender: the same check as Review's
                last = GenderTip.compoundHead(w.word, article.equals("der") ? "m" : article.equals("die") ? "f" : "n",
                        split, nouns, words, dict);
            } catch (RuntimeException | OutOfMemoryError | StackOverflowError x) {
                last = null;                                 // no compound rule then
            }
            String tip = GenderTip.tip(w.word, article, explain, GenderTip.infinitive(dict, words), GenderTip.masculine(nouns),
                    last, article);
            return tip == null ? "" : tip;
        }, (tip, err) -> {
            if (tip == null) return;
            TIPS.put(key, tip);
            if (still(thisLesson, step)) showTip(w, box, tip, explain, wrongAnswer);
        });
    }

    /** Fills a gender tip box: after a wrong article the noun with its article in colour; the rule below. */
    private void showTip(Course.WordState w, LinearLayout box, String tip, Lang explain, boolean wrongAnswer) {
        if (!wrongAnswer && tip.isEmpty()) return;          // the new word's card: only a rule is worth a line
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setBackground(ui.round(wrongAnswer ? ui.surface : ui.bg, 14));
        holder.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        TextView label = ui.line(12, ui.accent, Ui.MEDIUM);
        label.setText(R.string.learn_gender_tip);
        holder.addView(label);
        StringBuilder said = new StringBuilder(w.display);
        if (wrongAnswer) {
            TextView noun = ui.text(20, ui.text, Ui.MEDIUM);
            noun.setText(display(w));
            holder.addView(noun, Page.full(ui.dp(2), 0));
        }
        if (!tip.isEmpty()) {
            TextView rule = ui.text(14, ui.text, Ui.REGULAR);
            rule.setText(explain == Lang.FA ? Grammar.isolateLatin(tip) : tip);
            rule.setLineSpacing(0, 1.25f);
            GrammarViews.direction(rule, explain);
            holder.addView(rule, Page.full(ui.dp(2), 0));
            said.append(". ").append(tip);
        }
        holder.setContentDescription(getString(R.string.learn_gender_tip) + ": " + said);
        holder.setFocusable(true);
        for (int i = 0; i < holder.getChildCount(); i++) holder.getChildAt(i).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.removeAllViews();
        box.addView(holder, Page.full());
        box.setVisibility(View.VISIBLE);
    }

    /** "Your answer: Hasu" with the letters typed wrong struck through in red and those left out added in green. */
    private void showDiff(String typed, String right, Lang l) {
        if (diffLine == null) return;
        List<SpellDiff.Part> parts = SpellDiff.parts(typed, right, l == Lang.DE);
        if (!SpellDiff.differs(parts)) return;
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(getString(R.string.learn_diff_label) + " ");
        b.setSpan(new android.text.style.ForegroundColorSpan(ui.sub), 0, b.length(), 0);
        b.setSpan(new android.text.style.RelativeSizeSpan(0.75f), 0, b.length(), 0);
        for (SpellDiff.Part p : parts) {
            int st = b.length();
            b.append(p.text);
            if (p.kind == SpellDiff.WRONG) {
                b.setSpan(new android.text.style.ForegroundColorSpan(ui.danger), st, b.length(), 0);
                b.setSpan(new android.text.style.StrikethroughSpan(), st, b.length(), 0);
            } else if (p.kind == SpellDiff.MISSING) {
                b.setSpan(new android.text.style.ForegroundColorSpan(green()), st, b.length(), 0);
                b.setSpan(new android.text.style.UnderlineSpan(), st, b.length(), 0);
                b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, b.length(), 0);
            }
        }
        diffLine.setText(b);
        diffLine.setContentDescription(getString(R.string.learn_diff_desc, typed.trim(), right));
        diffLine.setVisibility(View.VISIBLE);
    }

    /** Words whose sentence questions are being looked for in the background (once each, for the app run). */
    private static final Set<String> PREFETCHING = java.util.Collections.synchronizedSet(new HashSet<>());

    /**
     * Looks in the background for example sentences of the words that may get a sentence question in the next
     * lesson (the words {@code due}, then the others met, at most 40), so that the lesson, made on the spot, can use them.
     */
    private void prefetchExamples(List<Course.WordState> due) {
        Lang l = lang();
        String level = level();
        List<Course.WordState> todo = new ArrayList<>();
        List<Course.WordState> next = new ArrayList<>(due);
        next.addAll(course.words.values());
        int seen = 0;
        for (Course.WordState s : next) {
            // (no more words than the store of examples holds: with more, those looked for would push out the others, and
            // all would be looked for again and again)
            if (todo.size() >= 40 || seen >= SentenceFinder.CACHE / 2) break;
            if (s.lang != l || s.stage < 1) continue;
            seen++;
            String k = SentenceFinder.key(l, level, s.word);
            // a German verb also needs its sentence in two parts (bin … gegangen, stehe … auf)
            boolean missing = SentenceFinder.cached(k) == null || l == Lang.DE && s.verb && VerbGap.cached(k) == null;
            if (missing && PREFETCHING.add(k)) todo.add(s);
        }
        if (todo.isEmpty()) return;
        Content.load(this, () -> Net.run(() -> {
            for (Course.WordState s : todo) {
                String k = SentenceFinder.key(l, level, s.word);
                try {
                    if (SentenceFinder.cached(k) == null) {
                        List<String> f = formsOf(s);
                        SentenceFinder.keep(k, f.isEmpty() ? new SentenceFinder.Found(null, f) : DayExample.search(l, level, f, false));
                    }
                    if (l == Lang.DE && s.verb && VerbGap.cached(k) == null) {
                        Conjugation c = Conjugation.of(l, s.word.toLowerCase(Locale.ROOT));
                        VerbGap.keep(k, c == null ? null : VerbGap.example(c, SentenceFinder.cachedSources(Content.phrases(),
                                Content.dialogues(), Content.stories(l), l, level)));
                    }
                } catch (RuntimeException | OutOfMemoryError | StackOverflowError x) {
                    // left: looked for again another time
                } finally {
                    PREFETCHING.remove(k);
                }
            }
            return Boolean.TRUE;
        }, (r, err) -> { }));
    }

    // ------------------------------------------------------------------ a text to read with today's words

    /** The text found for "lang|level|day|words" ({@link #readKey}): {kind "d"/"s", dialogue id or story key, title, words in it}; NONE when none. */
    private static String readFor = "", readLoading = "";
    private static Object[] readFound;
    private static Runnable readThen;
    private static final Object[] NONE = new Object[0];

    /** The story or conversation read to its end today ({@link Store#lastText}), or null. */
    private static String readToday(Store store, long now) {
        String t = store.lastText(store.learning()), day = Progress.day(now) + "|";
        return t.startsWith(day) ? t.substring(day.length()) : null;
    }

    /** A story or conversation by its key: {kind, id, title}; null while they are not read from the app's files, or when it is gone. */
    private Object[] readText(String id) {
        Lang explain = store.explainLang();
        for (Dialogues.Dialogue d : Content.dialogues()) if (d.id.equals(id)) return text(d, explain);
        for (Stories.Story s : Content.stories(lang())) if (s.key().equals(id)) return text(s, explain);
        return null;
    }

    private String readTitle(String id) {
        Object[] t = readText(id);
        return t == null ? getString(R.string.stories) : getString(R.string.learn_step_read_done, (String) t[2]);
    }

    private static Object[] text(Dialogues.Dialogue d, Lang explain) {
        return new Object[]{"d", d.id, explain == Lang.FA && !d.nameFa.isEmpty() ? d.nameFa : d.name};
    }

    private static Object[] text(Stories.Story s, Lang explain) {
        return new Object[]{"s", s.key(), s.title(explain).isEmpty() ? s.title : s.title(explain)};
    }

    /** Today's new words of {@code l} (met today), in the order met. */
    private static List<Course.WordState> metToday(Course course, Lang l, long now) {
        List<Course.WordState> out = new ArrayList<>();
        long d = Progress.day(now);
        for (Course.WordState s : course.words.values())
            if (s.lang == l && s.introduced > 0 && Progress.day(s.introduced) == d) out.add(s);
        return out;
    }

    /**
     * The story or conversation with the most of today's new words, when known ({kind, id, title, count}), else
     * null; the first time for today's words it is looked for in the background; {@code found} is run when there is one.
     */
    static Object[] readPick(Context c, long now, Runnable found) {
        Store store = new Store(c);
        Lang l = store.learning();
        List<Course.WordState> words = metToday(Store.course(c), l, now);
        if (words.isEmpty()) return null;
        if (l != Lang.DE && l != Lang.EN) return null;
        String level = Profile.level(c, l);
        StringBuilder kb = new StringBuilder(l.code).append('|').append(level).append('|').append(Progress.day(now));
        for (Course.WordState s : words) kb.append('|').append(s.word);
        String key = kb.toString();
        if (key.equals(readFor)) return readFound == NONE ? null : readFound;
        readThen = found;                                     // (the screen that asked last)
        if (key.equals(readLoading)) return null;
        readLoading = key;
        Lang explain = store.explainLang();
        // read before today: the other texts come first (today's keeps its place, or another one would stand here ticked)
        StoryProgress sp = store.storyProgress();
        java.util.Set<String> gone = store.storiesRead();
        DialogueBest best = store.dialogueBest();
        String today = readToday(store, now);
        Content.load(c, () -> Net.run(() -> {
            List<List<String>> forms = new ArrayList<>();
            for (Course.WordState s : words) forms.add(formsOf(s));
            List<String> texts = new ArrayList<>();
            List<Object[]> what = new ArrayList<>();
            List<Boolean> before = new ArrayList<>();
            List<Integer> easier = new ArrayList<>();
            int top = Dialogues.LEVELS.indexOf(level);
            for (Dialogues.Dialogue d : Content.dialogues()) {
                if (top >= 0 && Dialogues.LEVELS.indexOf(d.level) > top) continue;
                StringBuilder t = new StringBuilder();
                for (Dialogues.Turn turn : d.turns) t.append(turn.in(l)).append(' ');
                texts.add(t.toString());
                what.add(text(d, explain));
                easier.add(LearnPath.below(d.level, level));
                before.add(!d.id.equals(today) && (gone.contains(Dialogues.readKey(l, d.id))
                        || best.get(d.id, Dialogues.A, l) >= 0 || best.get(d.id, Dialogues.B, l) >= 0));
            }
            for (Stories.Story st : Stories.upTo(Content.stories(l), level)) {
                texts.add(st.text());
                what.add(text(st, explain));
                easier.add(LearnPath.below(st.level, level));
                before.add(!st.key().equals(today) && sp.read(l, st, gone));
            }
            boolean[] read = new boolean[before.size()];
            int[] below = new int[read.length];
            for (int i = 0; i < read.length; i++) {
                read[i] = before.get(i);
                below[i] = easier.get(i);
            }
            int at = LearnPath.bestText(texts, forms, read, below);
            if (at < 0) return NONE;
            int n = 0;
            for (List<String> f : forms) if (!f.isEmpty() && WordOfDay.place(texts.get(at), f) != null) n++;
            Object[] w = what.get(at);
            return new Object[]{w[0], w[1], w[2], n};
        }, (r, err) -> {
            if (key.equals(readLoading)) readLoading = "";
            Runnable then = readThen;
            readThen = null;
            if (r == null) return;                            // failed: looked for again next time
            readFor = key;
            readFound = r;
            if (r != NONE && then != null) then.run();
        }));
        return null;
    }

    /**
     * Opens the text with today's words: the conversation or the story itself. The step is ticked once its end is
     * reached, or a role of it played ({@link Store#setLastText}).
     */
    private void openRead(Object[] read) {
        if (read != null && "d".equals(read[0]))
            startActivity(new Intent(this, DialogueActivity.class).putExtra(DialogueActivity.EXTRA_ID, (String) read[1])
                    .putExtra(DialogueActivity.EXTRA_LANG, lang().code));
        else if (read != null && "s".equals(read[0]))
            startActivity(new Intent(this, StoriesActivity.class).putExtra(StoriesActivity.EXTRA_STORY, (String) read[1]));
        else startActivity(new Intent(this, StoriesActivity.class));
    }

    private int green() {
        return ui.dark ? 0xFF22A05A : 0xFF15803D;
    }

    /** Behind white text (a choice answered): darker than {@link #green()} and {@code ui.danger}, 5:1 and 6.5:1. */
    private static final int GREEN_FILL = 0xFF15803D, RED_FILL = 0xFFB91C1C;

    /** For a new word: its translations, the plural of a noun, the main forms of a verb. */
    private String introText(Course.WordState w) {
        StringBuilder b = new StringBuilder(w.back);
        if (w.noun && Lexicon.nouns() != null) {
            Nouns.Info n = Lexicon.nouns().exact(w.word);
            if (n != null && !n.plural().isEmpty()) b.append('\n').append(getString(R.string.learn_plural, n.pluralsShown()));
        }
        if (w.verb) {
            Conjugation c = Conjugation.of(w.lang, w.word.toLowerCase(Locale.ROOT));
            if (c != null) {
                List<String> forms = new ArrayList<>();
                for (Conjugation.Tense t : c.tenses)
                    if (Course.tenseOf(w.lang, level(), w.word.toLowerCase(Locale.ROOT), t.name))
                        forms.add(t.persons[0] + " " + t.form(0));
                if (!forms.isEmpty()) b.append('\n').append(String.join(" · ", forms));
            }
        }
        return b.toString();
    }

    private void checkTyped(Course.Exercise e) {
        if (answered || field == null) return;
        String typed = field.getText().toString();
        if (Text.clean(typed).isEmpty()) {
            field.requestFocus();
            return;
        }
        Course.WordState w = e.word;
        List<String> ok = new ArrayList<>();
        String rightOne;
        if (e.kind == Course.FORM_Q) {
            for (String f : e.form.split(" / ")) ok.add(f.trim());
            rightOne = e.form;
        } else if (e.kind == Course.GAP_WRITE) {
            ok.add(e.form);
            rightOne = e.form;
        } else {
            ok.addAll(Course.accepted(w, Lexicon.nouns()));
            rightOne = w.display;
        }
        if (e.kind == Course.GAP_WRITE && VerbGap.twoPart(e.form)) {
            // a verb in two parts (bin … gegangen): both typed, in their order
            int v = VerbGap.check(w.lang, w.word.toLowerCase(java.util.Locale.ROOT), e.form, typed);
            field.setEnabled(false);
            answer(v, VerbGap.spaced(typed), rightOne);
            return;
        }
        WordQuiz.Question q = new WordQuiz.Question(WordQuiz.WRITE, w.lang, "", "", rightOne, ok, new ArrayList<>(), w.word);
        int v = WordQuiz.check(q, typed);
        // a verb form: one letter off is another form ("macht" for "machst"), not a typing slip
        if (v == WordQuiz.ALMOST && (e.kind == Course.FORM_Q || e.kind == Course.GAP_WRITE && w.verb) && WordQuiz.isForm(w.lang, w.word.toLowerCase(java.util.Locale.ROOT), WordQuiz.norm(w.lang, typed))) v = WordQuiz.WRONG;
        // a noun without its article, or with another one: the word is right, its article is what is to be learned
        int skill = Course.skill(e.kind);
        if (v == WordQuiz.WRONG && e.kind == Course.WRITE && w.noun && w.lang == Lang.DE) {
            String t = Text.clean(typed), noun = t.replaceFirst("(?i)^(der|die|das|den|dem|des|eine?|einen|einem|einer|eines) ", "");
            WordQuiz.Question bare = new WordQuiz.Question(WordQuiz.WRITE, w.lang, "", "", w.word,
                    java.util.Collections.singletonList(w.word), new ArrayList<>(), w.word);
            if (WordQuiz.check(bare, noun) != WordQuiz.WRONG) {
                skill = Course.ARTICLE;
                if (noun.equals(t)) v = WordQuiz.ALMOST;
            }
        }
        // another word with this meaning: right too, but the one learned here is asked for (nothing is counted)
        if (v == WordQuiz.WRONG && e.kind == Course.WRITE && skill != Course.ARTICLE && also(w, typed)) {
            field.setText("");
            return;
        }
        field.setEnabled(false);
        answer(v, typed, rightOne, skill);
    }

    /** "Wagen" for Auto: says that it is right too and how the word wanted begins; false when it does not mean the same. */
    private boolean also(Course.WordState w, String given) {
        if (!Course.alsoRight(w, given, choicesFrom(), Lexicon.dict(w.lang), Lexicon.nouns())) return false;
        feedback.setText(getString(R.string.learn_also_right, Text.clean(given), w.word.substring(0, w.word.offsetByCodePoints(0, 1))));
        feedback.setTextColor(ui.almost());
        feedbackBox.setVisibility(View.VISIBLE);
        speakerShown(false);
        Feel.say(feedback, feedback.getText());
        return true;
    }

    /** The speaker beside the feedback says the answer: it is there only once the word is answered. */
    private void speakerShown(boolean on) {
        if (feedbackBox == feedback || !(feedbackBox instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) feedbackBox;
        for (int i = 0; i < g.getChildCount(); i++)
            if (g.getChildAt(i) != feedback) g.getChildAt(i).setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void answer(int verdict, String given, String rightOne) {
        answer(verdict, given, rightOne, Course.skill(lesson.get(at).kind));
    }

    /**
     * Shows how it went, counts it (stage, mistakes, review, progress) and offers Continue. {@code skill}: what was
     * asked, or what was wrong (the article of a word typed).
     */
    private void answer(int verdict, String given, String rightOne, int skill) {
        if (answered) return;
        answered = true;
        Course.Exercise e = lesson.get(at);
        // an own saved word joins the course now that it is practised (not when the plan was drawn); a word a drill
        // borrowed from the level does not (its mistake is kept for "My mistakes": Course.keep)
        if (e.word.introduced == 0 && !e.word.visitor && course.state(e.word.lang, e.word.word) == null) {
            Course.WordState kept = course.adopt(e.word);
            if (kept != e.word) e = new Course.Exercise(e.kind, kept, e.choices, e.person, e.tense, e.form, e.again, e.line);
        }
        Course.WordState w = e.word;
        long now = System.currentTimeMillis();
        boolean ok = verdict != WordQuiz.WRONG;
        answeredCount++;
        if (ok) right++;
        // the article, a verb form and reading aloud do not show that the word is known: its review waits for a question that does
        boolean recalled = Course.recalls(e.kind), article = skill == Course.ARTICLE && e.kind != Course.ARTICLE_Q;
        boolean book = w.book;
        course.answer(e, verdict, recalled && movedOn.add(w.key()), now, skill);
        w.book = book && classLektion > 0;       // its mistakes stay with the book's drills
        if (Course.spoken(e.kind) && ok) nb.spoke(now);
        // counted once: as the saved word's review when it is due, else as practice (a wrong article: the word was known, as in Review)
        Notebook.Card card = nb.taught(w.lang, w.word, w.back);
        if (recalled && card != null && card.due <= now && !e.again) {
            // an own word's first review: one of today's few (LearnDay.Due)
            if (w.introduced == 0 && !w.visitor && card.reps == 0) course.ownAsked(w.lang, now);
            nb.answer(card, ok || article ? Notebook.GOOD : Notebook.AGAIN, now);
        } else nb.practiced(ok, now);
        if (!ok) {
            if (!troubles.contains(w)) troubles.add(w);
            // asked again at the end: a wrong article as a question for the article
            if (!e.again) lesson.add(article ? new Course.Exercise(Course.ARTICLE_Q, w, Course.ARTICLES, "", "", "", true) : e.repeat());
            bar.setMax(lesson.size());
        }
        speakerShown(true);
        if (verdict == WordQuiz.RIGHT) {
            feedback.setText(getString(R.string.learn_right, pick(R.array.learn_praise)));
            feedback.setTextColor(green());
            Feel.right(feedback);
        } else if (verdict == WordQuiz.ALMOST) {
            feedback.setText(Course.spoken(e.kind) ? getString(R.string.practice_say_almost, given, rightOne)
                    : getString(R.string.practice_almost, rightOne));
            feedback.setTextColor(ui.almost());
            Feel.right(feedback);
            // a spelling slip: the letters typed wrong and those left out, marked in the word typed
            if (e.kind == Course.WRITE || e.kind == Course.GAP_WRITE)
                showDiff(given, VerbGap.twoPart(rightOne) ? rightOne.replace(VerbGap.SEP, " ") : rightOne, w.lang);
        } else {
            // (a word wrong a second time does not come again in this lesson)
            String text = article ? getString(e.again ? R.string.learn_wrong_article_last : R.string.learn_wrong_article, rightOne)
                    : getString(e.again ? R.string.learn_wrong_last : R.string.learn_wrong, rightOne, Course.meaning(w));
            feedback.setText(chosenNote == null ? text : chosenNote + "\n" + text);
            feedback.setTextColor(ui.danger);
            Feel.wrong(feedback);
            // a wrong article: the right one in its colour, and the rule of the noun's gender when one fits
            if ((article || e.kind == Course.ARTICLE_Q) && w.lang == Lang.DE) genderTip(w, tipBox, lesson, at);
        }
        ScreenReader.verdict(feedback, feedback.getText());
        // the word only heard, and the sentence with its gap, are shown whole now
        if (e.kind == Course.LISTEN && promptView != null) {
            promptView.setText(display(w));
            promptView.setContentDescription(null);
        }
        if ((e.kind == Course.GAP_CHOOSE || e.kind == Course.GAP_WRITE) && promptView != null && e.line != null) {
            android.text.SpannableString full = new android.text.SpannableString(e.line.text);
            // the word in bold; both parts of a verb in two parts
            int[] place = VerbGap.twoPart(e.form) ? VerbGap.locate(e.line.text, e.form) : WordOfDay.place(e.line.text, e.form);
            for (int i = 0; place != null && i + 1 < place.length; i += 2)
                full.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), place[i], place[i + 1], 0);
            promptView.setText(Ui.in(w.lang, full));
            promptView.setContentDescription(null);
        }
        feedbackBox.setVisibility(View.VISIBLE);
        go.setVisibility(View.VISIBLE);
        if (!Course.spoken(e.kind) && e.kind != Course.CHOOSE_MEANING && !Feel.screenReader(this)) say(spoken(e), w.lang);
        course.save();
        page.content.post(() -> page.scroll.smoothScrollTo(0, Math.max(0, go.getBottom() - page.scroll.getHeight() + ui.dp(24))));
    }

    private String pick(int array) {
        String[] a = getResources().getStringArray(array);
        return a[random.nextInt(a.length)];
    }

    /** The end of a lesson: how it went, the words to practise again, what comes tomorrow. */
    private void finish(boolean completed) {
        long now = System.currentTimeMillis();
        int percent = answeredCount == 0 ? 100 : Math.round(100f * right / answeredCount);
        // a drill from Practice is not a lesson of the plan: it changes neither the new words a day nor the level
        // nor does the review step (words already known): it is counted as a lesson of today only
        boolean easy = false;
        if (completed && answeredCount > 0 && drillOnly == NO_DRILL) {
            // the review step and a Lektion's words (chosen by the learner) say nothing about the daily new words
            if (reviewRun || extraRun || classLektion > 0) course.counted(lang(), now);
            else easy = course.finished(lang(), percent, course.introduced(lang(), entries()), now);
        }
        if (completed && weakRun) store.setWeakDrillDay(lang(), Store.grammarProgress(this).dayKey(now));
        if (completed && reviewRun) store.setReviewLessonDay(lang(), Store.grammarProgress(this).dayKey(now));
        weakRun = false;
        reviewRun = false;
        extraRun = false;
        course.save();
        lesson = null;
        // kept, so that the summary is drawn again as it was after a rotation (and not counted twice)
        Bundle st = new Bundle();
        st.putInt("right", right);
        st.putInt("answeredCount", answeredCount);
        st.putBoolean("easy", easy);
        st.putParcelableArrayList("newWords", wordBundles(newWords));
        st.putParcelableArrayList("troubles", wordBundles(troubles));
        st.putString("of", lang().code + level());
        summaryState = st;
        summary(easy);
        WidgetProvider.updateAll(this);
    }

    /** The summary of the lesson just done ({@link #finish}), as kept over a recreation; null: none on the screen. */
    private Bundle summaryState;

    /** Whether a summary is of the language and the level learned now: after a change in Me the plan of the new one is shown. */
    private boolean ofThePlan(Bundle summary) {
        String of = summary == null ? null : summary.getString("of");
        return openedForOne() || of == null || of.equals(lang().code + level());
    }

    /** Draws a kept summary again ({@link #finish}); false when it cannot be read, or Learn has another plan now. */
    @SuppressWarnings("deprecation")
    private boolean restoreSummary(Bundle b) {
        if (!ofThePlan(b)) return false;
        try {
            right = b.getInt("right");
            answeredCount = b.getInt("answeredCount");
            Map<String, Course.WordState> made = new HashMap<>();
            newWords.clear();
            troubles.clear();
            for (String k : new String[]{"newWords", "troubles"}) {
                ArrayList<Bundle> ws = b.getParcelableArrayList(k);
                if (ws == null) continue;
                for (Bundle x : ws) {
                    Course.WordState w = wordOf(x, made);
                    if (w != null) ("newWords".equals(k) ? newWords : troubles).add(w);
                }
            }
            lesson = null;
            summaryState = b;
            summary(b.getBoolean("easy"));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The summary on the screen: {@link #right} of {@link #answeredCount}, the new words, the troubles. */
    private void summary(boolean easy) {
        long now = System.currentTimeMillis();
        int percent = answeredCount == 0 ? 100 : Math.round(100f * right / answeredCount);
        onSummary = true;
        chrome();
        page.title.setText(R.string.learn);
        LinearLayout c = page.content;
        c.removeAllViews();
        boolean drillEnd = drillOnly != NO_DRILL;
        TextView done = ui.text(28, ui.text, Ui.MEDIUM);
        done.setText(drillEnd ? R.string.drill_done : R.string.learn_lesson_done);
        c.addView(done, Page.full(ui.dp(16), ui.dp(4)));
        Ui.heading(done);
        ScreenReader.focus(done);
        TextView score = ui.text(17, percent >= 80 ? green() : ui.text, Ui.MEDIUM);
        score.setText(getString(R.string.learn_score, right, answeredCount, percent));
        // (nothing was asked: no "0 of 0 right")
        if (answeredCount > 0) c.addView(score, Page.full(0, ui.dp(16)));
        if (!newWords.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (Course.WordState w : newWords) b.append(b.length() > 0 ? ", " : "").append(w.display);
            c.addView(summaryBox(getString(R.string.learn_new_words, newWords.size()), b.toString()), Page.full(0, ui.dp(10)));
        }
        if (!troubles.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (Course.WordState w : troubles) {
                if (b.length() > 0) b.append('\n');
                b.append(w.display).append(" · ").append(skillName(w.weakest() < 0 ? Course.MEANING : w.weakest()));
            }
            c.addView(summaryBox(getString(R.string.learn_practise_again), b.toString()), Page.full(0, ui.dp(10)));
        }
        // the reviews of this language (all of them: no cap at a few hundred); not after a drill, which is not the plan
        Course.Track t = course.track(lang());
        if (!drillEnd) {
            LearnDay.Due then = dueCards(now + Progress.DAY, 0);
            int tomorrow = then.all + then.own.size();
            // the new ones as tomorrow's plan will have them: fewer with many reviews, none once all are met
            List<Course.Entry> level = entries();
            int fresh = Math.min(Course.suits(t.dailyNew, then.all), level.size() - course.introduced(lang(), level));
            String reviews = getResources().getQuantityString(R.plurals.learn_tomorrow_review, tomorrow, tomorrow);
            c.addView(summaryBox(getString(R.string.learn_tomorrow), fresh <= 0 ? reviews
                    : getResources().getQuantityString(R.plurals.learn_tomorrow_new, fresh, reviews, fresh)), Page.full(0, ui.dp(10)));
        }
        int streak = Streak.combined(nb.progress, Store.grammarProgress(this), now);
        TextView st = ui.text(15, ui.accent, Ui.MEDIUM);
        st.setText(getResources().getQuantityString(R.plurals.streak_days, streak, streak));
        c.addView(st, Page.full(ui.dp(4), ui.dp(16)));
        if (easy) {
            int i = java.util.Arrays.asList("A1", "A2", "B1", "B2", "C1").indexOf(t.level);
            if (i >= 0 && i < 4) {
                String next = new String[]{"A1", "A2", "B1", "B2", "C1"}[i + 1];
                TextView up = ui.pill(getString(R.string.learn_move_up, next), false);
                up.setOnClickListener(v -> {
                    Profile.setLevel(this, lang(), next);
                    home();
                });
                c.addView(tall(up, 48), Page.full(0, ui.dp(10)));
            }
        }
        if (classLektion > 0) {
            classNext(c);
            return;
        }
        TextView back = ui.pill(getString(R.string.learn_done), true);
        back.setOnClickListener(v -> {
            if (drillOnly != NO_DRILL) finish();       // a drill opened from Practice: back there
            else home();
        });
        c.addView(tall(back, 50), Page.full(0, ui.dp(20)));
    }

    // ------------------------------------------------------------------ a Lektion's new words (My class)

    /** The Lektion's words Learn can still teach, in the plan's order (as its page counts them). */
    private List<ClassBook.Word> classNew(ClassBook.Lektion k) {
        return ClassActivity.toLearn(course, nb, k.words);
    }

    /**
     * The lesson of the Lektion's next words not met yet: each introduced, its meaning chosen, the word chosen
     * ({@link Course#newWordsLesson}); the other words of the Lektion give the wrong choices.
     */
    private void classLesson() {
        ClassBook.Lektion k = ClassActivity.lektionOf(classLektion);
        if (k == null) {
            Toast.makeText(this, R.string.class_none, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        List<ClassBook.Word> fresh = classNew(k);
        if (fresh.isEmpty()) {
            Toast.makeText(this, R.string.class_learn_all_met, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        List<Course.Entry> words = new ArrayList<>(), pool = new ArrayList<>();
        for (ClassBook.Word w : fresh.subList(0, Math.min(ClassPlan.LEARN_AT_ONCE, fresh.size()))) words.add(classEntry(w));
        for (ClassBook.Word w : k.words) pool.add(classEntry(w));
        List<Course.Exercise> ex = course.newWordsLesson(Lang.DE, words, pool, System.currentTimeMillis(), random);
        if (ex.isEmpty()) {
            Toast.makeText(this, R.string.class_learn_all_met, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        run(ex, getString(R.string.class_lesson_title, k.number));
    }

    /**
     * A word of the plan as Learn teaches it ({@link ClassPlan#entry}): a noun with one article is asked for it
     * later, a verb Learn can conjugate for its forms.
     */
    private Course.Entry classEntry(ClassBook.Word w) {
        String key = ClassPlan.key(w);
        boolean noun = !w.article().isEmpty() && !ClassPlan.severalArticles(Lexicon.nouns(), w);
        Dict d = Lexicon.dict(Lang.DE);
        boolean verb = w.article().isEmpty() && !key.contains(" ") && !key.isEmpty() && Character.isLowerCase(key.charAt(0))
                && "verb".equals(Course.firstPos(d == null ? null : d.find(key))) && Lexicon.mainlyVerb(Lang.DE, key)
                && Conjugation.of(Lang.DE, key.toLowerCase(Locale.ROOT)) != null;
        return ClassPlan.entry(w, noun, verb);
    }

    /**
     * A word of the Lektion met ("Got it"): saved in the Lektion's folder as My class saves it (a card the learner
     * had keeps its translation and folder; a noun spelled as another word of the book is saved with its article).
     */
    private void saveClassWord(Course.WordState s) {
        ClassBook.Lektion k = ClassActivity.lektionOf(classLektion);
        List<ClassBook.Lektion> plan = ClassActivity.plan();
        if (k == null || plan == null) return;
        for (ClassBook.Word w : k.words) {
            if (!ClassPlan.key(w).equals(s.word)) continue;
            if (!ClassPlan.makeRoom(nb, plan, w)) return;        // the letters hold the other word's card
            ClassPlan.Save sv = ClassPlan.saveAs(w, ClassPlan.card(w, f -> nb.taught(Lang.DE, f, ClassPlan.back(w))), ClassPlan.folder(k));
            if (sv != null) nb.save(Lang.DE, sv.word, sv.back, sv.folder, System.currentTimeMillis());
            return;
        }
    }

    /** The end of a Lektion's lesson: the next words of the Lektion, or back to it. */
    private void classNext(LinearLayout c) {
        ClassBook.Lektion k = ClassActivity.lektionOf(classLektion);
        int left = k == null ? 0 : classNew(k).size();
        if (left > 0) {
            int n = Math.min(left, ClassPlan.LEARN_AT_ONCE);
            TextView next = ui.pill(getResources().getQuantityString(R.plurals.class_learn_next, n, n), true);
            next.setOnClickListener(Ui.once(v -> {
                onSummary = false;
                summaryState = null;
                classLesson();
            }));
            c.addView(tall(next, 50), Page.full(0, ui.dp(10)));
        }
        TextView back = ui.pill(getString(R.string.class_quiz_back, classLektion), left == 0);
        back.setOnClickListener(v -> finish());
        c.addView(tall(back, left == 0 ? 50 : 48), Page.full(0, ui.dp(20)));
    }

    private View summaryBox(String title, String text) {
        LinearLayout b = box(ui.surface);
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(title);
        b.addView(h);
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        t.setText(text);
        t.setLineSpacing(0, 1.3f);
        Ui.bidi(t);
        b.addView(t, Page.full(ui.dp(4), 0));
        return b;
    }

    // ------------------------------------------------------------------ speech

    /** Reads {@code text} aloud when the voice has its language (silent otherwise, as said by itself). */
    private void say(String text, Lang l) {
        if (Speech.has(l)) Speech.speak(this, text, l);
    }

    @SuppressWarnings("deprecation")
    private void listen(Course.Exercise e) {
        Course.WordState w = e.word;
        Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        if (it.resolveActivity(getPackageManager()) == null) {
            Toast.makeText(this, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        String tag = w.lang == Lang.DE ? "de-DE" : "en-US";
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        it.putExtra(RecognizerIntent.EXTRA_PROMPT, e.kind == Course.SAY_MEANING ? Course.meaning(w)
                : getString(R.string.practice_say_prompt, w.display));
        try {
            startActivityForResult(it, SPEECH);
        } catch (RuntimeException x) {
            Toast.makeText(this, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (DataNotice.onActivityResult(this, request, result, data)) return;
        if (request != SPEECH || lesson == null || at >= lesson.size() || answered) return;
        List<String> heard = Heard.of(this, result, data);
        if (heard == null) return;
        Course.Exercise e = lesson.get(at);
        Course.WordState w = e.word;
        if (!Course.spoken(e.kind)) return;                 // (made a typed one meanwhile)
        List<String> ok = new ArrayList<>();
        ok.add(w.word);
        ok.add(w.display);
        WordQuiz.Question q = new WordQuiz.Question(WordQuiz.SAY, w.lang, "", "", w.display, ok, new ArrayList<>(), w.word);
        int v = WordQuiz.heard(q, heard);
        if (v == WordQuiz.WRONG) {
            if (e.kind == Course.SAY_MEANING) for (String h : heard) if (also(w, h)) return;
            // (said from its meaning, the word is not given away: no speaker beside the line)
            feedback.setText(getString(e.kind == Course.SAY_MEANING ? R.string.rv_heard_try : R.string.practice_say_try, heard.get(0)));
            feedback.setTextColor(ui.danger);
            feedbackBox.setVisibility(View.VISIBLE);
            speakerShown(e.kind != Course.SAY_MEANING);
            Feel.wrong(feedback);
            return;
        }
        answer(v, heard.get(0), w.display);
    }
}
