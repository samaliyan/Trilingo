package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a word means, explained in its own language (like a monolingual dictionary), plus a picture and its
 * pronunciation. Sources (free, no key): English — dictionaryapi.dev and English Wiktionary; German and
 * Persian — German / Persian Wiktionary; pictures — German Wiktionary (chosen to show the meaning) or Wikipedia.
 * This class builds the request URLs and reads the answers. Pure Java.
 */
final class Meaning {
    static final class Sense {
        final String pos, text, example;
        /** How the meaning is used ("colloquial", "formal", "Austrian"…); "" for plain use. */
        final String label;
        /** The English words of this meaning (German Wiktionary's translation table: Bank [1] bench); may be empty. */
        final Set<String> english = new LinkedHashSet<>();

        Sense(String pos, String text, String example) {
            this(pos, text, example, "");
        }

        Sense(String pos, String text, String example, String label) {
            this.pos = pos;
            this.text = text;
            this.example = example == null ? "" : example;
            this.label = label == null ? "" : label;
        }
    }

    final Lang lang;
    final String word;
    final List<Sense> senses = new ArrayList<>();
    final List<String> synonyms = new ArrayList<>(), antonyms = new ArrayList<>(), family = new ArrayList<>();
    /** Words made from this one by word kind ("Noun", "Verb", "Adjective", "Adverb"; "" unknown), German only. */
    final Map<String, List<String>> related = new LinkedHashMap<>();
    /** Pronunciation: IPA text (may be empty) and sound file URLs (best first). */
    String ipa = "";
    final List<String> audio = new ArrayList<>();
    /** English: the British and the American pronunciation, each with its recording ("" when there is none). */
    String ipaUk = "", ipaUs = "", audioUk = "", audioUs = "";
    /** Wiktionary's British and American recordings (Wikimedia Commons), when the dictionary's cannot be played. */
    String audioUkAlt = "", audioUsAlt = "";
    /** Words this one is often used with ("make a decision", "ein Haus bauen"). */
    final List<String> collocations = new ArrayList<>();
    /** Where the word comes from, in one sentence ("" when unknown). */
    String origin = "";
    /** Picture: a Wikimedia Commons file name (or a full URL), its caption, and where it was found. */
    String image = "", imageCaption = "", imageSource = "";
    /** A search for the picture failed (no answer): this meaning is not kept, so the next look tries again. */
    boolean incomplete;
    /** When this meaning was loaded (ms; 0: not set): a Pixabay picture's address works for 24 hours only. */
    long loadedAt;
    /**
     * The explanations in the dictionary's order, when they were put in another for a chosen meaning ("put on"
     * as wear); null otherwise. The picture is looked for with these (see MeaningSource.loadPicture).
     */
    List<Sense> pictureSenses;
    /**
     * When the meaning is not the word's own entry, what it is instead ("Meaning of Assistentin", "From
     * Wikipedia", "The words of this sentence"); "" for the word's own meaning. Kind: one of NOTE_*.
     */
    String note = "", noteWord = "";
    /** The headings of an English page's translation tables with their words ({@link EnglishPage#glosses}). */
    final Map<String, Set<String>> glosses = new LinkedHashMap<>();
    /** So many of the first explanations are the app's own ({@link SmallWords}). */
    int byApp;
    static final String NOTE_NUMBER = "number";
    // NOTE_ENGLISH and NOTE_TRANSLATION are not made by MeaningSource now (the meaning section stays in the
    // word's own language); the screen still knows how to show them.
    static final String NOTE_BASE = "base", NOTE_WIKIPEDIA = "wikipedia", NOTE_ENGLISH = "english", NOTE_WORDS = "words",
            NOTE_TRANSLATION = "translation";

    /** Where the explanations shown come from, for the line under them: see {@link #sourceOf}. */
    static final String SOURCE_EN = "en", SOURCE_WIKTIONARY = "wiktionary", SOURCE_WIKIPEDIA = "wikipedia",
            SOURCE_APP = "app";

    /**
     * The source of a meaning with {@code note} for a word of {@code lang}: Wikipedia's article; a number the app
     * worked out itself; else the dictionaries. The words of a text are each explained from the same online
     * dictionaries as a single word (English: Free Dictionary API and Wiktionary; German, Persian: Wiktionary),
     * not from the app's own dictionary, and are credited so (CC BY-SA).
     */
    static String sourceOf(String note, Lang lang) {
        if (NOTE_WIKIPEDIA.equals(note)) return SOURCE_WIKIPEDIA;
        if (NOTE_NUMBER.equals(note)) return SOURCE_APP;
        return lang == Lang.EN || NOTE_ENGLISH.equals(note) ? SOURCE_EN : SOURCE_WIKTIONARY;
    }

    /** As {@link #sourceOf(String, Lang)} for this meaning: the app's when all its explanations are. */
    String source() {
        return byApp > 0 && byApp == senses.size() ? SOURCE_APP : sourceOf(note, lang);
    }

    /**
     * What a tapped word combination looks up: the combination itself, or for one that lists several
     * ("ein Haus bauen, kaufen, mieten …", shortened by {@link #germanCollocations}) its first phrase, which
     * is a real phrase; the whole list would be a lookup of nothing.
     */
    static String lookupOf(String chip) {
        String c = Text.clean(chip);
        if (c.endsWith("…")) c = c.substring(0, c.length() - 1).trim();
        int comma = c.indexOf(',');
        if (comma > 0) c = c.substring(0, comma).trim();
        return c.isEmpty() ? Text.clean(chip) : c;
    }

    Meaning(Lang lang, String word) {
        this.lang = lang;
        this.word = word;
    }

    boolean isEmpty() {
        return senses.isEmpty();
    }

    /** A Pixabay picture address is valid for 24 hours: a meaning kept longer than 20 hours is loaded again. */
    static final long PIXABAY_TTL = 20L * 60 * 60 * 1000;

    boolean expired(long now) {
        return StockPhotos.SOURCE.equals(imageSource) && loadedAt > 0 && now - loadedAt > PIXABAY_TTL;
    }

    /** Senses grouped by word type, in their order. */
    Map<String, List<Sense>> byPos() {
        Map<String, List<Sense>> m = new LinkedHashMap<>();
        for (Sense s : senses) m.computeIfAbsent(s.pos, k -> new ArrayList<>()).add(s);
        return m;
    }

    // ------------------------------------------------------------------ URLs

    /** The User-Agent of the app's requests; the app sets its version at start ({@link #setVersion}). */
    static volatile String UA = "Trilingo (https://github.com/samaliyan/Trilingo)";

    static void setVersion(String versionName) {
        if (versionName != null && !versionName.trim().isEmpty())
            UA = "Trilingo/" + versionName.trim() + " (https://github.com/samaliyan/Trilingo)";
    }

    static String dictionaryUrl(String word) {
        return "https://api.dictionaryapi.dev/api/v2/entries/en/" + enc(word.toLowerCase(Locale.ROOT));
    }

    /** Raw wikitext of a Wiktionary page ("de", "en" or "fa"). */
    static String wiktionaryUrl(String host, String page) {
        return "https://" + host + ".wiktionary.org/w/api.php?action=parse&prop=wikitext&format=json&formatversion=2&redirects=1&page=" + enc(page);
    }

    static String wikipediaUrl(String host, String title) {
        return "https://" + host + ".wikipedia.org/api/rest_v1/page/summary/" + enc(title.replace(' ', '_'));
    }

    /** A small version (about {@code width} pixels wide) of a Commons file; full URLs are returned as they are. */
    static String fileUrl(String file, int width) {
        if (file.startsWith("http")) return file;
        String u = "https://commons.wikimedia.org/wiki/Special:FilePath/" + enc(file.replace(' ', '_'));
        return width > 0 ? u + "?width=" + width : u;
    }

    private static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A text field of a JSON object, "" when missing. */
    private static String s(Map<String, Object> m, String key) {
        String v = Json.str(m, key);
        return v == null ? "" : v;
    }

    // ------------------------------------------------------------------ English: dictionaryapi.dev

