package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The learner's cards under the star, for every Persian word of both dictionaries and every kind of card its word may have:
 * what the star adds it takes off again, letter for letter; it never takes a card with more on it without asking; two words
 * are two cards; and a backup, merged either way, loses no meaning and no card.
 */
public final class StarTest {
    private static int checks, failures;

    private static void eq(Object want, Object got, String what) {
        checks++;
        if (!String.valueOf(want).equals(String.valueOf(got)) && ++failures <= 40)
            System.out.println("FAIL " + what + ": expected <" + want + "> but got <" + got + ">");
    }

    /** As above, for the millions of checks: the text is put together only for a failure. */
    private static void eq(Object want, Object got, Object of, String what) {
        checks++;
        if (!want.equals(got) && ++failures <= 40) System.out.println("FAIL " + (of instanceof Object[] ? Arrays.toString((Object[]) of) : of) + ": " + what + ": expected <" + want + "> but got <" + got + ">");
    }

    private static final String A = "app/src/main/assets/";
    private static final long NOW = 1_700_000_000_000L;
    private static Dict en, de;
    private static Nouns nouns;
    private static Resolver res;
    /** The lookups of all Persian words, and what each is saved as for who learns German, and English. */
    private static final List<Lookup> lookups = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        en = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        de = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        res = new Resolver(Words.read(Lang.EN, new FileInputStream(A + "words_en.txt")), Words.read(Lang.DE, new FileInputStream(A + "words_de.txt")), nouns, en, de);
        res.learning = Lang.DE;
        Notebook.shown = (l, w) -> res.bare(w, l);
        Notebook.lists = res;
        for (String w : persianWords()) {
            Lookup l = res.offline(res.prepare(w, Lang.FA, null), false, 0);
            if (l != null && l.source == Lang.FA && SaveAs.can(l)) lookups.add(l);
        }
        everyStar();
        twoWords();
        twoArticles();
        oldCards();
        smallThings();
        classWords();
        lists();
        backups();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static Set<String> persianWords() throws Exception {
        Set<String> words = new LinkedHashSet<>();
        for (String f : new String[]{"dict_de.txt", "dict_en.txt"}) for (String line : Files.readAllLines(Paths.get(A + f), StandardCharsets.UTF_8))
            for (String part : line.split("\t")) if (part.startsWith("fa="))
                for (String kind : part.substring(3).split(";")) for (String t : kind.substring(kind.indexOf(':') + 1).split(",")) if (!t.trim().isEmpty()) words.add(t.trim());
        return words;
    }

    // ------------------------------------------------------------------ the star, as the page has it

    private static SaveAs star(Notebook nb, Lookup l, Lang learning) {
        SaveAs own = SaveAs.own(l, res::germanCase);
        if (l.source != Lang.FA || nb.isSaved(own.lang, own.word)) return own;
        Dict its = learning == Lang.DE ? de : en, other = learning == Lang.DE ? en : de;
        return SaveAs.of(l, learning, res::germanCase, nouns, w -> its.lookup(w, 0), w -> other.lookup(w, 0));
    }

    /** A tap on a star that is off. */
    private static void on(Notebook nb, SaveAs as) {
        if (nb.lacks(as)) nb.addMeaning(as);
        else nb.savePage(as, "", NOW);
    }

    private static SaveAs own(Lang l, String word, String en, String fa) {
        List<Lookup.Result> rs = new ArrayList<>();
        if (!en.isEmpty()) rs.add(new Lookup.Result(l == Lang.EN ? Lang.DE : Lang.EN, en, new ArrayList<>()));
        if (!fa.isEmpty()) rs.add(new Lookup.Result(Lang.FA, fa, new ArrayList<>()));
        return SaveAs.own(new Lookup(word, l, rs, "t", 1), res::germanCase);
    }

    /** The cards a word may have already. */
    private enum Kind {
        NONE, PAGE, OLD, OWN_TEXT, NO_PERSIAN, ODD_LINES, SPACES, BLANK, PERSIAN_FIRST, JOINED, EDITED, LEARN, CLASS, IMPORT, REVIEWED, PERSIAN_CARD
    }

