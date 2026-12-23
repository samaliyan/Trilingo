package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Ready sentences for everyday situations in Germany and elsewhere (at the doctor's, at an office, the bank,
 * looking for a flat, a job interview, a phone call …) in the language being learned, each with its meaning,
 * a speaker, Save (to a folder named after the situation, so the notebook's review asks them) and Copy; a
 * word taps to its meaning. A search finds a sentence in any of the three languages; each situation can be
 * practised with the word-order and listening drills. "Cover" hides the sentences of a situation behind
 * their meaning: the learner says the sentence first, then taps to see (and hear) it. "Say from Persian" opens
 * Shadowing From Persian with the situation's sentences: only the meaning is shown, the learner says the
 * sentence, then hears it and sees it scored.
 */
public final class PhrasesActivity extends Activity {
    private static final String STATE_SITUATION = "situation";

    private Ui ui;
    private Store store;
    private Page page;
    private Lang lang;
    private Phrases.Situation situation;
    private EditText search;
    private LinearLayout results;
    private String restore;
    /** Where the list of situations was when one was opened. */
    private int listY;
    /** The search typed, kept while a situation is open and when Android closes the app in the background. */
    private String query = "";
    private UndoBar undoBar;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable find = () -> {
        if (situation == null && results != null) fill();
    };
    /** Cover: a situation's sentences are hidden behind their meanings until tapped. */
    private boolean cover;
    /** The sentences uncovered (by their text) in the situation open. */
    private final java.util.Set<String> uncovered = new java.util.HashSet<>();

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Net.start(this);                                 // the disk caches for pictures and meanings
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        lang = store.learning();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        page = new Page(this, ui, getString(R.string.phrases));
        undoBar = new UndoBar(this, ui);
        restore = saved == null ? null : saved.getString(STATE_SITUATION);
        if (saved != null) query = saved.getString("query", "");
        cover = getPreferences(MODE_PRIVATE).getBoolean("cover", false);
        java.util.ArrayList<String> u = saved == null ? null : saved.getStringArrayList("uncovered");
        if (u != null) uncovered.addAll(u);
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        page.content.addView(wait);
        Speech.warmUp(this);
        Lexicon.load(this, () -> runOnUiThread(() -> Content.load(this, () -> {
            if (isDestroyed()) return;
            if (restore != null) for (Phrases.Situation s : Content.phrases()) if (s.name.equals(restore)) situation = s;
            if (situation != null) open(situation);
            else list();
            List<Dialogues.Dialogue> talks = Content.dialogues();
            new Thread(() -> Phrases.prepare(talks), "phrases-search").start();
        })));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (situation != null) out.putString(STATE_SITUATION, situation.name);
        out.putString("query", search != null && situation == null ? search.getText().toString() : query);
        out.putStringArrayList("uncovered", new java.util.ArrayList<>(uncovered));
    }

    @Override protected void onPause() {
        // here, not in onStop: that runs after the next screen (Listen) has begun to speak
        // (beside another app on a split screen, Android 8 and 9 pause the one not touched: it goes on reading)
        if (!isInMultiWindowMode() || isFinishing()) Speech.stop();
        super.onPause();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (situation != null) {
            situation = null;
            list();
            int y = listY;
            page.scroll.post(() -> page.scroll.scrollTo(0, y));
            return;
        }
        super.onBackPressed();
    }

    /** The language of the sentences' meanings. */
    private Lang explain() {
        return Profile.translationLang(store, lang);
    }

    /** The situation's name: in Persian for who has the explanations in Persian. */
    private String name(Phrases.Situation s) {
        return store.explainLang() == Lang.FA ? s.nameFa : s.name;
    }

    // ------------------------------------------------------------------ the situations

    private void list() {
        page.title.setText(R.string.phrases);
        LinearLayout c = page.content;
        c.removeAllViews();
        List<Phrases.Situation> all = Content.phrases();
        if (all.isEmpty()) {
            TextView t = ui.text(15, ui.sub, Ui.REGULAR);
            t.setText(R.string.phrases_none);
            c.addView(t);
            return;
        }
        search = new EditText(this);
        search.setHint(R.string.phrases_search);
        search.setHintTextColor(ui.sub);
        search.setTextColor(ui.text);
        ui.textSize(search, 16);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setBackground(ui.outline(ui.surface, ui.fieldLine, 14));
        search.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        search.setMinHeight(ui.dp(48));
        Ui.bidi(search);
        search.setText(query);
        c.addView(search, Page.full(0, ui.dp(10)));
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        c.addView(results, Page.full());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) {
            }

            @Override public void onTextChanged(CharSequence s, int a, int b, int n) {
            }

            @Override public void afterTextChanged(Editable e) {
                handler.removeCallbacks(find);
                handler.postDelayed(find, e.length() == 0 ? 0 : 250);     // once the typing pauses
            }
        });
        fill();
    }

    private void fill() {
        LinearLayout c = results;
        c.removeAllViews();
        String q = search == null ? "" : Phrases.fold(search.getText().toString().trim());
        Lang explain = explain();
        if (!q.isEmpty()) {
            // what was looked for may be a situation ("doctor", "پزشک") or a conversation ("hotel"): those first
            List<Phrases.Situation> about = Phrases.situations(Content.phrases(), q);
            for (Phrases.Situation s : about) c.addView(situation(s), Page.full(0, ui.dp(8)));
            List<Dialogues.Dialogue> talks = Phrases.talks(Content.dialogues(), q, 5);
            for (Dialogues.Dialogue d : talks) c.addView(talk(d), Page.full(0, ui.dp(8)));
            int n = 0;
            for (Phrases.Situation s : Content.phrases())
                for (Phrases.Phrase p : s.phrases) {
                    if (n >= 40) break;
                    if (!Phrases.has(p.de, q) && !Phrases.has(p.en, q) && !Phrases.has(p.fa, q)) continue;
                    c.addView(phrase(p, s, explain, false), Page.full(0, ui.dp(8)));
                    n++;
                }
            if (n == 0 && about.isEmpty() && talks.isEmpty()) {
                TextView t = ui.text(15, ui.sub, Ui.REGULAR);
                t.setText(R.string.nothing_found);
                c.addView(t);
            }
            return;
        }
        for (Phrases.Situation s : Content.phrases()) c.addView(situation(s), Page.full(0, ui.dp(8)));
    }

    private View situation(Phrases.Situation s) {
        return card(name(s), getResources().getQuantityString(R.plurals.n_sentences, s.phrases.size(), s.phrases.size()), v -> open(s));
    }

    /** A conversation found by the search. */
    private View talk(Dialogues.Dialogue d) {
        return card(store.explainLang() == Lang.FA ? d.nameFa : d.name, getString(R.string.phrases_talk, d.level),
                v -> startActivity(new Intent(this, DialogueActivity.class).putExtra(DialogueActivity.EXTRA_ID, d.id)
                        .putExtra(DialogueActivity.EXTRA_LANG, lang.code)));
    }

    private View card(String title, String note, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackground(ui.ripple(ui.round(ui.surface, 18), 18));
        r.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        r.setMinimumHeight(ui.dp(60));
        TextView t = ui.lines(2, 16, ui.text, Ui.MEDIUM);
        t.setText(title);
        Ui.bidi(t);
        r.addView(t, Page.full());
        TextView n = ui.text(13, ui.sub, Ui.REGULAR);
        n.setText(note);
        r.addView(n);
        r.setContentDescription(Ui.marked(title + ". " + note));
        r.setOnClickListener(Ui.once(click));
        return r;
    }

    // ------------------------------------------------------------------ one situation

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void open(Phrases.Situation s) {
        if (situation != s) uncovered.clear();
        if (situation == null) listY = page.scroll.getScrollY();
        if (search != null) {
            query = search.getText().toString();
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
        }
        situation = s;
        Lang explain = explain();
        page.title.setText(name(s));
        LinearLayout c = page.content;
        c.removeAllViews();
        LinearLayout row = new LinearLayout(this);
        View order = ui.actionPill(Icons.Kind.PEN, getString(R.string.word_order));
        order.setOnClickListener(Ui.once(v -> drill(SentenceDrillActivity.MODE_ORDER)));
        row.addView(order);
        View listen = ui.actionPill(Icons.Kind.EAR, getString(R.string.listening));
        listen.setOnClickListener(Ui.once(v -> drill(SentenceDrillActivity.MODE_LISTEN)));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = ui.dp(8);
        row.addView(listen, sp);
        // say it from the meaning first: the sentences covered until tapped
        LinearLayout hide = ui.actionPill(Icons.Kind.CARDS, getString(cover ? R.string.phrases_uncover : R.string.phrases_cover));
        if (cover) hide.setBackground(ui.ripple(ui.outline(ui.accentSoft, ui.accent, 24), 24));
        hide.setContentDescription(getString(cover ? R.string.phrases_uncover_desc : R.string.phrases_cover_desc));
        hide.setOnClickListener(v -> {
            cover = !cover;
            uncovered.clear();
            getPreferences(MODE_PRIVATE).edit().putBoolean("cover", cover).apply();
            open(s);
        });
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.leftMargin = ui.dp(8);
        row.addView(hide, hp);
        // the same from the meaning, but heard and scored: Shadowing From Persian with this situation's sentences
        View say = ui.actionPill(Icons.Kind.MIC, getString(explain == Lang.FA ? R.string.phrases_say_fa : R.string.phrases_say_meaning));
        say.setContentDescription(getString(R.string.phrases_say_desc));
        say.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ShadowingActivity.class)
                .putExtra(ShadowingActivity.EXTRA_SITUATION, s.name)
                .putExtra(ShadowingActivity.EXTRA_FROM_MEANING, true)
                .putExtra(ShadowingActivity.EXTRA_LANG, lang.code))));
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        yp.leftMargin = ui.dp(8);
        row.addView(say, yp);
        // a conversation on the same subject: played with roles (read in the background the first time)
        DialogueActivity.load(this, () -> {
            if (isFinishing() || isDestroyed() || situation != s) return;
            List<Dialogues.Dialogue> about = Dialogues.about(DialogueActivity.loaded(), s.name);
            if (about.isEmpty()) return;
            View talk = ui.actionPill(Icons.Kind.BUBBLE, getString(R.string.dialogue_from_phrases));
            Intent it = new Intent(this, DialogueActivity.class);
            if (about.size() == 1) it.putExtra(DialogueActivity.EXTRA_ID, about.get(0).id);
            else it.putExtra(DialogueActivity.EXTRA_SITUATION, s.name);
            talk.setOnClickListener(Ui.once(v -> startActivity(it)));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.leftMargin = ui.dp(8);
            row.addView(talk, tp);
        });
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        c.addView(hs, Page.full(0, ui.dp(10)));
        if (cover) {
            TextView how = ui.text(14, ui.sub, Ui.REGULAR);
            how.setText(R.string.phrases_cover_how);
            how.setLineSpacing(0, 1.2f);
            c.addView(how, Page.full(0, ui.dp(10)));
        }
        for (Phrases.Phrase p : s.phrases) c.addView(phrase(p, s, explain, cover), Page.full(0, ui.dp(8)));
        page.scroll.post(() -> page.scroll.scrollTo(0, 0));
    }

    private void drill(String mode) {
        startActivity(new Intent(this, SentenceDrillActivity.class).putExtra(SentenceDrillActivity.EXTRA_MODE, mode)
                .putExtra(SentenceDrillActivity.EXTRA_SITUATION, situation.name));
    }

    /**
     * A sentence: tappable words, its meaning, speaker, Save and Copy. {@code covered}: the meaning first and the
     * sentence hidden (with its buttons) until "Show" is tapped, so the learner says it first.
     */
    private View phrase(Phrases.Phrase p, Phrases.Situation s, Lang explain, boolean covered) {
        String text = p.in(lang), meaning = p.in(explain);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 16));
        card.setPadding(ui.dp(14), ui.dp(8), ui.dp(4), ui.dp(4));
        boolean hidden = covered && !uncovered.contains(text);
        TextView t = ui.text(17, ui.text, Ui.MEDIUM);
        WordSheet.words(this, ui, t, text, lang, (w, at) -> {
            WordSheet.Extra x = new WordSheet.Extra();
            x.sentence = text;
            x.translation = meaning;
            x.text = text;
            x.at = at;
            WordSheet.show(this, ui, w, lang, s.name, x);
        });
        t.setPadding(0, 0, ui.dp(10), 0);
        TextView m = ui.text(covered ? 17 : 15, covered ? ui.text : ui.sub, covered ? Ui.MEDIUM : Ui.REGULAR);
        m.setText(meaning);
        Ui.bidi(m);
        m.setPadding(0, ui.dp(2), ui.dp(10), 0);
        if (covered) {
            // the meaning on top, the sentence under it once shown
            card.addView(m, Page.full());
            t.setPadding(0, ui.dp(4), ui.dp(10), 0);
            card.addView(t, Page.full());
        } else {
            card.addView(t, Page.full());
            card.addView(m, Page.full());
        }
        TextView show = ui.text(15, ui.accent, Ui.MEDIUM);
        show.setText(R.string.phrases_show);
        show.setGravity(Gravity.CENTER_VERTICAL);
        show.setMinHeight(ui.dp(48));
        show.setPadding(0, 0, ui.dp(10), 0);
        show.setContentDescription(getString(R.string.phrases_show_desc, meaning));
        show.setBackground(ui.ripple(ui.plain(ui.surface, 12), 12));
        card.addView(show, Page.full(ui.dp(4), ui.dp(4)));
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        ImageButton speak = ui.speakButton(text, lang);
        actions.addView(speak, ui.speakParams());
        Notebook nb = Store.notebook(this);
        String folder = s.name;
        boolean saved = nb.isSaved(lang, text);
        ImageButton star = ui.iconButton(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent,
                getString(saved ? R.string.unsave_word : R.string.save_word));
        star.setOnClickListener(v -> {
            Runnable update = () -> {
                boolean on = nb.isSaved(lang, text);
                star.setImageDrawable(Icons.of(on ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent));
                star.setContentDescription(getString(on ? R.string.unsave_word : R.string.save_word));
            };
            if (!nb.isSaved(lang, text)) {
                if (undoBar.takeBack(Notebook.Card.key(lang, text))) {
                    update.run();
                    return;
                }
                nb.save(lang, text, meaning, folder, System.currentTimeMillis());
                Toast.makeText(this, getString(R.string.saved_to, folder), Toast.LENGTH_SHORT).show();
            } else {
                // with Undo: the review progress and the folder come back with it
                Notebook.Removed removed = nb.remove(lang, text, System.currentTimeMillis());
                undoBar.show(getString(R.string.sentence_unsaved), Notebook.Card.key(lang, text), () -> {
                    if (isFinishing() || isDestroyed()) return;
                    nb.undoRemove(removed);
                    // the list drawn again meanwhile (Cover, a search): its own star shows it
                    if (star.isAttachedToWindow()) update.run();
                    else if (situation != null) open(situation);
                    else fill();
                });
            }
            update.run();
        });
        actions.addView(star, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, getString(R.string.copy));
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(text, text));
            // Android 13 and later show their own note of a copy
            if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        });
        actions.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.addView(actions, Page.full());
        card.setContentDescription(text + ". " + meaning);
        show.setVisibility(hidden ? View.VISIBLE : View.GONE);
        t.setVisibility(hidden ? View.GONE : View.VISIBLE);
        actions.setVisibility(hidden ? View.GONE : View.VISIBLE);
        if (hidden) card.setContentDescription(meaning);
        show.setOnClickListener(v -> {
            uncovered.add(text);
            show.setVisibility(View.GONE);
            t.setVisibility(View.VISIBLE);
            actions.setVisibility(View.VISIBLE);
            card.setContentDescription(text + ". " + meaning);
            // heard as it is shown, to compare with what was said
            if (Speech.has(lang)) Speech.speak(this, text, lang, 1f);
            t.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
        });
        return card;
    }
}
