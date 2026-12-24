package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The reader's own data (pure Java): the words the learner marked "I know this" in each language, and the texts
 * opened in the reader with the page reached, the newest first (at most {@link #MAX_TEXTS}; each text is its own
 * file, the list one small JSON file).
 *
 * <p>In a backup ({@link #toJson}, {@link #merge}) the reader is
 * {@code {"known":{"de":[...],"en":[...]},"notKnown":{"de":[...],"en":[...]},"texts":[{"id","title","source","lang","page","pages","percent","opened","body"}]}}
 * (and, since 2.09, what {@link #more} writes); a text too large for the backup comes without its body.
 */
final class Library {
    static final int MAX_TEXTS = 30;

    /** One text in the reader. */
    static final class Item {
        String id, title, source;
        Lang lang;
        int page, pages, percent = -1;
        long opened;
        // since 2.09, each 0 in a text kept before:
        /** How it is cut into pages ({@link Reading#pages(String, Lang, int)}). */
        int layout;
        /** The place on the page: the first letter that was on the screen when it was left. */
        int place;
        /** A long text comes in parts: this one's number (0: it is whole), whether more follows, and the next one's id once it is here. */
        int part;
        boolean more;
        String next;
        /** Of a PDF: its pages in this text (from, counted from 0, up to), all it has, and those that could not be read. */
        int pdfFrom, pdfTo, pdfPages, pdfLost;
    }

    private final File dir, list, knownFile;
    /** Where the rest of a long text waits (a copy of the PDF, or its text): not in a backup, null in tests. */
    private final File rests;
    private final List<Item> items = new ArrayList<>();
    private final Set<String> knownDe = new HashSet<>(), knownEn = new HashSet<>();
    /** Words the learner said they do not know yet, though their level says so (never one that is marked known too). */
    private final Set<String> notDe = new HashSet<>(), notEn = new HashSet<>();

    Library(File dir) {
        this(dir, null);
    }

    Library(File dir, File rests) {
        this.dir = dir;
        this.rests = rests;
        this.list = new File(dir, "library.json");
        this.knownFile = new File(dir, "known.json");
        load();
        // rests whose text is gone (the phone went off in between)
        File[] fs = rests == null || items.isEmpty() ? null : rests.listFiles();
        if (fs != null) for (File f : fs) {
            String id = f.getName().replaceFirst("\\..*$", "");
            //noinspection ResultOfMethodCallIgnored
            if (get(id) == null) f.delete();
        }
    }

    private Set<String> known(Lang l) {
        return l == Lang.EN ? knownEn : knownDe;
    }

    private Set<String> not(Lang l) {
        return l == Lang.EN ? notEn : notDe;
    }

    /** Whether the learner said "Not known yet" of it: that goes before what their level says. */
    synchronized boolean isNotKnown(Lang l, String word) {
        return not(l).contains(Reading.key(word));
    }

    /** "Not known yet" ({@code on}) of a word, or that taken back; a mark "known" goes with it. */
    synchronized void setNotKnown(Lang l, String word, boolean on) {
        String k = Reading.key(word);
        boolean changed = on ? not(l).add(k) : not(l).remove(k);
        if (on) changed |= known(l).remove(k);
        if (changed) saveKnown();
    }

    synchronized boolean isKnown(Lang l, String word) {
        return known(l).contains(Reading.key(word));
    }

    synchronized void setKnown(Lang l, String word, boolean on) {
        String k = Reading.key(word);
        boolean changed = on ? known(l).add(k) : known(l).remove(k);
        if (on) changed |= not(l).remove(k);
        if (changed) saveKnown();
    }

    /** Many at once ("I know all the blue words on this page"); returns those that were not known before, for {@link #forget}. */
    synchronized List<String> addKnown(Lang l, java.util.Collection<String> words) {
        List<String> fresh = new ArrayList<>();
        boolean changed = false;
        for (String w : words) {
            if (known(l).add(Reading.key(w))) fresh.add(Reading.key(w));
            changed |= not(l).remove(Reading.key(w));
        }
        if (changed || !fresh.isEmpty()) saveKnown();
        return fresh;
    }

    /** Those of {@code words} said not to be known, by their keys (asked before {@link #addKnown}, for its Undo). */
    synchronized List<String> notKnown(Lang l, java.util.Collection<String> words) {
        List<String> out = new ArrayList<>();
        for (String w : words) if (not(l).contains(Reading.key(w))) out.add(Reading.key(w));
        return out;
    }

    /** Undo of {@link #addKnown}; {@code not}: the words that were said not to be known before it. */
    synchronized void forget(Lang l, java.util.Collection<String> keys, java.util.Collection<String> not) {
        boolean changed = known(l).removeAll(new HashSet<>(keys));
        for (String k : not) if (!known(l).contains(k)) changed |= not(l).add(k);
        if (changed) saveKnown();
    }

    synchronized int knownCount(Lang l) {
        return known(l).size();
    }

    synchronized List<Item> items() {
        return new ArrayList<>(items);
    }

    synchronized Item get(String id) {
        for (Item i : items) if (i.id.equals(id)) return i;
        return null;
    }

    /**
     * Keeps a new text and returns its entry (the one kept before, when it is the same text), or null when it
     * could not be written. When there are too many, a
     * text never read goes first (the oldest of them), else the oldest: texts sent by other apps cannot push
     * out the ones being read.
     */
    synchronized Item add(String title, String source, Lang lang, String text, long now) {
        return add(title, source, lang, text, now, null);
    }

    /** What a text is of a longer one: its number, its pages of the PDF, what comes after it (a text or a PDF), the part it goes on from. */
    static final class Part {
        int number, pdfFrom, pdfTo, pdfPages, pdfLost;
        String rest = "";
        File pdf;
        Item before;
    }

    /** As above, a part of a long text ({@code p}, null: it is whole); what comes after it is put aside before the list says so. */
    synchronized Item add(String title, String source, Lang lang, String text, long now, Part p) {
        Item i = new Item();
        i.id = Long.toString(now, 36) + Integer.toString((int) (Math.random() * 1296), 36);
        i.title = title == null || title.trim().isEmpty() ? firstWords(text) : title.trim();
        i.source = source == null ? "" : source;
        i.lang = lang;
        i.opened = now;
        i.layout = Reading.LAYOUT;
        // the same text again (shared twice, "Read the whole text" tapped again): its entry comes to the top,
        // with the page it was read to, instead of a second copy
        for (Item o : items)
            if (o.lang == lang && o.title.equals(i.title) && o.source.equals(i.source) && text.equals(readText(o.id))) {
                o.opened = now;
                items.remove(o);
                items.add(0, o);
                setPart(o, p);
                return o;
            }
        dir.mkdirs();
        if (!FileStore.write(textFile(i.id), text)) return null;
        items.add(0, i);
        trim();
        setPart(i, p);
        return i;
    }

    /**
     * The text that would go to make room for one more ({@link #trim}), when the learner has begun to read it: asked first.
     * Null when there is room, when it was never opened, or when this very text is kept already (as {@link #add} sees it).
     * Reads files: not on the main thread.
     */
    synchronized Item wouldGo(String title, String source, Lang lang, String text) {
        if (items.size() < MAX_TEXTS) return null;
        String t = title == null || title.trim().isEmpty() ? firstWords(text) : title.trim(), s = source == null ? "" : source;
        for (Item i : items) if (i.pages == 0 || i.lang == lang && i.title.equals(t) && i.source.equals(s) && text.equals(readText(i.id))) return null;
        return items.get(items.size() - 1);
    }

    /** Too many texts: a text never read goes first (the oldest of them), else the oldest. */
    private void trim() {
        while (items.size() > MAX_TEXTS) {
            int drop = items.size() - 1;
            for (int k = items.size() - 1; k > 0; k--)
                if (items.get(k).pages == 0) {
                    drop = k;
                    break;
                }
            Item old = items.remove(drop);
            //noinspection ResultOfMethodCallIgnored
            textFile(old.id).delete();
            dropRest(old);
        }
    }

    // ------------------------------------------------------------------ a long text in parts

    /** Its place in the long text and what comes after it are kept, and the list. */
    private void setPart(Item i, Part p) {
        if (p == null) {
            saveList();
            return;
        }
        boolean more = p.pdf != null || !p.rest.isEmpty(), here = goesOn(i);
        i.part = p.number;
        i.more = more || here;
        i.pdfFrom = p.pdfFrom;
        i.pdfTo = p.pdfTo;
        i.pdfPages = p.pdfPages;
        i.pdfLost = p.pdfLost;
        // the next part is here (from a backup), but nothing after it: made again from what comes now
        if (more && !here) i.next = null;
        boolean moved = p.pdf != null && p.before != null;   // the PDF of the part before: that one keeps it until the list is written
        if (here || !more) setRest(i, "");
        else if (p.pdf == null) setRest(i, p.rest);
        else if (!moved) setRest(i, p.pdf);
        if (p.before != null) p.before.next = i.id;
        saveList();
        if (more && !here && moved) setRest(i, p.pdf);
        if (p.before != null) setRest(p.before, "");
    }

    /** Whether the parts after this one are here, up to the end or to one that has the rest. */
    private boolean goesOn(Item i) {
        Item k = i;
        for (int n = 0; n < items.size(); n++) {
            k = k.next == null ? null : get(k.next);
            if (k == null || k == i) return false;
            if (!k.more || rest(k) != null) return true;
        }
        return false;
    }

    /** The PDF has no more text after this part. */
    synchronized void ended(Item i) {
        i.more = false;
        i.next = null;
        i.pdfTo = i.pdfPages;
        saveList();
        setRest(i, "");
    }

    /** The copies of PDFs that an earlier start of the app left in {@code cache}: those of this one begin with {@code own}. */
    static void sweep(File cache, String own) {
        File[] fs = cache.listFiles((d, n) -> n.startsWith("reader-") && n.endsWith(".pdf") && !n.startsWith(own));
        //noinspection ResultOfMethodCallIgnored
        if (fs != null) for (File f : fs) f.delete();
    }

    /** The rest of a long text: a PDF ("….pdf") or a text file, null when there is none (on another phone, too). */
    File rest(Item i) {
        if (rests != null && i != null) for (String end : new String[]{".pdf", ".txt"}) {
            File f = new File(rests, i.id + end);
            if (f.isFile()) return f;
        }
        return null;
    }

    /** Its text's rest is {@code f} now (moved here), a PDF. */
    boolean setRest(Item i, File f) {
        if (rests == null || f == null) return false;
        rests.mkdirs();
        dropRest(i);
        return f.renameTo(new File(rests, i.id + ".pdf"));
    }

    /** As above, a text; "" for none. */
    boolean setRest(Item i, String text) {
        if (rests == null) return false;
        dropRest(i);
        return !text.isEmpty() && (rests.isDirectory() || rests.mkdirs()) && FileStore.write(new File(rests, i.id + ".txt"), text);
    }

    private void dropRest(Item i) {
        File f = rest(i);
        //noinspection ResultOfMethodCallIgnored
        if (f != null) f.delete();
    }

    /** Its language told by the learner: the words' states and the voice are that one's from now on. */
    synchronized void setLang(Item i, Lang l) {
        i.lang = l;
        i.percent = -1;
        saveList();
    }

    /** After a change of an item's fields about its parts and pages. */
    synchronized void save() {
        saveList();
    }

    // ------------------------------------------------------------------ backup

    /** The ids this class makes ({@link #add}): only these name a file, so a crafted backup cannot write elsewhere. */
    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[0-9a-z]{1,24}");
    /** A known "word" longer than this is not a word (a damaged or crafted backup). */
    private static final int MAX_WORD = 100;
    /** Limits on what a backup brings in: known words per language, a title, a source, one text, a page. */
    private static final int MAX_KNOWN = 200_000, MAX_TITLE = 300, MAX_SOURCE = 2_000, MAX_BODY = 2_000_000, MAX_PAGE = 100_000;

    /**
     * The reader's data for a backup (see the class comment). A text's body comes along when it is no longer than
     * {@code maxTextChars} and the bodies so far (the newest texts first) stay within {@code maxTotalChars}: too many
     * whole books would make the backup too large to read back. Reads the texts' files: not on the main thread.
     */
    String toJson(int maxTextChars, int maxTotalChars) {
        return toJson(maxTextChars, maxTotalChars, new ArrayList<>());
    }

    /** As above; the titles of the texts that come without their body are added to {@code left}, to be told by name. */
    String toJson(int maxTextChars, int maxTotalChars, java.util.Collection<String> left) {
        // taken under the lock, the texts' files read outside it: the reader screen is not held up meanwhile
        List<Item> list;
        List<java.util.TreeSet<String>> words = new ArrayList<>(), nots = new ArrayList<>();
        synchronized (this) {
            list = new ArrayList<>();
            for (Item i : items) list.add(copy(i));
            for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
                words.add(new java.util.TreeSet<>(known(l)));   // sorted: same data, same text
                nots.add(new java.util.TreeSet<>(not(l)));
            }
        }
        StringBuilder b = new StringBuilder("{\"known\":{");
        lists(b, words);
        // (only when there are some: a backup without them is as it was before 2.11)
        if (!nots.get(0).isEmpty() || !nots.get(1).isEmpty()) lists(b.append("},\"notKnown\":{"), nots);
        b.append("},\"texts\":[");
        long total = 0;
        for (int k = 0; k < list.size(); k++) {
            Item i = list.get(k);
            if (k > 0) b.append(',');
            b.append("{\"id\":").append(Json.quote(i.id)).append(",\"title\":").append(Json.quote(i.title))
                    .append(",\"source\":").append(Json.quote(i.source)).append(",\"lang\":").append(Json.quote(i.lang.code))
                    .append(",\"page\":").append(i.page).append(",\"pages\":").append(i.pages)
                    .append(",\"percent\":").append(i.percent).append(",\"opened\":").append(i.opened);
            more(b, i);
            // a file of more bytes than four per character allowed cannot fit: not read at all
            String body = textFile(i.id).length() > 4L * maxTextChars ? null : readText(i.id);
            if (body != null && !body.isEmpty() && body.length() <= maxTextChars && total + body.length() <= maxTotalChars) {
                total += body.length();
                b.append(",\"body\":").append(Json.quote(body));
            } else {
                left.add(i.title);
            }
            b.append('}');
        }
        return b.append("]}").toString();
    }

    private static Item copy(Item i) {
        Item c = new Item();
        c.id = i.id;
        c.title = i.title;
        c.source = i.source;
        c.lang = i.lang;
        c.page = i.page;
        c.pages = i.pages;
        c.percent = i.percent;
        c.opened = i.opened;
        c.layout = i.layout;
        c.place = i.place;
        c.part = i.part;
        c.more = i.more;
        c.next = i.next;
        c.pdfFrom = i.pdfFrom;
        c.pdfTo = i.pdfTo;
        c.pdfPages = i.pdfPages;
        c.pdfLost = i.pdfLost;
        return c;
    }

    /** What an item has since 2.09, the same names in the list's file and in a backup; nothing for what it has not. */
    private static void more(StringBuilder b, Item i) {
        String[] k = {"layout", "place", "part", "more", "pdfFrom", "pdfTo", "pdfPages", "pdfLost"};
        int[] v = {i.layout, i.place, i.part, i.more ? 1 : 0, i.pdfFrom, i.pdfTo, i.pdfPages, i.pdfLost};
        for (int j = 0; j < k.length; j++) if (v[j] != 0) b.append(",\"").append(k[j]).append("\":").append(v[j]);
        if (i.next != null) b.append(",\"next\":").append(Json.quote(i.next));
    }

    private static void more(Map<String, Object> x, Item i) {
        i.layout = number(x, "layout", Reading.LAYOUT);
        i.place = number(x, "place", MAX_BODY);
        i.part = number(x, "part", MAX_PAGE);
        i.more = number(x, "more", 1) > 0;
        i.pdfFrom = number(x, "pdfFrom", MAX_PAGE);
        i.pdfTo = number(x, "pdfTo", MAX_PAGE);
        i.pdfPages = number(x, "pdfPages", MAX_PAGE);
        i.pdfLost = number(x, "pdfLost", MAX_PAGE);
        String next = Json.str(x, "next");
        i.next = next != null && ID.matcher(next).matches() ? next : null;
    }

    private static int number(Map<String, Object> x, String key, int most) {
        return Math.max(0, Math.min(most, (int) Json.num(x, key, 0)));
    }

    /** A text's file, or null when it cannot be read (removed meanwhile, or damaged). */
    private String readText(String id) {
        try {
            return FileStore.read(textFile(id));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Adds the reader's data of a backup ({@link #toJson}): the known words are joined; a text not on the
     * phone is added when it has its body and there is room ({@link #MAX_TEXTS}: the backup's newest first); for
     * a text already here the page further on and the later "opened" stay. Nothing on the phone is removed, and
     * merging the same backup twice changes nothing. Values out of range (a damaged or crafted file) are capped.
     * Writes files: not on the main thread.
     *
     * @return how many known words were new
     * @throws IllegalArgumentException when {@code json} is not a JSON object
     */
    int merge(String json) {
        return merge(json, new ArrayList<>());
    }

    /**
     * As above; the titles of the backup's texts that did not come onto this phone (too big for the backup, no room, a
     * full storage) are added to {@code left}, to be told by name.
     */
    synchronized int merge(String json, java.util.Collection<String> left) {
        Map<String, Object> m;
        try {
            m = Json.obj(Json.parse(json == null ? "" : json));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("damaged reader data", e);
        }
        if (m == null) throw new IllegalArgumentException("reader data is not an object");
        int added = 0;
        Map<String, Object> known = Json.obj(m.get("known"));
        if (known != null) for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            Object ws = known.get(l.code);
            if (!(ws instanceof List)) continue;
            for (Object o : (List<?>) ws) {
                String w = o instanceof String ? ((String) o).trim() : "";
                if (known(l).size() >= MAX_KNOWN) break;
                if (!w.isEmpty() && w.length() <= MAX_WORD && !not(l).contains(Reading.key(w)) && known(l).add(Reading.key(w))) added++;
            }
        }
        // said not to be known: only where this phone does not say otherwise
        int nots = 0;
        Map<String, Object> not = Json.obj(m.get("notKnown"));
        if (not != null) for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            Object ws = not.get(l.code);
            if (ws instanceof List) for (Object o : (List<?>) ws) {
                String w = o instanceof String ? Reading.key(((String) o).trim()) : "";
                if (not(l).size() >= MAX_KNOWN) break;
                if (!w.isEmpty() && w.length() <= MAX_WORD && !known(l).contains(w) && not(l).add(w)) nots++;
            }
        }
        if (added > 0 || nots > 0) saveKnown();
        boolean changed = false;
        List<Item> fresh = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        Object ts = m.get("texts");
        if (ts instanceof List) for (Object o : (List<?>) ts) {
            Map<String, Object> x = Json.obj(o);
            String id = x == null ? null : Json.str(x, "id");
            Lang lang = x == null ? null : Lang.of(Json.str(x, "lang"));
            if (id == null || !ID.matcher(id).matches() || (lang != Lang.DE && lang != Lang.EN)) continue;
            int pages = Math.max(0, Math.min(MAX_PAGE, (int) Json.num(x, "pages", 0)));
            int page = Math.max(0, Math.min(pages > 0 ? pages - 1 : MAX_PAGE, (int) Json.num(x, "page", 0)));
            int percent = Math.max(-1, Math.min(100, (int) Json.num(x, "percent", -1)));
            // a time far in the future (a wrong clock, a crafted file) would keep the text on top for ever: not taken
            long opened = (long) Json.num(x, "opened", 0);
            if (opened < 0 || opened > System.currentTimeMillis() + 86_400_000L) opened = 0;
            Item have = get(id);
            if (have != null) {
                if (page > have.page) {
                    have.page = page;
                    have.place = number(x, "place", MAX_BODY);
                    if (pages > 0) have.pages = pages;
                    if (percent >= 0) have.percent = percent;
                    changed = true;
                }
                if (opened > have.opened) {
                    have.opened = opened;
                    changed = true;
                }
                continue;
            }
            String body = Json.str(x, "body");
            if (body == null || body.isEmpty() || body.length() > MAX_BODY) {           // no text to read: nothing to add
                String t = Json.str(x, "title");
                if (t != null && !t.trim().isEmpty()) left.add(t.length() > MAX_TITLE ? t.substring(0, MAX_TITLE) : t.trim());
                continue;
            }
            boolean twice = false;
            for (Item n : fresh) twice |= n.id.equals(id);
            if (twice) continue;
            Item i = new Item();
            i.id = id;
            String title = Json.str(x, "title");
            i.title = title == null || title.trim().isEmpty() ? firstWords(body) : title.trim();
            if (i.title.length() > MAX_TITLE) i.title = i.title.substring(0, MAX_TITLE);
            String source = Json.str(x, "source");
            i.source = source == null || source.length() > MAX_SOURCE ? "" : source;
            i.lang = lang;
            i.page = page;
            i.pages = pages;
            i.percent = percent;
            i.opened = opened;
            more(x, i);
            fresh.add(i);
            bodies.add(body);
        }
        // new texts only where there is room: a restore never pushes out a text on the phone (one being read,
        // one shared but not yet opened); the backup's newest come first
        Integer[] order = new Integer[fresh.size()];
        for (int k = 0; k < order.length; k++) order[k] = k;
        java.util.Arrays.sort(order, (p, q) -> Long.compare(fresh.get(q).opened, fresh.get(p).opened));
        for (int k : order) {
            dir.mkdirs();
            // no room in the list, or a full storage (a shorter one may still fit)
            if (items.size() >= MAX_TEXTS || !FileStore.write(textFile(fresh.get(k).id), bodies.get(k))) {
                left.add(fresh.get(k).title);
                continue;
            }
            items.add(fresh.get(k));
            changed = true;
        }
        if (changed) {
            items.sort((p, q) -> Long.compare(q.opened, p.opened));  // the list is newest first
            saveList();
        }
        return added;
    }

    /** A text: "" when its file is gone, null when it could not be read now. */
    synchronized String text(Item i) {
        try {
            String t = FileStore.read(textFile(i.id));
            return t == null ? "" : t;
        } catch (IOException e) {
            return null;
        }
    }

    /** The page reached and how much of the text is known; the text moves to the top. */
    synchronized void update(Item i, int page, int pages, int percent, long now) {
        if (!items.contains(i)) return;     // removed meanwhile (on another screen): not put back
        i.page = page;
        i.pages = pages;
        i.percent = percent;
        i.opened = now;
        items.remove(i);
        items.add(0, i);
        saveList();
    }

    synchronized void remove(Item i) {
        items.remove(i);
        //noinspection ResultOfMethodCallIgnored
        textFile(i.id).delete();
        dropRest(i);
        saveList();
    }

    private File textFile(String id) {
        return new File(dir, "text-" + id.replaceAll("[^a-z0-9]", "") + ".txt");
    }

    static String firstWords(String text) {
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() <= 48) return t;
        int cut = t.lastIndexOf(' ', 48);
        return t.substring(0, cut > 20 ? cut : 48) + "…";
    }

    private void load() {
        try {
            String s = FileStore.read(list);
            Map<String, Object> m = s == null ? null : Json.obj(Json.parse(s));
            List<Object> xs = m == null ? null : Json.arr(m, "texts");
            if (xs != null) for (Object o : xs) {
                Map<String, Object> x = Json.obj(o);
                if (x == null) continue;
                Item i = new Item();
                i.id = Json.str(x, "id");
                i.title = Json.str(x, "t");
                i.source = Json.str(x, "s");
                i.lang = Lang.of(Json.str(x, "l"));
                i.page = (int) Json.num(x, "p", 0);
                i.pages = (int) Json.num(x, "n", 0);
                i.percent = (int) Json.num(x, "k", -1);
                i.opened = (long) Json.num(x, "o", 0);
                if (i.id == null || i.lang == null) continue;
                more(x, i);
                if (i.title == null) i.title = "";
                if (i.source == null) i.source = "";
                items.add(i);
            }
        } catch (IOException | RuntimeException e) {
            FileStore.keepDamaged(list);     // a broken list starts empty (the texts' files stay), kept aside first
        }
        try {
            String s = FileStore.read(knownFile);
            Map<String, Object> m = s == null ? null : Json.obj(Json.parse(s));
            if (m != null) for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
                List<Object> ws = Json.arr(m, l.code);
                if (ws != null) for (Object o : ws) if (o instanceof String) known(l).add((String) o);
            }
            Map<String, Object> not = m == null ? null : Json.obj(m.get("not"));
            if (not != null) for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
                List<Object> ws = Json.arr(not, l.code);
                if (ws != null) for (Object o : ws) if (o instanceof String && !known(l).contains(o)) not(l).add((String) o);
            }
        } catch (IOException | RuntimeException e) {
            FileStore.keepDamaged(knownFile);        // none known; the broken file is kept aside first
        }
    }

    private void saveList() {
        StringBuilder b = new StringBuilder("{\"texts\":[");
        for (int k = 0; k < items.size(); k++) {
            Item i = items.get(k);
            if (k > 0) b.append(',');
            b.append("{\"id\":").append(Json.quote(i.id)).append(",\"t\":").append(Json.quote(i.title))
                    .append(",\"s\":").append(Json.quote(i.source)).append(",\"l\":").append(Json.quote(i.lang.code))
                    .append(",\"p\":").append(i.page).append(",\"n\":").append(i.pages).append(",\"k\":").append(i.percent)
                    .append(",\"o\":").append(i.opened);
            more(b, i);
            b.append('}');
        }
        dir.mkdirs();
        FileStore.save(list, b.append("]}").toString());
    }

    /** {@code "de":["…"],"en":["…"]}: the German words and the English ones. */
    private static void lists(StringBuilder b, List<? extends java.util.Collection<String>> words) {
        Lang[] langs = {Lang.DE, Lang.EN};
        for (int k = 0; k < langs.length; k++) {
            if (k > 0) b.append(',');
            b.append(Json.quote(langs[k].code)).append(":[");
            boolean first = true;
            for (String w : words.get(k)) {
                if (!first) b.append(',');
                first = false;
                b.append(Json.quote(w));
            }
            b.append(']');
        }
    }

    private void saveKnown() {
        StringBuilder b = new StringBuilder("{");
        lists(b, java.util.Arrays.asList(knownDe, knownEn));
        if (!notDe.isEmpty() || !notEn.isEmpty()) {
            lists(b.append(",\"not\":{"), java.util.Arrays.asList(notDe, notEn));
            b.append('}');
        }
        dir.mkdirs();
        FileStore.save(knownFile, b.append('}').toString());
    }
}
