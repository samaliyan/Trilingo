package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Shadowing (1.76): things written one way and said another — abbreviations, times, percent, money, decimals,
 * German ordinals with a dot, years. The heard texts are what a phone's speech recognition really writes: often
 * digits and symbols ("7:30 Uhr", "50 %", "3,50 €", "Dr."), sometimes the words ("halb acht", "fünfzig Prozent").
 * Both must count as right; what the app cannot be sure how to say is left out of the score, never counted wrong.
 * No network, no Android.
 */
public class ShadowingReadingsTest {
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

    public static void main(String[] args) {
        abbreviations();
        times();
        percent();
        money();
        decimals();
        ordinals();
        years();
        unsure();
        unchanged();
        sentenceEnd();
        timeOrDate();
        manyReadingsHeard();
        germanOne();
        partlyHeard();
        unsureNeverWrong();
        abbreviationsWithoutDot();
        nothingToScore();
        ordinalHeardWithoutDot();
        wrongNumberContainingRight();
        numberWordsNeverClose();
        moneyWithCents();
        nothingToJudge();
        oClock();
        safeFallback();
        speed();
        joinersDoNotGlue();
        codesBeforeNumbers();
        stillRight();
        leadingHalfOrQuarter();
        moneyWithoutCentsHeardWithCents();
        moreThanTheNumber();
        consumedWhole();
        newReadings();
        closeOnlyForAnotherNumber();
        repeatedNumber();
        andAHalf();
        usClock();
        extraNumberWithoutTime();
        unsureNotHeard();
        minorReadings();
        contractions();
        activityCounts();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static Shadowing.Result score(String sentence, String heard, Lang l) {
        return Shadowing.score(sentence, Collections.singletonList(heard), l);
    }

    /** Each of the heard texts counts as the whole sentence said right; the marks stay one per written word. */
    static void right(String sentence, Lang l, String... heard) {
        for (String h : heard) {
            Shadowing.Result r = score(sentence, h, l);
            eq(100, r.percent, "\"" + sentence + "\" heard \"" + h + "\"");
            eq(Stories.words(sentence).size(), r.marks.length, "one mark per written word: " + sentence);
        }
    }

    /** The written word {@code word} (its first appearance) is not right when {@code heard} is heard. */
    static void notRight(String sentence, String word, Lang l, String heard) {
        Shadowing.Result r = score(sentence, heard, l);
        int i = Stories.words(sentence).indexOf(word);
        ok(i >= 0 && r.marks[i] != Shadowing.RIGHT && r.marks[i] != Shadowing.SKIPPED,
                "\"" + word + "\" in \"" + sentence + "\" is wrong when heard \"" + heard + "\" " + Arrays.toString(r.marks));
        ok(r.percent < 100, "not all right: " + sentence + " / " + heard);
    }

    /** The written word {@code word} (its first appearance) gets {@code mark}; any other word heard is right. */
    static void sure(String sentence, String word, Lang l, String heard, int mark) {
        Shadowing.Result r = score(sentence, heard, l);
        int i = Stories.words(sentence).indexOf(word);
        eq(mark, i < 0 ? null : r.marks[i], "\"" + word + "\" in \"" + sentence + "\" heard \"" + heard + "\" " + Arrays.toString(r.marks));
        eq(100, r.percent, "the rest right: \"" + sentence + "\" heard \"" + heard + "\"");
    }

    static void abbreviations() {
        right("Ich mag Obst, z. B. Äpfel.", Lang.DE, "ich mag Obst zum Beispiel Äpfel", "Ich mag Obst z.B. Äpfel", "ich mag Obst z. B. Äpfel");
        right("Ich mag Obst, z.B. Äpfel.", Lang.DE, "Ich mag Obst zum Beispiel Äpfel");
        right("Wir kaufen Brot, Milch usw.", Lang.DE, "wir kaufen Brot Milch und so weiter", "wir kaufen Brot Milch usw.");
        notRight("Wir kaufen Brot, Milch usw.", "usw", Lang.DE, "wir kaufen Brot Milch");
        right("Das ist zu teuer, d. h. wir warten.", Lang.DE, "das ist zu teuer das heißt wir warten", "das ist zu teuer d.h. wir warten");
        right("Es dauert ca. zehn Minuten.", Lang.DE, "es dauert circa zehn Minuten", "es dauert ca. 10 Minuten", "es dauert zirka zehn Minuten");
        right("Dr. Weber wohnt in Haus Nr. 5.", Lang.DE, "Doktor Weber wohnt in Haus Nummer 5", "Dr. Weber wohnt in Haus Nr. 5",
                "Doktor Weber wohnt in Haus Nummer fünf");
        right("Wir kommen morgen bzw. übermorgen.", Lang.DE, "wir kommen morgen beziehungsweise übermorgen", "wir kommen morgen bzw. übermorgen");
        notRight("Wir kommen morgen bzw. übermorgen.", "bzw", Lang.DE, "wir kommen morgen oder übermorgen");

        right("Mr. Smith and Mrs. Brown are here.", Lang.EN, "mister Smith and missus Brown are here",
                "Mr. Smith and Mrs. Brown are here", "Mr Smith and Mrs Brown are here");
        right("Mr Smith is late.", Lang.EN, "Mister Smith is late", "Mr. Smith is late");
        right("Dr. Lee is busy today.", Lang.EN, "doctor Lee is busy today", "Dr. Lee is busy today");
        right("Bring some fruit, e.g. apples.", Lang.EN, "bring some fruit for example apples", "bring some fruit e.g. apples");
        right("It is free, i.e. you pay nothing.", Lang.EN, "it is free that is you pay nothing", "it is free i.e. you pay nothing");
        right("We need pens, paper, etc.", Lang.EN, "we need pens paper et cetera", "we need pens paper etc.", "we need pens paper etcetera");
        right("Tonight it is cats vs. dogs.", Lang.EN, "tonight it is cats versus dogs", "tonight it is cats vs. dogs");
        notRight("Dr. Lee is busy today.", "Dr", Lang.EN, "Lee is busy today");
    }

    static void times() {
        right("Der Kurs beginnt um 7:30 Uhr.", Lang.DE, "der Kurs beginnt um 7:30 Uhr", "der Kurs beginnt um halb acht",
                "der Kurs beginnt um sieben Uhr dreißig", "der Kurs beginnt um 7 Uhr 30");
        notRight("Der Kurs beginnt um 7:30 Uhr.", "7", Lang.DE, "der Kurs beginnt um acht Uhr");
        right("Wir essen um 19.30 Uhr.", Lang.DE, "wir essen um 19:30 Uhr", "wir essen um halb acht", "wir essen um neunzehn Uhr dreißig",
                "wir essen um 19.30 Uhr");
        right("Der Bus kommt um 8:15.", Lang.DE, "der Bus kommt um Viertel nach acht", "der Bus kommt um 8:15", "der Bus kommt um acht Uhr fünfzehn");
        right("Der Laden schließt um 18:45 Uhr.", Lang.DE, "der Laden schließt um Viertel vor sieben", "der Laden schließt um 18:45 Uhr");
        right("Wir treffen uns um halb acht.", Lang.DE, "wir treffen uns um 7:30", "wir treffen uns um halb acht");
        right("Der Film beginnt um 20:00 Uhr.", Lang.DE, "der Film beginnt um 20 Uhr", "der Film beginnt um zwanzig Uhr", "der Film beginnt um 20:00 Uhr");

        right("The train leaves at 7:30.", Lang.EN, "the train leaves at 7:30", "the train leaves at seven thirty",
                "the train leaves at half past seven");
        notRight("The train leaves at 7:30.", "7", Lang.EN, "the train leaves at eight");
        right("We meet at 9:00 a.m.", Lang.EN, "we meet at 9 a.m.", "we meet at 9:00 AM", "we meet at nine a.m.");
        right("The shop opens at 8:45.", Lang.EN, "the shop opens at quarter to nine", "the shop opens at 8:45", "the shop opens at eight forty-five");
        right("The class starts at 10:05.", Lang.EN, "the class starts at ten oh five", "the class starts at 10:05");
        right("We have dinner at 6 pm.", Lang.EN, "we have dinner at 6 p.m.", "we have dinner at six pm", "we have dinner at 6 PM");
    }

    static void percent() {
        right("Der Preis steigt um 50 %.", Lang.DE, "der Preis steigt um 50 Prozent", "der Preis steigt um 50 %", "der Preis steigt um fünfzig Prozent",
                "der Preis steigt um 50%");
        notRight("Der Preis steigt um 50 %.", "50", Lang.DE, "der Preis steigt um 50");
        right("Nur 3,5 % sind krank.", Lang.DE, "nur 3,5 Prozent sind krank", "nur drei Komma fünf Prozent sind krank", "nur 3,5 % sind krank");
        right("Prices rose by 50%.", Lang.EN, "prices rose by 50 percent", "prices rose by 50%", "prices rose by fifty per cent");
        right("Only 2.5% of people know it.", Lang.EN, "only 2.5% of people know it", "only two point five percent of people know it");
    }

    static void money() {
        right("Das Brot kostet 3,50 €.", Lang.DE, "das Brot kostet 3,50 €", "das Brot kostet 3,50 Euro", "das Brot kostet drei Euro fünfzig",
                "das Brot kostet 3 € 50", "das Brot kostet drei fünfzig", "das Brot kostet 3,50 €.");
        notRight("Das Brot kostet 3,50 €.", "3", Lang.DE, "das Brot kostet vier Euro");
        right("Das kostet 5 €.", Lang.DE, "das kostet 5 Euro", "das kostet fünf Euro", "das kostet 5 €");
        right("Das kostet 5€.", Lang.DE, "das kostet fünf Euro");
        right("Der Kaffee kostet 2,50 Euro.", Lang.DE, "der Kaffee kostet zwei Euro fünfzig", "der Kaffee kostet 2,50 €");

        right("The ticket costs $5.", Lang.EN, "the ticket costs $5", "the ticket costs 5 dollars", "the ticket costs five dollars");
        right("It costs $3.50.", Lang.EN, "it costs $3.50", "it costs three fifty", "it costs three dollars fifty",
                "it costs three dollars and fifty cents", "it costs 3 dollars 50");
        notRight("It costs $3.50.", "3", Lang.EN, "it costs four dollars");
        right("Lunch is €12.", Lang.EN, "lunch is 12 euros", "lunch is twelve euros", "lunch is €12");
        right("A coffee is £2.", Lang.EN, "a coffee is two pounds", "a coffee is £2");
    }

    static void decimals() {
        right("Das Kind wiegt 3,5 Kilo.", Lang.DE, "das Kind wiegt 3,5 Kilo", "das Kind wiegt drei Komma fünf Kilo");
        notRight("Das Kind wiegt 3,5 Kilo.", "3", Lang.DE, "das Kind wiegt vier Kilo");
        right("The baby weighs 3.5 kilos.", Lang.EN, "the baby weighs 3.5 kilos", "the baby weighs three point five kilos");
        right("Die Stadt hat 2.500 Einwohner.", Lang.DE, "die Stadt hat 2500 Einwohner", "die Stadt hat zweitausendfünfhundert Einwohner",
                "die Stadt hat 2.500 Einwohner");
        right("The town has 2,500 people.", Lang.EN, "the town has 2500 people", "the town has two thousand five hundred people",
                "the town has 2,500 people");
    }

    static void ordinals() {
        right("Ich habe am 3. Oktober Geburtstag.", Lang.DE, "ich habe am 3. Oktober Geburtstag", "ich habe am dritten Oktober Geburtstag");
        // after "am" the ending is -en: "dritte" is the same day said with another ending, close (as written "dritten" heard "dritte")
        sameMark("Ich habe am 3. Oktober Geburtstag.", "3", "Ich habe am dritten Oktober Geburtstag.", "dritten", Lang.DE,
                "ich habe am dritte Oktober Geburtstag", Shadowing.CLOSE);
        notRight("Ich habe am 3. Oktober Geburtstag.", "3", Lang.DE, "ich habe am drei Oktober Geburtstag");
        right("Der 1. Mai ist frei.", Lang.DE, "der erste Mai ist frei", "der 1. Mai ist frei");
        right("Wir wohnen im 2. Stock.", Lang.DE, "wir wohnen im zweiten Stock", "wir wohnen im 2. Stock");
        right("Am 3.5. bin ich weg.", Lang.DE, "am dritten fünften bin ich weg", "am 3.5. bin ich weg", "am dritten Mai bin ich weg");
        right("Mein Sohn ist 3.", Lang.DE, "mein Sohn ist drei", "mein Sohn ist 3");

        right("My birthday is on the 3rd of May.", Lang.EN, "my birthday is on the third of May", "my birthday is on the 3rd of May");
        right("We live on the 21st floor.", Lang.EN, "we live on the twenty-first floor", "we live on the 21st floor");
        right("My birthday is May 3.", Lang.EN, "my birthday is May third", "my birthday is May 3rd", "my birthday is May three");
        notRight("My birthday is on the 3rd of May.", "3rd", Lang.EN, "my birthday is on the three of May");
    }

    static void years() {
        right("Ich bin 1999 geboren.", Lang.DE, "ich bin 1999 geboren", "ich bin neunzehnhundertneunundneunzig geboren",
                "ich bin eintausendneunhundertneunundneunzig geboren", "ich bin neunzehnhundert neunundneunzig geboren");
        right("Im Jahr 2024 ziehen wir um.", Lang.DE, "im Jahr 2024 ziehen wir um", "im Jahr zweitausendvierundzwanzig ziehen wir um",
                "im Jahr zwanzig vierundzwanzig ziehen wir um");
        notRight("Ich bin 1999 geboren.", "1999", Lang.DE, "ich bin 1998 geboren");

        right("I was born in 1999.", Lang.EN, "I was born in 1999", "I was born in nineteen ninety-nine",
                "I was born in one thousand nine hundred ninety-nine");
        right("We moved in 2024.", Lang.EN, "we moved in 2024", "we moved in twenty twenty-four", "we moved in two thousand twenty-four",
                "we moved in two thousand and twenty-four");
        right("The house was built in 1905.", Lang.EN, "the house was built in nineteen oh five", "the house was built in 1905");
        right("She left in 2005.", Lang.EN, "she left in two thousand five", "she left in two thousand and five", "she left in 2005");
    }

    /** What the app cannot be sure how to say: never wrong, left out of the score (right if heard as written). */
    static void unsure() {
        Shadowing.Result r = score("Ich lerne für B2 im Kurs 3a.", "ich lerne für be zwei im Kurs drei a", Lang.DE);
        List<String> w = Stories.words("Ich lerne für B2 im Kurs 3a.");
        eq(Shadowing.SKIPPED, r.marks[w.indexOf("B2")], "B2: left out");
        eq(Shadowing.SKIPPED, r.marks[w.indexOf("3a")], "3a: left out");
        eq(100, r.percent, "the rest all right");
        r = score("Ich lerne für B2 im Kurs 3a.", "ich lerne für B2 im Kurs 3a", Lang.DE);
        eq(Shadowing.RIGHT, r.marks[w.indexOf("B2")], "B2 heard as written: right");
        // nothing heard where they stand: missed (heard another way they would be left out)
        r = score("Ich lerne für B2 im Kurs 3a.", "ich lerne für im Kurs", Lang.DE);
        eq(Shadowing.MISSED, r.marks[w.indexOf("B2")], "B2 not heard at all: missed");
        eq(Shadowing.MISSED, r.marks[w.indexOf("3a")], "3a not heard at all: missed");

        // heard another way: left out (the rest is all right); heard as written: right
        // a number in it heard by itself in words is right (as before the readings); "zu" between is extra
        sure("Das Spiel endet 2:1.", "2", Lang.DE, "das Spiel endet zwei zu eins", Shadowing.RIGHT);
        sure("Das Spiel endet 2:1.", "1", Lang.DE, "das Spiel endet zwei zu drei", Shadowing.SKIPPED);
        sure("Das Spiel endet 2:1.", "2", Lang.DE, "das Spiel endet 2:1", Shadowing.RIGHT);
        sure("Das Spiel endet 2:1.", "1", Lang.DE, "das Spiel endet 2:1", Shadowing.RIGHT);
        sure("The score was 2:1.", "1", Lang.EN, "the score was 2-1", Shadowing.RIGHT);
        sure("The score was 2:1.", "2", Lang.EN, "the score was two to one", Shadowing.RIGHT);
        sure("We moved in 2002 2014.", "2002", Lang.EN, "we moved in twenty oh two two thousand fourteen", Shadowing.RIGHT);
        right("Ich habe 65 18,76 € gezahlt.", Lang.DE, "ich habe fünfundsechzig achtzehn Euro und sechsundsiebzig Cent gezahlt");
        right("I have 11 $5.75.", Lang.EN, "I have 11 five dollars and seventy-five cents");
        sure("Room 4b is on the left.", "4b", Lang.EN, "room four b is on the left", Shadowing.SKIPPED);
        sure("Room 4b is on the left.", "4b", Lang.EN, "room 4b is on the left", Shadowing.RIGHT);
        sure("Room 4b is on the left.", "4b", Lang.EN, "room 4 b is on the left", Shadowing.RIGHT);
        sure("Ruf 030 1234 an.", "030", Lang.DE, "ruf null drei null zwölf vierunddreißig an", Shadowing.SKIPPED);
        sure("Ruf 030 1234 an.", "1234", Lang.DE, "ruf 030 1234 an", Shadowing.RIGHT);
        eq(0, score("Room 4b is on the left.", "the room is on the right", Lang.EN).percent < 100 ? 0 : 1, "the sure words still count");

        r = Shadowing.score("Room 4b is on the left.", Collections.<String>emptyList(), Lang.EN);
        eq(0, r.percent, "nothing heard: 0");
        eq(Shadowing.SKIPPED, r.marks[1], "nothing heard: the unsure word still left out");
        eq(Shadowing.MISSED, r.marks[0], "nothing heard: the others missed");
        eq(5, r.count(Shadowing.MISSED), "count");
    }

    /** Plain sentences score as before. */
    static void unchanged() {
        right("Der Zug kommt um 7 Uhr.", Lang.DE, "der Zug kommt um sieben Uhr", "der Zug kommt um 7 Uhr");
        right("Ich habe 23 Bücher.", Lang.DE, "ich habe dreiundzwanzig Bücher", "ich habe 23 Bücher");
        right("Ich habe 1 Buch.", Lang.DE, "ich habe ein Buch", "ich habe 1 Buch");
        right("I have 125 books.", Lang.EN, "I have one hundred twenty-five books", "I have 125 books");
        Shadowing.Result r = score("Ich gehe heute in die Stadt.", "ich gehe in die Stadt", Lang.DE);
        eq(Shadowing.MISSED, r.marks[2], "a word left out is missed");
        eq(83, r.percent, "5 of 6");
        r = score("Das Haus ist groß.", "das Hans ist groß", Lang.DE);
        eq(Shadowing.MISSED, r.marks[1], "a short word a sound off is another word");
        r = score("I'm going to the supermarket.", "I'm going to the supermarkets", Lang.EN);
        eq(Shadowing.CLOSE, r.marks[4], "a long word a sound off is close");
        r = score("Er hat am Montag Zeit.", "er hat am Montag Zeit", Lang.DE);
        eq(100, r.percent, "the German word am is not a time");
    }
    /** At the end of a sentence "3." is the number (the dot ends the sentence), whatever word stands before it. */
    static void sentenceEnd() {
        right("Ich wohne hier seit 2010.", Lang.DE, "ich wohne hier seit 2010", "ich wohne hier seit zweitausendzehn", "ich wohne hier seit 2010.");
        right("Ich zähle bis 3.", Lang.DE, "ich zähle bis drei", "ich zähle bis 3", "ich zähle bis 3.");
        right("Kinder ab 6.", Lang.DE, "Kinder ab sechs", "Kinder ab 6");
        right("Das Büro ist offen ab dem 3.", Lang.DE, "das Büro ist offen ab dem dritten", "das Büro ist offen ab dem 3.");
        notRight("Ich zähle bis 3.", "3", Lang.DE, "ich zähle bis vier");
    }

    /** "8.10." after "um" is a time at the end of a sentence (also a date after "ab", "bis"). */
    static void timeOrDate() {
        right("Wir treffen uns um 8.10.", Lang.DE, "wir treffen uns um 8:10", "wir treffen uns um acht Uhr zehn",
                "wir treffen uns um zehn nach acht", "wir treffen uns um 8.10.");
        right("Das Büro ist zu bis 1.10.", Lang.DE, "das Büro ist zu bis ersten Oktober", "das Büro ist zu bis 1:10");
        right("Am 3.5. bin ich weg.", Lang.DE, "am dritten Mai bin ich weg");
        notRight("Wir treffen uns um 8.10.", "8", Lang.DE, "wir treffen uns um neun Uhr zehn");
    }

    /** Many numbers heard: every way of each is still tried (no cap that drops later ones to their first way). */
    static void manyReadingsHeard() {
        right("Er hat 1 Hund und kommt am dritten Mai.", Lang.DE, "er hat 1 Hund und kommt am 3.5.");
        right("Ich kaufe 1 Brot, 1 Ei, 1 Apfel und komme um halb acht.", Lang.DE, "ich kaufe 1 Brot 1 Ei 1 Apfel und komme um 7:30");
        right("Ich kaufe ein Brot, ein Ei, einen Apfel, eine Uhr und komme um Viertel nach sieben.", Lang.DE,
                "ich kaufe 1 Brot 1 Ei 1 Apfel 1 Uhr und komme um 7:15");
    }

    /** German 1 in money and times: ein, eine, einen as it fits; both ways round. */
    static void germanOne() {
        right("Es kostet 1,50 €.", Lang.DE, "es kostet einen Euro fünfzig", "es kostet ein Euro fünfzig", "es kostet eins fünfzig", "es kostet 1,50 €");
        right("Es kostet 1,00 €.", Lang.DE, "es kostet einen Euro", "es kostet 1 €", "es kostet ein Euro");
        right("Es kostet 1 €.", Lang.DE, "es kostet einen Euro");
        right("Es ist 1:30 Uhr.", Lang.DE, "es ist ein Uhr dreißig", "es ist 1:30 Uhr", "es ist halb zwei");
        right("Wir kommen um 1:00 Uhr.", Lang.DE, "wir kommen um ein Uhr", "wir kommen um 1 Uhr", "wir kommen um 1:00 Uhr");
        right("Es kostet einen Euro fünfzig.", Lang.DE, "es kostet 1,50 €", "es kostet 1,50 Euro");
        right("Wir kommen um ein Uhr.", Lang.DE, "wir kommen um 1:00 Uhr", "wir kommen um 1 Uhr");
        notRight("Es kostet 1,50 €.", "1", Lang.DE, "es kostet zwei Euro fünfzig");
    }

    /** A reading said in part: the words heard are right, the others not. */
    static void partlyHeard() {
        Shadowing.Result r = score("Es ist 7:30 Uhr.", "es ist sieben Uhr", Lang.DE);
        List<String> w = Stories.words("Es ist 7:30 Uhr.");
        eq(Shadowing.RIGHT, r.marks[w.indexOf("Uhr")], "Uhr heard: right " + Arrays.toString(r.marks));
        eq(Shadowing.RIGHT, r.marks[w.indexOf("7")], "7 heard: right " + Arrays.toString(r.marks));
        eq(Shadowing.MISSED, r.marks[w.indexOf("30")], "30 not heard: missed " + Arrays.toString(r.marks));
        r = score("Es ist 7:30 Uhr.", "es ist halb neun", Lang.DE);
        eq(Shadowing.MISSED, r.marks[w.indexOf("7")], "another time: 7 wrong " + Arrays.toString(r.marks));
    }

    /** A word the app is not sure how to say is right or left out, never close or wrong. */
    static void unsureNeverWrong() {
        sure("Das Modell XR250 ist neu.", "XR250", Lang.DE, "das Modell XR251 ist neu", Shadowing.SKIPPED);
        sure("Das Modell XR250 ist neu.", "XR250", Lang.DE, "das Modell XR250 ist neu", Shadowing.RIGHT);
        // a number a digit off is not close
        notRight("Er kam 2010.", "2010", Lang.DE, "er kam 2011");
        Shadowing.Result r = score("Ich habe 12345 Euro.", "ich habe 12346 Euro", Lang.DE);
        eq(Shadowing.MISSED, r.marks[2], "12345 heard 12346: wrong, not close");
    }

    /** The recogniser may write an abbreviation without its dots. */
    static void abbreviationsWithoutDot() {
        right("Bob vs. Alice.", Lang.EN, "Bob vs Alice", "Bob versus Alice");
        right("Wir kaufen Brot, Milch usw.", Lang.DE, "wir kaufen Brot Milch usw");
        right("Ich mag Obst, z. B. Äpfel.", Lang.DE, "ich mag Obst zB Äpfel", "ich mag Obst z B Äpfel");
        right("Es dauert ca. zehn Minuten.", Lang.DE, "es dauert ca zehn Minuten");
        notRight("Bob vs. Alice.", "vs", Lang.EN, "Bob and Alice");
    }

    /** Nothing that can be scored: neither pass nor fail (not judged); an unsure word heard as written is judged. */
    static void nothingToScore() {
        Shadowing.Result r = score("B2.", "be zwei", Lang.DE);
        eq(Shadowing.SKIPPED, r.marks[0], "B2 left out");
        eq(false, r.judged, "only unsure words, heard another way: not judged");
        r = Shadowing.score("B2.", Collections.<String>emptyList(), Lang.DE);
        eq(0, r.percent, "only unsure words, nothing heard: 0");
        eq(false, r.judged, "only unsure words, nothing heard: not judged");
        r = score("B2.", "B2", Lang.DE);
        eq(true, r.judged, "B2 heard as written: judged");
        eq(100, r.percent, "B2 heard as written: 100");
    }

    /** "am 3." heard "am 3" (the recogniser left out the dot): right; heard "am drei": not. */
    static void ordinalHeardWithoutDot() {
        right("Er kam am 3. an.", Lang.DE, "er kam am 3 an", "er kam am dritten an", "er kam am 3. an");
        notRight("Er kam am 3. an.", "3", Lang.DE, "er kam am drei an");
        right("Ich habe am 3. Oktober Geburtstag.", Lang.DE, "ich habe am 3 Oktober Geburtstag");
    }

    /**
     * A wrong number that contains the right one is wrong: the heard number must match as a whole (22 is not 2
     * with an extra twenty, 7:35 not half past seven with an extra five). Extra plain words stay free.
     */
    static void wrongNumberContainingRight() {
        notRight("I have 2 books.", "2", Lang.EN, "I have 22 books");
        notRight("I have 2 books.", "2", Lang.EN, "I have 102 books");
        notRight("I have 2 books.", "2", Lang.EN, "I have one hundred two books");
        notRight("I have 2 books.", "2", Lang.EN, "I have twenty two books");
        notRight("I have 5 cats.", "5", Lang.EN, "I have 1005 cats");
        notRight("He is 20 years old.", "20", Lang.EN, "he is 25 years old");
        notRight("He is 20 years old.", "20", Lang.EN, "he is 120 years old");
        notRight("He has 100 books.", "100", Lang.EN, "he has 1100 books");
        notRight("My birthday is May 3.", "3", Lang.EN, "my birthday is May 23");
        notRight("It costs $3.", "3", Lang.EN, "it costs $33");
        notRight("It costs $3.50.", "3", Lang.EN, "it costs $23.50");
        notRight("It costs $3.50.", "50", Lang.EN, "it costs $3.55");
        notRight("Es kostet 3,50 €.", "50", Lang.DE, "es kostet 3,55 €");
        notRight("Only 2.5% of people know it.", "5", Lang.EN, "only 2.55% of people know it");
        notRight("Nur 3,5 % sind krank.", "5", Lang.DE, "nur 3,56 % sind krank");
        notRight("Das Kind wiegt 3,5 Kilo.", "5", Lang.DE, "das Kind wiegt 3,57 Kilo");
        notRight("Der Kurs beginnt um 7:30 Uhr.", "30", Lang.DE, "der Kurs beginnt um 7:35 Uhr");
        notRight("Der Kurs beginnt um 7:30 Uhr.", "30", Lang.DE, "der Kurs beginnt um 7:25 Uhr");
        notRight("Der Kurs beginnt um 7:30 Uhr.", "30", Lang.DE, "der Kurs beginnt um fünf nach halb acht");
        notRight("Wir treffen uns um halb acht.", "halb", Lang.DE, "wir treffen uns um 7:35");
        notRight("Wir treffen uns um halb acht.", "halb", Lang.DE, "wir treffen uns um fünf nach halb acht");
        notRight("The train leaves at 7:30.", "30", Lang.EN, "the train leaves at 7:31");
        notRight("The train leaves at 7:30.", "30", Lang.EN, "the train leaves at 7:35");
        notRight("The train leaves at 7:00.", "00", Lang.EN, "the train leaves at 7:45");
        notRight("Der Zug kommt um 7 Uhr.", "7", Lang.DE, "der Zug kommt um sieben Uhr dreißig");
        // the written words are right with a plain word more (which costs half a word, "not" a whole one)
        eq(75, score("Room 12 is free.", "room 12 is not free", Lang.EN).percent, "not said: the opposite");
        eq("[2, 2, 2, 2]", Arrays.toString(score("Room 12 is free.", "room 12 is not free", Lang.EN).marks), "the written words are right");
        right("Der Bus kommt um 8:15.", Lang.DE, "der Bus kommt um Viertel nach acht Uhr");
        right("We meet at 7.", Lang.EN, "we meet at seven o'clock");
        right("Ich habe 2 Bücher und 3 Stifte.", Lang.DE, "ich habe 2 Bücher und 3 Stifte");
    }

    /** A number word a sound off is another number (21 is not nearly 29): right or missed, never close. */
    static void numberWordsNeverClose() {
        int[][] de = {{21, 29}, {17, 7}, {107, 117}, {109, 110}, {29, 21}, {70, 17}};
        for (int[] p : de) {
            Shadowing.Result r = score("Ich habe " + p[0] + " Bücher.", "ich habe " + Numbers.words(p[1], Lang.DE) + " Bücher", Lang.DE);
            eq(Shadowing.MISSED, r.marks[2], p[0] + " heard " + Numbers.words(p[1], Lang.DE));
        }
        int[][] en = {{8, 80}, {80, 8}, {80, 1800}, {16, 60}, {14, 40}};
        for (int[] p : en) {
            Shadowing.Result r = score("I have " + p[0] + " books.", "I have " + Numbers.words(p[1], Lang.EN) + " books", Lang.EN);
            eq(Shadowing.MISSED, r.marks[2], p[0] + " heard " + Numbers.words(p[1], Lang.EN));
        }
        Shadowing.Result r = score("Wir kommen am einundzwanzigsten Mai.", "wir kommen am neunundzwanzigsten Mai", Lang.DE);
        eq(Shadowing.MISSED, r.marks[3], "an ordinal a sound off is another day");
    }

    /** Money said with Cent / cents, with or without und / and. */
    static void moneyWithCents() {
        right("Das Brot kostet 3,50 €.", Lang.DE, "das Brot kostet drei Euro fünfzig Cent", "das Brot kostet drei Euro und fünfzig Cent",
                "das Brot kostet drei Euro und fünfzig");
        right("Es kostet 2,50 €.", Lang.DE, "es kostet zwei Euro und fünfzig", "es kostet 2 Euro 50 Cent");
        right("It costs $3.50.", Lang.EN, "it costs three dollars fifty cents", "it costs 3 dollars 50 cents",
                "it costs three dollars and fifty", "it costs $3 and 50 cents");
        notRight("It costs $3.50.", "50", Lang.EN, "it costs three dollars sixty cents");
    }

    /** A sentence with nothing the app can judge (every word unsure) neither passes nor fails. */
    static void nothingToJudge() {
        Shadowing.Result r = score("B2 C1 3a.", "xyz", Lang.DE);
        eq(false, r.judged, "garbage heard for only unsure words: not judged");
        eq(0, r.percent, "not judged: no score");
        eq("[-1, -1, -1]", Arrays.toString(r.marks), "not judged: every word left out");
        r = score("B2 C1 3a.", "B2 C1 3a", Lang.DE);
        eq(true, r.judged, "heard as written: judged");
        eq(100, r.percent, "heard as written: 100");
        r = Shadowing.score("B2 C1 3a.", Arrays.asList("xyz", "B2 C1"), Lang.DE);
        eq(true, r.judged, "a guess that can be judged is preferred");
        r = score("Ich lerne für B2.", "ich lerne für be zwei", Lang.DE);
        eq(true, r.judged, "sure words: judged");
        eq(100, r.percent, "sure words right, unsure left out");
    }

    /** "o'clock" (or "Uhr") alone says no hour and no minute. */
    static void oClock() {
        Shadowing.Result r = score("It is 7:00.", "it is o'clock", Lang.EN);
        List<String> w = Stories.words("It is 7:00.");
        eq(Shadowing.MISSED, r.marks[w.indexOf("00")], "o'clock alone: 00 not right " + Arrays.toString(r.marks));
        eq(Shadowing.MISSED, r.marks[w.indexOf("7")], "o'clock alone: 7 not right");
        right("It is 7:00.", Lang.EN, "it is seven o'clock", "it is 7:00", "it is seven");
        r = score("Es ist 7:00.", "es ist Uhr", Lang.DE);
        w = Stories.words("Es ist 7:00.");
        eq(Shadowing.MISSED, r.marks[w.indexOf("00")], "Uhr alone: 00 not right " + Arrays.toString(r.marks));
        right("Es ist 7:00.", Lang.DE, "es ist sieben Uhr", "es ist 7:00");
    }

    /** The plain fallback (used if scoring fails): one mark per written word, a word heard as written right. */
    static void safeFallback() {
        Shadowing.Result r = Shadowing.plain("Das Brot kostet 3,50 €.", Arrays.asList("das brot kostet viel", "das Brot"), Lang.DE);
        eq(Stories.words("Das Brot kostet 3,50 €.").size(), r.marks.length, "fallback: one mark per word");
        eq(Shadowing.RIGHT, r.marks[1], "fallback: Brot heard");
        eq(Shadowing.MISSED, r.marks[3], "fallback: 3 not heard");
        eq("das brot kostet viel", r.heard, "fallback: the best guess");
        r = Shadowing.plain("Hallo.", null, Lang.DE);
        eq(0, r.percent, "fallback: nothing heard");
    }

    /** Scoring runs when the recogniser answers: the worst case of many readings and five guesses stays quick. */
    static void speed() {
        String s = "Am 3.5.2024 um 7:30 Uhr zahlte er 3,50 €.";
        List<String> g = Arrays.asList("am 3.5.2024 um 7:30 Uhr zahlt er 1 1 1 3,50 € 1 1", "am 3.5.2024 um 7:30 Uhr zahlt 1 er 1 1 2 3,50 €",
                "am 4.5.2024 um 8:30 Uhr zahlte er 4,50 €", "am 3.5.2023 um 7:31 Uhr zahlt er 3,51 €", "am 1 3.5.2024 1 um 7:30 Uhr 1 zahlt er 3,50 Dollar");
        Shadowing.score(s, g, Lang.DE);
        long t = System.nanoTime();
        Shadowing.Result best = null;
        for (int i = 0; i < 5; i++) best = Shadowing.score(s, g, Lang.DE);
        // the first guess and the last: all right but "zahlt" for "zahlte" (close); the last has fewer words more
        eq(g.get(4), best.heard, "worst case: the best guess found");
        eq("[1, 1, 1]", best.extra.toString(), "worst case: its words more");
        eq("[2, 2, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2]", Arrays.toString(best.marks), "worst case: its marks");
        long ms = (System.nanoTime() - t) / 5_000_000;
        System.out.println("shadowing worst case: " + ms + " ms");
        // the bound is loose so that a slow build machine does not fail it; the time is printed above
        ok(ms < 2000, "worst case well under 2 s (" + ms + ")");
        // a heard text far longer than the sentence, full of numbers: read its usual way, still scored, still quick
        StringBuilder h = new StringBuilder("am 3.5.2024 um 7:30 Uhr zahlte er 3,50 €");
        for (int i = 0; i < 150; i++) h.append(" 1 3.5.2024 7:30 1,50 €");
        t = System.nanoTime();
        Shadowing.Result r = score(s, h.toString(), Lang.DE);
        ms = (System.nanoTime() - t) / 1_000_000;
        // every written word is right; all that is said besides takes half of it
        eq(50, r.percent, "a long heard text: the sentence in it found");
        ok(!Arrays.toString(r.marks).contains("0") && !Arrays.toString(r.marks).contains("1"), "a long heard text: all words right");
        ok(ms < 2000, "a long heard text: bounded work (" + ms + " ms)");
    }

    /** The written word {@code word} gets {@code mark}, and the sentence as a whole the same score as {@code other} with {@code otherWord}. */
    static void sameMark(String sentence, String word, String other, String otherWord, Lang l, String heard, int mark) {
        Shadowing.Result r = score(sentence, heard, l), o = score(other, heard, l);
        eq(mark, r.marks[Stories.words(sentence).indexOf(word)], "\"" + word + "\" in \"" + sentence + "\" heard \"" + heard + "\" " + Arrays.toString(r.marks));
        eq(mark, o.marks[Stories.words(other).indexOf(otherWord)], "\"" + otherWord + "\" in \"" + other + "\" heard \"" + heard + "\" " + Arrays.toString(o.marks));
        eq(o.percent, r.percent, "the same score: \"" + sentence + "\" and \"" + other + "\" heard \"" + heard + "\"");
    }

    /** Only the written words listed are not right ({@code missed}); every other word is right. */
    static void onlyMissed(String sentence, Lang l, String heard, String... missed) {
        Shadowing.Result r = score(sentence, heard, l);
        List<String> w = Stories.words(sentence), m = Arrays.asList(missed);
        for (int i = 0; i < w.size(); i++)
            eq(m.contains(w.get(i)) ? Shadowing.MISSED : Shadowing.RIGHT, r.marks[i],
                    "\"" + w.get(i) + "\" in \"" + sentence + "\" heard \"" + heard + "\" " + Arrays.toString(r.marks));
    }

    /**
     * A word such as "to", "and", "nach" between two numbers does not make them one number: only "till", "or",
     * "bis" (said another way) is missed, the numbers themselves are right.
     */
    static void joinersDoNotGlue() {
        onlyMissed("I work from 8 till 9.", Lang.EN, "I work from eight to nine", "till");
        onlyMissed("Ich arbeite von 8 bis 9 Uhr.", Lang.DE, "ich arbeite von acht vor neun Uhr", "bis");
        onlyMissed("I need 2 or 3.", Lang.EN, "I need two and three", "or");
        onlyMissed("I need 2 or 3.", Lang.EN, "I need two to three", "or");
        onlyMissed("Ich brauche 2 oder 3.", Lang.DE, "ich brauche zwei nach drei", "oder");
        onlyMissed("Wait 5 minutes or 10.", Lang.EN, "wait five oh ten", "minutes", "or");
        onlyMissed("I'll be there in 2 or 3 minutes.", Lang.EN, "I'll be there in two three minutes", "or");
    }

    /** A code read letter by letter ("B two") before a number: the number after it is its own. */
    static void codesBeforeNumbers() {
        right("I passed B2 and 3 more exams.", Lang.EN, "I passed B two and three more exams", "I passed B2 and three more exams");
        right("Nimm die U2 nach 3 Stationen.", Lang.DE, "nimm die U zwei nach drei Stationen", "nimm die U2 nach drei Stationen");
        right("Take the M5 to 3 stops.", Lang.EN, "take the M five to three stops");
        right("Gate B12 to 3.", Lang.EN, "gate B twelve to three");
        right("The score was 2:1, 3 times.", Lang.EN, "the score was two one three times");
        right("Er hat B1 und die erste Prüfung.", Lang.DE, "er hat B eins und die erste Prüfung");
    }

    /** Sentences said right stay right (the list of the reviews). */
    static void stillRight() {
        right("Ich habe 2 Kinder und 3 Katzen.", Lang.DE, "ich habe zwei Kinder und drei Katzen", "ich habe 2 Kinder und 3 Katzen");
        right("Ich habe 2 oder 3 Äpfel.", Lang.DE, "ich habe zwei oder drei Äpfel");
        right("Ich habe zwei oder drei Äpfel.", Lang.DE, "ich habe zwei oder drei Äpfel");
        right("I want 1 or 2.", Lang.EN, "I want one or two");
        right("I want one or two.", Lang.EN, "I want one or two");
        right("Seite 12, Zeile 3.", Lang.DE, "Seite zwölf Zeile drei", "Seite 12 Zeile 3");
        right("Ich arbeite 7 Tage die Woche.", Lang.DE, "ich arbeite sieben Tage die Woche");
        right("Am 3. und 4. Mai.", Lang.DE, "am dritten und vierten Mai", "am 3. und 4. Mai");
        right("Between 5 and 10.", Lang.EN, "between five and ten", "between 5 and 10");
        right("I work from 9 to 5.", Lang.EN, "I work from nine to five", "I work from 9 to 5");
        right("Ich komme um 8 oder 9 Uhr.", Lang.DE, "ich komme um acht oder neun Uhr", "ich komme um 8 oder 9 Uhr");
        right("Bus 7 um 7:30.", Lang.DE, "Bus sieben um sieben Uhr dreißig", "Bus 7 um 7:30");
        right("Der Bus 7 kommt um 7:30.", Lang.DE, "der Bus sieben kommt um halb acht");
        right("Zimmer 12 im 3. Stock.", Lang.DE, "Zimmer zwölf im dritten Stock");
        right("Nummer 1.", Lang.DE, "Nummer eins");
        right("Nummer eins.", Lang.DE, "Nummer eins");
        right("Das erste Mal.", Lang.DE, "das erste Mal");
        right("Einer von beiden.", Lang.DE, "einer von beiden");
        right("Ein Mann kommt.", Lang.DE, "ein Mann kommt");
        right("One of them.", Lang.EN, "one of them");
        right("An apple.", Lang.EN, "an apple");
        right("Es ist 7:30 Uhr.", Lang.DE, "es ist halb acht");
        right("Der Bus kommt um 8:15 Uhr.", Lang.DE, "der Bus kommt um Viertel nach acht Uhr");
        right("He has 2 and a half dogs.", Lang.EN, "he has two and a half dogs");
        right("Es ist halb 8.", Lang.DE, "es ist halb acht", "es ist 7:30");
        right("It's quarter to 8.", Lang.EN, "it's quarter to eight", "it's 7:45");
        right("Um 7:30 Uhr 2 Mal.", Lang.DE, "um halb acht zwei Mal");
        right("From 7 to 7:30.", Lang.EN, "from seven to half past seven", "from 7 to 7:30");
        right("It is 7:30.", Lang.EN, "it is 7:30 7:30");
        right("Halb so viel.", Lang.DE, "halb so viel");
    }

    /** Halb, Viertel, half past, quarter to before a number make it another time: not the hour written. */
    static void leadingHalfOrQuarter() {
        notRight("Wir treffen uns um 7.", "7", Lang.DE, "wir treffen uns um halb sieben");
        notRight("Wir treffen uns um 7 Uhr.", "7", Lang.DE, "wir treffen uns um halb sieben Uhr");
        notRight("Wir treffen uns um 7 Uhr.", "7", Lang.DE, "wir treffen uns um viertel vor sieben");
        notRight("Wir treffen uns um 8:00.", "8", Lang.DE, "wir treffen uns um halb acht");
        notRight("Wir treffen uns um 8:00.", "8", Lang.DE, "wir treffen uns um Viertel nach acht");
        notRight("Wir treffen uns um 8:00.", "8", Lang.DE, "wir treffen uns um dreiviertel acht");
        notRight("We meet at 7.", "7", Lang.EN, "we meet at half past seven");
        notRight("We meet at 7.", "7", Lang.EN, "we meet at quarter to seven");
        notRight("We meet at 7:00.", "7", Lang.EN, "we meet at quarter past seven");
    }

    /** A sum written without cents, heard with a number after the currency: another sum. */
    static void moneyWithoutCentsHeardWithCents() {
        notRight("Es kostet 3 €.", "3", Lang.DE, "es kostet drei Euro fünfzig");
        notRight("Es kostet 3 €.", "3", Lang.DE, "es kostet drei Euro und fünfzig Cent");
        notRight("It costs $3.", "3", Lang.EN, "it costs three dollars fifty");
        notRight("It costs $3.", "3", Lang.EN, "it costs three dollars and fifty cents");
        // "and" with nothing after it adds nothing
        right("It costs $3.", Lang.EN, "it costs three dollars and");
        right("Es kostet 3 €.", Lang.DE, "es kostet drei Euro und");
    }

    /** A half, a compound said in two words, a minus: more than the number written. */
    static void moreThanTheNumber() {
        notRight("It takes 3 hours.", "3", Lang.EN, "it takes three and a half hours");
        notRight("Es dauert 3 Stunden.", "3", Lang.DE, "es dauert drei einhalb Stunden");
        notRight("Ich habe 2 Kinder.", "2", Lang.DE, "ich habe zwei und zwanzig Kinder");
        notRight("Ich habe 2 Kinder.", "2", Lang.DE, "ich habe zwei hundert Kinder");
        notRight("I have 2 kids.", "2", Lang.EN, "I have two hundred kids");
        notRight("Es ist 3 Grad.", "3", Lang.DE, "es ist minus drei Grad");
        notRight("It is 3 degrees.", "3", Lang.EN, "it is minus three degrees");
        notRight("I have 1 book.", "1", Lang.EN, "I have twenty one books");
        notRight("My birthday is on the 1st of May.", "1st", Lang.EN, "my birthday is on the twenty first of May");
    }

    /** A time, a sum, a decimal written: the one heard must be that one as a whole. */
    static void consumedWhole() {
        notRight("The baby weighs 2.5 kilos.", "5", Lang.EN, "the baby weighs two point five five kilos");
        notRight("Das Kind wiegt 2,5 Kilo.", "5", Lang.DE, "das Kind wiegt zwei Komma fünf fünf Kilo");
        notRight("It costs $3.50.", "50", Lang.EN, "it costs three dollars fifty five");
        notRight("It costs $3.50.", "50", Lang.EN, "it costs three fifty five");
        notRight("Der Kurs beginnt um 7:30 Uhr.", "30", Lang.DE, "der Kurs beginnt um sieben Uhr fünfunddreißig");
        right("Das Brot kostet 3,50 €.", Lang.DE, "das Brot kostet 3 € 50");
    }

    /** More ways to say a number: hundert, a hundred, a dollar, ein Meter achtzig, digits for number words. */
    static void newReadings() {
        right("Er hat 1000 Euro.", Lang.DE, "er hat tausend Euro", "er hat eintausend Euro", "er hat 1000 Euro");
        right("Ich habe 105 Bücher.", Lang.DE, "ich habe hundertfünf Bücher", "ich habe einhundertfünf Bücher");
        right("I have 102 books.", Lang.EN, "I have a hundred and two books", "I have one hundred and two books", "I have a hundred two books");
        right("He has 1000 dollars.", Lang.EN, "he has a thousand dollars", "he has one thousand dollars");
        right("Er ist 1,80 m groß.", Lang.DE, "er ist ein Meter achtzig groß", "er ist eins achtzig groß", "er ist 1,80 m groß");
        right("I'm 1.80 m tall.", Lang.EN, "I'm one eighty tall", "I'm one meter eighty tall", "I'm 1.80 m tall");
        right("It costs $1.50.", Lang.EN, "it costs a dollar fifty", "it costs one dollar fifty");
        right("It costs $1.", Lang.EN, "it costs a dollar");
        right("Eins, zwei, drei, los!", Lang.DE, "1 2 3 los", "eins zwei drei los");
        notRight("Er hat 1000 Euro.", "1000", Lang.DE, "er hat zehntausend Euro");
        notRight("I have 102 books.", "102", Lang.EN, "I have a hundred and three books");
        notRight("Er ist 1,80 m groß.", "80", Lang.DE, "er ist ein Meter siebzig groß");
    }

    /**
     * Never close only for a number heard as another number. The same number with another ending is close, and
     * a word that is no number in the sentence is close as any word ("achten" the verb, "seconds", "Tausende").
     */
    static void closeOnlyForAnotherNumber() {
        sure2("Wir achten auf die Kinder.", "achten", Lang.DE, "wir achtet auf die Kinder", Shadowing.CLOSE);
        sure2("Wait a second.", "second", Lang.EN, "wait a seconds", Shadowing.CLOSE);
        sure2("Tausende Menschen.", "Tausende", Lang.DE, "tausend Menschen", Shadowing.CLOSE);
        sure2("Hundreds of people.", "Hundreds", Lang.EN, "hundred of people", Shadowing.CLOSE);
        sure2("Erste Hilfe.", "Erste", Lang.DE, "ersten Hilfe", Shadowing.CLOSE);
        sure2("Der erste Tag.", "erste", Lang.DE, "der erster Tag", Shadowing.CLOSE);
        sameMark("Am 3. Mai.", "3", "Am dritten Mai.", "dritten", Lang.DE, "am dritte Mai", Shadowing.CLOSE);
        sure2("Am 3. Mai.", "3", Lang.DE, "am dreizehnten Mai", Shadowing.MISSED);
        sure2("Am dritten Mai.", "dritten", Lang.DE, "am dreizehnten Mai", Shadowing.MISSED);
    }

    /** The written word {@code word} gets {@code mark}; the others are right. */
    static void sure2(String sentence, String word, Lang l, String heard, int mark) {
        Shadowing.Result r = score(sentence, heard, l);
        List<String> w = Stories.words(sentence);
        for (int i = 0; i < w.size(); i++)
            eq(w.get(i).equals(word) ? mark : Shadowing.RIGHT, r.marks[i],
                    "\"" + w.get(i) + "\" in \"" + sentence + "\" heard \"" + heard + "\" " + Arrays.toString(r.marks));
    }

    /** A number said twice costs nothing. */
    static void repeatedNumber() {
        right("Ich habe 2 Kinder.", Lang.DE, "ich habe zwei zwei Kinder");
        right("I have 2 cats.", Lang.EN, "I have 2 2 cats", "I have two cats two");
        right("I have 3 cats.", Lang.EN, "I have three three cats");
    }

    /** x.5 said "x and a half", "zweieinhalb", "anderthalb"; a whole number said so is still another number. */
    static void andAHalf() {
        right("I need 2.5 hours.", Lang.EN, "I need two and a half hours", "I need 2 and a half hours", "I need 2 and 1/2 hours", "I need 2.5 hours");
        right("The drive takes 1.5 hours.", Lang.EN, "the drive takes one and a half hours", "the drive takes an hour and a half",
                "the drive takes 1 and a half hours", "the drive takes 1.5 hours");
        right("He is 3.5 years old.", Lang.EN, "he is three and a half years old");
        right("It weighs 2.5 pounds.", Lang.EN, "it weighs two and a half pounds");
        right("Add 1.5 cups of flour.", Lang.EN, "add 1 1/2 cups of flour", "add one and a half cups of flour");
        right("I waited two and a half hours.", Lang.EN, "I waited 2.5 hours", "I waited two and a half hours");
        right("Ich brauche 2,5 Stunden.", Lang.DE, "ich brauche zweieinhalb Stunden", "ich brauche zwei einhalb Stunden",
                "ich brauche zwei Komma fünf Stunden", "ich brauche 2 1/2 Stunden");
        right("Es dauert 1,5 Stunden.", Lang.DE, "es dauert anderthalb Stunden", "es dauert eineinhalb Stunden", "es dauert 1,5 Stunden");
        right("Ich habe 2,5 Stunden gewartet.", Lang.DE, "ich habe 2 einhalb Stunden gewartet");
        notRight("It takes 3 hours.", "3", Lang.EN, "it takes three and a half hours");
        notRight("It takes 3 hours.", "3", Lang.EN, "it takes 3 1/2 hours");
        notRight("Es dauert 3 Stunden.", "3", Lang.DE, "es dauert drei einhalb Stunden");
        notRight("Es dauert 3 Stunden.", "3", Lang.DE, "es dauert dreieinhalb Stunden");
        notRight("I need 2.5 hours.", "2", Lang.EN, "I need three and a half hours");
        notRight("The drive takes 1.5 hours.", "1", Lang.EN, "the drive takes two hours and a half");
        notRight("Es dauert 1,5 Stunden.", "1", Lang.DE, "es dauert zweieinhalb Stunden");
        // the hour said wrong in "an hour and a half" is the hour, not the number
        Shadowing.Result r = score("The drive takes 1.5 hours.", "the drive takes 1.5 days", Lang.EN);
        List<String> w = Stories.words("The drive takes 1.5 hours.");
        eq(Shadowing.RIGHT, r.marks[w.indexOf("1")], "1.5 right, hours wrong: 1 right " + Arrays.toString(r.marks));
        eq(Shadowing.MISSED, r.marks[w.indexOf("hours")], "1.5 right, hours wrong: hours missed " + Arrays.toString(r.marks));
    }

    /** The recogniser is en-US: "a quarter after eight", "twenty after seven", "ten of eight", "quarter till nine". */
    static void usClock() {
        right("It is 8:15.", Lang.EN, "it is a quarter after 8", "it is quarter after eight", "it is a quarter past eight");
        right("It is 7:20.", Lang.EN, "it is twenty after seven", "it is twenty past seven");
        right("It is 8:45.", Lang.EN, "it is a quarter of nine", "it is quarter till nine", "it is a quarter to nine");
        right("It is 7:50.", Lang.EN, "it is ten of eight", "it is ten till eight", "it is ten to eight");
        right("The class starts at 7:20 today.", Lang.EN, "the class starts at 20 after 7 today");
        notRight("It is 8:15.", "8", Lang.EN, "it is a quarter after nine");
        notRight("It is 7:50.", "7", Lang.EN, "it is ten of seven");
        notRight("It is 7:20.", "7", Lang.EN, "it is twenty after eight");
        notRight("We meet at 8.", "8", Lang.EN, "we meet at a quarter after eight");
        notRight("We meet at 9.", "9", Lang.EN, "we meet at a quarter of nine");
        notRight("We meet at 9.", "9", Lang.EN, "we meet at quarter till nine");
    }

    /**
     * A number written alone, heard with another number right after it (minutes, a decimal, a fraction, the ones
     * of a number said apart): another number, also where nothing is written as a time.
     */
    static void extraNumberWithoutTime() {
        notRight("We meet at 7.", "7", Lang.EN, "we meet at seven thirty");
        notRight("We meet at 7.", "7", Lang.EN, "we meet at seven fifteen");
        notRight("We meet at 7 tomorrow.", "7", Lang.EN, "we meet at 7 30 tomorrow");
        notRight("We meet at 7 pm.", "7", Lang.EN, "we meet at seven thirty pm");
        notRight("We meet at seven.", "seven", Lang.EN, "we meet at seven thirty");
        notRight("Wir treffen uns um 7.", "7", Lang.DE, "wir treffen uns um sieben dreißig");
        notRight("Zimmer 12 ist frei.", "12", Lang.DE, "Zimmer zwölf zwanzig ist frei");
        notRight("Room 12 is free.", "12", Lang.EN, "room twelve oh five is free");
        notRight("Ich habe 20 Kinder.", "20", Lang.DE, "ich habe zwanzig fünf Kinder");
        notRight("I have 25 kids.", "25", Lang.EN, "I have twenty and five kids");
        notRight("I have 25 kids.", "25", Lang.EN, "I have 2 5 kids");
        notRight("Ich habe 25 Kinder.", "25", Lang.DE, "ich habe 2 5 Kinder");
        notRight("I have 2 kids.", "2", Lang.EN, "I have two point five kids");
        notRight("Ich habe 2 Kinder.", "2", Lang.DE, "ich habe 2 1/2 Kinder");
        notRight("I have 7 kids.", "7", Lang.EN, "I have seven eight kids");
        // numbers side by side that are each written stay right; a number said twice costs nothing
        right("Seite 12, Zeile 3.", Lang.DE, "Seite zwölf Zeile drei", "Seite 12 Zeile 3");
        right("Ich habe 2 Kinder und 3 Katzen.", Lang.DE, "ich habe zwei Kinder und drei Katzen");
        right("Ich habe zwei oder drei Äpfel.", Lang.DE, "ich habe zwei oder drei Äpfel");
        right("Am 3. und 4. Mai.", Lang.DE, "am dritten und vierten Mai");
        right("Bus 7 um 7:30.", Lang.DE, "Bus sieben um sieben Uhr dreißig", "Bus 7 um 7:30");
        right("I work from 9 to 5.", Lang.EN, "I work from nine to five");
        right("Between 5 and 10.", Lang.EN, "between five and ten");
        right("I passed B2 and 3 more exams.", Lang.EN, "I passed B two and three more exams");
        right("Nimm die U2 nach 3 Stationen.", Lang.DE, "nimm die U zwei nach drei Stationen");
        right("The score was 2:1, 3 times.", Lang.EN, "the score was two one three times");
        right("I have 2 kids.", Lang.EN, "I have 2 2 kids", "I have two two kids");
        right("Eins, zwei, drei, los!", Lang.DE, "1 2 3 los", "eins zwei drei los");
        right("I need 20 and 5.", Lang.EN, "I need twenty and five");
        right("I have 25 kids.", Lang.EN, "I have twenty five kids", "I have twenty-five kids", "I have 25 kids");
        right("Ich habe 25 Kinder.", Lang.DE, "ich habe fünfundzwanzig Kinder", "ich habe 25 Kinder");
        right("He was born in 1990.", Lang.EN, "he was born in nineteen ninety", "he was born in 1990");
        right("He was born on May 3, 1990.", Lang.EN, "he was born on May third nineteen ninety", "he was born on May 3rd 1990");
        right("It is 7:30.", Lang.EN, "it is 7:30 7:30", "it is seven thirty");
        right("I'll be there in 2 or 3 minutes.", Lang.EN, "I'll be there in 2 or 3 minutes");
        onlyMissed("I'll be there in 2 or 3 minutes.", Lang.EN, "I'll be there in two three minutes", "or");
    }

    /**
     * A word the app is not sure how to say, with nothing heard where it stands, is missed: left out only when
     * something heard there may be it said another way. Digits heard for digits written must be the same digits.
     */
    static void unsureNotHeard() {
        notRight("Call 555-1234.", "555-1234", Lang.EN, "call");
        notRight("It is -5 degrees.", "5", Lang.EN, "it is degrees");
        notRight("My number is 555-1234.", "555-1234", Lang.EN, "my number is");
        notRight("My number is 555-1234.", "555-1234", Lang.EN, "my number is 555-1243");
        notRight("Die Vorwahl ist +49.", "49", Lang.DE, "die Vorwahl ist plus 43");
        // the other way round: one of the two is not where it was heard
        ok(score("Das Spiel endete 2:1.", "das Spiel endete eins zu zwei", Lang.DE).percent < 100, "2:1 heard \"eins zu zwei\": not all right");
        notRight("The game ended 2:1.", "1", Lang.EN, "the game ended 2:2");
        right("My number is 555-1234.", Lang.EN, "my number is 555-1234", "my number is 555 1234");
        sure("My number is 555-1234.", "555-1234", Lang.EN, "my number is 555 one two three four", Shadowing.SKIPPED);
        sure("Ich lerne für B2.", "B2", Lang.DE, "ich lerne für be zwei", Shadowing.SKIPPED);
        sure("It is -5 degrees.", "5", Lang.EN, "it is minus five degrees", Shadowing.SKIPPED);
        sure("Das Spiel endet 2:1.", "1", Lang.DE, "das Spiel endet zwei zu drei", Shadowing.SKIPPED);
    }

    /** Smaller readings: 12,5 € for 12,50 €, "two point oh", "one thousand and five hundred", "123" counted. */
    static void minorReadings() {
        right("Das Buch kostet 12,50 Euro.", Lang.DE, "das Buch kostet 12,5 €", "das Buch kostet 12,50 €");
        right("Version 2.0 is out.", Lang.EN, "version two point oh is out", "version two point zero is out");
        right("The book costs $1,500.", Lang.EN, "the book costs one thousand and five hundred dollars", "the book costs fifteen hundred dollars");
        right("One, two, three, go!", Lang.EN, "123 go", "one two three go");
        notRight("Das Buch kostet 12,50 Euro.", "50", Lang.DE, "das Buch kostet 12,6 €");
        notRight("I want 1 or 2.", "1", Lang.EN, "I want 12");
    }

    /** The en-US recogniser writes "it's", "don't": the same as the two words, and the other way round. */
    static void contractions() {
        right("It is cold.", Lang.EN, "it's cold", "it is cold");
        right("It's cold.", Lang.EN, "it is cold", "it's cold", "it’s cold");
        right("I am tired and I do not know.", Lang.EN, "I'm tired and I don't know");
        right("We are late, they are not.", Lang.EN, "we're late they aren't");
        right("I will go, I have been, I would say.", Lang.EN, "I'll go I've been I'd say");
        right("Let us go, you can not stay.", Lang.EN, "let's go you can't stay");
        right("He won't come.", Lang.EN, "he will not come", "he won't come");
        right("That is it, there is more, she is here, he is not.", Lang.EN, "that's it there's more she's here he isn't");
        right("You are here.", Lang.EN, "you're here");
        notRight("It is cold.", "is", Lang.EN, "it was cold");
        notRight("We are here.", "are", Lang.EN, "we were here");
    }

    /**
     * The progress page (ShadowingActivity): a screen saved on Android 8 (state saved before onStop) holds the
     * sentence counted, and a try scored after the learner left with Home counts too.
     */
    static void activityCounts() {
        String code;
        try {
            code = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                    "app/src/main/java/io/github/samaliyan/trilingo/ShadowingActivity.java")), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            ok(false, "ShadowingActivity.java readable: " + e);
            return;
        }
        String save = code.substring(code.indexOf("protected void onSaveInstanceState"), code.indexOf("protected void onStop"));
        int rec = save.indexOf("record()"), put = save.indexOf("putIntArray(\"recorded\"");
        ok(rec >= 0 && put > rec && save.contains("isChangingConfigurations()") && save.contains("!listening"),
                "onSaveInstanceState counts the sentence (not when turned or listening) before saving what counts");
        String scored = code.substring(code.indexOf("private void scored("), code.indexOf("private void next()"));
        ok(scored.contains("if (stopped) record(at)"), "a try scored after Home (the screen stopped) counts its sentence");
        ok(scored.contains("|| stopped) record(sentence)"), "an older try scored after Home counts its sentence too");
        ok(code.contains("stopped = true") && code.contains("stopped = false"), "stopped set in onStop, cleared in onStart");
    }
}
