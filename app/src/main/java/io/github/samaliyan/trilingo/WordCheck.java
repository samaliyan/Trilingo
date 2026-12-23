package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Whether a typed word is a word at all. The translation service answers everything: a word it does not know it
 * writes in Persian letters by its sound (isch → ایش, nain → ناین), reads as another word (dange → خطر) or as a
 * language nobody here learns (kumm: Estonian). Such an answer is no meaning. It is told apart by what knows the
 * word: the word lists, the German nouns, the built-in dictionary, and the service's own dictionary entries and
 * definitions.
 * A word none of them has is not translated; the closest words are offered instead.
 */
final class WordCheck {
    private WordCheck() {
    }

    /** The built-in lists, as the app and the lookup audit hold them. */
    interface Lists {
        Words words(Lang l);

        Nouns nouns();

        Dict dict(Lang l);

        Resolver resolver();
    }

    /** A list word this rare, typed small, that the service only sounds out, is taken for junk in the list. */
    private static final int RARE = 15000;
    /** How many words are offered for a word that is none. */
    static final int OFFERED = 4;

    /**
     * True when {@code first}, the service's first answer for one typed German or English word, is no meaning to show or
     * to keep: nothing knows the word ({@link #unlisted}). MyMemory and the phone give one word without kinds or
     * explanations for every word, right ones too (googeln, Mechatroniker): of theirs, only an answer that repeats the
     * word or its sound (isch → Ish) says that they do not know it either.
     */
    static boolean notAWord(Lookup first, Resolver.Prepared prep, Lists lists) {
        if (!unlisted(first, prep, lists)) return false;
        String q = asTyped(first.query, prep);
        return Services.NAMES[Services.GOOGLE].equals(first.service) || rudeAnswer(first, q)
                || onlySound(first, q, lists.words(Lang.EN), lists.words(Lang.DE));
    }

    /**
     * Outside the Translate page (a card's meaning looked up later, a word tapped in a text or a photo): no meaning to
     * keep, for the text is given back, or it is what a service made of a word nothing knows (kumm: "come on"). Such a
     * guess is shown only with a note that says so, and never saved.
     */
    static boolean noMeaning(Lookup l, Lists lists) {
        return Answers.echoes(l) || unlisted(l, null, lists);
    }

    /** A guess that is worth to be shown with that note; one that says the word again, or its sound, is not. */
    static boolean showsGuess(Lookup l, Lists lists) {
        return !Answers.echoes(l) && unlisted(l, null, lists) && !notAWord(l, null, lists);
    }

    /** No dictionary entry comes with {@code first}, and nothing built in knows the one typed German or English word. */
    static boolean unlisted(Lookup first, Resolver.Prepared prep, Lists lists) {
        if (first == null || lists == null || first.source == null || first.source == Lang.FA) return false;
        if (prep != null && (prep.split != null || prep.corrected || prep.number >= 0 || prep.decimal != null)) return false;
        String q = asTyped(first.query, prep);
        if (!oneLatinWord(q) || Names.is(q)) return false;
        for (Lookup.Result r : first.results) if (!r.senses.isEmpty()) return false;
        Words en = lists.words(Lang.EN), de = lists.words(Lang.DE);
        // the lists are still loading: nothing is judged
        if (en == null || de == null) return false;
        for (Lang l : new Lang[]{Lang.DE, Lang.EN}) {
            Dict d = lists.dict(l);
            if (d != null && d.find(q) != null) return false;
        }
        Resolver r0 = lists.resolver();
        if (r0 != null && r0.offlineBase(q, null, 0) != null) return false;
        boolean listed = Spelling.known(en, q) || Spelling.known(de, q)
                || lists.nouns() != null && lists.nouns().lookup(q) != null;
        // a rare real word the lists lack (quokka): the service explains it
        // (a vulgar answer is junk even then: kumm is "defined" in German, and translated cum)
        boolean guess = (!first.defined() || rudeAnswer(first, q)) && !madeVerb(q, de);
        // listed only far down, typed small, and the answer is just its sound (isch → Ish · ایش); a rare word the
        // service explains is one (quokka), and so is an English one (festivals: German "Festivals")
        if (listed) guess = !first.defined() && Character.isLowerCase(q.charAt(0)) && !Spelling.known(en, q) && !common(de, q)
                && !madeVerb(q, de) && onlySound(first, q, en, de);
        // made of words the lists have (Käsespätzle, armrest), or one letter beside such a word: it may be a name or a
        // word the lists lack (Lufthansa, blockchain), and the service's answer is shown (asked last: it is slow)
        return guess && (r0 == null || !r0.englishParts(q) && (r0.compounds == null || !r0.compounds.nearly(q)));
    }

