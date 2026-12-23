package io.github.samaliyan.trilingo;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * Loads the meaning of a looked-up word in its own language, and a picture for it. Decides which sources to
 * ask and in which order; the network is passed in, so this is pure Java and tested with saved answers.
 */
final class MeaningSource {
    interface Fetch {
        /** The body of a GET answer; "" when the page does not exist (404). Throws when the network fails. */
        String get(String url) throws IOException;
    }

    private MeaningSource() { }

    /**
     * A failed request that may answer next time (no internet, a timeout, too many requests, a server error),
     * not one refused for good (400 bad or missing key, 403, 404…): only those keep a meaning from being kept.
     */
    static boolean temporary(IOException e) {
        String msg = e.getMessage();
        if (msg != null && msg.matches("HTTP 4\\d\\d")) return msg.equals("HTTP 429") || msg.equals("HTTP 408");
        return true;
    }

    /** The word whose meaning is shown: the typed word, if it is one word or a short phrase. */
    static String word(Lookup l) {
        String q = Text.clean(l.query);
        if (q.isEmpty() || q.split(" ").length > 3 || q.length() > 40) return null;
        return q;
    }

    /** The German word of a lookup (typed, or the main German translation), without an article. */
    static String germanWord(Lookup l) {
        String w = null;
        if (l.source == Lang.DE) w = Text.clean(l.query);
        else for (Lookup.Result r : l.results) if (r.lang == Lang.DE) { w = Text.clean(r.text); break; }
        if (w == null || w.isEmpty()) return null;
        String low = w.toLowerCase(Locale.ROOT);
        for (String a : new String[]{"der ", "die ", "das ", "ein ", "eine "}) if (low.startsWith(a)) w = w.substring(a.length());
        if (w.split(" ").length > 2) return null;
        return w;
    }

    /** English words whose picture would show death, violence, harm, or something vulgar. */
    private static final java.util.Set<String> SENSITIVE = new java.util.HashSet<>(java.util.Arrays.asList(
            "suicide", "corpse", "cadaver", "carcass", "murder", "murderer", "homicide", "manslaughter", "rape",
            "rapist", "torture", "massacre", "genocide", "execution", "executioner", "beheading", "lynching",
            "slaughter", "abuse", "molestation", "molester", "self-harm", "overdose", "killing", "killer",
            "assassination", "assassin", "bloodbath", "atrocity", "mutilation", "hanging", "gallows", "corpses",
            "asshole", "arsehole", "shit", "fuck", "cunt", "twat", "wanker", "bollocks", "whore", "slut",
            "pornography", "porn"));

    /**
     * Whether the word (an English word, or the English of a German one: Selbstmord → suicide, Leichnam →
     * corpse, Vergewaltiger → rapist) is about death, violence, harm, or vulgar: then no picture is shown.
     * The main English word only, so a word with such a rarer meaning keeps its picture.
     */
    static boolean sensitive(Lookup l) {
        java.util.List<String> words = new java.util.ArrayList<>();
        String en = englishWord(l);
        if (en != null) words.add(en);
        for (Lookup.Result x : l.results)
            if (x.lang == Lang.EN && !x.senses.isEmpty() && !x.senses.get(0).terms.isEmpty()) words.add(x.senses.get(0).terms.get(0));
        for (String w : words) {
            String low = w.toLowerCase(Locale.ROOT).trim();
            if (SENSITIVE.contains(low) || low.endsWith("s") && SENSITIVE.contains(low.substring(0, low.length() - 1))) return true;
            for (String t : low.split("[ ]+"))
                if (SENSITIVE.contains(t) || t.endsWith("s") && SENSITIVE.contains(t.substring(0, t.length() - 1))) return true;
        }
        return false;
    }

    /**
     * The English of the meaning shown: for an English word with a chosen meaning that meaning's English (watch
     * as ساعت: clock), else {@link #englishWord}.
     */
    static String meantEnglish(Lookup l) {
        if (l.source == Lang.EN && !l.sense.isEmpty()) {
            String s = Text.clean(l.sense.replaceAll("\\(.*?\\)", " ").split("[,;/]")[0]);
            if (!s.isEmpty()) return s;
        }
        return englishWord(l);
    }

    static String englishWord(Lookup l) {
        if (l.source == Lang.EN) return Text.clean(l.query);
        for (Lookup.Result r : l.results) if (r.lang == Lang.EN) return Text.clean(r.text);
        return null;
    }

    /**
     * The longest all picture searches of one word may take together (ms). A slow network would else keep
     * trying source after source (Wiktionary, Wikipedia, several drawings, photos) for minutes; after it no
     * further source is asked and the picture is incomplete (tried again later).
     */
    static final long PICTURE_TIME = 20_000;

    /** Meaning of the typed word (see {@link #load(Lookup, Fetch, Resolver)}), without the extra sources. */
    static Meaning load(Lookup l, Fetch net, java.util.function.UnaryOperator<String> german, Words enWords) throws IOException {
        return load(l, net, german, enWords, null);
    }

    /**
     * Meaning and picture for any lookup — there is always a meaning:
     * 1. the word's own entry (English: dictionaryapi.dev; German, Persian: Wiktionary in that language);
     * 2. else the entry of its dictionary form (ging → gehen, Assistentin → Assistent, a compound's last part);
     * 3. else the Wikipedia article in the word's language (names, places, new words);
     * 4. a number without an entry (twenty-one): its value and its ordinal, worked out by the app;
     * 5. a sentence or phrase of several words: the meanings of its words, each from its own language's
     *    dictionary (as in 1).
     * Never the meaning of a translation: the section stays in the word's own language, and a single word
     * no dictionary has is left without an explanation ("No dictionary entry").
     * The same as {@link #loadText} followed by {@link #loadPicture}; the screen calls them one by one, so the
     * explanation is shown while the picture is still being looked for.
     */
    static Meaning load(Lookup l, Fetch net, Resolver r) throws IOException {
        return load(l, net, r == null ? null : r::germanCase, r == null ? null : r.en, r);
    }

    private static Meaning load(Lookup l, Fetch net, java.util.function.UnaryOperator<String> german, Words enWords, Resolver r)
            throws IOException {
        IOException[] err = new IOException[1];
        Meaning m = text(l, net, german, enWords, r, err);
        withPicture(m, pictureOf(m, l, net, german, r, PICTURE_TIME));
        failed(m, err[0]);
        return m;
    }

    /**
     * Only the meaning's text (and a picture the word's own page has): no picture search. {@code incomplete}
     * when a source did not answer; throws when nothing at all could be shown because of that.
     */
    static Meaning loadText(Lookup l, Fetch net, Resolver r) throws IOException {
        return loadText(l, net, r == null ? null : r::germanCase, r == null ? null : r.en, r);
    }

    static Meaning loadText(Lookup l, Fetch net, java.util.function.UnaryOperator<String> german, Words enWords) throws IOException {
        return loadText(l, net, german, enWords, null);
    }

    private static Meaning loadText(Lookup l, Fetch net, java.util.function.UnaryOperator<String> german, Words enWords,
                                    Resolver r) throws IOException {
        IOException[] err = new IOException[1];
        Meaning m = text(l, net, german, enWords, r, err);
        failed(m, err[0]);
        return m;
    }

    /**
     * The picture for a meaning from {@link #loadText}, looked for as {@link #load} does: a meaning holding only
     * the picture (image, caption and source; all "" for none) and {@code incomplete} when a search did not
     * answer or the searches took longer than {@code timeMs} together (then no further source is asked).
     * {@code text} is not changed; see {@link #withPicture}.
     */
    static Meaning loadPicture(Meaning text, Lookup l, Fetch net, Resolver r, long timeMs) {
        return loadPicture(text, l, net, r, timeMs, null);
    }

    /**
     * As above; the search stops (no further source is asked) as soon as {@code wanted} (may be null) says the
     * word is no longer shown, so a search for a word gone from the screen does not hold a thread for long.
     */
    static Meaning loadPicture(Meaning text, Lookup l, Fetch net, Resolver r, long timeMs,
                               java.util.function.BooleanSupplier wanted) {
        Fetch checked = wanted == null ? net : url -> {
            if (!wanted.getAsBoolean()) throw new IOException("not shown any more");
            return net.get(url);
        };
        return pictureOf(text, l, checked, r == null ? null : r::germanCase, r, timeMs);
    }

    static Meaning loadPicture(Meaning text, Lookup l, Fetch net, java.util.function.UnaryOperator<String> german, long timeMs) {
        return pictureOf(text, l, net, german, null, timeMs);
    }

    /** The meaning with the picture found for it by {@link #loadPicture}. */
    static void withPicture(Meaning m, Meaning picture) {
        m.image = picture.image;
        m.imageCaption = picture.imageCaption;
        m.imageSource = picture.imageSource;
        if (picture.incomplete) m.incomplete = true;
    }

