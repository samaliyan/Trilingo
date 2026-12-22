package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What kind of letter a German letter is. A word alone does not say it: "bewilligt" stands in an approval and in "kann
 * leider nicht bewilligt werden", "Rechnung" in "Dies ist keine Rechnung", "Kündigung" in a list of papers to send. So each
 * sentence is read clause by clause for what is granted or refused, whether that is denied, tied to a condition or only for a
 * part; and every other word counts only where it is neither denied nor asked for nor merely threatened. What stays doubtful
 * is said to be doubtful: never the good news on a guess. Pure Java.
 */
final class LetterKinds {
    private LetterKinds() {
    }

    private static Pattern p(String s) {
        return LetterTimes.words(s);
    }

    private static boolean has(Pattern p, String s) {
        return p.matcher(s).find();
    }

    // ------------------------------------------------------------------ words

    /** A negation ("nicht nur … sondern auch" is none). */
    private static final Pattern NO = p("\\b(?:nicht(?!\\s+(?:nur|zuletzt)\\b)|kein(?:e[nmrs]?)?|nie|niemals|weder|keinesfalls|keineswegs|nichts)\\b");
    private static final Pattern NOT_YET = p("\\b(?:noch|bisher|bislang)\\s+(?:nicht|kein(?:e[nmrs]?)?)\\b|\\bnicht\\s+ohne\\b|\\berst\\s+(?:nach|dann)\\b");
    private static final Pattern NO_LONGER = p("\\bnicht\\s+(?:mehr|weiter|länger)\\b|\\bkeine?n?\\s+weitere[nr]?\\b");
    private static final Pattern NOT_ALL = p("\\bnicht\\s+(?:in\\s+(?:voller|der\\s+beantragten|vollem|ganzer)|vollständig|ganz\\b|komplett|(?:für\\s+)?(?:den|die|das)\\s+(?:gesamte|ganze)|alle\\b|alles\\b|jede)");
    private static final Pattern PART = p("\\b(?:teilweise|teils|zum\\s+teil|(?:nur\\s+)?(?:ein|einen|einem)\\s+teil|anteilig|nur|lediglich|gekürzt\\p{L}*|geringer\\p{L}*|niedriger\\p{L}*)\\b|\\b(?:an)?statt\\s+(?:der|des|wie)\\s+(?:\\p{L}+\\s+)?beantragt|\\babweichend\\s+von\\s+ihrem\\s+antrag|\\bvon\\s+(?:den|der|ihren|dem)\\s+(?:beantragten|geforderten|eingereichten|geltend\\s+gemachten)\\b|(?<![0-9,])[0-9]{1,2}\\s*(?:%|prozent)|\\b(?:höchstens|maximal|höchstbetrag\\p{L}*)\\b|\\bbis\\s+zu\\s+(?:einem\\s+betrag|einer\\s+höhe|[0-9.,]+\\s*(?:€|euro))|\\b(?:in)?soweit\\b|\\berst\\s+ab\\b");
    private static final Pattern REST = p("\\bim\\s+übrigen\\b|\\bim\\s+weiteren\\b|\\bdarüber\\s+hinaus\\b|\\bnicht\\s+jedoch\\b|\\bjedoch\\s+nicht\\b|\\baber\\s+nicht\\b|\\bnicht\\s+aber\\b");
    /** "Den Restbetrag müssen Sie selbst tragen": what was granted before it is not all. */
    private static final Pattern REST_IS_YOURS = p("\\b(?:rest|rest(?:betrag|kosten|summe)|übrigen?|differenz|unterschiedsbetrag|verbleibende\\p{L}*|mehrkosten|darüber\\s+hinausgehende\\p{L}*)\\b.*\\b(?:tragen|zahlen|bezahlen|übernehmen|aufkommen|aufbringen)\\b");
    /** What the reader is asked to give: "Bitte erteilen Sie uns Ihre Zustimmung", "Ihre Zustimmung gilt als erteilt". */
    private static final Pattern READER_GIVES = p("\\b\\p{L}+en\\s+sie\\s+(?:uns|mir)\\b|\\b(?:erkennen|bewilligen|gewähren|genehmigen|erteilen|verlängern|entsprechen)\\s+sie\\b|\\bihre[rn]?\\s+(?:\\p{L}+\\s+)?(?:zustimmung|einwilligung|einverständnis\\p{L}*|zusage)\\b|\\bvon\\s+ihnen\\b.*\\b(?:zustimmung|einwilligung|zusage)\\b");
    /**
     * What makes a grant the decision in the reader's own case: the office speaks, the reader is spoken to, their application, a
     * sum or a day. "Wohngeld wird nur auf Antrag gewährt" has none of it: a rule, no answer.
     */
    private static final Pattern FOR_YOU = p("\\b(?:wir|ich|uns|ihnen|sie|ihr(?:e[nmrs]?)?|hiermit)\\b|\\b(?:de[rmsn]|diese[rmsn])\\s+(?:o\\.\\s?g\\.\\s+)?(?:(?:antrag|widerspruch|einspruch)(?:e?s)?|kind|sohn|tochter)\\b|[0-9]\\s*(?:€|euro|%|prozent)|\\b(?:vom|ab)\\s+(?:dem\\s+)?[0-9]{1,2}\\.");
    /** ("Ab dem 01.04. werden Zuschüsse nur noch online bewilligt": a day, but nobody spoken to) */
    private static final Pattern BY_DAY = p("^\\s*(?:vom|ab|seit)\\s+(?:dem\\s+)?[0-9]{1,2}\\."), TO_YOU = p("\\b(?:wir|ich|uns|ihnen|sie|ihr(?:e[nmrs]?)?|hiermit|antrag)\\b");
    /** The thing itself with its article ("Die Kosten für die Kur werden übernommen"), and the words that make a rule of it. */
    private static final Pattern THE_THING = p("^\\s*(?:und\\s+|auch\\s+)?(?:die|der|das|den)\\s+(?:beantragte[nrs]?\\b|(?:\\p{L}+\\s+)?\\p{L}*(?:erstausstattung|kosten|leistung(?:en)?|förderung|bewilligung|erlaubnis|genehmigung|geld|zuschuss|befreiung|miete|stundung|ratenzahlung)\\b)"),
            A_RULE = p("\\b(?:nur|frühestens|stets|immer|häufig|meist|oft|jeweils|je\\s+nach|soweit|solange)\\b");
    /** Only asked for or wished: "Sie haben beantragt, dass die Kosten übernommen werden". */
    private static final Pattern WISH = p("\\b(?:beantragt(?:en)?|begehren|begehrt|wünschen|gewünscht|gebeten|ziel|fordern|gefordert|verlangen|verlangt)\\b");
    /** Somebody else's case, or a cost that is the reader's: "der Antrag Ihres Mannes", "übernimmt der Antragsteller". */
    private static final Pattern NOT_YOURS = p("\\b(?:antrag|widerspruch|einspruch|klage)\\s+(?:des|der)\\s+(?:kläger\\p{L}*|beklagten|gegenseite|vermieter\\p{L}*|nachbar\\p{L}*|arbeitgeber\\p{L}*|antragsgegner\\p{L}*|gläubiger\\p{L}*)\\b"
            + "|\\b(?:antrag|widerspruch|einspruch)\\s+(?:ihres|ihrer)\\s+(?:(?:ehe|ex-?)?(?:mannes|frau|gatten|gattin|partners|partnerin)|nachbar\\p{L}*|mitbewohner\\p{L}*|bruders|schwester|arbeitgebers|vermieters)\\b"
            + "|\\b(?:übernimmt|übernehmen|trägt)\\s+(?:der|die|das)\\s+(?:antragsteller\\p{L}*|schuldner\\p{L}*|mieter\\p{L}*|käufer\\p{L}*|verursacher\\p{L}*|kunden?|absender\\p{L}*|teilnehmer\\p{L}*|eltern|versicherten?)\\b"
            + "|\\bvon\\s+ihnen\\b.*\\bzu\\s+(?:übernehmen|tragen|zahlen)\\b");
    /** What somebody told the office ("Ihr Bruder hat angegeben, dass …"), and what the reader should have allowed by another. */
    private static final Pattern REPORTED = p("\\b(?:angegeben|erfahren|behauptet|vorgetragen|angaben|kenntnis)\\b|\\buns\\b(?!\\s*,).*\\b(?:mitgeteilt|informiert|erklärt|mit)\\b"),
            LET = p("\\b(?:zu\\s+lassen|lassen\\s+sie)\\b"), CAUSE = p("^\\s*(?:da|weil|obwohl|obgleich|obschon|während|nachdem|seit|seitdem|(?:(?:unter|für|in|mit|ab|bis|von|zu|aus)\\s+)?(?:welche[mnrs]?|wann|warum|weshalb|wie|wofür|wozu))\\b"),
            AIM = p("^\\s*(?:damit\\s+(?:wir|ich|ihnen|ihr\\p{L}*|die|der|das|sie)|um)\\b.*\\bkönnen\\b"), PERHAPS = p("\\b(?:möglicherweise|eventuell|gegebenenfalls|vielleicht|unter\\s+umständen|voraussichtlich)\\b|\\b(?:ggf|evtl)\\.");
    private static final Pattern POSSIBLE = p("\\b(?:kann|können)\\b.*\\bwerden\\b");
    private static final Pattern YOUR_REQUEST = p("\\b(?:ihre[mnrs]?|ihr|dem|der)\\s+(?:\\p{L}+\\s+)?" + "(?:antrag|widerspruch|einspruch|wunsch|bitte|anliegen|gesuch|weiterbewilligungsantrag)\\b");
    private static final Pattern SORRY = p("\\bleider\\b|\\bbedauerlich\\p{L}*|\\bbedauern\\b");

