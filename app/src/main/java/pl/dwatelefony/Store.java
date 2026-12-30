package pl.dwatelefony;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

final class Store {
    static volatile String status = "Odbiór wyłączony";
    static volatile String lastEvent = "";
    private static final long KEEP = 13 * 3600_000L;
    final SharedPreferences p;

    Store(Context c) { p = c.getApplicationContext().getSharedPreferences("dt", Context.MODE_PRIVATE); }

    String code() { return p.getString("code", ""); }
    String server() { return p.getString("server", "https://ntfy.sh"); }
    String name() { return p.getString("name", Build.MODEL == null ? "Telefon" : Build.MODEL); }
    boolean send() { return p.getBoolean("send", false); }
    boolean receive() { return p.getBoolean("receive", false); }
    long since() { return p.getLong("since", System.currentTimeMillis() / 1000); }

    synchronized String deviceId() {
        String id = p.getString("id", "");
        if (id.isEmpty()) { id = Crypto.nonce(); p.edit().putString("id", id).apply(); }
        return id;
    }

    void pair(String code) {
        p.edit().putString("code", code).putLong("since", System.currentTimeMillis() / 1000).remove("seen").apply();
    }

    /** Ochrona przed ponownym odtworzeniem tej samej wiadomości. true = nowa. */
    synchronized boolean firstTime(String nonce, long ts) {
        long now = System.currentTimeMillis();
        StringBuilder keep = new StringBuilder();
        for (String s : p.getString("seen", "").split(";")) {
            int i = s.indexOf(':');
            if (i < 0) continue;
            if (s.substring(0, i).equals(nonce)) return false;
            if (now - Long.parseLong(s.substring(i + 1)) < KEEP) keep.append(s).append(';');
        }
        p.edit().putString("seen", keep.append(nonce).append(':').append(ts).toString()).apply();
        return true;
    }
}
