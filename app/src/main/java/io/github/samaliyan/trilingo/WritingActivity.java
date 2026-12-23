package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.util.Collections;
import java.util.List;

/**
 * Writing practice for exams: a list of tasks (an email to a friend, a formal letter, an opinion, a short note)
 * in the language being learned, by level; and one task: its situation, the points to write about, useful
 * phrases, a place to write with a word counter and an optional timer, a check (the sentence check's mistakes,
 * the points probably covered, the letter's form and the length) and, once checked, a model text. The draft is
 * kept as it is typed ({@link WritingLog}).
 */
public final class WritingActivity extends Activity {
    private UndoBar undoBar;
    /** The id of the task to open; none: the list. */
    static final String EXTRA_TASK = "task";

    private Ui ui;
    private Page page;
    private Store store;
    private WritingLog log;
    /** The list's language (German or English); kept when the screen turns. */
    private Lang lang;

    // the task screen
    private WritingTasks.Task task;
    private EditText text;
    private TextView counter, timerView, modelButton;
    private LinearLayout results, model;
    private int generation;
    private String checked;
    /** The text checked before the screen turned: checked again once the task is shown, so the results stay. */
    private String recheck;
    /** The online check for {@code checked} is under way or done (a second tap on Check then does nothing). */
    private boolean checking;
    /** The writer's own ticks at the points: 0 none, 1 written about, 2 not; they stay when the text is checked again. */
    private int[] own;
    /** The text those ticks were set for. */
    private String ownText;
    static final int MAX_TEXT = 20_000;
    /** When the timer ends (SystemClock.elapsedRealtime), 0 when it is not running. */
    private long timerEnd;
    private boolean timeUpShown, modelShown;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private final Runnable saveDraft = this::saveDraft;

    // ------------------------------------------------------------------ the tasks (read once per process)

    private static List<WritingTasks.Task> all;
    private static boolean reading;
    private static final List<Runnable> WAITING = new java.util.ArrayList<>();

    /** Reads writing.txt in the background once; {@code done} runs on the main thread when the tasks are there. */
    private static void load(Activity a, Runnable done) {
        synchronized (WritingActivity.class) {
            if (all == null) {
                WAITING.add(done);
                if (reading) return;
                reading = true;
                android.content.res.AssetManager am = a.getApplicationContext().getAssets();
                new Thread(() -> {
                    List<WritingTasks.Task> got = Collections.emptyList();
                    try (InputStream in = am.open("writing.txt")) {
                        got = WritingTasks.read(in).tasks;
                    } catch (java.io.IOException | RuntimeException ignored) {
                        // none: the screen says there are no tasks
                    }
                    List<Runnable> run;
                    synchronized (WritingActivity.class) {
                        all = got;
                        reading = false;
                        run = new java.util.ArrayList<>(WAITING);
                        WAITING.clear();
                    }
                    Handler main = new Handler(Looper.getMainLooper());
                    for (Runnable r : run) main.post(r);
                }, "writing").start();
                return;
            }
        }
        done.run();
    }

