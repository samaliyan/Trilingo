package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;

/**
 * "Listen and write" ({@link Dictation}): pairs of what was said and what was typed with the grade a teacher gives.
 * Another word, another form of it and a word too many or too few are wrong; a slip in a longer word, a letter's
 * dots, a capital, digits, the full form for the short one are almost right; both British and American are right.
 */
public final class DictationTest {
    static int checks, failures;

    static void ok(boolean c, String what) {
        checks++;
        if (c) return;
        failures++;
        System.out.println("FAIL " + what);
    }

    static final String A = "app/src/main/assets/";

    /** Language, what was said, what was typed, the grade (Right, Almost, Wrong) and why it is only almost right. */
    static final String[] PAIRS = {
            // other words and forms: wrong
            "D|Das ist kein Auto.|Das ist ein Auto|W",
            "D|Das ist mein Auto.|Das ist dein Auto|W",
            "D|Das ist mein Auto.|Das ist sein Auto|W",
            "D|Ich habe keine Zeit.|Ich habe eine Zeit|W",
            "D|Ich habe eine Zeit.|Ich habe keine Zeit|W",
            "D|Ich komme aus dem Iran.|Ich komme aus den Iran|W",
            "D|Ich habe eine Schwester.|Ich habe ein Schwester|W",
            "D|Ich habe einen Bruder.|Ich habe eine Bruder|W",
            "D|Ich habe einen Bruder.|Ich habe einem Bruder|W",
            "D|Er ist müde.|Er isst müde|W",
            "D|Er isst ein Brot.|Er ist ein Brot|W",
            "D|Ich weiß, dass du kommst.|Ich weiß, das du kommst|W",
            "D|Das ist gut.|Dass ist gut|W",
            "D|Seid ihr zu Hause?|Seit ihr zu Hause|W",
            "D|Ich wohne seit einem Jahr hier.|Ich wohne seid einem Jahr hier|W",
            "D|Wir sehen den Mann.|Wir sehen denn Mann|W",
            "D|Es ist schon spät.|Es ist schön spät|W",
            "D|Er hatte kein Geld.|Er hätte kein Geld|W",
            "D|Ich möchte ihn nicht.|Ich mochte ihn nicht|W",
            "D|Ich kann Deutsch.|Ich kenn Deutsch|W",
            "D|Ich kann Deutsch.|Ich kenne Deutsch|W",
            "D|Ich gehe in die Kirche.|Ich gehe in die Kirsche|W",
            "D|Der Tisch ist neu.|Der Fisch ist neu|W",
            "D|Wir fahren im Juni nach Köln.|Wir fahren im Juli nach Köln|W",
            "D|Er arbeitet heute.|Er arbeitete heute|W",
            "D|Du arbeitest viel.|Du arbeitet viel|W",
            "D|Ich arbeite viel.|Ich arbeiten viel|W",
            "D|Sie wohnt in Berlin.|Sie wohnst in Berlin|W",
            "D|Der große Hund schläft.|Der großen Hund schläft|W",
            "D|Ich sehe den großen Hund.|Ich sehe den großer Hund|W",
            "D|Das ist ein schwieriger Weg.|Das ist ein schwierigen Weg|W",
            "D|Mit freundlichen Grüßen|Mit freundlicher Grüßen|W",
            "D|Er gibt ihm das Buch.|Er gibt ihn das Buch|W",
            "D|Ich sehe ihn.|Ich sehe ihm|W",
            "D|Wir sind im Garten.|Wir sind in Garten|W",
            "D|Er geht in den Park.|Er geht in dem Park|W",
            "D|Die Kinder spielen.|Die Kinder spielten|W",
            "D|Sie hat zwei Kinder.|Sie hat zwei Kinde|W",
            "D|Wir kaufen das Haus.|Wir kaufen das Maus|W",
            "D|Ich habe Hunger.|Ich hatte Hunger|W",
            "D|Ich habe Hunger.|Ich haben Hunger|W",
            "D|Sie kommt aus Polen.|Sie kommen aus Polen|W",
            "D|Das Kleid ist rot.|Das Kleid ist tot|W",
            "D|Ihre Mutter ist krank.|Eure Mutter ist krank|W",
            "D|Er liest die Zeitung.|Er lest die Zeitung|W",
            "D|Wir müssen gehen.|Wir mussten gehen|W",
            "D|Ich fahre mit dem Rad.|Ich fahre mit dem Rat|W",
            "D|Er liegt im Bett.|Er lügt im Bett|W",
            "D|Ich nehme den Bus.|Ich nehme dem Bus|W",
            "D|Wir treffen unsere Freunde.|Wir treffen unseren Freunde|W",
            // a word too many or too few
            "D|Ich mag das.|Ich mag das nicht|W",
            "D|Ich mag das nicht.|Ich mag das|W",
            "D|Er kommt heute nicht.|Er kommt nicht|W",
            "D|Er kommt heute.|Er kommt heute nicht|W",
            "D|Ich gehe ins Kino.|Ich gehe in das große Kino|W",
            "D|Ich bin krank.|Ich krank|W",
            "D|Das ist gut.|Das ist sehr gut|W",
            "D|Ich gehe heute Abend ins Kino.|Heute Abend gehe ich ins Kino|W",
            "D|Wir haben keine Kinder.|Wir haben Kinder|W",
            "D|Wo wohnst du?|Wo du wohnst|W",
            "D|Guten Morgen!|Guten Abend|W",
            "D|Ich heiße Anna.|Ich bin Anna|W",
            "D|Ich brauche fünf Eier.|Ich brauche 6 Eier|W",
            "D|Ich brauche fünfzehn Eier.|Ich brauche 50 Eier|W",
            "D|Er kommt am dritten Mai.|Er kommt am 13. Mai|W",
            "D|Ich habe nichts.|Ich habe nicht|W",
            "D|Ich verstehe nicht.|Ich verstehe nichts|W",
            // single German words
            "D|der Tisch|den Tisch|W",
            "D|der Tisch|der Fisch|W",
            "D|der Tisch|das Tisch|W",
            "D|die Kirche|die Kirsche|W",
            "D|das Mädchen|die Mädchen|W",
            "D|die Stadt|die Statt|W",
            "D|zahlen|zählen|W",
            "D|fahren|faren|A|t",
            "D|fahren|fahrn|A|t",
            "D|der Hund|der Hunt|W",
            "D|die Wohnung|die Wonung|A|t",
            "D|die Wohnung|die Wohnugn|A|t",
            "D|die Wohnung|der Wohnung|W",
            "D|die Straße|die Strasse|A|u",
            "D|die Tür|die Tuer|A|u",
            "D|die Tür|die Tur|A|u",
            "D|das Mädchen|das Madchen|A|u",
            "D|das Mädchen|das Mädchen.|R",
            "D|der Tisch|der tisch|A|c",
            "D|der Tisch|Der Tisch|A|c",
            "D|die E-Mail-Adresse|die Email Adresse|A|s",
            "D|die E-Mail-Adresse|die E-Mail Adresse|A|s",
            "D|die E-Mail|die Email|A|s",
            "D|die S-Bahn|die U-Bahn|W",
            "D|zwanzig|20|A|n",
            "D|zwanzig|21|W",
            "D|schwierig|schwirig|A|t",
            "D|schwierig|schwireig|A|t",
            "D|Entschuldigung|Entschuldigun|A|t",
            "D|Entschuldigung|Entschludigung|A|t",
            "D|Entschuldigung|Entschuldgung|A|t",
            "D|Entschuldigung|Entschudigun|W",
            "D|vielleicht|vieleicht|A|t",
            "D|selbstständig|selbständig|R",
            "D|der Delfin|der Delphin|R",
            "D|dass|daß|A|o",
            "D|der Tipp|der Tip|A|o",
            "D|weiß|weiss|A|u",
            // a slip in a longer word of a sentence
            "D|Ich gehe in die Wohnung.|Ich gehe in die Wonung|A|t",
            "D|Ich gehe in die Wohnung.|Ich gehe in die Wohnugn|A|t",
            "D|Entschuldigung, wo ist der Bahnhof?|Entschuldigung wo ist der Bahnhoff|A|t",
            "D|Wir haben viel Arbeit.|Wir haben viel Arbiet|A|t",
            "D|Ich komme vielleicht morgen.|Ich komme vieleicht morgen|A|t",
            "D|Meine Kollegin heißt Petra.|Meine Kolegin heißt Petra|A|t",
            "D|Das Wetter ist heute schrecklich.|Das Wetter ist heute schreklich|A|t",
            "D|Ich trinke gern Kaffee.|Ich trinke gern Kafee|A|t",
            "D|Die Rechnung, bitte.|Die Rechnug bitte|A|t",
            "D|Er arbeitet im Krankenhaus.|Er arbeitet im Krankenhaaus|A|t",
            "D|Ich habe einen Termin beim Zahnarzt.|Ich habe einen Termin beim Zanarzt|A|t",
            "D|Ich habe einen Termin beim Zahnarzt.|Ich habe einen Termn beim Zanarzt|W",
            "D|Mein Nachbar ist freundlich.|Mein Nachbar ist freuntlich|A|t",
            "D|Wir gehen morgen schwimmen.|Wir gehen morgen schwimen|A|t",
            // spelling: umlauts, ß, capitals, old spelling, spaces
            "D|Ich komme aus dem Iran.|ich komme aus dem iran|A|c",
            "D|Ich brauche Hilfe.|Ich brauche hilfe|A|c",
            "D|Ich gehe heute Abend ins Kino.|Ich gehe heute abend ins Kino|A|c",
            "D|Ich heiße Anna.|Ich heisse Anna|A|u",
            "D|Schöne Grüße aus Köln!|Schoene Gruesse aus Koeln|A|u",
            "D|Schöne Grüße aus Köln!|Schone Grusse aus Koln|A|u",
            "D|Ich bin müde.|Ich bin mude|A|u",
            "D|Das ist für dich.|Das ist fur dich|A|u",
            "D|Wir hören Musik.|Wir horen Musik|A|u",
            "D|Ich weiß, dass du kommst.|Ich weiß, daß du kommst|A|o",
            "D|Ich muss gehen.|Ich muß gehen|A|o",
            "D|Ich bleibe zu Hause.|Ich bleibe zuhause|R",
            "D|Ich gehe nach Hause.|Ich gehe nachhause|R",
            "D|Ich möchte dich kennenlernen.|Ich möchte dich kennen lernen|R",
            "D|Wir spielen Fußball.|Wir spielen Fuß Ball|A|s",
            "D|Meine E-Mail-Adresse ist neu.|Meine Email Adresse ist neu|A|s",
            "D|Wo ist die Bushaltestelle?|Wo ist die Bus Haltestelle|A|s",
            "D|Wie geht's dir?|Wie gehts dir|R",
            "D|Wie geht's dir?|Wie geht es dir|A|h",
            "D|Wie geht es dir?|Wie geht's dir|A|h",
            "D|Wie geht es dir?|Wie gehts dir|A|h",
            "D|Ich gehe ins Kino.|Ich gehe in das Kino|A|h",
            "D|Wir sind im Park.|Wir sind in dem Park|A|h",
            "D|Das ist okay.|Das ist ok|R",
            "D|Das ist OK.|Das ist okay|R",
            "D|Ich heiße Sara.|Ich heiße Sarah|A|t",
            "D|Ich heiße Sara.|Ich heiße Sahra|A|t",
            "D|Mina ruft an.|Minna ruft an|A|t",
            "D|Nein, ich habe keine Zeit.|Nein ich habe keine Zeit|R",
            "D|„Kann ich helfen?“, fragt Tom.|Kann ich helfen fragt Tom|R",
            // numbers
            "D|Ich brauche fünf Eier.|Ich brauche 5 Eier|A|n",
            "D|Das kostet zwanzig Euro.|Das kostet 20 Euro|A|n",
            "D|Das kostet zwanzig Euro.|Das kostet 20 €|A|n",
            "D|Das kostet zwanzig Euro.|Das kostet 20€|A|n",
            "D|Er kommt um 8 Uhr.|Er kommt um acht Uhr|R",
            "D|Ich bin 32 Jahre alt.|Ich bin zweiunddreißig Jahre alt|R",
            "D|Ich bin 32 Jahre alt.|Ich bin dreiundzwanzig Jahre alt|W",
            "D|Ich habe einen Bruder.|Ich habe 1 Bruder|A|n",
            "D|Er kommt am dritten Mai.|Er kommt am 3. Mai|A|n",
            "D|Er kommt am dritten Mai.|Er kommt am 3 Mai|A|n",
            "D|Das kostet hundert Euro.|Das kostet 100 Euro|A|n",
            "D|Das kostet zwanzigtausend Euro.|Das kostet 20.000 Euro|A|n",
            "D|Ich bin 1999 geboren.|Ich bin neunzehnhundertneunundneunzig geboren|R",
            "D|Zehn Prozent sind krank.|10 % sind krank|A|n",
            // English: other words and forms
            "E|She lives in Berlin.|She live in Berlin|W",
            "E|He lives here.|He live here|W",
            "E|I live here.|I lives here|W",
            "E|She has a cat.|She had a cat|W",
            "E|He is not here.|He is now here|W",
            "E|He is now here.|He is not here|W",
            "E|I can't swim.|I can swim|W",
            "E|I can swim.|I can't swim|W",
            "E|I have two cats.|I have to cats|W",
            "E|I have to go.|I have two go|W",
            "E|Their car is red.|There car is red|W",
            "E|I know him.|I now him|W",
            "E|This is my house.|This is my horse|W",
            "E|I want a cat.|I want the cat|W",
            "E|I want a cat.|I want cat|W",
            "E|He walked home.|He walks home|W",
            "E|We were late.|We where late|W",
            "E|She is in the kitchen.|She is in the chicken|W",
            "E|It is a ship.|It is a sheep|W",
            "E|I like this place.|I like these place|W",
            "E|These are my keys.|This are my keys|W",
            "E|He works hard.|He worked hard|W",
            "E|The books are new.|The book are new|W",
            "E|I bought bread.|I brought bread|W",
            "E|Can I pay by card?|Can I play by card|W",
            "E|I am going home.|I am not going home|W",
            "E|It is raining.|It is not raining|W",
            "E|I will call you.|I will call you tomorrow|W",
            "E|I think so.|I sink so|W",
            "E|She speaks quietly.|She speaks quickly|W",
            "E|It is quite cold.|It is quiet cold|W",
            "E|dessert|desert|W",
            "E|meat|meet|W",
            "E|four|for|W",
            "E|walk|work|W",
            "E|She paid fifteen pounds.|She paid 50 pounds|W",
            // English spelling
            "E|My favourite colour is grey.|My favorite color is gray|R",
            "E|colour|color|R",
            "E|neighbour|neighbor|R",
            "E|travelling|traveling|R",
            "E|centre|center|R",
            "E|realise|realize|R",
            "E|programme|program|R",
            "E|He filled the form.|He filed the form|W",
            "E|I live in the town centre.|I live in the town center|R",
            "E|We cancelled the meeting.|We canceled the meeting|R",
            "E|My neighbours are nice.|My neighbors are nice|R",
            "E|I'm from Iran.|I am from Iran|A|h",
            "E|I am from Iran.|I'm from Iran|A|h",
            "E|I don't know.|I dont know|A|p",
            "E|I don't know.|I do not know|A|h",
            "E|don't|dont|A|p",
            "E|I can't come.|I cannot come|A|h",
            "E|It's cold today.|Its cold today|A|p",
            "E|They're here.|They are here|A|h",
            "E|What's your name?|What is your name|A|h",
            "E|We'll see.|We will see|A|h",
            "E|I have two cats.|I have 2 cats|A|n",
            "E|She is twenty-one.|She is 21|A|n",
            "E|She is twenty-one.|She is twenty one|A|s",
            "E|It costs five pounds.|It costs £5|A|n",
            "E|It costs £5.|It costs 5 pounds|R",
            "E|It costs £5.|It costs five pounds|R",
            "E|It is on the third floor.|It is on the 3rd floor|A|n",
            "E|I was born in 1999.|I was born in nineteen ninety-nine|R",
            "E|I live in London.|i live in london|A|c",
            "E|I am tired.|i am tired|R",
            "E|Open the window, please.|open the window please|R",
            "E|beautiful|beatiful|A|t",
            "E|receive|recieve|A|t",
            "E|to receive|to recieve|A|t",
            "E|believe|beleive|A|t",
            "E|friend|freind|A|t",
            "E|address|adress|A|t",
            "E|tomorrow|tommorow|W",
            "E|tomorrow|tommorrow|A|t",
            "E|I will see my friend.|I will see my freind|A|t",
            "E|I didn't receive your email.|I didn't recieve your email|A|t",
            "E|I didn't receive your email.|I didn't receive your e-mail|R",
            "E|Please write your address here.|Please write your adress here|A|t",
            "E|The weather is beautiful.|The weather is beatiful|A|t",
            "E|The weather is beautiful.|The wether is beatiful|W",
            "E|It was a lot of money.|It was alot of money|A|s",
            "E|Is everything okay?|Is everything ok|R",
            "E|Is everything all right?|Is everything alright|R",
            "E|There is no one here.|There is no-one here|R",
            "E|My name is Anna.|My name is Ana|A|t",
            "E|Tom is my brother.|Tim is my brother|W",
            // a letter doubled or not is a slip, but not when it makes a word
            "D|Können Sie mir bitte helfen?|Können Sie mir bite helfen|A|t",
            "D|Du musst mehr lernen.|Du must mehr lernen|A|t",
            "D|Er hatte Hunger.|Er hattte Hunger|A|t",
            "D|Sie sagte nichts.|Sie sagtte nichts|A|t",
            "D|Wir fahren nach München.|Wir fahren nach Müncheen|A|t",
            "D|Ich liege im Bett.|Ich liege im Bet|A|t",
            "D|Ich bitte dich.|Ich biete dich|W",
            "D|Wir kommen bald.|Wir komen bald|A|t",
            "D|Sie hatte Hunger.|Sie hate Hunger|A|t",
            "D|Ich weiß, wen du meinst.|Ich weiß wenn du meinst|W",
            "D|Die Miete ist hoch.|Die Mitte ist hoch|W",
            "E|I will see you later.|I will see you latter|W",
            "E|We had dinner.|We had diner|W",
            // times and sums in digits
            "D|Mina kommt um neun Uhr.|Mina kommt um 9:00 Uhr|A|n",
            "D|Der Zug fährt um halb neun ab.|Der Zug fährt um 8:30 ab|A|n",
            "D|Der Zug fährt um halb neun ab.|Der Zug fährt um 9:30 ab|W",
            "D|Es ist Viertel nach acht.|Es ist 8:15|A|n",
            "D|Er bezahlt zwei Euro zwanzig.|Er bezahlt 2,20 €|A|n",
            "D|Er bezahlt zwei Euro zwanzig.|Er bezahlt 2,30 €|W",
            "D|Es kostet 12,50 Euro.|Es kostet zwölf Euro fünfzig|R",
            "D|Der Zug fährt um halb neun nicht.|Der Zug fährt um 8:30|W",
            "E|The meeting is at quarter past eight.|The meeting is at 8:15|A|n",
            "E|The train leaves at half past nine.|The train leaves at 9:30|A|n",
            // short forms: another one, or one that does not go on so
            "E|You're right.|You've right|W",
            "E|That's my bus.|What's my bus|W",
            "E|You won't believe it.|You don't believe it|W",
            "E|He mustn't smoke here.|He musn't smoke here|A|t",
            "E|She's tired.|She has tired|W",
            "E|She's tired.|She is tired|A|h",
            "E|She's gone home.|She is gone home|W",
            "E|She's gone home.|She has gone home|A|h",
            "E|He'd better go.|He would better go|W",
            "E|I'd like some tea.|I would like some tea|A|h",
    };

