package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The separated verbs of a German text: "Navid kommt um acht in Berlin an" is ankommen, not kommen and an. The word
 * sheet, the Reader's colours and "Find new words" all ask here. Pure Java.
 */
final class SeparatedVerbs {
    /** One verb in two places of the text. */
    static final class Verb {
        /** The whole verb: ankommen, spazieren gehen. */
        final String infinitive;
        /** Its finite form (kommt) and its prefix (an), as written, and where each begins and ends. */
        final String form, prefix;
        final int at, end, prefixAt, prefixEnd;

        Verb(String infinitive, Token form, Token prefix) {
            this.infinitive = infinitive;
            this.form = form.text;
            this.prefix = prefix.text;
            at = form.at;
            end = form.at + form.text.length();
            prefixAt = prefix.at;
            prefixEnd = prefix.at + prefix.text.length();
        }

        /** "kommt … an", or "steht auf" when nothing stands between. */
        String written(String text) {
            return form + (text.substring(end, prefixAt).trim().isEmpty() ? " " : " … ") + prefix;
        }

        boolean has(int place) {
            return place >= at && place < end || place >= prefixAt && place < prefixEnd;
        }
    }

    private static final class Token {
        final String text, low;
        final int at;
        final boolean word;

        Token(String text, int at) {
            this.text = text;
            this.at = at;
            low = text.toLowerCase(Locale.GERMAN);
            word = Character.isLetter(text.charAt(0));
        }
    }

    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}]+(?:['’\\-][\\p{L}\\p{N}]+)*|\\n|[^\\s\\p{L}\\p{N}]");

    /** Prefixes that say where or how: with a verb of the dictionary they make a verb even if no list has it (zurückrennen). */
    private static final Set<String> SURE = set("zurück heraus hinaus herein hinein herunter hinunter herauf hinauf herüber hinüber "
            + "hervor herbei heran vorbei los weg umher empor hinweg hinterher auseinander herum");
    /** The others count only when the whole verb is a known one. */
    private static final Set<String> PREFIXES = set("ab an auf aus bei ein mit nach vor zu um her hin fest fort nieder unter durch über "
            + "teil statt fern dar weh leid kennen stehen sitzen liegen spazieren krank frei bereit entgegen gegenüber voran voraus "
            + "davon dabei dazu zusammen weiter wieder hoch heim zurecht bevor überein fertig kaputt klar sicher vorwärts hinzu "
            + "vorüber dahin daran wahr nahe schwer leicht bekannt");
    /** Words of their own as well (together, again, high): the whole verb must be in the dictionary or the level lists. */
    private static final Set<String> ADVERBS = set("zusammen wieder hoch frei bereit krank fertig kaputt klar sicher davon dabei dazu "
            + "daran dahin nahe schwer leicht bekannt über unter durch");

    /** At the very end of a sentence these are nothing but prefixes. */
    private static final Set<String> PLAIN = set("ab an auf aus bei ein nach vor zu mit um hin her durch");

    private static final Set<String> JOIN = set("und oder aber sondern denn");
    /** What may follow the prefix although the sentence goes on: "ging zurück in die Küche", "kommst du mit ins Kino". */
    private static final Set<String> GOES_ON = set("in ins im zu zum zur nach auf aus vom von mit an ans am bis über durch für wegen um "
            + "als wie weil dass wenn damit ob");
    /** "ab und zu", "auf und ab", "hin und her", "nach und nach", "nach wie vor": no prefixes. */
    private static final Pattern FIXED = Pattern.compile("(?:ab und zu|auf und ab|auf und davon|hin und her|hin und wieder|hin und zurück|"
            + "nach und nach|nach wie vor|durch und durch|über und über|an und für sich|um und um)(?![\\p{L}])");
    /** "von Anfang an", "von hier aus", "von klein auf". */
    private static final Set<String> SINCE = set("anfang beginn nun jetzt heute morgen da hier dort klein kindheit kind geburt mir dir "
            + "ihm uns sich vornherein montag dienstag mittwoch donnerstag freitag samstag sonntag jung oben unten außen innen haus");
    /** Short forms whose full stop ends no sentence. */
    private static final Set<String> SHORT = set("z b dr nr str ca bzw prof st hr fr ggf evtl inkl max min tel d h u a o s");

    private final Resolver lists;
    private final Levels levels;
    /** Asked from more than one thread (the Reader opens a text while a sheet is shown). */
    private final Map<String, List<String>> finite = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, List<String>> orders = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, String> wholes = new java.util.concurrent.ConcurrentHashMap<>();

    /** @param levels the German level list, or null */
    SeparatedVerbs(Resolver lists, Levels levels) {
        this.lists = lists;
        this.levels = levels;
    }

    /** A word that stands apart from its verb at the end of a clause (ab, zurück, teil). */
    static boolean isPrefix(String low) {
        return PREFIXES.contains(low) || SURE.contains(low);
    }

    /** The text's separated verbs, in the order of their prefixes. */
    List<Verb> in(String text) {
        List<Verb> out = new ArrayList<>();
        if (text == null) return out;
        List<Token> ts = new ArrayList<>();
        Matcher m = TOKEN.matcher(text);
        while (m.find()) ts.add(new Token(m.group(), m.start()));
        Set<Integer> taken = new HashSet<>();
        for (int j = 1; j < ts.size(); j++) {
            Token p = ts.get(j);
            if (!p.word || !p.text.equals(p.low) || !isPrefix(p.low) || !closes(text, ts, j) || fixed(text, ts, j)) continue;
            int i = owner(ts, j, taken, false);
            String verb = i < 0 ? null : whole(ts, i, j);
            // no list has the verb (sie winkte ab): the sentence alone says that it is one
            if (i < 0 && PLAIN.contains(p.low) && ends(ts, j) && (i = owner(ts, j, taken, true)) >= 0) verb = p.low + bare(ts.get(i).low);
            if (verb == null) continue;
            taken.add(i);
            out.add(new Verb(verb, ts.get(i), p));
        }
        return out;
    }

    /** The separated verb a place of the text belongs to (its form or its prefix), or null. */
    Verb at(String text, int place) {
        for (Verb v : in(text)) if (v.has(place)) return v;
        return null;
    }

    // ------------------------------------------------------------------ the prefix

    /** Whether the prefix is the end of its clause: nothing comes after it that it could be the preposition of. */
    private boolean closes(String text, List<Token> ts, int j) {
        String p = ts.get(j).low;
        int n = next(ts, j);
        if (n < 0) return true;
        Token t = ts.get(n);
        if (!t.word) return !Character.isDigit(t.text.charAt(0)) && !t.text.equals("-");
        if (JOIN.contains(t.low)) return true;
        // Er fängt an zu weinen; Er sieht aus wie …; Er ging zurück in die Küche; Kommst du mit ins Kino?
        if (t.low.equals("zu") && !p.equals("zu")) return true;
        if (t.low.equals("wie") || t.low.equals("als")) return true;
        return GOES_ON.contains(t.low) && (SURE.contains(p) || p.equals("mit") || p.equals("weiter") || p.equals("teil") || p.equals("spazieren"));
    }

    /** Whether a mark, the end, or "und" follows. */
    private static boolean ends(List<Token> ts, int j) {
        int n = next(ts, j);
        return n < 0 || !ts.get(n).word && !Character.isDigit(ts.get(n).text.charAt(0)) || JOIN.contains(ts.get(n).low);
    }

    /** The next token; the end of a line is none (a scanned text has one in its sentences), an empty line ends the text. */
    private static int next(List<Token> ts, int j) {
        int n = j + 1;
        if (n < ts.size() && ts.get(n).text.equals("\n")) n++;
        return n >= ts.size() || ts.get(n).text.equals("\n") ? -1 : n;
    }

    private static boolean fixed(String text, List<Token> ts, int j) {
        Token p = ts.get(j);
        Matcher m = FIXED.matcher(text);
        m.region(Math.max(0, p.at - 14), Math.min(text.length(), p.at + 14));
        while (m.find()) if (m.start() <= p.at && m.end() > p.at) return true;
        String before = ts.get(j - 1).low, two = j > 1 ? ts.get(j - 2).low : "";
        if ((p.low.equals("an") || p.low.equals("aus") || p.low.equals("auf")) && (two.equals("von") || two.equals("vom")) && SINCE.contains(before)) return true;
        // er murmelt vor sich hin; immer wieder, nie wieder
        if (p.low.equals("hin") && two.equals("vor") && before.matches("[sdm]ich|uns|euch")) return true;
        return p.low.equals("wieder") && (before.equals("immer") || before.equals("nie") || before.equals("schon") || before.equals("nicht"));
    }

    // ------------------------------------------------------------------ its verb

    /** The finite verb the prefix {@code j} belongs to: the nearest one before it in the sentence; -1 when none fits. */
    private int owner(List<Token> ts, int j, Set<Integer> taken, boolean anyVerb) {
        boolean crossed = false;
        for (int i = j - 1; i >= 0 && i > j - 50; i--) {
            Token t = ts.get(i);
            if (!t.word) {
                if (t.text.equals("\n")) {
                    if (i > 0 && ts.get(i - 1).text.equals("\n")) return -1;
                } else if (t.text.equals(".") && i > 0 && (Character.isDigit(ts.get(i - 1).text.charAt(0)) || SHORT.contains(ts.get(i - 1).low))) {
                    continue;                                              // am 3. Mai, Dr. Meier
                } else if (".!?…:;–—()".contains(t.text)) {
                    return -1;
                } else if (t.text.equals(",")) {
                    crossed = true;
                }
                continue;
            }
            if (JOIN.contains(t.low)) {
                crossed = true;
                continue;
            }
            boolean start = opens(ts, i);
            if (!t.text.equals(t.low) && !start) continue;                 // a noun: Fragen, Reisen
            if (taken.contains(i)) return -1;
            if (i > 0 && ts.get(i - 1).low.equals("zu")) continue;          // etwas zu essen mitbringen
            if (finite(t.low).isEmpty() && !(orders(ts, i, start) && !order(t.low).isEmpty())) continue;
            if (whole(ts, i, j) != null || anyVerb && !crossed && sure(t.low) && bare(t.low) != null) return i;
            // another verb of the clause: the word is no prefix (Er ist mit …). A verb-final clause between two commas is
            // passed over (Er ruft die Frau, die dort wohnt, an), and a form that may be an infinitive is not sure
            boolean last = i + 1 < ts.size() && (ts.get(i + 1).text.equals(",") || JOIN.contains(ts.get(i + 1).low));
            if (!last && !crossed && sure(t.low)) return -1;
            if (last && crossed && sure(t.low)) {
                while (i > 0 && !ts.get(i).text.equals(",") && !".!?:;".contains(ts.get(i).text)) i--;
                if (!ts.get(i).text.equals(",")) return -1;
            } else if (crossed && sure(t.low)) {
                return -1;
            }
        }
        return -1;
    }

    /** Where an order may stand: Ruf mich an! Komm und mach mit! Bitte füll das aus. */
    private static boolean orders(List<Token> ts, int i, boolean start) {
        if (start) return true;
        Token b = ts.get(i - 1);
        return b.text.equals(",") || JOIN.contains(b.low) || b.low.equals("bitte") || b.low.equals("dann");
    }

    /** Whether the word opens its sentence or a quotation, where a verb has a capital (Kommst du mit?). */
    private static boolean opens(List<Token> ts, int i) {
        for (int k = i - 1; k >= 0; k--) {
            Token t = ts.get(k);
            if (t.word) return false;
            if (t.text.equals("\n")) continue;
            if (Character.isDigit(t.text.charAt(0)) || t.text.equals(",")) return false;
            return true;
        }
        return true;
    }

    /** A verb form that is no infinitive and no word of another kind as well (neue, große). */
    private boolean sure(String low) {
        if (GermanVerbs.isInfinitive(low) && GermanVerbs.lemmas(low).contains(low) || lists.adjectiveBase(low) != null) return false;
        Dict.Entry e = lists.deDict == null ? null : lists.deDict.find(low);
        return e == null || !e.word.equals(low);
    }

    /** The known verb of the form {@code i} with the prefix {@code j}, or null. */
    private String whole(List<Token> ts, int i, int j) {
        String p = ts.get(j).low;
        // er läuft hinter ihr her: hinterherlaufen
        if (p.equals("her")) for (int k = i + 1; k < j; k++) if (ts.get(k).low.equals("hinter")) p = "hinterher";
        // sie sitzen um den Tisch herum: no herumsitzen
        if (p.equals("herum")) for (int k = i + 1; k < j; k++) if (ts.get(k).low.equals("um")) return null;
        String key = ts.get(i).low + " " + p + (orders(ts, i, opens(ts, i)) ? "!" : ""), have = wholes.get(key);
        if (have == null) {
            have = "";
            List<String> of = new ArrayList<>(finite(ts.get(i).low));
            if (orders(ts, i, opens(ts, i))) of.addAll(order(ts.get(i).low));
            for (String v : of) {
                String w = known(p, v);
                if (w == null) continue;
                have = w;
                break;
            }
            wholes.put(key, have);
        }
        return have.isEmpty() ? null : have;
    }

    /** The verb of a form that takes prefixes, or null. */
    private String bare(String low) {
        List<String> of = new ArrayList<>(finite(low));
        of.addAll(order(low));
        for (String v : of) if (takesPrefix(v) && !v.equals("haben") && !v.equals("werden")) return v;
        return null;
    }

    private static boolean takesPrefix(String verb) {
        return !verb.equals("sein") && !verb.equals("möchten") && !GermanVerbs.isModal(verb);
    }

    private String known(String prefix, String verb) {
        String whole = prefix + verb, two = prefix + " " + verb;
        if (prefix.equals("mit") && verb.length() > 8 && verb.matches("(?:über|unter|wider|hinter|ver|zer|ent|emp|er|be|ge|miss).*")) return null;
        if (!takesPrefix(verb) || whole.equals("wiederholen") || whole.equals("übersetzen")) return null;
        if (lists.deDict != null) {
            if (lists.deDict.exact(whole) != null || lists.deDict.exact("sich " + whole) != null) return whole;
            if (lists.deDict.exact(two) != null) return two;
        }
        if (levels != null && levels.get(whole) != null) return whole;
        if (ADVERBS.contains(prefix) || verb.equals("haben") || verb.equals("werden")) return null;
        if (lists.de != null && lists.de.known(whole) && Character.isLowerCase(lists.de.canonical(whole).charAt(0))) return whole;
        return SURE.contains(prefix) && lists.deDict != null && lists.deDict.exact(verb) != null ? whole : null;
    }

    /** The infinitives a word is a finite form of: kommt → kommen; none for other words. */
    List<String> finite(String low) {
        return finite.computeIfAbsent(low, k -> infinitives(k, false));
    }

    /** The infinitives a word is an order of: ruf → rufen, nimm → nehmen (and schon → schonen: only where an order may stand). */
    private List<String> order(String low) {
        return orders.computeIfAbsent(low, k -> infinitives(k, true));
    }

    private List<String> infinitives(String low, boolean order) {
        List<String> out = new ArrayList<>();
        if (!low.matches("[a-zäöüß]{2,}") || NEVER.contains(low)) return out;
        // schon, frei, weit: words of their own, no orders to schonen and freien
        Dict.Entry own = order && lists.deDict != null ? lists.deDict.exact(low) : null;
        if (own != null && !own.targets.isEmpty() && own.targets.values().stream().allMatch(ss -> ss.stream().noneMatch(x -> x.pos.equals("verb")))) return out;
        List<String> of = new ArrayList<>(GermanVerbs.lemmas(low));
        of.add(low + "en");                                             // ruf, mach
        of.add(low + "n");                                              // klingel
        for (String v : of) if (!out.contains(v) && !v.startsWith("sich ") && isVerb(v) && isForm(v, low, order)) out.add(v);
        return out;
    }

    /** Small words of their own that are spelled like a verb form. */
    private static final Set<String> NEVER = set("bitte gleich weise schlicht eine einen einer einem eines meine deine seine keine sein ihr mit heute leise laut fast fest "
            + "alle ohne gerade nur sehr dir mir wir vier spät nicht sonst selbst jetzt erst oft dort stets");

    /** A verb of the dictionary or of the built-in irregular ones (no "deren", "einen", "lernten"). */
    private boolean isVerb(String v) {
        if (GermanVerbs.isIrregular(v)) return true;
        Dict.Entry e = lists.deDict == null ? null : lists.deDict.exact(v);
        if (e == null && lists.deDict != null) e = lists.deDict.exact("sich " + v);
        if (e != null) for (List<Lookup.Sense> ss : e.targets.values()) for (Lookup.Sense s : ss) if (s.pos.equals("verb")) return true;
        // wachen, known from aufwachen
        if (e == null && lists.deDict != null && v.length() > 4 && GermanVerbs.isInfinitive(v))
            for (String p : new String[]{"auf", "aus", "ab", "an", "ein", "zu"}) if (lists.deDict.exact(p + v) != null) return true;
        return false;
    }

    /** runter, raus, rein as they are said: herunterfallen where the dictionary has only that. */
    private static final String[][] SPOKEN = {{"runter", "herunter"}, {"raus", "heraus"}, {"rein", "herein"}, {"rein", "hinein"},
            {"rauf", "herauf"}, {"rum", "herum"}, {"rüber", "herüber"}, {"ran", "heran"}};

    /**
     * The verb of a form written in one word at the end of its clause, or of its participle or zu-form, where the
     * lists of forms do not have it: (dass es mir) schwerfällt, (was er ihr) antut, runtergefallen; else null.
     */
    String joined(String low) {
        for (int i = 2; i <= low.length() - 3 && i <= 13; i++) {
            String p = low.substring(0, i), rest = low.substring(i);
            for (String[] s : SPOKEN) if (s[0].equals(p)) {
                String v = joined(s[1], rest);
                if (v != null) return v;
            }
            String v = isPrefix(p) ? joined(p, rest) : null;
            if (v != null) return v;
        }
        return null;
    }

    private String joined(String prefix, String rest) {
        List<String> of = new ArrayList<>(finite(rest));
        if (rest.startsWith("zu") && isVerb(rest.substring(2))) of.add(rest.substring(2));
        if (rest.startsWith("ge") || rest.endsWith("iert")) for (String v : GermanVerbs.lemmas(rest)) {
            Conjugation c = isVerb(v) ? GermanVerbs.conjugate(v) : null;
            if (c != null && participle(c).equals(rest)) of.add(v);
        }
        if (isVerb(rest)) of.add(rest);
        for (String v : of) {
            String w = known(prefix, v);
            if (w != null && !w.contains(" ")) return w;
        }
        return null;
    }

    private static boolean isForm(String verb, String low, boolean order) {
        Conjugation c = GermanVerbs.conjugate(verb);
        if (c == null || low.startsWith("ge") && !verb.startsWith("ge")) return false;
        for (Conjugation.Tense t : c.tenses) {
            if (t.imperative() != order || t.name.equals("Perfect") || t.name.equals("Future")) continue;
            for (String f : t.forms) if (f.equals(low) || order && f.equals(low + "e")) return true;
        }
        return !order && verb.equals(GermanVerbs.knownLemma(low)) && !verb.equals(low) && !low.startsWith("ge") && !low.equals(participle(c))
                && !GermanVerbs.isImperativeOnly(low);                      // käme
    }

    /** The verb's participle (geschrieben), "" when it has none. */
    static String participle(String verb) {
        Conjugation c = GermanVerbs.conjugate(verb);
        return c == null ? "" : participle(c);
    }

    private static String participle(Conjugation c) {
        for (Conjugation.Info i : c.info) if (i.label.equals("Participle")) return i.value;
        return "";
    }

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }
}
