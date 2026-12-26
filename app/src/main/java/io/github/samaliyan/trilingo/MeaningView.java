package io.github.samaliyan.trilingo;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Map;

/**
 * The "meaning" part of a result: a picture of the word, what it means in its own language (like a
 * monolingual dictionary), synonyms / opposites / word family, and pronunciation practice
 * (listen to a real recording, record yourself, compare).
 */
final class MeaningView {
    interface Host {
        boolean canSpeak(Lang l);

        void speak(String text, Lang l);

        /** Looks up a word tapped in the meaning (a synonym, a family word), a word of {@code lang} (null: not known). */
        void openWord(String word, Lang lang);

        /** The parts of the word on screen that were opened: they are open when it is drawn again. */
        java.util.Set<String> opened();

        /** The meaning of {@code l} is shown (its related words can join the word family card). */
        default void meaningShown(Lookup l, Meaning m) { }
    }

    /**
     * The last 150 meanings (a phone keeps the app for days: not every word ever looked up): their text, and
     * their picture apart, so a picture search that did not answer does not keep the text from being kept.
     */
    private static final Map<String, Meaning> TEXTS = lru(), PICTURES = lru();

    private static Map<String, Meaning> lru() {
        return new java.util.LinkedHashMap<String, Meaning>(64, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override protected boolean removeEldestEntry(Map.Entry<String, Meaning> e) {
                return size() > 150;
            }
        };
    }

    /** The history was cleared: the meanings and pictures of its words go too. */
    static void forget() {
        TEXTS.clear();
        PICTURES.clear();
        CREDITS.clear();
    }

    private final Activity act;
    private final Ui ui;
    private final Host host;
    private final Voice voice;
    /** The word whose Record button was drawn last ({@code source:word}); null: none yet. */
    private String voiceFor;

    String voiceFor() {
        return voiceFor;
    }

    /** The screen was made anew (turned): the learner's recording is still of the word {@code key}. */
    void keepVoice(String key) {
        voiceFor = key;
    }

    MeaningView(Activity act, Ui ui, Host host, Voice voice) {
        this.act = act;
        StockPhotos.key = act.getString(R.string.pixabay_key).trim();
        StockPhotos.unsplashKey = act.getString(R.string.unsplash_key).trim();
        try {
            Meaning.setVersion(act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName);
        } catch (Exception e) {
            // the User-Agent without a version
        }
        this.ui = ui;
        this.host = host;
        this.voice = voice;
    }

    /** True when a meaning can be shown for this lookup (a word, not a sentence). */
    /** A single word or short phrase: it has a level, can be saved, has a picture. */
    static boolean applies(Lookup l) {
        return MeaningSource.word(l) != null;
    }

    /** Every lookup has a meaning section: a sentence shows the meanings of its words. */
    static boolean shows(Lookup l) {
        return !Text.clean(l.query).isEmpty() && !l.results.isEmpty();
    }

    private static String key(Lookup l) {
        return l.source.code + "|" + SameLetters.key(l.source, l.query) + "|" + l.sense;      // essen is not Essen
    }

    /**
     * The picture and the meaning, filled in when they arrive: the meaning's text first, then (it may take
     * longer: many sources are asked) the picture. {@code pictureBox} receives the picture (it may be placed
     * elsewhere on the screen), {@code meaningBox} the meaning.
     */
    void fill(Lookup l, LinearLayout pictureBox, LinearLayout meaningBox) {
        // The boxes of the result on screen now: a load already running for the same word (the screen was
        // redrawn, e.g. the dictionary answer replaced by the service's) fills these instead of starting again.
        final String k = key(l);
        shownKey = k;
        shownPicture = pictureBox;
        shownMeaning = meaningBox;
        shownText = null;
        // the app just started: the pictures kept on the phone are read in a moment, and this word's is shown then
        if (!WordPicture.ready()) WordPicture.whenReady(() -> {
            if (!k.equals(shownKey) || act.isFinishing() || act.isDestroyed()) return;
            if (shownText != null) loadPicture(l, k, shownText);
            else if (shownPicture.findViewWithTag(FRAME) != null || shownPicture.getChildCount() == 0) firstPicture(l, k, shownPicture);
        });
        Meaning cached = TEXTS.get(k);
        if (cached != null) {
            showText(l, cached, pictureBox, meaningBox);
            loadPicture(l, k, cached);
            return;
        }
        firstPicture(l, k, pictureBox);
        meaningBox.removeAllViews();
        meaningBox.addView(loadingRow());
        if (loadingText.contains(k)) return;
        loadingText.add(k);
        // not started at all when another word is shown by the time its turn comes (words looked up quickly)
        Net.run(Net.MEANINGS, () -> k.equals(shownKey), () -> text(l, k), (m, err) -> {
            loadingText.remove(k);
            // kept for this session, unless a source did not answer: then the next look tries again. Kept first,
            // also when the screen is gone by now (turned: the new screen shows it at once, not loaded again)
            if (m != null && !m.incomplete) TEXTS.put(k, m);
            if (act.isFinishing() || act.isDestroyed()) return;
            if (err instanceof java.util.concurrent.CancellationException) {
                // skipped, but the word is on screen again: loaded now
                if (k.equals(shownKey)) fill(l, shownPicture, shownMeaning);
                return;
            }
            if (!k.equals(shownKey)) return;
            LinearLayout pb = shownPicture, mb = shownMeaning;
            // nothing, or no explanation because a dictionary did not answer (only a picture found): the
            // failure with Retry, not "No dictionary entry"
            if (MeaningSource.failedToLoad(m)) {
                mb.removeAllViews();
                closeFrame(pb);
                mb.addView(note(act.getString(R.string.meaning_failed), true, () -> fill(l, pb, mb)));
                return;
            }
            showText(l, m, pb, mb);
            loadPicture(l, k, m);
        });
    }

