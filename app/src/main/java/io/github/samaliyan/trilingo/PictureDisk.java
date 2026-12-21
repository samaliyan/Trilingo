package io.github.samaliyan.trilingo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The word pictures kept on the phone, apart from the HTTP cache (which keeps a picture only when its server
 * allows it, and shares its room with the dictionaries' answers): each downloaded picture as a file in the
 * cache folder's "pictures" folder, named by a hash of its address ({@link PictureFiles#name}), so a picture
 * seen once is not downloaded again. At most {@link PictureFiles#MAX_BYTES}: then the least recently used go
 * ({@link PictureFiles#toDelete}); Android may also delete the folder when space runs low. Clear history deletes
 * it ({@link #clear}). Everything here is disk work: off the main thread, except {@link #clear}, which only starts
 * it.
 */
final class PictureDisk {
    private PictureDisk() {
    }

    static final String DIR = "pictures";

    /** Raised by {@link #clear}: a write of a picture downloaded before it is dropped. Any thread. */
    private static final AtomicInteger GEN = new AtomicInteger();
    /** Held while files are written, trimmed or deleted. */
    private static final Object LOCK = new Object();
    /** Whether a trim is planned: one for the writes made until it runs. */
    private static final AtomicBoolean TRIM_PLANNED = new AtomicBoolean();

    /** The count {@link #clear} raises: taken before a download, given to {@link #write}. Any thread. */
    static int generation() {
        return GEN.get();
    }

    private static File dir() {
        Context c = TrilingoApp.context();
        return c == null ? null : new File(c.getCacheDir(), DIR);
    }

    /**
     * The kept picture of {@code url}, scaled to about {@code maxPx} on its longer side; null when none is kept
     * (or it is damaged: then it is deleted). Marks it as just used. Off the main thread.
     */
    static Bitmap read(String url, int maxPx) {
        File d = dir();
        if (d == null) return null;
        File f = new File(d, PictureFiles.name(url));
        if (!f.isFile()) return null;
        Bitmap b = decode(f, maxPx);
        if (b == null) {
            synchronized (LOCK) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
            return null;
        }
        //noinspection ResultOfMethodCallIgnored
        f.setLastModified(System.currentTimeMillis());       // the least recently used go first
        return b;
    }

    private static Bitmap decode(File f, int maxPx) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= maxPx) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    /**
     * Keeps the picture of {@code url}: its own {@code bytes} when small, else the {@code scaled} bitmap made at
     * most about {@code maxPx} on its longer side (JPEG, or PNG when it has see-through parts; the bitmap itself
     * is not changed); not when Clear history came since {@code gen} was taken. Written to a temporary file, then
     * renamed. Plans a trim of the folder. Off the main thread.
     */
    static void write(String url, byte[] bytes, Bitmap scaled, int gen, int maxPx) {
        File d = dir();
        if (d == null || gen != GEN.get()) return;
        byte[] data = bytes;
        if (data.length > PictureFiles.KEEP_ORIGINAL) {
            // a big original is decoded at up to twice maxPx: smaller first, so a PNG stays under MAX_FILE
            int[] size = PictureFiles.fit(scaled.getWidth(), scaled.getHeight(), maxPx);
            Bitmap small = size == null ? scaled : Bitmap.createScaledBitmap(scaled, size[0], size[1], true);
            try {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                boolean png = small.hasAlpha();
                if (!small.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 85, out)) return;
                data = out.toByteArray();
            } finally {
                if (small != scaled) small.recycle();
            }
        }
        if (data.length == 0 || data.length > PictureFiles.MAX_FILE) return;
        String name = PictureFiles.name(url);
        synchronized (LOCK) {
            if (gen != GEN.get()) return;                     // Clear history came while downloading
            if (!d.isDirectory() && !d.mkdirs()) return;
            File tmp = new File(d, name + "." + Thread.currentThread().getId() + PictureFiles.TEMP);
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(data);
            } catch (IOException e) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return;
            }
            if (!tmp.renameTo(new File(d, name))) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return;
            }
        }
        if (TRIM_PLANNED.compareAndSet(false, true)) Net.POOL.execute(PictureDisk::trim);
    }

    /** Deletes the least recently used pictures when the folder is too big, and temporary files left behind. */
    private static void trim() {
        TRIM_PLANNED.set(false);
        File d = dir();
        if (d == null) return;
        synchronized (LOCK) {
            File[] all = d.listFiles();
            if (all == null) return;
            long now = System.currentTimeMillis();
            List<PictureFiles.Info> files = new ArrayList<>();
            for (File f : all) {
                String n = f.getName();
                if (n.endsWith(PictureFiles.TEMP)) {
                    // left by a write that was stopped (the app ended): not one being written now (under LOCK)
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                } else if (n.endsWith(PictureFiles.END)) {
                    files.add(new PictureFiles.Info(n, f.length(), Math.min(f.lastModified(), now)));
                }
            }
            for (String n : PictureFiles.toDelete(files, PictureFiles.MAX_BYTES, PictureFiles.TRIM_TO)) {
                //noinspection ResultOfMethodCallIgnored
                new File(d, n).delete();
            }
        }
    }

    /** Deletes every kept picture (Clear history): in the background; a write under way is dropped. Any thread. */
    static void clear() {
        GEN.incrementAndGet();
        Net.POOL.execute(() -> {
            File d = dir();
            if (d == null) return;
            synchronized (LOCK) {
                File[] all = d.listFiles();
                if (all != null) for (File f : all) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
                //noinspection ResultOfMethodCallIgnored
                d.delete();
            }
        });
    }
}
