package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Scan text: take a photo (or choose a picture, or share a screenshot) of a sign, a page or a menu. The text
 * is read on the phone, without internet ({@link ScanReader}). Then:
 * <ul>
 * <li>tap a word: its translation, read it aloud, save it;</li>
 * <li>hold a finger on a line and draw over others: these lines translated, copied or read aloud;</li>
 * <li>the whole text below the photo, to correct a misread word, translate, copy, read aloud, or find the
 * new words in it;</li>
 * <li>words above your level are marked in orange, saved words in green; turn a sideways photo.</li>
 * </ul>
 * What was tapped is answered in a panel fixed under the photo, which scrolls so that the word stays in view above it.
 */
public final class ScanActivity extends Activity implements ScanReader.Listener, ScanTranslation.Host {
    private static final int CAMERA = 71, PICK = 72;
    /** Opens the camera at once (from the widget). */
    static final String EXTRA_CAMERA = "camera";

    private Ui ui;
    private Page page;
    private Engine engine;
    private Store store;
    private Notebook nb;
    /** The picture shown or being read; null on the start page. */
    private ScanReader.Picture picture;
    private ScanPhoto photo;
    private TextView hint, legend, status;
    /** Under the scrolling page: what is being read of the picture, or the answer to a tap. */
    private LinearLayout panel, reading;
    private EditText textBox;
    /** The learner's corrections of the text, kept over a change of dark mode or text size and when Android closed the app. */
    private String typed;
    /** The text as it was read: what is in the box is a correction when it is another one. */
    private String asRead;
    /** Counts what was tapped: an older answer is not shown over a newer one. */
    private int generation;
    /** The translation in the panel (chosen lines). */
    private ScanTranslation linesTranslation;
    private Runnable translateLines;
    /** What must stay in view above the panel (its place in the photo); null once the learner scrolls. */
    private Supplier<Rect> inView;
    /** A finger is on the page (not on the panel): when the page moves, the learner moves it. */
    private boolean finger;
    /** The first row of the panel: what it is about, and its language. */
    private TextView panelTitle, panelLang;
    /** Reads a text aloud (a second tap on its speaker stops it). */
    private TextVoice voice;
    /** The picture shown (camera photo, chosen or shared picture): read again when the screen is made anew. */
    private Uri source;
    /** Quarter turns made with "Turn photo", kept with {@link #source}. */
    private int turns;
    /** Pictures shared together, read one after another, and the number of the one shown. */
    private ArrayList<Uri> several = new ArrayList<>();
    private int nth;
    /** When the camera was opened: a photo older than that is not the one just taken. */
    private long cameraAt;
    /** When the photo shown was written: another scan screen takes its photo into the same file. */
    private long photoAt;
    /** The screen came back after Android closed the app: a picture that cannot be read any more is no failure then. */
    private boolean quiet;
    private UndoBar undoBar;
    /** Draws the star of the word panel on screen. */
    private Runnable showStar;
    /**
     * When any scan screen last opened the camera: a screen that is closed deletes the photo only when no
     * other one has opened the camera since (its new photo is on the way into the same file).
     */
    private static volatile long latestCameraAt;
    /** Scan screens there are (also under other screens): their photo is still needed. */
    private static volatile int open;

