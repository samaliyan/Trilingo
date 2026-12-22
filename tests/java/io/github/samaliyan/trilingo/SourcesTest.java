package io.github.samaliyan.trilingo;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the app says of its sources and of where texts go is complete: every address in the code is named in the README's
 * "Privacy", and has its source, with a licence and a page, in the app.
 */
public final class SourcesTest {
    private static int checks, failures;

    static void ok(boolean c, String what) {
        checks++;
        if (!c) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    static String text(File f) throws java.io.IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        // the services in the code and the name each has in the list
        Map<String, String> names = new TreeMap<>();
        names.put("translate.googleapis.com", "Google Translate");
        names.put("api.mymemory.translated.net", "MyMemory");
        names.put(".wiktionary.org", "Wiktionary");
        names.put(".wikipedia.org", "Wikipedia");
        names.put("commons.wikimedia.org", "Wikimedia Commons");
        names.put("api.dictionaryapi.dev", "Free Dictionary API");
        names.put("api.tatoeba.org", "Tatoeba");
        names.put("api.arasaac.org", "ARASAAC");
        names.put("static.arasaac.org", "ARASAAC");
        names.put("pixabay.com", "Pixabay");
        names.put("api.unsplash.com", "Unsplash");
        names.put("api.languagetool.org", "LanguageTool");
        names.put("github.com", null);                 // the app's own releases: told under "Updates"
        names.put("api.github.com", null);

        String readme = text(new File("README.md"));
        String privacy = readme.substring(readme.indexOf("## Privacy"), readme.indexOf("## Install"));
        Set<String> listed = new HashSet<>();
        for (Sources.Source s : Sources.ALL) {
            ok(!s.what.isEmpty() && !s.name.isEmpty() && !s.licence.isEmpty(), "complete: " + s.name);
            listed.add(s.name);
            if (s.link.startsWith(Sources.ASSET)) {
                ok(text(new File("app/src/main/assets", s.link.substring(Sources.ASSET.length()))).contains("SIL"), "the licence text is in the app: " + s.link);
            } else {
                ok(s.link.startsWith("https://"), "a page: " + s.link);
            }
        }
        Pattern address = Pattern.compile("https://(\" \\+ \\w+ \\+ \")?([a-z0-9.-]*\\.[a-z]{2,})");
        Set<String> found = new HashSet<>();
        File[] files = new File("app/src/main/java/io/github/samaliyan/trilingo").listFiles((d, n) -> n.endsWith(".java") && !n.equals("Sources.java"));
        for (File f : files) {
            for (String line : text(f).split("\n")) {
                String t = line.trim();
                if (t.startsWith("*") || t.startsWith("//") || t.startsWith("/*")) continue;
                Matcher m = address.matcher(line);
                while (m.find()) {
                    String host = m.group(2);
                    found.add(host);
                    ok(names.containsKey(host), "an address without a source in the list: " + host + " (" + f.getName() + ")");
                    if (names.get(host) != null) ok(listed.contains(names.get(host)), "listed: " + names.get(host));
                    ok(privacy.contains(host), "named in the README's Privacy: " + host);
                }
            }
        }
        // and the app's own page names each service
        StringBuilder page = new StringBuilder();
        Matcher p = Pattern.compile("<string name=\"privacy_[^\"]*\">([^<]*)</string>").matcher(text(new File("app/src/main/res/values/strings.xml")));
        while (p.find()) page.append(p.group(1)).append('\n');
        for (String n : names.values()) if (n != null) ok(page.indexOf(n) >= 0, "named on the page in Settings: " + n);
        ok(page.indexOf("GitHub") >= 0, "GitHub too");
        for (String h : names.keySet()) ok(found.contains(h), "still in the code: " + h);
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
