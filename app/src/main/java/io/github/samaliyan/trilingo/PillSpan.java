package io.github.samaliyan.trilingo;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.style.ReplacementSpan;

/**
 * A short piece of a text on a rounded ground of its own: der, die, das in their colours on white, on the
 * word-of-the-day card (their blue, red and green cannot be read on its strong colour).
 */
final class PillSpan extends ReplacementSpan {
    private final int ground, color;
    private final float pad;
    private final RectF box = new RectF();

    PillSpan(int ground, int color, float padPx) {
        this.ground = ground;
        this.color = color;
        this.pad = padPx;
    }

    @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
        if (fm != null) paint.getFontMetricsInt(fm);
        return Math.round(paint.measureText(text, start, end) + 2 * pad);
    }

    @Override public void draw(Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
        Paint p = new Paint(paint);
        Paint.FontMetrics fm = p.getFontMetrics();
        box.set(x, y + fm.ascent * 0.98f, x + p.measureText(text, start, end) + 2 * pad, y + fm.descent);
        float r = box.height() * 0.28f;
        p.setColor(ground);
        c.drawRoundRect(box, r, r, p);
        p.setColor(color);
        c.drawText(text, start, end, x + pad, y, p);
    }
}
