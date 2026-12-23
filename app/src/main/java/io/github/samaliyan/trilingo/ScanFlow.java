package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The text of a photo as a reader reads it, for the translation, for reading aloud and for its words: a page breaks its
 * lines anywhere ("wir haben Ihren An-" / "trag erhalten"), so the lines of a sentence are joined, and a word divided at
 * a line's end is one word again. Paragraphs, addresses, lists and signs keep their lines. Works on the text alone (one
 * line below the other, a blank line between blocks), so also on what the learner corrected in it. Pure Java.
 */
final class ScanFlow {
    private ScanFlow() {
    }

    /** Hyphens a word divided at a line's end may end with (soft hyphen and "¬" too). */
    private static final String HYPHENS = "-\u2010\u00AD¬";
    /** Short words after "Ein-" that keep it a word of its own ("Ein- und Ausgang"). */
    private static final Set<String> KEEP_HYPHEN = set("und oder bis sowie als bzw and or to nor");
    /** Words a sentence, a sign or a line of an address does not end with: the next line goes on. */
    private static final Set<String> GOES_ON = set("am zum zur bis im in an auf aus bei beim mit nach von vom zu für gegen ohne durch über "
            + "unter vor seit ab der die das den dem des ein eine einen einem einer eines und oder sowie bzw ihr ihre ihren ihrem ihrer "
            + "ihres sein seine seinen seinem seiner mein meine meinen meinem meiner unser unsere unseren unserem unserer sie wir ich er es "
            + "nicht kein keine keinen keiner keinem noch auch nur sehr dass weil wenn ob als wie diese dieser diesem diesen dieses jede jeder "
            + "jeden ist sind war waren hat haben hatte wird werden wurde wurden kann können muss müssen soll sollen darf dürfen "
            + "a an the of at on by for with from to into and or but if than as that this these those my your his her our their its is are was "
            + "were be been has have had will would can could must should may not no i you he she it we they very more most please");
    /** Between one of these and a noun stands an adjective or a number: "über die monatlichen" / "Zahlungen", "der letzten drei" / "Monate". */
    private static final Set<String> BEFORE_NOUN = set("der die das den dem des ein eine einen einem einer eines mein meine meinen meinem meiner "
            + "ihr ihre ihren ihrem ihrer ihres sein seine seinen seinem seiner unser unsere unseren unserem unserer diese dieser diesem diesen dieses "
            + "jede jeder jeden jedem alle allen am im zum zur vom beim mit von für ohne bei nach aus über unter gegen und oder");
    private static final Set<String> NUMBERS = set("zwei drei vier fünf sechs sieben acht neun zehn elf zwölf");
    /** With a capital, these begin a sentence, a sign or a title of its own; what stands before them without an end sign was a heading. */
    private static final Set<String> STARTS = set("Bitte Wir Der Die Das Den Dem Ein Eine Einen Einem Einer In Im Am An Auf Aus Bei Beim Mit Nach Von Vom "
            + "Zu Zum Zur Für Wenn Falls Weil Es Er Ich Du Und Oder Aber Was Wer Wo Wie Wann Warum Alle Diese Dieser Dieses Hier "
            + "The This These Please We You It If When What How Do By Your");
    /** Written with a capital inside a sentence. */
    private static final Set<String> POLITE = set("Sie Ihnen Ihr Ihre Ihren Ihrem Ihrer Ihres I");
    /** What a list or a new point begins with. */
    private static final Pattern BULLET = Pattern.compile("^(?:[-–—•*·▪■●○►▶→✓☐☑]\\s*(?=\\S)|\\(?[0-9a-zA-Z]{1,2}\\)\\s|[0-9]{1,2}\\.\\s+\\p{L})");
    private static final Pattern MONTH = Pattern.compile("^[0-9]{1,2}\\.\\s*(?:Jan|Feb|Mär|Mrz|Apr|Mai|Jun|Jul|Aug|Sep|Okt|Nov|Dez).*");
    /** A dot that ends no sentence, before a small letter, a number or a month: "am 15." / "März", "z. B.", "Nr.". */
    private static final Pattern OPEN_DOT = Pattern.compile("(?:(?<!\\p{L})(?:Nr|Abs|Art|ca|bzw|Dr|Prof|Hr|Fr|Mr|Mrs|Ms|St|inkl|zzgl|Tel|gem|vgl|ggf|No|z\\. ?B|d\\. ?h|u\\. ?a)|(?<![0-9])[0-9]{1,2})\\.$");
    private static final Pattern MONTH_WORD = Pattern.compile("^(?:Jan|Feb|März|Mrz|Apr|Mai\\b|Jun|Jul|Aug|Sept|Okt|Nov|Dez).*");
    /** The articles (and "to") that the lines of a list of words begin with: "der Tisch" / "die Lampe". */
    private static final Set<String> ARTICLES = set("der die das ein eine the a an to");
    private static final Pattern SALUTATION = Pattern.compile("^(?:Sehr geehrte|Lieber? |Liebes |Guten Tag|Hallo|Dear |Hello |Hi ).{0,80}[,!]$");
    /** A sentence ends inside the line ("Er ist 29." is not asked for: "am 3. Mai", "Nr. 5"). */
    private static final Pattern SENTENCE_IN = Pattern.compile("\\p{L}{3}[.!?][\"“”»«]?\\s+[\"„“»«]?\\p{Lu}");
    /** Another clause in the line: "Mutter, die", "Tag, aber". */
    private static final Pattern CLAUSE = Pattern.compile(",\\s+\\p{Ll}");
    private static final Pattern LAST_WORD = Pattern.compile("(\\p{L}+)$");

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }

    /** The text with the lines of each sentence joined; "\n" ends a paragraph or a line that stands alone, "\n\n" a block. */
    static String flow(String text, Lang lang, Predicate<String> known) {
        String[] ls = (text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ')).split("\n", -1);
        for (int i = 0; i < ls.length; i++) ls[i] = ls[i].trim();
        StringBuilder b = new StringBuilder();
        String before = null;                    // the last line that was not blank
        int wide = 0;                            // of the block it is in
        boolean list = false, prose = false, gap = false;
        int[] points = {0, 0};                   // a list without signs: the line before its first point, and the one after its last
        for (int i = 0; i < ls.length; i++) {
            String l = ls[i];
            if (l.isEmpty()) {
                gap = true;
                continue;
            }
            if (before == null || gap) {
                int end = i;
                while (end < ls.length && !ls[end].isEmpty()) end++;
                String j = before == null ? "" : between(before, l, lang, known);
                before = add(b, before, l, j);
                wide = 0;
                for (int k = i; k < end; k++) wide = Math.max(wide, ls[k].length());
                list = list(ls, i, end);
                prose = prose(ls, i, end);
                points = points(ls, i, end, wide);
                gap = false;
                continue;
            }
            before = add(b, before, l, list || i > points[0] && i <= points[1] && pointStarts(before, l, wide) ? "\n" : inside(before, l, wide, prose, lang, known));
        }
        return b.toString();
    }

    /** Joins {@code l} on with {@code how}: what comes between, "-" for "the hyphen before it goes". */
    private static String add(StringBuilder b, String before, String l, String how) {
        if (how.equals("-")) b.setLength(b.length() - 1);
        else if (before != null) b.append(how);
        b.append(l);
        return l;
    }

    /** What joins a line of a block ({@code prose}: of running text, its longest line {@code wide}) with the next one. */
    private static String inside(String a, String b, int wide, boolean prose, Lang lang, Predicate<String> known) {
        String h = hyphen(a, b, lang, known);
        if (h != null) return h;
        char last = lastSign(a), first = b.charAt(0);
        boolean small = Character.isLowerCase(first);
        String word = lastWord(a);
        boolean room = room(a, b, wide);
        // ("am" / "3. Mai", "in der" / "10. Klasse" are no lists)
        if (BULLET.matcher(b).find() && !GOES_ON.contains(word) && !(last == ',' && MONTH.matcher(b).matches())) return "\n";
        if (SALUTATION.matcher(a).matches()) return "\n";
        if (last == '.' && OPEN_DOT.matcher(a).find() && (small || Character.isDigit(first) || MONTH_WORD.matcher(b).matches())) return " ";
        if (last == ':') return small || !room && "„“\"»«‚‘".indexOf(first) >= 0 ? " " : "\n";
        if (".!?;…".indexOf(last) >= 0) return small || !room ? " " : "\n";
        if (small) return " ";
        if (room) return "\n";
        if (last == ',' || GOES_ON.contains(word)) return " ";
        // ("Wichtige Hinweise zum Antrag" / "Bitte füllen Sie ...", "Maria von der Heide" / "Am alten Markt 3")
        if (STARTS.contains(letters(b))) return "\n";
        if (prose) return " ";                                      // a full line of running text goes on
        int n = smallWords(a);
        // ("Bitte klingeln" / "Sie nebenan.")
        return n >= 2 || n == 1 && (a.length() >= 40 || POLITE.contains(letters(b))) ? " " : "\n";
    }

    /**
     * There was room for the next word: the line ends here on purpose (a letter is not as wide as the next, so only when
     * there was clearly room).
     */
    private static boolean room(String a, String b, int wide) {
        return (a.length() + 1 + firstPart(b).length()) * 100 <= wide * 85;
    }

    /**
     * A list without signs after a line with a colon ("Bitte bringen Sie mit:" / "Ausweis" / "Kopie des Mietvertrags"):
     * {the line with the colon, the first line after the list, which may be a sentence again}, or {0, 0}. No line of a list
     * ends like a sentence or has the end of one in it, as running text has; and some line leaves room for the next word, or
     * each has its capital and none goes on in the next one.
     */
    private static int[] points(String[] ls, int from, int to, int wide) {
        for (int colon = from; colon < to; colon++) {
            if (lastSign(ls[colon]) != ':') continue;
            int end = colon + 1;
            boolean room = false, capitals = true, sentence = false;
            for (; end < to && ".!?".indexOf(lastSign(ls[end])) < 0; end++) {
                String l = ls[end];
                if (end + 1 < to) room |= room(l, ls[end + 1], wide);
                capitals &= !Character.isLowerCase(l.charAt(0)) && lastSign(l) != ',' && !GOES_ON.contains(lastWord(l)) && !CLAUSE.matcher(l).find();
                sentence |= SENTENCE_IN.matcher(l).find();
            }
            int n = end - colon - 1;
            if (n < 2 || sentence || end < to && Character.isLowerCase(ls[end].charAt(0))) continue;
            if (room || capitals && n > 2) return new int[]{colon, end};
        }
        return new int[]{0, 0};
    }

    /** Whether {@code b} is a new point of such a list, not the rest of the point {@code a} is too long for one line. */
    private static boolean pointStarts(String a, String b, int wide) {
        char last = lastSign(a);
        if (last == ':') return true;
        String word = lastWord(a);
        if (last == ',' || HYPHENS.indexOf(last) >= 0 || GOES_ON.contains(word) || KEEP_HYPHEN.contains(firstPart(b))) return false;
        if (room(a, b, wide)) return true;
        if (Character.isLowerCase(b.charAt(0))) return false;
        String[] w = a.split("\\s+");
        boolean noun = w.length > 1 && !word.isEmpty() && Character.isLowerCase(w[w.length - 1].charAt(0))
                && (NUMBERS.contains(word) || BEFORE_NOUN.contains(w[w.length - 2].toLowerCase(Locale.ROOT)));
        return !noun;
    }

    /** Running text: nearly half of its words or more begin with a small letter (of a menu, an address or a sign fewer). */
    private static boolean prose(String[] ls, int from, int to) {
        int small = 0, all = 0;
        for (int i = from; i < to; i++) {
            small += smallWords(ls[i]);
            all += ls[i].split("\\s+").length;
        }
        return small >= 4 && small * 100 >= all * 45;
    }

    /** What joins the last line of a block with the first of the next: a paragraph the recogniser cut in two goes on. */
    private static String between(String a, String b, Lang lang, Predicate<String> known) {
        String h = hyphen(a, b, lang, known);
        if (h != null) return h;
        if (BULLET.matcher(b).find() && !MONTH.matcher(b).matches() || ".!?:;…".indexOf(lastSign(a)) >= 0) return "\n\n";
        boolean small = Character.isLowerCase(b.charAt(0)) && !ARTICLES.contains(firstPart(b));
        return a.length() >= 20 && smallWords(a) >= 2 && (small || GOES_ON.contains(lastWord(a))) ? " " : "\n\n";
    }

    /** Three lines or more of one to three words, all small or all with an article, without an end sign: a list of words. */
    private static boolean list(String[] ls, int from, int to) {
        if (to - from < 3) return false;
        for (int i = from; i < to; i++) {
            String l = ls[i];
            if (!Character.isLetter(l.charAt(l.length() - 1)) || l.split("\\s+").length > 3) return false;
            if (!Character.isLowerCase(l.charAt(0)) && !(l.contains(" ") && ARTICLES.contains(firstPart(l).toLowerCase(Locale.ROOT)))) return false;
        }
        return true;
    }

    private static char lastSign(String a) {
        int e = a.length();
        while (e > 1 && "\"“”»«')]’".indexOf(a.charAt(e - 1)) >= 0) e--;
        return a.charAt(e - 1);
    }

    private static String firstPart(String s) {
        int i = 0;
        while (i < s.length() && !Character.isWhitespace(s.charAt(i))) i++;
        return s.substring(0, i);
    }

    private static String lastWord(String a) {
        Matcher m = LAST_WORD.matcher(a);
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : "";
    }

    /** The words that begin with a small letter: a sign, a name or an address has none or one ("Frau von Berg"). */
    private static int smallWords(String line) {
        int n = 0;
        for (String w : line.split("\\s+")) if (w.length() > 1 && Character.isLowerCase(w.charAt(0))) n++;
        return n;
    }

    // ------------------------------------------------------------------ words divided at a line's end

    /** What a hyphen at the end of {@code a} becomes: "-" it goes, "" it stays, " " a space after it; null for no hyphen. */
    static String hyphen(String a, String b, Lang lang, Predicate<String> known) {
        int s = a.length();
        while (s > 0 && !Character.isWhitespace(a.charAt(s - 1))) s--;
        String x = a.substring(s);
        // ("Das 3-" / "jährige Kind", "von 8-" / "12 Uhr")
        if (x.matches(".*[0-9][-\u2010]") && (Character.isLowerCase(b.charAt(0)) && !KEEP_HYPHEN.contains(firstPart(b)) || Character.isDigit(b.charAt(0)))) return "";
        if (!broken(x)) return null;
        if (!Character.isLetter(b.charAt(0)) || KEEP_HYPHEN.contains(letters(b).toLowerCase(Locale.ROOT))) return " ";
        String y = letters(b);
        return divided(x, y, lang, known).length() == x.length() + y.length() ? "" : "-";
    }

    private static boolean broken(String x) {
        int n = x.length();
        return n >= 2 && HYPHENS.indexOf(x.charAt(n - 1)) >= 0 && Character.isLetter(x.charAt(n - 2));
    }

    private static String letters(String s) {
        int i = 0;
        while (i < s.length() && Character.isLetter(s.charAt(i))) i++;
        return s.substring(0, i);
    }

    /**
     * The whole word of a line's last one ("Bear-") and the first one of the next line ("beitung"), or null when the
     * last one is not divided. The hyphen stays before a capital ("E-Mail-" "Adresse") and between two English words
     * that make no word without it ("well-" "known").
     */
    static String divided(String a, String b, Lang lang, Predicate<String> known) {
        if (a == null || b == null || b.isEmpty() || !broken(a) || !Character.isLetter(b.charAt(0))) return null;
        String x = a.substring(0, a.length() - 1), start = x.substring(x.lastIndexOf('-') + 1);
        if (KEEP_HYPHEN.contains(b.toLowerCase(Locale.ROOT))) return null;
        boolean one = known != null && known.test(ScanSentence.token(x) + b);
        if (Character.isUpperCase(b.charAt(0))) {
            // capitals only ("BEAR-" "BEITUNG"): divided like small letters
            boolean caps = b.length() > 1 && Character.isUpperCase(b.charAt(1)) && start.length() > 1 && start.equals(start.toUpperCase(Locale.ROOT));
            return caps && (one || known == null || !known.test(b)) ? x + b : x + "-" + b;
        }
        boolean two = lang == Lang.EN && !one && known != null && known.test(ScanSentence.token(start)) && known.test(b);
        return two ? x + "-" + b : x + b;
    }

    // ------------------------------------------------------------------ parts

    /** A part of a text for the translation service, its language, and what stood between it and the part before ("", " ", "\n", "\n\n"). */
    static final class Part {
        final String text, glue;
        final Lang lang;

        Part(String text, String glue, Lang lang) {
            this.text = text;
            this.glue = glue;
            this.lang = lang;
        }
    }

    /**
     * A joined text in parts of at most {@code max} characters (a service refuses more), cut between paragraphs, else
     * between sentences, and only in a sentence longer than that at a comma or a space.
     */
    static List<Part> parts(String flowed, int max, Lang lang) {
        return partsIn(flowed, max, block -> lang);
    }

    /** The same for a page that may be in two languages: {@code of} tells a block's, and no part has two of them. */
    static List<Part> partsIn(String flowed, int max, Function<String, Lang> of) {
        List<Part> units = new ArrayList<>();
        String glue = "";
        String[] lines = (flowed == null ? "" : flowed.trim()).split("\n", -1);
        Lang lang = null;
        for (int i = 0; i < lines.length; i++) {
            String p = lines[i].trim();
            if (p.isEmpty()) {
                if (!units.isEmpty()) glue = "\n\n";
                continue;
            }
            if (i == 0 || lines[i - 1].trim().isEmpty()) {
                StringBuilder block = new StringBuilder();
                for (int j = i; j < lines.length && !lines[j].trim().isEmpty(); j++) block.append(lines[j]).append('\n');
                lang = of.apply(block.toString());
            }
            if (p.length() <= max) units.add(new Part(p, glue, lang));
            else {
                for (int[] r : Reading.sentenceRanges(p, p.length() + 1, lang)) {
                    for (String s : cut(p.substring(r[0], r[1]).trim(), max)) {
                        units.add(new Part(s, glue, lang));
                        glue = " ";
                    }
                }
            }
            glue = "\n";
        }
        List<Part> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        String first = "";
        Lang one = null;
        for (Part u : units) {
            if (b.length() > 0 && (u.lang != one || b.length() + u.glue.length() + u.text.length() > max)) {
                out.add(new Part(b.toString(), first, one));
                b.setLength(0);
            }
            if (b.length() == 0) first = u.glue;
            else b.append(u.glue);
            b.append(u.text);
            one = u.lang;
        }
        if (b.length() > 0) out.add(new Part(b.toString(), first, one));
        return out;
    }

    /** A sentence in pieces of at most {@code max}: after a comma or the like in their second half, else at a space. */
    private static List<String> cut(String s, int max) {
        List<String> out = new ArrayList<>();
        String t = s;
        while (t.length() > max) {
            int at = -1;
            for (int i = max; i > max / 2 && at < 0; i--)
                if (",;:،؛–".indexOf(t.charAt(i - 1)) >= 0 && Character.isWhitespace(t.charAt(i))) at = i;
            if (at < 0) at = t.lastIndexOf(' ', max);
            if (at <= 0) at = max;
            out.add(t.substring(0, at).trim());
            t = t.substring(at).trim();
        }
        if (!t.isEmpty()) out.add(t);
        return out;
    }

    /** The sentences (and lines that stand alone) of a joined text, to be read aloud one after another. */
    static List<String> sentences(String flowed, Lang lang) {
        List<String> out = new ArrayList<>();
        for (int[] r : Reading.sentenceRanges(flowed, Math.max(1, flowed.length() + 1), lang)) {
            out.addAll(cut(flowed.substring(r[0], r[1]).trim(), Text.MAX_LEN));      // a voice refuses a very long one
        }
        return out;
    }
}
