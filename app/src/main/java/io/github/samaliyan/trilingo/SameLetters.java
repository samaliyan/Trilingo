package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * German words that are two words told apart only by their capital: essen (to eat) and Essen (food), morgen
 * (tomorrow) and Morgen (morning), sie and Sie, weg and Weg. They are two saved words and two recent words, each
 * with its own meaning, folder and review progress; every other word is one word however it is typed ("tisch" is
 * Tisch, "preis" is Preis). A fixed list, so a word has the same key before and after the dictionary is read. Only
 * pairs that are in the dictionary twice, with two meanings, and both in common use: a noun that is only the verb
 * with a capital (das Lernen), or whose small twin is rare (regen: to move), stays one word, or a word typed small
 * would not be found again as the noun of the course. Pure Java.
 */
final class SameLetters {
    private SameLetters() {
    }

    private static final String WORDS = "ansehen arm bar bedenken dank ehe essen feige fernsehen fest gefallen graben husten ihr klasse laden "
            + "laut leben lokal los mal morgen objektiv orange paar rasen reich sie treffen unternehmen vergnügen "
            + "verhalten versehen vorhaben wagen weg weise wissen "
            // the page of the one names the other ("Also a noun: der Stand", see SmallNouns), and each can be saved: words
            // with an entry each, then verb and adjective forms beside a noun
            + "auftreten bankrott beben benehmen defekt durcheinander fett fetzen gehorsam haken halt ideal "
            + "knoten kosten leid leiden nutzen original perfekt pleite posten recht rücken safe scheiße scheu schmerzen "
            + "schrecken schreiben schuld schulden schweigen single stolz streifen tropfen ungeheuer verlangen versagen "
            + "versprechen vertrauen vorgehen vorkommen wert wiedersehen wild wohl würde übel überleben "
            + "arme bekannte betrunkene buche deutsche dicke einheimische enge ferne fliege freiwillige fremde frische "
            + "geliebte glaube kriminelle lauf liebende macht obdachlose reiche sage schau stand stille strenge sucht "
            + "süße tat tiefe tote trage tritt unbekannte verlobte vertraute weite weiße wiege";

    private static final Set<String> SET = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(WORDS.split(" "))));

    /** Whether the German word is two words, one with a capital and one without. */
    static boolean two(String word) {
        return SET.contains(Text.key(word));
    }

    /** All of them, in lower case. */
    static Set<String> all() {
        return SET;
    }

    /**
     * The key a word is kept under: {@link Text#key} (case does not count), but with its capital for a German
     * noun that has a twin without one.
     */
    static String key(Lang lang, String word) {
        String k = Text.key(word);
        if (lang != Lang.DE || !SET.contains(k)) return k;
        String w = Text.clean(word);
        return Character.isUpperCase(w.charAt(0)) ? k.substring(0, 1).toUpperCase(Locale.ROOT) + k.substring(1) : k;
    }
}
