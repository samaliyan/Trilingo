package io.github.samaliyan.trilingo;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a word list from a file (a spreadsheet saved as CSV, a tab-separated list, an Anki export) into
 * word / meaning rows, and saves them in the notebook.
 *
 * <p>People bring lists from many places, so the reading is forgiving where it can be (the separator is
 * guessed, quotes and Anki's header lines are understood, simple HTML is removed) and strict where a guess
 * would save broken words: a file that is not UTF-8 or UTF-16 with a byte-order mark is refused with a
 * reason, never read with the wrong letters. Every row left out is listed with its reason, so the preview
 * can say how many were skipped and why.
 *
 * <p>The app's own Anki export reads back as it was written: its "trilingo de Folder_Name" tag gives each
 * row its language and folder, and the ";" the export puts in place of a line break turns back into one.
 */
final class WordImport {
    private WordImport() {
    }

    /** Larger files are refused before they are read (a word list of 5,000 rows is far smaller). */
    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int MAX_ROWS = 5000;
    static final int MAX_WORD = 80;
    static final int MAX_MEANING = 300;
    /** A meaning written by our own export (the notebook does not cap it): read back up to this. */
    static final int MAX_OWN_MEANING = 4000;
    /** How many skipped rows are kept with their line (the count goes on beyond it). */
    static final int MAX_SKIPPED_KEPT = 1000;

    // why the whole file was refused
    static final int NONE = 0;
    static final int TOO_BIG = 1;
    static final int ENCODING = 2;
    static final int NOT_TEXT = 3;

    // why a row was skipped
    static final int EMPTY = 1;
    static final int NO_MEANING = 2;
    static final int TOO_LONG = 3;
    static final int DUPLICATE = 4;

    /** One word to save. {@link #lang} and {@link #folder} are null unless the file names them (our own tag). */
    static final class Row {
        final String word, meaning, tag;
        /** The sentence saved with the word and its translation, from our own export ("" else). */
        String example = "", exampleTr = "";
        final Lang lang;
        final String folder;
        final int line;

        Row(String word, String meaning, String tag, Lang lang, String folder, int line) {
            this.word = word;
            this.meaning = meaning;
            this.tag = tag;
            this.lang = lang;
            this.folder = folder;
            this.line = line;
        }
    }

    /** A row left out: the line it starts on (from 1) and why. */
    static final class Skip {
        final int line, reason;

        Skip(int line, int reason) {
            this.line = line;
            this.reason = reason;
        }
    }

    /** What a file holds. When {@link #error} is not {@link #NONE} there are no rows. */
    static final class Result {
        final List<Row> rows = new ArrayList<>();
        /** The first {@link #MAX_SKIPPED_KEPT} skipped rows; {@link #skippedCount} counts them all. */
        final List<Skip> skipped = new ArrayList<>();
        int skippedCount;
        /** More rows than {@link #MAX_ROWS}: the rest were not read. */
        boolean truncated;
        char separator = '\t';
        int error = NONE;
        /** The rows skipped by reason ({@link #EMPTY} … {@link #DUPLICATE}). */
        final int[] reasons = new int[5];
        /** Rows whose meaning was longer than {@link #MAX_MEANING}: kept, their meaning cut. */
        int shortened;
        /** The file has the meaning first (Persian ; German) and was read so, without being asked to. */
        boolean swapped;

        void skip(int line, int reason) {
            skippedCount++;
            reasons[reason]++;
            if (skipped.size() < MAX_SKIPPED_KEPT) skipped.add(new Skip(line, reason));
        }
    }

    // ------------------------------------------------------------------ bytes to text

    static Result parse(byte[] data) {
        return parse(data, false);
    }

    /**
     * Reads the file's bytes; {@code swap}: the other way round than the file seems to be (the word first; the
     * meaning first when the first column is Persian and the second is not, see {@link Result#swapped}).
     */
    static Result parse(byte[] data, boolean swap) {
        Result r = new Result();
        if (data.length > MAX_BYTES) {
            r.error = TOO_BIG;
            return r;
        }
        String text;
        if (startsWith(data, 0xEF, 0xBB, 0xBF)) {
            text = decode(data, 3, StandardCharsets.UTF_8);
        } else if (startsWith(data, 0xFF, 0xFE)) {
            text = decode(data, 2, StandardCharsets.UTF_16LE);
        } else if (startsWith(data, 0xFE, 0xFF)) {
            text = decode(data, 2, StandardCharsets.UTF_16BE);
        } else {
            // a zero byte never stands in UTF-8 text: a picture, a spreadsheet's .xlsx, or UTF-16 without a mark
            for (byte b : data) {
                if (b == 0) {
                    r.error = NOT_TEXT;
                    return r;
                }
            }
            text = decode(data, 0, StandardCharsets.UTF_8);
        }
        if (text == null) {
            r.error = ENCODING;
            return r;
        }
        if (!looksLikeText(text)) {
            r.error = NOT_TEXT;
            return r;
        }
        return parse(text, swap);
    }

    private static boolean startsWith(byte[] d, int... mark) {
        if (d.length < mark.length) return false;
        for (int i = 0; i < mark.length; i++) if ((d[i] & 0xFF) != mark[i]) return false;
        return true;
    }

    /** Strict decoding: null on any malformed byte, so no word is saved with broken letters. */
    private static String decode(byte[] d, int from, java.nio.charset.Charset cs) {
        try {
            return cs.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(d, from, d.length - from)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /** Control characters other than tab and line breaks: a binary file that happens to decode. */
    private static boolean looksLikeText(String t) {
        int bad = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c < 0x20 && c != '\t' && c != '\n' && c != '\r' && c != '\f') bad++;
        }
        return bad <= t.length() / 100;
    }

    // ------------------------------------------------------------------ text to rows

    static Result parse(String text) {
        return parse(text, false);
    }

    static Result parse(String text, boolean swap) {
        Result r = new Result();
        if (text == null) return r;
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        boolean html = true;
        Character chosen = null;
        // Anki's "Notes in plain text" can put the note's id, type and deck in their own columns first
        Set<Integer> notData = new HashSet<>();
        int tagColumn = -1;
        // Anki's header lines come first ("#separator:tab", "#html:false", ...); they also say how to read
        for (String line : text.split("\r\n|\r|\n", 50)) {
            if (line.trim().isEmpty()) continue;
            if (!line.startsWith("#")) break;              // the header lines end at the first word
            String l = line.substring(1).trim();
            int colon = l.indexOf(':');
            if (colon < 0) continue;
            String key = l.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = l.substring(colon + 1).trim();
            if (key.equals("separator")) chosen = separatorNamed(value);
            else if (key.equals("html")) html = !value.equalsIgnoreCase("false");
            else if (key.endsWith(" column")) {
                int col;
                try {
                    col = Integer.parseInt(value) - 1;
                } catch (NumberFormatException e) {
                    continue;
                }
                if (col < 0 || col > 50) continue;
                if (key.equals("tags column")) tagColumn = col;
                notData.add(col);
            }
        }
        r.separator = chosen != null ? chosen : guessSeparator(text);
        // the word, the meaning and the tag: the first columns that are none of Anki's own
        int[] use = new int[3];
        for (int k = 0, col = 0; k < 3; col++) if (!notData.contains(col)) use[k++] = col;
        // der ; Hund ; سگ or Hund ; der ; سگ: the article has a column of its own
        int article = articleColumn(text, r.separator, use);
        if (article >= 0) {
            use = article == use[0] ? new int[]{use[1], use[2], next(use[2], notData)} : new int[]{use[0], use[2], next(use[2], notData)};
        }
        if (tagColumn >= 0) use[2] = tagColumn;
        r.swapped = persianFirst(text, r.separator, use);
        final boolean asked = swap;
        swap = asked != r.swapped;

        Set<String> seen = new HashSet<>();
        Reader in = new Reader(text, r.separator);
        boolean first = true;
        List<String> cells;
        while ((cells = in.next()) != null) {
            int line = in.startLine;
            if (in.blank) continue;
            // header and comment lines come before the words; later, "#hashtag" is a word
            if (first && !in.quotedFirst && cells.get(0).startsWith("#")) continue;
            if (first) {
                first = false;
                if (isHeader(cell(cells, use[0]), cell(cells, use[1]))
                        || article >= 0 && !cell(cells, article).trim().isEmpty() && !isArticle(cell(cells, article))) continue;
            }
            if (r.rows.size() >= MAX_ROWS) {
                r.truncated = true;
                break;
            }
            String a = cell(cells, use[0]), b = cell(cells, use[1]);
            String tag = cell(cells, use[2]).trim();
            Lang lang = null;
            String folder = null;
            boolean withArticle = false;                // the export put the article before the noun
            Matcher old = OLD_TAG.matcher(tag);
            if (old.matches() && Lang.of(old.group(1)) != null) {
                // our export before 1.77, its tag cell as written ("trilingo de Folder_Name")
                lang = Lang.of(old.group(1));
                folder = old.group(2) == null ? "" : old.group(2).replace('_', ' ');
            } else {
                // since 1.77: "trilingo::de" and "trilingo::folder::Folder_Name", in any order among other tags
                String f = "";
                for (String k : tag.split("\\s+")) {
                    String low = k.toLowerCase(Locale.ROOT);
                    if (low.equals("trilingo::article")) withArticle = true;
                    if (low.startsWith("trilingo::folder::") && k.length() > 18) f = k.substring(18).replace('_', ' ');
                    else if (low.startsWith("trilingo::") && k.length() == 12 && Lang.of(k.substring(10)) != null) {
                        lang = Lang.of(k.substring(10));
                    }
                }
                if (lang != null) folder = f;
            }
            if (html) {
                a = stripHtml(a);
                b = stripHtml(b);
            } else {
                a = noSound(a);
                b = noSound(b);
            }
            boolean own = lang != null;
            // our export's ";" stands for a line break of the meaning (after the entities: "&amp;" has one too); one with
            // a space after it is the sentence's own ("It is late; let's go.")
            if (own) b = b.replaceAll(";(?! )", "\n");
            // swapped, the word column is the meaning's language: the tag's language does not fit it
            if (swap) lang = null;
            String word = oneLine(swap ? b : a);
            if (own && withArticle && word.matches("(der|die|das) \\S.*")) word = word.substring(4);
            String meaning = lines(swap ? a : b);
            if (article >= 0 && !word.isEmpty()) {
                String art = cell(cells, article).trim().toLowerCase(Locale.ROOT);
                if (art.matches("der|die|das") && word.indexOf(' ') < 0) word = art + " " + word;
            }
            if (word.isEmpty()) {
                r.skip(line, EMPTY);
                continue;
            }
            if (meaning.isEmpty() && !own) {               // our own export may have words still without one
                r.skip(line, NO_MEANING);
                continue;
            }
            // a word saved in Trilingo comes back even when longer than a list's word (the notebook allows it)
            int maxWord = own ? Text.MAX_LEN : MAX_WORD, maxMeaning = own ? MAX_OWN_MEANING : MAX_MEANING;
            if (word.length() > maxWord) {
                r.skip(line, TOO_LONG);
                continue;
            }
            boolean cut = meaning.length() > maxMeaning;
            if (cut) meaning = shorten(meaning, maxMeaning);
            // a word without a language may be German: "essen" and "Essen" are both kept
            String key = (lang == null ? "" : lang.code) + "|" + SameLetters.key(lang == null ? Lang.DE : lang, word);
            if (!seen.add(key)) {
                r.skip(line, DUPLICATE);
                continue;
            }
            if (cut) r.shortened++;
            Row row = new Row(word, meaning, tag, lang, folder, line);
            if (own && tagColumn >= 0) {
                row.example = oneLine(cell(cells, tagColumn + 1));
                row.exampleTr = row.example.isEmpty() ? "" : oneLine(cell(cells, tagColumn + 2));
            }
            r.rows.add(row);
        }
        return r;
    }

    /** A long meaning up to {@code max} letters: its first senses whole, then "…". */
    static String shorten(String meaning, int max) {
        String m = meaning.substring(0, max - 2);
        int at = -1;
        for (char c : new char[]{'\n', ';', ',', '،', '؛', ' '}) {
            at = m.lastIndexOf(c);
            if (at > max / 2) break;
        }
        return (at > 0 ? m.substring(0, at) : m).trim() + " …";
    }

    private static int next(int col, Set<Integer> notData) {
        do col++; while (notData.contains(col));
        return col;
    }

    private static final Set<String> ARTICLES = new HashSet<>(java.util.Arrays.asList(
            "der", "die", "das", "der/die", "die/der", "der/das", "das/der", "die/das", "das/die", "-", "–"));

    private static boolean isArticle(String cell) {
        return ARTICLES.contains(cell.trim().toLowerCase(Locale.ROOT).replace(" ", ""));
    }

    /** How many of the first rows are looked at to see how the columns lie. */
    private static final int LOOK = 60;

    /** The first rows with something in them, after Anki's header lines. */
    private static List<List<String>> firstRows(String text, char sep) {
        List<List<String>> out = new ArrayList<>();
        Reader in = new Reader(text, sep);
        List<String> cells;
        while (out.size() < LOOK && (cells = in.next()) != null) {
            if (in.blank || out.isEmpty() && !in.quotedFirst && cells.get(0).startsWith("#")) continue;
            out.add(cells);
        }
        return out;
    }

    /**
     * The column (the first or the second of the data) that holds only der, die, das, in a file with three columns or
     * more, or -1. Words without an article (verbs) may leave it empty, and the first line may name the columns.
     */
    private static int articleColumn(String text, char sep, int[] use) {
        List<List<String>> rows = firstRows(text, sep);
        for (int k = 0; k < 2; k++) {
            int have = 0, articles = 0, whole = 0;
            for (int i = 0; i < rows.size(); i++) {
                String c = cell(rows.get(i), use[k]).trim();
                if (!cell(rows.get(i), use[2]).trim().isEmpty()) whole++;
                if (c.isEmpty() || i == 0 && rows.size() > 1 && !isArticle(c)) continue;
                have++;
                if (isArticle(c)) articles++;
            }
            if (articles > 0 && articles == have && whole * 2 >= rows.size()) return use[k];
        }
        return -1;
    }

    /**
     * Whether the meaning comes first: nearly every first cell has Persian letters and the second has none. Not a
     * file of our own export, whose tag says the language of its first column.
     */
    private static boolean persianFirst(String text, char sep, int[] use) {
        int rows = 0, turned = 0;
        for (List<String> cells : firstRows(text, sep)) {
            String a = cell(cells, use[0]), b = cell(cells, use[1]);
            if (cell(cells, use[2]).toLowerCase(Locale.ROOT).startsWith("trilingo")) return false;
            if (a.trim().isEmpty() || b.trim().isEmpty() || isHeader(a, b)) continue;
            rows++;
            if (Text.hasPersian(a) && !Text.hasPersian(b)) turned++;
        }
        return rows > 0 && turned * 5 >= rows * 4;
    }

    /** The longest quoted cell looked for; a quote that does not close within it is text. */
    private static final int MAX_QUOTED = 10000;

    /**
     * True when the quote at {@code open} is closed like a cell's quote: by a quote (not a doubled "") that is
     * followed, after spaces, by the separator, a line break or the end. Else the quote is text ("Hallo, a typo
     * or 5" Bildschirm), and does not swallow the lines after it. {@code sep} '\n': any of tab, ; and , (the
     * separator is not known yet).
     */
    static boolean closes(String s, int open, char sep) {
        int n = s.length(), end = Math.min(n, open + MAX_QUOTED);
        for (int j = open + 1; j < end; j++) {
            if (s.charAt(j) != '"') continue;
            if (j + 1 < n && s.charAt(j + 1) == '"') {
                j++;
                continue;
            }
            int k = j + 1;
            while (k < n && s.charAt(k) == ' ') k++;
            if (k >= n) return true;
            char c = s.charAt(k);
            return c == '\n' || c == '\r' || c == sep || (sep == '\n' && (c == '\t' || c == ';' || c == ','));
        }
        return false;
    }

    private static final Pattern OLD_TAG = Pattern.compile("trilingo ([a-z]{2})(?: (\\S+))?");

    private static String cell(List<String> cells, int i) {
        return i < cells.size() ? cells.get(i) : "";
    }

    private static Character separatorNamed(String v) {
        switch (v.toLowerCase(Locale.ROOT)) {
            case "tab": return '\t';
            case "comma": return ',';
            case "semicolon": return ';';
            case "space": return ' ';
            case "pipe": return '|';
            case "colon": return ':';
            default: return v.length() == 1 ? v.charAt(0) : null;
        }
    }

    /**
     * The separator found (outside quotes) on the most of the first lines; on a tie, tab before ";" before
     * ",", because a meaning often holds commas ("to go, to walk") and rarely a tab.
     */
    static char guessSeparator(String text) {
        char[] options = {'\t', ';', ','};
        int[] lines = new int[options.length];
        int looked = 0;
        int i = 0, n = text.length();
        while (i < n && looked < 20) {
            boolean[] found = new boolean[options.length];
            boolean quoted = false, any = false, comment = false;
            int start = i;
            char before = '\n';                       // the last character outside spaces, before this one
            for (; i < n; i++) {
                char c = text.charAt(i);
                // as the reader: a quote opens a cell only at its start (5" Bildschirm is text); "" inside stays
                if (c == '"') {
                    if (quoted) {
                        if (i + 1 < n && text.charAt(i + 1) == '"') i++;
                        else quoted = false;
                        continue;
                    } else if ((before == '\n' || before == '\t' || before == ';' || before == ',') && closes(text, i, '\n')) {
                        quoted = true;
                        continue;
                    }
                }
                if (c != ' ') before = c;
                if (!quoted && (c == '\n' || c == '\r')) break;
                if (i == start && c == '#') comment = true;
                if (!Character.isWhitespace(c)) any = true;
                if (!quoted) for (int k = 0; k < options.length; k++) if (c == options[k]) found[k] = true;
            }
            while (i < n && (text.charAt(i) == '\n' || text.charAt(i) == '\r')) i++;
            if (!any || comment) continue;
            looked++;
            for (int k = 0; k < options.length; k++) if (found[k]) lines[k]++;
        }
        int best = 0;
        for (int k = 1; k < options.length; k++) if (lines[k] > lines[best]) best = k;
        return options[best];
    }

    private static final Set<String> WORD_HEADS = new HashSet<>(java.util.Arrays.asList(
            "front", "word", "words", "term", "vocabulary", "vocab", "wort", "wörter", "vokabel", "vokabeln", "begriff",
            "nomen", "substantiv", "noun", "واژه", "کلمه", "لغت", "واژه‌ها", "کلمات", "لغات", "اسم"));
    private static final Set<String> MEANING_HEADS = new HashSet<>(java.util.Arrays.asList(
            "back", "meaning", "translation", "definition", "bedeutung", "übersetzung", "معنی", "معنا", "ترجمه", "معنی فارسی"));

    /** The names of the three languages: two different ones are a header too ("Deutsch ; Persisch"). */
    private static final Map<String, Lang> LANGUAGES = new HashMap<>();

    static {
        for (String s : new String[]{"german", "deutsch", "آلمانی"}) LANGUAGES.put(s, Lang.DE);
        for (String s : new String[]{"english", "englisch", "انگلیسی"}) LANGUAGES.put(s, Lang.EN);
        for (String s : new String[]{"persian", "farsi", "persisch", "فارسی"}) LANGUAGES.put(s, Lang.FA);
    }

    /**
     * "Front / Back", "word; meaning", "Wort, Bedeutung", "فارسی ; آلمانی": a spreadsheet's column titles, in either
     * order, not a word. "Deutsch ; آلمانی" is a word and its meaning: one language, named twice.
     */
    private static boolean isHeader(String first, String second) {
        String a = first.trim().toLowerCase(Locale.ROOT), b = second.trim().toLowerCase(Locale.ROOT);
        Lang la = LANGUAGES.get(a), lb = LANGUAGES.get(b);
        if (la != null && lb != null) return la != lb;
        boolean wa = WORD_HEADS.contains(a) || la != null, wb = WORD_HEADS.contains(b) || lb != null;
        boolean ma = MEANING_HEADS.contains(a) || la != null, mb = MEANING_HEADS.contains(b) || lb != null;
        return wa && mb || ma && wb;
    }

    // ------------------------------------------------------------------ cells

    /** Reads one record (one line, or more when a quoted cell holds line breaks) at a time. */
    private static final class Reader {
        private final String s;
        private final char sep;
        private int i, line = 1;
        int startLine;
        boolean blank, quotedFirst;

        Reader(String s, char sep) {
            this.s = s;
            this.sep = sep;
        }

        List<String> next() {
            if (i >= s.length()) return null;
            startLine = line;
            List<String> cells = new ArrayList<>();
            StringBuilder cell = new StringBuilder();
            boolean quoted = false, atStart = true, wasQuoted = false;
            quotedFirst = false;
            int n = s.length();
            while (i < n) {
                char c = s.charAt(i++);
                if (quoted) {
                    if (c == '"') {
                        if (i < n && s.charAt(i) == '"') {
                            cell.append('"');
                            i++;
                        } else {
                            quoted = false;
                        }
                    } else {
                        if (c == '\n' || (c == '\r' && (i >= n || s.charAt(i) != '\n'))) line++;
                        if (c != '\r') cell.append(c);
                        else if (i >= n || s.charAt(i) != '\n') cell.append('\n');
                    }
                    continue;
                }
                if (c == '"' && atStart && closes(s, i - 1, sep)) {
                    quoted = true;
                    wasQuoted = true;
                    if (cells.isEmpty()) quotedFirst = true;
                    cell.setLength(0);                  // spaces before the quote do not count
                    atStart = false;
                    continue;
                }
                if (c == sep) {
                    cells.add(finish(cell, wasQuoted));
                    cell.setLength(0);
                    atStart = true;
                    wasQuoted = false;
                    continue;
                }
                if (c == '\n' || c == '\r') {
                    if (c == '\r' && i < n && s.charAt(i) == '\n') i++;
                    line++;
                    break;
                }
                if (atStart && c == ' ' && sep != ' ') {
                    cell.append(c);                     // kept for now: dropped if a quote follows
                    continue;
                }
                atStart = false;
                cell.append(c);
            }
            cells.add(finish(cell, wasQuoted));
            blank = true;
            for (String x : cells) if (!x.trim().isEmpty()) blank = false;
            return cells;
        }

        private static String finish(CharSequence cell, boolean quoted) {
            return quoted ? cell.toString() : cell.toString().trim();
        }
    }

    /** The tags Anki's editor writes; anything else in angle brackets ("man <Pl. Männer>") is text. */
    private static final Pattern TAG = Pattern.compile(
            // a tag is just its name, or has attributes (name="..."): "<a lot>" and "<b and c>" are text
            "<(/?)(b|i|u|s|em|strong|sup|sub|strike|del|ins|small|big|tt|code|br|div|p|span|font|img|li|ul|ol|hr|a)"
                    + "(?:\\s*/?|\\s+[^<>=]*=[^<>]*)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern SOUND = Pattern.compile("\\[sound:[^\\]\\n]*\\]");
    private static final Pattern ENTITY = Pattern.compile("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});");
    private static final Map<String, String> NAMED = new HashMap<>();

    static {
        NAMED.put("nbsp", " ");
        NAMED.put("amp", "&");
        NAMED.put("lt", "<");
        NAMED.put("gt", ">");
        NAMED.put("quot", "\"");
        NAMED.put("apos", "'");
        NAMED.put("zwnj", "\u200C");
        String[][] more = {{"auml", "ä"}, {"ouml", "ö"}, {"uuml", "ü"}, {"Auml", "Ä"}, {"Ouml", "Ö"}, {"Uuml", "Ü"},
                {"szlig", "ß"}, {"eacute", "é"}, {"egrave", "è"}, {"Eacute", "É"}, {"agrave", "à"}, {"aacute", "á"},
                {"ccedil", "ç"}, {"hellip", "…"}, {"ndash", "–"}, {"mdash", "—"}, {"laquo", "«"}, {"raquo", "»"},
                {"bdquo", "„"}, {"ldquo", "“"}, {"rdquo", "”"}, {"lsquo", "‘"}, {"rsquo", "’"}, {"sbquo", "‚"},
                {"middot", "·"}, {"deg", "°"}, {"euro", "€"}, {"zwj", "\u200D"}};
        for (String[] m : more) NAMED.put(m[0], m[1]);
    }

    /** Anki's simple HTML: line-break tags become line breaks, other tags go, entities become letters. */
    /** Anki's sound files ("[sound:hund.mp3]"): not text. */
    static String noSound(String s) {
        return s.indexOf('[') >= 0 ? SOUND.matcher(s).replaceAll("") : s;
    }

    static String stripHtml(String s) {
        s = noSound(s);
        if (s.indexOf('<') < 0 && s.indexOf('&') < 0) return s;
        StringBuilder b = new StringBuilder();
        Matcher m = TAG.matcher(s);
        int last = 0;
        while (m.find()) {
            b.append(s, last, m.start());
            String name = m.group(2).toLowerCase(Locale.ROOT);
            boolean closing = !m.group(1).isEmpty();
            if (name.equals("br") || (closing && (name.equals("div") || name.equals("p") || name.equals("li")))) b.append('\n');
            last = m.end();
        }
        b.append(s.substring(last));
        String t = b.toString();
        Matcher e = ENTITY.matcher(t);
        StringBuilder out = new StringBuilder();
        last = 0;
        while (e.find()) {
            out.append(t, last, e.start());
            String g = e.group(1), rep = null;
            try {
                if (g.startsWith("#x") || g.startsWith("#X")) rep = codePoint(Integer.parseInt(g.substring(2), 16));
                else if (g.startsWith("#")) rep = codePoint(Integer.parseInt(g.substring(1)));
                else rep = NAMED.containsKey(g) ? NAMED.get(g) : NAMED.get(g.toLowerCase(Locale.ROOT));
            } catch (NumberFormatException ignored) {
                rep = null;
            }
            out.append(rep != null ? rep : e.group());
            last = e.end();
        }
        out.append(t.substring(last));
        return out.toString();
    }

    private static String codePoint(int c) {
        if (c <= 0 || c > 0x10FFFF || (c >= 0xD800 && c <= 0xDFFF) || (c < 0x20 && c != '\t' && c != '\n')) return null;
        return new String(Character.toChars(c));
    }

    /** A word: one line, spaces collapsed ("der Hund" stays as written). */
    private static String oneLine(String s) {
        return s.replaceAll("[\\s\\u00A0]+", " ").trim();
    }

    /** A meaning: its lines kept (the back of a card may have several), each cleaned, empty ones dropped. */
    private static String lines(String s) {
        StringBuilder b = new StringBuilder();
        for (String l : s.split("\n")) {
            String c = oneLine(l);
            if (c.isEmpty()) continue;
            if (b.length() > 0) b.append('\n');
            b.append(c);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ into the notebook

    /**
     * How many of the rows will not be added: already saved (in their own language, or in {@code lang}), or the
     * same word as an earlier row once {@code lang} is known ("Hund" tagged German and "Hund" untagged).
     */
    static int alreadySaved(List<Row> rows, Notebook nb, Lang lang) {
        int n = 0;
        Set<String> seen = new HashSet<>(), nouns = new HashSet<>();
        for (Row r : rows) {
            Lang l = r.lang != null ? r.lang : lang;
            String key = Notebook.Card.key(l, r.word), w = Text.clean(r.word);
            boolean twice = !seen.add(key);
            // (das Schwimmen is not the card of schwimmen)
            if (!twice && !w.isEmpty() && Character.isUpperCase(w.charAt(0))) nouns.add(key);
            for (String other : l == Lang.DE ? spellings(r.word) : new String[0])
                twice |= (other.indexOf(' ') < 0 ? nouns : seen).contains(Notebook.Card.key(l, other));
            if (twice || nb.isSaved(l, r.word)) n++;
        }
        return n;
    }

    /** A German noun without its article, or with each of them: the spellings {@link Notebook#get} takes for one. */
    private static String[] spellings(String word) {
        String w = Text.clean(word);
        boolean article = w.matches("(?i)(der|die|das) \\S+");
        String bare = article ? w.substring(4) : w;
        if (bare.isEmpty() || bare.indexOf(' ') >= 0 || !Character.isUpperCase(bare.charAt(0))) return new String[0];
        return article ? new String[]{bare} : new String[]{"der " + bare, "die " + bare, "das " + bare};
    }

    /**
     * Saves the rows: each in its own language and folder when the file names them, else in {@code lang} and
     * {@code folder}. Words already saved are left as they are (never overwritten). Returns how many were added.
     */
    static int importInto(Notebook nb, List<Row> rows, Lang lang, String folder, long now) {
        return importAll(nb, rows, lang, folder, now).cards.size();
    }

    /** What an import did: the words it saved and the folders it made (for {@link #undo}). */
    static final class Done {
        final List<Notebook.Card> cards = new ArrayList<>();
        final List<String> folders = new ArrayList<>();
        /** The words that had a card before (looked up and reviewed, not saved): its spelling, meaning, example. */
        final Map<Notebook.Card, String[]> before = new java.util.IdentityHashMap<>();
    }

    /**
     * Takes back an import (a wrong file): its words are no saved words any more, and a folder it made goes too
     * when it is empty again. Words saved before it stay, wherever they are.
     */
    static void undo(Notebook nb, Done d, long now) {
        for (Map.Entry<Notebook.Card, String[]> e : d.before.entrySet()) {
            Notebook.Card c = e.getKey();
            String[] was = e.getValue();
            if (!c.key().equals(Notebook.Card.key(c.lang, was[0]))) continue;
            c.word = was[0];
            c.back = was[1];
            c.example = was[2];
            c.exampleTr = was[3];
        }
        nb.removeAll(d.cards, now);
        for (String f : d.folders) if (nb.folders().contains(f) && nb.count(f) == 0) nb.deleteFolder(f);
    }

    /** As {@link #importInto}, with what is needed to undo it. */
    static Done importAll(Notebook nb, List<Row> rows, Lang lang, String folder, long now) {
        // one save per language and folder, in the file's order
        Map<String, List<Row>> groups = new LinkedHashMap<>();
        Map<String, Lang> langs = new HashMap<>();
        Map<String, String> folders = new HashMap<>();
        // the file's folders by name in any case: "tiere" and "Tiere" become one, as addFolder would have it
        Map<String, String> named = new HashMap<>();
        for (Row r : rows) {
            Lang l = r.lang != null ? r.lang : lang;
            String f = folder;
            if (r.folder != null) {
                String found = existingFolder(nb, r.folder);
                f = named.computeIfAbsent(found.replace(' ', '_').toLowerCase(Locale.ROOT), k -> found);
            }
            String g = l.code + "\u0000" + f;
            groups.computeIfAbsent(g, k -> new ArrayList<>()).add(r);
            langs.put(g, l);
            folders.put(g, f);
        }
        Done done = new Done();
        Set<String> before = new HashSet<>(nb.folders());
        long t = now;
        for (Map.Entry<String, List<Row>> e : groups.entrySet()) {
            List<String> words = new ArrayList<>();
            Map<String, String> backs = new HashMap<>();
            final Lang l = langs.get(e.getKey());
            Map<String, Row> fresh = new LinkedHashMap<>();        // the words this import saves, once each
            for (Row r : e.getValue()) {
                words.add(r.word);
                backs.putIfAbsent(SameLetters.key(l, r.word), r.meaning);
                if (nb.isSaved(l, r.word)) continue;
                fresh.putIfAbsent(SameLetters.key(l, r.word), r);
                Notebook.Card c = nb.get(l, r.word);
                if (c != null) done.before.putIfAbsent(c, new String[]{c.word, c.back, c.example, c.exampleTr});
            }
            nb.saveAll(l, words, w -> backs.getOrDefault(SameLetters.key(l, w), ""), folders.get(e.getKey()), t, false);
            Set<String> counted = new HashSet<>();
            for (Row r : fresh.values()) {
                Notebook.Card c = nb.get(l, r.word);
                if (c == null || !c.saved || !counted.add(c.key())) continue;
                done.cards.add(c);
                if (!r.example.isEmpty() && c.example.isEmpty()) {
                    c.example = r.example;
                    c.exampleTr = r.exampleTr;
                }
            }
            t -= words.size();                         // keeps the file's order among "newest first"
        }
        nb.save();                                     // one write for the whole file
        for (String f : nb.folders()) if (!before.contains(f)) done.folders.add(f);
        return done;
    }

    /** "Tiere Haus" from a tag: the folder "Tiere_Haus" if there is one (the tag cannot tell _ from a space). */
    private static String existingFolder(Notebook nb, String f) {
        String tagged = f.replace(' ', '_');
        for (String g : nb.folders()) if (g.replace(' ', '_').equalsIgnoreCase(tagged)) return g;
        return Text.clean(f);
    }
}
