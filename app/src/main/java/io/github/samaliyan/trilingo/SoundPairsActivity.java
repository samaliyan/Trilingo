package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Sounds a Persian speaker hears as one ({@link SoundPairs}): a list of the sound groups of the language, with
 * how each went; in a group, "Hear the difference": the phone says one word of a pair, the learner picks which
 * one it was, then hears both one after the other (also slowly); and "Say it", when the phone has speech
 * recognition: the learner says a word and sees what the recogniser heard, told plainly that this is only the
 * recogniser's impression. Everything here comes from the phone's voice, so without a voice for the language
 * the screen stays closed and says how to install one.
 */
public final class SoundPairsActivity extends Activity {
    /** Opens one group ("de/u-ue": language and id), e.g. from a sound tip in Shadowing. */
    static final String EXTRA_GROUP = "group";
    private static final int SPEECH = 54;
    private static final int LIST = 0, GROUP = 1, HEAR = 2, DONE = 3, SAY = 4;
    /** Normal speed: a little slower than speech, so that one sound can be heard. */
    private static final float RATE = 0.9f;

    private Ui ui;
    private Page page;
    private Store store;
    private Lang lang;
    private int mode = LIST;
    private SoundPairs.Group group;
    private SoundPairs.Round round;
    /** In Hear: the word chosen for the question shown (-1 not answered yet). */
    private int chosen = -1;
    /**
     * The question answered, {pair, which}: the round has moved on once it is answered, but the question stays
     * on screen (marked) until "Next".
     */
    private int[] answeredQ;
    /** The round's score was added to the stats (once). */
    private boolean counted;
    /** In Say: the word reached ({pair, which} = {at / 2, at % 2}), and what the recogniser heard (null: nothing yet). */
    private int sayAt;
    private ArrayList<String> heard;
    private boolean voiceAnswered;
    /** Counts what the screen asked for: the lit word of a reading that ends after the learner moved on is dropped. */
    private int generation;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    /** The two choice buttons of the question now (lit while said). */
    private final TextView[] choices = new TextView[2];
    private String savedGroup, savedRound;
    /** A new read of the file, asked for by "Try again", has not answered yet (the list shows it is loading). */
    private boolean retrying;
    /**
     * Counts the reads asked for by "Try again": only the answer to the last one is drawn. Defensive: a second
     * retry cannot start while one runs, so the closed screen's check is the one that usually counts.
     */
    private int readGen;
    /** What stood at the top of the screen before a rotation ({@link Page#place}), until the page is drawn. */
    private float savedPlace;
    /** The page of before a rotation (a group, a round), kept while the file could not be read; -1 none. */
    private int savedMode = -1;

    // ------------------------------------------------------------------ the groups (read once per process)

    private static List<SoundPairs.Group> all;
    private static boolean reading;
    /** The last read failed (no file, or it could not be read): the next screen to open tries again. */
    private static boolean readFailed;
    private static final List<Runnable> WAITING = new ArrayList<>();

    /** Reads sounds.txt in the background once; {@code done} runs on the main thread when it is there. */
    static void load(Activity a, Runnable done) {
        synchronized (SoundPairsActivity.class) {
            if (all == null || readFailed) {
                WAITING.add(done);
                if (reading) return;
                reading = true;
                android.content.res.AssetManager am = a.getApplicationContext().getAssets();
                new Thread(() -> {
                    List<SoundPairs.Group> got = Collections.emptyList();
                    boolean failed = false;
                    try (InputStream in = am.open("sounds.txt")) {
                        SoundPairs.Result r = SoundPairs.read(in);
                        got = r.groups;
                        for (String e : r.errors) android.util.Log.w("Trilingo", "sounds.txt " + e);
                    } catch (java.io.IOException | RuntimeException e) {
                        failed = true;      // none: the screen says so, and the next opening tries again
                    }
                    List<Runnable> run;
                    synchronized (SoundPairsActivity.class) {
                        all = got;
                        readFailed = failed;
                        reading = false;
                        run = new ArrayList<>(WAITING);
                        WAITING.clear();
                    }
                    Handler main = new Handler(Looper.getMainLooper());
                    for (Runnable r : run) main.post(r);
                }, "sounds").start();
                return;
            }
        }
        done.run();
    }

