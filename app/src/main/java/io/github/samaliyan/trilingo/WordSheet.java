package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Intent;
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * A word tapped in a story or a phrase: its dictionary form and meaning from the built-in dictionary (no
 * network, at once; a word it lacks is looked up online in the sheet), with Listen, Save (to a folder of the
 * notebook, any word), Translate sentence and Open in Translate for everything else (examples, pictures,
 * the grammar).
 */
final class WordSheet {
    private WordSheet() {
    }

    /**
     * The word's dictionary form and its entry: "trinke" → trinken, "Kollegen" → Kollege; null when none, also when
     * only the last part of a compound is known (Gesundheitsamt is no "Amt": see {@link Resolver#lastPart}).
     */
    static Lookup find(String word, Lang lang, long now) {
        return Lexicon.inText().find(word, lang, now).entry;
    }

    /** "das Amt – office" for Gesundheitsamt, or null. */
    static String lastPart(String word, java.util.Set<Lang> langs) {
        Resolver.LastPart p = Lexicon.resolver().lastPart(word);
        return p == null ? null : part(Lexicon.dictionary(p.base, Lang.DE, true, 0), Lang.DE, langs);
    }

    /** A known part of a word with its meaning: "das Amt – office", "winken – wave"; null without one. */
    private static String part(Lookup l, Lang lang, java.util.Set<Lang> langs) {
        if (l == null) return null;
        Nouns.Info n = lang != Lang.DE || Lexicon.nouns() == null || !Character.isUpperCase(l.query.charAt(0)) ? null : Lexicon.nouns().exact(l.query);
        String summary = Shown.meaning(Notebook.summary(l), lang, langs);
        return (n == null ? "" : n.articles() + " ") + l.query + (summary.isEmpty() ? "" : " – " + summary.replace("\n", " · "));
    }

    /** What a story adds to a tapped word: its sentence's translation, the story's own key words, Play from here. */
    static final class Extra {
        /** The translation of the word's sentence (shown under the meaning), or null. */
        String translation;
        /** The story's key words, whose meaning comes before the dictionary's, or null. */
        KeyWords glossary;
        /** Reads the story aloud from the word's sentence, or null. */
        Runnable playFrom;
        /** Told the word shown and its meaning when the sheet opens with a meaning (the words looked up). */
        java.util.function.BiConsumer<String, String> onLookup;
        /** The sentence the word was tapped in: kept with the word when it is saved (review "In a sentence"). */
        String sentence;
        /** The text the word stands in and its place there: they say which word is meant ("kommt … an", ihre Angaben). */
        String text;
        int at = -1;
        /** The reader: whether the word is marked known, and how to change that (null: no such button). */
        Boolean known;
        java.util.function.Consumer<Boolean> setKnown;
        /** Told when the word was saved or marked (the reader colours it again). */
        Runnable onChange;
        /**
         * A saved word that is due for review asks first whether the learner remembers it (the meaning hidden),
         * and their answer counts as its review.
         */
        boolean askRecall;
        /**
         * Told the word shown and whether the learner knew it, after the "Do you remember it?" answer: the screen
         * marks the word's row in its "Check my words" answered (one forgetting counts once, not again there).
         */
        java.util.function.BiConsumer<String, Boolean> onRecalled;
        /**
         * The spelling Save keeps the word under, when it is not the one shown, and the meaning shown and saved
         * (the class plan's "das Leben" beside "leben", which the saved words do not tell apart by case); null:
         * as found in the dictionary.
         */
        String saveAs, meaning;
        /** Where the word is saved: null for the saved words (My class keeps its own: {@link ClassWords}). */
        Notebook notebook;
        /** Asked before Save (false: not saved; the screen has said why); null: always saved. */
        java.util.function.BooleanSupplier canSave;
    }

    /** The saved card for a word shown with its meaning, also under the title an earlier version gave it; or null. */
    static Notebook.Card saved(Notebook nb, Lang lang, String shown, String written, String meaning) {
        return SavedCard.find(nb, Lexicon.inText(), Lexicon.resolver(), lang, shown, written, meaning);
    }

