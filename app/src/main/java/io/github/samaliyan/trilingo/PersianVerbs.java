package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persian verb conjugation, offline. The past stem comes from the infinitive (رفتن → رفت); the present stem
 * comes from a built-in list (رفتن → رو) or the -یدن rule (پرسیدن → پرس). Compound verbs (کار کردن) and
 * verbs with a preverb (برگشتن) are handled. Pure Java.
 */
final class PersianVerbs {
    private PersianVerbs() { }

    /** Zero-width non-joiner (half-space) between می and the verb, and before -ام/-ای … */
    static final String Z = String.valueOf((char) 0x200C);
    static final String[] PERSONS = {"من", "تو", "او", "ما", "شما", "آن" + Z + "ها"};
    static final String[] IMP_PERSONS = {"تو", "شما"};
    private static final String[] END = {"م", "ی", "د", "یم", "ید", "ند"};
    private static final String[] PAST_END = {"م", "ی", "", "یم", "ید", "ند"};
    private static final String[] PERFECT_END = {Z + "ام", Z + "ای", " است", Z + "ایم", Z + "اید", Z + "اند"};
    private static final String[] FUTURE = {"خواهم", "خواهی", "خواهد", "خواهیم", "خواهید", "خواهند"};

    /** infinitive | present stem | imperative stem (only where it differs) */
    private static final String[] DATA = {
            "آمدن|آی|آ", "آوردن|آور", "آموختن|آموز", "آراستن|آرا", "آزمودن|آزما", "آسودن|آسا", "آفریدن|آفرین",
            "افتادن|افت", "افروختن|افروز", "افزودن|افزا", "انداختن|انداز", "اندوختن|اندوز", "ایستادن|ایست",
            "بافتن|باف", "بردن|بر", "بستن|بند", "پختن|پز", "پذیرفتن|پذیر", "پرداختن|پرداز", "پنداشتن|پندار",
            "پیوستن|پیوند", "تاختن|تاز", "توانستن|توان", "جستن|جوی|جو", "چیدن|چین", "خاستن|خیز", "خواستن|خواه",
            "خواندن|خوان", "خوردن|خور", "خفتن|خواب", "دادن|ده", "داشتن|دار", "دانستن|دان", "دوختن|دوز",
            "دیدن|بین", "ربودن|ربا", "راندن|ران", "رستن|ره", "رفتن|رو", "ریختن|ریز", "زدن|زن", "زیستن|زی",
            "ساختن|ساز", "ستودن|ستا", "سپردن|سپار", "سوختن|سوز", "شدن|شو", "شستن|شوی", "شکستن|شکن",
            "شکفتن|شکف", "شمردن|شمار", "شناختن|شناس", "شنیدن|شنو", "فرستادن|فرست", "فرمودن|فرما",
            "فروختن|فروش", "فریفتن|فریب", "فشردن|فشار", "کاستن|کاه", "کردن|کن", "کشتن|کش", "کندن|کن",
            "گذاشتن|گذار", "گذشتن|گذر", "گرفتن|گیر", "گریختن|گریز", "گریستن|گری", "گزیدن|گزین", "گشتن|گرد",
            "گشودن|گشا", "گفتن|گوی|گو", "گماشتن|گمار", "ماندن|مان", "مردن|میر", "نشستن|نشین", "نگریستن|نگر",
            "نمودن|نما", "نوشتن|نویس", "نهادن|نه", "یافتن|یاب", "بودن|باش", "باختن|باز",
    };
    private static final Map<String, String[]> TABLE = new LinkedHashMap<>();

    static {
        for (String row : DATA) {
            String[] f = row.split("\\|");
            TABLE.put(f[0], f);
        }
    }

