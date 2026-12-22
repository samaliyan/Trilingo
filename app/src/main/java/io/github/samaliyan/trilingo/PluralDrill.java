package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The plural of German nouns: "das Haus → die …" (Häuser). The nouns are the learner's saved German nouns
 * first, then nouns of their level. A missing umlaut or a small first letter is "almost". Pure Java.
 */
final class PluralDrill {
    static final int RIGHT = 0, ALMOST = 1, WRONG = 2;

    static final class Item {
        final String noun, article, plural;

        Item(String noun, String article, String plural) {
            this.noun = noun;
            this.article = article;
            this.plural = plural;
        }
    }

    private PluralDrill() {
    }

    /**
     * Questions from {@code words} (in this order, each noun once): nouns with one article and a plural of
     * their own (not plural-only nouns like Leute, not nouns without a plural) that people use: the plural is
     * in {@code used}, the list of German words in use (so no "die Milche", which a dictionary lists but
     * nobody says).
     */
    static List<Item> items(List<String> words, Nouns nouns, Words used, int max) {
        List<Item> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (nouns == null) return out;
        for (String w : words) {
            if (out.size() >= max) break;
            if (w == null) continue;
            String clean = Text.clean(w);
            for (String a : new String[]{"der ", "die ", "das "}) if (clean.startsWith(a)) clean = clean.substring(4);
            if (clean.isEmpty() || clean.contains(" ")) continue;
            if (!asked(clean)) continue;
            // the levels' lists are in small letters ("abendessen"): the word as the word list writes it
            // ("Abendessen"); a verb or an adjective stays small ("essen", "schnell") and is left out
            if (!Character.isUpperCase(clean.charAt(0)) && used != null) clean = used.canonical(clean);
            if (!Character.isUpperCase(clean.charAt(0))) continue;
            Nouns.Info info = nouns.exact(clean);
            if (info == null || info.pluralOnly || info.genders.size() != 1 || !info.also.isEmpty() || !info.noun.equals(clean)) continue;
            String plural = info.plural();
            if (plural.isEmpty() || plural.contains(" ") || used != null && !used.known(plural) || !seen.add(clean)) continue;
            out.add(new Item(clean, info.articles(), plural));
        }
        return out;
    }

    /**
     * Nouns not asked: those whose plural is in the word list but hardly used (Sicherheit, Milch, Unterricht), forms
     * of other words, and rude ones.
     */
    private static final Set<String> NOT_ASKED = new java.util.HashSet<>(java.util.Arrays.asList(
            "milch", "unterricht", "fieber", "gemüse", "obst", "wasser", "brokkoli", "geld", "luft", "sicherheit", "tod", "rum",
            "besitz", "frieden", "donner", "champagner", "gnade", "nebel", "not", "realität", "verantwortung", "höflichkeit",
            "freiheit", "freude", "schönheit", "iren", "himmel", "mitte", "majestät", "wetter", "musik", "liebe", "glück", "hunger",
            "durst", "schnee", "regen", "ruhe", "stress", "zucker", "reis", "butter", "fleisch", "post", "status",
            "einkommen", "fräulein", "forschung", "sicht", "launen", "kohle", "krebs", "schlucken",
            "blas", "west", "arsch", "arschloch", "bastard", "schlampe", "wichser", "mistkerl", "vollidiot", "idiot", "trottel",
            "sau", "freak", "hintern", "maul", "fotze", "hurensohn", "hure", "nutte", "schwuchtel", "scheißkerl", "scheißer",
            "klugscheißer", "drecksack", "dreckskerl", "krüppel", "depp", "blödmann", "dummkopf", "penner", "porno",
            "schwanzlutscher", "schlappschwanz", "spinner", "vergewaltigung", "vergewaltiger", "zigeuner", "bordell", "luder",
            "schweinehund", "schwanz", "muschi", "penis", "orgasmus", "kondom", "weib", "höschen", "busen", "po", "junkie", "joint",
            "stripperin", "weichei", "schwachkopf", "versager", "selbstmord",
            // no singular of their own (der Kerl, der Papa) or no noun anybody uses
            "kerle", "papas", "schenk", "spaghetti",
            "friede", "wille", "dauer", "lob", "tausch", "gehör", "schimmer", "timing"));

