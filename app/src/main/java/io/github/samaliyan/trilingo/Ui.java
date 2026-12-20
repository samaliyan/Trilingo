package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.ImageButton;
import android.widget.TextView;

/**
 * Colours, sizes and small view factories shared by all screens. The whole UI is built in code
 * from these helpers so every screen looks the same and follows the light/dark choice.
 */
final class Ui {
    final Context ctx;
    final boolean dark;
    /** Text size factor chosen in Settings. */
    final float scale;
    final int bg, surface, text, sub, line, accent, accentSoft, onAccent, danger;
    /** The sentence being read aloud (a soft yellow), and right / done (green on a soft green). */
    final int highlight, good, goodSoft;
    /**
     * The tab bar: a soft blue-grey tint, so it stands apart from the white or grey keyboard under it and from
     * the screen above it, with its own top line, the chosen tab's pill and the other tabs' icons and labels.
     */
    final int navBg, navLine, navPill, navIcon;
    /** Each language's own colour (English blue, German amber, Persian teal): its label and its card's edge. */
    private final int en, de, fa;

    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private Ui(Context ctx, boolean dark, float scale) {
        this.ctx = ctx;
        this.dark = dark;
        this.scale = scale;
        if (dark) {
            // a faint navy, as the tab bar's: the dark screens read as one, and less flat than plain black
            bg = 0xFF0C111A; surface = 0xFF151C28; text = 0xFFECEFF4; sub = 0xFF9AA3AF; line = 0xFF243042;
            accent = 0xFF7AB0FF; accentSoft = 0xFF1B2A42; onAccent = 0xFF0B1220;
            danger = 0xFFF0605A;
            highlight = 0xFF5C4A0E; good = 0xFF4ADE80; goodSoft = 0xFF14301F;
            navBg = 0xFF16223A; navLine = 0xFF2A3C5C; navPill = 0xFF2B4877; navIcon = 0xFF96A4BC;
            en = 0xFF7AA9FF; de = 0xFFF0B44C; fa = 0xFF4FD1BE;
        } else {
            bg = 0xFFF4F6F9; surface = 0xFFFFFFFF; text = 0xFF12161C; sub = 0xFF66707D; line = 0xFFE3E7ED;
            accent = 0xFF2563EB; accentSoft = 0xFFE7EEFD; onAccent = 0xFFFFFFFF;
            danger = 0xFFDC3B33;
            highlight = 0xFFFDE68A; good = 0xFF15803D; goodSoft = 0xFFDCFCE7;
            navBg = 0xFFE0E9FA; navLine = 0xFFC7D5EE; navPill = 0xFFC4D7F9; navIcon = 0xFF4A5A76;
            en = 0xFF2F63D8; de = 0xFFB4740A; fa = 0xFF0E8A7E;
        }
    }

    static Ui of(Context c) {
        Store s = new Store(c);
        return new Ui(c, isDark(c, s.theme()), Store.SCALES[s.textScale()]);
    }

