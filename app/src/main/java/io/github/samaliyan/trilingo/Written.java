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
 * Two ways to write the same word: British and American, Delfin and Delphin, daß and dass, I'm and I am. In a
 * dictation, and where the phone's speech recognition chose the spelling (Shadowing), they are not another word.
 * Pure Java.
 */
final class Written {
    private Written() {
    }

    /** Words with two right spellings (the first word of a group may be written as any of the others). */
    private static final Map<String, Integer> GROUP = new HashMap<>();
    /** German words by their spelling before 1996 (which is a mistake today), where ß for ss is not all. */
    private static final Map<String, String> OLD = new HashMap<>();
    /** The British words of {@link Spelling} whose American word sounds different or is another word too. */
    private static final Set<String> NOT_SAME = new HashSet<>(Arrays.asList("amongst among", "whilst while", "storey story",
            "aluminium aluminum", "aeroplane airplane", "mum mom", "maths math", "towards toward", "tonne ton"));

    static {
        String[] both = {
                "DE delfin delphin", "DE foto photo", "DE fotos photos", "DE fotografie photographie", "DE fotograf photograph",
                "DE fantasie phantasie", "DE grafik graphik", "DE mikrofon mikrophon", "DE telefon telephon", "DE joghurt jogurt",
                "DE portemonnaie portmonee", "DE spaghetti spagetti", "DE potenzial potential", "DE selbstständig selbständig",
                "DE selbstständigkeit selbständigkeit", "DE aufwendig aufwändig", "DE okay ok o.k.", "DE zuhause zu|hause", "DE nachhause nach|hause",
                "DE sodass so|dass", "DE aufgrund auf|grund", "DE mithilfe mit|hilfe", "DE anstelle an|stelle", "DE zugunsten zu|gunsten",
                "DE infrage in|frage", "DE kennenlernen kennen|lernen", "DE kennengelernt kennen|gelernt", "DE stehenbleiben stehen|bleiben",
                "EN okay ok o.k.", "EN e-mail email", "EN e-mails emails", "EN all|right alright", "EN no|one no-one",
                "EN per|cent percent", "EN good-bye goodbye", "EN gray grey", "EN disc disk", "EN hallo hello", "EN whisky whiskey"};
        int n = 0;
        for (String g : both) {
            String[] w = g.split(" ");
            for (int i = 1; i < w.length; i++) GROUP.put(w[0] + " " + w[i].replace('|', ' '), n);
            n++;
        }
        for (String o : new String[]{"tipp tip", "tipps tips", "rau rauh", "raue rauhe", "stängel stengel", "nummerieren numerieren",
                "platzieren plazieren", "platziert plaziert", "schifffahrt schiffahrt", "gräuel greuel", "überschwänglich überschwenglich",
                "schnäuzen schneuzen", "belämmert belemmert", "verbläuen verbleuen", "quäntchen quentchen", "känguru känguruh",
                "tollpatsch tolpatsch", "zierrat zierat", "rohheit roheit", "zähheit zäheit", "ass as"}) {
            String[] w = o.split(" ");
            OLD.put(w[1], w[0]);
        }
    }

    /** Whether both are right ways to write the same word (any case; a part of several words with single spaces). */
    static boolean same(Lang lang, String a, String b) {
        if (a == null || b == null || lang == Lang.FA) return false;
        String x = a.toLowerCase(Locale.ROOT), y = b.toLowerCase(Locale.ROOT);
        if (x.equals(y)) return true;
        Integer g = GROUP.get(lang.name() + " " + x);
        if (g != null && g.equals(GROUP.get(lang.name() + " " + y))) return true;
        return lang == Lang.EN && (american(x, y) || american(y, x));
    }

    /** Whether {@code us} is the American way to write the British word {@code uk}, and a word. */
    private static boolean american(String uk, String us) {
        // four and for, filled and filed are two words
        if (uk.matches("(four|pour|tour|scour|sour)(s|ed|ing|er|ers)?") || uk.matches("[^aeiou]*[aeiou]ll(ed|ing|er|ers)")) return false;
        Words w = OtherWord.englishWords;
        if (Spelling.american(uk).contains(us) && (w == null || w.known(us) || w.known(uk))) return true;
        for (String end : new String[]{"", "s"}) {
            if (!uk.endsWith(end) || !us.endsWith(end)) continue;
            String k = uk.substring(0, uk.length() - end.length()), s = us.substring(0, us.length() - end.length());
            if (s.equals(Spelling.americanWord(k)) && !NOT_SAME.contains(k + " " + s)) return true;
        }
        return false;
    }

    /** Whether {@code typed} is the German word as it was written before 1996: daß for dass, Tip for Tipp. */
    static boolean old(String word, String typed) {
        String x = word.toLowerCase(Locale.ROOT), y = typed.toLowerCase(Locale.ROOT);
        return y.indexOf('ß') >= 0 && x.indexOf('ß') < 0 && y.replace("ß", "ss").equals(x) || x.equals(OLD.get(y));
    }

