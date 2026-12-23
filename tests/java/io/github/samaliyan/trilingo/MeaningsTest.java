package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Words with several meanings (assets/meanings.txt): each can be chosen, and a word opened with a meaning shows that one. */
public final class MeaningsTest {
    private static int checks, failures;
    static final String A = "app/src/main/assets/";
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

    static FileInputStream asset(String name) throws IOException {
        return new FileInputStream(A + name);
    }

    public static void main(String[] args) throws IOException {
        de = Dict.read(Lang.DE, asset("dict_de.txt"));
        en = Dict.read(Lang.EN, asset("dict_en.txt"));
        nouns = Nouns.read(asset("de_nouns.txt"));
        Homographs.set(Homographs.read(asset("meanings.txt")));
        list();
        chosen();
        door();
        answers();
        openedWith();
        groups();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static Lookup l(String q, Lang s, String... words) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (int i = 0; i < words.length; i++) rs.add(new Lookup.Result(s.targets()[i], words[i], new ArrayList<>()));
        return new Lookup(q, s, rs, Services.NAMES[0], 1, "", "");
    }

    static String text(Lookup l) {
        StringBuilder b = new StringBuilder();
        for (Lookup.Result r : l.results) b.append(b.length() == 0 ? "" : " · ").append(r.text);
        return b.toString();
    }

    static List<Senses.Option> options(Lookup l) {
        return Senses.offered(l, null, l.source == Lang.DE ? de : l.source == Lang.EN ? en : null, en, de, null);
    }

    static Lookup lookup(Lang lang, String word) {
        return lang == Lang.FA ? Dict.persian(word, en, de, 1) : (lang == Lang.DE ? de : en).lookup(word, 1);
    }

    static Lookup choose(Lookup l, Senses.Option o) {
        Map<Lang, String> by = new EnumMap<>(o.known);
        return Senses.choose(l, o, by, Senses.sense(l, o, by));
    }

    /** The list itself: no word twice, two meanings or more, no meaning twice, German nouns with an article. */
    static void list() throws IOException {
        Set<String> seen = new HashSet<>(), kinds = new HashSet<>(Arrays.asList("noun", "proper noun", "verb", "adjective", "adverb", "preposition",
                "conjunction", "pronoun", "determiner", "particle", "interjection"));
        int n = 0;
        for (String line : Files.readAllLines(Paths.get(A + "meanings.txt"), StandardCharsets.UTF_8)) {
            if (line.startsWith("#")) continue;
            n++;
            String[] f = line.split("\t");
            ok(f.length >= 4, "two meanings: " + line);
            ok(seen.add(f[0] + "|" + f[1]), "once: " + f[1]);
            Lang lang = Lang.of(f[0]);
            List<Senses.Option> os = Homographs.of(lang, f[1]);
            eq(f.length - 2, os.size(), "read: " + line);
            ok(lookup(lang, f[1]) != null, "in the dictionary: " + f[1]);
            for (Senses.Option o : os) {
                ok(kinds.contains(o.kind), f[1] + ": kind " + o.kind);
                String g = o.known.get(Lang.DE);
                ok(g == null || !o.kind.equals("noun") || nouns.lookup(g) != null, f[1] + ": the article of " + g);
                ok(g == null || Character.isUpperCase(g.charAt(0)) == (o.kind.equals("noun") || o.kind.equals("proper noun")), f[1] + ": " + g + " as " + o.kind);
                ok(Text.hasPersian(o.label) == (lang != Lang.FA), f[1] + ": the chip's language, " + o.label);
            }
        }
        ok(n > 200, n + " words");
        eq(n, Homographs.get().all().size(), "every line read");
    }

    /** Each meaning chosen is the one shown, alone, with its kind first; the dictionary's Persian answer is the first one. */
    static void chosen() {
        for (String key : Homographs.get().all()) {
            Lang lang = Lang.of(key.substring(0, 2));
            String word = key.substring(3);
            Lookup l = lookup(lang, word);
            List<Senses.Option> os = Homographs.of(l);
            eq(os, options(l), word + ": offered");
            if (lang == Lang.FA) ok(Senses.shown(l, os.get(0)), word + ": the usual meaning first, got " + text(l));
            for (Senses.Option o : os) {
                Lookup c = choose(l, o);
                for (Lookup.Result r : c.results) eq(o.known.get(r.lang), r.text, word + " as " + o.label);
                for (Senses.Option x : os) eq(x == o, Senses.shown(c, x), word + " as " + o.label + ": lit " + x.label);
                for (Lookup.Result r : c.results) eq(o.kind, r.senses.get(0).pos, word + " as " + o.label + ": its kind");
                eq(c, Senses.asMeant(c, os, Notebook.summary(c), null), word + " as " + o.label + ": stays");
            }
        }
    }

