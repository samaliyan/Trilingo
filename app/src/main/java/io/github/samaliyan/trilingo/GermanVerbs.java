package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * German verb conjugation, offline. Irregular verbs come from a built-in list; regular (weak) verbs follow
 * the rules. Separable (ankommen) and inseparable (verstehen) prefixes and "sich …" verbs are handled.
 * Pure Java.
 */
final class GermanVerbs {
    private GermanVerbs() { }

    static final String[] PERSONS = {"ich", "du", "er/sie/es", "wir", "ihr", "sie/Sie"};
    static final String[] IMP_PERSONS = {"du", "ihr", "Sie"};
    private static final String[] REFL = {"mich", "dich", "sich", "uns", "euch", "sich"};

    /** infinitive | du (if irregular) | er (if irregular) | Präteritum | Partizip II | h = haben, s = sein */
    private static final String[] DATA = {
            "backen|||backte|gebacken|h", "befehlen|befiehlst|befiehlt|befahl|befohlen|h",
            "beginnen|||begann|begonnen|h", "beißen|||biss|gebissen|h", "bergen|birgst|birgt|barg|geborgen|h",
            "betrügen|||betrog|betrogen|h", "biegen|||bog|gebogen|h", "bieten|||bot|geboten|h",
            "binden|||band|gebunden|h", "bitten|||bat|gebeten|h", "blasen|bläst|bläst|blies|geblasen|h",
            "bleiben|||blieb|geblieben|s", "braten|brätst|brät|briet|gebraten|h",
            "brechen|brichst|bricht|brach|gebrochen|h", "brennen|||brannte|gebrannt|h",
            "bringen|||brachte|gebracht|h", "denken|||dachte|gedacht|h", "dringen|||drang|gedrungen|s",
            "dürfen|||durfte|gedurft|h", "empfehlen|empfiehlst|empfiehlt|empfahl|empfohlen|h",
            "entrinnen|||entrann|entronnen|s",
            "essen|isst|isst|aß|gegessen|h", "fahren|fährst|fährt|fuhr|gefahren|s",
            "fallen|fällst|fällt|fiel|gefallen|s", "fangen|fängst|fängt|fing|gefangen|h",
            "finden|||fand|gefunden|h", "fliegen|||flog|geflogen|s", "fliehen|||floh|geflohen|s",
            "fließen|||floss|geflossen|s", "fressen|frisst|frisst|fraß|gefressen|h",
            "frieren|||fror|gefroren|h", "geben|gibst|gibt|gab|gegeben|h", "gehen|||ging|gegangen|s",
            "gelingen|||gelang|gelungen|s", "gelten|giltst|gilt|galt|gegolten|h",
            "genießen|||genoss|genossen|h", "geschehen|geschiehst|geschieht|geschah|geschehen|s",
            "gewinnen|||gewann|gewonnen|h", "gießen|||goss|gegossen|h", "gleichen|||glich|geglichen|h",
            "gleiten|||glitt|geglitten|s", "graben|gräbst|gräbt|grub|gegraben|h",
            "greifen|||griff|gegriffen|h", "haben|||hatte|gehabt|h", "halten|hältst|hält|hielt|gehalten|h",
            "hängen|||hing|gehangen|h", "heben|||hob|gehoben|h", "heißen|||hieß|geheißen|h",
            "helfen|hilfst|hilft|half|geholfen|h", "kennen|||kannte|gekannt|h", "klingen|||klang|geklungen|h",
            "kommen|||kam|gekommen|s", "können|||konnte|gekonnt|h", "kriechen|||kroch|gekrochen|s",
            "laden|lädst|lädt|lud|geladen|h", "lassen|lässt|lässt|ließ|gelassen|h",
            "laufen|läufst|läuft|lief|gelaufen|s", "leiden|||litt|gelitten|h", "leihen|||lieh|geliehen|h",
            "lesen|liest|liest|las|gelesen|h", "liegen|||lag|gelegen|h", "lügen|||log|gelogen|h",
            "meiden|||mied|gemieden|h", "messen|misst|misst|maß|gemessen|h", "mögen|||mochte|gemocht|h",
            "müssen|||musste|gemusst|h", "nehmen|nimmst|nimmt|nahm|genommen|h",
            "nennen|||nannte|genannt|h", "pfeifen|||pfiff|gepfiffen|h", "raten|rätst|rät|riet|geraten|h",
            "reiben|||rieb|gerieben|h", "reißen|||riss|gerissen|h", "reiten|||ritt|geritten|s",
            "rennen|||rannte|gerannt|s", "riechen|||roch|gerochen|h", "rufen|||rief|gerufen|h",
            "saufen|säufst|säuft|soff|gesoffen|h", "scheinen|||schien|geschienen|h",
            "schieben|||schob|geschoben|h", "schießen|||schoss|geschossen|h",
            "schlafen|schläfst|schläft|schlief|geschlafen|h", "schlagen|schlägst|schlägt|schlug|geschlagen|h",
            "schleichen|||schlich|geschlichen|s", "schließen|||schloss|geschlossen|h",
            "schmeißen|||schmiss|geschmissen|h", "schmelzen|schmilzt|schmilzt|schmolz|geschmolzen|s",
            "schneiden|||schnitt|geschnitten|h", "schreiben|||schrieb|geschrieben|h", "schreiten|||schritt|geschritten|s",
            "scheiden|||schied|geschieden|h", "winden|||wand|gewunden|h",
            "schreien|||schrie|geschrien|h", "schweigen|||schwieg|geschwiegen|h",
            "schwimmen|||schwamm|geschwommen|s", "schwören|||schwor|geschworen|h",
            "sehen|siehst|sieht|sah|gesehen|h", "sein|||war|gewesen|s", "singen|||sang|gesungen|h",
            "sinken|||sank|gesunken|s", "sitzen|||saß|gesessen|h", "sollen|||sollte|gesollt|h",
            "sprechen|sprichst|spricht|sprach|gesprochen|h", "springen|||sprang|gesprungen|s",
            "stechen|stichst|sticht|stach|gestochen|h", "stehen|||stand|gestanden|h",
            "stehlen|stiehlst|stiehlt|stahl|gestohlen|h", "steigen|||stieg|gestiegen|s",
            "sterben|stirbst|stirbt|starb|gestorben|s", "stinken|||stank|gestunken|h",
            "stoßen|stößt|stößt|stieß|gestoßen|h", "streichen|||strich|gestrichen|h",
            "streiten|||stritt|gestritten|h", "tragen|trägst|trägt|trug|getragen|h",
            "treffen|triffst|trifft|traf|getroffen|h", "treiben|||trieb|getrieben|h",
            "treten|trittst|tritt|trat|getreten|h", "trinken|||trank|getrunken|h", "tun|||tat|getan|h",
            "verderben|verdirbst|verdirbt|verdarb|verdorben|h", "vergessen|vergisst|vergisst|vergaß|vergessen|h",
            "verlieren|||verlor|verloren|h", "verschwinden|||verschwand|verschwunden|s",
            "verzeihen|||verzieh|verziehen|h", "wachsen|wächst|wächst|wuchs|gewachsen|s",
            "waschen|wäschst|wäscht|wusch|gewaschen|h", "weisen|||wies|gewiesen|h",
            "werben|wirbst|wirbt|warb|geworben|h", "werden|||wurde|geworden|s",
            "werfen|wirfst|wirft|warf|geworfen|h", "wiegen|||wog|gewogen|h", "wissen|||wusste|gewusst|h",
            "wollen|||wollte|gewollt|h", "ziehen|||zog|gezogen|h", "zwingen|||zwang|gezwungen|h",
    };

