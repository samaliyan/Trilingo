package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A German official letter explained (from the Jobcenter, the tax office, the foreigners' office, a landlord,
 * a debt collector …): who sent it, what kind of letter it is, the deadlines and appointments in it, sums of
 * money, reference numbers, the office words in it with their meaning, and what to do. All on the phone, by
 * rules and a word list; no text leaves it. It does not replace advice: the screen says so. Pure Java.
 * <p>
 * Format of {@code letters.txt}: sections {@code [sender]}, {@code [kind]} and {@code [term]}; each line is a
 * pattern (a regular expression, case does not count), a TAB, the Persian and the English explanation; a
 * kind has two more columns: what to do, in Persian and in English. A kind's pattern may have a name before it
 * ({@code @granted Bewilligungsbescheid|…}): then {@link LetterKinds} decides, not the pattern alone.
 */
final class Letters {
    static final class Entry {
        final Pattern pattern;
        final String label, fa, en, doFa, doEn;
        /** A kind's name in {@link LetterKinds} ("granted"); empty when its pattern alone decides. */
        final String id;

        Entry(String id, String pattern, String fa, String en, String doFa, String doEn) {
            this.id = id;
            this.pattern = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            this.label = pattern;
            this.fa = fa;
            this.en = en;
            this.doFa = doFa;
            this.doEn = doEn;
        }

        String explain(Lang l) {
            return l == Lang.FA ? fa : en;
        }

        String todo(Lang l) {
            return l == Lang.FA ? doFa : doEn;
        }
    }

    final List<Entry> senders = new ArrayList<>(), kinds = new ArrayList<>(), terms = new ArrayList<>();

