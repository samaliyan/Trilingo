package io.github.samaliyan.trilingo;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The times in a German letter that are not written as a full date: the lines a scanner broke are joined, a date
 * without its year ("bis zum 15.03.", "am 1. März") or with its month cut short ("15. Sept.") is completed for
 * {@link Letters}, a time counted in days or months ("innerhalb von sieben Tagen") is read with the day it counts
 * from, and a sentence that speaks of a deadline without one the app can read is kept to be shown as it stands.
 * Pure Java.
 */
final class LetterTimes {
    private LetterTimes() {
    }

    private static final int CI = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    /** Where a word starts and ends, "ü" and "ß" being letters: newer Java versions take {@code \\b} for ASCII only, the phone does not. */
    private static final String STARTS = "(?<![\\p{L}\\p{N}])", ENDS = "(?![\\p{L}\\p{N}])";
    private static final Pattern BORDER = Pattern.compile("\\\\b(?=$|[|).$,;:\\[*]|\\\\s|\\(\\?[=!]|\\(\\?:\\\\s)");

    /** A pattern (small and capital letters alike) whose {@code \\b} means the same on every machine. */
    static Pattern words(String s) {
        return words(s, CI);
    }

    static Pattern words(String s, int flags) {
        return Pattern.compile(BORDER.matcher(s).replaceAll(Matcher.quoteReplacement(ENDS)).replace("\\b", STARTS), flags);
    }

    static final String[] MONTH = {"Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September",
            "Oktober", "November", "Dezember"};
    /** A month's name, whole or cut short ("Sept.", "Mrz"); longest first. */
    private static final String MONTH_WORD = "(Januar|Jänner|Februar|März|Maerz|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember"
            + "|Sept|Jan|Jän|Feb|Febr|Mär|Mrz|Apr|Jun|Jul|Aug|Sep|Okt|Nov|Dez)(?!\\p{L})";
    private static final String YEAR = "(?:19|20)[0-9]{2}(?![0-9])";
    private static final String DAY_NAME = "(?:Montag|Dienstag|Mittwoch|Donnerstag|Freitag|Samstag|Sonnabend|Sonntag)";
    private static final String DAY_WORD = "(?:" + DAY_NAME + "|Mo|Di|Mi|Do|Fr|Sa|So)";

    // ------------------------------------------------------------------ lines

    /** Words a line does not end with when its sentence ends there: the next line goes on. */
    private static final Set<String> GOES_ON = new HashSet<>(Arrays.asList(("am zum zur bis im in an auf aus bei beim mit nach von vom zu für gegen ohne "
            + "durch über unter vor seit ab der die das den dem des ein eine einen einem einer eines und oder sowie bzw ihr ihre ihren ihrem ihrer ihres "
            + "unser unsere unseren unserem unserer unseres sie wir ich nicht kein keine keinen keiner keinem noch auch nur sehr spätestens innerhalb binnen "
            + "dass weil da wenn falls ob diese dieser diesem diesen dieses herrn herr frau rund ca etwa mindestens höchstens wird werden wurde wurden ist sind "
            + "haben hat kann können muss müssen soll sollen").split(" ")));
    private static final Set<String> PARTICLES = new HashSet<>(Arrays.asList("ab", "ein", "an", "vor", "zurück", "mit", "aus", "zu", "nach", "auf"));
    private static final Pattern SALUTATION_LINE = words("^(?:sehr geehrte|liebe[rs]?\\b|guten tag|hallo).{0,80}[,!]$");
    private static final Pattern BULLET = Pattern.compile("^(?:[-–•*·▪o]\\s|\\(?[0-9a-z]{1,2}\\)|[0-9]{1,2}\\.\\s+\\p{L})");
    private static final Pattern STARTS_ANEW = Pattern.compile(
            "^(?:Bitte|Gegen|Wir|Mit|Sie|Der|Die|Das|Dies\\p{L}*|Rechtsbehelf\\p{L}*|Begründung|Hinweise?|Termin|Folgende|Ihre?)\\b");
    private static final Pattern LAST_WORD = Pattern.compile("(\\p{L}+)$");
    /** A line's dot that ends no sentence: "am 15." + "März", "z. B.", "Nr.". */
    private static final Pattern OPEN_DOT = Pattern.compile("(?:\\b(?:Nr|Abs|Art|ca|bzw|Dr|inkl|zzgl|Tel|gem|vgl|ggf|z\\. ?B)|[0-9])\\.$");
    private static final Pattern MONTH_START = words("^" + MONTH_WORD);

    /**
     * The text with the lines of one sentence joined: a scanned or copied letter breaks its lines anywhere ("Ihr Antrag
     * kann nicht" / "bewilligt werden", "bis zum" / "15.03.2027"). Headings, addresses and lists keep their own lines.
     */
    static String unwrap(String text) {
        String[] ls = GLUED.matcher(text.replace("\r\n", "\n").replace('\r', '\n').replace("\u00AD", "")).replaceAll("$1 $2").split("\n", -1);
        StringBuilder b = new StringBuilder(text.length());
        String before = "";                      // the line (as joined so far) the next one may go on from
        for (int i = 0; i < ls.length; i++) {
            String l = ls[i].trim();
            if (i > 0) {
                int j = before.isEmpty() || l.isEmpty() ? NEW_LINE : join(before, ls[i - 1].trim(), l);
                if (j == NO_HYPHEN) b.setLength(b.length() - 1);
                else if (j == NEW_LINE) b.append('\n');
                else if (j == SPACE) b.append(' ');
                before = j == NEW_LINE ? l : before + l;
            } else before = l;
            b.append(l);
        }
        return b.toString();
    }

    /** Words the camera ran together: "biszum 15.01.2027". */
    private static final Pattern GLUED = words("\\b(bis|spätestens)(zum|zur|spätestens|einschließlich|am)\\b");
    /** A date as the camera may misread it: O for 0, l or I for 1, a comma for a dot ("15.O1.2027", "l5.01.2027", "15,01,2027"). */
    private static final Pattern MISREAD = Pattern.compile("(?<![\\p{L}\\p{N}.,/-])([0-9OolI|]{1,2})([.,]\\s?)([0-9OolI|]{1,2})([.,]\\s?)([12lI|][09Oo][0-9OolI|]{2}|[0-9OolI|]{2})(?![\\p{L}\\p{N}]|[.,/-][0-9])");

