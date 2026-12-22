package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the check of a text needs around LanguageTool's answer: British or American English, whether a finding of
 * the service and one of the app are about the same place, what is left of the findings after a correction, and
 * whether the text is in another language than the one chosen. Pure Java (tested).
 */
final class OnlineCheck {
    private OnlineCheck() {
    }

    /** Whether the service was reached but did not check (too many requests, an error of its own): not "offline". */
    static boolean busy(Throwable e) {
        return e != null && e.getMessage() != null && e.getMessage().matches("HTTP \\d{3}");
    }

    // ------------------------------------------------------------------ British and American

    /** colour, color; labour, but not laboratory: the whole word with its ending. */
    private static final Pattern OUR = Pattern.compile("(?:(?:dis)?col|(?:dis)?hon|lab|hum|flav|rum|harb|od|(?:dis)?fav|(?:mis)?behavi|neighb|sav|arm|endeav|vap|tum|cand"
            + "|clam|parl|splend|vig|savi|ard|ranc)(o|ou)r(?:s|ed|ing|ings|ful|fully|less|ite|ites|able|ably|itism|al|hood|hoods|ly|y|er|ers)?");
    /** travelled, traveled. */
    private static final Pattern DOUBLE = Pattern.compile("(?:travel|cancel|model|label|fuel|signal|level|quarrel|dial|total|counsel|jewel|marvel|equal|pedal|tunnel|channel|shovel|panel)"
            + "(l?)(?:ed|ing|er|ers|or|ors|ous|ously)");
    /** realise: British only; realize is written on both sides. Not advise, exercise, surprise (never with z). */
    private static final Pattern ISE = Pattern.compile("(?:un|re|dis)?(?:real|organ|recogn|apolog|memor|special|critic|summar|emphas|modern|social|normal|final|custom|minim|maxim|optim|categor"
            + "|priorit|util|civil|colon|global|industrial|privat|symbol|sympath|visual|central|computer|author|character|capital|stabil|standard|synchron|harmon|legal|mobil|personal"
            + "|popular|public|hospital|general|familiar|econom|item|material|neutral|patron|penal|pressur|revolution|subsid|steril|terror|vandal|victim|hypnot|energ|motor|digit|fertil)"
            + "is(?:e|es|ed|er|ers|ing|ation|ations|ational)");
    /** British, American; with the endings -s, -d, -ing where they are only added. */
    private static final String[][] PAIRS = {
            {"centre", "center"}, {"theatre", "theater"}, {"litre", "liter"}, {"kilometre", "kilometer"}, {"centimetre", "centimeter"}, {"millimetre", "millimeter"}, {"fibre", "fiber"},
            {"calibre", "caliber"}, {"sombre", "somber"}, {"spectre", "specter"}, {"meagre", "meager"}, {"manoeuvre", "maneuver"}, {"lustre", "luster"},
            {"defence", "defense"}, {"offence", "offense"}, {"pretence", "pretense"}, {"licence", ""}, {"practise", ""}, {"practised", ""}, {"practising", ""},
            {"analyse", "analyze"}, {"analysed", "analyzed"}, {"analysing", "analyzing"}, {"paralyse", "paralyze"}, {"paralysed", "paralyzed"}, {"catalyse", "catalyze"},
            {"catalogue", "catalog"}, {"analogue", "analog"}, {"grey", "gray"}, {"greyish", "grayish"}, {"tyre", ""}, {"mum", "mom"}, {"mummy", "mommy"}, {"maths", "math"},
            {"pyjamas", "pajamas"}, {"sceptical", "skeptical"}, {"sceptic", "skeptic"}, {"moustache", "mustache"}, {"cosy", "cozy"}, {"cosier", "cozier"}, {"aeroplane", "airplane"},
            {"jewellery", "jewelry"}, {"aluminium", "aluminum"}, {"programme", ""}, {"cheque", ""}, {"plough", "plow"}, {"mould", "mold"}, {"mouldy", "moldy"}, {"kerb", ""}, {"storey", ""},
            {"fulfil", "fulfill"}, {"fulfilment", "fulfillment"}, {"enrol", "enroll"}, {"enrolment", "enrollment"}, {"skilful", "skillful"}, {"skilfully", "skillfully"},
            {"wilful", "willful"}, {"instalment", "installment"}, {"woollen", "woolen"}, {"learnt", ""}, {"spelt", ""}, {"dreamt", ""}, {"leapt", ""}, {"whilst", ""}, {"ageing", "aging"},
            {"anaemia", "anemia"}, {"paediatric", "pediatric"}, {"paediatrician", "pediatrician"}, {"encyclopaedia", "encyclopedia"}, {"foetus", "fetus"}, {"diarrhoea", "diarrhea"},
            {"orthopaedic", "orthopedic"}, {"judgement", ""}, {"", "gotten"}, {"", "sidewalk"}, {"draught", ""}, {"draughty", "drafty"}, {"axe", "ax"},
    };

