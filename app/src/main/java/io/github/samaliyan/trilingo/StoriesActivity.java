package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.Layout;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Graded stories in the language being learned, A1 to B2, as in the reading apps learners like (LingQ,
 * Beelinguapp, Duolingo Stories): the list (Continue reading, the series with their episodes, the stories of each
 * level, the learner's own first, with how far each was read); the reader (the story in paragraphs, or each sentence with its translation;
 * a tap on a word gives its meaning and its sentence's translation; ▶ reads the part aloud, the sentence being
 * said marked as it goes; questions after each part); and its end (the score, the words looked up to save, the
 * sentence drills, the next story).
 */
public final class StoriesActivity extends Activity {
    private static final String STATE_STORY = "story", STATE_ASKED = "asked", STATE_OUTSIDE = "fromOutside";
    /** Opens this story (its {@link Stories.Story#key()}) instead of the list, e.g. Learn's "Read" step. */
    static final String EXTRA_STORY = "io.github.samaliyan.trilingo.STORY";

    private Ui ui;
    private Store store;
    private Page page;
    private Lang lang;
    /** The story being read, or null for the list. */
    private Stories.Story story;
    /** The part of the story shown. */
    private int part;
    /** The sentence the learner is at (from reading aloud, a tapped word, scrolling). */
    private int pos;
    private boolean slow;
    /** The answer chosen for each question of the story being read (-1 none yet). */
    private int[] answers = new int[0];
    /** Whether the story's questions were all answered before it was opened: answered again they do not count twice. */
    private boolean readBefore;
    /** How often its questions were answered before it was opened: their answers stand in another order each time. */
    private int round;
    /** The words looked up in this story, with their meanings (for "Save all"). */
    private final LinkedHashMap<String, String> looked = new LinkedHashMap<>();
    /** The sentence each looked-up word was tapped in (its index in the story), kept with it when saved. */
    private final HashMap<String, Integer> lookedLine = new HashMap<>();
    /** The check at the end ("Do you still know them?"): each looked-up word, its meaning hidden until tapped. */
    private final LinkedHashMap<String, WordSheet.Recall> recall = new LinkedHashMap<>();
    /** The sentence whose word was tapped: its translation is shown under its paragraph (-1 none). */
    private int selected = -1;
    private boolean keywordsOpen;
    private StoryProgress progress;

    // reading aloud
    private boolean playing;
    /** The reading going on: callbacks of an older one are ignored. */
    private int playRun;
    /** The voice goes on when the screen goes dark. */
    private final ReadOn readOn = new ReadOn();
    /** Whether the learner scrolled to the end, or looked at a page that fits on the screen. */
    private EndWatch watch;
    /** The sentence being said when the phone was turned: read on from there (-1 none). */
    private int turnedAt = -1;
    /** The sentence being said (-1 none). */
    private int reading = -1;

    // the sentences shown: their view and where each is in its view's text
    private final Map<Integer, TextView> lineView = new HashMap<>();
    private final Map<Integer, int[]> lineRange = new HashMap<>();
    /** The first sentence of each paragraph shown, with its view (for where the learner is when scrolling). */
    private final List<int[]> paragraphFirst = new ArrayList<>();
    private final List<View> paragraphView = new ArrayList<>();
    /**
     * Where each paragraph starts in the content and where the last ends (null: not measured since the last
     * layout). Measured once, not on every scroll event, which walked every paragraph's parents each pixel.
     */
    private int[] paragraphTops;
    private int lastBottom;
    /** The open story is read (now or before); {@code told}: Learn knows that its end was reached this time. */
    private boolean endDone, told;
    /** The stories read, read once for the whole list (not from the settings once or twice per card). */
    private Set<String> listRead;
    private BackgroundColorSpan mark;
    private Spannable marked;
    /** The bar beside the sentence being said. */
    private TextMarks.Bar markedBar;

    /** Where the list was when a story was opened (-1: not shown yet); that story's card and how far under the top it stood. */
    private int listY = -1, cameTop;
    private String cameFrom;

    private Bar bar;
    private ImageButton fab;