    /**
     * Less common verbs, as {@link #DATA}: conjugated like the others, but their forms are not looked for in a
     * text, because their stems are mostly other words (کار work, سرود anthem, تاب, مان, گزار).
     */
    private static final String[] MORE = {
            "کاشتن|کار", "آمیختن|آمیز", "پیمودن|پیما", "سرودن|سرا", "نواختن|نواز", "شکافتن|شکاف", "آزردن|آزار",
            "آلودن|آلا", "آویختن|آویز", "آکندن|آکن", "افراشتن|افراز", "افکندن|افکن", "اندودن|اندا", "انگاشتن|انگار",
            "انگیختن|انگیز", "تافتن|تاب", "رشتن|ریس", "زادن|زای|زا", "زدودن|زدا", "ستردن|ستر", "سرشتن|سرش",
            "شتافتن|شتاب", "شنفتن|شنو", "غنودن|غنو", "فرسودن|فرسا", "مانستن|مان", "نگاشتن|نگار", "هشتن|هل",
            "ویراستن|ویرا", "پالودن|پالا", "پراکندن|پراکن", "پروردن|پرور", "پژمردن|پژمر", "پیراستن|پیرا",
            "کوفتن|کوب", "گداختن|گداز", "گزاردن|گزار", "گذاردن|گذار", "گستردن|گستر", "گسستن|گسل", "گسیختن|گسل",
            "بیختن|بیز", "انباشتن|انبار", "کافتن|کاو", "روفتن|روب", "آشفتن|آشوب", "فزودن|فزا", "بخشودن|بخشا",
            "سودن|سا", "شنودن|شنو", "درودن|درو", "گشادن|گشا", "افسردن|افسر", "سپوختن|سپوز",
    };
    private static final Map<String, String[]> EXTRA = new LinkedHashMap<>();

    static {
        for (String row : MORE) {
            String[] f = row.split("\\|");
            if (!TABLE.containsKey(f[0])) EXTRA.put(f[0], f);
        }
    }

    /** The row of a built-in verb, common or not; null for other words. */
    private static String[] row(String inf) {
        String[] e = TABLE.get(inf);
        return e != null ? e : EXTRA.get(inf);
    }

    private static final String[] PREVERBS = {"باز", "فرو", "فرا", "بر", "در", "ور"};

    /** Common causative verbs in -اندن (present stem in -ان: رساندن → رسان), whose forms are looked for in a text. */
    private static final java.util.Set<String> CAUSATIVE = new java.util.HashSet<>(java.util.Arrays.asList(
            "رساندن", "فهماندن", "پوشاندن", "نشاندن", "خواباندن", "ترساندن", "دواندن", "چرخاندن", "خنداندن", "پراندن",
            "لرزاندن", "جوشاندن", "چسباندن", "کشاندن", "گذراندن", "گرداندن", "سوزاندن", "شکاندن", "خوراندن",
            "نوشاندن", "رقصاندن", "چشاندن", "پیچاندن", "چکاندن", "خشکاندن", "کوچاندن", "گنجاندن",
            "جنباندن", "غلتاندن", "رنجاندن", "تکاندن", "گریاندن", "چپاندن", "قبولاندن", "شناساندن", "خاراندن",
            "خیساندن", "پوساندن", "ترکاندن", "شوراندن"));

    /** Words in -دن / -تن that are no verb: nouns, adjectives and names (بدن body, متن text, لندن London). */
    private static final java.util.Set<String> NOT_VERBS = new java.util.HashSet<>(java.util.Arrays.asList(
            "بدن", "گردن", "لندن", "تمدن", "معدن", "معادن", "متمدن", "متن", "بتن", "آبستن", "خویشتن", "فروتن", "کودن",
            "کرگدن", "چدن", "آنتن", "کارتن", "ساتن", "بولتن", "ماراتن", "پادتن", "تنگستن", "کتن", "لادن", "عدن", "اردن",
            "جردن", "جوردن", "گوردن", "گلدن", "آتن", "واشنگتن", "واشینگتن", "نیوتن", "منهتن", "مانهاتن", "کریستن",
            "مارتن", "هوتن", "بایدن", "هایدن", "لیدن", "آیدن", "ایدن", "درسدن", "کمدن", "هولدن", "لیندن", "بریتن",
            "کاپیتن", "همیلتن", "هیلتن", "میلتن", "پرینستن", "تهمتن", "پیلتن", "برتن", "پوتن", "لدن", "مدن", "متدین"));

