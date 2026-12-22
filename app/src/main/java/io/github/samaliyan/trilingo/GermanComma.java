package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The comma learners of German leave out most: before weil, dass, wenn, ob …, before a question word that starts a
 * clause (Ich weiß nicht wo er wohnt), before a relative clause, after a clause that opens the sentence (Wenn es regnet
 * bleibe ich hier) and before um … zu. It is said where the sentence without it has no other reading: mostly because
 * two finite verbs stand in one clause. The clause is then split there, so that the other rules judge each part for
 * itself (Ich kann nicht kommen weil ich krank bin: bin is right). Pure Java (tested).
 */
final class GermanComma {
    private GermanComma() { }

    /** Words that always open a clause with its verb last. */
    private static final Set<String> SURE = LearnerCheck.set("weil", "dass", "obwohl", "wenn", "ob", "falls", "sobald", "nachdem", "bevor",
            "sofern", "sodass", "obgleich", "indem");
    /** Words with another use too (damit: with it; als Kind; während der Pause): only before a subject and a verb last. */
    private static final Set<String> MAYBE = LearnerCheck.set("damit", "als", "während", "bis", "seit", "seitdem", "solange", "ehe");
    /** Question words that open an indirect question. */
    private static final Set<String> ASKING = LearnerCheck.set("wo", "wann", "warum", "wieso", "weshalb", "wohin", "woher", "wie", "was", "wer",
            "wen", "wem", "welcher", "welche", "welches", "welchen", "welchem");
    /** Words the clause's opener belongs to, the comma before them if anywhere (auch wenn, kurz bevor, als ob, egal wo). */
    private static final Set<String> TOGETHER = LearnerCheck.set("als", "auch", "nur", "selbst", "immer", "erst", "besonders", "gerade", "außer",
            "egal", "zwar", "denn", "so", "ohne", "statt", "anstatt", "sogar", "allem", "wie", "je", "nachdem", "kaum", "bis", "noch", "kurz",
            "lange", "gleich", "direkt", "unmittelbar", "sofort", "schon", "eben", "bald", "genau", "ganz", "ungefähr", "fast", "einfach",
            "sowohl", "weder", "auf", "insofern", "insoweit", "vorausgesetzt", "angenommen", "umso", "tage", "tag", "jahre", "jahr", "wochen",
            "woche", "monate", "monat", "stunden", "stunde", "minuten", "später", "früher", "mal", "ja", "nein", "irgend", "gleichgültig",
            "etwa", "höchstens", "spätestens", "frühestens", "vielleicht", "vor", "seit", "von", "nach");
    /** Verbs of saying and thinking that a main clause can follow directly (Ich glaube, er kommt). */
    private static final Set<String> THINKING = LearnerCheck.set("glauben", "denken", "finden", "hoffen", "meinen", "wissen", "sagen",
            "vermuten", "fürchten");
    /** Verbs whose zu + infinitive may begin with um and a noun of its own (versuchen, um die Ecke zu sehen). */
    private static final Set<String> WITH_ZU = LearnerCheck.set("versuchen", "hoffen", "anfangen", "beginnen", "vorhaben", "planen", "beschließen",
            "vergessen", "scheinen", "glauben", "behaupten", "meinen", "drohen", "gelten", "wagen", "wissen", "heißen", "weigern", "brauchen", "pflegen", "bitten", "gehen", "kümmern", "bemühen", "kämpfen", "handeln", "streiten",
            "bewerben", "aufhören", "versprechen", "empfehlen", "raten");
    /** Verbs whose participle a zu + infinitive with more words follows after a comma (Wir haben beschlossen, nach …). */
    private static final Set<String> THEN_ZU = LearnerCheck.set("versuchen", "beschließen", "vergessen", "versprechen", "anfangen", "beginnen",
            "aufhören", "entscheiden", "planen");