    /**
     * More strong verbs, for the conjugation only: their forms are not looked up backwards (weiche, geboren
     * are mostly other words) and they are not exercise verbs. Same columns as {@link #DATA}.
     */
    private static final String[] MORE = {
            "gebären|||gebar|geboren|h", "gedeihen|||gedieh|gediehen|s", "genesen|||genas|genesen|s",
            "hauen|||haute|gehauen|h", "salzen|||salzte|gesalzen|h", "melken|||melkte|gemolken|h", "updaten|||updatete|upgedatet|h",
            "misslingen|||misslang|misslungen|s", "weichen|||wich|gewichen|s",
            // strong verbs the rules made weak (schwingte, geschwingt). erschrecken is the intransitive verb, the
            // common use (ich erschrak, bin erschrocken); "jemanden erschrecken" is weak (erschreckte, hat erschreckt)
            "erschrecken|erschrickst|erschrickt|erschrak|erschrocken|s", "schwingen|||schwang|geschwungen|h",
            "schwinden|||schwand|geschwunden|s", "schlingen|||schlang|geschlungen|h",
            "schwellen|schwillst|schwillt|schwoll|geschwollen|s", "erlöschen|erlischst|erlischt|erlosch|erloschen|s",
            "kneifen|||kniff|gekniffen|h", "dreschen|drischst|drischt|drosch|gedroschen|h",
            "flechten|flichtst|flicht|flocht|geflochten|h", "fechten|fichtst|ficht|focht|gefochten|h",
    };
    private static final Map<String, String[]> EXTRA = new HashMap<>();

    /** Verbs whose present tense does not follow any rule. */
    private static final Map<String, String[]> PRESENT = new HashMap<>();
    private static final Map<String, String> IMPERATIVE_DU = new HashMap<>();
    private static final Set<String> MODALS = new HashSet<>(Arrays.asList("können", "dürfen", "müssen", "sollen", "wollen", "mögen"));
    private static final Map<String, String[]> TABLE = new HashMap<>();

    static {
        for (String row : DATA) {
            String[] f = row.split("\\|", -1);
            TABLE.put(f[0], f);
        }
        for (String row : MORE) {
            String[] f = row.split("\\|", -1);
            EXTRA.put(f[0], f);
        }
        PRESENT.put("sein", new String[]{"bin", "bist", "ist", "sind", "seid", "sind"});
        PRESENT.put("haben", new String[]{"habe", "hast", "hat", "haben", "habt", "haben"});
        PRESENT.put("werden", new String[]{"werde", "wirst", "wird", "werden", "werdet", "werden"});
        PRESENT.put("wissen", new String[]{"weiß", "weißt", "weiß", "wissen", "wisst", "wissen"});
        PRESENT.put("tun", new String[]{"tue", "tust", "tut", "tun", "tut", "tun"});
        PRESENT.put("können", new String[]{"kann", "kannst", "kann", "können", "könnt", "können"});
        PRESENT.put("dürfen", new String[]{"darf", "darfst", "darf", "dürfen", "dürft", "dürfen"});
        PRESENT.put("müssen", new String[]{"muss", "musst", "muss", "müssen", "müsst", "müssen"});
        PRESENT.put("sollen", new String[]{"soll", "sollst", "soll", "sollen", "sollt", "sollen"});
        PRESENT.put("wollen", new String[]{"will", "willst", "will", "wollen", "wollt", "wollen"});
        PRESENT.put("knien", new String[]{"knie", "kniest", "kniet", "knien", "kniet", "knien"});
        PRESENT.put("mögen", new String[]{"mag", "magst", "mag", "mögen", "mögt", "mögen"});
        IMPERATIVE_DU.put("sein", "sei");
        IMPERATIVE_DU.put("haben", "hab");
        IMPERATIVE_DU.put("werden", "werde");
        IMPERATIVE_DU.put("wissen", "wisse");
        IMPERATIVE_DU.put("tun", "tu");
        // the bare stems genes!, gebär! are not said (Duden: genese!, gebäre!; gebier! is older)
        IMPERATIVE_DU.put("genesen", "genese");
        IMPERATIVE_DU.put("gebären", "gebäre");
    }

    /** Longest first (sorted below), so "zurück" is found before "zu". */
    private static final String[] SEPARABLE = {"zusammen", "vorbei", "zurück", "herein", "heraus", "hinein",
            "nieder", "weiter", "wieder", "kennen", "durch", "unter", "statt", "fern", "fest", "fort", "teil", "über",
            "voll", "auf", "aus", "bei", "ein", "her", "hin", "los", "mit", "nach", "vor", "weg", "ab", "an", "um", "zu",
            "dar", "hoch", "heim", "empor", "herunter", "hinunter", "herüber", "hinüber", "vorüber", "gegenüber",
            "überein", "entgegen", "hinterher", "wiedergut", "bevor", "auseinander", "durcheinander", "zurecht", "dabei", "dazu", "davon"};
    static {
        Arrays.sort(SEPARABLE, (a, b) -> b.length() != a.length() ? b.length() - a.length() : a.compareTo(b));
    }
    private static final String[] INSEPARABLE = {"hinter", "wider", "miss", "zer", "emp", "ent", "ver", "be", "er", "ge"};
    /** Prefixes that are separable in some verbs (umziehen, unterbringen) and inseparable in others. */
    private static final String[] BOTH = {"wieder", "durch", "unter", "über", "voll", "um"};
    /** Of those, the ones mostly inseparable (übersetzen, unterschreiben): separable only in SEPARABLE_VERBS. */
    private static final Set<String> MOSTLY_INSEPARABLE = new HashSet<>(Arrays.asList("über", "unter"));
    /** über-/unter- verbs that do separate the prefix (das Wasser kocht über, ich bringe ihn unter). */
    private static final Set<String> SEPARABLE_VERBS = new HashSet<>(Arrays.asList(
            "überkochen", "überlaufen", "übersiedeln", "unterbringen", "untergehen", "unterkommen", "untertauchen"));
    /** durch-/um-/wieder-/voll- verbs that do not separate it (durchsuchen → durchsucht, wiederholen → wiederholt). */
    private static final Set<String> INSEPARABLE_VERBS = new HashSet<>(Arrays.asList(
            "durchsuchen", "durchqueren", "durchschauen", "durchdenken", "durchleben", "durchdringen",
            "durchlöchern", "durchforsten", "durchkreuzen",
            "umarmen", "umgeben", "umfassen", "umringen", "umrunden", "umzingeln", "umkreisen", "umschreiben",
            "umhüllen", "umklammern", "umrahmen", "umsorgen", "umschlingen", "umwerben", "umgarnen", "umfangen",
            "wiederholen", "vollenden", "vollziehen", "vollbringen", "vollstrecken"));

