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
        split();
        cards();
        chips();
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
            int lit = 0;
            for (Senses.Option o : os) if (Senses.shown(l, o)) {
                lit++;
                if (lang != Lang.FA) for (Lookup.Result r : l.results) ok(o.names(r.lang, r.text), word + " as " + text(l) + ": lit " + o.label);
            }
            eq(1, lit, word + ": the dictionary's answer is one of its meanings, " + text(l));
            if (lang == Lang.FA) ok(Senses.shown(l, os.get(0)), word + ": the usual meaning first, got " + text(l));
            Set<String> senses = new HashSet<>();
            for (Senses.Option o : os) {
                Lookup c = choose(l, o);
                for (Lookup.Result r : c.results) eq(o.known.get(r.lang), r.text, word + " as " + o.label);
                for (Senses.Option x : os) eq(x == o, Senses.shown(c, x), word + " as " + o.label + ": lit " + x.label);
                for (Lookup.Result r : c.results) eq(o.kind, r.senses.get(0).pos, word + " as " + o.label + ": its kind");
                String card = Notebook.summary(c);
                eq(c, Senses.asMeant(c, os, card, null), word + " as " + o.label + ": stays");
                // saved with this meaning, the page has another one: the card opens with its own
                ok(senses.add(c.sense), word + " as " + o.label + ": a sense of its own, " + c.sense);
                ok(Senses.shown(Senses.asMeant(l, os, card, null), o), word + " saved as " + o.label + ", from the usual one");
                for (Senses.Option x : os) eq(text(c), text(Senses.asMeant(choose(l, x), os, card, null)), word + " saved as " + o.label + ", from " + x.label);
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
        eq("door · Tür", text(Senses.asMeant(in, options(in), "door, in, at\nTür, in, im", null)), "the other meaning's words behind it");
        Lookup ball = l("Ball", Lang.DE, "ball", "توپ"), glass = l("glass", Lang.EN, "شیشه", "Glas");
        eq("dance · مجلس رقص", text(Senses.asMeant(ball, options(ball), "ball\nمجلس رقص", null)), "one word for both in English");
        eq("لیوان · Glas", text(Senses.asMeant(glass, options(glass), "Glas\nلیوان", null)), "one word for both in German");
        Lookup volume = Senses.asMeant(l("Band", Lang.DE, "band", "باند"), Homographs.of(Lang.DE, "Band"), "volume\nجلد", null);
        eq("der", ShownNoun.chosen(volume, nouns.lookup("Band")).articles(), "der Band, when the book is meant");
        eq(nouns.lookup("Band").articles(), ShownNoun.chosen(l("Band", Lang.DE, "band", "باند"), nouns.lookup("Band")).articles(), "all of them, not chosen");
        ok(in == Senses.asMeant(in, options(in), "in, inside\nin", null), "it is that already");
        ok(in == Senses.asMeant(in, options(in), "my own words", null), "a meaning the learner wrote");
        ok(in == Senses.asMeant(in, options(in), "", null), "none");
        Lookup bank = l("Bank", Lang.DE, "bank", "بانک");
        eq("bench · نیمکت", text(Senses.asMeant(bank, options(bank), "bench\nنیمکت", null)), "die Bank im Park");
        Lookup photo = l("عکس", Lang.FA, "picture", "Bild");
        ok(photo == Senses.asMeant(photo, options(photo), "photo\nFoto", null), "the same meaning with another word");
    }

    static Lookup.Sense sense(String kind, String... terms) {
        return new Lookup.Sense(kind, new ArrayList<>(Arrays.asList(terms)));
    }

    static String said(List<Lookup.Sense> ss) {
        StringBuilder b = new StringBuilder();
        for (Lookup.Sense s : ss) b.append(b.length() == 0 ? "" : "; ").append(s.pos).append(": ").append(String.join(", ", s.terms));
        return b.toString();
    }

    /** With one meaning chosen, the words of the others are apart from its own. */
    static void split() {
        List<Lookup.Sense> en1 = Arrays.asList(sense("preposition", "in", "at", "to", "about", "unto"), sense("noun", "door", "gate", "valve"));
        Lookup in = new Lookup("در", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "in", en1),
                new Lookup.Result(Lang.DE, "in", Arrays.asList(sense("preposition", "in", "an", "zu"), sense("noun", "Tür", "Tor")))), Services.NAMES[0], 1, "", "");
        List<Senses.Option> os = options(in);
        Senses.Split s = Senses.split(in, in.result(Lang.EN), os);
        eq(said(en1), said(s.own), "nothing chosen: all as they are");
        eq("", said(s.others), "none apart");
        Lookup door = choose(in, os.get(1));
        s = Senses.split(door, door.result(Lang.EN), os);
        eq("noun: door, gate, valve", said(s.own), "door: its own words");
        eq("preposition: in, at, to, about, unto", said(s.others), "door: those of in are apart");
        s = Senses.split(door, door.result(Lang.DE), os);
        eq("noun: Tür, Tor", said(s.own), "in German too");
        Lookup back = choose(door, os.get(0));
        s = Senses.split(back, back.result(Lang.EN), os);
        eq("preposition: in, at, to, about, unto", said(s.own), "in again");
        eq("noun: door, gate, valve", said(s.others), "and door apart");

        // meanings of one kind: a word that names another one
        Lookup milk = new Lookup("شیر", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "milk", Arrays.asList(sense("noun", "milk", "lion", "tap", "valve", "faucet"))),
                new Lookup.Result(Lang.DE, "Milch", Arrays.asList(sense("noun", "Milch", "Löwe")))), Services.NAMES[0], 1, "", "");
        Lookup lion = choose(milk, options(milk).get(1));
        s = Senses.split(lion, lion.result(Lang.EN), options(milk));
        eq("noun: lion, valve", said(s.own), "lion: a word of no known meaning stays");
        eq("noun: milk, tap, faucet", said(s.others), "milk and tap apart");
        s = Senses.split(lion, lion.result(Lang.DE), options(milk));
        eq("noun: Milch", said(s.others), "in German too");

        // the small window: a few more words of the meaning chosen, none of another one
        Lookup dict = lookup(Lang.FA, "شانه"), shoulder = new Lookup("شانه", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "shoulder",
                Arrays.asList(sense("noun", "shoulder", "comb", "heckle", "scapula"))), new Lookup.Result(Lang.DE, "Schulter", Arrays.asList(sense("noun", "Schulter", "Kamm")))),
                Services.NAMES[0], 1, "", "");
        Lookup comb = choose(shoulder, options(shoulder).get(1));
        for (Lookup d : new Lookup[]{dict, null}) for (Lookup.Result r : comb.results) {
            List<String> more = MoreWords.of(r, d, Senses.apart(comb, r, options(shoulder), d));
            ok(!more.contains("shoulder") && !more.contains("Schulter"), "comb: no word for shoulder, " + more);
        }

        // no word is lost, whatever is chosen
        whole();
        Senses.pairs = Senses.lex(en, de);
        whole();
        // 2.13: with another meaning of its kind, a word nothing tells whose it is waits behind the tap (chateau beside lock)
        Lookup castle = new Lookup("Schloss", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "castle",
                Arrays.asList(sense("noun", "castle", "lock", "chateau", "padlock", "manor"))), new Lookup.Result(Lang.FA, "قلعه", Arrays.asList(sense("noun", "قلعه", "قفل", "کاخ")))),
                Services.NAMES[0], 1, "", "");
        eq("noun: castle, lock, chateau, padlock, manor", said(Senses.split(castle, castle.result(Lang.EN), options(castle)).own), "nothing chosen: all as they are");
        Lookup lock = null;
        for (Senses.Option o : options(castle)) if (o.label.equals("قفل")) lock = choose(castle, o);
        s = Senses.split(lock, lock.result(Lang.EN), options(castle));
        eq("noun: lock, padlock", said(s.own), "the lock: with the padlock, a lock too");
        eq("noun: castle, chateau, manor", said(s.others), "the lock: the others behind the tap");
        eq("lock\nقفل", summary(lock), "its card stays as 2.12 saves it");
        List<String> few = MoreWords.of(lock.result(Lang.EN), null, Senses.apart(lock, lock.result(Lang.EN), options(castle), null));
        eq("[padlock]", few.toString(), "the small window: no chateau, no manor");
        s = Senses.split(comb, comb.result(Lang.EN), options(shoulder));
        eq("noun: comb", said(s.own), "comb: no scapula");
        // the only meaning of its kind keeps all words of the kind (valve is under door, in is a preposition)
        s = Senses.split(door, door.result(Lang.EN), os);
        eq("noun: door, gate, valve", said(s.own), "door: the words of its kind");
        // a verb made with another one is another verb
        for (Senses.Option o : options(lookup(Lang.FA, "نگه داشتن")))
            if (o.label.equals("hold")) ok(!Senses.near(o, lookup(Lang.FA, "نگه داشتن"), Lang.EN, "withhold"), "withhold is not to hold");
        Senses.pairs = null;
    }

    private static String summary(Lookup l) {
        java.util.function.Function<Lookup, List<Senses.Option>> before = Notebook.meanings;
        Notebook.meanings = MeaningsTest::options;
        String out = Notebook.summary(l);
        Notebook.meanings = before;
        return out;
    }

    /** Every word of an answer is with the meaning chosen or with the others. */
    static void whole() {
        for (String key : Homographs.get().all()) {
            Lookup l = lookup(Lang.of(key.substring(0, 2)), key.substring(3));
            for (Senses.Option o : options(l)) {
                Lookup c = choose(l, o);
                for (Lookup.Result r : c.results) {
                    Senses.Split x = Senses.split(c, r, options(l));
                    int all = 0, got = 0;
                    for (Lookup.Sense t : r.senses) all += t.terms.size();
                    for (Lookup.Sense t : x.own) got += t.terms.size();
                    ok(got > 0, key + " as " + o.label + ": its own words first");
                    for (Lookup.Sense t : x.others) got += t.terms.size();
                    eq(all, got, key + " as " + o.label + ": every word is there");
                    for (Lookup.Sense t : x.others) ok(!t.terms.contains(r.text), key + " as " + o.label + ": its word is not apart");
                }
            }
        }
    }

    /** A card saved with a meaning chosen has words of that meaning only, and so do the cards of before 2.12. */
    static void cards() throws IOException {
        java.util.function.Function<Lookup, List<Senses.Option>> before = Notebook.meanings;
        Lookup shoulder = new Lookup("شانه", Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, "shoulder",
                Arrays.asList(sense("noun", "shoulder", "comb", "heckle", "scapula"))), new Lookup.Result(Lang.DE, "Schulter", Arrays.asList(sense("noun", "Schulter", "Kamm")))),
                Services.NAMES[0], 1, "", "");
        Lookup comb = choose(shoulder, options(shoulder).get(1));
        Notebook.meanings = null;
        String old = Notebook.summary(comb);
        eq("comb, shoulder, heckle\nKamm, Schulter", old, "until 2.11");
        try {
            Notebook.meanings = MeaningsTest::options;
            eq("comb, heckle, scapula\nKamm", Notebook.summary(comb), "comb: no word for shoulder on the card");
            // with the dictionaries only words that are surely of the meaning chosen (the shoulder blade is not)
            Senses.pairs = Senses.lex(en, de);
            String now = Notebook.summary(comb);
            eq("comb\nKamm", now, "comb alone");
            Lookup castle = new Lookup("Schloss", Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "castle",
                    Arrays.asList(sense("noun", "castle", "lock", "chateau", "manor"))), new Lookup.Result(Lang.FA, "قلعه", Arrays.asList(sense("noun", "قلعه", "قفل", "کاخ")))),
                    Services.NAMES[0], 1, "", "");
            for (Senses.Option o : options(castle)) if (o.label.equals("قفل")) {
                Lookup lock = choose(castle, o);
                eq("lock\nقفل", Notebook.summary(lock), "the lock: no chateau, no manor");
                eq("noun: قلعه, کاخ", said(Senses.split(lock, lock.result(Lang.FA), options(castle)).others), "کاخ is a castle's word on the page too");
            }
            eq("shoulder, comb, heckle\nSchulter, Kamm", Notebook.summary(shoulder), "nothing chosen: every meaning, as before");
            // chosen again on the page: the card follows, back and forth
            java.io.File dir = Files.createTempDirectory("cards").toFile();
            Notebook nb = new Notebook(new java.io.File(dir, "nb.json"));
            nb.savePage(SaveAs.own(comb, x -> x), "", 1);
            eq(now, nb.get(Lang.FA, "شانه").back, "saved from the page");
            Lookup back = choose(comb, options(comb).get(0));
            eq(true, nb.choose(Lang.FA, "شانه", now, Notebook.summary(back)), "the other meaning chosen");
            ok(!nb.get(Lang.FA, "شانه").back.contains("comb"), "shoulder: no comb, " + nb.get(Lang.FA, "شانه").back);

            // cards of an older version: known from Recent, by the dictionary, or left alone
            java.util.function.Function<CardMeanings.Said, Lookup> dict = c -> lookup(c.lang, c.word);
            nb.get(Lang.FA, "شانه").back = old;
            nb.get(Lang.FA, "شانه").reps = 7;
            nb.save(Lang.FA, "در", "door, in, at\nTür, in, an", "", 2);                  // the learner's own words
            nb.save(Lang.FA, "شیر", "milk, lion\nMilch, Löwe", "", 3).paged = true;       // the first meaning: maybe none was chosen
            List<CardMeanings.Said> found = CardMeanings.find(CardMeanings.of(nb), Arrays.asList(comb), Notebook.meanings, dict);
            eq(1, found.size(), "one card has words of another meaning");
            eq(now, found.get(0).now, "as it is saved now (Recent)");
            found = CardMeanings.find(CardMeanings.of(nb), new ArrayList<>(), Notebook.meanings, dict);
            eq(1, found.size(), "without Recent too");
            eq("comb\nKamm", found.get(0).now, "the words of the other meaning are gone");
            eq(1, CardMeanings.apply(nb, found), "one card changed");
            nb.save();
            Notebook.Card c = nb.get(Lang.FA, "شانه");
            eq("comb\nKamm 7 true", c.back + " " + c.reps + " " + c.saved, "its reviews stay");
            eq("door, in, at\nTür, in, an", nb.get(Lang.FA, "در").back, "the learner's own text stays");
            eq("milk, lion\nMilch, Löwe", nb.get(Lang.FA, "شیر").back, "not sure: stays");
            eq(0, CardMeanings.find(CardMeanings.of(nb), Arrays.asList(comb), Notebook.meanings, dict).size(), "nothing left to do");
            c.back = "comb";
            eq(0, CardMeanings.apply(nb, found), "changed meanwhile: not touched");
            // the star of a Persian word wrote it: not looked at
            c.back = old;
            c.star = Arrays.asList(old);
            for (CardMeanings.Said x : CardMeanings.of(nb)) ok(!x.word.equals("شانه"), "the star's own lines");
            // a card that already is the one meaning, or none of the word's
            eq(null, CardMeanings.without("hairdo\nFrisur", lookup(Lang.FA, "شانه"), options(shoulder)), "another text");

            // every word with several meanings: the words in front stay, those of the other meanings go
            int cleaned = 0;
            for (String key : Homographs.get().all()) {
                Lookup l = lookup(Lang.of(key.substring(0, 2)), key.substring(3));
                List<Senses.Option> all = options(l);
                for (Senses.Option o : all) {
                    Lookup ch = choose(l, o);
                    String was = Notebook.summary(ch.results), own = Notebook.summary(ch);
                    String got = CardMeanings.without(was, l, all);
                    for (String text : got == null ? new String[]{own} : new String[]{own, got}) {
                        String[] a = was.split("\n"), b = text.split("\n");
                        eq(a.length, b.length, key + " as " + o.label + ": a line for each language");
                        for (int i = 0; i < Math.min(a.length, b.length); i++) {
                            eq(a[i].split("[,،]")[0], b[i].split("[,،]")[0], key + " as " + o.label + ": its word in front");
                            String[] ts = b[i].split("[,،] ");
                            for (int k = 1; k < ts.length; k++) for (Senses.Option x : all) if (x != o)
                                for (Lookup.Result r : ch.results) if (r.lang != l.source && r.text.equals(ts[0]))
                                    ok(!Senses.says(x, r.lang, ts[k]) || Senses.says(o, r.lang, ts[k]), key + " as " + o.label + ": " + ts[k] + " is " + x.label);
                        }
                    }
                    if (got != null && !got.equals(was)) cleaned++;
                    if (o == all.get(0)) eq(true, got == null, key + ": the first meaning is left alone");
                }
            }
            ok(cleaned > 50, "cards of an older version put right: " + cleaned);
        } finally {
            Notebook.meanings = before;
            Senses.pairs = null;
        }
    }

    /** The chip of a small word that is the same in both languages (in) says which one it is. */
    static void chips() {
        Set<String> small = new HashSet<>(Arrays.asList("preposition", "conjunction", "particle", "pronoun", "determiner"));
        int n = 0;
        for (String key : Homographs.get().all()) for (Senses.Option o : Homographs.of(Lang.of(key.substring(0, 2)), key.substring(3))) {
            ok(o.hint.isEmpty() || Text.hasPersian(o.hint) && o.hint.length() <= 24, key + ": " + o.hint);
            ok(!o.kind.contains("~"), key + ": the kind alone");
            if (!o.hint.isEmpty()) n++;
            if (key.startsWith("fa") && o.kind.equals("preposition")) ok(!o.hint.isEmpty(), key + " as " + o.label + ": says which one");
            if (small.contains(o.kind) && o.label.equalsIgnoreCase(o.known.get(Lang.DE))) ok(!o.hint.isEmpty(), key + " as " + o.label + " in both languages");
        }
        ok(n > 25, n + " with a hint");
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
            boolean same = false;
            for (String m : w.meaning(lang).split("[\n,]")) for (Lookup.Result r : as.results) same |= Homographs.same(m, r.text);
            // the same meaning by another of its names (قرص: pill, tablet)
            for (Senses.Option o : Homographs.of(as)) same |= Senses.shown(as, o) && Senses.meant(l("", Lang.FA), Arrays.asList(o), w.meaning(lang)) == o
                    || Senses.shown(as, o) && o.names(Lang.DE, w.bare(Lang.DE));
            ok(same, q + ": " + text(as) + " for " + w.meaning(lang).replace('\n', '/'));
        }
        Topics topics = Topics.read(asset("topics.txt"));
        int cards = 0;
        for (Topics.Topic t : topics.all) for (Topics.Word w : t.words) for (Lang lang : Lang.values()) {
            // starred on the group's page, opened from the card
            String q = w.bare(lang);
            Lookup l = lookup(lang, q);
            if (l == null) continue;
            Lookup page = Senses.asMeant(l, options(l), w.meaning(lang), w.sense(lang));
            String card = Notebook.summary(page);
            Lookup again = Senses.asMeant(l, options(l), card, topics.meant(q, lang, card));
            cards++;
            boolean same = false;
            for (Lookup.Result r : again.results) same |= Homographs.same(r.text, page.result(r.lang).text);
            ok(same, q + " saved as " + text(page) + " opens as " + text(again));
        }
        ok(cards > 1000, "cards of word groups");
        Lookup tick = lookup(Lang.EN, "tick");
        eq("ضربدر زدن · ankreuzen", text(Senses.asMeant(tick, options(tick), "ضربدر زدن, کنه\nankreuzen, Zecke", topics.meant("tick", Lang.EN, "ضربدر زدن, کنه\nankreuzen, Zecke"))), "tick of the tasks");
        eq(null, topics.meant("tick", Lang.EN, "my own words"), "a meaning the learner wrote");
        Lookup race = l("race", Lang.EN, "مسابقه", "Rennen");
        eq("مسابقه دادن · rennen", text(Senses.asMeant(race, Arrays.asList(new Senses.Option("مسابقه", Lang.FA, false, "noun"), new Senses.Option("مسابقه دادن", Lang.FA, false, "verb")),
                "مسابقه دادن\nrennen", null)), "one word in German, another in Persian");
        System.out.println("word groups: " + words + " words, " + other + " open with another meaning than their usual one");
        ok(words > 1000, "word groups");
    }
}
