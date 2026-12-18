package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cheat sheets: the grammar of a topic on one page — its tables with a few short tips, each sheet linked to the
 * full lessons. Read from {@code assets/cheatsheets.txt}. Pure Java.
 *
 * <pre>
 * === de-articles                 sheet id (unique; "de-" or "en-" = the language it is about)
 * level: A1–A2                    the levels it covers (shown as written)
 * title.fa: …   title.en: …   title.de: …
 * see: de-gender-articles, …      the full lessons (grammar lesson ids)
 * --- table                       a table: optional caption.fa / caption.en / caption.de lines first,
 *                                 then rows "a | b | c" (the first row is the header; "*key part*" marks allowed)
 * --- tip                         a short tip: fa: … / en: … / de: … (one line each)
 * </pre>
 * Tables and tips are shown in the order written. Lines starting with "#" are comments.
 */
final class CheatSheets {
    private CheatSheets() { }

    static final class Block {
        final boolean table;
        final Map<Lang, String> caption = new EnumMap<>(Lang.class), tip = new EnumMap<>(Lang.class);
        /** The table's rows (plain), and as written with their marks. */
        final List<String[]> rows = new ArrayList<>(), marked = new ArrayList<>();

        Block(boolean table) {
            this.table = table;
        }

        /** The caption or tip in {@code l}, else in English; "" when there is none. */
        String caption(Lang l) {
            return in(caption, l);
        }

        String tip(Lang l) {
            return in(tip, l);
        }

        private static String in(Map<Lang, String> m, Lang l) {
            String t = m.get(l);
            if (t == null) t = m.get(Lang.EN);
            return t == null ? "" : t;
        }
    }

    static final class Sheet {
        String id, level = "";
        Lang lang;
        final Map<Lang, String> title = new EnumMap<>(Lang.class);
        final List<String> see = new ArrayList<>();
        final List<Block> blocks = new ArrayList<>();

        String title(Lang l) {
            String t = title.get(l);
            return t != null ? t : title.get(Lang.EN);
        }

        int tables() {
            int n = 0;
            for (Block b : blocks) if (b.table) n++;
            return n;
        }
    }

    /** The sheets about {@code lang}, in the file's order. */
    static List<Sheet> of(List<Sheet> all, Lang lang) {
        List<Sheet> out = new ArrayList<>();
        for (Sheet s : all) if (s.lang == lang) out.add(s);
        return out;
    }

    static Sheet get(List<Sheet> all, String id) {
        for (Sheet s : all) if (s.id.equals(id)) return s;
        return null;
    }

    static List<Sheet> parse(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) lines.add(line);
        }
        return parse(lines);
    }

    static List<Sheet> parse(List<String> lines) {
        List<Sheet> out = new ArrayList<>();
        Sheet cur = null;
        Block block = null;
        for (String raw : lines) {
            String line = raw.replace("\r", "");
            String t = line.trim();
            if (line.startsWith("=== ")) {
                cur = new Sheet();
                cur.id = line.substring(4).trim();
                cur.lang = cur.id.startsWith("de-") ? Lang.DE : Lang.EN;
                out.add(cur);
                block = null;
                continue;
            }
            if (cur == null || t.isEmpty() || t.startsWith("#")) continue;
            if (line.startsWith("--- ")) {
                String kind = line.substring(4).trim();
                block = kind.equals("table") ? new Block(true) : kind.equals("tip") ? new Block(false) : null;
                if (block != null) cur.blocks.add(block);
                continue;
            }
            int colon = t.indexOf(':');
            String key = colon > 0 ? t.substring(0, colon).trim() : "";
            String value = colon > 0 ? t.substring(colon + 1).trim() : "";
            if (block == null) {
                switch (key) {
                    case "level": cur.level = value; break;
                    case "title.fa": cur.title.put(Lang.FA, value); break;
                    case "title.en": cur.title.put(Lang.EN, value); break;
                    case "title.de": cur.title.put(Lang.DE, value); break;
                    case "see":
                        for (String s : value.split(",")) if (!s.trim().isEmpty()) cur.see.add(s.trim());
                        break;
                    default: break;
                }
            } else if (block.table) {
                Lang cl = key.startsWith("caption.") && !t.contains("|") ? Lang.of(key.substring(8)) : null;
                if (cl != null) {
                    block.caption.put(cl, value);
                } else {
                    String[] c = t.split("\\|", -1);
                    for (int i = 0; i < c.length; i++) c[i] = c[i].trim();
                    block.marked.add(c.clone());
                    for (int i = 0; i < c.length; i++) c[i] = Grammar.stripMarks(c[i]);
                    block.rows.add(c);
                }
            } else {
                Lang tl = Lang.of(key);
                if (tl != null) block.tip.put(tl, value);
            }
        }
        return out;
    }

    /** What is wrong with the sheets (empty when all is well); {@code g} = the grammar, for the links (or null). */
    static List<String> check(List<Sheet> sheets, Grammar g) {
        List<String> p = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Sheet s : sheets) {
            if (!ids.add(s.id)) p.add(s.id + ": duplicate id");
            if (!s.id.startsWith("de-") && !s.id.startsWith("en-")) p.add(s.id + ": id must start with de- or en-");
            if (s.level.isEmpty()) p.add(s.id + ": no level");
            for (Lang e : Grammar.EXPLAIN) if (s.title.get(e) == null || s.title.get(e).isEmpty()) p.add(s.id + ": no title." + e.code);
            if (s.tables() == 0) p.add(s.id + ": no table");
            if (s.see.isEmpty()) p.add(s.id + ": no lesson linked");
            if (g != null) for (String l : s.see) {
                Grammar.Lesson lesson = g.get(l);
                if (lesson == null) p.add(s.id + ": unknown lesson " + l);
                else if (lesson.lang != s.lang) p.add(s.id + ": lesson of the other language " + l);
            }
            for (Block b : s.blocks) {
                if (b.table) {
                    if (b.rows.size() < 2) p.add(s.id + ": a table needs a header and a row");
                    int cols = b.rows.isEmpty() ? 0 : b.rows.get(0).length;
                    if (cols < 2) p.add(s.id + ": a table needs two columns");
                    for (String[] r : b.rows) if (r.length != cols) p.add(s.id + ": row of " + r.length + " cells, header " + cols + ": " + String.join(" | ", r));
                    for (String[] r : b.marked) for (String c : r) if (!Grammar.marksOk(c)) p.add(s.id + ": unpaired * in " + c);
                    if (!b.caption.isEmpty() && b.caption.size() != Grammar.EXPLAIN.length) p.add(s.id + ": a caption in every language");
                    for (String c : b.caption.values()) if (c.isEmpty()) p.add(s.id + ": empty caption");
                } else {
                    for (Lang e : Grammar.EXPLAIN) if (b.tip(e).isEmpty() || !b.tip.containsKey(e)) p.add(s.id + ": tip without " + e.code);
                    if (b.tip.containsKey(Lang.FA) && !b.tip.get(Lang.FA).matches(".*[\\u0600-\\u06FF].*")) p.add(s.id + ": Persian tip not Persian");
                }
            }
            if (s.blocks.isEmpty()) p.add(s.id + ": empty");
            if (!Arrays.asList(Lang.DE, Lang.EN).contains(s.lang)) p.add(s.id + ": language");
        }
        return p;
    }
}