    /**
     * Whole verbs that only look as if they began with a separable prefix (an|tworten, ein|igen), and verbs of
     * be- that look like bei- (be|inhalten).
     */
    private static final Set<String> NOT_SEPARABLE = new HashSet<>(Arrays.asList(
            "antworten", "angeln", "ankern", "einigen", "festigen", "herbergen", "herrschen", "hindern", "hinken",
            "beichten", "beinhalten", "beirren", "beizen", "zucken", "zuckern", "zupfen", "abonnieren",
            "absolvieren", "absorbieren", "abstrahieren", "analysieren", "animieren", "annullieren", "annektieren",
            "annoncieren", "antizipieren", "bevorzugen", "bevormunden", "bevorraten"));
    /** hinzu- verbs; other words in hinzu… are "hin zu gehen". */
    private static final Set<String> HINZU = new HashSet<>(Arrays.asList(
            "hinzufügen", "hinzukommen", "hinzuziehen", "hinzurechnen", "hinzuzählen", "hinzunehmen", "hinzutreten"));
    /** Whole verbs that only look as if they began with an inseparable prefix (be|ichten, ge|istern). */
    private static final Set<String> NOT_PREFIXED = new HashSet<>(Arrays.asList(
            "beichten", "geistern", "geifern"));
    /**
     * Regular verbs whose base looks like a strong verb: be|gleiten is not gleiten (begleitete, begleitet),
     * ein|weichen is "to soak" (weichte ein).
     */
    private static final Set<String> WEAK_VERBS = new HashSet<>(Arrays.asList(
            "begleiten", "bereiten", "verleiden", "behängen", "erhängen", "verhängen", "aufhängen", "einweichen", "aufweichen",
            "erweichen", "durchweichen"));
    /** Old one-word spellings of two words: spazierengehen → ich gehe spazieren, bin spazieren gegangen. */
    private static final Map<String, String> TWO_WORDS = new HashMap<>();
    static {
        TWO_WORDS.put("spazierengehen", "spazieren");
        TWO_WORDS.put("spazierenfahren", "spazieren");
        TWO_WORDS.put("radfahren", "Rad");
    }

    /**
     * Verbs whose separable first part is a word of its own, not a prefix of the list: wehtun (es tut weh, hat
     * wehgetan), krankschreiben (sie schreibt ihn krank, hat krankgeschrieben).
     */
    private static final Map<String, String> WORD_PREFIX = new HashMap<>();
    static {
        for (String row : ("weh:tun krank:schreiben,melden rein:lassen raus:lassen,gehen rum:hängen runter:laden dran:nehmen,kommen"
                + " da:stehen,bleiben sicher:gehen kaputt:machen tot:schlagen gut:heißen,gehen,schreiben"
                + " frei:haben,machen,halten,nehmen,sprechen groß:schreiben klein:schreiben,schneiden still:stehen acht:geben"
                + " bekannt:geben,machen schlafen:gehen offen:bleiben,lassen nahe:legen schwarz:fahren halt:machen leer:räumen,laufen"
                + " liegen:lassen entlang:gehen,laufen,fahren sitzen:bleiben fehl:schlagen schief:gehen gern:haben kehrt:machen"
                + " sauber:machen wohl:fühlen weg:tun").split(" "))
            for (String base : row.substring(row.indexOf(':') + 1).split(",")) WORD_PREFIX.put(row.substring(0, row.indexOf(':')) + base, row.substring(0, row.indexOf(':')));
    }

    /** True if this verb keeps its prefix from {@link #BOTH} (übertreffen, durchsuchen; not umziehen, untergehen). */
    private static boolean inseparable(String verb, String pre) {
        if (MOSTLY_INSEPARABLE.contains(pre)) return !SEPARABLE_VERBS.contains(verb);
        return INSEPARABLE_VERBS.contains(verb);
    }

    /** Common regular verbs that are often used with a separable prefix (aufmachen, einkaufen …). */
    private static final Set<String> COMMON_WEAK = new HashSet<>(Arrays.asList(
            "machen", "hören", "kaufen", "holen", "stellen", "legen", "setzen", "räumen", "schauen", "passen",
            "packen", "füllen", "wachen", "zahlen", "suchen", "hängen", "probieren", "drücken",
            "laden", "wählen", "decken", "fassen", "führen", "kehren", "lernen", "kochen",
            "steuern", "teilen", "warten", "wenden", "wischen", "zeichnen", "drehen", "spielen", "melden", "bauen",
            "danken", "fragen", "reisen", "sagen", "schalten", "stimmen", "tauchen", "üben", "wecken", "brauchen",
            "nutzen", "atmen", "trocknen", "regen", "richten", "rechnen", "lösen", "zeigen", "bilden"));

    /**
     * More regular verbs that take separable prefixes (ablehnen, ausruhen, mitarbeiten). Not exercise verbs.
     * With these {@link #analyze} names a separable prefix; a conjugation is separated before any verb.
     */
    private static final Set<String> WEAK_BASES = new HashSet<>(Arrays.asList(
            "arbeiten", "baden", "bellen", "beten", "blicken", "bluten", "blühen", "bohren", "borgen", "bremsen",
            "brüllen", "buchen", "dauern", "deuten", "dienen", "drängen", "drohen", "drucken", "duschen", "falten",
            "feiern", "feuern", "flüchten", "flüstern", "folgen", "fordern", "forschen", "fügen", "fühlen",
            "füttern", "gucken", "handeln", "heilen", "heiraten", "heuern", "horchen", "hungern", "irren", "jagen",
            "kippen", "klagen", "klappen", "kleben", "kleiden", "klettern", "klicken", "klingeln", "klopfen",
            "klären", "knallen", "kratzen", "kreuzen", "kriegen", "kühlen", "kündigen", "kürzen", "lachen", "lagern",
            "landen", "langen", "lauern", "leben", "leeren", "lehnen", "leiten", "lenken", "leuchten", "liefern",
            "locken", "lächeln", "läuten", "löschen", "malen", "merken", "mieten", "mischen", "neigen", "nähen",
            "opfern", "ordnen", "parken", "pflanzen", "planen", "prüfen", "pumpen", "putzen", "quälen", "rauben",
            "rauchen", "reden", "regeln", "reichen", "reinigen", "retten", "rollen", "rudern", "ruhen", "rutschen",
            "rücken", "rühren", "sammeln", "saugen", "schaffen", "schenken", "schicken", "schimpfen", "schleppen",
            "schlucken", "schmecken", "schnallen", "schnappen", "schrauben", "schüchtern", "schätzen", "schütteln", "segeln",
            "senden", "senken", "sichern", "spannen", "sparen", "sperren", "spitzen", "sprengen", "spritzen",
            "spucken", "spülen", "spüren", "starren", "starten", "stecken", "steigern", "stopfen", "stoppen",
            "strahlen", "streben", "streifen", "strengen", "strömen", "stärken", "stürmen", "stürzen", "stützen",
            "tanken", "tanzen", "tauschen", "testen", "tippen", "trauen", "trennen", "täuschen", "töten", "wahren",
            "wandeln", "wandern", "wechseln", "wehren", "werten", "wickeln", "winken", "wirken", "wärmen", "wöhnen",
            "zielen", "zucken", "zweifeln", "zählen", "zögern", "zünden", "ändern", "kassieren", "kopieren",
            "markieren", "montieren", "radieren", "rasieren", "sortieren", "studieren", "trainieren"));

