package io.github.samaliyan.trilingo;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * What is typed right is looked up as typed, and a right answer of the translation service is not made wrong: names and
 * compounds, requests, capitals, the Persian word beside the other translation. Run through tests/run_core.sh.
 */
public class OnlineAnswerTest {
    static int checks = 0, failures = 0;

    static void eq(Object exp, Object act, String what) {
        checks++;
        if (exp == null ? act != null : !exp.equals(act)) {
            failures++;
            System.out.println("FAIL " + what + ": expected <" + exp + "> got <" + act + ">");
        }
    }

    static void ok(boolean c, String what) {
        eq(true, c, what);
    }

    static final String A = "app/src/main/assets/";
    static Resolver r;
    static Words en, de;

    /** Places, family names, brands and firms, most of them in no word list. */
    static final String NAMES = "Frankfurt, Hamburg, Hannover, Salzburg, Innsbruck, Stuttgart, Düsseldorf, Leipzig, Dresden, "
            + "Wolfsburg, Magdeburg, Freiburg, Regensburg, Augsburg, Nürnberg, Würzburg, Oldenburg, Osnabrück, "
            + "Saarbrücken, Potsdam, Rostock, Dortmund, Bochum, Duisburg, Mannheim, Heidelberg, Karlsruhe, Kassel, "
            + "Erfurt, Bielefeld, Göttingen, Münster, Braunschweig, Ingolstadt, Offenbach, Darmstadt, Aachen, "
            + "Koblenz, Mainz, Wiesbaden, Ludwigshafen, Kaiserslautern, Heilbronn, Pforzheim, Reutlingen, "
            + "Tübingen, Esslingen, Friedrichshafen, Konstanz, Ravensburg, Biberach, Memmingen, Kempten, "
            + "Rosenheim, Traunstein, Passau, Landshut, Straubing, Deggendorf, Bayreuth, Bamberg, Schweinfurt, "
            + "Aschaffenburg, Hanau, Gießen, Marburg, Fulda, Eisenach, Weimar, Jena, Gera, Zwickau, Chemnitz, "
            + "Görlitz, Bautzen, Cottbus, Wittenberg, Halberstadt, Quedlinburg, Stralsund, Greifswald, Schwerin, "
            + "Wismar, Lübeck, Flensburg, Neumünster, Norderstedt, Pinneberg, Cuxhaven, Bremerhaven, "
            + "Wilhelmshaven, Emden, Papenburg, Lingen, Nordhorn, Rheine, Paderborn, Bocholt, Wesel, Krefeld, "
            + "Mönchengladbach, Neuss, Leverkusen, Solingen, Remscheid, Wuppertal, Hagen, Gelsenkirchen, "
            + "Oberhausen, Bottrop, Recklinghausen, Gladbeck, Herne, Witten, Iserlohn, Lüdenscheid, Siegen, "
            + "Gummersbach, Euskirchen, Bergheim, Troisdorf, Siegburg, Königswinter, Andernach, Neuwied, Bingen, "
            + "Kreuznach, Pirmasens, Zweibrücken, Neunkirchen, Saarlouis, Völklingen, Trier, Wittlich, Lörrach, "
            + "Offenburg, Rastatt, Sindelfingen, Böblingen, Ludwigsburg, Schorndorf, Göppingen, Heidenheim, Aalen, "
            + "Schwäbisch, Klagenfurt, Villach, Bregenz, Dornbirn, Winterthur, Schaffhausen, Solothurn, Luzern, "
            + "Fribourg, Neukölln, Kreuzberg, Friedrichshain, Charlottenburg, Spandau, Pankow, Reinickendorf, "
            + "Schöneberg, Wilmersdorf, Köpenick, Treptow, Marzahn, Lichtenberg, Eppendorf, Altona, Blankenese, "
            + "Harburg, Wandsbek, Barmbek, Schwabing, Sendling, Pasing, Bogenhausen, Ehrenfeld, Nippes, Müller, "
            + "Schmidt, Schneider, Fischer, Weber, Meyer, Wagner, Becker, Schulz, Hoffmann, Schäfer, Koch, Bauer, "
            + "Richter, Klein, Wolf, Schröder, Neumann, Schwarz, Zimmermann, Braun, Krüger, Hofmann, Hartmann, "
            + "Lange, Schmitt, Werner, Schmitz, Krause, Meier, Lehmann, Schmid, Schulze, Maier, Köhler, Herrmann, "
            + "König, Walter, Mayer, Huber, Kaiser, Fuchs, Peters, Lang, Scholz, Möller, Weiß, Jung, Hahn, "
            + "Schubert, Vogel, Friedrich, Keller, Günther, Frank, Berger, Winkler, Roth, Beck, Lorenz, Baumann, "
            + "Franke, Albrecht, Schuster, Simon, Ludwig, Böhm, Winter, Kraus, Martin, Schumacher, Krämer, Vogt, "
            + "Stein, Jäger, Otto, Sommer, Groß, Seidel, Heinrich, Brandt, Haas, Schreiber, Graf, Schulte, "
            + "Dietrich, Ziegler, Kuhn, Kühn, Pohl, Engel, Horn, Busch, Bergmann, Thomas, Voigt, Sauer, Arnold, "
            + "Wolff, Pfeiffer, Steinmeier, Baerbock, Habeck, Lindner, Beckenbauer, Klinsmann, Schweinsteiger, "
            + "Lahm, Kroos, Neuer, Wirtz, Musiala, Rüdiger, Kimmich, Goretzka, Hummels, Ballack, Podolski, Klose, "
            + "Lauterbach, Wissing, Pistorius, Faeser, Wagenknecht, Söder, Laschet, Wüst, Kretschmann, Ramelow, "
            + "Voigtländer, Hasselhoff, Rosenthal, Rosenberg, Goldstein, Oppenheimer, Schwarzenegger, Zuckerberg, "
            + "Eisenhower, Habermas, Heidegger, Nietzsche, Schopenhauer, Feuerbach, Humboldt, Mendelssohn, "
            + "Beethoven, Schumann, Schönberg, Stockhausen, Fassbinder, Schlöndorff, Petersen, Tykwer, Fitzek, "
            + "Kehlmann, Schlink, Hesse, Böll, Enzensberger, Hartmut, Reinhard, Siegfried, Wolfgang, Friedhelm, "
            + "Ekkehard, Waltraud, Hildegard, Gertrud, Irmgard, Rosemarie, Annegret, Liselotte, Lufthansa, "
            + "Volkswagen, Mercedes, Porsche, Siemens, Rossmann, Lidl, Kaufland, Edeka, Starbucks, Burgerking, "
            + "McDonalds, Facebook, Instagram, YouTube, Netflix, Microsoft, Snapchat, Telegram, Samsung, WhatsApp, "
            + "Deutschlandfunk, Tagesschau, Tagesspiegel, Handelsblatt, Süddeutsche, Allianz, Commerzbank, "
            + "Sparkasse, Volksbank, Postbank, Raiffeisen, Dallmayr, Teekanne, Haribo, Ritter, Milka, Knorr, "
            + "Maggi, Dr.Oetker, Bahlsen, Leibniz, Nivea, Schwarzkopf, Henkel, Persil, Miele, Bosch, Grundig, "
            + "Telefunken, Blaupunkt, Osram, Continental, Thyssenkrupp, Hapag, Birkenstock, Adidas, Hugo, "
            + "Jägermeister, Warsteiner, Krombacher, Paulaner, Weihenstephan, Erdinger, Beck's, Bitburger, "
            + "Köstritzer, Radeberger, Zalando, Lieferando, Flixbus, Mediamarkt, Saturn, Deichmann, Tchibo, "
            + "Hornbach, Obi, Bauhaus, Toom, Fressnapf, Bundesliga, Schalke, Leverkusen, Hoffenheim, Eintracht, "
            + "Borussia, Hansa, Lufthansa, Liverpool, Hollywood, Manchester, Newcastle, Edinburgh, Wembley, "
            + "Broadway, Washington, Birmingham, Sheffield, Nottingham, Southampton, Portsmouth, Blackburn, "
            + "Middlesbrough, Sunderland, Cambridge, Oxford, Canterbury, Westminster, Greenwich, Brooklyn, "
            + "Manhattan, Philadelphia, Pittsburgh, Minneapolis, Sacramento, Tennessee, Massachusetts, Teheran, "
            + "Tehran, Isfahan, Schiras, Shiraz, Tabriz, Mashhad, Kermanshah, Khorramabad, Hormozgan, Mazandaran, "
            + "Kurdistan, Afghanistan, Pakistan, Tadschikistan, Usbekistan, Kasachstan, Aserbaidschan, Armenien, "
            + "Georgien, Norwegen, Schweden, Finnland, Dänemark, Niederlande, Griechenland, Großbritannien, "
            + "Südafrika, Neuseeland, Island, Lettland, "
            + "Litauen, Estland, Weißrussland, Slowakei, Slowenien, Kroatien, Bosnien, Montenegro, Mazedonien, "
            + "Rumänien, Bulgarien, Luxemburg, Liechtenstein";

