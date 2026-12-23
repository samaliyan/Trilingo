package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Text helpers: cleaning the input and guessing its language. Pure Java. */
final class Text {
    private Text() { }

    /** Longest text sent for translation (the free services refuse much longer texts). */
    static final int MAX_LEN = 450;

    /**
     * Trimmed, inner spaces collapsed (line breaks kept as single spaces); not cut. Marks nobody sees, which come
     * along when text is copied from a chat or a PDF (direction marks, soft hyphens, a byte order mark), are left
     * out, and a letter written as letter + dots is one letter (u + ¨ → ü): else the word is not known.
     */
    static String collapse(String s) {
        if (s == null) return "";
        if (tidy(s)) return s;                           // most words: no pattern made for each of thousands of cards
        StringBuilder b = new StringBuilder(s.length());
        boolean parts = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (unseen(c)) continue;
            parts |= combining(c);
            b.append(c);
        }
        String t = b.toString();
        if (parts) t = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFC);
        // Java's \s does not match the Persian half-space (ZWNJ), so it is kept.
        return t.replaceAll("[\\s\\u00A0]+", " ").trim();
    }

    /** A mark without a shape: soft hyphen, zero-width space, direction marks, byte order mark. Not the half-space. */
    static boolean unseen(char c) {
        return c == 0xAD || c >= 0x200B && (c == 0x200B || c == 0x200E || c == 0x200F || c >= 0x202A && c <= 0x202E
                || c == 0x2060 || c >= 0x2066 && c <= 0x2069 || c == 0xFEFF);
    }

    /** Dots and accents written after their letter (ü as u + ¨; the madda of آ after its alef). */
    private static boolean combining(char c) {
        return c >= 0x0300 && c <= 0x036F || c == 0x0653;
    }

    /** No white space but single spaces between other letters: {@link #collapse} would change nothing. */
    private static boolean tidy(String s) {
        char before = ' ';
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < ' ' || c == 0xA0 || c == ' ' && before == ' ' || unseen(c) || combining(c)) return false;
            before = c;
        }
        return before != ' ' || s.isEmpty();
    }

    /** True when {@link #clean} cuts the text: it is longer than one lookup takes. */
    static boolean tooLong(String s) {
        return collapse(s).length() > MAX_LEN;
    }

    /**
     * Longest text handed on to the reader from Translate: it goes in an intent, which a phone refuses past
     * about half a megabyte (100,000 characters are about 200 kB).
     */
    static final int READER_MAX = 100_000;

    /** A long text for the reader: its lines kept (one kind of line break), trimmed, at most {@link #READER_MAX}. */
    static String forReader(String s) {
        if (s == null) return "";
        String t = s.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (t.length() <= READER_MAX) return t;
        int end = READER_MAX;
        // do not cut a surrogate pair in half
        if (Character.isHighSurrogate(t.charAt(end - 1))) end--;
        return t.substring(0, end);
    }

    /** Trimmed, inner spaces collapsed (line breaks kept as single spaces), cut to {@link #MAX_LEN}. */
    static String clean(String s) {
        String t = collapse(s);
        if (t.length() > MAX_LEN) {
            t = t.substring(0, MAX_LEN);
            // do not cut a surrogate pair in half
            if (Character.isHighSurrogate(t.charAt(t.length() - 1))) t = t.substring(0, t.length() - 1);
            t = t.trim();
        }
        return t;
    }

    /** Comparison key: cleaned, lower case, Arabic letter forms unified with Persian ones. */
    static String key(String s) {
        return unifyPersian(clean(s)).toLowerCase(Locale.ROOT);
    }

    /** Arabic ي/ك (often typed by Arabic keyboards) → Persian ی/ک. */
    static String unifyPersian(String s) {
        return s.replace((char) 0x064A, (char) 0x06CC).replace((char) 0x0649, (char) 0x06CC).replace((char) 0x0643, (char) 0x06A9);
    }

    static boolean hasPersian(String s) {
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if ((c >= 0x0600 && c <= 0x06FF) || (c >= 0xFB50 && c <= 0xFDFF) || (c >= 0xFE70 && c <= 0xFEFF)) return true;
        }
        return false;
    }

    private static boolean persianLetter(char c) {
        return c >= 0x0600 && (c <= 0x06FF || c >= 0xFB50 && c <= 0xFDFF || c >= 0xFE70 && c <= 0xFEFE) && Character.isLetter(c);
    }

    /**
     * Whether the text as a whole is Persian: not one with fewer Persian than Latin letters (Ich heiße علی; Was
     * heißt خانه auf Deutsch?), nor one with only a Persian comma, question mark or digit (Wie geht es dir؟).
     */
    static boolean persian(String s) {
        int fa = 0, latin = 0;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (persianLetter(c)) fa++;
            else if (Character.isLetter(c)) latin++;
        }
        return fa > 0 && fa >= latin;
    }

    /**
     * The chosen language of the text, or null when the text is written in the other script (a Persian word typed
     * while the chip still says German): its language is found by itself then.
     */
    static Lang fitting(Lang chosen, String text) {
        if (chosen == null || text == null || !hasLetter(text)) return chosen;
        return persian(text) == (chosen == Lang.FA) ? chosen : null;
    }

    private static final String OUTER = ".,;:!?…\"„“”‚‘’»«›‹()[]¿¡،؛؟–—•·*'`/|_{}<>";

    /** The text without the marks around it ("Haus." → Haus, „Danke!“ → Danke); as it is when nothing else is left. */
    static String withoutMarks(String s) {
        int a = 0, b = s.length();
        while (a < b && (OUTER.indexOf(s.charAt(a)) >= 0 || s.charAt(a) == ' ')) a++;
        while (b > a && (OUTER.indexOf(s.charAt(b - 1)) >= 0 || s.charAt(b - 1) == ' ')) b--;
        return a < b ? s.substring(a, b) : s;
    }

    /** True if the text has at least one letter (otherwise there is nothing to translate). */
    static boolean hasLetter(String s) {
        for (int k = 0; k < s.length(); k++) if (Character.isLetter(s.charAt(k))) return true;
        return false;
    }

    private static final Set<String> GERMAN_WORDS = new HashSet<>(Arrays.asList(
            "der", "die", "das", "den", "dem", "des", "und", "ist", "nicht", "ich", "du", "wir", "ihr", "sie",
            "ein", "eine", "einen", "einem", "einer", "mit", "für", "auf", "zu", "bei", "von", "nach", "aus",
            "auch", "noch", "schon", "sehr", "aber", "oder", "wenn", "dass", "kein", "keine", "mein", "dein",
            "sind", "bin", "bist", "hat", "haben", "habe", "wird", "werden", "kann", "können", "muss", "müssen",
            "wie", "was", "wo", "wer", "warum", "heute", "morgen", "gut", "danke", "bitte", "ja", "nein",
            "guten", "tag", "ohne", "über", "unter", "zwischen", "gegen", "durch", "immer", "jetzt", "hier"));

    private static final Set<String> ENGLISH_WORDS = new HashSet<>(Arrays.asList(
            "the", "and", "is", "are", "of", "to", "you", "it", "that", "this", "with", "for", "on", "be",
            "have", "has", "not", "what", "where", "who", "why", "how", "my", "your", "we", "they", "he",
            "she", "will", "would", "can", "could", "should", "from", "at", "by", "or", "if", "there"));

    /**
     * Guess between English and German for Latin text, used only when the service cannot tell
     * (or for the backup service, which needs the language). Ties go to English.
     */
    static Lang guessLatin(String s) {
        String t = s.toLowerCase(Locale.ROOT);
        int de = 0, en = 0;
        for (int k = 0; k < t.length(); k++) {
            char c = t.charAt(k);
            if (c == 'ä' || c == 'ö' || c == 'ü' || c == 'ß') de += 2;
        }
        for (String w : t.split("[^\\p{L}]+")) {
            if (w.isEmpty()) continue;
            if (GERMAN_WORDS.contains(w)) de++;
            if (ENGLISH_WORDS.contains(w)) en++;
            if (w.length() > 5 && (w.endsWith("ung") || w.endsWith("keit") || w.endsWith("heit") || w.endsWith("schaft")
                    || w.endsWith("lich") || w.endsWith("chen"))) de++;
            if (w.contains("sch") || (w.startsWith("ge") && w.endsWith("t") && w.length() > 5)) de++;
            if (w.endsWith("ing") || w.endsWith("tion") || w.endsWith("ly") || w.contains("th")) en++;
        }
        return de > en ? Lang.DE : Lang.EN;
    }

    /** Decodes the few HTML entities some services put in their answers. */
    static String unescapeHtml(String s) {
        if (s == null || s.indexOf('&') < 0) return s;
        StringBuilder b = new StringBuilder(s.length());
        int k = 0;
        while (k < s.length()) {
            char c = s.charAt(k);
            int semi = c == '&' ? s.indexOf(';', k) : -1;
            if (semi > k && semi - k <= 8) {
                String e = s.substring(k + 1, semi);
                String r = null;
                switch (e) {
                    case "amp": r = "&"; break;
                    case "quot": r = "\""; break;
                    case "apos": r = "'"; break;
                    case "lt": r = "<"; break;
                    case "gt": r = ">"; break;
                    case "nbsp": r = " "; break;
                    default:
                        try {
                            if (e.startsWith("#x") || e.startsWith("#X")) r = new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
                            else if (e.startsWith("#")) r = new String(Character.toChars(Integer.parseInt(e.substring(1))));
                        } catch (IllegalArgumentException ignored) {
                            r = null;
                        }
                }
                if (r != null) {
                    b.append(r);
                    k = semi + 1;
                    continue;
                }
            }
            b.append(c);
            k++;
        }
        return b.toString();
    }

    /** What text from another app's text menu or Share is: a text one lookup takes, a longer one, a link. */
    static final int MENU_SHORT = 0, MENU_LONG = 1, MENU_LINK = 2;

    /**
     * A link ({@link #MENU_LINK}: see {@link #menuLink}), a word, a sentence or a few that one lookup takes whole
     * ({@link #MENU_SHORT}: the small window, whose reader stays in their app), or a longer text ({@link #MENU_LONG}).
     */
    static int menuKind(String text) {
        if (menuLink(text) != null) return MENU_LINK;
        return tooLong(joined(text)) ? MENU_LONG : MENU_SHORT;
    }

    /**
     * A text of several lines as one: a word a PDF or a narrow column broke with a hyphen at the line's end is one
     * word again ("die Woh-" "nung"), else a space stands for the line's end.
     */
    static String joined(String raw) {
        if (raw == null) return "";
        if (raw.indexOf('\n') < 0 && raw.indexOf('\r') < 0) return raw;
        java.util.List<String> lines = Arrays.asList(raw.split("\r\n|\r|\n"));
        return ScanSentence.flow(lines, java.util.Collections.nCopies(lines.size(), 0)).text;
    }

    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile("(?i)https?://\\S+");

    /**
     * The page a shared text is about: a link alone, or one link at the start or end of a short text, as apps
     * share a page ("Title https://…", "Title\nhttps://…"); null for no link, two links, or a link inside a
     * longer text (a paragraph that mentions one is a text to translate).
     */
    static String menuLink(String text) {
        String t = collapse(text == null ? "" : text);
        java.util.regex.Matcher m = LINK.matcher(t);
        if (!m.find()) return null;
        int a = m.start(), b = m.end();
        if (m.find()) return null;
        if (a != 0 && b != t.length()) return null;
        String rest = (t.substring(0, a) + " " + t.substring(b)).trim();
        if (rest.length() > 120 || !rest.isEmpty() && rest.split(" ").length > 15) return null;
        // without the marks the text closes it with: "(https://…)", "Read: https://….", "«https://…»"; a
        // bracket the link opened itself stays ("…/wiki/Berlin_(Begriffsklärung)")
        String link = t.substring(a, b);
        while (link.length() > 0) {
            char last = link.charAt(link.length() - 1);
            boolean closes = ".,;:!?\"'»”’>".indexOf(last) >= 0
                    || last == ')' && count(link, '(') < count(link, ')')
                    || last == ']' && count(link, '[') < count(link, ']');
            if (!closes) break;
            link = link.substring(0, link.length() - 1);
        }
        return LINK.matcher(link).matches() ? link : null;
    }

    /** A text without its links, for one that has words beside the link ({@link #menuLink}): "Mehr Infos: https://…" is "Mehr Infos:". */
    static String withoutLinks(String text) {
        return collapse(LINK.matcher(text == null ? "" : text).replaceAll(" ")).replaceAll("[\\s(\\[<«\"„“]+$", "");
    }

    private static int count(String s, char ch) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == ch) n++;
        return n;
    }
}
