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
 * Format of {@code phrases.txt}: a situation starts with {@code ## English name | Persian name}, then one
 * sentence a line: {@code German<TAB>English<TAB>Persian}. Lines starting with {@code //} are comments.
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
        final String name, nameFa;
        final List<Phrase> phrases;

        Situation(String name, String nameFa, List<Phrase> phrases) {
            this.name = name;
            this.nameFa = nameFa;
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
        out.add(new Situation(name, head.length > 1 ? head[1].trim() : name, body));
    }

    /** All the phrases as sentences in {@code learning}, for the sentence drills. */
    static List<Stories.Line> lines(List<Situation> all, Lang learning) {
        List<Stories.Line> out = new ArrayList<>();
        for (Situation s : all) for (Phrase p : s.phrases) out.add(p.asLine(learning));
        return out;
    }
}
