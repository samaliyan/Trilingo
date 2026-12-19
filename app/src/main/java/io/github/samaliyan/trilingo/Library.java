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
 */
final class Library {
    static final int MAX_TEXTS = 30;

    /** One text in the reader. */
    static final class Item {
        String id, title, source;
        Lang lang;
        int page, pages, percent = -1;
        long opened;
    }

    private final File dir, list, knownFile;
    private final List<Item> items = new ArrayList<>();
    private final Set<String> knownDe = new HashSet<>(), knownEn = new HashSet<>();

    Library(File dir) {
        this.dir = dir;
        this.list = new File(dir, "library.json");
        this.knownFile = new File(dir, "known.json");
        load();
    }

    private Set<String> known(Lang l) {
        return l == Lang.EN ? knownEn : knownDe;
    }

    synchronized boolean isKnown(Lang l, String word) {
        return known(l).contains(Reading.key(word));
    }

    synchronized void setKnown(Lang l, String word, boolean on) {
        String k = Reading.key(word);
        if (on ? known(l).add(k) : known(l).remove(k)) saveKnown();
    }

    /** Many at once ("I know all the blue words on this page"). */
    synchronized void addKnown(Lang l, java.util.Collection<String> words) {
        boolean changed = false;
        for (String w : words) changed |= known(l).add(Reading.key(w));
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
     * Keeps a new text and returns its entry, or null when it could not be written. When there are too many, a
     * text never read goes first (the oldest of them), else the oldest: texts sent by other apps cannot push
     * out the ones being read.
     */
    synchronized Item add(String title, String source, Lang lang, String text, long now) {
        Item i = new Item();
        i.id = Long.toString(now, 36) + Integer.toString((int) (Math.random() * 1296), 36);
        i.title = title == null || title.trim().isEmpty() ? firstWords(text) : title.trim();
        i.source = source == null ? "" : source;
        i.lang = lang;
        i.opened = now;
        dir.mkdirs();
        if (!FileStore.write(textFile(i.id), text)) return null;
        items.add(0, i);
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
        }
        saveList();
        return i;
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
                    .append(",\"o\":").append(i.opened).append('}');
        }
        dir.mkdirs();
        FileStore.save(list, b.append("]}").toString());
    }

    private void saveKnown() {
        StringBuilder b = new StringBuilder("{");
        boolean first = true;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            if (!first) b.append(',');
            first = false;
            b.append(Json.quote(l.code)).append(":[");
            boolean f2 = true;
            for (String w : known(l)) {
                if (!f2) b.append(',');
                f2 = false;
                b.append(Json.quote(w));
            }
            b.append(']');
        }
        dir.mkdirs();
        FileStore.save(knownFile, b.append('}').toString());
    }
}
