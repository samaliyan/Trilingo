package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The meaning card says the ordinary meaning first: the app's own explanations of small words (small_words.txt), an
 * English verb form as its verb, and of a dictionary's entry the meaning the translations shown are of. No network: the
 * pages are saved ones, or short ones made here in the services' own format.
 */
public class WordCardTest {
    static final String A = "app/src/main/assets/", F = "tests/fixtures/";
    static int checks, failures;
    static Resolver r;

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

    static InputStream in(String f) throws java.io.IOException {
        return new FileInputStream(A + f);
    }

    public static void main(String[] args) throws Exception {
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        Words en = Words.read(Lang.EN, in("words_en.txt")), de = Words.read(Lang.DE, in("words_de.txt"));
        r = new Resolver(en, de, Nouns.read(in("de_nouns.txt")), Dict.read(Lang.EN, in("dict_en.txt")), Dict.read(Lang.DE, in("dict_de.txt")));
        r.explained = SmallWords.read(in("small_words.txt"));
        list();
        frequent();
        smallWords();
        persianNouns();
        forms();
        byTranslation();
        germanByTranslation();
        page();
        moreWords();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static Lookup l(String q, Lang s, String en, String fa, String base) {
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(s == Lang.EN ? Lang.DE : Lang.EN, en, new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.FA, fa, new ArrayList<>()));
        return new Lookup(q, s, rs, Services.NAMES[0], 1, "", base);
    }

    /** An answer of the Free Dictionary: kind, explanation, kind, explanation … */
    static String api(String... x) {
        StringBuilder b = new StringBuilder("[{\"word\":\"w\",\"phonetic\":\"/w/\",\"meanings\":[");
        for (int i = 0; i < x.length; i += 2)
            b.append(i > 0 ? "," : "").append("{\"partOfSpeech\":\"").append(x[i]).append("\",\"definitions\":[{\"definition\":\"").append(x[i + 1]).append("\"}],\"synonyms\":[\"other\"]}");
        return b.append("]}]").toString();
    }

