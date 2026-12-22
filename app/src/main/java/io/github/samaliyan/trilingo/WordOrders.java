package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The other right orders of a sentence's words, for the word-order drill: "Ich gehe heute ins Kino." is as right as
 * "Heute gehe ich ins Kino." A German main clause is cut into its parts (the first part, the conjugated verb, the
 * parts after it); a part that people put first (a time, a place, leider, a known thing) may stand there, the
 * subject then follows the verb, and the part that stood first goes to its usual place in the middle. A clause
 * with weil, wenn … may stand before or after its main clause, "…", sagt sie before or after what is said, bitte in
 * its few places. In English a time or a clause with when, because … may stand first or last.
 *
 * <p>Only what is sure is offered: a sentence whose parts are not all clear, and an order that is possible but sounds
 * odd ("Einen Bruder habe ich"), have no other order here. Pure Java.
 */
final class WordOrders {
    /** More orders of one sentence are not made. */
    static final int MAX = 120;

    private WordOrders() {
    }

    /** Builds the tables that the first sentence needs (a second or so on a slow phone); off the screen thread. */
    static void warmUp(Lang lang, Dict d, Nouns n) {
        String s = lang == Lang.DE ? "Heute gehe ich mit meiner Schwester ins Kino." : "Yesterday I went to the cinema with my sister.";
        List<String> p = SentenceDrills.pieces(s);
        others(s, lang, d, n);
        java.util.Collections.reverse(p);
        OrderHelp.explain(p, s, lang, Lang.EN, d, n);
    }

    /**
     * The other right orders, each as the sentence's pieces ({@link SentenceDrills#pieces}); never the sentence's own.
     * {@code d}: the dictionary of the sentence's language, {@code n}: the German nouns (null: fewer orders are found).
     */
    static List<List<String>> others(String sentence, Lang lang, Dict d, Nouns n) {
        List<List<String>> out = new ArrayList<>();
        if (sentence == null) return out;
        List<String> p = SentenceDrills.pieces(sentence);
        if (p.size() < 2) return out;
        List<int[]> orders = lang == Lang.DE ? new German(sentence, p, d, n).orders()
                : lang == Lang.EN ? new English(sentence, p, d).orders() : Collections.<int[]>emptyList();
        Set<String> seen = new HashSet<>();
        seen.add(key(p));
        for (int[] o : orders) {
            List<String> words = new ArrayList<>();
            for (int i : o) words.add(p.get(i));
            if (words.size() == p.size() && seen.add(key(words))) out.add(words);
        }
        return out;
    }

    /** Whether {@code chosen} is one of the orders (capitals do not count). */
    static boolean among(List<String> chosen, List<List<String>> orders) {
        String k = key(chosen);
        for (List<String> o : orders) if (key(o).equals(k)) return true;
        return false;
    }