    private static Meaning pictureOf(Meaning text, Lookup l, Fetch net, java.util.function.UnaryOperator<String> german,
                                     Resolver r, long timeMs) {
        long end = System.nanoTime() + Math.max(0, timeMs) * 1_000_000L;
        boolean[] late = new boolean[1];
        Fetch timed = url -> {
            if (System.nanoTime() - end > 0) {
                late[0] = true;
                throw new IOException("picture search took too long");
            }
            return net.get(url);
        };
        // chosen with the explanations as the dictionary gave them, starting from the page's own picture
        Meaning p = new Meaning(text.lang, text.word);
        p.senses.addAll(text.pictureSenses != null ? text.pictureSenses : text.senses);
        p.antonyms.addAll(text.antonyms);
        p.image = text.image;
        p.imageCaption = text.imageCaption;
        p.imageSource = text.imageSource;
        // the picture of the word explained: an inflected form explained as the form of gleich is drawn as
        // gleich (not looked for as the verb gleichen the service may have named)
        l = withLemma(l, text, r);
        if (!l.sense.isEmpty() || !text.pictures.isEmpty() && text.namesMeaning(senseWords(l))) {
            // a chosen meaning (Bank as نیمکت, put on as wear), or none chosen but the translation shown names one
            // of the page's meanings (Bank as "bank": not the page's picture of a bench): the page's own picture
            // only when it is said to be of that meaning (Bank [1]: Sitzbank); else the picture is looked for with
            // the meaning's words, never the picture of another meaning
            Meaning.Picture own = text.pictures.isEmpty() ? null : text.pictureOfMeaning(senseWords(l));
            p.image = own == null ? "" : own.file;
            p.imageCaption = own == null ? "" : own.caption;
            p.imageSource = own == null ? "" : "Wiktionary";
        }
        if (word(l) != null) picture(p, l, timed, german, r);
        Meaning out = new Meaning(text.lang, text.word);
        out.image = p.image;
        out.imageCaption = p.imageCaption;
        out.imageSource = p.imageSource;
        out.incomplete = p.incomplete || late[0];
        return out;
    }

    /**
     * The lookup with the dictionary form its meaning explains (gleiche explained as gleich) as its base form,
     * so the picture is looked for as that word; as it is when the meaning is the word's own, a chosen
     * meaning's, or a compound's last part (Schreibtischlampe is not pictured as any lamp).
     */
    static Lookup withLemma(Lookup l, Meaning text, Resolver r) {
        if (l.source == Lang.FA || !l.sense.isEmpty() || !Meaning.NOTE_BASE.equals(text.note)) return l;
        String b = Text.clean(text.noteWord), q = Text.clean(l.query);
        if (b.isEmpty() || b.contains(" ") || b.equalsIgnoreCase(q) || b.equalsIgnoreCase(l.baseForm)) return l;
        Compounds.Split s = r == null || r.compounds == null || l.source != Lang.DE ? null : r.compounds.split(q, true);
        if (s != null && s.parts.size() > 1) return l;
        return new Lookup(l.query, l.source, l.results, l.service, l.time, l.suggestion, b, l.sense);
    }

    /**
     * A meaning was chosen ("put on" as wear): its explanations first. When the dictionary has none for it,
     * the explanation of the meaning's own word (wear) is shown instead, saying so.
     */
    private static void forSense(Meaning m, String sense, boolean phrasal, Fetch net,
                                 java.util.function.UnaryOperator<String> german, Words enWords) {
        List<Meaning.Sense> yes = new ArrayList<>(), no = new ArrayList<>();
        for (Meaning.Sense x : m.senses) (Senses.matches(x.text, sense) ? yes : no).add(x);
        if (!yes.isEmpty()) {
            m.senses.clear();
            m.senses.addAll(yes);
            m.senses.addAll(no);
            return;
        }
        // only a phrasal verb's meaning is a word of its own to explain (put on as wear); a word's other meaning
        // (watch as a clock) is not explained as another word
        if (!phrasal) return;
        String head = Text.clean(sense.replaceAll("\\(.*?\\)", " "));
        try {
            Meaning x = own(Lang.EN, head, net, german, enWords);
            if (x.isEmpty() && head.contains(" ")) x = own(Lang.EN, head.substring(0, head.indexOf(' ')), net, german, enWords);
            if (x.isEmpty()) return;
            m.senses.clear();
            m.senses.addAll(x.senses);
            m.note = Meaning.NOTE_BASE;
            m.noteWord = head;
        } catch (IOException | RuntimeException e) {
            // keep the word's own explanations
        }
    }

    /**
     * The explanation (no picture search; a picture its own page has, a Wiktionary or Wikipedia one, is kept).
     * A source that did not answer is noted in {@code err}.
     */
    private static Meaning text(Lookup l, Fetch net, java.util.function.UnaryOperator<String> german, Words enWords, Resolver r,
                                IOException[] err) {
        String w = word(l);
        // one dictionary that does not answer (rate limit, server error) does not stop the others; only when
        // nothing at all could be shown is the failure passed on (the screen then offers to try again)
        Meaning m;
        if (w == null) {
            m = new Meaning(l.source, Text.clean(l.query));
        } else {
            String verb = verbForm(l, r, w);
            m = own(l.source, verb == null ? w : verb, net, german, enWords, err);
            if (verb != null && !m.isEmpty()) {
                m.note = Meaning.NOTE_BASE;
                m.noteWord = verb;
            }
            if (m.isEmpty() && r != null && l.source != Lang.FA) {
                // a German noun typed in lower case, an English word with a capital
                String alt = l.source == Lang.DE ? r.germanCase(w) : w.toLowerCase(Locale.ROOT);
                if (!alt.equals(w)) m = keepPicture(m, own(l.source, alt, net, german, enWords, err));
            }
            if (!m.isEmpty() && r != null && l.source != Lang.FA) {
                // An entry of another kind than the translation, when a form of the word has one of that kind:
                // "to go" (an adjective: takeaway) explained as the verb go; lass (an adjective: weary) translated
                // "let" as lassen; freund (an old adjective) translated "friend" as Freund; den (an abbreviation)
                // as the article der. The word's own entry stays when no form fits.
                // A form whose entry has only a kind near the translation's is taken when none has that kind:
                // einen (the verb "unite") translated as the article "a" is explained as ein, whose entry names
                // it a numeral and a pronoun.
                String want = coarse(mainKind(l));
                if (!want.isEmpty() && !hasCoarseKind(m, want) && !hasNearKind(m, want)) {
                    Meaning near = null;
                    for (String b : kindForms(l, r, w)) {
                        Meaning x = own(l.source, b, net, german, enWords, err);
                        if (x.isEmpty()) continue;
                        x.note = Meaning.NOTE_BASE;
                        x.noteWord = b;
                        if (hasCoarseKind(x, want)) {
                            near = x;
                            break;
                        }
                        if (near == null && hasNearKind(x, want)) near = x;
                    }
                    if (near != null) m = keepPicture(m, near);
                }
            }
            if (m.isEmpty() && r != null) {
                // An inflected form of several words (gleiche: the adjective gleich, or "ich gleiche" of the verb
                // gleichen): the one the translation is of. Its forms are tried in the order the translation
                // suggests, and one whose meaning is of another kind than the translation ("same" is an
                // adjective, gleichen a verb) is taken only when none is of that kind.
                String want = l.source == Lang.FA ? "" : coarse(mainKind(l));
                Meaning found = null;
                String foundWord = null;
                int tried = 0;
                List<String> forms = lemmas(l, r, w);
                // an article's form: the article (eine → ein, not the verb einen)
                String article = l.source == Lang.DE ? ARTICLES.get(w.toLowerCase(Locale.ROOT)) : null;
                if (article != null) {
                    forms.remove(article);
                    forms.add(0, article);
                }
                for (String b : forms) {
                    Meaning x = own(l.source, b, net, german, enWords, err);
                    if (x.isEmpty()) continue;
                    boolean fits = want.isEmpty() || hasCoarseKind(x, want);
                    if (found == null || fits) {
                        found = x;
                        foundWord = b;
                    }
                    if (fits || ++tried >= 3) break;
                }
                if (found != null) {
                    found.note = Meaning.NOTE_BASE;
                    found.noteWord = foundWord;
                    m = keepPicture(m, found);
                }
            }
            // a typo with "Did you mean" (liblingsplaz): the meaning of the word meant
            if (m.isEmpty() && l.hasSuggestion() && !l.suggestion.equalsIgnoreCase(w)) {
                Meaning x = own(l.source, l.suggestion, net, german, enWords, err);
                if (!x.isEmpty()) {
                    x.note = Meaning.NOTE_BASE;
                    x.noteWord = l.suggestion;
                    m = keepPicture(m, x);
                }
            }
            if (m.isEmpty() && Resolver.NUMBER.equals(l.service)) number(m, l);
            // Wikipedia explains names and things (Berlin, EU, Kühlschrank), not phrases (how are you)
            if (m.isEmpty() && !Resolver.NUMBER.equals(l.service) && (!w.contains(" ") || Character.isUpperCase(w.charAt(0)))
                    && !action(l, w))
                wikipedia(m, l.source, w, net, err);
        }
        if (m.isEmpty() && Resolver.NUMBER.equals(l.service)) number(m, l);
        // the translation's kind first, in German too (sondern: the conjunction "but", before the rare verb trennen)
        // and in Persian (آبی translated "blue": the adjective before the noun آبو)
        mainKindFirst(m, l);
        // none chosen: the explanation of the meaning the translations shown are of first
        if (l.sense.isEmpty()) {
            // (the word's picture is looked for with its explanations in the dictionary's order)
            if (!m.isEmpty()) m.pictureSenses = new ArrayList<>(m.senses);
            if (l.source == Lang.EN) EnglishPage.byTranslation(m, l);
            else if (l.source == Lang.DE) ofTranslation(m, l);
        }
        // a sentence or phrase: the meanings of its words, in its own language. Not for a single word: its own
        // entry was asked for above (up to four more requests for the same word, shown as "word: …" under
        // "The words of this text", would say nothing new)
        if (m.isEmpty() && r != null && severalWords(l)) words(m, l, net, german, enWords, r, err);
        // never the meaning of a translation: the meaning section is only in the word's own language
        if (!l.sense.isEmpty()) {
            // (its picture as above)
            m.pictureSenses = new ArrayList<>(m.senses);
            if (l.source == Lang.EN) forSense(m, l.sense, phrasalVerb(l), net, german, enWords);
            else if (l.source == Lang.DE) first(m, x -> !java.util.Collections.disjoint(x.english, senseWords(l)));
            else {
                java.util.Set<String> same = persianWords(l, r);
                first(m, x -> mentions(x.text, same));
            }
            mainKindFirst(m, l);
        }
        // a small word, a very frequent one: the app's own explanations first
        return r == null || r.explained == null ? m : r.explained.lead(m, l, r.nouns, r.enDict, r.deDict);
    }

