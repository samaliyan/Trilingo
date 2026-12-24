package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The meanings of a German or English noun looked up in its plural: Geschäfte is shops (مغازه‌ها) and deals (معامله‌ها), as
 * Geschäft is shop and deal; springs is چشمه‌ها and فنر‌ها. The dictionaries have the singular only, so its meanings are offered
 * in the plural - those the plural has: Geschichten are stories and no history, Bänke benches and Banken banks. Pure Java.
 */
final class PluralMeanings {
    private PluralMeanings() {
    }

    /**
     * Plurals that have not all the meanings of their singular: the English of those they have, as the dictionaries give it
     * for the singular; nothing after the colon: none to choose from. Read through for every noun with a choice of meanings
     * whose plural is another word than its singular.
     */
    private static final String[] ONLY = {
            // a plural for each meaning
            "Banken:bank", "Bänke:bench", "Bands:band", "Bänder:tape", "Bände:volume", "Schilder:sign", "Schilde:shield",
            "Mütter:mother", "Sträuße:bouquet", "Steuern:tax", "Kiefern:pine", "Leitern:ladder",
            "Erben:heir", "Golfe:gulf", "Taue:rope", "Stars:star", "Stare:starling", "Stöcke:stick", "Ausdrücke:expression",
            "Drücke:pressure", "Töne:sound,tone", "Tone:clay", "Tore:gate,goal", "Toren:",
            // the other meanings have no plural, or it is not said
            "Gründe:reason", "Arten:kind", "Schätze:treasure", "Geschichten:story", "Länder:country,state", "Späße:joke",
            "Menschen:person", "Wahlen:election", "Erden:", "Stände:stand", "Züge:train,move", "Weisen:way",
            "Geister:spirit", "Blicke:look", "Völker:nation", "Räte:council", "Angebote:offer", "Seen:lake", "Gewalten:power",
            "Reihen:row,series", "Dienste:service,duty", "Mühen:effort", "Kohlen:coal", "Hoheiten:", "Röcke:skirt", "Einheiten:unit",
            "Bedeutungen:meaning", "Ströme:current", "Krebse:crab", "Spitzen:tip,peak", "Unterhaltungen:conversation",
            "Leitungen:line,pipe", "Stärken:strength", "Verfügungen:order", "Unglücke:accident", "Kreuze:cross",
            "Techniken:technique", "Führungen:guided tour", "Rettungen:rescue", "Werbungen:advertisement", "Kautionen:deposit",
            "Praxen:doctor's surgery", "Entfernungen:distance", "Löhne:wage", "Tarnungen:", "Moralen:", "Eigentume:",
            "Münzen:coin", "Genicke:neck", "Wüchse:", "Beförderungen:promotion", "Finsternisse:eclipse", "Begleitungen:escort",
            "Scheine:banknote", "Mängel:defect", "Reichtümer:", "Klemmen:clip", "Bezahlungen:payment", "Bestimmungen:regulation",
            "Bedarfe:", "Zustimmungen:", "Annahmen:assumption", "Abwechslungen:change", "Herzschläge:heartbeat",
            "Heilungen:cure", "Zölle:duty", "Körperverletzungen:", "Bildungen:formation", "Herrschaften:", "Tausche:", "Weiten:",
            "Nachfragen:inquiry", "Gehöre:", "Überzeugungen:belief", "Anschlüsse:connection", "Maße:measure", "Stiere:bull",
            "Bereitschaften:", "Ausschüsse:committee", "Belastungen:strain,burden", "Beteiligungen:stake",
            "Befreiungen:liberation,exemption", "Gefangenschaften:", "Kreisläufe:cycle", "Handwerke:trade",
            "Sicherungen:fuse,backup", "Bußen:fine", "Aufklärungen:explanation", "Einbildungen:", "Kälber:calf", "Genüsse:",
            "Fürsorgen:", "Versorgungen:", "Gipse:cast", "Anleitungen:instruction", "Entspannungen:", "Einverständnisse:",
            "Geschicke:fate", "Fotografien:photograph", "Isolationen:", "Verstopfungen:blockage", "Betreuungen:",
            "Verbrennungen:burn", "Rinder:cow", "Entstehungen:", "Erdöle:", "Bearbeitungen:", "Sozialversicherungen:",
            "Mehrzahlen:", "Volksmusiken:",
    };