    /** The clauses cut where a comma is missing, each missing one reported to {@code out}. */
    static List<List<LearnerCheck.Tok>> split(String s, List<List<LearnerCheck.Tok>> clauses, LearnerCheck.Words w, List<Exercises.Issue> out) {
        List<List<LearnerCheck.Tok>> cut = new ArrayList<>();
        for (List<LearnerCheck.Tok> clause : clauses) {
            List<LearnerCheck.Tok> cl = clause;
            before(s, cut, cl, w, out);
            for (int n = 0; n < 5; n++) {
                int at = missing(s, cl, w, out);
                if (at <= 0) break;
                cut.add(new ArrayList<>(cl.subList(0, at)));
                cl = new ArrayList<>(cl.subList(at, cl.size()));
                cl.get(0).clauseStart = true;
            }
            cut.add(cl);
        }
        return cut;
    }

    private static void report(List<LearnerCheck.Tok> cl, int at, List<Exercises.Issue> out, String en, String fa) {
        LearnerCheck.Tok a = cl.get(at - 1), b = cl.get(at);
        out.add(LearnerCheck.issue(a, b, a.text + ", " + b.text, "COMMA", en, fa));
    }

    /** aber, sondern, denn between two clauses without a comma: Ich möchte kommen aber ich habe keine Zeit. */
    private static void before(String s, List<List<LearnerCheck.Tok>> done, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok c = cl.get(0).coord;
        if (c == null || c.clauseStart || done.isEmpty() || !c.low.matches("aber|denn|sondern")) return;
        List<LearnerCheck.Tok> prev = done.get(done.size() - 1);
        LearnerCheck.Tok last = prev.get(prev.size() - 1);
        if (!s.substring(last.end, c.start).trim().isEmpty() || last.low.matches("nun|na|ja|oder|und|sowie")) return;
        boolean verb = false;
        for (int i = 0; i < prev.size(); i++) {
            verb |= verb(prev, i, w);
            // Was ist denn …, Wo wohnst du denn: the small word of questions
            if (c.low.equals("denn") && ASKING.contains(prev.get(i).low)) return;
        }
        int[] sub = LearnerCheck.nominative(cl, 0, w);
        boolean clause = sub != null && sub[1] < cl.size() && agrees(cl, sub[1], sub[0], w) && !cl.get(0).low.matches("es|sie|ihr") | sub[1] + 1 < cl.size();
        if (!verb || !(clause || c.low.equals("sondern") && cl.size() > 2) || clause && waitedFor(prev, cl, sub[1], w)) return;
        out.add(LearnerCheck.issue(last, c, last.text + ", " + c.text, "COMMA",
                "A comma is missing before „" + c.low + "“.",
                "قبل از «" + c.low + "» ویرگول (Komma) جا افتاده است."));
    }

    /**
     * Whether what follows cl[from] is the infinitive or participle a helping verb before aber waits for: one clause
     * (Das können aber die Kinder machen, Hast du denn das Geld gezählt?, Ich möchte jetzt aber die Kinder besuchen).
     */
    private static boolean waitedFor(List<LearnerCheck.Tok> prev, List<LearnerCheck.Tok> cl, int from, LearnerCheck.Words w) {
        boolean inf = false, pp = false;
        for (LearnerCheck.Tok t : prev) {
            String l = LearnerCheck.lemma(t.low, w);
            boolean end = t == prev.get(prev.size() - 1);
            if ("werden".equals(l)) inf = pp = true;
            else if (LearnerCheck.isModal(t.low) || l != null && (l.equals("lassen") || end && l.matches("gehen|sehen|hören|helfen|bleiben|lernen|kommen|fahren|brauchen"))) inf = true;
            else if (l != null && l.matches("haben|sein")) pp = true;
            else if ((inf || pp) && t.text.equals(t.low) && (w.verb(t.low) || LearnerCheck.isParticiple(t.low, w))) return false;
        }
        for (int k = from; k < cl.size(); k++) {
            LearnerCheck.Tok t = cl.get(k);
            if (!t.text.equals(t.low) || !(w.verb(t.low) && (inf || k > from) || LearnerCheck.isParticiple(t.low, w) && (pp || inf && k + 1 < cl.size()))) return false;
        }
        return inf || pp;
    }

