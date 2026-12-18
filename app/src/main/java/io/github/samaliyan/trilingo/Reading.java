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
        Matcher t = Pattern.compile("(?is)<title[^>]*>(.*?)</title>").matcher(html);
        if (t.find()) title = clean(t.group(1));
        Matcher og = Pattern.compile("(?is)<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"']([^\"']+)[\"']").matcher(html);
        if (og.find()) title = clean(og.group(1));
        String h = html.replaceAll("(?is)<(script|style|noscript|svg|nav|header|footer|aside|form|figure|button|select|iframe|template)\\b.*?</\\1\\s*>", " ")
                .replaceAll("(?s)<!--.*?-->", " ");
        // the article, when the page marks it
        Matcher a = Pattern.compile("(?is)<article\\b[^>]*>(.*)</article>").matcher(h);
        String body = a.find() ? a.group(1) : h;
        Matcher m = Pattern.compile("(?is)<(p|h1|h2|h3|li|blockquote)\\b[^>]*>(.*?)</\\1\\s*>").matcher(body);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String p = clean(m.group(2));
            if (p.isEmpty()) continue;
            // a list item or a short line (a menu, a button) is kept only when it reads as a sentence
            boolean sentence = p.split(" ").length >= 6 || m.group(1).toLowerCase(Locale.ROOT).startsWith("h") && p.split(" ").length >= 2;
            if (!sentence) continue;
            if (out.length() > 0) out.append("\n\n");
            out.append(p);
            if (out.length() > MAX_CHARS) break;
        }
        if (out.length() == 0) out.append(clean(body.replaceAll("(?i)<br\\s*/?>|</div>", "\n")));
        return new String[]{title, cut(out.toString())};
    }

    /** Tags taken out, entities decoded, white space tidied. */
    static String clean(String html) {
        String s = html.replaceAll("(?s)<[^>]*>", " ");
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
            byte[] page = files.get(resolve(dir, java.net.URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")));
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

    private static String utf8(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    /** Bytes of a page or a file as text: UTF-8, or the charset the page names (an older page in Latin-1). */
    static String decode(byte[] b) {
        int head = Math.min(b.length, 4096);
        String start = new String(b, 0, head, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        Matcher m = Pattern.compile("charset=[\"']?([a-z0-9_\\-]+)").matcher(start);
        if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF)
            return new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        if (m.find() && !m.group(1).startsWith("utf")) {
            try {
                return new String(b, java.nio.charset.Charset.forName(m.group(1)));
            } catch (RuntimeException e) {
                // an unknown name: UTF-8
            }
        }
        return new String(b, StandardCharsets.UTF_8);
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
                // a very long paragraph: split at sentence ends
                for (String sent : p.split("(?<=[.!?…])\\s+")) {
                    int k = count(sent);
                    if (words > 0 && words + k > PAGE_WORDS) {
                        out.add(page.toString());
                        page.setLength(0);
                        words = 0;
                    }
                    page.append(page.length() == 0 ? "" : words == 0 ? "" : " ").append(sent);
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
        if (Text.hasPersian(text)) return Lang.FA;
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
