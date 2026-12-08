package io.github.samaliyan.trilingo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/**
 * Small drawings of the grammar path: the badges on a lesson's circle (a tick, a clock for a review due), the
 * flame of the grammar streak, a medal for a finished level and the three dots of the menu. Drawn on a 24×24
 * grid like {@link Icons}.
 */
final class GrammarBadge extends Drawable {
    enum Kind { TICK, CLOCK, FLAME, MEDAL, DOTS }

    private final Kind kind;
    /** The disc behind the drawing (0: none) and its ring (0: none). */
    private final int disc, ring;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            back = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private GrammarBadge(Kind kind, int color, int disc, int ring) {
        this.kind = kind;
        this.disc = disc;
        this.ring = ring;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(color);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
    }

    /** A drawing in {@code color}. */
    static Drawable of(Kind kind, int color) {
        return new GrammarBadge(kind, color, 0, 0);
    }

    /** A drawing in {@code color} on a round disc {@code disc} with a ring {@code ring} (the badge of a circle). */
    static Drawable badge(Kind kind, int color, int disc, int ring) {
        return new GrammarBadge(kind, color, disc, ring);
    }

    @Override public void draw(Canvas c) {
        float w = getBounds().width(), h = getBounds().height();
        float s = Math.min(w, h) / 24f;
        c.save();
        c.translate(getBounds().left + (w - 24 * s) / 2f, getBounds().top + (h - 24 * s) / 2f);
        c.scale(s, s);
        if (disc != 0) {
            Paint p = back;
            p.setStyle(Paint.Style.FILL);
            p.setColor(disc);
            c.drawCircle(12, 12, 12, p);
            if (ring != 0) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f);
                p.setColor(ring);
                c.drawCircle(12, 12, 10.8f, p);
            }
            c.translate(12, 12);
            c.scale(0.62f, 0.62f);
            c.translate(-12, -12);
        }
        stroke.setStrokeWidth(disc != 0 ? 3f : 2f);
        path.reset();
        switch (kind) {
            case TICK:
                path.moveTo(4.5f, 12.5f);
                path.lineTo(9.5f, 17.5f);
                path.lineTo(19.5f, 7);
                c.drawPath(path, stroke);
                break;
            case CLOCK:
                c.drawCircle(12, 12, 8.5f, stroke);
                path.moveTo(12, 7.5f);
                path.lineTo(12, 12);
                path.lineTo(15.5f, 14);
                c.drawPath(path, stroke);
                break;
            case FLAME:
                path.moveTo(12, 2.5f);
                path.cubicTo(13, 7, 19, 9, 19, 14.5f);
                path.cubicTo(19, 18.5f, 15.9f, 21.5f, 12, 21.5f);
                path.cubicTo(8.1f, 21.5f, 5, 18.5f, 5, 14.5f);
                path.cubicTo(5, 11.5f, 7, 9.5f, 8.5f, 8.5f);
                path.cubicTo(8.5f, 11, 9.5f, 12.5f, 11, 13);
                path.cubicTo(10.5f, 9, 11, 5.5f, 12, 2.5f);
                path.close();
                c.drawPath(path, fill);
                break;
            case MEDAL:
                path.moveTo(8, 2.5f);
                path.lineTo(10.5f, 9);
                path.moveTo(16, 2.5f);
                path.lineTo(13.5f, 9);
                c.drawPath(path, stroke);
                c.drawCircle(12, 15, 6.5f, stroke);
                c.drawCircle(12, 15, 2.6f, fill);
                break;
            case DOTS:
                c.drawCircle(12, 5.5f, 2f, fill);
                c.drawCircle(12, 12, 2f, fill);
                c.drawCircle(12, 18.5f, 2f, fill);
                break;
        }
        c.restore();
    }

    @Override public void setAlpha(int alpha) {
        stroke.setAlpha(alpha);
        fill.setAlpha(alpha);
    }

    @Override public void setColorFilter(ColorFilter cf) {
        stroke.setColorFilter(cf);
        fill.setColorFilter(cf);
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