    /** Where in the clause a comma is missing (the word it stands before), reported; 0 when nowhere. */
    private static int missing(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        for (int i = 1; i < cl.size(); i++) {
            LearnerCheck.Tok t = cl.get(i);
            if (!t.text.equals(t.low) || t.part || t.afterNumber) continue;
            int at = opens(cl, i, w);
            if (at > 0) {
                String word = cl.get(at).low;
                report(cl, at, out, "A comma is missing before „" + word + "“: a clause of its own starts there, with its verb at the end.",
                        "قبل از «" + word + "» ویرگول (Komma) جا افتاده است؛ از آنجا جمله‌ی دیگری شروع می‌شود که فعلش در آخر می‌آید.");
                return at;
            }
            if ((at = relative(s, cl, i, w)) > 0) {
                String noun = cl.get(at - 1).text;
                report(cl, at, out, "A comma is missing after „" + noun + "“: a relative clause starts there.",
                        "بعد از «" + noun + "» ویرگول (Komma) جا افتاده است؛ از آنجا جمله‌ی موصولی شروع می‌شود.");
                return at;
            }
            if (thinks(cl, i, w)) {
                String verb = cl.get(1).text;
                report(cl, i, out, "A comma is missing after „" + cl.get(i - 1).text + "“: what one " + (verb.startsWith("sag") ? "says" : "thinks")
                                + " is a clause of its own.",
                        "بعد از «" + cl.get(i - 1).text + "» ویرگول (Komma) جا افتاده است؛ بعد از آن جمله‌ی دیگری شروع می‌شود.");
                return i;
            }
            if (ends(cl, i, w)) {
                String word = cl.get(0).low;
                report(cl, i, out, "A comma is missing after „" + cl.get(i - 1).text + "“: the clause with „" + word + "“ ends there.",
                        "بعد از «" + cl.get(i - 1).text + "» ویرگول (Komma) جا افتاده است؛ جمله‌ی «" + word + "» آنجا تمام می‌شود.");
                return i;
            }
            if (closes(s, cl, i, w)) {
                report(cl, i, out, "A comma is missing after „" + cl.get(i - 1).text + "“: the relative clause ends there.",
                        "بعد از «" + cl.get(i - 1).text + "» ویرگول (Komma) جا افتاده است؛ جمله‌ی موصولی آنجا تمام می‌شود.");
                return i;
            }
            if (zuGroup(cl, i, w)) {
                boolean um = t.low.equals("um");
                report(cl, i, out, um ? "A comma is missing before „um … zu“." : "A comma is missing before the group with „zu“ and the infinitive.",
                        um ? "قبل از «um … zu» ویرگول (Komma) جا افتاده است." : "قبل از گروه «zu + مصدر» ویرگول (Komma) جا افتاده است.");
                return i;
            }
        }
        return 0;
    }

    /** Whether cl[i] is a verb form with a person, at the clause's start also with a capital (Weißt, Sag). */
    private static boolean finite(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        LearnerCheck.Tok t = cl.get(i);
        if (i > 0 && !t.text.equals(t.low) || LearnerCheck.articleWord(t.low)) return false;
        if (i > 0 && (LearnerCheck.articleWord(cl.get(i - 1).low) || cl.get(i - 1).low.matches(SHORT)) && attributive(cl, i, w)) return false;
        if (t.low.matches("weiß|weißt")) return i == 0 || i + 1 < cl.size() && !cl.get(i - 1).low.matches("ist|war|sind|waren|ganz|sehr");
        if (i == 0 && t.low.matches("sag|sagt|zeig|erklär|frag|schreib|schau|komm|ruf|geh|warte|bleib|hör|guck|sieh|mach|denk|glaub")) return true;
        if (i == 0 && GermanCase.adverbish(t.low)) return false;
        String l = LearnerCheck.lemma(t.low, w);
        return l != null && (LearnerCheck.anyFinite(t.low, l) || LearnerCheck.subjunctive(t.low, l)
                || i == cl.size() - 1 && LearnerCheck.joined(t.low, l));                          // wenn du ankommst
    }

