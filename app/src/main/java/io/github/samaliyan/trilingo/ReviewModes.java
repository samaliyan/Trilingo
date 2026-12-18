package io.github.samaliyan.trilingo;

import java.util.Locale;

/**
 * The ways a saved word can be reviewed, and how a typed answer is judged. Pure Java.
 *
 * Recalling a word (typing it, hearing it, finding it in a sentence) fixes it better than recognising it; the
 * modes follow what Anki (type-in cards), Duolingo and Clozemaster do: the same word asked from several sides.
 */
final class ReviewModes {
    private ReviewModes() {}

    /** Word → meaning (flip). */
    static final int FLASH = 0;
    /** Meaning → which word (flip). */
    static final int REVERSE = 1;
    /** Meaning → type the word. */
    static final int TYPE = 2;
    /** Hear the word → type it. */
    static final int LISTEN = 3;
    /** A real sentence with a gap → type the missing word. */
    static final int SENTENCE = 4;
    /** A different mode for each card. */
    static final int MIXED = 5;
    static final int COUNT = 6;

    /**
     * The mode for one card. Mixed: a new word is first seen as a flashcard; after that the card turns between
     * the other ways (which one depends on the word and how often it was reviewed, so it changes each time).
     * Listening needs a voice for the language; a sentence needs one ({@code hasSentence}).
     */
    static int forCard(int chosen, Notebook.Card c, boolean canSpeak, boolean hasSentence) {
        int m = chosen;
        if (m == MIXED) {
            if (c.isNew()) return FLASH;
            int[] all = {REVERSE, TYPE, LISTEN, SENTENCE, FLASH};
            int h = Math.abs(c.key().hashCode() % 997) + c.reps;
            for (int i = 0; i < all.length; i++) {
                int x = all[(h + i) % all.length];
                if (x == LISTEN && !canSpeak || x == SENTENCE && !hasSentence) continue;
                return x;
            }
            return FLASH;
        }
        if (m == LISTEN && !canSpeak) return TYPE;
        if (m == SENTENCE && !hasSentence) return TYPE;
        return m;
    }

    /** True for the modes in which the answer is typed. */
    static boolean typed(int mode) {
        return mode == TYPE || mode == LISTEN || mode == SENTENCE;
    }

    static final String NOTE_FORM = "form";
    /** A wrong article: followed by the right one ("article:das"). */
    static final String NOTE_ARTICLE = "article:";

    /**
     * A typed word judged against the expected one. German: the article may be typed or left out; a wrong
     * article is only "almost". In a sentence, the word's dictionary form for the form the sentence needs
     * (Haus for Häuser) is "almost".
     */
    static Dictation.Result check(String expected, String base, String typed, Lang lang, Nouns n) {
        String t = typed == null ? "" : typed.trim();
        String article = null;
        if (lang == Lang.DE) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^(der|die|das)\\s+(.+)$").matcher(t);
            if (m.matches() && !expected.matches("(?i)(der|die|das) .+")) {
                article = m.group(1).toLowerCase(Locale.ROOT);
                t = m.group(2);
            }
        }
        Dictation.Result r = Dictation.check(expected, t, lang);
        if (r.grade == Dictation.Grade.WRONG && base != null && !base.equalsIgnoreCase(expected)
                && Dictation.check(base, t, lang).grade == Dictation.Grade.RIGHT)
            return new Dictation.Result(Dictation.Grade.ALMOST, NOTE_FORM, Dictation.missed(expected, t));
        if (article != null && r.grade != Dictation.Grade.WRONG && lang == Lang.DE) {
            Nouns.Info info = n == null ? null : n.lookup(expected);
            if (info != null && info.genders.size() == 1 && !Nouns.article(info.genders.get(0)).equals(article))
                return new Dictation.Result(Dictation.Grade.ALMOST, NOTE_ARTICLE + Nouns.article(info.genders.get(0)),
                        Dictation.missed(expected, t));
        }
        return r;
    }

    /** The answer the buttons suggest for a typed answer: right or almost → Good, wrong → Again. */
    static int suggested(Dictation.Grade g) {
        return g == Dictation.Grade.WRONG ? Notebook.AGAIN : Notebook.GOOD;
    }

    /** A sentence with one word taken out. */
    static final class Cloze {
        final String before, answer, after;

        Cloze(String before, String answer, String after) {
            this.before = before;
            this.answer = answer;
            this.after = after;
        }

        String gapped() {
            return before + "_____" + after;
        }
    }

    /**
     * The word taken out of the sentence: the word itself, or (German and English) a form of it that starts the
     * same (Häuser for Haus is not found; gehst for gehen, houses for house are). Null when it is not there.
     */
    /** What may follow the stem in a form of the word (gehst, gehen, houses, walked), not another word (geheim, Gehalt). */
    private static final java.util.regex.Pattern INFLECTION = java.util.regex.Pattern.compile(
            "|e|en|end|ende|er|ern|es|et|em|n|s|st|est|t|te|ten|tet|test|ete|eten|etet|etest|ste|sten|ster|stes|stem|ed|d|ing|ies|ied");

    /** An ending of a form, also after the stem's last letter doubled (stopped, planned, running). */
    private static boolean inflection(String stem, String ending) {
        if (INFLECTION.matcher(ending).matches()) return true;
        char last = stem.charAt(stem.length() - 1);
        return ending.length() > 1 && ending.charAt(0) == last && "bdgklmnprtz".indexOf(last) >= 0
                && ending.substring(1).matches("ed|ing|er|ers|est");
    }

    static Cloze cloze(String sentence, String word, Lang lang) {
        if (sentence == null || word == null) return null;
        String w = Text.clean(word);
        if (lang == Lang.DE) w = w.replaceFirst("(?i)^(der|die|das|sich) ", "");
        if (lang == Lang.EN) w = w.replaceFirst("(?i)^to ", "");
        if (w.isEmpty() || w.contains(" ")) return null;
        java.util.List<int[]> at = Examples.find(sentence, w);
        if (!at.isEmpty()) {
            int[] p = at.get(0);
            return new Cloze(sentence.substring(0, p[0]), sentence.substring(p[0], p[1]), sentence.substring(p[1]));
        }
        if (lang == Lang.FA || w.length() < 4) return null;
        String stem = w.toLowerCase(Locale.ROOT);
        stem = stem.substring(0, stem.length() - (stem.endsWith("en") || stem.endsWith("e") ? (stem.endsWith("en") ? 2 : 1) : 0));
        if (stem.length() < 3) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\p{L}+").matcher(sentence);
        while (m.find()) {
            String tok = m.group();
            String low = tok.toLowerCase(Locale.ROOT);
            if (low.startsWith(stem) && inflection(stem, low.substring(stem.length())))
                return new Cloze(sentence.substring(0, m.start()), tok, sentence.substring(m.end()));
        }
        return null;
    }
}
