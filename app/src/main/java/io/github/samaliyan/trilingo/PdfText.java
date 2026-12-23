package io.github.samaliyan.trilingo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text.Line;
import com.google.mlkit.vision.text.Text.TextBlock;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/**
 * A PDF's text: each page drawn as a picture and read with text recognition (on the phone; works for scanned pages
 * too). Blocks become paragraphs; a word cut at a line's end (Ver-/kehr) is joined again.
 */
final class PdfText {
    /** Pages read at a time (text recognition takes about a second a page); the next ones when the learner gets there. */
    static final int STEP = 60;

    String text = "";
    /** The pages read: from (counted from 0), up to; all of the PDF's, and how many could not be read. */
    int from, to, pages, lost;

    interface Progress {
        /** Page {@code page} (counted from 1) is being read; {@code last}: the last one of this time. */
        void page(int page, int last, int pages);
    }

    /** Not on the main thread. {@code wanted}: false when nobody waits for it any more. */
    static PdfText read(Context c, File file, int from, BooleanSupplier wanted, Progress progress) throws IOException {
        MlKitStart.ensure(c);
        TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        PdfText r = new PdfText();
        List<List<String>> out = new ArrayList<>();
        int letters = 0;
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer pdf = new PdfRenderer(fd)) {
            r.pages = pdf.getPageCount();
            r.from = r.to = Math.min(from, r.pages);
            int last = Math.min(r.pages, r.from + STEP);
            while (r.to < last && letters <= Reading.MAX_CHARS * 9 / 10) {
                if (!wanted.getAsBoolean()) throw new IOException("not waited for any more");
                progress.page(r.to + 1, last, r.pages);
                // one page that cannot be drawn or read is left out, not the whole PDF; when none of the first three
                // can, the others cannot either
                try {
                    List<String> blocks = page(rec, pdf, r.to);
                    out.add(blocks);
                    for (String b : blocks) letters += b.length() + 2;
                } catch (Exception | OutOfMemoryError e) {
                    if (e instanceof InterruptedException) throw new IOException(e);
                    r.lost++;
                    if (r.lost == 3 && r.to == r.from + 2) throw new IOException("no page could be read", e);
                }
                r.to++;
            }
        } catch (SecurityException | IllegalStateException | IllegalArgumentException e) {
            throw new IOException(e);
        } finally {
            rec.close();
        }
        r.text = Reading.pdfText(out);
        return r;
    }

    private static List<String> page(TextRecognizer rec, PdfRenderer pdf, int p) throws Exception {
        Bitmap bmp;
        try (PdfRenderer.Page pg = pdf.openPage(p)) {
            int w = 1600, h = Math.max(1, Math.round(w * (float) pg.getHeight() / Math.max(1, pg.getWidth())));
            if (h > 4000) {
                h = 4000;
                w = Math.max(1, Math.round(h * (float) pg.getWidth() / Math.max(1, pg.getHeight())));
            }
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            bmp.eraseColor(Color.WHITE);
            pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        }
        com.google.mlkit.vision.text.Text text;
        boolean read = true;
        try {
            text = Tasks.await(rec.process(InputImage.fromBitmap(bmp, 0)), 30, TimeUnit.SECONDS);
        } catch (TimeoutException | InterruptedException e) {
            read = false;                                    // the recogniser may still look at the picture
            throw e;
        } finally {
            if (read) bmp.recycle();
        }
        List<String> out = new ArrayList<>();
        if (text != null) for (TextBlock block : text.getTextBlocks()) {
            List<String> lines = new ArrayList<>();
            for (Line ln : block.getLines()) lines.add(ln.getText());
            out.add(Reading.joinLines(lines));
        }
        return out;
    }
}
