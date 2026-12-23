package io.github.samaliyan.trilingo;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;

/**
 * Home-screen "Word card": review saved words without opening the app. The word is shown; a tap on the card
 * (or Show answer) turns it over; Again or Good answer it, exactly as in Review, and the next due word
 * comes: the words Review takes (its scope, and the recent words it reviews), so the count is the app's.
 * With nothing due, Next word goes through the saved words; with none saved, the recent ones. Redrawn when
 * it is tapped, when words are saved, when the app goes to the background, and every few hours.
 */
public final class WordWidget extends AppWidgetProvider {
    static final String ACTION_SHOW = "io.github.samaliyan.trilingo.CARD_SHOW";
    static final String ACTION_AGAIN = "io.github.samaliyan.trilingo.CARD_AGAIN";
    static final String ACTION_GOOD = "io.github.samaliyan.trilingo.CARD_GOOD";
    static final String ACTION_NEXT = "io.github.samaliyan.trilingo.CARD_NEXT";
    private static final String PREFS = "word_card", K_KEY = "key", K_SHOWN = "shown";
    /** The article of the noun on the card ("der", "" for none) and the card it is of: known without the noun list. */
    private static final String K_ARTICLE = "article", K_ARTICLE_OF = "articleOf";
    /** A noun was drawn without knowing its article (a new process, the noun list not read yet). */
    private static boolean articleMissing;