    private static final String SHORT = "im|am|zum|zur|vom|beim|ins|ans";

    /**
     * Whether cl[i] can be an adjective before its noun: der bekannte Sänger, im weiten Garten, verletzte Fahrer. Many
     * of them are also forms of a verb (bekennen, weiten, verletzen).
     */
    private static boolean attributive(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        String x = cl.get(i).low;
        int k = i + 1;
        while (k < cl.size() && cl.get(k).text.equals(cl.get(k).low) && cl.get(k).low.matches(ENDED) && !LearnerCheck.articleWord(cl.get(k).low)) k++;
        if (!x.matches(ENDED) || k >= cl.size() || !Character.isUpperCase(cl.get(k).text.charAt(0)) || cl.get(k).part) return false;
        if (i > 0 && cl.get(i - 1).low.matches(SHORT + "|des|(ein|kein|mein|dein|sein|ihr|unser|eur)(em|es)")) return true;
        return LearnerCheck.adjectiveForm(x, w) || LearnerCheck.isParticiple(x.substring(0, x.length() - (x.endsWith("e") ? 1 : 2)), w);
    }

    private static final String ENDED = ".{2,}(e|en|em|er|es)";

    /**
     * Whether cl[i] is surely a verb, the proof that the clause has one already: not what can be an adjective before
     * its noun, unless its subject stands right before it (Er besuchte Freunde, Gestern besuchte Anna …).
     */
    private static boolean verb(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        if (!finite(cl, i, w)) return false;
        if (!attributive(cl, i, w)) return true;
        int[] sub = LearnerCheck.nominative(cl, 0, w), after = i == 1 ? LearnerCheck.nominative(cl, 2, w) : null;
        return sub != null && sub[1] == i && agrees(cl, i, sub[0], w)
                || after != null && LearnerCheck.ADVERBS.contains(cl.get(0).low) && agrees(cl, i, after[0], w);
    }

    private static boolean agrees(List<LearnerCheck.Tok> cl, int i, int persons, LearnerCheck.Words w) {
        if (i >= cl.size()) return false;
        LearnerCheck.Tok t = cl.get(i);
        if (!t.text.equals(t.low) || t.part || LearnerCheck.articleWord(t.low)) return false;
        if (t.low.equals("weiß")) return (persons & (1 | 1 << 2)) != 0;
        String l = LearnerCheck.lemma(t.low, w);
        return l != null && (LearnerCheck.isFinite(t.low, l, persons) || LearnerCheck.subjunctive(t.low, l) && !t.low.equals(l));
    }

    /** Whether a verb stands before cl[i]: in a main clause anywhere, in one with weil, dass … right before. */
    private static boolean verbBefore(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        if (LearnerCheck.SUB.contains(cl.get(0).low) || cl.get(0).clauseStart && cl.get(0).text.equals(cl.get(0).low) && LearnerCheck.QUESTION_WORDS.contains(cl.get(0).low))
            return verb(cl, i - 1, w) || i > 1 && cl.get(i - 1).low.equals("nicht") && verb(cl, i - 2, w);
        for (int k = 0; k < i; k++) if (verb(cl, k, w)) return true;
        return false;
    }

