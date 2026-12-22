package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The learning helpers of the speaking and writing drills: a mistake practised on a new sentence of its rule
 * ({@link MistakeRound}), mistakes of Shadowing and dictation noted on course words ({@link SkillNotes}), why a
 * word order was wrong ({@link OrderHelp}), the sound tip of a missed word ({@link SoundTips}), the hint of a
 * dictation item asked again ({@link DictationRetry}) and sentences with the learner's own words ({@link OwnWords}).
 */
public final class SpeakDrillTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String A = "app/src/main/assets/";

    public static void main(String[] args) throws IOException {
        mistakeRound();
        orderHelp();
        soundTips();
        dictationRetry();
        ownWords();
        withData();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static void mistakeRound() {
        int need = GrammarProgress.MISTAKE_RIGHT;
        // kept right, then the new sentence right: the new one takes it off
        eq(MistakeRound.RIGHT, MistakeRound.effect(false, true, 0, need, true), "kept right counts first");
        eq(MistakeRound.RIGHT, MistakeRound.effect(true, true, 1, need, true), "fresh right after kept right clears");
        // the kept question alone never clears it
        eq(MistakeRound.NOTHING, MistakeRound.effect(false, true, 1, need, true), "kept right again: not off the list");
        // a new sentence right before the kept one was: nothing yet
        eq(MistakeRound.NOTHING, MistakeRound.effect(true, true, 0, need, true), "fresh right alone: not yet");
        eq(MistakeRound.WRONG, MistakeRound.effect(true, false, 1, need, true), "fresh wrong");
        eq(MistakeRound.WRONG, MistakeRound.effect(false, false, 0, need, true), "kept wrong");
        // no new sentence for this lesson: as before
        eq(MistakeRound.RIGHT, MistakeRound.effect(false, true, 1, need, false), "no fresh: kept counts");

        List<int[]> p = MistakeRound.plan(new boolean[]{true, false, true, true}, 4);
        eq(3, p.size(), "plan stops before cutting a pair");
        eq("0.0 0.1 1.0", join(p), "plan: kept then fresh");
        eq("0.0 0.1 1.0 2.0 2.1", join(MistakeRound.plan(new boolean[]{true, false, true, true}, 5)), "plan of 5");
        eq(1, MistakeRound.plan(new boolean[]{false}, 10).size(), "one without fresh");
        eq(2, MistakeRound.plan(new boolean[]{true}, 1).size(), "the first pair is kept whole");
        eq(0, MistakeRound.plan(new boolean[0], 10).size(), "nothing");
        // a pair that does not fit is passed over: a later single question still fits
        eq("0.0 0.1 1.0 1.1 2.0 2.1 3.0 3.1 5.0", join(MistakeRound.plan(new boolean[]{true, true, true, true, true, false}, 9)),
                "plan: a later single fits");

        // a rotation: a new sentence that cannot be made again is left out, not the kept question asked twice
        eq("[0, 2, 3, 2]", Arrays.toString(MistakeRound.restored(new boolean[]{false, true, false, false},
                new boolean[]{false, false, false, false}, 3)), "restored: the missing fresh one left out, at moved back");
        eq("[0, 1, 2, 2]", Arrays.toString(MistakeRound.restored(new boolean[]{false, true, false},
                new boolean[]{false, true, false}, 2)), "restored: all made again");
        eq("[0, 1, 1]", Arrays.toString(MistakeRound.restored(new boolean[]{false, false, true},
                new boolean[]{false, false, false}, 1)), "restored: one after at left out, at kept");
        eq("[0]", Arrays.toString(MistakeRound.restored(new boolean[]{true}, new boolean[]{false}, 0)), "restored: nothing left");
    }

    static String join(List<int[]> p) {
        StringBuilder b = new StringBuilder();
        for (int[] x : p) b.append(b.length() > 0 ? " " : "").append(x[0]).append('.').append(x[1]);
        return b.toString();
    }

    static Dict de;

    static void orderHelp() throws IOException {
        de = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        String s = "Ich gehe heute ins Kino.";
        boolean[] o = OrderHelp.outOfPlace(Arrays.asList("Ich", "heute", "ins", "Kino", "gehe"), s);
        eq("[false, false, false, false, true]", Arrays.toString(o), "the verb put last is out of place");
        o = OrderHelp.outOfPlace(Arrays.asList("ich", "gehe", "heute", "ins", "Kino"), s);
        eq("[false, false, false, false, false]", Arrays.toString(o), "right order: nothing out of place (capitals do not count)");

        OrderHelp.Help h = OrderHelp.explain(s, Lang.DE, Lang.EN, de);
        eq(OrderHelp.LESSON_V2, h.lesson, "main clause: the V2 lesson");
        eq(1, h.verb, "main clause: gehe is the verb");
        ok(h.text.contains("second"), "main clause: second");
        h = OrderHelp.explain(s, Lang.DE, Lang.FA, de);
        ok(h.text.contains("جایگاه دوم"), "main clause in Persian");

        h = OrderHelp.explain("Ich bleibe zu Hause, weil ich krank bin.", Lang.DE, Lang.EN, de);
        eq(OrderHelp.LESSON_WEIL, h.lesson, "weil: its lesson");
        ok(h.text.contains("“weil”") && h.text.contains("Persian"), "weil: after weil, like in Persian (English quotes)");
        eq(7, h.verb, "weil: bin is the verb (the clause's end)");
        h = OrderHelp.explain("Weil es regnet, bleiben wir zu Hause.", Lang.DE, Lang.FA, de);
        eq(OrderHelp.LESSON_WEIL, h.lesson, "weil first");
        eq(2, h.verb, "weil first: regnet");
        ok(h.text.contains("«weil»") && h.text.contains("فارسی"), "weil in Persian");
        h = OrderHelp.explain("Ich weiß, dass er morgen kommt.", Lang.DE, Lang.EN, de);
        eq(5, h.verb, "dass: kommt");

        h = OrderHelp.explain("Kommst du morgen?", Lang.DE, Lang.EN, de);
        eq(0, h.verb, "yes/no question: the verb first");
        ok(h.text.contains("first"), "yes/no question text");
        h = OrderHelp.explain("Wo wohnst du?", Lang.DE, Lang.EN, de);
        eq(1, h.verb, "W-question: the verb second");
        h = OrderHelp.explain("Heute kauft meine Mutter Brot.", Lang.DE, Lang.EN, de);
        eq(1, h.verb, "a regular verb form (kauft)");
        h = OrderHelp.explain("Ich habe gestern Pizza gegessen.", Lang.DE, Lang.EN, de);
        eq(1, h.verb, "the participle is not the conjugated verb");
        h = OrderHelp.explain("I drink tea every day.", Lang.EN, Lang.EN, de);
        eq(OrderHelp.LESSON_EN, h.lesson, "English: its lesson");
        ok(!OrderHelp.finite("Kino") && !OrderHelp.finite("heute") && OrderHelp.finite("ist"), "finite forms");
        orderHelpFixes();
        orderHelpQuotes();
    }

    /** The word marked as the verb, or "-". */
    static String verbOf(String s) {
        OrderHelp.Help h = OrderHelp.explain(s, Lang.DE, Lang.EN, de);
        return h == null ? null : h.verb < 0 ? "-" : SentenceDrills.pieces(s).get(h.verb);
    }

    static String lessonOf(String s) {
        return OrderHelp.explain(s, Lang.DE, Lang.EN, de).lesson;
    }

    static void orderHelpFixes() {
        // a first word that only looks like a verb form: a possessive, bitte, danke, a noun
        eq("arbeitet", verbOf("Meine Mutter arbeitet heute."), "Meine is no verb");
        eq("ist", verbOf("Essen ist gesund."), "Essen is a noun here");
        eq("macht", verbOf("Lernen macht Spaß."), "Lernen is a noun here");
        eq("ist", verbOf("Danke, das ist nett."), "danke is no verb");
        eq("wohnt", verbOf("Sein Bruder wohnt in Wien."), "sein: a possessive");
        eq("geht", verbOf("Der alte Mann geht nach Hause."), "a longer first part");
        // commands: the verb first, the imperative lesson
        eq("Komm", verbOf("Komm bitte morgen!"), "du-imperative");
        eq(OrderHelp.LESSON_IMP, lessonOf("Komm bitte morgen!"), "command: its lesson");
        eq("Rufen", verbOf("Rufen Sie bitte morgen an!"), "Sie-imperative");
        eq("Kommen", verbOf("Kommen Sie bitte herein!"), "Sie-imperative 2");
        eq("sperren", verbOf("Bitte sperren Sie meine Karte."), "bitte + Sie-imperative");
        eq(OrderHelp.LESSON_IMP, lessonOf("Bitte sperren Sie meine Karte."), "bitte + Sie-imperative: its lesson");
        eq("Geh", verbOf("Geh nach Hause!"), "geh");
        ok(OrderHelp.explain("Komm bitte morgen!", Lang.DE, Lang.EN, de).text.contains("command"), "command text");
        ok(OrderHelp.explain("Komm bitte morgen!", Lang.DE, Lang.FA, de).text.contains("امری"), "command text in Persian");
        eq("Kommst", verbOf("Kommst du morgen?"), "a yes/no question is no command");
        // damit: a subordinator only after a comma
        eq(OrderHelp.LESSON_V2, lessonOf("Was machst du damit?"), "damit at the end: with it");
        eq("kann", verbOf("Damit kann ich nichts anfangen."), "damit first: with it");
        eq(OrderHelp.LESSON_V2, lessonOf("Ich bin damit zufrieden."), "damit inside a clause");
        eq(OrderHelp.LESSON_WEIL, lessonOf("Ich lerne viel, damit ich die Prüfung bestehe."), ", damit: so that");
        eq("bestehe", verbOf("Ich lerne viel, damit ich die Prüfung bestehe."), ", damit: its verb at the end");
        // a subordinator only at the start of a clause, in small letters unless the sentence starts with it
        eq(OrderHelp.LESSON_V2, lessonOf("Die Ehe ist schön."), "die Ehe is no ehe");
        eq(OrderHelp.LESSON_WEIL, lessonOf("Als ich Kind war, wohnte ich in Berlin."), "als: a clause");
        eq("war", verbOf("Als ich Kind war, wohnte ich in Berlin."), "als: war at its end");
        eq(OrderHelp.LESSON_V2, lessonOf("Er ist größer als ich."), "als inside: a comparison");
        // question phrases: the verb after the whole phrase
        eq("bist", verbOf("Wie alt bist du?"), "wie alt");
        eq("dauert", verbOf("Wie lange dauert der Kurs?"), "wie lange (lange is no verb here)");
        eq("liest", verbOf("Welches Buch liest du?"), "welches Buch");
        eq("hast", verbOf("Was für ein Auto hast du?"), "was für ein Auto");
        eq("beginnt", verbOf("Um wie viel Uhr beginnt der Kurs?"), "um wie viel Uhr");
        OrderHelp.Help w = OrderHelp.explain("Wie alt bist du?", Lang.DE, Lang.EN, de);
        ok(w.text.contains("phrase") && w.text.contains("second"), "W-question text: " + w.text);
        ok(OrderHelp.explain("Heute gehe ich ins Kino.", Lang.DE, Lang.EN, de).text.contains("not always the second word"),
                "V2: the second part, not the second word");
        ok(!OrderHelp.explain("Heute gehe ich ins Kino.", Lang.DE, Lang.EN, de).text.contains("«"), "English text: no Persian quotes");
        ok(OrderHelp.explain("Ich bleibe hier, weil ich krank bin.", Lang.DE, Lang.FA, de).text.contains("به آخر جمله‌ی وابسته می‌رود"),
                "Persian: the end of that clause");
        // English: a question has its own line
        OrderHelp.Help q = OrderHelp.explain("Where do you live?", Lang.EN, Lang.EN, de);
        ok(q.text.contains("helping verb") && q.text.contains("before the subject"), "English question: " + q.text);
        ok(!OrderHelp.explain("I drink tea every day.", Lang.EN, Lang.EN, de).text.contains("helping verb"), "English statement");
        ok(OrderHelp.explain("Where do you live?", Lang.EN, Lang.FA, de).text.contains("فعل کمکی"), "English question in Persian");
    }

    /** The verb marked, and the lesson, as "lesson:verb" ("-" for no verb, null for no rule). */
    static String markOf(String s) {
        OrderHelp.Help h = OrderHelp.explain(s, Lang.DE, Lang.EN, de);
        return h == null ? null : h.lesson.replace("de-", "") + ":" + (h.verb < 0 ? "-" : SentenceDrills.pieces(s).get(h.verb));
    }

    /** Quotes, longer first parts, clause ends and the commands of the Javadoc: never a wrong word as the verb. */
    static void orderHelpQuotes() {
        String yn = "word-order-v2:", imp = "imperative:", weil = "weil-dass:";
        // a colon before a capital starts a new clause: the adverb "Lange" is no verb of a question
        String colon = markOf("Lange hatte ihn eine Frage zurückgehalten: Müsste er dafür seine Staatsangehörigkeit aufgeben?");
        ok(!(yn + "Lange").equals(colon), "colon: Lange is not the verb: " + colon);
        // a quoted question is no command; the reporting clause after it does not hide the question
        eq(yn + "Haben", markOf("„Haben Sie auch Koriander?“, fragt sie."), "quoted question + fragt sie");
        eq(yn + "Haben", markOf("„Haben Sie Zeit?“"), "quoted question");
        eq(yn + "Können", markOf("„Können Sie heute Vormittag kommen?“, fragt sie."), "quoted question 2");
        ok(OrderHelp.explain("„Haben Sie Zeit?“", Lang.DE, Lang.EN, de).text.contains("yes/no"), "quoted question: its rule");
        eq(yn + "ist", markOf("„Was ist los?“"), "quoted W-question");
        eq(yn + "Bist", markOf("„Bist du Navid? Ich bin Jonas, dein Mitbewohner!“"), "the first sentence of a quote");
        eq(yn + "Soll", markOf("„Soll ich etwa mit dem Fahrrad nach Teheran fahren?“"), "quoted Soll-question");
        eq(yn + "Hast", markOf("„Und, Papa? Hast du alles verstanden?“, fragt sie."), "not the participle");
        eq(yn + "sagt", markOf("„So, bitte“, sagt er und schreibt sofort wieder an Shirin."), "bitte is no verb: the verb after the quote");
        eq(yn + "erklärte", markOf("„Die Berufsbezeichnung ‚Ingenieur‘ ist in Deutschland gesetzlich geschützt“, erklärte sie."),
                "the reporting clause when the quote is not sure");
        eq(imp + "Antworte", markOf("Antworte bitte!"), "antworte is the command, not bitte");
        eq(yn + "sagte", markOf("„Wissen Sie“, sagte sie, „im Frühling dachte ich …“"), "Wissen Sie is no command");
        // the verb of the main clause, not a word of its first part
        eq(yn + "spiele", markOf("Mit meinen Freunden spiele ich Fußball."), "not meinen");
        eq(yn + "parkten", markOf("In einer engen Straße parkten Autos auf der rechten Seite."), "not engen after einer");
        eq(yn + "schauten", markOf("Alle schauten ihn überrascht an."), "not the participle-like überrascht");
        eq(yn + "fahre", markOf("Um halb acht fahre ich mit dem Bus zur Arbeit."), "a time phrase first");
        eq(yn + "unterschreibt", markOf("Eine Woche später unterschreibt sie den Mietvertrag."), "a longer first part");
        eq(yn + "zahlt", markOf("Wer mehr Quadratmeter hat, zahlt auch mehr für Hausreinigung."), "a W-clause first: the verb after its comma");
        eq(yn + "klingt", markOf("„Was Sie beschreiben, klingt nach einer schweren Erschöpfung“, sagte sie schließlich."), "a W-clause in a quote");
        eq(yn + "verstand", markOf("Welche Unterlagen das waren, verstand er leider nicht."), "welche … waren, verstand");
        eq(yn + "arbeitete", markOf("Um die Miete zu bezahlen, arbeitete er nachts."), "um … zu first");
        eq(yn + "-", markOf("Sabine, die als Buchhalterin arbeitete, erklärte ihr die Regel."), "not the verb of a relative clause");
        eq(weil + "sah", markOf("Als Fatemeh ihre Tochter sah, umarmte sie sie."), "als + a name: a clause");
        eq(imp + "lass", markOf("„Aber lass uns nicht gegeneinander kämpfen, sondern gemeinsam eine Lösung finden.“"),
                "aber + a command, not the infinitive at the end of a clause");
        eq(yn + "wollten", markOf("Sie wollten nicht gegeneinander kämpfen, sondern reden."), "the modal, not the infinitive");
        // weil, dass, wenn …: the clause ends at a dash or comma, a quote inside is passed over, the last word is a verb
        eq(weil + "klingelt", markOf("Ins Wohnzimmer darf man erst, wenn ein Glöckchen klingelt – das ist ein alter Brauch."), "a dash ends the clause");
        eq(weil + "bedeutet", markOf("Und Reza hat gelernt, dass ein deutsches Ja wirklich Ja bedeutet – und ein Nein auch Nein."), "a dash ends the dass clause");
        eq(weil + "sagt", markOf("Wenn Reza „Ach, ich weiß nicht“ sagt, fragt Frau Hoffmann nach."), "the quote inside is passed over");
        eq(yn + "komme", markOf("Wenn ja, komme ich."), "wenn ja: no verb at its end");
        eq(weil + "würde", markOf("Er hatte Angst, als Querulant zu gelten, und fragte sich, ob ein Streit alles schlimmer machen würde."),
                "als … zu gelten is no clause");
        eq(yn + "hörte", markOf("Ladan hörte aus dem Wohnzimmer zu und tat so, als würde sie lesen."), "als würde: als ob");
        eq(weil + "anrief", markOf("Trotzdem zögerte sie eine Woche, bevor sie anrief."), "a separable verb at the end");
        eq(yn + "müsste", markOf("Als Selbstständige müsste sie Geld zurücklegen."), "als + a noun: no clause");
        // the commands of the Javadoc
        eq(imp + "Warte", markOf("Warte auf mich!"), "warte: warten, not waren");
        eq(imp + "Arbeite", markOf("Arbeite nicht so viel!"), "arbeite");
        eq(imp + "Mach", markOf("Mach das Fenster zu!"), "das Fenster is the object");
        eq(imp + "Sag", markOf("Sag das nicht!"), "sag das");
        eq(imp + "Kauf", markOf("Kauf das Brot!"), "kauf, though der Kauf is a noun");
        eq(imp + "Rede", markOf("Rede nicht!"), "rede, though die Rede is a noun");
        eq(yn + "-", markOf("Ist das schön!"), "an exclamation is no command");
        eq(yn + "-", markOf("Ruhe bitte!"), "Ruhe bitte is no command");
        ok(OrderHelp.finite("warte", de) && OrderHelp.finite("arbeite", de) && OrderHelp.finite("antworte", de),
                "-te forms of -ten verbs");
        eq(yn + "-", markOf("Sabine, die kommt, ist nett."), "a relative clause after a name: no verb");
        eq(yn + "-", markOf("Der Mann, der dort wohnt, ist nett."), "a relative clause: no verb");
        // English: a question in quotes is still a question
        ok(OrderHelp.explain("“Where do you live?”", Lang.EN, Lang.EN, de).text.contains("helping verb"), "English quoted question");
    }

    static void soundTips() {
        eq("u-ue", SoundTips.groupOf("müde", Lang.DE), "ü");
        eq("o-oe", SoundTips.groupOf("schön", Lang.DE), "ö before sch");
        eq("ch-sch", SoundTips.groupOf("Schule", Lang.DE), "sch");
        eq("ch-sch", SoundTips.groupOf("ich", Lang.DE), "ch");
        for (String w : new String[]{"Hochschule", "Nachspeise", "Buchstabe"})
            eq("ch-sch", SoundTips.groupOf(w, Lang.DE), "a compound keeps its ch: " + w);
        ok(!"ch-sch".equals(SoundTips.groupOf("sechs", Lang.DE)), "chs in sechs is ks");
        eq("z-s", SoundTips.groupOf("Zeit", Lang.DE), "z");
        eq("h", SoundTips.groupOf("Haus", Lang.DE), "h at the start");
        eq("u-ue", SoundTips.groupOf("Mutter", Lang.DE), "u");
        eq(null, SoundTips.groupOf("ein", Lang.DE), "nothing special");
        eq("th-s", SoundTips.groupOf("think", Lang.EN), "th");
        eq("th-d", SoundTips.groupOf("mother", Lang.EN), "voiced th");
        eq("w-v", SoundTips.groupOf("very", Lang.EN), "v");
        eq("w-v", SoundTips.groupOf("water", Lang.EN), "w");
        eq("i-ee", SoundTips.groupOf("sheep", Lang.EN), "ee");
        eq("clusters", SoundTips.groupOf("school", Lang.EN), "s + consonant");
        SoundTips.Tip t = SoundTips.pick(Arrays.asList("du", "ein", "müde"), Lang.DE, Arrays.asList("u-ue", "z-s"));
        eq("müde", t.word, "the first word with a group");
        eq("u-ue", t.group, "its group");
        eq(null, SoundTips.pick(Arrays.asList("Zeit"), Lang.DE, Collections.singletonList("u-ue")), "a group the app does not have");
        eq(null, SoundTips.pick(Arrays.asList("müde"), Lang.DE, Collections.emptyList()), "no groups read");
        ok(!SoundTips.english("u-ue").isEmpty() && SoundTips.english("nope").isEmpty(), "English tips");
        // letters said otherwise: no tip of their usual sound
        for (String w : new String[]{"who", "whole", "whose", "write", "wrong"}) eq(null, SoundTips.groupOf(w, Lang.EN), "no w sound: " + w);
        eq("w-v", SoundTips.groupOf("what", Lang.EN), "wh is w");
        for (String w : new String[]{"head", "bread", "great", "learn", "break", "heart", "idea", "year"})
            eq(null, SoundTips.groupOf(w, Lang.EN), "ea that is no long ee: " + w);
        for (String w : new String[]{"eat", "tea", "speak", "please", "teachers", "cleaning"})
            eq("i-ee", SoundTips.groupOf(w, Lang.EN), "long ea: " + w);
        for (String w : new String[]{"although", "themselves", "therefore", "otherwise", "bother", "gather", "mothers", "others"})
            eq("th-d", SoundTips.groupOf(w, Lang.EN), "voiced th: " + w);
        eq(null, SoundTips.groupOf("Thomas", Lang.EN), "th said t");
        for (String w : new String[]{"sechs", "wachsen", "bisschen", "Chef", "Chance", "Mäuschen"})
            eq(null, SoundTips.groupOf(w, Lang.DE), "no ch or sch sound: " + w);
        eq("ch-sch", SoundTips.groupOf("nächste", Lang.DE), "chst: the ch of ich");
        for (String w : new String[]{"wächst", "Wachstum", "wachsen", "Fuchs", "Achse", "Wechsel"})
            ok(!"ch-sch".equals(SoundTips.groupOf(w, Lang.DE)), "chs is ks: " + w);
        for (String w : new String[]{"zunächst", "nächsten", "Nächstes"})
            eq("ch-sch", SoundTips.groupOf(w, Lang.DE), "nächst-, höchst-: the ch of ich: " + w);
        eq("ch-sch", SoundTips.groupOf("Milch", Lang.DE), "ch after l");
        eq(null, SoundTips.groupOf("Fräulein", Lang.DE), "äu is no u");
        eq(null, SoundTips.groupOf("Quelle", Lang.DE), "qu is no u");
        eq("u-ue", SoundTips.groupOf("Ausflug", Lang.DE), "the u after au");
        for (String g : new String[]{"u-ue", "o-oe", "ch-sch", "z-s", "h", "th-s", "w-v", "i-ee", "clusters"})
            ok(!SoundTips.english(g).contains("«"), "English quotes in the tip of " + g);
        ok(SoundTips.english("ch-sch").contains("sechs") && SoundTips.english("z-s").contains("ß"), "ch and s tips");
    }

    static void dictationRetry() {
        String text = "die Schüssel";
        boolean[] missed = Dictation.missed(text, "die Schusel");
        eq("die Sch_s_el", DictationRetry.hint(text, missed), "missed letters are gaps");
        eq("d_e _c_ü_s_l", DictationRetry.hint(text, new boolean[text.length()]), "nothing missed (a letter too many): never the whole answer");
        boolean[] all = new boolean[3];
        Arrays.fill(all, true);
        eq("a_c", DictationRetry.hint("abc", all), "all missed: every second letter shown");
        eq(Arrays.asList(1, 3), DictationRetry.toAsk(new boolean[]{false, true, false, true}, new boolean[4]), "the wrong ones");
        eq(Collections.emptyList(), DictationRetry.toAsk(new boolean[]{false, true, false}, new boolean[]{false, false, true}), "once");
    }

    static void ownWords() {
        Set<String> own = OwnWords.of(Arrays.asList("der Tisch", "sich freuen", "gehen", "to go", "an", "Guten Morgen"));
        ok(own.contains("tisch") && own.contains("freuen") && own.contains("gehen") && !own.contains("go"), "own words: " + own);
        ok(!own.contains("guten") && !own.contains("an"), "phrases and short words left out");
        ok(OwnWords.contains("Wir gehen nach Hause.", own, null), "the same word");
        ok(OwnWords.contains("Du gehst nach Hause.", own, null), "a form: gehst");
        ok(OwnWords.contains("Die Tische sind neu.", own, null), "a plural: Tische");
        ok(OwnWords.contains("Er freut sich.", own, null), "freut → freuen");
        ok(!OwnWords.contains("Sie liest ein Buch.", own, null), "none");
        ok(OwnWords.contains("Er ging nach Hause.", own, w -> w.equals("ging") ? Collections.singletonList("gehen") : null), "a base form");
        ok(!OwnWords.contains("Er ging.", own, w -> {
            throw new IllegalStateException();
        }), "bases that fail: only the simple forms");
        Set<Integer> m = OwnWords.matching(Arrays.asList("a b c", "Wir gehen.", "x y z", "Der Tisch."), own, null);
        eq(new HashSet<>(Arrays.asList(1, 3)), m, "matching places");

        Set<Integer> pref = new HashSet<>(Arrays.asList(0, 1, 2, 3, 4));
        List<Integer> r = OwnWords.round(40, 8, 7L, pref);
        eq(8, r.size(), "a round of 8");
        eq(8, new HashSet<>(r).size(), "no place twice");
        int mine = 0;
        for (int i : r) if (pref.contains(i)) mine++;
        eq(4, mine, "half from the own words");
        eq(r, OwnWords.round(40, 8, 7L, pref), "the same seed, the same round");
        r = OwnWords.round(10, 8, 3L, new HashSet<>(Arrays.asList(1, 2, 3, 4, 5, 6, 7, 8, 9)));
        eq(8, r.size(), "few others: more own sentences");
        r = OwnWords.round(5, 8, 3L, new HashSet<>(Collections.singletonList(2)));
        eq(5, r.size(), "a small pool: all of it");
        ok(r.contains(2), "the own one is in");
        eq(SentenceDrills.round(30, 8, 5L), OwnWords.round(30, 8, 5L, Collections.emptySet()), "nothing own: as before");
    }

    static void withData() throws IOException {
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Course c = new Course(null);
        Dict.Entry e = SkillNotes.entry(de, "Schule", null);
        ok(e != null, "Schule has an entry");
        eq(null, SkillNotes.entry(de, "und", null), "a conjunction is no word to note");
        eq(null, SkillNotes.entry(de, "xqzw", Collections.singletonList("yyyy")), "an unknown word");
        Dict.Entry g = SkillNotes.entry(de, "gehst", Collections.singletonList("gehen"));
        ok(g != null && g.word.equals("gehen"), "a form noted as its base");
        Course.WordState s = SkillNotes.note(c, Lang.DE, de, nouns, e, null, Course.SPEAKING, 1000L, false);
        ok(s != null && s.display.equals("die Schule"), "a noun with its article: " + (s == null ? null : s.display));
        eq(1, s.mistakes[Course.SPEAKING], "one speaking mistake");
        eq(1, c.weak(Lang.DE).size(), "it is a weak word");
        SkillNotes.note(c, Lang.DE, de, nouns, e, null, Course.SPELLING, 2000L, false);
        eq(1, s.mistakes[Course.SPELLING], "and one spelling mistake, on the same word");
        eq(1, c.weak(Lang.DE).size(), "still one word");
        eq(Course.SPELLING, Course.skill(SkillNotes.kindOf(Course.SPELLING)), "kind of spelling");
        eq(Course.SPEAKING, Course.skill(SkillNotes.kindOf(Course.SPEAKING)), "kind of speaking");
        eq(Arrays.asList("a", "B"), SkillNotes.distinct(Arrays.asList("a", "A", "B", "c"), 2), "distinct");
        // an English verb saved as "to go" is the entry go
        Dict en = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Dict.Entry go = SkillNotes.entry(en, "to go", null);
        ok(go != null && go.word.equals("go"), "to go: the entry go " + (go == null ? null : go.word));
        Dict.Entry house = SkillNotes.entry(en, "house", null);
        ok(house != null && house.word.equals("house"), "an English noun as before");

        // a new sentence of the same rule for a kept mistake
        Levels deL = Levels.read(new FileInputStream(A + "levels_de.txt"));
        Words words = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        File[] files = new File(A + "grammar").listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(files);
        List<Grammar.Lesson> all = new ArrayList<>();
        for (int i = 0; i < files.length; i++) all.addAll(Grammar.parse(new FileInputStream(files[i]), i * 1000));
        Grammar gr = new Grammar(all);
        Exercises ex = new Exercises(gr, nouns, deL, words, new Random(2))
                .allow(Exercises.Question.CHOICE, Exercises.Question.ORDER, Exercises.Question.ARTICLE);
        Grammar.Lesson v2 = gr.get(OrderHelp.LESSON_V2);
        ok(v2 != null && gr.get(OrderHelp.LESSON_WEIL) != null && gr.get(OrderHelp.LESSON_EN) != null, "the lessons the drill opens exist");
        Exercises.Question first = MistakeRound.fresh(ex, v2, "nothing like it");
        ok(first != null && !first.typed(), "a fresh question to tap");
        Exercises.Question other = MistakeRound.fresh(ex, v2, first.text());
        ok(other == null || !other.text().equals(first.text()), "never the kept question");
        eq(null, MistakeRound.fresh(ex, null, "x"), "no lesson");
    }
}
