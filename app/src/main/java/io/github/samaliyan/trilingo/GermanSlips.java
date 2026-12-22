package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Mistakes learners of German make often and that have no right reading in the pattern looked for: Ich habe 30 Jahre
 * alt, Kannst du mich helfen, Ich will kaufen ein Auto, zwei Kind, Ich weiß nicht, wo ist der Schlüssel. Each rule
 * asks for the whole pattern, up to the clause's end where that matters, and is silent about anything else. Pure
 * Java (tested).
 */
final class GermanSlips {
    private GermanSlips() { }

    private static final String[] SEIN = {"bin", "bist", "ist", "sind", "seid", "sind"}, SEIN_WAS = {"war", "warst", "war", "waren", "wart", "waren"};
    private static final String[] HABEN = {"habe", "hast", "hat", "haben", "habt", "haben"}, HABEN_WAS = {"hatte", "hattest", "hatte", "hatten", "hattet", "hatten"};
    private static final String TIME_NOUN = "(mon|diens|donners|frei|sams|sonn)tag|mittwoch|sonnabend|tag|abend|morgen|vormittag|mittag|nachmittag|nacht|woche"
            + "|monat|jahr|stunde|minute|zeit|mal|wochenende|sommer|winter|herbst|frühling|weg|strecke|stück|kilometer|meter|leben|moment|augenblick|weile";

    static List<Exercises.Issue> check(String s, List<List<LearnerCheck.Tok>> clauses, int c, LearnerCheck.Words w) {
        List<Exercises.Issue> out = new ArrayList<>();
        List<LearnerCheck.Tok> cl = clauses.get(c), prev = c > 0 ? clauses.get(c - 1) : null;
        boolean comma = prev != null && s.substring(prev.get(prev.size() - 1).end, cl.get(0).start).trim().equals(",");
        for (LearnerCheck.Tok t : cl) if (t.part) return out;
        if (comma) {
            indirect(s, prev, cl, w, out);
            afterClause(s, prev, cl, w, out);
            zuMissing(s, prev, cl, w, out);
        }
        if (!LearnerCheck.SUB.contains(cl.get(0).low)) {
            nounSecond(s, cl, w, out);
            bracket(s, cl, w, out);
            question(s, cl, w, out);
            noVerb(s, cl, w, out);
            person(s, cl, w, out);
            zuAfterModal(cl, w, out);
            modalForm(s, cl, w, out);
        }
        words(s, cl, w, out);
        dativePronoun(cl, w, out);
        participle(cl, w, out);
        movement(cl, w, out);
        return out;
    }

    private static boolean small(LearnerCheck.Tok t) {
        return t.text.equals(t.low);
    }

    private static boolean big(LearnerCheck.Tok t) {
        return Character.isUpperCase(t.text.charAt(0));
    }

    private static LearnerCheck.Tok last(List<LearnerCheck.Tok> cl) {
        return cl.get(cl.size() - 1);
    }

    private static boolean agrees(LearnerCheck.Tok t, int persons, LearnerCheck.Words w) {
        if (!small(t) || LearnerCheck.articleWord(t.low)) return false;
        String l = LearnerCheck.lemma(t.low, w);
        return l != null && LearnerCheck.isFinite(t.low, l, persons);
    }

    private static int index(String[] forms, String low) {
        for (int i = 0; i < 6; i++) if (forms[i].equals(low)) return i;
        return -1;
    }

    private static String text(String s, List<LearnerCheck.Tok> cl, int from, int to) {
        return from > to ? "" : s.substring(cl.get(from).start, cl.get(to).end);
    }

    private static String cap(String was, String to) {
        return Character.isUpperCase(was.charAt(0)) ? Character.toUpperCase(to.charAt(0)) + to.substring(1) : to;
    }

    // Ich weiß nicht, wo ist mein Schlüssel → wo mein Schlüssel ist; …, warum er ist nicht gekommen
    private static void indirect(String s, List<LearnerCheck.Tok> prev, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok q = cl.get(0), end = last(cl);
        if (!small(q) || !q.low.matches("wo|wann|warum|wieso|weshalb|wohin|woher|wie|was|wer") || cl.size() < 3 || !knows(prev, w)) return;
        String ql = "„" + q.low + "“";
        int x, sub;
        int[] n = LearnerCheck.nominative(cl, 1, w);
        if (n != null && 1 + n[1] < cl.size() - 1 && agrees(cl.get(1 + n[1]), n[0], w)) {
            x = 1 + n[1];
            sub = 1;
        } else {
            x = 1;
            sub = 2;
            int[] m = LearnerCheck.nominative(cl, 2, w);
            if (m == null || !agrees(cl.get(1), m[0], w)) return;
            // was ist das Problem, wer ist der Mann: which of the two is the subject does not matter
        }
        if (!sure(cl.get(x), w) || small(end) && LearnerCheck.surelyFinite(end.low, w) != null) return;
        // warum er hat gehen müssen, ob sie wird kommen können: before two infinitives hat and wird stand first
        LearnerCheck.Tok inf = cl.get(cl.size() - 2);
        if (small(end) && w.verb(end.low) && small(inf) && w.verb(inf.low) && "haben|werden".contains(String.valueOf(LearnerCheck.lemma(cl.get(x).low, w)))) return;
        String verb = cl.get(x).low, prefix = "";
        int to = cl.size() - 1;
        String l = LearnerCheck.lemma(verb, w);
        if (small(end) && w.verb(end.low + l) && to > x) {
            prefix = end.low;                                                                     // wann kommt der Zug an
            to--;
        }
        String mid = (sub == 1 ? text(s, cl, 1, x - 1) + " " : "") + text(s, cl, x + 1, to);
        out.add(LearnerCheck.issue(cl.get(1), end, mid.trim() + " " + prefix + verb, "VERB_LAST_QUESTION",
                "A question inside another sentence has its verb at the end: after " + ql + " comes the subject, „" + prefix + verb + "“ last.",
                "در پرسشی که داخل جمله‌ی دیگری آمده، فعل در آخر می‌آید: بعد از «" + q.low + "» اول فاعل، و «" + prefix + verb + "» در آخر."));
    }

    // Vergiss nicht, die Rechnung bezahlen zu → zu bezahlen; das Licht ausmachen zu → auszumachen
    static Exercises.Issue zuLast(List<LearnerCheck.Tok> cl, LearnerCheck.Words w) {
        if (cl.size() < 3 || !last(cl).low.equals("zu")) return null;
        LearnerCheck.Tok v = cl.get(cl.size() - 2);
        if (!small(v) || !w.verb(v.low)) return null;
        for (int k = 0; k < cl.size() - 2; k++) if (small(cl.get(k)) && LearnerCheck.surelyFinite(cl.get(k).low, w) != null || LearnerCheck.isModal(cl.get(k).low)) return null;
        String fix = withZu(v.low);
        return LearnerCheck.issue(v, last(cl), fix, "ZU_INFINITIVE", "„zu“ stands before the infinitive: „" + fix + "“.",
                "«zu» پیش از مصدر می‌آید: «" + fix + "».");
    }

    /** zu bezahlen, auszumachen. */
    static String withZu(String inf) {
        GermanVerbs.Parts p = GermanVerbs.analyze(inf);
        return p != null && !p.sep.isEmpty() && inf.startsWith(p.sep) ? p.sep + "zu" + inf.substring(p.sep.length()) : "zu " + inf;
    }

    // Ich muss gehe jetzt → jetzt gehen; Er muss das Auto repariert → reparieren; möchte Ärztin wird → werden
    private static void modalForm(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        int[] n = LearnerCheck.nominative(cl, 0, w);
        if (n == null || n[1] + 1 >= cl.size()) return;
        LearnerCheck.Tok m = cl.get(n[1]), x = cl.get(n[1] + 1), end = last(cl);
        if (!LearnerCheck.isModal(m.low) || !agrees(m, n[0], w) || "werden".equals(LearnerCheck.lemma(m.low, w))) return;
        String l = small(x) ? LearnerCheck.surelyFinite(x.low, w) : null;
        if (l != null && x != end && agrees(x, n[0], w)) {
            for (int k = n[1] + 2; k < cl.size(); k++)
                if (!LearnerCheck.ADVERBS.contains(cl.get(k).low) && !LearnerCheck.TIME_WORDS.contains(cl.get(k).low)) return;
            String rest = text(s, cl, n[1] + 2, cl.size() - 1);
            out.add(LearnerCheck.issue(x, end, rest + " " + l, "MODAL_INFINITIVE",
                    "After „" + m.text + "“ the verb goes to the end as an infinitive: „" + rest + " " + l + "“.",
                    "با «" + m.text + "» فعل دوم به شکل مصدر (Infinitiv) در آخر جمله می‌آید: «" + rest + " " + l + "»."));
            return;
        }
        // muss geprüft und repariert werden: the end of the sentence, not of a part
        if (!small(end) || end == x || !s.substring(end.end).trim().matches("(?s)([.!?].*)?")) return;
        String to = null;
        if (end.low.matches("wird|wirst|werde|werdet")) to = "werden";
        else if (m.low.matches("(kann|muss|soll|darf)(st)?|kannst|können|müssen|sollen|dürfen") && LearnerCheck.isParticiple(end.low, w) && !w.verb(end.low)) {
            // an object in the accusative and no werden, haben, sein
            boolean object = false;
            for (int k = n[1] + 1; k < cl.size() - 1; k++) {
                LearnerCheck.Tok t = cl.get(k);
                object |= t.low.matches("den|einen|das|die|eine|ein|meinen|deinen|mich|dich|ihn");
                if (small(t) && t.low.matches("werden|haben|sein|als|wie|gut")) return;
            }
            if (object) to = LearnerCheck.lemma(end.low, w);
            if (to == null) for (String c : GermanVerbs.lemmas(end.low)) if (object && w.verb(c) && end.low.equals(LearnerCheck.participle(c))) to = c;
        }
        if (to != null && !to.equals(end.low)) out.add(LearnerCheck.issue(end, end, to, "MODAL_INFINITIVE",
                "After „" + m.text + "“ the verb goes to the end as an infinitive: „" + to + "“.",
                "با «" + m.text + "» فعل دوم به شکل مصدر (Infinitiv) در آخر جمله می‌آید: «" + to + "»."));
    }

