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
    /** The modes to choose from (the chips; also what a kept setting may be). */
    static final int COUNT = 6;
    /** Mixed only, for a German noun reviewed a few times: "das Haus → die ___?", type the plural. */
    static final int PLURAL = 6;
    /** Mixed only, for a word reviewed a few times: see the meaning, say the word (speech recogniser). */
    static final int SPEAK = 7;
    /** Reviews after which a card may be asked as a plural or to be said. */
    static final int WELL_KNOWN = 3;

    /**
     * The mode for one card. Mixed: a new word is first seen as a flashcard; after that the card turns between
     * the other ways (which one depends on the word and how often it was reviewed, so it changes each time).
     * Listening needs a voice for the language; a sentence needs one ({@code hasSentence}).
     */
    static int forCard(int chosen, Notebook.Card c, boolean canSpeak, boolean hasSentence) {
        return forCard(chosen, c, canSpeak, hasSentence, false, false);
    }

    /**
     * As above; in Mixed, a card reviewed {@link #WELL_KNOWN} times or more is sometimes asked as its plural
     * ({@code hasPlural}: a German noun with one plural) or to be said ({@code canHear}: a speech recogniser).
     */
    static int forCard(int chosen, Notebook.Card c, boolean canSpeak, boolean hasSentence, boolean hasPlural, boolean canHear) {
        int m = chosen;
        if (sentence(c.word)) return ofSentence(m, c, canSpeak);
        int h = Math.abs(c.key().hashCode() % 997) + c.reps;
        if (m == MIXED && !c.isNew() && c.reps >= WELL_KNOWN) {
            if (hasPlural && h % 4 == 0) return PLURAL;
            // every seventh time, whatever the way due then: taken from the five ways below by the same count (h % 5),
            // it would always be the typing that it takes the place of
            if (canHear && h % 7 == 3) return SPEAK;
        }
        if (m == MIXED) {
            if (c.isNew()) return FLASH;
            int[] all = {REVERSE, TYPE, LISTEN, SENTENCE, FLASH};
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

    /** Words from which on a card is a sentence (or a whole phrase), not a word: "sich die Zähne putzen" is still one. */
    private static final int SENTENCE_WORDS = 5;

    /** Whether a card is a saved sentence ("Ich gehe heute ins Kino.", "Wie geht's?"), not a word or a short phrase. */
    static boolean sentence(String word) {
        String w = Text.clean(word == null ? "" : word);
        if (!w.contains(" ")) return false;
        char last = w.charAt(w.length() - 1);
        return last == '.' || last == '?' || last == '!' || w.split(" ").length >= SENTENCE_WORDS;
    }

    /**
     * The way a saved sentence is asked: a card to turn over (from the sentence, or from its meaning), or heard and
     * written. Never typed or said from its meaning: many sentences would be right, and only one is accepted.
     */
    private static int ofSentence(int chosen, Notebook.Card c, boolean canSpeak) {
        if (chosen == LISTEN) return canSpeak ? LISTEN : FLASH;
        if (chosen == REVERSE || chosen == TYPE) return REVERSE;
        if (chosen != MIXED || c.isNew() || !canSpeak) return FLASH;
        return (Math.abs(c.key().hashCode() % 997) + c.reps) % 3 == 0 ? LISTEN : FLASH;
    }

    /** True for the modes in which the answer is typed. */
    static boolean typed(int mode) {
        return mode == TYPE || mode == LISTEN || mode == SENTENCE || mode == PLURAL;
    }

    static final String NOTE_FORM = "form";
    /** A wrong article: followed by the right one ("article:das"). */
    static final String NOTE_ARTICLE = "article:";
    /** A German noun typed without its article where it is asked for: followed by the article ("missing:der"). */
    static final String NOTE_NO_ARTICLE = "missing:";
    /** A plural form typed with der or das: followed by it with die ("plural:die Kinder"); judged wrong. */
    static final String NOTE_PLURAL = "plural:";

    /**
     * As {@link #check(String, String, String, Lang, Nouns)}; {@code needArticle}: the article of a German noun
     * with one gender must be typed too (meaning first, listen: the noun is learned with its article). In a
     * sentence the sentence has its own article, so it is not asked for there.
     */
    static Dictation.Result check(String expected, String base, String typed, Lang lang, Nouns n, boolean needArticle) {
        Dictation.Result r = check(expected, base, typed, lang, n);
        if (!needArticle || lang != Lang.DE || r.grade == Dictation.Grade.WRONG || n == null) return r;
        if (r.note.startsWith(NOTE_ARTICLE) || expected.matches("(?i)(der|die|das) .+")) return r;
        String t = typed == null ? "" : typed.trim();
        if (t.matches("(?i)^(der|die|das)\\s+.+$")) return r;
        String a = articleOf(expected, n);
        return a == null ? r : new Dictation.Result(Dictation.Grade.ALMOST, NOTE_NO_ARTICLE + a, r.missed);
    }

    /**
     * The article of a German noun with one gender ("der" for Tisch), or null (no noun, several genders, plural
     * only, or a plural form: a card saved as "Kinder" is not asked "das", the article of Kind). Null too for the
     * form of an adjective that has no "der" before it: ein Angestellter, but der Angestellte.
     */
    static String articleOf(String word, Nouns n) {
        if (n == null || word == null || word.isEmpty() || !Character.isUpperCase(word.charAt(0))) return null;
        Nouns.Info info = singular(word, n);
        return info == null || info.pluralOnly || info.genders.size() != 1 || !info.weak.isEmpty() ? null : Nouns.article(info.genders.get(0));
    }

    /**
     * The noun data of {@code word} when it is the singular headword itself (Tisch, Haustür), else null: unknown,
     * or a plural form (Kinder, Tische, Haustüren), which {@link Nouns#lookup} also finds under its singular.
     */
    static Nouns.Info singular(String word, Nouns n) {
        if (n == null || word == null) return null;
        String w = Text.clean(word);
        if (w.isEmpty()) return null;
        Nouns.Info info = n.lookup(w);
        String cap = Character.toUpperCase(w.charAt(0)) + w.substring(1);
        return info != null && cap.equals(info.noun) ? info : null;
    }

    /** Whether the answer missed the article (wrong or left out): then "Again" is suggested, the gender not known yet. */
    static boolean articleMiss(Dictation.Result r) {
        return r.note.startsWith(NOTE_ARTICLE) || r.note.startsWith(NOTE_NO_ARTICLE);
    }

    /** The answer the buttons suggest for a judged answer: as for its grade, and Again for a missed article. */
    static int suggested(Dictation.Result r) {
        return articleMiss(r) ? Notebook.AGAIN : suggested(r.grade);
    }

    /**
     * The plural asked for a noun ("Häuser" for Haus), or null when it is not asked: a known German noun with
     * one gender and a plural of its own (not Mädchen → Mädchen, not a plural-only noun).
     */
    static String pluralOf(String word, Nouns n) {
        if (articleOf(word, n) == null || !PluralDrill.asked(word)) return null;
        Nouns.Info info = singular(word, n);
        String p = info.plural();
        return p.isEmpty() || !info.also.isEmpty() || p.equalsIgnoreCase(info.noun) || p.equalsIgnoreCase(word) ? null : p;
    }

    /**
     * What is typed once more after a miss, as the judge of that answer wants it: a plural with its die
     * ("die Häuser"), a noun asked with its {@code article} ("der Tisch"; null when it is not asked), else
     * the word as expected.
     */
    static String retypeForm(String expected, int mode, String article) {
        String e = expected == null ? "" : expected.trim();
        if (mode == PLURAL) return "die " + e;
        return article != null ? article + " " + e : e;
    }

    /**
     * A typed plural of {@code noun}: "Häuser" or "die Häuser" (the plural article is die; another one is wrong),
     * judged as in the plural drill ({@link PluralDrill#check}): the singular again is wrong (Lampe for Lampen), a
     * second plural is right (Kontos beside Konten). One wrong letter inside a longer plural is a slip; one in its
     * ending is not (Tischen for Tische).
     */
    static Dictation.Result checkPlural(String noun, String plural, String typed) {
        String t = Text.clean(typed == null ? "" : typed);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^(der|die|das)\\s+(.+)$").matcher(t);
        boolean die = true;
        if (m.matches()) {
            die = m.group(1).equalsIgnoreCase("die");
            t = m.group(2);
        }
        boolean[] missed = Dictation.missed(plural, t);
        String singular = SentenceFinder.stripArticle(Text.clean(noun), Lang.DE);
        int v = die ? PluralDrill.check(t, new PluralDrill.Item(singular, "", plural)) : PluralDrill.WRONG;
        if (v == PluralDrill.RIGHT) return new Dictation.Result(Dictation.Grade.RIGHT, "", new boolean[plural.length()]);
        if (v == PluralDrill.ALMOST)
            return new Dictation.Result(Dictation.Grade.ALMOST, t.equalsIgnoreCase(plural) ? Dictation.NOTE_CAPITAL : Dictation.NOTE_UMLAUT, missed);
        if (die && !t.equalsIgnoreCase(singular)) {
            Dictation.Result r = Dictation.check(plural, t, Lang.DE);
            String end = plural.substring(Math.max(0, plural.length() - 2));
            if (r.grade == Dictation.Grade.ALMOST && t.toLowerCase(Locale.ROOT).endsWith(end.toLowerCase(Locale.ROOT))) return r;
        }
        return new Dictation.Result(Dictation.Grade.WRONG, "", missed);
    }

    /**
     * "Haus = house · Hause = home": a wrong typed word that is another word, its meaning next to the card's, so
     * the two are told apart. Null when the typed word has no meaning known or is the card's word.
     */
    static String contrast(String typed, String typedMeaning, String word, String meaning) {
        String t = Text.clean(typed == null ? "" : typed), m = Text.clean(typedMeaning == null ? "" : typedMeaning);
        if (t.isEmpty() || m.isEmpty() || t.equalsIgnoreCase(Text.clean(word))) return null;
        String own = Text.clean(meaning == null ? "" : meaning);
        if (own.equalsIgnoreCase(m)) return null;
        return t + " = " + m + (own.isEmpty() ? "" : " · " + Text.clean(word) + " = " + own);
    }

    /** What may be heard for a word said: the word, without its article, and a noun with its article. */
    static java.util.List<String> sayable(String word, Lang lang, Nouns n) {
        java.util.List<String> ok = new java.util.ArrayList<>();
        String w = Text.clean(word);
        ok.add(w);
        String bare = SentenceFinder.stripArticle(w, lang);
        if (!bare.equals(w)) ok.add(bare);
        String a = lang == Lang.DE ? articleOf(bare, n) : null;
        if (a != null) ok.add(a + " " + bare);
        return ok;
    }

    /**
     * A typed word judged against the expected one. German: the article may be typed or left out; a wrong
     * article is only "almost". In a sentence, the word's dictionary form for the form the sentence needs
     * (Haus for Häuser) is "almost".
     */
    static Dictation.Result check(String expected, String base, String typed, Lang lang, Nouns n) {
        String t = typed == null ? "" : typed.trim();
        String article = null;
        // "to go" for go, as it is often learned
        if (lang == Lang.EN && t.matches("(?i)to\\s+\\S.*") && !expected.matches("(?i)to .+")
                && Dictation.check(expected, t, lang).grade == Dictation.Grade.WRONG) t = t.replaceFirst("(?i)^to\\s+", "");
        java.util.regex.Matcher own = java.util.regex.Pattern.compile("(?i)^(der|die|das)\\s+(.+)$").matcher(expected);
        if (lang == Lang.DE && own.matches()) {
            // saved with its article ("das Leben"): "Leben" or "die Leben" misses the article, not the word
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^(der|die|das)\\s+(.+)$").matcher(t);
            boolean with = m.matches();
            // the die of a plural (die Leute) has nothing to learn: it may be left out, as on a card "Kinder"
            if (!with && plural(own.group(2), n)) return Dictation.check(own.group(2), t, lang);
            if (!with || !m.group(1).equalsIgnoreCase(own.group(1))) {
                Dictation.Result bare = Dictation.check(own.group(2), with ? m.group(2) : t, lang);
                if (bare.grade != Dictation.Grade.WRONG)
                    return new Dictation.Result(Dictation.Grade.ALMOST, (with ? NOTE_ARTICLE : NOTE_NO_ARTICLE)
                            + own.group(1).toLowerCase(Locale.ROOT), Dictation.missed(expected, t));
            }
        }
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
            Nouns.Info info = singular(expected, n);
            if (info != null && info.genders.size() == 1 && !Nouns.article(info.genders.get(0)).equals(article))
                return new Dictation.Result(Dictation.Grade.ALMOST, NOTE_ARTICLE + Nouns.article(info.genders.get(0)),
                        Dictation.missed(expected, t));
            // a plural form (Kinder) has the plural article die, not its singular's (das Kind): another one is
            // wrong, as in the plural drill (checkPlural)
            if (info == null && !article.equals("die") && pluralForm(expected, n))
                return new Dictation.Result(Dictation.Grade.WRONG, NOTE_PLURAL + "die " + Text.clean(expected), Dictation.missed(expected, t));
        }
        return r;
    }

    /** As {@link #check} for a word that was heard: written in digits (20 for zwanzig) it was heard right. */
    static Dictation.Result heard(String expected, String base, String typed, Lang lang, Nouns n) {
        Dictation.Result r = check(expected, base, typed, lang, n);
        if (r.grade != Dictation.Grade.WRONG) return r;
        Dictation.Result digits = Dictation.heard(expected, typed, lang);
        return digits.grade == Dictation.Grade.WRONG ? r : digits;
    }

    /** Whether {@code word} is the plural form of a German noun (Kinder, Tische, Haustüren), not a singular. */
    static boolean pluralForm(String word, Nouns n) {
        String w = Text.clean(word == null ? "" : word);
        if (n == null || w.isEmpty() || singular(w, n) != null) return false;
        Nouns.Info info = n.lookup(w);
        String cap = Character.toUpperCase(w.charAt(0)) + w.substring(1);
        return info != null && info.isPlural(cap);
    }

    /** Whether {@code word} is a plural: a plural form (Kinder), or a noun used only so (Leute). */
    static boolean plural(String word, Nouns n) {
        Nouns.Info info = singular(word, n);
        return info != null ? info.pluralOnly : pluralForm(word, n);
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

    /** The one word of a card left out of a sentence ("der Tisch": Tisch; "sich freuen": freuen), or "" for a phrase. */
    private static String gapOf(String word, Lang lang) {
        String w = Text.clean(word);
        if (lang == Lang.DE) w = w.replaceFirst("(?i)^(der|die|das|sich) ", "");
        if (lang == Lang.EN) w = w.replaceFirst("(?i)^to ", "");
        return w.contains(" ") ? "" : w;
    }

    /** Whether a card is one word that a sentence can leave out (a phrase never is: no sentence is looked for). */
    static boolean gapWord(String word, Lang lang) {
        return word != null && !gapOf(word, lang).isEmpty();
    }

    /**
     * A German noun is written with a capital, a verb or an adjective without one (but at the start of a sentence):
     * "Seit gestern" has no form of Seite, "das Leben" none of leben.
     */
    private static boolean otherWord(String w, String sentence, int at) {
        boolean capital = Character.isUpperCase(sentence.charAt(at));
        if (Character.isUpperCase(w.charAt(0))) return !capital;
        return Character.isLowerCase(w.charAt(0)) && capital && !sentence.substring(0, at).matches("(?s)\\P{L}*|.*[.!?:]\\P{L}*");
    }

    static Cloze cloze(String sentence, String word, Lang lang) {
        if (sentence == null || word == null) return null;
        String w = gapOf(word, lang);
        if (w.isEmpty()) return null;
        for (int[] p : Examples.find(sentence, w)) {
            if (lang == Lang.DE && otherWord(w, sentence, p[0])) continue;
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
            if (lang == Lang.DE && otherWord(w, sentence, m.start())) continue;
            // the bare stem of a noun in -e is no form of it (Seite: "Seit")
            if (lang == Lang.DE && Character.isUpperCase(w.charAt(0)) && low.equals(stem) && !low.equals(w.toLowerCase(Locale.ROOT))) continue;
            if (low.startsWith(stem) && inflection(stem, low.substring(stem.length())))
                return new Cloze(sentence.substring(0, m.start()), tok, sentence.substring(m.end()));
        }
        return null;
    }
}
