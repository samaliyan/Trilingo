package io.github.samaliyan.trilingo;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The article a German translation has on the Translate page, and so on the card its star saves. The noun list knows the
 * word only; here the meaning looked up counts too: دریاچه is der See and دریا die See, لهستان is Polen without an article
 * though die Polen are its people, and حمل is das Tragen, not the plural of Trage. Pure Java.
 */
final class ShownNoun {
    private ShownNoun() {
    }

    /**
     * German nouns whose article depends on the meaning: the word, then for each gender ("-": a name, without an article)
     * the English and Persian words that mean it. Not here: the same meaning with two genders (der or das Blog) and people
     * (der or die Angestellte), where the Persian does not say which.
     */
    private static final String[] MEANT = {
            "See|m:lake,دریاچه|f:sea,دریا",
            "Band|n:ribbon,tape,ligament,روبان,نوار,رباط|m:volume,جلد|f:band,گروه موسیقی",
            "Leiter|f:ladder,نردبان|m:leader,head,manager,director,superintendent,conductor,رئیس,مدیر,سرپرست,رهبر,رسانا",
            "Steuer|f:tax,مالیات|n:steering wheel,helm,rudder,فرمان,سکان",
            "Kiefer|m:jaw,فک,آرواره|f:pine,pine tree,کاج",
            "Tor|n:gate,gateway,goal,دروازه,گل فوتبال,درِ حیاط,گیت فرودگاه|m:fool",
            "Verdienst|m:income,earnings,درآمد|n:merit,شایستگی,لیاقت",
            "Schild|n:sign,تابلو|m:shield,سپر",
            "Erbe|n:inheritance,heritage,legacy,ارث,میراث|m:heir,وارث",
            "Heide|f:moor,heath,خلنگ‌زار,زمین باتلاقی|m:pagan,heathen,بت‌پرست",
            "Tau|m:dew,شبنم|n:rope,cable,طناب ضخیم,طناب",
            "Bund|m:federation,alliance,union,fret,waistband,دولت فدرال,اتحادیه,پیمان,فرت گیتار|n:bunch,bundle,دسته,یک عالمه",
            "Golf|n:golf,گلف|m:gulf,خلیج",
            "Harz|n:resin,رزین,صمغ",
            "Laster|n:vice,عادت بد,عادت ناپسند,فساد اخلاقی|m:lorry,truck,کامیون",
            "Teil|m:portion,بخش,قسمت",
            "Single|m:single person,bachelor,مجرد,آدم مجرد|f:تک‌آهنگ",
            "Nickel|m:سکه‌ی پنج‌سنتی|n:نیکل",
            "Partikel|n:particle,ذره",
            "Titan|n:titanium,تیتانیوم|m:titan",
            "Zink|n:zinc,فلز روی,روی",
            "Korpus|n:corpus,پیکره‌ی زبانی,مجموعه‌ی متون",
            "Fes|m:fez,کلاه فینه",
            "Graph|m:graph,گراف,نمودار",
            "Sol|m:واحد پول پرو|n:نت سل",
            "Franchise|f:فرانشیز|n:حق امتیاز",
            "Trikot|n:jersey,پیراهن ورزشی",
            "Puff|m:ضربه‌ی آرام",
            "Otter|m:سمور آبی|f:viper,adder,افعی",
            "Deutsche|f:زن آلمانی|m:مرد آلمانی",
            "Geliebte|f:mistress,معشوقه,بانوی خانه|m:معشوق",
            "Heilige|m:قدیس|f:قدیسه",
            // the plural of another word in the noun list, or put together of two others
            "Polen|-:Poland,لهستان",
            "Schweden|-:Sweden,سوئد",
            "Ungarn|-:Hungary,مجارستان",
            "Bayern|-:Bavaria,بایرن",
            "Logos|-:Logos,لوگوس,کلمه‌ی خدا",
            "Viktor|-:Victor,ویکتور",
            // a verb used as a noun, with the letters of a plural (die Trage, die Tragen)
            "Drucken|n:printing,چاپ",
            "Großziehen|n:raising,بزرگ کردن",
            "Lecken|n:lick,licking,لیس",
            "Murmeln|n:murmur,زمزمه",
            "Schlagen|n:batting,زدن توپ با چوب",
            "Schnarchen|n:snore,snoring,خروپف",
            "Schneiden|n:cutting,برش,قلمه‌ی گیاه",
            "Schweißen|n:welding,جوشکاری",
            "Spinnen|n:spinning,ریسندگی",
            "Streuen|n:scattering,پراکندگی",
            "Summen|n:hum,buzz,زمزمه,وزوز",
            "Tragen|n:carrying,حمل",
            "Wollen|n:wanting,خواست",
    };