    /** در: the learner looks for the door and gets "in". */
    static void door() {
        Lookup in = l("در", Lang.FA, "in", "in");
        List<Senses.Option> os = options(in);
        eq(2, os.size(), "in and door");
        ok(Senses.shown(in, os.get(0)) && !Senses.shown(in, os.get(1)), "in is lit");
        Lookup door = choose(in, os.get(1));
        eq("door · Tür", text(door), "chosen");
        eq("die", nouns.lookup("Tür").articles(), "die Tür");
        eq("comb · Kamm", text(choose(l("شانه", Lang.FA, "shoulder", "Schulter"), options(l("شانه", Lang.FA, "shoulder", "Schulter")).get(1))), "shoulder, comb");
    }

    /** A service's answer: which meaning is lit, and its two translations are of one meaning. */
    static void answers() {
        for (String[] x : new String[][]{{"fa", "عکس", "picture", "Bild", "photo"}, {"fa", "ساعت", "clock", "Uhr", "clock"}, {"fa", "شب", "evening", "Abend", "evening"},
                {"fa", "همسر", "spouse", "Ehemann", "husband"}, {"de", "Band", "band", "باند", "گروه موسیقی"}, {"de", "Boden", "floor", "کف", "کف"}, {"en", "glass", "Glas", "شیشه", "شیشه"}}) {
            Lang lang = Lang.of(x[0]);
            Lookup l = l(x[1], lang, lang == Lang.EN ? new String[]{x[3], x[2]} : new String[]{x[2], x[3]});
            StringBuilder lit = new StringBuilder();
            for (Senses.Option o : options(l)) if (Senses.shown(l, o)) lit.append(o.label);
            eq(x[4], lit.toString(), x[1] + " as " + text(l));
        }
        eq("clock · Uhr", text(Homographs.agree(l("ساعت", Lang.FA, "hour", "Uhr"))), "one meaning in both languages");
        eq("in · in", text(Homographs.agree(l("در", Lang.FA, "door", "in"))), "the more usual one of the two");
        Lookup odd = l("در", Lang.FA, "portal", "Tür");
        ok(odd == Homographs.agree(odd), "a word of no meaning in the list is left as it is");
        Lookup haus = l("Haus", Lang.DE, "house", "خانه");
        ok(haus == Homographs.agree(haus), "a word that is not in the list");
    }

    /** A word opened from a saved card, a list, the word of the day: with the meaning it has there. */
    static void openedWith() {
        Lookup in = l("در", Lang.FA, "in", "in");
        eq("door · Tür", text(Senses.asMeant(in, options(in), "door\nTür", null)), "a saved card");
        eq("door · Tür", text(Senses.asMeant(in, options(in), "gate, door", null)), "one of two words");
        ok(in == Senses.asMeant(in, options(in), "in, inside\nin", null), "it is that already");
        ok(in == Senses.asMeant(in, options(in), "my own words", null), "a meaning the learner wrote");
        ok(in == Senses.asMeant(in, options(in), "", null), "none");
        Lookup bank = l("Bank", Lang.DE, "bank", "بانک");
        eq("bench · نیمکت", text(Senses.asMeant(bank, options(bank), "bench\nنیمکت", null)), "die Bank im Park");
        Lookup photo = l("عکس", Lang.FA, "picture", "Bild");
        ok(photo == Senses.asMeant(photo, options(photo), "photo\nFoto", null), "the same meaning with another word");
    }

    /** Every word of the word groups ("See all"), tapped: the page has the meaning the group gives. */
    static void groups() throws IOException {
        int words = 0, other = 0;
        for (Topics.Topic t : Topics.read(asset("topics.txt")).all) for (Topics.Word w : t.words) for (Lang lang : Lang.values()) {
            String q = w.bare(lang);
            Lookup l = lookup(lang, q);
            if (l == null) continue;
            words++;
            Lookup as = Senses.asMeant(l, options(l), w.meaning(lang), w.sense(lang));
            if (as != l) other++;
            boolean same = Senses.says(as, w.meaning(lang));
            // the same meaning by another of its names (قرص: pill, tablet)
            for (Senses.Option o : Homographs.of(as)) same |= Senses.shown(as, o) && Senses.meant(l("", Lang.FA), java.util.Arrays.asList(o), w.meaning(lang)) == o
                    || Senses.shown(as, o) && o.names(Lang.DE, w.bare(Lang.DE));
            ok(same, q + ": " + text(as) + " for " + w.meaning(lang).replace('\n', '/'));
        }
        System.out.println("word groups: " + words + " words, " + other + " open with another meaning than their usual one");
        ok(words > 1000, "word groups");
    }
}