    /** Whether the plural of this noun ("Haus", "das Haus") is worth asking. */
    static boolean asked(String noun) {
        String w = Text.clean(noun == null ? "" : noun).toLowerCase(Locale.ROOT);
        return !NOT_ASKED.contains(w.replaceFirst("^(der|die|das) ", ""));
    }

    /**
     * A round as text, for the screen's saved state: one noun a line (noun, article, plural), "+" after a noun
     * answered wrong (it is asked again at the end: the same item stands twice in {@code queue}).
     */
    static String save(List<Item> queue, Set<Item> again) {
        StringBuilder b = new StringBuilder();
        java.util.Set<Item> seen = new java.util.HashSet<>();
        for (Item i : queue) {
            b.append(i.noun).append('\t').append(i.article).append('\t').append(i.plural);
            // the second time it stands there it is the one asked again
            if (!seen.add(i)) b.append("\t+");
            b.append('\n');
        }
        return b.toString();
    }

    /**
     * The round of {@link #save} into {@code queue} and {@code again} (emptied first); false (both left empty)
     * when the text does not fit, then a new round is made.
     */
    static boolean restore(String saved, List<Item> queue, Set<Item> again) {
        queue.clear();
        again.clear();
        if (saved == null || saved.isEmpty()) return false;
        java.util.Map<String, Item> byNoun = new java.util.HashMap<>();
        for (String line : saved.split("\n")) {
            String[] f = line.split("\t");
            if (f.length < 3 || f[0].isEmpty() || f[2].isEmpty()) {
                queue.clear();
                again.clear();
                return false;
            }
            boolean repeat = f.length > 3 && "+".equals(f[3]);
            Item i = byNoun.get(f[0]);
            if (repeat && i != null && again.add(i)) {
                queue.add(i);
            } else if (!repeat && i == null) {
                i = new Item(f[0], f[1], f[2]);
                byNoun.put(f[0], i);
                queue.add(i);
            } else {
                queue.clear();
                again.clear();
                return false;
            }
        }
        return !queue.isEmpty();
    }

    // ------------------------------------------------------------------ the nouns answered wrong, kept

    /** How many nouns answered wrong are kept for the next rounds. */
    static final int MISSED_MAX = 30;

    /** The kept nouns answered wrong ("Haus\nTisch"), newest first; empty for none. */
    static List<String> missed(String record) {
        List<String> out = new ArrayList<>();
        if (record == null) return out;
        for (String w : record.split("\n")) {
            String t = w.trim();
            if (!t.isEmpty() && !t.contains("\t") && !out.contains(t)) out.add(t);
        }
        return out;
    }

    /** The record with {@code noun} answered wrong: first, at most {@link #MISSED_MAX} nouns. */
    static String addMissed(String record, String noun) {
        List<String> l = missed(record);
        if (noun == null || noun.trim().isEmpty() || noun.contains("\n") || noun.contains("\t")) return String.join("\n", l);
        l.remove(noun.trim());
        l.add(0, noun.trim());
        while (l.size() > MISSED_MAX) l.remove(l.size() - 1);
        return String.join("\n", l);
    }

    /** The record without {@code noun} (answered right in a later round, on its first try). */
    static String removeMissed(String record, String noun) {
        List<String> l = missed(record);
        if (noun != null) l.remove(noun.trim());
        return String.join("\n", l);
    }

    /** The words of a round: the kept nouns answered wrong first, then {@code rest} (each once, in that order). */
    static List<String> missedFirst(List<String> missed, List<String> rest) {
        Set<String> out = new LinkedHashSet<>(missed);
        out.addAll(rest);
        return new ArrayList<>(out);
    }

    /** Nouns with a second plural in use: both are right (the word list keeps one). */
    static final java.util.Map<String, String[]> ALSO = new java.util.HashMap<>();

