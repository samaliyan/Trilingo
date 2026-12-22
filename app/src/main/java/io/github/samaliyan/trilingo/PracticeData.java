package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the exercises of a grammar lesson need besides its text (assets/practice/*.txt): wrong sentences about the
 * lesson's own rule, other right answers of its gaps, better hints, and questions not to ask. Pure Java.
 *
 * <pre>
 * === de-weil                                       lesson id
 * right: Ich bleibe heute zu Hause, weil ich krank bin. | امروز خانه می‌مانم، چون مریضم.
 * wrong: Ich bleibe heute zu Hause, weil ich bin krank.        one to three, each surely wrong
 * wrong: Ich bleibe heute zu Hause, weil krank bin ich.
 * why.fa: …   why.en: …   why.de: …                 the lesson's rule that puts it right, one line each
 *
 * also: Ich lerne, ___ ich in Wien studieren will. | da | …   other right answers of a gap of the lesson's examples
 * hint: Er ___ heute nicht kochen. | wollen         the hint in brackets of that gap ("-": no hint)
 * skip: Kennst du ___ Mann?                         a gap never asked
 * skip: das Kino · Wohin                            a table question never asked: its row's first cell · its column's head
 * </pre>
 * A gap is written as the exercise shows it, without its hint: the example with one marked part left out.
 */
final class PracticeData {
    /** "Which sentence is correct?" from the lesson's own rule. */
    static final class Choice {
        final String right, meaning;
        final List<String> wrong = new ArrayList<>();
        final Map<Lang, String> why = new EnumMap<>(Lang.class);

        Choice(String right, String meaning) {
            this.right = right;
            this.meaning = meaning;
        }
    }

    /** All of one lesson. */
    static final class Extra {
        final List<Choice> choices = new ArrayList<>();
        final Map<String, List<String>> also = new HashMap<>();
        final Map<String, String> hints = new HashMap<>();
        final Set<String> skip = new HashSet<>();

        List<String> also(String gap) {
            List<String> a = also.get(gap);
            return a == null ? Collections.emptyList() : a;
        }
    }

    static final Extra NONE = new Extra();

    private PracticeData() {
    }

    /** By lesson id. A line it does not know is an error: the test reads every file. */
    static Map<String, Extra> parse(InputStream in) throws IOException {
        Map<String, Extra> out = new LinkedHashMap<>();
        Extra cur = null;
        Choice choice = null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                String s = line.trim();
                if (s.isEmpty() || s.startsWith("#")) continue;
                if (s.startsWith("=== ")) {
                    cur = out.computeIfAbsent(s.substring(4).trim(), k -> new Extra());
                    choice = null;
                    continue;
                }
                int colon = s.indexOf(':');
                if (cur == null || colon < 0) throw new IOException("practice data: " + s);
                String key = s.substring(0, colon), rest = s.substring(colon + 1).trim();
                String[] cells = rest.split("\\s*\\|\\s*");
                switch (key) {
                    case "right":
                        if (cells.length != 2) throw new IOException("practice data, right: " + s);
                        cur.choices.add(choice = new Choice(cells[0], cells[1]));
                        break;
                    case "wrong":
                        if (choice == null) throw new IOException("practice data, no right sentence: " + s);
                        choice.wrong.add(rest);
                        break;
                    case "why.fa":
                    case "why.en":
                    case "why.de":
                        if (choice == null) throw new IOException("practice data, no right sentence: " + s);
                        choice.why.put(key.endsWith("fa") ? Lang.FA : key.endsWith("en") ? Lang.EN : Lang.DE, rest);
                        break;
                    case "also":
                        if (cells.length < 2) throw new IOException("practice data, also: " + s);
                        for (int i = 1; i < cells.length; i++) cur.also.computeIfAbsent(cells[0], k -> new ArrayList<>()).add(cells[i]);
                        break;
                    case "hint":
                        if (cells.length != 2) throw new IOException("practice data, hint: " + s);
                        cur.hints.put(cells[0], cells[1].equals("-") ? "" : cells[1]);
                        break;
                    case "skip":
                        cur.skip.add(rest);
                        break;
                    default:
                        throw new IOException("practice data: " + s);
                }
            }
        }
        return out;
    }

    /** The gaps of a lesson's examples as the exercises show them, without a hint: the keys of also, hint and skip. */
    static List<String> gaps(Grammar.Lesson l) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.examples.size() && i < l.marked.size(); i++) {
            String plain = l.examples.get(i)[0];
            for (int[] m : Grammar.marks(l.marked.get(i))) out.add(gap(plain, m));
        }
        return out;
    }

    static String gap(String plain, int[] m) {
        return plain.substring(0, m[0]) + "___" + plain.substring(m[1]);
    }

    /** The key of a table question: its row's first cell and its column's head. */
    static String cell(String row, String head) {
        return row + " · " + head;
    }
}