    /** "See|دریاچه" → "m" */
    private static final Map<String, String> BY_MEANING = new HashMap<>();

    private static final Set<String> SEVERAL = new HashSet<>();

    static {
        for (String row : MEANT) {
            String[] parts = row.split("\\|");
            SEVERAL.add(parts[0]);
            for (int i = 1; i < parts.length; i++)
                for (String w : parts[i].substring(2).split(",")) BY_MEANING.put(parts[0] + "|" + key(w), parts[i].substring(0, 1));
        }
    }

    private static String key(String s) {
        return Notebook.fold(Text.clean(s)).replaceFirst("^(the|an?|to) (?=.)", "");
    }

    /** The gender the noun has in the meaning looked up: the Persian says it best, then the English; null: not known. */
    private static String meant(Lookup l, String word) {
        for (Lang x : new Lang[]{Lang.FA, Lang.EN}) {
            Lookup.Result r = l.source == x ? null : l.result(x);
            String text = l.source == x ? l.query : r == null ? "" : r.text;
            String g = text.isEmpty() ? null : BY_MEANING.get(word + "|" + key(text));
            if (g != null) return g;
        }
        return null;
    }

    /**
     * Whether the noun, written without an article, may be more than one word or entry: der See and die See, das Tragen and
     * die Tragen, der Dicke and die Dicke, der or das Blog.
     */
    static boolean several(String noun, Nouns nouns) {
        if (SEVERAL.contains(noun)) return true;
        if (nouns == null || noun.isEmpty() || !Character.isUpperCase(noun.charAt(0))) return false;
        Nouns.Info n = nouns.lookup(noun), man = nouns.exact(noun + "r");
        return n != null && !n.plural(noun) && n.articles().contains("/") || man != null && man.weak.equals(noun);
    }

    /** The typed German word is a country here (Polen: Poland), not its people (die Polen): it has no article. */
    static boolean country(Lookup l) {
        return l.source == Lang.DE && "-".equals(meant(l, Text.clean(l.query)));
    }

    /**
     * The noun data {@code word}, a German translation of {@code l}, is shown with: with one article where the meaning
     * says which. Null for no article: no noun (a word of a service counts only with its capital), several words, a name.
     */
    static Nouns.Info of(Lookup l, String word, Nouns nouns) {
        String w = Text.clean(word);
        if (nouns == null || w.isEmpty() || w.contains(" ") || !Character.isUpperCase(w.charAt(0))) return null;
        Nouns.Info n = nouns.lookup(w);
        String g = n == null || l == null || l.source == Lang.DE ? null : meant(l, w);
        if (g == null) return n;
        return g.equals("-") ? null : with(n, w, g);
    }

    /** The noun data of the German word looked up, with the article of its meaning when that was chosen; {@code n} otherwise. */
    static Nouns.Info chosen(Lookup l, Nouns.Info n) {
        String w = Text.clean(l.query), g = n == null || l.source != Lang.DE || l.sense.isEmpty() ? null : meant(l, n.noun);
        return g == null || g.equals("-") || !n.noun.equalsIgnoreCase(w) ? n : with(n, n.noun, g);
    }

    private static Nouns.Info with(Nouns.Info n, String w, String g) {
        int at = n.noun.equals(w) ? n.genders.indexOf(g) : -1;
        return new Nouns.Info(w, Collections.singletonList(g), Collections.singletonList(at < 0 ? "" : n.plurals.get(at)));
    }

    /**
     * The word a card is saved under for the German translation {@code text}: with the article the page shows ("der See",
     * "die Leute", "der Abgeordnete"); without one where the list and Review put it before the word themselves (Haus: das
     * Haus), and where the page shows none, or two.
     */
    static String saved(Lookup l, String text, Nouns nouns) {
        String w = Notebook.bareNoun(Lang.DE, text), own = ReviewModes.articleOf(w, nouns);
        if (!w.equals(text)) return own != null ? w : text.substring(0, 3).toLowerCase(java.util.Locale.ROOT) + " " + w;
        Nouns.Info n = of(l, w, nouns);
        if (n == null || !n.plural(w) && n.articles().contains("/")) return w;
        String named = n.named(w);
        return named.equals(own + " " + w) ? w : named;
    }
}
