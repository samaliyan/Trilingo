package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fixes of 1.89: a noun with two plurals of one gender (die Bank: Banken, Bänke) is one noun with one article,
 * shows both plurals and is not asked for its plural; words of the class plan spelled the same but for capitals
 * (das Leben, leben) get a card each, a noun card without its article joining the one with it; a word group's
 * note in brackets («(جمع)») is not read aloud.
 */
public final class SameLettersTest {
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
        twoPlurals();
        shared();
        rename();
        merge();
        spoken();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ die Bank: Banken and Bänke

    static void twoPlurals() throws IOException {
        Nouns small = new Nouns(Arrays.asList("Bank\tf:Banken;f:Bänke", "See\tm:Seen;f:Seen", "Tisch\tm:Tische", "Alter\tm:;n:Alter"));
        Nouns.Info bank = small.exact("Bank");
        eq(Collections.singletonList("f"), bank.genders, "Bank: one gender");
        eq("die", bank.articles(), "Bank: die");
        eq("Banken", bank.plural(), "the first plural first");
        eq("Banken / Bänke", bank.pluralsShown(), "both plurals shown");
        eq(Arrays.asList("Banken", "Bänke"), bank.allPlurals(), "all plurals");
        ok(bank.isPlural("Bänke") && bank.isPlural("Banken") && !bank.isPlural("Bank"), "isPlural: both");
        eq("Bank", small.pluralOf("Bänke").noun, "Bänke is a plural of Bank");
        eq("Bank", small.pluralOf("Banken").noun, "Banken is a plural of Bank");
        eq(null, ReviewModes.pluralOf("Bank", small), "the review does not ask its plural");
        eq("Tische", ReviewModes.pluralOf("Tisch", small), "one plural: asked");
        eq("die", ReviewModes.articleOf("Bank", small), "its article is still asked");
        eq(0, PluralDrill.items(Arrays.asList("Bank"), small, null, 10).size(), "the plural drill does not ask it");
        eq(1, PluralDrill.items(Arrays.asList("Tisch"), small, null, 10).size(), "one plural: in the drill");
        Nouns.Info see = small.exact("See");
        eq(Arrays.asList("m", "f"), see.genders, "der / die See: two genders as before");
        eq("Seen", see.pluralsShown(), "one plural shown once");
        Nouns.Info alter = small.exact("Alter");
        eq(Arrays.asList("m", "n"), alter.genders, "Alter: two genders");
        eq("Alter", alter.plural(), "the plural of the second gender");

        // a compound not in the data takes both plurals of its last part (Gartenbank: Gartenbanken, Gartenbänke)
        Nouns.Info garden = small.lookup("Gartenbank");
        eq("Gartenbanken / Gartenbänke", garden.pluralsShown(), "a compound: both plurals");
        ok(garden.isPlural("Gartenbänke"), "Gartenbänke is its plural");
        eq(null, ReviewModes.pluralOf("Gartenbank", small), "its plural is not asked");
        Nouns.Info gardens = small.lookup("Gartenbänke");
        eq("Gartenbank", gardens.noun, "the plural form finds the compound");
        ok(gardens.isPlural("Gartenbänke"), "and knows it as a plural");
        eq("Haustische", small.lookup("Haustisch").pluralsShown(), "one plural: as before");

        Nouns all = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Nouns.Info real = all.exact("Bank");
        eq("Banken / Bänke", real.pluralsShown(), "the data: Bank has both plurals");
        eq(1, real.genders.size(), "the data: Bank has one gender");
    }

    // ------------------------------------------------------------------ das Leben and leben

