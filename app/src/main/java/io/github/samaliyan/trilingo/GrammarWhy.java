package io.github.samaliyan.trilingo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The "why" of a grammar question, shown after a wrong answer in the explanation language: the reasons that
 * {@link Exercises} gives its "Which sentence is correct?" questions (a wrong article, with the case when the
 * right article is not the nominative one: vor der Arbeit, Dativ; the verb not in second
 * position, the verb not at the end after weil / dass …, the wrong verb form, an irregular verb made regular,
 * a / an, he / she / it + -s, to be) and the table line of a question from the lesson's table, each put in
 * Persian, English or German. The Persian follows the wording of the sentence check ({@link LearnerCheck}) for
 * the same rules. Questions whose {@link Exercises.Question#explain} is only the right sentence have no why.
 * Pure Java.
 */
final class GrammarWhy {
    private GrammarWhy() { }

    private static final String AFTER_CLAUSE = "Word order: after the clause the main clause begins with its verb";
    private static final Pattern CLAUSE_FIRST = Pattern.compile("((?:Wenn|Weil|Als|Ob|Dass|Obwohl|Nachdem|Bevor|Falls|Damit|Sobald|Solange|Während|Da|Seit|Seitdem) [^,]+,) (\\S+) .+");

    /** Whether the words {@code given} have the German clause in front right, and go on with another word than the verb (Wenn ich Zeit habe, ich rufe …). */
    private static boolean afterClause(String right, String given) {
        Matcher m = given == null ? null : CLAUSE_FIRST.matcher(right);
        if (m == null || !m.matches() || !given.regionMatches(true, 0, m.group(1), 0, m.group(1).length())) return false;
        String rest = given.substring(m.group(1).length()).trim();
        return !rest.isEmpty() && !rest.split(" ")[0].equalsIgnoreCase(m.group(2));
    }

    /** The prompt of Exercises' "find the mistake" questions (their explain is the reason). */
    static final String MISTAKE_PROMPT = "Which sentence is correct?";

    private static final Pattern PLURAL = Pattern.compile("Article: die (\\S.*) is plural");
    private static final Pattern ARTICLE = Pattern.compile("Article: (der|die|das) (\\S.*)");
    /** "Case: vor der Arbeit (Dativ) – die Arbeit is feminine", "Case: here der Kinder (Genitiv plural) – Kinder is plural". */
    private static final Pattern CASE = Pattern.compile("Case: (?:here )?(?:(\\S+) )?(der|die|das|den|dem|des|(?:[Ee]in|[Kk]ein|[Mm]ein|[Dd]ein|[Ss]ein|[Ii]hr|[Uu]nser|[Ee]ur)e[mnrs]) (\\S+)(?: \\(([^)]+)\\))? – "
            + "(?:(der|die|das) )?(\\S+) is (masculine|feminine|neuter|plural)");
    private static final String V2 = "Word order: in a main clause the verb is in second position";
    private static final Pattern FORM = Pattern.compile("Verb form: (\\S+) (\\S+)");
    /** "Form: gearbeitet = arbeiten, Partizip II", "Form: arbeitest = arbeiten, Präsens, du", "Form: went = go, past simple". */
    private static final Pattern TYPED = Pattern.compile("Form: (\\S+) = ([^,]+), ([^,]+)(?:, (.+))?");
    private static final Pattern LAST = Pattern.compile("Word order: after \"(\\S+)\" the verb goes to the end");
    private static final String A_AN = "a before a consonant sound, an before a vowel sound";
    private static final String THIRD = "he / she / it: the verb needs -s";
    private static final String BE = "to be: I am, you/we/they are, he/she/it is";
    private static final String BE_HE = "to be: he / she / it is";
    private static final Pattern IRREGULAR = Pattern.compile("Irregular verb: (\\S+) – (\\S+)");
    /** A table question's explain: "ich · Präsens = bin". */
    private static final Pattern TABLE = Pattern.compile("(.+?) · (.+?) = (.+)");

    /**
     * Why the right answer of {@code q} is right, in {@code in} (Persian, English or German); null when the
     * question has no reason to show (its explain only repeats the right answer).
     */
    static String of(Exercises.Question q, Lang in) {
        return of(q, null, in);
    }

    /**
     * {@link #of(Exercises.Question, Lang)} for the answer {@code given}: in a "Which sentence is correct?"
     * question, what is wrong with the sentence tapped ({@link Exercises.Question#reasons}), when it is known.
     */
    static String of(Exercises.Question q, String given, Lang in) {
        if (q != null && !q.rule.isEmpty()) return reason(q.rule, in);
        if (q != null && !q.why.isEmpty()) return q.why.get(in);
        if (q != null && q.type == Exercises.Question.ORDER && afterClause(q.explain, given)) return reason(AFTER_CLAUSE, in);
        if (q == null || q.type != Exercises.Question.CHOICE || q.explain.isEmpty()) return null;
        if (MISTAKE_PROMPT.equals(q.prompt)) {
            String own = given == null ? null : q.reason(q.options.indexOf(given));
            return reason(own != null ? own : q.explain, in);
        }
        Matcher t = TABLE.matcher(q.explain);
        if (t.matches()) return table(q.explain, in);
        return null;
    }

    /**
     * {@link #of(Exercises.Question, String, Lang)} when the answer given may not be known ({@code given} null,
     * e.g. a lesson continued later keeps only right / wrong): then null for a "Which sentence is correct?"
     * question whose wrong sentences have different reasons (the why of another sentence than the one tapped
     * would be shown).
     */
    static String ofAnswer(Exercises.Question q, String given, Lang in) {
        if (q != null && given == null && MISTAKE_PROMPT.equals(q.prompt)) {
            java.util.Set<String> differ = new java.util.HashSet<>();
            for (String r : q.reasons) if (r != null && !r.isEmpty()) differ.add(r);
            if (differ.size() > 1) return null;
        }
        return of(q, given, in);
    }

    /** A table question's line, introduced in {@code in}: "From the lesson's table: ich · Präsens = bin". */
    static String table(String line, Lang in) {
        switch (in) {
            case FA: return "در جدول درس آمده است: " + line;
            case DE: return "Laut Tabelle der Lektion: " + line;
            default: return "From the lesson's table: " + line;
        }
    }

    /**
     * One of Exercises' reasons in {@code in}; null for a reason it does not know (in English the reason as it
     * is, so that a new reason is still shown there).
     */
    static String reason(String why, Lang in) {
        if (why == null || why.trim().isEmpty()) return null;
        String w = why.trim();
        Matcher m;
        if ((m = PLURAL.matcher(w)).matches()) {
            String n = m.group(1);
            switch (in) {
                case FA: return "«" + n + "» اینجا جمع است و اسم جمع die می‌گیرد: die " + n + ".";
                case DE: return "„" + n + "“ ist hier Plural, der Artikel im Plural ist die: die " + n + ".";
                default: return "“" + n + "” is plural here, and the plural article is die: die " + n + ".";
            }
        }
        if ((m = ARTICLE.matcher(w)).matches()) {
            String art = m.group(1), n = m.group(2);
            switch (in) {
                // the learner is addressed as شما everywhere in the app
                case FA: return "«" + n + "» " + gender(art, in) + " است: " + art + " " + n
                        + ". هر اسم را با حرف تعریفش حفظ کنید.";
                case DE: return "„" + n + "“ ist " + gender(art, in) + ": " + art + " " + n + ".";
                default: return "“" + n + "” is " + gender(art, in) + ": " + art + " " + n + ". Learn every noun with its article.";
            }
        }
        if ((m = CASE.matcher(w)).matches()) return caseReason(m, in);
        if (w.equals(V2)) {
            // the second part of the sentence, not always the second word (an adverb or a longer subject first)
            switch (in) {
                case FA: return "در جمله‌ی اصلی، فعل صرف‌شده در جایگاه دوم می‌آید، نه مثل فارسی در آخر جمله. "
                        + "جایگاه دوم یعنی بخش دوم جمله، نه همیشه کلمه‌ی دوم: Heute gehe ich …، Der alte Mann geht …";
                case DE: return "Im Hauptsatz steht das konjugierte Verb an zweiter Stelle (der zweite Satzteil, nicht immer "
                        + "das zweite Wort): „Heute gehe ich …“, „Der alte Mann geht …“.";
                default: return "In a main clause the conjugated verb is the second part of the sentence (not always the "
                        + "second word): Heute gehe ich …, Der alte Mann geht …";
            }
        }
        if (w.equals(AFTER_CLAUSE)) {
            switch (in) {
                case FA: return "وقتی جمله‌ی وابسته اول می‌آید، جمله‌ی اصلی بعد از ویرگول با فعل شروع می‌شود: Wenn ich Zeit habe, komme ich.";
                case DE: return "Steht der Nebensatz vorn, beginnt der Hauptsatz nach dem Komma mit dem Verb: „Wenn ich Zeit habe, komme ich.“";
                default: return "When the subordinate clause comes first, the main clause begins with its verb after the comma: Wenn ich Zeit habe, komme ich.";
            }
        }
        if ((m = FORM.matcher(w)).matches()) {
            String who = m.group(1), form = m.group(2);
            switch (in) {
                case FA: return "با «" + who + "» شکل درست فعل «" + form + "» است.";
                case DE: return "Zu „" + who + "“ gehört die Form „" + form + "“.";
                default: return "With “" + who + "” the verb is “" + form + "”.";
            }
        }
        if ((m = TYPED.matcher(w)).matches()) return typed(m.group(1), m.group(2), m.group(3), m.group(4), in);
        if ((m = LAST.matcher(w)).matches()) {
            String conj = m.group(1);
            switch (in) {
                case FA: return "بعد از «" + conj + "» فعل صرف‌شده به آخر جمله‌ی وابسته می‌رود.";
                case DE: return "Nach „" + conj + "“ steht das konjugierte Verb am Ende des Nebensatzes.";
                default: return "After “" + conj + "” the conjugated verb goes to the end of that clause.";
            }
        }
        if (w.equals(A_AN)) {
            switch (in) {
                case FA: return "قبل از صدای صامت «a» و قبل از صدای مصوت «an» می‌آید. صدای اول کلمه مهم است، نه حرف اول آن.";
                case DE: return "„a“ steht vor einem Konsonantenlaut, „an“ vor einem Vokallaut: es zählt der Laut, nicht der Buchstabe.";
                default: return "Use “a” before a consonant sound and “an” before a vowel sound: the sound counts, not the letter.";
            }
        }
        if (w.equals(THIRD)) {
            switch (in) {
                case FA: return "در حال ساده، فعل بعد از he، she و it پسوند \u200E-s\u200E می‌گیرد.";
                case DE: return "Bei he / she / it bekommt das Verb im Present Simple ein -s.";
                default: return "With he / she / it the verb in the present simple takes -s.";
            }
        }
        if (w.equals(BE)) {
            switch (in) {
                case FA: return "فعل to be این‌طور صرف می‌شود: I am، you / we / they are، he / she / it is.";
                case DE: return "to be: I am, you / we / they are, he / she / it is.";
                default: return "to be: I am, you / we / they are, he / she / it is.";
            }
        }
        if (w.equals(BE_HE)) {
            switch (in) {
                case FA: return "بعد از he، she و it شکل درست فعل to be «is» است.";
                case DE: return "Bei he / she / it heißt to be „is“.";
                default: return "With he / she / it, to be is “is”.";
            }
        }
        if ((m = IRREGULAR.matcher(w)).matches()) {
            String v = m.group(1), past = m.group(2);
            switch (in) {
                case FA: return "«" + v + "» بی‌قاعده است و \u200E-ed\u200E نمی‌گیرد. گذشته‌ی آن «" + past + "» است.";
                case DE: return "„" + v + "“ ist unregelmäßig: die Vergangenheit ist „" + past + "“, nicht mit -ed.";
                default: return "“" + v + "” is irregular: its past is “" + past + "”, not -ed.";
            }
        }
        return in == Lang.EN ? w : null;
    }

    /**
     * A wrong article where the right one is not the nominative: the noun's gender (or plural) and the case the
     * sentence needs, with the form it needs there (vor der Arbeit), so the nominative is not taken for the fix.
     */
    private static String caseReason(Matcher m, Lang in) {
        String prep = m.group(1), art = m.group(2), n = m.group(3), kase = m.group(4), nom = m.group(5);
        String base = m.group(6);                         // des Tages: der Tag
        boolean plural = "plural".equals(m.group(7));
        String form = (prep == null ? "" : prep + " ") + art + " " + n;
        boolean article = art.matches("der|die|das|den|dem|des");
        String its = in == Lang.FA ? article ? "حرف تعریفش " : "شکل درست " : in == Lang.DE ? article ? "der Artikel ist " : "die Form ist "
                : article ? "the article is " : "the form is ", hier = in == Lang.DE ? its + "hier " : its, fa = article ? " می‌شود: " : " است: ";
        String k = kase == null ? null : kase.replace(" plural", "");
        if (plural) {
            switch (in) {
                case FA: return "«" + n + "» اینجا جمع است" + (k == null ? "" : prep != null ? " و بعد از «" + prep + "» حالت " + k.replace(" or ", " یا ") + " لازم است"
                        : " و در حالت " + k.replace(" or ", " یا ") + " قرار دارد") + ". پس " + its + art + fa + form + ".";
                case DE: return "„" + n + "“ ist hier Plural" + (prep != null ? "; nach „" + prep + "“ steht der " : " im ")
                        + (k == null ? "" : k.replace(" or ", " oder ")) + ", " + hier + art + ": " + form + ".";
                default: return "“" + n + "” is plural here" + (prep != null ? "; after “" + prep + "” it is in the " : ", in the ")
                        + (k == null ? "" : k) + ", so " + its + art + ": " + form + ".";
            }
        }
        String g = nom == null ? "" : gender(nom, in);
        String own = nom == null ? "" : " (" + nom + " " + base + ")";
        // these take both: in der Schule (Wo?), in die Schule (Wohin?); a verb or noun may ask for one (Angst vor + Dativ)
        boolean both = prep != null && ("Dativ".equals(k) || "Akkusativ".equals(k))
                && prep.toLowerCase(java.util.Locale.ROOT).matches("in|an|auf|hinter|neben|über|unter|vor|zwischen");
        switch (in) {
            case FA: return "«" + base + "» " + g + " است" + own + ". "
                    + (prep != null ? "بعد از «" + prep + "» " : "در این جمله ")
                    + (k == null ? "" : prep != null ? "حالت " + k.replace(" or ", " یا ") + " لازم است و "
                            : "در حالت " + k.replace(" or ", " یا ") + " قرار دارد و ")
                    + its + art + fa + form + "."
                    + (both ? " این حرف اضافه در جواب Wo? و Wann? با Dativ و در جواب Wohin? با Akkusativ می‌آید." : "");
            case DE: return "„" + base + "“ ist " + g + own + ", aber "
                    + (prep != null ? "nach „" + prep + "“ " : "hier ")
                    + (k == null ? "" : "steht " + (both ? "hier " : "") + "der " + k.replace(" or ", " oder ")
                            + (both ? " (Wo? und Wann?: Dativ, Wohin?: Akkusativ)" : "") + " und ")
                    + its + art + ": " + form + ".";
            default: return "“" + base + "” is " + g + own + ", but "
                    + (prep != null ? "after “" + prep + "” " : "here ")
                    + (k == null ? "" : "it is in the " + k
                            + (both ? " here (Wo? and Wann?: Dativ, Wohin?: Akkusativ)" : "") + ", so ")
                    + its + art + ": " + form + ".";
        }
    }

    /** Which form of its verb the right answer is: "«gearbeitet» شکل Partizip II فعل «arbeiten» است." */
    private static String typed(String form, String verb, String what, String who, Lang in) {
        if (what.equals("he / she / it")) switch (in) {
            case FA: return "«" + form + "» شکل فعل «" + verb + "» برای he، she و it در حال ساده است.";
            case DE: return "„" + form + "“ ist die Form von „" + verb + "“ für he / she / it im Present Simple.";
            default: return "“" + form + "” is the form of “" + verb + "” for he / she / it in the present simple.";
        }
        if (what.equals("plural")) switch (in) {
            case FA: return "جمع «" + verb + "» می‌شود «" + form + "».";
            case DE: return "„" + form + "“ ist der Plural von „" + verb + "“.";
            default: return "“" + form + "” is the plural of “" + verb + "”.";
        }
        if (what.equals("Imperativ")) switch (in) {
            case FA: return "«" + form + "» شکل امر مؤدبانه‌ی فعل «" + verb + "» است: فعل اول می‌آید و بلافاصله بعد از آن «Sie».";
            case DE: return "„" + form + "“ ist der Imperativ mit „Sie“ von „" + verb + "“: zuerst das Verb, gleich danach „Sie“.";
            default: return "“" + form + "” is the polite imperative of “" + verb + "”: the verb first, “Sie” right after it.";
        }
        if (what.startsWith("Konjunktiv")) switch (in) {
            case FA: return "«" + form + "» شکل " + what + " فعل «" + verb + "» است.";
            case DE: return "„" + form + "“ ist der " + what + " von „" + verb + "“.";
            default: return "“" + form + "” is the " + what + " of “" + verb + "”.";
        }
        String fa = what.equals("Partizip II") ? "Partizip II (اسم مفعول)" : what.equals("Präsens") ? "Präsens (زمان حال)"
                : what.equals("Präteritum") ? "Präteritum (گذشته‌ی ساده)" : what.equals("past simple") ? "گذشته‌ی ساده (past simple)"
                : "شکل سوم (past participle)";
        String person = who == null ? "" : who.replace("er/sie/es", "er / sie / es").replace("sie/Sie", "sie / Sie");
        switch (in) {
            case FA: return "«" + form + "» " + fa + " فعل «" + verb + "» است" + (person.isEmpty() ? "." : "؛ شکلی که با " + person + " می‌آید.");
            case DE: return "„" + form + "“ ist das " + what.replace("past simple", "Past Simple").replace("past participle", "Past Participle")
                    + " von „" + verb + "“" + (person.isEmpty() ? "." : " mit „" + person + "“.");
            default: return "“" + form + "” is the " + what + " of “" + verb + "”" + (person.isEmpty() ? "." : ", with “" + person + "”.");
        }
    }

    /** The gender a nominative article shows, in {@code in}. */
    private static String gender(String article, Lang in) {
        switch (article) {
            case "der": return in == Lang.FA ? "مذکر" : in == Lang.DE ? "maskulin" : "masculine";
            case "die": return in == Lang.FA ? "مؤنث" : in == Lang.DE ? "feminin" : "feminine";
            default: return in == Lang.FA ? "خنثی" : in == Lang.DE ? "neutral" : "neuter";
        }
    }
}