    /** Labels of a German explanation that is not of the ordinary use. */
    private static final java.util.Set<String> SPECIAL = new java.util.HashSet<>(java.util.Arrays.asList("old-fashioned", "dated",
            "derogatory", "Austrian", "Swiss", "southern German", "northern German", "regional", "rare", "vulgar", "youth slang",
            "military slang", "slang", "poetic", "technical", "children's language"));

    /**
     * A German word's explanations: of the kind that comes first, those of the translation shown before the others
     * (Steuer · tax: "Abgabe an den Staat", not the wheel of a ship), and those of a region or an old use last (alle:
     * "leer").
     */
    static void ofTranslation(Meaning m, Lookup l) {
        if (m.senses.size() < 2) return;
        String kind = coarse(m.senses.get(0).pos);
        List<Meaning.Sense> plain = new ArrayList<>(), special = new ArrayList<>(), rest = new ArrayList<>();
        for (Meaning.Sense x : m.senses) {
            boolean s = false;
            for (String t : x.label.split(", ")) s |= SPECIAL.contains(t);
            (!coarse(x.pos).equals(kind) ? rest : s ? special : plain).add(x);
        }
        // (all of the first kind are special: the other kinds first)
        List<Meaning.Sense> out = new ArrayList<>(plain);
        if (plain.isEmpty()) out.addAll(rest);
        out.addAll(special);
        if (!plain.isEmpty()) out.addAll(rest);
        m.senses.clear();
        m.senses.addAll(out);
        java.util.Set<String> shown = senseWords(l);
        // the first of that kind that has the translation; as they are when the first one has it, or says none
        Meaning.Sense first = m.senses.get(0);
        if (first.english.isEmpty() || !java.util.Collections.disjoint(first.english, shown)) return;
        for (Meaning.Sense x : m.senses) if (coarse(x.pos).equals(coarse(first.pos)) && !java.util.Collections.disjoint(x.english, shown)) {
            m.senses.remove(x);
            m.senses.add(0, x);
            return;
        }
    }

    /**
     * The verb an English form is explained as when it is translated as that verb's form (saw · sah: see, not the tool; been
     * · gewesen: be, not the insect), else null.
     */
    static String verbForm(Lookup l, Resolver r, String w) {
        if (l.source != Lang.EN || r == null || r.enDict == null || w.contains(" ")) return null;
        String low = w.toLowerCase(Locale.ROOT), base = EnglishVerbs.knownLemma(low);
        Dict.Entry e = base == null || base.equals(low) ? null : r.enDict.exact(base);
        Lookup.Result de = l.result(Lang.DE);
        if (e == null || de == null) return null;
        // (thought · Gedanke, left · links: words of their own)
        Dict.Entry own = r.enDict.exact(low);
        if (own != null && Polish.has(own.targets.getOrDefault(Lang.DE, new ArrayList<>()), de.text)) return null;
        for (Lookup.Sense s : e.targets.getOrDefault(Lang.DE, new ArrayList<>()))
            if (coarse(s.pos).equals("verb") && Polish.hasForm(java.util.Collections.singletonList(s), de)) return base;
        return null;
    }

    /** The explanations that are of the chosen meaning first, the others after them in their order. */
    static void first(Meaning m, java.util.function.Predicate<Meaning.Sense> chosen) {
        List<Meaning.Sense> yes = new ArrayList<>(), no = new ArrayList<>();
        for (Meaning.Sense x : m.senses) (chosen.test(x) ? yes : no).add(x);
        if (yes.isEmpty() || no.isEmpty()) return;
        m.senses.clear();
        m.senses.addAll(yes);
        m.senses.addAll(no);
    }

    /**
     * The chosen meaning's English words, as German Wiktionary lists them for each meaning: the meaning kept
     * with the word ("bench"; "racket, club") and the English translation shown, without "to", "a", "the".
     */
    static java.util.Set<String> senseWords(Lookup l) {
        java.util.Set<String> out = new java.util.HashSet<>();
        List<String> all = new ArrayList<>(java.util.Arrays.asList(l.sense.replaceAll("\\(.*?\\)", " ").split("[,;/]")));
        Lookup.Result en = l.result(Lang.EN);
        if (en != null && l.source != Lang.EN) all.add(en.text);
        for (String w : all) {
            String k = Text.clean(w).toLowerCase(Locale.ROOT).replaceFirst("^(to|a|an|the) ", "");
            if (!k.isEmpty()) out.add(k);
        }
        return out;
    }