    /** A form that can only be a verb with its person here (haben, sind, kommt), no infinitive but those of the small verbs. */
    private static boolean sure(LearnerCheck.Tok t, LearnerCheck.Words w) {
        return LearnerCheck.surelyFinite(t.low, w) != null || index(HABEN, t.low) >= 0 || LearnerCheck.isModal(t.low);
    }

    /** Whether the clause says that somebody knows, asks or tells, and so takes a question after a comma; not Sag mal, wo …. */
    private static boolean knows(List<LearnerCheck.Tok> cl, LearnerCheck.Words w) {
        LearnerCheck.Tok a = cl.get(0), end = last(cl);
        if (a.low.matches("sag|sagen|sagt|hör|hört|schau|guck|sieh|erzähl|entschuldigung|was|wie|na|du|ihr") || end.low.matches("mal|eben|doch|was|ja")) return false;
        boolean can = false;
        for (LearnerCheck.Tok t : cl) {
            if (t.low.matches("weiß|weißt|wisst|wusste|wussten|wissen|verstehe|versteht|ahnung")) return true;
            if (LearnerCheck.QUESTION_WORDS.contains(t.low)) return false;
            can |= LearnerCheck.isModal(t.low) || t.low.matches("könn(te|ten|test|en)");
        }
        return can && end.low.matches("sagen|zeigen|erklären|verstehen");
    }

    // Wenn ich Zeit habe, ich komme → komme ich
    private static void afterClause(String s, List<LearnerCheck.Tok> prev, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok conj = prev.get(0), a = cl.get(0);
        if (!conj.low.matches("wenn|weil|als|nachdem|sobald|obwohl|seitdem|solange") || !LearnerCheck.opensSentence(s, conj.start) || cl.size() < 2 || !small(a)) return;
        LearnerCheck.Tok end = last(prev);
        String l = LearnerCheck.lemma(end.low, w);
        if (l == null || !small(end)) return;
        // Wenn du mich fragst, ich finde …; Wenn ich ehrlich bin, ich weiß es nicht: said about the talk itself
        for (LearnerCheck.Tok t : prev) if (t.low.matches("fragst|fragen|fragt|ehrlich|recht|richtig|darf|sagen|genau|glaub.*|will.*|erinner.*|irre|brauch.*")) return;
        if (conj.low.equals("wenn") && prev.get(1).low.matches("du|sie|ihr") && !a.low.equals(prev.get(1).low)) return;
        int[] n = LearnerCheck.nominative(cl, 0, w);
        if (n == null || a.low.matches("das|der|die") && n[1] == 1 || n[1] >= cl.size() || !agrees(cl.get(n[1]), n[0], w)) return;
        // Wenn ich Zeit habe, meine Freunde sehe und …: a list; the verb is only surely second when more comes or it is short
        LearnerCheck.Tok v = cl.get(n[1]);
        if (n[1] > 1 && v == last(cl) || !sure(v, w) && LearnerCheck.persons(a, false) == 0) return;
        out.add(LearnerCheck.issue(a, v, v.low + " " + text(s, cl, 0, n[1] - 1), "VERB_SECOND",
                "After a clause with „" + conj.low + "“ the main clause starts with its verb: „" + v.low + " " + text(s, cl, 0, n[1] - 1) + "“.",
                "بعد از جمله‌ی «" + conj.low + "» جمله‌ی اصلی با فعل شروع می‌شود: «" + v.low + " " + text(s, cl, 0, n[1] - 1) + "»."));
    }

    // Gestern mein Vater hat angerufen, Nach dem Unterricht die Kinder spielen, Nach der Arbeit ich bin müde
    private static void nounSecond(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok a = cl.get(0);
        if (!big(a) || !LearnerCheck.opensSentence(s, a.start) || cl.size() < 3) return;
        int k = 0;
        if (LearnerCheck.ADVERBS.contains(a.low) && !a.low.matches("gleich|immer|bald|später|früher|hier|dort|vielleicht|natürlich|leider|sonst|nun|oft"))
            k = cl.size() > 3 && LearnerCheck.TIME_WORDS.contains(cl.get(1).low) ? 2 : 1;
        else if (LearnerCheck.FRONT_PREPS.contains(a.low)) k = phrase(cl, 0, w);
        if (k == 0) return;
        int[] n = LearnerCheck.nominative(cl, k, w);
        if (n == null || k + n[1] >= cl.size()) return;
        LearnerCheck.Tok v = cl.get(k + n[1]), noun = cl.get(k + n[1] - 1);
        if (n[1] > 1 && w.noun(noun.text) == null && w.pluralNoun(noun.text) == null) return;     // am Anfang der Jahres
        // Nach Meinung der Leser ist das Buch zu lang: maybe a genitive plural
        Nouns.Info many = cl.get(k).low.equals("der") ? w.noun(noun.text) : null;
        if (many != null && many.isPlural(noun.text)) return;
        if (n[1] == 1 && LearnerCheck.persons(cl.get(k), false) == 0 || cl.get(k).low.matches("zwei|drei|vier|fünf|alle|beide")) return;
        if (!agrees(v, n[0], w) || LearnerCheck.adjectiveForm(v.low, w) || LearnerCheck.isParticiple(v.low, w) && k + n[1] == cl.size() - 1) return;
        // Vor dem Essen die Hände waschen!, Am Abend die Blumen gießen: an instruction or a note, the noun its object
        if (small(last(cl)) && w.verb(last(cl).low) && !LearnerCheck.isModal(v.low)
                && !(GermanCase.person(noun.low) && v.low.matches("spielen|essen|trinken|lernen|lesen|singen|kochen|kaufen|schreiben|reden|feiern"))
                && LearnerCheck.instruction(cl.subList(k, k + n[1] + 1), v, LearnerCheck.lemma(v.low, w), w)) return;
        String front = text(s, cl, 0, k - 1), subject = text(s, cl, k, k + n[1] - 1);
        out.add(LearnerCheck.issue(cl.get(k), v, v.text + " " + subject, "VERB_SECOND",
                "In a main clause the verb comes second: after „" + front + "“ comes the verb, then the subject.",
                "در جمله‌ی اصلی فعل در جایگاه دوم است. پس بعد از «" + front + "» اول فعل می‌آید و بعد فاعل."));
    }

    /** The length of a phrase of time or place at {@code at}: am Montag, nach der Arbeit, letzte Woche; 0 when none. */
    private static int phrase(List<LearnerCheck.Tok> cl, int at, LearnerCheck.Words w) {
        int k = at + 1;
        if (k < cl.size() && cl.get(k).low.matches("dem|der|den|die|das|einem|einer|einen|(mein|dein|sein|ihr|unser)(em|er|en)")) k++;
        while (k < cl.size() && k <= at + 3 && small(cl.get(k)) && GermanCase.adjective(cl.get(k), w)) k++;
        return k < cl.size() && big(cl.get(k)) && (w.noun(cl.get(k).text) != null || w.pluralNoun(cl.get(k).text) != null) ? k + 1 - at : 0;
    }

    private static final String LANGUAGES = "deutsch|englisch|persisch|französisch|spanisch|arabisch|türkisch|italienisch|russisch|farsi";

