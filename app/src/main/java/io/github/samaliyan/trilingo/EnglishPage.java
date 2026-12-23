package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a page of the English Wiktionary says about which meaning is the ordinary one: labels (obsolete, golf) and its
 * translation tables, whose headings name the meaning a translation is of. Its explanations themselves too, for a
 * word the Free Dictionary does not answer. Pure Java, tested with saved pages.
 */
final class EnglishPage {
    private EnglishPage() { }

    /** Labels of a use that is not the ordinary one: old, rare, of a region, or of one field of knowledge. */
    private static final Set<String> SPECIAL = new HashSet<>(Arrays.asList(
            "obsolete", "archaic", "dated", "rare", "dialectal", "dialect", "regional", "scotland", "ireland", "northern england",
            "slang", "vulgar", "offensive", "derogatory", "pejorative", "poetic", "literary", "uncommon", "historical", "nonstandard",
            "proscribed", "euphemistic", "nautical", "golf", "chess", "baseball", "cricket", "basketball", "football", "american football",
            "soccer", "sports", "tennis", "boxing", "card games", "poker", "gambling", "video games", "computing", "programming", "internet",
            "databases", "networking", "mathematics", "logic", "geometry", "algebra", "set theory", "statistics", "physics", "chemistry",
            "biology", "botany", "zoology", "genetics", "medicine", "law", "finance", "business", "commerce", "accounting", "grammar",
            "linguistics", "phonetics", "printing", "typography", "heraldry", "military", "astronomy", "astrology", "geology", "engineering",
            "electronics", "electrical engineering", "mining", "metallurgy", "agriculture", "horse racing", "theater", "theatre",
            "philosophy", "psychology", "weaponry", "firearms", "surveying", "masonry", "shipbuilding", "aviation", "rail transport",
            "fishing", "hunting", "carpentry", "weaving", "knitting", "falconry", "dance", "fencing", "wrestling", "curling", "bowling",
            "billiards", "snooker", "volleyball", "rugby", "australian rules football", "motor racing", "surfing", "climbing"));

    private static final Pattern LABELLED = Pattern.compile("^(?:\\{\\{(?:senseid|anchor|topics|c|C)\\|[^{}]*\\}\\}\\s*)*\\{\\{(?:lb|lbl|label)\\|en\\|([^{}]*)\\}\\}\\s*(.*)$");
    private static final Pattern HEADING = Pattern.compile("^=+\\s*([^=]+?)\\s*=+\\s*$");
    private static final Set<String> KINDS = new HashSet<>(Arrays.asList("Noun", "Proper noun", "Verb", "Adjective", "Adverb",
            "Pronoun", "Preposition", "Conjunction", "Determiner", "Article", "Interjection", "Numeral", "Particle", "Contraction"));

    private static boolean special(String label) {
        String l = label.trim().toLowerCase(Locale.ROOT).replaceFirst("^(chiefly|now|especially|mostly|largely|somewhat) ", "");
        return SPECIAL.contains(l) || l.startsWith("obsolete") || l.startsWith("archaic") || l.startsWith("dated");
    }

    /** The first words ({@link Meaning#labelKey}) of the explanations with such a label. */
    static Set<String> specialMeanings(String wikitext) {
        Set<String> out = new HashSet<>();
        for (String line : Meaning.englishSection(wikitext).split("\n")) {
            if (!line.startsWith("# ")) continue;
            Matcher m = LABELLED.matcher(line.substring(2).trim());
            if (!m.find()) continue;
            boolean s = false;
            for (String x : m.group(1).split("\\|")) s |= special(x);
            String key = Meaning.labelKey(Meaning.plain(m.group(2)));
            if (s && key.length() >= 4) out.add(key);
        }
        return out;
    }

    /**
     * Of each word kind the ordinary explanations first: those labelled as old, rare or of one field after them (mean:
     * "to lament"; lie in golf), and "alternative form of …" last.
     */
    static void ordinaryFirst(Meaning m, Set<String> special) {
        Map<String, List<Meaning.Sense>> plain = new LinkedHashMap<>(), last = new LinkedHashMap<>();
        for (Meaning.Sense s : m.senses) {
            plain.computeIfAbsent(s.pos, k -> new ArrayList<>());
            last.computeIfAbsent(s.pos, k -> new ArrayList<>());
            (rare(m, s, special) ? last : plain).get(s.pos).add(s);
        }
        List<Meaning.Sense> out = new ArrayList<>();
        // a kind all of whose uses are rare comes after the others (to: an adverb; not "even", the verb, before the adverb)
        for (int round = 0; round < 2; round++)
            for (String k : plain.keySet()) if (plain.get(k).isEmpty() == (round == 1)) {
                out.addAll(plain.get(k));
                out.addAll(last.get(k));
            }
        m.senses.clear();
        m.senses.addAll(out);
    }

