package pl.dwatelefony;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

final class Net {
    interface Line { void on(String line); }

    static void post(String server, String topic, String body) throws IOException {
        IOException last = null;
        for (int i = 0; i < 2; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(server + "/" + topic).openConnection();
            try {
                c.setConnectTimeout(3500);
                c.setReadTimeout(3500);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "text/plain");
                try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
                int r = c.getResponseCode();
                if (r / 100 == 2) return;
                last = new IOException(r == 429 ? "przekroczony limit serwera (429)" : "serwer odpowiedział " + r);
                if (r / 100 == 4) break;
            } catch (IOException e) {
                last = e;
            } finally {
                c.disconnect();
            }
        }
        throw last;
    }

    /** Czyta strumień do zerwania połączenia. Serwer regularnie wysyła keepalive, stąd limit ciszy 120 s. */
    static void stream(String server, String topic, long since, AtomicReference<HttpURLConnection> ref, Line cb) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(server + "/" + topic + "/json?since=" + since).openConnection();
        ref.set(c);
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(120000);
            int r = c.getResponseCode();
            if (r != 200) throw new IOException("serwer odpowiedział " + r);
            BufferedReader b = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
            for (String l; (l = b.readLine()) != null; ) if (!l.isEmpty()) cb.on(l);
        } finally {
            ref.compareAndSet(c, null);
            c.disconnect();
        }
    }
}