    private static final String REQUEST = "(?:antrag|antrags|anliegen|wunsch|begehren|bitte|gesuch|widerspruch|widerspruchs|einspruch|ersuchen|weiterbewilligungsantrag)";
    private static final String PERMIT = "(?:aufenthalts\\p{L}+|niederlassungserlaubnis|\\p{L}*erlaubnis|\\p{L}*genehmigung|visum|duldung|fiktionsbescheinigung|(?:kosten)?zusage|zustimmung|einbürgerungszusicherung)";
    /** Something granted, whatever else its clause says. */
    private static final Pattern GRANT = p(
            // (not "die bewilligten Leistungen": that names them only)
            "\\b(?:bewillig(?:t|en|e)|weiterbewilligt|gewähr(?:t|en|e)|genehmig(?:t|en|e)|zugesagt|zuerkannt|zugesprochen|anerkannt|anerkennen|stattgegeben|stattgeben|stattzugeben|abgeholfen)\\b|\\b(?:bewilligung|gewährung)\\b.*\\berfolgt\\b"
                    + "|\\b(?:geben|gebe|gibt)\\b.*\\bstatt\\b|\\berkennen\\b.*\\ban\\b|\\b(?:zusage|zustimmung|genehmigung|erlaubnis)\\b.*\\bgeben\\b"
                    + "|\\b(?:aufenthalt|einreise|untervermietung)\\b.*\\b(?:gestattet|erlaubt|gestatten|erlauben)\\b|\\bihre[nr]?\\s+(?:wunsch|bitte)\\b.*\\berfüllen\\b"
                    + "|\\b(?:ihrem|ihrer|dem|der|diesem|dieser)\\s+(?:\\p{L}+\\s+)?" + REQUEST + "\\b.*\\b(?:entsprochen|entsprechen|entspreche|nachkommen|nachgekommen|zustimmen|zugestimmt|gefolgt|folgen)\\b"
                    + "|\\b(?:entsprechen|entspreche|stimmen|stimme|folgen)\\s+(?:wir\\s+|ich\\s+)?(?:gerne?\\s+)?(?:ihrem|ihrer)\\s+(?:\\p{L}+\\s+)?" + REQUEST + "\\b"
                    + "|\\b" + PERMIT + "\\b.*\\b(?:erteilt|verlängert|ausgestellt|erteilen|verlängern)\\b|\\b(?:erteilen|verlängern|erteile|verlängere)\\b.*\\b" + PERMIT + "\\b"
                    + "|\\b(?:kosten|behandlungskosten|kostenanteil)\\b.*\\b(?:übernehmen|übernommen|übernimmt|zu\\s+übernehmen)\\b|\\b(?:übernehmen|übernimmt)\\b.*\\bkosten\\b"
                    + "|\\bvon\\s+(?:der|den|allen)\\s+(?:\\p{L}*zuzahlung\\p{L}*|\\p{L}*beitrags?pflicht|\\p{L}*beitrag|\\p{L}*gebühr(?:en)?|\\p{L}*steuer|zahlung)\\b.*\\b(?:befreit|befreien)\\b"
                    + "|\\b(?:kindergeld|elterngeld|wohngeld|pflegegrad|ausbildungsförderung|leistungen)\\b.*\\bfestgesetzt\\b"
                    + "|\\b(?:kind|sohn|tochter|sie)\\b.*\\b(?:schule|gymnasium|kita|kindergarten|kindertagesstätte|klasse|einrichtung|kurs)\\b.*\\baufgenommen\\b"
                    + "|\\bplatz\\b.*\\b(?:anbieten|zugeteilt|erhalten|bekommen)\\b|\\bbieten\\b.*\\bplatz\\b.*\\ban\\b"
                    + "|\\b(?:widerspruch|einspruch|klage)\\b.*\\b(?:hat(?:te)?\\s+(?:in\\s+vollem\\s+umfang\\s+)?erfolg|ist\\s+(?:zulässig\\s+und\\s+)?begründet|war\\s+erfolgreich)\\b"
                    + "|\\banspruch\\b(?=.*\\b(?:besteht|haben|hat)\\b)|\\b(?:besteht|haben|hat)\\b.*\\banspruch\\b");
    /** Words that sound like a grant but give the reader nothing to decide on: time, access, a discount, travel. */
    private static final Pattern NO_GRANT = p("\\b(?:frist|zahlungsaufschub|akteneinsicht|einsicht|gehör|skonto|rabatt|nachlass|zugang|schutz|fahrt\\p{L}*|reise\\p{L}*|anreise|anfahrt|haftung|rechtsanspruch)\\b");
    /** A right only named ("Ihr Anspruch auf Leistungen besteht aus …"): it grants nothing by itself. */
    private static final Pattern ONLY_RIGHT = p("^(?!.*\\b(?:bewillig|gewähr|genehmig|zugesagt|zuerkannt|zugesprochen|anerk|stattg|gestatt|erfüllen|entsproch|entsprech|erteilt|verlängert|übern|befreit|festgesetzt|aufgenommen|platz)).*\\banspruch\\b");
    /** Something refused. */
    private static final Pattern REFUSE = p(
            "\\b(?:abgelehnt|ablehnen|abzulehnen|abgewiesen|abweisen|abzuweisen|zurückgewiesen|zurückweisen|zurückzuweisen|verworfen|versagt|versagen|zu\\s+versagen|aberkannt)\\b"
                    + "|\\b(?:lehnen?\\s+(?:wir|ich)|(?:wir|ich)\\s+lehnen?|lehnt|weisen\\s+wir|wir\\s+weisen)\\b.*\\b(?:ab|zurück)(?=\\s*[.!:]?\\s*$|\\s*[-–(]|\\s+(?:und|oder|am|um|zum|zur|bis|im|in|mit|da|weil|z\\.)(?:\\s|$))"
                    + "|\\b(?:widerspruch|einspruch|klage|antrag)\\b.*\\b(?:unbegründet|erfolglos|unzulässig)\\b"
                    + "|\\b(?:antrag|widerspruch|einspruch|klage|bewerbung)\\b.*\\b(?:keinen|nicht|ohne)\\s+(?:\\p{L}+\\s+)?erfolg(?:reich)?\\b|\\bnicht\\s+(?:bewilligungs|genehmigungs|förder|erstattungs)fähig\\b"
                    + "|\\b(?:übernahme|kostenübernahme|bewilligung|verlängerung|genehmigung|förderung|erstattung|zusage|stundung|ratenzahlung)\\b.*\\bnicht\\s+(?:in\\s+frage|infrage)\\b"
                    + "|\\banderen?\\s+bewerber\\p{L}*\\b.*\\bentschieden\\b|\\bnicht\\s+(?:berücksichtig(?:t|en)|anbieten)\\b|\\bvon\\s+(?:einer|der)\\s+(?:bewilligung|genehmigung|verlängerung|förderung)\\b.*\\b(?:absehen|abgesehen)\\b"
                    + "|\\b(?:bewilligung|verlängerung|erteilung|kostenübernahme|übernahme|genehmigung|aufnahme|zahlung|auszahlung|gewährung|weiterbewilligung|anerkennung|förderung|befreiung|erstattung|ratenzahlung|stundung|ermäßigung|einbürgerung)\\b.*\\b(?:nicht\\s+möglich|nicht\\s+in\\s+betracht|ausgeschlossen)\\b"
                    + "|\\bstehen\\b.*\\bihnen\\b.*\\b(?:nicht|keine)\\b.*\\bzu\\b|\\bihnen\\b.*\\bstehen\\b.*\\b(?:nicht|keine)\\b.*\\bzu\\b|\\bmüssen\\b.*\\bihnen\\b(?!.*termin).*\\babsagen\\b"
                    + "|\\bnicht\\s+anspruchsberechtigt\\b|\\bvoraussetzungen\\b.*\\bnicht\\b.*\\b(?:erfüllt|erfüllen|vor|vorliegen|gegeben)\\b|\\b(?:nicht|keine)\\b.*\\bvoraussetzungen\\b.*\\b(?:erfüllt|erfüllen|vor|vorliegen|gegeben)\\b|\\b(?:erfüllen|erfüllt)\\b.*\\bvoraussetzungen\\b.*\\bnicht\\b"
                    + "|\\babsage\\b.*\\berteilen\\b|\\bmüssen\\b.*\\babsagen\\b(?=.*\\bbewerbung\\b)");
    /** What refuses only itself: "Wir lehnen jede Haftung ab". */
    private static final Pattern NO_REFUSAL = p("\\b(?:haftung|verantwortung|barzahlung|gewährleistung|garantie|werbung)\\b");
    private static final Pattern REFUSAL_NOUN = p("\\b(?:ablehnung|ablehnungsbescheid(?:e?s)?|versagung|versagungsbescheid(?:e?s)?|zurückweisung)\\b");
    private static final Pattern REFUSAL_HEAD = p("\\b(?:ablehnung(?!\\s+(?:ist|wird|wurde|kann))|ablehnungsbescheid|versagung(?:sbescheid)?|zurückweisung|absage)\\b");
    private static final Pattern GRANT_HEAD = p("\\b(?:bewilligungsbescheid|bewilligung|weiterbewilligung|genehmigung|(?:kosten)?zusage|kostenübernahmeerklärung|abhilfebescheid|anerkennungsbescheid)\\b(?=\\s*$|\\s*[:(]|\\s+(?:von|der|des|über|für|nach|zur|einer|eines|ihre[rsn]?)\\b)");
    private static final Pattern NO_NEED = p("\\b(?:erforderlich|nötig|notwendig)\\b");
    private static final Pattern HEAD_NOT = p("\\b(?:antrag|änderung|anhörung|beabsichtigt\\p{L}*|widerspruch\\p{L}*|aufhebung|rücknahme|widerruf|gegen|zum|vom|kopie|letzter?|aktueller?|prüfung|voraussetzung\\p{L}*)\\b");

