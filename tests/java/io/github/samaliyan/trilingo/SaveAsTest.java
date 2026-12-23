package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** What the star saves for a looked-up text, and how the card follows a meaning chosen later. */
public final class SaveAsTest {
    private static int checks, failures;

    private static void eq(Object want, Object got, String what) {
        checks++;
        if (!String.valueOf(want).equals(String.valueOf(got))) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + want + "> but got <" + got + ">");
        }
    }

    private static Lookup.Result r(Lang l, String text, String... more) {
        List<Lookup.Sense> senses = more.length == 0 ? new ArrayList<>() : Arrays.asList(new Lookup.Sense("noun", Arrays.asList(more)));
        return new Lookup.Result(l, text, senses);
    }

    private static Lookup l(String q, Lang from, Lookup.Result... rs) {
        return new Lookup(q, from, Arrays.asList(rs), "t", 1);
    }

    /** The answer of the built-in dictionary. */
    private static Lookup own(String q, String en, String de) {
        return new Lookup(q, Lang.FA, Arrays.asList(r(Lang.EN, en), r(Lang.DE, de)), Dict.SERVICE, 1);
    }

    /** A tiny dictionary: Haus, Milch, Bank, Flugzeug, Zug. */
    private static Lookup entry(String w) {
        switch (w) {
            case "Haus": return l(w, Lang.DE, r(Lang.EN, "house", "house", "home"), r(Lang.FA, "خانه"));
            case "Milch": return l(w, Lang.DE, r(Lang.EN, "milk"), r(Lang.FA, "شیر"));
            case "Bank": return l(w, Lang.DE, r(Lang.EN, "bank", "bank", "bench"), r(Lang.FA, "بانک"));
            case "house": return l(w, Lang.EN, r(Lang.DE, "Haus"), r(Lang.FA, "خانه"));
            case "plane": return l(w, Lang.EN, r(Lang.DE, "Flugzeug", "Flugzeug", "Hobel"), r(Lang.FA, "هواپیما", "هواپیما", "رنده"));
            case "Flugzeug": return l(w, Lang.DE, r(Lang.EN, "plane"), r(Lang.FA, "هواپیما"));
            case "Zug": return l(w, Lang.DE, r(Lang.EN, "train", "train", "draught"), r(Lang.FA, "قطار", "قطار", "کوران هوا"));
            case "train": return l(w, Lang.EN, r(Lang.DE, "Zug"), r(Lang.FA, "قطار"));
            default: return null;
        }
    }

    /** As the word lists write a word: a noun with its capital. */
    private static String written(String w) {
        return w.equals("haus") || w.equals("tisch") ? Character.toUpperCase(w.charAt(0)) + w.substring(1) : w;
    }

    private static String of(Lookup l, Lang learning) {
        SaveAs a = as(l, learning);
        return a.lang.code + "|" + a.word + "|" + a.back.replace('\n', '/');
    }

    private static SaveAs as(Lookup l, Lang learning) {
        return SaveAs.of(l, learning, SaveAsTest::written, nouns, SaveAsTest::entry, SaveAsTest::entry);
    }

    private static final String ASSETS = "app/src/main/assets/";
    private static Nouns nouns;

    public static void main(String[] args) throws Exception {
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        nouns = Nouns.read(new FileInputStream(ASSETS + "de_nouns.txt"));
        persian();
        otherMeaning();
        articles();
        everyPersianWord();
        meanings();
        own();
        can();
        chosen();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void persian() {
        Lookup home = l("خانه", Lang.FA, r(Lang.EN, "home", "home", "house"), r(Lang.DE, "Haus", "Haus", "Zuhause", "Wohnung"));
        eq("de|Haus|home/خانه", of(home, Lang.DE), "a Persian word: the German noun, the Persian its meaning");
        eq("en|home|Haus/خانه", of(home, Lang.EN), "who learns English saves the English word");
        eq("de|Haus|home/خانه", of(l("خانه", Lang.FA, r(Lang.EN, "home"), r(Lang.DE, "das Haus")), Lang.DE), "with its article: the same card");
        eq("de|Haus|the house/خانه", of(l("خانه", Lang.FA, r(Lang.EN, "the house"), r(Lang.DE, "Haus")), Lang.DE), "the English as it came");
        eq("de|industriell|industrial/صنعتی", of(l("صنعتی", Lang.FA, r(Lang.EN, "industrial"), r(Lang.DE, "industriell")), Lang.DE), "an adjective is no noun");
        eq("de|haus|خانه", of(l("خانه", Lang.FA, r(Lang.DE, "haus")), Lang.DE), "always as the page writes it, whatever the word lists write");
        eq("de|Milch|شیر", of(l("شیر", Lang.FA, r(Lang.EN, "lion"), r(Lang.DE, "Milch")), Lang.DE), "the English is another meaning: left out");
        eq("de|Bank|bench/نیمکت", of(l("نیمکت", Lang.FA, r(Lang.EN, "bench"), r(Lang.DE, "Bank")), Lang.DE), "the English of the Persian, not the noun's first");
        eq("de|schwimmen|to swim/شنا کردن", of(l("شنا کردن", Lang.FA, r(Lang.EN, "to swim"), r(Lang.DE, "schwimmen")), Lang.DE), "a verb");
        eq("de|Haus|خانه", of(l("خانه", Lang.FA, r(Lang.DE, "Haus.")), Lang.DE), "no English; a service's full stop is not the word's");
        eq("de|Na ja.|Oh well./خب دیگه", of(l("خب دیگه", Lang.FA, r(Lang.EN, "Oh well."), r(Lang.DE, "Na ja.")), Lang.DE), "a phrase keeps its full stop, as on the page");
        eq("de|MwSt.|VAT/مالیات بر ارزش افزوده", of(l("مالیات بر ارزش افزوده", Lang.FA, r(Lang.EN, "VAT"), r(Lang.DE, "MwSt.")), Lang.DE), "and so does a short form");
        eq("Haus", SaveAs.shown(home, r(Lang.DE, "Haus."), SaveAsTest::entry), "the page shows the word without it too");
        eq("fa|خانه|home", of(l("خانه", Lang.FA, r(Lang.EN, "home")), Lang.DE), "no German: the Persian word as before");
        eq("fa|سلام|سلام", of(l("سلام", Lang.FA, r(Lang.DE, "سلام")), Lang.DE), "not translated: the Persian word as before");
        eq("de|Können Sie mir bitte helfen?|Can you help me, please?/می‌توانید به من کمک کنید؟",
                of(l("می‌توانید به من کمک کنید؟", Lang.FA, r(Lang.EN, "Can you help me, please?"), r(Lang.DE, "Können Sie mir bitte helfen?")), Lang.DE), "a sentence");
        eq("de|Ich lerne Deutsch.|من آلمانی یاد می‌گیرم.", of(l("من آلمانی یاد می‌گیرم.", Lang.FA, r(Lang.DE, "Ich lerne Deutsch.")), Lang.DE), "its full stop stays");
    }

    /** A translation that is only the first one of a word with several meanings is not taught as this word's. */
    static void otherMeaning() {
        eq("de|Flugzeug|plane/هواپیما", of(own("هواپیما", "plane", "Flugzeug"), Lang.DE), "the first meaning of plane");
        eq("en|plane|Flugzeug/هواپیما", of(own("هواپیما", "plane", "Flugzeug"), Lang.EN), "who learns English");
        eq("en|plane|رنده", of(own("رنده", "plane", "Flugzeug"), Lang.EN), "plane is رنده, but Flugzeug is not");
        eq("de|Zug|کوران هوا", of(own("کوران هوا", "train", "Zug"), Lang.DE), "the English of another meaning is left out");
        eq("de|Zug|train/قطار", of(own("قطار", "train", "Zug"), Lang.DE), "of the first meaning it stays");
        eq("de|Hobel|plane/رنده", of(l("رنده", Lang.FA, r(Lang.EN, "plane"), r(Lang.DE, "Hobel")), Lang.DE), "a service's answer: Hobel");
    }

    /** The article of the meaning looked up: der See (lake), die See (sea); none for a country, a plural's for a plural. */
    static void articles() {
        eq("de|der See|lake/دریاچه", of(l("دریاچه", Lang.FA, r(Lang.EN, "lake"), r(Lang.DE, "See")), Lang.DE), "der See");
        eq("de|die See|sea/دریا", of(l("دریا", Lang.FA, r(Lang.EN, "sea"), r(Lang.DE, "See")), Lang.DE), "die See");
        eq("de|das Tor|goal/گل فوتبال", of(l("گل فوتبال", Lang.FA, r(Lang.EN, "goal"), r(Lang.DE, "Tor")), Lang.DE), "das Tor");
        eq("de|die Leiter|the ladder/نردبام", of(l("نردبام", Lang.FA, r(Lang.EN, "the ladder"), r(Lang.DE, "Leiter")), Lang.DE), "from the English when the Persian is not known");
        eq("de|Joghurt|yogurt/ماست", of(l("ماست", Lang.FA, r(Lang.EN, "yogurt"), r(Lang.DE, "Joghurt")), Lang.DE), "der or das Joghurt: both right, none saved");
        eq("de|die Leute|people/مردم", of(l("مردم", Lang.FA, r(Lang.EN, "people"), r(Lang.DE, "Leute")), Lang.DE), "a noun used only in the plural");
        eq("de|die Nachrichten|news/اخبار", of(l("اخبار", Lang.FA, r(Lang.EN, "news"), r(Lang.DE, "Nachrichten")), Lang.DE), "a plural");
        eq("de|Polen|Poland/لهستان", of(l("لهستان", Lang.FA, r(Lang.EN, "Poland"), r(Lang.DE, "Polen")), Lang.DE), "the country has no article");
        eq(true, ShownNoun.country(l("Polen", Lang.DE, r(Lang.EN, "Poland"), r(Lang.FA, "لهستان"))), "typed in German: the country");
        eq(false, ShownNoun.country(l("Polen", Lang.DE, r(Lang.EN, "Poles"), r(Lang.FA, "لهستانی‌ها"))), "typed in German: the people");
        eq(false, ShownNoun.country(l("Haus", Lang.DE, r(Lang.EN, "house"), r(Lang.FA, "خانه"))), "a house is no country");
        eq("de|die Polen|Poles/لهستانی‌ها", of(l("لهستانی‌ها", Lang.FA, r(Lang.EN, "Poles"), r(Lang.DE, "Polen")), Lang.DE), "its people have one");
        eq("de|das Tragen|carrying/حمل", of(l("حمل", Lang.FA, r(Lang.EN, "carrying"), r(Lang.DE, "Tragen")), Lang.DE), "a verb used as a noun, not the plural of Trage");
        eq("de|der Abgeordnete|deputy/نماینده", of(l("نماینده", Lang.FA, r(Lang.EN, "deputy"), r(Lang.DE, "Abgeordneter")), Lang.DE), "der Abgeordnete, not der Abgeordneter");
        eq("de|das Schlimmste|the worst/بدترین", of(l("بدترین", Lang.FA, r(Lang.EN, "the worst"), r(Lang.DE, "das Schlimmste")), Lang.DE), "an article of the answer itself stays");
        eq(null, ReviewModes.articleOf("Angestellter", nouns), "a card saved as Angestellter is not called der Angestellter");
        // a plural card: its die may be left out in Review, another article is wrong
        eq(Dictation.Grade.RIGHT, ReviewModes.check("die Leute", "die Leute", "Leute", Lang.DE, nouns, true).grade, "Leute for die Leute");
        eq(Dictation.Grade.RIGHT, ReviewModes.check("die Leute", "die Leute", "die Leute", Lang.DE, nouns, true).grade, "die Leute");
        eq(Dictation.Grade.ALMOST, ReviewModes.check("die Nachrichten", "die Nachrichten", "das Nachrichten", Lang.DE, nouns, true).grade, "das Nachrichten");
        eq(Dictation.Grade.ALMOST, ReviewModes.check("der See", "der See", "See", Lang.DE, nouns, true).grade, "der See is asked with its article");
        // who has the card without the article keeps it
        Notebook nb = new Notebook(null);
        nb.save(Lang.DE, "See", "lake, sea\nدریاچه، دریا", "", 1000);
        eq(true, nb.has(as(l("دریاچه", Lang.FA, r(Lang.EN, "lake"), r(Lang.DE, "See")), Lang.DE)), "a card of an older version stands for it too");
    }

    /** What the list of saved words shows for a card. */
    private static String title(String word) {
        String a = ReviewModes.articleOf(word, nouns);
        return a == null ? word : a + " " + word;
    }

    /**
     * Every Persian word of the dictionaries: the card its star saves has the word the page shows, letter for letter, and
     * its article. Only a noun with two articles for one meaning is saved without them.
     */
    static void everyPersianWord() throws Exception {
        Words en = Words.read(Lang.EN, new FileInputStream(ASSETS + "words_en.txt")), de = Words.read(Lang.DE, new FileInputStream(ASSETS + "words_de.txt"));
        Dict e = Dict.read(Lang.EN, new FileInputStream(ASSETS + "dict_en.txt")), d = Dict.read(Lang.DE, new FileInputStream(ASSETS + "dict_de.txt"));
        Resolver res = new Resolver(en, de, nouns, e, d);
        res.learning = Lang.DE;
        Set<String> words = new LinkedHashSet<>();
        for (String f : new String[]{"dict_de.txt", "dict_en.txt"}) for (String line : Files.readAllLines(Paths.get(ASSETS + f), StandardCharsets.UTF_8))
            for (String part : line.split("\t")) if (part.startsWith("fa="))
                for (String kind : part.substring(3).split(";")) for (String t : kind.substring(kind.indexOf(':') + 1).split(",")) words.add(t.trim());
        int asked = 0, guesses = 0;
        // plane is هواپیما and رنده, but Flugzeug is not رنده: such answers were read one by one
        Set<String> right = new LinkedHashSet<>(Files.readAllLines(Paths.get("tests/fixtures/persian_guesses.tsv"), StandardCharsets.UTF_8));
        Set<String> both = new TreeSet<>(), left = new LinkedHashSet<>(right);
        for (String w : words) {
            Lookup l = w.isEmpty() ? null : res.offline(res.prepare(w, Lang.FA, null), false, 0);
            if (l == null || l.source != Lang.FA || !SaveAs.can(l)) continue;
            for (Lang learned : new Lang[]{Lang.DE, Lang.EN}) {
                Lookup.Result r = l.result(learned);
                if (r == null) continue;
                asked++;
                SaveAs as = SaveAs.of(l, learned, res::germanCase, nouns, x -> (learned == Lang.DE ? d : e).lookup(x, 0),
                        x -> (learned == Lang.DE ? e : d).lookup(x, 0));
                Lookup.Result o = l.result(learned == Lang.DE ? Lang.EN : Lang.DE);
                String persian = Text.clean(l.query);
                Lookup mine = (learned == Lang.DE ? d : e).lookup(Notebook.bareNoun(learned, Text.clean(r.text)), 0), its = o == null ? null : (learned == Lang.DE ? e : d).lookup(o.text, 0);
                if (Dict.SERVICE.equals(l.service) && SaveAs.place(mine, persian) == SaveAs.NONE && SaveAs.place(its, persian) > 0) {
                    guesses++;
                    String line = learned.code + "\t" + w + "\t" + r.text + "\t" + o.text;
                    left.remove(line);
                    if (!right.contains(line)) eq("", line, "a new answer by the other language: read it, then tests/fixtures/persian_guesses.tsv");
                }
                String word = SaveAs.shown(l, r, x -> (learned == Lang.DE ? d : e).lookup(x, 0));
                Nouns.Info n = learned == Lang.DE ? ShownNoun.of(l, word, nouns) : null;
                String page = n == null ? word : n.named(word);
                if (page.contains(" / ")) {
                    both.add(word);
                    page = word;
                }
                eq(page, learned == Lang.DE ? title(as.word) : as.word, "saved for " + w);
                eq(true, as.persian.equals(Text.clean(l.query)) && as.back.endsWith(as.persian), "its meaning is " + w);
            }
        }
        eq(true, asked > 30_000, "words asked: " + asked);
        left.removeIf(x -> x.startsWith("#") || x.isEmpty());
        eq("[]", left.toString(), "each line of persian_guesses.tsv is still one: take out the others");
        // people of either sex, and words whose two articles mean the same; a new one belongs in ShownNoun when they do not
        eq("[Alleinerziehende, Angeklagte, Angestellte, Arbeitsuchende, Arme, Betrunkene, Blog, Cola, Diner, Fortgeschrittene, Freiwillige, Fremde, "
                + "Gefangene, Geschworene, Gläubige, Gummi, Haarspray, Hustenbonbon, Joghurt, Kajak, Ketchup, Liebende, Login, Nasenspray, Prominente, Puff, Reiche, "
                + "Sol, Spam, Streikende, Tote, Unbekannte, Verdächtige, Vertraute, Verwandte, Vorsitzende, Weiße, Überlebende]",
                both, "saved without an article");
    }

    /** A second meaning of a saved word: added to its card, taken off alone, and back again. */
    static void meanings() {
        Lookup bank = l("بانک", Lang.FA, r(Lang.EN, "bank"), r(Lang.DE, "Bank")), bench = l("نیمکت", Lang.FA, r(Lang.EN, "bench"), r(Lang.DE, "Bank"));
        SaveAs one = as(bank, Lang.DE), two = as(bench, Lang.DE);
        Notebook nb = new Notebook(null);
        Notebook.Card c = nb.savePage(one, "Travel", 1000);
        c.reps = 4;
        c.stability = 9;
        c.example = "Ich gehe zur Bank.";
        eq("true false true", nb.has(one) + " " + nb.has(two) + " " + nb.lacks(two), "Bank saved for بانک is not saved for نیمکت");
        nb.addMeaning(two);
        eq("bank\nبانک\nbench\nنیمکت", c.back, "both meanings on one card, each in its own lines");
        eq("true true 1", nb.has(one) + " " + nb.has(two) + " " + nb.saved(null).size(), "both stars are on, one card");
        eq("4 9.0 Travel Ich gehe zur Bank.", c.reps + " " + c.stability + " " + c.folder + " " + c.example, "its reviews, folder and example stay");
        nb.addMeaning(two);
        eq("bank\nبانک\nbench\nنیمکت", c.back, "not twice");
        // over the file
        Notebook read = new Notebook(null);
        read.merge(nb.toJson());
        eq("bank\nبانک", read.takeMeaning(two).card.back, "taken off alone, also after the app was closed");
        // one meaning off, and back
        Notebook.Meaning gone = nb.takeMeaning(one);
        eq("bench\nنیمکت", c.back, "the first one taken off with its English");
        eq("false true true", nb.has(one) + " " + nb.has(two) + " " + c.saved, "its star is off, the card stays");
        nb.giveBack(gone);
        eq("bank\nبانک\nbench\nنیمکت", c.back, "Undo: as it was");
        eq("ASK ASK", nb.off(one) + " " + nb.off(two), "with two meanings the star asks what to take off");
        nb.takeMeaning(one);
        eq("WORD", nb.off(two), "the last one: the star takes the whole word off");
        eq("bench\nنیمکت", c.back, "nothing is changed by that question");
        // words with the same English, and one whose English was left out
        Notebook home = new Notebook(null);
        SaveAs house = as(l("خانه", Lang.FA, r(Lang.EN, "house"), r(Lang.DE, "Haus")), Lang.DE), same = as(l("منزل", Lang.FA, r(Lang.EN, "house"), r(Lang.DE, "Haus")), Lang.DE),
                bare = as(l("ساختمان", Lang.FA, r(Lang.DE, "Haus")), Lang.DE);
        home.savePage(house, "", 1000);
        home.addMeaning(same);
        home.addMeaning(bare);
        eq("house\nخانه\nhouse\nمنزل\nساختمان", home.get(Lang.DE, "Haus").back, "each as its star wrote it; no English for the third");
        home.takeMeaning(same);
        eq("house\nخانه\nساختمان", home.get(Lang.DE, "Haus").back, "only the lines of the second are gone");
        home.takeMeaning(house);
        eq("ساختمان", home.get(Lang.DE, "Haus").back, "and the first with its English");
        // the learner's own words stay as they are written
        Notebook own = new Notebook(null);
        own.save(Lang.DE, "Bank", "bank = بانک (پول)", "", 1000);
        eq("true true", own.has(one) + " " + own.lacks(two), "a meaning written by hand is read");
        own.addMeaning(two);
        eq("bank = بانک (پول)\nbench\nنیمکت", own.get(Lang.DE, "Bank").back, "the new one under it");
        eq(false, own.choose(Lang.DE, "Bank", "bank\nبانک", "shore\nساحل"), "another meaning chosen on the page does not come to it");
        eq("ASK ASK_WORD", own.off(two) + " " + own.off(one), "the learner's text: the star asks, and offers only what a star wrote");
        own.takeMeaning(two);
        eq("bank = بانک (پول)", own.get(Lang.DE, "Bank").back, "and only that one goes again");
        eq(null, own.takeMeaning(one), "the learner's text is not taken apart");
        // the card of the German page, and a meaning chosen there later
        Notebook page = new Notebook(null);
        SaveAs german = SaveAs.own(l("Bank", Lang.DE, r(Lang.EN, "bank"), r(Lang.FA, "بانک")), w -> w);
        page.savePage(german, "", 1000);
        eq("true WORD null", page.has(one) + " " + page.off(one) + " " + page.takeMeaning(one), "saved from the German page: the star of بانک stands for the whole word");
        page.addMeaning(two);
        eq("true ASK_WORD ASK_WORD ASK", page.has(german) + " " + page.off(german) + " " + page.off(one) + " " + page.off(two), "the German star is on, and asks");
        eq(false, page.choose(Lang.DE, "Bank", "bank\nبانک", "bench\nنیمکت"), "chosen: it has that one already");
        eq(true, page.choose(Lang.DE, "Bank", "bank\nبانک", "shore\nساحل"), "another one");
        eq("shore\nساحل\nbench\nنیمکت", page.get(Lang.DE, "Bank").back, "takes the place of the page's; what the learner added stays");
        // edited by hand: what the star wrote can still be taken off as long as it stands there
        page.editBack(Lang.DE, "Bank", "shore (see)\nbench\nنیمکت");
        eq("ASK", page.off(two), "left as it was by the edit");
        page.editBack(Lang.DE, "Bank", "بانک، نیمکت");
        eq("true ASK_WORD null", page.has(two) + " " + page.off(two) + " " + page.takeMeaning(two), "written anew: nothing is taken off by guess");
        // removed and brought back while a meaning is off
        Notebook.Removed r = nb.remove(Lang.DE, "Bank", 2000);
        eq("false false", nb.has(two) + " " + nb.lacks(one), "off");
        nb.undoRemove(r);
        eq("true bench\nنیمکت", nb.has(two) + " " + nb.get(Lang.DE, "Bank").back, "back with its meaning");
        // der See and die See are two cards
        Notebook sea = new Notebook(null);
        SaveAs lake = as(l("دریاچه", Lang.FA, r(Lang.EN, "lake"), r(Lang.DE, "See")), Lang.DE), see = as(l("دریا", Lang.FA, r(Lang.EN, "sea"), r(Lang.DE, "See")), Lang.DE);
        sea.savePage(lake, "", 1000);
        eq("false false", sea.has(see) + " " + sea.lacks(see), "der See is not die See");
        sea.savePage(see, "", 1000);
        eq("true true 2", sea.has(lake) + " " + sea.has(see) + " " + sea.saved(null).size(), "two words");
    }

    static void own() {
        eq("de|Tisch|table/میز", of(l("tisch", Lang.DE, r(Lang.EN, "table"), r(Lang.FA, "میز")), Lang.DE), "a German noun with its capital");
        eq("de|Tisch|table", of(l("tisch", Lang.DE, r(Lang.EN, "table")), Lang.EN), "a German word is saved as German, whatever is learned");
    }

    static void can() {
        Lookup.Result x = r(Lang.EN, "x");
        eq(true, SaveAs.can(l("Haus", Lang.DE, x)), "a word");
        eq(true, SaveAs.can(l("Können Sie mir bitte helfen, den Koffer in den dritten Stock zu tragen?", Lang.DE, x)), "a sentence");
        eq(false, SaveAs.can(l("Haus", Lang.DE)), "nothing found");
        eq(false, SaveAs.can(l("25", Lang.DE, x)), "a number");
        StringBuilder b = new StringBuilder();
        while (b.length() <= SaveAs.MAX) b.append("Haus und ");
        eq(false, SaveAs.can(l(b.toString(), Lang.DE, x)), "a paragraph");
    }

    /** Another meaning chosen on the page: the saved card asks it; the learner's own words and the reviews stay. */
    static void chosen() {
        Notebook nb = new Notebook(null);
        SaveAs bank = SaveAs.own(l("Bank", Lang.DE, r(Lang.EN, "bank"), r(Lang.FA, "بانک")), w -> w);
        Notebook.Card c = nb.savePage(bank, "", 1000);
        c.reps = 3;
        c.stability = 7;
        // saved with the dictionary's answer; the page shows the service's by now
        eq(true, nb.choose(Lang.DE, "Bank", "bank, bench\nبانک، نیمکت", "bench\nنیمکت"), "the card follows, though the page shows a richer answer");
        eq("bench\nنیمکت", nb.get(Lang.DE, "Bank").back, "its new meaning");
        eq(true, nb.choose(Lang.DE, "Bank", "bench\nنیمکت", "bank\nبانک"), "and back again");
        eq(3, c.reps, "its reviews stay");
        eq(7.0, c.stability, "its memory state stays");
        eq(false, nb.choose(Lang.DE, "Bank", "bank\nبانک", "bank\nبانک"), "the same meaning: nothing to do");
        // over the file
        Notebook read = new Notebook(null);
        read.merge(nb.toJson());
        eq(true, read.choose(Lang.DE, "Bank", "?", "bench\nنیمکت"), "also after the app was closed");
        // the learner's own meaning
        nb.editBack(Lang.DE, "Bank", "نیمکت پارک");
        eq(false, nb.choose(Lang.DE, "Bank", "bank\nبانک", "bench\nنیمکت"), "a meaning the learner wrote stays");
        eq("نیمکت پارک", nb.get(Lang.DE, "Bank").back, "as written");
        // a card of an older version, or from a lesson: only when it still has the page's meaning
        nb.save(Lang.DE, "Schloss", "castle\nقصر", "", 1000);
        eq(false, nb.choose(Lang.DE, "Schloss", "castle, lock\nقصر", "lock\nقفل"), "another text than the page's: not touched");
        eq(true, nb.choose(Lang.DE, "Schloss", "castle\nقصر", "lock\nقفل"), "the page's own text: follows");
        eq(false, nb.choose(Lang.DE, "Tisch", "table", "desk"), "not saved");
        // back to one meaning, which a star wrote: the chosen one takes its place
        Notebook one = new Notebook(null);
        SaveAs money = as(l("بانک", Lang.FA, r(Lang.EN, "bank"), r(Lang.DE, "Bank")), Lang.DE), park = as(l("نیمکت", Lang.FA, r(Lang.EN, "bench"), r(Lang.DE, "Bank")), Lang.DE);
        one.savePage(money, "", 1000);
        one.addMeaning(park);
        one.takeMeaning(park);
        eq("true bench\nنیمکت", one.choose(Lang.DE, "Bank", "bank\nبانک", "bench\nنیمکت") + " " + one.get(Lang.DE, "Bank").back, "one meaning: replaced, not added");
    }
}