    // Ich will kaufen ein Auto, Ich habe gekauft ein Auto, Er kann sprechen gut Deutsch
    private static void bracket(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        int[] n = LearnerCheck.nominative(cl, 0, w);
        if (n == null || n[1] + 2 >= cl.size()) return;
        LearnerCheck.Tok aux = cl.get(n[1]), x = cl.get(n[1] + 1);
        if (!agrees(aux, n[0], w) || !small(x) || LearnerCheck.articleWord(x.low)) return;
        boolean modal = LearnerCheck.isModal(aux.low), perfect = index(HABEN, aux.low) >= 0 || index(HABEN_WAS, aux.low) >= 0;
        if (modal ? !w.verb(x.low) || x.low.matches("sein|haben|werden|lassen") : !perfect || !LearnerCheck.isParticiple(x.low, w)) return;
        int from = n[1] + 2, k = from;
        if (cl.get(k).low.matches("gut|schlecht|viel") && k + 1 < cl.size()) k++;
        LearnerCheck.Tok d = cl.get(k), noun = last(cl);
        boolean article = d.low.matches("(ein|kein|mein|dein|sein|ihr|unser)(e|en)?|den|das|die");
        if (article) k++;
        while (article && k < cl.size() - 1 && small(cl.get(k)) && GermanCase.adjective(cl.get(k), w)) k++;
        if (k != cl.size() - 1 || !big(noun) || w.noun(noun.text) == null && w.pluralNoun(noun.text) == null && !noun.low.matches(LANGUAGES) || noun.low.matches("(" + TIME_NOUN + ")(e|en|n|s)?")) return;
        String rest = text(s, cl, from, cl.size() - 1);
        out.add(LearnerCheck.issue(x, noun, rest + " " + x.low, "VERB_END",
                modal ? "With „" + aux.low + "“ the second verb goes to the end: „" + aux.low + " " + rest + " " + x.low + "“."
                        : "In the perfect the participle goes to the end: „" + aux.low + " " + rest + " " + x.low + "“.",
                modal ? "با «" + aux.low + "» فعل دوم به آخر جمله می‌رود: «" + aux.low + " " + rest + " " + x.low + "»."
                        : "در زمان Perfekt اسم مفعول (Partizip II) به آخر جمله می‌رود: «" + aux.low + " " + rest + " " + x.low + "»."));
    }

    // Wo du wohnst? Warum du lernst Deutsch? the whole text; "Warum ich lerne? Weil …" echoes a question and is right
    private static void question(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok q = cl.get(0), end = last(cl);
        if (!s.substring(0, q.start).trim().isEmpty() || !s.substring(end.end).trim().equals("?") || cl.size() < 3) return;
        if (!q.low.matches("wo|wann|warum|wieso|weshalb|wohin|woher|wie|was")) return;
        int[] n = LearnerCheck.nominative(cl, 1, w);
        if (n == null || cl.get(1).low.matches("ich|wir|es|man|das|viele") || 1 + n[1] >= cl.size()) return;
        int x = 1 + n[1];
        if (!agrees(cl.get(x), n[0], w) || !(x == cl.size() - 1 || sure(cl.get(x), w))) {
            x = cl.size() - 1;
            if (!agrees(end, n[0], w) || !sure(end, w)) return;
        }
        String v = cl.get(x).low, rest = (text(s, cl, 1, x - 1) + " " + text(s, cl, x + 1, cl.size() - 1)).trim();
        out.add(LearnerCheck.issue(cl.get(1), end, v + " " + rest, "QUESTION_ORDER",
                "In a question the verb comes right after „" + q.text + "“: „" + q.text + " " + v + " " + rest + "?“",
                "در پرسش، فعل درست بعد از «" + q.text + "» می‌آید: «" + q.text + " " + v + " " + rest + "?»"));
    }

    // Mein Bruder sehr müde. → Mein Bruder ist sehr müde.
    private static void noVerb(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok a = cl.get(0), end = last(cl);
        String after = s.substring(end.end).trim(), before = s.substring(0, a.start).trim();
        if (!after.isEmpty() && !after.startsWith(".") || after.startsWith("..") || !before.isEmpty() && !before.endsWith(".") || !big(a)) return;
        int[] n = LearnerCheck.nominative(cl, 0, w);
        if (n == null || n[1] == 1 && !NAMES.contains(a.low) && LearnerCheck.persons(a, false) == 0 || end.low.equals("weiß")
                || a.low.matches("sie|ihr|es|jemand|niemand|alle|viele|beide|einige|manche|mehrere|keiner|jeder|einer")) return;
        boolean age = cl.size() == n[1] + 2 && cl.get(n[1]).low.matches("jahre?") && end.low.equals("alt") && cl.get(n[1]).afterNumber;
        if (!age) {
            if (after.isEmpty() || !small(end) || !w.adjective(end.low) || LearnerCheck.isParticiple(end.low, w)
                    || end.low.matches("allein|gleich|genug|ähnlich|egal|genauso|einzeln|extra|gern|recht|zusammen|anders|natürlich|bestimmt")) return;
            for (int k = n[1]; k < cl.size() - 1; k++)
                if (!cl.get(k).low.matches("sehr|heute|nicht|immer|noch|schon|wirklich|ganz|zu|jetzt|auch|so|oft|hier|leider")) return;
            if (n[1] == cl.size() - 1 && cl.get(0).low.matches("die|der|das|ein|eine") || cl.size() <= n[1]) return;
        }
        int p = Integer.numberOfTrailingZeros(n[0]);
        String subject = text(s, cl, 0, n[1] - 1);
        out.add(LearnerCheck.issue(a, cl.get(n[1] - 1), subject + " " + SEIN[p], "NO_VERB",
                "The verb is missing. A German sentence needs one: „" + subject + " " + SEIN[p] + " …“.",
                "فعل جمله جا افتاده است؛ در آلمانی جمله بدون فعل نمی‌شود: «" + subject + " " + SEIN[p] + " …»."));
    }

    /** Given names learners use, so that the subject is surely one person (Reza gehen). */
    private static final Set<String> NAMES = LearnerCheck.set("reza", "ali", "sara", "maryam", "mina", "omid", "hassan", "hossein", "mohammad",
            "zahra", "fatima", "leila", "neda", "nima", "amir", "parisa", "shirin", "anna", "maria", "peter", "paul", "thomas", "julia",
            "lena", "laura", "michael", "stefan", "sandra", "tom", "lisa", "max", "maryam", "elham", "farhad", "babak", "navid", "roya");