    /** A notebook with a card of the kind for the word of this lookup; null where there is none of it. */
    private static Notebook with(Kind kind, Lookup l, SaveAs as) {
        Notebook nb = new Notebook(null);
        String word = as.word, bare = Notebook.bareNoun(as.lang, word);
        SaveAs page = own(as.lang, word, "first, second", "یکم، دوم");
        Notebook.Card c;
        switch (kind) {
            case NONE: return nb;
            case PAGE: c = nb.savePage(page, "", NOW - 9); break;
            case OLD: c = nb.save(as.lang, word, "first, second\nیکم، دوم", "Reise", NOW - 9); break;
            case OWN_TEXT: c = nb.save(as.lang, word, "یکم (یادداشت من)\nmy note", "Reise", NOW - 9); break;
            case NO_PERSIAN: c = nb.save(as.lang, word, "my dream house", "", NOW - 9); break;
            case ODD_LINES: c = nb.save(as.lang, word, as.back.split("\n")[0] + "x\n\nیکم\n", "", NOW - 9); break;
            case SPACES: c = nb.save(as.lang, word, "  ", "", NOW - 9); break;
            case BLANK: c = nb.save(as.lang, word, "", "Lektion 1", NOW - 9); break;
            case PERSIAN_FIRST: c = nb.savePage(own(as.lang, word, "", "یکم"), "", NOW - 9); c.back = "یکم\netwas"; break;
            case JOINED: c = nb.savePage(star2(as, "یکم", "first"), "", NOW - 9); nb.addMeaning(star2(as, "دوم", "second")); break;
            case EDITED: c = nb.savePage(star2(as, "یکم", "first"), "", NOW - 9); nb.addMeaning(star2(as, "دوم", "second"));
                nb.editBack(c.lang, c.word, "mine\n" + c.back + "\nمال من"); break;
            case LEARN: c = nb.save(as.lang, bare, "first\nیکم", "", NOW - 9); break;
            case CLASS: c = nb.save(as.lang, word, "یکم؛ دوم", "Lektion 3", NOW - 9); break;
            case IMPORT: c = nb.save(as.lang, word, "first = یکم", "List", NOW - 9); c.example = "x"; break;
            case REVIEWED: c = nb.save(as.lang, word, "first\nیکم", "", NOW - 9); c.reps = 3; nb.remove(c.lang, c.word, NOW - 8); break;
            default:
                SaveAs fa = SaveAs.own(l, res::germanCase);
                c = nb.save(fa.lang, fa.word, fa.back, "", NOW - 9);
        }
        if (kind != Kind.LEARN) c.reps = Math.max(c.reps, kind.ordinal() % 3);
        return nb;
    }

    /** The star of another Persian word for the same word. */
    private static SaveAs star2(SaveAs as, String fa, String other) {
        Lookup l = new Lookup(fa, Lang.FA, Arrays.asList(new Lookup.Result(as.lang == Lang.DE ? Lang.EN : Lang.DE, other, new ArrayList<>()),
                new Lookup.Result(as.lang, as.word, new ArrayList<>())), "t", 1);
        return SaveAs.of(l, as.lang, w -> w, null, w -> null, w -> null);
    }

    static void everyStar() {
        Map<String, Integer> did = new TreeMap<>();
        int cards = 0;
        Map<Lookup, SaveAs> empty = new java.util.IdentityHashMap<>();
        for (Lang learning : new Lang[]{Lang.DE, Lang.EN}) for (Lookup l : lookups) for (Kind kind : Kind.values()) {
            if (kind == Kind.NONE) empty.put(l, star(new Notebook(null), l, learning));
            SaveAs as = empty.get(l);
            if (as.lang == Lang.FA && kind != Kind.NONE && kind != Kind.PERSIAN_CARD) continue;
            Notebook nb = with(kind, l, as);
            if (kind == Kind.PERSIAN_CARD) as = star(nb, l, learning);
            String before = nb.toJson();
            Object what = new Object[]{kind, l.query, as.word};
            if (nb.has(as)) {
                // its meaning is there already, or it is the Persian word's own card
                did.merge(kind + " on: " + nb.off(as), 1, Integer::sum);
                offAndBack(nb, as, what);
                continue;
            }
            Notebook.Card had = nb.get(as.lang, as.word);
            String text = had == null ? "" : had.back;
            boolean saved = had != null && had.saved;
            on(nb, as);
            eq(true, nb.has(as), what, "the star is on");
            Notebook.Card c = nb.get(as.lang, as.word);
            eq(true, c != null && c.back.startsWith(text), what, "the text of before stands as it was");
            eq(true, had == null || c == had, what, "on the same card");
            String after = nb.toJson();
            // for some of them also after the app was closed
            for (Notebook n : ++cards % 9 == 0 ? new Notebook[]{nb, read(after)} : new Notebook[]{nb}) {
                Notebook.Off off = n.off(as);
                if (n == nb) did.merge(kind + " added: " + off, 1, Integer::sum);
                if (had == null) {
                    eq(Notebook.Off.WORD, off, what, "a new card goes at once");
                } else {
                    eq(true, saved && text.trim().isEmpty() ? off == Notebook.Off.MEANING : off == Notebook.Off.ASK, what, "not the whole word without a question: " + off);
                }
                String full = n.toJson();
                if (had != null) {
                    Notebook.Meaning m = n.takeMeaning(as);
                    eq(text, n.get(as.lang, as.word).back, what, "added and taken off");
                    if (n == nb && saved) eq(before, n.toJson(), what, "the whole notebook as before");
                    eq(true, m != null && n.giveBack(m), what, "Undo");
                    eq(full, n.toJson(), what, "Undo brings all back");
                }
                offAndBack(n, as, what);
                n.remove(as, NOW);
                if (n == nb && !saved) eq(before, n.toJson(), what, "the whole word taken off again");
            }
        }
        for (Map.Entry<String, Integer> e : did.entrySet()) System.out.println("  " + e.getKey() + " " + e.getValue());
    }

