package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** English verb conjugation, offline: built-in irregular verbs plus the spelling rules. Pure Java. */
final class EnglishVerbs {
    private EnglishVerbs() { }

    static final String[] PERSONS = {"I", "you", "he/she/it", "we", "you", "they"};

    /** base | past | past participle */
    private static final String[] DATA = {
            "arise|arose|arisen", "awake|awoke|awoken", "be|was|been", "bear|bore|borne", "beat|beat|beaten",
            "become|became|become", "begin|began|begun", "bend|bent|bent", "bet|bet|bet", "bind|bound|bound",
            "bite|bit|bitten", "bleed|bled|bled", "blow|blew|blown", "break|broke|broken", "breed|bred|bred",
            "bring|brought|brought", "build|built|built", "burst|burst|burst", "buy|bought|bought",
            "catch|caught|caught", "choose|chose|chosen", "come|came|come", "cost|cost|cost", "creep|crept|crept",
            "cut|cut|cut", "deal|dealt|dealt", "dig|dug|dug", "do|did|done", "draw|drew|drawn", "drink|drank|drunk", "drive|drove|driven", "eat|ate|eaten", "fall|fell|fallen", "feed|fed|fed",
            "feel|felt|felt", "fight|fought|fought", "find|found|found", "flee|fled|fled", "fly|flew|flown",
            "forbid|forbade|forbidden", "forget|forgot|forgotten", "forgive|forgave|forgiven", "freeze|froze|frozen",
            "get|got|got", "give|gave|given", "go|went|gone", "grind|ground|ground", "grow|grew|grown",
            "hang|hung|hung", "have|had|had", "hear|heard|heard", "hide|hid|hidden", "hit|hit|hit", "hold|held|held",
            "hurt|hurt|hurt", "keep|kept|kept", "kneel|knelt|knelt", "know|knew|known", "lay|laid|laid",
            "lead|led|led", "leave|left|left",
            "lend|lent|lent", "let|let|let", "lie|lay|lain", "light|lit|lit", "lose|lost|lost", "make|made|made",
            "mean|meant|meant", "meet|met|met", "mistake|mistook|mistaken", "pay|paid|paid", "prove|proved|proven",
            "put|put|put", "quit|quit|quit", "read|read|read", "ride|rode|ridden", "ring|rang|rung", "rise|rose|risen",
            "run|ran|run", "say|said|said", "see|saw|seen", "seek|sought|sought", "sell|sold|sold", "send|sent|sent",
            "set|set|set", "sew|sewed|sewn", "shake|shook|shaken", "shine|shone|shone", "shoot|shot|shot",
            "show|showed|shown", "shrink|shrank|shrunk", "shut|shut|shut", "sing|sang|sung", "sink|sank|sunk",
            "sit|sat|sat", "sleep|slept|slept", "slide|slid|slid", "speak|spoke|spoken", "spend|spent|spent",
            "spin|spun|spun", "spit|spat|spat", "split|split|split", "spread|spread|spread",
            "spring|sprang|sprung", "stand|stood|stood", "steal|stole|stolen", "stick|stuck|stuck", "sting|stung|stung",
            "stink|stank|stunk", "strike|struck|struck", "swear|swore|sworn", "sweep|swept|swept", "swim|swam|swum",
            "swing|swung|swung", "take|took|taken", "teach|taught|taught", "tear|tore|torn", "tell|told|told",
            "think|thought|thought", "throw|threw|thrown", "understand|understood|understood", "wake|woke|woken",
            "wear|wore|worn", "weep|wept|wept", "win|won|won", "wind|wound|wound", "write|wrote|written",
            "withdraw|withdrew|withdrawn", "undertake|undertook|undertaken", "overcome|overcame|overcome",
            "upset|upset|upset", "bless|blessed|blessed", "dive|dived|dived",
    };
    /** Less common irregular verbs: conjugated and recognised, but not in {@link #irregularVerbs()}. */
    private static final String[] MORE = {
            "cast|cast|cast", "bid|bid|bid", "shed|shed|shed", "thrust|thrust|thrust", "cling|clung|clung",
            "weave|wove|woven", "tread|trod|trodden", "forsake|forsook|forsaken", "fling|flung|flung",
            "sling|slung|slung", "wring|wrung|wrung", "stride|strode|stridden", "slay|slew|slain", "rid|rid|rid",
            "slit|slit|slit", "beget|begot|begotten", "speed|sped|sped", "string|strung|strung",
            "strive|strove|striven", "swell|swelled|swollen", "sow|sowed|sown", "mow|mowed|mown",
            "dwell|dwelt|dwelt", "beseech|besought|besought", "forbear|forbore|forborne", "slink|slunk|slunk",
    };
    /**
     * Irregular verbs with a prefix, as "prefix:verb,verb": overtake is over + take (overtook, overtaken). A list
     * and no rule, because behave, relay, belie, welcome and missing only look like one.
     */
    private static final String[] PREFIXED = {
            "be:fall,hold,set,stride", "fore:go,see,tell,know,cast", "for:go,swear",
            "mis:understand,lead,read,hear,lay,speak,spend,deal,cast",
            "out:do,grow,run,sell,shine,bid,spend,wear,fight,think,ride,shoot,draw,put,lay",
            "over:take,do,eat,hear,sleep,spend,throw,run,ride,see,hang,lay,lie,pay,shoot,write,draw,sell,feed,bid,think,grow",
            "re:do,build,write,pay,think,run,set,tell,sell,send,wind,take,make,read,draw,cast,cut,grow,hang,hear,light,"
                    + "shoot,sit,teach,throw,win,freeze,bid,deal,let,sew,feed,grind,fight,buy,dig,spin,show,string,weave",
            "rebroad:cast", "un:do,bend,bind,freeze,make,say,stick,wind,string,hide,set",
            "under:go,lie,pay,sell,write,cut,shoot,bid,lay,feed,spend", "up:hold", "with:hold,stand",
            "pre:pay,set,cut,sell,shrink", "in:put,lay,set,breed", "way:lay", "sub:let", "par:take",
            "broad:cast", "tele:cast", "web:cast", "pod:cast", "simul:cast", "type:cast,set,write", "off:set",
            "proof:read", "lip:read", "sight:read", "baby:sit", "house:sit,break", "pet:sit", "hand:write",
            "ghost:write", "co:write", "brow:beat", "cross:breed,cut", "inter:breed,weave,cut", "spoon:feed",
            "breast:feed", "bottle:feed", "joy:ride", "jail:break", "ham:string", "frost:bite", "counter:sink",
            "trouble:shoot",
    };
    /** Insertion order: the common verbs, the less common ones, then the prefixed ones. */
    private static final Map<String, String[]> TABLE = new java.util.LinkedHashMap<>();
    /** The verbs of {@link #DATA}. */
    private static final Set<String> COMMON = new java.util.TreeSet<>();
    /** Prefixed irregular verb → its simple verb (rerun → run). */
    private static final Map<String, String> SIMPLE = new HashMap<>();
    /** Past forms of prefixed verbs that are rather another word: resent is to resent, not re-sent. */
    private static final Set<String> NOT_FORMS = new HashSet<>(Arrays.asList("resent"));