    static boolean isDark(Context c, int themeSetting) {
        if (themeSetting == Store.THEME_DARK) return true;
        if (themeSetting == Store.THEME_LIGHT) return false;
        int mode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Window, status bar and navigation bar colours matching the theme. */
    @SuppressWarnings("deprecation")
    void applyWindow(Activity a) {
        Window w = a.getWindow();
        w.getDecorView().setBackgroundColor(bg);
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(bg);
        int flags = w.getDecorView().getSystemUiVisibility();
        if (dark) flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        w.getDecorView().setSystemUiVisibility(flags);
    }

    /** Theme for AlertDialogs. */
    int dialogTheme() {
        return dark ? R.style.Dialog_Dark : R.style.Dialog_Light;
    }

    /** A tablet, or a phone turned sideways: room for two columns. */
    boolean wide() {
        return ctx.getResources().getConfiguration().screenWidthDp >= 600;
    }

    /** Side padding that keeps content at most {@code maxDp} wide, centred (0 on phones). */
    int sidePadding(int maxDp, int minPaddingDp) {
        int w = ctx.getResources().getConfiguration().screenWidthDp;
        return dp(Math.max(minPaddingDp, (w - maxDp) / 2f));
    }

    int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    TextView text(float sp, int color, Typeface face) {
        TextView t = new TextView(ctx);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * scale);
        t.setTextColor(color);
        t.setTypeface(face);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Sets {@code t}'s text size to {@code sp} times the chosen text size (for views not made by {@link #text}). */
    void textSize(TextView t, float sp) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * scale);
    }

    /** Single-line text that ends with "…" instead of overflowing. */
    TextView line(float sp, int color, Typeface face) {
        TextView t = text(sp, color, face);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** The colour of a language: its label, its card's edge. */
    int langColor(Lang l) {
        return l == Lang.DE ? de : l == Lang.FA ? fa : en;
    }

    /**
     * White or black, whichever has the higher contrast on {@code background} (WCAG's formula): letters on a
     * coloured chip stay readable on the dark theme's light colours as on the light theme's deep ones.
     */
    static int onColor(int background) {
        double l = android.graphics.Color.luminance(background);
        return 1.05 / (l + 0.05) >= (l + 0.05) / 0.05 ? 0xFFFFFFFF : 0xFF000000;
    }

    /**
     * {@code d} drawn {@code insetDp} in from the top and the bottom: a chip looks as small as before while the
     * view around it is tall enough to tap (48dp). Gives no padding, so the view keeps its own.
     */
    Drawable touchInset(Drawable d, float insetDp) {
        return touchInset(d, 0, insetDp);
    }

    /** {@link #touchInset(Drawable, float)} also in from the sides (a round button in a 48dp box). */
    Drawable touchInset(Drawable d, float sideDp, float insetDp) {
        int h = dp(sideDp), v = dp(insetDp);
        return new android.graphics.drawable.InsetDrawable(d, h, v, h, v) {
            @Override public boolean getPadding(android.graphics.Rect padding) {
                padding.set(0, 0, 0, 0);
                return false;
            }
        };
    }

    /**
     * A card of one language: the surface with a thin band of the language's colour along its start edge (left,
     * or right in a right-to-left layout), in the card's own rounded shape.
     */
    Drawable langCard(Lang l, float radiusDp) {
        android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(
                new Drawable[]{round(langColor(l), radiusDp), round(surface, radiusDp)});
        d.setLayerInsetRelative(1, dp(4), 0, 0, 0);
        return d;
    }

    GradientDrawable outline(int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable g = round(fillColor, radiusDp);
        g.setStroke(dp(1.5f), strokeColor);
        return g;
    }

    /** Touch ripple over {@code content} (content may be null for a borderless ripple). */
    Drawable ripple(Drawable content, float radiusDp) {
        int rc = dark ? 0x33FFFFFF : 0x1F000000;
        Drawable mask = content != null ? round(0xFFFFFFFF, radiusDp) : null;
        return new RippleDrawable(ColorStateList.valueOf(rc), content, mask);
    }

    ImageButton iconButton(Icons.Kind kind, int color, CharSequence description) {
        ImageButton b = new ImageButton(ctx);
        b.setImageDrawable(Icons.of(kind, color));
        b.setBackground(ripple(null, 0));
        b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        int p = dp(12);
        b.setPadding(p, p, p, p);
        b.setContentDescription(description);
        b.setTooltipText(description);
        return b;
    }

    /**
     * Small speaker button that reads {@code text} aloud in {@code lang} with the app-wide voice
     * ({@link Speech}). Placed at the end of a row with {@link #speakParams()}.
     */
    /** A speaker tapped again within this time says the text slowly, at this rate. */
    static final long SLOW_AGAIN_MS = 4_000;
    static final float SLOW_RATE = 0.6f;

    ImageButton speakButton(String text, Lang lang) {
        ImageButton b = iconButton(Icons.Kind.SPEAK, sub, ctx.getString(R.string.speak_short, lang.label));
        // the icon stays 20 dp (smaller only in a smaller box) while the button, the touch target, is 48 dp
        android.graphics.drawable.LayerDrawable icon = new android.graphics.drawable.LayerDrawable(
                new Drawable[]{Icons.of(Icons.Kind.SPEAK, sub)});
        icon.setLayerSize(0, dp(20), dp(20));
        b.setImageDrawable(icon);
        int p = dp(10);
        b.setPadding(p, p, p, p);
        // a second tap soon after the first says it slowly (as a language course does); a long press too
        long[] last = {0};
        b.setOnClickListener(v -> {
            long now = android.os.SystemClock.elapsedRealtime();
            boolean slow = now - last[0] < SLOW_AGAIN_MS;
            last[0] = slow ? 0 : now;
            Speech.speak(ctx, text, lang, slow ? SLOW_RATE : 1f);
        });
        b.setOnLongClickListener(v -> {
            last[0] = 0;
            Speech.speak(ctx, text, lang, SLOW_RATE);
            return true;
        });
        b.setContentDescription(ctx.getString(R.string.speak_short, lang.label) + ". " + ctx.getString(R.string.speak_slow_hint));
        return b;
    }

    /** Size of a {@link #speakButton}: 48 dp square (the touch target; the icon is 20 dp), kept from shrinking. */
    android.widget.LinearLayout.LayoutParams speakParams() {
        return new android.widget.LinearLayout.LayoutParams(dp(48), dp(48));
    }

    /**
     * {@code content} (a text, taking the free width) followed by a speaker button for {@code text},
     * or {@code content} alone when there is nothing to say or no voice for the language.
     */
    View withSpeaker(View content, String text, Lang lang) {
        if (text == null || text.trim().isEmpty() || lang == null || !Speech.canSpeak(lang)) return content;
        android.widget.LinearLayout row = new android.widget.LinearLayout(ctx);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(content, new android.widget.LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(speakButton(text, lang), speakParams());
        return row;
    }

    /** Outlined button with an icon before its label, content centred, for secondary actions. */
    android.widget.LinearLayout actionPill(Icons.Kind kind, CharSequence label) {
        android.widget.LinearLayout b = new android.widget.LinearLayout(ctx);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), 0, dp(14), 0);
        b.setMinimumHeight(dp(48));
        android.widget.ImageView icon = new android.widget.ImageView(ctx);
        icon.setImageDrawable(Icons.of(kind, accent));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(icon, new android.widget.LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView t = text(15, text, MEDIUM);
        t.setText(label);
        t.setMaxLines(1);
        android.widget.LinearLayout.LayoutParams tp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = dp(8);
        b.addView(t, tp);
        b.setBackground(ripple(outline(surface, line, 22), 22));
        b.setContentDescription(label);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** Square-ish button with the icon above its label, for a row of equal actions. */
    android.widget.LinearLayout actionTile(Icons.Kind kind, CharSequence label) {
        android.widget.LinearLayout b = new android.widget.LinearLayout(ctx);
        b.setOrientation(android.widget.LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(6), dp(10), dp(6), dp(10));
        b.setMinimumHeight(dp(68));
        android.widget.ImageView icon = new android.widget.ImageView(ctx);
        icon.setImageDrawable(Icons.of(kind, accent));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(icon, new android.widget.LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView t = text(13, text, MEDIUM);
        t.setText(label);
        t.setMaxLines(1);
        // a label too long for a large font ends in "…" instead of being cut off (the tile reads it whole)
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams tp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(6);
        b.addView(t, tp);
        b.setBackground(ripple(outline(surface, line, 18), 18));
        b.setContentDescription(label);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** Filled or quiet pill button. */
    TextView pill(CharSequence label, boolean filled) {
        TextView b = text(14, filled ? onAccent : accent, MEDIUM);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));                 // the smallest height that is easy to tap
        b.setMinWidth(dp(64));
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setBackground(ripple(round(filled ? accent : accentSoft, 20), 20));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /**
     * Text that may be Persian: its paragraph direction comes from its first strong letter, and it is
     * aligned to where that direction starts (right for Persian), although the app's layout stays left-to-right.
     */
    static void bidi(TextView t) {
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_START);
    }

    /** When the last click made by {@link #once} was let through (screen thread only). */
    private static long lastOnce;

    /**
     * A click that opens a screen or a sheet: a second tap within 600 ms — a quick double tap, on this
     * or another such button — is ignored, so only one opens.
     */
    static View.OnClickListener once(View.OnClickListener l) {
        return v -> {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastOnce < 600) return;
            lastOnce = now;
            l.onClick(v);
        };
    }
}