    /** A star that is on: what goes without a question is only this meaning; the word removed comes back as it was. */
    private static void offAndBack(Notebook nb, SaveAs as, Object what) {
        Notebook.Off off = nb.off(as);
        Notebook.Card c = nb.get(as.lang, as.word);
        if (c == null) for (Notebook.Card x : nb.saved(null)) c = x;             // (a noun's card without its article)
        String full = nb.toJson();
        if (off == Notebook.Off.WORD && !as.persian.isEmpty() && !c.paged) {
            Set<String> more = terms(c.back);
            more.removeAll(terms(as.back));
            eq(new HashSet<>(), more, what, "taken off without a question");
        }
        Notebook.Removed r = nb.remove(as, NOW);
        eq(true, r != null && r.card == c && !c.saved, what, "the whole word is taken off");
        nb.undoRemove(r);
        eq(full, nb.toJson(), what, "and comes back as it was");
    }

    private static Set<String> terms(String back) {
        Set<String> out = new HashSet<>();
        for (String line : back.split("\n")) for (String t : line.split("[,;/،؛]")) if (!t.trim().isEmpty()) out.add(Notebook.plain(t));
        return out;
    }

    // ------------------------------------------------------------------ two words are two cards

    static void twoWords() throws Exception {
        // each small word of the dictionary that is another word than the noun with the same letters, and the pairs of the line
        // under a word ("Also a noun: das Leben") that have no small entry
        Set<String> pairs = new LinkedHashSet<>(Arrays.asList(("lernen fragen haben sein sagen sehen wollen reden bleiben sprechen denken vergessen stehen warten "
                + "arbeiten laufen reisen regeln zahlen lügen wünsche spiele aus nichts selbst unter würden ei mensch not medium husten wagen klasse laden").split(" ")));
        for (String line : Files.readAllLines(Paths.get(A + "dict_de.txt"), StandardCharsets.UTF_8)) {
            String w = line.split("\t")[0].trim();
            if (w.length() > 1 && w.indexOf(' ') < 0 && Character.isLowerCase(w.charAt(0)) && de.exact(w) != null && de.exact(cap(w)) != null) pairs.add(w);
        }
        eq(true, pairs.size() > 200, "pairs: " + pairs.size());
        for (String small : pairs) {
            String big = cap(small);
            for (String[] two : new String[][]{{small, big}, {big, small}}) {
                Notebook nb = new Notebook(null);
                SaveAs a = own(Lang.DE, two[0], "one", "یکم"), b = own(Lang.DE, two[1], "other", "دوم");
                nb.savePage(a, "", NOW);
                String before = nb.toJson();
                eq("true false false", nb.has(a) + " " + nb.has(b) + " " + nb.lacks(star2(b, "دوم", "other")), two[1] + " is not saved by " + two[0]);
                on(nb, b);
                eq("one\nیکم|other\nدوم", nb.get(Lang.DE, two[0]).back + "|" + nb.get(Lang.DE, two[1]).back, two[0] + " and " + two[1] + ": two cards");
                Notebook read = new Notebook(null), again = new Notebook(null);
                read.merge(nb.toJson());
                again.savePage(b, "", NOW);
                again.merge(before);
                eq("2 2", read.saved(null).size() + " " + again.saved(null).size(), two[0] + " and " + two[1] + ": both in the file, and in a backup merged");
                nb.remove(b, NOW);
                eq(before, nb.toJson(), two[1] + " taken off, " + two[0] + " stays");
            }
        }
    }