    static {
        String[][] two = {{"Wort", "Wörter", "Worte"}, {"Risiko", "Risiken", "Risikos"}, {"Pizza", "Pizzen", "Pizzas"},
                {"Ski", "Skier", "Ski"}, {"Tunnel", "Tunnel", "Tunnels"}, {"Bonus", "Boni", "Bonusse"}, {"Taxi", "Taxis", "Taxen"},
                {"Ballon", "Ballons", "Ballone"}, {"Atlas", "Atlanten", "Atlasse"}, {"Konto", "Konten", "Kontos"},
                {"Komma", "Kommas", "Kommata"}, {"Thema", "Themen", "Themata"}, {"Globus", "Globen", "Globusse"},
                {"Kaktus", "Kakteen", "Kaktusse"}, {"Lexikon", "Lexika", "Lexiken"}, {"Bank", "Bänke", "Banken"},
                {"Balkon", "Balkone", "Balkons"}, {"Park", "Parks", "Parke"}, {"Test", "Tests", "Teste"},
                {"Saldo", "Salden", "Saldos"}, {"Espresso", "Espressos", "Espressi"}, {"Cello", "Cellos", "Celli"},
                {"Klima", "Klimas", "Klimata"}, {"General", "Generale", "Generäle"},
                {"Toast", "Toasts", "Toaste"}, {"Sauna", "Saunen", "Saunas"}, {"Stau", "Staus", "Staue"}, {"Couch", "Couchs", "Couches", "Couchen"},
                {"Ding", "Dinge", "Dinger"}, {"Kerl", "Kerle", "Kerls"}, {"Zirkus", "Zirkusse"}, {"Mechanismus", "Mechanismen"},
                {"Keks", "Kekse"}, {"Seemann", "Seeleute", "Seemänner"}, {"Wachmann", "Wachleute", "Wachmänner"},
                {"Geschäftsmann", "Geschäftsleute", "Geschäftsmänner"}, {"Labor", "Labore", "Labors"}, {"Paprika", "Paprika", "Paprikas"},
                {"Monitor", "Monitore", "Monitoren"}, {"Fleck", "Flecke", "Flecken"}, {"Kumpel", "Kumpel", "Kumpels"}, {"Onkel", "Onkel", "Onkels"},
                {"Mädel", "Mädel", "Mädels"}, {"Lkw", "Lkw", "Lkws"}, {"Pkw", "Pkw", "Pkws"}, {"Kilo", "Kilo", "Kilos"}, {"Gramm", "Gramm", "Gramme"},
                {"Karton", "Kartons", "Kartone"}, {"Pier", "Piers", "Piere"}, {"Wrack", "Wracks", "Wracke"}, {"Album", "Alben", "Albums"},
                {"Campus", "Campus", "Campusse"}, {"Bau", "Bauten", "Baue"}, {"Magen", "Mägen", "Magen"}, {"Sandwich", "Sandwichs", "Sandwiches"},
                {"Regenbogen", "Regenbogen", "Regenbögen"}, {"Wagen", "Wagen", "Wägen"}, {"Krankenwagen", "Krankenwagen", "Krankenwägen"},
                {"Lieferwagen", "Lieferwagen", "Lieferwägen"}, {"Wohnwagen", "Wohnwagen", "Wohnwägen"}, {"Streifenwagen", "Streifenwagen", "Streifenwägen"},
                {"Kragen", "Kragen", "Krägen"},
                {"Lastwagen", "Lastwagen", "Lastwägen"}};
        for (String[] t : two) ALSO.put(t[0], java.util.Arrays.copyOfRange(t, 1, t.length));
    }

    /** Whether nouns of this gender and form usually make their plural so (die Hand → Hände, der Mann → Männer do not). */
    private static boolean usual(Item item) {
        String n = item.noun;
        boolean die = item.article.equals("die"), das = item.article.equals("das");
        switch (ending(item)) {
            case NONE:
                return die ? n.toLowerCase(Locale.GERMAN).matches(".*(mutter|tochter)") : n.matches(".*(er|el|en|chen|lein)");
            case E:
                return !die;
            case ER:
                return das;
            case EN:
                return die || !das && n.endsWith("e");
            default:
                return true;
        }
    }

