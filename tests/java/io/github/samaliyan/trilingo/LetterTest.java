package io.github.samaliyan.trilingo;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Official letters: yes, no, partly or not yet; which times bind the reader. A wrong explanation can cost money or a right. */
public final class LetterTest {
    static int checks, failures;
    static final LocalDate TODAY = LocalDate.of(2027, 2, 10);
    static Letters l;

    static void ok(boolean b, String what) {
        checks++;
        if (!b) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    static void eq(Object want, Object got, String what) {
        ok(want == null ? got == null : want.equals(got), what + ": expected <" + want + "> got <" + got + ">");
    }

    public static void main(String[] a) throws IOException {
        l = Letters.read(new FileInputStream("app/src/main/assets/letters.txt"));
        texts();
        yesOrNo();
        when();
        lines();
        years();
        letters(a.length > 0 ? a[0] : "tests/fixtures/letters.txt", TODAY);
        letters("tests/fixtures/letters-2.txt", LocalDate.of(2026, 12, 22));
        System.out.println("LetterTest: " + checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }

    static Set<String> kinds(Letters.Report r) {
        Set<String> out = new TreeSet<>();
        for (Letters.Entry e : r.kinds) out.add(e.id);
        return out;
    }

    static String day(LocalDate d) {
        return String.format(Locale.ROOT, "%02d.%02d.%d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }

    /** The times of a report as the letters file writes them. */
    static List<String> times(Letters.Report r) {
        List<String> out = new ArrayList<>();
        for (Letters.Date d : r.dates) {
            if (d.kind == Letters.Date.OTHER) continue;
            int[] y = Letters.ymd(d.date);
            out.add((d.kind == Letters.Date.DEADLINE ? "D " : "A ") + day(LocalDate.of(y[0], y[1], y[2])) + (d.time.isEmpty() ? "" : " " + d.time));
        }
        for (LetterTimes.Period p : r.times) out.add("P " + p.text + (p.day == null ? "" : " > " + day(p.day)));
        for (String m : r.maybe) out.add("? " + m);
        return out;
    }

    static boolean sameTimes(List<String> want, List<String> got) {
        if (want.size() != got.size()) return false;
        List<String> left = new ArrayList<>(got);
        for (String w : want) {
            String hit = null;
            for (String g : left) {
                if (w.startsWith("P ")) {
                    String[] ws = w.split(" > "), gs = g.split(" > ");
                    if (g.startsWith(ws[0]) && (ws.length < 2 ? gs.length < 2 : gs.length > 1 && gs[1].equals(ws[1]))) hit = g;
                } else if (w.startsWith("? ") ? g.startsWith("? ") && g.contains(w.substring(2)) : g.equals(w)) hit = g;
            }
            if (hit == null) return false;
            left.remove(hit);
        }
        return true;
    }

    /** Each letter of a file with the kinds and the times it must have, and no others. */
    static void letters(String file, LocalDate today) throws IOException {
        String head = null;
        StringBuilder b = new StringBuilder();
        List<String[]> letters = new ArrayList<>();
        for (String line : Files.readAllLines(Paths.get(file), StandardCharsets.UTF_8)) {
            if (line.startsWith("//")) continue;
            if (line.startsWith("# ")) {
                if (head != null) letters.add(new String[]{head, b.toString().trim()});
                head = line.substring(2);
                b.setLength(0);
            } else b.append(line).append('\n');
        }
        letters.add(new String[]{head, b.toString().trim()});
        ok(letters.size() >= 20, "letters: " + letters.size());
        for (String[] x : letters) {
            String[] h = x[0].split("\\|");
            Set<String> want = new TreeSet<>(Arrays.asList(h[1].trim().split(" ")));
            want.remove("-");
            List<String> when = new ArrayList<>();
            for (String w : h[2].split(";")) if (!w.trim().equals("-")) when.add(w.trim());
            Letters.Report r = l.analyze(x[1], today);
            eq(want, kinds(r), "kind of '" + h[0].trim() + "'");
            ok(sameTimes(when, times(r)), "times of '" + h[0].trim() + "': expected " + when + " got " + times(r));
            if (h.length > 3) harmless(h[0].trim(), h[3].trim(), kinds(r));
        }
    }

    /** What does harm when it is wrong, "approved" and every advice to do nothing, stands only where the letter really ({@code truth}) says so. */
    static void harmless(String name, String truth, Set<String> got) {
        String[][] only = {{"granted", "ok"}, {"partly", "ok part"}, {"notice_ok", "terminationconfirm"}, {"dropped", "contract"},
                {"nothing_due", "contract debit credit"}, {"called_off", "apptmoved apptcancel"}};
        for (String[] o : only) {
            // (another event of the same day is off, and the letter says so)
            if (o[0].equals("called_off") && truth.equals("appt") && got.contains("appointment")) continue;
            ok(!got.contains(o[0]) || Arrays.asList(o[1].split(" ")).contains(truth), "'" + name + "' is " + truth + ", not " + o[0]);
        }
    }

    /** Every kind has a name, both languages, and what to do. */
    static void texts() {
        Set<String> ids = new TreeSet<>();
        for (Letters.Entry e : l.kinds) {
            ok(!e.id.isEmpty() && ids.add(e.id), "a kind has a name of its own: " + e.label);
            ok(!e.fa.isEmpty() && !e.en.isEmpty() && !e.doFa.isEmpty() && !e.doEn.isEmpty(), "explained: " + e.id);
        }
    }

    /** One sentence each: what it grants or refuses. Nothing doubtful may come out as "granted". */
    /** Sentences of official letters that grant the reader nothing, whatever word they hold: rules, wishes, other people's cases, papers. */
    static final String[] NO_YES = {
            // (no addressee, or only "können": not plain enough to call it an approval)
            "Nach Prüfung Ihrer Unterlagen können wir Ihnen die Leistungen gewähren.",
            "Die Erstausstattung für das Baby wird als einmalige Leistung gewährt.",
            "Wir können Ihnen heute eine Stelle als Lagerhelfer anbieten.",
            // what would have been, what was once, what is given to others, what is no benefit
            "Sehr gern hätten wir Ihnen die beantragte Rehabilitation bewilligt.",
            "Bei rechtzeitiger Antragstellung wäre Ihnen Kindergeld auch für diese Monate bewilligt worden.",
            "Bei einem niedrigeren Einkommen hätte Wohngeld bewilligt werden können.",
            "Gern hätten wir Ihre Tochter in unsere Schule aufgenommen.",
            "Wir hätten Ihrem Wunsch nach einer größeren Wohnung gern entsprochen.",
            "Ihren Resturlaub gewähren wir Ihnen vom 18.01.2027 bis zum 31.01.2027.",
            "Hiermit wird Ihnen Gelegenheit gewährt, sich bis zum 15.03.2027 zum Sachverhalt zu äußern.",
            "Wir gewähren Ihnen eine letzte Nachfrist bis zum 05.03.2027.",
            "Auf das Gerät gewähren wir Ihnen drei Jahre Garantie.",
            "Als treue Kundin gewähren wir Ihnen 20 % Rabatt.",
            "Ihnen wurden 3.000 Euro gewährt, die Sie nun zurückzahlen müssen.",
            "Dem Antrag auf Räumung der Wohnung wird stattgegeben.",
            "Dem Antrag auf Erlass einer einstweiligen Verfügung gegen Sie wird stattgegeben.",
            "Dem Antrag der Stadtwerke AG wird stattgegeben.",
            "Das Integrationsamt hat uns die Zustimmung zur Kündigung erteilt.",
            "Ihrem Vermieter wird die Erlaubnis erteilt, die Wohnung zu betreten.",
            "Der Eigentümerin des Nachbargrundstücks wurde die Baugenehmigung erteilt.",
            "Ihre Aufenthaltserlaubnis wurde bis zum 14.03.2027 erteilt und läuft somit bald ab.",
            "Ihnen wurde mit Bescheid vom 12.07.2026 Wohngeld bis zum 31.03.2027 bewilligt.",
            "Bitte legen Sie den Bescheid vor, mit dem Ihnen Wohngeld bewilligt wurde.",
            "Bisher haben wir Ihnen die Fahrten zur Dialyse genehmigt.",
            "Für Sie wurden Kredite bis zu 15.000 Euro vorab genehmigt.",
            "Mit nur einer Unterschrift wird Ihr Antrag sofort genehmigt.",
            "Der Staat gewährt Ihnen jetzt Zuschüsse von bis zu 70 %.",
            "Ihr Antrag wird in Kürze bewilligt.",
            "Sie möchten, dass Ihr Antrag bewilligt wird.",
            "Ihr Arzt ging davon aus, dass wir die Kosten für die Akupunktur übernehmen.",
            "Die Kosten in Höhe von 50 Euro werden von Ihnen übernommen.",
            "Das Kindergeld wird auf 0,00 Euro festgesetzt.",
            "Ihr Antrag auf Prozesskostenhilfe wird bewilligt mit der Maßgabe, dass Sie monatliche Raten von 60 Euro zahlen.",
            // a yes with a sign against it elsewhere in the letter
            "Ihr Antrag wurde bewilligt. Der Bescheid vom 03.01.2027 wird aufgehoben.",
            "Ihr Antrag wurde bewilligt. Leider steht das Geld nicht zur Verfügung.",
            "Für die Brille bewilligen wir Ihnen 120 Euro. Die Kontaktlinsen können wir nicht bezahlen.",
            "Wir kündigen das Arbeitsverhältnis zum 31.03.2027. Ihrem Antrag auf Teilzeit stimmen wir zu.",
            "Bitte legen Sie die Genehmigung Ihres Vermieters vor.",
            "Wurde Ihnen in den letzten zwei Jahren bereits eine Förderung bewilligt, geben Sie dies bitte an.",
            "Ihre Einwilligung in die Datenverarbeitung haben Sie am 02.01.2027 erteilt.",
            "Der Vermieter hat der Untervermietung bislang nicht zugestimmt.",
            "Bewilligte Leistungen werden am Monatsende ausgezahlt.",
            "Leistungen werden frühestens ab dem Monat der Antragstellung gewährt.",
            "Wohngeld wird nur auf Antrag gewährt.",
            "Die Kosten der Unterkunft werden nur übernommen, soweit sie angemessen sind.",
            "Sollten Sie die Genehmigung nicht vorlegen, wird das Verfahren eingestellt.",
            "Wir haben den Antrag Ihres Mannes bewilligt, über Ihren Antrag müssen wir noch entscheiden.",
            "Die Entscheidung, ob die Kosten übernommen werden, trifft der Medizinische Dienst.",
            "Ob Ihnen Kindergeld gewährt wird, prüft die Familienkasse.",
            "Sie haben beantragt, dass die Kosten für die Brille übernommen werden.",
            "Mit Ihrem Antrag begehren Sie, dass Ihnen die Leistungen ab Januar bewilligt werden.",
            "Ihr Ziel ist es, eine Aufenthaltserlaubnis erteilt zu bekommen.",
            "Für die Bewilligung fehlen uns noch folgende Unterlagen.",
            "Die Fahrtkosten hätten bei rechtzeitigem Antrag übernommen werden können.",
            "Eine Bewilligung wäre nur möglich gewesen, wenn Sie den Antrag vor Kursbeginn gestellt hätten.",
            "Der Arbeitgeber hat den Urlaub für diese Zeit nicht genehmigt.",
            "Bitte zahlen Sie die zu viel bewilligten 240 Euro zurück.",
            "Die Ihnen bewilligte Ratenzahlung haben Sie nicht eingehalten.",
            "Die gewährte Ratenzahlung wird hiermit widerrufen.",
            "Ihnen wurden im Jahr 2026 zu hohe Leistungen bewilligt.",
            "Wir gewähren Ihnen letztmalig eine Frist bis zum 01.03.2027.",
            "Nach § 44 SGB X kann eine Leistung rückwirkend gewährt werden.",
            "Unter Umständen können Ihnen Leistungen zur Bildung und Teilhabe bewilligt werden.",
            "Ihr Kind kann erst aufgenommen werden, wenn der Masernschutz nachgewiesen ist.",
            "Die Anerkennung Ihres Abschlusses erfordert eine Prüfung.",
            "Dem Antrag des Klägers auf Aufschub wurde vom Gericht stattgegeben, Ihr Einspruch ist damit hinfällig.",
            "Die Krankenkasse übernimmt diese Kosten in der Regel nicht.",
            "Private Zusatzversicherungen übernehmen häufig einen Teil der Kosten.",
            "Kosten, die über den Festbetrag hinausgehen, übernehmen wir nicht.",
            "Mahnkosten übernimmt der Schuldner.",
            "Die Kosten des Verfahrens übernimmt der Antragsteller.",
            "Der Eigenanteil an den Kosten ist von Ihnen zu übernehmen.",
            "Als Mieter übernehmen Sie die Kosten der Kleinreparaturen.",
            "Sie werden gebeten, die Kosten für die Reinigung zu übernehmen.",
            "Wer trägt die Kosten, wenn die Versicherung sie nicht übernimmt?",
            "Wir möchten Sie daran erinnern, dass Ihre Aufenthaltserlaubnis verlängert werden muss.",
            "Der Antrag Ihrer Nachbarin wurde genehmigt.",
            "Ab dem 01.04.2027 werden Zuschüsse nur noch online bewilligt.",
            "Wir haben beim Jobcenter angefragt, ob die Miete übernommen wird.",
            "Ihre Krankenkasse übernimmt die Kosten möglicherweise auf Antrag.",
            "Damit wir Ihnen Wohngeld bewilligen können, brauchen wir Ihren Mietvertrag.",
            "Um Ihnen die Leistungen gewähren zu können, benötigen wir Ihre Kontoauszüge.",
            "Bitte beachten Sie, dass Ihnen Leistungen nur bei Mitwirkung gewährt werden.",
            "Wir empfehlen Ihnen, sich die Kosten vorab von Ihrer Versicherung genehmigen zu lassen.",
            "Lassen Sie sich die Fahrkosten bitte vorher genehmigen.",
            "Sie dürfen erst arbeiten, wenn Ihnen die Erlaubnis erteilt wurde.",
            "Bis Ihnen die Erlaubnis erteilt wird, dürfen Sie nicht arbeiten.",
            "Ihr Vermieter muss die Untervermietung genehmigen.",
            "Wir haben Ihren Antrag auf Genehmigung der Untervermietung erhalten.",
            "Über die Bewilligung Ihres Antrags entscheidet der Ausschuss am 03.03.2027.",
            "Ihr Antrag wurde an die zuständige Stelle weitergeleitet, die über die Bewilligung entscheidet.",
            "Falls die Rentenversicherung Ihnen Rente gewährt, endet das Krankengeld.",
            "Haben Sie bereits Leistungen bewilligt bekommen?",
            "Ihr Bruder hat angegeben, dass Ihnen Wohngeld bewilligt wurde.",
            "Wir haben erfahren, dass Ihnen eine Rente gewährt wird.",
            "Sie teilten uns mit, dass Ihnen BAföG bewilligt wurde.",
            "Weil Ihnen seit Januar Elterngeld gewährt wird, sinkt Ihr Anspruch.",
            "Die Ihnen erteilte Aufenthaltserlaubnis läuft am 30.04.2027 ab.",
            "Eine Verlängerung der Ihnen gewährten Frist ist nicht möglich.",
            "Ihr Antrag wäre genehmigt worden, wenn die Unterlagen vollständig gewesen wären.",
            "Wir prüfen, ob Ihnen ein Zuschuss gewährt werden kann.",
            "Sie bekommen von uns Bescheid, sobald der Kurs genehmigt ist.",
            "Ihr Arbeitgeber hat uns mitgeteilt, dass er Ihren Urlaub genehmigt hat.",
            "Der bewilligte Betrag reicht für die Rechnung nicht aus, bitte zahlen Sie 40 Euro nach.",
            "Wir gewähren Ihnen bei Zahlung bis Freitag 2 Prozent Skonto.",
            "Wenn Ihr Kind eine Ganztagsschule besucht, werden die Kosten für das Mittagessen vom Jobcenter übernommen.",
            "Der Medizinische Dienst hat empfohlen, die Reha zu bewilligen.",
            "Ihre Ärztin hat die Bewilligung einer Haushaltshilfe befürwortet.",
            "Uns liegt keine Mitteilung vor, dass Ihnen die Leistung bewilligt wurde.",
            "Ob und in welcher Höhe Leistungen bewilligt werden, richtet sich nach Ihrem Einkommen.",
            "Ihnen bereits bewilligte Leistungen müssen Sie nicht erneut beantragen.",
            "Mit der Annahme des Angebots erkennen Sie unsere Geschäftsbedingungen an.",
            "Bei Bewilligung des Antrags erhalten Sie einen gesonderten Bescheid.",
            "Vor Erteilung der Aufenthaltserlaubnis müssen Sie die Gebühr bezahlen.",
            "Der Antrag wurde von Ihnen zurückgezogen, bevor er bewilligt werden konnte.",
            "Wir haben Ihnen eine letzte Frist gewährt, die Sie nicht genutzt haben.",
            "Der Bewilligungszeitraum endet am 28.02.2027.",
            "Unser Kunde hat Ihnen den Nachlass gewährt.",
            "Die Stadt gewährt Familien mit geringem Einkommen einen Zuschuss.",
            "Studierende haben Anspruch auf Förderung, wenn sie unter 45 Jahre alt sind.",
            "Nur bei vollständigen Angaben haben Sie Anspruch auf die Zahlung.",
            "Sie hätten Anspruch auf Wohngeld, haben aber keinen Antrag gestellt.",
            "Bewilligen Sie sich eine Pause: Kurse Ihrer Krankenkasse.",
            "Hiermit widerrufe ich die am 03.02.2027 erteilte Genehmigung.",
            "Der Gutachter erkennt die Beschwerden nicht als Berufskrankheit an.",
            "Ihre Beschwerden wurden zunächst als Berufskrankheit anerkannt, nach neuer Prüfung jedoch nicht mehr.",
            "Der Zuschuss wird Ihnen gewährt, wenn Sie den Verwendungsnachweis einreichen.",
            "Bitte lesen Sie genau, unter welchen Bedingungen Ihnen das Darlehen gewährt wurde.",
    };
    /** Plain good news, said in the usual ways. */
    static final String[] YES = {
            "Aufgrund Ihres Antrags vom 04.01.2027 bewillige ich Ihnen Wohngeld für die Zeit vom 01.02.2027 bis 31.01.2028.",
            "Da Sie alle Voraussetzungen erfüllen, wird Ihrem Antrag entsprochen.",
            "Gerne teilen wir Ihnen mit, dass wir die Kosten für den Sprachkurs übernehmen.",
            "Ihr Antrag auf Ratenzahlung wurde genehmigt.",
            "Der Antrag auf Kinderzuschlag wird bewilligt.",
            "Hiermit genehmigen wir die von Ihnen beantragte Untervermietung.",
            "Die beantragte Reha-Maßnahme wurde bewilligt.",
            "Für den Umzug werden Ihnen 600 Euro bewilligt.",
            "Kindergeld wird ab dem 01.03.2027 in Höhe von 259 Euro monatlich festgesetzt.",
            "Ihre Aufenthaltserlaubnis wird bis zum 30.06.2029 verlängert.",
            "Ihnen wird Grundsicherung ab März 2027 gewährt.",
            "Pflegegrad 2 wird ab dem 01.02.2027 anerkannt.",
            "Ihr ausländischer Abschluss wurde als gleichwertig anerkannt.",
            "Ihrem Widerspruch vom 03.01.2027 wird in vollem Umfang abgeholfen.",
            "Wir haben über Ihren Antrag entschieden und bewilligen Ihnen den Zuschuss.",
            "Zahnersatz: Wir übernehmen die Kosten laut Heil- und Kostenplan.",
    };

    static final String[][] SAID = {
            {"Die Kosten der Behandlung übernehmen wir bis zu einem Höchstbetrag von 300 Euro.", "partly"},
            {"Die Kosten übernehmen wir bis zu einem Höchstbetrag von 300 Euro.", "unclear"},
            {"Wir bewilligen Ihnen Wohngeld, allerdings erst ab März 2027.", "partly"},
            {"Zu Ihrem Antrag: Wir übernehmen 60 % der Kosten.", "partly"},
            {"Den Zuschuss bewilligen wir in Höhe von 200 Euro. Den Rest müssen Sie selbst zahlen.", "partly"},
            {"Ihr Antrag ist nicht bewilligungsfähig.", "refused"},
            {"Eine Übernahme der Kosten kommt nicht infrage.", "refused"},
            {"Ihr Antrag hat keinen Erfolg.", "refused"},
            {"Ihre Beschwerden wurden zunächst als Berufskrankheit anerkannt, nach neuer Prüfung jedoch nicht mehr.", "stopped"},
            {"Bitte erteilen Sie uns Ihre Zustimmung.", ""},
            {"Ihr Antrag kann leider nicht bewilligt werden.", "refused"},
            {"Wir können Ihren Antrag nicht genehmigen.", "refused"},
            {"Der Antrag wird nicht genehmigt.", "refused"},
            {"Leider ist es uns nicht möglich, Ihrem Antrag zu entsprechen.", "refused"},
            {"Ihr Antrag wurde nicht abgelehnt.", "unclear"},
            {"Ihr Antrag wurde keineswegs abgelehnt, sondern liegt noch zur Bearbeitung.", "unclear"},
            {"Der Antrag wird bewilligt, sofern Sie die fehlenden Nachweise einreichen.", "pending"},
            {"Nur wenn alle Unterlagen vorliegen, kann Ihr Antrag bewilligt werden.", "pending"},
            {"Ihr Antrag kann nur teilweise bewilligt werden.", "partly"},
            {"Wir haben Ihrem Antrag nur teilweise entsprochen.", "partly"},
            {"Statt der beantragten 6 Monate bewilligen wir Ihnen 3 Monate.", "partly"},
            {"Die Kosten für die Kur werden übernommen, die Fahrtkosten nicht.", "unclear"},
            {"Die Leistungen werden ab dem 01.03.2027 nicht mehr gewährt.", "stopped"},
            {"Ob Ihr Antrag bewilligt wird, erfahren Sie in den nächsten Wochen.", "pending"},
            {"Sobald Ihr Antrag bewilligt ist, erhalten Sie einen Bescheid.", "pending"},
            {"Ihr Antrag auf Verlängerung wird abgelehnt.", "refused"},
            {"Ihre Aufenthaltserlaubnis kann nicht verlängert werden.", "refused"},
            {"Die Verlängerung Ihrer Aufenthaltserlaubnis ist nicht möglich.", "refused"},
            {"Eine Kostenübernahme ist leider nicht möglich.", "refused"},
            {"Sie erfüllen die Voraussetzungen für Wohngeld nicht.", "refused"},
            {"Die Voraussetzungen für die Einbürgerung liegen nicht vor.", "refused"},
            {"Ein Anspruch auf Kindergeld besteht nicht.", "refused"},
            {"Mit Bescheid vom 01.09.2026 wurden Ihnen Leistungen bewilligt. Diese Bewilligung wird hiermit aufgehoben.", "stopped"},
            {"Mit Bescheid vom 01.02.2027 wurde Ihr Antrag bewilligt.", ""},
            {"Der Bewilligungsbescheid vom 01.01.2027 wird widerrufen.", "stopped"},
            {"Bitte legen Sie den Bewilligungsbescheid der Krankenkasse vor.", "documents"},
            {"Sie benötigen einen Bewilligungsbescheid des Jobcenters.", ""},
            {"Leider wurde Ihr Antrag bewilligt.", "unclear"},
            {"Ihrem Widerspruch kann nicht abgeholfen werden.", "refused"},
            {"Dem Widerspruch wird nicht stattgegeben.", "refused"},
            {"Dem Widerspruch wird teilweise abgeholfen.", "partly"},
            {"Ihr Antrag wurde bislang nicht bewilligt.", "pending"},
            {"Eine Ratenzahlung können wir Ihnen nicht gewähren.", "refused"},
            {"Wir gewähren Ihnen eine Frist bis zum 15.03.2027.", ""},
            {"Wir haben beschlossen, Ihren Antrag nicht zu bewilligen.", "refused"},
            {"Wir bedauern, Ihnen mitteilen zu müssen, dass Ihr Antrag abgelehnt wurde.", "refused"},
            {"Hiermit teilen wir Ihnen mit, dass wir Ihrem Antrag nicht zustimmen können.", "refused"},
            {"Eine Bewilligung ist ohne Einkommensnachweis nicht möglich.", "refused"},
            {"Ihr Antrag müsste abgelehnt werden, wenn Sie die Unterlagen nicht vorlegen.", "pending"},
            {"Wenn Sie nicht mitwirken, kann Ihr Antrag abgelehnt werden.", "pending"},
            {"Ihre Bewerbung konnten wir leider nicht berücksichtigen.", "refused"},
            {"Wir haben uns für einen anderen Bewerber entschieden.", "refused"},
            {"Wir können Ihnen die Wohnung leider nicht anbieten.", "refused"},
            {"Bewilligung ausgeschlossen", "refused"},
            {"Keine Bewilligung", "refused"},
            {"Antrag auf Bewilligung von Leistungen", ""},
            {"Die Bewilligung der Leistungen erfolgt unter dem Vorbehalt der Rückforderung.", "provisional"},
            {"Die Leistungen werden Ihnen vorläufig bewilligt.", "provisional"},
            {"Der Antrag wurde nicht genehmigt, weil die Wohnung zu groß ist.", "refused"},
            {"Es wurden Leistungen für Ihre Tochter bewilligt, für Ihren Sohn jedoch nicht.", "unclear"},
            {"Wir haben die Erstattung Ihrer Auslagen abgelehnt.", "refused"},
            {"Ihrem Antrag wird nicht entsprochen.", "refused"},
            {"Von einer Bewilligung müssen wir absehen.", "refused"},
            {"Die Bewilligung wird versagt.", "refused"},
            {"Ihr Antrag wurde bewilligt.", "granted"},
            {"Ihr Antrag vom 01.02.2027 ist genehmigt.", "granted"},
            {"Wir freuen uns, Ihnen mitteilen zu können, dass Ihr Antrag bewilligt wurde.", "granted"},
            {"Hiermit bewilligen wir Ihnen Leistungen für die Zeit vom 01.03.2027 bis 31.08.2027.", "granted"},
            {"Wir geben Ihrem Widerspruch statt.", "granted"},
            {"Ihnen wird Elterngeld in Höhe von 900 Euro gewährt.", "granted"},
            {"Wir haben Ihren Antrag geprüft und genehmigt.", "granted"},
            {"Ihr Antrag wurde bewilligt. Nicht benötigte Unterlagen senden wir zurück.", "granted"},
            {"Ihr Antrag auf Ratenzahlung wird genehmigt.", "granted"},
            {"Ihnen wird die Erlaubnis erteilt, in Deutschland zu arbeiten.", "granted"},
            {"Die Kosten der Behandlung werden von uns übernommen.", "granted"},
            {"Ihr Antrag auf Verlängerung der bewilligten Leistungen wurde abgelehnt.", "refused"},
            {"Leistungen können Ihnen für diesen Zeitraum nicht mehr bewilligt werden.", "stopped"},
            {"Bewilligt werden kann Ihr Antrag leider nicht.", "refused"},
            {"Bewilligt: 0,00 Euro", ""},
            {"Eine Genehmigung liegt nicht vor.", ""},
            {"Ohne Zustimmung des Vermieters wird die Untervermietung nicht genehmigt.", "refused"},
            {"Eine Verlängerung der Aufenthaltserlaubnis kommt nicht in Betracht.", "refused"},
            {"Eine Bewilligung kommt nicht in Betracht.", "refused"},
            {"Wir haben Ihren Antrag auf Kostenübernahme erhalten. Eine Zusage können wir Ihnen derzeit nicht geben.", "refused"},
            {"Die beantragten Leistungen stehen Ihnen nicht zu.", "refused"},
            {"Ihnen stehen keine Leistungen zu.", "refused"},
            {"Ihr Antrag war daher abzulehnen.", "refused"},
            {"Ihrem Antrag konnte nur zum Teil entsprochen werden.", "partly"},
            {"Wir erkennen Ihren ausländischen Abschluss nicht an.", "refused"},
            {"Ihr Abschluss wird nur teilweise anerkannt.", "partly"},
            {"Die Leistungen wurden zu Unrecht bewilligt.", "unclear"},
            {"Die Bewilligung vom 05.01.2027 war rechtswidrig und wird zurückgenommen.", "stopped"},
            {"Ihr Antrag gilt als abgelehnt.", "refused"},
            {"Ihr Antrag ist unvollständig und kann so nicht bewilligt werden.", "refused"},
            {"Sollte Ihr Antrag bewilligt werden, erhalten Sie eine Nachricht.", "pending"},
            {"Wurde Ihr Antrag bewilligt, müssen Sie nichts weiter tun.", "pending"},
            {"Bitte beachten Sie, dass Leistungen erst ab Antragstellung bewilligt werden können.", ""},
            {"Leistungen werden grundsätzlich nur für zwölf Monate bewilligt.", ""},
            {"Haben Sie bereits Leistungen bewilligt bekommen?", ""},
            {"Ihr Widerspruch gegen den Bewilligungsbescheid vom 03.01.2027 ist eingegangen.", ""},
            {"Ihr Widerspruch ist unzulässig.", "refused"},
            {"Die Klage wird abgewiesen.", "refused"},
            {"Der Bescheid vom 03.01.2027 wird aufgehoben. Ihnen werden Leistungen in Höhe von 500 Euro bewilligt.", "stopped unclear"},
            {"Der Ablehnungsbescheid vom 03.01.2027 wird aufgehoben.", "dropped"},
            {"Ihr Antrag auf Befreiung vom Rundfunkbeitrag wurde abgelehnt.", "refused"},
            {"Sie sind nicht von der Zuzahlung befreit.", "refused"},
            {"Eine Befreiung von der Zuzahlung ist nicht möglich.", "refused"},
            {"Wir haben die Genehmigung noch nicht erhalten.", ""},
            {"Es tut uns leid, aber wir können Ihren Wunsch nicht erfüllen.", "refused"},
            {"Wir müssen Ihnen absagen.", "refused"},
            {"Die Stelle ist bereits besetzt.", ""},
            {"Die Bewilligung endet am 31.03.2027.", ""},
            {"Ihre Leistungen werden ab dem 01.03.2027 neu berechnet.", ""},
            {"Ihr Antrag auf Erlass der Gebühren wird zurückgewiesen, da die Voraussetzungen fehlen.", "refused"},
            {"Eine Kopie der Genehmigung haben wir an Ihren Vermieter geschickt.", ""},
            {"Der Antrag wurde nicht fristgerecht gestellt und kann daher nicht berücksichtigt werden.", "refused"},
            {"Die Zahlung des Elterngeldes wird abgelehnt, soweit es den 13. Lebensmonat betrifft.", "partly"},
            {"Es besteht kein Grund, Ihren Antrag abzulehnen.", "unclear"},
            {"Ihrem Antrag wird unter der Bedingung stattgegeben, dass Sie die Kosten tragen.", "pending"},
            {"Kosten für Zahnersatz werden zu 60 Prozent übernommen.", "partly"},
            {"Die Kosten übernehmen Sie bitte selbst.", ""},
            {"Der Antrag ist genehmigungspflichtig.", ""},
            {"Wir bewilligen Ihnen das Wohngeld nicht.", "refused"},
            {"Wir bewilligen Ihnen kein Wohngeld.", "refused"},
            {"Ihr Antrag vom 03.01.2027 – nicht bewilligt", "refused"},
            {"Der Aufenthalt wird nicht gestattet.", "refused"},
            {"Ihre Duldung wird nicht verlängert.", "refused"},
            {"Ihre Duldung wird bis zum 31.05.2027 verlängert.", "granted"},
            {"Ihnen wird die Flüchtlingseigenschaft zuerkannt.", "granted asylum"},
            {"Die Flüchtlingseigenschaft wird nicht zuerkannt.", "refused asylum"},
            {"Das Mietverhältnis wird nicht gekündigt.", ""},
            {"Eine Kündigung ist nicht erforderlich.", ""},
            {"Dies ist keine Mahnung.", ""},
            {"Bei Zahlungsverzug wird eine Mahngebühr von 5 Euro erhoben.", ""},
            {"Diese Rechnung ist bereits bezahlt.", "nothing_due"},
            {"Bitte überweisen Sie nichts, der Betrag wird abgebucht.", "nothing_due debit"},
            {"Der Betrag konnte nicht abgebucht werden. Bitte überweisen Sie ihn bis zum 01.03.2027.", "reminder"},
            {"bewilligt \u2610 abgelehnt \u2612", "unclear"},
            {"Ihrem Antrag auf Elternzeit stimmen wir zu.", "granted"},
            {"Statt der beantragten sechs Wochen genehmigen wir Ihnen eine Kur von drei Wochen.", "partly"},
            {"Wohngeld haben Sie beantragt. Wir bewilligen 12 Stunden. Den weitergehenden Antrag lehnen wir ab.", "partly"},
            // a refusal in words of its own is at least "unclear"
            {"Leider haben wir uns für einen anderen Mietinteressenten entschieden.", "refused"},
            {"Zu Ihrer Bewerbung können wir Ihnen leider keine positive Rückmeldung geben.", "refused"},
            {"Ihre Tochter konnten wir dieses Mal nicht aufnehmen.", "unclear"},
            {"Weitere Fahrten bezahlen wir daher nicht.", "unclear"},
            // rules in a request for papers refuse nothing
            {"Später eingehende Unterlagen können nicht berücksichtigt werden.", ""},
            {"Unvollständige Anträge werden abgelehnt.", ""},
            {"Fotokopien werden nicht anerkannt.", ""},
            {"Eine Zahlung per Kreditkarte ist nicht möglich.", ""},
            // the last line of a reminder, and a demand that is really dropped
            {"Zahlungserinnerung. Bei zwischenzeitlicher Zahlung ist diese Mahnung gegenstandslos.", "reminder"},
            {"Haben Sie den Betrag bereits überwiesen, betrachten Sie diese Zahlungserinnerung bitte als gegenstandslos.", "reminder"},
            {"Mit Eingang Ihrer Zahlung ist diese Mahnung erledigt.", ""},
            {"Zahlen Sie innerhalb von 7 Tagen, dann sehen wir die Sache als erledigt an.", ""},
            {"Unsere Forderung vom 03.12.2026 ist hinfällig.", "dropped"},
            {"Das gegen Sie geführte Ermittlungsverfahren wurde eingestellt.", "dropped"},
            // rules of a practice call nothing off
            {"Ihr Termin ist am 12.03.2027 um 14:30 Uhr. Termine, die nicht mindestens 24 Stunden vorher abgesagt werden, stellen wir Ihnen in Rechnung.", "appointment"},
            {"Bei Verhinderung muss der Termin spätestens zwei Werktage vorher abgesagt werden.", "appointment"},
            {"Ihr Termin ist am 14.03.2027 um 11 Uhr. Kommen Sie zu spät, entfällt Ihr Termin.", "appointment"},
            {"Ihr Termin am 14.03.2027 um 11 Uhr entfällt.", "called_off"},
            // a notice that did not arrive, came too late or lacks something
            {"Ihre Kündigung ist bei uns nicht eingegangen. Ihr Vertrag hat sich deshalb um zwölf Monate verlängert.", "unclear"},
            {"Ihre Kündigung können wir leider nicht akzeptieren, da die Mindestlaufzeit noch bis zum 30.11.2027 läuft.", "unclear"},
            {"Ihre Kündigung haben wir erhalten. Leider ist sie nicht fristgerecht bei uns eingegangen.", "unclear"},
            {"Ihre Kündigung per WhatsApp haben wir erhalten. Eine Kündigung ist bei uns nur mit Unterschrift gültig.", "unclear"},
            {"Wir bestätigen den Eingang Ihrer Kündigung. Der Vertrag endet am 31.03.2027.", "notice_ok"},
            // money sent by mistake, invoices with a free part, a credit note
            {"Der Betrag von 200 Euro wurde Ihnen versehentlich gutgeschrieben. Bitte überweisen Sie ihn zurück.", "repay"},
            {"Rechnung. Wir berechnen Ihnen 98,00 Euro. Für die Anfahrt entstehen Ihnen keine Kosten.", "invoice"},
            {"Rechnung. Bitte überweisen Sie nicht mehr auf das alte Konto. Offen sind 40 Euro.", "invoice"},
            {"Gutschrift zu Ihrer Rechnung 778812 über 30 Euro.", "credit"},
            // a dismissal without the word, a hearing, an order after a payment order
            {"Wir müssen das Arbeitsverhältnis leider zum nächstmöglichen Termin beenden.", "notice"},
            {"Hiermit kündige ich dein Arbeitsverhältnis zum 15.03.2027.", "notice"},
            {"Anhörung zur möglichen Aufhebung. Es ist beabsichtigt, die Bewilligung aufzuheben.", "hearing"},
            {"Vollstreckungsbescheid auf der Grundlage des Mahnbescheids vom 03.01.2027", "enforcement"},
            // the other kinds: called off or not, asked for or only named, threatened or real
            {"Der Kurs am 10.03.2027 um 9 Uhr fällt aus.", "called_off"}, {"Der Kurs am 10.03.2027 um 9 Uhr fällt nicht aus.", "appointment"},
            {"Bitte sagen Sie den Termin rechtzeitig ab, wenn Sie nicht kommen können.", "appointment"},
            {"Am 15.03.2027 schicken wir Ihnen ein Merkblatt, wie die Unterlagen einzureichen sind.", ""}, {"Die Unterlagen sind bis zum 15.03.2027 einzureichen.", "documents"},
            {"Dann übernehme ich den Teil über die Kosten.", ""}, {"Wir übernehmen die Kosten für den Kurs.", "granted"},
            {"Sonst kommt der Gerichtsvollzieher.", "warning"}, {"Aufgrund der Mieterhöhung ändern sich Ihre Leistungen.", ""},
            {"Sie können den Vertrag jederzeit kündigen.", ""}, {"Hiermit kündigen wir den Mietvertrag zum 31.05.2027.", "notice"},
            {"Bundesamt für Migration und Flüchtlinge. Ladung zur persönlichen Anhörung am 02.03.2027 um 8 Uhr.", "interview"},
    };

    static void yesOrNo() {
        for (String[] x : SAID) {
            Set<String> got = kinds(l.analyze(x[0], TODAY));
            got.remove("decision");
            eq(new TreeSet<>(x[1].isEmpty() ? Arrays.asList() : Arrays.asList(x[1].split(" "))), got, "says: " + x[0]);
        }
        for (String x : NO_YES) {
            Set<String> got = kinds(l.analyze(x, TODAY));
            ok(!got.contains("granted") && !got.contains("partly"), "grants nothing: " + x + " got " + got);
        }
        for (String x : YES) ok(kinds(l.analyze(x, TODAY)).contains("granted"), "good news: " + x);
        // whatever stands around it, a grant with a negation of its own is never good news
        for (String grant : new String[]{"bewilligt", "genehmigt", "gewährt"})
            for (String no : new String[]{"nicht", "leider nicht", "daher nicht", "auch nach erneuter Prüfung nicht", "aus diesem Grund leider nicht"})
                for (String f : new String[]{"Ihr Antrag wird %s %s.", "Ihr Antrag vom 03.01.2027 auf Wohngeld wurde %s %s.", "Ihr Antrag kann %s %s werden.",
                        "Wir teilen Ihnen mit, dass Ihr Antrag %s %s wird.", "Da Unterlagen fehlen, kann Ihr Antrag %s %s werden.", "Der Antrag konnte %s\n%s werden, weil Ihr Einkommen zu hoch ist."}) {
                    Set<String> got = kinds(l.analyze(String.format(f, no, grant), TODAY));
                    ok(got.contains("refused") && !got.contains("granted") && !got.contains("partly"), "refused: " + String.format(f, no, grant) + " " + got);
                }
    }

    /** One sentence each: the deadlines and appointments in it ("?": a sentence to read again). */
    static final String[][] WHEN = {
            // the time to object stands beside every other day
            {"Bitte zahlen Sie spätestens am 18.03.2027 368,00 Euro. Die Frist für die Einlegung eines Einspruchs beträgt einen Monat.", "D 18.03.2027; P Frist für die Einlegung eines Einspruchs beträgt einen Monat"},
            {"Bitte zahlen Sie bis 15.03.2027. Die Widerspruchsfrist beträgt einen Monat.", "D 15.03.2027; P Widerspruchsfrist beträgt einen Monat"},
            {"Bitte zahlen Sie bis 15.03.2027. Der Einspruch ist möglich. Die Frist für die Einlegung beträgt einen Monat.", "D 15.03.2027; P Frist für die Einlegung beträgt einen Monat; ?"},
            {"Widerspruch: 1 Monat ab Bekanntgabe", "P Widerspruch: 1 Monat ab Bekanntgabe"},
            {"Wir setzen Ihnen eine letzte Frist von weiteren zehn Tagen.", "P Frist von weiteren zehn Tagen"},
            // what the camera misreads
            {"Bitte antworten Sie bis zum 15.O3.2027.", "D 15.03.2027"}, {"Bitte antworten Sie bis zum O8.03.2027.", "D 08.03.2027"},
            {"Bitte antworten Sie bis zum l5.03.2027.", "D 15.03.2027"}, {"Bitte antworten Sie bis zum 15,03,2027.", "D 15.03.2027"},
            {"Bitte antworten Sie biszum 15.03.2027.", "D 15.03.2027"}, {"Bitte antworten Sie bis zum 15-03-2027.", "?"},
            {"Bitte antworten Sie bis zum 05.04.2027. Die Belege brauchen wir bis zum 15 .03.2027.", "D 05.04.2027; ?"},
            // days in words, and one that this year does not have
            {"Bitte antworten Sie bis zum fünfzehnten März.", "?"}, {"Bitte überweisen Sie die Miete bis zum 3. Werktag eines Monats.", "?"},
            {"Bitte reichen Sie die Unterlagen in der 12. Kalenderwoche ein.", "?"}, {"Bitte antworten Sie noch vor Ostern.", "?"},
            {"Bitte antworten Sie bis zum 29.02.", "?"},
            {"Der letzte Tag für Ihre Antwort ist der 15.03.2027.", "D 15.03.2027"}, {"Ihr Widerspruch muss uns am 15.03.2027 erreicht haben.", "D 15.03.2027"},
            {"Bitte räumen Sie die Wohnung zum 15.03.2027.", "D 15.03.2027"}, {"Stichtag ist der 15.03.2027.", "D 15.03.2027"},
            {"Bitte zahlen Sie bis zum 15.03. und 15.04. jeweils 50 Euro.", "D 15.03.2027; D 15.04.2027"},
            // nobody has to act in these
            {"Ihre Unterlagen werden nach Ablauf von sechs Monaten gelöscht.", ""}, {"Der Vertrag verlängert sich nach Ablauf von zwei Jahren.", ""},
            // the day that no longer counts, and a day that is over
            {"Das Gespräch findet nicht am 13.03.2027, sondern am 26.03.2027 um 15 Uhr statt.", "A 26.03.2027 15:00"},
            {"Köln, 03.02.2027\nWir konnten Sie am 01.02.2027 um 11 Uhr nicht antreffen.", ""},
            {"Bitte antworten Sie bis zum 15.03.", "D 15.03.2027"},
            {"Bitte antworten Sie bis zum 15. März.", "D 15.03.2027"},
            {"Bitte antworten Sie bis zum 15.3.", "D 15.03.2027"},
            {"Bitte zahlen Sie bis zum 15.03 auf unser Konto.", "D 15.03.2027"},
            {"Bitte antworten Sie bis spätestens Freitag, den 12.03.", "D 12.03.2027"},
            {"Bitte antworten Sie bis spätestens Freitag, den 12. März 2027.", "D 12.03.2027"},
            {"Frist: 15.03.", "D 15.03.2027"},
            {"Bitte zahlen Sie bis Ende Januar.", "D 31.01.2027"},
            {"Zahlbar innerhalb 14 Tagen ohne Abzug.", "P innerhalb 14 Tagen ohne Abzug"},
            {"Bitte melden Sie sich binnen einer Frist von zwei Wochen.", "P binnen einer Frist von zwei Wochen"},
            {"Sie haben 14 Tage Zeit, um zu antworten.", "P 14 Tage Zeit, um zu antworten"},
            {"Bitte antworten Sie in den nächsten zehn Tagen.", "P in den nächsten zehn Tagen"},
            {"Die Frist beträgt einen Monat.", "P Frist beträgt einen Monat"},
            {"Gegen diesen Bescheid können Sie innerhalb von 4 Wochen nach Zugang Widerspruch einlegen.", "P innerhalb von 4 Wochen nach Zugang Widerspruch einlegen"},
            {"Bitte zahlen Sie innerhalb von fünf Werktagen.", "P innerhalb von fünf Werktagen"},
            {"Bitte zahlen Sie innerhalb der nächsten 14 Tage.", "P innerhalb der nächsten 14 Tage"},
            {"Bitte zahlen Sie innerhalb eines (1) Monats.", "P innerhalb eines (1) Monats"},
            {"Bitte geben Sie das Formular vor dem 20.03.2027 ab.", "D 20.03.2027"},
            {"Einsendeschluss ist der 31.03.2027.", "D 31.03.2027"},
            {"Anmeldeschluss: 31.03.", "D 31.03.2027"},
            {"Letzter Tag der Anmeldung ist der 31.03.2027.", "D 31.03.2027"},
            {"Bitte reichen Sie die Belege nicht später als 20.03.2027 ein.", "D 20.03.2027"},
            {"Bitte teilen Sie uns bis Mittwoch mit, ob Sie kommen.", "?"},
            {"Bitte zahlen Sie bis Monatsende.", "?"},
            {"Bitte zahlen Sie sofort.", "?"},
            {"Der Betrag ist sofort fällig.", "?"},
            {"Bitte antworten Sie bis zum 15.03.2027, 12 Uhr.", "D 15.03.2027 12:00"},
            {"Bitte zahlen Sie die erste Rate bis zum 01.03. und die zweite bis zum 01.04.", "D 01.03.2027; D 01.04.2027"},
            {"Bitte legen Sie die Unterlagen in der Zeit vom 01.03. bis 15.03. vor.", "D 15.03.2027"},
            {"Der Betrag ist zum 01.03. fällig.", "D 01.03.2027"},
            {"Spätestens am 08.03. muss der Betrag eingegangen sein.", "D 08.03.2027"},
            {"Wir erwarten Ihre Antwort bis zum 15.03.27.", "D 15.03.2027"},
            {"Reichen Sie die Unterlagen bis zum 05.01. nach.", "D 05.01.2027"},
            {"Sie sind am 05.04.1990 geboren.", ""},
            {"Ihr Schreiben vom 03.01. haben wir erhalten.", ""},
            {"Die Praxis ist vom 01.03. bis 12.03. geschlossen.", ""},
            {"Ihr Vertrag endet am 31.01.2027.", ""},
            {"Das Verfahren ruht bis zum 01.02.2027.", ""},
            {"Die Kündigungsfrist beträgt drei Monate zum Monatsende.", ""},
            {"Wir bearbeiten Ihren Antrag innerhalb von vier Wochen.", ""},
            {"Die Sprechzeiten sind Montag bis Freitag von 8 bis 12 Uhr.", ""},
            {"Sie können bis zu 500 Euro bekommen.", ""},
            {"Die Straße ist bis Ende März gesperrt.", ""},
            {"Wir wünschen Ihnen bis dahin alles Gute.", ""},
            {"Die Miete beträgt ab dem 01.04. 640 Euro.", ""},
            {"Der Bus fährt von Montag bis Mittwoch nicht.", ""},
            {"Paragraf 7 Abs. 2.1. und Nr. 3.4. gelten.", ""},
            {"Version 2.10. vom Januar", ""},
            {"Die Wohnung hat 2.5. Zimmer", ""},
            {"Die Leistungen wurden bis Ende Januar gezahlt.", ""},
            {"Bis heute ist keine Zahlung eingegangen.", ""},
            {"Unser Büro ist bis auf Weiteres geschlossen.", ""},
            {"Das Angebot gilt nur, solange der Vorrat reicht.", ""},
            {"Am 24. Dezember ist unser Büro geschlossen.", ""},
            {"Die Garantie beträgt zwei Jahre.", ""},
    };

    static void when() {
        for (String[] x : WHEN) {
            List<String> got = new ArrayList<>();
            for (String g : times(l.analyze(x[0], TODAY))) got.add(g.startsWith("? ") ? "?" : g);
            eq(x[1], String.join("; ", got), "when: " + x[0]);
        }
        // (the period only, not what follows it)
        eq("drei Wochen Zeit", l.analyze("Sie haben noch drei Wochen Zeit, und ich helfe Ihnen.", TODAY).times.get(0).text, "up to the comma");
    }

    /** Lines broken by the scanner are joined; headings, lists and addresses are not. */
    static void lines() {
        eq("Ihr Antrag kann nicht bewilligt werden.", LetterTimes.unwrap("Ihr Antrag kann nicht\nbewilligt werden."), "a sentence over two lines");
        eq("Bitte zahlen Sie bis zum 15.03.2027.", LetterTimes.unwrap("Bitte zahlen Sie bis zum\n15.03.2027."), "a date on the next line");
        eq("Der Antrag wird bewilligt.", LetterTimes.unwrap("Der Antrag wird bewil-\nligt."), "a word over two lines");
        eq("Die Miet- und Nebenkosten", LetterTimes.unwrap("Die Miet-\nund Nebenkosten"), "a hyphen that stays");
        for (String s : new String[]{"Jobcenter Köln\nBewilligungsbescheid\nSehr geehrte Frau Ali,\nwir haben geprüft.", "Unterlagen:\n- Mietvertrag\n- Kündigung", "Lindenstraße 4\n50667 Köln\nDatum: 03.02.2027"})
            eq(s, LetterTimes.unwrap(s), "lines of their own stay");
    }

    /** A date without its year: the next such day after the letter, the last one for what is past, and the screen can say so. */
    static void years() {
        String[][] y = {{"Köln, 20.12.2026\nBitte zahlen Sie bis zum 05.01.", "05.01.2027"}, {"Köln, 03.02.2027\nIhr Schreiben vom 20.12. haben wir erhalten.", "20.12.2026"},
                {"Köln, 03.02.2024\nBitte zahlen Sie bis zum 15.03.", "15.03.2024"}, {"Der Kurs ist vom 28.12. bis 08.01.2027.", "28.12.2026"},
                {"Der Kurs ist vom 01.03.2027 bis 15.04.", "15.04.2027"}, {"Bitte kommen Sie am Montag, 15.02.", "15.02.2027"}};
        for (String[] x : y) {
            boolean found = false;
            for (Letters.Date d : l.analyze(x[0], TODAY).dates) {
                int[] z = Letters.ymd(d.date);
                if (day(LocalDate.of(z[0], z[1], z[2])).equals(x[1])) {
                    found = true;
                    ok(d.yearAdded, "the year is the app's: " + x[0]);
                    ok(!d.context.contains(x[1]), "the letter's own words are shown: " + d.context);
                }
            }
            ok(found, "year: " + x[0] + " -> " + x[1]);
        }
        ok(!l.analyze("Bitte zahlen Sie bis zum 15.03.2027.", TODAY).dates.get(0).yearAdded, "a year in the letter is the letter's");
        // a day the app has read against the scan says so; the day a period is counted from is named
        eq("15.O3.2027", l.analyze("Bitte zahlen Sie bis zum 15.O3.2027.", TODAY).dates.get(0).misread, "what the scan shows");
        ok(l.analyze("Bitte zahlen Sie bis zum 15.03.2027.", TODAY).dates.get(0).misread.isEmpty(), "a clean date");
        eq(LocalDate.of(2027, 2, 3), l.analyze("Köln, 03.02.2027\nBitte antworten Sie innerhalb von zwei Wochen.", TODAY).times.get(0).base, "counted from the letter's date");
        // "unclear" shows the sentence it is about
        eq(Arrays.asList("Gern hätten wir Ihnen die Kur bewilligt."), l.analyze("Köln, 03.02.2027\nGern hätten wir Ihnen die Kur bewilligt. Rufen Sie uns an.", TODAY).doubt, "the sentence to read slowly");
        ok(l.analyze("Ihr Antrag vom 03.01.2027 wird bewilligt.", TODAY).doubt.isEmpty(), "no doubt");
    }
}
