package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Two mistakes learners of English make that LanguageTool lets pass: the present perfect with a finished time
 * (I have seen him yesterday → I saw him yesterday) and a plural noun without -s taken as singular (People is →
 * People are). Pure Java (tested).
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
        List<LearnerCheck.Tok> toks = tokens(s);
        // People is → People are
        for (int i = 0; i + 1 < toks.size(); i++) {
            LearnerCheck.Tok n = toks.get(i), v = toks.get(i + 1);
            if (!PLURALS.contains(n.low) || i > 0 && toks.get(i - 1).low.matches("a|an|one|every|each")) continue;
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
            perfect(s.substring(from, to), from, out);
            from = to;
        }
        return out;
    }

    /** Words that start another clause, with its own verb. */
    private static final Set<String> CLAUSE_WORDS = LearnerCheck.set("that", "what", "where", "when", "who", "whom",
            "which", "whose", "why", "how", "if", "whether", "because", "but", "and", "while", "although", "since");

    /** A word that starts another clause stands in toks[from, to). */
    private static boolean clauseBetween(List<LearnerCheck.Tok> toks, int from, int to) {
        for (int k = from; k < to && k < toks.size(); k++) if (CLAUSE_WORDS.contains(toks.get(k).low)) return true;
        return false;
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
            if (finished) {
                lastAt = i;
                if (i <= 1) opening = true;
            }
        }
        if (lastAt >= 0 && !sentence.toLowerCase(Locale.ROOT).matches("(?s).*\\b(since|for|ever|never|already|yet|just)\\b.*")) {
            for (int i = 0; i + 1 < toks.size(); i++) {
                LearnerCheck.Tok h = toks.get(i);
                if (!h.low.matches("have|has|'ve|'s")) continue;
                // the time after the verb (I have seen him yesterday) or opening the sentence; a time before the
                // verb further in is another verb's (The phone I bought last week has stopped working)
                if (i > lastAt && !opening) break;
                // a clause between the verb and the time has its own verb (He has told me that he saw her last
                // week; I have forgotten what I did last weekend): the time is that one's
                if (i < lastAt && clauseBetween(toks, i + 1, lastAt)) break;
                int j = i + 1;
                if (j < toks.size() && toks.get(j).low.matches("not")) continue;
                LearnerCheck.Tok p = toks.get(j);
                String base = EnglishVerbs.lemma(p.low);
                if (base == null || !p.low.equals(EnglishVerbs.participle(base))) continue;
                // the time must be in the same clause as the verb (I have seen him yesterday; not "…, but yesterday")
                String past = EnglishVerbs.past(base);
                // be: "were" after we, you, they (We have been there last year: were, not was)
                if (base.equals("be") && i > 0 && toks.get(i - 1).low.matches("we|you|they")) past = "were";
                out.add(LearnerCheck.issue(h, p, past, "EN_PAST_TIME",
                        "With a finished time (yesterday, last week, … ago) use the simple past: „" + past + "“.",
                        "وقتی زمان گذشته مشخص است (yesterday، last week، … ago)، گذشته‌ی ساده به کار می‌بریم، نه حال کامل: «" + past + "»."));
                break;
            }
        }
    }

    private static List<LearnerCheck.Tok> tokens(String s) {
        List<LearnerCheck.Tok> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[A-Za-z']+").matcher(s);
        while (m.find()) out.add(new LearnerCheck.Tok(m.group(), m.start()));
        return out;
    }
}
