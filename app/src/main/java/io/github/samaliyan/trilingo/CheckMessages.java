package io.github.samaliyan.trilingo;

import java.util.Locale;

/**
 * A short Persian explanation of a LanguageTool finding, so that a learner who does not yet read the checked
 * language understands what is wrong ("Möglicher Tippfehler gefunden." → «احتمالاً غلط املایی است.»). First by
 * its rule (the common ones), then by its category (grammar, spelling, capitals …). Null when neither says
 * anything useful. Pure Java (tested).
 */
final class CheckMessages {
    private CheckMessages() { }

    /** rule id part → explanation; the first that the rule's id contains wins. */
    private static final String[][] RULES = {
            {"HILFSVERB", "این فعل در زمان کامل با فعل کمکی دیگری می‌آید (haben یا sein)."},
            {"VERBAGREEMENT", "فعل با فاعل جور نیست (شخص یا شمار)."},
            {"VERB_AGR", "فعل با فاعل جور نیست (شخص یا شمار)."},
            {"SUBJECT_VERB", "فعل با فاعل جور نیست (شخص یا شمار)."},
            {"DE_AGREEMENT", "حرف تعریف، صفت و اسم از نظر جنس، شمار یا حالت با هم جور نیستند."},
            {"DE_CASE", "حرف بزرگ یا کوچک درست نیست: در آلمانی اسم‌ها با حرف بزرگ نوشته می‌شوند."},
            {"PRAEP", "حالت (Kasus) بعد از این حرف اضافه درست نیست."},
            {"KOMMA", "ویرگول این‌جا لازم است یا نباید باشد."},
            {"COMMA", "ویرگول این‌جا لازم است یا نباید باشد."},
            {"A_VS_AN", "قبل از کلمه‌ای که با صدای واکه شروع می‌شود an می‌آید، وگرنه a."},
            {"AUXILIARY_DO", "بعد از do/does/did شکل ساده‌ی فعل می‌آید."},
            {"DOES_X_HAS", "بعد از do/does/did شکل ساده‌ی فعل می‌آید."},
            {"MD_BASEFORM", "بعد از فعل‌های کمکی مثل can و must شکل ساده‌ی فعل می‌آید."},
            {"TO_NON_BASE", "بعد از to شکل ساده‌ی فعل می‌آید (to-infinitive)."},
            {"HAVE_PART", "بعد از have/has اسم مفعول (past participle) می‌آید."},
            {"I_AM_VB", "بعد از am/is/are شکل ساده‌ی فعل نمی‌آید."},
            {"COMPARATIVE", "صفت تفضیلی یا با more ساخته می‌شود یا با ‎-er، نه هر دو."},
            {"DOES_XX_CAN", "با can و will سؤال بدون do ساخته می‌شود."},
            {"UPPERCASE_SENTENCE_START", "جمله با حرف بزرگ شروع می‌شود."},
            {"WHITESPACE", "فاصله‌ها درست نیستند."},
            {"DOUBLE_PUNCTUATION", "علامت نگارشی تکراری است."},
            {"WORD_REPEAT", "کلمه دوبار پشت سر هم آمده است."},
    };

    private static final String[][] CATEGORIES = {
            {"TYPOS", "احتمالاً غلط املایی است."},
            {"CASING", "حرف بزرگ یا کوچک درست نیست."},
            {"GRAMMAR", "احتمالاً غلط دستوری است."},
            {"PUNCTUATION", "علامت نگارشی درست نیست."},
            {"TYPOGRAPHY", "علامت‌گذاری یا فاصله درست نیست."},
            {"CONFUSED_WORDS", "احتمالاً کلمه‌ی شبیه دیگری منظور بوده است."},
            {"COLLOCATIONS", "این کلمه‌ها معمولاً این‌طور با هم نمی‌آیند."},
            {"REDUNDANCY", "کلمه‌ی اضافه یا تکراری."},
            {"STYLE", "پیشنهادی برای نوشتن بهتر، نه غلط."},
            {"COLLOQUIALISMS", "این شکل محاوره‌ای است."},
    };

    static String persian(Exercises.Issue i) {
        String r = i.rule.toUpperCase(Locale.ROOT);
        if (r.contains("SPELL") || r.contains("MORFOLOGIK") || r.contains("HUNSPELL")) return "احتمالاً غلط املایی است.";
        for (String[] x : RULES) if (r.contains(x[0])) return x[1];
        String c = i.category == null ? "" : i.category.toUpperCase(Locale.ROOT);
        for (String[] x : CATEGORIES) if (c.equals(x[0])) return x[1];
        return null;
    }
}