    /** Verb split into: words before it (کار in کار کردن), preverb (بر in برگشتن) and the simple verb. */
    static final class Parts {
        String before = "", preverb = "", verb, presentStem, imperativeStem;
    }

    /** Common regular verbs in -یدن (present stem = infinitive without یدن: خریدن → خر). */
    private static final java.util.Set<String> REGULAR = new java.util.HashSet<>(java.util.Arrays.asList(
            "خریدن", "پرسیدن", "رسیدن", "کشیدن", "فهمیدن", "خوابیدن", "ترسیدن", "دویدن", "بخشیدن", "پوشیدن",
            "رقصیدن", "چرخیدن", "خندیدن", "جنگیدن", "بوسیدن", "پریدن", "لرزیدن", "نامیدن", "کوشیدن", "جوشیدن",
            "چسبیدن", "دزدیدن", "گردیدن", "طلبیدن", "خشکیدن", "بلعیدن", "کوبیدن", "نوشیدن", "ورزیدن", "رنجیدن",
            "سنجیدن", "تابیدن", "باریدن", "درخشیدن", "چشیدن", "لغزیدن", "پاشیدن", "تراشیدن", "غلتیدن", "مالیدن",
            "نالیدن", "وزیدن", "چکیدن", "خزیدن", "تپیدن", "پسندیدن", "جنبیدن", "دمیدن", "چریدن", "بوییدن",
            "کوچیدن", "خمیدن", "شوریدن", "رهیدن", "لیسیدن", "مکیدن", "گنجیدن", "تنیدن", "چاپیدن"));

    /** Verbs with the preverb در (درآمدن، دریافتن); درخشیدن is not one. */
    private static final java.util.Set<String> DAR = new java.util.HashSet<>(java.util.Arrays.asList(
            "درآمدن", "دریافتن", "درگذشتن", "درآوردن", "درافتادن", "درماندن", "دررفتن", "درگرفتن"));

    /**
     * The infinitive of a conjugated Persian verb form, or null: رفتم → رفتن, می‌روم → رفتن, نمی‌خورد → خوردن,
     * نرفتم → رفتن, بروید → رفتن, خریدم → خریدن, هستم → بودن. Verbs of the table and common regular -یدن verbs.
     */
    static String infinitiveOf(String form) {
        return infinitiveOf(form, null);
    }

    /** As {@link #infinitiveOf(String)}; {@code known} (the word list) also accepts other regular -یدن verbs. */
    static String infinitiveOf(String form, java.util.function.Predicate<String> known) {
        if (form == null) return null;
        String s = Text.unifyPersian(Text.clean(form)).replace(Z, "");
        if (s.contains(" ") || s.length() < 2 || !Text.hasPersian(s)) return null;
        if (TABLE.containsKey(s) || REGULAR.contains(s) || EXTRA.containsKey(s) || CAUSATIVE.contains(s)) return s;
        // to be: هستم، نیستم، است، نیست
        for (String b : new String[]{"هست", "نیست"})
            if (s.startsWith(b) && endsIn(s.substring(b.length()))) return "بودن";
        if (s.equals("است")) return "بودن";
        for (String pre : new String[]{"نمی", "می"})
            if (s.startsWith(pre) && s.length() > pre.length() + 1) {
                // می‌روم, and the past continuous می‌رفتم, می‌رفت; می + a bare stem is no form (میدان is a square)
                String rest = s.substring(pre.length()), r = fromPresent(rest, false, known, false, true);
                return r != null ? r : fromPast(rest, known);
            }
        String r = fromPast(s, known);                                         // رفتم: past stem رفت
        if (r == null) r = fromPresent(s, true, known);                       // دارم، باشم (no می)
        if (r == null && s.startsWith("ن") && s.length() > 2) {               // نرفتم، نخور، نروید
            r = fromPast(s.substring(1), known);
            if (r == null) r = fromPrefixed(s.substring(1), known);
            if (r == null && s.startsWith("نیا")) r = fromPrefixed("آ" + s.substring(3), known);
            if (r == null && s.startsWith("نی")) r = fromPrefixed("ا" + s.substring(2), known);
        }
        if (r == null && s.startsWith("ب") && s.length() > 2) {               // بروید، بخور، بیاور، بینداز
            r = fromPrefixed(s.substring(1), known);
            if (r == null && s.startsWith("بیا")) r = fromPrefixed("آ" + s.substring(3), known);
            if (r == null && s.startsWith("بی")) r = fromPrefixed("ا" + s.substring(2), known);
        }
        return r;
    }

