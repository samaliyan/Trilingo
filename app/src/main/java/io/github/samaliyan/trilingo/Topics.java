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

        /** The word to look up: a German noun without its article; of two ("عمو / دایی") the first. */
        String bare(Lang l) {
            return stripArticle(forms(in(l))[0]);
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

    /**
     * English words of a group that more often mean something else (a date in the calendar, the right answer,
     * a light, kind = sort): typed in English they show the group only when a translation shown is the group's
     * word (Dattel, خرما). Their German and Persian words are not ambiguous and find the group as usual.
     */
    private static final java.util.Set<String> VAGUE = new java.util.HashSet<>(java.util.Arrays.asList(
            "date", "back", "kind", "spring", "fall", "light", "right", "left", "flat", "tie", "cook", "train",
            "cool", "point", "ruler"));

    /** An English word of {@link #VAGUE}: its group is not shown for it by itself. */
    static boolean vague(String english) {
        return VAGUE.contains(key(Lang.EN, stripArticle(english)));
    }

    /** The forms of a word: "عمو / دایی" is عمو and دایی (one form for most words). */
    static String[] forms(String word) {
        if (word == null) return new String[]{""};
        String[] f = word.split(" / ");
        for (int i = 0; i < f.length; i++) f[i] = f[i].trim();
        return f;
    }

    private void add(Lang l, String word, Hit h) {
        Map<String, List<Hit>> m = index.computeIfAbsent(l, x -> new HashMap<>());
        for (String form : forms(word)) {
            if (l == Lang.EN && CASED.contains(form)) {
                m.computeIfAbsent(form, x -> new ArrayList<>()).add(h);
                continue;
            }
            for (String k : new String[]{key(l, word), key(l, form), key(l, stripArticle(form))}) {
                List<Hit> hs = m.computeIfAbsent(k, x -> new ArrayList<>());
                boolean there = false;
                for (Hit o : hs) if (o.topic == h.topic && o.word == h.word) there = true;
                if (!there) hs.add(h);
            }
        }
    }

    /**
     * The groups {@code word} (in {@code lang}) is in, with the word itself, each group once (پا is leg and
     * foot, both of Body); empty when none.
     */
    List<Hit> find(String word, Lang lang) {
        if (word == null || lang == null) return Collections.emptyList();
        Map<String, List<Hit>> m = index.get(lang);
        if (m == null) return Collections.emptyList();
        List<Hit> hs = lang == Lang.EN && CASED.contains(word.trim()) ? m.get(word.trim()) : m.get(key(lang, word));
        if (hs == null) hs = m.get(key(lang, stripArticle(word)));
        if (hs == null) return Collections.emptyList();
        List<Hit> out = new ArrayList<>();
        addNew(out, hs);
        return out;
    }

    /** Adds the hits of groups not in {@code out} yet. */
    private static void addNew(List<Hit> out, List<Hit> hs) {
        for (Hit h : hs) {
            boolean there = false;
            for (Hit o : out) if (o.topic == h.topic) there = true;
            if (!there) out.add(h);
        }
    }

    /**
     * The groups of a lookup: of the typed word, else of a translation shown (a Persian word typed with
     * another spelling still finds its group through its English or German translation). An English word
     * with other common meanings (date, light) only through a translation that is the group's word.
     */
    List<Hit> find(Lookup l) {
        String q = Text.clean(l.query);
        boolean hasBase = l.baseForm != null && !l.baseForm.isEmpty();
        String vagueWord = l.source != Lang.EN ? null : vague(q) ? q : hasBase && vague(l.baseForm) ? l.baseForm : null;
        List<Hit> out = new ArrayList<>();
        if (vagueWord == null) {
            addNew(out, find(q, l.source));
            if (out.isEmpty() && hasBase) addNew(out, find(l.baseForm, l.source));
        }
        if (out.isEmpty()) {
            for (Lookup.Result r : l.results) {
                List<Hit> hs = new ArrayList<>();
                for (Hit h : find(Text.clean(r.text), r.lang)) {
                    // date → Datum is not the fruit; date → Dattel is
                    if (vagueWord != null && !key(Lang.EN, h.word.bare(Lang.EN)).equals(key(Lang.EN, stripArticle(vagueWord))))
                        continue;
                    hs.add(h);
                }
                addNew(out, hs);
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