    /** A paper or a decision of earlier: "mit Bescheid vom … wurden Ihnen Leistungen bewilligt". */
    private static final Pattern EARLIER = p("\\b(?:mit|durch|laut|gemäß|im|aus\\s+dem)\\s+(?:(?:unserem|dem|vorläufigem|vorläufigen|letzten|früheren)\\s+)*(?:\\p{L}*bescheid|schreiben|entscheidung)\\s+vom\\b|\\b(?:bisher|zunächst|zuletzt|ursprünglich|früher|seinerzeit|bereits)\\b");
    private static final Pattern PAST = p("\\b(?:wurden?|war|waren|hatten?|haben|hat|worden)\\b");

    /** A clause that makes the rest of its sentence depend on something. */
    private static final Pattern IF = p("^\\s*(?:(?:und|oder|aber|erst|nur|auch|selbst|jedoch)\\s+)*(?:wenn|falls|sofern|sobald|ob|bis|bevor|ehe|im\\s+falle?|nachdem)\\b|\\b(?:vorausgesetzt|unter\\s+der\\s+(?:voraussetzung|bedingung)|nur\\s+wenn|erst\\s+wenn)\\b");
    /** "Reichen Sie die Unterlagen nicht ein, können …": a condition that opens with its verb. */
    private static final Pattern VERB_FIRST = Pattern.compile("^\\s*(?!Bitte\\b)(?:\\p{Lu}\\p{Ll}+(?:en|n)\\s+(?:Sie|wir)\\b|(?:Sollten?|Wurden?|Kann|Können|War|Waren|Besteht|Bestehen|Fehlt|Fehlen|Geht|Gehen|Liegt|Liegen|Wird|Werden|Ist|Sind|Erfolgt|Erfolgen|Hat|Haben|Kommt|Bleibt|Bleiben)\\b)[^?]*,\\s*(?:so\\s+|dann\\s+)?"
            + "(?:wird|werden|kann|können|müssen|muss|droht|drohen|gilt|gelten|verlieren|verliert|entfällt|entfallen|erlischt|ist|sind|dürfen|darf|erhalten|bekommen|entscheiden|leiten|beantragen|kündigen|erheben|behalten|übergeben|verlängert|erhöht|entstehen|erlassen|erfolgt|stellen|sehen|haben|hat|geben)\\b");
    private static final Pattern OTHERWISE = p("\\b(?:andernfalls|anderenfalls|ansonsten|sonst|widrigenfalls)\\b");
    private static final Pattern PLANNED = p("\\b(?:beabsichtig\\p{L}*|erwägen|erwogen|(?<!nicht\\s)in\\s+betracht|in\\s+aussicht|vorgesehen|geplant)\\b");
    private static final Pattern MAY = p("\\b(?:kann|können|könnte|könnten|müssten|würde|würden|dürfte|dürften|ggf\\.?|gegebenenfalls|möglicherweise|eventuell)\\b");
    private static final Pattern DUTY = p("\\b(?:muss|müssen|darf|dürfen|sollte|sollten)\\b");
    /** The reader does it: "Sie haben das Angebot abgelehnt", "Lehnen Sie …". */
    private static final Pattern READER_REFUSES = Pattern.compile("(?:^|[,;]\\s*|\\b(?:bitte|Bitte|haben|hatten|oder|und|wenn|Wenn|dass)\\s+)(?:Lehnen\\s+|lehnen\\s+)?Sie\\b(?!\\s+als\\b).*\\b(?:haben|hatten|abgelehnt|ablehnen|ab|anerkannt|genehmigt|genehmigen|bewilligen|übernehmen)\\b|(?<!\\p{L})(?:übernehmen|genehmigen|tragen)\\s+Sie\\b");
    /** How things are in general, or were wrongly: "Leistungen werden grundsätzlich nur für zwölf Monate bewilligt". */
    private static final Pattern IN_GENERAL = p("\\b(?:grundsätzlich|generell|in\\s+der\\s+regel|normalerweise|üblicherweise)\\b"), REMARK = p("\\b(?:beachten\\s+sie|weisen\\s+(?:wir\\s+)?(?:sie\\s+)?darauf\\s+hin|zur\\s+information)\\b");
    private static final Pattern WRONGLY = p("\\b(?:zu\\s+unrecht|zu\\s+hohe?[nrs]?|zu\\s+viel|überhöht\\p{L}*|fehlerhaft|irrtümlich|versehentlich|rechtswidrig)\\b");
    /** Boxes to tick: "bewilligt ☐ abgelehnt ☒" reads the same as its opposite once the boxes are lost. */
    private static final Pattern BOX = Pattern.compile("[\u2610-\u2612\u25A0\u25A1\u25CB\u25CF\u2713-\u2718]");
    private static final Pattern REASON_CLAUSE = p("^\\s*(?:da|weil|obwohl|obgleich|nachdem|wenn|falls|sofern|soweit|obschon|während)\\b");
    private static final Pattern READER_PASSIVE = p("\\b(?:wird|werden|wurden?|worden|ihnen)\\b");