    /** A vulgar English or German answer for a word that is none itself. */
    private static boolean rudeAnswer(Lookup l, String q) {
        if (Spelling.rude(q)) return false;
        for (Lookup.Result r : l.results) if (Spelling.rude(Text.clean(r.text))) return true;
        return false;
    }

    /** {@code query} in the case it was typed (the resolver may have capitalised it). */
    static String asTyped(String query, Resolver.Prepared prep) {
        String q = Text.clean(query);
        return prep != null && prep.typed != null && prep.typed.equalsIgnoreCase(q) ? prep.typed : q;
    }

    private static boolean oneLatinWord(String q) {
        if (q.length() < 2) return false;
        for (int i = 0; i < q.length(); i++) {
            char c = q.charAt(i);
            if (!Character.isLetter(c) && c != '-' && c != '\'' && c != '’') return false;
        }
        return !Text.hasPersian(q);
    }

    /** A separable or prefixed verb the lists lack (anräumen), a real word. */
    private static boolean madeVerb(String q, Words de) {
        String t = q.toLowerCase(Locale.ROOT);
        if (!t.endsWith("n")) return false;
        for (String p : Phrasal.PREFIXES)
            if (t.startsWith(p) && t.length() > p.length() + 3 && de.known(t.substring(p.length()))) return true;
        return false;
    }

    private static boolean common(Words w, String q) {
        int r = w.rank(q);
        return r >= 0 && r < RARE;
    }

    /** Every English or German answer is the typed word again, or one of its near spellings. */
    private static boolean onlySound(Lookup l, String q, Words en, Words de) {
        boolean any = false;
        for (Lookup.Result r : l.results) {
            if (r.lang == Lang.FA) continue;
            String t = Text.clean(r.text);
            any = true;
            if (Text.key(t).equals(Text.key(q)) || romanized(t).equals(romanized(q))) continue;
            if (t.contains(" ") || Spelling.distance(r.lang, q.toLowerCase(Locale.ROOT), t.toLowerCase(Locale.ROOT), 1.0) > 1.0)
                return false;
        }
        return any;
    }

