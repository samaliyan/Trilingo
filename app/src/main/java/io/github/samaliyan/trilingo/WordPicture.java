package io.github.samaliyan.trilingo;

import android.graphics.Bitmap;

import java.io.IOException;

/**
 * The picture of a word as the word of the day's card gets it (the meaning page's picture: its own page's
 * picture, a drawing for an adverb, a verb or a quality, a photo tagged with exactly that word), for that card
 * and for the back of a review card. The searches run off the main thread (in {@link Net#run}); what a review
 * found for a word is kept for the app run, on the main thread.
 */
final class WordPicture {
    private WordPicture() {
    }

    /**
     * The picture for {@code l}: {bitmap or null, address or {@link WordOfDay#NONE} or null, source}. A null
     * address: a source did not answer (asked again later); NONE: every source answered and none had one, or the
     * address does not give a picture. Off the main thread. Throws when there is no internet.
     */
    static Object[] find(Lookup l) throws IOException {
        Meaning text = MeaningSource.loadText(l, Net::get, Lexicon.resolver());
        Meaning p = text == null ? null : MeaningSource.loadPicture(text, l, Net::get, Lexicon.resolver(), MeaningSource.PICTURE_TIME);
        if (p == null || p.image.isEmpty()) {
            // every source answered and none had a picture: not asked again; else (a source did not answer)
            // asked again later
            boolean sure = text != null && !text.incomplete && p != null && !p.incomplete;
            return new Object[]{null, sure ? WordOfDay.NONE : null, "partial"};
        }
        String url = Meaning.fileUrl(p.image, 400);
        if (url.startsWith("http://")) url = "https://" + url.substring(7);
        return download(url, p.imageSource);
    }

    /** The picture at {@code url} (by {@code source}), as {@link #find} gives it. Off the main thread. */
    static Object[] download(String url, String source) throws IOException {
        try {
            return new Object[]{Net.bitmap(url, 700), url, source};
        } catch (IOException e) {
            // the address answers, but not with a picture: none; no internet: tried again later
            String m = String.valueOf(e.getMessage());
            boolean gone = m.startsWith("HTTP 4") && !m.startsWith("HTTP 429");   // 429: too many asks, later
            if (gone || m.equals("not a picture") || m.equals("too big")) return new Object[]{null, WordOfDay.NONE, ""};
            throw e;
        }
    }

    /** The picture a review found per "lang|word": {address, source}, or {NONE, ""} for none. Main thread only. */
    private static final SentenceFinder.Lru<String, String[]> SEEN = new SentenceFinder.Lru<>(500);
    /** The words whose picture is being looked for now. Main thread only. */
    private static final java.util.Set<String> LOADING = new java.util.HashSet<>();

    /** Gives a word's picture on the main thread: the bitmap and its source. */
    interface Shown {
        void shown(Bitmap b, String source);
    }

    /**
     * The picture of {@code word} in {@code lang} for a review card, when it has one: at once from memory (then
     * {@code shown} is called before this returns), else looked for in the background as the day card does; a
     * word found to have none is not asked again this app run. Nothing is called when there is none or the
     * search failed. {@code online}: whether to ask the internet at all. Main thread only.
     */
    static void forWord(Lang lang, String word, boolean online, Shown shown) {
        String key = lang.code + "|" + word;
        String[] seen = SEEN.get(key);
        if (seen != null) {
            if (WordOfDay.NONE.equals(seen[0])) return;
            Bitmap b = Net.cachedBitmap(seen[0]);
            if (b != null) {
                shown.shown(b, seen[1]);
                return;
            }
        }
        if (!online || !LOADING.add(key)) return;
        Net.run(() -> {
            if (seen != null) return download(seen[0], seen[1]);
            String w = lang == Lang.DE ? Lexicon.germanCase(word) : word;
            Dict dict = Lexicon.dict(lang);
            Lookup l = dict == null ? null : dict.lookup(w, System.currentTimeMillis());
            // no picture of a small word (a pronoun's photo is of its letters on a sign): the day card's rules
            if (l == null || !WordOfDay.picturable(WordOfDay.kind(l))) return new Object[]{null, WordOfDay.NONE, ""};
            return find(l);
        }, (r, err) -> {
            LOADING.remove(key);
            if (r == null || r[1] == null) return;           // no internet, or a source did not answer: later
            String url = (String) r[1];
            SEEN.put(key, new String[]{url, r[2] == null ? "" : (String) r[2]});
            if (r[0] != null) shown.shown((Bitmap) r[0], (String) r[2]);
        });
    }
}