    static boolean articleWanted() {
        return articleMissing && !Lexicon.loaded();
    }
    /** The card a button was drawn for (see {@link WidgetTaps}). */
    private static final String EXTRA_KEY = "io.github.samaliyan.trilingo.CARD_KEY";

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        // the saved words are read in the background first (no file read on the main thread)
        WidgetUpdate.run(goAsync(), c, () -> {
            for (int id : ids) update(c, m, id, false);
        });
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle newOptions) {
        // resized: before Android 12 the card picks its compact form here
        WidgetUpdate.run(goAsync(), c, () -> update(c, m, id, false));
    }

    @Override public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int id : ids) e.remove(K_KEY + id).remove(K_SHOWN + id).remove(K_ARTICLE + id).remove(K_ARTICLE_OF + id);
        e.apply();
    }

    /**
     * A tap on Show, Again, Got it or Next. These arrive at {@link WordCardReceiver}, which is not exported: this
     * provider must be exported (for the launcher's widget updates), and so could be sent a "Got it" by any app.
     */
    static void onCardAction(Context c, Intent it) {
        String a = it == null ? null : it.getAction();
        int id = it == null ? AppWidgetManager.INVALID_APPWIDGET_ID
                : it.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || a == null || !a.startsWith("io.github.samaliyan.trilingo.CARD_")) return;
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        SharedPreferences p = prefs(c);
        String key = p.getString(K_KEY + id, null);
        // a tap on a card no longer on view (the second tap of a quick double tap on Got it, made before the
        // widget was drawn anew): it must not answer, or turn over, the next card, not seen yet
        if (!WidgetTaps.forCardOnView(it.getStringExtra(EXTRA_KEY), key, it.hasExtra(EXTRA_KEY))) {
            update(c, m, id, false);
            return;
        }
        if (ACTION_SHOW.equals(a)) {
            p.edit().putBoolean(K_SHOWN + id, true).apply();
            update(c, m, id, false);
            return;
        }
        if (ACTION_AGAIN.equals(a) || ACTION_GOOD.equals(a)) {
            Notebook nb = Store.notebook(c);
            long now = System.currentTimeMillis();
            for (Notebook.Card card : queue(c, nb, now)) {
                if (card.key().equals(key)) {
                    nb.answer(card, ACTION_AGAIN.equals(a) ? Notebook.AGAIN : Notebook.GOOD, now);
                    DueCount.changed(c);                 // the Practice tab's number too
                    break;
                }
            }
        }
        p.edit().putBoolean(K_SHOWN + id, false).apply();
        update(c, m, id, true);
        // other Word cards show the same queue
        for (int other : ids(c)) if (other != id) update(c, m, other, false);
    }

    static void updateAll(Context c) {
        articleMissing = false;
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        for (int id : ids(c)) update(c, m, id, false);
    }

    private static int[] ids(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        return m == null ? new int[0] : m.getAppWidgetIds(new ComponentName(c, WordWidget.class));
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * The words due as Review from Practice takes them: of the scope chosen there, with the recent words when
     * Review takes them (as the app last counted them, in this process or an earlier one: {@link
     * DueCount#recent(Context)}; before any count, none).
     */
    static java.util.List<Notebook.Card> queue(Context c, Notebook nb, long now) {
        Store store = new Store(c);
        String sc = ReviewActivity.savedScope(store, nb);
        java.util.List<Lookup> all = store.recentInReview() ? DueCount.recent(c) : null;
        java.util.List<Notebook.Card> q = WordCards.queue(nb, ReviewActivity.scopeFolder(sc), ReviewActivity.scopeLang(sc),
                ReviewActivity.recentFor(sc, all), now);
        // the chosen scope has none left: all words, as the Practice tab's number counts them
        return !q.isEmpty() || sc.isEmpty() ? q : WordCards.queue(nb, null, null, all, now);
    }

    private static void update(Context c, AppWidgetManager m, int id, boolean next) {
        try {
            SharedPreferences p = prefs(c);
            String current = p.getString(K_KEY + id, null);
            java.util.List<Lookup> recent = new Store(c).saveHistory() ? Store.history(c).items() : null;
            Notebook nb = Store.notebook(c);
            long now = System.currentTimeMillis();
            WordCards.Pick pick = WordCards.pick(nb, recent, queue(c, nb, now), now, current, next, new Store(c).shownTranslations());
            String key = pick.card == null ? null : pick.card.key();
            boolean shown = key != null && key.equals(current) && p.getBoolean(K_SHOWN + id, false);
            String article = article(p, id, pick.card);
            p.edit().putString(K_KEY + id, key).putBoolean(K_SHOWN + id, shown).apply();
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                // Android 12+: a smaller card for a low widget (the launcher picks, also while resizing)
                java.util.Map<android.util.SizeF, RemoteViews> map = new android.util.ArrayMap<>();
                map.put(new android.util.SizeF(150, 100), views(c, id, pick, article, shown, LOW));
                map.put(new android.util.SizeF(150, COMPACT_BELOW_DP), views(c, id, pick, article, shown, MIDDLE));
                map.put(new android.util.SizeF(150, TALL_FROM_DP), views(c, id, pick, article, shown, TALL));
                m.updateAppWidget(id, new RemoteViews(map));
                return;
            }
            // before Android 12 launchers give the portrait size as MIN_WIDTH x MAX_HEIGHT and the landscape
            // one as MAX_WIDTH x MIN_HEIGHT: a card for each, the launcher shows the one of the way the phone is
            // held (also when it is turned later, with no update)
            android.os.Bundle o = m.getAppWidgetOptions(id);
            int portrait = o == null ? 0 : o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
            int landscape = o == null ? 0 : o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            m.updateAppWidget(id, new RemoteViews(views(c, id, pick, article, shown, form(landscape)),
                    views(c, id, pick, article, shown, form(portrait))));
        } catch (RuntimeException e) {
            // A launcher that rejects an update must not crash the app; the next change will try again.
        }
    }

    /**
     * The article of the noun on card {@code id} (null: none, or not known yet). Kept with the card: the answer is
     * often shown in a new process, without the noun list; a card never drawn with it is drawn again once it is read.
     */
    private static String article(SharedPreferences p, int id, Notebook.Card card) {
        if (card == null || card.lang != Lang.DE) return null;
        Nouns nouns = Lexicon.nouns();
        String of = card.key() + " " + card.word, kept = of.equals(p.getString(K_ARTICLE_OF + id, "")) ? p.getString(K_ARTICLE + id, null) : null;
        if (nouns != null) {
            String a = ReviewModes.articleOf(card.word, nouns);
            if (kept == null || !kept.equals(a == null ? "" : a))
                p.edit().putString(K_ARTICLE_OF + id, of).putString(K_ARTICLE + id, a == null ? "" : a).apply();
            return a;
        }
        if (kept == null) articleMissing = true;
        return kept == null || kept.isEmpty() ? null : kept;
    }

    /** Below this height (dp) the card has no title row and the answer takes the word's place when shown. */
    static final int COMPACT_BELOW_DP = 150;
    /** From this height (dp) the title row stays when the answer is shown; below, the answer needs its room. */
    static final int TALL_FROM_DP = 190;
    private static final int LOW = 0, MIDDLE = 1, TALL = 2;

    private static int form(int heightDp) {
        return heightDp <= 0 || heightDp >= TALL_FROM_DP ? TALL : heightDp < COMPACT_BELOW_DP ? LOW : MIDDLE;
    }

    /**
     * The card's views. Once turned, the word is one small line, so that the answer has the room; in a {@code LOW}
     * widget (two rows on a dense grid) there is no title row, a smaller word, and once turned the answer in the
     * word's place (there is no room for both).
     */
    private static RemoteViews views(Context c, int id, WordCards.Pick pick, String article, boolean shown, int form) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_card);
        boolean dark = dark(c), compact = form == LOW, small = shown && !compact && pick.card != null;
        // every view's every property set on each path: a launcher applies a new card onto the views it shows
        // (the same layout), so what one card set (compact, a click) would otherwise stay for the next
        v.setViewVisibility(R.id.card_head, compact || small && form == MIDDLE ? View.GONE : View.VISIBLE);
        v.setTextViewTextSize(R.id.card_word, android.util.TypedValue.COMPLEX_UNIT_SP, compact ? 20 : 24);
        v.setViewVisibility(R.id.card_word, small ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.card_word_small, small ? View.VISIBLE : View.GONE);
        for (int a : ARTICLES) v.setViewVisibility(a, View.GONE);
        if (pick.card == null) {
            // nothing saved, nothing looked up: what the card is for, and one button to find words (the whole
            // card opens the app too)
            v.setTextViewText(R.id.card_title, c.getString(R.string.widget_card_name));
            v.setTextViewText(R.id.card_lang, "");
            v.setTextViewText(R.id.card_word, c.getString(R.string.widget_card_none));
            v.setTextViewText(R.id.card_hint, c.getString(R.string.widget_card_empty));
            v.setViewVisibility(R.id.card_back, View.GONE);
            v.setViewVisibility(R.id.card_hint, View.VISIBLE);
            PendingIntent open = WidgetProvider.open(c, null, null, 200, WidgetTaps.address(id, "open", null));
            v.setOnClickPendingIntent(android.R.id.background, open);
            v.setOnClickPendingIntent(R.id.card_word, open);
            v.setOnClickPendingIntent(R.id.card_hint, open);
            v.setOnClickPendingIntent(R.id.card_back, open);
            v.setOnClickPendingIntent(R.id.card_show, open);
            v.setContentDescription(R.id.card_word, c.getString(R.string.widget_card_none));
            v.setTextViewText(R.id.card_show, c.getString(R.string.widget_card_find));
            if (compact) v.setViewVisibility(R.id.card_hint, View.GONE);
            buttons(v, true, false, false);
            colors(c, v, dark);
            return v;
        }
        Notebook.Card card = pick.card;
        v.setTextViewText(R.id.card_title, pick.mode == WordCards.DUE ? c.getString(R.string.widget_card_due, pick.due)
                : pick.mode == WordCards.PRACTICE ? c.getString(R.string.widget_card_practice) : c.getString(R.string.widget_card_recent));
        // a German noun with its article in its colour; a card reviewed a few times sometimes meaning first
        CharSequence word = article == null ? card.word : withArticle(article, card.word, dark);
        String spoken = article == null ? card.word : article + " " + card.word;
        boolean reversed = pick.mode != WordCards.RECENT && WordCards.reversed(card);
        // meaning first: "→ German", the language to answer in
        v.setTextViewText(R.id.card_lang, reversed ? c.getString(R.string.widget_card_to, card.lang.label) : card.lang.label);
        String example = WordCards.shortExample(card.example, WordCards.EXAMPLE_MAX);
        String meaning = reversed ? WordQuiz.shown(Notebook.asked(card)) : card.back;
        // (the article beside the word has a view of its own, whose colour follows the phone's dark mode at once)
        CharSequence front = reversed ? meaning : card.word;
        v.setTextViewText(R.id.card_word, front);
        v.setTextViewText(R.id.card_word_small, front);
        if (article != null && !reversed && !(compact && shown)) {
            int a = "der".equals(article) ? R.id.card_der : "die".equals(article) ? R.id.card_die : R.id.card_das;
            v.setViewVisibility(a, View.VISIBLE);
            v.setTextViewTextSize(a, android.util.TypedValue.COMPLEX_UNIT_SP, small ? 17 : compact ? 20 : 24);
        }
        CharSequence back = "";
        if (shown) {
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
            if (reversed) b.append(word);
            else b.append(card.back);
            if (!example.isEmpty() && form == TALL) {
                int at = b.length() + 1;
                b.append('\n').append(example);
                b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), at, b.length(), 0);
            }
            back = b;
        }
        v.setTextViewText(R.id.card_back, back);
        v.setTextViewText(R.id.card_hint, c.getString(reversed ? R.string.rm_which_word : R.string.review_think));
        v.setViewVisibility(R.id.card_back, shown && !compact ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.card_hint, shown || compact ? View.GONE : View.VISIBLE);
        // compact and turned: the answer in the word's place, one line of it (the meaning shown on the card's
        // front when it is reversed), and said so
        CharSequence answer = reversed ? word : WordQuiz.shown(Notebook.asked(card));
        if (compact && shown) v.setTextViewText(R.id.card_word, answer);
        v.setContentDescription(R.id.card_word, compact && shown ? (reversed ? spoken : answer.toString())
                : (reversed ? meaning : spoken) + ", " + card.lang.label);
        v.setContentDescription(R.id.card_word_small, (reversed ? meaning : spoken) + ", " + card.lang.label);
        String key = card.key();
        // the card itself turns over (as a paper card, AnkiDroid or Quizlet): tapping the big word no longer
        // opens it with its answer in a window; once turned, a tap on it opens the word
        // (each widget's own address: request codes alone made two widgets share one and show each other's word)
        PendingIntent openWord = new Store(c).widgetOpens() == Store.WIDGET_APP
                ? WidgetProvider.open(c, card.word, card.lang, 300, WidgetTaps.address(id, "word", null))
                : WidgetProvider.quick(c, card.word, card.lang, 300, WidgetTaps.address(id, "quick", null));
        PendingIntent turn = action(c, ACTION_SHOW, id, key);
        v.setOnClickPendingIntent(android.R.id.background, shown ? openWord : turn);
        v.setOnClickPendingIntent(R.id.card_word, shown ? openWord : turn);
        v.setOnClickPendingIntent(R.id.card_word_small, openWord);
        v.setOnClickPendingIntent(R.id.card_hint, turn);
        v.setOnClickPendingIntent(R.id.card_back, openWord);
        v.setOnClickPendingIntent(R.id.card_show, turn);
        v.setTextViewText(R.id.card_show, c.getString(R.string.show_answer));
        v.setOnClickPendingIntent(R.id.card_again, action(c, ACTION_AGAIN, id, key));
        v.setOnClickPendingIntent(R.id.card_good, action(c, pick.mode == WordCards.DUE ? ACTION_GOOD : ACTION_NEXT, id, key));
        v.setTextViewText(R.id.card_good, c.getString(pick.mode == WordCards.DUE ? R.string.good : R.string.widget_card_next));
        buttons(v, !shown, shown && pick.mode == WordCards.DUE, shown);
        colors(c, v, dark);
        return v;
    }

    private static final int[] ARTICLES = {R.id.card_der, R.id.card_die, R.id.card_das};

    private static void buttons(RemoteViews v, boolean show, boolean again, boolean good) {
        v.setViewVisibility(R.id.card_show, show ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.card_again, again ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.card_gap, again && good ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.card_good, good ? View.VISIBLE : View.GONE);
    }

    /**
     * A button of the card {@code key}. Its address names the card too: with one address for every card, the
     * next card's key would overwrite the one in a tap still on its way (FLAG_UPDATE_CURRENT).
     */
    private static PendingIntent action(Context c, String action, int id, String key) {
        Intent it = new Intent(c, WordCardReceiver.class).setAction(action).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(EXTRA_KEY, key).setData(android.net.Uri.parse(WidgetTaps.address(id, action, key)));
        int code = id * 8 + (ACTION_SHOW.equals(action) ? 1 : ACTION_AGAIN.equals(action) ? 2 : ACTION_GOOD.equals(action) ? 3 : 4);
        return PendingIntent.getBroadcast(c, code, it, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Whether the card is drawn dark: as chosen in Settings, else as the phone is. */
    private static boolean dark(Context c) {
        int t = new Store(c).widgetTheme();
        if (t != Store.THEME_SYSTEM) return t == Store.THEME_DARK;
        int night = c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return night == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** "der Tisch", the article bold in its colour (der blue, die red, das green, as in the app). */
    private static CharSequence withArticle(String article, String noun, boolean dark) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(article);
        b.setSpan(new android.text.style.ForegroundColorSpan(MainActivity.articleColor(article, dark)), 0, b.length(), 0);
        return b.append(' ').append(noun);
    }

    /**
     * Light or dark as chosen in Settings (the same choice as the search widget); "as the phone" keeps the
     * resources (values / values-night), which follow the phone's mode at once.
     */
    private static void colors(Context c, RemoteViews v, boolean dark) {
        if (new Store(c).widgetTheme() == Store.THEME_SYSTEM) return;
        int text = dark ? 0xFFF1F3F6 : 0xFF12161C, sub = dark ? 0xFFA3ABB7 : 0xFF5F6874, accent = dark ? 0xFF7AB0FF : 0xFF2563EB;
        int onAccent = dark ? 0xFF0B1220 : 0xFFFFFFFF;
        v.setInt(android.R.id.background, "setBackgroundResource", dark ? R.drawable.widget_bg_dark : R.drawable.widget_bg_light);
        v.setTextColor(R.id.card_title, accent);
        v.setTextColor(R.id.card_lang, sub);
        v.setTextColor(R.id.card_word, text);
        v.setTextColor(R.id.card_word_small, text);
        v.setTextColor(R.id.card_der, MainActivity.articleColor("der", dark));
        v.setTextColor(R.id.card_die, MainActivity.articleColor("die", dark));
        v.setTextColor(R.id.card_das, MainActivity.articleColor("das", dark));
        v.setTextColor(R.id.card_back, text);
        v.setTextColor(R.id.card_hint, sub);
        v.setTextColor(R.id.card_again, text);
        v.setInt(R.id.card_again, "setBackgroundResource", dark ? R.drawable.widget_field_dark : R.drawable.widget_field_light);
        // the filled buttons too (they kept the phone's blue: light blue with white text on a forced light card)
        for (int b : new int[]{R.id.card_show, R.id.card_good}) {
            v.setTextColor(b, onAccent);
            v.setInt(b, "setBackgroundResource", dark ? R.drawable.widget_button_accent_dark : R.drawable.widget_button_accent_light);
        }
    }
}