    /** What to say of a plural that nouns of its gender do not usually have: what they have, and the few like it. */
    private static String exception(Item item, boolean fa) {
        boolean die = item.article.equals("die"), das = item.article.equals("das");
        String heart = fa ? "این یک استثناست و باید آن را حفظ کنید. " : "An exception to learn by heart. ";
        switch (ending(item)) {
            case NONE:
                return die ? heart + (fa ? "بیشتر اسم‌های مؤنث در جمع \u200E-n یا \u200E-en می‌گیرند: die Lampe → die Lampen."
                        : "Most feminine nouns take -n or -en (die Lampe → die Lampen).")
                        : item.noun.matches("Ge.*e") && das ? fa ? "اسم‌های خنثایی که با \u200EGe- شروع و به \u200E-e ختم می‌شوند، در جمع تغییر نمی‌کنند: das Gebäude → die Gebäude."
                        : "Neuter nouns that begin with Ge- and end in -e keep their form (das Gebäude → die Gebäude)."
                        : heart + (fa ? "معمولاً فقط اسم‌های مذکر و خنثایی که به \u200E-er، \u200E-el، \u200E-en، \u200E-chen یا \u200E-lein ختم می‌شوند، در جمع پسوند نمی‌گیرند: der Lehrer → die Lehrer."
                        : "Most masculine and neuter nouns that keep their form end in -er, -el, -en, -chen or -lein (der Lehrer → die Lehrer).");
            case E:
                if (item.noun.endsWith("nis"))
                    return fa ? "اسم‌هایی که به \u200E-nis ختم می‌شوند، در جمع \u200E-nisse دارند: das Ergebnis → die Ergebnisse، die Kenntnis → die Kenntnisse."
                            : "Many nouns end in -nis; their plural is always -nisse (das Ergebnis → die Ergebnisse, die Kenntnis → die Kenntnisse).";
                return heart + (fa ? "بیشتر اسم‌های مؤنث در جمع \u200E-n یا \u200E-en می‌گیرند: die Frau → die Frauen. فقط چند اسم مؤنث کوتاه \u200E-e و اوملاوت می‌گیرند: die Hand → die Hände، die Nacht → die Nächte."
                        : "Most feminine nouns take -n or -en (die Frau → die Frauen); only some short ones take -e and an umlaut (die Hand → die Hände, die Nacht → die Nächte).");
            case ER:
                return heart + (fa ? "بیشتر اسم‌های مذکر در جمع \u200E-e می‌گیرند: der Tag → die Tage. فقط چند اسم مذکر \u200E-er می‌گیرند: der Mann → die Männer، der Wald → die Wälder."
                        : "Most masculine nouns take -e (der Tag → die Tage); only a few take -er (der Mann → die Männer, der Wald → die Wälder).");
            default:
                if (!das && item.noun.matches(".+(ent|ant|ist|or)") && !item.noun.equals("Christ"))
                    return fa ? "واژه‌های قرضی مذکری که به \u200E-ent، \u200E-ant، \u200E-ist یا \u200E-or ختم می‌شوند، معمولاً همین پسوند را می‌گیرند: der Student → die Studenten، der Polizist → die Polizisten، der Motor → die Motoren."
                            : "Masculine loan words in -ent, -ant, -ist and -or usually take it (der Student → die Studenten, der Polizist → die Polizisten, der Motor → die Motoren).";
                return das ? heart + (fa ? "بیشتر اسم‌های خنثی در جمع \u200E-e یا \u200E-er می‌گیرند: das Jahr → die Jahre، das Kind → die Kinder. فقط چند اسم خنثی \u200E-n یا \u200E-en می‌گیرند: das Auge → die Augen، das Bett → die Betten."
                        : "Most neuter nouns take -e or -er (das Jahr → die Jahre, das Kind → die Kinder); only a few take -n or -en (das Auge → die Augen, das Bett → die Betten).")
                        : heart + (fa ? "بیشتر اسم‌های مذکر در جمع \u200E-e می‌گیرند: der Tag → die Tage. بعضی از آن‌ها، بیشتر واژه‌های مربوط به انسان‌ها، \u200E-n یا \u200E-en می‌گیرند: der Mensch → die Menschen، der Nachbar → die Nachbarn."
                        : "Most masculine nouns take -e (der Tag → die Tage); some, above all words for people, take -n or -en (der Mensch → die Menschen, der Nachbar → die Nachbarn).");
        }
    }

    /** RIGHT, ALMOST (a missing umlaut or capital) or WRONG; "die" before the answer may be written or not. */
    static int check(String answer, Item item) {
        return check(answer, item, true);
    }

