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
            + "setzen werfen schicken führen schauen sehen blicken gucken rufen geben lassen drehen schleichen marschieren treten heben reißen schreiben schlucken hüpfen strömen stürmen fliehen flüchten kehren gießen schütten beugen lehnen gleiten");

    private static final Set<String> JOIN = set("und oder aber sondern denn");
    /** What may follow the prefix although the sentence goes on: "ging zurück in die Küche", "kommst du mit ins Kino". */
    private static final Set<String> GOES_ON = set("in ins im zu zum zur nach auf aus vom von mit an ans am bis über durch für wegen um "
            + "als wie weil dass wenn damit ob");
    /** After "mit" fewer: "rechnet mit über hundert Gästen" is no mitrechnen. */
    private static final Set<String> WITH = set("in ins im zu zum zur nach auf ans an wenn weil dass damit ob");
    /** "ab und zu", "auf und ab", "hin und her", "nach und nach", "nach wie vor": no prefixes. */
    private static final Pattern FIXED = Pattern.compile("(?<![\\p{L}])(?:ab und zu|ab und an|auf und ab|auf und davon|hin und her|hin und wieder|hin und zurück|"
            + "nach und nach|nach wie vor|durch und durch|über und über|an und für sich|um und um)(?![\\p{L}])");
    /** After von and before an or ab: from now on, from Monday on, from the first page on. */
    private static final String NOW = "nun|jetzt|klein|vornherein", SOON = "heute|morgen|da|hier";
    private static final Pattern TIME = Pattern.compile("Anfang|Beginn|Kindheit|Kindesbeinen|Kind|Jugend|Geburt|Uhr|Augenblick|Moment|Zeitpunkt|Alter|Abend|Mittag|Nacht"
            + "|.*(?:[Tt]age?|[Mm]onat|[Jj]ahre?|[Ss]tunde|[Ww]oche|[Mm]inute|[Ss]ekunde)|Mittwoch|Januar|Februar|März|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember|\\p{N}+");
    /** With these "an" is the verb's also after "von heute", "von hier": Ich höre mir das Lied von heute an. */
    private static final Set<String> ON = set("anrufen ansehen anschauen anhören anziehen anprobieren ankommen annehmen anmachen anschalten");
    /** Nearly every verb with ab goes with von (hängt von dir ab, holt mich von hier ab); these seldom: Er arbeitet von heute ab. */
    private static final Set<String> OFF = set("arbeiten gelten lernen essen spielen laufen kaufen leben wohnen schlafen");
    /**
     * What is done from a place, though the verb also exists with aus: Man sieht das Meer vom Turm aus. With all others aus
     * is the verb's: Sie stieg vom Bus aus, Ich fülle das Formular vom Amt aus.
     */
    private static final Set<String> OUT = set("sehen schauen blicken gucken hören rufen sprechen reden schreiben schreien singen grüßen lächeln winken arbeiten "
            + "lernen lesen spielen fahren fliegen laufen reisen wandern kommen führen schicken senden steuern leiten bezahlen starten springen werfen "
            + "leuchten schießen kämpfen fischen denken wirken leben warten fragen");
    /** What is switched off: Er macht das Licht vom Bett aus; but: Ich mache alles vom Handy aus. */
    private static final Pattern SWITCHED = Pattern.compile("(?i).*(?:licht|lampe|radio|fernseher|musik|computer|laptop|handy|herd|ofen|heizung|feuer|kerzen?|maschine|gerät|motor|kamera|ton|tv|wecker)e?");
    /** "meiner Meinung nach", "der Reihe nach": in the opinion of. */
    private static final Pattern OPINION = Pattern.compile("Meinung|Erfahrung|Ansicht|Auffassung|Überzeugung|Einschätzung|Schätzung(?:en)?|Reihe|Anschein|Eindruck|Vernehmen");
    /** "dem Namen nach", "den Angaben nach": according to; but "Er denkt über den Plan nach", "Sie gab ihrem Gefühl nach". */
    private static final Pattern ACCORDING = Pattern.compile("Namen|Aussagen?|Angaben?|Bericht(?:en)?|Gefühl|Größe|Alter|Aussehen|Plan|Gesetz|Sinn|Wortlaut|Prinzip|Wissen|Natur|Herkunft|Logik|Art");
    /** Whose nach takes the dative as well: Er ging dem Bericht nach. */
    private static final Set<String> AFTER = set("nachgeben nachgehen nachspüren nachhängen nachhelfen nachtrauern nachlaufen nachrennen nachsehen nacheifern nachkommen");
    /** How long: Sie tanzten bis in die Nacht hinein. */
    private static final Pattern LONG = Pattern.compile(".*(?:[Nn]acht|[Aa]bend|[Mm]orgen|[Mm]ittag|[Ss]tunden?|[Hh]erbst|[Ww]inter|[Ss]ommer|[Ff]rühling|[Ff]rühjahr|[Jj]ahre?|[Aa]lter|[Zz]eit|[Jj]ahrhundert)");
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
            if (verb == null || from(ts, i, j, verb)) continue;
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
        if (!t.word) return ends(text, ts, n) && !goes(ts, p, n);
        if (JOIN.contains(t.low)) return joins(ts, j, n);
        String after = word(ts, n + 1);
        // Er fängt an zu weinen; Er sieht aus wie …; Er ging zurück in die Küche; Kommst du mit ins Kino?
        if (t.low.equals("zu") && !p.equals("zu") && !p.equals("um") && after.equals(after.toLowerCase(Locale.GERMAN)) && after.endsWith("n")) return true;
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

    /** Whether the sentence goes on with what the word is the preposition or article of: ein, zwei Bücher; mit: Anna und Tom; mit, sagen wir, zehn Leuten. */
    private static boolean goes(List<Token> ts, String p, int n) {
        String mark = ts.get(n).text, next = n + 1 < ts.size() ? ts.get(n + 1).text : "", low = next.toLowerCase(Locale.GERMAN);
        if (p.equals("ein")) {
            if (mark.equals(",") && low.matches("höchstens|vielleicht|maximal|manchmal|allerhöchstens")) low = word(ts, n + 2).toLowerCase(Locale.GERMAN);
            return mark.equals(",") && (Numbers.valueOf(low) >= 0 || !low.isEmpty() && Character.isDigit(low.charAt(0)));
        }
        if (mark.equals(":")) {
            // Auf dem Schild steht auf: …; steht mit durch: …
            if (low.equals(p) || p.equals("auf") && word(ts, n - 2).matches("st(?:eht|and|ehen|anden)") || !word(ts, n - 2).equals("aus") && PREPOSITIONS.contains(word(ts, n - 2))) return true;
            if (!p.matches("mit|bei|zu|an|auf|von") || next.isEmpty() || !Character.isUpperCase(next.charAt(0))) return false;
            // Sie fährt mit: Anna, Tom und Lisa. But: Hören Sie zu: Dialog 3; Er kündigt an: Morgen kommt der Chef; Er zählt auf: Brot, Käse
            if (p.equals("zu") && !word(ts, n - 2).matches("(?i)(?:geh|ging|fahr|fähr|fuhr|komm|kam|lauf|läuf|lief|will|woll|muss|müss).*")) return false;
            if (p.matches("an|auf") && !word(ts, n - 2).matches("denkt|denke|denken|denkst|dachten?|wartet|warte|warten|wartest|warteten?|achtet|achte|achten|achtest|hofft|hoffe|hoffen")) return false;
            return JOIN.contains(word(ts, n + 2)) || n + 2 < ts.size() && ts.get(n + 2).text.equals(",") || word(ts, n + 2).isEmpty() && Names.person(next);
        }
        // arbeitet mit, soweit ich weiß, drei Leuten; wohnt bei, ich glaube, seiner Tante
        if (!mark.equals(",") || !p.matches("mit|bei|zu|an|auf|aus|nach|vor|um|über|unter|durch")
                || !(low.matches("soweit|sagen|sozusagen") || (low + " " + word(ts, n + 2).toLowerCase(Locale.GERMAN)).matches("ich (?:glaube|denke|meine|schätze)|(?:glaube|denke|meine|schätze) ich|wie (?:ich|du|er|sie|wir|man|gesagt|immer|üblich)"))) return false;
        int k = n + 1;
        while (k < ts.size() && ts.get(k).word) k++;
        return k + 1 < ts.size() && ts.get(k).text.equals(",") && ts.get(k + 1).word && !JOIN.contains(ts.get(k + 1).low);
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
        // Der Infinitiv steht ohne zu, die Person steht mit durch: a word that is spoken of
        if (PREPOSITIONS.contains(p.low) && (low.matches("ohne|für|bei|von|kein") || low.equals("mit") && (!p.low.matches("an|auf|aus|ab|vor") || two.matches("steht|stehen")))) return true;
        // Vor einem Nomen steht die Präposition durch; but: schrieb sich jedes Wort auf
        if (low.equals("stehen") && before.matches("Präposition|Vorsilbe|Präfix|Partikel|Konjunktion")) return true;
        // Angst haben vor, Rücksicht nehmen auf
        if (low.matches("haben|nehmen") && word(ts, j - 2).matches("Angst|Lust|Interesse|Einfluss|Rücksicht|Stellung|Bezug|Abschied|Kontakt")) return true;
        // Dativ nach helfen, danken, mit, bei, von: one of a list
        if (j > 0 && j + 1 < ts.size() && ts.get(j - 1).text.equals(",")
                && (ts.get(j + 1).text.equals(",") || JOIN.contains(ts.get(j + 1).low) && PREPOSITIONS.contains(word(ts, j + 2)))) return true;
        // weit weg; but: Sie geht in fünf Minuten weg
        if (p.low.equals("weg")) return low.equals("weit");
        // bis in die Nacht hinein
        if (p.low.equals("hinein") && LONG.matcher(before).matches()) for (int k = j - 1; k > 0 && k > j - 6 && !word(ts, k).isEmpty(); k--) if (ts.get(k).low.equals("bis")) return true;
        return false;
    }

    /** Whether "nach" belongs to the words before it: meiner Meinung nach, dem Namen nach, den Angaben nach. */
    private static boolean according(List<Token> ts, int i, int j, String verb) {
        String noun = word(ts, j - 1);
        boolean opinion = OPINION.matcher(noun).matches();
        if (!opinion && !ACCORDING.matcher(noun).matches()) return false;
        int k = j - 2;
        while (k > i && word(ts, k).equals(ts.get(k).low) && !PREPOSITIONS.contains(ts.get(k).low) && !ts.get(k).low.matches(OF_WHOM)) k--;
        String of = k > i ? ts.get(k).low : "";
        // über den Plan, über deine Meinung, das Gesetz, den Namen: no dative
        return (of.isEmpty() ? k == j - 2 && noun.endsWith("en") && !noun.equals("Namen") : of.equals("den") ? noun.endsWith("en") && !noun.equals("Namen") || noun.equals("Angaben") : of.matches(".*e[mr]"))
                && !PREPOSITIONS.contains(word(ts, k - 1).toLowerCase(Locale.GERMAN)) && (opinion || !AFTER.contains(verb));
    }

    private static final String OF_WHOM = "de[rmn]|(?:ein|mein|dein|sein|kein|ihr|unser|eur|dies|jed|all)e[rmn]|das|die|(?:ein|mein|dein|sein|ihr|unser|dies|all)(?:e|es)?";

    /**
     * Whether "von …" before the prefix goes with it and not with the verb: von Anfang an, vom Fenster aus, von klein auf.
     * Only where it surely does: a verb the lists have with this prefix is the more likely one (Das hängt von dir ab, Wir
     * fangen von vorn an, Sie gibt das Geld von Papa aus).
     */
    private boolean from(List<Token> ts, int i, int j, String whole) {
        String p = ts.get(j).low;
        if (p.equals("nach")) return according(ts, i, j, whole);
        if (!p.matches("an|ab|aus|auf|her")) return false;
        int k = j - 1;
        while (k > i && k > j - 8 && !ts.get(k).low.matches("vo[nm]")) {
            // vom Finanzamt am Montag an, von Oma heute an: something else stands between
            if (ts.get(k).low.matches("wie|als") || !ts.get(k).word && !Character.isDigit(ts.get(k).text.charAt(0)) && !ts.get(k).text.equals(".") || !ts.get(k).low.equals("zu") && PREPOSITIONS.contains(ts.get(k).low)) return false;
            if (k < j - 1 && Character.isUpperCase(ts.get(k).text.charAt(0)) && word(ts, k + 1).equals(ts.get(k + 1).low) && !ts.get(k + 1).low.matches("de[rs]|(?:sein|ihr|mein)e[rs]")) return false;
            k--;
        }
        if (k == i || k == j - 1 || !ts.get(k).low.matches("vo[nm]")) return false;
        String last = ts.get(j - 1).text, verb = whole.substring(whole.indexOf(p) + p.length()).trim();
        boolean one = k == j - 2;
        if (p.equals("an") || p.equals("ab")) {
            if (verb.equals("fangen")) return false;
            if (one && last.matches(NOW)) return true;
            if (one && last.matches(SOON)) return p.equals("an") ? !ON.contains(whole) : OFF.contains(verb);
            // vom ersten Treffen an, von Seite 5 an; but: Er sah mich von der Seite an
            boolean first = word(ts, j - 2).matches("(?:aller)?erste[nr]|Seite|Zeile|Kapitel") && p.equals("an");
            return first || TIME.matcher(last).matches() && (p.equals("an") ? last.matches("Anfang|Beginn|Kind.*|Jugend|Geburt") || !ON.contains(whole) : OFF.contains(verb));
        }
        if (p.equals("auf")) return last.matches("klein|jung|Grund|Kindheit|Kindesbeinen|Jugend");
        if (p.equals("her")) return !verb.matches("stellen|geben|holen|bringen|richten|rühren|zeigen");
        // Er tut das von sich aus; Er geht immer von sich aus
        if (last.equals("sich")) return !verb.equals("gehen");
        int nouns = 0;
        for (int x = k + 1; x < j; x++) if (!ts.get(x).text.equals(ts.get(x).low) && !(x > k + 1 && ts.get(x - 1).low.matches("de[rs]|seine[rs]|ihre[rs]"))) nouns++;
        if (nouns > 1 || nouns == 0 && !last.matches("hier|dort|da|drüben|oben|unten|innen|außen|vorne?|hinten|draußen|drinnen|mir|dir|uns")) return false;
        // Von außen: Es sieht von außen aus wie ein Schloss
        if (verb.equals("sehen") && word(ts, j + 1).matches("wie|als")) return false;
        if (verb.equals("machen")) {
            for (int x = i + 1; x < k; x++) if (SWITCHED.matcher(ts.get(x).text).matches()) return false;
            return true;
        }
        return OUT.contains(verb) || (one && last.matches("hier|dort|da|drüben") || two(ts, j, "zu", "Hause")) && !verb.matches("ziehen|schalten");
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
            // der weiche Laut kommt zurück: an adjective before its noun
            String noun = word(ts, i + 1);
            if (i > 0 && !noun.isEmpty() && Character.isUpperCase(noun.charAt(0)) && !noun.equals("Sie") && ts.get(i - 1).low.matches(OF_WHOM) && lists.adjectiveBase(t.low) != null) continue;
            if (finite(form(ts, i)).isEmpty() && !(orders(ts, i, start) && !order(t.low, start).isEmpty())) continue;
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
        // Ich schau mal nach, Dann mach ich das Licht aus
        return b.text.equals(",") || JOIN.contains(b.low) || b.low.equals("bitte") || b.low.equals("dann") || b.low.equals("ich") || word(ts, i + 1).equals("ich");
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

    /** The word as a verb's form: "weise" beside ich is of weisen (Ich weise darauf hin), else wise. */
    private static String form(List<Token> ts, int i) {
        String low = ts.get(i).low;
        return low.equals("weise") && (i > 0 && ts.get(i - 1).low.equals("ich") || word(ts, i + 1).equals("ich")) ? "weist" : low;
    }

    /** The known verb of the form {@code i} with the prefix {@code j}, or null. */
    private String whole(List<Token> ts, int i, int j) {
        String p = ts.get(j).low;
        // er läuft hinter ihr her: hinterherlaufen
        if (p.equals("her")) for (int k = i + 1; k < j; k++) if (ts.get(k).low.equals("hinter")) p = "hinterher";
        // Hast du den Ausweis dabei? but: Ich habe kein gutes Gefühl dabei
        if (p.equals("dabei")) for (int k = i + 1; k < j; k++) if (ts.get(k).text.matches("Angst|Gefühl|Probleme?|Spaß|Freude|Glück|Schmerzen|Ideen?|Mühe|Schwierigkeiten|Lust|Recht|Zweifel|Hintergedanken")) return null;
        // Der Urlaub steht dir zu; but: Nach müssen steht nie zu, steht nach helfen und lernen zu
        if (p.equals("zu") && (word(ts, j - 1).matches("nie|nur|immer|oft|meist|meistens|auch|ebenso") || GermanVerbs.isInfinitive(word(ts, j - 1))) && finite(ts.get(i).low).contains("stehen")) {
            boolean whom = false;
            for (int k = Math.max(0, i - 4); k < j; k++) whom |= ts.get(k).low.matches("mir|dir|ihm|ihr|uns|euch|ihnen|den|wem|(?:[dmsk]|ein|mein|dein|sein|kein|ihr|jed|unser)em");
            if (!whom) return null;
        }
        // sie sitzen um den Tisch herum: no herumsitzen
        if (p.equals("herum")) for (int k = i + 1; k < j; k++) if (ts.get(k).low.equals("um")) return null;
        String key = form(ts, i) + " " + p + (opens(ts, i) ? "!!" : orders(ts, i, false) ? "!" : ""), have = wholes.get(key);
        if (have == null) {
            have = "";
            List<String> of = new ArrayList<>(finite(form(ts, i)));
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
        if (!takesPrefix(verb) || whole.matches("wiederholen|übersetzen|andenken|aufwarten")) return null;
        // gefiel vom ersten Tag an: angefallen is a form of anfallen, no verb
        if (verb.startsWith("ge") && participle(prefix + verb.substring(2)).equals(whole)) return null;
        if (lists.deDict != null) {
            if (lists.deDict.exact(whole) != null || lists.deDict.exact("sich " + whole) != null) return apart(whole, prefix) ? whole : null;
            if (lists.deDict.exact(two) != null) return two;
        }
        if (levels != null && levels.get(whole) != null && apart(whole, prefix)) return whole;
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
