package io.github.samaliyan.trilingo;

import android.annotation.SuppressLint;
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
 * from these helpers so every screen looks the same and follows the light/dark choice and the style chosen in
 * Settings ({@link Store#style}): Classic, Notebook (ink on paper, Lexend) or Three colours (one colour per
 * language, Sora).
 */
final class Ui {
    final Context ctx;
    final boolean dark;
    /** {@link Store#STYLE_CLASSIC}, {@link Store#STYLE_NOTEBOOK} or {@link Store#STYLE_COLOURS}. */
    final int style;
    /** Corners: Three colours has squarer ones. */
    private final float corners;
    /** Notebook: cards on the paper get a thin ink line around them (0: none). */
    private final int cardLine;
    /** Text size factor chosen in Settings. */
    final float scale;
    final int bg, surface, text, sub, line, accent, accentSoft, onAccent, danger;
    /** The sentence being read aloud (a soft yellow), and right / done (green on a soft green). */
    final int highlight, good, goodSoft;
    /** The name and icon of the chosen tab: the accent, deeper where the tab bar itself is blue. */
    final int navOn;
    /**
     * The tab bar: a soft blue-grey tint, so it stands apart from the white or grey keyboard under it and from
     * the screen above it, with its own top line, the chosen tab's pill and the other tabs' icons and labels.
     */
    final int navBg, navLine, navPill, navIcon;
    /** Each language's own colour (English blue, German amber, Persian teal): its label and its card's edge. */
    private final int en, de, fa;

    /**
     * The style's fonts (the phone's own for Classic), set by {@link #of} before a screen is built: one style is
     * shown at a time, and a screen is made again when it changes. Persian letters, which Lexend and Sora do not
     * have, come from the phone's own fonts.
     */
    static Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    static Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static Typeface BOLD = Typeface.DEFAULT_BOLD;
    /** The style whose fonts are set (-1 none yet). */
    private static int fontsOf = -1;

    private Ui(Context ctx, boolean dark, float scale, int style) {
        this.ctx = ctx;
        this.dark = dark;
        this.scale = scale;
        this.style = style;
        strong = false;
        corners = style == Store.STYLE_COLOURS ? 0.45f : 1f;
        if (style == Store.STYLE_NOTEBOOK) {
            // ink on paper, a yellow highlighter for what is chosen
            if (dark) {
                bg = 0xFF11131A; surface = 0xFF1A1D27; text = 0xFFE9EBF2; sub = 0xFF9BA1B3; line = 0xFF2A2F3D;
                accent = 0xFFFDE68A; accentSoft = 0xFF2E2B1C; onAccent = 0xFF172554;
                danger = 0xFFF2706A;
                highlight = 0xFF5C4A0E; good = 0xFF4ADE80; goodSoft = 0xFF14301F;
                navBg = 0xFF171A23; navLine = 0xFF2A2F3D; navPill = 0xFF3A3520; navIcon = 0xFF9BA1B3;
                en = 0xFF7AA9FF; de = 0xFFF0B44C; fa = 0xFF4FD1BE;
                cardLine = 0xFF343A4C;
            } else {
                bg = 0xFFF6F4EE; surface = 0xFFFFFEFB; text = 0xFF172554; sub = 0xFF5B6478; line = 0xFFE4E1D8;
                accent = 0xFF172554; accentSoft = 0xFFE9ECF6; onAccent = 0xFFFFFFFF;
                danger = 0xFFC8322B;
                highlight = 0xFFFDE68A; good = 0xFF15803D; goodSoft = 0xFFDCFCE7;
                navBg = 0xFFEFECE3; navLine = 0xFFE1DDD1; navPill = 0xFFFDE68A; navIcon = 0xFF4A5272;
                en = 0xFF2F63D8; de = 0xFF8F5B06; fa = 0xFF0A766B;
                cardLine = 0xFFA9AFC2;
            }
        } else if (style == Store.STYLE_COLOURS) {
            // black and white, and each language in its own strong colour
            cardLine = 0;
            if (dark) {
                bg = 0xFF0B0B0B; surface = 0xFF1A1A1A; text = 0xFFF5F5F5; sub = 0xFFA3A3A3; line = 0xFF2C2C2C;
                accent = 0xFFFFFFFF; accentSoft = 0xFF2A2A2A; onAccent = 0xFF000000;
                danger = 0xFFF2706A;
                highlight = 0xFF5C4A0E; good = 0xFF4ADE80; goodSoft = 0xFF14301F;
                navBg = 0xFF111111; navLine = 0xFF2C2C2C; navPill = 0xFF303030; navIcon = 0xFFA3A3A3;
                en = 0xFF6E93FF; de = 0xFFF2B63B; fa = 0xFF2EC4B0;
            } else {
                bg = 0xFFFFFFFF; surface = 0xFFF3F3F1; text = 0xFF111111; sub = 0xFF5F5F5F; line = 0xFFE2E2DE;
                accent = 0xFF111111; accentSoft = 0xFFEBEBE8; onAccent = 0xFFFFFFFF;
                danger = 0xFFC62820;
                highlight = 0xFFFDE68A; good = 0xFF15803D; goodSoft = 0xFFDCFCE7;
                navBg = 0xFFFFFFFF; navLine = 0xFFE2E2DE; navPill = 0xFFEBEBE8; navIcon = 0xFF5F5F5F;
                en = 0xFF2F5BEA; de = 0xFF8A6200; fa = 0xFF0A7568;
            }
        } else if (dark) {
            cardLine = 0;
            // a faint navy, as the tab bar's: the dark screens read as one, and less flat than plain black
            bg = 0xFF0C111A; surface = 0xFF151C28; text = 0xFFECEFF4; sub = 0xFF9AA3AF; line = 0xFF243042;
            accent = 0xFF7AB0FF; accentSoft = 0xFF1B2A42; onAccent = 0xFF0B1220;
            danger = 0xFFF2706A;
            highlight = 0xFF5C4A0E; good = 0xFF4ADE80; goodSoft = 0xFF14301F;
            navBg = 0xFF16223A; navLine = 0xFF2A3C5C; navPill = 0xFF2B4877; navIcon = 0xFF96A4BC;
            en = 0xFF7AA9FF; de = 0xFFF0B44C; fa = 0xFF4FD1BE;
        } else {
            cardLine = 0;
            // the small texts have at least 4.5:1 on every ground they stand on (page, card, soft accent, tab bar)
            bg = 0xFFF4F6F9; surface = 0xFFFFFFFF; text = 0xFF12161C; sub = 0xFF5F6875; line = 0xFFE3E7ED;
            accent = 0xFF2563EB; accentSoft = 0xFFEBF1FE; onAccent = 0xFFFFFFFF;
            danger = 0xFFC8322B;
            highlight = 0xFFFDE68A; good = 0xFF15803D; goodSoft = 0xFFDCFCE7;
            navBg = 0xFFE0E9FA; navLine = 0xFFC7D5EE; navPill = 0xFFC4D7F9; navIcon = 0xFF4A5A76;
            en = 0xFF2F63D8; de = 0xFF966008; fa = 0xFF0B7A6F;
        }
        read = Feel.screenReader(ctx);
        fieldLine = between(sub, bg);
        navOn = !dark && style != Store.STYLE_NOTEBOOK && style != Store.STYLE_COLOURS ? 0xFF1D4ED8 : accent;
    }

    /** The line around a field to write in: darker than a card's, so that the field is found (3:1 on page and card). */
    final int fieldLine;

    /** Three parts of {@code a}, one of {@code b}. */
    private static int between(int a, int b) {
        return android.graphics.Color.rgb((3 * android.graphics.Color.red(a) + android.graphics.Color.red(b)) / 4,
                (3 * android.graphics.Color.green(a) + android.graphics.Color.green(b)) / 4,
                (3 * android.graphics.Color.blue(a) + android.graphics.Color.blue(b)) / 4);
    }

    /** True for the colours of what stands on a card in one strong colour ({@link #onStrong}). */
    final boolean strong;

    /** {@code u} with white texts and icons, for what stands on {@link DayColors}. */
    private Ui(Ui u) {
        ctx = u.ctx;
        dark = true;                                    // the light ripple
        scale = u.scale;
        style = u.style;
        corners = u.corners;
        cardLine = 0;
        strong = true;
        bg = surface = onAccent = DayColors.of(u.style, u.dark)[0];
        text = accent = DayColors.TEXT;
        en = DayColors.EN;
        de = DayColors.DE;
        fa = DayColors.FA;
        sub = DayColors.SUB;
        accentSoft = DayColors.SOFT;
        line = 0x33FFFFFF;
        danger = u.danger;
        highlight = u.highlight;
        good = u.good;
        goodSoft = u.goodSoft;
        navOn = u.navOn;
        fieldLine = u.fieldLine;
        navBg = u.navBg;
        navLine = u.navLine;
        navPill = u.navPill;
        navIcon = u.navIcon;
    }

    /** These measures and fonts with the colours for a card in the style's strong colour (the word of the day). */
    Ui onStrong() {
        return strong ? this : new Ui(this);
    }

    static Ui of(Context c) {
        Store s = new Store(c);
        int style = s.style();
        fonts(c, style);
        return new Ui(c, isDark(c, s.theme()), Store.SCALES[s.textScale()], style);
    }

    /** Sets the fonts of {@code style} (once for each change of style). */
    private static void fonts(Context c, int style) {
        if (style == fontsOf) return;
        fontsOf = style;
        String file = style == Store.STYLE_NOTEBOOK ? "fonts/Lexend.ttf" : style == Store.STYLE_COLOURS ? "fonts/Sora.ttf" : null;
        Typeface regular = file == null ? null : weight(c, file, 400), medium = file == null ? null : weight(c, file, 500),
                light = file == null ? null : weight(c, file, 300), bold = file == null ? null : weight(c, file, 700);
        // the phone's fonts for Classic, and if a font file cannot be read
        REGULAR = regular != null ? regular : Typeface.create("sans-serif", Typeface.NORMAL);
        MEDIUM = medium != null ? medium : Typeface.create("sans-serif-medium", Typeface.NORMAL);
        LIGHT = light != null ? light : Typeface.create("sans-serif-light", Typeface.NORMAL);
        BOLD = bold != null ? bold : Typeface.DEFAULT_BOLD;
    }

    /** A weight of a variable font in the app's files; null if it cannot be read. */
    private static Typeface weight(Context c, String file, int wght) {
        try {
            return new Typeface.Builder(c.getAssets(), file).setFontVariationSettings("'wght' " + wght).setWeight(wght).build();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Whether this Ui still has the chosen look (theme, style, text size): a screen kept under another while the
     * look was changed in Settings is made again on its return when it has not.
     */
    boolean isCurrent(Context c) {
        Store s = new Store(c);
        return style == s.style() && dark == isDark(c, s.theme()) && scale == Store.SCALES[s.textScale()];
    }

    /** This version of the app (versionCode), 0 when it cannot be read. */
    static int versionCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return 0;
        }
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
        if (style == Store.STYLE_NOTEBOOK) return dark ? R.style.Dialog_Dark_Notebook : R.style.Dialog_Light_Notebook;
        if (style == Store.STYLE_COLOURS) return dark ? R.style.Dialog_Dark_Colours : R.style.Dialog_Light_Colours;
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
        TextView t = new Marked(ctx);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * scale);
        t.setTextColor(color);
        t.setTypeface(face);
        t.setIncludeFontPadding(false);
        return t;
    }

    /**
     * The app's text view: a Persian paragraph is set right-to-left even when it starts with a German word
     * (Android takes the direction from the first letter, which scrambled "Frau و Herr …").
     */
    @SuppressLint("AppCompatCustomView")                 // the app uses no AppCompat: a plain TextView it is
    private static class Marked extends TextView {
        Marked(Context c) {
            super(c);
        }

        @Override public void setText(CharSequence text, BufferType type) {
            super.setText(marked(text), type);
        }
    }

    private static final java.util.Locale PERSIAN = java.util.Locale.forLanguageTag("fa");

    /** {@code text} with a right-to-left mark before each paragraph that needs one (see Prose.persianStarts). */
    static CharSequence marked(CharSequence text) {
        java.util.List<Integer> starts = Prose.persianStarts(text);
        java.util.List<int[]> persian = read ? Prose.persianRuns(text) : java.util.Collections.emptyList();
        if (starts.isEmpty() && persian.isEmpty()) return text;
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(text);
        for (int[] r : persian) b.setSpan(new android.text.style.LocaleSpan(PERSIAN), r[0], r[1], android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        for (int i = starts.size() - 1; i >= 0; i--) b.insert((int) starts.get(i), String.valueOf(Prose.RLM));
        return b;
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

    /** Text of at most {@code n} lines that ends with "…": a title keeps its words with a large font. */
    TextView lines(int n, float sp, int color, Typeface face) {
        TextView t = text(sp, color, face);
        t.setMaxLines(n);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    /**
     * A screen's title: two lines at most, a heading, and the name a screen reader says for the screen ("Saved words", not
     * "Trilingo" for each of them). A number that counts on in it ("Review · 12 left") does not name the screen anew.
     */
    @SuppressLint("ViewConstructor")
    final class Title extends Marked {
        private final Activity activity;
        private String named;

        Title(float sp, Activity a) {
            super(a);
            activity = a;
            textSize(this, sp);
            Title.this.setTextColor(Ui.this.text);
            setTypeface(MEDIUM);
            setIncludeFontPadding(false);
            setMaxLines(2);
            setEllipsize(android.text.TextUtils.TruncateAt.END);
            heading(this);
        }

        @Override public void setText(CharSequence text, BufferType type) {
            super.setText(text, type);
            if (activity == null || text == null) return;                     // (called while the view is being made)
            String name = text.toString().replaceAll("[0-9\u06F0-\u06F9]+", "#");
            if (name.trim().isEmpty() || name.equals(named)) return;
            named = name;
            activity.setTitle(text);
        }
    }

    /** Marks a title inside a page: a screen reader's user jumps from one to the next. */
    static void heading(View v) {
        if (android.os.Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
    }

    /** {@code text}, said by a screen reader with the voice of its language (as text or as a description); as it is when none is on. */
    static CharSequence in(Lang lang, CharSequence text) {
        if (!read || text == null || text.length() == 0 || lang == null) return text;
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(text);
        b.setSpan(new android.text.style.LocaleSpan(java.util.Locale.forLanguageTag(lang.code)), 0, b.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return b;
    }

    /** Whether a screen reader is on (looked at when a screen is made): only then Persian is marked in every text. */
    private static volatile boolean read;

    GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = plain(color, radiusDp);
        // Notebook: a card (the surface colour) has a thin ink line around it, as on paper
        if (cardLine != 0 && color == surface && radiusDp > 0) g.setStroke(dp(1), cardLine);   // not a square row inside a card
        return g;
    }

    /** As {@link #round}, without Notebook's line: a part in the card's colour inside a card (a row, a header). */
    GradientDrawable plain(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp * corners));
        return g;
    }

    /**
     * A circle (or a pill's round end) of {@code radiusDp}, half the view's height: round in every style (Three
     * colours makes the corners of cards and buttons squarer, not circles), and without Notebook's line.
     */
    GradientDrawable roundFull(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** A circle's outline (as {@link #outline}), round in every style. */
    GradientDrawable outlineFull(int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable g = roundFull(fillColor, radiusDp);
        g.setStroke(dp(1.5f), strokeColor);
        return g;
    }

    /** The colour of a language: its label, its card's edge. */
    int langColor(Lang l) {
        return l == Lang.DE ? de : l == Lang.FA ? fa : en;
    }

    /**
     * True when the accent looks like the text (Notebook's ink, Three colours' black and white): a word marked only
     * by the accent colour would not stand out, so it is marked another way too.
     */
    boolean plainAccent() {
        double a = android.graphics.Color.luminance(accent) + 0.05, t = android.graphics.Color.luminance(text) + 0.05;
        return Math.max(a, t) / Math.min(a, t) < 1.5;
    }

    /**
     * The colour of an answer that is almost right, in every drill and style: orange (right is {@link #good},
     * wrong {@link #danger}), so "almost" never looks like "right" or like a button.
     */
    int almost() {
        return GrammarViews.orange(this);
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
        if (style == Store.STYLE_COLOURS) {
            // Three colours: the language's colour as a broad band and a soft tint of it over the whole card
            int tint = (langColor(l) & 0x00FFFFFF) | (dark ? 0x26000000 : 0x0C000000);
            android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(
                    new Drawable[]{round(langColor(l), radiusDp), round(surface, radiusDp), round(tint, radiusDp)});
            d.setLayerInsetRelative(1, dp(8), 0, 0, 0);
            d.setLayerInsetRelative(2, dp(8), 0, 0, 0);
            return d;
        }
        if (cardLine != 0) {
            // Notebook: the ink line around the whole card, its language band inside it
            GradientDrawable line = plain(0x00000000, radiusDp);
            line.setStroke(dp(1), cardLine);
            android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(
                    new Drawable[]{plain(langColor(l), radiusDp), plain(surface, radiusDp), line});
            d.setLayerInsetRelative(1, dp(4), 0, 0, 0);
            return d;
        }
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

    /** Touch ripple over a circle (as {@link #roundFull}): its press shows round in every style. */
    Drawable rippleFull(Drawable content, float radiusDp) {
        int rc = dark ? 0x33FFFFFF : 0x1F000000;
        return new RippleDrawable(ColorStateList.valueOf(rc), content, roundFull(0xFFFFFFFF, radiusDp));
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
        return speakButton(text, lang, ctx.getString(R.string.speak_short, lang.label), null);
    }

    /** As above, read out as {@code desc}; {@code also} (or null) is run with each tap that speaks. */
    ImageButton speakButton(String text, Lang lang, String desc, Runnable also) {
        ImageButton b = iconButton(Icons.Kind.SPEAK, sub, desc);
        // the icon stays 20 dp (smaller only in a smaller box) while the button, the touch target, is 48 dp
        android.graphics.drawable.LayerDrawable icon = new android.graphics.drawable.LayerDrawable(
                new Drawable[]{Icons.of(Icons.Kind.SPEAK, sub)});
        icon.setLayerSize(0, dp(20), dp(20));
        b.setImageDrawable(icon);
        int p = dp(10);
        b.setPadding(p, p, p, p);
        // a second tap soon after the first says it slowly (as a language course does); a long press too; a long
        // text being said is stopped by it
        int letters = text == null ? 0 : text.trim().length();
        long[] last = {0};
        b.setOnClickListener(v -> {
            long now = android.os.SystemClock.elapsedRealtime();
            int tap = SoundTurns.tap(Speech.saying(text), letters, last[0] == 0 ? -1 : now - last[0], SLOW_AGAIN_MS);
            last[0] = tap == SoundTurns.SAY ? now : 0;
            if (tap == SoundTurns.STOP) {
                Speech.stop();
                return;
            }
            Speech.speak(ctx, text, lang, tap == SoundTurns.SLOW ? SLOW_RATE : 1f);
            if (also != null) also.run();
        });
        b.setOnLongClickListener(v -> {
            last[0] = 0;
            Speech.speak(ctx, text, lang, SLOW_RATE);
            if (also != null) also.run();
            return true;
        });
        b.setContentDescription(desc + ". " + ctx.getString(letters >= SoundTurns.LONG ? R.string.speak_stop_hint : R.string.speak_slow_hint));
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
        return actionPill(kind, label, false);
    }

    /** As above; {@code filled}: the main action of its row, in the accent colour. */
    android.widget.LinearLayout actionPill(Icons.Kind kind, CharSequence label, boolean filled) {
        android.widget.LinearLayout b = new android.widget.LinearLayout(ctx);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), 0, dp(14), 0);
        b.setMinimumHeight(dp(48));
        android.widget.ImageView icon = new android.widget.ImageView(ctx);
        icon.setImageDrawable(Icons.of(kind, filled ? onAccent : accent));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(icon, new android.widget.LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView t = text(15, filled ? onAccent : text, MEDIUM);
        t.setText(label);
        t.setMaxLines(1);
        android.widget.LinearLayout.LayoutParams tp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = dp(8);
        b.addView(t, tp);
        b.setBackground(ripple(filled ? round(accent, 22) : outline(surface, line, 22), 22));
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
        t.setMaxLines(2);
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
        // switched off it looks so too (a button that looks ready and does nothing seems broken)
        TextView b = new Marked(ctx) {
            @Override public void setEnabled(boolean on) {
                super.setEnabled(on);
                setAlpha(on ? 1f : 0.45f);
            }
        };
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * scale);
        b.setTextColor(filled ? onAccent : accent);
        b.setTypeface(MEDIUM);
        b.setIncludeFontPadding(false);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));                 // the smallest height that is easy to tap
        b.setMinWidth(dp(64));
        b.setPadding(dp(16), dp(6), dp(16), dp(6));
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
        // wrapped already (a caller passes a once() click to a helper that wraps it too): as it is, or the outer
        // wrapper's mark would make the inner one ignore every tap
        return l instanceof Once ? l : new Once(l);
    }

    /** A click let through at most once in 600 ms (see {@link #once}). */
    private static final class Once implements View.OnClickListener {
        private final View.OnClickListener l;

        Once(View.OnClickListener l) {
            this.l = l;
        }

        @Override public void onClick(View v) {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastOnce < 600) return;
            lastOnce = now;
            l.onClick(v);
        }
    }
}
