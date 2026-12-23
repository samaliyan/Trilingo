package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * {@link Shadowing}: words heard besides the sentence cost something, "nicht" and "not" most; how the recogniser
 * spells what it heard costs nothing. (How numbers, times and sums are read: {@link ShadowingReadingsTest}.)
 */
public final class ShadowingHeardTest {
    static int checks, failures;

    static void ok(boolean c, String what) {
        checks++;
        if (c) return;
        failures++;
        System.out.println("FAIL " + what);
    }

    static final String A = "app/src/main/assets/";

    /** Language, the sentence, what was heard, the score, the words heard more. */
    static final String[] CASES = {
            // the opposite was said
            "D|Ich mag das.|ich mag das nicht|67|nicht",
            "D|Ich habe Zeit.|ich habe keine Zeit|67|keine",
            "D|Ich kaufe einen Apfel.|ich kaufe keinen Apfel|69|",
            "D|Ich mag keinen Kaffee.|ich mag einen Kaffee|69|",
            "D|Ich bin nicht müde.|ich bin müde|69|",
            "E|It is raining.|it is not raining|67|not",
            "E|I like it.|I don't like it|67|don't",
            "E|She has been here.|she has never been here|69|never",
            "E|I can't swim.|I can swim|67|",
            // … in a longer sentence too, and "can't" for "can"
            "D|Am Nachmittag geht Reza mit seiner Schwester in den großen Park.|am Nachmittag geht Reza nicht mit seiner Schwester in den großen Park|69|nicht",
            "D|Am Montag haben wir in der Schule leider keine Zeit für eine Pause.|am Montag haben wir in der Schule leider eine Zeit für eine Pause|69|",
            "E|In the evening we do not want to go to the big park.|in the evening we do want to go to the big park|69|",
            "E|I can go.|I can't go|67|can't",
            "E|You can sit here.|you can't sit here|69|can't",
            "E|Where can I buy a ticket?|where can't I buy a ticket|69|can't",
            "E|You cannot sit here.|you can't sit here|100|",
            // words more
            "D|Er kommt aus der Türkei.|er kommt aus der Türkei bitte danke schön|70|bitte, danke, schön",
            "D|Das ist mein Bruder.|das ist mein kleiner Bruder|88|kleiner",
            "E|It is cold.|it is very cold|83|very",
            // these cost nothing: said while thinking, said again, a word for another (that one is red already)
            "D|Das ist mein Bruder.|ja also das ist äh mein Bruder|100|",
            "D|Das ist mein Bruder.|das ist das ist mein Bruder|100|",
            "D|Sie fährt nach Hause.|sie fährt er nach Hause|88|er",
            "E|I like this place.|er well I like this place|100|",
            "D|Das ist mein Auto.|das ist dein Auto|75|",
            "D|Der Zug fährt um acht.|der Zug fährt um 8 Uhr|100|",
            // the recogniser's spelling
            "D|Seid ihr müde?|seit ihr müde|100|",
            "D|Er isst gern Brot.|er ist gern Brot|100|",
            "D|Ich habe das Lied gehört.|ich habe das Lid gehört|100|",
            "D|Sie fährt mit dem Rad.|sie fährt mit dem Rat|100|",
            "D|Wie geht's dir?|wie geht es dir|100|",
            "D|Wie geht es Ihnen?|wie geht's Ihnen|100|",
            "D|Ich hab's gefunden.|ich habe es gefunden|100|",
            "D|Ich habe es gefunden.|ich hab's gefunden|100|",
            "D|Ist das okay?|ist das OK|100|",
            "D|Ich habe keine Zeit.|ich hab keine Zeit|100|",
            "E|I have two sisters.|I have to sisters|100|",
            "E|I need to buy some bread.|I need to by some bread|100|",
            "E|Their house is big.|there house is big|100|",
            "E|Where are you from?|wear are you from|100|",
            "E|My favourite colour is grey.|my favorite color is gray|100|",
            "E|He travelled to the centre.|he traveled to the center|100|",
            "E|OK, let's go.|okay let's go|100|",
            "E|We're going to win.|we're gonna win|100|",
            "D|Ich bin am dritten Mai geboren.|ich bin am 3 Mai geboren|100|",
            "D|Wir wohnen im zweiten Stock.|wir wohnen im 2 Stock|100|",
            // names
            "D|Mina kommt morgen.|Minna kommt morgen|100|",
            "D|Frau Schneider ist krank.|Frau Schneyder ist krank|100|",
            "E|My name is Reza.|my name is Risa|100|",
            "D|Mina kommt morgen.|kommt morgen|67|",
            // and still another word
            "D|Wir fahren im Juni.|wir fahren im Juli|75|",
            "D|Ich komme aus dem Iran.|ich komme aus dem Irak|80|",
            "E|The ship is leaving.|the sheep is leaving|75|",
            "E|He filled the form.|he filed the form|88|",
            "E|I think so.|I sink so|67|",
    };

    public static void main(String[] args) throws IOException {
        OtherWord.englishWords = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        for (String line : CASES) {
            String[] p = line.split("\\|", -1);
            Shadowing.Result r = Shadowing.scoreOne(p[1], p[2], p[0].equals("D") ? Lang.DE : Lang.EN);
            ok(r.percent == Integer.parseInt(p[3]) && String.join(", ", r.extra).equals(p[4]), line + ": " + r.percent + " " + r.extra);
        }
        // of two guesses the one without a word more
        Shadowing.Result r = Shadowing.score("Ich mag das.", Arrays.asList("ich mag das nicht", "ich mag das"), Lang.DE);
        ok(r.percent == 100 && r.heard.equals("ich mag das"), "the better guess");
        sentences();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** The app's sentences, heard as they are written, with a "not", and said twice. */
    static void sentences() throws IOException {
        for (Lang l : new Lang[]{Lang.DE, Lang.EN})
            for (Stories.Line x : Stories.sentences(Stories.read(new FileInputStream(A + "stories_" + l.code + ".txt")), "B1", 3, 12)) {
                String said = x.text.replaceAll("[.,!?:;„“”…]", "").trim();
                ok(Shadowing.scoreOne(x.text, said, l).percent == 100, "as written: " + x.text);
                ok(Shadowing.scoreOne(x.text, said + " " + said, l).percent == 100, "said twice: " + x.text);
                List<String> w = new ArrayList<>(Arrays.asList(said.split("\\s+")));
                boolean has = false;
                for (String y : w) has |= Shadowing.negates(y);
                if (has) continue;
                w.add(2, l == Lang.DE ? "nicht" : "not");
                Shadowing.Result r = Shadowing.scoreOne(x.text, String.join(" ", w), l);
                ok(r.percent < Shadowing.GOOD && r.extra.size() == 1, "with a not: " + x.text + " " + r.percent + r.extra);
            }
    }
}
