package pl.dwatelefony;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.*;
import java.net.HttpURLConnection;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONException;
import org.json.JSONObject;

/** Utrzymuje jedno połączenie z serwerem i pokazuje powiadomienia. */
public class ListenService extends Service {
    private final AtomicReference<HttpURLConnection> conn = new AtomicReference<>();
    private final Object nap = new Object();
    private volatile boolean stop;
    private volatile Network net;
    private volatile String active = "";
    private Thread worker;
    private ConnectivityManager cm;
    private Store s;

    /** Włącza lub wyłącza usługę zgodnie z ustawieniami. */
    static void sync(Context c) {
        Store s = new Store(c);
        Intent i = new Intent(c, ListenService.class);
        if (s.receive() && !s.code().isEmpty()) {
            try { c.startForegroundService(i); }
            catch (RuntimeException e) { Store.status = "System nie pozwolił uruchomić odbioru – otwórz aplikację"; }
        } else {
            c.stopService(i);
            Store.status = "Odbiór wyłączony";
        }
    }

    private final ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) {
            boolean changed = net != null && !net.equals(n);
            net = n;
            if (changed) drop();
            synchronized (nap) { nap.notifyAll(); }
        }
    };

    private void drop() {
        HttpURLConnection c = conn.get();
        if (c != null) new Thread(c::disconnect).start();
    }

    @Override public void onCreate() {
        s = new Store(this);
        Notes.channels(this);
        cm = getSystemService(ConnectivityManager.class);
        cm.registerDefaultNetworkCallback(cb);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        android.app.Notification n = Notes.base(this, "service", "Dwa Telefony", "Czekam na sygnał z drugiego telefonu")
                .setOngoing(true).setAutoCancel(false).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(Notes.SERVICE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING);
        else startForeground(Notes.SERVICE_ID, n);
        if (worker == null) { worker = new Thread(this::loop, "odbior"); worker.start(); }
        else {
            if (!s.code().equals(active)) drop(); // zmieniony kod: połącz ponownie
            synchronized (nap) { nap.notifyAll(); }
        }
        return START_STICKY;
    }

    private void loop() {
        long wait = 2000;
        while (!stop) {
            final String code = s.code();
            active = code;
            final long started = SystemClock.elapsedRealtime();
            Store.status = "Łączę…";
            try {
                Net.stream(s.server(), Crypto.topic(code), s.since(), conn, line -> onLine(code, line));
                if (!stop) Store.status = "Połączenie zamknięte, wznawiam";
            } catch (Exception e) {
                if (!stop) Store.status = "Brak połączenia, ponawiam (" + e.getMessage() + ")";
            }
            if (stop) break;
            if (SystemClock.elapsedRealtime() - started > 60_000) wait = 2000;
            synchronized (nap) { try { nap.wait(wait); } catch (InterruptedException ignored) { } }
            wait = Math.min(wait * 2, 60_000);
        }
    }

    private void onLine(String code, String line) {
        if (stop) return;
        PowerManager.WakeLock w = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dt:msg");
        w.acquire(10_000);
        try {
            JSONObject j = new JSONObject(line);
            Store.status = "Połączono – odbiór działa";
            if (!"message".equals(j.optString("event"))) return;
            if (!code.equals(s.code())) return;
            Msg m = Msg.unpack(Crypto.decrypt(code, j.getString("message")));
            s.p.edit().putLong("since", j.getLong("time")).apply();
            if (m.deviceId.equals(s.deviceId())) return;
            if (Math.abs(System.currentTimeMillis() - m.ts) > 12 * 3600_000L) return;
            if (!s.firstTime(m.nonce, m.ts)) return;
            Store.lastEvent = Msg.TEXT.equals(m.type) ? m.deviceName + ": " + m.text : m.deviceName + " – " + label(m.type) + ": " + m.caller();
            Notes.incoming(this, m);
        } catch (JSONException | java.io.IOException | java.security.GeneralSecurityException | RuntimeException e) {
            // obca lub uszkodzona wiadomość: ignorujemy
        } finally {
            if (w.isHeld()) w.release();
        }
    }

    private static String label(String t) {
        return Msg.RING.equals(t) ? "dzwoni" : Msg.MISSED.equals(t) ? "nieodebrane" : "odebrane";
    }

    @Override public void onDestroy() {
        stop = true;
        cm.unregisterNetworkCallback(cb);
        drop();
        synchronized (nap) { nap.notifyAll(); }
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
