package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * "Check a sentence": the app's own rules stay silent on correct sentences (fixtures/check/right_*.txt and the app's
 * own stories, dialogues, phrases, grammar examples and practice) and turn learners' mistakes into the right sentence
 * (fixtures/check/wrong_*.txt); and what is done with LanguageTool's answer: British or American, whose reason is
 * shown, what is left after a correction, a busy service, a text in another language.
 */
public class SentenceRulesTest {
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

    static final String A = "app/src/main/assets/", F = "tests/fixtures/check/";
    static LearnerCheck.Words w;
    static final Set<String> RULES = new LinkedHashSet<>();

    public static void main(String[] args) throws IOException {
        w = LearnerCheck.words(Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt")), Nouns.read(new FileInputStream(A + "de_nouns.txt")));
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            silent(l);
            corrected(l);
        }
        own();
        reasons();
        lessons();
        variants();
        same();
        left();
        rest();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static List<String> lines(String path) throws IOException {
        return Files.readAllLines(new File(path).toPath(), StandardCharsets.UTF_8);
    }

    static List<Exercises.Issue> check(String s, Lang l) {
        List<Exercises.Issue> is = LearnerCheck.check(s, l, l == Lang.DE ? w : null);
        for (Exercises.Issue i : is) RULES.add(i.rule);
        return is;
    }

    static String show(String s, List<Exercises.Issue> is) {
        StringBuilder b = new StringBuilder();
        for (Exercises.Issue i : is) b.append(i.rule).append(" ").append(s, i.offset, i.offset + i.length).append(" → ").append(i.replacements).append("; ");
        return b.toString();
    }

    /** All first corrections put in, checked again, until nothing is marked. */
    static String fixed(String s, Lang l) {
        for (int k = 0; k < 6; k++) {
            List<Exercises.Issue> is = check(s, l);
            boolean any = false;
            for (int i = is.size() - 1; i >= 0; i--) {
                if (is.get(i).replacements.isEmpty()) continue;
                s = Exercises.applyFix(s, s, is.get(i).offset, is.get(i).length, is.get(i).replacements.get(0));
                any = true;
            }
            if (!any) break;
        }
        return s;
    }

    static void silent(Lang l) throws IOException {
        for (String s : lines(F + "right_" + l.code + ".txt")) {
            if (s.isEmpty() || s.startsWith("#")) continue;
            eq("", show(s, check(s, l)), "right: " + s);
        }
    }

    static void corrected(Lang l) throws IOException {
        for (String line : lines(F + "wrong_" + l.code + ".txt")) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] c = line.split("\t");
            ok(!check(c[0], l).isEmpty(), "found: " + c[0]);
            eq(c[1], fixed(c[0], l), "corrected: " + c[0]);
        }
    }

    /** The app's own sentences: stories, dialogues, phrases, the grammar lessons' examples, the practice. */
    static void own() throws IOException {
        Set<String> de = new LinkedHashSet<>(), en = new LinkedHashSet<>();
        for (String l : lines(A + "stories_de.txt")) add(l, 0, 2, "#*/@=?", de, en);
        for (String l : lines(A + "stories_en.txt")) add(l, 2, 0, "#*/@=?", de, en);
        for (String l : lines(A + "phrases.txt")) add(l, 0, 1, "#", de, en);
        for (String l : lines(A + "dialogues.txt")) if (l.startsWith("A\t") || l.startsWith("B\t")) add(l, 1, 2, "#", de, en);
        File[] lessons = new File(A + "grammar").listFiles(), practice = new File(A + "practice").listFiles();
        for (File f : lessons) for (String l : lines(f.getPath())) {
            String[] c = l.split(" \\| ");
            if (c.length != 3 || !Text.hasPersian(c[1])) continue;
            boolean german = f.getName().startsWith("de_");
            add(c[0].trim() + "\t" + c[2].trim(), german ? 0 : 1, german ? 1 : 0, "#", de, en);
        }
        for (File f : practice) for (String l : lines(f.getPath()))
            if (l.startsWith("right:")) add(l.substring(6).split(" \\| ")[0].trim(), 0, 0, "#", f.getName().startsWith("de") ? de : new LinkedHashSet<>(), f.getName().startsWith("de") ? new LinkedHashSet<>() : en);
        ok(de.size() > 8000 && en.size() > 8000, "the app's own sentences: " + de.size() + " German, " + en.size() + " English");
        for (String s : de) eq("", show(s, check(s, Lang.DE)), "own: " + s);
        for (String s : en) eq("", show(s, check(s, Lang.EN)), "own: " + s);
    }

    private static void add(String line, int de, int en, String skip, Set<String> german, Set<String> english) {
        if (line.isEmpty() || skip.indexOf(line.charAt(0)) >= 0) return;
        String[] c = line.split("\t");
        if (de < c.length) sentence(c[de], german);
        if (en < c.length) sentence(c[en], english);
    }

    private static void sentence(String s, Set<String> to) {
        s = s.replace("*", "").trim();
        if (s.split("\\s+").length < 2 || ".!?“”\"".indexOf(s.charAt(s.length() - 1)) < 0) return;
        if (Text.hasPersian(s) || s.matches(".*[→…+=_•|(].*")) return;
        to.add(s);
    }

    /** What is said about a mistake is true. */
    static void reasons() {
        for (String[] c : new String[][]{
                {"Ich habe zu Hause geblieben.", "an exception to learn", "استثناست"},
                {"Das habe schön gewesen.", "an exception to learn", "استثناست"},
                {"Ich habe nach Hause gegangen.", "change of place", "sein"},
                {"Ich bin müde weil ich viel arbeite.", "comma", "ویرگول"},
                {"Der Haus ist groß.", "neuter", "das Haus"},
        }) {
            List<Exercises.Issue> is = check(c[0], Lang.DE);
            ok(is.size() == 1 && is.get(0).message.contains(c[1]) && is.get(0).persian.contains(c[2]),
                    c[0] + " says " + c[1] + ": " + (is.isEmpty() ? "nothing" : is.get(0).message + " " + is.get(0).persian));
        }
    }

    /** Every rule met above opens a grammar lesson that exists. */
    static void lessons() throws IOException {
        Set<String> ids = new LinkedHashSet<>();
        for (File f : new File(A + "grammar").listFiles()) for (String l : lines(f.getPath())) if (l.startsWith("=== ")) ids.add(l.substring(4).trim());
        ok(RULES.size() > 50, "rules met: " + RULES.size());
        for (String r : RULES) {
            String id = LearnerCheck.lesson(r);
            if (id != null) ok(ids.contains(id), r + " opens a lesson: " + id);
        }
    }

    static Exercises.Issue lt(String s, String word, String rule, String category, String... fixes) {
        Exercises.Issue i = new Exercises.Issue(s.indexOf(word), word.length(), "m", Arrays.asList(fixes), rule);
        i.category = category;
        return i;
    }

    /** English is checked as it is spelt: British unless the text is American. */
    static void variants() {
        for (String s : new String[]{"My neighbour likes the colour grey.", "I work in a bank.", "She travelled to the centre.", "I realise that.", "We organize it.",
                "The laboratory is humorous.", "He analysed the program.", "The traveller cancelled it, the traveler did not.", "Learn the word colour, in America color."})
            eq("en-GB", OnlineCheck.code(s, Lang.EN), s);
        for (String s : new String[]{"My neighbor likes the color gray.", "My favorite movie theater", "She traveled a lot.", "He analyzed it.", "Mom is here."})
            eq("en-US", OnlineCheck.code(s, Lang.EN), s);
        ok(Exercises.checkBody("My favourite colour", Lang.EN).contains("language=en-GB"), "asked as British");
        ok(Exercises.checkBody("My favorite color", Lang.EN).contains("language=en-US"), "asked as American");
        eq("de-DE fa", OnlineCheck.code("color", Lang.DE) + " " + OnlineCheck.code("color", Lang.FA), "only for English");
        for (String s : new String[]{"advise", "exercise", "surprised", "promise", "laboratory", "error", "four", "hour", "tour", "our", "meter", "caller", "taller", "calling", "will", "glass", "humorous"})
            eq(0, OnlineCheck.side(s), "written so on both sides: " + s);
        // the other side's spelling is no mistake; in a text with both it is said what is the matter
        String one = "The color is nice.";
        eq(0, OnlineCheck.english(one, Collections.singletonList(lt(one, "color", "MORFOLOGIK_RULE_EN_GB", "TYPOS", "colour"))).size(), "color alone");
        String both = "My favourite colour, not your color.";
        List<Exercises.Issue> mixed = OnlineCheck.english(both, Collections.singletonList(lt(both, "color.", "x", "", "colour.")));
        eq(1, mixed.size(), "not a spelling word: kept");
        mixed = OnlineCheck.english(both, Collections.singletonList(lt(both, "color", "MORFOLOGIK_RULE_EN_GB", "TYPOS", "colour")));
        ok(mixed.size() == 1 && mixed.get(0).message.contains("American English") && !mixed.get(0).persian.contains("غلط"), "mixed: " + mixed.get(0).message);
        String slip = "I like the colurs.";
        eq(1, OnlineCheck.english(slip, Collections.singletonList(lt(slip, "colurs", "MORFOLOGIK_RULE_EN_GB", "TYPOS", "colours"))).size(), "a real slip stays");
        String agree = "Two color.";
        eq(1, OnlineCheck.english(agree, Collections.singletonList(lt(agree, "color", "AGREEMENT", "GRAMMAR", "colors"))).size(), "another mistake at the word stays");
    }

    /** Whose reason is shown where both found something. */
    static void same() {
        String s = "Ich habe nach Hause gegagnen gegangen.";
        Exercises.Issue bin = new Exercises.Issue(4, 4, "sein", Collections.singletonList("bin"), "TRILINGO_PERFECT_SEIN");
        ok(OnlineCheck.same(s, lt(s, "habe", "HILFSVERB_HABEN_SEIN", "GRAMMAR", "bin"), bin), "the same word");
        ok(OnlineCheck.same(s, lt(s, s, "X", "GRAMMAR"), bin), "the whole sentence");
        ok(!OnlineCheck.same(s, lt(s, "gegagnen", "GERMAN_SPELLER_RULE", "TYPOS", "gegangen"), bin), "another word");
        // one correction over several words that leaves a word as it is: that word's own finding is told too
        String t = "Gestern ich habe Kafee getrunken.";
        Exercises.Issue order = new Exercises.Issue(t.indexOf("ich"), "ich habe Kafee".length(), "order", Collections.singletonList("habe ich Kafee"), "TRILINGO_VERB_SECOND");
        ok(!OnlineCheck.same(t, lt(t, "Kafee", "GERMAN_SPELLER_RULE", "TYPOS", "Kaffee"), order), "misspelt inside a longer correction");
        ok(OnlineCheck.same(t, lt(t, "ich habe", "VERBSTELLUNG", "GRAMMAR", "habe ich"), order), "the words it moves");
        eq(2, LearnerCheck.merge(t, Collections.singletonList(lt(t, "Kafee", "GERMAN_SPELLER_RULE", "TYPOS", "Kaffee")), Collections.singletonList(order), Lang.DE, w).size(), "both shown");
        // a comma: once, whichever word the service marks
        String c = "Ich bin müde weil ich krank bin.";
        List<Exercises.Issue> ours = check(c, Lang.DE);
        eq(1, ours.size(), "the comma: " + show(c, ours));
        eq(1, LearnerCheck.merge(c, Collections.singletonList(lt(c, "müde weil", "KOMMA_NEBENSATZ", "PUNCTUATION", "müde, weil")), ours, Lang.DE, w).size(), "comma told once");
        eq(2, LearnerCheck.merge(c, Collections.singletonList(lt(c, "müde", "GERMAN_SPELLER_RULE", "TYPOS", "Müde")), ours, Lang.DE, w).size(), "the word before it on its own");
    }

    /** After a correction the service's other findings move along, without asking it again. */
    static void left() {
        String s = "Ich habe ein Hund. Er ist sehr grosss. Das ist ein Kaze und er schlaeft vil.";
        Exercises.Issue hund = lt(s, "ein Hund", "DE_AGREEMENT", "GRAMMAR", "einen Hund"), big = lt(s, "grosss", "GERMAN_SPELLER_RULE", "TYPOS", "groß"),
                art = lt(s, "ein Kaze", "DE_AGREEMENT", "GRAMMAR", "eine Katze"), cat = lt(s, "Kaze", "GERMAN_SPELLER_RULE", "TYPOS", "Katze"), much = lt(s, "vil", "GERMAN_SPELLER_RULE", "TYPOS", "viel");
        List<Exercises.Issue> all = Arrays.asList(hund, big, art, cat, much);
        String now = OnlineCheck.fixed(s, hund, "einen Hund");
        eq("Ich habe einen Hund. Er ist sehr grosss. Das ist ein Kaze und er schlaeft vil.", now, "the correction taken");
        List<Exercises.Issue> rest = OnlineCheck.left(s, all, hund, "einen Hund");
        eq("grosss, ein Kaze, Kaze, vil", words(now, rest), "the others at their new places");
        // in the corrected sentence only misspelt words stay
        String then = OnlineCheck.fixed(now, rest.get(2), "Katze");
        rest = OnlineCheck.left(now, rest, rest.get(2), "Katze");
        eq("grosss, vil", words(then, rest), "ein Kaze is not told again of ein Katze");
        eq("TYPOS", rest.get(1).category, "the category stays");
        // a word taken out at the start: the text is sent without the space
        String d = "Das Das ist gutt.";
        Exercises.Issue twice = new Exercises.Issue(0, 3, "m", Collections.singletonList(""), "WORD_REPEAT");
        eq("Das ist gutt.", OnlineCheck.fixed(d, twice, ""), "a word taken out");
        eq("gutt", words("Das ist gutt.", OnlineCheck.left(d, Collections.singletonList(lt(d, "gutt", "GERMAN_SPELLER_RULE", "TYPOS", "gut")), twice, "")), "moved by the space too");
        // numbers from the service out of range do not end the app
        Exercises.Issue wild = new Exercises.Issue(-5, Integer.MAX_VALUE, "m", Collections.singletonList("x"), "X");
        eq(0, OnlineCheck.left(s, all, wild, "x").size(), "a finding over the whole text");
    }

    private static String words(String s, List<Exercises.Issue> is) {
        List<String> out = new ArrayList<>();
        for (Exercises.Issue i : is) out.add(s.substring(i.offset, i.offset + i.length));
        return String.join(", ", out);
    }

    static void rest() throws IOException {
        // the service reached but refusing is not "offline"
        ok(OnlineCheck.busy(new IOException("HTTP 429")) && OnlineCheck.busy(new IOException("HTTP 503")), "busy");
        ok(!OnlineCheck.busy(new java.net.UnknownHostException("api.languagetool.org")) && !OnlineCheck.busy(new IOException()) && !OnlineCheck.busy(null), "offline");
        // German with "English" chosen
        Words en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt")), de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        OnlineCheck.Guess g = t -> Words.guessLatin(en, de, t);
        eq(Lang.DE, OnlineCheck.other("Ich habe gestern einen langen Brief geschrieben.", Lang.EN, g), "German as English");
        eq(Lang.EN, OnlineCheck.other("Yesterday I wrote a long letter to my mother.", Lang.DE, g), "English as German");
        eq(null, OnlineCheck.other("Ich habe gestern einen langen Brief geschrieben.", Lang.DE, g), "German as German");
        eq(Lang.FA, OnlineCheck.other("من دیروز یک نامه نوشتم.", Lang.DE, g), "Persian as German");
        eq(null, OnlineCheck.other("من دیروز یک نامه نوشتم.", Lang.FA, g), "Persian as Persian");
        eq(null, OnlineCheck.other("Was?", Lang.EN, g), "too short to tell");
        int wrong = 0;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN})
            for (String s : lines(F + "right_" + l.code + ".txt")) if (!s.isEmpty() && !s.startsWith("#") && OnlineCheck.other(s, l, g) != null) {
                wrong++;
                System.out.println("  taken for another language: " + s);
            }
        eq(0, wrong, "right language, no hint");
    }
}