    /** {@code t} with the misread dates in it put right, letter for letter: every place in it stays the same. */
    private static String readAgain(String t) {
        StringBuilder b = null;
        Matcher m = MISREAD.matcher(t);
        while (m.find()) {
            String as = m.group(), y = m.group(5);
            if (as.matches("[0-9. \\n]+") || !as.matches("(?s).*[0-9].*") || y.length() == 2 && as.indexOf(',') >= 0) continue;
            String now = as.replaceAll("[Oo]", "0").replaceAll("[lI|]", "1").replace(',', '.');
            Matcher d = DAY_MONTH.matcher(now);
            if (!d.find() || d.end() != now.length() || dateOf(read(d)) == null) continue;
            if (b == null) b = new StringBuilder(t);
            b.replace(m.start(), m.end(), now);
        }
        return b == null ? t : b.toString();
    }

    private static final int NEW_LINE = 0, SPACE = 1, NO_HYPHEN = 2, HYPHEN = 3;

    private static int join(String all, String line, String next) {
        char first = next.charAt(0), last = line.isEmpty() ? '\n' : line.charAt(line.length() - 1);
        if (line.isEmpty() || BULLET.matcher(next).find() || SALUTATION_LINE.matcher(line).matches()) return NEW_LINE;
        boolean small = Character.isLowerCase(first);
        if (last == '-' && line.length() > 1 && Character.isLetter(line.charAt(line.length() - 2)))
            return small && !next.matches("(?:und|oder|bzw|sowie)\\b.*") ? NO_HYPHEN : small ? SPACE : HYPHEN;
        if (last == '.') return OPEN_DOT.matcher(line).find() && (small || MONTH_START.matcher(next).find()) ? SPACE : NEW_LINE;
        if (last == '!' || last == '?' || last == ':' || last == ';') return NEW_LINE;
        if (small || last == ',') return SPACE;
        Matcher w = LAST_WORD.matcher(line);
        String word = w.find() ? w.group(1) : "";
        if (PARTICLES.contains(word) && STARTS_ANEW.matcher(next).find()) return NEW_LINE;
        if (GOES_ON.contains(word.toLowerCase(Locale.GERMAN))) return SPACE;
        // a full line of prose without a full stop goes on ("… auf Zahlung von" / "Wohngeld"); an address line does not
        return line.length() >= 40 && prose(line) ? SPACE : NEW_LINE;
    }

    /** Whether a line is running text: three words or more that start with a small letter, and no postal code. */
    private static boolean prose(String line) {
        int small = 0;
        for (String w : line.split("\\s+")) {
            if (w.matches("[0-9]{5}")) return false;
            if (w.length() > 1 && Character.isLowerCase(w.charAt(0))) small++;
        }
        return small >= 3;
    }

    // ------------------------------------------------------------------ sentences

    private static final Pattern SENTENCE_BREAK = Pattern.compile("\\n+|[.!?][)\"“”»]?\\s+(?=[\\p{Lu}0-9„\"»(–-])");
    /** What a dot stands after without ending the sentence: "z. B.", "Nr.", "15.", "Str.". */
    private static final Pattern NO_BREAK = Pattern.compile(
            "(?:(?<![\\p{L}])(?:\\p{L}|Nr|Abs|Art|ca|bzw|bzgl|Dr|Prof|St|Str|Tel|inkl|zzgl|gem|vgl|ggf|evtl|einschl|geb|verh|usw|Hr|Fr|Mo|Di|Mi|Do|Sa|So|Ziff|Anl|lfd|max|min|abzgl|zzt)|(?<![0-9.])[0-9]{1,2}|str)$");

    /** {start, end} of each sentence of a joined text; a line of its own (a heading) is one too. */
    static List<int[]> sentences(String t) {
        List<int[]> out = new ArrayList<>();
        Matcher m = SENTENCE_BREAK.matcher(t);
        int from = 0;
        while (m.find()) {
            if (t.charAt(m.start()) == '.' && NO_BREAK.matcher(t.substring(Math.max(from, m.start() - 12), m.start())).find()) continue;
            add(out, t, from, t.charAt(m.start()) == '\n' ? m.start() : m.start() + 1);
            from = m.end();
        }
        add(out, t, from, t.length());
        return out;
    }

    private static final int LONGEST = 600;

    private static void add(List<int[]> out, String t, int from, int to) {
        // (a page scanned without its full stops is no sentence: the rules would take seconds on it)
        while (to - from > LONGEST) {
            int cut = t.lastIndexOf(' ', from + LONGEST);
            if (cut <= from) cut = from + LONGEST;
            add(out, t, from, cut);
            from = cut;
        }
        if (from < to && !t.substring(from, to).trim().isEmpty()) out.add(new int[]{from, to});
    }

    // ------------------------------------------------------------------ dates without a year

    /** A letter's text in which every date is written out, and what the letter itself wrote in its place. */
    static final class Text {
        final String s;
        /** The day the letter was written, if it says so; and the invoice's date. */
        final LocalDate written, invoice;
        /** {start, end} in {@link #s} and the letter's own words, in order. */
        private final List<int[]> at = new ArrayList<>();
        private final List<String> own = new ArrayList<>();
        private final Set<Integer> noYear = new HashSet<>();
        /** Dates put right after the camera ({@link #readAgain}), with what was read. */
        private final java.util.Map<Integer, String> misread = new java.util.HashMap<>();

        private Text(String s, LocalDate written, LocalDate invoice) {
            this.s = s;
            this.written = written;
            this.invoice = invoice;
        }

        /** The text between two places as the letter has it. */
        String shown(int from, int to) {
            StringBuilder b = new StringBuilder();
            int p = from;
            for (int i = 0; i < at.size(); i++) {
                int[] a = at.get(i);
                if (a[0] < p || a[0] >= to) continue;
                b.append(s, p, a[0]).append(own.get(i));
                p = a[1];
            }
            return b.append(s, Math.min(p, to), to).toString();
        }

        /** Whether the date that starts here has its year from the app, not from the letter. */
        boolean yearAdded(int start) {
            return noYear.contains(start);
        }

        /** What the camera read where the date that starts here stands ("15.O1.2027"); empty when it was a plain date. */
        String misread(int start) {
            String s = misread.get(start);
            return s == null ? "" : s;
        }
    }

    /** A date as it may stand in a letter; the parts tell what is missing. */
    private static final class Found {
        int from, to, day, month, year;          // year 0: not in the letter
        boolean lastDay, stop;                   // "Ende Januar"; its dot ends the sentence too
    }

