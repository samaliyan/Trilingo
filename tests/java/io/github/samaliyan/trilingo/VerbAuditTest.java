package io.github.samaliyan.trilingo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Regression checks of the verb audit: English base forms (decided → decide, not decid), prefixed and rarer
 * irregular verbs, and Persian nouns in -دن/-تن, ب- in compound verbs, the past continuous and causatives.
 * Run from the project root, like the other tests of tests/run_core.sh.
 */
public final class VerbAuditTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL: " + what + " — expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String ASSETS = "app/src/main/assets/";
    static final String Z = PersianVerbs.Z;

    public static void main(String[] args) throws Exception {
        englishLemmas();
        englishRoundTrip();
        englishIrregular();
        englishSpelling();
        persianNouns();
        persianCompounds();
        persianForms();
        persianStems();
        lookups();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ English

    /** Item 1: the base form of a regular form is a word. */
    static void englishLemmas() {
        String[][] x = {
                // the silent e comes back
                {"decided", "decide"}, {"changed", "change"}, {"danced", "dance"}, {"arrived", "arrive"},
                {"noticed", "notice"}, {"created", "create"}, {"caused", "cause"}, {"continued", "continue"},
                {"used", "use"}, {"using", "use"}, {"deciding", "decide"}, {"changing", "change"}, {"creating", "create"},
                {"continuing", "continue"}, {"believed", "believe"}, {"received", "receive"}, {"realized", "realize"},
                {"organised", "organise"}, {"managed", "manage"}, {"judged", "judge"}, {"charged", "charge"},
                {"argued", "argue"}, {"rescued", "rescue"}, {"queued", "queue"}, {"closed", "close"}, {"raised", "raise"},
                {"increased", "increase"}, {"promised", "promise"}, {"nursed", "nurse"}, {"collapsed", "collapse"},
                {"handled", "handle"}, {"settled", "settle"}, {"struggling", "struggle"}, {"cycled", "cycle"},
                {"invited", "invite"}, {"excited", "excite"}, {"united", "unite"}, {"completed", "complete"},
                {"deleted", "delete"}, {"promoted", "promote"}, {"devoted", "devote"}, {"executed", "execute"},
                {"educated", "educate"}, {"appreciated", "appreciate"}, {"graduated", "graduate"}, {"provided", "provide"},
                {"included", "include"}, {"invaded", "invade"}, {"exploded", "explode"}, {"described", "describe"},
                {"provoked", "provoke"}, {"assumed", "assume"}, {"welcomed", "welcome"}, {"examined", "examine"},
                {"imagined", "imagine"}, {"postponed", "postpone"}, {"escaped", "escape"}, {"prepared", "prepare"},
                {"compared", "compare"}, {"required", "require"}, {"admired", "admire"}, {"ignored", "ignore"},
                {"explored", "explore"}, {"secured", "secure"}, {"measured", "measure"}, {"interfered", "interfere"},
                {"scheduled", "schedule"}, {"compiled", "compile"}, {"inhaled", "inhale"}, {"consoled", "console"},
                {"guided", "guide"}, {"quoted", "quote"}, {"typed", "type"}, {"liked", "like"}, {"hoped", "hope"},
                {"making", "make"}, {"wasted", "waste"}, {"tasted", "taste"}, {"breathed", "breathe"}, {"ached", "ache"},
                {"aged", "age"}, {"owed", "owe"}, {"dyed", "dye"}, {"singed", "singe"}, {"singeing", "singe"},
                {"lunged", "lunge"}, {"arranged", "arrange"}, {"challenged", "challenge"}, {"bronzed", "bronze"},
                // no e where there is none
                {"visited", "visit"}, {"opened", "open"}, {"added", "add"}, {"adding", "add"}, {"passed", "pass"},
                {"needed", "need"}, {"started", "start"}, {"played", "play"}, {"happened", "happen"},
                {"listened", "listen"}, {"limited", "limit"}, {"edited", "edit"}, {"offered", "offer"},
                {"entered", "enter"}, {"covered", "cover"}, {"remembered", "remember"}, {"developed", "develop"},
                {"abandoned", "abandon"}, {"questioned", "question"}, {"mentioned", "mention"}, {"honored", "honor"},
                {"monitored", "monitor"}, {"targeted", "target"}, {"marketed", "market"}, {"pivoted", "pivot"},
                {"piloted", "pilot"}, {"combated", "combat"}, {"gossiped", "gossip"}, {"murmured", "murmur"},
                {"blossomed", "blossom"}, {"repeated", "repeat"}, {"rained", "rain"}, {"looked", "look"},
                {"appeared", "appear"}, {"avoided", "avoid"}, {"waited", "wait"}, {"belonged", "belong"},
                {"hanged", "hang"}, {"singing", "sing"}, {"bringing", "bring"}, {"wanted", "want"}, {"helped", "help"},
                {"watched", "watch"}, {"fixed", "fix"}, {"showed", "show"}, {"stayed", "stay"}, {"echoed", "echo"},
                {"agreed", "agree"}, {"freed", "free"}, {"skiing", "ski"}, {"skied", "ski"}, {"curled", "curl"},
                {"focused", "focus"}, {"focussed", "focus"}, {"biased", "bias"}, {"synced", "sync"},
                {"waltzed", "waltz"}, {"kissed", "kiss"}, {"stuffed", "stuff"}, {"buzzed", "buzz"},
                // doubled consonants
                {"stopped", "stop"}, {"running", "run"}, {"planned", "plan"}, {"begged", "beg"},
                {"travelling", "travel"}, {"travelled", "travel"}, {"cancelled", "cancel"}, {"traveled", "travel"},
                {"controlled", "control"}, {"compelled", "compel"}, {"rebelled", "rebel"}, {"called", "call"},
                {"filled", "fill"}, {"installed", "install"}, {"fulfilled", "fulfill"}, {"enrolled", "enroll"},
                {"quizzed", "quiz"}, {"quizzing", "quiz"}, {"panicked", "panic"}, {"erred", "err"},
                // -s
                {"quizzes", "quiz"}, {"focuses", "focus"}, {"echoes", "echo"}, {"goes", "go"}, {"shoes", "shoe"},
                {"realizes", "realize"}, {"sizes", "size"}, {"uses", "use"}, {"causes", "cause"}, {"watches", "watch"},
                {"aches", "ache"}, {"passes", "pass"}, {"fixes", "fix"}, {"studies", "study"}, {"unties", "untie"},
                {"untied", "untie"}, {"untying", "untie"}, {"dies", "die"}, {"dying", "die"}, {"makes", "make"},
                {"focus", "focus"}, {"bonus", "bonus"}, {"famous", "famous"}, {"various", "various"},
                {"basis", "basis"}, {"analysis", "analysis"}, {"news", "news"}, {"series", "series"},
                // the second past of regular verbs
                {"learnt", "learn"}, {"burnt", "burn"}, {"dreamt", "dream"}, {"spelt", "spell"},
                // as before
                {"went", "go"}, {"studied", "study"}, {"is", "be"}, {"has", "have"}, {"does", "do"}, {"made", "make"}};
        for (String[] p : x) eq(p[1], EnglishVerbs.lemma(p[0]), "lemma " + p[0]);
    }

    /** Verbs whose forms are also the forms of another verb or word (bathed is bathe, weed is a weed). */
    static final Set<String> TWO_WAYS = new HashSet<>(Arrays.asList("bath", "pee", "wee", "pie", "rendezvous", "thou"));

    static final String COMMON = "accept achieve act add admire admit advise afford agree allow announce answer appear apply "
            + "argue arrange arrive ask attack avoid bake base beg behave believe belong boil borrow brush burn call cancel care "
            + "carry cause celebrate change chase check clean clear climb close collect compare complain complete consider "
            + "contain continue control cook copy count cover create cross cry dance decide deliver describe design destroy "
            + "develop die disagree discover discuss divide doubt dress drop dry earn educate employ end enjoy enter escape "
            + "examine excite exercise exist expect explain explore fail fill finish fix focus follow force gather guess guide "
            + "handle happen hate help hope hug hurry identify ignore imagine improve include increase inform injure invite "
            + "join joke jump kick kill kiss knock laugh learn lie like limit listen live lock look love manage mark marry "
            + "match measure mention miss mix move name need notice obey offer open order organize own pack paint park pass "
            + "pick plan play please point practise prefer prepare press pretend prevent print produce promise protect "
            + "provide pull push question quiz race rain raise reach realize receive recognize reduce refuse regret relax "
            + "remain remember remove repair repeat replace reply report rescue rest return rush save scream search seem "
            + "serve settle shape share shout sign ski smell smile smoke solve sound start stay stop study succeed suggest "
            + "supply support suppose surprise talk taste thank tie touch train travel treat trust try turn type unite use "
            + "visit vote wait walk want warn wash waste watch welcome whisper wish wonder work worry";

    /** Item 1: the forms the conjugation makes lead back to the verb. */
    static void englishRoundTrip() throws Exception {
        TreeSet<String> verbs = new TreeSet<>(Arrays.asList(COMMON.split(" ")));
        int own = verbs.size();
        for (String line : Files.readAllLines(Paths.get(ASSETS + "dict_en.txt"), StandardCharsets.UTF_8)) {
            String[] p = line.split("\t");
            String w = p[0].toLowerCase(Locale.ROOT);
            if (!w.matches("[a-z]{2,}")) continue;
            for (int i = 1; i < p.length; i++) if (p[i].matches("(de|fa)=(.*;)?verb:.*")) verbs.add(w);
        }
        ok(verbs.size() > own + 1000, "verbs of the dictionary: " + verbs.size());
        int bad = 0;
        for (String v : verbs) {
            if (TWO_WAYS.contains(v) || EnglishVerbs.isModal(v)) continue;
            Conjugation c = Conjugation.of(Lang.EN, v);
            if (c == null) continue;
            String third = c.tense("Present").form(2), past = EnglishVerbs.past(v), pp = EnglishVerbs.participle(v), ing = EnglishVerbs.ing(v);
            for (String f : new String[]{past, pp, ing, third}) {
                if (v.equals(EnglishVerbs.lemma(f))) continue;
                if (v.equals("be")) continue;                    // "is" is the third person, not "bes"
                if (bad++ < 40) System.out.println("FAIL: round trip " + v + " → " + f + " → " + EnglishVerbs.lemma(f));
            }
        }
        eq(0, bad, "forms that do not lead back to their verb");
    }

    static String info(Conjugation c, String label) {
        for (Conjugation.Info i : c.info) if (i.label.equals(label)) return i.value;
        return null;
    }

    static void forms(String verb, String past, String participle) {
        Conjugation c = Conjugation.of(Lang.EN, verb);
        ok(c != null, verb + " is conjugated");
        if (c == null) return;
        eq(past, info(c, "Past"), verb + " past");
        eq(participle, info(c, "Participle"), verb + " participle");
    }

    /** Items 2 and 3: irregular verbs with a prefix, and the rarer irregular verbs. */
    static void englishIrregular() {
        String[][] x = {
                {"overtake", "overtook", "overtaken"}, {"undo", "undid", "undone"}, {"redo", "redid", "redone"},
                {"undergo", "underwent", "undergone"}, {"foresee", "foresaw", "foreseen"},
                {"misunderstand", "misunderstood", "misunderstood"}, {"withhold", "withheld", "withheld"},
                {"rebuild", "rebuilt", "rebuilt"}, {"mislead", "misled", "misled"}, {"rewrite", "rewrote", "rewritten"},
                {"repay", "repaid", "repaid"}, {"rethink", "rethought", "rethought"}, {"oversleep", "overslept", "overslept"},
                {"rerun", "reran", "rerun"}, {"reset", "reset", "reset"}, {"input", "input", "input"},
                {"withstand", "withstood", "withstood"}, {"uphold", "upheld", "upheld"}, {"retell", "retold", "retold"},
                {"resell", "resold", "resold"}, {"resend", "resent", "resent"}, {"overspend", "overspent", "overspent"},
                {"overhear", "overheard", "overheard"}, {"rewind", "rewound", "rewound"},
                {"overthrow", "overthrew", "overthrown"}, {"outgrow", "outgrew", "outgrown"}, {"retake", "retook", "retaken"},
                {"output", "output", "output"}, {"become", "became", "become"}, {"forgive", "forgave", "forgiven"},
                {"forget", "forgot", "forgotten"}, {"understand", "understood", "understood"},
                {"overcome", "overcame", "overcome"}, {"babysit", "babysat", "babysat"}, {"forecast", "forecast", "forecast"},
                // rarer irregular verbs
                {"cast", "cast", "cast"}, {"broadcast", "broadcast", "broadcast"}, {"bid", "bid", "bid"},
                {"shed", "shed", "shed"}, {"thrust", "thrust", "thrust"}, {"cling", "clung", "clung"},
                {"weave", "wove", "woven"}, {"tread", "trod", "trodden"}, {"forsake", "forsook", "forsaken"},
                {"fling", "flung", "flung"}, {"sling", "slung", "slung"}, {"wring", "wrung", "wrung"},
                {"stride", "strode", "stridden"}, {"slay", "slew", "slain"}, {"rid", "rid", "rid"}, {"slit", "slit", "slit"},
                {"beget", "begot", "begotten"},
                // regular verbs that only look like prefix + irregular verb
                {"behave", "behaved", "behaved"}, {"welcome", "welcomed", "welcomed"}, {"relay", "relayed", "relayed"},
                {"relate", "related", "related"}, {"remain", "remained", "remained"}, {"rest", "rested", "rested"},
                {"retire", "retired", "retired"}, {"unite", "united", "united"}, {"outline", "outlined", "outlined"},
                {"uplift", "uplifted", "uplifted"}, {"belie", "belied", "belied"}, {"resent", "resented", "resented"},
                {"miss", "missed", "missed"}, {"belong", "belonged", "belonged"},
                // as before
                {"bring", "brought", "brought"}, {"read", "read", "read"}, {"go", "went", "gone"},
                // a hyphen: the last part is the verb
                {"baby-sit", "baby-sat", "baby-sat"}, {"spoon-feed", "spoon-fed", "spoon-fed"},
                {"double-check", "double-checked", "double-checked"}};
        for (String[] p : x) forms(p[0], p[1], p[2]);
        eq("rerunning", EnglishVerbs.ing("rerun"), "rerun doubles like run");
        eq("resetting", EnglishVerbs.ing("reset"), "reset doubles like set");
        eq("inputting", EnglishVerbs.ing("input"), "input doubles like put");
        eq("undoes", EnglishVerbs.third("undo"), "undo: undoes");
        eq("Irregular", info(Conjugation.of(Lang.EN, "overtake"), "Type"), "overtake is irregular");
        eq("Regular", info(Conjugation.of(Lang.EN, "behave"), "Type"), "behave is regular");
        String[][] back = {{"undid", "undo"}, {"undone", "undo"}, {"rebuilt", "rebuild"}, {"overtook", "overtake"},
                {"misunderstood", "misunderstand"}, {"withheld", "withhold"}, {"underwent", "undergo"}, {"rewritten", "rewrite"},
                {"clung", "cling"}, {"woven", "weave"}, {"slain", "slay"}, {"trod", "tread"}, {"forsaken", "forsake"},
                {"undoes", "undo"}, {"rerunning", "rerun"},
                // words of their own
                {"resent", "resent"}, {"missing", "miss"}, {"behaved", "behave"}, {"relayed", "relay"}};
        for (String[] p : back) eq(p[1], EnglishVerbs.lemma(p[0]), "lemma " + p[0]);
        eq("undo", EnglishVerbs.irregularPast("undid"), "undid: past of undo");
        eq(null, EnglishVerbs.irregularPast("resent"), "resent is a verb of its own");
        eq(null, EnglishVerbs.knownLemma("resent"), "resent is no sure form of resend");
        eq("rebuild", EnglishVerbs.knownLemma("rebuilt"), "rebuilt for sure");
        // the list for the exercises keeps to the common verbs
        List<String> learn = EnglishVerbs.irregularVerbs();
        ok(learn.contains("go") && learn.contains("write") && learn.contains("understand"), "the irregular verbs to learn");
        ok(!learn.contains("rebroadcast") && !learn.contains("beget") && !learn.contains("overtake") && !learn.contains("cast"),
                "the irregular verbs to learn: without the rare and the prefixed ones");
    }

    /** Item 3: the spelling of regular forms. */
    static void englishSpelling() {
        eq("quizzed", EnglishVerbs.past("quiz"), "quiz doubles after qu");
        eq("quizzing", EnglishVerbs.ing("quiz"), "quizzing");
        eq("quizzes", EnglishVerbs.third("quiz"), "quizzes");
        eq("singeing", EnglishVerbs.ing("singe"), "singeing keeps its e");
        eq("singing", EnglishVerbs.ing("sing"), "singing");
        eq("changing", EnglishVerbs.ing("change"), "changing");
        eq("buzzes", EnglishVerbs.third("buzz"), "buzzes");
        eq("goes", EnglishVerbs.third("go"), "goes");
        eq("does", EnglishVerbs.third("do"), "does");
        eq("echoes", EnglishVerbs.third("echo"), "echoes");
        eq("tattoos", EnglishVerbs.third("tattoo"), "tattoos");
        eq("radios", EnglishVerbs.third("radio"), "radios");
        String[][] past = {{"emit", "emitted"}, {"transmit", "transmitted"}, {"rebel", "rebelled"}, {"expel", "expelled"},
                {"defer", "deferred"}, {"program", "programmed"}, {"unplug", "unplugged"}, {"overlap", "overlapped"},
                {"outwit", "outwitted"}, {"visit", "visited"}, {"open", "opened"}, {"offer", "offered"},
                {"reckon", "reckoned"}, {"return", "returned"}, {"repeat", "repeated"}, {"relax", "relaxed"},
                {"stop", "stopped"}, {"quit", "quit"}, {"equip", "equipped"}, {"focus", "focused"}, {"travel", "traveled"}};
        for (String[] p : past) eq(p[1], EnglishVerbs.past(p[0]), "past of " + p[0]);
    }

    // ------------------------------------------------------------------ Persian

    static String form(String verb, String tense, int i) {
        Conjugation c = Conjugation.of(Lang.FA, verb);
        return c == null || c.tense(tense) == null ? null : c.tense(tense).form(i);
    }

    static String imperative(String verb) {
        Conjugation c = Conjugation.of(Lang.FA, verb);
        return c == null || c.tense("Imperative") == null ? null : String.join(", ", c.tense("Imperative").forms);
    }

    /** Item 4: nouns in -دن / -تن are no verbs. */
    static void persianNouns() {
        for (String w : new String[]{"بدن", "گردن", "متن", "لندن", "تمدن", "معدن", "آبستن", "خویشتن", "زبان بدن"}) {
            eq(null, Conjugation.of(Lang.FA, w), "a noun, not a verb: " + w);
            eq(null, Verbs.infinitive(Lang.FA, w), "no infinitive: " + w);
            ok(!PersianVerbs.isVerbInfinitive(w), "isVerbInfinitive: " + w);
            ok(!PersianVerbs.isInfinitive(w), "isInfinitive: " + w);
        }
        for (String w : new String[]{"رفتن", "بردن", "گشتن", "دیدن", "کردن", "خریدن", "رساندن", "کاشتن", "برگشتن", "حرف زدن",
                "کار کردن", "نوشتاردن"})
            ok(Conjugation.of(Lang.FA, w) != null && PersianVerbs.isInfinitive(w), "still a verb: " + w);
    }

    /** Item 5: ب- in the subjunctive and imperative of compound verbs. */
    static void persianCompounds() {
        eq("حرف بزنم", form("حرف زدن", "Subjunctive", 0), "حرف زدن subjunctive");
        eq("حرف بزن, حرف بزنید", imperative("حرف زدن"), "حرف زدن imperative");
        eq("یاد بگیرم", form("یاد گرفتن", "Subjunctive", 0), "یاد گرفتن subjunctive");
        eq("یاد بگیر, یاد بگیرید", imperative("یاد گرفتن"), "یاد گرفتن imperative");
        eq("از دست بده, از دست بدهید", imperative("از دست دادن"), "از دست دادن imperative");
        eq("از دست بدهم", form("از دست دادن", "Subjunctive", 0), "از دست دادن subjunctive");
        eq("به دست بیاورم", form("به دست آوردن", "Subjunctive", 0), "به دست آوردن subjunctive");
        eq("به دست بیاور, به دست بیاورید", imperative("به دست آوردن"), "به دست آوردن imperative");
        eq("فرو بروم", form("فرو رفتن", "Subjunctive", 0), "فرو رفتن subjunctive");
        eq("فرو برو, فرو بروید", imperative("فرو رفتن"), "فرو رفتن imperative");
        eq("به دنیا بیا, به دنیا بیایید", imperative("به دنیا آمدن"), "به دنیا آمدن imperative");
        eq("اتفاق بیفتد", form("اتفاق افتادن", "Subjunctive", 2), "اتفاق افتادن subjunctive");
        // the present keeps می, the other tenses are as before
        eq("حرف می" + Z + "زنم", form("حرف زدن", "Present", 0), "حرف زدن present");
        eq("حرف زدم", form("حرف زدن", "Simple past", 0), "حرف زدن past");
        // light verbs: no ب
        eq("کار کنم", form("کار کردن", "Subjunctive", 0), "کار کردن subjunctive");
        eq("کار کن, کار کنید", imperative("کار کردن"), "کار کردن imperative");
        eq("تمام شوم", form("تمام شدن", "Subjunctive", 0), "تمام شدن subjunctive");
        eq("تمام شو, تمام شوید", imperative("تمام شدن"), "تمام شدن imperative");
        eq("استفاده نمایم", form("استفاده نمودن", "Subjunctive", 0), "استفاده نمودن subjunctive");
        // preverbs: no ب
        eq("برگردم", form("برگشتن", "Subjunctive", 0), "برگشتن subjunctive");
        eq("برگرد, برگردید", imperative("برگشتن"), "برگشتن imperative");
        eq("بازگردم", form("بازگشتن", "Subjunctive", 0), "بازگشتن subjunctive");
        eq("فراگیرم", form("فراگرفتن", "Subjunctive", 0), "فراگرفتن subjunctive");
        eq("دریابم", form("دریافتن", "Subjunctive", 0), "دریافتن subjunctive");
        eq("بردارم", form("برداشتن", "Subjunctive", 0), "برداشتن subjunctive");
        // داشتن and بودن
        eq("دوست داشته باشم", form("دوست داشتن", "Subjunctive", 0), "دوست داشتن subjunctive");
        eq("دوست دارم", form("دوست داشتن", "Present", 0), "دوست داشتن present");
        eq("آماده باشم", form("آماده بودن", "Subjunctive", 0), "آماده بودن subjunctive");
        eq("آماده هستم", form("آماده بودن", "Present", 0), "آماده بودن present");
        eq("آماده باش, آماده باشید", imperative("آماده بودن"), "آماده بودن imperative");
        eq("باشم", form("بودن", "Subjunctive", 0), "بودن subjunctive");
        // simple verbs
        eq("بروم", form("رفتن", "Subjunctive", 0), "رفتن subjunctive");
        eq("برو, بروید", imperative("رفتن"), "رفتن imperative");
        // درآمدن
        eq("دربیا, دربیایید", imperative("درآمدن"), "درآمدن imperative");
        eq("دربیایم", form("درآمدن", "Subjunctive", 0), "درآمدن subjunctive");
        eq("درمی" + Z + "آیم", form("درآمدن", "Present", 0), "درآمدن present");
        eq("دربیاور, دربیاورید", imperative("درآوردن"), "درآوردن imperative");
    }

    /** Item 6: the past continuous is a form of its verb. */
    static void persianForms() {
        String[][] x = {{"می" + Z + "رفتم", "رفتن"}, {"نمی" + Z + "رفتم", "رفتن"}, {"می" + Z + "رفت", "رفتن"},
                {"میرفتم", "رفتن"}, {"می" + Z + "خواست", "خواستن"}, {"می" + Z + "دانستند", "دانستن"},
                {"نمی" + Z + "کردیم", "کردن"}, {"می" + Z + "خریدم", "خریدن"},
                // as before
                {"می" + Z + "روم", "رفتن"}, {"نمی" + Z + "خورد", "خوردن"}, {"رفتم", "رفتن"}, {"بروید", "رفتن"},
                {"می" + Z + "دانم", "دانستن"}, {"می" + Z + "گویم", "گفتن"}, {"هستم", "بودن"},
                // causatives
                {"می" + Z + "رساند", "رساندن"}, {"رساندم", "رساندن"}, {"برسان", "رساندن"}, {"پوشانده", "پوشاندن"}};
        for (String[] p : x) eq(p[1], PersianVerbs.infinitiveOf(p[0]), p[0] + " → " + p[1]);
        // می + a bare stem is no verb form: a square, shrimp
        for (String w : new String[]{"میدان", "میگو", "میز", "میان", "کتاب", "برهان", "نشان", "نگران", "کاری", "سرود", "بدن"})
            eq(null, PersianVerbs.infinitiveOf(w), "not a verb form: " + w);
    }

    /** Item 7: present stems of causatives and of rarer verbs; a half-space after the word. */
    static void persianStems() {
        String[][] x = {{"رساندن", "می" + Z + "رسانم", "برسانم", "برسان, برسانید"},
                {"فهماندن", "می" + Z + "فهمانم", "بفهمانم", "بفهمان, بفهمانید"},
                {"پوشاندن", "می" + Z + "پوشانم", "بپوشانم", "بپوشان, بپوشانید"},
                {"نشاندن", "می" + Z + "نشانم", "بنشانم", "بنشان, بنشانید"},
                {"کاشتن", "می" + Z + "کارم", "بکارم", "بکار, بکارید"},
                {"آمیختن", "می" + Z + "آمیزم", "بیامیزم", "بیامیز, بیامیزید"},
                {"پیمودن", "می" + Z + "پیمایم", "بپیمایم", "بپیما, بپیمایید"},
                {"سرودن", "می" + Z + "سرایم", "بسرایم", "بسرا, بسرایید"},
                {"برگرداندن", "برمی" + Z + "گردانم", "برگردانم", "برگردان, برگردانید"},
                // as before
                {"خواندن", "می" + Z + "خوانم", "بخوانم", "بخوان, بخوانید"},
                {"ماندن", "می" + Z + "مانم", "بمانم", "بمان, بمانید"},
                {"پرسیدن", "می" + Z + "پرسم", "بپرسم", "بپرس, بپرسید"}};
        for (String[] p : x) {
            eq(p[1], form(p[0], "Present", 0), p[0] + " present");
            eq(p[2], form(p[0], "Subjunctive", 0), p[0] + " subjunctive");
            eq(p[3], imperative(p[0]), p[0] + " imperative");
        }
        eq("آسیب برسانم", form("آسیب رساندن", "Subjunctive", 0), "آسیب رساندن subjunctive");
        // a half-space typed after the word
        Conjugation c = Conjugation.of(Lang.FA, "آمدن" + Z);
        ok(c != null && "آمدن".equals(c.verb), "آمدن + half-space is آمدن");
        eq("آمدن", Verbs.infinitive(Lang.FA, "آمدن" + Z), "infinitive of آمدن + half-space");
        eq("کار کردن", Verbs.infinitive(Lang.FA, "کار کردن" + Z), "infinitive of کار کردن + half-space");
        ok(PersianVerbs.isVerbInfinitive("آمدن" + Z), "آمدن + half-space is an infinitive");
    }

    // ------------------------------------------------------------------ lookups

    static Lookup.Result res(Lang l, String text, String pos, String... terms) {
        List<Lookup.Sense> s = new ArrayList<>();
        if (pos != null) s.add(new Lookup.Sense(pos, Arrays.asList(terms)));
        return new Lookup.Result(l, text, s);
    }

    static Lookup lookup(String q, Lang src, Lookup.Result a, Lookup.Result b) {
        return new Lookup(q, src, Arrays.asList(a, b), "Google Translate", 1, "", "");
    }

    static void lookups() {
        Map<Lang, String> v = Verbs.of(lookup("decided", Lang.EN, res(Lang.DE, "entschieden", "verb", "entscheiden"),
                res(Lang.FA, "تصمیم گرفت", "verb", "تصمیم گرفتن")));
        eq("decide", v.get(Lang.EN), "decided: the verb is decide");
        eq("تصمیم گرفتن", v.get(Lang.FA), "decided: تصمیم گرفتن");
        v = Verbs.of(lookup("focus", Lang.EN, res(Lang.DE, "fokussieren", "verb", "fokussieren"), res(Lang.FA, "تمرکز کردن", "verb", "تمرکز کردن")));
        eq("focus", v.get(Lang.EN), "focus: the verb is focus, not focu");
        v = Verbs.of(lookup("undid", Lang.EN, res(Lang.DE, "rückgängig machen", "verb", "rückgängig machen"), res(Lang.FA, "لغو کردن", "verb", "لغو کردن")));
        eq("undo", v.get(Lang.EN), "undid: the verb is undo");
        v = Verbs.of(lookup("بدن", Lang.FA, res(Lang.EN, "body", "noun", "body"), res(Lang.DE, "Körper", "noun", "Körper")));
        ok(v.isEmpty(), "بدن: a noun, no conjugation " + v);
        v = Verbs.of(lookup("گردن", Lang.FA, res(Lang.EN, "neck", "noun", "neck"), res(Lang.DE, "Hals", "noun", "Hals")));
        ok(v.isEmpty(), "گردن: a noun, no conjugation " + v);
        v = Verbs.of(lookup("رفتن", Lang.FA, res(Lang.EN, "to go", "verb", "go"), res(Lang.DE, "gehen", "verb", "gehen")));
        eq("رفتن", v.get(Lang.FA), "رفتن: a verb");
        eq("go", v.get(Lang.EN), "رفتن: go");
        v = Verbs.of(lookup("آمدن" + Z, Lang.FA, res(Lang.EN, "to come", "verb", "come"), res(Lang.DE, "kommen", "verb", "kommen")));
        eq("آمدن", v.get(Lang.FA), "آمدن + half-space: a verb");
    }
}
