package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Everyday conversations with two roles ({@link Dialogues}): a list by level; one conversation to listen to
 * (each line lit while it is said, its meaning a tap away); and a role to play: the other role's lines are said
 * by the voice, the learner says their own (shown, or only their meaning when "Hide my lines" is on), scored
 * word by word as in shadowing. Without speech recognition the learner says the line and taps "I said it", so
 * the screen works on any phone. A line of the learner's said badly (its best try scored under
 * {@link Shadowing#GOOD}) notes the words of it the recogniser did not understand as speaking mistakes
 * ({@link SkillNotes}): they join "My mistakes" and Learn's weak words, as in Shadowing; a line said without a
 * score notes nothing. At the end: the average and the lines to say again; the best score of each
 * conversation, role and language is kept ({@link DialogueBest}).
 */
public final class DialogueActivity extends Activity {
    static final String EXTRA_ID = "dialogue", EXTRA_SITUATION = "situation", EXTRA_LANG = "lang";
    private static final int SPEECH = 53;
    /** Not tried, and said without a score (no speech recognition, or "I said it"). */
    private static final int NONE = -1, SAID = -2;
    private static final int LISTEN = 0, PLAY = 1, SUMMARY = 2, CHOOSE = 3;

    private Ui ui;
    private Page page;
    private Store store;
    private Lang lang;
    private Dialogues.Dialogue dialogue;
    private int mode = CHOOSE;
    private String role;
    /** In a role: the line reached (all lines before it are shown). */
    private int at;
    /** Each line's best score of this play (only the learner's lines), or NONE / SAID. */
    private int[] scores = new int[0];
    /** The words each line's best judged try missed (one a line; null or "": none), noted when the line is left. */
    private String[] missedBest = new String[0];
    /** The lines whose missed words were noted as mistakes already (once each, also when the screen turns). */
    private boolean[] noted = new boolean[0];
    /** The course and the dictionary are read (on another thread): mistakes can be noted on this one. */
    private boolean notesReady;
    /** Mistakes of lines left before the course and the dictionary were read: the language and the words. */
    private final List<Object[]> pendingNotes = new ArrayList<>();
    /** The last try of the line reached (null: none yet). */
    private Shadowing.Result last;
    private boolean hideMine;
    /** The line being said in Listen (-1 none). */
    private int saying = -1;
    /** Counts what the screen asked for: a voice or a score that comes back after the learner moved on is dropped. */
    private int generation;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** The voice was stopped by leaving the screen (not by the recogniser opening over it). */
    private boolean paused;
    /** The recogniser is open over this screen. */
    private boolean listeningForSpeech;
    /** A recogniser answer that came back before the conversations were read again (after process death). */
    private List<String> pendingHeard;
    /** The bubbles of the conversation shown whole (Listen), to light the line being said. */
    private final List<LinearLayout> shown = new ArrayList<>();
    private TextView listenButton;

    // ------------------------------------------------------------------ the conversations (read once per process)

    private static List<Dialogues.Dialogue> all;
    private static boolean reading;
    private static final List<Runnable> WAITING = new ArrayList<>();

    /** Reads dialogues.txt in the background once; {@code done} runs on the main thread when it is there. */
    static void load(Activity a, Runnable done) {
        synchronized (DialogueActivity.class) {
            if (all == null) {
                WAITING.add(done);
                if (reading) return;
                reading = true;
                android.content.res.AssetManager am = a.getApplicationContext().getAssets();
                new Thread(() -> {
                    List<Dialogues.Dialogue> got = Collections.emptyList();
                    try (InputStream in = am.open("dialogues.txt")) {
                        got = Dialogues.read(in).dialogues;
                    } catch (java.io.IOException | RuntimeException ignored) {
                        // none: the screen says so
                    }
                    List<Runnable> run;
                    synchronized (DialogueActivity.class) {
                        all = got;
                        reading = false;
                        run = new ArrayList<>(WAITING);
                        WAITING.clear();
                    }
                    Handler main = new Handler(Looper.getMainLooper());
                    for (Runnable r : run) main.post(r);
                }, "dialogues").start();
                return;
            }
        }
        done.run();
    }

    /** The conversations read, or null while they are being read. */
    static synchronized List<Dialogues.Dialogue> loaded() {
        return all;
    }

    // ------------------------------------------------------------------ screen

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Net.start(this);                                 // the disk caches for pictures and meanings
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        lang = store.learning() == Lang.EN ? Lang.EN : Lang.DE;
        // opened from the list: in the language chosen there (not the one being learned)
        Lang asked = Lang.of(getIntent().getStringExtra(EXTRA_LANG));
        if (asked == Lang.DE || asked == Lang.EN) lang = asked;
        if (saved != null) {
            if (Lang.of(saved.getString("lang")) != null) lang = Lang.of(saved.getString("lang"));
            mode = saved.getInt("mode", CHOOSE);
            role = saved.getString("role");
            at = saved.getInt("at");
            int[] s = saved.getIntArray("scores");
            if (s != null) scores = s;
            String[] mb = saved.getStringArray("missedBest");
            boolean[] nt = saved.getBooleanArray("noted");
            if (mb != null && nt != null && mb.length == scores.length && nt.length == scores.length) {
                missedBest = mb;
                noted = nt;
            } else {
                missedBest = new String[scores.length];
                noted = new boolean[scores.length];
            }
            hideMine = saved.getBoolean("hide");
            summarySaved = saved.getBoolean("summarySaved");
        }
        page = new Page(this, ui, getString(R.string.dialogue_title));
        String id = getIntent().getStringExtra(EXTRA_ID);
        // the course and the dictionary, read away from the screen's thread: a line said badly notes its words there
        if (id != null) {
            android.content.Context app = getApplicationContext();
            new Thread(() -> {
                Store.course(app);
                Lexicon.load(app, () -> runOnUiThread(this::notesReady));
            }, "dialogue-course").start();
        }
        load(this, () -> {
            if (isFinishing() || isDestroyed()) return;
            if (id == null) {
                showList();
                return;
            }
            dialogue = Dialogues.byId(all, id);
            if (dialogue == null) {
                finish();
                return;
            }
            // a saved play that no longer fits the conversation (the file changed with an update) starts over
            if (scores.length != dialogue.turns.size() || at > dialogue.turns.size()
                    || mode != CHOOSE && mode != LISTEN && role == null) {
                mode = CHOOSE;
                at = 0;
                scores = new int[0];
                missedBest = new String[0];
                noted = new boolean[0];
            }
            show();
            if (pendingHeard != null) {
                List<String> h = pendingHeard;
                pendingHeard = null;
                score(h);
            } else {
                sayOther();
            }
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("lang", lang.code);
        out.putInt("mode", mode);
        out.putString("role", role);
        out.putInt("at", at);
        out.putIntArray("scores", scores);
        out.putStringArray("missedBest", missedBest);
        out.putBooleanArray("noted", noted);
        out.putBoolean("hide", hideMine);
        out.putBoolean("summarySaved", summarySaved);
    }

    @Override protected void onPause() {
        super.onPause();
        // the voice does not go on behind another app (but goes on beside one in split screen)
        // the screen closed during a role: the line reached, said badly, is noted (as Next would)
        if (isFinishing() && dialogue != null && mode == PLAY) noteLine(at);
        if (!isInMultiWindowMode() || isFinishing()) {
            paused = !listeningForSpeech;
            generation++;
            saying = -1;
            Speech.stop();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        // back to a role whose other line was stopped when the screen was left: said again
        if (paused && dialogue != null && mode == PLAY) sayOther();
        paused = false;
        // back from a conversation: its best score shows in the list
        if (all != null && getIntent().getStringExtra(EXTRA_ID) == null) showList();
        // Listen stopped by leaving: its lit line goes out
        else if (dialogue != null && mode == LISTEN) light(saying);
    }

    /**
     * Back (the key or the top bar's arrow) during a role or its summary: to the conversation itself, as its
     * Done button does, not out of the screen.
     */
    @Override public void onBackPressed() {
        if (dialogue != null && (mode == PLAY || mode == SUMMARY)) {
            if (mode == PLAY) noteLine(at);           // the line reached, said badly, is noted as Next would
            generation++;                             // the other role's line waiting to be said is not said
            handler.removeCallbacksAndMessages(null);
            Speech.stop();
            saying = -1;
            mode = CHOOSE;
            role = null;
            summarySaved = false;
            show();
            page.scroll.post(() -> page.scroll.scrollTo(0, 0));
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onDestroy() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ------------------------------------------------------------------ the list

    private void showList() {
        LinearLayout c = page.content;
        c.removeAllViews();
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
        intro.setText(R.string.dialogue_intro);
        intro.setLineSpacing(0, 1.2f);
        c.addView(intro, Page.full(0, ui.dp(8)));
        String situation = getIntent().getStringExtra(EXTRA_SITUATION);
        List<Dialogues.Dialogue> list = situation != null ? Dialogues.about(all, situation) : all;
        if (list.isEmpty()) {
            TextView none = ui.text(16, ui.text, Ui.MEDIUM);
            none.setText(R.string.dialogue_none);
            c.addView(none, Page.full(ui.dp(24), 0));
            return;
        }
        DialogueBest best = store.dialogueBest();
        String level = null;
        LinearLayout group = null;
        for (Dialogues.Dialogue d : sorted(list)) {
            if (!d.level.equals(level)) {
                level = d.level;
                TextView h = ui.text(13, ui.sub, Ui.MEDIUM);
                h.setText(level);
                h.setPadding(ui.dp(6), ui.dp(16), 0, ui.dp(6));
                c.addView(h);
                group = new LinearLayout(this);
                group.setOrientation(LinearLayout.VERTICAL);
                group.setBackground(ui.round(ui.surface, 18));
                c.addView(group, Page.full());
            }
            group.addView(row(d, best));
        }
    }

    /** By level (A1 first), each level in the file's order. */
    private static List<Dialogues.Dialogue> sorted(List<Dialogues.Dialogue> list) {
        List<Dialogues.Dialogue> out = new ArrayList<>();
        for (String l : Dialogues.LEVELS) for (Dialogues.Dialogue d : list) if (d.level.equals(l)) out.add(d);
        return out;
    }

    private View row(Dialogues.Dialogue d, DialogueBest best) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        row.setMinimumHeight(ui.dp(56));
        row.setBackground(ui.ripple(null, 18));
        TextView title = ui.text(16, ui.text, Ui.MEDIUM);
        title.setText(d.name);
        row.addView(title);
        TextView sub = ui.text(13, ui.sub, Ui.REGULAR);
        StringBuilder s = new StringBuilder(getString(R.string.dialogue_row, d.a.name, d.b.name, d.turns.size()));
        int ba = best.get(d.id, Dialogues.A, lang), bb = best.get(d.id, Dialogues.B, lang);
        int top = Math.max(ba, bb);
        if (top >= 0) s.append("  ·  ").append(getString(R.string.dialogue_best, top));
        s.append("  ·  ").append(d.nameFa);
        sub.setText(s);
        Ui.bidi(sub);
        sub.setPadding(0, ui.dp(3), 0, 0);
        row.addView(sub);
        // its first line in the language chosen above: the conversation is played in that language
        if (!d.turns.isEmpty()) {
            TextView first = ui.text(14, ui.text, Ui.REGULAR);
            first.setText("“" + d.turns.get(0).in(lang) + "”");
            first.setMaxLines(1);
            first.setEllipsize(android.text.TextUtils.TruncateAt.END);
            first.setPadding(0, ui.dp(4), 0, 0);
            row.addView(first);
        }
        row.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, DialogueActivity.class)
                .putExtra(EXTRA_ID, d.id).putExtra(EXTRA_LANG, lang.code))));
        return row;
    }

    // ------------------------------------------------------------------ one conversation

    private void show() {
        handler.removeCallbacksAndMessages(null);
        page.title.setText(dialogue.name);
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView meta = ui.text(13, ui.sub, Ui.MEDIUM);
        meta.setText(dialogue.level + "  ·  " + dialogue.nameFa);
        Ui.bidi(meta);
        c.addView(meta, Page.full(ui.dp(4), ui.dp(8)));
        if (mode == PLAY && role != null) {
            showPlay(c);
            return;
        }
        if (mode == SUMMARY && role != null) {
            showSummary(c);
            return;
        }
        // Listen and the choice of a role: the whole conversation, then the buttons
        LinearLayout actions = new LinearLayout(this);
        TextView listen = ui.pill(getString(saying >= 0 ? R.string.stop : R.string.dialogue_listen), true);
        listen.setOnClickListener(v -> {
            if (saying >= 0) stopListening();
            else listenAll();
        });
        actions.addView(listen);
        c.addView(actions, Page.full(0, ui.dp(10)));
        TextView tap = ui.text(13, ui.sub, Ui.REGULAR);
        tap.setText(R.string.dialogue_tap_word_or_line);
        c.addView(tap, Page.full(0, ui.dp(6)));
        shown.clear();
        for (int i = 0; i < dialogue.turns.size(); i++) c.addView(bubble(i, false, i == saying), Page.full(ui.dp(4), 0));
        listenButton = listen;

        TextView playHead = ui.text(16, ui.text, Ui.MEDIUM);
        playHead.setText(R.string.dialogue_play);
        c.addView(playHead, Page.full(ui.dp(20), ui.dp(4)));
        TextView how = ui.text(13, ui.sub, Ui.REGULAR);
        how.setText(canListen() ? R.string.dialogue_play_note : R.string.dialogue_no_mic);
        how.setLineSpacing(0, 1.15f);
        c.addView(how, Page.full(0, ui.dp(8)));
        DialogueBest best = store.dialogueBest();
        for (String r : new String[]{Dialogues.A, Dialogues.B}) {
            Dialogues.Role ro = dialogue.role(r);
            int b = best.get(dialogue.id, r, lang);
            String label = getString(R.string.dialogue_play_as, ro.name) + (b >= 0 ? "  ·  " + getString(R.string.dialogue_best, b) : "");
            TextView p = ui.pill(label, false);
            p.setOnClickListener(Ui.once(v -> startPlay(r)));
            c.addView(p, Page.full(ui.dp(6), 0));
        }
        TextView hide = ui.text(15, ui.accent, Ui.MEDIUM);
        hide.setText(hideMine ? R.string.dialogue_show_mine : R.string.dialogue_hide_mine);
        hide.setMinHeight(ui.dp(48));
        hide.setGravity(Gravity.CENTER_VERTICAL);
        hide.setOnClickListener(v -> {
            hideMine = !hideMine;
            show();
        });
        c.addView(hide, Page.full(ui.dp(6), 0));
    }

    /**
     * One line as a speech bubble: role A on the start side, role B on the end side; a tap shows its meaning
     * (Persian, and English for German). {@code hidden}: only the meaning (the learner says the line from it).
     */
    private View bubble(int i, boolean hidden, boolean lit) {
        Dialogues.Turn t = dialogue.turns.get(i);
        boolean mine = role != null && t.role.equals(role) && mode != LISTEN && mode != CHOOSE;
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        if (mode == LISTEN || mode == CHOOSE) shown.add(b);
        b.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        b.setBackground(lit ? ui.outline(ui.accentSoft, ui.accent, 16) : ui.round(mine ? ui.accentSoft : ui.surface, 16));
        TextView who = ui.text(12, ui.sub, Ui.MEDIUM);
        Dialogues.Role ro = dialogue.role(t.role);
        who.setText(mine ? getString(R.string.dialogue_you, ro.name) : ro.name);
        b.addView(who);
        // never wider than most of the screen: the side shows who speaks
        int max = (int) (getResources().getDisplayMetrics().widthPixels * 0.68f);
        TextView text = ui.text(16, ui.text, Ui.REGULAR);
        Lang own = Profile.translationLang(store, lang);
        if (hidden) text.setText(t.in(own));
        else {
            // each word a tap to its meaning (with the line and its translation); beside the words: the line's meaning
            String line = t.in(lang), tr = t.in(own);
            WordSheet.words(this, ui, text, line, lang, (w, at) -> {
                WordSheet.Extra x = new WordSheet.Extra();
                x.sentence = line;
                x.text = line;
                x.at = at;
                x.translation = tr;
                WordSheet.show(this, ui, w, lang, getString(R.string.dialogue_title), x);
            });
        }
        text.setMaxWidth(max);
        GrammarViews.direction(text, hidden ? own : lang);
        b.addView(text, Page.full(ui.dp(2), 0));
        LinearLayout meaning = new LinearLayout(this);
        meaning.setOrientation(LinearLayout.VERTICAL);
        TextView fa = ui.text(14, ui.sub, Ui.REGULAR);
        fa.setText(t.fa);
        fa.setMaxWidth(max);
        GrammarViews.direction(fa, Lang.FA);
        meaning.addView(fa);
        if (lang == Lang.DE) {
            TextView en = ui.text(14, ui.sub, Ui.REGULAR);
            en.setText(t.en);
            en.setMaxWidth(max);
            GrammarViews.direction(en, Lang.EN);
            meaning.addView(en);
        }
        meaning.setVisibility(View.GONE);
        if (!hidden) {
            b.addView(meaning, Page.full(ui.dp(4), 0));
            View.OnClickListener toggle = v -> meaning.setVisibility(meaning.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            b.setOnClickListener(toggle);
            text.setOnClickListener(toggle);
        }
        LinearLayout wrap = new LinearLayout(this);
        wrap.setGravity(t.role.equals(Dialogues.A) ? Gravity.START : Gravity.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        b.setMinimumWidth(ui.dp(120));
        wrap.addView(b, lp);
        if (hidden) return wrap;
        return ui.withSpeaker(wrap, t.in(lang), lang);
    }

    // ------------------------------------------------------------------ Listen

    private void listenAll() {
        List<String> lines = new ArrayList<>();
        for (Dialogues.Turn t : dialogue.turns) lines.add(t.in(lang));
        int gen = ++generation;
        mode = LISTEN;
        light(0);
        Speech.speakAll(this, lines, lang, 1f, new Speech.Progress() {
            @Override public void onLine(int index) {
                if (gen != generation || isDestroyed()) return;
                light(index);
            }

            @Override public void onDone(boolean finished) {
                if (gen != generation || isDestroyed()) return;
                light(-1);
            }
        });
    }

    private void stopListening() {
        generation++;
        Speech.stop();
        light(-1);
    }

    /** Lights line {@code i} (-1: none) and keeps it in sight. */
    private void light(int i) {
        saying = i;
        for (int k = 0; k < shown.size(); k++) {
            shown.get(k).setBackground(k == i ? ui.outline(ui.accentSoft, ui.accent, 16) : ui.round(ui.surface, 16));
        }
        if (listenButton != null) listenButton.setText(i >= 0 ? R.string.stop : R.string.dialogue_listen);
        if (i >= 0 && i < shown.size()) {
            View v = shown.get(i);
            int[] at = new int[2], top = new int[2];
            v.getLocationInWindow(at);
            page.scroll.getLocationInWindow(top);
            int y = at[1] - top[1];
            if (y < 0 || y + v.getHeight() > page.scroll.getHeight()) {
                page.scroll.smoothScrollBy(0, y - page.scroll.getHeight() / 3);
            }
        }
    }

    // ------------------------------------------------------------------ a role

    private void startPlay(String r) {
        generation++;
        Speech.stop();
        saying = -1;
        role = r;
        mode = PLAY;
        at = 0;
        last = null;
        scores = new int[dialogue.turns.size()];
        java.util.Arrays.fill(scores, NONE);
        missedBest = new String[scores.length];
        noted = new boolean[scores.length];
        show();
        sayOther();
    }

    /** The other role's line reached: said by the voice, then the next line comes by itself. */
    private void sayOther() {
        if (mode != PLAY || at >= dialogue.turns.size()) return;
        Dialogues.Turn t = dialogue.turns.get(at);
        if (t.role.equals(role)) return;
        int gen = ++generation, line = at;
        Speech.speakAll(this, Collections.singletonList(t.in(lang)), lang, 1f, new Speech.Progress() {
            @Override public void onLine(int index) {
            }

            @Override public void onDone(boolean finished) {
                if (!finished || gen != generation || isDestroyed() || at != line) return;
                // a short pause, as between two people
                handler.postDelayed(() -> {
                    if (gen == generation && at == line && !isDestroyed()) next();
                }, 600);
            }
        });
    }

    private void showPlay(LinearLayout c) {
        if (at >= dialogue.turns.size()) {
            mode = SUMMARY;
            showSummary(c);
            return;
        }
        for (int i = 0; i < at; i++) c.addView(bubble(i, false, false), Page.full(ui.dp(4), 0));
        Dialogues.Turn t = dialogue.turns.get(at);
        boolean mine = t.role.equals(role);
        if (!mine) {
            c.addView(bubble(at, false, true), Page.full(ui.dp(4), 0));
            LinearLayout row = new LinearLayout(this);
            TextView again = ui.pill(getString(R.string.again), false);
            again.setOnClickListener(v -> sayOther());
            row.addView(again);
            TextView next = ui.pill(getString(R.string.next), true);
            next.setOnClickListener(v -> next());
            row.addView(next, gap());
            c.addView(row, Page.full(ui.dp(12), 0));
            scrollDown();
            return;
        }
        // the learner's line: the text marked after a try, or only its meaning when hidden (until a try)
        boolean hidden = hideMine && last == null;
        View b = bubble(at, hidden, true);
        c.addView(b, Page.full(ui.dp(4), 0));
        TextView prompt = ui.text(14, ui.accent, Ui.MEDIUM);
        prompt.setText(hidden ? getString(R.string.dialogue_your_turn_hidden, lang.label) : getString(R.string.dialogue_your_turn));
        c.addView(prompt, Page.full(ui.dp(8), ui.dp(4)));
        if (last != null) {
            TextView marked = ui.text(18, ui.text, Ui.REGULAR);
            marked.setText(marked(t.in(lang), last));
            GrammarViews.direction(marked, lang);
            c.addView(marked, Page.full(ui.dp(4), 0));
            TextView score = ui.text(14, ui.sub, Ui.MEDIUM);
            score.setText(last.judged ? getString(R.string.dialogue_score, last.percent) : getString(R.string.dialogue_not_judged));
            c.addView(score, Page.full(ui.dp(4), 0));
            if (!last.extra.isEmpty()) {
                TextView more = ui.text(14, ui.sub, Ui.REGULAR);
                more.setText(getString(R.string.shadow_extra, android.text.TextUtils.join(", ", last.extra)));
                c.addView(more, Page.full(ui.dp(2), 0));
            }
            TextView legend = ui.text(12, ui.sub, Ui.REGULAR);
            legend.setText(R.string.dialogue_legend);
            c.addView(legend, Page.full(ui.dp(2), 0));
        }
        LinearLayout row = new LinearLayout(this);
        boolean listen = canListen();
        if (listen) {
            TextView speak = ui.pill(getString(last == null ? R.string.dialogue_speak : R.string.again), last == null);
            speak.setOnClickListener(Ui.once(v -> listen()));
            row.addView(speak);
        }
        TextView hear = ui.pill(getString(R.string.dialogue_hear), false);
        hear.setOnClickListener(v -> Speech.speak(this, t.in(lang), lang, Ui.SLOW_RATE));
        row.addView(hear, listen ? gap() : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(row, Page.full(ui.dp(10), 0));
        LinearLayout row2 = new LinearLayout(this);
        // without a try: "I said it" (no recognition on the phone, or the learner said it without scoring)
        TextView on = ui.pill(getString(last == null ? R.string.dialogue_said : R.string.next), last != null || !listen);
        on.setOnClickListener(v -> {
            if (last == null) scores[at] = Math.max(scores[at], SAID);
            next();
        });
        row2.addView(on);
        c.addView(row2, Page.full(ui.dp(8), 0));
        scrollDown();
    }

    private LinearLayout.LayoutParams gap() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = ui.dp(8);
        return lp;
    }

    private void scrollDown() {
        page.scroll.post(() -> page.scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void next() {
        noteLine(at);
        generation++;
        Speech.stop();
        last = null;
        at++;
        show();
        sayOther();
    }

    private boolean canListen() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(getPackageManager()) != null;
    }

    @SuppressWarnings("deprecation")
    private void listen() {
        generation++;
        Speech.stop();
        String tag = lang == Lang.DE ? "de-DE" : "en-US";
        Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        Dialogues.Turn t = dialogue.turns.get(at);
        it.putExtra(RecognizerIntent.EXTRA_PROMPT, t.in(hideMine ? Profile.translationLang(store, lang) : lang));
        try {
            startActivityForResult(it, SPEECH);
            listeningForSpeech = true;
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(this, R.string.voice_unavailable, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SPEECH) listeningForSpeech = false;
        if (request != SPEECH) return;
        List<String> heard = Heard.of(this, result, data);
        if (heard == null) return;                             // nothing heard is no try
        // the app was closed while the recogniser was open: scored once the conversation is read again
        if (dialogue == null) {
            pendingHeard = new ArrayList<>(heard);
            return;
        }
        score(heard);
    }

    /** Scores the learner's try of the line reached, away from the screen's thread. */
    private void score(List<String> heard) {
        if (mode != PLAY || at >= dialogue.turns.size()) return;
        int gen = ++generation, line = at;
        String text = dialogue.turns.get(line).in(lang);
        Lang l = lang;
        List<String> g = new ArrayList<>(heard);
        // scored away from the screen's thread (the first score on a slow phone takes a moment)
        new Thread(() -> {
            Shadowing.Result r = ShadowingActivity.scoreSafely(text, g, l);
            if (r != null) runOnUiThread(() -> {
                if (gen != generation || isDestroyed() || at != line || mode != PLAY) return;
                last = r;
                // the best judged try's missed words are kept with it: they are noted if the line stays said badly
                if (r.judged && r.percent >= scores[line] && line < missedBest.length) {
                    missedBest[line] = android.text.TextUtils.join("\n",
                            Shadowing.wordsMarked(text, r.marks, Shadowing.MISSED));
                }
                if (r.judged) scores[line] = Math.max(scores[line], r.percent);
                else scores[line] = Math.max(scores[line], SAID);
                show();
            });
        }, "dialogue-score").start();
    }

    /** The line with each word in its colour (as in shadowing). */
    private CharSequence marked(String text, Shadowing.Result r) {
        SpannableStringBuilder b = new SpannableStringBuilder(text);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*").matcher(text);
        int i = 0;
        int close = ui.dark ? 0xFFE6B450 : 0xFFA86A00;
        while (m.find() && i < r.marks.length) {
            int mark = r.marks[i++];
            if (mark == Shadowing.SKIPPED) continue;
            int colour = mark == Shadowing.RIGHT ? ui.good : mark == Shadowing.CLOSE ? close : ui.danger;
            b.setSpan(new ForegroundColorSpan(colour), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    // ------------------------------------------------------------------ mistakes for "My mistakes"

    /**
     * A line of the learner's left said badly (its best try judged, under {@link Shadowing#GOOD}): the words of
     * the line its best try missed become speaking mistakes of course words (a few at most; no names, numbers or
     * small words; only words with a meaning of their own), once per line and play. A line said without a score
     * ("I said it", no recogniser, a try that could not be judged) notes nothing.
     */
    private void noteLine(int line) {
        if (dialogue == null || role == null || line < 0 || line >= dialogue.turns.size()) return;
        if (line >= scores.length || line >= missedBest.length || line >= noted.length || noted[line]) return;
        Dialogues.Turn t = dialogue.turns.get(line);
        if (!t.role.equals(role) || scores[line] < 0 || scores[line] >= Shadowing.GOOD) return;
        String missed = missedBest[line];
        if (missed == null || missed.isEmpty()) return;
        noted[line] = true;
        String text = t.in(lang), other = lang == Lang.DE ? t.en : t.de;
        List<String> words = SkillNotes.spoken(text, other, java.util.Arrays.asList(missed.split("\n")));
        if (words.isEmpty()) return;
        if (notesReady) noteWords(lang, words);
        else pendingNotes.add(new Object[]{lang, words});
    }

    /**
     * The course and the dictionary are read: the mistakes waiting for them are noted. Nothing is drawn, so a
     * screen closed meanwhile still notes them (the course is the app's, not the screen's).
     */
    @SuppressWarnings("unchecked")
    private void notesReady() {
        notesReady = true;
        for (Object[] p : pendingNotes) noteWords((Lang) p[0], (List<String>) p[1]);
        pendingNotes.clear();
    }

    /** Notes the words (in order, as long as fewer than {@link SkillNotes#MAX_PER_SENTENCE} are noted) and saves. */
    private void noteWords(Lang l, List<String> words) {
        Dict d = Lexicon.dict(l);
        if (d == null) return;                                    // the dictionary could not be read
        Resolver r = Lexicon.resolver();
        Course course = Store.course(getApplicationContext());
        long now = System.currentTimeMillis();
        java.util.Set<String> seen = new java.util.HashSet<>();
        int n = 0;
        for (String w : words) {
            if (n >= SkillNotes.MAX_PER_SENTENCE) break;
            Dict.Entry e = SkillNotes.entry(d, w, r.forms(w, l));
            if (e == null || SkillNotes.number(e) || !seen.add(e.word.toLowerCase(java.util.Locale.ROOT))) continue;
            if (SkillNotes.note(course, l, d, Lexicon.nouns(), e, null, Course.SPEAKING, now, Store.notebook(this).isSaved(l, e.word)) != null) n++;
        }
        if (n > 0) course.save();
    }

    // ------------------------------------------------------------------ the end

    private void showSummary(LinearLayout c) {
        List<Integer> mine = dialogue.turns(role);
        int judged = 0, sum = 0;
        List<Integer> weak = new ArrayList<>();
        for (int i : mine) {
            if (i >= scores.length || scores[i] < 0) continue;
            judged++;
            sum += scores[i];
            if (scores[i] < Shadowing.GOOD) weak.add(i);
        }
        TextView t = ui.text(20, ui.text, Ui.MEDIUM);
        if (judged == 0) {
            t.setText(R.string.dialogue_summary_said);
        } else {
            int avg = Math.round(sum / (float) judged);
            t.setText(getString(R.string.dialogue_summary_avg, avg));
            // the best of this conversation, role and language (kept once, when the summary is first shown)
            if (!summarySaved && judged * 2 >= mine.size()) {
                summarySaved = true;
                DialogueBest best = store.dialogueBest();
                if (best.offer(dialogue.id, role, lang, avg)) store.setDialogueBest(best);
            }
        }
        c.addView(t, Page.full(ui.dp(8), ui.dp(6)));
        if (judged > 0) {
            TextView n = ui.text(14, ui.sub, Ui.REGULAR);
            n.setText(getString(R.string.dialogue_summary_count, judged, mine.size()));
            c.addView(n, Page.full(0, ui.dp(12)));
        }
        if (!weak.isEmpty()) {
            TextView h = ui.text(15, ui.text, Ui.MEDIUM);
            h.setText(R.string.dialogue_weak);
            c.addView(h, Page.full(ui.dp(8), ui.dp(4)));
            for (int i : weak) c.addView(bubble(i, false, false), Page.full(ui.dp(4), 0));
            c.addView(saveLines(weak));
        }
        LinearLayout row = new LinearLayout(this);
        TextView again = ui.pill(getString(R.string.dialogue_play_again), true);
        again.setOnClickListener(Ui.once(v -> {
            summarySaved = false;
            startPlay(role);
        }));
        row.addView(again);
        String other = role.equals(Dialogues.A) ? Dialogues.B : Dialogues.A;
        TextView swap = ui.pill(getString(R.string.dialogue_play_as, dialogue.role(other).name), false);
        swap.setOnClickListener(Ui.once(v -> {
            summarySaved = false;
            startPlay(other);
        }));
        row.addView(swap, gap());
        c.addView(row, Page.full(ui.dp(16), 0));
        TextView back = ui.pill(getString(R.string.done), false);
        back.setOnClickListener(v -> {
            mode = CHOOSE;
            role = null;
            summarySaved = false;
            show();
        });
        c.addView(back, Page.full(ui.dp(8), 0));
    }

    /**
     * "Save these lines": the lines to say again go to the notebook as cards (the line in front, its
     * translation on the back), to be reviewed like the saved phrases.
     */
    private View saveLines(List<Integer> weak) {
        Notebook nb = Store.notebook(this);
        List<String> lines = new ArrayList<>();
        java.util.Map<String, String> meanings = new java.util.HashMap<>();
        for (int i : weak) {
            Dialogues.Turn t = dialogue.turns.get(i);
            String line = t.in(lang);
            if (!lines.contains(line)) lines.add(line);
            meanings.put(line, t.in(Profile.translationLang(store, lang)));
        }
        boolean all = true;
        for (String l : lines) all &= nb.isSaved(lang, l);
        LinearLayout b = ui.actionPill(all ? Icons.Kind.STAR_ON : Icons.Kind.STAR,
                getString(all ? R.string.dialogue_lines_saved : R.string.dialogue_save_lines));
        b.setEnabled(!all);
        b.setOnClickListener(v -> {
            String folder = getString(R.string.dialogue_title);
            int n = nb.saveAll(lang, lines, meanings::get, folder, System.currentTimeMillis());
            android.widget.Toast.makeText(this, getResources().getQuantityString(R.plurals.dialogue_lines_saved_n, n, n, folder),
                    android.widget.Toast.LENGTH_SHORT).show();
            int y = page.scroll.getScrollY();
            show();
            page.scroll.post(() -> page.scroll.scrollTo(0, y));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    /** The summary's score was offered to the best scores (not again when the screen turns or is shown again). */
    private boolean summarySaved;
}