    /** The meaning's text: as it is kept on the phone, else asked for and kept. Off the screen's thread. */
    private Meaning text(Lookup l, String k) throws java.io.IOException {
        boolean keep = applies(l) && new Store(act).keepAnswers();
        int gen = AnswerDisk.generation();
        AnswerDisk.KeptMeaning kept = keep ? AnswerDisk.meaning(act, k) : null;
        if (kept != null && (!kept.old || !LookupFlow.online(act))) return kept.meaning;
        Meaning m;
        try {
            m = MeaningSource.loadText(l, Net::get, Lexicon.resolver());
        } catch (java.io.IOException e) {
            if (kept != null) return kept.meaning;
            throw e;
        }
        // a dictionary did not answer: what is kept has all of it
        if (m.incomplete && kept != null) return kept.meaning;
        if (keep && !m.incomplete && !m.isEmpty()) AnswerDisk.keepMeaning(act, k, m, gen);
        return m;
    }

    /** The picture of the meaning {@code text} (shown now): from the cache, or looked for. */
    private void loadPicture(Lookup l, String k, Meaning text) {
        shownText = text;
        // turned off in Settings: only what the app draws itself (a number, a day, a colour), nothing is asked
        if (!new Store(act).wordPictures() || drawn(l)) {
            showPicture(l, k, new Meaning(l.source, text.word), shownPicture);
            return;
        }
        // (now that its explanations are known: a word of a kind that has no picture)
        if (MeaningSource.unpicturable(text, l)) closeFrame(shownPicture);
        if (!WordPicture.ready()) return;                      // called again once they are read (see fill)
        Meaning cached = known(l, k);
        if (cached != null) {
            showPicture(l, k, cached, shownPicture);
            return;
        }
        if (loadingPicture.contains(k)) return;
        loadingPicture.add(k);
        int gen = WordPicture.generation();
        java.util.concurrent.atomic.AtomicBoolean left = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.function.BooleanSupplier wanted = wanted(k, left);
        Net.run(Net.PICTURES, wanted,
                () -> MeaningSource.loadPicture(text, l, Net::get, Lexicon.resolver(), MeaningSource.PICTURE_TIME, wanted), (p, err) -> {
            loadingPicture.remove(k);
            if (err instanceof java.util.concurrent.CancellationException) {
                if (k.equals(shownKey) && !act.isDestroyed()) loadPicture(l, k, text);
                return;
            }
            // kept first, also when the screen is gone by now (turned: not looked for again)
            keepPicture(l, k, text, p, left.get(), gen);
            if (act.isFinishing() || act.isDestroyed()) return;
            if (!k.equals(shownKey)) return;
            // no answer: its place stays free while it is asked for once more
            if (p != null && p.incomplete && p.image.isEmpty() && retryPicture(l, k, text)) return;
            if (p == null) closeFrame(shownPicture);
            else showPicture(l, k, p, shownPicture);
        });
    }

    /** Whether the word {@code k} is still on screen; {@code left} is set when it was not at some time. */
    private java.util.function.BooleanSupplier wanted(String k, java.util.concurrent.atomic.AtomicBoolean left) {
        return () -> {
            boolean here = k.equals(shownKey);
            if (!here) left.set(true);
            return here;
        };
    }

    /**
     * The picture found before for this word, in this app run or an earlier one ({@link WordPicture#page}); one with
     * no image: it has none. Null: not looked for yet.
     */
    private static Meaning known(Lookup l, String k) {
        Meaning m = PICTURES.get(k);
        if (m != null) return m;
        PictureMemory.Entry e = WordPicture.page(pageKey(l));
        if (e == null) return null;
        m = new Meaning(l.source, l.query);
        m.image = e.address;
        m.imageSource = e.source;
        m.imageCaption = e.caption;
        PICTURES.put(k, m);
        return m;
    }

    /** The key a picture is kept under between app runs: it is of the translation shown too. */
    private static String pageKey(Lookup l) {
        Lookup.Result r = l.result(l.source == Lang.EN ? Lang.DE : Lang.EN);
        return PictureMemory.pageKey(l.source, SameLetters.key(l.source, l.query), l.sense, r == null ? "" : Text.key(r.text));
    }

    /**
     * Keeps what the search found, on the phone too: that there is no picture only when every search answered, for a
     * complete meaning (all its explanations); a picture found without some answers for a few days. Nothing when
     * the word was left while searching ({@code left}: further sources were not asked).
     */
    private static void keepPicture(Lookup l, String k, Meaning text, Meaning p, boolean left, int gen) {
        if (p == null || gen != WordPicture.generation()) return;
        boolean partial = p.incomplete || text.incomplete;
        if (partial && (left || p.image.isEmpty())) return;
        PICTURES.put(k, p);
        WordPicture.rememberPage(pageKey(l), p.image.isEmpty() ? "" : address(p), p.imageSource, p.imageCaption, partial, gen);
    }

    /** Where the picture is downloaded from: the same address as for a review card, so its file is kept once. */
    private static String address(Meaning m) {
        String url = Meaning.fileUrl(m.image, 400);
        return url.startsWith("http://") ? "https://" + url.substring(7) : url;
    }

    /** Words whose picture was asked for again (once each): a search that did not answer may answer now. */
    private final java.util.Set<String> retried = new java.util.HashSet<>();

    /**
     * A picture search did not answer: a few seconds later only the picture is looked for once more in the
     * background, and shown if there is one now (the explanation on screen stays as it is). False when it was
     * asked for again before.
     */
    private boolean retryPicture(Lookup l, String k, Meaning text) {
        if (!retried.add(k)) return false;
        Net.MAIN.postDelayed(() -> {
            if (!k.equals(shownKey) || act.isDestroyed() || loadingPicture.contains(k)) return;
            loadingPicture.add(k);
            java.util.concurrent.atomic.AtomicBoolean left = new java.util.concurrent.atomic.AtomicBoolean();
            java.util.function.BooleanSupplier wanted = wanted(k, left);
            int gen = WordPicture.generation();
            Net.run(Net.PICTURES, wanted,
                    () -> MeaningSource.loadPicture(text, l, Net::get, Lexicon.resolver(), MeaningSource.PICTURE_TIME, wanted), (p, err) -> {
                loadingPicture.remove(k);
                if (p != null && !p.image.isEmpty()) keepPicture(l, k, text, p, left.get(), gen);
                if (!k.equals(shownKey) || act.isFinishing() || act.isDestroyed()) return;
                // given up when another word was shown, and this one is there again: a new search, not "no picture"
                if (left.get() && (p == null || p.image.isEmpty())) {
                    loadPicture(l, k, text);
                    return;
                }
                if (p == null || p.image.isEmpty()) closeFrame(shownPicture);
                else showPicture(l, k, p, shownPicture);
            });
        }, 4000);
        return true;
    }

