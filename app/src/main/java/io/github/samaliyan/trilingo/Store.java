package io.github.samaliyan.trilingo;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Settings, in one SharedPreferences file (writes use apply()). The history lives in its own file
 * ({@link #history}), shared by the app screen and the widget.
 */
final class Store {
    static final int THEME_SYSTEM = 0, THEME_LIGHT = 1, THEME_DARK = 2;
    /** The app's look ({@link Ui}): the first one, ink on paper, or one colour per language. */
    static final int STYLE_CLASSIC = 0, STYLE_NOTEBOOK = 1, STYLE_COLOURS = 2;

    private static final String FILE = "trilingo";
    private static final String K_THEME = "theme", K_SERVICE = "service", K_SAVE_HISTORY = "saveHistory";
    private static final String K_STYLE = "style";
    private static final String K_AUTO_UPD = "autoUpdate", K_LAST_UPD = "lastUpdateCheck",
            K_UPD_SKIPPED = "updateSkipped", K_UPD_LATER = "updateLater", K_UPD_LATER_AT = "updateLaterAt";
    private static final String K_SCALE = "textScale", K_WIDGET_THEME = "widgetTheme", K_WIDGET_OPENS = "widgetOpens", K_MEANING_FIRST = "meaningFirst",
            K_FAMILY_OPEN = "familyOpen";
    private static final String K_VOICE = "voiceLang", K_REVIEW_RECENT = "reviewRecent", K_SHOWN = "shownLangs";
    static final float[] SCALES = Backup.TEXT_SCALES;
    private static volatile Notebook notebook;
    private static Course course;
    private static final String K_EXPLAIN = "grammarExplain", K_GRAMMAR_LANG = "grammarLang";
    /** The learning profile: the language being learned (German or English). */
    private static final String K_LEARNING = "learning";

    private static final String K_HAPTICS = "haptics", K_ONBOARDED = "onboarded", K_INTRO_PENDING = "introPending", K_GERMAN_SEEN = "germanSeen", K_CARDS_MEANT = "cardsMeant", K_LAST_TEXT = "lastText", K_BUBBLE = "bubble";
    private static final String K_SORT = "notebookSort", K_MY_LEVEL = "myLevel", K_START_LEVEL = "startLevel", K_DICTATION = "dictationLang";
    /** "My class" ({@link ClassActivity}): the Lektion opened last (0: none yet), and whether Home shows its card. */
    private static final String K_CLASS_LEKTION = "classLektion", K_CLASS_CARD = "classCard", K_CLASS_CAN = "classCan",
            K_CLASS_NOTES = "classNotes";
    /** What My class's drills were answered last ({@link ClassWords#answer}), the saved words that came there, and whether its cards are apart. */
    private static final String K_CLASS_RIGHT = "classDrillRight", K_CLASS_WRONG = "classDrillWrong", K_CLASS_CAME = "classCame",
            K_CLASS_SPLIT = "classSplit";
    /** Keys that describe this phone, not the user's choices: not part of a backup. */
    private static final String K_HISTORY_CODE = "historyCode", K_STALE = "staleLookups", K_ON_PHONE = "onPhone";
    /**
     * The automatic backup ({@link AutoBackupWriter}): the folder belongs to this phone (its permission does not
     * move to another one), so these live in their own file ({@link #AUTO_FILE}), left out of Android's backup
     * (res/xml) and of the app's own backup.
     */
    static final String K_AUTO = "autoBackup", K_AUTO_TREE = "autoBackupTree", K_AUTO_LAST = "autoBackupLast",
            K_AUTO_HASH = "autoBackupHash", K_AUTO_FAILED = "autoBackupFailed", K_AUTO_TOLD = "autoBackupFailTold",
            K_AUTO_CHECKED = "autoBackupChecked", K_AUTO_KEPT = "autoBackupKept", K_AUTO_LAST_NAME = "autoBackupLastName",
            K_AUTO_LEFT = "autoBackupLeft", K_AUTO_AT_END = "autoBackupAtEnd", K_AUTO_ID = "autoBackupId", K_AUTO_OLD = "autoBackupOld", K_AUTO_MOVE_TOLD = "autoBackupMoveTold";
    /**
     * How often backups are wanted, also in the settings themselves: this one travels in a backup and to a new phone, where
     * the folder has to be chosen again ({@link #autoBackupWasOn}).
     */
    static final String K_AUTO_MODE = "autoBackupMode";
    static final String K_DAILY_PICTURE = "dailyPicture", K_DAILY_WORD = "dailyWord", K_DAILY_PICTURES = "dailyPictures",
            K_WORD_PICTURES = "wordPictures", K_TODAY_CARD = "todayCard", K_KEEP_ANSWERS = "keepAnswers";
    /**
     * Yesterday's word of the day (a {@link WordOfDay#dayRecord}), the card whose meaning was shown today and the card
     * opened in full today. Day-only, not backed up.
     */
    static final String K_DAILY_PREV = "dailyPrev", K_DAILY_SHOWN = "dailyShown", K_DAILY_OPEN = "dailyOpen";
    private static final String AUTO_FILE = "autobackup";
    private static final java.util.Set<String> LOCAL = new java.util.HashSet<>(java.util.Arrays.asList(K_CLASS_SPLIT, K_LAST_UPD, K_INTRO_PENDING, K_GERMAN_SEEN, K_CARDS_MEANT, K_LAST_TEXT + "de", K_LAST_TEXT + "en", K_UPD_SKIPPED, K_UPD_LATER, K_UPD_LATER_AT, K_BUBBLE, K_HISTORY_CODE, K_STALE, K_ON_PHONE, "weekReported", "weekGoalPrev", "weekGoalSince", K_DAILY_PICTURE, K_DAILY_WORD,
            K_DAILY_PREV, K_DAILY_SHOWN, K_DAILY_OPEN, K_AUTO, K_AUTO_TREE, K_AUTO_LAST, K_AUTO_HASH, K_AUTO_FAILED, K_AUTO_TOLD, K_AUTO_CHECKED, K_AUTO_KEPT, K_AUTO_LAST_NAME));

    private static History history;

    private final SharedPreferences p;
    private final Context app;

    Store(Context c) {
        app = c.getApplicationContext();
        p = app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static {
        FileStore.writeInBackground();                  // the app's data files are never written on the main thread
    }

    // Each data file has its own lock: a screen that needs the history never waits while the (larger) notebook is
    // read. All four are read on a background thread when the process starts (preload), so a screen normally
    // finds them in memory and the main thread does not read or parse a file.
    private static final Object HISTORY_LOCK = new Object(), COURSE_LOCK = new Object(), GRAMMAR_LOCK = new Object(),
            NOTEBOOK_LOCK = new Object();

    /** Reads the data files on a background thread, the one the main screen needs first first (once per process). */
    static void preload(Context c) {
        final Context app = c.getApplicationContext();
        synchronized (Store.class) {
            if (preloadStarted) return;
            preloadStarted = true;
        }
        Thread t = new Thread(() -> {
            try {
                settleWeekGoal(app);
                history(app);
                notebook(app);
            } catch (RuntimeException ignored) {
                // a screen that needs the file reads it itself
            }
            List<Runnable> run;
            synchronized (NOTEBOOK_WAITERS) {
                run = new ArrayList<>(NOTEBOOK_WAITERS);
                NOTEBOOK_WAITERS.clear();
            }
            for (Runnable r : run) r.run();
            try {
                course(app);
                grammarProgress(app);
            } catch (RuntimeException ignored) {
                // a screen that needs the file reads it itself
            }
        }, "preload");
        t.setPriority(Thread.NORM_PRIORITY);
        t.start();
    }

    /** A new learner (no notebook yet) has no weekly goal until they set one: see {@link WeekGoal#beginsWithout}. */
    private static void settleWeekGoal(Context app) {
        SharedPreferences p = app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        if (p.contains(WeekGoal.NONE)) return;
        File f = new File(app.getFilesDir(), "notebook.json");
        boolean kept = f.exists() || new File(f.getPath() + ".tmp").exists() || FileStore.damagedCopy(f) != null;
        if (WeekGoal.beginsWithout(p.contains(WeekGoal.KEY), kept)) p.edit().putBoolean(WeekGoal.NONE, true).apply();
    }

    private static boolean preloadStarted;
    private static final List<Runnable> NOTEBOOK_WAITERS = new ArrayList<>();

    /**
     * For a broadcast receiver or widget (they run on the main thread): reads the data files on a background
     * thread, runs {@code r} on the main thread (the files' objects are used there only), then waits in the
     * background until what {@code r} saved is on the disk. The receiver stays alive throughout (goAsync), as
     * Android may end the process once it has finished.
     */
    static void afterLoad(android.content.BroadcastReceiver.PendingResult done, Context c, Runnable r) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                history(app);
                notebook(app);
                course(app);
                grammarProgress(app);
            } catch (RuntimeException ignored) {
                // r reads what is missing itself
            }
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                try {
                    r.run();
                } catch (RuntimeException ignored) {
                    // a widget that cannot be drawn now is drawn at the next update
                } finally {
                    new Thread(() -> {
                        try {
                            FileStore.flush(8000);
                        } finally {
                            if (done != null) done.finish();
                        }
                    }, "receiver-save").start();
                }
            });
        }, "receiver-load").start();
    }

    /** True when the saved words are in memory (a screen can use {@link #notebook} without reading a file). */
    static boolean notebookLoaded() {
        return notebook != null;
    }

    /**
     * Runs {@code r} once the saved words are in memory: at once (on this thread) when they are, else on the
     * preload thread when it has read them (post to the screen thread from {@code r}).
     */
    static void whenNotebookLoaded(Context c, Runnable r) {
        synchronized (NOTEBOOK_WAITERS) {
            if (notebook == null) {
                NOTEBOOK_WAITERS.add(r);
                r = null;
            }
        }
        if (r != null) r.run();
        else preload(c);                                // started already in the app; here for safety
    }

    /** One History object for the whole process (the file is read once). */
    static History history(Context c) {
        synchronized (HISTORY_LOCK) {
            if (history == null) {
                history = new History(new File(c.getApplicationContext().getFilesDir(), "history.json"));
                markStale(c.getApplicationContext(), history);
            }
            return history;
        }
    }

    /**
     * After an update every saved lookup is marked as made by an older version: shown at once as before, but
     * asked again when online, so a word saved with an answer since corrected (schneien · برف) gets the new one.
     */
    private static void markStale(Context app, History h) {
        SharedPreferences p = app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        long code;
        try {
            android.content.pm.PackageInfo pi = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
            code = android.os.Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return;
        }
        // nothing saved yet (a new install): nothing to mark, and nothing written
        if (h.items().isEmpty() || p.getLong(K_HISTORY_CODE, -1) == code) return;
        // the words of the history now (not added to the earlier set: words gone from the history would stay for ever)
        java.util.Set<String> s = new java.util.HashSet<>();
        for (Lookup l : h.items()) s.add(Text.key(l.query));
        p.edit().putLong(K_HISTORY_CODE, code).putStringSet(K_STALE, s).apply();
    }

    /** The saved lookup for this text was made by an older version of the app ({@link #markStale}). */
    boolean stale(String q) {
        return p.getStringSet(K_STALE, java.util.Collections.emptySet()).contains(Text.key(q));
    }

    /** The history was cleared: its words are not kept in this list either. */
    void forgetStale() {
        p.edit().remove(K_STALE).apply();
    }

    /** The kept answers were cleared: only words of the history stay in this list. */
    void forgetStaleBut(History h) {
        java.util.Set<String> n = new java.util.HashSet<>(), have = p.getStringSet(K_STALE, java.util.Collections.emptySet());
        for (Lookup l : h.items()) if (have.contains(Text.key(l.query))) n.add(Text.key(l.query));
        if (n.size() < have.size()) p.edit().putStringSet(K_STALE, n).apply();
    }

    /** This text's lookup was asked again: no longer stale. */
    void fresh(String q) {
        java.util.Set<String> s = p.getStringSet(K_STALE, java.util.Collections.emptySet());
        if (!s.contains(Text.key(q))) return;
        java.util.Set<String> n = new java.util.HashSet<>(s);
        n.remove(Text.key(q));
        p.edit().putStringSet(K_STALE, n).apply();
    }

    /** The answer saved for this text may be a wrong meaning still ({@link Engine.How#open}): asked again when it is looked up. */
    void open(String q) {
        java.util.Set<String> n = new java.util.HashSet<>(p.getStringSet(K_STALE, java.util.Collections.emptySet()));
        if (n.add(Text.key(q))) p.edit().putStringSet(K_STALE, n).apply();
    }

    /** The marks of the texts translated on the phone, which are not sent ({@link OnPhone#stays}); no text can be read from them. */
    String onPhone() {
        return p.getString(K_ON_PHONE, "");
    }

    void setOnPhone(String marks) {
        p.edit().putString(K_ON_PHONE, marks).apply();
    }

    /** The learning plan (Learn): one per app, kept in course.json. */
    static Course course(Context c) {
        synchronized (COURSE_LOCK) {
            if (course == null) {
                Course k = new Course(new File(c.getApplicationContext().getFilesDir(), "course.json"));
                // the learning profile is the one source of truth for the language of the plan
                String l = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(K_LEARNING, null);
                if (l != null) k.learning = Lang.EN.code.equals(l) ? Lang.EN : Lang.DE;
                course = k;
            }
            return course;
        }
    }

    private static GrammarProgress grammarProgress;

    /**
     * Progress in the grammar lessons, one per app, kept in grammar.json. The first time, the lessons opened
     * in earlier versions ("lessons read") count as done.
     */
    static GrammarProgress grammarProgress(Context c) {
        synchronized (GRAMMAR_LOCK) {
            if (grammarProgress == null) {
                GrammarProgress g = new GrammarProgress(new File(c.getApplicationContext().getFilesDir(), "grammar.json"));
                g.migrate(new Store(c).readLessons(), System.currentTimeMillis());
                grammarProgress = g;
            }
            return grammarProgress;
        }
    }

    private static final Object WRITING_LOCK = new Object();
    private static WritingLog writing;

    /** The writing practice's drafts and marks, one per app, kept in writing.json. */
    static WritingLog writing(Context c) {
        synchronized (WRITING_LOCK) {
            if (writing == null) writing = new WritingLog(new File(c.getApplicationContext().getFilesDir(), "writing.json"));
            return writing;
        }
    }

    /** Saved words and review progress, one object per process. */
    static Notebook notebook(Context c) {
        synchronized (NOTEBOOK_LOCK) {
            if (notebook == null) {
                notebook = new Notebook(new File(c.getApplicationContext().getFilesDir(), "notebook.json"));
                // once: the book's words that an earlier version kept among them
                if (!c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(K_CLASS_SPLIT, false)) splitClass(c);
            }
            return notebook;
        }
    }

    private static Notebook classWords;

    /** The cards of My class, reviewed there only ({@link ClassWords}); one object per process. */
    static Notebook classWords(Context c) {
        synchronized (NOTEBOOK_LOCK) {
            Notebook own = notebook(c);
            if (classWords == null) classWords = new Notebook(new File(c.getApplicationContext().getFilesDir(), "class_words.json"), own);
            return classWords;
        }
    }

    /**
     * Moves the book's words out of the saved words ({@link ClassWords#split}): once after the update, and after a backup
     * of an earlier version was restored. When the plan cannot be read it is tried again at the next start.
     */
    static void splitClass(Context c) {
        final Context app = c.getApplicationContext();
        synchronized (NOTEBOOK_LOCK) {
            Notebook own = notebook(app);
            if (ClassWords.toSplit(own)) {
                List<ClassBook.Lektion> plan = ClassActivity.plan();
                if (plan == null) try (java.io.InputStream in = app.getAssets().open(ClassBook.FILE)) {
                    plan = ClassBook.read(in).lektionen;
                } catch (java.io.IOException | RuntimeException e) {
                    return;
                }
                List<Notebook.Card> moved = ClassWords.split(own, classWords(app), plan);
                // their mistakes are practised in My class too
                if (!moved.isEmpty()) {
                    Course k = course(app);
                    for (Notebook.Card x : moved) {
                        Course.WordState s = k.state(Lang.DE, x.word);
                        if (s != null && s.introduced > 0 && !own.isSaved(Lang.DE, x.word)) s.book = true;
                    }
                    k.save();
                }
            }
            app.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(K_CLASS_SPLIT, true).apply();
        }
    }

    /** Text size inside the app: index into {@link #SCALES} (1 = normal). */
    int textScale() {
        int i = p.getInt(K_SCALE, 1);
        return i < 0 || i >= SCALES.length ? 1 : i;
    }

    void setTextScale(int i) {
        p.edit().putInt(K_SCALE, i).apply();
    }

    /** Widget colours: {@link #THEME_SYSTEM} (as the phone), light or dark. */
    int widgetTheme() {
        int t = p.getInt(K_WIDGET_THEME, THEME_SYSTEM);
        return Backup.settingOk(K_WIDGET_THEME, t) ? t : THEME_SYSTEM;
    }

    void setWidgetTheme(int t) {
        p.edit().putInt(K_WIDGET_THEME, t).apply();
    }

    /** What a tap on the widgets' words opens: the small translate window over the home screen, or the app. */
    static final int WIDGET_QUICK = 0, WIDGET_APP = 1;

    int widgetOpens() {
        int t = p.getInt(K_WIDGET_OPENS, WIDGET_QUICK);
        return Backup.settingOk(K_WIDGET_OPENS, t) ? t : WIDGET_QUICK;
    }

    void setWidgetOpens(int t) {
        p.edit().putInt(K_WIDGET_OPENS, t).apply();
    }

    /** Show the meaning in the word's own language first (translations behind a button). */
    /** Whether the word family card of a result is open (it opens as the user last left it). */
    boolean familyOpen() {
        return p.getBoolean(K_FAMILY_OPEN, false);
    }

    void setFamilyOpen(boolean b) {
        p.edit().putBoolean(K_FAMILY_OPEN, b).apply();
    }

    boolean meaningFirst() {
        return p.getBoolean(K_MEANING_FIRST, false);
    }

    void setMeaningFirst(boolean b) {
        p.edit().putBoolean(K_MEANING_FIRST, b).apply();
    }

    /** The languages shown as translations (all three unless chosen in Settings). */
    java.util.Set<Lang> shownTranslations() {
        java.util.Set<Lang> out = java.util.EnumSet.noneOf(Lang.class);
        for (String c : p.getString(K_SHOWN, "en,de,fa").split(",")) {
            Lang l = Lang.of(c.trim());
            if (l != null) out.add(l);
        }
        return out.isEmpty() ? java.util.EnumSet.allOf(Lang.class) : out;
    }

    void setShownTranslations(java.util.Set<Lang> langs) {
        StringBuilder b = new StringBuilder();
        for (Lang l : langs) b.append(b.length() > 0 ? "," : "").append(l.code);
        p.edit().putString(K_SHOWN, b.toString()).apply();
    }

    /** Whether a language was ever chosen for voice search. */
    boolean hasVoiceLang() {
        return p.contains(K_VOICE);
    }

    /** Last language chosen for voice search. */
    Lang voiceLang() {
        Lang l = Lang.of(p.getString(K_VOICE, "de"));
        return l == null ? Lang.DE : l;
    }

    void setVoiceLang(Lang l) {
        p.edit().putString(K_VOICE, l.code).apply();
    }

    /** Review takes the words looked up as well: they are saved, and wanted there. */
    boolean recentInReview() {
        return saveHistory() && reviewRecent();
    }

    /** Review also recently looked-up words (not only saved ones). */
    boolean reviewRecent() {
        return p.getBoolean(K_REVIEW_RECENT, true);
    }

    void setReviewRecent(boolean b) {
        p.edit().putBoolean(K_REVIEW_RECENT, b).apply();
    }

    /** What Review starts with: "" all words, "lang:de" one language, "folder:<name>" one folder. */
    String reviewScope() {
        return p.getString("reviewScope", "");
    }

    void setReviewScope(String scope) {
        p.edit().putString("reviewScope", scope).apply();
    }

    /** Offline translation models are downloaded only over Wi-Fi (about 60 MB). */
    boolean offlineWifiOnly() {
        return p.getBoolean("offlineWifiOnly", true);
    }

    void setOfflineWifiOnly(boolean b) {
        p.edit().putBoolean("offlineWifiOnly", b).apply();
    }

    /** How words are reviewed (see {@link ReviewModes}): flashcards by default. */
    int reviewMode() {
        int m = p.getInt("reviewMode", ReviewModes.MIXED);      // 1.96: Mixed (recall, not only recognition)
        return m < 0 || m >= ReviewModes.COUNT ? ReviewModes.FLASH : m;
    }

    void setReviewMode(int m) {
        p.edit().putInt("reviewMode", m).apply();
    }

    /** A short vibration on right and wrong answers. */
    boolean haptics() {
        return p.getBoolean(K_HAPTICS, true);
    }

    void setHaptics(boolean b) {
        p.edit().putBoolean(K_HAPTICS, b).apply();
    }

    /** The introduction's questions were answered (or the app was already in use before it existed). */
    boolean onboarded() {
        return p.getBoolean(K_ONBOARDED, false);
    }

    void setOnboarded(boolean b) {
        p.edit().putBoolean(K_ONBOARDED, b).remove(K_INTRO_PENDING).apply();
    }

    /** A new learner who was not asked yet, or closed the introduction on its questions: asked at the next start. */
    boolean introPending() {
        return p.getBoolean(K_INTRO_PENDING, false);
    }

    void setIntroPending() {
        p.edit().putBoolean(K_INTRO_PENDING, true).apply();
    }

    /** The cards' texts that were compared with the app's former German last ({@link FormerGerman#open}). */
    int germanSeen() {
        return p.getInt(K_GERMAN_SEEN, 0);
    }

    void setGermanSeen(int texts) {
        p.edit().putInt(K_GERMAN_SEEN, texts).apply();
    }

    /** Whether the cards of before 2.12 were looked through for words of other meanings ({@link CardMeanings}). */
    boolean cardsMeant() {
        return p.getBoolean(K_CARDS_MEANT, false);
    }

    void setCardsMeant() {
        p.edit().putBoolean(K_CARDS_MEANT, true).apply();
    }

    /** True before the app has saved any setting (a new install). */
    boolean isNew() {
        // the history's version marks (markStale) are written when the history is read: not a sign of use
        java.util.Set<String> k = new java.util.HashSet<>(p.getAll().keySet());
        k.remove(K_HISTORY_CODE);
        k.remove(K_STALE);
        k.remove(WeekGoal.NONE);                                // written at the first start
        return k.isEmpty();
    }

    /** The quick-translate bubble over other apps is switched on. */
    boolean bubble() {
        return p.getBoolean(K_BUBBLE, false);
    }

    void setBubble(boolean b) {
        p.edit().putBoolean(K_BUBBLE, b).apply();
    }

    /** Order of the saved words ({@link Notebook#SORT_NEWEST} …). */
    int notebookSort() {
        int s = p.getInt(K_SORT, Notebook.SORT_NEWEST);
        return Backup.settingOk(K_SORT, s) ? s : Notebook.SORT_NEWEST;
    }

    void setNotebookSort(int s) {
        p.edit().putInt(K_SORT, s).apply();
    }

    /**
     * The graded stories read to the end ({@link StoryProgress#key}: "de:A1:Mein Tag") and the conversations gone through
     * ({@link Dialogues#readKey}: "de:talk:doctor-appointment").
     */
    java.util.Set<String> storiesRead() {
        return new java.util.HashSet<>(p.getStringSet("storiesRead", new java.util.HashSet<>()));
    }

    void setStoryRead(String key) {
        java.util.Set<String> s = storiesRead();
        if (s.add(key)) learned(p.edit().putStringSet("storiesRead", s));
    }

    /** The story or conversation read to its end last in {@code l}: its day ({@link Progress#day}) and key, "20321|A1:Mein Tag"; "" none. */
    String lastText(Lang l) {
        return p.getString(K_LAST_TEXT + l.code, "");
    }

    /** A story ({@link Stories.Story#key}) or a conversation (its id) was read to its end: Learn's "Read" is done today. */
    void setLastText(Lang l, String id, long now) {
        p.edit().putString(K_LAST_TEXT + l.code, Progress.day(now) + "|" + id).apply();
    }

    /** Whether a story shows each sentence's translation under it (else a tap on the sentence shows it). */
    boolean storyTranslations() {
        return p.getBoolean("storyTranslations", false);
    }

    void setStoryTranslations(boolean on) {
        p.edit().putBoolean("storyTranslations", on).apply();
    }

    /**
     * Saves what was learned and is kept in the settings. Unlike the data files a failed write here (a full storage) says
     * nothing: asked again in the background (a commit with nothing new writes what is still waiting, and says whether it is
     * on the disk), so the bar "not being saved" tells it too.
     */
    private void learned(SharedPreferences.Editor e) {
        e.apply();
        FileStore.saved("settings", () -> p.edit().commit());
    }

    /** Where the learner is in each story ({@link StoryProgress}). */
    StoryProgress storyProgress() {
        return StoryProgress.read(p.getString("storyProgress", ""));
    }

    void setStoryProgress(StoryProgress sp) {
        learned(p.edit().putString("storyProgress", sp.write()));
    }

    /** The best score of each conversation, role and language played ({@link DialogueBest}). */
    DialogueBest dialogueBest() {
        return DialogueBest.read(p.getString("dialogueBest", ""));
    }

    void setDialogueBest(DialogueBest d) {
        learned(p.edit().putString("dialogueBest", d.write()));
    }

    /** The best result of each part of the exam practice ({@link ExamResults}). */
    ExamResults examResults() {
        return ExamResults.read(p.getString("examResults", ""));
    }

    void setExamResults(ExamResults r) {
        learned(p.edit().putString("examResults", r.write()));
    }

    /**
     * The word of the day's picture found today (see {@link WordOfDay#pictureRecord}). Not in the app's own
     * backup file: it is only for today.
     */
    String dailyPicture() {
        return p.getString(K_DAILY_PICTURE, "");
    }

    void setDailyPicture(String record) {
        p.edit().putString(K_DAILY_PICTURE, record).apply();
    }

    /** Today's word of the day (see {@link WordOfDay#dayRecord}), so it stays the same all day. */
    String dailyWord() {
        return p.getString(K_DAILY_WORD, "");
    }

    /** Keeps today's word; the word it replaces is kept as yesterday's when it was the day before's. */
    void setDailyWord(String record) {
        String prev = DayMemory.previous(p.getString(K_DAILY_WORD, ""), record);
        SharedPreferences.Editor e = p.edit().putString(K_DAILY_WORD, record);
        if (prev != null) e.putString(K_DAILY_PREV, prev);
        e.apply();
    }

    /** Yesterday's word of the day as kept ({@link DayMemory#yesterday}), or "". */
    String dailyPrevious() {
        return p.getString(K_DAILY_PREV, "");
    }

    /** The word-of-the-day card ("day|lang|word") whose meaning was shown: it stays shown for the day. */
    String dailyShown() {
        return p.getString(K_DAILY_SHOWN, "");
    }

    void setDailyShown(String cardKey) {
        p.edit().putString(K_DAILY_SHOWN, cardKey).apply();
    }

    /** The word-of-the-day card ("day|lang|word") opened in full from its one-line form: it stays open for the day. */
    String dailyOpen() {
        return p.getString(K_DAILY_OPEN, "");
    }

    void setDailyOpen(String cardKey) {
        p.edit().putString(K_DAILY_OPEN, cardKey).apply();
    }

    /** Whether a looked-up word's picture is looked for on the internet (on by default). */
    boolean wordPictures() {
        return p.getBoolean(K_WORD_PICTURES, true);
    }

    void setWordPictures(boolean b) {
        p.edit().putBoolean(K_WORD_PICTURES, b).apply();
    }

    /** "To do today" on the first page. */
    boolean todayCard() {
        return p.getBoolean(K_TODAY_CARD, true);
    }

    void setTodayCard(boolean b) {
        p.edit().putBoolean(K_TODAY_CARD, b).apply();
    }

    /** Whether the word of the day's card looks for a picture of the word on the internet (on by default). */
    boolean dailyPictures() {
        return p.getBoolean(K_DAILY_PICTURES, true);
    }

    void setDailyPictures(boolean b) {
        p.edit().putBoolean(K_DAILY_PICTURES, b).apply();
    }

    /** How each group of sound pairs went, answers right of answers given ({@link SoundPairs.Stats}). */
    SoundPairs.Stats soundStats() {
        return SoundPairs.Stats.read(p.getString("soundStats", ""));
    }

    void setSoundStats(SoundPairs.Stats s) {
        learned(p.edit().putString("soundStats", s.write()));
    }

    /** The text size of a story being read: an index of {@link #STORY_SIZES}. */
    static final float[] STORY_SIZES = Backup.STORY_SIZES;

    int storyTextSize() {
        int i = p.getInt("storyTextSize", 1);
        return i >= 0 && i < STORY_SIZES.length ? i : 1;
    }

    void setStoryTextSize(int i) {
        p.edit().putInt("storyTextSize", i).apply();
    }

    /** New words a week the learner wants to save (one of {@link WeekGoal#GOALS}; 0 = no goal). */
    int weekGoal() {
        return WeekGoal.inEffect(p.contains(WeekGoal.KEY) ? (Integer) p.getInt(WeekGoal.KEY, 0) : null, p.getBoolean(WeekGoal.NONE, false));
    }

    /**
     * Sets the goal from this week on ({@code monday}: this week's): the weeks before keep the goal they had,
     * so last week is judged by last week's goal.
     */
    void setWeekGoal(int goal, long monday) {
        android.content.SharedPreferences.Editor e = p.edit();
        if (p.getLong("weekGoalSince", 0) != monday) {
            e.putInt("weekGoalPrev", weekGoal());
            e.putLong("weekGoalSince", monday);
        }
        e.putInt("weekGoal", goal).apply();
    }

    /** The goal of the week of {@code monday}: the goal before the last change for a week before it. */
    int weekGoalFor(long monday) {
        if (monday >= p.getLong("weekGoalSince", 0)) return weekGoal();
        int g = p.getInt("weekGoalPrev", 20);
        return Backup.settingOk("weekGoal", g) ? g : 20;
    }

    /** The Monday (day number) of the week whose first reminder already showed last week's report. */
    long weekReported() {
        return p.getLong("weekReported", 0);
    }

    void setWeekReported(long monday) {
        p.edit().putLong("weekReported", monday).apply();
    }

    /**
     * Grammar lessons opened before 1.27 (their ids). Only read now: since 1.27 the lessons' progress is in
     * {@link GrammarProgress}, and this list is what the one-time migration counts as done (nothing is added
     * to it any more, so a lost progress file does not turn every lesson opened since into a done one).
     */
    java.util.Set<String> readLessons() {
        return new java.util.HashSet<>(p.getStringSet("readLessons", new java.util.HashSet<>()));
    }

    /** Daily reminder for the lesson: minutes after midnight, or -1 (off). */
    int reminder() {
        return p.getInt("reminder", -1);
    }

    void setReminder(int minutes) {
        p.edit().putInt("reminder", minutes).apply();
    }

    /** The learner's level in a language ("A2"), used to pick new words from a text. */
    String myLevel(Lang l) {
        return p.getString(K_MY_LEVEL + l.code, "A2");
    }

    void setMyLevel(Lang l, String level) {
        p.edit().putString(K_MY_LEVEL + l.code, level).remove(K_START_LEVEL + l.code).apply();
    }

    /** A new learner's level until they say it: the first one. Only when none is set. */
    void startLevel(Lang l, String level) {
        if (!p.contains(K_MY_LEVEL + l.code)) p.edit().putString(K_MY_LEVEL + l.code, level).putBoolean(K_START_LEVEL + l.code, true).apply();
    }

    /**
     * The learner's level and Learn's level were joined into one ({@link Profile#level}); before that, a plan
     * already started kept its own level. Kept on this phone only (a backup has both levels as they were).
     */
    boolean levelJoined(Lang l) {
        return p.getBoolean("levelJoined" + l.code, false);
    }

    void setLevelJoined(Lang l) {
        p.edit().putBoolean("levelJoined" + l.code, true).apply();
    }

    /** The day (GrammarProgress day number) the weak words of {@code l} were last drilled to the end, or -1. */
    long weakDrillDay(Lang l) {
        return p.getLong("weakDrillDay" + l.code, -1);
    }

    void setWeakDrillDay(Lang l, long day) {
        p.edit().putLong("weakDrillDay" + l.code, day).apply();
    }

    /** The day (as {@link GrammarProgress#dayKey}) of the last review lesson of Learn's plan in {@code l}, -1: none. */
    long reviewLessonDay(Lang l) {
        return p.getLong("reviewLessonDay" + l.code, -1);
    }

    void setReviewLessonDay(Lang l, long day) {
        p.edit().putLong("reviewLessonDay" + l.code, day).apply();
    }

    /** "My class": the Lektion opened last, 0 when none was opened yet. */
    int classLektion() {
        int n = p.getInt(K_CLASS_LEKTION, 0);
        return Backup.settingOk(K_CLASS_LEKTION, n) ? n : 0;
    }

    void setClassLektion(int n) {
        if (Backup.settingOk(K_CLASS_LEKTION, n)) p.edit().putInt(K_CLASS_LEKTION, n).apply();
    }

    /** "My class": the can-do lines the learner ticked, each "Lektion:English line". */
    java.util.Set<String> classCan() {
        return new java.util.HashSet<>(p.getStringSet(K_CLASS_CAN, new java.util.HashSet<>()));
    }

    void setClassCan(String key, boolean done) {
        java.util.Set<String> s = classCan();
        if (done ? s.add(key) : s.remove(key)) learned(p.edit().putStringSet(K_CLASS_CAN, s));
    }

    /** "My class": the notes the learner ticked as known, by {@link ClassPlan#noteKey}. */
    java.util.Set<String> classNotes() {
        return new java.util.HashSet<>(p.getStringSet(K_CLASS_NOTES, new java.util.HashSet<>()));
    }

    void setClassNote(String key, boolean known) {
        java.util.Set<String> s = classNotes();
        if (known ? s.add(key) : s.remove(key)) learned(p.edit().putStringSet(K_CLASS_NOTES, s));
    }

    /** "My class": the words answered right, or wrong, in its drills last ({@link ClassWords#answer}). */
    java.util.Set<String> classDrill(boolean right) {
        return new java.util.HashSet<>(p.getStringSet(right ? K_CLASS_RIGHT : K_CLASS_WRONG, new java.util.HashSet<>()));
    }

    void setClassDrill(String answer, boolean right) {
        java.util.Set<String> in = classDrill(right), out = classDrill(!right);
        boolean changed = in.add(answer);
        changed |= out.remove(answer);
        if (changed) learned(p.edit().putStringSet(right ? K_CLASS_RIGHT : K_CLASS_WRONG, in)
                .putStringSet(right ? K_CLASS_WRONG : K_CLASS_RIGHT, out));
    }

    /** "My class": the learner's own saved words that came there ({@link ClassWords#adopt}). */
    java.util.Set<String> classCame() {
        return new java.util.HashSet<>(p.getStringSet(K_CLASS_CAME, new java.util.HashSet<>()));
    }

    void addClassCame(java.util.Set<String> keys) {
        java.util.Set<String> s = classCame();
        if (s.addAll(keys)) p.edit().putStringSet(K_CLASS_CAME, s).apply();
    }

    /** Whether Home shows the "My class" card (once a Lektion was opened); hidden from the card itself. */
    boolean classCard() {
        return p.getBoolean(K_CLASS_CARD, true);
    }

    void setClassCard(boolean shown) {
        p.edit().putBoolean(K_CLASS_CARD, shown).apply();
    }

    /** Language of the listening practice. */
    Lang dictationLang() {
        return Lang.EN.code.equals(p.getString(K_DICTATION, "de")) ? Lang.EN : Lang.DE;
    }

    void setDictationLang(Lang l) {
        p.edit().putString(K_DICTATION, l.code).apply();
    }

    // ------------------------------------------------------------------ backup

    /** All settings as "key" → "b:true" / "i:2" / "l:5" / "f:1.0" / "s:text" (without this phone's own state). */
    java.util.Map<String, String> exportSettings() {
        keepAutoMode();
        java.util.Map<String, String> out = settings();
        // also a level never chosen: a new phone starts at another one; marked, so that it never replaces a chosen one
        for (Lang l : Profile.LEARNABLE) if (!out.containsKey(K_MY_LEVEL + l.code)) {
            out.put(K_MY_LEVEL + l.code, "s:" + myLevel(l));
            out.put(K_START_LEVEL + l.code, "b:true");
        }
        return out;
    }

    /** The learning data that lives in other small files: its name in a backup ↔ the file and the name there. */
    private static final String[][] EXTRA = {
            {RestoreRules.PLURAL_MISSED, PluralActivity.PREFS, PluralActivity.MISSED},
            {RestoreRules.PLACEMENT + "de", PlacementActivity.PREFS, "de"}, {RestoreRules.PLACEMENT + "en", PlacementActivity.PREFS, "en"},
            {RestoreRules.PLACEMENT_ASKED + "de", PlacementActivity.PREFS, PlacementActivity.ASKED + "de"},
            {RestoreRules.PLACEMENT_ASKED + "en", PlacementActivity.PREFS, PlacementActivity.ASKED + "en"}};

    private SharedPreferences file(String name) {
        return app.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    /** The settings chosen on this phone, as in a backup ({@link #exportSettings}); one never made is not there. */
    private java.util.Map<String, String> settings() {
        java.util.Map<String, String> out = new java.util.TreeMap<>();
        for (String[] x : EXTRA) {
            Object v = file(x[1]).getAll().get(x[2]);
            if (v instanceof String && !((String) v).isEmpty()) out.put(x[0], "s:" + v);
        }
        for (java.util.Map.Entry<String, ?> e : p.getAll().entrySet()) {
            Object v = e.getValue();
            if (LOCAL.contains(e.getKey()) || v == null) continue;
            if (v instanceof Boolean) out.put(e.getKey(), "b:" + v);
            else if (v instanceof Integer) out.put(e.getKey(), "i:" + v);
            else if (v instanceof Long) out.put(e.getKey(), "l:" + v);
            else if (v instanceof Float) out.put(e.getKey(), "f:" + v);
            else if (v instanceof String) out.put(e.getKey(), "s:" + v);
            else if (v instanceof java.util.Set) out.put(e.getKey(), RestoreRules.set((java.util.Set<?>) v));   // the grammar lessons read
        }
        return out;
    }

    /**
     * The kind of each setting the app reads ('b' yes/no, 'i' number, 's' text, 'S' set of texts); a setting
     * of another kind in a backup (a damaged or edited file) would make every start of the app fail.
     */
    static char kind(String key) {
        switch (key) {
            case K_SAVE_HISTORY: case K_AUTO_UPD: case K_MEANING_FIRST: case K_REVIEW_RECENT: case K_HAPTICS:
            case K_ONBOARDED: case "storyTranslations": case "offlineWifiOnly": case K_FAMILY_OPEN:
            case K_AUTO_FAILED: case K_AUTO_TOLD: case K_DAILY_PICTURES: case K_WORD_PICTURES: case K_CLASS_CARD: case K_TODAY_CARD: case K_KEEP_ANSWERS:
                return 'b';
            case K_THEME: case K_STYLE: case K_SERVICE: case K_SCALE: case K_WIDGET_THEME: case K_WIDGET_OPENS: case K_SORT: case "reminder":
            case "weekGoal": case "storyTextSize": case "reviewMode": case K_AUTO: case K_AUTO_MODE: case K_CLASS_LEKTION:
                return 'i';
            case K_AUTO_LAST: case K_AUTO_CHECKED:
                return 'l';
            case K_VOICE: case K_EXPLAIN: case K_GRAMMAR_LANG: case K_DICTATION: case K_SHOWN: case K_LEARNING:
            case RestoreRules.PLURAL_MISSED:
            case "storyProgress": case "dialogueBest": case "examResults": case "soundStats": case "reviewScope": case K_AUTO_TREE: case K_AUTO_HASH: case K_AUTO_KEPT: case K_AUTO_LAST_NAME:
                return 's';
            case "readLessons": case "storiesRead": case K_CLASS_CAN: case K_CLASS_NOTES: case K_CLASS_RIGHT: case K_CLASS_WRONG: case K_CLASS_CAME:
                return 'S';
            default:
                return key.startsWith(K_MY_LEVEL) || key.startsWith(RestoreRules.PLACEMENT) ? 's' : 0;
        }
    }

    /**
     * Restores settings written by {@link #exportSettings}: only what was not chosen on this phone, the learning records
     * joined ({@link RestoreRules}). {@code courseJson}: the backup's learning plan, or null. Unknown or damaged values are
     * skipped.
     */
    void importSettings(java.util.Map<String, String> in, String courseJson) {
        keepAutoMode();
        // this phone's level and Learn's are one before they are compared with the backup's
        for (Lang l : Profile.LEARNABLE) Profile.level(app, l);
        java.util.Map<String, String> theirs = new java.util.TreeMap<>(in);
        theirs.keySet().removeAll(LOCAL);
        WeekGoal.fromBackup(theirs);
        java.util.Map<String, SharedPreferences.Editor> files = new java.util.TreeMap<>();
        files.put(FILE, p.edit());
        for (java.util.Map.Entry<String, String> e : RestoreRules.changes(settings(), theirs, courseJson, Store::kind).entrySet()) {
            String file = FILE, key = e.getKey(), x = e.getValue().substring(2);
            for (String[] extra : EXTRA) if (extra[0].equals(key)) {
                file = extra[1];
                key = extra[2];
                break;
            }
            SharedPreferences.Editor ed = files.computeIfAbsent(file, f -> file(f).edit());
            switch (e.getValue().charAt(0)) {
                case 'b': ed.putBoolean(key, Boolean.parseBoolean(x)); break;
                case 'i': ed.putInt(key, Integer.parseInt(x)); break;
                case 's': ed.putString(key, x); break;
                default: ed.putStringSet(key, RestoreRules.set(e.getValue()));
            }
        }
        for (SharedPreferences.Editor ed : files.values()) ed.apply();
        FileStore.saved("settings", () -> p.edit().commit());
        auto().edit().remove(K_AUTO_MOVE_TOLD).apply();
    }

    // ------------------------------------------------------------------ automatic backup (this phone only)

    private SharedPreferences auto() {
        return app.getSharedPreferences(AUTO_FILE, Context.MODE_PRIVATE);
    }

    /** {@link AutoBackup#OFF}, {@link AutoBackup#WEEKLY} or {@link AutoBackup#DAILY}. */
    int autoBackup() {
        int m = auto().getInt(K_AUTO, AutoBackup.OFF);
        return Backup.settingOk(K_AUTO, m) ? m : AutoBackup.OFF;
    }

    void setAutoBackup(int mode) {
        auto().edit().putInt(K_AUTO, mode).apply();
        p.edit().putInt(K_AUTO_MODE, mode).apply();
    }

    /** The mode set before 2.08 is not in the settings yet: written there, so that it travels ({@link #K_AUTO_MODE}). */
    void keepAutoMode() {
        int m = autoBackup();
        if (m != AutoBackup.OFF && p.getInt(K_AUTO_MODE, AutoBackup.OFF) != m) p.edit().putInt(K_AUTO_MODE, m).apply();
    }

    /**
     * Automatic backup was on where this data comes from (a restored backup, the old phone) and is off here, as the folder
     * could not come along. Until the learner chooses on this phone.
     */
    boolean autoBackupWasOn() {
        int m = p.getInt(K_AUTO_MODE, AutoBackup.OFF);
        return m != AutoBackup.OFF && Backup.settingOk(K_AUTO_MODE, m) && autoBackup() == AutoBackup.OFF;
    }

    /** How often, on the phone before ({@link #autoBackupWasOn}): kept when the folder is chosen. */
    int autoBackupWish() {
        int m = p.getInt(K_AUTO_MODE, AutoBackup.OFF);
        return m == AutoBackup.DAILY ? m : AutoBackup.WEEKLY;
    }

    /** True once after a move or a restore that left automatic backup off: said where backup is shown. */
    boolean takeAutoBackupMove() {
        if (!autoBackupWasOn() || auto().getBoolean(K_AUTO_MOVE_TOLD, false)) return false;
        auto().edit().putBoolean(K_AUTO_MOVE_TOLD, true).apply();
        return true;
    }

    /**
     * This install's letters in the names of its automatic backups ({@link AutoBackup#name}), made once. They stay on this
     * phone: the file they are in goes into no backup, so two phones never have the same.
     */
    String autoBackupId() {
        synchronized (AUTO_LOCK) {
            SharedPreferences a = auto();
            String id = a.getString(K_AUTO_ID, null);
            if (AutoBackup.idOk(id)) return id;
            id = AutoBackup.newId(new java.security.SecureRandom());
            SharedPreferences.Editor e = a.edit().putString(K_AUTO_ID, id);
            // the last one from before 2.08 is known to be this phone's: it may go when it is one of the oldest
            String last = a.getString(K_AUTO_LAST_NAME, null);
            if (AutoBackup.own(last)) e.putString(K_AUTO_OLD, last);
            e.commit();
            return id;
        }
    }

    /** The backups named before 2.08 that this phone wrote, as far as it is known. */
    List<String> autoBackupOld() {
        return AutoBackup.split(auto().getString(K_AUTO_OLD, ""));
    }

    /** The chosen folder (a document tree Uri), or null. */
    String autoBackupTree() {
        return auto().getString(K_AUTO_TREE, null);
    }

    /**
     * A new folder: what was said about the old one (last time, failure) no longer holds. The backups kept from
     * before a damage stay kept: the same folder may be chosen again, and they are only the app's own names.
     */
    void setAutoBackupTree(String uri) {
        auto().edit().putString(K_AUTO_TREE, uri).remove(K_AUTO_LAST).remove(K_AUTO_LAST_NAME).remove(K_AUTO_HASH).remove(K_AUTO_CHECKED)
                .remove(K_AUTO_LEFT).remove(K_AUTO_AT_END).putBoolean(K_AUTO_FAILED, false).apply();
    }

    /** When the last automatic backup was written (0: never). */
    long autoBackupLast() {
        return auto().getLong(K_AUTO_LAST, 0);
    }

    String autoBackupHash() {
        return auto().getString(K_AUTO_HASH, null);
    }

    /** When the data was last found unchanged, or the last try failed (not tried again for some hours). */
    long autoBackupChecked() {
        return auto().getLong(K_AUTO_CHECKED, 0);
    }

    void setAutoBackupChecked(long t) {
        auto().edit().putLong(K_AUTO_CHECKED, t).commit();
    }

    /** The last try failed (the folder deleted, the permission taken back, storage full). */
    boolean autoBackupFailed() {
        return auto().getBoolean(K_AUTO_FAILED, false);
    }

    /**
     * A data file was found damaged: the last automatic backup before it ({@link AutoBackup#name} of its time)
     * is kept in the folder from now on and offered first for a restore (later ones hold the emptied data). The
     * ones kept at earlier damages stay too (up to {@link AutoBackup#MAX_KEPT}): which one is whole is not known.
     */
    void keepAutoBackupBeforeDamage() {
        synchronized (AUTO_LOCK) {
            keepBeforeDamage();
        }
    }

    private static final Object AUTO_LOCK = new Object();

    private void keepBeforeDamage() {
        SharedPreferences a = auto();
        long last = a.getLong(K_AUTO_LAST, 0);
        String name = a.getString(K_AUTO_LAST_NAME, null);        // the name it was written under
        if (last <= 0 || name == null) return;
        a.edit().putString(K_AUTO_KEPT, AutoBackup.keepAlso(a.getString(K_AUTO_KEPT, ""), name)).commit();
    }

    /** The automatic backups kept since damages ({@link #keepAutoBackupBeforeDamage}), the newest last. */
    List<String> autoBackupKept() {
        return AutoBackup.split(auto().getString(K_AUTO_KEPT, ""));
    }

    /** {@code atEnd}: made when the app was left; {@code left}: the reader's texts that did not fit into it. */
    void autoBackupWritten(long now, String hash, String name, boolean atEnd, List<String> left) {
        auto().edit().putLong(K_AUTO_LAST, now).putString(K_AUTO_LAST_NAME, name).putString(K_AUTO_HASH, hash).remove(K_AUTO_CHECKED)
                .putBoolean(K_AUTO_AT_END, atEnd).putString(K_AUTO_LEFT, String.join("\n", left)).putBoolean(K_AUTO_FAILED, false).commit();
    }

    /** The last automatic backup was made at the end of a session, not at its start. */
    boolean autoBackupAtEnd() {
        return auto().getBoolean(K_AUTO_AT_END, false);
    }

    /** The reader's texts that are not in the last automatic backup (too big for it), by title. */
    List<String> autoBackupLeft() {
        String v = auto().getString(K_AUTO_LEFT, "");
        return v.isEmpty() ? new ArrayList<>() : java.util.Arrays.asList(v.split("\n"));
    }

    void autoBackupFailed(long now) {
        SharedPreferences.Editor e = auto().edit().putBoolean(K_AUTO_FAILED, true).putLong(K_AUTO_CHECKED, now);
        // told once per failure, not again at every retry while the folder stays broken
        if (!autoBackupFailed()) e.putBoolean(K_AUTO_TOLD, false);
        e.commit();
    }

    /** A failure not yet told on the main screens ({@link DataNotice}); told once it is closed there. */
    boolean autoBackupFailureToTell() {
        SharedPreferences a = auto();
        return a.getBoolean(K_AUTO_FAILED, false) && !a.getBoolean(K_AUTO_TOLD, false);
    }

    /** True once per failure: the main screens say it once ({@link DataNotice}); Settings says it always. */
    boolean takeAutoBackupFailure() {
        SharedPreferences a = auto();
        if (!a.getBoolean(K_AUTO_FAILED, false) || a.getBoolean(K_AUTO_TOLD, false)) return false;
        a.edit().putBoolean(K_AUTO_TOLD, true).apply();
        return true;
    }

    int theme() {
        int t = p.getInt(K_THEME, THEME_SYSTEM);
        return Backup.settingOk(K_THEME, t) ? t : THEME_SYSTEM;
    }

    void setTheme(int t) {
        p.edit().putInt(K_THEME, t).apply();
    }

    /**
     * The answers of looked-up words stay on the phone, apart from Recent ({@link AnswerDisk}). Until it is set, as "Save
     * looked-up words" is: who does not want a list of them does not get one unasked.
     */
    boolean keepAnswers() {
        return p.getBoolean(K_KEEP_ANSWERS, saveHistory());
    }

    void setKeepAnswers(boolean b) {
        p.edit().putBoolean(K_KEEP_ANSWERS, b).apply();
    }

    /** {@link #STYLE_CLASSIC}, {@link #STYLE_NOTEBOOK} (until another is chosen) or {@link #STYLE_COLOURS}. */
    int style() {
        int s = p.getInt(K_STYLE, STYLE_NOTEBOOK);
        return Backup.settingOk(K_STYLE, s) ? s : STYLE_NOTEBOOK;
    }

    void setStyle(int s) {
        p.edit().putInt(K_STYLE, s).apply();
    }

    /** The light/dark choice and the style together: a screen drawn with another look is made again. */
    int look() {
        return theme() + 3 * style();
    }

    int service() {
        int s = p.getInt(K_SERVICE, Services.GOOGLE);
        return s == Services.MYMEMORY ? s : Services.GOOGLE;
    }

    void setService(int s) {
        p.edit().putInt(K_SERVICE, s).apply();
    }

    boolean saveHistory() {
        return p.getBoolean(K_SAVE_HISTORY, true);
    }

    void setSaveHistory(boolean b) {
        p.edit().putBoolean(K_SAVE_HISTORY, b).apply();
    }

    boolean autoUpdate() {
        return p.getBoolean(K_AUTO_UPD, true);
    }

    void setAutoUpdate(boolean b) {
        p.edit().putBoolean(K_AUTO_UPD, b).apply();
    }

    /** The build the learner does not want ("Skip this version"), 0: none. */
    int updateSkipped() {
        return p.getInt(K_UPD_SKIPPED, 0);
    }

    void setUpdateSkipped(int code) {
        p.edit().putInt(K_UPD_SKIPPED, code).apply();
    }

    /** The build "Later" was said to, 0: none; and when. */
    int updateLater() {
        return p.getInt(K_UPD_LATER, 0);
    }

    long updateLaterAt() {
        return p.getLong(K_UPD_LATER_AT, 0);
    }

    void setUpdateLater(int code, long at) {
        p.edit().putInt(K_UPD_LATER, code).putLong(K_UPD_LATER_AT, at).apply();
    }

    long lastUpdateCheck() {
        return p.getLong(K_LAST_UPD, 0);
    }

    void setLastUpdateCheck(long t) {
        p.edit().putLong(K_LAST_UPD, t).apply();
    }

    /** Language the grammar lessons are explained in (Persian, English or German). */
    Lang explainLang() {
        Lang l = Lang.of(p.getString(K_EXPLAIN, "fa"));
        return l == null ? Lang.FA : l;
    }

    void setExplainLang(Lang l) {
        p.edit().putString(K_EXPLAIN, l.code).apply();
    }

    /** Which grammar the Grammar screen shows: German or English. */
    Lang grammarLang() {
        return Lang.EN.code.equals(p.getString(K_GRAMMAR_LANG, "de")) ? Lang.EN : Lang.DE;
    }

    void setGrammarLang(Lang l) {
        p.edit().putString(K_GRAMMAR_LANG, l.code).apply();
    }

    // ------------------------------------------------------------------ the learning profile

    /**
     * The language being learned (German or English): what Learn teaches, and where Grammar, Listen & write,
     * Check a sentence and the practices start. Earlier versions chose it in Learn only ({@link Course#learning}):
     * that choice is kept until the profile is set.
     */
    Lang learning() {
        String v = p.getString(K_LEARNING, null);
        if (v == null) {
            Lang l = course(app).learning == Lang.EN ? Lang.EN : Lang.DE;
            p.edit().putString(K_LEARNING, l.code).apply();     // the earlier choice, once
            Lexicon.setLearning(l);
            return l;
        }
        Lang l = Lang.EN.code.equals(v) ? Lang.EN : Lang.DE;
        Lexicon.setLearning(l);                                 // also after a backup was restored
        return l;
    }

    /** Sets the language being learned; the plan, the Grammar screen and Listen & write follow it. */
    void setLearning(Lang l) {
        Lang x = l == Lang.EN ? Lang.EN : Lang.DE;
        p.edit().putString(K_LEARNING, x.code).putString(K_GRAMMAR_LANG, x.code).putString(K_DICTATION, x.code).apply();
        Lexicon.setLearning(x);
        Course c = course(app);
        if (c.learning != x) {
            c.learning = x;
            c.save();
        }
    }
}