    static {
        for (String row : DATA) {
            String[] f = row.split("\\|");
            TABLE.put(f[0], f);
            COMMON.add(f[0]);
        }
        for (String row : MORE) {
            String[] f = row.split("\\|");
            TABLE.putIfAbsent(f[0], f);
        }
        for (String row : PREFIXED) {
            int c = row.indexOf(':');
            String pre = row.substring(0, c);
            for (String v : row.substring(c + 1).split(",")) {
                String[] e = TABLE.get(v);
                if (e == null || TABLE.containsKey(pre + v)) continue;
                TABLE.put(pre + v, new String[]{pre + v, pre + e[1], pre + e[2]});
                SIMPLE.put(pre + v, v);
            }
        }
    }

    /** Verbs of two or more syllables that double the last consonant (begin → beginning). */
    private static final Set<String> DOUBLE = new HashSet<>(Arrays.asList(
            "begin", "forget", "prefer", "admit", "occur", "refer", "control", "regret", "commit", "permit", "submit",
            "omit", "equip", "upset", "compel", "propel", "patrol", "transfer", "deter", "forbid", "acquit", "quit",
            "squat", "emit", "remit", "transmit", "rebel", "repel", "expel", "excel", "dispel", "impel", "annul",
            "abhor", "concur", "incur", "recur", "confer", "defer", "infer", "inter", "demur", "abet", "allot",
            "beget", "befit", "rebut", "handicap", "zigzag", "eavesdrop", "sidestep", "program", "format", "recap"));
    /** One-syllable verbs that double, as they come after a prefix (unplug, overlap, outwit, rewrap). */
    private static final Set<String> SHORT_VERBS = new HashSet<>(Arrays.asList(
            "plug", "plan", "wrap", "step", "zip", "cap", "pin", "clog", "fit", "wit", "strip", "stop", "drop", "ship",
            "map", "tag", "trim", "grip", "dip", "jam", "pot", "top", "rig", "scan", "plot", "snap", "clip", "slip",
            "trap", "strap", "man", "gun", "ban", "bar", "lap", "pad", "knit", "tap", "spot", "peg", "flag", "swap",
            "stir", "blur"));
    private static final String[] PREFIXES = {"under", "over", "out", "mis", "pre", "re", "un"};

