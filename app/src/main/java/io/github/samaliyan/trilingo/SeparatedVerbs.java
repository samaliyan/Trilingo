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

    /** With these such a word is one of its own though a list has both as one: Wir leben zusammen, Ich stehe dazu. */
    private static final Set<String> ALONE = set("leben stehen fahren gehen sitzen treffen finden");
    /** Prefixes that say where: with a verb of moving, looking or handling they make a verb even if no list has it (zurückrennen). */
    private static final Set<String> SURE = set("zurück heraus hinaus herein hinein herunter hinunter herauf hinauf herüber hinüber "
            + "hervor herbei heran vorbei los weg umher empor hinweg hinterher auseinander herum");
    /** The others count only when the whole verb is a known one. */
    private static final Set<String> PREFIXES = set("ab an auf aus bei ein mit nach vor zu um her hin fest fort nieder unter durch über "
            + "teil statt fern dar weh leid kennen stehen sitzen liegen spazieren krank frei bereit entgegen gegenüber voran voraus "
            + "davon dabei dazu zusammen weiter wieder hoch heim zurecht bevor überein fertig kaputt klar sicher vorwärts hinzu "
            + "vorüber dahin daran wahr nahe schwer leicht bekannt");
    /** Words of their own as well (together, again, high): the whole verb must be in one of the lists. */
    private static final Set<String> ADVERBS = set("zusammen wieder hoch frei bereit krank fertig kaputt klar sicher davon dabei dazu "
            + "daran dahin nahe schwer leicht bekannt über unter durch");

    /** Those verbs; no hineindauern, wegwohnen, zurückentscheiden. */
    private static final Set<String> MOVES = set("gehen laufen rennen fahren fliegen springen klettern steigen kommen kriechen schwimmen reiten "
            + "wandern rutschen fallen stürzen rollen fließen eilen ziehen schieben drücken stoßen tragen bringen holen nehmen legen stellen "
            + "setzen werfen schicken führen schauen sehen blicken gucken rufen geben lassen drehen schleichen marschieren treten heben reißen schreiben schlucken hüpfen");

    private static final Set<String> JOIN = set("und oder aber sondern denn");
    /** What may follow the prefix although the sentence goes on: "ging zurück in die Küche", "kommst du mit ins Kino". */
    private static final Set<String> GOES_ON = set("in ins im zu zum zur nach auf aus vom von mit an ans am bis über durch für wegen um "
            + "als wie weil dass wenn damit ob");
    /** After "mit" fewer: "rechnet mit über hundert Gästen" is no mitrechnen. */
    private static final Set<String> WITH = set("in ins im zu zum zur nach auf ans an wenn weil dass damit ob");
    /** "ab und zu", "auf und ab", "hin und her", "nach und nach", "nach wie vor": no prefixes. */
    private static final Pattern FIXED = Pattern.compile("(?<![\\p{L}])(?:ab und zu|ab und an|auf und ab|auf und davon|hin und her|hin und wieder|hin und zurück|"
            + "nach und nach|nach wie vor|durch und durch|über und über|an und für sich|um und um)(?![\\p{L}])");
    /** "von da an", "von hier aus", "von klein auf". */
    private static final Set<String> SINCE = set("nun jetzt heute morgen gestern da hier dort klein mir dir ihm uns sich vornherein jung oben unten "
            + "außen innen vorn hinten");
    /** "von Anfang an", "vom ersten Augenblick an", "von der ersten Seite an", "von acht Uhr an": a time or a place in a text. */
    private static final Pattern TIME = Pattern.compile("Anfang|Beginn|Kindheit|Kindesbeinen|Kind|Jugend|Geburt|Uhr|Augenblick|Moment|Zeitpunkt|Tage?|Stunde|Minute"
            + "|Sekunde|Woche|Monat|Jahre?|Alter|Abend|Mittag|Nacht|Seite|Zeile|Satz|Wort|Kapitel|Klasse|Montag|Dienstag|Mittwoch|Donnerstag|Freitag"
            + "|Samstag|Sonntag|Januar|Februar|März|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember|\\p{N}+");
    /** "meiner Meinung nach", "dem Namen nach", "der Reihe nach": according to; but "Er läuft dem Ball nach". */
    private static final Pattern ACCORDING = Pattern.compile("Meinung|Erfahrung|Ansicht|Auffassung|Überzeugung|Einschätzung|Schätzung(?:en)?|Namen|Reihe|Anschein"
            + "|Aussagen?|Angaben?|Bericht(?:en)?|Gefühl|Eindruck|Größe|Alter|Aussehen|Plan|Gesetz|Vernehmen|Sinn|Wortlaut|Prinzip|Wissen|Natur|Herkunft|Logik|Art");
    /** "drei Kilometer weg", "fünf Minuten vom Strand weg". */
    private static final Pattern FAR = Pattern.compile("weit|Kilometer|Meter|km|m|Meilen|Schritte|Sekunden|Minuten|Stunden|Tage|Autostunden?|Flugstunden?|Stationen|Haltestellen|Straßen|Häuser");
    /** Verbs with aus that say from whom or what: Er leiht es sich von mir aus; Wir gehen von einem Fehler aus. */
    private static final Set<String> FROM = set("gehen ruhen leihen borgen schließen nehmen ziehen suchen");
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
            int i = owner(ts, j, taken);
            String verb = i < 0 ? null : whole(ts, i, j);
            if (verb == null || from(ts, i, j)) continue;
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
        // (kam an (um drei Uhr) und …; but: lebt mit (fast) nichts): what follows the brackets
        if (t.text.equals("(") || t.text.equals("[")) {
            while (n < ts.size() && !")]".contains(ts.get(n).text)) n++;
            n = n < ts.size() ? next(ts, n) : -1;
            if (n < 0) return true;
            t = ts.get(n);
        }
        if (!t.word) return ends(text, ts, n);
        if (JOIN.contains(t.low)) return joins(ts, j, n);
        String after = word(ts, n + 1);
        // Er fängt an zu weinen; Er sieht aus wie …; Er ging zurück in die Küche; Kommst du mit ins Kino?
        if (t.low.equals("zu") && !p.equals("zu") && after.equals(after.toLowerCase(Locale.GERMAN)) && after.endsWith("n")) return true;
        if (t.low.equals("wie") || t.low.equals("als")) return !after.startsWith("viel");
        if (p.equals("mit")) return WITH.contains(t.low);
        return GOES_ON.contains(t.low) && (SURE.contains(p) || p.equals("weiter") || p.equals("teil") || p.equals("spazieren"));
    }

    /** The word at {@code k}, "" for a mark or the end. */
    private static String word(List<Token> ts, int k) {
        return k >= 0 && k < ts.size() && ts.get(k).word ? ts.get(k).text : "";
    }

    /** Whether the mark {@code n} ends a clause: no digit or sign, no quotation that begins (arbeitet bei „Siemens“). */
    private static boolean ends(String text, List<Token> ts, int n) {
        Token t = ts.get(n);
        if (!".,!?;:…–—-\"'„“”«»‚‘’›‹)]".contains(t.text)) return Character.isSurrogate(t.text.charAt(0));      // Komm mit 😀
        boolean before = t.at > 0 && Character.isWhitespace(text.charAt(t.at - 1)),
                after = t.at + 1 >= text.length() || Character.isWhitespace(text.charAt(t.at + 1));
        if ("–—-".contains(t.text)) {
            if (!before || !after) return !t.text.equals("-");
            // arbeitet mit – wie immer – zwei Handys: only words put between
            for (int k = n + 1; k < ts.size() && !".!?".contains(ts.get(k).text); k++) if ("–—-".contains(ts.get(k).text)) return JOIN.contains(word(ts, k + 1));
            return true;
        }
        return ".,!?;:…)]".contains(t.text) || !t.text.equals("„") && !t.text.equals("‚") && !(before && (!after || t.text.equals("«")));
    }

    /** Whether und or oder after the prefix begins a new clause; not "ein oder zwei", "mit oder ohne", "vor und nach dem Essen". */
    private boolean joins(List<Token> ts, int j, int n) {
        String p = ts.get(j).low;
        int k = next(ts, n);
        if (k < 0) return true;
        Token t = ts.get(k);
        if (p.equals("ein") && (Character.isDigit(t.text.charAt(0)) || Numbers.valueOf(t.low) >= 0 || t.low.matches("(?:der|die|das|den|dem)selben?|andere[mnrs]?|einen?|einzige[nrs]?")))
            return false;
        if (t.low.equals("ohne") || t.low.equals("gegen")) return false;
        if (!PREPOSITIONS.contains(p) || !PREPOSITIONS.contains(t.low)) return true;
        // macht das Licht an und aus; kam an und in der Halle wartete …: the next clause has a verb
        if (word(ts, k + 1).isEmpty()) return true;
        for (k++; k < ts.size() && !word(ts, k).isEmpty(); k++) {
            Token v = ts.get(k);
            if (v.text.equals(v.low) && !finite(v.low).isEmpty() && sure(v.low)) return true;
        }
        return false;
    }

    private static final Set<String> PREPOSITIONS = set("ab an auf aus bei mit nach vor zu um über unter durch in im ins am zum zur vom beim hinter neben "
            + "zwischen für von bis seit");

    /** The next token; the end of a line is none (a scanned text has one in its sentences), an empty line ends the text. */
    private static int next(List<Token> ts, int j) {
        int n = j + 1;
        if (n < ts.size() && ts.get(n).text.equals("\n")) n++;
        return n >= ts.size() || ts.get(n).text.equals("\n") ? -1 : n;
    }

    private static boolean fixed(String text, List<Token> ts, int j) {
        Token p = ts.get(j);
        Matcher m = FIXED.matcher(text);
        m.region(Math.max(0, p.at - 18), Math.min(text.length(), p.at + 18)).useTransparentBounds(true);
        while (m.find()) if (m.start() <= p.at && m.end() > p.at) return true;
        String before = word(ts, j - 1), low = before.toLowerCase(Locale.GERMAN), two = word(ts, j - 2).toLowerCase(Locale.GERMAN);
        // er murmelt vor sich hin; immer wieder, nie wieder
        if (p.low.equals("hin") && two.equals("vor") && low.matches("[sdm]ich|uns|euch")) return true;
        if (p.low.equals("wieder")) return low.matches("immer|nie|schon|nicht");
        if (p.low.equals("nach")) return ACCORDING.matcher(before).matches();
        // weit weg, fünf Minuten vom Strand weg; bis in die Nacht hinein
        for (int k = j - 1; k > 0 && k > j - 6 && !word(ts, k).isEmpty(); k--) {
            if (p.low.equals("weg") && FAR.matcher(ts.get(k).text).matches() || p.low.equals("hinein") && ts.get(k).low.equals("bis")) return true;
        }
        return false;
    }

    /** Whether "von …" before the prefix goes with it, not with the verb: von Anfang an, vom Fenster aus, von klein auf. */
    private boolean from(List<Token> ts, int i, int j) {
        String p = ts.get(j).low;
        if (!p.matches("an|ab|aus|auf|her")) return false;
        int k = j - 1;
        while (k > i && k > j - 8 && !ts.get(k).low.matches("vo[nm]") && !",;:".contains(ts.get(k).text)) k--;
        if (!ts.get(k).low.matches("vo[nm]") || k == j - 1) return false;
        String last = ts.get(j - 1).text, verb = whole(ts, i, j);
        // Ich rufe dich von hier an; von hier an: from here on
        if (SINCE.contains(last)) return !(p.equals("an") && verb.equals("anrufen") && last.matches("hier|dort|unten|oben"));
        if (p.equals("an")) return TIME.matcher(last).matches() || last.matches(".*(?:tag|monat|jahr|seite|stunde|woche)");
        if (p.equals("ab")) return last.equals("Uhr");
        if (p.equals("auf")) return last.matches("Grund|Kindheit|Kindesbeinen");
        // von zu Hause aus, von der Straße aus: one noun after von; Er sucht von den Bildern eins aus
        int nouns = 0;
        for (int x = k + 1; x < j; x++) if (!ts.get(x).text.equals(ts.get(x).low) && !(x > k + 1 && ts.get(x - 1).low.matches("de[rs]|seine[rs]|ihre[rs]"))) nouns++;
        if (nouns > 1 || !Character.isUpperCase(last.charAt(0))) return false;
        return p.equals("her") ? !verb.endsWith("stellen") : !FROM.contains(verb.substring(3)) || two(ts, j, "zu", "Hause") && !verb.equals("ausziehen");
    }

    private static boolean two(List<Token> ts, int j, String a, String b) {
        return word(ts, j - 2).equals(a) && word(ts, j - 1).equals(b);
    }

    // ------------------------------------------------------------------ its verb

    /** The finite verb the prefix {@code j} belongs to: the nearest one before it in the sentence; -1 when none fits. */
    private int owner(List<Token> ts, int j, Set<Integer> taken) {
        boolean crossed = false;
        for (int i = j - 1; i >= 0 && i > j - 50; i--) {
            Token t = ts.get(i);
            if (!t.word) {
                if (t.text.equals("\n")) {
                    if (i > 0 && ts.get(i - 1).text.equals("\n")) return -1;
                } else if (t.text.equals(".") && i > 0 && (Character.isDigit(ts.get(i - 1).text.charAt(0)) || SHORT.contains(ts.get(i - 1).low))) {
                    continue;                                              // am 3. Mai, Dr. Meier
                } else if ("–—)]".contains(t.text)) {
                    // lesen Sie den Text (Seite 5) vor: over the brackets, or over the words between two dashes
                    String open = t.text.equals(")") ? "(" : t.text.equals("]") ? "[" : t.text;
                    int k = i - 1;
                    while (k > 0 && !ts.get(k).text.equals(open) && !".!?".contains(ts.get(k).text)) k--;
                    if (k < 0 || !ts.get(k).text.equals(open)) return -1;
                    i = k;
                } else if (".!?…:;([".contains(t.text)) {
                    return -1;
                } else if (t.text.equals(",")) {
                    // ruft die Frau, die er getroffen hat, an: over the clause between
                    int k = i - 1;
                    while (k > 0 && ts.get(k).word) k--;
                    if (k >= 0 && ts.get(k).text.equals(",") && UNDER.matcher(word(ts, k + 1) + " " + word(ts, k + 2)).matches()) i = k;
                    else crossed = true;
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
            if (finite(t.low).isEmpty() && !(orders(ts, i, start) && !order(t.low, start).isEmpty())) continue;
            if (whole(ts, i, j) != null) return i;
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

    /** How a clause begins that may stand between a verb and its prefix. */
    private static final Pattern UNDER = Pattern.compile("(?:(?:in|an|auf|mit|von|zu|bei|für|über|um|aus|nach|vor|unter|durch) )?(?:der|die|das|den|dem|denen|dessen|deren) .*"
            + "|(?:in|an|auf|mit|von|zu|bei|für|über|um|aus|nach|vor|unter|durch) (?:der|die|das|den|dem|denen)|(?:wenn|weil|dass|ob|obwohl|als|wie|was|wo|bevor|nachdem|während|da|um|ohne|statt|wer|wen|wem) .*");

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

    /** A verb form that is no infinitive, no strong participle (weist … entschieden zurück) and no word of another kind (neue, große). */
    private boolean sure(String low) {
        if (GermanVerbs.isInfinitive(low) && GermanVerbs.lemmas(low).contains(low) || lists.adjectiveBase(low) != null) return false;
        String v = low.endsWith("en") ? GermanVerbs.knownLemma(low) : null;
        if (v != null && participle(v).equals(low)) return false;
        Dict.Entry e = lists.deDict == null ? null : lists.deDict.find(low);
        return e == null || !e.word.equals(low);
    }

    /** The known verb of the form {@code i} with the prefix {@code j}, or null. */
    private String whole(List<Token> ts, int i, int j) {
        String p = ts.get(j).low;
        // er läuft hinter ihr her: hinterherlaufen
        if (p.equals("her")) for (int k = i + 1; k < j; k++) if (ts.get(k).low.equals("hinter")) p = "hinterher";
        // Hast du den Ausweis dabei? but: Ich habe kein gutes Gefühl dabei
        if (p.equals("dabei")) for (int k = i + 1; k < j; k++) if (ts.get(k).text.matches("Angst|Gefühl|Probleme?|Spaß|Freude|Glück|Schmerzen|Ideen?|Mühe|Schwierigkeiten|Lust|Recht|Zweifel|Hintergedanken")) return null;
        // sie sitzen um den Tisch herum: no herumsitzen
        if (p.equals("herum")) for (int k = i + 1; k < j; k++) if (ts.get(k).low.equals("um")) return null;
        String key = ts.get(i).low + " " + p + (opens(ts, i) ? "!!" : orders(ts, i, false) ? "!" : ""), have = wholes.get(key);
        if (have == null) {
            have = "";
            List<String> of = new ArrayList<>(finite(ts.get(i).low));
            if (orders(ts, i, opens(ts, i))) of.addAll(order(ts.get(i).low, opens(ts, i)));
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

    private static boolean takesPrefix(String verb) {
        return !verb.equals("sein") && !verb.equals("möchten") && !GermanVerbs.isModal(verb);
    }

    private String known(String prefix, String verb) {
        String whole = prefix + verb, two = prefix + " " + verb;
        if (prefix.equals("mit") && verb.length() > 8 && verb.matches("(?:über|unter|wider|hinter|ver|zer|ent|emp|er|be|ge|miss).*")) return null;
        if (!takesPrefix(verb) || whole.equals("wiederholen") || whole.equals("übersetzen")) return null;
        if (lists.deDict != null) {
            if (lists.deDict.exact(whole) != null || lists.deDict.exact("sich " + whole) != null) return apart(whole, prefix) ? whole : null;
            if (lists.deDict.exact(two) != null) return two;
        }
        if (levels != null && levels.get(whole) != null) return whole;
        if (prefix.matches("zusammen|wieder|dazu") && ALONE.contains(verb) || verb.equals("haben") || verb.equals("werden")) return null;
        if (lists.de != null && lists.de.known(whole) && Character.isLowerCase(lists.de.canonical(whole).charAt(0)) && apart(whole, prefix)) return whole;
        return SURE.contains(prefix) && MOVES.contains(verb) && lists.deDict != null && lists.deDict.exact(verb) != null ? whole : null;
    }

    /** Whether the verb's prefix stands apart: not überarbeiten (Er arbeitet den Tag über), unterhalten. */
    private static boolean apart(String whole, String prefix) {
        if (!prefix.matches("über|unter|um|durch|wieder")) return true;
        Conjugation c = GermanVerbs.conjugate(whole);
        return c == null || c.tenses.get(0).form(2).trim().endsWith(" " + prefix);
    }

    /** The infinitives a word is a finite form of: kommt → kommen; none for other words. */
    List<String> finite(String low) {
        return finite.computeIfAbsent(low, k -> infinitives(k, false, false));
    }

    /**
     * The infinitives a word is an order of: ruf → rufen, nimm → nehmen (and schon → schonen: only where an order may stand).
     * @param first at the beginning of a sentence, where also "Halt" may be one (Halt bitte die Tür auf)
     */
    List<String> order(String low, boolean first) {
        return orders.computeIfAbsent(first ? low + "!" : low, k -> infinitives(low, true, first));
    }

    private List<String> infinitives(String low, boolean order, boolean first) {
        List<String> out = new ArrayList<>();
        if (!low.matches("[a-zäöüß]{2,}") || NEVER.contains(low)) return out;
        // schon, frei, weit: words of their own, no orders to schonen and freien
        Dict.Entry own = order && lists.deDict != null && !(first && low.equals("halt")) ? lists.deDict.exact(low) : null;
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
        // vorgefallen, zusammengeschlagen: the participle of fallen, schlagen first (not gefallen); one word leaves no doubt
        String strong = rest.startsWith("ge") && rest.endsWith("n") ? GermanVerbs.knownLemma(prefix + rest) : null;
        if (strong != null && strong.startsWith(prefix) && isVerb(strong.substring(prefix.length()))) return strong;
        if (rest.startsWith("ge") || rest.endsWith("iert")) for (String v : GermanVerbs.lemmas(rest))
            if (isVerb(v) && participle(v).equals(rest) && !v.equals(rest)) return prefix + v;
        List<String> of = new ArrayList<>(finite(rest));
        if (rest.startsWith("zu") && isVerb(rest.substring(2))) of.add(rest.substring(2));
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

    /** The infinitive of a participle (befragt → befragen), or null. */
    static String of(String participle) {
        for (String v : GermanVerbs.lemmas(participle)) if (participle(v).equals(participle)) return v;
        return null;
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
