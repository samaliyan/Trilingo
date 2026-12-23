package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A word tapped in a text (Reader, stories, conversations, class): the word meant at that place, the story's own meaning
 * before the dictionary's, and which words of a text the Reader takes as known.
 */
public class WordInTextTest {
    static int checks, failures;
    static final String A = "app/src/main/assets/";
    static WordInText in;
    static Resolver lists;
    static Levels enLevels, deLevels;
    static Nouns nouns;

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

    public static void main(String[] args) throws IOException {
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        enLevels = Levels.read(new FileInputStream(A + "levels_en.txt"));
        deLevels = Levels.read(new FileInputStream(A + "levels_de.txt"));
        lists = new Resolver(Words.read(Lang.EN, new FileInputStream(A + "words_en.txt")), Words.read(Lang.DE, new FileInputStream(A + "words_de.txt")),
                nouns, Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt")), Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")));
        lists.phrasal = Phrasal.read(new FileInputStream(A + "phrasal_en.txt"));
        in = new WordInText(lists, deLevels);
        separated();
        german();
        compounds();
        names();
        english();
        stories();
        reader();
        System.out.println("WordInTextTest: " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static WordInText.Found tap(Lang l, String sentence, String word) {
        int at = sentence.indexOf(word);
        while (at > 0 && Character.isLetter(sentence.charAt(at - 1)) || at >= 0 && at + word.length() < sentence.length() && Character.isLetter(sentence.charAt(at + word.length())))
            at = sentence.indexOf(word, at + 1);
        if (at < 0) throw new IllegalArgumentException(word + " is not in: " + sentence);
        return in.find(word, l, sentence, at, 0);
    }

    static void de(String title, String word, String sentence) {
        eq(title, tap(Lang.DE, sentence, word).word, word + " in: " + sentence);
    }

    static void en(String title, String word, String sentence) {
        eq(title, tap(Lang.EN, sentence, word).word, word + " in: " + sentence);
    }

    /** Both parts of a verb that stands in two show the whole verb. */
    static void both(String verb, String first, String last, String sentence) {
        de(verb, first, sentence);
        de(verb, last, sentence);
    }

    static void separated() {
        both("ankommen", "kommt", "an", "Der Zug kommt heute um acht Uhr in Hamburg an.");
        both("anrufen", "Rufen", "an", "Rufen Sie mich bitte morgen an!");
        both("ausfallen", "fällt", "aus", "Der Kurs fällt am Montag leider aus.");
        both("aufstehen", "steht", "auf", "Navid steht früh auf, denn er arbeitet um sechs.");
        both("einladen", "lädt", "ein", "Lena lädt ihre Freunde ein.");
        eq("kommt … an", tap(Lang.DE, "Der Zug kommt heute um acht Uhr an.", "kommt").written, "how it stands in the sentence");
        ok(tap(Lang.DE, "Der Zug kommt heute um acht Uhr an.", "an").meaning().contains("arrive"), "with the meaning of the whole verb");
        // a preposition with its noun is no part of the verb, nor is what stands in another clause
        de("aus", "aus", "Er kommt aus Köln.");
        de("kommen", "kommt", "Er kommt aus Köln.");
        de("stehen", "steht", "Das Auto steht auf dem Parkplatz.");
        de("auf", "auf", "Das Auto steht auf dem Parkplatz.");
        de("an", "an", "Das Bild hängt an der Wand.");
        // no verb of the dictionary: its part is named
        WordInText.Found f = tap(Lang.DE, "Sie winkte freundlich ab.", "winkte");
        eq("abwinken", f.word, "winkte … ab");
        ok(f.entry != null || f.part != null && f.part.query.equals("winken"), "contains winken");
    }

    static void german() {
        // H2: words that only look like a form or a part of another one
        de("fehlend", "fehlende", "Sie bringt das fehlende Formular mit.");
        de("Nichte", "Nichte", "Seine Nichte wohnt in Bonn.");
        de("auslachen", "ausgelacht", "Die Kinder haben ihn ausgelacht.");
        de("Angabe", "Angaben", "Bitte prüfen Sie Ihre Angaben.");
        de("bitte", "Bitte", "Bitte warten Sie hier.");
        de("fragen", "Fragen", "Fragen Sie den Arzt.");
        de("Frage", "Fragen", "Ich habe zwei Fragen an Sie.");
        de("haben", "Haben", "Haben Sie heute Zeit?");
        // a verb of the same letters as an adjective
        de("wissen", "weiß", "Ich weiß das nicht.");
        de("weiß", "weiß", "Das Hemd ist weiß.");
        de("schicken", "schicke", "Morgen schicke ich dir die Fotos.");
        ok(tap(Lang.DE, "Sie informierte sich über den Kurs.", "informierte").word.endsWith("informieren"), "informierte sich: the verb, not informiert");
        ok(!tap(Lang.DE, "Ich trinke am liebsten Tee.", "liebsten").word.equals("lieben"), "am liebsten is no verb");
        // the small words
        de("sein", "sein", "Das kann nicht sein.");
        ok(tap(Lang.DE, "Sein Bruder wohnt hier.", "Sein").meaning().startsWith("his"), "his brother");
        ok(tap(Lang.DE, "Wo ist sein neues Auto?", "sein").meaning().startsWith("his"), "his new car");
        de("es gibt", "gibt", "Hier gibt es viele Cafés.");
        de("geben", "gibt", "Sara gibt es mir.");
        // forms with an entry of their own: a past form is saved as its verb, wäre and möchte as they are
        de("trinken", "trank", "Er trank seinen Tee.");
        de("sehen", "gesehen", "Hast du den Film gesehen?");
        de("mögen", "mochte", "Er mochte das Haus nicht.");
        de("möchte", "möchten", "Was möchten Sie trinken?");
        de("wäre", "Wären", "Wären Sie bereit, am Wochenende zu arbeiten?");
        ok(!tap(Lang.DE, "Sie hoffte, dass er kommen würde.", "würde").meaning().contains("dignity"), "würde is no Würde");
        // made of a verb, or known to the word list only
        de("kommend", "kommenden", "Im kommenden Jahr ziehen wir um.");
        de("zucken", "zuckte", "Er zuckte mit den Schultern.");
        de("hoch", "hohen", "Er wohnt in einem hohen Haus.");
    }

    static void compounds() {
        // Gesundheitsamt has the Amt in it, not Samt; the last part is named, never shown as the meaning
        WordInText.Found f = tap(Lang.DE, "Er geht zum Gesundheitsamt.", "Gesundheitsamt");
        eq("Gesundheitsamt", f.word, "the word itself is the title");
        ok(f.entry != null || f.part != null && f.part.query.equals("Amt"), "contains das Amt: " + (f.part == null ? null : f.part.query));
        ok(!f.meaning().contains("velvet"), "no velvet");
        for (String w : new String[]{"Weltkugel", "Busfahrplan", "Kirchturmuhr"}) {
            f = in.find(w, Lang.DE, 0);
            eq(w, f.word, "title of a compound");
            ok(f.entry != null && f.entry.query.equals(w) || f.meaning().isEmpty(), w + " does not have the meaning of its last part: " + f.meaning());
        }
    }

    static void names() {
        ok(tap(Lang.DE, "Frau Klein ruft morgen an.", "Klein").name, "Frau Klein is a name");
        ok(!tap(Lang.DE, "Klein ist das Zimmer nicht.", "Klein").name, "klein at the start of a sentence is none");
        ok(tap(Lang.EN, "Mr Brown called this morning.", "Brown").name, "Mr Brown is a name");
        ok(!tap(Lang.EN, "Brown bread is healthy.", "Brown").name, "brown bread is none");
        ok(tap(Lang.DE, "Dr. Wagner ist im Urlaub.", "Wagner").name, "after Dr.");
        eq(null, tap(Lang.DE, "Frau Klein ruft morgen an.", "Klein").entry, "no meaning of klein for a name");
    }

    static void english() {
        en("lose", "lost", "He lost his phone on the train.");
        en("lost", "lost", "I am completely lost.");
        en("leave", "left", "She left the house at eight.");
        en("feel", "felt", "She felt tired.");
        en("look for", "looking", "I am looking for my keys.");
        en("look for", "for", "I am looking for my keys.");
        en("turn off", "off", "Please turn the light off.");
        en("look", "looked", "He looked up at the board.");
        ok(tap(Lang.EN, "There are two doors.", "There").word.equals("there is") || lists.enDict.exact("there is") == null, "there are");
        // L2: the curly apostrophe
        eq(tap(Lang.EN, "I don't know.", "don't").word, tap(Lang.EN, "I don’t know.", "don’t").word, "don’t as don't");
        ok(!tap(Lang.EN, "I don’t know.", "don’t").meaning().isEmpty(), "with its meaning");
    }

    // ------------------------------------------------------------------ the story's own meaning first (H5)

    static KeyWords.Said said(Lang l, String sentence, String word, String... keys) {
        List<Stories.Keyword> list = new ArrayList<>();
        for (String k : keys) {
            String[] p = k.split("\\|");
            list.add(new Stories.Keyword(p[0], p[1], p[2]));
        }
        WordInText.Found f = tap(l, sentence, word);
        return KeyWords.said(new KeyWords(list), sentence, sentence.indexOf(word), word, f, null, lists, l);
    }

    static void stories() {
        Set<Lang> all = EnumSet.allOf(Lang.class);
        String bund = "der Bund|دسته|bunch";
        KeyWords.Said s = said(Lang.DE, "Sie kauft zwei Bund Petersilie.", "Bund", bund);
        eq("Bund", s.word, "title and saved word");
        eq("bunch\nدسته", s.meaning, "the story's meaning, saved too");
        ok(s.also(Lang.DE, all).contains("federation") && !s.also(Lang.DE, all).contains("bunch"), "the dictionary's others under it: " + s.also);
        ok(!s.also(Lang.DE, EnumSet.of(Lang.FA)).contains("federation"), "only in the languages shown: " + s.also(Lang.DE, EnumSet.of(Lang.FA)));
        s = said(Lang.EN, "The doctor's surgery opens at nine.", "surgery", "surgery|مطب|die Arztpraxis");
        eq("مطب\ndie Arztpraxis", s.meaning, "English: Persian first, as on the cards");
        // of another kind: "turn" of the story is her turn, not "turned"
        s = said(Lang.EN, "She turned the key.", "turned", "the turn|نوبت|die Reihe");
        ok(!s.meaning.contains("نوبت"), "turned is not the noun turn: " + s.meaning);
        // several words: from each of them, where they stand together
        String angst = "Angst haben|ترسیدن|to be afraid";
        eq("Angst haben", said(Lang.DE, "Sie hat keine Angst mehr.", "Angst", angst).word, "hat … Angst");
        eq("Angst", said(Lang.DE, "Die Angst war groß.", "Angst", angst).word, "die Angst alone");
        String plug = "to plug in|به برق زدن|einstecken";
        eq("plug in", said(Lang.EN, "He plugged it in again.", "plugged", plug).word, "plugged it in");
        ok(!said(Lang.EN, "He found it in a drawer and plugged the hole.", "plugged", plug).word.equals("plug in"), "English keeps the order of the words");
        // no key word of the story: the dictionary
        s = said(Lang.DE, "Sie kauft zwei Bund Petersilie.", "kauft", bund);
        eq("kaufen", s.word, "another word of the story");
        eq("", s.also, "and nothing besides");
        eq("", KeyWords.besides("house, building\nخانه، ساختمان", new Lookup("Haus", Lang.DE, Arrays.asList(
                new Lookup.Result(Lang.EN, "house", Collections.singletonList(new Lookup.Sense("noun", Arrays.asList("house", "building")))),
                new Lookup.Result(Lang.FA, "خانه", Collections.singletonList(new Lookup.Sense("noun", Arrays.asList("خانه", "ساختمان"))))), Dict.SERVICE, 0)), "nothing new");
        // every key word of the app's stories is found where the story has it
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            int n = 0, wrong = 0;
            try (FileInputStream f = new FileInputStream(A + (l == Lang.DE ? "stories_de.txt" : "stories_en.txt"))) {
                for (Stories.Story story : Stories.read(f)) {
                    KeyWords keys = new KeyWords(story.keywords);
                    for (Stories.Keyword k : story.keywords) for (Stories.Line line : story.lines) {
                        String key = Stories.glossaryKey(k.word);
                        java.util.regex.Matcher m = Reading.WORD.matcher(line.text);
                        while (m.find()) if (Stories.glossaryKey(m.group()).equals(key)) {
                            WordInText.Found w = in.find(m.group(), l, line.text, m.start(), 0);
                            KeyWords.Said x = KeyWords.said(keys, line.text, m.start(), m.group(), w, null, lists, l);
                            n++;
                            if (!x.meaning.equals(KeyWords.meaning(k, l))) wrong++;
                        }
                    }
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            ok(n > 150 && wrong * 50 <= n, l + ": key words shown with the story's meaning: " + (n - wrong) + " of " + n);
        }
    }

    // ------------------------------------------------------------------ the Reader's known words (M7)

    static Map<String, Reading.Status> judged(Lang l, String text, String my, Map<String, Double> saved, Set<String> known) {
        Levels lv = l == Lang.EN ? enLevels : deLevels;
        ReaderWords rw = new ReaderWords(in, lists, l, w -> lv.of(w, l, nouns));
        List<String> pages = Collections.singletonList(text);
        Map<String, Reading.Status> out = new HashMap<>();
        rw.stats(pages, w -> out.computeIfAbsent(w, x -> rw.judge(x, saved, known::contains, my)));
        return out;
    }

    static void reader() {
        Map<String, Double> none = new HashMap<>();
        Set<String> no = new HashSet<>();
        String text = "Der Pendler kommt jeden Tag um acht an. Herr Klein ist sein Chef. Er sucht mit jedem eine Genehmigung für den Umbau.";
        Map<String, Reading.Status> st = judged(Lang.DE, text, "A2", none, no);
        for (String w : new String[]{"Der", "jeden", "jedem", "um", "für", "den", "sein", "Er"}) eq(Reading.Status.KNOWN, st.get(w), w + " is known from the start");
        eq(Reading.Status.NEW, st.get("Pendler"), "a word of a higher level is new");
        eq(Reading.Status.NEW, st.get("Genehmigung"), "Genehmigung");
        ok(st.containsKey("ankommen") && !st.containsKey("kommt") && !st.containsKey("an"), "a separated verb is one word at both places: " + st.keySet());
        ok(st.containsValue(Reading.Status.NAME) && !st.containsKey("Klein"), "Herr Klein is a name, whatever klein is");
        // saved as it is shown: ankommen, and each of its forms in a text
        none.put("ankommen", 3.0);
        none.put("genehmigung", 40.0);
        st = judged(Lang.DE, text, "A2", none, no);
        eq(Reading.Status.LEARNING, st.get("ankommen"), "being learned");
        eq(Reading.Status.KNOWN, st.get("Genehmigung"), "learned");
        // English: 's, 've and n't, with either apostrophe
        st = judged(Lang.EN, "It’s late and they’ve gone. He didn’t see Sara's allotment, it's huge.", "A2", new HashMap<>(), no);
        for (String w : st.keySet()) if (w.matches("It.s|it's|they.ve|didn.t")) eq(Reading.Status.KNOWN, st.get(w), w + " is known");
        ok(st.size() > 9, "all words judged: " + st.keySet());
        eq(Reading.Status.NEW, st.get("allotment"), "allotment is new");
        Set<String> marked = new HashSet<>(Collections.singletonList("lose"));
        eq(Reading.Status.KNOWN, judged(Lang.EN, "She lost it.", "A1", new HashMap<>(), marked).get("lost"), "lost, when lose is marked as known");
        // a name the text shows itself: often, with a verb of one person, no article
        st = judged(Lang.DE, "Yalda wohnt in Mainz. Heute kocht Yalda Reis. Am Abend ruft Yalda ihre Mutter an, und dann liest Yalda.", "A2", new HashMap<>(), no);
        eq(Reading.Status.NAME, st.get("Yalda"), "Yalda");
        st = judged(Lang.DE, "Wir fahren nach Köln und dann nach Warnemünde. Das kostet 3 Mrd. Euro. Die Abnutzung ist normal.", "A2", new HashMap<>(), no);
        eq(Reading.Status.NAME, st.get("Köln"), "a town the dictionary has");
        eq(Reading.Status.NAME, st.get("Warnemünde"), "and one no list has");
        ok(!st.containsKey("Mrd"), "a short form is no new word");
        eq(Reading.Status.NEW, st.get("Abnutzung"), "but a noun without an entry is");
        // the places are those of the text: colours stand on the word
        String page = "Er lehnt das Angebot ab.";
        ReaderWords rw = new ReaderWords(in, lists, Lang.DE, w -> deLevels.of(w, Lang.DE, nouns));
        List<String> at = new ArrayList<>();
        rw.each(page, (w, a, b) -> at.add(w + ":" + page.substring(a, b)));
        eq("[Er:Er, ablehnen:lehnt, das:das, Angebot:Angebot, ablehnen:ab]", at.toString(), "both parts of ablehnen");
        eq("ablehnen", rw.at(page, page.indexOf("ab.")), "tapped on its last part");
    }
}
