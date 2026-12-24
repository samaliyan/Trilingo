package io.github.samaliyan.trilingo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A noun looked up in its plural has the meanings of its singular, in the plural (Geschäfte: مغازه‌ها, معامله‌ها). */
public final class PluralMeaningsTest {
    private static int checks, failures;
    static Dict de, en;
    static Nouns nouns;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    public static void main(String[] args) throws IOException {
        de = Dict.read(Lang.DE, MeaningsTest.asset("dict_de.txt"));
        en = Dict.read(Lang.EN, MeaningsTest.asset("dict_en.txt"));
        nouns = Nouns.read(MeaningsTest.asset("de_nouns.txt"));
        Homographs.set(Homographs.read(MeaningsTest.asset("meanings.txt")));
        german();
        english();
        agree();
        choose();
        words();
        all();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static List<Senses.Option> of(Lookup l) {
        return PluralMeanings.of(l, nouns, de, en);
    }

    /** "مغازه‌ها shops | معامله‌ها deals", the joiner left out. */
    static String said(Lookup l) {
        StringBuilder b = new StringBuilder();
        Lang third = l.source == Lang.DE ? Lang.EN : Lang.DE;
        for (Senses.Option o : of(l)) b.append(b.length() > 0 ? " | " : "").append(plain(o.label)).append(' ').append(o.known.get(third));
        return b.toString();
    }

    static String plain(String s) {
        return s.replace("\u200c", "");
    }

    /** An answer: its Persian and its word in the third language. */
    static Lookup l(Lang from, String word, String fa, String third) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : from.targets()) rs.add(new Lookup.Result(t, t == Lang.FA ? fa : third, new ArrayList<>()));
        return new Lookup(word, from, rs, Services.NAMES[0], 1, "", "");
    }

    static String de(String word, String fa, String en) {
        return said(l(Lang.DE, word, fa, en));
    }

    static String en(String word, String fa, String de) {
        return said(l(Lang.EN, word, fa, de));
    }

    static String text(Lookup l) {
        return plain(l.result(Lang.FA).text) + " \u00b7 " + l.result(l.source == Lang.DE ? Lang.EN : Lang.DE).text;
    }

    static void german() {
        eq("مغازهها shops | معاملهها deals", de("Geschäfte", "کسب و کار", "business"), "Geschäfte");
        eq("مغازهها shops | معاملات deals", de("Geschäfte", "معاملات", "business"), "Geschäfte: the answer's own plural names its meaning");
        eq("قلعهها castles | قفلها locks | قصرها palaces", de("Schlösser", "قلعه‌ها", "castles"), "Schlösser");
        eq("اتاقها rooms | فضاها spaces", de("Räume", "", ""), "Räume");
        // the plural says which meaning: no choice
        for (String w : new String[]{"Banken", "Bänke", "Bänder", "Bände", "Mütter", "Schilder", "Räte", "Leitern"}) eq("", de(w, "", ""), w);
        // meanings that have no plural
        eq("", de("Geschichten", "داستان‌ها", "stories"), "Geschichten: no history");
        eq("کشورها countries | ایالتها states", de("Länder", "کشورها", "countries"), "Länder: no land");
        // no plural, a word of its own, not a noun
        for (String w : new String[]{"Geschäft", "Leute", "Eltern", "geschäfte", "Lager", "machen", "Xyze"}) eq("", de(w, "", ""), w);
    }

    static void english() {
        eq("بهارها Frühlinge | چشمه ها Quellen | فنرها Federn", en("springs", "چشمه ها", "Quellen"), "springs");
        eq("بانکها Banken | ساحلهای رودخانه Ufer", en("banks", "بانک‌ها", "Banken"), "banks: Banken, not Bänke");
        eq("خفاشها Fledermäuse | چوبهای بیسبال Schläger", en("Bats", "خفاش‌ها", "Fledermäuse"), "Bats, with a capital");
        eq("آجیلها Nüsse | مهرههای پیچ Muttern", en("nuts", "آجیل‌ها", "Nüsse"), "nuts: Muttern, not Mütter");
        eq("مهمانیها Partys | احزاب Parteien", en("parties", "احزاب", "Parteien"), "parties");
        // a verb: he matches
        eq("", en("matches", "مطابقت دارد", "passt"), "matches as a verb");
        eq("مسابقهها Spiele | کبریتها Streichhölzer", en("matches", "کبریت‌ها", "Streichhölzer"), "matches as a noun");
        for (String w : new String[]{"bank", "news", "glasses", "changes", "is", "this", "bus"}) eq("", en(w, "", ""), w);
    }

    static String agreed(String word, String fa, String en) {
        return text(PluralMeanings.agree(l(Lang.DE, word, fa, en), nouns, de, PluralMeaningsTest.en));
    }

    static void agree() {
        eq("مغازهها · shops", agreed("Geschäfte", "معاملات", "shops"), "two meanings: the more usual one in both");
        eq("مغازهها · shops", agreed("Geschäfte", "مغازه‌ها", "deals"), "and the other way round");
        eq("معاملات · deals", agreed("Geschäfte", "معاملات", "deals"), "one meaning: as it is");
        eq("معاملات · business", agreed("Geschäfte", "معاملات", "business"), "a word of no meaning: as it is");
        eq("ناخنها · nails", agreed("Nägel", "ناخن‌ها", "nails"), "two words the dictionary gives for each other: as it is");
        eq("انگشترها · rings", agreed("Ringe", "انگشتر‌ها", "circles"), "and not for each other");
        eq("نقطهها · shops", agreed("Punkte", "نقطه‌ها", "shops"), "one of them of no meaning: as it is");
    }

    /** A chip tapped: both words are known without the internet, and the chip is the chosen one. */
    static void choose() {
        Lookup l = l(Lang.DE, "Geschäfte", "معاملات", "deals");
        Senses.Option shops = of(l).get(0);
        ok(!Senses.shown(l, shops) && Senses.shown(l, of(l).get(1)), "the answer's meaning is shown as chosen");
        Lookup c = MeaningsTest.choose(l, shops);
        eq("مغازهها · shops", text(c), "chosen");
        eq("shops", c.sense, "its meaning is kept");
        ok(Senses.complete(l, words(shops)), "no service is needed");
        List<Senses.Option> again = of(c);
        ok(Senses.shown(c, again.get(0)) && !Senses.shown(c, again.get(1)), "and it stays chosen");
        // a card with this meaning, opened later over another answer
        eq("مغازهها · shops", text(Senses.asMeant(l, of(l), "shops\nمغازه‌ها", null)), "opened from a card");
    }

    /** (As SenseChips.words, which is Android's.) */
    static Map<Lang, String> words(Senses.Option o) {
        Map<Lang, String> by = new java.util.EnumMap<>(o.known);
        by.put(o.lang, o.label);
        return by;
    }

    static void words() {
        String[] fa = {"مغازه", "مغازه‌ها", "جلسه‌ی درس", "جلسه‌های درس", "کلیسای کوچک", "کلیساهای کوچک", "حرکت در شطرنج", "حرکت‌ها در شطرنج",
                "انتخابات", "انتخابات", "قرار و مدار", "قرار و مدار‌ها", "حق بیمه", "حق بیمه‌ها", "بازیگران", "بازیگران"};
        for (int i = 0; i < fa.length; i += 2) eq(plain(fa[i + 1]), plain(PluralMeanings.persian(fa[i])), fa[i]);
        String[] w = {"shop", "shops", "policeman", "policemen", "guided tour", "guided tours", "place of birth", "places of birth", "leaf", "leaves",
                "city", "cities", "series", "series", "report to the police", "reports to the police", "lightning", "lightning bolts"};
        for (int i = 0; i < w.length; i += 2) eq(w[i + 1], PluralMeanings.english(w[i]), w[i]);
    }

    /** Every noun with a choice of meanings, and every line of the list. */
    static void all() throws IOException {
        int n = 0;
        for (Lang s : new Lang[]{Lang.DE, Lang.EN}) for (String line : Files.readAllLines(Paths.get(MeaningsTest.A + "dict_" + s.code + ".txt"))) {
            String q = line.split("\t")[0];
            if (line.startsWith("#") || q.contains(" ")) continue;
            Nouns.Info i = s == Lang.DE ? nouns.exact(q) : null;
            if (s == Lang.DE && (i == null || !i.noun.equals(q))) continue;
            List<String> plurals = s == Lang.DE ? i.allPlurals() : java.util.Collections.singletonList(PluralMeanings.english(q));
            for (String p : plurals) {
                // answered with the first Persian of the singular, as a service would, in the plural
                Lookup one = (s == Lang.DE ? de : en).lookup(q, 1);
                if (one == null || p.equals(q)) continue;
                List<Lookup.Result> rs = new ArrayList<>();
                for (Lookup.Result r : one.results) rs.add(new Lookup.Result(r.lang, r.lang == Lang.FA ? PluralMeanings.persian(r.text) : r.text, r.senses));
                List<Senses.Option> all = of(new Lookup(p, s, rs, Services.NAMES[0], 1, "", ""));
                if (all.isEmpty()) continue;
                n++;
                Set<String> labels = new HashSet<>();
                for (Senses.Option o : all) {
                    ok(labels.add(o.label), p + ": twice " + o.label);
                    ok(o.known.values().stream().noneMatch(String::isEmpty) && !o.label.contains("هاها") && !o.english.isEmpty(), p + ": " + o.label + " " + o.known);
                }
                ok(all.size() > 1, p + ": a choice");
            }
        }
        ok(n > 650, "so many plurals have a choice: " + n);
        for (Map.Entry<String, List<String>> e : PluralMeanings.listed().entrySet()) {
            Nouns.Info i = nouns.exact(e.getKey());
            ok(i != null && i.isPlural(e.getKey()), e.getKey() + " is a plural of the noun list");
            Lookup one = i == null ? null : de.lookup(i.noun, 1);
            Set<String> has = new HashSet<>();
            if (one != null) for (Senses.Option o : Senses.offered(one, null, de, en, de, null)) has.add(o.known.get(Lang.EN));
            ok(has.containsAll(e.getValue()), e.getKey() + ": " + e.getValue() + " are meanings of " + has);
        }
        System.out.println(n + " plurals");
    }
}