    // Gehen du …?, Was kochst ihr?, Sie esst, Meine Eltern lebt, Reza gehen, Der Lehrer erklären
    private static void person(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        for (int k = 0; k <= 1 && k + 1 < cl.size(); k++) {
            LearnerCheck.Tok x = cl.get(k), sub = cl.get(k + 1);
            if (k == 1 && !cl.get(0).low.matches("wo|wann|warum|wohin|woher|wie|was|wen|wem")) break;
            String l = LearnerCheck.lemma(x.low, w);
            if (l == null || LearnerCheck.adjectiveForm(x.low, w) || k == 0 && !LearnerCheck.opensSentence(s, x.start)) continue;
            int p = sub.low.equals("du") ? 1 << 1 : sub.low.equals("ihr") ? 1 << 4 : 0;
            if (p == 0 || !LearnerCheck.anyFinite(x.low, l) || LearnerCheck.isFinite(x.low, l, p)) continue;
            // ihr is "you" only after a form for du; after kommt, gefällt it may be "to her"
            if (p == 1 << 4 && !(LearnerCheck.isFinite(x.low, l, 1 << 1) && !LearnerCheck.isFinite(x.low, l, 1 << 2 | 1 << 5) && x.low.endsWith("st"))) continue;
            if (p == 1 << 1 && !x.low.equals(l) && !LearnerCheck.isFinite(x.low, l, 1 << 2 | 1 << 4)) continue;
            boolean du = false;
            for (int j = k + 2; j < cl.size(); j++) du |= cl.get(j).low.matches("du|wir|sie|er|ich");
            if (!du) agreement(x, sub.low, LearnerCheck.formFor(x.low, l, p), out);
        }
        LearnerCheck.Tok a = cl.get(0);
        if (cl.size() < 2 || !out.isEmpty()) return;
        if (a.low.equals("sie")) {
            // Sie esst, Sie sprecht: the form for ihr, so he/she or they are both possible
            LearnerCheck.Tok x = cl.get(1);
            String l = small(x) ? LearnerCheck.lemma(x.low, w) : null;
            if (l == null || LearnerCheck.articleWord(x.low) || !LearnerCheck.isFinite(x.low, l, 1 << 1 | 1 << 4) || LearnerCheck.isFinite(x.low, l, 1 << 2 | 1 << 5)
                    || LearnerCheck.isParticiple(x.low, w) || LearnerCheck.subjunctive(x.low, l) || cl.size() > 2 && cl.get(2).low.matches("ihr|du")
                    || !LearnerCheck.opensSentence(s, a.start)) return;
            String one = LearnerCheck.formFor(x.low, l, 1 << 2), many = LearnerCheck.formFor(x.low, l, 1 << 5);
            if (one == null || many == null) return;
            List<String> r = new ArrayList<>();
            r.add(one);
            r.add(many);
            out.add(new Exercises.Issue(x.start, x.end - x.start, "„" + x.low + "“ is not a form for „sie“: „sie " + one + "“ (she), „sie/Sie " + many
                    + "“ (they, you).", r, LearnerCheck.PREFIX + "AGREEMENT",
                    "«" + x.low + "» شکل درست فعل برای «sie» نیست: «sie " + one + "» (او، مؤنث)، «sie/Sie " + many + "» (آن‌ها، شما)."));
            return;
        }
        if (!LearnerCheck.opensSentence(s, a.start) || s.substring(0, a.start).trim().endsWith(":")) return;
        int at = 1, p;
        String who = a.text;
        if (NAMES.contains(a.low) && big(a)) p = 1 << 2;
        else {
            if (cl.size() < 3 || !a.low.matches("die|der|das|(mein|dein|sein|ihr|unser)e?") || !big(cl.get(1))) return;
            Nouns.Info n = w.noun(cl.get(1).text);
            if (n == null || LearnerCheck.adjectiveNoun(cl.get(1).text, w)) return;
            int fits = LearnerCheck.articleFits(a.low, cl.get(1).text, w);
            if (fits != 1 << 2 && fits != 1 << 5 || !(n.pluralOnly || cl.get(1).text.equals(n.noun) && n.isPlural(cl.get(1).text))) return;
            p = fits;
            who += " " + cl.get(1).text;
            at = 2;
        }
        LearnerCheck.Tok x = cl.get(at);
        String l = small(x) && !LearnerCheck.articleWord(x.low) ? LearnerCheck.lemma(x.low, w) : null;
        if (l == null || !LearnerCheck.anyFinite(x.low, l) || LearnerCheck.isFinite(x.low, l, p) || LearnerCheck.isParticiple(x.low, w)
                || !LearnerCheck.isFinite(x.low, l, 1 << 2 | 1 << 5) || LearnerCheck.subjunctive(x.low, l) || LearnerCheck.instruction(cl, x, l, w)) return;
        for (int j = at + 1; j < cl.size(); j++) {
            if (LearnerCheck.RELATIVE_PREPS.contains(cl.get(j - 1).low) || cl.get(j - 1).low.matches("im|am|beim|vom|zum|zur|ins")) continue;
            if (cl.get(j).afterNumber || LearnerCheck.persons(cl.get(j), false) != 0) return;
            int[] m = LearnerCheck.nominative(cl, j, w);
            // Meine Eltern besucht mein Bruder, Reza gefallen die Blumen: another subject, unless a masculine noun or
            // a verb that cannot turn round says it is the object
            if (m != null && LearnerCheck.isFinite(x.low, l, m[0]) && !(p == 1 << 2 && GermanCase.masculine(cl, 0, w))) return;
        }
        if (p == 1 << 2 && LearnerCheck.pluralAfter(cl, at + 1, l, w) && !(a.low.equals("der") && GermanCase.masculine(cl, 0, w))) return;
        for (int j = at + 1; j < cl.size(); j++) if (p == 1 << 2 && cl.get(j).low.matches("viele|einige|alle|beide|zwei|drei|keine|die")
                && !(a.low.equals("der") && GermanCase.masculine(cl, 0, w))) return;
        agreement(x, who, LearnerCheck.formFor(x.low, l, p), out);
    }

    private static void agreement(LearnerCheck.Tok x, String who, String right, List<Exercises.Issue> out) {
        if (right == null || right.equals(x.low)) return;
        out.add(LearnerCheck.issue(x, x, cap(x.text, right), "AGREEMENT", "With „" + who + "“ the verb is „" + right + "“.",
                "با «" + who + "» شکل درست فعل «" + right + "» است."));
    }

    /** Whether the clause before asks for zu + infinitive: versuche, vergessen, Lust … */
    private static boolean wantsZu(List<LearnerCheck.Tok> prev, List<LearnerCheck.Tok> cl, LearnerCheck.Words w) {
        LearnerCheck.Tok end = last(prev);
        if (end.low.matches("lust|zeit|angst|möglichkeit|gelegenheit|vor") || end.low.equals("idee")) {
            int[] n = LearnerCheck.nominative(cl, 0, w);
            if (n == null || (n[0] & 1 << 5) == 0) for (LearnerCheck.Tok t : prev) if (index(HABEN, t.low) >= 0 || index(HABEN_WAS, t.low) >= 0) return true;
            return false;
        }
        String l = small(end) ? LearnerCheck.lemma(end.low, w) : null;
        if (l == null && small(end) && LearnerCheck.isParticiple(end.low, w)) l = end.low;
        return l != null && l.matches("versuchen|versucht|vergessen|beschließen|beschlossen|angefangen|begonnen|aufgehört|versprochen|vorhaben");
    }

    // Ich versuche, jeden Tag Deutsch lernen → zu lernen; Sie hat vergessen, die Rechnung zu bezahlt → zu bezahlen
    private static void zuMissing(String s, List<LearnerCheck.Tok> prev, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok a = cl.get(0), end = last(cl);
        if (cl.size() < 2 || !small(end) || LearnerCheck.persons(a, false) != 0 || a.low.matches("wie|was|wo|wann|um|ohne|statt|aber|dass|ob")
                || !wantsZu(prev, cl, w) || s.substring(end.end).trim().startsWith(",")) return;
        LearnerCheck.Tok before = cl.get(cl.size() - 2);
        if (before.low.equals("zu")) {
            // zu bezahlt; not zu kompliziert: the participle of a verb the sentence is about
            String l = LearnerCheck.lemma(end.low, w);
            if (cl.size() < 4 || l == null || w.verb(end.low) || !LearnerCheck.isParticiple(end.low, w)) return;
            out.add(LearnerCheck.issue(end, end, l, "ZU_INFINITIVE", "After „zu“ the verb is an infinitive: „" + l + "“.",
                    "بعد از «zu» فعل به شکل مصدر می‌آید: «" + l + "»."));
            return;
        }
        if (!w.verb(end.low) || LearnerCheck.isModal(end.low) || LearnerCheck.isParticiple(end.low, w)) return;
        for (int k = 0; k < cl.size() - 1; k++) {
            LearnerCheck.Tok t = cl.get(k);
            if (t.low.equals("zu") || small(t) && LearnerCheck.lemma(t.low, w) != null || LearnerCheck.persons(t, false) != 0) return;
        }
        String fix = withZu(end.low);
        String of = last(prev).text;
        out.add(LearnerCheck.issue(end, end, fix, "ZU_INFINITIVE", "After „" + of + "“ the infinitive needs „zu“: „" + fix + "“.",
                "بعد از «" + of + "» مصدر با «zu» می‌آید: «" + fix + "»."));
    }

    // Ich kann zu schwimmen → Ich kann schwimmen; Wir müssen morgen früh aufzustehen
    private static void zuAfterModal(List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        if (cl.size() < 3 || !LearnerCheck.endsWithZuInfinitive(cl, w)) return;
        LearnerCheck.Tok end = last(cl);
        boolean inside = !cl.get(cl.size() - 2).low.equals("zu");
        int from = inside ? cl.size() - 1 : cl.size() - 2, m = -1;
        for (int k = 0; k < from; k++) {
            LearnerCheck.Tok t = cl.get(k);
            if (m < 0 && t.low.matches("(kann|muss|will|soll|darf)(st)?|kannst|können|könnt|müssen|müsst|wollen|wollt|sollen|sollt|dürfen|dürft|möchte(st|n|t)?")) {
                m = k;
                continue;
            }
            // etwas zu essen; anfangen zu lernen; Lust, Zeit, Grund … zu: zu belongs to that word
            if (t.low.matches("etwas|nichts|viel|genug|was|wenig|mehr|alles|einiges|ohne|um|statt|dir|ihm|ihr|mir|uns|euch|ihnen")) return;
            if (m >= 0 && (small(t) && LearnerCheck.lemma(t.low, w) != null || big(t))) return;
        }
        if (m < 0 || m > 2 || end.low.matches("essen|trinken|tun|lesen|haben|sein")) return;
        String inf = end.low;
        if (inside) for (int i = 2; i < inf.length() - 3; i++)
            if (inf.startsWith("zu", i) && w.verb(inf.substring(0, i) + inf.substring(i + 2))) {
                inf = inf.substring(0, i) + inf.substring(i + 2);
                break;
            }
        String modal = cl.get(m).low;
        out.add(LearnerCheck.issue(cl.get(from), end, inf, "MODAL_ZU", "After „" + modal + "“ the infinitive has no „zu“: „" + inf + "“.",
                "بعد از «" + modal + "» مصدر بدون «zu» می‌آید: «" + inf + "»."));
    }