    /**
     * Whether the clause's last word is the verb of a clause that starts at {@code from} with that subject: surely
     * finite (kommt, ist, ankommt), or a plural that is spelled like the infinitive, when no modal or gehen before
     * waits for one (Ich weiß wo wir essen können).
     */
    private static boolean lastVerb(List<LearnerCheck.Tok> cl, int from, int persons, LearnerCheck.Words w) {
        LearnerCheck.Tok last = cl.get(cl.size() - 1);
        // wie die Kinder zu leiden: an infinitive with zu
        if (!last.text.equals(last.low) || last.part || cl.get(cl.size() - 2).low.equals("zu")) return false;
        String l = LearnerCheck.lemma(last.low, w);
        if (l == null) return false;
        boolean open = waiting(cl, from, w);
        if (!last.low.equals(l)) {
            if (LearnerCheck.surelyFinite(last.low, w) != null)
                return LearnerCheck.isFinite(last.low, l, persons) || LearnerCheck.subjunctive(last.low, l) || LearnerCheck.joined(last.low, l);
            return !open && LearnerCheck.isFinite(last.low, l, persons);                          // was sie verkauft
        }
        return !open && (persons & (1 << 3 | 1 << 5)) != 0;
    }

    /** Whether a modal, haben, werden, gehen … before {@code from} still waits for its infinitive or participle. */
    private static boolean waiting(List<LearnerCheck.Tok> cl, int from, LearnerCheck.Words w) {
        LearnerCheck.Tok before = cl.get(from - 1);
        if (before.text.equals(before.low) && (w.verb(before.low) || LearnerCheck.isParticiple(before.low, w))) return false;
        for (int k = 0; k < from; k++) {
            LearnerCheck.Tok t = cl.get(k);
            if (k > 0 && !t.text.equals(t.low)) continue;
            String l = LearnerCheck.lemma(t.low, w);
            if (l != null && l.matches("haben|sein|werden|können|müssen|wollen|sollen|dürfen|mögen|lassen|gehen|helfen|sehen|hören|bleiben|lernen|brauchen|fahren|kommen"))
                return true;
        }
        return false;
    }

    /** The word before which the comma of a clause opened by cl[i] is missing, or 0. */
    private static int opens(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        String word = cl.get(i).low, prev = cl.get(i - 1).low;
        int at = i;
        boolean asks = ASKING.contains(word);
        // Weißt du mit wem er spricht, um wie viel Uhr: the comma stands before the preposition
        if (asks && i > 1 && LearnerCheck.RELATIVE_PREPS.contains(prev)) {
            at = i - 1;
            prev = cl.get(at - 1).low;
        }
        if (!SURE.contains(word) && !MAYBE.contains(word) && !asks || i + 1 >= cl.size()) return 0;
        if (TOGETHER.contains(prev) || LearnerCheck.RELATIVE_PREPS.contains(prev)) return 0;
        if (!verbBefore(cl, at, w)) return 0;
        // nicht weil …, sondern weil
        if (prev.equals("nicht") && SURE.contains(word) && !word.matches("ob|dass")) return 0;
        if (SURE.contains(word)) {
            for (int k = i + 2; k < cl.size(); k++) if (verb(cl, k, w)) return at;
            return 0;
        }
        int from = i + 1;
        if (asks) {
            if (word.equals("wie") && cl.get(from).text.equals(cl.get(from).low) && LearnerCheck.nominative(cl, from, w) == null
                    && (w.otherWord(cl.get(from).low) || cl.get(from).low.matches("viel|viele|lange|oft|spät|alt|groß"))) {
                from++;                                                                           // wie viel, wie lange
                if (from < cl.size() && Character.isUpperCase(cl.get(from).text.charAt(0)) && cl.get(from - 1).low.startsWith("viel")) from++;
            } else if (word.startsWith("welch")) from++;
            // wer kommt, was passiert ist: the question word is the subject
            if (word.matches("wer|was") && from < cl.size() - 1 && LearnerCheck.surelyFinite(cl.get(cl.size() - 1).low, w) != null
                    && lastVerb(cl, at, 1 << 2, w) && LearnerCheck.nominative(cl, from, w) == null && !finite(cl, from, w)) return at;
        }
        int[] sub = LearnerCheck.nominative(cl, from, w);
        if (sub == null || from + sub[1] >= cl.size()) return 0;
        // älter als ich, so alt wie er: a comparison; als sie, bis Sie: too little to go on
        if (cl.get(from).low.matches("die|das|ihr") && word.matches("während|seit") && sub[1] == 1) return 0;
        return lastVerb(cl, at, sub[0], w) ? at : 0;
    }

