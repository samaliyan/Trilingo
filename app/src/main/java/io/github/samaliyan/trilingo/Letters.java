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
 * kind has two more columns: what to do, in Persian and in English.
 */
final class Letters {
    static final class Entry {
        final Pattern pattern;
        final String label, fa, en, doFa, doEn;

        Entry(String pattern, String fa, String en, String doFa, String doEn) {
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
            else if (to != null) {
                String[] c = raw.split("\t");
                if (c.length < 3) continue;
                try {
                    to.add(new Entry(c[0].trim(), c[1].trim(), c[2].trim(), c.length > 3 ? c[3].trim() : "",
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
        final int kind;

        Date(String date, String time, String context, int kind) {
            this.date = date;
            this.time = time;
            this.context = context;
            this.kind = kind;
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
        /** "innerhalb eines Monats", "binnen zwei Wochen": a time to answer counted from the letter's date. */
        final List<String> periods = new ArrayList<>();
        final List<String> amounts = new ArrayList<>(), references = new ArrayList<>(), ibans = new ArrayList<>();

        boolean isEmpty() {
            return senders.isEmpty() && kinds.isEmpty() && terms.isEmpty() && dates.isEmpty() && periods.isEmpty()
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
            "\\b(\\d{1,2})\\.\\s?(\\d{1,2})\\.\\s?((?:19|20)?\\d{2})\\b|\\b(\\d{1,2})\\.\\s?(" + MONTHS + ")\\s+((?:19|20)\\d{2})\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TIME = Pattern.compile("\\b(\\d{1,2})[:.](\\d{2})\\s*Uhr\\b|\\b(\\d{1,2})\\s*Uhr\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BEFORE_DEADLINE = Pattern.compile(
            "(bis\\s+(zum|spätestens|einschließlich)?|spätestens|frist|fällig|zahlbar|einzureichen|nachzureichen|vorzulegen|"
                    + "eingehen|überweisen|zu zahlen|endet)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern BEFORE_APPOINTMENT = Pattern.compile(
            "(termin|einladung|laden\\s+sie|eingeladen|erscheinen|vorsprache|gespräch|uhrzeit)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PERIOD = Pattern.compile(
            "\\b(innerhalb|binnen)\\s+(von\\s+)?(eines|einem|einer|zwei|drei|vier|sechs|acht|zehn|vierzehn|\\d{1,2})\\s+"
                    + "(Monats|Monat|Monaten|Woche|Wochen|Tage|Tagen|Werktage|Werktagen)\\b[^.]{0,60}",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern AMOUNT = Pattern.compile(
            "(?:€\\s?(\\d{1,3}(?:[.\\s]\\d{3})*(?:,\\d{2})?|\\d+(?:,\\d{2})?))|(?:(\\d{1,3}(?:[.\\s]\\d{3})*(?:,\\d{2})?|\\d+(?:,\\d{2})?)\\s?(?:€|EUR\\b|Euro\\b))",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE = Pattern.compile(
            "\\b(Aktenzeichen|Az\\.|Geschäftszeichen|Kundennummer|Kunden-Nr\\.?|BG-Nummer|Nummer der Bedarfsgemeinschaft|"
                    + "Steuernummer|Steuer-ID|Identifikationsnummer|Vorgangsnummer|Rechnungsnummer|Beitragsnummer|"
                    + "Versicherungsnummer|Mitgliedsnummer|Vertragsnummer|Kassenzeichen)\\s*:?\\s*([A-Z0-9][A-Z0-9/\\-. ]{2,28}[A-Z0-9])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IBAN = Pattern.compile("\\bDE\\d{2}(?:\\s?\\d{4}){4}\\s?\\d{2}\\b");

    /**
     * The letter's {@code text} explained. Each sender, kind and office word once, in the order of this
     * list; dates in the order of the letter.
     */
    Report analyze(String text) {
        Report r = new Report();
        if (text == null) return r;
        String t = text.replace(' ', ' ');
        for (Entry e : senders) {
            Matcher m = e.pattern.matcher(t);
            if (!m.find()) continue;
            r.senders.add(e);
            r.senderNames.add(m.group().trim());
        }
        for (Entry e : kinds) if (e.pattern.matcher(t).find()) r.kinds.add(e);
        for (Entry e : terms) {
            Matcher m = e.pattern.matcher(t);
            if (m.find() && !r.terms.containsKey(m.group().toLowerCase(Locale.GERMAN))) r.terms.put(m.group(), e);
        }
        dates(t, r);
        Matcher p = PERIOD.matcher(t);
        while (p.find()) {
            String s = p.group().trim().replaceAll("\\s+", " ");
            if (!r.periods.contains(s)) r.periods.add(s);
        }
        Matcher a = AMOUNT.matcher(t);
        while (a.find()) {
            String n = a.group(1) != null ? a.group(1) : a.group(2);
            String s = n.trim() + " €";
            if (!r.amounts.contains(s)) r.amounts.add(s);
        }
        Matcher ref = REFERENCE.matcher(t);
        while (ref.find()) {
            String s = ref.group(1) + ": " + ref.group(2).trim();
            if (!r.references.contains(s)) r.references.add(s);
        }
        Matcher iban = IBAN.matcher(t);
        while (iban.find()) {
            String s = iban.group().replace(" ", "");
            if (!r.ibans.contains(s)) r.ibans.add(s);
        }
        return r;
    }

    private static void dates(String t, Report r) {
        Matcher d = DATE.matcher(t);
        while (d.find()) {
            String date;
            if (d.group(1) != null) {
                int day = Integer.parseInt(d.group(1)), month = Integer.parseInt(d.group(2));
                String y = d.group(3);
                if (y.length() == 2) y = "20" + y;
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
            int cut = Math.max(before.lastIndexOf('\n'), Math.max(before.lastIndexOf(". "), before.lastIndexOf("! ")));
            String near = cut >= 0 ? before.substring(cut + 1) : before;
            int kind = BEFORE_DEADLINE.matcher(near).find() ? Date.DEADLINE
                    : BEFORE_APPOINTMENT.matcher(near).find() ? Date.APPOINTMENT : Date.OTHER;
            // the time of an appointment: just after the date ("am 12.03.2027 um 9:30 Uhr")
            String after = t.substring(d.end(), Math.min(t.length(), d.end() + 30));
            Matcher tm = TIME.matcher(after);
            String time = "";
            if (tm.find()) {
                time = tm.group(1) != null ? tm.group(1) + ":" + tm.group(2) : tm.group(3) + ":00";
                if (kind == Date.OTHER) kind = Date.APPOINTMENT;
            }
            String context = (before + d.group() + after).replaceAll("\\s+", " ").trim();
            boolean seen = false;
            for (Date x : r.dates) if (x.date.equals(date) && x.kind == kind) seen = true;
            if (!seen) r.dates.add(new Date(date, time, context, kind));
        }
    }

    /** {year, month, day} of a date as the report writes it ("05.03.2027", "20. Januar 2027"); null if none. */
    static int[] ymd(String date) {
        if (date == null) return null;
        Matcher m = Pattern.compile("(\\d{2})\\.(\\d{2})\\.(\\d{4})").matcher(date);
        if (m.matches()) return new int[]{Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1))};
        m = Pattern.compile("(\\d{1,2})\\. (\\p{L}+) (\\d{4})").matcher(date);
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
        Report r = analyze(text);
        return !r.senders.isEmpty() || !r.kinds.isEmpty() || r.terms.size() >= 2;
    }
}
