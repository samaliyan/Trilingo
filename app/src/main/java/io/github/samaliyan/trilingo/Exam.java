package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Practice in the form of a German A1 exam: sets with listening (three parts), reading (three parts), writing (a form,
 * a short message) and speaking (three parts). All texts are the app's own ({@code exam_a1.txt}; its first lines explain
 * the format). What the app can check (the questions, the form) has points; the message is a task of writing.txt with its
 * own check, and speaking the learner judges. A set with a damaged line is left out and reported. Pure Java.
 */
final class Exam {
    /** The parts of a set in their order: listening, reading, the form, the message, speaking. */
    static final List<String> PARTS = Collections.unmodifiableList(Arrays.asList("H1", "H2", "H3", "L1", "L2", "L3", "W1", "W2", "S1", "S2", "S3"));
    static final String LISTENING = "H", READING = "L", WRITING = "W", SPEAKING = "S";
    static final List<String> AREAS = Collections.unmodifiableList(Arrays.asList(LISTENING, READING, WRITING, SPEAKING));
    static final List<String> TRUE_FALSE = Collections.unmodifiableList(Arrays.asList("richtig", "falsch"));
    private static final List<String> A_B = Collections.unmodifiableList(Arrays.asList("a", "b"));

    /** One thing with a point: a question with its answers, or a field of the form to fill in. */
    static final class Slot {
        final Item item;
        /** The question, the statement, the learner's situation (L2), or the field's label. */
        final String text;
        /** The answers in the order they are shown; empty for a field of the form. */
        final List<String> options;
        /** The right one of {@link #options}. */
        final int right;
        /** A field: everything that is accepted, the usual way to write it first. */
        final List<String> accepted;
        private final String fa, en;

        private Slot(Item item, String text, List<String> options, int right, List<String> accepted, String fa, String en) {
            this.item = item;
            this.text = text;
            this.options = Collections.unmodifiableList(options);
            this.right = right;
            this.accepted = Collections.unmodifiableList(accepted);
            this.fa = fa;
            this.en = en;
        }

        boolean field() {
            return options.isEmpty();
        }

        /** Why, in the language of the explanations. */
        String why(Lang l) {
            return l == Lang.EN ? en : fa;
        }

        /** The right answer as it is shown ("b" for the offers of L2). */
        String answer() {
            return field() ? accepted.get(0) : options.get(right);
        }

        /** Whether {@code given} is right: the number of the answer chosen, or what was written in the field. */
        boolean isRight(String given) {
            if (given == null) return false;
            if (!field()) return given.equals(String.valueOf(right));
            String g = plain(given);
            if (g.isEmpty()) return false;
            for (String a : accepted) {
                String p = plain(a);
                // a day and month: the year may stand there too
                if (p.equals(g) || p.matches("\\d{1,2}(\\.\\d{1,2}|" + MONTHS + ")") && g.matches(java.util.regex.Pattern.quote(p) + "\\.?(20)?\\d\\d")) return true;
            }
            return false;
        }
    }

    private static final String MONTHS = "januar|februar|maerz|april|mai|juni|juli|august|september|oktober|november|dezember";
    private static final java.util.regex.Pattern SHORT_MONTH = java.util.regex.Pattern.compile(
            "(?<=[\\d. ])(jan|feb|mrz|apr|jun|jul|aug|sept|sep|okt|nov|dez)(?![a-z])\\.?");

    /** "3. Okt." as 3. oktober. */
    private static String month(String t) {
        java.util.regex.Matcher m = SHORT_MONTH.matcher(t);
        if (!m.find()) return t;
        String s = m.group(1);
        for (String full : MONTHS.split("\\|")) if (full.startsWith(s) || s.equals("mrz") && full.equals("maerz"))
            return t.substring(0, m.start()) + full + t.substring(m.end());
        return t;
    }

