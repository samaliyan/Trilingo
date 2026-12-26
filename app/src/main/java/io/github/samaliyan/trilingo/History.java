package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Looked-up words, newest first, kept in one JSON file. Also the offline cache: a word that is in the
 * history is shown from here without asking the network. Pure Java; not thread-safe (used on the UI thread).
 */
final class History {
    static final int MAX = 300;
    /** A longer word typed within this time after a shorter one replaces it ("hous" → "house"). */
    static final long MERGE_MS = 8_000;

    private final File file;
    private final List<Lookup> items = new ArrayList<>();

    History(File file) {
        this.file = file;
        load();
    }

    List<Lookup> items() {
        return Collections.unmodifiableList(items);
    }

    /** Saved lookup for this text; with {@code forced} only one from that language. */
    Lookup find(String q, Lang forced) {
        for (Lookup l : items) if (isFor(l, q, forced)) return l;
        return null;
    }

    /** Whether {@code l} is the lookup of this text (from {@code forced}, when that is not null). */
    static boolean isFor(Lookup l, String q, Lang forced) {
        return Text.key(l.query).equals(Text.key(q)) && (forced == null || l.source == forced)
                // (a long text is not its beginning, a list not its words in one line: findText)
                && !LongText.kept(l.query)
                // "Essen" is not the lookup of "essen"
                && SameLetters.key(l.source, l.query).equals(SameLetters.key(l.source, q));
    }

    /**
     * The saved translation of a text that was translated in parts ({@link LongText#text}), or null; also of the text as
     * one line (the field has it so) or with the lines it came with, which are joined where they were only broken.
     */
    Lookup findText(String text) {
        for (Lookup l : items) if (LongText.kept(l.query) && (LongText.same(l.query, text) || OnPhone.staysHere(l) && OnPhone.same(l.query, text))) return l;
        return null;
    }

    /** The key of the word at the top while it may be the start of a longer one still being typed, or null. */
    private String unfinished;

    /** Adds (or moves to the top) a lookup saved while the user paused typing. Returns true if the list changed. */
    boolean add(Lookup l) {
        return add(l, false);
    }

    /** {@code finished}: looked up on purpose (Enter, a tap, copied): the next word does not take its place. */
    boolean add(Lookup l, boolean finished) {
        String key = l.key();
        boolean known = false;
        for (int k = 0; k < items.size(); k++) {
            if (items.get(k).key().equals(key)) {
                // on top because it was saved a moment ago while typing: still that; else a word from before
                known = k > 0 || !key.equals(unfinished);
                items.remove(k);
                break;
            }
        }
        // Typing "hous" then "house": the unfinished word is replaced, not kept as its own entry. Only when
        // the new text goes on from the earlier one: "Haus" tapped right after "Hausaufgabe" is a word of
        // its own, and Hausaufgabe stays. A word looked up on purpose, or in the list from before, stays too
        // ("Haus" with Enter, then "Hausaufgabe").
        if (!items.isEmpty() && items.get(0).key().equals(unfinished)) {
            Lookup top = items.get(0);
            String a = Text.key(top.query), b = Text.key(l.query);
            if (top.source == l.source && l.time - top.time >= 0 && l.time - top.time < MERGE_MS
                    && !a.equals(b) && b.startsWith(a)) items.remove(0);
        }
        // the same text translated on the phone before, its lines kept in another way
        if (OnPhone.longer(l.query)) items.removeIf(x -> OnPhone.staysHere(x) && x.source == l.source && OnPhone.same(x.query, l.query));
        items.add(0, l);
        unfinished = finished || known ? null : key;
        while (items.size() > MAX) items.remove(items.size() - 1);
        save();
        return true;
    }

    /**
     * The lookups whose word, or a translation of it in the languages {@code shown}, contains the search (any case;
     * "mude" finds "müde", "das Haus" finds "Haus"), newest first; all of them for an empty search.
     */
    List<Lookup> search(String query, java.util.Set<Lang> shown) {
        String q = Notebook.fold(Text.clean(query)).replaceFirst("^(der|die|das) (?=.)", "");
        if (q.isEmpty()) return new ArrayList<>(items);
        List<Lookup> out = new ArrayList<>();
        for (Lookup l : items) if (contains(l, q, shown)) out.add(l);
        return out;
    }

