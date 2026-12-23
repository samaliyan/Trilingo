package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Map;

/**
 * "Explain a letter": a German official letter (pasted, or from Scan) explained on the phone, the way an
 * advice centre would start: who sent it, what kind of letter it is and what to do, the deadlines and
 * appointments (each one to the calendar with a tap), the time to answer, sums of money, reference numbers
 * and the IBAN (to copy), and the office words in it with their meaning. Nothing leaves the phone; the last letter is
 * kept there until Clear (not in a backup, not in Android's own). It says plainly that it is no legal advice and
 * where to get help.
 */
public final class LetterActivity extends Activity {
    static final String EXTRA_TEXT = "text";
    /** The longest letter looked at (several pages scanned); more would make the screen slow. */
    private static final int MAX = 20000;

    private Ui ui;
    private Store store;
    private Page page;
    private EditText input;
    private LinearLayout report;
    private Lang explain;
    /** The last letter ("letter.xml" is left out of Android's backup: backup_rules.xml, data_extraction_rules.xml). */
    private static final String PREFS = "letter", P_TEXT = "text";
    private View clear;
    private UndoBar undoBar;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        explain = store.explainLang() == Lang.FA ? Lang.FA : Lang.EN;
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        page = new Page(this, ui, getString(R.string.letter_title));
        LinearLayout c = page.content;

        TextView intro = ui.text(14, ui.sub, Ui.REGULAR);
        intro.setText(R.string.letter_intro);
        intro.setLineSpacing(0, 1.25f);
        c.addView(intro, Page.full(0, ui.dp(10)));

        input = new EditText(this);
        input.setId(R.id.letter_input);
        input.setHint(R.string.letter_hint);
        input.setHintTextColor(ui.sub);
        input.setTextColor(ui.text);
        ui.textSize(input, 15);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setMinLines(5);
        input.setMaxLines(12);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setBackground(ui.outline(ui.surface, ui.fieldLine, 14));
        input.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        c.addView(input, Page.full());
        TextView kept = ui.text(12, ui.sub, Ui.REGULAR);
        kept.setText(R.string.letter_kept);
        kept.setLineSpacing(0, 1.2f);
        c.addView(kept, Page.full(ui.dp(6), 0));