    private final java.util.Set<String> loadingText = new java.util.HashSet<>(), loadingPicture = new java.util.HashSet<>();
    /** The word on screen; read by the meaning threads too (a load for another word is not started). */
    private volatile String shownKey = "";
    private LinearLayout shownPicture, shownMeaning;
    /** The meaning whose picture was asked for, of the word on screen; null: its text is not there yet. */
    private Meaning shownText;
    /** The picture being put in its place now, and the place: not downloaded twice at once. */
    private String comingUrl;
    private LinearLayout comingBox;
    /** Words whose picture's address gave none, looked for once more (once each). */
    private final java.util.Set<String> replaced = new java.util.HashSet<>();

    /** The meaning's text; the picture has its place above it from the start ({@link #firstPicture}). */
    private void showText(Lookup l, Meaning m, LinearLayout pictureBox, LinearLayout meaningBox) {
        if (pictureBox.getChildCount() == 0) firstPicture(l, key(l), pictureBox);
        meaningBox.removeAllViews();
        meaningBox.addView(meaningCard(l, m));
        host.meaningShown(l, m);
    }

    // ------------------------------------------------------------------ the picture's place

    /** The app draws this one itself: a number, a day, a month, a colour. */
    private static boolean drawn(Lookup l) {
        Topics topics = Topics.get();
        return Resolver.NUMBER.equals(l.service) || topics != null && topics.drawn(l) != null;
    }

    /**
     * What stands in the picture's place before it is looked for: the picture itself when it is known, else a frame of
     * its size when there may be one. So the picture is always above the meaning, whenever it arrives, and the text
     * below it does not move under the reader's eyes.
     */
    private void firstPicture(Lookup l, String k, LinearLayout box) {
        box.removeAllViews();
        if (!new Store(act).wordPictures() || drawn(l)) {
            showPicture(l, k, new Meaning(l.source, l.query), box);
            return;
        }
        Meaning known = known(l, k);
        if (known != null) {
            if (known.image.isEmpty()) return;
            frame(box);
            picture(l, k, known, box);                         // kept on the phone: it does not wait for the text
            return;
        }
        if (MeaningSource.word(l) != null && LookupFlow.online(act) && !MeaningSource.unpicturable(new Meaning(l.source, l.query), l)) frame(box);
    }

    /** The height of a picture's card, with or without a picture: 170dp for it, and the line that says who it is by. */
    private int cardHeight() {
        float dp = act.getResources().getDisplayMetrics().density, sp = act.getResources().getDisplayMetrics().scaledDensity;
        // (larger text: the caption takes no more of the picture)
        return Math.round(190 * dp + 16 * sp + Math.max(0, sp - dp) * 36);
    }