    /** English nouns and the German of a meaning that has no plural, or whose plural says something else. */
    private static final java.util.Set<String> NONE = new java.util.HashSet<>(Arrays.asList(("change Wechselgeld, power Strom, rock Rock, "
            + "interest Zinsen, rule Herrschaft, flight Flucht, order Ordnung, fault Schuld, cheek Frechheit, nerve Frechheit, iron Eisen, "
            + "rest Rest, matter Materie, sight Sicht, appeal Reiz, debt Schulden, custody Sorgerecht, guilt Schuld, waste Verschwendung, "
            + "intelligence Intelligenz, humidity Feuchtigkeit, leadership Leitung, pop Popmusik, property Eigentum, supply Angebot, "
            + "direction Regie, capital Kapital, gear Ausrüstung, clay Lehm, employment Beschäftigung, employment Anstellung, craft Geschick, "
            + "mould Schimmel, mold Schimmel, plaster Gips, momentum Schwung, provision Versorgung, spotlight Rampenlicht, "
            + "probation Bewährung, receipt Empfang, share Teil").split(", ")));

    private static final Map<String, List<String>> HAS = new HashMap<>();

    static {
        for (String row : ONLY) {
            int at = row.indexOf(':');
            String words = row.substring(at + 1);
            HAS.put(row.substring(0, at), words.isEmpty() ? Collections.emptyList() : Arrays.asList(words.split(",")));
        }
    }

    /** The plurals written above (for tests). */
    static Map<String, List<String>> listed() {
        return HAS;
    }

    /**
     * The meanings of the noun whose plural {@code l} looks up, in the plural; empty when it is no plural, or has one meaning.
     * The meaning the answer of {@code l} names has that name (معاملات for معامله‌ها).
     */
    static List<Senses.Option> of(Lookup l, Nouns nouns, Dict de, Dict en) {
        List<Senses.Option> out = new ArrayList<>();
        if (l == null || nouns == null || de == null || en == null || l.results.isEmpty() || l.source == Lang.FA) return out;
        String q = Text.clean(l.query);
        boolean german = l.source == Lang.DE;
        String one = q.length() < 3 || q.contains(" ") ? null : german ? germanSingular(q, nouns, de) : englishSingular(q, en);
        Lookup single = one == null ? null : (german ? de : en).lookup(one, l.time);
        if (single == null) return out;
        Lang third = german ? Lang.EN : Lang.DE;
        List<String> only = german ? HAS.get(q) : null;
        List<Senses.Option> all = Senses.offered(single, null, german ? de : en, en, de, null);
        for (Senses.Option o : all) {
            String fa = o.lang == Lang.FA ? o.label : o.known.get(Lang.FA), its = o.known.get(third);
            if (!"noun".equalsIgnoreCase(o.kind) || fa == null || its == null || infinitive(fa)) continue;
            if (german ? only != null && !only.contains(its) : NONE.contains(one + " " + its)) continue;
            String many = persian(fa), more = german ? english(its) : german(its, one, nouns);
            if (more.isEmpty()) continue;
            Senses.Option p = new Senses.Option(many, Lang.FA, false, "noun");
            p.known.put(third, more);
            p.english = german ? more : english(o.english.isEmpty() ? one : o.english);
            p.also.put(Lang.FA, names(Lang.FA, o, fa, one, nouns));
            p.also.put(third, names(third, o, its, one, nouns));
            out.add(p);
        }
        // the meaning the answer is of, by its own word
        int f = said(l, Lang.FA, out), t = said(l, third, out);
        if (f >= 0) out.set(f, called(out.get(f), Text.clean(l.result(Lang.FA).text), null, null));
        if (t >= 0) out.set(t, called(out.get(t), out.get(t).label, third, Text.clean(l.result(third).text)));
        boolean named = german || f >= 0 || t >= 0;
        // (an English plural may be a verb: he matches, it springs; then the answer names none of the noun's meanings)
        return named && out.size() > 1 ? out : new ArrayList<>();
    }

    /** The noun whose plural is written {@code q}, a word the dictionary has not itself; else null. */
    private static String germanSingular(String q, Nouns nouns, Dict de) {
        if (!Character.isUpperCase(q.charAt(0)) || de.exact(q) != null) return null;
        Nouns.Info n = nouns.exact(q);
        return n == null || n.pluralOnly || n.noun.equals(q) || !n.isPlural(q) ? null : n.noun;
    }