    /** Verbs in -ic that take k before -ed/-ing (panic → panicked, panicking). */
    private static final Set<String> CK = new HashSet<>(Arrays.asList("panic", "picnic", "mimic", "traffic", "frolic"));
    /** Verbs that keep their e before -ing (singeing is not singing). */
    private static final Set<String> KEEP_E = new HashSet<>(Arrays.asList("singe", "swinge", "binge", "whinge", "tinge"));
    /** Words in -eed that are no -ed forms (agreed, freed are). */
    private static final Set<String> NOT_ED = new HashSet<>(Arrays.asList(
            "need", "feed", "bleed", "breed", "speed", "seed", "weed", "heed", "deed", "greed", "steed", "tweed",
            "creed", "indeed", "reed", "overfeed"));

    /** Modal verbs: no tenses of their own (no "musted", "shoulded"). */
    private static final Set<String> MODALS = new HashSet<>(Arrays.asList(
            "can", "could", "must", "should", "may", "might", "will", "would", "shall", "ought", "ought to"));

    static boolean isModal(String w) {
        return w != null && MODALS.contains(Text.clean(w).toLowerCase(Locale.ROOT));
    }

    static boolean isIrregular(String base) {
        return base != null && TABLE.containsKey(base.substring(hyphen(base)));
    }

    private static boolean vowel(char c) {
        return "aeiou".indexOf(c) >= 0;
    }

    private static int vowelGroups(String w) {
        int n = 0;
        boolean prev = false;
        for (int i = 0; i < w.length(); i++) {
            boolean v = vowel(w.charAt(i)) || (w.charAt(i) == 'y' && i > 0 && !vowel(w.charAt(i - 1)));
            if (v && !prev) n++;
            prev = v;
        }
        return n;
    }

    /** The last part of a hyphenated verb, which is the part that is conjugated (baby-sit, spoon-feed). */
    private static int hyphen(String b) {
        return b.lastIndexOf('-') + 1;
    }

    /** stop → stopp-, run → runn-: one syllable ending consonant-vowel-consonant. */
    static boolean doubles(String w) {
        if (DOUBLE.contains(w)) return true;
        if (hyphen(w) > 0) return doubles(w.substring(hyphen(w)));
        String simple = SIMPLE.get(w);
        if (simple != null) return doubles(simple);
        for (String pre : PREFIXES)
            if (w.startsWith(pre) && SHORT_VERBS.contains(w.substring(pre.length()))) return true;
        String q = w.replace("qu", "q");                                  // quiz, quip: the u belongs to the q
        int n = q.length();
        if (n < 3) return false;
        char a = q.charAt(n - 3), b = q.charAt(n - 2), c = q.charAt(n - 1);
        return vowelGroups(q) == 1 && !vowel(a) && vowel(b) && !vowel(c) && "wxy".indexOf(c) < 0;
    }

    static String third(String b) {
        int h = hyphen(b);
        if (h > 0) return b.substring(0, h) + third(b.substring(h));
        switch (b) {
            case "be": return "is";
            case "have": return "has";
        }
        int n = b.length();
        if (b.endsWith("y") && n > 1 && !vowel(b.charAt(n - 2))) return b.substring(0, n - 1) + "ies";
        if (b.endsWith("z") && doubles(b)) return b + "zes";                                   // quizzes
        if (b.endsWith("s") || b.endsWith("x") || b.endsWith("z") || b.endsWith("ch") || b.endsWith("sh")) return b + "es";
        if (b.endsWith("o") && (n < 2 || !vowel(b.charAt(n - 2)))) return b + "es";             // goes, echoes; radios, boos
        return b + "s";
    }

