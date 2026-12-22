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
        // a sentence whose rest is not sure: its start is
        right(l, "Seit zwei Monaten sucht er eine Stelle als Elektriker.", "Er sucht seit zwei Monaten eine Stelle als Elektriker");
        right(l, "Seit gestern hat er Halsschmerzen und Fieber.", "Er hat seit gestern Halsschmerzen und Fieber");
        right(l, "Damals hatte er nur zwei Koffer und viel Angst.", "Er hatte damals nur zwei Koffer und viel Angst");
        right(l, "Er hatte damals nur zwei Koffer und viel Angst.", "Damals hatte er nur zwei Koffer und viel Angst");
        right(l, "Draußen ist es noch dunkel und sehr kalt.", "Es ist draußen noch dunkel und sehr kalt");
        right(l, "Schließlich rief er den Vermieter an, und dieser entschuldigte sich.", "Er rief schließlich den Vermieter an und dieser entschuldigte sich");
        right(l, "Um Punkt neun klopfte Reza an die Tür.", "Reza klopfte um Punkt neun an die Tür");
        right(l, "Seitdem weiß sie, dass das geht.", "Sie weiß seitdem dass das geht");
        right(l, "Schon am nächsten Morgen saß sie beim Jugendamt.", "Sie saß schon am nächsten Morgen beim Jugendamt");
        right(l, "Den ganzen Nachmittag ist Babak zu Hause geblieben.", "Babak ist den ganzen Nachmittag zu Hause geblieben");
        right(l, "Fast jeden Abend schrieb Roya Nachrichten an Vermieter und Makler.", "Roya schrieb fast jeden Abend Nachrichten an Vermieter und Makler");
        right(l, "Zum ersten Mal ist er in Berlin nicht allein.", "Er ist zum ersten Mal in Berlin nicht allein");
        right(l, "Heute möchte Mina Ghormeh Sabzi kochen.", "Mina möchte heute Ghormeh Sabzi kochen");
        right(l, "Mina möchte heute Ghormeh Sabzi kochen.", "Heute möchte Mina Ghormeh Sabzi kochen");
        wrong(l, "Dann hört sie seine Lunge ab und misst Fieber.", "Sie dann hört seine Lunge ab und misst Fieber", "Dann sie hört seine Lunge ab und misst Fieber", "Sie hört seine dann Lunge ab und misst Fieber");
        wrong(l, "Dann erzählte sie das Ende der Geschichte.", "Sie erzählte das dann Ende der Geschichte");
        wrong(l, "Es kamen damals viele Leute und Kinder.", "Damals kamen es viele Leute und Kinder");
        wrong(l, "Dann rief sie zum ersten Mal selbst den Vermieter an.", "Sie rief zum ersten Mal dann selbst den Vermieter an");
        wrong(l, "Es kommt morgen eine Frau.", "Morgen kommt es eine Frau");
        right(l, "Es gibt heute eine Suppe.", "Heute gibt es eine Suppe");
        // another meaning
        wrong(l, "Endlich findet er einen Termin am Donnerstag um neun Uhr.", "Um neun Uhr findet er endlich einen Termin am Donnerstag");
        wrong(l, "Dabei war er einfach unsicher.", "Er war dabei einfach unsicher");
        wrong(l, "Ich komme eine halbe Stunde später.", "Eine halbe Stunde später komme ich");
        wrong(l, "Navid schreibt Mina eine Nachricht: „Ich bin da.“", "Ich bin da schreibt Navid Mina eine Nachricht");
        wrong(l, "Drei Tage später geht es Reza schon viel besser.", "Es geht drei Tage später Reza schon viel besser");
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

        right(l, "On Saturday afternoon, Mark takes Daniel to a football match.", "Mark takes Daniel to a football match on Saturday afternoon");
        right(l, "On Thursday she put her passport and student card in her bag.", "She put her passport and student card in her bag on Thursday");
        right(l, "After that, they began to talk more often.", "They began to talk more often after that");
        right(l, "Every week, one person cleans the kitchen.", "One person cleans the kitchen every week");
        right(l, "After a few weeks, she even started to enjoy roundabouts.", "She even started to enjoy roundabouts after a few weeks");
        wrong(l, "On Monday he decided to leave.", "He decided to leave on Monday");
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

    /** The reason holds of the learner's order: {@code verb}, the rule of the conjugated verb is the reason; else it is not. Nothing is praised. */
    static void reason(Lang l, String s, String built, boolean verb, String has) {
        OrderHelp.Help h = help(l, s, built, Lang.EN);
        ok(h != null && h.text.contains(has), s + " <- " + built + ": " + (h == null ? null : h.text));
        ok(h != null && verb == verbRule(h.text), s + " <- " + built + ": no rule the learner has kept");
        ok(h != null && !h.text.contains("right place"), s + " <- " + built + ": no praise in a wrong answer");
        OrderHelp.Help f = help(l, s, built, Lang.FA);
        ok(f != null && f.text.matches("(?s).*[\\u0600-\\u06FF].*") && !f.text.contains("درست خود"), s + ": in Persian");
        ok(h == null || h.lesson == null || h.lesson.length() > 0, "a lesson");
    }

    /** The text says that the place of the conjugated verb is wrong. */
    static boolean verbRule(String text) {
        return text.contains("not last") || text.contains("not at the end") || text.contains("the conjugated verb goes to the end") || text.contains("comes first");
    }

    static void reasons() {
        Lang d = Lang.DE;
        String second = "conjugated verb is the second part", compare = "Compare your sentence";
        reason(d, "Ich gehe heute ins Kino.", "Heute ich gehe ins Kino", true, second);
        reason(d, "Ich gehe heute ins Kino.", "Ich heute ins Kino gehe", true, second);
        reason(d, "Ich gehe heute ins Kino.", "gehe Ich heute ins Kino", true, second);
        reason(d, "Ich gehe heute ins Kino.", "Ich gehe ins Kino heute", false, "The time (heute) comes before the place (ins Kino)");
        reason(d, "Ich gehe heute ins Kino.", "ins Kino gehe Ich heute", false, compare);
        reason(d, "Am Abend kocht Reza Reis.", "Reza am Abend Reis kocht", true, second);
        reason(d, "Am Abend kocht Reza Reis.", "Reis kocht Reza am Abend", false, compare);
        reason(d, "Und er fährt heute nach Köln.", "Und heute er fährt nach Köln", true, second);
        reason(d, "Und er fährt heute nach Köln.", "Und er fährt nach Köln heute", false, "The time (heute) comes before the place (nach Köln)");
        reason(d, "Ich bleibe zu Hause, weil ich krank bin.", "Ich bleibe zu Hause weil ich bin krank", true, "goes to the end");
        reason(d, "Kommst du morgen mit?", "du Kommst morgen mit", true, "comes first");
        reason(d, "Kommst du morgen mit?", "Kommst morgen du mit", false, compare);
        reason(d, "Wo wohnst du jetzt?", "Wo du wohnst jetzt", true, "question word");
        reason(d, "Wo wohnst du jetzt?", "Wo wohnst jetzt du", false, compare);
        reason(d, "Ich habe das Buch gestern gelesen.", "Ich habe gelesen das Buch gestern", false, "The second part of the verb (gelesen) goes to the end");
        reason(d, "Ich möchte heute ins Kino gehen.", "Ich möchte gehen heute ins Kino", false, "The second part of the verb (gehen) goes to the end");
        reason(d, "Er ruft seine Mutter am Abend an.", "Er ruft an seine Mutter am Abend", false, "The second part of the verb (an) goes to the end");
        reason(d, "Kannst du mir morgen helfen?", "Kannst du mir helfen morgen", false, "The second part of the verb (helfen) goes to the end");
        reason(d, "Die Briefe werden morgen geschickt.", "Die Briefe werden geschickt morgen", false, "The second part of the verb (geschickt) goes to the end");
        reason(d, "Ein Unfall ist gestern passiert.", "Ein Unfall ist passiert gestern", false, "The second part of the verb (passiert) goes to the end");
        reason(d, "Ist die Stelle bis Juli befristet?", "Ist die Stelle befristet bis Juli", false, compare);
        reason(d, "Die Wohnung ist seit gestern leer.", "Die Wohnung ist leer seit gestern", false, compare);
        reason(d, "Sie zeigt ihm den Weg.", "Sie zeigt den Weg ihm", false, "The pronoun (ihm) comes before the noun (den Weg)");
        // the verb of the second main clause
        reason(d, "Er schläft auf meinem Sofa, und er ist ruhig.", "Er schläft auf meinem Sofa und er ruhig ist", true, second);
        reason(d, "Er schläft auf meinem Sofa, und er ist ruhig.", "er ist ruhig und Er schläft auf meinem Sofa", false, compare);
        reason(d, "Er kauft Brot und Milch und geht nach Hause.", "Er kauft Brot und Milch und nach Hause geht", true, second);
        reason(d, "Der Bus kommt, aber Reza hat keine Fahrkarte.", "Der Bus kommt aber Reza keine Fahrkarte hat", true, second);
        reason(d, "Ali möchte mit Karte bezahlen, aber die Karte funktioniert nicht.", "Ali möchte bezahlen mit Karte aber die Karte funktioniert nicht", false,
                "The second part of the verb (bezahlen) goes to the end");
        reason(d, "Er will nach Hause gehen und dort schlafen.", "Er will gehen nach Hause und dort schlafen", false, "(gehen) goes to the end");
        // right as well, or not sure: no rule
        reason(d, "Die Frau fährt auch nach Münster.", "auch Die Frau fährt nach Münster", false, compare);
        reason(d, "Zum ersten Mal ist er in Berlin nicht allein.", "Er ist in Berlin zum ersten Mal nicht allein", false, compare);
        reason(d, "Ich brauche bitte eine Quittung.", "bitte Ich brauche eine Quittung", false, compare);
        reason(d, "Schönen Tag noch! Wir sehen uns morgen.", "noch Schönen Tag Wir sehen uns morgen", false, compare);
        Lang e = Lang.EN;
        reason(e, "I went to the cinema yesterday.", "I yesterday to the cinema went", true, "not at the end");
        // the clause with weil is right, the main clause is not; what follows a quote
        reason(d, "Ich bleibe zu Hause, weil ich krank bin.", "weil ich krank bin ich bleibe zu Hause", true, second);
        reason(d, "„Haben Sie Zeit?“, fragt sie.", "Haben Sie Zeit sie fragt", true, second);
        reason(e, "I went to the cinema yesterday.", "I went yesterday to the cinema", false, "The time (yesterday) goes to the end");
        reason(e, "On Saturday he goes to the shops.", "he goes On Saturday to the shops", false, "at the beginning or at the end");
        reason(e, "I take medication regularly.", "I regularly take medication", false, compare);
        reason(e, "His tone was very different now.", "His tone was now very different", false, compare);
        reason(e, "Afterwards, father and son agreed on a compromise.", "father and son Afterwards agreed on a compromise", false, compare);
        reason(e, "A week later, a card arrived for “the girl who plays chess”.", "a card for the girl who plays chess arrived A week later", false, compare);
        reason(e, "Farah laughed, but she knew he was right.", "Farah laughed but she he was right knew", true, "not at the end");
        reason(e, "He was tired, so he went home.", "He was tired so he home went", true, "not at the end");
        reason(e, "He was tired, so he went home.", "he went home so He was tired", false, compare);
        reason(e, "“Take a taxi now,” says Ali.", "Take now a taxi says Ali", false, compare);
        reason(e, "She lives in London.", "She in London lives", true, "not at the end");
        reason(e, "Where do you live now?", "Where you do live now", true, "helping verb");
        reason(e, "Where do you live now?", "Where do you now live", false, compare);
        reason(e, "Where do you live now?", "Where do now you live", false, compare);
        reason(e, "The old man lives in a small house.", "The old man lives a small in house", false, compare);
        // the lessons are in the grammar
        ok(help(d, "Ich gehe heute ins Kino.", "Ich gehe ins Kino heute", Lang.EN).lesson.equals(OrderHelp.LESSON_MIDDLE), "the lesson of the middle of the sentence");
    }

    static void shown() {
        // done in the background when the drill opens, also when a list is missing
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            WordOrders.warmUp(l, null, null);
            WordOrders.warmUp(l, l == Lang.DE ? de : en, nouns);
        }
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
            int with = 0, moved = 0, said = 0;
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
                    ok(h == null || h.verb < 0 && !verbRule(h.text) && !h.text.contains("second part") && !h.text.contains("right place"),
                            "a right order breaks no rule: " + x.text + " <- " + y + ": " + (h == null ? "" : h.text));
                }
                // the verb of the last clause (und er geht …) moved to its end, as in Persian: never praised, mostly said
                List<String> p = SentenceDrills.pieces(x.text);
                for (int i = p.size() - 4; i > 1; i--) {
                    if (!WordOrders.set(l == Lang.DE ? "und aber denn" : "and but so because").contains(p.get(i)) || !WordOrders.set("er sie es ich wir he she it i we they").contains(p.get(i + 1).toLowerCase(Locale.ROOT))) continue;
                    if (x.text.substring(x.text.lastIndexOf(p.get(i + 1))).contains(",")) break;
                    List<String> y = new ArrayList<>(p);
                    y.add(y.remove(i + 2));
                    OrderHelp.Help h = help(l, x.text, String.join(" ", y), Lang.EN);
                    ok(h == null || !h.text.contains("right place"), "no praise: " + y);
                    moved++;
                    if (h != null && verbRule(h.text)) said++;
                    break;
                }
                // the tiles never come in an order that is right already
                for (long seed = 1; seed < 6; seed++) ok(!WordOrders.among(SentenceDrills.shuffled(x.text, seed, o), o) || SentenceDrills.pieces(x.text).size() < 4,
                        "tiles in a right order: " + x.text);
            }
            ok(moved > 40 && said * 10 >= moved * 7, l + ": the verb of the second clause at its end: said " + said + " of " + moved);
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