    private static final Pattern DAY_MONTH = words(
            // "15.03.", "15.03.2027", "15.03" (after "bis zum")
            "(?<![0-9.,/:§-])([0-9]{1,2})\\.\\s?([0-9]{1,2})(?:\\.(\\s?" + YEAR + "|[0-9]{2}(?![0-9:]))?|(?![0-9.]))"
                    // "15. März", "15. Sept. 2027", "am 15 März"
                    + "|(?<![0-9.,/:§-])([0-9]{1,2})\\.?\\s?" + MONTH_WORD + "\\.?(?:\\s+(" + YEAR + "))?"
                    // "bis Ende Januar"
                    + "|(?<=(?:bis|zum|spätestens)\\s)Ende\\s+(?:des\\s+Monats\\s+)?" + MONTH_WORD + "\\.?(?:\\s+(" + YEAR + "))?"
                    // "2027-03-15", "15/03/2027"
                    + "|(?<![0-9/-])(20[0-9]{2})-([0-9]{2})-([0-9]{2})(?![0-9-])|(?<![0-9/])([0-9]{1,2})/([0-9]{1,2})/(20[0-9]{2})(?![0-9/])");
    /** The first day of "vom 1. bis 15. März", "am 3. und 4. März", "1.–5.03.": its month stands after the second. */
    private static final Pattern FIRST_DAY = words("(?<![0-9.,/:§-])([0-9]{1,2})\\.\\s*(?=(bis(?:\\s+zum)?|-|–|und|sowie|/|,)\\s*[0-9]{1,2}\\.\\s?(?:[0-9]{1,2}\\.|" + MONTH_WORD + "))");
    /** Words before a number that make it no date: "Nr. 1.2.", "§ 3.4", "Punkt 2.1". */
    private static final Pattern NUMBERED = words("(?:\\b(?:Nr|Nummer|Ziffer|Ziff|Punkt|Abschnitt|Kapitel|Absatz|Abs|Raum|Zimmer|Version|Anlage|Seite|Artikel|Art|Paragraf)\\.?|§)\\s*$");
    /** Words a date without its year stands after. */
    private static final Pattern DATE_WORD = words(
            "(?:\\b(?:am|zum|bis|vom|ab|seit|den|dem|der|und|oder|sowie|von|spätestens|einschließlich|einschl\\.|frist|termin\\p{L}*|datum|fällig\\p{L}*|" + DAY_WORD + "[.,]?)\\s*:?|[-–(:,;/]|^)\\s*$");
    /** After "15.03" (no second dot): a time, a sum or a size, no date. */
    private static final Pattern NO_DATE_AFTER = words("^\\s*(?:uhr|h\\b|€|eur|%|prozent|m²|qm|kg|km|cent|-\\s*[0-9]|–\\s*[0-9]|bis\\s+[0-9.:]+\\s*uhr)|^[,:][0-9]");
    /** A word a new sentence starts with ("… bis zum 15.03. Danach …"): not "Ihre", which may go on ("bis zum 15.03. Ihre Unterlagen"). */
    private static final Pattern OPENER = Pattern.compile("^\\s*(?:$|\\n|\\s+(?:Bitte|Danach|Dann|Wir|Falls|Sollte\\p{L}*|Wenn|Bei|Nach|Gegen|Andernfalls|Anderenfalls|Sonst|Ansonsten|"
            + "Vielen|Diese[rsnm]?|Dies|Die|Der|Das|Den|Dem|Es|Eine?|Für|Mit|Im|In|Am|An|Ab|Zu|Zur|Zum|Auf|Aus|Vom|Bis|Alle|Weitere|Hierfür|Hiermit|Sie|Ohne|Nur|Auch|Als|Da|"
            + "Sofern|Reichen|Zahlen|Kommen|Bringen|Legen|Geben|Teilen|Melden|Senden|Schicken|Rechtsbehelfsbelehrung|Hinweis)\\b)");
    private static final Pattern LETTER_DATE = words(
            "^(?:(?!\\p{L}*(?:geb|geburts))[\\p{L} ./()-]{2,45},?\\s+)?(?:den\\s+|,\\s*)?(?:DATE)\\s*$|^(?:brief|ausstellungs|erstellungs|rechnungs|bescheid)?datum\\s*:?\\s*(?:DATE)"
                    .replace("DATE", "[0-9]{1,2}\\.\\s?(?:[0-9]{1,2}\\.|" + MONTH_WORD.replaceFirst("\\(", "(?:") + "\\.?)\\s?[0-9]{2,4}")
                    + "|^[\\p{L} -]{2,30},\\s*(?:den\\s+)?[0-9]{1,2}\\.\\s?[0-9]{1,2}\\.\\s?[0-9]{4}(?=\\s+Sehr geehrte)");
    /** The word right before a date in such a line that makes it another date: "bis 15.03.2027", "Termin am …". */
    private static final Pattern NOT_LETTER_DATE = words("\\b(?:bis|am|zum|vom|ab|seit|frist|termin|fällig\\p{L}*|geboren|geb|spätestens|und|gültig|ihre?|\\p{L}*antrag|\\p{L}*bescheid|\\p{L}*termin\\p{L}*|widerspruch|einspruch|kündigung|bewerbung|eingang\\p{L}*|eingegangen|"
            + "\\p{L}*unfall|\\p{L}*schaden|\\p{L}*zahlung\\p{L}*|\\p{L}*buchung\\p{L}*|lieferung|gespräch|fälligkeit|beginn|ende|rate)\\b");
    private static final Pattern INVOICE_DATE = words("\\b(?:rechnungsdatum\\s*:?\\s*|rechnung\\s+(?:nr\\.\\s*\\S+\\s+)?vom\\s+)(?=[0-9])");
    private static final Pattern PAST = words("\\b(?:war|waren|wurden?|hatten?|haben|hat|gewesen|erschienen|erhalten|eingegangen)\\b");
    private static final Pattern PAST_DATE = words("\\b(?:vom|seit(?:\\s+dem)?)\\s*(?:" + DAY_WORD + "[.,]*\\s*(?:den|dem)?\\s*)?$");
    private static final Pattern WEEKDAY_BEFORE = words("\\b(" + DAY_WORD + ")\\b[.,]*\\s*(?:(?:den|dem)\\s*)?$");
    private static final Pattern LINK = words("^\\s*,?\\s*(?:(?:um|von|ab|gegen)?\\s*[0-9]{1,2}(?:[:.][0-9]{2})?\\s*Uhr\\s*,?\\s*)?(bis|-|–|und|oder|sowie|/|,)?\\s*(?:(?:am|zum|einschließlich)\\s*)?(?:"
            + DAY_WORD + "[.,]*\\s*(?:(?:den|dem)\\s*)?)?$");