    /**
     * The infinitive of a present stem with a personal ending and no می, as the last word of a compound verb's
     * subjunctive (درک کنند → کردن, of درک کردن), or null. Only verbs of the table.
     */
    static String infinitiveOfBare(String form) {
        if (form == null) return null;
        String s = Text.unifyPersian(Text.clean(form)).replace(Z, "");
        for (String end : new String[]{"یم", "ید", "ند", "م", "ی", "د"}) {
            if (!s.endsWith(end) || s.length() - end.length() < 1) continue;
            String stem = s.substring(0, s.length() - end.length());
            for (String[] e : TABLE.values()) if (e[1].equals(stem) && !LITERARY.contains(e[0])) return e[0];
        }
        return null;
    }

    private static final String[] ENDINGS = {"یم", "ید", "ند", "م", "ی", "د", ""};

    /** Literary verbs whose stems are mostly other words today (خواب is خوابیدن, ره a way, نه no). */
    private static final java.util.Set<String> LITERARY = new java.util.HashSet<>(java.util.Arrays.asList(
            "خفتن", "رستن", "نهادن"));
    /** Verbs whose bare ب-/ن- form is rather a noun (بدم، بنام، بره، بتن). */
    private static final java.util.Set<String> NOUN_LIKE = new java.util.HashSet<>(java.util.Arrays.asList(
            "دمیدن", "نامیدن", "رهیدن", "چریدن", "تنیدن"));

    /**
     * The present stem after ب- or ن- (بخور، نروید). Without a personal ending (an imperative) only common verbs,
     * so that nouns such as ننه, بنام, بدم, نره are not taken for a verb.
     */
    private static String fromPrefixed(String s, java.util.function.Predicate<String> known) {
        return fromPresent(s, false, known, true, false);
    }

    private static String fromPresent(String s, boolean noMi, java.util.function.Predicate<String> known) {
        return fromPresent(s, noMi, known, false, false);
    }

    private static boolean endsIn(String rest) {
        for (String e : ENDINGS) if (rest.equals(e)) return true;
        return false;
    }

    /** A past stem with a personal ending: رفتم → رفتن, خریدند → خریدن. */
    private static String fromPast(String s, java.util.function.Predicate<String> known) {
        for (String end : ENDINGS) {
            if (!s.endsWith(end) || s.length() - end.length() < 2) continue;
            String inf = s.substring(0, s.length() - end.length()) + "ن";
            if (TABLE.containsKey(inf) || CAUSATIVE.contains(inf) || regular(inf, known)) return inf;
        }
        for (String end : new String[]{"هایم", "هاید", "هاند", "هام", "های", "ه"}) {          // رفته‌ام، رفته
            if (!s.endsWith(end) || s.length() - end.length() < 2) continue;
            String inf = s.substring(0, s.length() - end.length()) + "ن";
            if (TABLE.containsKey(inf) || CAUSATIVE.contains(inf) || regular(inf, known)) return inf;
        }
        return null;
    }

