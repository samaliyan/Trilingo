package io.github.samaliyan.trilingo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Names the word lists leave out: countries, cities, months, days, common first names and German family names. They are written as they
 * sound in another language, so they look like guesses of the translation service, but they are real words.
 */
final class Names {
    private Names() {
    }

    private static final String PERSONS =
            "anna maria julia laura lena lea leonie sophie sofia emma mia hannah hanna lisa sarah sara katharina claudia "
            + "sabine petra monika ursula helga gabi nina jana eva clara klara paula johanna emily lina mira mina nora "
            + "peter michael thomas andreas stefan klaus hans jürgen wolfgang frank markus martin daniel david alexander "
            + "jonas lukas leon finn felix paul max ben noah elias tim tom jan niklas moritz florian sebastian tobias "
            + "john james robert william richard george charles henry jack harry oliver mary linda susan jessica karen "
            + "ali mohammad mohammed reza hossein hussein hassan ahmad amir mehdi mahdi saeed said hamid majid javad morteza "
            + "mostafa mustafa arash arman kian kiana parsa armin babak farhad bahram dariush kourosh cyrus navid nima pouya "
            + "sina soheil milad omid behzad shahin fatemeh fatima zahra zeynab maryam leila layla shirin yasmin nasrin "
            + "parisa mahsa neda nazanin golnaz elham elnaz niloufar setareh bahar roya sahar samira azadeh ladan";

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
            + "riyadh muscat sydney melbourne auckland kassel bochum chemnitz osnabrück neuss fürth ulm heilbronn bremerhaven "
            + "jena hanau schwerin zwickau bayreuth fulda weimar stralsund görlitz speyer gütersloh winterthur herat kandahar "
            + "tehran teheran isfahan esfahan shiraz tabriz mashhad karaj qom ahvaz kermanshah rasht kerman hamedan yazd "
            + "ardabil urmia zahedan sanandaj arak qazvin zanjan gorgan sari bushehr kish "
            // months and days
            + "january february march april may june july august september october november december januar februar "
            + "märz mai juni juli oktober dezember jänner feber monday tuesday wednesday thursday friday saturday sunday "
            + "montag dienstag mittwoch donnerstag freitag samstag sonnabend sonntag "
            // first names
            // German family names that are no other word (Müller is not Mühle, Schmitt no typo of Schnitt)
            + PERSONS + " müller schmidt schmitt schmitz schmid schneider meyer meier maier mayer mayr weber wagner becker schulz schultz "
            + "schulze schultze hoffmann hofmann schäfer schaefer bauer richter klein wolf schröder schroeder neumann schwarz "
            + "zimmermann braun krüger hartmann lange werner krause krauß lehmann köhler kohler herrmann hermann könig walter "
            + "walther kaiser fuchs lang scholz möller moeller weiß jung hahn vogel friedrich keller günther guenther gunther "
            + "berger winkler roth beck lorenz baumann franke albrecht schuster simon ludwig böhm winter kraus sommer "
            + "schumacher krämer kraemer vogt stein jäger otto groß seidel heinrich brandt haas schreiber graf dietrich "
            + "ziegler kuhn kühn pohl engel horn busch bergmann voigt pfeiffer pfeifer sauer arnold wolff wolf ernst beyer bayer "
            + "lindner hübner huber kramer franz jansen janssen peters hansen petersen paulsen schreiner thiel nowak kowalski "
            + "yilmaz kaya demir merkel scholz merz goethe schiller beethoven mozart einstein kafka nietzsche hesse brecht "
            + "grimm luther marx kant hegel humboldt röntgen daimler siemens bosch diesel benz porsche zeiss").split(" ")));

    /** The names with ä, ö, ü or ß as they are typed on another keyboard: Muenchen, Munchen; Weiss. */
    private static final Set<String> PLAIN = new HashSet<>();
    static {
        for (String n : NAMES) {
            String s = n.replace("ß", "ss");
            PLAIN.add(s.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue"));
            PLAIN.add(s.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u'));
        }
    }

    /** The first names above and the others of the app's stories, whose spelling cannot be heard. */
    private static final Set<String> PERSON = new HashSet<>(Arrays.asList((PERSONS
            + " ahmadi albrecht ana anar anja aria arian aryan ayda ayşe bijan böhm brian bruno chloe chris dan edith fariba farah "
            + "farid farnaz fiona gemma gisela grace greta gwen helen hoda hosseini hughes jake jamshid joanna josh kamran karim karimi "
            + "karl kate katja katrin kaveh kaya krüger leyla luke mahnaz mahtab marco margaret mariam marie meier mimi mitra mona nadia "
            + "narges nazila neumann nilufar okafor olga pari patel pedram priya rahimi ramin rostami ryan samir sanaz sepideh shahla "
            + "siamak sima simin soraya steve tara taras wahid yalda yasi yilmaz yılmaz").split(" ")));

    /** Whether the word is a person's name (written with a capital), also as Navids or Tom's: its spelling cannot be heard. */
    static boolean person(String word) {
        if (word == null || word.isEmpty() || !Character.isUpperCase(word.charAt(0))) return false;
        String w = word.toLowerCase(Locale.GERMAN);
        return PERSON.contains(w) || w.endsWith("s") && PERSON.contains(w.replaceFirst("['’]?s$", ""));
    }

    static boolean is(String word) {
        if (word == null) return false;
        String w = word.toLowerCase(Locale.GERMAN);
        return NAMES.contains(w) || PLAIN.contains(w);
    }
}