    /**
     * The joined text {@code t} with every date written out in full. The year a date lacks: that of a date it is joined to
     * ("vom 10.03. bis 14.03.2027"), else the one in which the day comes next after the letter was written (a "vom …" or
     * "seit …": came last before it), and when the letter has no date of its own, the nearest such day to {@code today}.
     */
    static Text complete(String scanned, LocalDate today) {
        String t = readAgain(scanned);
        LocalDate written = letterDate(t, today), invoice = null;
        Matcher iv = INVOICE_DATE.matcher(t);
        if (iv.find()) {
            Matcher d = DAY_MONTH.matcher(t);
            if (d.find(iv.end()) && d.start() == iv.end()) invoice = dateOf(read(d));
        }
        List<Found> found = new ArrayList<>();
        Matcher m = DAY_MONTH.matcher(t);
        int from = 0;
        while (m.find(from)) {
            from = m.end();
            Found f = read(m);
            if (f != null && isDate(t, f, m)) found.add(f);
            else from = m.start() + 1;
        }
        firstDays(t, found);
        found.sort((a, b) -> Integer.compare(a.from, b.from));
        int[] years = new int[found.size()];
        for (int i = found.size() - 1; i >= 0; i--) {                // a date joined to a later one has its year from it
            Found f = found.get(i);
            years[i] = f.year;
            if (f.year != 0 || i + 1 >= found.size() || years[i + 1] == 0) continue;
            Matcher link = LINK.matcher(t.substring(Math.min(f.to, found.get(i + 1).from), found.get(i + 1).from));
            if (!link.matches() || link.group(1) == null) continue;
            Found n = found.get(i + 1);
            boolean later = f.month * 32 + f.day > n.month * 32 + n.day;
            // (over New Year only a short time: "vom 28.12. bis 08.01.2027", not "den Termin am 20.03. bis zum 15.03.2027 bestätigen")
            if (later && n.month + 12 - f.month > 6) continue;
            years[i] = years[i + 1] - (later ? 1 : 0);
        }
        StringBuilder b = new StringBuilder();
        Text[] out = {null};
        List<int[]> at = new ArrayList<>();
        List<String> own = new ArrayList<>();
        List<Integer> added = new ArrayList<>();
        java.util.Map<Integer, String> misread = new java.util.HashMap<>();
        int p = 0;
        LocalDate last = null;
        int lastTo = -1;
        for (int i = 0; i < found.size(); i++) {
            Found f = found.get(i);
            int y = years[i];
            if (y == 0) {
                boolean joined = false;
                if (last != null) {                                    // "vom 01.03.2027 bis 15.04."
                    Matcher link = LINK.matcher(t.substring(lastTo, f.from));
                    joined = link.matches() && link.group(1) != null;
                }
                if (joined) y = f.month * 32 + f.day >= last.getMonthValue() * 32 + last.getDayOfMonth() ? last.getYear() : last.getYear() + 1;
                else y = yearOf(t, f, written, today, i + 1 < found.size() ? found.get(i + 1) : null);
            }
            LocalDate d = make(f, y);
            if (d == null) continue;
            last = d;
            lastTo = f.to;
            String as = t.substring(f.from, f.to), seen = scanned.substring(f.from, f.to), full = String.format(Locale.ROOT, "%02d.%02d.%d", d.getDayOfMonth(), d.getMonthValue(), y);
            // (a date written in full stays as it is, with its month's name)
            boolean whole = f.year != 0 && !f.lastDay && as.matches("[0-9]{1,2}\\.\\s?(?:[0-9]{1,2}\\.\\s?[0-9]{2,4}|(?:Januar|Jänner|Februar|März|Maerz|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember)\\s+[0-9]{4})");
            if (whole && seen.equals(as)) continue;
            if (!as.matches("[0-9./ -]+") || f.lastDay) full = d.getDayOfMonth() + ". " + MONTH[d.getMonthValue() - 1] + " " + y;
            b.append(t, p, f.from);
            int start = b.length();
            b.append(full);
            if (f.stop) b.append('.');
            at.add(new int[]{start, b.length()});
            own.add(seen);
            if (!seen.equals(as)) misread.put(start, seen);
            if (f.year == 0) added.add(start);
            p = f.to;
        }
        b.append(t.substring(p));
        out[0] = new Text(b.toString(), written, invoice);
        out[0].at.addAll(at);
        out[0].own.addAll(own);
        out[0].noYear.addAll(added);
        out[0].misread.putAll(misread);
        return out[0];
    }

    private static Found read(Matcher m) {
        Found f = new Found();
        f.from = m.start();
        f.to = m.end();
        if (m.group(1) != null) {
            f.day = Integer.parseInt(m.group(1));
            f.month = Integer.parseInt(m.group(2));
            f.year = m.group(3) == null ? 0 : year(m.group(3).trim());
        } else if (m.group(4) != null) {
            f.day = Integer.parseInt(m.group(4));
            f.month = month(m.group(5));
            f.year = m.group(6) == null ? 0 : Integer.parseInt(m.group(6));
        } else if (m.group(7) != null) {
            f.lastDay = true;
            f.month = month(m.group(7));
            f.day = 31;
            f.year = m.group(8) == null ? 0 : Integer.parseInt(m.group(8));
        } else if (m.group(9) != null) {
            f.year = Integer.parseInt(m.group(9));
            f.month = Integer.parseInt(m.group(10));
            f.day = Integer.parseInt(m.group(11));
        } else {
            f.day = Integer.parseInt(m.group(12));
            f.month = Integer.parseInt(m.group(13));
            f.year = Integer.parseInt(m.group(14));
        }
        // (29 February is a day of some year)
        if (f.month < 1 || f.month > 12 || f.day < 1 || f.day > YearMonth.of(2028, f.month).lengthOfMonth()) return f.lastDay ? lastDay(f) : null;
        return f;
    }

    private static Found lastDay(Found f) {
        f.day = 28;                       // the real one when the year is known
        return f;
    }

    private static int year(String y) {
        int n = Integer.parseInt(y);
        return y.length() == 2 ? n + (n >= 60 ? 1900 : 2000) : n;
    }

    static int month(String name) {
        String n = name.toLowerCase(Locale.GERMAN);
        if (n.startsWith("jän")) return 1;
        if (n.startsWith("mae") || n.equals("mrz") || n.startsWith("mär")) return 3;
        for (int i = 0; i < MONTH.length; i++) if (MONTH[i].toLowerCase(Locale.GERMAN).startsWith(n)) return i + 1;
        return 0;
    }

    private static LocalDate make(Found f, int year) {
        try {
            return f.lastDay ? YearMonth.of(year, f.month).atEndOfMonth() : LocalDate.of(year, f.month, f.day);
        } catch (DateTimeException e) {
            return null;                  // 29 February of an ordinary year
        }
    }