    private LinearLayout.LayoutParams cardPlace() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cardHeight());
        lp.bottomMargin = ui.dp(12);
        return lp;
    }

    /** Marks the empty frame of a picture on its way. */
    private static final String FRAME = "picture frame";

    private void frame(LinearLayout box) {
        if (box.findViewWithTag(FRAME) != null) return;
        box.removeAllViews();
        View f = new View(act);
        f.setTag(FRAME);
        f.setBackground(ui.round(ui.surface, 18));
        f.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(f, cardPlace());
    }

    /** No picture was found: its place closes (above the part being read, without moving that). */
    private void closeFrame(LinearLayout box) {
        View f = box == null ? null : box.findViewWithTag(FRAME);
        if (f == null) return;
        f.setTag(null);
        if (above(box) || !box.isShown() || !Feel.animations()) {
            keepReading(box);
            box.removeView(f);
            return;
        }
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(1, 0);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) f.getLayoutParams();
        int h = lp.height, m = lp.bottomMargin;
        a.addUpdateListener(x -> {
            float at = (float) x.getAnimatedValue();
            f.setAlpha(at);
            lp.height = Math.round(h * at);
            lp.bottomMargin = Math.round(m * at);
            f.setLayoutParams(lp);
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) {
                box.removeView(f);
            }
        });
        a.setDuration(200).start();
    }

    private static ScrollView page(View box) {
        for (android.view.ViewParent p = box.getParent(); p instanceof View; p = p.getParent())
            if (p instanceof ScrollView) return (ScrollView) p;
        return null;
    }

    /** Whether the page is scrolled past the top of {@code box}. */
    private static boolean above(View box) {
        ScrollView page = page(box);
        if (page == null || !box.isLaidOut()) return false;
        android.graphics.Rect at = new android.graphics.Rect();
        page.offsetDescendantRectToMyCoords(box, at);
        return at.top < page.getScrollY();
    }

    /** {@code box} is about to change its height: above the part on screen, the page moves with it (the text stays). */
    private static void keepReading(LinearLayout box) {
        ScrollView page = page(box);
        if (page == null || !above(box)) return;
        int before = box.getHeight();
        box.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                int more = b - t - before;
                if (more != 0) page.scrollBy(0, more);          // (before it is drawn: the text does not move at all)
            }
        });
    }

    /**
     * The picture found ({@code p}: see MeaningSource.loadPicture, kept under {@code k}), or the app's own
     * drawing of a number, day …
     */
    private void showPicture(Lookup l, String k, Meaning p, LinearLayout pictureBox) {
        if (!p.image.isEmpty()) {
            picture(l, k, p, pictureBox);
            return;
        }
        if (!drawn(l)) {
            closeFrame(pictureBox);
            return;
        }
        pictureBox.removeAllViews();
        if (Resolver.NUMBER.equals(l.service)) numberPicture(l, pictureBox);
        else {
            Topics topics = Topics.get();
            Topics.Hit h = topics == null ? null : topics.drawn(l);
            if (h != null) topicPicture(h, l.source, pictureBox);
        }
    }

    // ------------------------------------------------------------------ picture

    private void picture(Lookup l, String k, Meaning m, LinearLayout box) {
        String url = address(m);
        if (url.equals(comingUrl) && box == comingBox) return;
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(8));
        ImageView img = new ImageView(act);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setAdjustViewBounds(false);
        img.setBackground(ui.round(0xFFFFFFFF, 12));
        img.setClipToOutline(true);
        img.setContentDescription(act.getString(R.string.picture_of, m.word));
        // (the card has one height, the frame's: a caption takes its lines from the picture)
        card.addView(img, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if (!m.imageCaption.isEmpty()) {
            TextView cap = ui.text(13, ui.sub, Ui.REGULAR);
            cap.setText(m.imageCaption);
            cap.setGravity(Gravity.CENTER);
            cap.setMaxLines(2);
            cap.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cap.setPadding(0, ui.dp(6), 0, 0);
            card.addView(cap);
        }
        TextView credit = ui.text(11, ui.sub, Ui.REGULAR);
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(0, ui.dp(2), 0, 0);
        card.addView(credit);
        Bitmap cached = Net.cachedBitmap(url);
        if (cached != null) {
            img.setImageBitmap(cached);
            putPicture(card, box);
            showCredit(credit, m.image, m.imageSource);
        } else {
            comingUrl = url;
            comingBox = box;
            Net.run(() -> Net.bitmap(url, 700), (b, err) -> {
                if (url.equals(comingUrl) && box == comingBox) {
                    comingUrl = null;
                    comingBox = null;
                }
                boolean here = k.equals(shownKey) && box == shownPicture;
                if (b == null) {
                    // its address gives no picture (a Pixabay address works for a day only): forgotten, and looked for
                    // again. No internet: the choice stays, and the next look tries it again
                    boolean gone = err != null && PictureMemory.noPictureThere(err.getMessage());
                    if (gone) {
                        if (PICTURES.get(k) == m) PICTURES.remove(k);
                        WordPicture.forgetPage(pageKey(l));
                    }
                    if (act.isFinishing() || act.isDestroyed()) return;
                    if (gone && here && shownText == null) return;      // its place stays: looked for when the text is there
                    if (gone && here && replaced.add(k)) loadPicture(l, k, shownText);
                    else closeFrame(box);
                    return;
                }
                if (act.isFinishing() || act.isDestroyed() || box == shownPicture && !here) return;
                img.setImageBitmap(b);
                putPicture(card, box);
                showCredit(credit, m.image, m.imageSource);
            });
        }
        img.setOnClickListener(v -> zoom(url, m.image, m.imageSource));
    }

    /** The picture's card in its place: in the frame's stead, or (none was kept free) without moving what is read below. */
    private void putPicture(View card, LinearLayout box) {
        if (box.findViewWithTag(FRAME) == null) keepReading(box);
        box.removeAllViews();
        box.addView(card, cardPlace());
    }

    /** Author and licence of Commons pictures seen in this run, by address. Main thread only. */
    private static final Map<String, String> CREDITS = new java.util.LinkedHashMap<String, String>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 200;
        }
    };

    /**
     * Who the picture {@code image} (a Commons file or an address) from {@code source} is by, in {@code t}: a
     * Commons picture's author and licence as soon as they are known.
     */
    static void showCredit(TextView t, String image, String source) {
        android.content.Context c = t.getContext();
        String known = CREDITS.get(image);
        t.setTag(image);                                       // the view may show another picture by then
        t.setText(credit(c, known == null ? source : known));
        if (known != null || PictureCredit.file(image).isEmpty()) return;
        Net.run(() -> PictureCredit.of(image, source, Net::get), (by, err) -> {
            if (by == null) return;                            // no answer: the source stays named
            CREDITS.put(image, by);
            if (image.equals(t.getTag())) t.setText(credit(c, by));
        });
    }

    /** Who a picture from {@code source} is by, as the picture's licence asks it to be shown. */
    static String credit(android.content.Context c, String source) {
        String src = source == null ? "" : source;
        return Pictograms.SOURCE.equals(src) ? c.getString(R.string.pictogram_credit)
                : StockPhotos.SOURCE.equals(src) ? c.getString(R.string.pixabay_credit)
                : src.endsWith(StockPhotos.UNSPLASH) ? c.getString(R.string.photo_credit, src)
                : c.getString(R.string.picture_credit, src.isEmpty() ? "Wikimedia" : src);
    }

    /** A number has no photo: the digits, big, and up to 20 dots to count. */
    private void numberPicture(Lookup l, LinearLayout box) {
        long n = Numbers.valueOfLookup(l);
        if (n < 0) return;
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16));
        card.setMinimumHeight(ui.dp(170));
        card.setContentDescription(act.getString(R.string.picture_of, Numbers.digits(n, Lang.EN)));
        TextView big = ui.text(n < 1000 ? 64 : 40, ui.accent, Ui.MEDIUM);
        big.setText(Numbers.digits(n, l.source == Lang.FA ? Lang.FA : Lang.EN));
        big.setGravity(Gravity.CENTER);
        big.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(big);
        if (n > 0 && n <= 20) {
            for (int row = 0; row * 10 < n; row++) {
                LinearLayout dots = new LinearLayout(act);
                dots.setGravity(Gravity.CENTER);
                for (int i = row * 10; i < Math.min(n, row * 10 + 10); i++) {
                    View d = new View(act);
                    d.setBackground(ui.roundFull(ui.accent, 7));
                    LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ui.dp(14), ui.dp(14));
                    dp.setMargins(ui.dp(4), ui.dp(4), ui.dp(i % 5 == 4 ? 10 : 4), ui.dp(4));
                    dots.addView(d, dp);
                }
                dots.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                card.addView(dots);
            }
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        box.addView(card, lp);
    }

    /** A day in its week, a month in its year, a colour: drawn, so it shows exactly what the word means. */
    private void topicPicture(Topics.Hit h, Lang lang, LinearLayout box) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(12), ui.dp(16), ui.dp(12), ui.dp(16));
        card.setMinimumHeight(ui.dp(170));
        card.setContentDescription(act.getString(R.string.picture_of, h.word.in(lang)));
        List<Topics.Word> ws = h.topic.words;
        if (h.topic.kind == Topics.Kind.COLOR) {
            int c;
            try {
                c = android.graphics.Color.parseColor(h.word.extra);
            } catch (RuntimeException e) {
                return;
            }
            View swatch = new View(act);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(c);
            g.setCornerRadius(ui.dp(16));
            // a clear edge: black or dark blue on the dark theme's card would vanish
            g.setStroke(ui.dp(2), ui.sub);
            swatch.setBackground(g);
            card.addView(swatch, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(120)));
            TextView name = ui.text(15, ui.text, Ui.MEDIUM);
            name.setText(h.word.in(lang));
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, ui.dp(10), 0, 0);
            card.addView(name);
        } else if (h.topic.kind == Topics.Kind.WEEK) {
            // the week as a calendar row: Monday first, in Persian Saturday first (شنبه … جمعه)
            int start = lang == Lang.FA ? 5 : 0;
            LinearLayout row = new LinearLayout(act);
            row.setGravity(Gravity.CENTER);
            int n = ws.size();
            for (int i = 0; i < n; i++) {
                // added left to right: in Persian the first day (شنبه) is the rightmost box
                int k = lang == Lang.FA ? n - 1 - i : i;
                Topics.Word w = ws.get((start + k) % n);
                row.addView(dayBox(shortName(w.bare(lang), lang, lang == Lang.DE ? 2 : 3), w == h.word),
                        weighted(i == 0 ? 0 : 4));
            }
            card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(84)));
            TextView name = ui.text(15, ui.text, Ui.MEDIUM);
            name.setText(h.word.in(lang));
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, ui.dp(12), 0, 0);
            card.addView(name);
        } else if (h.topic.kind == Topics.Kind.MONTH) {
            for (int r = 0; r * 4 < ws.size(); r++) {
                LinearLayout row = new LinearLayout(act);
                int from = r * 4, to = Math.min(ws.size(), r * 4 + 4);
                for (int i = from; i < to; i++) {
                    // added left to right: in Persian a row of months reads from the right
                    Topics.Word w = ws.get(lang == Lang.FA ? to - 1 - (i - from) : i);
                    row.addView(dayBox(shortName(w.bare(lang), lang, 3), w == h.word), weighted(i == from ? 0 : 6));
                }
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(46));
                if (r > 0) rp.topMargin = ui.dp(6);
                card.addView(row, rp);
            }
        } else {
            return;
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ui.dp(12);
        box.addView(card, lp);
    }

    private LinearLayout.LayoutParams weighted(int startDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        // the gap left of each box but the leftmost (the app is left to right: supportsRtl is off)
        p.leftMargin = ui.dp(startDp);
        return p;
    }

    private View dayBox(String label, boolean on) {
        TextView t = ui.text(lengthOf(label) > 3 ? 11 : 13, on ? ui.onAccent : ui.sub, Ui.MEDIUM);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setBackground(ui.round(on ? ui.accent : ui.bg, 10));
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return t;
    }

    private static int lengthOf(String s) {
        return s == null ? 0 : s.length();
    }

    /** Mo, Di, Mi … / Jan, Feb …; Persian names in full (they have no short forms). */
    private static String shortName(String w, Lang lang, int n) {
        if (lang == Lang.FA || w == null) return w;
        return w.length() <= n ? w : w.substring(0, n);
    }

    /** The picture on the whole screen, larger when it comes from Commons, with who it is by; that line opens its page. */
    private void zoom(String url, String image, String source) {
        Bitmap b = Net.cachedBitmap(url);
        if (b == null || act.isFinishing() || act.isDestroyed()) return;
        Dialog d = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        // closed with its screen (turned, or closed while the picture is shown): a dialog left open on a
        // destroyed screen is a leaked window
        android.app.Application.ActivityLifecycleCallbacks closer = new LifecycleAdapter() {
            @Override public void onActivityDestroyed(Activity a) {
                if (a != act) return;
                try {
                    d.dismiss();
                } catch (RuntimeException ignored) {
                    // its window is already gone
                }
            }
        };
        act.getApplication().registerActivityLifecycleCallbacks(closer);
        d.setOnDismissListener(x -> act.getApplication().unregisterActivityLifecycleCallbacks(closer));
        ImageView big = new ImageView(act);
        big.setImageBitmap(b);
        big.setScaleType(ImageView.ScaleType.FIT_CENTER);
        big.setBackgroundColor(0xFF000000);
        big.setContentDescription(act.getString(R.string.close));
        big.setOnClickListener(v -> d.dismiss());
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout all = new LinearLayout(act);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setBackgroundColor(0xFF000000);
        all.addView(big, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        TextView credit = ui.text(13, 0xFFFFFFFF, Ui.REGULAR);
        credit.setGravity(Gravity.CENTER);
        credit.setMinHeight(ui.dp(48));
        credit.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        showCredit(credit, image, source);
        String page = PictureCredit.page(image);
        if (!page.isEmpty()) {
            credit.setPaintFlags(credit.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            credit.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(v, info);
                    info.setClassName(android.widget.Button.class.getName());
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, act.getString(R.string.picture_page)));
                }
            });
            credit.setOnClickListener(Ui.once(v -> About.open(act, page)));
        }
        all.addView(credit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // the bars of the system stand over the screen's edges (Android 15 and later draw behind them)
        all.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        d.setContentView(all);
        d.show();
        String large = PictureCredit.large(image);
        if (!large.isEmpty()) Net.run(() -> Net.bitmap(large, 1280), (more, err) -> {
            if (more != null && d.isShowing()) big.setImageBitmap(more);
        });
    }

    /** Activity lifecycle callbacks that do nothing, for one that needs only a single event. */
    private abstract static class LifecycleAdapter implements android.app.Application.ActivityLifecycleCallbacks {
        @Override public void onActivityCreated(Activity a, android.os.Bundle b) { }

        @Override public void onActivityStarted(Activity a) { }

        @Override public void onActivityResumed(Activity a) { }

        @Override public void onActivityPaused(Activity a) { }

        @Override public void onActivityStopped(Activity a) { }

        @Override public void onActivitySaveInstanceState(Activity a, android.os.Bundle b) { }

        @Override public void onActivityDestroyed(Activity a) { }
    }

    // ------------------------------------------------------------------ meaning

    private View meaningCard(Lookup l, Meaning m) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ui.round(ui.surface, 18));
        card.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(16));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = ui.dp(12);
        card.setLayoutParams(clp);

        TextView head = ui.line(13, ui.accent, Ui.MEDIUM);
        head.setText(act.getString(R.string.meaning_in, l.source.label).toUpperCase(java.util.Locale.ROOT));
        head.setLetterSpacing(0.06f);
        Ui.heading(head);
        card.addView(head);

        TextView word = ui.text(m.word.length() > 30 ? 17 : 22, ui.text, Ui.MEDIUM);
        // (a Persian word explained by its English one)
        word.setText(Ui.in(l.source == Lang.FA && !Text.hasPersian(m.word) ? Lang.EN : l.source, m.word));
        GrammarViews.direction(word, l.source);
        LinearLayout.LayoutParams wp = full();
        wp.topMargin = ui.dp(6);
        card.addView(word, wp);
        // not the word's own entry: say what is shown instead
        String note = note(m);
        if (!note.isEmpty()) {
            TextView n = ui.text(13, ui.sub, Ui.REGULAR);
            n.setText(DetailSheets.marked(note, m.noteWord, Meaning.NOTE_ENGLISH.equals(m.note) ? Lang.EN : l.source));
            n.setLineSpacing(0, 1.2f);
            Ui.bidi(n);
            LinearLayout.LayoutParams np = full();
            np.topMargin = ui.dp(4);
            card.addView(n, np);
        }
        boolean accents = !m.ipaUk.isEmpty() && !m.ipaUs.isEmpty() && !m.ipaUk.equals(m.ipaUs);
        if (!m.ipa.isEmpty() || accents) {
            TextView ipa = ui.text(15, ui.sub, Ui.REGULAR);
            // British and American, when they differ: UK /dɒɡ/ · US /dɔɡ/
            ipa.setText(accents ? "UK " + m.ipaUk + "  ·  US " + m.ipaUs : m.ipa);
            GrammarViews.direction(ipa, Lang.EN);
            card.addView(ipa, full());
        }
        card.addView(pronunciation(l, m));

        if (m.senses.isEmpty()) {
            TextView none = ui.text(15, ui.sub, Ui.REGULAR);
            none.setText(l.source == Lang.FA ? R.string.meaning_none_fa : R.string.meaning_none);
            none.setLineSpacing(0, 1.25f);
            LinearLayout.LayoutParams np = full();
            np.topMargin = ui.dp(10);
            card.addView(none, np);
            return card;
        }

        LinearLayout senses = new LinearLayout(act);
        senses.setOrientation(LinearLayout.VERTICAL);
        card.addView(senses, full());
        renderSenses(senses, Meaning.NOTE_ENGLISH.equals(m.note) ? Lang.EN : l.source, m, host.opened().contains(ALL_MEANINGS));

        chips(card, R.string.collocations, m.collocations, l.source);
        chips(card, R.string.synonyms, m.synonyms, l.source);
        chips(card, R.string.opposites, m.antonyms, l.source);
        if (!m.related.isEmpty()) related(card, m.related, l.source);
        else chips(card, R.string.word_family, m.family, l.source);
        if (!m.origin.isEmpty()) {
            TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
            h.setText(R.string.word_origin);
            Ui.heading(h);
            LinearLayout.LayoutParams hp = full();
            hp.topMargin = ui.dp(14);
            card.addView(h, hp);
            TextView o = ui.text(14, ui.sub, Ui.REGULAR);
            o.setText(Ui.in(l.source, m.origin));
            o.setLineSpacing(0, 1.25f);
            GrammarViews.direction(o, l.source == Lang.FA ? Lang.FA : Lang.EN);
            LinearLayout.LayoutParams op = full();
            op.topMargin = ui.dp(4);
            card.addView(o, op);
        }

        TextView src = ui.text(11, ui.sub, Ui.REGULAR);
        // where the explanations really come from (the words of a text too: each from the online dictionaries)
        switch (m.source()) {
            case Meaning.SOURCE_WIKIPEDIA: src.setText(R.string.meaning_source_wikipedia); break;
            case Meaning.SOURCE_APP: src.setText(R.string.meaning_source_app); break;
            case Meaning.SOURCE_EN: src.setText(R.string.meaning_source_en); break;
            default: src.setText(R.string.meaning_source_wiktionary);
        }
        if (m.byApp > 0 && !Meaning.SOURCE_APP.equals(m.source())) src.append("\n" + act.getString(R.string.meaning_source_first));
        LinearLayout.LayoutParams sp = full();
        sp.topMargin = ui.dp(12);
        card.addView(src, sp);
        return card;
    }

    /** What the meaning card shows when it is not the word's own entry. */
    private String note(Meaning m) {
        switch (m.note) {
            case Meaning.NOTE_BASE: return act.getString(R.string.meaning_of_base, m.noteWord);
            case Meaning.NOTE_NUMBER: return act.getString(R.string.meaning_number, m.noteWord);
            case Meaning.NOTE_WIKIPEDIA: return act.getString(R.string.meaning_from_wikipedia);
            case Meaning.NOTE_ENGLISH: return act.getString(R.string.meaning_of_english, m.noteWord);
            case Meaning.NOTE_WORDS: return act.getString(R.string.meaning_words);
            case Meaning.NOTE_TRANSLATION: return act.getString(R.string.meaning_translation_only);
            default: return "";
        }
    }

    private static final String ALL_MEANINGS = "meanings";

    private void renderSenses(LinearLayout box, Lang lang, Meaning m, boolean all) {
        box.removeAllViews();
        int hidden = 0;
        for (Map.Entry<String, List<Meaning.Sense>> g : m.byPos().entrySet()) {
            // no word type (the words of a sentence, a Wikipedia text): a plain list, all of it
            boolean plain = g.getKey().isEmpty();
            if (!plain) {
                TextView pos = ui.line(13, ui.accent, Ui.MEDIUM);
                pos.setText(g.getKey());
                Ui.heading(pos);
                GrammarViews.direction(pos, Lang.EN);
                LinearLayout.LayoutParams pp = full();
                pp.topMargin = ui.dp(14);
                box.addView(pos, pp);
            }
            int n = 0;
            for (Meaning.Sense s : g.getValue()) {
                if (!all && !plain && n >= 2) {
                    hidden++;
                    continue;
                }
                n++;
                TextView t = ui.text(16, ui.text, Ui.REGULAR);
                // the number stays "1." in right-to-left Persian text too
                String num = lang == Lang.FA ? (char) 0x2066 + (n + ".") + (char) 0x2069 + " " : n + ". ";
                if (s.label.isEmpty()) t.setText(Ui.in(lang, num + (lang == Lang.FA ? Grammar.isolateLatin(s.text) : s.text)));
                else {
                    // the usage label before the meaning, small and in the accent colour: [colloquial]
                    SpannableStringBuilder b = new SpannableStringBuilder(num);
                    int st = b.length();
                    b.append(s.label);
                    b.setSpan(new android.text.style.ForegroundColorSpan(ui.accent), st, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    b.setSpan(new android.text.style.RelativeSizeSpan(0.8f), st, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    b.setSpan(new android.text.style.StyleSpan(Typeface.ITALIC), st, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    b.append("  ").append(Ui.in(lang, lang == Lang.FA ? Grammar.isolateLatin(s.text) : s.text));
                    t.setText(b);
                }
                GrammarViews.direction(t, lang);
                t.setLineSpacing(0, 1.25f);
                LinearLayout.LayoutParams tp = full();
                tp.topMargin = ui.dp(6);
                box.addView(say(t, s.text, lang), tp);
                if (!s.example.isEmpty()) {
                    TextView ex = ui.text(14, ui.sub, Ui.REGULAR);
                    ex.setTypeface(Typeface.create(Ui.REGULAR, Typeface.ITALIC));
                    GrammarViews.direction(ex, lang);
                    ex.setText(Ui.in(lang, lang == Lang.FA ? Grammar.isolateLatin(s.example) : s.example));
                    ex.setLineSpacing(0, 1.2f);
                    ex.setPadding(lang == Lang.FA ? 0 : ui.dp(14), ui.dp(2), lang == Lang.FA ? ui.dp(14) : 0, 0);
                    box.addView(say(ex, s.example, lang), full());
                }
            }
        }
        if (hidden > 0) {
            TextView more = ui.pill(act.getResources().getQuantityString(R.plurals.more_meanings, hidden, hidden), false);
            more.setMinHeight(ui.dp(48));
            more.setOnClickListener(v -> {
                host.opened().add(ALL_MEANINGS);
                renderSenses(box, lang, m, true);
            });
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.topMargin = ui.dp(12);
            box.addView(more, mp);
        }
    }

    /** Listen (real recording or the phone's voice) · Record yourself · Play your recording. */
    private View pronunciation(Lookup l, Meaning m) {
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = full();
        rp.topMargin = ui.dp(10);
        row.setLayoutParams(rp);
        String key = l.source + ":" + m.word;
        // only another word forgets the recording: the same word drawn again (the result refreshed when the
        // phone's voices are known, a cached meaning shown anew) must not cut off a recording under way
        if (!key.equals(voiceFor)) voice.clear();
        voiceFor = key;
        boolean real = !m.audio.isEmpty();
        boolean any = real || host.canSpeak(l.source);
        if (!m.audioUk.isEmpty() && !m.audioUs.isEmpty()) {
            // British and American recordings, each its own button
            LinearLayout uk = ui.actionTile(Icons.Kind.SPEAK, act.getString(R.string.listen_uk));
            uk.setContentDescription(act.getString(R.string.listen_uk_desc));
            // the dictionary's recording, else Wiktionary's, else the phone's voice with that accent
            uk.setOnClickListener(v -> voice.play(m.audioUk, () -> voice.play(m.audioUkAlt,
                    () -> Speech.speak(act, m.word, Lang.EN, 1f, java.util.Locale.UK))));
            row.addView(uk, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout us = ui.actionTile(Icons.Kind.SPEAK, act.getString(R.string.listen_us));
            us.setContentDescription(act.getString(R.string.listen_us_desc));
            us.setOnClickListener(v -> voice.play(m.audioUs, () -> voice.play(m.audioUsAlt,
                    () -> Speech.speak(act, m.word, Lang.EN, 1f, java.util.Locale.US))));
            LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            up.leftMargin = ui.dp(8);
            row.addView(us, up);
        } else {
            LinearLayout listen = ui.actionTile(Icons.Kind.SPEAK, act.getString(R.string.listen));
            listen.setContentDescription(act.getString(real ? R.string.listen_real : R.string.listen_tts, l.source.label));
            listen.setOnClickListener(v -> {
                if (real) voice.play(m.audio.get(0), any ? () -> host.speak(m.word, l.source) : null);
                else host.speak(m.word, l.source);
            });
            if (!any && !Speech.starting()) {
                // no recording and no voice for the language: a tap offers to install one
                listen.setContentDescription(act.getString(R.string.no_voice, l.source.label));
                listen.setOnClickListener(v -> Speech.offerVoice(act, l.source));
            } else listen.setEnabled(any);
            listen.setAlpha(any ? 1f : 0.4f);
            row.addView(listen, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        // four in one row would cut "My voice" on a narrow phone: two and two, as Examples / Conjugation above
        boolean four = row.getChildCount() == 2;
        LinearLayout second = four ? new LinearLayout(act) : row;
        LinearLayout rec = ui.actionTile(Icons.Kind.MIC, act.getString(R.string.record));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.leftMargin = four ? 0 : ui.dp(8);
        second.addView(rec, lp);
        LinearLayout mine = ui.actionTile(Icons.Kind.PLAY, act.getString(R.string.my_voice));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        mp.leftMargin = ui.dp(8);
        second.addView(mine, mp);
        Runnable update = () -> {
            boolean on = voice.isRecording();
            ((TextView) rec.getChildAt(1)).setText(on ? R.string.stop : R.string.record);
            rec.setContentDescription(act.getString(on ? R.string.stop_recording : R.string.record_desc));
            mine.setEnabled(voice.hasRecording());
            mine.setAlpha(voice.hasRecording() ? 1f : 0.4f);
        };
        voice.setListener(update::run, key);
        update.run();
        rec.setOnClickListener(v -> voice.toggleRecording());
        mine.setOnClickListener(v -> voice.playMine());
        mine.setContentDescription(act.getString(R.string.my_voice_desc));
        if (!four) return row;
        LinearLayout both = new LinearLayout(act);
        both.setOrientation(LinearLayout.VERTICAL);
        both.setLayoutParams(rp);
        both.addView(row, full());
        LinearLayout.LayoutParams sp = full();
        sp.topMargin = ui.dp(8);
        both.addView(second, sp);
        return both;
    }

    /**
     * "Related words" by word kind (Luft → Adjective: luftig, luftleer …; Verb: lüften): a word of another kind
     * made from this one, as chips; tap one to look it up.
     */
    private void related(LinearLayout card, java.util.Map<String, List<String>> byKind, Lang lang) {
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(R.string.related_words);
        Ui.heading(h);
        LinearLayout.LayoutParams hp = full();
        hp.topMargin = ui.dp(14);
        card.addView(h, hp);
        for (java.util.Map.Entry<String, List<String>> e : byKind.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            if (!e.getKey().isEmpty()) {
                TextView k = ui.line(12, ui.sub, Ui.MEDIUM);
                k.setText(e.getKey());
                LinearLayout.LayoutParams kp = full();
                kp.topMargin = ui.dp(8);
                card.addView(k, kp);
            }
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(act);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(act);
            for (String w : e.getValue()) {
                TextView c = ui.line(15, ui.text, Ui.MEDIUM);
                c.setText(w);
                c.setGravity(Gravity.CENTER);
                c.setMinHeight(ui.dp(48));                      // the smallest reliable touch target
                c.setPadding(ui.dp(14), 0, ui.dp(14), 0);
                c.setBackground(ui.ripple(ui.outline(ui.surface, ui.line, 20), 20));
                c.setContentDescription(DetailSheets.marked(act.getString(R.string.suggestion_desc, w), w, lang));
                c.setOnClickListener(v -> host.openWord(w, lang));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = ui.dp(8);
                row.addView(c, lp);
            }
            hs.addView(row);
            LinearLayout.LayoutParams sp = full();
            sp.topMargin = ui.dp(4);
            card.addView(hs, sp);
        }
    }

    /** "Synonyms", "Opposites", "Common combinations": a chip for each; a tap looks it up. */
    private void chips(LinearLayout card, int label, List<String> words, Lang lang) {
        if (words.isEmpty()) return;
        TextView h = ui.line(13, ui.accent, Ui.MEDIUM);
        h.setText(label);
        Ui.heading(h);
        LinearLayout.LayoutParams hp = full();
        hp.topMargin = ui.dp(14);
        card.addView(h, hp);
        PracticeActivity.Flow row = new PracticeActivity.Flow(act, ui.dp(6));
        for (String w : words) {
            TextView c = ui.text(15, ui.text, Ui.MEDIUM);       // (a long combination takes a second line)
            c.setText(w);
            c.setGravity(Gravity.CENTER_VERTICAL);
            c.setMinHeight(ui.dp(48));                          // the smallest reliable touch target; drawn 40dp
            c.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
            c.setBackground(ui.touchInset(ui.ripple(ui.outline(ui.surface, ui.line, 20), 20), 4));
            c.setTextDirection(lang == Lang.FA ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
            // a shortened list of combinations: its first phrase, not the whole list
            String open = Meaning.lookupOf(w);
            c.setContentDescription(DetailSheets.marked(act.getString(R.string.suggestion_desc, open), open, lang));
            c.setOnClickListener(v -> host.openWord(open, lang));
            row.addView(c);
        }
        LinearLayout.LayoutParams tp = full();
        tp.topMargin = ui.dp(4);
        card.addView(row, tp);
    }

    private View loadingRow() {
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ui.round(ui.surface, 18));
        row.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
        ProgressBar p = new ProgressBar(act);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        row.addView(p, new LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)));
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(R.string.meaning_loading);
        t.setPadding(ui.dp(12), 0, 0, 0);
        row.addView(t);
        LinearLayout.LayoutParams lp = full();
        lp.bottomMargin = ui.dp(12);
        row.setLayoutParams(lp);
        return row;
    }

    private View note(String text, boolean retry, Runnable again) {
        LinearLayout row = new LinearLayout(act);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ui.round(ui.surface, 18));
        row.setPadding(ui.dp(18), ui.dp(10), ui.dp(10), ui.dp(10));
        TextView t = ui.text(15, ui.sub, Ui.REGULAR);
        t.setText(text);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (retry) {
            TextView b = ui.pill(act.getString(R.string.retry), false);
            b.setMinHeight(ui.dp(48));
            b.setOnClickListener(v -> again.run());
            row.addView(b);
        }
        LinearLayout.LayoutParams lp = full();
        lp.bottomMargin = ui.dp(12);
        row.setLayoutParams(lp);
        return row;
    }

    /** {@code v} with a speaker for {@code text} at its end, when there is a voice for the language. */
    private View say(View v, String text, Lang l) {
        return host.canSpeak(l) ? ui.withSpeaker(v, text, l) : v;
    }

    private LinearLayout.LayoutParams full() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