    private static String cap(String w) {
        return w.substring(0, 1).toUpperCase(Locale.GERMAN) + w.substring(1);
    }

    static void twoArticles() {
        SaveAs lake = star(new Notebook(null), res.offline(res.prepare("دریاچه", Lang.FA, null), false, 0), Lang.DE);
        for (String[] x : new String[][]{{"der See", "die See"}, {"der Leiter", "die Leiter"}, {"der Dicke", "die Dicke"}, {"das Tor", "der Tor"}, {"der Band", "das Band"},
                {"die Tragen", "das Tragen"}, {"der Kiefer", "die Kiefer"}, {"der Angestellte", "die Angestellte"}, {"die Steuer", "das Steuer"}, {"die Alte", "der Alte"}, {"die Deutsche", "der Deutsche"}}) {
            String bare = x[0].substring(4);
            for (String[] two : new String[][]{x, {x[1], x[0]}, {bare, x[0]}, {bare, x[1]}}) {
                if (bare.equals("Alte") && two[0].equals(bare) && two[1].startsWith("die")) continue;     // (the list's Alte is die Alte)
                SaveAs named = named(two[1], "other", "دوم");
                Notebook nb = new Notebook(null), other = new Notebook(null);
                nb.save(Lang.DE, two[0], "one\nیکم", "", NOW);
                String before = nb.toJson();
                eq("false false", nb.has(named) + " " + nb.lacks(named), two[1] + " is not the card " + two[0]);
                on(nb, named);
                eq(2, nb.saved(null).size(), two[0] + " and " + two[1] + ": two cards");
                eq("one\nیکم", nb.get(Lang.DE, two[0]).back, two[0] + " as it was");
                other.savePage(named, "", NOW);
                other.merge(before);
                Notebook back = new Notebook(null);
                back.merge(before);
                back.merge(other.toJson());
                eq("2 2", other.saved(null).size() + " " + back.saved(null).size(), two[0] + " and " + two[1] + ": both, merged either way");
                if (two[0] != bare) eq(true, nb.has(named(two[0], "one", "یکم")), two[0] + " is on");
            }
        }
        // a card without the article that has the meaning is the word's card
        Notebook nb = new Notebook(null);
        nb.save(Lang.DE, "See", "lake\nدریاچه", "", NOW);
        eq("der See true 1", lake.word + " " + nb.has(lake) + " " + nb.saved(null).size(), "See (دریاچه) stands for der See");
        // for Learn too: der See is its See, die See is not
        eq("See die See Tisch", courseWord("der See", "lake\nدریاچه") + " " + courseWord("die See", "sea\nدریا") + " " + courseWord("der Tisch", "x"), "the course's word");
    }

    private static String courseWord(String word, String back) {
        return Course.courseWord(new Notebook(null).save(Lang.DE, word, back, "", NOW), nouns, de);
    }

    /** The star of a Persian text whose page names the German word so. */
    private static SaveAs named(String word, String other, String persian) {
        Lookup l = new Lookup(persian, Lang.FA, Arrays.asList(new Lookup.Result(Lang.EN, other, new ArrayList<>()),
                new Lookup.Result(Lang.DE, word, new ArrayList<>())), "t", 1);
        SaveAs as = SaveAs.of(l, Lang.DE, w -> w, null, w -> null, w -> null);
        eq(word, as.word, "the word of the page");
        return as;
    }

    // ------------------------------------------------------------------ cards of older versions

    static void oldCards() {
        for (String[] x : new String[][]{{"haus", "Haus", "das Haus"}, {"Haus", "haus", "das Haus"}, {"das Haus", "Haus", "das Haus"}, {"tisch", "Tisch", "der Tisch"},
                {"Beginnen", "beginnen", "beginnen"}, {"leute", "Leute", "die Leute"}, {"Schön", "schön", "schön"}, {"der Tisch", "Tisch", "der Tisch"}}) {
            Notebook nb = new Notebook(null);
            nb.merge("{\"cards\":[{\"l\":\"de\",\"w\":\"" + x[0] + "\",\"b\":\"mine\",\"s\":1,\"r\":4}]}");
            if (nb.saved(null).isEmpty()) nb.save(Lang.DE, x[0], "mine", "", NOW);
            for (String w : x) eq("mine", nb.get(Lang.DE, w) == null ? null : nb.get(Lang.DE, w).back, "the card " + x[0] + " is found for " + w);
            nb.save(Lang.DE, x[1], "", "", NOW);
            eq("1 mine", nb.saved(null).size() + " " + nb.saved(null).get(0).back, x[0] + " saved again as " + x[1] + ": one card, its text stays");
        }
        eq("true true", (new Notebook(null).get(Lang.DE, "Haus") == null) + " " + Notebook.oneWord("haus"), "haus is Haus");
    }