    private static LocalDate dateOf(Found f) {
        return f == null || f.year == 0 ? null : make(f, f.year);
    }

    /** Whether what looks like a day and a month is one here (a full date always is), and whether its dot ends the sentence. */
    private static boolean isDate(String t, Found f, Matcher m) {
        if (f.year != 0) return true;
        String before = t.substring(Math.max(0, f.from - 25), f.from), after = t.substring(f.to, Math.min(t.length(), f.to + 40));
        if (NUMBERED.matcher(before).find()) return false;
        if (m.group(1) != null) {
            String as = m.group();
            boolean dot = as.endsWith("."), after1 = DATE_WORD.matcher(before).find() && !before.trim().isEmpty() && !before.endsWith("\n");
            if (!dot) {
                // "bis zum 15.03 zahlen", not "1.50 €", "von 8.00 bis 10.12 Uhr"
                if (m.group(2).length() != 2 || !before.matches("(?isu).*\\b(?:am|zum|bis|vom|ab|den|dem|spätestens|" + DAY_WORD + "[.,]?)\\s*$") || NO_DATE_AFTER.matcher(after).find()) return false;
            } else {
                if (m.group(2).length() != 2 && !after1) return false;
                f.stop = OPENER.matcher(after).find();
            }
        } else if (m.group(4) != null && !m.group().matches("(?s)[0-9]{1,2}\\..*")) {
            // "am 15 März" (without a dot), not "12 Mai-Ausflüge"
            if (!before.matches("(?isu).*\\b(?:am|zum|bis|vom|ab|den|dem|spätestens)\\s*$")) return false;
        } else if (m.group().endsWith(".")) f.stop = OPENER.matcher(after).find();
        return true;
    }

    /** Adds the first day of "vom 1. bis 15. März 2027", with the month and year of the second. */
    private static void firstDays(String t, List<Found> found) {
        Matcher m = FIRST_DAY.matcher(t);
        List<Found> more = new ArrayList<>();
        while (m.find()) {
            Found second = null;
            for (Found f : found) if (f.from > m.start() && (second == null || f.from < second.from)) second = f;
            if (second == null || second.from - m.end() > 12 || second.lastDay) continue;
            boolean inside = false;
            for (Found f : found) if (m.start() >= f.from && m.start() < f.to) inside = true;
            int day = Integer.parseInt(m.group(1));
            if (inside || day < 1 || day >= second.day) continue;
            Found f = new Found();
            f.from = m.start();
            f.to = m.start() + m.group(1).length() + 1;
            f.day = day;
            f.month = second.month;
            f.year = second.year;
            more.add(f);
        }
        found.addAll(more);
    }

    /** The year of a date that has none and is joined to no other. */
    private static int yearOf(String t, Found f, LocalDate written, LocalDate today, Found next) {
        LocalDate base = written != null ? written : today;
        String before = t.substring(Math.max(0, f.from - 90), f.from);
        List<int[]> ss = sentences(before);
        if (!ss.isEmpty()) before = before.substring(ss.get(ss.size() - 1)[0]);
        String after = t.substring(f.to, Math.min(t.length(), f.to + 90));
        ss = sentences(after);
        if (!ss.isEmpty()) after = f.stop ? "" : after.substring(0, ss.get(0)[1]);
        // a weekday named with it settles the year ("Freitag, den 12.03.")
        Matcher w = WEEKDAY_BEFORE.matcher(before);
        if (w.find()) {
            DayOfWeek day = weekday(w.group(1));
            LocalDate best = null;
            for (int y = base.getYear() - 1; y <= base.getYear() + 1; y++) {
                LocalDate d = make(f, y);
                if (d == null || d.getDayOfWeek() != day) continue;
                long days = d.toEpochDay() - base.toEpochDay();
                if (days >= -60 && days <= 366 && (best == null || days >= 0 && best.isBefore(base))) best = d;
            }
            if (best != null) return best.getYear();
        }
        boolean range = next != null && t.substring(Math.min(f.to, next.from), next.from).matches("(?is)\\s*(?:bis(?:\\s+zum)?|-|–)\\s*");
        boolean past = PAST_DATE.matcher(before).find() && !range
                || PAST.matcher(before + " " + after).find() && !before.matches("(?isu).*\\b(?:bis|spätestens)\\b.*");
        int y = base.getYear();
        LocalDate d = make(f, y);
        if (d == null) {                                       // 29 February: only when next year has one
            if (make(f, y + 1) == null || make(f, y + 1).toEpochDay() - base.toEpochDay() > 366) return y;
            d = make(f, ++y);
        }
        long days = d.toEpochDay() - base.toEpochDay();
        if (past) return days > 0 ? y - 1 : y;
        // (no date in the letter: a day of the last weeks is this year's, gone by, not next year's)
        int back = written != null ? 0 : -60;
        if (days < back) return y + 1;
        return written == null && days > 366 - 60 && make(f, y - 1) != null ? y - 1 : y;
    }

    private static DayOfWeek weekday(String name) {
        String n = name.toLowerCase(Locale.GERMAN);
        String[] days = {"mo", "di", "mi", "do", "fr", "sa", "so"};
        if (n.startsWith("sonna")) return DayOfWeek.SATURDAY;
        for (int i = 0; i < days.length; i++) if (n.startsWith(days[i])) return DayOfWeek.of(i + 1);
        return null;
    }

    /** The day the letter was written: "Köln, 08.02.2027" or "Datum: …" above the salutation; null if it does not say. */
    static LocalDate letterDate(String t, LocalDate today) {
        int n = 0;
        for (String raw : t.split("\n")) {
            String l = raw.trim();
            if (l.isEmpty()) continue;
            if (++n > 30) break;
            Matcher m = LETTER_DATE.matcher(l);
            if (m.find()) {
                Matcher d = DAY_MONTH.matcher(l);
                Found f = null;
                while (d.find()) {
                    Found x = read(d);
                    if (x != null && x.year != 0) {
                        f = x;
                        break;
                    }
                }
                LocalDate day = dateOf(f);
                if (day != null && !NOT_LETTER_DATE.matcher(l.substring(0, f.from)).find()
                        && !day.isAfter(today.plusDays(14)) && day.isAfter(today.minusYears(10))) return day;
            }
            if (l.regionMatches(true, 0, "sehr geehrte", 0, 12)) break;
        }
        return null;
    }

    // ------------------------------------------------------------------ times counted in days, weeks or months

