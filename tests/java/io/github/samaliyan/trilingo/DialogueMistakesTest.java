package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Mistakes of a conversation line said badly ({@link SkillNotes#spoken}, {@link SkillNotes#number}): the words
 * the recogniser missed join "My mistakes" as speaking mistakes, but not names (Dr. Berg, Sara Amiri), numbers
 * (neun, 12) or small words (doch); the words that are left are noted on course words as Shadowing notes them.
 */
public final class DialogueMistakesTest {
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
        candidates();
        withData();
        System.out.println("DialogueMistakesTest: " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void candidates() {
        // a name after a title, also when the dictionary has it as a word (der Berg)
        eq(Arrays.asList("Praxis"), SkillNotes.spoken("Praxis Dr. Berg, guten Tag.", "Dr Berg's practice, hello.",
                Arrays.asList("Praxis", "Berg")), "Dr. Berg is a name");
        eq(Arrays.asList("practice"), SkillNotes.spoken("Dr Berg's practice, hello.", "Praxis Dr. Berg, guten Tag.",
                Arrays.asList("Berg's", "practice")), "Dr Berg's is a name");
        // a capitalised word the translation has as it is
        eq(Arrays.asList("Name"), SkillNotes.spoken("Ja, mein Name ist Amiri, Sara Amiri.",
                "Yes, my name is Amiri, Sara Amiri.", Arrays.asList("Name", "Amiri", "Sara")), "Sara Amiri are names");
        // a German noun that is an English word, but written small there, is no name
        eq(Arrays.asList("Hotel"), SkillNotes.spoken("Das Hotel ist schön.", "The hotel is nice.",
                Arrays.asList("Hotel")), "a noun the translation writes small");
        // numbers in digits, small words, words under three letters
        eq(Arrays.asList("Termin"), SkillNotes.spoken("Doch, um 12 ist ein Termin frei.", "Yes, there's a slot at 12.",
                Arrays.asList("Doch", "12", "um", "Termin")), "no digits, small words or short words");
        eq(Collections.emptyList(), SkillNotes.spoken("Ja.", "Yes.", Collections.emptyList()), "nothing missed");
        eq(Collections.emptyList(), SkillNotes.spoken(null, null, Arrays.asList("Haus")), "no line");
        eq(Arrays.asList("Haus"), SkillNotes.spoken("Das Haus.", null, Arrays.asList("Haus")), "no translation");
    }

    static void withData() throws IOException {
        Dict de = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        ok(SkillNotes.number(SkillNotes.entry(de, "neun", null)), "neun is a number");
        ok(!SkillNotes.number(SkillNotes.entry(de, "Fieber", null)), "Fieber is no number");
        // a line of the conversations, said badly: what is noted
        String line = "Können Sie morgen früh um neun Uhr kommen?";
        List<String> words = SkillNotes.spoken(line, "Can you come tomorrow morning at nine?",
                Arrays.asList("morgen", "neun", "Uhr"));
        Course c = new Course(null);
        List<String> notedWords = new ArrayList<>();
        for (String w : words) {
            Dict.Entry e = SkillNotes.entry(de, w, null);
            if (e == null || SkillNotes.number(e)) continue;
            Course.WordState s = SkillNotes.note(c, Lang.DE, de, nouns, e, null, Course.SPEAKING, 1000L, false);
            if (s != null) notedWords.add(s.display);
        }
        ok(notedWords.contains("die Uhr"), "die Uhr noted with its article: " + notedWords);
        ok(!notedWords.toString().contains("neun"), "the number is not noted: " + notedWords);
        ok(!c.weak(Lang.DE).isEmpty(), "the words are weak words (My mistakes)");
        for (Course.WordState s : c.weak(Lang.DE)) eq(1, s.mistakes[Course.SPEAKING], "a speaking mistake: " + s.display);
    }
}