    private static final Pattern WAITING = p("\\bnoch\\s+nicht\\s+(?:entschieden|abschließend|bearbeitet|geprüft|möglich)|\\bnoch\\s+keine\\s+entscheidung|\\beingangsbestätigung\\b|\\bprüfen\\s+(?:wir|(?:ihren|ihre|den|die)\\s+(?:antrag|unterlagen|angaben|widerspruch))\\b"
            + "|\\bwir\\s+prüfen\\b|\\b(?:wird|werden)\\s+(?:derzeit|zurzeit|zur\\s+zeit|noch|gerade|nun|jetzt|momentan)\\s+(?:\\p{L}+\\s+)?(?:geprüft|bearbeitet)\\b|\\bbearbeitung\\s+(?:ihres\\s+\\p{L}+\\s+)?(?:dauert|nimmt|kann)\\b|\\bbearbeitung\\b.*\\b(?:dauern|in\\s+anspruch\\s+nehmen|verzöger\\p{L}*)\\b|\\bbearbeitungszeit\\b|\\b(?:\\p{L}*übernahme|bewilligung|verlängerung|genehmigung|förderung)\\b.*(?<!nicht\\s)\\bmöglich,\\s+(?:wenn|sofern|sobald|falls)\\b|\\bwarteliste\\b"
            + "|\\büber\\s+(?:ihren|den)\\s+" + REQUEST + "\\s+(?:\\p{L}+\\s+)?(?:entscheiden|entschieden\\s+wird|wird\\s+\\p{L}*\\s*entschieden)\\b");

    private static final String BENEFIT = "\\b(?:\\p{L}*bewilligung(?:sbescheids?)?|bescheid|entscheidung|leistung(?:en)?|zahlung(?:en)?|\\p{L}*geld(?:es|s)?|aufenthalts\\p{L}+|\\p{L}*erlaubnis|\\p{L}*genehmigung|duldung|förderung|befreiung|rente|versicherungsschutz|mitgliedschaft|unterstützung|regelbedarf)\\b";
    private static final Pattern STOP = p(BENEFIT + ".*\\b(?:aufgehoben|widerrufen|zurückgenommen|eingestellt|entzogen|gemindert|gekürzt|beendet|entfällt|entfallen|erloschen|erlischt)\\b"
            + "|\\b(?:heben|widerrufen|nehmen|stellen|kürzen|mindern|entziehen)\\s+(?:wir|ich)\\b.*" + BENEFIT + "|\\b(?:wir|ich)\\s+(?:heben|widerrufen|nehmen|stellen|kürzen|mindern|entziehen)\\b.*" + BENEFIT + ".*(?:\\b(?:auf|zurück|ein)\\s*$|kürzen|mindern|widerrufen|entziehen)"
            + "|\\bsperrzeit\\b.*\\b(?:tritt|eingetreten|verhängt|ruht|dauert|festgestellt)\\b|\\bruht\\b.*\\banspruch\\b|\\banspruch\\b.*\\bruht\\b");
    private static final Pattern STOP_HEAD = p("\\b(?:aufhebungs(?:-|bescheid)|aufhebung|widerruf|rücknahme|einstellung|minderung|entziehung|sperrzeit(?:bescheid)?|leistungsminderung)\\b(?!\\p{L}*belehrung)");
    /** A claim against the reader taken back, or a case closed: "Das Verfahren wurde eingestellt", "Unsere Mahnung ist gegenstandslos". */
    private static final Pattern DROPPED = p("\\b\\p{L}*verfahren\\b.*\\beingestellt\\b"
            + "|\\b(?:mahnung|zahlungserinnerung|zahlungsaufforderung|bußgeldbescheid|mahnbescheid|ablehnung(?:sbescheid)?|(?:ablehnende|versagende)[rn]?\\s+(?:bescheid|entscheidung)|kündigung|forderung|rechnung|strafbefehl|rückforderung|pfändung|sperrzeit|erstattungsbescheid|versagungsbescheid|ausreiseaufforderung|abschiebungsandrohung)\\b.*"
            + "\\b(?:aufgehoben|zurückgenommen|gegenstandslos|hinfällig|storniert|irrtümlich|versehentlich|erledigt|zurückgezogen|nehmen\\s+wir\\s+.*zurück)\\b"
            + "|\\b(?:nehmen|ziehen)\\s+(?:wir|ich)\\b.*\\b(?:mahnung|bußgeldbescheid|kündigung|forderung|mahnbescheid|rückforderung|rechnung)\\b.*\\bzurück\\b");

    /** Papers the reader is asked for, or that are only mentioned: "eine Kopie der Kündigung", "Bitte legen Sie den Steuerbescheid vor". */
    private static final Pattern PAPERS = p("\\bkopien?\\b|\\bvorzulegen\\b|\\bvorlegen\\b|\\blegen\\s+sie\\b.*\\bvor\\b|\\bmitbringen\\b|\\bmitzubringen\\b|\\bbringen\\s+sie\\b|\\breichen\\s+sie\\b|\\beinzureichen\\b|\\beinreichen\\b|\\bnachreichen\\b|\\bsenden\\s+sie\\b|\\bschicken\\s+sie\\b|\\bbenötig\\p{L}+\\b|\\bfehl(?:t|en)\\b|\\bbeifügen\\b|\\bhochladen\\b|\\bfügen\\s+sie\\b");
    private static final Pattern LIST_STARTS = p("\\b(?:unterlagen|nachweise|dokumente|papiere|kopien|folgendes)\\b[^.]*:\\s*$|\\bbenötigen\\b[^.]*:\\s*$|\\b(?:mitbringen|vorlegen|ein|vor|mit)\\s*:\\s*$");
    private static final Pattern ITEM = Pattern.compile("^\\s*(?:[-–•*·▪]|\\(?[0-9a-z]{1,2}[.)])\\s*\\S");
    private static final Pattern THREAT = p("\\bandernfalls\\b|\\banderenfalls\\b|\\bansonsten\\b|\\bsonst\\b|\\bwidrigenfalls\\b|\\bdroh(?:t|en)\\b|\\bbehalten\\s+wir\\s+uns\\b|\\brechnen\\b|\\bbeantragen\\b|\\bbeantragt\\s+werden\\b|\\beinleiten\\b|\\beingeleitet\\s+werden\\b|\\bleiten\\s+wir\\b"
            + "|\\b(?:wird|werden)\\b.*\\b(?:erlassen|ergehen|folgen|kündigen|einleiten|übergeben|veranlassen|betreiben|eingeleitet)\\b|\\bkann\\b|\\bkönnen\\b|\\bkönnten?\\b|\\bvermeiden\\b|\\bnach\\s+fruchtlosem\\b");

    // ------------------------------------------------------------------ sentences

    private static final class Sentence {
        final String s;
        final List<String> clauses = new ArrayList<>();
        /** A line of its own without a verb ("Ablehnung Ihres Antrags"), one of a list of papers, one tied to a condition. */
        final boolean head, item, condition;

        Sentence(String s, boolean item) {
            this.s = s;
            this.item = item;
            split(s, clauses);
            boolean c = VERB_FIRST.matcher(s).find();
            for (String x : clauses) if (has(IF, x)) c = true;
            condition = c;
            head = !item && s.length() <= 90 && !s.matches("(?s).*[.!?]\\s*$") && !VERB.matcher(s).find();
        }
    }

