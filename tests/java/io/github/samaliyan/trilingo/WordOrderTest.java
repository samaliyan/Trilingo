package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Sentence building ({@link SentenceDrills}): the other right orders of a sentence are right ({@link WordOrders}), a
 * wrong one is not, and the reason given is true of the learner's sentence ({@link OrderHelp}).
 */
public final class WordOrderTest {
    static int checks, failures;

    static void ok(boolean c, String what) {
        checks++;
        if (c) return;
        failures++;
        System.out.println("FAIL " + what);
    }

    static final String A = "app/src/main/assets/";
    static Dict de, en;
    static Nouns nouns;

    public static void main(String[] args) throws IOException {
        de = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        en = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        german();
        english();
        reasons();
        shown();
        sentences();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static List<List<String>> others(Lang l, String s) {
        return WordOrders.others(s, l, l == Lang.DE ? de : en, nouns);
    }

    static List<String> words(String s) {
        return Arrays.asList(s.split(" "));
    }

    /** Every order after the sentence is right, and the sentence is right when one of them is the drill's. */
    static void right(Lang l, String s, String... orders) {
        List<List<String>> o = others(l, s);
        for (String x : orders) ok(WordOrders.among(words(x), o), s + " <- " + x + " is right too");
        ok(!WordOrders.among(SentenceDrills.pieces(s), o), s + ": its own order is not among the others");
    }

    static void wrong(Lang l, String s, String... orders) {
        List<List<String>> o = others(l, s);
        for (String x : orders) ok(!WordOrders.among(words(x), o), s + " <- " + x + " is not right");
    }

    static void german() {
        Lang l = Lang.DE;
        // a time, a place, leider, a known thing first or in the middle
        right(l, "Ich gehe heute ins Kino.", "Heute gehe ich ins Kino");
        right(l, "Heute gehe ich ins Kino.", "ich gehe heute ins Kino");
        right(l, "Am Abend kocht Reza Reis.", "Reza kocht am Abend Reis");
        right(l, "Leider habe ich keine Zeit.", "ich habe leider keine Zeit");
        right(l, "Ich habe leider keine Zeit.", "Leider habe ich keine Zeit");
        right(l, "Ich habe am Montag einen Termin.", "Ich habe einen Termin am Montag", "Am Montag habe ich einen Termin");
        right(l, "Ich habe das Buch gestern gelesen.", "Ich habe gestern das Buch gelesen", "Gestern habe ich das Buch gelesen",
                "Das Buch habe ich gestern gelesen");
        right(l, "Navid arbeitet seit einem Jahr bei einer Bank.", "Seit einem Jahr arbeitet Navid bei einer Bank");
        right(l, "Um halb acht fahre ich mit dem Bus zur Arbeit.", "Ich fahre um halb acht mit dem Bus zur Arbeit",
                "Mit dem Bus fahre ich um halb acht zur Arbeit");
        right(l, "Nach zehn Minuten gibt sie ihm ein Papier.", "Sie gibt ihm nach zehn Minuten ein Papier");
        right(l, "Endlich ruft ihn die Ärztin auf.", "Endlich ruft die Ärztin ihn auf");
        right(l, "Mir geht es gut.", "Es geht mir gut");
        right(l, "Ich habe seit drei Tagen Fieber.", "Seit drei Tagen habe ich Fieber");
        right(l, "Herr Becker öffnet langsam die Tür.", "Herr Becker öffnet die Tür langsam");
        // a clause before or after its main clause
        right(l, "Ich bleibe zu Hause, weil ich krank bin.", "Weil ich krank bin bleibe ich zu Hause");
        right(l, "Wenn es regnet, bleibe ich zu Hause.", "Ich bleibe zu Hause wenn es regnet");
        // what is said and who says it; bitte
        right(l, "„Ich warte am Bahnhof“, sagt er.", "Er sagt Ich warte am Bahnhof");
        right(l, "Tom fragt: „Kann ich helfen?“", "Kann ich helfen fragt Tom");
        right(l, "Rufen Sie bitte einen Krankenwagen!", "Bitte rufen Sie einen Krankenwagen", "Rufen Sie einen Krankenwagen bitte");
        right(l, "Hilf mir bitte!", "Bitte hilf mir");

        // the verb not second, an indefinite thing or a predicate first, a part cut in two, a pronoun in the wrong place
        wrong(l, "Ich gehe heute ins Kino.", "Heute ich gehe ins Kino", "Ich heute gehe ins Kino", "Ich gehe ins Kino heute",
                "Ins Kino gehe ich heute", "Ich heute ins Kino gehe");
        wrong(l, "Am Abend kocht Reza Reis.", "Reis kocht Reza am Abend", "Am Abend Reza kocht Reis", "Reza kocht Reis am Abend");
        wrong(l, "Heute ist Samstag.", "Samstag ist heute");
        wrong(l, "Da ist kein Käse!", "Kein Käse ist da");
        wrong(l, "Hier ist meine Versichertenkarte.", "Meine Versichertenkarte ist hier");
        wrong(l, "Die Bank hat sie vergessen.", "Sie hat die Bank vergessen");
        wrong(l, "Heute sieht Reza sie.", "Heute sieht sie Reza");
        wrong(l, "Ein paar Wochen später passierte ihm ein Fehler.", "Ein paar Wochen später passierte ein Fehler ihm");
        wrong(l, "Das ist meine Lieblingszeit in der Woche.", "In der Woche ist das meine Lieblingszeit");
        wrong(l, "Jonas kommt aus einem kleinen Dorf in Bayern.", "In Bayern kommt Jonas aus einem kleinen Dorf");
        wrong(l, "Reza arbeitet in einem Büro in München.", "In einem Büro arbeitet Reza in München");
        wrong(l, "Als Leila nach Hause kam, war sie müde.", "Sie war müde als Leila nach Hause kam");
        wrong(l, "Er ist größer als ich.", "Als ich ist er größer");
        wrong(l, "Ich weiß, dass du kommst.", "Dass du kommst weiß ich");
        wrong(l, "Kommst du morgen?", "Du kommst morgen", "Morgen kommst du");
        wrong(l, "Hilf mir bitte!", "Hilf bitte mir");
        wrong(l, "Navid ruft Mina an: „Ich bin da!“", "Ich bin da ruft Navid Mina an");
        wrong(l, "Der Kurs ist jeden Tag von neun bis halb eins.", "Von neun bis halb ist der Kurs jeden Tag eins");
    }

    static void english() {
        Lang l = Lang.EN;
        right(l, "I went to the cinema yesterday.", "Yesterday I went to the cinema");
        right(l, "Yesterday I went to the cinema.", "I went to the cinema yesterday");
        right(l, "We have a meeting on Monday.", "On Monday we have a meeting");
        right(l, "In the kitchen, Sara is making breakfast.", "Sara is making breakfast in the kitchen");
        right(l, "Then he called the bus company.", "He then called the bus company");
        right(l, "If it rains, we stay at home.", "We stay at home if it rains");
        right(l, "Call me if you need help.", "If you need help call me");
        right(l, "Can you help me, please?", "Can you please help me", "Please can you help me");
        right(l, "“Take a taxi,” he says.", "He says take a taxi");
        right(l, "“This is Ben,” says Chloe.", "Chloe says this is Ben", "This is Ben Chloe says");
        right(l, "I was tired, so I went to bed at nine.", "I was tired so at nine I went to bed");

        wrong(l, "I went to the cinema yesterday.", "I went yesterday to the cinema", "I yesterday went to the cinema",
                "Yesterday went I to the cinema", "To the cinema I went yesterday");
        wrong(l, "He asked me to come on Monday.", "On Monday he asked me to come");
        wrong(l, "The meeting is at nine.", "At nine the meeting is");
        wrong(l, "I don’t know if he is here.", "If he is here I don’t know");
        wrong(l, "When Mina arrived, she was tired.", "She was tired when Mina arrived");
        wrong(l, "“Take a taxi,” he says.", "Take a taxi says he");
        wrong(l, "Both emails said the same thing: “Sorry, we have found someone.”", "Sorry we have found someone both emails said the same thing");
        wrong(l, "She only failed because of me.", "Because of me she only failed");
        wrong(l, "Do you know when the bus leaves?", "When the bus leaves do you know");
    }

    static OrderHelp.Help help(Lang l, String s, String built, Lang in) {
        return OrderHelp.explain(words(built), s, l, in, l == Lang.DE ? de : en, nouns);
    }

    /** The reason holds of the learner's order: {@code verb}, the rule of the verb is the reason; else the verb is right. */
    static void reason(Lang l, String s, String built, boolean verb, String has) {
        OrderHelp.Help h = help(l, s, built, Lang.EN);
        ok(h != null && h.text.contains(has), s + " <- " + built + ": " + (h == null ? null : h.text));
        ok(h != null && (verb || !h.text.contains("not last") && !h.text.contains("not at the end") && !h.text.contains("goes to the end")
                && !h.text.contains("comes first")), s + " <- " + built + ": no rule the learner has kept");
        OrderHelp.Help f = help(l, s, built, Lang.FA);
        ok(f != null && f.text.matches("(?s).*[\\u0600-\\u06FF].*"), s + ": in Persian");
        ok(h == null || h.lesson == null || h.lesson.length() > 0, "a lesson");
    }

    static void reasons() {
        Lang d = Lang.DE;
        String second = "second part", right = "verb is in its right place";
        reason(d, "Ich gehe heute ins Kino.", "Heute ich gehe ins Kino", true, second);
        reason(d, "Ich gehe heute ins Kino.", "Ich heute ins Kino gehe", true, second);
        reason(d, "Ich gehe heute ins Kino.", "gehe Ich heute ins Kino", true, second);
        reason(d, "Ich gehe heute ins Kino.", "Ich gehe ins Kino heute", false, right);
        reason(d, "Ich gehe heute ins Kino.", "ins Kino gehe Ich heute", false, right);
        reason(d, "Am Abend kocht Reza Reis.", "Reza am Abend Reis kocht", true, second);
        reason(d, "Am Abend kocht Reza Reis.", "Reis kocht Reza am Abend", false, right);
        reason(d, "Und er fährt heute nach Köln.", "Und heute er fährt nach Köln", true, second);
        reason(d, "Und er fährt heute nach Köln.", "Und er fährt nach Köln heute", false, right);
        reason(d, "Ich bleibe zu Hause, weil ich krank bin.", "Ich bleibe zu Hause weil ich bin krank", true, "goes to the end");
        reason(d, "Kommst du morgen mit?", "du Kommst morgen mit", true, "comes first");
        reason(d, "Kommst du morgen mit?", "Kommst morgen du mit", false, right);
        reason(d, "Wo wohnst du jetzt?", "Wo du wohnst jetzt", true, "question word");
        reason(d, "Wo wohnst du jetzt?", "Wo wohnst jetzt du", false, right);
        reason(d, "Ich habe das Buch gestern gelesen.", "Ich habe gelesen das Buch gestern", false, right);
        Lang e = Lang.EN;
        reason(e, "I went to the cinema yesterday.", "I yesterday to the cinema went", true, "not at the end");
        // the clause with weil is right, the main clause is not; what follows a quote
        reason(d, "Ich bleibe zu Hause, weil ich krank bin.", "weil ich krank bin ich bleibe zu Hause", true, second);
        reason(d, "„Haben Sie Zeit?“, fragt sie.", "Haben Sie Zeit sie fragt", true, second);
        reason(e, "I went to the cinema yesterday.", "I went yesterday to the cinema", false, "in their right places");
        reason(e, "She lives in London.", "She in London lives", true, "not at the end");
        reason(e, "Where do you live now?", "Where you do live now", true, "helping verb");
        reason(e, "Where do you live now?", "Where do you now live", false, "in their right places");
        reason(e, "The old man lives in a small house.", "The old man lives a small in house", false, "in their right places");
        // the lessons are in the grammar
        ok(help(d, "Ich gehe heute ins Kino.", "Ich gehe ins Kino heute", Lang.EN).lesson.equals(OrderHelp.LESSON_MIDDLE), "the lesson of the middle of the sentence");
    }

    static void shown() {
        String s = "Ich gehe heute ins Kino.";
        List<String> near = OrderHelp.closest(words("Heute gehe ins Kino ich"), s, others(Lang.DE, s));
        ok("Heute gehe ich ins Kino.".equals(WordOrders.written(near, s, Lang.DE, de)), "the order the learner came closest to: " + near);
        ok(OrderHelp.closest(words("Ich heute gehe ins Kino"), s, others(Lang.DE, s)).equals(SentenceDrills.pieces(s)), "else the sentence's own");
        s = "I went to the cinema yesterday.";
        ok("Yesterday I went to the cinema.".equals(WordOrders.written(others(Lang.EN, s).get(0), s, Lang.EN, en)), "written: English");
        s = "Sie kauft morgen Brot.";
        for (List<String> o : others(Lang.DE, s)) ok(WordOrders.written(o, s, Lang.DE, de) == null, "Sie or sie: not sure, not shown");
    }

    /** All sentences of the drill. */
    static void sentences() throws IOException {
        int[] least = {500, 220};
        int at = 0;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            List<Stories.Line> pool = new ArrayList<>(Stories.sentences(Stories.read(new FileInputStream(A + "stories_" + l.code + ".txt")), "C2", 3, 12));
            for (Stories.Line x : Phrases.lines(Phrases.read(new FileInputStream(A + "phrases.txt")), l)) if (x.words() >= 3 && x.words() <= 12) pool.add(x);
            int with = 0;
            for (Stories.Line x : pool) {
                List<List<String>> o = others(l, x.text);
                if (!o.isEmpty()) with++;
                ok(o.size() <= WordOrders.MAX, "not too many: " + x.text);
                List<String> own = sorted(SentenceDrills.pieces(x.text));
                for (List<String> y : o) {
                    ok(sorted(y).equals(own), "the same words: " + x.text + " " + y);
                    // the German verb never last in what follows from a statement, nor bitte lost
                    ok(!SentenceDrills.inOrder(y, x.text), "another order: " + y);
                    // no rule of the verb is said to be broken by a right order
                    OrderHelp.Help h = help(l, x.text, String.join(" ", y), Lang.EN);
                    ok(h == null || h.verb < 0 && !h.text.contains("not last") && !h.text.contains("goes to the end") && !h.text.contains("comes first"),
                            "a right order breaks no rule: " + x.text + " <- " + y + ": " + (h == null ? "" : h.text));
                }
                // the tiles never come in an order that is right already
                for (long seed = 1; seed < 6; seed++) ok(!WordOrders.among(SentenceDrills.shuffled(x.text, seed, o), o) || SentenceDrills.pieces(x.text).size() < 4,
                        "tiles in a right order: " + x.text);
            }
            ok(with >= least[at++], l + ": sentences with other right orders " + with + " of " + pool.size());
        }
    }

    static List<String> sorted(List<String> w) {
        List<String> s = new ArrayList<>();
        for (String x : w) s.add(x.toLowerCase(Locale.ROOT));
        Collections.sort(s);
        return s;
    }
}