    /** Verbs that form the perfect with "sein" although their base verb (or the rule) says "haben". */
    private static final Set<String> SEIN = new HashSet<>(Arrays.asList(
            "aufstehen", "einschlafen", "aufwachen", "erwachen", "umziehen", "einziehen", "ausziehen", "entkommen",
            "entstehen", "erscheinen", "ertrinken", "vergehen", "verfallen", "zerfallen", "entfliehen", "verunglücken",
            "begegnen", "reisen", "wandern", "folgen", "passieren", "landen", "klettern", "stolpern", "joggen",
            "rudern", "segeln", "starten", "stürzen", "abstürzen", "auswandern", "einwandern", "zurückkehren",
            "umkehren", "aufwachsen", "abreisen", "verreisen", "explodieren",
            "abbiegen", "einbiegen", "eintreten", "auftreten", "austreten", "zurücktreten", "eintreffen",
            "auftauchen", "untertauchen", "scheitern", "flüchten", "platzen", "rutschen", "rasen", "eilen",
            "erkranken", "verhungern", "verkommen", "verdursten", "entgehen", "zergehen", "geraten", "gelangen",
            "missraten", "entfallen", "entlaufen", "entweichen", "entgleisen", "versinken", "erfrieren",
            "verwelken", "erröten", "erblinden", "verstummen", "erstarren", "marschieren", "kentern", "abhauen", "auferstehen", "verbleiben", "heimkehren", "wiederkehren",
            "einkehren", "entschwinden", "entgleiten", "entspringen", "entsteigen", "entfliegen", "entwachsen",
            "enteilen", "entschweben", "entwischen", "schlüpfen", "verheilen", "umkippen", "verzweifeln", "durchbrennen", "zusammentreffen", "fehlschlagen"));

    // ------------------------------------------------------------------ analysis

    /** The verb split into prefix, base and reflexive marker; null if it does not look like a German infinitive. */
    static final class Parts {
        String full, sep = "", insep = "", base;
        boolean reflexive;
    }

    /** Common verbs for exercises: the built-in irregular verbs and the common regular ones, sorted. */
    static List<String> practiceVerbs() {
        java.util.TreeSet<String> s = new java.util.TreeSet<>(TABLE.keySet());
        s.addAll(COMMON_WEAK);
        return new ArrayList<>(s);
    }

    /** The modal verbs. */
    static boolean isModal(String v) {
        return MODALS.contains(v);
    }

    /**
     * The verb's parts. A separable prefix is named only before a verb this class knows (ankommen, ablehnen,
     * vorbereiten), because other words begin like that too (anderen, zufrieden).
     */
    static Parts analyze(String input) {
        return analyze(input, false);
    }

    /** @param anyVerb take a separable prefix off before any infinitive: the word is known to be a verb */
    private static Parts analyze(String input, boolean anyVerb) {
        if (input == null) return null;
        String s = Text.clean(input).toLowerCase(Locale.GERMAN);
        Parts p = new Parts();
        if (s.startsWith("sich ")) {
            p.reflexive = true;
            s = s.substring(5).trim();
        }
        String word = WORD_PREFIX.get(s);
        if (word != null) {
            p.full = s;
            p.sep = word;
            p.base = s.substring(word.length());
            return p;
        }
        if (!isInfinitive(s)) return null;
        p.full = s;
        String two = TWO_WORDS.get(s);
        if (two != null) {
            p.sep = two;
            p.base = s.substring(two.length());
            return p;
        }
        p.sep = separable(s, anyVerb);
        String v = s.substring(p.sep.length());                 // the verb without its separable prefix
        p.base = v;
        if (!p.sep.isEmpty() || WEAK_VERBS.contains(s)) return p;  // vor|bereiten, an|erkennen: the base keeps be-, er-
        String pre = row(v) == null ? insepPrefix(v) : null;
        if (pre == null) return p;
        p.insep = pre;
        p.base = v.substring(pre.length());
        // two of them before a strong verb: miss|ver|stehen
        String in = p.insep, b = p.base;
        while (row(b) == null && (pre = insepPrefix(b)) != null) {
            in += pre;
            b = b.substring(pre.length());
        }
        if (row(b) != null) {
            p.insep = in;
            p.base = b;
        }
        return p;
    }

    /** The row of a strong or irregular verb, or null. */
    private static String[] row(String verb) {
        String[] e = TABLE.get(verb);
        return e != null ? e : EXTRA.get(verb);
    }

    /**
     * The separable prefix of the verb, or "": an|kommen, vor|bereiten, also two of them (vor|an|kommen →
     * "voran"). With anyVerb any infinitive may follow it, so whole verbs that only look prefixed are listed
     * in {@link #NOT_SEPARABLE}; else only a known verb.
     */
    private static String separable(String s, boolean anyVerb) {
        if (row(s) != null || NOT_SEPARABLE.contains(s)) return "";
        for (String pre : BOTH) if (insepBoth(s, pre)) return "";
        for (String pre : SEPARABLE) {
            if (s.length() <= pre.length() + 2 || !s.startsWith(pre)) continue;
            if (MOSTLY_INSEPARABLE.contains(pre) && !SEPARABLE_VERBS.contains(s)) continue;
            if (pre.equals("hin") && s.startsWith("hinter")) continue;         // hinter|lassen
            String rest = s.substring(pre.length());
            if (participles().containsKey(rest) && row(rest) == null) return "";  // abgefahren is no verb ab|gefahren
            String inner = separable(rest, anyVerb);
            if (inner.isEmpty() && !knownVerb(rest) && !(anyVerb && likeVerb(rest))) continue;
            // abzugeben is "ab zu geben", not ab|zu|geben; but hin|zu|fügen
            if (inner.startsWith("zu") && !HINZU.contains(s)) return "";
            return pre + inner;
        }
        return "";
    }

    /** A verb of the tables and lists, also with inseparable prefixes: kommen, bekommen, lehnen, bereiten. */
    private static boolean knownVerb(String v) {
        if (row(v) != null || COMMON_WEAK.contains(v) || WEAK_BASES.contains(v) || WEAK_VERBS.contains(v)) return true;
        String pre = insepPrefix(v);
        return pre != null && knownVerb(v.substring(pre.length()));
    }

    /** An infinitive whose stem has a vowel: bereiten, ehren, ändern; not "tworten" → see NOT_SEPARABLE, not "cken". */
    private static boolean likeVerb(String rest) {
        if (rest.length() < 4 || !isInfinitive(rest)) return false;
        String st = rest.endsWith("eln") || rest.endsWith("ern") ? rest.substring(0, rest.length() - 3)
                : rest.substring(0, rest.length() - 2);
        if (st.equals("ig") || st.equals("ier")) return false;                 // ein|igen, rad|ieren
        // a German verb stem does not begin with two equal consonants or such clusters
        if (st.length() >= 2 && st.charAt(0) == st.charAt(1) && "aeiouäöü".indexOf(st.charAt(0)) < 0) return false;
        return hasVowel(st);
    }