    private static final Pattern VERB = Pattern.compile("\\b(?:ist|sind|war|waren|wird|werden|wurden?|hat|haben|hatten?|kann|können|muss|müssen|soll|sollen|darf|dürfen|bitten?|[a-zäöüß]+(?:en)\\s+(?:wir|Sie|ich)|(?:[Ww]ir|[Ii]ch|Sie)\\s+[a-zäöüß]+)\\b");
    private static final Pattern FINITE = Pattern.compile("\\b(?:ist|sind|war|waren|wird|werden|wurden?|hat|haben|hatten?|kann|können|muss|müssen|soll|sollen|darf|dürfen|erhalten|bekommen|besteht|bestehen|erfolgt|erfolgen|gilt|bleibt|bleiben|dauert|liegt|liegen|entfällt|übernehmen|bewilligen|lehnen|[a-zäöüß]+en\\s+(?:wir|Sie))\\b");
    private static final Pattern CUT = Pattern.compile(",\\s+|;\\s*|:\\s+|\\s[-–]\\s|\\s(?=(?:und|aber|jedoch|doch|sondern|oder)\\s)");

    /** The clauses of a sentence: cut at its commas, and at "und", "aber" … when both sides have a verb of their own. */
    private static void split(String s, List<String> out) {
        Matcher m = CUT.matcher(s);
        int from = 0;
        while (m.find()) {
            if (m.start() < from) continue;
            boolean word = m.group().trim().isEmpty();
            if (word) {
                String next = s.substring(m.end());
                Matcher n = CUT.matcher(next);
                String piece = n.find(3) ? next.substring(0, n.start()) : next;
                boolean but = piece.matches("(?s)(?:aber|jedoch|doch|sondern)\\s.*");
                boolean own = piece.matches("(?s)(?:und|oder)\\s+(?:Sie|wir|ich|es|die|der|das|den|dem|ein|eine|einen|einem|Ihr|Ihre|Ihren|Ihnen|Ihrem|im|für|unser\\p{L}*|kein\\p{L}*|\\p{Lu}\\p{L}+)\\b.*") && FINITE.matcher(piece).find();
                if (!but && !own || !FINITE.matcher(s.substring(from, m.start())).find()) continue;
            }
            if (m.start() > from) out.add(s.substring(from, m.start()));
            from = word ? m.end() : m.end();
        }
        if (from < s.length()) out.add(s.substring(from));
    }

    private static List<Sentence> read(String t) {
        List<Sentence> out = new ArrayList<>();
        boolean list = false;
        for (int[] at : LetterTimes.sentences(t)) {
            String s = t.substring(at[0], at[1]).trim();
            boolean item = list && (ITEM.matcher(s).find() || s.length() <= 60 && !s.matches("(?s).*[.!?]") && !VERB.matcher(s).find());
            if (!item) list = false;
            out.add(new Sentence(s, item));
            if (LIST_STARTS.matcher(s).find()) list = true;
        }
        return out;
    }

    // ------------------------------------------------------------------ yes or no

    /** What the letter says about an application; the good and the bad are counted apart, so that "both" is seen. */
    private static final class Verdict {
        boolean granted, refused, partly, unclear, pending, stopped, dropped, mentioned;
        /** Refused earlier ("mit Bescheid vom … abgelehnt"): it counts only when nothing newer is said. */
        boolean refusedBefore;
        /** The rest is left to the reader: then what is granted is only a part. */
        boolean restIsYours;
    }

    private static final int NONE = 0, GRANTED = 1, REFUSED = 2, PARTLY = 3, UNCLEAR = 4, PENDING = 5, STOPPED = 6, BEFORE = 7;

    private static Verdict verdict(List<Sentence> all) {
        Verdict v = new Verdict();
        for (Sentence s : all) {
            if (s.item || s.s.endsWith("?")) continue;
            boolean tied = s.condition || has(OTHERWISE, s.s) || has(PLANNED, s.s);
            if (!tied && has(DROPPED, s.s) && !has(NO, s.s) && !has(MAY, s.s)) {
                v.dropped = true;
                continue;
            }
            if (has(BOX, s.s) && (has(GRANT, s.s) || has(REFUSE, s.s))) {
                v.unclear = true;
                continue;
            }
            if (s.head) {
                if (has(STOP_HEAD, s.s) && !has(p("\\bzum|vom|gegen|vertrag"), s.s)) v.stopped = true;
                else if (has(REFUSAL_HEAD, s.s) && !has(HEAD_NOT, s.s.replaceAll("(?i)\\bihre[sn]?\\s+antr[aä]g\\p{L}*(?:\\s+vom.*)?|\\bdes\\s+antrag\\p{L}*", ""))) v.refused = true;
                else if (has(GRANT_HEAD, s.s) && !has(HEAD_NOT, s.s) && !has(NO, s.s) && !has(STOP_HEAD, s.s)) v.granted |= !has(PART, s.s);
                else if (has(GRANT_HEAD, s.s) && has(NO, s.s) && !has(NO_NEED, s.s)) v.refused = true;
                else if (has(REFUSAL_NOUN, s.s)) v.mentioned = true;
                else if (has(GRANT, s.s) && has(NO, s.s) || has(REFUSE, s.s)) v.refused |= !tied && !has(HEAD_NOT, s.s.replaceAll("(?i)\\b(?:antrag|vom)\\b", ""));
                if (has(WAITING, s.s)) v.pending = true;
                continue;
            }
            if (!tied && stops(s)) {
                v.stopped = true;
                continue;
            }
            if (has(WAITING, s.s)) v.pending = true;
            if (!tied && has(REST_IS_YOURS, s.s)) v.restIsYours = true;
            boolean noBefore = false, grantBefore = false, any = false;
            for (int i = 0; i < s.clauses.size(); i++) {
                String c = s.clauses.get(i);
                int k = clause(s, c, i, tied, noBefore);
                if (k == GRANTED) v.granted = true;
                if (k == REFUSED) v.refused = true;
                if (k == PARTLY) v.partly = true;
                if (k == UNCLEAR) v.unclear = true;
                if (k == PENDING) v.pending = true;
                if (k == STOPPED) v.stopped = true;
                if (k == BEFORE) v.refusedBefore = true;
                // "Die Miete übernehmen wir, die Heizkosten nicht": a part without a verb of its own denies the same for itself
                if (k == NONE && grantBefore && (has(NO, c) && !FINITE.matcher(c).find() || has(REST, c) && has(NO, c) || has(PART, c) && !FINITE.matcher(c).find())) v.partly = true;
                if (k == NONE && i > 0 && has(NO_LONGER, c) && !FINITE.matcher(c).find() && has(GRANT, s.clauses.get(i - 1))) v.stopped = true;
                if (k == GRANTED || k == PARTLY) grantBefore = true;
                if (k != NONE) any = true;
                noBefore = has(NO, c) && !has(REASON_CLAUSE, c);
            }
            if (!any && has(REFUSAL_NOUN, s.s) && !has(PAPERS, s.s)) {
                if (tied || has(MAY, s.s) && !has(p("widerspr|einspr|klage"), s.s)) v.pending = true;
                else v.mentioned = true;
            }
        }
        if (v.granted && v.restIsYours) v.partly = true;
        return v;
    }

    private static boolean stops(Sentence s) {
        for (String c : s.clauses) if (has(STOP, c) && !has(NO, c) && !has(MAY, c)) return true;
        return false;
    }