    /** As above, of an English word (Springs at the start of a sentence too). */
    static String englishSingular(String q, Dict en) {
        String w = q.toLowerCase(Locale.ROOT);
        if (en.find(w) != null && en.find(w).word.equalsIgnoreCase(w)) return null;
        List<String> ones = new ArrayList<>();
        for (Map.Entry<String, String> e : IRREGULAR.entrySet()) if (e.getValue().equals(w)) ones.add(e.getKey());
        if (w.endsWith("men")) ones.add(w.substring(0, w.length() - 2) + "an");
        if (w.endsWith("ies")) ones.add(w.substring(0, w.length() - 3) + "y");
        if (w.endsWith("es")) ones.add(w.substring(0, w.length() - 2));
        if (w.endsWith("s")) ones.add(w.substring(0, w.length() - 1));
        for (String one : ones) if (!one.equals(w) && english(one).equals(w) && en.exact(one) != null) return one;
        return null;
    }

    private static Senses.Option called(Senses.Option o, String label, Lang third, String word) {
        Senses.Option p = new Senses.Option(label, o.lang, false, o.kind);
        p.known.putAll(o.known);
        p.also.putAll(o.also);
        if (third != null) p.known.put(third, word);
        p.english = third == Lang.EN ? word : o.english;
        return p;
    }

    /** Which of the meanings the answer of {@code l} in a language names, however its plural is made; -1 for none. */
    private static int said(Lookup l, Lang to, List<Senses.Option> all) {
        Lookup.Result r = l.result(to);
        String text = r == null ? "" : Text.clean(r.text);
        if (text.isEmpty()) return -1;
        for (int i = 0; i < all.size(); i++) for (String w : all.get(i).also.get(to))
            if (to == Lang.FA ? letters(text).equals(letters(w)) : Homographs.same(text, w)) return i;
        if (to != Lang.FA || text.contains(" ") || text.endsWith("ه") || text.endsWith("ی") || Text.clean(text).endsWith("ها")) return -1;
        // معاملات, طرفداران, دفاتر: a longer word with the letters of the singular; in a phrase the letters say less
        for (int i = 0; i < all.size(); i++) for (String w : all.get(i).also.get(to))
            if (!w.contains(" ") && text.length() > w.length() - (w.endsWith("ه") ? 1 : 0)
                    && Polish.pluralOfListed(text, Collections.singletonList(w))) return i;
        return -1;
    }

    /** A Persian word without the space or joiner before its ها (بانک ها, بانکها). */
    private static String letters(String fa) {
        return Dict.persianKey(Text.clean(fa)).replaceAll("[ \u200c]", "");
    }

    /** The words of the meaning {@code o} in a language, in the plural and as the dictionaries have them. */
    private static List<String> names(Lang to, Senses.Option o, String word, String one, Nouns nouns) {
        List<String> out = new ArrayList<>(), words = new ArrayList<>(Collections.singletonList(word));
        words.addAll(o.also.getOrDefault(to, Collections.emptyList()));
        for (String w : words) {
            String many = to == Lang.FA ? persian(w) : to == Lang.EN ? english(w) : german(w, one, nouns);
            if (!many.isEmpty()) out.add(many);
            out.add(w);
        }
        return out;
    }

    /**
     * An answer whose two translations are of two meanings (معاملات · shops): the more usual one of the two in both. As it is
     * when they agree, when the dictionaries give the two words for each other, or when one of them is no meaning's word.
     */
    static Lookup agree(Lookup l, Nouns nouns, Dict de, Dict en) {
        if (l == null || !l.sense.isEmpty() || l.source == Lang.FA) return l;
        Lang third = l.source == Lang.DE ? Lang.EN : Lang.DE;
        Lookup.Result fa = l.result(Lang.FA), r = l.result(third);
        if (fa == null || r == null) return l;
        Senses.Option first = null, persian = null, other = null;
        for (Senses.Option o : of(l, nouns, de, en)) {
            boolean f = Homographs.same(o.label, Text.clean(fa.text)), t = Homographs.same(o.known.get(third), r.text);
            if (f && t) return l;
            if ((f || t) && first == null) first = o;
            if (f && persian == null) persian = o;
            if (t && other == null) other = o;
        }
        if (persian == null || other == null) return l;
        Senses.Lex lex = Senses.lex(en, de);
        String text = Text.clean(r.text), one = null;
        // (the names of a meaning: each plural, then its singular)
        List<String> its = other.also.get(third);
        for (int i = 1; i < its.size() && one == null; i++) if (Homographs.same(its.get(i - 1), text)) one = its.get(i);
        if (one != null) for (String t : lex.of(third, one, Lang.FA))
            for (String p : persian.also.get(Lang.FA)) if (letters(p).equals(letters(t))) return l;
        return Senses.choose(l, first, first.known, "");
    }

    // ------------------------------------------------------------------ the plural

    /** Verbs as nouns (راه رفتن, غرق شدن): what is done, never several of it. */
    private static boolean infinitive(String fa) {
        String w = Text.clean(fa);
        return w.matches("(.* )?(کردن|شدن|رفتن|دویدن|نوشتن|برداشتن|زدن|دادن|گرفتن|بودن|داشتن)");
    }

