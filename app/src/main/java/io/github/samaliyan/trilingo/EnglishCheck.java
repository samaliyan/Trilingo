package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Mistakes learners of English make that LanguageTool lets pass: the present perfect with a finished time (I have
 * seen him yesterday → I saw him yesterday) and a plural noun without -s taken as singular (People is → People are);
 * more patterns are in {@link EnglishSlips}. Pure Java (tested).
 */
final class EnglishCheck {
    private EnglishCheck() { }

    /** Nouns that are plural without -s. */
    private static final Set<String> PLURALS = LearnerCheck.set("people", "children", "police", "men", "women", "feet", "teeth",
            "mice", "cattle", "geese");
    private static final String[][] SINGULAR_PLURAL = {{"is", "are"}, {"was", "were"}, {"has", "have"}, {"does", "do"}, {"doesn't", "don't"},
            {"isn't", "aren't"}, {"wasn't", "weren't"}, {"hasn't", "haven't"}};
    /** Words that name a finished time. */
    private static final Set<String> FINISHED = LearnerCheck.set("yesterday", "ago");
    /**
     * The times "last" makes a finished time of (last week, last Monday). Not "last" alone: the last book I have
     * read, At last, Last but not least.
     */
    private static final Set<String> LAST_TIMES = LearnerCheck.set("week", "month", "year", "night", "weekend", "summer",
            "winter", "spring", "autumn", "fall", "evening", "morning", "afternoon", "monday", "tuesday", "wednesday",
            "thursday", "friday", "saturday", "sunday", "january", "february", "march", "april", "may", "june", "july",
            "august", "september", "october", "november", "december", "christmas", "semester", "term", "holiday",
            "holidays", "vacation", "easter", "birthday", "trip", "season", "decade", "century");     // not "time": "what happened last time" is often another clause's
    /**
     * Of those, the ones that after "her" are surely a time, not what she owns, when the sentence ends right after
     * them (I have seen her last week.): She has enjoyed her last holiday is her holiday.
     */
    private static final Set<String> HER_TIMES = LearnerCheck.set("week", "month", "year", "night", "weekend", "summer",
            "winter", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday");

    static List<Exercises.Issue> check(String s) {
        List<Exercises.Issue> out = new ArrayList<>();
        s = s.replace('’', '\'');                                  // the keyboard's apostrophe: haven’t
        List<LearnerCheck.Tok> toks = tokens(s);
        // People is → People are
        for (int i = 0; i + 1 < toks.size(); i++) {
            LearnerCheck.Tok n = toks.get(i), v = toks.get(i + 1);
            boolean friends = n.low.matches(OWN_PLURALS) && i > 0 && toks.get(i - 1).low.matches("my|his|her|our|your|their|these|those");
            if (!PLURALS.contains(n.low) && !friends || !subject(s, toks, i)) continue;
            // People is plural: about the word
            if (i + 2 < toks.size() && toks.get(i + 2).low.matches("plural|singular|already|a|an|the")) continue;
            for (String[] sp : SINGULAR_PLURAL)
                if (v.low.equals(sp[0])) {
                    String to = sp[1];
                    out.add(LearnerCheck.issue(v, v, to, "EN_PLURAL_SUBJECT",
                            "„" + n.text + "“ is plural: „" + n.text + " " + to + "“.",
                            "کلمه‌ی «" + n.text + "» جمع است: «" + n.text + " " + to + "»."));
                }
        }
        // I have seen him yesterday → I saw him yesterday; sentence by sentence (in a longer text, "last year"
        // in one sentence says nothing of the tense of the next)
        java.util.regex.Matcher ends = java.util.regex.Pattern.compile("(?<!\\b(?:Dr|Mr|Mrs|Ms|St|Prof|Jr|Sr|vs|etc|e\\.g|i\\.e))[.!?]+(?=\\s|$)|\\n").matcher(s);
        int from = 0;
        while (from < s.length()) {
            int to = ends.find() ? ends.end() : s.length();
            String one = s.substring(from, to);
            perfect(one, from, out);
            EnglishSlips.check(one, from, one.trim().equals(s.trim()), out);
            from = to;
        }
        // one mistake for a word: the first rule's
        List<Exercises.Issue> kept = new ArrayList<>();
        for (Exercises.Issue i : out) {
            boolean clash = false;
            for (Exercises.Issue k : kept) clash |= LearnerCheck.overlaps(i, k);
            if (!clash) kept.add(i);
        }
        java.util.Collections.sort(kept, (a, b) -> Integer.compare(a.offset, b.offset));
        return kept;
    }

    private static final String OWN_PLURALS = "friends|parents|brothers|sisters|books|shoes|clothes|colleagues|sons|daughters|cousins|teachers|students|classes|problems";

    /**
     * Whether the noun is the first of its clause, only its article and adjectives before it: in "the number of people
     * is", "Helping people is my job", "One of the children is" the verb belongs to another word.
     */
    private static boolean subject(String s, List<LearnerCheck.Tok> toks, int i) {
        int k = i - 1;
        while (k >= 0 && adjacent(s, toks, k) && toks.get(k).low.matches("the|these|those|some|many|most|all|my|your|his|her|our|their|young|old|other|two|three|few"
                + "|rich|poor|good|nice|german|english|iranian|local|little|small|both")) k--;
        if (k < 0 || !adjacent(s, toks, k)) return true;
        return toks.get(k).low.matches("because|when|if|think|but|where") && !(k > 0 && toks.get(k - 1).low.equals("but"));
    }

    /** Whether only a space stands between toks[k] and the next word. */
    private static boolean adjacent(String s, List<LearnerCheck.Tok> toks, int k) {
        return k + 1 < toks.size() && s.substring(toks.get(k).end, toks.get(k + 1).start).trim().isEmpty();
    }

    /** Words that start another clause, with its own verb. */
    private static final Set<String> CLAUSE_WORDS = LearnerCheck.set("that", "what", "where", "when", "who", "whom",
            "which", "whose", "why", "how", "if", "whether", "because", "but", "and", "while", "although", "since");

    /** A word that starts another clause stands in toks[from, to). */
    private static boolean clauseBetween(List<LearnerCheck.Tok> toks, int from, int to) {
        for (int k = from; k < to && k < toks.size(); k++) if (CLAUSE_WORDS.contains(toks.get(k).low)) return true;
        return false;
    }

    /** Whether a verb of its own stands in toks[from, to): the homework he got, the café we visited, the email you sent. */
    private static boolean otherVerb(List<LearnerCheck.Tok> toks, int from, int to) {
        for (int k = from; k < to; k++) {
            String x = toks.get(k).low;
            if (x.matches("i|he|she|we|they|was|were|had|did")) return true;
            String l = EnglishVerbs.irregularPast(x);
            if (l == null) l = x.endsWith("ed") ? EnglishVerbs.lemma(x) : null;
            if (l != null && !l.equals(x) && !x.matches("left|felt|found|married")) return true;
            if (x.matches("you|it") && k + 1 < to && (EnglishVerbs.irregularPast(toks.get(k + 1).low) != null || toks.get(k + 1).low.endsWith("ed"))) return true;
        }
        return false;
    }

    /**
     * Whether the time belongs to a noun before it, not to the verb: the bread from yesterday, after the accident last
     * month, the news of two days ago.
     */
    private static boolean inPhrase(List<LearnerCheck.Tok> toks, int at) {
        int k = at - 1;
        while (toks.get(at).low.equals("ago") && k >= 0 && toks.get(k).low.matches("years?|months?|weeks?|days?|hours?|minutes?|long|an?|one|two|three|four|five|six|seven|eight|nine|ten|few|some|many|so")) k--;
        if (k >= 0 && toks.get(k).low.matches("from|of|after|before|until|till|like|than|about|since|by|between")) return true;
        for (k = at - 1; k > 0 && k >= at - 6; k--) if (toks.get(k).low.matches("after|before|since|until|following|during")) return true;
        // She has recovered from the operation last month
        return at > 2 && toks.get(at - 3).low.equals("from") && toks.get(at - 1).low.matches("operation|surgery|accident|illness|injury|attack|shock|fire|flood|storm|party|meeting|wedding|funeral|match|game|exam");
    }

    /** The present perfect with a finished time in one sentence ({@code at}: where it starts in the text). */
    private static void perfect(String sentence, int at, List<Exercises.Issue> out) {
        List<LearnerCheck.Tok> toks = new ArrayList<>();
        for (LearnerCheck.Tok t : tokens(sentence)) toks.add(new LearnerCheck.Tok(t.text, t.start + at));
        // where the last finished time is, and whether one opens the sentence (Yesterday I have …, Last week we …)
        int lastAt = -1;
        boolean opening = false;
        for (int i = 0; i < toks.size(); i++) {
            LearnerCheck.Tok t = toks.get(i);
            boolean finished = false;
            if (FINISHED.contains(t.low)) finished = true;
            // last week, but not "the last week" (in the last week I have …: up to now), "my last trip", "about
            // last week", "compared to last time"; "her last week" only as an object and a time at the end (I have
            // seen her last week.)
            if (t.low.equals("last") && i + 1 < toks.size() && LAST_TIMES.contains(toks.get(i + 1).low)) {
                String before = i == 0 ? "" : toks.get(i - 1).low;
                if (!before.matches("the|this|that|my|our|his|her|their|your|its|about|of|from|until|till|to|than"
                        + "|like|unlike|before|after|over|with")) finished = true;
                else if (before.equals("her") && HER_TIMES.contains(toks.get(i + 1).low) && i + 2 == toks.size()
                        && sentence.substring(toks.get(i + 1).end - at).trim().matches("[.!?]*")) finished = true;
            }
            if (finished && inPhrase(toks, i)) finished = false;
            if (finished) {
                lastAt = i;
                if (i <= 1) opening = true;
            }
        }
        // I have met him in 2015: a year that is over, right after the verb and its pronoun (not: read about the war in 1980)
        for (int i = 0; lastAt < 0 && i < toks.size() - 1; i++) {
            LearnerCheck.Tok t = toks.get(i + 1);
            if (!t.low.equals("in") || !sentence.substring(t.end - at).matches("(?s)\\s+(19|20)[0-9]{2}\\s*[.!?]*\\s*") || !EnglishSlips.yearOver(sentence.substring(t.end - at).replaceAll("[^0-9]", ""))) continue;
            String b = EnglishVerbs.lemma(toks.get(i).low);
            if (toks.get(i).low.matches("him|her|it|them|here|there|you|me|us") || b != null && toks.get(i).low.equals(EnglishVerbs.participle(b))) lastAt = i + 1;
        }
        // When I was a child, I have lived in Shiraz: over too
        if (lastAt < 0 && sentence.trim().matches("(?s)When (I|he|she|we|they) (was|were) [a-z ]+, (I|he|she|we|they) (have|has) .*")) {
            lastAt = 2;
            opening = true;
        }
        if (lastAt >= 0 && !sentence.toLowerCase(Locale.ROOT).matches("(?s).*\\b(since|for|ever|never|already|yet|just)\\b.*")) {
            for (int i = 0; i + 1 < toks.size(); i++) {
                LearnerCheck.Tok h = toks.get(i);
                if (!h.low.matches("have|has|haven't|hasn't|'ve|'s")) continue;
                // the time after the verb (I have seen him yesterday) or opening the sentence; a time before the
                // verb further in is another verb's (The phone I bought last week has stopped working)
                if (i > lastAt && !opening) break;
                if (i == lastAt + (toks.get(lastAt).low.equals("last") ? 2 : 1)) break;          // Last year has been good
                // a clause between the verb and the time has its own verb (He has told me that he saw her last
                // week; I have forgotten what I did last weekend): the time is that one's
                if (i < lastAt && clauseBetween(toks, i + 1, lastAt)) break;
                // should have called, must have rained, to have seen: no present perfect
                boolean modal = false;
                for (int k = Math.max(0, i - 3); k < i; k++)
                    modal |= toks.get(k).low.matches("should|could|would|must|may|might|can|to|will|shall|ought|cannot|[a-z]+n't|[a-z]+'ll|[a-z]+'d");
                if (modal) continue;
                int j = i + 1;
                // Have you seen him yesterday? → Did you see him yesterday?
                boolean asked = h.low.matches("have|has") && toks.get(j).low.matches("i|you|he|she|it|we|they") && (i == 0 || toks.get(i - 1).low.matches("when|where|what|why|how"));
                boolean not = h.low.endsWith("n't") || toks.get(j).low.equals("not");
                if (asked || toks.get(j).low.equals("not")) j++;
                if (j >= toks.size()) continue;
                LearnerCheck.Tok p = toks.get(j);
                String base = EnglishVerbs.lemma(p.low);
                if (base == null || !p.low.equals(EnglishVerbs.participle(base)) || h.low.equals("'s") && p.low.matches("born|closed|called|made|done|married")
                        && !(p.low.equals("called") && i > 0 && toks.get(i - 1).low.matches("he|she") && j + 1 < toks.size() && toks.get(j + 1).low.matches("me|you|him|her|us|them"))) continue;
                if (i < lastAt && otherVerb(toks, j + 1, lastAt)) break;
                // the time must be in the same clause as the verb (I have seen him yesterday; not "…, but yesterday")
                String past = EnglishVerbs.past(base), who = asked ? toks.get(j - 1).low : i > 0 ? toks.get(i - 1).low : "";
                // be: "were" after we, you, they (We have been there last year: were, not was)
                if (base.equals("be") && who.matches("we|you|they")) past = "were";
                if (asked || not) {
                    String did = asked ? base.equals("be") ? past + " " + toks.get(j - 1).text : "did " + toks.get(j - 1).text + " " + base
                            : base.equals("be") ? past + (h.low.endsWith("n't") ? "n't" : " not") : (h.low.endsWith("n't") ? "didn't " : "did not ") + base;
                    if (Character.isUpperCase(h.text.charAt(0))) did = Character.toUpperCase(did.charAt(0)) + did.substring(1);
                    out.add(LearnerCheck.issue(h, p, did, "EN_PAST_TIME",
                            "With a finished time (yesterday, last week, … ago) use the simple past: „" + did + "“.",
                            "وقتی زمان گذشته مشخص است (yesterday، last week، … ago)، گذشته‌ی ساده به کار می‌بریم، نه حال کامل: «" + did + "»."));
                    break;
                }
                // I've seen → I saw: the space the short form does not have
                if (h.text.startsWith("'")) past = " " + past;
                out.add(LearnerCheck.issue(h, p, past, "EN_PAST_TIME",
                        "With a finished time (yesterday, last week, … ago) use the simple past: „" + past + "“.",
                        "وقتی زمان گذشته مشخص است (yesterday، last week، … ago)، گذشته‌ی ساده به کار می‌بریم، نه حال کامل: «" + past + "»."));
                break;
            }
        }
    }

    private static List<LearnerCheck.Tok> tokens(String s) {
        List<LearnerCheck.Tok> out = new ArrayList<>();
        // I've, she's: two words, since the verb is the second; haven't, doesn't and people's stay one
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)'ve\\b|(?<=\\b(?:he|she|it))'s\\b|[a-z]+(?:'(?!ve\\b)(?<!\\b(?:he|she|it)')[a-z]+)*").matcher(s);
        while (m.find()) out.add(new LearnerCheck.Tok(m.group(), m.start()));
        return out;
    }
}
