package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The example sentence on the back of a review card (see {@link SentenceFinder}): the card word without its
 * article, the forms looked for, the sources built as the word of the day builds them (and only once), the
 * kept results, and the word of the day's rules for which words get a picture.
 */
public class ReviewExampleTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String A = "app/src/main/assets/";

    public static void main(String[] args) throws IOException {
        articles();
        forms();
        lru();
        cache();
        kinds();
        real();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void articles() {
        eq("Tisch", SentenceFinder.stripArticle("der Tisch", Lang.DE), "der Tisch");
        eq("Lampe", SentenceFinder.stripArticle("die Lampe", Lang.DE), "die Lampe");
        eq("Haus", SentenceFinder.stripArticle("Das Haus", Lang.DE), "Das Haus");
        eq("Haus", SentenceFinder.stripArticle("  das   Haus ", Lang.DE), "extra spaces");
        eq("Tisch", SentenceFinder.stripArticle("Tisch", Lang.DE), "no article");
        eq("der", SentenceFinder.stripArticle("der", Lang.DE), "only an article");
        eq("die", SentenceFinder.stripArticle("die ", Lang.DE), "an article and a space");
        eq("Guten Morgen", SentenceFinder.stripArticle("Guten Morgen", Lang.DE), "a phrase");
        eq("go", SentenceFinder.stripArticle("to go", Lang.EN), "to go");
        eq("table", SentenceFinder.stripArticle("the table", Lang.EN), "the table");
        eq("der Tisch", SentenceFinder.stripArticle("der Tisch", Lang.EN), "German article in English");
        eq("to go", SentenceFinder.stripArticle("to go", Lang.DE), "English to in German");
        eq("", SentenceFinder.stripArticle(null, Lang.DE), "null");
    }

    static void forms() {
        eq(Arrays.asList("Tisch", "Tische"), SentenceFinder.forms("Tisch", "Tische", null, null), "noun and plural");
        eq(Collections.singletonList("Schaf"), SentenceFinder.forms("Schaf", "", null, null), "no plural");
        eq(Collections.singletonList("Schaf"), SentenceFinder.forms("Schaf", "Schaf", null, null), "plural the same");
        eq(Arrays.asList("city", "cities"), SentenceFinder.forms("city", null, WordOfDay.englishPlural("city"), null), "English plural");
        eq(Arrays.asList("go", "goes", "went"), SentenceFinder.forms("go", null, null, Arrays.asList("goes", "went", "goes", " ", "go")),
                "verb forms without repeats");
        eq(Collections.emptyList(), SentenceFinder.forms(" ", "x", null, null), "no word");
    }

    static void lru() {
        SentenceFinder.Lru<String, Integer> m = new SentenceFinder.Lru<>(2);
        m.put("a", 1);
        m.put("b", 2);
        m.get("a");                 // a used last: b goes
        m.put("c", 3);
        ok(m.containsKey("a") && m.containsKey("c") && !m.containsKey("b"), "least recently used dropped");
        eq(2, m.size(), "size kept");
    }

    static void cache() {
        SentenceFinder.clear();
        String k = SentenceFinder.key(Lang.DE, "A2", " Tisch ");
        eq("de|A2|Tisch", k, "key");
        eq(null, SentenceFinder.cached(k), "nothing kept yet");
        SentenceFinder.Found none = new SentenceFinder.Found(null, Collections.singletonList("Tisch"));
        SentenceFinder.keep(k, none);
        ok(SentenceFinder.cached(k) == none, "none found is kept too");
        for (int i = 0; i < SentenceFinder.CACHE + 5; i++) SentenceFinder.keep("x" + i, none);
        eq(null, SentenceFinder.cached(k), "the oldest goes when the cache is full");
        SentenceFinder.clear();

        List<Phrases.Situation> ph = Collections.emptyList();
        List<Dialogues.Dialogue> di = Collections.emptyList();
        List<Stories.Story> st = Collections.emptyList();
        List<List<Stories.Line>> a = SentenceFinder.cachedSources(ph, di, st, Lang.DE, "A2");
        ok(a == SentenceFinder.cachedSources(ph, di, st, Lang.DE, "A2"), "sources built once");
        ok(a != SentenceFinder.cachedSources(ph, di, st, Lang.DE, "B1"), "per level");
        ok(a != SentenceFinder.cachedSources(ph, di, new java.util.ArrayList<>(), Lang.DE, "A2"), "rebuilt for other content");
        eq(4, a.size(), "four kinds of sources");
        SentenceFinder.clear();
    }

    static void kinds() {
        for (String k : new String[]{"noun", "noun, masculine", "verb", "adjective", "adverb", "temporal adverb"})
            ok(WordOfDay.picturable(k), k + " gets a picture");
        for (String k : new String[]{"", "pronoun", "conjunction", "preposition", "article"})
            ok(!WordOfDay.picturable(k), k + " gets none");
        eq("", WordOfDay.kind(null), "kind of nothing");
    }

    /** The app's own sentences: an example as the word of the day finds it, the word in it. */
    static void real() throws IOException {
        List<Stories.Story> de = Stories.read(new FileInputStream(A + "stories_de.txt"));
        List<Phrases.Situation> ph = Phrases.read(new FileInputStream(A + "phrases.txt"));
        List<Dialogues.Dialogue> di = Dialogues.read(new FileInputStream(A + "dialogues.txt")).dialogues;
        List<List<Stories.Line>> src = SentenceFinder.cachedSources(ph, di, de, Lang.DE, "A2");
        // the same sources as built each time before
        List<List<Stories.Line>> fresh = SentenceFinder.sources(ph, di, de, Lang.DE, "A2");
        for (int i = 0; i < fresh.size(); i++) eq(fresh.get(i).size(), src.get(i).size(), "source " + i);
        List<String> f = SentenceFinder.forms(SentenceFinder.stripArticle("der Tisch", Lang.DE), "Tische", null, null);
        SentenceFinder.Found found = SentenceFinder.find(f, src);
        ok(found.line != null, "a sentence with Tisch");
        if (found.line != null) ok(WordOfDay.place(found.line.text, found.forms) != null, "Tisch in it: " + found.line.text);
        Stories.Line day = WordOfDay.example(f, fresh);
        eq(day == null ? null : day.text, found.line == null ? null : found.line.text, "the same sentence as the word of the day");
        Stories.Line zzz = SentenceFinder.find(Collections.singletonList("Zzzxyq"), src).line;
        eq(null, zzz, "none for a made-up word");
        SentenceFinder.clear();
    }
}