    /** Words whose plural is not made so. */
    private static final Map<String, String> PERSIAN = new HashMap<>();

    static {
        String[] all = {"تن واحد وزن", "تن‌ها (واحد وزن)", "حق بیمه", "حق بیمه‌ها", "نقل مکان", "نقل مکان‌ها",
                // plurals already, and a name
                "بازیگران", "بازیگران", "خدمه", "خدمه", "برج جوزا", "برج جوزا"};
        for (int i = 0; i < all.length; i += 2) PERSIAN.put(all[i], all[i + 1]);
    }

    /**
     * The Persian plural: مغازه‌ها; of a phrase its first word (جلسه‌های درس, کلیساهای کوچک, حرکت‌ها در شطرنج), of words
     * joined with و the last. A word that is a plural already (انتخابات) and a name (برج جوزا) stay.
     */
    static String persian(String word) {
        String w = Text.clean(word);
        String listed = PERSIAN.get(w);
        if (listed != null) return listed;
        if (w.isEmpty() || Polish.pluralWord(w)) return w;
        int at = w.indexOf(' ');
        if (at < 0 || w.contains(" و ")) return w + "\u200cها";
        String head = w.substring(0, at), rest = w.substring(at + 1);
        if (rest.matches("(در|به|با|از|برای) .*")) return head + "\u200cها " + rest;
        if (Polish.pluralWord(head)) return w;
        if (head.endsWith("\u200cی")) head = head.substring(0, head.length() - 2);
        else if (head.endsWith("ای") && head.length() > 3) head = head.substring(0, head.length() - 1);
        return head + "\u200cهای " + rest;
    }

    private static final Map<String, String> IRREGULAR = new HashMap<>();

    static {
        String[] all = ("man men woman women person people child children foot feet tooth teeth goose geese mouse mice leaf leaves calf calves "
                + "shelf shelves bookshelf bookshelves half halves wolf wolves thief thieves loaf loaves scarf scarves knife knives wife wives "
                + "life lives phenomenon phenomena stimulus stimuli emphasis emphases analysis analyses crisis crises hypothesis hypotheses "
                + "potato potatoes tomato tomatoes hero heroes echo echoes stomach stomachs quiz quizzes lightning lightning_bolts "
                // the same, or no plural of its own
                + "news news series series species species means means earnings earnings funds funds graphics graphics customs customs "
                + "sheep sheep fish fish aircraft aircraft accommodation accommodation advice advice information information "
                + "equipment equipment furniture furniture Gemini Gemini").split(" ");
        for (int i = 0; i < all.length; i += 2) IRREGULAR.put(all[i], all[i + 1].replace('_', ' '));
    }

    /** The German plural of {@code word} in the meaning of the English {@code one} (bank: Banken, bench: Bänke); "" for none. */
    private static String german(String word, String one, Nouns nouns) {
        if (word.equals("Mutter") && one.equals("nut")) return "Muttern";
        Nouns.Info n = nouns.exact(Text.clean(word));
        if (n == null) return "";
        if (n.pluralOnly || !n.noun.equals(word)) return word;
        for (String p : n.allPlurals()) if (HAS.containsKey(p) && HAS.get(p).contains(one)) return p;
        // one that is written above for another meaning, when there are several, is not this one's (Leitern: ladders, not conductors)
        List<String> all = n.allPlurals();
        for (String p : all) if (all.size() == 1 || !HAS.containsKey(p)) return p;
        return "";
    }

    /** The English plural: shops; policemen; of a phrase its last word (guided tours), or the one before of, to, in (places of birth). */
    static String english(String word) {
        String w = Text.clean(word), after = "";
        int at = w.length();
        for (String p : new String[]{" of ", " to ", " in ", "-in-"}) if (w.indexOf(p) > 0) at = Math.min(at, w.indexOf(p));
        after = w.substring(at);
        w = w.substring(0, at);
        String whole = IRREGULAR.get(w);
        if (whole != null) return whole + after;
        int last = w.lastIndexOf(' ') + 1;
        String before = w.substring(0, last), noun = w.substring(last), low = noun.toLowerCase(Locale.ROOT);
        String many = IRREGULAR.get(noun);
        if (many == null && (low.endsWith("man") || low.endsWith("woman")) && !low.endsWith("human")) many = noun.substring(0, noun.length() - 2) + "en";
        return before + (many != null ? many : WordOfDay.englishPlural(noun)) + after;
    }
}