    /** "To run." says nothing about run. */
    private static boolean own(Meaning m, String text) {
        return text.replaceAll("(?i)^to |[.:]$", "").equalsIgnoreCase(m.word);
    }

    private static boolean rare(Meaning m, Meaning.Sense s, Set<String> special) {
        for (String l : s.label.split(",")) if (special(l)) return true;
        String t = s.text.trim();
        if (own(m, t)) return true;
        if (t.matches("(?i)(\\w+ ){0,2}(alternative|obsolete|archaic|dated|nonstandard|eye dialect|pronunciation) (\\S+ ){0,2}(form|spelling|case)\\b.*")) return true;
        Matcher p = Pattern.compile("^\\(([^)]{3,60})\\)").matcher(t);
        if (p.find()) for (String l : p.group(1).split(",")) if (special(l)) return true;
        String k = Meaning.labelKey(t.replaceFirst("^\\([^)]{3,60}\\)\\s*", ""));
        for (String x : special) if (k.equals(x) || k.length() >= 16 && x.length() >= 16 && (k.startsWith(x) || x.startsWith(k))) return true;
        return false;
    }

    /** The headings of the translation tables, each with its German words (small) and Persian ones ({@link Dict#persianKey}). */
    static Map<String, Set<String>> glosses(String wikitext) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        Set<String> now = null;
        Pattern t = Pattern.compile("\\{\\{t\\+?\\|(de|fa|fa-ira|fa-cls)\\|([^|{}]+)");
        for (String line : Meaning.englishSection(wikitext).split("\n")) {
            int i = line.startsWith("{{trans-top|") ? line.indexOf('|') + 1 : -1;
            if (i > 0) {
                int end = line.indexOf("}}", i);
                String g = Meaning.plain((end < 0 ? line.substring(i) : line.substring(i, end)).replaceFirst("^id=[^|]*\\|", ""));
                now = g.isEmpty() ? null : out.computeIfAbsent(g, k -> new HashSet<>());
            } else if (line.startsWith("{{trans-bottom") || line.startsWith("{{trans-") || line.startsWith("=")) now = null;
            if (now == null) continue;
            for (Matcher m = t.matcher(line); m.find(); ) {
                String w = m.group(2).replace("[", "").replace("]", "").trim();
                now.add(m.group(1).equals("de") ? w.toLowerCase(Locale.GERMAN) : Dict.persianKey(w));
            }
        }
        out.values().removeIf(Set::isEmpty);
        return out;
    }

    /**
     * The explanation of the meaning the translations shown are of first (still · noch: "up to a time", not "without
     * motion"): the one a heading with these translations describes. Unchanged when the first one is of such a heading, or
     * none can be told.
     */
    static void byTranslation(Meaning m, Lookup l) {
        if (m.glosses.size() < 2 || m.senses.size() < 2) return;
        Lookup.Result de = l.result(Lang.DE), fa = l.result(Lang.FA);
        String d = de == null ? "" : Text.clean(de.text).toLowerCase(Locale.GERMAN), f = fa == null ? "" : Dict.persianKey(fa.text);
        List<String> both = new ArrayList<>(), one = new ArrayList<>();
        for (Map.Entry<String, Set<String>> g : m.glosses.entrySet()) {
            boolean a = g.getValue().contains(d), b = g.getValue().contains(f);
            if (a && b) both.add(g.getKey());
            else if (a) one.add(g.getKey());
        }
        List<String> of = both.isEmpty() ? one : both;
        if (of.isEmpty()) return;
        // the first explanation, and those of its kind: is it already of one of these headings?
        String kind = m.senses.get(0).pos, first = heading(m, m.senses.get(0));
        if (first != null && of.contains(first)) return;
        for (String g : of) for (Meaning.Sense s : m.senses) {
            if (!s.pos.equals(kind) || !g.equals(heading(m, s))) continue;
            m.senses.remove(s);
            m.senses.add(0, s);
            return;
        }
    }

    /** The heading that describes the explanation best: at least half of its words are in it; or null. */
    private static String heading(Meaning m, Meaning.Sense s) {
        Set<String> in = words(s.text);
        String best = null;
        double top = 0.49;
        for (String g : m.glosses.keySet()) {
            Set<String> w = words(g);
            if (w.isEmpty()) continue;
            int n = 0;
            for (String x : w) if (in.contains(x)) n++;
            double score = (double) n / w.size();
            if (score > top) {
                top = score;
                best = g;
            }
        }
        return best;
    }

    private static final Set<String> STOP = new HashSet<>(Arrays.asList("the", "and", "that", "with", "for", "from", "something",
            "someone", "one", "etc", "which", "this", "its", "into", "not", "are", "being"));

    private static Set<String> words(String s) {
        Set<String> out = new HashSet<>();
        for (String w : s.toLowerCase(Locale.ROOT).split("[^a-z]+"))
            if (w.length() > 2 && !STOP.contains(w)) out.add(w.length() > 5 ? w.substring(0, 5) : w);
        return out;
    }

    /**
     * The page's own explanations with an example each, at most five of a kind, for a word the Free Dictionary has no
     * answer for (look). A line with a template that is not known is left out rather than shown with a gap.
     */
    static List<Meaning.Sense> explanations(String wikitext) {
        List<Meaning.Sense> out = new ArrayList<>();
        String kind = null;
        int n = 0;
        String[] lines = Meaning.englishSection(wikitext).split("\n");
        for (int i = 0; i < lines.length; i++) {
            Matcher h = HEADING.matcher(lines[i]);
            if (h.find()) {
                kind = KINDS.contains(h.group(1)) ? h.group(1) : null;
                n = 0;
            }
            if (kind == null || n >= 5 || !lines[i].startsWith("# ")) continue;
            String raw = lines[i].substring(2).replaceAll("<!--.*?-->", "").trim(), label = "";
            Matcher l = LABELLED.matcher(raw);
            if (l.find()) {
                List<String> show = new ArrayList<>();
                for (String x : l.group(1).split("\\|")) if (special(x) || Meaning.EN_LABELS.contains(x.trim())) show.add(x.trim());
                label = String.join(", ", show);
                raw = l.group(2);
            }
            String text = known(raw);
            if (text == null || text.length() < 3 || text.endsWith(":")) continue;
            String example = "";
            for (int j = i + 1; j < lines.length && lines[j].startsWith("#:") && example.isEmpty(); j++) {
                Matcher x = Pattern.compile("^#:\\s*\\{\\{uxi?\\|en\\|((?:[^{}|]|\\[\\[[^\\]]*\\]\\])+)").matcher(lines[j]);
                if (x.find()) example = Meaning.plain(x.group(1));
            }
            out.add(new Meaning.Sense(kind, text, example, label));
            n++;
        }
        return out;
    }

    private static final Pattern TEMPLATE = Pattern.compile("\\{\\{([^{}]*)\\}\\}");

    /** The line as plain text, or null when it has a template that is not known. */
    private static String known(String raw) {
        String t = raw;
        for (int guard = 0; guard < 5 && t.contains("{{"); guard++) {
            Matcher m = TEMPLATE.matcher(t);
            StringBuffer b = new StringBuffer();
            while (m.find()) {
                String[] a = m.group(1).split("\\|", -1);
                String name = a[0].trim(), arg = a.length > 1 ? a[a.length - 1] : "", to;
                switch (name) {
                    case "l": case "m": case "link": case "mention": to = a.length > 2 ? a[a.length > 3 && !a[3].isEmpty() && !a[3].contains("=") ? 3 : 2] : ""; break;
                    case "w": to = arg; break;
                    case "q": case "qualifier": case "gloss": case "gl": case "qf": case "i": to = "(" + String.join(", ", Arrays.asList(a).subList(1, a.length)) + ")"; break;
                    case "non-gloss definition": case "non-gloss": case "n-g": case "ngd": case "ng": to = a.length > 1 ? a[1] : ""; break;
                    case ",": to = ","; break;
                    case "defdate": case "senseid": case "attention": case "rfex": case "C": case "c": case "topics": to = ""; break;
                    default: return null;
                }
                m.appendReplacement(b, Matcher.quoteReplacement(to));
            }
            m.appendTail(b);
            t = b.toString();
        }
        return t.contains("{{") ? null : Meaning.plain(t);
    }
}