    // ------------------------------------------------------------------ findings, one by one

    static void smallThings() throws Exception {
        Lookup plane = res.offline(res.prepare("هواپیما", Lang.FA, null), false, 0);
        SaveAs as = star(new Notebook(null), plane, Lang.DE);
        eq("Flugzeug", as.word, "هواپیما");
        // typed with a space for the half-space, without tanwin, ا for آ: the same meaning
        for (String[] x : new String[][]{{"این‌طور", "این طور"}, {"قبلاً", "قبلا"}, {"آخر", "اخر"}, {"بچه‌ها (دوستان)", "بچه ها (دوستان)"}, {"خودش (زن)", "خودش (زن)"}}) {
            Notebook nb = new Notebook(null);
            SaveAs a = star2(as, x[0], "one"), b = star2(as, x[1], "one");
            nb.savePage(a, "", NOW);
            eq("true WORD", nb.has(b) + " " + nb.off(b), x[1] + " is " + x[0]);
            nb.get(as.lang, as.word).back = "a, b\nx، " + x[0];
            nb.get(as.lang, as.word).star = new ArrayList<>();
            eq(true, nb.has(b), x[1] + " in a list");
        }
        // Review asks by the card's own text, not by what the star added
        Notebook nb = new Notebook(null);
        nb.save(as.lang, as.word, "house", "", NOW);
        nb.addMeaning(as);
        eq("house", WordQuiz.shown(Notebook.asked(nb.get(as.lang, as.word))), "asked by its own text");
        // two recent lookups of one word are one card to review, fragen and Fragen two
        List<Lookup> recent = new ArrayList<>();
        for (String w : new String[]{"haus", "Haus", "fragen", "Fragen"})
            recent.add(new Lookup(w, Lang.DE, Arrays.asList(new Lookup.Result(Lang.EN, "x", new ArrayList<>())), "t", 1));
        eq(3, new Notebook(null).due(null, recent, NOW, 99).size(), "recent words to review");
    }

    /** My class beside the learner's cards: der Single is not saved by die Single, and saving it writes on no other word's card. */
    static void classWords() throws Exception {
        int nouns = 0, apart = 0;
        for (ClassBook.Lektion k : ClassBook.read(new FileInputStream(A + ClassBook.FILE)).lektionen) for (ClassBook.Word w : k.words) {
            if (w.article().isEmpty() || w.article().contains("/")) continue;
            nouns++;
            for (String article : new String[]{"der ", "die ", "das "}) {
                Notebook nb = new Notebook(null);
                nb.save(Lang.DE, article + w.bare(), "mine", "", NOW);
                Notebook.Card c = ClassPlan.card(w, f -> nb.get(Lang.DE, f));
                if (article.trim().equals(w.article())) eq(true, c != null, w.de + " is saved as " + article + w.bare());
                if (c != null) continue;
                apart++;
                ClassPlan.Save sv = ClassPlan.saveAs(w, null, "");
                nb.save(Lang.DE, sv.word, sv.back, "", NOW);
                eq("mine 2", nb.get(Lang.DE, article + w.bare()).back + " " + nb.saved(null).size(), w.de + " beside " + article + w.bare());
                eq(sv.word, ClassPlan.card(w, f -> nb.get(Lang.DE, f)).word, w.de + " is found");
            }
        }
        eq(true, nouns > 300 && apart > 0, "nouns of the class: " + nouns + ", with a card of another word: " + apart);
        System.out.println("  class nouns " + nouns + ", cards of another word beside them " + apart);
    }