    private static boolean insepBoth(String s, String pre) {
        return s.length() > pre.length() + 2 && s.startsWith(pre) && inseparable(s, pre)
                && isInfinitive(s.substring(pre.length()));
    }

    /** The inseparable prefix of a verb that has no separable one and is not in the table; null if none. */
    private static String insepPrefix(String s) {
        if (NOT_PREFIXED.contains(s)) return null;
        for (String pre : BOTH) if (insepBoth(s, pre)) return pre;
        for (String pre : INSEPARABLE) {
            if (!s.startsWith(pre)) continue;
            String rest = s.substring(pre.length());
            int min = pre.equals("emp") ? 4 : 5;                               // emp|ören
            if (row(rest) != null || (rest.length() >= min && likeVerb(rest))) return pre;
        }
        return null;
    }

    static boolean isInfinitive(String s) {
        if (s.length() < 3 || !s.matches("[a-zäöüß]+")) return false;
        return s.endsWith("en") || s.endsWith("ern") || s.endsWith("eln") || s.equals("tun") || s.equals("sein")
                || WORD_PREFIX.containsKey(s);
    }

    static boolean isIrregular(String base) {
        return TABLE.containsKey(base);
    }

    // ------------------------------------------------------------------ rules

    private static String stem(String inf) {
        if (inf.equals("tun")) return "tu";
        if (inf.equals("sein")) return "sei";
        if (inf.equals("knien")) return "knie";
        if (inf.endsWith("eln") || inf.endsWith("ern")) return inf.substring(0, inf.length() - 1);
        return inf.substring(0, inf.length() - 2);
    }

    /** Stem needs an extra "e" before -t/-st: arbeit-e-t, öffn-e-t, find-e-t. */
    static boolean needsE(String stem) {
        if (stem.isEmpty()) return false;
        char last = stem.charAt(stem.length() - 1);
        if (last == 't' || last == 'd') return true;
        if ((last == 'm' || last == 'n') && stem.length() >= 2) {
            char before = stem.charAt(stem.length() - 2);
            if (before == 'h' && stem.length() >= 3 && stem.charAt(stem.length() - 3) == 'c') return true;  // rechn-, zeichn-
            return "lrhmnaeiouäöüy".indexOf(before) < 0;
        }
        return false;
    }

    private static boolean sibilant(String s) {
        return s.endsWith("s") || s.endsWith("ß") || s.endsWith("z") || s.endsWith("x");
    }

    private static String[] present(String base, String[] e) {
        String[] fixed = PRESENT.get(base);
        if (fixed != null) return fixed.clone();
        String st = stem(base);
        String ich = base.endsWith("eln") ? st.substring(0, st.length() - 2) + "le" : st + "e";
        String t = needsE(st) ? "et" : "t";
        String du = e != null && !e[1].isEmpty() ? e[1] : st + (needsE(st) ? "est" : sibilant(st) ? "t" : "st");
        String er = e != null && !e[2].isEmpty() ? e[2] : st + t;
        return new String[]{ich, du, er, base, st + t, base};
    }

    private static String[] past(String base, String[] e) {
        if (base.equals("sein")) return new String[]{"war", "warst", "war", "waren", "wart", "waren"};
        String st = stem(base);
        String p = e != null ? e[3] : st + (needsE(st) ? "ete" : "te");
        if (p.endsWith("te")) return new String[]{p, p + "st", p, p + "n", p + "t", p + "n"};
        boolean dt = p.endsWith("t") || p.endsWith("d");
        String du = p + (dt || sibilant(p) || p.endsWith("sch") ? "est" : "st");
        String ihr = p + (dt ? "et" : "t");
        String wir = p + (p.endsWith("e") ? "n" : "en");
        return new String[]{p, du, p, wir, ihr, wir};
    }

    /** Participle II of a built-in irregular verb or, by the rule, of a regular one without a prefix. */
    private static String participle(String base) {
        return participle(base, TABLE.get(base));
    }

    private static String participle(String base, String[] e) {
        if (e != null) return e[4];
        String st = stem(base);
        String t = needsE(st) ? "et" : "t";
        if (foreign(base)) return st + t;
        return "ge" + st + t;
    }

    /** studieren, probieren: no ge- in the participle; schmieren, zieren are not such verbs. */
    private static boolean foreign(String base) {
        return base.endsWith("ieren") && hasVowel(base.substring(0, base.length() - 5));
    }

    /** du-imperative of the base verb; null for modal verbs (they have none). */
    private static String imperativeDu(String base, String[] e) {
        if (MODALS.contains(base)) return null;
        String fixed = IMPERATIVE_DU.get(base);
        if (fixed != null) return fixed;
        String st = stem(base);
        if (e != null && !e[1].isEmpty()) {
            String du = e[1];
            boolean umlaut = du.contains("ä") || du.contains("ö") || du.contains("ü");
            if (!umlaut) {                              // e → i / ie verbs: gib, nimm, lies, iss
                if (du.endsWith("sst")) return du.substring(0, du.length() - 1);
                if (du.endsWith("st") && sibilant(st)) return du.substring(0, du.length() - 1);
                if (du.endsWith("st")) return du.substring(0, du.length() - 2);
                return du.substring(0, du.length() - 1);
            }
        }
        if (base.endsWith("eln")) return st.substring(0, st.length() - 2) + "le";
        if (base.endsWith("ern")) return st + "e";      // ändere, wandere
        // -igen keeps the e too (Duden: entschuldige!, erledige!); not -eigen, whose e is optional (zeig!, steig!)
        if (base.endsWith("igen") && !base.endsWith("eigen")) return st + "e";
        if (needsE(st)) return st + "e";
        return st;
    }

    /** The forms of a verb without its separable prefix. */
    private static final class Core {
        String[] pres, past;
        String pp, impDu;
        /** The participle begins with the ge- that an inseparable prefix replaces (gegangen; not gewonnen). */
        boolean ge;
        boolean irregular, sein;
    }

    /** Strong verbs that begin with "ge" themselves and still take ge-: gegangen, gegeben, gegolten. */
    private static final Set<String> GE_STEMS = new HashSet<>(Arrays.asList("gehen", "geben", "gelten"));

    /**
     * @param verb the verb without its separable prefix: gehen, verstehen, missverstehen, bereiten
     * @param weak conjugate by the rule although the base is a strong verb (begleiten, einweichen)
     */
    private static Core core(String verb, boolean weak) {
        Core c = new Core();
        String[] e = weak ? null : row(verb);
        String pre = e == null ? insepPrefix(verb) : null;
        if (pre != null) {
            c = core(verb.substring(pre.length()), weak || WEAK_VERBS.contains(verb));
            for (int i = 0; i < 6; i++) {
                c.pres[i] = pre + c.pres[i];
                c.past[i] = pre + c.past[i];
            }
            c.pp = pre + (c.ge ? c.pp.substring(2) : c.pp);
            c.ge = false;
            if (c.impDu != null) c.impDu = pre + c.impDu;
            c.sein = SEIN.contains(verb);
            return c;
        }
        c.pres = present(verb, e);
        c.past = past(verb, e);
        c.pp = participle(verb, e);
        c.impDu = imperativeDu(verb, e);
        c.irregular = e != null;
        c.ge = c.pp.startsWith("ge") && (e == null ? !foreign(verb) : !verb.startsWith("ge") || GE_STEMS.contains(verb));
        c.sein = e != null ? e[5].equals("s") : SEIN.contains(verb);
        return c;
    }