    /** "innerhalb eines Monats nach Bekanntgabe": a time to act counted from a day. */
    static final class Period {
        /** Where it counts from: the day the letter arrived, the invoice's date, the letter's date, or not said. */
        static final int ARRIVAL = 0, INVOICE = 1, LETTER = 2, UNSAID = 3;
        final String text;
        final int from, start, end;
        /** Its last day counted from the letter's (or the invoice's) own date; null when that date is not known. */
        final LocalDate day;
        /** The date {@link #day} is counted from. */
        final LocalDate base;

        Period(String text, int from, LocalDate day, LocalDate base, int start, int end) {
            this.text = text;
            this.from = from;
            this.day = day;
            this.base = base;
            this.start = start;
            this.end = end;
        }
    }

    private static final String[] NUMBER = {"", "ein", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf", "zwölf",
            "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn", "zwanzig", "einundzwanzig"};
    private static final String COUNT = "(ein(?:e[snmr]?)?|zwei|drei|vier|fünf|fuenf|sechs|sieben|acht|neun|zehn|elf|zwölf|dreizehn|vierzehn|fünfzehn|sechzehn|siebzehn|achtzehn|neunzehn|"
            + "zwanzig|einundzwanzig|achtundzwanzig|dreißig|dreissig|sechzig|neunzig|[0-9]{1,3})(?:\\s*\\([^)\\n]{1,14}\\))?\\s*-?\\s*"
            + "(?:volle[nr]?\\s+|weitere[nr]?\\s+)?((?:Kalender|Werk|Arbeits|Bankarbeits)?tage?[ns]?|Wochen?|Monat(?:s|e|en)?|Stunden?|Jahre?[ns]?)\\b";
    private static final String START = "\\s+(?:nach|ab|seit)\\s+(?:\\p{L}+\\s+){0,3}(?:Zustellung|Bekanntgabe|Zugang|Erhalt|Eingang|Empfang|Rechnungsdatum|Rechnungsstellung|Rechnungserhalt|Rechnungseingang|"
            + "Rechnungszugang|Datum|Briefdatum|Ausstellung|Verkündung|Kenntnis\\p{L}*)";
    private static final Pattern PERIOD = words(
            "\\b(?:(?:innerhalb|binnen|innert)\\s+(?:(?:von|der|den|einer|gesetzlichen|gesetzten|nächsten|kommenden|folgenden|frist|zahlungsfrist|widerspruchsfrist|einspruchsfrist|klagefrist|"
                    + "spätestens|längstens|höchstens|maximal|nur|weiteren?|weiterer|notfrist)\\s+){0,5}"
                    + "|in\\s+den\\s+(?:nächsten|kommenden|folgenden)\\s+"
                    // ("Die Frist für die Einlegung eines Einspruchs beträgt einen Monat")
                    + "|(?<!\\p{L})\\p{L}*frist(?:[^.;:\\n]{0,70}\\s(?:von|beträgt|ist|sind|läuft)|\\s*:)\\s+(?:(?:nur|noch|jeweils|weiteren?|insgesamt)\\s+){0,2}"
                    // "Der Einspruch ist innerhalb …" is above; "Widerspruch: 1 Monat"
                    + "|\\b(?:widerspruch|einspruch|klage|berufung)\\s*:\\s*"
                    + "|zahlungsziel\\s*(?::|von|beträgt)?\\s*|zahlbar\\s+(?:in|nach|binnen)?\\s*|ablauf\\s+(?:von\\s+)?)" + COUNT + "[^.\\n]{0,60}\\p{L}*"
                    + "|\\b" + COUNT + "(?:" + START + "|\\s+(?:netto|Zeit)\\b)[^.\\n]{0,40}\\p{L}*");
    /** Times nobody has to act in: the notice period in a contract, how long papers are kept. */
    private static final Pattern NO_TIME_TO_ACT = words("\\b(?:kündigungsfrist|aufbewahrungsfrist|verjährungsfrist|lieferfrist|lieferzeit|bearbeitungszeit|garantie|gewährleistung|vertragslaufzeit|laufzeit)\\p{L}*\\b[^.;]{0,30}$");
    /** Papers thrown away, a contract that goes on: "werden nach Ablauf von sechs Monaten gelöscht". */
    private static final Pattern AFTER_IT = words("\\bnach\\s+ablauf\\b.*\\b(?:gelöscht|löschen|vernichtet|vernichten|verlängert|zurückgeschickt|aufbewahrt)\\b|\\b(?:gelöscht|löschen|vernichtet|vernichten|verlängert)\\b.*\\bnach\\s+ablauf\\b|\\bkündig\\p{L}*\\b.*\\bmit\\s+einer\\s+(?:kündigungs)?frist\\s+von\\b");
    private static final Pattern OFFICE_ACTS = words(
            "\\b(?:wir|ich)\\s+(?:\\p{L}+\\s+){0,2}(?:melden|bearbeiten|prüfen|senden|schicken|überweisen|zahlen|erstatten|informieren|antworten|liefern|entscheiden|setzen|kommen|teilen|werden|buchen)\\b"
                    + "|\\b(?:melden|bearbeiten|senden|schicken|überweisen|erstatten|informieren|antworten|liefern|entscheiden|setzen|kommen|teilen|werden|buchen)\\s+wir\\b|\\b(?:wir|ich)\\b[^.;]*\\bklagen\\b"
                    + "|\\b(?:erhalten|bekommen)\\s+sie\\b|\\bsie\\s+(?:erhalten|bekommen)\\b|\\b(?:wird|werden)\\b[^.;]*\\b(?:ausgezahlt|geliefert|zugesandt|zugeschickt|bearbeitet|gutgeschrieben|erstattet)\\b");
    /** Something the reader has to do or may do: then the time is the reader's. */
    private static final Pattern READER_ACTS = words(
            "\\bbitte\\b|\\bbitten\\b|\\bmüssen\\s+sie\\b|\\bsie\\s+müssen\\b|\\bhaben\\s+sie\\b|\\bsie\\s+haben\\b|\\p{L}+en\\s+sie\\s+(?!eine\\s+antwort)(?:[^.;]*\\b(?:ein|ab|zurück|vor|mit|an|uns)\\b)|widerspr\\p{L}*|einspr\\p{L}*|klage\\b|erinnerung\\b|"
                    + "\\bzahlen\\s+sie\\b|\\büberweisen\\s+sie\\b|aufgefordert|zu\\s+(?:zahlen|verlassen|begleichen)|\\bnachzuweisen\\b|einzureichen|\\bsetzen?\\s+(?:wir|ich)\\s+ihnen\\b|\\b(?:wir|ich)\\s+setzen?\\s+ihnen\\b|\\bihnen\\b[^.;]*\\bfrist\\b[^.;]*\\bgesetzt\\b|\\bnicht\\s+innerhalb\\b|andernfalls|sonst\\b");
    /** "Da Sie nicht innerhalb von 14 Tagen geantwortet haben": told about a time gone by. */
    private static final Pattern GONE_BY = words("(?s)^(?!.*\\b(?:wenn|falls|sofern|sollten|soweit)\\b).*\\bnicht\\s+(?:innerhalb|binnen)\\b[^.;,]*\\b(?:haben|hat|wurden?|worden)\\b");