    /** {@code second}: the noun's second plural counts too. */
    private static int check(String answer, Item item, boolean second) {
        String a = Text.clean(answer == null ? "" : answer);
        if (a.toLowerCase(Locale.GERMAN).startsWith("die ")) a = a.substring(4).trim();
        a = a.replaceAll("[.,!?;:]+$", "").trim();          // "Häuser." is Häuser
        if (a.isEmpty()) return WRONG;
        if (a.equals(item.plural)) return RIGHT;
        // a second plural the dictionaries give too (Worte, Risiken)
        String[] also = second ? ALSO.get(item.noun) : null;
        if (also != null) for (String p : also) {
            if (a.equals(p)) return RIGHT;
            if (a.equalsIgnoreCase(p)) return ALMOST;
        }
        // the singular again is no answer, even where the plural only adds an umlaut (Vater → Väter)
        if (!item.plural.equals(item.noun) && fold(a).equals(fold(item.noun))) return WRONG;
        if (a.equalsIgnoreCase(item.plural)) return ALMOST;
        // a keyboard without umlauts: "Haeuser" for Häuser (only in the answer: a word like Abenteuer keeps its ue)
        String typed = a.replace("ae", "ä").replace("oe", "ö").replace("ue", "ü").replace("Ae", "Ä").replace("Oe", "Ö").replace("Ue", "Ü");
        if (fold(a).equals(fold(item.plural)) || fold(typed).equals(fold(item.plural))) return ALMOST;
        return WRONG;
    }

    /** The noun with the plural the learner wrote when that is its second one (Worte, Flecken): the one to show, say and explain. */
    static Item written(String answer, Item item) {
        String[] also = ALSO.get(item.noun);
        if (also != null) for (String p : also) if (!p.equals(item.plural) && check(answer, new Item(item.noun, item.article, p), false) != WRONG
                && check(answer, item, false) != RIGHT) return new Item(item.noun, item.article, p);
        return item;
    }

    /** How a plural is made: the ending added and whether a vowel took an umlaut. */
    static final int NONE = 0, E = 1, ER = 2, EN = 3, S = 4, OTHER = 5;

    /** The ending of {@code item}'s plural: NONE, E, ER, EN (also -n, -nen), S or OTHER (das Museum → Museen). */
    static int ending(Item item) {
        String n = item.noun, p = item.plural;
        String base = umlautFree(p);
        if (p.equals(n) || base.equals(n) && !p.equals(n)) return NONE;
        if (!p.startsWith(n) && !base.startsWith(n)) return OTHER;
        String rest = rest(item);
        // a doubled last consonant: der Bus → die Busse, das Ergebnis → die Ergebnisse
        if (rest.length() == 2 && rest.charAt(1) == 'e' && !n.isEmpty() && rest.charAt(0) == n.charAt(n.length() - 1)) return E;
        if (rest.length() == 3 && rest.endsWith("er") && !n.isEmpty() && rest.charAt(0) == n.charAt(n.length() - 1)) return ER;
        switch (rest) {
            case "e":
                return E;
            case "er":
                return ER;
            case "n":
            case "en":
            case "nen":
                return EN;
            case "s":
                return S;
            default:
                return OTHER;
        }
    }

    /** What the plural adds to the noun (after an umlaut is taken back): "er" for Haus → Häuser. */
    private static String rest(Item item) {
        String n = item.noun, p = item.plural;
        return p.length() >= n.length() ? p.substring(n.length()) : "";
    }

    /** Whether the plural puts an umlaut on a vowel of the noun (der Vater → die Väter). */
    static boolean umlaut(Item item) {
        return !item.plural.startsWith(item.noun) && umlautFree(item.plural).startsWith(item.noun);
    }

    /** The plural with its last umlaut taken back (Häuser → Hauser): to compare it with the singular. */
    private static String umlautFree(String p) {
        for (int i = p.length() - 1; i >= 0; i--) {
            char c = p.charAt(i), b = c == 'ä' ? 'a' : c == 'ö' ? 'o' : c == 'ü' ? 'u' : c == 'Ä' ? 'A' : c == 'Ö' ? 'O' : c == 'Ü' ? 'U' : 0;
            if (b != 0) return p.substring(0, i) + b + p.substring(i + 1);
        }
        return p;
    }

