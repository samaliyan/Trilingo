package io.github.samaliyan.trilingo;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The answers kept on the phone for words looked up before, apart from Recent: a word seen once is shown at once and
 * without internet, also when it is long gone from the list. Decided here: which answer is worth keeping, which kept one
 * is for the word typed now, and when it is asked for again (an answer of an older version of the app is shown, and asked
 * for once more when there is internet). Where they lie is the {@link Shelf}'s business. Pure Java.
 */
final class AnswerMemory {
    /** So many words are kept; the one not looked at for the longest time goes first. */
    static final int MAX = 5000;

    /** One kept answer: the lookup as {@link Lookup#toJson}, and the build of the app that asked for it (0: to be asked again). */
    static final class Row {
        final String json;
        final long version;

        Row(String json, long version) {
            this.json = json;
            this.version = version;
        }
    }

    /** Where the answers lie. */
    interface Shelf {
        /** The answers whose word has these letters ({@link Text#key}), the one used last first. */
        List<Row> find(String letters);

        void put(String key, String letters, Row row);

        /** Used now: its place in the order, nothing else. */
        void touch(String key);

        void version(String letters, long version);

        void remove(String key);
    }

    /** An answer found; {@code old}: to be asked for again when there is internet. */
    static final class Kept {
        final Lookup lookup;
        final boolean old;

        Kept(Lookup lookup, boolean old) {
            this.lookup = lookup;
            this.old = old;
        }
    }

    private final Shelf shelf;
    private final long version;

    AnswerMemory(Shelf shelf, long version) {
        this.shelf = shelf;
        this.version = version;
    }

    /**
     * A word or short phrase with a translation service's whole answer: not a sentence, not what the phone translated or
     * the built-in dictionary has anyway, not a typo's answer, not the text given back.
     */
    static boolean worth(Lookup l) {
        return l != null && LookupRun.whole(l) && !l.hasSuggestion() && !LongText.kept(l.query) && MeaningSource.word(l) != null
                && (Services.NAMES[Services.GOOGLE].equals(l.service) || backup(l)) && !Answers.echoes(l);
    }

    private static boolean backup(Lookup l) {
        return Services.NAMES[Services.MYMEMORY].equals(l.service);
    }

    /** The answer kept for the word as it is read, else as it was typed ("the dog"), by the rules Recent has ({@link Answers#kept}). */
    Kept find(String word, String typed, Lang known, UnaryOperator<String> germanCase) {
        Kept k = find(word, known, germanCase);
        if (k == null && typed.length() > word.length() && Text.key(typed).contains(Text.key(word))) k = find(typed, known, null);
        return k;
    }

    private Kept find(String q, Lang known, UnaryOperator<String> germanCase) {
        for (Row r : shelf.find(Text.key(q))) {
            Lookup l = read(r);
            if (l != null && History.isFor(l, q, known) && (germanCase == null || Answers.sameWord(l, q, germanCase)))
                return new Kept(l, r.version != version);
        }
        return null;
    }

    private static Lookup read(Row r) {
        try {
            return Lookup.fromJson(Json.parse(r.json));
        } catch (RuntimeException e) {
            return null;                    // damaged: asked for again
        }
    }

    /**
     * Keeps an answer that was shown. {@code again}: it is one of this memory, only looked at once more; {@code open}: it
     * may not be the last word on it, and is asked for again next time.
     */
    void keep(Lookup l, boolean again, boolean open) {
        if (!worth(l)) return;
        if (again) {
            shelf.touch(l.key());
            return;
        }
        // the backup's one word does not take the place of the meanings
        if (backup(l) && l.sense.isEmpty()) for (Row r : shelf.find(Text.key(l.query))) {
            Lookup have = read(r);
            if (have != null && have.key().equals(l.key()) && !backup(have)) {
                shelf.touch(l.key());
                return;
            }
        }
        shelf.put(l.key(), Text.key(l.query), new Row(l.toJson(), open ? 0 : version));
    }

    /** This text was asked for again: what is kept for it is of this version. */
    void fresh(String query) {
        shelf.version(Text.key(query), version);
    }

    /** What is kept for this text may be a wrong meaning still. */
    void open(String query) {
        shelf.version(Text.key(query), 0);
    }

    /** It turned out to be no answer. */
    void forget(Lookup l) {
        shelf.remove(l.key());
    }
}