    static void shared() throws IOException {
        ClassBook.Result r = ClassBook.read(new FileInputStream(A + ClassBook.FILE));
        eq(0, r.errors.size(), "the class file reads");
        Map<String, ClassBook.Word> by = new HashMap<>();
        for (ClassBook.Lektion k : r.lektionen) for (ClassBook.Word w : k.words) by.putIfAbsent(w.de, w);
        ClassBook.Word noun = by.get("das Leben"), verb = by.get("leben");
        ok(noun != null && verb != null, "das Leben and leben are in the book");
        ok(noun.shared && verb.shared, "both marked shared");
        ok(by.get("das Schwimmen").shared && by.get("schwimmen").shared, "das Schwimmen and schwimmen too");
        ok(!by.get("der Urlaub").shared, "an ordinary word is not");
        eq(verb, ClassBook.twin(r.lektionen, noun), "the noun's twin is the verb");
        eq(noun, ClassBook.twin(r.lektionen, verb), "the verb's twin is the noun");
        eq(null, ClassBook.twin(r.lektionen, by.get("der Urlaub")), "no twin");

        eq("das Leben", ClassPlan.key(noun), "the noun is saved with its article");
        eq("leben", ClassPlan.key(verb), "the verb as it is");
        eq("Urlaub", ClassPlan.key(by.get("der Urlaub")), "other nouns without");
        eq(Arrays.asList("das Leben", "Leben"), ClassPlan.forms(noun), "the noun's spellings");
        eq(Arrays.asList("leben"), ClassPlan.forms(verb), "the verb's spelling");
        ok(!Text.key(ClassPlan.key(noun)).equals(Text.key(ClassPlan.key(verb))), "two cards, not one");

        ok(ClassPlan.fits(noun, "Leben") && ClassPlan.fits(noun, "das Leben"), "a capital fits the noun");
        ok(!ClassPlan.fits(noun, "leben"), "lower case does not fit the noun");
        ok(ClassPlan.fits(verb, "leben") && !ClassPlan.fits(verb, "Leben"), "only lower case fits the verb");
        ok(ClassPlan.fits(by.get("der Urlaub"), "urlaub"), "case does not count for other words");
        ok(ClassPlan.fits(noun, "das leben") && !ClassPlan.fits(verb, "das leben"), "with an article it is the noun, any case");

        // the saved words do not tell case apart: a "Leben" card is not the verb's
        Map<String, Notebook.Card> nb = new HashMap<>();
        nb.put("leben", ClassPlanTest.card("Leben", true, 3, "life", ""));
        eq(null, ClassPlan.card(verb, f -> nb.get(f.toLowerCase())), "the noun's card is not the verb's");
        eq("Leben", ClassPlan.card(noun, f -> nb.get(f.toLowerCase())).word, "but the noun's");
        nb.put("leben", ClassPlanTest.card("leben", true, 2, "to live", ""));
        eq("leben", ClassPlan.card(verb, f -> nb.get(f.toLowerCase())).word, "the verb's own card");
        eq(null, ClassPlan.card(noun, f -> nb.get(f.toLowerCase())), "is not the noun's");
        nb.put("das leben", ClassPlanTest.card("das Leben", false, 1, "life", ""));
        eq("das Leben", ClassPlan.card(noun, f -> nb.get(f.toLowerCase())).word, "the noun's card with its article");
        eq(1, ClassPlan.savedCount(Arrays.asList(noun, verb), w -> {
            Notebook.Card c = ClassPlan.card(w, f -> nb.get(f.toLowerCase()));
            return c != null && c.saved;
        }), "two words, counted apart");
        ClassPlan.Save sv = ClassPlan.saveAs(noun, null, "F");
        eq("das Leben", sv.word, "a new card for the noun: with its article");
        eq("life\nزندگی", sv.back, "with the plan's meaning");

        // markShared on a small book: case only, the article not counted
        ClassBook.Result small = ClassBook.parse(Arrays.asList("== 1 | T | fa | en", "word: das Essen | غذا | food", "word: essen | خوردن | to eat",
                "word: der Tisch | میز | table"));
        List<ClassBook.Word> ws = small.lektionen.get(0).words;
        ok(ws.get(0).shared && ws.get(1).shared && !ws.get(2).shared, "markShared: Essen / essen");
    }

    // ------------------------------------------------------------------ Notebook.rename

    static void rename() throws IOException {
        File dir = Files.createTempDirectory("trilingo-rename").toFile();
        File file = new File(dir, "notebook.json");
        Notebook nb = new Notebook(file);
        long now = 1_700_000_000_000L;
        nb.save(Lang.DE, "Leben", "life", "Lektion 3", now);
        Notebook.Card c = nb.get(Lang.DE, "Leben");
        c.reps = 4;
        ok(nb.rename(Lang.DE, "Leben", "das Leben", true), "moved");
        eq(null, nb.get(Lang.DE, "leben"), "the old spelling is free");
        Notebook.Card moved = nb.get(Lang.DE, "das Leben");
        eq("das Leben", moved.word, "the new spelling");
        eq(4, moved.reps, "with its progress");
        eq("Lektion 3", moved.folder, "its folder");
        eq("life", moved.back, "and its meaning");
        ok(moved.saved, "still saved");
        Notebook again = new Notebook(file);
        eq("das Leben", again.get(Lang.DE, "das Leben").word, "written to the file");
        ok(again.get(Lang.DE, "Leben") == again.get(Lang.DE, "das Leben") && again.saved(null).size() == 1, "the old one is not in the file");
        nb.save(Lang.DE, "leben", "to live", "Lektion 6", now + 1);
        ok(!nb.rename(Lang.DE, "leben", "das Leben", true), "not onto a card that is there");
        eq("to live", nb.get(Lang.DE, "leben").back, "nothing changed");
        ok(!nb.rename(Lang.DE, "nichts", "das Nichts", true), "no card: nothing moves");
        eq(2, nb.saved(null).size(), "two saved words");
    }

    // ------------------------------------------------------------------ Notebook.merge and the class plan's tidying

