package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The translation of a scanned text in a column: a card for each language, filled part by part, for the services take
 * no more than 450 characters at once. What is there stays when a later part fails; a long text goes on when asked.
 */
final class ScanTranslation {
    /** Translated in one go: about two printed pages. */
    private static final int ROUND = 4500;

    /** What the cards ask of their screen. */
    interface Host {
        void copy(String text);

        /** Reads aloud, or stops when {@code b} is what is being read. */
        void say(ImageButton b, String text, Lang l);
    }

    private final Activity activity;
    private final Ui ui;
    private final Engine engine;
    private final Store store;
    private final LinearLayout cards, below;
    private final Host host;
    private final Map<Lang, TextView> views = new EnumMap<>(Lang.class);
    private final Map<Lang, StringBuilder> texts = new EnumMap<>(Lang.class);
    /** Counts the texts: an older one's answer is not shown over a newer one's. */
    private int run;
    private List<ScanFlow.Part> parts = new ArrayList<>();
    private int next, done, length;
    private boolean onPhone;

    ScanTranslation(Activity activity, Ui ui, Engine engine, Store store, LinearLayout into, Host host) {
        this.activity = activity;
        this.ui = ui;
        this.engine = engine;
        this.store = store;
        this.host = host;
        into.removeAllViews();
        cards = new LinearLayout(activity);
        cards.setOrientation(LinearLayout.VERTICAL);
        into.addView(cards, Page.full());
        below = new LinearLayout(activity);
        below.setOrientation(LinearLayout.VERTICAL);
        into.addView(below, Page.full());
    }

    /**
     * Translates {@code text}, whose lines are joined ({@link ScanFlow#flow}). {@code lang}: the page's; a block that is
     * clearly in the other language (the English half of a sign) is translated from that one.
     */
    void start(String text, Lang lang) {
        run++;
        parts = ScanFlow.partsIn(text, Text.MAX_LEN, block -> ScanLang.block(block, lang, Lexicon.resolver()));
        next = done = length = 0;
        for (ScanFlow.Part p : parts) length += p.text.length();
        onPhone = false;
        views.clear();
        texts.clear();
        cards.removeAllViews();
        round();
    }

    void stop() {
        run++;
    }

    private void round() {
        int end = next, n = 0;
        while (end < parts.size() && (end == next || n + parts.get(end).text.length() <= ROUND)) n += parts.get(end++).text.length();
        step(end);
    }

    private void step(int end) {
        below.removeAllViews();
        if (next >= parts.size() || next >= end) {
            if (next < parts.size()) {
                note(activity.getString(R.string.scan_translated_so_far, done, length));
                button(R.string.scan_next_part, v -> round());
            }
            if (onPhone) note(activity.getString(R.string.via_on_device));
            return;
        }
        note(parts.size() == 1 ? activity.getString(R.string.loading) : activity.getString(R.string.scan_translating_part, next + 1, parts.size()));
        int mine = run;
        ScanFlow.Part p = parts.get(next);
        Net.run(() -> engine.translate(p.text, p.lang, store.service(), System.currentTimeMillis()), (l, err) -> {
            if (mine != run || activity.isDestroyed()) return;
            if (l == null) {
                below.removeAllViews();
                note(activity.getString(LookupFlow.noInternet(activity, err) ? R.string.error_offline : R.string.error_service));
                button(R.string.retry, v -> step(end));
                return;
            }
            onPhone |= OnDevice.SERVICE.equals(l.service);
            for (Lookup.Result r : l.shownIn(store.shownTranslations())) {
                StringBuilder t = texts.get(r.lang);
                if (t == null) {
                    texts.put(r.lang, t = new StringBuilder());
                    views.put(r.lang, card(r.lang, t));
                }
                t.append(t.length() > 0 ? p.glue : "").append(r.text);
                TextView view = views.get(r.lang);
                if (view != null) view.setText(t.toString());
            }
            next++;
            done += p.text.length();
            step(end);
        });
    }

    private void note(String s) {
        TextView t = ui.text(14, ui.sub, Ui.REGULAR);
        t.setText(s);
        t.setLineSpacing(0, 1.2f);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        below.addView(t, Page.full(ui.dp(8), 0));
    }

    private void button(int label, View.OnClickListener l) {
        TextView b = ui.pill(activity.getString(label), false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(8);
        below.addView(b, lp);
    }

    /** An empty card for the translation into {@code l}, whose {@code text} grows; its text view. */
    private TextView card(Lang l, StringBuilder text) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.langCard(l, 16));
        card.setPadding(ui.dp(14), ui.dp(8), ui.dp(6), ui.dp(12));
        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView lang = ui.line(12, ui.langColor(l), Ui.MEDIUM);
        lang.setText(l.label.toUpperCase(java.util.Locale.ROOT));
        head.addView(lang, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.sub, activity.getString(R.string.speak_lang, l.label));
        say.setOnClickListener(v -> host.say(say, text.toString(), l));
        say.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, activity.getString(R.string.scan_copy));
        copy.setOnClickListener(v -> host.copy(text.toString()));
        copy.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        head.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.addView(head);
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.25f);
        GrammarViews.direction(t, l);
        card.addView(t, Page.full(0, 0));
        cards.addView(card, Page.full(ui.dp(8), 0));
        return t;
    }
}
