package io.github.samaliyan.trilingo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The reader's text work (see {@link ReaderActivity}), pure Java: the readable text of a web page or an EPUB
 * book, the words of a text with how well each is known, and the share of the text the reader knows.
 *
 * As in LingQ and Readlang: every word is new (blue), learning (saved, yellow) or known (plain); the share of
 * known words says whether a text suits the reader (about 95% is comfortable reading, under 85% is hard).
 */
final class Reading {
    private Reading() {}

    /** The longest text kept (a whole book is cut here): the reader works on it in memory. */
    static final int MAX_CHARS = 400_000;
    /** Words on one page of the reader. */
    static final int PAGE_WORDS = 350;

    // ------------------------------------------------------------------ web pages

    /** A page's title and readable text: the article's paragraphs, without menus, scripts and footers. */
    static String[] fromHtml(String html) {
        if (html == null) return new String[]{"", ""};
        String title = "";
        title = clean(titleOf(html));
        Matcher og = Pattern.compile("(?is)<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"']([^\"']+)[\"']").matcher(html);
        if (og.find()) title = clean(og.group(1));
        // two passes over the tags, each straight through (no backtracking regex: a page with unclosed <p>,
        // <li> or <form> stays fast): first where each skipped part ends, then the text
        String low = lower(html);
        Map<Integer, Integer> skip = skipped(html, low);
        StringBuilder all = new StringBuilder();
        List<StringBuilder> articles = new ArrayList<>();
        StringBuilder article = null;
        int articleDepth = 0;
        StringBuilder rest = new StringBuilder();     // the text outside the skipped parts, when there are no paragraphs
        Matcher tag = TAG.matcher(html);
        String block = null;
        StringBuilder blockText = new StringBuilder();
        int blockStart = 0, pos = 0;
        while (pos < html.length() && tag.find(pos)) {
            int ts = tag.start();
            if (tag.group(1) != null) {                  // a comment
                if (rest.length() < MAX_CHARS) rest.append(html, pos, ts);
                int e = html.indexOf("-->", tag.end());
                pos = e < 0 ? html.length() : e + 3;
                continue;
            }
            boolean close = !tag.group(2).isEmpty();
            String name = tag.group(3).toLowerCase(Locale.ROOT);
            if (rest.length() < MAX_CHARS) rest.append(html, pos, ts).append(name.equals("br") || name.equals("div") || name.equals("p") ? "\n" : " ");
            pos = tag.end();
            Integer end = close ? null : skip.get(ts);
            if (end != null) {
                // skipped (a button inside a sentence is cut out of it; the sentence goes on)
                if (block != null) {
                    blockText.append(html, blockStart, ts).append(' ');
                    blockStart = end;
                }
                pos = end;
                continue;
            }
            boolean ends = BLOCKS.contains(name) && !close || name.equals(block) && close
                    || block != null && (block.equals("li") || block.equals("blockquote")
                        ? close && LIST_ENDS.contains(name) : BREAKS.contains(name));
            if (block != null && ends) {
                String para = paragraph(block, blockText.append(html, blockStart, ts).toString());
                blockText.setLength(0);
                if (para != null) {
                    add(all, para);
                    if (article != null) add(article, para);
                }
                block = null;
                if (all.length() > MAX_CHARS) break;
            }
            if (name.equals("article")) {
                if (!close && articleDepth++ == 0) articles.add(article = new StringBuilder());
                else if (close && articleDepth > 0 && --articleDepth == 0) article = null;
            }
            if (!close && BLOCKS.contains(name)) {
                block = name;
                blockStart = pos;
            }
        }
        if (block != null && all.length() <= MAX_CHARS) {
            String para = paragraph(block, blockText.append(html, blockStart, Math.min(html.length(), blockStart + MAX_CHARS)).toString());
            if (para != null) {
                add(all, para);
                if (article != null) add(article, para);
            }
        }
        if (pos < html.length() && rest.length() < MAX_CHARS) rest.append(html, pos, Math.min(html.length(), pos + MAX_CHARS));
        // the page's article, when it marks one that holds most of its text (not a teaser or a comment)
        StringBuilder out = all;
        for (StringBuilder a : articles) if (a.length() * 2 >= all.length() && (out == all || a.length() > out.length())) out = a;
        if (out.length() == 0) out.append(clean(rest.toString()));
        return new String[]{title, cut(out.toString())};
    }

    /**
     * What is between the first title tag and its end, found by plain search: a pattern looking for the end
     * from every "title" of a page that never closes one takes minutes on a big page.
     */
    static String titleOf(String html) {
        Matcher t = Pattern.compile("(?i)<title\\b[^<>]{0,300}>").matcher(html);
        if (!t.find()) return "";
        int from = t.end(), limit = Math.min(html.length(), from + 600);
        int end = html.substring(from, limit).toLowerCase(java.util.Locale.ROOT).indexOf("</title");
        return end < 0 ? "" : html.substring(from, from + end);
    }

    // [^<>]: a "<a " never closed stops at the next tag (not searched for to the page's end again and again)
    private static final Pattern TAG = Pattern.compile("<(!--)|<(/?)([a-zA-Z][a-zA-Z0-9]{0,30}+)[^<>]*+>");
    private static final java.util.Set<String> SKIP = new java.util.HashSet<>(java.util.Arrays.asList("script", "style",
            "noscript", "svg", "nav", "header", "footer", "aside", "form", "figure", "button", "select", "iframe", "template"));
    /** Their content is not HTML: it ends at their own end tag only. */
    private static final java.util.Set<String> RAW = new java.util.HashSet<>(java.util.Arrays.asList("script", "style", "template"));
    /** The tags whose text is a paragraph. */
    private static final java.util.Set<String> BLOCKS = new java.util.HashSet<>(java.util.Arrays.asList("p", "h1", "h2", "h3", "li", "blockquote"));
    /** Tags that end a paragraph or a heading (its end tag may be left out, as browsers do). */
    private static final java.util.Set<String> BREAKS = new java.util.HashSet<>(java.util.Arrays.asList("div", "ul", "ol",
            "table", "tr", "td", "section", "article", "main", "h4", "h5", "h6", "dl", "dt", "dd", "pre", "hr", "body", "html"));
    /** End tags that end a list item or a quotation (a <div> inside one does not). */
    private static final java.util.Set<String> LIST_ENDS = new java.util.HashSet<>(java.util.Arrays.asList("ul", "ol",
            "table", "body", "html", "article", "main", "section"));

    /**
     * The parts to skip (menus, scripts, forms…): where each starts → where it ends. One pass with a stack for
     * each kind: an element closed is skipped whole; one never closed is not skipped (it hides nothing).
     */
    private static Map<Integer, Integer> skipped(String html, String low) {
        Map<Integer, Integer> out = new HashMap<>();
        Map<String, java.util.ArrayDeque<Integer>> open = new HashMap<>();
        java.util.Set<String> noClose = new java.util.HashSet<>();
        Matcher tag = TAG.matcher(html);
        int pos = 0;
        while (pos < html.length() && tag.find(pos)) {
            pos = tag.end();
            if (tag.group(1) != null) {
                int e = html.indexOf("-->", pos);
                pos = e < 0 ? html.length() : e + 3;
                continue;
            }
            String name = tag.group(3).toLowerCase(Locale.ROOT);
            if (!SKIP.contains(name)) continue;
            boolean close = !tag.group(2).isEmpty();
            if (RAW.contains(name)) {
                if (close || noClose.contains(name)) continue;
                int e = low.indexOf("</" + name, pos);
                if (e < 0) {
                    noClose.add(name);          // never closed: its text is read as text (and not looked for again)
                    continue;
                }
                int gt = low.indexOf('>', e);
                int end = gt < 0 ? html.length() : gt + 1;
                out.put(tag.start(), end);
                pos = end;
                continue;
            }
            java.util.ArrayDeque<Integer> st = open.computeIfAbsent(name, k -> new java.util.ArrayDeque<>());
            if (!close) st.push(tag.start());
            else if (!st.isEmpty()) out.put(st.pop(), tag.end());
        }
        return out;
    }

    /** A block's text, when it reads as a sentence (a menu item or a button does not); null when not. */
    private static String paragraph(String name, String html) {
        String p = clean(html);
        if (p.isEmpty()) return null;
        int words = p.split(" ").length;
        boolean sentence = words >= 6 || name.startsWith("h") && words >= 2;
        return sentence ? p : null;
    }

    private static void add(StringBuilder out, String para) {
        if (out.length() > 0) out.append("\n\n");
        out.append(para);
    }

    /** Small letters, one char for one (so places in it are places in the page). */
    private static String lower(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) c[i] = Character.toLowerCase(c[i]);
        return new String(c);
    }


    /** A block's text, kept when it reads as a sentence (a menu item or a button does not). */
    private static void paragraph(StringBuilder out, String name, String html) {
        String p = clean(html);
        if (p.isEmpty()) return;
        int words = p.split(" ").length;
        boolean sentence = words >= 6 || name.startsWith("h") && words >= 2;
        if (!sentence) return;
        if (out.length() > 0) out.append("\n\n");
        out.append(p);
    }


    /** Tags taken out, entities decoded, white space tidied. */
    static String clean(String html) {
        String s = html.replaceAll("(?s)<!--.*?(-->|$)", " ").replaceAll("<[^<>]*+>", " ");
        s = entities(s);
        return s.replaceAll("[\\t\\x0B\\f\\r ]+", " ").replaceAll(" *\\n *", "\n").replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static final Map<String, String> NAMED = new HashMap<>();
    static {
        String[] e = {"amp", "&", "lt", "<", "gt", ">", "quot", "\"", "apos", "'", "nbsp", " ", "ndash", "–", "mdash", "—",
                "hellip", "…", "laquo", "«", "raquo", "»", "bdquo", "„", "ldquo", "“", "rdquo", "”", "lsquo", "‘", "rsquo", "’",
                "auml", "ä", "ouml", "ö", "uuml", "ü", "Auml", "Ä", "Ouml", "Ö", "Uuml", "Ü", "szlig", "ß", "eacute", "é",
                "shy", "", "zwnj", "\u200c", "euro", "€"};
        for (int i = 0; i < e.length; i += 2) NAMED.put(e[i], e[i + 1]);
    }

    static String entities(String s) {
        Matcher m = Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);").matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String g = m.group(1), r;
            try {
                if (g.startsWith("#x")) r = new String(Character.toChars(Integer.parseInt(g.substring(2), 16)));
                else if (g.startsWith("#")) r = new String(Character.toChars(Integer.parseInt(g.substring(1))));
                else r = NAMED.getOrDefault(g, m.group());
            } catch (IllegalArgumentException e) {
                r = m.group();
            }
            m.appendReplacement(b, Matcher.quoteReplacement(r));
        }
        m.appendTail(b);
        return b.toString();
    }

    private static String cut(String s) {
        if (s.length() <= MAX_CHARS) return s;
        int end = s.lastIndexOf("\n\n", MAX_CHARS);
        return s.substring(0, end > MAX_CHARS / 2 ? end : MAX_CHARS);
    }

    // ------------------------------------------------------------------ EPUB

    /** An EPUB book's title and text, its chapters in reading order (the spine). */
    static String[] fromEpub(InputStream in) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        long total = 0;
        try (ZipInputStream z = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String n = e.getName();
                String low = n.toLowerCase(Locale.ROOT);
                if (!(low.endsWith(".xml") || low.endsWith(".opf") || low.endsWith(".html") || low.endsWith(".xhtml") || low.endsWith(".htm"))) continue;
                byte[] b = readAll(z, 8 << 20);
                total += b.length;
                if (total > 60L << 20) throw new IOException("book too large");
                files.put(n, b);
            }
        }
        byte[] container = files.get("META-INF/container.xml");
        if (container == null) throw new IOException("not an EPUB");
        Matcher r = Pattern.compile("full-path=\"([^\"]+)\"").matcher(utf8(container));
        if (!r.find()) throw new IOException("no package");
        String opfPath = r.group(1);
        byte[] opfBytes = files.get(opfPath);
        if (opfBytes == null) throw new IOException("no package");
        String opf = utf8(opfBytes);
        String dir = opfPath.contains("/") ? opfPath.substring(0, opfPath.lastIndexOf('/') + 1) : "";
        String title = "";
        Matcher tm = Pattern.compile("(?is)<dc:title[^>]*>(.*?)</dc:title>").matcher(opf);
        if (tm.find()) title = clean(tm.group(1));
        Map<String, String> manifest = new HashMap<>();
        Matcher im = Pattern.compile("(?is)<item\\b[^>]*>").matcher(opf);
        while (im.find()) {
            String tag = im.group();
            String id = attr(tag, "id"), href = attr(tag, "href");
            if (id != null && href != null) manifest.put(id, href);
        }
        StringBuilder out = new StringBuilder();
        Matcher sm = Pattern.compile("(?is)<itemref\\b[^>]*idref=\"([^\"]+)\"").matcher(opf);
        while (sm.find() && out.length() < MAX_CHARS) {
            String href = manifest.get(sm.group(1));
            if (href == null) continue;
            String name = href;
            try {
                name = java.net.URLDecoder.decode(href.replace("+", "%2B"), "UTF-8");
            } catch (IllegalArgumentException e) {
                // a bare % in the name ("100%.xhtml"): the name as written
            }
            byte[] page = files.get(resolve(dir, name));
            if (page == null) continue;
            String text = fromHtml(utf8(page))[1];
            if (text.isEmpty()) continue;
            if (out.length() > 0) out.append("\n\n");
            out.append(text);
        }
        if (out.length() == 0) throw new IOException("no text");
        return new String[]{title, cut(out.toString())};
    }

    private static String attr(String tag, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"([^\"]*)\"").matcher(tag);
        return m.find() ? m.group(1) : null;
    }

    /** "OEBPS/" + "../Text/ch1.xhtml" → "Text/ch1.xhtml". */
    static String resolve(String dir, String href) {
        String h = href.contains("#") ? href.substring(0, href.indexOf('#')) : href;
        List<String> parts = new ArrayList<>();
        for (String p : (dir + h).split("/")) {
            if (p.isEmpty() || p.equals(".")) continue;
            if (p.equals("..")) {
                if (!parts.isEmpty()) parts.remove(parts.size() - 1);
            } else parts.add(p);
        }
        return String.join("/", parts);
    }

    static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            b.write(buf, 0, n);
            if (b.size() > max) throw new IOException("too large");
        }
        return b.toByteArray();
    }

    /** At most {@code max} bytes of a stream (a longer book is cut: the reader keeps its start only). */
    static byte[] readUpTo(InputStream in, int max) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while (b.size() < max && (n = in.read(buf, 0, Math.min(buf.length, max - b.size()))) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    private static String utf8(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    /** Bytes of a page or a file as text: UTF-8, or the charset the page names (an older page in Latin-1). */
    static String decode(byte[] b) {
        return decode(b, null);
    }

    /**
     * As {@link #decode(byte[])} for a page from the web, whose server may name its charset only in the
     * Content-Type header ({@code contentType}; null: none): a byte order mark first, then the header, then the
     * page's own {@code <meta>}, else UTF-8 (the order browsers use). Without the header a page in
     * windows-1252 with no {@code <meta>} showed ü and ß as broken signs.
     */
    /**
     * The charset a browser really uses for a name: latin1 and ascii labels mean windows-1252 (the WHATWG
     * Encoding standard), so – ’ “ ” € of such pages are not lost as control signs.
     */
    static String browserCharset(String name) {
        if (name == null) return null;
        switch (name.toLowerCase(Locale.ROOT)) {
            case "iso-8859-1": case "iso8859-1": case "latin1": case "l1": case "us-ascii": case "ascii":
            case "iso_8859-1": case "cp819": case "ibm819":
                return "windows-1252";
            default:
                return name;
        }
    }

    static String decode(byte[] b, String contentType) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF)
            return new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        String named = browserCharset(charset(contentType));
        if (named != null) {
            try {
                return new String(b, java.nio.charset.Charset.forName(named));
            } catch (RuntimeException e) {
                // a name Java does not know: the page's own, else UTF-8
            }
        }
        int head = Math.min(b.length, 4096);
        String start = new String(b, 0, head, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        Matcher m = Pattern.compile("charset=[\"']?([a-z0-9_\\-]+)").matcher(start);
        if (m.find() && !m.group(1).startsWith("utf")) {
            try {
                return new String(b, java.nio.charset.Charset.forName(browserCharset(m.group(1))));
            } catch (RuntimeException e) {
                // an unknown name: UTF-8
            }
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    private static final Pattern HEADER_CHARSET = Pattern.compile("(?i);\\s*charset\\s*=\\s*[\"']?([^\"';\\s]+)");

    /** The charset a Content-Type header names ("text/html; charset=windows-1252"), lower case; null: none. */
    static String charset(String contentType) {
        if (contentType == null) return null;
        Matcher m = HEADER_CHARSET.matcher(contentType);
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : null;
    }

    /** Lines of a block read from a picture, as one paragraph: a word cut at a line's end (Ver-/kehr) joined. */
    static String joinLines(List<String> lines) {
        StringBuilder b = new StringBuilder();
        for (String raw : lines) {
            String l = raw.trim();
            if (l.isEmpty()) continue;
            if (b.length() > 0) {
                char last = b.charAt(b.length() - 1);
                if ((last == '-' || last == '\u00AD') && b.length() > 1 && Character.isLetter(b.charAt(b.length() - 2))
                        && Character.isLowerCase(l.charAt(0))) b.setLength(b.length() - 1);
                else b.append(' ');
            }
            b.append(l);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ words

    static final Pattern WORD = Pattern.compile("[\\p{L}]+(?:['’\\-][\\p{L}]+)*");

    /** How well a word is known. */
    enum Status { NEW, LEARNING, KNOWN, NAME }

    /** The key a word is known under: lower case, curly apostrophe made straight. */
    static String key(String w) {
        return w.toLowerCase(Locale.ROOT).replace('’', '\'');
    }

    /** A text's words: each word's place, and how many of them are known. */
    static final class Stats {
        int words, known, learning, fresh, names;
        /** Different new words. */
        int newWords;

        /** Share of the text's words (not names) that are known or being learned, 0–100. */
        int percent() {
            int counted = words - names;
            return counted <= 0 ? 100 : Math.round(100f * (known + learning) / counted);
        }
    }

    /** Counts a text's words by {@code status} (asked once for each different word). */
    static Stats stats(String text, java.util.function.Function<String, Status> status) {
        Stats s = new Stats();
        Map<String, Status> seen = new HashMap<>();
        java.util.Set<String> newKeys = new java.util.HashSet<>();
        Matcher m = WORD.matcher(text);
        while (m.find()) {
            String w = m.group();
            Status st = seen.get(w);
            if (st == null) {
                st = status.apply(w);
                seen.put(w, st);
                if (st == Status.NEW) newKeys.add(key(w));
            }
            s.words++;
            switch (st) {
                case KNOWN: s.known++; break;
                case LEARNING: s.learning++; break;
                case NAME: s.names++; break;
                default: s.fresh++;
            }
        }
        s.newWords = newKeys.size();
        return s;
    }

    /**
     * A page cut into pieces of at most {@code max} characters for reading aloud, at sentence ends where it
     * can (the speech engine takes about 4000 characters at a time: a longer page was cut off unheard).
     */
    static List<String> speechChunks(String text, int max) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        StringBuilder cur = new StringBuilder();
        Matcher m = Pattern.compile("[^.!?…\\n]+[.!?…]*[\\s\\n]*|[.!?…\\n]+[\\s\\n]*").matcher(text);
        while (m.find()) {
            String sent = m.group();
            while (sent.length() > max) {               // one sentence longer than a piece: cut at a space
                int cut = sent.lastIndexOf(' ', max);
                if (cut <= 0) cut = max;
                if (cur.length() > 0) {
                    addChunk(out, cur.toString());
                    cur.setLength(0);
                }
                addChunk(out, sent.substring(0, cut));
                sent = sent.substring(cut);
            }
            if (cur.length() + sent.length() > max) {
                addChunk(out, cur.toString());
                cur.setLength(0);
            }
            cur.append(sent);
        }
        addChunk(out, cur.toString());
        return out;
    }

    private static void addChunk(List<String> out, String s) {
        String t = s.trim();
        if (!t.isEmpty()) out.add(t);
    }

    /** The text cut into pages of about {@link #PAGE_WORDS} words, at paragraph (or sentence) ends. */
    static List<String> pages(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        int words = 0;
        for (String para : text.split("\\n\\s*\\n")) {
            String p = para.trim();
            if (p.isEmpty()) continue;
            int n = count(p);
            if (n > PAGE_WORDS * 3 / 2) {
                // a very long paragraph: split at sentence ends (starting a paragraph of its own)
                boolean first = true;
                for (String sent : pieces(p)) {
                    int k = count(sent);
                    if (words > 0 && words + k > PAGE_WORDS) {
                        out.add(page.toString());
                        page.setLength(0);
                        words = 0;
                    }
                    // a piece cut at a line's end keeps its line
                    boolean line = sent.startsWith("\n");
                    if (line) sent = sent.substring(1);
                    page.append(page.length() == 0 ? "" : first ? "\n\n" : line ? "\n" : " ").append(sent);
                    first = false;
                    words += k;
                }
                continue;
            }
            if (words > 0 && words + n > PAGE_WORDS) {
                out.add(page.toString());
                page.setLength(0);
                words = 0;
            }
            if (page.length() > 0) page.append("\n\n");
            page.append(p);
            words += n;
        }
        if (page.length() > 0) out.add(page.toString());
        return out;
    }

    /**
     * A long paragraph in pieces for the pages: its sentences; a "sentence" longer than a page (a word list,
     * a table, a text without full stops) at its line ends, and then every page's worth of words. No page can
     * hold a whole book. A piece cut at a line's end begins with a line break.
     */
    static List<String> pieces(String para) {
        List<String> out = new ArrayList<>();
        for (String sent : para.split("(?<=[.!?…])\\s+")) {
            if (count(sent) <= PAGE_WORDS) {
                out.add(sent);
                continue;
            }
            for (String line : sent.split("\\s*\\n\\s*")) {
                if (count(line) <= PAGE_WORDS) {
                    if (!line.isEmpty()) out.add("\n" + line);
                    continue;
                }
                StringBuilder b = new StringBuilder();
                int n = 0;
                for (String w : line.split("\\s+")) {
                    if (w.isEmpty()) continue;
                    if (b.length() > 0) b.append(' ');
                    b.append(w);
                    if (++n >= PAGE_WORDS) {
                        out.add("\n" + b);
                        b.setLength(0);
                        n = 0;
                    }
                }
                if (b.length() > 0) out.add("\n" + b);
            }
        }
        return out;
    }

    static int count(String s) {
        int n = 0;
        Matcher m = WORD.matcher(s);
        while (m.find()) n++;
        return n;
    }

    /** The sentence around a place in a text (for a word saved from it). */
    static String sentenceAt(String text, int at) {
        if (at < 0 || at >= text.length()) return "";
        int start = at, end = at;
        while (start > 0 && ".!?…\n".indexOf(text.charAt(start - 1)) < 0) start--;
        while (end < text.length() && ".!?…\n".indexOf(text.charAt(end)) < 0) end++;
        if (end < text.length() && text.charAt(end) != '\n') end++;
        String s = text.substring(start, end).trim();
        return s.length() > 300 ? "" : s;
    }

    /** The text's language: German or English, by which word list knows more of its words (null: neither). */
    static Lang language(String text, java.util.function.Predicate<String> german, java.util.function.Predicate<String> english) {
        // Persian only when most letters are Persian: one Persian word (a name, a quote) in an English or
        // German article does not turn the whole text away
        int persian = 0, latin = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF) persian++;
            else if (Character.isLetter(c)) latin++;
        }
        if (persian > latin) return Lang.FA;
        int de = 0, en = 0, n = 0;
        Matcher m = WORD.matcher(text);
        while (m.find() && n < 400) {
            String w = key(m.group());
            if (w.length() < 2) continue;
            n++;
            if (german.test(w)) de++;
            if (english.test(w)) en++;
        }
        if (n == 0 || Math.max(de, en) < n / 4) return null;
        return de >= en ? Lang.DE : Lang.EN;
    }
}
