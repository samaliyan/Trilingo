package io.github.samaliyan.trilingo;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.net.Uri;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

/**
 * Reads the text of a picture on the phone, on a thread of its own: a photo as a whole, a long screenshot strip by strip
 * ({@link ScanPlan}), so its first lines can be used while the rest is still read. The picture is shown before its text
 * is read.
 */
final class ScanReader {
    private ScanReader() {
    }

    /** One picture at a time, or two would be in memory. */
    private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "scan");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.setDaemon(true);
        return t;
    });

    /** A piece of the picture for the screen, and where it lies (in the picture's own measure). */
    static final class Tile {
        final Bitmap bitmap;
        final int top, bottom;

        Tile(Bitmap bitmap, int top, int bottom) {
            this.bitmap = bitmap;
            this.top = top;
            this.bottom = bottom;
        }
    }

    interface Listener {
        /** There is more of it: its size, a piece of the picture, lines, or its end ({@link Picture#done}). */
        void onRead(Picture p);

        /** It cannot be opened or read. */
        void onFailed(Picture p);
    }

    /**
     * A picture and what is read of it so far. Changed on the screen thread only. It knows no screen but its listener,
     * so it is kept when the screen is made anew (dark mode switched), and is not read twice.
     */
    static final class Picture {
        final Uri uri;
        /** Quarter turns to the right made with "Turn photo". */
        final int turns;
        /** Its size as it is read, upright; 0 until it is known. */
        int w, h;
        /** The strips it is read in, and how many are read. */
        int strips, read;
        /** Only its first part was read. */
        boolean more;
        /** All is read: its language and the words' colours are known. */
        boolean done;
        final List<Tile> tiles = new ArrayList<>();
        final ScanPage page = new ScanPage();
        /**
         * The language of the page; {@link #sure}: its words tell it, it is not only a guess; {@link #readable}: they are
         * words of one of the two at least.
         */
        Lang lang;
        boolean sure, readable;
        /** The picture as it stood before it was turned, and what was corrected in its text: they come back when this one cannot be read. */
        Picture before;
        String beforeText;
        Listener listener;
        private volatile boolean stopped;
        private boolean running = true;
        /** The recogniser did not answer in time and may still be at work on a piece: that memory is not taken from it. */
        private volatile boolean stuck;

        private Picture(Uri uri, int turns) {
            this.uri = uri;
            this.turns = turns;
        }

        /** Not needed any more: reading stops, and its memory is given back. */
        void close() {
            stopped = true;
            listener = null;
            forget();
            if (!running) recycle();                  // (else once the recogniser has let go of it)
        }

        /** The one before is not needed any more. */
        void forget() {
            if (before != null) before.close();
            before = null;
            beforeText = null;
        }

        private void recycle() {
            if (!stuck) for (Tile t : tiles) t.bitmap.recycle();
            tiles.clear();
        }
    }

    /** Starts to read the picture at {@code uri}, turned {@code turns} times to the right; {@code l} is told on the screen thread. */
    static Picture read(Context c, Uri uri, int turns, Listener l) {
        Picture p = new Picture(uri, turns);
        p.listener = l;
        Context app = c.getApplicationContext();
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        int screen = Math.min(m.widthPixels, m.heightPixels);
        ActivityManager am = c.getSystemService(ActivityManager.class);
        boolean low = am != null && am.isLowRamDevice();
        THREAD.execute(() -> {
            boolean ok = false;
            try {
                ok = p.stopped || run(app, p, screen, low);
            } catch (Exception | OutOfMemoryError e) {
                // a file that is no picture, or one too big for this phone: said, no crash
            }
            boolean read = ok;
            Net.MAIN.post(() -> {
                p.running = false;
                if (p.stopped) p.recycle();
                else if (read) finish(app, p);
                else if (p.read > 0) {                 // the lines read so far stay
                    p.more = true;
                    finish(app, p);
                } else if (p.listener != null) p.listener.onFailed(p);
            });
        });
        return p;
    }

    /** Changes the picture on the screen thread and tells its screen. */
    private static void post(Picture p, Runnable change) {
        Net.MAIN.post(() -> {
            change.run();
            if (!p.stopped && p.listener != null) p.listener.onRead(p);
        });
    }

    /** False when it could not be read to its end. */
    private static boolean run(Context app, Picture p, int screen, boolean low) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = open(app, p.uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        if (o.outWidth <= 0 || o.outHeight <= 0) return false;
        int turn = (degrees(app, p.uri) + 90 * p.turns) % 360;
        int fullW = turn % 180 == 0 ? o.outWidth : o.outHeight, fullH = turn % 180 == 0 ? o.outHeight : o.outWidth;
        ScanPlan first = ScanPlan.of(fullW, fullH, low);
        BitmapRegionDecoder open = first.strips.size() > 1 ? decoder(app, p.uri) : null;
        // (tried with the first strip: some files say that they open in parts, and do not)
        Bitmap begin = open == null ? null : region(open, first, first.strips.get(0), fullW, fullH, turn);
        if (open != null && begin == null) open.recycle();
        BitmapRegionDecoder parts = begin == null ? null : open;
        // (a long picture of a kind that cannot be opened in parts)
        ScanPlan plan = first.strips.size() > 1 && parts == null ? ScanPlan.whole(fullW, fullH, low) : first;
        int n = plan.strips.size();
        post(p, () -> {
            p.w = plan.w;
            p.h = plan.h;
            p.strips = n;
            p.more = plan.more;
        });
        MlKitStart.ensure(app);
        TextRecognizer r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        Bitmap all = null;
        try {
            if (parts == null) {
                all = whole(app, p.uri, plan.sample, turn);
                if (all == null) return false;
            }
            int[] shown = ScanPlan.shown(plan.w, plan.h, screen, low);
            for (int i = 0; i < n; i++) {
                if (p.stopped) return false;
                int no = i + 1;
                int[] s = plan.strips.get(i), piece = plan.piece(i);
                Bitmap b = n == 1 ? all : parts != null ? i == 0 ? begin : region(parts, plan, s, fullW, fullH, turn)
                        : Bitmap.createBitmap(all, 0, (int) ((long) s[0] * all.getHeight() / plan.h), all.getWidth(),
                                Math.max(1, (int) ((long) (s[1] - s[0]) * all.getHeight() / plan.h)));
                if (b == null) return false;
                Tile tile = new Tile(n == 1 ? b : small(b, s, piece, plan.w, shown), piece[0], piece[1]);
                post(p, () -> p.tiles.add(tile));
                com.google.mlkit.vision.text.Text t;
                try {
                    t = Tasks.await(r.process(InputImage.fromBitmap(b, 0)), 30, TimeUnit.SECONDS);
                } catch (TimeoutException e) {
                    p.stuck = true;
                    throw e;
                }
                List<ScanPage.Line> lines = lines(t, plan.w / (float) b.getWidth(), (s[1] - s[0]) / (float) b.getHeight(), s[0]);
                if (n > 1 && b != all) b.recycle();
                post(p, () -> {
                    p.page.add(lines, s[0], s[1]);
                    p.page.joinHalves(p.lang, known(p.lang));
                    p.read = no;
                });
            }
            return true;
        } finally {
            r.close();
            if (parts != null) parts.recycle();
            if (begin != null && !p.stuck) begin.recycle();
            if (all != null && n > 1) all.recycle();
        }
    }

    /** Everything is read: its language (the word lists may still be loading, when the app was just started) and the words' levels. */
    private static void finish(Context app, Picture p) {
        String text = p.page.text();
        Store store = new Store(app);
        Map<Lang, String> mine = new HashMap<>();
        for (Lang l : new Lang[]{Lang.EN, Lang.DE}) mine.put(l, store.myLevel(l));
        Lexicon.load(app, null);
        THREAD.execute(() -> {
            Lexicon.await(20_000);
            Lang page = ScanLang.page(text, Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
            Lang guess = page != null ? page : Lexicon.guessLatin(text);
            boolean readable = page != null || ScanLang.readable(text, Lexicon.words(Lang.EN), Lexicon.words(Lang.DE));
            Net.MAIN.post(() -> {
                p.sure = page != null;
                p.readable = readable;
                p.lang = guess == null ? Lang.EN : guess;
                p.page.joinHalves(p.lang, known(p.lang));
                List<ScanText.Item> words = p.page.words();
                Map<Integer, String> blocks = new HashMap<>();
                int[] of = new int[words.size()];
                for (int i = 0; i < of.length; i++) {
                    int line = words.get(i).line;
                    of[i] = p.page.lines.get(line).block;
                    if (!blocks.containsKey(of[i])) blocks.put(of[i], p.page.blockText(line));
                }
                THREAD.execute(() -> {
                    Resolver r = Lexicon.resolver();
                    Map<Integer, Lang> in = new HashMap<>();
                    for (Map.Entry<Integer, String> e : blocks.entrySet()) in.put(e.getKey(), ScanLang.block(e.getValue(), p.lang, r));
                    Lang[] langs = new Lang[of.length];
                    boolean[] above = new boolean[of.length];
                    for (int i = 0; i < of.length; i++) {
                        if (p.stopped) return;
                        String w = words.get(i).word();
                        langs[i] = ScanLang.word(w, in.get(of[i]), r);
                        Levels lv = Lexicon.levels(langs[i]);
                        above[i] = lv != null && ScanText.aboveLevel(
                                lv.inText(w, langs[i], Lexicon.nouns(), r == null ? new ArrayList<>() : r.forms(w, langs[i])), mine.get(langs[i]));
                    }
                    post(p, () -> {
                        for (int i = 0; i < of.length; i++) {
                            words.get(i).lang = langs[i];
                            words.get(i).above = above[i];
                        }
                        p.done = true;
                    });
                });
            });
        });
    }

    /** The words of a language, or null while the lists are loading. */
    static Predicate<String> known(Lang l) {
        Words w = l == null ? null : Lexicon.words(l);
        return w == null ? null : w::known;
    }

    private static InputStream open(Context app, Uri uri) throws IOException {
        InputStream in = app.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("cannot open " + uri);
        return in;
    }

    /** How far the file's picture is turned: a phone held upright saves it lying down and notes that. */
    private static int degrees(Context app, Uri uri) {
        try (InputStream in = open(app, uri)) {
            int or = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            return or == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : or == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : or == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (IOException | RuntimeException e) {
            return 0;                                   // no rotation information
        }
    }

    @SuppressWarnings("deprecation")
    private static BitmapRegionDecoder decoder(Context app, Uri uri) {
        try (InputStream in = open(app, uri)) {
            return BitmapRegionDecoder.newInstance(in, false);
        } catch (IOException | RuntimeException e) {
            return null;                                // not of a kind that opens in parts (GIF)
        }
    }

    /** The whole picture, upright; smaller when it does not fit into memory. */
    private static Bitmap whole(Context app, Uri uri, int sample, int turn) throws IOException {
        for (int s = sample; ; s *= 2) {
            Bitmap b = null;
            try {
                BitmapFactory.Options d = new BitmapFactory.Options();
                d.inSampleSize = s;
                try (InputStream in = open(app, uri)) {
                    b = BitmapFactory.decodeStream(in, null, d);
                }
                return upright(b, turn);
            } catch (OutOfMemoryError e) {
                if (b != null) b.recycle();
                if (s >= sample * 4) throw e;
            }
        }
    }

    /** One strip, upright; null when the file cannot be opened there. */
    private static Bitmap region(BitmapRegionDecoder parts, ScanPlan plan, int[] strip, int fullW, int fullH, int turn) {
        int s = plan.sample;
        int[] f = ScanPlan.inFile(new int[]{0, strip[0] * s, fullW, Math.min(fullH, strip[1] * s)}, fullW, fullH, turn);
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = s;
        try {
            return upright(parts.decodeRegion(new Rect(f[0], f[1], f[2], f[3]), d), turn);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private static Bitmap upright(Bitmap b, int turn) {
        if (b == null || turn == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(turn);
        Bitmap up = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        if (up != b) b.recycle();
        return up;
    }

    /** The part {@code piece} of a strip, as large as the screen shows it ({@code shown}: see {@link ScanPlan#shown}). */
    private static Bitmap small(Bitmap b, int[] strip, int[] piece, int planW, int[] shown) {
        float k = b.getHeight() / (float) (strip[1] - strip[0]);
        Rect from = new Rect(0, Math.round((piece[0] - strip[0]) * k), b.getWidth(), Math.round((piece[1] - strip[0]) * k));
        int h = Math.max(1, Math.round((piece[1] - piece[0]) * (float) shown[0] / planW));
        Bitmap out = Bitmap.createBitmap(shown[0], h, shown[1] == 2 ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(0xFFFFFFFF);                       // (a picture with see-through parts)
        c.drawBitmap(b, from, new Rect(0, 0, shown[0], h), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    /** The recognised lines, their places in the whole picture ({@code kx}, {@code ky}: picture to bitmap; {@code top}: the strip's). */
    private static List<ScanPage.Line> lines(com.google.mlkit.vision.text.Text t, float kx, float ky, int top) {
        List<ScanPage.Line> out = new ArrayList<>();
        int block = 0;
        for (com.google.mlkit.vision.text.Text.TextBlock b : t.getTextBlocks()) {
            for (com.google.mlkit.vision.text.Text.Line l : b.getLines()) {
                List<ScanText.Item> words = new ArrayList<>();
                Rect at = l.getBoundingBox();
                for (com.google.mlkit.vision.text.Text.Element e : l.getElements()) {
                    Rect r = e.getBoundingBox();
                    if (r == null) continue;
                    words.add(new ScanText.Item(e.getText(), Math.round(r.left * kx), top + Math.round(r.top * ky),
                            Math.round(r.right * kx), top + Math.round(r.bottom * ky)));
                    if (at == null) at = new Rect(r);
                }
                if (at == null) at = b.getBoundingBox() != null ? b.getBoundingBox() : new Rect();
                ScanPage.Line line = new ScanPage.Line(l.getText(), Math.round(at.left * kx), top + Math.round(at.top * ky),
                        Math.round(at.right * kx), top + Math.round(at.bottom * ky), block);
                line.words.addAll(words);
                out.add(line);
            }
            block++;
        }
        return out;
    }
}