    /** A word as another language spells the same sounds (isch: Ish). */
    private static String romanized(String s) {
        String x = s.toLowerCase(Locale.ROOT).replace("sch", "sh").replace("ß", "ss").replace('w', 'v').replace('ä', 'e');
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < x.length(); i++) if (i == 0 || x.charAt(i) != x.charAt(i - 1)) b.append(x.charAt(i));
        return b.toString();
    }

    /**
     * The words to offer for a word that is none, the likeliest first: what the service itself suggests, then
     * the closest of the German and English lists (of the chosen language only, when one is chosen). A word
     * with a capital may be a name: only close German words are offered for it.
     */
    static List<Spelling.Candidate> near(String typed, Lang forced, String serviceFix, Lists lists) {
        String q = Text.clean(typed);
        boolean capital = !q.isEmpty() && Character.isUpperCase(q.charAt(0));
        Lang[] langs = forced != null ? new Lang[]{forced} : capital ? new Lang[]{Lang.DE} : new Lang[]{Lang.DE, Lang.EN};
        List<Spelling.Candidate> all = new ArrayList<>();
        for (Lang l : langs) {
            Words w = lists.words(l);
            if (w != null) all.addAll(Spelling.evenIfListed(w, q, OFFERED));
        }
        all.sort((a, b) -> Double.compare(a.cost, b.cost));
        List<Spelling.Candidate> out = new ArrayList<>();
        if (serviceFix != null && !serviceFix.isEmpty() && !Text.key(serviceFix).equals(Text.key(q))
                && !Spelling.rude(serviceFix)) out.add(new Spelling.Candidate(serviceFix, 0));
        double most = all.isEmpty() ? 0 : Math.min(all.get(0).cost + 0.8, capital ? 1.45 : Double.MAX_VALUE);
        for (Spelling.Candidate c : all) {
            boolean dup = false;
            for (Spelling.Candidate o : out) dup |= o.word.equalsIgnoreCase(c.word);
            if (!dup && c.cost <= most && out.size() < OFFERED) out.add(c);
        }
        return out;
    }

    /**
     * The word to translate at once ("Showing results for …") instead of the typed one, or null: only a typo
     * that hardly allows another reading. A short word has many neighbours (kumm: komm, Kamm, cook), so there
     * it takes a very close one (gutt → gut).
     */
    static String sure(String typed, List<Spelling.Candidate> near, String serviceFix) {
        if (near.isEmpty()) return null;
        Spelling.Candidate best = near.get(0);
        if (serviceFix != null && !serviceFix.isEmpty() && best.word.equalsIgnoreCase(serviceFix)) return best.word;
        int length = Text.clean(typed).length();
        if (length < 4) return null;
        // typed with a capital it may be a name (Becker is no Bäcker, Kassel no Kessel): only a plain slip is mended
        if (Character.isUpperCase(Text.clean(typed).charAt(0)) && !slip(Text.clean(typed), best.word)) return null;
        if (length < 6) return best.cost < 0.65 ? best.word : null;
        if (best.cost < 0.85) return best.word;
        // a longer word: the closest one, when no other word comes near (its own forms do not count)
        if (best.cost >= 1.35) return null;
        String b = best.word.toLowerCase(Locale.ROOT);
        for (int i = 1; i < near.size(); i++) {
            String o = near.get(i).word.toLowerCase(Locale.ROOT);
            if (!o.startsWith(b) && !b.startsWith(o)) return near.get(i).cost - best.cost >= 0.25 ? best.word : null;
        }
        return best.word;
    }

    /**
     * Whether the answer for {@code word} may be shown in place of the one for the typed text ("Showing results for
     * …"): not for one word typed with a capital, which may be a name, unless it is a plain slip or the service itself
     * corrects it so.
     */
    static boolean mayReplace(String typed, String word, String serviceFix) {
        String t = Text.clean(typed);
        return t.isEmpty() || t.contains(" ") || !Character.isUpperCase(t.charAt(0)) || word.equalsIgnoreCase(serviceFix) || slip(t, word);
    }

    /**
     * The German word meant by a slip of it that the service took for English and put right in its German answer
     * (arbeitsvertag → "Arbeitsvertrag"), else null: a noun of the lists or a compound of their words, a letter or so
     * from the typed text, which is no English word: none of the lists, of two of their words, or that the service
     * explains (clarinettist; only the first service does).
     */
    static String germanSlip(Lookup l, String typed, Lists lists) {
        String q = Text.clean(typed);
        Lookup.Result r = l == null || l.source != Lang.EN || l.defined() || !Services.NAMES[Services.GOOGLE].equals(l.service) ? null : l.result(Lang.DE);
        Words en = lists.words(Lang.EN), de = lists.words(Lang.DE);
        Resolver r0 = lists.resolver();
        if (r == null || q.length() < 7 || !oneLatinWord(q) || en == null || de == null || r0 == null || Spelling.known(en, q) || Names.is(q)) return null;
        String g = Text.clean(r.text).replaceFirst("^(der|die|das) ", "");
        if (!oneLatinWord(g) || !Character.isUpperCase(g.charAt(0)) || g.equalsIgnoreCase(q)
                || q.equalsIgnoreCase(g + "s")                      // an English plural (wintersports)
                || Spelling.distance(Lang.DE, q.toLowerCase(Locale.ROOT), g.toLowerCase(Locale.ROOT), 1) > 1) return null;
        Compounds.Split s = r0.compounds == null ? null : r0.compounds.split(g);
        boolean word = de.known(g) || lists.nouns() != null && lists.nouns().lookup(g) != null || s != null && !s.corrected;
        return word && !r0.englishParts(q) ? g : null;
    }

    /** The app's own correction {@code hint} put first among the words offered, with how far it is from the typed word. */
    static void offer(List<Spelling.Candidate> near, String typed, String hint) {
        near.removeIf(c -> c.word.equalsIgnoreCase(hint));
        near.add(0, new Spelling.Candidate(hint, Math.min(1.3, Spelling.distance(Lang.DE, Text.clean(typed).toLowerCase(Locale.GERMAN),
                hint.toLowerCase(Locale.GERMAN), 3))));
    }

    /**
     * Whether the noun {@code word} typed as {@code typed} is a slip of the finger: a letter left out (Wohnug), two
     * swapped (Regenschrim), umlauts or ß not typed, or a letter too many inside a longer word (Termien). A letter
     * put for another, or one doubled, makes names (Schmitt, Pfeiffer), so that one is only offered.
     */
    private static boolean slip(String typed, String word) {
        if (typed.length() < 6 || word.isEmpty() || !Character.isUpperCase(word.charAt(0))) return false;
        String t = Words.fold(Lang.DE, typed), w = Words.fold(Lang.DE, word);
        if (t.equals(w)) return true;
        int i = 0, n = Math.min(t.length(), w.length()), j = 0;
        while (i < n && t.charAt(i) == w.charAt(i)) i++;
        while (j < n - i && t.charAt(t.length() - 1 - j) == w.charAt(w.length() - 1 - j)) j++;
        if (w.length() == t.length() + 1) return i + j >= t.length();
        if (w.length() == t.length()) return i + j == t.length() - 2 && t.charAt(i) == w.charAt(i + 1) && t.charAt(i + 1) == w.charAt(i);
        return w.length() == t.length() - 1 && typed.length() >= 7 && i + j >= w.length() && i < t.length() - 1
                && t.charAt(i) != t.charAt(i - 1);
    }
}