    /** Verbs whose "n't" is "not": "don't" do not, "isn't" is not. */
    static final Set<String> CONTRACTED_NOT = new HashSet<>(Arrays.asList("do", "does", "did", "is", "are", "was", "were",
            "have", "has", "had", "would", "could", "should", "must", "need", "might"));
    /** Words whose "'s" is "is" (or "has"): "it's", "that's"; after any other it is a possessive ("John's"). */
    static final Set<String> CONTRACTED_IS = new HashSet<>(Arrays.asList("it", "he", "she", "that", "there", "what", "who",
            "here", "where", "how", "when", "why", "this", "everything", "something", "nothing", "everyone", "everybody", "somebody", "someone", "nobody"));
    /** German verbs with "'s" for "es": wie geht's, gibt's, ist's. */
    private static final Set<String> WITH_ES = new HashSet<>(Arrays.asList("geht", "gibt", "ist", "war", "hat", "macht", "tut", "gab", "ging", "wird",
            "stimmt", "reicht", "klappt", "läuft", "kommt", "wenn", "ob", "ich", "du", "er", "wie", "wo"));
    private static final Map<String, String> MELTED = new HashMap<>();

    static {
        for (String m : ("am=an dem|ans=an das|im=in dem|ins=in das|beim=bei dem|vom=von dem|zum=zu dem|zur=zu der|aufs=auf das|fürs=für das|"
                + "durchs=durch das|ums=um das|übers=über das|unters=unter das|vors=vor das|hinters=hinter das").split("\\|"))
            MELTED.put(m.substring(0, m.indexOf('=')), m.substring(m.indexOf('=') + 1));
    }

    /**
     * What a short form stands for, in lower case: I'm → I am, don't → do not, geht's (gehts) → geht es, ins → in das;
     * none for any other word. Several when it may stand for two (she'd → she would, she had).
     */
    static List<String> full(Lang lang, String word) {
        List<String> out = new ArrayList<>();
        String w = word.toLowerCase(Locale.ROOT).replace('’', '\'');
        if (lang == Lang.DE) {
            if (MELTED.containsKey(w)) out.add(MELTED.get(w));
            if (withEs(w) != null) out.add(withEs(w));
            return out;
        }
        if (lang != Lang.EN) return out;
        if (w.equals("gonna")) out.add("going to");
        if (w.equals("wanna")) out.add("want to");
        if (w.equals("cannot")) out.add("can not");
        int k = w.indexOf('\'');
        if (k <= 0 || k == w.length() - 1) return out;
        String head = w.substring(0, k), verb = head.substring(0, k - 1);
        switch (w.substring(k + 1)) {
            case "t":
                if (w.equals("can't")) {
                    out.add("can not");
                    out.add("cannot");
                } else if (w.equals("won't")) out.add("will not");
                else if (w.equals("shan't")) out.add("shall not");
                else if (head.endsWith("n") && CONTRACTED_NOT.contains(verb)) out.add(verb + " not");
                break;
            case "s":
                if (head.equals("let")) out.add("let us");
                else if (CONTRACTED_IS.contains(head)) {
                    out.add(head + " is");
                    out.add(head + " has");
                }
                break;
            case "m":
                if (head.equals("i")) out.add("i am");
                break;
            case "re": out.add(head + " are"); break;
            case "ve": out.add(head + " have"); break;
            case "ll": out.add(head + " will"); break;
            case "d":
                out.add(head + " would");
                out.add(head + " had");
                break;
            default: break;
        }
        return out;
    }

    /**
     * Whether the full form {@code said} ("she has", "she is", "he had") goes with what follows it: "She's tired" is
     * no "she has", "She's been here" no "she is".
     */
    static boolean stands(String said, String next) {
        String n = next.toLowerCase(Locale.ROOT).replaceFirst("^(already|just|never|ever|always|only|not|also|really) ", "") + " ";
        boolean perfect = n.matches("(been|got|had|become|come|seen|eaten|forgotten|gone \\S).*");
        // the shop's closed, it's done, he's left: either
        boolean either = n.matches("(gone|done|lost|left|made|taken|found|written|bought|broken|finished|started|stopped|given|changed) .*");
        if (said.endsWith(" is") || said.endsWith(" would")) return !perfect && !(said.endsWith(" would") && n.startsWith("better "));
        if (said.endsWith(" has")) return perfect || either;
        return !said.endsWith(" had") || perfect || either || n.startsWith("better ");
    }

    /** geht's or gehts → geht es, hab's → habe es; null for a word without "es". */
    static String withEs(String word) {
        String w = word.toLowerCase(Locale.ROOT).replace('’', '\'');
        String head = w.endsWith("'s") ? w.substring(0, w.length() - 2) : w.equals("gehts") || w.equals("gibts") ? w.substring(0, w.length() - 1) : "";
        return WITH_ES.contains(head) ? head + " es" : head.equals("hab") ? "habe es" : null;
    }

    /** Whether one is the short form of the other: I'm and I am. */
    static boolean shortForm(Lang lang, String a, String b) {
        String x = a.toLowerCase(Locale.ROOT).replace('’', '\''), y = b.toLowerCase(Locale.ROOT).replace('’', '\'');
        return !x.equals(y) && (full(lang, x).contains(y) || full(lang, y).contains(x));
    }
}
