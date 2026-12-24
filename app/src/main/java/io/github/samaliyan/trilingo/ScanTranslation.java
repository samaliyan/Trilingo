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
 * The translation of a scanned page or of a long text in a column: a card for each language, filled part by part
 * ({@link LongText}), for the services take no more than 450 characters at once. What is there stays when a later part
 * fails; a long text goes on when asked.
 */
final class ScanTranslation {
    /** What the cards ask of their screen. */
    interface Host {
        void copy(String text);

        /** Reads aloud, or stops when {@code b} is what is being read. */
        void say(ImageButton b, String text, Lang l);

        /** Further buttons after Copy, for the translation into {@code l}. */
        default void buttons(LinearLayout head, Lang l, java.util.function.Supplier<String> text) { }

        /** False when something else is shown meanwhile: the rest is not asked for. Quick, from any thread. */
        default boolean wanted() {
            return true;
        }

        /** Every part is translated. */
        default void translated(LongText t) { }

        /** Asked for by a tap: the text was translated on the phone or by the backup service, and is to be asked for once more. */
        default void again() { }
    }

    private final Activity activity;
    private final Ui ui;
    private final Engine engine;
    private final Store store;
    private final LinearLayout cards, below;
    private final Host host;
    private final Map<Lang, TextView> views = new EnumMap<>(Lang.class);
    /** Counts the texts: an older one's answer is not shown over a newer one's. */
    private volatile int run;
    private LongText text;
    /** The languages in the order their cards stand; null: as they come. */
    private List<Lang> order;
    /** The language of the page {@link #start(String, Lang)} translates. */
    private Lang page;
    /** Asked for on purpose: what the phone translated is not taken again. */
    private boolean online;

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
        order = null;
        page = lang;
        online = false;
        start(LongText.page(text, lang, Lexicon.resolver()));
    }

    /** Translates a typed, pasted or shared text; the cards stand in this order. {@code online}: not the phone's translation. */
    void start(LongText t, List<Lang> languages, boolean online) {
        order = languages;
        this.online = online;
        start(t);
    }

    /** The translation kept from before. */
    void kept(LongText t, List<Lang> languages) {
        order = languages;
        begin(t);
        fill();
        end();
    }

    private void start(LongText t) {
        begin(t);
        step(t.round(), online);
    }

    private void begin(LongText t) {
        run++;
        text = t;
        views.clear();
        cards.removeAllViews();
    }

    void stop() {
        run++;
    }

    private void step(int end, boolean again) {
        below.removeAllViews();
        // what was translated a moment ago is there at once
        for (Lookup l; text.next() < end && (l = LongText.find(text.part(), online)) != null; ) text.took(l);
        fill();
        if (text.next() >= end) {
            end();
            return;
        }
        note(text.parts.size() == 1 ? activity.getString(R.string.loading) : activity.getString(R.string.scan_translating_part, text.next() + 1, text.parts.size()));
        int mine = run;
        LongText t = text;
        ScanFlow.Part p = t.part();
        Net.run(() -> t.ask(p, engine, store.service(), System.currentTimeMillis(), () -> mine == run && host.wanted(), again), (l, err) -> {
            if (mine != run || activity.isDestroyed() || !host.wanted()) return;
            if (l == null) {
                below.removeAllViews();
                if (err instanceof Engine.Failure && ((Engine.Failure) err).stays) {
                    note(activity.getString(R.string.stays_on_phone));
                    button(R.string.translate_online, v -> online());
                    return;
                }
                note(activity.getString(LookupFlow.why(activity, err)));
                boolean last = text.next() + 1 >= text.parts.size();
                button(R.string.retry, v -> {
                    if (last) text.back();               // (with the parts left out before)
                    step(end, true);
                });
                // one part that does not come does not keep the others from coming
                if (!last) button(R.string.scan_next_part, v -> {
                    text.pass();
                    step(text.round(), false);
                });
                return;
            }
            LongText.keep(p, l);
            text.took(l);
            step(end, false);
        });
    }

    /** Below the cards when nothing is on its way: the rest of a long text, and whose translation it is. */
    private void end() {
        if (!text.complete()) {
            note(activity.getString(R.string.scan_translated_so_far, text.done(), text.length));
            if (text.missing() > 0) missing();
            if (text.part() != null) button(R.string.scan_next_part, v -> step(text.round(), false));
        }
        boolean backup = Services.NAMES[Services.MYMEMORY].equals(text.service());
        if (text.onPhone() || backup && order != null && store.service() == Services.GOOGLE) {
            // sent (again) only when asked for
            Engine.Failure lost = text.lost();
            TextView t = note(lost != null ? activity.getString(R.string.via_still_on_phone, activity.getString(LookupFlow.why(activity, lost)))
                    : activity.getString(text.onPhone() ? R.string.via_on_device_stays : R.string.via_backup_again, text.service()));
            t.setTextColor(ui.accent);
            t.setMinHeight(ui.dp(48));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setBackground(ui.ripple(null, 0));
            t.setOnClickListener(Ui.once(v -> online()));
        } else if (backup) note(activity.getString(R.string.via_service, text.service()));
        if (text.complete()) host.translated(text);
    }

    /** Parts left out because they did not come, marked in the cards: a tap asks for them again, each in its place. */
    private void missing() {
        note(activity.getString(R.string.scan_part_missing, LongText.GAP));
        int end = text.next();
        button(R.string.retry, v -> {
            text.back();
            step(end, true);
        });
    }

    /** The tap that sends a text the phone (or the other service) translated. */
    private void online() {
        if (order != null) {
            host.again();
            return;
        }
        online = true;
        start(text.online(page, Lexicon.resolver()));
    }

    /** The cards show what is translated so far. */
    private void fill() {
        java.util.Set<Lang> shown = store.shownTranslations();
        List<Lang> all = new ArrayList<>(text.languages());
        if (order != null) all.sort((a, b) -> Integer.compare(order.indexOf(a), order.indexOf(b)));
        boolean any = false;
        for (Lang l : all) any |= shown == null || shown.contains(l);
        for (Lang l : all) {
            if (any && shown != null && !shown.contains(l)) continue;
            TextView view = views.get(l);
            if (view == null) views.put(l, view = card(l));
            view.setText(text.in(l));
        }
    }

    private TextView note(String s) {
        TextView t = ui.text(14, ui.sub, Ui.REGULAR);
        t.setText(s);
        t.setLineSpacing(0, 1.2f);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        below.addView(t, Page.full(ui.dp(8), 0));
        return t;
    }

    private void button(int label, View.OnClickListener l) {
        TextView b = ui.pill(activity.getString(label), false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(8);
        below.addView(b, lp);
    }

    /** An empty card for the translation into {@code l}; its text view. */
    private TextView card(Lang l) {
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
        say.setOnClickListener(v -> host.say(say, text.in(l), l));
        say.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, activity.getString(R.string.scan_copy));
        copy.setOnClickListener(v -> host.copy(text.in(l)));
        copy.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        head.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        host.buttons(head, l, () -> text.in(l));
        card.addView(head);
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.25f);
        GrammarViews.direction(t, l);
        card.addView(t, Page.full(0, 0));
        cards.addView(card, Page.full(ui.dp(8), 0));
        return t;
    }
}