    /**
     * The rule behind the plural, in {@code explain} (Persian or English): what was added, then the general
     * rule for nouns of that kind with two examples, so the next noun can be guessed; where this noun does not
     * follow the rule of its gender, that it is an exception.
     */
    static String rule(Item item, Lang explain) {
        boolean fa = explain == Lang.FA, u = umlaut(item);
        // "‎-en": the mark keeps the hyphen in front of the ending in a right-to-left line
        String ends = fa ? "جمع این اسم با پسوند \u200E-" + rest(item) + (u ? " و اوملاوت" : "") + " ساخته می‌شود. "
                : "+" + rest(item) + (u ? " and an umlaut" : "") + ". ";
        if (!usual(item))
            return (ending(item) != NONE ? ends : fa ? u ? "این اسم در جمع پسوند نمی‌گیرد و فقط اوملاوت می‌گیرد. " : "این اسم در جمع تغییر نمی‌کند. "
                    : u ? "no ending, only an umlaut. " : "no change. ") + exception(item, fa);
        switch (ending(item)) {
            case NONE:
                return fa ? (u ? "این اسم در جمع پسوند نمی‌گیرد و فقط اوملاوت می‌گیرد. " : "این اسم در جمع تغییر نمی‌کند. ")
                        + "بیشتر اسم‌های مذکر و خنثایی که به \u200E-er، \u200E-el، \u200E-en، \u200E-chen یا \u200E-lein ختم می‌شوند، در جمع پسوند نمی‌گیرند: der Lehrer → die Lehrer، das Mädchen → die Mädchen. "
                        + "بعضی از آن‌ها اوملاوت می‌گیرند: der Vater → die Väter. "
                        + "دو اسم مؤنث هم فقط با اوملاوت جمع بسته می‌شوند: die Mutter → die Mütter، die Tochter → die Töchter."
                        : (u ? "no ending, only an umlaut" : "no change")
                        + ". Masculine and neuter nouns ending in -er, -el, -en, -chen or -lein usually keep their form (der Lehrer → die Lehrer, das Mädchen → die Mädchen), sometimes with an umlaut (der Vater → die Väter). Two feminine nouns only add an umlaut: die Mutter → die Mütter, die Tochter → die Töchter.";
            case E:
                return ends + (fa ? "بسیاری از اسم‌های مذکر و خنثی همین پسوند را می‌گیرند: der Tag → die Tage، das Jahr → die Jahre. اسم‌های مذکر اغلب اوملاوت هم می‌گیرند: der Stuhl → die Stühle."
                        : "Many masculine and neuter nouns work like this (der Tag → die Tage, das Jahr → die Jahre); masculine ones often add an umlaut (der Stuhl → die Stühle).");
            case ER:
                return ends + (fa ? "بسیاری از اسم‌های خنثای یک‌هجایی همین پسوند را می‌گیرند: das Kind → die Kinder. اگر مصوتشان a، o، u یا au باشد، اوملاوت هم می‌گیرند: das Haus → die Häuser."
                        : "Many one-syllable neuter nouns work like this (das Kind → die Kinder), with an umlaut where the vowel is a, o, u or au (das Haus → die Häuser).");
            case EN:
                return ends + (fa ? "بیشتر اسم‌های مؤنث در جمع \u200E-n یا \u200E-en می‌گیرند: die Lampe → die Lampen، die Frau → die Frauen. اسم‌های مذکری که به \u200E-e ختم می‌شوند هم معمولاً \u200E-n می‌گیرند: der Junge → die Jungen. اگر اسم به \u200E-in ختم شود، جمعش \u200E-innen دارد: die Lehrerin → die Lehrerinnen."
                        : "Most feminine nouns work like this (die Frau → die Frauen, die Lampe → die Lampen), and masculine nouns ending in -e (der Junge → die Jungen); -in becomes -innen (die Lehrerin → die Lehrerinnen).");
            case S:
                return ends + (fa ? "بسیاری از واژه‌های قرضی و اسم‌هایی که به مصوتی غیر از e ختم می‌شوند همین پسوند را می‌گیرند: das Auto → die Autos، das Hotel → die Hotels."
                        : "Loan words and nouns ending in a vowel other than -e (das Auto → die Autos, das Hotel → die Hotels).");
            default:
                return fa ? "جمع این اسم بی‌قاعده است و باید آن را حفظ کنید: das Museum → die Museen، das Thema → die Themen."
                        : "An irregular plural to learn by heart (das Museum → die Museen, das Thema → die Themen).";
        }
    }

    private static String fold(String s) {
        return s.toLowerCase(Locale.GERMAN).replace("ä", "a").replace("ö", "o").replace("ü", "u")
                .replace("ß", "ss");
    }
}
