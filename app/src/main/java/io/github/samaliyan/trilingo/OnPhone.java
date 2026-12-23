package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Longer texts translated on the phone without internet ({@link OnDevice}). They stay on the phone: "Where your texts go"
 * tells learners to turn the internet off for a private letter, so with the internet on again such a text is not sent by
 * itself, only when they tap "translate it online". A word or a short phrase is asked again at the service, whose answer
 * is richer. Pure Java.
 *
 * The rule is {@link #stays}, and {@link Engine} asks it before every request: whatever way a text comes back (Recent, the
 * widget, the phone turned, the app ended and opened again, the small window, shared once more), as one line or with its
 * lines, whole or only its start. For that a mark of each such text is kept, from which the text cannot be read.
 */
final class OnPhone {
    private OnPhone() { }

    /** What {@link Lookup#service} says of a translation made here. */
    static final String SERVICE = "On-device translation";

    static boolean is(Lookup l) {
        return l != null && SERVICE.equals(l.service);
    }

    /** A longer text translated here: not sent to a service unless the learner asks for it. */
    static boolean staysHere(Lookup l) {
        return is(l) && longer(l.query);
    }

    /** More words than this are a text ("Ich habe einen Termin"), not a word or a phrase looked up ("im Moment"). */
    static final int FEW_WORDS = 3;

    static boolean longer(String text) {
        String t = text == null ? "" : text.trim();
        return !t.isEmpty() && t.split("\\s+").length > FEW_WORDS;
    }

    // ------------------------------------------------------------------ the rule

    /** Texts that begin with the same so many letters are one text: the field and the small window have the start of a long one. */
    static final int START = 300;
    /** So many texts are remembered. */
    static final int MARKS = 500;

    /** The marks, oldest first; kept over the end of the app ({@link #keptBy}). */
    private static final Set<String> MARKED = new LinkedHashSet<>();
    /** Those of this run of the app: "Clear history" empties the list above, but what is still in the field stays here. */
    private static final Set<String> NOW = new LinkedHashSet<>();
    private static Supplier<String> from;
    private static Consumer<String> to;

    /** Where the marks are kept while the app does not run. */
    static synchronized void keptBy(Supplier<String> read, Consumer<String> write) {
        from = read;
        to = write;
    }

    private static void load() {
        Supplier<String> r = from;
        if (r == null) return;
        from = null;
        String s = r.get();
        Set<String> later = new LinkedHashSet<>(MARKED);
        MARKED.clear();
        if (s != null) for (String m : s.split(" ")) if (!m.isEmpty()) MARKED.add(m);
        MARKED.addAll(later);
    }

    private static void save() {
        while (MARKED.size() > MARKS) MARKED.remove(MARKED.iterator().next());
        if (to != null) to.accept(String.join(" ", MARKED));
    }

    /**
     * True for a text that was translated on the phone, while nobody has asked for its online translation: nothing of it
     * is sent.
     */
    static synchronized boolean stays(String text) {
        if (!longer(text)) return false;
        load();
        if (MARKED.isEmpty() && NOW.isEmpty()) return false;
        for (String m : marks(text)) if (MARKED.contains(m) || NOW.contains(m)) return true;
        return false;
    }

    /** This text was translated on the phone: it {@link #stays}. */
    static synchronized void stay(String text) {
        if (!longer(text)) return;
        load();
        List<String> m = marks(text);
        NOW.addAll(m);
        if (MARKED.addAll(m)) save();
    }

    /** A text in a field that comes back after the app was ended, and that stayed until then; "Clear history" may have been tapped. */
    static synchronized void stayNow(String text) {
        if (longer(text)) NOW.addAll(marks(text));
    }

    /** The texts in Recent that were translated on the phone, also by an older version, which kept no marks. */
    static synchronized void stay(List<Lookup> kept) {
        boolean more = false;
        for (Lookup l : kept) {
            if (!staysHere(l)) continue;
            load();
            List<String> m = marks(l.query);
            NOW.addAll(m);
            more |= MARKED.addAll(m);
        }
        if (more) save();
    }

    /** "Translate it online" was tapped: from now on the text may be sent. */
    static synchronized void allow(String text) {
        if (!longer(text)) return;
        load();
        List<String> m = marks(text);
        NOW.removeAll(m);
        if (MARKED.removeAll(m)) save();
        LAST.values().removeIf(l -> same(l.query, text));
    }

    /** The text's own, and that of its start as one lookup takes it (a form full of dots has few letters there). */
    private static List<String> marks(String text) {
        String all = mark(text);
        if (!Text.tooLong(text)) return Collections.singletonList(all);
        String start = mark(Text.clean(Text.joined(text)));
        return start.equals(all) ? Collections.singletonList(all) : Arrays.asList(all, start);
    }

    /** A number for the first letters and digits of a text, the same however its lines, signs and capitals are written. */
    private static String mark(String text) {
        // (the small window leaves the address of a page out)
        String t = text.contains("://") ? Text.withoutLinks(text) : text;
        String s = letters(t.length() > 20 * START ? t.substring(0, 20 * START) : t, START);
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Long.toString(java.nio.ByteBuffer.wrap(h).getLong() & Long.MAX_VALUE, 36);
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toString(s.hashCode(), 36);      // (every phone has it)
        }
    }

    /** The first {@code max} letters and digits. */
    private static String letters(String text, int max) {
        String t = Text.unifyPersian(Text.collapse(text)).toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.length() && b.length() < max; i++) if (Character.isLetterOrDigit(t.charAt(i))) b.append(t.charAt(i));
        return b.toString();
    }

    /** One text, however its lines, signs and capitals are written. */
    static boolean same(String a, String b) {
        // (told apart by their first letters nearly always, before the rest is looked at)
        return letters(a.length() > 200 ? a.substring(0, 200) : a, 20).equals(letters(b.length() > 200 ? b.substring(0, 200) : b, 20))
                && letters(a, Integer.MAX_VALUE).equals(letters(b, Integer.MAX_VALUE));
    }

    // ------------------------------------------------------------------ the translations

    /** The translation the phone made of such a text, from the history or (saving is off) from this run of the app; or null. */
    static Lookup kept(String text, Lang from, History history) {
        if (!longer(text)) return null;
        for (Lookup l : history.items()) if (staysHere(l) && (from == null || l.source == from) && same(l.query, text)) return l;
        return find(text, from);
    }

    /** The last such texts of this run of the app: with "Save looked-up words" off they are in no history. */
    private static final Map<String, Lookup> LAST = new LinkedHashMap<String, Lookup>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override protected boolean removeEldestEntry(Map.Entry<String, Lookup> e) {
            return size() > 20;
        }
    };

    static synchronized void keep(Lookup l) {
        if (!longer(l.query)) return;
        LAST.put(Text.key(l.query), l);
        stay(l.query);
    }

    /** The translation kept of {@code text}, or null; {@code from}: the language chosen for it, or null for any. */
    static synchronized Lookup find(String text, Lang from) {
        for (Lookup l : LAST.values()) if ((from == null || l.source == from) && same(l.query, text)) return l;
        return null;
    }

    /** "Clear history": the translations go, and the marks that are written down. */
    static synchronized void forget() {
        load();
        LAST.clear();
        MARKED.clear();
        save();
    }

    /** As after the end of the app: only what is written down is known. For the tests. */
    static synchronized void restart(Supplier<String> read) {
        LAST.clear();
        MARKED.clear();
        NOW.clear();
        from = read;
    }
}
