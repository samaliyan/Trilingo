package io.github.samaliyan.trilingo;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A word the recogniser did not understand in Shadowing, and the sound in it a Persian speaker often says
 * wrong: which group of {@code sounds.txt} ({@link SoundPairs}) it belongs to (ü in "müde": u and ü; sch in
 * "Schule": ch and sch; th in "think": th and s …), so the screen can give that group's tip and open its
 * practice. The tip in English for learners who read explanations in English (the file has it in Persian).
 * Pure Java.
 */
final class SoundTips {
    private SoundTips() {
    }

    /** A missed word and the sound group (its id in sounds.txt) it was matched to. */
    static final class Tip {
        final String word, group;

        Tip(String word, String group) {
            this.word = word;
            this.group = group;
        }
    }

    /** English words whose th is voiced (the group th and d or z); the others are th and s. */
    private static final Set<String> VOICED_TH = new HashSet<>(java.util.Arrays.asList("the", "this", "that", "these",
            "those", "they", "them", "their", "theirs", "there", "then", "than", "though", "with", "without", "mother",
            "father", "brother", "other", "another", "together", "weather", "whether", "either", "neither", "rather",
            "clothes", "breathe", "smooth", "bathe", "thus", "further", "northern", "southern", "leather", "feather",
            "themselves", "themself", "although", "otherwise", "therefore", "thereby", "bother", "gather", "within",
            "they're", "they've", "they'll", "there's", "that's", "thee", "thou", "thy", "worthy", "farther"));

    /** English words whose th is said t (Thomas, Thames): no th to practise. */
    private static final Set<String> T_TH = new HashSet<>(java.util.Arrays.asList("thomas", "thames", "thai",
            "thailand", "thyme", "theresa", "esther"));

    /** English words whose ea is a long ee (eat, tea, speak); in others it is not (bread, great, learn, idea). */
    private static final Set<String> LONG_EA = new HashSet<>(java.util.Arrays.asList("eat", "each", "east", "easy",
            "tea", "sea", "seat", "read", "speak", "please", "clean", "mean", "meat", "leave", "teach", "team", "beach",
            "dream", "cheap", "heat", "reach", "leaf", "peace", "deal", "season", "reason", "weak", "beat", "lead",
            "leader", "meal", "peach", "cream", "steal", "heal", "neat", "treat", "stream", "eagle", "least", "easter",
            "repeat", "increase", "teacher", "speaker", "meaning", "breathe", "feature", "leap", "bean", "jeans"));

    /** German words with an s and a ch that meet (bisschen: biss-chen), not a sch. */
    private static final Set<String> S_CH = new HashSet<>(java.util.Arrays.asList("bisschen", "häuschen", "mäuschen",
            "röschen", "gläschen", "häschen", "höschen", "näschen", "bläschen", "küsschen", "fässchen"));

    /**
     * The sound group of a word, or null: German ü, ö, sch / ch, z, an h at the start, then u and o; English th,
     * w / v, ee / ea, s + consonant at the start. Not where the letters are said otherwise: German chs (sechs,
     * wächst: ks; not in nächst-, höchst-), s + ch (bisschen), ch at the start (Chef, Chor: loan words), au, eu,
     * äu and qu (not a u); English wr- and who- (no w sound), th said t (Thomas), ea that is no long ee (bread,
     * great).
     */
    static String groupOf(String word, Lang lang) {
        if (word == null || word.length() < 2) return null;
        String w = word.toLowerCase(Locale.ROOT);
        if (lang == Lang.DE) {
            if (w.contains("ü")) return "u-ue";
            if (w.contains("ö")) return "o-oe";
            if (chOrSch(w)) return "ch-sch";
            if (w.contains("z")) return "z-s";
            if (w.startsWith("h") && w.length() > 2) return "h";
            if (w.replaceAll("au|eu|äu|qu", "").contains("u")) return "u-ue";
            if (w.contains("o")) return "o-oe";
            return null;
        }
        if (lang == Lang.EN) {
            if (w.contains("th")) {
                if (T_TH.contains(w)) return null;
                boolean voiced = VOICED_TH.contains(w) || w.endsWith("s") && VOICED_TH.contains(w.substring(0, w.length() - 1));
                return voiced ? "th-d" : "th-s";
            }
            // wr- (write, wrong) has no w sound, and who-, whol- (who, whose, whole) start with h
            boolean w0 = w.startsWith("w") && !w.startsWith("wr") && !w.startsWith("who");
            if (w0 || w.contains("v")) return "w-v";
            if (w.contains("ee") || w.contains("ea") && longEa(w)) return "i-ee";
            if (w.length() > 3 && w.charAt(0) == 's' && "ptkcqmnlw".indexOf(w.charAt(1)) >= 0) return "clusters";
            return null;
        }
        return null;
    }

    /**
     * A German word with a ch or sch said as one: not chs (sechs, wachsen, wächst, Wachstum: ks), s + ch
     * (bisschen), Chef, Chor.
     */
    private static boolean chOrSch(String w) {
        if (S_CH.contains(w) || w.contains("sschen")) return false;
        String x = w.startsWith("ch") ? w.substring(2) : w;
        // chs is mostly ks (sechs, Fuchs, wächst, Wachstum): no ch tip for such a word, but for nächst- and
        // höchst-, where it is the ch of ich (nächste, zunächst, höchstens)
        // a compound whose first part ends in ch keeps it (Hochschule, Nachspeise, Buchstabe)
        String y = x.replace("chsch", "ch_").replace("chsp", "ch_").replace("buchstab", "buch_");
        if (y.contains("chs") && !y.contains("nächst") && !y.contains("höchst")) return false;
        return x.contains("ch");
    }

