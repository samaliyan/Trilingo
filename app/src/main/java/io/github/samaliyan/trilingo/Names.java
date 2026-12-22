package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Names the word lists leave out: countries, cities, months, days, common first names. They are written as they
 * sound in another language, so they look like guesses of the translation service, but they are real words.
 */
final class Names {
    private Names() {
    }

    private static final Set<String> NAMES = new HashSet<>(Arrays.asList((
            // continents and countries (English, then German where it differs)
            "europe asia africa america australia antarctica oceania europa asien afrika amerika australien antarktis "
            + "afghanistan albania algeria andorra angola argentina armenia austria azerbaijan bahamas bahrain bangladesh "
            + "barbados belarus belgium belize benin bhutan bolivia bosnia botswana brazil brunei bulgaria burundi cambodia "
            + "cameroon canada chad chile china colombia comoros congo croatia cuba cyprus czechia denmark djibouti dominica "
            + "ecuador egypt england eritrea estonia eswatini ethiopia fiji finland france gabon gambia georgia germany ghana "
            + "greece grenada guatemala guinea guyana haiti honduras hungary iceland india indonesia iran iraq ireland israel "
            + "italy jamaica japan jordan kazakhstan kenya kiribati korea kosovo kuwait kyrgyzstan laos latvia lebanon lesotho "
            + "liberia libya liechtenstein lithuania luxembourg madagascar malawi malaysia maldives mali malta mauritania "
            + "mauritius mexico moldova monaco mongolia montenegro morocco mozambique myanmar namibia nauru nepal netherlands "
            + "nicaragua niger nigeria norway oman pakistan palau palestine panama paraguay peru philippines poland portugal "
            + "qatar romania russia rwanda samoa scotland senegal serbia seychelles singapore slovakia slovenia somalia spain "
            + "sudan suriname sweden switzerland syria taiwan tajikistan tanzania thailand togo tonga tunisia turkey "
            + "turkmenistan tuvalu uganda ukraine uruguay uzbekistan vanuatu venezuela vietnam wales yemen zambia zimbabwe "
            + "britain holland usa uk "
            + "deutschland österreich schweiz frankreich italien spanien griechenland polen türkei russland ägypten "
            + "brasilien indien japan mexiko kanada schweden norwegen dänemark finnland belgien niederlande luxemburg "
            + "portugal irland island ungarn tschechien slowakei slowenien kroatien serbien bosnien albanien bulgarien "
            + "rumänien moldawien weißrussland estland lettland litauen zypern marokko algerien tunesien libyen syrien "
            + "irak jemen katar kuwait libanon jordanien israel saudi arabien aserbaidschan armenien georgien "
            + "kasachstan usbekistan turkmenistan tadschikistan kirgisistan indonesien malaysia singapur thailand "
            + "vietnam kambodscha china korea taiwan philippinen pakistan bangladesch nepal äthiopien kenia tansania "
            + "nigeria südafrika argentinien chile peru kolumbien venezuela kuba neuseeland england schottland "
            // cities
            + "london paris berlin madrid rome rom vienna wien bern zurich zürich geneva genf basel munich münchen hamburg "
            + "cologne köln frankfurt stuttgart düsseldorf dortmund essen leipzig bremen dresden hannover nürnberg bonn "
            + "mannheim karlsruhe wiesbaden münster augsburg aachen kiel freiburg mainz erfurt rostock heidelberg potsdam "
            + "salzburg graz linz innsbruck lausanne luzern amsterdam rotterdam brussels brüssel copenhagen kopenhagen "
            + "stockholm oslo helsinki warsaw warschau krakau prague prag budapest bucharest bukarest sofia athens athen "
            + "lisbon lissabon porto dublin edinburgh manchester liverpool birmingham glasgow moscow moskau petersburg kyiv "
            + "kiew istanbul ankara izmir antalya milan mailand venice venedig florence florenz naples neapel barcelona "
            + "valencia sevilla nice lyon marseille toronto vancouver montreal ottawa washington boston chicago miami "
            + "seattle houston dallas denver atlanta vegas tokyo tokio osaka kyoto seoul beijing peking shanghai hongkong "
            + "bangkok delhi mumbai karachi kabul baghdad bagdad damascus damaskus beirut jerusalem cairo kairo dubai doha "
            + "riyadh muscat sydney melbourne auckland "
            + "tehran teheran isfahan esfahan shiraz tabriz mashhad karaj qom ahvaz kermanshah rasht kerman hamedan yazd "
            + "ardabil urmia zahedan sanandaj arak qazvin zanjan gorgan sari bushehr kish "
            // months and days
            + "january february march april may june july august september october november december januar februar "
            + "märz mai juni juli oktober dezember jänner feber monday tuesday wednesday thursday friday saturday sunday "
            + "montag dienstag mittwoch donnerstag freitag samstag sonnabend sonntag "
            // first names
            + "anna maria julia laura lena lea leonie sophie sofia emma mia hannah hanna lisa sarah sara katharina claudia "
            + "sabine petra monika ursula helga gabi nina jana eva clara klara paula johanna emily lina mira mina nora "
            + "peter michael thomas andreas stefan klaus hans jürgen wolfgang frank markus martin daniel david alexander "
            + "jonas lukas leon finn felix paul max ben noah elias tim tom jan niklas moritz florian sebastian tobias "
            + "john james robert william richard george charles henry jack harry oliver mary linda susan jessica karen "
            + "ali mohammad mohammed reza hossein hussein hassan ahmad amir mehdi mahdi saeed said hamid majid javad morteza "
            + "mostafa mustafa arash arman kian kiana parsa armin babak farhad bahram dariush kourosh cyrus navid nima pouya "
            + "sina soheil milad omid behzad shahin fatemeh fatima zahra zeynab maryam leila layla shirin yasmin nasrin "
            + "parisa mahsa neda nazanin golnaz elham elnaz niloufar setareh bahar roya sahar samira azadeh ladan").split(" ")));

    static boolean is(String word) {
        return word != null && NAMES.contains(word.toLowerCase(Locale.GERMAN));
    }
}