    static void merge() throws IOException {
        File dir = Files.createTempDirectory("trilingo-merge").toFile();
        File file = new File(dir, "notebook.json");
        Notebook nb = new Notebook(file);
        long now = 1_700_000_000_000L;
        // two cards of one noun, as they were possible before 2.03: written into the file by hand
        nb.save(Lang.DE, "das Leben", "life", "Lektion 3", now);
        nb.save(Lang.DE, "Nebel", "life (dictionary)", "", now + 5);
        String json = new String(Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        Files.write(file.toPath(), json.replace("Nebel", "Leben").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        nb = new Notebook(file);
        ok(nb.get(Lang.DE, "Leben") != nb.get(Lang.DE, "das Leben"), "two cards");
        nb.get(Lang.DE, "Leben").reps = 5;
        nb.setExample(nb.get(Lang.DE, "Leben"), "Das Leben ist schön.", "Life is beautiful.");
        ok(nb.merge(Lang.DE, "Leben", "das Leben", true), "merged");
        eq(1, nb.saved(null).size(), "one card left");
        Notebook.Card one = nb.get(Lang.DE, "das Leben");
        eq("das Leben", one.word, "under the article");
        eq(5, one.reps, "with the progress of the card reviewed more");
        eq("life\nlife (dictionary)", one.back, "the meaning of the card under the article first, and the other's not lost");
        eq("Lektion 3", one.folder, "its folder");
        eq("Das Leben ist schön.", one.example, "an example from the other");
        eq(now, one.added, "saved on the earlier day");
        ok(one.saved, "saved");
        eq(1, nb.saved(null).size(), "one saved word");
        eq("das Leben", new Notebook(file).get(Lang.DE, "das Leben").word, "written");
        ok(!nb.merge(Lang.DE, "nichts", "das Nichts", true), "nothing to merge");

        // the class plan: a "Leben" card in the way of saving "leben"
        ClassBook.Result r = ClassBook.read(new FileInputStream(A + ClassBook.FILE));
        ClassBook.Word noun = null, verb = null;
        for (ClassBook.Lektion k : r.lektionen)
            for (ClassBook.Word w : k.words) {
                if (w.de.equals("das Leben")) noun = w;
                if (w.de.equals("leben")) verb = w;
            }
        Notebook nb2 = new Notebook(new File(dir, "nb2.json"));
        nb2.save(Lang.DE, "Leben", "life", "", now);
        ok(ClassPlan.makeRoom(nb2, r.lektionen, verb), "room made for the verb");
        eq(null, nb2.get(Lang.DE, "leben"), "the noun's card left the verb's letters");
        eq("life", nb2.get(Lang.DE, "das Leben").back, "and went to its article");
        nb2.save(Lang.DE, "leben", "to live", "", now + 1);
        nb2.save(Lang.DE, "Leben", "life again", "", now + 2);   // saved again from the dictionary: the same card
        eq("to live", nb2.get(Lang.DE, "leben").back, "the verb's card is not taken by the noun");
        ClassPlan.tidyShared(nb2, r.lektionen);
        eq("das Leben", nb2.get(Lang.DE, "Leben").word, "one card for the noun, under its article");
        eq(2, nb2.saved(null).size(), "the noun and the verb");
        eq("leben", nb2.get(Lang.DE, "leben").word, "the verb's stayed");
        ok(nb2.get(Lang.DE, "das Leben").saved, "the noun stays saved");
        ok(ClassPlan.makeRoom(nb2, r.lektionen, noun), "the noun: room");
        Notebook nb3 = new Notebook(new File(dir, "nb3.json"));
        nb3.save(Lang.DE, "leben", "to live", "", now);
        ok(ClassPlan.makeRoom(nb3, r.lektionen, verb), "the verb's own card: room");
        eq("leben", nb3.get(Lang.DE, "leben").word, "the verb's card stays");
        ClassPlan.tidyShared(nb3, r.lektionen);
        eq("to live", nb3.get(Lang.DE, "leben").back, "tidying leaves the verb's card alone");
        eq(null, nb3.get(Lang.DE, "das Leben"), "and makes no noun card");
        Notebook nb4 = new Notebook(new File(dir, "nb4.json"));
        nb4.save(Lang.DE, "Leben", "life", "", now);
        nb4.get(Lang.DE, "Leben").reps = 1;
        nb4.remove(Lang.DE, "Leben", now);                     // reviewed, then taken off: a card that is not saved
        ok(nb4.get(Lang.DE, "Leben") != null && !nb4.get(Lang.DE, "Leben").saved, "an unsaved card with progress");
        ClassPlan.tidyShared(nb4, r.lektionen);
        eq("Leben", nb4.get(Lang.DE, "Leben").word, "tidying leaves an unsaved card where Review finds it");
        ok(ClassPlan.makeRoom(nb4, r.lektionen, verb), "saving the verb moves it");
        eq(null, nb4.get(Lang.DE, "leben"), "then");
    }

    // ------------------------------------------------------------------ a word group's note is not read aloud

    static void spoken() {
        eq("والدین", Topics.spoken("والدین (جمع)"), "the note goes");
        eq("die Eltern", Topics.spoken("die Eltern"), "nothing to take off");
        eq("کت", Topics.spoken(Topics.forms("کت / کاپشن")[0]), "the first of two forms");
        eq("(جمع)", Topics.spoken("(جمع)"), "nothing would be left: kept");
        eq("", Topics.spoken(null), "null");
    }
}