    // Kannst du mich helfen → mir; Das gehört mich; Ich danke Sie → Ihnen; Können Sie mich ein Formular geben
    private static void dativePronoun(List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        // Ich danke Sie, Wir helfen Sie
        for (int k = 2; k < cl.size(); k++)
            if (cl.get(k).text.equals("Sie") && (cl.get(k - 2).low.equals("ich") && cl.get(k - 1).low.matches("danke|helfe|gratuliere")
                    || cl.get(k - 2).low.equals("wir") && cl.get(k - 1).low.matches("danken|helfen|gratulieren"))) {
                String v = LearnerCheck.formFor(cl.get(k - 1).low, cl.get(k - 1).low.replaceAll("en?$", "en"), 1 << 3);
                out.add(LearnerCheck.issue(cl.get(k), cl.get(k), "Ihnen", "CASE_DATIVE_VERB", "„" + v + "“ takes the dative: „Ihnen“.",
                        "فعل «" + v + "» با حالت Dativ می‌آید: «Ihnen»."));
                return;
            }
        String verb = null;
        int at = -1, count = 0;
        for (int k = 0; k < cl.size(); k++) {
            LearnerCheck.Tok t = cl.get(k);
            if (k > 0 && !small(t)) continue;
            String l = LearnerCheck.lemma(t.low, w);
            if (l != null && !LearnerCheck.isModal(t.low) && !(k == 0 && w.otherWord(t.low))) {
                count++;
                verb = l;
                at = k;
            }
            if (t.low.matches("zu|sich|lassen|lässt|lasse|lass|dass")) return;
        }
        if (verb == null || count != 1) return;
        boolean one = verb.matches("helfen|danken|gehören|gratulieren|gefallen|schmecken|vertrauen|zuhören|fehlen") && !cl.get(at).low.matches("gehör|gefallen");
        boolean two = verb.matches("geben|leihen|schenken|erklären|empfehlen|erzählen");
        for (int k = 0; k < cl.size() && (one || two); k++) {
            LearnerCheck.Tok t = cl.get(k);
            String to = t.low.equals("mich") ? "mir" : t.low.equals("dich") ? "dir" : t.low.equals("ihn") ? "ihm" : null;
            if (to == null || k > 0 && LearnerCheck.RELATIVE_PREPS.contains(cl.get(k - 1).low)) continue;
            if (two) {
                if (k + 2 >= cl.size() || !cl.get(k + 1).low.matches("(ein|kein|mein|dein)(e|en)?|das|den|die") || !big(cl.get(k + 2))
                        || cl.get(k + 2).low.matches(TIME_NOUN)) continue;
                // Ich gebe ihn den Kindern, Sie zeigt ihn den Babys: ihn is the thing; only den Ball, den Brief is no dative
                Nouns.Info thing = w.noun(cl.get(k + 2).text);
                if (cl.get(k + 1).low.equals("den") && (thing == null || thing.isPlural(cl.get(k + 2).text) || !thing.genders.contains("m") || cl.get(k + 2).low.endsWith("n"))) continue;
                out.add(LearnerCheck.issue(t, t, to, "CASE_TWO_OBJECTS",
                        "With „" + verb + "“ the person is in the dative and the thing in the accusative: „" + to + "“.",
                        "با «" + verb + "» شخص در حالت Dativ می‌آید و چیز در حالت Akkusativ: «" + to + "»."));
            } else out.add(LearnerCheck.issue(t, t, to, "CASE_DATIVE_VERB", "„" + verb + "“ takes the dative: „" + to + "“.",
                    "فعل «" + verb + "» با حالت Dativ می‌آید: «" + to + "»."));
            return;
        }
    }

    // geholft → geholfen, getreffen → getroffen, gebringt → gebracht, getanzen → getanzt
    private static void participle(List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok end = last(cl);
        String x = end.low;
        if (cl.size() < 3 || !small(end) || !x.startsWith("ge") || !x.matches(".{6,}(t|en)") || w.verb(x) || w.otherWord(x) || LearnerCheck.isParticiple(x, w)) return;
        boolean aux = false;
        for (LearnerCheck.Tok t : cl) aux |= index(HABEN, t.low) >= 0 || index(HABEN_WAS, t.low) >= 0 || index(SEIN, t.low) >= 0 || index(SEIN_WAS, t.low) >= 0;
        if (!aux) return;
        String r = x.substring(2), pp = null, of = null;
        for (String c : GermanVerbs.lemmas(x.substring(0, x.length() - (x.endsWith("t") ? 1 : 2)) + "en"))
            if (w.verb(c) && LearnerCheck.isParticiple(x.substring(0, x.length() - 1) + "en", w)) {
                pp = x.substring(0, x.length() - 1) + "en";
                of = c;
            }
        if (pp == null) {
            of = w.verb(r) ? r : x.endsWith("t") && w.verb(r.substring(0, r.length() - 1) + "en") ? r.substring(0, r.length() - 1) + "en" : null;
            pp = of == null ? null : LearnerCheck.participle(of);
        }
        GermanVerbs.Parts p = of == null ? null : GermanVerbs.analyze(of);
        if (pp == null || pp.equals(x) || p != null && LearnerCheck.bothParticiples(of, p.base) || x.matches("geschaffen|gewogen|gesandt|gewandt")) return;
        out.add(LearnerCheck.issue(end, end, pp, "PARTICIPLE", "The participle of „" + of + "“ is „" + pp + "“.",
                "اسم مفعول (Partizip II) فعل «" + of + "» «" + pp + "» است."));
    }

    // Ich habe nach Hamburg gefahren → bin: fahren and fliegen with a goal and nothing one drives
    private static void movement(List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok end = last(cl);
        if (!end.low.matches("gefahren|geflogen|gelaufen|geschwommen|gelauft")) return;
        int a = -1;
        for (int k = 0; k < cl.size() - 1 && a < 0; k++) if (index(HABEN, cl.get(k).low) >= 0 || index(HABEN_WAS, cl.get(k).low) >= 0) a = k;
        if (a < 0) return;
        boolean goal = end.low.matches("gelaufen|gelauft");
        int k = 0;
        while (k < cl.size() - 1) {
            LearnerCheck.Tok t = cl.get(k);
            if (k == a || LearnerCheck.ADVERBS.contains(t.low) || LearnerCheck.TIME_WORDS.contains(t.low)
                    || t.low.matches("nicht|auch|schon|noch|nie|allein|zusammen|schnell|langsam|viel|sehr|gern|oft|direkt")) {
                k++;
                continue;
            }
            if (t.low.matches("letzte[ns]?|diese[ns]?|jede[ns]?|den|am|im|vor|um|in|an|bei|mit|ohne|seit|nach|zu|zum|zur|ins|von|vom|aus|durch|über|auf|für")) {
                int n = phrase(cl, k, w);
                if (n == 0 && k + 1 < cl.size() - 1 && (LearnerCheck.isName(cl.get(k + 1), w) || cl.get(k + 1).low.equals("hause"))) n = 2;
                if (n == 0 || t.low.matches("letzte[ns]?|diese[ns]?|jede[ns]?|den") && !cl.get(k + n - 1).low.matches("(" + TIME_NOUN + ")(e|en|n|s)?")
                        || t.low.equals("den") && cl.get(k + n - 1).low.matches("weg|strecke|kilometer|meter|stück")) return;
                if (t.low.matches("nach|zum|zur|zu|ins") && !(t.low.equals("nach") && n > 2) && !cl.get(k + n - 1).low.matches("(" + TIME_NOUN + ")(e|en|n|s)?|fuß"))
                    goal = true;
                k += n;
                continue;
            }
            int[] n = LearnerCheck.nominative(cl, k, w);
            // only the subject may stand there: before the helping verb, or right after it
            if (n == null || !(k == 0 && n[1] == a || k == a + 1 && a <= 3) || t.low.matches("das|es") && n[1] == 1) return;
            if (k == a + 1 && (a > 0 && LearnerCheck.nominative(cl, 0, w) != null || !agrees(cl.get(a), n[0], w))) return;
            k += n[1];
        }
        if (!goal) return;
        LearnerCheck.Tok aux = cl.get(a);
        int p = index(HABEN, aux.low);
        String to = p >= 0 ? SEIN[p] : SEIN_WAS[index(HABEN_WAS, aux.low)], pp = end.low.equals("gelauft") ? "gelaufen" : end.low;
        String l = pp.equals("gefahren") ? "fahren" : pp.equals("geflogen") ? "fliegen" : pp.equals("gelaufen") ? "laufen" : "schwimmen";
        out.add(LearnerCheck.issue(aux, aux, cap(aux.text, to), "PERFECT_SEIN",
                "„" + l + "“ from one place to another, without an object, forms the perfect with „sein“: „" + to + " … " + pp + "“.",
                "فعل «" + l + "» وقتی رفتن از جایی به جای دیگر را نشان می‌دهد و مفعول ندارد، Perfekt را با «sein» می‌سازد: «" + to + " … " + pp + "»."));
    }