    /** What clause {@code c} of {@code s} grants or refuses; {@code noBefore}: the clause before it has a negation. */
    private static int clause(Sentence s, String c, int i, boolean tied, boolean noBefore) {
        boolean refuse = has(REFUSE, c) && !has(NO_REFUSAL, c), grant = has(GRANT, c) && !has(NO_GRANT, c);
        // (its object may stand in the clause before: "Ihrem Antrag, die Miete zu senken, können wir nicht entsprechen")
        if (!grant && !refuse && i > 0 && has(p("\\b(?:entsprechen|entsprochen|nachkommen|zustimmen|zugestimmt|übernehmen|übernommen|verlängern|verlängert|erteilen|erteilt)\\b"), c)
                && has(GRANT, s.s) && !has(NO_GRANT, s.s)) grant = true;
        if (grant && has(READER_GIVES, c) && !has(p("\\b(?:wir|ich)\\b"), c)) grant = false;
        if (!refuse && !grant) return NONE;
        if (READER_REFUSES.matcher(c).find() && !has(READER_PASSIVE, c) && !has(p("\\b(?:wir|ich)\\b|\\banspruch\\b|\\bvoraussetzung|\\baufgenommen\\b|\\bplatz\\b"), c)) return NONE;
        boolean no = has(NO, c), clauseIf = has(IF, c) || i == 0 && s.clauses.size() > 1 && VERB_FIRST.matcher(s.s).find(), part = has(PART, s.s) && has(p("\\b(?:in)?soweit\\b"), s.s);
        boolean done = has(p("\\b(?:wurden?|haben|hat|ist|sind)\\b"), c) && !has(p("\\b(?:werden|wird|kann|können)\\b"), c);
        if (refuse) {
            boolean ground = has(p("\\bvoraussetzung|\\banspruchsberechtigt|\\bmöglich\\b|\\bnicht\\s+(?:berücksichtig|anbieten|in\\s+betracht|in\\s+frage|infrage|\\p{L}+fähig)|\\berfolg(?:reich)?\\b|\\bausgeschlossen\\b|\\bstehen\\b.*\\bzu\\b"), c);     // (these are refusals by their own "nicht")
            if (clauseIf || has(PLANNED, s.s) || has(OTHERWISE, s.s)) return PENDING;
            if (!ground && no || noBefore && has(p("\\b\\p{L}+zu\\p{L}+en\\b|\\bzu\\s+versagen\\b"), c)) return has(NOT_YET, c) ? PENDING : UNCLEAR;
            if (part) return PARTLY;
            if (has(MAY, c) && !ground || tied && !done && !ground) return PENDING;
            if (grant && !no) return PARTLY;
            if (has(EARLIER, c) && has(PAST, c)) return BEFORE;
            return has(p("\\b(?:teilweise|zum\\s+teil|teils|im\\s+übrigen|darüber\\s+hinaus)\\b"), c) ? PARTLY : REFUSED;
        }
        if (has(NOT_YOURS, c) || has(LET, c) || has(CAUSE, c) || i > 0 && has(p("^\\s*dass\\b"), c) && has(REPORTED, s.clauses.get(i - 1)) || has(WISH, s.s) && (has(p("^\\s*dass\\b"), c) || has(p("\\bzu\\s+\\p{L}+en\\b"), c))) return NONE;
        boolean right = has(ONLY_RIGHT, c);
        if (clauseIf) return right ? NONE : PENDING;
        if (has(NOT_YET, c)) return PENDING;
        // "Wir sehen uns nicht in der Lage, … zu genehmigen": the negation stands in the clause the infinitive hangs on
        boolean infinitive = has(p("\\bzu\\s+\\p{L}+en\\b|\\p{L}+zu\\p{L}+en\\b"), c);
        if (!no && noBefore && infinitive) return REFUSED;
        if (!no && noBefore && has(p("^\\s*dass\\b"), c)) return UNCLEAR;
        if (no) {
            if (has(NOT_ALL, c)) return PARTLY;
            if (has(NO_LONGER, c)) return STOPPED;
            return tied && has(MAY, c) && s.condition && !has(p("\\bnicht\\b.*\\b(?:bewilligt|gewährt|genehmigt|übernommen)"), c) ? PENDING : REFUSED;
        }
        if (has(A_RULE, c) && has(BY_DAY, c) && !has(TO_YOU, c)) return NONE;
        if (!has(FOR_YOU, c) && !(i > 0 && has(FOR_YOU, s.s)) && !has(WRONGLY, c) && !(has(THE_THING, c) && !has(A_RULE, s.s))) return NONE;
        if (right || has(IN_GENERAL, c) || has(p("^\\s*dass\\b"), c) && has(REMARK, s.s)) return NONE;
        if (has(WRONGLY, c)) return UNCLEAR;
        if (part) return PARTLY;
        if (tied && !done || has(AIM, c) || has(PERHAPS, c)) return PENDING;
        // ("Ihrem Antrag kann entsprochen werden" is a yes, "Ihnen können Leistungen gewährt werden" only a chance)
        if ((has(POSSIBLE, c) || i > 0 && has(POSSIBLE, s.s) && !has(FOR_YOU, c)) && !has(YOUR_REQUEST, c)) return PENDING;
        if (has(DUTY, c) || has(p("\\b(?:könnte|könnten|würde|würden|müssten)\\b"), c)) return PENDING;
        if (has(EARLIER, c) && has(PAST, c)) return NONE;
        if (has(PART, c)) return PARTLY;
        // "Leider … bewilligt" without a "nicht": a word was not read, or the good news has a catch
        return has(SORRY, s.s) ? UNCLEAR : GRANTED;
    }

    // ------------------------------------------------------------------ the other kinds

    private static final Pattern DENIED = p("\\bvorbehalt\\s+(?:der|einer)\\s+(?:\\p{L}+\\s+)?$|\\b(?:kein(?:e[nmrs]?)?|ohne|weder|noch|nicht\\s+um\\s+eine?|statt\\s+eine[rs]?|nicht\\s+als|keinerlei)\\s+(?:\\p{L}+\\s+){0,2}$");
    /** Only the reason for something else: "Aufgrund der Mieterhöhung ändern sich Ihre Leistungen". */
    private static final Pattern BECAUSE_OF = p("\\b(?:aufgrund|wegen|infolge|nach|durch|bei|vor)\\s+(?:der|die|einer|eine|ihrer|ihre)\\s+(?:\\p{L}+\\s+)?$");
    private static final Set<String> REASONS = new HashSet<>(Arrays.asList("rent", "notice", "invoice", "costs", "invitation"));
    private static final Pattern THIS = p("\\bdiese[rsnm]?\\s+$|\\b(?:gegen|mit)\\s+den\\s+$");
    private static final Pattern LATER = p("\\b(?:folgt|folgen|erhalten\\s+sie|bekommen\\s+sie|geht\\s+ihnen|senden\\s+wir\\s+ihnen|schicken\\s+wir\\s+ihnen|wird\\s+ihnen)\\b.*(?:\\b(?:später|separat|gesondert|nächste[nrs]?|demnächst|dann|zu|zugesandt|zugeschickt)\\b)?");
    /** Kinds that a letter may only announce: "… werden wir einen Mahnbescheid beantragen". */
    private static final Set<String> THREATENED = new HashSet<>(Arrays.asList("court_order", "enforcement", "seizure", "notice", "fine", "penal"));
    /** What the reader has or once got: these are asked for as papers. */
    private static final Set<String> AS_PAPER = new HashSet<>(Arrays.asList("invoice", "notice", "tax", "decision", "costs", "rent", "fine", "reminder", "summons", "invitation", "penal", "enforcement", "court_order"));