    /**
     * Persian words of the chosen meaning other than the word itself (شیر as "lion": its other Persian words in
     * the dictionaries), to find its explanation among a Persian word's.
     */
    static java.util.Set<String> persianWords(Lookup l, Resolver r) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (r == null) return out;
        Senses.Lex lex = Senses.lex(r.enDict, r.deDict);
        for (String e : senseWords(l)) out.addAll(lex.of(Lang.EN, e, Lang.FA));
        Lookup.Result de = l.result(Lang.DE);
        if (de != null) out.addAll(lex.of(Lang.DE, de.text, Lang.FA));
        out.remove(Text.clean(l.query));
        out.removeIf(w -> Text.clean(w).length() < 2);
        return out;
    }

    /** Whether a Persian text has one of the words as a word of its own (not inside a longer word). */
    static boolean mentions(String text, java.util.Set<String> words) {
        String t = " " + text.replaceAll("[\\p{P}\\s]+", " ") + " ";
        for (String w : words) {
            String c = Text.clean(w);
            if (!c.isEmpty() && t.contains(" " + c + " ")) return true;
        }
        return false;
    }

    /** The lookup is a sentence or a phrase of several words (not one word, which has its own entry or none). */
    static boolean severalWords(Lookup l) {
        int n = 0;
        for (String t : Text.clean(l.query).split("[\\s,.;:!?()\"„“”«»]+")) if (!t.isEmpty() && ++n > 1) return true;
        return false;
    }

    /**
     * A meaning to show as "could not be loaded" with Retry, not as a card: none at all, or no explanation while
     * a source did not answer (a picture found does not make "No dictionary entry" true when the dictionary
     * itself did not answer).
     */
    static boolean failedToLoad(Meaning m) {
        return m == null || m.isEmpty() && m.incomplete;
    }

    /** A source did not answer: nothing to show at all is a failure (try again), else the meaning is incomplete. */
    private static void failed(Meaning m, IOException e) throws IOException {
        if (e == null) return;
        if (m.isEmpty() && m.image.isEmpty()) throw e;
        m.incomplete = true;
    }

    /** "Hund: Haustier, das …" for up to 5 words of the text, each from its own language's dictionary. */
    private static void words(Meaning m, Lookup l, Fetch net, java.util.function.UnaryOperator<String> german,
                              Words enWords, Resolver r, IOException[] err) {
        int found = 0;
        List<String> words = new ArrayList<>();
        for (String[] g : r.glossary(l.query, l.source, 8)) words.add(g[0]);
        // then the words as they are, the common ones too (how are you): used when nothing above has a meaning
        int fromGlossary = words.size();
        for (String t : Text.clean(l.query).split("[\\s,.;:!?()\"„“”«»]+"))
            if (t.length() >= 2 && words.size() < fromGlossary + 4 && !words.contains(t)) words.add(t);
        for (int i = 0; i < words.size(); i++) {
            if (i >= fromGlossary && found > 0) break;
            String word = words.get(i);
            if (found >= 5) break;
            String[] g = {l.source == Lang.EN ? word.toLowerCase(Locale.ROOT) : word};
            try {
                Meaning x = own(l.source, g[0], net, german, enWords);
                if (x.senses.isEmpty()) continue;
                m.senses.add(new Meaning.Sense("", g[0] + ": " + x.senses.get(0).text, ""));
                found++;
            } catch (IOException e) {
                // the next word; the failure is noted (offline: "nothing found" would be wrong, and kept)
                if (err[0] == null) err[0] = e;
            } catch (RuntimeException e) {
                // the next word
            }
        }
        if (!m.isEmpty()) m.note = Meaning.NOTE_WORDS;
    }

    /** A number without a dictionary entry (twenty-one): its value and the other languages' words. */
    private static void number(Meaning m, Lookup l) {
        long n = Numbers.valueOfLookup(l);
        if (n < 0) return;
        // the kinds written as the dictionaries' are shown (Noun, Verb)
        m.senses.add(new Meaning.Sense("Number", Numbers.digits(n, l.source)
                + (l.source == Lang.FA ? " (" + n + ")" : ""), ""));
        m.senses.add(new Meaning.Sense("Ordinal", Numbers.ordinal(n, l.source), ""));
        m.note = Meaning.NOTE_NUMBER;
        m.noteWord = String.valueOf(n);
    }

    /** The entry of a word in its own language's dictionary (may be empty). */
    /** As below; a failed request gives an empty entry and is noted in {@code err} (the first one). */
    private static Meaning own(Lang lang, String w, Fetch net, java.util.function.UnaryOperator<String> german, Words enWords,
                               IOException[] err) {
        try {
            return own(lang, w, net, german, enWords);
        } catch (IOException e) {
            if (err[0] == null) err[0] = e;
            return new Meaning(lang, w);
        }
    }

    private static Meaning own(Lang lang, String w, Fetch net, java.util.function.UnaryOperator<String> german, Words enWords)
            throws IOException {
        switch (lang) {
            case EN: {
                Meaning own = Meaning.parseDictionary(net.get(Meaning.dictionaryUrl(w)), w);
                try {
                    String wt = Meaning.wikitext(net.get(Meaning.wiktionaryUrl("en", w.replace(' ', '_'))));
                    List<String> fam = Meaning.englishFamily(wt, w, 600);
                    own.family.addAll(common(fam, enWords, 10));
                    own.collocations.addAll(Meaning.englishCollocations(wt));
                    own.origin = Meaning.englishOrigin(wt);
                    if (own.isEmpty()) own.senses.addAll(EnglishPage.explanations(wt));
                    Meaning.label(own, Meaning.englishLabels(wt));
                    EnglishPage.ordinaryFirst(own, EnglishPage.specialMeanings(wt));
                    own.glosses.putAll(EnglishPage.glosses(wt));
                    Meaning.englishAudio(own, wt);
                } catch (IOException e) {
                    // the family is extra; the meanings are enough
                }
                return own;
            }
            case DE: {
                String page = german == null ? w : german.apply(w);
                return Meaning.parseGerman(Meaning.wikitext(net.get(Meaning.wiktionaryUrl("de", page))), page);
            }
            default:
                return Meaning.parsePersian(Meaning.wikitext(net.get(Meaning.wiktionaryUrl("fa", w))), w);
        }
    }

    /**
     * The other entry, with the first entry's picture when it had one; its sound and pronunciation too, but only
     * when both entries are of the same word (Hund for hund). Another word's entry (lass explained as lassen)
     * keeps its own or none: the card shows lassen, and Listen must not say "lass".
     */
    static Meaning keepPicture(Meaning first, Meaning other) {
        if (other.image.isEmpty() && !first.image.isEmpty()) {
            other.image = first.image;
            other.imageCaption = first.imageCaption;
            other.imageSource = first.imageSource;
        }
        if (Text.clean(first.word).equalsIgnoreCase(Text.clean(other.word))) sound(other, first);
        return other;
    }

    /** The sound and the pronunciation of {@code first} where {@code other}, the same word, has none. */
    static void sound(Meaning other, Meaning first) {
        if (other.audio.isEmpty()) other.audio.addAll(first.audio);
        if (other.ipa.isEmpty()) other.ipa = first.ipa;
        if (other.audioUk.isEmpty() && other.audioUs.isEmpty()) {
            other.audioUk = first.audioUk;
            other.audioUs = first.audioUs;
            other.audioUkAlt = first.audioUkAlt;
            other.audioUsAlt = first.audioUsAlt;
            other.ipaUk = first.ipaUk;
            other.ipaUs = first.ipaUs;
        }
    }

    /** The first sentences of the Wikipedia article in the word's language (and its picture). */
    private static void wikipedia(Meaning m, Lang lang, String w, Fetch net, IOException[] err) {
        String title = lang == Lang.FA ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1);
        try {
            String body = net.get(Meaning.wikipediaUrl(lang.code, title));
            String text = Meaning.wikipediaExtract(body, 2);
            if (text.isEmpty()) return;
            m.senses.add(new Meaning.Sense("", text, ""));
            m.note = Meaning.NOTE_WIKIPEDIA;
            if (m.image.isEmpty()) {
                String img = Meaning.wikipediaImage(body);
                if (!img.isEmpty()) {
                    m.image = img;
                    m.imageSource = "Wikipedia";
                }
            }
        } catch (IOException e) {
            // no answer (busy, offline): not "no article" — noted, so the meaning is not kept without it
            if (temporary(e) && err[0] == null) err[0] = e;
        } catch (RuntimeException e) {
            // no article
        }
    }

    /**
     * The lookup of a misspelt word as if the correction had been typed: the word lists do not know the typed
     * word, but they know its "Did you mean" (anzeihen → anziehen). The translations stay (the service read the
     * typo as the word meant); else the lookup as it is.
     */
    static Lookup spelled(Lookup l, Resolver r) {
        if (r == null || !l.hasSuggestion() || l.source == Lang.FA) return l;
        if (r.isWord(l.source, l.query) || !r.isWord(l.source, l.suggestion)) return l;
        return new Lookup(Text.clean(l.suggestion), l.source, l.results, l.service, l.time, "", "", l.sense);
    }

    /** German prefixes of separable and inseparable verbs, longest first (einschlafen → schlafen). */
    private static final String[] PREFIXES = {"zurück", "zusammen", "weiter", "herein", "heraus", "hinaus", "vorbei", "entgegen",
            "durch", "nach", "fern", "fest", "weg", "hin", "her", "auf", "aus", "ein", "mit", "vor", "zu", "ab", "an", "be", "er",
            "ver", "zer", "ent", "um", "los", "über", "unter"};

    /**
     * The picture, from the first source that has one:
     * 1. the German Wiktionary picture of the German word (typed, or the German translation) — chosen by its
     *    authors to show the meaning;
     * 2. for a German prefix verb without one, the picture of its base verb (einschlafen → schlafen);
     * 3. Wikipedia: for a noun its article (Dog); for a verb the article about the activity — German
     *    "Einschlafen", or English "Running" / "Sleep".
     */
    static void picture(Meaning m, Lookup l, Fetch net, java.util.function.UnaryOperator<String> german) {
        picture(m, l, net, german, null);
    }

    static void picture(Meaning m, Lookup l, Fetch net, java.util.function.UnaryOperator<String> german, Resolver r) {
        // a number: the app draws it (Wikipedia's "25" or "1000" is a year, a calendar)
        if (Resolver.NUMBER.equals(l.service)) return;
        // a day, a month, a colour: the app draws it too (a photo of "Mittwoch" is an old god or a poster)
        Topics topics = Topics.get();
        if (topics != null && topics.drawn(l) != null) {
            m.image = "";                       // also a dictionary page's own picture (Mittwoch: Odin)
            m.imageCaption = "";
            m.imageSource = "";
            return;
        }
        // death, violence, harm or a vulgar word: no picture at all (a photo of a corpse or a war crime is not
        // a way to learn "corpse"; a drawing of it is not either)
        if (sensitive(l)) {
            m.image = "";
            m.imageCaption = "";
            m.imageSource = "";
            return;
        }
        // a misspelt word shown with "Did you mean": the picture of the word meant (anzeihen → anziehen)
        l = spelled(l, r);
        // a small word (manchmal, obwohl, unter, wir) has no photo: a photo found for it is of its letters (a
        // shop sign saying "Sometimes"), so it gets none
        if (!phrasalVerb(l) && !persianVerb(l) && unpicturable(m, l)) {
            // a picture the dictionary page itself chose for the word stays (German Wiktionary draws where
            // things are for unter, auf, neben)
            boolean own = !m.image.isEmpty() && (m.imageSource.isEmpty() || m.imageSource.equals("Wiktionary"));
            if (!own) {
                m.image = "";
                m.imageCaption = "";
                m.imageSource = "";
                // an adverb (manchmal, immer, nie, heute, hier) can be drawn: ARASAAC's drawing of it (a row of
                // boxes, some ticked; a clock crossed out), confirmed by its translations as any drawing is;
                // never a photo
                if (adverb(m, l)) {
                    Meaning d = new Meaning(m.lang, m.word);
                    boolean drawn = pictogram(d, l, Pictograms.ADVERB, net, r);
                    if (d.incomplete) m.incomplete = true;
                    if (drawn) {
                        m.image = d.image;
                        m.imageSource = d.imageSource;
                    }
                }
            }
            return;
        }
        String de = germanWord(l);
        if (de != null && german != null) de = german.apply(de);
        boolean verb = isVerb(m, l) || (de != null && isGermanInfinitive(de)) || phrasalVerb(l);
        // an adverb that is also an adjective (schnell, genau; a pure adverb was handled above) is a quality:
        // its drawing, else a photo tagged with it, never a Wikipedia article's picture (a sign saying "Exactly")
        int kind = verb ? Pictograms.VERB : isAdjective(m, l) || adverb(m, l) ? Pictograms.ADJECTIVE : 0;
        if (kind != 0) {
            // An action or a quality has no photo: a Wikipedia article on "Wear" shows worn-out gears, one on
            // "Beautiful" a song. Its drawing, checked in two languages, comes first; a German word's own
            // Wiktionary picture (chosen for that word) only when there is no drawing; else nothing.
            if (m.imageSource.startsWith("Wikipedia")) {
                m.image = "";
                m.imageCaption = "";
                m.imageSource = "";
            }
            Meaning d = new Meaning(m.lang, m.word);
            boolean drawn = pictogram(d, l, kind, net, r);
            if (d.incomplete) m.incomplete = true;
            if (drawn) {
                m.image = d.image;
                m.imageCaption = "";
                m.imageSource = d.imageSource;
            }
            // a German verb with a prefix and no picture: its base verb's own (einschlafen → schlafen)
            if (m.image.isEmpty() && l.source == Lang.DE && de != null && isGermanInfinitive(de)) {
                for (String p : PREFIXES) {
                    String base = de.startsWith(p) ? de.substring(p.length()) : "";
                    if (base.length() >= 4 && isGermanInfinitive(base)) {
                        take(m, germanPage(m, base, net), base);
                        if (!m.image.isEmpty()) break;
                    }
                }
            }
            // a quality or action with no drawing anywhere (fleißig, müde): a photo tagged with the word
            if (m.image.isEmpty()) stockPhoto(m, l, de, net, opposites(m, r));
            return;
        }
        // a thing: first a clear photo tagged with the word (one of its first three tags). A Wikipedia article's
        // first picture explains the subject more often than it shows the thing (Snow → a train in the snow,
        // Computer → the ENIAC of 1946, Air → the top of the atmosphere); a dictionary page's own picture, chosen
        // for the word, stays
        if (isNounLookup(m, l) && (m.image.isEmpty() || m.imageSource.startsWith("Wikipedia"))) {
            String img = m.image, cap = m.imageCaption, src = m.imageSource;
            m.image = "";
            m.imageCaption = "";
            m.imageSource = "";
            stockPhoto(m, l, de, net, opposites(m, r));
            if (!m.image.isEmpty()) return;
            m.image = img;
            m.imageCaption = cap;
            m.imageSource = src;
        }
        if (m.image.isEmpty()) photo(m, l, net, de, r);
        // a thing with no photo anywhere (a word of everyday life): its drawing
        if (m.image.isEmpty() && isNounLookup(m, l)) pictogram(m, l, Pictograms.NOUN, net, r);
        if (m.image.isEmpty()) stockPhoto(m, l, de, net, opposites(m, r));
    }

    /**
     * The opposites of the meaning (gleich: unterschiedlich, verschieden …) and their English or German words
     * from the built-in dictionary (different, various): a photo tagged with one shows the opposite.
     */
    static java.util.Set<String> opposites(Meaning m, Resolver r) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (String a : m.antonyms) {
            String t = Text.clean(a).toLowerCase(Locale.ROOT);
            if (t.isEmpty()) continue;
            out.add(t);
            Dict d = r == null ? null : m.lang == Lang.DE ? r.deDict : m.lang == Lang.EN ? r.enDict : null;
            Dict.Entry e = d == null ? null : d.find(a);
            if (e == null || !e.word.equalsIgnoreCase(Text.clean(a))) continue;
            List<Lookup.Sense> other = e.targets.get(m.lang == Lang.DE ? Lang.EN : Lang.DE);
            if (other == null || other.isEmpty()) continue;
            List<String> ts = other.get(0).terms;
            for (int i = 0; i < ts.size() && i < 2; i++) out.add(Text.clean(ts.get(i)).toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /**
     * The last source: a Pixabay picture tagged with the word itself (in German or English), then with its
     * English translation (for a Persian word, or when the word's own has none).
     */
    static void stockPhoto(Meaning m, Lookup l, String de, Fetch net) {
        stockPhoto(m, l, de, net, java.util.Collections.emptySet());
    }

    /** As above; a photo tagged (or described) with one of {@code avoid}, the opposites of the meaning, is not taken. */
    static void stockPhoto(Meaning m, Lookup l, String de, Fetch net, java.util.Set<String> avoid) {
        if (!StockPhotos.enabled() && !StockPhotos.unsplashEnabled() || !m.image.isEmpty()) return;
        List<Object[]> tries = new ArrayList<>();                        // {language, word}
        String own = Topics.stripArticle(l.baseForm != null && !l.baseForm.isEmpty() ? l.baseForm : Text.clean(l.query));
        // a thing must be what the photo is of (one of its first three tags): "pants" is also a tag of a man
        // falling. A quality or an action is harder to show: the word must be one of the first two tags (a
        // photo of a woman jumping with an umbrella that is also tagged "demütig" far back is not humble), or
        // the third when the photo is tagged with the translation too.
        boolean thing = isNounLookup(m, l) || l.source == Lang.DE && !own.isEmpty() && Character.isUpperCase(own.charAt(0));
        int tags = thing ? 3 : 2;
        // a chosen meaning: its translations, not the word itself (a photo of "Bank" is a bank, not a bench),
        // the word only when there is nothing else to search with
        boolean meant = !l.sense.isEmpty();
        Object[] ownTry = StockPhotos.searchable(l.source) && !own.isEmpty() && own.split(" ").length <= 2 ? new Object[]{l.source, own} : null;
        if (ownTry != null && !meant) tries.add(ownTry);
        if (l.source != Lang.DE && de != null && !de.isEmpty() && de.split(" ").length <= 2) tries.add(new Object[]{Lang.DE, de});
        String en = meantEnglish(l);
        if (en != null) en = en.replaceFirst("(?i)^(to|a|an|the) ", "");
        if (en != null && !en.isEmpty() && en.split(" ").length <= 2 && (l.source != Lang.EN || meant && !en.equalsIgnoreCase(own)))
            tries.add(new Object[]{Lang.EN, en});
        if (ownTry != null && meant && tries.isEmpty()) tries.add(ownTry);
        for (Object[] t : StockPhotos.enabled() ? tries : new ArrayList<Object[]>()) {
            String url;
            try {
                // the translation in the other search language (fleißig ↔ diligent), for a quality or an action
                String also = thing ? null : t[0] == Lang.DE ? en : de;
                url = StockPhotos.best(net.get(StockPhotos.searchUrl((Lang) t[0], (String) t[1])), (String) t[1], tags, also, avoid);
            } catch (IOException e) {
                // busy or offline: tried again later; refused for good (bad key, 403): no picture
                if (temporary(e)) m.incomplete = true;
                continue;
            } catch (RuntimeException e) {
                continue;
            }
            if (!url.isEmpty()) {
                m.image = url;
                m.imageCaption = "";
                m.imageSource = StockPhotos.SOURCE;
                return;
            }
        }
        // then Unsplash (its few searches an hour are kept for what Pixabay does not have)
        if (!StockPhotos.unsplashEnabled()) return;
        for (Object[] t : tries) {
            String[] found;
            try {
                found = StockPhotos.bestUnsplash(net.get(StockPhotos.unsplashUrl((Lang) t[0], (String) t[1])), (String) t[1], avoid);
            } catch (IOException e) {
                continue;               // most often its hourly limit: not tried again at once
            } catch (RuntimeException e) {
                continue;
            }
            if (found != null) {
                m.image = found[0];
                m.imageCaption = "";
                m.imageSource = found[1].isEmpty() ? StockPhotos.UNSPLASH : found[1] + " · " + StockPhotos.UNSPLASH;
                return;
            }
        }
    }

    /** Word kinds that have no picture: what they mean is not a thing, an action or a quality. */
    private static final java.util.Set<String> NO_PICTURE = new java.util.HashSet<>(java.util.Arrays.asList(
            "adverb", "pronoun", "preposition", "conjunction", "determiner", "article", "particle", "interjection"));

    /**
     * True when the word's main kind is one of {@link #NO_PICTURE} (from the lookup, else the meaning's first),
     * and it is not also an adjective.
     */
    static boolean unpicturable(Meaning m, Lookup l) {
        String k = mainKind(l);
        if (k.isEmpty() && !m.senses.isEmpty() && m.senses.get(0).pos != null) k = m.senses.get(0).pos.toLowerCase(Locale.ROOT);
        // "personal pronoun", "interrogative adverb": the last word is the kind
        String[] w = k.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (!NO_PICTURE.contains(w[w.length - 1])) return false;
        // a quality the service files under its adverb ("quickly" for schnell): an adjective among the
        // translations or explanations keeps the picture search
        for (Lookup.Result r : l.results)
            for (Lookup.Sense s : r.senses) if (s.pos != null && s.pos.toLowerCase(Locale.ROOT).startsWith("adj")) return false;
        for (Meaning.Sense s : m.senses) if ("Adjective".equals(s.pos)) return false;
        return true;
    }

    /** True when the word's main kind (as {@link #unpicturable} reads it) is an adverb ("adverb", "interrogative adverb"). */
    static boolean adverb(Meaning m, Lookup l) {
        String k = mainKind(l);
        if (k.isEmpty() && !m.senses.isEmpty() && m.senses.get(0).pos != null) k = m.senses.get(0).pos;
        String[] w = k.trim().toLowerCase(Locale.ROOT).split("\\s+");
        return w[w.length - 1].equals("adverb");
    }

    private static boolean isNounLookup(Meaning m, Lookup l) {
        String k = mainKind(l);
        if (!k.isEmpty()) return k.startsWith("noun");
        return !m.senses.isEmpty() && "Noun".equals(m.senses.get(0).pos);
    }

    /** A thing's photo: its Wikipedia article, the German Wiktionary page, a compound's last part. */
    private static void photo(Meaning m, Lookup l, Fetch net, String de, Resolver r) {
        String en = meantEnglish(l);
        // "the pants" (Hose), "to wear": the word itself (Pants → the article on trousers)
        if (en != null) en = en.replaceFirst("(?i)^(to|the|a|an) ", "");
        List<String[]> tries = new ArrayList<>();                       // {wikipedia language, title}
        if (isNoun(m) || m.senses.isEmpty()) {
            if (en != null && !en.isEmpty() && en.split(" ").length <= 2) tries.add(new String[]{"en", capital(en)});
        }
        // a German compound: its own Wikipedia article, then the picture of its last part (…lampe → Lampe)
        Compounds.Split split = r == null || de == null || r.compounds == null ? null : r.compounds.split(de, true);
        if (split != null) tries.add(0, new String[]{"de", Compounds.capital(de)});
        for (String[] t : tries) {
            try {
                if (wikipediaPicture(m, t[0], t[1], net)) return;
            } catch (RuntimeException e) {
                continue;
            }
        }
        // then the picture of the German translation's Wiktionary page (its first meaning: for an English
        // word the Wikipedia article above is more often the meaning meant — Bank as a bank, not a bench)
        if (m.image.isEmpty() && de != null && l.source != Lang.DE) {
            // the picture of the German page's meaning translated as this word (influence → Einfluss: not the
            // river mouth of its other meaning; sweetheart → Schatz: not a treasure), none when it has none
            Meaning g = germanPage(m, de, net);
            if (g != null && en != null && !g.pictures.isEmpty()) {
                Meaning.Picture p = g.pictureFor(en);
                g.image = p == null ? "" : p.file;
                g.imageCaption = p == null ? "" : p.caption;
            }
            take(m, g, "");
        }
        if (!m.image.isEmpty()) return;
        // an activity (Couchsurfen: …Surfen): the last part's picture shows another thing (a wave)
        if (split != null && isGermanInfinitive(split.parts.get(split.parts.size() - 1).base.toLowerCase(Locale.ROOT))) split = null;
        // the last part's picture only when the word is a kind of it: its English names the part's English
        // (Tischlampe · table lamp: Lampe · lamp). A word only written like a compound means something else
        // (Einfluss · influence is no Fluss, a river; Gerät, Lordschaft)
        if (split != null && !kindOfLastPart(en, split.parts.get(split.parts.size() - 1).base, r)) split = null;
        if (split != null) {
            String last = split.parts.get(split.parts.size() - 1).base;
            take(m, germanPage(m, last, net), last);
            if (m.image.isEmpty() && !split.male.isEmpty()) {
                String male = last.substring(0, last.length() - 2);
                take(m, germanPage(m, male, net), male);
            }
            if (m.image.isEmpty() && en != null && en.contains(" ")) {                   // "marketing assistant" → Assistant
                String head = en.substring(en.lastIndexOf(' ') + 1);
                wikipediaPicture(m, "en", capital(head), net);
            }
            // then the last part (it says what the thing is): its Wikipedia article, its English article.
            // Not the other parts: "Marketing" shows a person, not a marketing assistant.
            for (int i = split.parts.size() - 1; i == split.parts.size() - 1 && m.image.isEmpty(); i--) {
                String part = split.parts.get(i).base;
                List<String> forms = new ArrayList<>();
                forms.add(part);
                if (i == split.parts.size() - 1 && !split.male.isEmpty()) forms.add(part.substring(0, part.length() - 2));
                for (String f : forms) {
                    if (i < split.parts.size() - 1) take(m, germanPage(m, f, net), f);
                    if (m.image.isEmpty()) wikipediaPicture(m, "de", Compounds.capital(f), net);
                    String[] tr = r.compounds.translate(f);
                    String e = tr == null ? "" : tr[0].replaceFirst("^(to|a|an|the) ", "");
                    if (m.image.isEmpty() && !e.isEmpty() && e.split(" ").length <= 2) wikipediaPicture(m, "en", capital(e), net);
                    if (!m.image.isEmpty()) return;
                }
            }
        }
    }

    /** The English {@code en} of a compound names its last part's English (table lamp · Lampe → lamp; lamps). */
    static boolean kindOfLastPart(String en, String last, Resolver r) {
        if (en == null || en.trim().isEmpty() || r == null || r.compounds == null) return false;
        String[] tr = r.compounds.translate(last);
        if (tr == null || tr[0] == null) return false;
        String part = tr[0].toLowerCase(Locale.ROOT).replaceFirst("^(to|a|an|the) ", "").trim();
        if (part.isEmpty()) return false;
        String head = part.contains(" ") ? part.substring(part.lastIndexOf(' ') + 1) : part;
        for (String w : en.toLowerCase(Locale.ROOT).split("[^a-z]+"))
            if (w.equals(head) || w.equals(head + "s") || w.equals(head + "es") || head.length() >= 4 && w.endsWith(head)) return true;
        return false;
    }

    /**
     * A drawing of the word's meaning (see {@link Pictograms}). It is looked for in the word's own language
     * (anziehen, پوشیدن, or for English the chosen meaning first: "put on" as wear) and must also be a
     * drawing of its translation in another language (wear; anziehen): a drawing of the word in another sense
     * (anziehen as a magnet attracting, bestellen as giving an order, "put on" as sun lotion) is not taken.
     * False when no drawing is both.
     */
    static boolean pictogram(Meaning m, Lookup l, int kind, Fetch net) {
        return pictogram(m, l, kind, net, null);
    }

    /**
     * {@code r} (may be null) gives the built-in dictionaries: their meanings check a drawing too (پوشیدن is
     * German anziehen; anziehen is Persian پوشیدن).
     */
    static boolean pictogram(Meaning m, Lookup l, int kind, Fetch net, Resolver r) {
        if (!m.image.isEmpty()) return true;
        // the words that confirm a drawing, each with its weight: a translation shown (3), the dictionary's
        // meaning (2), another meaning the service lists (1). A drawing needs 2: one weak meaning ("tighten"
        // for anziehen, "take off" of a plane) is not enough.
        List<Pictograms.Check> checks = new ArrayList<>();
        Map<Lang, List<String>> onScreen = new java.util.EnumMap<>(Lang.class);   // the translations shown
        for (Lookup.Result x : l.results) {
            if (x.lang == l.source) continue;
            for (String t : Pictograms.terms("", Pictograms.strip(x.text))) {
                checks.add(new Pictograms.Check(x.lang, t, 3));
                if (!onScreen.containsKey(x.lang)) onScreen.put(x.lang, new ArrayList<>());
                onScreen.get(x.lang).add(t);
            }
            if (!x.senses.isEmpty()) {
                int n = 0;
                for (String w : x.senses.get(0).terms) {
                    if (n >= 3) break;
                    String t = Pictograms.strip(w);
                    if (t.isEmpty() || Pictograms.has(checks, x.lang, t)) continue;
                    checks.add(new Pictograms.Check(x.lang, t, 1));
                    n++;
                }
            }
        }
        boolean oneMeaning = false;   // the dictionary gives the word one meaning (kennenlernen: get to know)
        if (r != null) {
            String sense = l.source == Lang.EN ? l.sense : "";
            String w = sense != null && !sense.trim().isEmpty() ? sense.replaceAll("\\(.*?\\)", " ").trim() : Text.clean(l.query);
            if (l.source == Lang.FA) {
                if (r.deDict != null) for (String d : r.deDict.byPersian(w, 2)) Pictograms.add(checks, Lang.DE, d, 2);
                if (r.enDict != null) for (String e : r.enDict.byPersian(w, 2)) Pictograms.add(checks, Lang.EN, e, 2);
            } else {
                Dict d = l.source == Lang.DE ? r.deDict : r.enDict;
                Dict.Entry e = d == null ? null : d.find(w);
                // an inflected form (gleiche): the entry of its dictionary form (gleich)
                if ((e == null || !e.word.equalsIgnoreCase(w)) && sense.isEmpty() && l.baseForm != null && !l.baseForm.isEmpty()) {
                    w = l.baseForm;
                    e = d == null ? null : d.find(w);
                }
                if (e != null && e.word.equalsIgnoreCase(w)) {
                    // one word in the other European language: the word has one meaning, so the dictionary's
                    // Persian words are all of it (ziehen: pull · draw is two, کشیدن also drawing a picture)
                    List<Lookup.Sense> other = e.targets.get(l.source == Lang.DE ? Lang.EN : Lang.DE);
                    oneMeaning = other != null && other.size() == 1 && other.get(0).terms.size() == 1;
                    for (Map.Entry<Lang, List<Lookup.Sense>> t : e.targets.entrySet()) {
                        if (t.getValue().isEmpty()) continue;
                        List<String> ts = t.getValue().get(0).terms;
                        for (int i = 0; i < ts.size() && i < 2; i++) Pictograms.add(checks, t.getKey(), ts.get(i), 2);
                    }
                }
            }
        }
        if (checks.isEmpty()) return false;
        try {
            Map<Integer, Integer> score = new java.util.HashMap<>();
            java.util.Set<Integer> shown = new java.util.HashSet<>();   // drawings of a translation shown
            boolean anyShown = false;
            for (Pictograms.Check c : checks) {
                // one search that fails (slow answer, server error) costs only its own word, not the drawing
                String body;
                try {
                    body = net.get(Pictograms.searchUrl(c.lang, c.word));
                } catch (IOException e) {
                    if (temporary(e)) m.incomplete = true;
                    continue;
                }
                if (c.weight >= 3) anyShown = true;
                for (int id : Pictograms.ids(body, c.word, kind)) {
                    Integer s0 = score.get(id);
                    score.put(id, (s0 == null ? 0 : s0) + c.weight);
                    if (c.weight >= 3) shown.add(id);
                }
            }
            // confirmed at all; how strongly is weighed when the drawing is chosen (see Pictograms.best)
            java.util.Set<Integer> allowed = new java.util.HashSet<>(score.keySet());
            String sense = l.source == Lang.EN ? l.sense : "";
            // only a drawing of the meaning shown: one a translation on screen confirms (treffen as "meet" is
            // not shown with a ball hitting a target, which the dictionary's other meaning, "hit", confirms).
            // An English meaning chosen ("put on" as wear) is looked for by its own word, which is of it already
            if (anyShown && sense.trim().isEmpty()) allowed.retainAll(shown);
            String hint = Pictograms.hint(sense);
            String own = l.baseForm != null && !l.baseForm.isEmpty() ? l.baseForm : Text.clean(l.query);
            List<String> terms = l.source == Lang.EN ? Pictograms.terms(sense, own) : Pictograms.terms("", own);
            if (allowed.isEmpty()) terms = new ArrayList<>();
            for (String t : terms) {
                String body;
                try {
                    body = net.get(Pictograms.searchUrl(l.source, t));
                } catch (IOException e) {
                    if (temporary(e)) m.incomplete = true;
                    continue;
                }
                int id = Pictograms.best(body, t, kind, hint, null, allowed, score);
                if (id >= 0) {
                    m.image = Pictograms.imageUrl(id);
                    m.imageCaption = "";
                    m.imageSource = Pictograms.SOURCE;
                    return true;
                }
            }
            // none under the word's own name (treffen as "meet": its own drawings are of hitting, of scoring,
            // of running into someone): a drawing found by a translation shown, if its words in every other
            // language shown agree too — ملاقات کردن also names drawings of a visit, which in English is "visit",
            // not "meet"; "meet again" is two people meeting
            // what agrees in a language: a translation shown, or, for a word of one meaning, the dictionary's
            // words for it (kennenlernen: آشنا شدن · شناختن); not of a word of several (ziehen as pull is not
            // drawn as drawing a picture, its "draw")
            Map<Lang, List<String>> agree = new java.util.EnumMap<>(Lang.class);
            for (Map.Entry<Lang, List<String>> e : onScreen.entrySet()) agree.put(e.getKey(), new ArrayList<>(e.getValue()));
            if (oneMeaning) for (Pictograms.Check c : checks)
                if (c.weight == 2 && agree.containsKey(c.lang) && !agree.get(c.lang).contains(c.word)) agree.get(c.lang).add(c.word);
            return byTranslation(m, shown, score, agree, net);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The best drawing of {@code shown} whose words agree with the translations on screen in each language. */
    private static boolean byTranslation(Meaning m, java.util.Set<Integer> shown, Map<Integer, Integer> score,
                                         Map<Lang, List<String>> onScreen, Fetch net) {
        if (shown.isEmpty() || onScreen.size() < 2) return false;
        List<Integer> ids = new ArrayList<>(shown);
        java.util.Collections.sort(ids, (a, b) -> {
            int c = Integer.compare(score.get(b), score.get(a));     // the most confirmed first
            return c != 0 ? c : Integer.compare(a, b);
        });
        for (int i = 0; i < ids.size() && i < 4; i++) {
            int id = ids.get(i);
            boolean ok = true;
            for (Map.Entry<Lang, List<String>> e : onScreen.entrySet()) {
                try {
                    if (!Pictograms.agrees(net.get(Pictograms.drawingUrl(e.getKey(), id)), e.getValue())) ok = false;
                } catch (IOException x) {
                    if (temporary(x)) m.incomplete = true;
                    ok = false;
                }
                if (!ok) break;
            }
            if (ok) {
                m.image = Pictograms.imageUrl(id);
                m.imageCaption = "";
                m.imageSource = Pictograms.SOURCE;
                return true;
            }
        }
        return false;
    }

    /** Takes the picture of a Wikipedia article (not a list of meanings); false when it has none. */
    private static boolean wikipediaPicture(Meaning m, String host, String title, Fetch net) {
        try {
            String img = Meaning.wikipediaImage(net.get(Meaning.wikipediaUrl(host, title)));
            if (img.isEmpty()) return false;
            m.image = img;
            m.imageCaption = "";
            m.imageSource = "Wikipedia";
            return true;
        } catch (IOException e) {
            // no answer is not "no picture": the meaning is not kept, so the next look tries again
            if (temporary(e)) m.incomplete = true;
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A German Wiktionary page for its picture; null when there is none or it did not answer (then {@code m} is incomplete). */
    private static Meaning germanPage(Meaning m, String page, Fetch net) {
        try {
            return Meaning.parseGerman(Meaning.wikitext(net.get(Meaning.wiktionaryUrl("de", page))), page);
        } catch (IOException e) {
            if (temporary(e)) m.incomplete = true;
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Uses the other page's picture; for a base verb the caption names it ("schlafen"), so the link is clear. */
    private static void take(Meaning m, Meaning from, String base) {
        if (from == null || from.image.isEmpty()) return;
        m.image = from.image;
        // the caption is in the language of the page it came from: only under a word of that language
        if (from.lang != m.lang) m.imageCaption = "";
        else m.imageCaption = base.isEmpty() ? from.imageCaption : base + (from.imageCaption.isEmpty() ? "" : ": " + from.imageCaption);
        m.imageSource = from.imageSource;
    }

    private static final java.util.Set<String> PARTICLES = new java.util.HashSet<>(java.util.Arrays.asList("up", "down",
            "out", "off", "on", "in", "away", "back", "over", "around", "round", "through", "after", "into", "about",
            "across", "along", "by", "apart", "forward"));

    /** An English phrasal verb (give up, put on): an action, not a thing to show. */
    static boolean phrasalVerb(Lookup l) {
        if (l.source != Lang.EN) return false;
        String[] w = Text.clean(l.query).toLowerCase(Locale.ROOT).split(" ");
        return w.length >= 2 && w.length <= 3 && PARTICLES.contains(w[w.length - 1]);
    }

    private static boolean isGermanInfinitive(String w) {
        return w.length() >= 4 && Character.isLowerCase(w.charAt(0)) && !w.contains(" ")
                && (w.endsWith("en") || w.endsWith("ern") || w.endsWith("eln"));
    }

    /**
     * The word's main kind as the translation service gives it ("adjective" for beautiful), or "". It comes
     * before the dictionary's order, which may start with a rare use ("beautiful" as a noun: a beautiful person).
     */
    static String mainKind(Lookup l) {
        // the kind of the group that holds the translation shown ("gleiche" → "same", in the adjectives), so a
        // word whose service lists another kind first is still taken as what it was translated as
        for (Lookup.Result r : l.results)
            for (Lookup.Sense s : r.senses)
                if (s.pos != null && !s.pos.isEmpty())
                    for (String t : s.terms) if (Text.clean(t).equalsIgnoreCase(Text.clean(r.text))) return s.pos.toLowerCase(Locale.ROOT);
        for (Lookup.Result r : l.results)
            if (!r.senses.isEmpty() && r.senses.get(0).pos != null && !r.senses.get(0).pos.isEmpty())
                return r.senses.get(0).pos.toLowerCase(Locale.ROOT);
        return "";
    }

    /**
     * A word kind as one of the broad kinds both the services and the dictionaries name ("auxiliary verb" and
     * "Verb" are verbs, "Possessivpronomen" is a pronoun, "determiner" an article); "" for none.
     */
    static String coarse(String pos) {
        String p = pos == null ? "" : pos.trim().toLowerCase(Locale.ROOT);
        if (p.isEmpty() || p.equals("-")) return "";
        if (p.startsWith("adj")) return "adjective";
        if (p.endsWith("adverb") || p.startsWith("adv")) return "adverb";
        if (p.endsWith("pronoun") || p.endsWith("pronomen")) return "pronoun";
        if (p.contains("verb")) return "verb";
        if (p.contains("noun")) return "noun";
        if (p.startsWith("determiner") || p.startsWith("article") || p.equals("artikel")) return "article";
        if (p.startsWith("numer") || p.equals("number")) return "number";
        if (p.contains("partikel") || p.equals("particle")) return "particle";
        return p;
    }

    private static boolean hasCoarseKind(Meaning m, String coarseKind) {
        for (Meaning.Sense s : m.senses) if (coarse(s.pos).equals(coarseKind)) return true;
        return false;
    }

    /**
     * Word kinds the services and dictionaries name differently for the same word: an article is a determiner,
     * a pronoun or a numeral (ein); a particle an adverb or an interjection (not, yes, ja).
     */
    private static final String[][] NEAR = {{"article", "number", "pronoun"}, {"particle", "adverb", "interjection"}};

    /** The broad kinds near {@code coarseKind} (see {@link #NEAR}), without it; empty for none. */
    static List<String> near(String coarseKind) {
        List<String> out = new ArrayList<>();
        for (String[] g : NEAR) {
            if (!java.util.Arrays.asList(g).contains(coarseKind)) continue;
            for (String k : g) if (!k.equals(coarseKind)) out.add(k);
        }
        return out;
    }

    private static boolean hasNearKind(Meaning m, String coarseKind) {
        for (String k : near(coarseKind)) if (hasCoarseKind(m, k)) return true;
        return false;
    }

    /** German articles and their inflected forms: the article's own entry (den, dem, des → der; einem → ein). */
    private static final java.util.Map<String, String> ARTICLES = new java.util.HashMap<>();

    static {
        for (String a : new String[]{"den", "dem", "des", "denen", "deren", "dessen"}) ARTICLES.put(a, "der");
        for (String a : new String[]{"eine", "einen", "einem", "einer", "eines"}) ARTICLES.put(a, "ein");
    }

    /**
     * The forms to explain a word under when its own entry is of another kind than the translation (see
     * {@link #text}): the verb of "to go", a German noun typed in small letters with its capital, an article's
     * own form, then the dictionary forms (at most three).
     */
    private static List<String> kindForms(Lookup l, Resolver r, String w) {
        List<String> out = new ArrayList<>();
        String low = w.toLowerCase(Locale.ROOT);
        if (l.source == Lang.EN && low.startsWith("to ") && low.length() > 4 && !low.substring(3).contains(" ")) out.add(low.substring(3));
        if (l.source == Lang.DE && !w.contains(" ")) {
            if (Character.isLowerCase(w.charAt(0)) && r.nouns != null && r.nouns.exact(Compounds.capital(w)) != null)
                out.add(Compounds.capital(w));
            if (ARTICLES.containsKey(low)) out.add(ARTICLES.get(low));
        }
        if (!w.contains(" ")) for (String b : lemmas(l, r, w)) if (!b.equals(w) && !out.contains(b)) out.add(b);
        return out.size() > 3 ? out.subList(0, 3) : out;
    }

    /** Whether a meaning has explanations of the word kind {@code kind} ("adjective"). */
    private static boolean hasKind(Meaning m, String kind) {
        for (Meaning.Sense s : m.senses) if (s.pos != null && s.pos.toLowerCase(Locale.ROOT).equals(kind)) return true;
        return false;
    }

    /**
     * The dictionary forms to look an inflected word up under ({@link Resolver#bases}), the one the translation
     * is of first: the service's own base form (gleiche translated as "same": gleich), then a form the built-in
     * dictionaries pair with the translation (gleich lists "equal"; "same" lists gleich), then the others.
     */
    static List<String> lemmas(Lookup l, Resolver r, String w) {
        List<String> bs = new ArrayList<>(r.bases(w, l.source));
        if (l.source == Lang.FA) return bs;
        List<String> first = new ArrayList<>(), paired = new ArrayList<>(), rest = new ArrayList<>();
        String bf = l.baseForm == null ? "" : Text.clean(l.baseForm);
        if (!bf.isEmpty() && !bf.equalsIgnoreCase(w) && !bf.contains(" ")) {
            // the service's own spelling wins: kleines → klein, not the noun Klein
            String hit = bf;
            boolean small = Character.isLowerCase(bf.charAt(0)) && Character.isLowerCase(w.charAt(0));
            if (!bs.contains(bf) && !small) for (String b : bs) if (b.equalsIgnoreCase(bf)) hit = b;
            first.add(hit);
        }
        for (String b : bs) {
            if (!first.isEmpty() && b.equalsIgnoreCase(first.get(0))) continue;
            (pairedWithTranslation(l, r, b) ? paired : rest).add(b);
        }
        first.addAll(paired);
        first.addAll(rest);
        return first;
    }

    /** The built-in dictionaries pair the form with a translation shown: its entry lists it, or the translation's lists the form. */
    private static boolean pairedWithTranslation(Lookup l, Resolver r, String form) {
        Dict own = l.source == Lang.DE ? r.deDict : r.enDict;
        Dict.Entry e = own == null ? null : own.find(form);
        if (e != null && !e.word.equalsIgnoreCase(form)) e = null;
        for (Lookup.Result x : l.results) {
            String t = Text.clean(x.text).toLowerCase(Locale.ROOT).replaceFirst("^(to|the|a|an|der|die|das) ", "");
            if (t.isEmpty() || t.contains(" ") && t.split(" ").length > 2) continue;
            if (e != null && lists(e.targets.get(x.lang), t)) return true;
            Dict od = x.lang == Lang.EN ? r.enDict : x.lang == Lang.DE ? r.deDict : null;
            Dict.Entry oe = od == null ? null : od.find(t);
            if (oe != null && oe.word.equalsIgnoreCase(t) && lists(oe.targets.get(l.source), form)) return true;
        }
        return false;
    }

    private static boolean lists(List<Lookup.Sense> senses, String word) {
        if (senses == null) return false;
        for (Lookup.Sense s : senses) for (String t : s.terms) if (Text.clean(t).equalsIgnoreCase(Text.clean(word))) return true;
        return false;
    }

    /**
     * An action or a quality (پوشیدن, put on, anziehen, beautiful): Wikipedia has no article on it, only on
     * something else of that name ("Wear": worn gears).
     */
    static boolean action(Lookup l, String w) {
        String k = coarse(mainKind(l));                 // "auxiliary verb" (würde) is a verb too
        return persianVerb(l) || phrasalVerb(l) || k.equals("verb") || k.equals("adjective")
                || l.source == Lang.DE && Character.isLowerCase(w.charAt(0)) && isGermanInfinitive(w);
    }

    private static boolean isAdjective(Meaning m, Lookup l) {
        String k = mainKind(l);
        if (!k.isEmpty()) return k.startsWith("adj");
        return !m.senses.isEmpty() && "Adjective".equals(m.senses.get(0).pos);
    }

    /** The explanations of the word's main kind first (beautiful: "pleasing to the eye" before "a beautiful person"). */
    static void mainKindFirst(Meaning m, Lookup l) {
        // a phrasal verb (put on) and its chosen meaning (wear) are actions: the verb's explanations first
        kindFirst(m, phrasalVerb(l) ? "verb" : mainKind(l));
    }

    private static void kindFirst(Meaning m, String k) {
        if (k.isEmpty() || m.senses.isEmpty()) return;
        List<Meaning.Sense> yes = new ArrayList<>(), no = new ArrayList<>();
        String ck = coarse(k);
        for (Meaning.Sense x : m.senses) (coarse(x.pos).equals(ck) ? yes : no).add(x);
        // none of that kind: the nearest kind that it has (a particle: the adverb, not the noun "a no vote")
        if (yes.isEmpty()) for (String n : near(ck)) {
            if (!hasCoarseKind(m, n)) continue;
            no.clear();
            for (Meaning.Sense x : m.senses) (coarse(x.pos).equals(n) ? yes : no).add(x);
            break;
        }
        if (yes.isEmpty() || no.isEmpty() || m.senses.get(0) == yes.get(0)) return;
        m.senses.clear();
        m.senses.addAll(yes);
        m.senses.addAll(no);
    }

    /**
     * A Persian infinitive (پوشیدن, رفتن, روشن کردن) whose English is an action ("wearing", "to go", a verb
     * among its meanings) — not a noun that only ends the same way (بدن, گردن).
     */
    static boolean persianVerb(Lookup l) {
        if (l.source != Lang.FA) return false;
        String w = Text.clean(l.query);
        if (w.length() < 3 || !(w.endsWith("دن") || w.endsWith("تن"))) return false;
        for (Lookup.Result r : l.results) {
            if (r.lang != Lang.EN) continue;
            String e = Text.clean(r.text).toLowerCase(Locale.ROOT);
            if (e.startsWith("to ") || e.endsWith("ing") && !e.contains(" ")) return true;
            for (Lookup.Sense s : r.senses) if (s.pos != null && s.pos.toLowerCase(Locale.ROOT).startsWith("verb")) return true;
        }
        return false;
    }

    private static boolean isVerb(Meaning m, Lookup l) {
        if (persianVerb(l)) return true;
        if (!m.senses.isEmpty()) return "Verb".equals(m.senses.get(0).pos);
        for (Lookup.Result r : l.results)
            if (!r.senses.isEmpty() && r.senses.get(0).pos.toLowerCase(Locale.ROOT).startsWith("verb")) return true;
        return false;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }

    /** True when the main meaning is a noun. */
    static boolean isNoun(Meaning m) {
        return !m.senses.isEmpty() && "Noun".equals(m.senses.get(0).pos);
    }

    /** Family words that are in the word list, most frequent first. */
    static List<String> common(List<String> words, Words list, int max) {
        List<String> out = new ArrayList<>();
        if (list == null) {
            for (String w : words) if (out.size() < max) out.add(w);
            return out;
        }
        List<String> known = new ArrayList<>();
        for (String w : words) if (!w.contains(" ") && list.known(w)) known.add(w);
        known.sort((a, b) -> Integer.compare(list.rank(a), list.rank(b)));
        for (String w : known) if (out.size() < max) out.add(w);
        return out;
    }
}