    /** Compounds that are in no list as a whole. */
    static final String COMPOUNDS = "Anmeldebestätigung, Anmeldebescheinigung, Meldebescheinigung, Meldebestätigung, "
            + "Arbeitsunfähigkeitsbescheinigung, Umschulung, Verpflichtungserklärung, Aufenthaltserlaubnis, "
            + "Niederlassungserlaubnis, Arbeitserlaubnis, Einbürgerungstest, Einbürgerungsurkunde, "
            + "Integrationskurs, Sprachzertifikat, Sprachniveau, Deutschkurs, Führungszeugnis, "
            + "Bewerbungsschreiben, Vorstellungsgespräch, Arbeitsvertrag, Mietvertrag, Kaltmiete, Warmmiete, "
            + "Nebenkosten, Nebenkostenabrechnung, Kündigungsfrist, Hausverwaltung, Haftpflichtversicherung, "
            + "Krankenkasse, Versichertenkarte, Überweisungsschein, Krankschreibung, Rezeptgebühr, Fachärztin, "
            + "Hausarztpraxis, Zahnarzttermin, Kinderbetreuung, Kinderzuschlag, Kitaplatz, Elternabend, "
            + "Klassenfahrt, Zeugniskonferenz, Schulpflicht, Steuererklärung, Steueridentifikationsnummer, "
            + "Steuerklasse, Lohnsteuerbescheinigung, Rundfunkbeitrag, Bankverbindung, Überweisungsträger, "
            + "Dauerauftrag, Lastschrift, Girokonto, Geldautomat, Fahrkartenautomat, Schienenersatzverkehr, "
            + "Monatskarte, Semesterticket, Deutschlandticket, Anschlusszug, Gleisänderung, Mülltrennung, "
            + "Restmüll, Pfandflasche, Pfandautomat, Altglascontainer, Einkaufswagen, Kassenbon, Sonderangebot, "
            + "Mindesthaltbarkeitsdatum, Hähnchenbrust, Vollkornbrot, Laugenbrezel, Kartoffelsalat, Käsespätzle, "
            + "Apfelschorle, Spülmaschine, Verlängerungskabel, Ladekabel, Ladegerät, Benutzername, "
            + "Datenschutzerklärung, Nutzungsbedingungen, Zugangsdaten, Weiterbildung, Ausbildungsplatz, "
            + "Berufsschule, Probezeit, Mindestlohn, Gehaltserhöhung, Betriebsrat, Elternzeit, Mutterschutz, "
            + "Rentenversicherung, Arbeitslosengeld, Jobcenter, Bundesagentur, Standesamt, Eheschließung, "
            + "Geburtsurkunde, Fahrschule, Zulassungsstelle, Verkehrszeichen, Autobahnausfahrt, Reifenwechsel, "
            + "Winterreifen, Ausländerbehörde, Bürgergeld, "
            + "Kindergeld, Elterngeld, Wohngeldantrag, Wohnberechtigungsschein, "
            + "Mietschuldenfreiheitsbescheinigung, Selbstauskunft, Hausordnung, Treppenhausreinigung, Kehrwoche, "
            + "Sperrmüllabholung, Rauchmelder, Heizkostenabrechnung, Nachsendeauftrag, Briefwahlunterlagen, "
            + "Wahlbenachrichtigung, Personalausweisnummer, Reisepassfoto, Fingerabdrücke, Terminbestätigung, "
            + "Wartenummer, Warteschlange, Sachbearbeiterin, Dolmetscherin, Übersetzungsbüro, Zeugnisübersetzung, "
            + "Berufsanerkennung, Gleichwertigkeitsfeststellung, Pflegefachkraft, Altenpflegehelfer, "
            + "Gesundheitszeugnis, Arbeitsschutzkleidung, Schichtplan, Nachtschicht, Stundenzettel, "
            + "Lohnabrechnung, Gehaltsabrechnung, Urlaubsantrag, Krankmeldung, Arbeitszeugnis, Aufhebungsvertrag, "
            + "Zeitarbeitsfirma, Leiharbeiter, Minijobber, Werkstudent, Praktikumsplatz, Lebenspartnerschaft, "
            + "Kinderkrankheit, Impfausweis, Notaufnahme, Krankenhausaufenthalt, Schmerztablette, Hustensaft, "
            + "Halsschmerzen, Bauchschmerzen, Rückenschmerzen, Hausschuhe, Regenjacke, Winterjacke, Gummistiefel, "
            + "Sonnenbrille, Handschuhfach, Kofferraum, Parkscheibe, Parkhaus, Blitzer, Bußgeldbescheid, "
            + "Führerscheinprüfung, Theorieprüfung, Fahrradhelm, Fahrradschloss, Fahrradweg, Bushaltestelle, "
            + "Straßenbahnhaltestelle, U-Bahnstation, Umsteigebahnhof, Platzreservierung, Zugbegleiter, "
            + "Schaffnerin, Gepäckaufbewahrung, Flugverspätung, Handgepäck, Zimmerschlüssel, Frühstücksbuffet, "
            + "Speisekarte, Tagesgericht, Trinkgeld, Kellnerin, Getränkekarte, Leitungswasser, Mineralwasser, "
            + "Orangensaft, Apfelkuchen, Käsekuchen, Schwarzwälder, Rinderhackfleisch, Putenbrust, Tiefkühlpizza, "
            + "Gemüsesuppe, Backpulver, Vanillezucker, Kaffeemaschine, Wasserkocher, Mikrowelle, Kühlschranktür, "
            + "Waschpulver, Wäscheständer, Bügeleisen, Staubsaugerbeutel, Mülltonne, Glühbirne, Steckdosenleiste, "
            + "Schraubenzieher, Werkzeugkasten, Gartenschere, Blumenerde, Balkonpflanze, Haustürschlüssel, "
            + "Klingelschild, Briefkastenschlüssel, Hausmeister, Nachbarschaftshilfe, einscannen, ausdrucken, "
            + "alkoholfrei, glutenfrei, barrierefrei, umweltfreundlich, kinderfreundlich, verantwortungsbewusst, "
            + "wunderschön, stinklangweilig, todmüde, steinreich, hellblau, dunkelgrün, selbstgemacht, "
            + "hausgemacht, tiefgekühlt, vollautomatisch, kostenpflichtig, gebührenfrei, handgeschrieben, "
            + "kinderleicht, federleicht, blitzschnell, eiskalt";