    @SuppressWarnings("unchecked")
    static Meaning parseDictionary(String body, String word) {
        Meaning m = new Meaning(Lang.EN, word);
        Object root;
        try {
            root = Json.parse(body);
        } catch (RuntimeException e) {
            return m;
        }
        if (!(root instanceof List)) return m;
        Set<String> syn = new LinkedHashSet<>(), ant = new LinkedHashSet<>();
        Map<String, Integer> perPos = new LinkedHashMap<>();
        for (Object eo : (List<Object>) root) {
            if (!(eo instanceof Map)) continue;
            Map<String, Object> e = (Map<String, Object>) eo;
            if (m.ipa.isEmpty()) m.ipa = s(e, "phonetic");
            Object ph = e.get("phonetics");
            if (ph instanceof List) {
                for (Object po : (List<Object>) ph) {
                    if (!(po instanceof Map)) continue;
                    String a = s((Map<String, Object>) po, "audio");
                    String t = s((Map<String, Object>) po, "text");
                    if (m.ipa.isEmpty() && !t.isEmpty()) m.ipa = t;
                    if (a.contains("-uk.") && m.audioUk.isEmpty()) {
                        m.audioUk = a;
                        m.ipaUk = t;
                    } else if (a.contains("-us.") && m.audioUs.isEmpty()) {
                        m.audioUs = a;
                        m.ipaUs = t;
                    }
                    if (a.isEmpty() || m.audio.contains(a)) continue;
                    if (a.contains("-us.") || a.contains("-uk.")) m.audio.add(0, a);
                    else m.audio.add(a);
                }
            }
            Object ms = e.get("meanings");
            if (!(ms instanceof List)) continue;
            for (Object mo : (List<Object>) ms) {
                if (!(mo instanceof Map)) continue;
                Map<String, Object> mm = (Map<String, Object>) mo;
                String pos = capital(s(mm, "partOfSpeech"));
                addAll(syn, mm.get("synonyms"));
                addAll(ant, mm.get("antonyms"));
                Object ds = mm.get("definitions");
                if (!(ds instanceof List)) continue;
                for (Object d0 : (List<Object>) ds) {
                    if (!(d0 instanceof Map)) continue;
                    Map<String, Object> d = (Map<String, Object>) d0;
                    addAll(syn, d.get("synonyms"));
                    addAll(ant, d.get("antonyms"));
                    // ("To move:", "A formation of minerals, specifically:" – the list that followed is not in the answer)
                    String text = s(d, "definition").trim().replaceFirst("(,? (specifically|especially|usually|often|as|such as))?:$", ".");
                    if (text.isEmpty() || perPos.getOrDefault(pos, 0) >= 5) continue;
                    perPos.merge(pos, 1, Integer::sum);
                    m.senses.add(new Sense(pos, text, s(d, "example").trim()));
                }
            }
        }
        // uk/us recordings first
        m.synonyms.addAll(limit(syn, 8));
        m.antonyms.addAll(limit(ant, 6));
        return m;
    }

    @SuppressWarnings("unchecked")
    private static void addAll(Set<String> to, Object list) {
        if (!(list instanceof List)) return;
        for (Object o : (List<Object>) list) if (o instanceof String && !((String) o).trim().isEmpty()) to.add(((String) o).trim());
    }

    private static List<String> limit(Set<String> s, int n) {
        List<String> out = new ArrayList<>();
        for (String x : s) {
            if (out.size() >= n) break;
            out.add(x);
        }
        return out;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ Wiktionary (wikitext)

    /**
     * The wikitext inside a Wiktionary "parse" answer, or "" (page missing). Any other error the API answers
     * with (maxlag, ratelimited, readonly, internal_api_error_…) is a failure, not "no entry": it throws, so
     * the empty meaning is not kept as if the word had none.
     */
    @SuppressWarnings("unchecked")
    static String wikitext(String body) throws java.io.IOException {
        Object o;
        try {
            o = Json.parse(body);
        } catch (RuntimeException e) {
            return "";
        }
        if (!(o instanceof Map)) return "";
        Object err = ((Map<String, Object>) o).get("error");
        if (err instanceof Map) {
            String code = s((Map<String, Object>) err, "code");
            if (code.equals("missingtitle") || code.equals("invalidtitle") || code.equals("pagecannotexist")) return "";
            throw new java.io.IOException("wiki error: " + code);
        }
        Object p = ((Map<String, Object>) o).get("parse");
        return p instanceof Map ? s((Map<String, Object>) p, "wikitext") : "";
    }

    private static final Pattern LINK = Pattern.compile("\\[\\[([^\\]|]*)(?:\\|([^\\]]*))?\\]\\]");
    private static final Pattern TEMPLATE = Pattern.compile("\\{\\{([^{}]*)\\}\\}");
    private static final Pattern REF = Pattern.compile("<ref[^>]*/>|<ref[^>]*>.*?</ref>", Pattern.DOTALL);
    private static final Pattern TAG = Pattern.compile("<[^>]+>");

    /** Wikitext → plain text: links become their text, labels like {{K|trans.}} become "(trans.)", other templates go. */
    static String plain(String s) {
        String t = REF.matcher(s).replaceAll("");
        t = t.replace("&nbsp;", " ").replace("&amp;", "&");
        // innermost templates first, until none are left
        for (int guard = 0; guard < 6 && t.contains("{{"); guard++) {
            Matcher m = TEMPLATE.matcher(t);
            StringBuffer b = new StringBuffer();
            while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(template(m.group(1))));
            m.appendTail(b);
            if (b.toString().equals(t)) break;
            t = b.toString();
        }
        Matcher l = LINK.matcher(t);
        StringBuffer b = new StringBuffer();
        while (l.find()) {
            String target = l.group(1), label = l.group(2);
            String low = target.toLowerCase(Locale.ROOT);
            String rep = low.startsWith("file:") || low.startsWith("datei:") || low.startsWith("bild:") || low.startsWith("image:")
                    || target.startsWith("تصویر:") || low.startsWith("category:") ? "" : (label != null ? label : target);
            l.appendReplacement(b, Matcher.quoteReplacement(rep));
        }
        l.appendTail(b);
        t = TAG.matcher(b.toString()).replaceAll("");
        t = t.replace("'''", "").replace("''", "");
        t = t.replaceAll("\\s+", " ").replaceAll(" ([,.;:!?])", "$1").replace("( ", "(").replace(" )", ")").replace("()", "");
        return t.trim();
    }

    private static String template(String inner) {
        String[] a = inner.split("\\|");
        if (a.length == 0) return "";           // only bars ("{{|}}")
        String name = a[0].trim();
        if (name.equals("K")) {
            List<String> parts = new ArrayList<>();
            for (int i = 1; i < a.length; i++) if (!a[i].contains("=") && !a[i].trim().isEmpty()) parts.add(a[i].trim());
            return parts.isEmpty() ? "" : "(" + String.join(", ", parts) + ")";
        }
        if (name.equals("l") || name.equals("m") || name.equals("w") || name.equals("ت") || name.equals("Ü"))
            return a.length > 2 ? a[2] : a.length > 1 ? a[1] : "";
        // short labels such as {{ugs.}}, {{trans.}}, {{refl.|:}}
        if (name.endsWith(".") && name.length() <= 12 && !name.contains(" ")) return "(" + name + ")";
        if (name.equals("Pl.")) return "Plural:";
        return "";
    }

    /** Usage labels of German Wiktionary, in English. */
    private static final Map<String, String> DE_LABELS = new LinkedHashMap<>();
    static {
        String[][] l = {{"ugs.", "colloquial"}, {"umgangssprachlich", "colloquial"}, {"salopp", "informal"}, {"derb", "vulgar"},
                {"vulgär", "vulgar"}, {"gehoben", "formal"}, {"veraltet", "old-fashioned"}, {"veraltend", "dated"},
                {"scherzhaft", "humorous"}, {"abwertend", "derogatory"}, {"pejorativ", "derogatory"}, {"österr.", "Austrian"},
                {"österreichisch", "Austrian"}, {"schweiz.", "Swiss"}, {"schweizerisch", "Swiss"}, {"süddt.", "southern German"},
                {"süddeutsch", "southern German"}, {"norddt.", "northern German"}, {"norddeutsch", "northern German"},
                {"fachsprachlich", "technical"}, {"Jugendsprache", "youth slang"}, {"bildlich", "figurative"},
                {"übertragen", "figurative"}, {"figurativ", "figurative"}, {"regional", "regional"}, {"selten", "rare"},
                {"Amtssprache", "official"}, {"poetisch", "poetic"}, {"kindersprachlich", "children's language"},
                {"Soldatensprache", "military slang"}, {"Gaunersprache", "slang"}, {"landschaftlich", "regional"}};
        for (String[] x : l) DE_LABELS.put(x[0], x[1]);
    }

