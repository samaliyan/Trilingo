package io.github.samaliyan.trilingo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.Spannable;
import android.text.Spanned;
import android.text.style.LineBackgroundSpan;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The marks of a text to read: a line under each new word and dots under each word being learned, both on a soft ground, and
 * the sentence being read aloud; or of a sentence said ({@link #said}). One span draws them all: a page has hundreds of words, and a span for each is slow.
 */
final class TextMarks implements LineBackgroundSpan {
    private final TextView view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float ascent, descent, corner, thin, dot, gap;
    /** The colours of the marks (also of the Reader's bar and legend), and of the grounds under the words. */
    final int fresh, learning;
    private final int freshSoft, learningSoft, highlight;
    /** {start, end, 1 for a word being learned}, in their order. */
    private final List<int[]> words = new ArrayList<>();
    private int[] read;

    // where the words of each line are, as long as the lines stay
    private Layout layout;
    private int width;
    private float[][] places = {};

    /** On {@code view}, whose text is set (as a {@link Spannable}). */
    TextMarks(TextView view, Ui ui) {
        this(view, ui, true);
    }

    /** The marks of a sentence said: a line under a word not understood, dots under one nearly understood; no grounds. */
    static TextMarks said(TextView view, Ui ui) {
        return new TextMarks(view, ui, false);
    }

    private TextMarks(TextView view, Ui ui, boolean toRead) {
        this.view = view;
        learningSoft = !toRead ? 0 : ui.dark ? 0xFF4A3B12 : 0xFFFCEFC0;
        freshSoft = toRead ? ui.accentSoft : 0;
        highlight = ui.highlight;
        fresh = toRead ? WordMarks.quiet(ui.accent, ui.bg, ui.surface, freshSoft, highlight) : ui.danger;
        learning = toRead ? WordMarks.quiet(ui.almost(), ui.bg, ui.surface, learningSoft, highlight) : ui.almost();
        Paint.FontMetrics m = view.getPaint().getFontMetrics();
        ascent = m.ascent;
        descent = m.descent;
        corner = ui.dp(3);
        thin = ui.dp(1.5f);
        dot = ui.dp(2);
        gap = ui.dp(2.5f);
        Spannable s = (Spannable) view.getText();
        s.setSpan(this, 0, s.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
    }

    /** Marks a word: they come in their order. */
    void word(int start, int end, boolean isLearning) {
        words.add(new int[]{start, end, isLearning ? 1 : 0});
    }

    /** The sentence read aloud ({start, end}; null: none). */
    void read(int[] range) {
        read = range;
        view.invalidate();
    }

    @Override public void drawBackground(Canvas c, Paint p, int left, int right, int top, int baseline, int bottom, CharSequence text, int start, int end, int line) {
        Layout l = view.getLayout();
        if (l == null) return;
        if (l != layout || l.getWidth() != width || l.getLineCount() != places.length) {
            layout = l;
            width = l.getWidth();
            places = new float[l.getLineCount()][];
        }
        if (line >= places.length) return;
        if (places[line] == null) places[line] = places(l, text, start, end);
        float from = 0, to = 0;
        if (read != null && read[0] < end && read[1] > start) {
            from = read[0] <= start ? l.getLineLeft(line) : l.getPrimaryHorizontal(read[0]);
            to = read[1] >= end ? l.getLineRight(line) : l.getPrimaryHorizontal(read[1]);
            paint.setColor(highlight);
            c.drawRect(from, top, to, bottom, paint);
        }
        float y = Math.min(baseline + descent + thin, bottom - dot / 2);
        float[] at = places[line];
        for (int i = 0; i < at.length; i += 3) {
            float a = at[i], b = at[i + 1];
            boolean dots = at[i + 2] > 0;
            if (a < from || b > to) {                               // (the sentence being read has its own ground)
                paint.setColor(dots ? learningSoft : freshSoft);
                box.set(a, baseline + ascent, b, baseline + descent);
                c.drawRoundRect(box, corner, corner, paint);
            }
            paint.setColor(dots ? learning : fresh);
            if (dots) {
                float[] d = WordMarks.dots(a, b, dot, gap);
                for (int k = 0; k < d.length; k += 2) c.drawRect(d[k], y - dot / 2, d[k + 1], y + dot / 2, paint);
            } else c.drawRect(a, y - thin / 2, b, y + thin / 2, paint);
        }
    }

    /** Left, right and kind of the marked words of a line. */
    private float[] places(Layout l, CharSequence text, int start, int end) {
        int lo = 0, hi = words.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (words.get(mid)[1] <= start) lo = mid + 1;
            else hi = mid;
        }
        int n = lo;
        while (n < words.size() && words.get(n)[0] < end) n++;
        float[] out = new float[3 * (n - lo)];
        for (int i = lo; i < n; i++) {
            int[] w = words.get(i);
            int a = Math.max(start, w[0]), b = Math.min(end, w[1]), k = 3 * (i - lo);
            out[k] = l.getPrimaryHorizontal(a);
            out[k + 1] = out[k] + view.getPaint().measureText(text, a, b);
            out[k + 2] = w[2];
        }
        return out;
    }

    /**
     * A bar beside the lines being read aloud: their soft ground alone is hard to see. It is the ground of a box around the
     * text that reaches {@link #ROOM} into the page's margin ({@link #inBox}).
     */
    static final class Bar extends Drawable {
        private static final int ROOM = 8;
        private final TextView view;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float wide;
        private int[] read;

        private Bar(TextView view, Ui ui) {
            this.view = view;
            paint.setColor(ui.accent);
            wide = ui.dp(3);
        }

        /** Gives the bar room at the left of {@code text}: {@code box}, upright, stands on the page with it in it; the text stays where it was. */
        static Bar inBox(android.widget.LinearLayout box, TextView text, Ui ui, android.widget.LinearLayout.LayoutParams p) {
            Bar b = new Bar(text, ui);
            box.setBackground(b);
            box.setPadding(ui.dp(ROOM), 0, 0, 0);
            p.leftMargin -= ui.dp(ROOM);
            return b;
        }

        /** Beside the lines of {@code range} ({start, end}; null: no bar). */
        void read(int[] range) {
            read = range;
            invalidateSelf();
        }

        @Override public void draw(Canvas c) {
            Layout l = view.getLayout();
            if (read == null || l == null || read[1] > l.getText().length()) return;
            float y = view.getTop() + view.getTotalPaddingTop();
            box.set(0, y + l.getLineTop(l.getLineForOffset(read[0])), wide, y + l.getLineBottom(l.getLineForOffset(Math.max(read[0], read[1] - 1))));
            c.drawRoundRect(box, wide / 2, wide / 2, paint);
        }

        private final RectF box = new RectF();

        @Override public void setAlpha(int alpha) { }

        @Override public void setColorFilter(ColorFilter f) { }

        @SuppressWarnings("deprecation")
        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
