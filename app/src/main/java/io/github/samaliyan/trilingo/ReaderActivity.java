package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read any text — pasted, from a web link, an EPUB book, a PDF (read on the phone with text recognition) or a
 * text file — with every word marked by how well it is known (as in LingQ): a line under a new one, dots under one
 * being learned ({@link TextMarks}), a known one plain. A tap shows a word's meaning; Save keeps it with its sentence (for review "In a sentence"),
 * "I know this word" makes it plain everywhere. Above the text: how much of it the reader knows, which says
 * whether it suits them (about 95% is comfortable reading).
 */
public final class ReaderActivity extends Activity {
    private static final int PICK_FILE = 41;

    private Ui ui;
    private Page page;
    private Library lib;
    private Notebook nb;
    private Store store;

    private Library.Item item;
    private List<String> pages = new ArrayList<>();
    private int at;
    /** Each different word of the text (as written) → how well it is known. */
    private final Map<String, Reading.Status> status = new HashMap<>();
    /** The open text's words as they are counted and coloured ("kommt … an": ankommen). */
    private ReaderWords words;
    private Reading.Stats stats;
    /** Bumped when another text opens: late work for the old one is dropped. */
    private volatile int gen;
    /** The dictionary is loaded (languages can be told); a file picked before that waits in {@link #pendingPick}. */
    private boolean ready;
    private Uri pendingPick;
    /** The rest of a long text, to go on with at its end; null when there is none here. */
    private File rest;
    /** The page read aloud: not, now, or stopped in the middle (it goes on from that sentence); a newer reading has a new number. */
    private static final int SILENT = 0, READS = 1, PAUSED = 2;
    private int voice;
    private int listenRun;
    private boolean slow;
    private LinearLayout listenPill;
    /** The bar under the page while it is read aloud: go on or pause, slow, stop. */
    private LinearLayout playPill;
    /** The page's sentences, and the one read (or to go on from). */
    private List<int[]> ranges = new ArrayList<>();
    private int line;
    /** The page's text view, and the sentence being read aloud in it (start, end), or null. */
    private TextView pageView;
    private int[] reading;
    /** The marks of its words and of that sentence, and the bar beside it. */
    private TextMarks marks;
    private TextMarks.Bar readBar;
    /** Holds "Check my words" at the end of the page. */
    private LinearLayout checkHolder;
    /** The menu of an open text (its language), in the top bar; the bar "60 words marked as known · Undo". */
    private android.widget.ImageButton menu;
    private UndoBar undo;
    /** The words looked up in the open text (for "Check my words"), with their sentences; cleared for another text. */
    private final java.util.LinkedHashMap<String, WordSheet.Recall> looked = new java.util.LinkedHashMap<>();

    private static Library shared;