    private static final Pattern READER_ENDS = p("\\b(?:ihre|ihrer)\\s+(?:\\p{L}+\\s+)?kündigung\\b|\\bkündigungs(?:bestätigung|eingang)\\b|\\bkündigung\\s+(?:erhalten|bestätig\\p{L}*|eingegangen)");
    private static final Pattern MIGHT_END = p("\\bkündigungsfrist|\\b(?:können|kann|könnten|dürfen|möchten|wollen)\\b.*\\bkündig(?:en|ung)\\b|\\bkündigen\\s+sie\\b|\\bkündbar\\b|\\bgekündigt\\s+werden\\b|\\bwenn\\b.*\\bkündig|\\bbei\\s+(?:einer\\s+)?kündigung\\b|\\bvor\\s+(?:einer\\s+)?kündigung\\b");
    private static final Pattern EVENT = p("\\b(?:\\p{L}*termin|\\p{L}*termine|kurs|\\p{L}*unterricht|veranstaltung|sprechstunde|\\p{L}*untersuchung|\\p{L}*gespräch|elternabend|verhandlung|besichtigung|impfung|operation|ablesung|prüfung|treffen|einladung)\\b");
    private static final Pattern OFF = p("\\b(?:entfällt|entfallen|abgesagt|absagen|abzusagen|ausfallen|storniert|verschoben|verschieben|verlegt|verlegen|aufgehoben)\\b|\\bfällt\\b.*\\baus\\b|\\b(?:findet|finden)\\b.*\\bnicht\\s+statt\\b|\\bsagen\\s+wir\\b.*\\bab\\b");
    private static final Pattern READER_CANCELS = p("\\b(?:sagen|rufen|geben|teilen|melden)\\s+sie\\b|\\bbitte\\b|\\bmöchten\\s+sie\\b|\\bkönnen\\s+sie\\b|\\bsie\\s+(?:können|möchten|haben|müssen)\\b");
    private static final Pattern NEW_DATE = p("\\bneuer\\s+termin\\b|\\bneuen\\s+termin\\b|\\bersatztermin\\b|\\bstattdessen\\b|\\bverschoben\\s+auf\\b|\\bverlegt\\s+auf\\b|\\bauf\\s+den\\b.*\\b(?:verschoben|verlegt)\\b");
    private static final Pattern BOOK = p("\\b(?:vereinbaren|buchen|machen|reservieren)\\s+sie\\b.*\\btermin\\b|\\btermin\\b.*\\b(?:zu\\s+vereinbaren|vereinbaren|buchen|zu\\s+buchen|ausmachen)\\b|\\bterminvereinbarung\\b(?=.*\\b(?:bitte|erforderlich|nötig|melden|rufen)\\b)");
    private static final Pattern MISSED = p("\\b(?:sie|ihr\\s+kind)\\b.*\\b(?:nicht\\s+(?:erschienen|wahrgenommen|gefolgt|gekommen|nachgekommen)|versäumt|unentschuldigt)\\b|\\b(?:haben|hat|sind)\\s+sie\\b.*\\b(?:nicht\\s+(?:erschienen|wahrgenommen|gefolgt|gekommen)|versäumt)\\b");
    private static final Pattern MISSED_WHAT = p("termin|einladung|vorsprache|gespräch|untersuchung|kurs|unterricht|meldeaufforderung|ladung");
    private static final Pattern READER_PAID = Pattern.compile("(?i:\\bzu\\s*viel\\b|\\büberzahl)");
    private static final Pattern TOO_MUCH = p("\\bzu\\s*viel\\s+(?:(?:an\\s+)?\\p{L}+\\s+)?(?:gezahlt|bezahlt|überwiesen)");
    private static final Pattern READER_IS_PAYER = Pattern.compile("(?:^|\\s)(?:[Hh]aben\\s+Sie|Sie\\s+haben|Sie\\s+hatten)\\b(?!.*\\b(?:erhalten|bekommen)\\b)");
    private static final Pattern CREDIT = p("\\bguthaben\\b.*\\b(?:überweisen|überwiesen|erstatten|erstattet|auszahlen|ausgezahlt|zurück|verrechnet|verrechnen)\\b|\\b(?:ergibt\\s+sich|erhalten\\s+sie|ergeben\\s+sich)\\b.*\\b(?:erstattung|guthaben|gutschrift|rückzahlung)\\b|\\bwir\\b.*\\b(?:erstatten|überweisen)\\b.*\\bihnen\\b.*(?:€|\\beuro\\b|\\bbetrag\\b)|\\b(?:erstattungsbetrag|erstattung)\\b.*\\bihnen\\b.*\\büberwiesen\\b|\\bbetrag\\b.*\\bihnen\\b.*\\b(?:überwiesen|erstattet|ausgezahlt|gutgeschrieben)\\b");
    private static final Pattern DEBIT = p("\\b(?:buchen|ziehen)\\s+wir\\b.*\\b(?:ab|ein)\\b|\\b(?:wird|werden)\\b.*\\b(?:abgebucht|eingezogen)\\b|\\bwir\\s+(?:buchen|ziehen)\\b.*\\b(?:ab|ein)\\b|\\bper\\s+(?:sepa-)?lastschrift\\b.*\\b(?:abgebucht|eingezogen|ein|ab)\\b");
    private static final Pattern NOTHING = p("\\bkeine\\s+rechnung\\b|\\bnichts\\s+(?:zu\\s+)?(?:be)?zahlen\\b|\\bkeine\\s+(?:weitere\\s+)?zahlung\\s+(?:erforderlich|nötig|notwendig|zu\\s+leisten)\\b|\\bmüssen\\b.*\\bnicht\\s+(?:be)?zahlen\\b|\\bnicht\\s+zu\\s+(?:be)?zahlen\\b|\\bkeine\\s+zahlungsaufforderung\\b|\\bbitte\\s+(?:\\p{L}+\\s+)?(?:nicht|nichts|keine?)\\s+(?:be)?(?:zahlen|überweisen)\\b|\\bkeine\\s+kosten\\b|\\büberweisen\\s+sie\\s+(?:bitte\\s+)?(?:nichts|nicht\\b(?!\\s+(?:später|mehr\\s+als))|kein\\p{L}*)");
    private static final Pattern ALREADY_PAID = p("\\brechnung\\b.*\\b(?:ist|wurde)\\b.*\\b(?:bezahlt|beglichen|ausgeglichen)\\b");
    private static final Pattern ASKED_MONEY = p("\\b(?:überweisen|zahlen|begleichen|bezahlen|entrichten)\\s+sie\\b(?!\\s+(?:bitte\\s+)?(?:nichts|nicht|keine))|\\bzu\\s+(?:zahlen|überweisen|begleichen)\\b|\\bzahlbar\\b|\\bfällig\\b");
    private static final Pattern LEAVE_DENIED = p("\\b(?:abschiebungsandrohung|ausreiseaufforderung)\\b.*\\b(?:nicht|keine?)\\b|\\b(?:keine?)\\b.*\\b(?:abschiebungsandrohung|ausreiseaufforderung)\\b");
    private static final Pattern INTERVIEW = p("\\b(?:persönliche[nr]?|ihre[r]?\\s+persönliche[nr]?)\\s+anhörung\\b|\\b(?:ladung|einladung|termin)\\b.*\\banhörung\\b|\\banhörung\\b.*\\b(?:termin|erscheinen|dolmetscher\\p{L}*)\\b");
    private static final Pattern ASYLUM = p("\\basyl\\p{L}*|bundesamt\\s+für\\s+migration|\\bbamf\\b|flüchtlings");
    private static final Pattern FOR_NOW = p("\\bvorläufig\\p{L}*\\b.*\\b(?:bewillig\\p{L}*|gewährt|festgesetzt|bescheid)|\\b(?:bewillig\\p{L}*|gewährt|leistungen)\\b.*\\bvorläufig\\p{L}*|\\bunter\\s+(?:dem\\s+)?vorbehalt\\b");

    /** The kinds of {@code l} that the joined letter {@code t} is, in the order of the list. */
    static List<Letters.Entry> find(Letters l, String t) {
        List<Sentence> all = read(t);
        Set<String> is = new HashSet<>(), threatened = new HashSet<>();
        for (Letters.Entry e : l.kinds) {
            if (e.id.isEmpty()) {
                if (e.pattern.matcher(t).find()) is.add(e.label);
                continue;
            }
            for (Sentence s : all) {
                int k = mention(e, s);
                if (k == REAL) is.add(e.id);
                if (k == THREATENS) threatened.add(e.id);
            }
        }
        rules(all, t, is, threatened);
        List<Letters.Entry> out = new ArrayList<>();
        for (Letters.Entry e : l.kinds) if (is.contains(e.id.isEmpty() ? e.label : e.id)) out.add(e);
        return out;
    }

    private static final int NOT = 0, REAL = 1, THREATENS = 2;
    /** Kinds found by the rules below, not by their word alone. */
    private static final Set<String> BY_RULE = new HashSet<>(Arrays.asList("granted", "partly", "provisional", "refused", "unclear", "pending", "stopped", "dropped", "nothing_due", "debit",
            "credit", "warning", "missed", "called_off", "book", "notice_ok", "asylum", "interview"));