        // beside each other, and under each other where there is no room
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        TextView go = ui.pill(getString(R.string.letter_explain), true);
        go.setOnClickListener(v -> {
            asked = true;
            explain();
        });
        row.addView(go);
        View paste = ui.actionPill(Icons.Kind.PASTE, getString(R.string.paste));
        paste.setOnClickListener(v -> paste());
        row.addView(paste);
        View scan = ui.actionPill(Icons.Kind.CAMERA, getString(R.string.scan));
        scan.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, ScanActivity.class))));
        row.addView(scan);
        clear = ui.actionPill(Icons.Kind.CLOSE, getString(R.string.clear));
        clear.setOnClickListener(v -> clear());
        clear.setVisibility(View.GONE);
        row.addView(clear);
        c.addView(row, Page.full(ui.dp(10), ui.dp(6)));
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence t, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                clear.setVisibility(e.length() == 0 ? View.GONE : View.VISIBLE);
                if (e.length() > 0 && undoBar != null) undoBar.hide();      // written on: the letter cleared does not come back over it
            }
        });
        undoBar = new UndoBar(this, ui, page.root);

        report = new LinearLayout(this);
        report.setOrientation(LinearLayout.VERTICAL);
        c.addView(report, Page.full());

        String text = getIntent().getStringExtra(EXTRA_TEXT);
        if (saved == null) input.setText(text != null && !text.trim().isEmpty() ? clip(text)
                : getSharedPreferences(PREFS, MODE_PRIVATE).getString(P_TEXT, ""));
        // (posted: after the phone ended the app the text is put back only after onCreate)
        Content.load(this, () -> input.post(() -> {
            if (!isDestroyed() && input.getText().toString().trim().length() > 0) explain();
        }));
    }

    @Override protected void onStop() {
        super.onStop();
        String text = input.getText().toString();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(P_TEXT, text.trim().isEmpty() ? "" : clip(text)).apply();
    }

    private void clear() {
        String was = input.getText().toString();
        input.setText("");
        explain();                                    // (nothing to explain: the explanation goes)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().clear().apply();
        if (was.trim().isEmpty()) return;
        undoBar.show(getString(R.string.letter_cleared), () -> {
            if (isDestroyed() || input.length() > 0) return;       // written on already
            input.setText(was);
            explain();
        });
    }

    @Override protected void onNewIntent(Intent it) {
        super.onNewIntent(it);
        String text = it.getStringExtra(EXTRA_TEXT);
        if (text == null || text.trim().isEmpty()) return;
        input.setText(clip(text));
        if (Content.loaded()) explain();
        page.scroll.scrollTo(0, 0);
    }

    private static String clip(String t) {
        return t.length() > MAX ? t.substring(0, MAX) : t;
    }


    private void paste() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = cm == null ? null : cm.getPrimaryClip();
        CharSequence t = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(this);
        if (t == null || t.toString().trim().isEmpty()) {
            Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        input.setText(clip(t.toString()));
        asked = true;
        explain();
    }

    /** The learner asked for the explanation (it did not come by itself with the screen): a screen reader says what came. */
    private boolean asked;

    private void explain() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        String text = clip(input.getText().toString());
        LinearLayout c = report;
        c.removeAllViews();
        if (text.trim().isEmpty()) {
            generation++;
            return;
        }
        if (!Content.loaded()) {
            TextView t = ui.text(15, ui.sub, Ui.REGULAR);
            t.setText(R.string.loading);
            c.addView(t);
            return;
        }
        TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        c.addView(wait);
        // A long scanned letter takes a moment: looked at away from the screen, and only the newest one shown.
        int run = ++generation;
        Letters letters = Content.letters();
        new Thread(() -> {
            Letters.Report r;
            try {
                r = letters.analyze(text);
            } catch (RuntimeException | StackOverflowError e) {
                r = null;
            }
            Letters.Report done = r;
            runOnUiThread(() -> {
                if (run != generation || isDestroyed()) return;
                if (done == null) {
                    c.removeAllViews();
                    disclaimer(c, text);
                } else show(text, done);
                if (!asked) return;
                asked = false;
                Said.result(c, done == null || done.isEmpty() ? getString(R.string.letter_nothing) : getString(R.string.letter_said,
                        done.dates.size() + done.times.size() + done.maybe.size()));
            });
        }, "letter").start();
    }

    /** Counts the letters looked at, so that an older result coming late is not shown over a newer one. */
    private int generation;

    private void show(String text, Letters.Report r) {
        LinearLayout c = report;
        c.removeAllViews();
        if (r.isEmpty()) {
            TextView t = ui.text(15, ui.text, Ui.REGULAR);
            t.setText(R.string.letter_nothing);
            c.addView(t, Page.full(ui.dp(8), 0));
            disclaimer(c, text);
            return;
        }
        if (!r.senders.isEmpty()) {
            LinearLayout box = section(c, getString(R.string.letter_from));
            for (Letters.Entry e : r.senders) box.addView(para(e.explain(explain), 15, ui.text), Page.full(0, ui.dp(6)));
        }
        if (!r.kinds.isEmpty()) {
            LinearLayout box = section(c, getString(R.string.letter_kind));
            for (Letters.Entry e : r.kinds) {
                box.addView(para(e.explain(explain), 15, ui.text), Page.full(0, ui.dp(4)));
                String todo = e.todo(explain);
                if (!todo.isEmpty()) {
                    TextView h = ui.text(13, ui.accent, Ui.MEDIUM);
                    h.setText(R.string.letter_todo);
                    Ui.heading(h);
                    box.addView(h, Page.full(ui.dp(4), ui.dp(2)));
                    box.addView(para(todo, 15, ui.text), Page.full(0, ui.dp(10)));
                }
                if (!e.id.equals("unclear")) continue;
                for (String s : r.doubt) {
                    box.addView(para(getString(R.string.letter_doubt), 13, ui.sub), Page.full(0, ui.dp(2)));
                    box.addView(para(s, 15, ui.text), Page.full(0, ui.dp(8)));
                }
            }
        }
        boolean official = !r.senders.isEmpty() || !r.kinds.isEmpty(), none = !r.hasDeadline() && r.maybe.isEmpty();
        if (!r.dates.isEmpty() || !r.times.isEmpty() || !r.maybe.isEmpty() || official) {
            LinearLayout box = section(c, getString(R.string.letter_dates));
            for (Letters.Date d : r.dates) box.addView(date(d, r), Page.full(0, ui.dp(8)));
            for (LetterTimes.Period p : r.times) box.addView(period(p, r), Page.full(0, ui.dp(8)));
            for (String s : r.maybe) {
                box.addView(para(getString(R.string.letter_maybe), 15, ui.danger), Page.full(0, ui.dp(2)));
                box.addView(para(s, 14, ui.text), Page.full(0, ui.dp(8)));
            }
            // (never silent about it: a deadline the app did not see can cost the reader a right)
            if (none) box.addView(para(getString(R.string.letter_no_deadline), 13, ui.sub), Page.full(0, ui.dp(6)));
        }
        if (!r.amounts.isEmpty()) {
            LinearLayout box = section(c, getString(R.string.letter_amounts));
            box.addView(para(String.join("   ·   ", r.amounts), 16, ui.text), Page.full());
        }
        if (!r.references.isEmpty() || !r.ibans.isEmpty()) {
            LinearLayout box = section(c, getString(R.string.letter_numbers));
            TextView note = para(getString(R.string.letter_numbers_note), 13, ui.sub);
            box.addView(note, Page.full(0, ui.dp(6)));
            for (String ref : r.references) box.addView(copyRow(ref, ref.substring(ref.indexOf(": ") + 2)), Page.full());
            for (String iban : r.ibans) box.addView(copyRow("IBAN: " + spaced(iban), iban), Page.full());
        }
        if (!r.terms.isEmpty()) {
            LinearLayout box = section(c, getString(R.string.letter_words));
            for (Map.Entry<String, Letters.Entry> e : r.terms.entrySet()) {
                TextView w = ui.text(15, ui.text, Ui.MEDIUM);
                w.setText(Ui.in(Lang.DE, e.getKey()));
                box.addView(termRow(w, e.getKey(), e.getValue().explain(explain), text), Page.full());
                box.addView(para(e.getValue().explain(explain), 14, ui.sub), Page.full(0, ui.dp(8)));
            }
        }
        disclaimer(c, text);
    }

    /**
     * An office word with a speaker and a star: the star saves it to the notebook (folder "Official letters")
     * with the letter's own sentence that has it, to review it in that sentence.
     */
    private View termRow(TextView word, String term, String meaning, String letter) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(word, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (Speech.canSpeak(Lang.DE)) row.addView(ui.speakButton(term, Lang.DE), ui.speakParams());
        Notebook nb = Store.notebook(this);
        boolean saved = nb.isSaved(Lang.DE, term);
        ImageButton star = ui.iconButton(saved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, saved ? ui.accent : ui.sub,
                Said.with(this, saved ? R.string.letter_term_saved_desc : R.string.letter_term_save_desc, Lang.DE, term));
        int p = ui.dp(12);
        star.setPadding(p, p, p, p);
        star.setOnClickListener(v -> {
            if (nb.isSaved(Lang.DE, term) || meaning.isEmpty()) return;
            String folder = getString(R.string.letter_folder);
            Notebook.Card c = nb.save(Lang.DE, term, meaning, folder, System.currentTimeMillis());
            String sentence = Reading.sentenceWith(letter, term);
            if (!sentence.isEmpty()) nb.setExample(c, sentence, "");
            star.setImageDrawable(Icons.of(Icons.Kind.STAR_ON, ui.accent));
            star.setContentDescription(Said.with(this, R.string.letter_term_saved_desc, Lang.DE, term));
            Feel.tick(v);
            Toast.makeText(this, getString(R.string.saved_to, folder), Toast.LENGTH_SHORT).show();
        });
        row.addView(star, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        return row;
    }

    private static String spaced(String iban) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < iban.length(); i++) {
            if (i > 0 && i % 4 == 0) b.append(' ');
            b.append(iban.charAt(i));
        }
        return b.toString();
    }

    private LinearLayout section(LinearLayout c, String title) {
        TextView h = ui.lines(2, 13, ui.accent, Ui.MEDIUM);
        h.setText(title);
        Ui.heading(h);
        h.setPadding(ui.dp(4), 0, 0, 0);
        c.addView(h, Page.full(ui.dp(14), ui.dp(6)));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(ui.round(ui.surface, 16));
        box.setPadding(ui.dp(16), ui.dp(12), ui.dp(12), ui.dp(8));
        c.addView(box, Page.full());
        return box;
    }

    private TextView para(String text, float sp, int color) {
        TextView t = ui.text(sp, color, Ui.REGULAR);
        t.setText(text);
        t.setLineSpacing(0, 1.25f);
        t.setTextIsSelectable(true);
        Ui.bidi(t);
        return t;
    }

    /** A date: what it is, the date (and time), the words around it, and "Add to calendar". */
    private View date(Letters.Date d, Letters.Report r) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView t = ui.text(16, d.kind == Letters.Date.DEADLINE ? ui.danger : ui.text, Ui.MEDIUM);
        int label = d.kind == Letters.Date.DEADLINE ? R.string.letter_deadline
                : d.kind == Letters.Date.APPOINTMENT ? R.string.letter_appointment : R.string.letter_date;
        t.setText(getString(label) + ": " + d.date + (d.time.isEmpty() ? "" : ", " + d.time));
        box.addView(t, Page.full());
        TextView ctx = ui.text(13, ui.sub, Ui.REGULAR);
        ctx.setText(Ui.in(Lang.DE, "… " + d.context + " …"));
        box.addView(ctx, Page.full(ui.dp(2), ui.dp(4)));
        int[] ymd = Letters.ymd(d.date);
        if (!d.misread.isEmpty()) box.addView(para(getString(R.string.letter_misread, d.misread), 13, ui.sub), Page.full(0, ui.dp(4)));
        if (d.yearAdded && ymd != null) box.addView(para(getString(R.string.letter_no_year, String.valueOf(ymd[0])), 13, ui.sub), Page.full(0, ui.dp(4)));
        if (d.kind != Letters.Date.OTHER && ymd != null) {
            View add = ui.actionPill(Icons.Kind.PLUS, getString(R.string.letter_calendar));
            add.setOnClickListener(Ui.once(v -> calendar(d, ymd, r)));
            box.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return box;
    }

    /** A time to answer ("innerhalb eines Monats"): from which day it counts, and a safe last day when the letter has a date. */
    private View period(LetterTimes.Period p, Letters.Report r) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(para(getString(R.string.letter_period, p.text), 16, ui.danger), Page.full(0, ui.dp(2)));
        box.addView(para(getString(p.from == LetterTimes.Period.ARRIVAL ? R.string.letter_period_note
                : p.from == LetterTimes.Period.INVOICE ? R.string.letter_period_invoice
                : p.from == LetterTimes.Period.LETTER ? R.string.letter_period_letter : R.string.letter_period_unsaid), 13, ui.sub), Page.full(0, ui.dp(2)));
        if (p.day == null) return box;
        String day = day(p.day);
        box.addView(para(getString(R.string.letter_period_safe, day, day(p.base)), 14, ui.text), Page.full(0, ui.dp(4)));
        Letters.Date d = new Letters.Date(day, "", p.text, Letters.Date.DEADLINE, false);
        View add = ui.actionPill(Icons.Kind.PLUS, getString(R.string.letter_calendar));
        add.setOnClickListener(Ui.once(v -> calendar(d, Letters.ymd(day), r)));
        box.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private static String day(java.time.LocalDate d) {
        return String.format(java.util.Locale.ROOT, "%02d.%02d.%d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }

    /** The phone's calendar app with a new event filled in: a deadline all day, an appointment at its time. */
    private void calendar(Letters.Date d, int[] ymd, Letters.Report r) {
        boolean allDay = d.time.isEmpty();
        long[] when = Letters.eventTimes(ymd, d.time, java.util.TimeZone.getDefault());
        String from = r.senderNames.isEmpty() ? "" : r.senderNames.get(0);
        String title = getString(d.kind == Letters.Date.DEADLINE ? R.string.letter_deadline : R.string.letter_appointment)
                + (from.isEmpty() ? "" : " · " + from);
        StringBuilder desc = new StringBuilder(d.context);
        for (String ref : r.references) desc.append('\n').append(ref);
        Intent it = new Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, when[0])
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, when[1])
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
                .putExtra(CalendarContract.Events.TITLE, title)
                .putExtra(CalendarContract.Events.DESCRIPTION, desc.toString());
        try {
            startActivity(it);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.letter_no_calendar, Toast.LENGTH_LONG).show();
        }
    }

    private View copyRow(String shown, String copied) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = ui.text(15, ui.text, Ui.REGULAR);
        t.setText(shown);
        t.setTextIsSelectable(true);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.accent, getString(R.string.copy) + " " + shown);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(shown, copied));
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        });
        row.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        return row;
    }

    /** No legal advice, where to get help, and the whole letter translated or its new words. */
    private void disclaimer(LinearLayout c, String text) {
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(8));
        View tr = ui.actionPill(Icons.Kind.GLOBE, getString(R.string.letter_translate));
        tr.setOnClickListener(Ui.once(v -> startActivity(MainActivity.internal(this)
                .putExtra(MainActivity.EXTRA_TEXT, text.length() > 4500 ? text.substring(0, 4500) : text)
                .putExtra(MainActivity.EXTRA_LANG, Lang.DE.code))));       // Back comes back to the letter
        row.addView(tr);
        View words = ui.actionPill(Icons.Kind.LIST, getString(R.string.find_new_words));
        words.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, TextWordsActivity.class)
                .putExtra(TextWordsActivity.EXTRA_TEXT, text).putExtra(TextWordsActivity.EXTRA_PRIVATE, true))));
        row.addView(words);
        c.addView(row, Page.full(ui.dp(16), ui.dp(12)));
        TextView d = para(getString(R.string.letter_disclaimer), 13, ui.sub);
        d.setTextIsSelectable(false);
        c.addView(d, Page.full());
    }
}