    static synchronized Library library(android.content.Context c) {
        if (shared == null) shared = new Library(new File(c.getApplicationContext().getFilesDir(), "reader"),
                new File(c.getApplicationContext().getNoBackupFilesDir(), "reader"));
        return shared;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Net.start(this);                                 // the disk caches for pictures and meanings
        Links.safe(this);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        nb = Store.notebook(this);
        page = new Page(this, ui, getString(R.string.reader));
        menu = ui.iconButton(Icons.Kind.MORE, ui.sub, getString(R.string.reader_options));
        menu.setVisibility(View.GONE);
        menu.setOnClickListener(v -> options());
        page.action(menu);
        page.column(640);
        page.content.setClipToPadding(false);         // the bar beside the lines read aloud stands in the margin
        undo = new UndoBar(this, ui);
        slow = saved != null && saved.getBoolean("slow");
        lib = library(this);
        String open = saved == null ? null : saved.getString("open");
        int openAt = saved == null ? 0 : saved.getInt("at");
        Lexicon.load(this, () -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            Intent in = getIntent();
            if (open != null && lib.get(open) != null) {
                open(lib.get(open), openAt);
                restoreLooked(saved);
            } else if (saved == null && Intent.ACTION_SEND.equals(in.getAction())) shared(in);
            else home();
            if (saved != null) askFull();               // turned while the question was open
            ready = true;
            if (pendingPick != null) {
                Uri u = pendingPick;
                pendingPick = null;
                readFile(u);
            }
        }));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("slow", slow);
        if (item != null) {
            out.putString("open", item.id);
            out.putInt("at", at);
            // "Check my words": the words looked up in this text and where the learner is with each
            ArrayList<String> words = new ArrayList<>(), meanings = new ArrayList<>(), sentences = new ArrayList<>();
            int[] states = new int[looked.size()];
            int k = 0;
            for (WordSheet.Recall r : looked.values()) {
                words.add(r.word);
                meanings.add(r.meaning);
                sentences.add(r.sentence);
                states[k++] = r.state;
            }
            out.putStringArrayList("looked", words);
            out.putStringArrayList("lookedMeaning", meanings);
            out.putStringArrayList("lookedSentence", sentences);
            out.putIntArray("recallState", states);
        }
    }

    /** The words looked up in the text open before the screen turned, with where the learner was with each. */
    private void restoreLooked(Bundle in) {
        ArrayList<String> words = in.getStringArrayList("looked"), meanings = in.getStringArrayList("lookedMeaning"),
                sentences = in.getStringArrayList("lookedSentence");
        int[] states = in.getIntArray("recallState");
        if (words == null || meanings == null || sentences == null || states == null) return;
        int n = Math.min(Math.min(words.size(), meanings.size()), Math.min(sentences.size(), states.length));
        for (int k = 0; k < n; k++) {
            String w = words.get(k);
            if (w == null || w.isEmpty() || looked.containsKey(w)) continue;
            WordSheet.Recall r = new WordSheet.Recall(w, meanings.get(k) == null ? "" : meanings.get(k), sentences.get(k), "");
            int st = states[k];
            r.state = st >= WordSheet.Recall.HIDDEN && st <= WordSheet.Recall.NOT_YET ? st : WordSheet.Recall.HIDDEN;
            looked.put(w, r);
        }
    }

    @Override protected void onDestroy() {
        gen++;              // a page or PDF still being read in the background stops
        if (isFinishing() && full != null) {
            full.in.drop();
            full = null;
        }
        if (fullDialog != null) fullDialog.dismiss();       // turned: the new screen asks again
        super.onDestroy();
    }

    @Override protected void onPause() {
        super.onPause();
        keepPlace(place());
        Speech.stop();                                // it can go on from that sentence
    }

    /** Turned: the lines are cut anew, the text stays where it was. */
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        int keep = place();
        super.onConfigurationChanged(c);
        if (keep > 0) page.scroll.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                page.scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                goTo(keep);
            }
        });
    }

    @Override public void onBackPressed() {
        // a page, file or PDF being fetched: Back cancels it and shows the list, the Reader stays open
        if (item == null && page.content.findViewWithTag("busy") != null) {
            home();
            return;
        }
        if (item != null) {
            keepPlace(place());
            home();
            return;
        }
        super.onBackPressed();
    }

    private void keepPlace(int place) {
        // (while the next part is fetched the page is not there: its place was kept before)
        if (item == null || pages.isEmpty() || page.content.findViewWithTag("busy") != null) return;
        item.place = place;
        lib.update(item, at, pages.size(), stats == null ? item.percent : stats.percent(), System.currentTimeMillis());
    }

    /** The first letter of the page's text on the screen, 0 at the top of the page. */
    private int place() {
        TextView t = pageView;
        android.text.Layout l = t == null || item == null || pages.isEmpty() ? null : t.getLayout();
        int y = page.scroll.getScrollY();
        if (l == null || y <= textTop()) return 0;
        return l.getLineStart(l.getLineForVertical(y - textTop() + ui.dp(4)));
    }

    /** Where the page's text begins on the scrolled page. */
    private int textTop() {
        return pageView.getTop() + ((View) pageView.getParent()).getTop();
    }

    /** Scrolls to a {@link #place}. */
    private void goTo(int place) {
        TextView t = pageView;
        android.text.Layout l = t == null ? null : t.getLayout();
        if (l != null && place > 0 && place <= t.length()) page.scroll.scrollTo(0, textTop() + l.getLineTop(l.getLineForOffset(place)));
    }

    // ------------------------------------------------------------------ the list of texts

    private void home() {
        gen++;
        silence();                                    // the page read aloud stops with it
        item = null;
        pageView = null;
        menu.setVisibility(View.GONE);
        page.title.setText(R.string.reader);
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView intro = ui.text(15, ui.sub, Ui.REGULAR);
        intro.setText(R.string.reader_intro);
        intro.setLineSpacing(0, 1.25f);
        c.addView(intro, Page.full(ui.dp(4), ui.dp(14)));
        PracticeActivity.Flow add = new PracticeActivity.Flow(this, ui.dp(8));
        LinearLayout paste = ui.actionPill(Icons.Kind.PASTE, getString(R.string.reader_paste));
        paste.setOnClickListener(v -> askText());
        add.addView(paste, wrap());
        LinearLayout link = ui.actionPill(Icons.Kind.GLOBE, getString(R.string.reader_link));
        link.setOnClickListener(v -> askLink());
        add.addView(link, wrap());
        LinearLayout file = ui.actionPill(Icons.Kind.FOLDER, getString(R.string.reader_file));
        file.setOnClickListener(v -> pickFile());
        add.addView(file, wrap());
        c.addView(add, Page.full(0, ui.dp(18)));

        List<Library.Item> items = lib.items();
        if (items.isEmpty()) {
            TextView none = ui.text(14, ui.sub, Ui.REGULAR);
            none.setText(R.string.reader_none);
            none.setLineSpacing(0, 1.25f);
            c.addView(none, Page.full(ui.dp(8), 0));
            return;
        }
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(R.string.reader_your_texts);
        Ui.heading(h);
        c.addView(h, Page.full(ui.dp(4), ui.dp(8)));
        for (Library.Item i : items) c.addView(row(i), Page.full(0, ui.dp(8)));
    }

    private View row(Library.Item i) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.ripple(ui.round(ui.surface, 16), 16));
        b.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(Ui.in(i.lang, i.title));
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.addView(t);
        TextView s = ui.text(13, ui.sub, Ui.REGULAR);
        StringBuilder sb = new StringBuilder(i.lang.label);
        if (i.pages > 0) sb.append(" · ").append(getString(R.string.reader_page_of, i.page + 1, i.pages));
        if (i.percent >= 0) sb.append(" · ").append(getString(R.string.reader_known_short, i.percent));
        if (!i.source.isEmpty()) sb.append(" · ").append(host(i.source));
        s.setText(sb);
        b.addView(s, Page.full(ui.dp(4), 0));
        b.setOnClickListener(Ui.once(v -> open(i, i.page)));
        b.setOnLongClickListener(v -> {
            askRemove(i);
            return true;
        });
        // removing a text was only a long press, which nobody finds: a visible ✕ beside it too
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        android.widget.ImageButton x = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.reader_remove_desc, i.title));
        x.setOnClickListener(v -> askRemove(i));
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
        xp.leftMargin = ui.dp(4);
        r.addView(x, xp);
        return r;
    }

    private void askRemove(Library.Item i) {
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setMessage(getString(R.string.reader_delete, i.title))
                .setPositiveButton(R.string.remove, (d, w) -> {
                    lib.remove(i);
                    home();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static String host(String source) {
        if (!source.startsWith("http")) return source;
        try {
            String h = Uri.parse(source).getHost();
            return h == null ? source : h.replaceFirst("^www\\.", "");
        } catch (RuntimeException e) {
            return source;
        }
    }

    private ViewGroup.LayoutParams wrap() {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // ------------------------------------------------------------------ getting a text

    private String clip() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        try {
            ClipData d = cm == null ? null : cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return "";
            CharSequence t = d.getItemAt(0).coerceToText(this);
            return t == null ? "" : t.toString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    private EditText field(int hint, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(ui.sub);
        e.setTextColor(ui.text);
        ui.textSize(e, 16);
        e.setInputType(multi ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (multi) {
            e.setMinLines(5);
            e.setMaxLines(10);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else e.setSingleLine(true);
        return e;
    }

    private View padded(View v) {
        LinearLayout box = new LinearLayout(this);
        box.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        box.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private void askText() {
        EditText e = field(R.string.reader_paste_hint, true);
        String c = clip();
        if (c.trim().length() > 40 && !c.trim().matches("https?://\\S+")) e.setText(c);
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.reader_paste)
                .setView(padded(e))
                .setPositiveButton(R.string.reader_read, (d, w) -> given("", e.getText().toString()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void askLink() {
        EditText e = field(R.string.reader_link_hint, false);
        String c = clip().trim();
        if (c.matches("https?://\\S+")) e.setText(c);
        new AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.reader_link)
                .setView(padded(e))
                .setPositiveButton(R.string.reader_read, (d, w) -> fetch(e.getText().toString(), null))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Shared from another app: a link (alone, or with its page's title) is fetched, a file opened, text read as it is. */
    private void shared(Intent in) {
        CharSequence shared = in.getCharSequenceExtra(Intent.EXTRA_TEXT);    // styled text from some apps
        String t = shared == null ? "" : shared.toString().trim();
        String subject = in.getStringExtra(Intent.EXTRA_SUBJECT);
        home();
        Uri file = stream(in);
        if (file != null && (t.isEmpty() || !"text/plain".equals(in.getType()))) readFile(file);
        else if (!t.isEmpty()) given(subject == null ? "" : subject, t);
    }

    /** The file another app shares; not one of this app's own, nor a path (only the other app could say whose it is). */
    static Uri stream(Intent in) {
        Object o;
        try {
            android.os.Bundle x = in.getExtras();
            o = x == null ? null : x.get(Intent.EXTRA_STREAM);
        } catch (RuntimeException e) {
            return null;                              // a class of the other app in it
        }
        if (!(o instanceof Uri) || !"content".equals(((Uri) o).getScheme())) return null;
        String a = ((Uri) o).getAuthority();
        return a == null || a.startsWith("io.github.samaliyan.trilingo") ? null : (Uri) o;
    }

    /** A text pasted or shared: only a link (or a title and a link, as browsers share) is that page. */
    private void given(String title, String text) {
        String link = Text.menuLink(text);
        if (link != null) fetch(link, new Incoming(title, "", Reading.plain(text)));
        else take(new Incoming(title, "", Reading.plain(text)).cut());
    }

    private void busy(int msg) {
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView t = ui.text(16, ui.sub, Ui.REGULAR);
        t.setText(msg);
        t.setTag("busy");
        t.setKeepScreenOn(true);                      // a PDF takes a minute
        t.setGravity(Gravity.CENTER);
        c.addView(t, Page.full(ui.dp(48), 0));
    }

    /** The page behind a link; when it cannot be loaded and {@code beside} says something (a message with a link), that is read. */
    private void fetch(String typed, Incoming beside) {
        String u = Incoming.address(typed);
        if (u == null) {
            Toast.makeText(this, R.string.reader_bad_link, Toast.LENGTH_SHORT).show();
            return;
        }
        final int g = ++gen;
        busy(R.string.reader_loading_page);
        Net.run(() -> Incoming.link(this, u, () -> g == gen, (p, last, all) -> reading(g, p, last, all)), (r, err) -> {
            if (g != gen || isDestroyed()) {
                if (r != null) r.drop();
                return;
            }
            if (r != null) {
                take(r);
                return;
            }
            home();
            Toast.makeText(this, Incoming.Unreadable.message(err, R.string.reader_page_failed), Toast.LENGTH_LONG).show();
            if (beside != null && Reading.count(beside.text.replaceAll("https?://\\S+", " ")) >= 5) take(beside);
        });
    }

    /** "Reading page 3 of 60…" while a PDF is read. */
    private void reading(int g, int p, int last, int all) {
        runOnUiThread(() -> {
            View t = page.content.findViewWithTag("busy");
            if (t instanceof TextView && g == gen)
                ((TextView) t).setText(last < all ? getString(R.string.reader_reading_pdf_part, p, last, all) : getString(R.string.reader_reading_pdf_page, p, last));
        });
    }

    /**
     * Whether a host is on the internet (checked for every redirect too): not the phone, not the home
     * network, by any of its addresses (a name that leads to 192.168.… included).
     */
    static boolean publicHost(String host) {
        if (host == null || host.isEmpty() || localHost(host)) return false;
        try {
            for (java.net.InetAddress a : java.net.InetAddress.getAllByName(host)) {
                if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
                        || a.isMulticastAddress()) return false;
                byte[] b = a.getAddress();
                if (b.length == 16 && (b[0] & 0xFE) == 0xFC) return false;                       // IPv6 private
                if (b.length == 4 && (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64) return false;  // carrier network
            }
            return true;
        } catch (java.io.IOException | SecurityException e) {
            return false;
        }
    }

    /** A host on the phone or the home network: not fetched (a link shared by another app cannot reach it). */
    static boolean localHost(String host) {
        String h = host.toLowerCase(java.util.Locale.ROOT);
        return h.equals("localhost") || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home") || h.endsWith(".internal")
                || h.startsWith("[")                                          // an IPv6 address
                || h.matches("(127|10|0)\\..*|192\\.168\\..*|169\\.254\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*");
    }

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/epub+zip", "application/pdf", "text/plain", "text/html"});
        try {
            startActivityForResult(i, PICK_FILE);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.reader_no_files, Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_FILE || res != RESULT_OK || data == null || data.getData() == null) return;
        if (!ready) {
            // the screen was made again (Android closed the app meanwhile): read once the dictionary is there
            pendingPick = data.getData();
            return;
        }
        readFile(data.getData());
    }

    /** A file picked or shared: read (in the background) and kept. */
    private void readFile(Uri uri) {
        String name = displayName(uri);
        final int g = ++gen;
        busy(name.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf") ? R.string.reader_reading_pdf : R.string.reader_loading_file);
        Net.run(() -> Incoming.file(this, uri, name, () -> g == gen, (p, last, all) -> reading(g, p, last, all)), (r, err) -> {
            if (g != gen || isDestroyed()) {
                if (r != null) r.drop();
                return;
            }
            if (r != null) {
                take(r);
                return;
            }
            home();
            Toast.makeText(this, Incoming.Unreadable.message(err, R.string.reader_file_failed), Toast.LENGTH_LONG).show();
        });
    }

    /** The next pages of a long PDF, or the next part of a long text: a text of its own, opened. */
    private void readOn() {
        final Library.Item from = item;
        final File f = rest;
        if (from == null || f == null) return;
        keepPlace(place());
        silence();
        final int g = ++gen;
        busy(from.pdfPages > 0 ? R.string.reader_reading_pdf : R.string.loading);
        Net.run(() -> {
            try {
                return Incoming.next(this, from, f, () -> g == gen, (p, last, all) -> reading(g, p, last, all));
            } catch (Incoming.Unreadable e) {
                if (e.message == R.string.reader_pdf_end) lib.ended(from);
                throw e;
            }
        }, (r, err) -> {
            if (g != gen || isDestroyed()) {
                if (r != null) r.drop();
                return;
            }
            if (r != null) {
                take(r);
                return;
            }
            Toast.makeText(this, Incoming.Unreadable.message(err, R.string.reader_file_failed), Toast.LENGTH_LONG).show();
            if (!from.more) rest = null;
            show();
        });
    }

    private String displayName(Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null) return n;
            }
        } catch (RuntimeException e) {
            // no name
        }
        String p = uri.getLastPathSegment();
        return p == null ? "" : p;
    }

    /** A text to read: its language found, kept in the library, opened. */
    private void take(Incoming in) {
        final int g = ++gen;
        busy(R.string.loading);
        Net.run(() -> {
            if (in.before == null && Reading.count(in.text) < 5) throw new Incoming.Unreadable(R.string.reader_too_short, null);
            Words de = Lexicon.words(Lang.DE), en = Lexicon.words(Lang.EN);
            if (in.lang == null) in.lang = Reading.language(in.text, w -> de != null && de.known(w), w -> en != null && en.known(w));
            if (in.lang == null || in.lang == Lang.FA) throw new Incoming.Unreadable(R.string.reader_language, null);
            return lib.wouldGo(in.title, in.source, in.lang, in.text);
        }, (gone, err) -> {
            if (g != gen || isDestroyed()) {
                in.drop();
                return;
            }
            if (err == null && gone == null) {
                keep(in);
                return;
            }
            home();
            if (gone == null) {
                in.drop();
                Toast.makeText(this, Incoming.Unreadable.message(err, R.string.reader_file_failed), Toast.LENGTH_LONG).show();
                return;
            }
            full = new Full(in, gone);
            askFull();
        });
    }

    /** A text that waits for the answer to "The reader is full". */
    private static final class Full {
        final Incoming in;
        final Library.Item gone;

        Full(Incoming in, Library.Item gone) {
            this.in = in;
            this.gone = gone;
        }
    }

    /** Kept over a rotation: the screen made anew asks again. Main thread. */
    private static Full full;
    private android.app.AlertDialog fullDialog;

    /** The reader is full: a text that was begun is not dropped without a question. */
    private void askFull() {
        final Full f = full;
        if (f == null || fullDialog != null) return;
        fullDialog = new android.app.AlertDialog.Builder(this, ui.dialogTheme())
                .setTitle(R.string.reader_full_title)
                .setMessage(getString(R.string.reader_full, Library.MAX_TEXTS, f.gone.title, f.gone.page + 1, Math.max(f.gone.pages, f.gone.page + 1)))
                .setPositiveButton(R.string.reader_full_go, (d, w) -> {
                    answeredFull();
                    keep(f.in);
                })
                .setNeutralButton(R.string.backup_now, (d, w) -> {
                    answeredFull();
                    f.in.drop();
                    startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_BACKUP, true));
                })
                .setNegativeButton(android.R.string.cancel, (d, w) -> d.cancel())
                .setOnCancelListener(d -> {
                    answeredFull();
                    f.in.drop();
                })
                .show();
    }

    private void answeredFull() {
        full = null;
        fullDialog = null;
    }

    /** Keeps a text in the library and opens it. */
    private void keep(Incoming in) {
        final int g = ++gen;
        busy(R.string.loading);
        Net.run(() -> in.keep(lib), (i, err) -> {
            if (g != gen || isDestroyed()) return;
            if (i == null) {
                in.drop();
                home();
                Toast.makeText(this, R.string.reader_no_space, Toast.LENGTH_LONG).show();
                return;
            }
            open(i, i.page);       // a text kept before: where it was read to
        });
    }

    // ------------------------------------------------------------------ reading

    private void open(Library.Item i, int startAt) {
        if (item != i) looked.clear();
        silence();
        pageView = null;
        item = i;
        // the old text's pages are not this one's (its place is not kept for this one while it loads)
        pages = new ArrayList<>();
        at = Math.max(0, startAt);
        final int place = startAt == i.page ? i.place : 0;
        stats = null;
        final int g = ++gen;
        busy(R.string.loading);
        page.title.setText(i.title);
        // the saved words, read here (the notebook belongs to the main thread)
        Map<String, Double> saved = savedWords(i.lang);
        java.util.function.Predicate<String> known = w -> lib.isKnown(i.lang, w), not = w -> lib.isNotKnown(i.lang, w);
        String my = store.myLevel(i.lang);
        Net.run(() -> {
            String text = lib.text(i);
            if (text == null) throw new java.io.IOException("cannot read");    // not removed: it may read next time
            List<String> ps = Reading.pages(text, i.lang, i.layout);
            Map<String, Reading.Status> st = new HashMap<>();
            ReaderWords rw = new ReaderWords(Lexicon.inText(), Lexicon.resolver(), i.lang, w -> Lexicon.level(w, i.lang));
            Reading.Stats s = rw.stats(ps, w -> {
                Reading.Status x = rw.judge(w, saved, known, not, my);
                st.put(w, x);
                return x;
            });
            return new Object[]{ps, st, s, lib.rest(i), rw};
        }, (r, err) -> {
            if (g != gen || isDestroyed()) return;
            if (r == null) {
                home();
                Toast.makeText(this, R.string.reader_file_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            @SuppressWarnings("unchecked") List<String> ps = (List<String>) r[0];
            @SuppressWarnings("unchecked") Map<String, Reading.Status> st = (Map<String, Reading.Status>) r[1];
            if (ps.isEmpty()) {
                // its file is gone or empty: back to the list
                lib.remove(i);
                home();
                Toast.makeText(this, R.string.reader_file_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            pages = ps;
            status.clear();
            status.putAll(st);
            stats = (Reading.Stats) r[2];
            rest = (File) r[3];
            words = (ReaderWords) r[4];
            at = Math.max(0, Math.min(startAt, pages.size() - 1));
            menu.setVisibility(View.VISIBLE);
            show();
            // where it was left: when the lines are there
            if (place > 0) pageView.post(() -> goTo(place));
        });
    }

    // the saved words of the last call, kept while the notebook has not changed: a word marked or saved in the
    // sheet asks again, and with thousands of cards a pass over them all (and a sort) each time was slow
    private Map<String, Double> savedMap;
    private Lang savedLang;
    private Notebook savedNb;
    private int savedChanges;

    /**
     * The saved words of a language by {@link Reading#key}, with their review interval. The map is never
     * changed once made (a read on another thread may hold it): a change in the notebook makes a new one.
     */
    private Map<String, Double> savedWords(Lang l) {
        if (savedMap != null && savedLang == l && savedNb == nb && savedChanges == nb.changes) return savedMap;
        Map<String, Double> m = new HashMap<>();
        for (Notebook.Card c : nb.saved(null)) if (c.lang == l) m.put(Reading.key(c.word), c.interval);
        savedMap = m;
        savedLang = l;
        savedNb = nb;
        savedChanges = nb.changes;
        return m;
    }

    private void show() {
        if (item == null || pages.isEmpty()) return;
        LinearLayout c = page.content;
        c.removeAllViews();
        page.title.setText(item.title);

        String text = pages.get(at);
        TextView t = ui.text(store.textScale() >= 2 ? 19 : 18, ui.text, Ui.REGULAR);
        t.setLineSpacing(ui.dp(4), 1.25f);
        t.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        WordSheet.words(this, ui, t, text, item.lang, (w, pos) -> tapped(w, text, pos));
        marks = new TextMarks(t, ui);
        words.each(text, (w, a, b) -> {
            Reading.Status st = status.get(w);
            if (st == Reading.Status.NEW || st == Reading.Status.LEARNING) marks.word(a, b, st == Reading.Status.LEARNING);
        });
        pageView = t;
        c.addView(statsCard(), Page.full(ui.dp(4), ui.dp(12)));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bp = Page.full();
        readBar = TextMarks.Bar.inBox(box, t, ui, bp);
        box.addView(t, Page.full());
        c.addView(box, bp);
        if (voice != SILENT && reading != null) markReading(reading, false);

        // the page's end: all new words known, and the next page
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int fresh = newOnPage(text).size();
        if (fresh > 0) {
            TextView all = ui.pill(getResources().getQuantityString(R.plurals.reader_all_known, fresh, fresh), false);
            all.setAllCaps(false);
            all.setOnClickListener(v -> {
                markAll(newOnPage(text));
                Feel.tick(v);
            });
            c.addView(all, Page.full(ui.dp(20), 0));
        }
        if (at > 0) {
            TextView prev = ui.pill(getString(R.string.reader_previous), false);
            prev.setOnClickListener(v -> turn(-1));
            row.addView(prev, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));   // as high as the other one
        }
        if (at < pages.size() - 1) {
            TextView next = ui.pill(getString(R.string.reader_next), true);
            next.setOnClickListener(v -> turn(1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            if (at > 0) lp.leftMargin = ui.dp(10);
            row.addView(next, lp);
        }
        Library.Item after = at == pages.size() - 1 && item.next != null ? lib.get(item.next) : null;
        if (at == pages.size() - 1 && (after != null || rest != null)) {
            TextView on = ui.pill(after != null || item.pdfPages == 0 ? getString(R.string.reader_next_part)
                    : getString(R.string.reader_read_on, item.pdfTo + 1, Math.min(item.pdfPages, item.pdfTo + PdfText.STEP)), true);
            on.setOnClickListener(Ui.once(v -> {
                if (after == null) readOn();
                else open(after, after.page);
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2);
            if (at > 0) lp.leftMargin = ui.dp(10);
            row.addView(on, lp);
        }
        if (row.getChildCount() > 0) c.addView(row, Page.full(ui.dp(12), 0));
        checkHolder = new LinearLayout(this);
        c.addView(checkHolder, Page.full());
        updateCheck();
        TextView pg = ui.text(13, ui.sub, Ui.REGULAR);
        pg.setText(getString(R.string.reader_page_of, at + 1, pages.size()));
        pg.setGravity(Gravity.CENTER);
        c.addView(pg, Page.full(ui.dp(10), ui.dp(16)));
    }

    /** All new words of the page are known: marked, with Undo (one slip marked 60 words for good). */
    private void markAll(List<String> words) {
        final Library.Item it = item;
        final Lang lang = it.lang;
        List<String> not = lib.notKnown(lang, words), fresh = lib.addKnown(lang, words);
        Set<String> now = new HashSet<>();
        for (String w : words) now.add(Reading.key(w));
        // the same word written otherwise on another page ("Haus", "haus") is known too
        List<String> changed = new ArrayList<>();
        for (Map.Entry<String, Reading.Status> s : status.entrySet())
            if (s.getValue() == Reading.Status.NEW && now.contains(Reading.key(s.getKey()))) {
                s.setValue(Reading.Status.KNOWN);
                changed.add(s.getKey());
            }
        redraw();
        undo.show(getResources().getQuantityString(R.plurals.reader_marked, words.size(), words.size()), () -> {
            lib.forget(lang, fresh, not);
            if (item != it || pages.isEmpty()) return;
            for (String w : changed) status.put(w, Reading.Status.NEW);
            redraw();
        });
    }

    /** The page drawn again after its words' states changed, where it was. */
    private void redraw() {
        recount();
        int y = page.scroll.getScrollY();
        show();
        page.scroll.post(() -> page.scroll.scrollTo(0, y));
    }

    /** The words looked up so far: do they stick? "Check my words" at the page's end (meanings hidden until tapped). */
    private void updateCheck() {
        LinearLayout h = checkHolder;
        if (h == null) return;
        h.removeAllViews();
        if (looked.isEmpty()) return;
        LinearLayout check = ui.actionPill(Icons.Kind.CHECK, getString(R.string.recall_check) + " (" + looked.size() + ")");
        check.setOnClickListener(Ui.once(v -> checkWords()));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = ui.dp(12);
        h.addView(check, lp);
    }

    /** "Check my words": the words looked up in this text, each with its sentence and the meaning hidden. */
    private void checkWords() {
        if (item == null || looked.isEmpty()) return;
        Sheet s = new Sheet(this, ui, getString(R.string.recall_check), item.title);
        Library.Item it = item;
        // a word saved by "Not yet" is coloured again on the page
        s.body.addView(WordSheet.recallCheck(this, ui, item.lang, new ArrayList<>(looked.values()), folder(),
                w -> {
                    if (!isFinishing() && !isDestroyed()) refresh(it, w);
                }), Page.full());
        s.show();
    }

    private void turn(int by) {
        at = Math.max(0, Math.min(pages.size() - 1, at + by));
        keepPlace(0);
        silence();
        show();
        page.scroll.post(() -> page.scroll.scrollTo(0, 0));
    }

    /** "About 86% of the words are probably familiar · 23 new words", how that is worked out, a bar, and what the marks mean. */
    private View statsCard() {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.round(ui.surface, 16));
        b.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        int p = stats.percent();
        TextView t = ui.text(15, ui.text, Ui.MEDIUM);
        t.setText(getString(R.string.reader_known, p));
        b.addView(t);
        TextView s = ui.text(13, ui.sub, Ui.REGULAR);
        s.setText(getString(p >= 95 ? R.string.reader_fit_easy : p >= 85 ? R.string.reader_fit_good : R.string.reader_fit_hard)
                + " · " + getResources().getQuantityString(R.plurals.reader_new_words, stats.newWords, stats.newWords));
        s.setLineSpacing(0, 1.15f);
        b.addView(s, Page.full(ui.dp(2), 0));
        TextView how = ui.text(13, ui.accent, Ui.MEDIUM);
        how.setText(R.string.reader_how);
        how.setGravity(Gravity.CENTER_VERTICAL);
        how.setMinHeight(ui.dp(48));
        how.setPadding(0, 0, ui.dp(12), 0);
        how.setBackground(ui.ripple(null, 10));
        how.setOnClickListener(Ui.once(v -> how()));
        b.addView(how, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        String part = part();
        if (!part.isEmpty()) {
            TextView n = ui.text(13, ui.sub, Ui.REGULAR);
            n.setText(part);
            n.setLineSpacing(0, 1.15f);
            b.addView(n, Page.full(0, ui.dp(8)));
        }
        // the bar: known, learning, new
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(ui.round(ui.line, 4));
        int counted = Math.max(1, stats.words - stats.names);
        addBar(bar, stats.known, counted, ui.good);
        addBar(bar, stats.learning, counted, marks.learning);
        addBar(bar, stats.fresh, counted, marks.fresh);
        b.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(6)));
        // the legend in the bar's order: each with the bar's colour, and shown as the words look in the text
        LinearLayout legend = new LinearLayout(this);
        legend.setGravity(Gravity.CENTER_VERTICAL);
        PracticeActivity.Flow keys = new PracticeActivity.Flow(this, ui.dp(6));   // wraps on a narrow screen
        keys.addView(chip(R.string.reader_legend_known, Reading.Status.KNOWN, ui.good));
        keys.addView(told(chip(R.string.reader_legend_learning, Reading.Status.LEARNING, marks.learning), Reading.Status.LEARNING));
        keys.addView(told(chip(R.string.reader_legend_new, Reading.Status.NEW, marks.fresh), Reading.Status.NEW));
        legend.addView(keys, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams lp = Page.full(ui.dp(10), 0);
        b.addView(legend, lp);
        // the whole page read aloud
        LinearLayout listen = ui.actionPill(Icons.Kind.SPEAK, getString(R.string.listen));
        listenPill = listen;
        setListen();
        listen.setOnClickListener(v -> {
            if (voice == SILENT) play(0);
            else silence();
        });
        if (Speech.canSpeak(item.lang)) {
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.leftMargin = ui.dp(6);
            legend.addView(listen, sp);
        }
        return b;
    }

    /** What the share of familiar words is made of: the learner's level, their own marks, Review; and how to put it right. */
    private void how() {
        if (item == null || pages.isEmpty() || words == null) return;
        final Library.Item i = item;
        final Lang lang = i.lang;
        final List<String> ps = pages;
        final ReaderWords rw = words;
        final String my = store.myLevel(lang);
        final int percent = stats.percent();
        Map<String, Double> saved = savedWords(lang);
        java.util.function.Predicate<String> known = w -> lib.isKnown(lang, w), not = w -> lib.isNotKnown(lang, w);
        // (a book has many words: not on the main thread)
        Net.run(() -> ReaderWords.shares(rw.bases(ps, w -> rw.basis(w, saved, known, not, my))), (n, err) -> {
            if (n == null || item != i || isFinishing() || isDestroyed()) return;
            Sheet s = new Sheet(this, ui, getString(R.string.reader_how), getString(R.string.reader_known, percent));
            int[] lines = {R.string.reader_how_level, R.string.reader_how_marked, R.string.reader_how_reviewed, R.string.reader_how_learning};
            for (int k = 0; k < n.length; k++) {
                if (n[k] <= 0) continue;
                TextView t = ui.text(15, ui.text, Ui.REGULAR);
                t.setText(k == 0 ? getString(lines[k], n[k], my) : getString(lines[k], n[k]));
                t.setLineSpacing(0, 1.2f);
                s.body.addView(t, Page.full(0, ui.dp(10)));
            }
            TextView note = ui.text(14, ui.sub, Ui.REGULAR);
            note.setText(R.string.reader_how_note);
            note.setLineSpacing(0, 1.25f);
            s.body.addView(note, Page.full(ui.dp(4), ui.dp(8)));
            s.show();
        });
    }

    /** What the learner should know of a long text or PDF: which part it is, pages that could not be read. "" for a whole one. */
    private String part() {
        Library.Item i = item;
        StringBuilder b = new StringBuilder();
        if (i.pdfPages > 0 && (i.pdfFrom > 0 || i.pdfTo < i.pdfPages)) b.append(getString(R.string.reader_pdf_pages, i.pdfFrom + 1, i.pdfTo, i.pdfPages));
        else if (i.part > 0) b.append(getString(R.string.reader_part, i.part));
        if (i.more) b.append(' ').append(getString(rest != null || i.next != null && lib.get(i.next) != null ? R.string.reader_part_more : R.string.reader_part_gone));
        if (i.pdfLost > 0) b.append(b.length() > 0 ? " " : "").append(getResources().getQuantityString(R.plurals.reader_pdf_lost, i.pdfLost, i.pdfLost));
        return b.toString().trim();
    }

    /** The marks in words, for those who hear the screen: "new: Genehmigung, beantragen…" (the words of this page). */
    private TextView told(TextView chip, Reading.Status st) {
        List<String> words = wordsOf(pages.get(at), st);
        if (words.isEmpty()) return chip;
        String some = String.join(", ", words.subList(0, Math.min(40, words.size())));
        CharSequence list = some + (words.size() > 40 ? "…" : "");
        chip.setContentDescription(android.text.TextUtils.concat(chip.getText().toString(), ": ", Ui.in(item.lang, list)));
        return chip;
    }

    /** The open text's menu: its language, when it was found wrongly (a short or a mixed text). */
    private void options() {
        if (item == null) return;
        Lang other = item.lang == Lang.DE ? Lang.EN : Lang.DE;
        android.widget.PopupMenu m = new android.widget.PopupMenu(this, menu);
        m.getMenu().add(getString(R.string.reader_other_language, other.label));
        m.setOnMenuItemClickListener(x -> {
            if (item == null || pages.isEmpty()) return true;
            keepPlace(place());
            lib.setLang(item, other);
            looked.clear();
            open(item, at);
            return true;
        });
        m.show();
    }

    // ------------------------------------------------------------------ reading aloud

    /** Reads the page aloud from a sentence, the one said marked. */
    private void play(int from) {
        if (item == null || pages.isEmpty()) return;
        String text = pages.get(at);
        ranges = Reading.sentenceRanges(text, 1500, item.lang);
        if (ranges.isEmpty()) return;
        final int run = ++listenRun, first = Math.max(0, Math.min(from, ranges.size() - 1)), before = voice;
        final List<int[]> said = ranges;
        line = first;
        List<String> lines = new ArrayList<>();
        for (int[] r : said.subList(first, said.size())) lines.add(text.substring(r[0], r[1]));
        voice = READS;
        setListen();
        boolean[] began = new boolean[1];
        Speech.speakAll(this, lines, item.lang, slow ? Ui.SLOW_RATE : 1f, new Speech.Progress() {
            @Override public void onLine(int index) {
                if (run != listenRun || index < 0 || first + index >= said.size()) return;
                began[0] = true;
                line = first + index;
                reading = said.get(line);
                if (!isFinishing() && !isDestroyed()) markReading(reading, true);
            }

            @Override public void onDone(boolean finished) {
                if (run != listenRun) return;
                // stopped by something else (a word said, a call, another app in front): it can go on; never begun: as before
                voice = finished ? SILENT : began[0] ? PAUSED : before == READS ? PAUSED : before;
                if (voice == SILENT) reading = null;
                if (isFinishing() || isDestroyed()) return;
                if (voice == SILENT) markReading(null, false);
                setListen();
            }
        });
    }

    /** Stopped in the middle, to go on from the sentence that was being said. */
    private void pause() {
        listenRun++;
        voice = PAUSED;
        Speech.stop();
        setListen();
    }

    /** No page is read aloud any more. */
    private void silence() {
        if (voice == SILENT) return;
        listenRun++;
        voice = SILENT;
        reading = null;
        Speech.stop();
        markReading(null, false);
        setListen();
    }

    /** Marks the sentence being read aloud on the page ({@code r} start and end; null: none), keeping it in view ({@code follow}). */
    private void markReading(int[] r, boolean follow) {
        TextView t = pageView;
        if (t == null) return;
        int[] now = r == null || r[1] > t.length() ? null : r;
        marks.read(now);
        readBar.read(now);
        if (now != null && follow) t.post(() -> {
            android.text.Layout l = t.getLayout();
            if (l == null || t != pageView || r[1] > t.length()) return;
            int top = textTop() + l.getLineTop(l.getLineForOffset(r[0]));
            int bottom = textTop() + l.getLineBottom(l.getLineForOffset(r[1]));
            int y = page.scroll.getScrollY(), h = page.scroll.getHeight();
            if (top < y + ui.dp(24) || bottom > y + h - ui.dp(96)) page.scroll.smoothScrollTo(0, Math.max(0, top - h / 3));
        });
    }

    /** The Listen button and the bar under the page as the voice is; the screen stays on while it reads. */
    private void setListen() {
        page.scroll.setKeepScreenOn(voice == READS);
        LinearLayout b = listenPill;
        if (b != null) label(b, voice == SILENT ? Icons.Kind.SPEAK : Icons.Kind.CLOSE, getString(voice == SILENT ? R.string.listen : R.string.stop), ui.accent);
        if (voice == SILENT) {
            if (playPill != null) page.clearFooter();
            playPill = null;
            return;
        }
        if (playPill == null) {
            LinearLayout f = page.footer(), row = new LinearLayout(this);
            f.removeAllViews();
            row.setGravity(Gravity.CENTER_VERTICAL);
            playPill = ui.actionPill(Icons.Kind.PAUSE, getString(R.string.story_pause), true);
            playPill.setOnClickListener(v -> {
                if (voice == READS) pause();
                else play(line);
            });
            row.addView(playPill);
            TextView sl = ui.pill(getString(R.string.slow), slow);
            sl.setContentDescription(getString(R.string.slow) + ", " + getString(slow ? R.string.on : R.string.off));
            sl.setOnClickListener(v -> {
                slow = !slow;
                sl.setTextColor(slow ? ui.onAccent : ui.accent);
                sl.setBackground(ui.ripple(ui.round(slow ? ui.accent : ui.accentSoft, 20), 20));
                sl.setContentDescription(getString(R.string.slow) + ", " + getString(slow ? R.string.on : R.string.off));
                if (voice == READS) play(line);       // the sentence again at the new speed
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = ui.dp(10);
            row.addView(sl, lp);
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            android.widget.ImageButton x = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.reader_stop_reading));
            x.setOnClickListener(v -> silence());
            row.addView(x, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
            f.addView(row);
        }
        label(playPill, voice == READS ? Icons.Kind.PAUSE : Icons.Kind.PLAY, getString(voice == READS ? R.string.story_pause : R.string.reader_go_on), ui.onAccent);
    }

    private static void label(LinearLayout pill, Icons.Kind icon, String text, int color) {
        ((android.widget.ImageView) pill.getChildAt(0)).setImageDrawable(Icons.of(icon, color));
        ((TextView) pill.getChildAt(1)).setText(text);
        pill.setContentDescription(text);
    }

    private void addBar(LinearLayout bar, int n, int of, int color) {
        if (n <= 0) return;
        View v = new View(this);
        v.setBackground(ui.round(color, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (float) n / of);
        if (bar.getChildCount() > 0) lp.leftMargin = ui.dp(2);       // apart, also for who does not see the colours
        bar.addView(v, lp);
    }

    /** A legend entry: a dot in the bar's colour, then the label marked as the words in the text are. */
    private TextView chip(int label, Reading.Status st, int dot) {
        TextView t = ui.text(13, ui.text, Ui.REGULAR);
        t.setText(getString(label), TextView.BufferType.SPANNABLE);
        if (st != Reading.Status.KNOWN) new TextMarks(t, ui).word(0, t.length(), st == Reading.Status.LEARNING);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        d.setColor(dot);
        d.setSize(ui.dp(8), ui.dp(8));
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
        t.setCompoundDrawablePadding(ui.dp(5));
        t.setPadding(ui.dp(2), ui.dp(3), ui.dp(8), ui.dp(3));
        return t;
    }

    private List<String> newOnPage(String text) {
        return wordsOf(text, Reading.Status.NEW);
    }

    private List<String> wordsOf(String text, Reading.Status st) {
        Set<String> out = new java.util.LinkedHashSet<>();
        words.each(text, (w, a, b) -> {
            if (status.get(w) == st) out.add(w);
        });
        return new ArrayList<>(out);
    }

    /** The counts again from the words' states (after a word was saved or marked). */
    private void recount() {
        stats = words.stats(pages, w -> {
            Reading.Status s = status.get(w);
            return s == null ? Reading.Status.NEW : s;
        });
    }

    private void tapped(String word, String text, int pos) {
        if (item == null) return;
        Lang lang = item.lang;
        WordSheet.Extra x = new WordSheet.Extra();
        x.sentence = Reading.sentenceAt(text, pos, lang);
        x.text = text;
        x.at = pos;
        if (Speech.canSpeak(lang)) x.playFrom = () -> play(Reading.sentenceIndex(Reading.sentenceRanges(text, 1500, lang), pos));
        x.askRecall = true;
        String sentence = x.sentence;
        Library.Item opened = item;
        x.onLookup = (w, m) -> {
            if (item == opened && !looked.containsKey(w)) {
                looked.put(w, new WordSheet.Recall(w, m, sentence, ""));
                updateCheck();
            }
        };
        // answered in the sheet: its row in "Check my words" shows that answer (no second "Again" there)
        x.onRecalled = (w, knew) -> {
            WordSheet.Recall r = item == opened ? looked.get(w) : null;
            if (r != null && (r.state == WordSheet.Recall.HIDDEN || r.state == WordSheet.Recall.SHOWN))
                r.state = knew ? WordSheet.Recall.KNEW : WordSheet.Recall.NOT_YET;
        };
        // as it is judged: written with its own apostrophe (don’t), or the whole verb of "kommt … an"
        String key = words.at(text, pos);
        Reading.Status st = status.get(key);
        String judged = st == null || st == Reading.Status.NAME ? word : key;
        // "Not known yet" of a word marked known, or only taken for known because of the learner's level (one learned in
        // Review stays known: its reviews say so)
        Lookup dict = WordSheet.find(judged, lang, 0);
        String base = dict == null ? judged : dict.query.replaceFirst("^(der|die|das|to|sich) ", "");
        ReaderWords.Basis by = st != Reading.Status.KNOWN ? null : words.basis(judged, savedWords(lang), w -> lib.isKnown(lang, w),
                w -> lib.isNotKnown(lang, w), store.myLevel(lang));
        x.known = by == ReaderWords.Basis.REVIEWED || by == ReaderWords.Basis.NOTHING ? null : (Boolean) (st == Reading.Status.KNOWN);
        Library.Item it = item;
        x.setKnown = k -> {
            if (k) {
                lib.setKnown(lang, judged, true);
                lib.setNotKnown(lang, base, false);
            } else {
                // (with its dictionary form: said of ging, it holds for geht too)
                lib.setNotKnown(lang, judged, true);
                lib.setNotKnown(lang, base, true);
            }
        };
        x.onChange = () -> refresh(it, judged);
        WordSheet.show(this, ui, word, lang, folder(), x);
    }

    /** The folder of the words saved here: "Reader"; "Read" for a learner who has that one (its name until 2.09). */
    private String folder() {
        return nb.folders().contains("Read") ? "Read" : getString(R.string.reader);
    }

    /** A word saved, marked or reviewed in the text {@code it}: its state again (all its forms on the page), drawn. */
    private void refresh(Library.Item it, String word) {
        if (item != it || item == null || pages.isEmpty()) return;
        Lang lang = item.lang;
        Map<String, Double> saved = savedWords(lang);
        java.util.function.Predicate<String> known = w -> lib.isKnown(lang, w), not = w -> lib.isNotKnown(lang, w);
        String my = store.myLevel(lang);
        // the word as written anywhere in the text, and the words of this page (geht, ging for gehen)
        Set<String> here = new HashSet<>();
        words.each(pages.get(at), (w, a, b) -> here.add(w));
        for (String w : new ArrayList<>(status.keySet()))
            if (here.contains(w) || Reading.key(w).equals(Reading.key(word))) status.put(w, words.judge(w, saved, known, not, my));
        redraw();
    }
}
