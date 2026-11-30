package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Word groups (colours, days of the week, months, fruit, animals, …) in the three languages, from
 * assets/topics.txt: a looked-up word that belongs to one shows its group ("Colors: see all"), and a day or a
 * month gets a drawn calendar instead of a photo (a photo of "Mittwoch" shows nothing a learner understands).
 */
final class Topics {
    /** How a group's words are drawn. */
    enum Kind { PLAIN, COLOR, WEEK, MONTH }

    static final class Word {
        final Map<Lang, String> text = new EnumMap<>(Lang.class);
        /** A colour's #RRGGBB, else "". */
        final String extra;

        Word(String en, String de, String fa, String extra) {
            text.put(Lang.EN, en);
            text.put(Lang.DE, de);
            text.put(Lang.FA, fa);
            this.extra = extra;
        }

        String in(Lang l) {
            return text.get(l);
        }

        /** The word to look up: a German noun without its article. */
        String bare(Lang l) {
            return stripArticle(in(l));
        }
    }

    static final class Topic {
        final String id;
        final Map<Lang, String> name = new EnumMap<>(Lang.class);
        final Kind kind;
        final List<Word> words = new ArrayList<>();

        Topic(String id, Kind kind) {
            this.id = id;
            this.kind = kind;
        }

        int indexOf(Word w) {
            return words.indexOf(w);
        }
    }

    /** A word found in a group. */
    static final class Hit {
        final Topic topic;
        final Word word;

        Hit(Topic topic, Word word) {
            this.topic = topic;
            this.word = word;
        }
    }

    private static volatile Topics loaded;

    final List<Topic> all = new ArrayList<>();
    private final Map<Lang, Map<String, List<Hit>>> index = new EnumMap<>(Lang.class);

    static Topics get() {
        return loaded;
    }

    static void set(Topics t) {
        loaded = t;
    }

    static Topics read(InputStream in) throws IOException {
        Topics t = new Topics();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            Topic cur = null;
            for (String line; (line = r.readLine()) != null; ) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] f = line.split("\\|", -1);
                if (line.startsWith("@")) {
                    if (f.length < 5) { cur = null; continue; }
                    Kind k;
                    try {
                        k = Kind.valueOf(f[4].trim().toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException e) {
                        k = Kind.PLAIN;
                    }
                    cur = new Topic(f[0].substring(1).trim(), k);
                    cur.name.put(Lang.EN, f[1].trim());
                    cur.name.put(Lang.DE, f[2].trim());
                    cur.name.put(Lang.FA, f[3].trim());
                    t.all.add(cur);
                } else if (cur != null && f.length >= 3) {
                    Word w = new Word(f[0].trim(), f[1].trim(), f[2].trim(), f.length > 3 ? f[3].trim() : "");
                    cur.words.add(w);
                    for (Lang l : Lang.values()) t.add(l, w.in(l), new Hit(cur, w));
                }
            }
        }
        return t;
    }

    /** English names that, typed in small letters, are other words (may, march, turkey, china). */
    private static final java.util.Set<String> CASED = new java.util.HashSet<>(java.util.Arrays.asList(
            "May", "March", "August", "Turkey", "China"));

    private void add(Lang l, String word, Hit h) {
        Map<String, List<Hit>> m = index.computeIfAbsent(l, x -> new HashMap<>());
        if (l == Lang.EN && CASED.contains(word)) {
            m.computeIfAbsent(word, x -> new ArrayList<>()).add(h);
            return;
        }
        for (String k : new String[]{key(l, word), key(l, stripArticle(word))}) {
            List<Hit> hs = m.computeIfAbsent(k, x -> new ArrayList<>());
            boolean there = false;
            for (Hit o : hs) if (o.topic == h.topic && o.word == h.word) there = true;
            if (!there) hs.add(h);
        }
    }

    /** The groups {@code word} (in {@code lang}) is in, with the word itself; empty when none. */
    List<Hit> find(String word, Lang lang) {
        if (word == null || lang == null) return Collections.emptyList();
        Map<String, List<Hit>> m = index.get(lang);
        if (m == null) return Collections.emptyList();
        List<Hit> hs = lang == Lang.EN && CASED.contains(word.trim()) ? m.get(word.trim()) : m.get(key(lang, word));
        if (hs == null) hs = m.get(key(lang, stripArticle(word)));
        return hs == null ? Collections.emptyList() : hs;
    }

    /**
     * The groups of a lookup: of the typed word, else of a translation shown (a Persian word typed with
     * another spelling still finds its group through its English or German translation).
     */
    List<Hit> find(Lookup l) {
        List<Hit> out = new ArrayList<>(find(Text.clean(l.query), l.source));
        if (out.isEmpty() && l.baseForm != null && !l.baseForm.isEmpty()) out.addAll(find(l.baseForm, l.source));
        if (out.isEmpty()) {
            for (Lookup.Result r : l.results) {
                for (Hit h : find(Text.clean(r.text), r.lang)) {
                    boolean there = false;
                    for (Hit o : out) if (o.topic == h.topic) there = true;
                    if (!there) out.add(h);
                }
                if (!out.isEmpty()) break;
            }
        }
        return out;
    }

    /**
     * The group of a lookup that is drawn by the app (a day, a month, a colour); null when none, or when the
     * word is also in a group of things (orange: also a fruit, which has a photo).
     */
    Hit drawn(Lookup l) {
        Hit d = null;
        for (Hit h : find(l)) {
            if (h.topic.kind == Kind.PLAIN) return null;
            if (d == null) d = h;
        }
        return d;
    }

    static String stripArticle(String s) {
        if (s == null) return "";
        return s.trim().replaceFirst("^(?i)(der|die|das|the|a|an|to) ", "");
    }

    /** Case, the German article, Persian half spaces and Arabic letter forms do not count. */
    static String key(Lang l, String s) {
        if (s == null) return "";
        String k = s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (l == Lang.FA) {
            k = k.replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک')
                    .replaceAll("[\\s‌‍]", "");
        }
        return k;
    }
}