    private static final String MEASURES = "glas|stück|kilo|gramm|liter|meter|euro|dollar|cent|prozent|grad|paar|dutzend|mal|mann|fass|sack|blatt|karton|bund"
            + "|bier|kaffee|tee|cola|wasser|wein|saft|pfund|zoll|schluck|fuß|uhr|satz|schuss|scheibe|schuh|kasten|becher|teller|tasse|flasche|franken|rial"
            + "|toman|kilogramm|zentimeter|kilometer|quadratmeter|watt|volt|quadrat|schritt|punkt|tablette|drittel|viertel|achtel|minute|stunde"
            + "|espresso|cappuccino|mokka|kakao|limonade|limo|schorle|schnaps|wodka|whisky|whiskey|likör|prosecco|sekt|pfennig|groschen|rubel|karat"
            + "|stock|dezibel|byte|zentner|hektar";

    /** Patterns of a few words side by side. */
    private static void words(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok end = last(cl);
        for (int k = 0; k < cl.size(); k++) {
            LearnerCheck.Tok t = cl.get(k), nx = k + 1 < cl.size() ? cl.get(k + 1) : null, before = k > 0 ? cl.get(k - 1) : null;
            // Ich habe 30 Jahre alt → bin
            int h = index(HABEN, t.low), hw = index(HABEN_WAS, t.low);
            if (h >= 0 || hw >= 0) {
                int j = k + 1;
                while (j < cl.size() && cl.get(j).low.matches("jetzt|schon|erst|nur|fast|ich|er|sie|du|heute|(zwei|drei|vier|fünf|sechs|sieben|acht|neun)(und)?.*|zehn|elf|zwölf|.*(zehn|zig|ßig)")) j++;
                if (j == cl.size() - 2 && cl.get(j).low.matches("jahre?") && end.low.equals("alt")) {
                    String to = h >= 0 ? SEIN[h] : SEIN_WAS[hw];
                    out.add(LearnerCheck.issue(t, t, cap(t.text, to), "SEIN_AGE", "One is an age in German, one does not have it: „" + to + " … Jahre alt“.",
                            "در آلمانی سن با فعل «sein» گفته می‌شود، نه «haben»: «" + to + " … Jahre alt»."));
                }
                nothing(s, cl, k, t, w, out);
            }
            if (nx == null) continue;
            // in Montag → am Montag
            if (t.low.matches("in|im") && nx.low.matches("(mon|diens|donners|frei|sams|sonn)tag|mittwoch|wochenende") && !(t.low.equals("in") && nx.low.equals("wochenende")))
                out.add(LearnerCheck.issue(t, t, cap(t.text, "am"), "DAY", "A day takes „am“: „am " + nx.text + "“.", "برای روزها «am» می‌آید: «am " + nx.text + "»."));
            // Letztes Woche → Letzte Woche
            if (t.low.matches("(letzt|nächst|vorig|vergangen)(e|es|er|en)") && nx.low.matches("woche|monat|jahr|sommer|winter|montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|wochenende|mal|nacht")
                    && (before == null || LearnerCheck.lemma(before.low, w) != null && small(before)) && big(nx)) {
                Nouns.Info n = w.noun(nx.text);
                String stem = t.low.replaceAll("(e|es|er|en)$", ""), g = nx.low.equals("mal") || n == null ? "n" : n.genders.get(0);
                String want = stem + (g.equals("f") ? "e" : g.equals("n") ? "es" : "en");
                if (!t.low.equals(want) && !(g.equals("m") && t.low.equals(stem + "er")) && !(t.low.equals(stem + "en") && nx.low.equals("jahr")))
                    out.add(LearnerCheck.issue(t, nx, cap(t.text, want) + " " + nx.text, "ADJECTIVE_ENDING",
                            "„" + nx.text + "“ is " + GermanArticle.GENDER_EN["mfn".indexOf(g)] + ": „" + want + " " + nx.text + "“.",
                            "اسم «" + nx.text + "» " + GermanArticle.GENDER_FA["mfn".indexOf(g)] + " است: «" + want + " " + nx.text + "»."));
            }
            // zwei Kind → zwei Kinder, drei Buchs → drei Bücher
            if (t.low.matches("zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|viele|mehrere|einige") && small(t) | k == 0 && big(nx) && !nx.afterNumber && !t.afterNumber && !nx.part
                    && (before == null || small(before) && !before.low.matches("um|gegen|ab|bis|seit|nach|vor|halb|von|zwischen|punkt|kurz|zu|mal"))) number(cl, k, w, out);
            // seit zwei Jahre → Jahren, mit drei Kinder → Kindern
            if (before != null && small(t) && t.low.matches("zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|elf|zwölf|zwanzig|viele|einige") && big(nx) && !nx.part && !t.afterNumber && !nx.afterNumber) {
                boolean always = before.low.matches("mit|nach|seit|von|aus|bei"), time = before.low.matches("vor|in") && nx.text.matches("Jahre|Tage|Monate");
                Nouns.Info n = always || time ? w.noun(nx.text) : null;
                if (n == null) n = always || time ? w.pluralNoun(nx.text) : null;
                boolean many = n != null && n.isPlural(nx.text) && !nx.text.equals(n.noun) && nx.text.matches(".*(e|er|el)");
                if (many && (nx == end || !cl.get(k + 2).low.matches("alt.*|lang.*|jung.*|älter.*|jünger.*|später|früher|hoh.*|tief.*|weit.*")))
                    out.add(LearnerCheck.issue(nx, nx, nx.text + "n", "CASE_PREP_DATIVE", "„" + before.low + "“ takes the dative here, and a plural gets an -n in it: „" + before.low + " " + t.low + " " + nx.text + "n“.",
                            "«" + before.low + "» اینجا Dativ می‌خواهد و اسم جمع در Dativ یک n می‌گیرد: «" + before.low + " " + t.low + " " + nx.text + "n»."));
            }
            // Ich gehe zu Hause → nach Hause, Ich bleibe nach Hause → zu Hause
            if (nx == end && nx.low.equals("hause") && t.low.matches("zu|nach")) home(cl, k, w, out);
            reflexive(cl, k, w, out);
            // Ich freue mich für den Urlaub → auf
            if (k > 1 && t.low.equals("für") && before.low.matches("mich|dich|sich|uns|euch") && cl.get(k - 2).low.matches("freu(e|st|t|en)") && k + 2 < cl.size()
                    && cl.get(k + 2).low.matches("wochenende|urlaub|ferien|sommer|winter|reise|party|konzert|feiertage"))
                out.add(LearnerCheck.issue(t, t, "auf", "VERB_PREPOSITION", "To look forward to something is „sich freuen auf“: „auf " + text(s, cl, k + 1, k + 2) + "“.",
                        "برای چیزی که در پیش است «sich freuen auf» می‌آید: «auf " + text(s, cl, k + 1, k + 2) + "»."));
            // Er hat Angst von Hunden → vor
            if (k > 0 && t.low.equals("von") && before.text.equals("Angst") && nx == end && big(nx) && has(cl, k))
                out.add(LearnerCheck.issue(t, t, "vor", "VERB_PREPOSITION", "One has „Angst vor“ something: „Angst vor " + nx.text + "“.",
                        "ترس از چیزی «Angst vor» است: «Angst vor " + nx.text + "»."));
            // Ich rufe an dich morgen → Ich rufe dich morgen an
            if (t.low.matches("ruf(e|st|t|en)") && nx.low.equals("an") && k + 2 < cl.size() && !end.low.equals("an") && !end.low.equals("zurück")
                    && cl.get(k + 2).low.matches("mich|dich|ihn|sie|euch|uns|(mein|dein|sein|unser)(e|en)")) {
                String rest = text(s, cl, k + 2, cl.size() - 1);
                out.add(LearnerCheck.issue(nx, end, rest + " an", "SEPARABLE", "„anrufen“ is separable: in a main clause „an“ goes to the end.",
                        "فعل «anrufen» جداشدنی است. در جمله‌ی اصلی «an» به آخر جمله می‌رود."));
            }
            // Ich brauche neue Handy → ein neues Handy
            if (k > 0 && big(nx) && small(t) && t.low.endsWith("e") && before.low.matches("(brauch|kauf|such|hab|möcht)(e|st|t|en)|hat|will") && w.adjective(t.low.substring(0, t.low.length() - 1))
                    && !t.low.matches("deutsche|englische|nächste|letzte")) {
                Nouns.Info n = w.noun(nx.text);
                if (n != null && nx.text.equals(n.noun) && !n.plural().isEmpty() && !n.isPlural(nx.text) && n.genders.size() == 1 && !n.genders.get(0).equals("f")
                        && w.pluralNoun(nx.text) == null && !LearnerCheck.adjectiveNoun(nx.text, w) && !(k + 2 < cl.size() && big(cl.get(k + 2)))) {
                    boolean m = n.genders.get(0).equals("m");
                    String fix = (m ? "einen " : "ein ") + GermanCase.adjStem(t.low, w) + (m ? "en " : "es ") + nx.text;
                    out.add(LearnerCheck.issue(t, nx, fix, "ARTICLE_MISSING", "One thing one can count needs an article: „" + fix + "“.",
                            "اسم مفردِ قابل شمارش حرف تعریف می‌خواهد: «" + fix + "»."));
                }
            }
        }
        goal(s, cl, w, out);
        // Sie ist größer wie ich → als ich; not: immer größer wie …
        for (int k = 1; k + 1 < cl.size(); k++)
            if (cl.get(k).low.equals("wie") && cl.get(k - 1).low.matches("größer|kleiner|älter|jünger|besser|schlechter|schöner|teurer|billiger|schneller|langsamer|länger|kürzer|höher|stärker|schwerer|leichter|ärmer|reicher|klüger")
                    && (k < 2 || !cl.get(k - 2).low.matches("immer|so|genauso|ebenso|wieder")))
                out.add(LearnerCheck.issue(cl.get(k), cl.get(k), "als", "COMPARE", "After a comparative like „" + cl.get(k - 1).low + "“ comes „als“; „wie“ goes with „so … wie“.",
                        "بعد از صفت تفضیلی مثل «" + cl.get(k - 1).low + "» کلمه‌ی «als» می‌آید؛ «wie» با «so … wie» به کار می‌رود."));
        // Er ist größer als mir → als ich
        if (cl.size() >= 4 && cl.get(cl.size() - 2).low.equals("als") && end.low.matches("mir|mich|dir|dich|ihm|ihn")) {
            int[] n = LearnerCheck.nominative(cl, 0, w);
            int k = n == null ? -1 : n[1];
            if (k > 0 && agrees(cl.get(k), n[0], w) && (index(SEIN, cl.get(k).low) >= 0 || index(SEIN_WAS, cl.get(k).low) >= 0)) {
                int j = k + 1;
                while (j < cl.size() - 2 && cl.get(j).low.matches("viel|noch|etwas|nicht|auch|deutlich")) j++;
                String to = end.low.startsWith("m") ? "ich" : end.low.startsWith("d") ? "du" : "er";
                // Das ist mir wichtiger als dir: there the dative is right, and words of feeling may have one too
                if (j == cl.size() - 3 && cl.get(j).low.endsWith("er") && !cl.get(j).low.matches("wichtiger|lieber|näher|ähnlicher|angenehmer|fremder|bekannter|egaler|treuer"))
                    out.add(LearnerCheck.issue(end, end, to, "COMPARE", "After „als“ stands the same case as the subject's: „als " + to + "“.",
                            "بعد از «als» همان حالت فاعل می‌آید: «als " + to + "»."));
            }
        }
        // Bitte ausschalten Sie das Handy → schalten Sie das Handy aus; Ich nicht verstehe das
        int v = cl.get(0).low.equals("bitte") ? 1 : 0;
        if (v + 2 < cl.size() && cl.get(v + 1).text.equals("Sie") && w.verb(cl.get(v).low)) {
            GermanVerbs.Parts p = GermanVerbs.analyze(cl.get(v).low);
            if (p != null && !p.sep.isEmpty() && cl.get(v).low.startsWith(p.sep) && !(small(end) && end.low.equals(p.sep))) {
                String base = cl.get(v).low.substring(p.sep.length()), rest = text(s, cl, v + 1, cl.size() - 1);
                out.add(LearnerCheck.issue(cl.get(v), end, cap(cl.get(v).text, base) + " " + rest + " " + p.sep, "SEPARABLE",
                        "„" + cl.get(v).low + "“ is separable: with „Sie“, „" + p.sep + "“ goes to the end.",
                        "فعل «" + cl.get(v).low + "» جداشدنی است؛ در درخواست با «Sie» بخش «" + p.sep + "» به آخر می‌رود."));
            }
        }
        notFirst(s, cl, w, out);
    }

