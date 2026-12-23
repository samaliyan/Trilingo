package io.github.samaliyan.trilingo;

import java.util.List;

/**
 * The question the daily reminder asks from a word due for review ("Was heißt «خانه» auf Deutsch?"): one due
 * card of the language being learned with a meaning to ask from (its Persian line when it has one), a
 * different one each day. Pure Java.
 */
final class ReminderQuestion {
    final Notebook.Card card;
    /** What is asked: the card's meaning, one line. */
    final String meaning;

    private ReminderQuestion(Notebook.Card card, String meaning) {
        this.card = card;
        this.meaning = meaning;
    }

    /** Longest meaning asked (a long one does not fit a notification line). */
    static final int MAX = 40;

    /** The question for {@code day} from the cards {@code due}, or null when none of {@code lang} has a short meaning. */
    static ReminderQuestion pick(List<Notebook.Card> due, Lang lang, long day) {
        if (due == null || lang == null) return null;
        java.util.List<ReminderQuestion> all = new java.util.ArrayList<>();
        for (Notebook.Card c : due) {
            if (c.lang != lang || c.word == null || c.word.isEmpty()) continue;
            String m = WordQuiz.shown(Notebook.asked(c));
            // the meaning's first sense only ("خانه، منزل" → "خانه")
            for (char sep : new char[]{'\u060C', ',', '·', ';'}) {
                int cut = m.indexOf(sep);
                if (cut > 0) m = m.substring(0, cut);
            }
            m = Text.clean(m);
            // a meaning that gives the word away (a cognate written the same) is no question
            if (m.isEmpty() || m.length() > MAX || m.equalsIgnoreCase(Text.clean(c.word))) continue;
            all.add(new ReminderQuestion(c, m));
        }
        if (all.isEmpty()) return null;
        return all.get((int) Math.floorMod(day * 31L, (long) all.size()));
    }
}
