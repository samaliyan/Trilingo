package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.Locale;

/**
 * Words that sound the same and are written differently (meat – meet, Seite – Saite): the ear alone cannot tell
 * which one is meant, so a dictation shows the meaning with them. Pure Java.
 */
final class Homophones {
    private Homophones() {
    }

    private static final String[] EN = {"meat meet", "see sea", "two too to", "son sun", "right write", "know no", "hear here",
            "there their", "buy by bye", "week weak", "eight ate", "four for", "hour our", "one won", "flour flower",
            "knight night", "new knew", "whole hole", "piece peace", "plane plain", "sale sail", "tale tail", "wait weight",
            "way weigh", "wear where", "which witch", "wood would", "mail male", "pair pear", "read reed", "red read", "road rode",
            "root route", "sell cell", "cent sent scent", "steel steal", "stair stare", "threw through", "waste waist",
            "bear bare", "blue blew", "board bored", "break brake", "dear deer", "die dye", "fair fare", "hair hare",
            "heal heel", "allowed aloud", "be bee", "principal principle", "rain reign", "scene seen", "sole soul", "some sum",
            "weather whether", "past passed", "check cheque", "berry bury", "great grate", "guest guessed", "idle idol",
            "lead led", "maid made", "mind mined", "mist missed", "morning mourning", "nose knows", "pale pail", "peak peek",
            "pray prey", "ring wring", "role roll", "site sight cite", "stationary stationery", "suite sweet", "throne thrown",
            "tide tied", "toe tow", "wine whine", "course coarse", "council counsel", "dessert desert", "key quay",
            "knot not", "loan lone", "main mane", "muscle mussel", "pause paws", "practice practise", "profit prophet",
            "story storey", "tyre tire", "war wore", "beach beech", "beat beet", "heard herd", "none nun", "owe oh", "flu flew",
            "steak stake", "aisle isle", "ceiling sealing", "cereal serial", "current currant"};
    private static final String[] DE = {"Lehre Leere", "lehren leeren", "Meer mehr", "Seite Saite", "Wahl Wal", "Uhr Ur", "viel fiel",
            "Stadt statt", "Rad Rat", "malen mahlen", "Lied Lid", "ist isst", "wieder wider", "das dass", "seit seid", "Wände Wende",
            "Mann man", "Lerche Lärche", "Leib Laib", "Tod tot", "bunt Bund", "Wirt wird", "Ehre Ähre", "Fälle Felle", "heute Häute",
            "her Heer", "Ferse Verse", "Boot bot", "Küste küsste", "Miene Mine", "rein Rhein Rain", "Sohle Sole", "Stil Stiel",
            "wahr war", "Waise Weise", "Leute läute", "Held hält"};

    /** The groups of words that sound the same, each with single spaces between its words. */
    static String[] groups(Lang lang) {
        return lang == Lang.DE ? DE.clone() : lang == Lang.EN ? EN.clone() : new String[0];
    }

    /** Whether two words sound the same and are written differently. */
    static boolean alike(Lang lang, String a, String b) {
        String others = b == null ? null : of(lang, a);
        return others != null && Arrays.asList(others.toLowerCase(Locale.ROOT).split(", ")).contains(b.toLowerCase(Locale.ROOT));
    }

    /**
     * The other words that sound like {@code text} ("meet" for "meat", "Saite" for "die Seite"), as one text;
     * null when there is none. A German noun may stand with its article: then only other nouns can be meant ("der
     * Mann" is not heard as "man").
     */
    static String of(Lang lang, String text) {
        if (text == null) return null;
        String w = text.trim();
        boolean noun = lang == Lang.DE && w.matches("(der|die|das) .+");
        if (noun) w = w.substring(4);
        w = w.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder();
        for (String group : lang == Lang.DE ? DE : lang == Lang.EN ? EN : new String[0]) {
            String[] words = group.split(" ");
            boolean in = false;
            for (String x : words) if (x.toLowerCase(Locale.ROOT).equals(w)) in = true;
            if (!in) continue;
            for (String x : words) {
                if (x.toLowerCase(Locale.ROOT).equals(w) || noun && !Character.isUpperCase(x.charAt(0))) continue;
                if (out.length() > 0) out.append(", ");
                out.append(x);
            }
        }
        return out.length() == 0 ? null : out.toString();
    }
}