    // ------------------------------------------------------------------ table

    static Conjugation conjugate(String input) {
        Parts p = analyze(input, true);
        if (p == null) return null;
        String verb = p.insep + p.base;                         // without the separable prefix
        Core core = core(verb, WEAK_VERBS.contains(p.full));
        String[] pres = core.pres, pst = core.past;
        boolean twoWords = TWO_WORDS.containsKey(p.full);
        String pp = p.sep + (twoWords ? " " : "") + core.pp;
        String impDu = core.impDu;
        boolean sein = !p.reflexive && (SEIN.contains(p.full) || SEIN.contains(verb) || core.sein);
        String aux = sein ? "sein" : "haben";
        String inf = twoWords ? p.sep + " " + p.base : p.full;
        String sepWord = p.sep.matches("wieder(gut|her)") ? "wieder " + p.sep.substring(6) : p.sep;   // ich mache es wieder gut
        String[] presF = new String[6], pstF = new String[6], perf = new String[6], fut = new String[6];
        String[] auxP = PRESENT.get(aux);
        String[] werden = PRESENT.get("werden");
        for (int i = 0; i < 6; i++) {
            String r = p.reflexive ? " " + REFL[i] : "";
            String s = p.sep.isEmpty() ? "" : " " + sepWord;
            presF[i] = pres[i] + r + s;
            pstF[i] = pst[i] + r + s;
            perf[i] = auxP[i] + r + " " + pp;
            fut[i] = werden[i] + r + " " + inf;
        }
        List<Conjugation.Tense> tenses = new ArrayList<>();
        tenses.add(new Conjugation.Tense("Present", "Präsens", PERSONS, presF));
        tenses.add(new Conjugation.Tense("Simple past", "Präteritum", PERSONS, pstF));
        tenses.add(new Conjugation.Tense("Perfect", "Perfekt", PERSONS, perf));
        tenses.add(new Conjugation.Tense("Future", "Futur I", PERSONS, fut));
        if (impDu != null) {
            String s = p.sep.isEmpty() ? "" : " " + sepWord;
            String ihrForm = verb.equals("sein") ? "seid" : pres[4];
            String sieForm = verb.equals("sein") ? "seien" : verb;
            String[] imp = {
                    impDu + (p.reflexive ? " dich" : "") + s,
                    ihrForm + (p.reflexive ? " euch" : "") + s,
                    sieForm + " Sie" + (p.reflexive ? " sich" : "") + s};
            tenses.add(new Conjugation.Tense("Imperative", "Imperativ", IMP_PERSONS, imp));
        }
        List<Conjugation.Info> info = new ArrayList<>();
        info.add(new Conjugation.Info("Type", core.irregular ? "Irregular" : "Regular"));
        info.add(new Conjugation.Info("Perfect with", aux));
        info.add(new Conjugation.Info("Participle", pp));
        if (!p.sep.isEmpty()) info.add(new Conjugation.Info("Separable prefix", p.sep));
        return new Conjugation(Lang.DE, (p.reflexive ? "sich " : "") + p.full, info, tenses);
    }

    /**
     * The forms a learner needs with a German verb, on one line as Leo and Pons show them: the er-form of the
     * present, of the simple past and of the perfect, "sieht fern · sah fern · hat ferngesehen". Null for a word
     * that is not one infinitive (a phrase, a form).
     */
    static String principalParts(String infinitive) {
        if (infinitive == null || !isInfinitive(Text.clean(infinitive).toLowerCase(Locale.GERMAN).replaceFirst("^sich ", ""))) return null;
        Conjugation c = conjugate(infinitive);
        if (c == null || c.tenses.size() < 3) return null;
        String present = c.tenses.get(0).form(2).trim(), past = c.tenses.get(1).form(2).trim(),
                perfect = c.tenses.get(2).form(2).trim();
        if (present.isEmpty() || past.isEmpty() || perfect.isEmpty()) return null;
        return present + " · " + past + " · " + perfect;
    }

    // ------------------------------------------------------------------ form → infinitive

    private static Map<String, String> reverse;

    private static synchronized Map<String, String> reverse() {
        if (reverse != null) return reverse;
        Map<String, String> m = new HashMap<>();
        Set<String> imperative = new HashSet<>();
        List<String> infs = new ArrayList<>(TABLE.keySet());
        java.util.Collections.sort(infs);
        // present, past and participle first; an imperative only where no such form has the spelling (heiß)
        for (String tense : new String[]{"Present", "Simple past", "Imperative"}) {
            for (String inf : infs) {
                Conjugation c = conjugate(inf);
                if (c == null) continue;
                for (Conjugation.Tense t : c.tenses) {
                    if (!t.name.equals(tense)) continue;
                    for (String f : t.forms) {
                        if (f.contains(" ") || m.containsKey(f)) continue;
                        m.put(f, inf);
                        if (tense.equals("Imperative")) imperative.add(f);
                    }
                }
                if (tense.equals("Simple past")) m.putIfAbsent(participle(inf), inf);
            }
        }
        // Konjunktiv II of the common verbs (hätte → haben, möchte → mögen, wüsste → wissen), after the
        // tenses above so a real present or past form keeps its verb
        for (int i = 0; i < SUBJUNCTIVE.length; i += 2) {
            String ich = SUBJUNCTIVE[i], inf = SUBJUNCTIVE[i + 1];
            for (String f : new String[]{ich, ich + "st", ich + "n", ich + "t"}) m.putIfAbsent(f, inf);
        }
        m.putIfAbsent("wärst", "sein");
        m.putIfAbsent("wärt", "sein");
        for (String f : SUBJUNCTIVE) imperative.remove(f);
        imperativeOnly = imperative;
        reverse = m;
        return m;
    }

    /** Whether the word is only a du-imperative of a built-in verb (geh, komm, lies; not gehe, ich gehe). */
    static boolean isImperativeOnly(String word) {
        reverse();
        return imperativeOnly.contains(Text.clean(word).toLowerCase(Locale.GERMAN));
    }

    /** Forms of the built-in verbs that are only a du-imperative (heiß of heißen, weis of weisen). */
    private static Set<String> imperativeOnly;

    /**
     * The infinitive of a present, past, participle or Konjunktiv II form of a built-in irregular verb (weiß →
     * wissen, war → sein, gelesen → lesen); null for other words and for a mere imperative (heiß is not heißen).
     */
    static String formOf(String word) {
        String w = Text.clean(word).toLowerCase(Locale.GERMAN);
        String inf = reverse().get(w);
        return inf == null || imperativeOnly.contains(w) || inf.equals(w) ? null : inf;
    }

