package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * The dictionary form of Persian words as they are said and written every day, for an answer without internet: spoken
 * verbs and words (میرم → رفتن, اگه → اگر, خونه → خانه), nouns with their endings (کتابم, دوستات, بچه‌هایش) and verb forms of
 * several words (رفته بودم, خواهم رفت, کار می‌کنم). Pure Java.
 */
final class PersianForms {
    private PersianForms() {
    }

    private static final String Z = PersianVerbs.Z;

    /** Spoken words and what is written for them. */
    private static final Map<String, String> WORDS = new HashMap<>();
    /** Spoken present stems (می + stem + ending) and past stems with the verb. */
    private static final Map<String, String> PRESENT = new HashMap<>(), PAST = new HashMap<>();
    /** Forms without می, or with ب, that are spelled like something else. */
    private static final Map<String, String> VERBS = new HashMap<>();

    static {
        put(WORDS, "اون آن اونا آنها اونها آنها اینا اینها ایناها اینجا اینه این اونه آن چیه چه کیه چه_کسی کیا چه_کسی کجاست کجا کجاس کجا "
                + "کجان کجا چطوره چطور چطوری چطور چجوری چطور اگه اگر دیگه دیگر دیگری دیگر یه یک یکم کمی یه‌کم کمی واسه برای همش همه همشون همه "
                + "همه‌اش همه منو من تورو تو مارو ما شمارو شما اونو آن اینو این باهام با باهات با باهاش با دوس دوست اینجوری این‌طور "
                + "خونمون خانه خونتون خانه خونشون خانه خالت خاله مدرست مدرسه رابطت رابطه دربارت درباره دربارش درباره شماست شما شیکم شکم سالیان سال "
                + "مردمان مردم بسیاری بسیار هزاران هزار صدها صد آنان آنها اونجا آنجا اونجوری آن‌طور هیشکی هیچ_کس هیچکی هیچ_کس هیچیم هیچ آخه آخر حالاها حالا بلیط بلیت اطاق اتاق طهران تهران");
        put(PRESENT, "ر رفتن خوا خواستن گ گفتن ا آمدن آ آمدن د دادن دون دانستن تون توانستن ش شدن ذار گذاشتن زار گذاشتن ار آوردن آر آوردن "
                + "خون خواندن مون ماندن شین نشستن رسون رساندن شور شستن ترسون ترساندن");
        put(PAST, "اومد آمدن یومد آمدن خوند خواندن تونست توانستن دونست دانستن موند ماندن رسوند رساندن ترسوند ترساندن فهموند فهماندن");
        put(VERBS, "داره داشتن دارن داشتن دارین داشتن نداره داشتن ندارن داشتن ندارین داشتن هستن بودن هستین بودن هستش بودن نیس بودن نیستن بودن "
                + "باشه بودن باشن بودن باشین بودن برم رفتن بری رفتن بره رفتن بریم رفتن برین رفتن برید رفتن برن رفتن بدم دادن بدی دادن بده دادن "
                + "بدیم دادن بدین دادن ندم دادن ندی دادن نده دادن بشم شدن بشه شدن بشیم شدن بشن شدن نشم شدن نشه شدن بشین نشستن بشینم نشستن بشینه نشستن "
                + "بیام آمدن بیای آمدن بیاد آمدن بیایم آمدن بیاین آمدن بیان آمدن نیام آمدن نیاد آمدن");
        // the others with ب and ن: بگم, نذاری, بیاره, بتونیم; بذار, نیار, بخون
        for (String s : new String[]{"گ", "خوا", "ذار", "زار", "یار", "دون", "تون", "خون", "مون"}) {
            String inf = s.equals("یار") ? "آوردن" : PRESENT.get(s);
            for (String pre : new String[]{"ب", "ن"}) {
                for (String end : new String[]{"م", "ی", "ه", "یم", "ین", "ن", "ید"}) VERBS.put(pre + s + end, inf);
                if (s.endsWith("ار") || s.equals("خون")) VERBS.put(pre + s, inf);
            }
        }
        VERBS.remove("نگه");                   // نگه داشتن
    }

