package io.github.samaliyan.trilingo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Until 2.08 English was translated into German for who has the explanations in English, and a phrase or a word saved
 * from a story kept that German on its card. This finds the Persian the app has for the same sentence. Only where the
 * card has the app's own sentence with the app's own German, letter for letter: a text the learner wrote is never
 * touched. Pure Java (tested); used by {@link Backfill#formerGerman}.
 */
final class FormerGerman {
    /** Sentences of the English stories as they were until 2.09 {English, German, Persian}: they are on cards too. */
    private static final String[][] CHANGED = {
            {"Reza is from Shiraz, in the south of Iran.", "Reza kommt aus Schiras im Süden des Iran.",
                    "رضا اهل شیراز است، در جنوب ایران."},
            {"Reza sees a dark green jacket.", "Reza sieht eine dunkelgrüne Jacke.",
                    "رضا یک کاپشن سبز تیره می‌بیند."},
            {"“Medium, I think,” says Reza.", "„M, glaube ich“, sagt Reza.",
                    "رضا می‌گوید: «فکر کنم مدیوم.»"},
            {"Then Reza looks at the price.", "Dann schaut Reza auf den Preis.",
                    "بعد رضا به قیمتش نگاه می‌کند."},
            {"Reza is tired, and his feet hurt.", "Reza ist müde, und seine Füße tun weh.",
                    "رضا خسته است و پاهایش درد می‌کند."},
            {"Reza can’t believe it.", "Reza kann es nicht glauben.",
                    "رضا باورش نمی‌شود."},
            {"Reza pays at the till with a big smile.", "Reza bezahlt mit einem breiten Lächeln an der Kasse.",
                    "رضا با لبخندی بزرگ پای صندوق پولش را می‌دهد."},
            {"Both emails said the same thing: “Sorry, we have found someone.”", "Beide E-Mails haben dasselbe gesagt: „Leider haben wir schon jemanden gefunden.“",
                    "در هر دو ایمیل یک چیز نوشته شده بود: «متأسفیم، کس دیگری را پیدا کرده‌ایم.»"},
            {"For two years, he lived in a small room above a noisy pub.", "Zwei Jahre lang hat er in einem kleinen Zimmer über einem lauten Pub gewohnt.",
                    "دو سال در اتاق کوچکی بالای یک پاب پرسروصدا زندگی کرده بود."},
            {"For three weeks, she worked on a long essay about care for old people.", "Drei Wochen lang hat sie an einem langen Aufsatz über die Pflege alter Menschen gearbeitet.",
                    "سه هفته بود که روی مقاله‌ی بلندی درباره‌ی مراقبت از سالمندان کار می‌کرد."},
            {"It is Saturday morning, and Leila is very happy.", "Es ist Samstagmorgen, und Leila ist sehr glücklich.",
                    "صبح شنبه است و لیلا خیلی خوشحال است."},
            {"But then Leila looks out of the window.", "Aber dann schaut Leila aus dem Fenster.",
                    "اما بعد لیلا از پنجره بیرون را نگاه می‌کند."},
            {"“Sorry, love. Not today,” says Leila.", "„Tut mir leid, Schatz. Heute nicht“, sagt Leila.",
                    "لیلا می‌گوید: «ببخشید عزیزم. امروز نه.»"},
            {"Then Leila has a new idea.", "Dann hat Leila eine neue Idee.",
                    "بعد فکر تازه‌ای به ذهن لیلا می‌رسد."},
    };

    private final Map<String, String> persian = new HashMap<>();

    FormerGerman(List<Stories.Story> english, List<Phrases.Situation> phrases) {
        for (Stories.Story s : english) for (Stories.Line l : s.lines) add(l);
        for (Stories.Line l : Phrases.lines(phrases, Lang.EN)) add(l);
        // without the files nothing is known: the look is tried again at the next start (isEmpty)
        if (!persian.isEmpty()) for (String[] c : CHANGED) persian.putIfAbsent(key(c[0], c[1]), c[2]);
    }

    private void add(Stories.Line l) {
        if (!l.other.isEmpty() && !l.fa.isEmpty()) persian.putIfAbsent(key(l.text, l.other), l.fa);
    }

    private static String key(String english, String german) {
        return Text.clean(english) + "\n" + Text.clean(german);
    }

    /** The app's Persian for its own sentence {@code english} with its own translation {@code german}; else null. */
    String of(String english, String german) {
        return persian.get(key(english, german));
    }

    /** Puts the Persian on the cards that still have the German, and saves; how many cards it was. */
    int apply(Notebook nb) {
        return nb.retranslate(Lang.EN, this::of);
    }

    /**
     * What there is to look at: 0 when no English card has a sentence translated into another language than Persian,
     * else a number for exactly these texts. The same as after the last look: nothing new, the stories need not be read.
     */
    static int open(Notebook nb) {
        int[] sum = {0, 0};
        nb.retranslate(Lang.EN, (text, now) -> {
            if (!Text.hasPersian(now)) {
                sum[0]++;
                sum[1] += text.hashCode() * 31 + now.hashCode();       // cheap: at every start, on the main thread
            }
            return null;
        });
        return sum[0] == 0 ? 0 : sum[1] == 0 ? 1 : sum[1];
    }

    /** Nothing to compare with (the files could not be read): nothing is known about the cards then. */
    boolean isEmpty() {
        return persian.isEmpty();
    }
}
