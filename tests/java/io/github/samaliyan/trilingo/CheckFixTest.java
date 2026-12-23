package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Fixes of 1.85's sentence check after a review that ran it over the app's own stories and dialogues: correct
 * sentences must not be "corrected" (verbs last in the Konjunktiv, articles taken for verbs or adjectives,
 * zu before a noun, es as a placeholder, two objects with a genitive or a dative after them, verbs with two
 * participles, um ein Uhr, last in English), and the learner's mistakes found before are still found. Also the
 * opening of a letter after a subject or a date line.
 */
public class CheckFixTest {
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

    static final String A = "app/src/main/assets/";

    public static void main(String[] args) throws IOException {
        LearnerCheck.Words w = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")),
                Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        right(w);
        wrong(w);
        helpers();
        english();
        letters();
        restored(w);
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** Correct German: nothing to say (each was "corrected" before). */
    static void right(LearnerCheck.Words w) {
        String[] right = {
                // VERB_LAST: articles and nouns are no verbs, the Konjunktiv is a verb last, no comma, während/bis
                "Wenn wir einen Hund hätten, wären wir glücklich.",
                "Ich wäre froh, wenn sie einen Platz finden würden.",
                "Ich habe jetzt einen Tisch für morgen um sieben.",
                "Ob sie einen Arzt bräuchten, fragte er.",
                "Damit wir einen Platz bekämen, kamen wir früh.",
                "Sie fragten Shahla, ob sie einen Krankenwagen brauche, aber sie konnte allein stehen.",
                "Als der Zug mit fast zwei Stunden Verspätung in Erfurt ankam, war es schon halb zwölf.",
                "Vor dem ersten Tag hatte sie große Angst, dass die Kollegen hinter ihrem Rücken über sie reden würden.",
                "Die Ärzte erklärten, dass die Mutter in den nächsten Monaten Hilfe brauchen werde, beim Waschen und beim Einkaufen.",
                "Elham rechnete damit, dass sie das Praktikum vorzeitig beenden müsse.",
                "Wenn es regnet, bleibe ich zu Hause.",
                "Weil ich krank bin, gehe ich nicht zur Schule.",
                "Während der Pause hat er gegessen.",
                "Bis die Kinder kommen, hat sie Zeit.",
                // GermanCase: ein, einen, ihr, beiden, bisschen, immer, relative pronouns
                "Er gibt ihr einen Apfel.",
                "Ich habe ihr einen Brief geschrieben.",
                "Ich möchte ein bisschen Wasser.",
                "Ich esse ein bisschen Brot.",
                "Im August haben die beiden eine Woche Urlaub in den Alpen gemacht.",
                "Das ist die Frau, die schöne Bilder malt.",
                "Er fühlte sich wie ein Schauspieler, der eine Rolle spielt, die er nicht spielen will.",
                "Marco ist ein Art Director, der immer schwarze Kleidung trug.",
                "„Ich wollte nicht, dass ihr euer Leben wegen mir ändert.“",
                "Ihr gegenüber saßen Herr Brandt und Frau Yılmaz.",
                "Darauf war ein dunkler Brandfleck auf der Arbeitsplatte zu sehen.",
                "Außerdem musste er den Test bestehen, bei dem 33 Fragen gestellt werden.",
                "Die 200 Euro taten ein bisschen weh.",
                // ZU_INFINITIVE: zu before a noun
                "Der Film ist zu Ende.", "Er kommt zu Besuch.", "Mina geht von Stand zu Stand.",
                "Er schrieb Anfragen mit denselben Angaben zu Beruf, Einkommen und Lebenssituation.",
                // AGREEMENT: es, und + infinitive after a modal, the Konjunktiv of reported speech
                "Es sind viele Leute hier.", "Es waren einmal drei Brüder.",
                "Ich will Deutsch lernen und die Prüfung bestehen.", "Wir müssen aufräumen und die Küche putzen.",
                "Dann kam ein Brief: Ein Dokument fehle angeblich.",
                "Am Anfang glaubte Arash, er habe einfach Pech.",
                "Wer so benachteiligt werde, könne Schadensersatz und eine Entschädigung verlangen.",
                "Seit Jahren war er derjenige, der die Mutter zum Arzt fuhr, die Rechnungen bezahlte und am Wochenende vorbeischaute.",
                // CASE_TWO_OBJECTS: the dative or a genitive second
                "Ich gebe das Buch der Frau.", "Er schickt den Brief seinem Vater.", "Ich gebe ihr die Adresse der Schule.",
                "Dann erzählte sie das Ende der Geschichte.", "Gestern hat sie das Ende der Geschichte erzählt.",
                "Bitte schicken Sie eine Kopie der ersten Seite mit.",
                // PARTICIPLE: verbs with two participles
                "Ich habe das Bild aufgehängt.", "Er hat das Bild gehängt.", "Ich habe das Baby gewiegt.",
                "Kartons mussten ausgepackt, Lampen aufgehängt und ein Kitaplatz gefunden werden.",
                // MODAL_INFINITIVE: a past form before und is an adjective
                "Alle Dokumente mussten von einer öffentlich bestellten und beeidigten Übersetzerin übersetzt werden.",
                // um ein Uhr, mit den Namen
                "Ich komme um ein Uhr.", "Ich spiele mit den Namen.",
                "Am Eingang hing eine kleine Tafel mit den Namen aller, die sich eingesetzt hatten.",
        };
        for (String r : right) eq("[]", String.valueOf(rules(r, w)), "right: " + r);
    }

    /** Learner mistakes: still found, with the same correction. */
    static void wrong(LearnerCheck.Words w) {
        String[][] wrong = {
                {"Ich weiß, dass er ist krank.", "Ich weiß, dass er krank ist."},
                {"Weil ich habe keine Zeit, komme ich nicht.", "Weil ich keine Zeit habe, komme ich nicht."},
                {"Ich komme nicht, weil ich habe gestern gearbeitet.", "Ich komme nicht, weil ich gestern gearbeitet habe."},
                {"Ich weiß nicht, ob ich kann kommen.", "Ich weiß nicht, ob ich kommen kann."},
                {"Während ich habe gegessen, hat er gelesen.", "Während ich gegessen habe, hat er gelesen."},
                {"Ich gebe die Frau das Buch.", "Ich gebe der Frau das Buch."},
                {"Ich gebe ihm der Ball.", "Ich gebe ihm den Ball."},
                {"Er gibt ihr ein Apfel.", "Er gibt ihr einen Apfel."},
                {"Das ist ein schöne Haus.", "Das ist ein schönes Haus."},
                {"Ich habe ein Hund.", "Ich habe einen Hund."},
                {"Ich habe keine Lust zu arbeite.", "Ich habe keine Lust zu arbeiten."},
                {"Ich will Deutsch lerne.", "Ich will Deutsch lernen."},
                {"Der Mann kommt und die Kinder spielt.", "Der Mann kommt und die Kinder spielen."},
                {"Ich glaube, die Kinder spielt.", "Ich glaube, die Kinder spielen."},
                {"Er wohnen in Berlin.", "Er wohnt in Berlin."},
                {"Er hat gegeht.", "Er ist gegangen."},
                {"Ich gehe mit der Bus.", "Ich gehe mit dem Bus."},
        };
        for (String[] x : wrong) eq(x[1], EngineFixTest.fixed(x[0], w), "fixed: " + x[0]);
    }

    static void helpers() {
        for (String[] x : new String[][]{{"hätten", "haben"}, {"würden", "werden"}, {"wäre", "sein"}, {"sei", "sein"},
                {"bräuchten", "brauchen"}, {"bekämen", "bekommen"}, {"brauche", "brauchen"}, {"werde", "werden"},
                {"müsse", "müssen"}, {"habe", "haben"}, {"käme", "kommen"}})
            ok(LearnerCheck.subjunctive(x[0], x[1]), "Konjunktiv: " + x[0]);
        ok(!LearnerCheck.subjunctive("kommen", "kommen"), "the infinitive is no Konjunktiv already last");
        ok(!LearnerCheck.subjunctive("kommt", "kommen"), "kommt is the indicative");
        for (String a : new String[]{"einen", "einem", "meinen", "ihr", "ihre", "euer", "eure", "der", "des", "keine"})
            ok(LearnerCheck.articleWord(a), "article: " + a);
        ok(!LearnerCheck.articleWord("schöne"), "schöne is no article");
    }

    static void english() {
        for (String r : new String[]{"This is the last book I have read.", "At last, I have found it.",
                "Last but not least, we have finished.", "The last time I have seen him was in May.",
                "In the last week I have read two books."})
            eq(0, EnglishCheck.check(r).size(), "right: " + r);
        for (String x : new String[]{"I have been there last week.", "I have seen him yesterday.",
                "We have visited Rome last summer.", "He has gone to the shop two days ago."})
            eq(1, EnglishCheck.check(x).size(), "still found: " + x);
    }

    static void letters() {
        WritingTasks.Task formal = WritingTest.task(Lang.DE, "formal", "x", "y");
        WritingTasks.Task formalEn = WritingTest.task(Lang.EN, "formal", "x", "y");
        ok(WritingTest.formOk(formal, "Betreff: Kündigung\n\nSehr geehrte Damen und Herren,\nich kündige.\nMit freundlichen Grüßen\nA",
                WritingCheck.OPENING), "Betreff before the greeting");
        ok(WritingTest.formOk(formal, "Berlin, 03.02.2027\nBetreff: Termin\nSehr geehrter Herr Ali,\nich komme.\nMit freundlichen Grüßen",
                WritingCheck.OPENING), "a date and Betreff before the greeting");
        ok(WritingTest.formOk(formalEn, "Subject: My order\nDear Sir or Madam,\nmy order is late.\nYours sincerely", WritingCheck.OPENING),
                "Subject before the greeting");
        ok(WritingTest.formOk(formalEn, "3 March 2027\n\nDear Ms Brown,\nthank you.\nKind regards", WritingCheck.OPENING),
                "a date before the greeting");
        ok(!WritingTest.formOk(formal, "Betreff: Kündigung\nHallo,\nich kündige.\nMit freundlichen Grüßen", WritingCheck.OPENING),
                "still: a wrong greeting after Betreff");
        eq("Sehr geehrte Damen und Herren,", WritingCheck.openingLine("Betreff: X\n\nSehr geehrte Damen und Herren,\nText"), "the opening line");
        eq("Liebe Anna,", WritingCheck.openingLine("Liebe Anna,\nwie geht's?"), "no subject: the first line");
    }

    /**
     * After a second review: what the stricter check of 1.85 had stopped finding is found again (the verb after
     * adverbs, nicht, pronouns and short phrases; er habe as a sentence of its own; her last week; gebacken; es
     * sind kalt), and correct sentences with words between the subject and the verb stay without a word.
     */
    static void restored(LearnerCheck.Words w) {
        String[] right = {
                "Ich bleibe zu Hause, weil ich heute keine Zeit habe.",
                "Ich weiß, dass er immer müde ist.",
                "Ich bin traurig, weil ich dich sehr vermisse.",
                "Ich frage mich, ob sie mich noch liebt.",
                "Ich rufe dich an, wenn ich zu Hause angekommen bin.",
                "Ich komme nicht, weil ich heute arbeiten muss.",
                "Ich komme nicht, weil ich nicht kommen kann.",
                "Er sagt, dass er heute krank ist.",
                "Ich glaube, dass du auch müde bist.",
                "Ich bin müde, weil ich gestern nicht gut geschlafen habe.",
                "Ich bleibe hier, weil ich am Wochenende keine Zeit habe.",
                "Ich lerne Deutsch, weil ich in Deutschland studieren will.",
                "Wir freuen uns, weil wir morgen nach Hamburg fahren.",
                "Ich bin froh, weil ich endlich eine Wohnung habe.",
                "Ich weiß, dass sie mich nicht liebt.",
                "Ich hoffe, dass er morgen auch kommt.",
                "Er weiß, dass ich ihn sehr mag.",
                "Sie fragt, ob ich ihr morgen helfen kann.",
                "Ich glaube, dass wir heute noch viel lernen müssen.",
                "Ich bleibe, bis du wieder gesund bist.",
                "Er wartet, bis der Bus endlich kommt.",
                "Ich warte, bis der Zug ankommt.",
                "Bis der Zug ankommt, warte ich.",
                "Wenn ich morgen Zeit habe, besuche ich dich.",
                "Obwohl ich heute krank bin, gehe ich zur Arbeit.",
                "Weil er immer zu spät kommt, ist der Chef sauer.",
                "Ich weiß nicht, ob er heute schon gegessen hat.",
                "Sie sagt, dass sie gestern im Kino war.",
                "Er erzählt, dass er letzte Woche in Berlin gewesen ist.",
                "Ich glaube, dass es morgen regnen wird.",
                "Ich hoffe, dass ihr bald wieder kommt.",
                "Das ist der Mann, der immer hier wohnt.",
                "Das ist die Frau, die ich gestern gesehen habe.",
                "Der Junge, der jetzt Fußball spielt, ist mein Bruder.",
                "Das Buch, das ich gerade lese, ist spannend.",
                "Die Leute, die heute kommen, sind nett.",
                "Ich weiß, dass du mich nicht verstehst.",
                "Weil wir heute frei haben, gehen wir schwimmen.",
                "Wenn es morgen nicht regnet, machen wir ein Picknick.",
                "Ich bin glücklich, weil du jetzt hier bist.",
                "Er ist müde, weil er gestern lange gearbeitet hat.",
                "Ich frage, ob du mir morgen helfen kannst.",
                "Sie glaubt, dass ihr Bruder heute nicht kommt.",
                "Ich weiß, dass meine Mutter immer früh aufsteht.",
                "Als ich gestern nach Hause kam, war niemand da.",
                "Nachdem ich heute gegessen hatte, ging ich spazieren.",
                "Bevor ich morgen fahre, rufe ich dich an.",
                "Seit ich in Berlin wohne, lerne ich Deutsch.",
                "Sobald ich zu Hause bin, schreibe ich dir.",
                "Damit wir nicht zu spät kommen, nehmen wir ein Taxi.",
                "Ich weiß, dass er mich gern hat.",
                "Ich bin sicher, dass sie es schon weiß.",
                "Er sagt, dass er mir das Buch morgen gibt.",
                "Ich glaube, dass er das nicht machen will.",
                "Ich weiß, dass du heute nach Hause gehst.",
                "Weil ich dich liebe, bleibe ich hier.",
                "Ich denke, dass Deutsch nicht so schwer ist.",
                "Ich hoffe, dass ich bald eine neue Arbeit finde.",
                "Er fragt, ob wir heute Abend ins Kino gehen.",
                "Weil sie gestern krank war, ist sie heute zu Hause geblieben.",
                "Ich weiß, dass wir uns bald wiedersehen.",
                "Ich glaube, dass sie sich heute freut.",
                "Weil ich mich heute nicht gut fühle, bleibe ich im Bett.",
                "Er sagte, er habe keine Zeit.",
                "Er meinte, er komme später.",
                "Sie sagte: Er habe kein Geld.",
                "Er habe keine Zeit, sagte er.",
                "Man nehme zwei Eier und etwas Mehl.",
                "Es sei denn, du kommst mit.",
                "Sie sagt, dass sie immer arbeitet wie eine Maschine.",
                "Ich hoffe, dass wir nie werden wie unsere Eltern.",
                "Ich weiß, dass er nie ist wie die anderen.",
                "Ich glaube, dass sie gern isst wie wir.",
                "Der Zeuge habe den Mann nicht gesehen.",
                "Die Firma habe angeblich viel Geld verloren.",
                "Er lebe hoch!",
                "Der Herr segne dich.",
                "Es waren spät abends noch viele da.",
                "Es sind schön viele gekommen.",
                "Ich warte hier, bis die Sonne untergeht.",
                "Wenn die Sonne untergeht, gehen wir nach Hause.",
                "Weil die Sonne untergeht, wird es kalt.",
                "Es ist kalt heute.",
                "Es sind kalte Tage.",
                "Es sind viele Leute hier.",
                "Er hat den Kuchen gebacken.",
                "Sie hat das Brot selbst gebacken.",
                "Ich warte, bis der Bus kommt.",
                "Während ich heute arbeite, schläft er.",
                "Während der Pause hat er gegessen.",
                "Bis die Kinder kommen, hat sie Zeit.",
                "Ich weiß, dass er heute eine Prüfung hat.",
                "Weil ich am Montag Geburtstag habe, feiern wir.",
                "Weil wir im Sommer immer nach Italien fahren, lerne ich Italienisch.",
                "Ich hoffe, dass du in Deutschland viele Freunde findest.",
                "Weil ich zu Hause bin, kann ich dir helfen.",
        };
        for (String r : right) eq("[]", String.valueOf(rules(r, w)), "right again: " + r);
        String[][] wrong = {
                {"Ich bleibe zu Hause, weil ich heute habe keine Zeit.", "Ich bleibe zu Hause, weil ich heute keine Zeit habe."},
                {"Ich komme nicht, weil ich heute muss arbeiten.", "Ich komme nicht, weil ich heute arbeiten muss."},
                {"Ich komme nicht, weil ich nicht habe Zeit.", "Ich komme nicht, weil ich nicht Zeit habe."},
                {"Ich komme nicht, weil ich nicht kann kommen.", "Ich komme nicht, weil ich nicht kommen kann."},
                {"Er sagt, dass er heute ist krank.", "Er sagt, dass er heute krank ist."},
                {"Ich weiß, dass er immer ist müde.", "Ich weiß, dass er immer müde ist."},
                {"Ich weiß, dass du auch bist müde.", "Ich weiß, dass du auch müde bist."},
                {"Ich bin müde, weil ich gestern habe nicht gut geschlafen.", "Ich bin müde, weil ich gestern nicht gut geschlafen habe."},
                {"Ich bleibe zu Hause, weil ich am Wochenende habe keine Zeit.", "Ich bleibe zu Hause, weil ich am Wochenende keine Zeit habe."},
                {"Ich lerne Deutsch, weil ich in Deutschland will studieren.", "Ich lerne Deutsch, weil ich in Deutschland studieren will."},
                {"Ich bin froh, weil wir morgen fahren nach Hamburg.", "Ich bin froh, weil wir morgen nach Hamburg fahren."},
                {"Ich bin froh, weil ich endlich habe eine Wohnung.", "Ich bin froh, weil ich endlich eine Wohnung habe."},
                {"Ich rufe dich an, wenn ich zu Hause bin angekommen.", "Ich rufe dich an, wenn ich zu Hause angekommen bin."},
                {"Ich weiß, dass ich dich vermisse sehr.", "Ich weiß, dass ich dich sehr vermisse."},
                {"Ich frage mich, ob sie mich liebt noch.", "Ich frage mich, ob sie mich noch liebt."},
                {"Ich weiß, dass sie mich liebt nicht.", "Ich weiß, dass sie mich nicht liebt."},
                {"Ich warte, bis der Bus kommt nicht.", "Ich warte, bis der Bus nicht kommt."},
                {"Bis der Zug kommt an, warte ich.", "Bis der Zug ankommt, warte ich."},
                {"Er hat den Kuchen gebackt.", "Er hat den Kuchen gebacken."},
        };
        for (String[] x : wrong) eq(x[1], EngineFixTest.fixed(x[0], w), "found again: " + x[0]);
        for (String r : new String[]{
                "She has enjoyed her last holiday.",
                "She has spent her last week in Paris.",
                "This is the last time I have seen him.",
                "It is the first time I have been here.",
                "He has lost his last chance.",
                "I have seen her many times.",
                "I have known her since last year.",
                "She has finished her last trip.",
                "They have sold their last car.",
                "I have read the last chapter.",
                "Last time, we went to the beach.",
                "At last I have found it.",
                "We have had a great time.",
                "She has eaten her last apple.",
                "I have told her about last week.",
                "Compared to last time, I have improved a lot.",
                "Unlike last year, we have planned everything.",
                "I have learned more than last time.",
                "Since last summer I have lived in Berlin.",
                "I have been here since last Christmas.",
                "My sister has spent her last years in Spain.",
                "She has packed her last summer clothes.",
                "I have bought a present for her last birthday.",
                "It has been a great trip.",
                "Over the last decade, prices have risen.",
                "They have won every game this season.",
                "The phone I bought last week has stopped working.",
                "Compared with last year, prices have risen sharply.",
                "The man I met yesterday has called me.",
                "The book she lent me two days ago has disappeared.",
                "He has told me that he saw her last week.",
                "He has said that he met her last week.",
                "I have told him what happened last time.",
                "I have heard that he left last month.",
                "I have forgotten what I did last weekend.",
                "She has asked me where I was last Friday.",
        })
            eq(0, EnglishCheck.check(r).size(), "right again: " + r);
        for (String x : new String[]{
                "I have seen her last week.",
                "I have called her last night.",
                "We have visited her last summer.",
                "We have been to Spain last holiday.",
                "I have visited my aunt last Christmas.",
                "She has gone to London last vacation.",
                "I have seen him last Easter.",
                "I have bought it last trip.",
        })
            eq(1, EnglishCheck.check(x).size(), "found again: " + x);
        // be after we, you, they: were
        List<Exercises.Issue> been = EnglishCheck.check("We have been there last year.");
        ok(been.size() == 1 && been.get(0).replacements.contains("were"), "we have been … last year: were " + been);
        List<Exercises.Issue> was = EnglishCheck.check("I have been there last year.");
        ok(was.size() == 1 && was.get(0).replacements.contains("was"), "I have been … last year: was " + was);
    }

    static List<String> rules(String s, LearnerCheck.Words w) {
        List<String> out = new ArrayList<>();
        for (Exercises.Issue i : LearnerCheck.check(s, Lang.DE, w))
            out.add(i.rule + " " + s.substring(i.offset, Math.min(s.length(), i.offset + i.length)) + " → " + i.replacements);
        return out;
    }
}
