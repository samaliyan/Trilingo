package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * 1.7: the offline dictionary, words from a text, listening practice, searching and sorting saved words,
 * backup and restore.
 */
public final class StudyTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL: " + what + " — expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String A = "app/src/main/assets/";
    static Words en, de, fa;
    static Nouns nouns;
    static Levels enLv, deLv;
    static Dict enDict, deDict;

    public static void main(String[] args) throws IOException {
        en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        fa = Words.read(Lang.FA, new FileInputStream(A + "words_fa.txt"));
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        enLv = Levels.read(new FileInputStream(A + "levels_en.txt"));
        deLv = Levels.read(new FileInputStream(A + "levels_de.txt"));
        enDict = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        dictFormat();
        dictData();
        textWords();
        dictation();
        notebook();
        review();
        backup();
        audit();
        auditFixes();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void dictFormat() {
        List<String> lines = Arrays.asList(
                "house\tde=noun:Haus,Gebäude;verb:unterbringen\tfa=noun:خانه,منزل;verb:جا دادن",
                "home\tde=noun:Zuhause,Heim\tfa=noun:خانه,منزل",
                "gift\tde=noun:Geschenk\tfa=noun:هدیه",
                "broken line",
                "only\tde=adverb:nur",
                "\tde=noun:X\tfa=noun:Y");
        Dict d = new Dict(Lang.EN, lines);
        eq(3, d.size(), "damaged lines and lines with one language are skipped");
        Lookup l = d.lookup("House", 5);
        ok(l != null, "found in any case");
        eq(Lang.EN, l.source, "source");
        eq(Dict.SERVICE, l.service, "marked as from the dictionary");
        eq("Haus", l.result(Lang.DE).text, "main German word");
        eq("خانه", l.result(Lang.FA).text, "main Persian word");
        eq(2, l.result(Lang.DE).senses.size(), "two word types");
        eq("verb", l.result(Lang.DE).senses.get(1).pos, "second word type");
        eq(Arrays.asList("Haus", "Gebäude"), l.result(Lang.DE).senses.get(0).terms, "terms");
        ok(d.lookup("to house", 0) != null, "English verbs typed with to");
        ok(d.lookup("houses", 0) == null, "only the headword");
        eq("خانه، منزل، جا دادن\nHaus, Gebäude, unterbringen", d.summary("house"), "summary for a card (Persian first, as on the cards)");

        Dict g = new Dict(Lang.DE, Arrays.asList(
                "essen\ten=verb:eat\tfa=verb:خوردن",
                "Essen\ten=noun:food,meal\tfa=noun:غذا",
                "Haus\ten=noun:house\tfa=noun:خانه"));
        eq("eat", g.lookup("essen", 0).result(Lang.EN).text, "lower case: the verb");
        eq("food", g.lookup("Essen", 0).result(Lang.EN).text, "capital: the noun");
        eq("house", g.lookup("haus", 0).result(Lang.EN).text, "a noun typed in lower case");
        eq("Haus", g.find("haus").word, "with its capital");

        // Persian → English and German, the main translation first
        Lookup p = Dict.persian("خانه", d, g, 0);
        ok(p != null, "Persian word found");
        eq(Lang.FA, p.source, "Persian source");
        eq("house", p.result(Lang.EN).text, "main English word");
        ok(p.result(Lang.EN).senses.get(0).terms.contains("home"), "other English words: " + p.result(Lang.EN).senses);
        eq("Haus", p.result(Lang.DE).text, "German word");
        eq("house", Dict.persian("خانه‌", d, g, 0).result(Lang.EN).text, "half-space ignored");
        eq("house", Dict.persian("خانِه", d, g, 0).result(Lang.EN).text, "vowel marks ignored");
        Lookup gift = Dict.persian("هدیه", d, g, 0);
        ok(gift != null && "gift".equals(gift.result(Lang.EN).text), "English only: German through the English word");
        eq("Geschenk", gift.result(Lang.DE).text, "German through the English word");
        ok(Dict.persian("ناشناخته", d, g, 0) == null, "unknown Persian word");

        // ا for آ, slurs left out, half-spaces, English and German from the same meaning
        Dict e2 = new Dict(Lang.EN, Arrays.asList(
                "blue\tde=adjective:blau\tfa=adjective:آبی",
                "fag\tde=noun:Schwuchtel\tfa=noun:کونی,ابی",
                "Thursday\tde=noun:Donnerstag\tfa=noun:پنجشنبه",
                "cream\tde=noun:Sahne,Creme\tfa=noun:کرم",
                "worm\tde=noun:Wurm\tfa=noun:کرم"));
        Dict g2 = new Dict(Lang.DE, Arrays.asList(
                "blau\ten=adjective:blue\tfa=adjective:آبی",
                "Wurm\ten=noun:worm\tfa=noun:کرم",
                "Donnerstag\ten=noun:Thursday\tfa=noun:پنجشنبه",
                "Sahne\ten=noun:cream\tfa=noun:کرم,خامه"));
        eq("blue", Dict.persian("ابی", e2, g2, 0).result(Lang.EN).text, "ابی is آبی, not a slur");
        ok(Dict.persian("کونی", e2, g2, 0) == null, "a slur is not offered");
        eq("Thursday", Dict.persian("پنج‌شنبه", e2, g2, 0).result(Lang.EN).text, "with a half-space");
        eq("Thursday", Dict.persian("پنج شنبه", e2, g2, 0).result(Lang.EN).text, "with a space");
        Lookup cream = Dict.persian("کرم", e2, g2, 0);
        eq("cream", cream.result(Lang.EN).text, "کرم: cream");
        eq("Sahne", cream.result(Lang.DE).text, "and German of the same meaning, not Wurm");

        // automatic language
        eq(Lang.DE, Dict.choose("Haus", null, false, 0, d, g, en, de).source, "German-only word → German");
        eq(Lang.EN, Dict.choose("house", null, false, 0, d, g, en, de).source, "English-only word → English");
        eq(Lang.FA, Dict.choose("خانه", null, false, 0, d, g, en, de).source, "Persian script");
        ok(Dict.choose("house", Lang.DE, false, 0, d, g, en, de) == null, "forced language without the word");
        ok(Dict.choose("a b c d", null, false, 0, d, g, en, de) == null, "long text: no dictionary");
    }

    static void dictData() {
        ok(enDict.size() >= 7000, "English dictionary size " + enDict.size());
        ok(deDict.size() >= 5500, "German dictionary size " + deDict.size());
        // the main translation (shown big) is the usual one
        eq("خانه", enDict.lookup("house", 0).result(Lang.FA).text, "house → خانه first");
        eq("رفتن", enDict.lookup("go", 0).result(Lang.FA).text, "go → رفتن first (the verb, not the board game)");
        eq("gehen", enDict.lookup("go", 0).result(Lang.DE).text, "go → gehen first");
        eq("کتاب", enDict.lookup("book", 0).result(Lang.FA).text, "book → کتاب first");
        eq("house", deDict.lookup("Haus", 0).result(Lang.EN).text, "Haus → house first");
        eq("خانه", deDict.lookup("Haus", 0).result(Lang.FA).text, "Haus → خانه first");
        String[][] en2 = {{"house", "Haus", "خانه"}, {"book", "Buch", "کتاب"}, {"water", "Wasser", "آب"}, {"go", "gehen", "رفتن"},
                {"eat", "essen", "خوردن"}, {"table", "Tisch", "میز"}, {"dog", "Hund", "سگ"}, {"beautiful", "schön", "زیبا"}};
        for (String[] t : en2) {
            Lookup l = enDict.lookup(t[0], 0);
            ok(l != null, "dictionary has " + t[0]);
            if (l == null) continue;
            ok(contains(l.result(Lang.DE), t[1]), t[0] + " → " + t[1] + ": " + l.result(Lang.DE).summary(9));
            ok(contains(l.result(Lang.FA), t[2]), t[0] + " → " + t[2] + ": " + l.result(Lang.FA).summary(9));
        }
        String[][] de2 = {{"Haus", "house", "خانه"}, {"gehen", "go", "رفتن"}, {"Tisch", "table", "میز"}, {"essen", "eat", "خوردن"},
                {"Buch", "book", "کتاب"}, {"schön", "beautiful", "زیبا"}};
        for (String[] t : de2) {
            Lookup l = deDict.lookup(t[0], 0);
            ok(l != null, "dictionary has " + t[0]);
            if (l == null) continue;
            ok(contains(l.result(Lang.EN), t[1]), t[0] + " → " + t[1] + ": " + l.result(Lang.EN).summary(9));
            ok(contains(l.result(Lang.FA), t[2]), t[0] + " → " + t[2] + ": " + l.result(Lang.FA).summary(9));
        }
        ok(Dict.choose("habe", null, false, 0, enDict, deDict, en, de) == null, "habe is a verb form, not the noun Habe");
        ok(Dict.choose("habe", Lang.DE, false, 0, enDict, deDict, en, de) == null, "also with German chosen");
        eq("table", Dict.choose("tisch", Lang.DE, false, 0, enDict, deDict, en, de).result(Lang.EN).text, "tisch is still Tisch");
        Lookup p = Dict.choose("کتاب", null, false, 0, enDict, deDict, en, de);
        ok(p != null && contains(p.result(Lang.EN), "book") && contains(p.result(Lang.DE), "Buch"), "Persian کتاب");
        int bad = 0;
        for (String w : new String[]{"the", "and", "time", "people", "water", "work", "school", "friend"}) if (enDict.lookup(w, 0) == null) bad++;
        ok(bad <= 2, "common English words are in the dictionary (" + bad + " missing)");
        // every entry is complete and clean
        ok(dictClean(A + "dict_en.txt") && dictClean(A + "dict_de.txt"), "every line has two languages and no empty terms");
    }

    static boolean dictClean(String file) {
        try {
            for (String line : Files.readAllLines(new File(file).toPath())) {
                Dict.Entry e = Dict.parse(line, 0);
                if (e == null) {
                    System.out.println("bad line: " + line);
                    return false;
                }
                for (List<Lookup.Sense> ss : e.targets.values())
                    for (Lookup.Sense s : ss) for (String t : s.terms) if (t.trim().isEmpty() || t.length() > 40) return false;
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static boolean contains(Lookup.Result r, String term) {
        if (r == null) return false;
        if (r.text.equalsIgnoreCase(term)) return true;
        for (Lookup.Sense s : r.senses) for (String t : s.terms) if (t.equalsIgnoreCase(term)) return true;
        return false;
    }

    static List<String> words(List<TextWords.Item> items) {
        List<String> out = new ArrayList<>();
        for (TextWords.Item i : items) out.add(i.word);
        return out;
    }

    static void textWords() {
        eq(Lang.DE, TextWords.detect("Gestern bin ich mit meiner Schwester in die Stadt gegangen.", en, de), "German text");
        eq(Lang.EN, TextWords.detect("Yesterday I went to the city with my sister.", en, de), "English text");
        eq(null, TextWords.detect("دیروز با خواهرم به شهر رفتم", en, de), "Persian text");
        eq(null, TextWords.detect("1234 !!", en, de), "no words");

        TextWords g = new TextWords(Lang.DE, deLv, de, nouns, deDict);
        eq("gehen", g.base("ging", false), "irregular verb → infinitive");
        eq("spielen", g.base("spielte", false), "regular verb → infinitive");
        eq("Haus", g.base("Häuser", false), "plural → singular");
        eq("klein", g.base("kleinen", false), "adjective ending");
        eq(null, g.base("Kowalski", false), "a name in the middle of a sentence");
        eq("leider", g.base("leider", false), "a dictionary word stays as it is");
        eq("gestern", g.base("Gestern", true), "a small word at the start of a sentence");
        eq(null, g.base("EU", false), "abbreviation");

        // a separable verb is one word: its prefix at the end of the clause belongs to it
        List<String> sep = words(g.find("Der Kurs fällt heute leider aus. Sie lehnt das Angebot sofort ab, und er ruft später an.", "A1", w -> false));
        ok(sep.contains("ausfallen") && !sep.contains("fallen"), "fällt … aus → ausfallen: " + sep);
        ok(sep.contains("ablehnen") && !sep.contains("lehnen"), "lehnt … ab → ablehnen: " + sep);
        ok(!sep.contains("rufen"), "ruft … an → anrufen, a word of A1: " + sep);
        ok(!sep.contains("ab") && !sep.contains("aus") && !sep.contains("an"), "and the prefix is no word of its own: " + sep);
        sep = words(g.find("Bitte warten Sie auf dem Flur. Er kommt aus Köln, das Kind bittet um Hilfe.", "A1", w -> false));
        ok(!sep.contains("auskommen"), "aus Köln is no prefix: " + sep);
        // a scanned text breaks its lines in the middle of a sentence; an empty line ends one
        sep = words(g.find("Sie kommt aus\ndem Iran und geht auf\nden Markt. Er fährt mit\ndem Bus.", "A1", w -> false));
        ok(!sep.contains("auskommen") && !sep.contains("aufgehen") && !sep.contains("mitfahren"), "the end of a line ends no clause: " + sep);
        sep = words(g.find("Der Kurs fällt\nheute leider aus\n\nMorgen ist er wieder da.", "A1", w -> false));
        ok(sep.contains("ausfallen"), "over two lines: " + sep);
        // one prefix, one verb
        sep = words(g.find("Alle Strandkörbe sahen gleich aus. Jeder bringt etwas zu essen mit.", "A1", w -> false));
        ok(!sep.contains("ausgleichen") && !sep.contains("mitessen"), "one prefix is not used twice: " + sep);
        sep = words(g.find("Die Schule fällt am 3. Mai aus.", "A1", w -> false));
        ok(sep.contains("ausfallen") && !sep.contains("fallen"), "a date in the middle: " + sep);
        for (TextWords.Item i : g.find("Bitte warten Sie auf dem Flur.", "A1", w -> false)) ok(!i.word.equals("bitten"), "Bitte is not bitten");

        String text = "Gestern ging ich mit meiner Schwester durch die Stadt. Die Verwaltung hat die Genehmigung "
                + "für das Gebäude verweigert, obwohl die Anwohner sich beschwert hatten. Die Verwaltung war streng.";
        List<TextWords.Item> a1 = g.find(text, "A1", w -> false);
        List<String> ws = words(a1);
        ok(!ws.contains("ich") && !ws.contains("gehen") && !ws.contains("Stadt"), "A1 words are left out: " + ws);
        ok(ws.contains("Genehmigung") || ws.contains("verweigern") || ws.contains("Verwaltung"), "harder words found: " + ws);
        for (TextWords.Item i : a1) if (i.word.equals("Verwaltung")) eq(2, i.count, "counted twice");
        List<String> b2 = words(g.find(text, "B2", w -> false));
        ok(b2.size() < ws.size(), "a higher level leaves out more: " + b2);
        List<String> savedOut = words(g.find(text, "A1", w -> w.equals("Verwaltung")));
        ok(!savedOut.contains("Verwaltung"), "saved words are left out");
        // harder first
        String prev = "";
        for (TextWords.Item i : a1) {
            String lv = i.level == null ? "Z" : i.level;
            ok(lv.compareTo(prev) >= 0, "sorted by level: " + i.word + " " + lv);
            prev = lv;
        }

        TextWords e = new TextWords(Lang.EN, enLv, en, nouns, enDict);
        eq("go", e.base("went", false), "went → go");
        eq("study", e.base("studies", false), "studies → study");
        eq(null, e.base("London", false), "a name");
        List<String> ew = words(e.find("The committee postponed the decision because the evidence was ambiguous. Peter agreed.", "A2", w -> false));
        ok((ew.contains("postpone") || ew.contains("postponed")) && ew.contains("ambiguous") && ew.contains("evidence"), "harder English words: " + ew);
        ok(!ew.contains("the") && !ew.contains("because") && !ew.contains("Peter") && !ew.contains("peter"), "easy words and names out: " + ew);

        // names after Herr, Frau, Ms and Gen., an outcry, a verb with "zu" in it, a form only the word list has
        ws = words(g.find("Schade! Herr Klein und Frau Sommer haben sich beschwert. Es ist nicht nötig, die Ordner einzulegen.", "A1", w -> false));
        ok(!ws.contains("schaden") && !ws.contains("Schaden"), "Schade! is no damage: " + ws);
        ok(!ws.contains("klein") && !ws.contains("Sommer") && !ws.contains("Klein"), "names after Herr and Frau: " + ws);
        ok(words(g.find("Sie lebt in Bayern und fährt oft in die Niederlande.", "A1", w -> false)).isEmpty(), "countries and regions are names");
        ok(ws.contains("einlegen") && !ws.contains("einzulegen"), "einzulegen → einlegen: " + ws);
        ew = words(e.find("He declined. Gen. Miller and Ms Baker overheard the holders.", "A1", w -> false));
        ok(!ew.contains("gen") && !ew.contains("miller") && !ew.contains("Ms") && !ew.contains("ms") && !ew.contains("baker"), "titles and names out: " + ew);
        ok(ew.contains("overhear") && !ew.contains("overheard") && !ew.contains("holders"), "overheard → overhear: " + ew);

        // soft hyphens and a dotted u of two signs: whole words, each at its place in the tidied text
        String soft = "Die Ge\u00ADneh\u00ADmi\u00ADgung fehlt, sagt das Bu\u0308ro der Ver\u00ADwal\u00ADtung.", tidy = Reading.tidy(soft);
        List<TextWords.Item> whole = g.find(soft, "A1", w -> false);
        ok(words(whole).contains("Genehmigung") && words(whole).contains("Verwaltung"), "soft hyphens do not cut a word: " + words(whole));
        for (TextWords.Item i : whole) if (i.word.equals("Verwaltung")) ok(tidy.startsWith("Verwaltung", i.at), "its place: " + i.at);

        // each spelling is looked up once (a cache): the same words as a fresh look-up, also when a word
        // comes both at the start of a sentence and in its middle; a long text is quick
        String mixed = "Verwaltung ist streng. Die Verwaltung hat Kowalski geschrieben. Kowalski antwortete. " + text;
        TextWords g2 = new TextWords(Lang.DE, deLv, de, nouns, deDict);
        List<String> first = words(g2.find(mixed, "A1", w -> false));
        eq(first, words(g2.find(mixed, "A1", w -> false)), "the cache gives the same words a second time");
        eq(first, words(new TextWords(Lang.DE, deLv, de, nouns, deDict).find(mixed, "A1", w -> false)), "and as a fresh one");
        ok(!first.contains("Kowalski"), "a name mid-sentence stays out though it also starts one: " + first);
        StringBuilder big = new StringBuilder();
        while (big.length() < TextWordsLong.MAX) big.append(text).append(' ').append("Marketingassistentinnen bewerben sich. ");
        long t0 = System.nanoTime();
        List<TextWords.Item> bigFound = new TextWords(Lang.DE, deLv, de, nouns, deDict).find(big.toString(), "A1", w -> false);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        ok(ms < 3000, "20,000 characters in " + ms + " ms");
        for (TextWords.Item i : bigFound) if (i.word.equals("Verwaltung")) ok(i.count > 50, "counted in a long text: " + i.count);
    }

    /** The longest text the "Words from a text" screen looks at (TextWordsActivity.MAX_TEXT, an Android class). */
    static final class TextWordsLong {
        static final int MAX = 20000;
    }

    static void dictation() {
        eq(Dictation.Grade.RIGHT, Dictation.check("der Tisch", "der Tisch", Lang.DE).grade, "exact");
        eq(Dictation.Grade.ALMOST, Dictation.check("Ich gehe nach Hause.", "ich gehe nach Hause", Lang.DE).grade, "German: capitals count");
        eq(Dictation.Grade.RIGHT, Dictation.check("Ich gehe nach Hause.", "Ich gehe nach Hause", Lang.DE).grade, "punctuation does not count");
        eq(Dictation.Grade.ALMOST, Dictation.check("der Tisch", "der tisch", Lang.DE).grade, "German noun in lower case: almost");
        eq(Dictation.NOTE_CAPITAL, Dictation.check("der Tisch", "der tisch", Lang.DE).note, "capital note");
        eq(Dictation.Grade.ALMOST, Dictation.check("müde", "muede", Lang.DE).grade, "ue for ü: almost");
        eq(Dictation.Grade.ALMOST, Dictation.check("die Straße", "die Strasse", Lang.DE).grade, "ss for ß: almost");
        eq(Dictation.Grade.RIGHT, Dictation.check("House", "house", Lang.EN).grade, "English first letter case");
        eq(Dictation.Grade.ALMOST, Dictation.check("beautiful", "beautifull", Lang.EN).grade, "one typo in a long word");
        eq(Dictation.Grade.WRONG, Dictation.check("cat", "cut", Lang.EN).grade, "short word, wrong letter");
        eq(Dictation.Grade.WRONG, Dictation.check("cat", "  ", Lang.EN).grade, "empty answer");
        eq(Dictation.Grade.RIGHT, Dictation.check("It’s late.", "It's late", Lang.EN).grade, "curly apostrophe");
        boolean[] m = Dictation.missed("Tisch", "Tich");
        eq("[false, false, true, false, false]", Arrays.toString(m), "missed letter marked");
        boolean[] m2 = Dictation.missed("der Tisch", "");
        eq(false, m2[3], "space never marked");
        eq(1, Dictation.distance("Haus", "Hause"), "distance");
        List<String> pool = Arrays.asList("a", "b", "c", "d", "e", "f", "g");
        List<String> first = Dictation.pick(pool, 5, new Random(1), new HashSet<>());
        eq(5, first.size(), "five picked");
        eq(5, new HashSet<>(first).size(), "no repeats");
        List<String> second = Dictation.pick(pool, 5, new Random(2), new HashSet<>(first));
        List<String> fresh = new ArrayList<>(pool);
        fresh.removeAll(first);
        ok(second.containsAll(fresh), "new items come first: " + second);
        eq(2, Dictation.pick(Arrays.asList("x", "y"), 5, new Random(), null).size(), "small pool");
    }

    static void notebook() throws IOException {
        File f = File.createTempFile("nbook", ".json");
        f.delete();
        Notebook nb = new Notebook(f);
        nb.save(Lang.DE, "müde", "tired\nخسته", "", 1000);
        nb.save(Lang.DE, "Tisch", "table\nمیز", "Home", 3000);
        nb.save(Lang.EN, "apple", "Apfel\nسیب", "", 2000);
        List<Notebook.Card> all = nb.saved(null);
        eq(1, Notebook.filter(all, "mude").size(), "search without umlaut");
        eq(1, Notebook.filter(all, "MÜDE").size(), "search in any case");
        eq(1, Notebook.filter(all, "میز").size(), "search in the translation");
        eq(1, Notebook.filter(all, "\u0645\u064A\u0632").size(), "Arabic letter forms");
        eq(3, Notebook.filter(all, " ").size(), "empty search: all");
        List<Notebook.Card> s = new ArrayList<>(all);
        Notebook.sort(s, Notebook.SORT_AZ, c -> null);
        eq("apple", s.get(0).word, "A to Z");
        eq("Tisch", s.get(2).word, "A to Z, umlaut as its letter");
        Notebook.sort(s, Notebook.SORT_OLDEST, c -> null);
        eq("müde", s.get(0).word, "oldest first");
        Notebook.sort(s, Notebook.SORT_NEWEST, c -> null);
        eq("Tisch", s.get(0).word, "newest first");
        Map<String, String> lv = new TreeMap<>();
        lv.put("apple", "A1");
        lv.put("müde", "A2");
        Notebook.sort(s, Notebook.SORT_LEVEL, c -> lv.get(c.word));
        eq(Arrays.asList("apple", "müde", "Tisch"), Arrays.asList(s.get(0).word, s.get(1).word, s.get(2).word), "by level, unknown last");
        // a lapse is a learned word forgotten (1.76): learned first, then forgotten
        Notebook.Card ap = nb.get(Lang.EN, "apple");
        nb.answer(ap, Notebook.GOOD, 0);
        nb.answer(ap, Notebook.AGAIN, ap.due + 1);
        Notebook.sort(s, Notebook.SORT_HARDEST, c -> null);
        eq("apple", s.get(0).word, "hardest first");

        int added = nb.saveAll(Lang.DE, Arrays.asList("Genehmigung", "müde", "verweigern"), w -> w.equals("verweigern") ? "" : "x", "Text", 5000);
        eq(2, added, "saveAll: already saved word not counted");
        eq("", nb.get(Lang.DE, "müde").folder, "saveAll keeps the folder of a saved word");
        ok(nb.folders().contains("Text"), "folder created");
        eq(1, nb.withoutBack().size(), "word without translation");
        nb.setBack(Lang.DE, "verweigern", "refuse");
        eq(0, nb.withoutBack().size(), "translation filled in");
        eq("refuse", new Notebook(f).get(Lang.DE, "verweigern").back, "saved to the file");

        // merge (restore)
        File f2 = File.createTempFile("nbook2", ".json");
        f2.delete();
        Notebook other = new Notebook(f2);
        other.save(Lang.EN, "apple", "Apfel", "Fruit", 100);
        other.save(Lang.EN, "pear", "Birne", "Fruit", 200);
        for (int i = 0; i < 4; i++) other.answer(other.get(Lang.EN, "apple"), Notebook.GOOD, 0);
        other.addFolder("Empty");
        int n = nb.merge(other.toJson());
        eq(1, n, "one new word from the backup");
        ok(nb.isSaved(Lang.EN, "pear"), "new word saved");
        eq(4, nb.get(Lang.EN, "apple").reps, "more review progress wins");
        eq("Fruit", nb.get(Lang.EN, "apple").folder, "a word without a folder gets the backup's folder");
        eq("Home", nb.get(Lang.DE, "Tisch").folder, "own folder kept");
        ok(nb.folders().contains("Fruit") && nb.folders().contains("Empty"), "folders added");
        eq(0, nb.merge("{broken"), "a broken backup adds nothing");
        ok(nb.isSaved(Lang.DE, "Tisch"), "and deletes nothing");
        f.delete();
        f2.delete();
        new File(f.getPath() + ".tmp").delete();
    }

    static Lookup lk(String q, Lang src, String tr, String suggestion) {
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(src == Lang.EN ? Lang.DE : Lang.EN, tr, new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "x", new ArrayList<>()));
        return new Lookup(q, src, rs, "Google", 1000, suggestion);
    }

    static void review() throws IOException {
        List<Lookup> recent = Arrays.asList(
                lk("Haus", Lang.DE, "house", ""),
                lk("hous", Lang.EN, "Haus", "house"),            // a typo with "Did you mean"
                lk("xqzv", Lang.EN, "xqzv", ""),                 // not a word: the translation only repeats it
                lk("eihnschlafen", Lang.DE, "fall asleep", ""),  // a typo the service still translated
                lk("give up", Lang.EN, "aufgeben", ""),
                lk("how are you today my friend", Lang.EN, "wie geht es", ""));
        List<Lookup> ok = Notebook.reviewable(recent, en, de);
        List<String> qs = new ArrayList<>();
        for (Lookup l : ok) qs.add(l.query);
        eq(Arrays.asList("Haus", "give up"), qs, "only real words are reviewed");
        File f = File.createTempFile("nbrev", ".json");
        f.delete();
        Notebook nb = new Notebook(f);
        List<Notebook.Card> due = nb.due(null, ok, 5000, 20);
        eq(2, due.size(), "recent words are due");
        eq(0, nb.size(), "nothing is stored before a review");
        nb.answer(due.get(0), Notebook.GOOD, 5000);
        eq(1, nb.size(), "a reviewed word is kept");
        nb.forgetRecent(Lang.DE, "Haus");
        nb.forgetRecent(Lang.EN, "give up");
        eq(0, nb.size(), "removed from Recent: no longer reviewed");
        nb.save(Lang.DE, "Tisch", "table", "", 1);
        nb.forgetAllRecent();
        ok(nb.isSaved(Lang.DE, "Tisch"), "clearing Recent keeps saved words");
        f.delete();
    }

    static void backup() throws IOException {
        File hf = File.createTempFile("hist", ".json");
        hf.delete();
        History h = new History(hf);
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "house", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "خانه", new ArrayList<>()));
        Lookup haus = new Lookup("Haus", Lang.DE, rs, "Google", 1000);
        h.add(haus);
        List<Lookup.Result> rs2 = new ArrayList<>();
        rs2.add(new Lookup.Result(Lang.DE, "Hund", new ArrayList<>()));
        rs2.add(new Lookup.Result(Lang.FA, "سگ", new ArrayList<>()));
        Lookup dog = new Lookup("dog", Lang.EN, rs2, "Google", 50_000);
        h.add(dog);
        eq(dog, h.items().get(0), "newest first");
        h.remove(haus);
        h.restore(haus, 1);
        eq("Haus", h.items().get(1).query, "undo puts it back in its place");
        h.restore(haus, 0);
        eq(2, h.items().size(), "restored once only");

        Map<String, String> settings = new TreeMap<>();
        settings.put("theme", "i:2");
        settings.put("meaningFirst", "b:true");
        settings.put("voiceLang", "s:fa \"x\"");
        Notebook nb = new Notebook(null);
        nb.save(Lang.EN, "apple", "Apfel", "", 1);
        nb.save(Lang.DE, "Haus", "house", "A", 2);
        String text = Backup.create(settings, nb.toJson(), h.toJson(), 1_764_000_000_000L, "1.7");
        Backup.Contents c = Backup.read(text);
        eq(1_764_000_000_000L, c.created, "date");
        eq(2, c.savedWords, "saved words counted");
        eq(2, c.history.size(), "recent words");
        eq(settings, c.settings, "settings, with quotes kept");

        File hf2 = File.createTempFile("hist2", ".json");
        hf2.delete();
        History h2 = new History(hf2);
        List<Lookup.Result> rs3 = new ArrayList<>();
        rs3.add(new Lookup.Result(Lang.EN, "house (new)", new ArrayList<>()));
        rs3.add(new Lookup.Result(Lang.FA, "خانه", new ArrayList<>()));
        h2.add(new Lookup("Haus", Lang.DE, rs3, "Google", 99_000));
        eq(1, h2.merge(c.history), "one new recent word");
        eq(2, h2.items().size(), "merged");
        eq("house (new)", h2.find("Haus", Lang.DE).results.get(0).text, "the newer lookup wins");
        eq("dog", h2.items().get(1).query, "sorted newest first");

        Notebook nb2 = new Notebook(null);
        eq(2, nb2.merge(c.notebookJson), "words restored");
        ok(nb2.folders().contains("A"), "folders restored");

        for (String bad : new String[]{"", "{}", "[1,2]", "{\"kind\":\"other\"}", "not json", "{\"kind\":\"trilingo-backup\",\"format\":99}"}) {
            boolean threw = false;
            try {
                Backup.read(bad);
            } catch (IllegalArgumentException e) {
                threw = true;
            }
            ok(threw, "not a backup: " + bad);
        }
        eq("{\"a\":[1,2.5,\"x\",true,null],\"b\":{}}", Json.write(Json.parse("{\"a\":[1,2.5,\"x\",true,null],\"b\":{}}")), "JSON written back");
        hf.delete();
        hf2.delete();
    }

    /** Fixes from the code audit: backups keep learning progress, damaged files are kept, folder names. */
    static void audit() throws IOException {
        long now = 1_764_000_000_000L;
        // the days learned travel with a backup (streak, charts)
        Notebook a = new Notebook(null);
        a.save(Lang.EN, "apple", "Apfel", "", now);
        a.progress.add(now, Progress.REVIEWS, 3);
        a.progress.add(now - 86_400_000L, Progress.REVIEWS, 2);
        Notebook b = new Notebook(null);
        b.progress.add(now, Progress.REVIEWS, 1);
        b.merge(a.toJson());
        eq(3, b.progress.on(Progress.day(now), Progress.REVIEWS), "a day keeps the larger count");
        eq(2, b.progress.streak(now), "the streak comes back");

        // the learning plan in the backup, merged: the word that got further wins
        String plan = "{\"learning\":\"de\",\"tracks\":{\"de\":{\"level\":\"B1\",\"new\":7}},\"words\":["
                + "{\"l\":\"de\",\"w\":\"Tisch\",\"s\":4,\"r\":5},{\"l\":\"de\",\"w\":\"Haus\",\"s\":1}]}";
        String text = Backup.create(new TreeMap<>(), a.toJson(), "[]", plan, now, "1.17");
        Backup.Contents c = Backup.read("\uFEFF" + text);
        ok(c.courseJson != null, "the learning plan is in the backup (and a BOM does not stop it)");
        Course here = new Course(null);
        here.merge("{\"learning\":\"de\",\"words\":[{\"l\":\"de\",\"w\":\"Haus\",\"s\":3}]}");
        here.merge(c.courseJson);
        eq(4, here.words.get("de|tisch").stage, "a missing word is added");
        eq(3, here.words.get("de|haus").stage, "a word that got further here keeps its stage");
        eq("B1", here.track(Lang.DE).level, "the higher level");
        // a word answered more since the backup (and back to a lower stage after mistakes) is not reset
        Course later = new Course(null);
        later.merge("{\"learning\":\"de\",\"words\":[{\"l\":\"de\",\"w\":\"Tisch\",\"s\":2,\"r\":6,\"x\":3}]}");
        later.merge(c.courseJson);
        eq(2, later.words.get("de|tisch").stage, "newer progress kept");
        eq(null, Backup.read(Backup.create(new TreeMap<>(), "{}", "[]", now, "1.16")).courseJson, "older backups: no plan");

        // renaming a folder to the name of another: one folder, not two of the same name
        Notebook f = new Notebook(null);
        f.addFolder("Work");
        f.addFolder("Travel");
        f.save(Lang.EN, "desk", "Tisch", "Work", now);
        f.renameFolder("Work", "Travel");
        eq(1, java.util.Collections.frequency(f.folders(), "Travel"), "one Travel folder");
        ok(!f.folders().contains("Work"), "Work is gone");
        eq(1, f.count("Travel"), "its words moved");

        // a damaged file is kept aside, not overwritten by the next save; a save cut short is read back
        File dir = java.nio.file.Files.createTempDirectory("store").toFile();
        File nbFile = new File(dir, "notebook.json");
        java.nio.file.Files.write(nbFile.toPath(), "{\"cards\":[{\"l\":\"en\",\"w\":\"ap".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Notebook broken = new Notebook(nbFile);
        eq(0, broken.count(null), "a damaged file starts empty");
        File[] kept = damagedCopies(nbFile);
        eq(1, kept.length, "but is kept as damaged/notebook.json.bad-<time>");
        broken.save(Lang.EN, "pear", "Birne", "", now);
        ok(new String(java.nio.file.Files.readAllBytes(kept[0].toPath()),
                java.nio.charset.StandardCharsets.UTF_8).contains("\"ap"), "the damaged copy is not overwritten");
        ok(FileStore.write(nbFile, "{\"cards\":[]}"), "written");
        ok(!new File(dir, "notebook.json.tmp").exists(), "no temporary file left");
        File only = new File(dir, "history.json");
        java.nio.file.Files.write(new File(dir, "history.json.tmp").toPath(), "[]".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        eq("[]", FileStore.read(only), "a save that was not renamed is still read");
        File dmg = FileStore.damagedDir(nbFile);
        if (dmg.listFiles() != null) for (File x : dmg.listFiles()) x.delete();
        dmg.delete();
        for (File x : dir.listFiles()) x.delete();
        dir.delete();

        // a long scanned text goes out in parts, cut after sentences
        StringBuilder t = new StringBuilder();
        for (int i = 0; i < 60; i++) t.append("این یک جملهٔ نسبتاً بلند برای آزمایش است. ");
        List<ScanFlow.Part> parts = ScanFlow.parts(t.toString(), 450, Lang.FA);
        ok(parts.size() > 1, "split");
        StringBuilder all = new StringBuilder();
        for (ScanFlow.Part p : parts) {
            ok(p.text.length() <= 450 && p.text.endsWith("."), "each part a whole sentence or more: " + p.text.length());
            all.append(p.glue).append(p.text);
        }
        eq(t.toString().trim(), all.toString(), "nothing lost");
        eq(1, ScanFlow.parts("short", 450, null).size(), "a short text: one part");

        // Translations shown: only English chosen
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, "house", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, "خانه", new ArrayList<>()));
        Lookup haus = new Lookup("Haus", Lang.DE, rs, "Google", 1);
        java.util.Set<Lang> onlyEn = java.util.EnumSet.of(Lang.EN);
        eq(1, haus.shownIn(onlyEn).size(), "German word: English only");
        eq(Lang.EN, haus.shownIn(onlyEn).get(0).lang, "the English one");
        List<Lookup.Result> rs2 = new ArrayList<>();
        rs2.add(new Lookup.Result(Lang.DE, "Haus", new ArrayList<>()));
        rs2.add(new Lookup.Result(Lang.FA, "خانه", new ArrayList<>()));
        eq(2, new Lookup("house", Lang.EN, rs2, "Google", 1).shownIn(onlyEn).size(),
                "an English word: nothing to hide it to, both shown (never an empty screen)");
        java.util.Set<Lang> enDe = java.util.EnumSet.of(Lang.EN, Lang.DE);
        eq(1, new Lookup("house", Lang.EN, rs2, "Google", 1).shownIn(enDe).size(), "English and German chosen: German for an English word");
        eq(2, haus.shownIn(null).size(), "no choice: all");
    }

    /** The damaged copies kept of {@code file} ("damaged/name.bad-<time>"). */
    static File[] damagedCopies(File file) {
        File[] fs = FileStore.damagedDir(file).listFiles((d, n) -> n.startsWith(file.getName() + ".bad-"));
        return fs == null ? new File[0] : fs;
    }

    /** Findings of the second audit: backups, damaged files, failed saves, folders. */
    static void auditFixes() throws IOException {
        // a backup's numbers are taken only within what the app can show (theme 3 broke Settings)
        ok(Backup.settingOk("theme", 2) && !Backup.settingOk("theme", 3) && !Backup.settingOk("theme", -1), "theme 0..2");
        ok(Backup.settingOk("style", 0) && Backup.settingOk("style", 2) && !Backup.settingOk("style", 3) && !Backup.settingOk("style", -1), "style 0..2");
        ok(Backup.settingOk("widgetTheme", 0) && !Backup.settingOk("widgetTheme", 3), "widget theme 0..2");
        ok(Backup.settingOk("textScale", Backup.TEXT_SCALES.length - 1) && !Backup.settingOk("textScale", Backup.TEXT_SCALES.length),
                "text size within the sizes");
        ok(Backup.settingOk("service", Services.MYMEMORY) && !Backup.settingOk("service", 7), "a known service only");
        ok(Backup.settingOk("notebookSort", Notebook.SORT_DUE) && !Backup.settingOk("notebookSort", Notebook.SORT_DUE + 1), "a known order");
        ok(Backup.settingOk("reminder", -1) && Backup.settingOk("reminder", 23 * 60 + 59) && !Backup.settingOk("reminder", 24 * 60),
                "reminder: off or a time of day");
        ok(!Backup.settingOk("somethingElse", 1) && !Backup.settingOk(null, 1), "unknown numbers are not taken");

        // every damage is kept (not only the first), the newest three
        File dir = Files.createTempDirectory("damage").toFile();
        File f = new File(dir, "history.json");
        for (int i = 0; i < 5; i++) {
            Files.write(f.toPath(), ("broken " + i).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            FileStore.keepDamaged(f, 1000 + i);
        }
        File[] kept = damagedCopies(f);
        eq(FileStore.KEEP_DAMAGED, kept.length, "the newest three damaged copies are kept");
        java.util.Set<String> names = new HashSet<>();
        for (File k : kept) names.add(k.getName());
        ok(names.contains("history.json.bad-1004") && names.contains("history.json.bad-1002") && !names.contains("history.json.bad-1001"),
                "the newest ones: " + names);
        Files.write(f.toPath(), "again".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        FileStore.keepDamaged(f, 1004);                  // the same moment twice: a copy of its own
        eq(FileStore.KEEP_DAMAGED, damagedCopies(f).length, "still three");
        ok(new File(FileStore.damagedDir(f), "history.json.bad-1005").isFile(), "the second damage of one moment is kept too");

        // a save that fails (storage full, here: no folder) is remembered and told once, until a save works
        while (FileStore.takeSaveFailure()) { /* earlier ones */ }
        File nowhere = new File(new File(dir, "missing-folder"), "notebook.json");
        Notebook nb = new Notebook(nowhere);
        nb.save(Lang.EN, "pear", "Birne", "", 1);
        ok(FileStore.saveFailing(), "the failed save is known");
        ok(FileStore.takeSaveFailure(), "and told");
        ok(!FileStore.takeSaveFailure(), "once");
        ok(new File(dir, "missing-folder").mkdirs(), "space again");
        nb.save(Lang.EN, "apple", "Apfel", "", 2);
        ok(!FileStore.saveFailing(), "a save that works clears it");
        ok(new Notebook(nowhere).isSaved(Lang.EN, "pear"), "and the earlier word is on the disk now");

        // restoring counts saved words, not the review progress of words only looked up
        Notebook from = new Notebook(null);
        from.save(Lang.EN, "desk", "Tisch", "", 1);
        from.answer(card("chair", "Stuhl"), Notebook.GOOD, 1);     // a recent word, reviewed: a card, not saved
        from.answer(card("lamp", "Lampe"), Notebook.GOOD, 1);
        from.save(Lang.EN, "lamp", "Lampe", "", 2);                 // saved there, only reviewed here
        Notebook into = new Notebook(null);
        into.answer(card("lamp", "Lampe"), Notebook.AGAIN, 1);
        eq(2, into.merge(from.toJson()), "desk and lamp are saved words now; chair is not counted");
        ok(into.get(Lang.EN, "chair") != null && !into.isSaved(Lang.EN, "chair"), "the recent word's progress still comes");

        // renaming a folder: other case of another folder's name: one folder; a case change of itself: renamed
        Notebook fo = new Notebook(null);
        fo.addFolder("Work");
        fo.addFolder("travel");
        fo.save(Lang.EN, "desk", "Tisch", "Work", 1);
        fo.save(Lang.EN, "train", "Zug", "travel", 1);
        fo.renameFolder("Work", "Travel");
        eq(Arrays.asList("Travel"), fo.folders(), "one folder, named as typed now");
        eq(2, fo.count("Travel"), "the words of both");
        fo.renameFolder("Travel", "TRAVEL");
        eq(Arrays.asList("TRAVEL"), fo.folders(), "only the case changed: renamed");
        eq(2, fo.count("TRAVEL"), "its words follow");
        ok(!fo.addFolder("travel"), "addFolder still sees it in any case");

        for (File x : FileStore.damagedDir(f).listFiles()) x.delete();
        FileStore.damagedDir(f).delete();
        for (File x : new File(dir, "missing-folder").listFiles()) x.delete();
        for (File x : dir.listFiles()) x.delete();
        dir.delete();
    }

    private static Notebook.Card card(String word, String back) {
        Notebook.Card c = new Notebook.Card();
        c.lang = Lang.EN;
        c.word = word;
        c.back = back;
        c.folder = "";
        return c;
    }
}