    /** 1: this word is written so in British English only, -1: in American English only, 0: in both, or no known pair. */
    static int side(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        Matcher m = OUR.matcher(w);
        if (m.matches()) return m.group(1).equals("ou") ? 1 : -1;
        m = DOUBLE.matcher(w);
        if (m.matches()) return m.group(1).equals("l") ? 1 : -1;
        if (ISE.matcher(w).matches()) return 1;
        String one = w.endsWith("s") ? w.substring(0, w.length() - 1) : w;
        for (String[] p : PAIRS)
            for (int k = 0; k < 2; k++) if (!p[k].isEmpty() && (p[k].equals(w) || p[k].equals(one))) return k == 0 ? 1 : -1;
        return 0;
    }

    /** British words minus American ones in the text, and whether it has both ({British, American}). */
    private static int[] sides(String text) {
        int[] n = new int[2];
        for (String w : text.split("[^A-Za-z]+")) {
            int s = w.isEmpty() ? 0 : side(w);
            if (s > 0) n[0]++;
            if (s < 0) n[1]++;
        }
        return n;
    }

    /**
     * LanguageTool's code for the language of {@code text}. English as the text itself writes it: American when it
     * has more American spellings (My favorite color), else British, as the app's own texts are.
     */
    static String code(String text, Lang lang) {
        if (lang != Lang.EN) return lang == Lang.DE ? "de-DE" : "fa";
        int[] n = sides(text);
        return n[1] > n[0] ? "en-US" : "en-GB";
    }

    /**
     * LanguageTool's findings in an English text, without those that are only the other side's spelling: neither
     * colour nor color is a mistake. Where a text mixes both, it says that instead of "misspelt".
     */
    static List<Exercises.Issue> english(String s, List<Exercises.Issue> lt) {
        int[] n = sides(s);
        List<Exercises.Issue> out = new ArrayList<>();
        for (Exercises.Issue i : lt) {
            String word = part(s, i);
            int here = side(word);
            boolean other = here != 0 && !i.replacements.isEmpty();
            for (String r : i.replacements) if (side(r) == here) other = false;            // colourr → colour, or another word's mistake
            if (other && side(i.replacements.get(0)) != -here && !spelling(i)) other = false;
            if (!other) {
                out.add(i);
                continue;
            }
            if (n[0] == 0 || n[1] == 0) continue;
            String mine = here > 0 ? "British" : "American", rest = here > 0 ? "American" : "British";
            Exercises.Issue x = new Exercises.Issue(i.offset, i.length, "„" + word + "“ is right in " + mine + " English, but other words here are " + rest + ". Use one of the two in one text.",
                    i.replacements, i.rule, "«" + word + "» املای " + (here > 0 ? "بریتانیایی" : "آمریکایی") + " و درست است، ولی کلمه‌های دیگر متن املای "
                    + (here > 0 ? "آمریکایی" : "بریتانیایی") + " دارند. در یک متن فقط یکی را به کار ببرید.");
            x.category = "STYLE";
            out.add(x);
        }
        return out;
    }

    private static String part(String s, Exercises.Issue i) {
        int a = Math.max(0, Math.min(s.length(), i.offset));
        return s.substring(a, (int) Math.max(a, Math.min(s.length(), (long) i.offset + i.length)));
    }

    /** A finding about one word's letters, not about the sentence around it. */
    static boolean spelling(Exercises.Issue i) {
        String r = i.rule.toUpperCase(Locale.ROOT);
        return r.contains("SPELL") || r.contains("MORFOLOGIK") || r.contains("HUNSPELL") || "TYPOS".equals(i.category);
    }

    // ------------------------------------------------------------------ the same place