    static Letters read(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) lines.add(l);
        }
        return parse(lines);
    }

    /** The word lists from the file's lines; a damaged line (a pattern that is no regular expression) is left out. */
    static Letters parse(List<String> lines) {
        Letters out = new Letters();
        List<Entry> to = null;
        for (String raw : lines) {
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("//")) continue;
            if (l.equals("[sender]")) to = out.senders;
            else if (l.equals("[kind]")) to = out.kinds;
            else if (l.equals("[term]")) to = out.terms;
            else if (l.startsWith("[") && l.endsWith("]")) to = null;          // a section the app does not know
            else if (to != null) {
                String[] c = raw.split("\t");
                if (c.length < 3 || c[0].trim().isEmpty() || c[1].trim().isEmpty() || c[2].trim().isEmpty()) continue;
                String id = "", pattern = c[0].trim();
                if (pattern.startsWith("@") && pattern.indexOf(' ') > 1) {
                    id = pattern.substring(1, pattern.indexOf(' '));
                    pattern = pattern.substring(pattern.indexOf(' ') + 1).trim();
                }
                try {
                    to.add(new Entry(id, pattern, c[1].trim(), c[2].trim(), c.length > 3 ? c[3].trim() : "",
                            c.length > 4 ? c[4].trim() : ""));
                } catch (java.util.regex.PatternSyntaxException e) {
                    // left out
                }
            }
        }
        return out;
    }

    /** A date in the letter and what it is. */
    static final class Date {
        static final int DEADLINE = 0, APPOINTMENT = 1, OTHER = 2;
        final String date, time, context;
        /** What the camera read here when it was no plain date ("15.O1.2027"): the screen asks to check it; else empty. */
        final String misread;
        final int kind;
        /** The letter gives no year ("bis zum 15.03."): the year is worked out ({@link LetterTimes#complete}), and the screen says so. */
        final boolean yearAdded;

        Date(String date, String time, String context, int kind, boolean yearAdded) {
            this(date, time, context, kind, yearAdded, "");
        }

        Date(String date, String time, String context, int kind, boolean yearAdded, String misread) {
            this.misread = misread;
            this.date = date;
            this.time = time;
            this.context = context;
            this.kind = kind;
            this.yearAdded = yearAdded;
        }
    }

    /** What was found in one letter. */
    static final class Report {
        final List<Entry> senders = new ArrayList<>(), kinds = new ArrayList<>();
        /** Each sender as the letter writes it ("Jobcenter", "Amtsgericht"), in the order of {@link #senders}. */
        final List<String> senderNames = new ArrayList<>();
        /** Office words found, with the word as it stands in the letter. */
        final Map<String, Entry> terms = new LinkedHashMap<>();
        final List<Date> dates = new ArrayList<>();
        /** "innerhalb eines Monats", "binnen zwei Wochen": a time to answer counted from a day ({@link #times} says which). */
        final List<String> periods = new ArrayList<>();
        /** The same times as {@link #periods}, each with where it counts from. */
        final List<LetterTimes.Period> times = new ArrayList<>();
        /** Sentences that speak of a deadline the app could not read ("bis Mitte März", "umgehend"). */
        final List<String> maybe = new ArrayList<>();
        /** With the kind "unclear": the sentences that say yes or no in a way the app is not sure of. */
        final List<String> doubt = new ArrayList<>();
        final List<String> amounts = new ArrayList<>(), references = new ArrayList<>(), ibans = new ArrayList<>();

        boolean isEmpty() {
            return senders.isEmpty() && kinds.isEmpty() && terms.isEmpty() && dates.isEmpty() && periods.isEmpty() && maybe.isEmpty()
                    && amounts.isEmpty() && references.isEmpty() && ibans.isEmpty();
        }

        boolean hasDeadline() {
            if (!periods.isEmpty()) return true;
            for (Date d : dates) if (d.kind == Date.DEADLINE) return true;
            return false;
        }
    }

    private static final String MONTHS = "Januar|Jänner|Februar|März|Maerz|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember";
    private static final Pattern DATE = Pattern.compile(
            // a year of four digits (after a space too) or of two right after the dot; not "15.03. 10:00 Uhr"
            "\\b([0-9]{1,2})\\.\\s?([0-9]{1,2})\\.(\\s?(?:19|20)[0-9]{2}(?![0-9])|[0-9]{2}(?![[0-9]:]))|"
                    + "\\b([0-9]{1,2})\\.\\s?(" + MONTHS + ")\\s+((?:19|20)[0-9]{2})\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /**
     * A time of day: "9:30 Uhr", "9 Uhr", or the start of a span ("9:00 - 10:00 Uhr", "von 8 bis 10 Uhr",
     * "9:00 bis ca. 12:00 Uhr"): an appointment's time is when it starts.
     */
    private static final String UHR = "\\s*(?:(?:-|–|bis|und)\\s*(?:ca\\.|etwa|voraussichtlich)?\\s*[0-9]{1,2}(?:[:.][0-9]{2})?\\s*)?Uhr\\b";
    private static final Pattern TIME = Pattern.compile("\\b([0-9]{1,2})[:.]([0-9]{2})(?=" + UHR + ")|\\b([0-9]{1,2})(?=" + UHR + ")",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BEFORE_DEADLINE = LetterTimes.words(
            // ("fristgerecht zum …" names a contract's end; "endet am" too, unless what ends has to be asked for again)
            "\\b(bis|spätestens|frist(?!gerecht|gemäß|los)\\p{L}*|\\p{L}*frist|\\p{L}+schluss|fällig\\p{L}*|zahlbar|einzureichen|nachzureichen|vorzulegen|"
                    + "eingehen|überweisen|zu zahlen|zahlen\\s+sie|nicht\\s+später\\s+als|stichtag|(?:räumen|übergeben|verlassen)\\s+sie|letzte[rn]?\\s+tag(?:\\s+für\\s+\\p{L}+(?:\\s+\\p{L}+)?)?(?:\\s+ist(?:\\s+der)?)?|(?:\\p{L}*bewilligung\\p{L}*|aufenthalts\\p{L}+|duldung|gültigkeit)\\s+endet|\\p{L}*(?:zahlungs|abgabe|fälligkeits|einreichungs|einsende|vorlage)termin\\p{L}*|"
                    + "erwarten\\s+(?:wir\\s+)?(?:ihre|ihren|den|die|das)\\s+(?:zahlung|überweisung|unterlagen|rückmeldung|antwort|stellungnahme|nachweise?))\\b");
    /** "vom 01.01.2027 bis 30.06.2027": the end of a period that starts with a date, not a deadline. */
    private static final String DAY_PART = "[0-9]{1,2}\\.\\s?(?:[0-9]{1,2}\\.(?:\\s?[0-9]{2,4})?|(?:" + MONTHS + ")(?:\\s+[0-9]{4})?)";
    private static final String TO = "\\s*(?:bis(?:\\s+einschließlich|\\s+einschl\\.)?|-|–)\\s*(?:zum\\s*)?";
    private static final String WEEKDAY_NAME = "(?:Montag|Dienstag|Mittwoch|Donnerstag|Freitag|Samstag|Sonntag)";
    private static final String WEEKDAY = "(?:Montag|Dienstag|Mittwoch|Donnerstag|Freitag|Samstag|Sonntag|Mo|Di|Mi|Do|Fr|Sa|So)\\.?,?\\s*";
    /**
     * A date that names an earlier paper or a fact, not an appointment: "Schreiben vom 20.11.2026", "geb.
     * 01.01.1990", "Kündigung zum 31.03.2027", "Rechnungsdatum 01.12.2026", "seit dem …".
     */
    private static final Pattern REFERENCE_DATE = Pattern.compile(
            "(\\bvom|\\bgeb\\.|\\bgeboren(?:\\s+am)?|\\bzum|\\p{L}+datum\\s*:?|\\p{L}+zeit\\s*:|\\btattag\\s*:?|\\bseit(?:\\s+dem)?)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A "…datum" that names an appointment ("Termindatum", "Prüfungsdatum"); every other one names a fact. */
    private static final Pattern APPOINTMENT_DATUM = Pattern.compile(
            "(?:termin|prüf|prüfung|verhandlung|untersuchung|anhörung|gespräch|vorsprache|veranstaltung|"
                    + "impf|impfung|operation|umzug|übergabe|besichtigung|wartung|ablese|abhol|abholung|vorstellung|sitzung|anreise|"
                    + "einführung|feier|treffen|abnahme|kurs|seminar|maßnahme|schulung|lehrgang|training|unterricht|"
                    // ("start", "beginn", "einzug" only alone or after an event: "Kursbeginn", not "Leistungsbeginn", "Lastschrifteinzug")
                    + "(?:^|kurs|seminar|maßnahme|schulung|lehrgang|training|unterricht|termin|veranstaltung|wohnungs)(?:start|beginn|einzug))s?datum\\s*:?$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A salutation up to its comma ("Sehr geehrte Frau Ali,"); without the comma it is left alone. */
    private static final Pattern SALUTATION = Pattern.compile("sehr geehrte[rs]?\\b[^,\\n]{0,40}?,", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SALUTATION_START = Pattern.compile("\\bsehr geehrte", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final String APPOINTMENT_HINT_WORDS =
            "(?<!zahlungs|abgabe|fälligkeits|einreichungs|einsende|vorlage)termin|einladung|eingeladen|erscheinen|vorsprache|vorzusprechen|vorsprechen|gespräch|findet|statt\\b|erfolgt|erwarten|"
                    + "kurs|seminar|maßnahme|training|lehrgang|unterricht|verhandlung|ablesung|abgestellt|abgeschaltet|untersuchung|"
                    + "\\bmelden|\\bkomm(?:en|t)\\b|einfinden|anhörung|impfung|operation|wartung|gewartet|besichtigung|\\bteil\\b|teilnehmen|übergabe";
    /** Words that make "zum DATE um TIME" an appointment ("Bitte kommen Sie zum …", "sich zum … einzufinden", "Die Übergabe erfolgt zum …"). */
    private static final Pattern ZUM_HINT = Pattern.compile(APPOINTMENT_HINT_WORDS + "|"
            + "\\bgeladen|vorgeladen|vorladung|anwesend|angesetzt|vereinbart|\\bbitten\\s+(?:wir\\s+)?sie\\b|\\bbringen\\s+sie\\b|\\bsprechen\\s+sie\\b|"
            + "(?<!zahlungs|abgabe|fälligkeits|einreichungs|einsende|vorlage)termin|einladung|eingeladen|erscheinen|vorsprache|vor(?:zu)?sprech|gespräch|\\bkomm(?:en|t)\\b|übergabe|besichtigung|"
                    + "ein(?:zu)?find|\\bfinden\\s+sie\\s+sich|vor(?:zu)?stell|\\bstellen\\s+sie\\s+sich|\\bmelden|umzug|ablesung|anhörung|beratung|"
                    + "teil(?:zu)?nehm|untersucht|besichtigt|geimpft|operiert|\\bteil\\b|untersuchung|impfung|abholung|abholen|kurs|seminar|schulung|lehrgang|prüfung|verhandlung",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Words before "zum DATE" that make it the day something starts or stops being valid ("Der Vertrag beginnt zum …"). */
    private static final Pattern VALIDITY = Pattern.compile(
            "\\bbeginn(?:t|en)\\b|\\bend(?:e|et|en)\\b|wirksam|\\bgilt\\b|gültig|kündig|\\bläuft|ablauf|beendet|aufgehoben|eingestellt",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Where a date's own clause ends: ";" or a comma before a new clause ("…, damit wir …", "…, die …"). */
    private static final Pattern CLAUSE_CUT = Pattern.compile(
            ";|(?<![0-9]):(?![0-9])|(?<!Uhr),(?!\\s*(?:[0-9]|um\\b|ab\\b|spätestens\\b|von\\b|gegen\\b|zwischen\\b|bis\\b|beginn|uhrzeit|jeweils\\b|\\(?" + WEEKDAY_NAME + "))"
                    // (after "… 12:00 Uhr," the sentence goes on, "… bei uns vorliegen", unless a new clause starts)
                    + "|(?<=Uhr),(?=\\s*(?:da|weil|damit|wenn|falls|sonst|dass|das|die|der|den|dem|wo|bei\\s+fragen|bitte)\\b)"
                    + "|\\b(?:und|oder|sowie)\\b|\\b(?:um|ohne|statt)\\s+(?![0-9])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** The part of the text before a date that belongs to its clause (after ";", ":" or a comma). */
    // (not the comma of a weekday: "bis Freitag, 15.03.2027")
    private static final Pattern NEAR_CUT = Pattern.compile(";|(?<!tag|woch|\\b(?:Mo|Di|Mi|Do|Fr|Sa|So)\\.?),|(?<![0-9]):(?![0-9])");
    /** What a deadline says after its date: "… ist zum 15.03.2027 fällig", "… müssen bis … vorliegen", "… zu zahlen". */
    private static final Pattern DEADLINE_AFTER = Pattern.compile(
            "fällig|\\b(?:erreicht|vorgelegen)\\s+haben\\b|vorliegen|vorzulegen|eingegangen\\s+sein|\\beingehen|einzureichen|einreichen|nachzureichen|zahlbar|geräumt|abzugeben|"
                    + "zurückzusenden|zurückzuschicken|auszugleichen|überwiesen\\s+sein|"
                    + "\\bzu\\s+(?:zahlen|überweisen|begleichen|räumen|übergeben|entrichten|leisten|beantragen)\\b|"
                    // "… sind zurückzugeben", "… ist beizubringen", "… abzuschließen"
                    + "\\bendet\\s+(?:die|ihre)\\s+\\p{L}*frist|\\b(?:ist|sind)\\s+(?:(?:ihr|ihre|der|die)\\s+)?\\p{L}*(?:zahlungs|abgabe|fälligkeits|einreichungs|einsende|vorlage)termin|\\bbei\\s+uns\\s+sein\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A deadline's verb split around the date: "Bitte reichen Sie die Unterlagen zum 15.03.2027 ein." */
    private static final Pattern SEPARABLE_VERB = Pattern.compile("\\b(?:reichen|legen|senden|schicken|geben)\\s+sie\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SEPARABLE_PARTICLE = Pattern.compile("\\b(?:ein|vor|zurück|ab)\\s*[.!]?\\s*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** "muss … übergeben werden", "muss … erfolgt sein": an obligation by a date. */
    private static final Pattern MUST = Pattern.compile("\\b(?:muss|müssen)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A past participle: "gezahlt", "bezahlt", "beglichen", "überwiesen", "unterschrieben", "erledigt", "storniert" (not "bereit", "dort"). */
    private static final String PARTICIPLE = "(?:\\p{L}*ge\\p{L}+|\\p{L}+(?:iert|folgt))";
    // (with an inseparable prefix only when the thing to be done stands before the date: "Die Rechnung muss am … beglichen werden",
    // not "Am … muss der Beitragssatz erhöht werden", which tells what the office does)
    private static final String PARTICIPLE_PREFIXED = "(?!bereit\\b)(?:be|er|ent|ver|zer|über|unter|miss|wider|voll)\\p{L}{2,}(?:t|en)";
    private static final Pattern MUST_DONE_PREFIXED = Pattern.compile("\\b" + PARTICIPLE_PREFIXED + "(?:\\s+worden)?\\s+sein\\s*[.!]?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MUST_END_PREFIXED = Pattern.compile("\\b" + PARTICIPLE_PREFIXED + "\\s+(?:werden|sein)\\s*[.!]?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MUST_DONE = Pattern.compile("\\b" + PARTICIPLE + "(?:\\s+worden)?\\s+sein\\s*[.!]?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MUST_END = Pattern.compile("\\b" + PARTICIPLE + "\\s+(?:werden|sein)\\s*[.!]?\\s*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** "… sind zurückzugeben", "… ist beizubringen": sein + a zu-infinitive (lowercase: a verb, not "Zuzahlungen"). */
    private static final Pattern SEIN_ZU = Pattern.compile("\\b(?:ist|sind)\\b");
    // (a lowercase verb: not "Zuzahlungen", "unzureichend"; not what may happen: "ist mit … zu rechnen", "ist … zu erreichen")
    private static final Pattern ZU_INFINITIVE = Pattern.compile(
            "(?<![\\p{L}])(?!un)\\p{Ll}{2,}zu\\p{Ll}{3,}en(?![\\p{L}])");
    private static final Pattern ZU_GENERIC = Pattern.compile("\\bzu\\s+(?!rechnen\\b|erreichen\\b|erwarten\\b|besuchen\\b|sehen\\b|finden\\b|beachten\\b|hören\\b|lesen\\b|entnehmen\\b|erkennen\\b|"
                    + "beobachten\\b|haben\\b|sein\\b|bekommen\\b|erhalten\\b|sprechen\\b)\\p{Ll}+en\\s*[.!]?\\s*$");
    /** "nicht (mehr) einzureichen", "nicht zu zahlen", "nicht zu befahren": the duty itself denied. */
    private static final Pattern NEGATED_DUTY = Pattern.compile("\\b(?:nicht|keinesfalls)\\s+(?:mehr\\s+)?(?:zu\\s+\\p{L}+|\\p{L}+zu\\p{L}+en|fällig)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NEGATED = Pattern.compile("\\bnicht\\b(?!\\s+nur\\b)|\\bkeine?[nmrs]?\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Where a sentence part with its own subject and verb starts: the predicate of the date's clause stops before it. */
    private static final Pattern NEW_CLAUSE = Pattern.compile(
            ";|,\\s*(?:da|weil|damit|wenn|falls|sonst|dass|wie|ob|wann|wo|um|ohne|statt|nachdem|sofern|soweit|bitte|wir|ich|sie|es|er|bei\\s+(?:rück)?fragen|für\\s+rückfragen)\\b"
                    + "|,\\s*(?:\\p{L}+\\s+){1,4}(?:ist|sind|wird|werden|muss|müssen|kann|können|hat|haben)\\b"
                    + "|,\\s*(?:\\p{L}+\\s+)?(?:der|die|das|dem|den|denen|deren|dessen|welche\\p{L}*)\\s+(?:sie|wir)\\b"
                    + "|\\b(?:und|oder|aber)\\s+(?:sie|wir|bitte|\\p{L}+\\s+sie)\\b|\\b(?:um|ohne|statt)\\s+(?![0-9])\\p{L}+[^.;]*\\bzu\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** The date's own part of the text before it: after ";", a comma (not a weekday's) or "und/aber/oder". */
    private static final Pattern OWN_CUT = Pattern.compile(";|(?<!tag|woch|\\b(?:Mo|Di|Mi|Do|Fr|Sa|So)\\.?),|\\b(?:und|aber|oder)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A past state of the deadline itself ("war am … fällig", "hätten … vorliegen müssen"): it is no longer to come. */
    private static final Pattern PAST_STATE = Pattern.compile("\\b(?:war|waren|hatte|hatten|hätten|gewesen)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Something asked of the reader: only then is "DATE bis 12 Uhr" a deadline ("Bitte räumen Sie … bis 10 Uhr"). */
    private static final Pattern ASKED = Pattern.compile("\\bbitte\\b|\\bmuss\\b|\\bmüssen\\b|\\bsollen\\b|\\bhaben\\s+sie\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** "Ihr Termin findet … statt", "… ist Ihr Gespräch": an appointment named after its date. */
    // (any compound but a payment's or a filing's: "Zahlungstermin", "Rückzahlungstermin", "Abgabetermin" are deadlines)
    private static final String EVENT_NOUN = "(?:(?:(?!zahlungs|abgabe|fälligkeits|einreichungs|einsende|vorlage)\\p{L})*(?:termin|gespräch|kurs)|seminar|anhörung|verhandlung|untersuchung|prüfung|sitzung)";
    private static final Pattern APPOINTMENT_AFTER = Pattern.compile(
            "\\bfinde[nt]\\b.*\\bstatt\\b|\\b(?:ist|beginnt)\\s+(?:ihr|ihre|der|die|das)\\s+" + EVENT_NOUN + "\\b"
                    + "|\\b(?:ihr|ihre|der|die|das)\\s+" + EVENT_NOUN + "\\s+(?:ist|beginnt|findet)\\b"
                    // "Am … haben Sie Ihren Termin", "Am … wird die Verhandlung fortgesetzt"
                    // (not the perfect tense: "Am … haben Sie Ihren Termin versäumt")
                    + "|\\bhaben\\s+sie\\s+(?:ihr|ihre|ihren|einen|eine)\\s+" + EVENT_NOUN + "\\b(?![^.;]*(?<!\\bwie)\\s(?-i:\\p{Ll}{3,}(?:t|en))\\s*[.!]?\\s*$)"
                    // "Wir erwarten Sie am … zum Gespräch", "Kommen Sie am … zur Vorsprache" (not "die Einladung zum Gespräch")
                    + "|\\b(?:kommen|erwarten|erwartet|erscheinen|einfinden|laden|bitten|melden)\\b[^.;,]*\\bzu(?:m|r)\\s+(?:(?-i:\\p{Ll}+)\\s+)?(?:\\p{L}*gespräch|vorsprache|untersuchung|anhörung|besichtigung|impfung|beratung|vorstellung)\\b"
                    + "|(?:^\\s*|\\b(?:wir|und)\\s+)erwarten\\s+(?:wir\\s+)?(?:sie|ihren\\s+besuch)\\b|\\berwarten\\s+wir\\s+(?:sie|ihren\\s+besuch)\\b|\\berwartet\\s+sie\\b"
                    + "|\\b(?:wird|werden)\\s+(?:ihr|ihre|der|die|das)\\s+" + EVENT_NOUN + "\\b[^.;]*\\b(?:fortgesetzt|durchgeführt|abgehalten|stattfinden)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** An appointment noun as a whole word (its last part), right in the date's clause: "Termin am", "Ihr Gespräch:". */
    private static final Pattern APPOINTMENT_HEAD = Pattern.compile(
            "(?<!(?:gebühr|gebühren|kosten|rechnung|entgelt|betrag)\\s(?:für|zu)\\s(?:die|den|das|ihre|ihren|ihr)\\s)(?<!zahlungs|abgabe|fälligkeits|einreichungs|einsende|vorlage)"
                    + "(?:termin|einladung|gespräch|anhörung|verhandlung|untersuchung|besichtigung|impfung|vorsprache)(?:e|en|s|n)?\\b(?!\\p{L})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** An appointment called off: "entfällt", "wird abgesagt", "findet nicht statt", "fällt aus". */
    private static final Pattern CALLED_OFF = Pattern.compile(
            "\\bentfällt\\b|\\bentfallen\\b|\\babgesagt\\b|\\bnicht\\s+statt\\b|\\bfällt\\b(?![^.;]*\\bnicht\\b)[^.;]*\\baus\\b|\\bstorniert\\b|\\baufgehoben\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** The office calls it off: "Leider müssen wir Ihren Termin am … absagen" (not "Wenn Sie den Termin absagen möchten"). */
    private static final Pattern WE_CALL_OFF = LetterTimes.words("\\bwir\\b[^;]*\\b(?:absagen|abzusagen|verschieben|verlegen|stornieren)\\b|\\bsagen\\s+wir\\b[^;]*\\bab\\b");
    private static final Pattern MOVED = LetterTimes.words("\\b(?:verschoben|verlegt)\\b|\\bwir\\b[^;]*\\b(?:verschieben|verlegen)\\b");
    private static final Pattern TO_NEW_DAY = LetterTimes.words("\\bauf\\s+(?:" + WEEKDAY + ")?(?:den|dem)?\\s*(?:" + WEEKDAY + ")?$|\\bneue[rn]?\\s+\\p{L}*termin\\b[^.;,]*$");
    /** An appointment gone by: "Sie sind zu dem Termin am … nicht erschienen". */
    private static final Pattern MISSED = LetterTimes.words("\\b(?:sind|haben|hat|ist)\\b.*\\b(?:nicht\\s+(?:erschienen|wahrgenommen|gefolgt|gekommen|nachgekommen)|versäumt|verpasst)\\b|\\bnicht\\s+(?:erschienen|wahrgenommen|gefolgt)\\s+(?:sind|haben|ist)\\b");
    /** A cancelled or denied event: "entfällt", "wird abgesagt", "findet keine Beratung statt". */
    // (or over: "Ihr Integrationskurs ist am … beendet", "… ist am … zu Ende")
    private static final Pattern CANCELLED = Pattern.compile("\\bkeine?\\b|\\bnicht\\b|entfällt|abgesagt|\\bfällt\\b.*\\baus\\b|\\bbeendet\\b|\\bzu\\s+ende\\b|\\bendet\\b|\\babgeschlossen\\b|\\bausgelaufen\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A date of something that happened: "Sie wurden am … geblitzt", "Wir haben Ihre E-Mail am … erhalten", "abgebucht". */
    private static final Pattern FACT = Pattern.compile(
            "ereignete|geblitzt|abgebucht|eingezogen|festgestellt|gemessen|(?<!\\bzu )\\berhalten\\b(?!\\s+sie\\b)|stattgefunden|begangen|zugestellt|verursacht|"
                    + "beobachtet|überschritten|eingegangen(?!\\s+sein)|\\berfolgte\\b|erfasst|\\bangehalten|\\bwar\\b|\\bwaren\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** What a "bis" tells about something else than the reader's duty: "Das Verfahren ruht bis …", "Die Praxis ist bis … geschlossen". */
    private static final Pattern STATE_UNTIL = LetterTimes.words(
            "(?:karte|preise?|tarif|fahrplan|zusicherung|zusage)\\b.*\\bgültig\\b|\\bruh(?:t|en)\\b|\\bgeschlossen\\b|\\bgesperrt\\b|\\babge(?:schaltet|stellt)\\b|\\bdauer(?:t|n)\\b|\\bbefreit\\b|\\bbeurlaubt\\b|krankgeschrieben|arbeitsunfähig|"
                    + "\\bunterbrochen\\b|\\bausgesetzt\\b|außer\\s+betrieb|\\bnicht\\s+(?:erreichbar|besetzt|geöffnet|verfügbar|im\\s+büro)\\b|\\bim\\s+urlaub\\b|\\bzahlen\\s+wir\\b|"
                    + "\\b(?:wird|werden)\\b[^.;]*\\b(?:bewilligt|gewährt|gezahlt|ausgezahlt|übernommen|weitergezahlt|durchgeführt|gestrichen|gebaut|renoviert)\\b");
    private static final Pattern WITHIN_DAYS = LetterTimes.words("\\bin\\s+der\\s+zeit\\s+(?:vom|von|zwischen)\\b[^.;,]*");
    /** "vor dem 15.03.2027": a deadline when something is asked of the reader. */
    private static final Pattern VOR_DEM = Pattern.compile("\\bvor\\s+(?:dem|" + WEEKDAY + "(?:dem|den)?)\\s*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Past tense before the date: "Der Betrag war am 01.12.2026 fällig" is no deadline to come. */
    private static final Pattern PAST = Pattern.compile("\\b(?:war|waren|wurde|wurden|hatte|hatten|hätten|gewesen)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A date from which standing hours hold: "Ab dem …", "ab Montag, den …", "seit …". */
    private static final Pattern FROM_ON = Pattern.compile("\\b(?:ab|seit)\\b(?:\\s+\\p{L}+\\.?,?)?(?:\\s+(?:dem|den))?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** "… wird zum 31.03.2027 um 12 Uhr wirksam": a date of validity, named after it. */
    private static final Pattern VALIDITY_AFTER = Pattern.compile("wirksam|\\bgilt\\b|gültig|\\bendet\\b|\\bbeginnt\\b|\\bläuft\\b|freigeschaltet",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Hours that come back every week ("montags bis freitags", "Mo.–Fr.", "werktags"): opening hours, unless a course's. */
    private static final Pattern RECURRING = Pattern.compile(
            "\\b(?:montags|dienstags|mittwochs|donnerstags|freitags|samstags|sonntags|werktags|wochentags|täglich)\\b"
                    + "|\\b(?:mo|di|mi|do|fr|sa)\\.?\\s*(?:-|–|bis)\\s*(?:mi|do|fr|sa|so)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Hours words count in the whole sentence, but not after ";", "…, bei Fragen …" or "…, das Sie … erreichen". */
    private static final Pattern HOURS_CUT = Pattern.compile(";|,\\s*(?:bitte\\s+rufen|bei\\s+(?:rück)?fragen|bei\\s+verhinderung|für\\s+rückfragen|(?:das|die|der|den|dem|wo)\\s+sie)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern STARTS = Pattern.compile("\\bbeginn(?:t|en)?\\b|\\bstartet\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern COURSE = Pattern.compile("kurs|seminar|maßnahme|lehrgang|unterricht|training|schulung",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Words that say a time later in the sentence is an appointment's (not a letter's or a shop's hours). */
    private static final Pattern APPOINTMENT_HINT = Pattern.compile(APPOINTMENT_HINT_WORDS + "|beginn|geprüft|abgelesen|ausgetauscht|eingebaut|repariert|geliefert|zutritt|techniker|monteur|handwerker", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** The day in one sentence, the hour in the next: "für Mittwoch, 03.03.2027 zur Operation eingeplant. Kommen Sie bitte um 7:30 Uhr". */
    private static final Pattern THEN_COME = Pattern.compile(
            "^[^.!?\\n]{0,120}[.!]\\s+(?:bitte\\s+)?(?:kommen|melden|erscheinen|finden|seien)\\s+sie\\s(?![^.!?\\n]*(?:tag|mittwoch|morgen)s?(?!\\p{L}))[^.!?\\n]{0,100}\\sum\\s+[0-9]{1,2}(?:[:.][0-9]{2})?\\s*uhr",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Only "bis" (or a dash) between two dates: the second ends the first one's period. */
    private static final Pattern ONLY_TO = Pattern.compile("^" + TO + "$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Office or phone hours: their time makes no appointment. */
    private static final Pattern HOURS = Pattern.compile(
            "(öffnungs|sprech|service|geschäfts|telefon)zeit|sprechstunde|erreichbar|telefon|rückfrage|fragen|verhinderung|"
                    + "\\brufen|anrufen|\\bgeöffnet|\\bgeschlossen|\\bschließen|(?<!\\bzu )\\berreichen\\b|für sie da|ohne termin|können sie[^.;\\n]{0,40}\\b(?:nur|von|zwischen)\\b|besetzt|\\boffen\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A period's start up to the end date: "01.01.2027 bis", "1. Januar bis zum", "Mo., 10.03.2027 bis Mi., ". */
    private static final String FIRST_DAY_TIME = "(?:\\s*,?\\s*(?:(?:um|von|ab|gegen|beginn:?)\\s*)?[0-9]{1,2}(?:[:.][0-9]{2})?\\s*Uhr\\s*,?)?";
    private static final String RANGE_START = "(?:" + DAY_PART + FIRST_DAY_TIME + TO + "|" + WEEKDAY + DAY_PART + FIRST_DAY_TIME + TO + WEEKDAY + ")$";
    private static final Pattern RANGE = Pattern.compile(RANGE_START, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** "Termin: 10.03. - 12.03.2027": an appointment over days (the word right before the first date). */
    private static final Pattern RANGE_APPOINTMENT = Pattern.compile(
            "((?:termin|\\p{L}*(?:seminar|training|kurs|lehrgang|maßnahme))\\p{L}*(?:\\s+findet)?|gespräch|vorsprache|einladung\\p{L}*)"
                    + "\\s*:?\\s*(?:(?:am|vom)\\s+)?(?:\\p{L}+\\.?,?\\s+)?" + RANGE_START,
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** "Frist: 1. März bis 15. März 2027": a deadline given as a period (the word right before its start). */
    // (only small words between: "Die Einspruchsfrist läuft vom …", not "Frist für Unterlagen aus dem Zeitraum …",
    // whose capitalised nouns say the period is what the papers are about)
    private static final Pattern RANGE_DEADLINE = Pattern.compile(
            "(\\p{L}*frist\\p{L}*|spätestens|fällig\\p{L}*|einzureichen|nachzureichen|vorzulegen|endet)\\s*:?"
                    + "(?:\\s+(?:(?-i:\\p{Ll}+)|am|vom|von|zwischen)){0,4}\\s*" + RANGE_START,
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /**
     * What may stand between a date and its time: "um", "ab", "von", "gegen", "zwischen", "bis" (a deadline's
     * hour), "Beginn:", "Uhrzeit:", "jeweils", a comma, dash or ";". Anything else (office hours, a room, a
     * phone number, another sentence part) and the time is not this date's: better none than a wrong one.
     */
    private static final Pattern TIME_GAP = Pattern.compile(
            "^[\\s,;:–\\-]*(?:(?:jeweils|spätestens|Beginn|Uhrzeit|Zeit|um|ab|von|gegen|zwischen|bis|\\(?" + WEEKDAY_NAME + "\\)?)\\s*:?[\\s,]*)*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A sentence's end: a line break, "! ", "? ", or ". " after a word (not a short abbreviation), a year, ")", "€" or a quote. */
    private static final Pattern SENTENCE_END = Pattern.compile(
            "\\n|[!?] |(?<!\\b(?i:einschl|inkl|zzgl|bzw|bzgl|ggf|evtl|vgl|usw|abs|str|gem|tel|std|ziff|anl|nr|geb|gest|verh|zzt|ehem))(?<=\\p{L}{3}|[0-9]{4}|[)€\"“”])\\. ");
    private static final Pattern SENTENCE_END_FIRST = Pattern.compile("^\\.(\\s|$)|" + SENTENCE_END.pattern());
    private static final Pattern BEFORE_APPOINTMENT = Pattern.compile(
            "((?<!zahlungs|abgabe|fälligkeits|einreichungs|einsende|vorlage)termin|einladung|laden\\s+sie|eingeladen|erscheinen|vorsprache|gespräch|uhrzeit|anhörung|verhandlung|untersuchung|besichtigung|impfung)\\p{L}*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A sum: 1.234,56 or 84,50 or 50,- or 120; thousands only with a dot (a space would join "Seite 2 100 €"). */
    private static final String NUM = "([0-9]{1,3}(?:\\.[0-9]{3})+(?:,[0-9]{1,2}|,-)?|[0-9]{1,9}(?:,[0-9]{1,2}|,-)?)";
    private static final Pattern AMOUNT = Pattern.compile(
            "(?<![[0-9].,])(?:(?:€|EUR\\b)\\s?" + NUM + "|" + NUM + "\\s?(?:€|EUR\\b|Euro\\b))", Pattern.CASE_INSENSITIVE);
    /** A court's letters in a file number ("S 12 AS 345/26"), not a word that starts the next field. */
    private static final String CAPS = "(?!(?:IBAN|BIC|EUR|DE|BLZ|TEL|FAX|UST|KTO)\\b)[A-Z]{1,4}";
    private static final Pattern REFERENCE = Pattern.compile(
            "\\b(Aktenzeichen|Az\\.|Geschäftszeichen|Kundennummer|Kunden-Nr\\.?|BG-Nummer|Nummer der Bedarfsgemeinschaft|"
                    + "Steuernummer|Steuer-ID|Identifikationsnummer|Vorgangsnummer|Rechnungsnummer|Beitragsnummer|"
                    + "Versicherungsnummer|Mitgliedsnummer|Vertragsnummer|Kassenzeichen)\\s*:?\\s*"
                    // the number: groups with a digit each, one space between ("4711 0815"), not the words after it
                    // (capitals only: "S 12 AS 345/26", not "12345 bitte")
                    + "(?-i:((?:" + CAPS + " )*[A-Z]*[0-9][A-Z0-9/\\-.]*(?: (?:" + CAPS + " )*(?!(?:DE|EUR)[0-9])[A-Z]*[0-9][A-Z0-9/\\-.]*)*))",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IBAN = Pattern.compile("\\bDE[0-9]{2}(?:\\s?[0-9]{4}){4}\\s?[0-9]{2}\\b");

    /**
     * The letter's {@code text} explained. Each sender, kind and office word once, in the order of this
     * list; dates in the order of the letter.
     */
    Report analyze(String text) {
        return analyze(text, java.time.LocalDate.now());
    }

    /** As {@link #analyze(String)}; {@code today} settles the year of a day like "15.03." in a letter that names no date of its own. */
    Report analyze(String text, java.time.LocalDate today) {
        Report r = new Report();
        if (text == null) return r;
        String raw = text.replace(' ', ' '), t = LetterTimes.unwrap(raw);
        for (Entry e : senders) {
            Matcher m = e.pattern.matcher(t);
            if (!m.find()) continue;
            r.senders.add(e);
            r.senderNames.add(m.group().trim());
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Entry e : terms) {
            Matcher m = e.pattern.matcher(t);
            // the first explanation of a word stays (two patterns may find the same word)
            if (m.find() && seen.add(m.group().toLowerCase(Locale.GERMAN))) r.terms.put(m.group(), e);
        }
        LetterTimes.Text full = LetterTimes.complete(t, today);
        List<String> doubt = new ArrayList<>();
        r.kinds.addAll(LetterKinds.find(this, full.s, doubt));
        for (String s : doubt) {
            int at = full.s.indexOf(s);
            r.doubt.add(LetterTimes.shown(full, new int[]{at, at + s.length()}));
        }
        List<Integer> read = dates(full, r);
        // a day with its hour to come to: an appointment, also when the letter does not use the word
        boolean come = false;
        for (Date d : r.dates) if (d.kind == Date.APPOINTMENT && !d.time.isEmpty()) come = true;
        for (Entry e : r.kinds) if (e.id.matches("appointment|invitation|interview|summons|hearing")) come = false;
        if (come) for (Entry e : kinds) if (e.id.equals("appointment")) {
            int at = 0;
            while (at < r.kinds.size() && kinds.indexOf(r.kinds.get(at)) < kinds.indexOf(e)) at++;
            r.kinds.add(at, e);
        }
        for (LetterTimes.Period p : LetterTimes.periods(full)) {
            r.times.add(p);
            r.periods.add(p.text);
            read.add(p.start);
        }
        r.maybe.addAll(LetterTimes.maybe(full, read, r.hasDeadline()));
        Matcher a = AMOUNT.matcher(raw);
        while (a.find()) {
            String n = a.group(1) != null ? a.group(1) : a.group(2);
            String s = n.trim() + " €";
            if (!r.amounts.contains(s)) r.amounts.add(s);
        }
        Matcher ref = REFERENCE.matcher(raw);
        while (ref.find()) {
            String num = ref.group(2).replaceAll("[.\\-/]+$", "");
            // too long: the number ran into what follows; the number is its first group with digits, with the
            // capitals of a court's file number around it ("S 12 AS 345/26", "2 C 345/26")
            if (num.length() > 34) num = firstNumber(num);
            if (num.length() < 3 || num.length() > 34) continue;
            String s = ref.group(1) + ": " + num;
            if (!r.references.contains(s)) r.references.add(s);
        }
        Matcher iban = IBAN.matcher(raw);
        while (iban.find()) {
            String s = iban.group().replace(" ", "");
            if (!r.ibans.contains(s)) r.ibans.add(s);
        }
        return r;
    }

    /** Adds the dates; returns where in the text each stands. */
    private static List<Integer> dates(LetterTimes.Text full, Report r) {
        List<Integer> read = new ArrayList<>();
        String t = full.s;
        Matcher d = DATE.matcher(t);
        int anchoredEnd = -1, lastEnd = -1, lastKind = Date.OTHER;
        while (d.find()) {
            String date;
            if (d.group(1) != null) {
                int day = Integer.parseInt(d.group(1)), month = Integer.parseInt(d.group(2));
                String y = d.group(3).trim();
                // "12.05.85" is 1985, "12.05.27" 2027
                if (y.length() == 2) y = (Integer.parseInt(y) >= 60 ? "19" : "20") + y;
                if (month < 1 || month > 12 || day < 1 || day > java.time.YearMonth.of(Integer.parseInt(y), month).lengthOfMonth())
                    continue;
                date = String.format(Locale.ROOT, "%02d.%02d.%s", day, month, y);
            } else {
                date = d.group(4) + ". " + d.group(5) + " " + d.group(6);
                if (ymd(date) == null) continue;
            }
            // the words just before the date say what it is; the letter's own date (at the top, alone) is other
            int from = Math.max(0, d.start() - 70);
            String before = t.substring(from, d.start());
            // only within the date's own sentence (or line): "bis" of the sentence before is not this date's
            // (a dot after a short word is an abbreviation: "bis Mo. 10.03.2027")
            int cut = sentenceStart(before);
            String near = before.substring(cut);
            // a salutation starts the text anew ("Berlin, 15.12.2026 Sehr geehrter Herr …" on one line)
            Matcher sal = SALUTATION.matcher(near);
            int salEnd = 0;
            while (sal.find()) salEnd = sal.end();
            near = near.substring(salEnd);
            // the word nearest the date decides: "Montag bis Freitag; Ihr Termin: 10.03.2027" is an appointment
            // (after an earlier date, only the words of this date's own clause: "… bis 15.03.2027 zu zahlen, sonst kommt … am 20.03.2027")
            String own = near;
            Matcher prev = DATE.matcher(own);
            int prevEnd = -1;
            while (prev.find()) prevEnd = prev.end();
            if (prevEnd >= 0) {
                Matcher nc = NEAR_CUT.matcher(own);
                own = nc.find(prevEnd) ? own.substring(nc.end()) : own.substring(prevEnd);
            }
            // (and only this clause: "Falls Sie bis heute nicht gezahlt haben, kommt … am …"; not the colon of "Frist: …")
            Matcher oc = OWN_CUT.matcher(own);
            int ownStart = 0;
            while (oc.find()) ownStart = oc.end();
            String ownClause = own.substring(ownStart);
            int dl = last(BEFORE_DEADLINE, ownClause), ap = last(BEFORE_APPOINTMENT, ownClause);
            // a comma or "und" inside one clause ("Ihr Termin beim Jobcenter, Zimmer 214, am …", "Bitte zahlen Sie A und B am …",
            // "Ihre Frist zur Stellungnahme, gemäß § 24 SGB X, läuft am …"): when one side of the cut has no verb of its own, the whole
            // part counts; not across two clauses ("Die Frist ist abgelaufen, wir haben am …"), a participle phrase ("Ihr Antrag, eingegangen
            // am …"), a subordinate clause ("Falls Sie …, kommt …"), a letter's place ("Berlin, 15.12.2026") or a date from which something holds
            String ownAll = ownClause;
            if (ownStart > 0 && ANY_LETTER.matcher(ownClause).find() && !ownClause.matches("\\s*den\\s*") && !FROM_ON.matcher(near).find()
                    && !(refPre(near) && !near.matches("(?is).*\\bzum\\s*$"))) {
                // (the whole sentence before the date: its start may lie beyond the 70 characters of "before")
                String sentence = sentenceBefore(t, d.start());
                Matcher prevW = DATE.matcher(sentence);
                int prevWEnd = -1;
                while (prevW.find()) prevWEnd = prevW.end();
                if (prevWEnd >= 0) {
                    Matcher nc = NEAR_CUT.matcher(sentence);
                    sentence = nc.find(prevWEnd) ? sentence.substring(nc.end()) : sentence.substring(prevWEnd);
                }
                Matcher salW = SALUTATION.matcher(sentence);
                int salWEnd = 0;
                while (salW.find()) salWEnd = salW.end();
                sentence = sentence.substring(salWEnd);
                Matcher ocW = OWN_CUT.matcher(sentence);
                int cutW = -1, cutWEnd = 0;
                while (ocW.find()) { cutW = ocW.start(); cutWEnd = ocW.end(); }
                // (not after an earlier date: "… ist am 03.03. fällig und am 01.04. die nächste Erhöhung" is that date's predicate)
                if (cutW >= 0 && prevWEnd < 0 && !SUBORDINATE.matcher(sentence).find()) {
                    String lastPart = sentence.substring(cutWEnd), earlier = sentence.substring(0, cutW);
                    boolean lastVerb = hasVerb(lastPart), earlierVerb = hasVerb(NP_START.matcher(earlier).matches() ? ASIDE_BEFORE.matcher(REL_INSERT.matcher(earlier).replaceAll("")).replaceAll("") : REL_INSERT.matcher(earlier).replaceAll(""));
                    if (!lastVerb || !earlierVerb && verbFirst(lastPart)) {
                        ownAll = sentence;
                        if (dl < 0 && ap < 0) {
                            dl = last(BEFORE_DEADLINE, sentence);
                            ap = last(BEFORE_APPOINTMENT, sentence);
                        }
                    }
                }
            }
            // the end of a period ("vom 01.01. bis 30.06.2027"; "Termin: 10.03. - 12.03.2027" stays an appointment)
            // ("Frist: 1. März bis 15. März 2027" is a deadline: a deadline word before the period's start)
            Matcher rangeM = RANGE.matcher(near);
            // ("Ihren Zählerstand zum 31.12.2026 bis 15.01.2027": "zum" names a day, not a period's start)
            boolean range = rangeM.find() && notBefore(rangeM.group(), ymd(date))
                    && !near.substring(0, rangeM.start()).matches("(?is).*\\bzum\\s*$");
            // a period whose first day has its own time ("vom 10.03., 9:00 Uhr, bis 14.03., 16:00 Uhr"): the end's time is when it ends
            boolean endTime = range && rangeM.group().matches("(?is).*\\bUhr\\b.*");
            int kind = range ? (RANGE_APPOINTMENT.matcher(near).find() ? Date.APPOINTMENT
                    : RANGE_DEADLINE.matcher(near).find() ? Date.DEADLINE : Date.OTHER)
                    : dl > ap ? Date.DEADLINE : ap >= 0 ? Date.APPOINTMENT : Date.OTHER;
            // the time of an appointment: just after the date in its sentence ("am 12.03.2027 um 9:30 Uhr")
            // (in its sentence, before the next date; a span's start: "von 9:00 bis 11:00 Uhr" is 9:00)
            String after = t.substring(d.end(), Math.min(t.length(), d.end() + 80));
            int end = sentenceEnd(after);
            Matcher next = DATE.matcher(after);
            if (next.find()) end = Math.min(end, next.start());
            after = after.substring(0, end);
            Matcher tm = TIME.matcher(after);
            String time = "";
            // the date's own clause decides, in this order: a deadline, a fact, office hours, an appointment
            // (an aside is skipped: "am 15.03.2027, wie bereits mitgeteilt, zu zahlen")
            String main = ASIDE.matcher(after).replaceAll(" ");
            Matcher cc = CLAUSE_CUT.matcher(main);
            String clause = cc.find() ? main.substring(0, cc.start()) : main;
            // dates joined by "und" or a comma share what follows the last one: "Die Raten sind am 15.03. und am 15.04.2027 fällig"
            String shared = chainTail(t, d.end());
            if (shared != null) clause = clause + " " + shared;
            // the predicate of the date's clause may stand after an inserted phrase ("am 15.03.2027, einem Montag, einzureichen")
            Matcher nw = NEW_CLAUSE.matcher(main);
            String wide = nw.find() ? main.substring(0, nw.start()) : main;
            if (shared != null) wide = wide + " " + shared;
            // (past tense before the date: "Da Ihr Ausweis abgelaufen war, kommen Sie bitte am …" is the other clause's)
            boolean past = PAST.matcher(ownClause).find();
            Matcher refPre = REFERENCE_DATE.matcher(near);
            // a paper's date, a date from which something holds, an appointment named right before it, or a date joined to
            // such a date ("Bescheide vom 01.12., 05.12. und 10.12.2026") never turns into a deadline by what follows
            Matcher head = APPOINTMENT_HEAD.matcher(ownClause);
            boolean anchored = (refPre.find() && !refPre.group(1).equalsIgnoreCase("zum")) || FROM_ON.matcher(near).find()
                    || kind == Date.APPOINTMENT && head.find()
                    || anchoredEnd >= 0 && anchoredEnd <= d.start() && d.start() - anchoredEnd <= 30
                    && CHAIN_GAP.matcher(t.substring(anchoredEnd, d.start())).matches();
            // a time right after the date ("am … um 9 Uhr") is when to come, unless "bis/spätestens" or a due word says otherwise
            boolean comeAt = comeAt(after);
            String both = ownClause + " " + wide;
            boolean due = DEADLINE_AFTER.matcher(wide).find() && !ZUM_HINT.matcher(wide).find();
            boolean mustZu = !comeAt && SEIN_ZU.matcher(both).find() && (ZU_INFINITIVE.matcher(wide).find() || SEIN_ZU.matcher(ownClause).find() && ZU_GENERIC.matcher(wide).find()) && !ZUM_HINT.matcher(wide).find();
            // "muss … erfolgt sein", "muss … vorgelegt worden sein": done by then, a deadline whatever else the clause says
            boolean mustBefore = MUST.matcher(ownClause).find();
            boolean doneBy = MUST.matcher(both).find() && MUST_DONE.matcher(wide).find() || mustBefore && MUST_DONE_PREFIXED.matcher(wide).find();
            boolean obliged = due || mustZu || doneBy
                    || !comeAt && SEPARABLE_VERB.matcher(ownAll).find() && SEPARABLE_PARTICLE.matcher(wide).find()
                    || !comeAt && (MUST.matcher(both).find() && MUST_END.matcher(wide).find() || mustBefore && MUST_END_PREFIXED.matcher(wide).find())
                    && !ZUM_HINT.matcher(both).find();
            // (only a negation of the date's own clause: not "…, andernfalls können wir … nicht", "…, keinesfalls später")
            if (NEGATED.matcher(clause).find() && !due || NEGATED_DUTY.matcher(wide.split(",", 2)[0]).find()) obliged = false;
            // "Bitte legen Sie die Unterlagen in der Zeit vom 01.03. bis 15.03. vor": the period is the time to do it in
            if (kind == Date.OTHER && range && SEPARABLE_VERB.matcher(near).find() && WITHIN_DAYS.matcher(near).find()) kind = Date.DEADLINE;
            // ("Das Verfahren ruht bis …", "Die Leistungen werden bis … gezahlt": nothing the reader has to do)
            if (kind == Date.DEADLINE && !range && !obliged && STATE_UNTIL.matcher(ownClause + " " + clause).find()
                    && !ASKED.matcher(ownAll + " " + clause).find()) kind = Date.OTHER;
            if (kind == Date.OTHER && !range && !past && VOR_DEM.matcher(ownClause).find() && ASKED.matcher(ownAll + " " + clause).find())
                kind = Date.DEADLINE;
            if (!range && !past && !anchored && obliged)
                kind = Date.DEADLINE;
            // "DATE bis 12 Uhr" is a deadline with its hour when something is asked of the reader (not "Die Straße ist bis 16 Uhr gesperrt")
            else if (kind == Date.OTHER && !range && !past && !anchored && byHour(after) && ASKED.matcher(ownClause + clause).find()
                    && !HOURS.matcher(near).find() && !HOURS.matcher(after).find())
                kind = Date.DEADLINE;
            // a deadline told in the past ("war am … fällig", "hätten bis … vorliegen müssen") is no longer one
            // ("Die Frist wurde bis zum 31.03.2027 verlängert" still is: a passive sets it)
            // ("Die Miete wurde bis zum … nicht gezahlt", "Die Leistungen wurden bis zum … gezahlt" are no deadlines either;
            // a passive that sets or grants one is: "wurde … erteilt / gegeben", "Sie wurden … aufgefordert")
            if (kind == Date.DEADLINE && !range && (PAST_STATE.matcher(ownClause).find() || PAST_STATE.matcher(clause).find()
                    || (past || PAST.matcher(clause).find()) && !DEADLINE_SET.matcher(ownClause + " " + clause).find())) kind = Date.OTHER;
            if (anchored && kind != Date.APPOINTMENT) anchoredEnd = d.end();
            boolean fact = kind == Date.OTHER && (FACT.matcher(ownClause).find() || FACT.matcher(clause).find() || PERFECT.matcher(wide).find());
            // an appointment named after its date: "Am 10.03.2027 findet Ihr Termin statt."
            if (kind == Date.OTHER && !fact && !past && APPOINTMENT_AFTER.matcher(ownClause + " " + clause).find() && !CANCELLED.matcher(ownClause + " " + clause).find()
                    && !HOURS.matcher(hoursPart(after)).find() && !HOURS.matcher(ownClause).find() && !REFERENCE_DATE.matcher(near).find()
                    && !FROM_ON.matcher(near).find() && !RECURRING.matcher(ownClause + " " + clause).find())
                kind = Date.APPOINTMENT;
            // a date that names a paper or a fact ("Schreiben vom …", "geb. …") gets no time (unless it starts a period)
            Matcher refm = REFERENCE_DATE.matcher(near);
            // ("Termin zum 10.03.2027" stays an appointment: "zum" names a fact only for a plain date)
            // ("zum 10.03.2027 um 9:00 Uhr" is a time to come: with a time right after it, "zum" names no fact)
            boolean refFound = refm.find();
            boolean zum = refFound && refm.group(1).equalsIgnoreCase("zum");
            boolean reference = kind != Date.DEADLINE && refFound && !rangeStart(t, d.end())
                    && !APPOINTMENT_DATUM.matcher(refm.group(1)).find()
                    && (kind == Date.OTHER || !zum)
                    && !(zum && timeRightAfter(after) && (ZUM_HINT.matcher(near).find() || ZUM_HINT.matcher(clause).find())
                            && !(VALIDITY.matcher(near).find() && !ZUM_HINT.matcher(near).find()) && !VALIDITY_AFTER.matcher(clause).find());
            // "Einladung vom 01.12.2026": the date of the invitation letter, not the appointment
            if (fact) reference = true;
            if (reference) kind = Date.OTHER;
            boolean found = !reference && !endTime && tm.find() && TIME_GAP.matcher(after.substring(0, tm.start())).matches();
            if (found) {
                int h = Integer.parseInt(tm.group(1) != null ? tm.group(1) : tm.group(3)), min = tm.group(1) != null ? Integer.parseInt(tm.group(2)) : 0;
                // only a real time of day ("25 Uhr" is none; midnight is when a contract starts, not a meeting),
                // and a time "bis" (a deadline's hour) makes no appointment of a plain date
                boolean byHour = after.substring(0, tm.start()).matches("(?is).*\\b(?:bis|spätestens)(?:\\s+um)?\\s*$");
                if (h < 24 && min < 60 && !(h == 0 && min == 0) && !(byHour && kind != Date.DEADLINE)) {
                    time = h + ":" + (min < 10 ? "0" : "") + min;
                    if (kind == Date.OTHER) kind = Date.APPOINTMENT;
                }
            }
            // a date with a time later in its sentence is an appointment even when the time is not shown
            // ("am 12.03.2027 im Jobcenter um 9:30 Uhr vorzusprechen"; "vom 01.04. bis 30.06.2027, jeweils von 8 Uhr")
            if (kind == Date.OTHER && time.isEmpty() && !reference && !fact
                    && (laterTime(t, d.end(), near) || THEN_COME.matcher(t.substring(d.end(), Math.min(t.length(), d.end() + 260))).find())) kind = Date.APPOINTMENT;
            // a date joined to an appointment's date is one too: "Die Kurse finden am 10.03.2027 und 17.03.2027 statt"
            if (kind == Date.OTHER && !reference && !fact && (lastKind == Date.APPOINTMENT || lastKind == Date.DEADLINE) && lastEnd >= 0 && lastEnd <= d.start()
                    && d.start() - lastEnd <= 30 && CHAIN_GAP.matcher(t.substring(lastEnd, d.start())).matches()
                    && (lastKind == Date.APPOINTMENT || shared != null || !LETTER.matcher(after).find()))
                kind = lastKind;
            // an elliptical date after one of the same sentence ("… ist am 15.03. zu zahlen und am 15.04.2027 der nächste")
            // takes its kind: it has no verb of its own
            if (kind == Date.OTHER && !reference && !fact && (lastKind == Date.DEADLINE || lastKind == Date.APPOINTMENT) && lastEnd >= 0
                    && lastEnd <= d.start() && d.start() - lastEnd <= 200 && sentenceStart(t.substring(lastEnd, d.start())) == 0
                    && ELLIPSIS_GAP.matcher(t.substring(lastEnd, d.start())).find() && ELLIPSIS_TAIL.matcher(after).matches())
                kind = lastKind;
            // the old day of an appointment ("nicht am 13.01., sondern am 26.01.", "Statt am 13.01. kommen Sie …") and a day before
            // the letter was written ("Sie wurden am … um 14:32 Uhr gemessen") are no appointment to go to
            if (kind == Date.APPOINTMENT && (OLD_DAY.matcher(near).find() || gone(date, full.written))) {
                kind = Date.OTHER;
                time = "";
            }
            // "bis zum 15.01. und 15.02. jeweils 50 Euro": both days are deadlines
            if (kind == Date.OTHER && !reference && !fact && lastKind == Date.DEADLINE && lastEnd >= 0 && lastEnd <= d.start() && d.start() - lastEnd <= 30
                    && CHAIN_GAP.matcher(t.substring(lastEnd, d.start())).matches() && (EACH.matcher(after).find() || AND_BY.matcher(t.substring(lastEnd, d.start())).matches())) kind = Date.DEADLINE;
            // an appointment called off ("Ihr Termin am … entfällt") is only a date now, and so is one the reader missed
            // ("wird vom 11.02. auf den 18.02.2027 verschoben": the second day is the new one)
            boolean moved = MOVED.matcher(wholeSentence(t, d.start(), d.end())).find();
            if (kind == Date.OTHER && moved && !reference && TO_NEW_DAY.matcher(near).find()) kind = Date.APPOINTMENT;
            else if (kind == Date.APPOINTMENT && (CALLED_OFF.matcher(ownClause + " " + clause).find() || moved && !TO_NEW_DAY.matcher(near).find()
                    || WE_CALL_OFF.matcher(wholeSentence(t, d.start(), d.end())).find() || MISSED.matcher(wholeSentence(t, d.start(), d.end())).find())) {
                kind = Date.OTHER;
                time = "";
            }
            lastEnd = d.end();
            lastKind = kind;
            String context = full.shown(from, d.end() + after.length()).replaceAll("\\s+", " ").trim();
            read.add(d.start());
            boolean seen = false;
            for (Date x : r.dates) if (x.date.equals(date) && x.kind == kind) seen = true;
            if (!seen) r.dates.add(new Date(date, time, context, kind, full.yearAdded(d.start()), full.misread(d.start())));
        }
        return read;
    }

    private static final Pattern OLD_DAY = LetterTimes.words("\\b(?:nicht|statt|anstatt)\\s+(?:am|vom)\\s+(?:" + WEEKDAY + "(?:(?:den|dem)\\s+)?)?$");
    private static final Pattern AND_BY = LetterTimes.words("^\\s*(?:,|und|sowie)\\s*(?:bis\\s+zum\\s+)?$");
    private static final Pattern EACH = LetterTimes.words("^\\s*(?:jeweils|je)\\b");

    private static boolean gone(String date, java.time.LocalDate written) {
        int[] y = ymd(date);
        return written != null && y != null && java.time.LocalDate.of(y[0], y[1], y[2]).isBefore(written);
    }

    /** A word other than a function word: the part has words of its own ("Zimmer 214, am" has, ", am" after "Berlin" has not). */
    private static final Pattern LETTER = Pattern.compile("\\p{L}{2,}(?<!\\bam|\\bzum|\\bbis|\\bvom)(?!\\p{L})");
    /** Words that are no verb: articles, pronouns, prepositions, conjunctions and particles. */
    private static final java.util.Set<String> FUNCTION_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "am", "im", "um", "an", "auf", "aus", "bei", "beim", "mit", "nach", "von", "vom", "zum", "zur", "zu", "für", "gegen", "ohne",
            "durch", "über", "unter", "vor", "in", "ins", "seit", "ab", "bis", "der", "die", "das", "den", "dem", "des", "ein", "eine",
            "einen", "einem", "einer", "eines", "und", "oder", "sowie", "bzw", "zwar", "also", "ihr", "ihre", "ihren", "ihrem", "ihrer",
            "ihres", "unser", "unsere", "unseren", "unserem", "unserer", "gemäß", "laut", "wie", "hiermit", "bitte", "sehr", "zuzüglich",
            "inklusive", "abzüglich", "zzgl", "inkl", "nr", "abs", "nicht", "noch", "auch", "nur", "spätestens", "jeweils", "ca", "etwa",
            "dass", "diese", "dieser", "diesem", "diesen", "dieses", "alle", "allen", "aller", "sowohl", "als", "insbesondere", "folgende",
            "folgenden", "persönlichen", "persönlich", "neuen", "neue", "neuer", "neues", "schriftlich", "telefonisch", "weitere", "weiteren"));
    /** Whether {@code s} has a verb: a lowercase word other than a function word (German nouns are capitalised), or a subject pronoun. */
    private static boolean hasVerb(String s) {
        if (SUBJECT.matcher(s).find()) return true;
        Matcher w = WORD.matcher(s);
        while (w.find()) {
            String x = w.group();
            if (Character.isLowerCase(x.charAt(0)) && !FUNCTION_WORDS.contains(x) && !ADJ_SUFFIX.matcher(x).matches()
                    && !(s.substring(w.end()).matches("(?s)\\s+\\p{Lu}.*") && !AUX.matcher(x).matches())) return true;
        }
        return false;
    }
    private static final Pattern ADJ_SUFFIX = Pattern.compile("\\p{L}*(?:ig|lich|isch|bar|sam|haft|los|weise|ens|ell|iv|al)");
    private static final Pattern AUX = Pattern.compile("ist|sind|war|waren|wird|werden|wurde|wurden|hat|haben|hatte|hatten|muss|müssen|kann|können|soll|sollen|bleibt|bleiben");
    private static final Pattern REL_INSERT = Pattern.compile(",\\s*(?:der|die|das|den|dem|denen|deren|dessen|welche\\p{L}*)\\b[^,]*$");
    private static final Pattern ASIDE_BEFORE = Pattern.compile(",\\s*(?:wie|soweit|sofern)\\b[^,]*$");
    private static final Pattern NP_START = Pattern.compile("^\\s*(?:Der|Die|Das|Ihr|Ihre|Unser|Unsere)\\b.*", Pattern.DOTALL);
    private static final Pattern PARTICIPLE_END = Pattern.compile("(?:" + PARTICIPLE + "|" + PARTICIPLE_PREFIXED + "|erhalten)\\s+(?:am|zum)\\s*$");
    private static final Pattern WORD = Pattern.compile("\\p{L}{2,}");
    private static final Pattern ANY_LETTER = Pattern.compile("\\p{L}");
    /** A part that opens with its verb ("…, läuft am …", "…, kommen Sie bitte am …"): the words before it are its own. */
    private static boolean verbFirst(String s) {
        Matcher w = WORD.matcher(s);
        if (!w.find()) return false;
        String x = w.group();
        return Character.isLowerCase(x.charAt(0)) && !FUNCTION_WORDS.contains(x) && !PARTICIPLE_PHRASE.matcher(s).find() && !(PARTICIPLE_END.matcher(s).find() && !SUBJECT.matcher(s).find() && !s.matches("(?s).*\\b(?:ist|sind|wird|werden|hat|haben|bleibt)\\b.*"));
    }
    private static final Pattern SUBJECT = LetterTimes.words("\\b(?:Sie|wir|Wir|ich|Ich|er|es|man)\\b", 0);
    /** A participle phrase put in ("Ihr Antrag, eingegangen am …, …"): a past participle without a finite verb. */
    private static final Pattern PARTICIPLE_PHRASE = Pattern.compile("^\\s*(?:\\p{Ll}+\\s+)?(?:\\p{Ll}*ge\\p{Ll}+(?:t|en)|\\p{Ll}+iert)\\b");

    private static boolean refPre(String near) {
        return REFERENCE_DATE.matcher(near).find();
    }

    /** The text of the sentence before {@code at}, up to 300 characters back. */
    private static String sentenceBefore(String t, int at) {
        String s = t.substring(Math.max(0, at - 300), at);
        return s.substring(sentenceStart(s));
    }

    /** The sentence a date stands in. */
    private static String wholeSentence(String t, int from, int to) {
        String after = t.substring(to, Math.min(t.length(), to + 300));
        return sentenceBefore(t, from) + t.substring(from, to) + after.substring(0, sentenceEnd(after));
    }

    /** Where the last sentence of {@code s} starts: after a line break, "! ", "? " or ". " after a word of 3+ letters. */
    private static int sentenceStart(String s) {
        Matcher m = SENTENCE_END.matcher(s);
        int at = 0;
        while (m.find()) at = m.end();
        return at;
    }

    /** Where the first sentence of {@code s} ends (the same marks), or its length. */
    private static int sentenceEnd(String s) {
        Matcher m = SENTENCE_END_FIRST.matcher(s);
        return m.find() ? m.start() : s.length();
    }

    /**
     * The number at the start of {@code num}, which ran into other numbers: groups up to 20 characters, ended
     * after a long group (6 characters or more) unless a court's or a pension number's letters follow
     * ("S 12 AS 345/26", "12 150785 M 123").
     */
    static String firstNumber(String num) {
        StringBuilder b = new StringBuilder();
        String[] tokens = num.split(" ");
        for (int i = 0; i < tokens.length; i++) {
            String tk = tokens[i];
            if (b.length() + 1 + tk.length() > 20 && b.length() > 0) break;
            if (b.length() > 0 && tk.matches("[0-9]{1,2}\\.[0-9]{1,2}\\.[0-9]{2,4}")) break;          // a date is no part of it
            if (b.length() > 0) b.append(' ');
            b.append(tk);
            boolean longGroup = tk.length() >= 6 && tk.matches(".*[0-9].*");
            if (longGroup && (i + 1 >= tokens.length || !tokens[i + 1].matches("[A-Z]{1,4}"))) break;
        }
        return b.toString();
    }

    /**
     * Whether a time of day follows the date ending at {@code from} in its sentence: before another date (but
     * over the end of the date's own period, "bis 30.06.2027"), and not office or phone hours.
     */
    private static boolean laterTime(String t, int from, String near) {
        String after = t.substring(from, Math.min(t.length(), from + 120));
        after = after.substring(0, sentenceEnd(after));
        Matcher next = DATE.matcher(after);
        int end = after.length();
        if (next.find()) {
            end = next.start();
            if (ONLY_TO.matcher(after.substring(0, next.start())).matches()) {
                end = next.find() ? next.start() : after.length();
            }
        }
        String part = after.substring(0, end);
        Matcher sal = SALUTATION_START.matcher(part);
        if (sal.find()) part = part.substring(0, sal.start());
        Matcher tm = TIME.matcher(part);
        // (only words of the time's own clause govern it: "…um 9 Uhr statt; Sie erreichen uns unter …" stays an appointment)
        if (!tm.find()) return false;
        Matcher clauseEnd = HOURS_CUT.matcher(part);
        int clause = clauseEnd.find(tm.end()) ? clauseEnd.start() : part.length();
        if (HOURS.matcher(part.substring(0, clause)).find() || HOURS.matcher(near).find()) return false;
        // a real hour, not a deadline's ("bis 24 Uhr"), and a word that makes it an appointment
        int h = Integer.parseInt(tm.group(1) != null ? tm.group(1) : tm.group(3));
        if (h >= 24 || h == 0 || part.substring(0, tm.start()).matches("(?is).*\\bbis\\s*$")) return false;
        // weekly hours ("montags bis freitags von 8 bis 16 Uhr") are opening hours, unless a course's
        // (an event named before the date keeps them: "Ihr Praktikum beginnt am 01.04.2027 und findet montags … statt")
        // (from a date on, always hours unless a course's; otherwise unless the reader's event starts that day:
        // "Ihr Praktikum beginnt am 01.04.2027 und findet montags … statt")
        boolean weekly = RECURRING.matcher(part).find() || RECURRING.matcher(near).find();
        boolean course = COURSE.matcher(near).find() || COURSE.matcher(part).find();
        if (weekly && !course && (FROM_ON.matcher(near).find() || !STARTS.matcher(near).find())) return false;
        return APPOINTMENT_HINT.matcher(near).find() || APPOINTMENT_HINT.matcher(part).find();
    }

    /**
     * What follows the last of the dates joined to the date ending at {@code from} by "und", "sowie", "oder" or a comma
     * ("am 15.03.2027 und am 15.04.2027 fällig"), up to the sentence's end; null when no date is joined to it.
     */
    private static String chainTail(String t, int from) {
        String rest = t.substring(from, Math.min(t.length(), from + 200));
        rest = rest.substring(0, sentenceEnd(rest));
        Matcher m = DATE.matcher(rest);
        int at = 0;
        boolean joined = false;
        while (m.find() && CHAIN_GAP.matcher(rest.substring(at, m.start())).matches()) {
            at = m.end();
            joined = true;
        }
        if (!joined) return null;
        String tail = rest.substring(at);
        Matcher cc = CLAUSE_CUT.matcher(tail);
        return cc.find() ? tail.substring(0, cc.start()) : tail;
    }

    /** The start of a clause put under another ("Falls Sie …, kommt …"): its words are not the next clause's. */
    private static final Pattern SUBORDINATE = Pattern.compile("\\b(?:falls|wenn|da|weil|nachdem|sofern|soweit|sobald|obwohl|obgleich|damit|dass|als|bevor|ehe)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** A past tense that sets a deadline rather than telling what was done: "Die Frist wurde bis … verlängert". */
    private static final Pattern DEADLINE_SET = Pattern.compile(
            "verlängert|\\bgesetzt|erteilt|\\bgegeben|aufgefordert|\\bgestellt|gestundet|festgesetzt|verschoben|festgelegt|eingeräumt|gewährt|bestimmt|\\p{L}*frist",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** The perfect tense of the date's clause: "Am … haben Sie Ihren Termin ohne Grund versäumt". */
    private static final Pattern PERFECT = Pattern.compile(
            "(?:\\b(?:haben|hat)\\b[^.;]*(?<!\\bzu)(?<!\\bwie)\\s(?-i:\\p{Ll}*(?:ge\\p{Ll}{2,}(?:t|en)|versäumt|verpasst|abgebrochen|erschienen|vergessen))|\\b(?:sind|ist)\\b[^.;]*\\s(?-i:\\p{Ll}*(?:erschienen|gekommen|gewesen|gezogen|abgebrochen)))\\s*[.!]?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** An aside between commas: ", wie bereits mitgeteilt,", ", soweit nichts anderes vereinbart wurde,". */
    private static final Pattern ASIDE = Pattern.compile(",\\s*(?:wie|anders\\s+als|soweit|sofern|sowie\\s+bereits)\\b[^,.;]{0,60},",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** "… und am DATE", "…, die zweite am DATE": a date that continues a list without a verb of its own. */
    private static final Pattern ELLIPSIS_GAP = Pattern.compile("(?:,|\\bund|\\bsowie)\\s+(?:(?:der|die|das|den)\\s+(?:nächste|zweite|dritte|vierte|fünfte|letzte|weitere|übrige|folgende)\\p{L}*\\s+|den\\s+rest\\s+)?(?:am|zum|bis\\s+zum|bis)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern ELLIPSIS_TAIL = Pattern.compile(
            "\\s*(?:(?:der|die|das|den)\\s+(?:(?:nächste|zweite|dritte|vierte|fünfte|letzte|weitere|übrige|folgende)\\p{L}*|rest))?\\s*[.!]?\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CHAIN_GAP = Pattern.compile("^\\s*(?:,|und|sowie|oder|bzw\\.)?\\s*(?:am|zum|bis\\s+zum)?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** The words of a sentence that can make its time office hours (not after ";" or "…, bei Fragen …"). */
    private static String hoursPart(String s) {
        Matcher m = HOURS_CUT.matcher(s);
        return m.find() ? s.substring(0, m.start()) : s;
    }

    /** A time right after the date said as a point to come: "am … um 9 Uhr", "zwischen 8 und 12 Uhr" (not ", 12 Uhr" or "bis 12 Uhr"). */
    private static boolean comeAt(String after) {
        Matcher tm = TIME.matcher(after);
        if (!tm.find()) return false;
        String gap = after.substring(0, tm.start());
        return TIME_GAP.matcher(gap).matches() && gap.matches("(?is).*\\b(?:um|zwischen|von|ab|gegen)\\s*$")
                && !gap.matches("(?is).*\\b(?:bis|spätestens)\\b.*");
    }

    /** Whether the time right after the date comes after "bis" ("zum 31.03.2027 bis 12 Uhr"). */
    private static boolean byHour(String after) {
        Matcher tm = TIME.matcher(after);
        if (!tm.find()) return false;
        String gap = after.substring(0, tm.start());
        return TIME_GAP.matcher(gap).matches() && gap.matches("(?is).*\\b(?:bis|spätestens)(?:\\s+um)?\\s*$");
    }

    private static boolean timeRightAfter(String after) {
        Matcher tm = TIME.matcher(after);
        return tm.find() && TIME_GAP.matcher(after.substring(0, tm.start())).matches();
    }

    /** Whether the date ending at {@code from} starts a period ("01.04.2027 bis 30.06.2027"). */
    private static boolean rangeStart(String t, int from) {
        String after = t.substring(from, Math.min(t.length(), from + 60));
        Matcher next = DATE.matcher(after);
        if (!next.find() || !RANGE_GAP.matcher(after.substring(0, next.start())).matches()) return false;
        int[] start = dayOf(t.substring(Math.max(0, from - 30), from), null);
        int[] end = dayOf(next.group(), null);
        return start == null || end == null || compare(start, end) <= 0;
    }

    private static final Pattern DAY = Pattern.compile(
            "([0-9]{1,2})\\.\\s?(?:([0-9]{1,2})\\.(?:\\s?([0-9]{4}|[0-9]{2}(?![0-9]|\\s*(?:[:.][0-9]{2})?\\s*Uhr)))?|(" + MONTHS + ")(?:\\s+([0-9]{4}))?)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** {year, month, day} of the last day written in {@code s} ("10.03.", "10.03.2027", "1. März"), the year from {@code end} if missing. */
    private static int[] dayOf(String s, int[] end) {
        Matcher m = DAY.matcher(s);
        int[] r = null;
        while (m.find()) {
            int day = Integer.parseInt(m.group(1)), month = 0, year = -1;
            if (m.group(2) != null) {
                month = Integer.parseInt(m.group(2));
                if (m.group(3) != null) year = Integer.parseInt(m.group(3));
            } else {
                int[] y = ymd(day + ". " + m.group(4) + " 2000");
                if (y != null) month = y[1];
                if (m.group(5) != null) year = Integer.parseInt(m.group(5));
            }
            if (year >= 0 && year < 100) year += year >= 60 ? 1900 : 2000;
            if (year < 0) year = end != null ? end[0] : -1;
            r = month > 0 && month <= 12 && day >= 1 && day <= 31 ? new int[]{year, month, day} : null;
        }
        return r;
    }

    private static int compare(int[] a, int[] b) {
        if (a[0] < 0 || b[0] < 0) return Integer.compare(a[1] * 32 + a[2], b[1] * 32 + b[2]);
        return Integer.compare(a[0] * 400 + a[1] * 32 + a[2], b[0] * 400 + b[1] * 32 + b[2]);
    }

    /** Whether the period whose start is written in {@code start} ends on or after it: "am 20.03. um 10 Uhr bis zum 15.03." is no period. */
    private static boolean notBefore(String start, int[] end) {
        if (end == null) return true;
        Matcher first = DAY.matcher(start);
        if (!first.find()) return true;
        int[] a = dayOf(first.group(), null);
        if (a == null) return true;
        if (a[0] >= 0) return compare(a, end) <= 0;
        // a start without its year is in the end's year, or the year before for a short period over New Year
        // ("vom 28.12. bis 08.01.2027"), but not "am 20.03. um 10 Uhr bis zum 15.03.2027"
        a[0] = end[0];
        if (compare(a, end) <= 0) return true;
        return !start.matches("(?is).*\\bUhr\\b.*") && end[1] + 12 - a[1] <= 6;
    }

    /** Between a period's two dates: "bis", maybe after the first day's time ("vom 10.03.2027, 9:00 Uhr, bis …"). */
    private static final Pattern RANGE_GAP = Pattern.compile("^\\s*,?\\s*(?:(?:(?:um|von|ab|gegen|beginn:?)\\s*)?[0-9]{1,2}(?:[:.][0-9]{2})?\\s*Uhr\\s*,?\\s*)?" + TO + "$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Where the last match of {@code p} in {@code s} starts, or -1. */
    private static int last(Pattern p, String s) {
        Matcher m = p.matcher(s);
        int at = -1;
        while (m.find()) at = m.start();
        return at;
    }

    /**
     * {begin, end} in milliseconds of a calendar event on {@code ymd}: at {@code time} ("14:30") for an hour in
     * {@code zone}, or, with no time, the whole day. Calendars store an all-day event from midnight UTC to
     * the next midnight UTC (an event starting at 9:00 local time showed on the wrong day or over two days).
     */
    static long[] eventTimes(int[] ymd, String time, java.util.TimeZone zone) {
        boolean allDay = time == null || time.isEmpty();
        java.util.Calendar cal = java.util.Calendar.getInstance(allDay ? java.util.TimeZone.getTimeZone("UTC") : zone);
        cal.clear();
        cal.set(ymd[0], ymd[1] - 1, ymd[2], 0, 0, 0);
        if (allDay) {
            long begin = cal.getTimeInMillis();
            cal.add(java.util.Calendar.DAY_OF_MONTH, 1);
            return new long[]{begin, cal.getTimeInMillis()};
        }
        String[] hm = time.split(":");
        try {
            cal.set(java.util.Calendar.HOUR_OF_DAY, Integer.parseInt(hm[0].trim()));
            cal.set(java.util.Calendar.MINUTE, hm.length > 1 ? Integer.parseInt(hm[1].trim()) : 0);
        } catch (NumberFormatException e) {
            cal.set(java.util.Calendar.HOUR_OF_DAY, 9);        // a time that cannot be read: the morning
        }
        long begin = cal.getTimeInMillis();
        return new long[]{begin, begin + 3_600_000L};
    }

    /** {year, month, day} of a date as the report writes it ("05.03.2027", "20. Januar 2027"); null if none. */
    static int[] ymd(String date) {
        if (date == null) return null;
        Matcher m = Pattern.compile("([0-9]{2})\\.([0-9]{2})\\.([0-9]{4})").matcher(date);
        if (m.matches()) return new int[]{Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1))};
        m = Pattern.compile("([0-9]{1,2})\\. (\\p{L}+) ([0-9]{4})").matcher(date);
        if (!m.matches()) return null;
        String[] months = MONTHS.split("\\|");
        int month = 0;
        for (int i = 0, n = 0; i < months.length; i++) {
            // Jänner is January, Maerz is March: the list has 14 names for 12 months
            String name = months[i];
            if (!name.equals("Jänner") && !name.equals("Maerz")) n++;
            if (name.equalsIgnoreCase(m.group(2))) month = name.equals("Jänner") ? 1 : name.equals("Maerz") ? 3 : n;
        }
        int day = Integer.parseInt(m.group(1)), year = Integer.parseInt(m.group(3));
        if (month == 0 || day < 1 || day > java.time.YearMonth.of(year, month).lengthOfMonth()) return null;
        return new int[]{year, month, day};
    }

    /**
     * Whether a text looks like German official mail (so Scan offers "Explain this letter"): some office
     * words or a known sender.
     */
    boolean looksOfficial(String text) {
        if (text == null || text.length() < 80) return false;
        String t = text.length() > 20000 ? text.substring(0, 20000) : text;
        for (Entry e : senders) if (e.pattern.matcher(t).find()) return true;
        for (Entry e : kinds) if (e.pattern.matcher(t).find()) return true;
        int n = 0;
        for (Entry e : terms) if (e.pattern.matcher(t).find() && ++n >= 2) return true;
        return false;
    }
}
