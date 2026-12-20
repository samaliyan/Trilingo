package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Mistakes made outside Learn that belong in "My mistakes" and the course's practice of weak words: a word the
 * recogniser did not understand in Shadowing (a speaking mistake), a word written wrong in "Listen and write"
 * (a spelling mistake). The word is found in the dictionary (also from a form: gehst → gehen), must have a
 * meaning of its own and a Persian translation, and becomes a course word with one mistake of that kind, so
 * Learn practises it the way it went wrong (say it, write it). Pure Java.
 */
final class SkillNotes {
    private SkillNotes() {
    }

    /** Words noted from one sentence at most: a sentence badly said is not ten word mistakes. */
    static final int MAX_PER_SENTENCE = 3;

    /** The exercise kind that tests a skill (the course counts a mistake by the exercise it was made in). */
    static int kindOf(int skill) {
        switch (skill) {
            case Course.SPELLING: return Course.WRITE;
            case Course.SPEAKING: return Course.SAY;
            case Course.ARTICLE: return Course.ARTICLE_Q;
            default: return Course.CHOOSE_MEANING;
        }
    }

    /**
     * The dictionary's entry for a word of a sentence: the word itself, or one of its {@code bases} (may be
     * empty), the entry of that very word (not one found by a looser match; an English verb saved as "to go" is
     * the entry go), a content word with a Persian translation; null when there is none.
     */
    static Dict.Entry entry(Dict d, String word, Collection<String> bases) {
        if (d == null || word == null || word.length() < 3) return null;
        Set<String> tries = new LinkedHashSet<>();
        tries.add(word);
        if (bases != null) tries.addAll(bases);
        for (String t : tries) {
            if (t == null || t.isEmpty()) continue;
            Dict.Entry e = d.find(t);
            String own = t.toLowerCase(Locale.ROOT).startsWith("to ") ? t.substring(3).trim() : t;
            if (e == null || !e.word.equalsIgnoreCase(own) || !Course.content(e)) continue;
            String back = d.summary(e.word);
            if (WordQuiz.shown(back).isEmpty() || !Text.hasPersian(back)) continue;
            return e;
        }
        return null;
    }

    /**
     * Notes a mistake of {@code skill} ({@link Course#SPEAKING}, {@link Course#SPELLING}) on a word of the
     * dictionary: the course's own word when it has it, else a new course word (with its article when it is a
     * German noun). {@code back} is the translation to keep (null: the dictionary's). Returns the course word, or
     * null when the word could not be noted. The caller saves the course.
     */
    static Course.WordState note(Course course, Lang l, Dict d, Nouns nouns, Dict.Entry e, String back, int skill, long now) {
        if (course == null || e == null) return null;
        String word = e.word;
        Nouns.Info n = l == Lang.DE && nouns != null && Character.isUpperCase(word.charAt(0)) ? nouns.exact(word) : null;
        boolean noun = n != null && n.genders.size() == 1;
        String display = noun ? n.articles() + " " + n.noun : word;
        boolean verb = !noun && "verb".equals(Course.firstPos(e)) && Character.isLowerCase(word.charAt(0))
                && Conjugation.of(l, word.toLowerCase(Locale.ROOT)) != null;
        String b = back != null && !back.trim().isEmpty() ? back : d == null ? "" : d.summary(word);
        Course.WordState s = course.adopt(course.candidate(l, word, display, b, noun, verb));
        Course.Exercise ex = new Course.Exercise(kindOf(skill), s, new ArrayList<>(), "", "", "", false);
        course.answer(ex, WordQuiz.WRONG, false, now);
        return s;
    }

    /** At most {@code max} different words of {@code words}, in order, without case doubles. */
    static List<String> distinct(List<String> words, int max) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        if (words == null) return out;
        for (String w : words) {
            if (out.size() >= max) break;
            if (w != null && seen.add(w.toLowerCase(Locale.ROOT))) out.add(w);
        }
        return out;
    }
}
