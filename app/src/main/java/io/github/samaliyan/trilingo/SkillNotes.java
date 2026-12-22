package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Mistakes made outside Learn that belong in "My mistakes" and the course's practice of weak words: a word the
 * recogniser did not understand in Shadowing or in a line of a conversation (a speaking mistake), a word written
 * wrong in "Listen and write" (a spelling mistake). The word is found in the dictionary (also from a form: gehst → gehen), must have a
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
     * null when the word could not be noted. {@code saved}: one of the learner's saved words. The caller saves the course.
     */
    static Course.WordState note(Course course, Lang l, Dict d, Nouns nouns, Dict.Entry e, String back, int skill, long now, boolean saved) {
        if (course == null || e == null) return null;
        String word = e.word;
        Nouns.Info n = l == Lang.DE && nouns != null && Character.isUpperCase(word.charAt(0)) ? nouns.exact(word) : null;
        boolean noun = n != null && n.genders.size() == 1;
        String display = noun ? n.articles() + " " + n.afterArticle(n.noun) : word;
        boolean verb = !noun && "verb".equals(Course.firstPos(e)) && Character.isLowerCase(word.charAt(0))
                && Conjugation.of(l, word.toLowerCase(Locale.ROOT)) != null;
        String b = back != null && !back.trim().isEmpty() ? back : d == null ? "" : d.summary(word);
        // a word not met in Learn yet is only borrowed: Learn still introduces it in its unit (a saved one is practised
        // there as such already)
        Course.WordState s = saved ? course.adopt(course.candidate(l, word, display, b, noun, verb))
                : course.visitor(l, new Course.Entry(word, display, b, noun, verb));
        Course.Exercise ex = new Course.Exercise(kindOf(skill), s, new ArrayList<>(), "", "", "", false);
        course.answer(ex, WordQuiz.WRONG, false, now);
        return s;
    }

    /** A number word (neun, thirteen): said wrong, it is no word to practise as a mistake of the line. */
    static boolean number(Dict.Entry e) {
        String p = Course.firstPos(e);
        return p.equals("number") || p.equals("numeral");
    }

    /** Titles before a name (Frau Berg, Dr. Berg, Mr Smith): the word after one is a name. */
    private static final Set<String> TITLES = new java.util.HashSet<>(java.util.Arrays.asList(
            "herr", "herrn", "frau", "dr", "doktor", "prof", "mr", "mrs", "ms", "miss", "sir"));

    /**
     * Small words that say little on their own (particles and the commonest little adverbs): a missed "doch"
     * is a recogniser's slip more often than a word not known, and no word to practise.
     */
    private static final Set<String> SMALL = new java.util.HashSet<>(java.util.Arrays.asList(
            "auch", "noch", "schon", "denn", "doch", "mal", "eben", "halt", "nur", "sehr", "nicht", "also", "etwa",
            "wohl", "gar", "bitte", "danke", "nein", "okay",
            "just", "very", "not", "yes", "yeah", "too", "well", "still", "please", "really", "thanks", "sure"));

    /**
     * The words a conversation line was missed by that may be noted as speaking mistakes, in order: no names
     * (a word after a title, as Dr. Berg; a capitalised word the line's translation has as it is, as Sara or
     * Amiri), no numbers, no small words, nothing under three letters. {@code missed}: the line's words the
     * recogniser did not understand; {@code translation}: the line in the other language (may be null). The
     * dictionary decides afterwards which of them are words to practise ({@link #entry}).
     */
    static List<String> spoken(String line, String translation, List<String> missed) {
        List<String> out = new ArrayList<>();
        if (line == null || missed == null || missed.isEmpty()) return out;
        Set<String> names = new java.util.HashSet<>();
        Set<String> other = new java.util.HashSet<>();
        if (translation != null) {
            java.util.regex.Matcher m = Shadowing.MARKED_WORD.matcher(translation);
            while (m.find()) other.add(possessive(m.group()));
        }
        java.util.regex.Matcher m = Shadowing.MARKED_WORD.matcher(line);
        String before = "";
        while (m.find()) {
            String w = m.group();
            String bare = possessive(w);
            boolean capital = Character.isUpperCase(w.charAt(0)) && !w.equals("I");
            if (TITLES.contains(before.toLowerCase(Locale.ROOT)) || capital && other.contains(bare)) names.add(w);
            before = w;
        }
        for (String w : missed) {
            if (w == null || w.length() < 3 || names.contains(w)) continue;
            if (SMALL.contains(w.toLowerCase(Locale.ROOT))) continue;
            boolean digit = false;
            for (int i = 0; i < w.length(); i++) digit |= Character.isDigit(w.charAt(i));
            if (!digit) out.add(w);
        }
        return out;
    }

    /** A word without an English possessive 's (Berg's: Berg). */
    private static String possessive(String w) {
        return w.endsWith("'s") || w.endsWith("’s") ? w.substring(0, w.length() - 2) : w;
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
