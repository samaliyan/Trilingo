package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.text.Spannable;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Read any text — pasted, from a web link, an EPUB book, a PDF (read on the phone with text recognition) or a
 * text file — with every word coloured by how well it is known (as in LingQ): blue new, yellow being learned,
 * plain known. A tap shows a word's meaning; Save keeps it with its sentence (for review "In a sentence"),
 * "I know this word" makes it plain everywhere. Above the text: how much of it the reader knows, which says
 * whether it suits them (about 95% is comfortable reading).
 */
public final class ReaderActivity extends Activity {
    private static final int PICK_FILE = 41;
    /** The largest file opened (a book of a few MB; a PDF is read page by page). */
    private static final int MAX_FILE = 40 << 20;
    /** A text or web page file: more than the reader keeps ({@link Reading#MAX_CHARS}) is not read. */
    private static final int MAX_TEXT = 2 << 20, MAX_HTML = 8 << 20;
    /** Pages of a PDF read at most (text recognition takes about a second a page). */
    private static final int MAX_PDF_PAGES = 60;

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
    private Reading.Stats stats;
    /** Bumped when another text opens: late work for the old one is dropped. */
    private volatile int gen;
    /** The dictionary is loaded (languages can be told); a file picked before that waits in {@link #pendingPick}. */
    private boolean ready;
    private Uri pendingPick;
    /** The page is being read aloud (its Listen button is then a Stop button); a newer reading has a new number. */
    private boolean listening;
    private int listenRun;
    private LinearLayout listenPill;
    /** The page's text view, and the sentence being read aloud in it (start, end), or null. */
    private TextView pageView;
    private int[] reading;
    private BackgroundColorSpan readMark;
    /** Holds "Check my words" at the end of the page. */
    private LinearLayout checkHolder;
    /** The words looked up in the open text (for "Check my words"), with their sentences; cleared for another text. */
    private final java.util.LinkedHashMap<String, WordSheet.Recall> looked = new java.util.LinkedHashMap<>();

    private static Library shared;

    static synchronized Library library(android.content.Context c) {
        if (shared == null) shared = new Library(new File(c.getApplicationContext().getFilesDir(), "reader"));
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
        if (isFinishing()) full = null;
        if (fullDialog != null) fullDialog.dismiss();       // turned: the new screen asks again
        super.onDestroy();
    }

    @Override protected void onPause() {
        super.onPause();
        keepPlace();
        Speech.stop();
    }

    @Override public void onBackPressed() {
        // a page, file or PDF being fetched: Back cancels it and shows the list, the Reader stays open
        if (item == null && page.content.findViewWithTag("busy") != null) {
            home();
            return;
        }
        if (item != null) {
            keepPlace();
            Speech.stop();                            // the page read aloud stops with it
            item = null;
            home();
            return;
        }
        super.onBackPressed();
    }

    private void keepPlace() {
        if (item != null && !pages.isEmpty())
            lib.update(item, at, pages.size(), stats == null ? item.percent : stats.percent(), System.currentTimeMillis());
    }

    // ------------------------------------------------------------------ the list of texts

    private void home() {
        gen++;
        item = null;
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
        c.addView(h, Page.full(ui.dp(4), ui.dp(8)));
        for (Library.Item i : items) c.addView(row(i), Page.full(0, ui.dp(8)));
    }