    /**
     * The word that starts a relative clause at {@code i}, or 0: after a noun that der, die, das … can stand for, with
     * a verb of its own last and the main clause's before (Ich habe einen Freund der in Berlin wohnt); or der, die,
     * das and a subject pronoun, also after a preposition (die Stadt in der ich wohne).
     */
    private static int relative(String s, List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        LearnerCheck.Tok t = cl.get(i);
        if (!t.low.matches("der|die|das|den|dem|denen") || i + 2 >= cl.size()) return 0;
        int at = i > 1 && LearnerCheck.RELATIVE_PREPS.contains(cl.get(i - 1).low) ? i - 1 : i;
        LearnerCheck.Tok noun = cl.get(at - 1), next = cl.get(i + 1);
        if (!Character.isUpperCase(noun.text.charAt(0)) || at == 1 && !LearnerCheck.isName(noun, w) && w.noun(noun.text) == null) return 0;
        Nouns.Info n = GermanCase.info(noun.text, w);
        if (n == null || !stands(t.low, noun.text, n)) return 0;
        // das Buch das ich lese, die Stadt in der wir wohnen
        if (next.low.matches("ich|du|er|wir|man")) {
            int p = LearnerCheck.persons(next, false);
            for (int k = i + 2; k < cl.size(); k++)
                if (agrees(cl, k, p, w) || k == cl.size() - 1 && lastVerb(cl, at, p, w)) return at;
            return 0;
        }
        if (at != i) return 0;
        // der Mann der dort steht ist mein Vater: two verbs side by side
        if (!t.low.matches("der|die|das")) return 0;
        for (int k = i + 2; k + 1 < cl.size(); k++)
            if (LearnerCheck.surelyFinite(cl.get(k).low, w) != null && LearnerCheck.surelyFinite(cl.get(k + 1).low, w) != null
                    && cl.get(k).text.equals(cl.get(k).low) && cl.get(k + 1).text.equals(cl.get(k + 1).low) && !verbBefore(cl, i, w)) return at;
        // a second finite verb at the end, and no other place where its clause could start
        int subject = n.isPlural(noun.text) && !noun.text.equals(n.noun) ? 1 << 5 : 1 << 2;
        LearnerCheck.Tok last = cl.get(cl.size() - 1);
        if (!last.text.equals(last.low) || LearnerCheck.surelyFinite(last.low, w) == null || !lastVerb(cl, i, subject, w)) return 0;
        if (LearnerCheck.SUB.contains(cl.get(0).low) || LearnerCheck.QUESTION_WORDS.contains(cl.get(0).low) && !finite(cl, 1, w)
                || !verbBefore(cl, i, w) || cl.get(0).clauseStart && cl.get(0).text.equals(cl.get(0).low) && i > 2 && !finite(cl, 1, w) && !finite(cl, 0, w)) return 0;
        for (int k = i + 1; k < cl.size() - 1; k++) {
            LearnerCheck.Tok x = cl.get(k);
            if (finite(cl, k, w) && !x.low.equals(LearnerCheck.lemma(x.low, w)) && !LearnerCheck.isParticiple(x.low, w)) return 0;
            if (x.low.matches("der|die|das|den|dem") && Character.isUpperCase(cl.get(k - 1).text.charAt(0))) return 0;
        }
        return i;
    }

    /** Whether the relative pronoun can stand for the noun. */
    private static boolean stands(String pronoun, String noun, Nouns.Info n) {
        boolean plural = n.pluralOnly || n.isPlural(noun), one = noun.equals(n.noun) && !n.pluralOnly || noun.equals(GermanCase.weakForm(n));
        String g = n.genders.isEmpty() ? "" : String.join("", n.genders);
        switch (pronoun) {
            case "der": return one && (g.contains("m") || g.contains("f"));
            case "die": return plural || one && g.contains("f");
            case "das": return one && g.contains("n");
            case "den": return one && g.contains("m");
            case "dem": return one && (g.contains("m") || g.contains("n"));
            default: return plural;
        }
    }