    /** ich-form of the Konjunktiv II → infinitive, for the verbs it is common with (not fahren: führe is führen). */
    private static final String[] SUBJUNCTIVE = {
            "wäre", "sein", "hätte", "haben", "würde", "werden", "könnte", "können", "müsste", "müssen",
            "dürfte", "dürfen", "möchte", "mögen", "wüsste", "wissen", "brächte", "bringen", "dächte", "denken",
            "gäbe", "geben", "käme", "kommen", "ginge", "gehen", "ließe", "lassen", "täte", "tun", "stünde", "stehen",
            "stände", "stehen", "fände", "finden", "hielte", "halten", "bliebe", "bleiben", "läge", "liegen",
            "sähe", "sehen", "nähme", "nehmen", "kennte", "kennen"};

    private static Map<String, String> participles;

    /** Participle II → infinitive for the built-in irregular verbs (gestanden → stehen). */
    private static synchronized Map<String, String> participles() {
        if (participles != null) return participles;
        Map<String, String> m = new HashMap<>();
        for (String inf : TABLE.keySet()) m.putIfAbsent(participle(inf), inf);
        participles = m;
        return m;
    }

    /**
     * The infinitive of a strong participle with a prefix: verstanden → verstehen, zerbrochen → zerbrechen
     * (inseparable: no ge), angefangen → anfangen, eingeschlafen → einschlafen (separable + ge); null otherwise.
     */
    static String strongParticiple(String w) {
        Map<String, String> pp = participles();
        // a separable and an inseparable prefix, no ge: anerkannt → anerkennen, zurückbekommen. Only where that
        // verb's participle is the word (einverstanden is an adjective: there is no einverstehen).
        if (!NOT_PARTICIPLES.contains(w)) {
            for (String pre : SEPARABLE) {
                if (!w.startsWith(pre)) continue;
                String rest = w.substring(pre.length());
                for (String in : INSEPARABLE) {
                    if (in.equals("ge") || !rest.startsWith(in) || rest.length() <= in.length() + 3) continue;
                    String inf = pp.get("ge" + rest.substring(in.length()));
                    if (inf == null || inf.startsWith("ge") || NO_INSEPARABLE.contains(inf)) continue;
                    Conjugation c = conjugate(pre + in + inf);
                    if (c == null) continue;
                    for (Conjugation.Info i : c.info) if (i.label.equals("Participle") && i.value.equals(w)) return pre + in + inf;
                }
            }
        }
        for (String pre : SEPARABLE) {
            if (!w.startsWith(pre) || w.length() <= pre.length() + 4) continue;
            String rest = w.substring(pre.length());
            String inf = rest.startsWith("ge") ? pp.get(rest) : null;
            if (inf != null && !INSEPARABLE_VERBS.contains(pre + inf) && isInfinitive(pre + inf)) return pre + inf;
        }
        for (String[] group : new String[][]{INSEPARABLE, BOTH}) {
            for (String pre : group) {
                if (!w.startsWith(pre) || w.length() <= pre.length() + 3) continue;
                String rest = w.substring(pre.length());
                if (rest.startsWith("ge") || pre.equals("ge")) continue;
                String inf = pp.get("ge" + rest);
                if (inf == null || NO_INSEPARABLE.contains(inf)) continue;
                if (inf.startsWith("ge") && !participle(inf).startsWith("gege")) continue; // gelingen: miss|lungen
                if (group == BOTH && !inseparable(pre + inf, pre)) continue;
                if (!isInfinitive(pre + inf)) continue;                                // verwesen is not ver|sein
                return pre + inf;
            }
        }
        return null;
    }

    /**
     * Strong verbs with no inseparable-prefix verb: bewusst and unterbewusst are adjectives, not participles of a
     * bewissen or unterbewissen.
     */
    private static final Set<String> NO_INSEPARABLE = new HashSet<>(Arrays.asList("wissen"));

    /** Adjectives that look like a participle with two prefixes (ein|ver|standen). */
    private static final Set<String> NOT_PARTICIPLES = new HashSet<>(Arrays.asList("einverstanden"));

    /** Participles the rules get wrong: erwogen is from erwägen, not wiegen; hineingeraten from geraten. */
    private static final Map<String, String> ODD_PARTICIPLES = new HashMap<>();
    static {
        ODD_PARTICIPLES.put("erwogen", "erwägen");
        ODD_PARTICIPLES.put("bewogen", "bewegen");
        ODD_PARTICIPLES.put("abgewogen", "abwägen");
        ODD_PARTICIPLES.put("hineingeraten", "hineingeraten");
        ODD_PARTICIPLES.put("misslungen", "misslingen");
    }

    /** True if the word is a prefix and a built-in verb (belegen, verlegen, widerlegen, hinterlegen, anfangen). */
    private static boolean prefixedVerb(String w) {
        for (String[] group : new String[][]{SEPARABLE, INSEPARABLE, BOTH}) {
            for (String pre : group) {
                if (!w.startsWith(pre) || w.length() < pre.length() + 4) continue;
                String rest = w.substring(pre.length());
                if (TABLE.containsKey(rest) || COMMON_WEAK.contains(rest)) return true;
            }
        }
        return false;
    }

    /** True if the word is a form of a built-in irregular verb (habe, ging, gegessen …) or such an infinitive. */
    static boolean isKnownForm(String word) {
        String w = Text.clean(word).toLowerCase(Locale.GERMAN);
        return TABLE.containsKey(w) || reverse().containsKey(w);
    }

