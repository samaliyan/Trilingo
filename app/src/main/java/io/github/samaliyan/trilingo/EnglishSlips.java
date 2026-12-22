package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mistakes learners of English make often and that have no right reading in the pattern looked for: He work in a bank,
 * I didn't went, a apple, I want go home, Where you live? Each rule asks for the whole pattern with its surroundings
 * (did he work, make it work, I suggest he work are right) and is silent about anything else. Pure Java (tested).
 */
final class EnglishSlips {
    private EnglishSlips() { }

    private static final Pattern TOKEN = Pattern.compile("[A-Za-z]+(?:['-][A-Za-z]+)*|[0-9]+(?:[.,:][0-9]+)*|[^\\sA-Za-z0-9]");
    /** Verbs whose plain form is surely meant as a verb after a subject. */
    private static final Set<String> COMMON = LearnerCheck.set("go", "come", "live", "work", "love", "like", "want", "need", "have", "know", "think",
            "speak", "talk", "say", "tell", "see", "look", "watch", "hear", "listen", "eat", "drink", "sleep", "cook", "play", "study", "learn", "teach",
            "buy", "sell", "make", "do", "take", "give", "get", "help", "write", "use", "open", "close", "start", "begin", "stop", "finish", "try", "ask",
            "answer", "call", "wait", "walk", "drive", "run", "travel", "visit", "meet", "stay", "leave", "arrive", "wear", "wash", "clean", "pay", "send",
            "bring", "find", "feel", "hope", "enjoy", "prefer", "hate", "understand", "remember", "forget", "believe", "mean", "seem", "become", "keep",
            "show", "smoke", "swim", "dance", "sing", "rain", "snow", "spend", "win", "lose", "grow", "build", "break", "move", "carry", "sit", "stand",
            "explain", "agree", "miss", "worry", "change", "happen", "depend", "return", "receive", "fly", "fall");
    private static final String FAMILY = "sister|brother|mother|father|mum|mom|dad|wife|husband|son|daughter|friend|boss|teacher|uncle|aunt|neighbour|neighbor"
            + "|cousin|grandmother|grandfather|colleague|girlfriend|boyfriend|roommate";
    private static final String AUX = "do|does|did|don't|doesn't|didn't|can|can't|cannot|could|couldn't|will|won't|would|wouldn't|shall|should|shouldn't|must|mustn't"
            + "|may|might|let|let's|lets|make|makes|made|help|helps|helped|see|saw|hear|heard|watch|watched|have|had|having|than|nor|neither|either|and|or|both|not|to";
    /** Words that take the plain form in formal English: I suggest he work, It is important that she have …. */
    private static final Pattern SUBJUNCTIVE = Pattern.compile("(?i)\\b(suggest|recommend|insist|demand|propos|request|require|ask(ed|s)?\\b|order|urge|advis|important|essential"
            + "|necessary|vital|crucial|imperative|wish|rather|lest|whether|god|long live|better (if |that )?(he|she|it)|advice|motion|decree|stipulat|instruct|command|plead|beg(ged)?\\b|pray(ed)? (that )?(he|she|it)|condition|(rule|idea|aim|plan|deal) is that)");

    private static List<LearnerCheck.Tok> tokens(String s, int at) {
        List<LearnerCheck.Tok> out = new ArrayList<>();
        Matcher m = TOKEN.matcher(s);
        while (m.find()) out.add(new LearnerCheck.Tok(m.group(), m.start() + at));
        return out;
    }

    /** One sentence of the text; {@code at}: where it starts, {@code alone}: nothing else in the text. */
    static void check(String sentence, int at, boolean alone, List<Exercises.Issue> out) {
        List<LearnerCheck.Tok> t = tokens(sentence.replace('’', '\''), at);
        if (t.isEmpty()) return;
        for (int i = 0; i < t.size(); i++) {
            thirdPerson(sentence, t, i, out);
            afterDo(t, i, out);
            afterModal(t, i, out);
            agree(t, i, out);
            article(t, i, out);
            amounts(t, i, out);
            plurals(t, i, out);
            afterVerb(t, i, out);
            beInstead(t, i, out);
            participle(t, i, out);
            compare(t, i, out);
            prepositions(t, i, out);
            embedded(t, i, out);
        }
        order(sentence, at, t, alone, out);
        future(t, out);
        pastTime(sentence, t, out);
        noVerb(t, out);
    }

    private static String low(List<LearnerCheck.Tok> t, int i) {
        return i < 0 || i >= t.size() ? "" : t.get(i).low;
    }

    /** Punctuation, or the sentence's end. */
    private static boolean stop(List<LearnerCheck.Tok> t, int i) {
        return i < 0 || i >= t.size() || !Character.isLetterOrDigit(t.get(i).text.charAt(0));
    }

    /**
     * Whether the pronoun at {@code i} starts a clause: nothing or a comma before it, or because, when, I think …. After
     * a noun it may start a clause without „that“ (The car we had was red, The clothes I don't want go to charity).
     */
    private static boolean opens(List<LearnerCheck.Tok> t, int i) {
        return stop(t, i - 1) || low(t, i - 1).equals("and") && stop(t, i - 2)
                || low(t, i - 1).matches("because|when|if|but|so|while|then|although|though|unless|until|think|thinks|thought|know|says?|said|hope|believe|where|now|today|yesterday|sometimes");
    }

    /** Whether the subject right before {@code i} is a pronoun or my brother, his mother … that starts its clause. */
    private static boolean subject(List<LearnerCheck.Tok> t, int i) {
        return low(t, i - 1).matches("i|you|he|she|it|we|they") && opens(t, i - 1)
                || low(t, i - 1).matches(FAMILY) && low(t, i - 2).matches("my|his|her|our|your|their") && opens(t, i - 2);
    }

    private static boolean base(String w) {
        return COMMON.contains(w);
    }

    private static String fit(String was, String to) {
        return Character.isUpperCase(was.charAt(0)) ? Character.toUpperCase(to.charAt(0)) + to.substring(1) : to;
    }

    private static void add(List<Exercises.Issue> out, LearnerCheck.Tok a, LearnerCheck.Tok b, String fix, String rule, String en, String fa) {
        out.add(LearnerCheck.issue(a, b, fit(a.text, fix), rule, en, fa));
    }

    private static final String OFTEN = "always|often|usually|sometimes|never|really|also|rarely|still|only";

    // He work → works; She have → has; My father don't → doesn't; He always go
    private static void thirdPerson(String s, List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        int v;
        String w = low(t, i), before = low(t, i - 1);
        boolean start = stop(t, i - 1) && !before.matches("['\"-]");
        if (w.matches("i|you|we|they") && (start || before.matches("because|when|if|but|so|while")) && i + 1 < t.size()) {
            // We has → have, They doesn't → don't, You was → were, I is → am
            String x = low(t, i + 1), to = x.equals("has") ? "have" : x.equals("hasn't") ? "haven't" : x.equals("doesn't") ? "don't"
                    : w.equals("i") ? (x.matches("is|are") ? "am" : null)
                    : x.matches("is|am") ? "are" : x.equals("was") ? "were" : x.equals("isn't") ? "aren't" : x.equals("wasn't") ? "weren't" : null;
            if (to != null && t.get(i + 1).text.equals(x)) add(out, t.get(i + 1), t.get(i + 1), to, "EN_THIRD", "With „" + t.get(i).text + "“ the verb is „" + to + "“.",
                    "با «" + t.get(i).text + "» شکل درست فعل «" + to + "» است.");
            return;
        }
        if (w.matches("he|she|it")) {
            if (!start && !before.matches("because|when|if|but|so|while|where|what|that|then|yesterday|today|sometimes") || w.equals("it") && !start && !before.matches("because|when|if|but")) return;
            v = i + 1;
        } else if (w.matches("my|his|her|our|your|their") && start) {
            int k = i + 1;
            if (low(t, k).matches("older|younger|little|big|best|elder|old")) k++;
            if (!low(t, k).matches(FAMILY)) return;
            v = k + 1;
        } else return;
        String who = t.get(v - 1).text;
        boolean often = low(t, v).matches(OFTEN);
        if (often) v++;
        if (v >= t.size()) return;
        String x = low(t, v);
        LearnerCheck.Tok x0 = t.get(v);
        // He is tired and he sleep: and is not among the words before; a question or a wish has the plain form
        if (SUBJUNCTIVE.matcher(s).find() || i > 0 && low(t, 0).matches(AUX) && !start) return;
        if (x.equals("don't")) {
            if (low(t, v + 1).matches("[a-z]+")) add(out, x0, x0, "doesn't", "EN_THIRD", "After he, she, it use „doesn't“, not „don't“.",
                    "بعد از he، she و it «doesn't» می‌آید، نه «don't».");
            return;
        }
        if (!base(x) || !x0.text.equals(x)) return;
        // He need not come, He need only ask: need as a modal has no -s
        if (x.equals("need") && (low(t, v + 1).matches("not|only|never|hardly|be") || base(low(t, v + 1)))) return;
        // My brother love songs …: with a noun, no other verb may follow (My sister work is hard: not said)
        if (!w.matches("he|she|it")) {
            for (int k = v + 1; k < t.size() && !stop(t, k); k++) if (low(t, k).matches("is|are|was|were|has|had|will|can|would|does|did")) return;
            if (x.matches("call|visit|work|look|walk|change|play|answer|help|talk|start") && !low(t, v + 1).matches("in|at|me|us|you|him|her|them|the|a|an|for|with|my|every|very|hard|on|football|to|english|german|here|there")) return;
        }
        if (past(t)) return;                                                                      // Yesterday he go: the past is meant
        String to = EnglishVerbs.third(x);
        add(out, x0, x0, to, "EN_THIRD", "In the present, he, she and it take a verb with -s: „" + who + " " + (often ? low(t, v - 1) + " " : "") + to + "“.",
                "در زمان حال ساده، فعل بعد از he، she و it یک s می‌گیرد: «" + who + " " + (often ? low(t, v - 1) + " " : "") + to + "».");
    }