    public static void main(String[] args) throws IOException {
        // before the lists are read: small words are no slips, a long word may be
        ok(Dictation.check("Das ist kein Auto.", "Das ist ein Auto", Lang.DE).grade == Dictation.Grade.WRONG, "no lists: ein for kein");
        ok(Dictation.check("Er wohnt in der Wohnung.", "Er wohnt in der Wonung", Lang.DE).grade == Dictation.Grade.ALMOST, "no lists: a slip");
        OtherWord.german = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        OtherWord.english = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        OtherWord.germanWords = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        OtherWord.englishWords = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        pairs();
        marks();
        typed();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static String note(String letter) {
        switch (letter) {
            case "t": return Dictation.NOTE_TYPO;
            case "u": return Dictation.NOTE_UMLAUT;
            case "o": return Dictation.NOTE_OLD;
            case "n": return Dictation.NOTE_NUMBER;
            case "p": return Dictation.NOTE_APOSTROPHE;
            case "h": return Dictation.NOTE_SHORT;
            case "s": return Dictation.NOTE_SPACES;
            case "c": return Dictation.NOTE_CAPITAL;
            default: return "";
        }
    }

    static void pairs() {
        for (String line : PAIRS) {
            String[] p = line.split("\\|");
            Lang l = p[0].equals("D") ? Lang.DE : Lang.EN;
            Dictation.Result r = Dictation.heard(p[1], p[2], l);
            Dictation.Grade g = p[3].equals("R") ? Dictation.Grade.RIGHT : p[3].equals("A") ? Dictation.Grade.ALMOST : Dictation.Grade.WRONG;
            ok(r.grade == g && (p.length < 5 || r.note.equals(note(p[4]))), line + ": " + r.grade + " " + r.note);
            ok(Dictation.heard(p[1], p[1], l).grade == Dictation.Grade.RIGHT, p[1] + " as it is");
        }
    }

    static String gaps(String expected, String typed, Lang l) {
        return DictationRetry.hint(expected, Dictation.heard(expected, typed, l).missed);
    }

    /** The letters shown as missed. */
    static void marks() {
        ok("Ich brauche _ilfe.".equals(gaps("Ich brauche Hilfe.", "Ich brauche hilfe", Lang.DE)), "the small letter is shown: " + gaps("Ich brauche Hilfe.", "Ich brauche hilfe", Lang.DE));
        ok("I live in _ondon.".equals(gaps("I live in London.", "i live in london", Lang.EN)), "the first letter does not count in English");
        ok("Ich gehe in die Wo_nung.".equals(gaps("Ich gehe in die Wohnung.", "Ich gehe in die Wonung", Lang.DE)), "the letter left out");
    }

    /** Typed from the meaning, not heard: digits are not the word there. */
    static void typed() {
        ok(Dictation.check("zwanzig", "20", Lang.DE).grade == Dictation.Grade.WRONG, "20 typed for zwanzig");
        ok(Dictation.check("Ich brauche fünf Eier.", "Ich brauche 5 Eier", Lang.DE).grade == Dictation.Grade.WRONG, "5 typed for fünf");
        ok(Dictation.check("um halb neun", "um 8:30", Lang.DE).grade == Dictation.Grade.WRONG, "8:30 typed for halb neun");
        // nothing was heard: the short and the full form are the same
        ok(Dictation.check("I'm tired.", "I am tired", Lang.EN).grade == Dictation.Grade.RIGHT, "I am typed for I'm");
        ok(Dictation.check("Wie geht's dir?", "Wie geht es dir?", Lang.DE).grade == Dictation.Grade.RIGHT, "geht es typed for geht's");
        for (String two : new String[]{"kennen können", "setzen sitzen", "hinten hinter", "zurückgeben zurückgehen", "leicht licht"}) {
            String[] w = two.split(" ");
            ok(Dictation.check(w[0], w[1], Lang.DE).grade == Dictation.Grade.WRONG && Dictation.check(w[1], w[0], Lang.DE).grade == Dictation.Grade.WRONG, two + " are two words");
        }
        ok(Dictation.check("reserve", "preserve", Lang.EN).grade == Dictation.Grade.WRONG, "reserve, preserve");
        ok(Dictation.check("tschüss", "tschüs", Lang.DE).grade != Dictation.Grade.WRONG && Dictation.check("allein", "alleine", Lang.DE).grade != Dictation.Grade.WRONG, "but these are one");
        ok(Dictation.check("colour", "color", Lang.EN).grade == Dictation.Grade.RIGHT, "color typed for colour");
        ok(Dictation.check("می‌روم", "می روم", Lang.FA).grade != Dictation.Grade.WRONG, "a space for the half-space");
        ok(Dictation.check("من به خانه می‌روم", "من به خانه می‌رود", Lang.FA).grade != Dictation.Grade.RIGHT, "another Persian form");
    }
}
