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
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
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
        plurals();
        persian();
        forms();
        lastPart();
        phrases();
        everydayWords();
        spokenPersian();
        persianEndings();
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
        // an adjective with its ending before the noun made of it, but not die Liebe, der Junge
        for (String w : "alte arme deutsche einzelne fremde kriminelle obdachlose süße frische enge".split(" "))
            eq("adjective noun", kinds(now(w, null)), w + " is the adjective, then the noun");
        for (String w : "junge liebe".split(" ")) ok(kinds(now(w, null)).startsWith("noun"), w + " is the noun");
        // what nearly everybody means by the small letters comes first
        String[][] verbs = {{"macht", "machen"}, {"habe", "haben"}, {"hast", "haben"}, {"muss", "müssen"}, {"würde", "werden"}, {"sucht", "suchen"}};
        for (String[] x : verbs) {
            Lookup l = now(x[0], null);
            eq(x[1], l == null ? null : l.baseForm, x[0] + " is of " + x[1] + " first");
            // (würde has an entry of its own: werden, then "would", then die Würde)
            eq(x[0].equals("würde") ? "verb verb noun" : "verb noun", kinds(l), x[0] + ": the verb, then the noun");
        }
        ok(kinds(now("fahrt", null)).startsWith("noun"), "fahrt is die Fahrt, not \"ihr fahrt\"");
        // both words in the dictionary: the small one, as typed
        eq("eat", first(now("essen", null), Lang.EN), "essen is the verb");
        eq("poor", first(now("arm", null), Lang.EN), "arm is the adjective");
        eq("arm", first(now("Arm", null), Lang.EN), "Arm is the noun");
        eq("kaufen", now("kauftest", null) == null ? null : now("kauftest", null).baseForm, "kauftest is no Kauf + Test");
        eq("oneself", first(now("selbst", null), Lang.EN), "selbst is the pronoun, no Selbst");
    }

    /** Words of letters, the flat and work that had no entry, each with its first meaning in both directions. */
    private static void everydayWords() {
        String[][] words = {{"Filiale", "branch", "شعبه"}, {"Beleg", "receipt", "رسید"}, {"Warteliste", "waiting list", "لیست انتظار"}, {"immer noch", "still", "هنوز"},
                {"am liebsten", "most of all", "بیشتر از همه"}, {"montags", "on Mondays", "دوشنبه‌ها"}, {"mitten", "in the middle", "در وسط"}, {"falls", "if", "اگر"},
                {"aufrufen", "call", "صدا زدن"}, {"ablaufen", "expire", "منقضی شدن"}, {"zurückzahlen", "pay back", "پس دادن"}, {"möchte", "would like", "خواستن"}};
        for (String[] x : words) {
            Lookup l = now(x[0], Lang.DE);
            eq(x[0] + "|" + x[1] + "|" + x[2], word(l) + "|" + first(l, Lang.EN) + "|" + first(l, Lang.FA), "German " + x[0]);
        }
        String[][] english = {{"there is", "es gibt", "هست"}, {"o'clock", "Uhr", "ساعت"}, {"you've", "du hast", "تو داری"}, {"locker", "Schließfach", "کمد قفل‌دار"},
                {"part-time", "in Teilzeit", "پاره‌وقت"}, {"X-ray", "Röntgenbild", "عکس رادیولوژی"}, {"be used to", "gewohnt sein", "عادت داشتن"}, {"renew", "verlängern", "تمدید کردن"}};
        for (String[] x : english) {
            Lookup l = now(x[0], Lang.EN);
            eq(x[0] + "|" + x[1] + "|" + x[2], word(l) + "|" + first(l, Lang.DE) + "|" + first(l, Lang.FA), "English " + x[0]);
        }
        // a word with several translations keeps its most common one from the Persian side too
        String[][] persian = {{"ستون", "Säule"}, {"خوشحال شدن", "sich freuen"}, {"شعبه", "Filiale"}, {"عادت داشتن", "gewohnt sein"}, {"پردازش", "Verarbeitung"},
                // each Persian word goes with the first German one of its entry, so an entry has only those that fit it
                {"مراقب", "wachsam"}, {"مراقب بیمار", "Pflegekraft"}, {"روبه‌راه", "okay"}, {"خوشحال کردن", "erfreuen"}, {"نگهبانی دادن", "bewachen"},
                {"بیدار بودن", "wachen"}, {"پیش رفتن", "vorrücken"}, {"کپک", "Schimmel"}, {"قرص مکیدنی", "Lutschtablette"}, {"عکس رادیولوژی", "Röntgenbild"},
                {"در طول روز", "tagsüber"}, {"بیرون آمدن", "herauskommen"}, {"جزو قیمت", "inbegriffen"}, {"پرستار", "Krankenschwester"}};
        for (String[] x : persian) eq(x[1], first(now(x[0], Lang.FA), Lang.DE), "Persian " + x[0]);
        // a meaning that no entry has as its own is not answered with a near word (a rhombus is no cough sweet)
        for (String w : new String[]{"لوزی", "اسب سفید", "به پایان رسیدن", "روزها", "اشعه‌ی ایکس", "استعلام کردن", "معلوم شدن", "شامل",
                "ناگهان باز شدن", "پرداخت معوقه", "غیرمعمول"}) {
            Lookup l = now(w, Lang.FA);
            String de = first(l, Lang.DE);
            ok(de == null || !"Lutschtablette Schimmel ablaufen tagsüber Röntgenbild abfragen herauskommen inbegriffen aufspringen Nachzahlung ungewohnt".contains(de), w + " is not " + de);
        }
        eq("be dropped", first(now("حذف شدن", Lang.FA), Lang.EN), "wegfallen, with the English that means it");
        ok(kinds(now("wache", null)).startsWith("noun"), "wache is die Wache, no form of wach");
        ok(first(now("abnehmen", Lang.DE), Lang.EN).equals("lose weight"), "abnehmen: the first meaning stays");
    }

    /** English words with a capital stay English, German nouns with theirs are the noun first. */
    private static void capitals() {
        for (String w : "Food City Phone Weekend Movie Police Summer Country Rain Turkey Dentist Player Dress".split(" ")) {
            Lookup l = now(w, null);
            eq(Lang.EN, l == null ? null : l.source, w + " is English");
        }
        for (String w : "Bank Art Tor Hand Kind Rat Gift Start Manager Not".split(" ")) {
            Lookup l = now(w, null);
            eq(Lang.DE, l == null ? null : l.source, w + " is German for someone learning it");
        }
        // a German noun is not read as English because the dictionary lacks it: better nothing than "lack" for der Lack
        for (String w : "Mode Taste Lack Quote Slip Wink These Matte Moor Halter Beet Tick Tube Patron Turner Ass Dung Lid Billion".split(" ")) {
            Lookup l = now(w, null);
            ok(l == null || l.source == Lang.DE, w + " is a German noun");
            eq(Lang.DE, r.forLearner(w) == Lang.EN ? Lang.EN : Lang.DE, w + " is not asked for as English");
        }
        eq("PIN", first(now("PIN", Lang.EN), Lang.DE), "PIN is no needle");
        eq("Nadel", first(now("pin", Lang.EN), Lang.DE), "pin is one");
        eq("noun", kinds(now("Miss", Lang.EN)).split(" ")[0], "Miss Smith: the title first");
        eq("verb", kinds(now("miss", Lang.EN)).split(" ")[0], "to miss");
        for (String w : "Fahrt Gefallen Tat Falle Stand Fliege Last Würde".split(" ")) ok(kinds(now(w, Lang.DE)).startsWith("noun"), w + " is the noun");
        ok(kinds(now("Habe", Lang.DE)).startsWith("verb"), "Habe is of haben");
        eq("nett", first(now("Nice", Lang.EN), Lang.DE), "Nice is no city first");
        eq("sagen", first(now("Say", Lang.EN), Lang.DE), "Say");
    }

    /** The plural of a noun is the noun, not the small word with the same letters, which comes after it. */
    private static void plurals() {
        String[][] cases = {{"Tränen", "Träne", "tear"}, {"Falten", "Falte", "wrinkle"}, {"Wetten", "Wette", "bet"}, {"Fragen", "Frage", "question"}, {"Arbeiten", "Arbeit", "work"},
                {"Reisen", "Reise", "trip"}, {"Regeln", "Regel", "rule"}, {"Zahlen", "Zahl", "number"},
                {"Nerven", "Nerv", "nerve"}, {"Listen", "Liste", "list"}, {"Tagen", "Tag", "day"}, {"Gründen", "Grund", "reason"}, {"Grüßen", "Gruß", null},
                {"Fingern", "Finger", "finger"}};
        for (String[] x : cases) {
            for (Lang f : new Lang[]{null, Lang.DE}) {
                Lookup l = now(x[0], f);
                eq(x[1], l == null ? null : l.baseForm, x[0] + " is of " + x[1] + ", language " + f);
                ok(kinds(l).startsWith("noun") && kinds(l).endsWith("verb"), x[0] + ": the noun, then the verb: " + kinds(l));
                if (x[2] != null) eq(x[2], first(l, Lang.EN), x[0]);
            }
        }
        // the rare verbs stunden, firmen, wellen have no entry: the plural alone
        String[][] alone = {{"Stunden", "Stunde", "hour"}, {"Firmen", "Firma", "company"}, {"Wellen", "Welle", "wave"}, {"Türken", "Türke", "Turk"}};
        for (String[] x : alone) {
            for (Lang f : new Lang[]{null, Lang.DE}) {
                eq(null, now(x[0], f), x[0] + " has no entry of its own, language " + f);
                Lookup l = r.offlineBase(x[0], f, 0);
                eq(x[1], word(l), x[0] + " is of " + x[1] + ", language " + f);
                eq(x[2], first(l, Lang.EN), x[0]);
                eq("noun", kinds(l), x[0] + ": only the noun");
            }
        }
        for (String w : "fragen arbeiten reisen regeln zahlen".split(" ")) ok(kinds(now(w, Lang.DE)).startsWith("verb"), w + " typed small is the verb");
        // hardly ever the plural of die Bleibe, die Lache, die Melde, der Weg, das Gehör
        for (String w : "Bleiben Lachen Melden Beten Schneiden Gehören Wachsen Halten Streichen Wegen Links".split(" ")) {
            eq(null, r.nounFirst(w), w + " is no plural first");
            ok(!kinds(now(w, Lang.DE)).startsWith("noun"), w + ": " + kinds(now(w, Lang.DE)));
        }
        // in a text: the verb only where its person follows at the beginning of a sentence
        String[][] verb = {{"Fragen Sie Ihren Arzt.", "Fragen"}, {"Guten Tag! Stellen Sie sich bitte vor.", "Stellen"}, {"„Arbeiten wir morgen?“", "Arbeiten"}};
        for (String[] x : verb) ok(Resolver.opensWithVerb(x[0], x[1]), x[0]);
        String[][] noun = {{"Haben Sie noch Fragen?", "Fragen"}, {"Fragen und Antworten", "Fragen"}, {"Ihre Fragen beantworten wir gern.", "Fragen"},
                {"Stunden später kam er.", "Stunden"}, {"Welche Fragen Sie auch haben", "Fragen"}, {null, "Fragen"}};
        for (String[] x : noun) ok(!Resolver.opensWithVerb(x[0], x[1]), "no verb: " + x[0]);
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
        // at the start of a sentence a verb, a pronoun, an adjective come before the old dative of a noun, or a rare noun
        String[][] first = {{"Seine", "sein"}, {"Brauche", "brauchen"}, {"Kaufe", "kaufen"}, {"Koche", "kochen"}, {"Laufe", "laufen"}, {"Lande", "landen"},
                {"Starte", "starten"}, {"Schlafe", "schlafen"}, {"Tanze", "tanzen"}, {"Warte", "warten"}, {"Gute", "gut"},
                // the plural hardly anybody means, but die Teile, die Briefe
                {"Steige", "steigen"}, {"Beginne", "beginnen"}, {"Halte", "halten"}, {"Putze", "putzen"}, {"Teile", "Teil"}, {"Briefe", "Brief"},
                {"Hause", "Haus"}, {"Tage", "Tag"}, {"Tische", "Tisch"}, {"Briefe", "Brief"}, {"Spiele", "Spiel"},
                {"Worten", "Wort"}, {"Werken", "Werk"}, {"Bossen", "Boss"}, {"Kerlen", "Kerl"}, {"Romanen", "Roman"}, {"Seilen", "Seil"}, {"Keksen", "Keks"},
                {"Standen", "stehen"}, {"Verstanden", "verstehen"}, {"Seinen", "sein"}, {"Klatschen", null}, {"Hecken", "Hecke"}, {"ausdrucken", null}};
        for (String[] x : first) eq(x[1], word(r.offlineBase(x[0], Lang.DE, 0)), "offline base of " + x[0]);
        String[][] own = {{"hers", "her"}, {"ours", "our"}, {"theirs", "their"}, {"yours", "your"}, {"its", "it"}, {"older", "old"}, {"quieter", "quiet"}, {"bigger", "big"}};
        for (String[] x : own) {
            Lookup l = now(x[0], Lang.EN);
            eq(x[1], l != null ? x[1] : word(r.offlineBase(x[0], Lang.EN, 0)), x[0]);
        }
    }

    /** The last part of a compound is said to be a part, never the word itself. */
    private static void lastPart() {
        String[][] parts = {{"Sprachkurs", "Kurs"}, {"Gesundheitsamt", "Amt"}, {"Nachtruhe", "Ruhe"}, {"Haustür", "Tür"}, {"Krankenstation", "Station"}};
        for (String[] x : parts) {
            Resolver.LastPart p = r.lastPart(x[0]);
            eq(x[1], p == null ? null : p.base, "last part of " + x[0]);
            ok(!r.forms(x[0], Lang.DE).contains(x[1]), x[0] + " is no form of " + x[1]);
            eq(null, r.offlineBase(x[0], Lang.DE, 0), "no base for " + x[0]);
        }
        for (String w : "fassungsloser Fassungsloser Ahnungsloser Wohnungsloser hirnloser".split(" ")) eq(null, now(w, null), w + " is no kind of loser");
        for (String w : "Hoffmann Dortmund Freiburg Pastor Generator Transporter Niederlanden James wetter fassungsloser hirnloser Ahnungsloser ohrfeige Neurosen".split(" ")) eq(null, r.lastPart(w), w + " is no compound");
    }

    /** Forms of several words, and English phrasal verbs. */
    private static void phrases() {
        String[][] cases = {{"sich umziehen", "umziehen"}, {"ich ziehe mich um", "sich umziehen"}, {"rufe an", "anrufen"}, {"habe gekauft", "kaufen"},
                {"ich freue mich", "sich freuen"}, {"freut", "sich freuen"}, {"die Häuser", "Haus"}, {"am schönsten", "schön"}, {"got up", "get up"}, {"looking for", "look for"},
                {"he goes", "go"}, {"du bist", "sein"}, {"ich hätte", "haben"}, {"er würde", "werden"}, {"ich trank", "trinken"}, {"he fell", "fall"},
                {"he wounded", "wound"}, {"the houses", "house"}, {"می روم", "رفتن"}, {"رفته بودم", "رفتن"}, {"خواهم رفت", "رفتن"}, {"خانه ها", "خانه"},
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
        // the first German and the first Persian word mean the same
        String[][] both = {{"run out of", "nicht mehr haben", "تمام کردن"}, {"keep up", "beibehalten", "ادامه دادن"}, {"pick up", "abholen", "دنبال کسی رفتن"},
                {"hurry up", "sich beeilen", "عجله کردن"}, {"switch on", "einschalten", "روشن کردن"}, {"switch off", "ausschalten", "خاموش کردن"},
                {"look at", "ansehen", "نگاه کردن به"}, {"wait for", "warten auf", "منتظر ماندن"}, {"listen to", "zuhören", "گوش دادن به"},
                {"get along with", "sich verstehen mit", "کنار آمدن با"}, {"get married", "heiraten", "ازدواج کردن"}};
        for (String[] x : both) eq(x[1] + " " + x[2], first(now(x[0], null), Lang.DE) + " " + first(now(x[0], null), Lang.FA), x[0]);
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

    /** Words shown under another one only because they look like it with an ending, and those that really have one. */
    private static void persianEndings() {
        String[][] cases = {{"متهمان", "متهم"}, {"زندانیان", "زندانی"}, {"قربانیان", "قربانی"}, {"شورشیان", "شورشی"}, {"مسیحیان", "مسیحی"},
                {"یونانیان", "یونانی"}, {"مردمان", "مردم"}, {"کجای", "کجا"}, {"فردای", "فردا"}, {"خونمون", "خانه"}, {"خونتون", "خانه"}, {"خونشون", "خانه"},
                {"خونت", "خون"}, {"بسیاری", "بسیار"}, {"هزاران", "هزار"}, {"صدها", "صد"}, {"آنان", "آنها"}, {"ببرش", "بردن"}, {"بخورش", "خوردن"},
                {"دربارش", "درباره"}, {"بندم", "بستن"}, {"بندی", "بستن"},
                // these stay right
                {"کارتان", "کار"}, {"خوشتان", "خوش"}, {"خدایان", "خدا"}, {"دانشجویان", "دانشجو"}, {"پرندگان", "پرنده"}, {"دوستان", "دوست"}, {"منظورت", "منظور"},
                {"دلم", "دل"}, {"دوستش", "دوست"}, {"مادرشان", "مادر"}, {"غذاهای", "غذا"}, {"باتری‌ای", "باتری"}, {"بچه‌ای", "بچه"}};
        for (String[] x : cases) eq(x[1], word(r.offlineBase(x[0], null, 0)), "offline base of " + x[0]);
        for (String w : ("درویش متانت طاقت دلالت بابت باستان کریم آبراهام استوارت بوستون ماریان والت معرفت خلافت سودان شبان دیوان نیایش میلان "
                + "رسمیت مسیحیت موجودیت مواظبت معاونت بگوش").split(" "))
            eq(null, word(r.offlineBase(w, null, 0)), w + " has no ending");
    }

    private static String near(String typed) {
        List<Spelling.Candidate> c = new java.util.ArrayList<>(Spelling.candidates(typed.matches("[A-Za-zÄÖÜäöüß]+") ? en : fa, typed, 2));
        if (!Text.hasPersian(typed)) c.addAll(Spelling.candidates(de, typed, 2));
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
        // eated is a mistake for ate, writting no form of "writ", "to com" or "rune", and Weter, Muter are not wetter, more mute
        String[][] forms = {{"eated", "eat"}, {"buyed", "buy"}, {"writed", "write"}, {"runned", "run"}, {"thier", "their"}, {"writting", "writing"}, {"comming", "coming"}, {"runing", "running"}, {"techer", "teacher"}, {"Weter", "Wetter"}, {"Muter", "Mutter"}};
        for (String[] x : forms) {
            eq(null, word(r.offlineBase(x[0], null, 0)), x[0] + " is no form");
            eq(x[1], near(x[0]), x[0]);
        }
        eq("Kuchen", near("kichen"), "kichen: the closest, though kochen is almost as close");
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