    static List<Period> periods(Text text) {
        String t = text.s;
        List<Period> out = new ArrayList<>();
        List<int[]> sentences = sentences(t);
        Matcher m = PERIOD.matcher(t);
        int at = 0;
        while (m.find(at)) {
            at = m.start() + 1;
            int[] s = sentenceOf(sentences, m.start());
            String sentence = s == null ? m.group() : t.substring(s[0], s[1]);
            // (the word may stand in the match itself: "Die Kündigungsfrist beträgt drei Monate")
            if (NO_TIME_TO_ACT.matcher(t.substring(s == null ? m.start() : s[0], m.start(m.group(1) != null ? 1 : 3))).find() || AFTER_IT.matcher(sentence).find()) continue;
            boolean first = m.group(1) != null;
            // (the whole of the last word only; and not into the next sentence)
            String p = text.shown(m.start(), s == null ? m.end() : Math.min(m.end(), s[1])).trim().replaceAll("\\s+", " ").replaceAll(",\\s+(?:und|aber|sonst|oder)\\b.*$|[,;.?!]+$", "");
            at = m.end(first ? 2 : 4);
            if (OFFICE_ACTS.matcher(sentence).find() && !READER_ACTS.matcher(sentence).find() || GONE_BY.matcher(sentence).find()) continue;
            boolean known = false;
            for (Period x : out) if (x.text.equals(p)) known = true;
            if (known) continue;
            int from = from(p, sentence);
            LocalDate base = from == Period.INVOICE && text.invoice != null ? text.invoice : text.written;
            out.add(new Period(p, from, base == null ? null : plus(base, count(m.group(first ? 1 : 3)), m.group(first ? 2 : 4)), base, m.start(), m.end(first ? 2 : 4)));
        }
        return out;
    }

    static int[] sentenceOf(List<int[]> sentences, int at) {
        for (int[] s : sentences) if (at >= s[0] && at < s[1]) return s;
        return null;
    }

    private static final Pattern FROM_INVOICE = words("rechnungs?(?:datum|stellung)|ausstellung|\\bnetto\\b");
    private static final Pattern FROM_ARRIVAL = words("zustellung|zugestellt|bekanntgabe|bekannt\\s*gegeben|zugang|erhalt\\b|empfang|\\beingang|rechnungseingang|kenntnis");
    private static final Pattern FROM_LETTER = words("datum\\s+(?:dieses|des)\\s+(?:schreibens|briefes|bescheids|bescheides)|briefdatum|ab\\s+heute|ab\\s+dem\\s+datum|ab\\s+datum");

    private static int from(String period, String sentence) {
        for (String s : new String[]{period, sentence}) {
            if (FROM_LETTER.matcher(s).find()) return Period.LETTER;
            if (FROM_ARRIVAL.matcher(s).find()) return Period.ARRIVAL;
            if (FROM_INVOICE.matcher(s).find()) return Period.INVOICE;
        }
        return Period.UNSAID;
    }

    static int count(String s) {
        String n = s.toLowerCase(Locale.GERMAN).replace("ue", "ü").replace("ss", "ß");
        if (n.matches("[0-9]+")) return Integer.parseInt(n);
        if (n.matches("ein(?:e[snmr]?)?")) return 1;
        if (n.equals("achtundzwanzig")) return 28;
        if (n.equals("dreißig")) return 30;
        if (n.equals("sechzig")) return 60;
        if (n.equals("neunzig")) return 90;
        for (int i = 1; i < NUMBER.length; i++) if (NUMBER[i].equals(n)) return i;
        return 0;
    }

    /** {@code n} days (also working days: the earlier, safe end), weeks, months or years after {@code d}; null for hours. */
    static LocalDate plus(LocalDate d, int n, String unit) {
        String u = unit.toLowerCase(Locale.GERMAN);
        if (n <= 0 || u.startsWith("stunde")) return null;
        if (u.contains("tag")) return d.plusDays(n);
        if (u.startsWith("woche")) return d.plusWeeks(n);
        return u.startsWith("monat") ? d.plusMonths(n) : d.plusYears(n);
    }

    // ------------------------------------------------------------------ sentences that may hold a deadline

