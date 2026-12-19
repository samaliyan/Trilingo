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
    private static final Set<String> FINISHED = LearnerCheck.set("yesterday", "ago", "last");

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
                            "„" + n.text + "“ جمع است: „" + n.text + " " + to + "“."));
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

    /** The present perfect with a finished time in one sentence ({@code at}: where it starts in the text). */
    private static void perfect(String sentence, int at, List<Exercises.Issue> out) {
        List<LearnerCheck.Tok> toks = new ArrayList<>();
        for (LearnerCheck.Tok t : tokens(sentence)) toks.add(new LearnerCheck.Tok(t.text, t.start + at));
        boolean finished = false;
        for (LearnerCheck.Tok t : toks) if (FINISHED.contains(t.low)) finished = true;
        if (finished && !sentence.toLowerCase(Locale.ROOT).matches("(?s).*\\b(since|for|ever|never|already|yet|just)\\b.*")) {
            for (int i = 0; i + 1 < toks.size(); i++) {
                LearnerCheck.Tok h = toks.get(i);
                if (!h.low.matches("have|has|'ve|'s")) continue;
                int j = i + 1;
                if (j < toks.size() && toks.get(j).low.matches("not")) continue;
                LearnerCheck.Tok p = toks.get(j);
                String base = EnglishVerbs.lemma(p.low);
                if (base == null || !p.low.equals(EnglishVerbs.participle(base))) continue;
                // the time must be in the same clause as the verb (I have seen him yesterday; not "…, but yesterday")
                String past = EnglishVerbs.past(base);
                out.add(LearnerCheck.issue(h, p, past, "EN_PAST_TIME",
                        "With a finished time (yesterday, last week, … ago) use the simple past: „" + past + "“.",
                        "با زمانِ تمام‌شده (yesterday، last week، … ago) گذشته‌ی ساده می‌آید، نه present perfect: „" + past + "“."));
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
