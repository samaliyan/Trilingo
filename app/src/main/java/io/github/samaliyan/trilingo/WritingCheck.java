package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a learner's text for a {@link WritingTasks.Task} probably has and lacks: each point to write about (found
 * by cue words standing together in one sentence), the opening and closing a letter of its kind needs, one form of
 * address (du or Sie) throughout, and the length. These are plain checks, each said on its own: no exam mark is
 * made up from them. A point "found" means such a sentence is there, not that it is answered well, so the screen
 * says "probably" and shows the sentence; one that is not found is only a question to the writer. Pure Java.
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

    /** Whether {@code b} is still the text {@code a}, corrected or longer: at least half of the shorter one's words are in both. */
    static boolean sameText(String a, String b) {
        java.util.Set<String> x = new java.util.HashSet<>(java.util.Arrays.asList(a.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+")));
        java.util.Set<String> y = new java.util.HashSet<>(java.util.Arrays.asList(b.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+")));
        int least = Math.min(x.size(), y.size());
        x.retainAll(y);
        return x.size() * 2 >= least;
    }

    // ------------------------------------------------------------------ points

    /** For each point of the task: whether the text probably writes about it ({@link #evidence}). */
    static boolean[] covered(WritingTasks.Task task, String text) {
        String[] e = evidence(task, text);
        boolean[] out = new boolean[e.length];
        for (int i = 0; i < out.length; i++) out[i] = e[i] != null;
        return out;
    }

    /**
     * For each point of the task: the sentence of the text that probably writes about it (the one with most of the
     * point's cues; the first of them), or null. The greeting and the closing are about no point ("Mit freundlichen
     * Grüßen" says nothing about friendly neighbours), nor is a sentence copied from the task or a row of words that
     * makes no sentence.
     */
    static String[] evidence(WritingTasks.Task task, String text) {
        String[] out = new String[task.points.size()];
        String body = body(task, text == null ? "" : text);
        Text all = new Text(body, task.lang);
        String asked = plain(task.situation);
        for (WritingTasks.Point p : task.points) asked += " " + plain(p.text);
        List<Text> parts = new ArrayList<>();
        for (String s : sentences(body)) {
            if (isSentence(s, task.lang) && !asked.contains(" " + plain(s).trim() + " ")) parts.add(new Text(s, all));
        }
        Map<String, Boolean> anywhere = new HashMap<>();
        for (int i = 0; i < out.length; i++) {
            int most = 0;
            int[] found = new int[parts.size()];
            for (String cue : task.points.get(i).cues) {
                String[][] c = cue(cue);
                if (!has(all, c, anywhere)) continue;
                for (int k = 0; k < found.length; k++) if (has(parts.get(k), c, null)) found[k]++;
            }
            for (int k = 0; k < found.length; k++) {
                if (found[k] <= most) continue;
                most = found[k];
                out[i] = parts.get(k).raw;
            }
        }
        return out;
    }

    /**
     * A cue taken apart: "(wohnen|leben) + in" needs one of the first and the second in the same sentence; "!nicht"
     * must not be there; "@day" is a kind of word ({@link #KINDS_DE}).
     */
    private static String[][] cue(String cue) {
        String[] parts = cue.split("\\s+\\+\\s+");
        String[][] out = new String[parts.length][];
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            out[i] = (p.startsWith("(") && p.endsWith(")") ? p.substring(1, p.length() - 1) : p).split("\\|");
        }
        return out;
    }

    /** @param known for the whole text: what was looked up before; there "!nicht" is not asked (another sentence may have it). */
    private static boolean has(Text t, String[][] cue, Map<String, Boolean> known) {
        for (String[] part : cue) {
            boolean one = false;
            for (int i = 0; i < part.length && !one; i++) {
                String w = part[i].trim();
                if (w.startsWith("!")) one = known != null || !t.has(w.substring(1));
                else if (known == null) one = t.has(w);
                else {
                    Boolean k = known.get(w);
                    if (k == null) known.put(w, k = t.has(w));
                    one = k;
                }
            }
            if (!one) return false;
        }
        return true;
    }

    private static final int CI = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String DE_NUM = "(?:zwei|drei|vier|fünf|sechs|sieben|acht|neun|zehn|elf|zwölf|zwanzig|dreißig|vierzig|fünfzig|\\p{L}+zehn|\\p{L}+zig|\\d+)";
    private static final String EN_NUM = "(?:two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|twenty|thirty|\\d+)";
    private static final String DE_DAY = "(?:montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonnabend|sonntag|wochenende)(?:s|abend|vormittag|nachmittag|morgen)?";
    private static final String EN_DAY = "(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|weekend)s?";
    private static final String DE_MONTH = "(?:januar|februar|märz|april|mai|juni|juli|august|september|oktober|november|dezember)";
    private static final String EN_MONTH = "(?:january|february|march|april|may|june|july|august|september|october|november|december)";
    /** The kinds of words a cue can ask for, each found in a whole sentence. */
    static final Map<String, Pattern> KINDS_DE = new HashMap<>(), KINDS_EN = new HashMap<>();

    private static Pattern word(String s) {
        return word(s, CI);
    }

    private static Pattern word(String s, int flags) {
        return Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + s + ")(?![\\p{L}\\p{N}])", flags);
    }

    static {
        Map<String, Pattern> d = KINDS_DE, e = KINDS_EN;
        d.put("@ask", Pattern.compile("\\?"));
        e.put("@ask", Pattern.compile("\\?"));
        d.put("@me", word("ich|wir|mir|mich|uns|mein(?:e[nmrs]?)?|unser(?:e[nmrs]?)?"));
        e.put("@me", word("i|we|me|us|my|our"));
        d.put("@you", word("du|dir|dich|dein(?:e[nmrs]?)?|ihr|euch"));
        e.put("@you", word("you|your|yours"));
        d.put("@number", word(DE_NUM));
        e.put("@number", word(EN_NUM));
        d.put("@money", Pattern.compile("€|(?<!\\p{L})" + DE_NUM + "(?:[.,]\\d+)? ?(?:euro|cent)(?!\\p{L})", CI));
        e.put("@money", Pattern.compile("[€£$]|(?<!\\p{L})" + EN_NUM + "(?:[.,]\\d+)? ?(?:euros?|pounds?|dollars?)(?!\\p{L})", CI));
        d.put("@time", word("\\d{1,2}(?:[:.]\\d{2})? ?uhr|" + DE_NUM + " uhr|\\d{1,2}:\\d{2}|halb \\p{L}+|viertel (?:vor|nach|\\p{L}+)|mittags?|mitternacht"
                + "|(?:um|ab|gegen) (?:" + DE_NUM + "|eins)(?! (?:grad|euro|uhr|tage|prozent|jahre))"));
        e.put("@time", word("\\d{1,2}(?:[:.]\\d{2})? ?(?:a\\.?m|p\\.?m|o'clock|o’clock)|" + EN_NUM + " o['’]clock|\\d{1,2}[:.]\\d{2}|half past \\p{L}+|quarter (?:past|to)|noon|midday|midnight"
                + "|(?:at|by|around|about|until|from) " + EN_NUM + "(?! (?:minutes|hours|people|euros|pounds|years|days|weeks|months|different))"));
        d.put("@day", word(DE_DAY + "|morgen|übermorgen|nächste[nr]? woche|am \\d{1,2}\\.|\\d{1,2}\\. ?" + DE_MONTH + "|\\d{1,2}\\.\\d{1,2}\\.?|im " + DE_MONTH));
        e.put("@day", word(EN_DAY + "|tomorrow|next week|\\d{1,2}(?:st|nd|rd|th)?(?: of)? " + EN_MONTH + "|" + EN_MONTH + " \\d{1,2}(?:st|nd|rd|th)?"));
        // "in Bochum", "aus dem Iran", but not "aus Holz" after no verb of living: cues ask for one beside it
        d.put("@place", word("(?:[Ii]n|[Aa]us|[Nn]ach|[Vv]on|[Bb]ei)(?: dem| der| den)? (?!Haus|Beruf|Arbeit|Problem)\\p{Lu}\\p{L}+", 0));
        e.put("@place", word("(?:in|from|to|at|near|[Ii]n|[Ff]rom|[Tt]o|[Aa]t)(?: the)? (?!I\\b|May|March|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)\\p{Lu}\\p{L}+", 0));
        d.put("@name", word("(?:heiße|heisse|heiß|[Nn]ame ist|bin) (?:die |der )?\\p{Lu}\\p{L}+", 0));
        d.put("@language", word("\\p{Lu}\\p{L}{2,}(?<!Nacht)isch|Deutsch|Farsi|Dari|Pasch?to|Paschtu|Urdu|Hindi|Suaheli|Somali|Tigrinya|Amharisch", 0));
        d.put("@age", word("(?:ist|sind|bin|wird|werde) (?:erst |schon |jetzt |auch |ungefähr |etwa |fast )?" + DE_NUM + "(?! ?(?:uhr|grad|euro|€|km|prozent|personen|leute|zimmer|\\p{Lu}))"));
        d.put("@job", word("(?:ist|bin|war|sind|wird|als) (?:ein |eine |auch |jetzt |noch |von Beruf )*(?:\\p{Lu}\\p{L}+(?:er|erin|eur|eurin|or|orin|ist|istin|ent|entin|mann|frau|koch|köchin|arzt|ärztin|hilfe|kraft)"
                + "|Koch|Köchin|Arzt|Ärztin|Chef|Chefin)", 0));
        d.put("@pain", word("\\p{L}+schmerz(?:en)?"));
        d.put("@street", word("\\p{L}+(?:straße|strasse|str|weg|platz|allee|gasse)|\\p{L}+er (?:straße|platz|weg|allee)"));
        d.put("@food", word("brot|brötchen|eier|ei|käse|butter|milch|marmelade|honig|tomaten?|gurken?|obst|äpfel|bananen?|saft|orangensaft|joghurt|kaffee|tee|wurst|schinken|zucker|salz|mehl"
                + "|reis|nudeln|kartoffeln|zwiebeln|fleisch|hähnchen|fisch|gemüse|salat|getränke|wasser|kuchen|müsli|nutella|oliven|öl|croissants?|schokolade|orangen|erdbeeren"));
        d.put("@sport", word("fußball|volleyball|basketball|handball|tennis|tischtennis|badminton|hockey|yoga|karate|judo|taekwondo|boxen|kickboxen|turnen|gymnastik|zumba|fitness|klettern|rudern"
                + "|reiten|joggen|jogge|schwimmen|schwimme|laufen|laufe|tanzen|tanze|radfahren|ringen|leichtathletik|kampfsport|cricket|pilates"));
    }

    /** Words that make a sentence of other words; a row of nouns has hardly any of them. */
    private static final Set<String> SMALL_DE = new HashSet<>(Arrays.asList(("ich du er sie es wir ihr man mich mir dich dir uns euch ihm ihn ihnen der die das den dem des ein eine einen einem einer"
            + " eines kein keine keinen mein meine meinen meinem meiner dein deine deinen deinem deiner sein seine seinen unser unsere unserer unserem ihre ihren ihrem ihrer in im ins an am auf aus bei beim mit"
            + " von vom zu zum zur für um nach vor bis seit über unter ohne gegen und oder aber denn weil dass wenn ob als wie was wer wo wann nicht auch noch schon sehr ist sind bin bist war waren habe hast"
            + " hat haben hatte kann kannst können muss müssen möchte möchten will gibt wird werden bitte ja nein gern gerne leider heute dann hier da so").split(" ")));
    private static final Set<String> SMALL_EN = new HashSet<>(Arrays.asList(("i you he she it we they me him her us them my your his its our their a an the in on at to from with of for by into and or but"
            + " because that if when as not no so is are am was were be been have has had do does did will would can could must should there this these what who how where why please i'm i'll i've don't can't"
            + " it's you're we're didn't doesn't").split(" ")));
    /** Words that look like infinitives and are none ("neuen" is no verb with "ich neue"). */
    private static final Set<String> NO_VERB = new HashSet<>(Arrays.asList(("neuen anderen alten älteren engen meinen keinen einen gegen neben zwischen morgen oben unten ersten nächsten kostenlosen"
            + " kaputten unseren deinen ihren jemanden").split(" ")));

    private static boolean isSentence(String s, Lang lang) {
        Set<String> small = lang == Lang.DE ? SMALL_DE : SMALL_EN;
        int n = 0, of = 0, twice = 0;
        String last = "";
        Matcher m = WORD.matcher(s);
        while (m.find()) {
            String w = low(m.group());
            n++;
            // (numbers too: "Wir brauchen zehn Brötchen, sechs Eier, 200 Gramm Käse" is one)
            if (small.contains(w) || (lang == Lang.DE ? KINDS_DE : KINDS_EN).get("@number").matcher(w).matches()) of++;
            // "test test", "blabla blabla" ("sehr sehr" once is fine)
            if (w.equals(last)) twice++;
            last = w;
        }
        return n >= 2 && of * 5 >= n && twice < 2;
    }

    /** Its words only, in small letters, a space around each: to see whether one text is in another. */
    private static String plain(String s) {
        StringBuilder b = new StringBuilder(" ");
        Matcher m = WORD.matcher(s);
        while (m.find()) b.append(low(m.group())).append(' ');
        return b.toString();
    }

    /** Where a sentence ends: not after "3." in "3. März", nor after "z. B.", "Dr.", "p.m.". */
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?:;…])(?<!(?:\\d|\\b(?:[Dd]r|[Nn]r|[Ss]tr|[Ff]r|[Hh]r|Mr|Ms|Mrs|St|ca|bzw|usw|z|B|p|a|p\\.m|a\\.m))\\.)\\s+|\\n+");

    /** The sentences of a text; one or two words ("Ja, gern!", "Und du?") go with their neighbour. */
    static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        String open = "";
        // a line that goes on in small letters is the same sentence
        for (String p : SENTENCE_END.split(text.replaceAll("[ \\t]*\\n(?=\\p{Ll})", " "))) {
            String s = p.trim();
            if (s.isEmpty()) continue;
            boolean ask = s.endsWith("?");
            if (!open.isEmpty()) s = open + " " + s;
            open = "";
            if (words(s) > 2) out.add(s);
            else if (ask && !out.isEmpty()) out.set(out.size() - 1, out.get(out.size() - 1) + " " + s);
            else open = s;
        }
        if (!open.isEmpty()) out.add(open);
        return out;
    }

    /** The text without its greeting and its closing (with the name under it; a P.S. stays). */
    private static String body(WritingTasks.Task task, String text) {
        String t = text.trim();
        boolean de = task.lang == Lang.DE;
        String first = openingLine(t);
        Matcher g = (de ? DE_GREETING : EN_GREETING).matcher(first);
        if (g.find()) {
            int at = t.indexOf(first);
            t = t.substring(0, at) + t.substring(at + g.end());
        }
        Matcher c = (de ? DE_ANY_CLOSE : EN_ANY_CLOSE).matcher(low(t));
        while (c.find()) {
            String rest = t.substring(c.end());
            int ps = rest.toLowerCase(Locale.ROOT).replace(".", "").indexOf("\nps");
            String under = ps >= 0 ? rest.substring(0, ps) : rest;
            if (words(under) > 8 || under.matches("(?s).*[\\d?].*")) continue;
            // the full stop before it stays with its sentence
            int from = c.start();
            if (from < t.length() && ".!?".indexOf(t.charAt(from)) >= 0) from++;
            t = t.substring(0, from) + (ps >= 0 ? rest.substring(ps) : "");
            break;
        }
        return t.trim();
    }

    /** The model text opens after a check of a real try, a third of the least words ("Hallo" is none). */
    static int wordsForModel(WritingTasks.Task task) {
        return (task.minWords + 2) / 3;
    }

    /** How many points a done task has at least: half of them, found or ticked by the writer. */
    static int pointsForDone(WritingTasks.Task task) {
        return (task.points.size() + 1) / 2;
    }

    /** Whether the task counts as done: long enough and about its points (thirty words about something else are not). */
    static boolean done(WritingTasks.Task task, String text, int written) {
        return words(text) >= task.minWords && written >= pointsForDone(task);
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
        final Map<String, List<String>> lemmas;
        final Map<String, List<List<String>>> forms;

        Text(String raw, Lang lang) {
            this(raw, lang, new HashMap<>(), new HashMap<>());
        }

        /** A part of a text (what is known of its verbs is known already). */
        Text(String raw, Text of) {
            this(raw, of.lang, of.lemmas, of.forms);
        }

        private Text(String raw, Lang lang, Map<String, List<String>> lemmas, Map<String, List<List<String>>> forms) {
            this.raw = raw;
            this.lang = lang;
            this.lemmas = lemmas;
            this.forms = forms;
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
            if (c.startsWith("@")) {
                Pattern kind = (lang == Lang.DE ? KINDS_DE : KINDS_EN).get(c);
                return kind != null && kind.matcher(raw).find();
            }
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
            if (german && (!cue.equals(c) || !c.matches("(sich )?[a-zäöüß]{3,}(en|ern|eln)") || NO_VERB.contains(c))) return false;
            String inf = c.replaceFirst("^(sich|to) ", "");
            if (german && !inf.contains(" ")) {
                for (String w : words) if (lemmasOf(w).contains(inf)) return true;
            }
            List<List<String>> f = forms.get(inf);
            if (f == null) {
                Conjugation conj = german ? GermanVerbs.conjugate(inf) : EnglishVerbs.conjugate(inf);
                forms.put(inf, f = conj == null ? Collections.emptyList() : Usage.verbForms(conj));
            }
            if (f.isEmpty()) return false;
            for (String s : sentences) if (!Usage.find(s, f).isEmpty()) return true;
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

    static final String OPENING = "opening", CLOSING = "closing", ADDRESS = "address", LENGTH = "length", PAIR = "pair";

    /** One check of the text's form: what is checked, whether it is right, and what a fix would be. */
    static final class Check {
        final String what;
        final boolean ok;
        /** For the screen: the openings or closings expected ("Sehr geehrte …"), or the numbers of a length. */
        final String hint;
        /** A greeting or closing the app does not know ("Tschaui!"): it may be right, so the screen only asks. Else null. */
        final String unknown;

        Check(String what, boolean ok, String hint) {
            this(what, ok, hint, null);
        }

        Check(String what, boolean ok, String hint, String unknown) {
            this.what = what;
            this.ok = ok;
            this.hint = hint;
            this.unknown = unknown;
        }
    }

    private static final String DE_FORMAL_HELLO = "sehr geehrte(?!r (?:damen|frau)| herr )[rs]?|sehr verehrte[rs]?|guten (?:tag|morgen|abend)",
            DE_INFORMAL_HELLO = "(?:meine?r? )?(?:liebe|liebste)[rs]?|hallo|hallöchen|hi|hey|servus|moin|na|grüß dich|guten (?:tag|morgen|abend)",
            EN_FORMAL_HELLO = "dear|to whom it may concern", EN_INFORMAL_HELLO = "(?:my )?(?:dear|dearest)|hi|hiya|hello|hey|good (?:morning|afternoon|evening)";
    private static final Pattern DE_FORMAL_OPEN = opens(DE_FORMAL_HELLO), DE_INFORMAL_OPEN = opens(DE_INFORMAL_HELLO),
            EN_FORMAL_OPEN = opens(EN_FORMAL_HELLO), EN_INFORMAL_OPEN = opens(EN_INFORMAL_HELLO);
    /** Any greeting with the name after it, up to the comma ("Hallo Sara," before the text itself on the same line). */
    private static final Pattern DE_GREETING = greeting(DE_FORMAL_HELLO + "|sehr geehrte[rs]?|" + DE_INFORMAL_HELLO), EN_GREETING = greeting(EN_FORMAL_HELLO + "|" + EN_INFORMAL_HELLO);

    private static Pattern opens(String s) {
        return Pattern.compile("^(?:" + s + ")(?![\\p{L}\\p{N}])");
    }

    private static Pattern greeting(String s) {
        return Pattern.compile("^(?:" + s + ")(?![\\p{L}\\p{N}])[^,!.?:\\n]{0,40}(?:[,!]|$)", CI);
    }

    // a closing starts a line or follows the last sentence on the same line ("… Ich freue mich. Liebe Grüße,
    // Lena"); a short one that is also a normal word (dein, love, best) only starts a line
    private static final String GREETINGS = "gr(?:ü|ue)(?:ß|ss)e", GREETING_WORD = "gru(?:ß|ss)(?![\\p{L}])", LAST = "(?![\\p{L}\\p{N}])";
    private static final String DE_FORMAL_BYE = "mit (?:sehr |vielen |besten |herzlichen )*(?:freundlichen|besten|herzlichen|vielen|höflichen) " + GREETINGS + "n|mit (?:freundlichem|bestem|herzlichem) " + GREETING_WORD
            + "|(?:freundliche|beste|viele|herzliche) " + GREETINGS + LAST + "|(?:freundlicher|besten|herzlichen) " + GREETING_WORD + "|hochachtungsvoll|(?:vielen|besten|herzlichen) dank und (?:freundliche|viele|beste) " + GREETINGS;
    private static final String DE_INFORMAL_BYE = "(?:(?:ganz|sehr|viele|liebe|liebste|schöne|herzliche|beste|sonnige|warme|süße|und),? )*" + GREETINGS + LAST
            + "|(?:mit |ganz )*(?:lieben|vielen|herzlichen|besten|schönen|sonnigen)(?: lieben)? " + GREETINGS + "n|(?:(?:einen|ganz|lieben|schönen|herzlichen|besten|viele),? )*" + GREETING_WORD
            + "|bis (?:bald|dann|später|gleich|nachher|morgen|übermorgen|" + DE_DAY + "|(?:zum )?nächste[ns]? (?:woche|mal|" + DE_DAY + ")|zum wochenende|zur party)" + LAST
            + "|alles (?:liebe|gute)|mach[e'’]?s? ?(?:es )?gut|tsch(?:ü|ue)(?:ß|s+i?)|tschau|ciao|bussi|küss(?:e|chen)|kuss" + LAST
            + "|ich umarme dich|umarmung|pass(?:t)? (?:gut )?auf (?:dich|euch) auf|(?:vg|lg|glg|hdl)" + LAST + "|(?:einen )?schönen (?:tag|abend) noch|schönes wochenende";
    private static final String EN_FORMAL_BYE = "yours (?:very )?(?:sincerely|faithfully|truly|respectfully)|(?:very )?(?:sincerely|respectfully|faithfully)(?: yours)?"
            + "|(?:with )?(?:my )?(?:very )?(?:kind|kindest|best|warm|warmest) regards|regards" + LAST + "|with (?:many |best )?(?:thanks|wishes)|many thanks|best wishes";
    private static final String EN_INFORMAL_BYE = "(?:with )?(?:my |very )?(?:best|warm|warmest|kind|kindest) (?:wishes|regards)|regards" + LAST + "|all the best|all my love|(?:see|catch) (?:you|ya)|take care|cheers"
            + "|(?:speak|talk|write)(?: to you| to me| back| me)? soon|(?:lots of|much|with|with lots of) love|love from|your(?: \\p{L}+)? (?:friend|sister|brother|cousin)|many thanks|hope to (?:see|hear from) you"
            + "|can't wait to see you|hugs|kisses|xoxo|bye(?:[ -]bye| for now)?" + LAST + "|goodbye|until (?:then|next time|" + EN_DAY + ")|miss you|have a (?:nice|good|great|lovely) (?:day|week|weekend|time|evening)";
    private static final Pattern DE_FORMAL_CLOSE = close("", DE_FORMAL_BYE), DE_INFORMAL_CLOSE = close("(?:dein|deine|euer|eure)" + LAST, DE_INFORMAL_BYE),
            EN_FORMAL_CLOSE = close("", EN_FORMAL_BYE), EN_INFORMAL_CLOSE = close("(?:love|best|xx?x?|yours|thanks|thank you)" + LAST, EN_INFORMAL_BYE);
    private static final Pattern DE_ANY_CLOSE = close("(?:dein|deine|euer|eure)(?=,? *\\p{L}*\\s*$)", DE_FORMAL_BYE + "|" + DE_INFORMAL_BYE),
            EN_ANY_CLOSE = close("(?:love|best|xx?x?|yours|thanks|thank you)(?=[,!. ]*(?:\\n|$|\\p{L}+\\s*$))", EN_FORMAL_BYE + "|" + EN_INFORMAL_BYE);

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
            String line = openingLine(t), first = low(line);
            Pattern open = de ? (formal ? DE_FORMAL_OPEN : DE_INFORMAL_OPEN) : (formal ? EN_FORMAL_OPEN : EN_INFORMAL_OPEN);
            boolean hello = open.matcher(first).find();
            // "Salam Jonas," or "Sehr geehrter Damen": a greeting, but none the app knows
            boolean other = !hello && words(line) <= 6 && line.matches(".*[,!]$")
                    && !(de ? DE_INFORMAL_OPEN : EN_INFORMAL_OPEN).matcher(first).find() && !(de ? DE_FORMAL_OPEN : EN_FORMAL_OPEN).matcher(first).find();
            out.add(new Check(OPENING, hello, de
                    ? (formal ? "Sehr geehrte Frau …, / Sehr geehrter Herr …, / Sehr geehrte Damen und Herren," : "Liebe …, / Lieber …, / Hallo …,")
                    : (formal ? "Dear Mr/Ms …, / Dear Sir or Madam," : "Hi …, / Dear …,"), other ? line : null));
            String body = withoutContact(t), end = low(lastLines(body, 3));
            Pattern close = de ? (formal ? DE_FORMAL_CLOSE : DE_INFORMAL_CLOSE) : (formal ? EN_FORMAL_CLOSE : EN_INFORMAL_CLOSE);
            boolean bye = close.matcher(end).find();
            boolean ofTheOther = !bye && (de ? DE_ANY_CLOSE : EN_ANY_CLOSE).matcher(end).find();
            out.add(new Check(CLOSING, bye, de
                    ? (formal ? "Mit freundlichen Grüßen" : "Viele Grüße / Liebe Grüße")
                    : (formal ? "Yours sincerely / Kind regards" : "Best wishes / See you soon"), bye || ofTheOther ? null : unknownClosing(body)));
            if (!de && formal) {
                // the British pairs: a name and "sincerely", no name and "faithfully"
                boolean named = !first.matches("dear (?:sir|madam|sirs)\\b.*") && first.startsWith("dear ");
                if (named && end.contains("yours faithfully")) out.add(new Check(PAIR, false, "Dear Mr/Ms … – Yours sincerely"));
                if (!named && end.contains("yours sincerely")) out.add(new Check(PAIR, false, "Dear Sir or Madam – Yours faithfully"));
            }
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

    /** {@code t} without the writer's address, telephone and e-mail lines under the name. */
    private static String withoutContact(String t) {
        String[] ls = t.split("\n");
        int n = ls.length;
        while (n > 2 && ls.length - n < 4 && (ls[n - 1].trim().isEmpty() || CONTACT.matcher(ls[n - 1]).find())) n--;
        return String.join("\n", java.util.Arrays.copyOf(ls, n));
    }

    private static final Pattern CONTACT = Pattern.compile("^(?=.{0,60}$)(?:.*(?:[0-9]{5}|[0-9]{3,}[ /-]?[0-9]{3,}|\\S@\\S).*|.*(?:stra(?:ß|ss)e|str\\.|weg|allee|platz|gasse|street|road)\\s*[0-9]{1,3}\\s?[a-z]?\\s*,?.*)$", CI);

    /**
     * The line that stands where a closing stands and is none the app knows ("Liebe Grüse", "Sei gegrüßt"): a short last
     * line, or the one over the name. Null when the text just ends.
     */
    private static String unknownClosing(String t) {
        String[] ls = lastLines(t, 2).split("\n");
        for (int i = ls.length - 1; i >= 0; i--) {
            String l = ls[i];
            int n = words(l);
            if (l.endsWith("?") || n == 0 || n > 5) return null;
            // the name under it, one or two words with a capital letter
            if (i == ls.length - 1 && n <= 2 && ls.length > 1 && l.matches("\\p{Lu}[\\p{L}.'’-]*( \\p{Lu}[\\p{L}.'’-]*)?")) continue;
            return i == 0 && ls.length == 1 ? null : l;
        }
        return null;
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