    /** The groups read, or null while they are being read (or before the first read). */
    static synchronized List<SoundPairs.Group> groups() {
        return all;
    }

    /** The last read of the file failed. */
    private static synchronized boolean failed() {
        return readFailed;
    }

    // ------------------------------------------------------------------ screen

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        lang = store.learning() == Lang.EN ? Lang.EN : Lang.DE;
        if (saved != null) {
            if (Lang.of(saved.getString("lang")) != null) lang = Lang.of(saved.getString("lang"));
            mode = saved.getInt("mode", LIST);
            savedGroup = saved.getString("group");
            savedRound = saved.getString("round");
            chosen = saved.getInt("chosen", -1);
            answeredQ = saved.getIntArray("answered");
            counted = saved.getBoolean("counted");
            sayAt = saved.getInt("sayAt");
            heard = saved.getStringArrayList("heard");
            savedPlace = saved.getFloat("place");
        } else {
            // opened on one group (a sound tip): its page, in its language; the list when it is not there
            String g = getIntent().getStringExtra(EXTRA_GROUP);
            int slash = g == null ? -1 : g.indexOf('/');
            Lang gl = slash > 0 ? Lang.of(g.substring(0, slash)) : null;
            if (gl == Lang.DE || gl == Lang.EN) {
                lang = gl;
                savedGroup = g;
                mode = GROUP;
            }
        }
        page = new Page(this, ui, getString(R.string.sounds_title));
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Speech.whenReady(this, voiceReady);
        load(this, () -> {
            if (isFinishing() || isDestroyed()) return;
            groupsHere = groups();
            restore();
            render();
        });
    }

    /**
     * The groups this screen shows, set once the saved state has been restored from them (null before): the voice
     * can answer first, and a page drawn then would lose the group and round of before a rotation.
     */
    private List<SoundPairs.Group> groupsHere;

    /** Kept, so that a closed screen can be taken off the voice's waiting list. */
    private final Runnable voiceReady = () -> {
        if (isDestroyed()) return;
        voiceAnswered = true;
        if (groupsHere != null) render();
    };

    /** The group and round of before a rotation; whatever no longer fits the file goes back to the list. */
    private void restore() {
        if (savedGroup == null) {
            mode = LIST;
            return;
        }
        if (groupsHere.isEmpty()) {
            // the file could not be read: the group stays kept, for a "Try again" that reads it
            if (savedMode < 0) savedMode = mode;
            mode = LIST;
            return;
        }
        if (savedMode >= 0) {
            mode = savedMode;
            savedMode = -1;
        }
        group = byId(savedGroup);
        savedGroup = null;
        if (group == null) {
            mode = LIST;
            return;
        }
        if (mode == HEAR || mode == DONE) {
            round = SoundPairs.Round.restore(group, savedRound, random);
            if (round == null) {
                mode = GROUP;
            } else if (chosen >= 0) {
                // the question answered is the one before the round's place
                answeredQ = round.previous();
                if (answeredQ == null || chosen > 1) chosen = -1;
            }
            if (round != null && mode == HEAR && chosen < 0 && round.current() == null) mode = DONE;
        }
        if (mode == SAY && (sayAt < 0 || sayAt >= group.pairs.size() * 2)) {
            sayAt = 0;
            heard = null;
        }
        savedRound = null;
    }

    private SoundPairs.Group byId(String key) {
        for (SoundPairs.Group g : groupsHere) if (key.equals(g.lang.code + "/" + g.id)) return g;
        return null;
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("lang", lang.code);
        out.putInt("mode", savedMode >= 0 ? savedMode : mode);      // a page kept while the file could not be read
        // read again before the groups are there: what was saved is kept as it was
        String g = group != null ? group.lang.code + "/" + group.id : savedGroup;
        out.putString("group", g);
        out.putString("round", round != null ? round.save() : savedRound);
        out.putInt("chosen", chosen);
        out.putIntArray("answered", answeredQ);
        out.putBoolean("counted", counted);
        out.putInt("sayAt", sayAt);
        out.putStringArrayList("heard", heard);
        out.putFloat("place", savedPlace > 0 ? savedPlace : page.place());
    }

    private boolean resumedOnce;

    @Override protected void onResume() {
        super.onResume();
        // back from "Install voice" or the voice settings: the voice may have the language now
        if (resumedOnce && voiceAnswered) {
            boolean had = canSpeak();
            // a voice that had failed to start is started again: the page is drawn again when it answers
            if (Speech.recheck(this)) Speech.whenReady(this, voiceReady);
            else if (had != canSpeak() && groupsHere != null) render();
        }
        resumedOnce = true;
    }

    @Override protected void onPause() {
        super.onPause();
        // the voice does not go on behind another app (but goes on beside one in split screen)
        if (!isInMultiWindowMode() || isFinishing()) {
            generation++;
            Speech.stop();
            unlight();
        }
    }

    @Override protected void onStop() {
        // not said on behind another app, also from split screen
        generation++;
        Speech.stop();
        unlight();
        super.onStop();
    }

    @Override protected void onDestroy() {
        generation++;
        Speech.cancel(voiceReady);
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (mode == LIST || groupsHere == null) {
            super.onBackPressed();
            return;
        }
        // Say it asks nothing: its words are a list to go through, and nothing of it is counted
        LeaveRound.ask(this, ui, mode == HEAR && round != null && round.asked > 0 && round.current() != null, R.string.round_quit_kept, this::leave);
    }

    private void leave() {
        generation++;
        Speech.stop();
        // the words answered count for the group, also of a round left before its end
        if (mode == HEAR) count();
        if (mode == GROUP) {
            group = null;
            mode = LIST;
        } else {
            round = null;
            heard = null;
            mode = GROUP;
        }
        render();
    }

    private boolean canSpeak() {
        return voiceAnswered && Speech.has(lang);
    }

    private void render() {
        if (groupsHere == null) return;
        handler.removeCallbacksAndMessages(null);
        LinearLayout c = page.content;
        c.removeAllViews();
        choices[0] = choices[1] = null;
        page.title.setText(group != null && mode != LIST ? group.name : getString(R.string.sounds_title));
        if (mode == LIST || group == null) {
            mode = LIST;
            showList(c);
        } else if (!canSpeak()) {
            noVoice(c);
        } else if (mode == GROUP) {
            showGroup(c);
        } else if (mode == HEAR) {
            showQuestion(c);
        } else if (mode == DONE) {
            showDone(c);
        } else {
            showSay(c);
        }
        page.scroll.scrollTo(0, 0);
        if (savedPlace <= 0 || !canSpeak()) return;           // (no voice yet: the page itself comes later)
        float place = savedPlace;
        savedPlace = 0;
        page.scroll.post(() -> page.scroll.scrollTo(0, page.yOf(place)));
    }

    // ------------------------------------------------------------------ the list

    private void showList(LinearLayout c) {
        LinearLayout chips = new LinearLayout(this);
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            boolean on = l == lang;
            TextView t = ui.text(14, on ? ui.onAccent : ui.text, Ui.MEDIUM);
            t.setText(l.label);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(ui.dp(48));
            t.setSelected(on);
            t.setBackground(ui.ripple(on ? ui.round(ui.accent, 24) : ui.outline(ui.surface, ui.line, 24), 24));
            t.setOnClickListener(v -> {
                lang = l;
                // another language chosen: the page of before a rotation is no longer wanted
                savedGroup = null;
                savedRound = null;
                savedMode = -1;
                render();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (l == Lang.EN) lp.leftMargin = ui.dp(8);
            chips.addView(t, lp);
        }
        c.addView(chips, Page.full(ui.dp(4), ui.dp(8)));
        // the voice notice and a failed read are told apart: neither hides the other
        boolean voice = canSpeak();
        if (!voice) noVoice(c);
        List<SoundPairs.Group> list = SoundPairs.of(groupsHere, lang);
        if (voice) {
            TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
            intro.setText(R.string.sounds_intro);
            intro.setLineSpacing(0, 1.2f);
            c.addView(intro, Page.full(0, ui.dp(10)));
        }
        if (list.isEmpty()) {
            boolean failed = failed();
            // without a voice the list could not be used anyway: "none yet" adds nothing then, a failure does
            if (!voice && !failed && !retrying) return;
            TextView none = ui.text(16, ui.text, Ui.MEDIUM);
            none.setText(retrying ? R.string.loading : failed ? R.string.sounds_read_failed : R.string.sounds_none);
            none.setLineSpacing(0, 1.2f);
            // TalkBack says "Loading…", and then the failure, as they come
            none.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            // the voice notice already says "Loading…" while the voice has not answered: not twice
            if (!(retrying && !voice && !voiceAnswered)) c.addView(none, Page.full(ui.dp(24), 0));
            if (retrying) {
                ProgressBar p = new ProgressBar(this);
                p.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // the text says it
                p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32));
                lp.topMargin = ui.dp(12);
                c.addView(p, lp);
            }
            if (failed || retrying) {
                TextView retry = ui.pill(getString(R.string.sounds_try_again), true);
                if (retrying) {
                    retry.setEnabled(false);    // one read at a time: a second tap would only wait for the same
                    retry.setAlpha(0.5f);
                } else {
                    retry.setOnClickListener(Ui.once(v -> retry()));
                }
                c.addView(retry, Page.full(ui.dp(12), 0));
            }
            return;
        }
        if (!voice) return;
        SoundPairs.Stats stats = store.soundStats();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 18));
        for (SoundPairs.Group g : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
            row.setMinimumHeight(ui.dp(56));
            row.setBackground(ui.ripple(null, 18));
            TextView title = ui.text(16, ui.text, Ui.MEDIUM);
            title.setText(g.name);
            row.addView(title);
            TextView sub = ui.text(13, ui.sub, Ui.REGULAR);
            int[] s = stats.of(g);
            StringBuilder b = new StringBuilder(g.nameFa).append("  ·  ")
                    .append(getString(R.string.sounds_pairs, g.pairs.size()));
            if (s[1] > 0) b.append("  ·  ").append(getString(R.string.sounds_score, s[0] * 100 / s[1], s[1]));
            sub.setText(b);
            Ui.bidi(sub);
            sub.setPadding(0, ui.dp(3), 0, 0);
            row.addView(sub);
            row.setOnClickListener(Ui.once(v -> {
                group = g;
                mode = GROUP;
                render();
            }));
            box.addView(row);
        }
        c.addView(box, Page.full());
    }

    /** Reads the file once more after a failed read; the list says "Loading…" until the answer is there. */
    private void retry() {
        if (retrying) return;
        retrying = true;
        int gen = ++readGen;
        render();
        load(this, () -> {
            if (gen != readGen || isFinishing() || isDestroyed()) return;
            retrying = false;
            groupsHere = groups();
            restore();              // the group open before a rotation, now that the file could be read
            render();
        });
    }

    /** No voice for the language (or the voice has not answered yet): the drill stays closed. */
    private void noVoice(LinearLayout c) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(18));
        b.setBackground(ui.round(ui.surface, 18));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(voiceAnswered ? getString(R.string.no_voice, lang.label) : getString(R.string.loading));
        b.addView(t);
        if (voiceAnswered) {
            TextView h = ui.text(14, ui.sub, Ui.REGULAR);
            h.setText(R.string.sounds_no_voice);
            h.setLineSpacing(0, 1.2f);
            b.addView(h, Page.full(ui.dp(6), 0));
            TextView install = ui.pill(getString(R.string.install_voice), true);
            install.setOnClickListener(v -> open(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)));
            b.addView(install, Page.full(ui.dp(14), 0));
            TextView settings = ui.pill(getString(R.string.sounds_voice_settings), false);
            settings.setOnClickListener(v -> open(new Intent("com.android.settings.TTS_SETTINGS")));
            b.addView(settings, Page.full(ui.dp(8), 0));
        }
        c.addView(b, Page.full(ui.dp(4), 0));
    }

    private void open(Intent it) {
        try {
            startActivity(it);
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(this, R.string.no_voice_settings, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ one group

    private void showGroup(LinearLayout c) {
        TextView fa = ui.text(15, ui.text, Ui.MEDIUM);
        fa.setText(group.nameFa);
        Ui.bidi(fa);
        c.addView(fa, Page.full(ui.dp(4), ui.dp(6)));
        TextView how = ui.text(15, ui.text, Ui.REGULAR);
        // the tip in the explanation language, as in shadowing: English when there is one, else the Persian
        String tip = store.explainLang() == Lang.FA ? group.how : SoundTips.english(group.id);
        if (tip.isEmpty()) tip = group.how;
        GrammarViews.explain(how, tip);
        how.setLineSpacing(0, 1.3f);
        how.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        how.setBackground(ui.round(ui.accentSoft, 16));
        c.addView(how, Page.full(0, ui.dp(12)));
        TextView start = ui.pill(getString(R.string.sounds_hear), true);
        start.setOnClickListener(Ui.once(v -> {
            round = new SoundPairs.Round(group, random);
            chosen = -1;
            counted = false;
            mode = HEAR;
            render();
            sayQuestion(RATE);
        }));
        c.addView(start, Page.full(0, ui.dp(6)));
        TextView startNote = ui.text(13, ui.sub, Ui.REGULAR);
        startNote.setText(R.string.sounds_hear_note);
        startNote.setLineSpacing(0, 1.15f);
        c.addView(startNote, Page.full(0, ui.dp(12)));
        if (canListen()) {
            TextView say = ui.pill(getString(R.string.sounds_say), false);
            say.setOnClickListener(Ui.once(v -> {
                sayAt = 0;
                heard = null;
                mode = SAY;
                render();
            }));
            c.addView(say, Page.full(0, ui.dp(6)));
            TextView sayNote = ui.text(13, ui.sub, Ui.REGULAR);
            sayNote.setText(R.string.sounds_say_note);
            sayNote.setLineSpacing(0, 1.15f);
            c.addView(sayNote, Page.full(0, ui.dp(12)));
        }
        // the pairs, each a tap away from being heard one after the other
        TextView h = ui.text(13, ui.sub, Ui.MEDIUM);
        h.setText(R.string.sounds_all_pairs);
        Ui.heading(h);
        h.setPadding(ui.dp(6), ui.dp(8), 0, ui.dp(6));
        c.addView(h);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 18));
        for (SoundPairs.Pair p : group.pairs) {
            TextView row = ui.text(16, ui.text, Ui.REGULAR);
            row.setText(Ui.in(lang, p.a + "  ·  " + p.b));
            row.setMinHeight(ui.dp(48));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
            row.setBackground(ui.ripple(null, 18));
            row.setContentDescription(android.text.TextUtils.concat(getString(R.string.sounds_hear_both) + ": ", Ui.in(lang, p.a + ", " + p.b)));
            row.setOnClickListener(v -> sayBoth(p, RATE, null));
            box.addView(row);
        }
        c.addView(box, Page.full());
    }

    // ------------------------------------------------------------------ Hear the difference

    private void showQuestion(LinearLayout c) {
        int[] q = chosen >= 0 ? answeredQ : round.current();
        if (q == null) {
            mode = DONE;
            showDone(c);
            return;
        }
        SoundPairs.Pair p = group.pairs.get(q[0]);
        TextView count = ui.text(13, ui.sub, Ui.MEDIUM);
        count.setText(getString(R.string.sounds_count, chosen >= 0 ? round.asked : round.asked + 1, round.total(),
                round.right));
        c.addView(count, Page.full(ui.dp(4), ui.dp(10)));
        TextView ask = ui.text(17, ui.text, Ui.MEDIUM);
        ask.setText(chosen < 0 ? R.string.sounds_which : chosen == q[1] ? R.string.sounds_right : R.string.sounds_wrong);
        if (chosen >= 0) ask.setTextColor(chosen == q[1] ? ui.good : ui.danger);
        c.addView(ask, Page.full(0, ui.dp(10)));
        PracticeActivity.Flow again = new PracticeActivity.Flow(this, ui.dp(8));
        TextView play = ui.pill(getString(R.string.sounds_play), false);
        play.setOnClickListener(v -> sayQuestion(RATE));
        again.addView(play);
        TextView slow = ui.pill(getString(R.string.sounds_slow), false);
        slow.setOnClickListener(v -> sayQuestion(Ui.SLOW_RATE));
        again.addView(slow);
        c.addView(again, Page.full(0, ui.dp(14)));
        for (int w = 0; w < 2; w++) {
            int which = w;
            TextView b = choice(p, which, q[1]);
            b.setOnClickListener(v -> {
                if (chosen < 0) answer(which);
                else say(p.word(which), RATE);         // answered: a tap says that word
            });
            choices[w] = b;
            c.addView(b, Page.full(0, ui.dp(10)));
        }
        if (chosen < 0) return;
        TextView both = ui.pill(getString(R.string.sounds_hear_both), false);
        both.setOnClickListener(v -> sayBoth(p, RATE, choices));
        TextView bothSlow = ui.pill(getString(R.string.sounds_slow), false);
        bothSlow.setOnClickListener(v -> sayBoth(p, Ui.SLOW_RATE, choices));
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        row.addView(both);
        row.addView(bothSlow);
        c.addView(row, Page.full(ui.dp(4), ui.dp(16)));
        TextView next = ui.pill(getString(round.left() > 0 ? R.string.next : R.string.sounds_finish), true);
        next.setOnClickListener(Ui.once(v -> next()));
        c.addView(next, Page.full());
    }

    /** One of the two words: the word and its meaning; once answered, the right one green and a wrong choice red. */
    private TextView choice(SoundPairs.Pair p, int which, int asked) {
        TextView b = ui.text(20, ui.text, Ui.MEDIUM);
        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder(Ui.in(lang, p.word(which))).append('\n');
        int from = s.length();
        s.append(p.fa(which));
        s.setSpan(new android.text.style.RelativeSizeSpan(0.7f), from, s.length(), 0);
        s.setSpan(new android.text.style.ForegroundColorSpan(ui.sub), from, s.length(), 0);
        b.setText(s);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(ui.dp(72));
        b.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
        int fill = ui.surface, stroke = ui.line;
        if (chosen >= 0 && which == asked) {
            fill = ui.goodSoft;
            stroke = ui.good;
        } else if (chosen == which) {
            stroke = ui.danger;
        }
        b.setBackground(ui.ripple(ui.outline(fill, stroke, 16), 16));
        // the colours say which word was right: TalkBack says it in words
        if (chosen >= 0) {
            b.setContentDescription(android.text.TextUtils.concat(Ui.in(lang, p.word(which)), ", ", Ui.marked(p.fa(which)),
                    which == asked ? ". " + getString(R.string.right_answer) : chosen == which ? ". " + getString(R.string.your_wrong_choice) : ""));
        }
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private void answer(int which) {
        int[] q = round.current();
        if (q == null) return;
        answeredQ = q.clone();
        boolean ok = round.answer(which);
        chosen = which;
        Store.notebook(this).practiced(ok, System.currentTimeMillis());       // the streak and the progress page
        if (ok) Feel.right(page.content);
        else Feel.wrong(page.content);
        render();
        Feel.say(page.content, getString(ok ? R.string.sounds_right : R.string.sounds_wrong));
        // wrong: both words, one after the other, to hear the difference
        if (!ok) sayBoth(group.pairs.get(q[0]), RATE, choices);
    }

    private void next() {
        generation++;
        Speech.stop();
        chosen = -1;
        answeredQ = null;
        if (round.current() == null) {
            mode = DONE;
            render();
            return;
        }
        render();
        sayQuestion(RATE);
    }

    /** Says the word of the question on screen (the one answered, until "Next"). */
    private void sayQuestion(float rate) {
        if (round == null) return;
        int[] q = chosen >= 0 ? answeredQ : round.current();
        if (q == null) return;
        say(group.pairs.get(q[0]).word(q[1]), rate);
    }

    private void showDone(LinearLayout c) {
        count();
        TextView big = ui.text(22, ui.text, Ui.MEDIUM);
        big.setText(getString(R.string.sounds_done, round.right, round.asked));
        c.addView(big, Page.full(ui.dp(12), ui.dp(6)));
        int[] s = store.soundStats().of(group);
        if (s[1] > 0) {
            TextView all = ui.text(14, ui.sub, Ui.REGULAR);
            all.setText(getString(R.string.sounds_done_all, s[0] * 100 / s[1], s[1]));
            c.addView(all, Page.full(0, ui.dp(16)));
        }
        TextView again = ui.pill(getString(R.string.again), true);
        again.setOnClickListener(Ui.once(v -> {
            round = new SoundPairs.Round(group, random);
            chosen = -1;
            counted = false;
            mode = HEAR;
            render();
            sayQuestion(RATE);
        }));
        c.addView(again, Page.full(0, ui.dp(8)));
        TextView back = ui.pill(getString(R.string.sounds_back), false);
        back.setOnClickListener(Ui.once(v -> {
            round = null;
            group = null;
            mode = LIST;
            render();
        }));
        c.addView(back, Page.full());
    }

    /** Adds the round to the score of its group, once. */
    private void count() {
        if (counted || round == null || round.asked == 0) return;
        counted = true;
        SoundPairs.Stats s = store.soundStats();
        s.add(group, round.right, round.asked);
        store.setSoundStats(s);
    }

    // ------------------------------------------------------------------ Say it

    private void showSay(LinearLayout c) {
        SoundPairs.Pair p = group.pairs.get(sayAt / 2);
        int which = sayAt % 2;
        String word = p.word(which), other = p.word(1 - which);
        TextView count = ui.text(13, ui.sub, Ui.MEDIUM);
        count.setText(getString(R.string.sounds_say_count, sayAt + 1, group.pairs.size() * 2));
        c.addView(count, Page.full(ui.dp(4), ui.dp(10)));
        TextView w = ui.text(30, ui.text, Ui.MEDIUM);
        w.setText(Ui.in(lang, word));
        w.setGravity(Gravity.CENTER);
        c.addView(w, Page.full(ui.dp(8), 0));
        TextView m = ui.text(15, ui.sub, Ui.REGULAR);
        m.setText(p.fa(which));
        m.setGravity(Gravity.CENTER);
        c.addView(m, Page.full(0, ui.dp(6)));
        TextView vs = ui.text(13, ui.sub, Ui.REGULAR);
        vs.setText(getString(R.string.sounds_not, other));
        vs.setGravity(Gravity.CENTER);
        c.addView(vs, Page.full(0, ui.dp(16)));
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8), true);
        TextView speak = ui.pill(getString(R.string.dialogue_speak), true);
        speak.setOnClickListener(Ui.once(v -> listen(word)));
        row.addView(speak);
        TextView hear = ui.pill(getString(R.string.sounds_play), false);
        hear.setOnClickListener(v -> say(word, RATE));
        row.addView(hear);
        c.addView(row, Page.full(0, ui.dp(14)));
        if (heard != null) {
            String top = heard.get(0);
            TextView got = ui.text(17, ui.text, Ui.MEDIUM);
            int verdict = SoundPairs.heardAs(heard, word, other, lang);
            got.setText(getString(verdict == 0 ? R.string.sounds_heard_right
                    : verdict == 1 ? R.string.sounds_heard_other : R.string.sounds_heard, top));
            got.setTextColor(verdict == 0 ? ui.good : verdict == 1 ? ui.danger : ui.text);
            got.setGravity(Gravity.CENTER);
            c.addView(got, Page.full(0, ui.dp(6)));
        }
        TextView note = ui.text(13, ui.sub, Ui.REGULAR);
        note.setText(R.string.sounds_say_honest);
        note.setLineSpacing(0, 1.15f);
        note.setGravity(Gravity.CENTER);
        c.addView(note, Page.full(0, ui.dp(16)));
        boolean last = sayAt + 1 >= group.pairs.size() * 2;
        TextView next = ui.pill(getString(last ? R.string.sounds_back : R.string.next), heard != null);
        next.setOnClickListener(Ui.once(v -> {
            heard = null;
            if (last) {
                mode = GROUP;
            } else {
                sayAt++;
            }
            render();
        }));
        c.addView(next, Page.full());
    }

    private boolean canListen() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(getPackageManager()) != null;
    }

    @SuppressWarnings("deprecation")
    private void listen(String word) {
        generation++;
        Speech.stop();
        String tag = lang == Lang.DE ? "de-DE" : "en-US";
        Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
        it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        it.putExtra(RecognizerIntent.EXTRA_PROMPT, word);
        try {
            startActivityForResult(it, SPEECH);
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(this, R.string.voice_unavailable, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SPEECH) return;
        ArrayList<String> got = Heard.of(this, result, data);
        if (got == null) return;                                // nothing heard is no try
        heard = new ArrayList<>(got.subList(0, Math.min(5, got.size())));
        // the app was closed while the recogniser was open: shown once the groups are read again
        if (groupsHere != null && mode == SAY && group != null) render();
    }

    // ------------------------------------------------------------------ the voice

    private void say(String text, float rate) {
        if (!canSpeak()) return;
        generation++;
        unlight();
        Speech.speak(this, text, lang, rate);
    }

    /** Both words of a pair one after the other, each lit on its button while it is said. */
    private void sayBoth(SoundPairs.Pair p, float rate, TextView[] light) {
        if (!canSpeak()) return;
        int gen = ++generation;
        unlight();
        Speech.speakAll(this, Arrays.asList(p.a, p.b), lang, rate, new Speech.Progress() {
            @Override public void onLine(int index) {
                if (gen != generation || isFinishing() || isDestroyed() || light == null) return;
                unlight();
                if (index >= 0 && index < 2 && light[index] != null) light[index].setForeground(lit());
            }

            @Override public void onDone(boolean finished) {
                if (gen != generation || isDestroyed()) return;
                unlight();
            }
        });
    }

    /** The frame of the word being said: thick, so that it differs from the frames of right and wrong by more than colour. */
    private android.graphics.drawable.Drawable lit() {
        android.graphics.drawable.GradientDrawable d = ui.round(0, 16);
        d.setStroke(ui.dp(4), ui.accent);
        return d;
    }

    private void unlight() {
        for (TextView t : choices) if (t != null) t.setForeground(null);
    }
}
