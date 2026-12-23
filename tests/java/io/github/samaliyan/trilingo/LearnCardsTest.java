package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Learn and the saved words of a phone that had an older version: whatever a card is called there (Bitte, haus, der Tisch),
 * Learn grades the card its question came from, so none comes back every day; a noun saved in small letters is the noun's
 * card; and no star writes over a card's own text or empties its folder.
 */
public final class LearnCardsTest {
    private static int checks, failures;

    private static void eq(Object want, Object got, String what) {
        checks++;
        if (!String.valueOf(want).equals(String.valueOf(got)) && ++failures <= 40)
            System.out.println("FAIL " + what + ": expected <" + want + "> but got <" + got + ">");
    }

    private static final String A = "app/src/main/assets/";
    private static final long NOW = 1_785_000_000_000L;
    private static final String[] LEVELS = {"A1", "A2", "B1", "B2"};
    private static final Lang L = Lang.DE;
    private static Dict de;
    private static Nouns nouns;
    private static Resolver res;
    /** The course's words, each once. */
    private static final Map<String, Course.Entry> entries = new LinkedHashMap<>();

    public static void main(String[] args) throws Exception {
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        de = Dict.read(L, new FileInputStream(A + "dict_de.txt"));
        Dict en = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Words words = Words.read(L, new FileInputStream(A + "words_de.txt"));
        res = new Resolver(Words.read(Lang.EN, new FileInputStream(A + "words_en.txt")), words, nouns, en, de);
        res.learning = L;
        Notebook.shown = (l, w) -> res.bare(w, l);
        Notebook.lists = res;
        CourseThemes themes = CourseThemes.read(new FileInputStream(A + "course_themes.txt"));
        Levels levels = Levels.read(new FileInputStream(A + "levels_de.txt"));
        for (String level : LEVELS)
            for (Course.Entry e : Course.entries(L, level, levels, words, de, nouns, (l, w) -> verb(w), themes)) entries.putIfAbsent(e.word, e);
        eq(true, entries.size() > 5000, "words of the course: " + entries.size());
        anyCard();
        twoCards();
        everyDay();
        smallNouns();
        ownText();
        classWords();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    private static boolean verb(String word) {
        return "verb".equals(Course.firstPos(de.find(word)));
    }

    /** The notebook as a file of an older version: each word with its text, reviewed four times and due since yesterday. */
    private static Notebook notebook(Collection<String[]> cards) {
        StringBuilder b = new StringBuilder();
        for (String[] c : cards) b.append(b.length() > 0 ? "," : "").append("{\"l\":\"de\",\"w\":\"").append(c[0]).append("\",\"b\":\"").append(c[1].replace("\"", "\\\"").replace("\n", "\\n"))
                .append("\",\"f\":\"").append(c.length > 2 ? c[2] : "").append("\",\"s\":1,\"a\":5,\"d\":").append(NOW - Notebook.DAY).append(",\"i\":30,\"r\":4,\"x\":0,\"st\":30,\"df\":5,\"lr\":")
                .append(NOW - 31 * Notebook.DAY).append("}");
        Notebook nb = new Notebook(null);
        nb.merge("{\"folders\":[\"A\"],\"cards\":[" + b + "]}");
        return nb;
    }

    private static Course course(Course.Entry... met) {
        Course c = new Course(null);
        c.learning = L;
        for (Course.Entry e : met) c.met(c.candidate(L, e.word, e.display, e.back, e.noun, e.verb), NOW - 30 * Notebook.DAY);
        return c;
    }

    private static Course.WordState own(Notebook nb, Course c, Notebook.Card card) {
        return LearnDay.own(nb, c, card, nouns, de, LearnCardsTest::verb);
    }

    /** One question answered right, as Learn does it; the card it was the review of. */
    private static Notebook.Card answer(Notebook nb, Course c, Notebook.Card due, long now) {
        Course.WordState w = own(nb, c, due);
        if (w.introduced == 0 && !w.visitor && c.state(L, w.word) == null) w = c.adopt(w);
        c.answer(new Course.Exercise(Course.CHOOSE_MEANING, w, null, "", "", "", false, null), WordQuiz.RIGHT, true, now);
        Notebook.Card card = nb.taught(L, w.word, w.back);
        if (card != null && card.due <= now) nb.answer(card, Notebook.GOOD, now);
        return card;
    }

    /** Every word of the course, saved in each way a phone may have it, met in Learn or not: the card asked is the card graded. */
    private static void anyCard() {
        for (Course.Entry e : entries.values()) {
            Set<String> ways = new LinkedHashSet<>(Arrays.asList(e.word, Notebook.otherCase(e.word)));
            if (e.noun) ways.addAll(Arrays.asList(e.display, "der " + e.word, "die " + e.word, "das " + e.word));
            for (String way : ways) for (String back : new String[]{e.back, "my own text"}) for (boolean met : new boolean[]{true, false}) {
                Notebook nb = notebook(java.util.Collections.singletonList(new String[]{way, back}));
                Notebook.Card card = nb.saved(null).get(0);
                Notebook.Card graded = answer(nb, met ? course(e) : course(), card, NOW);
                eq(true, graded == card && card.reps == 5 && card.due > NOW, "card " + way + " (" + back + "), " + (met ? "met " : "not met ") + e.word);
                eq(1, nb.size(), "cards after " + way);
            }
        }
    }

    /** Two cards that the course has as one word: each is asked and graded for itself. */
    private static void twoCards() {
        int pairs = 0;
        for (Course.Entry e : entries.values()) {
            for (String other : new String[]{Notebook.otherCase(e.word), e.noun ? e.display : e.word}) {
                if (other.equals(e.word)) continue;
                pairs++;
                for (boolean met : new boolean[]{true, false}) {
                    Notebook nb = notebook(Arrays.asList(new String[]{e.word, e.back}, new String[]{other, "another text"}));
                    Course c = met ? course(e) : course();
                    for (Notebook.Card card : nb.saved(null)) {
                        eq(true, answer(nb, c, card, NOW) == card, "of two cards " + e.word + ", " + other + ": " + card.word);
                        eq(5, card.reps, "reviews of " + card.word + " beside " + e.word + ", " + other);
                    }
                }
            }
        }
        eq(true, pairs > 6000, "pairs " + pairs);
        // the question is about the word of the card
        Notebook nb = notebook(Arrays.asList(new String[]{"fragen", "ask\nپرسیدن"}, new String[]{"Fragen", "questions\nسؤالات"}));
        Course c = course(entries.get("fragen"));
        for (Notebook.Card card : nb.saved(null)) {
            Course.WordState w = own(nb, c, card);
            eq(card.word, w.word, "asked for " + card.word);
            eq(card.word.equals("fragen"), w == c.state(L, "fragen"), "the course's own state for " + card.word);
        }
        // one card with the course's meaning is the course's word, however it is spelled; with another meaning it is not
        nb = notebook(java.util.Collections.singletonList(new String[]{"Bitte", entries.get("bitte").back}));
        c = course(entries.get("bitte"));
        eq(true, own(nb, c, nb.saved(null).get(0)) == c.state(L, "bitte"), "Bitte saved for bitte");
        nb = notebook(java.util.Collections.singletonList(new String[]{"Fragen", "questions\nسؤالات"}));
        eq(null, nb.taught(L, "fragen", entries.get("fragen").back), "fragen is not learned because Fragen is saved");
        eq(null, notebook(java.util.Collections.singletonList(new String[]{"Essen", "eat\nخوردن"})).taught(L, "essen", "eat\nخوردن"), "essen, Essen are two words of the course too");
    }

    /** The reviews of each day: with everything answered right no card is asked every day, and the others get their turn. */
    private static void everyDay() {
        String[] big = "Bitte Hallo Heute Gut Ja Nein Jetzt Gehen Lernen Gestern Super Leider Klein Eins Zwei Drei Fragen Danke".split(" ");
        List<String[]> cards = new ArrayList<>();
        List<Course.Entry> met = new ArrayList<>();
        for (String w : big) {
            Course.Entry e = entries.get(w.toLowerCase(Locale.ROOT));
            if (e != null) met.add(e);
            cards.add(new String[]{w, "my own text"});
        }
        cards.add(new String[]{"fragen", "ask\nپرسیدن"});
        for (String w : new String[]{"Tisch", "haus", "schule", "der Stuhl", "freund", "Die Lampe"}) cards.add(new String[]{w, "my own text"});
        Notebook nb = notebook(cards);
        Course c = course(met.toArray(new Course.Entry[0]));
        eq(25, nb.size(), "cards");
        for (int day = 0; day < 3; day++) {
            long now = NOW + day * Notebook.DAY;
            c.newDay(L, now);
            LearnDay.Due due = new LearnDay.Due(nb, L, now, 0, c, nouns);
            eq(day == 0 ? 25 : day == 1 ? 10 : 0, due.all, "due on day " + day);
            List<Notebook.Card> today = due.cards();
            for (Notebook.Card card : today.subList(0, Math.min(LearnDay.REVIEW, today.size()))) answer(nb, c, card, now);
        }
        for (Notebook.Card card : nb.saved(null)) eq(5, card.reps, "reviews of " + card.word);
    }

    /** Nouns saved in small letters (a list, an older version): the noun's page and Learn find them; no second card. */
    private static void smallNouns() {
        int n = 0;
        Set<String> not = new LinkedHashSet<>();
        for (Course.Entry e : entries.values()) {
            String small = e.word.toLowerCase(Locale.GERMAN);
            if (e.word.indexOf(' ') >= 0 || !Character.isUpperCase(e.word.charAt(0)) || SameLetters.two(small)) continue;
            n++;
            Notebook nb = notebook(java.util.Collections.singletonList(new String[]{small, "my own text"}));
            if (nb.get(L, e.word) == null) not.add(small);
        }
        for (String w : "schule freund zimmer zeit frage sonne wetter tisch haus wand reise stunde".split(" ")) eq(false, not.contains(w), w + " is the card of the noun");
        // those that are left are words of their own in small letters, or forms that everybody says (ich glaube, spiele)
        eq(true, not.size() < 60, "of " + n + " nouns not found by their small card: " + not);
        // and the small word that is meant does not become the noun's
        for (String w : "habe stand spiele glaube".split(" "))
            eq(null, notebook(java.util.Collections.singletonList(new String[]{Compounds.capital(w), "noun"})).get(L, w), w + " is not the noun");
    }

    private static SaveAs star(String typed, Lang from) {
        Lookup l = res.offline(res.prepare(typed, from, null), false, 0);
        return from == Lang.FA ? SaveAs.of(l, L, res::germanCase, nouns, w -> de.lookup(w, 0), w -> null) : SaveAs.own(l, res::germanCase);
    }

    /** The star of a page beside a card of the learner's: its text, its folder and its reviews stay. */
    private static void ownText() {
        for (String[] t : new String[][]{{"لهستان", "polen"}, {"لهستان", "Polen"}, {"مجارستان", "ungarn"}, {"سوئد", "schweden"}}) {
            Notebook nb = notebook(java.util.Collections.singletonList(new String[]{t[1], "my own text", "A"}));
            Notebook.Card c = nb.saved(null).get(0);
            SaveAs as = star(t[0], Lang.FA);
            eq(false, nb.has(as), t[0] + " beside " + t[1] + ": not saved yet");
            if (nb.lacks(as)) nb.addMeaning(as);
            else nb.savePage(as, "", NOW);
            eq(1, nb.size(), "cards for " + t[1]);
            eq(true, c.back.startsWith("my own text\n") && c.back.contains(t[0]), "text of " + t[1] + " after the star of " + t[0] + ": " + c.back);
            eq("A 4 true", c.folder + " " + c.reps + " " + nb.has(as), "folder, reviews, star of " + t[1]);
            nb.takeMeaning(as);
            eq("my own text", c.back, "the star taken off again");
        }
        Notebook nb = notebook(Arrays.asList(new String[]{"der Alte", "old man"}, new String[]{"die Alte", "my own text", "A"}));
        nb.unsave(L, "der Alte");
        SaveAs as = star("Alte", L);
        if (!nb.has(as)) nb.savePage(as, "", NOW);
        Notebook.Card c = nb.strict(L, "die Alte");
        eq("A true true", c.folder + " " + c.back.startsWith("my own text") + " " + nb.has(as), "die Alte after the star of the page Alte");
        eq("old man", nb.strict(L, "der Alte").back, "der Alte");
    }

    /** My class: a word saved in small letters, or with a capital, is known there. */
    private static void classWords() throws Exception {
        Set<String> seen = new HashSet<>();
        int n = 0;
        for (ClassBook.Lektion k : ClassBook.parse(java.nio.file.Files.readAllLines(java.nio.file.Paths.get(A + "class_starten_a1.txt"), java.nio.charset.StandardCharsets.UTF_8)).lektionen)
            for (ClassBook.Word w : k.words) {
                String key = ClassPlan.key(w);
                if (key.indexOf(' ') >= 0 || w.shared || SameLetters.two(key) || !seen.add(key)) continue;
                n++;
                Notebook nb = notebook(java.util.Collections.singletonList(new String[]{Notebook.otherCase(key), ClassPlan.back(w)}));
                Notebook.Card c = ClassPlan.card(w, f -> nb.taught(L, f, ClassPlan.back(w)));
                eq(true, c != null && c.saved, "class word " + key + " saved as " + Notebook.otherCase(key));
            }
        eq(true, n > 300, "class words " + n);
    }
}