    /** What an entry of a form is compared by: small letters, no spaces and marks, ue for ü, no 0 before a day or month. */
    static String plain(String s) {
        String t = s.trim().toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
                .replace("a\u0308", "ae").replace("o\u0308", "oe").replace("u\u0308", "ue");
        // Persian and Arabic digits, as a Persian keyboard writes them
        StringBuilder b = new StringBuilder();
        for (char c : t.toCharArray()) b.append(Character.isDigit(c) ? (char) ('0' + Character.digit(c, 10)) : c);
        t = b.toString();
        // a date: 14/03/1998 and 14. 3. 1998 as 14.3.1998, 3. Oktober as 3 Oktober (a postcode or phone number keeps its 0)
        if (t.matches("\\d{1,2} \\d{1,2} (19|20)?\\d\\d")) t = t.replace(' ', '.');
        if (t.matches("(am |den )?\\d{1,2} [a-z]{3,4}\\.?")) t = month(t.replaceFirst("^(am|den) ", ""));
        if (t.matches("(am |den )?\\d{1,2}\\s*[./-]\\s*(\\d{1,2}(\\s*[./-].*)?|[a-z].*)"))
            t = month(t.replaceFirst("^(am|den) ", "")).replaceAll("\\s*[./-]\\s*", ".").replaceAll("(^|[. ])0(\\d)(?=\\D|$)", "$1$2").replaceAll("\\.(?=[a-z])", "");
        return t.replaceAll("[\\s,;:()/-]+", "").replaceAll("[.!]+$", "");
    }

    /** A field of the form that is filled in already. */
    static final class Given {
        final String label, value;
        /** Where it stands: before the field to fill in with this number. */
        final int before;

        private Given(String label, String value, int before) {
            this.label = label;
            this.value = value;
            this.before = before;
        }
    }

    static final class Turn {
        final String who, text;

        private Turn(String who, String text) {
            this.who = who;
            this.text = text;
        }
    }

    /** A model sentence of the speaking part. */
    static final class Model {
        final String de, fa, en;

        private Model(String de, String fa, String en) {
            this.de = de;
            this.fa = fa;
            this.en = en;
        }

        String in(Lang l) {
            return l == Lang.DE ? de : l == Lang.EN ? en : fa;
        }
    }

    /** What stands on one page: a conversation, a text, two offers, a sign, the form, the message, a speaking card. */
    static final class Item {
        final String part, title;
        /** Speaking parts 2 and 3: the word on the card ("" else). */
        final String word;
        final List<Turn> turns = new ArrayList<>();
        /** The text to read, by paragraphs. */
        final List<String> text = new ArrayList<>();
        /** The two offers of L2, each by lines. */
        final List<List<String>> offers = new ArrayList<>();
        final List<Slot> slots = new ArrayList<>();
        final List<Given> given = new ArrayList<>();
        /** Speaking part 1: the words to talk about. */
        final List<String> words = new ArrayList<>();
        final List<Model> models = new ArrayList<>();
        /** W2: the id of the task in writing.txt ("" none). */
        String task = "";

        private Item(String part, String title, String word) {
            this.part = part;
            this.title = title;
            this.word = word;
        }

        String area() {
            return part.substring(0, 1);
        }

        /** How often it is said: conversations and messages twice, announcements once. */
        int times() {
            return part.equals("H2") ? 1 : 2;
        }
    }

    static final class Set {
        final int number;
        final List<Item> items = new ArrayList<>();

        private Set(int number) {
            this.number = number;
        }

        /** The items of an area ({@link #LISTENING} …), or all of them (null: the whole exam). */
        List<Item> items(String area) {
            List<Item> out = new ArrayList<>();
            for (Item i : items) if (area == null || i.area().equals(area)) out.add(i);
            return out;
        }

        List<Item> part(String part) {
            List<Item> out = new ArrayList<>();
            for (Item i : items) if (i.part.equals(part)) out.add(i);
            return out;
        }
    }

    static final class Result {
        final List<Set> sets = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
    }

    private Exam() {
    }

    static Set byNumber(List<Set> all, int number) {
        for (Set s : all) if (s.number == number) return s;
        return null;
    }

    // ------------------------------------------------------------------ points

    static List<Slot> slots(List<Item> items) {
        List<Slot> out = new ArrayList<>();
        for (Item i : items) out.addAll(i.slots);
        return out;
    }

