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
        apart();
        prefixes();
        beforeSie();
        german();
        people();
        forms();
        firstWords();
        compounds();
        names();
        english();
        particles();
        stories();
        reader();
        notKnown();
        oldCards();
        ownCards();
        allCards();
        anyText();
        levels();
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

    /** A form of a word is not harder than the word (Scan text marked liest, regnet and blauen as above A2). */
    static void levels() {
        for (String w : new String[]{"liest", "regnet", "blauen", "weiter", "gingen", "Kindern"})
            eq("A1", deLevels.inText(w, Lang.DE, nouns, lists.forms(w, Lang.DE)), "level of " + w);
        for (String w : new String[]{"went", "children", "bought"})
            eq("A1", enLevels.inText(w, Lang.EN, nouns, lists.forms(w, Lang.EN)), "level of " + w);
        eq("B2", deLevels.inText("Verwaltung", Lang.DE, nouns, lists.forms("Verwaltung", Lang.DE)), "a hard word stays hard");
        eq(null, deLevels.inText("Xqzt", Lang.DE, nouns, lists.forms("Xqzt", Lang.DE)), "no word: no level");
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
        // one that no list has at all stays the plain verb
        de("pfeifen", "pfiff", "Der Opa pfiff leise mit.");
        de("mitsummen", "summte", "Der Opa summte leise mit.");
    }

    /** A small word after a verb that is no part of it: the verb stays as it is. */
    static void apart() {
        de("fragen", "fragt", "Er fragt von zu Hause aus.");
        de("hören", "hört", "Man hört die Musik von der Straße aus.");
        de("anrufen", "ruft", "Er ruft vom Bahnhof aus an.");
        de("trinken", "trinkt", "Er trinkt ein oder zwei Tassen Kaffee.");
        de("wohnen", "wohnt", "Er wohnt nicht weit weg von hier.");
        de("wohnen", "wohnt", "Sie wohnt bei Anna.");
        de("lesen", "Lies", "Lies den Text mit „Guten Tag“ am Anfang.");
        de("gehen", "geht", "Meiner Meinung nach geht das nicht.");
        de("machen", "macht", "Ab und an macht er Sport.");
        de("kosten", "kostet", "Das kostet mit oder ohne Frühstück gleich viel.");
        de("stehen", "steht", "Das Auto steht vor und hinter dem Haus.");
        de("arbeiten", "arbeitet", "Er arbeitet den ganzen Tag über.");
        de("ein", "ein", "Er kauft ein oder zwei Brote.");
        // but where it ends its clause it is
        both("aufhören", "hört", "auf", "Die Party fängt um acht an und hört um zwölf auf.");
        both("ankommen", "kam", "an", "Er kam an und in der Halle wartete schon seine Frau.");
        both("anrufen", "ruft", "an", "Er ruft die Frau, die dort wohnt, an.");
        both("vorlesen", "lesen", "vor", "Bitte lesen Sie den Text (Seite 5) vor!");
        both("ausgehen", "gehe", "aus", "Ich gehe von einem Fehler aus.");
        both("weggehen", "geht", "weg", "Sie geht weg.");
    }

    /** Verbs that go with von, nach, in …: the last word of the clause is the verb's, not the preposition's. */
    static void prefixes() {
        both("abhängen", "hängt", "ab", "Das hängt von dir ab.");
        both("abhängen", "hängt", "ab", "Es hängt von ihm ab, ob wir fahren.");
        both("abholen", "hole", "ab", "Ich hole dich von dort ab.");
        both("abfahren", "fährt", "ab", "Der Zug fährt von hier ab.");
        both("abfahren", "fährt", "ab", "Der Bus fährt vom Bahnhof um acht Uhr ab.");
        both("anfangen", "fangen", "an", "Wir fangen noch einmal von vorn an.");
        both("anschauen", "schauen", "an", "Wir schauen den Film von gestern an.");
        both("ansehen", "sah", "an", "Er sah mich von der Seite an.");
        both("ankommen", "kam", "an", "Das Paket kam von Oma heute an.");
        both("ausfüllen", "fülle", "aus", "Ich fülle das Formular vom Amt aus.");
        both("ausgeben", "gibt", "aus", "Sie gibt das Geld von Papa aus.");
        both("ausmachen", "macht", "aus", "Er macht das Licht vom Bett aus.");
        both("nachdenken", "denkt", "nach", "Er denkt über den Plan nach.");
        both("nachdenken", "denkt", "nach", "Er denkt über deine Meinung nach.");
        both("nachgeben", "gab", "nach", "Er gab seinem Gefühl nach.");
        both("weggehen", "geht", "weg", "Sie geht in fünf Minuten weg.");
        both("wegwerfen", "warf", "weg", "Er warf nach zehn Minuten alles weg.");
        both("aufschreiben", "schrieb", "auf", "Sie schrieb sich jedes unbekannte Wort auf.");
        // von … aus, von … an, … nach, weit weg: these belong together
        de("sehen", "sieht", "Man sieht das Meer vom Turm aus.");
        de("arbeiten", "arbeitet", "Sie arbeitet heute von zu Hause aus.");
        de("wissen", "wusste", "Er wusste es von Anfang an.");
        de("gefallen", "gefiel", "Das gefiel ihr vom ersten Treffen an.");
        de("kennen", "kenne", "Ich kenne ihn nur dem Namen nach.");
        de("liegen", "liegt", "Das Dorf liegt weit weg.");
        // the sentence goes on after the comma or the colon
        de("kaufen", "kaufte", "Sie kaufte ein, zwei Bücher.");
        de("arbeiten", "arbeitet", "Er arbeitet mit, soweit ich weiß, drei Leuten.");
        de("fahren", "fährt", "Sie fährt mit: Anna, Tom und Lisa.");
        both("zuhören", "Hören", "zu", "Hören Sie zu: Dialog 3.");
        both("ankündigen", "kündigt", "an", "Er kündigt an: Morgen kommt der Chef.");
        // a small word that is spoken of
        de("stehen", "steht", "Nach Modalverben steht der Infinitiv ohne zu.");
        de("stehen", "steht", "Nach müssen steht nie zu.");
        both("zustehen", "steht", "zu", "Diese Summe steht der Familie zu.");
        de("warten", "warten", "Bei Verben mit fester Präposition (warten auf, denken an) lernt man den Kasus mit.");
        de("weich", "weiche", "Im Plural kommt der weiche Laut zurück.");
    }

    /** A verb before Sie, before an object without an article: not the adjective of the same letters, nor "my". */
    static void beforeSie() {
        de("verlassen", "verlassen", "Wann verlassen Sie das Haus?");
        de("verlassen", "verlassen", "Wir verlassen Berlin um acht.");
        de("meinen", "meinen", "Was meinen Sie?");
        de("meinen", "meinen", "Welches Brot meinen Sie?");
        ok(tap(Lang.DE, "Was meinen Sie?", "meinen").meaning().contains("mean"), "with the verb's meaning");
        ok(tap(Lang.DE, "Wann verlassen Sie das Haus?", "verlassen").meaning().contains("leave"), "leave, not deserted");
        ok(tap(Lang.DE, "Bitte vergessen Sie den Termin nicht.", "vergessen").meaning().contains("forget"), "forget, not forgotten");
        ok(tap(Lang.DE, "Alle Kunden erhalten Rabatt.", "erhalten").meaning().contains("receive"), "receive, not preserved");
        ok(tap(Lang.DE, "Wie erfahren Sie das Ergebnis?", "erfahren").meaning().contains("find out"), "find out, not experienced");
        ok(tap(Lang.DE, "Er ist sehr erfahren.", "erfahren").meaning().contains("experienced"), "here it is the adjective");
        de("sich verlassen", "verlassen", "Wir verlassen uns auf dich.");
        // meine and weise after ich are verbs, but not before a noun; heiß and Arm where the sentence shows them
        de("meinen", "meine", "Ich meine es ernst.");
        both("hinweisen", "weise", "hin", "Ich weise ihn darauf hin.");
        de("meine", "meine", "Heute besuche ich meine Eltern.");
        de("heiß", "Heiße", "Heiße Suppe tut gut.");
        de("Arm", "Arme", "Er bricht sich beide Arme.");
    }

    /** After Herr, Frau and family words a name only where no thing or role is meant. */
    static void people() {
        for (String[] x : new String[][]{{"Ich schenke meiner Frau Schmuck.", "Schmuck"}, {"Oma backt Kuchen.", "Kuchen"}, {"Er zeigte der Tante Bilder.", "Bilder"},
                {"Der Opa hilft seiner Oma Holz zu tragen.", "Holz"}, {"Herr Doktor, ich habe Schmerzen.", "Doktor"}, {"Sie half dem Herrn Koffer tragen.", "Koffer"}}) {
            WordInText.Found f = tap(Lang.DE, x[0], x[1]);
            ok(!f.name && f.entry != null, x[1] + " is a thing or a role in: " + x[0]);
        }
        for (String[] x : new String[][]{{"Ich habe mit Herrn Koch gesprochen.", "Koch"}, {"Die Familie Wagner ist nett.", "Wagner"}, {"Meine Tante Erna kommt.", "Erna"},
                {"Tante Svenja kommt heute.", "Svenja"}, {"Dr. med. Vogel ist im Urlaub.", "Vogel"}, {"Meine Schwester Rosa wohnt in Ulm.", "Rosa"},
                {"Der Schriftsteller Thomas Mann lebte in Lübeck.", "Mann"}})
            ok(tap(Lang.DE, x[0], x[1]).name, x[1] + " is a name in: " + x[0]);
        ok(tap(Lang.EN, "I met Rose at the library.", "Rose").name, "Rose, whom I met");
        ok(!tap(Lang.EN, "Rose petals fell on the ground.", "Rose").name, "rose petals");
        ok(!tap(Lang.EN, "Will Anna come?", "Will").name, "Will Anna come?");
        // what the name is as a word stands under it
        eq("klein", tap(Lang.DE, "Frau Klein ruft morgen an.", "Klein").part.query.toLowerCase(java.util.Locale.ROOT), "the word a name also is");
    }

    /** Participles, adjectives, verbs of the same letters. */
    static void forms() {
        de("gehören", "gehört", "Das Buch gehört mir.");
        de("hören", "gehört", "Ich habe nichts gehört.");
        de("fallen", "gefallen", "Das Glas ist auf den Boden gefallen.");
        de("gefallen", "gefallen", "Hat dir der Film gefallen?");
        de("raten", "geraten", "Der Arzt hat mir zu mehr Sport geraten.");
        de("gelangen", "gelangen", "Um ans Ziel zu gelangen, braucht man Geduld.");
        de("gelangen", "gelangt", "So gelangt man schnell ans Ziel.");
        de("verziehen", "verziehen", "Sie verziehen ihre Kinder.");
        de("biologisch", "biologische", "Die biologische Landwirtschaft wächst langsam.");
        de("zahlreich", "Zahlreiche", "Zahlreiche Gäste kamen zu spät.");
        de("verlieren", "verloren", "Ich habe meinen Schlüssel verloren.");
        de("ankommen", "angekommen", "Der Brief ist gestern angekommen.");
        de("verstecken", "versteckt", "Der Hund versteckt den Knochen im Garten.");
        de("versteckt", "versteckt", "Der Schlüssel ist gut versteckt.");
        ok(!tap(Lang.DE, "Die Oberin leitet das Kloster.", "Oberin").meaning().contains("waiter"), "die Oberin is no waiter");
        ok(tap(Lang.DE, "Die Ärztin kommt gleich.", "Ärztin").meaning().contains("doctor"), "but die Ärztin a doctor");
        eq("sich herausstellen", tap(Lang.DE, "Es wird sich herausstellen.", "herausstellen").word, "to turn out");
        eq("herausstellen", tap(Lang.DE, "Er will die Stühle herausstellen.", "herausstellen").word, "to put out");
        ok(!tap(Lang.DE, "Es wird sich herausstellen.", "herausstellen").meaning().contains("exhibit"), "has no ausstellen in it");
    }

    /** The first word of a sentence, which has its capital there whatever it is. */
    static void firstWords() {
        de("lieb", "Liebe", "Liebe Anna, wie geht es dir?");
        de("Liebe", "Liebe", "Liebe macht blind.");
        de("jung", "Junge", "Junge Leute reisen gern.");
        de("machen", "Macht", "Macht das Spaß?");
        de("Macht", "Macht", "Macht und Geld sind nicht alles.");
        de("sein", "Waren", "Waren die Kinder schon im Bett?");
        de("Ware", "Waren", "Waren aus China sind billig.");
        de("leben", "Leben", "Leben deine Großeltern noch?");
        de("Leben", "Leben", "Leben und leben lassen.");
        de("kochen", "Koch", "Koch die Kartoffeln!");
        de("schlafen", "Schlaf", "Schlaf gut!");
        de("Schlaf", "Schlaf", "Schlaf ist wichtig.");
        de("laut", "Laut", "Laut ist es hier!");
        de("morgen", "Morgen", "Morgen beginnt der Kurs.");
        de("Hilfe", "Hilfe", "Hilfe kommt gleich.");
        de("falls", "Falls", "Falls du Zeit hast, ruf mich an.");
        de("sowieso", "Sowieso", "Sowieso kommt er morgen nicht.");
        de("machen", "Mach", "Mach schnell einen Termin!");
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

    /** Verbs with a small word after them, and words of two kinds. */
    static void particles() {
        for (String v : new String[]{"take off|He took his shoes off.|took", "take off|The plane took off at nine.|took", "put up with|I can't put up with the noise.|put",
                "call off|They called the match off.|called", "run into|We ran into an old friend.|ran", "fill in|Fill this form in and sign it.|Fill",
                "go on|What's going on here?|on", "get on|She gets on well with her sister.|gets", "come back|She came back the next day.|back"}) {
            String[] x = v.split("\\|");
            en(x[0], x[2], x[1]);
        }
        // the small word belongs to what follows
        en("run", "ran", "He ran into the house.");
        en("take", "took", "They took the train back to Manchester.");
        en("put", "put", "He put the cup on the table.");
        en("work", "work", "We work out of town.");
        en("take", "took", "She took a day off.");
        en("hand", "hand", "He sat with his hand in his pocket.");
        // the noun, the verb or the small word
        en("see", "saw", "I saw her yesterday.");
        en("saw", "saw", "He bought a chain saw in town.");
        en("lie", "lay", "He lay on the sofa all day.");
        en("lay", "lay", "Please lay the table.");
        en("rise", "rose", "Prices rose again last year.");
        en("rose", "rose", "He gave her a rose.");
        en("wound", "wound", "The knife wound healed slowly.");
        en("learn", "learning", "He is learning to drive.");
        en("building", "building", "This building is old.");
        en("hear", "hearing", "I look forward to hearing from you.");
        ok(!tap(Lang.EN, "He looks like a doctor.", "like").meaning().contains("gern"), "looks like: not to like");
        en("Smiths", "Smiths'", "The Smiths' house is big.");
        // run out of milk, time; but out of a place on one's feet
        en("run", "ran", "He ran out of the house.");
        en("run", "ran", "The dog ran out of our garden.");
        en("run", "ran", "The children ran out of school.");
        en("run out of", "ran", "We ran out of milk.");
        en("run out of", "running", "I'm running out of time.");
        en("walk", "walked", "She walked out of the shop.");
        en("look", "looked", "He looked for a second and smiled.");
        en("look for", "looking", "I am looking for a new job.");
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
        rw.stats(pages, w -> out.computeIfAbsent(w, x -> rw.judge(x, saved, known::contains, w2 -> false, my)));
        return out;
    }

    /** "Not known yet" of a word taken for known only because of the learner's level: new from then on, in each of its forms. */
    static void notKnown() {
        String text = "Ich ging gestern in den Garten. Heute geht mein Bruder. Das Haus ist alt.";
        ReaderWords rw = new ReaderWords(in, lists, Lang.DE, w -> deLevels.of(w, Lang.DE, nouns));
        List<String> pages = Collections.singletonList(text);
        Map<String, Double> saved = new HashMap<>();
        Set<String> known = new HashSet<>(), not = new HashSet<>();
        java.util.function.Function<String, ReaderWords.Basis> by = w -> rw.basis(w, saved, known::contains, not::contains, "B1");
        eq(ReaderWords.Basis.LEVEL, by.apply("Garten"), "easier than the level");
        eq(ReaderWords.Basis.LEVEL, by.apply("ging"), "a form of an easy word");
        eq(ReaderWords.Basis.LEVEL, by.apply("den"), "a smallest word");
        int before = rw.stats(pages, w -> rw.judge(w, saved, known::contains, not::contains, "B1")).percent();
        eq(100, before, "all of it seems known");
        eq("[100, 0, 0, 0]", java.util.Arrays.toString(ReaderWords.shares(rw.bases(pages, by))), "only by the level");
        not.add(Reading.key("gehen"));
        eq(ReaderWords.Basis.NEW, by.apply("ging"), "said of gehen: ging is new");
        eq(ReaderWords.Basis.NEW, by.apply("geht"), "and geht");
        eq(Reading.Status.NEW, rw.judge("ging", saved, known::contains, not::contains, "B1"), "new in the text");
        not.add(Reading.key("den"));
        eq(ReaderWords.Basis.NEW, by.apply("den"), "a smallest word too");
        // the learner's own words go before it: marked known as it stands, saved, learned
        known.add(Reading.key("ging"));
        eq(ReaderWords.Basis.MARKED, by.apply("ging"), "marked known itself");
        known.add(Reading.key("Haus"));
        saved.put(Reading.key("Garten"), 3.0);
        saved.put(Reading.key("Bruder"), 30.0);
        not.add(Reading.key("Bruder"));
        eq(ReaderWords.Basis.LEARNING, by.apply("Garten"), "saved");
        eq(ReaderWords.Basis.REVIEWED, by.apply("Bruder"), "learned in Review");
        int[] n = ReaderWords.shares(rw.bases(pages, by));
        int percent = rw.stats(pages, w -> rw.judge(w, saved, known::contains, not::contains, "B1")).percent();
        eq(percent, n[0] + n[1] + n[2] + n[3], "the parts are the whole share: " + java.util.Arrays.toString(n));
        ok(percent < before && n[1] > 0 && n[2] > 0 && n[3] > 0, "each part is there");
        eq("[0, 0, 0, 0]", java.util.Arrays.toString(ReaderWords.shares(new HashMap<>())), "no words");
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
        // met once, in no list: a name where a person does something or is called so, not beside an article
        st = judged(Lang.DE, "Laleh lachte. Das ist meine Kollegin Behnaz. Eine Drohnenpilotin wohnt hier. Sie ist Juristin geworden.", "B1", new HashMap<>(), no);
        eq(Reading.Status.NAME, st.get("Laleh"), "Laleh");
        ok(st.get("Behnaz") == null || st.get("Behnaz") == Reading.Status.NAME, "Behnaz");
        eq(Reading.Status.NEW, st.get("Juristin"), "Juristin is a word");
        eq(Reading.Status.KNOWN, judged(Lang.DE, "Die Fahrerin war nett.", "B1", new HashMap<>(), no).get("Fahrerin"), "Fahrerin is as well known as Fahrer");
        // the places are those of the text: colours stand on the word
        String page = "Er lehnt das Angebot ab.";
        ReaderWords rw = new ReaderWords(in, lists, Lang.DE, w -> deLevels.of(w, Lang.DE, nouns));
        List<String> at = new ArrayList<>();
        rw.each(page, (w, a, b) -> at.add(w + ":" + page.substring(a, b)));
        eq("[Er:Er, ablehnen:lehnt, das:das, Angebot:Angebot, ablehnen:ab]", at.toString(), "both parts of ablehnen");
        eq("ablehnen", rw.at(page, page.indexOf("ab.")), "tapped on its last part");
    }

    // ------------------------------------------------------------------ cards of earlier versions

    static String card(Lang l, String old, String meaning, String sentence, String word) {
        Notebook nb = new Notebook(null);
        nb.save(l, old, meaning, "", 1000);
        WordInText.Found f = tap(l, sentence, word);
        Notebook.Card c = SavedCard.find(nb, in, lists, l, f.word, word, f.meaning());
        return c == null ? null : c.word;
    }

    /** A card saved under the title an earlier version gave a word is the word's: not saved twice, and its review comes. */
    static void oldCards() {
        eq("freuen", card(Lang.DE, "freuen", "be glad\nخوشحال شدن", "Ich freue mich auf den Urlaub.", "freue"), "freuen, now sich freuen");
        eq("bist", card(Lang.DE, "bist", "are\nهستی", "Du bist zu spät.", "bist"), "bist, now sein");
        eq("bist", card(Lang.DE, "bist", "", "Wo ist er?", "ist"), "for each of its forms");
        eq("geschrieben", card(Lang.DE, "geschrieben", "written\nنوشته‌شده", "Ich habe ihr geschrieben.", "geschrieben"), "geschrieben, now schreiben");
        eq("mögen", card(Lang.DE, "mögen", "like, would like\nدوست داشتن", "Was möchten Sie trinken?", "möchten"), "mögen, now möchte");
        eq("felt", card(Lang.EN, "felt", "احساس کردن، نمد\nfühlen, Filz", "She felt tired.", "felt"), "felt, now feel");
        eq("lost", card(Lang.EN, "lost", "گم‌شده، از دست دادن\nverloren, verlieren", "He lost his phone on the train.", "lost"), "lost, now lose");
        // another word of the same letters is not
        eq(null, card(Lang.EN, "left", "چپ\nlinks, nach links", "She left the house at eight.", "left"), "left (links) is not leave");
        eq(null, card(Lang.DE, "gefallen", "please, like, fallen\nخوش آمدن", "Das Glas ist auf den Boden gefallen.", "gefallen"), "gefallen is not fallen");
        eq(null, card(Lang.DE, "kommen", "come\nآمدن", "Der Zug kommt um acht an.", "kommt"), "kommen is not ankommen");
        eq(null, card(Lang.DE, "Fahrer", "driver\nراننده", "Die Fahrerin war nett.", "Fahrerin"), "der Fahrer is not die Fahrerin");
        eq(null, card(Lang.DE, "Haus", "house\nخانه", "Ich gehe nach Hause.", "Hause"), "das Haus is not nach Hause");
    }

    // ------------------------------------------------------------------ any text at all

    /** The noun's card is not the verb's, the small word's not the verb's, with an article or without. */
    static void ownCards() {
        for (String noun : new String[]{"Suche", "die Suche"}) eq(null, card(Lang.DE, noun, "search\nجستجو", "Wir suchen eine Wohnung.", "suchen"), noun + " is not suchen");
        for (String noun : new String[]{"Frage", "die Frage"}) eq(null, card(Lang.DE, noun, "question\nسؤال", "Darf ich Sie etwas fragen?", "fragen"), noun + " is not fragen");
        eq(null, card(Lang.DE, "fragen", "ask\nپرسیدن", "Ich habe eine Frage.", "Frage"), "fragen is not die Frage");
        eq(null, card(Lang.DE, "Arbeit", "work, job\nکار", "Ich arbeite bei Siemens.", "arbeite"), "die Arbeit is not arbeiten");
        eq(null, card(Lang.DE, "Krieg", "war\nجنگ", "Wir kriegen ein Baby.", "kriegen"), "der Krieg is not kriegen");
        eq(null, card(Lang.DE, "der Wein", "wine\nشراب", "Das Baby weint.", "weint"), "der Wein is not weinen");
        eq(null, card(Lang.DE, "Haut", "skin\nپوست", "Er haut mich.", "haut"), "die Haut is not hauen");
        eq(null, card(Lang.DE, "Morgen", "morning\nصبح", "Morgens trinke ich Tee.", "Morgens"), "der Morgen is not morgens");
        eq(null, card(Lang.DE, "sein", "be\nبودن", "Das ist seine Schwester.", "seine"), "sein is not seine");
        eq(null, card(Lang.DE, "meinen", "mean, think\nمنظور داشتن", "Das ist meine Tasche.", "meine"), "meinen is not meine");
        eq(null, card(Lang.DE, "meine", "my, mine\nمال من", "Was meinen Sie?", "meinen"), "meine is not meinen");
        eq(null, card(Lang.DE, "einigen", "agree\nتوافق کردن", "Einige Leute warten.", "Einige"), "einigen is not einige");
        eq(null, card(Lang.DE, "verlassen", "leave, abandon\nترک کردن", "Ich verlasse mich auf dich.", "verlasse"), "leave is not rely on");
        eq(null, card(Lang.EN, "actual", "واقعی\ntatsächlich", "Actually, I am tired.", "Actually"), "actual is not actually");
        eq(null, card(Lang.EN, "shopping", "خرید\nEinkaufen", "This shop is closed.", "shop"), "shopping is not shop");
        // still found: the noun with its article, and what stood at the beginning of a sentence or was typed small
        eq("der Tisch", card(Lang.DE, "der Tisch", "table\nمیز", "Der Tisch ist alt.", "Tisch"), "der Tisch is Tisch");
        eq("Vergessen", card(Lang.DE, "Vergessen", "forget\nفراموش کردن", "Bitte vergessen Sie das nicht.", "vergessen"), "Vergessen, from the beginning of a sentence");
        eq("männer", card(Lang.DE, "männer", "man\nمرد", "Die Männer warten.", "Männer"), "männer, typed small");
    }

    /**
     * Each word of the dictionary against a notebook that has all of them but its own: no noun may find the card of a
     * verb or an adjective, nor the other way round, also where the cards have articles as those of the course and the class.
     */
    static void allCards() {
        java.util.function.BiFunction<Lang, String, String> before = Notebook.shown;
        Notebook.shown = (l, w) -> lists.bare(w, l);
        List<String> words = new ArrayList<>();
        try {
            for (String line : java.nio.file.Files.readAllLines(java.nio.file.Paths.get(A + "dict_de.txt"))) if (line.indexOf('\t') > 0) words.add(line.substring(0, line.indexOf('\t')));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        ok(words.size() > 8000, "the dictionary's words");
        for (boolean article : new boolean[]{false, true}) {
            Notebook nb = new Notebook(null);
            Map<String, String> meaning = new HashMap<>();
            List<String> titles = new ArrayList<>();
            for (String w : words) {
                WordInText.Found f = in.find(w, Lang.DE, 0);
                if (f.word.isEmpty() || !Character.isLetter(w.charAt(0))) continue;
                Nouns.Info n = Character.isUpperCase(w.charAt(0)) ? nouns.exact(w) : null;
                String gender = !article || n == null || n.genders.isEmpty() ? "" : n.genders.get(0).equals("m") ? "der " : n.genders.get(0).equals("f") ? "die " : "das ";
                Lookup x = lists.deDict.lookup(w, 0);
                String back = x == null ? "" : Notebook.summary(x);
                nb.save(Lang.DE, gender + w, back, "", 1000);
                meaning.put(w, back);
                titles.add(w);
            }
            int wrong = 0;
            StringBuilder which = new StringBuilder();
            for (String w : titles) {
                Notebook.Card own = nb.get(Lang.DE, w);
                if (own != null) own.saved = false;
                Notebook.Card c = SavedCard.find(nb, in, lists, Lang.DE, w, w, meaning.get(w));
                if (own != null) own.saved = true;
                if (c == null) continue;
                // befinden and Befinden are one card here, with the meaning of the last of them: sich befinden is that one
                if (w.startsWith("sich ") && c.word.equalsIgnoreCase(w.substring(5)) && words.contains(w.substring(5))) continue;
                String other = c.word.replaceFirst("^(?:der|die|das) ", "");
                if (Character.isUpperCase(other.charAt(0)) != Character.isUpperCase(w.charAt(0)) && wrong++ < 5) which.append(' ').append(w).append('/').append(c.word);
            }
            eq(0, wrong, "cards " + (article ? "with" : "without") + " article taken for a word of another kind:" + which);
        }
        Notebook.shown = before;
    }

    /** Everything the Reader, Find new words and a tap ask of a text; what went wrong, or null. */
    static String asked(Lang l, String text) {
        try {
            ReaderWords rw = new ReaderWords(in, lists, l, w -> (l == Lang.EN ? enLevels : deLevels).of(w, l, nouns));
            rw.stats(Collections.singletonList(text), w -> rw.judge(w, new HashMap<>(), x -> false, x -> false, "B1"));
            in.all(text, l, 0);
            java.util.regex.Matcher m = Reading.WORD.matcher(text);
            while (m.find()) if (in.find(m.group(), l, text, m.start(), 0).word.isEmpty()) return "no title for " + m.group();
            return null;
        } catch (RuntimeException e) {
            return e + " at " + e.getStackTrace()[0];
        }
    }

    static void anyText() {
        for (String t : new String[]{"He did n't come.", "We add n't to the verb.", "'s", "n't", "“I 'm here,” he said.", ", ein bis", "an.", "… aus!"})
            for (Lang l : new Lang[]{Lang.DE, Lang.EN}) eq(null, asked(l, t), l + " " + t);
        eq("", in.find("", Lang.DE, 0).word, "no word at all");
        // the words of the app's texts and odd ones, mixed at random (the same ones on each run)
        List<String> de = new ArrayList<>(), en = new ArrayList<>();
        try (FileInputStream a = new FileInputStream(A + "stories_de.txt"); FileInputStream b = new FileInputStream(A + "stories_en.txt")) {
            for (Stories.Story x : Stories.read(a)) for (Stories.Line line : x.lines) de.addAll(Arrays.asList(line.text.split("(?<=[^\\p{L}])|(?=[^\\p{L}])")));
            for (Stories.Story x : Stories.read(b)) for (Stories.Line line : x.lines) en.addAll(Arrays.asList(line.text.split("(?<=[^\\p{L}])|(?=[^\\p{L}])")));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        String[] odd = "' ’ - – — … . , ! ? : ; „ “ \" ( ) [ ] / * & % 1 2. 3.5 12:30 's 't n't 're x's s' -s ge- an- -ung z.B. Dr. HTML5 rock'n'roll in/out und/oder ß İ \n \n\n 😀 کتاب".split(" ");
        java.util.Random r = new java.util.Random(7);
        int bad = 0;
        for (int n = 0; n < 6000; n++) {
            List<String> words = n % 2 == 0 ? de : en;
            StringBuilder b = new StringBuilder();
            for (int k = r.nextInt(14); k >= 0; k--) {
                String w = r.nextInt(4) == 0 ? odd[r.nextInt(odd.length)] : words.get(r.nextInt(words.size()));
                if (r.nextInt(12) == 0 && w.length() > 2) w = w.substring(r.nextInt(w.length() - 1));
                b.append(r.nextInt(12) == 0 ? w.toUpperCase(java.util.Locale.ROOT) : w).append(r.nextInt(6) == 0 ? "" : " ");
            }
            String wrong = asked(n % 2 == 0 ? Lang.DE : Lang.EN, b.toString());
            if (wrong != null && bad++ == 0) System.out.println("  in <" + b + ">: " + wrong);
        }
        eq(0, bad, "texts of random words that cannot be read");
    }
}