    private static void put(Map<String, String> map, String pairs) {
        String[] w = pairs.split(" ");
        for (int i = 0; i < w.length; i += 2) map.put(w[i].replace(Z, ""), w[i + 1].replace('_', ' '));
    }

    /** The personal endings as they are said: میرم, میری, میره, میریم, میرین, میرن; میاد, میخواد. */
    private static final Set<String> END = new HashSet<>(java.util.Arrays.asList("م", "ی", "ه", "یم", "ین", "ن", "ید", "د"));

    /**
     * The written word or the infinitive of a spoken form (میرم → رفتن, never مردن; نمیدونم → دانستن, اومدم → آمدن, میکنه → کردن,
     * خونه → خانه); null for others. {@code word}: whether the dictionary has a word.
     */
    static String spoken(String text, Predicate<String> word) {
        String s = Text.unifyPersian(Text.clean(text)).replace(Z, "");
        if (s.contains(" ") || s.length() < 2) return null;
        String x = WORDS.get(s);
        if (x == null) x = verb(s);
        if (x != null) return x;
        // ن and م after a long a are said with و: نون, خونه, خیابون, آروم
        for (String[] e : new String[][]{{"ونه", "انه"}, {"ون", "ان"}, {"وم", "ام"}})
            if (s.endsWith(e[0]) && s.length() > (e[0].equals("وم") ? 3 : e[0].length()) && !WHOLE.contains(s)) {
                String b = s.substring(0, s.length() - e[0].length()) + e[1];
                if (word.test(b)) return b;
            }
        return null;
    }

    /** The infinitive of a spoken verb form in one word, or null. */
    static String verb(String text) {
        String s = Text.unifyPersian(Text.clean(text)).replace(Z, "");
        String v = VERBS.get(s);
        return v != null ? v : spokenVerb(s);
    }

    private static String spokenVerb(String s) {
        for (String pre : new String[]{"نمی", "می", "ن", ""}) {
            if (!s.startsWith(pre)) continue;
            String rest = s.substring(pre.length());
            for (Map.Entry<String, String> p : PAST.entrySet())                     // اومدم, نمیتونستم, نخوند
                if (rest.startsWith(p.getKey()) && (rest.equals(p.getKey()) || END.contains(rest.substring(p.getKey().length())))) return p.getValue();
            if (pre.length() < 2) continue;
            for (Map.Entry<String, String> p : PRESENT.entrySet()) {
                if (!rest.startsWith(p.getKey())) continue;
                String stem = p.getKey(), end = rest.substring(stem.length());
                // میاد and میخواد have a د; میرد is written (he dies), میدید is می‌دید (saw)
                if (END.contains(end) && (!end.equals("د") || stem.equals("ا") || stem.equals("آ") || stem.equals("خوا"))
                        && !(stem.equals("د") && end.equals("ید"))) return p.getValue();
            }
        }
        // the other verbs with the spoken endings: میخوره → می‌خورد, نمیکنن → نمی‌کنند, بخورین → بخورید
        for (String[] e : new String[][]{{"ه", "د"}, {"ین", "ید"}, {"ن", "ند"}})
            if (s.matches("(ن?می|ب).{3,}") && s.endsWith(e[0])) {
                String inf = PersianVerbs.infinitiveOf(s.substring(0, s.length() - e[0].length()) + e[1]);
                if (inf != null) return inf;
            }
        return null;
    }

    // ------------------------------------------------------------------ nouns with endings

    /** Short nouns the possessive endings are read after (سرم has its own entry; دلم, پام). */
    private static final Set<String> SHORT = new HashSet<>(java.util.Arrays.asList("سر", "دل", "پا", "مو", "لب", "تن", "شب", "جا", "کت", "زن", "رو", "خط", "حق"));

    private static final String[] PLURAL = {"ها", "های", "هایی", "هایم", "هایت", "هایش", "هایمان", "هایتان", "هایشان",
            "هام", "هات", "هاش", "هامون", "هاتون", "هاشون", "هامان", "هاتان", "هاشان"};
    private static final String[] OWN = {"مان", "تان", "شان", "مون", "تون", "شون", "م", "ت", "ش"};

