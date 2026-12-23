package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which words of a level list Learn teaches. The lists were made from film subtitles, so they hold swear words
 * early on, forms of other words (Mache, lass, felt), names, and in English many rare words under A1 and A2
 * (proletariat, edema). They stay in the dictionary; Learn only does not offer them, neither to learn nor as a wrong
 * choice. And the words every beginner needs that the lists or the word kinds leave out (ja, nein, danke, yes, Monday)
 * are added. Pure Java (tested).
 */
final class CourseWords {
    private CourseWords() {
    }

    private static Set<String> set(String words) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(words.trim().split("\\s+"))));
    }

    /** Swear words, slurs and sexual words of both languages, in lower case: never offered by Learn. */
    private static final Set<String> RUDE = set(
            // German
            "scheiße scheisse scheiß scheiss scheißen scheißer scheißdreck scheißkerl beschissen bescheuert verdammt verflucht verflixt arsch arschloch "
            + "arschlöcher fick ficken fickt gefickt wichser wichse wichsen hure huren hurensohn nutte nutten schlampe "
            + "flittchen fotze muschi mistkerl miststück mist drecksack dreckskerl schweinehund bastard kacke kacken pisse pissen "
            + "pinkeln bumsen poppen vögeln geil porno pornos penis vagina orgasmus sperma nippel titten busen schwanz schwuchtel "
            + "neger zigeuner puff bordell zuhälter prostituierte prostitution vergewaltigung vergewaltigen vergewaltiger "
            + "kondom kondome sex sexy sexuell schwachsinn dummkopf depp blödmann trottel idiot vollidiot penner luder verarschen "
            + "schiffen maul klappe schwuler klugscheißer schwanzlutscher krüppel pervers mumm erotisch erotik missbrauch hintern "
            // English
            + "shit bullshit shitty fuck fucking fucked fucker motherfucker ass asses asshole arse arsehole bitch bitches bastard "
            + "bastards dick dicks cock cocks pussy cunt twat slut sluts whore whores fag faggot dyke nigger nigga negro damn damned "
            + "damning damnation hell crap piss pissed prick wanker bollocks tit tits boob boobs butt penis vagina vaginal "
            + "genital genitals genitalia anal anus rectum sperm semen orgasm porn sex sexy rape rapist raped erotic horny pimp "
            + "prostitute prostitution screw screwed suck sucks jerk moron copulate molest pervert condom fatty midget retard "
            + "lust seduce naughty mistress bloody brothel stripper");

    /** German words of the lists not taught: forms of other words, calls, and entries that are not what they seem. */
    private static final Set<String> SKIP_DE = set(
            "los oh ach aha oje au eh na hm lass mache schau brauch hau hole herzen stunden gelesen geschrieben gelernt gestohlen "
            + "gestorben geliebt benutzt versteckt verschwunden schönen langen einigen beste alte schwere frische "
            + "normale süße weiße selbst arme erster stopp stimmt! wahnsinn! mensch posten vampir hexe rap tuktuk thaiboxen farm "
            + "cowboy macht mark sucht rum aerobic skript walken updaten checken chillen expat dolmetschen tv-studio "
            + "forschungsstation wintertyp dran ran au tschüs "
            + "näher tagen zeugen angetan narren listen zwecke engen nahen lose rechte tote heilige diamanten lord major "
            + "bist würde würdest würden würdet hätte hättest hätten hättet wäre wärst wären wärt müsste müssten möchte möchtest "
            + "möchtet mochte mochten gesehen trank getrunken worden "
            // said with "sich" nearly always, which a card "freuen: please" would teach wrongly
            + "freuen");

    /** English words of the lists not taught: forms of other words, names, and abbreviations. */
    private static final Set<String> SKIP_EN = set(
            "being saw seeing coming happening following becoming standing felt chosen spoken forgotten loving ordered covered "
            + "filled learned self balls breathing siren lily pop rose blow bat spy may march august "
            // A2
            + "hey said won ma led id ex ms acting wanting expecting making running shot laughing passing cutting "
            + "touching offering shining smiling fell torn understood lit frank jack martin miller angelica rowan turner cape ray grace corps "
            + "roman lent killer spotted cursed curse junk hostage slave bride lover bra chamber clone cola "
            + "caught recounts nursing stealth chatter "
            + "vole doge khan jay stoned bloody");

    /** English A1 words beyond the {@value #RARE_A1} most common ones that a beginner does learn; the other rare ones are left out. */
    private static final Set<String> KEEP_A1 = set(
            "festival gray salad mouse activity habit worker cloud dishes fifty twelve math thirty engineer parent album scientist "
            + "headache knee opera corn fifteen bee tooth basketball lazy cinema brush bucket waiter poem farmer item cookie washing sunshine tennis "
            + "tool towel zoo skill sunny potato soccer banana drum skirt frog eleven purple forty email butterfly jeans bicycle "
            + "seventh sixth tenth autumn leaf bean pencil umbrella hobby musician sofa topic poster shelf tomato notebook supermarket "
            + "vegetable hometown sixteen thirteen eighteen ruler fourteen cartoon foreigner vase sixty seventeen ribbon yogurt "
            + "kite hamburger biscuit rainy dictionary grape dresser classmate nineteen eighty paragraph seventy ninety cloudy "
            + "grammar volleyball snowy surfer nationality reader "
            + "neighbour sport colour menu programme lamp sweater trousers spoon fork sock eighth ninth classroom maths "
            + "cupboard fridge theatre grandparents practise carrot yoghurt travelling t-shirt");

    /** The same for English A2, beyond the {@value #RARE_A2} most common words. */
    private static final Set<String> KEEP_A2 = set(
            "spaghetti feather continent organize noisy exhibition astronaut boil garlic hike lively tidy refrigerator pronounce "
            + "runner barber container cupboard onion gradually lemonade flour weekly athlete timer cereal psychologist sew worldwide "
            + "confuse dislike impatient architecture fisherman insect carrot toothbrush essay partly quiz mosque baking printing "
            + "skate skating shampoo skiing scenery bulb belonging colorful napkin printer pea melon windy leisure euro surname "
            + "earring creativity criticize composer flooding headphones joyful advertisement folder tram pear tights unmarried "
            + "vocabulary beginner swimsuit summary disadvantage overweight raincoat sightseeing recycle sunflower motorway salted "
            + "verb blackboard thunderstorm bookshop escalator stomachache footballer badminton stair pronunciation snowboarding "
            + "adjective noun kilogram kilo hundredth surfing swimming rating packaging heating inexpensive "
            + "meter metre moustache mustache curry heel peach freezer backpack aeroplane organise pyjamas pajamas "
            + "dinosaur comb spice granddad elbow biology strawberry colourful gardener grandchildren playground kettle "
            + "cafeteria microwave kitten app wool cabbage flashlight keyboard sunglasses kindergarten blouse download "
            + "mathematics pupil salty favour litre omelette chalk noodle jumper pullover mushroom plum kilometre "
            + "kilometer pineapple fireman hairdresser lunchtime lettuce cashier pancake handbag vinegar postman "
            + "receptionist pollution geography toothpaste motorbike mango lorry watermelon rugby gram textbook "
            + "grandchild cucumber dishwasher stocking midday foggy electrician firefighter pharmacist slipper trainers "
            + "hoodie eyebrow timetable aubergine eggplant whiteboard plural toothache armchair policewoman eraser "
            + "sharpener bookcase bookshelf eleventh twelfth thirteenth fourteenth fifteenth sixteenth seventeenth "
            + "eighteenth nineteenth twentieth");

    static final int RARE_A1 = 3000, RARE_A2 = 6000;

    /** Words Learn teaches although the level lists or the word kinds leave them out. */
    private static final List<String> EXTRA_DE = Arrays.asList("ja", "nein", "danke", "bitte", "sehr", "nicht", "Mensch",
            "Morgen", "Essen", "Leben", "Arm", "Weg", "Orange");
    /**
     * The German lists are in small letters: these are meant as the noun (das Ei, der Regen), not as the rare word that
     * is written small (ei!, regen: to move). The noun is taught in its place, by level.
     */
    private static final String[][] NOUNS_DE = {
            {"A1", "Regen Wagen Licht Ei Klasse Viertel Unternehmen"},
            {"A2", "Plan Rücken Schuld"},
            {"B1", "Weise Daten Mittel Not Rauch Schmuck Vergnügen"},
            {"B2", "Schal Power Stier Kapital Andenken Streifen Abkommen Anliegen Schrecken"},
            {"C1", "Link"}};
    /**
     * Nouns taught besides the word with the same letters (fest, firm; das Fest, the party), by level; and prepositions
     * and a verb that is also a form of mein,
     * which the word kinds would leave out.
     */
    private static final String[][] BOTH_DE = {{"A1", "meinen"}, {"A2", "Fest Laden"}, {"B1", "Verhalten Rasen entlang außerhalb"}, {"B2", "Lokal"}};
    private static final Set<String> INSTEAD_DE = new HashSet<>();

    static {
        for (String[] n : NOUNS_DE) for (String w : n[1].split(" ")) INSTEAD_DE.add(w.toLowerCase(Locale.GERMAN));
    }

    private static List<String> of(String[][] byLevel, String level) {
        for (String[] n : byLevel) if (n[0].equals(level)) return Arrays.asList(n[1].split(" "));
        return Collections.emptyList();
    }
    private static final List<String> EXTRA_EN = Arrays.asList("yes", "no", "goodbye", "Monday", "Tuesday", "Wednesday", "Thursday",
            "Friday", "Saturday", "Sunday", "January", "February", "March", "April", "May", "June", "July", "August",
            "September", "October", "November", "December");
    /** English A2 words that the word kinds would leave out. */
    private static final List<String> LINKS_EN = Arrays.asList("since", "though", "unlike");
    /** Those the English dictionary leaves out or has as another word: German and Persian, one a line. */
    private static final String[][] MEANINGS_EN = {
            {"yes", "ja", "بله، آره"}, {"no", "nein", "نه، خیر"},
            {"Monday", "Montag", "دوشنبه"}, {"Tuesday", "Dienstag", "سه‌شنبه"}, {"Wednesday", "Mittwoch", "چهارشنبه"},
            {"Thursday", "Donnerstag", "پنج‌شنبه"}, {"Friday", "Freitag", "جمعه"}, {"Saturday", "Samstag", "شنبه"},
            {"Sunday", "Sonntag", "یکشنبه"}, {"January", "Januar", "ژانویه"}, {"February", "Februar", "فوریه"},
            {"March", "März", "مارس (ماه)"}, {"April", "April", "آوریل"}, {"May", "Mai", "مه (ماه)"}, {"June", "Juni", "ژوئن"},
            {"July", "Juli", "ژوئیه"}, {"August", "August", "اوت (ماه)"}, {"September", "September", "سپتامبر"},
            {"October", "Oktober", "اکتبر"}, {"November", "November", "نوامبر"}, {"December", "Dezember", "دسامبر"}};

    /**
     * Where an added word stands among the words ranked by how common they are ({@code rank}, negative: not known). The
     * word list does not know most names of days and months: the days come together within the first units, the months
     * a little later.
     */
    static int place(String word, int rank) {
        int i = EXTRA_EN.indexOf(word), days = EXTRA_EN.indexOf("Monday"), months = EXTRA_EN.indexOf("January");
        return i >= months ? 330 : i >= days ? 150 : Math.max(0, rank);
    }

    /** Nouns that are two words with two meanings by their article (der See, the lake; die See, the sea), in lower case. */
    private static final Set<String> TWO_NOUNS = set("see band leiter steuer kiefer tor gehalt verdienst messer schild erbe heide hut kunde "
            + "moment tau bund bauer flur golf harz mangel marsch mast ekel laster weise pony stift gefallen alp maß mark reis taube otter");

    /** Whether the noun (without article) is another word with another article. */
    static boolean twoNouns(String noun) {
        return TWO_NOUNS.contains(noun.trim().toLowerCase(Locale.ROOT));
    }

    /** Whether a word is a swear word, a slur or a sexual word (either language). */
    static boolean rude(String word) {
        return word != null && RUDE.contains(word.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * Whether Learn teaches a word of the level list: not a rude one, no form of another word, and in English A1 and A2
     * no rare one. {@code rank}: how common it is (0 = most, negative: not known).
     */
    static boolean taught(Lang l, String level, String word, int rank) {
        String w = word.trim().toLowerCase(Locale.ROOT);
        if (RUDE.contains(w)) return false;
        if (l == Lang.DE) {
            // skipped as it stands in the list ("mensch", an exclamation), not its noun with a capital
            if (Character.isUpperCase(word.charAt(0)) && INSTEAD_DE.contains(w)) return true;
            return !SKIP_DE.contains(w) && !INSTEAD_DE.contains(w) || EXTRA_DE.contains(word);
        }
        if (l != Lang.EN) return true;
        if (EXTRA_EN.contains(word)) return true;
        if (SKIP_EN.contains(w)) return false;
        boolean a1 = "A1".equals(level), a2 = "A2".equals(level);
        if (a1 && (rank < 0 || rank >= RARE_A1)) return KEEP_A1.contains(w);
        if (a2 && (rank < 0 || rank >= RARE_A2)) return KEEP_A2.contains(w);
        return true;
    }

    /** The meaning of an added word that is not taken from the dictionary (as a saved word keeps it), or null. */
    static String meaning(Lang l, String word) {
        if (l == Lang.EN) for (String[] m : MEANINGS_EN) if (m[0].equals(word)) return m[2] + "\n" + m[1];      // Persian first, as the dictionary has it
        return null;
    }

    /** The words added to a level (spelled as the dictionary has them). */
    static List<String> extra(Lang l, String level) {
        if (l == Lang.EN) return "A1".equals(level) ? EXTRA_EN : "A2".equals(level) ? LINKS_EN : Collections.<String>emptyList();
        if (l != Lang.DE) return Collections.emptyList();
        List<String> out = new java.util.ArrayList<>("A1".equals(level) ? EXTRA_DE : Collections.<String>emptyList());
        out.addAll(of(NOUNS_DE, level));
        out.addAll(of(BOTH_DE, level));
        return out;
    }
}