    // ------------------------------------------------------------------ screen

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        log = Store.writing(this);
        lang = store.learning() == Lang.EN ? Lang.EN : Lang.DE;
        if (saved != null && Lang.of(saved.getString("lang")) != null) lang = Lang.of(saved.getString("lang"));
        if (saved != null) {
            timerEnd = saved.getLong("timerEnd");
            timeUpShown = saved.getBoolean("timeUp");
            modelShown = saved.getBoolean("model");
            recheck = saved.getString("checked");
            own = saved.getIntArray("ticks");
            ownText = saved.getString("checked");
        }
        page = new Page(this, ui, getString(R.string.writing_title));
        undoBar = new UndoBar(this, ui, page.root);    // "Removed from review · Undo" after a star is tapped off
        String id = getIntent().getStringExtra(EXTRA_TASK);
        load(this, () -> {
            if (isFinishing() || isDestroyed()) return;
            if (id == null) showList();
            else showTask(id);
        });
        Net.start(this);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("lang", lang.code);
        out.putLong("timerEnd", timerEnd);
        out.putBoolean("timeUp", timeUpShown);
        out.putBoolean("model", modelShown);
        // the text checked (or being checked): its results would be lost with the screen
        if (checked != null) out.putString("checked", checked);
        else if (recheck != null) out.putString("checked", recheck);
        if (own != null) out.putIntArray("ticks", own);
    }

    @Override protected void onResume() {
        super.onResume();
        // back from a task: its "done" mark shows in the list
        if (task == null && all != null && getIntent().getStringExtra(EXTRA_TASK) == null) showList();
        if (timerEnd > 0) tick();
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        if (task != null) saveDraft();
    }

    @Override protected void onDestroy() {
        if (undoBar != null) undoBar.hide();
        handler.removeCallbacksAndMessages(null);
        generation++;
        super.onDestroy();
    }

    // ------------------------------------------------------------------ the list

    private void showList() {
        LinearLayout c = page.content;
        c.removeAllViews();
        // German and English (the language chosen is kept for the screen)
        LinearLayout chips = new LinearLayout(this);
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            boolean on = l == lang;
            TextView t = ui.text(14, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            t.setText(l.label);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(48));
            t.setSelected(on);
            t.setBackground(ui.ripple(on ? ui.round(ui.accent, 20) : ui.outline(ui.surface, ui.line, 20), 20));
            t.setOnClickListener(v -> {
                lang = l;
                showList();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (l == Lang.EN) lp.leftMargin = ui.dp(8);
            chips.addView(t, lp);
        }
        c.addView(chips, Page.full(ui.dp(4), ui.dp(8)));
        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(R.string.writing_intro);
        intro.setLineSpacing(0, 1.2f);
        c.addView(intro, Page.full(0, ui.dp(8)));

        List<WritingTasks.Task> tasks = WritingTasks.of(all, lang);
        if (tasks.isEmpty()) {
            TextView none = ui.text(16, ui.text, Ui.MEDIUM);
            none.setText(R.string.writing_none);
            c.addView(none, Page.full(ui.dp(24), 0));
            return;
        }
        String level = null;
        LinearLayout group = null;
        for (WritingTasks.Task t : tasks) {
            if (!t.level.equals(level)) {
                level = t.level;
                TextView h = ui.text(13, ui.sub, Ui.MEDIUM);
                h.setText(level);
                Ui.heading(h);
                h.setPadding(ui.dp(6), ui.dp(16), 0, ui.dp(6));
                c.addView(h);
                group = new LinearLayout(this);
                group.setOrientation(LinearLayout.VERTICAL);
                group.setBackground(ui.round(ui.surface, 18));
                c.addView(group, Page.full());
            }
            group.addView(taskRow(t));
        }
    }

    private View taskRow(WritingTasks.Task t) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        row.setMinimumHeight(ui.dp(56));
        row.setBackground(ui.ripple(null, 18));
        TextView title = ui.text(16, ui.text, Ui.MEDIUM);
        boolean done = log.done(t.id);
        title.setText(done ? getString(R.string.writing_done_title, t.title) : t.title);
        row.addView(title);
        TextView sub = ui.text(13, ui.sub, Ui.REGULAR);
        sub.setText(getString(R.string.writing_row, kindName(t.kind), t.minWords, t.minutes) + "  ·  " + t.titleFa);
        Ui.bidi(sub);
        sub.setPadding(0, ui.dp(3), 0, 0);
        row.addView(sub);
        row.setContentDescription(android.text.TextUtils.concat(Ui.in(t.lang, t.title), ", " + kindName(t.kind)
                + (done ? ", " + getString(R.string.writing_done) : "")));
        row.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, WritingActivity.class).putExtra(EXTRA_TASK, t.id))));
        return row;
    }

    private String kindName(String kind) {
        switch (kind) {
            case WritingTasks.FORMAL: return getString(R.string.writing_kind_formal);
            case WritingTasks.OPINION: return getString(R.string.writing_kind_opinion);
            case WritingTasks.MESSAGE: return getString(R.string.writing_kind_message);
            default: return getString(R.string.writing_kind_informal);
        }
    }

    // ------------------------------------------------------------------ one task

    private void showTask(String id) {
        for (WritingTasks.Task t : all) if (t.id.equals(id)) task = t;
        if (task == null) {
            finish();
            return;
        }
        page.title.setText(task.title);
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView meta = ui.text(13, ui.sub, Ui.MEDIUM);
        meta.setText(getString(R.string.writing_meta, task.level, kindName(task.kind), task.minWords, task.maxWords(), task.minutes));
        c.addView(meta, Page.full(ui.dp(4), ui.dp(8)));

        // the situation
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        TextView situation = ui.text(16, ui.text, Ui.REGULAR);
        situation.setText(task.situation);
        situation.setLineSpacing(0, 1.25f);
        GrammarViews.direction(situation, task.lang);
        card.addView(situation);
        TextView pointsHead = ui.text(14, ui.text, Ui.MEDIUM);
        pointsHead.setText(R.string.writing_points);
        pointsHead.setPadding(0, ui.dp(12), 0, ui.dp(2));
        card.addView(pointsHead);
        for (WritingTasks.Point p : task.points) {
            TextView t = ui.text(15, ui.text, Ui.REGULAR);
            t.setText("•  " + p.text);
            GrammarViews.direction(t, task.lang);
            t.setPadding(0, ui.dp(6), 0, 0);
            card.addView(t);
            TextView fa = ui.text(14, ui.sub, Ui.REGULAR);
            fa.setText(p.fa);
            GrammarViews.direction(fa, Lang.FA);
            card.addView(fa);
        }
        c.addView(card, Page.full(0, ui.dp(10)));

        // useful phrases: closed, a tap opens them
        TextView phrasesHead = ui.text(15, ui.accent, Ui.MEDIUM);
        phrasesHead.setText(getString(R.string.writing_phrases_open));
        phrasesHead.setMinHeight(ui.dp(48));
        phrasesHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout phrases = new LinearLayout(this);
        phrases.setOrientation(LinearLayout.VERTICAL);
        phrases.setBackground(ui.round(ui.surface, 18));
        phrases.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(12));
        phrases.setVisibility(View.GONE);
        for (WritingTasks.Phrase p : task.phrases) {
            TextView t = ui.text(15, ui.text, Ui.MEDIUM);
            t.setText(p.text);
            GrammarViews.direction(t, task.lang);
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(ui.withSpeaker(t, p.text, task.lang), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            line.addView(saveButton(p), new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            phrases.addView(line, Page.full(ui.dp(6), 0));
            TextView fa = ui.text(14, ui.sub, Ui.REGULAR);
            fa.setText(task.lang == Lang.DE && !p.en.equals(p.text) ? p.fa + "\n" + p.en : p.fa);
            GrammarViews.direction(fa, Lang.FA);
            phrases.addView(fa);
        }
        phrasesHead.setOnClickListener(v -> {
            boolean open = phrases.getVisibility() != View.VISIBLE;
            phrases.setVisibility(open ? View.VISIBLE : View.GONE);
            phrasesHead.setText(getString(open ? R.string.writing_phrases_close : R.string.writing_phrases_open));
        });
        c.addView(phrasesHead, Page.full());
        c.addView(phrases, Page.full(0, ui.dp(10)));

        // the timer (optional; at the end it only says so)
        timerView = ui.pill(getString(R.string.writing_timer_start, task.minutes), false);
        timerView.setOnClickListener(v -> {
            if (timerEnd > 0) {
                timerEnd = 0;
                timeUpShown = false;
                handler.removeCallbacks(tick);
                timerView.setText(getString(R.string.writing_timer_start, task.minutes));
            } else {
                timerEnd = SystemClock.elapsedRealtime() + task.minutes * 60_000L;
                timeUpShown = false;
                tick();
            }
        });
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.gravity = Gravity.START;
        c.addView(timerView, tp);

        // the text
        text = new EditText(this);
        text.setId(R.id.writing_text);
        text.setHint(R.string.writing_hint);
        text.setHintTextColor(ui.sub);
        text.setTextColor(ui.text);
        ui.textSize(text, 17);
        text.setMinLines(8);
        text.setGravity(Gravity.TOP | Gravity.START);
        // no autocorrect: it would hide the learner's own mistakes (as on the Check screen)
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        text.setBackground(ui.outline(ui.surface, ui.fieldLine, 16));
        text.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        Ui.bidi(text);
        // a text of a few pages at most: the counter, the check and the saves go over all of it
        text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(MAX_TEXT)});
        // the draft as it was left (also after the screen turns: every key goes into the log at once)
        text.setText(log.draft(task.id));
        c.addView(new LetterKeys(this, ui, text, () -> task != null && task.lang == Lang.DE), Page.full(ui.dp(10), 0));
        c.addView(text, Page.full(ui.dp(10), 0));
        counter = ui.text(13, ui.sub, Ui.MEDIUM);
        counter.setPadding(ui.dp(6), ui.dp(6), 0, 0);
        c.addView(counter);
        count();
        text.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int start, int count, int after) { }

            @Override public void onTextChanged(CharSequence t, int start, int before, int count) { }

            @Override public void afterTextChanged(android.text.Editable e) {
                count();
                // kept as typed: saved a moment after the last key (and when the screen goes)
                log.setDraft(task.id, e.toString(), System.currentTimeMillis());
                handler.removeCallbacks(saveDraft);
                handler.postDelayed(saveDraft, 1500);
                // the results belong to the text as it was checked
                if (checked != null && Exercises.stale(e.toString(), checked)) {
                    checked = null;
                    checking = false;
                    generation++;
                    results.removeAllViews();
                }
            }
        });

        TextView check = ui.pill(getString(R.string.check), true);
        check.setOnClickListener(v -> check());
        c.addView(check, Page.full(ui.dp(12), 0));
        TextView privacy = ui.text(12, ui.sub, Ui.REGULAR);
        privacy.setText(R.string.writing_privacy);
        privacy.setGravity(Gravity.CENTER);
        c.addView(privacy, Page.full(ui.dp(6), 0));

        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        c.addView(results, Page.full(ui.dp(12), 0));

        // the model text: only after a check (a learner writes first)
        modelButton = ui.pill(getString(R.string.writing_model_show), false);
        modelButton.setOnClickListener(v -> {
            modelShown = !modelShown;
            showModel();
        });
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.topMargin = ui.dp(16);
        mp.gravity = Gravity.CENTER_HORIZONTAL;
        c.addView(modelButton, mp);
        model = new LinearLayout(this);
        model.setOrientation(LinearLayout.VERTICAL);
        c.addView(model, Page.full(ui.dp(8), ui.dp(24)));
        showModel();
        if (timerEnd > 0) tick();
        // back after the screen turned: the check that was shown (or under way) is run again for the same text
        String again = recheck;
        recheck = null;
        if (again != null && again.equals(text.getText().toString().trim())) check();
    }

    /**
     * A star that saves a useful phrase for Review, with its translation; again: taken off, with Undo (the card's
     * review progress comes back with it).
     */
    private android.widget.ImageButton saveButton(WritingTasks.Phrase p) {
        Notebook nb = Store.notebook(this);
        Lang l = task.lang;
        // the back of the card: the translation in the explanation language (the phrase's English for an English
        // speaker learning German), else the Persian
        String back = Profile.translationLang(store, l) == Lang.EN && !p.en.isEmpty() ? p.en : p.fa;
        boolean was = nb.isSaved(l, p.text);
        android.widget.ImageButton star = ui.iconButton(was ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent,
                getString(was ? R.string.unsave_sentence : R.string.save_sentence));
        star.setOnClickListener(v -> {
            boolean now = !nb.isSaved(l, p.text);
            if (now && !undoBar.takeBack(Notebook.Card.key(l, p.text))) {
                nb.save(l, p.text, back, "", System.currentTimeMillis());
                android.widget.Toast.makeText(this, R.string.saved_to_review, android.widget.Toast.LENGTH_SHORT).show();
            } else if (!now) {
                Notebook.Removed removed = nb.remove(l, p.text, System.currentTimeMillis());
                if (removed != null) undoBar.show(getString(R.string.sentence_unsaved), Notebook.Card.key(l, p.text), () -> {
                    if (isFinishing() || isDestroyed()) return;
                    nb.undoRemove(removed);
                    starState(star, nb.isSaved(l, p.text));
                });
            }
            starState(star, now);
        });
        return star;
    }

    private void starState(android.widget.ImageButton star, boolean saved) {
        star.setImageDrawable(Icons.of(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent));
        star.setContentDescription(getString(saved ? R.string.unsave_sentence : R.string.save_sentence));
    }

    private void count() {
        int n = WritingCheck.words(text.getText().toString());
        counter.setText(getResources().getQuantityString(R.plurals.writing_words, n, n, task.minWords, task.maxWords()));
        counter.setTextColor(n >= task.minWords && n <= task.maxWords() ? (ui.dark ? 0xFF4ADE80 : 0xFF15803D) : ui.sub);
    }

    private void saveDraft() {
        handler.removeCallbacks(saveDraft);
        if (task == null || text == null) return;
        log.setDraft(task.id, text.getText().toString(), System.currentTimeMillis());
        log.save();
    }

    private void tick() {
        handler.removeCallbacks(tick);
        if (timerEnd <= 0 || timerView == null) return;
        long left = timerEnd - SystemClock.elapsedRealtime();
        if (left <= 0) {
            timerView.setText(R.string.writing_time_up);
            if (!timeUpShown) {
                timeUpShown = true;
                android.widget.Toast.makeText(this, R.string.writing_time_up_toast, android.widget.Toast.LENGTH_LONG).show();
            }
            return;
        }
        long s = (left + 999) / 1000;
        timerView.setText(getString(R.string.writing_timer_left, s / 60, s % 60));
        handler.postDelayed(tick, 1000 - (left % 1000) + 5);
    }

    private void showModel() {
        boolean may = log.checked(task.id);
        modelButton.setVisibility(may ? View.VISIBLE : View.GONE);
        model.removeAllViews();
        if (!may && checked != null) {
            TextView wait = ui.text(13, ui.sub, Ui.REGULAR);
            wait.setText(getString(R.string.writing_model_wait, WritingCheck.wordsForModel(task)));
            wait.setGravity(Gravity.CENTER);
            model.addView(wait, Page.full());
        }
        if (!may || !modelShown) {
            modelButton.setText(R.string.writing_model_show);
            return;
        }
        modelButton.setText(R.string.writing_model_hide);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        TextView note = ui.text(13, ui.sub, Ui.MEDIUM);
        note.setText(R.string.writing_model_note);
        card.addView(note);
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        t.setText(task.model);
        t.setLineSpacing(0, 1.3f);
        t.setTextIsSelectable(true);
        GrammarViews.direction(t, task.lang);
        card.addView(t, Page.full(ui.dp(8), 0));
        model.addView(card);
    }

    private void check() {
        String s = text.getText().toString().trim();
        if (s.isEmpty() || checking && s.equals(checked)) return;
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(text.getWindowToken(), 0);
        saveDraft();
        int gen = ++generation;
        checked = s;
        checking = true;
        Lang l = task.lang;
        WritingTasks.Task t = task;
        results.removeAllViews();
        // what the app sees at once: the points and the form
        showWritingChecks(t, s);
        // the model text opens after the first check of a real try (whatever the network does)
        if (!log.checked(t.id)) {
            if (WritingCheck.words(s) >= WritingCheck.wordsForModel(t)) log.markChecked(t.id, System.currentTimeMillis());
            showModel();
        }
        log.save();
        View busy = SentenceCheck.busy(this, ui);
        LinearLayout mistakes = new LinearLayout(this);
        mistakes.setOrientation(LinearLayout.VERTICAL);
        TextView head = ui.text(16, ui.text, Ui.MEDIUM);
        head.setText(R.string.writing_language);
        Ui.heading(head);
        mistakes.addView(head, Page.full(ui.dp(16), ui.dp(6)));
        mistakes.addView(busy, Page.full());
        results.addView(mistakes, Page.full());
        android.content.Context app = getApplicationContext();
        Net.run(() -> SentenceCheck.run(app, s, l), (got, err) -> {
            if (gen != generation || isFinishing() || isDestroyed()) return;
            mistakes.removeView(busy);
            if (got == null) {
                checking = false;              // Check again may try once more
                SentenceCheck.note(this, ui, mistakes, getString(R.string.sentence_check_failed), ui.danger);
                Said.result(mistakes, getString(R.string.sentence_check_failed));
                return;
            }
            SentenceCheck.show(this, ui, mistakes, s, l, got, (i, r) -> {
                String now = text.getText().toString();
                String fixed = Exercises.applyFix(now, s, i.offset, i.length, r);
                if (fixed == null) return;                  // changed since (the results went then)
                text.setText(fixed);
                text.setSelection(Math.min(fixed.length(), Math.max(0, now.indexOf(s)) + i.offset + r.length()));
                check();
            }, () -> gen == generation);
            if (got.partial) checking = false;      // offline: Check again may try once more
            if (got.partial) SentenceCheck.note(this, ui, mistakes, SentenceCheck.why(this, got, R.string.writing_offline), ui.sub);
            Said.result(mistakes, SentenceCheck.said(this, l, got, R.string.writing_offline));
        });
    }

    /** The points probably written about, the letter's form and the length: each a line, ✓ or what to do. */
    private void showWritingChecks(WritingTasks.Task t, String s) {
        int green = ui.dark ? 0xFF4ADE80 : 0xFF15803D;
        TextView head = ui.text(16, ui.text, Ui.MEDIUM);
        head.setText(R.string.writing_points_found);
        Ui.heading(head);
        results.addView(head, Page.full(0, ui.dp(2)));
        TextView probably = ui.text(13, ui.sub, Ui.REGULAR);
        probably.setText(R.string.writing_points_probably);
        results.addView(probably, Page.full(0, ui.dp(4)));
        LinearLayout points = new LinearLayout(this);
        points.setOrientation(LinearLayout.VERTICAL);
        results.addView(points, Page.full());
        int gen = generation;
        // (a long text takes a moment: not on the main thread)
        Net.run(() -> WritingCheck.evidence(t, s), (found, err) -> {
            if (gen != generation || isFinishing() || isDestroyed()) return;
            showPoints(t, s, found == null ? new String[t.points.size()] : found, points);
        });
        // the useful phrases used
        if (!t.phrases.isEmpty()) {
            boolean[] used = WritingCheck.phrasesUsed(t, s);
            int n = 0;
            for (boolean u : used) if (u) n++;
            TextView ph = ui.text(16, ui.text, Ui.MEDIUM);
            Ui.heading(ph);
            ph.setText(getResources().getQuantityString(R.plurals.writing_phrases_used, t.phrases.size(), n, t.phrases.size()));
            results.addView(ph, Page.full(ui.dp(14), ui.dp(2)));
            for (int i = 0; i < used.length; i++) {
                if (!used[i]) continue;
                TextView line = ui.text(15, green, Ui.REGULAR);
                line.setText("✓  " + t.phrases.get(i).text);
                line.setContentDescription(Said.with(this, R.string.writing_phrase_used_desc, t.lang, t.phrases.get(i).text));
                GrammarViews.direction(line, t.lang);
                results.addView(line, Page.full(ui.dp(4), 0));
            }
            if (n < used.length) {
                TextView tip = ui.text(13, ui.sub, Ui.REGULAR);
                tip.setText(R.string.writing_phrases_tip);
                tip.setLineSpacing(0, 1.2f);
                results.addView(tip, Page.full(ui.dp(4), 0));
            }
        }
        TextView formHead = ui.text(16, ui.text, Ui.MEDIUM);
        formHead.setText(R.string.writing_form);
        Ui.heading(formHead);
        results.addView(formHead, Page.full(ui.dp(14), ui.dp(2)));
        for (WritingCheck.Check f : WritingCheck.form(t, s)) {
            // a greeting the app does not know may be right: a question, no mistake
            boolean ask = f.unknown != null || f.what.equals(WritingCheck.PAIR);
            TextView line = ui.text(15, f.ok ? green : ask ? ui.text : ui.danger, Ui.REGULAR);
            line.setText((f.ok ? "✓  " : ask ? "?  " : "✗  ") + formText(f));
            line.setContentDescription(formText(f));      // the words themselves, not "check mark" read first
            line.setLineSpacing(0, 1.2f);
            results.addView(line, Page.full(ui.dp(4), 0));
        }
    }

    /**
     * Each point with a tick to set or take off: set where the app found a sentence about it (shown under it), else a
     * question. The app sees about half of what learners write in their own words, so it never says "missing".
     */
    private void showPoints(WritingTasks.Task t, String s, String[] found, LinearLayout box) {
        int green = ui.dark ? 0xFF4ADE80 : 0xFF15803D;
        // (another text in its place: the ticks said something about the old one)
        if (own == null || own.length != found.length || ownText != null && !WritingCheck.sameText(ownText, s)) own = new int[found.length];
        ownText = s;
        TextView open = ui.text(13, ui.sub, Ui.REGULAR);
        open.setText(getString(R.string.writing_not_done, t.minWords, WritingCheck.pointsForDone(t)));
        for (int i = 0; i < found.length; i++) {
            int at = i;
            String point = t.points.get(i).text;
            boolean on = own[i] == 1 || own[i] == 0 && found[i] != null;
            android.widget.CheckBox tick = new android.widget.CheckBox(this);
            tick.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.accent));
            tick.setChecked(on);
            tick.setClickable(false);
            tick.setFocusable(false);
            tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            TextView name = ui.text(15, on ? green : ui.text, Ui.REGULAR);
            name.setText(point);
            GrammarViews.direction(name, t.lang);
            name.setGravity(Gravity.CENTER_VERTICAL | (t.lang == Lang.FA ? Gravity.RIGHT : Gravity.LEFT));
            name.setMinHeight(ui.dp(32));                       // as tall as the tick: one line stands beside it
            name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout line = new LinearLayout(this);
            line.addView(tick, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
            line.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            // at the bottom of its 48 dp: the reason under it stands close to it
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.BOTTOM);
            row.setMinimumHeight(ui.dp(48));
            row.setBackground(ui.ripple(null, 0));
            row.addView(line, Page.full());
            row.setAccessibilityDelegate(TextWordsActivity.checkable(tick));
            row.setContentDescription(own[i] != 0 ? Ui.in(t.lang, point)
                    : Said.with(this, on ? R.string.writing_point_yes : R.string.writing_point_no, t.lang, point));
            row.setOnClickListener(v -> {
                boolean now = !tick.isChecked();
                tick.setChecked(now);
                own[at] = now ? 1 : 2;
                name.setTextColor(now ? green : ui.text);
                row.setContentDescription(Ui.in(t.lang, point));
                countDone(t, s, found, open);
            });
            box.addView(row, Page.full());
            TextView why = ui.text(13, ui.sub, Ui.REGULAR);
            String seen = found[i] == null ? null : found[i].length() > 120 ? found[i].substring(0, 120) + "…" : found[i];
            why.setText(seen == null ? getString(R.string.writing_point_ask) : getString(R.string.writing_point_seen, seen));
            why.setPadding(ui.dp(32), 0, 0, ui.dp(4));
            box.addView(why, Page.full());
        }
        box.addView(open, Page.full(ui.dp(4), 0));
        countDone(t, s, found, open);
    }

    /** Marks the task as done when the text is long enough and half of the points are ticked; else says what is open. */
    private void countDone(WritingTasks.Task t, String s, String[] found, TextView open) {
        int n = 0;
        for (int i = 0; i < found.length; i++) if (own[i] == 1 || own[i] == 0 && found[i] != null) n++;
        boolean done = WritingCheck.done(t, s, n);
        if (done && !log.done(t.id)) {
            log.markDone(t.id, System.currentTimeMillis());
            log.save();
        }
        open.setVisibility(log.done(t.id) ? View.GONE : View.VISIBLE);
    }

    private String formText(WritingCheck.Check f) {
        if (f.unknown != null) return getString(f.what.equals(WritingCheck.OPENING) ? R.string.writing_opening_check : R.string.writing_closing_check, f.unknown, f.hint);
        switch (f.what) {
            case WritingCheck.PAIR:
                return getString(R.string.writing_pair, f.hint);
            case WritingCheck.OPENING:
                return f.ok ? getString(R.string.writing_opening_ok) : getString(R.string.writing_opening_no, f.hint);
            case WritingCheck.CLOSING:
                return f.ok ? getString(R.string.writing_closing_ok) : getString(R.string.writing_closing_no, f.hint);
            case WritingCheck.ADDRESS:
                return f.ok ? getString(R.string.writing_address_ok, f.hint) : getString(R.string.writing_address_no, f.hint);
            default: {
                String[] n = f.hint.split("/");
                return getString(f.ok ? R.string.writing_length_ok : R.string.writing_length_no, n[0], n[1], n[2]);
            }
        }
    }
}