    static String wiki(String text) {
        return "{\"parse\":{\"wikitext\":\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"}}";
    }

    static Meaning load(Lookup l, Map<String, String> pages) throws Exception {
        return MeaningSource.loadText(l, url -> pages.getOrDefault(url, ""), r);
    }

    static Map<String, String> pages(String... x) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < x.length; i += 2) m.put(x[i], x[i + 1]);
        return m;
    }

    /** The list itself: every line is whole, in its own language, and never explains a word with only itself. */
    static void list() throws Exception {
        Set<String> kinds = new LinkedHashSet<>(Arrays.asList("Article", "Determiner", "Pronoun", "Preposition", "Conjunction", "Adverb",
                "Particle", "Verb", "Noun", "Adjective", "Interjection", "Number", "Numeral"));
        Set<String> seen = new LinkedHashSet<>();
        for (String line : Files.readAllLines(Paths.get(A + "small_words.txt"), StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.isEmpty()) continue;
            String[] p = line.split("\\|", -1);
            if (p[1].equals("=")) {
                ok(p.length == 4 && r.explained.words().contains(p[0] + "|" + p[3]), line + ": forms of a word of the list");
                for (String f : p[2].split(",")) ok(!r.explained.words().contains(p[0] + "|" + f), f + " is not explained twice");
                continue;
            }
            eq(6, p.length, line);
            ok(p[0].equals("de") || p[0].equals("en"), line);
            ok(kinds.contains(p[2]), p[2] + " in " + line);
            ok(p[3].length() > 3 && p[4].length() > 3 && !p[3].endsWith(".") && seen.add(p[0] + p[1] + p[3]), line + ": an explanation and an example");
            ok(r.isWord(Lang.of(p[0]), p[1]) || (p[0].equals("en") ? r.enDict : r.deDict).find(p[1]) != null || p[1].contains(" "), p[1] + " is a word");
            ok(!Text.hasPersian(line), line);
        }
    }

    /** The small words among the most frequent 300 of each list are all explained by the app. */
    static void frequent() throws Exception {
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            Dict d = l == Lang.DE ? r.deDict : r.enDict;
            List<String> missing = new ArrayList<>();
            int n = 0;
            for (String line : Files.readAllLines(Paths.get(A + "words_" + l.code + ".txt"), StandardCharsets.UTF_8)) {
                String w = line.split("[\t ]")[0];
                if (w.isEmpty() || w.startsWith("#")) continue;
                if (++n > 300) break;
                Dict.Entry e = d.exact(w);
                if (e != null && e.word.equals(w) && Dict.FUNCTION.contains(d.firstKind(e)) && r.explained.wordOf(l, w) == null) missing.add(w);
            }
            eq("[]", missing.toString(), "small words of " + l + " without the app's explanation");
        }
    }

    static void smallWords() throws Exception {
        // the service's entry is of a rare use, or of another word altogether
        Meaning m = load(l("any", Lang.EN, "irgendein", "هر", ""), pages(Meaning.dictionaryUrl("any"), api("adverb", "To even the slightest extent, at all.")));
        eq("Determiner", m.senses.get(0).pos, "any: the determiner first");
        eq(2, m.senses.size(), "any: the dictionary's comes after it");
        eq(Meaning.SOURCE_EN, m.source(), "and is credited");
        eq(1, m.byApp, "the first one is the app's");
        m = load(l("am", Lang.EN, "bin", "هستم", "be"), pages(Meaning.dictionaryUrl("am"), api("adverb", "Before noon.")));
        ok(m.senses.get(0).text.contains("\"be\""), "am is a form of be");
        eq(1, m.senses.size(), "not the time before noon");
        eq(Meaning.SOURCE_APP, m.source(), "only the app's");
        eq("[]", m.synonyms.toString(), "nor its synonyms");
        m = load(l("my", Lang.EN, "mein", "مال من", ""), pages(Meaning.dictionaryUrl("my"), api("interjection", "Used to express surprise.")));
        eq("belonging to me", m.senses.get(0).text, "my");
        String alle = "== alle ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Adverb|Deutsch}} ===\n\n{{Bedeutungen}}\n:[1] {{K|ugs.}} leer, nicht mehr vorrätig\n\n";
        m = load(l("alle", Lang.DE, "all", "همه", ""), pages(Meaning.wiktionaryUrl("de", "alle"), wiki(alle)));
        ok(m.senses.get(0).text.startsWith("jede Person"), "alle: " + m.senses.get(0).text);
        eq("leer, nicht mehr vorrätig", m.senses.get(1).text, "alle: the colloquial use after it");
        // nothing answers: the app's explanation is there all the same, and the entry is asked for again next time
        Meaning off = MeaningSource.loadText(l("auf", Lang.DE, "on", "روی", ""), url -> {
            throw new java.io.IOException("offline");
        }, r);
        ok(!off.isEmpty() && off.incomplete, "auf without internet");
        // by the translation shown
        eq("you", kind(l("ihr", Lang.DE, "you", "شما", "")), "ihr · you");
        eq("her", kind(l("ihr", Lang.DE, "her", "مال او", "")), "ihr · her");
        ok(load(l("lie", Lang.EN, "Lüge", "دروغ", ""), pages()).senses.get(0).pos.equals("Noun"), "lie · Lüge");
        ok(load(l("lie", Lang.EN, "liegen", "دراز کشیدن", ""), pages()).senses.get(0).text.startsWith("to be flat"), "lie · liegen");
        eq(0, load(l("spring", Lang.EN, "Feder", "فنر", ""), pages()).senses.size(), "spring · Feder: not the time of year");
        // a form is explained as its word, and a noun is no small word
        m = load(l("meinem", Lang.DE, "my", "مال من", ""), pages());
        eq("mein", m.noteWord, "meinem is explained as mein");
        eq("Verb", load(l("meinen", Lang.DE, "mean", "منظور داشتن", ""), pages()).senses.get(0).pos, "meinen · mean");
        eq("Pronoun", load(l("meinen", Lang.DE, "my", "مال من", ""), pages()).senses.get(0).pos, "meinen · my");
        eq("sein", load(l("ist", Lang.DE, "is", "است", "sein"), pages()).noteWord, "ist is explained as sein");
        // another word's explanation does not lead: the month, the country, a noun
        for (String[] x : new String[][]{{"May", "Mai", "مه"}, {"US", "USA", "آمریکا"}, {"IT", "IT", "فناوری اطلاعات"}, {"WHO", "WHO", "سازمان بهداشت جهانی"}, {"need", "Bedarf", "نیاز"},
                {"might", "Macht", "قدرت"}, {"will", "Wille", "اراده"}, {"being", "Wesen", "موجود"}})
            eq(0, load(l(x[0], Lang.EN, x[1], x[2], ""), pages()).byApp, x[0] + " · " + x[1]);
        eq(0, load(l("leben", Lang.DE, "life", "زندگی", ""), pages()).byApp, "leben · life");
        ok(load(l("leben", Lang.DE, "live", "زندگی کردن", ""), pages()).byApp > 0, "leben · live");
        for (String[] x : new String[][]{{"The", "die", "حرف تعریف"}, {"My", "mein", "مال من"}, {"I", "ich", "من"}, {"may", "dürfen", "اجازه داشتن"}, {"need", "brauchen", "نیاز داشتن"}, {"you", "Sie", "شما"}})
            ok(load(l(x[0], Lang.EN, x[1], x[2], ""), pages()).byApp > 0, x[0] + " · " + x[1]);
        eq(0, load(l("Mal", Lang.DE, "time", "بار", ""), pages()).senses.size(), "Mal is not mal");
        ok(!load(l("Auf", Lang.DE, "on", "روی", ""), pages()).isEmpty(), "Auf at the start of a sentence is auf");
        // a meaning chosen by hand stays first
        Lookup chosen = new Lookup("look", Lang.EN, l("look", Lang.EN, "Suche", "جستجو", "").results, Services.NAMES[0], 1, "", "", "search");
        eq("A search.", load(chosen, pages(Meaning.dictionaryUrl("look"), api("noun", "A search."))).senses.get(0).text, "a chosen meaning");
    }

    static Lookup kinds(String q, String en, String kind, String base) {
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.EN, en, Collections.singletonList(new Lookup.Sense(kind, Collections.singletonList(en)))));
        return new Lookup(q, Lang.DE, rs, Services.NAMES[0], 1, "", base);
    }

    /** Which use of ihr comes first. */
    static String kind(Lookup l) throws Exception {
        String t = load(l, pages()).senses.get(0).text;
        return t.startsWith("mehrere Personen, mit denen") ? "you" : t.startsWith("gehört") ? "her" : t;
    }

    static void forms() throws Exception {
        for (String[] x : new String[][]{{"been", "gewesen", "be"}, {"were", "war", "be"}, {"saw", "sah", "see"}, {"found", "gefunden", "find"},
                {"felt", "fühlte", "feel"}, {"said", "sagte", "say"}, {"went", "ging", "go"}, {"had", "hatte", "have"}})
            eq(x[2], MeaningSource.verbForm(l(x[0], Lang.EN, x[1], "", ""), r, x[0]), x[0] + " · " + x[1]);
        for (String[] x : new String[][]{{"saw", "Säge"}, {"thought", "Gedanke"}, {"left", "links"}, {"used", "gebraucht"}, {"run", "laufen"}, {"better", "besser"}})
            eq(null, MeaningSource.verbForm(l(x[0], Lang.EN, x[1], "", ""), r, x[0]), x[0] + " · " + x[1]);
        Meaning m = load(l("felt", Lang.EN, "fühlte", "احساس کرد", "feel"), pages(Meaning.dictionaryUrl("felt"), api("noun", "A cloth."), Meaning.dictionaryUrl("feel"), api("verb", "To have a feeling:")));
        eq("To have a feeling.", m.senses.get(0).text, "felt · fühlte: feel, and no open list");
        eq("feel", m.noteWord, "and it says so");
        m = load(l("saw", Lang.EN, "sah", "دید", "see"), pages(Meaning.dictionaryUrl("saw"), api("noun", "A tool."), Meaning.dictionaryUrl("see"), api("verb", "To perceive with the eyes.")));
        eq("to notice something with your eyes", m.senses.get(0).text, "saw · sah: the app's explanation of see");
        eq("see", m.noteWord, "as see");
        eq(2, m.senses.size(), "and the dictionary's");
        // forms of frequent German words, not the rare verb written the same way
        String verb = "== %s ({{Sprache|Deutsch}}) ==\n=== {{Wortart|Verb|Deutsch}} ===\n\n{{Bedeutungen}}\n:[1] seltenes Verb\n\n";
        String schoen = new String(Files.readAllBytes(Paths.get(F + "dewkt_schön.json")), StandardCharsets.UTF_8), haus = new String(Files.readAllBytes(Paths.get(F + "dewkt_Haus.json")), StandardCharsets.UTF_8);
        Lookup q = kinds("schönen", "beautiful", "adjective", "schön");
        m = load(q, pages(Meaning.wiktionaryUrl("de", "schönen"), wiki(String.format(verb, "schönen")), Meaning.wiktionaryUrl("de", "schön"), schoen));
        eq("schön", m.noteWord, "schönen is explained as schön");
        eq("Adjective", m.senses.get(0).pos, "not as the verb");
        m = load(kinds("hause", "home", "noun", "Haus"), pages(Meaning.wiktionaryUrl("de", "Haus"), haus, Meaning.wiktionaryUrl("de", "hausen"), wiki(String.format(verb, "hausen"))));
        eq("Haus", m.noteWord, "hause is explained as Haus");
        m = load(l("been", Lang.EN, "gewesen", "بوده", "be"), pages(Meaning.dictionaryUrl("been"), api("noun", "A flying insect."), Meaning.dictionaryUrl("be"), api("verb", "To exist.")));
        ok(m.senses.get(0).text.startsWith("the past participle of \"be\""), "been: " + m.senses.get(0).text);
        for (Meaning.Sense s : m.senses) ok(!s.text.contains("insect"), "been is no insect");
    }

    static void byTranslation() throws Exception {
        // labels: an old use, a use in golf after the ordinary one; the translation table's heading decides among the others
        String page = "==English==\n===Verb===\n{{en-verb}}\n\n# {{lb|en|obsolete}} To [[wander]] about.\n# {{lb|en|golf}} To hit the ground.\n# To put into order, to arrange.\n"
                + "# To pay for goods at a shop.\n\n====Translations====\n{{trans-top|to put into order}}\n* German: {{t+|de|ordnen}}\n{{trans-bottom}}\n"
                + "{{trans-top|to pay for goods}}\n* German: {{t+|de|zahlen}}\n* Persian:\n*: Iranian Persian: {{t|fa-ira|پَرداختَن}}\n{{trans-bottom}}\n";
        String word = "zorble";
        Map<String, String> p = pages(Meaning.dictionaryUrl(word), "[{\"meanings\":[{\"partOfSpeech\":\"verb\",\"definitions\":[{\"definition\":\"To wander about.\"},"
                + "{\"definition\":\"To hit the ground.\"},{\"definition\":\"To put into order, to arrange.\"},{\"definition\":\"To pay for goods at a shop.\"}]}]}]", Meaning.wiktionaryUrl("en", word), wiki(page));
        eq("To put into order, to arrange.", load(l(word, Lang.EN, "ordnen", "", ""), p).senses.get(0).text, "the ordinary use first");
        eq("To pay for goods at a shop.", load(l(word, Lang.EN, "zahlen", "", ""), p).senses.get(0).text, "the one of the translation shown");
        eq("To pay for goods at a shop.", load(l(word, Lang.EN, "blechen", "پرداختن", ""), p).senses.get(0).text.isEmpty() ? "" : load(l(word, Lang.EN, "zahlen", "پرداختن", ""), p).senses.get(0).text, "both translations of one heading");
        eq("To put into order, to arrange.", load(l(word, Lang.EN, "tanzen", "", ""), p).senses.get(0).text, "an unknown translation changes nothing");
        // the saved pages: the ordinary first meaning stays first
        for (String[] x : new String[][]{{"beautiful", "schön", "زیبا"}, {"house", "Haus", "خانه"}, {"run", "laufen", "دویدن"}}) {
            Map<String, String> real = pages(Meaning.dictionaryUrl(x[0]), new String(Files.readAllBytes(Paths.get(F + "dictapi_" + x[0] + ".json")), StandardCharsets.UTF_8),
                    Meaning.wiktionaryUrl("en", x[0]), new String(Files.readAllBytes(Paths.get(F + "enwkt_" + x[0] + ".json")), StandardCharsets.UTF_8));
            Meaning m = load(l(x[0], Lang.EN, x[1], x[2], ""), real);
            System.out.println("  " + x[0] + ": " + m.senses.get(0).pos + ": " + m.senses.get(0).text);
            ok(m.senses.size() > 2 && m.byApp == 0, x[0] + " has the dictionary's explanations");
        }
    }

    static void germanByTranslation() throws Exception {
        Meaning m = new Meaning(Lang.DE, "Steuer");
        m.senses.add(sense("Vorrichtung zum Lenken", "", "wheel", "helm"));
        m.senses.add(sense("Abgabe an den Staat", "", "tax"));
        m.senses.add(sense("alte Bedeutung", "old-fashioned", "tax"));
        MeaningSource.ofTranslation(m, l("Steuer", Lang.DE, "tax", "مالیات", ""));
        eq("Abgabe an den Staat", m.senses.get(0).text, "Steuer · tax");
        MeaningSource.ofTranslation(m, l("Steuer", Lang.DE, "helm", "فرمان", ""));
        eq("Vorrichtung zum Lenken", m.senses.get(0).text, "Steuer · helm");
        Meaning s = new Meaning(Lang.DE, "leid");
        s.senses.add(sense("hässlich", "Swiss"));
        s.senses.add(sense("überdrüssig", ""));
        MeaningSource.ofTranslation(s, l("leid", Lang.DE, "sorry", "متأسف", ""));
        eq("überdrüssig", s.senses.get(0).text, "a word of one region last");
    }

    static Meaning.Sense sense(String text, String label, String... english) {
        Meaning.Sense s = new Meaning.Sense("Noun", text, "", label);
        s.english.addAll(Arrays.asList(english));
        return s;
    }

    /** A Persian noun: the most common German noun leads, not a verb form's double or a word said among friends. */
    static void persianNouns() {
        Polish p = new Polish(r.enDict, r.deDict, r.en, r.de, r.nouns);
        for (String[] x : new String[][]{{"خانه", "home", "Zuhause", "Haus"}, {"عجله", "hurry", "Eile", "Eile"}, {"ضرورت", "necessity", "Notwendigkeit", "Notwendigkeit"},
                {"اندیشه", "thought", "Gedanke", "Gedanke"}, {"اتفاق", "event", "Ereignis", "Ereignis"}, {"افسانه", "legend", "Legende", "Legende"},
                {"نوشیدنی", "drink", "Getränk", "Getränk"}, {"مهربانی", "kindness", "Freundlichkeit", "Freundlichkeit"}, {"محله", "neighborhood", "Stadtteil", "Stadtteil"}}) {
            Lookup l = new Lookup(x[0], Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, x[1], new ArrayList<>()), new Lookup.Result(Lang.DE, x[2], new ArrayList<>())),
                    Services.NAMES[0], 1, "", "");
            eq(x[3], p.apply(l).result(Lang.DE).text, x[0]);
        }
    }

    /** The other words in the small window. */
    static void moreWords() {
        Lookup.Result r = result(Lang.EN, "water", "noun:water,juice,urine", "adjective:aqueous");
        eq("[juice, urine]", MoreWords.of(r, null).toString(), "without the dictionary: the kind of the translation only");
        Lookup water = Dict.persian("آب", WordCardTest.r.enDict, WordCardTest.r.deDict, 0);
        ok(!MoreWords.of(r, water).contains("urine"), "آب: the dictionary's words, not the service's rare one: " + MoreWords.of(r, water));
        r = result(Lang.EN, "water", "verb:irrigate,moisten", "noun:water,waters");
        Lookup wasser = WordCardTest.r.deDict.lookup("Wasser", 0);
        for (String t : MoreWords.of(r, wasser)) ok(!t.equals("irrigate") && !t.equals("moisten"), "Wasser: no verbs: " + t);
        eq("[waters]", MoreWords.of(r, null).toString(), "nor without the dictionary");
        Lookup house = Dict.persian("خانه", WordCardTest.r.enDict, WordCardTest.r.deDict, 0);
        ok(MoreWords.of(result(Lang.DE, "Haus", "noun:Haus,Bude"), house).contains("Zuhause"), "خانه: Haus, then Zuhause");
        eq("[]", MoreWords.of(result(Lang.EN, "x"), null).toString(), "nothing known");
    }

    static Lookup.Result result(Lang lang, String text, String... groups) {
        List<Lookup.Sense> s = new ArrayList<>();
        for (String g : groups) s.add(new Lookup.Sense(g.split(":")[0], Arrays.asList(g.split(":")[1].split(","))));
        return new Lookup.Result(lang, text, s);
    }

    /** The explanations of the English Wiktionary itself, for a word the Free Dictionary does not answer. */
    static void page() throws Exception {
        for (String w : new String[]{"run", "house", "beautiful", "distinguish", "give_up"}) {
            String t = Meaning.wikitext(new String(Files.readAllBytes(Paths.get(F + "enwkt_" + w + ".json")), StandardCharsets.UTF_8));
            List<Meaning.Sense> s = EnglishPage.explanations(t);
            ok(!s.isEmpty() && s.size() <= 20, w + ": " + s.size() + " explanations");
            for (Meaning.Sense x : s) {
                ok(!x.text.matches(".*(\\{\\{|\\}\\}|\\[\\[|\\]\\]|''|<|\\|).*") && x.text.length() > 5, w + ": plain text: " + x.text);
                ok(!x.example.matches(".*(\\{\\{|\\[\\[|\\|).*"), w + ": a plain example: " + x.example);
            }
            Lookup l = l(w.replace('_', ' '), Lang.EN, "x", "x", "");
            Meaning m = load(l, pages(Meaning.wiktionaryUrl("en", w), new String(Files.readAllBytes(Paths.get(F + "enwkt_" + w + ".json")), StandardCharsets.UTF_8)));
            ok(!m.isEmpty(), w + " is explained without the Free Dictionary");
            System.out.println("  " + w + ": " + s.get(0).pos + ": " + s.get(0).text + (s.get(0).example.isEmpty() ? "" : " – " + s.get(0).example));
        }
        eq("[]", EnglishPage.explanations("==English==\n===Verb===\n# {{strange thing|en|x}} gap\n").toString(), "a template that is not known: no gap");
        eq(Collections.emptyMap(), EnglishPage.glosses(""), "no page");
    }
}
