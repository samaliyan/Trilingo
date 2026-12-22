package io.github.samaliyan.trilingo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * The background of the word-of-the-day card: one strong colour ({@link DayColors}) with a faint round of light at its
 * end, and, once one has been found for the day's word ({@link #setPicture}), the word's own picture at that end. A
 * photo fills it and fades into the card's colour towards the text; a drawing (a pictogram on white) is shown whole on
 * a white tile beside the text. No picture of another word is ever shown in its place. Its outline has the card's
 * rounded corners, so the card clips to them.
 */
final class DayPicture extends Drawable {
    /** Where a photo starts, and where the text column ends (the card gives the text 64% of its width). */
    private static final float PHOTO_FROM = 0.5f, TEXT_TO = 0.66f;

    private final int from, to;
    private final float radius;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    /** The colour and the fade, made again only when the size changes (not on each frame of a touch ripple). */
    private Shader ground, fade;
    private int alpha = 255;
    /** Where a drawing's tile may start: under the card's header (its star). */
    private float topPx;
    private Bitmap picture;
    private boolean drawing;

    /** {@code from}, {@code to}: the card's colour, a photo fades into the first; {@code radiusPx}: the card's corners. */
    DayPicture(int from, int to, float radiusPx) {
        this.from = from;
        this.to = to;
        this.radius = radiusPx;
    }

    /** The card's rounded shape: the view clips to it (and its shadow, if any, follows it). */
    @Override public void getOutline(android.graphics.Outline o) {
        o.setRoundRect(getBounds(), radius);
        o.setAlpha(1f);
    }

    @Override protected void onBoundsChange(Rect b) {
        float w = b.width(), h = b.height();
        ground = new LinearGradient(0, 0, Math.max(1, w), Math.max(1, h), from, to, Shader.TileMode.CLAMP);
        int solid = from & 0x00FFFFFF;
        // fully opaque up to where a photo starts (its edge never shows), clear near the card's end
        fade = new LinearGradient(0, 0, Math.max(1, w), 0,
                new int[]{from, from, solid | DayColors.OVER_PHOTO << 24, solid},
                new float[]{0f, PHOTO_FROM, TEXT_TO, 0.9f}, Shader.TileMode.CLAMP);
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float w = b.width(), h = b.height();
        if (w <= 0 || h <= 0 || ground == null) return;
        c.save();
        c.translate(b.left, b.top);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        paint.setShader(ground);
        c.drawRect(0, 0, w, h, paint);
        boolean shown = picture != null && !picture.isRecycled() && picture.getWidth() > 0 && picture.getHeight() > 0;
        if (shown && !drawing) {
            photo(c, w, h);
            paint.setShader(fade);
            c.drawRect(0, 0, w, h, paint);
        }
        paint.setShader(null);
        if (!shown) {
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha(alpha * 18 / 255);
            c.drawCircle(w * 0.86f, w * 0.12f, w * 0.31f, paint);
        }
        if (shown && drawing) tile(c, w, h);
        c.restore();
    }

    /** A drawing's tile starts no higher than {@code px} from the card's top (below its header). */
    void setTop(float px) {
        topPx = Math.max(0, px);
        invalidateSelf();
    }

    /** Shows {@code b}, the word's picture (null: none); {@code drawing}: a pictogram, shown whole. */
    void setPicture(Bitmap b, boolean drawing) {
        picture = b;
        this.drawing = drawing;
        invalidateSelf();
    }

    /** A photo over the card's end, cut to fill it. */
    private void photo(Canvas c, float w, float h) {
        float left = w * PHOTO_FROM, rw = w - left;
        float bw = picture.getWidth(), bh = picture.getHeight();
        float f = Math.max(rw / bw, h / bh);
        float dw = bw * f, dh = bh * f;
        rect.set(left + (rw - dw) / 2f, (h - dh) / 2f, left + (rw + dw) / 2f, (h + dh) / 2f);
        bitmapPaint.setAlpha(alpha);
        c.save();
        c.clipRect(left, 0, w, h);
        c.drawBitmap(picture, null, rect, bitmapPaint);
        c.restore();
    }

    /** A drawing whole on a white tile at the card's end, never under the text. */
    private void tile(Canvas c, float w, float h) {
        float room = w * (1 - TEXT_TO);
        float free = Math.max(1, h - topPx);
        float side = Math.min(free * 0.9f, room * 0.88f), m = room * 0.06f;
        float top = topPx + (free - side) / 2f;
        rect.set(w - m - side, top, w - m, top + side);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        c.drawRoundRect(rect, side * 0.12f, side * 0.12f, paint);
        float in = side * 0.08f, box = side - 2 * in;
        float bw = picture.getWidth(), bh = picture.getHeight();
        float f = Math.min(box / bw, box / bh);
        float dw = bw * f, dh = bh * f;
        float x = rect.left + in + (box - dw) / 2f, y = rect.top + in + (box - dh) / 2f;
        rect.set(x, y, x + dw, y + dh);
        bitmapPaint.setAlpha(alpha);
        c.drawBitmap(picture, null, rect, bitmapPaint);
    }

    @Override public void setAlpha(int a) {
        alpha = a;
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
        bitmapPaint.setColorFilter(cf);
        invalidateSelf();
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
