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

        /** What the word means in the other two languages, a line for each, as a saved card has it. */
        String meaning(Lang l) {
            StringBuilder b = new StringBuilder();
            for (Lang o : Lang.values()) if (o != l) for (String f : forms(in(o))) b.append(core(f)).append('\n');
            return b.toString().trim();
        }

        /** The same as a meaning to show the word with. */
        Senses.Option sense(Lang l) {
            Lang to = l == Lang.FA ? Lang.EN : Lang.FA, other = l == Lang.DE ? Lang.EN : Lang.DE;
            return Senses.Option.listed(to, bare(to), other, bare(other), "");
        }

        /**
         * The word to look up: a German noun without its article, a reflexive verb without sich (sich anziehen:
         * anziehen), without a note in brackets («سردرد (جمع)»: سردرد); of two ("عمو / دایی") the first.
         */
        String bare(Lang l) {
            return core(forms(in(l))[0]);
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

    /** English names that, typed in small letters, are other words (may, march, turkey, china, polish). */
    private static final java.util.Set<String> CASED = new java.util.HashSet<>(java.util.Arrays.asList(
            "May", "March", "August", "Turkey", "China", "Polish"));

    /**
     * English words of a group that more often mean something else (a date in the calendar, the right answer,
     * a light, kind = sort): typed in English they show the group only when a translation shown is the group's
     * word (Dattel, خرما). Their German and Persian words are not ambiguous and find the group as usual.
     */
    private static final java.util.Set<String> VAGUE = new java.util.HashSet<>(java.util.Arrays.asList(
            "date", "back", "kind", "spring", "fall", "light", "right", "left", "flat", "tie", "cook", "train",
            "cool", "point", "ruler", "tip", "single", "form", "glasses", "tablet", "plaster"));

    /**
     * Persian words of a group with another common meaning, as {@link #VAGUE}: کابل (Kabul, cable), سیر (garlic,
     * full), کره (butter, Korea), شانه (shoulder, comb), چینی (Chinese, porcelain).
     */
    private static final java.util.Set<String> VAGUE_FA = new java.util.HashSet<>(java.util.Arrays.asList(
            "کابل", "سیر", "کره", "شانه", "چینی"));

    /** An English word of {@link #VAGUE}: its group is not shown for it by itself. */
    static boolean vague(String english) {
        return VAGUE.contains(key(Lang.EN, stripArticle(english)));
    }

    /** A word of {@link #VAGUE} (English) or {@link #VAGUE_FA} (Persian) in {@code l}. */
    static boolean vague(Lang l, String word) {
        if (l == Lang.EN) return vague(word);
        return l == Lang.FA && VAGUE_FA.contains(key(Lang.FA, word));
    }

    /**
     * Whether a group's word found through one translation is what the lookup means: its word in the other language
     * is among the translations too (Leiter: head and رئیس, not سر). True when no other language is there to ask.
     */
    private static boolean sameThing(Hit h, Lang through, Lookup l) {
        boolean asked = false;
        for (Lookup.Result r : l.results) {
            if (r.lang == through || r.lang == l.source) continue;
            asked = true;
            if (isForm(h.word, r.lang, r.text)) return true;
            for (Lookup.Sense s : r.senses) for (String t : s.terms) if (isForm(h.word, r.lang, t)) return true;
        }
        return !asked;
    }

    /** {@code word} is one of the forms of the group's word {@code w} in {@code l}. */
    private static boolean isForm(Word w, Lang l, String word) {
        String k = key(l, core(word));
        for (String f : forms(w.in(l))) if (key(l, core(f)).equals(k)) return true;
        return false;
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
            for (String k : new String[]{key(l, word), key(l, form), key(l, stripArticle(form)), key(l, core(form))}) {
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
        if (hs == null) hs = m.get(key(lang, core(word)));
        if (hs == null) return Collections.emptyList();
        List<Hit> out = new ArrayList<>();
        addNew(out, hs);
        return out;
    }

    /**
     * The meaning a card has that was saved from a group's word (tick: ضربدر زدن · ankreuzen, usually the insect), or null when
     * no group has the word with the card's words.
     */
    Senses.Option meant(String word, Lang lang, String meaning) {
        String q = core(word);
        for (Topic t : all) for (Word w : t.words) {
            if (!w.bare(lang).equalsIgnoreCase(q)) continue;
            boolean same = true;
            for (String line : meaning.split("\n")) {
                boolean one = false;
                for (Lang o : Lang.values()) if (o != lang) for (String f : forms(w.in(o))) one |= Homographs.same(core(f), line.split("[,;\u060C\u00B7]")[0]);
                same &= one;
            }
            if (same) return w.sense(lang);
        }
        return null;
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
     * another spelling still finds its group through its English or German translation). An English or Persian
     * word with other common meanings (date, light, کابل) only through a translation that is the group's word;
     * such a word shown as a translation finds no group for the lookup (Kabel → کابل is not Kabul).
     */
    List<Hit> find(Lookup l) {
        String q = Text.clean(l.query);
        boolean hasBase = l.baseForm != null && !l.baseForm.isEmpty();
        String vagueWord = vague(l.source, q) ? q : hasBase && vague(l.source, l.baseForm) ? l.baseForm : null;
        List<Hit> out = new ArrayList<>();
        if (vagueWord == null) {
            addNew(out, find(q, l.source));
            if (out.isEmpty() && hasBase) addNew(out, find(l.baseForm, l.source));
        }
        if (out.isEmpty()) {
            for (Lookup.Result r : l.results) {
                String text = Text.clean(r.text);
                if (vague(r.lang, text)) continue;     // Datum → date is not the fruit, Kabel → کابل not Kabul
                List<Hit> hs = new ArrayList<>();
                for (Hit h : find(text, r.lang)) {
                    // date → Datum is not the fruit; date → Dattel is
                    if (vagueWord != null && !isForm(h.word, l.source, vagueWord)) continue;
                    // Leiter → head is no part of the body, سوار شدن → board not the one at school
                    if (!sameThing(h, r.lang, l)) continue;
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
            if (h.topic.kind == Kind.PLAIN && meantBy(h, l)) return null;
            if (h.topic.kind != Kind.PLAIN && d == null && meantBy(h, l)) d = h;
        }
        return d;
    }

    /** Whether the lookup is of the group's word: one of several meanings must say so (کرم is a worm and a cream, and beige). */
    private static boolean meantBy(Hit h, Lookup l) {
        if (l.sense.isEmpty() && Homographs.of(l).isEmpty()) return true;
        for (Lookup.Result r : l.results) if (r.lang != l.source && !Homographs.same(r.text, h.word.bare(r.lang))) return false;
        return true;
    }

    /**
     * A word as it is looked up: without a note in brackets at the end («مبلمان (جمع)»), a reflexive sich
     * (sich anziehen) and an article; the word as {@link #stripArticle} when nothing would be left.
     */
    static String core(String s) {
        if (s == null) return "";
        String c = s.trim().replaceFirst("\\s*\\([^()]*\\)$", "").replaceFirst("^(?i)sich\\s+", "");
        c = stripArticle(c);
        return c.isEmpty() ? stripArticle(s) : c;
    }

    /** A word as it is read aloud: without a note in brackets at the end («مبلمان (جمع)» → «مبلمان»). */
    static String spoken(String s) {
        if (s == null) return "";
        String c = s.trim().replaceFirst("\\s*\\([^()]*\\)$", "");
        return c.isEmpty() ? s.trim() : c;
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
