package io.github.samaliyan.trilingo;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Sends each sentence of a set (tools/check/sentences.txt) to LanguageTool, as the app does, and keeps its
 * answers (one JSON line per sentence: lang, sentence, answer), so that the app's own rules can be measured
 * against them offline (CheckEval). About one request every 3.5 seconds (the free service allows 20 a minute).
 * Run on GitHub Actions only: java LtFetch sentences.txt out.jsonl
 */
public final class LtFetch {
    public static void main(String[] a) throws Exception {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(a[0]), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new OutputStreamWriter(new FileOutputStream(a[1]), StandardCharsets.UTF_8))) {
            String line;
            int n = 0;
            while ((line = in.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] f = line.split("\t", -1);
                Lang lang = Lang.of(f[0]);
                String body = null;
                for (int t = 0; t < 4 && body == null; t++) {
                    if (n++ > 0) Thread.sleep(t == 0 ? 3500 : 30000);
                    body = post(Exercises.checkUrl(), Exercises.checkBody(f[1], lang));
                }
                out.println("{\"lang\":" + q(f[0]) + ",\"sentence\":" + q(f[1]) + ",\"answer\":" + (body == null ? "null" : body.trim()) + "}");
                out.flush();
                System.out.println((body == null ? "NO ANSWER " : "ok ") + f[1]);
            }
        }
    }

    static String post(String url, String form) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            try (OutputStream o = c.getOutputStream()) {
                o.write(form.getBytes(StandardCharsets.UTF_8));
            }
            if (c.getResponseCode() != 200) {
                System.out.println("HTTP " + c.getResponseCode());
                return null;
            }
            try (InputStream i = c.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int k;
                while ((k = i.read(buf)) > 0) b.write(buf, 0, k);
                return b.toString("UTF-8");
            }
        } catch (Exception e) {
            System.out.println("error " + e);
            return null;
        }
    }

    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            if (ch == '"' || ch == '\\') b.append('\\').append(ch);
            else if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }
}