    /**
     * The words a noun with an ending may be of, best first: the plural (کتاب‌هایم), the owner (کتابم, بچه‌ام, پام, صدایش). Only
     * when {@code noun} says the rest is a noun or an adjective.
     */
    static List<String> nouns(String text, Predicate<String> noun) {
        List<String> out = new ArrayList<>();
        String s = Text.unifyPersian(Text.clean(text));
        String u = s.replace(Z, "").replace(" ", "");
        // پله‌اش is پله + اش, no پل + ها + ش
        int h = s.indexOf("ه" + Z + "ا");
        if (h > 0) {
            add(out, s.substring(0, h + 1).replace(Z, ""), noun, 2);
            return out;
        }
        // a word of its own is not taken apart (شهامت is no شهام + ت, درویش no درو + یش)
        if (WHOLE.contains(u)) return out;
        // یان only after a vowel: دانشجویان → دانشجو, آقایان → آقا, but زندانیان is زندانی + ان
        if (!s.contains(" ") && u.matches(".+[او]یان")) add(out, u.substring(0, u.length() - 3), noun, 3);
        for (String p : PLURAL) if (u.endsWith(p)) add(out, u.substring(0, u.length() - p.length()), noun, 2);
        if (s.contains(" ")) return out;
        // گان: پرندگان → پرنده
        if (u.endsWith("گان")) add(out, u.substring(0, u.length() - 3) + "ه", noun, 3);
        for (String e : OWN) {
            if (!u.endsWith(e)) continue;
            String b = u.substring(0, u.length() - e.length());
            if (b.length() < 2) continue;
            char last = b.charAt(b.length() - 1);
            // written ه‌ام, ایم: بچه‌ام, صدایم
            if (last == 'ا' && b.length() > 2 && b.charAt(b.length() - 2) == 'ه') add(out, b.substring(0, b.length() - 1), noun, 3);
            if (last == 'ی' && b.length() > 2 && "او".indexOf(b.charAt(b.length() - 2)) >= 0) add(out, b.substring(0, b.length() - 1), noun, 3);
            // شخصیت (person) is no شخصی + ت, موافقت no موافق + ت: nouns made with -یت and the like
            if (e.equals("ت") && (last == 'ی' && !b.endsWith("یی") && !s.contains(Z) || u.matches("م.ا.[^ت]ت"))) continue;
            // after a long vowel only the short words are said so (پام, موت); بنام is no بنا + م
            if (e.length() == 1 && "او".indexOf(last) >= 0 && !SHORT.contains(b)) continue;
            add(out, b, noun, 3);
        }
        return out;
    }

    /**
     * Whether a word is a plural in -ان of what is left (متهمان: متهم, no مته + مان), which comes before the other endings.
     * Not when it is rather an owner's ending after a word of its own: کارتان is کار + تان.
     */
    static boolean plural(String u, Predicate<String> noun) {
        if (!u.endsWith("ان") || u.length() < 5 || WHOLE.contains(u) || !noun.test(u.substring(0, u.length() - 2))) return false;
        // آقایان is آقا + یان, also where آقای has a meaning of its own
        if (u.matches(".+[او]یان") && noun.test(u.substring(0, u.length() - 3))) return false;
        if (!u.endsWith("تان") && !u.endsWith("شان")) return true;
        String own = u.substring(0, u.length() - 3);
        return !noun.test(own) && !(own.matches(".+[او]ی") && noun.test(own.substring(0, own.length() - 1)));      // پیدایشان
    }

    /** A word of its own that only looks like a noun with an ending. */
    static boolean whole(String word) {
        return WHOLE.contains(Text.unifyPersian(Text.clean(word)).replace(Z, ""));
    }

    /** Words that only look like a noun with an ending. */
    private static final Set<String> WHOLE = new HashSet<>();

