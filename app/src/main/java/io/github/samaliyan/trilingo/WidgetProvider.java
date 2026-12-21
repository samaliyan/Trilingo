package io.github.samaliyan.trilingo;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.ArrayMap;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;
import java.util.Map;

/**
 * Home-screen widget: a search bar that opens a small translate window right on the home screen, and three
 * buttons beside it — speak a word, review the saved words, scan text with the camera. When the widget is
 * taller, the app's word of the day and the last looked-up words are listed under it (tap one to see it).
 * Redrawn only when the history, the word of the day or the widget size changes, so it uses no battery.
 */
public final class WidgetProvider extends AppWidgetProvider {
    private static final int[] ROWS = {R.id.row1, R.id.row2, R.id.row3};
    private static final int[] WORDS = {R.id.word1, R.id.word2, R.id.word3};
    private static final int[] MEANINGS = {R.id.meaning1, R.id.meaning2, R.id.meaning3};

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        // the recent words are read in the background first (no file read on the main thread)
        Store.afterLoad(goAsync(), c, () -> {
            for (int id : ids) update(c, m, id);
        });
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle newOptions) {
        Store.afterLoad(goAsync(), c, () -> update(c, m, id));
    }

    /** Redraws every widget of the app: the search widgets and the Word cards (saved words changed too). */
    static void updateAll(Context c) {
        DueCount.changed(c);                     // the same changes move the number due on the Practice tab
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(c, WidgetProvider.class));
        for (int id : ids) update(c, m, id);
        WordWidget.updateAll(c);
    }

    /** A row's height (dp): 40, a whole touch target in a list (the rows were 30 and invited mis-taps). */
    static final int ROW_DP = 40;
    /** At most this many rows: the word of the day and three recent words. */
    static final int MAX_ROWS = ROWS.length + 1;
    private static final String DAY_PREFS = "widget_day", K_DAY = "day";

    /** How many rows fit: none in a one-row widget, up to four when it is taller. */
    static int rowsFor(int heightDp) {
        if (heightDp <= 0) return 0;
        return Math.max(0, Math.min(MAX_ROWS, (heightDp - 64) / ROW_DP));
    }

    /**
     * Keeps the app's word of the day as Translate's home page shows it ({@code shown}: "der Krankenwagen"),
     * with its first translation, for the widget's row; the search widgets are redrawn when it is new.
     */
    static void keepDayWord(Context c, long day, Lang lang, String word, String shown, String meaning) {
        String rec = WordCards.dayRecord(day, lang, word, shown, meaning);
        android.content.SharedPreferences p = c.getSharedPreferences(DAY_PREFS, Context.MODE_PRIVATE);
        if (rec.equals(p.getString(K_DAY, ""))) return;
        p.edit().putString(K_DAY, rec).apply();
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        for (int id : m.getAppWidgetIds(new ComponentName(c, WidgetProvider.class))) update(c, m, id);
    }

    private static void update(Context c, AppWidgetManager m, int id) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                // Android 12+: one layout per size; the launcher picks the one that fits, also while resizing.
                Map<SizeF, RemoteViews> map = new ArrayMap<>();
                for (int rows = 0; rows <= MAX_ROWS; rows++) map.put(new SizeF(150, rows == 0 ? 40 : 64 + rows * ROW_DP), views(c, rows));
                m.updateAppWidget(id, new RemoteViews(map));
                return;
            }
            Bundle o = m.getAppWidgetOptions(id);
            int h = 0;
            if (o != null) {
                h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
                if (h <= 0) h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            }
            m.updateAppWidget(id, views(c, rowsFor(h)));
        } catch (RuntimeException e) {
            // A launcher that rejects an update must not crash the app; the next change will try again.
        }
    }

    static RemoteViews views(Context c, int rows) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        // the search bar: type a word in a small window right here, without leaving the home screen
        // (or, as chosen in Settings, the app itself with a clean field and the keyboard)
        Store store = new Store(c);
        boolean app = store.widgetOpens() == Store.WIDGET_APP;
        if (app) {
            v.setOnClickPendingIntent(R.id.bar, open(c, null, 13));
        } else {
            v.setOnClickPendingIntent(R.id.bar, quickType(c, 13));
        }
        Intent voice = MainActivity.internal(c).setAction(MainActivity.ACTION_VOICE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(R.id.btn_voice, PendingIntent.getActivity(c, 10, voice, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        // review the saved words (the translate window of the search bar already has Paste)
        Intent review = new Intent(c, ReviewActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(R.id.btn_review, PendingIntent.getActivity(c, 11, review, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        Intent scan = new Intent(c, ScanActivity.class).putExtra(ScanActivity.EXTRA_CAMERA, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(R.id.btn_scan, PendingIntent.getActivity(c, 12, scan, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        List<Lookup> items = store.saveHistory() ? Store.history(c).items() : java.util.Collections.emptyList();
        java.util.Set<Lang> langs = store.shownTranslations();
        // the app's word of the day (the same as on Translate's home page) on top, when there is room for it
        // and a recent word: {word, shown, meaning, language} as the app chose it today
        String[] day = rows >= 2 ? WordCards.dayRow(c.getSharedPreferences(DAY_PREFS, Context.MODE_PRIVATE).getString(K_DAY, ""),
                Progress.day(System.currentTimeMillis())) : null;
        if (day != null) {
            Lang dl = Lang.of(day[3]);
            v.setViewVisibility(R.id.row0, View.VISIBLE);
            v.setTextViewText(R.id.word0, "\u2600\u00A0" + day[1]);
            v.setTextViewText(R.id.meaning0, day[2]);
            v.setContentDescription(R.id.row0, c.getString(R.string.widget_daily_desc, day[1], day[2]));
            v.setOnClickPendingIntent(R.id.row0, app ? open(c, day[0], dl, 19) : quick(c, day[0], dl, 9, null));
        } else {
            v.setViewVisibility(R.id.row0, View.GONE);
        }
        int listRows = Math.min(ROWS.length, rows - (day != null ? 1 : 0));
        int shown = 0;
        for (Lookup l : items) {
            if (shown >= listRows) break;
            // the translation in a language the app shows (as on the home page); a lookup without one is
            // skipped (an empty one made every later update of the widget fail)
            String meaning = meaning(l, langs);
            if (meaning == null) continue;
            v.setViewVisibility(ROWS[shown], View.VISIBLE);
            v.setTextViewText(WORDS[shown], l.query);
            v.setTextViewText(MEANINGS[shown], meaning);
            v.setOnClickPendingIntent(ROWS[shown], app ? open(c, l.query, l.source, 20 + shown) : quick(c, l.query, l.source, shown + 1, null));
            v.setViewVisibility(MEANINGS[shown], View.VISIBLE);
            shown++;
        }
        boolean empty = shown == 0 && listRows > 0 && day == null && store.saveHistory();
        if (empty) {
            // a tall widget with nothing looked up yet: what the rows are for, not an empty card
            android.text.SpannableString hint = new android.text.SpannableString(c.getString(R.string.widget_recent_empty));
            hint.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), 0, hint.length(), 0);
            v.setViewVisibility(ROWS[0], View.VISIBLE);
            v.setTextViewText(WORDS[0], hint);
            v.setTextViewText(MEANINGS[0], "");
            v.setViewVisibility(MEANINGS[0], View.GONE);         // the hint takes the whole row
            v.setOnClickPendingIntent(ROWS[0], app ? open(c, null, 14) : quickType(c, 14));
            shown = 1;
        }
        for (int k = shown; k < ROWS.length; k++) v.setViewVisibility(ROWS[k], View.GONE);
        v.setViewVisibility(R.id.divider, shown > 0 || day != null ? View.VISIBLE : View.GONE);
        colors(c, v);
        return v;
    }

    /** The small window with an empty field and the keyboard, to type a word. */
    static PendingIntent quickType(Context c, int requestCode) {
        Intent type = new Intent(c, BubbleActivity.class).putExtra(BubbleActivity.EXTRA_TYPE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, requestCode, type, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** The first translation of {@code l} in a language the app shows; null when it has none. */
    static String meaning(Lookup l, java.util.Set<Lang> langs) {
        if (l == null || l.results == null) return null;
        List<Lookup.Result> rs = l.shownIn(langs);
        if (rs.isEmpty()) rs = l.results;
        for (Lookup.Result r : rs) if (r != null && r.text != null && !Text.clean(r.text).isEmpty()) return r.text;
        return null;
    }

    /** Light or dark as chosen in Settings; "as the phone" keeps the resources (values / values-night). */
    private static void colors(Context c, RemoteViews v) {
        int t = new Store(c).widgetTheme();
        if (t == Store.THEME_SYSTEM) return;
        boolean dark = t == Store.THEME_DARK;
        int text = dark ? 0xFFF1F3F6 : 0xFF12161C, sub = dark ? 0xFFA3ABB7 : 0xFF5F6874, accent = dark ? 0xFF7AB0FF : 0xFF2563EB;
        v.setInt(android.R.id.background, "setBackgroundResource", dark ? R.drawable.widget_bg_dark : R.drawable.widget_bg_light);
        v.setInt(R.id.bar, "setBackgroundResource", dark ? R.drawable.widget_field_dark : R.drawable.widget_field_light);
        v.setImageViewResource(R.id.search_icon, dark ? R.drawable.ic_search_dark : R.drawable.ic_search_light);
        v.setTextColor(R.id.hint, sub);
        v.setTextColor(R.id.word0, accent);
        v.setTextColor(R.id.meaning0, sub);
        for (int b : new int[]{R.id.btn_voice, R.id.btn_review, R.id.btn_scan}) v.setInt(b, "setColorFilter", accent);
        for (int k = 0; k < ROWS.length; k++) {
            v.setTextColor(WORDS[k], text);
            v.setTextColor(MEANINGS[k], sub);
        }
    }

    /**
     * A word on the widget: its translation in the small window over the home screen (Open in Trilingo
     * there shows everything about it).
     */
    static PendingIntent quick(Context c, String word, int requestCode) {
        return quick(c, word, requestCode, null);
    }

    /**
     * As above; {@code address} (not null): an intent address of its own, so taps of different widgets never
     * share one PendingIntent whatever their request codes (see {@link WidgetTaps#address}).
     */
    static PendingIntent quick(Context c, String word, int requestCode, String address) {
        return quick(c, word, null, requestCode, address);
    }

    /** As above, the word read as {@code lang} (null: found out from the word; "Gift" is English and German). */
    static PendingIntent quick(Context c, String word, Lang lang, int requestCode, String address) {
        Intent it = new Intent(c, BubbleActivity.class).putExtra(BubbleActivity.EXTRA_WORD, word)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (lang != null) it.putExtra(BubbleActivity.EXTRA_LANG, lang.code);
        if (address != null) it.setData(android.net.Uri.parse(address));
        return PendingIntent.getActivity(c, 100 + requestCode, it, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Opens the app with a clean field and the keyboard (text == null) or with a word shown. */
    static PendingIntent open(Context c, String text, int requestCode) {
        return open(c, text, null, requestCode);
    }

    /** As above, the word looked up as {@code lang} (a saved word's language) when given. */
    static PendingIntent open(Context c, String text, Lang lang, int requestCode) {
        return open(c, text, lang, requestCode, null);
    }

    /** As above, with an intent address of its own when {@code address} is not null (see {@link #quick}). */
    static PendingIntent open(Context c, String text, Lang lang, int requestCode, String address) {
        Intent it = MainActivity.internal(c).setAction(MainActivity.ACTION_OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (address != null) it.setData(android.net.Uri.parse(address));
        if (text != null) it.putExtra(MainActivity.EXTRA_TEXT, text);
        if (text != null && lang != null) it.putExtra(MainActivity.EXTRA_LANG, lang.code);
        return PendingIntent.getActivity(c, requestCode, it, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
