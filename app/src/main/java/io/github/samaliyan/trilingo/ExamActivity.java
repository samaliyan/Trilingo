package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.InputType;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.LocaleSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Practice in the form of a German A1 exam ({@link Exam}): the list of the sets with the best result of each part; and a
 * round, one page after the other: one part with each answer explained at once, or the whole set (exam mode) with all
 * answers at the end. What was said and the words of a text can be looked at once a question is answered. The message is
 * a task of {@link WritingActivity}; speaking is judged by the learner alone. The best results are kept
 * ({@link ExamResults}).
 */
public final class ExamActivity extends Activity {
    /** The number of the set to practise, and its part ({@link Exam#LISTENING} …; none: exam mode). Without a set: the list. */
    static final String EXTRA_SET = "set", EXTRA_AREA = "area";
    private static final int SPEECH = 61;
    /** A little slower than usual, as recordings for A1 are. */
    private static final float RATE = 0.9f;
    /** Between two speakers, and before it is said once more. */
    private static final long TURN_MS = 450, ROUND_MS = 1_800;

    /** The message of the exam is being written on its own page: the clock goes on. */
    private boolean writing;
    private Ui ui;
    private Page page;
    private Store store;
    /** The language of the explanations. */
    private Lang explain;

    private Exam.Set set;
    private String area;
    private boolean exam;
    private List<Exam.Item> items = Collections.emptyList();
    private List<Exam.Slot> slots = Collections.emptyList();
    /** What was answered, one for each of {@link #slots}: the number of the answer or the text of the field; null: nothing. */
    private String[] given = new String[0];
    /** By item: the form was checked; the recording was heard to its end; the model answer is open. */
    private boolean[] checked = new boolean[0], heard = new boolean[0], modelOpen = new boolean[0];
    /** By item: how the learner judged their speaking (0 not, 1 good, 2 practise again), and what the phone understood. */
    private int[] judged = new int[0];
    private String[] understood = new String[0];
    private int pos;
    private boolean done, allAnswers, showTime;
    /** The texts are read instead of heard (no voice on the phone). */
    private boolean readInstead;
    /** The voice did not say a recording to its end. */
    private boolean voiceFailed;
    /** The part had a result before this round: its answers do not count again on the progress page. */
    private boolean known;
    /** Time spent in the round before the screen came to the front, and since when it is there (0: it is not). */
    private long spent, since;

    /** The page (an item) whose recording is being said (-1 none), and a number for each playing: a late answer of the voice is dropped. */
    private int saying = -1, generation;
    private boolean voiceAnswered, resumedOnce, recognising;
    private Bundle saved;
    private TextView timeView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private final Runnable voiceReady = () -> {
        if (isDestroyed()) return;
        voiceAnswered = true;
        // (another page stays as it is: a field being filled in keeps the keyboard)
        if (set != null && !done && item().area().equals(Exam.LISTENING)) render(false);
    };

    // ------------------------------------------------------------------ the sets (read once per process)

    private static List<Exam.Set> all;
    /** The tasks of the messages, by their id. */
    private static final Map<String, WritingTasks.Task> TASKS = new HashMap<>();

    private void load(Runnable then) {
        if (all != null) {
            then.run();
            return;
        }
        android.content.res.AssetManager am = getApplicationContext().getAssets();
        new Thread(() -> {
            List<Exam.Set> got = new ArrayList<>();
            Map<String, WritingTasks.Task> tasks = new HashMap<>();
            try (InputStream in = am.open("exam_a1.txt"); InputStream w = am.open("writing.txt")) {
                got = Exam.read(in).sets;
                for (WritingTasks.Task t : WritingTasks.read(w).tasks) tasks.put(t.id, t);
            } catch (java.io.IOException | RuntimeException ignored) {
                // none: the screen says so
            }
            List<Exam.Set> sets = got;
            handler.post(() -> {
                if (!sets.isEmpty()) {
                    all = sets;
                    TASKS.putAll(tasks);
                }
                if (!isDestroyed()) then.run();
            });
        }, "exam").start();
    }

