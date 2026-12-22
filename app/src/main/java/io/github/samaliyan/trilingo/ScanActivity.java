package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Scan text: take a photo (or choose a picture, or share a screenshot) of a sign, a page or a menu. The text
 * is read on the phone, without internet. Then:
 * <ul>
 * <li>tap a word: its translation, read it aloud, save it;</li>
 * <li>drag over the photo: the lines in that area, translated, copied or read aloud;</li>
 * <li>the whole text below the photo, to correct a misread word, translate, copy, read aloud, or find the
 * new words in it;</li>
 * <li>words above your level are marked in orange, saved words in green; turn a sideways photo.</li>
 * </ul>
 */
public final class ScanActivity extends Activity implements TextToSpeech.OnInitListener {
    private static final int CAMERA = 71, PICK = 72;
    /** Opens the camera at once (from the widget). */
    static final String EXTRA_CAMERA = "camera";

    private Ui ui;
    private Page page;
    private Engine engine;
    private Store store;
    private Notebook nb;
    private Bitmap photo;
    private final List<ScanText.Item> words = new ArrayList<>();
    private String allText = "";
    /** The recognised lines in reading order, and the block (paragraph) of each: a saved word's sentence. */
    private final List<String> lines = new ArrayList<>();
    private final List<Integer> lineBlocks = new ArrayList<>();
    private Lang textLang;
    private LinearLayout panel, translations;
    private EditText textBox;
    private PhotoView photoView;
    private int generation;
    /** The whole text's translation has its own counter: a tapped word does not cancel it, nor it the word. */
    private int wholeGeneration;
    private TextToSpeech tts;
    private boolean ttsReady;
    /** The picture shown (camera photo, chosen or shared picture): read again when the screen is made anew. */
    private Uri source;
    /** Quarter turns made with "Turn photo", kept with {@link #source}. */
    private int turns;
    /** When the camera was opened: a photo older than that is not the one just taken. */
    private long cameraAt;
    /** Counts {@link #read} calls: only the latest one's picture is shown. */
    private int readGeneration;
    private UndoBar undoBar;
    /** Draws the star of the word panel on screen. */
    private Runnable showStar;
    /**
     * When any scan screen last opened the camera: a screen that is closed deletes the photo only when no
     * other one has opened the camera since (its new photo is on the way into the same file).
     */
    private static volatile long latestCameraAt;

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Links.safe(this);
        ui = Ui.of(this);
        ui.applyWindow(this);
        store = new Store(this);
        nb = Store.notebook(this);
        engine = new Engine(Engine.NET);
        engine.fallback = OnDevice::translate;      // no service answers: translated on the phone, if its models are there
        page = new Page(this, ui, getString(R.string.scan_text));
        undoBar = new UndoBar(this, ui);
        Lexicon.load(this, null);
        Content.load(this, null);            // "Explain this letter" for official mail
        try {
            tts = new TextToSpeech(getApplicationContext(), this);
        } catch (RuntimeException e) {
            tts = null;
        }
        Uri shared = sharedImage(getIntent(), getPackageName());
        Uri before = null;
        if (saved != null) {
            // made anew (dark mode switched, or the app was closed by Android meanwhile): the same picture
            Object o = saved.getParcelable("source");
            if (o instanceof Uri) before = (Uri) o;
            turns = saved.getInt("turns");
            cameraAt = saved.getLong("cameraAt");
        }
        // a shared picture is kept as the source, so it is read again too (but not after it was replaced)
        // a picked or shared picture may not be readable any more after Android closed the app (its permission
        // ended with the process): then the start page, without a "could not read" message
        if (before != null) read(before, turns, true);
        else if (saved == null && shared != null) read(shared, 0);
        else {
            // a photo left by a scan screen the app was closed on (by Android) is not needed any more
            if (saved == null && !getIntent().getBooleanExtra(EXTRA_CAMERA, false)) deletePhoto(cameraAt);
            start();
            // (not when opened again from the recent apps: the camera was opened the first time)
            if (saved == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
                    && getIntent().getBooleanExtra(EXTRA_CAMERA, false)) camera();
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (source != null) out.putParcelable("source", source);
        out.putInt("turns", turns);
        out.putLong("cameraAt", cameraAt);
    }

    @Override public void onInit(int status) {
        ttsReady = status == TextToSpeech.SUCCESS;
    }

