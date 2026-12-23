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

    private static final Pattern OG_TITLE = Pattern.compile("(?i)<meta\\b[^<>]{0,500}property=[\"']og:title[\"'][^<>]{0,1000}>");

    /** A page's title and readable text ({@link PageText}): the article's paragraphs, without menus, scripts and footers. */
    static String[] fromHtml(String html) {
        if (html == null) return new String[]{"", ""};
        String title = clean(titleOf(html));
        Matcher og = OG_TITLE.matcher(html);
        if (og.find()) {
            String t = attr(og.group(), "content");
            if (t != null && !clean(t).isEmpty()) title = clean(t);
        }
        return new String[]{title, composed(PageText.of(html, false))};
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

    /** A title: tags taken out, entities decoded, white space tidied. */
    static String clean(String html) {
        return tidy(entities(html.replaceAll("(?s)<!--.*?(-->|$)", " ").replaceAll("<[^<>]*+>", " "))).replaceAll("\\s+", " ").trim();
    }

    private static final Map<String, String> NAMED = new HashMap<>();
    static {
        // the signs 160 to 255 in their order, then those beyond
        String[] latin = ("nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 sup3 acute micro para "
                + "middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc Atilde Auml Aring AElig Ccedil Egrave Eacute Ecirc "
                + "Euml Igrave Iacute Icirc Iuml ETH Ntilde Ograve Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig "
                + "agrave aacute acirc atilde auml aring aelig ccedil egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde ograve oacute ocirc "
                + "otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml").split(" ");
        for (int i = 0; i < latin.length; i++) NAMED.put(latin[i], String.valueOf((char) (160 + i)));
        String[] e = {"amp", "&", "lt", "<", "gt", ">", "quot", "\"", "apos", "'", "ndash", "–", "mdash", "—", "hellip", "…",
                "bdquo", "„", "ldquo", "“", "rdquo", "”", "sbquo", "‚", "lsquo", "‘", "rsquo", "’", "lsaquo", "‹", "rsaquo", "›",
                "euro", "€", "bull", "•", "trade", "™", "permil", "‰", "dagger", "†", "Dagger", "‡", "minus", "−", "prime", "′",
                "larr", "←", "rarr", "→", "uarr", "↑", "darr", "↓", "ne", "≠", "le", "≤", "ge", "≥", "asymp", "≈", "infin", "∞",
                "OElig", "Œ", "oelig", "œ", "Scaron", "Š", "scaron", "š", "Zcaron", "Ž", "zcaron", "ž", "Yuml", "Ÿ",
                "ensp", " ", "emsp", " ", "thinsp", " ", "hairsp", " ", "numsp", " ", "NewLine", " ", "Tab", " ",
                "zwnj", "\u200c", "zwj", "\u200d", "lrm", "", "rlm", "", "ZeroWidthSpace", "",
                "colon", ":", "comma", ",", "period", ".", "excl", "!", "quest", "?", "lpar", "(", "rpar", ")", "sol", "/", "commat", "@", "percnt", "%"};
        for (int i = 0; i < e.length; i += 2) NAMED.put(e[i], e[i + 1]);
        NAMED.put("nbsp", " ");
        NAMED.put("shy", "");
    }
    /** What &#128; to &#159; mean in pages made on Windows (browsers read them so): &#150; is –. */
    private static final String WINDOWS = "€\u0081‚ƒ„…†‡ˆ‰Š‹Œ\u008DŽ\u008F\u0090‘’“”•–—˜™š›œ\u009DžŸ";

    /** The sign an entity stands for ("auml", "#228", "#xE4"), null when there is none of that name. */
    static String entity(String name) {
        if (!name.startsWith("#")) return NAMED.get(name);
        try {
            int c = name.startsWith("#x") || name.startsWith("#X") ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
            if (c >= 128 && c < 160) return WINDOWS.substring(c - 128, c - 127);
            return c == 0 ? null : new String(Character.toChars(c));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static final Pattern ENTITY = Pattern.compile("&(#[xX][0-9a-fA-F]{1,8}|#[0-9]{1,8}|[a-zA-Z][a-zA-Z0-9]{0,30});");

    static String entities(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher m = ENTITY.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String r = entity(m.group(1));
            m.appendReplacement(b, Matcher.quoteReplacement(r == null ? m.group() : r));
        }
        m.appendTail(b);
        return b.toString();
    }

    // ------------------------------------------------------------------ a text as it came

    /** A text pasted, shared or read from a text file, ready to read: {@link #tidy}, its hard line breaks joined ({@link #unwrap}). */
    static String plain(String text) {
        return unwrap(tidy(text));
    }

    /**
     * One kind of line break, no marks nobody sees ("Bundes|regierung" with a soft hyphen is one word, not two), plain
     * spaces, and ü as one letter (a text from a Mac may have u and two dots, which split "Tür" into "Tu" and "r").
     */
    static String tidy(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r') {
                if (i + 1 < s.length() && s.charAt(i + 1) == '\n') continue;
                c = '\n';
            } else if (c == '\u2028' || c == '\u0085' || c == '\u000B') c = '\n';
            if (c == '\u2029' || c == '\f') {
                b.append("\n\n");
                continue;
            }
            if (c == '\u00AD') {
                // a word cut at the end of a line by a soft hyphen goes on in the next one
                int k = i + 1;
                while (k < s.length() && (s.charAt(k) == ' ' || s.charAt(k) == '\r')) k++;
                if (k + 1 < s.length() && s.charAt(k) == '\n' && Character.isLowerCase(s.charAt(k + 1))) i = k;
                continue;
            }
            if (c != '\n' && c != '\t' && c < ' ' || Text.unseen(c)) continue;
            if (Character.isSpaceChar(c)) c = ' ';
            if (c == '\n') while (b.length() > 0 && (b.charAt(b.length() - 1) == ' ' || b.charAt(b.length() - 1) == '\t')) b.setLength(b.length() - 1);
            b.append(c);
        }
        return composed(b.toString()).trim();
    }

    /** ü as one letter, not u with a mark after it. */
    private static String composed(String s) {
        return java.text.Normalizer.isNormalized(s, java.text.Normalizer.Form.NFC) ? s : java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC);
    }

    /** A line of a chat or a play: "Tom: …", "[12.05.26, 10:31] …", "10:31 - …". */
    private static final Pattern SPOKEN = Pattern.compile("(\\[\\d|\\d{1,2}[.:/]\\d{1,2}.{0,20} - |\\p{Lu}[\\p{L}. ]{0,24}:\\s).*");
    private static final Pattern POINT = Pattern.compile("([-–—•*·▪◦‣+]|\\(?\\d{1,3}[.)]|[a-z]\\))\\s+\\S.*");

    /** What stands between a word and its meaning in a list of words. */
    private static final Pattern DIVIDER = Pattern.compile("\t| [-–—=:|/→] |[;=|→]|: |->");

    /** A line that ends with one of these was cut there; nobody ends a line of a poem or a list with "the" or "in der". */
    private static final java.util.Set<String> HANGING = new java.util.HashSet<>(java.util.Arrays.asList(("der die das den dem des ein eine einen einem einer eines und oder "
            + "aber dass zu zum zur in im ins am an auf aus bei beim mit nach von vom vor für um über unter durch gegen ohne bis als wie wenn weil ob kein keine keinen mein meine "
            + "meinen dein deine sein seine seinen ihr ihre ihren unser unsere sehr nicht diese dieser dieses jeden jede the a an and or but of to at for with from by as that this "
            + "these those which who his her their my your our its if when because into than not very is are was were has have").split(" ")));

    /**
     * The hard line breaks of an e-mail (after 72 letters) or of a text copied from a PDF are joined: each line was
     * read, translated and saved as a sentence of its own. A line is joined with the next one when the next word had no
     * room in it. That must be so for nearly all lines of a paragraph, and they must not end where a sentence or a part of it
     * ends: the lines of a poem, a list of words, a chat, a recipe, an address or "Mit freundlichen Grüßen" stay.
     */
    static String unwrap(String text) {
        String[] l = text.split("\n", -1);
        int n = l.length, spoken = 0, full = 0, hyphens = 0;
        int[] len = new int[n];
        boolean[] pair = new boolean[n];                     // line i and the next one stand together, the next one begins no point of a list
        List<Integer> wide = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            len[i] = l[i].trim().length();
            if (len[i] == 0) continue;
            full++;
            if (SPOKEN.matcher(l[i].trim()).matches()) spoken++;
        }
        if (spoken >= 2 && spoken * 5 >= full) return text;
        for (int i = 0; i + 1 < n; i++) {
            pair[i] = len[i] > 0 && len[i + 1] > 0 && !point(l[i].trim(), l[i + 1].trim(), true);
            if (pair[i] && len[i] >= 25) wide.add(len[i]);
        }
        if (wide.isEmpty()) return text;
        // how wide the lines are: nineteen of twenty are not longer
        java.util.Collections.sort(wide);
        int width = wide.get(wide.size() < 20 ? wide.size() - 1 : wide.size() * 19 / 20);
        boolean narrow = width < 45;                         // the lines of most poems and lists
        boolean[] fits = new boolean[n], unsure = new boolean[n], list = new boolean[n];
        int tight = 0, small = 0, stopped = 0, hanging = 0, exact = 0, fit = 0, all = 0;
        for (int a = 0; a < n; ) {
            int e = a;
            while (e < n && len[e] > 0) e++;
            if (e - a > 1) {
                int[] c = paragraph(l, pair, a, e, width, narrow);
                boolean ok = c != null && c.length > 0;
                if (c != null && c.length == 0) java.util.Arrays.fill(list, a, e, true);     // "studieren | hat studiert | ohne ge-"
                else for (int i = a; i + 1 < e; i++) if (pair[i] && hyphen(l[i].trim(), l[i + 1].trim())) hyphens++;
                for (int i = a; i < e; i++) if (len[i] * 3 >= width * 2) {
                    all += e - a;                        // (an address, a list of short points say nothing)
                    break;
                }
                if (ok) fit += e - a;
                if (ok && c[3] == 0 && c[4] < c[0]) java.util.Arrays.fill(unsure, a, e, c[0] < 5);
                else if (ok) {
                    java.util.Arrays.fill(fits, a, e, true);
                    tight += c[0];
                    small += c[1];
                    stopped += c[2];
                    hanging += c[3];
                    exact += c[4];
                }
            }
            a = e + 1;
        }
        boolean wrapped = width <= 200 && tight > 0 && fit * 2 >= all && small * 10 >= tight * 3 && stopped * 2 <= tight
                && (hanging * 8 >= tight || tight > 1 && exact == tight || tight == 1 && width >= 60) && (!narrow || tight >= 5 && stopped * 5 <= tight * 2 && small * 2 >= tight);
        if (!wrapped && hyphens < 2) return text;
        // a paragraph with nothing but the length of its lines to say so is cut as the others are
        if (tight > 7 && hanging * 5 >= tight) for (int i = 0; i < n; i++) fits[i] |= unsure[i];
        StringBuilder b = new StringBuilder(text.length());
        boolean point = false;                               // in a point of a list
        for (int i = 0; i < n; i++) {
            String t = l[i].trim();
            boolean next = i > 0 && len[i] > 0 && len[i - 1] > 0;
            if (next && !point(l[i - 1].trim(), t, point) && (!list[i] && hyphen(l[i - 1].trim(), t) || wrapped && fits[i] && tight(len[i - 1], t, width, narrow))) {
                glue(b, t);
                continue;
            }
            if (i > 0) b.append('\n');
            b.append(wrapped ? t : l[i]);
            point = POINT.matcher(t).matches();
        }
        return b.toString();
    }

    /** The next line begins a point of a list ({@code in}: the one before is in a list). */
    private static boolean point(String line, String next, boolean in) {
        return POINT.matcher(next).matches() && (in || ".:!?;".indexOf(line.charAt(line.length() - 1)) >= 0);
    }

    /**
     * Whether the lines from {@code a} to {@code e} look cut at a width, not written as lines: how many were full, how many of
     * the lines after them begin with a small letter, how many full ones end with a stop, how many with a word like "the", how
     * many are cut to the letter; null: written so; empty: a list with a word and its meaning in each line.
     */
    private static int[] paragraph(String[] l, boolean[] pair, int a, int e, int width, boolean narrow) {
        Map<String, Integer> divided = new HashMap<>();
        int tight = 0, loose = 0, small = 0, stopped = 0, hanging = 0, exact = 0, commas = 0, same = -1;
        for (int i = a; i < e; i++) {
            Matcher m = DIVIDER.matcher(l[i]);
            java.util.Set<String> seen = new java.util.HashSet<>();
            while (m.find()) if (seen.add(m.group().trim().replaceAll("[–—]", "-"))) divided.merge(m.group().trim().replaceAll("[–—]", "-"), 1, Integer::sum);
            int c = 0;
            for (int k = l[i].indexOf(','); k >= 0; k = l[i].indexOf(',', k + 1)) if (k > 0 && k < l[i].trim().length() - 1) c++;
            // "die Miete, das Geld für die Wohnung": a comma after at most four words
            if (c > 0 && l[i].trim().substring(0, l[i].trim().indexOf(',')).split(" ").length <= 4) commas++;
            same = i == a || same == c ? c : 0;
            if (i + 1 == e || !pair[i]) continue;
            String t = l[i].trim(), next = l[i + 1].trim();
            char last = t.charAt(t.length() - 1), first = next.charAt(0);
            if (tight(t.length(), next, width, narrow)) {
                tight++;
                if (Character.isLowerCase(first)) small++;
                if (".,;:!?…)“”\"".indexOf(last) >= 0) stopped++;
                if (HANGING.contains(t.substring(t.lastIndexOf(' ') + 1).toLowerCase(Locale.ROOT)) || hyphen(t, next)) hanging++;
                if (tight(t.length(), next, width, true) || t.length() > width) exact++;
            } else if (!hyphen(t, next) && (".!?:“”\"".indexOf(last) < 0 || Character.isLowerCase(first))) loose++;      // else the end of a paragraph
        }
        int lines = e - a;
        for (int k : divided.values()) if (k * 5 >= lines * 3) return new int[0];
        if (tight == 0 || loose * 9 > tight || tight > 2 && stopped * 3 > tight * 2 || hanging == 0 && same > 0) return null;
        return commas * 10 >= lines * 9 && lines > 2 ? null : new int[]{tight, small, stopped, hanging, exact};
    }

    /**
     * The next line's first word would not have fitted into this line. The lines of a PDF differ a little in length;
     * very short ones ({@code narrow}) are only believed when they are cut to the letter.
     */
    private static boolean tight(int len, String next, int width, boolean narrow) {
        int w = next.indexOf(' ');
        int room = len + 1 + (w < 0 ? next.length() : w);
        return narrow ? len <= width && room > width : len >= 25 && len <= width * 5 / 4 && room >= width * 7 / 8;
    }

    /** "Nacht-" and "ruhe": a word cut at the end of the line. */
    private static boolean hyphen(String line, String next) {
        int n = line.length();
        return n > 25 && line.charAt(n - 1) == '-' && Character.isLetter(line.charAt(n - 2)) && Character.isLowerCase(next.charAt(0));
    }

    private static final Pattern HALF = Pattern.compile("(und|oder|bzw|sowie|bis|and|or|to)\\b.*");

    /** Puts the next line after what is there: "Ver-" + "kehr" is Verkehr, "Nord-" + "Süd" Nord-Süd, "Haus-" + "und …" stays. */
    private static void glue(StringBuilder b, String next) {
        int n = b.length();
        if (n == 0 || next.isEmpty()) {
            b.append(next);
            return;
        }
        char last = b.charAt(n - 1), first = next.charAt(0);
        boolean cut = (last == '-' || last == '\u2010' || last == '\u00AD') && n > 1 && Character.isLetter(b.charAt(n - 2));
        if (!cut || !Character.isLetterOrDigit(first) || last != '\u00AD' && HALF.matcher(next).matches()) b.append(' ');
        else if (last == '\u00AD' || Character.isLowerCase(first)) b.setLength(n - 1);
        b.append(next);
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
        String opfPath = attr(decode(container), "full-path");
        if (opfPath == null) throw new IOException("no package");
        byte[] opfBytes = files.get(opfPath);
        if (opfBytes == null) throw new IOException("no package");
        String opf = decode(opfBytes);
        String dir = opfPath.contains("/") ? opfPath.substring(0, opfPath.lastIndexOf('/') + 1) : "";
        String title = "";
        Matcher tm = Pattern.compile("(?is)<dc:title[^>]*>(.*?)</dc:title>").matcher(opf);
        if (tm.find()) title = clean(tm.group(1));
        Map<String, String> manifest = new HashMap<>();
        Matcher im = Pattern.compile("(?is)<(?:\\w+:)?item\\b[^>]*>").matcher(opf);
        while (im.find()) {
            String tag = im.group();
            String id = attr(tag, "id"), href = attr(tag, "href");
            if (id != null && href != null) manifest.put(id, href);
        }
        StringBuilder out = new StringBuilder();
        Matcher sm = Pattern.compile("(?is)<(?:\\w+:)?itemref\\b[^>]*>").matcher(opf);
        while (sm.find() && out.length() < 20 * MAX_CHARS) {
            String href = manifest.get(attr(sm.group(), "idref"));
            if (href == null) continue;
            String name = href;
            try {
                name = java.net.URLDecoder.decode(href.replace("+", "%2B"), "UTF-8");
            } catch (IllegalArgumentException e) {
                // a bare % in the name ("100%.xhtml"): the name as written
            }
            byte[] page = files.get(resolve(dir, name));
            if (page == null) continue;
            String text = composed(PageText.of(decode(page), true));     // a chapter: every paragraph of it
            if (text.isEmpty()) continue;
            if (out.length() > 0) out.append("\n\n");
            out.append(text);
        }
        if (out.length() == 0) throw new IOException("no text");
        return new String[]{title, out.toString()};
    }

    private static String attr(String tag, String name) {
        Matcher m = Pattern.compile("(?<![\\w:-])" + name + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").matcher(tag);
        return !m.find() ? null : m.group(1) != null ? m.group(1) : m.group(2);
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

    /** Bytes of a file as text, see {@link #decode(byte[], String)}. */
    static String decode(byte[] b) {
        return decode(b, null);
    }

    private static final Pattern NAMED_CHARSET = Pattern.compile("(?:charset|encoding)\\s*=\\s*[\"']?([a-z0-9_\\-]+)");

    /**
     * Bytes of a page or a file as text. A byte order mark first (UTF-16 is what older Windows editors call
     * "Unicode"), then the Content-Type header of a page from the web ({@code contentType}; null: none), then the
     * page's own {@code <meta>} (a book's {@code <?xml encoding}): the order browsers use. Without any of them, or
     * when it says UTF-8 and is not, see {@link #unnamed}.
     */
    static String decode(byte[] b, String contentType) {
        int n = b.length;
        if (n >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF)
            return new String(b, 3, n - 3, StandardCharsets.UTF_8);
        if (n >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) return new String(b, 2, n - 2, StandardCharsets.UTF_16LE);
        if (n >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) return new String(b, 2, n - 2, StandardCharsets.UTF_16BE);
        // UTF-16 without the mark: every second byte of a Latin text is 0
        int even = 0, odd = 0, look = Math.min(n, 4000) & ~1;
        for (int i = 0; i < look; i += 2) {
            if (b[i] == 0) even++;
            if (b[i + 1] == 0) odd++;
        }
        if (look >= 4 && Math.max(even, odd) * 5 > look && Math.min(even, odd) * 20 < look) return new String(b, odd > even ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_16BE);
        String named = browserCharset(charset(contentType));
        java.nio.charset.Charset c = named == null ? null : known(named);
        if (c == null) {
            String start = new String(b, 0, Math.min(n, 4096), StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
            Matcher m = NAMED_CHARSET.matcher(start);
            // a page that names UTF-16 in its own Latin letters is not in it
            if (start.contains("<") && m.find() && !m.group(1).startsWith("utf")) c = known(browserCharset(m.group(1)));
        }
        return c == null || c.equals(StandardCharsets.UTF_8) ? unnamed(b) : new String(b, c);
    }

    /** The charset of that name, null when Java does not know it. */
    private static java.nio.charset.Charset known(String name) {
        try {
            return java.nio.charset.Charset.forName(name);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * UTF-8, or windows-1252 when that fits better: "Schöne Grüße" saved by an older Windows editor has bytes that
     * cannot be UTF-8 ("Sch?ne Gr??e"). A single broken sign in a text that is UTF-8 otherwise (or a letter cut in two at
     * its end) changes nothing.
     */
    private static String unnamed(byte[] b) {
        int good = 0, bad = 0, n = b.length;
        for (int i = 0; i < n; ) {
            int c = b[i] & 0xFF, more = c < 0x80 ? 0 : c >= 0xC2 && c < 0xE0 ? 1 : c >= 0xE0 && c < 0xF0 ? 2 : c >= 0xF0 && c < 0xF5 ? 3 : -1;
            int k = 1;
            while (k <= more && i + k < n && (b[i + k] & 0xC0) == 0x80) k++;
            if (more > 0 && k > more) good++;
            else if (more != 0 && i + k < n) bad++;
            i += more > 0 && k > more ? k : 1;
        }
        return new String(b, bad > good ? java.nio.charset.Charset.forName("windows-1252") : StandardCharsets.UTF_8);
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
            glue(b, l);
        }
        return b.toString();
    }

    private static final Pattern PAGE_NUMBER = Pattern.compile("(?iu)[^\\p{L}\\d]*((seite|page|s\\.|p\\.)\\s*)?\\d{1,4}(\\s*(von|of|/)\\s*\\d{1,4})?[^\\p{L}\\d€$£%°]*");
    /** What is numbered in a book: "Übung 2" on top of a page is its heading, not the page's number. */
    private static final Pattern NUMBER = Pattern.compile("\\d{1,4}"), NUMBERED = Pattern.compile("(?iu)(\\d{1,3}\\.?\\s*)?(übung|aufgabe|lektion|kapitel|teil|text|tag|woche|einheit|modul|station|schritt|abschnitt|bild|test|prüfung|stunde|thema|"
            + "exercise|task|lesson|chapter|part|day|week|unit|module|step|section|picture|figure|topic|question|frage|nr\\.|no\\.)(\\s*\\d{1,3}\\s*[.:)]?)?");

    /**
     * The text of a PDF from the blocks found on its pages: without page numbers and what stands at the top or bottom of
     * page after page, a sentence that goes on over the page joined. "Nirgends." and "Kapitel 3" are text.
     */
    static String pdfText(List<List<String>> pages) {
        // the same short line first or last on two of five pages and at least three (their numbers aside); "Kapitel 2" is rarer
        Map<String, Integer> often = new HashMap<>(), step = new HashMap<>();
        for (int k = 0; k < pages.size(); k++) {
            List<String> p = pages.get(k);
            java.util.Set<String> edges = new java.util.HashSet<>(), steps = new java.util.HashSet<>();
            for (int i = 0; i < p.size(); i++) if (i < 2 || i >= p.size() - 2) {
                String e = edge(p.get(i));
                edges.add(e);
                // how far its numbers are from the page's: always the same for the page's own number
                Matcher m = NUMBER.matcher(p.get(i));
                while (m.find()) steps.add(e + "\n" + (Integer.parseInt(m.group()) - k));
            }
            for (String e : edges) often.merge(e, 1, Integer::sum);
            for (String e : steps) step.merge(e, 1, Integer::sum);
        }
        java.util.Set<String> paged = new java.util.HashSet<>();
        for (Map.Entry<String, Integer> e : step.entrySet()) {
            String name = e.getKey().substring(0, e.getKey().indexOf('\n'));
            if (e.getValue() >= 3 && e.getValue() * 2 > often.getOrDefault(name, 0)) paged.add(name);
        }
        StringBuilder out = new StringBuilder();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (List<String> p : pages) {
            boolean top = true;                              // nothing of this page is there yet
            for (int i = 0; i < p.size(); i++) {
                String t = tidy(p.get(i)), e = edge(t);
                boolean letters = t.chars().filter(Character::isLetter).count() > 1;
                // opening hours, prices and dates have no letters either; signs only are a line or a picture's rest
                if (!letters && t.chars().noneMatch(Character::isDigit) || PAGE_NUMBER.matcher(t).matches()) continue;
                // a line with another number each time stays, but for the page's own number ("Das Haus 12", "Das Haus 13")
                if ((i < 2 || i >= p.size() - 2) && !e.isEmpty() && often.getOrDefault(e, 0) >= Math.max(3, pages.size() * 2 / 5)
                        && !seen.add(paged.contains(e) && !NUMBERED.matcher(t).matches() ? e : t)) continue;
                int n = out.length();
                if (n > 0 && top && Character.isLowerCase(t.charAt(0)) && ".!?:“”\"«»".indexOf(out.charAt(n - 1)) < 0) glue(out, t);
                else out.append(n > 0 ? "\n\n" : "").append(t);
                top = false;
            }
        }
        return out.toString();
    }

    /** A short line without its numbers (one with nothing else: as it is), "" for a longer one or a sentence. */
    private static String edge(String s) {
        String t = s.replaceAll("[^\\p{L}]+", " ").trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) t = s.trim();
        return s.length() > 80 || t.isEmpty() || ".!?“”\"«»".indexOf(s.trim().charAt(s.trim().length() - 1)) >= 0 ? "" : t;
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
        Map<String, Integer> n = new java.util.LinkedHashMap<>();
        Matcher m = WORD.matcher(text);
        while (m.find()) n.merge(m.group(), 1, Integer::sum);
        return stats(n, status);
    }

    /** The same for words counted already: each word with how often it comes. */
    static Stats stats(Map<String, Integer> words, java.util.function.Function<String, Status> status) {
        Stats s = new Stats();
        java.util.Set<String> newKeys = new java.util.HashSet<>();
        for (Map.Entry<String, Integer> w : words.entrySet()) {
            int n = w.getValue();
            s.words += n;
            switch (status.apply(w.getKey())) {
                case KNOWN: s.known += n; break;
                case LEARNING: s.learning += n; break;
                case NAME: s.names += n; break;
                default:
                    s.fresh += n;
                    newKeys.add(key(w.getKey()));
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

    /**
     * A page cut into its sentences for reading aloud one by one (the sentence said is marked): where each starts
     * and ends in {@code text}, without the spaces around it. A sentence longer than {@code max} characters is cut
     * at a space. A full stop of a short form or a number does not end a sentence ("z. B.", "Dr. Meier",
     * "am 3. Mai", "10.000 Euro", "20.12.2026"): each piece is said on its own, and "am 3." alone was read wrongly.
     * The short forms are those of the text's language {@code lang} (null: German's): German "mind." and "Hr."
     * do not keep an English "…changed her mind. Her heart…" in one sentence.
     */
    static List<int[]> sentenceRanges(String text, int max, Lang lang) {
        List<int[]> out = new ArrayList<>();
        if (text == null || max <= 0) return out;
        int n = text.length(), a = 0, i = 0;
        while (i < n) {
            char c = text.charAt(i);
            if (c == '\n') {                           // a line's end always ends a sentence
                addCut(out, text, a, i, max);
                a = ++i;
                continue;
            }
            if (ENDS.indexOf(c) < 0) {
                i++;
                continue;
            }
            int j = i;
            while (j < n && ENDS.indexOf(text.charAt(j)) >= 0) j++;
            int signs = j - i;
            while (j < n && CLOSERS.indexOf(text.charAt(j)) >= 0) j++;      // „Komm.“ keeps its quote
            if (sentenceEnds(text, a, i, signs, j, lang)) {
                addCut(out, text, a, j, max);
                a = j;
            }
            i = j;
        }
        addCut(out, text, a, n, max);
        return out;
    }

    /** Which of these sentences (see {@link #sentenceRanges}) is at {@code at} of the text, else the next one, else the last. */
    static int sentenceIndex(List<int[]> ranges, int at) {
        for (int i = 0; i < ranges.size(); i++) if (at < ranges.get(i)[1]) return i;
        return Math.max(0, ranges.size() - 1);
    }

    /** As {@link #sentenceRanges(String, int, Lang)} for a German text (or one of no known language). */
    static List<int[]> sentenceRanges(String text, int max) {
        return sentenceRanges(text, max, null);
    }

    private static final String ENDS = ".!?؟…", CLOSERS = "\"“”»«')]";
    /** German short forms written with a full stop that do not end a sentence (lower case, without the stop). */
    private static final java.util.Set<String> GERMAN_SHORT = new java.util.HashSet<>(java.util.Arrays.asList(
            "abs", "abt", "allg", "bd", "bspw", "bsp", "bzgl", "bzw", "ca", "dipl", "dr", "ebd", "ehem", "evtl", "exkl",
            "fr", "frl", "geb", "gegr", "gem", "gest", "ggf", "hbf", "hr", "hrn", "inkl", "insb", "insbes",
            "jh", "jhd", "kap", "lt", "mind", "mio", "mrd", "nr", "pkt", "prof", "sog", "st", "std", "str", "tel",
            "tsd", "vgl", "zb", "zzgl", "zt", "ua", "dh", "od",
            // not "Jan." or "Max.": names that end sentences ("Ich heiße Jan. Ich…")
            "feb", "mär", "apr", "jun", "jul", "aug", "sep", "sept", "okt", "nov", "dez",
            "mo", "di", "mi", "sa",
            // English titles in a German text ("Mr. Bean"): no German word, they end no sentence
            "mr", "mrs", "ms", "jr", "sr", "vs", "approx", "dept", "fig", "eg", "ie"));
    /** English short forms (titles before a name, mostly): "Mr. Brown", "St. Mary's". "etc." ends one. */
    private static final java.util.Set<String> ENGLISH_SHORT = new java.util.HashSet<>(java.util.Arrays.asList(
            "mr", "mrs", "ms", "dr", "prof", "st", "jr", "sr", "vs", "approx", "dept", "fig", "mt", "sgt", "capt",
            "lt", "col", "rev", "gen", "sen", "gov", "eg", "ie"));

    /** Whether a word with its full stop is a short form (Kap., Gen.), no word of its own. */
    static boolean isShort(String word, Lang lang) {
        return (lang == Lang.EN ? ENGLISH_SHORT : GERMAN_SHORT).contains(word.toLowerCase(java.util.Locale.ROOT));
    }

    /** Words before a number with a full stop that make it an ordinal ("am 3. Mai", "der 2. Platz"); not "bis 17.". */
    private static final java.util.Set<String> BEFORE_ORDINAL = new java.util.HashSet<>(java.util.Arrays.asList(
            "am", "im", "vom", "zum", "zur", "beim", "ab", "seit", "der", "die", "das", "den", "dem", "des",
            "jeden", "jedem", "jede", "ihr", "ihre", "ihren", "ihrem", "sein", "seine", "seinen", "seinem",
            "mein", "meine", "meinen", "meinem", "dein", "deine", "deinen", "unser", "unsere", "unseren"));
    /** Nouns after a number with a full stop that make it an ordinal ("W. Lindner, 2. Stock", "3. OG"). */
    private static final java.util.Set<String> ORDINAL_NOUNS = new java.util.HashSet<>(java.util.Arrays.asList(
            "stock", "og", "etage", "obergeschoss", "klasse", "mal", "platz", "tag", "woche", "monat", "jahrhundert",
            "jahrtausend", "liga", "stelle", "runde", "kapitel", "teil", "lektion", "semester", "staffel", "auflage",
            "geburtstag", "hälfte", "reihe", "preis", "quartal", "halbjahr", "schuljahr", "lehrjahr", "advent",
            "weltkrieg", "person"));
    private static final java.util.Set<String> MONTHS = new java.util.HashSet<>(java.util.Arrays.asList(
            "januar", "jänner", "februar", "märz", "april", "mai", "juni", "juli", "august", "september",
            "oktober", "november", "dezember", "jan", "feb", "mär", "apr", "jun", "jul", "aug", "sep", "sept",
            "okt", "nov", "dez"));
    /**
     * Words a sentence often begins with (German and English, lower case): a capital letter with a full stop
     * before one ends the sentence ("Ich nehme Vitamin C. Das hilft."); before a name it is an initial.
     */
    private static final java.util.Set<String> STARTERS = new java.util.HashSet<>(java.util.Arrays.asList(
            "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "eines", "es", "er",
            "sie", "wir", "ihr", "ich", "du", "man", "dann", "danach", "darum", "deshalb", "dort", "da", "hier",
            "heute", "morgen", "gestern", "jetzt", "nun", "auch", "aber", "und", "oder", "doch", "so", "wie", "was",
            "wo", "wer", "wann", "warum", "wohin", "woher", "bitte", "danke", "ja", "nein", "nicht", "kein", "keine",
            "mein", "meine", "dein", "deine", "sein", "seine", "unser", "unsere", "dieser", "diese", "dieses",
            "jeder", "jede", "jedes", "alle", "viele", "am", "im", "zum", "zur", "um", "in", "an", "auf", "mit",
            "von", "bei", "nach", "für", "vor", "seit", "ab", "immer", "oft",
            "später", "zuerst", "zuletzt", "endlich", "schließlich", "plötzlich", "leider", "vielleicht", "trotzdem",
            "außerdem", "also", "dafür", "dabei",
            "the", "a", "an", "it", "its", "he", "she", "we", "they", "i", "you", "this", "that", "these", "those",
            "there", "then", "but", "and", "or", "now", "here", "what", "when", "where", "why", "who", "how",
            "please", "thanks", "yes", "no", "my", "his", "her", "our", "their", "your", "one", "after", "before",
            "today", "tomorrow", "later", "first", "finally", "suddenly"));

    /**
     * Whether the signs at {@code i} (then quotes up to {@code j}) end the sentence begun at {@code a}: not
     * before a letter in lower case ("ca. um acht", "Wohin? fragte er") or with no space after them ("10.000",
     * "z.B."); a lone full stop not after an initial ("z. B.", "J. Meier", see {@link #initial}), a known short
     * form ("Dr.", "Nr.") or a German ordinal or date ("am 3. Mai", "20.12."). "usw." and "etc." end one before
     * a capital, and so does a word with an apostrophe ("I don't. She does.", "Das gibt’s. Das…").
     */
    private static boolean sentenceEnds(String text, int a, int i, int signs, int j, Lang lang) {
        int n = text.length();
        if (j >= n) return true;
        if (!Character.isWhitespace(text.charAt(j))) return false;
        int k = j;
        while (k < n && text.charAt(k) != '\n' && Character.isWhitespace(text.charAt(k))) k++;
        if (k >= n || text.charAt(k) == '\n') return true;
        if (Character.isLowerCase(text.charAt(k))) return false;
        if (signs != 1 || text.charAt(i) != '.') return true;
        int w = wordStart(text, a, i);
        if (w == i) return true;
        String word = text.substring(w, i);
        boolean english = lang == Lang.EN;
        // an English number with a full stop is no ordinal ("Chapter 3. Then…")
        // "1. Öffnen Sie die Tür.": the number of a point in a list stays with it
        if (word.chars().allMatch(Character::isDigit)) return !(word.length() <= 2 && listed(text, a, w)) && (english || !ordinal(text, a, w, word, k));
        if (word.chars().anyMatch(Character::isDigit)) return true;              // "B2." ends one
        String low = word.toLowerCase(Locale.ROOT);
        // "Hauptstr. 5", "S. 12", "No. 10", "Jan. 2027"
        if (Character.isDigit(text.charAt(k)) && numbered(text, a, w, low, english)) return false;
        if (word.length() == 1) return !initial(text, a, w, k, english);
        if (low.equals("co") && COMPANY.matcher(text).region(k, n).lookingAt()) return false;      // "Kern & Co. KG"
        return !(english ? ENGLISH_SHORT : GERMAN_SHORT).contains(low);
    }

    private static final Pattern COMPANY = Pattern.compile("(KG|OHG|GmbH|AG|Ltd|Inc)\\b");
    /** Short forms before a number; at a sentence's end they are words ("Er heißt Max.", "in the same vol."). */
    private static final java.util.Set<String> GERMAN_NUMBERED = new java.util.HashSet<>(java.util.Arrays.asList(
            "s", "zi", "art", "abb", "ziff", "pos", "anm", "az", "kl", "jan", "max", "min", "ausg", "aufl", "bl", "whg", "plz", "best", "hausnr", "telefonnr"));
    private static final java.util.Set<String> ENGLISH_NUMBERED = new java.util.HashSet<>(java.util.Arrays.asList(
            "no", "nos", "p", "pp", "vol", "ch", "sec", "figs", "ext", "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec"));

    /** The word at {@code w} is a short form that a number follows. */
    private static boolean numbered(String text, int a, int w, String low, boolean english) {
        if (!english && low.length() > 3 && low.endsWith("str")) return true;                       // Schulstr. 5
        if (!(english ? ENGLISH_NUMBERED : GERMAN_NUMBERED).contains(low)) return false;
        if (low.equals("no") && text.charAt(w) == 'n') return false;                                // "He said no. 10 minutes later…"
        int p = w;
        while (p > a && space(text.charAt(p - 1))) p--;
        String before = text.substring(wordStart(text, a, p), p).toLowerCase(Locale.ROOT);
        // "nach 20 min. 5 Tropfen", "in Größe S. 12 Stück"
        return !(low.equals("min") && !before.isEmpty() && Character.isDigit(before.charAt(0)) || low.equals("s") && (before.equals("größe") || before.equals("ist")));
    }

    /** Only a sign of a list or a bracket stands before {@code w} in the sentence begun at {@code a}. */
    private static boolean listed(String text, int a, int w) {
        for (int i = a; i < w; i++) if (Character.isLetterOrDigit(text.charAt(i))) return false;
        return a == 0 || text.charAt(a - 1) == '\n';
    }

    /**
     * Where the word just before {@code i} starts: its letters and digits, with an apostrophe inside it ("don't",
     * "Tom's", "gibt’s"; a scan stopping at the apostrophe took "t." for an initial).
     */
    private static int wordStart(String text, int a, int i) {
        int w = i;
        while (w > a) {
            char c = text.charAt(w - 1);
            if (Character.isLetterOrDigit(c)) w--;
            else if ((c == '\'' || c == '’') && w < i && w - 2 >= a && Character.isLetter(text.charAt(w - 2))) w--;
            else break;
        }
        return w;
    }

    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\u00A0';
    }

    /**
     * Whether a single letter with a full stop at {@code w} (the next word at {@code k}) is a short form or an
     * initial, and does not end the sentence: a small one ("z. B.", "d. h.", "e.g."; not "p.m."), one next to
     * another ("z. B.", "P.S.", "J. R. Smith"), or a capital at the sentence's start or after a capitalised word
     * and before a name ("W. Lindner", "Anna M. Meier"). One after a word in small letters or a number ("Die
     * Größe ist M."), one before a word a sentence begins with ("in Größe M. Die Jacke…", "Vitamin C. Das hilft.")
     * and the English "I." ("So do I. Then…") end it.
     */
    private static boolean initial(String text, int a, int w, int k, boolean english) {
        int n = text.length();
        char c = text.charAt(w);
        if (Character.isLowerCase(c)) {
            // "a.m." and "p.m." end a sentence before a capital, as "usw." does
            boolean clock = c == 'm' && w - 2 >= a && text.charAt(w - 1) == '.'
                    && (text.charAt(w - 2) == 'a' || text.charAt(w - 2) == 'p')
                    && (w - 3 < a || !Character.isLetter(text.charAt(w - 3)));
            return !clock;
        }
        if (english && c == 'I') return false;
        // another initial just before it ("z. B.", "P.S.") or just after it ("J. R. Smith")
        int p = w;
        while (p > a && space(text.charAt(p - 1))) p--;
        if (p - 2 >= a && text.charAt(p - 1) == '.' && Character.isLetter(text.charAt(p - 2))
                && (p - 3 < a || !Character.isLetter(text.charAt(p - 3)))) return true;
        if (k + 1 < n && Character.isLetter(text.charAt(k)) && text.charAt(k + 1) == '.'
                && (k + 2 >= n || !Character.isLetter(text.charAt(k + 2)))) return true;
        // after a word in small letters or a number it is a size, a grade, a vitamin… ("Die Größe ist M.")
        if (p > a && Character.isLetterOrDigit(text.charAt(p - 1)) && !Character.isUpperCase(text.charAt(wordStart(text, a, p))))
            return false;
        // before a name it is an initial; before "Das", "Then"… the sentence's end
        int e = k;
        while (e < n && Character.isLetter(text.charAt(e))) e++;
        return e > k && Character.isUpperCase(text.charAt(k)) && !STARTERS.contains(text.substring(k, e).toLowerCase(Locale.ROOT));
    }

    /** A number {@code word} at {@code w} with a full stop is an ordinal or a part of a date (the next word at {@code k}). */
    private static boolean ordinal(String text, int a, int w, String word, int k) {
        if (word.length() > 3) return false;                                     // "im Jahr 2026." ends one
        int e = k;
        while (e < text.length() && Character.isLetter(text.charAt(e))) e++;
        String next = text.substring(k, e).toLowerCase(Locale.ROOT);
        if (word.length() <= 2 && MONTHS.contains(next)) return true;
        if (ORDINAL_NOUNS.contains(next)) return true;                            // "2. Stock", "3. OG", "das 1. Mal"
        // "20.12." is a date
        if (word.length() <= 2 && w - 2 >= a && text.charAt(w - 1) == '.' && Character.isDigit(text.charAt(w - 2))) return true;
        int p = w;
        while (p > a && Character.isWhitespace(text.charAt(p - 1))) p--;
        // "15. 12. 2026"
        if (word.length() <= 2 && Character.isDigit(text.charAt(k)) && p - 2 >= a && text.charAt(p - 1) == '.' && Character.isDigit(text.charAt(p - 2))) return true;
        int q = p;
        while (q > a && Character.isLetter(text.charAt(q - 1))) q--;
        return p < w && q < p && BEFORE_ORDINAL.contains(text.substring(q, p).toLowerCase(Locale.ROOT));
    }

    /** A sentence from {@code a} to {@code b}, a very long one cut at spaces into pieces of at most {@code max}. */
    private static void addCut(List<int[]> out, String text, int a, int b, int max) {
        while (b - a > max) {
            int cut = text.lastIndexOf(' ', a + max);
            if (cut <= a) cut = a + max;
            addRange(out, text, a, cut);
            a = cut;
        }
        addRange(out, text, a, b);
    }

    private static void addRange(List<int[]> out, String text, int a, int b) {
        while (a < b && Character.isWhitespace(text.charAt(a))) a++;
        while (b > a && Character.isWhitespace(text.charAt(b - 1))) b--;
        boolean letters = false;
        for (int i = a; i < b && !letters; i++) letters = Character.isLetterOrDigit(text.charAt(i));
        if (!letters) return;
        out.add(new int[]{a, b});
    }

    private static void addChunk(List<String> out, String s) {
        String t = s.trim();
        if (!t.isEmpty()) out.add(t);
    }

    /** The text cut into pages of about {@link #PAGE_WORDS} words, at paragraph (or sentence) ends. */
    static List<String> pages(String text) {
        return pages(text, null, 0);
    }

    /** How texts are cut into pages now, see {@link Library.Item#layout}. */
    static final int LAYOUT = 1;

    /**
     * The pages of a kept text as it was cut when it was added ({@code layout}, {@link Library.Item#layout}): the
     * learner's page must not become another one. Since 1 a long conversation, poem or list keeps its lines (before,
     * a paragraph of more than 525 words became one block), and a page does not end after "z. B.".
     */
    static List<String> pages(String text, Lang lang, int layout) {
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
                for (String sent : layout > 0 ? parts(p, lang) : pieces(p)) {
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
        // texts kept before 2.09 may have soft hyphens and letters of two signs
        if (layout == 0) for (int i = 0; i < out.size(); i++) out.set(i, tidy(out.get(i)));
        return out;
    }

    /** A long paragraph in pieces for the pages: its lines (each begins with a line break), a long line by its sentences. */
    private static List<String> parts(String para, Lang lang) {
        List<String> out = new ArrayList<>();
        for (String l : para.split("\\s*\\n\\s*")) {
            if (l.isEmpty()) continue;
            String nl = out.isEmpty() ? "" : "\n";
            // the lines of a dialogue are whole; a paragraph in one line may end a page after any sentence
            if (count(l) <= PAGE_WORDS / 4) out.add(nl + l);
            else {
                // what is no sentence (a smiley, "***") goes with the next one, at the end with the last
                List<int[]> rs = sentenceRanges(l, 2000, lang);
                for (int i = 0, a = 0; i < rs.size(); i++, nl = "") {
                    int e = i + 1 < rs.size() ? rs.get(i)[1] : l.length();
                    out.add(nl + l.substring(a, e).trim());
                    a = e;
                }
            }
        }
        return out;
    }

    /**
     * A long paragraph in pieces for the pages (texts kept before 2.09): its sentences; a "sentence" longer than a page (a word list,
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

    /** Where a text longer than {@code max} letters is cut into parts: at a paragraph's end, else a line's, a sentence's, a word's. */
    static int partEnd(String text, int max) {
        if (text.length() <= max) return text.length();
        for (String end : new String[]{"\n\n", "\n", "", " "}) {
            if (end.isEmpty()) {
                // before the last sentence that begins here (not after "z. B." or "am 3."); the letters before are enough to see it
                int from = Math.max(max / 2, max - 5000);
                List<int[]> rs = sentenceRanges(text.substring(from, max), max);
                if (rs.size() > 1) return from + rs.get(rs.size() - 1)[0];
                continue;
            }
            int i = text.lastIndexOf(end, max - end.length());
            if (i > max / 2) return i + end.length();
        }
        return Character.isLowSurrogate(text.charAt(max)) ? max - 1 : max;
    }

    private static final Pattern HTML_TAG = Pattern.compile("(?i)<(!doctype html|html|head|body|meta|title|style|script|link|main|article|section|div|p|h[1-6]|table|ul|ol|br|span|b|i|a)(\\s[^<>]*)?/?>");

    /**
     * What a file or an address holds, by its first letters ({@code first}), then by its type and name: "pdf", "zip" (an EPUB book), "html",
     * "rtf" (no text to read) or "text". A page that says "please log in" may stand behind an address that ends in .pdf.
     */
    static String kind(byte[] first, String name, String type) {
        String raw = new String(first, StandardCharsets.ISO_8859_1), low = name.toLowerCase(Locale.ROOT);
        // (a file in UTF-16: every other byte is 0)
        String s = raw.replace("\0", "").replaceFirst("^(\u00EF\u00BB\u00BF|\u00FF\u00FE|\u00FE\u00FF)?\\s*", "");
        if (raw.startsWith("%PDF")) return "pdf";
        if (raw.startsWith("PK\u0003\u0004")) return "zip";
        if (s.startsWith("{\\rtf")) return "rtf";
        boolean page = type.contains("html");
        if (!s.startsWith("<") && !page && (type.startsWith("application/pdf") || low.endsWith(".pdf")) || raw.contains("%PDF-") && low.endsWith(".pdf")) return "pdf";
        String head = s.toLowerCase(Locale.ROOT);
        if (page || low.matches(".*\\.x?html?") || head.contains("<!doctype html") || head.contains("<html")) return "html";
        // a piece of a page saved without its head: it begins with a tag, and closes one
        return HTML_TAG.matcher(s).lookingAt() && head.contains("</") ? "html" : "text";
    }

    /** Not a text at all (a picture, a Word file): many signs that no text has. */
    static boolean binary(String s) {
        int odd = 0, n = Math.min(s.length(), 20_000);
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c < ' ' && "\n\r\t\f".indexOf(c) < 0 || c == '\uFFFD') odd++;
        }
        return odd * 50 > n;
    }

    static int count(String s) {
        int n = 0;
        Matcher m = WORD.matcher(s);
        while (m.find()) n++;
        return n;
    }

    /** As {@link #sentenceAt(String, int, Lang)} for a German text (or one of no known language). */
    static String sentenceAt(String text, int at) {
        return sentenceAt(text, at, null);
    }

    /**
     * The sentence around a place in a text (for a word saved from it), its ends as in {@link #sentenceRanges}
     * ("Ich esse Obst, z. B. Äpfel." whole, not "Äpfel."); "" when it is very long.
     */
    static String sentenceAt(String text, int at, Lang lang) {
        if (text == null || at < 0 || at >= text.length()) return "";
        // only its line (a line's end ends a sentence), and at most 1000 signs on each side: a sentence cut
        // off there is longer than any kept
        int from = Math.max(text.lastIndexOf('\n', at - 1) + 1, at - 1000);
        int to = text.indexOf('\n', at);
        to = Math.min(to < 0 ? text.length() : to, at + 1000);
        String line = text.substring(from, to);
        for (int[] r : sentenceRanges(line, line.length() + 1, lang)) {
            if (from + r[1] <= at) continue;
            if (from + r[0] > at) return "";                                    // a space or a sign between two
            String s = line.substring(r[0], r[1]);
            return s.length() > 300 ? "" : s;
        }
        return "";
    }

    /** As {@link #sentenceWith(String, String, Lang)} for a German text (or one of no known language). */
    static String sentenceWith(String text, String word) {
        return sentenceWith(text, word, null);
    }

    /**
     * The first sentence of {@code text} that has {@code word} as a whole word (any letter case: "Termin" in
     * "Ihr Termin ist am…"), for a word saved from the text; "" when none (or the sentence is very long).
     */
    static String sentenceWith(String text, String word, Lang lang) {
        if (text == null || word == null || word.trim().isEmpty()) return "";
        String w = word.trim();
        Matcher m = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(w) + "(?![\\p{L}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text);
        while (m.find()) {
            String s = sentenceAt(text, m.start(), lang);
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    /**
     * Whether a saved word tapped while reading asks first "Do you remember it?" (its meaning hidden, the answer
     * its review): it has a meaning, was reviewed at least once and is due. A word saved a moment ago is new,
     * due at once: it was asked about and its "I knew it" counted as a review.
     */
    static boolean recallDue(Notebook.Card c, long now) {
        return c != null && c.saved && c.back != null && !c.back.isEmpty() && c.reps > 0 && c.due <= now;
    }

    /**
     * "Not yet" for a word looked up while reading: a word not saved is saved (with its sentence) to review it;
     * a saved word reviewed before is answered "Again" once, so it comes back soon (a new one is in the next
     * review already). Whether the notebook changed.
     */
    static boolean notYet(Notebook nb, Lang lang, String word, String meaning, String folder, String sentence,
                          String translation, long now) {
        Notebook.Card c = nb.get(lang, word);
        if (c != null && c.saved) {
            if (c.reps == 0) return false;
            nb.answer(c, Notebook.AGAIN, now);
            return true;
        }
        if (meaning == null || meaning.isEmpty()) return false;
        c = nb.save(lang, word, meaning, folder, now);
        if (sentence != null && !sentence.isEmpty()) nb.setExample(c, sentence, translation);
        return true;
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