    static String ing(String b) {
        int h = hyphen(b);
        if (h > 0) return b.substring(0, h) + ing(b.substring(h));
        if (b.equals("be")) return "being";
        if (b.endsWith("ie")) return b.substring(0, b.length() - 2) + "ying";
        if (b.endsWith("e") && !b.endsWith("ee") && !b.endsWith("ye") && !b.endsWith("oe") && b.length() > 2 && !KEEP_E.contains(b))
            return b.substring(0, b.length() - 1) + "ing";
        if (doubles(b)) return b + b.charAt(b.length() - 1) + "ing";
        if (CK.contains(b)) return b + "king";
        return b + "ing";
    }

    static String pastRegular(String b) {
        if (b.endsWith("e")) return b + "d";
        if (b.endsWith("y") && b.length() > 1 && !vowel(b.charAt(b.length() - 2))) return b.substring(0, b.length() - 1) + "ied";
        if (doubles(b)) return b + b.charAt(b.length() - 1) + "ed";
        if (CK.contains(b)) return b + "ked";
        return b + "ed";
    }

    static String past(String b) {
        int h = hyphen(b);
        if (h > 0) return b.substring(0, h) + past(b.substring(h));
        String[] e = TABLE.get(b);
        return e != null ? e[1] : pastRegular(b);
    }

    static String participle(String b) {
        int h = hyphen(b);
        if (h > 0) return b.substring(0, h) + participle(b.substring(h));
        String[] e = TABLE.get(b);
        return e != null ? e[2] : pastRegular(b);
    }

    private static final Set<String> PARTICLES = new HashSet<>(Arrays.asList(
            "up", "down", "out", "off", "on", "in", "away", "back", "over", "around", "about", "through", "along", "after", "into"));
    private static final Set<String> NOT_VERBS = new HashSet<>(Arrays.asList(
            "i", "you", "he", "she", "it", "we", "they", "a", "an", "the", "my", "your", "his", "her", "our", "their", "this", "that"));

    private static final java.util.regex.Pattern VERB = java.util.regex.Pattern.compile("[a-z]+(-[a-z]+)?( [a-z]+){0,2}");

    /** One word, or a phrasal verb such as "give up" / "look forward to". */
    static boolean looksLikeVerb(String s) {
        if (s.length() < 2 || !VERB.matcher(s).matches()) return false;
        String[] w = s.split(" ");
        if (NOT_VERBS.contains(w[0])) return false;
        return w.length == 1 || PARTICLES.contains(w[1]);
    }

    /** "to go" → "go"; null when it does not look like an English verb. */
    static String clean(String input) {
        if (input == null) return null;
        String s = Text.clean(input).toLowerCase(Locale.ROOT);
        if (s.startsWith("to ")) s = s.substring(3).trim();
        return looksLikeVerb(s) ? s : null;
    }

    /** The common irregular verbs (base forms), sorted: the ones to learn, without rare and prefixed verbs. */
    static List<String> irregularVerbs() {
        return new ArrayList<>(COMMON);
    }

    /** The tenses of an English verb; null when it is not one, or a modal verb (can, must, should …). */
    static Conjugation conjugate(String input) {
        String s = clean(input);
        if (s == null || isModal(s)) return null;
        // Phrasal verbs ("give up"): the first word is conjugated, the rest follows.
        int sp = s.indexOf(' ');
        String b = sp < 0 ? s : s.substring(0, sp);
        String rest = sp < 0 ? "" : s.substring(sp);
        String third = third(b), pst = past(b), pp = participle(b), ing = ing(b);
        String[] pres = new String[6], cont = new String[6], pastF = new String[6], perf = new String[6], fut = new String[6];
        String[] be = {"am", "are", "is", "are", "are", "are"};
        for (int i = 0; i < 6; i++) {
            boolean he = i == 2;
            if (b.equals("be")) {
                pres[i] = be[i] + rest;
                pastF[i] = (i == 0 || i == 2 ? "was" : "were") + rest;
            } else {
                pres[i] = (he ? third : b) + rest;
                pastF[i] = pst + rest;
            }
            cont[i] = be[i] + " " + ing + rest;
            perf[i] = (he ? "has " : "have ") + pp + rest;
            fut[i] = "will " + b + rest;
        }
        List<Conjugation.Tense> tenses = new ArrayList<>();
        tenses.add(new Conjugation.Tense("Present", "Present simple", PERSONS, pres));
        tenses.add(new Conjugation.Tense("Present continuous", "Present progressive", PERSONS, cont));
        tenses.add(new Conjugation.Tense("Simple past", "Past simple", PERSONS, pastF));
        tenses.add(new Conjugation.Tense("Perfect", "Present perfect", PERSONS, perf));
        tenses.add(new Conjugation.Tense("Future", "will", PERSONS, fut));
        List<Conjugation.Info> info = new ArrayList<>();
        info.add(new Conjugation.Info("Type", isIrregular(b) ? "Irregular" : "Regular"));
        info.add(new Conjugation.Info("Past", pst + rest));
        info.add(new Conjugation.Info("Participle", pp + rest));
        info.add(new Conjugation.Info("-ing form", ing + rest));
        return new Conjugation(Lang.EN, s, info, tenses);
    }