    // ------------------------------------------------------------------ screen

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        saved = b;
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        explain = Profile.translationLang(store, Lang.DE);
        page = new Page(this, ui, getString(R.string.exam_title));
        int number = getIntent().getIntExtra(EXTRA_SET, 0);
        area = getIntent().getStringExtra(EXTRA_AREA);
        exam = area == null;
        if (number > 0) {
            Net.start(this);                             // a tapped word can be looked up
            Lexicon.load(this, () -> { });
            Speech.whenReady(this, voiceReady);
        }
        load(() -> {
            if (number == 0) {
                list();
                return;
            }
            set = all == null ? null : Exam.byNumber(all, number);
            if (set == null) {
                finish();
                return;
            }
            begin();
            restore();
            render(false);
        });
    }

    private void begin() {
        items = set.items(area);
        slots = Exam.slots(items);
        given = new String[slots.size()];
        checked = new boolean[items.size()];
        heard = new boolean[items.size()];
        modelOpen = new boolean[items.size()];
        judged = new int[items.size()];
        understood = new String[items.size()];
        pos = 0;
        spent = 0;
        since = since > 0 ? SystemClock.elapsedRealtime() : 0;
        done = allAnswers = voiceFailed = false;
        known = store.examResults().get(set.number, exam ? ExamResults.WHOLE : area) != null;
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (set == null) {
            // made anew before the texts were read: what was saved before is kept
            if (saved != null) out.putAll(saved);
            return;
        }
        out.putStringArray("given", given);
        out.putBooleanArray("checked", checked);
        out.putBooleanArray("heard", heard);
        out.putBooleanArray("modelOpen", modelOpen);
        out.putIntArray("judged", judged);
        out.putStringArray("understood", understood);
        out.putInt("pos", pos);
        out.putBoolean("done", done);
        out.putBoolean("allAnswers", allAnswers);
        out.putBoolean("showTime", showTime);
        out.putBoolean("readInstead", readInstead);
        out.putBoolean("known", known);
        out.putLong("spent", time());
        if (writing) out.putLong("writing", SystemClock.elapsedRealtime());
    }

    /** The round of before the screen was made anew; one that does not fit the texts any more (an update) begins again. */
    private void restore() {
        Bundle b = saved;
        saved = null;
        if (b == null) return;
        String[] g = b.getStringArray("given"), u = b.getStringArray("understood");
        boolean[] c = b.getBooleanArray("checked"), h = b.getBooleanArray("heard"), m = b.getBooleanArray("modelOpen");
        int[] j = b.getIntArray("judged");
        int n = items.size();
        if (g == null || u == null || c == null || h == null || m == null || j == null || g.length != given.length || u.length != n
                || c.length != n || h.length != n || m.length != n || j.length != n) return;
        given = g;
        understood = u;
        checked = c;
        heard = h;
        modelOpen = m;
        judged = j;
        pos = Math.max(0, Math.min(n - 1, b.getInt("pos")));
        done = b.getBoolean("done");
        allAnswers = b.getBoolean("allAnswers");
        showTime = b.getBoolean("showTime");
        readInstead = b.getBoolean("readInstead");
        known = b.getBoolean("known");
        spent = b.getLong("spent");
        // the message was being written while the app was closed (elapsedRealtime begins again when the phone does)
        long wrote = b.getLong("writing");
        if (wrote > 0) spent += Math.max(0, Math.min(3_600_000, SystemClock.elapsedRealtime() - wrote));
        // the recogniser answered while the app was closed
        if (heardLate != null) understood[pos] = heardLate;
        heardLate = null;
    }

    @Override protected void onResume() {
        super.onResume();
        if (since == 0) since = SystemClock.elapsedRealtime();
        writing = false;
        if (resumedOnce) {
            if (getIntent().getIntExtra(EXTRA_SET, 0) == 0) {
                if (all != null) list();                 // back from a round: its result
            } else if (set != null) {
                // back from "Install voice": the voice may have the language now
                if (Speech.recheck(this)) Speech.whenReady(this, voiceReady);
                else if (!done && (item().area().equals(Exam.LISTENING) || item().part.equals("W2"))) render(false);
            }
        }
        resumedOnce = true;
        tick();
    }

    @Override protected void onPause() {
        super.onPause();
        if (!writing) {
            spent = time();
            since = 0;
        }
        handler.removeCallbacks(tick);
        // not said on behind another app (beside one in split screen it goes on)
        if (isFinishing() || !isInMultiWindowMode()) quiet();
    }

    @Override protected void onStop() {
        quiet();                                         // (in split screen it went on until here)
        super.onStop();
    }

    @Override protected void onDestroy() {
        Speech.cancel(voiceReady);
        stop();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        boolean begun = set != null && !done && (Exam.open(given) < given.length || any(judged) || pos > 0 && exam);
        LeaveRound.ask(this, ui, begun, R.string.round_quit_lost, super::onBackPressed);
    }

    private static boolean any(int[] v) {
        for (int x : v) if (x != 0) return true;
        return false;
    }

    // ------------------------------------------------------------------ the time

    private long time() {
        return done ? spent : spent + (since > 0 ? SystemClock.elapsedRealtime() - since : 0);
    }

    private void tick() {
        handler.removeCallbacks(tick);
        if (timeView == null || !showTime || done || since == 0) return;
        long s = time() / 1000;
        timeView.setText(getString(R.string.exam_time, android.text.format.DateUtils.formatElapsedTime(s)));
        handler.postDelayed(tick, 1000 - time() % 1000);
    }

    // ------------------------------------------------------------------ the list

    private void list() {
        LinearLayout c = page.content;
        c.removeAllViews();
        note(c, getString(R.string.exam_intro), 0, 6);
        note(c, getString(R.string.exam_own_texts), 0, 4);
        if (all == null || all.isEmpty()) {
            TextView none = ui.text(16, ui.text, Ui.MEDIUM);
            none.setText(R.string.exam_none);
            c.addView(none, Page.full(ui.dp(24), 0));
            return;
        }
        ExamResults results = store.examResults();
        for (Exam.Set s : all) {
            TextView h = ui.text(18, ui.text, Ui.MEDIUM);
            h.setText(getString(R.string.exam_set, s.number));
            Ui.heading(h);
            c.addView(h, Page.full(ui.dp(18), ui.dp(8)));
            LinearLayout group = new LinearLayout(this);
            group.setOrientation(LinearLayout.VERTICAL);
            group.setBackground(ui.round(ui.surface, 18));
            c.addView(group, Page.full());
            for (String a : Exam.AREAS) group.addView(row(s, a, results.get(s.number, a)));
            group.addView(row(s, null, results.get(s.number, ExamResults.WHOLE)));
        }
    }

    /** A part of a set ({@code a} null: exam mode), with its best result. */
    private View row(Exam.Set s, String a, int[] best) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(ui.ripple(null, 18));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        r.setMinimumHeight(ui.dp(60));
        android.widget.ImageView i = new android.widget.ImageView(this);
        Icons.Kind icon = a == null ? Icons.Kind.CHECK : a.equals(Exam.LISTENING) ? Icons.Kind.EAR : a.equals(Exam.READING) ? Icons.Kind.BOOK
                : a.equals(Exam.WRITING) ? Icons.Kind.PEN : Icons.Kind.MIC;
        i.setImageDrawable(Icons.of(icon, ui.accent));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(i, new LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        String title = a == null ? getString(R.string.exam_whole) : getString(areaName(a));
        TextView t = ui.text(16, a == null ? ui.accent : ui.text, Ui.MEDIUM);
        t.setText(title);
        texts.addView(t);
        int n = a == null ? 0 : Exam.slots(s.items(a)).size();
        String note = a == null ? getString(R.string.exam_whole_note) : a.equals(Exam.WRITING) ? getString(R.string.exam_row_writing)
                : a.equals(Exam.SPEAKING) ? getString(R.string.exam_row_speaking) : getString(R.string.exam_row_questions, n);
        if (best != null) note += "  ·  " + (Exam.SPEAKING.equals(a) ? getString(R.string.exam_gone_through) : getString(R.string.exam_best, best[0], best[1]));
        TextView sub = ui.text(13, ui.sub, Ui.REGULAR);
        sub.setText(note);
        texts.addView(sub, Page.full(ui.dp(2), 0));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.leftMargin = ui.dp(14);
        r.addView(texts, tp);
        r.setContentDescription(getString(R.string.exam_set, s.number) + ". " + title + ". " + note);
        r.setOnClickListener(Ui.once(v -> {
            Intent it = new Intent(this, ExamActivity.class).putExtra(EXTRA_SET, s.number);
            if (a != null) it.putExtra(EXTRA_AREA, a);
            startActivity(it);
        }));
        return r;
    }

    private static int areaName(String a) {
        return a.equals(Exam.LISTENING) ? R.string.exam_listening : a.equals(Exam.READING) ? R.string.exam_reading
                : a.equals(Exam.WRITING) ? R.string.exam_writing : R.string.exam_speaking;
    }

    private static int how(String part) {
        switch (part) {
            case "H1": return R.string.exam_how_h1;
            case "H2": return R.string.exam_how_h2;
            case "H3": return R.string.exam_how_h3;
            case "L1": return R.string.exam_how_l1;
            case "L2": return R.string.exam_how_l2;
            case "L3": return R.string.exam_how_l3;
            case "W1": return R.string.exam_how_w1;
            case "W2": return R.string.exam_how_w2;
            case "S1": return R.string.exam_how_s1;
            case "S2": return R.string.exam_how_s2;
            default: return R.string.exam_how_s3;
        }
    }

    // ------------------------------------------------------------------ a page of a round

    private Exam.Item item() {
        return items.get(pos);
    }

    /** Where an item's questions begin among {@link #slots}. */
    private int first(Exam.Item i) {
        return i.slots.isEmpty() ? 0 : slots.indexOf(i.slots.get(0));
    }

    /** Whether the answer of a question is shown: at once in practice, at the end in exam mode; a form when it was checked. */
    private boolean open(int slot) {
        if (done) return true;
        return !exam && (slots.get(slot).field() ? checked[items.indexOf(slots.get(slot).item)] : given[slot] != null);
    }

    /** All questions of an item are answered and explained: its words can be tapped, and what was said can be read. */
    private boolean open(Exam.Item i) {
        for (int k = 0, at = first(i); k < i.slots.size(); k++) if (!open(at + k)) return false;
        return true;
    }

    /** {@code fresh}: a new page, from its top (else drawn again where it is). */
    private void render(boolean fresh) {
        int y = fresh ? 0 : page.scroll.getScrollY();
        LinearLayout c = page.content;
        c.removeAllViews();
        timeView = null;
        page.title.setText(getString(R.string.exam_run_title, set.number, getString(exam ? R.string.exam_whole_short : areaName(area))));
        if (done) result(c);
        else {
            Exam.Item i = item();
            int in = 0, at = 0;
            for (Exam.Item x : items) if (x.area().equals(i.area())) {
                in++;
                if (x == i) at = in;
            }
            TextView where = ui.text(13, ui.accent, Ui.MEDIUM);
            where.setText(getString(R.string.exam_place, getString(areaName(i.area())), i.part.charAt(1) - '0', at, in));
            Ui.heading(where);
            c.addView(where, Page.full(ui.dp(4), ui.dp(4)));
            if (exam) clock(c);
            note(c, getString(how(i.part)), 0, 10);
            if (i.area().equals(Exam.SPEAKING)) speaking(c, i);
            else if (i.part.equals("W2")) message(c, i);
            else if (!i.area().equals(Exam.LISTENING) || recording(c, i)) questions(c, i, false);
            if (fresh && Feel.screenReader(this)) where.post(() -> where.performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null));
            footer(i);
        }
        page.scroll.post(() -> page.scroll.scrollTo(0, y));
        tick();
    }

    /** Exam mode: the time, when the learner wants to see it. */
    private void clock(LinearLayout c) {
        TextView toggle = ui.text(13, ui.accent, Ui.MEDIUM);
        toggle.setText(showTime ? R.string.exam_time_hide : R.string.exam_time_show);
        toggle.setMinHeight(ui.dp(48));
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setOnClickListener(v -> {
            showTime = !showTime;
            render(false);
        });
        if (showTime) {
            timeView = ui.text(13, ui.sub, Ui.REGULAR);
            c.addView(timeView, Page.full(ui.dp(2), 0));
        }
        c.addView(toggle, Page.full());
    }

    /** Previous (exam mode) and Next, or Finish on the last page. */
    private void footer(Exam.Item i) {
        page.clearFooter();
        LinearLayout f = page.footer(), row = new LinearLayout(this);
        boolean last = pos == items.size() - 1, answered = i.slots.isEmpty() || open(i);
        if (exam) for (int k = 0, at = first(i); k < i.slots.size(); k++) answered |= !Exam.blank(given[at + k]);
        if (exam && pos > 0) {
            TextView b = ui.pill(getString(R.string.exam_previous), false);
            b.setOnClickListener(Ui.once(v -> go(pos - 1)));
            row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        TextView next = ui.pill(getString(last ? R.string.exam_finish : answered ? R.string.next : R.string.exam_skip), answered || last);
        // (the second tap of a double tap would answer the next page's Next)
        next.setOnClickListener(Ui.once(v -> {
            if (last) askFinish();
            else go(pos + 1);
        }));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        if (row.getChildCount() > 0) np.leftMargin = ui.dp(8);
        row.addView(next, np);
        f.addView(row, Page.full());
    }

    private void go(int to) {
        quiet();
        hideKeyboard();
        voiceFailed = false;
        pos = to;
        render(true);
        Feel.appear(page.content);
    }

    // ------------------------------------------------------------------ listening

    private boolean canSpeak() {
        return voiceAnswered && Speech.has(Lang.DE);
    }

    /** The button that says the recording, and its text once it may be read; false: no voice, the question waits. */
    private boolean recording(LinearLayout c, Exam.Item i) {
        boolean text = readInstead || open(i);
        if (!canSpeak() && !text) {
            LinearLayout b = box();
            TextView t = ui.text(16, ui.text, Ui.MEDIUM);
            t.setText(voiceAnswered ? getString(R.string.no_voice, Lang.DE.label) : getString(R.string.loading));
            b.addView(t);
            if (voiceAnswered) {
                note(b, getString(R.string.exam_no_voice_hint), 6, 12);
                TextView install = ui.pill(getString(R.string.install_voice), true);
                install.setOnClickListener(Ui.once(v -> {
                    try {
                        startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
                    } catch (RuntimeException e) {
                        Toast.makeText(this, R.string.no_voice_settings, Toast.LENGTH_LONG).show();
                    }
                }));
                b.addView(install, Page.full());
                b.addView(readButton(), Page.full(ui.dp(8), 0));
            }
            c.addView(b, Page.full());
            return false;
        }
        if (canSpeak()) {
            boolean over = exam && heard[pos];           // in an exam it is said once or twice and not again (stopped before its end, it may be begun anew)
            TextView play = ui.pill("", !over);
            playLabel(play, i);
            play.setTag("play");
            play.setEnabled(!over);
            play.setOnClickListener(v -> {
                if (saying >= 0) {
                    stop();
                    playLabel(play, i);
                } else play(i);
            });
            c.addView(play, Page.full(0, ui.dp(4)));
            if (over) note(c, getString(R.string.exam_heard), 2, 4);
            if (!text) {
                note(c, getString(exam ? R.string.exam_text_at_end : R.string.exam_text_after), 2, 8);
                if (voiceFailed) {
                    note(c, getString(R.string.exam_voice_failed), 0, 8);
                    c.addView(readButton(), Page.full(0, ui.dp(8)));
                }
            }
        }
        if (text) c.addView(transcript(i), Page.full(ui.dp(4), ui.dp(10)));
        return true;
    }

    private View readButton() {
        TextView read = ui.pill(getString(R.string.exam_read_instead), false);
        read.setOnClickListener(v -> {
            readInstead = true;
            render(false);
        });
        return read;
    }

    private void playLabel(TextView play, Exam.Item i) {
        play.setText(saying >= 0 ? R.string.stop : i.times() == 1 ? R.string.exam_listen_once : R.string.exam_listen_twice);
    }

    private void play(Exam.Item i) {
        stop();
        saying = pos;
        voiceFailed = false;
        page.scroll.setKeepScreenOn(true);
        View b = page.content.findViewWithTag("play");
        if (b instanceof TextView) playLabel((TextView) b, i);
        say(i, 0, generation);
    }

    /** Says line {@code k} of the recording, all rounds counted through, and then the next one. */
    private void say(Exam.Item i, int k, int gen) {
        int n = i.turns.size();
        Speech.speakAll(this, Collections.singletonList(i.turns.get(k % n).text), Lang.DE, RATE, new Speech.Progress() {
            @Override public void onLine(int index) { }

            @Override public void onDone(boolean finished) {
                if (gen != generation || isDestroyed()) return;
                int next = k + 1;
                if (!finished || next >= n * i.times()) {
                    // (posted: a voice that refuses at once answers while the button is still being tapped)
                    handler.post(() -> {
                        if (gen == generation) over(i, finished);
                    });
                    return;
                }
                handler.postDelayed(() -> {
                    if (gen == generation) say(i, next, gen);
                }, next % n == 0 ? ROUND_MS : TURN_MS);
            }
        });
    }

    private void over(Exam.Item i, boolean finished) {
        int at = items.indexOf(i);
        stop();
        if (finished) heard[at] = true;
        else voiceFailed = true;
        if (!done && at == pos && (exam || !finished)) render(false);
        else {
            View b = page.content.findViewWithTag("play");
            if (b instanceof TextView) playLabel((TextView) b, i);
        }
    }

    private void stop() {
        generation++;
        if (saying < 0) return;
        saying = -1;
        if (page != null) page.scroll.setKeepScreenOn(false);
        Speech.stop();
    }

    /** Nothing goes on speaking: neither a recording nor a model answer. */
    private void quiet() {
        stop();
        Speech.stop();
    }

    /** What was said, each speaker on a line of their own. */
    private View transcript(Exam.Item i) {
        LinearLayout b = box();
        TextView h = ui.text(13, ui.sub, Ui.MEDIUM);
        h.setText(R.string.exam_text);
        b.addView(h);
        for (Exam.Turn t : i.turns) {
            TextView v = ui.text(16, ui.text, Ui.REGULAR);
            v.setLineSpacing(0, 1.2f);
            german(v, i.turns.size() > 1 ? t.who + ": " : "", t.text, ui.text, open(i));
            b.addView(v, Page.full(ui.dp(6), 0));
        }
        return b;
    }

    // ------------------------------------------------------------------ the questions

    /** The text to read and the questions; {@code review}: at the end, only the wrong ones unless all are asked for. */
    private void questions(LinearLayout c, Exam.Item i, boolean review) {
        boolean open = open(i);
        if (!i.title.isEmpty() && !i.part.equals("W1")) {
            TextView t = ui.text(16, ui.text, Ui.MEDIUM);
            t.setText(Ui.in(Lang.DE, i.title));
            c.addView(t, Page.full(ui.dp(4), ui.dp(6)));
        }
        if (review && i.area().equals(Exam.LISTENING)) c.addView(transcript(i), Page.full(0, ui.dp(8)));
        if (!i.text.isEmpty()) {
            LinearLayout b = box();
            boolean sign = i.part.equals("L3");
            for (int k = 0; k < i.text.size(); k++) {
                TextView p = ui.text(sign ? 18 : 16, ui.text, sign ? Ui.MEDIUM : Ui.REGULAR);
                p.setLineSpacing(0, 1.25f);
                if (sign) p.setGravity(Gravity.CENTER_HORIZONTAL);
                german(p, "", i.text.get(k), ui.text, open);
                b.addView(p, Page.full(k == 0 ? 0 : ui.dp(sign ? 4 : 8), 0));
            }
            c.addView(b, Page.full(0, ui.dp(10)));
        }
        if (i.part.equals("W1")) form(c, i);
        else for (int k = 0, at = first(i); k < i.slots.size(); k++) {
            if (!review || allAnswers || !slots.get(at + k).isRight(given[at + k])) c.addView(question(at + k), Page.full(0, ui.dp(10)));
        }
        if (open && !review) note(c, getString(R.string.exam_tap_words), 0, 4);
    }

    private View question(int slot) {
        Exam.Slot q = slots.get(slot);
        boolean open = open(slot), words = open(q.item);
        LinearLayout box = box();
        box.setTag("question" + slot);
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setLineSpacing(0, 1.15f);
        german(t, "", q.text, ui.text, words);
        box.addView(t, Page.full(0, ui.dp(8)));
        int chosen = given[slot] == null ? -1 : Integer.parseInt(given[slot]);
        for (int k = 0; k < q.options.size(); k++) {
            int n = k;
            boolean offers = q.item.part.equals("L2"), right = k == q.right, picked = k == chosen;
            String text = offers ? String.join("\n", q.item.offers.get(k)) : q.options.get(k);
            // "a", "b", "c" stand before the answers; richtig and falsch need none
            String letter = q.options.equals(Exam.TRUE_FALSE) ? "" : (char) ('a' + k) + "   ";
            TextView a = ui.text(15, ui.text, Ui.REGULAR);
            a.setMinHeight(ui.dp(48));
            a.setGravity(Gravity.CENTER_VERTICAL);
            a.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
            a.setLineSpacing(0, 1.15f);
            if (!open) {
                german(a, letter, text, ui.text, false);
                a.setBackground(ui.ripple(picked ? ui.outline(ui.accentSoft, ui.accent, 12) : ui.outline(ui.bg, ui.line, 12), 12));
                a.setSelected(picked);
                a.setOnClickListener(v -> answer(slot, n));
            } else {
                // marked, not only coloured (for colour blindness)
                german(a, (right ? "✓  " : picked ? "✗  " : "") + letter, text, right ? ui.good : picked ? ui.danger : ui.text, words);
                a.setBackground(right ? ui.outline(ui.goodSoft, ui.good, 12) : ui.outline(ui.bg, picked ? ui.danger : ui.line, 12));
                a.setContentDescription(android.text.TextUtils.concat(Ui.in(Lang.DE, letter + text), right ? ". " + getString(R.string.right_answer)
                        : picked ? ". " + getString(R.string.wrong) : ""));
            }
            if (offers) bold((Spannable) a.getText(), q.item.offers.get(k).get(0));
            box.addView(a, Page.full(0, ui.dp(6)));
        }
        if (open) {
            if (chosen < 0) note(box, getString(R.string.exam_no_answer), 2, 2);
            why(box, q);
        }
        return box;
    }

    private static void bold(Spannable s, String first) {
        int at = s.toString().indexOf(first);
        if (at >= 0) s.setSpan(new StyleSpan(Typeface.BOLD), at, at + first.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void why(LinearLayout into, Exam.Slot q) {
        TextView w = ui.text(15, ui.text, Ui.REGULAR);
        GrammarViews.show(w, q.why(explain), explain);
        w.setLineSpacing(0, 1.3f);
        into.addView(w, Page.full(ui.dp(4), ui.dp(4)));
    }

    /** German: said by a screen reader in German; {@code tap}: each word a tap to its meaning. */
    private void german(TextView t, String mark, String text, int color, boolean tap) {
        if (tap) WordSheet.words(this, ui, t, mark + text, Lang.DE, (w, at) -> {
            if (at < mark.length() && w.length() < 2) return;     // the "a" before an answer
            WordSheet.Extra x = new WordSheet.Extra();
            if (at >= mark.length()) {                            // (not the name of who speaks)
                x.sentence = Reading.sentenceAt(text, at - mark.length(), Lang.DE);
                x.text = text;
                x.at = at - mark.length();
            }
            WordSheet.show(this, ui, w, Lang.DE, getString(R.string.exam_title), x);
        });
        else t.setText(mark + text, TextView.BufferType.SPANNABLE);
        t.setTextColor(color);
        Spannable s = (Spannable) t.getText();
        s.setSpan(new LocaleSpan(java.util.Locale.GERMAN), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (tap && color != ui.text) s.setSpan(new ForegroundColorSpan(color), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void answer(int slot, int n) {
        if (open(slot)) return;
        given[slot] = String.valueOf(n);
        if (exam) {
            Feel.tick(page.content);
            render(false);
            focus(slot, n);
            return;
        }
        stop();
        boolean right = slots.get(slot).isRight(given[slot]);
        count(right);
        render(false);
        if (right) Feel.right(null);
        Feel.say(page.content, getString(right ? R.string.correct : R.string.wrong) + (right ? "" : ". "
                + getString(R.string.gq_right_answer, slots.get(slot).answer())));
        focus(slot, n);
    }

    /** The page was drawn again: a screen reader stays at the answer that was chosen. */
    private void focus(int slot, int n) {
        View box = page.content.findViewWithTag("question" + slot);
        if (!Feel.screenReader(this) || !(box instanceof LinearLayout)) return;
        View a = ((LinearLayout) box).getChildAt(1 + n);      // (after the question)
        if (a != null) a.post(() -> a.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null));
    }

    /** An answer for the progress page (once: not when the part is practised again). */
    private void count(boolean right) {
        if (!known) Store.notebook(this).practiced(right, System.currentTimeMillis());
    }

    // ------------------------------------------------------------------ the form and the message

    private void form(LinearLayout c, Exam.Item i) {
        LinearLayout b = box();
        TextView h = ui.text(17, ui.text, Ui.MEDIUM);
        h.setText(Ui.in(Lang.DE, i.title));
        Ui.heading(h);
        b.addView(h, Page.full(0, ui.dp(6)));
        int at = first(i);
        boolean open = open(i);
        for (int k = 0; k <= i.slots.size(); k++) {
            for (Exam.Given g : i.given) if (g.before == k) {
                label(b, g.label);
                TextView v = ui.text(16, ui.sub, Ui.REGULAR);
                v.setText(Ui.in(Lang.DE, g.value));
                v.setContentDescription(getString(R.string.exam_field_filled, g.label, g.value));
                b.addView(v, Page.full(ui.dp(4), 0));
            }
            if (k == i.slots.size()) break;
            int slot = at + k;
            Exam.Slot q = slots.get(slot);
            TextView label = label(b, q.text);
            if (open) {
                boolean right = q.isRight(given[slot]);
                if (!right) {
                    TextView y = ui.text(16, ui.danger, Ui.REGULAR);
                    y.setText("✗  " + (Exam.blank(given[slot]) ? getString(R.string.exam_no_answer) : given[slot]));
                    y.setContentDescription(getString(R.string.exam_yours, Exam.blank(given[slot]) ? getString(R.string.exam_no_answer) : given[slot]));
                    b.addView(y, Page.full(ui.dp(4), 0));
                }
                TextView a = ui.text(16, ui.good, Ui.MEDIUM);
                a.setText("✓  " + q.answer());
                a.setContentDescription(getString(R.string.gq_right_answer, q.answer()));
                b.addView(a, Page.full(ui.dp(4), 0));
                why(b, q);
                continue;
            }
            EditText e = new EditText(this);
            e.setId(View.generateViewId());
            label.setLabelFor(e.getId());
            e.setSaveEnabled(false);                     // kept with the round
            ui.textSize(e, 16);
            e.setTextColor(ui.text);
            e.setTypeface(Ui.REGULAR);
            e.setSingleLine(true);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            e.setImeOptions(k == i.slots.size() - 1 ? android.view.inputmethod.EditorInfo.IME_ACTION_DONE : android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
            e.setBackground(ui.outline(ui.bg, ui.fieldLine, 10));
            e.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            e.setMinHeight(ui.dp(48));
            if (given[slot] != null) e.setText(given[slot]);
            e.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int n, int m) { }

                @Override public void onTextChanged(CharSequence s, int a, int n, int m) { }

                @Override public void afterTextChanged(Editable s) {
                    boolean was = Exam.blank(given[slot]);
                    given[slot] = Exam.blank(s.toString()) ? null : s.toString();
                    if (exam && was != Exam.blank(given[slot])) footer(i);    // Skip or Next
                }
            });
            b.addView(e, Page.full(ui.dp(4), 0));
        }
        c.addView(b, Page.full(0, ui.dp(10)));
        if (open || exam) return;
        TextView check = ui.pill(getString(R.string.exam_check_form), true);
        check.setOnClickListener(v -> {
            int filled = 0, right = 0;
            for (int k = 0; k < i.slots.size(); k++) if (!Exam.blank(given[at + k])) filled++;
            if (filled == 0) {
                Toast.makeText(this, R.string.exam_form_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            hideKeyboard();
            checked[items.indexOf(i)] = true;
            for (int k = 0; k < i.slots.size(); k++) {
                boolean r = i.slots.get(k).isRight(given[at + k]);
                if (r) right++;
                count(r);
            }
            render(false);
            Feel.say(page.content, getString(R.string.exam_points, getString(R.string.exam_form), right, i.slots.size()));
        });
        c.addView(check, Page.full(0, ui.dp(8)));
    }

    private TextView label(LinearLayout b, String text) {
        TextView l = ui.text(13, ui.sub, Ui.MEDIUM);
        l.setText(Ui.in(Lang.DE, text));
        b.addView(l, Page.full(ui.dp(12), 0));
        return l;
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (m != null) m.hideSoftInputFromWindow(page.root.getWindowToken(), 0);
    }

    /** The message is written in Writing practice, which checks it; here its situation and its points. */
    private void message(LinearLayout c, Exam.Item i) {
        WritingTasks.Task t = TASKS.get(i.task);
        if (t == null) return;
        LinearLayout b = box();
        TextView s = ui.text(16, ui.text, Ui.REGULAR);
        s.setText(Ui.in(Lang.DE, t.situation));
        s.setLineSpacing(0, 1.25f);
        b.addView(s);
        for (WritingTasks.Point p : t.points) {
            TextView v = ui.text(16, ui.text, Ui.REGULAR);
            v.setText(Ui.in(Lang.DE, "–  " + p.text));
            b.addView(v, Page.full(ui.dp(6), 0));
        }
        c.addView(b, Page.full(0, ui.dp(10)));
        if (Store.writing(this).done(t.id)) {
            TextView ok = ui.text(15, ui.good, Ui.MEDIUM);
            ok.setText(R.string.exam_task_done);
            c.addView(ok, Page.full(0, ui.dp(8)));
        }
        TextView go = ui.pill(getString(R.string.exam_open_task), true);
        go.setOnClickListener(Ui.once(v -> {
            writing = exam;
            startActivity(new Intent(this, WritingActivity.class).putExtra(WritingActivity.EXTRA_TASK, t.id));
        }));
        c.addView(go, Page.full(0, ui.dp(6)));
        note(c, getString(R.string.exam_task_note), 2, 4);
    }

    // ------------------------------------------------------------------ speaking

    private void speaking(LinearLayout c, Exam.Item i) {
        int at = items.indexOf(i);
        TextView title = ui.text(16, ui.sub, Ui.MEDIUM);
        title.setText(Ui.in(Lang.DE, i.title));
        c.addView(title, Page.full(ui.dp(4), ui.dp(6)));
        LinearLayout card = box();
        for (String w : i.word.isEmpty() ? i.words : Collections.singletonList(i.word)) {
            TextView t = ui.text(i.word.isEmpty() ? 18 : 26, ui.text, Ui.MEDIUM);
            german(t, "", w, ui.text, true);
            if (!i.word.isEmpty()) t.setGravity(Gravity.CENTER_HORIZONTAL);
            card.addView(t, Page.full(ui.dp(4), ui.dp(4)));
        }
        c.addView(card, Page.full(0, ui.dp(10)));
        if (new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(getPackageManager()) != null) {
            TextView speak = ui.pill(getString(R.string.exam_speak), !modelOpen[at]);
            speak.setOnClickListener(Ui.once(v -> recognise()));
            c.addView(speak, Page.full(0, ui.dp(8)));
        }
        if (understood[at] != null) {
            TextView u = ui.text(16, ui.text, Ui.REGULAR);
            u.setText(getString(R.string.exam_understood, understood[at]));
            u.setLineSpacing(0, 1.2f);
            c.addView(u, Page.full(ui.dp(2), 0));
            note(c, getString(R.string.exam_understood_note), 2, 8);
        }
        if (!modelOpen[at]) {
            TextView show = ui.pill(getString(R.string.exam_model_show), false);
            show.setOnClickListener(v -> {
                modelOpen[at] = true;
                render(false);
                Feel.say(page.content, getString(R.string.exam_model));
            });
            c.addView(show, Page.full());
            return;
        }
        LinearLayout m = box();
        TextView h = ui.text(13, ui.sub, Ui.MEDIUM);
        h.setText(R.string.exam_model);
        m.addView(h);
        for (Exam.Model x : i.models) {
            LinearLayout two = new LinearLayout(this);
            two.setOrientation(LinearLayout.VERTICAL);
            TextView de = ui.text(16, ui.text, Ui.MEDIUM);
            german(de, "", x.de, ui.text, true);
            two.addView(de);
            TextView tr = ui.text(14, ui.sub, Ui.REGULAR);
            tr.setText(x.in(explain));
            GrammarViews.direction(tr, explain);
            two.addView(tr, Page.full(ui.dp(3), 0));
            m.addView(ui.withSpeaker(two, x.de, Lang.DE), Page.full(ui.dp(8), 0));
        }
        c.addView(m, Page.full(ui.dp(2), ui.dp(12)));
        TextView q = ui.text(15, ui.text, Ui.MEDIUM);
        q.setText(R.string.exam_judge);
        c.addView(q, Page.full(0, ui.dp(6)));
        LinearLayout row = new LinearLayout(this);
        for (int k = 1; k <= 2; k++) {
            int mark = k;
            boolean on = judged[at] == k;
            TextView p = ui.pill((on ? "✓  " : "") + getString(k == 1 ? R.string.exam_judge_good : R.string.exam_judge_again), on);
            p.setContentDescription(getString(k == 1 ? R.string.exam_judge_good : R.string.exam_judge_again));
            p.setSelected(on);
            p.setOnClickListener(v -> {
                judged[at] = on ? 0 : mark;
                render(false);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (k == 2) lp.leftMargin = ui.dp(8);
            row.addView(p, lp);
        }
        c.addView(row, Page.full(0, ui.dp(8)));
    }

    @SuppressWarnings("deprecation")
    private void recognise() {
        Speech.stop();
        Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE").putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "de-DE");
        try {
            startActivityForResult(it, SPEECH);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.voice_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    /** What the phone understood, come back before the texts were read again (the app was closed meanwhile). */
    private String heardLate;

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SPEECH) return;
        List<String> got = Heard.of(this, result, data);
        if (got == null) return;
        if (set == null) heardLate = got.get(0);
        else if (!done) {
            understood[pos] = got.get(0);
            render(false);
        }
    }

    // ------------------------------------------------------------------ the end

    private void askFinish() {
        int open = exam ? Exam.open(given) : 0;                // (practice: what was skipped was skipped)
        if (open == 0) {
            end();
            return;
        }
        new AlertDialog.Builder(this, ui.dialogTheme()).setMessage(getResources().getQuantityString(R.plurals.exam_finish_open, open, open))
                .setPositiveButton(R.string.exam_finish, (d, w) -> end()).setNegativeButton(R.string.learn_keep_going, null).show();
    }

    private void end() {
        quiet();
        hideKeyboard();
        spent = time();
        done = true;
        if (exam) for (int i = 0; i < given.length; i++) if (!Exam.blank(given[i])) count(slots.get(i).isRight(given[i]));
        ExamResults r = store.examResults();
        boolean better = false;
        if (Exam.SPEAKING.equals(area)) better = r.offer(set.number, area, 1, 1);
        else if (Exam.open(given) < given.length) {
            int[] p = Exam.points(slots, given, null);
            better = r.offer(set.number, exam ? ExamResults.WHOLE : area, p[0], p[1]);
        }
        if (better) store.setExamResults(r);
        page.clearFooter();
        render(true);
        Feel.appear(page.content);
    }

    private void result(LinearLayout c) {
        page.clearFooter();
        LinearLayout b = box();
        TextView h = ui.text(18, ui.text, Ui.MEDIUM);
        h.setText(R.string.exam_result);
        Ui.heading(h);
        b.addView(h, Page.full(0, ui.dp(4)));
        int[] total = Exam.points(slots, given, null);
        if (exam) for (String a : Exam.AREAS) {
            int[] p = Exam.points(slots, given, a);
            if (p[1] > 0) line(b, getString(R.string.exam_points, getString(a.equals(Exam.WRITING) ? R.string.exam_form : areaName(a)), p[0], p[1]));
        }
        if (total[1] > 0) {
            TextView t = ui.text(20, ui.accent, Ui.MEDIUM);
            t.setText(getString(R.string.exam_total, total[0], total[1], Exam.percent(total[0], total[1])));
            b.addView(t, Page.full(ui.dp(8), 0));
        } else line(b, getString(R.string.exam_spoken));
        if (exam) {
            int min = Math.max(1, Math.round(spent / 60_000f));
            line(b, getResources().getQuantityString(R.plurals.exam_took, min, min));
            note(b, getString(R.string.exam_pass), 8, 0);
        }
        List<String> again = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) if (judged[i] == 2) again.add(items.get(i).word.isEmpty() ? items.get(i).title : items.get(i).word);
        if (!again.isEmpty()) line(b, getString(R.string.exam_say_again, String.join(", ", again)));
        c.addView(b, Page.full(ui.dp(4), ui.dp(12)));

        LinearLayout row = new LinearLayout(this);
        TextView over = ui.pill(getString(R.string.exam_again), false);
        over.setOnClickListener(Ui.once(v -> {
            begin();
            render(true);
        }));
        row.addView(over, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        TextView leave = ui.pill(getString(R.string.done), true);
        leave.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = ui.dp(8);
        row.addView(leave, lp);
        c.addView(row, Page.full(0, ui.dp(8)));
        if (total[1] == 0) return;

        int wrong = total[1] - total[0];
        TextView m = ui.text(17, ui.text, Ui.MEDIUM);
        m.setText(wrong == 0 ? getString(R.string.exam_no_mistakes) : getResources().getQuantityString(R.plurals.exam_mistakes, wrong, wrong));
        Ui.heading(m);
        c.addView(m, Page.full(ui.dp(14), ui.dp(4)));
        TextView which = ui.pill(getString(allAnswers ? R.string.exam_only_mistakes : R.string.exam_all_answers), false);
        which.setOnClickListener(v -> {
            allAnswers = !allAnswers;
            render(false);
        });
        c.addView(which, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (allAnswers || wrong > 0) note(c, getString(R.string.exam_tap_words), 8, 4);
        for (Exam.Item i : items) {
            boolean show = allAnswers && !i.slots.isEmpty();
            for (int k = 0, at = first(i); k < i.slots.size(); k++) show |= !i.slots.get(k).isRight(given[at + k]);
            if (!show) continue;
            TextView w = ui.text(13, ui.accent, Ui.MEDIUM);
            w.setText(getString(R.string.exam_points_place, getString(areaName(i.area())), i.part.charAt(1) - '0'));
            c.addView(w, Page.full(ui.dp(14), ui.dp(2)));
            questions(c, i, true);
        }
    }

    // ------------------------------------------------------------------ small parts

    private LinearLayout box() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.surface, 16));
        b.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        return b;
    }

    private void line(LinearLayout b, String text) {
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        t.setText(text);
        b.addView(t, Page.full(ui.dp(4), 0));
    }

    private void note(LinearLayout c, String text, int topDp, int bottomDp) {
        TextView t = ui.text(14, ui.sub, Ui.REGULAR);
        t.setText(text);
        t.setLineSpacing(0, 1.2f);
        c.addView(t, Page.full(ui.dp(topDp), ui.dp(bottomDp)));
    }
}