    /** Requests and sentences: source|text|the other translation|Persian. The Persian stays as the service gave it. */
    static final String[] REQUESTS = {
            "en|Help me|Hilf mir|به من کمک کن",
            "en|help me|Hilf mir|به من کمک کن",
            "en|Help us|Hilf uns|به ما کمک کنید",
            "en|help him|Hilf ihm|به او کمک کنید",
            "en|Wait here|Warte hier|اینجا صبر کنید",
            "en|wait here|Warte hier|اینجا صبر کن",
            "en|Come in|Komm herein|بیا تو",
            "en|Come here|Komm her|بیا اینجا",
            "en|Sit down|Setz dich|بنشین",
            "en|Stop it|Hör auf|تمامش کن",
            "en|stop it|Hör auf|بس کن",
            "en|Tell me|Sag mir|به من بگو",
            "en|Call me|Ruf mich an|با من تماس بگیرید",
            "en|call me|Ruf mich an|با من تماس بگیر",
            "en|Call the police|Ruf die Polizei|با پلیس تماس بگیرید",
            "en|Open the door|Öffne die Tür|در را باز کن",
            "en|open the door|Öffne die Tür|در را باز کنید",
            "en|Close the window|Schließe das Fenster|پنجره را ببند",
            "en|Turn it off|Schalte es aus|خاموشش کن",
            "en|turn it off|Schalte es aus|آن را خاموش کنید",
            "en|Please wait|Bitte warten|لطفا صبر کنید",
            "en|please help|Bitte hilf|لطفا کمک کنید",
            "en|please|Bitte|لطفا",
            "en|Try again|Versuch es noch einmal|دوباره امتحان کنید",
            "en|try again|Versuch es nochmal|دوباره تلاش کنید",
            "en|Look at me|Schau mich an|به من نگاه کن",
            "en|look at this|Schau dir das an|به این نگاه کن",
            "en|Listen to me|Hör mir zu|به من گوش کن",
            "en|Hurry up|Beeil dich|عجله کن",
            "en|Wake up|Wach auf|بیدار شو",
            "en|Be careful|Sei vorsichtig|مراقب باش",
            "en|be quiet|Sei leise|ساکت باش",
            "en|Drive carefully|Fahr vorsichtig|با احتیاط رانندگی کنید",
            "en|Get well soon|Gute Besserung|زود خوب شو",
            "en|You must try|Du musst es versuchen|باید تلاش کنید",
            "en|Can you help|Können Sie helfen|می توانید کمک کنید",
            "en|Could you repeat|Könnten Sie wiederholen|میشه تکرار کنید",
            "en|Don't worry|Mach dir keine Sorgen|نگران نباش",
            "en|Don't do that|Mach das nicht|این کار را نکن",
            "en|Let me try|Lass mich versuchen|بگذار امتحان کنم",
            "en|Press here|Hier drücken|اینجا را فشار دهید",
            "en|Follow me|Folge mir|دنبالم کنید",
            "en|use this|benutze das|از این استفاده کنید",
            "en|write it down|schreib es auf|آن را یادداشت کن",
            "de|Hilf mir|Help me|به من کمک کن",
            "de|hilf mir|help me|به من کمک کن",
            "de|Helfen Sie mir|Help me|به من کمک کنید",
            "de|Bitte helfen Sie|Please help|لطفا کمک کنید",
            "de|Bitte warten|Please wait|لطفا صبر کنید",
            "de|bitte warten|please wait|لطفا صبر کنید",
            "de|Bitte nicht stören|Do not disturb|لطفا مزاحم نشوید",
            "de|Warte mal|Wait a minute|یه لحظه صبر کن",
            "de|Warte|Wait|صبر کن",
            "de|warte|wait|صبر کن",
            "de|Warten Sie|Wait|صبر کنید",
            "de|Komm her|Come here|بیا اینجا",
            "de|Hör auf|Stop it|بس کن",
            "de|hör auf|stop it|بس کن",
            "de|Hör zu|Listen|گوش کن",
            "de|Hören Sie zu|Listen|گوش کنید",
            "de|Mach auf|Open up|باز کن",
            "de|Mach das Licht aus|Turn off the light|چراغ را خاموش کن",
            "de|Rufen Sie an|Call|تماس بگیرید",
            "de|Ruf mich an|Call me|با من تماس بگیر",
            "de|Versuch es|Try it|امتحان کنید",
            "de|Versuchen Sie es|Try it|امتحانش کنید",
            "de|Können Sie helfen|Can you help|می توانید کمک کنید",
            "de|Sie müssen warten|You have to wait|شما باید صبر کنید",
            "de|Du musst aufpassen|You have to pay attention|باید توجه کنید",
            "de|Möchten Sie bezahlen|Would you like to pay|آیا می خواهید پرداخت کنید",
            "de|Sie dürfen anfangen|You may begin|می توانید شروع کنید",
            "de|Lass uns anfangen|Let's start|بیا شروع کنیم",
            "de|Lass mich schlafen|Let me sleep|بگذار بخوابم",
            "de|Wir müssen gehen|We have to go|باید برویم",
            "de|Geh schlafen|Go to sleep|برو بخواب",
            "de|geh schlafen|go to sleep|برو بخواب",
            "de|Öffne die Tür|Open the door|در را باز کن",
            "de|Öffnen Sie bitte|Please open|لطفا باز کنید",
            "de|Schau mal|Look|نگاه کن",
            "de|Pass auf|Watch out|مراقب باش",
            "de|Sei leise|Be quiet|ساکت باش",
            "de|Beeil dich|Hurry up|عجله کن",
            "de|Fahr vorsichtig|Drive carefully|با احتیاط رانندگی کن",
            "de|Wiederholen Sie bitte|Please repeat|لطفا تکرار کنید",
            "de|Steh auf|Stand up|بلند شو"};