    // ------------------------------------------------------------------ form → base

    private static Map<String, String> reverse;

    private static synchronized Map<String, String> reverse() {
        if (reverse != null) return reverse;
        Map<String, String> m = new HashMap<>();
        for (String[] e : TABLE.values()) {
            boolean prefixed = SIMPLE.containsKey(e[0]);
            for (String f : new String[]{e[1], e[2], third(e[0]), ing(e[0])}) {
                // a form of a prefixed verb that is a verb itself stays that verb: overlay, resent
                if (prefixed && (TABLE.containsKey(f) || NOT_FORMS.contains(f))) continue;
                m.putIfAbsent(f, e[0]);
            }
        }
        for (String f : new String[]{"am", "is", "are", "was", "were", "been", "being"}) m.put(f, "be");
        m.put("has", "have");
        m.put("did", "do");
        m.put("gotten", "get");
        reverse = m;
        return m;
    }

    /**
     * The verb a past or past participle of a built-in irregular verb is of (saw → see, left → leave, said →
     * say, gotten → get); null for other words and for a base form itself (lay is a verb of its own).
     */
    static String irregularPast(String word) {
        String w = clean(word);
        if (w == null || TABLE.containsKey(w) || NOT_FORMS.contains(w)) return null;
        if (w.equals("gotten")) return "get";
        return pasts().get(w);
    }

    private static Map<String, String> pasts;

    /** The past forms of the table, each with its verb (asked for each word of a text). */
    private static synchronized Map<String, String> pasts() {
        if (pasts == null) {
            Map<String, String> m = new HashMap<>();
            for (String[] e : TABLE.values()) for (int i = 1; i <= 2; i++) m.putIfAbsent(e[i], e[0]);
            pasts = m;
        }
        return pasts;
    }

    /**
     * The verb a form of a built-in irregular verb is of, known for sure (does → do, is → be, went → go, has →
     * have); null for other words and for a base form itself.
     */
    static String knownLemma(String word) {
        String w = clean(word);
        if (w == null || w.contains(" ") || TABLE.containsKey(w)) return null;
        String b = reverse().get(w);
        return b == null || b.equals(w) ? null : b;
    }