    static boolean isOpen() {
        return open > 0;
    }

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        open++;
        Links.safe(this);
        ui = Ui.of(this);
        voice = new TextVoice(this, ui);
        ui.applyWindow(this);
        store = new Store(this);
        nb = Store.notebook(this);
        engine = new Engine(Engine.NET);
        engine.fallback = OnDevice::translate;      // no service answers: translated on the phone, if its models are there
        page = new Page(this, ui, getString(R.string.scan_text));
        bottom();
        undoBar = new UndoBar(this, ui, page.root);         // (below the panel: it does not cover the answer)
        Lexicon.load(this, null);
        Content.load(this, null);            // "Explain this letter" for official mail
        Speech.warmUp(this);
        ArrayList<Uri> shared = sharedImages(getIntent(), getPackageName());
        Uri before = null;
        if (saved != null) {
            // made anew (dark mode switched, or the app was closed by Android meanwhile): the same picture
            Object o = saved.getParcelable("source");
            if (o instanceof Uri) before = (Uri) o;
            turns = saved.getInt("turns");
            cameraAt = saved.getLong("cameraAt");
            photoAt = saved.getLong("photoAt");
            typed = saved.getString("typed");
            asRead = saved.getString("asRead");
            ArrayList<Uri> all = saved.getParcelableArrayList("several");
            if (all != null) several = all;
            nth = saved.getInt("nth");
        }
        // a shared picture is kept as the source, so it is read again too (but not after it was replaced)
        // a picture may not be readable any more after Android closed the app (the permission for a shared one ended with
        // the process, a photo was deleted): then the start page with the text that was read, and why
        Object kept = getLastNonConfigurationInstance();
        if (kept instanceof ScanReader.Picture && before != null) {
            // dark mode or the text size was changed: what is read is still there
            source = before;
            picture = (ScanReader.Picture) kept;
            picture.listener = this;
            loading();
            onRead(picture);
        } else if (before != null) {
            quiet = true;
            read(before, turns);
        } else if (saved == null && !shared.isEmpty()) {
            several = shared;
            read(shared.get(0), 0);
        } else {
            // a photo left by a scan screen the app was closed on (by Android) is not needed any more
            if (saved == null && !getIntent().getBooleanExtra(EXTRA_CAMERA, false)) deletePhoto(cameraAt);
            String mine = typed, text = asRead;
            start();
            keepText(mine, text);
            // (not when opened again from the recent apps: the camera was opened the first time)
            if (saved == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
                    && getIntent().getBooleanExtra(EXTRA_CAMERA, false)) camera();
        }
    }

    /** The widget's camera button, this page still open: the camera, as the first time; not over a text corrected here. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Links.safe(intent).getBooleanExtra(EXTRA_CAMERA, false) && corrected() == null) camera();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (source != null) out.putParcelable("source", source);
        out.putInt("turns", turns);
        out.putLong("cameraAt", cameraAt);
        out.putLong("photoAt", photoAt);
        if (several.size() > 1) {
            out.putParcelableArrayList("several", several);
            out.putInt("nth", nth);
        }
        String t = corrected();
        if (t != null) out.putString("typed", Text.forReader(t));       // (at most what Android can keep)
        else if (asRead != null) out.putString("asRead", Text.forReader(asRead));       // (the picture may be gone then)
    }

    /** What the learner made of the text read, or null when it is as it was read. */
    private String corrected() {
        if (textBox == null) return typed;
        String t = textBox.getText().toString();
        return asRead != null && t.trim().equals(asRead.trim()) ? null : t;
    }

    /** Does what puts the text away; when the learner corrected something in it, only after asking. */
    private void leave(Runnable go) {
        String t = corrected();
        if (t == null || t.trim().isEmpty()) {
            go.run();
            return;
        }
        new AlertDialog.Builder(this, ui.dialogTheme()).setMessage(R.string.scan_leave_question)
                .setPositiveButton(R.string.scan_leave, (d, w) -> go.run())
                .setNegativeButton(R.string.scan_stay, null).show();
    }

    /** Back closes the answer first, as it closes the app's other sheets. */
    @Override public void onBackPressed() {
        if (panel.getVisibility() == View.VISIBLE) closePanel();
        else leave(() -> super.onBackPressed());
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            Rect r = new Rect();
            finger = page.scroll.getGlobalVisibleRect(r) && r.contains(Math.round(e.getX()), Math.round(e.getY()));
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) finger = false;
        return super.dispatchTouchEvent(e);
    }

    @Override public Object onRetainNonConfigurationInstance() {
        ScanReader.Picture p = picture;
        if (p != null) p.listener = null;
        picture = null;                         // not closed with this screen
        return p;
    }

    /** The pictures shared to "Scan text" (a screenshot, photos from the gallery); empty when there is none. */
    @SuppressWarnings("deprecation")
    private static ArrayList<Uri> sharedImages(Intent it, String pkg) {
        ArrayList<Uri> out = new ArrayList<>();
        if (it == null) return out;
        boolean one = Intent.ACTION_SEND.equals(it.getAction());
        try {
            if (Intent.ACTION_SEND_MULTIPLE.equals(it.getAction())) {
                ArrayList<?> all = it.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (all != null) for (Object o : all) if (o instanceof Uri && foreignContent((Uri) o, pkg)) out.add((Uri) o);
            } else if (one) {
                Object o = it.getParcelableExtra(Intent.EXTRA_STREAM);
                if (o instanceof Uri) {
                    if (foreignContent((Uri) o, pkg)) out.add((Uri) o);
                    return out;
                }
            }
        } catch (RuntimeException e) {
            // an object of a class this app does not have: no picture
        }
        if ((one || Intent.ACTION_VIEW.equals(it.getAction())) && foreignContent(it.getData(), pkg)) out.add(it.getData());
        return out;
    }

    /**
     * True for a content:// address of another app. This screen is open to every app (Share), so a file://
     * address or one of this app's own provider could make it open the app's private files: refused.
     */
    static boolean foreignContent(Uri u, String pkg) {
        if (u == null || !android.content.ContentResolver.SCHEME_CONTENT.equals(u.getScheme()) || u.getAuthority() == null) return false;
        // "0@authority" names the same provider (the part before @ is the user): compared without it
        String a = u.getAuthority();
        a = a.substring(a.lastIndexOf('@') + 1);
        return !a.equals(PhotoProvider.AUTHORITY) && !a.equals(pkg) && !a.startsWith(pkg + ".");
    }

    @Override protected void onResume() {
        super.onResume();
        // a word saved or removed meanwhile (on the main screen, opened from here): its colour on the photo
        if (photo != null) photo.changed();
        if (showStar != null) showStar.run();
    }

    @Override protected void onStop() {
        super.onStop();
        if (!isInMultiWindowMode() || isFinishing()) Speech.stop();
    }

    /**
     * Deletes the camera photo (a photo of a letter must not stay in the app's files), in the background.
     * Kept while the screen is open (Turn photo and a turned screen read it again).
     */
    private void deletePhoto(long mine) {
        android.content.Context app = getApplicationContext();
        Net.POOL.execute(() -> {
            java.io.File f = PhotoProvider.file(app);
            if (ScanText.scanPhotoMayGo(latestCameraAt, mine) && f.exists() && !f.delete()) {
                //noinspection ResultOfMethodCallIgnored
                f.setLastModified(0);       // not deleted: at least never taken for a new photo
            }
        });
    }

    @Override protected void onDestroy() {
        // left for good (not turned): the photo goes
        if (isFinishing()) deletePhoto(cameraAt);
        open--;
        close();
        engine.shutdown();
        super.onDestroy();
    }

    private void start() {
        source = null;          // no picture now: the start page is what comes back after a recreation
        turns = 0;
        typed = asRead = null;
        LinearLayout c = clear();
        close();
        pictures(c);            // (one of several could not be read: on to the next one)
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        t.setText(R.string.scan_intro);
        t.setLineSpacing(0, 1.3f);
        c.addView(t, Page.full(ui.dp(8), ui.dp(20)));
        LinearLayout row = new LinearLayout(this);
        LinearLayout cam = ui.actionTile(Icons.Kind.CAMERA, getString(R.string.take_photo));
        cam.setOnClickListener(v -> leave(this::camera));
        row.addView(cam, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout pick = ui.actionTile(Icons.Kind.FOLDER, getString(R.string.choose_picture));
        pick.setOnClickListener(v -> leave(this::pick));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.leftMargin = ui.dp(10);
        row.addView(pick, lp);
        c.addView(row, Page.full());
        TextView note = ui.text(13, ui.sub, Ui.REGULAR);
        note.setText(R.string.scan_languages_note);
        note.setLineSpacing(0, 1.25f);
        c.addView(note, Page.full(ui.dp(16), 0));
    }

    @SuppressWarnings("deprecation")
    private void camera() {
        // the last photo goes first: a camera app that answers "OK" without writing must not show it again
        java.io.File f = PhotoProvider.file(this);
        boolean gone = !f.exists() || f.delete();       // if not, its old date gives it away on return
        if (!gone) f.setLastModified(0);
        if (source != null && source.equals(Uri.fromFile(f))) source = null;   // that photo is gone now
        cameraAt = System.currentTimeMillis();
        latestCameraAt = cameraAt;
        Intent it = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
        it.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, PhotoProvider.URI);
        it.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        it.setClipData(ClipData.newRawUri("photo", PhotoProvider.URI));
        try {
            startActivityForResult(it, CAMERA);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.no_camera, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    private void pick() {
        Intent it = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(it, PICK);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.no_picker, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || (request != CAMERA && request != PICK)) return;
        if (request == CAMERA) {
            // the photo must have been written by this camera visit (the old one was deleted before it)
            java.io.File f = PhotoProvider.file(this);
            if (!f.isFile() || f.length() == 0 || f.lastModified() < cameraAt - 2000) {
                Toast.makeText(this, R.string.scan_failed, Toast.LENGTH_LONG).show();
                return;
            }
        }
        Uri uri = request == CAMERA ? Uri.fromFile(PhotoProvider.file(this)) : picked(data);
        if (uri != null && (request == CAMERA || foreignContent(uri, getPackageName()))) {
            typed = asRead = null;
            several = new ArrayList<>();
            photoAt = request == CAMERA ? PhotoProvider.file(this).lastModified() : 0;
            read(uri, 0);
        }
        // the gallery said "done" without a picture (or with one of this app's own files): said, not silence
        else Toast.makeText(this, R.string.scan_failed, Toast.LENGTH_LONG).show();
    }

    /** The picture a gallery chose: in the answer's data, or (some galleries) only in its clip. */
    private static Uri picked(Intent data) {
        if (data == null) return null;
        if (data.getData() != null) return data.getData();
        ClipData c = data.getClipData();
        return c != null && c.getItemCount() > 0 ? c.getItemAt(0).getUri() : null;
    }

    /** Reads the picture at {@code uri}, turned {@code quarterTurns} times to the right. */
    private void read(Uri uri, int quarterTurns) {
        loading();
        close();                                // (after its view is gone)
        source = uri;
        turns = quarterTurns;
        if (isGone(uri)) failed();
        else picture = ScanReader.read(this, uri, quarterTurns, this);
    }

    /** Whether it is the camera's photo, in this app's own file. */
    private boolean isPhoto(Uri uri) {
        return Uri.fromFile(PhotoProvider.file(this)).equals(uri);
    }

    /** The camera's photo was deleted, or is another one now: a second scan screen took its photo into the same file. */
    private boolean isGone(Uri uri) {
        return isPhoto(uri) && photoAt != 0 && PhotoProvider.file(this).lastModified() != photoAt;
    }

    /** Reads the picture again, turned to the right. What is there now comes back when it cannot be opened any more. */
    private void turn() {
        ScanReader.Picture old = picture;
        if (old == null) return;
        if (isGone(old.uri)) {
            Toast.makeText(this, R.string.scan_picture_gone, Toast.LENGTH_LONG).show();
            return;
        }
        String mine = corrected();
        picture = null;                         // not closed yet: only once the new one is read
        typed = asRead = null;                  // the text is read anew
        read(old.uri, (old.turns + 1) % 4);
        if (picture != null && old.done) {
            picture.before = old;
            picture.beforeText = mine;
        } else old.close();
    }

    /** When several pictures were shared: which one this is, and the way to the others. */
    private void pictures(LinearLayout c) {
        if (several.size() < 2) return;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = ui.text(14, ui.sub, Ui.MEDIUM);
        t.setText(getString(R.string.scan_picture_of, nth + 1, several.size()));
        t.setGravity(Gravity.CENTER);
        for (int by = -1; by <= 1; by += 2) {
            int to = nth + by;
            TextView b = ui.pill(getString(by < 0 ? R.string.reader_previous : R.string.next), false);
            b.setContentDescription(getString(by < 0 ? R.string.scan_picture_before_desc : R.string.scan_picture_next_desc));
            b.setEnabled(to >= 0 && to < several.size());
            b.setOnClickListener(v -> leave(() -> {
                nth = to;
                typed = asRead = null;
                read(several.get(to), 0);
            }));
            if (by > 0) row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(b);
        }
        c.addView(row, Page.full(ui.dp(4), ui.dp(4)));
    }

    /** Gives back the picture on the screen (its memory first of all). */
    private void close() {
        ScanReader.Picture p = picture;
        picture = null;
        if (p != null) p.close();
    }

    /** Empties the page: the column its next content goes into. */
    private LinearLayout clear() {
        closePanel();
        reading.setVisibility(View.GONE);
        Speech.stop();
        photo = null;
        textBox = null;
        showStar = null;
        page.content.removeAllViews();
        return page.content;
    }

    private void loading() {
        LinearLayout c = clear();
        pictures(c);
        ProgressBar p = new ProgressBar(this);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = ui.dp(48);
        c.addView(p, lp);
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(R.string.scan_reading);
        t.setGravity(Gravity.CENTER);
        c.addView(t, Page.full(ui.dp(12), 0));
    }

    @Override public void onFailed(ScanReader.Picture p) {
        if (p != picture || isDestroyed()) return;
        ScanReader.Picture old = p.before;
        if (old == null) {
            failed();
            return;
        }
        // it could not be opened again to be turned: it stays as it was
        String mine = p.beforeText;
        p.before = null;
        close();
        picture = old;
        old.listener = this;
        turns = old.turns;
        typed = mine;
        Toast.makeText(this, R.string.scan_picture_gone, Toast.LENGTH_LONG).show();
        loading();
        onRead(old);
    }

    /** The picture cannot be read (any more): the start page, with the text that was read of it. */
    private void failed() {
        String mine = typed, text = asRead;
        boolean words = mine != null && !mine.trim().isEmpty() || text != null && !text.trim().isEmpty();
        // (a screen that comes back after Android closed the app: the photo may have been deleted meanwhile)
        Toast.makeText(this, !quiet ? R.string.scan_failed : words ? R.string.scan_picture_gone : R.string.scan_photo_gone, Toast.LENGTH_LONG).show();
        quiet = false;
        start();
        keepText(mine, text);
    }

    /**
     * The picture is gone, its text is not: it stands under the start page's buttons. {@code mine}: what the learner made
     * of it, or null; {@code read}: as it was read, or null.
     */
    private void keepText(String mine, String read) {
        String t = mine != null ? mine : read;
        if (t == null || t.trim().isEmpty()) return;
        typed = mine;
        asRead = read;
        Net.run(() -> {
            Lexicon.await(20_000);
            return ScanLang.page(t, Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
        }, (l, err) -> {
            if (isDestroyed() || picture != null || textBox != null || typed == null && asRead == null) return;
            showText(t, l == null ? Lang.EN : l, l != null);
            asRead = read;                                  // (null: what was corrected is still to be asked for)
        });
    }

    @Override public void onRead(ScanReader.Picture p) {
        if (p != picture || isDestroyed() || p.w == 0) return;
        if (p.read > 0 || p.done) p.forget();                // (turned: the one before is not needed any more)
        if (photo == null) showPhoto(p);
        if (!p.done) {
            photo.more();
            status.setText(p.strips > 1 ? getString(R.string.scan_reading_part, Math.min(p.read + 1, p.strips), p.strips) : getString(R.string.scan_reading));
            return;
        }
        photo.changed();
        quiet = false;
        reading.setVisibility(View.GONE);
        String text = p.page.text();
        int words = p.page.words().size();
        if (words == 0) hint.setText(getString(R.string.scan_no_text) + " " + getString(R.string.scan_latin_only));
        else if (!p.readable) hint.setText(R.string.scan_few_words);
        photo.announceForAccessibility(words == 0 ? hint.getText() : photo.getContentDescription());
        if (words > 0) {
            legend.setText(getString(R.string.scan_legend, store.myLevel(p.lang)));
            legend.setVisibility(View.VISIBLE);
        }
        if (p.more) {
            TextView t = ui.text(14, ui.sub, Ui.REGULAR);
            t.setText(R.string.scan_first_part);
            t.setLineSpacing(0, 1.2f);
            page.content.addView(t, Page.full(ui.dp(12), 0));
        }
        if (!text.isEmpty()) showText(text, p.lang, p.sure);
    }

    /** The page with the picture, as soon as its size is known: nothing moves when the picture and its words come. */
    private void showPhoto(ScanReader.Picture p) {
        LinearLayout c = clear();
        reading.setVisibility(View.VISIBLE);
        pictures(c);
        hint = ui.text(14, ui.sub, Ui.REGULAR);
        hint.setText(R.string.scan_tap_or_drag);
        hint.setLineSpacing(0, 1.2f);
        hint.setMinLines(2);
        c.addView(hint, Page.full(ui.dp(4), ui.dp(8)));
        photo = new ScanPhoto(this, ui, p, page.scroll, this::isSaved, new ScanPhoto.Listener() {
            @Override public void onWord(ScanText.Item w) {
                showWord(w);
            }

            @Override public void onLines(List<ScanPage.Line> lines, ScanPage.Line last) {
                showLines(lines, last);
            }
        });
        c.addView(photo, Page.full());
        legend = ui.text(12, ui.sub, Ui.REGULAR);
        legend.setText(getString(R.string.scan_legend, "A1"));
        legend.setVisibility(View.INVISIBLE);                // its place, until the words' levels are known
        c.addView(legend, Page.full(ui.dp(6), 0));

        // photo actions
        LinearLayout row = new LinearLayout(this);
        TextView again = ui.pill(getString(R.string.scan_again), false);
        again.setOnClickListener(v -> leave(() -> {
            several = new ArrayList<>();
            start();
        }));
        row.addView(again, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));      // as high as the other one
        TextView turn = ui.pill(getString(R.string.scan_rotate), false);
        turn.setOnClickListener(v -> leave(this::turn));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        tl.leftMargin = ui.dp(10);
        row.addView(turn, tl);
        c.addView(row, Page.full(ui.dp(12), 0));
    }

    /**
     * The whole text under the photo: correct it, translate it, copy it, hear it. The box has the lines as they stand in
     * the picture; what is translated or read aloud has its sentences whole.
     */
    private void showText(String read, Lang lang, boolean sure) {
        LinearLayout c = page.content;
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(getString(R.string.scan_the_text, lang.label));
        Ui.heading(h);
        c.addView(h, Page.full(ui.dp(20), ui.dp(6)));
        textBox = new EditText(this);
        textBox.setText(Ui.in(lang, typed != null ? typed : read));
        asRead = read;
        typed = null;
        textBox.setTextColor(ui.text);
        ui.textSize(textBox, 16);
        textBox.setLineSpacing(0, 1.25f);
        textBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        textBox.setBackground(ui.outline(ui.surface, ui.fieldLine, 14));
        textBox.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        textBox.setGravity(Gravity.TOP | Gravity.START);
        textBox.setContentDescription(getString(R.string.scan_text_desc));
        Ui.bidi(textBox);
        textBox.setOnFocusChangeListener((v, on) -> {
            if (on) closePanel();                            // the keyboard needs its place
        });
        c.addView(textBox, Page.full());
        TextView fix = ui.text(12, ui.sub, Ui.REGULAR);
        fix.setText(R.string.scan_fix_hint);
        c.addView(fix, Page.full(ui.dp(4), 0));

        LinearLayout tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        TextView tr = ui.pill(getString(R.string.scan_translate_text), true);
        tools.addView(tr, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.accent, getString(R.string.read_aloud));
        say.setOnClickListener(v -> say(say, whole(), language(whole())));
        tools.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.accent, getString(R.string.copy_all_text));
        copy.setOnClickListener(v -> copy(text()));
        tools.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        c.addView(tools, Page.full(ui.dp(10), 0));
        LinearLayout translations = new LinearLayout(this);
        translations.setOrientation(LinearLayout.VERTICAL);
        c.addView(translations, Page.full(ui.dp(6), 0));
        ScanTranslation all = new ScanTranslation(this, ui, engine, store, translations, this);
        tr.setOnClickListener(v -> all.start(whole(), language(whole())));

        if (sure) {
            TextView nw = ui.pill(getString(R.string.find_new_words), false);
            nw.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, TextWordsActivity.class)
                    .putExtra(TextWordsActivity.EXTRA_TEXT, Text.forReader(whole())))));
            c.addView(nw, Page.full(ui.dp(10), ui.dp(16)));
        }
        // a German official letter: explained (sender, deadlines, what to do)
        // (what it is explained from may still be loading right after the app starts: the button comes when it is there)
        LinearLayout letterBox = new LinearLayout(this);
        c.addView(letterBox, Page.full());
        Content.load(this, () -> Net.run(() -> Content.letters().looksOfficial(read), (official, err) -> {
            if (isDestroyed() || letterBox.getParent() == null || official == null || !official) return;
            TextView lt = ui.pill(getString(R.string.letter_explain_scan), true);
            // (line by line as it was read: the letter's rules join the lines themselves)
            lt.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, LetterActivity.class)
                    .putExtra(LetterActivity.EXTRA_TEXT, text())
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP))));
            letterBox.addView(lt, Page.full());
            ((LinearLayout.LayoutParams) letterBox.getLayoutParams()).bottomMargin = ui.dp(16);
            letterBox.requestLayout();
        }));
    }

    /** The text in the box, line by line. */
    private String text() {
        return textBox == null ? "" : textBox.getText().toString().trim();
    }

    /** The text in the box with the lines of a sentence joined. */
    private String whole() {
        String t = text();
        Lang l = language(t);
        return ScanFlow.flow(t, l, ScanReader.known(l));
    }

    /** The language of a text of this picture: English or German (the recogniser reads Latin letters). */
    private Lang language(String text) {
        Lang l = ScanLang.page(text, Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
        ScanReader.Picture p = picture;
        if (l == null && p != null && p.done) l = p.lang;
        if (l == null) l = Lexicon.guessLatin(text);
        return l == null ? Lang.EN : l;
    }

    @Override public void copy(String t) {
        if (t.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("text", t));
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    /** Reads a text aloud sentence by sentence; a second tap on the same speaker, or on another one, stops it. */
    @Override public void say(ImageButton b, String text, Lang l) {
        voice.say(b, text, l);
    }

    // ------------------------------------------------------------------ the panel under the photo

    /** Under the scrolling page: the line that says what is being read, and the panel with the answer to a tap. */
    private void bottom() {
        reading = new LinearLayout(this);
        reading.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar p = new ProgressBar(this);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        reading.addView(p, new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
        status = ui.line(14, ui.sub, Ui.REGULAR);
        status.setPadding(ui.dp(10), 0, 0, 0);
        reading.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        reading.setVisibility(View.GONE);
        page.root.addView(reading, Page.full());

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable back = ui.outline(ui.surface, ui.line, 18);
        float r = ui.dp(18);
        back.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        panel.setBackground(back);
        panel.setElevation(ui.dp(6));
        panel.setClickable(true);                          // a tap beside its buttons is not one on the page
        panel.setVisibility(View.GONE);
        page.root.addView(panel, Page.full());
        margins();
        page.scroll.setOnScrollChangeListener((v, x, y, x0, y0) -> {
            if (finger) inView = null;                      // the learner scrolls: the page does not jump back
        });
        // the page above it became lower or higher: what was tapped stays in view
        page.scroll.addOnLayoutChangeListener((v, left, top, right, bottom, l0, t0, r0, b0) -> {
            if (inView != null && bottom - top != b0 - t0) page.scroll.post(this::keepInView);
        });
    }

    /** The margins of both, as the page's: at the start and after a turn. */
    private void margins() {
        int side = ui.sidePadding(720, 16);
        reading.setPadding(side, ui.dp(10), side, ui.dp(10));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) panel.getLayoutParams();
        lp.leftMargin = lp.rightMargin = ui.sidePadding(720, 0);
        panel.setLayoutParams(lp);
    }

    /** Turned: the picture is wider or narrower, what stood at the top of the screen stays there. */
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        margins();
        float place = page.place();
        page.scroll.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                page.scroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                page.scroll.scrollTo(0, page.yOf(place));
                keepInView();
            }
        });
    }

    /** Scrolls as little as needed for {@link #inView} to be seen above the panel. */
    private void keepInView() {
        if (inView == null || photo == null || photo.getParent() == null) return;
        Rect at = inView.get();
        int margin = ui.dp(24), top = photo.getTop() + at.top - margin, bottom = photo.getTop() + at.bottom + margin;
        int y = page.scroll.getScrollY(), h = page.scroll.getHeight(), to = y;
        if (bottom > y + h) to = bottom - h;
        if (top < to) to = top;
        if (to != y) page.scroll.smoothScrollTo(0, Math.max(0, to));
    }

    /** What was in the panel is not wanted any more. */
    private void leavePanel() {
        generation++;
        translateLines = null;
        if (linesTranslation != null) linesTranslation.stop();
        linesTranslation = null;
        showStar = null;
        stopPanelVoice();
    }

    /** What is being read aloud is a text of the panel, which is another one now. */
    private void stopPanelVoice() {
        for (android.view.ViewParent v = voice.speaking == null ? null : voice.speaking.getParent(); v != null; v = v.getParent())
            if (v == panel) {
                Speech.stop();
                break;
            }
    }

    /** Opens the panel under {@code head} (its first row): the column for its content, which scrolls when it is long. */
    private LinearLayout openPanel(LinearLayout head, CharSequence title, int least) {
        leavePanel();
        if (textBox != null && textBox.hasFocus()) {
            page.root.requestFocus();
            InputMethodManager im = getSystemService(InputMethodManager.class);
            if (im != null) im.hideSoftInputFromWindow(page.root.getWindowToken(), 0);
        }
        panel.removeAllViews();
        head.setPadding(ui.dp(16), ui.dp(4), ui.dp(6), 0);
        panel.addView(head, Page.full());
        // the answer never takes more than half of the screen: the rest is the photo's
        ScrollView s = new ScrollView(this) {
            @Override protected void onMeasure(int w, int h) {
                int most = View.MeasureSpec.getSize(h) / 2 - ui.dp(28);      // (h: what is left below the panel's first row)
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(Math.max(ui.dp(96), most), View.MeasureSpec.AT_MOST));
            }
        };
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(12));
        body.setMinimumHeight(least);                      // its place while the answer is on its way
        s.addView(body);
        panel.addView(s, Page.full());
        if (Build.VERSION.SDK_INT >= 28) panel.setAccessibilityPaneTitle(title);
        panel.setVisibility(View.VISIBLE);
        page.scroll.post(this::keepInView);
        return body;
    }

    private void closePanel() {
        leavePanel();
        inView = null;
        if (panel.getVisibility() == View.GONE) return;
        panel.removeAllViews();
        panel.setVisibility(View.GONE);
        if (photo != null) photo.clear();
    }

    /** The panel's first row: {@code title} and its language ({@code null}: not known yet), then its buttons. */
    private LinearLayout head(CharSequence title, float size, Lang l) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        panelTitle = ui.text(size, ui.text, Ui.MEDIUM);
        names.addView(panelTitle, Page.full());
        panelLang = ui.line(12, ui.sub, Ui.MEDIUM);
        names.addView(panelLang, Page.full(ui.dp(2), 0));
        name(title, l);
        head.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return head;
    }

    private void name(CharSequence title, Lang l) {
        panelTitle.setText(title);
        panelLang.setText(l == null ? "" : l.label);
        panelLang.setTextColor(l == null ? ui.sub : ui.langColor(l));
    }

    private ImageButton button(LinearLayout head, Icons.Kind icon, int color, int description) {
        ImageButton b = ui.iconButton(icon, color, getString(description));
        b.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(b, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        return b;
    }

    /** The lines chosen on the photo, translated at once, with copy and read aloud, and one line more or fewer. */
    private void showLines(List<ScanPage.Line> lines, ScanPage.Line last) {
        if (picture != null && photo != null && !lines.isEmpty()) new Chosen().set(lines, last);
    }

    /** The panel of the chosen lines. It stays when a line is added: the finger, or a screen reader, is still on "+". */
    private final class Chosen {
        private final TextView[] step = new TextView[2];
        private final TextView text;
        private final ScanTranslation translation;
        private List<ScanPage.Line> lines = new ArrayList<>();
        private String t = "";
        private Lang l = Lang.EN;

        Chosen() {
            LinearLayout head = head("", 15, null);
            panelTitle.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);      // "3 lines"
            // also for those who cannot draw over the photo (a screen reader, a trembling hand)
            for (int i = 0; i < 2; i++) {
                int by = i == 0 ? -1 : 1;
                TextView b = step[i] = ui.pill(by < 0 ? "\u2212" : "+", false);
                b.setPadding(0, 0, 0, 0);
                b.setMinWidth(0);
                b.setContentDescription(getString(by < 0 ? R.string.scan_line_less : R.string.scan_line_more));
                b.setOnClickListener(v -> {
                    List<ScanPage.Line> then = picture == null ? lines : picture.page.change(lines, by);
                    if (then.size() != lines.size()) set(then, then.get(then.size() - 1));
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48));
                lp.rightMargin = ui.dp(6);
                head.addView(b, lp);
            }
            ImageButton say = button(head, Icons.Kind.SPEAK, ui.sub, R.string.read_aloud);
            say.setOnClickListener(v -> say(say, t, l));
            button(head, Icons.Kind.COPY, ui.sub, R.string.scan_copy).setOnClickListener(v -> copy(t));
            button(head, Icons.Kind.CLOSE, ui.sub, R.string.close).setOnClickListener(v -> closePanel());
            LinearLayout body = openPanel(head, getString(R.string.scan_chosen_text), ui.dp(180));
            LinearLayout out = new LinearLayout(ScanActivity.this);
            out.setOrientation(LinearLayout.VERTICAL);
            body.addView(out, Page.full());
            text = ui.text(14, ui.sub, Ui.REGULAR);
            text.setTextIsSelectable(true);
            text.setLineSpacing(0, 1.25f);
            body.addView(text, Page.full(ui.dp(12), 0));
            translation = linesTranslation = new ScanTranslation(ScanActivity.this, ui, engine, store, out, ScanActivity.this);
        }

        /** {@code last}: the one that stays in view. */
        void set(List<ScanPage.Line> now, ScanPage.Line last) {
            lines = now;
            photo.choose(now);
            String raw = ScanPage.text(now);
            l = language(raw);
            t = ScanFlow.flow(raw, l, ScanReader.known(l));
            name(getResources().getQuantityString(R.plurals.scan_lines, now.size(), now.size()), l);
            for (int i = 0; i < 2; i++) step[i].setEnabled(picture.page.change(now, i == 0 ? -1 : 1).size() != now.size());
            text.setText(Ui.in(l, t));
            stopPanelVoice();
            translation.stop();
            // line after line is added with quick taps: only what is chosen in the end is sent
            Runnable go = translateLines = () -> translation.start(t, l);
            page.root.postDelayed(() -> {
                if (translateLines == go && !isDestroyed()) go.run();
            }, 350);
            ScanPhoto in = photo;
            inView = () -> in.rect(last);
            page.scroll.post(ScanActivity.this::keepInView);
        }
    }

    /**
     * The sentence of the photo's text a tapped word stands in (kept as its card's example when it is saved),
     * "" when there is no clean, real sentence around it.
     */
    private String sentenceOf(ScanPage page, ScanText.Item w, Lang lang) {
        int nth = 0;
        for (ScanText.Item o : page.lines.get(w.line).words)
            if (o != w && o.left < w.left && o.text.equalsIgnoreCase(w.text)) nth++;
        return ScanSentence.sentence(page.texts(), page.blockNumbers(), w.line, w.text, nth, lang, w.word(), ScanReader.known(lang));
    }

    /** The language a word of the photo is looked up in: see {@link ScanLang#word}. */
    private static Lang languageOf(ScanReader.Picture p, ScanText.Item w) {
        if (w.lang != null) return w.lang;                 // (known once the whole picture is read)
        Lang l = p.lang != null ? p.lang : ScanLang.page(p.page.text(), Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
        return ScanLang.word(w.word(), p.page.blockText(w.line), l, Lexicon.resolver());
    }

    private boolean isSaved(ScanText.Item w) {
        ScanReader.Picture p = picture;
        Lang l = w.lang != null ? w.lang : p == null || p.lang == null ? Lang.EN : p.lang;
        String s = w.word();
        return nb.isSaved(l, s) || l == Lang.DE && nb.isSaved(l, Lexicon.germanCase(s));
    }

    /** Translates a tapped word in the panel under the photo: translations, read aloud, save, open. */
    private void showWord(ScanText.Item w) {
        ScanReader.Picture p = picture;
        if (p == null || photo == null) return;
        ScanPhoto in = photo;
        in.select(w);
        inView = () -> in.rect(w);
        if (!Lexicon.loaded()) {
            // the app was just started by sharing a picture to it: the word lists, which tell the language, are on their way
            LinearLayout head = head(w.word(), 20, null);
            button(head, Icons.Kind.CLOSE, ui.sub, R.string.close).setOnClickListener(v -> closePanel());
            LinearLayout body = openPanel(head, w.word(), ui.dp(130));
            TextView wait = ui.text(15, ui.sub, Ui.REGULAR);
            wait.setText(R.string.loading);
            body.addView(wait, Page.full(ui.dp(2), 0));
            int mine = generation;
            Lexicon.load(this, () -> Net.MAIN.post(() -> {
                if (mine == generation && !isDestroyed()) showWord(w);
            }));
            return;
        }
        Lang src = languageOf(p, w);
        String word = src == Lang.DE ? Lexicon.germanCase(w.word()) : w.word();
        translate(word, src, sentenceOf(p.page, w, src));
    }

    /** The lines kept for a word's answer while it is on its way: one for each language, and one that is longer. */
    private int answerLines(Lang src) {
        java.util.Set<Lang> shown = store.shownTranslations();
        shown.remove(src);
        return 1 + (shown.isEmpty() ? 2 : shown.size());
    }

    /**
     * The panel for {@code word} of the language {@code src}. Saved, the word keeps {@code sentence} (the one it stood
     * in on the photo; "" none) as its card's example.
     */
    private void translate(String word, Lang src, String sentence) {
        LinearLayout head = head(Ui.in(src, word), 20, src);
        ImageButton say = button(head, Icons.Kind.SPEAK, ui.sub, R.string.read_aloud);
        say.setContentDescription(getString(R.string.speak_lang, src.label));
        say.setOnClickListener(v -> Speech.speak(this, word, src));
        ImageButton star = button(head, Icons.Kind.STAR, ui.accent, R.string.save_word);
        star.setEnabled(false);
        button(head, Icons.Kind.CLOSE, ui.sub, R.string.close).setOnClickListener(v -> closePanel());
        LinearLayout body = openPanel(head, word, 0);
        int gen = generation;
        TextView form = ui.text(13, ui.sub, Ui.REGULAR);
        form.setVisibility(View.GONE);
        body.addView(form, Page.full(ui.dp(2), 0));
        TextView res = ui.text(15, ui.sub, Ui.REGULAR);
        res.setText(R.string.loading);
        res.setLineSpacing(0, 1.25f);
        res.setMinLines(answerLines(src));
        res.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(res, Page.full(ui.dp(2), 0));
        PracticeActivity.Flow row = new PracticeActivity.Flow(this, ui.dp(10));
        // opens the word on the main screen: all its meanings, examples and grammar
        TextView open = ui.pill(getString(R.string.scan_open_word), false);
        row.addView(open);
        TextView retry = ui.pill(getString(R.string.retry), false);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(v -> translate(word, src, sentence));
        row.addView(retry);
        body.addView(row, Page.full(ui.dp(8), 0));
        opens(open, word, src);

        // the built-in dictionary answers at once (also without internet), the service with more
        Lookup first = Lexicon.dictionary(word, src, true, System.currentTimeMillis());
        if (first != null) show(first, res, star, sentence, false);
        int service = store.service();
        Engine.How how = new Engine.How();
        // an answer the service is asked about once more, or the other one's: the last one takes its place
        if (first == null) how.early = l -> Net.MAIN.post(() -> {
            if (gen == generation && !isDestroyed() && !LookupFlow.noMeaning(l)) show(l, res, star, sentence, true);
        });
        Net.run(() -> engine.translate(word, src, service, System.currentTimeMillis(), how), (l, err) -> {
            if (gen != generation || isDestroyed()) return;
            // a word nothing knows (read wrongly from the picture, or no word): the answer is a guess
            boolean none = l != null && LookupFlow.noMeaning(l);
            if (first != null) {
                // translated on the phone, or one word of the other service: the dictionary's entry is richer
                if (l != null && !none && !how.open && !OnDevice.SERVICE.equals(l.service) && Answers.replaces(l.withSuggestion(""), null, false, service))
                    show(l, res, star, sentence, false);
                return;
            }
            if (none) {
                star.setEnabled(false);             // a guess is not saved as the meaning
                if (LookupFlow.showsGuess(l)) {
                    form.setText(R.string.unknown_guess_note);
                    form.setVisibility(View.VISIBLE);
                    res.setText(answer(l));
                    Ui.bidi(res);
                } else res.setText(R.string.word_not_found);
                return;
            }
            // no answer and an inflected form (Bescheide, gingen): its base form's entry, said so
            Lookup base = l == null ? Lexicon.resolver().offlineBase(word, src, System.currentTimeMillis()) : null;
            if (base != null) {
                form.setText(getString(R.string.form_of, Text.clean(base.query), base.source.label));
                form.setVisibility(View.VISIBLE);
                opens(open, base.query, base.source);
            }
            if (l != null || base != null) show(l != null ? l : base, res, star, sentence, l != null && how.open);
            else {
                res.setText(LookupFlow.noInternet(this, err) ? R.string.error_offline : R.string.error_service);
                retry.setVisibility(View.VISIBLE);
            }
        });
    }

    private void opens(TextView open, String word, Lang l) {
        open.setContentDescription(getString(R.string.scan_open_word_desc, word));
        open.setOnClickListener(Ui.once(v -> startActivity(MainActivity.internal(this)
                .putExtra(MainActivity.EXTRA_TEXT, word).putExtra(MainActivity.EXTRA_LANG, l.code))));
    }

    /** The translations, a line for each language. */
    private CharSequence answer(Lookup found) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        for (Lookup.Result r : found.shownIn(store.shownTranslations())) {
            if (b.length() > 0) b.append('\n');
            b.append(r.lang.label).append(": ").append(Ui.in(r.lang, r.summary(3)));
        }
        return b;
    }

    /**
     * A word's answer in the panel; its star saves the word, or takes it out again. {@code open}: the meaning may be a
     * wrong one still ({@link Engine.How#open}), a card gets its meaning later.
     */
    private void show(Lookup found, TextView res, ImageButton star, String sentence, boolean open) {
        res.setText(answer(found));
        res.setTextColor(ui.text);
        Ui.bidi(res);
        star.setEnabled(true);
        Runnable draw = showStar = () -> {
            boolean on = nb.isSaved(found.source, found.query);
            star.setImageDrawable(Icons.of(on ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent));
            String d = getString(on ? R.string.unsave_word : R.string.save_word);
            star.setContentDescription(d);
            star.setTooltipText(d);
        };
        draw.run();
        Runnable changed = () -> {
            if (showStar != null) showStar.run();                   // (the word tapped again meanwhile: its new star)
            if (photo != null) photo.changed();
            WidgetProvider.updateAll(this);
        };
        star.setOnClickListener(v -> {
            if (!nb.isSaved(found.source, found.query)) {
                if (!undoBar.takeBack(Notebook.Card.key(found.source, found.query))) {
                    Notebook.Card saved = nb.save(found.source, found.query, open ? "" : Notebook.summary(found), "", System.currentTimeMillis());
                    if (open) Backfill.start(this);
                    // the sentence it stood in comes on the back of its review card (its translation is not at
                    // hand: none is asked for, as for words saved from a text)
                    if (saved != null && saved.example.isEmpty() && !sentence.isEmpty()) nb.setExample(saved, sentence, "");
                    Toast.makeText(this, getString(R.string.scan_saved, found.query), Toast.LENGTH_SHORT).show();
                }
            } else {
                // with Undo: the folder, the learner's own meaning and the review progress come back with it
                Notebook.Removed removed = nb.remove(found.source, found.query, System.currentTimeMillis());
                undoBar.show(getString(R.string.removed_word, found.query), Notebook.Card.key(found.source, found.query), () -> {
                    if (isFinishing() || isDestroyed()) return;
                    nb.undoRemove(removed);
                    changed.run();
                });
            }
            changed.run();
        });
    }
}
