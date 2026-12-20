package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a learner's text for a {@link WritingTasks.Task} probably has and lacks: each point to write about (found
 * by its cue words in any of their forms), the opening and closing a letter of its kind needs, one form of
 * address (du or Sie) throughout, and the length. These are plain checks, each said on its own: no exam mark is
 * made up from them. A point "found" means a cue word is there, not that it is answered well, so the screen says
 * "probably". Pure Java.
 */
final class WritingCheck {
    private WritingCheck() {
    }

    /** Words as an exam counts them: everything between spaces that has a letter or a digit ("z. B." is two). */
    static int words(String text) {
        if (text == null) return 0;
        int n = 0;
        for (String w : text.trim().split("\\s+")) {
            for (int i = 0; i < w.length(); i++) {
                if (Character.isLetterOrDigit(w.charAt(i))) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ points

    /** For each point of the task: whether a cue word for it is in the text (probably written about). */
    static boolean[] covered(WritingTasks.Task task, String text) {
        boolean[] out = new boolean[task.points.size()];
        Text t = new Text(text == null ? "" : text, task.lang);
        for (int i = 0; i < out.length; i++) {
            for (String cue : task.points.get(i).cues) {
                if (t.has(cue)) {
                    out[i] = true;
                    break;
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ useful phrases

    /**
     * For each useful phrase of the task: whether the text uses it. A phrase's parts between "…" (the places
     * the writer fills in) must each be in the text, word after word (a word may take an ending, as for the
     * points); a part of a single short word ("Uhr" in "um … Uhr") only counts with a longer part beside it.
     */
    static boolean[] phrasesUsed(WritingTasks.Task task, String text) {
        boolean[] out = new boolean[task.phrases.size()];
        Text t = new Text(text == null ? "" : text, task.lang);
        for (int i = 0; i < out.length; i++) out[i] = usesPhrase(t, task.phrases.get(i).text);
        return out;
    }

    /** How many of {@link #phrasesUsed} are true. */
    static int phrasesUsedCount(WritingTasks.Task task, String text) {
        int n = 0;
        for (boolean b : phrasesUsed(task, text)) if (b) n++;
        return n;
    }

    private static boolean usesPhrase(Text t, String phrase) {
        boolean any = false;
        for (String part : phrase.split("…|\\.\\.\\.")) {
            List<String> ws = new ArrayList<>();
            Matcher m = WORD.matcher(part);
            while (m.find()) ws.add(low(m.group()));
            if (ws.isEmpty()) continue;
            if (ws.size() == 1 && ws.get(0).length() < 4 && phrase.contains("…")) continue;   // "Uhr", "in"
            if (!t.phrase(String.join(" ", ws))) return false;
            any = true;
        }
        return any;
    }

    /** Endings a cue word may take in a text: Termin → Termine, Terminen; freundlich → freundlichen. */
    private static final String[] DE_ENDINGS = {"e", "en", "n", "s", "es", "er", "ern", "em", "st", "t", "et", "ste", "sten"};
    private static final String[] EN_ENDINGS = {"s", "es", "ed", "d", "ing", "er", "est", "ly"};
    private static final String[] DE_SHORT = {"e", "en", "n", "s", "es", "er"};
    private static final String[] EN_SHORT = {"s", "es"};
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’-][\\p{L}\\p{N}]+)*");

    /** A text prepared for looking up cues: its words (lower case), its sentences and the verbs' lemmas. */
    private static final class Text {
        final Lang lang;
        final String raw;
        final List<String> words = new ArrayList<>();
        final List<String> sentences = new ArrayList<>();
        final Map<String, List<String>> lemmas = new HashMap<>();

        Text(String raw, Lang lang) {
            this.raw = raw;
            this.lang = lang;
            Matcher m = WORD.matcher(raw);
            while (m.find()) words.add(low(m.group()));
            for (String s : raw.split("(?<=[.!?:;])\\s+|\\n+")) if (!s.trim().isEmpty()) sentences.add(s.trim());
        }

        List<String> lemmasOf(String w) {
            return lemmas.computeIfAbsent(w, k -> {
                List<String> out = new ArrayList<>();
                if (lang == Lang.DE) out.addAll(GermanVerbs.lemmas(k));
                else {
                    String l = EnglishVerbs.lemma(k);
                    if (l != null) out.add(l);
                }
                return out;
            });
        }

        boolean has(String cue) {
            String c = low(cue.trim());
            if (c.isEmpty()) return false;
            if (c.contains(" ")) return phrase(c) || verbForms(cue.trim());
            for (String w : words) if (sameWord(c, w)) return true;
            return verbForms(cue.trim());
        }

        /** A phrase cue ("letzte woche", "look forward"): its words one after another, each with any ending. */
        private boolean phrase(String c) {
            String[] p = c.split("\\s+");
            for (int i = 0; i + p.length <= words.size(); i++) {
                boolean ok = true;
                for (int k = 0; k < p.length && ok; k++) {
                    String w = words.get(i + k);
                    ok = sameWord(p[k], w);
                }
                if (ok) return true;
            }
            return false;
        }

        private boolean sameWord(String cue, String w) {
            if (w.equals(cue)) return true;
            // a word of one or two letters takes no ending ("I" is not "is")
            if (cue.length() < 3) return false;
            // a short cue takes only a plural ending: "car" is not "caring", "on" is not "only"
            String[] endings = cue.length() < 4 ? (lang == Lang.DE ? DE_SHORT : EN_SHORT) : lang == Lang.DE ? DE_ENDINGS : EN_ENDINGS;
            if (w.startsWith(cue)) {
                String end = w.substring(cue.length());
                for (String e : endings) if (end.equals(e)) return true;
            }
            // a German plural with an umlaut (Stadt → Städte, Buch → Bücher)
            if (lang == Lang.DE && w.length() > cue.length()) {
                String fw = fold(w), fc = fold(cue);
                if (!fw.equals(w) && fw.startsWith(fc)) {
                    String end = fw.substring(fc.length());
                    for (String e : endings) if (end.equals(e)) return true;
                }
            }
            // a German cue ending in -e takes -n, -r, -s without it doubled (Grüße → Grüßen, nette → netter)
            if (cue.length() > 3 && cue.endsWith("e") && w.length() == cue.length() + 1 && w.startsWith(cue)) return true;
            // English stems that drop or double a letter (arrive → arriving, plan → planned)
            if (lang == Lang.EN && cue.length() > 2) {
                for (String w2 : lemmasOf(w)) if (w2.equals(cue)) return true;
            }
            return false;
        }

        /** A verb cue in any form, also split (einladen: "Ich lade dich ein", eingeladen, einzuladen). */
        private boolean verbForms(String cue) {
            String c = low(cue);
            boolean german = lang == Lang.DE;
            // German verbs are written in lower case (nouns are not); English: any single word or phrasal verb
            if (german && (!cue.equals(c) || !c.matches("(sich )?[a-zäöüß]+(en|ern|eln|n)"))) return false;
            String inf = c.replaceFirst("^(sich|to) ", "");
            if (german && !inf.contains(" ")) {
                for (String w : words) if (lemmasOf(w).contains(inf)) return true;
            }
            Conjugation conj = german ? GermanVerbs.conjugate(inf) : EnglishVerbs.conjugate(inf);
            if (conj == null) return false;
            List<List<String>> forms = Usage.verbForms(conj);
            for (String s : sentences) if (!Usage.find(s, forms).isEmpty()) return true;
            return false;
        }
    }

    private static String fold(String s) {
        return s.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u');
    }

    private static String low(String s) {
        return s.toLowerCase(Locale.ROOT).replace('’', '\'');
    }

    // ------------------------------------------------------------------ form

    static final String OPENING = "opening", CLOSING = "closing", ADDRESS = "address", LENGTH = "length";

    /** One check of the text's form: what is checked, whether it is right, and what a fix would be. */
    static final class Check {
        final String what;
        final boolean ok;
        /** For the screen: the openings or closings expected ("Sehr geehrte …"), or the numbers of a length. */
        final String hint;

        Check(String what, boolean ok, String hint) {
            this.what = what;
            this.ok = ok;
            this.hint = hint;
        }
    }

    private static final Pattern DE_FORMAL_OPEN = Pattern.compile("^(sehr geehrte[rs]?\\b|guten tag\\b)");
    private static final Pattern DE_INFORMAL_OPEN = Pattern.compile("^(liebe[rs]?\\b|hallo\\b|hi\\b|hey\\b|servus\\b|moin\\b)");
    // a closing starts a line or follows the last sentence on the same line ("… Ich freue mich. Liebe Grüße,
    // Lena"); a short one that is also a normal word (dein, love, best) only starts a line
    private static final Pattern DE_FORMAL_CLOSE = close("",
            "mit freundlichen grü(?:ß|ss)en|freundliche grü(?:ß|ss)e|mit besten grü(?:ß|ss)en|beste grü(?:ß|ss)e|viele grü(?:ß|ss)e|mit herzlichen grü(?:ß|ss)en");
    private static final Pattern DE_INFORMAL_CLOSE = close("dein[e]?\\b|lg\\b",
            "viele grü(?:ß|ss)e|liebe grü(?:ß|ss)e|herzliche grü(?:ß|ss)e|ganz liebe grü(?:ß|ss)e|grü(?:ß|ss)e|bis bald|bis dann|bis später|"
                    + "alles liebe|mach['’]s gut");
    private static final Pattern EN_FORMAL_OPEN = Pattern.compile("^(dear\\b|to whom it may concern\\b)");
    private static final Pattern EN_INFORMAL_OPEN = Pattern.compile("^(dear\\b|hi\\b|hello\\b|hey\\b)");
    private static final Pattern EN_FORMAL_CLOSE = close("",
            "yours sincerely|yours faithfully|sincerely|kind regards|best regards|regards|yours truly");
    private static final Pattern EN_INFORMAL_CLOSE = close("love\\b|best\\b|bye\\b|xx\\b",
            "best wishes|all the best|see you|take care|cheers|speak soon|talk soon|lots of love");

    private static Pattern close(String lineOnly, String any) {
        String dash = "[-–—•*]?\\s*";
        return Pattern.compile("(?m)(?:^\\s*" + dash + "(?:" + (lineOnly.isEmpty() ? "" : lineOnly + "|") + any + ")"
                + "|[.!?]\\s+" + dash + "(?:" + any + "))");
    }

    /**
     * The form of the text for the task's kind: the opening and closing of a letter (formal and informal; an
     * opinion and a short note have none to check), du or Sie throughout (German), and the length.
     */
    static List<Check> form(WritingTasks.Task task, String text) {
        String t = text == null ? "" : text.trim();
        List<Check> out = new ArrayList<>();
        boolean de = task.lang == Lang.DE;
        boolean formal = task.kind.equals(WritingTasks.FORMAL), informal = task.kind.equals(WritingTasks.INFORMAL);
        if (formal || informal) {
            String first = low(openingLine(t));
            Pattern open = de ? (formal ? DE_FORMAL_OPEN : DE_INFORMAL_OPEN) : (formal ? EN_FORMAL_OPEN : EN_INFORMAL_OPEN);
            out.add(new Check(OPENING, open.matcher(first).find(), de
                    ? (formal ? "Sehr geehrte Frau …, / Sehr geehrter Herr …, / Sehr geehrte Damen und Herren," : "Liebe …, / Lieber …, / Hallo …,")
                    : (formal ? "Dear Mr/Ms …, / Dear Sir or Madam," : "Hi …, / Dear …,")));
            String end = low(lastLines(t, 3));
            Pattern close = de ? (formal ? DE_FORMAL_CLOSE : DE_INFORMAL_CLOSE) : (formal ? EN_FORMAL_CLOSE : EN_INFORMAL_CLOSE);
            out.add(new Check(CLOSING, close.matcher(end).find(), de
                    ? (formal ? "Mit freundlichen Grüßen" : "Viele Grüße / Liebe Grüße")
                    : (formal ? "Yours sincerely / Kind regards" : "Best wishes / See you soon")));
        }
        if (de) {
            int du = duForms(t), sie = sieForms(t);
            boolean ok = formal ? du == 0 : informal ? sie == 0 : du == 0 || sie == 0;
            String hint = formal ? "Sie" : informal ? "du" : du >= sie ? "du" : "Sie";
            out.add(new Check(ADDRESS, ok, hint));
        }
        int n = words(t);
        out.add(new Check(LENGTH, n >= task.minWords && n <= task.maxWords(), n + "/" + task.minWords + "/" + task.maxWords()));
        return out;
    }

    /** A subject line (Betreff: …, Subject: …) a letter may start with, before its greeting. */
    private static final Pattern SUBJECT_LINE = Pattern.compile("(?i)^(betreff|betr\\.|subject|re|aw|fwd?)\\s*:.*");
    private static final String MONTH = "(jan|feb|mär|mar|apr|mai|may|jun|jul|aug|sep|okt|oct|nov|dez|dec)\\p{L}*\\.?";
    /** A date line (Berlin, 03.02.2027; 3. März 2027; March 3, 2027; 2027-03-03), short. */
    private static final Pattern DATE_LINE = Pattern.compile("(?i).*(\\d{1,2}\\.\\s*\\d{1,2}\\.\\s*\\d{2,4}"
            + "|\\d{1,2}(\\.|st|nd|rd|th)?\\s+" + MONTH + ",?\\s+\\d{4}|" + MONTH + "\\s+\\d{1,2}(st|nd|rd|th)?,?\\s+\\d{4}"
            + "|\\d{4}-\\d{2}-\\d{2}).*");

    /**
     * The line with the letter's greeting: the first one, after a subject line or a date line at the top if
     * there are (Betreff: Kündigung, then Sehr geehrte Damen und Herren,).
     */
    static String openingLine(String t) {
        for (String l : t.split("\n")) {
            String x = l.trim();
            if (x.isEmpty()) continue;
            if (SUBJECT_LINE.matcher(x).matches() || x.length() <= 40 && DATE_LINE.matcher(x).matches()) continue;
            return x;
        }
        return "";
    }

    /** The last {@code n} lines that are not empty (a closing and the name under it). */
    private static String lastLines(String t, int n) {
        String[] ls = t.split("\n");
        List<String> got = new ArrayList<>();
        for (int i = ls.length - 1; i >= 0 && got.size() < n; i--) if (!ls[i].trim().isEmpty()) got.add(ls[i].trim());
        Collections.reverse(got);
        return String.join("\n", got);
    }

    /** du and its forms (the plural ihr / euch is left out: "ihr" is also "her", and a letter may greet two). */
    private static final Pattern DU = Pattern.compile("(?i)\\b(du|dich|dir|dein|deine|deinen|deinem|deiner|deines)\\b");
    private static final Pattern SIE = Pattern.compile("\\b(Sie|Ihnen|Ihr|Ihre|Ihren|Ihrem|Ihrer|Ihres)\\b");

    private static int duForms(String t) {
        int n = 0;
        Matcher m = DU.matcher(t);
        while (m.find()) n++;
        return n;
    }

    /** Sie-forms written with a capital letter inside a sentence (at a sentence's start "Sie" may be she/they). */
    private static int sieForms(String t) {
        int n = 0;
        Matcher m = SIE.matcher(t);
        while (m.find()) if (!startsSentence(t, m.start())) n++;
        return n;
    }

    private static boolean startsSentence(String t, int at) {
        int i = at - 1;
        // spaces, quotes and brackets before it, then a sentence end (or a quotation's start: Er sagte: „Sie …")
        boolean quote = false;
        while (i >= 0 && " \t\r\"„“”»«‚‘'(".indexOf(t.charAt(i)) >= 0) {
            if ("„“»«\"".indexOf(t.charAt(i)) >= 0) quote = true;
            i--;
        }
        return quote || i < 0 || ".!?:…\n".indexOf(t.charAt(i)) >= 0;
    }
}