    private static Map<String, String> map(String... pairs) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) m.put(pairs[i], pairs[i + 1]);
        return m;
    }

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }

    /** Forms the rules cannot undo: the second past of a regular verb (learnt), and very short forms. */
    private static final Map<String, String> ODD = map(
            "learnt", "learn", "burnt", "burn", "dreamt", "dream", "spelt", "spell", "smelt", "smell", "spilt", "spill",
            "spoilt", "spoil", "leapt", "leap", "leant", "lean", "misspelt", "misspell", "unlearnt", "unlearn",
            "used", "use", "aged", "age", "owed", "owe", "awed", "awe", "iced", "ice", "axed", "axe", "eyed", "eye",
            "aped", "ape", "eked", "eke", "dyed", "dye", "hoed", "hoe", "toed", "toe", "sued", "sue", "rued", "rue",
            "cued", "cue", "owing", "owe", "awing", "awe", "eying", "eye", "suing", "sue", "cuing", "cue",
            "ruing", "rue", "skied", "ski", "taxied", "taxi");
    /** Words in -s that are no form of a shorter word. */
    private static final Set<String> NOT_S = set("this thus plus always perhaps nowadays upstairs downstairs overseas news lens series species whereas "
            + "alias bias canvas atlas christmas alas pancreas headquarters physics mathematics politics economics "
            + "yours hers ours theirs");
    /** Words in -s that add -es (focuses, buses); the verbs among them double the s at most by choice. */
    private static final Set<String> S_WORDS = set("focus refocus bus gas bias canvas bonus virus campus chorus census "
            + "status lens iris atlas yes plus minus circus walrus octopus cactus sinus genius lotus fetus surplus "
            + "caucus apparatus syllabus nonplus crocus discus rumpus");
    /** Plurals of words in -u and -i, the only words in -us and -is that are a form (the others: famous, basis). */
    private static final Set<String> U_I_FORMS = set("menus gurus emus tutus haikus flus gnus skis taxis alibis bikinis "
            + "khakis kiwis safaris tsunamis rabbis emojis martinis salamis zucchinis daiquiris saris semis unis delis yetis");
    /** Words in -ie (unties is untie, not unty). */
    private static final Set<String> IE = set("untie belie retie underlie overlie hogtie boogie birdie movie cookie calorie "
            + "zombie rookie selfie brownie hippie prairie sortie collie genie auntie budgie cutie doggie goalie hoodie "
            + "junkie newbie pixie smoothie sweetie veggie magpie necktie lingerie reverie");
    /** Words in -oe, the only ones whose -oes is not -o + es (echoes, goes). */
    private static final Set<String> OE = set("shoe toe hoe canoe foe woe oboe tiptoe floe aloe throe horseshoe snowshoe doe roe");
    /** Words in -che (aches is ache + s, watches is watch + es). */
    private static final Set<String> CHE = set("ache cache headache toothache backache heartache earache avalanche moustache "
            + "mustache niche psyche cliche quiche creche");
    /** Verbs whose doubled last letter is their own (added is add, not ad). */
    private static final Set<String> OWN_DOUBLE = set("add odd err purr egg ebb inn butt putt boycott");
    /** Verbs in -l that double it in British spelling (travelled), besides those of {@link #DOUBLE}. */
    private static final Set<String> L_DOUBLE = set("travel cancel model label level channel fuel refuel quarrel signal total "
            + "equal dial marvel counsel tunnel shovel pedal rival spiral panel parcel jewel duel trial initial barrel "
            + "snorkel unravel pencil peril grovel libel funnel revel swivel towel chisel carol petrol extol marshal "
            + "metal medal bevel gravel hovel kennel nickel tinsel weasel "
            + "yodel dishevel devil stencil cavil gambol symbol");
    /** One-syllable words in -ll that end a longer verb whose ll is its own (install, retell, refill, enroll). */
    private static final Set<String> LL = set("call fall wall ball stall hall mall tall small pall gall thrall tell sell spell "
            + "shell well bell dwell swell smell fell yell quell fill kill mill hill will bill till still spill skill "
            + "drill grill chill thrill pill sill roll toll poll doll troll scroll stroll knoll");
    /** Verbs in -nge (changed is change); other verbs in -ng have no e (belonged, hanged). */
    private static final Set<String> NGE = set("chang exchang interchang shortchang arrang rearrang prearrang disarrang rang "
            + "derang estrang challeng aveng reveng plung lung loung scroung spong cring fring hing unhing infring imping "
            + "bing ting twing whing syring expung scaveng");
    /** Stems of other verbs in consonant + e that no rule finds (wasted, bathed, ached, knifed). */
    private static final Set<String> E_STEMS = set("wast tast past hast bast bath sunbath breath cloth sooth seeth loath writh "
            + "teeth sheath unsheath wreath lath tith scyth swath ach cach knif chaf straf centr massacr manoeuvr");
    /** Stems in -c and -s that are the whole verb (synced, focused, biased). */
    private static final Set<String> NO_E = set("arc sync disc zinc talc bloc spec focus refocus bias canvas bonus chorus caucus "
            + "census nonplus surplus bus gas atlas");
    /**
     * Stems of two or more syllables in vowel + consonant whose e (or lack of one) goes against the rule of
     * their ending: visit, limit have none but invit(e), excit(e) have; examin(e) has one but chagrin has none.
     */
    private static final Set<String> AGAINST = set(
            // an e, against the ending
            "welcom becom overcom profan deplan interven conven reconven contraven superven postpon telephon condon aton "
            + "inton dethron enthron rezon chaperon sideswip elop telescop microscop interlop prepar compar declar ensnar interfer "
            + "adher coher inher rever persever ador ignor explor restor implor deplor encor underscor outscor complet "
            + "delet compet deplet excret secret concret obsolet respit invit excit incit recit unit reunit disunit ignit expedit "
            + "extradit dynamit requit promot devot denot connot demot misquot outvot footnot keynot garrot inhal exhal "
            + "regal impal upscal rescal downscal wholesal compil reconcil exil defil profil stockpil beguil revil domicil "
            + "consol cajol parol condol pigeonhol buttonhol "
            // no e, against the ending
            + "kayak combat kidnap murmur sulfur sulphur augur chagrin rosin coffin cabin margin satin resin basin "
            + "bulletin debut donut consul mogul");
    /** Verbs in -s that may double it (focussed, gassed). */
    private static final Set<String> S_DOUBLE = set("focus refocus bias bus gas nonplus");
    /** Stems in two vowels + consonant that end in e (created); most do not (repeated, needed, rained). */
    private static final Set<String> VV_E = set("creat recreat procreat nauseat delineat permeat persuad dissuad premier rout rerout");

    /** Base form of an English verb form: went → go, studies → study, stopped → stop. Best effort for regular verbs. */
    static String lemma(String word) {
        String w = clean(word);
        if (w == null || w.contains(" ")) return w;
        String known = reverse().get(w);
        if (known != null) return known;
        if (TABLE.containsKey(w)) return w;
        known = ODD.get(w);
        if (known != null) return known;
        int n = w.length();
        if ((w.endsWith("ied") || w.endsWith("ies")) && n == 4) return w.substring(0, 3);         // died, lies → die, lie
        if (n == 5 && (w.equals("dying") || w.equals("lying") || w.equals("tying") || w.equals("vying"))) return w.charAt(0) + "ie";
        if ((w.endsWith("ies") || w.endsWith("ied")) && n > 4) {
            if (NOT_S.contains(w)) return w;
            if (IE.contains(w.substring(0, n - 1))) return w.substring(0, n - 1);                   // unties, untied → untie
            return w.substring(0, n - 3) + "y";
        }
        if (w.endsWith("ying") && n > 5 && IE.contains(w.substring(0, n - 4) + "ie")) return w.substring(0, n - 4) + "ie";
        if (w.endsWith("ing") && n > 5) return undo(w.substring(0, n - 3), false);
        if (w.endsWith("ing") && n == 5 && vowel(w.charAt(0))) return undo(w.substring(0, 2), false);  // using → use, aging
        // agreed, freed → agree, free (a doubled e is the verb's own); need, feed, succeed are no -ed forms
        if (w.endsWith("eed") && n > 4) return NOT_ED.contains(w) || w.endsWith("ceed") ? w : w.substring(0, n - 1);
        if (w.endsWith("ed") && n > 4) return undo(w.substring(0, n - 2), true);
        if (!w.endsWith("s") || w.endsWith("ss") || n <= 3 || NOT_S.contains(w)) return w;
        String es = w.endsWith("es") ? w.substring(0, n - 2) : null, s = w.substring(0, n - 1);
        if (es != null) {
            if (es.endsWith("zz")) return es.equals("quizz") || es.equals("whizz") ? es.substring(0, es.length() - 1) : es;
            if (es.length() < 3) return es.equals("ax") ? "axe" : s;                               // axes, shes
            if (es.endsWith("sh") || es.endsWith("ss") || es.endsWith("x") || es.endsWith("tz")) return es;
            if (es.endsWith("ch")) return CHE.contains(s) ? s : es;                                // aches → ache
            if (es.endsWith("o")) return OE.contains(s) ? s : es;                                  // echoes → echo, shoes → shoe
            if (S_WORDS.contains(es)) return es;                                                   // focuses → focus
            return s;                                                                              // uses, realizes, makes
        }
        // famous, focus, basis, this are whole words; of the words in -us and -is only a few are a form
        if (w.endsWith("us") || w.endsWith("is")) return U_I_FORMS.contains(w) || w.endsWith("eaus") ? s : w;
        return s;
    }

    /** A vowel letter of a stem: a e i o u, y after a consonant (type), not the u of qu or of gu + vowel (guide). */
    private static boolean vowelAt(String r, int i) {
        if (i < 0 || i >= r.length()) return false;
        char c = r.charAt(i);
        if (c == 'y') return i > 0 && !vowel(r.charAt(i - 1));
        if (c == 'u' && i > 0 && (r.charAt(i - 1) == 'q' || r.charAt(i - 1) == 'g' && i + 1 < r.length() && vowel(r.charAt(i + 1)))) return false;
        return vowel(c);
    }

    private static int syllables(String r) {
        int k = 0;
        for (int i = 0; i < r.length(); i++) if (vowelAt(r, i) && !vowelAt(r, i - 1)) k++;
        return k;
    }

    private static boolean noE(String r) {
        if (NO_E.contains(r)) return true;
        for (String pre : PREFIXES) if (r.startsWith(pre) && NO_E.contains(r.substring(pre.length()))) return true;
        return false;
    }

    private static boolean against(String r) {
        if (AGAINST.contains(r)) return true;
        for (String pre : PREFIXES) if (r.startsWith(pre) && AGAINST.contains(r.substring(pre.length()))) return true;
        return false;
    }

    /**
     * The verb whose -ed/-ing form has this stem: stopp → stop, mak → make, decid → decide, visit → visit.
     * {@code ed}: the ending was -ed (singed is singe, singing is sing).
     */
    private static String undo(String r, boolean ed) {
        int n = r.length();
        if (n < 2) return r;
        char c = r.charAt(n - 1), b = r.charAt(n - 2);
        if (r.endsWith("ck") && CK.contains(r.substring(0, n - 1))) return r.substring(0, n - 1);   // panick → panic
        String e = r + "e";
        if (c == b && !vowel(c)) {                                             // a doubled consonant: stopp, add, pass, travell
            String one = r.substring(0, n - 1);
            if (c == 'l') {
                if (DOUBLE.contains(one) || L_DOUBLE.contains(one)) return one;
                if (syllables(r) < 2) return r;                                // call, fill
                for (String w : LL) if (r.endsWith(w)) return r;               // install, retell, refill
                return r.endsWith("ell") || r.endsWith("all") || r.endsWith("ill") ? one : r;
            }
            if (c == 's') return S_DOUBLE.contains(one) ? one : r;             // focuss(ed), gass(ed); pass, canvass
            if (c == 'f') return r;                                            // stuff
            if (c == 'z') return one.equals("quiz") || one.equals("whiz") ? one : r;
            return OWN_DOUBLE.contains(r) ? r : one;
        }
        if (E_STEMS.contains(r)) return e;
        if (c == 'u') return b == 'a' || b == 'o' ? r : e;                     // argu, continu, rescu, queu; plateau
        if (c == 'o' && ed && OE.contains(e)) return e;                        // canoed, shoed; echoed
        if (vowel(c) || "ywxhjqf".indexOf(c) >= 0) return r;                   // agree, echo, ski, play, show, fix, watch
        if (c == 'c') return noE(r) ? r : e;                         // danc, notic, forc
        if (c == 'v') return e;                                                // arriv, lov, solv
        if (c == 'z') return b == 't' ? r : e;                                 // realiz, bronz; waltz
        if (c == 's') return noE(r) ? r : e;                         // caus, us, clos, nurs, collaps
        if (c == 'g') {
            if (b == 'n') return NGE.contains(r) || ed && r.equals("sing") ? e : r;       // chang; belong, hang
            return vowelAt(r, n - 2) || b == 'r' || b == 'd' || b == 'l' ? e : r;         // manag, charg, judg, bulg
        }
        if (!vowelAt(r, n - 2)) return c == 'l' && "bcdfgkpstz".indexOf(b) >= 0 ? e : r;  // handl, settl; start, curl
        if ("bdklmnprt".indexOf(c) < 0) return r;
        if (vowelAt(r, n - 3))                                                 // two vowels: need, rain, repeat; create
            return VV_E.contains(r) || r.endsWith("iat") || r.endsWith("uat") ? e : r;
        if (syllables(r) < 2) return e;                                        // mak, hop, typ: a short verb would double
        // two or more syllables: by the ending, with the words that go against it
        boolean withE;
        String end = r.substring(n - 2);
        switch (c) {
            case 'd': case 'b': case 'k': withE = true; break;                                 // decid, describ, provok
            case 'm': withE = !end.equals("om") && !end.equals("em") && !r.endsWith("gram"); break;   // assum; blossom
            case 'n': withE = end.equals("in") || end.equals("un"); break;                     // examin; open, abandon
            case 'p': withE = end.equals("ap") || b == 'y'; break;                             // escap; develop, gossip
            case 'r': withE = end.equals("ir") || end.equals("ur"); break;                     // requir, secur; offer, honor
            case 't': withE = end.equals("at") || end.equals("ut"); break;                     // creat, execut; visit, target
            default: withE = end.equals("ul") || b == 'y'; break;                              // schedul; travel, signal
        }
        return withE != against(r) ? e : r;
    }
}
