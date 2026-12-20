package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Fixes of the meaning section and the examples panel whose logic is plain Java: the source line names the
 * real source, another word's entry does not play the typed form's recording, a number's kinds are written as
 * the dictionaries' are, a shortened list of word combinations looks up its first phrase, only free Commons
 * pictures of Wikipedia are shown, a single word is not explained again as "the words of this text", a
 * dictionary that did not answer is a failure with Retry, and missing translations are asked for together.
 * No network, no Android.
 */
public class MeaningFixTest {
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

    public static void main(String[] args) throws Exception {
        sourceLine();
        audioOfAnotherWord();
        numberKinds();
        combinationLookup();
        commonsPictures();
        singleWord();
        failedToLoad();
        translatedTogether();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void sourceLine() {
        eq(Meaning.SOURCE_EN, Meaning.sourceOf(Meaning.NOTE_WORDS, Lang.EN), "English words of a text: the online dictionaries");
        eq(Meaning.SOURCE_WIKTIONARY, Meaning.sourceOf(Meaning.NOTE_WORDS, Lang.DE), "German words of a text: Wiktionary");
        eq(Meaning.SOURCE_WIKTIONARY, Meaning.sourceOf(Meaning.NOTE_WORDS, Lang.FA), "Persian words of a text: Wiktionary");
        eq(Meaning.SOURCE_APP, Meaning.sourceOf(Meaning.NOTE_NUMBER, Lang.EN), "a number: the app");
        eq(Meaning.SOURCE_APP, Meaning.sourceOf(Meaning.NOTE_NUMBER, Lang.DE), "a German number: the app");
        eq(Meaning.SOURCE_WIKIPEDIA, Meaning.sourceOf(Meaning.NOTE_WIKIPEDIA, Lang.DE), "Wikipedia");
        eq(Meaning.SOURCE_EN, Meaning.sourceOf("", Lang.EN), "an English entry");
        eq(Meaning.SOURCE_WIKTIONARY, Meaning.sourceOf(Meaning.NOTE_BASE, Lang.DE), "a German base form");
    }

    static void audioOfAnotherWord() {
        Meaning typed = new Meaning(Lang.DE, "lass");
        typed.audio.add("De-lass.ogg");
        typed.ipa = "las";
        typed.image = "Lass.jpg";
        Meaning base = new Meaning(Lang.DE, "lassen");
        Meaning out = MeaningSource.keepPicture(typed, base);
        ok(out.audio.isEmpty(), "lassen does not play the recording of lass");
        eq("", out.ipa, "nor shows its pronunciation");
        eq("Lass.jpg", out.image, "the picture is still kept");

        Meaning lower = new Meaning(Lang.DE, "hund");
        lower.audio.add("De-Hund.ogg");
        lower.ipa = "hʊnt";
        Meaning upper = new Meaning(Lang.DE, "Hund");
        out = MeaningSource.keepPicture(lower, upper);
        eq(Collections.singletonList("De-Hund.ogg"), out.audio, "the same word in another case keeps its recording");
        eq("hʊnt", out.ipa, "and its pronunciation");
    }

    static void numberKinds() throws Exception {
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.DE, "einundzwanzig", Collections.emptyList()));
        Lookup l = new Lookup("twenty-one", Lang.EN, rs, Resolver.NUMBER, 0);
        Meaning m = MeaningSource.loadText(l, url -> "", w -> w, null);
        eq(Meaning.NOTE_NUMBER, m.note, "a number without an entry is built by the app");
        List<String> kinds = new ArrayList<>(m.byPos().keySet());
        eq(java.util.Arrays.asList("Number", "Ordinal"), kinds, "its kinds written as Noun and Verb are");
    }

    static void combinationLookup() {
        eq("ein Haus bauen", Meaning.lookupOf("ein Haus bauen, kaufen, mieten …"), "a shortened list: its first phrase");
        eq("ein Haus bauen", Meaning.lookupOf("ein Haus bauen, kaufen"), "a short list: its first phrase");
        eq("ein altes Haus", Meaning.lookupOf("ein altes Haus"), "one combination as it is");
        eq("strong coffee", Meaning.lookupOf(" strong coffee "), "trimmed");
    }

    static void commonsPictures() {
        String commons = "https://upload.wikimedia.org/wikipedia/commons/thumb/2/26/Dog.jpg/330px-Dog.jpg";
        String local = "https://upload.wikimedia.org/wikipedia/en/thumb/a/a4/Film_poster.jpg/330px-Film_poster.jpg";
        ok(Meaning.commonsFile(commons), "a Commons file is free to show");
        ok(!Meaning.commonsFile(local), "a file of English Wikipedia alone may be non-free");
        eq(commons, Meaning.wikipediaImage("{\"type\":\"standard\",\"title\":\"Dog\",\"thumbnail\":{\"source\":\"" + commons + "\"}}"),
                "an article's Commons picture is shown");
        eq("", Meaning.wikipediaImage("{\"type\":\"standard\",\"title\":\"Film\",\"thumbnail\":{\"source\":\"" + local + "\"}}"),
                "an article's own (maybe non-free) file is not");
    }

    static void singleWord() {
        ok(!MeaningSource.severalWords(new Lookup("Xylofonbauer", Lang.DE, Collections.emptyList(), "test", 0)), "one word");
        ok(!MeaningSource.severalWords(new Lookup("Hund.", Lang.DE, Collections.emptyList(), "test", 0)), "one word with a full stop");
        ok(!MeaningSource.severalWords(new Lookup("(Hund)", Lang.DE, Collections.emptyList(), "test", 0)), "one word in brackets");
        ok(MeaningSource.severalWords(new Lookup("how are you", Lang.EN, Collections.emptyList(), "test", 0)), "a phrase");
        ok(MeaningSource.severalWords(new Lookup("Ich gehe ins Kino.", Lang.DE, Collections.emptyList(), "test", 0)), "a sentence");
    }

    static void failedToLoad() {
        ok(MeaningSource.failedToLoad(null), "nothing at all");
        Meaning onlyPicture = new Meaning(Lang.DE, "Hund");
        onlyPicture.image = "Dog.jpg";
        onlyPicture.incomplete = true;
        ok(MeaningSource.failedToLoad(onlyPicture), "a picture but no explanation because a source did not answer: Retry");
        Meaning none = new Meaning(Lang.DE, "Xyz");
        ok(!MeaningSource.failedToLoad(none), "every source answered, none has it: No dictionary entry");
        Meaning part = new Meaning(Lang.DE, "Hund");
        part.senses.add(new Meaning.Sense("Noun", "Haustier", ""));
        part.incomplete = true;
        ok(!MeaningSource.failedToLoad(part), "an explanation, only an extra missing: shown");
    }

    static void translatedTogether() throws Exception {
        List<Examples.Example> list = new ArrayList<>();
        for (int i = 0; i < 6; i++) list.add(new Examples.Example("s" + i, Collections.<Lang, String>emptyMap()));
        // three must be under way at once, else each waits for the others (and the test for a second)
        java.util.concurrent.CountDownLatch together = new java.util.concurrent.CountDownLatch(3);
        boolean[] waitedOut = {false};
        List<Examples.Example> out = Examples.eachAtOnce(list, 3, e -> {
            together.countDown();
            try {
                if (!together.await(1, java.util.concurrent.TimeUnit.SECONDS)) waitedOut[0] = true;
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            if (e.text.equals("s4")) throw new IllegalStateException("the service failed");
            return e.with(Lang.FA, "fa-" + e.text);
        });
        ok(!waitedOut[0], "three asked at once");
        eq(6, out.size(), "every sentence");
        for (int i = 0; i < 6; i++) eq("s" + i, out.get(i).text, "in their order " + i);
        eq("fa-s0", out.get(0).translations.get(Lang.FA), "translated");
        Map<Lang, String> failed = out.get(4).translations;
        ok(failed.isEmpty(), "a failed one stays as it was");
        ok(Examples.eachAtOnce(new ArrayList<>(), 3, e -> e).isEmpty(), "nothing to do");
    }
}