    /** A list imported and taken back, and a list exported and read again: the cards of before. */
    static void lists() {
        Notebook nb = new Notebook(null);
        SaveAs lake = named("der See", "lake", "دریاچه");
        Notebook.Card c = nb.savePage(lake, "", NOW);
        c.reps = 3;
        nb.save(Lang.DE, "Fragen", "questions\nسؤال‌ها", "", NOW);
        nb.remove(lake, NOW);
        String before = nb.toJson();
        List<WordImport.Row> rows = WordImport.parse("der See\tThe lake.\nfragen\tto ask\nHaus\thouse\nhaus\thome\nder Leiter\tboss\ndie Leiter\tladder").rows;
        eq("5 0", rows.size() + " " + WordImport.alreadySaved(rows, nb, Lang.DE), "haus is there twice: read once; none is saved");
        WordImport.Done d = WordImport.importAll(nb, rows, Lang.DE, "", NOW);
        eq("questions|to ask|boss|ladder|6", nb.get(Lang.DE, "Fragen").back.split("\n")[0] + "|" + nb.get(Lang.DE, "fragen").back + "|" + nb.get(Lang.DE, "der Leiter").back
                + "|" + nb.get(Lang.DE, "die Leiter").back + "|" + nb.saved(null).size(), "each word its own card");
        Notebook again = new Notebook(null);
        WordImport.importAll(again, WordImport.parse(nb.ankiExport(null, w -> null)).rows, Lang.DE, "", NOW);
        eq(6, again.saved(null).size(), "exported and imported");
        for (Notebook.Card x : nb.saved(null)) eq(x.back, again.get(Lang.DE, x.word).back, "exported and imported: " + x.word);
        WordImport.undo(nb, d, NOW);
        eq(before, nb.toJson(), "taken back: the notebook of before");
    }

    // ------------------------------------------------------------------ backups

    static void backups() {
        // two cards of one word, on the phone and in the backup, either way
        List<Kind> kinds = new ArrayList<>(Arrays.asList(Kind.values()));
        for (int i = 0; i < lookups.size(); i += 40) {
            Lookup l = lookups.get(i);
            SaveAs as = star(new Notebook(null), l, i % 80 == 0 ? Lang.DE : Lang.EN);
            if (as.lang == Lang.FA) continue;
            for (Kind a : kinds) for (Kind b : kinds) {
                Notebook here = with(a, l, as), there = with(b, l, as);
                if (i % 3 == 0) {
                    SaveAs s = star(there, l, as.lang);
                    if (!there.has(s)) on(there, s);
                }
                Object what = new Object[]{a, b, as.word};
                String file = there.toJson(), mine = here.toJson();
                here.merge(file);
                holds(here, new Notebook[]{with(a, l, as), read(file)}, what);
                String once = here.toJson();
                here.merge(file);
                eq(once, here.toJson(), what, "merged twice is merged once");
                Notebook back = read(file);
                back.merge(mine);
                holds(back, new Notebook[]{with(a, l, as), read(file)}, what);
            }
        }
        // all words of the dictionary at once: file, backup, and the same backup again
        Notebook all = new Notebook(null);
        int n = 0;
        Set<String> words = new LinkedHashSet<>();
        for (Lookup l : lookups) {
            SaveAs as = star(all, l, Lang.DE);
            if (!all.has(as)) on(all, as);
            Lookup.Result r = l.result(Lang.DE);
            if (r != null && de.lookup(r.text, 0) != null) words.add(r.text);
        }
        for (String w : words) {
            SaveAs as = SaveAs.own(de.lookup(w, 0), res::germanCase);
            if (!all.has(as)) all.savePage(as, "", NOW);
        }
        for (Lookup l : lookups) if (all.has(star(all, l, Lang.DE))) n++;
        eq(lookups.size(), n, "all stars are on");
        String json = all.toJson();
        Notebook read = read(json);
        eq(json.length(), read.toJson().length(), "read as it was written");
        holds(read, new Notebook[]{all}, "the file read");
        eq(0, read.merge(json), "the same backup adds nothing");
        eq(json.length(), read.toJson().length(), "and changes nothing");
        System.out.println("  one notebook with " + all.saved(null).size() + " cards for " + lookups.size() + " words");
    }

    private static Notebook read(String json) {
        Notebook nb = new Notebook(null);
        nb.merge(json);
        return nb;
    }

    /** Every card of these notebooks is there, saved if it was, with every term on it. */
    private static void holds(Notebook nb, Notebook[] had, Object what) {
        for (Notebook h : had) for (Notebook.Card c : h.saved(null)) {
            Notebook.Card now = nb.get(c.lang, c.word);
            eq(true, now != null && (now.saved || !c.saved) && now.reps >= c.reps, what, "the card is there");
            if (now != null) {
                Set<String> lost = terms(c.back);
                lost.removeAll(terms(now.back));
                eq(new HashSet<>(), lost, what, "meanings lost");
            }
        }
    }
}