    /**
     * Infinitive for a verb form: "habe" → "haben", "ging" → "gehen", "machte" → "machen".
     * Regular forms are guessed by their endings, so only call this for words known to be verbs.
     */
    static String lemma(String word) {
        List<String> all = lemmas(word);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * The infinitive of a form known for sure (a built-in irregular verb: ging, hätte, verstanden), or null when
     * only the rules could guess it.
     */
    static String knownLemma(String word) {
        String w = Text.clean(word).toLowerCase(Locale.GERMAN);
        if (w.isEmpty() || w.contains(" ")) return null;
        if (GE_INFINITIVES.contains(w)) return w;
        String known = reverse().get(w);
        if (known != null) return known;
        String odd = ODD_PARTICIPLES.get(w);
        if (odd != null) return odd;
        if (isInfinitive(w) && (TABLE.containsKey(w) || prefixedVerb(w))) return w;
        String strong = strongParticiple(w);
        return strong;
    }

    /** Verbs that are spelled like the participle of their base verb: gefallen (es gefällt mir), geraten. */
    private static final Set<String> GE_INFINITIVES = new HashSet<>(Arrays.asList("gefallen", "geraten"));

    /** A prefix and a form of a built-in irregular verb: verlässt → verlassen, bekam → bekommen; else null. */
    private static String prefixedForm(String w) {
        for (String[] group : new String[][]{INSEPARABLE, BOTH, SEPARABLE}) {
            for (String pre : group) {
                if (!w.startsWith(pre) || w.length() < pre.length() + 3) continue;
                String rest = w.substring(pre.length());
                String inf = reverse().get(rest);
                if (inf == null || rest.startsWith("ge") || inf.equals("sein")) continue;  // gewesen: no prefix
                if (group == BOTH && !inseparable(pre + inf, pre)) continue;
                if (group == SEPARABLE && MOSTLY_INSEPARABLE.contains(pre) && !SEPARABLE_VERBS.contains(pre + inf)) continue;
                if (isInfinitive(pre + inf)) return pre + inf;
            }
        }
        return null;
    }

    /** ge-verbs whose forms look like participles (gewöhnt is er gewöhnt, gehört also er gehört). */
    private static final Set<String> GE_VERBS = new HashSet<>(Arrays.asList(
            "gehören", "gewöhnen", "gebrauchen", "genehmigen", "gestatten", "gefährden", "gestalten", "gewähren",
            "geleiten", "genügen", "gelangen", "gedulden"));

    /**
     * Infinitives a verb form may belong to, the likeliest first: "wartet" → warten (not waren), "passt" →
     * passen, "hätte" → haben, "gewöhnt" → gewöhnen and wöhnen. Regular forms are guessed by their endings,
     * so the later ones are often no words at all: callers with a dictionary keep the known ones.
     */
    static List<String> lemmas(String word) {
        List<String> out = new ArrayList<>();
        String w = Text.clean(word).toLowerCase(Locale.GERMAN);
        if (w.isEmpty() || !w.matches("[a-zäöüß ]+")) return out;
        if (w.startsWith("sich ") && isInfinitive(w.substring(5))) {
            out.add(w);
            return out;
        }
        if (w.contains(" ")) return out;
        // bewusst, unbewusst, selbstbewusst: adjectives, not a guessed weak verb (bewussen)
        if (w.endsWith("bewusst")) return out;
        String known = knownLemma(w);
        if (known != null) {
            out.add(known);
            return out;
        }
        // arbeiteten, warteten: a past plural of a stem in t/d, no infinitive (beten, vertreten are)
        if (w.endsWith("eten") && w.length() > 7 && needsE(w.substring(0, w.length() - 4)) && hasVowel(w.substring(0, w.length() - 4)))
            addLemma(out, infinitiveOf(w.substring(0, w.length() - 4)));
        if (isInfinitive(w)) addLemma(out, w);
        addLemma(out, prefixedForm(w));                                        // verlässt → verlassen
        // a separable prefix and a weak participle: kennengelernt → kennenlernen, aufgemacht → aufmachen
        for (String pre : SEPARABLE) {
            if (!w.startsWith(pre) || !w.startsWith("ge", pre.length()) || !w.endsWith("t") || w.length() < pre.length() + 6) continue;
            if (MOSTLY_INSEPARABLE.contains(pre)) continue;
            String rest = participleStem(w.substring(pre.length()));
            if (rest != null && hasVowel(rest)) addLemma(out, pre + infinitiveOf(rest));
        }
        if (w.startsWith("ge") && w.endsWith("t") && w.length() > 5) {
            String rest = participleStem(w);
            List<String> regular = new ArrayList<>();
            if (rest != null && hasVowel(rest)) addLemma(regular, infinitiveOf(rest));
            List<String> geVerb = finite(w);                                   // gewöhnt, gehörst: a ge-verb
            for (String g : geVerb) if (GE_VERBS.contains(g)) addLemma(out, g);
            for (String g : regular) addLemma(out, g);
            for (String g : geVerb) addLemma(out, g);
            return out;
        }
        for (String g : finite(w)) addLemma(out, g);
        // leert, beschwert are of leeren, beschweren (dauert of dauern); feiert of feiern (probiert of probieren)
        for (String g : new ArrayList<>(out)) {
            if (g.endsWith("ern") && hasVowel(g.substring(0, g.length() - 3))) addLemma(out, g.substring(0, g.length() - 1) + "en");
            if (g.endsWith("ieren")) addLemma(out, g.substring(0, g.length() - 2) + "n");
        }
        return out;
    }

    /** gemacht → mach, gearbeitet → arbeit, gereist → reis; null if too short. */
    private static String participleStem(String w) {
        if (!w.startsWith("ge") || !w.endsWith("t") || w.length() < 5) return null;
        String rest = w.substring(2, w.length() - 1);
        if (rest.endsWith("e") && needsE(rest.substring(0, rest.length() - 1))) rest = rest.substring(0, rest.length() - 1);
        return rest.length() >= 2 ? rest : null;
    }

    /** Infinitives of a present or past form by its ending, likeliest first. */
    private static List<String> finite(String w) {
        List<String> out = new ArrayList<>();
        // a stem in t/d (or öffn-, atm-) keeps an e before the ending: wartet → warten, not war + tet
        for (String end : new String[]{"etest", "eten", "etet", "ete", "est", "et"}) {
            if (!w.endsWith(end) || w.length() - end.length() < 3) continue;
            String s = w.substring(0, w.length() - end.length());
            if (needsE(s) && hasVowel(s)) addLemma(out, infinitiveOf(s));
            break;
        }
        // a stem in s, ß, z: passt → pass-t, hasst, vermisst (not pas-st); else lebst → leb-st first
        if (w.endsWith("st") && w.length() >= 5) {
            String sib = w.substring(0, w.length() - 1), st = w.substring(0, w.length() - 2);
            if (st.endsWith("e") && needsE(st.substring(0, st.length() - 1))) st = st.substring(0, st.length() - 1);
            if (sibilant(st)) addLemma(out, infinitiveOf(sib));
            if (hasVowel(st)) addLemma(out, infinitiveOf(st));
            if (!sibilant(st) && sibilant(sib)) addLemma(out, infinitiveOf(sib));   // reist: reis-t
        }
        for (String end : new String[]{"test", "teten", "tet", "ten", "te", "st", "t", "e"}) {
            // (übt, übte: the one common verb with so short a stem)
            if (w.endsWith(end) && (w.length() - end.length() >= 3 || w.equals("üb" + end))) {
                String rest = w.substring(0, w.length() - end.length());
                if (rest.endsWith("e") && needsE(rest.substring(0, rest.length() - 1))) rest = rest.substring(0, rest.length() - 1);
                if (hasVowel(rest)) addLemma(out, infinitiveOf(rest));
                break;
            }
        }
        // ich-form of a stem in t/d: erwarte → erwarten, fürchte → fürchten (also machte → machten: known words decide)
        if (w.endsWith("te") && w.length() >= 5 && needsE(w.substring(0, w.length() - 1)))
            addLemma(out, infinitiveOf(w.substring(0, w.length() - 1)));
        return out;
    }

    /** Stem → infinitive: sammel → sammeln, wander → wandern; spiel → spielen, verlier → verlieren. */
    private static String infinitiveOf(String rest) {
        boolean shortE = (rest.endsWith("el") || rest.endsWith("er")) && !rest.endsWith("iel") && !rest.endsWith("ier");
        if (shortE) return rest + "n";
        // sammle, handle, wechsle: the ich-form of -eln drops the e of the stem
        int n = rest.length();
        if (n >= 4 && rest.charAt(n - 1) == 'l'
                && ("aeiouäöüylhr".indexOf(rest.charAt(n - 2)) < 0 || rest.startsWith("ch", n - 3)))  // lächle; not fühle
            return rest.substring(0, n - 1) + "eln";
        return rest + "en";
    }

    private static boolean hasVowel(String s) {
        for (char c : s.toCharArray()) if ("aeiouäöüy".indexOf(c) >= 0) return true;
        return false;
    }

    private static void addLemma(List<String> out, String l) {
        if (l != null && !out.contains(l)) out.add(l);
    }
}