    private static boolean has(List<LearnerCheck.Tok> cl, int to) {
        for (int k = 0; k < to; k++) if (index(HABEN, cl.get(k).low) >= 0 || index(HABEN_WAS, cl.get(k).low) >= 0) return true;
        return false;
    }

    private static final String GOING = "gehen|fahren|kommen|laufen|fliegen|reisen", CITY = "berlin|hamburg|münchen|köln|frankfurt|stuttgart|düsseldorf|leipzig"
            + "|dresden|bremen|hannover|bonn|wien|graz|salzburg|zürich|bern|basel|genf|teheran|isfahan|schiras|tabriz|maschhad|paris|london|rom|madrid|istanbul"
            + "|deutschland|österreich|italien|spanien|frankreich|england|kanada|amerika|europa";

    /** Things one puts somewhere (das Buch auf den Tisch legen). */
    private static final String CARRIED = "(wörter|koch|tage)?buch|bücher|hefte?|handy|telefon|laptop|tablet|computer|gläser|.*glas|tassen?|teller|.*flaschen?|.*vasen?|.*lampen?|blumen|.*schlüssel"
            + "|brille|.*tasche|.*zeitung|briefe?|.*jacke|hemd|kleid|mantel|.*schuhe|bleistift|stifte?|kuli|stuhl|stühle|koffer|rucksack|geld|papiere?|kissen|messer|gabel|löffel|besteck"
            + "|geschirr|.*brot|.*milch|butter|käse|obst|.*topf|.*pfanne|.*schüssel|kiste|karton|paket|kinderwagen|fahrrad|rad|korb|schirm|regenschirm|spielzeug|ball|puppe|bild|foto";

    /** Where one goes: nach Schule → zur Schule, in Kino → ins Kino, zu Berlin → nach Berlin; legen … auf dem Tisch → auf den Tisch. */
    private static void goal(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        String verb = null;
        for (int k = 0; k < cl.size(); k++) {
            LearnerCheck.Tok t = cl.get(k);
            if (!small(t) && k > 0) continue;
            String l = LearnerCheck.lemma(t.low, w);
            if (l == null) for (String c : GermanVerbs.lemmas(t.low)) if (w.verb(c) && t.low.equals(LearnerCheck.participle(c))) l = c;
            if (l != null && !LearnerCheck.isModal(t.low) && !l.matches("haben|sein|werden")) verb = verb == null || verb.equals(l) ? l : "";
        }
        if (verb == null || cl.get(cl.size() - 1).low.matches("ab|weg|hin|fest|bereit|auf|vor|aus|um|zurück|zusammen")) return;
        for (int k = 1; k + 1 < cl.size(); k++) {
            LearnerCheck.Tok p = cl.get(k), n = cl.get(k + 1);
            boolean last = k + 2 == cl.size() || k + 3 == cl.size() && small(last(cl)) && LearnerCheck.lemma(last(cl).low, w) != null
                    || k + 3 == cl.size() && LearnerCheck.isParticiple(last(cl).low, w);
            if (verb.matches(GOING) && last && small(p)) {
                String to = null;
                if (p.low.equals("nach")) to = n.text.matches("Schule|Arbeit|Bank|Post|Apotheke|Universität") ? "zur" : n.text.matches("Arzt|Bahnhof|Supermarkt|Flughafen|Zahnarzt|Bäcker") ? "zum"
                        : n.text.matches("Kino|Büro|Theater|Krankenhaus|Restaurant") ? "ins" : null;
                else if (p.low.equals("in") && n.text.matches("Kino|Büro|Theater|Krankenhaus|Restaurant|Museum|Café|Schwimmbad|Hotel|Bett")) to = "ins";
                // Das Saarland kam zu Deutschland: only people go there
                else if (p.low.equals("zu") && n.low.matches(CITY) && (cl.get(0).low.matches("ich|du|er|wir|man") || cl.get(k - 1).low.matches("ich|du|er|wir|man")
                        || !verb.matches("kommen|gehen"))) to = "nach";
                if (to != null) {
                    out.add(LearnerCheck.issue(p, p, to, "GOAL", "Here one goes „" + to + " " + n.text + "“.", "اینجا «" + to + " " + n.text + "» گفته می‌شود."));
                    return;
                }
            }
            // Ich lege das Buch auf dem Tisch: only at the clause's end and after a thing one can carry, which has to go
            // somewhere; not eine Frage in der Stunde, die Weichen in der Politik stellen, die Karten auf dem Sofa legen
            if (verb.matches("legen|stellen|setzen") && p.low.matches("auf|in|an|unter|neben|hinter") && k + 3 >= cl.size() - 1 && k > 2 && n.low.matches("dem|der")
                    && cl.get(k - 1).low.matches(CARRIED) && !LearnerCheck.RELATIVE_PREPS.contains(cl.get(k - 3).low)) {
                GermanCase.Np np = GermanCase.np(cl, k + 1, w);
                if (np == null || np.noun != cl.size() - 1 && !(np.noun == cl.size() - 2 && LearnerCheck.isParticiple(last(cl).low, w)) || !big(cl.get(k - 1)) || np.noun != k + 2) return;
                if (n.low.equals("der") && np.gender != 1 || n.low.equals("dem") && np.gender != 0 && np.gender != 2) return;
                String art = np.gender == 0 ? "den" : np.gender == 1 ? "die" : "das";
                out.add(LearnerCheck.issue(n, cl.get(np.noun), art + " " + cl.get(np.noun).text, "CASE_PLACE",
                        "„" + verb + "“ says where to: „" + p.low + "“ then takes the accusative: „" + art + " " + cl.get(np.noun).text + "“.",
                        "فعل «" + verb + "» مقصد را نشان می‌دهد؛ پس بعد از «" + p.low + "» حالت Akkusativ می‌آید: «" + art + " " + cl.get(np.noun).text + "»."));
                return;
            }
        }
    }