    static {
        // words the dictionaries lack, found by reading what the 20,000 most common Persian words were shown under
        for (String w : ("بابت طاقت ضربت پرست تاست مارکت دلالت معرفت بندرت فرمت خلافت تراست متانت پینت روست منزلت گذارش نرمش پولیش درویش نیایش "
                + "دارش برهم کریم ماتم توتم گردهم نمودم باستان بوستان دیوان کلان ارگان عمران دامان گذران ابدان شتابان دوان لنگان چرخان خانمان "
                + "شبان کتمان رایگان دیگان کران بتنهایی نمی دون بگوش بدوش بیادش تابان").split(" ")) WHOLE.add(w);
        for (String w : ("والت استوارت هالت افرایم آبراهام میلان هرمان ریلان سودان اشکان اصلان شیبان بوسان رحمان سومان ریگان ماریان بوستون میلتون "
                + "نورتون هوستون والتون دانتون ماری بیلی مهدی هالی کیتی جینی لیزی بتی مارسی "
                + "نازی لوسی جکی فرانکی مایکی کتی رمی دیسی وینچی ویکتوری استونی پارسی فران").split(" ")) WHOLE.add(w);      // names
        for (String w : ("حکمت رحمت نعمت خلقت فطرت طبیعت سازش پوشش گردش بخشش پیدایش ریزش بارش کاهش تابش سنجش خورش پرورش لغزش جهش وزش رویش "
                + "قامت حالت دولت ملت صورت قدرت فرصت مدت شدت شهرت منفعت جمعیت").split(" ")) WHOLE.add(w);
    }

    private static void add(List<String> out, String b, Predicate<String> noun, int min) {
        if ((b.length() >= min || SHORT.contains(b)) && !out.contains(b) && noun.test(b)) out.add(b);
    }

    // ------------------------------------------------------------------ several words

    /**
     * What a form written in several words is of, best first: می روم, رفته بودم, خواهم رفت, دارم می‌روم → رفتن; کار می‌کنم,
     * دوست دارم, زندگی کرده بودم → کار کردن, دوست داشتن …; کتاب ها → کتاب. {@code verb}: the infinitive of a one-word form.
     */
    static List<String> phrase(String text, UnaryOperator<String> verb, Predicate<String> noun) {
        List<String> out = new ArrayList<>();
        String whole = verb.apply(text);
        if (whole != null) {
            out.add(whole);
            return out;
        }
        String q = Text.unifyPersian(Text.clean(text)).replaceAll("(^| )(ن?می) ", "$1$2" + Z)
                .replaceAll(" (ها(ی|یی|یم|یت|یش|یمان|یتان|یشان)?)$", Z + "$1").replaceAll("ه (ام|ای|ایم|اید|اند)$", "ه" + Z + "$1");
        String[] w = q.split(" ");
        int n = w.length;
        if (n == 1) {
            String v = verb.apply(q);
            if (v != null) out.add(v);
            else out.addAll(nouns(q, noun));
            return out;
        }
        if (n > 4) return out;
        String last = w[n - 1], prev = w[n - 2];
        String inf = null;
        int used = 1;
        if (prev.matches("ن?خواه(م|ی|د|یم|ید|ند)")) {                                 // خواهم رفت
            inf = verb.apply(last + "م");
            used = 2;
        } else if (prev.endsWith("ه") && last.matches("ن?بود(م|ی|یم|ید|ند)?|باش(م|ی|د|یم|ید|ند)|است|نیست")) {   // رفته بودم
            inf = verb.apply(prev + Z + "ام");
            used = 2;
        } else if (last.startsWith("می") && "داشتن".equals(PersianVerbs.infinitiveOf(prev))) {   // دارم می‌روم
            inf = verb.apply(last);
            used = 2;
        } else {
            inf = verb.apply(last);
            if (inf == null) inf = PersianVerbs.infinitiveOfBare(last);
        }
        if (inf == null) return out;
        StringBuilder before = new StringBuilder();
        for (int i = 0; i < n - used; i++) before.append(w[i]).append(' ');
        // the compound verb itself (کار کردن); the simple verb only when nothing stands before it
        out.add(before + inf);
        return out;
    }
}
