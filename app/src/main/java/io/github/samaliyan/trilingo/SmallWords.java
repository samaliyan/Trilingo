package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The app's own explanations of the small and very frequent words (assets/small_words.txt), in the word's own
 * language: an online dictionary starts many of them with a rare use (any: "at all"; alle: "leer"; been: a bee) or
 * has no entry (my, be, das). The app's come first, what the dictionary has comes after them. Pure Java.
 */
final class SmallWords {
    /** One explanation; {@code of}: the translations it is meant for (empty: always). */
    private static final class Line {
        final Meaning.Sense sense;
        final List<String> of = new ArrayList<>();

        Line(String pos, String text, String example, String of) {
            sense = new Meaning.Sense(pos, text, example);
            for (String t : of.split(",")) if (!t.trim().isEmpty()) this.of.add(t.trim().toLowerCase(Locale.ROOT));
        }
    }

    private final Map<String, List<Line>> lines = new HashMap<>();
    private final Map<String, String> forms = new HashMap<>();

    static SmallWords read(InputStream in) throws IOException {
        SmallWords w = new SmallWords();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                if (l.isEmpty() || l.startsWith("#")) continue;
                String[] p = l.split("\\|", -1);
                if (p.length == 4 && p[1].equals("=")) for (String f : p[2].split(",")) w.forms.put(p[0] + "|" + f, p[3]);
                else if (p.length == 6) w.lines.computeIfAbsent(p[0] + "|" + p[1], k -> new ArrayList<>()).add(new Line(p[2], p[3], p[4], p[5]));
            }
        }
        return w;
    }

    /** The word the list explains {@code word} under: itself, or the word it is a form of (meinen: mein); or null. */
    String wordOf(Lang lang, String word) {
        // (US, IT and WHO are not us, it and who)
        boolean capitals = word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT));
        for (String w : lang == Lang.EN && !capitals ? new String[]{word, word.toLowerCase(Locale.ROOT)} : new String[]{word}) {
            if (lines.containsKey(lang.code + "|" + w)) return w;
            String f = forms.get(lang.code + "|" + w);
            if (f != null) return f;
        }
        return null;
    }

    /**
     * The explanations of {@code word}: those of a translation shown first, then those always meant, then the others;
     * empty when all are of other translations, or of a meaning chosen by hand none is.
     */
    List<Meaning.Sense> of(Lookup l, String word) {
        List<Meaning.Sense> mine = new ArrayList<>(), always = new ArrayList<>(), rest = new ArrayList<>();
        List<Line> all = lines.get(l.source.code + "|" + word);
        if (all != null) for (Line x : all) (x.of.isEmpty() ? always : shown(l, x.of) ? mine : rest).add(x.sense);
        // (a meaning chosen by hand is not put behind another one)
        if (mine.isEmpty() && (always.isEmpty() || !l.sense.isEmpty())) return mine;
        mine.addAll(always);
        mine.addAll(rest);
        return mine;
    }

    private static boolean shown(Lookup l, List<String> of) {
        Lookup.Result r = l.result(l.source == Lang.EN ? Lang.DE : Lang.EN);
        String t = r == null ? "" : Text.clean(r.text).toLowerCase(Locale.ROOT);
        return of.contains(t) || of.contains(t.replaceFirst("^(to|the|a|an|der|die|das) ", ""));
    }

    /**
     * The meaning {@code m} of the lookup with the app's explanations first. An entry that is another word's (been: the
     * insect; your: an article of Wikipedia; the base form's page) gives nothing but its sound.
     */
    Meaning lead(Meaning m, Lookup l, Nouns nouns, Dict en, Dict de) {
        String w = MeaningSource.word(l);
        if (w == null || l.source == Lang.FA) return m;
        String of = wordOf(l.source, w);
        // (Auf, at the start of a sentence; not Mal, the noun)
        if (of == null && l.source == Lang.DE && Character.isUpperCase(w.charAt(0)) && (nouns == null || nouns.exact(w) == null))
            of = wordOf(l.source, w.toLowerCase(Locale.GERMAN));
        // a form the list does not name: explained as its word (said: say)
        if (of == null && Meaning.NOTE_BASE.equals(m.note)) of = wordOf(l.source, m.noteWord);
        List<Meaning.Sense> own = of == null ? new ArrayList<>() : of(l, of);
        if (own.isEmpty() || noun(l, own, l.source == Lang.EN ? de : en)) return m;
        String lemma = l.source == Lang.EN ? EnglishVerbs.knownLemma(of) : null;
        boolean form = lemma != null && !lemma.equals(of);
        List<Meaning.Sense> kept = new ArrayList<>();
        if (!Meaning.NOTE_WIKIPEDIA.equals(m.note) && Text.clean(m.word).equalsIgnoreCase(of))
            for (Meaning.Sense s : m.senses) {
                boolean kind = false;
                for (Meaning.Sense o : own) kind |= MeaningSource.coarse(o.pos).equals(MeaningSource.coarse(s.pos));
                if (kind || !form) kept.add(s);
            }
        Meaning out = m;
        if (kept.isEmpty()) {
            out = new Meaning(l.source, of);
            if (Text.clean(m.word).equalsIgnoreCase(of)) MeaningSource.sound(out, m);
            out.incomplete = m.incomplete;
        }
        out.senses.clear();
        out.senses.addAll(own);
        out.senses.addAll(kept);
        out.byApp = own.size();
        if (kept.isEmpty()) out.pictureSenses = null;
        out.note = of.equalsIgnoreCase(w) ? "" : Meaning.NOTE_BASE;
        out.noteWord = of.equalsIgnoreCase(w) ? "" : of;
        return out;
    }

    /**
     * The translation shown is a noun and none of the app's explanations is of one (May · Mai, need · Bedarf, leben ·
     * life): they are of another word.
     */
    private static boolean noun(Lookup l, List<Meaning.Sense> own, Dict dict) {
        for (Meaning.Sense s : own) if (MeaningSource.coarse(s.pos).equals("noun")) return false;
        Lang other = l.source == Lang.EN ? Lang.DE : Lang.EN;
        Lookup.Result r = l.result(other);
        String t = r == null ? "" : Text.clean(r.text).replaceFirst("^(der|die|das|the|a|an) ", "");
        Dict.Entry e = dict == null || t.isEmpty() ? null : dict.exact(t);
        if (e == null) return other == Lang.DE && !t.isEmpty() && !t.contains(" ") && Character.isUpperCase(t.charAt(0));
        List<Lookup.Sense> senses = e.targets.get(l.source);
        if (senses == null || senses.isEmpty()) return false;
        for (Lookup.Sense s : senses) if (!s.pos.endsWith("noun") || s.pos.equals("pronoun")) return false;
        return true;
    }

    /** All words explained, as "de|auf" (for tests). */
    java.util.Set<String> words() {
        return lines.keySet();
    }

    /** All forms and the words they are explained as (for tests). */
    Map<String, String> forms() {
        return forms;
    }
}