    // Ich habe nicht Geld → kein Geld
    private static void nothing(String s, List<LearnerCheck.Tok> cl, int k, LearnerCheck.Tok have, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok end = last(cl), no = cl.get(cl.size() - 2 < 0 ? 0 : cl.size() - 2);
        if (cl.size() < 3 || !no.low.equals("nicht") || k >= cl.size() - 2 || s.substring(end.end).contains("sondern")) return;
        if (!end.text.matches("Geld|Zeit|Hunger|Durst|Lust|Kinder|Auto|Hund|Katze|Handy|Computer|Arbeit|Job|Freunde|Geschwister|Wohnung|Haus|Bruder|Schwester|Probleme|Problem|Idee|Fahrrad|Kaffee|Brot|Bücher|Buch")) return;
        Nouns.Info n = w.noun(end.text);
        boolean many = end.text.matches("Kinder|Freunde|Geschwister|Probleme|Bücher");
        if (n == null && !many) return;
        String to = many || n.genders.contains("f") ? "keine" : n.genders.contains("m") ? "keinen" : "kein";
        out.add(LearnerCheck.issue(no, end, to + " " + end.text, "NEGATION", "A noun without an article is made negative with „kein“: „" + to + " " + end.text + "“.",
                "اسم بدون حرف تعریف با «kein» منفی می‌شود: «" + to + " " + end.text + "»."));
    }

    private static void number(List<LearnerCheck.Tok> cl, int k, LearnerCheck.Words w, List<Exercises.Issue> out) {
        LearnerCheck.Tok t = cl.get(k), nx = cl.get(k + 1);
        Nouns.Info n = nx.text.equals("Buchs") ? null : w.noun(nx.text);
        if (n == null && nx.text.endsWith("s")) {
            n = w.noun(nx.text.substring(0, nx.text.length() - 1));                              // drei Buchs
            if (n != null) for (String p : n.plurals) if (p.endsWith("s")) return;
        }
        if (n == null || n.pluralOnly || n.isPlural(nx.text) || n.plural().isEmpty() || w.pluralNoun(nx.text) != null || w.verb(nx.low)
                || nx.low.matches("(.*)?(" + MEASURES + ")") && !nx.low.equals("tasse") && !nx.low.equals("flasche") && !nx.low.equals("stunde") && !nx.low.equals("minute")
                || nx.low.matches("nomen|zeit|arbeit|geld|musik|hilfe|erfahrung|obst|gemüse|lust|spaß|glück|liebe|post|besuch|verkehr|stress|schnee|regen|sport|werbung")
                || k + 2 < cl.size() && big(cl.get(k + 2)) || LearnerCheck.adjectiveNoun(nx.text, w)) return;
        // Das hat einige Mühe gekostet: "some", with a feminine noun in the singular; Zwei Pizza, bitte: an order
        if (t.low.equals("einige") && n.genders.contains("f") || k == 0 && (cl.size() == 2 || last(cl).low.equals("bitte"))) return;
        String pl = n.plural();
        // mit zwei Kindern
        for (int j = Math.max(0, k - 2); j < k; j++) if (cl.get(j).low.matches("mit|von|bei|aus|nach|zu|seit|den|in|an|auf|vor|unter|zwischen|neben|hinter|über")) return;
        out.add(LearnerCheck.issue(nx, nx, pl, "NUMBER", "After „" + t.low + "“ comes the plural: „" + t.low + " " + pl + "“.",
                "بعد از «" + t.low + "» اسم جمع می‌آید: «" + t.low + " " + pl + "»."));
    }

    private static void home(List<LearnerCheck.Tok> cl, int k, LearnerCheck.Words w, List<Exercises.Issue> out) {
        boolean zu = cl.get(k).low.equals("zu");
        int[] n = LearnerCheck.nominative(cl, 0, w);
        int v = n == null ? -1 : n[1];
        if (v < 0 || v >= k || cl.get(0).low.matches("das|es") || !agrees(cl.get(v), n[0], w)) return;
        String l = LearnerCheck.lemma(cl.get(v).low, w);
        if (!(zu ? "gehen" : "bleiben").equals(l)) return;
        for (int j = v + 1; j < k; j++) if (!LearnerCheck.ADVERBS.contains(cl.get(j).low) && !LearnerCheck.TIME_WORDS.contains(cl.get(j).low) && !cl.get(j).low.equals("nicht")) return;
        String to = zu ? "nach" : "zu";
        out.add(LearnerCheck.issue(cl.get(k), cl.get(k), to, "HOME", zu ? "„zu Hause“ is where one is; to go there is „nach Hause“."
                : "„nach Hause“ is where one goes; to be or stay there is „zu Hause“.",
                zu ? "«zu Hause» یعنی در خانه؛ برای رفتن به خانه «nach Hause» گفته می‌شود." : "«nach Hause» یعنی به خانه؛ برای بودن یا ماندن در خانه «zu Hause» گفته می‌شود."));
    }

    // Ich interessiere für Musik → Ich interessiere mich für Musik
    private static void reflexive(List<LearnerCheck.Tok> cl, int k, LearnerCheck.Words w, List<Exercises.Issue> out) {
        if (k < 1 || k + 2 > cl.size() - 1) return;
        String v = cl.get(k).low, p = cl.get(k + 1).low;
        if (!(v.matches("interessier(e|st|t|en)") && p.equals("für") || v.matches("freu(e|st|t|en)") && p.matches("auf|über") || v.matches("kümmer(e|st|t|n)|kümmre") && p.equals("um")
                || v.matches("bedank(e|st|t|en)") && p.equals("für") || v.matches("beschwer(e|st|t|en)") && p.equals("über"))) return;
        String sub = cl.get(k - 1).low;
        int[] n = LearnerCheck.nominative(cl, k - 1, w);
        if (k > 1 && !(n != null && n[1] == 1)) n = LearnerCheck.nominative(cl, 0, w);
        if (n == null || k - 1 > 0 && n[1] != k) return;
        String self = sub.equals("ich") ? "mich" : sub.equals("du") ? "dich" : sub.equals("wir") ? "uns" : sub.equals("ihr") ? "euch" : "sich";
        out.add(LearnerCheck.issue(cl.get(k), cl.get(k), cl.get(k).text + " " + self, "REFLEXIVE", "This verb needs „sich“: „" + v + " " + self + " " + p + "“.",
                "این فعل انعکاسی است و «sich» می‌خواهد: «" + v + " " + self + " " + p + "»."));
    }

    // Ich nicht verstehe das → Ich verstehe das nicht
    private static void notFirst(String s, List<LearnerCheck.Tok> cl, LearnerCheck.Words w, List<Exercises.Issue> out) {
        if (cl.size() < 3 || !cl.get(1).low.equals("nicht") || !LearnerCheck.opensSentence(s, cl.get(0).start)) return;
        int p = LearnerCheck.persons(cl.get(0), false);
        LearnerCheck.Tok v = cl.get(2), end = last(cl);
        if (p == 0 || !agrees(v, p, w) || !sure(v, w) && LearnerCheck.lemma(v.low, w) == null) return;
        String fix;
        if (cl.size() == 3) fix = v.low + " nicht";
        else if (cl.size() == 4 && cl.get(3).low.matches("das|es|dich|dir|ihn|ihm|sie|euch|ihnen|Sie|Ihnen")) fix = v.low + " " + cl.get(3).text + " nicht";
        else if (LearnerCheck.RELATIVE_PREPS.contains(cl.get(3).low) || cl.get(3).low.matches("im|am|ins|zum|zur|gern|gut|viel") || small(end) && LearnerCheck.isModal(v.low) && w.verb(end.low) && cl.size() == 4)
            fix = v.low + " nicht " + text(s, cl, 3, cl.size() - 1);
        else return;
        out.add(LearnerCheck.issue(cl.get(1), cl.size() == 4 && !fix.contains("nicht " + end.text) ? end : cl.size() == 3 ? v : end, fix, "NEGATION",
                "The verb comes second, before „nicht“: „" + cl.get(0).text + " " + fix + "“.", "فعل در جایگاه دوم، پیش از «nicht» می‌آید: «" + cl.get(0).text + " " + fix + "»."));
    }
}