    static void show(Activity a, Ui ui, String word, Lang lang, String folder) {
        show(a, ui, word, lang, folder, null);
    }

    static void show(Activity a, Ui ui, String word, Lang lang, String folder, Extra extra) {
        long now = System.currentTimeMillis();
        String text = extra == null ? null : extra.text != null ? extra.text : extra.sentence;
        WordInText.Found f = Lexicon.inText().find(word, lang, text, extra == null || extra.text == null ? -1 : extra.at, now);
        // the story's own key word first: written for this text ("zwei Bund Petersilie"), or in no dictionary (a place)
        KeyWords.Said said = KeyWords.said(extra == null ? null : extra.glossary, text, extra == null || extra.text == null ? -1 : extra.at, word, f,
                extra == null ? null : extra.meaning, Lexicon.resolver(), lang);
        String shown = said.word, meaning = said.meaning;
        // "heiße → heißen": the word as tapped, then the form the sheet is about
        String subtitle = shown.equalsIgnoreCase(f.written) ? lang.label : a.getString(R.string.sheet_form, f.written, shown, lang.label);
        Sheet s = new Sheet(a, ui, shown, subtitle);
        Notebook nb = extra != null && extra.notebook != null ? extra.notebook : Store.notebook(a);
        // due now for a review; not a word saved a moment ago (a new card is due at once, see Reading.recallDue)
        Notebook.Card card = saved(nb, lang, shown, word, meaning), due = extra != null && extra.askRecall && Reading.recallDue(card, now) ? card : null;
        // everything below the question while the learner tries to remember the word
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        // the meaning saved with the word: the online one, once found, when the dictionary has none
        String[] meant = {meaning};
        if (due != null) {
            content.setVisibility(View.GONE);
            s.body.addView(recallAsk(a, ui, nb, due, content, () -> {
                if (extra.onLookup != null && !meant[0].isEmpty()) extra.onLookup.accept(shown, meant[0]);
            }, knew -> {
                if (extra.onRecalled != null) extra.onRecalled.accept(shown, knew);
                if (extra.onChange != null) extra.onChange.run();
            }));
        } else if (extra != null && extra.onLookup != null && !meaning.isEmpty()) extra.onLookup.accept(shown, meaning);
        s.body.addView(content, Page.full());
        TextView m = ui.text(17, meaning.isEmpty() ? ui.sub : ui.text, Ui.REGULAR);
        boolean name = meaning.isEmpty() && f.name, lookUp = meaning.isEmpty() && !name && online(a);
        // shown in the languages chosen in Settings; saved with all of them
        java.util.Set<Lang> langs = new Store(a).shownTranslations();
        m.setText(name ? a.getString(R.string.sheet_name)
                : meaning.isEmpty() ? a.getString(lookUp ? R.string.word_looking_up : R.string.word_no_offline)
                : Shown.meaning(meaning, lang, langs));
        m.setLineSpacing(0, 1.2f);
        Ui.bidi(m);
        m.setPadding(ui.dp(22), ui.dp(4), ui.dp(22), ui.dp(12));
        m.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(m, Page.full());
        // a word of which the dictionary has a part only (Gesundheitsamt: das Amt): said as that, the word itself is
        // looked up; and what the dictionary says besides the story's own meaning
        String part = part(said.part, lang, langs), also = said.also(lang, langs);
        if (part != null || !also.isEmpty()) {
            TextView c = ui.text(15, ui.sub, Ui.REGULAR);
            // Frau Klein: a name; as a word: klein
            c.setText(part != null ? a.getString(name ? R.string.sheet_name_word : R.string.sheet_contains, part) : a.getString(R.string.sheet_also, also));
            c.setLineSpacing(0, 1.2f);
            Ui.bidi(c);
            c.setPadding(ui.dp(22), 0, ui.dp(22), ui.dp(12));
            content.addView(c, Page.full());
        }
        if (lookUp) {
            // not in the built-in dictionary (a word from the news, a rare form): the translation service, here
            int service = new Store(a).service();
            // on the pool for meanings (not the one translations and the reader's pages use), and given up once
            // the card is closed
            Engine.How how = new Engine.How();
            how.wanted = s::wanted;
            // only shown: a card saved with it gets its meaning later
            java.util.function.Consumer<Lookup> show = l -> {
                boolean guess = LookupFlow.showsGuess(l);
                String seen = Shown.meaning(Notebook.summary(l), lang, langs);
                m.setText(guess ? a.getString(R.string.unknown_guess_note) + "\n" + seen : seen);
                m.setTextColor(guess ? ui.sub : ui.text);
                Ui.bidi(m);
            };
            // an answer the service is asked about once more, or the other one's: the last one takes its place
            how.early = l -> Net.MAIN.post(() -> {
                if (s.isShowing() && !LookupFlow.noMeaning(l)) show.accept(l);
            });
            Net.run(Net.MEANINGS, s::wanted, () -> lookOnline(shown, lang, service, how), (found, err) -> {
                if (!s.isShowing()) return;
                if (found != null && (LookupFlow.showsGuess(found) || how.open && !LookupFlow.noMeaning(found))) {
                    show.accept(found);
                    return;
                }
                String mm = found == null || LookupFlow.noMeaning(found) ? "" : Notebook.summary(found);
                if (mm.isEmpty()) {
                    m.setTextColor(ui.sub);
                    m.setText(err != null && Engine.isOffline(err) ? R.string.word_no_offline : R.string.word_not_found);
                    return;
                }
                meant[0] = mm;
                m.setText(Shown.meaning(mm, lang, langs));
                m.setTextColor(ui.text);
                Ui.bidi(m);
                if (due == null && extra != null && extra.onLookup != null) extra.onLookup.accept(shown, mm);
            });
        }
        teach(a, ui, content, said.entry, shown, lang);
        if (extra != null && extra.translation != null && !extra.translation.isEmpty())
            content.addView(sentenceBox(ui, a, extra.translation), sentenceParams(ui));

        // the actions wrap onto a second row on a narrow screen (none hidden off the side)
        PracticeActivity.Flow actions = new PracticeActivity.Flow(a, ui.dp(8));
        actions.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(16));
        // Save first and filled: the sheet's main action, for any word (a meaning still missing is filled in later)
        String keep = extra != null && extra.saveAs != null ? extra.saveAs : shown;
        java.util.function.BooleanSupplier isSaved = () -> extra != null && extra.saveAs != null ? nb.isSaved(lang, keep)
                : saved(nb, lang, keep, word, meaning) != null;
        boolean saved = isSaved.getAsBoolean();
        LinearLayout save = ui.actionPill(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR,
                a.getString(saved ? R.string.saved_word : R.string.save_word), !saved);
        save.setOnClickListener(v -> {
            if (isSaved.getAsBoolean()) return;
            if (extra != null && extra.canSave != null && !extra.canSave.getAsBoolean()) return;
            nb.save(lang, keep, meant[0], folder, System.currentTimeMillis());
            if (extra != null && extra.sentence != null && !extra.sentence.isEmpty())
                nb.setExample(nb.get(lang, keep), extra.sentence, extra.translation);
            if (meant[0].isEmpty()) Backfill.start(a);          // its meaning from the translation service later
            if (extra != null && extra.onChange != null) extra.onChange.run();
            Toast.makeText(a, folder.isEmpty() ? a.getString(R.string.saved_word)
                    : a.getString(R.string.saved_to, folder), Toast.LENGTH_SHORT).show();
            s.dismiss();
        });
        actions.addView(save, gap(ui));
        View listen = ui.actionPill(Icons.Kind.SPEAK, a.getString(R.string.listen));
        listen.setOnClickListener(v -> Speech.speak(a, shown, lang));
        actions.addView(listen, gap(ui));
        if (extra != null && extra.sentence != null && (extra.translation == null || extra.translation.isEmpty())
                && Stories.words(extra.sentence).size() >= 2 && extra.sentence.length() <= Text.MAX_LEN) {
            // the sentence the word was tapped in, translated online (the reader's texts come with none)
            LinearLayout tr = ui.actionPill(Icons.Kind.GLOBE, a.getString(R.string.translate_sentence));
            String sentence = extra.sentence;
            tr.setOnClickListener(v -> {
                Lang want = Profile.translationLang(new Store(a), lang);
                String cached = SENTENCES.get(want.code + "\n" + sentence);      // in the language asked for now
                if (cached != null) {
                    showSentence(a, ui, content, actions, tr, extra, cached);
                    return;
                }
                if (!online(a) && !OnPhone.stays(sentence)) {
                    Toast.makeText(a, R.string.error_offline, Toast.LENGTH_SHORT).show();
                    return;
                }
                tr.setEnabled(false);
                tr.setAlpha(0.5f);
                int service = new Store(a).service();
                Engine.How how = new Engine.How();
                how.wanted = s::wanted;
                Net.run(Net.MEANINGS, s::wanted, () -> translation(lookOnline(sentence, lang, service, how), lang, want), (t, err) -> {
                    if (!s.isShowing()) return;
                    if (t == null || t.isEmpty()) {
                        tr.setEnabled(true);
                        tr.setAlpha(1f);
                        Toast.makeText(a, err != null && Engine.isOffline(err) ? R.string.error_offline
                                : R.string.sentence_not_translated, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    remember(want.code + "\n" + sentence, t);
                    showSentence(a, ui, content, actions, tr, extra, t);
                });
            });
            actions.addView(tr, gap(ui));
        }
        if (extra != null && extra.playFrom != null) {
            View play = ui.actionPill(Icons.Kind.PLAY, a.getString(R.string.story_play_from_here));
            play.setOnClickListener(v -> {
                s.dismiss();
                extra.playFrom.run();
            });
            actions.addView(play, gap(ui));
        }
        if (extra != null && extra.sentence != null && (lang == Lang.DE || lang == Lang.EN)
                && Stories.words(extra.sentence).size() >= 2 && Stories.words(extra.sentence).size() <= 25) {
            // say the sentence after the voice, scored word by word
            View shadow = ui.actionPill(Icons.Kind.MIC, a.getString(R.string.shadow_this));
            String sentence = extra.sentence;
            shadow.setOnClickListener(v -> {
                s.dismiss();
                String tr = extra.translation;          // as translated in the sheet meanwhile, if it was
                a.startActivity(new android.content.Intent(a, ShadowingActivity.class)
                        .putExtra(ShadowingActivity.EXTRA_SENTENCE, sentence)
                        .putExtra(ShadowingActivity.EXTRA_MEANING, tr == null ? "" : tr)
                        .putExtra(ShadowingActivity.EXTRA_LANG, lang.code));
            });
            actions.addView(shadow, gap(ui));
        }
        if (extra != null && extra.setKnown != null && extra.known != null) {
            boolean k = extra.known;
            LinearLayout kn = ui.actionPill(k ? Icons.Kind.CLOSE : Icons.Kind.CHECK,
                    a.getString(k ? R.string.reader_not_known : R.string.reader_i_know));
            kn.setOnClickListener(v -> {
                extra.setKnown.accept(!k);
                if (extra.onChange != null) extra.onChange.run();
                s.dismiss();
            });
            actions.addView(kn, gap(ui));
        }
        View open = ui.actionPill(Icons.Kind.SEARCH, a.getString(R.string.open_translate));
        open.setOnClickListener(v -> {
            s.dismiss();
            a.startActivity(MainActivity.internal(a).putExtra(MainActivity.EXTRA_TEXT, shown)
                    .putExtra(MainActivity.EXTRA_LANG, lang.code).putExtra(MainActivity.EXTRA_MEANING, meant[0]));
            // (no CLEAR_TOP: a Translate screen under the reader would close it; Back comes back to it)
        });
        actions.addView(open, gap(ui));
        content.addView(actions, Page.full());
        s.show();
    }

    /** Sentences translated in a sheet this session (language + "\n" + sentence → translation), the newest 40. */
    private static final java.util.Map<String, String> SENTENCES = new java.util.LinkedHashMap<String, String>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) {
            return size() > 40;
        }
    };

    private static void remember(String key, String translation) {
        SENTENCES.put(key, translation);
    }

    /** The translation service's answer for {@code q} (a word or a sentence), on a background thread. */
    private static Lookup lookOnline(String q, Lang lang, int service, Engine.How how) throws Exception {
        Engine e = new Engine(Engine.NET);
        // (a sentence the phone translated before stays there: only the phone may do it again)
        if (OnPhone.stays(q)) e.fallback = OnDevice::translate;
        try {
            return e.translate(q, lang, service, System.currentTimeMillis(), how);
        } finally {
            e.shutdown();
        }
    }

    /** A sentence's translation from a lookup: in {@code want} if there, else the first other one; null for none. */
    static String translation(Lookup l, Lang from, Lang want) {
        if (l == null || MainActivity.echoes(l)) return null;
        String first = null;
        for (Lookup.Result r : l.results) {
            if (r.text.isEmpty() || r.lang == from) continue;
            if (r.lang == want) return r.text;
            if (first == null) first = r.text;
        }
        return first;
    }

    /** The sentence's translation, under the meaning (in place of the Translate sentence button). */
    private static void showSentence(Activity a, Ui ui, LinearLayout content, View actions, View button, Extra extra, String t) {
        extra.translation = t;                          // kept with the word if it is saved now
        actions.post(() -> {
            if (button.getParent() != null) ((ViewGroup) button.getParent()).removeView(button);
            int at = content.indexOfChild(actions);
            content.addView(sentenceBox(ui, a, t), at < 0 ? content.getChildCount() : at, sentenceParams(ui));
        });
    }

    private static TextView sentenceBox(Ui ui, Activity a, String t) {
        TextView tr = ui.text(15, ui.sub, Ui.REGULAR);
        tr.setText(t);
        tr.setLineSpacing(0, 1.2f);
        Ui.bidi(tr);
        tr.setBackground(ui.round(ui.surface, 14));
        tr.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        tr.setTextIsSelectable(true);
        return tr;
    }

    private static LinearLayout.LayoutParams sentenceParams(Ui ui) {
        LinearLayout.LayoutParams tp = Page.full(0, ui.dp(14));
        tp.leftMargin = ui.dp(16);
        tp.rightMargin = ui.dp(16);
        return tp;
    }

    private static boolean online(android.content.Context c) {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        return cm != null && cm.getActiveNetwork() != null;
    }

    /**
     * "Do you remember it?" for a due saved word, with Show; once shown, "Not yet" and "I knew it" answer the
     * card's review (once) and the sheet's content (the meaning, the actions) appears; {@code onAnswer} is told
     * after the answer whether the learner knew it (the reader colours the word again).
     */
    private static View recallAsk(Activity a, Ui ui, Notebook nb, Notebook.Card card, View content, Runnable shownNow,
                                  java.util.function.Consumer<Boolean> onAnswer) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.accentSoft, 16));
        box.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        TextView q = ui.text(16, ui.text, Ui.MEDIUM);
        q.setText(R.string.recall_ask);
        box.addView(q);
        TextView hint = ui.text(13, ui.sub, Ui.REGULAR);
        hint.setText(R.string.recall_ask_hint);
        hint.setLineSpacing(0, 1.15f);
        box.addView(hint, Page.full(ui.dp(2), ui.dp(10)));
        LinearLayout row = new LinearLayout(a);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView show = ui.pill(a.getString(R.string.recall_show), true);
        row.addView(show, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48)));
        box.addView(row, Page.full());
        boolean[] answered = {false};
        show.setOnClickListener(v -> {
            content.setVisibility(View.VISIBLE);
            shownNow.run();
            row.removeAllViews();
            q.setText(R.string.recall_did_you);
            hint.setVisibility(View.GONE);
            TextView no = ui.pill(a.getString(R.string.recall_not_yet), false);
            TextView yes = ui.pill(a.getString(R.string.recall_knew), true);
            View.OnClickListener grade = b -> {
                if (answered[0]) return;
                answered[0] = true;
                boolean knew = b == yes;
                nb.answer(card, knew ? Notebook.GOOD : Notebook.AGAIN, System.currentTimeMillis());
                Feel.tick(b);
                row.removeAllViews();
                q.setText(knew ? R.string.recall_well_done : R.string.recall_again_soon);
                q.announceForAccessibility(q.getText());
                onAnswer.accept(knew);
            };
            no.setOnClickListener(grade);
            yes.setOnClickListener(grade);
            row.addView(no, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
            LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(0, ui.dp(48), 1);
            yp.leftMargin = ui.dp(10);
            row.addView(yes, yp);
        });
        LinearLayout.LayoutParams bp = Page.full(ui.dp(4), ui.dp(12));
        bp.leftMargin = ui.dp(16);
        bp.rightMargin = ui.dp(16);
        box.setLayoutParams(bp);
        return box;
    }

    /** A word looked up while reading, for the check after it: its meaning stays hidden until tapped. */
    static final class Recall {
        static final int HIDDEN = 0, SHOWN = 1, KNEW = 2, NOT_YET = 3;
        final String word, meaning, sentence, translation;
        /** Where the learner is with it (kept by the screen across a new drawing). */
        int state = HIDDEN;

        Recall(String word, String meaning, String sentence, String translation) {
            this.word = word;
            this.meaning = meaning;
            this.sentence = sentence == null ? "" : sentence;
            this.translation = translation == null ? "" : translation;
        }
    }

    /**
     * "Do you still know them?": each looked-up word with its sentence and its meaning hidden; a tap shows the
     * meaning, then "Knew it" or "Not yet" ("Not yet" saves the word with its sentence, to review it, or brings a
     * saved one back soon); {@code onSaved} (or null) is told the word after a "Not yet" changed the notebook.
     */
    static LinearLayout recallCheck(Activity a, Ui ui, Lang lang, List<Recall> items, String folder,
                                    java.util.function.Consumer<String> onSaved) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        box.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(R.string.recall_check_intro);
        intro.setLineSpacing(0, 1.15f);
        box.addView(intro, Page.full(0, ui.dp(6)));
        for (Recall r : items) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, ui.dp(6), 0, ui.dp(6));
            recallRow(a, ui, lang, row, r, folder, onSaved);
            box.addView(row, Page.full());
        }
        return box;
    }

    private static void recallRow(Activity a, Ui ui, Lang lang, LinearLayout row, Recall r, String folder,
                                  java.util.function.Consumer<String> onSaved) {
        row.removeAllViews();
        row.setBackground(null);
        row.setOnClickListener(null);
        row.setClickable(false);
        TextView w = ui.text(16, ui.text, Ui.MEDIUM);
        String mark = r.state == Recall.KNEW ? "  ✓" : r.state == Recall.NOT_YET ? "  ★" : "";
        w.setText(r.word + mark);
        row.addView(ui.withSpeaker(w, r.word, lang), Page.full());
        if (!r.sentence.isEmpty()) {
            TextView sn = ui.text(14, ui.sub, Ui.REGULAR);
            android.text.SpannableString ss = new android.text.SpannableString(r.sentence);
            int i = r.sentence.toLowerCase(Locale.ROOT).indexOf(r.word.toLowerCase(Locale.ROOT));
            if (i >= 0) ss.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), i, i + r.word.length(), 0);
            sn.setText(ss);
            sn.setLineSpacing(0, 1.15f);
            row.addView(sn, Page.full(ui.dp(2), 0));
        }
        if (r.state == Recall.HIDDEN) {
            TextView tap = ui.pill(a.getString(R.string.recall_tap_meaning), false);
            tap.setContentDescription(a.getString(R.string.recall_tap_meaning_desc, r.word));
            tap.setOnClickListener(v -> {
                // answered meanwhile in the word's own sheet: drawn as it is now, not asked again
                if (r.state == Recall.HIDDEN) r.state = Recall.SHOWN;
                recallRow(a, ui, lang, row, r, folder, onSaved);
            });
            row.addView(tap, wrapTop(ui));
            return;
        }
        TextView m = ui.text(15, ui.text, Ui.REGULAR);
        m.setText(r.meaning);
        m.setLineSpacing(0, 1.15f);
        Ui.bidi(m);
        row.addView(m, Page.full(ui.dp(4), 0));
        if (r.state != Recall.SHOWN) {
            TextView done = ui.text(13, r.state == Recall.KNEW ? ui.good : ui.sub, Ui.MEDIUM);
            done.setText(r.state == Recall.KNEW ? R.string.recall_knew_short : R.string.recall_saved_review);
            row.addView(done, Page.full(ui.dp(4), 0));
            return;
        }
        LinearLayout b = new LinearLayout(a);
        TextView no = ui.pill(a.getString(R.string.recall_not_yet), false);
        TextView yes = ui.pill(a.getString(R.string.recall_knew_short), true);
        no.setOnClickListener(v -> {
            if (r.state != Recall.SHOWN) {
                recallRow(a, ui, lang, row, r, folder, onSaved);
                return;
            }
            // saved now, or (saved before) answered "Again" once: it comes back soon
            Notebook.Card card = saved(Store.notebook(a), lang, r.word, r.word, r.meaning);
            boolean changed = Reading.notYet(Store.notebook(a), lang, card == null ? r.word : card.word, r.meaning, folder, r.sentence, r.translation,
                    System.currentTimeMillis());
            r.state = Recall.NOT_YET;
            recallRow(a, ui, lang, row, r, folder, onSaved);
            if (changed && onSaved != null) onSaved.accept(r.word);
        });
        yes.setOnClickListener(v -> {
            if (r.state != Recall.SHOWN) {
                recallRow(a, ui, lang, row, r, folder, onSaved);
                return;
            }
            Feel.tick(v);
            r.state = Recall.KNEW;
            recallRow(a, ui, lang, row, r, folder, onSaved);
        });
        b.addView(no, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(0, ui.dp(48), 1);
        yp.leftMargin = ui.dp(10);
        b.addView(yes, yp);
        row.addView(b, Page.full(ui.dp(6), 0));
    }

    private static LinearLayout.LayoutParams wrapTop(Ui ui) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ui.dp(48));
        p.topMargin = ui.dp(6);
        return p;
    }

    /**
     * What helps the word stick, under its meaning, only when the app knows it: a German noun's article (in its
     * colour) and plural, a "Watch out" note for a false friend, and the parts of a compound (Kühl + Schrank).
     */
    private static void teach(Activity a, Ui ui, LinearLayout into, Lookup l, String shown, Lang lang) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(22), 0, ui.dp(22), 0);
        if (lang == Lang.DE && !shown.isEmpty() && Character.isUpperCase(shown.charAt(0)) && !shown.contains(" ")) {
            Nouns nouns = Lexicon.nouns();
            Nouns.Info n = nouns == null ? null : nouns.exact(shown);
            if (n != null) {
                android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
                String arts = n.articles();
                if (n.pluralOnly) appendArticle(b, "die", ui.sub);
                else {
                    String[] parts = arts.split(" / ");
                    for (int i = 0; i < parts.length; i++) {
                        if (i > 0) b.append(" / ");
                        appendArticle(b, parts[i], articleColor(ui, parts[i]));
                    }
                }
                b.append(' ').append(n.afterArticle(n.noun));
                String pl = n.pluralOnly ? "" : n.pluralsShown();
                if (!pl.isEmpty()) {
                    b.append("   ·   ").append(a.getString(R.string.plural)).append(": ");
                    appendArticle(b, "die", ui.sub);
                    b.append(' ').append(pl);
                }
                TextView t = ui.text(15, ui.text, Ui.REGULAR);
                t.setText(b);
                t.setLineSpacing(0, 1.15f);
                box.addView(t, Page.full(0, ui.dp(8)));
            }
            Resolver r = Lexicon.resolver();
            Compounds.Split cs = r == null || r.compounds == null || shown.length() < 7 ? null : r.compounds.split(shown, true);
            if (cs != null && !cs.corrected && cs.parts.size() > 1) {
                StringBuilder parts = new StringBuilder();
                for (Compounds.Part p : cs.parts) {
                    if (parts.length() > 0) parts.append(" + ");
                    parts.append(Compounds.capital(p.base));
                }
                TextView t = ui.text(14, ui.sub, Ui.REGULAR);
                t.setText(a.getString(R.string.word_sheet_parts, parts));
                box.addView(t, Page.full(0, ui.dp(8)));
            }
        }
        FalseFriends ff = FalseFriends.get();
        Lang explain = new Store(a).explainLang();
        String note = ff == null || l == null ? null : ff.note(l, explain);
        if (note != null) {
            LinearLayout w = new LinearLayout(a);
            w.setOrientation(LinearLayout.VERTICAL);
            w.setBackground(ui.outline(ui.surface, ui.langColor(Lang.DE), 14));
            w.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
            TextView label = ui.line(13, ui.langColor(Lang.DE), Ui.MEDIUM);
            label.setText(R.string.false_friend);
            w.addView(label);
            TextView t = ui.text(14, ui.text, Ui.REGULAR);
            t.setText(explain == Lang.FA ? Grammar.isolateLatin(note) : note);
            t.setLineSpacing(0, 1.2f);
            GrammarViews.direction(t, explain);
            w.addView(t, Page.full(ui.dp(2), 0));
            box.addView(w, Page.full(0, ui.dp(10)));
        }
        if (box.getChildCount() > 0) into.addView(box, Page.full());
    }

    private static void appendArticle(android.text.SpannableStringBuilder b, String article, int color) {
        int st = b.length();
        b.append(article);
        b.setSpan(new android.text.style.ForegroundColorSpan(color), st, b.length(), 0);
        b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, b.length(), 0);
    }

    /** der blue, die red, das green: the colours of the translate screen's articles. */
    static int articleColor(Ui ui, String article) {
        return GenderTip.color(article, ui.dark);
    }

    /**
     * Shows {@code text} in {@code t} with each word a tap to its meaning (this sheet). A tap beside the words
     * (after the end of a line, below the last one) is not a word's: it goes to the view's own click.
     */
    static void words(Activity a, Ui ui, TextView t, String text, Lang lang, String folder) {
        words(a, ui, t, text, lang, (w, at) -> {
            Extra x = new Extra();
            x.text = text;
            x.at = at;
            show(a, ui, w, lang, folder, x);
        });
    }

    /** A word tapped in a text, with where it starts in the text. */
    interface OnWord {
        void tapped(String word, int at);
    }

    /** As above, a tapped word going to {@code onWord} (with its place, e.g. to know its sentence). */
    static void words(Activity a, Ui ui, TextView t, String text, Lang lang, OnWord onWord) {
        SpannableString s = new SpannableString(text);
        java.util.regex.Matcher m = WORD.matcher(text);
        while (m.find()) {
            String w = m.group();
            if (w.matches("\\d+")) continue;
            int at = m.start();
            s.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) {
                    // the tap is a word's, not the sentence's (the view's own click, like showing a translation)
                    v.cancelPendingInputEvents();
                    onWord.tapped(w.replace('’', '\''), at);
                }

                @Override public void updateDrawState(TextPaint p) {
                    p.setColor(ui.text);
                    p.setUnderlineText(false);
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.setText(Ui.in(lang, s), TextView.BufferType.SPANNABLE);
        t.setMovementMethod(Taps.INSTANCE);
        t.setHighlightColor(ui.accentSoft);
    }

    private static final java.util.regex.Pattern WORD = java.util.regex.Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*");

    /** Link taps only on the text itself: Android's own takes a tap after a line's end for its last word. */
    private static final class Taps extends LinkMovementMethod {
        static final Taps INSTANCE = new Taps();

        @Override public boolean onTouchEvent(TextView w, Spannable buf, MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP) {
                Layout l = w.getLayout();
                if (l != null) {
                    float x = e.getX() - w.getTotalPaddingLeft() + w.getScrollX();
                    int y = (int) e.getY() - w.getTotalPaddingTop() + w.getScrollY();
                    int line = l.getLineForVertical(y);
                    if (y < 0 || y > l.getHeight() || x < l.getLineLeft(line) || x > l.getLineRight(line)) {
                        Selection.removeSelection(buf);
                        return false;
                    }
                }
            }
            return super.onTouchEvent(w, buf, e);
        }
    }

    private static ViewGroup.LayoutParams gap(Ui ui) {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