    private View row(Library.Item i) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(ui.ripple(ui.round(ui.surface, 16), 16));
        b.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        TextView t = ui.text(16, ui.text, Ui.MEDIUM);
        t.setText(i.title);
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
                .setPositiveButton(R.string.reader_read, (d, w) -> take("", "", e.getText().toString()))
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
                .setPositiveButton(R.string.reader_read, (d, w) -> fetch(e.getText().toString().trim()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Shared from another app: a link is fetched, text is read as it is. */
    private void shared(Intent in) {
        CharSequence shared = in.getCharSequenceExtra(Intent.EXTRA_TEXT);    // styled text from some apps
        String t = shared == null ? null : shared.toString();
        String subject = in.getStringExtra(Intent.EXTRA_SUBJECT);
        if (t == null || t.trim().isEmpty()) {
            home();
            return;
        }
        String s = t.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://\\S+").matcher(s);
        // a link alone (or a title and a link, as browsers share): the page
        if (m.find() && s.length() - m.group().length() < 160) {
            home();
            fetch(m.group());
            return;
        }
        home();
        take(subject == null ? "" : subject, "", s);
    }

    private void busy(int msg) {
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView t = ui.text(16, ui.sub, Ui.REGULAR);
        t.setText(msg);
        t.setTag("busy");
        t.setGravity(Gravity.CENTER);
        c.addView(t, Page.full(ui.dp(48), 0));
    }

    private void fetch(String url) {
        if (!url.matches("(?i)https?://\\S+")) url = "https://" + url.replaceFirst("^/+", "");
        // the app makes no unencrypted connection: an http link is tried as https
        if (url.regionMatches(true, 0, "http://", 0, 7)) url = "https://" + url.substring(7);
        if (!url.matches("(?i)https?://[^\\s/]+\\.[^\\s]+")) {
            Toast.makeText(this, R.string.reader_bad_link, Toast.LENGTH_SHORT).show();
            return;
        }
        String host = Uri.parse(url).getHost();
        if (host == null || localHost(host)) {
            Toast.makeText(this, R.string.reader_bad_link, Toast.LENGTH_SHORT).show();
            return;
        }
        final String u = url;
        final int g = ++gen;
        busy(R.string.reader_loading_page);
        Net.run(() -> {
            // the server's header may be the only place that names the page's charset (an older page in windows-1252)
            Net.Body b = Net.page(u, 6 << 20, ReaderActivity::publicHost);
            return Reading.fromHtml(Reading.decode(b.bytes, b.type));
        }, (r, err) -> {
            if (g != gen || isDestroyed()) return;
            if (r == null || r[1].trim().isEmpty()) {
                home();
                Toast.makeText(this, err != null ? R.string.reader_page_failed : R.string.reader_no_text, Toast.LENGTH_LONG).show();
                return;
            }
            take(r[0], u, r[1]);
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

    /** A file picked: read (in the background) and kept. */
    private void readFile(Uri uri) {
        String name = displayName(uri);
        String type = getContentResolver().getType(uri);
        String low = name.toLowerCase(java.util.Locale.ROOT);
        boolean pdf = "application/pdf".equals(type) || low.endsWith(".pdf");
        boolean epub = "application/epub+zip".equals(type) || low.endsWith(".epub");
        boolean html = "text/html".equals(type) || low.endsWith(".html") || low.endsWith(".htm");
        final int g = ++gen;
        busy(pdf ? R.string.reader_reading_pdf : R.string.reader_loading_file);
        final String title = name.replaceFirst("\\.[A-Za-z0-9]{1,5}$", "");
        Net.run(() -> {
            if (pdf) return new String[]{title, pdfText(uri, g)};
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("cannot open");
                if (epub) return Reading.fromEpub(in);
                // a longer file is cut (its last letter may be cut in two: dropped)
                byte[] b = Reading.readUpTo(in, html ? MAX_HTML : MAX_TEXT);
                String text = Reading.decode(b);
                if (b.length == (html ? MAX_HTML : MAX_TEXT)) {
                    int e = text.length();
                    while (e > 0 && text.charAt(e - 1) == '\uFFFD') e--;
                    text = text.substring(0, e);
                }
                if (html) return Reading.fromHtml(text);
                return new String[]{title, text};
            }
        }, (r, err) -> {
            if (g != gen || isDestroyed()) return;
            if (r == null || r[1] == null || r[1].trim().isEmpty()) {
                home();
                Toast.makeText(this, pdf ? R.string.reader_pdf_failed : R.string.reader_file_failed, Toast.LENGTH_LONG).show();
                return;
            }
            take(r[0].isEmpty() ? title : r[0], name, r[1]);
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

    /**
     * A PDF's text: each page drawn as a picture and read with text recognition (on the phone; works for scanned
     * pages too). Blocks become paragraphs; a word cut at a line's end (Ver-/kehr) is joined again.
     */
    private String pdfText(Uri uri, int g) throws IOException {
        MlKitStart.ensure(this);
        com.google.mlkit.vision.text.TextRecognizer rec = com.google.mlkit.vision.text.TextRecognition.getClient(
                com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS);
        StringBuilder out = new StringBuilder();
        try (ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(uri, "r");
             android.graphics.pdf.PdfRenderer r = new android.graphics.pdf.PdfRenderer(fd)) {
            int n = Math.min(r.getPageCount(), MAX_PDF_PAGES);
            for (int p = 0; p < n && g == gen; p++) {
                final int shown = p + 1, of = n;
                runOnUiThread(() -> {
                    View t = page.content.findViewWithTag("busy");
                    if (t instanceof TextView && g == gen) ((TextView) t).setText(getString(R.string.reader_reading_pdf_page, shown, of));
                });
                Bitmap bmp;
                try (android.graphics.pdf.PdfRenderer.Page pg = r.openPage(p)) {
                    int w = 1600, h = Math.max(1, Math.round(w * (float) pg.getHeight() / Math.max(1, pg.getWidth())));
                    if (h > 4000) {
                        h = 4000;
                        w = Math.max(1, Math.round(h * (float) pg.getWidth() / Math.max(1, pg.getHeight())));
                    }
                    bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    bmp.eraseColor(Color.WHITE);
                    pg.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                }
                com.google.mlkit.vision.text.Text text;
                try {
                    text = com.google.android.gms.tasks.Tasks.await(rec.process(com.google.mlkit.vision.common.InputImage.fromBitmap(bmp, 0)), 30, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IOException("text recognition failed", e);
                } finally {
                    bmp.recycle();
                }
                if (text == null) continue;
                for (com.google.mlkit.vision.text.Text.TextBlock block : text.getTextBlocks()) {
                    List<String> lines = new ArrayList<>();
                    for (com.google.mlkit.vision.text.Text.Line ln : block.getLines()) lines.add(ln.getText());
                    String para = Reading.joinLines(lines);
                    if (Reading.count(para) < 3) continue;          // page numbers, headers
                    if (out.length() > 0) out.append("\n\n");
                    out.append(para);
                }
                if (out.length() > Reading.MAX_CHARS) break;
            }
        } catch (SecurityException | IllegalStateException e) {
            throw new IOException(e);
        } finally {
            rec.close();
        }
        return out.toString();
    }

    /** A text to read: its language found, kept in the library, opened. */
    private void take(String title, String source, String text) {
        String t = text == null ? "" : text.replace("\r\n", "\n").trim();
        if (t.length() > Reading.MAX_CHARS) t = t.substring(0, Reading.MAX_CHARS);
        if (Reading.count(t) < 5) {
            home();
            Toast.makeText(this, R.string.reader_too_short, Toast.LENGTH_SHORT).show();
            return;
        }
        Words de = Lexicon.words(Lang.DE), en = Lexicon.words(Lang.EN);
        Lang lang = Reading.language(t, w -> de != null && de.known(w), w -> en != null && en.known(w));
        if (lang == null || lang == Lang.FA) {
            home();
            Toast.makeText(this, R.string.reader_language, Toast.LENGTH_LONG).show();
            return;
        }
        final String whole = t;
        final int g = ++gen;
        busy(R.string.loading);
        Net.run(() -> lib.wouldGo(title, source, lang, whole), (gone, err) -> {
            if (g != gen || isDestroyed()) return;
            if (gone == null) {
                keep(title, source, lang, whole);
                return;
            }
            home();
            full = new Full(title, source, lang, whole, gone);
            askFull();
        });
    }

    /** A text that waits for the answer to "The reader is full". */
    private static final class Full {
        final String title, source, body;
        final Lang lang;
        final Library.Item gone;

        Full(String title, String source, Lang lang, String body, Library.Item gone) {
            this.title = title;
            this.source = source;
            this.lang = lang;
            this.body = body;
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
                    keep(f.title, f.source, f.lang, f.body);
                })
                .setNeutralButton(R.string.backup_now, (d, w) -> {
                    answeredFull();
                    startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_BACKUP, true));
                })
                .setNegativeButton(android.R.string.cancel, (d, w) -> answeredFull())
                .setOnCancelListener(d -> answeredFull())
                .show();
    }

    private void answeredFull() {
        full = null;
        fullDialog = null;
    }

    /** Keeps a text in the library and opens it. */
    private void keep(String title, String source, Lang lang, String body) {
        final int g = ++gen;
        busy(R.string.loading);
        Net.run(() -> lib.add(title, source, lang, body, System.currentTimeMillis()), (i, err) -> {
            if (g != gen || isDestroyed()) return;
            if (i == null) {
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
        item = i;
        // the old text's pages are not this one's (its place is not kept for this one while it loads)
        pages = new ArrayList<>();
        at = Math.max(0, startAt);
        stats = null;
        final int g = ++gen;
        busy(R.string.loading);
        page.title.setText(i.title);
        // the saved words, read here (the notebook belongs to the main thread)
        Map<String, Double> saved = savedWords(i.lang);
        java.util.function.Predicate<String> known = w -> lib.isKnown(i.lang, w);
        String my = store.myLevel(i.lang);
        Net.run(() -> {
            String text = lib.text(i);
            if (text == null) throw new java.io.IOException("cannot read");    // not removed: it may read next time
            List<String> ps = Reading.pages(text);
            Map<String, Reading.Status> st = new HashMap<>();
            Reading.Stats s = Reading.stats(text, w -> {
                Reading.Status x = judge(w, i.lang, saved, known, my);
                st.put(w, x);
                return x;
            });
            return new Object[]{ps, st, s};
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
            at = Math.max(0, Math.min(startAt, pages.size() - 1));
            show();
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

    /**
     * How well a word is known: marked known; saved (learned after three weeks of good reviews, else being
     * learned), also under its dictionary form (gingen → gehen); a word of a level below the reader's (A1 for
     * a B1 reader); a name (capital letter, no dictionary has it) is not counted. Else new.
     */
    private static Reading.Status judge(String w, Lang lang, Map<String, Double> saved, java.util.function.Predicate<String> known, String my) {
        if (w.length() < 2) return Reading.Status.KNOWN;
        String k = Reading.key(w);
        if (known.test(k)) return Reading.Status.KNOWN;
        Lookup l = WordSheet.find(w, lang, 0);
        String base = l == null ? null : Reading.key(l.query.replaceFirst("^(der|die|das|to) ", ""));
        Double iv = saved.get(k);
        if (iv == null && base != null) iv = saved.get(base);
        if (iv != null) return iv >= 21 ? Reading.Status.KNOWN : Reading.Status.LEARNING;
        if (base != null && known.test(base)) return Reading.Status.KNOWN;
        String level = Lexicon.level(l == null ? w : l.query, lang);
        if (level != null && my != null && level.compareTo(my) < 0) return Reading.Status.KNOWN;
        if (l == null && Character.isUpperCase(w.charAt(0)) && !Lexicon.resolver().isWord(lang, w)
                && (lang != Lang.DE || Lexicon.resolver().lastPart(w) == null)) return Reading.Status.NAME;
        return Reading.Status.NEW;
    }

    private int learningColor() {
        return ui.dark ? 0xFF4A3B12 : 0xFFFCEFC0;
    }

    private void show() {
        if (item == null || pages.isEmpty()) return;
        LinearLayout c = page.content;
        c.removeAllViews();
        page.title.setText(item.title);
        c.addView(statsCard(), Page.full(ui.dp(4), ui.dp(12)));

        String text = pages.get(at);
        TextView t = ui.text(store.textScale() >= 2 ? 19 : 18, ui.text, Ui.REGULAR);
        t.setLineSpacing(ui.dp(4), 1.25f);
        t.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        WordSheet.words(this, ui, t, text, item.lang, (w, pos) -> tapped(w, text, pos));
        colour(t, text);
        pageView = t;
        if (listening && reading != null) markReading(reading);
        c.addView(t, Page.full());

        // the page's end: all new words known, and the next page
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int fresh = newOnPage(text).size();
        if (fresh > 0) {
            TextView all = ui.pill(getString(R.string.reader_all_known, fresh), false);
            all.setAllCaps(false);
            all.setOnClickListener(v -> {
                lib.addKnown(item.lang, newOnPage(text));
                java.util.Set<String> now = new java.util.HashSet<>();
                for (String w : newOnPage(text)) now.add(Reading.key(w));
                // the same word written otherwise on another page ("Haus", "haus") is known too
                for (java.util.Map.Entry<String, Reading.Status> s : status.entrySet())
                    if (s.getValue() == Reading.Status.NEW && now.contains(Reading.key(s.getKey()))) s.setValue(Reading.Status.KNOWN);
                for (String w : newOnPage(text)) status.put(w, Reading.Status.KNOWN);
                recount();
                Feel.tick(v);
                show();
            });
            c.addView(all, Page.full(ui.dp(20), 0));
        }
        if (at > 0) {
            TextView prev = ui.pill(getString(R.string.reader_previous), false);
            prev.setOnClickListener(v -> turn(-1));
            row.addView(prev, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        }
        if (at < pages.size() - 1) {
            TextView next = ui.pill(getString(R.string.reader_next), true);
            next.setOnClickListener(v -> turn(1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(48), 1);
            if (at > 0) lp.leftMargin = ui.dp(10);
            row.addView(next, lp);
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
        s.body.addView(WordSheet.recallCheck(this, ui, item.lang, new ArrayList<>(looked.values()), getString(R.string.reader),
                w -> {
                    if (!isFinishing() && !isDestroyed()) refresh(it, w);
                }), Page.full());
        s.show();
    }

    private void turn(int by) {
        at = Math.max(0, Math.min(pages.size() - 1, at + by));
        keepPlace();
        Speech.stop();
        show();
        page.scroll.post(() -> page.scroll.scrollTo(0, 0));
    }

    /** "You know 86% of the words · 23 new words · 5 being learned", a bar, and what the colours mean. */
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
        b.addView(s, Page.full(ui.dp(2), ui.dp(8)));
        // the bar: known, learning, new
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(ui.round(ui.line, 4));
        int counted = Math.max(1, stats.words - stats.names);
        int learningBar = ui.dark ? 0xFFE3B341 : 0xFFF2C94C;
        addBar(bar, stats.known, counted, ui.good);
        addBar(bar, stats.learning, counted, learningBar);
        addBar(bar, stats.fresh, counted, ui.accent);
        b.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(6)));
        // the legend in the bar's order: each with the bar's colour, and shown as the words look in the text
        LinearLayout legend = new LinearLayout(this);
        legend.setGravity(Gravity.CENTER_VERTICAL);
        PracticeActivity.Flow keys = new PracticeActivity.Flow(this, ui.dp(6));   // wraps on a narrow screen
        keys.addView(chip(getString(R.string.reader_legend_known), 0, ui.good));
        keys.addView(chip(getString(R.string.reader_legend_learning), learningColor(), learningBar));
        keys.addView(chip(getString(R.string.reader_legend_new), ui.accentSoft, ui.accent));
        legend.addView(keys, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams lp = Page.full(ui.dp(10), 0);
        b.addView(legend, lp);
        // the whole page read aloud
        LinearLayout listen = ui.actionPill(listening ? Icons.Kind.PAUSE : Icons.Kind.SPEAK, getString(listening ? R.string.stop : R.string.listen));
        listenPill = listen;
        listen.setOnClickListener(v -> listen());
        if (Speech.canSpeak(item.lang)) {
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.leftMargin = ui.dp(6);
            legend.addView(listen, sp);
        }
        return b;
    }

    /**
     * Reads the page aloud, or stops it when it is being read. The page goes in pieces: the engine takes
     * about 4000 characters at a time and a longer page was cut off.
     */
    private void listen() {
        if (listening) {
            Speech.stop();                            // onDone below turns the button back
            return;
        }
        if (item == null || pages.isEmpty()) return;
        final int run = ++listenRun;
        listening = true;
        setListen();
        // sentence by sentence, the one said marked on the page
        String text = pages.get(at);
        List<int[]> ranges = Reading.sentenceRanges(text, 1500, item.lang);
        List<String> lines = new ArrayList<>();
        for (int[] r : ranges) lines.add(text.substring(r[0], r[1]));
        int onPage = at;
        Speech.speakAll(this, lines, item.lang, 1f, new Speech.Progress() {
            @Override public void onLine(int index) {
                if (run != listenRun || onPage != at || index < 0 || index >= ranges.size()) return;
                reading = ranges.get(index);
                if (!isFinishing() && !isDestroyed()) markReading(reading);
            }

            @Override public void onDone(boolean finished) {
                if (run != listenRun) return;
                listening = false;
                reading = null;
                if (!isFinishing() && !isDestroyed()) {
                    markReading(null);
                    setListen();
                }
            }
        });
    }

    /** Marks the sentence being read aloud on the page ({@code r} start and end; null: none), keeping it in view. */
    private void markReading(int[] r) {
        TextView t = pageView;
        if (t == null || !(t.getText() instanceof Spannable)) return;
        Spannable sp = (Spannable) t.getText();
        if (readMark != null) sp.removeSpan(readMark);
        if (r == null || r[1] > sp.length()) return;
        if (readMark == null) readMark = new BackgroundColorSpan(ui.highlight);
        sp.setSpan(readMark, r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.post(() -> {
            android.text.Layout l = t.getLayout();
            if (l == null || r[1] > t.getText().length()) return;
            int top = t.getTop() + l.getLineTop(l.getLineForOffset(r[0]));
            int bottom = t.getTop() + l.getLineBottom(l.getLineForOffset(r[1]));
            int y = page.scroll.getScrollY(), h = page.scroll.getHeight();
            if (top < y + ui.dp(24) || bottom > y + h - ui.dp(96)) page.scroll.smoothScrollTo(0, Math.max(0, top - h / 3));
        });
    }

    /** The Listen button shows Stop while the page is read. */
    private void setListen() {
        LinearLayout b = listenPill;
        if (b == null || b.getChildCount() < 2) return;
        ((android.widget.ImageView) b.getChildAt(0)).setImageDrawable(Icons.of(listening ? Icons.Kind.PAUSE : Icons.Kind.SPEAK, ui.accent));
        String label = getString(listening ? R.string.stop : R.string.listen);
        ((TextView) b.getChildAt(1)).setText(label);
        b.setContentDescription(label);
    }

    private void addBar(LinearLayout bar, int n, int of, int color) {
        if (n <= 0) return;
        View v = new View(this);
        v.setBackground(ui.round(color, 4));
        bar.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, (float) n / of));
    }

    /** A legend entry: a dot in the bar's colour, then the label on the colour the words have in the text (0: none). */
    private TextView chip(String label, int color, int dot) {
        TextView t = ui.text(13, ui.text, Ui.REGULAR);
        t.setText(label);
        if (color != 0) t.setBackground(ui.round(color, 6));
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        d.setColor(dot);
        d.setSize(ui.dp(8), ui.dp(8));
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
        t.setCompoundDrawablePadding(ui.dp(5));
        t.setPadding(color != 0 ? ui.dp(8) : ui.dp(2), ui.dp(3), ui.dp(8), ui.dp(3));
        return t;
    }

    /** New words get a blue background, words being learned a yellow one. */
    private void colour(TextView t, String text) {
        CharSequence cs = t.getText();
        if (!(cs instanceof Spannable)) return;
        Spannable sp = (Spannable) cs;
        for (BackgroundColorSpan old : sp.getSpans(0, sp.length(), BackgroundColorSpan.class)) sp.removeSpan(old);
        java.util.regex.Matcher m = Reading.WORD.matcher(text);
        while (m.find()) {
            Reading.Status st = status.get(m.group());
            if (st == Reading.Status.NEW) sp.setSpan(new BackgroundColorSpan(ui.accentSoft), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if (st == Reading.Status.LEARNING) sp.setSpan(new BackgroundColorSpan(learningColor()), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private List<String> newOnPage(String text) {
        List<String> out = new ArrayList<>();
        java.util.regex.Matcher m = Reading.WORD.matcher(text);
        while (m.find()) if (status.get(m.group()) == Reading.Status.NEW && !out.contains(m.group())) out.add(m.group());
        return out;
    }

    /** The counts again from the words' states (after a word was saved or marked). */
    private void recount() {
        StringBuilder all = new StringBuilder();
        for (String p : pages) all.append(p).append("\n\n");
        stats = Reading.stats(all.toString(), w -> {
            Reading.Status s = status.get(w);
            return s == null ? Reading.Status.NEW : s;
        });
    }

    private void tapped(String word, String text, int pos) {
        if (item == null) return;
        Lang lang = item.lang;
        WordSheet.Extra x = new WordSheet.Extra();
        x.sentence = Reading.sentenceAt(text, pos, lang);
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
        Reading.Status st = status.get(word);
        // "Not known yet" only undoes the learner's own mark (a word known by its level or reviews stays known)
        Lookup dict = WordSheet.find(word, lang, 0);
        boolean marked = lib.isKnown(lang, word) || dict != null && lib.isKnown(lang, dict.query.replaceFirst("^(der|die|das|to) ", ""));
        x.known = st == Reading.Status.KNOWN && !marked ? null : (Boolean) (st == Reading.Status.KNOWN);
        Library.Item it = item;
        x.setKnown = k -> {
            lib.setKnown(lang, word, k);
            Lookup l = WordSheet.find(word, lang, 0);
            if (l != null && !k) lib.setKnown(lang, l.query.replaceFirst("^(der|die|das|to) ", ""), false);
        };
        x.onChange = () -> refresh(it, word);
        WordSheet.show(this, ui, word, lang, getString(R.string.reader), x);
    }

    /** A word saved, marked or reviewed in the text {@code it}: its state again (all its forms on the page), drawn. */
    private void refresh(Library.Item it, String word) {
        if (item != it || item == null || pages.isEmpty()) return;
        Lang lang = item.lang;
        Map<String, Double> saved = savedWords(lang);
        java.util.function.Predicate<String> known = w -> lib.isKnown(lang, w);
        String my = store.myLevel(lang);
        Lookup l = WordSheet.find(word, lang, 0);
        String base = l == null ? null : Reading.key(l.query);
        // the word as written anywhere in the text, and its other forms on this page (geht, ging for gehen)
        Set<String> here = new HashSet<>();
        java.util.regex.Matcher m = Reading.WORD.matcher(pages.get(at));
        while (m.find()) here.add(m.group());
        for (String w : new ArrayList<>(status.keySet())) {
            boolean same = Reading.key(w).equals(Reading.key(word));
            if (!same && (base == null || !here.contains(w))) continue;
            if (!same) {
                Lookup lw = WordSheet.find(w, lang, 0);
                if (lw == null || !Reading.key(lw.query).equals(base)) continue;
            }
            status.put(w, judge(w, lang, saved, known, my));
        }
        recount();
        int y = page.scroll.getScrollY();
        show();
        page.scroll.post(() -> page.scroll.scrollTo(0, y));
    }
}