    /**
     * The usage label at the start of a German meaning ("(ugs.): Ware …" → colloquial, "Ware …"); grammar marks
     * such as (intrans.) stay in the text. Returns {label, text}.
     */
    static String[] germanLabel(String text) {
        Matcher m = Pattern.compile("^\\(([^()]{1,60})\\):?\\s*").matcher(text);
        if (!m.find()) return new String[]{"", text};
        List<String> out = new ArrayList<>();
        for (String part : m.group(1).split(",")) {
            String en = DE_LABELS.get(part.trim());
            if (en == null) return new String[]{"", text};          // a grammar mark or a field of knowledge: kept
            if (!out.contains(en)) out.add(en);
        }
        String rest = text.substring(m.end()).trim();
        return rest.isEmpty() ? new String[]{"", text} : new String[]{String.join(", ", out), rest};
    }

    /**
     * Characteristic word combinations (":[1, 2] ein ''Haus'' bauen, kaufen; ein altes ''Haus''"): those with the
     * word, short, at most 8; a long list of words for one place ends after three.
     */
    static List<String> germanCollocations(List<String> lines, String word) {
        List<String> out = new ArrayList<>();
        String w = word.toLowerCase(Locale.GERMAN);
        for (String line : lines) {
            String t = plain(line.replaceFirst("^:\\s*(\\[[0-9][^\\]]*\\])?", ""));
            for (String part : t.split(";")) {
                // "mit Adjektiv: bissiger Hund" — the heading of a group goes
                String c = part.trim().replaceAll("[.:]$", "").replaceFirst("^(auch )?[^,;:]{1,25}:\\s*", "");
                if (c.isEmpty() || !c.toLowerCase(Locale.GERMAN).contains(w.length() > 4 ? w.substring(0, w.length() - 1) : w)) continue;
                String[] items = c.split(",");
                if (items.length > 3) c = items[0].trim() + ", " + items[1].trim() + ", " + items[2].trim() + " …";
                if (c.split(" ").length > 9 || c.length() > 80) continue;
                if (!out.contains(c)) out.add(c);
                if (out.size() >= 8) return out;
            }
        }
        return out;
    }

    /** The first sentence of a text (not cut at "z. B." or "8. Jahrhundert"), at most about 260 letters. */
    static String firstSentence(String t) {
        String s = t.trim();
        Matcher m = Pattern.compile("[.!?](\\s+)(?=[A-ZÄÖÜ„\"'(])").matcher(s);
        while (m.find()) {
            // the word before the full stop: a number (8. Jahrhundert) or an abbreviation (z. B., ca., bzw., Jh.)
            String head = s.substring(0, m.start());
            String tok = head.substring(head.lastIndexOf(' ') + 1).replace(".", "");
            if (tok.matches("[0-9]+") || tok.length() <= 3 && !tok.isEmpty() && Character.isLowerCase(tok.charAt(0))
                    || tok.matches("bzw|vgl|usw|etc|Jh|Jhd|lat|mhd|ahd|engl|franz|griech|germ")) continue;
            s = s.substring(0, m.start() + 1);
            break;
        }
        if (s.length() > 260) {
            int cut = s.lastIndexOf(' ', 255);
            s = s.substring(0, cut > 100 ? cut : 255) + " …";
        }
        return s;
    }

    // ------------------------------------------------------------------ English Wiktionary extras

    private static final Map<String, String> LANGS = new LinkedHashMap<>();
    static {
        String[][] l = {{"enm", "Middle English"}, {"ang", "Old English"}, {"gem-pro", "Proto-Germanic"},
                {"gmw-pro", "Proto-West Germanic"}, {"ine-pro", "Proto-Indo-European"}, {"fro", "Old French"},
                {"frm", "Middle French"}, {"fr", "French"}, {"xno", "Anglo-Norman"}, {"la", "Latin"}, {"LL.", "Late Latin"},
                {"ML.", "Medieval Latin"}, {"la-lat", "Late Latin"}, {"la-med", "Medieval Latin"}, {"la-new", "New Latin"},
                {"grc", "Ancient Greek"}, {"el", "Greek"}, {"non", "Old Norse"}, {"dum", "Middle Dutch"}, {"nl", "Dutch"},
                {"de", "German"}, {"goh", "Old High German"}, {"gmh", "Middle High German"}, {"osx", "Old Saxon"},
                {"it", "Italian"}, {"es", "Spanish"}, {"pt", "Portuguese"}, {"ar", "Arabic"}, {"fa", "Persian"},
                {"pal", "Middle Persian"}, {"peo", "Old Persian"}, {"sa", "Sanskrit"}, {"hi", "Hindi"}, {"tr", "Turkish"},
                {"ota", "Ottoman Turkish"}, {"he", "Hebrew"}, {"ja", "Japanese"}, {"zh", "Chinese"}, {"ru", "Russian"},
                {"en", "English"}, {"sco", "Scots"}, {"ga", "Irish"}, {"cy", "Welsh"}, {"da", "Danish"}, {"sv", "Swedish"},
                {"no", "Norwegian"}, {"gml", "Middle Low German"}, {"nds", "Low German"}, {"yi", "Yiddish"}, {"ofs", "Old Frisian"}};
        for (String[] x : l) LANGS.put(x[0], x[1]);
    }

    /** The English section of an English Wiktionary page, "" when there is none. */
    static String englishSection(String wikitext) {
        int en = wikitext.indexOf("==English==");
        if (en < 0) return "";
        int end = wikitext.indexOf("\n==", en + 11);
        while (end >= 0 && wikitext.startsWith("\n===", end)) end = wikitext.indexOf("\n==", end + 3);
        return end < 0 ? wikitext.substring(en) : wikitext.substring(en, end);
    }

    /** The first etymology of an English Wiktionary page in one sentence ("From Middle English hous, from Old English hūs …"). */
    static String englishOrigin(String wikitext) {
        String sec = englishSection(wikitext);
        int i = sec.indexOf("===Etymology");
        if (i < 0) return "";
        int start = sec.indexOf('\n', i);
        if (start < 0) return "";
        int end = sec.indexOf("\n=", start + 1);
        String body = end < 0 ? sec.substring(start) : sec.substring(start, end);
        for (String para : body.split("\n")) {
            String p = para.trim();
            if (p.isEmpty() || p.startsWith("{{") && p.endsWith("}}") && !p.substring(2).contains("{{") || p.startsWith("*")) continue;
            String t = etymologyText(p);
            if (t.length() > 8) return firstSentence(t);
        }
        return "";
    }

