package io.github.samaliyan.trilingo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The readable text of a web page or of a book's chapter (pure Java, see {@link Reading#fromHtml}).
 *
 * <p>The page is read once into its blocks: the text between two tags that begin a new line, each with the element it
 * stands in and how much of it is links. A chapter of a book keeps them all. A web page keeps its text: long blocks
 * wherever they stand, and the short ones („Nirgends.“, 3 Eier, Montag 8–12 Uhr) only where most of the text is
 * ({@link #home}); not menus (links), not what the page itself marks as something else (nav, footer, class="cookie").
 */
final class PageText {
    /** Its readable text, paragraphs with an empty line between them; "" when there is none. */
    static String of(String html, boolean book) {
        PageText p = new PageText(html, book);
        p.tags();
        p.blocks();
        p.merge();
        if (book) for (Block b : p.blocks) b.keep = true;
        else p.choose();
        return p.join();
    }

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }

    /** Their content is not text of the page: skipped up to their own end tag. */
    private static final Set<String> RAW = set("script style template textarea title");
    /** Cut out of the text; the sentence around one goes on ("Klicken Sie hier [OK] und lesen Sie"). */
    private static final Set<String> CUT = set("button select noscript svg iframe object audio video canvas datalist");
    /** Tags that begin a new line. All others (b, span, a) stand inside a sentence. */
    private static final Set<String> BLOCKS = set("p h1 h2 h3 h4 h5 h6 li blockquote div ul ol menu table thead tbody tfoot tr td th "
            + "caption section article main header footer aside nav form fieldset legend dl dt dd pre hr body html head address figure "
            + "figcaption details summary center dialog hgroup search");
    /** Tags without an end tag. */
    private static final Set<String> VOID = set("hr br img input meta link wbr col area base embed source track param");
    /** Paragraphs in the old sense: a long one is text wherever it stands. */
    private static final Set<String> CLASSIC = set("p h1 h2 h3 li blockquote");
    /** Elements that cannot be the home of a text, only a part of it. */
    private static final Set<String> PARTS = set("p h1 h2 h3 h4 h5 h6 li td th tr thead tbody tfoot table ul ol menu dl dt dd blockquote "
            + "details summary caption pre address hgroup center");
    /** One line or paragraph. */
    private static final Set<String> LINES = set("p h1 h2 h3 h4 h5 h6 li dt dd tr summary caption pre");
    private static final Set<String> LISTS = set("ul ol menu dl table");
    /** Beside one another they are words apart: Von Anna Berg|12. Mai (not b and i: "ver|stehen"). */
    private static final Set<String> APART = set("span a time label small");

    // ---- what a class or id says about an element (never enough alone: id="search-for-a-flat" is made of a heading's words,
    // class="chocolate-cookies" is a recipe; see hints())

    private static final Set<String> CONSENT = set("cookie cookies consent gdpr dsgvo cmp cookiebar cookiebanner cookieconsent cookielaw "
            + "cookienotice usercentrics onetrust borlabs klaro didomi cookiebot");
    private static final Set<String> MENU = set("nav navi navbar navigation menu menue submenu mainmenu topmenu breadcrumb breadcrumbs "
            + "pagination pager toolbar toc");
    private static final Set<String> EXTRA = set("sidebar footer share sharing sharebar social socials related recommended recommendations "
            + "newsletter subscribe advert advertisement ad ads anzeige werbung sponsored promo popup modal lightbox search suche searchbox searchform "
            + "foot fuss fusszeile warenkorb cart basket minicart paywall regwall");
    /** Names made of two words: relatedposts, cookielayer, breadcrumbtrail. */
    private static final Pattern CONSENT_NAME = Pattern.compile("(cookie|consent).*"), MENU_NAME = Pattern.compile("(breadcrumb|navigation).*"),
            EXTRA_NAME = Pattern.compile("(related(post|article|content|link|item|stor)|newsletter|sharing|sharebutton|socialmedia).*");
    /** Of these only the place on the page is meant, not a subject. */
    private static final Set<String> PLACES = set("sidebar footer fusszeile");
    /** What stands beside such a word when a page's builder made the name: "ad-slot-1", "related-posts"; not in "share-your-food". */
    private static final Set<String> BUILT = set("box bar banner button buttons btn link links list item items wrapper wrap container inner outer widget widgets block "
            + "area root section content post posts article articles story stories form field input signup sign up icon icons top bottom left right header head title slot js main "
            + "site page region module component panel overlay layer hint hinweis notice info teaser media network networks group row col column grid body bg text "
            + "enabled active hidden visible sticky fixed mobile desktop primary secondary wp sd fb c m e o l u t is has the policy law message dialog global");
    /** With "cookie" or "consent" in one name: "cookie-hint". */
    private static final Set<String> NOTICES = set("banner bar box notice layer hint hinweis popup overlay modal consent law info message policy dialog settings");
    /** Words of the people who build pages, hardly the subject of a text; as a class, not as an id (a heading's words). */
    private static final Set<String> PLAIN = set("advert advertisement ad ads sponsored newsletter paywall regwall popup modal lightbox sharebar searchbox searchform minicart"),
            ADS = set("ad ads advert sponsored");
    private static final Set<String> COMMENTS = set("comment comments commentlist kommentar kommentare leserkommentare respond disqus");
    /** The head of the site as a plain part of the page. */
    private static final Set<String> SITE_HEAD = set("header site-header page-header masthead topbar kopf kopfzeile");
    /** Inside a sentence or a heading: "[Bearbeiten]", text for screen readers only. */
    private static final Pattern INLINE_EXTRA = Pattern.compile("(?i)editsection|screen-reader|sr-only|visually-?hidden|pagenum");

    /** One element that begins a new line. */
    private static final class Node {
        Node parent;
        String tag, cls = "", id = "", role = "", type = "";
        boolean closed, junk, picture, home, hidden;
        /** The outermost article, the main part, the nearest list or table, table row, cell and list item it is in. */
        Node article, main, list, row, cell, item;
        /** Letters of its text that is no link; all its letters and those in links; its blocks of such text. */
        int own, letters, linked, texts;
        /** The letters of its sentences. */
        int said;
        int navs, forms, heads, cores, mails, tools;
    }

    private static final class Block {
        Node node;
        String text;
        /** When links are in it: what stands beside them ("(1920–1999), Arzt"), else null. */
        String beside;
        /** {@code named}: the letters of a link to the site's first page (its name at the top). */
        int letters, linked, named, words;
        boolean keep;

        boolean linky() {
            return linked * 2 >= letters;
        }

        int rank() {
            return PageText.rank(node.tag);
        }

        /** Another block is put behind this one. */
        void besides(Block x) {
            if (linked + x.linked > 0) beside = (beside == null ? text : beside) + " " + (x.beside == null ? x.text : x.beside);
        }

        /** The list, table or single cell of a table (one that only arranges the page) it is an item of. */
        Node group() {
            return node.cell != null && !node.tag.equals("tr") ? node.cell : node.list;
        }
    }

    /** 1 to 6 for a heading, 7 for the visible line of a part that opens on a tap, else 0. */
    private static int rank(String t) {
        if (t.equals("summary")) return 7;
        return t.length() == 2 && t.charAt(0) == 'h' && t.charAt(1) >= '1' && t.charAt(1) <= '6' ? t.charAt(1) - '0' : 0;
    }

    private final String html;
    private final boolean book;
    private final List<Node> nodes = new ArrayList<>();
    private List<Block> blocks = new ArrayList<>();

    private PageText(String html, boolean book) {
        this.html = html;
        this.book = book;
    }

    // ------------------------------------------------------------------ the tags

    /** The tags in order: where each starts and ends, its name, whether it is an end tag. */
    private int[] from = new int[1024], to = new int[1024];
    private String[] name = new String[1024];
    private boolean[] close = new boolean[1024];
    /** For a tag cut out: the tag after its end tag, else 0. */
    private int[] after;
    private int n;

    private void add(int a, int b, String nm, boolean end) {
        if (n == from.length) {
            from = Arrays.copyOf(from, n * 2);
            to = Arrays.copyOf(to, n * 2);
            name = Arrays.copyOf(name, n * 2);
            close = Arrays.copyOf(close, n * 2);
        }
        from[n] = a;
        to[n] = b;
        name[n] = nm;
        close[n++] = end;
    }

    /** Straight through the page (no search that starts again: a page that never closes its tags stays fast). */
    private void tags() {
        Map<String, String> names = new HashMap<>();
        Set<String> open = new HashSet<>();                 // a script or title never closed: not looked for again
        String low = null;
        int len = html.length(), pos = 0, lost = 0;
        while (pos < len) {
            int a = html.indexOf('<', pos);
            if (a < 0 || a + 1 >= len) break;
            char c = html.charAt(a + 1);
            if (c == '!' || c == '?') {
                if (html.startsWith("<!--", a)) {
                    int e = html.indexOf("-->", a + 4);
                    pos = e < 0 ? len : e + 3;
                } else {
                    int e = a + 2;
                    while (e < len && html.charAt(e) != '>' && html.charAt(e) != '<') e++;
                    pos = e < len && html.charAt(e) == '>' ? e + 1 : e;
                }
                add(a, pos, "", false);
                continue;
            }
            boolean end = c == '/';
            int s = end ? a + 2 : a + 1, e = s;
            while (e < len && e - s < 32 && (Character.isLetterOrDigit(html.charAt(e)) || e > s && ":-".indexOf(html.charAt(e)) >= 0)) e++;
            if (e == s || e - s >= 32 || !Character.isLetter(html.charAt(s))) {
                pos = a + 1;                                // "3 < 5"
                continue;
            }
            // its end: a > in quotes does not count (title="a > b"); quotes never closed: the next >
            int gt = lost > 50 ? -1 : tagEnd(e);
            if (gt < 0) {
                lost++;
                gt = e;
                while (gt < len && html.charAt(gt) != '>' && html.charAt(gt) != '<') gt++;
                if (gt >= len || html.charAt(gt) == '<') {
                    pos = gt;
                    continue;
                }
            }
            String nm = html.substring(s, e).toLowerCase(Locale.ROOT);
            nm = names.computeIfAbsent(nm, k -> k);
            boolean empty = !end && html.charAt(gt - 1) == '/' && book;      // <title/> in a book is a whole element
            pos = gt + 1;
            if (RAW.contains(nm)) {
                if (end || empty || open.contains(nm)) {
                    add(a, pos, "", false);
                    continue;
                }
                if (low == null) low = lower(html);
                int z = low.indexOf("</" + nm, pos);
                if (z < 0) {
                    open.add(nm);                           // its text is read as text
                    add(a, pos, "", false);
                    continue;
                }
                int g = low.indexOf('>', z);
                pos = g < 0 ? len : g + 1;
                add(a, pos, "", false);
                continue;
            }
            add(a, pos, nm, end);
            if (empty && !VOID.contains(nm)) add(pos, pos, nm, true);
        }
        // an element cut out ends at its own end tag; one never closed hides nothing
        after = new int[n + 1];
        Map<String, ArrayDeque<Integer>> stacks = new HashMap<>();
        for (int i = 0; i < n; i++) {
            boolean span = name[i].equals("span");
            if (!span && !CUT.contains(name[i])) continue;
            ArrayDeque<Integer> st = stacks.computeIfAbsent(name[i], k -> new ArrayDeque<>());
            if (!close[i]) st.push(i);
            else if (!st.isEmpty()) {
                int o = st.pop();
                if (!span || INLINE_EXTRA.matcher(html.substring(from[o], to[o])).find()) after[o] = i + 1;
            }
        }
    }

    /** The > of the tag whose name ends at {@code i}, past quoted values; -1 when a quote does not end soon. */
    private int tagEnd(int i) {
        int len = html.length();
        for (int k = i; k < len; k++) {
            char c = html.charAt(k);
            if (c == '>') return k;
            if (c == '<') return -1;
            if ((c == '"' || c == '\'') && html.charAt(k - 1) == '=') {
                int stop = Math.min(len, k + 20_000), q = k + 1;
                while (q < stop && html.charAt(q) != c) q++;
                if (q >= stop) return -1;
                k = q;
            }
        }
        return -1;
    }

    /** Small letters, one char for one (so places in it are places in the page). */
    private static String lower(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) c[i] = Character.toLowerCase(c[i]);
        return new String(c);
    }

    /** An attribute of the tag {@code i}, "" when it has none. */
    private String attr(int i, String key) {
        int stop = to[i];
        for (int k = from[i] + 1; k < stop - key.length(); k++) {
            if (!html.regionMatches(true, k, key, 0, key.length()) || !Character.isWhitespace(html.charAt(k - 1))
                    && "\"'".indexOf(html.charAt(k - 1)) < 0) continue;
            int v = k + key.length();
            while (v < stop && Character.isWhitespace(html.charAt(v))) v++;
            if (v >= stop || html.charAt(v) != '=') continue;
            v++;
            while (v < stop && Character.isWhitespace(html.charAt(v))) v++;
            if (v >= stop) return "";
            char q = html.charAt(v);
            int e = v + 1;
            if (q == '"' || q == '\'') while (e < stop && html.charAt(e) != q) e++;
            else while (e < stop && !Character.isWhitespace(html.charAt(e)) && html.charAt(e) != '>') e++;
            return html.substring(q == '"' || q == '\'' ? v + 1 : v, Math.min(e, stop));
        }
        return "";
    }

    // ------------------------------------------------------------------ the blocks

    private final StringBuilder cur = new StringBuilder(), beside = new StringBuilder();
    private int letters, linked, linkRun, named;
    private boolean link, homeward;
    /** 1 after the end of a span or link, 2 when the next one begins at once. */
    private int apart;
    private Node top;
    /** Where a button "Accept all" stands. */
    private final Set<Node> agrees = new HashSet<>();

    private void blocks() {
        top = new Node();
        top.tag = "body";
        nodes.add(top);
        Map<String, int[]> open = new HashMap<>();
        int pos = 0, size = 0, pre = 0;
        for (int i = 0; i <= n; i++) {
            int stop = i < n ? from[i] : html.length();
            if (pos < stop) text(pos, stop, pre > 0);
            if (i == n) break;
            pos = to[i];
            String t = name[i];
            if (t.isEmpty()) continue;
            boolean end = close[i];
            if (!end && (t.equals("button") || t.equals("input") || t.equals("select") || t.equals("textarea")) && !attr(i, "type").equalsIgnoreCase("hidden")) top.tools++;
            if (after[i] > 0 && !(t.equals("button") && question(i))) {
                if (t.equals("button") && from[after[i] - 1] - to[i] < 200
                        && AGREE.matcher(html.substring(to[i], from[after[i] - 1]).replaceAll("<[^<>]*+>", " ").trim()).matches()) agrees.add(top);
                i = after[i] - 1;                           // the loop goes on behind its end tag
                pos = to[i];
                continue;
            }
            if (t.equals("br")) {
                br();
                size += flushed;
                flushed = 0;
                continue;
            }
            if (t.equals("a")) {
                link = !end && !attr(i, "href").isEmpty();
                linkRun = 0;
                homeward = link && HOMEWARD.matcher(attr(i, "href").trim()).matches();
                // the number of a footnote in a book, beside its word
                if (!end && book && attr(i, "epub:type").contains("noteref")) i = skipTo("a", i);
                pos = to[i];
            } else if (t.equals("sup") && !end) {
                int e = sup(i);
                if (e != i) pos = to[i = e];
            }
            if (t.equals("input") && MAIL.matcher(html.substring(from[i], to[i])).find()) top.mails++;
            if (!BLOCKS.contains(t)) {
                // 00:12|Nora: in bold after the time
                boolean bold = !end && apart > 0 && (t.equals("b") || t.equals("strong")) && cur.length() > 0 && Character.isDigit(cur.charAt(cur.length() - 1));
                apart = book || !bold && !APART.contains(t) ? 0 : end ? 1 : apart > 0 ? 2 : 0;
                continue;
            }
            apart = 0;
            flush();
            size += flushed;
            flushed = 0;
            if (size > 30 * Reading.MAX_CHARS) break;           // more than any page or file the app reads (12 MB)
            if (t.equals("hr") || t.equals("html") || t.equals("body") || t.equals("head")) continue;
            if (end) {
                int[] k = open.get(t);
                if (k == null || k[0] == 0) continue;
                Node x = top;
                int steps = 0;
                boolean part = t.equals("table") || t.equals("tr") || t.equals("td") || t.equals("th") || t.equals("tbody") || t.equals("thead");
                while (x != null && !x.tag.equals(t) && steps++ < 1000 && (part || !x.tag.equals("table"))) x = x.parent;
                if (x == null || !x.tag.equals(t)) continue;
                pop(x, open);
                x.closed = true;
            } else {
                implied(t, open);
                push(t, i, open);
            }
            if (t.equals("pre")) pre = Math.max(0, pre + (end ? -1 : 1));
        }
        flush();
    }

    private static final Pattern HOMEWARD = Pattern.compile("(?i)(https?:)?//[^/?#]+/?|/|\\./?|(\\./)?index\\.(html?|php)");
    /** Not to be seen before something is tapped. */
    private static final Pattern HIDDEN = Pattern.compile("(?i)\\shidden(\\s|>|=)|style\\s*=\\s*[\"'][^\"']*display\\s*:\\s*none");
    /** A field for an e-mail address: "Our letter every Friday". */
    private static final Pattern MAIL = Pattern.compile("(?i)\\b(type|name|id|placeholder)\\s*=\\s*[\"']?[^\"'>]{0,30}e-?mail");

    /** A button that is a question or a heading (the parts of a page that open on a tap): its text stays. */
    private boolean question(int i) {
        if (cur.length() > 0) return false;
        int k = after[i] - 1;
        if (k <= i || to[i] >= from[k]) return false;
        if (rank(top.tag) > 0) return true;
        return from[k] - to[i] < 600 && html.substring(to[i], from[k]).replaceAll("<[^<>]*+>", " ").trim().matches("(?s)\\S+\\s+\\S+\\s.*\\?");
    }

    private int skipTo(String t, int i) {
        for (int k = i + 1; k < n && k < i + 20; k++) if (close[k] && name[k].equals(t)) return k;
        return i;
    }

    /** A small raised sign: the number of a note is left out, km² stays; the tag to go on from. */
    private int sup(int i) {
        int e = skipTo("sup", i);
        if (e == i || from[e] - to[i] > 400) return i;
        String in = html.substring(to[i], from[e]), s = Reading.entities(in.replaceAll("<[^<>]*+>", "")).trim();
        if (in.contains("<a") && s.length() < 24 || s.matches("\\[?\\d{1,3}\\]") || s.matches("\\*{1,3}")) return e;
        if ((s.equals("2") || s.equals("3")) && cur.length() > 0 && Character.isLetter(cur.charAt(cur.length() - 1))) {
            cur.append(s.equals("2") ? '²' : '³');
            return e;
        }
        return i;
    }

    /** Elements whose end tag may be left out: a new paragraph ends the last one, a new list item the item before it. */
    private void implied(String t, Map<String, int[]> open) {
        if (top.tag.equals("p") || rank(top.tag) > 0 && rank(t) > 0) pop(top, open);
        String ends, stops;
        switch (t) {
            case "li": ends = " li "; stops = " ul ol menu table "; break;
            case "dt": case "dd": ends = " dt dd "; stops = " dl table "; break;
            case "tr": ends = " tr "; stops = " table "; break;
            case "td": case "th": ends = " td th "; stops = " tr table "; break;
            default: return;
        }
        int steps = 0;
        for (Node x = top; x.parent != null && steps++ < 1000; x = x.parent) {
            if (ends.contains(" " + x.tag + " ")) {
                pop(x, open);
                return;
            }
            if (stops.contains(" " + x.tag + " ")) return;
        }
    }

    private void pop(Node x, Map<String, int[]> open) {
        while (true) {
            Node was = top;
            open.get(was.tag)[0]--;
            top = was.parent;
            if (was == x) return;
        }
    }

    private void push(String t, int i, Map<String, int[]> open) {
        Node x = new Node();
        x.parent = top;
        x.tag = t;
        x.cls = attr(i, "class");
        x.id = attr(i, "id");
        x.role = attr(i, "role").toLowerCase(Locale.ROOT);
        if (book) x.type = attr(i, "epub:type");
        else x.hidden = HIDDEN.matcher(html.substring(from[i], to[i])).find();
        x.article = top.article != null ? top.article : t.equals("article") ? x : null;
        x.main = top.main != null ? top.main : t.equals("main") || x.role.equals("main") ? x : null;
        x.list = LISTS.contains(t) ? x : top.list;
        boolean fresh = LISTS.contains(t) || rank(t) > 0 || t.equals("blockquote");
        x.row = t.equals("tr") ? x : fresh ? null : top.row;
        x.cell = t.equals("td") || t.equals("th") ? x : fresh ? null : top.cell;
        x.item = t.equals("li") ? x : fresh || t.equals("p") ? null : top.item;
        x.picture = t.equals("figure") || top.picture && !LISTS.contains(t) && !t.equals("blockquote") && !t.equals("pre");
        nodes.add(x);
        open.computeIfAbsent(t, k -> new int[1])[0]++;
        top = x;
    }

    /** Text of the page up to the next tag: its signs decoded, a line's end in the page's source a space. */
    private void text(int a, int b, boolean pre) {
        for (int i = a; i < b; i++) {
            char c = html.charAt(i);
            if (c == '&') {
                int e = i + 1;
                while (e < b && e - i < 34 && (Character.isLetterOrDigit(html.charAt(e)) || html.charAt(e) == '#')) e++;
                String s = e < b && html.charAt(e) == ';' ? Reading.entity(html.substring(i + 1, e)) : null;
                if (s != null) {
                    for (int k = 0; k < s.length(); k++) sign(s.charAt(k), false);
                    i = e;
                    continue;
                }
            }
            sign(c, pre);
        }
    }

    private void sign(char c, boolean pre) {
        if (Text.unseen(c)) return;
        int l = cur.length();
        if (Character.isWhitespace(c) || Character.isSpaceChar(c) || c < ' ') {
            apart = 0;
            beside.append(' ');
            if (pre && c == '\n') cur.append('\n');
            else if (l > 0 && cur.charAt(l - 1) != ' ' && cur.charAt(l - 1) != '\n') cur.append(' ');
            return;
        }
        if (Character.isLetterOrDigit(c)) {
            // Anna Berg|12. Mai; but du|sche: some editors cut a word into two spans
            if (apart == 2 && l > 0 && (Character.isLetterOrDigit(cur.charAt(l - 1)) && !(Character.isLetter(cur.charAt(l - 1)) && Character.isLowerCase(c))
                    || ".,:;!?)“".indexOf(cur.charAt(l - 1)) >= 0)) cur.append(' ');
            letters++;
            // a link that never ends is none (its end tag was forgotten)
            if (link && ++linkRun < 800) {
                linked++;
                if (homeward) named++;
            }
        }
        apart = 0;
        cur.append(c);
        if (!link || linkRun >= 800) beside.append(c);
    }

    /** One line break is a new line of the paragraph (a poem, an address), two are a new paragraph. */
    private void br() {
        int l = cur.length();
        while (l > 0 && cur.charAt(l - 1) == ' ') l--;
        cur.setLength(l);
        if (l == 0) return;
        if (cur.charAt(l - 1) == '\n') flush();
        else cur.append('\n');
    }

    private int flushed;

    private void flush() {
        String s = cur.toString().replaceAll(" *\n *", "\n").trim();
        cur.setLength(0);
        // a <pre> with empty lines: its paragraphs
        String[] parts = s.contains("\n\n") ? s.split("\n{2,}") : new String[]{s};
        for (String p : parts) {
            if (p.isEmpty()) continue;
            Block b = new Block();
            b.node = top;
            b.text = p;
            b.letters = parts.length == 1 ? letters : p.length();
            b.linked = parts.length == 1 ? linked : 0;
            b.named = parts.length == 1 ? named : 0;
            b.beside = b.linked > 0 ? beside.toString() : null;
            b.words = words(p);
            if (b.words == 0 && !book && p.length() < 3) continue;       // "|", "»"
            blocks.add(b);
            flushed += p.length();
        }
        beside.setLength(0);
        letters = 0;
        linked = 0;
        named = 0;
        linkRun = 0;
    }

    /** Words and numbers, as they stand between spaces. */
    private static int words(String s) {
        int w = 0;
        boolean in = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) in = false;
            else if (!in && Character.isLetterOrDigit(c)) {
                in = true;
                w++;
            }
        }
        return w;
    }

    private static final String END = ".!?…:";

    /** It ends as a sentence does („Nirgends.“). */
    private static boolean ended(String s) {
        int i = s.length() - 1;
        while (i > 0 && "\"“”»«'’‘)]".indexOf(s.charAt(i)) >= 0) i--;
        return i >= 0 && (END.indexOf(s.charAt(i)) >= 0 || i < s.length() - 1 && ",–-".indexOf(s.charAt(i)) >= 0);
    }

    // ------------------------------------------------------------------ rows and items

    /** Cells of one row are one line (Montag, 8 bis 12 Uhr); the pieces of a list item too (250 g | Mehl). */
    private void merge() {
        List<Block> out = new ArrayList<>();
        for (int i = 0; i < blocks.size(); ) {
            Block b = blocks.get(i);
            int e = i + 1;
            if (b.node.row != null) {
                while (e < blocks.size() && blocks.get(e).node.row == b.node.row) e++;
                Block row = row(blocks.subList(i, e), b.node.row);
                if (row != null) out.add(row);
                else out.addAll(blocks.subList(i, e));
            } else if (b.node.item != null) {
                while (e < blocks.size() && blocks.get(e).node.item == b.node.item && b.words < 12 && !ended(b.text) && !b.text.contains("\n")) {
                    Block x = blocks.get(e++);
                    b.besides(x);
                    b.text += " " + x.text;
                    b.words += x.words;
                    b.letters += x.letters;
                    b.linked += x.linked;
                }
                b.node = b.node.item;
                out.add(b);
            } else {
                // "Montag" | "8 bis 12 Uhr" in a list of names and what belongs to them; two meanings of one word stay apart
                Block x = e < blocks.size() ? blocks.get(e) : null, y = e + 1 < blocks.size() ? blocks.get(e + 1) : null;
                if (!book && x != null && b.node.tag.equals("dt") && x.node.tag.equals("dd") && x.node.parent == b.node.parent && b.words < 12 && x.words < 12
                        && !(y != null && y.node.tag.equals("dd") && y.node.parent == x.node.parent) && !ended(x.text) && !b.text.contains("\n") && !x.text.contains("\n")) {
                    b.besides(x);
                    b.text += (ended(b.text) ? " " : ", ") + x.text;
                    b.words += x.words;
                    b.letters += x.letters;
                    b.linked += x.linked;
                    b.node = x.node;
                    e++;
                }
                out.add(b);
            }
            i = e;
        }
        blocks = out;
    }

    private static Block row(List<Block> in, Node tr) {
        Block r = new Block();
        r.node = tr;
        StringBuilder s = new StringBuilder();
        Node cell = null;
        int cells = 0, inCell = 0;
        r.text = "";
        for (Block b : in) {
            if (b.node.cell != cell) {
                cells++;
                inCell = 0;
            }
            inCell += b.words;
            if (inCell > 12 || r.words + b.words > 60) return null;       // a table that only arranges the page
            if (s.length() > 0) s.append(b.node.cell == cell || ".,:;!?".indexOf(s.charAt(s.length() - 1)) >= 0 ? " " : ", ");
            cell = b.node.cell;
            s.append(b.text.replace('\n', ' '));
            r.besides(b);
            r.text = s.toString();
            r.words += b.words;
            r.letters += b.letters;
            r.linked += b.linked;
        }
        return cells < 2 ? null : r;
    }

    // ------------------------------------------------------------------ what is the page's text

    private static final Pattern COOKIES = Pattern.compile("(?iu)(verwende\\p{L}*|nutz\\p{L}*|setz\\p{L}*|uses?|using|nutzung von|use of)\\s+(\\S+\\s+){0,4}\\p{L}*cookies?"
                    + "|partner\\p{L}*\\s+(\\S+\\s+){0,3}(speicher|stor|access)\\p{L}*\\s+(\\S+\\s+){0,12}cookies?"),
            CONSENTS = Pattern.compile("(?iu)website|webseite|seite|\\bsite|erlebnis|experience|datenschutz|privacy|zustimm|stimmen sie|akzeptier"
                    + "|einverstanden|accept|agree|partner|analys|personalis|techn"),
            /** This page speaks of itself; a text about cookies does not ("Fast jede Website verwendet Cookies"). */
            OURS = Pattern.compile("(?iu)(?<!\\p{L})(wir|uns|unser\\p{L}*|diese[rs]?|ihr erlebnis|we|our|us|this|by (using|continuing|clicking))(?!\\p{L})"),
            /** A heading or line before a list of links to other pages. */
            ELSEWHERE = Pattern.compile("(?iu)(lesen sie|mehr zu|mehr zum|weitere|auch interess|ähnliche|verwandte|siehe auch|read (also|more)|see also|related|more (on|from|about)|you may).*"),
            /** Of these a list is of other pages, whatever stands beside its links. */
            OTHERS = Pattern.compile("(?iu)((weitere|ähnliche|verwandte|andere|neue(ste)?|letzte|beliebte|meistgelesene?)( \\S{1,20})? (artikel|beiträge|themen|nachrichten|meldungen|links|seiten|infos"
                    + "|informationen|rezepte|produkte|texte|kurse|angebote)|auch interess|das könnte|mehr (zum thema|dazu|artikel|aus|von)|meistgelesen|passend dazu|siehe auch|zum weiterlesen"
                    + "|related( (articles|posts|stories|links|content|topics|news|pages))?\\W*$|see also|read (also|more|next)|more (on|from|about|stories|news)|you may|you might|most (read|popular)|latest|recommended).*"),
            /** Short lines that belong to the page, not to its text. */
            CONTROLS = Pattern.compile("(?iu)(teilen|drucken|speichern|merken|anzeige|werbung|advertisement|menü|menu|suchen?|search|schließen|close|weiterlesen|mehr|mehr (lesen|anzeigen|erfahren)"
                    + "|weitersagen|nach oben|zum seitenanfang|seitenanfang|back to top|kommentieren|antworten|zitieren|melden|gefällt mir|folgen|reply|like|share|print|save|follow"
                    + "|read more|show more|load more|log ?in|sign (in|up)|subscribe|anmelden|registrieren|abmelden|wird geladen|loading|wird geladen …|bearbeiten|edit"
                    + "|bild|foto|video|audio|artikel (anhören|teilen|drucken|merken)|listen to (this )?article|skip to (main )?content|zum inhalt( springen)?)[.:…]*"),
            COUNTS = Pattern.compile("(?iu)(beiträge|posts|aufrufe|views|registriert( seit)?|joined|(mitglied|dabei) seit|likes|antworten|kommentare|comments|replies|lesezeit|lesedauer|reading time"
                    + "|seite \\d+ von|page \\d+ of|gehe zu seite|go to page)\\b\\W*[\\d(].*|\\(?\\d+ (kommentare?|antworten|likes?|views|aufrufe|shares|comments?|replies|bewertungen|reviews|min(\\.|uten)? (lesezeit|lesedauer)|min(ute)?s? read)\\)?"
                    + "|(©|copyright|\\(c\\)).*|(.{0,60}\\W)?(last (modified|updated|changed)|letzte (änderung|aktualisierung)|zuletzt (geändert|aktualisiert))( am| on)?:?\\s.{0,40}\\d.*|all(e)? (rechte vorbehalten|rights reserved)\\W*|(foto|bild|fotos|bilder|photo|image)s?: .{1,60}");

    /** Votes, the length of a film. */
    private static final Pattern NUMBER = Pattern.compile("[-+]?[\\d.,]{1,6}|\\d{1,2}:\\d{2}(:\\d{2})?");

    /** The labels of a page's foot, and of the button under a question about cookies. */
    private static final Pattern FOOT = Pattern.compile("(?iu)(impressum|datenschutz(erklärung|hinweise?)?|barrierefreiheit|nutzungsbedingungen|agb|imprint|privacy( policy| notice)?"
                    + "|terms( of (use|service)| (and|&) conditions)?|cookie[- ]?(einstellungen|settings|policy)|(powered by|alle zeiten sind|all times are|©|copyright) .*)"),
            SIGNED = Pattern.compile("(?iu)(powered by|alle zeiten sind|all times are|©|copyright) .*"),
            AGREE = Pattern.compile("(?iu)(ja, )?(ich )?(bin )?((alle(n|s)? )?(cookies )?(akzeptieren|annehmen|zulassen|erlauben|zustimmen)|(alle )?ablehnen|einverstanden|(zustimmen|einwilligen)( und .{2,20})?|(i )?(accept|agree)( all)?( cookies)?|allow all( cookies)?|reject all|got it)[!.]?");

    private void choose() {
        for (int i = nodes.size() - 1; i > 0; i--) nodes.get(i).parent.tools += nodes.get(i).tools;
        sums(null);
        structure();
        sums(null);
        ends();
        sums(null);
        hints();
        List<Block> all = new ArrayList<>();
        for (Block b : blocks) {
            if (b.node.junk) continue;
            all.add(b);
            if (!b.text.contains("\n") || b.words > 40) continue;
            // "Beiträge: 112" among the lines under a name
            StringBuilder t = new StringBuilder();
            for (String l : b.text.split("\n")) if (words(l) > 6 || !COUNTS.matcher(l).matches()) t.append(t.length() > 0 ? "\n" : "").append(l);
            if (t.length() > 0) b.text = t.toString();
        }
        List<Block> in = region(all);
        sums(in);
        Node home = home(in.size() < all.size());
        keep(in, home, false);
        int plain = 0, links = 0;
        for (Block b : in) {
            if (b.keep) plain += b.words;
            else if (b.linky() && classic(b) && b.words >= 6) links += b.words;
        }
        // a page of headlines (a site's front page): all of it is links
        if (plain < 60 && links > plain) keep(in, home, true);
        headings(in);
        int words = 0;
        boolean sentence = false;
        for (Block b : in) if (b.keep) {
            words += b.words;
            sentence |= isLong(b) || ended(b.text) && b.words > 2;
        }
        // a page that a script would fill has only its title or "Loading"
        if (words < 20 && (!sentence || words < 6)) for (Block b : blocks) b.keep = false;
    }

    /** The letters under each element, of {@code in} (null: of every block that is not left out yet). */
    private void sums(List<Block> in) {
        for (Node x : nodes) x.said = x.own = x.letters = x.linked = x.texts = x.navs = x.forms = x.heads = x.cores = 0;      // not mails: those are of the page itself
        for (Block b : in == null ? blocks : in) {
            if (b.node.junk) continue;
            b.node.letters += b.letters;
            b.node.linked += b.linked;
            if (b.linky()) continue;
            b.node.own += b.letters - b.linked;
            b.node.texts++;
            if (sentence(b)) b.node.said += b.letters;
            int r = b.rank();
            if (r == 1 || r == 2) b.node.heads++;
        }
        for (int i = nodes.size() - 1; i > 0; i--) {
            Node x = nodes.get(i), p = x.parent;
            p.own += x.own;
            p.said += x.said;
            p.letters += x.letters;
            p.linked += x.linked;
            p.texts += x.texts;
            p.heads += x.heads;
            p.navs += x.navs + (x.tag.equals("nav") || x.role.equals("navigation") ? 1 : 0);
            p.forms += x.forms + (x.tag.equals("form") || x.role.equals("search") ? 1 : 0);
            p.cores += x.cores + (x.tag.equals("article") || x.tag.equals("main") ? 1 : 0);
        }
    }

    /** What the page's own tags say is not its text: menus, footers, asides, forms, captions of pictures. */
    private void structure() {
        int all = nodes.get(0).own;
        Set<Node> headed = new HashSet<>();                          // id="kopf" may be the part "Der Kopf"
        for (Block b : blocks) if (b.rank() > 0) above(b.node, headed);
        for (Node x : nodes) {
            if (x.parent == null) continue;
            x.junk = x.parent.junk;
            if (x.junk || !x.closed) continue;                       // one never closed hides nothing
            switch (x.role) {
                case "navigation": case "contentinfo": case "search": case "complementary": case "dialog": case "alertdialog": case "menu": case "menubar":
                    x.junk = true;
                    continue;
                default:
            }
            switch (x.tag) {
                case "nav": case "footer": case "aside": case "dialog": case "search": case "figcaption":
                    x.junk = true;
                    break;
                case "header":
                    // the head of the article has its title and first lines; the head of the site has a menu
                    x.junk = x.article == null && x.main == null && (x.heads == 0 || x.navs > 0 || x.forms > 0 || x.linked * 2 > x.letters);
                    break;
                case "form":
                    // some sites put the whole page into one form
                    x.junk = x.cores == 0 && x.own * 2 < all;
                    break;
                default:
                    if (x.own * 5 < all && x.article == null && x.main == null && siteHead(x))
                        x.junk = x.navs > 0 || x.forms > 0 || x.linked * 2 > x.letters || x.heads == 0 && (x.said == 0 || !headed.contains(x));
            }
        }
        // "One letter every month": the few lines around a field for an e-mail address
        for (Node x : nodes) {
            if (x.mails == 0) continue;
            Node f = null;
            int steps = 0;
            for (Node p = x; p.parent != null && steps++ < 50 && p.texts <= 4 && p.own * 5 < all && p.cores == 0 && !p.tag.equals("article") && !p.tag.equals("main"); p = p.parent) f = p;
            if (f != null) f.junk = true;
        }
        for (Node x : nodes) if (x.parent != null) x.junk |= x.parent.junk;
        // a picture's own words; a table or a quotation may be set as a "figure" too
        blocks.removeIf(b -> b.node.picture);
    }

    /** What its words say: the question about cookies with its button, the foot of the page around "Impressum". */
    private void ends() {
        Node root = nodes.get(0);
        Set<Node> asks = new HashSet<>();
        for (Block b : blocks) if (!b.node.junk && consent(b.text)) for (Node x = b.node; x != null && asks.add(x); ) x = x.parent;
        for (Block b : blocks) if (b.words <= 4 && AGREE.matcher(b.text).matches()) agrees.add(b.node);
        if (!asks.isEmpty()) {
            for (Node a : agrees) {
                Node x = a;
                for (int steps = 0; x.parent != null && !asks.contains(x) && steps < 50; steps++) x = x.parent;
                if (!asks.contains(x)) continue;
                if (x.parent != null && x.cores == 0 && x.article == null && x.said * 10 < root.said * 9) x.junk = true;
            }
        }
        // the largest part around "Impressum" with hardly a sentence in it (two such labels together say more than one)
        List<Node> feet = new ArrayList<>();
        for (Block b : blocks) if (!b.node.junk && b.words <= 12 && b.node.article == null && b.rank() == 0 && foot(b)) feet.add(b.node);
        if (feet.isEmpty()) plainFoot(feet);
        Map<Node, Integer> labels = new HashMap<>();
        for (Node b : feet) {
            int steps = 0;
            for (Node x = b; x != null && steps++ < 50; x = x.parent) labels.merge(x, 1, Integer::sum);
        }
        for (Node b : feet) {
            Node f = null;
            int steps = 0;
            for (Node x = b; x.parent != null && steps++ < 50 && x.said * (labels.getOrDefault(x, 1) > 1 ? 3 : 5) < root.said && x.heads == 0 && x.cores == 0
                    && x.own * 3 < root.own; x = x.parent) f = x;
            if (f != null) f.junk = true;
        }
        for (Node x : nodes) if (x.parent != null) x.junk |= x.parent.junk;
    }

    /** "Impressum" as a link, "© 2026", or several such labels in one line; "Datenschutz" may be a topic of a course. */
    private static boolean foot(Block b) {
        int labels = 0;
        for (String p : b.text.split("\\s*[|·•\n]\\s*")) if (FOOT.matcher(p.trim()).matches()) {
            labels++;
            if (b.linked > 0 || SIGNED.matcher(p.trim()).matches()) return true;
        }
        return labels > 1;
    }

    /** Labels without links (a script makes them) at the end of the page, "Impressum" one of several. */
    private void plainFoot(List<Node> feet) {
        List<Node> found = new ArrayList<>();
        boolean imprint = false;
        for (int i = blocks.size() - 1; i >= 0; i--) {
            Block b = blocks.get(i);
            if (b.node.junk) continue;
            if (b.rank() > 0 || sentence(b) || b.words > 12) break;
            if (b.node.article != null || !FOOT.matcher(b.text).matches()) continue;
            found.add(b.node);
            imprint |= b.text.equalsIgnoreCase("impressum") || b.text.equalsIgnoreCase("imprint");
        }
        if (imprint && found.size() > 1) feet.addAll(found);
    }

    private static boolean siteHead(Node x) {
        if (SITE_HEAD.contains(x.id.toLowerCase(Locale.ROOT))) return true;
        for (String s : x.cls.toLowerCase(Locale.ROOT).split("\\s+")) if (SITE_HEAD.contains(s)) return true;
        return false;
    }

    /** The words of a name: "cookieBanner", "sd-sharing_enabled". */
    private static Set<String> hints(String s) {
        Set<String> out = new HashSet<>();
        int a = 0;
        for (int i = 0; i <= s.length(); i++) {
            boolean letter = i < s.length() && Character.isLetter(s.charAt(i));
            if (letter && (i == a || Character.isLowerCase(s.charAt(i)) || !Character.isLowerCase(s.charAt(i - 1)))) continue;
            if (i > a) out.add(s.substring(a, i).toLowerCase(Locale.ROOT));
            a = letter ? i : i + 1;
        }
        return out;
    }

    private static boolean any(Set<String> a, Set<String> b, Pattern p) {
        for (String s : a) if (b.contains(s) || p.matcher(s).matches()) return true;
        return false;
    }

    /** The first heading under each element, in small letters. */
    private final Map<Node, String> titles = new HashMap<>();
    /** What holds a question about cookies, and what holds a button that answers one. */
    private final Set<Node> consenting = new HashSet<>(), agreeing = new HashSet<>();

    /**
     * What the names of its parts say (class="cookie-banner", "related"). A name on most of the text says nothing
     * ("has-sidebar", "cookies-recipe"), and none is enough alone: what the part holds must fit it, see {@link #kind(Node, int)}.
     */
    private void hints() {
        int all = nodes.get(0).own;
        List<List<Node>> found = Arrays.asList(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Block b : blocks) {
            if (b.node.junk) continue;
            if (b.rank() > 0) {
                String t = " " + b.text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]+", " ").trim() + " ";
                int steps = 0;
                for (Node x = b.node; x != null && steps++ < 50 && titles.putIfAbsent(x, t) == null; ) x = x.parent;
            }
            if (consent(b.text)) above(b.node, consenting);
        }
        for (Node a : agrees) above(a, agreeing);
        Set<Node> under = new HashSet<>();                           // inside a part found already
        for (Node x : nodes) {
            if (x.parent == null || x.junk) continue;
            if (under.contains(x.parent)) {
                under.add(x);
                continue;
            }
            // a heading's or paragraph's own name is made of its words, or says how it looks
            if (!x.closed || x.cls.isEmpty() && x.id.isEmpty() || x.letters == 0 || LINES.contains(x.tag) || x.tag.equals("article") || x.tag.equals("main")) continue;
            int kind = kind(x, all);
            if (kind < 0) continue;
            found.get(kind).add(x);
            under.add(x);
        }
        for (int k = 0; k < 3; k++) {
            int sum = 0;
            for (Node x : found.get(k)) sum += x.own;
            if (k == 2 && sum * 2 >= all) continue;
            for (Node x : found.get(k)) x.junk = true;
        }
        for (Node x : nodes) if (x.parent != null) x.junk |= x.parent.junk;
        // a notice about cookies in a part without such a name; a text about cookies has more to say, and what a site says
        // about its cookies among other things ("Datenschutz") stands under a heading of its own, between other paragraphs
        int notices = 0;
        for (Block b : blocks) if (!b.node.junk && consent(b.text)) notices += b.letters;
        if (notices > 0 && notices * 3 < nodes.get(0).own) {
            Set<Block> out = new HashSet<>();
            boolean begun = false;
            for (Block b : blocks) {
                if (b.node.junk) continue;
                begun |= b.rank() > 0;
                Node p = b.node.parent;
                if (b.node.article == null && consent(b.text) && !(begun && p != null && p.said > b.letters * 2)) out.add(b);
            }
            blocks.removeAll(out);
        }
    }

    private static void above(Node a, Set<Node> to) {
        int steps = 0;
        for (Node x = a; x != null && steps++ < 50; x = x.parent) to.add(x);
    }

    /**
     * What a part is by its names and what it holds: 0 a question about cookies, 1 a menu, 2 something else beside the text
     * (share buttons, a letter to subscribe to, other articles), -1 the page's own text, or not sure.
     */
    private int kind(Node x, int all) {
        boolean small = x.own * 5 < all * 2, outside = x.article == null && x.main == null;
        boolean cookie = false, banner = false, menu = false, extra = false, built = false, place = false, plain = false, ad = false;
        Set<String> extras = new HashSet<>();
        String title = titles.getOrDefault(x, "");
        String[] names = (x.cls + " " + x.id).trim().split("\\s+");
        for (String s : names) {
            Set<String> h = hints(s);
            boolean c = any(h, CONSENT, CONSENT_NAME), e = any(h, EXTRA, EXTRA_NAME);
            cookie |= c;
            menu |= any(h, MENU, MENU_NAME);
            extra |= e;
            if (!c && !e) continue;
            // the name of a subject: "share-your-food" and any name whose word the part's own heading has
            boolean own = false, made = true, two = false;
            for (String w : h) {
                boolean known = CONSENT.contains(w) || CONSENT_NAME.matcher(w).matches() || EXTRA.contains(w) || EXTRA_NAME.matcher(w).matches();
                if (known && title.contains(" " + w + " ")) own = true;
                if (!known && w.length() > 2 && !BUILT.contains(w)) made = false;
                if (c && (NOTICES.contains(w) || w.length() > 8 && CONSENT.contains(w))) banner = true;
                if (PLACES.contains(w)) place = true;
                if (EXTRA.contains(w)) extras.add(w);
                if (!s.equals(x.id) && !own) {
                    plain |= PLAIN.contains(w);
                    ad |= ADS.contains(w);
                }
                two |= EXTRA_NAME.matcher(w).matches();
            }
            if (e && (made || two) && !own) built = true;
        }
        if (cookie && (small || consenting.contains(x) && x.own < 4000)
                && (agreeing.contains(x) || outside && consenting.contains(x) || banner && (x.tools > 0 || x.linked > 0 || x.said == 0))) return 0;
        if (menu && x.linked * 5 >= x.letters * 2) return 1;
        if (!extra || !small) return -1;
        if (!built) return x.linked * 2 >= x.letters || x.tools > 0 && x.said == 0 ? 2 : -1;
        return x.linked * 5 >= x.letters || x.tools > 0 || x.hidden || extras.size() > 1 || x.said == 0 && x.letters < 80 || place && outside
                || plain && x.linked > 0 || ad && x.texts <= 2 && x.letters < 250 ? 2 : -1;
    }

    private static boolean consent(String s) {
        if (s.length() >= 1500) return false;
        // asked of every paragraph: the long search only where the word is
        boolean word = false;
        for (int i = 3; i < s.length() && !word; i++) word = (s.charAt(i) == 'k' || s.charAt(i) == 'K') && s.regionMatches(true, i - 3, "cookie", 0, 6);
        return word && COOKIES.matcher(s).find() && CONSENTS.matcher(s).find() && OURS.matcher(s).find();
    }

    /** The articles that are the page's text, when it is made of them ({@link #region}). */
    private final Set<Node> articles = new HashSet<>();

    /**
     * The page's article when it marks one that holds half of its text or more, with the other articles that belong to it
     * (a recipe: one for the ingredients, one for the method; the answers of a forum); else its main part, else everything.
     */
    private List<Block> region(List<Block> all) {
        Map<Node, Integer> size = new java.util.LinkedHashMap<>();
        Map<Node, int[]> links = new HashMap<>();                    // letters, those in links, whether its title is a link
        int sum = 0, main = 0;
        for (Block b : all) {
            Node a = b.node.article;
            if (a != null) {
                int[] k = links.computeIfAbsent(a, x -> new int[3]);
                k[0] += b.letters;
                k[1] += b.linked;
                if (k[2] == 0 && b.rank() > 0) k[2] = b.linky() ? 2 : 1;
            }
            if (b.linky()) continue;
            sum += b.letters;
            if (a != null) size.merge(a, b.letters, Integer::sum);
            if (b.node.main != null) main += b.letters;
        }
        Node best = null;
        for (Map.Entry<Node, Integer> e : size.entrySet())
            if (e.getValue() * 2 >= sum && (best == null || e.getValue() > size.get(best))) best = e.getKey();
        List<Block> out = new ArrayList<>();
        if (best == null) {
            if (main == 0 || main * 2 < sum) return all;
            for (Block b : all) if (b.node.main != null) out.add(b);
            return out;
        }
        // articles of the same kind beside it (a forum); others of the same part of the page, but no teasers (a title that
        // leads to another page) and no comments
        String kind = kind(best);
        Map<Node, Boolean> beside = new HashMap<>();
        for (Node a : links.keySet()) {
            int[] k = links.get(a);
            boolean same = a == best || a.parent == best.parent && !kind.isEmpty() && kind.equals(kind(a));
            boolean part = !same && (a.parent == best.parent || a.main != null && a.main == best.main) && k[2] != 2 && k[1] * 5 <= k[0] && !comment(a);
            if (same || part) articles.add(a);
            beside.put(a, part);
        }
        boolean several = beside.containsValue(true);
        int first = -1, title = -1;
        for (int i = 0; i < all.size(); i++) {
            Block b = all.get(i);
            boolean own = articles.contains(b.node.article);
            if (own && first < 0) first = i;
            if (first < 0 && b.rank() == 1) title = i;
            // what stands between and around the parts of a page made of several, and what follows the article in the main part
            if (own || b.node.article == null && first >= 0 && b.node.main != null && b.node.main == best.main && !comment(b.node) && (several || !b.linky())) out.add(b);
        }
        // the title above the article, with what stands between them
        for (int i = first - 1; title >= 0 && i >= title; i--) {
            Block b = all.get(i);
            if (i == title || b.node.article == null && (b.node.main != null || sentence(b))) out.add(0, b);
        }
        return out;
    }

    /** In a part named "comments" (that stands beside the article). */
    private static boolean comment(Node a) {
        int steps = 0;
        for (Node x = a; x.parent != null && !x.tag.equals("main") && steps++ < 50; x = x.parent) {
            for (String w : hints(x.cls + " " + x.id)) if (COMMENTS.contains(w)) return true;
        }
        return false;
    }

    private static String kind(Node x) {
        return x.cls.replaceAll("\\d+", "").trim();
    }

    /**
     * The part of the page where its text is: the innermost element with three quarters of the text that is no link
     * (nine tenths in what the page itself marks as its article or main part: {@code marked}).
     * Parts of one kind (the posts of a forum, the sections of a page) belong together.
     */
    private Node home(boolean marked) {
        Node root = nodes.get(0), h = root;
        if (root.own > 0) for (Node x : nodes) if (x.own * 20 >= root.own * (marked ? 18 : 15)) h = x;
        while (h.parent != null) {
            if (PARTS.contains(h.tag) || h.texts < 2 || h.own * 20 < root.own * 19 && twins(h)) h = h.parent;
            else break;
        }
        for (Node x : nodes) x.home = x == h || articles.size() > 1 && articles.contains(x) || x.parent != null && x.parent.home;
        return h;
    }

    private boolean twins(Node h) {
        for (Node x : nodes) if (x != h && x.parent == h.parent && x.tag.equals(h.tag) && x.own > 0 && !x.junk && kind(x).equals(kind(h))
                && (!kind(h).isEmpty() || x.id.isEmpty() && h.id.isEmpty())) return true;
        return false;
    }

    private static boolean within(Node x, Node part) {
        for (int steps = 0; x != null && steps < 50; steps++, x = x.parent) if (x == part) return true;
        return false;
    }

    private static boolean classic(Block b) {
        return CLASSIC.contains(b.node.tag);
    }

    /** A block that is a sentence or more, not a label: six words (in a div, whose text may be anything, a whole sentence). */
    private static boolean isLong(Block b) {
        return b.words >= 6 && (classic(b) || b.words >= 10 || ended(b.text));
    }

    /** A sentence, not a label ("Mein Konto"). */
    private static boolean sentence(Block b) {
        return !b.linky() && (b.words >= 10 || b.words > 1 && ended(b.text) && !b.text.endsWith(":"));
    }

    private void keep(List<Block> in, Node home, boolean links) {
        // before the page's title there are only labels: a menu without links, the name of the site
        int title = -1, before = 0, all = 0;
        for (int i = 0; i < in.size(); i++) {
            if (title < 0 && in.get(i).rank() == 1) {
                title = i;
                before = all;
            }
            if (sentence(in.get(i))) all += in.get(i).letters;
        }
        if (before * 4 > all) title = -1;
        Set<Node> mixed = new HashSet<>(), told = new HashSet<>();     // lists that are text; those announced by "…:"
        for (Block b : in) if (b.group() != null && b.group().linked * 2 < b.group().letters) mixed.add(b.group());
        for (int i = 1; i < in.size(); i++) {
            Block b = in.get(i), p = in.get(i - 1);
            if (b.group() != null && b.group() != p.group() && p.text.endsWith(":") && !p.linky() && !ELSEWHERE.matcher(p.text).lookingAt())
                told.add(b.group());
        }
        // a list whose points say something beside their links ("Anna Berg (1920–1999), Ärztin"), if it is not one of other pages
        Map<Node, int[]> points = new HashMap<>();
        for (int i = 0; i < in.size(); i++) {
            Block b = in.get(i);
            Node l = b.group();
            if (l == null) continue;
            int[] k = points.computeIfAbsent(l, x -> new int[4]);
            if (k[0]++ == 0 && i > 0 && OTHERS.matcher(in.get(i - 1).text).lookingAt()) k[3] = 1;
            if (says(b) > 0) k[1]++;
            if (button(b)) k[2]++;
        }
        for (Map.Entry<Node, int[]> e : points.entrySet()) if (e.getValue()[3] == 0 && e.getValue()[1] * 3 >= e.getValue()[0] * 2) mixed.add(e.getKey());
        for (int i = 0; i < in.size(); i++) {
            Block b = in.get(i);
            if (b.rank() > 0) continue;                              // see headings
            boolean here = b.node.home;
            Node l = b.group();
            if (b.linky()) b.keep = links ? classic(b) && b.words >= 6 : here && !button(b) && (l != null ? mixed.contains(l) || told.contains(l) : speaks(in, i));
            else if (isLong(b)) b.keep = here || classic(b) || beside(b, home);
            else if (i < title && !sentence(b) && b.node.row == null) b.keep = false;
            else if (b.words < 8 && b.linked == 0 && OTHERS.matcher(b.text).matches() && (i + 1 == in.size() || in.get(i + 1).linky())) b.keep = false;
            else if (NUMBER.matcher(b.text).matches() && !classic(b) && b.group() == null) b.keep = false;
            else if (b.words < 10 && !b.text.contains("\n") && button(b)) b.keep = here && b.linked == 0 && word(in, i, points.get(l));
            else b.keep = here;
        }
        // a short sentence next to a kept one of the same part ("Wirklich?" under the first lines)
        for (int i = 0; i < in.size(); i++) {
            Block b = in.get(i);
            if (b.keep || b.linky() || b.rank() > 0 || !classic(b) || !ended(b.text) || button(b)) continue;
            b.keep = i > 0 && in.get(i - 1).keep && in.get(i - 1).node.parent == b.node.parent
                    || i + 1 < in.size() && in.get(i + 1).keep && in.get(i + 1).node.parent == b.node.parent;
        }
    }

    private static boolean button(Block b) {
        return CONTROLS.matcher(b.text).matches() || COUNTS.matcher(b.text).matches();
    }

    /** What stands beside a link in a list of other pages: "12. Mai 2026", "5 Kommentare". */
    private static final Set<String> ASIDE = set("uhr von by am um vor ago hour hours day days stunde stunden tag tagen minute minuten minutes min read kommentar kommentare comments views "
            + "aufrufe seite page pdf kb mb neu new the in on at stand januar februar märz april mai juni juli august september oktober november dezember jan feb mär apr jun jul aug sep sept "
            + "okt nov dez january february march may june july october december mar oct dec montag dienstag mittwoch donnerstag freitag samstag sonntag monday tuesday wednesday "
            + "thursday friday saturday sunday mehr more lesen weiterlesen");

    /** How many words of its own it has, outside its links. */
    private static int says(Block b) {
        if (b.beside == null) return b.words;
        int n = 0;
        for (String w : b.beside.toLowerCase(Locale.ROOT).split("[^\\p{L}]+")) if (w.length() > 1 && !ASIDE.contains(w)) n++;
        return n;
    }

    /** What a link asks to do: "Read the full story.", "Klicken Sie hier." */
    private static final Pattern CALL = Pattern.compile("(?iu)(lesen sie|mehr|klicken|hier|jetzt|zur?|zum|weiter|read|click|learn|find out|see|view|download|sign|subscribe|shop|buy|discover|here|back"
            + "|abonnieren|anmelden|bestellen|zurück)\\b.*");

    /** A paragraph that is mostly a link, but a sentence of the text ("Whales sing louder, a study says."), not "See also: …". */
    private static boolean speaks(List<Block> in, int i) {
        Block b = in.get(i);
        if (!classic(b) || !ended(b.text) || b.text.endsWith(":") || ELSEWHERE.matcher(b.text).lookingAt()) return false;
        if (says(b) > 0) return true;
        // all of it a link: a sentence that goes on from the one or the heading before it
        Block p = i > 0 ? in.get(i - 1) : null;
        return b.words >= 3 && p != null && !p.linky() && (p.rank() > 0 || sentence(p)) && p.node.parent == b.node.parent && !CALL.matcher(b.text).matches();
    }

    /** Buttons whose words a text for learners may well be about. */
    private static final Pattern VERBS = Pattern.compile("(?iu)(teilen|drucken|speichern|merken|suchen?|schließen|antworten|melden|folgen|kommentieren|zitieren|anmelden|abmelden|bearbeiten"
            + "|search|close|reply|like|share|print|save|follow|edit)");

    /** "speichern", "teilen": a word of a list of words, not a button that lost its link. {@code list}: its points, those with words of their own, buttons. */
    private static boolean word(List<Block> in, int i, int[] list) {
        Block b = in.get(i);
        if (b.text.chars().anyMatch(c -> c >= '0' && c <= '9')) return false;
        // who writes "Suchen, Drucken, Speichern" as a list of words gives it no class; who builds a row of buttons does
        if (list != null) return list[2] < list[0] || list[0] > 4 || list[0] > 2 && b.group().cls.isEmpty() && b.node.cls.isEmpty();
        boolean verb = VERBS.matcher(b.text).matches();
        if (verb && b.node.tag.equals("p") && b.node.cls.isEmpty()) return true;
        int near = 0;
        for (int k = i - 1; k <= i + 1; k += 2) {
            if (k < 0 || k >= in.size()) continue;
            Block x = in.get(k);
            if (x.node.parent == b.node.parent && x.node.tag.equals(b.node.tag) && x.rank() == 0 && x.words < 4 && x.linked == 0 && !ended(x.text) && !button(x)) near++;
        }
        return near == 2 || near == 1 && verb;
    }

    /** Its part stands beside the text's (the first lines in a part of their own above it). */
    private static boolean beside(Block b, Node home) {
        return home.parent != null && home.parent.parent != null && (b.node == home.parent || b.node.parent == home.parent);
    }

    /** A heading stays when text follows it, not only links or the next heading. */
    private static void headings(List<Block> in) {
        int next = 0;                    // the rank of the kept heading that follows, 9: text, 0: nothing
        Block follow = null, before = null;
        for (int i = in.size() - 1; i >= 0; i--) {
            Block b = in.get(i);
            int r = b.rank();
            if (r > 0) {
                boolean here = b.node.home;
                boolean fits = (here || classic(b) && b.words >= 2 || r == 1) && b.named * 2 <= b.letters;
                // two headings in a row are one in two lines ("Kapitel 3", "Der Brief")
                boolean pair = next == r && before == follow && follow != null && follow.node.parent == b.node.parent;
                b.keep = fits && (next > r || pair) && (!b.linky() || r == 1 || follow != null && follow.rank() == 0 && within(follow.node, b.node.parent));
                if (b.keep) next = r;
            } else if (b.keep) next = 9;
            if (b.keep) follow = b;
            before = b;
        }
    }

    // ------------------------------------------------------------------ the text

    private String join() {
        StringBuilder out = new StringBuilder();
        Block last = null;
        for (Block b : blocks) {
            // a title may stand twice (in the page's head and over the text); a line said twice is a refrain
            if (!b.keep || last != null && !book && last.rank() + b.rank() > 0 && last.text.equals(b.text)) continue;
            if (last != null) out.append(together(last, b) ? "\n" : "\n\n");
            out.append(b.text);
            last = b;
        }
        return out.toString();
    }

    /** Short lines of one list or table stand under one another without a gap. */
    private static boolean together(Block a, Block b) {
        if (a.node.list == null || a.node.list != b.node.list || a.words > 12 || b.words > 12) return false;
        String t = b.node.tag;
        return t.equals("tr") && a.node.tag.equals("tr") || t.equals("li") && a.node.tag.equals("li") || t.equals("dd");
    }
}
