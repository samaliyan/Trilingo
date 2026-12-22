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
            {"HILFSVERB", "فعل کمکی درست نیست. بعضی فعل‌ها در Perfekt با haben و بعضی با sein می‌آیند."},
            {"VERBAGREEMENT", "شکل فعل با فاعل جمله هماهنگ نیست."},
            {"VERB_AGR", "شکل فعل با فاعل جمله هماهنگ نیست."},
            {"SUBJECT_VERB", "شکل فعل با فاعل جمله هماهنگ نیست."},
            {"DE_AGREEMENT", "حرف تعریف، صفت و اسم با هم هماهنگ نیستند. جنس، حالت و مفرد یا جمع بودن آن‌ها باید یکی باشد."},
            {"DE_CASE", "حرف بزرگ یا کوچک درست نیست. در آلمانی حرف اول اسم‌ها بزرگ نوشته می‌شود."},
            {"PRAEP", "این حرف اضافه حالت دیگری می‌خواهد، مثلاً Dativ به جای Akkusativ."},
            {"KOMMA", "یا اینجا ویرگول لازم است یا ویرگولی اضافه گذاشته‌اید."},
            {"COMMA", "یا اینجا ویرگول لازم است یا ویرگولی اضافه گذاشته‌اید."},
            {"A_VS_AN", "اگر کلمه‌ی بعدی با صدای مصوت شروع شود، an می‌گوییم و در غیر این صورت a."},
            {"AUXILIARY_DO", "بعد از do، does و did فعل به شکل ساده می‌آید."},
            {"DOES_X_HAS", "بعد از do، does و did فعل به شکل ساده می‌آید."},
            {"MD_BASEFORM", "بعد از فعل‌هایی مثل can و must فعل دوم به شکل ساده می‌آید."},
            {"TO_NON_BASE", "بعد از این to فعل به شکل ساده می‌آید (to-infinitive)."},
            {"HAVE_PART", "بعد از have و has اینجا اسم مفعول (past participle) لازم است."},
            {"I_AM_VB", "بعد از am، is و are فعل به شکل ساده نمی‌آید."},
            {"COMPARATIVE", "صفت تفضیلی یا با more ساخته می‌شود یا با ‎-er، نه با هر دو."},
            {"DOES_XX_CAN", "سؤال با can و will بدون do ساخته می‌شود."},
            {"UPPERCASE_SENTENCE_START", "حرف اول جمله باید بزرگ باشد."},
            {"WHITESPACE", "فاصله‌گذاری درست نیست."},
            {"DOUBLE_PUNCTUATION", "یک علامت نگارشی دو بار آمده است."},
            {"WORD_REPEAT", "یک کلمه دو بار پشت سر هم آمده است."},
    };

    private static final String[][] CATEGORIES = {
            {"TYPOS", "احتمالاً املای این کلمه درست نیست."},
            {"CASING", "حرف بزرگ یا کوچک درست نیست."},
            {"GRAMMAR", "احتمالاً اینجا یک اشتباه گرامری هست."},
            {"PUNCTUATION", "علامت نگارشی درست نیست."},
            {"TYPOGRAPHY", "علامت نگارشی یا فاصله‌گذاری درست نیست."},
            {"CONFUSED_WORDS", "احتمالاً این کلمه را با کلمه‌ای شبیه آن اشتباه گرفته‌اید."},
            {"COLLOCATIONS", "این کلمه‌ها معمولاً کنار هم به کار نمی‌روند."},
            {"REDUNDANCY", "این کلمه اضافی یا تکراری است."},
            {"STYLE", "این غلط نیست؛ فقط پیشنهادی برای بهتر شدن نوشته است."},
            {"COLLOQUIALISMS", "این شکل محاوره‌ای است."},
    };

    static String persian(Exercises.Issue i) {
        String r = i.rule.toUpperCase(Locale.ROOT);
        if (r.contains("SPELL") || r.contains("MORFOLOGIK") || r.contains("HUNSPELL")) return "احتمالاً املای این کلمه درست نیست.";
        for (String[] x : RULES) if (r.contains(x[0])) return x[1];
        String c = i.category == null ? "" : i.category.toUpperCase(Locale.ROOT);
        for (String[] x : CATEGORIES) if (c.equals(x[0])) return x[1];
        return null;
    }
}