    private static final String UNTIL_WHAT = "(?:(?:spätestens|zum|zur|einschließlich|Ende|Anfang|Mitte|des|der|dieses|dieser|nächste[nrs]?|kommende[nrs]?|diese[nrs]?|Monats|den|dem)\\s+)*"
            + "(?:" + DAY_NAME + "|Wochenende|Monatsende|Monatsanfang|Monats|Monat|Woche|Jahresende|Jahres|Quartals\\p{L}*|KW|Kalenderwoche|" + MONTH_WORD + "|morgen|übermorgen|Ostern|Weihnachten|\\p{L}*ferien|"
            + "Schuljahres\\p{L}*|Semester\\p{L}*|Ablauf|[0-9]{1,2}\\s?[./-]\\s?[0-9]{1,2}|(?:(?:erst|zweit|dritt|viert|fünft|sechst|siebt|acht|neunt|zehnt|elft|zwölft)|\\p{L}+(?:zehnt|zigst|ßigst))en\\s+" + MONTH_WORD
            // (a day the camera spoilt: "bis zum 15.O1.2O27", "bis zum 3. Werktag"; not an age, a floor, a page)
            + "|(?<=zum\\s)(?=[^\\s]*[0-9])[^\\s]+(?!\\s*(?:lebensjahr|geburtstag|stock|obergeschoss|kapitel|prozent|euro|€|%|uhr))|[0-9]{1,2}\\.\\s*(?:werktag|tag|kalenderwoche|woche)\\p{L}*)";
    private static final Pattern STRONG = words(
            // ("bis Freitag", not "Montag bis Freitag", "Januar bis März", "8 bis 12 Uhr")
            "(?<!tags?\\s|tags?,\\s|woch\\s|(?:Mo|Di|Mi|Do|Fr)\\.?\\s|[0-9]\\s|Uhr\\s|(?:uar|ärz|ril|Mai|uni|uli|ust|ber)\\s)\\bbis\\s+" + UNTIL_WHAT
                    + "(?![^.;\\n]{0,12}\\bUhr\\b)|\\bspätestens\\b|\\b(?:innerhalb|binnen)\\b(?!\\s+(?:der\\s+(?:wohnung|stadt|familie|eu|europäischen)|des\\s+(?:hauses|gebäudes)|deutschlands|von\\s+deutschland))|\\bvor\\s+(?:dem|der)\\s+Ablauf\\b"
                    + "|\\b(?:einsende|anmelde|bewerbungs|abgabe)schluss\\b|\\bletzte[rn]?\\s+tag\\b|\\bmonatsfrist\\b"
                    + "|\\b(?:bitten?|müssen|sollten)\\b[^.;\\n]*\\b(?:(?:noch\\s+)?vor\\s+(?:weihnachten|ostern|neujahr|pfingsten|jahresende|monatsende|den\\s+\\p{L}*ferien)|in\\s+der\\s+[0-9]{1,2}\\.\\s*(?:kalenderwoche|kw)|zum\\s+(?:monatsende|jahresende|quartalsende))\\b"
                    // "Bitte senden Sie den Bogen Mitte März zurück", "Bitte stimmen Sie bis dahin zu"
                    + "|\\b(?:bitten?|müssen|sollten)\\b[^.;\\n]*\\b(?:bis\\s+dahin|(?:Anfang|Mitte|Ende)\\s+(?:(?:des|der|nächste[nrs]?|kommende[nrs]?|dieses|dieser)\\s+)*(?:Monats|Woche|Jahres|" + MONTH_WORD + "))\\b");
    private static final Pattern WEAK = words(
            "\\b(?:umgehend|unverzüglich|schnellstmöglich|baldmöglichst|(?<!ab\\s)sofort|fristgerecht|fristgemäß|rechtzeitig|fällig)\\b|\\bso\\s+(?:bald|schnell)\\s+wie\\s+möglich\\b"
                    + "|(?<!kündigungs|aufbewahrungs|verjährungs|liefer)frist(?:en)?\\b");
    private static final Pattern WEAK_NOT = words("kündig|\\bnicht\\s+(?:fristgerecht|fristgemäß|rechtzeitig)\\s+(?:gestellt|eingegangen|eingereicht|gezahlt|bezahlt|erschienen)|\\bwir\\b[^.;]*\\b(?:umgehend|sofort|unverzüglich)\\b|\\b(?:umgehend|sofort|unverzüglich)\\s+(?:bei\\s+ihnen|nach\\s+eingang)");

    /** A way to go against a decision; its time is never left out, whatever other days the letter names. */
    private static final Pattern REMEDY = words("\\b(?:widerspruch\\p{L}*|widersprechen|einspruch\\p{L}*|klage|klageerwiderung|klageerhebung|berufung|beschwerde|revision|rechtsbehelf\\p{L}*|rechtsmittel|angefochten|anfechten|verteidig\\p{L}*)\\b");
    private static final Pattern A_TIME = words("\\b" + COUNT + "|\\b(?:monatsfrist|wochenfrist|jahresfrist)\\b");
    /** "Gegen diesen Bescheid ist der Einspruch gegeben": a way to go against it, but no time named with it. */
    private static final Pattern MAY_OBJECT = words("\\bgegen\\s+(?:diese[nrs]?|den|die|das)\\b.*\\b(?:widerspruch|einspruch|klage|berufung|beschwerde|revision)\\b|\\b(?:widerspruch|einspruch|klage|berufung|beschwerde)\\b.*\\b(?:zulässig|statthaft|gegeben|möglich|erhoben\\s+werden|eingelegt\\s+werden|angefochten\\s+werden)\\b|\\bmit\\s+dem\\s+einspruch\\s+angefochten\\b");
    private static final Pattern NOT_THIS_TIME = words("\\b(?:kündigungsfrist|aufbewahrungsfrist|verjährungsfrist|lieferfrist)\\p{L}*");
    private static final Pattern A_FRIST = words("\\b\\p{L}*frist\\b");

    /**
     * Sentences that speak of a deadline the app could not read ("bis Mitte März", "umgehend"): shown as they stand.
     * {@code taken}: the places of the dates and times that were read; {@code any}: whether one of them is a deadline
     * (then only a clear sign without a date of its own counts).
     */
    static List<String> maybe(Text text, List<Integer> taken, boolean any) {
        List<String> out = new ArrayList<>();
        String object = null;
        boolean objectTimed = false;
        for (int[] s : sentences(text.s)) {
            String x = text.s.substring(s[0], s[1]);
            boolean own = false, remedy = REMEDY.matcher(x).find(), timed = A_TIME.matcher(x).find();
            for (int at : taken) if (at >= s[0] && at < s[1]) own = true;
            if (remedy && (own || timed)) objectTimed = true;
            if (remedy && object == null && MAY_OBJECT.matcher(x).find()) object = shown(text, s);
            if (timed && !own && (remedy || A_FRIST.matcher(x).find() && !NOT_THIS_TIME.matcher(x).find()) && !AFTER_IT.matcher(x).find() && !GONE_BY.matcher(x).find()) {
                String y = shown(text, s);
                if (!out.contains(y)) out.add(0, y);
                continue;
            }
            boolean theirs = OFFICE_ACTS.matcher(x).find() && !READER_ACTS.matcher(x).find() || GONE_BY.matcher(x).find(), strong = false, has = false;
            Matcher m = STRONG.matcher(x);
            while (!theirs && m.find()) {
                boolean read = false;          // "bis Freitag, den 12.03.": the date right after it was read
                for (int at : taken) if (at >= s[0] + m.start() && at <= s[0] + m.end() + 30) read = true;
                strong |= !read;
            }
            for (int at : taken) if (at >= s[0] && at < s[1]) has = true;
            if (!strong && (has || any || !WEAK.matcher(x).find() || WEAK_NOT.matcher(x).find())) continue;
            String shown = shown(text, s);
            if (out.size() < 4 && !out.contains(shown)) out.add(shown);
        }
        if (object != null && !objectTimed && !out.contains(object)) out.add(0, object);
        return out;
    }

    /** The sentence {@code s} as the letter has it, in one line and not too long. */
    static String shown(Text text, int[] s) {
        String shown = text.shown(s[0], s[1]).trim().replaceAll("\\s+", " ");
        return shown.length() > 220 ? shown.substring(0, 220).trim() + " …" : shown;
    }
}
