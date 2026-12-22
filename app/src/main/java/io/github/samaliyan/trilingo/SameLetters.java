package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * German words that are two words told apart only by their capital: essen (to eat) and Essen (food), morgen
 * (tomorrow) and Morgen (morning), sie and Sie, weg and Weg. They are two saved words and two recent words, each
 * with its own meaning, folder and review progress; every other word is one word however it is typed ("tisch" is
 * Tisch). A fixed list, so a word has the same key before and after the dictionary is read: the words our German
 * dictionary has with both spellings, and the nouns (also plurals) of it that a small word or a verb form is
 * spelled like (die Reise, ich reise). Pure Java.
 */
final class SameLetters {
    private SameLetters() {
    }

    private static final String WORDS = "abkommen abreisen acht alt andenken anklagen anliegen ansehen antworten anzeigen arbeiten arm aufstellen "
            + "auftauchen auftreten aus auskommen aussagen aussehen backe backen baden band banden bankrott bar bauten "
            + "beben bedenken befehle beginn beginne beichte beichten bemühen benehmen berge berichte berufe besitze "
            + "bestand besuche bete beten beton betreten betrieb betrüge betten beweise binde binden biss bissen bitte "
            + "blase blasen bleibe bleiben blick blicke blute bogen bomben borge bot boten boxen braten brauch bremse "
            + "bremsen buchen bucht buchten dank daten dauern deck decke decken defekt denken deutsch diamanten dienst "
            + "druck drücke durcheinander dusche duschen ehe ehre ehren ei eigen eindringen elend elf ende enden enge "
            + "engen englisch erbe erben erde erden ernst ernte ernten erscheinen erste ersticken ertrinken erwachen es "
            + "essen fahrt falle fallen fangen federn feiern feige fernsehen fest fett filme firmen fische fischen fix "
            + "fliege fliegen floh fluchen flucht folge folgen foltern formen fort frage fragen französisch fraß "
            + "frische frühstücke funken fälle fühlen führe führen fülle füllen gaben gefahren gefallen gegenüber "
            + "gehorsam gehöre gen genossen gerät geschehen gestalten gewinne graben greif greife griechisch griff "
            + "grill gruben gründe grüße gut habe haben haken halt handeln hast heil heilige heiraten herzen hole "
            + "hundert husten hänge hängen hüte ihnen ihr ihre ihrem ihren ihrer ihres interview italienisch jagen "
            + "jenseits kapital kauf kette ketten kippe kippen klang klappe klappen klasse klettern klick klinge "
            + "klingeln klingen knall knalle knie knoten koch kochen kopieren kosten kraft kreise kreisen kreuze krieg "
            + "kriege kämpfe küsse küssen lache lachen lade laden lagen last lauf laufen laut laute lauten leben lehne "
            + "lehnen lehre lehren leid leiden lernen lesen leuchten licht liebe lieben link links liste listen locke "
            + "locken log lokal los lose lüge lügen mache macht mal male man mauern maß mehr melde melden mensch messe "
            + "messen miete mieten miss mithilfe mittel morde morgen muss nachdenken nachfragen naht narren nerven "
            + "nichts nix not null nutzen nähe nähte ober objektiv oder orange original paar park pass passe perle "
            + "perlen pfeife pfeifen pfiff pflanze pflanzen pflege plan platt platz pleite polnisch posten power preis "
            + "preise presse pressen probe proben pumpe pumpen putz putze quatsch quelle quellen rahmen rasen rast "
            + "rasten rate raten raube rauch rauche recht rechte rede reden regeln regen reich reiche reif reihe reihen "
            + "rein reise reisen reißen ringe ringen riss ritt rolle rollen ruf rufe rufen ruhe runde runden russisch "
            + "rutsch rutsche räume rücken sagen sang schal schau schauen schaufeln scheine scheitern schenke schenken "
            + "schere scheren scherze scheu schichten schiffe schlachten schlaf schlag schlagzeilen schleife schleifen "
            + "schloss schlucke schmelzen schmerzen schmuck schneide schneiden schnitt schnitten schraube schrauben "
            + "schrecken schreiben schreie schuld schulden schultern schwamm schweigen schwimmen schätze schütze "
            + "schützen sehen sehne sehnen sein sie siege singen single sinne sitze sorge sorgen sowieso spanisch spare "
            + "spende spenden sperre sperren spiel spiele spinne spinnen spitze spitzen sprachen spreche sprechen "
            + "spritze spritzen spucke spüle spülen stahl stand stechen stehen steig steige stelle stellen sterben "
            + "stich stier stille stillen stimme stimmen stolz stopp stoß strafe strafen strahlen streben streiche "
            + "streife streifen streite strich stunden stärke stärken stürme stürze suche suchen sucht summe summen "
            + "surfen süße tage tank tanz tat taten tauchen tausche tausend teil teile tief trage tragen treffen trieb "
            + "tritt trommeln tropfen trotz träume töten ungeheuer uniform unter unternehmen unterrichte unterschied "
            + "urteile verband verbot verdienst verdächtige vereine vergehen vergessen vergleiche vergnügen verhalten "
            + "verhör verhöre verkauf verlangen verlassen verlauf verletzte versagen versehen versprechen verstand "
            + "versuch versuche vertrag vertrauen vertraute viertel vorgehen vorhaben vorkommen wachs wachse wagen "
            + "waren wart warte warten waschen wecken weg wehr wehre wehren wein weine weinen weise weisen weite weiten "
            + "welle wellen wert widerstand wiege wiegen wiesen wild wissen wohl wohnen wollen wuchs wünsche würde "
            + "würden zahl zahlen zeichnen zelte zeug zeuge zeugen ziel ziele zittern zwang zählen öffnen übel "
            + "übergaben überleben übernahmen";

    private static final Set<String> SET = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(WORDS.split(" "))));

    /** Whether the German word is two words, one with a capital and one without. */
    static boolean two(String word) {
        return SET.contains(Text.key(word));
    }

    /** All of them, in lower case. */
    static Set<String> all() {
        return SET;
    }

    /**
     * The key a word is kept under: {@link Text#key} (case does not count), but with its capital for a German
     * noun that has a twin without one.
     */
    static String key(Lang lang, String word) {
        String k = Text.key(word);
        if (lang != Lang.DE || !SET.contains(k)) return k;
        String w = Text.clean(word);
        return Character.isUpperCase(w.charAt(0)) ? k.substring(0, 1).toUpperCase(Locale.ROOT) + k.substring(1) : k;
    }
}