    /** A picture shared to "Scan text" (a screenshot, a photo from the gallery), or null. */
    @SuppressWarnings("deprecation")
    private static Uri sharedImage(Intent it, String pkg) {
        if (it == null) return null;
        Uri u = null;
        if (Intent.ACTION_SEND.equals(it.getAction())) {
            try {
                Object o = it.getParcelableExtra(Intent.EXTRA_STREAM);
                if (o instanceof Uri) u = (Uri) o;
            } catch (RuntimeException e) {
                // an object of a class this app does not have: no picture
            }
        }
        if (u == null && (Intent.ACTION_SEND.equals(it.getAction()) || Intent.ACTION_VIEW.equals(it.getAction()))) u = it.getData();
        return foreignContent(u, pkg) ? u : null;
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
        if (photoView != null) photoView.recolor();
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
        engine.shutdown();
        if (tts != null) {
            try {
                tts.shutdown();
            } catch (RuntimeException ignored) {
                // gone
            }
        }
        super.onDestroy();
    }

    private void start() {
        source = null;          // no picture now: the start page is what comes back after a recreation
        turns = 0;
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        t.setText(R.string.scan_intro);
        t.setLineSpacing(0, 1.3f);
        c.addView(t, Page.full(ui.dp(8), ui.dp(20)));
        LinearLayout row = new LinearLayout(this);
        LinearLayout cam = ui.actionTile(Icons.Kind.CAMERA, getString(R.string.take_photo));
        cam.setOnClickListener(v -> camera());
        row.addView(cam, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout pick = ui.actionTile(Icons.Kind.FOLDER, getString(R.string.choose_picture));
        pick.setOnClickListener(v -> pick());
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
        if (uri != null && (request == CAMERA || foreignContent(uri, getPackageName()))) read(uri, 0);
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
        read(uri, quarterTurns, false);
    }

    /** As above; {@code quiet}: a picture that cannot be read only goes back to the start page (no message). */
    private void read(Uri uri, int quarterTurns, boolean quiet) {
        source = uri;
        turns = quarterTurns;
        int gen = ++readGeneration;
        loading();
        Net.run(() -> {
            try {
                return turned(load(uri), quarterTurns);
            } catch (OutOfMemoryError e) {
                return null;            // a picture too big for this phone: "could not read", not a crash
            }
        }, (bmp, err) -> {
            if (isDestroyed() || gen != readGeneration) return;
            if (bmp == null) {
                source = null;
                turns = 0;
                if (!quiet) Toast.makeText(this, R.string.scan_failed, Toast.LENGTH_LONG).show();
                start();
                return;
            }
            photo = bmp;
            recognise(bmp);
        });
    }

    private static Bitmap turned(Bitmap b, int quarterTurns) {
        if (b == null || quarterTurns % 4 == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(90 * (quarterTurns % 4));
        Bitmap t = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        if (t != b) b.recycle();
        return t;
    }

    private void loading() {
        page.content.removeAllViews();
        ProgressBar p = new ProgressBar(this);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = ui.dp(48);
        page.content.addView(p, lp);
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(R.string.scan_reading);
        t.setGravity(Gravity.CENTER);
        page.content.addView(t, Page.full(ui.dp(12), 0));
    }

    /** The picture, at most 3000 px, turned upright. */
    private Bitmap load(Uri uri) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = open(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= 1500) sample *= 2;      // 1500 to 3000 px: enough to read small print
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = open(uri)) {
            b = BitmapFactory.decodeStream(in, null, d);
        }
        if (b == null) return null;
        int deg = 0;
        try (InputStream in = open(uri)) {
            int or = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            deg = or == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : or == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : or == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (IOException | RuntimeException ignored) {
            // no rotation information
        }
        if (deg != 0) {
            Matrix m = new Matrix();
            m.postRotate(deg);
            Bitmap up = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if (up != b) b.recycle();
            b = up;
        }
        return b;
    }

    private InputStream open(Uri uri) throws IOException {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("cannot open " + uri);
        return in;
    }

    private void recognise(Bitmap bmp) {
        MlKitStart.ensure(this);
        TextRecognizer r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        r.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener(text -> {
                    words.clear();
                    lines.clear();
                    lineBlocks.clear();
                    StringBuilder all = new StringBuilder();
                    int line = 0, blockNo = 0;
                    for (com.google.mlkit.vision.text.Text.TextBlock block : text.getTextBlocks()) {
                        for (com.google.mlkit.vision.text.Text.Line ln : block.getLines()) {
                            if (all.length() > 0) all.append('\n');
                            all.append(ln.getText());
                            lines.add(ln.getText());
                            lineBlocks.add(blockNo);
                            for (com.google.mlkit.vision.text.Text.Element e : ln.getElements()) {
                                String w = e.getText().replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", "");
                                android.graphics.Rect b = e.getBoundingBox();
                                if (!w.isEmpty() && b != null) words.add(new ScanText.Item(w, b.left, b.top, b.right, b.bottom, line));
                            }
                            line++;
                        }
                        all.append('\n');                  // a blank line between blocks (paragraphs)
                        blockNo++;
                    }
                    allText = all.toString().trim();
                    r.close();
                    if (!isDestroyed()) showPhoto();
                })
                .addOnFailureListener(e -> {
                    r.close();
                    if (isDestroyed()) return;
                    Toast.makeText(this, R.string.scan_failed, Toast.LENGTH_LONG).show();
                    start();
                });
    }

    /** The language of the text read: English or German (the recogniser reads Latin letters). */
    private Lang language(String text) {
        Lang l = TextWords.detect(text, Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
        if (l == null) l = Lexicon.guessLatin(text);
        return l == null ? Lang.EN : l;
    }

    /** Turns the photo a quarter to the right and reads it again (for a sideways photo). */
    private void rotate() {
        if (photo == null) return;
        Matrix m = new Matrix();
        m.postRotate(90);
        photo = Bitmap.createBitmap(photo, 0, 0, photo.getWidth(), photo.getHeight(), m, true);
        turns = (turns + 1) % 4;
        loading();
        recognise(photo);
    }

    private void showPhoto() {
        textLang = language(allText);
        LinearLayout c = page.content;
        c.removeAllViews();
        TextView hint = ui.text(14, ui.sub, Ui.REGULAR);
        hint.setText(words.isEmpty() ? getString(R.string.scan_no_text) : getString(R.string.scan_tap_or_drag));
        hint.setLineSpacing(0, 1.2f);
        c.addView(hint, Page.full(ui.dp(4), ui.dp(8)));
        photoView = new PhotoView(this);
        c.addView(photoView, Page.full());
        if (!words.isEmpty()) {
            TextView legend = ui.text(12, ui.sub, Ui.REGULAR);
            legend.setText(getString(R.string.scan_legend, store.myLevel(textLang)));
            c.addView(legend, Page.full(ui.dp(6), 0));
        }

        // photo actions
        LinearLayout row = new LinearLayout(this);
        TextView again = ui.pill(getString(R.string.scan_again), false);
        again.setOnClickListener(v -> start());
        row.addView(again, new LinearLayout.LayoutParams(0, ui.dp(46), 1));
        TextView turn = ui.pill(getString(R.string.scan_rotate), false);
        turn.setOnClickListener(v -> rotate());
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ui.dp(46), 1);
        tl.leftMargin = ui.dp(10);
        row.addView(turn, tl);
        c.addView(row, Page.full(ui.dp(12), 0));

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        c.addView(panel, Page.full(ui.dp(12), 0));
        if (allText.isEmpty()) return;

        // the whole text: correct it, translate it, copy it, hear it
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(getString(R.string.scan_the_text, textLang.label));
        c.addView(h, Page.full(ui.dp(20), ui.dp(6)));
        textBox = new EditText(this);
        textBox.setText(allText);
        textBox.setTextColor(ui.text);
        ui.textSize(textBox, 16);
        textBox.setLineSpacing(0, 1.25f);
        textBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        textBox.setBackground(ui.outline(ui.surface, ui.line, 14));
        textBox.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        textBox.setGravity(Gravity.TOP | Gravity.START);
        textBox.setContentDescription(getString(R.string.scan_text_desc));
        Ui.bidi(textBox);
        c.addView(textBox, Page.full());
        TextView fix = ui.text(12, ui.sub, Ui.REGULAR);
        fix.setText(R.string.scan_fix_hint);
        c.addView(fix, Page.full(ui.dp(4), 0));

        LinearLayout tools = new LinearLayout(this);
        TextView tr = ui.pill(getString(R.string.scan_translate_text), true);
        tr.setOnClickListener(v -> translateText(text(), translations, true));
        tools.addView(tr, new LinearLayout.LayoutParams(0, ui.dp(46), 1));
        ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.accent, getString(R.string.read_aloud));
        say.setOnClickListener(v -> speak(text(), language(text())));
        tools.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(46)));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.accent, getString(R.string.copy_all_text));
        copy.setOnClickListener(v -> copy(text()));
        tools.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(46)));
        c.addView(tools, Page.full(ui.dp(10), 0));
        translations = new LinearLayout(this);
        translations.setOrientation(LinearLayout.VERTICAL);
        c.addView(translations, Page.full(ui.dp(6), 0));

        if (TextWords.detect(allText, Lexicon.words(Lang.EN), Lexicon.words(Lang.DE)) != null) {
            TextView nw = ui.pill(getString(R.string.find_new_words), false);
            nw.setOnClickListener(v -> startActivity(new Intent(this, TextWordsActivity.class).putExtra(TextWordsActivity.EXTRA_TEXT, text())));
            c.addView(nw, Page.full(ui.dp(10), ui.dp(16)));
            nw.getLayoutParams().height = ui.dp(46);
        }
        // a German official letter: explained (sender, deadlines, what to do)
        // (the word lists may still be loading right after the app starts: the button comes when they are there)
        LinearLayout letterBox = new LinearLayout(this);
        c.addView(letterBox, Page.full());
        String scanned = allText;
        Content.load(this, () -> {
            if (isDestroyed() || letterBox.getParent() == null || !Content.letters().looksOfficial(scanned)) return;
            TextView lt = ui.pill(getString(R.string.letter_explain_scan), true);
            lt.setOnClickListener(Ui.once(v -> startActivity(new Intent(this, LetterActivity.class)
                    .putExtra(LetterActivity.EXTRA_TEXT, text())
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP))));
            letterBox.addView(lt, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46)));
            ((LinearLayout.LayoutParams) letterBox.getLayoutParams()).bottomMargin = ui.dp(16);
            letterBox.requestLayout();
        });
    }

    private String text() {
        return textBox == null ? allText : textBox.getText().toString().trim();
    }

    private void copy(String t) {
        if (t.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("text", t));
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    private void speak(String t, Lang l) {
        if (t.isEmpty()) return;
        if (tts == null || !ttsReady) {
            Toast.makeText(this, R.string.speak_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            tts.setLanguage(MainActivity.locale(l));
            tts.speak(t.length() > 3900 ? t.substring(0, 3900) : t, TextToSpeech.QUEUE_FLUSH, null, "scan");
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.speak_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** Translates a text into the two other languages, shown as cards in {@code into}. */
    private void translateText(String t, LinearLayout into, boolean whole) {
        if (t.isEmpty() || into == null) return;
        int gen = whole ? ++wholeGeneration : ++generation;
        into.removeAllViews();
        TextView wait = ui.text(14, ui.sub, Ui.REGULAR);
        wait.setText(R.string.loading);
        into.addView(wait, Page.full(ui.dp(8), 0));
        String q = t.length() > 4500 ? t.substring(0, 4500) : t;
        Lang src = language(q);
        Net.run(() -> translateLong(q, src), (l, err) -> {
            // a newer request of the same kind wins (an older, slower answer is not shown over it)
            if (gen != (whole ? wholeGeneration : generation) || isDestroyed()) return;
            into.removeAllViews();
            if (l == null) {
                TextView e = ui.text(14, ui.sub, Ui.REGULAR);
                e.setText(R.string.error_service);
                into.addView(e, Page.full(ui.dp(8), 0));
                return;
            }
            for (Lookup.Result r : l.results) into.addView(resultCard(r), Page.full(ui.dp(8), 0));
            if (OnDevice.SERVICE.equals(l.service)) {
                TextView via = ui.text(12, ui.sub, Ui.REGULAR);
                via.setText(R.string.via_on_device);
                into.addView(via, Page.full(ui.dp(6), 0));
            }
        });
    }

    /** A long text is translated in parts, joined again (one request for a short text). */
    private Lookup translateLong(String q, Lang src) throws Engine.Failure {
        java.util.List<String> parts = ScanText.chunks(q, 900);
        if (parts.size() <= 1) return engine.translate(q, src, store.service(), System.currentTimeMillis());
        Lookup first = null;
        java.util.Map<Lang, StringBuilder> by = new java.util.LinkedHashMap<>();
        // Auto: the language found in the first part is used for all (each part detected on its own could
        // be read as another language, and its translations would go into the wrong cards)
        Lang from = src;
        for (String p : parts) {
            Lookup l = engine.translate(p, from, store.service(), System.currentTimeMillis());
            if (first == null) {
                first = l;
                if (from == null) from = l.source;
            }
            for (Lookup.Result r : l.results) {
                StringBuilder b = by.computeIfAbsent(r.lang, k -> new StringBuilder());
                b.append(b.length() > 0 ? " " : "").append(r.text);
            }
        }
        java.util.List<Lookup.Result> rs = new java.util.ArrayList<>();
        for (java.util.Map.Entry<Lang, StringBuilder> e : by.entrySet())
            rs.add(new Lookup.Result(e.getKey(), e.getValue().toString(), new java.util.ArrayList<>()));
        return new Lookup(q, first.source, rs, first.service, first.time);
    }

    private View resultCard(Lookup.Result r) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.langCard(r.lang, 16));
        card.setPadding(ui.dp(14), ui.dp(8), ui.dp(6), ui.dp(12));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView lang = ui.line(12, ui.langColor(r.lang), Ui.MEDIUM);
        lang.setText(r.lang.label.toUpperCase(java.util.Locale.ROOT));
        head.addView(lang, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.speak_lang, r.lang.label));
        say.setOnClickListener(v -> speak(r.text, r.lang));
        say.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, getString(R.string.scan_copy));
        copy.setOnClickListener(v -> copy(r.text));
        copy.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.addView(head);
        TextView t = ui.text(16, ui.text, Ui.REGULAR);
        t.setText(r.text);
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.25f);
        GrammarViews.direction(t, r.lang);
        card.addView(t, Page.full(0, 0));
        return card;
    }

    /** The lines chosen by dragging over the photo: their text, translated, with copy and read aloud. */
    private void showArea(String t) {
        panel.removeAllViews();
        if (t.isEmpty()) return;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.accentSoft, 18));
        card.setPadding(ui.dp(16), ui.dp(8), ui.dp(6), ui.dp(12));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = ui.line(12, ui.accent, Ui.MEDIUM);
        label.setText(R.string.scan_chosen_text);
        head.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Lang l = language(t);
        ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.read_aloud));
        say.setOnClickListener(v -> speak(t, l));
        say.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton copy = ui.iconButton(Icons.Kind.COPY, ui.sub, getString(R.string.scan_copy));
        copy.setOnClickListener(v -> copy(t));
        copy.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(copy, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ImageButton close = ui.iconButton(Icons.Kind.CLOSE, ui.sub, getString(R.string.close));
        close.setOnClickListener(v -> {
            panel.removeAllViews();
            photoView.clearSelection();
        });
        close.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(close, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.addView(head);
        TextView text = ui.text(16, ui.text, Ui.REGULAR);
        text.setText(t);
        text.setTextIsSelectable(true);
        text.setLineSpacing(0, 1.25f);
        card.addView(text, Page.full(0, ui.dp(4)));
        panel.addView(card, Page.full());
        LinearLayout out = new LinearLayout(this);
        out.setOrientation(LinearLayout.VERTICAL);
        panel.addView(out, Page.full());
        translateText(t, out, false);
    }

    /**
     * The sentence of the photo's text a tapped word stands in (kept as its card's example when it is saved),
     * "" when there is no clean, real sentence around it.
     */
    private String sentenceOf(ScanText.Item w) {
        int nth = 0;
        for (ScanText.Item o : words)
            if (o != w && o.line == w.line && o.left < w.left && o.text.equalsIgnoreCase(w.text)) nth++;
        return ScanSentence.sentence(lines, lineBlocks, w.line, w.text, nth, textLang);
    }

    /**
     * Translates a tapped word in the panel under the photo: translations, read aloud, save, open. Saved, the
     * word keeps {@code sentence} (the one it stood in on the photo; "" none) as its card's example.
     */
    private void translate(String w, String sentence) {
        int gen = ++generation;
        panel.removeAllViews();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(16), ui.dp(8), ui.dp(6), ui.dp(14));
        Lang guess = Lexicon.guessLatin(w);
        Lang src = guess != null ? guess : textLang != null ? textLang : Lang.EN;
        String word = src == Lang.DE ? Lexicon.germanCase(w) : w;
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ui.text(20, ui.text, Ui.MEDIUM);
        title.setText(word);
        Ui.bidi(title);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton say = ui.iconButton(Icons.Kind.SPEAK, ui.sub, getString(R.string.speak_lang, src.label));
        say.setOnClickListener(v -> speak(word, src));
        say.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(say, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        boolean isSaved = nb.isSaved(src, word);
        ImageButton star = ui.iconButton(isSaved ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent,
                getString(isSaved ? R.string.unsave_word : R.string.save_word));
        star.setEnabled(false);
        star.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));   // 48dp, its icon as large as before
        head.addView(star, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        card.addView(head);
        TextView res = ui.text(15, ui.sub, Ui.REGULAR);
        res.setText(R.string.loading);
        res.setLineSpacing(0, 1.25f);
        card.addView(res, Page.full(ui.dp(2), 0));
        panel.addView(card, Page.full());
        Net.run(() -> engine.translate(word, src, store.service(), System.currentTimeMillis()), (l, err) -> {
            if (gen != generation || isDestroyed()) return;
            // translated on the phone: the built-in dictionary's entry, when there is one, is richer
            if (l != null && OnDevice.SERVICE.equals(l.service) && Lexicon.dictionary(word, src, true, 0) != null) l = null;
            // a word nothing knows (read wrongly from the picture, or no word): the answer is a guess
            if (l != null && LookupFlow.noMeaning(l)) {
                res.setText(R.string.word_not_found);
                return;
            }
            if (l == null) {
                Lookup d = Lexicon.dictionary(word, src, true, System.currentTimeMillis());
                if (d == null) {
                    res.setText(R.string.error_service);
                    return;
                }
                l = d;
            }
            final Lookup found = l;
            StringBuilder b = new StringBuilder();
            for (Lookup.Result r : found.results) {
                if (b.length() > 0) b.append('\n');
                b.append(r.lang.label).append(": ").append(r.summary(3));
            }
            res.setText(b);
            res.setTextColor(ui.text);
            Ui.bidi(res);
            star.setEnabled(true);
            Runnable update = () -> {
                boolean on = nb.isSaved(found.source, found.query);
                star.setImageDrawable(Icons.of(on ? Icons.Kind.STAR_ON : Icons.Kind.STAR, ui.accent));
                star.setContentDescription(getString(on ? R.string.unsave_word : R.string.save_word));
                photoView.recolor();
                WidgetProvider.updateAll(this);
            };
            showStar = update;
            star.setOnClickListener(v -> {
                if (!nb.isSaved(found.source, found.query)) {
                    if (undoBar.takeBack(Notebook.Card.key(found.source, found.query))) {
                        update.run();
                        return;
                    }
                    Notebook.Card saved = nb.save(found.source, found.query, Notebook.summary(found), "", System.currentTimeMillis());
                    // the sentence it stood in comes on the back of its review card (its translation is not at
                    // hand: none is asked for, as for words saved from a text)
                    if (saved != null && saved.example.isEmpty() && !sentence.isEmpty()) nb.setExample(saved, sentence, "");
                    Toast.makeText(this, getString(R.string.scan_saved, found.query), Toast.LENGTH_SHORT).show();
                } else {
                    // with Undo: the folder, the learner's own meaning and the review progress come back with it
                    Notebook.Removed removed = nb.remove(found.source, found.query, System.currentTimeMillis());
                    undoBar.show(getString(R.string.removed_word, found.query), Notebook.Card.key(found.source, found.query), () -> {
                        if (isFinishing() || isDestroyed()) return;
                        nb.undoRemove(removed);
                        update.run();
                        if (showStar != update) showStar.run();         // the word tapped again meanwhile: its new star
                    });
                }
                update.run();
            });
            // opens the word on the main screen: all its meanings, examples and grammar
            TextView open = ui.pill(getString(R.string.scan_open_word), false);
            open.setContentDescription(getString(R.string.scan_open_word_desc, found.query));
            open.setOnClickListener(v -> startActivity(MainActivity.internal(this)
                    .putExtra(MainActivity.EXTRA_TEXT, found.query).putExtra(MainActivity.EXTRA_LANG, found.source.code)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = ui.dp(10);
            card.addView(open, lp);
        });
    }

    /** Orange: above the learner's level; green: saved; blue: the rest. */
    private int colorOf(ScanText.Item w) {
        Lang l = textLang == null ? Lang.EN : textLang;
        String word = l == Lang.DE ? Lexicon.germanCase(w.text) : w.text;
        if (nb.isSaved(l, word) || nb.isSaved(l, w.text)) return 0xFF16A34A;
        Levels lv = Lexicon.levels(l);
        String level = lv == null ? null : lv.of(w.text, l, Lexicon.nouns());
        if (ScanText.aboveLevel(level, store.myLevel(l))) return 0xFFEA580C;
        return 0xFF2563EB;
    }

    /**
     * The photo with the recognised words outlined. Tap a word to translate it; drag to choose an area
     * (its lines are shown, translated, under the photo).
     */
    private final class PhotoView extends View {
        private final Paint box = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
                area = new Paint(Paint.ANTI_ALIAS_FLAG), areaLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final java.util.Map<ScanText.Item, Integer> colors = new java.util.HashMap<>();
        private ScanText.Item selected;
        private float k = 1, downX, downY, nowX, nowY;
        private boolean dragging, hasArea;

        PhotoView(android.content.Context c) {
            super(c);
            box.setStyle(Paint.Style.STROKE);
            box.setStrokeWidth(ui.dp(1.5f));
            fill.setStyle(Paint.Style.FILL);
            area.setStyle(Paint.Style.FILL);
            area.setColor(0x332563EB);
            areaLine.setStyle(Paint.Style.STROKE);
            areaLine.setStrokeWidth(ui.dp(2));
            areaLine.setColor(0xFF2563EB);
            setContentDescription(getString(R.string.scan_photo_desc, words.size()));
            for (ScanText.Item w : words) colors.put(w, colorOf(w));
        }

        /**
         * The words' colours worked out again (a word was saved or removed), then drawn. Not on every redraw:
         * dragging an area redraws at each finger move, and each colour looks the word up twice in the notebook.
         */
        void recolor() {
            for (ScanText.Item w : words) colors.put(w, colorOf(w));
            invalidate();
        }

        void clearSelection() {
            hasArea = false;
            selected = null;
            invalidate();
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            k = photo == null ? 1 : (float) w / photo.getWidth();
            setMeasuredDimension(w, photo == null ? 0 : Math.round(photo.getHeight() * k));
        }

        @Override protected void onDraw(Canvas c) {
            if (photo == null) return;
            c.save();
            c.scale(k, k);
            c.drawBitmap(photo, 0, 0, null);
            float sx = Math.min(downX, nowX) / k, ex = Math.max(downX, nowX) / k;
            float sy = Math.min(downY, nowY) / k, ey = Math.max(downY, nowY) / k;
            for (ScanText.Item w : words) {
                r.set(w.left, w.top, w.right, w.bottom);
                r.inset(-4, -4);
                Integer col = colors.get(w);
                int color = col == null ? 0xFF2563EB : col;
                box.setColor(0xCC000000 | (color & 0xFFFFFF));
                boolean chosen = w == selected || (hasArea || dragging) && ScanText.inside(w, sx, sy, ex, ey);
                if (chosen) {
                    fill.setColor(0x55000000 | (color & 0xFFFFFF));
                    c.drawRoundRect(r, 8, 8, fill);
                }
                c.drawRoundRect(r, 8, 8, box);
            }
            if (dragging || hasArea) {
                r.set(sx, sy, ex, ey);
                c.drawRect(r, area);
                areaLine.setStrokeWidth(ui.dp(2) / k);
                c.drawRect(r, areaLine);
            }
            c.restore();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = nowX = e.getX();
                    downY = nowY = e.getY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    nowX = e.getX();
                    nowY = e.getY();
                    if (!dragging && Math.hypot(nowX - downX, nowY - downY) > ui.dp(16)) {
                        dragging = true;
                        // the page must not scroll while an area is drawn
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging) invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        dragging = false;
                        hasArea = true;
                        selected = null;
                        invalidate();
                        String t = ScanText.textIn(words, Math.min(downX, nowX) / k, Math.min(downY, nowY) / k,
                                Math.max(downX, nowX) / k, Math.max(downY, nowY) / k);
                        showArea(t);
                        return true;
                    }
                    ScanText.Item best = ScanText.at(words, e.getX() / k, e.getY() / k, ui.dp(30) / k);
                    if (best != null) {
                        selected = best;
                        hasArea = false;
                        invalidate();
                        performClick();
                        translate(best.text, sentenceOf(best));
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    invalidate();
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        @Override public boolean performClick() {
            return super.performClick();
        }
    }
}
