package io.github.samaliyan.trilingo;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.style.ReplacementSpan;

/**
 * The learned word in a sentence on the word-of-the-day card: in the sentence's own colour with a line of another
 * colour under it (its article's), so that no language's colour stands on it. An underline of its own colour needs
 * Android 10.
 */
final class UnderSpan extends ReplacementSpan {
    private final int color;
    private final float thick;

    UnderSpan(int color, float thickPx) {
        this.color = color;
        this.thick = thickPx;
    }

    @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
        if (fm != null) paint.getFontMetricsInt(fm);
        return Math.round(paint.measureText(text, start, end));
    }

    @Override public void draw(Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
        c.drawText(text, start, end, x, y, paint);
        Paint p = new Paint(paint);
        p.setColor(color);
        float under = y + p.getFontMetrics().descent * 0.72f;
        c.drawRect(x, under, x + p.measureText(text, start, end), under + thick, p);
    }
}