    private static boolean contains(Lookup l, String q, java.util.Set<Lang> shown) {
        if (Notebook.fold(l.query).contains(q)) return true;
        for (Lookup.Result r : l.shownIn(shown)) {
            if (Notebook.fold(r.text).contains(q)) return true;
            for (Lookup.Sense s : r.senses) for (String t : s.terms) if (Notebook.fold(t).contains(q)) return true;
        }
        return false;
    }

    /** Puts a removed lookup back where it was (undo). */
    void restore(Lookup l, int index) {
        for (Lookup x : items) if (x.key().equals(l.key())) return;
        items.add(Math.max(0, Math.min(index, items.size())), l);
        while (items.size() > MAX) items.remove(items.size() - 1);
        save();
    }

    void remove(Lookup l) {
        if (items.remove(l)) save();
    }

    void clear() {
        items.clear();
        save();
    }

    // ------------------------------------------------------------------ file

    private void load() {
        items.clear();
        if (file == null) return;
        try {
            String s = FileStore.read(file);
            if (s == null) return;
            List<Object> a = Json.arr(Json.parse(s));
            if (a == null) {
                FileStore.keepDamaged(file);
                return;
            }
            for (Object o : a) {
                Lookup l = Lookup.fromJson(o);
                if (l != null && items.size() < MAX) items.add(l);
            }
        } catch (IOException | RuntimeException e) {
            FileStore.keepDamaged(file);
            items.clear();          // a damaged file starts a fresh history instead of crashing
        }
        OnPhone.stay(items);
    }

    /** All lookups as a JSON array (the file's format, also used in backups). */
    String toJson() {
        StringBuilder b = new StringBuilder("[");
        for (int k = 0; k < items.size(); k++) {
            if (k > 0) b.append(",\n");
            b.append(items.get(k).toJson());
        }
        return b.append("]").toString();
    }

    /** Adds a backup's lookups (a word both have keeps the newer one), newest first, at most {@link #MAX}. */
    int merge(List<Object> saved) {
        java.util.Map<String, Lookup> byKey = new java.util.LinkedHashMap<>();
        for (Lookup l : items) byKey.put(l.key(), l);
        int added = 0;
        if (saved != null) {
            for (Object o : saved) {
                Lookup l = Lookup.fromJson(o);
                if (l == null) continue;
                Lookup have = byKey.get(l.key());
                if (have == null) added++;
                if (have == null || l.time > have.time) byKey.put(l.key(), l);
            }
        }
        items.clear();
        items.addAll(byKey.values());
        items.sort((a, b) -> Long.compare(b.time, a.time));
        while (items.size() > MAX) items.remove(items.size() - 1);
        OnPhone.stay(items);
        save();
        return added;
    }

    /**
     * Removes lookups whose language was guessed wrong (an older version, or the service's guess, took
     * "put on" for German): text the word lists give to the other language. A single word its own language
     * knows too may have been chosen on purpose (Gift in German) and stays.
     * Returns how many were removed.
     */
    int dropMisdetected(Words en, Words de) {
        if (en == null || de == null) return 0;
        int n = 0;
        for (java.util.Iterator<Lookup> it = items.iterator(); it.hasNext(); ) {
            Lookup l = it.next();
            if (l.source != Lang.EN && l.source != Lang.DE || Text.hasPersian(l.query)) continue;
            Lang g = Words.guessLatin(en, de, l.query);
            if (g == null || g == l.source) continue;
            // one word its own language knows may have been chosen on purpose (Gift in German); a phrase
            // whose words the lists give to the other language was not ("put on": Put is a German word too)
            String q = Text.clean(l.query);
            if (!q.contains(" ") && (l.source == Lang.EN ? en : de).known(q)) continue;
            it.remove();
            n++;
        }
        if (n > 0) save();
        return n;
    }

    /** Written to a temporary file first and then renamed, so a crash never leaves half a file. */
    private void save() {
        if (file == null) return;
        FileStore.save(file, toJson());           // a failure is remembered and shown once
    }
}