    /** Ich glaube er kommt morgen, Ich finde der Film ist gut: a subject and its verb after a verb of thinking. */
    private static boolean thinks(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        if (i < 2 || i > 3 || !cl.get(0).low.matches("ich|er|wir|du|sie") || i == 3 && !cl.get(2).low.matches("mir|dir|ihm|uns|euch|auch|immer")) return false;
        String v = cl.get(1).low, l = v.matches("weiß|weißt") ? "wissen" : LearnerCheck.lemma(v, w);
        if (l == null || !THINKING.contains(l) || !v.matches("weiß|weißt") && !LearnerCheck.anyFinite(v, l)) return false;
        LearnerCheck.Tok t = cl.get(i);
        boolean das = t.low.matches("das|dies") && i + 1 < cl.size() && cl.get(i + 1).low.matches("ist|war|sind|waren|wird|geht|stimmt|kann|macht");
        int[] sub = das ? new int[]{1 << 2 | 1 << 5, 1} : LearnerCheck.nominative(cl, i, w);
        if (sub == null || i + sub[1] >= cl.size()) return false;
        LearnerCheck.Tok x = cl.get(i + sub[1]);
        // Ich glaube ihr, Er sagt es: an object; Ich finde sie gut
        if (!agrees(cl, i + sub[1], sub[0], w) || LearnerCheck.adjectiveForm(x.low, w) || i + sub[1] + 1 >= cl.size() && t.low.matches("es|sie|ihr")) return false;
        // Ich finde das Buch überschätzt, Er glaubt die Sache erledigt: a participle that says how it is
        if (LearnerCheck.isParticiple(x.low, w) && (l.equals("finden") || i + sub[1] + 1 >= cl.size())) return false;
        String xl = LearnerCheck.lemma(x.low, w);
        return x.low.equals("weiß") || xl != null && (!x.low.equals(xl) || xl.equals("haben") || (sub[0] & (1 << 3)) != 0 || t.low.equals("sie"));
    }

    /** Mein Freund, der in Köln lebt ist Arzt: two finite verbs side by side, the relative clause's and the main one's. */
    private static boolean closes(String s, List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        LearnerCheck.Tok a = cl.get(0), v = cl.get(i - 1), x = cl.get(i);
        if (i < 3 || i + 1 >= cl.size() || !a.text.equals(a.low) || !a.low.matches("der|die|das|den|dem") || !s.substring(0, a.start).trim().endsWith(",")) return false;
        if (!v.text.equals(v.low) || LearnerCheck.surelyFinite(v.low, w) == null || LearnerCheck.isParticiple(v.low, w)
                || LearnerCheck.surelyFinite(x.low, w) == null || LearnerCheck.isParticiple(x.low, w)) return false;
        for (int k = 1; k < i - 1; k++) if (finite(cl, k, w)) return false;
        return true;
    }

