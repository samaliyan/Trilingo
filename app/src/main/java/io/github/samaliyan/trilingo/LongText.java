package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * A text the services do not take in one request (more than {@link Text#MAX_LEN} characters), or one of several lines
 * (a list, an address, a letter): its parts, cut between paragraphs and sentences, and their translations put together
 * in order, with the lines and paragraphs of the text. A part that failed is asked for again without the others.
 * Pure Java; used on the screen's thread.
 */
final class LongText {
    /** Translated in one go (characters): about two printed pages; more when asked for. */
    static final int ROUND = 4500;
    /** The longest text kept in Recent (characters). */
    static final int KEPT = 3000;

    /** The text, its broken lines joined. */
    final String text;
    /** The language most of it is in; null for a page whose parts are each shown in the languages that are not theirs. */
    final Lang lang;
    final List<ScanFlow.Part> parts;
    /** How many characters the parts have. */
    final int length;
    /** What is translated of each part, null for one that is still to come (or did not come). */
    private final Lookup[] got;
    /** The translation of the whole text as it was kept, in place of {@link #got}. */
    private Lookup whole;
    /** The part that comes next, and the characters translated so far. */
    private int next, done;
    private boolean onPhone, byBackup;
    /** Translated on the phone before, and its online translation not asked for: nothing of it is sent ({@link OnPhone#stays}). */
    private boolean stays;
    /** Its online translation was asked for: the phone's for one part does not keep the others here. */
    private boolean online;

    /** A scanned page: {@code flowed}, its lines joined already, in the language {@code page} but for some blocks. */
    static LongText page(String flowed, Lang page, Resolver r) {
        LongText t = new LongText(flowed, null, ScanFlow.partsIn(flowed, Text.MAX_LEN, block -> ScanLang.block(block, page, r)));
        t.stays = OnPhone.stays(flowed);
        return t;
    }

    /** A text to translate, as it was typed, pasted or shared; {@code forced}: the language chosen for it, or null. */
    static LongText of(String raw, Lang forced, Resolver r) {
        Lang l = forced != null ? forced : language(raw, r);
        LongText t = cut(flow(raw, l, r), l, forced, r);
        t.stays = OnPhone.stays(raw) || OnPhone.stays(t.text);
        return t;
    }

    private static LongText cut(String flowed, Lang l, Lang forced, Resolver r) {
        return new LongText(flowed, l, ScanFlow.partsIn(flowed, Text.MAX_LEN, block -> {
            Lang chosen = Text.fitting(forced, block);
            if (chosen != null) return chosen;
            if (Text.persian(block)) return Lang.FA;
            return ScanLang.block(block, l == Lang.FA ? language(block, r) : l, r);
        }));
    }

    /**
     * The translation the app has of a text already, however its lines come now; or null. {@code from}: the language
     * chosen for it, or null for any.
     */
    static Lookup before(String raw, Lang from, History history) {
        Lookup l = history.findText(raw);
        if (l != null && (from == null || from == l.source)) return l;
        Lookup p = OnPhone.kept(raw, from, history);
        return p != null ? p : l;
    }

    /**
     * A text to show: with the translation kept of it ({@code before}, {@link #before}), else to be translated. The lines
     * of a kept text are joined already and stay as they are: joined once more they would be other lines, and it another
     * text. {@code online}: the learner tapped "translate it online" (or asks Google again).
     */
    static LongText open(String raw, Lookup before, boolean online, Lang forced, Resolver r) {
        LongText t = before != null && kept(before.query) ? cut(before.query, forced != null ? forced : before.source, forced, r) : of(raw, forced, r);
        if (online) {
            OnPhone.allow(raw);
            OnPhone.allow(t.text);
            for (ScanFlow.Part p : t.parts) OnPhone.allow(p.text);
            t.stays = false;
            t.online = true;
        } else {
            t.stays = OnPhone.stays(raw) || OnPhone.stays(t.text);
            if (before != null && before.source == t.lang) t.kept(before);
        }
        return t;
    }

    /** The page's text once more, now to be sent. */
    LongText online(Lang page, Resolver r) {
        LongText t = page(text, page, r);
        OnPhone.allow(text);
        for (ScanFlow.Part p : t.parts) OnPhone.allow(p.text);
        t.stays = false;
        t.online = true;
        return t;
    }

    /** Nothing of it is sent. */
    boolean stays() {
        return stays;
    }

    private LongText(String text, Lang lang, List<ScanFlow.Part> parts) {
        this.text = text;
        this.lang = lang;
        this.parts = parts;
        got = new Lookup[parts.size()];
        int n = 0;
        for (ScanFlow.Part p : parts) n += p.text.length();
        length = n;
    }

    /**
     * Whether a text is translated in parts: it is longer than one request takes, or it has lines of their own ("Milch",
     * "Brot", "Eier"). A sentence that was only broken into lines is not one ("Der Bus kommt" / "heute nicht.").
     */
    static boolean needed(String raw, Resolver r) {
        if (raw == null) return false;
        if (Text.tooLong(raw)) return true;
        String t = raw.trim();
        return (t.indexOf('\n') >= 0 || t.indexOf('\r') >= 0) && flow(t, language(t, r), r).indexOf('\n') >= 0;
    }

    /**
     * The text of the field (or the longer one it stands for) when it is shown as such a text: it {@link #needed is one}, or
     * its translation is kept as one, though the field has it as a single line. Else null.
     */
    static String shown(String raw, History history, Resolver r) {
        return needed(raw, r) || raw != null && history.findText(raw) != null ? raw : null;
    }

    /** One text: only its white space and the hyphens at its lines' ends may be different. */
    static boolean same(String a, String b) {
        int i = 0, j = 0;
        while (true) {
            while (i < a.length() && between(a.charAt(i))) i++;
            while (j < b.length() && between(b.charAt(j))) j++;
            if (i == a.length() || j == b.length()) return i == a.length() && j == b.length();
            if (a.charAt(i++) != b.charAt(j++)) return false;
        }
    }

    private static boolean between(char c) {
        return Character.isWhitespace(c) || c == '\u00A0' || c == '-' || Character.getType(c) == Character.FORMAT;
    }

    /** Whether a lookup in Recent is one of such a text ({@link #whole}), not of a word or a sentence. */
    static boolean kept(String query) {
        return query.indexOf('\n') >= 0 || query.length() > Text.MAX_LEN;
    }

    /** The language most of the text is in, from the word lists; a guess from its letters when they say nothing. */
    static Lang language(String text, Resolver r) {
        if (Text.persian(text)) return Lang.FA;
        Words de = r == null ? null : r.de, en = r == null ? null : r.en;
        Lang l = de == null || en == null ? null : Reading.language(text, de::known, en::known);
        return l == null || l == Lang.FA ? Text.guessLatin(Text.clean(text)) : l;
    }

    // ------------------------------------------------------------------ lines

    /** The text with the lines of each sentence joined; "\n" ends a paragraph or a line that stands alone, "\n\n" a block. */
    static String flow(String raw, Lang l, Resolver r) {
        StringBuilder b = new StringBuilder();
        for (String line : Text.forReader(raw).split("\n", -1)) b.append(b.length() > 0 ? "\n" : "").append(Text.collapse(line));
        String t = b.toString().replaceAll("\n{3,}", "\n\n").trim();
        if (t.indexOf('\n') < 0) return t;
        if (l == Lang.FA) return persianFlow(t);
        Words w = r == null || l == null ? null : l == Lang.DE ? r.de : r.en;
        Predicate<String> known = w == null ? null : w::known;
        int wide = 0;
        for (String line : t.split("\n")) wide = Math.max(wide, line.length());
        if (wide >= NARROW) return ScanFlow.flow(t, l, known);
        // short lines were written so ("How are you?" / "See you tomorrow!"): one that ends a sentence stays alone
        StringBuilder out = new StringBuilder();
        for (String some : LINE_END.split(t)) out.append(out.length() > 0 ? "\n" : "").append(ScanFlow.flow(some, l, known));
        return out.toString();
    }

    /** No page is as narrow (letters in a line). */
    private static final int NARROW = 30;
    private static final java.util.regex.Pattern LINE_END = java.util.regex.Pattern.compile("(?<=\\p{L}{3}[.!?])\n(?=[^\n\\p{Ll}])");

    /** The line ends without the sign that ends a sentence (which may stand before a closing quotation mark: گفت: «بیا.»). */
    private static boolean open(String line) {
        int z = line.length();
        while (z > 1 && "»”\")]".indexOf(line.charAt(z - 1)) >= 0) z--;
        return ".!?؟؛:…".indexOf(line.charAt(z - 1)) < 0;
    }

    /**
     * Persian has no capitals that tell where a sentence begins: a line goes on in the next one when it is about as long
     * as the longest and ends without a sign (copied from a page or a mail with narrow lines). In a narrow text (a list, a
     * poem) only where every line of the paragraph is full: the next line's first word had no room in it.
     */
    private static String persianFlow(String t) {
        String[] ls = t.split("\n", -1);
        int wide = 0;
        for (String l : ls) wide = Math.max(wide, l.length());
        boolean[] on = new boolean[ls.length];             // line i goes on in the next
        for (int a = 0; a < ls.length; ) {
            int z = a;
            while (z < ls.length && !ls[z].isEmpty()) z++;
            boolean full = z - a > 2 && wide >= 20;
            for (int i = a; i < z - 1; i++) {
                int need = ls[i].length() + 1 + (ls[i + 1].indexOf(' ') < 0 ? ls[i + 1].length() : ls[i + 1].indexOf(' '));
                boolean open = open(ls[i]);
                on[i] = open && wide >= 40 && need >= wide * 85 / 100;
                full &= !open || need > wide;
            }
            if (full) for (int i = a; i < z - 1; i++) on[i] |= open(ls[i]);
            a = z + 1;
        }
        StringBuilder b = new StringBuilder(ls[0]);
        for (int i = 1; i < ls.length; i++) b.append(on[i - 1] ? " " : "\n").append(ls[i]);
        return b.toString();
    }

    // ------------------------------------------------------------------ the translation

    /** The next part to translate; null when there is none. */
    ScanFlow.Part part() {
        return next < parts.size() ? parts.get(next) : null;
    }

    /** Asks for a part, on a thread of its own; nothing of a text that {@link #stays} is sent, whatever the part. */
    Lookup ask(ScanFlow.Part p, Engine engine, int service, long now, java.util.function.BooleanSupplier wanted, boolean again) throws Engine.Failure {
        Engine.How how = new Engine.How();
        how.wanted = wanted;
        how.again = again;
        how.stays = stays;
        Lookup l = engine.translate(p.text, p.lang, service, now, how);
        if (how.failed != null) lost = how.failed;
        return l;
    }

    private volatile Engine.Failure lost;

    /** The online translation was asked for and no service gave one for a part, which the phone translated: why; else null. */
    Engine.Failure lost() {
        return online && onPhone ? lost : null;
    }

    int next() {
        return next;
    }

    /** Characters translated so far. */
    int done() {
        return done;
    }

    boolean complete() {
        return next >= parts.size() && missing() == 0;
    }

    /** So many parts before the next one did not come ({@link #pass}). */
    int missing() {
        int n = 0;
        if (whole == null) for (int i = 0; i < next; i++) if (got[i] == null) n++;
        return n;
    }

    /** The next part does not come: on to the one after it. */
    void pass() {
        next = after(next + 1);
    }

    /** Back to the first part that did not come. */
    void back() {
        next = after(0);
    }

    /** The first part from {@code i} on that is not translated. */
    private int after(int i) {
        while (i < got.length && got[i] != null) i++;
        return i;
    }

    /** Where a round that begins now ends (a part's number): {@link #ROUND} characters on. */
    int round() {
        int end = next, n = 0;
        while (end < parts.size() && (end == next || n + parts.get(end).text.length() <= ROUND)) n += parts.get(end++).text.length();
        return end;
    }

    /** The answer for {@link #part}: it follows what is there. */
    void took(Lookup l) {
        got[next] = l;
        done += parts.get(next).text.length();
        next = after(next + 1);
        onPhone |= OnPhone.is(l);
        byBackup |= Services.NAMES[Services.MYMEMORY].equals(l.service);
        // (its parts alone would not tell: the end of a letter is a short text)
        if (OnPhone.is(l)) {
            OnPhone.stay(text);
            stays |= !online;
        }
    }

    /** The languages there is a translation into. */
    java.util.Set<Lang> languages() {
        java.util.Set<Lang> out = java.util.EnumSet.noneOf(Lang.class);
        if (whole != null) for (Lookup.Result r : whole.results) out.add(r.lang);
        for (Lookup l : got) {
            if (l == null) continue;
            if (lang != null) out.addAll(java.util.Arrays.asList(lang.targets()));
            else for (Lookup.Result r : l.results) out.add(r.lang);
        }
        return out;
    }

    /** Stands for a part that did not come. */
    static final String GAP = "[…]";

    /** What is translated into {@code to} so far. */
    String in(Lang to) {
        if (whole != null) return whole.result(to) == null ? "" : whole.result(to).text;
        StringBuilder b = new StringBuilder();
        int last = got.length;
        while (last > next && got[last - 1] == null) last--;
        for (int i = 0; i < last; i++) {
            ScanFlow.Part p = parts.get(i);
            Lookup.Result r = got[i] == null ? null : got[i].result(to);
            // (a German paragraph in a Persian letter stays as it is in the German translation)
            String s = r != null ? r.text : got[i] != null ? lang == null ? null : p.text : GAP;
            if (s != null) b.append(b.length() > 0 ? p.glue : "").append(s);
        }
        return b.toString();
    }

    /** A part of it was translated on the phone. */
    boolean onPhone() {
        return onPhone;
    }

    /** The poorest of the services that answered, null for none yet. */
    String service() {
        return done == 0 && whole == null ? null : onPhone ? OnPhone.SERVICE : Services.NAMES[byBackup ? Services.MYMEMORY : Services.GOOGLE];
    }

    /** The whole text with its whole translation, for Recent; null while a part is missing, and for a very long text. */
    Lookup whole(long now) {
        if (!complete() || lang == null || parts.isEmpty() || text.length() > KEPT) return null;
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang to : lang.targets()) rs.add(new Lookup.Result(to, in(to), new ArrayList<>()));
        return new Lookup(text, lang, rs, service(), now);
    }

    /** Shown as it was kept ({@link #whole}): nothing is asked. */
    void kept(Lookup l) {
        whole = l;
        next = parts.size();
        done = length;
        onPhone = OnPhone.is(l);
        byBackup = Services.NAMES[Services.MYMEMORY].equals(l.service);
    }

    // ------------------------------------------------------------------ parts translated before

    /**
     * The last parts translated in this run of the app: typed on at the end of a long text, or the phone turned, only
     * what is new is asked for.
     */
    private static final Map<String, Lookup> PARTS = new LinkedHashMap<String, Lookup>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override protected boolean removeEldestEntry(Map.Entry<String, Lookup> e) {
            return size() > 60;
        }
    };

    static synchronized void keep(ScanFlow.Part p, Lookup l) {
        PARTS.put(p.lang + "|" + p.text, l);
    }

    /** The part's translation from before, or null; {@code online}: only Google's own. */
    static synchronized Lookup find(ScanFlow.Part p, boolean online) {
        // (a telephone number, a line of dashes between two languages: nothing to ask for)
        if (!Text.hasLetter(p.text)) {
            List<Lookup.Result> same = new ArrayList<>();
            for (Lang to : p.lang.targets()) same.add(new Lookup.Result(to, p.text, new ArrayList<>()));
            return new Lookup(p.text, p.lang, same, "", 0);
        }
        Lookup l = PARTS.get(p.lang + "|" + p.text);
        return l == null || online && !Services.NAMES[Services.GOOGLE].equals(l.service) ? null : l;
    }

    static synchronized void forget() {
        PARTS.clear();
    }
}