    /** An English word whose ea is a long ee: one of {@link #LONG_EA}, or such a word with -s, -ed, -ing, -er, -ly. */
    private static boolean longEa(String w) {
        if (LONG_EA.contains(w)) return true;
        for (String end : new String[]{"s", "es", "ed", "ing", "er", "ers", "ly", "ily"}) {
            if (w.length() <= end.length() + 2 || !w.endsWith(end)) continue;
            String base = w.substring(0, w.length() - end.length());
            if (LONG_EA.contains(base) || LONG_EA.contains(base + "e") || LONG_EA.contains(base + "y")) return true;
        }
        return false;
    }

    /**
     * The first missed word with a sound group the app has ({@code available}: the ids of the groups read for
     * this language), or null. Words of one or two letters are passed over: they are seldom the sound's fault.
     */
    static Tip pick(List<String> missed, Lang lang, Collection<String> available) {
        if (missed == null || available == null || available.isEmpty()) return null;
        for (String m : missed) {
            if (m == null || m.length() < 3) continue;
            String g = groupOf(m, lang);
            if (g != null && available.contains(g)) return new Tip(m, g);
        }
        return null;
    }

    private static final Map<String, String> ENGLISH = new HashMap<>();

    static {
        ENGLISH.put("u-ue", "For ü, say “ee” and round your lips as for “oo”, keeping the tongue forward. For u the tongue goes back.");
        ENGLISH.put("o-oe", "o is said with the tongue back. For ö, hold the tongue as for “e” and round your lips as for “o”.");
        ENGLISH.put("i-ue", "i is “ee” with spread lips. For ü, say the same “ee” but round your lips and push them forward.");
        ENGLISH.put("short-long", "Say a short vowel quickly, with the next consonant firm; hold a long vowel longer. In German the short vowel is also a little more open and relaxed (Bett, Beet). A double letter (tt, ll) usually follows a short vowel.");
        ENGLISH.put("ch-sch", "sch is “sh” with rounded lips. ch after a, o, u, au is like Persian “kh”; after all other vowels (e, i, ä, ö, ü, ei, eu), after l, n, r (Milch, durch) and in -chen it is a soft breath with the tongue high, lips not rounded. chs sounds like ks (sechs).");
        ENGLISH.put("z-s", "German z is “ts”: the tongue first stops the air, then “s”. A single s at the start of a word before a vowel, or between vowels (Sonne, Rose), sounds like English z; ss and ß always sound like s.");
        ENGLISH.put("h", "German h at the start is only a soft breath, never “kh”. A word starting with a vowel starts clean, without a breath.");
        ENGLISH.put("ei-ie", "ei is said like English “eye” (mein, drei); do not say it like the “ay” of “day”. ie is a long “ee”, as in “see” (Miene, vier). Follow the second letter: ei sounds “eye”, ie sounds “ee”.");
        ENGLISH.put("ei-eu", "ei is like “eye”, with the lips not rounded (nein, Feier). eu and äu are one sound, like the “oy” of “boy”: start with a rounded “o” and glide to “ee” (neun, Häuser). Do not read äu as “eye”.");
        ENGLISH.put("p-b", "German p comes with a strong puff of air (hold your hand in front of your mouth and feel it); b is soft, with no puff. At the end of a word or syllable b is said like p (gelb, ab, Urlaub): to spell it, think of a longer form (gelbe → gelb).");
        ENGLISH.put("t-d", "German t comes with a strong puff of air; d is soft, with no puff. At the end of a word or syllable d is said like t (Hund, Rad, und), so Rad and Rat sound the same: to spell it, think of the plural (Hunde → Hund with d).");
        ENGLISH.put("g-k", "German k comes with a strong puff of air; g is soft, with no puff, and always the g of “go”, never the j of “jam”. At the end of a word or syllable g sounds like k (Tag, Weg, Zug), and -ig at the end like -ich (billig, zwanzig): to spell it, think of the plural (Tage → Tag with g).");
        ENGLISH.put("th-s", "For th, put the tip of your tongue lightly between your teeth and let the air out. For s the tongue stays behind the teeth.");
        ENGLISH.put("th-t", "For th the tongue is between the teeth and the air flows on. For t the tongue stops the air behind the upper teeth, then lets it go.");
        ENGLISH.put("th-d", "Here th is voiced: the tongue is between the teeth and your throat hums. For d the tongue stops the air behind the teeth. For z the tongue stays behind the teeth and the air flows on.");
        ENGLISH.put("w-v", "For w, round your lips as for a short “oo” and do not touch them with your teeth. For v, the upper teeth rest on the lower lip.");
        ENGLISH.put("i-ee", "Short i (ship) is short and relaxed, between “ee” and “e”. Long ee (sheep) is a long “ee” with spread lips.");
        ENGLISH.put("e-a", "e in bed is like Persian “e”. a in bad is close to Persian “a”: open your mouth wider and drop your jaw.");
        ENGLISH.put("clusters", "In English an s at the start goes straight into the next consonant, with no “e” before it: school, not “eschool”.");
    }

    /** The tip of a group in English, or "" (then the group's own text, in Persian, is all there is). */
    static String english(String group) {
        String t = group == null ? null : ENGLISH.get(group);
        return t == null ? "" : t;
    }
}