    /** Wenn es regnet bleibe ich zu Hause: the first clause's verb and the main clause's with its subject. */
    private static boolean ends(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        if (!LearnerCheck.SUB.contains(cl.get(0).low) || i < 3 && !(i == 2) || i + 1 >= cl.size()) return false;
        if (cl.get(0).low.equals("während") && LearnerCheck.persons(cl.get(1), false) == 0) return false;
        int[] sub = LearnerCheck.nominative(cl, 1, w), main = LearnerCheck.nominative(cl, i + 1, w);
        // Wenn du willst wir können gehen: the main clause starts with its subject (whose place is told next)
        if (sub != null && 1 + sub[1] <= i - 1 && cl.get(i).low.matches("ich|du|er|wir|man") && !cl.get(0).low.matches("dass|ob")
                && cl.get(i - 1).text.equals(cl.get(i - 1).low) && agrees(cl, i - 1, sub[0], w) && agrees(cl, i + 1, LearnerCheck.persons(cl.get(i), false), w)) {
            String l = LearnerCheck.lemma(cl.get(i - 1).low, w);
            return l != null && !THINKING.contains(l) && !l.equals("sagen");
        }
        if (sub == null || 1 + sub[1] > i - 1 || main == null || !agrees(cl, i, main[0], w)) return false;
        LearnerCheck.Tok v = cl.get(i - 1);
        if (main[1] > 1 && !cl.get(i + 1).low.matches("der|die|das|ein|eine|(m|d|s)eine?|unsere?")) return false;
        String vl = LearnerCheck.lemma(v.low, w), xl = LearnerCheck.lemma(cl.get(i).low, w);
        if (vl == null || !v.text.equals(v.low) || xl == null) return false;
        // wenn du kommen willst: two verbs of one clause, the second the modal
        if (v.low.equals(vl) && LearnerCheck.isModal(cl.get(i).low) && LearnerCheck.isFinite(cl.get(i).low, xl, sub[0])) return false;
        if (LearnerCheck.isParticiple(v.low, w) && xl.matches("haben|sein|werden")) return false;
        return LearnerCheck.isFinite(v.low, vl, sub[0]) || LearnerCheck.subjunctive(v.low, vl) || LearnerCheck.joined(v.low, vl);
    }

    /** um … zu with more words (Ich lerne Deutsch um hier zu arbeiten), and beschlossen nach Berlin zu ziehen. */
    private static boolean zuGroup(List<LearnerCheck.Tok> cl, int i, LearnerCheck.Words w) {
        if (cl.size() - i < 3 || !LearnerCheck.endsWithZuInfinitive(cl, w) || !verbBefore(cl, i, w)) return false;
        LearnerCheck.Tok t = cl.get(i);
        if (t.low.equals("um")) {
            if (cl.size() - i < 4 && !LearnerCheck.zuInside(cl.get(cl.size() - 1).low, w)) return false;
            for (int k = 0; k < i; k++) {
                String l = cl.get(k).text.equals(cl.get(k).low) || k == 0 ? LearnerCheck.lemma(cl.get(k).low, w) : null;
                if (l != null && WITH_ZU.contains(l) || cl.get(k).low.matches("lust|vor|angst|recht|idee|bitte|kampf|gebeten")) return false;
            }
            LearnerCheck.Tok next = cl.get(i + 1);
            // Der Termin ist um eine Woche zu verschieben: with nothing but sein or haben before, um may belong to the noun
            int noun = LearnerCheck.articleWord(next.low) ? i + 2 : cl.size();
            while (noun < cl.size() && cl.get(noun).text.equals(cl.get(noun).low)) noun++;
            boolean other = false;
            for (int k = 0; k < i; k++) other |= verb(cl, k, w) && !cl.get(k).low.matches("ist|sind|war|waren|wäre|wären|bin|bist|seid|hat|haben|habe|hatte|hatten")
                    || LearnerCheck.isParticiple(cl.get(k).low, w);
            if (!other && noun == cl.size() - (cl.get(cl.size() - 2).low.equals("zu") ? 3 : 2)) return false;
            if (next.afterNumber || next.low.matches("mitternacht|jeden|die|den|das|einen|eine|ein|eins|zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|elf|zwölf|halb|viertel")
                    && cl.get(cl.size() - 1).low.matches("gehen|laufen|fahren|rennen|joggen|wandern|reisen|kommen|fliegen|kämpfen|.*stehen|gewinnen|kümmern|treffen|essen"))
                return false;
            return !next.low.matches("mitternacht|jeden|zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|elf|zwölf|halb|viertel");
        }
        LearnerCheck.Tok pp = cl.get(i - 1);
        if (cl.size() - i < 4 && !(cl.size() - i == 3 && Character.isUpperCase(t.text.charAt(0))) || !pp.text.equals(pp.low)) return false;
        if (t.low.matches("zu|und|oder|als|wie|ohne|statt|anstatt")) return false;
        for (String v : THEN_ZU) if (pp.low.equals(LearnerCheck.participle(v))) return true;
        return false;
    }
}
