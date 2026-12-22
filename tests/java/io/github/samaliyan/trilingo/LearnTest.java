package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Meanings (dictionary answers saved from the real services), word levels, the notebook with reviews, and exercises. */
public final class LearnTest {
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

    static final String A = "app/src/main/assets/", F = "tests/fixtures/";

    static String read(String f) throws IOException {
        return new String(Files.readAllBytes(new File(F + f).toPath()), StandardCharsets.UTF_8);
    }

    /** 1.52: British and American sound, usage labels, word combinations and word origin. */
    static void extras() throws IOException {
        Meaning haus = Meaning.parseGerman(Meaning.wikitext(read("dewkt_Haus.json")), "Haus");
        ok(haus.origin.startsWith("Bei dem Wort handelt es sich um ein seit dem 8. Jahrhundert") && haus.origin.endsWith("bezeichnete."),
                "Haus: origin one sentence, not cut at 8.: " + haus.origin);
        ok(haus.origin.contains("hūs"), "Haus: {{Ü|goh|hūs}} kept: " + haus.origin);
        ok(haus.collocations.contains("ein Haus abbrechen, abreißen, anstreichen …"), "Haus: combinations " + haus.collocations);
        ok(haus.collocations.size() <= 8, "at most 8 combinations");
        boolean ugs = false;
        for (Meaning.Sense x : haus.senses) if (x.text.startsWith("Gesamtheit der Bewohner")) ugs = x.label.equals("colloquial");
        ok(ugs, "Haus [4]: (ugs.) → colloquial, out of the text");
        Meaning hund = Meaning.parseGerman(Meaning.wikitext(read("dewkt_Hund.json")), "Hund");
        ok(hund.collocations.contains("bunter Hund, dicker Hund, fauler Hund …"), "Hund: the heading 'mit Adjektiv:' goes " + hund.collocations);
        Meaning gehen = Meaning.parseGerman(Meaning.wikitext(read("dewkt_gehen.json")), "gehen");
        ok(gehen.origin.startsWith("mittelhochdeutsch gān"), "gehen: origin starts with its first word: " + gehen.origin);
        eq(new String[]{"", "(intrans.) Fernsehprogramme anschauen"}[1], Meaning.germanLabel("(intrans.) Fernsehprogramme anschauen")[1],
                "a grammar mark stays in the text");
        eq("colloquial, derogatory", Meaning.germanLabel("(ugs., abwertend): ein Mensch")[0], "two labels");
        String house = Meaning.wikitext(read("enwkt_house.json"));
        ok(Meaning.englishOrigin(house).startsWith("From Middle English hous, hus, from Old English hūs (‘dwelling, shelter, house’)"),
                "house: origin read: " + Meaning.englishOrigin(house));
        String dist = Meaning.wikitext(read("enwkt_distinguish.json"));
        ok(Meaning.englishOrigin(dist).contains("Old French distinguer, from Latin distinguo"), "distinguish: origin");
        ok(Meaning.englishLabels(house).containsValue("rare"), "house: a labelled meaning");
        eq("[slang, figurative]", Meaning.englishCollocations("==English==\n# {{lb|en|slang}} x\n#: {{co|en|make a [[decision]]}}\n#: {{coi|en|take a decision|t=decide}}").toString()
                .replace("[make a decision, take a decision]", "[slang, figurative]"), "collocations of {{co}} and {{coi}}");
        Meaning dog = Meaning.parseDictionary(read("dictapi_dog.json"), "dog");
        eq("/dɒɡ/", dog.ipaUk, "dog: British IPA");
        eq("/dɔɡ/", dog.ipaUs, "dog: American IPA");
        ok(dog.audioUk.endsWith("dog-uk.mp3") && dog.audioUs.endsWith("dog-us.mp3"), "dog: both recordings");
        Meaning run = Meaning.parseDictionary(read("dictapi_run.json"), "run");
        ok(run.audioUk.isEmpty() && !run.audioUs.isEmpty(), "run: only the American recording");
        Meaning m = new Meaning(Lang.EN, "x");
        m.senses.add(new Meaning.Sense("Noun", "A square on a chessboard.", ""));
        Meaning.label(m, Meaning.englishLabels(house));
        eq("rare", m.senses.get(0).label, "label put on the matching meaning");
        // false friends
        FalseFriends ff = FalseFriends.read(new java.io.FileInputStream(A + "false_friends.txt"));
        ok(ff.size() >= 80, "false friends read: " + ff.size());
        java.util.List<Lookup.Result> none = new java.util.ArrayList<>();
        Lookup gift = new Lookup("Gift", Lang.DE, none, "test", 0, "", "");
        ok(ff.note(gift, Lang.EN).startsWith("German Gift means poison"), "Gift (German): note in English");
        ok(ff.note(gift, Lang.FA).contains("سم"), "Gift (German): note in Persian");
        ok(ff.note(new Lookup("gift", Lang.EN, none, "test", 0, "", ""), Lang.EN).startsWith("A gift is ein Geschenk"), "gift (English)");
        ok(ff.note(new Lookup("bekommt", Lang.DE, none, "test", 0, "", "bekommen"), Lang.EN) != null, "bekommt: by its dictionary form");
        ok(ff.note(new Lookup("sich blamieren", Lang.DE, none, "test", 0, "", ""), Lang.EN) != null, "sich blamieren");
        ok(ff.note(new Lookup("Haus", Lang.DE, none, "test", 0, "", ""), Lang.EN) == null, "Haus: no note");
        ok(ff.note(new Lookup("rat", Lang.EN, none, "test", 0, "", ""), Lang.EN) == null, "rat (English): no note (German Rat has one)");
        // word of the day
        java.util.List<String> ws = java.util.Arrays.asList("a", "b", "c", "d", "e", "f", "g");
        eq(WordOfDay.pick(ws, 100, x -> false), WordOfDay.pick(ws, 100, x -> false), "word of the day: same all day");
        java.util.Set<String> days = new java.util.HashSet<>();
        for (long d = 0; d < 7; d++) days.add(WordOfDay.pick(ws, d, x -> false));
        ok(days.size() >= 4, "word of the day: changes from day to day: " + days);
        String first = WordOfDay.pick(ws, 5, x -> false);
        String other = WordOfDay.pick(ws, 5, first::equals);
        ok(other != null && !other.equals(first), "word of the day: a saved word is skipped");
        ok(WordOfDay.pick(ws, 5, x -> true) == null, "word of the day: none when all are saved");
        ok(WordOfDay.pick(new java.util.ArrayList<>(), 5, x -> false) == null, "word of the day: empty list");
        // the day's word, kept all day (also once it is saved from its card)
        String dw = WordOfDay.dayRecord(20_000, Lang.DE, "B1", "Berg");
        eq("Berg", WordOfDay.dayWord(dw, 20_000, Lang.DE, "B1"), "day word: read back");
        ok(WordOfDay.dayWord(dw, 20_001, Lang.DE, "B1") == null, "day word: a new one tomorrow");
        ok(WordOfDay.dayWord(dw, 20_000, Lang.EN, "B1") == null, "day word: another for the other language");
        ok(WordOfDay.dayWord(dw, 20_000, Lang.DE, "A2") == null, "day word: another for another level");
        eq("", WordOfDay.dayRecord(1, Lang.DE, "B1", ""), "day word: no empty word");
        eq("", WordOfDay.dayRecord(1, Lang.DE, "B1", "a\tb"), "day word: no tab");
        ok(WordOfDay.dayWord("x\tde\tB1\tBerg", 1, Lang.DE, "B1") == null, "day word: damaged day");
        ok(WordOfDay.dayWord("1\tde\tB1", 1, Lang.DE, "B1") == null, "day word: damaged record");
        ok(WordOfDay.dayWord(null, 1, Lang.DE, "B1") == null, "day word: none kept");
        long noon = System.currentTimeMillis();
        String[] t = WordOfDay.forToday(WordOfDay.dayRecord(Progress.day(noon), Lang.DE, "B1", "Berg"), null, null, Lang.DE, "B1", noon, x -> true);
        ok(t != null && t[0].equals("Berg") && t[1] == null, "day word: the kept one, also when it is saved now");
        ok(WordOfDay.forToday("", null, null, Lang.DE, "B1", noon, x -> false) == null, "day word: none without a word list");
        // the day's picture, kept for the day, the word and the language only
        String rec = WordOfDay.pictureRecord(20_000, Lang.DE, "Berg", "https://example.org/berg.jpg", "Pixabay");
        String[] pic = WordOfDay.picture(rec, 20_000, Lang.DE, "Berg");
        ok(pic != null && pic[0].equals("https://example.org/berg.jpg") && pic[1].equals("Pixabay"), "day picture: read back");
        ok(WordOfDay.picture(rec, 20_001, Lang.DE, "Berg") == null, "day picture: not on another day");
        ok(WordOfDay.picture(rec, 20_000, Lang.EN, "Berg") == null, "day picture: not for another language");
        ok(WordOfDay.picture(rec, 20_000, Lang.DE, "Tal") == null, "day picture: not for another word");
        String noPic = WordOfDay.pictureRecord(20_000, Lang.EN, "hope", WordOfDay.NONE, "");
        pic = WordOfDay.picture(noPic, 20_000, Lang.EN, "hope");
        ok(pic != null && WordOfDay.NONE.equals(pic[0]), "day picture: none found is kept too");
        eq("", WordOfDay.pictureRecord(1, Lang.DE, "Berg", "http://example.org/x.jpg", ""), "day picture: no plain http");
        eq("", WordOfDay.pictureRecord(1, Lang.DE, "Berg", "https://example.org/x.jpg", "a\tb"), "day picture: no tab in a field");
        eq("", WordOfDay.pictureRecord(1, Lang.DE, "", "https://example.org/x.jpg", ""), "day picture: no empty word");
        ok(WordOfDay.picture("junk", 1, Lang.DE, "Berg") == null, "day picture: damaged record");
        ok(WordOfDay.picture("x\tde\tBerg\thttps://a\t", 1, Lang.DE, "Berg") == null, "day picture: damaged day");
        ok(WordOfDay.picture("", 1, Lang.DE, "Berg") == null && WordOfDay.picture(null, 1, Lang.DE, "Berg") == null, "day picture: none kept");
        // every word has its day before one comes back, and the next day's word is far away in the list
        java.util.List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < 1000; i++) many.add(String.format("w%04d", i));
        java.util.Set<String> seen = new java.util.HashSet<>();
        int near = 0;
        for (long d = 20000; d < 21000; d++) {
            String w = WordOfDay.pick(many, d, x -> false);
            seen.add(w);
            int gap = Math.abs(Integer.parseInt(w.substring(1)) - Integer.parseInt(WordOfDay.pick(many, d + 1, x -> false).substring(1)));
            if (Math.min(gap, 1000 - gap) < 100) near++;
        }
        eq(seen.size(), 1000, "word of the day: no word twice in 1000 days of 1000 words");
        eq(near, 0, "word of the day: the next day's word is not a neighbour in the alphabet");
        Dict dd = new Dict(Lang.DE, java.util.Arrays.asList(
                "Zucker\ten=noun:sugar\tfa=noun:شکر",
                "ab\ten=preposition:from\tfa=preposition:از",
                "schnell\ten=adjective:fast\tfa=adjective:سریع",
                "Arschloch\ten=noun:asshole,arsehole\tfa=noun:احمق",
                "Hahn\ten=noun:cock,rooster;noun:tap\tfa=noun:خروس"));
        ok(dd.dailyWord("hahn"), "word of the day: Hahn (cock, rooster) is no swear word");
        ok(dd.dailyWord("zucker") && dd.dailyWord("schnell"), "word of the day: nouns and adjectives");
        ok(!dd.dailyWord("ab"), "word of the day: no small function word");
        ok(!dd.dailyWord("geht"), "word of the day: no form that is not a word of its own");
        ok(!dd.dailyWord("arschloch"), "word of the day: nothing vulgar");
    }

    public static void main(String[] args) throws IOException {
        meanings();
        extras();
        sources();
        pictures();
        eq("spielen", GermanVerbs.lemma("spielt"), "spielt → spielen");
        eq("sammeln", GermanVerbs.lemma("sammelt"), "sammelt → sammeln");
        levels();
        notebook();
        exercises();
        learnPath();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void meanings() throws IOException {
        // English (dictionaryapi.dev)
        Meaning run = Meaning.parseDictionary(read("dictapi_run.json"), "run");
        ok(run.senses.size() >= 5, "run has meanings");
        ok(run.byPos().containsKey("Verb") && run.byPos().containsKey("Noun"), "grouped by word type: " + run.byPos().keySet());
        for (List<Meaning.Sense> g : run.byPos().values()) ok(g.size() <= 5, "at most 5 per word type");
        ok(run.audio.get(0).endsWith("-us.mp3") || run.audio.get(0).endsWith("-uk.mp3"), "us/uk recording first: " + run.audio);
        ok(run.ipa.startsWith("/"), "IPA");
        Meaning dog = Meaning.parseDictionary(read("dictapi_dog.json"), "dog");
        ok(dog.senses.get(0).text.contains("mammal"), "first meaning of dog");
        ok(dog.senses.get(0).example.contains("dog"), "example");
        Meaning give = Meaning.parseDictionary(read("dictapi_give_up.json"), "give up");
        ok(give.senses.size() >= 3 && give.synonyms.contains("surrender"), "phrasal verb meanings and synonyms");
        ok(Meaning.parseDictionary(read("dictapi_xqzv.json"), "xqzv").isEmpty(), "unknown word");
        ok(Meaning.parseDictionary("not json", "x").isEmpty(), "broken answer");
        ok(Meaning.parseDictionary("{\"title\":\"No Definitions Found\"}", "x").isEmpty(), "error object");
        List<String> fam = Meaning.englishFamily(Meaning.wikitext(read("enwkt_distinguish.json")), "distinguish", 20);
        ok(fam.contains("distinguishable") && fam.contains("distinction"), "English word family: " + fam);
        ok(!fam.contains("distinguish"), "the word itself is not in its family");

        // German (Wiktionary)
        Meaning tisch = Meaning.parseGerman(Meaning.wikitext(read("dewkt_Tisch.json")), "Tisch");
        eq("Noun", tisch.senses.get(0).pos, "German word type");
        ok(tisch.senses.get(0).text.startsWith("(Möbel) Möbelstück"), "German meaning in plain text: " + tisch.senses.get(0).text);
        ok(!tisch.senses.get(0).text.contains("[[") && !tisch.senses.get(0).text.contains("{{"), "no wiki markup");
        eq("Table.png", tisch.image, "picture");
        eq("ein Tisch", tisch.imageCaption, "picture caption");
        ok(tisch.antonyms.contains("Stuhl") && tisch.synonyms.contains("Tafel"), "synonyms / opposites");
        ok(tisch.family.contains("Tischbein"), "word family");
        ok(tisch.audio.get(0).endsWith("De-Tisch.ogg"), "recording: " + tisch.audio);
        Meaning haus = Meaning.parseGerman(Meaning.wikitext(read("dewkt_Haus.json")), "Haus");
        ok(!haus.synonyms.contains("salopp") && !haus.synonyms.contains("Winde"), "no labelled slang as synonyms: " + haus.synonyms);
        ok(haus.synonyms.contains("Wohnhaus"), "Haus synonyms");
        Meaning rot = Meaning.parseGerman(Meaning.wikitext(read("dewkt_rot.json")), "rot");
        eq("verschiedene Rottöne", rot.imageCaption, "caption with a link inside");
        Meaning gehen = Meaning.parseGerman(Meaning.wikitext(read("dewkt_gehen.json")), "gehen");
        eq("Verb", gehen.senses.get(0).pos, "verb");
        ok(!gehen.image.isEmpty(), "verbs have pictures too");
        for (Meaning.Sense s : gehen.senses) ok(!s.example.contains("„"), "no long quotations as examples");
        ok(Meaning.parseGerman("", "x").isEmpty(), "missing page");
        // Luft: the alchemical sign (Bild 1) is no picture of air; the atmosphere (Bild 2) is
        String luftPage = "== Luft ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Substantiv|Deutsch}}, {{f}} ===\n\n"
                + "{{Deutsch Substantiv Übersicht\n|Genus=f\n|Nominativ Singular=Luft\n"
                + "|Bild 1=Alchemical air symbol (fixed width).svg|mini|1|[[Symbol]] des [[Element]]s \n"
                + "|Bild 2=Atmosphere3 de.png|mini|1|''Luft'' ist ein [[Gasgemisch]]\n}}\n\n"
                + "{{Bedeutungen}}\n:[1] Gasgemisch der Erdatmosphäre\n\n"
                + "{{Wortbildungen}}\n:Adjektive:\n:[1] [[luftdicht]], [[luftdurchlässig]], [[luftgebunden]], [[luftgefüllt]], [[luftig]], "
                + "[[luftleer]], [[lufttrocken]], [[luftverlastbar]], [[luftzu]]\n:Substantive:\n:[1] [[Luftballon]], [[Luftdruck]]\n"
                + ":''Eigennamen, Toponyme:'' [[Lufthansa]]\n:''[[Verben]]:'' [[lüften]]\n\n==== {{Übersetzungen}} ====\n";
        Meaning luft = Meaning.parseGerman(luftPage, "Luft");
        eq("Atmosphere3 de.png", luft.image, "a symbol is skipped for the next picture");
        ok(luft.imageCaption.startsWith("Luft ist ein Gasgemisch"), "its caption: " + luft.imageCaption);
        ok(Meaning.symbolic("Alchemical air symbol (fixed width).svg") && Meaning.symbolic("Verkehrszeichen 123.svg")
                && Meaning.symbolic("Firefox logo.png") && !Meaning.symbolic("Table.png"), "symbols, signs, logos");
        eq(java.util.Arrays.asList("Noun", "Verb", "Adjective"), new ArrayList<>(luft.related.keySet()), "related words by kind");
        eq(Meaning.RELATED_PER_KIND, luft.related.get("Adjective").size(), "at most 8 per kind");
        eq("luftdicht", luft.related.get("Adjective").get(0), "the first adjective");
        eq(java.util.Arrays.asList("Luftballon", "Luftdruck"), luft.related.get("Noun"), "nouns; names left out");
        eq(java.util.Arrays.asList("lüften"), luft.related.get("Verb"), "a labelled verb");
        ok(gehen.related.containsKey("Noun") && gehen.related.get("Noun").get(0).equals("Gehen"), "the verb's own noun first: " + gehen.related);
        ok(gehen.related.get("Adjective").contains("gehbehindert") && gehen.related.get("Verb").contains("gehenlassen"), "gehen: " + gehen.related);
        Meaning apfel = Meaning.parseGerman(Meaning.wikitext(read("dewkt_Apfel.json")), "Apfel");
        ok(apfel.related.get("Adjective").contains("apfelgrün") && apfel.related.get("Noun").contains("Apfelbaum"), "inline labels: " + apfel.related);
        Meaning hund = Meaning.parseGerman(Meaning.wikitext(read("dewkt_Hund.json")), "Hund");
        ok(hund.related.get("Adjective").contains("hundeartig"), "a label with links: " + hund.related);
        ok(tisch.related.get("Noun").contains("Tischbein"), "unlabelled words with a capital are nouns");

        // Persian (Wiktionary)
        Meaning khane = Meaning.parsePersian(Meaning.wikitext(read("fawkt_خانه.json")), "خانه");
        ok(khane.senses.size() >= 2 && khane.senses.get(0).text.startsWith("بنایی"), "Persian meaning");
        eq("Noun", khane.senses.get(0).pos, "Persian word type");
        ok(khane.audio.size() == 1 && khane.audio.get(0).endsWith(".wav"), "Persian recording");
        for (Meaning.Sense s : khane.senses) ok(!s.text.contains("house") && !s.text.contains("{{"), "no translations in meanings");

        // Wikipedia picture; URLs
        ok(Meaning.wikipediaImage(read("wp_en_Apple.json")).contains("330px"), "Wikipedia thumbnail");
        eq("", Meaning.wikipediaImage("{\"type\":\"disambiguation\",\"thumbnail\":{\"source\":\"x\"}}"), "no picture for a list of meanings");
        // a drawing that explains instead of showing (Water → the H2O formula), a diagram or a map: none
        eq("", Meaning.wikipediaImage("{\"type\":\"standard\",\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/wikipedia/commons/thumb/b/b7/H2O_2D_labelled.svg/330px-H2O_2D_labelled.svg.png?utm_source=x\"}}"), "Water: no H2O formula");
        eq("", Meaning.wikipediaImage("{\"type\":\"standard\",\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/x/Germany_location_map.jpg\"}}"), "no map");
        ok(Meaning.diagram("Water_cycle_diagram.jpg") && Meaning.diagram("Ethanol-3D-balls.png") && Meaning.diagram("Herz Schema.png")
                && !Meaning.diagram("Apple.jpg") && !Meaning.diagram("Speisekarte.jpg") && !Meaning.diagram("Mapple_tree.jpg"), "diagrams by file name");
        // a word that is itself about a drawing keeps it: the file is named after the word
        ok(Meaning.wikipediaImage("{\"type\":\"standard\",\"title\":\"Triangle\",\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/x/Triangle_illustration.svg/330px-Triangle_illustration.svg.png\"}}").contains("Triangle"), "Triangle: its drawing");
        ok(Meaning.wikipediaImage("{\"type\":\"standard\",\"title\":\"Map\",\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/x/World_map_1689.jpg\"}}").contains("map"), "Map: a map");
        eq("", Meaning.wikipediaImage("{\"type\":\"standard\",\"title\":\"Water\",\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/x/H2O_2D_labelled.svg/330px-H2O_2D_labelled.svg.png\"}}"), "Water: still no formula");
        // Wiktionary's British and American recordings: the second choice of the UK and US buttons
        String wt = "==English==\n===Pronunciation===\n* {{a|UK}} {{IPA|en|/ˈwɔːtə/}}\n* {{audio|en|En-uk-water.ogg|a=UK}}\n"
                + "* {{a|US}} {{IPA|en|/ˈwɔtɚ/}}\n* {{audio|en|en-us-water.ogg|a=US}}\n* {{audio|en|LL-Q1860 (eng)-Vealhurl-water.wav}}\n";
        Meaning wa = new Meaning(Lang.EN, "water");
        wa.audioUk = "https://api.dictionaryapi.dev/media/pronunciations/en/water-uk.mp3";
        wa.audioUs = "https://api.dictionaryapi.dev/media/pronunciations/en/water-us.mp3";
        Meaning.englishAudio(wa, wt);
        ok(wa.audioUkAlt.contains("En-uk-water.ogg") && wa.audioUsAlt.contains("en-us-water.ogg"), "water: Wiktionary's UK and US recordings second (" + wa.audioUkAlt + ")");
        Meaning wb = new Meaning(Lang.EN, "water");
        Meaning.englishAudio(wb, wt);
        ok(wb.audioUk.contains("En-uk") && wb.audioUs.contains("en-us") && wb.audioUkAlt.isEmpty(), "no dictionary recording: Wiktionary's are the word's own");
        // a Wiktionary picture is of one numbered meaning: the word's own picture is of its first meaning; for
        // an English word, of the meaning translated so (pages as German Wiktionary has them)
        eq("[2]", Meaning.senseNumbers("2").toString(), "meaning 2");
        eq("[1, 2, 3]", Meaning.senseNumbers("1–3").toString(), "meanings 1 to 3");
        eq("[1, 3]", Meaning.senseNumbers("1, 3").toString(), "meanings 1 and 3");
        ok(Meaning.senseNumbers("Stadtbus").isEmpty(), "no number: not said");
        Meaning linie = Meaning.parseGerman(read("wkt_de_Linie_raw.txt"), "Linie");
        eq("", linie.image, "Linie: the bus (meaning 2, a bus line) is not its picture");
        eq(null, linie.pictureFor("line"), "line → Linie: no bus");
        Meaning karte = Meaning.parseGerman(read("wkt_de_Karte_raw.txt"), "Karte");
        eq(null, karte.pictureFor("map"), "map → Karte: not the playing cards of the meaning of many things");
        ok(karte.englishBySense.get(1).contains("card"), "Karte: meaning 1 is card");
        Meaning apfelRaw = Meaning.parseGerman(read("wkt_de_Apfel_raw.txt"), "Apfel");
        ok(apfelRaw.image.contains("apple"), "Apfel: its picture stays (" + apfelRaw.image + ")");
        ok(apfelRaw.pictureFor("apple") != null, "apple → Apfel: the apple");
        ok(Meaning.namedAfter("Dreiecke%20Arten.svg", "Dreieck") && Meaning.namedAfter("KreisMittelpunktRadius.svg", "Kreis")
                && !Meaning.namedAfter("Watermelon.jpg", "Water"), "named after the word");
        java.util.Set<Integer> none0 = new java.util.HashSet<>();
        java.util.List<String> noEn = new java.util.ArrayList<>();
        ok(Meaning.names(new Meaning.Picture("Bockwurst.jpg", "Bockwürste", none0), "Würstchen", noEn), "Würstchen: Bockwürste names it");
        ok(Meaning.names(new Meaning.Picture("Coffee Stacked Bags.jpg", "gestapelte Säcke mit Kaffeebohnen", none0), "Sack", noEn), "Sack: Säcke");
        ok(Meaning.names(new Meaning.Picture("x.jpg", "Plastikboxen", none0), "Box", noEn), "Box: Plastikboxen");
        ok(Meaning.names(new Meaning.Picture("Origin_of_Species_title_page.jpg", "", none0), "Titel", java.util.Arrays.asList("title")), "Titel: its English in the file name");
        ok(!Meaning.names(new Meaning.Picture("Meisje met de parel.jpg", "", none0), "Seite", java.util.Arrays.asList("side", "page")), "Seite: a painting's title does not name it");
        ok(!Meaning.names(new Meaning.Picture("Ericsson Taxen (2).jpg", "", none0), "Gerät", java.util.Arrays.asList("device", "apparatus")), "Gerät: a telephone's model");
        // a word that names a drawing keeps any (Molecule → PTCDA_AFM.jpg, Symbol → a stop sign, Karte → a map)
        ok(Meaning.wantsDrawing("PTCDA_structure.svg", "Molecule") && Meaning.wantsDrawing("Europe_map.png", "Karte")
                && Meaning.wantsDrawing("Stop_sign.svg", "Symbol") && !Meaning.wantsDrawing("H2O_2D_labelled.svg", "Water"), "words that name a drawing");
        eq("https://commons.wikimedia.org/wiki/Special:FilePath/Color_icon_red.svg?width=330", Meaning.fileUrl("Color icon red.svg", 330), "file url");
        ok(Meaning.wiktionaryUrl("de", "schön").endsWith("page=sch%C3%B6n"), "page name encoded");
        eq("Ein Tisch (Möbel) – groß", Meaning.plain("Ein [[Tisch]] {{K|Möbel}} – ''groß''<ref>x</ref>"), "plain text");
    }

    /** A German Wiktionary page (API answer) for a verb, with or without a picture. */
    static String germanVerbPage(String verb, String meaning, String picture) {
        String t = "== " + verb + " ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Verb|Deutsch}} ===\n\n{{Deutsch Verb Übersicht\n|Präsens_ich=x\n"
                + (picture == null ? "" : "|Bild=" + picture + "|mini|1|ein Beispiel\n") + "}}\n\n{{Bedeutungen}}\n:[1] " + meaning + "\n";
        return "{\"parse\":{\"title\":" + Json.quote(verb) + ",\"wikitext\":" + Json.quote(t) + "}}";
    }

    static void pictures() throws IOException {
        java.util.Map<String, String> pages = new java.util.HashMap<>();
        pages.put(Meaning.wiktionaryUrl("de", "einschlafen"), germanVerbPage("einschlafen", "in den Schlaf fallen", null));
        pages.put(Meaning.wiktionaryUrl("de", "schlafen"), germanVerbPage("schlafen", "ruhen", "Anker Schlafender Knabe im Heu.jpg"));
        pages.put(Meaning.wiktionaryUrl("de", "öffnen"), germanVerbPage("öffnen", "aufmachen", null));
        pages.put(Meaning.wikipediaUrl("de", "Öffnen"), "");
        pages.put(Meaning.wikipediaUrl("en", "Opening"), "{\"type\":\"standard\",\"thumbnail\":{\"source\":\"https://upload.example/door.jpg\"}}");
        pages.put(Meaning.wikipediaUrl("en", "Work"), "{\"type\":\"disambiguation\"}");
        List<String> asked = new ArrayList<>();
        MeaningSource.Fetch net = url -> {
            asked.add(url);
            String p = pages.get(url);
            return p == null ? "" : p;
        };
        // a German prefix verb without its own picture: the picture of the base verb
        Lookup ein = new Lookup("einschlafen", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "fall asleep", Collections.emptyList()),
                new Lookup.Result(Lang.FA, "خوابیدن", Collections.emptyList())), "Google", 0);
        Meaning m = MeaningSource.load(ein, net, w -> w, null);
        eq("Anker Schlafender Knabe im Heu.jpg", m.image, "einschlafen → picture of schlafen");
        ok(m.imageCaption.startsWith("schlafen"), "the caption says it is the base verb: " + m.imageCaption);
        // an English verb: never the German translation's page (tragen's picture is of carrying, not wearing)
        Lookup fall = new Lookup("fall asleep", Lang.EN, Arrays.asList(new Lookup.Result(Lang.DE, "einschlafen", Collections.emptyList()),
                new Lookup.Result(Lang.FA, "خوابیدن", Collections.emptyList())), "Google", 0);
        m = MeaningSource.load(fall, net, w -> w, null);
        eq("", m.image, "fall asleep: no German page's picture");
        // a verb with no Wiktionary picture: none (a Wikipedia article on "Opening" or "Wear" is about
        // something else — worn gears for wear)
        Lookup open = new Lookup("öffnen", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "open", Collections.emptyList())), "Google", 0);
        m = MeaningSource.load(open, net, w -> w, null);
        eq("", m.image, "öffnen: no Wikipedia picture for a verb");
        // a disambiguation page gives no picture
        Lookup work = new Lookup("work", Lang.EN, Arrays.asList(new Lookup.Result(Lang.DE, "Arbeit", Collections.emptyList())), "Google", 0);
        Meaning wm = new Meaning(Lang.EN, "work");
        wm.senses.add(new Meaning.Sense("Verb", "to do a job", ""));
        MeaningSource.picture(wm, work, net, w -> w);
        eq("", wm.image, "disambiguation page: no picture");
        pictograms(pages, net);
    }

    /** A drawing (ARASAAC search answer) for each kind, like the real ones. */
    static String pic(int id, String kws, String cats, boolean sex) {
        StringBuilder k = new StringBuilder();
        for (String w : kws.split(",")) {
            String[] x = w.split(":");
            if (k.length() > 0) k.append(',');
            k.append("{\"keyword\":\"").append(x[0]).append("\",\"type\":").append(x[1]).append('}');
        }
        StringBuilder c = new StringBuilder();
        for (String w : cats.split(",")) c.append(c.length() > 0 ? "," : "").append('"').append(w).append('"');
        return "{\"_id\":" + id + ",\"sex\":" + sex + ",\"violence\":false,\"keywords\":[" + k + "],\"categories\":[" + c + "],\"tags\":[]}";
    }

    static void pictograms(java.util.Map<String, String> pages, MeaningSource.Fetch net) throws IOException {
        String putOn = "[" + pic(14534, "put on shoes:3,put shoes on:3,put on:3", "verb,footwear", false) + ","
                + pic(39109, "New Year's Eve:1", "new year", false) + "]";
        String wear = "[" + pic(16849, "spray with perfume:3,wear perfume:3", "verb,hygiene product", false) + ","
                + pic(6627, "dress:3,get dressed:3,wear:3", "usual verbs,routine", false) + "]";
        String takeOff = "[" + pic(7018, "take off:3", "verb,aerial transport", false) + ","
                + pic(15499, "take off the bra:3,take off:3", "verb,clothes,underwear", false) + ","
                + pic(11751, "remove:3,take off:3", "verb", false) + "]";
        // the drawing of the very word, of its kind
        eq(6627, Pictograms.best(wear, "wear", Pictograms.VERB, ""), "wear → a person dressing, not wearing perfume");
        eq(14534, Pictograms.best(putOn, "put on", Pictograms.VERB, ""), "put on: a drawing that has the words put on");
        eq(-1, Pictograms.best(putOn, "put on", Pictograms.NOUN, ""), "not of another kind");
        eq(-1, Pictograms.best(putOn, "give up", Pictograms.VERB, ""), "nothing when no drawing has the word");
        eq(11751, Pictograms.best(takeOff, "take off", Pictograms.VERB, "clothes", "remove (clothes)"), "take off as remove: not the plane, not underwear");
        // the same word written another way still finds its drawing (fleißig: hard-working, سخت کوش)
        String hard = "[{\"_id\":7001,\"keywords\":[{\"keyword\":\"hard-working\",\"type\":4}]},"
                + "{\"_id\":7002,\"keywords\":[{\"keyword\":\"\u0633\u062e\u062a \u0643\u0648\u0634\",\"type\":4}]}]";
        eq(true, Pictograms.ids(hard, "hardworking", Pictograms.ADJECTIVE).contains(7001), "hardworking = hard-working");
        eq(true, Pictograms.ids(hard, "\u0633\u062e\u062a\u200c\u06a9\u0648\u0634", Pictograms.ADJECTIVE).contains(7002),
                "Persian with half space = with space and Arabic kaf");
        eq(7001, Pictograms.best(hard, "hard working", Pictograms.ADJECTIVE, ""), "best: spaced form too");
        eq(false, Pictograms.same("hardworking", "working"), "not a part of the word");
        eq(7018, Pictograms.best(takeOff, "take off", Pictograms.VERB, ""), "take off with no meaning chosen: its first drawing");
        eq(-1, Pictograms.best("[" + pic(1, "kiss:3", "verb", true) + "]", "kiss", Pictograms.VERB, ""), "no adult drawings");
        eq(-1, Pictograms.best("", "x", Pictograms.VERB, ""), "no answer");
        eq(Arrays.asList("remove clothes", "remove", "take off"), Pictograms.terms("remove (clothes)", "take off"), "terms of a chosen meaning");
        eq("clothes", Pictograms.hint("remove (clothes)"), "what the meaning is about");
        eq(Arrays.asList("wear"), Pictograms.terms("", "to wear"), "to wear → wear");
        eq(Arrays.asList("wearing", "wear", "weare"), Pictograms.terms("", "wearing"), "wearing → wear");
        eq(Arrays.asList("running", "runn", "runne", "run"), Pictograms.terms("", "running"), "running → run");
        // beautiful: the service says adjective, the dictionary starts with the noun (a beautiful person)
        Lookup bl = new Lookup("beautiful", Lang.EN, Arrays.asList(new Lookup.Result(Lang.FA, "زیبا",
                Collections.singletonList(new Lookup.Sense("adjective", Arrays.asList("زیبا", "قشنگ"))))), "Google", 0);
        Meaning bm = new Meaning(Lang.EN, "beautiful");
        bm.senses.add(new Meaning.Sense("Noun", "Someone who is beautiful.", ""));
        bm.senses.add(new Meaning.Sense("Adjective", "Pleasing to the eye.", ""));
        MeaningSource.mainKindFirst(bm, bl);
        eq("Adjective", bm.senses.get(0).pos, "the main kind first");
        Meaning wm2 = new Meaning(Lang.EN, "wear");
        wm2.senses.add(new Meaning.Sense("Noun", "clothing", ""));
        wm2.senses.add(new Meaning.Sense("Verb", "to carry or have on the body", ""));
        MeaningSource.mainKindFirst(wm2, new Lookup("put on", Lang.EN, Collections.emptyList(), "Google", 0));
        eq("Verb", wm2.senses.get(0).pos, "put on as wear: the verb first, not clothing");
        // put on, chosen as wear: the drawing of wear that is also German anziehen
        String anziehen = "[" + pic(6627, "bekleiden:3,anziehen:3", "usual verbs,routine", false) + ","
                + pic(23771, "anziehen:3,magnetisch anziehen:3", "verb,physics", false) + "]";
        pages.put(Pictograms.searchUrl("wear"), wear);
        pages.put(Pictograms.searchUrl("put on"), putOn);
        pages.put(Pictograms.searchUrl(Lang.DE, "anziehen"), anziehen);
        pages.put(Pictograms.searchUrl(Lang.FA, "پوشیدن"), "[" + pic(26024, "پوشاندن:3,پنهان کردن:3,پوشیدن:3", "verb", false) + ","
                + pic(6627, "لباس پوشیدن:3,پوشیدن:3", "usual verbs", false) + "]");
        Lookup put = new Lookup("put on", Lang.EN, Arrays.asList(new Lookup.Result(Lang.DE, "anziehen", Collections.emptyList()),
                new Lookup.Result(Lang.FA, "پوشیدن", Collections.emptyList())), "Google", 0, null, null, "wear");
        Meaning m = MeaningSource.load(put, net, w -> w, null);
        eq(Pictograms.imageUrl(6627), m.image, "put on as wear → a person dressing");
        eq(Pictograms.SOURCE, m.imageSource, "said where the drawing is from");
        eq("", m.imageCaption, "no caption in another language");
        // پوشیدن: the drawing of its English translation
        Lookup pu = new Lookup("پوشیدن", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "to wear",
                Collections.singletonList(new Lookup.Sense("verb", Arrays.asList("wear", "put on")))),
                new Lookup.Result(Lang.DE, "tragen", Collections.emptyList())), "Google", 0);
        m = new Meaning(Lang.FA, "پوشیدن");
        MeaningSource.picture(m, pu, net, w -> w);
        eq(Pictograms.imageUrl(6627), m.image, "پوشیدن → a person dressing");
        eq("https://static.arasaac.org/pictograms/6627/6627_500.png", Meaning.fileUrl(m.image, 400), "used as it is");
        // the word in another sense is not taken: German anziehen as a magnet (physics) is not wear
        Lookup mag = new Lookup("anziehen", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "attract", Collections.emptyList())), "Google", 0);
        pages.put(Pictograms.searchUrl("attract"), "[" + pic(23771, "attract:3", "verb,physics", false) + "]");
        m = new Meaning(Lang.DE, "anziehen");
        MeaningSource.picture(m, mag, net, w -> w);
        eq(Pictograms.imageUrl(23771), m.image, "anziehen as attract → the magnet");
        // put on alone ("put on" in German auflegen): the sun-lotion drawing is not German auflegen → none
        Lookup lot = new Lookup("put on", Lang.EN, Arrays.asList(new Lookup.Result(Lang.DE, "auflegen", Collections.emptyList())), "Google", 0);
        pages.put(Pictograms.searchUrl(Lang.DE, "auflegen"), "[" + pic(5, "auflegen:3", "verb,music", false) + "]");
        m = new Meaning(Lang.EN, "put on");
        MeaningSource.picture(m, lot, net, w -> w);
        eq("", m.image, "no drawing that is both");
        // a verb never keeps a Wikipedia photo
        m = new Meaning(Lang.FA, "پوشیدن");
        m.image = "Gears.jpg";
        m.imageSource = "Wikipedia";
        MeaningSource.picture(m, new Lookup("پوشیدن", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "wearing", Collections.emptyList())), "Google", 0), net, w -> w);
        eq(Pictograms.imageUrl(6627), m.image, "the drawing instead of the gears");
        ok(MeaningSource.action(new Lookup("پوشیدن", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "wearing", Collections.emptyList())), "Google", 0), "پوشیدن"),
                "پوشیدن is not looked up on Wikipedia");
        ok(MeaningSource.action(new Lookup("anziehen", Lang.DE, Collections.emptyList(), "Google", 0), "anziehen"), "anziehen neither");
        ok(!MeaningSource.action(new Lookup("Berlin", Lang.DE, Collections.emptyList(), "Google", 0), "Berlin"), "Berlin is");
        // پوشیدن → "wearing": a verb, its drawing is of wear
        Lookup pw = new Lookup("پوشیدن", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "wearing", Collections.emptyList())), "Google", 0);
        ok(MeaningSource.persianVerb(pw), "پوشیدن is a verb");
        ok(!MeaningSource.persianVerb(new Lookup("بدن", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "body", Collections.emptyList())), "Google", 0)), "بدن is not");
        pages.put(Pictograms.searchUrl("wearing"), "[]");
        Meaning pm = new Meaning(Lang.FA, "پوشیدن");
        pm.senses.add(new Meaning.Sense("Noun", "به تن کردن لباس", ""));
        MeaningSource.picture(pm, pw, net, w -> w);
        eq(Pictograms.imageUrl(6627), pm.image, "wearing → the drawing of wear");
    }

    static void sources() throws IOException {
        java.util.Map<String, String> pages = new java.util.HashMap<>();
        pages.put(Meaning.dictionaryUrl("house"), read("dictapi_house.json"));
        pages.put(Meaning.wiktionaryUrl("en", "house"), read("enwkt_house.json"));
        pages.put(Meaning.wiktionaryUrl("de", "Haus"), read("dewkt_Haus.json"));
        pages.put(Meaning.wiktionaryUrl("de", "Tisch"), read("dewkt_Tisch.json"));
        pages.put(Meaning.wiktionaryUrl("fa", "خانه"), read("fawkt_خانه.json"));
        pages.put(Meaning.wikipediaUrl("en", "Dog"), read("wp_en_Dog.json"));
        pages.put(Meaning.dictionaryUrl("dog"), read("dictapi_dog.json"));
        List<String> asked = new ArrayList<>();
        MeaningSource.Fetch net = url -> {
            asked.add(url);
            String p = pages.get(url);
            return p == null ? "" : p;
        };
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        java.util.function.UnaryOperator<String> cas = w -> de.known(w) ? de.canonical(w) : w;
        // English word: English meanings, family, and the German picture of "Haus"
        Lookup house = new Lookup("house", Lang.EN, Arrays.asList(new Lookup.Result(Lang.DE, "das Haus", Collections.emptyList()),
                new Lookup.Result(Lang.FA, "خانه", Collections.emptyList())), "Google", 0);
        Meaning m = MeaningSource.load(house, net, cas, en);
        eq(Lang.EN, m.lang, "meaning in the word's language");
        ok(m.senses.get(0).text.toLowerCase(java.util.Locale.ROOT).contains("structure") || m.senses.get(0).text.toLowerCase(java.util.Locale.ROOT).contains("building"), "house meaning: " + m.senses.get(0).text);
        eq("Leamouth riverside building 1.jpg", m.image, "picture from the German word (article removed)");
        ok(!m.family.isEmpty() && m.family.size() <= 10, "English family: " + m.family);
        for (String f : m.family) ok(en.known(f), "family words are real words: " + f);
        // German word typed in lower case
        Lookup tisch = new Lookup("tisch", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "table", Collections.emptyList())), "Google", 0);
        m = MeaningSource.load(tisch, net, cas, en);
        eq("Table.png", m.image, "German picture");
        ok(m.senses.get(0).text.contains("Möbelstück"), "German meaning for lower-case typing");
        // Persian word: Persian meanings, German picture
        Lookup khane = new Lookup("خانه", Lang.FA, Arrays.asList(new Lookup.Result(Lang.DE, "Haus", Collections.emptyList()),
                new Lookup.Result(Lang.EN, "house", Collections.emptyList())), "Google", 0);
        m = MeaningSource.load(khane, net, cas, en);
        ok(m.senses.get(0).text.startsWith("بنایی"), "Persian meaning");
        eq("Leamouth riverside building 1.jpg", m.image, "picture for a Persian word");
        // no German picture: a noun gets the Wikipedia picture
        Lookup dog = new Lookup("dog", Lang.EN, Arrays.asList(new Lookup.Result(Lang.DE, "Köter", Collections.emptyList())), "Google", 0);
        m = MeaningSource.load(dog, net, cas, en);
        ok(m.image.startsWith("https://") && "Wikipedia".equals(m.imageSource), "Wikipedia picture: " + m.image);
        textFirst(dog, m, net, asked, cas, en);
        // a sentence: nothing asked
        asked.clear();
        Lookup sentence = new Lookup("how are you doing today my friend", Lang.EN, Collections.emptyList(), "Google", 0);
        ok(MeaningSource.load(sentence, net, cas, en).isEmpty() && asked.isEmpty(), "no meaning for a sentence");
        eq("Haus", MeaningSource.germanWord(house), "German word without article");
    }

    /**
     * The screen shows the meaning's text first (no picture source asked), then the picture, found apart as
     * load() finds it; the picture searches stop after their time.
     */
    static void textFirst(Lookup dog, Meaning loaded, MeaningSource.Fetch net, List<String> asked,
                          java.util.function.UnaryOperator<String> cas, Words en) throws IOException {
        asked.clear();
        Meaning text = MeaningSource.loadText(dog, net, cas, en);
        ok(!text.isEmpty() && text.image.isEmpty() && !text.incomplete, "text only: the meaning, no picture yet");
        ok(!asked.isEmpty(), "text only: the dictionary is asked");
        for (String u : asked)
            ok(!u.contains("wikipedia.org") && !u.contains("arasaac") && !u.contains("pixabay") && !u.contains("unsplash"),
                    "text only: no picture source asked: " + u);
        asked.clear();
        Meaning pic = MeaningSource.loadPicture(text, dog, net, cas, MeaningSource.PICTURE_TIME);
        ok(asked.stream().anyMatch(u -> u.contains("wikipedia.org")), "picture apart: Wikipedia asked: " + asked);
        eq(loaded.image, pic.image, "picture apart: the same picture as load()");
        eq(loaded.imageSource, pic.imageSource, "picture apart: the same source");
        ok(!pic.incomplete && pic.senses.isEmpty(), "picture apart: only the picture, complete");
        ok(text.image.isEmpty(), "the text is not changed by the picture search");
        MeaningSource.withPicture(text, pic);
        eq(loaded.image, text.image, "text with its picture = load()");
        eq(loaded.senses.size(), text.senses.size(), "text with its picture: the same meanings");

        // a slow network: every request takes 300 ms, nothing is found
        List<String> slowAsked = java.util.Collections.synchronizedList(new ArrayList<>());
        MeaningSource.Fetch slow = url -> {
            slowAsked.add(url);
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "";
        };
        Meaning text2 = MeaningSource.loadText(dog, net, cas, en);
        Meaning all = MeaningSource.loadPicture(text2, dog, slow, cas, 60_000);
        int every = slowAsked.size();
        ok(all.image.isEmpty() && !all.incomplete, "slow but in time: no picture, complete");
        ok(every >= 3, "in time: every source asked (" + every + "): " + slowAsked);
        slowAsked.clear();
        long t0 = System.nanoTime();
        Meaning late = MeaningSource.loadPicture(text2, dog, slow, cas, 500);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        ok(late.incomplete, "too slow: the picture is incomplete (tried again later)");
        ok(slowAsked.size() < every, "too slow: no further source asked (" + slowAsked.size() + " of " + every + ")");
        ok(ms < 1500, "too slow: stops after its time (" + ms + " ms)");
    }

    static void levels() throws IOException {
        Levels en = Levels.read(new FileInputStream(A + "levels_en.txt"));
        Levels de = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        ok(en.size() > 10000 && de.size() > 8000, "level lists");
        eq("A1", en.of("house", Lang.EN, null), "house A1");
        eq("B1", en.of("distinguish", Lang.EN, null), "distinguish B1");
        eq("A1", en.of("went", Lang.EN, null), "went → go");
        eq("A1", en.of("houses", Lang.EN, null), "plural");
        eq("A1", de.of("Tisch", Lang.DE, nouns), "Tisch A1");
        eq("B1", de.of("unterscheiden", Lang.DE, nouns), "unterscheiden B1");
        eq("A1", de.of("ging", Lang.DE, nouns), "ging → gehen");
        eq(null, de.of("Qwertz", Lang.DE, nouns), "unknown");
        eq(null, en.of("give up", Lang.EN, null), "no level for phrasal verbs");
        eq("Intermediate", Levels.name("B1"), "level name");
    }

    static void notebook() throws IOException {
        File f = File.createTempFile("notebook", ".json");
        f.delete();
        Notebook n = new Notebook(f);
        long now = 1_000_000_000_000L;
        ok(n.addFolder("Class"), "add folder");
        ok(!n.addFolder("class"), "no duplicate folder");
        n.save(Lang.DE, "Tisch", "table · میز", "Class", now);
        n.save(Lang.EN, "distinguish", "unterscheiden", "", now + 1);
        ok(n.isSaved(Lang.DE, "tisch"), "saved (case ignored)");
        eq(2, n.count(null), "two saved");
        eq(1, n.count("Class"), "one in Class");
        eq("distinguish", n.saved(null).get(0).word, "newest first");
        // reload from the file
        Notebook m = new Notebook(f);
        eq(2, m.count(null), "kept in the file");
        eq(Arrays.asList("Class"), m.folders(), "folders kept");
        // review
        List<Notebook.Card> due = m.due(null, null, now + 10, 20);
        eq(2, due.size(), "new words are due");
        Notebook.Card c = due.get(0);
        String[] p = Notebook.preview(c, now);
        eq("10 min", p[0], "again → 10 min");
        eq("1 day", p[1], "good → 1 day (a new word's first step)");
        eq("16 days", p[2], "easy → FSRS's first stability for easy");
        m.answer(c, Notebook.GOOD, now);
        eq(1, m.due(null, null, now + 10, 20).size(), "answered word not due");
        eq(2, m.due(null, null, now + Notebook.DAY + 1, 20).size(), "due again after a day");
        m.answer(c, Notebook.GOOD, now + Notebook.DAY);
        ok(c.interval >= 4 && c.interval <= 8, "interval grows after a day: " + c.interval);
        double good = c.interval;
        String[] q = Notebook.preview(c, now + Notebook.DAY + Math.round(good * Notebook.DAY));
        ok(days(q[2]) > days(q[1]) && days(q[1]) > good, "easy > good > the last interval: " + java.util.Arrays.toString(q));
        m.answer(c, Notebook.AGAIN, now + 2 * Notebook.DAY);
        eq(0.0, c.interval, "again resets");
        ok(c.stability > 0 && c.stability < 3, "forgotten: low stability " + c.stability);
        eq(1, c.lapses, "lapse counted");
        // recent lookups join the review without being saved
        Lookup l = new Lookup("Haus", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "house", Collections.emptyList())), "Google", now);
        List<Notebook.Card> withRecent = m.due(null, Collections.singletonList(l), now + 10, 20);
        boolean hasHaus = false;
        for (Notebook.Card x : withRecent) hasHaus |= x.word.equals("Haus");
        ok(hasHaus, "recent lookup is reviewed");
        ok(!m.isSaved(Lang.DE, "Haus"), "but not saved");
        // export
        String tsv = m.ankiExport(null);
        ok(tsv.startsWith("#separator:tab"), "Anki header");
        ok(tsv.contains("Tisch\ttable · میز\ttrilingo::de trilingo::folder::Class"), "Anki row: " + tsv);
        ok(!m.ankiExport("Class").contains("distinguish"), "export one folder");
        m.renameFolder("Class", "German class");
        eq("German class", m.get(Lang.DE, "Tisch").folder, "rename moves words");
        m.deleteFolder("German class");
        eq("", m.get(Lang.DE, "Tisch").folder, "delete keeps the words");
        m.due(null, Collections.singletonList(new Lookup("schule", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "school", Collections.emptyList())), "Google", now)), now, 20);
        m.save(Lang.DE, "Schule", "school", "", now);
        eq("Schule", m.get(Lang.DE, "schule").word, "saving keeps the new spelling");
        m.unsave(Lang.EN, "distinguish");
        ok(!m.isSaved(Lang.EN, "distinguish"), "unsaved");
        f.delete();
    }

    static void exercises() throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        Exercises ex = new Exercises(g, nouns, deL, de, new Random(1));
        // what the speaker reads once a question is answered: the gap filled, or the right sentence
        List<String> two = Arrays.asList("bist", "bin");
        eq("du bist", Exercises.spoken(new Exercises.Question("du ___  (sein)", "", two, 0, "", null)), "spoken: gap");
        eq("die Häuser", Exercises.spoken(new Exercises.Question("das Haus → die ___", "", Arrays.asList("x", "Häuser"), 1, "", null)), "spoken: plural");
        eq("gemacht", Exercises.spoken(new Exercises.Question("machen → Partizip II: ___", "", Arrays.asList("gemacht"), 0, "", null)), "spoken: participle");
        eq("Ich bin müde.", Exercises.spoken(new Exercises.Question("Which sentence is correct?", "", Arrays.asList("Ich bin müde."), 0, "", null)), "spoken: sentence");
        eq("Ich gehe heute.", Exercises.spoken(new Exercises.Question(Exercises.Question.ORDER, "", "", Arrays.asList("heute"), 0, "Ich gehe heute.", null)), "spoken: order");

        int few = 0;
        for (Grammar.Lesson l : g.all()) {
            List<Exercises.Question> qs = ex.practice(l, 5);
            if (qs.size() < 5) few++;
            Set<String> prompts = new HashSet<>();
            for (Exercises.Question q : qs) {
                ok(prompts.add(q.prompt + q.hint + q.explain), l.id + ": no repeated question in a set");
                check(q, l.id);
            }
        }
        ok(few <= 2, "almost every lesson has 5 questions (" + few + " with fewer)");
        // "5 more" gives other questions
        Grammar.Lesson art = g.get("de-gender-articles");
        Set<String> first = new HashSet<>();
        for (Exercises.Question q : ex.practice(art, 5)) first.add(q.prompt + "|" + q.hint + "|" + q.sentence);
        int repeated = 0;
        for (Exercises.Question q : ex.practice(art, 5)) if (first.contains(q.prompt + "|" + q.hint + "|" + q.sentence)) repeated++;
        ok(repeated <= 1, "next set is new: " + repeated + " repeated");
        // articles are right
        for (int i = 0; i < 20; i++) {
            for (Exercises.Question q : ex.practice(art, 5)) {
                if (!q.hint.equals("der, die or das?")) continue;
                String noun = q.prompt.substring(4);
                ok(Character.isUpperCase(noun.charAt(0)), "a noun: " + noun);
                ok(!nouns.lookup(noun).pluralOnly, "no article quiz for a plural-only noun: " + noun);
                eq(Nouns.article(nouns.lookup(noun).genders.get(0)), q.options.get(q.answer), "article of " + noun);
            }
        }
        newTypes(g, nouns, deL, de);
        // mixed practice
        ok(ex.practice(Lang.EN, "B1", 5).size() == 5, "mixed English practice");
        ok(ex.practice(Lang.DE, "A1", 5).size() == 5, "mixed German practice");
        // find the mistake
        for (Lang lang : new Lang[]{Lang.DE, Lang.EN}) {
            List<Exercises.Question> ms = ex.mistakes(lang, null, 5);
            eq(5, ms.size(), lang + " mistakes: 5");
            for (Exercises.Question q : ms) {
                check(q, "mistakes");
                boolean found = false;
                for (Grammar.Lesson l : g.of(lang)) for (String[] e : l.examples) found |= e[0].equals(q.options.get(q.answer));
                ok(found, "the correct sentence is a lesson example: " + q.options.get(q.answer));
            }
            Set<String> a = new HashSet<>();
            for (Exercises.Question q : ms) a.add(q.options.get(q.answer));
            int again = 0;
            for (Exercises.Question q : ex.mistakes(lang, null, 5)) if (a.contains(q.options.get(q.answer))) again++;
            ok(again == 0, lang + ": the next 5 are other sentences");
        }
        List<String[]> dm = ex.germanMistakes("Der Hund spielt im Garten.");
        ok(contains(dm, "Die Hund spielt im Garten.") || contains(dm, "Das Hund spielt im Garten."), "wrong article: " + str(dm));
        ok(contains(dm, "Der Hund im Garten spielt."), "verb not second: " + str(dm));
        for (String[] m : ex.germanMistakes("Er hat einen kleinen Hund.")) ok(!m[0].startsWith("Er habe"), "er habe is right (Konjunktiv I): " + m[0]);
        for (String[] m : ex.germanMistakes("Er geht nach Hause.")) ok(!m[0].startsWith("Er gehe "), "er gehe too: " + m[0]);
        for (String s : new String[]{"Turn left at the traffic lights.", "It's a bit cheaper.", "The thought was nice."})
            for (String[] m : ex.englishMistakes(s)) ok(!m[0].matches(".*(leaved|bited|thinked).*"), "a noun or adverb is no past form: " + m[0]);
        ok(contains(ex.englishMistakes("She left the house early."), "She leaved the house early."), "after its subject it is the verb");
        ok(ex.tableQuestions(g.get("en-word-order")).isEmpty(), "a table of sentence patterns asks nothing");
        for (int i = 0; i < 400; i++) {
            Exercises.Question q = ex.auxQuestion("de-perfekt");
            if (q != null) ok(!q.explain.matches(".*(gezogen|gebrochen|gefolgt|getreten|getanzt).*"), "haben or sein, both are right: " + q.explain);
        }
        // the whole separable verb, and whose it is
        for (Grammar.Lesson l : g.of(Lang.DE)) for (Exercises.Question q : ex.typeQuestions(l)) {
            if (q.prompt.contains(" fern.")) ok(!q.prompt.endsWith("(sehen)"), "fernsehen, not sehen: " + q.prompt);
            if (q.options.get(0).matches("(?i)ihre|eure|deine|dich|euch|Ihnen")) ok(q.prompt.endsWith(")"), "whose or whom: " + q.prompt);
            ok(!q.options.get(0).matches("sie|Sie|er|es"), "sie or Sie cannot be known: " + q.prompt);
        }
        dm = ex.germanMistakes("Ich bin müde.");
        ok(contains(dm, "Ich bist müde.") || contains(dm, "Ich ist müde."), "wrong person: " + str(dm));
        dm = ex.germanMistakes("Sie kommt nicht, obwohl sie Zeit hat.");
        ok(contains(dm, "Sie kommt nicht, obwohl sie hat Zeit."), "subordinate clause: " + str(dm));
        List<String[]> em = ex.englishMistakes("She speaks three languages.");
        ok(contains(em, "She speak three languages."), "third person -s: " + str(em));
        em = ex.englishMistakes("I took the bus this morning.");
        ok(contains(em, "I taked the bus this morning."), "irregular past: " + str(em));
        ok(ex.englishMistakes("I woke up early.").isEmpty() || !contains(ex.englishMistakes("I woke up early."), "I waked up early."), "waked is not a mistake");
        // put the words in order
        List<Exercises.Question> order = ex.order(g.get("de-word-order-v2"), 3);
        ok(!order.isEmpty(), "word order questions");
        for (Exercises.Question q : order) {
            eq(Exercises.Question.ORDER, q.type, "type");
            // the tiles: no full stop; a capital that tells the first word only where another part could stand first
            ok(q.options.stream().noneMatch(w -> w.matches(".*[.!?]")), "no tile shows the end: " + q.options);
            String joined = String.join(" ", q.options), start = Exercises.orderWords(q.explain).get(0);
            boolean either = q.explain.matches(".*(?i)\\b(heute|morgen|nach|in|am|um|jetzt|jeden|dann|weil|wenn|dass|oft|mit|zu|im|zum|zur|seit|immer|leider|hier|bitte|auf)\\b.*");
            ok(either || start.matches("[^A-ZÄÖÜ].*") || !q.options.contains(start) || GermanVerbs.lemma(start) == null, "nor the first word: " + q.options + " / " + start);
            ok(!Exercises.ordered(q, joined) && Exercises.ordered(q, q.explain) && Exercises.ordered(q, q.explain.replaceAll("[.!?]$", "").toLowerCase()), "checked without them");
            List<String> sorted = new ArrayList<>(), want = new ArrayList<>();
            for (String w : q.options) sorted.add(w.toLowerCase());
            for (String w : Exercises.orderWords(q.explain)) want.add(w.toLowerCase().replaceAll("[.!?]$", ""));
            Collections.sort(sorted);
            Collections.sort(want);
            eq(want, sorted, "same words as the sentence");
            ok(!String.join(" ", q.options).equals(q.explain), "shuffled");
        }
        // LanguageTool answers
        List<Exercises.Issue> lt = Exercises.parseCheck(read("lt_de.json"));
        eq(1, lt.size(), "one German problem");
        eq("HILFSVERB_HABEN_SEIN", lt.get(0).rule, "rule");
        eq(Arrays.asList("bin"), lt.get(0).replacements, "suggestion");
        eq(4, lt.get(0).offset, "offset");
        eq("de-perfekt", Exercises.lessonFor(lt.get(0), Lang.DE), "lesson for the rule");
        List<Exercises.Issue> lte = Exercises.parseCheck(read("lt_en.json"));
        ok(lte.size() >= 2, "English problems");
        eq("en-present-simple", Exercises.lessonFor(lte.get(0), Lang.EN), "agreement → present simple");
        eq(0, Exercises.parseCheck(read("lt_fa.json")).size(), "Persian: nothing found");
        eq(null, Exercises.parseCheck("<html>"), "broken answer");
        ok(Exercises.checkBody("Ich bin", Lang.DE).contains("language=de-DE"), "request body");
    }

    /** 1.31: type the form, der/die/das, transform, listen and choose; mixed per seed; typed answers. */
    static void newTypes(Grammar g, Nouns nouns, Levels deL, Words de) {
        Exercises ex = new Exercises(g, nouns, deL, de, new Random(7));
        int[] count = new int[6];
        int withHint = 0;
        for (Grammar.Lesson l : g.all()) {
            // type the form: the blank is exactly a marked part of the example
            for (Exercises.Question q : ex.typeQuestions(l)) {
                count[q.type]++;
                check(q, l.id + " type");
                eq(Exercises.Question.TYPE, q.type, l.id + ": type");
                String p = q.prompt, ans = q.right();
                ok(p.indexOf("___") >= 0 && p.indexOf("___") == p.lastIndexOf("___"), l.id + ": one gap: " + p);
                if (!q.target.isEmpty()) {
                    withHint++;
                    ok(p.endsWith("  (" + q.target + ")"), l.id + ": hint in brackets: " + p);
                    p = p.substring(0, p.length() - q.target.length() - 4);
                    ok(!Exercises.accepts(q, q.target), l.id + ": the hint is not the answer: " + q.prompt);
                }
                int at = p.indexOf("___");
                String sentence = p.substring(0, at) + ans + p.substring(at + 3);
                eq(q.explain, sentence, l.id + ": the gap filled is the example");
                int ei = -1;
                for (int i = 0; i < l.examples.size(); i++) if (l.examples.get(i)[0].equals(sentence)) ei = i;
                ok(ei >= 0, l.id + ": an example: " + sentence);
                boolean marked = false;
                if (ei >= 0) for (int[] m : Grammar.marks(l.marked.get(ei))) marked |= m[0] == at && m[1] == at + ans.length();
                ok(marked, l.id + ": the blank is exactly a marked part: " + q.prompt + " / " + ans);
                eq(l.examples.get(Math.max(0, ei))[1], q.hint, l.id + ": the Persian translation is the hint");
                // typed answers: any case, spaces, ae/oe/ue/ss for umlauts, a final full stop
                ok(Exercises.accepts(q, "  " + ans.toUpperCase(java.util.Locale.ROOT) + " "), l.id + ": any case: " + ans);
                ok(Exercises.accepts(q, ans.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")), l.id + ": umlauts as ae/oe/ue/ss: " + ans);
                ok(Exercises.accepts(q, ans + "."), l.id + ": with a full stop: " + ans);
                ok(!Exercises.accepts(q, ans + "x") && !Exercises.accepts(q, "") && !Exercises.accepts(q, " "), l.id + ": wrong answers: " + ans);
                eq(sentence, Exercises.spoken(q), l.id + ": the speaker reads the whole sentence");
            }
            // der, die or das: the article is the noun's own
            for (Exercises.Question q : ex.articleQuestions(l)) {
                count[q.type]++;
                check(q, l.id + " article");
                int at = q.prompt.indexOf("___");
                String filled = q.prompt.substring(0, at) + q.right() + q.prompt.substring(at + 3);
                boolean found = false;
                for (String[] e : l.examples) found |= e[0].equalsIgnoreCase(filled) && e[0].regionMatches(true, at, q.right(), 0, 3);
                ok(found, l.id + ": the article of the example: " + filled);
                String noun = q.prompt.substring(at + 4).split("[ .,!?]")[0];
                Nouns.Info n = nouns.lookup(noun);
                ok(n != null && (noun.equals(n.noun) ? Nouns.article(n.genders.get(0)).equals(q.right()) : q.right().equals("die")), l.id + ": gender of " + noun);
            }
            // transform: both sentences from one row of the table
            for (Exercises.Question q : ex.transformQuestions(l)) {
                count[q.type]++;
                check(q, l.id + " transform");
                boolean row = false;
                for (String[] r : l.table) row |= Arrays.asList(r).contains(q.sentence) && Arrays.asList(r).contains(q.right());
                ok(row, l.id + ": a pair of the table: " + q.sentence + " → " + q.right());
                ok(q.prompt.startsWith("Put into " + q.target + ": ") && q.prompt.endsWith(q.sentence), l.id + ": transform prompt: " + q.prompt);
                ok(Exercises.accepts(q, q.right().toLowerCase(java.util.Locale.ROOT).replaceAll("[.,!?]", "")), l.id + ": without punctuation: " + q.right());
                ok(!Exercises.accepts(q, q.sentence), l.id + ": the sentence itself is wrong: " + q.sentence);
                eq(q.right(), Exercises.spoken(q), l.id + ": the speaker reads the new sentence");
            }
            // listen and choose: the spoken sentence is an example
            for (Exercises.Question q : ex.listenQuestions(l)) {
                count[q.type]++;
                check(q, l.id + " listen");
                ok(q.audio(), l.id + ": audio");
                boolean found = false;
                for (String[] e : l.examples) found |= e[0].equals(q.sentence) && e[1].equals(q.explain);
                ok(found, l.id + ": an example and its translation: " + q.sentence);
                ok(!q.prompt.contains(q.sentence), l.id + ": the sentence is not written in the question");
            }
        }
        ok(count[Exercises.Question.TYPE] > 400, "type the form in most lessons: " + count[Exercises.Question.TYPE]);
        ok(withHint > 150, "infinitive / noun hints: " + withHint);
        ok(count[Exercises.Question.ARTICLE] >= 10, "der/die/das from the examples: " + count[Exercises.Question.ARTICLE]);
        ok(count[Exercises.Question.TRANSFORM] >= 10, "transform pairs: " + count[Exercises.Question.TRANSFORM]);
        ok(count[Exercises.Question.LISTEN] > 400, "listen and choose: " + count[Exercises.Question.LISTEN]);
        ok(ex.transformQuestions(g.get("de-perfekt")).isEmpty(), "no transform without sentence pairs");
        ok(ex.transformQuestions(g.get("de-two-way-prepositions")).isEmpty(), "Wo? / Wohin? are two sentences, not one transformed");
        for (Exercises.Question q : ex.transformQuestions(g.get("de-separable-verbs")))
            ok(!q.sentence.contains("morgen"), "a pair that drops a word is not a transform: " + q.sentence);
        // hints in brackets
        boolean perfekt = false;
        for (Exercises.Question q : ex.typeQuestions(g.get("de-perfekt"))) perfekt |= q.target.equals("arbeiten") || q.target.equals("haben") || q.target.equals("fahren") || q.target.equals("sein");
        ok(perfekt, "Perfekt: an infinitive in brackets");
        for (Grammar.Lesson l : g.all()) for (Exercises.Question q : ex.typeQuestions(l))
            ok(!Arrays.asList("alway", "vielen", "seinen", "neuen", "serv").contains(q.target), l.id + ": not a verb: " + q.target);

        // typed answers
        Exercises.Question tq = new Exercises.Question(Exercises.Question.TYPE, "Wir ___ ein Haus.  (Häuser)", "", Arrays.asList("kaufen große Häuser"), 0, "", null);
        ok(Exercises.accepts(tq, "Kaufen GROSSE haeuser"), "umlaut and ß typed as ae / ss");
        ok(Exercises.accepts(tq, " kaufen   große Häuser! "), "spaces and a final mark");
        ok(!Exercises.accepts(tq, "kaufen grose hauser"), "a missing letter is wrong");
        eq(Arrays.asList("doesn't work", "does not work"), Exercises.variants("doesn't work", Lang.EN), "short forms written out");
        eq(Arrays.asList("I'm", "I am"), Exercises.variants("I'm", Lang.EN), "I'm");
        eq(Arrays.asList("It's been raining"), Exercises.variants("It's been raining", Lang.EN).subList(0, 1), "it's been");
        ok(!Exercises.variants("It's been raining", Lang.EN).contains("It is been raining"), "it's been is not it is been");
        eq(Arrays.asList("It's been raining", "It has been raining"), Exercises.variants("It's been raining", Lang.EN), "it has been");
        eq(Arrays.asList("I'd like to", "I would like to"), Exercises.variants("I'd like to", Lang.EN), "I would like");
        eq(Arrays.asList("We'd better", "We had better"), Exercises.variants("We'd better", Lang.EN), "we had better");
        eq(Arrays.asList("She's finished", "She is finished", "She has finished"), Exercises.variants("She's finished", Lang.EN), "is or has");
        eq(Arrays.asList("He's tall", "He is tall"), Exercises.variants("He's tall", Lang.EN), "never: he has tall");
        eq(Arrays.asList("I'd have gone", "I would have gone"), Exercises.variants("I'd have gone", Lang.EN), "would have, never had have");
        eq(Arrays.asList("he's married", "he is married"), Exercises.variants("he's married", Lang.EN), "married is no action here");
        eq(Arrays.asList("I'd never seen", "I had never seen"), Exercises.variants("I'd never seen", Lang.EN), "had");
        String[][] tags = {{"isn't it", "is it not"}, {"didn't they", "did they not"}, {"aren't I", "am I not"}, {"won't you", "will you not"}, {"can't he", "can he not"}};
        for (String[] t : tags) eq(Arrays.asList(t), Exercises.variants(t[0], Lang.EN), "a tag written out: the subject comes before not");
        ok(Exercises.variants("would have gone", Lang.EN).contains("would've gone") && Exercises.variants("would've gone", Lang.EN).contains("would have gone"), "would've");
        ok(Exercises.variants("must have", Lang.EN).equals(Arrays.asList("must have")), "have alone is not shortened");
        eq(Arrays.asList("the dog's"), Exercises.variants("the dog's", Lang.EN), "a genitive is no short form");
        eq(Arrays.asList("is not allowed", "isn't allowed"), Exercises.variants("is not allowed", Lang.EN), "the short form of a long one");
        eq(Arrays.asList("I am not tired", "I'm not tired"), Exercises.variants("I am not tired", Lang.EN), "I'm");
        eq(Arrays.asList("Yes, I am"), Exercises.variants("Yes, I am", Lang.EN), "not at the end");
        eq(Arrays.asList("can't", "cannot"), Exercises.variants("can't", Lang.EN), "can't");
        eq(Arrays.asList("Hast"), Exercises.variants("Hast", Lang.DE), "German: the answer only");
        Exercises.Question cq = new Exercises.Question(Exercises.Question.TYPE, "She ___ coffee.", "", Exercises.variants("doesn't drink", Lang.EN), 0, "", null);
        ok(Exercises.accepts(cq, "does not drink") && Exercises.accepts(cq, "doesn’t drink"), "short or long form, either apostrophe");
        Exercises.Question tr = new Exercises.Question(Exercises.Question.TRANSFORM, "Put into Passiv: Man repariert das Auto.", "",
                Arrays.asList("Das Auto wird repariert."), 0, "", null, "Man repariert das Auto.", "Passiv");
        ok(Exercises.accepts(tr, "das auto wird repariert"), "transform: no punctuation, any case");
        ok(!Exercises.accepts(tr, "das auto ist repariert"), "transform: another verb is wrong");
        eq("Der Hund schläft.", Exercises.spoken(new Exercises.Question(Exercises.Question.ARTICLE, "___ Hund schläft.", "",
                Arrays.asList("der", "die", "das"), 0, "", null)), "spoken: a capital at the start");

        // the mix: the same seed gives the same questions (a lesson's cards after a rotation); the first is tapped
        for (Grammar.Lesson l : g.all()) {
            for (int n = 1; n <= 5; n += 2) {
                List<Exercises.Question> a = new Exercises(g, nouns, deL, de, new Random(42)).practice(l, n);
                List<Exercises.Question> b = new Exercises(g, nouns, deL, de, new Random(42)).practice(l, n);
                eq(a.size(), b.size(), l.id + ": same seed, same number");
                for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
                    eq(a.get(i).type + a.get(i).prompt + a.get(i).sentence + a.get(i).options,
                            b.get(i).type + b.get(i).prompt + b.get(i).sentence + b.get(i).options, l.id + ": same seed, same question " + i);
                }
                if (!a.isEmpty()) ok(!a.get(0).typed(), l.id + ": the first question is tapped, not typed (" + n + ")");
            }
        }
        // several kinds in a set of five
        int kinds = 0, sets = 0;
        Exercises mix = new Exercises(g, nouns, deL, de, new Random(3));
        for (Grammar.Lesson l : g.all()) {
            Set<Integer> t = new HashSet<>();
            for (Exercises.Question q : mix.practice(l, 5)) t.add(q.type);
            kinds += t.size();
            sets++;
        }
        ok(kinds >= sets * 2.5, "about three kinds of question in a set of five: " + kinds + " / " + sets);
        // a screen that cannot show typing
        Exercises tapOnly = new Exercises(g, nouns, deL, de, new Random(5)).allow(Exercises.Question.ORDER, Exercises.Question.ARTICLE);
        for (Grammar.Lesson l : g.all()) for (Exercises.Question q : tapOnly.practice(l, 5))
            ok(!q.typed() && !q.audio(), l.id + ": only the allowed kinds");
    }

    /** Learn's one path: word units and grammar lessons interleaved, the plan for today, one level. */
    static void learnPath() throws IOException {
        // the rule: grammar lesson j before word unit floor(j·U/G)
        eq("[G0, U0, U1, U2, G1, U3, U4, U5, G2, U6, U7, U8]", LearnPath.of(9, 3).toString(), "3 lessons in 9 units");
        eq("[G0, U0, G1, U1, G2, U2, G3, U3]", LearnPath.of(4, 4).toString(), "as many lessons as units");
        eq("[G0, G1, U0, G2, G3, U1]", LearnPath.of(2, 4).toString(), "more lessons than units: two in a row");
        eq("[G0, U0, G1, U1, G2, U2, U3, U4, U5, U6, U7, U8]", LearnPath.of(9, 3, 3).toString(), "over the first units (A1: those by theme)");
        eq("[G0, U0, G1, U1]", LearnPath.of(2, 2, 9).toString(), "never over more units than there are");
        eq("[U0, U1]", LearnPath.of(2, 0).toString(), "no grammar: the units alone");
        eq("[G0, G1]", LearnPath.of(0, 2).toString(), "no units: the grammar alone");
        eq("[]", LearnPath.of(0, 0).toString(), "nothing");
        for (int u = 0; u <= 40; u += 7) for (int g = 0; g <= 25; g += 3) {
            List<LearnPath.Item> p = LearnPath.of(u, g);
            eq(u + g, p.size(), "every item once (" + u + "/" + g + ")");
            int lastU = -1, lastG = -1;
            boolean ordered = true;
            for (LearnPath.Item it : p) {
                if (it.unit()) {
                    ordered &= it.index == lastU + 1;
                    lastU = it.index;
                } else {
                    ordered &= it.index == lastG + 1;
                    lastG = it.index;
                }
            }
            ok(ordered, "units and lessons each keep their order (" + u + "/" + g + ")");
            eq(p, LearnPath.of(u, g), "the same path every time");
            if (u > 0 && g > 0) ok(p.get(p.size() - 1).unit(), "the last unit closes the level (" + u + "/" + g + ")");
        }
        List<LearnPath.Item> p = LearnPath.of(9, 3);
        eq(5, LearnPath.position(p, LearnPath.UNIT, 3), "unit 4 is the sixth step");
        eq(4, LearnPath.position(p, LearnPath.GRAMMAR, 1), "lesson 2 is the fifth step");
        eq(5, LearnPath.current(p, 3), "the place of the current unit");
        eq(1, LearnPath.current(LearnPath.of(0, 2), 0), "no units: the end of the path");
        // the next grammar lesson: the first not done at or before the place
        eq(0, LearnPath.nextGrammar(p, 5, i -> false), "nothing done: the level's first lesson");
        eq(4, LearnPath.nextGrammar(p, 5, i -> i == 0), "first done: the second");
        eq(-1, LearnPath.nextGrammar(p, 3, i -> i == 0), "the second lies ahead of the place: none yet");
        eq(-1, LearnPath.nextGrammar(p, 11, i -> true), "all done");
        eq("[0, 5]", Arrays.toString(LearnPath.window(12, 0)), "the start: the first five");
        eq("[3, 10]", Arrays.toString(LearnPath.window(12, 5)), "two before, four after");
        eq("[8, 12]", Arrays.toString(LearnPath.window(12, 10)), "the end");
        // with the real lessons: each level of each language has lessons, in the reference's order
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar g = new Grammar(all);
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) for (String level : Grammar.LEVELS) {
            List<Grammar.Lesson> ls = LearnPath.lessons(g.of(l), level);
            ok(!ls.isEmpty(), l + " " + level + " has grammar lessons");
            for (Grammar.Lesson x : ls) eq(level, x.level, "only lessons of the level");
            List<Grammar.Lesson> ref = new ArrayList<>();
            for (Grammar.Lesson x : g.of(l)) if (x.level.equals(level)) ref.add(x);
            eq(ref, ls, "the reference's order (" + l + " " + level + ")");
        }
        eq("Personal pronouns, sein and haben", LearnPath.lessons(g.of(Lang.DE), "A1").get(0).title(Lang.EN),
                "the German A1 path opens with the first lesson");

        // today: new words, the grammar lesson, reviews, weak spots
        eq("[W, L, R, K]", LearnPath.today(5, 0, true, false, 4, 2, false, 3, false).toString(), "a new day: four steps");
        eq("[W✓, L, R, K]", LearnPath.today(0, 5, true, false, 4, 2, true, 3, false).toString(), "today's words met");
        eq(1, LearnPath.firstOpen(LearnPath.today(0, 5, true, false, 4, 2, true, 3, false)), "Continue: the grammar lesson");
        eq("[W✓, L✓, R✓, K✓]", LearnPath.today(0, 5, false, true, 0, 0, true, 2, true).toString(), "all done");
        eq(-1, LearnPath.firstOpen(LearnPath.today(0, 5, false, true, 0, 0, true, 2, true)), "nothing left");
        eq("[R]", LearnPath.today(0, 0, false, false, 0, 3, false, 0, false).toString(), "only grammar questions due");
        eq("[]", LearnPath.today(0, 0, false, false, 0, 0, false, 0, false).toString(), "nothing at all");
        ok(!LearnPath.anyDone(LearnPath.today(5, 0, true, false, 4, 2, false, 3, false)), "nothing done yet: Start");
        ok(LearnPath.anyDone(LearnPath.today(0, 5, true, false, 4, 2, true, 3, false)), "something done: Continue");

        // one level: the learner's level; once, a plan already started keeps the level it shows
        eq("B1", LearnPath.oneLevel("A1", false, "B1", false), "a new plan takes the learner's level");
        eq("B2", LearnPath.oneLevel("B2", true, "A2", false), "a plan already started keeps its level (once)");
        eq("A2", LearnPath.oneLevel("B2", true, "A2", true), "then the learner's level leads");
        eq("A2", LearnPath.oneLevel("X", true, "A2", false), "a broken track level is not taken");
        eq("B1", LearnPath.oneLevel("B1", true, "Z9", true), "a broken learner's level: the track's");
    }

    static void check(Exercises.Question q, String where) {
        if (q.type == Exercises.Question.ORDER) {
            ok(q.options.size() >= 3, where + ": order words");
            return;
        }
        if (q.typed()) {
            ok(!q.options.isEmpty() && q.answer == 0 && !q.right().trim().isEmpty(), where + ": a typed answer " + q.options);
            ok(Exercises.accepts(q, q.right()), where + ": the right answer is accepted: " + q.right());
            ok(!q.prompt.isEmpty(), where + ": prompt");
            return;
        }
        if (q.type == Exercises.Question.ARTICLE) eq(Arrays.asList("der", "die", "das"), q.options, where + ": der / die / das");
        if (q.type == Exercises.Question.LISTEN) {
            eq(3, q.options.size(), where + ": listen: three sentences");
            eq(q.sentence, q.right(), where + ": listen: the spoken sentence is the answer");
        }
        ok(q.options.size() >= 2 && q.options.size() <= 4, where + ": 2–4 options " + q.options);
        ok(q.answer >= 0 && q.answer < q.options.size(), where + ": answer index");
        Set<String> low = new HashSet<>();
        for (String o : q.options) ok(low.add(o.toLowerCase(java.util.Locale.ROOT)), where + ": options differ " + q.options);
        ok(!q.prompt.isEmpty(), where + ": prompt");
    }

    static boolean contains(List<String[]> l, String s) {
        for (String[] x : l) if (x[0].equals(s)) return true;
        return false;
    }

    static String str(List<String[]> l) {
        StringBuilder b = new StringBuilder();
        for (String[] x : l) b.append(x[0]).append(" / ");
        return b.toString();
    }

    /** "6 days" → 6, "2 months" → 60. */
    static double days(String when) {
        String[] w = when.split(" ");
        double n = Double.parseDouble(w[0]);
        return w[1].startsWith("min") ? n / 1440 : w[1].startsWith("day") ? n : w[1].startsWith("month") ? n * 30 : n * 365;
    }
}