    /**
     * A present stem with a personal ending (روم, خرم; بخور without its ب). {@code noMi}: only the verbs whose
     * present goes without می (دارم، باشم), so that other words are not taken for a verb.
     */
    private static String fromPresent(String s, boolean noMi, java.util.function.Predicate<String> known,
                                      boolean prefixed, boolean needsEnding) {
        for (String end : ENDINGS) {
            if (!s.endsWith(end) || s.length() - end.length() < 1 || needsEnding && end.isEmpty()) continue;
            String stem = s.substring(0, s.length() - end.length());
            if (stem.endsWith("ای") && !end.isEmpty()) stem = stem.substring(0, stem.length() - 1);   // نمایم
            if (noMi) {
                if (stem.equals("دار")) return "داشتن";
                if (stem.equals("باش")) return "بودن";
                continue;
            }
            String inf = null, literary = null;
            for (String[] e : TABLE.values()) {
                if (!e[1].equals(stem) && !(e.length > 2 && e[2].equals(stem))) continue;
                if (!LITERARY.contains(e[0])) {
                    inf = e[0];
                    break;
                }
                literary = e[0];
            }
            // the regular verb before a literary one: خواب → خوابیدن, not خفتن
            if (inf == null && stem.length() >= 2 && regular(stem + "یدن", known)) inf = stem + "یدن";
            if (inf == null && stem.endsWith("ان") && CAUSATIVE.contains(stem + "دن")) inf = stem + "دن";   // می‌رساند
            if (inf == null) inf = literary;
            if (inf == null) continue;
            // a bare ب-/ن- stem (an imperative): only common verbs, not ننه (نهادن), بدم (دمیدن), بنام (نامیدن)
            if (prefixed && end.isEmpty() && (LITERARY.contains(inf) || NOUN_LIKE.contains(inf)
                    || !TABLE.containsKey(inf) && !REGULAR.contains(inf) && !CAUSATIVE.contains(inf))) continue;
            return inf;
        }
        return null;
    }

    private static boolean regular(String inf, java.util.function.Predicate<String> known) {
        return inf.endsWith("یدن") && (REGULAR.contains(inf) || known != null && inf.length() >= 5 && known.test(inf));
    }

    /** The last word of a phrase, without half-spaces at its ends. */
    private static String lastWord(String t) {
        String s = trimZ(t);
        return s.substring(s.lastIndexOf(' ') + 1);
    }

    /** Without spaces and half-spaces at the ends (a half-space typed after a word is not seen). */
    private static String trimZ(String t) {
        int a = 0, b = t.length();
        while (a < b && (t.charAt(a) == Z.charAt(0) || t.charAt(a) == ' ')) a++;
        while (b > a && (t.charAt(b - 1) == Z.charAt(0) || t.charAt(b - 1) == ' ')) b--;
        return t.substring(a, b);
    }

    /** Whether a Persian word or phrase is a verb in the infinitive: ورزش کردن، رفتن، خریدن (not بدن، گردن، جریان). */
    static boolean isVerbInfinitive(String w) {
        String last = lastWord(Text.unifyPersian(Text.clean(w == null ? "" : w)));
        if (NOT_VERBS.contains(last)) return false;
        if (row(last) != null) return true;
        for (String pre : PREVERBS) if (last.startsWith(pre) && row(last.substring(pre.length())) != null) return true;
        return last.length() >= 4 && last.endsWith("یدن") || last.length() >= 6 && last.endsWith("اندن");
    }

    /** A word (or the last word of a phrase) that looks like an infinitive: it ends in -دن / -تن and is no noun. */
    static boolean isInfinitive(String w) {
        return w.length() >= 3 && (w.endsWith("تن") || w.endsWith("دن")) && Text.hasPersian(w) && !NOT_VERBS.contains(lastWord(w));
    }