    private String restore;
    private Bundle restoreState;
    /** The story asked for by {@link #EXTRA_STORY} while the stories still load (kept if the screen turns meanwhile). */
    private String asked;
    /** Opened on a story asked for from outside (Learn): Back from it goes back there, not to the list. */
    private boolean fromOutside;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Net.start(this);                                 // the disk caches for pictures and meanings
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        lang = store.learning();
        progress = store.storyProgress();
        page = new Page(this, ui, getString(R.string.stories));
        page.column(640);
        page.content.setClipToPadding(false);         // the bar beside the lines read aloud stands in the margin
        frame();
        restore = saved == null ? null : saved.getString(STATE_STORY);
        restoreState = saved;
        // asked for from outside: opened once, on the first start only (a turn restores what is open then, or
        // the story still asked for when it turned before the stories were loaded)
        asked = saved == null ? getIntent().getStringExtra(EXTRA_STORY) : saved.getString(STATE_ASKED);
        fromOutside = saved == null ? asked != null : saved.getBoolean(STATE_OUTSIDE);
        slow = saved != null && saved.getBoolean("slow");
        if (saved != null) listY = saved.getInt("listY", -1);
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Speech.warmUp(this);
        // the dictionary (a tapped word's meaning) and the stories
        Lexicon.load(this, () -> runOnUiThread(() -> Content.load(this, () -> {
            if (isDestroyed()) return;
            Stories.Story s = restore == null ? null : find(restore);
            Bundle state = restoreState;
            // used once: back on the list, a later turn of the screen does not bring this story back
            restore = null;
            restoreState = null;
            Stories.Story wanted = asked == null ? null : find(asked);
            asked = null;
            if (s != null) restore(s, state);
            else if (wanted != null) open(wanted);
            else list();
        })));
    }

    /** The reading bar under the top bar, and the ▶ button over the content. */
    private void frame() {
        LinearLayout root = page.root;
        bar = new Bar(this);
        bar.setVisibility(View.GONE);
        root.addView(bar, 1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(3)));
        root.removeView(page.scroll);
        FrameLayout f = new FrameLayout(this);
        f.addView(page.scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        fab = new ImageButton(this);
        fab.setBackground(ui.rippleFull(ui.roundFull(ui.accent, 28), 28));
        fab.setElevation(ui.dp(6));
        fab.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        fab.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        fab.setVisibility(View.GONE);
        fab.setOnClickListener(v -> {
            if (playing) Speech.stop();
            else play(startOfPlay());
        });
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(ui.dp(56), ui.dp(56), Gravity.BOTTOM | Gravity.END);
        fp.setMargins(0, 0, ui.dp(20), ui.dp(20));
        f.addView(fab, fp);
        root.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        watch = new EndWatch(page.scroll, this::scrolled);
        page.content.addOnLayoutChangeListener((lv, l1, t1, r1, b1, l0, t0, r0, b0) -> paragraphTops = null);
        setFab();
    }

    private Stories.Story find(String key) {
        for (Stories.Story s : Content.stories(lang)) if (s.key().equals(key)) return s;
        return null;
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("slow", slow);
        out.putInt("listY", story == null && listRead != null ? page.scroll.getScrollY() : listY);
        out.putBoolean(STATE_OUTSIDE, fromOutside);
        if (story == null && asked != null) out.putString(STATE_ASKED, asked);
        // turned before the stories were loaded: the story asked for is opened after all
        if (story == null && restore != null && restoreState != null) {
            out.putString(STATE_STORY, restore);
            for (String k : new String[]{"part", "pos", "selected", "round", "playAt"})
                out.putInt(k, restoreState.getInt(k, k.equals("selected") || k.equals("playAt") ? -1 : 0));
            for (String k : new String[]{"keywords", "readBefore", "told"}) out.putBoolean(k, restoreState.getBoolean(k));
            out.putLong("at", restoreState.getLong("at", Long.MAX_VALUE));
            out.putIntArray("answers", restoreState.getIntArray("answers"));
            out.putStringArrayList("looked", restoreState.getStringArrayList("looked"));
            out.putIntArray("lookedLine", restoreState.getIntArray("lookedLine"));
            out.putIntArray("recallState", restoreState.getIntArray("recallState"));
        }
        if (story != null) {
            out.putString(STATE_STORY, story.key());
            out.putIntArray("answers", answers);
            out.putInt("part", part);
            out.putInt("pos", pos);
            out.putInt("selected", selected);
            out.putBoolean("keywords", keywordsOpen);
            out.putBoolean("readBefore", readBefore);
            out.putInt("round", round);
            out.putInt("playAt", turnedAt);
            out.putBoolean("told", told);
            out.putLong("at", System.currentTimeMillis());
            ArrayList<String> w = new ArrayList<>();
            for (Map.Entry<String, String> e : looked.entrySet()) w.add(e.getKey() + "\t" + e.getValue());
            out.putStringArrayList("looked", w);
            int[] lines = new int[looked.size()], states = new int[looked.size()];
            int k = 0;
            for (String word : looked.keySet()) {
                Integer ln = lookedLine.get(word);
                WordSheet.Recall r = recall.get(word);
                lines[k] = ln == null ? -1 : ln;
                states[k++] = r == null ? WordSheet.Recall.HIDDEN : r.state;
            }
            out.putIntArray("lookedLine", lines);
            out.putIntArray("recallState", states);
        }
    }

    private void restore(Stories.Story s, Bundle in) {
        open(s);
        int[] a = in.getIntArray("answers");
        if (a != null && a.length == answers.length) answers = a;
        part = Math.max(0, Math.min(s.parts - 1, in.getInt("part", 0)));
        pos = Math.max(0, Math.min(s.lines.size() - 1, in.getInt("pos", 0)));
        // read on in the dark after the screen was saved, and then made anew: to the sentence heard last
        int heard = progress.since(readKey(s), in.getLong("at", Long.MAX_VALUE));
        if (heard > 0 && heard < s.lines.size()) {
            pos = heard;
            part = s.lines.get(pos).part;
        }
        told = in.getBoolean("told");
        selected = in.getInt("selected", -1);
        keywordsOpen = in.getBoolean("keywords", keywordsOpen);
        readBefore = in.getBoolean("readBefore", readBefore);
        round = in.getInt("round", round);
        ArrayList<String> w = in.getStringArrayList("looked");
        int[] lines = in.getIntArray("lookedLine"), states = in.getIntArray("recallState");
        if (w != null) for (int k = 0; k < w.size(); k++) {
            String x = w.get(k);
            int t = x.indexOf('\t');
            if (t <= 0) continue;
            String word = x.substring(0, t);
            looked.put(word, x.substring(t + 1));
            if (lines != null && k < lines.length && lines[k] >= 0 && lines[k] < s.lines.size()) lookedLine.put(word, lines[k]);
            if (states != null && k < states.length) recallFor(word, explain()).state = states[k];
        }
        render();
        scrollToSentence(pos);
        int playAt = in.getInt("playAt", -1);
        if (playAt >= 0) play(playAt);
    }

    @Override protected void onResume() {
        super.onResume();
        readOn.back();
        watch.back();
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        watch.touch();
    }

    @Override protected void onStart() {
        super.onStart();
        // a backup restored meanwhile (Settings) is not overwritten by the progress read when the screen opened
        progress = store.storyProgress();
    }

    @Override protected void onPause() {
        // here, not in onStop: that runs after the next screen (Listen, Shadowing) has begun to speak
        // (beside another app on a split screen, Android 8 and 9 pause the one not touched: it goes on reading;
        // and a screen switched off is listened to)
        turnedAt = playing && isChangingConfigurations() ? Math.max(pos, 0) : -1;
        if (readOn.stops(isFinishing() || isChangingConfigurations(), isInMultiWindowMode(), Speech.screenOn(this))) Speech.stop();
        watch.away();
        super.onPause();
    }

    /** Turned: the lines are cut anew, what stood at the top of the screen stays there. */
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        int y = page.scroll.getScrollY();
        View top = null;
        for (int i = 0; y > 0 && top == null && i < page.content.getChildCount(); i++)
            if (page.content.getChildAt(i).getBottom() > y) top = page.content.getChildAt(i);
        if (top == null) return;
        View v = top;
        int into = y - v.getTop(), k = paragraphView.indexOf(v);
        TextView t = k < 0 ? null : lineView.get(paragraphFirst.get(k)[0]);
        Layout l = t == null || into < t.getTop() || into > t.getBottom() ? null : t.getLayout();
        int letter = l == null ? -1 : l.getLineStart(l.getLineForVertical(into - t.getTop() + ui.dp(4)));
        page.scroll.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                page.scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                if (v.getParent() != page.content) return;
                Layout now = letter < 0 ? null : t.getLayout();
                watch.to(v.getTop() + (now == null ? Math.min(into, v.getHeight()) : t.getTop() + now.getLineTop(now.getLineForOffset(letter))));
            }
        });
    }

    @Override protected void onStop() {
        saveProgress();
        super.onStop();
    }

    @Override protected void onDestroy() {
        // made anew after reading in the dark (the phone turned meanwhile): the new page does not know this voice
        if (playing) Speech.stop();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (story != null) {
            Speech.stop();
            saveProgress();
            if (fromOutside) {
                // opened from Learn: back there, not to a list the learner did not come from
                finish();
                return;
            }
            story = null;
            list();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------ the list

    private void list() {
        fromOutside = false;                          // on the list now: Back leaves it as usual
        page.title.setText(R.string.stories);
        clearActions();
        bar.setVisibility(View.GONE);
        setFab();
        lineView.clear();
        paragraphFirst.clear();
        paragraphView.clear();
        paragraphTops = null;
        listRead = store.storiesRead();
        LinearLayout c = page.content;
        c.removeAllViews();
        List<Stories.Story> all = Stories.upTo(Content.stories(lang), "C2");
        if (all.isEmpty()) {
            TextView t = ui.text(15, ui.sub, Ui.REGULAR);
            t.setText(R.string.stories_none);
            c.addView(t);
            return;
        }
        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(getString(R.string.stories_intro, lang.label));
        intro.setLineSpacing(0, 1.2f);
        c.addView(intro, Page.full(0, ui.dp(10)));
        Lang explain = explain();

        StoryProgress.Entry go = progress.toContinue(k -> keyStory(k, all) != null);
        if (go != null) c.addView(continueCard(keyStory(go.key, all), go), Page.full(0, ui.dp(8)));

        // the learner's level first, each series where its episodes belong
        String mine = store.myLevel(lang);
        Set<String> have = new java.util.HashSet<>();
        for (Stories.Story s : all) have.add(s.level);
        List<String> levels = Stories.levelsFor(have, mine);
        Map<Stories.Series, List<Stories.Story>> series = Stories.series(all);
        for (String level : levels) {
            boolean head = false;
            for (Map.Entry<Stories.Series, List<Stories.Story>> e : series.entrySet()) {
                if (!level.equals(Stories.seriesLevel(e.getValue(), levels, s -> progress.read(lang, s, listRead)))) continue;
                if (!head) c.addView(header(getString(R.string.story_series)), Page.full(ui.dp(12), ui.dp(6)));
                head = true;
                c.addView(seriesCard(e.getKey(), e.getValue(), explain), Page.full(0, ui.dp(8)));
            }
            head = false;
            for (Stories.Story s : all) {
                if (s.series != null || !s.level.equals(level)) continue;
                if (!head) c.addView(header(level + " · " + Grammar.levelName(level, Lang.EN)
                        + (level.equals(mine) ? " · " + getString(R.string.your_level) : "")), Page.full(ui.dp(12), ui.dp(6)));
                head = true;
                c.addView(storyCard(s, explain), Page.full(0, ui.dp(8)));
            }
        }
        backToPlace();
    }

    /** The list is about to be left for {@code s}: where it is, and where that story's card stands on the screen. */
    private void keepPlace(Stories.Story s) {
        listY = page.scroll.getScrollY();
        View card = page.content.findViewWithTag(readKey(s));
        cameTop = card == null ? 0 : topIn(card) - listY;
        // opened from "Continue reading": its own card is somewhere else
        cameFrom = card != null && cameTop > -card.getHeight() && cameTop < page.scroll.getHeight() ? readKey(s) : null;
    }

    /** The list is shown where it was left (the card of the story read at the same height, whatever came above it since). */
    private void backToPlace() {
        String from = cameFrom;
        int y = Math.max(0, listY), top = cameTop;
        cameFrom = null;
        page.scroll.post(() -> {
            View card = from == null || story != null ? null : page.content.findViewWithTag(from);
            page.scroll.scrollTo(0, card == null ? y : Math.max(0, topIn(card) - top));
        });
    }

    private Stories.Story keyStory(String key, List<Stories.Story> all) {
        for (Stories.Story s : all) if (readKey(s).equals(key)) return s;
        return null;
    }

    private TextView header(String text) {
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(text);
        h.setPadding(ui.dp(4), 0, 0, 0);
        Ui.heading(h);
        return h;
    }

    /** The story read last and not finished: its title, where the learner is and how long is left. */
    private View continueCard(Stories.Story s, StoryProgress.Entry e) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.accent, 20), 20));
        r.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(16));
        TextView k = ui.line(12, ui.onAccent, Ui.MEDIUM);
        k.setText(getString(R.string.story_continue_reading).toUpperCase(java.util.Locale.ROOT));
        r.addView(k, Page.full(0, ui.dp(4)));
        TextView t = ui.lines(2, 19, ui.onAccent, Ui.MEDIUM);
        t.setText(Ui.in(lang, s.title));
        r.addView(t);
        int at = Math.min(e.sentence, s.lines.size() - 1);
        StringBuilder note = new StringBuilder(s.level);
        if (s.parts > 1) note.append(" · ").append(getString(R.string.story_part, s.lines.get(at).part + 1, s.parts));
        note.append(" · ").append(getString(R.string.story_min_left, minutesLeft(s, at)));
        TextView n = ui.lines(2, 13, ui.onAccent, Ui.REGULAR);
        n.setText(note);
        r.addView(n, Page.full(ui.dp(2), ui.dp(10)));
        Bar b = new Bar(this);
        b.track = ui.dark ? 0x33000000 : 0x40FFFFFF;
        b.fill = ui.onAccent;
        b.fraction = e.percent(s.lines.size()) / 100f;
        r.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(5)));
        r.setContentDescription(TextUtils.concat(getString(R.string.story_continue_reading) + ": ", Ui.in(lang, s.title), ". " + note + ". "
                + getString(R.string.story_read_percent, e.percent(s.lines.size()))));
        r.setOnClickListener(Ui.once(v -> open(s)));
        return r;
    }

    private int minutesLeft(Stories.Story s, int from) {
        int w = 0;
        for (int i = Math.max(0, from); i < s.lines.size(); i++) w += s.lines.get(i).words();
        return Math.max(1, Math.round(w / 100f));
    }

    /** A series: its name, its episodes as chips (read ✓, the next one marked), and the next episode to read. */
    private View seriesCard(Stories.Series se, List<Stories.Story> eps, Lang explain) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackground(ui.round(ui.surface, 18));
        r.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        TextView t = ui.lines(2, 17, ui.text, Ui.MEDIUM);
        t.setText(Ui.in(lang, se.name));
        r.addView(t);
        String levels = eps.get(0).level.equals(eps.get(eps.size() - 1).level) ? eps.get(0).level
                : eps.get(0).level + "–" + eps.get(eps.size() - 1).level;
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(se.title(explain) + "  ·  " + getString(R.string.story_episodes, eps.size(), levels));
        Ui.bidi(n);
        r.addView(n, Page.full(ui.dp(2), ui.dp(10)));
        Set<String> read = listRead != null ? listRead : store.storiesRead();
        Stories.Story next = null;
        for (Stories.Story s : eps) if (!progress.read(lang, s, read)) {
            next = s;
            break;
        }
        LinearLayout chips = new LinearLayout(this);
        for (Stories.Story s : eps) {
            boolean done = progress.read(lang, s, read), isNext = s == next;
            TextView chip = ui.text(14, done ? ui.good : isNext ? ui.onAccent : ui.text, Ui.MEDIUM);
            chip.setText(done ? "✓ " + s.episode : String.valueOf(s.episode));
            chip.setGravity(Gravity.CENTER);
            chip.setMinWidth(ui.dp(48));
            chip.setMinHeight(ui.dp(48));
            chip.setPadding(ui.dp(12), 0, ui.dp(12), 0);
            chip.setBackground(ui.ripple(done ? ui.round(ui.goodSoft, 20) : isNext ? ui.round(ui.accent, 20)
                    : ui.outline(ui.surface, ui.line, 20), 20));
            chip.setContentDescription(getString(R.string.story_episode, s.episode, s.title)
                    + (done ? ", " + getString(R.string.story_read) : ""));
            chip.setTag(readKey(s));
            chip.setOnClickListener(Ui.once(v -> open(s)));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.rightMargin = ui.dp(8);
            chips.addView(chip, cp);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips);
        r.addView(hs, Page.full());
        if (next != null) {
            Stories.Story go = next;
            TextView nx = ui.text(14, ui.accent, Ui.MEDIUM);
            nx.setText(getString(R.string.story_next_episode, go.episode, go.title) + "  ›");
            nx.setMinHeight(ui.dp(48));
            nx.setGravity(Gravity.CENTER_VERTICAL);
            nx.setPadding(ui.dp(4), 0, ui.dp(4), 0);
            nx.setBackground(ui.ripple(null, 0));
            nx.setOnClickListener(Ui.once(v -> open(go)));
            r.addView(nx, Page.full(ui.dp(6), 0));
        }
        return r;
    }

    /** A story of the list: its title, translated title and length, and how far it was read. */
    private View storyCard(Stories.Story s, Lang explain) {
        StoryProgress.Entry e = progress.get(readKey(s));
        boolean done = progress.read(lang, s, listRead != null ? listRead : store.storiesRead());
        boolean started = !done && e != null && e.sentence > 0;
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        r.setMinimumHeight(ui.dp(60));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        t.setText(Ui.in(lang, s.title));
        texts.addView(t);
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        String note = s.title(explain) + "  ·  " + getString(R.string.story_minutes, s.minutes())
                + (s.parts > 1 ? "  ·  " + getString(R.string.story_parts, s.parts) : "");
        n.setText(note);
        Ui.bidi(n);
        texts.addView(n, Page.full(ui.dp(2), 0));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        String badgeText = null;
        if (done) badgeText = e != null && e.questions > 0 ? "✓ " + e.right + "/" + e.questions : "✓";
        else if (started) badgeText = getString(R.string.story_percent, e.percent(s.lines.size()));
        if (badgeText != null) {
            TextView badge = ui.text(13, done ? ui.good : ui.accent, Ui.MEDIUM);
            badge.setText(badgeText);
            badge.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
            badge.setBackground(ui.round(done ? ui.goodSoft : ui.accentSoft, 12));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.leftMargin = ui.dp(8);
            row.addView(badge, bp);
        }
        r.addView(row, Page.full());
        if (started) {
            Bar b = new Bar(this);
            b.fraction = e.percent(s.lines.size()) / 100f;
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(4));
            bp.topMargin = ui.dp(10);
            r.addView(b, bp);
        }
        r.setContentDescription(TextUtils.concat(Ui.in(lang, s.title), ". ", Ui.marked(note), done ? ". " + getString(R.string.story_read)
                : started ? ". " + getString(R.string.story_read_percent, e.percent(s.lines.size())) : ""));
        r.setTag(readKey(s));
        r.setOnClickListener(Ui.once(v -> open(s)));
        return r;
    }

    private String readKey(Stories.Story s) {
        return StoryProgress.key(lang, s);
    }

    /** Persian, or the other language (English for German stories, German for English ones). */
    private Lang explain() {
        return Profile.translationLang(store, lang);
    }

    private void clearActions() {
        while (page.bar.getChildCount() > 2) page.bar.removeViewAt(2);
    }

    // ------------------------------------------------------------------ reading

    private void open(Stories.Story s) {
        Speech.stop();
        if (story != null) saveProgress();
        else if (listRead != null) keepPlace(s);
        story = s;
        answers = new int[s.questions.size()];
        java.util.Arrays.fill(answers, -1);
        StoryProgress.Entry e = progress.get(readKey(s));
        // read to its end, but its questions still open: they count when they are answered
        endDone = progress.read(lang, s, store.storiesRead());
        readBefore = endDone && (e == null || e.questions > 0 || s.questions.isEmpty());
        round = e == null ? 0 : e.rounds;
        told = false;
        listRead = null;                              // the list's copy is read again when it is shown
        looked.clear();
        lookedLine.clear();
        recall.clear();
        selected = -1;
        keywordsOpen = !endDone;
        pos = e != null && !e.done ? Math.min(e.sentence, s.lines.size() - 1) : 0;
        // the questions of the parts read in an earlier sitting stay answered (kept until all of them are)
        int[] before = e == null ? null : e.answers(answers.length);
        if (before != null) for (int i = 0; i < answers.length; i++)
            answers[i] = before[i] >= -1 && before[i] < s.questions.get(i).answers.size() ? before[i] : -1;
        // read to its end with questions still open: at the first part that has one
        if (endDone && !readBefore) pos = s.partStart(s.openPart(answers));
        part = s.lines.get(pos).part;
        page.title.setText(s.title);
        clearActions();
        if (s.parts > 1) {
            TextView badge = ui.text(13, ui.accent, Ui.MEDIUM);
            badge.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
            badge.setBackground(ui.round(ui.accentSoft, 12));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.rightMargin = ui.dp(6);
            badge.setTag("part");
            page.bar.addView(badge, bp);
        }
        bar.setVisibility(View.VISIBLE);
        playing = false;
        setFab();
        watch.page();
        render();
        if (pos > s.partStart(part)) scrollToSentence(pos);
        else page.scroll.post(() -> watch.to(0));
    }

    private void saveProgress() {
        if (story == null) return;
        String key = readKey(story);
        StoryProgress.Entry e = progress.get(key);
        // a finished story read again keeps its result (it opens at its start again); one not finished keeps where
        // the learner is
        if (e == null || !e.done || pos > 0) progress.reached(key, pos, System.currentTimeMillis());
        store.setStoryProgress(progress);
    }

    private void render() {
        Stories.Story s = story;
        LinearLayout c = page.content;
        c.removeAllViews();
        lineView.clear();
        lineRange.clear();
        paragraphFirst.clear();
        paragraphView.clear();
        paragraphTops = null;
        marked = null;
        Lang explain = explain();
        boolean bilingual = store.storyTranslations();
        float size = Store.STORY_SIZES[store.storyTextSize()];

        View badge = page.bar.findViewWithTag("part");
        if (badge instanceof TextView) {
            ((TextView) badge).setText(getString(R.string.story_part_short, part + 1, s.parts));
            badge.setContentDescription(getString(R.string.story_part, part + 1, s.parts));
        }

        TextView sub = ui.text(14, ui.sub, Ui.REGULAR);
        sub.setText(s.level + "  ·  " + s.title(explain) + "  ·  " + getString(R.string.story_minutes, s.minutes())
                + "  ·  " + getString(R.string.story_words, s.words()));
        Ui.bidi(sub);
        c.addView(sub, Page.full(0, ui.dp(8)));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView tr = ui.pill(getString(R.string.story_translations), bilingual);
        tr.setOnClickListener(v -> {
            store.setStoryTranslations(!store.storyTranslations());
            rerender();
        });
        tr.setContentDescription(getString(R.string.story_translations) + ", " + getString(bilingual ? R.string.on : R.string.off));
        controls.addView(tr);
        TextView sl = ui.pill(getString(R.string.slow), slow);
        sl.setOnClickListener(v -> {
            slow = !slow;
            sl.setTextColor(slow ? ui.onAccent : ui.accent);
            sl.setBackground(ui.ripple(ui.round(slow ? ui.accent : ui.accentSoft, 20), 20));
            sl.setContentDescription(getString(R.string.slow) + ", " + getString(slow ? R.string.on : R.string.off));
            // the reading going on goes on at the new speed
            if (playing) play(reading >= 0 ? reading : startOfPlay());
        });
        sl.setContentDescription(getString(R.string.slow) + ", " + getString(slow ? R.string.on : R.string.off));
        controls.addView(sl, sp(ui.dp(8)));
        TextView aa = ui.pill("Aa", false);
        aa.setContentDescription(getString(R.string.story_text_size) + ", " + Math.round(size));
        aa.setOnClickListener(v -> {
            store.setStoryTextSize((store.storyTextSize() + 1) % Store.STORY_SIZES.length);
            rerender();
        });
        controls.addView(aa, sp(ui.dp(8)));
        android.widget.HorizontalScrollView chs = new android.widget.HorizontalScrollView(this);
        chs.setHorizontalScrollBarEnabled(false);
        chs.addView(controls);
        c.addView(chs, Page.full(0, ui.dp(6)));
        TextView hint = ui.text(13, ui.sub, Ui.REGULAR);
        hint.setText(R.string.story_tap_hint);
        hint.setLineSpacing(0, 1.15f);
        c.addView(hint, Page.full(0, ui.dp(10)));

        if (part > 0) {
            TextView back = ui.pill("‹  " + getString(R.string.story_previous_part, part), false);
            back.setOnClickListener(v -> goPart(part - 1));
            c.addView(back, wrap(0, ui.dp(10)));
        }
        if (part == 0 && !s.keywords.isEmpty()) c.addView(keywords(explain), Page.full(0, ui.dp(12)));

        int start = s.partStart(part), end = s.partStart(part + 1);
        if (bilingual) bilingual(start, end, explain, size);
        else paragraphs(start, end, explain, size);

        List<Integer> qs = s.questionsOf(part);
        if (!qs.isEmpty()) {
            c.addView(header(getString(R.string.story_questions)), Page.full(ui.dp(14), ui.dp(6)));
            for (int qi : qs) c.addView(question(qi), Page.full(0, ui.dp(10)));
        }
        if (part < s.parts - 1) {
            TextView go = ui.pill(getString(R.string.story_continue_part, part + 2) + "  ›", true);
            go.setOnClickListener(v -> goPart(part + 1));
            c.addView(go, Page.full(ui.dp(6), 0));
        } else end(explain);
        // room under the last line for the ▶ button
        c.addView(new View(this), new LinearLayout.LayoutParams(1, ui.dp(72)));

        if (playing && reading >= 0) markLine(reading, false);
        updateBar();
        watch.again();
    }

    /** Shows the story again where it was (after a setting changed). */
    private void rerender() {
        int y = page.scroll.getScrollY();
        render();
        page.scroll.post(() -> watch.to(y));
    }

    private void goPart(int p) {
        Speech.stop();
        part = p;
        pos = story.partStart(p);
        selected = -1;
        saveProgress();
        watch.page();
        render();
        page.scroll.post(() -> watch.to(0));
    }

    private LinearLayout.LayoutParams sp(int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = left;
        return p;
    }

    private static LinearLayout.LayoutParams wrap(int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = top;
        p.bottomMargin = bottom;
        return p;
    }

    /** The story's key words before it, with their meanings; folds away. */
    private View keywords(Lang explain) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        TextView h = ui.text(15, ui.text, Ui.MEDIUM);
        h.setText((keywordsOpen ? "▾  " : "▸  ") + getString(R.string.story_keywords, story.keywords.size()));
        h.setMinHeight(ui.dp(48));
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        h.setBackground(ui.ripple(null, 0));
        h.setContentDescription(getString(R.string.story_keywords, story.keywords.size()) + ", "
                + getString(keywordsOpen ? R.string.story_expanded : R.string.story_collapsed));
        h.setOnClickListener(v -> {
            keywordsOpen = !keywordsOpen;
            rerender();
        });
        box.addView(h, Page.full());
        if (keywordsOpen) for (Stories.Keyword k : story.keywords) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(8));
            TextView w = ui.text(16, ui.text, Ui.MEDIUM);
            w.setText(Ui.in(lang, k.word));
            row.addView(ui.withSpeaker(w, k.word, lang), Page.full());
            TextView m = ui.text(14, ui.sub, Ui.REGULAR);
            m.setText(Ui.in(explain, k.meaning(explain)));
            Ui.bidi(m);
            row.addView(m, Page.full());
            box.addView(row, Page.full());
        }
        return box;
    }

    /** The part in paragraphs: the sentences of each run on; a tapped word's sentence with its translation under it. */
    private void paragraphs(int start, int end, Lang explain, float size) {
        int i = start;
        while (i < end) {
            int first = i;
            StringBuilder text = new StringBuilder();
            List<int[]> ranges = new ArrayList<>();
            do {
                if (text.length() > 0) text.append(' ');
                int a = text.length();
                text.append(story.lines.get(i).text);
                ranges.add(new int[]{i, a, text.length()});
                i++;
            } while (i < end && !story.lines.get(i).paragraph);
            LinearLayout para = new LinearLayout(this);
            para.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams pp = Page.full(0, ui.dp(16));
            TextView t = ui.text(size, ui.text, Ui.REGULAR);
            t.setLineSpacing(0, 1.4f);
            String all = text.toString();
            WordSheet.words(this, ui, t, all, lang, (w, at) -> {
                for (int[] r : ranges) if (at >= r[1] && at < r[2]) tapped(w, r[0], at - r[1]);
            });
            for (int[] r : ranges) {
                lineView.put(r[0], t);
                lineRange.put(r[0], new int[]{r[1], r[2]});
            }
            TextMarks.Bar.inBox(para, t, ui, pp);
            para.addView(t, Page.full());
            int sel = selected;
            if (sel >= first && sel < i) {
                ((Spannable) t.getText()).setSpan(new BackgroundColorSpan(ui.accentSoft), lineRange.get(sel)[0], lineRange.get(sel)[1],
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                TextView m = ui.text(15, ui.sub, Ui.REGULAR);
                m.setText(Ui.in(explain, story.lines.get(sel).meaning(explain)));
                m.setLineSpacing(0, 1.2f);
                Ui.bidi(m);
                m.setBackground(ui.ripple(ui.round(ui.surface, 14), 14));
                m.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
                m.setOnClickListener(v -> {
                    selected = -1;
                    rerender();
                });
                para.addView(m, Page.full(ui.dp(8), 0));
            }
            paragraphFirst.add(new int[]{first});
            paragraphView.add(para);
            page.content.addView(para, pp);
        }
    }

    /** The part sentence by sentence, each with its translation under it. */
    private void bilingual(int start, int end, Lang explain, float size) {
        for (int i = start; i < end; i++) {
            Stories.Line l = story.lines.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            TextView t = ui.text(size, ui.text, Ui.REGULAR);
            t.setLineSpacing(0, 1.3f);
            int at = i;
            WordSheet.words(this, ui, t, l.text, lang, (w, x) -> tapped(w, at, x));
            lineView.put(i, t);
            lineRange.put(i, new int[]{0, l.text.length()});
            LinearLayout.LayoutParams rp = Page.full(l.paragraph && i > start ? ui.dp(14) : 0, ui.dp(10));
            TextMarks.Bar.inBox(row, t, ui, rp);
            row.addView(t, Page.full());
            TextView m = ui.text(Math.max(14, size - 3), ui.sub, Ui.REGULAR);
            m.setText(Ui.in(explain, l.meaning(explain)));
            m.setLineSpacing(0, 1.2f);
            Ui.bidi(m);
            row.addView(m, Page.full(ui.dp(2), 0));
            paragraphFirst.add(new int[]{i});
            paragraphView.add(row);
            page.content.addView(row, rp);
        }
    }

    /** A word tapped in sentence {@code line} at {@code place}: its meaning, with its sentence's translation and Play from here. */
    private void tapped(String word, int line, int place) {
        pos = line;
        updateBar();
        WordSheet.Extra x = new WordSheet.Extra();
        Lang explain = explain();
        x.translation = story.lines.get(line).meaning(explain);
        x.sentence = story.lines.get(line).text;
        x.text = x.sentence;
        x.at = place;
        x.glossary = new KeyWords(story.keywords);
        x.playFrom = () -> play(line);
        x.onLookup = (w, m) -> {
            if (!looked.containsKey(w)) {
                looked.put(w, m);
                lookedLine.put(w, line);
            }
        };
        // answered in the sheet: its row in the end check shows that answer (no second "Again" there)
        Stories.Story tappedIn = story;
        x.onRecalled = (w, knew) -> {
            if (story != tappedIn || !looked.containsKey(w)) return;
            WordSheet.Recall r = recallFor(w, explain);
            if (r.state == WordSheet.Recall.HIDDEN || r.state == WordSheet.Recall.SHOWN)
                r.state = knew ? WordSheet.Recall.KNEW : WordSheet.Recall.NOT_YET;
        };
        x.askRecall = true;
        if (!store.storyTranslations() && selected != line) {
            selected = line;
            rerender();
        }
        WordSheet.show(this, ui, word, lang, getString(R.string.stories), x);
    }

    // ------------------------------------------------------------------ reading aloud

    /** Where ▶ starts: the sentence the learner is at in this part, or the part's start once it was heard to its end. */
    private int startOfPlay() {
        int a = story.partStart(part), b = story.partStart(part + 1);
        return pos >= a && pos < b - 1 ? pos : a;
    }

    /** Reads the part aloud from sentence {@code from} to its end, marking each sentence as it is said. */
    private void play(int from) {
        Stories.Story s = story;
        if (s == null) return;
        int end = s.partStart(part + 1);
        if (from < s.partStart(part) || from >= end) from = s.partStart(part);
        List<String> lines = new ArrayList<>();
        for (int i = from; i < end; i++) lines.add(s.lines.get(i).text);
        int first = from, run = ++playRun;
        playing = true;
        setFab();
        Speech.speakAll(this, lines, lang, slow ? Ui.SLOW_RATE : 1f, new Speech.Progress() {
            @Override public void onLine(int i) {
                if (run != playRun || story != s) return;
                // the screen was switched off, and now another app is in front
                if (elsewhere()) {
                    Speech.stop();
                    return;
                }
                if (readOn.unsure()) page.scroll.postDelayed(() -> {
                    if (run == playRun && playing && elsewhere()) Speech.stop();
                }, ReadOn.BACK_MS);
                reading = first + i;
                pos = reading;
                markLine(reading, true);
                updateBar();
            }

            @Override public void onDone(boolean finished) {
                if (run != playRun) return;
                playing = false;
                reading = -1;
                if (story == s) {
                    markLine(-1, false);
                    if (finished) {
                        pos = end - 1;
                        updateBar();
                        if (end == s.lines.size()) reachedEnd();
                    }
                    saveProgress();                         // also in the dark: the place is kept
                    watch.again();
                }
                setFab();
            }
        });
    }

    /** The screen was switched off, and now the phone is used again with another app in front. */
    private boolean elsewhere() {
        return readOn.stopsAt(Speech.screenOn(this), Speech.locked(this), android.os.SystemClock.uptimeMillis());
    }

    private void setFab() {
        boolean show = story != null;
        page.scroll.setKeepScreenOn(show && playing);
        fab.setVisibility(show ? View.VISIBLE : View.GONE);
        // room under the last answers for the ▶ button (56dp and its 20dp margin), so it never covers one
        LinearLayout c = page.content;
        int bottom = ui.dp(show ? 96 : 28);
        if (c.getPaddingBottom() != bottom) c.setPadding(c.getPaddingLeft(), c.getPaddingTop(), c.getPaddingRight(), bottom);
        fab.setImageDrawable(Icons.of(playing ? Icons.Kind.PAUSE : Icons.Kind.PLAY, ui.onAccent));
        String d = getString(playing ? R.string.story_pause : R.string.story_play);
        fab.setContentDescription(d);
        fab.setTooltipText(d);
    }

    /** Marks sentence {@code i} as the one being said (-1: none), scrolling it into view when asked. */
    private void markLine(int i, boolean scroll) {
        if (marked != null && mark != null) marked.removeSpan(mark);
        marked = null;
        if (markedBar != null) markedBar.read(null);
        markedBar = null;
        TextView t = lineView.get(i);
        int[] r = lineRange.get(i);
        if (i < 0 || t == null || r == null || !(t.getText() instanceof Spannable)) return;
        if (mark == null) mark = new BackgroundColorSpan(ui.highlight);
        marked = (Spannable) t.getText();
        marked.setSpan(mark, r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        markedBar = (TextMarks.Bar) ((View) t.getParent()).getBackground();
        markedBar.read(r);
        if (scroll) t.post(() -> {
            Layout l = t.getLayout();
            if (l == null) return;
            int top = topIn(t) + l.getLineTop(l.getLineForOffset(r[0])), bottom = topIn(t) + l.getLineBottom(l.getLineForOffset(r[1]));
            int y = page.scroll.getScrollY(), h = page.scroll.getHeight();
            if (top < y + ui.dp(24) || bottom > y + h - ui.dp(96)) watch.glide(Math.max(0, top - h / 3));
        });
    }

    /** Where {@code v} is in the content, from its top. */
    private int topIn(View v) {
        int y = 0;
        View x = v;
        while (x != null && x != page.content) {
            y += x.getTop();
            x = x.getParent() instanceof View ? (View) x.getParent() : null;
        }
        return y;
    }

    private void scrollToSentence(int i) {
        page.scroll.post(() -> {
            TextView t = lineView.get(i);
            if (t == null) return;
            watch.to(Math.max(0, topIn(t) - ui.dp(16)));
        });
    }

    /**
     * Scrolled by the learner, or a page that fits on the screen looked at for a while: the learner is at the paragraph at
     * the top third of the screen (not while it is read aloud).
     */
    private void scrolled() {
        if (story == null || playing || paragraphView.isEmpty()) return;
        int at = -1, y = page.scroll.getScrollY(), h = page.scroll.getHeight();
        if (paragraphTops == null || paragraphTops.length != paragraphView.size()) {
            int[] tops = new int[paragraphView.size()];
            for (int k = 0; k < tops.length; k++) tops[k] = topIn(paragraphView.get(k));
            View last = paragraphView.get(tops.length - 1);
            lastBottom = tops[tops.length - 1] + last.getHeight();
            paragraphTops = tops;
        }
        for (int k = 0; k < paragraphTops.length; k++) if (paragraphTops[k] <= y + h / 3) at = paragraphFirst.get(k)[0];
        // the end of the part in view: the part was read
        if (lastBottom <= y + h) at = story.partStart(part + 1) - 1;
        if (at >= 0 && at != pos) {
            pos = at;
            updateBar();
        }
        if (at == story.lines.size() - 1) reachedEnd();
    }

    /** The end of the story was reached (scrolled to or heard): it is read, also with its questions still open. */
    private void reachedEnd() {
        if (story == null) return;
        long now = System.currentTimeMillis();
        if (!told) store.setLastText(lang, story.key(), now);          // Learn's "Read", also for a story read again
        told = true;
        if (endDone) return;
        endDone = true;
        store.setStoryRead(readKey(story));
        progress.readToEnd(readKey(story), now);
        store.setStoryProgress(progress);
    }

    private void updateBar() {
        if (story == null) return;
        bar.fraction = story.lines.isEmpty() ? 0 : (pos + 1f) / story.lines.size();
        bar.invalidate();
        bar.setContentDescription(getString(R.string.story_sentence_of, pos + 1, story.lines.size()));
    }

    // ------------------------------------------------------------------ the end

    /** After the last part: the score, the words looked up, practice, the next story. */
    private void end(Lang explain) {
        Stories.Story s = story;
        LinearLayout c = page.content;
        int done = 0, right = 0;
        for (int a : answers) {
            if (a < 0) continue;
            done++;
            if (a == 0) right++;
        }
        if (done == answers.length) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setBackground(ui.round(ui.surface, 18));
            card.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
            if (answers.length > 0) {
                TextView big = ui.text(30, right == answers.length ? ui.good : ui.accent, Ui.MEDIUM);
                big.setText(right + " / " + answers.length);
                card.addView(big);
                TextView d = ui.text(13, ui.sub, Ui.REGULAR);
                d.setText(getString(R.string.story_score_detail, s.minutes(), s.words()));
                d.setGravity(Gravity.CENTER);
                card.addView(d, wrap(ui.dp(4), 0));
                card.setContentDescription(getString(R.string.score, right, answers.length));
            } else {
                TextView d = ui.text(15, ui.text, Ui.MEDIUM);
                d.setText(getString(R.string.story_finished, s.minutes(), s.words()));
                card.addView(d);
            }
            c.addView(card, Page.full(ui.dp(10), ui.dp(8)));
        }

        if (!looked.isEmpty()) {
            c.addView(header(getString(R.string.story_looked_up, looked.size())), Page.full(ui.dp(12), ui.dp(6)));
            List<WordSheet.Recall> items = new ArrayList<>();
            for (String word : looked.keySet()) items.add(recallFor(word, explain));
            // "Save all" counts again when "Not yet" saved a word
            LinearLayout saveHolder = new LinearLayout(this);
            LinearLayout box = WordSheet.recallCheck(this, ui, lang, items, getString(R.string.stories), w -> {
                if (!isFinishing() && !isDestroyed() && story == s) saveAll(saveHolder, explain);
            });
            saveAll(saveHolder, explain);
            box.addView(saveHolder, wrap(ui.dp(8), 0));
            c.addView(box, Page.full(0, ui.dp(8)));
        }

        c.addView(header(getString(R.string.story_practise)), Page.full(ui.dp(12), ui.dp(6)));
        LinearLayout row = new LinearLayout(this);
        View order = ui.actionPill(Icons.Kind.PEN, getString(R.string.word_order));
        order.setOnClickListener(Ui.once(v -> drill(SentenceDrillActivity.MODE_ORDER)));
        row.addView(order, sp(0));
        View listen = ui.actionPill(Icons.Kind.EAR, getString(R.string.listening));
        listen.setOnClickListener(Ui.once(v -> drill(SentenceDrillActivity.MODE_LISTEN)));
        row.addView(listen, sp(ui.dp(8)));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        c.addView(hs, Page.full(0, ui.dp(10)));

        Stories.Story next = next(s);
        if (next != null) {
            TextView n = ui.pill(getString(R.string.story_next, next.title), true);
            n.setOnClickListener(Ui.once(v -> open(next)));
            c.addView(n, Page.full(ui.dp(4), 0));
        }
    }

    /** "Save all" under the end check: the looked-up words not saved yet, or "All saved" (drawn again in {@code holder}). */
    private void saveAll(LinearLayout holder, Lang explain) {
        holder.removeAllViews();
        Notebook nb = Store.notebook(this);
        int unsaved = 0;
        for (String word : looked.keySet()) if (WordSheet.saved(nb, lang, word, word, looked.get(word)) == null) unsaved++;
        TextView save = ui.pill(unsaved == 0 ? getString(R.string.story_all_saved) : getString(R.string.story_save_all), unsaved > 0);
        save.setEnabled(unsaved > 0);
        save.setOnClickListener(v -> {
            List<String> words = new ArrayList<>();
            for (String word : looked.keySet()) if (WordSheet.saved(nb, lang, word, word, looked.get(word)) == null) words.add(word);
            if (words.isEmpty()) {                    // all saved meanwhile: no "0 saved"
                saveAll(holder, explain);
                return;
            }
            int n = nb.saveAll(lang, words, word -> looked.get(word), getString(R.string.stories), System.currentTimeMillis(), false);
            // each with the story sentence it was looked up in, and its translation (one file write)
            for (String word : words) {
                Notebook.Card card = nb.get(lang, word);
                WordSheet.Recall r = recallFor(word, explain);
                if (card == null || r.sentence.isEmpty()) continue;
                card.example = r.sentence;
                card.exampleTr = r.translation;
            }
            nb.save();
            Toast.makeText(this, getString(R.string.story_saved_all, n), Toast.LENGTH_SHORT).show();
            rerender();
        });
        holder.addView(save);
    }

    /** The end check's entry for a looked-up word: its meaning and the story sentence it was tapped in. */
    private WordSheet.Recall recallFor(String word, Lang explain) {
        WordSheet.Recall r = recall.get(word);
        if (r != null) return r;
        Integer ln = lookedLine.get(word);
        Stories.Line l = ln == null || story == null || ln < 0 || ln >= story.lines.size() ? null : story.lines.get(ln);
        String m = looked.get(word);
        r = new WordSheet.Recall(word, m == null ? "" : m, l == null ? "" : l.text, l == null ? "" : l.meaning(explain));
        recall.put(word, r);
        return r;
    }

    /** The next story to read: the series' next episode, else the next one of the list not read yet, else the next one. */
    private Stories.Story next(Stories.Story s) {
        List<Stories.Story> all = Stories.upTo(Content.stories(lang), "C2");
        Set<String> read = store.storiesRead();
        if (s.series != null) {
            List<Stories.Story> eps = Stories.series(all).get(s.series);
            if (eps != null) for (Stories.Story x : eps) if (x.episode > s.episode) return x;
        }
        int at = all.indexOf(s);
        for (int i = 1; i < all.size(); i++) {
            Stories.Story x = all.get((at + i) % all.size());
            if (!read.contains(readKey(x))) return x;
        }
        return at >= 0 && at + 1 < all.size() ? all.get(at + 1) : null;
    }

    private void drill(String mode) {
        startActivity(new Intent(this, SentenceDrillActivity.class).putExtra(SentenceDrillActivity.EXTRA_MODE, mode)
                .putExtra(SentenceDrillActivity.EXTRA_STORY, story.key()));
    }

    /** A question with its answers in an order of its own (the right one is not always first). */
    private View question(int qi) {
        Stories.Question q = story.questions.get(qi);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        box.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        tappable(t, "", q.question, ui.text);
        box.addView(t, Page.full(0, ui.dp(8)));
        int chosen = answers[qi];
        for (int i : Stories.order(story.key(), round, qi, q.answers.size())) {
            TextView a = ui.text(15, ui.text, Ui.REGULAR);
            a.setMinHeight(ui.dp(48));
            a.setGravity(Gravity.CENTER_VERTICAL);
            a.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
            if (chosen < 0) {
                a.setBackground(ui.ripple(ui.outline(ui.bg, ui.line, 12), 12));
                a.setText(Ui.in(lang, q.answers.get(i)));
                a.setOnClickListener(v -> answer(qi, i));
            } else {
                boolean right = i == 0, picked = i == chosen;
                // marked, not only coloured (for colour blindness); answered, its words can be looked up too
                tappable(a, right ? "✓  " : picked ? "✗  " : "", q.answers.get(i), right ? ui.good : picked ? ui.danger : ui.text);
                a.setBackground(right ? ui.outline(ui.goodSoft, ui.good, 12)
                        : picked ? ui.outline(ui.bg, ui.danger, 12) : ui.outline(ui.bg, ui.line, 12));
                a.setContentDescription(TextUtils.concat(Ui.in(lang, q.answers.get(i)),
                        right ? ". " + getString(R.string.right_answer) : picked ? ". " + getString(R.string.wrong) : ""));
            }
            box.addView(a, Page.full(0, ui.dp(6)));
        }
        return box;
    }

    /** A question or an answer: a tap on a word gives its meaning, as in the story. */
    private void tappable(TextView t, String mark, String text, int color) {
        WordSheet.words(this, ui, t, mark + text, lang, (w, at) -> {
            WordSheet.Extra x = new WordSheet.Extra();
            x.sentence = text;
            x.text = text;
            x.at = at - mark.length();
            x.glossary = new KeyWords(story.keywords);
            x.onLookup = (word, m) -> looked.putIfAbsent(word, m);
            WordSheet.show(this, ui, w, lang, getString(R.string.stories), x);
        });
        t.setTextColor(color);
        if (color != ui.text) ((Spannable) t.getText()).setSpan(new android.text.style.ForegroundColorSpan(color), 0, t.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void answer(int qi, int i) {
        if (answers[qi] >= 0) return;
        answers[qi] = i;
        // a story read again: practice, but not counted again for the progress page
        if (!readBefore) Store.notebook(this).practiced(i == 0, System.currentTimeMillis());
        boolean all = true;
        int right = 0;
        for (int x : answers) {
            all &= x >= 0;
            if (x == 0) right++;
        }
        if (all) {
            reachedEnd();
            progress.finished(readKey(story), right, answers.length, System.currentTimeMillis());
        } else progress.answered(readKey(story), pos, answers, System.currentTimeMillis());
        store.setStoryProgress(progress);
        rerender();
        String good = story.questions.get(qi).answers.get(0);
        Feel.say(page.content, getString(i == 0 ? R.string.correct : R.string.wrong) + (i == 0 ? "" : ". " + getString(R.string.gq_right_answer, good)));
    }

    /** A thin progress bar, rounded. */
    private final class Bar extends View {
        float fraction;
        int track = ui.line, fill = ui.accent;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Bar(Context c) {
            super(c);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth(), rad = h / 2;
            paint.setColor(track);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, rad, rad, paint);
            float f = Math.max(0, Math.min(1, fraction));
            if (f <= 0) return;
            paint.setColor(fill);
            r.set(0, 0, Math.max(h, w * f), h);
            c.drawRoundRect(r, rad, rad, paint);
        }
    }
}
