package io.github.samaliyan.trilingo;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The built-in word data (word lists of the three languages, German nouns), loaded once per process
 * in the background. Until it is loaded every method answers "nothing", so the screen never waits for it.
 */
final class Lexicon {
    private Lexicon() { }

    private static volatile Words en, de, fa;
    private static volatile Nouns nouns;
    private static volatile Phrasal phrasal;
    private static volatile Grammar grammar;
    private static volatile PlacementQuestions placement;
    private static volatile CourseThemes themes;
    /** The loading thread is done, with or without every list. */
    private static volatile boolean finished;
    private static volatile Levels enLevels, deLevels;
    private static volatile Dict enDict, deDict;
    private static volatile Resolver resolver;
    /** The language being learned (see {@link Resolver#forLearner}); null until known. */
    private static volatile Lang learning;
    private static boolean started;
    private static final List<Runnable> waiting = new ArrayList<>();
    private static final java.util.concurrent.CountDownLatch LOADED = new java.util.concurrent.CountDownLatch(1);

    /**
     * Waits (on a worker thread) until the lists are loaded, at most {@code ms}: the language of a search is
     * decided with them, not left to the service (which took "put on" for German).
     */
    static void await(long ms) {
        try {
            LOADED.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * True once the loading thread is done, with or without every list (a damaged or missing asset leaves
     * its part empty): a screen that waits for the lists can stop waiting and show what there is.
     */
    static boolean loaded() {
        return finished;
    }

    /**
     * Starts loading (once). {@code done} runs on the loading thread when everything is there; when it is
     * there already, at once on the calling thread (outside the lock, so it may call back into Lexicon).
     */
    static void load(Context c, Runnable done) {
        synchronized (Lexicon.class) {
            if (!finished) {
                if (done != null) waiting.add(done);
                if (started) return;
                started = true;
                start(c.getApplicationContext());
                return;
            }
        }
        if (done != null) done.run();                 // loaded (or all that could be): not under the lock
    }

    /** The loading thread. Each asset is read on its own: a damaged one leaves only its own part empty. */
    private static void start(Context app) {
        AssetManager am = app.getAssets();
        new Thread(() -> {
            try {
                try {
                    if (learning == null) learning = new Store(app).learning();
                } catch (RuntimeException e) {
                    // not known: a word both languages have is left to the service
                }
                // without a list the app works as before (no suggestions, no articles)
                en = read(() -> Words.read(Lang.EN, am.open("words_en.txt")));
                de = read(() -> Words.read(Lang.DE, am.open("words_de.txt")));
                fa = read(() -> Words.read(Lang.FA, am.open("words_fa.txt")));
                phrasal = read(() -> Phrasal.read(am.open("phrasal_en.txt")));
                nouns = read(() -> Nouns.read(am.open("de_nouns.txt")));
                // no false-friend notes / word groups / levels shown without theirs
                FalseFriends ff = read(() -> FalseFriends.read(am.open("false_friends.txt")));
                if (ff != null) FalseFriends.set(ff);
                Topics topics = read(() -> Topics.read(am.open("topics.txt")));
                if (topics != null) Topics.set(topics);
                Homographs two = read(() -> Homographs.read(am.open("meanings.txt")));
                if (two != null) Homographs.set(two);
                enLevels = read(() -> Levels.read(am.open("levels_en.txt")));
                deLevels = read(() -> Levels.read(am.open("levels_de.txt")));
                // no offline dictionary: answers come from the translation service only. The Persian index is
                // built here, before the dictionary is published, so the first Persian word typed does not
                // freeze the screen while it is built (a second or two on a phone).
                enDict = read(() -> warm(Dict.read(Lang.EN, am.open("dict_en.txt"))));
                deDict = read(() -> warm(Dict.read(Lang.DE, am.open("dict_de.txt"))));
                try {
                    Resolver r = new Resolver(en, de, nouns, enDict, deDict);
                    r.learning = learning;
                    r.phrasal = phrasal;
                    r.explained = read(() -> SmallWords.read(am.open("small_words.txt")));
                    resolver = r;
                    Notebook.shown = (l, w) -> r.bare(w, l);
                    Notebook.lists = r;
                    Senses.pairs = Senses.lex(enDict, deDict);
                    Notebook.meanings = Lexicon::senses;
                    Polish.persianWords = fa;
                    Engine.polish = new Polish(enDict, deDict, en, de, nouns);
                    OtherWord.english = enDict;
                    OtherWord.german = deDict;
                    OtherWord.englishWords = en;
                    OtherWord.germanWords = de;
                } catch (RuntimeException e) {
                    // a damaged list: the app goes on without it, and no screen waits for it forever
                }
                themes = read(() -> CourseThemes.read(am.open("course_themes.txt")));      // none: the most common words first
                grammar = readGrammar(am);
                PlacementQuestions test = read(() -> PlacementQuestions.read(am.open("placement.txt")));
                placement = test == null ? new PlacementQuestions(new ArrayList<>()) : test;
            } catch (OutOfMemoryError e) {
                // too little memory for the lists: the app goes on without what was not loaded yet
            } finally {
                // whatever happened, no screen (and no worker in await) waits for the lists forever
                LOADED.countDown();
                List<Runnable> run;
                synchronized (Lexicon.class) {
                    finished = true;
                    run = new ArrayList<>(waiting);
                    waiting.clear();
                }
                for (Runnable r : run) r.run();
            }
            // no screen waits for these: they are only needed for a Persian verb form looked up without internet
            try {
                Resolver r = resolver;
                if (r != null) r.verbForms();
            } catch (RuntimeException | OutOfMemoryError e) {
                // made when they are asked for
            }
        }, "lexicon").start();
    }

    /** Reads one asset; null when it is missing or damaged. */
    private static <T> T read(Asset<T> a) {
        try {
            return a.read();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** One asset's reading. */
    private interface Asset<T> {
        T read() throws IOException;
    }

    private static Dict warm(Dict d) {
        d.warmPersian();
        return d;
    }

    static Words words(Lang l) {
        switch (l) {
            case EN: return en;
            case DE: return de;
            default: return fa;
        }
    }

    /** The lists {@link WordCheck} asks. */
    static final WordCheck.Lists LISTS = new WordCheck.Lists() {
        @Override public Words words(Lang l) {
            return Lexicon.words(l);
        }

        @Override public Nouns nouns() {
            return Lexicon.nouns();
        }

        @Override public Dict dict(Lang l) {
            return Lexicon.dict(l);
        }

        @Override public Resolver resolver() {
            return Lexicon.resolver();
        }
    };

    static final Fixes FIXES = new Fixes(LISTS);

    static Nouns nouns() {
        return nouns;
    }

    /** The meanings "Which meaning?" offers for a lookup; empty when it has one only. */
    static List<Senses.Option> senses(Lookup l) {
        if (Resolver.NUMBER.equals(l.service)) return java.util.Collections.emptyList();
        Phrasal ph = phrasal;
        String several = ph == null || l.source != Lang.EN ? null : ph.meaning(Text.clean(l.query).toLowerCase(java.util.Locale.ROOT));
        List<Senses.Option> out = Senses.offered(l, several, dict(l.source), dict(Lang.EN), dict(Lang.DE), words(Lang.DE));
        // a noun looked up in its plural (Geschäfte, springs): its meanings in the plural
        return out.isEmpty() ? PluralMeanings.of(l, nouns, dict(Lang.DE), dict(Lang.EN)) : out;
    }

    /**
     * {@code l} with the meaning the word was opened with ({@code meaning}: a saved card's, a word group's), when the
     * translation is of another one; as it is when it already is that one, or none of the word's meanings. {@code sure} (or null): the meaning itself, of a list
     * of the app, when the word's meanings do not have it.
     */
    static Lookup asMeant(Lookup l, String meaning, Senses.Option sure) {
        return Senses.asMeant(l, senses(l), meaning, sure);
    }

    static Phrasal phrasal() {
        return phrasal;
    }

    static Dict dict(Lang l) {
        return l == Lang.EN ? enDict : l == Lang.DE ? deDict : null;
    }

    /**
     * The word from the built-in dictionary, or null. {@code source} null = automatic: Persian script is
     * Persian; a Latin word only one dictionary has is taken from it. A word both have ("Gift", "Rat") is
     * left to the translation service unless {@code anyway} (then the more common one wins).
     */
    static Lookup dictionary(String query, Lang source, boolean anyway, long now) {
        return FIXES.dictionary(query, source, anyway, now);
    }

    /**
     * What typed text is (number, umlauts, compound typo, language) — see {@link Resolver}. Before the lists
     * are loaded: the text as it is.
     */
    static Resolver resolver() {
        Resolver r = resolver;
        if (r != null) return r;
        r = new Resolver(en, de, nouns, enDict, deDict);
        r.learning = learning;
        r.phrasal = phrasal;
        return r;
    }

    private static volatile WordInText inText;

    /** The word meant at a place of a text ({@link WordInText}), by the lists loaded so far. */
    static WordInText inText() {
        WordInText w = inText;
        if (w != null) return w;
        w = new WordInText(resolver(), deLevels);
        if (resolver != null) inText = w;               // kept once the lists are all there
        return w;
    }

    /** The language being learned changed (or is now known): a word both languages have is read in it. */
    static void setLearning(Lang l) {
        learning = l;
        Resolver r = resolver;
        if (r != null) r.learning = l;
    }

    /** CEFR level of a word ("B1"), or null. */
    static String level(String word, Lang lang) {
        Levels l = lang == Lang.EN ? enLevels : lang == Lang.DE ? deLevels : null;
        return l == null ? null : l.of(word, lang, nouns);
    }

    static Levels germanLevels() {
        return deLevels;
    }

    static Levels levels(Lang l) {
        return l == Lang.EN ? enLevels : l == Lang.DE ? deLevels : null;
    }

    /** The right case of a German word for dictionary pages ("tisch" → "Tisch"). */
    static String germanCase(String w) {
        return resolver().germanCase(w);
    }

    /** The grammar lessons (assets/grammar/*.txt), or null while loading. */
    static Grammar grammar() {
        return grammar;
    }

    /** The themes of Learn's first units, or null (while loading, or when they could not be read). */
    static CourseThemes themes() {
        return themes;
    }

    /** The questions of "Find my level" (none when they could not be read), or null while loading. */
    static PlacementQuestions placement() {
        return placement;
    }

    /** The files of assets/practice ({@link PracticeData}). */
    static final String[] PRACTICE = {"de_A1", "de_A2", "de_B1", "de_B2_C1", "en_A1", "en_A2", "en_B1", "en_B2_C1",
            "de_A1_next", "de_more", "en_more_A2_B1", "en_more_B2_C1"};

    private static Grammar readGrammar(AssetManager am) {
        List<Grammar.Lesson> all = new ArrayList<>();
        String[] files;
        try {
            files = am.list("grammar");
        } catch (IOException | RuntimeException e) {
            files = null;                             // no lessons: the Grammar screen says so
        }
        if (files != null) {
            java.util.Arrays.sort(files);
            for (int i = 0; i < files.length; i++) {
                if (!files[i].endsWith(".txt")) continue;
                final String name = "grammar/" + files[i];
                final int base = i * 1000;
                // a damaged lesson file is left out; the others are still read
                List<Grammar.Lesson> one = read(() -> Grammar.parse(am.open(name), base));
                if (one != null) all.addAll(one);
            }
        }
        try {
            Grammar g = new Grammar(all);
            List<String> order = read(() -> Grammar.orderIds(am.open("grammar_order.txt")));
            if (order != null) g.order(order);
            for (String f : PRACTICE) {
                Map<String, PracticeData.Extra> data = read(() -> PracticeData.parse(am.open("practice/" + f + ".txt")));
                if (data != null) g.practice(data);
            }
            return g;
        } catch (RuntimeException e) {
            return new Grammar(new ArrayList<>());
        }
    }

    /** Lessons for a looked-up word (empty while loading). */
    static List<Grammar.Lesson> lessonsFor(Lookup l, Map<Lang, String> verbs, int max) {
        Grammar g = grammar;
        if (g == null) return new ArrayList<>();
        return g.forLookup(l, verbs, nouns, de, en, max);
    }

    /** True when the lesson is about this word of the lesson's language (the word's "Grammar" button lists it). */
    static boolean lessonApplies(Grammar.Lesson lesson, String word) {
        Grammar g = grammar;
        return g != null && g.isAbout(lesson, word, nouns, lesson.lang == Lang.DE ? de : en);
    }

    /** Lessons for what is typed in the grammar search, those of {@code first} (the chosen tab) before equally good ones. */
    static List<Grammar.Lesson> searchGrammar(String query, Lang first) {
        Grammar g = grammar;
        if (g == null) return new ArrayList<>();
        return g.search(query, nouns, de, en, first);
    }

    /**
     * The verb families to show for a lookup's verbs: English phrasal verbs and German prefix verbs.
     * Empty when there are none (or the lists are not loaded yet).
     */
    static Map<Lang, List<Phrasal.Entry>> families(Map<Lang, String> verbs) {
        Map<Lang, List<Phrasal.Entry>> out = new LinkedHashMap<>();
        Phrasal p = phrasal;
        if (p != null && verbs.containsKey(Lang.EN)) {
            List<Phrasal.Entry> e = p.english(verbs.get(Lang.EN));
            if (!e.isEmpty()) out.put(Lang.EN, e);
        }
        if (de != null && verbs.containsKey(Lang.DE)) {
            List<Phrasal.Entry> g = Phrasal.german(verbs.get(Lang.DE), de, 14);
            if (g.size() >= 2) out.put(Lang.DE, g);
        }
        return out;
    }

    /**
     * Words that start with what is being typed: in the chosen language, or for automatic Latin text
     * English and German together, most frequent first (the same word once).
     */
    static List<String> suggestions(String typed, Lang forced, int max) {
        List<String> out = new ArrayList<>();
        String t = Text.clean(typed);
        if (t.length() < 2 || t.contains(" ")) return out;
        if (forced != null || Text.hasPersian(t)) {
            Words w = words(forced != null ? forced : Lang.FA);
            if (w != null) for (String s : w.complete(t, max)) {
                String n = forced == Lang.DE ? resolver().suggested(s, Character.isUpperCase(t.charAt(0))) : s;
                if (!out.contains(n)) out.add(n);
            }
        } else {
            Words a = en, b = de;
            List<String> x = a == null ? new ArrayList<>() : a.complete(t, max);
            List<String> y = b == null ? new ArrayList<>() : b.complete(t, max);
            // merge by rank in their own list (both lists come from the same kind of source)
            int i = 0, j = 0;
            Map<String, String> seen = new LinkedHashMap<>();
            while (seen.size() < max && (i < x.size() || j < y.size())) {
                String pick;
                if (j >= y.size() || (i < x.size() && a.rank(x.get(i)) <= b.rank(y.get(j)))) pick = x.get(i++);
                else pick = resolver().suggested(y.get(j++), Character.isUpperCase(t.charAt(0)));
                seen.putIfAbsent(pick.toLowerCase(Locale.ROOT), pick);
            }
            out.addAll(seen.values());
        }
        // what is typed already is no suggestion
        out.removeIf(s -> s.equalsIgnoreCase(t));
        return out;
    }

    /**
     * English or German for Latin text, from the word lists: a word only one of the languages has decides
     * ("Haus" → German, which the translation service sometimes takes for English). Null when unsure
     * (both have it, e.g. "Gift"), so the service decides.
     */
    static Lang guessLatin(String text) {
        return resolver().guess(text);
    }

    /** German umlaut correction of typed text (null if none), for automatic or German input. */
    static Umlauts.Fix umlauts(String text, Lang forced) {
        if (forced != null && forced != Lang.DE) return null;
        return Umlauts.fix(text, de, forced == Lang.DE ? null : en);
    }

    /** Whether the built-in dictionary lists the word first as a verb (go: yes; house: no). */
    static boolean mainlyVerb(Lang l, String word) {
        Dict d = dict(l);
        Dict.Entry e = d == null ? null : d.find(word);
        if (e == null) return l == Lang.DE && word.endsWith("n");
        for (List<Lookup.Sense> senses : e.targets.values())
            if (!senses.isEmpty()) return "verb".equalsIgnoreCase(senses.get(0).pos);
        return false;
    }

    /**
     * Up to {@code max} spelling suggestions for one typed word, best first: in the given language, or (null)
     * in English and German together, or Persian for Persian letters.
     */
    static List<Spelling.Candidate> spellings(String typed, Lang lang, int max) {
        return FIXES.spellings(typed, lang, max);
    }
}