    /** The points of an area (null: all) in a round: right answers and all there are. */
    static int[] points(List<Slot> slots, String[] given, String area) {
        int right = 0, all = 0;
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            if (area != null && !s.item.area().equals(area)) continue;
            all++;
            if (i < given.length && s.isRight(given[i])) right++;
        }
        return new int[]{right, all};
    }

    static int percent(int right, int all) {
        return all <= 0 ? 0 : (int) Math.floor(100.0 * right / all);
    }

    static boolean blank(String given) {
        return given == null || given.trim().isEmpty();
    }

    /** How many have no answer yet. */
    static int open(String[] given) {
        int n = 0;
        for (String g : given) if (blank(g)) n++;
        return n;
    }

    // ------------------------------------------------------------------ the parser

    static Result read(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) lines.add(l);
        }
        return parse(lines);
    }

    static Result parse(List<String> lines) {
        Result r = new Result();
        Reader b = null;
        int n = 0;
        for (String raw : lines) {
            n++;
            String l = raw == null ? "" : raw.replace("\uFEFF", "").trim();
            if (l.isEmpty() || l.startsWith("//")) continue;
            if (l.startsWith("##")) {
                if (b != null) b.finish(r);
                b = new Reader(l.substring(2).trim(), n);
            } else if (b == null) r.errors.add("line " + n + ": text before the first set");
            else b.line(l, n);
        }
        if (b != null) b.finish(r);
        return r;
    }

    /** A set being read. */
    private static final class Reader {
        private final List<String> errors = new ArrayList<>();
        private Set set;
        private String part;
        private Item item;
        private int start;
        // the question being read
        private String question, fa, en;
        private final List<String> options = new ArrayList<>();
        private int right = -1, asked;

        Reader(String head, int line) {
            start = line;
            try {
                set = new Set(Integer.parseInt(head));
            } catch (NumberFormatException e) {
                set = new Set(0);
            }
            if (set.number < 1) bad(line, "a set starts with ## and its number");
        }

        private void bad(int line, String what) {
            errors.add("line " + line + ": " + what);
        }

        void line(String l, int n) {
            if (l.startsWith("== ")) {
                endQuestion();
                item = null;
                String p = l.substring(3).trim();
                if (!PARTS.contains(p) || part != null && PARTS.indexOf(p) <= PARTS.indexOf(part)) bad(n, "the parts are " + PARTS + ", each once and in this order");
                part = p;
                return;
            }
            if (part == null) {
                bad(n, "a part (== H1) comes first");
                return;
            }
            int space = l.indexOf(' ');
            String key = space < 0 ? l : l.substring(0, space), rest = space < 0 ? "" : l.substring(space + 1).trim();
            if (rest.isEmpty()) {
                bad(n, "nothing after " + key);
                return;
            }
            if (key.equals("task")) {
                if (!part.equals("W2") || !rest.matches("[a-z0-9-]+")) bad(n, "a task (its id in writing.txt) is only in W2");
                item = new Item(part, "", "");
                item.task = rest;
                set.items.add(item);
                return;
            }
            if (key.equals("*")) {
                endQuestion();
                String[] c = split(rest);
                boolean card = part.equals("S2") || part.equals("S3");
                if (c.length != (card ? 2 : 1)) bad(n, card ? "a card is * topic | word" : "an item is * title");
                item = new Item(part, c.length > 0 ? c[0] : "", c.length > 1 ? c[1] : "");
                set.items.add(item);
                return;
            }
            if (item == null) {
                bad(n, "an item (* title) comes first");
                return;
            }
            switch (key) {
                case ":": {
                    String[] c = split(rest);
                    if (c.length != 2 || !part.startsWith(LISTENING)) bad(n, "what is said is : speaker | sentence, in the listening parts");
                    else item.turns.add(new Turn(c[0], c[1]));
                    break;
                }
                case "|":
                    if (!part.equals("L1") && !part.equals("L3") && !part.equals("W1")) bad(n, "a text to read is only in L1, L3 and W1");
                    item.text.add(rest);
                    break;
                case "a": case "b":
                    if (!part.equals("L2") || !key.equals(item.offers.isEmpty() ? "a" : "b") || item.offers.size() > 1) bad(n, "the offers a and b are only in L2, in this order");
                    item.offers.add(Collections.unmodifiableList(Arrays.asList(rest.split("\\s+/\\s+"))));
                    break;
                case "?":
                    endQuestion();
                    question = rest;
                    asked = n;
                    break;
                case "-": case "+":
                    if (!choice() || question == null) bad(n, "the answers - and + are only in H1 and H3, after a question");
                    if (key.equals("+")) {
                        if (right >= 0) bad(n, "two right answers");
                        right = options.size();
                    }
                    options.add(rest);
                    break;
                case "=": {
                    List<String> of = part.equals("L2") ? A_B : TRUE_FALSE;
                    if (choice() || question == null || right >= 0 || !of.contains(rest)) bad(n, "the answer is one of " + of + ", once after each question");
                    options.addAll(of);
                    right = of.indexOf(rest);
                    break;
                }
                case "fa":
                    if (question == null || fa != null) bad(n, "one Persian reason for each question");
                    fa = rest;
                    break;
                case "en":
                    if (question == null || en != null) bad(n, "one English reason for each question");
                    en = rest;
                    break;
                case "g": {
                    String[] c = split(rest);
                    if (c.length != 2 || !part.equals("W1")) bad(n, "a field filled in is g label | value, in W1");
                    else item.given.add(new Given(c[0], c[1], item.slots.size()));
                    break;
                }
                case "f": {
                    String[] c = split(rest);
                    if (c.length != 4 || !part.equals("W1")) bad(n, "a field is f label | answers | Persian | English, in W1");
                    else {
                        List<String> ok = new ArrayList<>();
                        for (String a : c[1].split(";")) if (!a.trim().isEmpty()) ok.add(a.trim());
                        if (ok.isEmpty()) bad(n, "a field without an answer");
                        item.slots.add(new Slot(item, c[0], Collections.emptyList(), 0, ok, c[2], c[3]));
                    }
                    break;
                }
                case "k":
                    if (!part.equals("S1")) bad(n, "the words to talk about are only in S1");
                    item.words.add(rest);
                    break;
                case "m": {
                    String[] c = split(rest);
                    if (c.length != 3 || !part.startsWith(SPEAKING)) bad(n, "a model sentence is m German | Persian | English, in the speaking parts");
                    else item.models.add(new Model(c[0], c[1], c[2]));
                    break;
                }
                default: bad(n, "unknown: " + key);
            }
        }

        private boolean choice() {
            return part.equals("H1") || part.equals("H3");
        }

        /** The parts between |; none at all when one of them is empty (the line is wrong then). */
        private static String[] split(String s) {
            String[] c = s.split("\\s*\\|\\s*", -1);
            for (String x : c) if (x.isEmpty()) return new String[0];
            return c;
        }

        private void endQuestion() {
            if (question == null) return;
            if (options.size() != (choice() ? 3 : 2) || right < 0) bad(asked, "a question has " + (choice() ? "three answers, one of them right (+)" : "one answer (=)"));
            else if (new java.util.HashSet<>(options).size() != options.size()) bad(asked, "the same answer twice");
            else if (fa == null || en == null) bad(asked, "a question has a reason in Persian (fa) and in English (en)");
            else item.slots.add(new Slot(item, question, new ArrayList<>(options), right, Collections.emptyList(), fa, en));
            question = fa = en = null;
            options.clear();
            right = -1;
        }

        void finish(Result r) {
            endQuestion();
            for (Item i : set.items) {
                String at = i.part + " " + i.title + ": ";
                boolean said = i.part.startsWith(LISTENING), read = i.part.equals("L1") || i.part.equals("L3") || i.part.equals("W1");
                if (said == i.turns.isEmpty()) bad(start, at + "a listening text is said by somebody");
                if (read == i.text.isEmpty()) bad(start, at + "there is a text to read");
                if (i.part.equals("L2") != (i.offers.size() == 2)) bad(start, at + "two offers");
                if (i.slots.isEmpty() != (i.part.startsWith(SPEAKING) || i.part.equals("W2"))) bad(start, at + "there is something to answer");
                if (!i.part.equals("L1") && !i.part.equals("W1") && i.slots.size() > 1) bad(start, at + "one question");
                if (i.part.startsWith(SPEAKING) && i.models.isEmpty() || i.part.equals("S1") && i.words.isEmpty()
                        || (i.part.equals("S2") || i.part.equals("S3")) && i.models.size() != 2) bad(start, at + "words and model sentences");
            }
            for (String p : PARTS) if (set.part(p).isEmpty()) bad(start, "the part " + p + " is missing");
            if (byNumber(r.sets, set.number) != null) bad(start, "the set " + set.number + " is there twice");
            r.errors.addAll(errors);
            if (errors.isEmpty()) r.sets.add(set);
        }
    }
}