    public static void main(String[] args) throws Exception {
        Homographs.set(Homographs.read(new java.io.FileInputStream("app/src/main/assets/meanings.txt")));
        en = Words.read(Lang.EN, new FileInputStream(A + "words_en.txt"));
        de = Words.read(Lang.DE, new FileInputStream(A + "words_de.txt"));
        Nouns nouns = Nouns.read(new FileInputStream(A + "de_nouns.txt"));
        Dict enDict = Dict.read(Lang.EN, new FileInputStream(A + "dict_en.txt"));
        Dict deDict = Dict.read(Lang.DE, new FileInputStream(A + "dict_de.txt"));
        r = new Resolver(en, de, nouns, enDict, deDict);
        r.learning = Lang.DE;
        Polish before = Engine.polish;
        Polish.persianWords = Words.read(Lang.FA, new FileInputStream(A + "words_fa.txt"));
        Engine.polish = new Polish(enDict, deDict, en, de, nouns);
        try {
            names();
            compounds();
            umlauts();
            article();
            marks();
            script();
            numbers();
            language();
            suggested();
            requests();
            capitals();
            fitting();
            homonyms();
            onePair();
            phrasalVerbs();
            germanSlips();
            olderVersion();
            chosenMeaning();
            kept();
            recent();
            sameLetters();
        } finally {
            Engine.polish = before;
        }
        // written as Persian and English are written
        String[][] half = {{"می رود", "می\u200cرود"}, {"دیده می شود", "دیده می\u200cشود"}, {"او نمی داند و می رود", "او نمی\u200cداند و می\u200cرود"}, {"قلم ها", "قلم\u200cها"},
                {"می و معشوق", "می و معشوق"}, {"قدیمی است", "قدیمی است"}, {"رسمی", "رسمی"}, {"نمی\u200cشود", "نمی\u200cشود"}};
        for (String[] x : half) eq(x[1], Polish.halfSpace(x[0]), "the half space of " + x[0]);
        String[][] small = {{"i went", "I went"}, {"so am i", "so am I"}, {"i'm tired", "I'm tired"}, {"i.e. this", "i.e. this"}, {"wi-fi is on", "wi-fi is on"}, {"in it", "in it"}};
        for (String[] x : small) eq(x[1], Polish.capitalI(x[0]), "I in " + x[0]);
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static Resolver.Prepared p(String typed) {
        return r.prepare(typed, null, null);
    }

    /** A name is never replaced: not by a compound that looks like it, not as an unknown word. */
    static void names() {
        int n = 0;
        for (String w : NAMES.split(", ")) {
            Resolver.Prepared p = p(w);
            eq(w, p.text, w + " is looked up as typed");
            ok(!p.corrected, w + " is not corrected");
            ok(p.split == null || !p.split.corrected, w + " is not taken for another compound");
            // (the closest words are looked for only then, as the app does: it is slow)
            if (WordCheck.notAWord(plain(w, Lang.DE, w, "\u0646\u0627\u0645"), p, LISTS))
                eq(null, WordCheck.sure(w, WordCheck.near(w, null, "", LISTS), ""), w + " is not replaced");
            n++;
        }
        ok(n >= 300, "enough names: " + n);
        for (String w : new String[]{"Müller", "Mueller", "Muller", "Schmitt", "Becker", "Muenchen", "Koeln", "Turkei"})
            ok(Names.is(w), w + " is a known name");
        ok(!Names.is("mull"), "Müll is none");
        for (String w : new String[]{"Kassel", "Neuss", "Schwerin", "Herat"})
            ok(!WordCheck.notAWord(plain(w, Lang.DE, w, "\u0646\u0627\u0645"), p(w), LISTS), w + " is a town");
        // a plain slip of a long noun is still put right
        String s = WordCheck.sure("Regenschrim", WordCheck.near("Regenschrim", null, "", LISTS), "");
        eq("Regenschirm", s, "Regenschrim");
        ok(!WordCheck.mayReplace("Schmitt", "Schnitt", ""), "a letter put for another makes a name");
        ok(WordCheck.mayReplace("schmeterling", "Schmetterling", ""), "typed small: no name");
    }

    static void compounds() {
        // written without the dots: the word list has the right spelling
        String[][] dots = {{"Grossbritannien", "Großbritannien"}, {"Osterreich", "Österreich"}, {"Oesterreich", "Österreich"}, {"Turkei", "Türkei"},
                {"Tuerkei", "Türkei"}, {"Auslanderbehorde", "Ausländerbehörde"}, {"Auslaenderbehoerde", "Ausländerbehörde"}, {"Burgergeld", "Bürgergeld"}};
        for (String[] d : dots) eq(d[1], p(d[0]).text, d[0] + " is looked up as " + d[1]);
        for (String w : COMPOUNDS.split(", ")) {
            Resolver.Prepared p = p(w);
            ok(p.text.equalsIgnoreCase(w), w + " is looked up as typed, not as " + p.text);
        }
        Resolver.Prepared p = p("marketingassitentin");
        eq("marketingassitentin", p.text, "a compound with a typo: as typed");
        eq(Lang.DE, p.source, "read as German, whatever the service takes it for");
        eq("Marketingassistentin", p.hint, "the right one is offered");
        // English words made of two words are no German compounds
        for (String w : new String[]{"armrest", "bootcamp", "kindergartener", "wanderlust"}) {
            p = p(w);
            eq(w, p.text, w);
            eq(null, p.split, w + " is not taken apart");
        }
        // the parts are named, not put together to a translation
        Compounds.Split s = r.compounds.split("Datenschutz", true);
        String parts = r.compounds.partsText(s, null);
        ok(parts.contains("Daten (") && parts.contains(" + Schutz ("), "parts: " + parts);
        eq(parts, r.compounds.partsText(s, java.util.EnumSet.of(Lang.EN, Lang.DE)), "without Persian: the same, they are English");
        parts = r.compounds.partsText(s, java.util.EnumSet.of(Lang.FA));
        ok(Text.hasPersian(parts) && !parts.contains("data"), "with Persian only, the parts are in Persian: " + parts);
        eq("", r.compounds.partsText(null, null), "no parts");
    }

    static void umlauts() {
        // plain English is left alone
        for (String w : new String[]{"I need a store", "The plane is late", "fur coat", "store", "manner", "stuck", "house"}) {
            Resolver.Prepared p = p(w);
            eq(w, p.text, w);
            eq(null, p.hint, w + ": nothing offered");
        }
        eq("Größe", p("groesse").text, "groesse");
        eq("müde", p("mude").text, "mude is no word: müde");
        ok(p("mude").corrected, "and said so");
        // a word of its own stays: at most the other one is offered
        eq("Wahlen", p("Wahlen").text, "Wahlen");
        eq("Uber", p("Uber").text, "Uber");
        eq("gross", p("gross").text, "gross is English too");
        eq("groß", p("gross").hint, "groß is offered");
        r.learning = Lang.EN;
        eq(null, p("gross").hint, "not to someone who learns English");
        r.learning = Lang.DE;
        // a noun is put right and said so: with ae, oe, ue, ss, or with the plain vowel when that is no word itself
        // (the word list writes some of these small: münze, schlüssel)
        for (String[] x : new String[][]{{"Schluessel", "Schlüssel"}, {"Muenze", "Münze"}, {"Geraet", "Gerät"}, {"Naehe", "Nähe"},
                {"Wueste", "Wüste"}, {"Luege", "Lüge"}, {"Wuerde", "Würde"}, {"Aerger", "Ärger"}, {"Ruecken", "Rücken"},
                {"Gruesse", "Grüße"}, {"Heiss", "Heiß"}, {"Draussen", "Draußen"}, {"Ausserdem", "Außerdem"}, {"Schlussel", "Schlüssel"},
                {"Munze", "Münze"}, {"Luge", "Lüge"}, {"Loffel", "Löffel"}, {"erzahlen", "erzählen"}, {"befordern", "befördern"},
                {"zuenden", "zünden"}, {"Lieblingsgetrank", "Lieblingsgetränk"}}) {
            Resolver.Prepared p = p(x[0]);
            eq(x[1], p.text, x[0]);
            ok(p.corrected, x[0] + ": said so");
            eq(null, p.hint, x[0] + ": nothing else is offered");
        }
        // real words and names of the same letters stay, the one with the umlaut is offered
        for (String[] x : new String[][]{{"Kuhn", "Kühn"}, {"Buhne", "Bühne"}, {"Losung", "Lösung"}, {"gewahren", "gewähren"}}) {
            eq(x[0], p(x[0]).text, x[0] + " stays");
            eq(x[1], p(x[0]).hint, x[0]);
        }
        eq("ausdrucken", p("ausdrucken").text, "ausdrucken: to print out");
        // put right by its capital (Gruss, a noun): not also "Did you mean Grüß?"
        for (String[] x : new String[][]{{"Gruss", "Gruß"}, {"Fuss", "Fuß"}, {"Strassenbahner", "Straßenbahner"}}) {
            eq(x[1], p(x[0]).text, x[0]);
            eq(null, p(x[0]).hint, x[0] + " is put right, nothing is offered");
        }
    }

    static void article() {
        for (String[] x : new String[][]{{"das Haus", "Haus"}, {"der Tisch", "Tisch"}, {"die Freundschaft", "Freundschaft"},
                {"ein Haus", "Haus"}, {"Haus.", "Haus"}, {"Tisch,", "Tisch"}, {"„Danke!“", "Danke"}, {"Bitte!", "Bitte"}, {"Help!", "Help"}, {"the house", "house"}}) {
            Resolver.Prepared p = p(x[0]);
            eq(x[1], p.text, x[0]);
            ok(!p.corrected, x[0] + ": nothing was corrected");
            ok(r.offline(p, true, 0) != null, x[0] + " is answered without internet");
        }
        eq(Lang.DE, p("das Haus").source, "das Haus is German");
        for (String w : new String[]{"das Haus !", "ein Hund.", "( das Haus )"}) eq(Lang.DE, p(w).source, w + " is German");
        for (String w : new String[]{"the dog", "the dog !", "« the house »"}) eq(Lang.EN, p(w).source, w + " is English");
        // a space before the mark is no article: the language is seen as without the mark
        for (String m : new String[]{" !", " ?", " .", " :", " , ", " \u061F"})
            for (String w : new String[]{"\u0633\u0644\u0627\u0645", "\u062E\u0627\u0646\u0647", "Hello", "why", "dog", "Haus", "Danke"}) {
                eq(w, p(w + m).text, w + m);
                eq(p(w).source, p(w + m).source, w + m + ": the language of " + w);
                ok(r.offline(p(w + m), true, 0) != null, w + m + " is answered without internet");
            }
        for (String w : new String[]{"« \u06A9\u062A\u0627\u0628 »", "( dog )", "\" dog \""}) ok(p(w).source != Lang.DE, w + " is not German");
        eq("Achtung!", p("Achtung!").text, "Achtung! is a call, not respect");
        // not an article: another gender, a sentence, a title
        eq("der Haus", p("der Haus").text, "der Haus is no noun with its article");
        eq("Die Hard", p("Die Hard").text, "Die Hard");
        eq("die Hand geben", p("die Hand geben").text, "a phrase stays whole");
        eq("Wie geht es dir?", p("Wie geht es dir?").text, "a sentence keeps its mark");
        for (String w : new String[]{"Stimmt!", "Wahnsinn!", "Es geht.", "Wait!", "Komm!", "Warte!"}) eq(w, p(w).text, w + " keeps its mark");
    }

    /** Invisible marks copied with a word, and letters written as two signs. */
    static void marks() {
        eq("Übung", p("U\u0308bung").text, "u and two dots");
        eq("Haus", p("\uFEFFHaus").text, "a byte order mark");
        eq("Haustür", p("Haus\u00ADtür").text, "a soft hyphen");
        eq("Haus", p("\u200FHaus\u200B").text, "direction mark and empty space");
        eq("می\u200Cروم", p("می\u200Cروم").text, "the half space of Persian stays");
    }

    /** One Persian comma, question mark or digit does not make a text Persian. */
    static void script() {
        for (String s : new String[]{"Wie geht es dir؟", "I love you، mom", "Ich habe ۳ Kinder", "Ich heiße علی", "\uFEFFHaus", "Was heißt خانه auf Deutsch?"})
            ok(!Text.persian(s), s + " is not Persian");
        for (String s : new String[]{"خانه", "من در Berlin زندگی می\u200Cکنم", "سلام!", "کتاب؟"}) ok(Text.persian(s), s + " is Persian");
        eq(null, Text.fitting(Lang.DE, "خانه"), "a Persian word while the chip says German");
        eq(null, Text.fitting(Lang.FA, "Haus"), "a German word while the chip says Persian");
        eq(Lang.DE, Text.fitting(Lang.DE, "Haus"), "the chosen language");
        eq(Lang.EN, Text.fitting(Lang.EN, "8"), "digits fit all");
        eq(null, Text.fitting(null, "Haus"), "none chosen");
    }

    static void numbers() {
        eq("null Komma eins zwei fünf", Numbers.decimalWords("0,125", Lang.DE), "0,125 is a decimal, not 125");
        eq(-1L, Numbers.parse("0,125"), "0,125 is no whole number");
        eq(Lang.DE, p("zwei Millionen").source == null ? r.guess("zwei Millionen") : p("zwei Millionen").source, "Millionen is German");
        Lookup l = r.offline(p("1990"), true, 0);
        eq("eintausendneunhundertneunzig", l.source == Lang.DE ? l.query : l.result(Lang.DE).text, "1990 as a number");
        ok(terms(l).contains("neunzehnhundertneunzig"), "1990 as a year: " + terms(l));
        ok(terms(l).contains("nineteen ninety"), "and in English: " + terms(l));
        ok(!terms(r.offline(p("990"), true, 0)).contains("nine ninety"), "990 is no year");
    }

    static String terms(Lookup l) {
        StringBuilder b = new StringBuilder();
        for (Lookup.Result x : l.results) for (Lookup.Sense s : x.senses) b.append(String.join(", ", s.terms)).append(", ");
        return b.toString();
    }

    /** Words both languages have, for a learner of German. */
    static void language() {
        for (String w : new String[]{"war", "bald", "also", "fast", "laden"}) eq(Lang.DE, r.forLearner(w), w + " is read as German");
        for (String w : new String[]{"hole", "lag", "leg", "sage", "pause", "pass", "west"}) eq(null, r.forLearner(w), w + ": the service decides");
        Lookup fast = plain("fast", Lang.DE, "almost", "تقریباً");
        eq(Lang.EN, r.alsoIn(fast), "fast is an English word too");
        List<Lookup.Result> listed = new ArrayList<>();
        listed.add(new Lookup.Result(Lang.EN, "almost", java.util.Collections.singletonList(new Lookup.Sense("adverb", java.util.Arrays.asList("almost", "nearly", "most", "virtually")))));
        listed.add(new Lookup.Result(Lang.FA, "تقریباً", java.util.Collections.singletonList(new Lookup.Sense("adverb", java.util.Collections.singletonList("تقریباً")))));
        eq(Lang.EN, r.alsoIn(new Lookup("fast", Lang.DE, listed, Services.NAMES[0], 1)), "also once the service has answered");
        eq(Lang.DE, r.alsoIn(plain("gift", Lang.EN, "Geschenk", "هدیه")), "gift: das Gift");
        eq(null, r.alsoIn(plain("Hand", Lang.DE, "hand", "دست")), "Hand means the same");
        eq(null, r.alsoIn(plain("Haus", Lang.DE, "house", "خانه")), "Haus is only German");
        eq(null, r.alsoIn(plain("خانه", Lang.FA, "Haus", "house")), "nor for Persian");
        eq(null, r.alsoIn(plain("dick", Lang.DE, "thick", "کلفت")), "the vulgar English dick is not offered");
        eq(null, r.alsoIn(plain("puff", Lang.EN, "Hauch", "فوت")), "nor the German Puff");
    }

    /** Suggestions while typing name the noun, not a rare form in small letters. */
    static void suggested() {
        eq("Schloss", r.suggested("schloss", false), "das Schloss, not schloss of schließen");
        eq("essen", r.suggested("essen", false), "essen is a word");
        eq("Essen", r.suggested("essen", true), "begun with a capital: the noun");
        eq("schnell", r.suggested("schnell", true), "no noun");
        eq("Haus", r.suggested("Haus", false), "as it is");
    }

    /** The answer of a service that gives one word per language and no lists. */
    static Lookup plain(String q, Lang s, String other, String fa) {
        List<Lookup.Result> rs = new ArrayList<>();
        for (Lang t : s.targets()) rs.add(new Lookup.Result(t, t == Lang.FA || s == Lang.FA && t == Lang.EN ? fa : other, new ArrayList<>()));
        return new Lookup(q, s, rs, Services.NAMES[Services.GOOGLE], 1);
    }

    /** The groups of "noun:a,b;verb:c" in tests/fixtures/service_pairs.txt. */
    static List<Lookup.Sense> senses(String s) {
        List<Lookup.Sense> out = new ArrayList<>();
        for (String g : s.split(";")) {
            int i = g.indexOf(':');
            if (i > 0) out.add(new Lookup.Sense(g.substring(0, i), new ArrayList<>(java.util.Arrays.asList(g.substring(i + 1).split(",")))));
        }
        return out;
    }

    /**
     * Recorded answers of the service (danke → "Thanks" · با تشکر, gleich → even · حتی, run → laufen · اجرا کردن): the
     * two main words shown are one pair of the word's own dictionary entry, or the service's when they go together.
     */
    static void onePair() throws IOException {
        int n = 0;
        for (String line : java.nio.file.Files.readAllLines(new File("tests/fixtures/service_pairs.txt").toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
            if (line.startsWith("#")) continue;
            String[] x = line.split("\\|", -1);
            Lang s = Lang.of(x[0]);
            List<Lookup.Result> rs = new ArrayList<>();
            for (int i = 0; i < 2; i++) rs.add(new Lookup.Result(s.targets()[i], x[3 + 2 * i], senses(x[4 + 2 * i])));
            Lookup l = Engine.polish.apply(new Lookup(x[1], s, rs, Services.NAMES[0], 1, "", x[2]));
            eq(x[7] + " · " + x[8], l.results.get(0).text + " · " + l.results.get(1).text, x[1] + " (" + x[0] + ")");
            n++;
            // what the service gave is not lost: it stays among the meanings
            for (int i = 0; i < 2; i++) {
                Lookup.Result r = l.results.get(i);
                for (Lookup.Sense g : r.senses) ok(g.terms.size() <= Services.MAX_TERMS, x[1] + ": no longer list");
                if (!r.senses.isEmpty() && x[1].matches("gleich|run|think|mean")) ok(Polish.has(r.senses, r.text), x[1] + ": the main word is listed too");
            }
        }
        ok(n > 140, n + " recorded words");
        // settled by the entry, or a pair that is not of the rare verb the service lists (hausen): not asked about again
        ok(Engine.polish.settled(plain("gleich", Lang.DE, "same", "یکسان")), "gleich is settled");
        List<Lookup.Result> home = new ArrayList<>();
        home.add(new Lookup.Result(Lang.EN, "home", senses("verb:live,hang out")));
        home.add(new Lookup.Result(Lang.FA, "خانه", new ArrayList<>()));
        ok(Engine.polish.settled(new Lookup("hause", Lang.DE, home, Services.NAMES[0], 1)), "hause → home · خانه, not زندگی کردن");
        // the groups below are the frequent word's, not those of the rare verb written alike; it is the dictionary form too
        for (String[] x : new String[][]{
                {"de", "hause", "hausen", "home", "verb:live,wreak havoc,hang out", "خانه", "", "Haus", "noun:house,home,building"},
                {"de", "schönen", "", "beautiful", "verb:brighten,dress up,clarify", "زیبا", "", "schön", "adjective:beautiful,nice,lovely"},
                {"de", "gleichen", "gleichen", "same", "verb:equal,resemble,be like,be similar to", "همان", "", "gleich", "adjective:same,equal"},
                {"de", "wusste", "wissen", "knew", "verb:realize", "دانست", "", "wissen", "verb:know"},
                {"en", "are", "are", "هستند", "verb:هستیم,هستید", "sind", "noun:Ar", "be", "verb:بودن,شدن"},
                {"en", "please", "", "لطفاً", "adverb:خواهشمند است", "bitte", "verb:gefallen,erfreuen", "", "interjection:لطفاً"}}) {
            Lang s = Lang.of(x[0]);
            List<Lookup.Result> rs = new ArrayList<>();
            rs.add(new Lookup.Result(s.targets()[0], x[3], senses(x[4])));
            rs.add(new Lookup.Result(s.targets()[1], x[5], senses(x[6])));
            Lookup l = Engine.polish.apply(new Lookup(x[1], s, rs, Services.NAMES[0], 1, "", x[2]));
            Lookup.Sense g = l.results.get(0).senses.get(0);
            eq(x[8], g.pos + ":" + String.join(",", g.terms), x[1] + ": the meanings of its word");
            eq(x[7], l.baseForm, x[1] + ": its dictionary form");
            ok(!l.results.get(1).senses.isEmpty() && !l.results.get(1).senses.get(0).terms.contains("Ar"), x[1] + ": in the other language too");
        }
        ok(!Engine.polish.settled(plain("zischen", Lang.DE, "hiss", "هیس")), "zischen → هیس is asked about: a verb");
    }

    /** An English phrasal verb of the list has the list's own words, not a translation of its English meaning. */
    static void phrasalVerbs() throws IOException {
        Phrasal ph = Phrasal.read(new FileInputStream(A + "phrasal_en.txt"));
        String[][] x = {{"give up", "aufgeben", "تسلیم شدن", "aufgeben · دست کشیدن"}, {"put on", "aufsetzen", "قرار دادن", "anziehen · پوشیدن"},
                {"take off", "abheben", "برخاستن", "ausziehen · درآوردن"}, {"look after", "betreuen", "مراقبت از", "sich kümmern um · مراقبت کردن"},
                {"get up", "aufstehen", "بلند شدن", "aufstehen · بلند شدن"}, {"turn on", "einschalten", "روشن کردن", "einschalten · روشن کردن"}};
        for (String[] w : x) {
            Lookup l = ph.ownWords(plain(w[0], Lang.EN, w[1], w[2]));
            eq(w[3], l.result(Lang.DE).text + " · " + l.result(Lang.FA).text, w[0]);
        }
        Lookup l = plain("find me", Lang.EN, "finde mich", "پیدایم کن");
        ok(ph.ownWords(l) == l, "no phrasal verb of the list");
    }

    /** German words with a slip that the service calls English. */
    static void germanSlips() {
        WordCheck.Lists lists = new WordCheck.Lists() {
            @Override public Words words(Lang l) {
                return l == Lang.EN ? en : l == Lang.DE ? de : null;
            }

            @Override public Nouns nouns() {
                return r.nouns;
            }

            @Override public Dict dict(Lang l) {
                return l == Lang.EN ? r.enDict : l == Lang.DE ? r.deDict : null;
            }

            @Override public Resolver resolver() {
                return r;
            }
        };
        // the resolver sees the compound: German, the right word offered
        for (String[] x : new String[][]{{"marketingassitentin", "Marketingassistentin"}, {"mitarbeiterschulng", "Mitarbeiterschulung"}, {"teamleterin", "Teamleiterin"},
                {"projektberatr", "Projektberater"}, {"versicherungsberatr", "Versicherungsberater"}}) {
            Resolver.Prepared p = p(x[0]);
            eq("DE " + x[1] + " " + x[0], p.source + " " + p.hint + " " + p.text, x[0]);
        }
        // a compound of the dictionary is put right like any other word
        for (String[] x : new String[][]{{"haustürschlüsel", "Haustürschlüssel"}, {"kundenberatr", "Kundenberater"}, {"führerscheinprüfng", "Führerscheinprüfung"}})
            eq(x[1], WordCheck.sure(x[0], WordCheck.near(x[0], null, "", lists), ""), x[0]);
        // else the service's own German says it
        for (String[] x : new String[][]{{"arbeitsvertag", "Arbeitsvertrag"}, {"projektmanagerinn", "die Projektmanagerin"}, {"wohnungssuhe", "die Wohnungssuche"},
                {"softwareentwikler", "Softwareentwickler"}, {"fahrkartenautomt", "Fahrkartenautomat"}})
            eq(x[1].replaceFirst("^die ", ""), WordCheck.germanSlip(plain(x[0], Lang.EN, x[1], "…"), x[0], lists), x[0]);
        // no slip: English words, names, a word written the same, another word
        for (String[] x : new String[][]{{"blockchain", "Blockchain"}, {"wintersports", "Wintersport"}, {"centimeter", "Zentimeter"}, {"bookmaker", "Buchmacher"},
                {"armrest", "Armlehne"}, {"frankfurt", "Frankfurt"}, {"landowner", "Landbesitzer"}, {"goldmine", "Goldmine"}, {"kindergartener", "Kindergärtner"}})
            eq(null, WordCheck.germanSlip(plain(x[0], Lang.EN, x[1], "…"), x[0], lists), x[0] + " stays as typed");
        Lookup rare = plain("clarinettist", Lang.EN, "Klarinettist", "نوازنده‌ی کلارینت");
        rare.define();
        eq(null, WordCheck.germanSlip(rare, "clarinettist", lists), "an English word the service explains");
        // "Did you mean": the resolver's word, unless the service has one of its own
        Lookup l = plain("marketingassitentin", Lang.DE, "marketing assistant", "دستیار بازاریابی");
        eq("Marketingassistentin", Answers.offered(l, "Marketingassistentin", r::offered).suggestion, "offered");
        eq("Marketingassistentin", Answers.offered(l.withSuggestion("marketing assistentin"), "Marketingassistentin", r::offered).suggestion, "not the word cut in two");
        eq("Schule", Answers.offered(plain("schuhle", Lang.DE, "…", "…").withSuggestion("Schule"), "Schuhe", r::offered).suggestion, "the service's own word");
        eq("", Answers.offered(l, null, r::offered).suggestion, "nothing to offer");
        // the service writes its word small: offered as German writes it
        eq("Marketingassistentin", Answers.offered(l.withSuggestion("marketingassistentin"), "Marketingassistentin", r::offered).suggestion, "the noun's capital");
        eq("Schule", Answers.offered(plain("schuhle", Lang.DE, "…", "…").withSuggestion("schule"), null, r::offered).suggestion, "a noun of the word list");
        eq("schön", Answers.offered(plain("schönn", Lang.DE, "…", "…").withSuggestion("schön"), null, r::offered).suggestion, "an adjective stays small");
        eq("house", Answers.offered(plain("hous", Lang.EN, "…", "…").withSuggestion("house"), null, r::offered).suggestion, "English as it is");
    }

    static String fa(String q, Lang s, String other, String fa) {
        return Engine.polish.apply(plain(q, s, other, fa)).result(Lang.FA).text;
    }

    static void requests() {
        ok(REQUESTS.length >= 60, "enough requests");
        for (String s : REQUESTS) {
            String[] x = s.split("\\|");
            String got = fa(x[1], Lang.of(x[0]), x[2], x[3]);
            // (the dictionary writes لطفاً with its tanwin)
            eq(Polish.halfSpace(x[3]), got.equals("لطفاً") ? "لطفا" : got, x[1] + " stays a request");
        }
        // a verb asked for as such has the infinitive, though the service gives an order
        String[][] verbs = {{"en", "turn on", "einschalten", "روشن کن", "روشن کردن"}, {"en", "wake up", "aufwachen", "بیدار شو", "بیدار شدن"},
                {"en", "to help", "helfen", "کمک کنید", "کمک کردن"}, {"en", "look for", "suchen", "جستجو کنید", "جستجو کردن"},
                {"en", "slow down", "verlangsamen", "سرعت خود را کم کنید", "سرعت خود را کم کردن"},
                {"de", "warten", "wait", "صبر کنید", "صبر کردن"}, {"de", "ausfüllen", "fill out", "پر کنید", "پر کردن"},
                {"de", "Tür öffnen", "open door", "در را باز کنید", "در را باز کردن"},
                {"de", "Hausaufgaben machen", "do homework", "تکالیف را انجام دهید", "تکالیف را انجام دادن"},
                {"de", "sich beeilen", "hurry", "عجله کن", "عجله کردن"}};
        for (String[] x : verbs) eq(x[4], fa(x[1], Lang.of(x[0]), x[2], x[3]), x[1] + " names a verb");
    }

    static String shown(String q, Lang s, Lang t, String text, String fa) {
        return Engine.polish.apply(plain(q, s, text, fa)).result(t).text;
    }

    static void capitals() {
        for (String[] x : new String[][]{{"you", "Sie", "شما"}, {"your", "Ihr", "شما"}, {"yours", "Ihrer", "مال شما"},
                {"ground", "Boden", "زمین"}, {"meeting", "Treffen", "ملاقات"}, {"sink", "Waschbecken", "سینک"}, {"words", "Worte", "کلمات"},
                {"shopping", "Einkaufen", "خرید"}, {"cookies", "Kekse", "کوکی\u200Cها"}, {"lie", "Lüge", "دروغ"}})
            eq(x[1], shown(x[0], Lang.EN, Lang.DE, x[1], x[2]), x[0] + " → " + x[1] + " keeps its capital");
        for (String[] x : new String[][]{{"tomorrow", "فردا", "Morgen", "morgen"}, {"hello", "سلام", "Hallo", "hallo"}, {"thanks", "ممنون", "Danke", "danke"}, {"good", "خوب", "Gut", "gut"},
                {"swim", "شنا کردن", "Schwimmen", "schwimmen"}})
            eq(x[3], shown(x[0], Lang.EN, Lang.DE, x[2], x[1]), x[0] + " → " + x[3] + ": no noun");
        for (String[] x : new String[][]{{"ich", "I"}, {"Gott", "God"}, {"Mai", "May"}, {"März", "March"}, {"Bibel", "Bible"}, {"Christ", "Christian"}})
            eq(x[1], shown(x[0], Lang.DE, Lang.EN, x[1], "…"), x[0] + " → " + x[1] + " keeps its capital");
        eq("doctor", shown("Arzt", Lang.DE, Lang.EN, "Doctor", "دکتر"), "an ordinary word does not");
        List<Lookup.Result> rs = new ArrayList<>();
        rs.add(new Lookup.Result(Lang.DE, "Sie", new ArrayList<>()));
        rs.add(new Lookup.Result(Lang.EN, "you", new ArrayList<>()));
        eq("Sie", Engine.polish.apply(new Lookup("شما", Lang.FA, rs, Services.NAMES[0], 1)).result(Lang.DE).text, "شما → Sie");
    }

    /** The Persian word is replaced only by one that goes with the other translation beside it. */
    static void fitting() {
        String[][] kept = {{"en", "row", "rudern", "پارو زدن"}, {"en", "knock", "klopfen", "در زدن"}, {"de", "Achtung", "attention", "توجه"}, {"de", "ihr", "her", "به او"}};
        for (String[] x : kept) eq(x[3], fa(x[1], Lang.of(x[0]), x[2], x[3]), x[1] + " · " + x[2] + " · " + x[3]);
        ok(Polish.faKey(fa("verlegen", Lang.DE, "embarrassed", "خجالت زده")).equals(Polish.faKey("خجالت زده")), "verlegen · embarrassed is not گم کردن");
        // a word the entry does not have gives way to the entry's of the same sense
        String[][] entry = {{"en", "jam", "Stau", "ترافیک", "راه\u200Cبندان"}, {"en", "play", "Theaterstück", "نمایشنامه", "نمایشنامه"}, {"en", "fall", "Sturz", "زمین خوردن", "سقوط"}};
        for (String[] x : entry) eq(x[4], fa(x[1], Lang.of(x[0]), x[2], x[3]), x[1] + " · " + x[2]);
        // and the service's stray word still goes
        String[][] put = {{"de", "Tisch", "table", "جدول", "میز"}, {"de", "einsteigen", "board", "تخته", "سوار شدن"},
                {"de", "gehen", "go", "برو", "رفتن"}, {"de", "anziehen", "put on", "قرار دادن", "پوشیدن"}};
        for (String[] x : put) eq(x[4], fa(x[1], Lang.of(x[0]), x[2], x[3]), x[1] + " · " + x[2]);
    }

    /**
     * The service goes from German to Persian through English: a word that fits another meaning of the English word is
     * wrong, and the German entry's own Persian is shown (Ufer · bank: not the money bank). It stays when it is right.
     */
    static void homonyms() {
        String[][] put = {{"Ufer", "bank", "بانک", "ساحل رودخانه"}, {"dauern", "last", "آخرین", "طول کشیدن"}, {"vorhanden", "present", "هدیه", "موجود"},
                {"Etage", "floor", "کف", "طبقه‌ی ساختمان"}, {"Stock", "floor", "کف", "طبقه‌ی ساختمان"}, {"Bühne", "stage", "مرحله", "صحنه‌ی نمایش"},
                {"Praxis", "practice", "تمرین", "مطب"}, {"Ausschlag", "rash", "عجولانه", "جوش پوستی"}, {"Vorsprung", "lead", "سرب", "برتری"},
                {"satt", "full", "پر", "سیر از غذا"}, {"Strafzettel", "ticket", "بلیت", "برگه‌ی جریمه"}, {"gelten", "apply", "درخواست دادن", "معتبر بودن"},
                {"Taschenlampe", "torch", "مشعل", "چراغ‌قوه"}, {"Kutsche", "coach", "مربی", "درشکه"}, {"erziehen", "raise", "بالا بردن", "تربیت کردن"},
                {"bringen", "take", "گرفتن", "بردن"}, {"leisten", "perform", "اجرا کردن", "انجام دادن"}};
        for (String[] x : put) eq(x[3], fa(x[0], Lang.DE, x[1], x[2]), x[0] + " · " + x[1] + " · " + x[2]);
        String[][] kept = {{"gehen", "walk", "راه رفتن"}, {"tragen", "wear", "پوشیدن"}, {"bringen", "take", "بردن"}, {"Achtung", "attention", "توجه"},
                {"Termin", "appointment", "قرار ملاقات"}, {"Strom", "electricity", "برق"}, {"sein", "his", "مال او"}};
        for (String[] x : kept) eq(x[2], fa(x[0], Lang.DE, x[1], x[2]), x[0] + " · " + x[1] + " keeps " + x[2]);
        eq("مال او", fa("sein", Lang.DE, "his", "او"), "sein · his is مال او, not او alone");
    }

    /** Words saved and looked up in an older version, which kept them as they were typed ("the dog", "Hilfe!"). */
    static void olderVersion() throws IOException {
        java.util.function.BiFunction<Lang, String, String> before = Notebook.shown;
        try {
            String[][] same = {{"en", "the dog", "dog"}, {"en", "dog.", "dog"}, {"en", "Hello!", "Hello"}, {"en", "the end", "end"},
                    {"de", "eine Wohnung", "Wohnung"}, {"de", "ein Hund", "Hund"}, {"de", "die Wohnung", "Wohnung"}, {"de", "Hilfe!", "Hilfe"},
                    {"de", "Haus.", "Haus"}, {"fa", "\u0633\u0644\u0627\u0645!", "\u0633\u0644\u0627\u0645"}, {"fa", "\u062E\u0627\u0646\u0647\u061F", "\u062E\u0627\u0646\u0647"}};
            for (String[] x : same) {
                Lang l = Lang.of(x[0]);
                Notebook.shown = null;                      // the older version
                Notebook n = new Notebook(file());
                Notebook.grade(n.save(l, x[1], "mine", "", 1000), Notebook.GOOD, 1000);
                Notebook.shown = (lang, w) -> r.bare(w, lang);
                String page = p(x[1]).text;
                eq(x[2], page, x[1] + " on the page");
                ok(n.isSaved(l, page), x[1] + ": the star is on");
                n.save(l, page, "", "", 2000);
                eq(1, n.saved(null).size(), x[1] + " is not saved a second time");
                eq(1, n.saved(null).get(0).reps, x[1] + " keeps its review");
                eq("mine", n.saved(null).get(0).back, x[1] + " keeps its meaning");
                History h = new History(file());
                h.add(plain(x[1], l, "a", "b"));
                Lookup k = Answers.kept(h, page, x[1], l, r::germanCase);
                eq(x[1], k == null ? null : k.query, "Recent has " + x[1]);
                // the other way round: the word saved now, its older form opened from Recent
                n = new Notebook(file());
                n.save(l, page, "mine", "", 1000);
                n.save(l, x[1], "", "", 2000);
                eq(1, n.saved(null).size(), x[1] + " is the card of " + page);
            }
            // other words: a phrase of its own, another noun, a sentence's mark
            String[][] other = {{"en", "the one", "one"}, {"de", "eine Menge", "Menge"}, {"en", "Wait!", "Wait"}, {"de", "ein Hund", "Hunde"}};
            for (String[] x : other) {
                Notebook n = new Notebook(file());
                n.save(Lang.of(x[0]), x[1], "mine", "", 1000);
                ok(!n.isSaved(Lang.of(x[0]), x[2]), x[1] + " is not the card of " + x[2]);
            }
            History h = new History(file());
            h.add(plain("mude", Lang.DE, "a", "b"));
            eq(null, Answers.kept(h, "müde", "mude", Lang.DE, r::germanCase), "müde is not what mude was kept as");
        } finally {
            Notebook.shown = before;
        }
    }

    static java.io.File file() throws IOException {
        java.io.File f = java.io.File.createTempFile("online", ".json");
        f.delete();
        f.deleteOnExit();
        return f;
    }

    static void chosenMeaning() {
        Lookup l = plain("damit", Lang.DE, "so that", "با آن");
        Senses.Option o = new Senses.Option("برای اینکه", Lang.FA, false);
        eq("برای اینکه", Senses.choose(l, o, new java.util.EnumMap<>(Lang.class), "so that").result(Lang.FA).text, "a conjunction keeps its برای");
        l = plain("turn on", Lang.EN, "einschalten", "روشن کردن");
        o = new Senses.Option("switch on", Lang.EN, true);
        java.util.Map<Lang, String> by = new java.util.EnumMap<>(Lang.class);
        by.put(Lang.FA, "برای روشن کردن");
        by.put(Lang.DE, "zu tragen");
        Lookup c = Senses.choose(l, o, by, "switch on");
        eq("روشن کردن", c.result(Lang.FA).text, "a verb without برای");
        eq("tragen", c.result(Lang.DE).text, "nor zu");
        // every chip of an English word has a sense, and no two the same: the choice is kept when the word is looked up
        // again, and its explanation and picture are not another meaning's (party: حزب has no other English word)
        int chips = 0;
        for (String q : new String[]{"party", "order", "letter", "lead", "change", "cold", "left", "date", "rock", "field", "you", "me", "know", "live"}) {
            Dict.Entry e = r.enDict.exact(q);
            List<Lookup.Result> rs = new ArrayList<>();
            for (Lang t : Lang.EN.targets()) rs.add(new Lookup.Result(t, e.targets.get(t).get(0).terms.get(0), e.targets.get(t)));
            l = new Lookup(q, Lang.EN, rs, Dict.SERVICE, 1);
            java.util.Set<String> kinds = new java.util.HashSet<>(), seen = new java.util.HashSet<>();
            for (Lookup.Sense s : e.targets.get(Lang.FA)) kinds.add(s.pos);
            for (Senses.Option x : Senses.of(l, null, kinds, e.targets, Senses.lex(r.enDict, r.deDict))) {
                if (x.known.isEmpty()) continue;
                c = Senses.choose(l, x, new java.util.EnumMap<>(x.known), Senses.sense(l, x, new java.util.EnumMap<>(x.known)));
                ok(!c.sense.isEmpty() && !Answers.refresh(c, false), q + " as " + x.label + " stays chosen");
                if (x.english.isEmpty()) {
                    ok(seen.add(c.sense), q + ": two meanings kept as " + c.sense);
                    eq(q, MeaningSource.meantEnglish(c), q + " as " + x.label + ": its English");
                }
                chips++;
            }
        }
        ok(chips >= 20, "meanings: " + chips);
    }

    /** An answer kept or built in, and the service's. */
    static void kept() {
        Lookup schloss = plain("schloss", Lang.DE, "closed", "بست");
        ok(!Answers.sameWord(schloss, "Schloss", r::germanCase), "das Schloss is not schloss of schließen");
        ok(Answers.sameWord(schloss, "schloss", r::germanCase), "schloss is");
        ok(Answers.sameWord(plain("haus", Lang.DE, "house", "خانه"), "Haus", r::germanCase), "haus is Haus");
        Lookup dict = new Lookup("Haus", Lang.DE, plain("Haus", Lang.DE, "house", "خانه").results, Dict.SERVICE, 1);
        Lookup parts = new Lookup("Datenschutz", Lang.DE, plain("Haus", Lang.DE, "x", "y").results, Compounds.SERVICE, 1);
        Lookup google = plain("Haus", Lang.DE, "house", "خانه");
        ok(Answers.refresh(dict, false), "the dictionary's answer is asked for again");
        ok(Answers.refresh(parts, false), "so is one made of the parts");
        ok(!Answers.refresh(google, false), "the service's is kept");
        ok(Answers.refresh(google, true), "a poor one is not");
        ok(Answers.replaces(google, null, false, Services.GOOGLE), "the service's answer takes the dictionary's place");
        ok(Answers.replaces(google.withSuggestion("für"), "für", false, Services.GOOGLE), "also beside the app's own suggestion");
        ok(!Answers.replaces(google.withSuggestion("Maus"), null, false, Services.GOOGLE), "not when the service means another word");
        ok(!Answers.replaces(google, null, true, Services.GOOGLE), "nor the answer of a corrected word");
        Lookup backup = new Lookup(google.query, google.source, google.results, Services.NAMES[Services.MYMEMORY], 1);
        ok(!Answers.replaces(backup, null, false, Services.GOOGLE), "nor the backup's single word");
        ok(Answers.replaces(backup, null, false, Services.MYMEMORY), "unless that service is the chosen one");
        // the dictionary's answer is on screen and no service answers (too many requests, a broken connection)
        ok(!Answers.replaces(null, null, false, Services.GOOGLE), "no answer: the dictionary's stays");
        ok(!Answers.replaces(null, "für", true, Services.MYMEMORY), "no answer, with a word offered");
        ok(!Answers.replaces(plain("Haus", Lang.DE, "Haus", "Haus"), null, false, Services.GOOGLE), "nor the text given back");
    }

    /** Recent keeps a finished lookup though a longer word follows, and drops only what was typed on. */
    static void recent() throws IOException {
        File f = File.createTempFile("history", ".json");
        ok(f.delete(), "an empty place");
        History h = new History(f);
        long t = 1_000_000L;
        h.add(plain("Haus", Lang.DE, "house", "خانه").withTime(t), true);
        h.add(plain("Hausaufgabe", Lang.DE, "homework", "تکلیف").withTime(t + 3000), true);
        ok(h.find("Haus", Lang.DE) != null, "Haus was looked up on purpose");
        h.add(plain("Hand", Lang.DE, "hand", "دست").withTime(t + 20000), false);
        h.add(plain("Handtuch", Lang.DE, "towel", "حوله").withTime(t + 22000), true);
        eq(null, h.find("Hand", Lang.DE), "Hand was only on the way to Handtuch");
        ok(h.find("Handtuch", Lang.DE) != null, "Handtuch");
        ok(!f.exists() || f.delete(), "tidied up");
        // Schloss and schloss (of schließen) have one place in the list: the noun keeps it
        h.add(plain("Schloss", Lang.DE, "castle", "قلعه").withTime(t + 30000), true);
        ok(Answers.nounKept(h, plain("schloss", Lang.DE, "closed", "بست"), r::germanCase), "Schloss stays in Recent");
        eq(null, Answers.kept(h, "schloss", "schloss", Lang.DE, r::germanCase), "but is no answer for schloss");
        ok(!Answers.nounKept(h, plain("Schloss", Lang.DE, "castle", "قلعه"), r::germanCase), "Schloss again");
        h.add(plain("haus", Lang.DE, "house", "خانه").withTime(t + 31000), true);
        ok(!Answers.nounKept(h, plain("Haus", Lang.DE, "house", "خانه"), r::germanCase), "Haus takes the place of haus");
        ok(!f.exists() || f.delete(), "tidied up");
    }

    static void sameLetters() {
        eq("laut", SameLetters.key(Lang.DE, "laut"), "laut: loud");
        eq("Laut", SameLetters.key(Lang.DE, "Laut"), "der Laut: the sound");
        eq("tisch", SameLetters.key(Lang.DE, "Tisch"), "one word however it is typed");
    }

    static final WordCheck.Lists LISTS = new WordCheck.Lists() {
        @Override public Words words(Lang l) {
            return l == Lang.DE ? de : l == Lang.EN ? en : null;
        }

        @Override public Nouns nouns() {
            return r.nouns;
        }

        @Override public Dict dict(Lang l) {
            return l == Lang.DE ? r.deDict : r.enDict;
        }

        @Override public Resolver resolver() {
            return r;
        }
    };
}