    static Parts analyze(String input) {
        if (input == null) return null;
        String s = trimZ(Text.unifyPersian(Text.clean(input)));
        if (s.isEmpty() || !Text.hasPersian(s)) return null;
        Parts p = new Parts();
        int sp = s.lastIndexOf(' ');
        if (sp > 0) {
            p.before = s.substring(0, sp + 1);
            s = s.substring(sp + 1);
        }
        if (!isInfinitive(s)) return null;
        String v = s;
        if (row(v) == null && !REGULAR.contains(v)) {
            for (String pre : PREVERBS) {
                String rest = s.substring(Math.min(pre.length(), s.length()));
                // در only in its known verbs (درآمدن، دریافتن; not درخشیدن), ور only before a verb of the table
                boolean verb = pre.equals("در") ? DAR.contains(s) : row(rest) != null || REGULAR.contains(rest)
                        || !pre.equals("ور") && (rest.endsWith("یدن") && rest.length() >= 5 || CAUSATIVE.contains(rest));
                if (s.startsWith(pre) && rest.length() >= 3 && verb) {
                    p.preverb = pre;
                    v = rest;
                    break;
                }
            }
        }
        p.verb = v;
        String[] e = row(v);
        if (e != null) {
            p.presentStem = e[1];
            p.imperativeStem = e.length > 2 ? e[2] : e[1];
        } else if (v.endsWith("یدن") && v.length() >= 4) {
            p.presentStem = v.substring(0, v.length() - 3);
            p.imperativeStem = p.presentStem;
        } else if (v.endsWith("اندن") && v.length() >= 6) {                 // causatives: رساندن → رسان
            p.presentStem = v.substring(0, v.length() - 2);
            p.imperativeStem = p.presentStem;
        }
        return p;
    }

    /** Light verbs: after their noun or adjective they take no ب (کار کنم، تمام شود، تبدیل گردد). */
    private static final java.util.Set<String> LIGHT = new java.util.HashSet<>(java.util.Arrays.asList(
            "کردن", "شدن", "نمودن", "گردیدن"));
    /**
     * Formal light verbs: گشتن for شدن and ساختن for کردن. After a bare adjective, participle or verbal noun they
     * are the verb of a formal compound and take no ب (تبدیل گردد، خارج سازد، نابود گردد، او را آزاد سازد): in
     * written Persian that is what a single free word right before them nearly always is, since the full verbs
     * (search, wander; build, make, get along) mark what they work on. So the compound is the default and the
     * full verb, with ب, is known by those marks: nothing before it, را right before it (اتاق را بگردد، آینده را
     * بسازد), دنبال or پی (دنبالش بگردد), a phrase with در، با، توی، دور … (در بازار بگردد، با هم بسازند), an
     * indefinite thing (یک خانه، خانه‌ای، چیزی), or a word of {@link #FULL_BEFORE}.
     */
    private static final java.util.Set<String> FORMAL_LIGHT = new java.util.HashSet<>(java.util.Arrays.asList(
            "گشتن", "ساختن"));
    /**
     * Words after which گشتن and ساختن are full verbs: things one builds or makes (سد بسازد، کیک بسازد), adverbs
     * and quantifiers (خوب بگردد، بیشتر، همه جا، ول بگردد، دوباره بسازد), pronouns. None of them forms a compound
     * with either verb, so one list serves both; words that do (کم، زیاد، آرام، دقیق: کم گردد، دقیق سازد) are not
     * here.
     */
    private static final java.util.Set<String> FULL_BEFORE = new java.util.HashSet<>(java.util.Arrays.asList(
            // built or made things
            "سد", "مدرسه", "خانه", "کیک", "ویدیو", "ویدئو", "برنامه", "فیلم", "آهنگ", "ساختمان", "بنا", "پل", "جاده",
            "مدل", "لانه", "کشتی", "مجسمه", "ماشین", "دیوار", "شهر", "غذا", "بازی", "سایت", "وب‌سایت", "اپلیکیشن",
            "کلیپ", "موسیقی", "شعر", "داستان", "جمله", "کلمه", "تونل", "برج", "بیمارستان", "مسجد", "کارخانه",
            "خیابان", "راه", "میز", "صندلی", "کمد", "عروسک", "ربات", "موشک", "هواپیما", "خودرو", "نرم‌افزار",
            "ابزار", "وسیله", "تیم", "شرکت", "زندگی", "آینده", "خانواده", "سریال", "انیمیشن", "نقاشی", "کاردستی",
            "قلعه", "کلبه", "آپارتمان", "ویلا", "باغ", "استخر", "فرودگاه", "ایستگاه", "دانشگاه", "کتابخانه",
            "چیزی", "کسی", "جایی", "چیز",
            // adverbs and quantifiers
            "خوب", "بیشتر", "کمتر", "خیلی", "حسابی", "ول", "الکی", "جا", "همه‌جا", "اینجا", "آنجا", "هرجا",
            "دوباره", "سریع", "زود", "باهم", "بیهوده", "هم",
            // pronouns
            "من", "تو", "او", "ما", "شما", "آنها", "آن‌ها", "ایشان", "خودم", "خودت", "خودش", "خودمان",
            "خودتان", "خودشان"));
    /**
     * Words that put a phrase before گشتن or ساختن: the word after them is no compound's (در بازار بگردد، با هم
     * بسازند، یک خانه بسازد، از نو بسازد). Not به, whose phrase stands before compounds (به بخار تبدیل گردد).
     */
    private static final java.util.Set<String> PHRASE_BEFORE = new java.util.HashSet<>(java.util.Arrays.asList(
            "در", "با", "توی", "تو", "دور", "میان", "لای", "یک", "یه", "چند", "از"));