    /** Whether {@code s} makes the letter one of kind {@code e}, or only threatens it. */
    private static int mention(Letters.Entry e, Sentence s) {
        if (BY_RULE.contains(e.id)) return NOT;
        Matcher m = e.pattern.matcher(s.s);
        int found = NOT;
        while (m.find()) {
            if (has(DENIED, s.s.substring(0, m.start()))) continue;
            if (REASONS.contains(e.id) && has(BECAUSE_OF, s.s.substring(0, m.start()))) continue;
            if (AS_PAPER.contains(e.id) && (s.item || has(PAPERS, s.s) && !s.head && !e.id.equals("invitation"))) continue;
            if (has(DROPPED, s.s) && !s.condition && !has(MAY, s.s)) continue;
            // ("dieses Mahnbescheids" is the letter itself)
            if (THREATENED.contains(e.id) && !s.head && (has(THREAT, s.s) || s.condition) && !has(THIS, s.s.substring(0, m.start()))) {
                if (found == NOT) found = THREATENS;
                continue;
            }
            // ("wird ein Bußgeldbescheid erlassen": no decision yet)
            if (e.id.equals("decision") && !s.head && !m.group().contains(" ") && (has(THREAT, s.s) || s.condition) && !has(THIS, s.s.substring(0, m.start()))) continue;
            found = REAL;
        }
        return found;
    }

    private static void rules(List<Sentence> all, String t, Set<String> is, Set<String> threatened) {
        Verdict v = verdict(all);
        boolean good = v.granted, bad = v.refused || v.refusedBefore && !v.granted && !v.partly && !v.pending && !v.unclear && !v.stopped;
        if (v.partly || good && bad) is.add("partly");
        else if (bad) is.add("refused");
        else if (v.unclear || v.mentioned && !good && !v.pending && !v.stopped && !v.dropped) is.add("unclear");
        else if (good) is.add("granted");
        else if (v.pending && !v.stopped) is.add("pending");
        if (v.stopped) is.add("stopped");
        if (v.dropped) is.add("dropped");
        boolean paid = false, asked = false, nothing = false, off = false, again = false;
        for (Sentence s : all) {
            if (s.item) continue;
            boolean tied = s.condition || has(OTHERWISE, s.s);
            if (!tied && (is.contains("granted") || is.contains("partly")) && has(FOR_NOW, s.s) && !has(NO, s.s)) is.add("provisional");
            // money: who paid too much, and which way it goes now
            if (has(TOO_MUCH, s.s) && !tied) {
                if (READER_IS_PAYER.matcher(s.s).find()) {
                    is.remove("repay");
                    paid = true;
                } else is.add("repay");
            }
            if (!tied && has(CREDIT, s.s) && !has(p("\\bkeine?n?\\s+(?:erstattung|guthaben|rückzahlung|gutschrift)"), s.s) && !has(p("\\bfahrt\\p{L}*"), s.s)) paid = true;
            for (String c : s.clauses) if (!tied && has(DEBIT, c) && !has(NO, c) && !has(MAY, c)) is.add("debit");
            if (!tied && (has(NOTHING, s.s) || has(ALREADY_PAID, s.s) && !has(NO, s.s))) nothing = true;
            else if (!tied && has(ASKED_MONEY, s.s)) asked = true;
            // appointments
            boolean event = has(EVENT, s.s);
            if (event && has(OFF, s.s) && !tied && !has(READER_CANCELS, s.s) && !has(p("\\bnicht\\s+(?:entfall|abgesagt|verschoben|aus\\b)"), s.s)) off = true;
            if (has(NEW_DATE, s.s)) again = true;
            if (has(BOOK, s.s) && !has(p("\\bvereinbarte[nr]?\\s+termin|\\bohne\\s+termin"), s.s)) is.add("book");
            if (!tied && has(MISSED, s.s) && has(MISSED_WHAT, s.s)) is.add("missed");
            // the end of a contract
            if (has(READER_ENDS, s.s) && !tied) is.add("notice_ok");
        }
        if (is.contains("notice")) {
            boolean ends = false;
            for (Sentence s : all) if (!s.item && has(NOTICE, s.s) && !has(READER_ENDS, s.s) && !has(MIGHT_END, s.s) && !has(PAPERS, s.s) && !(s.condition && !s.head))
                for (String c : s.clauses) if (has(NOTICE, c) && (!has(NO, c) || s.head)) ends = true;
            if (!ends) is.remove("notice");
        }
        if (paid) is.add("credit");
        // taken from the account: "Pay by the deadline" would be wrong advice
        if (is.contains("debit") && !is.contains("reminder")) is.remove("invoice");
        if (nothing && !asked && !is.contains("reminder")) {
            is.add("nothing_due");
            is.remove("invoice");
        }
        if (is.contains("invoice")) {
            // "Unsere Rechnung vom … ist noch offen" is a reminder's; "Die Rechnung erhalten Sie nächsten Monat" is none yet
            boolean own = false;
            for (Sentence s : all) if (!s.item && has(p("\\brechnung\\b"), s.s) && !has(DENIED, s.s.replaceFirst("(?isu)\\brechnung\\b.*", "")) && !(has(LATER, s.s) && !has(p("€|\\beuro\\b"), s.s)) && !has(PAPERS, s.s)
                    && !(is.contains("reminder") && !s.head)) own = true;
            if (!own) is.remove("invoice");
        }
        if (is.contains("missed")) is.remove("invitation");
        if (off) {
            is.add("called_off");
            is.remove("appointment");
            if (again) is.add("appointment");
        } else if (is.contains("invitation") || is.contains("book") || is.contains("missed") || is.contains("summons")) is.remove("appointment");
        // an asylum interview is an appointment to go to, not a letter to answer in writing
        if (is.contains("hearing") && has(ASYLUM, t) && has(INTERVIEW, t)) {
            is.removeAll(Arrays.asList("hearing", "summons", "invitation"));
            is.add("interview");
        }
        if (is.contains("leave")) {
            boolean go = false;
            for (Sentence s : all) if (has(LEAVE, s.s) && !has(LEAVE_DENIED, s.s) && !has(DROPPED, s.s)) go = true;
            if (!go) is.remove("leave");
        }
        if (!is.contains("leave") && !is.contains("interview") && has(ASYLUM_DECIDED, t)) is.add("asylum");
        // threatened only: the letter is not a court order or a notice yet
        threatened.removeAll(is);
        if (threatened.contains("enforcement") && is.contains("court_order")) threatened.remove("enforcement");
        if (threatened.contains("seizure") && (is.contains("court_order") || is.contains("enforcement"))) threatened.remove("seizure");
        if (threatened.contains("notice")) {
            boolean said = false;
            for (Sentence s : all) if (!s.item && has(THREAT_END, s.s) && !has(READER_ENDS, s.s) && !has(PAPERS, s.s)) said = true;
            if (!said) threatened.remove("notice");
        }
        if (!threatened.isEmpty()) is.add("warning");
    }

    private static final Pattern NOTICE = p("\\bkündigung\\b|\\bkündigen\\s+(?:wir|ich)\\b|\\b(?:wir|ich)\\s+kündigen?\\b|\\bgekündigt\\b|\\bkündige\\b");
    /** The office or landlord will end the contract: not "Sie können den Vertrag kündigen". */
    private static final Pattern THREAT_END = p("\\b(?:werden|können|müssen|müssten)\\s+wir\\b.*\\bkündig|\\bwir\\s+(?:werden|können)\\b.*\\bkündig|\\b(?:fristlose[nr]?|außerordentliche[nr]?)\\s+kündigung\\b|\\bdroh(?:t|en)\\b.*\\bkündigung\\b|\\bkündigung\\b.*\\b(?:droht|rechnen|vor)\\b|\\bgekündigt\\s+werden\\b|\\bkündigen\\s+wir\\b");
    private static final Pattern LEAVE = p("abschiebungsandrohung|ausreiseaufforderung|\\bverlassen\\b.*\\b(?:bundesrepublik|deutschland|bundesgebiet)|\\b(?:bundesrepublik|deutschland|bundesgebiet)\\b.*\\b(?:zu\\s+)?verlassen\\b|\\babgeschoben\\b|\\bausreisepflichtig\\b|\\boffensichtlich\\s+unbegründet\\b");
    private static final Pattern ASYLUM_DECIDED = p("\\basylantrag\\b[^.]*\\b(?:abgelehnt|unzulässig|unbegründet|stattgegeben)\\b|\\b(?:flüchtlingseigenschaft|subsidiäre\\p{L}*\\s+schutz\\p{L}*|asylberechtigung|abschiebungsverbot\\p{L}*)\\b[^.]*\\b(?:zuerkannt|festgestellt|anerkannt|nicht\\s+vor|liegen)\\b");
}