    /** Etymology wikitext made readable: {{inh|en|enm|hous}} → "Middle English hous", {{m|ang|hūs|t=house}} → "hūs ('house')". */
    static String etymologyText(String p) {
        String t = REF.matcher(p).replaceAll("");
        for (int guard = 0; guard < 6 && t.contains("{{"); guard++) {
            Matcher m = TEMPLATE.matcher(t);
            StringBuffer b = new StringBuffer();
            while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(etymologyTemplate(m.group(1))));
            m.appendTail(b);
            if (b.toString().equals(t)) break;
            t = b.toString();
        }
        t = plain(t);
        return t.replaceAll("\\s+", " ").replaceAll(" ([,.;])", "$1").trim();
    }

    private static String etymologyTemplate(String inner) {
        String[] a = inner.split("\\|");
        if (a.length == 0) return "";           // only bars ("{{|}}")
        String name = a[0].trim();
        List<String> pos = new ArrayList<>();
        String gloss = "";
        for (int i = 1; i < a.length; i++) {
            String x = a[i].trim();
            if (x.startsWith("t=") || x.startsWith("gloss=")) gloss = x.substring(x.indexOf('=') + 1);
            else if (!x.contains("=")) pos.add(x);
        }
        String g = gloss.isEmpty() ? "" : " (‘" + gloss + "’)";
        switch (name) {
            case "inh": case "inh+": case "der": case "der+": case "bor": case "bor+": case "lbor": case "slbor":
            case "cal": case "calque": case "psm": case "learned borrowing": case "borrowed": case "derived": case "inherited": {
                if (pos.size() < 2) return "";
                String lang = LANGS.getOrDefault(pos.get(1), "");
                String w = pos.size() > 2 ? pos.get(2) : "";
                if (pos.size() > 4 && gloss.isEmpty()) g = " (‘" + pos.get(4) + "’)";
                return (lang + " " + w).trim() + g;
            }
            case "m": case "l": case "cog": case "noncog": case "m+": case "mention": {
                if (pos.size() < 2) return "";
                String w = pos.get(1);
                if (pos.size() > 3 && gloss.isEmpty()) g = " (‘" + pos.get(3) + "’)";
                return (name.startsWith("cog") || name.startsWith("noncog") ? (LANGS.getOrDefault(pos.get(0), "") + " ").trim() + " " : "") + w + g;
            }
            case "af": case "affix": case "compound": case "com": case "prefix": case "pre": case "suffix": case "suf": case "confix": {
                List<String> parts = new ArrayList<>();
                for (int i = 1; i < pos.size(); i++) if (!pos.get(i).isEmpty()) parts.add(pos.get(i));
                return String.join(" + ", parts);
            }
            case "unk": case "unknown": return "unknown origin";
            case "onom": case "onomatopoeic": return "imitating a sound";
            case "clipping": case "clip": return pos.size() > 1 ? "short for " + pos.get(1) : "";
            case "blend": return pos.size() > 2 ? "a blend of " + String.join(" and ", pos.subList(1, pos.size())) : "";
            case "doublet": return pos.size() > 1 ? "doublet of " + pos.get(1) : "";
            default: return "";
        }
    }

    /**
     * The British and American recordings of an English Wiktionary page ({{audio|en|En-uk-water.ogg|Audio (UK)}},
     * {{audio|en|en-us-water.ogg|Audio (US)}}): as the word's own when the dictionary has none, else as the
     * second choice of each button.
     */
    static void englishAudio(Meaning m, String wikitext) {
        Matcher a = Pattern.compile("\\{\\{audio\\|en\\|([^|}]+\\.(?:ogg|oga|mp3|wav|flac))\\|?([^}]*)\\}\\}", Pattern.CASE_INSENSITIVE)
                .matcher(englishSection(wikitext));
        String uk = "", us = "";
        while (a.find()) {
            String f = a.group(1).trim(), what = (f + " " + a.group(2)).toLowerCase(Locale.ROOT);
            boolean isUk = what.matches(".*(\\buk\\b|-uk-|\\bgb\\b|british|\\brp\\b|received pronunciation|southern england).*");
            boolean isUs = what.matches(".*(\\bus\\b|-us-|gen am|general american|american).*");
            if (isUk && !isUs && uk.isEmpty()) uk = fileUrl(f, 0);
            else if (isUs && !isUk && us.isEmpty()) us = fileUrl(f, 0);
        }
        if (!uk.isEmpty()) {
            if (m.audioUk.isEmpty()) m.audioUk = uk;
            else if (!m.audioUk.equals(uk)) m.audioUkAlt = uk;
        }
        if (!us.isEmpty()) {
            if (m.audioUs.isEmpty()) m.audioUs = us;
            else if (!m.audioUs.equals(us)) m.audioUsAlt = us;
        }
    }

    /** Collocations of an English Wiktionary page ({{co|en|make a decision}}), at most 8. */
    static List<String> englishCollocations(String wikitext) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("\\{\\{(?:co|coi|collocation)\\|en\\|((?:[^{}]|\\{\\{[^{}]*\\}\\})*)\\}\\}").matcher(englishSection(wikitext));
        while (m.find() && out.size() < 8) {
            String raw = m.group(1).split("\\|(?:t|tr|q|qq|lit|ref)=")[0];
            String t = plain(raw.split("\\|", -1)[0]);
            if (!t.isEmpty() && t.split(" ").length <= 6 && !out.contains(t)) out.add(t);
        }
        return out;
    }

    /** English usage labels worth showing (not fields of knowledge such as chess or astrology). */
    static final Set<String> EN_LABELS = new java.util.HashSet<>(java.util.Arrays.asList(
            "informal", "colloquial", "slang", "formal", "dated", "archaic", "obsolete", "rare", "vulgar", "offensive",
            "derogatory", "pejorative", "humorous", "literary", "poetic", "figurative", "figuratively", "British", "UK", "US",
            "Australia", "Canada", "Scotland", "Ireland", "regional", "dialectal", "euphemistic", "childish", "Internet slang",
            "chiefly British", "chiefly US", "Commonwealth", "endearing", "jocular", "nonstandard", "proscribed", "uncommon"));

    /**
     * Labels of the English meanings ("# {{lb|en|informal}} a person …"), by the meaning's first words as
     * dictionaryapi.dev gives them (its meanings are English Wiktionary's, without the labels).
     */
    static Map<String, String> englishLabels(String wikitext) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = Pattern.compile("(?m)^# \\{\\{(?:lb|lbl|label)\\|en\\|([^}]*)\\}\\}\\s*(.+)$").matcher(englishSection(wikitext));
        while (m.find()) {
            List<String> labels = new ArrayList<>();
            for (String x : m.group(1).split("\\|")) {
                String l = x.trim();
                if (l.equals("_") || l.equals("or") || l.equals("and") || l.contains("=")) continue;
                if (l.equals("chiefly") || l.equals("now") || l.equals("especially")) continue;
                if (l.equals("figuratively")) l = "figurative";
                if (l.equals("UK")) l = "British";
                if (EN_LABELS.contains(l) && !labels.contains(l)) labels.add(l);
            }
            if (labels.isEmpty()) continue;
            String key = labelKey(plain(m.group(2)));
            if (!key.isEmpty()) out.putIfAbsent(key, String.join(", ", labels));
        }
        return out;
    }

    /** The first words of a meaning, to match the same meaning in two sources. */
    static String labelKey(String text) {
        String t = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
        return t.length() > 28 ? t.substring(0, 28) : t;
    }

    /** The meanings with the labels of {@link #englishLabels} put on those that have one. */
    static void label(Meaning m, Map<String, String> labels) {
        if (labels.isEmpty()) return;
        for (int i = 0; i < m.senses.size(); i++) {
            Sense s = m.senses.get(i);
            String k = labelKey(s.text), l = labels.get(k);
            // the same meaning, cut shorter in one of the two (a meaning of 20 letters, the other's first 28)
            if (l == null && k.length() >= 16)
                for (Map.Entry<String, String> e : labels.entrySet())
                    if (l == null && (e.getKey().startsWith(k) || k.startsWith(e.getKey()) && e.getKey().length() >= 16)) l = e.getValue();
            if (l != null && s.label.isEmpty()) {
                Sense x = new Sense(s.pos, s.text, s.example, l);
                x.english.addAll(s.english);
                m.senses.set(i, x);
            }
        }
    }

    /** Lines of one "{{Name}}" block (":[1] …"), up to the next block. */
    private static List<String> block(String section, String name) {
        List<String> out = new ArrayList<>();
        int i = section.indexOf("{{" + name + "}}");
        if (i < 0) return out;
        String[] lines = section.substring(i + name.length() + 4).split("\n");
        for (String line : lines) {
            if (line.startsWith("{{") && !line.startsWith("{{K") || line.startsWith("==")) break;
            if (line.trim().isEmpty()) {
                if (!out.isEmpty()) break;
                continue;
            }
            out.add(line);
        }
        return out;
    }

    private static final Pattern NUM = Pattern.compile("^:\\s*\\[([0-9]+)[a-z]?(?:,[^\\]]*)?\\]\\s*(.*)$");

    /** Lines about the first three meanings only (synonyms of rare meanings would mislead). */
    private static List<String> main(List<String> lines) {
        List<String> out = new ArrayList<>();
        for (String line : lines) {
            Matcher n = NUM.matcher(line);
            // labelled lines ("ugs.:", "salopp, abwertend:") hold slang, not plain synonyms
            if (line.contains("{{") || line.contains(":''") || line.contains("<ref")) continue;
            if (n.find() && Integer.parseInt(n.group(1)) <= 3) out.add(line);
        }
        return out;
    }

    /** "a|[[b|c]]|d" → a, [[b|c]], d (bars inside links and templates do not split). */
    private static List<String> topLevel(String s) {
        List<String> out = new ArrayList<>();
        int depth = 0, start = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c == '[' || c == '{') && i + 1 < s.length() && s.charAt(i + 1) == c) { depth++; i++; }
            else if ((c == ']' || c == '}') && i + 1 < s.length() && s.charAt(i + 1) == c) { depth--; i++; }
            else if (c == '|' && depth <= 0) { out.add(s.substring(start, i)); start = i + 1; }
        }
        out.add(s.substring(start));
        return out;
    }

    private static final Pattern INLINE_FILE = Pattern.compile("(?m)^\\[\\[\\s*(?:Datei|File|Bild|Image)\\s*:");
    private static final Pattern SENSE_MARK = Pattern.compile("^\\[([0-9][0-9,\\s\u2013\\-]*)\\]\\s*");

    /**
     * The pictures placed in a page's text, each with the meanings its caption names first ("[1] …"); a picture
     * that names none, a video, a symbol or a diagram is left out. At most twelve.
     */
    static List<Picture> inlinePictures(String sec, String word) {
        List<Picture> out = new ArrayList<>();
        Matcher f = INLINE_FILE.matcher(sec);
        while (f.find() && out.size() < 12) {
            int depth = 0, end = -1;
            for (int i = f.start(); i + 1 < sec.length(); i++) {
                char c = sec.charAt(i);
                if (c == '[' && sec.charAt(i + 1) == '[') { depth++; i++; }
                else if (c == ']' && sec.charAt(i + 1) == ']') {
                    depth--;
                    i++;
                    if (depth == 0) { end = i - 1; break; }
                }
                else if (c == '\n') break;
            }
            if (end < 0) continue;
            List<String> parts = topLevel(sec.substring(f.end(), end));
            String file = parts.get(0).trim();
            if (!file.matches("(?i).+\\.(jpe?g|png|svg|gif|webp|tiff?)")) continue;
            String raw = parts.size() >= 2 ? parts.get(parts.size() - 1).trim() : "";
            Matcher n = SENSE_MARK.matcher(raw);
            if (!n.find()) continue;
            Set<Integer> of = senseNumbers(n.group(1).replaceAll("\\s", ""));
            if (of.isEmpty()) continue;
            String cap = raw.substring(n.end());
            if ((symbolic(file) || symbolic(cap) || diagram(file)) && !wantsDrawing(file, word)) continue;
            out.add(new Picture(file, plain(cap), of));
        }
        return out;
    }

    /** Words linked in a block ("[[laufen]], [[rennen]]"), without duplicates. */
    private static List<String> linked(List<String> lines, int max) {
        Set<String> out = new LinkedHashSet<>();
        for (String line : lines) {
            Matcher m = LINK.matcher(TEMPLATE.matcher(line).replaceAll(""));
            while (m.find() && out.size() < max) {
                String w = m.group(2) != null ? m.group(2) : m.group(1);
                if (!w.contains(":") && !w.trim().isEmpty()) out.add(w.trim());
            }
        }
        return new ArrayList<>(out);
    }

    private static final Pattern GERMAN_POS = Pattern.compile("=== *\\{\\{Wortart\\|([^|}]+)\\|Deutsch\\}\\}");

    /** German Wiktionary: meanings, one example each, synonyms, opposites, word family, picture and recording. */
    static Meaning parseGerman(String wikitext, String word) {
        Meaning m = new Meaning(Lang.DE, word);
        String t = wikitext;
        int de = t.indexOf("({{Sprache|Deutsch}})");
        if (de < 0) return m;
        int end = t.indexOf("\n== ", de);
        String german = end < 0 ? t.substring(de) : t.substring(de, end);
        Matcher pm = GERMAN_POS.matcher(german);
        List<int[]> starts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        while (pm.find()) {
            starts.add(new int[]{pm.start()});
            names.add(pm.group(1).trim());
        }
        Set<String> syn = new LinkedHashSet<>(), ant = new LinkedHashSet<>(), fam = new LinkedHashSet<>();
        int blocks = 0;
        // the gender of the first noun (or genders: der/das Virus): a noun of another gender is another word
        // (der Stift: pen; das Stift: foundation, seminary), shown last and named with its article, without its
        // family, synonyms or pictures
        String firstGender = null;
        List<Sense> others = new ArrayList<>();
        for (int k = 0; k < starts.size() && blocks < 3; k++) {
            int s = starts.get(k)[0], e = k + 1 < starts.size() ? starts.get(k + 1)[0] : german.length();
            String sec = german.substring(s, e);
            String pos = germanPos(names.get(k));
            List<String> defs = block(sec, "Bedeutungen");
            if (defs.isEmpty()) continue;
            blocks++;
            String gender = nounGender(sec);
            if (firstGender == null && gender != null) firstGender = gender;
            if (gender != null && !gender.equals(firstGender)) {
                otherGender(others, defs, pos, article(gender) + " " + word);
                continue;
            }
            Map<String, String> examples = new LinkedHashMap<>();
            for (String line : block(sec, "Beispiele")) {
                Matcher n = NUM.matcher(line);
                if (!n.find() || examples.containsKey(n.group(1))) continue;
                if (line.contains("<ref") || line.contains("„")) continue;      // quotations with sources are long
                String ex = plain(n.group(2));
                if (ex.length() > 4 && ex.length() < 140) examples.put(n.group(1), ex);
            }
            int count = 0;
            Map<Integer, Set<String>> bySense = englishBySense(sec);
            for (String line : defs) {
                Matcher n = NUM.matcher(line);
                if (!n.find()) continue;
                String text = plain(n.group(2));
                if (text.isEmpty() || count >= 5) continue;
                count++;
                String[] lt = germanLabel(text);
                Sense x = new Sense(pos, lt[1], examples.get(n.group(1)), lt[0]);
                Set<String> en = bySense.get(Integer.parseInt(n.group(1)));
                if (en != null) x.english.addAll(en);
                m.senses.add(x);
            }
            if (m.collocations.isEmpty()) m.collocations.addAll(germanCollocations(block(sec, "Charakteristische Wortkombinationen"), word));
            if (m.origin.isEmpty()) m.origin = firstSentence(plain(String.join(" ", block(sec, "Herkunft")).replaceFirst("^:\\s*(\\[[0-9][^\\]]*\\])?", "")));
            syn.addAll(linked(main(block(sec, "Synonyme")), 8));
            syn.addAll(linked(main(block(sec, "Sinnverwandte Wörter")), 8));
            ant.addAll(linked(main(block(sec, "Gegenwörter")), 6));
            List<String> formations = block(sec, "Wortbildungen");
            fam.addAll(linked(formations, 12));
            if (blocks == 1) related(formations, word, m.related);
            // a name's picture (Essen the city, a person) does not show the word's meaning
            String header = sec.substring(0, Math.max(0, sec.indexOf('\n')));
            boolean name = header.matches("(?s).*\\|(Toponym|Eigenname|Vorname|Nachname|Familienname|Abkürzung)\\|.*");
            if (m.pictures.isEmpty() && !name) {
                Matcher b = Pattern.compile("\\|Bild(?: ?[0-9]+)?=([^\\n]+)").matcher(sec);
                while (b.find()) {
                    List<String> parts = topLevel(b.group(1));
                    String file = parts.get(0).trim(), raw = parts.size() >= 3 ? parts.get(parts.size() - 1) : "";
                    // a symbol (the alchemical sign of Luft), a logo or an icon does not show what the word means
                    if ((symbolic(file) || symbolic(raw) || diagram(file)) && !wantsDrawing(file, word)) continue;
                    // the meanings the picture is of: the field after "mini" (|mini|2|: meaning 2; "1, 3"; "1–3")
                    Set<Integer> of = parts.size() >= 4 ? senseNumbers(parts.get(2)) : new java.util.HashSet<>();
                    m.pictures.add(new Picture(file, plain(raw), of));
                }
                // a verb's page shows its meanings with pictures in the text, each saying its meaning
                // ([[File:…|miniatur|[1] Kinder ziehen an einem Seil]]): only those that say it
                if (m.pictures.isEmpty()) m.pictures.addAll(inlinePictures(sec, word));
                if (!m.pictures.isEmpty()) m.englishBySense.putAll(bySense);
                // only a picture whose caption or file name names the word (or its English): a painting's title
                // (Seite: "Meisje met de parel"), a telephone's model (Gerät: "Ericsson Taxen") or a wrench's
                // English name (Engländer) does not say what the picture shows of the word
                java.util.Set<String> english = new java.util.HashSet<>();
                for (Set<String> es : m.englishBySense.values()) english.addAll(es);
                m.pictures.removeIf(p -> !names(p, word, english));
                // the word's own picture: one of its first meaning (Linie: the bus of meaning 2 is not "a line")
                Picture p = m.pictureFor(null);
                if (p != null) {
                    m.image = p.file;
                    m.imageCaption = p.caption;
                    m.imageSource = "Wiktionary";
                }
            }
            if (m.ipa.isEmpty()) {
                Matcher i = Pattern.compile("\\{\\{Lautschrift\\|([^}|]+)\\}\\}").matcher(sec);
                if (i.find()) m.ipa = "[" + i.group(1) + "]";
            }
            if (m.audio.isEmpty()) {
                Matcher a = Pattern.compile("\\{\\{Audio\\|([^}|]+)").matcher(sec);
                while (a.find()) {
                    String f = a.group(1).trim();
                    if (f.startsWith("De-") && !f.startsWith("De-at-") && !f.startsWith("De-ch-")) m.audio.add(fileUrl(f, 0));
                }
            }
        }
        m.senses.addAll(others);              // the other word last
        syn.remove(word);
        m.synonyms.addAll(limit(syn, 8));
        m.antonyms.addAll(limit(ant, 6));
        fam.remove(word);
        m.family.addAll(limit(fam, 12));
        return m;
    }

    private static final Map<String, String> ARTICLE = new java.util.HashMap<>();

    static {
        ARTICLE.put("m", "der");
        ARTICLE.put("f", "die");
        ARTICLE.put("n", "das");
    }

    /**
     * The gender of a noun section ("=== {{Wortart|Substantiv|Deutsch}}, {{n}} ==="): m, f or n, or, for a
     * word of two or three genders, all of them in the order m, f, n ("mn": der/das Liter, written
     * {{m}}, {{n}} or {{nm}}; "mf" for {{mf}}, {{fm}} or {{mf.}}); null if the section is no noun or names none.
     */
    static String nounGender(String section) {
        String header = section.substring(0, Math.max(0, section.indexOf('\n') < 0 ? section.length() : section.indexOf('\n')));
        if (!header.contains("|Substantiv|")) return null;
        Matcher g = Pattern.compile("\\{\\{([mfn]{1,3})\\.?\\}\\}").matcher(header);
        boolean m = false, f = false, n = false;
        while (g.find()) {
            String x = g.group(1);
            m |= x.indexOf('m') >= 0;
            f |= x.indexOf('f') >= 0;
            n |= x.indexOf('n') >= 0;
        }
        String found = (m ? "m" : "") + (f ? "f" : "") + (n ? "n" : "");
        return found.isEmpty() ? null : found;
    }

    /** The article of a gender of {@link #nounGender}: der, die, das, or several ("der/das"). */
    static String article(String gender) {
        StringBuilder b = new StringBuilder();
        for (char c : gender.toCharArray()) {
            String a = ARTICLE.get(String.valueOf(c));
            if (a != null) b.append(b.length() == 0 ? "" : "/").append(a);
        }
        return b.toString();
    }

    /** The meanings of a noun of another gender (das Stift), each named with its article; at most two. */
    private static void otherGender(List<Sense> out, List<String> defs, String pos, String name) {
        int count = 0;
        for (String line : defs) {
            Matcher n = NUM.matcher(line);
            if (!n.find() || count >= 2) continue;
            String text = plain(n.group(2));
            if (text.isEmpty()) continue;
            count++;
            String[] lt = germanLabel(text);
            out.add(new Sense(pos, lt[1], null, lt[0].isEmpty() ? name : name + ", " + lt[0]));
        }
    }

    /**
     * A file that explains rather than shows: a diagram, a formula or structure, a map, a chart (H2O_2D_labelled,
     * Water_cycle_diagram, Europe_location_map). Spaces, underscores and hyphens count as word breaks.
     */
    static boolean diagram(String file) {
        if (file == null) return false;
        String f = file.toLowerCase(Locale.ROOT).replaceAll("[_\\-+%.()/]", " ");
        return DIAGRAM.matcher(" " + f + " ").find();
    }

    /**
     * A drawing (diagram, formula, molecule, map, symbol, logo) is the picture of the word itself: the word names
     * such a drawing (Map, Karte, Molecule, Diagramm, Symbol, Logo, Formel), or the file is named after the word
     * (Triangle → Triangle_illustration.svg; Dreieck → Dreiecke Arten.svg). Not for Water → H2O_2D_labelled.svg.
     */
    static boolean wantsDrawing(String file, String word) {
        if (word == null || word.trim().isEmpty()) return false;
        String w = word.trim();
        return diagram(w) || symbolic(w) || namedAfter(file, w);
    }

    /** A German Wiktionary picture with the numbers of the meanings it shows (empty: not said). */
    static final class Picture {
        final String file, caption;
        final Set<Integer> senses;

        Picture(String file, String caption, Set<Integer> senses) {
            this.file = file;
            this.caption = caption;
            this.senses = senses;
        }
    }

    /** The German Wiktionary pictures of the word, in the page's order. */
    final List<Picture> pictures = new ArrayList<>();
    /** The English translations of each numbered meaning (German Wiktionary's Ü-Tabelle). */
    final Map<Integer, Set<String>> englishBySense = new LinkedHashMap<>();

    /**
     * The picture of the meaning wanted: for the German word itself its first meaning; for an English word
     * looked up through it ({@code english}), the first meaning translated so (line → Linie: meaning 1, the
     * geometric line, not the bus of meaning 2; ribbon → Band: meaning 2). A picture that does not say its
     * meaning is taken as before. Null when no picture is of that meaning.
     */
    Picture pictureFor(String english) {
        int want = 1;
        if (english != null && !englishBySense.isEmpty()) {
            String e = english.trim().toLowerCase(Locale.ROOT).replaceFirst("^(to|a|an|the) ", "");
            want = -1;
            for (Map.Entry<Integer, Set<String>> x : englishBySense.entrySet())
                if (x.getValue().contains(e)) {
                    // a meaning of many things (Karte [2], short for card, map, menu, ticket…): its picture shows
                    // one of them, which unless it is the first is not this word's (map: not playing cards)
                    if (x.getValue().size() > 3 && !x.getValue().iterator().next().equals(e)) return null;
                    want = x.getKey();
                    break;
                }
            if (want < 0) want = 1;
        }
        for (Picture p : pictures) if (p.senses.isEmpty() || p.senses.contains(want)) return p;
        return null;
    }

    /**
     * The picture of the meaning translated with one of the English words {@code english} (Bank as bench: the
     * picture said to be of meaning 1, Sitzbank); null when no meaning is translated so or none of the pictures
     * is of it. A picture that does not say its meaning counts only for the first meaning.
     */
    /**
     * The page tells its meanings apart by their English (more than one) and one of them is named by
     * {@code english}: a picture can then be told to be of that meaning or of another.
     */
    boolean namesMeaning(Set<String> english) {
        if (englishBySense.size() < 2) return false;
        for (Set<String> es : englishBySense.values()) if (!java.util.Collections.disjoint(es, english)) return true;
        return false;
    }

    Picture pictureOfMeaning(Set<String> english) {
        for (Map.Entry<Integer, Set<String>> x : englishBySense.entrySet()) {
            if (java.util.Collections.disjoint(x.getValue(), english)) continue;
            for (Picture p : pictures) if (p.senses.contains(x.getKey())) return p;
            if (x.getKey() == 1) for (Picture p : pictures) if (p.senses.isEmpty()) return p;
            return null;
        }
        return null;
    }

    /** "2" → {2}; "1, 3" → {1, 3}; "1–3" → {1, 2, 3}; anything else → {} (not said). */
    static Set<Integer> senseNumbers(String field) {
        Set<Integer> out = new java.util.TreeSet<>();
        String f = field == null ? "" : field.replaceAll("[\\[\\]\\s]", "");
        if (!f.matches("[0-9]+([,–\\-][0-9]+)*")) return out;
        for (String part : f.split(",")) {
            String[] r = part.split("[–\\-]");
            int a = Integer.parseInt(r[0]), b = r.length > 1 ? Integer.parseInt(r[1]) : a;
            for (int i = a; i <= b && i - a < 20; i++) out.add(i);
        }
        return out;
    }

    /** The English words of each meaning's translation table ({{Ü-Tabelle|2|…  *{{en}}: {{Ü|en|line}} …). */
    static Map<Integer, Set<String>> englishBySense(String sec) {
        Map<Integer, Set<String>> out = new LinkedHashMap<>();
        Matcher t = Pattern.compile("\\{\\{Ü-Tabelle\\|([0-9]+)").matcher(sec);
        List<int[]> at = new ArrayList<>();
        while (t.find()) at.add(new int[]{t.start(), Integer.parseInt(t.group(1))});
        for (int i = 0; i < at.size(); i++) {
            String block = sec.substring(at.get(i)[0], i + 1 < at.size() ? at.get(i + 1)[0] : sec.length());
            Set<String> en = new LinkedHashSet<>();
            Matcher line = Pattern.compile("(?m)^\\*\\{\\{en\\}\\}:(.*)$").matcher(block);
            if (line.find()) {
                Matcher u = Pattern.compile("\\{\\{Ü\\|en\\|([^}|]+)").matcher(line.group(1));
                while (u.find()) en.add(u.group(1).trim().toLowerCase(Locale.ROOT));
            }
            out.put(at.get(i)[1], en);
        }
        return out;
    }

    /** The file's name holds the word as a word of its own (Triangle_illustration.svg for Triangle; not H2O_2D for Water). */
    /**
     * Whether a picture's caption or file name names the German word (Bockwürste for Würstchen, Fässer for Fass,
     * Plastikboxen for Box: its stem inside a word) or one of its English words as a word (title for Titel).
     */
    static boolean names(Picture p, String word, java.util.Collection<String> english) {
        String file;
        try {
            file = java.net.URLDecoder.decode(p.file.replace("+", "%2B"), "UTF-8");
        } catch (java.io.UnsupportedEncodingException | IllegalArgumentException e) {
            file = p.file;
        }
        String text = fold(p.caption + " " + file.replaceAll("(\\p{Ll})(\\p{Lu})", "$1 $2"));
        if (text.contains(stem(word))) return true;
        for (String e : english) if (e.length() >= 3 && namedAfter(text.replace(' ', '_'), e)) return true;
        return false;
    }

    /** Lower case without accents and umlauts (Würste → wurste), ß as ss. */
    static String fold(String s) {
        String n = java.text.Normalizer.normalize(s.toLowerCase(Locale.GERMAN).replace("ß", "ss"), java.text.Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "");
    }

    /** A German word without its ending (Würstchen → wurst, Säcke → sack, Titel → titel), folded. */
    static String stem(String word) {
        String w = fold(Text.clean(word));
        for (String end : new String[]{"chen", "lein", "en", "er", "e", "n", "s"})
            if (w.endsWith(end) && w.length() - end.length() >= 3) return w.substring(0, w.length() - end.length());
        return w;
    }

    static boolean namedAfter(String file, String word) {
        if (file == null || word == null) return false;
        String w = word.toLowerCase(Locale.ROOT).replaceAll("[_\\-]", " ").trim();
        if (w.length() < 3) return false;
        String name;
        try {
            name = java.net.URLDecoder.decode(file.replace("+", "%2B"), "UTF-8");   // the Charset form needs Android 13
        } catch (java.io.UnsupportedEncodingException | IllegalArgumentException e) {
            name = file;
        }
        // words run together with capitals (KreisMittelpunktRadius) as words of their own
        name = name.replaceAll("(\\p{Ll})(\\p{Lu})", "$1 $2");
        String f = " " + name.toLowerCase(Locale.ROOT).replaceAll("[_\\-+%.()/,]", " ").replaceAll("\\s+", " ") + " ";
        // the word, or its plural (Triangles), as a word of the name
        return f.contains(" " + w + " ") || f.contains(" " + w + "s ") || f.contains(" " + w + "e ");
    }

    private static final Pattern DIAGRAM = Pattern.compile(
            " (diagram|diagramm|schema|scheme|schematic|chart|graph|formula|formel|structure|struktur|structural|"
                    + "molecule|molek[üu]l|labelled|labeled|beschriftet|2d|3d|ball and stick|spacefill|skeletal|lewis|"
                    + "map|karte|locator|location|lage|orthographic|projection|equation|kreislauf) ");

    private static final Pattern SYMBOLIC = Pattern.compile(
            "(?i).*(symbol|zeichen|\\bsign\\b|icon|logo|piktogramm|pictogram|alchem|fixed width|emblem|wappen|coat of arms).*");

    /**
     * A picture of a sign, not of the thing: a symbol, a logo, an icon, a pictogram (file name or caption). A
     * colour's swatch ("Color icon red.svg" for rot) shows the colour itself and is kept.
     */
    static boolean symbolic(String fileOrCaption) {
        return fileOrCaption != null && SYMBOLIC.matcher(fileOrCaption).matches()
                && !fileOrCaption.toLowerCase(Locale.ROOT).matches("colou?r icon.*");
    }

    /** Most related words shown per word kind. */
    static final int RELATED_PER_KIND = 8;

    /**
     * The German Wiktionary's "Wortbildungen" (words made from this one) by word kind: Adjective → luftig,
     * luftleer …; Noun → Luftballon …; Verb → …. Labelled lines (":Adjektive:", ":''[[Verben]]:''") give the
     * kind; an unlabelled word is a noun when it has a capital, else of unknown kind (""). Names are left out.
     * The verb's own noun (gehen → das Gehen) comes first among the nouns.
     */
    static void related(List<String> lines, String word, Map<String, List<String>> out) {
        String kind = "";
        boolean skip = false;
        String own = word == null || word.isEmpty() ? "" : Character.toUpperCase(word.charAt(0)) + word.substring(1);
        for (String line : lines) {
            String t = line.replaceFirst("^:\\s*", "");
            // a label before the words: "Adjektive:", "''[[Adjektiv]]e/[[Adverb]]ien:''", "''Substantive:''"
            Matcher lab = Pattern.compile("^((?:''|\\[\\[|\\]\\]|[\\p{L} /,-])+?):(?:'')?\\s*(.*)$").matcher(t);
            if (lab.find()) {
                String k = labelKind(lab.group(1));
                kind = k == null || k.equals("-") ? "" : k;
                skip = "-".equals(k);
                t = lab.group(2);
            }
            if (skip) continue;
            for (String w : linked(java.util.Collections.singletonList(t), 200)) {
                if (w.equals(word) || w.contains(" ") || w.equalsIgnoreCase(word) && !w.equals(own)) continue;
                String k = kind.isEmpty() && Character.isUpperCase(w.charAt(0)) ? "Noun" : kind;
                List<String> list = out.computeIfAbsent(k, x -> new ArrayList<>());
                if (list.contains(w)) continue;
                if (w.equals(own) && k.equals("Noun")) list.add(0, w);      // das Gehen
                else if (list.size() < RELATED_PER_KIND) list.add(w);
                if (list.size() > RELATED_PER_KIND) list.remove(list.size() - 1);
            }
        }
        // keep the order Noun, Verb, Adjective, Adverb, unknown
        Map<String, List<String>> sorted = new LinkedHashMap<>();
        for (String k : new String[]{"Noun", "Verb", "Adjective", "Adverb", ""}) if (out.containsKey(k) && !out.get(k).isEmpty()) sorted.put(k, out.get(k));
        out.clear();
        out.putAll(sorted);
    }

    /** The word kind a Wortbildungen label names ("Adjektive samt …" → Adjective); "-" for names; null: no label. */
    private static String labelKind(String label) {
        String l = label.replace("''", "").replace("[[", "").replace("]]", "").trim().toLowerCase(Locale.ROOT);
        if (l.startsWith("adjektiv")) return "Adjective";
        if (l.startsWith("adverb")) return "Adverb";
        if (l.startsWith("substantiv")) return "Noun";
        if (l.startsWith("verb")) return "Verb";
        if (l.startsWith("eigenname") || l.startsWith("toponym") || l.startsWith("name")) return "-";
        return null;
    }

    private static String germanPos(String w) {
        switch (w) {
            case "Substantiv": return "Noun";
            case "Verb": return "Verb";
            case "Adjektiv": return "Adjective";
            case "Adverb": return "Adverb";
            case "Präposition": return "Preposition";
            case "Konjunktion": case "Subjunktion": return "Conjunction";
            case "Pronomen": case "Personalpronomen": return "Pronoun";
            case "Interjektion": return "Interjection";
            case "Artikel": return "Article";
            case "Numerale": return "Numeral";
            case "Hilfsverb": return "Verb";
            default:
                // the finer kinds as the word kind they are (Possessivpronomen, Modalpartikel, Temporaladverb), so
                // the card names them as the translation does and can put the translation's kind first
                if (w.endsWith("pronomen")) return "Pronoun";
                if (w.endsWith("partikel") || w.equals("Partikel")) return "Particle";
                if (w.endsWith("adverb")) return "Adverb";
                return w;
        }
    }

    /** Persian Wiktionary: the numbered meanings ("# …") under each word-type heading. */
    static Meaning parsePersian(String wikitext, String word) {
        Meaning m = new Meaning(Lang.FA, word);
        int fa = wikitext.indexOf("==فارسی==");
        if (fa < 0) fa = 0;
        String[] lines = wikitext.substring(fa).split("\n");
        String pos = null;
        int count = 0;
        for (String line : lines) {
            String l = line.trim();
            if (l.startsWith("==") && !l.startsWith("===") && l.length() > 2 && !l.contains("فارسی")) break;
            if (l.startsWith("===")) {
                String h = plain(l.replaceAll("=", "")).trim();
                if (h.contains("برگردان") || h.contains("ترجمه")) break;
                pos = h.contains("مثال") || h.contains("ریشه") || h.contains("آوایش") || h.contains("تلفظ")
                        || h.contains("منابع") || h.contains("مترادف") || h.contains("متضاد") ? null : persianPos(h);
                continue;
            }
            Matcher a = Pattern.compile("\\[\\[(?:File|file|پرونده):([^|\\]]+\\.(?:wav|ogg|mp3))").matcher(l);
            if (a.find() && m.audio.isEmpty()) m.audio.add(fileUrl(a.group(1).trim(), 0));
            if (pos == null || !l.startsWith("#") || l.startsWith("#:") || l.startsWith("#*")) continue;
            String text = plain(l.substring(1));
            if (text.length() < 2 || count >= 6) continue;
            count++;
            m.senses.add(new Sense(pos, text, null));
        }
        return m;
    }

    /**
     * The word kind a Persian Wiktionary heading names; a heading that names none (the word itself, as some pages
     * have, or a template's name) is "Meaning", so the card does not show it as a word kind.
     */
    static String persianPos(String h) {
        if (h.contains("اسم")) return "Noun";
        if (h.contains("صفت")) return "Adjective";
        if (h.contains("قید")) return "Adverb";
        if (h.contains("فعل") || h.contains("مصدر")) return "Verb";
        if (h.contains("ضمیر")) return "Pronoun";
        if (h.contains("حرف ربط")) return "Conjunction";
        if (h.contains("صوت") || h.contains("شبه جمله")) return "Interjection";
        if (h.contains("عدد")) return "Numeral";
        if (h.contains("حرف")) return "Preposition";
        return "Meaning";
    }

    private static final Pattern EN_TERM = Pattern.compile("\\{\\{(?:l|der[2-5]?|rel[2-5]?|col[2-5]?(?:-u)?|der-top[^|]*)\\|en\\|([^}]*)\\}\\}");

    /** English Wiktionary: the "Derived terms" and "Related terms" of the English section (word family). */
    static List<String> englishFamily(String wikitext, String word, int max) {
        Set<String> out = new LinkedHashSet<>();
        int en = wikitext.indexOf("==English==");
        if (en < 0) return new ArrayList<>();
        int end = wikitext.indexOf("\n==", en + 11);
        while (end >= 0 && wikitext.startsWith("\n===", end)) end = wikitext.indexOf("\n==", end + 3);
        String sec = end < 0 ? wikitext.substring(en) : wikitext.substring(en, end);
        for (String head : new String[]{"Derived terms", "Related terms"}) {
            int i = sec.indexOf(head + "=");
            if (i < 0) continue;
            int j = sec.indexOf("\n=", i + head.length() + 2);
            String part = j < 0 ? sec.substring(i) : sec.substring(i, j);
            Matcher m = EN_TERM.matcher(part);
            while (m.find() && out.size() < max) {
                for (String x : m.group(1).split("[|,]")) {
                    String w = x.trim();
                    if (w.isEmpty() || w.contains("=") || w.contains("<")) continue;
                    if (w.split(" ").length > 3) continue;
                    if (!w.equalsIgnoreCase(word)) out.add(w);
                    if (out.size() >= max) break;
                }
            }
            Matcher l = LINK.matcher(part);
            while (l.find() && out.size() < max) {
                String w = l.group(1).trim();
                if (!w.contains(":") && !w.equalsIgnoreCase(word) && !w.isEmpty()) out.add(w);
            }
        }
        return new ArrayList<>(out);
    }

    // ------------------------------------------------------------------ Wikipedia

    /** The first {@code sentences} sentences of a Wikipedia summary (not of a list of meanings); "" if none. */
    @SuppressWarnings("unchecked")
    static String wikipediaExtract(String body, int sentences) {
        try {
            Object o = Json.parse(body);
            if (!(o instanceof Map)) return "";
            Map<String, Object> m = (Map<String, Object>) o;
            if (!"standard".equals(s(m, "type"))) return "";
            String t = s(m, "extract").replace('\n', ' ').trim();
            StringBuilder b = new StringBuilder();
            int n = 0;
            for (String part : t.split("(?<=[.!?؟])\\s+")) {
                if (n++ >= sentences) break;
                if (b.length() > 0) b.append(' ');
                b.append(part);
            }
            return b.length() > 400 ? b.substring(0, 400).trim() + "…" : b.toString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** A picture address of Wikimedia Commons (free to show with credit); not one of a single Wikipedia's own files. */
    static boolean commonsFile(String url) {
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        if (!u.contains("upload.wikimedia.org/wikipedia/")) return !u.isEmpty();
        return u.contains("upload.wikimedia.org/wikipedia/commons/");
    }

    /** The thumbnail of a Wikipedia article, or "" (no article, a list of meanings, or no picture). */
    @SuppressWarnings("unchecked")
    static String wikipediaImage(String body) {
        try {
            Object o = Json.parse(body);
            if (!(o instanceof Map)) return "";
            Map<String, Object> m = (Map<String, Object>) o;
            if (!"standard".equals(s(m, "type"))) return "";
            Object th = m.get("thumbnail");
            String src = th instanceof Map ? s((Map<String, Object>) th, "source") : "";
            // a drawing made as SVG (a formula, a map, a logo: Water → H2O_2D_labelled.svg) or a diagram explains
            // the subject; it does not show the thing, so another source's photo is looked for
            String file = src.replaceFirst("\\?.*$", "");
            file = file.substring(file.lastIndexOf('/') + 1);
            // unless the file is named after the article's own word: then the drawing is of the thing itself
            // (Triangle → Triangle_illustration.svg, Map → World_map.jpg, Diagram → …diagram…)
            boolean drawing = src.toLowerCase(Locale.ROOT).contains(".svg") || diagram(file) || symbolic(file);
            // only a free file of Wikimedia Commons (…/wikipedia/commons/…): a file kept by one Wikipedia
            // alone (…/wikipedia/en/…) may be non-free (a logo, a film poster) and is not shown in the app
            if (!commonsFile(src)) return "";
            if (drawing && !wantsDrawing(file, s(m, "title"))) return "";
            return src;
        } catch (RuntimeException e) {
            return "";
        }
    }
}