    /**
     * Whether the verb is light after the words before it (کار کردن، تبدیل گشتن، خارج ساختن; not اتاق را گشتن،
     * سد ساختن، با هم ساختن).
     */
    private static boolean light(String before, String verb) {
        String b = before.trim();
        if (b.isEmpty()) return false;
        if (LIGHT.contains(verb)) return true;
        if (!FORMAL_LIGHT.contains(verb)) return false;
        String[] words = b.split(" +");
        String last = words[words.length - 1];
        if (last.equals("را") || FULL_BEFORE.contains(last) || last.endsWith("\u200cای")) return false;
        if (words.length > 1 && PHRASE_BEFORE.contains(words[words.length - 2])) return false;
        // دنبال or پی anywhere: دنبال کسی بگردد، دنبالش بگردد، به دنبال کار بگردد، پی کار بگردد
        for (String w : words) if (w.matches("دنبال(ش|م|ت|مان|تان|شان)?|پی")) return false;
        // یک خانه‌ی بزرگ: an indefinite thing with an adjective (not یک بار آزاد سازد)
        for (int i = 0; i + 1 < words.length; i++)
            if (words[i].matches("یک|یه|چند") && words[i + 1].endsWith("\u200cی")) return false;
        return true;
    }
    /** Verbs that take ب after the preverb در: دربیایم، دربیاورم، دربروم، دربیفتم. */
    private static final java.util.Set<String> DAR_BE = new java.util.HashSet<>(java.util.Arrays.asList(
            "آمدن", "آوردن", "رفتن", "افتادن"));

    /** ب + stem with the spelling changes: آور → بیاور, انداز → بینداز, ایست → بایست. */
    private static String withBe(String stem) {
        if (stem.startsWith("آ")) return "بیا" + stem.substring(1);
        if (stem.startsWith("ای")) return "ب" + stem;
        if (stem.startsWith("ا")) return "بی" + stem.substring(1);
        return "ب" + stem;
    }

    /** Stems ending in ا take ی before the personal ending: نما → نمایم. */
    private static String joinStem(String stem) {
        return stem.endsWith("ا") ? stem + "ی" : stem;
    }