    /**
     * Whether the service's finding {@code lt} is about what the app's own finding {@code own} already corrects:
     * then the app's reason stands alone. Only what the correction changes counts: in "Ich habe zum Hause gegagnen"
     * with habe → bin, a finding on gegagnen that the correction leaves as it is keeps its own reason.
     */
    static boolean same(String s, Exercises.Issue lt, Exercises.Issue own) {
        int a = own.offset, e = own.offset + own.length, x = lt.offset, y = lt.offset + lt.length;
        if (x >= e || a >= y) return comma(lt) && comma(own) && x <= e && a <= y;
        if (own.replacements.isEmpty()) return true;
        String was = part(s, own), to = own.replacements.get(0);
        int p = 0, q = 0, most = Math.min(was.length(), to.length());
        while (p < most && was.charAt(p) == to.charAt(p)) p++;
        while (q < most - p && was.charAt(was.length() - 1 - q) == to.charAt(to.length() - 1 - q)) q++;
        int from = a + p, until = a + was.length() - q;
        if (from >= until) return comma(lt) && comma(own) || x < from && from < y;                   // only something put in
        // whole words: Der → Das changes the word, not its last letter
        while (from > 0 && Character.isLetter(s.charAt(from - 1)) && Character.isLetter(s.charAt(from))) from--;
        while (until < s.length() && Character.isLetter(s.charAt(until)) && Character.isLetter(s.charAt(until - 1))) until++;
        return x < until && from < y;
    }

    private static boolean comma(Exercises.Issue i) {
        String r = i.rule.toUpperCase(Locale.ROOT);
        return r.contains("COMMA") || r.contains("KOMMA") || "PUNCTUATION".equals(i.category);
    }

    // ------------------------------------------------------------------ after a correction

    /** The text with the correction in place, as the screen sends it (without spaces around it). */
    static String fixed(String s, Exercises.Issue i, String r) {
        String f = Exercises.applyFix(s, s, i.offset, i.length, r);
        return f == null ? s : f.trim();
    }

    /**
     * What is left of the service's findings {@code lt} in {@code s} once {@code r} is put in for {@code fixed}, at
     * their new places, so a text with ten mistakes need not be sent ten times more. In the corrected sentence only
     * misspelt words stay: its other findings may have been about the word that has just changed.
     */
    static List<Exercises.Issue> left(String s, List<Exercises.Issue> lt, Exercises.Issue fixed, String r) {
        int from = Math.max(0, Math.min(s.length(), fixed.offset)), to = from + part(s, fixed).length();
        String whole = s.substring(0, from) + r + s.substring(to);
        int lead = 0;
        while (lead < whole.length() && whole.charAt(lead) <= ' ') lead++;
        int start = from, end = to;
        while (start > 0 && ".!?\n".indexOf(s.charAt(start - 1)) < 0) start--;
        while (end < s.length() && ".!?\n".indexOf(s.charAt(end)) < 0) end++;
        List<Exercises.Issue> out = new ArrayList<>();
        for (Exercises.Issue i : lt) {
            int a = i.offset, e = i.offset + i.length;
            if (a < to && e > from || a == from && e == to) continue;
            if (a < end && e > start && !spelling(i)) continue;
            out.add(i.at((a >= to ? a + r.length() - (to - from) : a) - lead));
        }
        return out;
    }

    // ------------------------------------------------------------------ another language

    /** Tells German from English (Lexicon.guessLatin); null when unsure. */
    interface Guess {
        Lang of(String text);
    }

    /**
     * The language the text is plainly in when it is not {@code chosen} (German with "English" chosen gets every
     * word marked), else null: all parts that can be told say the same, and there are three words at least.
     */
    static Lang other(String text, Lang chosen, Guess guess) {
        String[] words = text.trim().split("\\s+");
        if (words.length < 3) return null;
        int persian = 0;
        for (String w : words) if (Text.hasPersian(w)) persian++;
        if (persian * 2 > words.length) return chosen == Lang.FA ? null : Lang.FA;
        if (persian > 0 && chosen == Lang.FA) return null;
        Lang found = null;
        for (int k = 0; k < words.length && k < 120; k += 10) {
            Lang g = guess.of(String.join(" ", java.util.Arrays.asList(words).subList(k, Math.min(words.length, k + 10))));
            if (g == null) continue;
            if (g == chosen || found != null && found != g) return null;
            found = g;
        }
        return found;
    }
}
