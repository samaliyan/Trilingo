package io.github.samaliyan.trilingo;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * "To do today" on the first page: what comes next ({@link TodaySteps}), its button, and the day's steps, each ticked once
 * done. What is due is {@link DueCount}'s, today's lesson the plan Learn itself draws ({@link LearnActivity#today}), the
 * Lektion My class's. All of it is worked out after the page is on the screen; until then the card shows what it showed
 * last. Main thread only.
 */
@SuppressLint("ViewConstructor")
final class TodayCard extends LinearLayout implements DueCount.Listener {
    /** What the card showed last in this process (null: nothing yet), and for which language and level. */
    private static TodaySteps last;
    private static String lastFor = "";
    /** The learning plan and the grammar progress are read from the disk. */
    private static boolean read;
    /** The language and level whose words are being worked out; the ones it failed for (too little memory). */
    private static String working = "", failed = "";
    /** How many words a level's list has, by language and level. */
    private static final java.util.Map<String, Integer> LISTED = new java.util.HashMap<>();
    /** The book of My class was asked for. */
    private static boolean bookAsked;

    private final Activity a;
    private final Ui ui;
    private final Store store;
    private TodaySteps drawn;
    private boolean reading;

    TodayCard(Activity a, Ui ui, Store store) {
        super(a);
        this.a = a;
        this.ui = ui;
        this.store = store;
        setOrientation(VERTICAL);
        setBackground(ui.round(ui.surface, 20));
        setPadding(ui.dp(16), ui.dp(10), ui.dp(12), ui.dp(4));
        DueCount.listen(this);
    }

    /** The Lektion of My class is one of the steps: the page needs no card of its own for it. */
    boolean hasLektion() {
        return drawn != null && drawn.lektion > 0;
    }

    /** What is known now is shown at once; the rest follows. */
    void show() {
        if (last != null && lastFor.equals(key())) draw(last);
        else if (Store.notebookLoaded()) {
            TodaySteps t = new TodaySteps(begun());
            // (nobody who has a learning plan is invited to begin: the card waits until the plan is read)
            if (t.line != TodaySteps.Line.INVITE || !new java.io.File(a.getFilesDir(), "course.json").exists()) draw(t);
        }
        else if (!Store.history(a).items().isEmpty() || classLektion() > 0) {
            // (the saved words are being read: the page is drawn again with them)
            TodaySteps.Known k = new TodaySteps.Known();
            k.saved = true;
            k.lektion = classLektion();
            draw(new TodaySteps(k));
        }
        setVisibility(drawn == null ? GONE : VISIBLE);
        // (an update draws the page again: not while it is being drawn)
        post(this::update);
    }

    @Override public void dueCounted() {
        update();
    }

    private String key() {
        Lang l = store.learning();
        return l.code + Profile.level(a, l);
    }

    private void update() {
        if (a.isFinishing() || a.isDestroyed() || !isAttachedToWindow() || !Store.notebookLoaded()) return;
        if (!read) {
            if (reading) return;
            reading = true;
            android.content.Context app = a.getApplicationContext();
            Net.run(() -> {
                Store.course(app);
                Store.grammarProgress(app);
                return true;
            }, (r, err) -> {
                reading = false;
                if (r == null) return;
                read = true;
                update();
            });
            return;
        }
        TodaySteps t = new TodaySteps(known());
        last = t;
        lastFor = key();
        draw(t);
    }

    // ------------------------------------------------------------------ what the other screens know

    /** What is known before the learning plan is read. */
    private TodaySteps.Known begun() {
        TodaySteps.Known k = new TodaySteps.Known();
        k.saved = Store.notebook(a).count(null) > 0;
        k.lektion = classLektion();
        return k;
    }

    /** The Lektion last opened, 0 where My class is not used (another language, hidden on Home). */
    private int classLektion() {
        int n = store.classLektion();
        return n > 0 && n <= ClassPlan.MAX_LEKTION && store.classCard() && store.learning() == Lang.DE ? n : 0;
    }

    private TodaySteps.Known known() {
        long now = System.currentTimeMillis();
        Lang l = store.learning();
        Course course = Store.course(a);
        GrammarProgress gp = Store.grammarProgress(a);
        course.newDay(l, now);
        TodaySteps.Known k = begun();
        int words = DueCount.words();
        // as Practice: the chosen scope, all words when it has none left
        k.words = words > 0 ? words : words < 0 ? -1 : Math.max(0, DueCount.wordsAll());
        k.grammar = Math.max(0, DueCount.grammar());
        k.reviewedToday = Store.notebook(a).progress.on(Progress.day(now), Progress.REVIEWS);
        k.reviewLesson = store.reviewLessonDay(l) == gp.dayKey(now);
        int met = 0;
        for (Course.WordState s : course.words.values()) if (s.lang == l && s.introduced > 0) met++;
        k.learned = met > 0 || gp.bestStreak() > 0;
        k.lesson = lesson(l, course, gp, met, k.reviewLesson, now);
        if (k.lektion > 0) lektion(k, course, gp, now);
        return k;
    }

    /** Learn's plan of today ({@link TodaySteps#UNKNOWN}: the words of the level are being worked out). */
    private int lesson(Lang l, Course course, GrammarProgress gp, int met, boolean reviewLesson, long now) {
        if (!Lexicon.loaded()) return TodaySteps.UNKNOWN;                  // (DueCount loads the lists, and tells)
        String level = Profile.level(a, l), k = l.code + level;
        List<Course.Entry> entries = LearnActivity.entries(l, level);
        if (entries.isEmpty()) {
            Course.Track track = course.track(l);
            long day = gp.dayKey(now);
            boolean begun = track.newToday > 0 || track.lessonsToday > 0 || reviewLesson || gp.dailyDone(now)
                    || store.weakDrillDay(l) == day || store.lastText(l).startsWith(Progress.day(now) + "|");
            if (!begun) for (Grammar.Lesson g : LearnActivity.grammarLessons(l, level)) begun |= doneToday(gp, g.id, day);
            // nothing done yet and words of the level left to meet: the plan is open for sure, and its words (a dictionary
            // lookup for each) need not be worked out at every start of the app
            if (!begun && (met == 0 || met < listed(l, level) / 2)) return TodaySteps.OPEN;
            if (k.equals(failed)) return TodaySteps.OPEN;
            if (!k.equals(working)) {
                working = k;
                Net.run(() -> LearnActivity.workOut(l, level), (e, err) -> {
                    if (k.equals(working)) working = "";
                    if (e == null || e.isEmpty()) failed = k;
                    LearnActivity.keep(l, level, e);
                    update();
                });
            }
            return TodaySteps.UNKNOWN;
        }
        LearnDay d = plan(l, course, false, now);
        if (d.done() && LearnActivity.readPick(a, now, this::update) != null) d = plan(l, course, true, now);
        return d.done() ? TodaySteps.DONE : LearnPath.anyDone(d.steps) ? TodaySteps.BEGUN : TodaySteps.OPEN;
    }

    /** The very plan Learn draws. Looked at only: the day's number of new words is fixed when Learn itself is opened. */
    private LearnDay plan(Lang l, Course course, boolean readFound, long now) {
        Course.Track track = course.track(l);
        int limit = track.limit;
        boolean cut = track.cut;
        LearnDay d = LearnActivity.today(a, new LearnDay.Due(Store.notebook(a), l, now, course.ownAskedOn(l, now), course,
                Lexicon.nouns()), readFound, now);
        if (limit < 0) {
            track.limit = limit;
            track.cut = cut;
        }
        return d;
    }

    private static int listed(Lang l, String level) {
        Integer n = LISTED.get(l.code + level);
        if (n == null) {
            Levels all = Lexicon.levels(l);
            n = all == null ? 0 : all.words(level).size();
            LISTED.put(l.code + level, n);
        }
        return n;
    }

    private static boolean doneToday(GrammarProgress gp, String id, long day) {
        GrammarProgress.State s = gp.get(id);
        return s != null && s.done && s.completed > 0 && gp.dayKey(s.completed) == day;
    }

    /** The Lektion to go on with, and whether something of it was learned today (a new word met, a grammar lesson done). */
    private void lektion(TodaySteps.Known k, Course course, GrammarProgress gp, long now) {
        List<ClassBook.Lektion> book = ClassActivity.plan();
        if (book == null) {
            // (after the word lists: one thing after another on a slow phone)
            if (!bookAsked && Lexicon.loaded()) {
                bookAsked = true;
                ClassActivity.load(a, () -> post(this::update));
            }
            return;
        }
        ClassBook.Lektion l = ClassBook.byNumber(book, k.lektion);
        if (l == null) return;
        Notebook nb = Store.classWords(a);
        for (String id : l.grammar) k.lektionToday |= doneToday(gp, id, gp.dayKey(now));
        for (ClassBook.Word w : l.words) {
            if (k.lektionToday) break;
            for (String f : ClassPlan.forms(w)) {
                Course.WordState s = course.state(Lang.DE, f);
                k.lektionToday |= s != null && s.introduced > 0 && Progress.day(s.introduced) == Progress.day(now) && ClassPlan.fits(w, s.word);
            }
        }
        // what was learned today stays ticked when another Lektion is looked at later in the day
        android.content.SharedPreferences p = a.getSharedPreferences("today", Activity.MODE_PRIVATE);
        long day = Progress.day(now);
        if (k.lektionToday) {
            if (p.getLong("day", 0) != day || p.getInt("lektion", 0) != k.lektion) p.edit().putLong("day", day).putInt("lektion", k.lektion).apply();
        } else if (p.getLong("day", 0) == day && ClassBook.byNumber(book, p.getInt("lektion", 0)) != null) {
            k.lektion = p.getInt("lektion", 0);
            k.lektionToday = true;
        }
        k.lektion = TodaySteps.lektion(book, k.lektion, k.lektionToday, w -> ClassActivity.status(course, nb, w), gp::done,
                w -> ClassPlan.taken(course, w));
    }

    // ------------------------------------------------------------------ the card

    private void draw(TodaySteps t) {
        if (t.same(drawn)) return;
        drawn = t;
        setVisibility(VISIBLE);
        removeAllViews();
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(VERTICAL);
        TextView head = ui.line(13, ui.accent, Ui.MEDIUM);
        head.setText(R.string.today_card);
        Ui.heading(head);
        texts.addView(head);
        TextView says = ui.lines(4, 17, ui.text, Ui.MEDIUM);
        says.setText(says(t));
        texts.addView(says, Page.full(ui.dp(3), 0));

        TextView go = null;
        if (t.next >= 0 || t.line == TodaySteps.Line.INVITE) {
            go = ui.pill(a.getString(t.next == TodaySteps.REVIEW ? R.string.review
                    : t.next == TodaySteps.LEKTION || t.line == TodaySteps.Line.LESSON_GO_ON ? R.string.learn_continue : R.string.learn_start), true);
            // what it starts, for who hears only the button
            go.setContentDescription(go.getText() + ". " + says(t));
            go.setOnClickListener(Ui.once(v -> {
                // (a newcomer sees the Learn page first: the level is chosen there)
                if (t.line == TodaySteps.Line.INVITE) TabBar.learn(a, false);
                else open(t.next);
            }));
        }
        android.content.res.Configuration c = getResources().getConfiguration();
        // beside a large text there is no room for the button: it goes below
        float room = c.screenWidthDp / (c.fontScale * ui.scale);
        boolean below = room < 290;
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setMinimumHeight(ui.dp(48));
        top.addView(texts, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        View steps = t.steps.isEmpty() ? null : steps(t);
        boolean one = room >= 700;
        if (one && steps != null) {
            LayoutParams sp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.leftMargin = ui.dp(12);
            top.addView(steps, sp);
        }
        if (go != null && !below) {
            LayoutParams gp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gp.leftMargin = ui.dp(12);
            top.addView(go, gp);
        }
        addView(top, Page.full());
        if (go != null && below) addView(go, Page.full(ui.dp(8), 0));
        if (steps != null && !one) {
            // a large text may make the steps wider than the card: they then scroll sideways
            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(steps);
            addView(hs, Page.full());
        } else {
            View end = new View(a);
            addView(end, new LayoutParams(1, ui.dp(6)));
        }
    }

    private String says(TodaySteps t) {
        switch (t.line) {
            case INVITE: return a.getString(R.string.today_card_invite, store.learning().label);
            case COUNTING: return a.getString(R.string.hub_counting);
            case WORDS: return words(t);
            case WORDS_GRAMMAR: return words(t) + " · " + grammar(t);
            case GRAMMAR: return grammar(t);
            case LESSON: return a.getString(R.string.today_card_lesson);
            case LESSON_GO_ON: return a.getString(R.string.today_card_go_on);
            case LEKTION: return a.getString(R.string.today_card_class, t.lektion);
            default: return a.getString(R.string.today_card_done);
        }
    }

    private String words(TodaySteps t) {
        return getResources().getQuantityString(R.plurals.hub_due_words, t.words, t.words);
    }

    private String grammar(TodaySteps t) {
        return getResources().getQuantityString(R.plurals.hub_due_grammar, t.grammar, t.grammar);
    }

    /** "✓ Review   ○ Lesson   ○ Lektion 3": each opens its screen. */
    private View steps(TodaySteps t) {
        LinearLayout row = new LinearLayout(a);
        for (TodaySteps.Step s : t.steps) {
            LinearLayout r = new LinearLayout(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(ui.dp(48));
            r.setMinimumWidth(ui.dp(48));
            r.setPadding(0, 0, ui.dp(16), 0);
            r.setBackground(ui.ripple(null, 12));
            TextView tick = ui.line(12, ui.onAccent, Ui.MEDIUM);
            tick.setGravity(Gravity.CENTER);
            tick.setText(s.done ? "✓" : "");
            // (the tick stays inside its circle with a large text)
            tick.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(tick.getTextSize(), ui.dp(14)));
            tick.setBackground(s.done ? ui.roundFull(ui.accent, 10) : ui.outlineFull(ui.surface, s.kind == t.next ? ui.accent : ui.line, 10));
            tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.addView(tick, new LayoutParams(ui.dp(20), ui.dp(20)));
            String name = s.kind == TodaySteps.REVIEW ? a.getString(R.string.review)
                    : s.kind == TodaySteps.LESSON ? a.getString(R.string.today_card_step_lesson) : a.getString(R.string.class_lektion, t.lektion);
            TextView n = ui.line(14, s.done ? ui.sub : ui.text, s.kind == t.next ? Ui.MEDIUM : Ui.REGULAR);
            n.setText(name);
            LayoutParams np = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            np.leftMargin = ui.dp(8);
            r.addView(n, np);
            r.setContentDescription(name + ", " + a.getString(s.done ? R.string.learn_step_done : R.string.learn_step_todo));
            r.setClickable(true);
            r.setFocusable(true);
            r.setOnClickListener(Ui.once(v -> open(s.kind)));
            row.addView(r);
        }
        return row;
    }

    private void open(int step) {
        switch (step) {
            case TodaySteps.REVIEW:
                if (drawn.words == 0 && drawn.grammar > 0) {
                    a.startActivity(new Intent(a, GrammarReviewActivity.class));
                    return;
                }
                // the chosen scope has nothing left while other words are due: all words, as Practice offers it
                if (DueCount.words() == 0 && DueCount.wordsAll() > 0) store.setReviewScope("");
                a.startActivity(new Intent(a, ReviewActivity.class));
                return;
            case TodaySteps.LEKTION:
                a.startActivity(new Intent(a, ClassActivity.class).putExtra(ClassActivity.EXTRA_LEKTION, drawn.lektion));
                return;
            default:
                boolean done = false;
                for (TodaySteps.Step s : drawn.steps) done |= s.kind == step && s.done;
                TabBar.learn(a, !done);
        }
    }
}