    static Conjugation conjugate(String input) {
        Parts p = analyze(input);
        if (p == null) return null;
        String full = p.before + p.preverb + p.verb;
        String pastStem = p.verb.substring(0, p.verb.length() - 1);
        String pre = p.before + p.preverb;
        // a word that is a preverb, written apart: بر گشتن, ور داشتن, باز گشتن (but باز گذاشتن: to leave open). باز
        // as the last word, so also after a phrase (به خانه باز گردد); بر and ور only alone, since در بر داشتن is
        // still داشتن (در بر دارد)
        String word = p.before.trim(), lastWord = word.substring(word.lastIndexOf(' ') + 1);
        boolean apart = p.preverb.isEmpty() && (word.equals("بر") || word.equals("ور")
                || lastWord.equals("باز") && (p.verb.equals("گشتن") || p.verb.equals("گرداندن")));
        boolean budan = p.verb.equals("بودن") && p.preverb.isEmpty();        // هستم, also in آماده بودن
        boolean dashtan = p.verb.equals("داشتن") && p.preverb.isEmpty() && !apart;   // دارم (no می), also in دوست داشتن
        // ب- in the subjunctive and the imperative: بروم, حرف بزنم, یاد بگیر. Not after a light verb's noun
        // (کار کنم, تمام شود, تبدیل گردد) and not after a preverb (برگردم), but درآمدن is دربیایم.
        boolean light = light(p.before, p.verb);
        boolean be = p.preverb.isEmpty() ? !light && !apart : p.preverb.equals("در") && DAR_BE.contains(p.verb);

        List<Conjugation.Tense> tenses = new ArrayList<>();
        String[] present = new String[6], past = new String[6], pastCont = new String[6], perfect = new String[6];
        String[] subj = new String[6], future = new String[6];
        for (int i = 0; i < 6; i++) {
            past[i] = pre + pastStem + PAST_END[i];
            pastCont[i] = pre + "می" + Z + pastStem + PAST_END[i];
            perfect[i] = pre + pastStem + "ه" + PERFECT_END[i];
            future[i] = pre + FUTURE[i] + " " + pastStem;
        }
        if (p.presentStem != null) {
            String st = joinStem(p.presentStem);
            for (int i = 0; i < 6; i++) {
                if (budan) {
                    present[i] = pre + new String[]{"هستم", "هستی", "است", "هستیم", "هستید", "هستند"}[i];
                    subj[i] = pre + "باش" + END[i];
                } else if (dashtan) {
                    present[i] = pre + st + END[i];
                    subj[i] = pre + pastStem + "ه " + "باش" + END[i];
                } else {
                    present[i] = pre + "می" + Z + st + END[i];
                    subj[i] = pre + (be ? withBe(st) : st) + END[i];
                }
            }
            tenses.add(new Conjugation.Tense("Present", "مضارع اخباری", PERSONS, present));
        }
        tenses.add(new Conjugation.Tense("Simple past", "گذشته" + Z + "ی ساده", PERSONS, past));
        if (!budan && !dashtan) tenses.add(new Conjugation.Tense("Past continuous", "گذشته" + Z + "ی استمراری", PERSONS, pastCont));
        tenses.add(new Conjugation.Tense("Perfect", "ماضی نقلی", PERSONS, perfect));
        if (p.presentStem != null) tenses.add(new Conjugation.Tense("Subjunctive", "مضارع التزامی", PERSONS, subj));
        tenses.add(new Conjugation.Tense("Future", "آینده", PERSONS, future));
        if (p.presentStem != null && !p.verb.equals("توانستن") && !p.verb.equals("خواستن")) {
            String[] imp;
            if (budan) imp = new String[]{pre + "باش", pre + "باشید"};
            else if (dashtan) imp = new String[]{pre + pastStem + "ه باش", pre + pastStem + "ه باشید"};
            else {
                String one = be ? withBe(p.imperativeStem) : p.imperativeStem;
                String two = be ? withBe(joinStem(p.presentStem)) : joinStem(p.presentStem);
                imp = new String[]{pre + one, pre + two + "ید"};
            }
            tenses.add(new Conjugation.Tense("Imperative", "امر", IMP_PERSONS, imp));
        }

        List<Conjugation.Info> info = new ArrayList<>();
        info.add(new Conjugation.Info("Past stem", pastStem));
        if (p.presentStem != null) info.add(new Conjugation.Info("Present stem", p.presentStem));
        return new Conjugation(Lang.FA, full, info, tenses);
    }
}
