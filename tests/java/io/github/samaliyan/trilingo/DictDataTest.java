package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The dictionaries, word levels and noun list themselves: everyday meanings first, everyday words there, files in step with tools/. */
public final class DictDataTest {
    static int checks, failures;

    static void eq(Object exp, Object got, String what) {
        checks++;
        if (exp == null ? got != null : !exp.equals(got)) {
            failures++;
            System.out.println("FAIL: " + what + " — expected <" + exp + "> got <" + got + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String ASSETS = "app/src/main/assets/";
    /** "en" / "de" → word → field ("en", "de", "fa") → its text. */
    static final Map<String, Map<String, Map<String, String>>> DICT = new HashMap<>();

    static List<String> lines(String file) throws IOException {
        return Files.readAllLines(Paths.get(file), StandardCharsets.UTF_8);
    }

    static String field(String lang, String word, String field) {
        Map<String, String> e = DICT.get(lang).get(word);
        return e == null ? "" : e.get(field);
    }

    /** All terms of a field, in order. */
    static List<String> terms(String text) {
        List<String> out = new ArrayList<>();
        if (!text.isEmpty()) for (String sense : text.split(";")) out.addAll(Arrays.asList(sense.substring(sense.indexOf(':') + 1).split(",")));
        return out;
    }

    static String first(String lang, String word, String field) {
        List<String> t = terms(field(lang, word, field));
        return t.isEmpty() ? null : t.get(0);
    }

    public static void main(String[] args) throws IOException {
        dictionaries();
        inStep();
        meanings();
        everyday();
        severalWords();
        everydayPersian();
        persian();
        pronouns();
        noInfinitives();
        labels();
        levels();
        nouns();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    /** Each line has a word and both other languages, and the app's reader finds it. */
    static void dictionaries() throws IOException {
        Set<String> kinds = new HashSet<>(Arrays.asList("noun", "verb", "adjective", "adverb", "pronoun", "preposition", "conjunction",
                "interjection", "number", "determiner", "proper noun", "phrase", "particle", "article"));
        for (Lang lang : new Lang[]{Lang.EN, Lang.DE}) {
            Map<String, Map<String, String>> all = new HashMap<>();
            DICT.put(lang.code, all);
            String file = ASSETS + "dict_" + lang.code + ".txt", other = lang == Lang.EN ? "de" : "en";
            Dict dict = Dict.read(lang, new FileInputStream(file));
            for (String line : lines(file)) {
                String[] c = line.split("\t", -1);
                if (c.length != 3 || !c[1].startsWith(other + "=") || !c[2].startsWith("fa=")) {
                    ok(false, "form of the line: " + line);
                    continue;
                }
                Map<String, String> e = new HashMap<>();
                e.put(other, c[1].substring(3));
                e.put("fa", c[2].substring(3));
                eq(null, all.put(c[0], e), "one line for " + c[0]);
                for (String text : e.values()) {
                    String[] senses = text.split(";");
                    Set<String> seen = new HashSet<>();
                    boolean good = senses.length <= 4;
                    for (String s : senses) {
                        int i = s.indexOf(':');
                        String[] t = s.substring(i + 1).split(",", -1);
                        good &= i > 0 && kinds.contains(s.substring(0, i)) && seen.add(s.substring(0, i)) && t.length <= 7
                                && new HashSet<>(Arrays.asList(t)).size() == t.length && !Arrays.asList(t).contains("") && !s.contains("|");
                    }
                    ok(good, "senses of " + c[0] + ": " + text);
                }
                ok(!c[2].matches(".*[\u064A\u0643].*"), "Persian letters, not Arabic ones: " + line);
                Dict.Entry found = dict.find(c[0]);
                ok(found != null && found.word.equalsIgnoreCase(c[0]), "found: " + c[0]);
            }
            ok(all.size() > 7000, lang.code + ": " + all.size() + " entries");
            // the most frequent words first: the place decides between two words (police and Police, رنگ → color)
            Map<String, Integer> rank = new HashMap<>();
            for (String w : lines(ASSETS + "words_" + lang.code + ".txt")) rank.putIfAbsent(w.toLowerCase(java.util.Locale.ROOT), rank.size());
            List<Integer> places = new ArrayList<>();
            for (String line : lines(file)) {
                Integer r = rank.get(line.split("\t")[0].toLowerCase(java.util.Locale.ROOT));
                if (r != null) places.add(r);
            }
            List<Integer> sorted = new ArrayList<>(places);
            java.util.Collections.sort(sorted);
            int far = 0;
            for (int i = 0; i < places.size(); i++) if (Math.abs(java.util.Collections.binarySearch(sorted, places.get(i)) - i) > 800) far++;
            ok(far < 60, lang.code + ": " + far + " entries far from their place by frequency");
        }
    }

    /** What was changed by hand stands in tools/ too: building the files again must not bring the old text back. */
    static void inStep() throws IOException {
        Map<String, String> fixes = new HashMap<>();
        for (String line : lines("tools/dict_fixes.tsv")) {
            String[] c = line.split("\t", -1);
            if (c.length >= 5 && !c[0].equals("dict")) fixes.put(c[0] + "\t" + c[1] + "\t" + c[2], c[4]);
        }
        for (Map.Entry<String, String> f : fixes.entrySet()) {
            String[] k = f.getKey().split("\t");
            if (fixes.containsKey(k[0] + "\t" + k[1] + "\t*")) ok(!DICT.get(k[0]).containsKey(k[1]), "dict_fixes.tsv: taken out: " + k[0] + " " + k[1]);
            else eq(f.getValue(), field(k[0], k[1], k[2]), "dict_fixes.tsv: " + k[0] + " " + k[1] + " " + k[2]);
        }
        for (String line : lines("tools/dict_additions.txt")) {
            String[] c = line.split("\t");
            if (line.startsWith("#")) continue;
            eq(c[2] + "\t" + c[3], (c[0].equals("en") ? "de=" : "en=") + field(c[0], c[1], c[0].equals("en") ? "de" : "en")
                    + "\tfa=" + field(c[0], c[1], "fa"), "dict_additions.txt: " + c[0] + " " + c[1]);
        }
        Map<String, String> nouns = new HashMap<>();
        for (String line : lines(ASSETS + "de_nouns.txt")) nouns.put(line.split("\t")[0], line.split("\t", 2)[1]);
        for (String line : lines("tools/nouns_fixes.tsv")) {
            String[] c = line.split("\t", -1);
            if (!line.startsWith("#") && c.length == 2) eq(c[1].equals("-") ? null : c[1], nouns.get(c[0]), "nouns_fixes.tsv: " + c[0]);
        }
        for (String line : lines("tools/words_additions.txt")) {
            String[] c = line.split("\t");
            if (!line.startsWith("#") && c.length == 3) ok(words(c[0]).contains(c[1]), "words_additions.txt: " + line);
        }
    }

    private static final Map<String, Set<String>> WORDS = new HashMap<>();

    static Set<String> words(String lang) throws IOException {
        if (!WORDS.containsKey(lang)) WORDS.put(lang, new HashSet<>(lines(ASSETS + "words_" + lang + ".txt")));
        return WORDS.get(lang);
    }

    /** Word | first German or English translation | first Persian one: the same, most common meaning. */
    static final String FIRST = "de bist|are|هستی;de möchte|would like|خواستن;de mochte|liked|دوست داشت;de gesehen|seen|دیده‌شده;de trank|drank|نوشید;de hätte|would have|می‌داشت;"
            // compounds and set phrases that the word parts answered wrongly (Schichtplan: "layer plan"), written by hand in 2.10
            + "de Schichtplan|shift schedule|برنامه‌ی شیفت‌ها;de Wohnungsamt|housing office|اداره‌ی مسکن;de Kinderarzt|paediatrician|پزشک کودکان;"
            + "de Kaltmiete|basic rent|اجاره‌ی خالص;de Neuseeland|New Zealand|نیوزیلند;de Führungszeugnis|criminal record certificate|گواهی عدم سوءپیشینه;"
            + "de Mülltrennung|waste separation|تفکیک زباله;de sich umziehen|get changed|لباس عوض کردن;de Bescheid sagen|let someone know|خبر دادن به کسی;"
            + "de Viel Glück|good luck|موفق باشی;de abmachen|agree on|قرار گذاشتن;de barrierefrei|accessible|مناسب برای افراد کم‌توان;"
            + "de wäre|would be|می‌بود;de worden|been|شده در جمله‌ی مجهول;de um|at|در ساعت;de schon|already|قبلاً;de ihnen|them|به آن‌ها;de Ihnen|you|به شما;de ihm|him|به او;"
            + "de dauern|last|طول کشیدن;de Technik|technology|فناوری;de pleite|broke|بی‌پول;de Bahn|train|قطار;de anmachen|switch on|روشن کردن;de Koks|cocaine|کوکائین;"
            + "en mark|Zeichen|علامت;en paint|malen|نقاشی کردن;en vessel|Schiff|کشتی;en fuse|Sicherung|فیوز;en pitcher|Krug|پارچ;en starter|Vorspeise|پیش‌غذا;"
            + "en extinct|ausgestorben|منقرض‌شده;en cape|Umhang|شنل;en defer|aufschieben|به تعویق انداختن;en offensive|beleidigend|توهین‌آمیز;en forgery|Fälschung|جعل;"
            + "de Kosten|costs|هزینه‌ها;de Schulden|debts|بدهی‌ها;de Träne|tear|اشک;de Tropfen|drop|قطره;de Versprechen|promise|قول;"
            + "de Rahmen|frame|قاب;de Haken|hook|قلاب;de Rippe|rib|دنده;de Interpret|performer|اجراکننده;de Abort|toilet|مستراح;"
            + "en your|dein|مال تو;en so|so|این‌قدر;en right|richtig|درست;en because|weil|چون;"
            + "en leave|verlassen|ترک کردن;en someone|jemand|کسی;en left|links|چپ;en best|beste|بهترین;"
            + "en actually|eigentlich|در واقع;en pretty|hübsch|خوشگل;en use|benutzen|استفاده کردن;en since|seit|از;"
            + "en each|jeder|هر;en doctor|Arzt|پزشک;en second|zweite|دوم;en damn|verdammt|لعنتی;en inside|drinnen|داخل;"
            + "en though|obwohl|اگرچه;en speak|sprechen|حرف زدن;en hurry|sich beeilen|عجله کردن;en outside|draußen|بیرون;"
            + "en order|Bestellung|سفارش;en pick|aussuchen|انتخاب کردن;en catch|fangen|گرفتن;"
            + "en drop|fallen lassen|انداختن;en clean|sauber|تمیز;en wonder|sich fragen|از خود پرسیدن;"
            + "en building|Gebäude|ساختمان;en finish|beenden|تمام کردن;en during|während|در طول;en wear|tragen|پوشیدن;"
            + "en middle|Mitte|وسط;en letter|Brief|نامه;en fool|Dummkopf|احمق;en boat|Boot|قایق;en angry|wütend|عصبانی;"
            + "en dress|Kleid|پیراهن زنانه;en fly|fliegen|پرواز کردن;en besides|außerdem|علاوه بر این;"
            + "en driving|Fahren|رانندگی;en bear|ertragen|تحمل کردن;en support|unterstützen|حمایت کردن;"
            + "en reach|erreichen|رسیدن;en otherwise|sonst|وگرنه;en notice|bemerken|متوجه شدن;en witness|Zeuge|شاهد;"
            + "en burn|verbrennen|سوختن;en reading|Lesen|خواندن;en hall|Halle|سالن;en practice|Übung|تمرین;"
            + "en operation|Operation|عمل جراحی;en character|Charakter|شخصیت;en fake|gefälscht|جعلی;"
            + "en release|freilassen|آزاد کردن;en balls|Bälle|توپ‌ها;en aware|bewusst|آگاه;"
            + "en expecting|erwartend|منتظر;en fan|Fan|طرفدار;en lesson|Lektion|درس;en bath|Bad|حمام;"
            + "en clever|klug|باهوش;en spell|buchstabieren|هجی کردن;en wide|breit|پهن;en violent|gewalttätig|خشن;"
            + "en recall|sich erinnern|به یاد آوردن;en impression|Eindruck|برداشت;en occasion|Anlass|مناسبت;"
            + "en represent|vertreten|نمایندگی کردن;en engagement|Verlobung|نامزدی;en receipt|Quittung|رسید;"
            + "en assassin|Attentäter|قاتل;en rash|Ausschlag|بثورات پوستی;en disorder|Störung|اختلال;"
            + "en butter|Butter|کره;de gut|good|خوب;de als|when|وقتی که;de werden|become|شدن;de wirklich|really|واقعاً;"
            + "de weil|because|چون;de lassen|let|گذاشتن;de meinen|my|مال من;de schön|beautiful|زیبا;"
            + "de wohl|probably|احتمالاً;de natürlich|of course|البته;de gar|at all|اصلاً;de hören|hear|شنیدن;"
            + "de Essen|food|غذا;de erst|first|اول;de bringen|bring|آوردن;de später|later|بعداً;"
            + "de überhaupt|at all|اصلاً;de bestimmt|certainly|حتماً;de eben|just|همین الان;"
            + "de Entschuldigung|excuse me|ببخشید;de früher|in the past|قبلاً;de außer|except|به‌جز;"
            + "de dürfen|may|اجازه داشتن;de überall|everywhere|همه‌جا;de völlig|completely|کاملاً;"
            + "de passieren|happen|اتفاق افتادن;de erfahren|find out|باخبر شدن;de ständig|constantly|مدام;"
            + "de Partner|partner|شریک;de bisher|until now|تا حالا;de hübsch|pretty|قشنگ;de Karte|card|کارت;"
            + "de übrigens|by the way|راستی;de Achtung|watch out|مواظب باش;de Fleisch|meat|گوشت;"
            + "de Zeitung|newspaper|روزنامه;de überlegen|think about|فکر کردن;de Bad|bath|حمام;de Quelle|source|منبع;"
            + "de Salat|salad|سالاد;de Verfassung|constitution|قانون اساسی;de Blatt|leaf|برگ;de Kredit|loan|وام;"
            + "de Strauß|bouquet|دسته‌گل;";

    static void meanings() {
        for (String row : FIRST.split(";")) {
            String[] c = row.substring(3).split("\\|");
            String lang = row.substring(0, 2);
            eq(c[1], first(lang, c[0], lang.equals("en") ? "de" : "en"), row.substring(0, 3) + c[0]);
            eq(c[2], first(lang, c[0], "fa"), row.substring(0, 3) + c[0] + " in Persian");
        }
        // translations of a rare or wrong meaning
        String[][] gone = {{"en", "sick", "Kotze"}, {"en", "running", "eiternd"}, {"en", "cup", "Suspensorium"}, {"en", "look", "Fratze"},
                {"en", "bread", "Kohle"}, {"en", "tear", "Zähre"}, {"en", "bear", "Baissier"}, {"en", "leading", "Durchschuss"},
                {"de", "Milch", "milt"}, {"de", "Schmetterling", "Lepidopter"}, {"de", "dorthin", "thitherward"}, {"de", "Quittung", "deserts"},
                {"de", "Geld", "dough"}, {"de", "Käse", "nonsense"}};
        for (String[] g : gone) ok(!terms(field(g[0], g[1], g[0].equals("en") ? "de" : "en")).contains(g[2]), g[1] + " is not " + g[2]);
        ok(!terms(field("en", "cheese", "fa")).contains("سیب"), "cheese is no apple");
    }

    /** Persian word | the first English and German answer: the usual one, whatever stands further down in other entries. */
    static final String PERSIAN = "اشک|tear|Träne;شرط|condition|Bedingung;شرط‌بندی|bet|Wette;گره|knot|Knoten;سرسره|slide|Rutsche;"
            + "بسیار|very|sehr;هشدار|warning|Warnung;عصبی|nervous|nervös;گذاشتن|put|stellen;دانشگاه|university|Uni;تعطیل|closed|geschlossen;"
            + "محیط|environment|Umgebung;پدر|father|Vater;مادر|mother|Mutter;خانم|Mrs|Frau;واقعاً|really|wirklich;البته|of course|natürlich;"
            + "بابا|dad|Papa;مامان|mom|Mama;دور|far|weit;کنار|next to|neben;نقشه|map|Landkarte;حتماً|definitely|bestimmt;"
            + "کاملاً|absolutely|völlig;بیشتر|more|mehr;دفتر|notebook|Heft;شنا|swimming|Schwimmen;رانندگی|driving|Fahren;دهان|mouth|Mund;"
            + "نژاد|race|Rasse;قول|promise|Versprechen;اداره|administration|Verwaltung;قبلی|previous|vorherig;زودتر|earlier|früher;"
            + "مدرسه|school|Schule;خانه|home|Haus;برتری|superiority|Überlegenheit;قلع|tin|Zinn;خویشاوند|relative|Verwandte;سلام|hello|hallo;"
            + "مترو|underground|U-Bahn;هویج|carrot|Möhre;لباس|clothes|Kleidung;غذا|food|Essen;آب|water|Wasser;کتاب|book|Buch;دوست|friend|Freund;"
            + "کار|work|Arbeit;زندگی|life|Leben;وقت|time|Zeit;رفتن|go|gehen;آمدن|come|kommen;دیدن|see|sehen;گفتن|tell|sagen;خوردن|eat|essen;"
            + "خریدن|buy|kaufen;بزرگ|big|groß;کوچک|little|klein;خوب|well|gut;بد|bad|schlecht;امروز|today|heute;فردا|tomorrow|morgen;"
            + "دیروز|yesterday|gestern;خداحافظ|bye|tschüss;لطفاً|please|bitte;ببخشید|sorry|Entschuldigung;بیمارستان|hospital|Krankenhaus;"
            + "پزشک|doctor|Arzt;قطار|train|Zug;هواپیما|plane|Flugzeug;فرودگاه|airport|Flughafen;خیابان|street|Straße;شهر|city|Stadt;"
            + "کشور|country|Land;آلمان|Germany|Deutschland;ایران|Iran|Iran;زبان|language|Sprache;پول|money|Geld;گران|expensive|teuer;"
            + "ارزان|cheap|billig;رنگ|color|Farbe;قرمز|red|rot;سبز|green|grün;آبی|blue|blau;نان|bread|Brot;شیر|milk|Milch;پنیر|cheese|Käse;"
            + "تخم‌مرغ|egg|Ei;گوشت|meat|Fleisch;برنج|rice|Reis;سیب|apple|Apfel;چای|tea|Tee;قهوه|coffee|Kaffee;پسر|son|Sohn;دختر|girl|Mädchen;"
            + "برادر|brother|Bruder;خواهر|sister|Schwester;همسر|wife|Ehefrau;شوهر|husband|Ehemann;بچه|kid|Kind;نوه|grandchild|Enkel;"
            + "خاله|aunt|Tante;عمو|uncle|Onkel;میز|table|Tisch;اتاق|room|Zimmer;آشپزخانه|kitchen|Küche;حمام|bathroom|Bad;پنجره|window|Fenster;"
            + "کلید|key|Schlüssel;شروع|beginning|Anfang;نوشتن|write|schreiben;درس|lesson|Unterricht;معلم|teacher|Lehrer;"
            + "امتحان|exam|Prüfung;جواب|answer|Antwort;مشکل|problem|Problem;مهم|important|wichtig;سخت|hard|hart;آسان|easy|einfach;"
            + "سریع|fast|schnell;آهسته|slow|langsam;گرم|warm|warm;سرد|cold|kalt;هوا|air|Luft;باران|rain|Regen;برف|snow|Schnee;خورشید|sun|Sonne;"
            + "ماه|month|Monat;سال|year|Jahr;هفته|week|Woche;روز|day|Tag;ساعت|hour|Uhr;دقیقه|minute|Minute;همیشه|always|immer;"
            + "گاهی|sometimes|manchmal;هرگز|never|nie;اینجا|here|hier;آنجا|there|da;من|I|ich;ما|we|wir;شما|you|Sie;این|this|dieser;چرا|why|warum;"
            + "کجا|where|wo;قرارداد|contract|Vertrag;اجاره|rent|Miete;بیمه|insurance|Versicherung;مالیات|tax|Steuer;شغل|job|Beruf;"
            + "گواهی|certificate|Bescheinigung;وام|loan|Kredit;کارفرما|employer|Arbeitgeber;جیب|pocket|Tasche;ناقص|incomplete|unvollständig;"
            + "تبدیل|conversion|Umwandlung;آلودگی|pollution|Verschmutzung;فصل|season|Jahreszeit;نیاز|need|Bedarf;خودکار|pen|Kugelschreiber;"
            + "پایان|end|Ende;طبقه|floor|Stockwerk;گردش|outing|Ausflug;نجات|rescue|Rettung;سقوط|fall|Sturz;شیرینی|pastry|Gebäck;مأمور|agent|Agent;"
            + "عطر|perfume|Parfüm;کشو|drawer|Schublade;رقصنده|dancer|Tänzer;دستیار|assistant|Assistent;فقیر|poor|arm;طرح|design|Entwurf;"
            + "صاف|smooth|glatt;معمول|usual|üblich;نو|new|neu;صحبت|talk|Gespräch;فکر|thought|Gedanke;مداد|pencil|Bleistift;هلو|peach|Pfirsich;"
            + "عینک|glasses|Brille;کیف|bag|Tasche;کلاه|hat|Hut;کفش|shoe|Schuh;پیراهن|shirt|Hemd;شلوار|pants|Hose;دامن|skirt|Rock;"
            + "قاشق|spoon|Löffel;چنگال|fork|Gabel;چاقو|knife|Messer;بشقاب|plate|Teller;لیوان|glass|Glas;سر|head|Kopf;دست|hand|Hand;پا|foot|Fuß;"
            + "چشم|eye|Auge;گوش|ear|Ohr;بینی|nose|Nase;مو|hair|Haar;قلب|heart|Herz;پشت|behind|hinter;شکم|belly|Bauch;سگ|dog|Hund;گربه|cat|Katze;"
            + "اسب|horse|Pferd;گاو|cow|Kuh;پرنده|bird|Vogel;ماهی|fish|Fisch;دوشنبه|Monday|Montag;جمعه|Friday|Freitag;شنبه|Saturday|Samstag;"
            + "بهار|spring|Frühling;تابستان|summer|Sommer;پاییز|autumn|Herbst;زمستان|winter|Winter;مغازه|shop|Laden;بازار|market|Markt;"
            + "پلیس|police|Polizei;وکیل|lawyer|Anwalt;راننده|driver|Fahrer;آشپز|cook|Koch;نویسنده|writer|Autor;بازیگر|actor|Schauspieler;"
            + "پرستار|nurse|Krankenschwester;درخت|tree|Baum;گل|flower|Blume;باغ|garden|Garten;رودخانه|river|Fluss;دریا|sea|Meer;"
            + "کوه|mountain|Berg;جنگل|forest|Wald;آسمان|sky|Himmel;ستاره|star|Stern;بیمار|sick|krank;خسته|tired|müde;گرسنه|hungry|hungrig;"
            + "تشنه|thirsty|durstig;خوشحال|happy|glücklich;غمگین|sad|traurig;عصبانی|angry|wütend;زیبا|beautiful|schön;زشت|ugly|hässlich;"
            + "جوان|young|jung;پیر|old|alt;جدید|new|neu;قوی|strong|stark;ضعیف|weak|schwach;تمیز|clean|sauber;کثیف|dirty|schmutzig;پر|full|voll;"
            + "خالی|empty|leer;باز|open|offen;بسته|closed|geschlossen;سنگین|heavy|schwer;بلند|high|hoch;کوتاه|short|kurz;تاریک|dark|dunkel;"
            + "خطرناک|dangerous|gefährlich;پیاده شدن|get off|aussteigen;دیدن کردن|visit|besuchen;دست کشیدن|quit|aufhören;"
            + "در خانه|at home|zu Hause;مدیریت کردن|manage|leiten;انجام دادن|do|tun;شب بخیر|goodnight|Gute Nacht;"
            + "شروع کردن|start|anfangen;فهمیدن|understand|verstehen;یاد گرفتن|learn|lernen;حساب بانکی|bank account|Konto;"
            + "به‌روز کردن|update|aktualisieren;اعتصاب کردن|strike|streiken;بدشانسی|bad luck|Pech;پرتقال|orange|Orange;موز|banana|Banane;"
            + "سوپ|soup|Suppe;نمک|salt|Salz;شکر|sugar|Zucker;یخچال|fridge|Kühlschrank;تخت|bed|Bett;روشن|bright|hell;";

    static void persian() throws IOException {
        Dict en = Dict.read(Lang.EN, new FileInputStream(ASSETS + "dict_en.txt")), de = Dict.read(Lang.DE, new FileInputStream(ASSETS + "dict_de.txt"));
        for (String row : PERSIAN.split(";")) {
            String[] c = row.split("\\|");
            Lookup l = Dict.persian(c[0], en, de, 0);
            for (Lookup.Result r : l == null ? new ArrayList<Lookup.Result>() : l.results) {
                eq(c[r.lang == Lang.EN ? 1 : 2], r.senses.get(0).terms.get(0), c[0] + " in " + r.lang.code);
            }
            eq(2, l == null ? 0 : l.results.size(), c[0] + ": both languages");
        }
    }

    /** Everyday English words of two and three words are found as they stand, with a German and a Persian translation. */
    static void severalWords() throws IOException {
        Dict en = Dict.read(Lang.EN, new FileInputStream(ASSETS + "dict_en.txt"));
        String[][] cases = {
                {"alarm clock", "Wecker"}, {"washing machine", "Waschmaschine"}, {"frying pan", "Bratpfanne"},
                {"blood pressure", "Blutdruck"}, {"health insurance", "Krankenversicherung"}, {"phone number", "Telefonnummer"},
                {"residence permit", "Aufenthaltserlaubnis"}, {"speed limit", "Geschwindigkeitsbegrenzung"},
                {"boarding pass", "Bordkarte"}, {"as soon as", "sobald"}, {"even though", "obwohl"}, {"on purpose", "absichtlich"},
                {"make a decision", "eine Entscheidung treffen"}, {"take a shower", "duschen"}, {"get used to", "sich gewöhnen an"},
                {"never mind", "macht nichts"}, {"day after tomorrow", "übermorgen"}};
        for (String[] c : cases) {
            eq(c[1], first("en", c[0], "de"), c[0] + " in German");
            ok(en.find(c[0]) != null, "the app finds: " + c[0]);
        }
        // the app looks up at most three words offline: a longer headword answers only a Persian word (as these three do)
        Set<String> longer = new HashSet<>(Arrays.asList("thank you very much", "nice to meet you", "come to an understanding"));
        for (String w : DICT.get("en").keySet()) ok(w.split(" ").length <= 3 || longer.contains(w), "at most three words: " + w);
    }

    /** Rare English words have not become the first answer for an everyday Persian word. */
    static void everydayPersian() throws IOException {
        Dict en = Dict.read(Lang.EN, new FileInputStream(ASSETS + "dict_en.txt")), de = Dict.read(Lang.DE, new FileInputStream(ASSETS + "dict_de.txt"));
        String[][] cases = {{"خانه", "home"}, {"غذا", "food"}, {"خوراک", "food"}, {"تعمیر", "repair"}, {"انبار کردن", "store"},
                {"دولتی", "state"}, {"شاد کردن", "cheer up"}, {"اعتصاب کردن", "strike"}, {"البته", "of course"}, {"مثلاً", "for example"}};
        for (String[] c : cases) {
            Lookup l = Dict.persian(c[0], en, de, 0);
            eq(c[1], l == null ? null : l.results.get(0).senses.get(0).terms.get(0), c[0] + " in English");
        }
    }

    /** Pronouns and possessives in all their forms, small and capital: the first meaning is theirs, as the app shows it. */
    static void pronouns() throws IOException {
        Resolver r = new Resolver(Words.read(Lang.EN, new FileInputStream(ASSETS + "words_en.txt")), Words.read(Lang.DE, new FileInputStream(ASSETS + "words_de.txt")),
                Nouns.read(new FileInputStream(ASSETS + "de_nouns.txt")), Dict.read(Lang.EN, new FileInputStream(ASSETS + "dict_en.txt")),
                Dict.read(Lang.DE, new FileInputStream(ASSETS + "dict_de.txt")));
        List<String> rows = new ArrayList<>(Arrays.asList(("ich|I|من;mich|me|مرا;mir|me|به من;du|you|تو;dich|you|تو را;dir|you|به تو;er|he|او;ihn|him|او را;ihm|him|به او;"
                + "sie|she|او;es|it|آن;wir|we|ما;uns|us|ما را;ihr|you|شما;euch|you|شما را;ihnen|them|به آن‌ها;Sie|you|شما;Ihnen|you|به شما;Ihr|your|مال شما;"
                + "wer|who|چه کسی;wen|whom|چه کسی را;wem|to whom|به چه کسی").split(";")));
        for (String e : "e en er em es".split(" ")) {
            for (String p : "mein|my|مال من;dein|your|مال تو;sein|his|مال او;ihr|her|مال او;unser|our|مال ما;eur|your|مال شما;Ihr|your|مال شما".split(";")) rows.add(p.replaceFirst("\\|", e + "|"));
        }
        for (String row : rows) {
            String[] c = row.split("\\|");
            Resolver.Prepared p = r.prepare(c[0], Lang.DE, null);
            Lookup l = r.offline(p, true, 0);
            if (l == null) l = r.offlineBase(c[0], Lang.DE, 0);
            for (Lookup.Result x : l == null ? new ArrayList<Lookup.Result>() : l.results) {
                if (x.lang == Lang.EN) eq(c[1], x.senses.get(0).terms.get(0), c[0] + " in English");
                if (x.lang == Lang.FA) eq(c[2], x.senses.get(0).terms.get(0), c[0] + " in Persian");
            }
            eq(2, l == null ? 0 : l.results.size(), c[0] + ": both languages");
        }
    }

    static void everyday() {
        String[] en = ("Monday Tuesday Wednesday Thursday Friday Saturday Sunday January February March April May June July August September October November "
                + "December spring summer autumn winter weather trousers exam season grandmother goodbye breakfast umbrella Germany Iran Turkey English German Persian "
                + "thirteen birthday vegetable headache airport").split(" ");
        for (String w : en) ok(DICT.get("en").containsKey(w), "English has " + w);
        String[] de = ("Montag Dienstag Mittwoch Donnerstag Freitag Samstag Sonntag Januar Februar März April Mai Juni Juli August September Oktober "
                + "November Dezember Frühling Sommer Herbst Winter Hose Steuer Nichte Bescheid Beamte vorstellen umsteigen selbst schade "
                + "Deutschland Österreich Schweiz Iran Türkei deutsch englisch Persisch Regenschirm Briefmarke Zwiebel Gurke Krankenkasse").split(" ");
        for (String w : de) ok(DICT.get("de").containsKey(w), "German has " + w);
        // nouns that English writes with the same letters: the German meaning, not the English one
        String[][] same = {{"Mode", "fashion", "مد"}, {"Taste", "key", "دکمه"}, {"Lack", "varnish", "لاک"}, {"Quote", "quota", "سهمیه"}, {"Slip", "briefs", "شورت"},
                {"Wink", "sign", "اشاره"}, {"These", "thesis", "نظریه"}, {"Matte", "mat", "تشک ورزشی"}, {"Beet", "flower bed", "باغچه"}, {"Tick", "quirk", "عادت عجیب"},
                {"Lid", "eyelid", "پلک"}, {"Billion", "trillion", "هزار میلیارد"}};
        for (String[] n : same) {
            eq(n[1], first("de", n[0], "en"), n[0] + " in English");
            eq(n[2], first("de", n[0], "fa"), n[0] + " in Persian");
        }
        // hohe has a line (hoch changes its stem); a line for hohen too would make "hohenen" of it in the sentence check
        ok(DICT.get("de").containsKey("hohe") && !DICT.get("de").containsKey("hohen"), "hohe, not hohen");
        for (String w : "hers ours theirs yours its".split(" ")) ok(field("en", w, "de").startsWith("pronoun:"), w + " is a pronoun");
        for (String w : new String[]{"good morning", "how are you", "thank you very much"}) ok(DICT.get("en").containsKey(w), "English has " + w);
        for (String w : new String[]{"Guten Morgen", "Guten Tag", "Auf Wiedersehen"}) ok(DICT.get("de").containsKey(w), "German has " + w);
        // Persian words with an answer
        Set<String> fa = new HashSet<>();
        for (Map<String, Map<String, String>> d : DICT.values()) for (Map<String, String> e : d.values()) fa.addAll(terms(e.get("fa")));
        for (String w : new String[]{"ایران", "آمریکا", "آلمان", "فارسی", "دیشب", "نباید", "مسلمان", "بلیط", "دوشنبه", "صبح بخیر", "کره", "حیف", "بسیاری", "هزاران", "صدها", "آنان"}) {
            ok(fa.contains(w), "Persian " + w + " has an answer");
        }
    }

    /** Forms that are no infinitive are not entered as verbs: the app would conjugate them (gonnaed, bewared). */
    static void noInfinitives() {
        for (String w : "gonna wanna gotta cannot said ordered expecting beware".split(" ")) {
            String de = field("en", w, "de"), fa = field("en", w, "fa");
            ok(!de.isEmpty() && !(";" + de + ";" + fa).contains(";verb:"), w + " is no verb of its own: " + de);
        }
    }

    /** Vulgar, offensive and old words say so in Persian, and are no first translation of an ordinary word. */
    static void labels() {
        String[][] marked = {{"en", "fuck"}, {"en", "shit"}, {"en", "bitch"}, {"en", "bastard"}, {"de", "ficken"}, {"de", "Scheiße"}, {"de", "Schlampe"}, {"de", "Hure"},
                {"de", "Arschloch"}, {"en", "thy"}};
        for (String[] m : marked) {
            if (!DICT.get(m[0]).containsKey(m[1])) continue;
            ok(field(m[0], m[1], "fa").matches(".*(رکیک|توهین‌آمیز|عامیانه|قدیمی).*"), m[1] + " is marked: " + field(m[0], m[1], "fa"));
        }
        Set<String> vulgar = new HashSet<>(Arrays.asList("Scheiße", "ficken", "Schlampe", "Arsch", "Arschloch", "Fotze", "Schwanz", "Titten", "Kotze", "pissen",
                "Hure", "Nutte", "fuck", "shit", "ass", "asshole", "bitch", "whore", "slut", "cock", "tits", "piss", "cunt", "damn"));
        for (String lang : new String[]{"en", "de"}) for (Map.Entry<String, Map<String, String>> e : DICT.get(lang).entrySet()) {
            String t = first(lang, e.getKey(), lang.equals("en") ? "de" : "en"), fa = e.getValue().get("fa");
            if (vulgar.contains(t)) ok(fa.matches(".*(رکیک|توهین‌آمیز|عامیانه|لعنت|دم).*"), "a vulgar first translation: " + e.getKey() + " → " + t + " " + fa);
        }
    }

    static Map<String, String> level(String lang) throws IOException {
        Map<String, String> out = new HashMap<>();
        String prev = "";
        for (String line : lines(ASSETS + "levels_" + lang + ".txt")) {
            String[] c = line.split("\t", -1);
            ok(c.length == 2 && c[1].matches("A1|A2|B1|B2|C1|C2") && c[0].equals(c[0].toLowerCase(java.util.Locale.ROOT)), "form of the line: " + line);
            ok(prev.compareTo(c[0]) < 0, "in order: " + prev + ", " + c[0]);
            out.put(prev = c[0], c[1]);
        }
        return out;
    }

    /** One word in British and American spelling: one level. */
    static final String TWINS = "aeroplane|airplane;apologise|apologize;aubergine|eggplant;behaviour|behavior;centre|center;colour|color;coloured|colored;colourful|colorful;"
            + "councillor|councilor;courgette|zucchini;defence|defense;diarrhoea|diarrhea;enquiry|inquiry;enrolment|enrollment;favour|favor;"
            + "favourite|favorite;flavour|flavor;grandad|granddad;grey|gray;harbour|harbor;honour|honor;humour|humor;jewellery|jewelry;kilometre|kilometer;"
            + "labour|labor;licence|license;litre|liter;maths|math;metre|meter;mould|mold;moustache|mustache;mummy|mommy;neighbour|neighbor;"
            + "neighbourhood|neighborhood;omelette|omelet;organisation|organization;organise|organize;practise|practice;programme|program;pyjamas|pajamas;"
            + "realise|realize;recognise|recognize;rumour|rumor;theatre|theater;travelling|traveling;tyre|tire;yoghurt|yogurt;mum|mom;";
    /** Family, numbers, days, school, body, food, kitchen, clothes, rooms, jobs, animals, colours, weather, transport: A1 or A2. */
    static final String EVERYDAY_EN = "mother father mom mum dad daddy parents brother sister son daughter wife husband grandmother grandfather grandma grandpa uncle aunt cousin "
            + "baby child kid family granddaughter grandson grandchild nephew niece zero one seven twelve fifteen twenty forty ninety hundred thousand "
            + "million first third fifth twelfth Monday Tuesday Wednesday Thursday Friday Saturday Sunday January February March April May June July "
            + "August September October November December spring summer autumn winter week month year morning evening school teacher pupil class lesson "
            + "homework exam test pencil pen eraser ruler scissors notebook textbook dictionary timetable subject head face hair eye ear nose mouth tooth "
            + "tongue lip neck shoulder arm elbow hand finger thumb leg knee foot toe heel stomach back bread butter cheese egg milk water coffee juice "
            + "sugar salt pepper rice meat pork ham apple banana lemon pear cherry strawberry potato onion carrot cucumber garlic mushroom soup salad "
            + "dessert plate cup glass knife fork spoon bowl pan pot fridge freezer oven towel soap toothbrush shampoo comb mirror shirt trousers pants "
            + "jeans shorts skirt dress coat jacket sweater pullover suit tie shoe boot sock hat scarf glove belt blouse pyjamas umbrella house flat "
            + "apartment room bedroom bathroom kitchen toilet hall garage balcony cellar roof wall floor ceiling door window stairs lift table chair "
            + "armchair sofa bed lamp carpet curtain shelf wardrobe drawer pillow blanket doctor nurse dentist policeman fireman driver pilot farmer cook "
            + "waiter waitress baker butcher hairdresser cleaner lawyer secretary actor singer painter salesman postman mechanic dog cat horse cow pig "
            + "sheep goat duck rabbit mouse bird lion elephant monkey bear wolf snake spider butterfly black white red blue green yellow brown orange pink "
            + "purple grey sun rain snow wind cloud storm fog sunny cloudy hot cold warm cool bus train tram plane bicycle motorcycle taxi ship truck "
            + "ticket station airport bridge traffic ";
    static final String EVERYDAY_DE = "Mutter Vater Mama Papa Eltern Bruder Schwester Geschwister Sohn Tochter Ehefrau Ehemann Kind Großmutter Großvater Oma Opa Großeltern Enkel "
            + "Enkelin Onkel Tante Cousin Cousine Neffe Nichte null eins sieben zwölf fünfzehn zwanzig vierzig neunzig hundert tausend Million erste "
            + "dritte Montag Dienstag Mittwoch Donnerstag Freitag Samstag Sonntag Januar Februar März April Mai Juni Juli August September Oktober "
            + "November Dezember Frühling Sommer Herbst Winter Woche Monat Jahr Schule Lehrer Schüler Klasse Unterricht Hausaufgabe Prüfung Buch Heft "
            + "Bleistift Kugelschreiber Radiergummi Lineal Schere Wörterbuch Stundenplan Kopf Gesicht Haar Auge Ohr Nase Mund Zahn Zunge Lippe Hals "
            + "Schulter Arm Hand Finger Daumen Rücken Bauch Bein Knie Fuß Zehe Brot Brötchen Butter Käse Ei Milch Wasser Kaffee Saft Zucker Salz Pfeffer "
            + "Reis Fleisch Schinken Apfel Banane Zitrone Birne Kirsche Erdbeere Kartoffel Zwiebel Karotte Gurke Knoblauch Pilz Suppe Salat Teller Tasse "
            + "Glas Messer Gabel Löffel Schüssel Pfanne Topf Kühlschrank Herd Handtuch Seife Zahnbürste Kamm Spiegel Hemd Hose Jeans Rock Kleid Mantel "
            + "Jacke Pullover Anzug Krawatte Schuh Stiefel Socke Mütze Hut Schal Handschuh Gürtel Bluse Schlafanzug Haus Wohnung Zimmer Schlafzimmer "
            + "Badezimmer Küche Wohnzimmer Esszimmer Kinderzimmer Toilette Flur Garage Balkon Keller Dach Wand Boden Decke Tür Fenster Treppe Aufzug Tisch "
            + "Stuhl Sessel Sofa Bett Lampe Teppich Regal Schrank Kissen Arzt Krankenschwester Zahnarzt Polizist Fahrer Pilot Bauer Koch Kellner Bäcker "
            + "Metzger Friseur Anwalt Sekretärin Schauspieler Sänger Verkäufer Hund Katze Pferd Kuh Schwein Schaf Ziege Ente Kaninchen Maus Vogel Löwe "
            + "Elefant Affe Bär Wolf Schlange Spinne Schmetterling schwarz weiß rot blau grün gelb braun grau Sonne Regen Schnee Wind Wolke Sturm Nebel "
            + "sonnig heiß kalt warm kühl Bus Zug Straßenbahn Flugzeug Fahrrad Motorrad Taxi Schiff Fahrkarte Bahnhof Flughafen Brücke Verkehr reservieren "
            + "Reservierung bestellen Bestellung einladen Einladung anmelden Anmeldung ";

    static void groups(Map<String, String> en, Map<String, String> de) {
        for (String t : TWINS.split(";")) {
            String[] c = t.split("\\|");
            ok(en.get(c[0]) != null, c[0] + " has a level");
            eq(en.get(c[1]), en.get(c[0]), c[0] + " as " + c[1]);
        }
        for (String w : EVERYDAY_EN.split(" ")) ok(String.valueOf(en.get(w.toLowerCase(java.util.Locale.ROOT))).startsWith("A"), "everyday word " + w);
        for (String w : EVERYDAY_DE.split(" ")) ok(String.valueOf(de.get(w.toLowerCase(java.util.Locale.ROOT))).startsWith("A"), "German everyday word " + w);
        // no form of cow, must, cat, run, step, more
        for (String w : "cower muster cater runes steppes mores".split(" ")) ok(en.get(w) == null || en.get(w).startsWith("C"), w + " is rare: " + en.get(w));
    }

    static void levels() throws IOException {
        Map<String, String> en = level("en"), de = level("de"), byHand = new HashMap<>();
        for (String line : lines("tools/levels_fixes.tsv")) {
            String[] c = line.split("\t");
            if (line.startsWith("#")) continue;
            byHand.put(c[0] + " " + c[1], c[2]);
            eq(c[2].equals("-") ? null : c[2], (c[0].equals("en") ? en : de).get(c[1]), "levels_fixes.tsv: " + line);
        }
        for (String w : "jurisdiction preposterous psi satanist senate statute copulate sadism proletariat edema socialism".split(" ")) {
            ok(en.get(w) == null || en.get(w).compareTo("B1") > 0, w + " is no beginner's word: " + en.get(w));
        }
        // a rare word is A1 or A2 only when it was put there by hand, or as a form of an easy word (umbrellas)
        Set<String> entries = new HashSet<>();
        for (String w : DICT.get("en").keySet()) entries.add(w.toLowerCase(java.util.Locale.ROOT));
        List<String> words = lines(ASSETS + "words_en.txt");
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < words.size(); i++) {
            String w = words.get(i).toLowerCase(java.util.Locale.ROOT), lv = en.get(w);
            if (!seen.add(w) || lv == null || byHand.containsKey("en " + w) || !entries.contains(w)) continue;
            if (i >= 3000) ok(!lv.equals("A1"), w + " (place " + i + ") at A1");
            if (i >= 6000) ok(!lv.equals("A2"), w + " (place " + i + ") at A2");
        }
        for (String w : "pencil umbrella thirteen foot finger sometimes tomato".split(" ")) eq("A1", en.get(w), w);
        for (String w : "löffel gabel seife zwiebel bleistift bewerbung speisekarte regenschirm pullover".split(" ")) {
            ok(de.get(w) != null && de.get(w).startsWith("A"), "everyday word " + w + ": " + de.get(w));
        }
        for (String w : "leiche mörder mord waffe töten".split(" ")) eq("B1", de.get(w), w);
        ok(!"A1".equals(de.get("sage")), "die Sage is no A1 word: the list meant \"ich sage\"");
        for (String w : "gonna wanna gotta".split(" ")) eq(null, en.get(w), w + " is no word of the course");
        groups(en, de);
    }

    static void nouns() throws IOException {
        String prev = "";
        List<String> all = lines(ASSETS + "de_nouns.txt");
        for (String line : all) {
            String w = line.split("\t")[0];
            if (prev.compareTo(w) >= 0 || !line.matches("[^\t]+\t(p:|[mfn]:[^:;\t]*(;[mfn]:[^:;\t]*)*)")) ok(false, "form and order: " + line);
            prev = w;
        }
        Nouns nouns = Nouns.read(new FileInputStream(ASSETS + "de_nouns.txt"));
        // noun, genders, plural
        String[] rows = {"Hut m Hüte", "Alter n Alter", "Blei n -", "Mangel m Mängel", "Post f -", "Gehalt n Gehälter", "Stift m Stifte", "Orange f Orangen", "Keks m Kekse",
                "Bonus m Boni", "Seemann m Seeleute", "Kaufmann m Kaufleute", "Bogen m Bögen", "Erwachsene mf Erwachsenen", "Bekannte mf Bekannten", "Jugendliche mf Jugendlichen",
                "Deutsche mf Deutschen", "Prostituierte f Prostituierten", "Beamte m Beamten", "Steuer fn Steuern", "Leiter fm Leitern", "Band fnm Bands", "See mf Seen", "Türkei f -", "Iran m -",
                "Klettern n -", "BH m BHs", "Verhalten n -",
                // rivers, seas, mountains and regions
                "Elbe f -", "Donau f -", "Wolga f -", "Oder f -", "Weser f -", "Mosel f -", "Rhein m -", "Main m -", "Nil m -", "Kongo m -", "Bodensee m -", "Nordsee f -",
                "Mittelmeer n -", "Harz nm Harze", "Schwarzwald m -", "Eifel f -", "Lausitz f -", "Krim f -", "Elsass n -", "Matterhorn n -", "Schweiz f -", "Libanon m -"};
        for (String row : rows) {
            String[] c = row.split(" ");
            Nouns.Info n = nouns.exact(c[0]);
            eq(c[1], n == null ? null : String.join("", n.genders), c[0] + ": the article");
            eq(c[2].equals("-") ? "" : c[2], n == null ? null : n.plural(), c[0] + ": the plural");
        }
        for (String w : "Eltern Leute Ferien Geschwister Kosten Möbel USA Niederlande Alpen Trümmer Shorts Karpaten Malediven Highlands".split(" ")) {
            ok(nouns.exact(w) != null && nouns.exact(w).pluralOnly, w + " has no singular");
        }
        // forms and mistakes that stood there as nouns of their own
        String[][] forms = {{"Kerle", "Kerl"}, {"Papas", "Papa"}, {"Gräber", "Grab"}, {"Fächer", "Fach"}, {"Kästen", "Kasten"}, {"Körner", "Korn"}, {"Socken", "Socke"},
                {"Schiffe", "Schiff"}, {"Zelte", "Zelt"}, {"Taxis", "Taxi"}, {"Winde", "Wind"}, {"Zwecke", "Zweck"}, {"Feste", "Fest"}, {"Laute", "Laut"},
                {"Rabatte", "Rabatt"}, {"Schnitte", "Schnitt"}, {"Iren", "Ire"}};
        for (String[] f : forms) eq(f[1], nouns.exact(f[0]) == null ? null : nouns.exact(f[0]).noun.equals(f[0]) ? f[0] + " itself" : f[1], f[0] + ": a form of " + f[1]);
        for (String w : "Schenk Katz Leich Pistol Schneck China Vögeln Schwänzen Fällen Opfern Boston Konstanz".split(" ")) {
            for (String line : all) if (line.startsWith(w + "\t")) ok(false, "no such noun: " + line);
        }
        ok(nouns.exact("Tor").genders.size() == 2, "das Tor and der Tor: das Haupttor is no exception to -or");
        for (String w : "Haus Hand Auge Kind Lehrer Stadt Apfel".split(" ")) ok(!nouns.exact(w).plural().isEmpty(), w + " has a plural");
    }
}
