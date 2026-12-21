package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * A German verb in two parts in Learn's "word in a sentence" exercise ({@link VerbGap}, {@link Course#gap}):
 * the Perfekt (bin … gegangen) and a separable verb split (stehe … auf) found safely, both parts left out, the
 * typed answer, the choices (wrong in a useful way, never a second right one), the one-word gap unchanged, and
 * real sentences of the app.
 */
public class VerbGapTest {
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

    public static void main(String[] args) throws IOException {
        forms();
        perfect();
        split();
        notTwo();
        typed();
        choices();
        participles();
        course();
        search();
        real();
        typedParts();
        clauses();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static Conjugation de(String verb) {
        return Conjugation.of(Lang.DE, verb);
    }

    static String form(String sentence, String verb) {
        return VerbGap.form(sentence, de(verb));
    }

    static void forms() {
        ok(VerbGap.twoPart("bin … gegangen"), "two parts");
        ok(VerbGap.twoPart("Hast … eingekauft"), "two parts with a capital");
        ok(!VerbGap.twoPart("gegangen"), "one word");
        ok(!VerbGap.twoPart("Guten Morgen"), "two words, no …");
        ok(!VerbGap.twoPart("a … b … c"), "three parts");
        ok(!VerbGap.twoPart(" … gegangen"), "an empty part");
        ok(!VerbGap.twoPart("bin … ins Kino"), "a part of two words");
        ok(!VerbGap.twoPart(null), "null");
        eq(Arrays.asList("bin", "gegangen"), Arrays.asList(VerbGap.split("bin … gegangen")), "the parts");
        eq("gegangen", VerbGap.participle(de("gehen")), "participle");
        eq("aufgestanden", VerbGap.participle(de("aufstehen")), "participle of a separable verb");
        eq("sein", VerbGap.auxiliary(de("gehen")), "gehen with sein");
        eq("haben", VerbGap.auxiliary(de("machen")), "machen with haben");
        eq("auf", VerbGap.particle(de("aufstehen")), "the separable prefix");
        eq(null, VerbGap.particle(de("gehen")), "no prefix");
        eq("habe", VerbGap.otherAux("bin"), "bin → habe");
        eq("hat", VerbGap.otherAux("ist"), "ist → hat");
        eq("haben", VerbGap.otherAux("sind"), "sind → haben");
        eq("hatte", VerbGap.otherAux("war"), "war → hatte");
        eq("bist", VerbGap.otherAux("hast"), "hast → bist");
        eq(null, VerbGap.otherAux("geht"), "not a helping verb");
    }

    static void perfect() {
        eq("bin … gegangen", form("Gestern bin ich ins Kino gegangen.", "gehen"), "Perfekt with sein");
        eq("Gestern ___ ich ins Kino ___.", VerbGap.gapped("Gestern bin ich ins Kino gegangen.", "bin … gegangen"), "both gaps");
        eq("Gestern ___ ich ins Kino ___.", Course.gapped("Gestern bin ich ins Kino gegangen.", "bin … gegangen"), "Course.gapped too");
        eq("habe … gemacht", form("Ich habe meine Hausaufgaben gemacht.", "machen"), "Perfekt with haben");
        eq("Hast … eingekauft", form("Hast du gestern eingekauft?", "einkaufen"), "a question: the capital kept");
        eq("ist … aufgestanden", form("Sie ist um vier Uhr aufgestanden, weil ihre Schicht beginnt.", "aufstehen"),
                "a separable verb's Perfekt");
        eq("gegangen … bin", form("Ich bin müde, weil ich spät nach Hause gegangen bin.", "gehen"),
                "a subordinate clause: the participle, then the helping verb");
        eq("Ich bin müde, weil ich spät nach Hause ___ ___.",
                VerbGap.gapped("Ich bin müde, weil ich spät nach Hause gegangen bin.", "gegangen … bin"), "two gaps side by side");
        eq("war … gegangen", form("Sie war schon nach Hause gegangen.", "gehen"), "Plusquamperfekt");
        eq("hat … gekauft", form("Er hat Zeit und hat Brot gekauft.", "kaufen"), "the nearest helping verb in the clause");
        eq("habe … gegessen", form("Ich habe gegessen und getrunken.", "essen"), "the participle closes its clause before und");
        eq(null, form("Ich habe gegessen und getrunken.", "trinken"), "a shared helping verb in another clause: not taken");
        eq("habe … gefreut", form("Ich habe mich sehr gefreut.", "sich freuen"), "a reflexive verb");
        int[] at = VerbGap.locate("Gestern bin ich ins Kino gegangen.", "bin … gegangen");
        eq("[8, 11, 25, 33]", Arrays.toString(at), "where the parts stand");
    }

    static void split() {
        eq("stehe … auf", form("Ich stehe um sieben Uhr auf.", "aufstehen"), "split");
        eq("Ich ___ um sieben Uhr ___.", VerbGap.gapped("Ich stehe um sieben Uhr auf.", "stehe … auf"), "split: both gaps");
        eq("stehst … auf", form("Wann stehst du auf?", "aufstehen"), "a question");
        eq("Steh … auf", form("Steh bitte auf!", "aufstehen"), "the imperative");
        eq("stand … auf", form("Er stand früh auf.", "aufstehen"), "the simple past");
        eq("stehe … auf", form("Ich stehe auf und gehe zur Arbeit.", "aufstehen"), "the particle before und closes its clause");
        eq("rufe … an", form("Ich rufe dich morgen an, wenn ich Zeit habe.", "anrufen"), "the particle before a comma");
        eq("esse … auf", form("Ich esse das Essen auf.", "aufessen"), "Essen (the noun) is not a form of the verb");
        eq("Ich ___ das Essen ___.", VerbGap.gapped("Ich esse das Essen auf.", "esse … auf"), "the noun stays");
        eq("Rufen … an", form("Rufen Sie mich bitte an.", "anrufen"), "Sie: the polite imperative");
    }

    static void notTwo() {
        eq(null, form("Ich soll sie anrufen.", "anrufen"), "a modal with the infinitive: not two parts");
        eq(null, form("Ich werde morgen gehen.", "gehen"), "Futur: not two parts");
        eq(null, form("Ich gehe heute nach Hause.", "gehen"), "one word");
        eq(null, form("Ich habe gegangen.", "gehen"), "the wrong helping verb: not taken");
        eq(null, form("Das Essen ist gekocht.", "kochen"), "sein with a haben verb (a state): not taken");
        eq(null, form("Ich stehe auf dem Tisch.", "aufstehen"), "auf as a preposition, not closing the clause");
        eq(null, form("Sie hat Zeit und verkauft Blumen.", "verkaufen"), "verkauft as present tense, not closing its clause");
        eq(null, form("Er hat ein Auto. Er ist gegangen.", "kaufen"), "another verb's Perfekt");
        eq(null, form("Ich habe Hunger, gekauft habe ich nichts.", "kaufen"), "the participle closes no clause");
        eq(null, VerbGap.form("I have gone home.", Conjugation.of(Lang.EN, "go")), "English: none");
        eq(null, VerbGap.form(null, de("gehen")), "no sentence");
        eq(null, VerbGap.form("Ich bin gegangen.", null), "no table");
        eq("Ich gehe.", VerbGap.gapped("Ich gehe.", "bin … gegangen"), "parts not there: the sentence as it is");
        eq("", VerbGap.gapped(null, "bin … gegangen"), "no sentence: empty");
        eq(null, VerbGap.locate("Ich gehe.", "gehe"), "not two parts: nothing located");
    }

    static void typed() {
        String f = "bin … gegangen";
        for (String t : new String[]{"bin gegangen", "bin … gegangen", "bin...gegangen", "bin ... gegangen", "bin, gegangen",
                "bin,gegangen", "Bin gegangen", "bin…gegangen", "  bin   gegangen  "})
            eq(WordQuiz.RIGHT, VerbGap.check(Lang.DE, "gehen", f, t), "right: " + t);
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "gehen", f, "habe gegangen"), "the other helping verb");
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "gehen", f, "gegangen bin"), "the parts swapped");
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "gehen", f, "gegangen"), "one part only");
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "gehen", f, "bin"), "the helping verb only");
        eq(WordQuiz.ALMOST, VerbGap.check(Lang.DE, "gehen", f, "bin gegangn"), "a letter left out: a slip");
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "aufstehen", "stehe … auf", "steht auf"), "another person's form: wrong");
        eq(WordQuiz.RIGHT, VerbGap.check(Lang.DE, "aufstehen", "stehe … auf", "Stehe … auf"), "split: right");
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "machen", "hast … gemacht", "hat gemacht"), "hat for hast: wrong");
        eq(WordQuiz.ALMOST, VerbGap.check(Lang.DE, "machen", "hast … gemacht", "hast gemaht"), "a slip in the participle");
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "machen", "gemacht … hast", "gemacht hat"), "subordinate: hat for hast");
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "gehen", "gehe", "gehe"), "not a two-part form: wrong");
        eq(WordQuiz.WRONG, VerbGap.check(Lang.DE, "gehen", f, ""), "nothing typed");
        eq("bin gegangen", VerbGap.spaced("bin…gegangen"), "spaced");
        eq("bin gegangen", VerbGap.spaced(" bin ,  gegangen "), "spaced: comma");
        eq("", VerbGap.spaced(null), "spaced: null");
    }

    /** No choice but the right one is right: none written the same, none another accepted answer. */
    static void oneRight(List<String> ch, String right, String verb, String what) {
        int n = 0;
        Set<String> seen = new HashSet<>();
        for (String x : ch) {
            ok(seen.add(x.toLowerCase(java.util.Locale.ROOT)), what + ": no repeat " + ch);
            ok(VerbGap.twoPart(x), what + ": two parts each " + x);
            if (VerbGap.check(Lang.DE, verb, right, x) == WordQuiz.RIGHT) n++;
        }
        eq(1, n, what + ": exactly one right " + ch);
        ok(ch.contains(right), what + ": the right one there " + ch);
        ok(ch.size() >= 2 && ch.size() <= 4, what + ": 2 to 4 choices " + ch);
    }

    static void choices() {
        String s = "Gestern bin ich ins Kino gegangen.";
        List<String> ch = VerbGap.choices(s, "bin … gegangen", de("gehen"), new Random(1));
        oneRight(ch, "bin … gegangen", "gehen", "gehen");
        ok(ch.contains("habe … gegangen"), "the other helping verb: " + ch);
        ok(ch.contains("bin … gegeht") || ch.contains("bin … gegehen"), "a participle made wrong: " + ch);
        eq(4, ch.size(), "four for gehen");
        // seeds only change the order
        for (int i = 0; i < 10; i++)
            eq(new HashSet<>(ch), new HashSet<>(VerbGap.choices(s, "bin … gegangen", de("gehen"), new Random(i))), "the same choices " + i);
        // fahren also takes haben (ich habe das Auto gefahren): never offered as wrong
        List<String> fa = VerbGap.choices("Ich bin nach Berlin gefahren.", "bin … gefahren", de("fahren"), new Random(2));
        oneRight(fa, "bin … gefahren", "fahren", "fahren");
        ok(!fa.contains("habe … gefahren"), "fahren: no other helping verb " + fa);
        ok(fa.contains("gefahren … bin"), "fahren: the parts swapped " + fa);
        List<String> ab = VerbGap.choices("Der Zug ist pünktlich abgefahren.", "ist … abgefahren", de("abfahren"), new Random(2));
        ok(!ab.contains("hat … abgefahren"), "abfahren: no other helping verb " + ab);
        // a haben verb: sein is not offered (das ist gemacht may be right)
        List<String> ma = VerbGap.choices("Ich habe meine Hausaufgaben gemacht.", "habe … gemacht", de("machen"), new Random(3));
        oneRight(ma, "habe … gemacht", "machen", "machen");
        ok(!ma.contains("bin … gemacht"), "machen: no sein " + ma);
        ok(ma.contains("habe … gemachen"), "machen: gemachen " + ma);
        // a capital at the sentence's start: on the first word only
        List<String> q = VerbGap.choices("Hast du gestern eingekauft?", "Hast … eingekauft", de("einkaufen"), new Random(4));
        oneRight(q, "Hast … eingekauft", "einkaufen", "question");
        for (String x : q) {
            ok(Character.isUpperCase(x.charAt(0)), "capital first word " + x);
            String second = VerbGap.split(x)[1];
            ok(Character.isLowerCase(second.charAt(0)), "small second word " + x);
        }
        // subordinate clause
        List<String> sub = VerbGap.choices("Ich bin müde, weil ich spät gegangen bin.", "gegangen … bin", de("gehen"), new Random(5));
        oneRight(sub, "gegangen … bin", "gehen", "subordinate");
        ok(sub.contains("gegangen … habe"), "subordinate: the other helping verb after the participle " + sub);
        // split with ich: other persons' forms and the parts swapped
        List<String> st = VerbGap.choices("Ich stehe um sieben Uhr auf.", "stehe … auf", de("aufstehen"), new Random(6));
        oneRight(st, "stehe … auf", "aufstehen", "split ich");
        ok(st.contains("auf … stehe"), "split: swapped " + st);
        ok(st.contains("stehst … auf") && st.contains("steht … auf"), "split: other persons " + st);
        List<String> wir = VerbGap.choices("Morgen stehen wir früh auf.", "stehen … auf", de("aufstehen"), new Random(6));
        oneRight(wir, "stehen … auf", "aufstehen", "split wir");
        ok(wir.contains("steht … auf") || wir.contains("stehe … auf"), "wir: another person " + wir);
        // she or they (sie steht / sie stehen): no person forms, only the parts swapped
        List<String> sie = VerbGap.choices("Sie steht um sieben Uhr auf.", "steht … auf", de("aufstehen"), new Random(7));
        eq(new HashSet<>(Arrays.asList("steht … auf", "auf … steht")), new HashSet<>(sie), "sie: swapped only");
        List<String> nav = VerbGap.choices("Navid steht früh auf.", "steht … auf", de("aufstehen"), new Random(7));
        eq(2, nav.size(), "a name as the subject: swapped only " + nav);
        // the polite imperative: no person forms
        List<String> imp = VerbGap.choices("Rufen Sie mich bitte an.", "Rufen … an", de("anrufen"), new Random(8));
        eq(new HashSet<>(Arrays.asList("Rufen … an", "An … rufen")), new HashSet<>(imp), "imperative: swapped only");
        // a form that is not the sentence's two parts: only itself
        eq(Collections.singletonList("habe … gegangen"), VerbGap.choices(s, "habe … gegangen", de("gehen"), new Random(1)), "not the sentence's form");
        eq(Collections.emptyList(), VerbGap.choices(s, null, de("gehen"), new Random(1)), "no form");
    }

    static void participles() {
        eq(Arrays.asList("gegeht", "gegehen"), VerbGap.wrongParticiples(de("gehen")), "gehen");
        eq(Arrays.asList("geaufstanden", "aufgesteht"), VerbGap.wrongParticiples(de("aufstehen")), "aufstehen");
        eq(Collections.singletonList("gemachen"), VerbGap.wrongParticiples(de("machen")), "machen");
        eq(Collections.singletonList("gebesucht"), VerbGap.wrongParticiples(de("besuchen")), "besuchen: ge- where there is none");
        eq(Collections.singletonList("gestudiert"), VerbGap.wrongParticiples(de("studieren")), "studieren");
        ok(VerbGap.wrongParticiples(de("anrufen")).contains("geanrufen"), "anrufen: ge- before the prefix");
        for (String v : new String[]{"gehen", "kommen", "fahren", "machen", "kaufen", "aufstehen", "anrufen", "einkaufen",
                "fernsehen", "essen", "trinken", "sein", "haben", "werden", "lesen", "schreiben", "besuchen", "verstehen"}) {
            Conjugation c = de(v);
            List<String> bad = VerbGap.wrongParticiples(c);
            ok(bad.size() <= 2, v + ": at most two");
            for (String b : bad) {
                ok(!b.equals(VerbGap.participle(c)), v + ": not the participle " + b);
                ok(!WordQuiz.isForm(Lang.DE, v, WordQuiz.norm(Lang.DE, b)), v + ": not a form of the verb " + b);
            }
        }
    }

    static Course.WordState word(String w, String back) {
        Course c = new Course(null);
        Course.WordState s = c.candidate(Lang.DE, w, w, back, false, true);
        s.stage = 2;
        return s;
    }

    static void course() {
        List<Course.Entry> pool = LearnExtrasTest.pool();
        Course c = new Course(null);
        Course.WordState go = word("gehen", "to go\nرفتن");
        Stories.Line perf = new Stories.Line("Gestern bin ich ins Kino gegangen.", "دیروز به سینما رفتم.", "Yesterday I went to the cinema.");
        List<String> forms = WordOfDay.verbForms(de("gehen"));
        forms.add(0, "gehen");
        c.examples = s -> new SentenceFinder.Found(perf, forms);
        Course.Exercise g = c.gap(go, Course.GAP_CHOOSE, pool, new Random(1));
        ok(g != null, "a two-part gap");
        eq("bin … gegangen", g.form, "the answer is both parts");
        eq(perf, g.line, "the sentence and its translation kept");
        oneRight(g.choices, "bin … gegangen", "gehen", "Course.gap choices");
        Course.Exercise w = c.gap(go, Course.GAP_WRITE, pool, new Random(1));
        eq("bin … gegangen", w.form, "typed: both parts");
        eq(0, w.choices.size(), "typed: no choices");
        eq("Gestern ___ ich ins Kino ___.", Course.gapped(w.line.text, w.form), "drawn with two gaps");
        // the one-word gap as before: the same form and the same choices as gapChoices with the same seed
        Stories.Line one = new Stories.Line("Ich gehe heute nach Hause.", "امروز به خانه می‌روم.", "");
        c.examples = s -> new SentenceFinder.Found(one, forms);
        for (int i = 0; i < 5; i++) {
            Course.Exercise o = c.gap(go, Course.GAP_CHOOSE, pool, new Random(i));
            eq("gehe", o.form, "one word: the form");
            eq(Course.gapChoices(go, "gehe", pool, new Random(i)), o.choices, "one word: the same choices " + i);
        }
        // an English verb: never two parts
        Course.WordState en = new Course(null).candidate(Lang.EN, "go", "go", "رفتن", false, true);
        Stories.Line has = new Stories.Line("I have gone home.", "به خانه رفته‌ام.", "");
        c.examples = s -> new SentenceFinder.Found(has, Arrays.asList("go", "gone"));
        Course.Exercise e = c.gap(en, Course.GAP_WRITE, pool, new Random(1));
        eq("gone", e == null ? null : e.form, "English: one word");
        // a modal with the infinitive: one word; a sentence with the verb split is taken half of the times
        Course.WordState call = word("anrufen", "to call\nزنگ زدن");
        Stories.Line modal = new Stories.Line("Ich soll sie morgen anrufen.", "باید فردا به او زنگ بزنم.", "");
        Stories.Line rufe = new Stories.Line("Ich rufe dich morgen an.", "فردا به تو زنگ می‌زنم.", "");
        List<String> cf = Arrays.asList("anrufen", "angerufen");
        c.examples = s -> new SentenceFinder.Found(modal, cf);
        eq("anrufen", c.gap(call, Course.GAP_WRITE, pool, new Random(1)).form, "no two-part sentence: the infinitive");
        c.twoParts = s -> s == call ? rufe : null;
        int two = 0, single = 0;
        Random r = new Random(5);            // one Random for the lesson, as in the app
        for (int i = 0; i < 40; i++) {
            Course.Exercise x = c.gap(call, Course.GAP_CHOOSE, pool, r);
            if ("rufe … an".equals(x.form)) {
                two++;
                eq(rufe, x.line, "the split sentence with its translation");
                oneRight(x.choices, "rufe … an", "anrufen", "split in Course");
            } else if ("anrufen".equals(x.form)) {
                single++;
                eq(modal, x.line, "the word's own sentence");
            }
        }
        ok(two > 5 && single > 5, "both kinds come: " + two + " / " + single);
        // the word's own sentence has no gap to make: always the two-part one
        c.examples = s -> new SentenceFinder.Found(null, cf);
        for (int i = 0; i < 5; i++) eq("rufe … an", c.gap(call, Course.GAP_WRITE, pool, new Random(i)).form, "no own sentence: split " + i);
        c.examples = s -> null;
        eq("rufe … an", c.gap(call, Course.GAP_WRITE, pool, new Random(1)).form, "not looked for yet: the split one");
        // the word's own sentence already in two parts: kept
        c.examples = s -> new SentenceFinder.Found(new Stories.Line("Ich habe dich gestern angerufen.", "دیروز به تو زنگ زدم.", ""), cf);
        for (int i = 0; i < 5; i++) eq("habe … angerufen", c.gap(call, Course.GAP_WRITE, pool, new Random(i)).form, "own Perfekt kept " + i);
        // a two-part sentence that is not (a broken one) is never used
        c.examples = s -> new SentenceFinder.Found(modal, cf);
        c.twoParts = s -> new Stories.Line("Ich soll dich anrufen.", "x", "");
        for (int i = 0; i < 5; i++) eq("anrufen", c.gap(call, Course.GAP_WRITE, pool, new Random(i)).form, "no parts there: one word " + i);
        c.twoParts = s -> {
            throw new IllegalStateException("x");
        };
        eq("anrufen", c.gap(call, Course.GAP_WRITE, pool, new Random(1)).form, "a failing lookup: one word");
        // a noun is never asked in two parts
        Course.WordState table = new Course(null).candidate(Lang.DE, "Tisch", "der Tisch", "table\nمیز", true, false);
        c.twoParts = s -> rufe;
        c.examples = s -> new SentenceFinder.Found(new Stories.Line("Der Tisch ist neu und groß.", "میز نو و بزرگ است.", ""), Collections.singletonList("Tisch"));
        eq("Tisch", c.gap(table, Course.GAP_WRITE, pool, new Random(1)).form, "a noun: one word");
    }

    static void search() {
        Conjugation auf = de("aufstehen");
        List<Stories.Line> phrases = Arrays.asList(
                new Stories.Line("Ich muss morgen sehr früh aufstehen.", "باید فردا خیلی زود بیدار شوم.", ""),
                new Stories.Line("Ich stehe jeden Tag um sieben Uhr auf.", "", ""),                    // no translation
                new Stories.Line("Wann stehst du am Morgen auf?", "صبح کی بیدار می‌شوی؟", ""));
        List<Stories.Line> stories = Collections.singletonList(
                new Stories.Line("Ich stehe am Samstag erst um zehn Uhr auf.", "شنبه تازه ساعت ده بیدار می‌شوم.", ""));
        List<List<Stories.Line>> src = Arrays.asList(phrases, stories);
        Stories.Line l = VerbGap.example(auf, src);
        eq("Wann stehst du am Morgen auf?", l == null ? null : l.text, "the first source's split sentence with a translation");
        eq("Ich stehe am Samstag erst um zehn Uhr auf.", VerbGap.example(auf, Arrays.asList(Collections.<Stories.Line>emptyList(), stories)).text,
                "a later source when the first has none");
        eq(null, VerbGap.example(de("anrufen"), src), "none for another verb");
        eq(null, VerbGap.example(null, src), "no table");
        eq(null, VerbGap.example(auf, null), "no sources");
        List<Stories.Line> perf = Arrays.asList(
                new Stories.Line("Er ist gegangen.", "رفت.", ""),                                            // too short
                new Stories.Line("Am Wochenende bin ich mit Freunden ins Kino gegangen.", "آخر هفته با دوستان به سینما رفتم.", ""),
                new Stories.Line("Gestern bin ich ins Kino gegangen.", "دیروز به سینما رفتم.", ""));
        eq("Gestern bin ich ins Kino gegangen.", VerbGap.example(de("gehen"), Collections.singletonList(perf)).text,
                "Perfekt: the one nearest to seven words");
        // kept for the app run
        VerbGap.clear();
        eq(null, VerbGap.cached("de|A1|gehen"), "not looked for yet");
        VerbGap.keep("de|A1|gehen", null);
        ok(VerbGap.cached("de|A1|gehen") != null && VerbGap.cached("de|A1|gehen")[0] == null, "kept: none found");
        VerbGap.keep("de|A1|gehen", perf.get(2));
        eq(perf.get(2), VerbGap.cached("de|A1|gehen")[0], "kept: the sentence");
        VerbGap.clear();
        eq(null, VerbGap.cached("de|A1|gehen"), "cleared");
    }

    /** The app's own sentences: the parts found are where locate finds them, two gaps, one right choice. */
    static void real() throws IOException {
        List<Stories.Story> de = Stories.read(new FileInputStream(A + "stories_de.txt"));
        List<Phrases.Situation> ph = Phrases.read(new FileInputStream(A + "phrases.txt"));
        List<Dialogues.Dialogue> di = Dialogues.read(new FileInputStream(A + "dialogues.txt")).dialogues;
        List<List<Stories.Line>> src = SentenceFinder.sources(ph, di, de, Lang.DE, "A1");
        int found = 0;
        List<String> verbs = Arrays.asList("gehen", "fahren", "kommen", "machen", "kaufen", "aufstehen", "anrufen", "einkaufen",
                "fernsehen", "essen", "trinken", "sehen", "lesen", "schreiben", "spielen", "arbeiten", "lernen", "wohnen",
                "anfangen", "mitkommen", "abholen", "ankommen", "aufräumen", "einladen", "zurückkommen", "besuchen", "bleiben");
        for (String v : verbs) {
            Conjugation c = de(v);
            for (List<Stories.Line> lines : src)
                for (Stories.Line l : lines) {
                    VerbGap.Parts p = VerbGap.find(l.text, c);
                    if (p == null) continue;
                    found++;
                    String f = p.form();
                    eq(Arrays.toString(new int[]{p.start1, p.end1, p.start2, p.end2}), Arrays.toString(VerbGap.locate(l.text, f)),
                            v + ": located as found: " + l.text);
                    String g = VerbGap.gapped(l.text, f);
                    eq(2, g.split("___", -1).length - 1, v + ": two gaps: " + g);
                    eq(l.text, g.replaceFirst("___", p.first).replaceFirst("___", p.second), v + ": the parts fill the gaps back");
                    eq(WordQuiz.RIGHT, VerbGap.check(Lang.DE, v, f, f), v + ": the answer itself right");
                    oneRight(VerbGap.choices(l.text, f, c, new Random(found)), f, v, v + " in " + l.text);
                }
        }
        ok(found > 50, "many sentences with a verb in two parts: " + found);
        // the examples asked for: a split sentence for separable verbs, a Perfekt for others
        for (String v : new String[]{"aufstehen", "anrufen", "einkaufen", "gehen", "kommen", "machen", "kaufen", "fahren"}) {
            Stories.Line l = VerbGap.example(de(v), src);
            ok(l != null && VerbGap.form(l.text, de(v)) != null, v + ": a two-part example: " + (l == null ? null : l.text));
        }
        eq("rufe … an", VerbGap.form("Spätestens nächste Woche. Ich rufe Sie dann an.", de("anrufen")), "a dialogue line");
        eq("stehst … auf", VerbGap.form("Das ist lang! Wann stehst du auf?", de("aufstehen")), "a dialogue question");
    }

    static int ck(String verb, String form, String typed) {
        return VerbGap.check(Lang.DE, verb, form, typed);
    }

    /** A typed two-part answer is checked part by part: a wrong prefix or participle is wrong, a typing slip is not. */
    static void typedParts() {
        int R = WordQuiz.RIGHT, A = WordQuiz.ALMOST, W = WordQuiz.WRONG;
        // another separable prefix: wrong, in either part's place
        eq(W, ck("aufstehen", "stehe … auf", "stehe aus"), "aus for auf");
        eq(W, ck("aufstehen", "stehe … auf", "stehe an"), "an for auf");
        eq(W, ck("anrufen", "rufe … an", "rufe ab"), "ab for an");
        eq(W, ck("anrufen", "rufe … an", "rufe auf"), "auf for an");
        eq(W, ck("einkaufen", "kaufe … ein", "kaufe aus"), "aus for ein");
        eq(W, ck("ausgehen", "gehe … aus", "gehe auf"), "auf for aus");
        eq(W, ck("abholen", "hole … ab", "hole an"), "an for ab");
        eq(W, ck("aufstehen", "Stehst … auf", "stehst aus"), "a question: aus for auf");
        // a slip in the prefix or the finite part stays a slip
        eq(A, ck("aufstehen", "stehe … auf", "stehe auff"), "a letter doubled in the prefix");
        eq(A, ck("aufstehen", "stehe … auf", "stehe uaf"), "two letters swapped in the prefix");
        eq(A, ck("aufstehen", "stehe … auf", "stehee auf"), "a letter doubled in the verb");
        eq(A, ck("anrufen", "rufe … an", "rufee an"), "a letter doubled: rufee");
        eq(R, ck("aufstehen", "stehe … auf", "STEHE AUF"), "capitals do not count");
        eq(R, ck("anrufen", "rufe … an", "rufe…an"), "… between them");
        eq(R, ck("anrufen", "rufe … an", "rufe, an"), "a comma between them");
        // a participle with its vowels changed: wrong
        eq(W, ck("schwimmen", "bin … geschwommen", "bin geschwimmen"), "geschwimmen");
        eq(W, ck("trinken", "habe … getrunken", "habe getrinken"), "getrinken");
        eq(W, ck("sprechen", "habe … gesprochen", "habe gesprechen"), "gesprechen");
        eq(W, ck("schreiben", "habe … geschrieben", "habe geschreiben"), "geschreiben (ei for ie)");
        eq(W, ck("helfen", "habe … geholfen", "habe gehelfen"), "gehelfen");
        eq(W, ck("finden", "habe … gefunden", "habe gefinden"), "gefinden");
        eq(W, ck("kennen", "habe … gekannt", "habe gekennt"), "gekennt");
        eq(W, ck("schwimmen", "geschwommen … bin", "geschwimmen bin"), "subordinate: geschwimmen");
        eq(W, ck("trinken", "Hast … getrunken", "hast getrinken"), "a question: getrinken");
        // the wrong ending or a wrong ge-: wrong
        eq(W, ck("gehen", "bin … gegangen", "bin gegeht"), "gegeht");
        eq(W, ck("machen", "habe … gemacht", "habe gemachen"), "gemachen");
        eq(W, ck("fahren", "bin … gefahren", "bin gefahrt"), "gefahrt");
        eq(W, ck("kaufen", "habe … gekauft", "habe gekaufen"), "gekaufen");
        eq(W, ck("aufstehen", "ist … aufgestanden", "ist aufgestehen"), "aufgestehen");
        // a typing slip in the participle stays a slip
        eq(A, ck("gehen", "bin … gegangen", "bin gegngen"), "a vowel left out: gegngen");
        eq(A, ck("gehen", "bin … gegangen", "bin gegangn"), "gegangn");
        eq(A, ck("gehen", "bin … gegangen", "bin gegangenn"), "a letter doubled");
        eq(A, ck("kaufen", "habe … gekauft", "habe gekuaft"), "two vowels swapped: gekuaft");
        eq(A, ck("fahren", "bin … gefahren", "bin gefaren"), "the h left out");
        eq(A, ck("aufstehen", "ist … aufgestanden", "ist aufgestandn"), "aufgestandn");
        eq(A, ck("schwimmen", "bin … geschwommen", "bin geschwomen"), "one m");
        eq(A, ck("machen", "hast … gemacht", "hast gemaht"), "gemaht");
        // an umlaut typed without its dots, or one letter left out or added: a slip, as everywhere in the app
        eq(A, ck("hören", "habe … gehört", "habe gehort"), "gehort for gehört");
        eq(A, ck("wählen", "habe … gewählt", "habe gewahlt"), "gewahlt");
        eq(A, ck("üben", "habe … geübt", "habe geubt"), "geubt");
        eq(A, ck("hören", "gehört … habe", "gehort habe"), "subordinate: gehort");
        eq(A, ck("arbeiten", "habe … gearbeitet", "habe gearbeitt"), "an e left out: gearbeitt");
        eq(A, ck("machen", "habe … gemacht", "habe gemachet"), "an e added: gemachet");
        // the helping verb and the order, as before
        eq(W, ck("schwimmen", "bin … geschwommen", "habe geschwommen"), "the other helping verb");
        eq(W, ck("machen", "hast … gemacht", "hat gemacht"), "hat for hast");
        eq(W, ck("aufstehen", "stehe … auf", "auf stehe"), "split: swapped");
        // the wrong choices offered are wrong when typed too
        for (String[] v : new String[][]{{"Ich bin gestern geschwommen.", "schwimmen"}, {"Ich habe Wasser getrunken.", "trinken"},
                {"Er hat Deutsch gesprochen.", "sprechen"}, {"Ich bin früh aufgestanden.", "aufstehen"},
                {"Ich rufe dich morgen an.", "anrufen"}, {"Ich kaufe heute ein.", "einkaufen"}}) {
            String f = form(v[0], v[1]);
            ok(f != null, "found: " + v[0]);
            if (f == null) continue;
            for (String x : VerbGap.choices(v[0], f, de(v[1]), new Random(3)))
                eq(x.equals(f) ? R : W, ck(v[1], f, x.replace(VerbGap.SEP, " ")), v[1] + ": typed choice " + x);
            for (String bad : VerbGap.wrongParticiples(de(v[1]))) {
                String[] p = VerbGap.split(f);
                String typed = p[0].equalsIgnoreCase(VerbGap.participle(de(v[1]))) ? bad + " " + p[1] : p[0] + " " + bad;
                if (VerbGap.participle(de(v[1])) != null && f.toLowerCase().contains(VerbGap.participle(de(v[1]))))
                    eq(W, ck(v[1], f, typed), v[1] + ": a wrong participle typed " + typed);
            }
        }
    }

    /** Where a clause ends: zu with an infinitive, a number's dot, denn in a question, two nouns joined. */
    static void clauses() {
        // zu and the infinitive written like the participle: not a Perfekt
        for (String v : new String[]{"bekommen", "vergessen", "erhalten", "behalten", "verlassen", "gefallen"})
            eq(null, form("Ich habe noch viel zu " + VerbGap.participle(de(v)) + ".", v), v + ": habe … zu + infinitive");
        eq(null, form("Er ist nicht leicht zu vergessen.", "vergessen"), "ist … zu vergessen");
        eq(null, form("Sie hat nichts zu verlassen, weil sie zu Hause ist.", "verlassen"), "hat … zu verlassen");
        eq("habe … bekommen", form("Ich habe einen Brief bekommen.", "bekommen"), "the Perfekt still found");
        eq("habe … vergessen", form("Ich habe deinen Namen vergessen.", "vergessen"), "vergessen: the Perfekt");
        eq("vergessen … habe", form("Es tut mir leid, dass ich es vergessen habe.", "vergessen"), "subordinate: still found");
        // a number's dot is no clause's end
        eq("stehe … auf", form("Ich stehe am 3. Mai früh auf.", "aufstehen"), "am 3. Mai");
        eq("bin … umgezogen", form("Ich bin am 15. März umgezogen.", "umziehen"), "am 15. März");
        eq(null, form("Er hat ein Auto seit 2020. Gekauft hat er nichts.", "kaufen"), "a year's dot still ends the sentence");
        eq("hat … gekauft", form("Er hat am 1. Mai ein Auto gekauft.", "kaufen"), "am 1. Mai in a Perfekt");
        // denn in a question
        eq("bist … gewesen", form("Wo bist du denn gewesen?", "sein"), "denn in a question");
        eq("ist … gekommen", form("Er ist nicht gekommen denn er war krank.", "kommen"), "denn without a comma joins two clauses");
        eq("Hast … gegessen", form("Hast du denn schon gegessen?", "essen"), "denn in a yes/no question");
        eq("bist … gekommen", form("Am 3. Mai bist du denn gekommen?", "kommen"), "a question after an ordinal's dot");
        eq("hast … gemacht", form("Was hast du denn gemacht!?", "machen"), "denn in a question ending !?");
        eq("habe … vermisst", form("Ich habe ihn mehr denn je vermisst.", "vermissen"), "mehr denn je: than, no new clause");
        eq("ist … gekommen", form("Er ist denn doch gekommen.", "kommen"), "denn doch: a particle");
        eq("bist … gewesen", form("Wo bist du denn gewesen", "sein"), "a question without its ?: denn before no subject");
        eq("ist … gekommen", form("Er ist nicht gekommen denn er war krank", "kommen"), "no end sign: denn before a subject");
        eq("hast … gemacht", form("Was hast du denn gemacht?", "machen"), "denn: hast … gemacht");
        eq("Rufst … an", form("Rufst du denn morgen an?", "anrufen"), "denn: a split verb");
        eq(null, form("Ich habe Hunger, denn ich habe nicht gegessen und gekauft.", "kaufen"), "denn after a comma: still a new clause");
        eq("habe … gegessen", form("Ich bleibe hier, denn ich habe schon gegessen.", "essen"), "denn after a comma");
        // und / oder between two nouns before the clause's last word
        eq("habe … gekauft", form("Ich habe Brot und Milch gekauft.", "kaufen"), "Brot und Milch gekauft");
        eq("kaufe … ein", form("Ich kaufe Brot und Milch ein.", "einkaufen"), "Brot und Milch ein");
        eq("Hast … getrunken", form("Hast du Tee oder Kaffee getrunken?", "trinken"), "Tee oder Kaffee getrunken");
        eq(null, form("Ich habe gegessen und getrunken.", "trinken"), "still: a shared helping verb not taken");
        eq(null, form("Ich stehe im Garten und Maria räumt auf.", "aufstehen"), "und before a clause: still a new clause");
        eq("räumt … auf", form("Ich habe Zeit und Maria räumt auf.", "aufräumen"), "the second clause's own verb");
        eq(null, form("Ich stehe im Garten und Sie auf.", "aufstehen"), "Sie is no noun");
        eq(null, form("Ich habe Zeit und Anna studiert.", "studieren"), "und before a name and its verb: two clauses");
        eq(null, form("Ich habe Hunger und Tom bezahlt.", "bezahlen"), "und before a name and its verb: bezahlt");
        // the other helping verb is not offered where it may be right
        for (String[] v : new String[][]{{"Er ist schnell gelaufen.", "laufen", "hat … gelaufen"}, {"Ich bin ihm gefolgt.", "folgen", "habe … gefolgt"}}) {
            List<String> ch = VerbGap.choices(v[0], form(v[0], v[1]), de(v[1]), new Random(1));
            oneRight(ch, form(v[0], v[1]), v[1], v[1]);
            ok(!ch.contains(v[2]), v[1] + ": no " + v[2] + " " + ch);
        }
        List<String> go = VerbGap.choices("Gestern bin ich ins Kino gegangen.", "bin … gegangen", de("gehen"), new Random(1));
        ok(go.contains("habe … gegangen"), "gehen: habe still offered " + go);
    }
}