    private static boolean past(List<LearnerCheck.Tok> t) {
        for (int k = 0; k < t.size(); k++) {
            if (low(t, k).matches("yesterday|ago")) return true;
            if (low(t, k).equals("last") && low(t, k + 1).matches("week|month|year|night|weekend|summer|winter|spring|autumn|.*day")) return true;
        }
        return false;
    }

    /** The plain form of a word that is surely a past or an -s form of a common verb; null otherwise. */
    private static String plain(String x) {
        if (x.matches("found|lay|wound|ground|bound|tired|bored|interested|married|excited|worried|scared|used|supposed|allowed|born|lost|gone|done|fell|left-|need|felt|does|cost|costs|rose|bore")
                && !x.equals("felt")) return null;
        String l = EnglishVerbs.knownLemma(x);
        if (l == null) {
            l = EnglishVerbs.lemma(x);
            if (l == null || l.equals(x) || !base(l)) return null;
        }
        if (l.equals("be") || l.equals(x)) return null;
        return x.equals(EnglishVerbs.past(l)) || x.equals(EnglishVerbs.third(l)) ? l : null;
    }

    // I didn't went → go; Does she likes → like; Did you went; doesn't stops
    private static void afterDo(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i);
        int v;
        if (w.matches("don't|doesn't|didn't")) {
            v = i + 1;
            if (low(t, v).matches("really|even|always|usually|often|i|you|he|she|it|we|they")) v++;
        } else if (w.matches("do|does|did") && low(t, i + 1).equals("not")) v = i + 2;
        else if (w.matches("do|does|did") && low(t, i + 1).matches("i|you|he|she|it|we|they") && (stop(t, i - 1) || low(t, i - 1).matches("what|where|when|why|how|who"))) v = i + 2;
        else return;
        if (v >= t.size()) return;
        String x = low(t, v), l = x.equals("saw") ? "see" : x.equals("got") && !w.startsWith("did") ? "have" : plain(x);
        // Did he saw the board in half?
        if (x.equals("saw")) for (int k = v; k < t.size(); k++) if (low(t, k).matches("wood|boards?|planks?|logs?|trees?|branch(es)?|half|pieces")) return;
        for (int k = 0; k < i; k++) if (low(t, k).startsWith("wish")) return;                      // I wish I didn't said: hadn't is meant
        // Did you had ever seen: more than this verb is wrong
        if (x.equals("had") && (stop(t, v + 1) || low(t, v + 1).matches("ever|been|to") || EnglishVerbs.irregularPast(low(t, v + 1)) != null)) return;
        if (w.equals("do") && !x.equals("likes") && !low(t, i + 1).equals("not") && !x.equals(l == null ? "" : EnglishVerbs.past(l))) l = null;
        // What he did left us speechless; Do you has …; a noun in -s (doesn't cats …)
        if (l == null || w.matches("do|does|did") && low(t, i - 1).matches("he|she|it|we|they|i|you") && !low(t, i + 1).equals("not") || !t.get(v).text.equals(x)) return;
        if (w.startsWith("do") && !w.startsWith("does") && !w.startsWith("don") && low(t, i + 1).equals("you") && x.matches("liked|wanted")) return;
        if (x.equals("got") && l.equals("have"))
            add(out, t.get(v), t.get(v), l, "EN_DO", "„" + w + " got“ mixes two ways to say it: „" + w + " have“, or „" + (w.equals("doesn't") ? "hasn't" : w.equals("don't") ? "haven't" : w.equals("does") ? "has" : "have") + " got“.",
                    "«" + w + " got» درست نیست: یا با have («" + w + " have») یا با have got بدون do.");
        else add(out, t.get(v), t.get(v), l, "EN_DO", "After „" + w + "“ the verb has its plain form: „" + l + "“.",
                "بعد از «" + w + "» فعل به شکل ساده می‌آید: «" + l + "».");
    }

    // She can sings → sing; I must to go → must go; I can swimming; Can you to help me
    private static void afterModal(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String m = low(t, i);
        if (!m.matches("can|can't|cannot|could|couldn't|will|won't|would|wouldn't|should|shouldn't|must|mustn't|might|may")) return;
        String x = low(t, i + 1);
        // not The best you can is good enough, They will can the tomatoes
        boolean subject = low(t, i - 1).matches("i|you|he|she|it|we|they") && !low(t, i - 2).matches("and|than|as") && (opens(t, i - 1) || !x.matches("is|are"))
                && !(x.equals("can") && low(t, i + 2).matches("the|some|these|them|our|my"));
        if (i + 1 >= t.size()) return;
        LearnerCheck.Tok x0 = t.get(i + 1);
        if (subject && m.matches("will|won't") && x.equals("can")) {
            add(out, t.get(i), x0, m + " be able to", "EN_MODAL", "Two verbs like „will“ and „can“ cannot follow each other: „" + m + " be able to“.",
                    "دو فعل مثل will و can پشت سر هم نمی‌آیند: «" + m + " be able to».");
            return;
        }
        if (subject) {
            String l = x.matches("is|are|am") ? "be" : x.equals("has") ? "have" : plain(x);
            boolean ing = false;
            if (l == null && x.endsWith("ing") && x.length() > 4) {
                String b = EnglishVerbs.lemma(x);
                if (b != null && base(b) && x.equals(EnglishVerbs.ing(b))) {
                    l = b;
                    ing = true;
                }
            }
            // can/could + a past form may be meant as "could have …": only -s, -ing and be
            if (l != null && (ing || x.matches("is|are|am") || x.equals(EnglishVerbs.third(l))) && !stop(t, i + 1)) {
                List<String> r = new ArrayList<>();
                r.add(l);
                if (ing) r.add("be " + x);
                out.add(new Exercises.Issue(x0.start, x0.end - x0.start, "After „" + m + "“ the verb has its plain form: „" + m + " " + l + "“" + (ing ? ", or „" + m + " be " + x + "“" : "") + ".",
                        r, LearnerCheck.PREFIX + "EN_MODAL",
                        "بعد از «" + m + "» فعل به شکل ساده می‌آید: «" + m + " " + l + "»" + (ing ? " یا «" + m + " be " + x + "»" : "") + "."));
                return;
            }
            // I must to go; not "I'll do what I can to help"
            if (x.equals("to") && base(low(t, i + 2)) && stop(t, i - 2) && !m.matches("will|would|may")) {
                String v = low(t, i + 2);
                add(out, x0, t.get(i + 2), v, "EN_MODAL", "After „" + m + "“ there is no „to“: „" + m + " " + v + "“.",
                        "بعد از «" + m + "» دیگر to نمی‌آید: «" + m + " " + v + "».");
            }
        } else if (stop(t, i - 1) && m.matches("can|could|will|would|should|must") && x.matches("you|i|he|she|we|they") && low(t, i + 2).equals("to") && base(low(t, i + 3))) {
            String v = low(t, i + 3);
            add(out, t.get(i + 2), t.get(i + 3), v, "EN_MODAL", "After „" + m + "“ there is no „to“: „" + m + " " + x + " " + v + "“.",
                    "بعد از «" + m + "» دیگر to نمی‌آید: «" + m + " " + x + " " + v + "».");
        }
    }

    // I am agree → I agree; She is not agree → doesn't agree
    private static void agree(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i);
        boolean one = w.matches("i'm|we're|you're|they're|he's|she's");
        int k = one ? i + 1 : i + 2;
        if (!one && !(w.matches("i|we|you|they|he|she") && low(t, i + 1).matches("am|are|is"))) return;
        boolean not = low(t, k).equals("not");
        if (not) k++;
        String how = low(t, k).matches("totally|completely|also|fully") ? low(t, k++) : null;
        if (!low(t, k).equals("agree")) return;
        String who = one ? w.substring(0, w.indexOf('\'')) : w;
        boolean he = who.matches("he|she");
        String verb = not ? (he ? "doesn't " : "don't ") + (how == null ? "" : how + " ") + "agree" : (how == null ? "" : how + " ") + (he ? "agrees" : "agree");
        String subject = one ? t.get(i).text.substring(0, w.indexOf('\'')) : t.get(i).text;
        add(out, t.get(i), t.get(k), subject + " " + verb, "EN_AGREE", "„agree“ is a verb: there is no am, is, are before it: „" + subject + " " + verb + "“.",
                "«agree» خودش فعل است و قبلش am، is و are نمی‌آید: «" + subject + " " + verb + "».");
    }

    /** Words in a vowel letter that start with a consonant sound (a university, a one-way street). */
    private static final Pattern CONSONANT = Pattern.compile("(uni(?!n|m|d)|us(e|a(ge|ble)|ual|ur|ing)|ut(il|en|er|op|ah)|euro|eul|euph|eu|ewe|ur(an|in|al|e|o|u)|uga|uvu|ubiq|unanim|ukul|ufo|uk|usa|once|one(?!r)|ouija).*");
    /** Words in h that start with a vowel sound. */
    private static final Pattern SILENT = Pattern.compile("(hour|honest|hono[u]?r|heir).*");
    private static final Set<String> H_WORDS = LearnerCheck.set("house", "home", "horse", "hand", "hat", "holiday", "hospital", "happy", "hard", "hot", "big", "healthy",
            "half", "heavy", "high", "huge", "helpful", "headache", "husband", "hobby", "head", "heart", "hill", "hole", "human", "hundred", "hamburger", "hairdresser");

    // a apple → an apple; an university → a university; a hour → an hour
    private static void article(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i);
        // not computer and language skills, dog, cat and fish food, pen and paper, book in hand
        if (w.matches("have|has|had|need|needs|bought|buy") && ONE.contains(low(t, i + 1)) && !low(t, i + 1).matches("room|word|man|child|person|lesson|film|egg|language|country") && low(t, i - 1).matches("i|you|he|she|we|they|" + FAMILY)
                && (low(t, i + 2).matches("[.!?;:]|") || low(t, i + 2).equals(",") && low(t, i + 3).matches("but|and|so|because|i|he|she|we|they|it") || low(t, i + 2).matches("but|in|at") && !low(t, i + 3).equals("hand")
                || low(t, i + 2).equals("and") && (stop(t, i + 4) && !low(t, i + 1).matches("pen|phone|book") || low(t, i + 3).matches("i|he|she|we|they|it")))) {
            // I have car → a car
            String c = low(t, i + 1), fix = ("aeiou".indexOf(c.charAt(0)) >= 0 ? "an " : "a ") + c;
            add(out, t.get(i + 1), t.get(i + 1), fix, "EN_ARTICLE", "One thing one can count needs „a“ or „an“: „" + fix + "“.", "اسم مفردِ قابل شمارش «a» یا «an» می‌خواهد: «" + fix + "».");
        }
        if (w.equals("the") && low(t, i + 1).matches("iran|germany|tehran|berlin|england|london|canada|france|austria|vienna|turkey|italy|spain|america|europe|persia") && Character.isUpperCase(t.get(i + 1).text.charAt(0))
                && (low(t, i + 2).matches("[.!?;]|") || low(t, i + 2).equals(",") && low(t, i + 3).matches("but|and|because|so|where|i|he|she|we|they|it") || stop(t, i - 1) && low(t, i + 2).matches("is|was|has"))) {
            String c = t.get(i + 1).text;
            add(out, t.get(i), t.get(i + 1), c, "EN_ARTICLE", "Cities and most countries have no „the“: „" + c + "“.", "نام شهرها و بیشتر کشورها the نمی‌گیرد: «" + c + "».");
        }
        if (!w.matches("an?") || i + 1 >= t.size()) return;
        LearnerCheck.Tok a = t.get(i), n = t.get(i + 1);
        String x = n.low;
        if (x.matches("advice|information|homework|furniture|luggage|equipment|news") && (a.text.equals("a") || a.text.equals("an") || stop(t, i - 1)) && (low(t, i + 2).matches("[.,!?;:]|") || after(t, i + 2))) {
            add(out, a, n, "some " + n.text, "EN_MUCH", "„" + x + "“ cannot be counted, so there is no „a“: „some " + x + "“.", "«" + x + "» قابل شمارش نیست و a نمی‌گیرد: «some " + x + "».");
            return;
        }
        // A as a letter, a grade or a note; initials and short forms (an FBI agent, an sms)
        if (a.text.equals("A") && i > 0 && !stop(t, i - 1) || a.text.equals("AN") || n.start != a.end + 1 || x.length() < 3 || !x.matches("[a-z-]+")) return;
        if (n.text.length() > 1 && Character.isUpperCase(n.text.charAt(1)) || x.matches("sms|mba|mri|nhs|fbi|xray|x-ray|led|lcd|ngo|hiv|mp|and|are|about|after|if|into|over|under|or|also|only|until|unless|even|e-.*|as|any|all"
                + "|before|becomes?|goes|takes|de[nmr]|dies.*|mein.*|dein.*|sein.*|unser.*")
                || !x.matches(".*[aeiouy].*") || x.matches("x[^aeiouy].*|.-.*|urls?|usb|ufos?|uk|eu|ui")) return;          // read letter by letter: an ssh key, a url
        boolean vowel = "aeiou".indexOf(x.charAt(0)) >= 0 ? !CONSONANT.matcher(x).matches() : SILENT.matcher(x).matches();
        // unified, unique: a; unimportant, uninteresting: an
        if (w.equals("a") == !vowel) return;
        if (w.equals("an") && x.startsWith("h") && !H_WORDS.contains(x)) return;                  // an historic: right for some
        if (w.equals("a") && !stop(t, i - 1) && low(t, i - 1).matches("vitamin|hepatitis|letter|plan|type|grade|class|group|the|an")) return;
        if (w.equals("an") && !vowel && x.matches("herb.*|homage|historic.*")) return;
        String to = w.equals("a") ? "an" : "a";
        add(out, a, n, to + " " + n.text, "EN_AN", "„" + n.text + "“ starts with a " + (vowel ? "vowel" : "consonant") + " sound, so: „" + to + " " + n.text + "“.",
                "«" + n.text + "» با صدای " + (vowel ? "مصوت" : "صامت") + " شروع می‌شود؛ پس «" + to + " " + n.text + "» درست است.");
    }

    private static final String MASS = "money|water|information|homework|furniture|luggage|advice|traffic|rice|bread|milk|sugar|news|music|energy|knowledge|equipment|research";
    private static final String MANY = "friends|people|books|cars|children|things|students|questions|problems|apples|words|mistakes|countries|cities|shops|tourists|houses|languages"
            + "|teachers|games|photos|pictures|clothes|men|women|animals|flowers|bottles|ideas|days|hours|brothers|sisters|cats|dogs|rooms|lessons|eggs|hobbies|times";
    private static final String AFTER = "in|on|at|for|to|and|but|because|here|there|today|now|from|with|every|this|when|if|so|as|or";
    private static final Set<String> ONE = LearnerCheck.set("brother", "sister", "book", "child", "friend", "car", "dog", "cat", "house", "problem", "question", "student",
            "teacher", "apple", "bottle", "language", "city", "country", "ticket", "picture", "letter", "son", "daughter", "cousin", "bag", "chair", "table", "room",
            "word", "mistake", "idea", "job", "shop", "person", "man", "woman", "colleague", "neighbour", "egg", "pen", "phone", "computer", "lesson", "exam", "film");

    /** A word after which the noun before it is no part of a longer one (not: a news and media company). */
    private static boolean after(List<LearnerCheck.Tok> t, int i) {
        return low(t, i).matches(AFTER) && (!low(t, i).matches("and|or") || low(t, i + 1).matches("i|he|she|we|they|it|you|then|the|a|an"));
    }

    private static String plural(String n) {
        return n.equals("child") ? "children" : n.equals("person") ? "people" : n.equals("man") ? "men" : n.equals("woman") ? "women" : EnglishVerbs.third(n);
    }

    // much friends → many friends; many money → much money; There is many cars; two brother → two brothers
    private static void amounts(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i), n = low(t, i + 1);
        if (w.equals("many") && n.matches(MASS) && (low(t, i + 2).matches("[.,!?;:]|") || after(t, i + 2)))
            add(out, t.get(i), t.get(i), "much", "EN_MUCH", "„" + n + "“ cannot be counted: „much " + n + "“ or „a lot of " + n + "“.",
                    "«" + n + "» قابل شمارش نیست: «much " + n + "» یا «a lot of " + n + "».");
        if (w.equals("much") && n.matches(MANY) && (stop(t, i + 2) || low(t, i - 1).equals("how") && low(t, i + 2).matches("do|did|does|have|can|will|should") && low(t, i + 3).matches("i|you|he|she|we|they") || !low(t, i - 1).equals("how") && low(t, i + 2).matches(AFTER) || stop(t, i - 1) && low(t, i + 2).matches("do|did|does|are|were|have|can|will|would|should|is")))
            add(out, t.get(i), t.get(i), "many", "EN_MUCH", "„" + n + "“ can be counted: „many " + n + "“.", "«" + n + "» قابل شمارش است: «many " + n + "».");
        if (w.equals("there") && n.matches("is|was") && low(t, i + 2).matches("many|several") && low(t, i + 3).matches("[a-z]+") && !low(t, i + 3).equals("a"))
            add(out, t.get(i + 1), t.get(i + 1), n.equals("is") ? "are" : "were", "EN_PLURAL_SUBJECT", "Several things: „there " + (n.equals("is") ? "are" : "were") + " " + low(t, i + 2) + " …“.",
                    "برای چند چیز «there " + (n.equals("is") ? "are" : "were") + "» می‌آید.");
        // not a year five student, World War Two book, two dog and cat owners
        if (w.matches("two|three|four|five|six|seven|eight|nine|ten|many|several") && ONE.contains(n) && (low(t, i + 2).matches("[.,!?;:]|") || low(t, i + 2).matches("but|in|at|from|who|because|here|there|today")
                || low(t, i + 2).equals("and") && (stop(t, i + 4) || low(t, i + 3).matches("an?|one|two|three|four|five|i|he|she|we|they|it")))
                && (stop(t, i - 1) || low(t, i - 1).matches("have|has|had|got|are|were|with|my|his|her|our|your|the|these|those|buy|bought|need|see|saw|know|want|read|eat|ate|for|of|only|about|and|there|speak|speaks|write|wrote|meet|met|sold|sell|make|made")))
            add(out, t.get(i + 1), t.get(i + 1), plural(n), "EN_PLURAL", "After „" + w + "“ comes the plural: „" + w + " " + plural(n) + "“.",
                    "بعد از «" + w + "» اسم جمع می‌آید: «" + w + " " + plural(n) + "».");
        if (w.equals("one") && n.equals("of") && low(t, i + 2).matches("my|his|her|our|your|their|the") && ONE.contains(low(t, i + 3))
                && (stop(t, i + 4) || low(t, i + 4).matches("is|was|has|lives|works|told|said|called"))) {
            String x = low(t, i + 3);
            add(out, t.get(i + 3), t.get(i + 3), plural(x), "EN_PLURAL", "After „one of“ comes the plural: „one of " + low(t, i + 2) + " " + plural(x) + "“.",
                    "بعد از «one of» اسم جمع می‌آید: «one of " + low(t, i + 2) + " " + plural(x) + "».");
        }
    }

    private static final String[][] FORMS = {{"childs", "children"}, {"informations", "information"}, {"advices", "advice"}, {"furnitures", "furniture"},
            {"homeworks", "homework"}, {"luggages", "luggage"}, {"baggages", "baggage"}, {"equipments", "equipment"}, {"mans", "men"}, {"womans", "women"}, {"foots", "feet"},
            {"tooths", "teeth"}, {"sheeps", "sheep"}, {"thiefs", "thieves"}, {"wifes", "wives"}, {"lifes", "lives"}, {"knowledges", "knowledge"}, {"childrens", "children"}};

    // childs → children, informations → information; The news are → is; Everybody are → is
    private static void plurals(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i), n = low(t, i + 1);
        LearnerCheck.Tok a = t.get(i);
        if (a.text.equals(w) || i == 0) for (String[] f : FORMS)
            if (w.equals(f[0]) && !(w.matches("mans|foots") && n.matches("the|a|an|it|this|his|her|their|our|my"))) {        // He mans the desk
                boolean mass = f[0].equals(f[1] + "s") && !f[1].matches("sheep|children");
                if (mass && low(t, i - 1).equals("many") && !low(t, i - 2).matches("how|so|too|as|not")) {
                    add(out, t.get(i - 1), a, "a lot of " + f[1], "EN_MUCH", "„" + f[1] + "“ cannot be counted and has no plural: „a lot of " + f[1] + "“.",
                            "«" + f[1] + "» قابل شمارش نیست و جمع ندارد: «a lot of " + f[1] + "».");
                    return;
                }
                if (w.equals("childrens") && n.equals("'")) {
                    add(out, a, t.get(i + 1), "children's", "EN_PLURAL", "What belongs to children is „the children's …“.", "برای مالکیت بچه‌ها «children's» می‌آید.");
                    return;
                }
                add(out, a, a, f[1], "EN_PLURAL", mass ? "„" + f[1] + "“ cannot be counted and has no plural." : "The plural is „" + f[1] + "“.",
                        mass ? "«" + f[1] + "» قابل شمارش نیست و جمع ندارد." : "شکل جمع «" + f[1] + "» است.");
            }
        if (w.matches("my|his|her|your") && n.equals("hairs") && low(t, i + 2).matches("are|were"))
            add(out, t.get(i + 1), t.get(i + 2), low(t, i + 2).equals("are") ? "hair is" : "hair was", "EN_PLURAL", "All the hair on a head is „hair“, singular.", "به همه‌ی موهای سر «hair» گفته می‌شود و مفرد است.");
        if (w.matches("play|plays|played|playing") && n.equals("the") && low(t, i + 2).matches("football|tennis|basketball|volleyball|chess|soccer") && (stop(t, i + 3) || low(t, i + 3).matches(AFTER)))
            add(out, t.get(i + 1), t.get(i + 2), low(t, i + 2), "EN_ARTICLE", "Games have no „the“: „" + w + " " + low(t, i + 2) + "“.", "نام بازی‌ها the نمی‌گیرد: «" + w + " " + low(t, i + 2) + "».");
        // He opened the radio to repair it: only a light, or closing
        if (w.matches("closed?|opened|open|closes|opens") && n.equals("the") && low(t, i + 2).matches(w.startsWith("c") ? "lights?|tv|television|radio" : "lights?|tv") && (stop(t, i + 3) || low(t, i + 3).matches("when|before|because|at|in|if|please"))) {
            String to = (w.endsWith("ed") || w.equals("closed") ? "turned " : w.endsWith("s") ? "turns " : "turn ") + (w.startsWith("c") ? "off" : "on");
            add(out, a, a, to, "EN_WORD", "A light or a device is turned on and off: „" + to + " the " + low(t, i + 2) + "“.", "چراغ و دستگاه برقی را turn on و turn off می‌کنند: «" + to + " the " + low(t, i + 2) + "».");
        }
        boolean start = stop(t, i - 1);
        if (w.equals("news") && n.matches("are|were") && (start || low(t, i - 1).equals("the") && stop(t, i - 2)))
            add(out, t.get(i + 1), t.get(i + 1), n.equals("are") ? "is" : "was", "EN_ONE", "„news“ is singular: „the news " + (n.equals("are") ? "is" : "was") + "“.",
                    "«news» مفرد است: «the news " + (n.equals("are") ? "is" : "was") + "».");
        if (w.matches("every(body|one|thing)|nobody|some(body|one)|anybody|nothing|something") && n.matches("are|were") && start)
            add(out, t.get(i + 1), t.get(i + 1), n.equals("are") ? "is" : "was", "EN_ONE", "„" + w + "“ is singular: „" + w + " " + (n.equals("are") ? "is" : "was") + "“.",
                    "«" + w + "» مفرد است: «" + w + " " + (n.equals("are") ? "is" : "was") + "».");
        if (start && w.equals("are") && n.matches("every(body|one|thing)|anybody|anyone") && !stop(t, i + 2))
            add(out, a, a, "is", "EN_ONE", "„" + n + "“ is singular: „is " + n + "“.", "«" + n + "» مفرد است: «is " + n + "».");
        if (w.equals("it") && n.equals("are") && start) add(out, t.get(i + 1), t.get(i + 1), "is", "EN_ONE", "With „it“ the verb is „is“.", "با «it» فعل «is» می‌آید.");
    }

    private static final String TO_VERBS = "go|eat|buy|see|be|learn|speak|know|come|have|make|take|give|get|become|meet|read|write|swim|tell|ask|find|leave|live|sell|understand|improve";

    // I want go → want to go; want to going; enjoy to read → enjoy reading; made me to cry; listen music
    private static void afterVerb(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i), n = low(t, i + 1);
        // not the clothes I don't want go to charity, I want live music, I want leave in July
        if (w.matches("want|wants|wanted") && n.matches(TO_VERBS) && (subject(t, i) || low(t, i - 1).matches("don't|doesn't|didn't|really|also") && subject(t, i - 1))
                && (stop(t, i + 2) || !low(t, i + 2).matches("is|are|was|were")) && !(n.equals("live") && !low(t, i + 2).matches("in|with|here|there|near|alone|together|at"))
                && !(n.equals("leave") && !stop(t, i + 2) && low(t, i + 2).matches("in|from|to|and|or")) && !(n.equals("read") && low(t, i + 2).startsWith("receipt")))
            add(out, t.get(i + 1), t.get(i + 1), "to " + n, "EN_TO", "After „want“ the verb needs „to“: „" + w + " to " + n + "“.",
                    "بعد از «want» فعل با to می‌آید: «" + w + " to " + n + "».");
        if (w.matches("want|wants|wanted|decided") && n.equals("to") && low(t, i + 2).endsWith("ing")) {
            String x = low(t, i + 2), b = EnglishVerbs.lemma(x);
            if (b != null && base(b) && x.equals(EnglishVerbs.ing(b)))
                add(out, t.get(i + 2), t.get(i + 2), b, "EN_TO", "After „" + w + " to“ the verb has its plain form: „" + b + "“.",
                        "بعد از «" + w + " to» فعل به شکل ساده می‌آید: «" + b + "».");
        }
        if (w.matches("enjoy|enjoys|enjoyed|avoid|avoids|avoided|suggest|suggests|suggested") && n.equals("to") && (base(low(t, i + 2)) || low(t, i + 2).matches("read|be"))
                && subject(t, i) && !low(t, 0).matches("what|which|who|whom|where|how")) {
            String ing = EnglishVerbs.ing(low(t, i + 2));
            add(out, t.get(i + 1), t.get(i + 2), ing, "EN_ING", "After „" + EnglishVerbs.lemma(w) + "“ the verb takes -ing: „" + w + " " + ing + "“.",
                    "بعد از «" + EnglishVerbs.lemma(w) + "» فعل با ing می‌آید: «" + w + " " + ing + "».");
        }
        if (w.matches("let|lets") && n.matches("me|us|him|her|you|them") && low(t, i + 2).equals("to") && base(low(t, i + 3))
                || w.matches("made|makes") && n.matches("me|us") && low(t, i + 2).equals("to") && low(t, i + 3).matches("cry|laugh|go|do|feel|think|wait|work|leave|want|study|clean|sit|stop")) {
            String v = low(t, i + 3);
            add(out, t.get(i + 2), t.get(i + 3), v, "EN_TO", "After „" + w + " " + n + "“ there is no „to“: „" + w + " " + n + " " + v + "“.",
                    "بعد از «" + w + " " + n + "» دیگر to نمی‌آید: «" + w + " " + n + " " + v + "».");
        }
    }

    private static final String JOBS = "teacher|doctor|student|engineer|nurse|lawyer|driver|waiter|waitress|farmer|manager|architect|programmer|accountant|secretary|dentist|journalist"
            + "|mechanic|electrician|hairdresser|housewife|musician|actor|actress|artist|pilot|translator|pharmacist|tourist";

    // I have 30 years old → am; I am teacher → a teacher; I am born → was; I am go
    private static void beInstead(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i);
        LearnerCheck.Tok a = t.get(i);
        if (w.matches("have|has|had") && low(t, i + 1).matches("[0-9]+|[a-z]+(-[a-z]+)?") && low(t, i + 2).matches("years?") && low(t, i + 3).equals("old") && (stop(t, i + 4) || low(t, i + 4).equals("and"))
                && !low(t, i + 1).matches("a|an|many|some|few")) {
            String who = low(t, i - 1), to = w.equals("has") ? "is" : who.equals("i") ? w.equals("had") ? "was" : "am" : w.equals("had") ? who.matches("we|you|they") ? "were" : "was" : "are";
            add(out, a, a, to, "EN_AGE", "One is an age in English, one does not have it: „" + to + " … years old“.",
                    "در انگلیسی سن با فعل be گفته می‌شود، نه have: «" + to + " … years old».");
        }
        boolean am = w.matches("am|i'm") && (w.equals("i'm") || low(t, i - 1).equals("i")), is = w.matches("he's|she's") || w.equals("is") && low(t, i - 1).matches("he|she|" + FAMILY);
        String n = low(t, i + 1);
        if ((am || is) && n.matches(JOBS) && (stop(t, i + 2) && !low(t, i + 2).matches("['-]") || low(t, i + 2).matches("in|at|from") && !n.matches("manager|secretary")) && t.get(i + 1).text.equals(n)) {
            String fix = ("aeiou".indexOf(n.charAt(0)) >= 0 ? "an " : "a ") + n;
            add(out, t.get(i + 1), t.get(i + 1), fix, "EN_JOB", "A job needs „a“ or „an“: „" + fix + "“.", "قبل از شغل «a» یا «an» می‌آید: «" + fix + "».");
        }
        if (am && n.equals("born") && w.equals("am") && low(t, i + 2).matches("in|on"))
            add(out, a, a, "was", "EN_BORN", "Birth is in the past: „I was born“.", "تولد در گذشته است: «I was born».");
        if (am && n.matches("go|live|want|know|have|think|need|speak|understand|come|make|study|learn|eat|take") && stop(t, w.equals("i'm") ? i - 1 : i - 2)
                // I'm live on Twitch, I am live now: on the air
                && !(n.equals("live") && !(low(t, i + 2).matches("in|near") && i + 3 < t.size() && Character.isUpperCase(t.get(i + 3).text.charAt(0)) || low(t, i + 2).equals("with")))) {
            LearnerCheck.Tok v = t.get(i + 1);
            List<String> r = new ArrayList<>();
            String i0 = "I ";
            boolean state = n.matches("want|know|understand|need");
            r.add(i0 + n);
            boolean now = false;
            for (int j = i + 2; j < t.size() && !stop(t, j); j++) now |= low(t, j).matches("now|moment|today|tomorrow|tonight");
            if (!state) r.add(now ? 0 : 1, "I am " + EnglishVerbs.ing(n));
            LearnerCheck.Tok from = w.equals("i'm") ? a : t.get(i - 1);
            out.add(new Exercises.Issue(from.start, v.end - from.start, state ? "There is no „am“ before „" + n + "“: „I " + n + "“."
                    : "Either „I " + n + "“ (usually) or „I am " + EnglishVerbs.ing(n) + "“ (now).", r, LearnerCheck.PREFIX + "EN_AM",
                    state ? "قبل از «" + n + "» دیگر am نمی‌آید: «I " + n + "»." : "یا «I " + n + "» (همیشه، معمولاً) یا «I am " + EnglishVerbs.ing(n) + "» (همین حالا)."));
        }
    }

    // has went → has gone; I have saw him
    private static void participle(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i);
        if (!w.matches("have|has|had|haven't|hasn't|hadn't|i've|we've|you've|they've")) return;
        // All I had was five dollars, The car we had was red, Everything I have came from my parents: have is the verb there
        if (!w.endsWith("n't") && !(w.contains("'") ? opens(t, i) : subject(t, i) || low(t, i - 2).matches("the|my|his|her|our|your|their|this|that") && opens(t, i - 2) || low(t, i - 1).matches("should|could|would|must|might|may|shouldn't|couldn't|wouldn't|to"))) return;
        int k = i + 1;
        if (low(t, k).matches("never|already|just|not|ever|always")) k++;
        String x = low(t, k), l = k < t.size() ? EnglishVerbs.irregularPast(x) : null;
        if (l == null || !x.equals(EnglishVerbs.past(l)) || !t.get(k).text.equals(x)) return;
        String pp = EnglishVerbs.participle(l);
        if (pp.equals(x) || x.matches("got|rose|lay|bore|shot|wound|bid|sang|woke|spat|dove") || x.matches("saw|broke|froze|wore") && !low(t, k + 1).matches("him|her|it|them|you|the|a|an|this|that|my|your|his|me|us|our|their")) return;
        add(out, t.get(k), t.get(k), pp, "EN_PARTICIPLE", "After „" + w + "“ comes the third form of the verb: „" + EnglishVerbs.past(l) + "“ → „" + pp + "“.",
                "بعد از «" + w + "» شکل سوم فعل می‌آید: «" + pp + "».");
    }

    private static final String[][] SHORT = {{"tall", "taller"}, {"big", "bigger"}, {"small", "smaller"}, {"old", "older"}, {"young", "younger"}, {"cheap", "cheaper"}, {"fast", "faster"},
            {"slow", "slower"}, {"short", "shorter"}, {"long", "longer"}, {"rich", "richer"}, {"poor", "poorer"}, {"hot", "hotter"}, {"cold", "colder"}, {"strong", "stronger"}, {"nice", "nicer"},
            {"good", "better"}, {"bad", "worse"}, {"easy", "easier"}, {"happy", "happier"}, {"early", "earlier"}, {"heavy", "heavier"}, {"high", "higher"}, {"near", "nearer"}, {"warm", "warmer"}};

    private static String most(String more) {
        return more.equals("better") ? "best" : more.equals("worse") ? "worst" : more.substring(0, more.length() - 2) + "est";
    }

    // more taller than → taller than; more tall than me; the most cheap hotel; most cheapest
    private static void compare(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i), x = low(t, i + 1);
        // She is good than me → better than me
        if (w.matches("is|are|am|was|were|i'm|he's|she's|it's") && low(t, i + 2).equals("than")) for (String[] f : SHORT)
            if (x.equals(f[0])) add(out, t.get(i + 1), t.get(i + 1), f[1], "EN_COMPARE", "Before „than“ comes the comparative: „" + f[1] + " than“.", "قبل از than شکل مقایسه‌ای صفت می‌آید: «" + f[1] + " than».");
        if (!w.matches("more|most")) return;
        String before = low(t, i - 1), be = "(.*'(s|re|m)|is|are|am|was|were|be|been|looks?|seems?|feels?|much|even|far|not|also|a|my|his|her|our|their|your)";
        for (String[] f : SHORT) {
            boolean than = low(t, i + 2).equals("than");
            String to = null, why = null, fa = null;
            // There are more younger than older people; Most best friends argue: more and most count something there
            if (w.equals("more") && x.equals(f[1]) && than && !low(t, i + 3).endsWith("er") && !low(t, i - 2).equals("there") && !before.matches("have|has|had|need|want|get|got|see|some|any|buy|know|with|there") || w.equals("most") && x.equals(most(f[1])) && before.matches(be + "|the")) {
                to = x;
                why = "„" + x + "“ already says „" + w + "“.";
                fa = "«" + x + "» خودش معنی «" + w + "» را دارد.";
            } else if (w.equals("more") && x.equals(f[0]) && than && before.matches(be) && !low(t, i - 2).equals("there") && low(t, i + 3).matches("me|you|him|her|us|them|my|your|his|our|their|i|he|she")) {
                to = f[1];
                why = "Short adjectives take -er: „" + to + " than“.";
                fa = "صفت‌های کوتاه با er مقایسه می‌شوند: «" + to + " than».";
                if (x.equals("good") || x.equals("bad")) {
                    why = "The comparative of „" + x + "“ is „" + to + "“.";
                    fa = "شکل مقایسه‌ای «" + x + "»، «" + to + "» است.";
                }
            } else if (w.equals("most") && x.equals(f[0]) && before.equals("the") && low(t, i - 2).matches("is|was|.*'s|be|am|i'm|in|to")
                    && !low(t, i + 2).matches(".+[^s]s|people|men|women|children|food|water|coffee|tea|beer|weather|music|meat|milk|news|money|air|stuff|work|snow|rain|wine|bread|and|or")) {
                // not the most rich people, the most hot dogs, the most fast food
                to = most(f[1]);
                why = "Short adjectives take -est: „the " + to + "“.";
                fa = "صفت‌های کوتاه با est می‌آیند: «the " + to + "».";
            }
            if (to != null) {
                add(out, t.get(i), t.get(i + 1), to, "EN_COMPARE", why, fa);
                return;
            }
        }
    }

    private static final String SUBJECTS = "music|football|sports?|art|history|politics|books|films|movies|german|english|persian|languages|learning|computers|science|travelling|traveling|cooking"
            + "|photography|cars|fashion|technology|mathematics|maths|math|literature|animals|nature|this|your|reading|working|buying|studying";
    private static final String PLACES = "germany|tehran|berlin|england|london|canada|france|austria|vienna|turkey|italy|spain|america|europe|paris|rome|iran|istanbul|munich|hamburg|cologne"
            + "|frankfurt|madrid|new|dubai|isfahan|shiraz|mashhad|tabriz|switzerland|zurich|amsterdam|brussels|sweden|norway|denmark|poland|greece|japan|china|india";

    /** Whether only words that belong to one thing stand in t[from, to): the problem, this new word; no verb, no preposition. */
    private static boolean last(List<LearnerCheck.Tok> t, int from, int to) {
        for (int k = from; k < to; k++) if (low(t, k).matches("and|or|but|because|when|if|with|in|on|at|for|to|of|from|about|again|please|before|after|now|today|yesterday|tomorrow|way|is|are|was|i|you|he|she|we|they|it")) return false;
        return true;
    }

    // listen music → listen to music; discussed about; depends of; waiting you; explain me; in Monday
    private static void prepositions(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String w = low(t, i), n = low(t, i + 1), n2 = low(t, i + 2);
        if (i + 1 >= t.size()) return;
        LearnerCheck.Tok a = t.get(i), b = t.get(i + 1);
        if (w.matches("listen|listens|listened|listening") && n.matches("music|songs|podcasts|radio|me|him|her|them|the") && !(n.equals("the") && !n2.matches("music|radio|news|teacher|song")))
            add(out, a, a, w + " to", "EN_PREPOSITION", "One listens to something: „" + w + " to " + n + "“.", "«listen» با to می‌آید: «" + w + " to " + n + "».");
        if (w.matches("discuss|discussed|discusses|discussing") && n.equals("about") && n2.matches("the|this|that|it|our|my|their|his|her|your|politics|them"))
            add(out, a, b, w, "EN_PREPOSITION", "„discuss“ takes no „about“: „" + w + " " + n2 + "“.", "بعد از «discuss» دیگر about نمی‌آید: «" + w + " " + n2 + "».");
        if (w.matches("depends?|depended") && (n.equals("of") && !n2.equals("course") || n.equals("to") && n2.equals("the") && low(t, i + 3).matches("weather|situation|person|time|day|price|money"))) add(out, b, b, "on", "EN_PREPOSITION", "It is „depend on“.", "حرف اضافه‌ی «depend» on است: «depend on».");
        if (w.matches("look|looking|looks|looked") && n.equals("forward") && n2.equals("to") && low(t, i + 3).matches("see|meet|hear|get|go|be|have|read|learn|speak|know|eat|spend|receive"))
            add(out, t.get(i + 3), t.get(i + 3), EnglishVerbs.ing(low(t, i + 3)), "EN_ING", "After „look forward to“ the verb takes -ing: „look forward to " + EnglishVerbs.ing(low(t, i + 3)) + "“.",
                    "بعد از look forward to فعل با ing می‌آید: «look forward to " + EnglishVerbs.ing(low(t, i + 3)) + "».");
        if (w.equals("interested") && n.equals("for") && (n2.matches(SUBJECTS) || low(t, i + 3).matches(SUBJECTS) && !n2.matches("the|my|his|her|our|a")))
            add(out, b, b, "in", "EN_PREPOSITION", "It is „interested in“.", "حرف اضافه‌ی «interested» in است: «interested in».");
        // since five years → for five years
        if (w.equals("since") && n.matches("[2-9]|[1-9][0-9]|two|three|four|five|six|seven|eight|nine|ten|many") && n2.matches("years|months|weeks|days|hours") && !low(t, i + 3).matches("ago|before|earlier|after|of"))
            add(out, a, a, a.text.equals("Since") ? "For" : "for", "EN_SINCE", "„since“ needs a point in time (since 2020); for how long is „for“: „for " + n + " " + n2 + "“.",
                    "«since» با زمان شروع می‌آید (since 2020)؛ برای مدت «for» می‌آید: «for " + n + " " + n2 + "».");
        if (w.equals("interested") && n.equals("on") && n2.matches(SUBJECTS)) add(out, b, b, "in", "EN_PREPOSITION", "It is „interested in“.", "حرف اضافه‌ی «interested» in است: «interested in».");
        if (w.equals("married") && n.equals("with") && (n2.matches("him|her") || n2.matches("a|an") && (low(t, i + 3).matches("man|woman|doctor|teacher") || low(t, i + 4).matches("man|woman|doctor|teacher"))))
            add(out, b, b, "to", "EN_PREPOSITION", "One is „married to“ somebody.", "حرف اضافه‌ی «married» to است: «married to».");
        if (w.matches("wait|waits|waited|waiting") && n.matches("you|him|her|me|us|them") && stop(t, i + 2))
            add(out, a, a, w + " for", "EN_PREPOSITION", "One waits for somebody: „" + w + " for " + n + "“.", "«wait» با for می‌آید: «" + w + " for " + n + "».");
        // Can you explain them?, Nobody can explain him, I will explain them this way: right
        int end = i + 2;
        while (!stop(t, end)) end++;
        if (w.matches("explain|explained|explains") && n.matches("me|us|him|them") && n2.matches("the|this|that|my|your") && !n.equals("them") && end - i > 3 && end - i < 7 && last(t, i + 3, end)) {
            StringBuilder o = new StringBuilder();
            for (int j = i + 2; j < end; j++) o.append(t.get(j).text).append(' ');
            add(out, b, t.get(end - 1), o + "to " + n, "EN_PREPOSITION", "One explains something to somebody: „" + w + " " + o + "to " + n + "“.", "«explain» برای شخص to می‌گیرد: «" + w + " " + o + "to " + n + "».");
        } else if (w.matches("explain|explained|explains") && (n.matches("me|us") && stop(t, i + 2) || n.matches("me|us|him") && n2.matches("the|this|that|it|how|what|why|something|my|your|everything")
                || n.equals("them") && n2.matches("everything|something|what|why")))
            add(out, b, b, "to " + n, "EN_PREPOSITION", "One explains something to somebody: „" + w + " to " + n + "“.", "«explain» برای شخص to می‌گیرد: «" + w + " to " + n + "».");
        // She said me too, He says me and Tom are late: right in talk
        if (w.matches("said|say|says") && n.matches("me|us") && n2.matches("that|to|not|the|a|an|it|he|she|they|you|i|we|this|his|her|hello|hi|goodbye|something|nothing|how|what|where|why|when|about|yesterday")) {
            String to = w.equals("said") ? "told" : w.equals("says") ? "tells" : "tell";
            add(out, a, a, to, "EN_SAY_TELL", "Before a person it is „tell“: „" + to + " " + n + "“, or „" + w + " to " + n + "“.",
                    "وقتی بلافاصله شخص می‌آید، «tell» درست است: «" + to + " " + n + "» یا «" + w + " to " + n + "».");
        }
        if (w.equals("in") && n.matches("(mon|tues|wednes|thurs|fri|satur|sun)day") && (stop(t, i + 2) || n2.matches("i|we|he|she|they|at") || n2.matches("morning|evening|afternoon") && stop(t, i + 3)))
            add(out, a, a, "on", "EN_PREPOSITION", "Days take „on“: „on " + b.text + "“.", "برای روزها on می‌آید: «on " + b.text + "».");
        if (w.matches("arrived|arrive|arrives") && n.equals("to") && n2.matches(PLACES) && Character.isUpperCase(t.get(i + 2).text.charAt(0)))
            add(out, b, b, "in", "EN_PREPOSITION", "One arrives in a city or a country: „" + w + " in " + t.get(i + 2).text + "“.", "برای شهر و کشور «arrive in» می‌آید: «" + w + " in " + t.get(i + 2).text + "».");
        if (w.matches("speaks?|spoke|speaking|learned") && n.matches("very|well") && n2.matches("well|english|german|persian|french")) {
            // She speaks very well English → English very well
            int k = n.equals("very") ? i + 3 : i + 2;
            if (low(t, k).matches("english|german|persian|french|spanish|arabic|turkish"))
                add(out, b, t.get(k), t.get(k).text + (n.equals("very") ? " very well" : " well"), "EN_ORDER", "The adverb comes after what one speaks: „" + w + " " + t.get(k).text + (n.equals("very") ? " very" : "") + " well“.",
                        "قید بعد از مفعول می‌آید: «" + w + " " + t.get(k).text + (n.equals("very") ? " very" : "") + " well».");
        }
        if (w.matches("speaks?|spoke") && n.matches("english|german|persian|french|spanish") && (n2.equals("good") && stop(t, i + 3) || n2.equals("very") && low(t, i + 3).equals("good") && stop(t, i + 4))) {
            LearnerCheck.Tok g = t.get(n2.equals("good") ? i + 2 : i + 3);
            add(out, g, g, "well", "EN_ADVERB", "How one does something is an adverb: „well“, not „good“.", "برای چگونگی انجام کار قید می‌آید: «well»، نه «good».");
        }
        if (w.matches("drives?|drove|speaks?|spoke|sings?|sang|works?|worked|dances?|danced|plays?|played|writes?|wrote|walks?|walked|driving|speaking") && n.equals("very")
                && n2.matches("careful|quiet|bad|nice|beautiful|polite|careless") && stop(t, i + 3))
            add(out, t.get(i + 2), t.get(i + 2), n2 + "ly", "EN_ADVERB", "How one does something is an adverb with -ly: „" + n2 + "ly“.", "برای چگونگی انجام کار، قید با ly می‌آید: «" + n2 + "ly».");
        if (w.matches("don't|doesn't|didn't") && !stop(t, i + 1) && n2.matches("nothing|nobody") && base(n) && !n.equals("mean") && stop(t, i + 3)) {
            String to = n2.replace("no", "any");
            add(out, t.get(i + 2), t.get(i + 2), to, "EN_NEGATIVE", "One negative is enough: „" + w + " " + n + " " + to + "“.", "یک منفی کافی است: «" + w + " " + n + " " + to + "».");
        }
        if (w.matches("likes?|loves?") && n.equals("very") && n2.equals("much") && !stop(t, i + 3) && subject(t, i) && !low(t, i + 3).matches("that|to|how|when|what|and|but|because|indeed|if|in|too|it|for|as|the|about|this")) {
            int k = i + 3;
            while (!stop(t, k + 1)) k++;
            if (k - i - 3 < 3) {
                StringBuilder o = new StringBuilder();
                for (int j = i + 3; j <= k; j++) o.append(o.length() == 0 ? "" : " ").append(t.get(j).text);
                add(out, b, t.get(k), o + " very much", "EN_ORDER", "„very much“ comes after what one likes: „" + w + " " + o + " very much“.",
                        "«very much» بعد از مفعول می‌آید: «" + w + " " + o + " very much».");
            }
        }
    }

    // Can you tell me where is the bank → where the bank is; I don't know what does he want → what he wants
    private static void embedded(List<LearnerCheck.Tok> t, int i, List<Exercises.Issue> out) {
        String q = low(t, i), x = low(t, i + 1), n = low(t, i + 2);
        if (!q.matches("where|when|why|how|what|who") || i < 1 || !low(t, i - 1).matches("know|me|wonder|remember|understand|us|idea")) return;
        if (low(t, i - 1).matches("me|us") && !low(t, i - 2).matches("tell|show|told|explain|ask|asked")) return;
        // Tell me, where …; Guess what is …: what and who may be the subject (I know who is coming)
        if (q.matches("where|when|why|how") && x.matches("is|are|was|were") && (n.matches("the|my|your|his|her|our|their") && stop(t, i + 4) && low(t, i + 3).matches("[a-z]+")
                || n.matches("he|she|it|they|you|we") && stop(t, i + 3))) {
            int end = n.matches("the|my|your|his|her|our|their") ? i + 3 : i + 2;
            String who = t.get(i + 2).text + (end == i + 3 ? " " + t.get(i + 3).text : "");
            add(out, t.get(i + 1), t.get(end), who + " " + x, "EN_EMBEDDED", "A question inside another sentence keeps the order of a statement: „" + q + " " + who + " " + x + "“.",
                    "پرسشی که داخل جمله‌ی دیگری می‌آید، ترتیب جمله‌ی خبری را دارد: «" + q + " " + who + " " + x + "».");
        } else if (x.matches("do|does|did") && n.matches("i|you|he|she|it|we|they") && (base(low(t, i + 3)) || low(t, i + 3).equals("be"))) {
            String v = low(t, i + 3), to = x.equals("do") ? v : x.equals("does") ? EnglishVerbs.third(v) : EnglishVerbs.past(v);
            add(out, t.get(i + 1), t.get(i + 3), t.get(i + 2).text + " " + to, "EN_EMBEDDED", "A question inside another sentence has no do, does, did: „" + q + " " + t.get(i + 2).text + " " + to + "“.",
                    "پرسشی که داخل جمله‌ی دیگری می‌آید، do، does و did نمی‌گیرد: «" + q + " " + t.get(i + 2).text + " " + to + "».");
        }
    }

    // Where you live? → Where do you live?; What you are doing? → What are you doing?; Do you can help me?
    private static void order(String s, int at, List<LearnerCheck.Tok> t, boolean alone, List<Exercises.Issue> out) {
        String q = low(t, 0), who = low(t, 1), v = low(t, 2);
        boolean question = low(t, t.size() - 1).equals("?");
        if (question && q.equals("do") && who.matches("he|she|it") && base(v) && t.get(2).text.equals(v) && !(who.equals("it") && !v.matches("work|rain|snow|mean|have|make|cost|need|open|close|start|happen"))) {
            add(out, t.get(0), t.get(0), fit(t.get(0).text, "does"), "EN_THIRD", "With he, she, it the question starts with „does“: „Does " + who + " " + v + " …?“",
                    "با he، she و it پرسش با does شروع می‌شود: «Does " + who + " " + v + " …?».");
            return;
        }
        if (q.equals("do") && who.matches("you|we|i|they") && v.matches("can|must|should|could")) {
            add(out, t.get(0), t.get(2), v + " " + t.get(1).text, "EN_QUESTION", "„" + v + "“ makes its question without „do“: „" + fit("A", v) + " " + who + " …?“",
                    "«" + v + "» برای پرسش do نمی‌خواهد: «" + fit("A", v) + " " + who + " …?».");
            return;
        }
        if (!question || !alone || t.size() > 9 || !q.matches("where|what|why|when|how") || !who.matches("you|he|she|they|we|it")) return;
        for (int k = 1; k < t.size() - 1; k++) if (stop(t, k)) return;
        if (v.matches("are|is|was|were")) {
            for (int k = 3; k < t.size() - 1; k++) if (low(t, k).matches("is|are|was|were|does|do|did|has|have|will|can|makes?")) return;
            add(out, t.get(1), t.get(2), v + " " + t.get(1).text, "EN_QUESTION", "In a question „" + v + "“ comes before „" + who + "“: „" + t.get(0).text + " " + v + " " + who + " …?“",
                    "در پرسش «" + v + "» قبل از «" + who + "» می‌آید: «" + t.get(0).text + " " + v + " " + who + " …?».");
            return;
        }
        String b = base(v) ? v : plain(v);
        if (b == null || b.equals("do") && !v.equals("do")) return;
        for (int k = 3; k < t.size() - 1; k++) if (low(t, k).matches("is|are|was|were|does|do|did|has|have|will|can|makes?|means?")) return;
        String help = !v.equals(b) && v.equals(EnglishVerbs.past(b)) ? "did" : who.matches("he|she|it") ? "does" : "do";
        add(out, t.get(1), t.get(2), help + " " + t.get(1).text + " " + b, "EN_QUESTION", "A question in the " + (help.equals("did") ? "past" : "present") + " needs „" + help + "“: „" + t.get(0).text + " " + help + " " + who + " " + b + " …?“",
                "این پرسش «" + help + "» می‌خواهد: «" + t.get(0).text + " " + help + " " + who + " " + b + " …?».");
    }

    // When I will arrive, I will call you → When I arrive, …
    private static void future(List<LearnerCheck.Tok> t, List<Exercises.Issue> out) {
        int i = low(t, 0).equals("as") && low(t, 1).equals("soon") && low(t, 2).equals("as") ? 2 : 0;
        String c = low(t, i), who = low(t, i + 1), v = low(t, i + 3);
        if (!(i == 2 || c.matches("when|after|before|until|if")) || !who.matches("i|he|she|it|we|they") || !low(t, i + 2).equals("will") || !base(v) && !v.equals("be")) return;
        // If it will help, I'll call her; If he will wait, …: with if, will may be right (it leads to that; he is willing)
        if (c.equals("if") && !who.matches("i|we") && !v.matches("rain|snow|arrive|know|see|get|need|feel|find|miss|forget|win|lose|fall")) return;
        int comma = -1;
        for (int k = i + 3; k < t.size(); k++) if (low(t, k).equals(",")) comma = comma < 0 ? k : comma;
        if (comma < 0) return;
        boolean later = false;
        for (int k = comma + 1; k < t.size(); k++) later |= low(t, k).matches("will|won't|[a-z]+'ll|can");
        // When he will come, only God can say
        if (c.equals("when")) for (int k = comma + 1; k < t.size(); k++) if (low(t, k).matches("knows?|say|tell|guess|decide|matter|clear")) return;
        if (!later) return;
        String to = v.equals("be") ? who.equals("i") ? "am" : who.matches("we|they") ? "are" : "is" : who.matches("he|she|it") ? EnglishVerbs.third(v) : v;
        String w = i == 2 ? "as soon as" : c;
        add(out, t.get(i + 2), t.get(i + 3), to, "EN_WHEN_WILL", "After „" + w + "“ the future is told in the present: „" + w + " " + t.get(i + 1).text + " " + to + "“.",
                "بعد از «" + w + "» برای آینده زمان حال می‌آید: «" + w + " " + t.get(i + 1).text + " " + to + "».");
    }

    private static final String DONE = "go|come|eat|buy|see|meet|visit|play|watch|write|travel|arrive|learn|cook|drive|fly|give|speak|make|sell|wake|drink|sleep";

    // Yesterday I go → went; I go to the cinema yesterday; I live here since 2015; I know her for ten years
    private static void pastTime(String s, List<LearnerCheck.Tok> t, List<Exercises.Issue> out) {
        int i = low(t, 0).equals("yesterday") ? low(t, 1).equals(",") ? 2 : 1 : low(t, 0).equals("last") && low(t, 1).matches("week|month|year|night|summer|weekend") ? low(t, 2).equals(",") ? 3 : 2 : 0;
        String who = low(t, i), v = low(t, i + 1);
        if (!who.matches("i|we|they|he|she")) return;
        LearnerCheck.Tok x = i + 1 < t.size() ? t.get(i + 1) : null;
        if (x == null) return;
        if (v.matches(DONE)) {
            boolean ends = i > 0;
            if (i == 0) {
                int n = t.size() - (stop(t, t.size() - 1) ? 1 : 0);
                String e = low(t, n - 1);
                ends = e.equals("yesterday") && n > 3 && !low(t, n - 2).matches("about|from|since|until|like|than|of|before|and|or")
                        || low(t, n - 2).equals("last") && e.matches("week|month|year|night") && n > 4 && !low(t, n - 3).matches("the|this|about|from|since|of|before");
            }
            if (ends) for (int k = i + 2; k < t.size(); k++) if (stop(t, k) && k < t.size() - 1 || low(t, k).matches("that|when|who|what|where|if|because|i|we|he|she|they|every|will|would|was|were|did|had")) ends = false;
            if (ends) {
                // I visit the shop my brother opened yesterday: the time is the other verb's
                for (int k = i + 2; i == 0 && k < t.size() - 2; k++) if (EnglishVerbs.irregularPast(low(t, k)) != null || low(t, k).matches("[a-z]{2,}ed")) return;
                String to = EnglishVerbs.past(v);
                add(out, x, x, to, "EN_PAST_TIME", "The time is over, so the past: „" + to + "“.", "زمان تمام شده است، پس گذشته: «" + to + "».");
            }
        }
        // since 2015, since Monday: from then until now
        String third = who.matches("he|she") ? "has" : "have";
        if (i == 0) for (int k = 2; k < t.size() - 1 && k < 9; k++) {
            if (stop(t, k)) break;
            boolean since = low(t, k).equals("since") && low(t, k + 1).matches("(19|20)[0-9]{2}|(mon|tues|wednes|thurs|fri|satur|sun)day|yesterday|january|february|march|april|may|june|july|august|september|october|november|december|last");
            // I live here since five years: the two words are told on their own
            since |= low(t, k).equals("since") && low(t, k + 1).matches("[2-9]|[1-9][0-9]|two|three|four|five|six|seven|eight|nine|ten|many") && low(t, k + 2).matches("years|months|weeks") && !low(t, k + 3).equals("ago");
            boolean years = low(t, k).equals("for") && low(t, k + 1).matches("[0-9]+|two|three|four|five|six|seven|eight|nine|ten|many|a") && low(t, k + 2).matches("(long )?(years|months|time|year)|long") && (stop(t, k + 3) || low(t, k + 3).equals("time"));
            String b = v.equals("lives") ? "live" : v.equals("works") ? "work" : v.equals("knows") ? "know" : v.equals("studies") ? "study" : v.equals("learns") ? "learn" : v;
            if (since && b.matches("live|work|know|study|learn") || years && b.equals("know")) {
                String to = third + " " + EnglishVerbs.participle(b);
                add(out, x, x, to, "EN_SINCE", "From then until now is the present perfect: „" + t.get(0).text + " " + to + "“.", "از آن زمان تا حالا با حال کامل گفته می‌شود: «" + t.get(0).text + " " + to + "».");
                break;
            }
            // I am living here since 2019 → have been living
            if (since && v.matches("am|is|are") && low(t, 2).matches("living|working|learning|studying|waiting")) {
                add(out, x, x, third + " been", "EN_SINCE", "From then until now is the present perfect: „" + t.get(0).text + " " + third + " been " + low(t, 2) + "“.",
                        "از آن زمان تا حالا با حال کامل گفته می‌شود: «" + t.get(0).text + " " + third + " been " + low(t, 2) + "».");
                break;
            }
            if (since && v.matches("am|is|are") && !low(t, 2).matches("not|better|happier|.*ing|.*er|married|much|so|even|a|no")) {
                add(out, x, x, third + " been", "EN_SINCE", "From then until now is the present perfect: „" + t.get(0).text + " " + third + " been“.",
                        "از آن زمان تا حالا با حال کامل گفته می‌شود: «" + t.get(0).text + " " + third + " been».");
                break;
            }
        }
    }

    private static final String FEELING = "happy|tired|sick|ill|hungry|thirsty|sad|angry|busy|late|old|young|tall|beautiful|nice|good|bad|ready|sure|afraid|bored|cold|hot|kind|friendly|expensive|small|big";

    // They happy. My brother very tired. → is; Is raining today. → It is raining
    private static void noVerb(List<LearnerCheck.Tok> t, List<Exercises.Issue> out) {
        int n = t.size() - 1;
        if (n < 2 || !low(t, n).equals(".")) return;
        String w = low(t, 0);
        if (w.matches("is|was") && low(t, 1).matches("a|an|very|raining|snowing|cold|hot|important|difficult|easy|possible|necessary|good|nice|too") && n >= 2) {
            for (int k = 1; k < n; k++) if (stop(t, k)) return;
            add(out, t.get(0), t.get(0), "It " + w, "EN_SUBJECT", "An English sentence needs a subject: „It " + w + " …“.", "جمله‌ی انگلیسی همیشه فاعل می‌خواهد: «It " + w + " …».");
            return;
        }
        int k = w.matches("i|he|she|we|they|it") ? 1 : w.matches("my|his|her|our|your|their") && low(t, 1).matches(FAMILY + "|house|car|job|room|english") ? 2 : 0;
        if (k == 0) return;
        int subject = k - 1;
        if (low(t, k).matches("very|so|not|too|really|always")) k++;
        if (k != n - 1 || !low(t, k).matches(FEELING)) return;
        String be = w.equals("i") ? "am" : w.matches("we|they") ? "are" : "is";
        LearnerCheck.Tok a = t.get(subject);
        add(out, a, a, a.text + " " + be, "EN_NO_VERB", "The verb is missing: „" + (subject == 1 ? t.get(0).text + " " : "") + a.text + " " + be + " …“.",
                "فعل جمله جا افتاده است: «" + (subject == 1 ? t.get(0).text + " " : "") + a.text + " " + be + " …».");
    }

    /** The current year, for "in 2015": a time that is over. */
    static boolean yearOver(String year) {
        return year.matches("(19|20)[0-9]{2}") && Integer.parseInt(year) < java.util.Calendar.getInstance(Locale.ROOT).get(java.util.Calendar.YEAR);
    }
}
