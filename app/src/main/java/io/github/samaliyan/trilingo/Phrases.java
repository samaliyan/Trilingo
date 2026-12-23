package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ready sentences for everyday situations (at the doctor's, at an office, the bank, looking for a flat, a job
 * interview …) in German, English and Persian. Pure Java.
 * <p>
 * Format of {@code phrases.txt}: a situation starts with {@code ## English name | Persian name | words}, then one
 * sentence a line: {@code German<TAB>English<TAB>Persian}. The words (optional) are those a learner may look for the
 * situation with ("Arzt, clinic, دکتر"). Lines starting with {@code //} are comments.
 */
final class Phrases {
    static final class Phrase {
        final String de, en, fa;

        Phrase(String de, String en, String fa) {
            this.de = de;
            this.en = en;
            this.fa = fa;
        }

        String in(Lang l) {
            return l == Lang.DE ? de : l == Lang.EN ? en : fa;
        }

        /** The sentence as a story line in {@code learning}: Persian and the third language as its meanings. */
        Stories.Line asLine(Lang learning) {
            return new Stories.Line(in(learning), fa, learning == Lang.DE ? en : de);
        }
    }

    static final class Situation {
        final String name, nameFa, words;
        final List<Phrase> phrases;

        Situation(String name, String nameFa, String words, List<Phrase> phrases) {
            this.name = name;
            this.nameFa = nameFa;
            this.words = words;
            this.phrases = Collections.unmodifiableList(phrases);
        }
    }

    private Phrases() {
    }

    static List<Situation> read(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) lines.add(l);
        }
        return parse(lines);
    }

    /** Situations from the file's lines; a line without all three languages is left out. */
    static List<Situation> parse(List<String> lines) {
        List<Situation> out = new ArrayList<>();
        String[] head = null;
        List<Phrase> body = new ArrayList<>();
        for (String raw : lines) {
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("//")) continue;
            if (l.startsWith("##")) {
                add(out, head, body);
                head = l.substring(2).split("\\|");
                body = new ArrayList<>();
                continue;
            }
            String[] c = l.split("\t");
            if (head == null || c.length < 3) continue;
            String de = c[0].trim(), en = c[1].trim(), fa = c[2].trim();
            if (de.isEmpty() || en.isEmpty() || fa.isEmpty()) continue;
            body.add(new Phrase(de, en, fa));
        }
        add(out, head, body);
        return out;
    }

    private static void add(List<Situation> out, String[] head, List<Phrase> body) {
        if (head == null || body.isEmpty()) return;
        String name = head[0].trim();
        out.add(new Situation(name, head.length > 1 ? head[1].trim() : name, head.length > 2 ? head[2].trim() : "", body));
    }

    // ------------------------------------------------------------------ the search

    /** For the search: lower case, without accents and Persian letter forms (ي → ی) or half-spaces. */
    static String fold(String s) {
        String f = java.text.Normalizer.normalize(s.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace("ß", "ss");
        return Text.unifyPersian(f).replace("\u200C", "");
    }

    /**
     * Small words left out of a search of several ("der Arzt", "beim Arzt", "to the bank"), and endings that are often
     * typed apart ("مصاحبه ی کاری", "بچه ها"). Folded.
     */
    private static final java.util.Set<String> SMALL = new java.util.HashSet<>(java.util.Arrays.asList(
            ("der die das den dem des ein eine einen einem einer beim zum zur im am in an auf bei mit fur und "
            + "the a at to on for with and of my با به در از و ی ها های برای").split(" ")));

    /** Whether {@code q} is a word of {@code t} (2: "doctor" in "At the doctor's"), the beginning of one (1: "doc") or neither (0). */
    private static int word(String t, String q) {
        int best = 0;
        for (int i = t.indexOf(q); i >= 0 && best < 2; i = t.indexOf(q, i + 1)) {
            if (i > 0 && Character.isLetterOrDigit(t.charAt(i - 1))) continue;
            int end = i + q.length();
            best = end == t.length() || !Character.isLetterOrDigit(t.charAt(end)) ? 2 : 1;
        }
        return best;
    }

    /**
     * How well {@code t} fits what is looked for, as {@link #word}. Several words fit when they stand there so, when they are
     * one word typed with a space ("دندان پزشک", there with a half-space), or when each of them does ("مصاحبه کاری",
     * "der Arzt"). Both folded.
     */
    private static int fits(String t, String q) {
        int best = word(t, q);
        if (best == 2 || q.indexOf(' ') < 0) return best;
        best = Math.max(best, word(t, q.replace(" ", "")));
        int each = 2, n = 0;
        for (String w : q.split(" +")) {
            if (SMALL.contains(w)) continue;
            int f = word(t, w);
            each = Math.min(each, f == 1 && !enough(w) ? 0 : f);
            n++;
        }
        return n == 0 ? best : Math.max(best, each);
    }

    /** Whether a sentence has what is looked for, also with a space typed for a half-space ("می خواهم"). {@code q}: folded. */
    static boolean has(String sentence, String q) {
        String t = fold(sentence);
        return t.contains(q) || q.indexOf(' ') > 0 && t.replace(" ", "").contains(q.replace(" ", ""));
    }

    /** Long enough to look for a situation with it (a letter or two are the start of half the names). */
    private static boolean enough(String q) {
        return q.length() >= (Text.hasPersian(q) ? 2 : 3);
    }

    /**
     * The situations looked for: by their name or a word for them ("doctor", "Arzt", "پزشک" → At the doctor's), those with the
     * whole word first ("job": Job interview, then the office with its Jobcenter). {@code q}: folded.
     */
    static List<Situation> situations(List<Situation> all, String q) {
        List<Situation> out = new ArrayList<>(), begun = new ArrayList<>();
        if (enough(q)) for (Situation s : all) {
            int f = fits(fold(s.name + ", " + s.nameFa + ", " + s.words), q);
            if (f > 0) (f == 2 ? out : begun).add(s);
        }
        out.addAll(begun);
        return out;
    }

    /**
     * The conversations looked for ("hotel", "رستوران": there are no ready sentences for them): those with the word in
     * their name or their words (the whole word first), else those that speak of it in two lines or more. {@code most} at most.
     */
    static List<Dialogues.Dialogue> talks(List<Dialogues.Dialogue> all, String q, int most) {
        List<Dialogues.Dialogue> out = new ArrayList<>(), begun = new ArrayList<>();
        if (all == null || !enough(q)) return out;
        for (Dialogues.Dialogue d : all) {
            int f = fits(folded(d)[0], q);
            if (f > 0) (f == 2 ? out : begun).add(d);
        }
        out.addAll(begun);
        if (out.isEmpty() && q.length() > 3) for (Dialogues.Dialogue d : all) {
            String[] lines = folded(d);
            int n = 0;
            for (int i = 1; i < lines.length; i++) if (fits(lines[i], q) > 0) n++;
            if (n >= 2) out.add(d);
        }
        return out.size() > most ? new ArrayList<>(out.subList(0, most)) : out;
    }

    /** A conversation's names, words and lines for the search, folded once: with every letter typed that took too long. */
    private static String[] folded(Dialogues.Dialogue d) {
        String[] f = d.folded;
        if (f != null) return f;
        f = new String[d.turns.size() + 1];
        f[0] = fold(d.name + ", " + d.nameFa + ", " + d.words);
        for (int i = 1; i < f.length; i++) {
            Dialogues.Turn t = d.turns.get(i - 1);
            f[i] = fold(t.de + "\n" + t.en + "\n" + t.fa);
        }
        d.folded = f;
        return f;
    }

    /** Makes the conversations ready for {@link #talks} (away from the screen's thread, before the first letter is typed). */
    static void prepare(List<Dialogues.Dialogue> all) {
        if (all != null) for (Dialogues.Dialogue d : all) folded(d);
    }

    /** All the phrases as sentences in {@code learning}, for the sentence drills. */
    static List<Stories.Line> lines(List<Situation> all, Lang learning) {
        List<Stories.Line> out = new ArrayList<>();
        for (Situation s : all) for (Phrase p : s.phrases) out.add(p.asLine(learning));
        return out;
    }
}
