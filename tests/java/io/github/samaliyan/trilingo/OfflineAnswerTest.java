package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

/** What the built-in dictionary answers without internet: the right word, a form of it said so, or nothing. */
public final class OfflineAnswerTest {
    private static final String A = "app/src/main/assets/";
    private static int checks, failures;
    private static Words en, de, fa;
    private static Resolver r;

    public static void main(String[] a) throws IOException {
        en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        fa = Words.read(Lang.FA, new FileInputStream(A + "words_fa.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Dict e = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt")), d = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        r = new Resolver(en, de, nouns, e, d);
        r.phrasal = Phrasal.read(new FileInputStream(A + "phrasal_en.txt"));
        r.learning = Lang.DE;
        smallNouns();
        capitals();
        persian();
        forms();
        lastPart();
        phrases();
        spokenPersian();
        closest();
        articles(nouns);
        topics();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static Lookup now(String typed, Lang l) {
        return r.offline(r.prepare(typed, l, null), false, 0);
    }

    private static String word(Lookup l) {
        return l == null ? null : l.query;
    }

    private static String first(Lookup l, Lang t) {
        return l == null || l.result(t) == null ? null : l.result(t).text;
    }

    private static String kinds(Lookup l) {
        StringBuilder b = new StringBuilder();
        if (l != null) for (Lookup.Sense s : l.results.get(0).senses) b.append(s.pos).append(' ');
        return b.toString().trim();
    }

    /** A German noun typed small is the noun, and the verb or adjective with the same letters is not lost. */
    private static void smallNouns() {
        for (String w : "wetter fahrt teller zeit freund angst zimmer liste reise erde leiter".split(" "))
            eq(Compounds.capital(w), word(now(w, null)), w + " is the noun");
        eq("noun verb", kinds(now("spiel", null)), "spiel: the noun, then spielen");
        eq("noun verb", kinds(now("frage", null)), "frage: the noun, then fragen");
        eq("noun", kinds(now("bett", null)), "bett is no form of beten");
        // what nearly everybody means by the small letters comes first
        String[][] verbs = {{"macht", "machen"}, {"habe", "haben"}, {"hast", "haben"}, {"muss", "müssen"}, {"würde", "werden"}, {"sucht", "suchen"}};
        for (String[] x : verbs) {
            Lookup l = now(x[0], null);
            eq(x[1], l == null ? null : l.baseForm, x[0] + " is of " + x[1] + " first");
            eq("verb noun", kinds(l), x[0] + ": the verb, then the noun");
        }
        ok(kinds(now("fahrt", null)).startsWith("noun"), "fahrt is die Fahrt, not \"ihr fahrt\"");
        // both words in the dictionary: the small one, as typed
        eq("eat", first(now("essen", null), Lang.EN), "essen is the verb");
        eq("poor", first(now("arm", null), Lang.EN), "arm is the adjective");
        eq("arm", first(now("Arm", null), Lang.EN), "Arm is the noun");
        eq("kaufen", now("kauftest", null) == null ? null : now("kauftest", null).baseForm, "kauftest is no Kauf + Test");
        eq(null, now("selbst", null), "selbst is no Selbst");
    }

    /** English words with a capital stay English, German nouns with theirs are the noun first. */
    private static void capitals() {
        for (String w : "Food City Phone Weekend Movie Police Summer Country Rain Turkey Not".split(" ")) {
            Lookup l = now(w, null);
            eq(Lang.EN, l == null ? null : l.source, w + " is English");
        }
        for (String w : "Bank Art Tor Hand Kind Rat Gift Start Manager".split(" ")) {
            Lookup l = now(w, null);
            eq(Lang.DE, l == null ? null : l.source, w + " is German for someone learning it");
        }
        for (String w : "Fahrt Gefallen Tat Falle Stand Fliege Last Würde".split(" ")) ok(kinds(now(w, Lang.DE)).startsWith("noun"), w + " is the noun");
        ok(kinds(now("Habe", Lang.DE)).startsWith("verb"), "Habe is of haben");
        eq("nett", first(now("Nice", Lang.EN), Lang.DE), "Nice is no city first");
        eq("sagen", first(now("Say", Lang.EN), Lang.DE), "Say");
    }

    /** A Persian verb is answered with a verb, and English and German mean the same. */
    private static void persian() {
        for (String w : new String[]{"نگاه کردن", "خواندن", "دویدن", "کشتن", "سوار شدن", "دوست داشتن"}) {
            Lookup l = now(w, null);
            for (Lookup.Result x : l == null ? Collections.<Lookup.Result>emptyList() : l.results)
                eq("verb", x.senses.get(0).pos, w + " in " + x.lang + ": " + x.text);
        }
        String[][] pairs = {{"یکشنبه", "Sunday", "Sonntag"}, {"بهمن", "avalanche", "Lawine"}, {"همسایه", "neighbour", "Nachbar"}, {"رد", "rejection", "Ablehnung"}};
        for (String[] x : pairs) {
            eq(x[1], first(now(x[0], null), Lang.EN), x[0] + " in English");
            eq(x[2], first(now(x[0], null), Lang.DE), x[0] + " in German");
        }
        eq("noun", kinds(now("پاییز", null)).split(" ")[0], "پاییز is a noun (fall)");
        eq("verb", kinds(now("گفتن", null)).split(" ")[0], "گفتن is a verb");
    }

    /** An ending counts only where the word's kind takes it. */
    private static void forms() {
        String[][] none = {{"Nichte", "nicht"}, {"Vorsitzende", "Ende"}, {"ausgelacht", "acht"}, {"fehlenden", "den"}, {"steuerlichen", "lachen"},
                {"daneben", "eben"}, {"insgesamt", "Amt"}, {"vorstellen", "stellen"}};
        for (String[] x : none) ok(!r.bases(x[0], Lang.DE).contains(x[1]), x[0] + " is no form of " + x[1] + ": " + r.bases(x[0], Lang.DE));
        String[][] some = {{"Häusern", "Haus"}, {"Lehrerinnen", "Lehrer"}, {"Köchin", "Koch"}, {"dunkle", "dunkel"}, {"teures", "teuer"}, {"übt", "üben"},
                {"feiert", "feiern"}, {"beschwert", "beschweren"}, {"dauert", "dauern"}, {"Angestellten", "Angestellte"}, {"seinen", "sein"}, {"Listen", "Liste"}};
        for (String[] x : some) ok(r.forms(x[0], Lang.DE).contains(x[1]), x[0] + " is a form of " + x[1] + ": " + r.forms(x[0], Lang.DE));
        String[][] noneEn = {{"James", "jam"}, {"Oliver", "olive"}, {"Parker", "park"}, {"hardly", "hard"}, {"carer", "car"}, {"locker", "lock"}};
        for (String[] x : noneEn) ok(!r.bases(x[0], Lang.EN).contains(x[1]), x[0] + " is no form of " + x[1]);
        String[][] someEn = {{"quickly", "quick"}, {"easily", "easy"}, {"nicest", "nice"}, {"lives", "life"}};
        for (String[] x : someEn) ok(r.forms(x[0], Lang.EN).contains(x[1]), x[0] + " is a form of " + x[1]);
    }

    /** The last part of a compound is said to be a part, never the word itself. */
    private static void lastPart() {
        String[][] parts = {{"Gesundheitsamt", "Amt"}, {"Nachtruhe", "Ruhe"}, {"Haustür", "Tür"}, {"Krankenstation", "Station"}};
        for (String[] x : parts) {
            Resolver.LastPart p = r.lastPart(x[0]);
            eq(x[1], p == null ? null : p.base, "last part of " + x[0]);
            ok(!r.forms(x[0], Lang.DE).contains(x[1]), x[0] + " is no form of " + x[1]);
            eq(null, r.offlineBase(x[0], Lang.DE, 0), "no base for " + x[0]);
        }
        for (String w : "Hoffmann Dortmund Freiburg Pastor Generator Transporter Niederlanden James wetter".split(" ")) eq(null, r.lastPart(w), w + " is no compound");
    }

    /** Forms of several words, and English phrasal verbs. */
    private static void phrases() {
        String[][] cases = {{"sich umziehen", "umziehen"}, {"ich ziehe mich um", "umziehen"}, {"rufe an", "anrufen"}, {"habe gekauft", "kaufen"},
                {"ich freue mich", "sich freuen"}, {"freut", "sich freuen"}, {"die Häuser", "Haus"}, {"am schönsten", "schön"}, {"got up", "get up"}, {"looking for", "look for"},
                {"he goes", "go"}, {"the houses", "house"}, {"می روم", "رفتن"}, {"رفته بودم", "رفتن"}, {"خواهم رفت", "رفتن"}, {"خانه ها", "خانه"},
                {"دوست دارم", "دوست داشتن"}, {"کار می کنم", "کار کردن"}, {"دارم می‌روم", "رفتن"}, {"برمی‌گردم", "برگشتن"}};
        for (String[] x : cases) eq(x[1], word(r.offlineBase(x[0], null, 0)), "offline base of " + x[0]);
        for (String w : new String[]{"gute Idee", "red car", "es geht", "خانه بزرگ"}) eq(null, word(r.offlineBase(w, null, 0)), "no base for " + w);
        String[][] phrasal = {{"get up", "aufstehen", "از خواب بلند شدن"}, {"put on", "anziehen", "پوشیدن"}, {"look for", "suchen", "دنبال چیزی گشتن"},
                {"turn off", "ausschalten", "خاموش کردن"}};
        for (String[] x : phrasal) {
            eq(x[1], first(now(x[0], null), Lang.DE), x[0] + " in German");
            eq(x[2], first(now(x[0], null), Lang.FA), x[0] + " in Persian");
        }
        eq(null, now("get up", Lang.DE), "no German phrasal verb");
    }

    /** Persian as it is said, and nouns with their endings. */
    private static void spokenPersian() {
        String[][] cases = {{"میرم", "رفتن"}, {"می‌میرم", "مردن"}, {"میخوام", "خواستن"}, {"میگه", "گفتن"}, {"نمیدونم", "دانستن"}, {"اومدم", "آمدن"},
                {"میکنه", "کردن"}, {"بذار", "گذاشتن"}, {"برم", "رفتن"}, {"خوندم", "خواندن"}, {"اگه", "اگر"}, {"دیگه", "دیگر"}, {"کجاست", "کجا"},
                {"خونه", "خانه"}, {"نون", "نان"}, {"کتابم", "کتاب"}, {"پدرم", "پدر"}, {"بچه‌هایم", "بچه"}, {"صدایش", "صدا"}, {"پام", "پا"},
                {"نمی‌نوازم", "نواختن"}, {"برداشتم", "برداشتن"},
                {"خونه‌ها", "خانه"}, {"پله‌اش", "پله"}, {"مدرسه‌اش", "مدرسه"}, {"شکست‌های", "شکست"}, {"می کنم", "کردن"}, {"می‌کشم", "کشیدن"}, {"کشتم", "کشتن"}};
        for (String[] x : cases) eq(x[1], word(r.offlineBase(x[0], null, 0)), "offline base of " + x[0]);
        for (String w : new String[]{"سازش", "حکمت", "پوشش", "بنام"}) ok(PersianForms.nouns(w, x -> true).isEmpty() || !r.forms(w, Lang.FA).contains(w.substring(0, w.length() - 1)),
                w + " is no noun with an ending: " + r.forms(w, Lang.FA));
    }

    private static String near(String typed) {
        List<Spelling.Candidate> c = new java.util.ArrayList<>(Spelling.candidates(typed.matches("[A-Za-zÄÖÜäöüß]+") ? en : fa, typed, 1));
        if (!Text.hasPersian(typed)) c.addAll(Spelling.candidates(de, typed, 1));
        c.sort((a, b) -> Double.compare(a.cost, b.cost));
        return r.closest(typed, c);
    }

    /** The closest word only within a sensible distance, and never for a name or a form of a word. */
    private static void closest() {
        eq("friend", near("freind"), "freind");
        eq("Termin", near("Termien"), "Termien");
        // a letter left out of a long word
        String[][] missing = {{"Wohnug", "Wohnung"}, {"Entschuldigng", "Entschuldigung"}, {"Kühlschrak", "Kühlschrank"}, {"definately", "definitely"}};
        for (String[] x : missing) eq(x[1], near(x[0]), x[0]);
        for (String w : "Iran Wednesday Saturday monday quokka Siavash Freind xqzvbn".split(" ")) eq(null, near(w), w + " is no other word");
        eq(null, near("می‌نوازی"), "a verb form is no typo");
    }

    /** der Angestellte, ein Angestellter; no plural for a country. */
    private static void articles(Nouns nouns) {
        for (String[] x : new String[][]{{"Angestellter", "Angestellte"}, {"Erwachsener", "Erwachsene"}, {"Beamter", "Beamte"}, {"Deutscher", "Deutsche"},
                {"Lehrer", "Lehrer"}, {"Kummer", "Kummer"}, {"Haber", "Haber"}, {"Zucker", "Zucker"}})
            eq(x[1], nouns.exact(x[0]).afterArticle(x[0]), "after der: " + x[0]);
        for (String w : "Deutschland Griechenland Englisch Polnisch Französisch".split(" ")) eq(null, nouns.lookup(w), w + " has no article");
        ok(nouns.lookup("Goldfisch") != null && nouns.lookup("Haustür") != null, "compounds still have one");
    }

    /** A group is found through a translation only when its word is what the lookup means. */
    private static void topics() throws IOException {
        Topics t = Topics.read(new FileInputStream(A + "topics.txt"));
        for (String w : new String[]{"Leiter", "سوار شدن", "Paket"}) {
            Lookup l = now(w, null);
            ok(l != null && t.find(l).isEmpty(), w + " is in no group: " + (l == null ? "" : names(t.find(l))));
        }
        ok(!t.find(now("Hund", null)).isEmpty(), "Hund is an animal");
    }

    private static String names(List<Topics.Hit> hs) {
        StringBuilder b = new StringBuilder();
        for (Topics.Hit h : hs) b.append(h.topic.id).append(' ').append(h.word.in(Lang.EN)).append("; ");
        return b.toString();
    }

    private static void ok(boolean x, String what) {
        eq(true, x, what);
    }

    private static void eq(Object want, Object got, String what) {
        checks++;
        if (want == null ? got != null : !want.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + want + "> got <" + got + ">");
        }
    }
}