    /**
     * Another right order written as a sentence (Heute gehe ich ins Kino.), or null when its capitals and commas are
     * not sure: the word that stood first is written small only when it is no noun, name or Sie for sure.
     */
    static String written(List<String> order, String sentence, Lang lang, Dict d) {
        List<String> p = SentenceDrills.pieces(sentence);
        OrderHelp.Words w = new OrderHelp.Words(sentence, p);
        String end = w.gap[p.size()].trim();
        if (!w.gap[0].isEmpty() || !end.matches("[.!?]?")) return null;
        for (int i = 1; i < p.size(); i++) if (!w.gap[i].trim().isEmpty()) return null;
        String first = p.get(0), low = first.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>(order);
        int at = out.indexOf(first);
        if (at < 0) return null;
        if (at > 0) {
            boolean small;
            if (lang == Lang.DE) {
                if (low.equals("sie") || low.equals("ihr") || low.equals("morgen") || low.startsWith("ihre")) return null;
                small = OrderHelp.SUBJECTS.contains(low) || OrderHelp.article(low) || German.small(low);
                Dict.Entry x = d == null ? null : d.exact(first);
                if (!small && x == null && !Names.is(first)) return null;
            } else {
                boolean name = low.equals("i") || low.startsWith("i'") || low.startsWith("i\u2019") || Names.is(first) || E_WEEKDAYS.contains(low);
                if (!name && (d == null || d.exact(low) == null) && !E_SUBJECTS.contains(low) && !E_DETERMINERS.contains(low)) return null;
                small = !name;
            }
            if (small) out.set(at, low);
        }
        String s = String.join(" ", out);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1) + end;
    }

    /**
     * The parts of a German sentence's main clauses, as {first piece, end, {@link Kind}, 1: a place where somebody or
     * something goes (ins Kino), 2: the subject}: what may stand before the verb as a whole; empty when they are not sure.
     */
    static List<int[]> parts(String sentence, List<String> p, Dict d, Nouns n) {
        return new German(sentence, p, d, n).parts();
    }

    /**
     * An English sentence's subjects and the word that goes with each, as {subject's first piece, its end, the verb}: the
     * verb after it (She lives), or before it in a question (Do you); none when they are not sure.
     */
    static List<int[]> subjectVerbs(String sentence, List<String> p, Dict d) {
        return new English(sentence, p, d).subjectVerbs();
    }

    /** The time an English sentence of one clause ends or starts with, as {first piece, end}; null when there is none. */
    static int[] time(String sentence, List<String> p, Dict d) {
        return new English(sentence, p, d).time();
    }

    private static String key(List<String> words) {
        return String.join(" ", words).toLowerCase(Locale.ROOT);
    }

    static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }

    private static int[] range(int from, int to) {
        int[] r = new int[Math.max(0, to - from)];
        for (int i = 0; i < r.length; i++) r[i] = from + i;
        return r;
    }

    private static int[] join(int[]... parts) {
        int n = 0;
        for (int[] x : parts) n += x.length;
        int[] out = new int[n];
        int at = 0;
        for (int[] x : parts) {
            System.arraycopy(x, 0, out, at, x.length);
            at += x.length;
        }
        return out;
    }

    /** Each of {@code a} followed by each of {@code b}, at most {@link #MAX}. */
    private static List<int[]> product(List<int[]> a, List<int[]> b) {
        List<int[]> out = new ArrayList<>();
        for (int[] x : a) for (int[] y : b) if (out.size() < MAX) out.add(join(x, y));
        return out;
    }

    // ------------------------------------------------------------------ German

    /** What a part of a German clause is; only some of them move. */
    enum Kind {
        /** heute, am Montag, nach dem Essen, jeden Tag. */ TIME,
        /** leider, vielleicht; dann, deshalb; wegen des Regens. */ SENTENCE,
        /** dort, in der Küche (where, not where to). */ PLACE,
        /** mit dem Bus, für das Essen. */ WITH,
        /** ich, man; mir, sich; das. */ PRONOUN,
        /** der Kollege, viele Freunde, Navid. */ NOUN,
        /** Everything else, which stays where it is (nicht, auch, ein adjective, ins Kino, gegessen, ab). */ FIXED
    }

    /** A part of a clause: pieces {@code from} to {@code to} (not included). */
    static final class Part {
        final int from, to;
        Kind kind;
        /** It may belong to the noun before it (or the next part to it): it does not move, nor does anything come between. */
        boolean loose;
        /** NOUN, PRONOUN: may be the subject; may be the direct object; may be a dative; a person; more than one. */
        boolean nominative, accusative, dative, person, plural;
        /** NOUN: with der, die, das, dieser (known); with mein, dein … */
        boolean definite, possessive;
        /** A length of time (zwei Stunden): stays. */
        boolean duration;

        Part(int from, int to, Kind kind) {
            this.from = from;
            this.to = to;
            this.kind = kind;
        }

        int[] pieces() {
            return range(from, to);
        }
    }

    private static final Set<String> TIME_ADVERBS = set("heute morgen gestern vorgestern übermorgen jetzt nun gerade abends morgens mittags "
            + "nachmittags vormittags nachts später bald damals früher manchmal oft meistens seitdem vorher nachher neulich "
            + "inzwischen diesmal bisher tagsüber montags dienstags mittwochs donnerstags freitags samstags sonntags anfangs");
    /** Said after "heute", "gestern" … as one time: heute Abend, morgen früh. */
    private static final Set<String> DAY_PARTS = set("abend morgen früh mittag nachmittag vormittag nacht");
    private static final Set<String> SENTENCE_ADVERBS = set("leider vielleicht natürlich hoffentlich wahrscheinlich dann danach deshalb deswegen "
            + "trotzdem außerdem zuerst zunächst endlich plötzlich schließlich normalerweise eigentlich bestimmt sicher "
            + "tatsächlich zufällig glücklicherweise anschließend");
    /** Of these only a few are said first as well as in the middle: bestimmt, eigentlich, sicher stay where they are. */
    private static final Set<String> NOT_TO_FRONT = set("bestimmt sicher eigentlich gerade nun früher später bald tatsächlich zufällig endlich zuerst oft");
    /** Said first with a sense they do not have in the middle (Da kommt er; Darum …; So …), or the other way round. */
    private static final Set<String> NOT_TO_MIDDLE = set("da darum so nun also sonst daher davor dazu");
    private static final Set<String> PLACE_ADVERBS = set("hier dort draußen drinnen oben unten nebenan unterwegs zuhause");
    private static final Set<String> DAYS = set("montag dienstag mittwoch donnerstag freitag samstag sonntag sonnabend");
    private static final Set<String> MONTHS = set("januar februar märz april mai juni juli august september oktober november dezember");
    private static final Set<String> TIME_NOUNS = set("abend morgen mittag nachmittag vormittag nacht mitternacht wochenende tag tage tagen "
            + "woche wochen monat monate monaten jahr jahre jahren stunde stunden minute minuten sekunde sekunden moment augenblick "
            + "zeit januar februar märz april mai juni juli august september oktober november dezember sommer winter frühling herbst "
            + "anfang ferien pause frühstück mittagessen abendessen essen geburtstag feiertag weihnachten ostern neujahr nowruz "
            + "arbeitstag schultag kurstag montagmorgen montagabend dienstagabend mittwochmorgen mittwochabend donnerstagabend "
            + "freitagabend freitagnachmittag samstagmorgen samstagabend samstagnachmittag sonntagmorgen sonntagabend "
            + "sonntagnachmittag monatsende jahrhundert schluss");
    /** Things that happen: nach der Arbeit, vor dem Kurs, beim Essen are times. */
    private static final Set<String> EVENTS = set("arbeit schule kurs unterricht prüfung besichtigung gespräch hochzeit party fest film konzert "
            + "elternabend operation trauung feier spiel training sitzung besprechung reise fahrt urlaub besuch termin schicht "
            + "umzug putzen kochen zähneputzen aufräumen einkaufen lernen lesen spielen streit unfall regen gewitter tod geburt krieg "
            + "anmeldung abfahrt ankunft versuch duschen schlafen");
    private static final Set<String> NEXT_LAST = set("nächsten nächste nächstes letzten letzte letztes kommenden kommende vorigen vorige voriges");
    private static final Set<String> DAY_AFTER = set("später danach darauf vorher davor lang");
    private static final Set<String> PERSONS = set("mann frau kind kinder junge jungen mädchen baby vater mutter väter mütter eltern bruder brüder "
            + "schwester schwestern sohn söhne tochter töchter onkel tante tanten cousin cousine oma opa großmutter großvater enkel "
            + "leute mensch menschen freund freunde nachbar nachbarn kollege kollegen chef gast gäste kunde kunden arzt ärzte lehrer "
            + "schüler student studenten verkäufer kellner vermieter hausmeister friseur bäcker polizist fahrer beamte familie herr "
            + "männer frauen kinder zuschauer besucher fahrgäste handwerker mechaniker trainer spieler sänger fotograf bote "
            + "paketbote paar geschwister klasse gruppe team firma dame damen herren mieter patient patienten richter anwalt berater "
            + "kinderarzt schwiegermutter schwiegervater teilnehmer passant passanten");
    private static final Set<String> TITLES = set("herr herrn frau familie doktor professor onkel tante");
    /** A thing measured or counted, before what it is made of: zwei Bund Petersilie, ein Glas Wasser, eine Stunde Zeit. */
    private static final Set<String> MEASURES = set("bund kilo gramm pfund liter glas gläser tasse tassen flasche flaschen stück scheibe scheiben "
            + "dose dosen teller paket packung stunde stunden minute minuten tag tage woche wochen monat monate jahr jahre euro cent "
            + "prozent grad meter kilometer paar menge art thema");
    private static final Set<String> SUBJECT_PRONOUNS = set("ich du er wir man");
    private static final Set<String> OBJECT_PRONOUNS = set("mich dich ihn mir dir ihm uns euch ihnen sich");
    private static final Set<String> DATIVE_PRONOUNS = set("mir dir ihm uns euch ihnen");
    private static final Set<String> CONTRACTED = set("im am zum zur vom beim ins ans aufs");
    private static final Set<String> PREPS = set("in an auf aus bei mit nach von zu vor seit für um gegen ohne durch über unter neben hinter "
            + "zwischen während wegen trotz bis ab außer gegenüber statt");
    private static final Set<String> SMALL_ADJECTIVES = set("beiden anderen ganzen");
    /** Words before an adjective: ein sehr alter Mann, die ganz kleinen. */
    private static final Set<String> BEFORE_ADJECTIVE = set("sehr ganz zu so etwas ziemlich besonders");
    /** Verbs of movement and putting: a direction after the object belongs to them (bringt das Auto in die Werkstatt). */
    private static final Set<String> MOVES = set("bringen stellen legen setzen tragen schicken nehmen hängen ziehen stecken werfen holen laden "
            + "fahren gehen kommen laufen fliegen reisen ziehen steigen schreiben");
    private static final Set<String> VEHICLES = set("bus zug auto fahrrad rad bahn taxi flugzeug schiff straßenbahn");
    /** Verbs without an object: a noun after them is their subject. */
    private static final Set<String> ONLY_SUBJECT = set("kommen stehen liegen sitzen hängen passieren fehlen bleiben fahren warten wohnen klingeln laufen");
    /** Verbs with a dative and an accusative, or a dative only: der Frau after a noun may be their dative, not a genitive. */
    private static final Set<String> WITH_DATIVE = set("geben zeigen schicken bringen erklären helfen danken antworten sagen erzählen schenken "
            + "empfehlen leihen kaufen gehören gefallen schmecken fehlen passen passieren folgen gratulieren machen schreiben raten "
            + "glauben kochen reichen versprechen erlauben verbieten anbieten bieten holen backen verkaufen");
    /** Verbs whose dative person is said first as well: Mir gefällt die Wohnung, Die Wohnung gefällt mir. */
    private static final Set<String> DATIVE_FIRST = set("gefallen schmecken fehlen passen passieren");
    /** Said before or after what somebody says. */
    private static final Set<String> SAYING = set("sagen fragen antworten rufen denken schreiben erklären flüstern meinen lachen seufzen erzählen "
            + "lächeln murmeln schreien bitten");
    /** Linking verbs: what follows them is no object, and their place does not come first by itself. */
    private static final Set<String> LINKING = set("sein bleiben werden heißen");
    /** Verbs that take an "mit", "an", "für" of their own: it does not come first. */
    private static final Set<String> WITH_OWN = set("sprechen reden telefonieren anfangen aufhören beginnen rechnen beschäftigen spielen handeln "
            + "umgehen verheiraten interessieren entscheiden danken sorgen halten kämpfen sein gehen bezahlen");
    /** Verbs with an "an" of their own (arbeitet an einem Projekt, nimmt am Kurs teil). */
    private static final Set<String> AN_OWN = set("arbeiten nehmen teilnehmen leiden sterben zweifeln hängen liegen erkennen erkranken gehen fahren kommen "
            + "vorbeigehen laufen schreiben klopfen klingeln");

    /** The adverbial clauses that stand before or after the main clause (sodass, denn, dass, ob stay after it). */
    private static final Set<String> MOVABLE_CLAUSES = set("weil wenn obwohl bevor nachdem als sobald während falls bis damit seit seitdem solange da");
    /** A word at the end of the main clause that points at the clause after it: they stay together (erst, wenn). */
    private static final Set<String> POINTS_ON = set("erst nur auch schon immer so nicht dann deshalb darum gerade besonders vor selbst noch kurz sofort gleich "
            + "daran darauf davon dafür darüber dagegen dazu es das genau");

    /** The orders of one German sentence. */
    private static final class German {
        final List<String> p;
        final OrderHelp.Words w;
        final Dict d;
        final Nouns nouns;

        German(String sentence, List<String> p, Dict d, Nouns nouns) {
            this.p = p;
            this.w = new OrderHelp.Words(sentence, p);
            this.d = d;
            this.nouns = nouns;
        }

        String low(int i) {
            return i >= 0 && i < p.size() ? w.low(i) : "";
        }

        boolean in(Set<String> s, int i) {
            return s.contains(low(i));
        }

        /** A word written small inside a sentence (heute, in, dann, jeden). */
        static boolean small(String low) {
            return TIME_ADVERBS.contains(low) || SENTENCE_ADVERBS.contains(low) || PLACE_ADVERBS.contains(low) || PREPS.contains(low)
                    || CONTRACTED.contains(low) || NEXT_LAST.contains(low);
        }

        // -------------------------------------------------------------- the sentence

        List<int[]> parts() {
            List<int[]> out = new ArrayList<>();
            for (int[] u : OrderHelp.units(w)) {
                int o = u[2] == 1 ? u[0] : OrderHelp.afterInterjections(w, u[0], u[1], d);
                if (u[1] - o < 2) continue;
                Clause c = u[2] == 1 ? afterVerb(o, u[1]) : clause(o, u[1]);
                while (c != null) {
                    if (c.front != null) add(c.front, c.v, c.front == c.subject, out);
                    if (c.subject != null && c.subject != c.front) add(c.subject, c.v, true, out);
                    for (Part x : c.middle) add(x, c.v, false, out);
                    int k = c.end + 1;
                    c = k + 1 < u[1] && in(OrderHelp.CLAUSE_JOINS, k - 1) && !OrderHelp.verbAt(w, k, 0, d) ? clause(k, u[1]) : null;
                }
            }
            return out;
        }

        private void add(Part x, int v, boolean subject, List<int[]> out) {
            boolean to = x.kind == Kind.FIXED && x.to - x.from > 1 && in(set("in ins im nach zu zum zur auf aufs an ans"), x.from) && !in(set("zu ende"), x.to - 1)
                    && w.upper(x.to - 1) && verb(v, MOVES);
            out.add(new int[]{x.from, x.to, x.kind.ordinal(), to ? 1 : subject ? 2 : 0});
        }

        List<int[]> orders() {
            List<int[]> units = OrderHelp.units(w);
            int n = units.size();
            // „…“, sagt sie: what is said and who says it change places
            int[] last = units.get(n - 1), firstUnit = units.get(0);
            boolean saidAfter = n > 1 && last[2] == 1 && quoted(0, n - 1, units) && w.depth[last[0]] == 0;
            boolean saidBefore = n > 1 && w.depth[firstUnit[0]] == 0 && w.gap[firstUnit[1]].contains(":") && quoted(1, n, units);
            List<int[]> all = null;
            for (int[] u : units) {
                List<int[]> v = u == last && saidAfter ? frame(u, true) : unit(u[0], u[1], w.gap[u[1]]);
                all = all == null ? v : product(all, v);
            }
            if (saidAfter) {
                List<int[]> quote = quote(units.subList(0, n - 1));
                all.addAll(product(frame(last, false), quote));
            } else if (saidBefore) {
                List<int[]> after = frame(firstUnit, true);
                if (!after.isEmpty()) all.addAll(product(quote(units.subList(1, n)), after));
            }
            return all;
        }

        private List<int[]> quote(List<int[]> units) {
            List<int[]> q = null;
            for (int[] u : units) {
                List<int[]> v = unit(u[0], u[1], w.gap[u[1]]);
                q = q == null ? v : product(q, v);
            }
            return q;
        }

        private boolean quoted(int from, int to, List<int[]> units) {
            for (int k = from; k < to; k++) for (int i = units.get(k)[0]; i < units.get(k)[1]; i++) if (w.depth[i] == 0) return false;
            return true;
        }

        /**
         * The clause that says who speaks, as it stands after what is said ({@code verbFirst}: sagt sie leise) or
         * before it (sie sagt leise); empty when it is no such simple clause (sagt sie und lacht).
         */
        private List<int[]> frame(int[] u, boolean verbFirst) {
            List<int[]> out = new ArrayList<>();
            int s = u[0], e = u[1];
            boolean own = u[2] == 1 == verbFirst;
            if (own) out.add(range(s, e));
            Clause c = u[2] == 1 ? afterVerb(s, e) : clause(s, e);
            if (c == null || c.end != e || c.subject == null || c.lead > 0) return out;
            // ruft Mina an: „…“; ruft den Kellner: „…“ do not say the words themselves
            if (verb(c.v, set("rufen"))) for (Part x : c.middle) if (x.kind == Kind.NOUN || low(x.from).equals("an")) return out;
            // schreibt Mina eine Nachricht: „…“: not the words themselves either
            for (Part x : c.middle) if (x.kind == Kind.NOUN && x.accusative && !x.person) return out;
            boolean says = verb(c.v, SAYING);
            for (Part x : c.middle) for (int i = x.from; i < x.to; i++) says |= verb(i, SAYING);
            if (!says) return out;
            for (int i = s; i < e; i++) if (low(i).equals("und")) return out;
            if (c.front == null) c.front = c.subject;
            for (int[] o : c.orders(verbFirst ? c.middleOnly : c.subject)) out.add(o);
            return out;
        }

        /** The orders of one sentence (the pieces s to e), its own first. */
        private List<int[]> unit(int s, int e, String end) {
            List<int[]> out = new ArrayList<>();
            out.add(range(s, e));
            boolean question = end.indexOf('?') >= 0, bang = end.indexOf('!') >= 0;
            please(s, e, question, bang, out);
            if (question) return out;
            int o = OrderHelp.afterInterjections(w, s, e, d);
            int[] before = range(s, o);
            List<int[]> v = clauses(o, e);
            for (int[] x : v) out.add(join(before, x));
            return out;
        }

        /** The clauses from o to e: each with its own orders, and a clause with weil, wenn … before or after its main clause. */
        private List<int[]> clauses(int o, int e) {
            List<int[]> out = new ArrayList<>();
            out.add(range(o, e));
            if (e - o < 3 || out.size() >= MAX) return out;
            // Seitdem trinken sie Tee: seitdem, da with the verb after it start a main clause
            boolean adverb = in(set("seitdem da"), o) && OrderHelp.verbAt(w, o + 1, o, d);
            // Seit zwei Monaten sucht er …, Während der Arbeit …: a preposition, no clause after it
            if (in(set("seit während bis"), o)) {
                int c = o + 1;
                while (c < e && !w.breakBefore(c)) c++;
                adverb = c >= e || !wholeClause(o, c);
            }
            if (!adverb && (in(OrderHelp.SUBORDINATORS, o) || in(MOVABLE_CLAUSES, o) && !w.breakBefore(o + 1))) {
                subordinateFirst(o, e, out);
                return out;
            }
            Clause c = clause(o, e);
            if (c == null) {
                int[] x = turned(o, e);
                if (x != null) out.add(x);
            }
            if (c == null || c.end - o < 3) return out;
            int[] tail = range(c.end, e);
            List<int[]> rest = Collections.singletonList(tail);
            if (c.end < e) {
                // …, aber er … : the next clause has its own orders (never its verb first: … und trinke Tee)
                int k = c.end;
                if (in(OrderHelp.CLAUSE_JOINS, k) && k + 3 < e && !OrderHelp.verbAt(w, k + 1, 0, d)) {
                    rest = new ArrayList<>();
                    for (int[] x : clauses(k + 1, e)) rest.add(join(new int[]{k}, x));
                } else if (w.breakBefore(k)) {
                    c.tail = true;
                } else {
                    c.shared = true;
                }
            }
            List<int[]> own = c.orders(null);
            own.add(0, range(o, c.end));
            out.addAll(product(own, rest));
            // Er bleibt zu Hause, weil er krank ist: the clause first
            int k = c.end;
            if (k < e && in(MOVABLE_CLAUSES, k) && w.gap[k].contains(",") && !w.upper(k) && wholeClause(k, e)
                    && !in(POINTS_ON, k - 1) && !comparison(o, k) && !(low(k).equals("als") && in(TIME_NOUNS, k - 1))) {
                int lead = c.lead;
                for (int[] x : c.orders(c.middleOnly)) {
                    if (lead > 0) continue;                             // aber …, und …: stays
                    out.add(join(range(k, e), x));
                }
            }
            return out;
        }

        /**
         * A main clause whose parts are not all sure, but its start is: Seit gestern hat er …, Er hat seit gestern …: a
         * time, a place or leider, dann … stands first or right behind the verb, its subject at the other place; the rest
         * stays as it is. Null when it does not start so.
         */
        private int[] turned(int o, int e) {
            int i = in(set("und aber denn oder doch sondern"), o) ? o + 1 : o;
            if (i >= e - 3 || in(OrderHelp.W_WORDS, i)) return null;
            Part f = part(i, e, true, true);
            // Den ganzen Nachmittag ist er …
            if (f != null && f.duration && low(i + 1).startsWith("ganze")) f = new Part(i, f.to, Kind.TIME);
            int who = f != null && (f.kind == Kind.TIME || f.kind == Kind.SENTENCE || f.kind == Kind.PLACE) ? i : who(i, e, true);
            if (who > i) {
                if (w.breakBefore(who) || !OrderHelp.verbAt(w, who, o, d)) return null;
                int k = weak(who + 1, e), v = who;
                // Es kamen viele Leute: es is no subject there
                if (low(i).equals("es") && !in(set("ist war gibt gab geht ging wird wurde regnet regnete dauert dauerte"), v)) return null;
                if (k >= e || w.breakBefore(k)) return null;
                Part x = part(k, e, false, false);
                if (x == null || x.to >= e || !movable(x, v, e) || late(x, v) || x.to - x.from == 1 && in(NOT_TO_FRONT, x.from) || in(set("bis von zum"), x.from)) return null;
                if (x.kind == Kind.PLACE && x.to - x.from > 1 && (w.breakBefore(x.to) || in(set("und oder"), x.to) || verb(v, LINKING) || !placeFirst(x))) return null;
                // heute noch nicht, gestern erst: said together
                if (x.kind != Kind.PLACE && in(set("noch schon erst"), x.to)) return null;
                return join(range(o, i), range(x.from, x.to), new int[]{v}, range(i, who), range(v + 1, k), range(x.to, e));
            }
            while (f != null && f.kind == Kind.TIME && f.to < e && !OrderHelp.verbAt(w, f.to, o, d)) {
                Part g = w.breakBefore(f.to) ? null : part(f.to, e, false, false);
                f = g == null || g.kind != Kind.TIME ? null : new Part(f.from, g.to, Kind.TIME);
            }
            if (f == null || f.to >= e - 2 || w.breakBefore(f.to) || !OrderHelp.verbAt(w, f.to, o, d) || !movable(f, f.to, e)
                    || f.to - f.from == 1 && in(NOT_TO_MIDDLE, f.from)) return null;
            int v = f.to, a = weak(v + 1, e), b = who(a, e, false);
            if (b <= a || b >= e) return null;
            int k = weak(b, e);
            // Seitdem weiß sie, dass …; not: Dann kam Mina, die …
            if (k >= e || w.breakBefore(k) && !w.gap[k].contains(",") || w.breakBefore(k) && !in(OrderHelp.SUBJECTS, a) && !in(OrderHelp.SUBORDINATORS, k)
                    && !in(OrderHelp.W_WORDS, k)) return null;
            // Dann sieht sie der Verkäufer: sie may be the object
            if (in(set("sie es"), a) && !p.get(a).equals("Sie") && k < e && (in(set("der ein"), k) || name(k))) return null;
            if (f.kind == Kind.PLACE && verb(v, LINKING) && !in(OrderHelp.SUBJECTS, a)) return null;
            // a place comes after a time (Er hat heute in Köln …), a short time before a long one
            if (k < e) {
                Part next = w.breakBefore(k) ? null : part(k, e, false, false);
                if (next != null && (next.kind == Kind.TIME || next.kind == Kind.SENTENCE) && (f.kind == Kind.PLACE || next.to - next.from == 1)) return null;
            }
            return join(range(o, i), range(a, b), new int[]{v}, range(v + 1, a), range(b, k), range(f.from, f.to), range(k, e));
        }

        /** Ich komme eine halbe Stunde später: how much later, not when. */
        private boolean late(Part x, int v) {
            return x.to - x.from > 1 && low(x.to - 1).equals("später") && verb(v, set("kommen ankommen anfangen beginnen"));
        }

        /** A time, a place, leider, dann … that is sure to end where it does. */
        private boolean movable(Part x, int v, int e) {
            if (x.kind != Kind.TIME && x.kind != Kind.SENTENCE && x.kind != Kind.PLACE || x.duration) return false;
            if (x.to >= e || x.to - x.from == 1) return true;
            // in dem Haus, das …; am Anfang von …, in der Schule am Markt, am Montag um neun
            if (w.breakBefore(x.to) && in(set("der die das den dem wo"), x.to) || in(set("von vom aus"), x.to)) return false;
            return x.kind != Kind.PLACE || w.breakBefore(x.to) || !in(PREPS, x.to) && !in(CONTRACTED, x.to);
        }

        /** In the, at the …: a place people start a sentence with (beim Bürgeramt, in der Hütte), not in einem Büro. */
        private boolean placeFirst(Part x) {
            return in(set("im beim"), x.from) || in(set("in auf bei neben hinter"), x.from) && (OrderHelp.article(p.get(x.from + 1)) && !low(x.from + 1).startsWith("ein") || in(PLACES, x.from + 1));
        }

        /** Where the subject that starts at a ends, when it is one for sure: er, Mina, Mina und Navid, der Vermieter; else a. */
        private int who(int a, int e, boolean first) {
            if (a >= e) return a;
            if (in(set("ich du er sie es wir man"), a)) return a + 1;
            if (w.upper(a) && Names.is(p.get(a)) && !in(PLACES, a)) {
                int k = a + 1;
                if (k + 1 < e && low(k).equals("und") && w.upper(k + 1) && Names.is(p.get(k + 1))) k += 2;
                else if (first && k < e && w.upper(k) && name(k)) k++;
                // Mina Ahmadi: where the name ends is not sure (Mina Ghormeh Sabzi kochen: three words are no name)
                return !first && k < e && w.upper(k) && !w.breakBefore(k) && name(k) && !(k + 1 < e && w.upper(k + 1) && !w.breakBefore(k + 1) && name(k + 1)) ? a : k;
            }
            Part n = first || low(a).equals("der") ? noun(a, e, false) : null;
            if (n == null || n.kind != Kind.NOUN || !n.person || !n.nominative || n.accusative && !first) return a;
            return !first && n.to < e && (preposition(new Part(n.to, n.to + 1, Kind.FIXED)) || in(set("der des und"), n.to)) ? a : n.to;
        }

        /** Where the short pronouns that start at i end: mich, ihm, sich; das without a noun. */
        private int weak(int i, int e) {
            int k = i;
            while (k < e && !w.breakBefore(k) && (in(set("mich dich ihn mir dir ihm uns euch ihnen sich"), k) || p.get(k).equals("Ihnen") || low(k).equals("das")
                    && (k + 1 >= e || w.breakBefore(k + 1) || !w.upper(k + 1) && !adjective(k + 1)))) k++;
            return k;
        }

        /** Als er kam, … / Weil es regnet, …: the verb of the sentence after the comma, then its subject. */
        private void subordinateFirst(int o, int e, List<int[]> out) {
            if (!in(MOVABLE_CLAUSES, o)) return;
            int c = -1;
            for (int i = o + 1; i < e && c < 0; i++) if (w.breakBefore(i)) c = i;
            if (c < 0 || !w.gap[c].contains(",") || !wholeClause(o, c)) return;
            Clause m = afterVerb(c, e);
            if (m == null || m.end != e || m.subject == null || in(POINTS_ON, e - 1)) return;
            // Als Leila kam, lachte sie: turned round, "sie" would be somebody else
            boolean named = false;
            for (int i = o + 1; i < c; i++) named |= w.upper(i) && !p.get(i).equals("Sie");
            if (named && (in(set("er sie es"), m.subject.from) || pronounInside(c, e))) return;
            m.front = m.subject;
            for (int[] x : m.orders(m.subject)) out.add(join(x, range(o, c)));
        }

        private boolean pronounInside(int a, int b) {
            for (int i = a; i < b; i++) if (in(set("ihn ihm ihr ihnen sein seine seinen seinem seiner ihre ihren ihrem ihrer"), i)) return true;
            return false;
        }

        /** A clause of its own from o to e: a subject and the conjugated verb at its end, no comma inside. */
        private boolean wholeClause(int o, int e) {
            if (e - o < 3) return false;
            for (int i = o + 1; i < e; i++) if (w.breakBefore(i)) return false;
            return !w.upper(e - 1) && OrderHelp.clauseVerb(p.get(e - 1), d) && !low(e - 2).equals("zu");
        }

        private boolean comparison(int a, int k) {
            if (!low(k).equals("als")) return false;
            for (int i = a; i < k; i++) if (low(i).endsWith("er") && !w.upper(i) && i > a && !in(SUBJECT_PRONOUNS, i)
                    && !in(set("aber immer wieder unter über hinter der ihr einer meiner seiner dieser jeder"), i)
                    || in(set("mehr so lieber anders"), i)) return true;
            return false;
        }

        // -------------------------------------------------------------- bitte

        /**
         * bitte in a request: Bitte kommen Sie herein. Kommen Sie bitte herein. Kommen Sie herein, bitte. In a question
         * not first (Bitte, können Sie … is another thing to say).
         */
        private void please(int s, int e, boolean question, boolean bang, List<int[]> out) {
            int at = -1;
            for (int i = s; i < e; i++) if (low(i).equals("bitte")) {
                if (at >= 0) return;
                at = i;
            }
            if (at < 0 || e - s < 3) return;
            for (int i = s + 1; i < e; i++) if (w.breakBefore(i) && i != at && i != at + 1) return;
            List<Integer> rest = new ArrayList<>();
            for (int i = s; i < e; i++) if (i != at) rest.add(i);
            List<String> words = new ArrayList<>();
            for (int i : rest) words.add(p.get(i));
            boolean asks = question && OrderHelp.verbFirst(words, d);
            boolean orders = !question && OrderHelp.command(words, false, true, d) == 0;
            if (!asks && !orders) return;
            int after = 1;
            boolean formal = words.get(1).equals("Sie") || asks && (OrderHelp.SUBJECTS.contains(words.get(1).toLowerCase(Locale.GERMAN)));
            if (asks && !formal) return;
            if (formal) after = 2;
            // behind the short pronouns: Können Sie mir bitte helfen?
            while (after < words.size() - 1 && (OBJECT_PRONOUNS.contains(words.get(after).toLowerCase(Locale.GERMAN)) || words.get(after).equals("es")
                    || words.get(after).equals("das") && !w.upper(rest.get(after + 1)))) after++;
            Set<Integer> places = new LinkedHashSet<>();
            if (orders) places.add(0);
            if (after < words.size() && !OBJECT_PRONOUNS.contains(words.get(after).toLowerCase(Locale.GERMAN))) places.add(after);
            if (!w.gap[e].contains(":")) places.add(words.size());
            for (int k : places) {
                int[] x = new int[e - s];
                for (int i = 0, j = 0; i < x.length; i++) x[i] = i == k ? at : rest.get(j++);
                out.add(x);
            }
        }

        // -------------------------------------------------------------- a main clause

        /** A main clause from {@code a}: its first part, its verb and the parts after it, up to {@code end}. */
        private final class Clause {
            int a, lead, v, end;
            /** The part before the verb (null: none, the clause follows a quote or another clause). */
            Part front;
            Part subject;
            /** The parts after the verb without the subject, in their order. */
            final List<Part> middle = new ArrayList<>();
            /** Pronouns before the subject (Dann sieht ihn der Verkäufer): how many of {@link #middle}. */
            int beforeSubject;
            /** Something follows after a comma that may belong to the last part (…, der dort wohnt): the last part stays last. */
            boolean tail;
            /** … und geht weiter: the next verb has the same subject. */
            boolean shared;
            /** Asked of {@link #orders} for no first part at all: the verb comes first (after a quote or a clause). */
            final Part middleOnly = new Part(0, 0, Kind.FIXED);

            /**
             * The orders with {@code only} first, or (null) with each part that may stand first. The clause's own order
             * is among them when it follows the rules.
             */
            List<int[]> orders(Part only) {
                Set<String> seen = new HashSet<>();
                List<int[]> out = new ArrayList<>();
                List<Part> firsts = new ArrayList<>();
                if (only != null) firsts.add(only);
                else {
                    if (front == null) return out;
                    firsts.add(front);
                    if (front != subject && subject != null && subjectMoves()) firsts.add(subject);
                    for (Part x : middle) if (mayBeFirst(x)) firsts.add(x);
                }
                boolean frontMoves = front == null || front == subject || front == middleOnly || toMiddle(front);
                for (Part f : firsts) {
                    if (f == subject && front != subject && !subjectMoves()) continue;
                    if (f != front && !frontMoves) continue;
                    List<Part> rest = new ArrayList<>(middle);
                    rest.remove(f);
                    List<List<Part>> rests = new ArrayList<>();
                    if (front == null || f == front || front == subject || front == middleOnly) {
                        rests.add(rest);
                        swaps(rest, rests);
                    } else insert(front, rest, rests);
                    for (List<Part> r : rests) for (List<Part> q : withSubject(f, r)) {
                        if (tail && !sameEnd(q) && !lastAlone(q)) continue;
                        int[] o = join(range(a, a + lead), f == middleOnly ? new int[0] : f.pieces(), new int[]{v});
                        for (Part x : q) o = join(o, x.pieces());
                        if (seen.add(Arrays.toString(o))) out.add(o);
                    }
                }
                return out;
            }

            /** The last part of the clause is the last one here too. */
            private boolean sameEnd(List<Part> q) {
                return !q.isEmpty() && q.get(q.size() - 1).to == end;
            }

            /** Seitdem weiß sie, dass … → Sie weiß seitdem, dass …: nothing but short pronouns stood before the comma. */
            private boolean lastAlone(List<Part> q) {
                if (front == null || q.isEmpty() || q.get(q.size() - 1) != front || subject.kind != Kind.PRONOUN || !early(front)) return false;
                for (Part x : middle) if (!weak(x)) return false;
                return true;
            }

            /** The subject after the verb (when it is not first): before or after the short pronouns when it is a noun. */
            private List<List<Part>> withSubject(Part first, List<Part> rest) {
                List<List<Part>> out = new ArrayList<>();
                if (first == subject || subject == null) {
                    out.add(rest);
                    return out;
                }
                int k = 0;
                // heute ruft mich eine Firma an: a new thing after the pronoun; heute sieht Reza sie, not heute sieht sie Reza; seine Schwester aus Hamburg stays in one piece
                if (subject.loose) k = Math.min(beforeSubject, rest.size());
                else if (subject.kind == Kind.NOUN && !(beforeSubject == 0 && !rest.isEmpty() && in(set("sie es"), rest.get(0).from))) while (k < rest.size() && weak(rest.get(k))) k++;
                for (int at : subject.loose || k == 0 ? new int[]{k} : known(subject) ? new int[]{0, k} : new int[]{k}) {
                    List<Part> q = new ArrayList<>(rest);
                    q.add(at, subject);
                    out.add(q);
                }
                return out;
            }

            /** The subject may leave its place after the verb: it is sure where it ends. */
            private boolean subjectMoves() {
                if (subject.loose || front.duration && low(subject.from).startsWith("kein")) return false;       // Drei Tage lang kam keine Antwort
                boolean linking = verb(v, LINKING);
                if (linking && subject.kind == Kind.NOUN && low(front.from).equals("hier")) return false;        // Hier ist deine PIN
                // Heute ist Samstag. Da ist kein Käse. Überall sind Menschen: what there is stays after the verb
                if (linking && subject.kind == Kind.NOUN && !known(subject)) return false;
                return true;
            }

            /** The part that stands first may stand in the middle too. */
            private boolean toMiddle(Part x) {
                switch (x.kind) {
                    case TIME: case SENTENCE: case PLACE: case WITH:
                        return !(x.to - x.from == 1 && in(NOT_TO_MIDDLE, x.from));
                    case PRONOUN:
                        return low(x.from).equals("das") || in(DATIVE_PRONOUNS, x.from);
                    case NOUN:
                        return x.accusative && !x.loose && (x.definite || x.possessive);
                    default:
                        return x.duration && low(x.from + 1).startsWith("ganze");       // Den ganzen Nachmittag ist er zu Hause geblieben
                }
            }

            /** A part after the verb that people put first. */
            private boolean mayBeFirst(Part x) {
                int i = middle.indexOf(x);
                Part before = i > 0 ? middle.get(i - 1) : null;
                // schon um acht, nicht am Montag, auch heute: the small word belongs to it
                // in München arbeitet er in einem Büro: a town, not a room in a house
                boolean town = x.kind == Kind.PLACE && before != null && before.kind == Kind.PLACE && in(PLACES, x.to - 1);
                if (x.loose && !town || before != null && before.kind == Kind.FIXED && before.to == x.from && in(HOLDS_ON, before.from)) return false;
                int others = 0;
                boolean place = front != null && front.kind == Kind.PLACE;
                for (Part y : middle) if (y != x) {
                    if (!(early(y) && y.to - y.from == 1)) others++;
                    place |= y.kind == Kind.PLACE;
                }
                Part after = i + 1 < middle.size() ? middle.get(i + 1) : null;
                // jetzt schon, heute noch nicht: said together
                if (early(x) && after != null && after.kind == Kind.FIXED && in(set("schon noch"), after.from)) return false;
                boolean linking = verb(v, LINKING);
                switch (x.kind) {
                    case TIME:
                        return !x.duration && !(x.to - x.from == 1 && in(NOT_TO_FRONT, x.from)) && !in(set("bis von zum"), x.from) && !late(x, v);
                    case SENTENCE:
                        return !(x.to - x.from == 1 && in(NOT_TO_FRONT, x.from));
                    case PLACE:
                        return !linking && !tail && others > 0 && (town || !place) && (x.to - x.from == 1 || in(set("in im bei beim auf neben hinter"), x.from)
                                || in(set("an am"), x.from) && verb(v, set("stehen warten treffen")));
                    case WITH:
                        return others > 0 && !tail && !reflexive() && !verb(v, WITH_OWN) && knownWith(x);
                    case PRONOUN:
                        if (low(x.from).equals("das")) return x.accusative && subject.kind == Kind.PRONOUN && !linking && !shared && !tail;
                        return in(DATIVE_PRONOUNS, x.from) && i == 0 && (verb(v, DATIVE_FIRST) && subject.kind == Kind.NOUN && (front == subject || known(subject))
                                || verb(v, set("gehen")) && low(subject.from).equals("es"));
                    case NOUN:
                        // den Film habe ich gestern gesehen: a known thing, with more of the sentence after the verb
                        return x.accusative && !x.person && x.definite && !linking && others > 0 && !hasDative() && !reflexive() && !shared && !tail
                                && (subject.kind == Kind.PRONOUN && !low(subject.from).equals("es") || subject.person && (known(subject) || in(TITLES, subject.from)));
                    default:
                        return false;
                }
            }

            private boolean reflexive() {
                for (Part y : middle) if (y.kind == Kind.PRONOUN && in(set("sich mich dich uns euch"), y.from)) return true;
                return false;
            }

            /** With "mit" or "für" and a known thing or person: mit dem Bus, für das Essen (not mit Karte, für heute). */
            private boolean knownWith(Part x) {
                return x.to - x.from >= 3 && (OrderHelp.article(p.get(x.from + 1)) || in(set("den dem der die das"), x.from + 1));
            }

            private boolean hasDative() {
                for (Part y : middle) if (y.kind == Kind.NOUN && (y.person || y.dative && !y.accusative) || y.kind == Kind.PRONOUN && in(DATIVE_PRONOUNS, y.from)
                        || low(y.from).equals("allen")) return true;
                return false;
            }

            /** The orders of {@code rest} with the part x, which stood first, at each of its places in the middle. */
            private void insert(Part x, List<Part> rest, List<List<Part>> out) {
                int k = 0;
                while (k < rest.size() && weak(rest.get(k))) k++;
                Set<Integer> places = new LinkedHashSet<>();
                if (x.kind == Kind.PRONOUN) {
                    // das: Ich kenne das. Er hat mir das gesagt. A dative pronoun: Die Wohnung gefällt mir.
                    places.add(low(x.from).equals("das") ? k : 0);
                } else if (x.kind == Kind.NOUN) {
                    if (hasDative()) return;
                    places.add(k);
                    int j = k;
                    while (j < rest.size() && early(rest.get(j))) places.add(++j);
                } else if (x.duration) {
                    places.add(k);
                } else {
                    int j = k;
                    // Drei Tage später geht es Reza besser: es geht Reza …
                    boolean person = verb(v, set("gehen")) && low(subject.from).equals("es") && j < rest.size() && rest.get(j).kind == Kind.NOUN;
                    if (early(x)) {
                        if (!person) places.add(j);
                        // leider and a time either way (deshalb am Freitag, am Freitag deshalb); jetzt before a longer time
                        if (j < rest.size() && early(rest.get(j))) {
                            Part y = rest.get(j);
                            boolean shortFirst = y.to - y.from == 1 && x.kind == Kind.TIME && y.kind == Kind.TIME && x.to - x.from > 1;
                            if (shortFirst) places.clear();
                            if (shortFirst || x.kind != y.kind && !fixedAdverb(y) && !low(y.from).equals("zum")) places.add(j + 1);
                        }
                    } else {
                        // a place comes after a time (Er kauft heute dort Brot), but before zuerst
                        while (j < rest.size() && early(rest.get(j)) && !in(set("zuerst zunächst"), rest.get(j).from)) j++;
                        if (!(j < rest.size() && rest.get(j).kind == Kind.NOUN && rest.get(j).person && !rest.get(j).loose)) places.add(j);
                    }
                    // behind a known thing or a person: Ich bringe das Auto am Montag in die Werkstatt
                    if (j < rest.size() && !rest.get(j).loose && (knownObject(rest.get(j)) || rest.get(j).kind == Kind.NOUN && rest.get(j).person && known(rest.get(j)))) places.add(j + 1);
                    if (j < rest.size() && !early(x) && rest.get(j).kind != x.kind && !early(rest.get(j))
                            && (rest.get(j).kind == Kind.PLACE || rest.get(j).kind == Kind.WITH) && !rest.get(j).loose) places.add(j + 1);
                }
                for (int at : places) {
                    // nothing comes between a noun and what may belong to it
                    if (at > 0 && at < rest.size() && rest.get(at - 1).loose && rest.get(at).loose) continue;
                    List<Part> q = new ArrayList<>(rest);
                    q.add(at, x);
                    out.add(q);
                }
            }

            /** Two neighbours that may change places: a time and a known thing, leider and a time, mit … and a place. */
            private void swaps(List<Part> rest, List<List<Part>> out) {
                for (int i = 0; i + 1 < rest.size(); i++) {
                    Part x = rest.get(i), y = rest.get(i + 1);
                    if (x.loose || y.loose || x.duration || y.duration) continue;
                    if (i > 0 && rest.get(i - 1).kind == Kind.FIXED && in(HOLDS_ON, rest.get(i - 1).to - 1)) continue;
                    boolean may = early(x) && knownObject(y) && !fixedAdverb(x) || knownObject(x) && early(y) && !fixedAdverb(y)
                            || x.kind == Kind.SENTENCE && y.kind == Kind.TIME && !fixedAdverb(x) || x.kind == Kind.TIME && y.kind == Kind.SENTENCE && !fixedAdverb(y)
                            || x.kind == Kind.WITH && y.kind == Kind.PLACE && !verb(v, WITH_OWN) || x.kind == Kind.PLACE && y.kind == Kind.WITH && !verb(v, WITH_OWN)
                            || x.kind == Kind.PLACE && knownObject(y) || knownObject(x) && y.kind == Kind.PLACE
                            // Elham öffnet den Deckel vorsichtig; am Montag einen Termin haben, einen Termin am Montag
                            || manner(x) && knownObject(y) || knownObject(x) && manner(y)
                            || verb(v, set("haben")) && (x.kind == Kind.TIME && event(y) && x.to - x.from > 1 || event(x) && y.kind == Kind.TIME);
                    if (!may) continue;
                    List<Part> q = new ArrayList<>(rest);
                    q.set(i, y);
                    q.set(i + 1, x);
                    out.add(q);
                }
            }

            private boolean manner(Part x) {
                return x.kind == Kind.FIXED && x.to - x.from == 1 && in(set("vorsichtig langsam schnell sofort"), x.from);
            }

            private boolean event(Part x) {
                return x.kind == Kind.NOUN && x.accusative && in(EVENTS, headOf(x.from, x.to));
            }

            private boolean fixedAdverb(Part x) {
                return x.to - x.from == 1 && in(set("gerade nun bestimmt sicher eigentlich zuerst zunächst endlich plötzlich dann danach tatsächlich oft früher später bald"), x.from);
            }

            /** A time, leider, deshalb: early in the middle of the clause. */
            private boolean early(Part x) {
                return (x.kind == Kind.TIME || x.kind == Kind.SENTENCE) && !x.duration;
            }

            /** A name, or a person with the, my …: known to the listener. */
            private boolean known(Part x) {
                return x.definite || x.possessive || low(x.from).equals("herrn") || name(x.from);
            }

            private boolean knownObject(Part x) {
                return x.kind == Kind.NOUN && x.accusative && (x.definite || x.possessive) && !x.loose && !verb(v, LINKING);
            }

            /** mich, mir, sich, es after the verb: they come before everything else. */
            private boolean weak(Part x) {
                return x.kind == Kind.PRONOUN && !low(x.from).equals("das");
            }
        }

        /** Small words that belong to the part after them: schon um acht, nicht am Montag, auch heute. */
        private final Set<String> HOLDS_ON = set("nicht nie schon noch erst auch nur sogar fast immer etwa ungefähr genau kurz direkt ganz besonders mindestens "
                + "wieder spät früh gleich mitten bis sehr so zu kaum rund knapp eben gerade selbst");

        /** The main clause that starts at {@code o}; null when its parts are not all sure. */
        private Clause clause(int o, int e) {
            Clause c = new Clause();
            c.a = o;
            int i = o;
            if (in(OrderHelp.CLAUSE_JOINS, i) || in(set("aber und denn oder sondern"), i)) i++;
            c.lead = i - o;
            if (i >= e - 1 || in(OrderHelp.W_WORDS, i)) return null;
            Part f = part(i, e, i == 0 || w.breakBefore(i) || i == o, true);
            if (f == null) return null;
            // the first part goes on to the verb: Die Frau am Platz sieben ist …, Am Montag um neun kommt …
            int k = f.to;
            while (k < e && !(OrderHelp.verbAt(w, k, o, d) && !participleAt(k, e))) {
                if (w.breakBefore(k)) return null;
                Part g = part(k, e, false, false);
                if (g == null) return null;
                boolean time = f.kind == Kind.TIME && g.kind == Kind.TIME;
                boolean noun = f.kind == Kind.NOUN && (g.kind == Kind.PLACE || g.kind == Kind.WITH || g.kind == Kind.TIME || preposition(g));
                if (!time && !noun) return null;
                Part m = new Part(f.from, g.to, f.kind);
                copy(f, m);
                f = m;
                k = g.to;
            }
            if (k >= e || k == i || w.breakBefore(k)) return null;
            c.v = k;
            if (!middle(c, e)) return null;
            c.front = f;
            // Es kamen viele Leute, Es kommt ein Mann: es only holds the first place
            if (low(f.from).equals("es")) {
                if (!agrees(k, new Part(f.from, f.to, Kind.NOUN))) return null;
                for (Part x : c.middle) if (x.kind == Kind.NOUN && x.nominative && (!x.accusative || verb(k, ONLY_SUBJECT))) return null;
            }
            boolean pronounAfter = !c.middle.isEmpty() && c.middle.get(0).kind == Kind.PRONOUN && c.middle.get(0).nominative && c.middle.get(0).from == k + 1;
            // Die Bank hat sie vergessen: either may be the subject
            if (pronounAfter && f.kind == Kind.NOUN && f.nominative && agrees(k, f) && in(set("sie es"), k + 1) && !p.get(k + 1).equals("Sie")) return null;
            boolean subjectFirst = (f.kind == Kind.NOUN || f.kind == Kind.PRONOUN) && f.nominative && !(pronounAfter && !sureSubject(f)) && agrees(k, f);
            if (subjectFirst) {
                // Das Geschirr spült Mina: a thing first and a person after the verb, either may be the subject
                if (f.kind == Kind.NOUN && !f.person && !verb(k, LINKING)) for (Part x : c.middle) if (x.kind == Kind.NOUN && x.person && x.nominative && agrees(k, x)) return null;
                if (f.kind == Kind.PRONOUN && !sureSubject(f) && c.middle.size() > 0 && c.middle.get(0).kind == Kind.NOUN && c.middle.get(0).nominative
                        && !verb(k, LINKING) && !in(set("sie es"), f.from)) return null;
                c.subject = f;
                return c;
            }
            return subject(c) ? c : null;
        }

        /** The clause from its verb at {@code v} on (after a quote or another clause): its subject follows the verb. */
        private Clause afterVerb(int v, int e) {
            if (!OrderHelp.verbAt(w, v, v, d)) return null;
            Clause c = new Clause();
            c.a = v;
            c.v = v;
            if (!middle(c, e)) return null;
            return subject(c) ? c : null;
        }

        private void copy(Part a, Part b) {
            b.nominative = a.nominative;
            b.accusative = a.accusative;
            b.dative = a.dative;
            b.person = a.person;
            b.plural = a.plural;
            b.definite = a.definite;
            b.possessive = a.possessive;
        }

        private boolean preposition(Part g) {
            return in(PREPS, g.from) || in(CONTRACTED, g.from);
        }

        private boolean sureSubject(Part f) {
            return in(SUBJECT_PRONOUNS, f.from) && f.to - f.from == 1;
        }

        /** Finds the subject of a clause whose first part is something else: right after the verb, or after short pronouns. */
        private boolean subject(Clause c) {
            int k = 0;
            while (k < c.middle.size() && c.middle.get(k).kind == Kind.PRONOUN && !c.middle.get(k).nominative) k++;
            if (k >= c.middle.size()) return false;
            Part s = c.middle.get(k);
            if (!s.nominative || s.kind != Kind.NOUN && s.kind != Kind.PRONOUN || !agrees(c.v, s)) return false;
            if (c.front != null && c.front.kind == Kind.NOUN && !c.front.accusative) return false;
            // two nouns that may both be the subject: the first one, unless only the second is a person
            if (s.kind == Kind.NOUN && !s.person) for (int j = k + 1; j < c.middle.size(); j++) {
                Part x = c.middle.get(j);
                if (x.kind == Kind.NOUN && x.person && x.nominative && agrees(c.v, x)) return false;
            }
            c.subject = s;
            c.middle.remove(s);
            c.beforeSubject = k;
            return true;
        }

        /** The parts after the verb, up to a comma or an "und" that starts another clause. */
        private boolean middle(Clause c, int e) {
            int i = c.v + 1;
            List<Part> m = c.middle;
            while (i < e) {
                if (w.breakBefore(i)) break;
                if (in(set("und oder aber denn sondern"), i)) break;
                Part x = part(i, e, false, false);
                if (x == null) return false;
                Part last = m.isEmpty() ? null : m.get(m.size() - 1);
                if (last != null && last.kind == Kind.NOUN && x.kind == Kind.NOUN && low(x.from).matches("\\d+") && in(MONTHS, x.from + 1)) return false;      // das Datum 12. März
                if (last != null) attach(c.v, last, x);
                // Dann war alles gut: right after the verb it is the subject
                if (m.isEmpty() && c.front == null && x.kind == Kind.FIXED && in(set("alles alle beide niemand jemand"), i)) {
                    x.kind = Kind.NOUN;
                    x.nominative = true;
                    x.person = true;
                    x.plural = in(set("alle beide"), i);
                    x.definite = true;
                }
                m.add(x);
                i = x.to;
            }
            c.end = i;
            // "und" between two things that are no nouns (rot und golden) or two verbs of one ending: not cut there
            if (i < e && in(set("und oder"), i) && !w.breakBefore(i)) {
                if (i + 1 >= e || !OrderHelp.verbAt(w, i + 1, 0, d) && !in(SUBJECT_PRONOUNS, i + 1)) return false;
            }
            return true;
        }

        /** Whether x, right after the noun or phrase {@code n}, may belong to it (ein Mann mit Hund, an einen Tisch am Fenster). */
        private void attach(int v, Part n, Part x) {
            if (x.to - x.from == 1) return;                                         // jetzt, dort, sich; ruft … auf
            boolean time = x.kind == Kind.TIME;
            if (n.duration || low(n.to - 1).equals("mal")) {
                // zum ersten Mal seit Wochen, zwanzig Minuten mit dem Bus
                n.loose = true;
                x.loose = true;
                return;
            }
            if (!preposition(x) && !time || low(x.to - 1).equals("ende")) return;    // zu Ende
            boolean phrase = n.kind != Kind.NOUN;
            String pr = low(x.from);
            boolean origin = pr.equals("aus") || pr.equals("von") || pr.equals("vom");
            if (phrase && (n.to - n.from < 2 || !preposition(n))) return;
            if (n.kind == Kind.TIME || n.kind == Kind.SENTENCE) {
                // einen Termin am Donnerstag um neun Uhr: the hour goes with the day
                if (time && n.loose) x.loose = true;
                if (!origin) return;                                                // am Montag in der Schule: two parts
            } else if (time) {
                // a date belongs to what it is the date of (einen Termin am Montag); with haben it is free
                if (n.person || !in(EVENTS, headOf(n.from, n.to)) && !verb(v, LINKING) || verb(v, set("haben")) && !phrase) return;
            } else if (!origin) {
                // a name takes nothing with it: Reza in der Praxis; mit meinen Kollegen in der Kantine, mit dem Bus in …
                if (!phrase && n.to - n.from == 1 && name(n.from) || in(TITLES, n.from)) return;
                if (phrase && low(n.from).equals("mit") && (person(headOf(n.from + 1, n.to)) || in(VEHICLES, headOf(n.from + 1, n.to)))) return;
                if (x.kind == Kind.FIXED && !phrase && verb(v, MOVES)) return;       // bringt das Auto in die Werkstatt
            }
            n.loose = true;
            x.loose = true;
        }

        /** Whether the verb form at v goes with the subject s (in number; a pronoun: also ich, du). */
        private boolean agrees(int v, Part s) {
            if (s.kind == Kind.PRONOUN) return true;
            String f = low(v);
            boolean one = false, many = false;
            for (String inf : GermanVerbs.lemmas(f)) {
                Conjugation c = GermanVerbs.conjugate(inf);
                if (c == null) continue;
                for (String t : new String[]{"Present", "Simple past"}) {
                    Conjugation.Tense x = c.tense(t);
                    if (x == null || x.forms.length < 6) continue;
                    one |= x.forms[2].equals(f);
                    many |= x.forms[5].equals(f);
                }
            }
            if (!one && !many) return true;
            return s.plural ? many : one;
        }

        private boolean participleAt(int k, int e) {
            return k == e - 1 && OrderHelp.participle(p.get(k)) && !OrderHelp.finite(p.get(k), d);
        }

        /** Whether the word at i is a form of one of the verbs. */
        private boolean verb(int i, Set<String> verbs) {
            String f = low(i);
            if (verbs.contains(f)) return true;
            for (String inf : GermanVerbs.lemmas(f)) if (verbs.contains(inf)) return true;
            return false;
        }

        // -------------------------------------------------------------- the parts

        /** The part that starts at i; null when it is not sure what it is. */
        private Part part(int i, int e, boolean start, boolean front) {
            String t = low(i);
            boolean cap = w.upper(i) && !start;
            if (!cap) {
                if (t.equals("als") || t.equals("wie")) {
                    // als Lehrerin, wie ein Kind: with its noun, and it stays
                    if (i + 1 < e && (in(PREPS, i + 1) || in(CONTRACTED, i + 1))) return null;
                    Part x = i + 1 < e ? noun(i + 1, e, true) : null;
                    return x == null ? (front ? null : new Part(i, i + 1, Kind.FIXED)) : new Part(i, x.to, Kind.FIXED);
                }
                // Schon am nächsten Morgen, Fast jeden Abend
                if (front && in(set("schon fast noch"), i)) {
                    Part g = i + 1 < e ? part(i + 1, e, false, false) : null;
                    return g == null || g.kind != Kind.TIME || g.duration || g.to - g.from == 1 ? null : new Part(i, g.to, Kind.TIME);
                }
                if (PREPS.contains(t) || CONTRACTED.contains(t)) {
                    Part x = phrase(i, e);
                    if (x != null) return x;
                    return front || i < e - 1 ? null : new Part(i, i + 1, Kind.FIXED);          // a verb's prefix at the end
                }
                if (TIME_ADVERBS.contains(t)) {
                    int to = i + 1;
                    if (to < e && !w.breakBefore(to) && in(DAY_PARTS, to) && set("heute morgen gestern vorgestern übermorgen").contains(t)) to++;
                    // jetzt schon, heute noch: said together or apart
                    if (t.equals("später") && !front) return new Part(i, i + 1, Kind.TIME);
                    // spät am Abend, früh: part of a longer time
                    return new Part(i, to, Kind.TIME);
                }
                if (SENTENCE_ADVERBS.contains(t)) return new Part(i, i + 1, Kind.SENTENCE);
                if (PLACE_ADVERBS.contains(t)) return new Part(i, i + 1, Kind.PLACE);
                if (front && in(set("dafür damit"), i)) return new Part(i, i + 1, Kind.SENTENCE);
                if (front && in(set("zusammen gemeinsam langsam vorsichtig"), i)) return new Part(i, i + 1, Kind.WITH);
                if (front && NOT_TO_MIDDLE.contains(t)) return new Part(i, i + 1, Kind.SENTENCE);
                Part pro = pronoun(i, e, front);
                if (pro != null) return pro;
            } else if (p.get(i).equals("Sie") || p.get(i).equals("Ihnen")) {
                Part x = new Part(i, i + 1, Kind.PRONOUN);
                x.nominative = p.get(i).equals("Sie");
                x.accusative = x.nominative;
                x.dative = !x.nominative;
                x.plural = true;
                x.person = true;
                return x;
            }
            if (!cap && t.equals("ein") && low(i + 1).equals("bisschen") && !front) {
                boolean thing = i + 2 < e && w.upper(i + 2) && !w.breakBefore(i + 2);
                return new Part(i, i + (thing ? 3 : 2), Kind.FIXED);
            }
            if (!cap && t.equals("die") && low(i + 1).equals("beiden") && !(i + 2 < e && (w.upper(i + 2) || adjective(i + 2)) && !w.breakBefore(i + 2))) {
                Part x = new Part(i, i + 2, Kind.NOUN);
                x.nominative = x.accusative = x.person = x.plural = x.definite = true;
                return x;
            }
            Part n = noun(i, e, false);
            if (n != null) return n;
            if (!front && t.equals("ein") && (i == e - 1 || w.breakBefore(i + 1) || in(set("und"), i + 1))) return new Part(i, i + 1, Kind.FIXED);
            if (front || cap) return null;
            // an article without a noun after it that was found: not sure
            if (OrderHelp.article(p.get(i)) && !in(set("der die das"), i)) return null;
            return new Part(i, i + 1, Kind.FIXED);
        }

        private Part pronoun(int i, int e, boolean front) {
            String t = low(i);
            Part x = new Part(i, i + 1, Kind.PRONOUN);
            x.person = true;
            if (SUBJECT_PRONOUNS.contains(t)) {
                x.nominative = true;
                x.plural = t.equals("wir");
                return x;
            }
            if (OBJECT_PRONOUNS.contains(t)) {
                x.accusative = set("mich dich ihn uns euch sich").contains(t);
                x.dative = !set("mich dich ihn").contains(t);
                return x;
            }
            if (t.equals("sie") || t.equals("es")) {
                x.nominative = x.accusative = true;
                return x;
            }
            if (set("alle viele beide niemand jemand alles").contains(t) && !(i + 1 < e && noun(i, e, false) != null)) {
                if (!front) {
                    // alle, alles after the verb: subject or object, not sure
                    x.kind = Kind.FIXED;
                    return x;
                }
                x.kind = Kind.NOUN;
                x.nominative = true;
                x.plural = set("alle viele beide").contains(t);
                return x;
            }
            if (t.equals("niemanden") || t.equals("jemanden") || t.equals("etwas") || t.equals("nichts")) {
                x.kind = Kind.FIXED;
                return front ? null : x;
            }
            if (t.equals("das") && noun(i, e, false) == null) {
                x.nominative = x.accusative = true;
                x.person = false;
                return x;
            }
            if (t.equals("ihr") && noun(i, e, false) == null) {
                x.dative = true;
                return front ? null : x;
            }
            return null;
        }

        private boolean number(int i) {
            String t = low(i);
            return t.matches("\\d+") || !t.startsWith("ein") && Shadowing.numberWord(t.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss"), Lang.DE);
        }

        private Nouns.Info info(int i) {
            return nouns == null ? null : nouns.lookup(p.get(i));
        }

        /** A word with a capital that is no noun the lists know: a name (Navid, Leipzig). */
        private boolean name(int i) {
            if (!w.upper(i)) return false;
            if (Names.is(p.get(i)) && !in(TIME_NOUNS, i) && !in(DAYS, i)) return true;
            if (nouns != null && nouns.exact(p.get(i)) != null) return false;
            Dict.Entry x = d == null ? null : d.exact(p.get(i));
            return x == null && !(nouns != null && nouns.lookup(p.get(i)) != null && p.get(i).length() > 7) && !in(PERSONS, i) && !in(TIME_NOUNS, i);
        }

        private boolean person(int i) {
            if (in(PERSONS, i)) return true;
            String t = low(i);
            if (t.endsWith("mann") || t.endsWith("frau") || t.endsWith("leute") || t.endsWith("eltern") || t.endsWith("innen")) return true;
            Nouns.Info n = info(i);
            return n != null && t.endsWith("in") && n.genders.contains("f") && t.length() > 5 || n == null && name(i) && !place(i);
        }

        private boolean place(int i) {
            return in(PLACES, i);
        }

        /** An adjective before a noun: neue, alten, kleiner. */
        private boolean adjective(int i) {
            String t = low(i);
            if (w.upper(i) || t.length() < 4) return false;
            if (!(t.endsWith("e") || t.endsWith("en") || t.endsWith("er") || t.endsWith("es") || t.endsWith("em"))) return in(set("lila rosa"), i);
            return !OrderHelp.article(p.get(i)) && !PREPS.contains(t) && !TIME_ADVERBS.contains(t) && !SENTENCE_ADVERBS.contains(t) && !OBJECT_PRONOUNS.contains(t)
                    && !SUBJECT_PRONOUNS.contains(t) && !in(set("immer aber wieder lieber gerne unter über hinter jeden jeder jedes jede jemanden niemanden alle viele"), i);
        }

        /**
         * A noun with what stands before it (der alte Mann, zwei Koffer, Navid) and belongs to it after it (Herr Krüger, der
         * Name der Bank, Reis, Tomaten und Brot); null when there is none or its end is not sure.
         */
        private Part noun(int i, int e, boolean bare) {
            Part x = oneNoun(i, e);
            if (x == null) return null;
            int k = x.to;
            // … und …, …, … und …: a row of nouns
            int scan = k;
            boolean joined = false;
            while (scan < e) {
                boolean and = in(set("und oder"), scan) && !w.breakBefore(scan);
                boolean comma = !and && w.breakBefore(scan) && w.gap[scan].trim().equals(",");
                if (!and && !comma) break;
                int from = and ? scan + 1 : scan;
                if (from >= e || !w.upper(from) && !OrderHelp.article(p.get(from)) && OrderHelp.finite(p.get(from), d)) break;
                Part y = low(from).equals("ich") || low(from).equals("du") ? new Part(from, from + 1, Kind.NOUN) : oneNoun(from, e);
                if (y == null || y.kind != Kind.NOUN) break;
                // … und Navid bringt …: another clause
                if (y.to < e && !w.breakBefore(y.to) && OrderHelp.verbAt(w, y.to, 0, d) && and && scan != i + 1 && !firstPart(i)) break;
                scan = y.to;
                if (and) {
                    joined = true;
                    k = scan;
                    break;
                }
            }
            if (joined && x.kind == Kind.NOUN) {
                Part y = new Part(x.from, k, x.kind);
                copy(x, y);
                y.plural = true;
                x = y;
            }
            return x;
        }

        /** Whether nothing but a joining word stands before piece i in its clause. */
        private boolean firstPart(int i) {
            return i == 0 || w.breakBefore(i) || in(set("und aber denn oder doch"), i - 1);
        }

        private Part oneNoun(int i, int e) {
            if (i >= e) return null;
            String t = low(i);
            boolean startWord = i == 0 || w.breakBefore(i) || !w.gap[i].trim().isEmpty();
            int k = i;
            String det = "";
            if (determiner(t) && (!w.upper(i) || startWord || p.get(i).startsWith("Ihr"))) {
                det = t;
                k++;
                if (t.equals("ein") && in(set("paar bisschen"), k)) {
                    k++;
                    if (low(i + 1).equals("bisschen")) return null;
                }
                if (t.equals("alle") && k < e && (number(k) || OrderHelp.article(p.get(k)))) {
                    k++;
                }
            }
            boolean num = false;
            if (k < e && !w.breakBefore(k) && number(k) && (!w.upper(k) || k == i && startWord)) {
                num = true;
                k++;
            }
            int adjectives = 0;
            while (k < e && k - i < 7) {
                // ein kleiner, alter Mann: adjectives of one ending
                if (k > i && w.breakBefore(k) && !(w.gap[k].trim().equals(",") && adjectives > 0 && low(k).endsWith(low(k - 1).substring(low(k - 1).length() - 1)))) break;
                if (w.upper(k) && !(k == i && startWord && nounUnlikely(k))) break;
                if (BEFORE_ADJECTIVE.contains(low(k)) && k + 1 < e && adjective(k + 1) && (!det.isEmpty() || num || k > i)) {
                    k++;
                    continue;
                }
                boolean adj = adjective(k) || k == i && startWord && w.upper(k) && lowerAdjective(k);
                if (!adj || k + 1 >= e) return null;
                adjectives++;
                k++;
            }
            if (k >= e || !w.upper(k) || k > i && w.breakBefore(k) || p.get(k).equals("Sie") || p.get(k).equals("Ihnen")) return null;
            if (OrderHelp.notVerb(p.get(k)) || in(OrderHelp.W_WORDS, k)) return null;
            int head = k;
            k++;
            boolean titled = in(TITLES, head) && det.isEmpty();
            boolean headName = name(head);
            // Herr Krüger, mein Kollege Tobias, Ayda Rahimi; zwei Bund Petersilie, Gleis fünf
            while (k < e && !w.breakBefore(k)) {
                // ihrem Nachbarn Herrn Wagner
                if (person(head) && !titled && in(set("herr herrn frau onkel tante"), k) && k + 1 < e && w.upper(k + 1) && !w.breakBefore(k + 1)) k += 2;
                // möchte Mina Ghormeh Sabzi kochen: whose name ends where is not sure after the verb
                else if (headName && !titled && name(k) && !(firstPart(i) && k == head + 1)) return null;
                else if (w.upper(k) && !p.get(k).equals("Sie") && !p.get(k).equals("Ihnen") && (titled && k == head + 1 || name(k) && (headName || person(head) || in(TITLES, head)))) k++;
                else if (w.upper(k) && k == head + 1 && (in(MEASURES, head) && !(i > 0 && in(set("seit vor nach in"), i - 1)) && (num || det.startsWith("ein") || det.equals("viele")) && !p.get(k).equals("Sie"))) k++;
                else if (in(TIME_NOUNS, head) && low(k).matches("[12]\\d{3}")) k++;            // im Sommer 1957
                else if (number(k) && in(set("gleis platz zimmer linie nummer seite kapitel größe stock"), head)) k++;
                else break;
            }
            // Navids Zimmer, Aydas Klassenzimmer, Leilas erster Tag
            if (headName && det.isEmpty() && !titled && k == head + 1 && low(head).endsWith("s") && k < e && !w.breakBefore(k)
                    && (w.upper(k) && !name(k) || adjective(k) && k + 1 < e && w.upper(k + 1))) {
                if (!w.upper(k)) k++;
                head = k;
                k++;
                det = "sein";
                headName = false;
            }
            // two capitals side by side that are not one name: Dort verkauft eine Frau Kräuter; Er gibt Mina Brot
            if (k < e && !w.breakBefore(k) && w.upper(k) && !p.get(k).equals("Sie") && !p.get(k).equals("Ihnen")) {
                boolean sure = headName || i > 0 && (in(PREPS, i - 1) || in(CONTRACTED, i - 1)) && in(TIME_NOUNS, head) || in(NEXT_LAST, i) && in(TIME_NOUNS, head) || !det.isEmpty() && info(head) != null && info(k) != null && !in(MEASURES, head) || titled;
                if (!sure) return null;
            }
            Part x = new Part(i, k, Kind.NOUN);
            cases(x, det, num, adjectives > 0, head, headName || titled);
            // das Ende der Straße, der Name der Bank, am Ende des Monats
            if (!headName && k < e && !w.breakBefore(k) && (in(set("des eines meines seines ihres unseres dieses"), k)
                    || in(set("der einer meiner seiner ihrer unserer dieser"), k))) {
                Part g = oneNoun(k, e);
                if (g == null) return null;
                boolean of = !(low(k).equals("der") || low(k).equals("dieser")) || g.dative || !g.nominative;      // dieser Anruf der wichtigste Termin: two parts
                if (of && in(set("der einer meiner seiner ihrer unserer dieser"), k) && nearVerb(i, WITH_DATIVE)) return null;
                if (of) {
                    Part y = new Part(i, g.to, x.kind);
                    copy(x, y);
                    x = y;
                }
            }
            // jeden Tag, nächste Woche, eine Woche später, den ganzen Tag
            String h = low(head);
            boolean clock = TIME_NOUNS.contains(h) || DAYS.contains(h) || h.equals("mal") || h.equals("wochenende");
            if (clock && x.to < e && !w.breakBefore(x.to) && in(DAY_AFTER, x.to) && (num || !det.isEmpty() || low(i).startsWith("ein"))) {
                boolean dur = low(x.to).equals("lang");
                Part y = new Part(i, x.to + 1, Kind.TIME);
                y.duration = dur;
                return y;
            }
            if (clock && (set("jeden jede jedes diesen diese dieses").contains(low(i)) || in(NEXT_LAST, i)
                    || low(i).equals("eines") && set("tages abends morgens nachts").contains(h))) {
                Part y = new Part(i, x.to, Kind.TIME);
                return y;
            }
            if (low(i).equals("eines") && set("tages abends morgens").contains(h)) return new Part(i, x.to, Kind.TIME);
            if (clock && (num || det.startsWith("ein") || low(i + 1).equals("ganzen") || low(i + 1).equals("ganze")) && !DAYS.contains(h)
                    && set("tag tage woche wochen monat monate jahr jahre stunde stunden minute minuten sekunden moment nacht zeit abend nachmittag morgen").contains(h)) {
                x.kind = Kind.FIXED;                                    // zwei Stunden (how long): stays; or a thing (ein Jahr)
                x.duration = true;
                return x;
            }
            return x;
        }

        private boolean nounUnlikely(int k) {
            return lowerAdjective(k);
        }

        /** A capital at the start of a sentence that is an adjective before a noun (Viele Menschen, Alte Häuser). */
        private boolean lowerAdjective(int k) {
            String t = low(k);
            if (in(NEXT_LAST, k) && k + 1 < p.size() && w.upper(k + 1)) return true;
            if (!(t.endsWith("e") || t.endsWith("en") || t.endsWith("er") || t.endsWith("es"))) return false;
            if (k + 1 >= p.size() || !w.upper(k + 1) || w.breakBefore(k + 1)) return false;
            if (name(k) || nouns != null && nouns.exact(p.get(k)) != null && d != null && d.exact(t) == null) return false;
            for (String end : new String[]{"e", "en", "er", "es"})
                if (t.endsWith(end) && d != null) {
                    Dict.Entry x = d.exact(t.substring(0, t.length() - end.length()));
                    if (x != null && !Character.isUpperCase(x.word.charAt(0))) return true;
                }
            return false;
        }

        private boolean nearVerb(int i, Set<String> verbs) {
            for (int k = Math.max(0, i - 4); k < Math.min(p.size(), i + 9); k++) if (!w.upper(k) && verb(k, verbs)) return true;
            return false;
        }

        private boolean determiner(String t) {
            return OrderHelp.article(t) || in2(t);
        }

        private boolean in2(String t) {
            return set("alle viele wenige einige mehrere beide manche solche welche alles jeder jede jedes jeden jedem jene vielen allen beiden einigen "
                    + "diesen diesem dieses diese dieser den dem des der die das").contains(t);
        }

        /** The cases, the number and the kind of a noun phrase, from its article and its noun's gender. */
        private void cases(Part x, String det, boolean num, boolean adj, int head, boolean name) {
            x.person = name && !place(head) || person(head);
            Nouns.Info n = name ? null : info(head);
            boolean plural = n != null && (n.pluralOnly || n.isPlural(p.get(head)) && !(n.noun.equals(p.get(head)) && !num && singularArticle(det, n)));
            boolean m = n == null || n.genders.contains("m") || n.genders.isEmpty(), f = n == null || n.genders.contains("f") || n.genders.isEmpty();
            String t = det;
            for (String s : new String[]{"kein", "mein", "dein", "sein", "ihr", "unser", "euer", "eur", "ein"}) if (t.startsWith(s) && t.length() <= s.length() + 2) {
                x.possessive = !s.equals("ein") && !s.equals("kein");
                t = "ein" + t.substring(s.length());
                break;
            }
            for (String s : new String[]{"dies", "jed", "jen"}) if (t.startsWith(s)) {
                x.definite = s.equals("dies");
                String end = t.substring(s.length());
                t = end.equals("er") ? "der" : end.equals("e") ? "die" : end.equals("es") ? "das" : end.equals("en") ? "den" : end.equals("em") ? "dem" : "die";
                break;
            }
            if (set("der die das den dem des").contains(det)) x.definite = true;
            switch (t) {
                case "der":
                    x.nominative = m && !plural;
                    x.dative = f && !plural;
                    break;
                case "die":
                    x.nominative = x.accusative = true;
                    x.plural = plural || n != null && !n.genders.contains("f");
                    break;
                case "das":
                    x.nominative = x.accusative = true;
                    break;
                case "den":
                    x.accusative = !plural;
                    x.dative = plural;
                    break;
                case "dem": case "einem":
                    x.dative = true;
                    break;
                case "des": case "eines":
                    break;
                case "ein":
                    x.nominative = true;
                    x.accusative = n == null || n.genders.contains("n");
                    break;
                case "eine":
                    x.nominative = x.accusative = true;
                    x.plural = plural;
                    break;
                case "einen":
                    x.accusative = !plural;
                    x.dative = plural;
                    break;
                case "einer":
                    x.dative = true;
                    break;
                case "vielen": case "allen": case "beiden": case "einigen":
                    x.dative = true;
                    x.plural = true;
                    break;
                default:
                    x.nominative = x.accusative = true;
                    x.dative = name;
                    x.plural = num || plural || !det.isEmpty();
                    if (det.isEmpty() && !num && !name && adj) x.plural = plural;
                    if (low(head).equals("herrn")) {
                        x.nominative = false;
                        x.dative = true;
                    }
            }
        }

        /** Der Lehrer, das Mädchen: a noun that looks the same in the plural, with an article of its singular. */
        private boolean singularArticle(String det, Nouns.Info n) {
            if (det.isEmpty()) return true;
            if (det.equals("die") || det.equals("diese")) return n.genders.contains("f");
            return !set("viele alle einige mehrere beide wenige").contains(det);
        }

        // -------------------------------------------------------------- a preposition and what follows it

        private Part phrase(int i, int e) {
            String t = low(i);
            int k = i + 1;
            if (k >= e || w.breakBefore(k)) return null;
            if (t.equals("zu") && low(k).equals("hause")) return new Part(i, k + 1, Kind.PLACE);
            if (t.equals("nach") && in(set("hause oben unten draußen vorne hinten links rechts"), k)) return new Part(i, k + 1, Kind.FIXED);
            if (t.equals("zum") && in(set("glück beispiel"), k)) return new Part(i, k + 1, k > 0 && low(k).equals("glück") ? Kind.SENTENCE : Kind.FIXED);
            if (t.equals("von") && in(set("hier dort"), k)) return new Part(i, k + 1, Kind.FIXED);
            // a clock time: um halb acht, bis zehn Uhr, von neun bis halb eins, um Viertel nach neun, gegen 8.30 Uhr
            int c = clock(k, e);
            if (c > k && in(set("um gegen ab bis von vor nach seit kurz"), i)) {
                if (t.equals("von") && c + 1 < e && low(c).equals("bis")) {
                    int c2 = clock(c + 1, e);
                    if (c2 > c + 1) c = c2;
                }
                boolean at = !in(set("vor nach seit"), i) || low(c - 1).equals("uhr");
                if (at && (t.equals("um") || t.equals("gegen") || low(c - 1).equals("uhr") || t.equals("von"))) {
                    // abends, morgens after it: um sieben Uhr morgens
                    if (c < e && !w.breakBefore(c) && in(set("morgens abends nachts mittags nachmittags"), c)) c++;
                    return new Part(i, c, Kind.TIME);
                }
            }
            if (t.equals("von") && in(TIME_ADVERBS, k) && k + 2 < e && low(k + 1).equals("bis") && in(TIME_ADVERBS, k + 2)) return new Part(i, k + 3, Kind.TIME);
            if (in(set("bis seit ab für von"), i) && in(TIME_ADVERBS, k)) return new Part(i, k + 1, t.equals("für") || t.equals("von") ? Kind.FIXED : Kind.TIME);
            if (t.equals("bis") && (in(CONTRACTED, k) || in(PREPS, k))) {
                Part x = phrase(k, e);
                return x == null ? null : new Part(i, x.to, x.kind == Kind.TIME ? Kind.TIME : Kind.FIXED);
            }
            // mit mir, für uns, bei ihnen
            if (OrderHelp.OBJECTS.contains(low(k)) && !w.upper(k) || p.get(k).equals("Ihnen") || p.get(k).equals("Sie")) {
                if (!(low(k).equals("ihr") && oneNoun(k, e) != null)) return new Part(i, k + 1, Kind.FIXED);
            }
            Part n = noun(k, e, true);
            if (n == null) return null;
            if (n.kind == Kind.TIME && !in(set("seit bis ab vor in nach für am an im"), i)) return null;
            Part x = new Part(i, n.to, Kind.FIXED);
            int head = headOf(k, n.to);
            String h = low(head);
            boolean contracted = CONTRACTED.contains(t);
            String det = contracted ? "" : low(k);
            boolean dative = set("im am zum zur vom beim").contains(t) || dativeArticle(det, head);
            boolean time = TIME_NOUNS.contains(h) || DAYS.contains(h);
            switch (t) {
                case "am": case "an": case "im": case "in":
                    if (time && (dative || det.equals(h) || number(k) || det.equals("den") && in(set("nächsten letzten ersten"), k + 1) && set("tagen wochen monaten jahren stunden minuten").contains(h)) && !(t.equals("in") && set("zeit arbeit").contains(h) && !dative)) x.kind = Kind.TIME;
                    else if (time) x.kind = Kind.FIXED;
                    else if (dative || t.equals("in") && k == head && place(head)) x.kind = Kind.PLACE;
                    else if (t.equals("in") && k == head && name(head)) x.kind = Kind.PLACE;
                    break;
                case "beim": case "bei":
                    x.kind = time || EVENTS.contains(h) ? Kind.TIME : Kind.PLACE;
                    break;
                case "auf": case "neben": case "hinter": case "über": case "unter": case "zwischen":
                    if (dative) x.kind = Kind.PLACE;
                    break;
                case "vor":
                    if (time || EVENTS.contains(h)) x.kind = dative || number(k) || low(k).startsWith("ein") ? Kind.TIME : Kind.FIXED;
                    else if (dative) x.kind = Kind.PLACE;
                    break;
                case "nach":
                    if (time || EVENTS.contains(h)) x.kind = Kind.TIME;
                    break;
                case "zum":
                    if (set("frühstück mittagessen abendessen schluss geburtstag mal").contains(h)) x.kind = Kind.TIME;
                    break;
                case "seit": case "während": case "ab":
                    x.kind = Kind.TIME;
                    break;
                case "bis":
                    if (time) x.kind = Kind.TIME;
                    break;
                case "wegen": case "trotz":
                    x.kind = Kind.SENTENCE;
                    break;
                case "mit": case "für": case "ohne":
                    x.kind = Kind.WITH;
                    break;
                default:
            }
            // am Ende, am Anfang des Monats: a time only without a place after it (am Ende der Straße)
            if ((h.equals("ende") || h.equals("anfang")) && t.equals("am") && n.to == head + 1) x.kind = Kind.TIME;
            // in dieser Woche, vor zwei Tagen: fine; "in der Zeit" too
            return x;
        }

        /** The noun a phrase is about: its first word with a capital that is no title or article. */
        private int headOf(int from, int to) {
            for (int k = from; k < to; k++) if (w.upper(k)) return k;
            return to - 1;
        }

        private boolean dativeArticle(String det, int head) {
            if (det.isEmpty()) return false;
            if (det.equals("dem") || det.endsWith("einem") || set("diesem jedem ihrem unserem eurem").contains(det)) return true;
            Nouns.Info n = info(head);
            boolean plural = n != null && (n.pluralOnly || n.isPlural(p.get(head)));
            if (det.equals("der") || det.endsWith("einer") || set("dieser jeder ihrer unserer eurer").contains(det)) return true;
            // in den Bergen (dative plural), in den Park (accusative)
            if (set("den meinen deinen seinen ihren unseren euren diesen vielen allen einigen").contains(det)) return low(head).endsWith("n") && (plural || n == null || n.genders.isEmpty()) && !det.equals("den");
            return false;
        }

        /** Where a clock time that starts at i ends: halb acht, zehn Uhr, Viertel nach neun, 8 30 Uhr; i when there is none. */
        private int clock(int i, int e) {
            int k = i;
            if (k < e && in(set("kurz genau etwa ungefähr punkt"), k)) k++;
            if (k < e && in(set("vor nach"), k) && k > i) k++;
            boolean any = false;
            while (k < e && !(k > i && w.breakBefore(k) && !w.gap[k].contains(":"))) {
                if (number(k) || in(set("ein eins halb viertel dreiviertel"), k)) {
                    any = true;
                    k++;
                } else if (any && in(set("nach vor"), k) && k + 1 < e && (number(k + 1) || low(k + 1).equals("halb"))) k++;
                else if (any && low(k).equals("uhr")) {
                    k++;
                    break;
                } else break;
            }
            // zwei Wochen, zehn Minuten: a number of things
            if (any && k < e && w.upper(k) && !low(k - 1).equals("uhr") && !w.breakBefore(k)) return i;
            return any ? k : i;
        }
    }

    /** Towns and countries: a place, never a person (Berlin kennt er gut). */
    private static final Set<String> PLACES = set("berlin hamburg münchen köln leipzig frankfurt stuttgart dresden hannover bremen düsseldorf münster bonn mainz "
            + "nürnberg teheran isfahan schiras täbris maschhad iran deutschland österreich schweiz türkei afghanistan syrien ukraine "
            + "bayern herat neukölln kreuzberg europa asien kanada england london paris wien erfurt weimar jena kassel freiburg "
            + "heidelberg aachen dortmund essen kiel rostock potsdam karadsch kerman rascht yazd deutsch");

    // ------------------------------------------------------------------ English

    static final Set<String> E_SUBJECTS = set("i you he she it we they there everyone everybody someone somebody nobody everything something nothing");
    private static final Set<String> E_DETERMINERS = set("a an the my your his her its our their this that these those some every each no all both many most two three four five six");
    private static final Set<String> E_UNITS = set("day week month year night morning afternoon evening summer winter spring autumn weekend "
            + "monday tuesday wednesday thursday friday saturday sunday");
    private static final Set<String> E_WEEKDAYS = set("monday tuesday wednesday thursday friday saturday sunday mondays tuesdays wednesdays "
            + "thursdays fridays saturdays sundays");
    private static final Set<String> E_DAY_PARTS = set("morning afternoon evening night");
    private static final Set<String> E_SEASONS = set("january february march april may june july august september october november december "
            + "summer winter spring autumn");
    private static final Set<String> E_LENGTHS = set("minute minutes hour hours day days week weeks month months year years moment moments");
    private static final Set<String> E_NUMBERS = set("one two three four five six seven eight nine ten eleven twelve fifteen twenty thirty forty fifty");
    private static final Set<String> E_AFTER = set("work school lunch dinner breakfast class dessert that");
    private static final Set<String> E_BE = set("am is are was were");
    private static final Set<String> E_MODALS = set("can could will would should must may might");
    static final Set<String> E_SAYING = set("say says said ask asks asked answer answers answered reply replies replied explain explains explained "
            + "shout shouts shouted whisper whispers whispered add adds added joke jokes joked write writes wrote think thinks thought repeat repeats "
            + "repeated admit admits admitted warn warns warned suggest suggests suggested");
    /** Words that open another clause: what stands before or after it does not belong to the whole sentence for sure. */
    private static final Set<String> E_CLAUSES = set("but or so because when if while although that who which where since until as whether how why what than unless though");
    /** Clauses that stand before or after the main clause. */
    private static final Set<String> E_MOVABLE = set("when because if although while");
    private static final Set<String> E_ASKING = set("ask asks asked know knows knew wonder wonders wondered see check checked remember tell tells told say says said "
            + "show shows showed find found sure explain explained understand decided");
    /** Verbs whose "to …" keeps a time at the end with the whole sentence: He wants to find a job now. */
    private static final Set<String> E_TO = set("want wants wanted like need needs needed have has had going");
    private static final Set<String> E_STAYS = set("for until till by from since of to about than");

    /** The orders of one English sentence. */
    private static final class English {
        final List<String> p;
        final OrderHelp.Words w;
        final Dict d;

        English(String sentence, List<String> p, Dict d) {
            this.p = p;
            this.w = new OrderHelp.Words(sentence, p);
            this.d = d;
        }

        String low(int i) {
            return i >= 0 && i < p.size() ? w.low(i).replace('\u2019', '\'') : "";
        }

        boolean in(Set<String> s, int i) {
            return s.contains(low(i));
        }

        List<int[]> orders() {
            int n = p.size(), a = 0, b = n;
            // "…", says Ali: what is said and, at one end of it, who says it
            while (a < n && w.depth[a] == 0) a++;
            while (b > a && w.depth[b - 1] == 0) b--;
            boolean quote = a < b;
            for (int i = a; i < b; i++) quote &= w.depth[i] > 0;
            if (!quote || a > 0 && b < n || a == 0 && b == n) return units(0, n);
            int[] said = range(a, b);
            List<int[]> out = new ArrayList<>(), same = units(a, b);
            for (int[] x : same) out.add(join(range(0, a), x, range(b, n)));
            List<int[]> frames = a > 0 ? frame(0, a) : frame(b, n);
            if (!frames.isEmpty()) {
                out.add(join(frames.get(0), said));
                for (int[] x : frames) out.add(join(said, x));
            }
            return out;
        }

        int[] time() {
            int e = p.size();
            if (OrderHelp.units(w).size() > 1) return null;
            int last = lastTime(0, e), first = time(0, e);
            return last < e ? new int[]{last, e} : first > 0 && first < e && simple(first, e) ? new int[]{0, first} : null;
        }

        List<int[]> subjectVerbs() {
            List<int[]> out = new ArrayList<>();
            int[] first = subjectVerb();
            if (first != null) out.add(first);
            // … and she goes, … because they were: the next clause, when its subject is a pronoun
            for (int i = 1; i + 2 < p.size(); i++) if (in(set("and but so because when if although while"), i) && in(E_SUBJECTS, i + 1) && verbForm(i + 2)
                    && !w.breakBefore(i + 1) && (first == null || first[2] < i)) out.add(new int[]{i + 1, i + 2, i + 2});
            return out;
        }

        private int[] subjectVerb() {
            for (int[] u : OrderHelp.units(w)) {
                int s = u[0], e = u[1];
                boolean question = w.gap[e].indexOf('?') >= 0;
                if (question) {
                    // Where do you live? Can you help me? Is she here?
                    int v = in(set("what where when why how who which"), s) ? s + 1 : s;
                    if (v + 1 < e && (in(E_BE, v) || in(E_MODALS, v) || in(set("do does did have has had"), v)) && in(E_SUBJECTS, v + 1)) return new int[]{v + 1, v + 2, v};
                    continue;
                }
                int t = time(s, e);
                if (t == s) t = place(s, e);
                if (t >= e || !starts(t)) continue;
                if (low(t).contains("'") && !low(t).endsWith("'s")) continue;                                   // I'm, they'll
                boolean one = in(E_SUBJECTS, t) || name(t) && !low(t).endsWith("'s");
                for (int k = t + 1; k < e && k < t + 5 && !w.breakBefore(k); k++) if (verbForm(k) && (one && k == t + 1 || noun(k - 1))) return new int[]{t, k, k};
            }
            return null;
        }

        /** is, can, has, went, lives: a form that only a verb after its subject has, or nearly so. */
        private boolean verbForm(int i) {
            if (in(E_BE, i) || in(E_MODALS, i) || in(set("has have had do does did"), i)) return true;
            String t = low(i), lemma = EnglishVerbs.lemma(t);
            if (w.upper(i) || lemma == null || t.equals(lemma) && !in(E_SUBJECTS, i - 1)) return false;
            Dict.Entry x = d == null ? null : d.find(lemma);
            if (x == null) return false;
            for (List<Lookup.Sense> senses : x.targets.values()) for (Lookup.Sense q : senses) if (q.pos != null && q.pos.startsWith("verb")) return true;
            return false;
        }

        private boolean noun(int i) {
            if (w.upper(i) && !in(E_DETERMINERS, i)) return true;
            Dict.Entry x = d == null ? null : d.find(p.get(i));
            return x != null && Course.firstPos(x).startsWith("noun");
        }

        /** The sentences from a to b, each with its orders. */
        private List<int[]> units(int a, int b) {
            List<int[]> all = Collections.singletonList(new int[0]);
            for (int[] u : OrderHelp.units(w)) {
                int from = Math.max(a, u[0]), to = Math.min(b, u[1]);
                if (from < to) all = product(all, unit(from, to, w.gap[to]));
            }
            return all;
        }

        /** Who speaks: subject first (Ali says quietly), then, for a noun, verb first (says Ali quietly); empty when it is not that simple. */
        private List<int[]> frame(int a, int b) {
            List<int[]> out = new ArrayList<>();
            int v = -1;
            for (int i = a; i < b; i++) {
                if (in(E_SAYING, i)) {
                    if (v >= 0) return out;
                    v = i;
                }
                if (in(E_CLAUSES, i) || low(i).equals("and") || i > a && w.breakBefore(i)) return out;
            }
            if (v < 0) return out;
            int from = v == a ? a + 1 : a, to = v == a ? a + 1 : v;
            if (v == a) {
                if (from >= b) return out;
                to = subject(from, b);
            } else if (subject(a, b) != v) return out;
            if (to <= from) return out;
            int rest = v == a ? to : v + 1;
            // It said: "…"; both emails said the same thing: "…"
            if (low(from).equals("it") || rest < b && in(E_DETERMINERS, rest) && !in(set("his her my their"), rest)) return out;
            int[] who = range(from, to), verb = {v}, tail = range(rest, b);
            out.add(join(who, verb, tail));
            // says Ali; not says he, nor asked Leila him
            boolean object = rest < b && !low(rest).endsWith("ly") && !in(set("in at with to from on after"), rest);
            if (!in(E_SUBJECTS, from) && !object) out.add(join(verb, who, tail));
            return out;
        }

        /** Where the subject that starts at a ends: he; Ali; Mr Brown; the old man (up to a known verb of saying or an adverb); a when not sure. */
        private int subject(int a, int b) {
            if (in(E_SUBJECTS, a)) return a + 1;
            if (in(set("mr mrs ms dr"), a)) return Math.min(b, a + 2);
            if (in(E_DETERMINERS, a) || low(a).endsWith("'s")) {
                int k = a + 1;
                while (k < b && k - a < 4 && !in(E_SAYING, k) && !low(k).endsWith("ly") && !in(set("in at with to from on after"), k)) k++;
                return k < b && k - a == 4 && !in(E_SAYING, k) ? a : k;
            }
            if (name(a)) return a + 1 < b && w.upper(a + 1) && !w.breakBefore(a + 1) ? a + 2 : a + 1;
            return a;
        }

        private boolean name(int i) {
            return i < p.size() && w.upper(i) && (Names.is(p.get(i)) || d != null && d.find(p.get(i)) == null);
        }

        /** Something that can start a sentence as its subject. */
        private boolean starts(int i) {
            if (in(E_SUBJECTS, i) || in(E_DETERMINERS, i) || in(set("mr mrs ms"), i) || low(i).endsWith("'s") && w.upper(i) || name(i)) return true;
            return set("i'm he's she's it's we're they're you're i've i'll we'll we've it'll there's i'd we'd she'd he'd").contains(low(i));
        }

        private List<int[]> unit(int s, int e, String end) {
            List<int[]> out = new ArrayList<>();
            out.add(range(s, e));
            please(s, e, end.indexOf('?') >= 0, out);
            if (end.indexOf('?') >= 0 || e - s < 3) return out;
            // He starts work next week, and he can't wait: each half has its own orders
            int half = -1;
            for (int i = s + 3; i + 3 < e; i++) if (in(set("and but so"), i) && w.breakBefore(i) && starts(i + 1) || in(set("and but so"), i) && w.breakBefore(i) && time(i + 1, e) > i + 1) half = half < 0 ? i : e;
            if (half > 0 && half < e && !in(E_CLAUSES, s)) {
                List<int[]> right = new ArrayList<>();
                for (int[] x : unit(half + 1, e, end)) right.add(join(new int[]{half}, x));
                return product(unit(s, half, end), right);
            }
            clauses(s, e, out);
            // Yesterday I went to the cinema: the time last
            int t = time(s, e);
            if (t == s) t = place(s, e);
            if (t > s && t < e && (starts(t) || w.gap[t].contains(",")) && simple(t, e)) {
                int last = lastTime(t, e);
                boolean clock = last < e && low(last).equals("at");
                if ((last == e || clock) && !in(E_BE, e - 1)) out.add(join(range(t, e), range(s, t)));
            }
            // Then she called → she then called; Finally, Sometimes
            if (in(set("then now sometimes usually finally suddenly"), s) && starts(s + 1)) middle(s, s + 1, e, out);
            // Leila's face suddenly went red, he sometimes helps: first as well
            if (starts(s) && simple(s, e)) for (int i = s + 1; i < e - 1 && i < s + 4; i++) {
                // at the subject's end: nothing before it but the subject and is, can …
                boolean near = !low(s).endsWith("'s") || in(set("suddenly"), i) || in(E_SUBJECTS, s);
                for (int k = s + 1; k < i; k++) near &= k == i - 1 && (in(E_BE, k) || in(E_MODALS, k)) || !in(E_SUBJECTS, s) && !in(E_BE, k) && !in(E_MODALS, k);
                if (near && in(set("sometimes usually suddenly"), i)) out.add(join(new int[]{i}, range(s, i), range(i + 1, e)));
            }
            // I went to the cinema yesterday: the time first
            if (starts(s) && simple(s, e)) {
                int last = lastTime(s, e);
                boolean says = in(set("i'm he's she's it's we're they're you're i've i'll we'll we've i'd"), s);
                for (int i = s + 1; i < last; i++) says |= verb(i) || in(E_BE, i) || in(E_MODALS, i);
                if (last < e && says && !in(E_UNITS, last - 1) && last - s >= 2 && !in(E_STAYS, last - 1) && !in(E_BE, last - 1) && !low(last - 1).endsWith("'s")
                        && !in(set("later soon afterwards"), last)) out.add(join(range(last, e), range(s, last)));
                // There is a park in my town: In my town there is a park
                if (last == e && low(s).equals("there") && in(E_BE, s + 1)) {
                    int at = -1;
                    for (int i = s + 3; i < e - 1; i++) if (in(set("in on at near behind under with of for from next"), i)) {
                        if (at >= 0) return out;
                        at = i;
                    }
                    if (at > 0 && in(set("in on near behind under"), at) && in(E_DETERMINERS, at + 1)) out.add(join(range(at, e), range(s, at)));
                }
            }
            return out;
        }

        /** The word at s in the middle: he then called, she is now a nurse, they can sometimes help; for a short subject. */
        private void middle(int s, int t, int e, List<int[]> out) {
            int v = t + 1;
            if (!in(set("i you he she it we they"), t) && !(name(t) && !w.upper(v) && !low(t).endsWith("'s"))) return;
            if (low(t).equals("it") && low(s).equals("then")) return;
            boolean had = in(set("has have had"), v) && !in(E_DETERMINERS, v + 1);
            if (had && !(low(v + 1).endsWith("ed") || in(set("been found seen got made taken lost come gone left put"), v + 1))) return;
            boolean after = in(E_BE, v) || in(E_MODALS, v) || had;
            if (low(v).contains("n't") || in(set("do does did"), v) || low(v + 1).equals("not")) return;
            int k = after ? v + 1 : v;
            if (k >= e) return;
            out.add(join(range(t, k), range(s, t), range(k, e)));
        }

        /** One clause with nothing in it that a time could go with instead of the whole: no other clause, no "to do …", no list. */
        private boolean simple(int a, int b) {
            for (int i = a; i < b; i++) {
                if (i > a && (w.breakBefore(i) || in(set("i he she we they it's he's she's i'm"), i) && !low(i - 1).equals("and"))) return false;
                if (i > a && low(i).equals("it") && (in(E_BE, i + 1) || i + 1 < b && low(i + 1).endsWith("ed"))) return false;
                if (in(E_CLAUSES, i) && !(i == a && low(i).equals("that"))) return false;
                // her passport and student card: two things; not … and showed her
                if (low(i).equals("and") && !in(E_DETERMINERS, i + 1) && !(w.upper(i + 1) && w.upper(i - 1)) && !(i + 1 < b && noun(i + 1) && !verb(i + 1))) return false;
                if (low(i).equals("to") && i + 1 < b && i > a && !in(E_TO, i - 1) && !in(set("begin begins began start starts started"), i - 1) && !in(E_DETERMINERS, i + 1) && !w.upper(i + 1) && verb(i + 1)) return false;
                if (i > a && low(i).endsWith("ing") && !in(E_BE, i - 1) && !in(set("something nothing everything interesting boring living during"), i)
                        && !(d != null && Course.firstPos(d.find(p.get(i))).startsWith("noun"))) return false;                     // a meeting on Monday
            }
            return true;
        }

        private boolean verb(int i) {
            Dict.Entry x = d == null ? null : d.find(p.get(i));
            if (x == null) return true;
            for (List<Lookup.Sense> senses : x.targets.values()) for (Lookup.Sense q : senses) if (q.pos != null && q.pos.startsWith("verb")) return true;
            return false;
        }

        // -------------------------------------------------------------- a time

        /** Where the time that starts at i ends (last night, on Monday at ten, two weeks later); i when there is none. */
        private int time(int i, int e) {
            int k = i;
            while (k < e && !(k > i && w.breakBefore(k))) {
                int t = one(k, e);
                if (t == k) break;
                k = t;
            }
            return k;
        }

        /** Where the times at the end of the clause start; e when it does not end with one. */
        private int lastTime(int a, int e) {
            for (int i = a + 1; i < e; i++) if (time(i, e) == e && !w.breakBefore(i)) return i;
            return e;
        }

        private int one(int i, int e) {
            String t = low(i), n = i + 1 < e ? low(i + 1) : "";
            switch (t) {
                case "today": case "tonight": case "now": case "nowadays": case "afterwards":
                    return i + 1;
                case "yesterday": case "tomorrow":
                    return E_DAY_PARTS.contains(n) ? i + 2 : i + 1;
                case "last": case "next": case "this": case "every":
                    return E_UNITS.contains(n) ? parts(i + 2, e) : i;
                case "that": case "one":
                    return E_DAY_PARTS.contains(n) || n.equals("day") ? i + 2 : length(i, e);
                case "the":
                    return n.equals("following") || n.equals("next") ? in(E_UNITS, i + 2) && i + 2 < e ? parts(i + 3, e) : i : i;
                case "on":
                    if (E_WEEKDAYS.contains(n)) return parts(i + 2, e);
                    if (n.equals("the") && in(set("following same next first"), i + 2) && in(E_UNITS, i + 3) && i + 3 < e) return parts(i + 4, e);
                    return i;
                case "at":
                    if (set("night lunchtime noon midnight weekends first christmas").contains(n)) return i + 2;
                    if (n.equals("the") && low(i + 2).equals("weekend") && i + 2 < e) return i + 3;
                    if (n.equals("the") && low(i + 2).equals("same") && low(i + 3).equals("time") && i + 3 < e) return i + 4;
                    return clock(i + 1, e);
                case "around":
                    return clock(i + 1, e);
                case "in":
                    if (n.equals("the") && i + 2 < e && (E_DAY_PARTS.contains(low(i + 2)) || in(set("mornings afternoons evenings"), i + 2) || in(E_SEASONS, i + 2))) return i + 3;
                    if (n.equals("the") && in(set("first last next"), i + 2) && in(set("week month year days weeks"), i + 3) && i + 3 < e) return i + 4;
                    if (E_SEASONS.contains(n)) return i + 2 < e && low(i + 2).matches("\\d{4}") ? i + 3 : i + 2;
                    if (n.matches("[12]\\d{3}")) return i + 2;
                    return span(low(i + 1).equals("about") ? i + 2 : i + 1, e, i);
                case "after":
                    if (E_AFTER.contains(n)) return i + 2;
                    return span(i + 1, e, i);
                default:
                    return length(i, e);
            }
        }

        /** Monday morning: the part of the day too. */
        private int parts(int i, int e) {
            return i < e && in(E_DAY_PARTS, i) ? i + 1 : i;
        }

        /** a week later, ten minutes ago; i when it is only a length. */
        private int length(int i, int e) {
            int k = span(i, e, i);
            return k > i && k < e && in(set("later ago"), k) ? k + 1 : i;
        }

        /** ten minutes, a few weeks, an hour: where it ends; {@code none} when there is none. */
        private int span(int i, int e, int none) {
            int k = i;
            if (k >= e) return none;
            if (in(set("a an"), k)) {
                k++;
                if (low(k).equals("few")) k++;
            } else if (in(E_NUMBERS, k) || low(k).matches("\\d+") || in(set("several some many"), k)) k++;
            else return none;
            return k < e && in(E_LENGTHS, k) && !w.breakBefore(k) ? k + 1 : none;
        }

        /** six o'clock, half past three, ten; the piece before i when there is none. */
        private int clock(int i, int e) {
            int k = i;
            if (in(set("about around exactly"), k)) k++;
            if (k + 2 < e && in(set("half quarter five ten twenty"), k) && in(set("past to"), k + 1) && in(E_NUMBERS, k + 2)) k += 3;
            else if (k < e && (in(E_NUMBERS, k) || low(k).matches("\\d{1,2}([.:]\\d\\d)?"))) k++;
            else return i - 1;
            if (k < e && in(set("o'clock am pm"), k)) k++;
            else if (k < e && !w.breakBefore(k) && !in(set("in on at every tomorrow today and"), k) && !starts(k)) return i - 1;      // at ten shops
            return k;
        }

        /** In the kitchen, … / For lunch they …: a phrase before a comma or a pronoun that may stand last; s when there is none. */
        private int place(int s, int e) {
            if (!in(set("in on at after during for near behind under inside around"), s)) return s;
            for (int k = s + 2; k < e && k - s < 7; k++) {
                if (w.breakBefore(k)) return in(set("fact short example instance general addition end"), k - 1) ? s : k;
                if (in(set("i he she we they there everyone everybody nobody"), k) && !in(E_CLAUSES, k - 1)) return k;
            }
            return s;
        }

        // -------------------------------------------------------------- a clause with when, because …

        private void clauses(int s, int e, List<int[]> out) {
            int comma = -1, link = -1;
            for (int i = s; i < e; i++) {
                if (i > s && w.breakBefore(i)) {
                    if (comma >= 0) return;
                    comma = i;
                }
                if (in(E_MOVABLE, i)) {
                    if (link >= 0) return;
                    link = i;
                }
            }
            if (link < 0) return;
            if (link == s) {
                if (comma < 0 || !w.gap[comma].contains(",") || !plain(comma, e) || !plain(s + 1, comma)) return;
                // When Mina arrived, she was tired: turned round, "she" would be somebody else
                if (!in(E_SUBJECTS, s + 1) && !in(set("i'm you're"), s + 1) && pronoun(comma, e)) return;
                out.add(join(range(comma, e), range(s, comma)));
                return;
            }
            if (comma >= 0 && comma != link || !plain(s, link) || !plain(link + 1, e) || e - link < 3 || link - s < 2) return;
            // the day when …, only because …, he asked if …
            if (in(E_UNITS, link - 1) || in(E_BE, link - 1) || in(set("time moment even only just especially as except not or and"), link - 1)) return;
            if (low(link + 1).equals("of")) return;
            for (int i = s; i < link; i++) if (in(E_ASKING, i) || in(E_CLAUSES, i) || low(i).equals("only")) return;
            if (starts(s) || imperative(s)) out.add(join(range(link, e), range(s, link)));
        }

        private boolean imperative(int s) {
            return !name(s) && verb(s) && !in(set("then now luckily suddenly"), s) && !low(s).endsWith("ly");
        }

        /** No "and she …", "but …" inside: one clause. */
        private boolean plain(int a, int b) {
            for (int i = a; i < b; i++) if (in(E_CLAUSES, i) && !low(i).equals("that") || low(i).equals("and") && !in(E_DETERMINERS, i + 1) && !(w.upper(i + 1) && w.upper(i - 1))) return false;
            return b - a >= 2;
        }

        private boolean pronoun(int a, int b) {
            for (int i = a; i < b; i++) if (in(set("he she it they his her him them their its he's she's it's they're"), i)) return true;
            return false;
        }

        // -------------------------------------------------------------- please

        /** Please help me. Help me, please. Can you help me, please? Can you please help me? Please can you help me? */
        private void please(int s, int e, boolean question, List<int[]> out) {
            int at = -1;
            for (int i = s; i < e; i++) if (low(i).equals("please")) {
                if (at >= 0) return;
                at = i;
            }
            if (at < 0 || e - s < 3) return;
            for (int i = s + 1; i < e; i++) if (w.breakBefore(i) && i != at && i != at + 1) return;
            List<Integer> rest = new ArrayList<>();
            for (int i = s; i < e; i++) if (i != at) rest.add(i);
            int f = rest.get(0);
            boolean asks = question && (in(E_MODALS, f)) && in(set("i you we"), rest.get(1));
            boolean orders = !question && (at == s || at == e - 1) && !starts(f) && imperative(f) && !in(E_MODALS, f);
            if (!asks && !orders) return;
            Set<Integer> places = new LinkedHashSet<>(Arrays.asList(0, rest.size()));
            if (asks) places.add(2);
            for (int k : places) {
                int[] x = new int[e - s];
                for (int i = 0, j = 0; i < x.length; i++) x[i] = i == k ? at : rest.get(j++);
                out.add(x);
            }
        }
    }
}
