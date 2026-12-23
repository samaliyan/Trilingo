package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The word family of a word across word kinds (WordFamily), with the built-in dictionaries: real pairs of German
 * and English, no made-up words, nothing for small words. No network.
 */
public class WordFamilyTest {
    static int checks, failures;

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

    static final String A = "app/src/main/assets/";
    static WordFamily wf;
    static Words enWords, deWords;
    static Nouns nouns;
    static Dict enDict, deDict;

    public static void main(String[] args) throws IOException {
        enWords = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        deWords = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        enDict = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        wf = new WordFamily(enDict, deDict, nouns, enWords, deWords);
        german();
        english();
        none();
        real();
        merge();
        rules();
        adverbs();
        shownLanguages();
        common();
        data();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static WordFamily.Family de(String w) {
        return wf.of(Lang.DE, w);
    }

    static WordFamily.Family en(String w) {
        return wf.of(Lang.EN, w);
    }

    /** {@code word} is in the family as {@code kind}. */
    static void has(WordFamily.Family f, String kind, String word) {
        eq(kind, f.kindOf(word), f.word + " → " + word);
    }

    static WordFamily.Member member(WordFamily.Family f, String word) {
        for (WordFamily.Member m : f.members()) if (m.word.equals(word)) return m;
        return null;
    }

    static void german() {
        WordFamily.Family f = de("Freund");
        eq("Noun", f.kind, "Freund is a noun");
        has(f, "Noun", "Freundschaft");
        has(f, "Adjective", "freundlich");
        WordFamily.Member m = member(f, "freundlich");
        ok(m != null && m.fa.equals("مهربان") && m.en.equals("friendly"), "freundlich: Persian and English meaning");
        eq("die", member(f, "Freundschaft").article, "die Freundschaft");
        eq(false, f.adverbNote, "a noun has no adverb note");
        f = de("freundlich");
        has(f, "Noun", "Freund");
        has(f, "Noun", "Freundschaft");
        ok(f.adverbNote, "freundlich is also an adverb");
        has(de("Freundschaft"), "Noun", "Freund");
        has(de("Freundschaft"), "Adjective", "freundlich");

        has(de("schön"), "Noun", "Schönheit");
        has(de("Schönheit"), "Adjective", "schön");
        has(de("bedeuten"), "Noun", "Bedeutung");
        has(de("Bedeutung"), "Verb", "bedeuten");
        f = de("fahren");
        has(f, "Noun", "Fahrer");
        has(f, "Noun", "Fahrt");
        eq("راننده", member(f, "Fahrer").fa, "Fahrer: راننده");
        has(de("Fahrer"), "Verb", "fahren");
        has(de("Fahrer"), "Noun", "Fahrt");
        f = de("verstehen");
        has(f, "Noun", "Verständnis");
        has(f, "Adjective", "verständlich");
        has(de("Verständnis"), "Verb", "verstehen");
        has(de("verständlich"), "Verb", "verstehen");
        has(de("glücklich"), "Noun", "Glück");
        has(de("Glück"), "Adjective", "glücklich");
        has(de("möglich"), "Noun", "Möglichkeit");
        has(de("Möglichkeit"), "Adjective", "möglich");
        has(de("frei"), "Noun", "Freiheit");
        f = de("schnell");
        ok(f.adverbNote, "schnell: the adverb is the same word");
        eq("quickly", f.adverbEn, "schnell = quickly");
        has(f, "Noun", "Schnelligkeit");
        has(de("warm"), "Noun", "Wärme");
        has(de("warm"), "Verb", "wärmen");
        has(de("kurz"), "Verb", "kürzen");
        has(de("Sonne"), "Adjective", "sonnig");
        has(de("gehen"), "Noun", "Gang");
        has(de("sprechen"), "Noun", "Sprache");
        has(de("fliegen"), "Noun", "Flug");
        has(de("helfen"), "Noun", "Hilfe");
        has(de("sehen"), "Noun", "Sicht");
        has(de("interessieren"), "Adjective", "interessant");
        has(de("Interesse"), "Verb", "interessieren");
        has(de("informieren"), "Noun", "Information");
        has(de("arbeiten"), "Noun", "Arbeit");
        has(de("arbeiten"), "Noun", "Arbeiter");
        has(de("spielen"), "Noun", "Spiel");
        has(de("spielen"), "Noun", "Spieler");
        has(de("fragen"), "Noun", "Frage");
        has(de("reisen"), "Noun", "Reise");
        has(de("Gefahr"), "Adjective", "gefährlich");
        has(de("Natur"), "Adjective", "natürlich");
        has(de("entscheiden"), "Noun", "Entscheidung");
        has(de("lang"), "Noun", "Länge");
        // a form of the word: its dictionary form's family (the screen passes the base forms after the word)
        has(wf.of(Lang.DE, "freundliche", "freundlich"), "Noun", "Freund");
        // typed in small letters
        has(de("freund"), "Adjective", "freundlich");
        // das Fahren only when there is no other noun: weinen → das Weinen; fahren has Fahrer and Fahrt
        has(de("weinen"), "Noun", "Weinen");
        eq(null, de("fahren").kindOf("Fahren"), "fahren: not das Fahren besides Fahrer, Fahrt");
    }

    static void english() {
        WordFamily.Family f = en("quick");
        eq("Adjective", f.kind, "quick is an adjective");
        has(f, "Adverb", "quickly");
        eq("سریع", member(f, "quickly").fa, "quickly: سریع");
        eq("", member(f, "quickly").en, "no English meaning of an English word");
        has(en("quickly"), "Adjective", "quick");
        f = en("happy");
        has(f, "Noun", "happiness");
        has(f, "Adverb", "happily");
        eq("با خوشحالی", member(f, "happily").fa, "happily: its own meaning");
        has(en("happiness"), "Adjective", "happy");
        has(en("decide"), "Noun", "decision");
        has(en("decision"), "Verb", "decide");
        has(en("strong"), "Noun", "strength");
        has(en("strong"), "Verb", "strengthen");
        has(en("good"), "Adverb", "well");
        has(en("well"), "Adjective", "good");
        has(en("teach"), "Noun", "teacher");
        has(en("teacher"), "Verb", "teach");
        has(en("move"), "Noun", "movement");
        has(en("create"), "Noun", "creation");
        has(en("create"), "Adjective", "creative");
        has(en("explain"), "Noun", "explanation");
        has(en("simple"), "Adverb", "simply");
        has(en("basic"), "Adverb", "basically");
        has(en("important"), "Noun", "importance");
        has(en("different"), "Noun", "difference");
        has(en("dark"), "Noun", "darkness");
        has(en("danger"), "Adjective", "dangerous");
        has(en("beauty"), "Adjective", "beautiful");
        has(en("nation"), "Adjective", "national");
        has(en("care"), "Adjective", "careful");
        has(en("die"), "Noun", "death");
        has(en("die"), "Adjective", "dead");
        has(en("choose"), "Noun", "choice");
        has(en("deep"), "Noun", "depth");
        has(en("true"), "Noun", "truth");
        has(en("possible"), "Noun", "possibility");
        has(en("friend"), "Noun", "friendship");
        eq(false, en("quick").adverbNote, "no adverb note for English");
    }

    /** Small words and unknown words have no family. */
    static void none() {
        for (String w : new String[]{"und", "ich", "der", "mit", "sehr", "auch", "aber", "nicht", "xyzq"})
            ok(de(w).isEmpty(), "no family: " + w);
        for (String w : new String[]{"the", "and", "of", "with", "you", "very", "not", "xyzq"})
            ok(en(w).isEmpty(), "no family: " + w);
        ok(wf.of(Lang.FA, "دوست").isEmpty(), "no family for Persian");
        ok(wf.of(Lang.DE, "zum Beispiel").isEmpty(), "no family for a phrase");
    }

    /**
     * No made-up word: every member is a word of the dictionary, the word list or the noun list; never the word
     * itself; at most 4 per kind; wrong look-alikes are left out.
     */
    static void real() {
        String[] de = {"Freund", "freundlich", "schön", "fahren", "verstehen", "Glück", "möglich", "schnell", "warm",
                "kurz", "Haus", "Tisch", "lesen", "leben", "Reise", "malen", "krank", "groß", "Liebe", "Arbeit", "gut"};
        String[] en = {"quick", "happy", "decide", "strong", "good", "teach", "move", "care", "active", "fast", "die",
                "kind", "pay", "read", "write", "sad", "easy", "clear", "wide", "sell", "hope", "help", "luck"};
        for (String w : de) realOf(de(w), Lang.DE);
        for (String w : en) realOf(en(w), Lang.EN);
        eq(null, de("reisen").kindOf("Reis"), "Reis (rice) is no noun of reisen");
        eq(null, de("leben").kindOf("Leber"), "Leber (liver) is no noun of leben");
        eq(null, de("weinen").kindOf("Wein"), "Wein (wine) is no noun of weinen");
        eq(null, de("möglich").kindOf("mögen"), "mögen is no verb of möglich");
        eq(null, de("frei").kindOf("freien"), "freien (to court) is no verb of frei");
        eq(null, de("malen").kindOf("Mal"), "Mal is no noun of malen");
        eq(null, en("care").kindOf("career"), "career is no noun of care");
        eq(null, en("die").kindOf("dial"), "dial is no noun of die");
        eq(null, en("hard").kindOf("hardly"), "hardly is no adverb of hard");
        eq(null, en("hardly").kindOf("hard"), "hard is no adjective of hardly");
        eq(null, en("late").kindOf("lately"), "lately is no adverb of late");
        has(en("bad"), "Adverb", "badly");
        eq(null, en("good").kindOf("goodly"), "goodly is no adverb of good");
    }

    static void realOf(WordFamily.Family f, Lang lang) {
        Map<String, Integer> perKind = new HashMap<>();
        for (WordFamily.Member m : f.members()) {
            ok(!m.word.equals(f.word), f.word + ": not the word itself");
            boolean known = lang == Lang.DE
                    ? deDict.exact(m.word) != null || nouns.exact(m.word) != null || deWords.known(m.word)
                    : enDict.exact(m.word) != null || enWords.known(m.word);
            ok(known, f.word + " → " + m.word + " is a real word");
            if (lang == Lang.DE) eq(Character.isUpperCase(m.word.charAt(0)), m.kind.equals("Noun"), f.word + " → " + m.word + ": only nouns with a capital");
            perKind.merge(m.kind, 1, Integer::sum);
        }
        for (int n : perKind.values()) ok(n <= WordFamily.PER_KIND, f.word + ": at most " + WordFamily.PER_KIND + " per kind");
        List<String> order = new ArrayList<>(f.byKind.keySet());
        List<String> want = new ArrayList<>(Arrays.asList(WordFamily.KINDS));
        want.retainAll(order);
        eq(want, order, f.word + ": kinds in the order noun, verb, adjective, adverb");
    }

    /** Wiktionary's words join after the dictionary's: only words the dictionary translates, made from the word. */
    static void merge() {
        WordFamily.Family f = de("Freund");
        int before = f.members().size();
        Map<String, List<String>> related = new LinkedHashMap<>();
        related.put("Noun", Arrays.asList("Freundin", "Freundeskreis", "Brieffreund", "Freundschaft"));
        related.put("Adjective", Arrays.asList("freundlich", "unfreundlich", "freundschaftlich"));
        related.put("", Arrays.asList("befreunden"));
        wf.merge(f, related, null);
        has(f, "Noun", "Freundin");
        eq(null, f.kindOf("Freundeskreis"), "a long compound is left out");
        eq(null, f.kindOf("Brieffreund"), "a word not made from the word is left out");
        eq(null, f.kindOf("unfreundlich"), "a prefixed word is left out");
        eq("Freundschaft", f.byKind.get("Noun").get(0).word, "the dictionary's own members first");
        ok(f.members().size() >= before, "merging adds, never removes");
        for (WordFamily.Member m : f.members()) ok(m.hasMeaning() || deWords.known(m.word) || nouns.exact(m.word) != null, "merged: " + m.word);
        WordFamily.Family e = en("strong");
        wf.merge(e, null, Arrays.asList("strongly", "stronghold", "strongman", "headstrong"));
        eq(null, e.kindOf("headstrong"), "headstrong is not made from strong (does not start with it)");
        eq(null, e.kindOf("stronghold"), "stronghold is a compound, not strong with an ending");
        WordFamily.Family fahren = de("fahren");
        String was = fahren.words();
        Map<String, List<String>> comp = new LinkedHashMap<>();
        comp.put("Noun", Arrays.asList("Fahrrad", "Fahrzeug", "Fahrkarte"));
        wf.merge(fahren, comp, null);
        eq(was, fahren.words(), "fahren: the compounds Fahrrad, Fahrzeug, Fahrkarte are not its family");
        WordFamily.Family none = de("und");
        wf.merge(none, related, null);
        ok(none.isEmpty(), "no family for und, even with Wiktionary's words");
    }

    /** The adverb note's English: the -ly (or irregular) adverb of the adjective's own English adjective. */
    static void adverbs() {
        eq("happily", de("glücklich").adverbEn, "glücklich: happy → happily (its Persian is happy's, not lucky's)");
        eq("quickly", de("schnell").adverbEn, "schnell = quickly");
        eq("well", de("gut").adverbEn, "gut: good → well");
        eq("beautifully", de("schön").adverbEn, "schön: beautiful → beautifully");
        eq("slowly", de("langsam").adverbEn, "langsam = slowly");
        eq("", wf.englishAdverb("müde"), "müde: tired has no adverb here: the note without an example");
        ok(de("müde").adverbNote, "müde: the note is still shown");
        for (String a : new String[]{"glücklich", "schnell", "gut", "schön", "warm", "frei", "klar", "laut", "neu", "freundlich"}) {
            String adv = wf.englishAdverb(a);
            ok(adv.isEmpty() || enDict.exact(adv) != null || enWords.known(adv), a + ": " + adv + " is an English word");
            ok(!adv.equals("fortunately"), a + ": no arbitrary dictionary adverb");
        }
    }

    /** A member without a meaning is a common word, and the closed line starts with a member that has one. */
    static void common() {
        eq(null, de("glücklich").kindOf("Glücklichkeit"), "Glücklichkeit is too rare");
        eq(null, de("natürlich").kindOf("Natürlichkeit"), "Natürlichkeit is too rare");
        has(de("schnell"), "Noun", "Schnelligkeit");
        has(en("happy"), "Adverb", "happily");
        String[] words = {"Freund", "schön", "warm", "kurz", "schnell", "Sonne", "Haus", "Zeit", "lesen", "essen", "groß",
                "krank", "wichtig", "happy", "quick", "dark", "clear", "pay", "wide", "active"};
        for (String w : words) {
            WordFamily.Family f = Character.isUpperCase(w.charAt(0)) || deDict.exact(w) != null && enDict.exact(w) == null ? de(w) : en(w);
            boolean meaning = false;
            for (WordFamily.Member m : f.members()) {
                meaning |= m.hasMeaning();
                if (m.hasMeaning()) continue;
                Words list = f.lang == Lang.DE ? deWords : enWords;
                int r = list.rank(m.word);
                ok(r >= 0 && r < WordFamily.COMMON, w + " → " + m.word + ": a word without a meaning is common (rank " + r + ")");
            }
            if (meaning) ok(member(f, f.words().split(", ")[0]).hasMeaning(), w + ": the closed line starts with a word that has a meaning");
        }
        WordFamily.Family warm = de("warm");
        eq("Wärme", warm.words().split(", ")[0], "warm: Wärme (with a meaning) before wärmen");
    }

    /** Corrected meanings (tools/dict_fixes.tsv, applied to the dictionary). */
    static void data() throws IOException {
        eq("مهربانی", member(de("freundlich"), "Freundlichkeit").fa, "Freundlichkeit: مهربانی");
        eq("friendliness", member(de("freundlich"), "Freundlichkeit").en, "Freundlichkeit: friendliness");
        eq("درک", member(de("verstehen"), "Verständnis").fa, "Verständnis: درک");
        eq("احتمال", member(de("wahrscheinlich"), "Wahrscheinlichkeit").fa, "Wahrscheinlichkeit: احتمال");
        eq("غم", deDict.exact("Traurigkeit").targets.get(Lang.FA).get(0).terms.get(0), "Traurigkeit: غم");
        eq("دانش", deDict.exact("Kenntnis").targets.get(Lang.FA).get(0).terms.get(0), "Kenntnis: دانش");
        eq(null, de("fliegen").kindOf("Fliege"), "the fly (insect) is no noun of fliegen");
        eq(null, de("lachen").kindOf("Lache"), "a puddle is no noun of lachen");
        // every German fix of the table is in the dictionary as written
        for (String line : java.nio.file.Files.readAllLines(java.nio.file.Paths.get("tools/dict_fixes.tsv"), java.nio.charset.StandardCharsets.UTF_8)) {
            String[] c = line.split("\t");
            if (c.length < 5 || !c[0].equals("de") || !(c[2].equals("fa") || c[2].equals("en"))) continue;
            Dict.Entry e = deDict.exact(c[1]);
            if (e == null) continue;
            List<String> parts = new ArrayList<>();
            for (Lookup.Sense s : e.targets.get(Lang.of(c[2]))) parts.add(s.pos + ":" + String.join(",", s.terms));
            String got = String.join(";", parts);
            if (Arrays.asList("Freundlichkeit", "Verständnis", "Klarheit", "Haltung", "Kenntnis", "Weite", "Stellung", "Sitzung",
                    "Freude", "Wahrscheinlichkeit", "Traurigkeit", "Trauer").contains(c[1]))
                eq(c[4], got, "dict_fixes.tsv applied: " + c[1] + " " + c[2]);
        }
    }

    static void rules() {
        eq("kürz", WordFamily.umlaut("kurz"), "umlaut kurz");
        eq("Träum", WordFamily.umlaut("Traum"), "umlaut Traum");
        eq("größ", WordFamily.umlaut("groß"), "umlaut groß");
        eq("frei", WordFamily.umlaut("frei"), "no umlaut for frei");
        eq("warm", WordFamily.noUmlaut("wärm"), "no umlaut");
        eq("Noun", WordFamily.kind("noun"), "kind noun");
        eq(null, WordFamily.kind("proper noun"), "a name is no family kind");
        eq(null, WordFamily.kind("preposition"), "preposition");
        eq("Adverb", WordFamily.kind("adverb"), "adverb");
        WordFamily.Family f = de("Freund");
        eq("Freundschaft, freundlich", f.words(), "the closed card's words");
    }

    /** A row of the family keeps to the languages chosen in Settings (Translations shown): the words of the level lists. */
    static void shownLanguages() throws IOException {
        java.util.Set<Lang> all = java.util.EnumSet.allOf(Lang.class), noPersian = java.util.EnumSet.of(Lang.EN, Lang.DE),
                persian = java.util.EnumSet.of(Lang.FA);
        int rows = 0, left = 0, same = 0;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String line : java.nio.file.Files.readAllLines(new java.io.File(A + (l == Lang.DE ? "levels_de.txt" : "levels_en.txt")).toPath())) {
                String w = line.split("\t")[0].trim();
                if (w.isEmpty() || w.startsWith("#") || !seen.add(w)) continue;
                for (WordFamily.Member m : wf.of(l, w).members()) {
                    if (!m.hasMeaning()) continue;
                    rows++;
                    String[] full = m.said(Shown.of(l, all)), less = m.said(Shown.of(l, noPersian)), only = m.said(Shown.of(l, persian));
                    if (!m.fa.isEmpty() && full[0].equals(m.fa) && full[1].equals(m.en)) same++;
                    else if (m.fa.isEmpty() && full[0].equals(m.en) && full[1].isEmpty()) same++;
                    if (Text.hasPersian(less[0] + less[1])) left++;
                    if (less[0].isEmpty() || only[0].isEmpty()) eq("a meaning", "none", w + ": " + m.word);
                    if (!m.fa.isEmpty() && !only[1].isEmpty()) eq("", only[1], w + ": " + m.word + " with Persian only");
                }
            }
        }
        System.out.println("word family: " + rows + " rows, without Persian " + left + " still Persian");
        eq(rows, same, "with all languages as before: the Persian, a German word's English under it");
        ok(rows > 3000, "enough rows looked at: " + rows);
        eq(0, left, "without Persian none is left in the family");
        WordFamily.Family f = wf.of(Lang.DE, "arbeiten");
        for (WordFamily.Member m : f.members()) if (m.word.equals("Arbeit")) eq("work", m.said(Shown.of(Lang.DE, noPersian))[0], "Arbeit without Persian");
        eq("[" + Lang.EN + "]", Shown.of(Lang.DE, noPersian).toString(), "a German word, Persian off");
        eq("[" + Lang.DE + "]", Shown.of(Lang.EN, noPersian).toString(), "an English word, Persian off");
        eq("[" + Lang.FA + ", " + Lang.DE + "]", Shown.of(Lang.EN, java.util.EnumSet.of(Lang.EN)).toString(), "an English word, only English: both, as for its translations");
    }
}
