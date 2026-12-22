package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The pure part of finding an example sentence for a word in the app's own sentences (situation phrases,
 * conversations, stories), offline: the word as a card has it without its article, the forms to look for, the
 * sources built once per language and level, and a small cache of what was found. The search itself is
 * {@link WordOfDay#example(List, List)}. Pure Java.
 */
final class SentenceFinder {
    private SentenceFinder() {
    }

    /** How many words' examples are kept (found or not) for the app run. */
    static final int CACHE = 300;

    /**
     * The word without the article it was saved with: "der Tisch" is looked for as "Tisch" (also "die", "das",
     * "ein", "eine"); in English "the", "a", "an" and the "to" of an infinitive ("to go"). A word of only an
     * article, or of another language, stays as it is.
     */
    static String stripArticle(String word, Lang lang) {
        if (word == null) return "";
        String w = word.trim();
        int sp = w.indexOf(' ');
        if (sp <= 0) return w;
        String first = w.substring(0, sp).toLowerCase(Locale.ROOT);
        String rest = w.substring(sp + 1).trim();
        if (rest.isEmpty()) return w;
        boolean article = lang == Lang.DE ? first.equals("der") || first.equals("die") || first.equals("das")
                || first.equals("ein") || first.equals("eine")
                : lang == Lang.EN && (first.equals("the") || first.equals("a") || first.equals("an") || first.equals("to"));
        return article ? rest : w;
    }

    /**
     * The forms to look for, the word first: then its plural ({@code plural}, may be empty or null), the
     * regular English plural ({@code englishPlural}, may be null), then a verb's forms ({@code verbForms},
     * may be null). Empty forms and repeats are left out; empty when the word is empty.
     */
    static List<String> forms(String word, String plural, String englishPlural, List<String> verbForms) {
        List<String> out = new ArrayList<>();
        String w = word == null ? "" : word.trim();
        if (w.isEmpty()) return out;
        out.add(w);
        add(out, plural);
        add(out, englishPlural);
        if (verbForms != null) for (String f : verbForms) add(out, f);
        return out;
    }

    private static void add(List<String> out, String f) {
        if (f == null) return;
        String t = f.trim();
        if (!t.isEmpty() && !out.contains(t)) out.add(t);
    }

    /**
     * The sentences to look in, the best kind first (as the word of the day does): the situation phrases,
     * the conversations, the stories up to {@code level}, then the harder stories (for A1 and A2 those of the next
     * level only: a B2 sentence teaches a beginner nothing).
     */
    static List<List<Stories.Line>> sources(List<Phrases.Situation> phrases, List<Dialogues.Dialogue> dialogues,
                                            List<Stories.Story> stories, Lang lang, String level) {
        List<List<Stories.Line>> sources = new ArrayList<>();
        sources.add(Phrases.lines(phrases, lang));
        sources.add(Dialogues.lines(dialogues, lang));
        List<Stories.Story> upTo = Stories.upTo(stories, level);
        List<Stories.Story> above = new ArrayList<>(stories);
        above.removeAll(upTo);
        int at = Dialogues.LEVELS.indexOf(level);
        if (at == 0 || at == 1) above.retainAll(Stories.upTo(stories, Dialogues.LEVELS.get(at + 1)));
        sources.add(Stories.sentences(upTo, "C2", 0, 99));
        sources.add(Stories.sentences(above, "C2", 0, 99));      // a harder story only when none is
        return Collections.unmodifiableList(sources);
    }

    /** The sources last built per "lang|level", with the lists they were built from (the content is loaded once). */
    private static final Map<String, Object[]> SOURCES = new java.util.HashMap<>();

    /** {@link #sources}, built once per language and level as long as the content lists stay the same. */
    static List<List<Stories.Line>> cachedSources(List<Phrases.Situation> phrases, List<Dialogues.Dialogue> dialogues,
                                                  List<Stories.Story> stories, Lang lang, String level) {
        String key = lang.code + "|" + level;
        synchronized (SOURCES) {
            Object[] c = SOURCES.get(key);
            if (c != null && c[0] == phrases && c[1] == dialogues && c[2] == stories) {
                @SuppressWarnings("unchecked") List<List<Stories.Line>> s = (List<List<Stories.Line>>) c[3];
                return s;
            }
        }
        List<List<Stories.Line>> s = sources(phrases, dialogues, stories, lang, level);
        synchronized (SOURCES) {
            SOURCES.put(key, new Object[]{phrases, dialogues, stories, s});
        }
        return s;
    }

    /** An example found: the sentence (null: none fits) and the forms its word was looked for with. */
    static final class Found {
        final Stories.Line line;
        final List<String> forms;

        Found(Stories.Line line, List<String> forms) {
            this.line = line;
            this.forms = forms == null ? Collections.<String>emptyList() : Collections.unmodifiableList(new ArrayList<>(forms));
        }
    }

    /** The example for {@code forms} (the word first) in {@code sources}; never null, its line null when none fits. */
    static Found find(List<String> forms, List<List<Stories.Line>> sources) {
        return new Found(WordOfDay.example(forms, sources), forms);
    }

    /** The cache key of a word's example: "lang|level|word". */
    static String key(Lang lang, String level, String word) {
        return lang.code + "|" + level + "|" + (word == null ? "" : word.trim());
    }

    private static final Lru<String, Found> FOUND = new Lru<>(CACHE);

    /** The example kept for {@code key} ({@link #key}), or null when it was not looked for yet. */
    static Found cached(String key) {
        synchronized (FOUND) {
            return FOUND.get(key);
        }
    }

    /** Keeps what was found for {@code key} (also that nothing fits). */
    static void keep(String key, Found f) {
        if (f == null) return;
        synchronized (FOUND) {
            FOUND.put(key, f);
        }
    }

    /** Forgets every kept example (for the tests). */
    static void clear() {
        synchronized (FOUND) {
            FOUND.clear();
        }
        synchronized (SOURCES) {
            SOURCES.clear();
        }
    }

    /**
     * A map that keeps at most {@code max} entries, dropping the one used least recently. Not thread-safe by
     * itself.
     */
    static final class Lru<K, V> extends LinkedHashMap<K, V> {
        private static final long serialVersionUID = 1L;
        private final int max;

        Lru(int max) {
            super(16, 0.75f, true);
            this.max = Math.max(1, max);
        }

        @Override protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
            return size() > max;
        }
    }
}
