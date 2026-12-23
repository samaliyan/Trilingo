package io.github.samaliyan.trilingo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.http.HttpResponseCache;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Small network helper for the dictionary, picture and grammar-check services: background threads,
 * a disk cache for answers and pictures (so a word seen once loads instantly and works offline), and
 * a memory cache for decoded pictures.
 */
final class Net {
    private Net() { }

    static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "net");
        t.setDaemon(true);
        return t;
    });
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int TIMEOUT = 12_000;

    private static final LruCache<String, Bitmap> IMAGES = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };

    /**
     * Whether {@link #init} finished in this process, and whether its last try to set up the disk cache failed
     * (then a request does not try again, see {@link #open}).
     */
    private static volatile boolean initDone, installFailed;

    /**
     * Turns on the HTTP disk cache once per process, and starts reading the kept word pictures
     * ({@link WordPicture#preload}). Disk work: off the main thread ({@link #start}). Synchronized: a request
     * made while the cache is being set up waits for it ({@link #open}).
     */
    static synchronized void init(Context c) {
        try {
            WordPicture.preload(c);
            if (HttpResponseCache.getInstalled() != null) return;
            try {
                HttpResponseCache.install(new File(c.getApplicationContext().getCacheDir(), "http"), 30L * 1024 * 1024);
                installFailed = false;
            } catch (IOException | RuntimeException ignored) {
                installFailed = true;                // works without the cache
            }
        } finally {
            initDone = true;                         // only once the cache was set up (or could not be)
        }
    }

    /**
     * {@link #init} in the background: for every screen that loads pictures or meanings, so the disk cache is
     * there also when Android opens the app again straight on that screen (after it ended the process).
     */
    static void start(Context c) {
        Context app = c.getApplicationContext();
        POOL.execute(() -> init(app));
    }

    /**
     * Empties the HTTP disk cache, which holds the looked-up words' requests and answers, forgets which picture
     * each word seen got ({@link WordPicture#forget}) and deletes the kept pictures ({@link PictureDisk#clear},
     * and those in memory), the recordings and the list of words to ask again ({@link Store#forgetStale}): with "Clear history" no trace of past lookups stays on the phone. Main thread; the
     * files are deleted off it, the cache is set up again.
     */
    static void clearCache() {
        WordPicture.forget();
        PictureDisk.clear();
        IMAGES.evictAll();
        android.content.Context app = TrilingoApp.context();
        if (app != null) new Store(app).forgetStale();
        OnPhone.forget();
        LongText.forget();
        Engine.forget();
        POOL.execute(() -> {
            if (app != null) Voice.clearSounds(app.getCacheDir());
            synchronized (Net.class) {
                HttpResponseCache cache = HttpResponseCache.getInstalled();
                if (cache == null) return;
                try {
                    cache.delete();                 // also uninstalls it
                } catch (IOException ignored) {
                    // nothing more to do: the files go when Android clears the cache folder
                }
                android.content.Context c = TrilingoApp.context();
                if (c != null) init(c);
            }
        });
    }

    interface Done<T> {
        void done(T result, Exception error);
    }

    /**
     * The meaning (text) searches of looked-up words: their own threads, so many words looked up quickly
     * (each search may wait on slow sources) do not hold up translations and the rest of the app.
     */
    /**
     * Writes word pictures to the phone ({@link PictureDisk#write}) one at a time, apart from the network threads;
     * at most a few wait (each holds its picture's bytes), the rest are not kept and are downloaded again later.
     */
    private static final ExecutorService WRITES = new java.util.concurrent.ThreadPoolExecutor(1, 1, 0L,
            java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.ArrayBlockingQueue<>(6), r -> {
                Thread t = new Thread(r, "picture-write");
                t.setDaemon(true);
                return t;
            }, new java.util.concurrent.ThreadPoolExecutor.DiscardPolicy());

    static final ExecutorService MEANINGS = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "meaning");
        t.setDaemon(true);
        return t;
    });

    /**
     * The picture searches of looked-up words, apart from {@link #MEANINGS}: a slow picture search never makes
     * the text of a newly looked-up word wait.
     */
    static final ExecutorService PICTURES = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "picture");
        t.setDaemon(true);
        return t;
    });

    /** Runs {@code job} in the background and gives its result (or error) on the main thread. */
    static <T> void run(java.util.concurrent.Callable<T> job, Done<T> done) {
        run(POOL, null, job, done);
    }

    /**
     * Runs {@code job} on {@code pool}. When {@code wanted} (may be null) says no as the job's turn comes (the
     * user has looked up another word meanwhile), the job is not run: {@code done} gets a
     * {@link java.util.concurrent.CancellationException} instead, so no network work is spent on it.
     */
    static <T> void run(ExecutorService pool, java.util.function.BooleanSupplier wanted, java.util.concurrent.Callable<T> job,
                        Done<T> done) {
        pool.execute(() -> {
            T r = null;
            Exception err = null;
            try {
                if (wanted != null && !wanted.getAsBoolean()) throw new java.util.concurrent.CancellationException("not shown any more");
                r = job.call();
            } catch (Exception e) {
                err = e;
            }
            final T fr = r;
            final Exception fe = err;
            MAIN.post(() -> done.done(fr, fe));
        });
    }

    private static HttpURLConnection open(String url) throws IOException {
        // a screen that did not call init, a request while init (or Clear history's new cache) is under way:
        // the disk cache is set up first (init is synchronized, so this waits for one being set up)
        if (!initDone || HttpResponseCache.getInstalled() == null && !installFailed) {
            Context app = TrilingoApp.context();
            if (app != null) init(app);
        }
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(TIMEOUT);
        c.setReadTimeout(TIMEOUT);
        c.setRequestProperty("User-Agent", Meaning.UA);
        c.setInstanceFollowRedirects(true);
        c.setUseCaches(true);
        return c;
    }

    /**
     * GET as bytes, following redirects from one protocol to the other too (http ↔ https, which
     * HttpURLConnection does not); a link without a protocol (//host/…) as https. At most {@code max} bytes.
     */
    static byte[] bytes(String url, int max) throws IOException {
        return bytes(url, max, null);
    }

    /** As {@link #bytes(String, int)}, each place (also after a redirect) first allowed by {@code hostOk}. */
    static byte[] bytes(String url, int max, java.util.function.Predicate<String> hostOk) throws IOException {
        return page(url, max, hostOk).bytes;
    }

    /** What a server sent: the bytes, and its Content-Type header (null: none), which may name the charset. */
    static final class Body {
        final byte[] bytes;
        final String type;

        Body(byte[] bytes, String type) {
            this.bytes = bytes;
            this.type = type;
        }
    }

    /** As {@link #bytes(String, int, java.util.function.Predicate)}, with the answer's Content-Type. */
    static Body page(String url, int max, java.util.function.Predicate<String> hostOk) throws IOException {
        String u = url.startsWith("//") ? "https:" + url : url;
        for (int hop = 0; hop < 5; hop++) {
            if (hostOk != null && !hostOk.test(new URL(u).getHost())) throw new IOException("not a public host");
            HttpURLConnection c = open(u);
            c.setInstanceFollowRedirects(false);
            try {
                int code = c.getResponseCode();
                if (code / 100 == 3) {
                    String to = c.getHeaderField("Location");
                    if (to == null || to.isEmpty()) throw new IOException("HTTP " + code + " without a place");
                    u = new URL(new URL(u), to).toString();
                    continue;
                }
                if (code / 100 != 2) throw new IOException("HTTP " + code);
                byte[] b = read(c.getInputStream());
                if (b.length > max) throw new TooBig();
                if (b.length == 0) throw new IOException("size 0");
                return new Body(b, c.getContentType());
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }

    /** GET as text; "" for a missing page (404). */
    static String get(String url) throws IOException {
        HttpURLConnection c = open(url);
        try {
            int code = c.getResponseCode();
            if (code == 404) return "";
            if (code / 100 != 2) throw new IOException("HTTP " + code);
            return new String(read(c.getInputStream()), StandardCharsets.UTF_8);
        } catch (FileNotFoundException e) {
            return "";
        } finally {
            c.disconnect();
        }
    }

    /** POST form data as text. */
    static String post(String url, String form) throws IOException {
        HttpURLConnection c = open(url);
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setUseCaches(false);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            try (OutputStream o = c.getOutputStream()) {
                o.write(form.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            if (code / 100 != 2) throw new IOException("HTTP " + code);
            return new String(read(c.getInputStream()), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    /**
     * A picture scaled down to about {@code maxPx} on its longer side: from memory, else from the pictures kept
     * on the phone ({@link PictureDisk}), else downloaded (then kept in both). Off the main thread.
     */
    static Bitmap bitmap(String url, int maxPx) throws IOException {
        Bitmap cached = IMAGES.get(url);
        if (cached != null) return cached;
        Bitmap kept = PictureDisk.read(url, maxPx);
        if (kept != null) {
            IMAGES.put(url, kept);
            return kept;
        }
        int gen = PictureDisk.generation();
        byte[] data;
        HttpURLConnection c = open(url);
        try {
            int code = c.getResponseCode();
            if (code / 100 != 2) throw new IOException("HTTP " + code);
            data = read(c.getInputStream());
        } finally {
            c.disconnect();
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= maxPx) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) throw new IOException("not a picture");
        IMAGES.put(url, b);
        // kept on the phone in the background: the picture is shown without waiting, and a write that fails
        // only means it is downloaded again next time
        byte[] got = data;
        WRITES.execute(() -> {
            try {
                PictureDisk.write(url, got, b, gen, maxPx);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // not kept
            }
        });
        return b;
    }

    static Bitmap cachedBitmap(String url) {
        return IMAGES.get(url);
    }

    static final int MAX_READ = 12 * 1024 * 1024;

    /** More than the app loads from a link. */
    static final class TooBig extends IOException {
        private static final long serialVersionUID = 1;

        TooBig() {
            super("too big");
        }
    }

    private static byte[] read(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = i.read(buf)) > 0) {
                out.write(buf, 0, n);
                // a page or picture this big is not one the app can use (a huge original photo): stop
                if (out.size() > MAX_READ) throw new TooBig();
            }
            return out.toByteArray();
        }
    }
}
