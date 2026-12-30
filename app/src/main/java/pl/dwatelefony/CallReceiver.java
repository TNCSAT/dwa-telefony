package pl.dwatelefony;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.telephony.TelephonyManager;

/**
 * Android wysyła zmianę stanu dwa razy (z numerem i bez), w dowolnej kolejności, a przy numerze
 * zastrzeżonym dwa razy bez numeru. Dlatego przy braku numeru czekamy chwilę na drugą wersję.
 */
public class CallReceiver extends BroadcastReceiver {
    private static final Object LOCK = new Object();
    private static final int WAIT_MS = 1200;

    @Override public void onReceive(Context ctx, Intent i) {
        Context c = ctx.getApplicationContext();
        Store s = new Store(c);
        String state = i.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (state == null || !TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(i.getAction())) return;
        if (!s.send() || s.code().isEmpty()) { s.p.edit().remove("state").apply(); return; }

        String extra = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
        String number = extra == null ? "" : extra;
        boolean ringing = TelephonyManager.EXTRA_STATE_RINGING.equals(state);
        boolean wait = false;
        Msg m = new Msg();
        synchronized (LOCK) {
            String prev = s.p.getString("state", "");
            boolean wasRinging = TelephonyManager.EXTRA_STATE_RINGING.equals(prev);
            SharedPreferences.Editor e = s.p.edit().putString("state", state);
            if (ringing) {
                long now = System.currentTimeMillis();
                // drugi warunek: stan „dzwoni” został z przerwanej sesji (np. restart telefonu)
                if (!wasRinging || now - s.p.getLong("callId", 0) > 180_000) {
                    e.putLong("callId", now).putBoolean("ringSent", false).putString("num", "");
                }
                if (!number.isEmpty()) e.putString("num", number);
                e.commit();
                if (s.p.getBoolean("ringSent", false)) return;
                wait = number.isEmpty() && c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
                m.type = Msg.RING;
            } else {
                e.commit();
                if (!wasRinging) return;
                m.type = TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state) ? Msg.ANSWERED : Msg.MISSED;
            }
            m.callId = s.p.getLong("callId", 0);
            m.ts = System.currentTimeMillis();
            m.number = s.p.getString("num", "");
            if (ringing && !wait) s.p.edit().putBoolean("ringSent", true).commit();
        }

        final boolean waiting = wait;
        final PendingResult done = goAsync();
        Runnable job = () -> {
            try {
                m.contact = contact(c, m.number);
                String err = Sender.sendNow(c, m);
                if (Msg.RING.equals(m.type)) {
                    if (err == null) Notes.sent(c, "Przekazano na drugi telefon", "Dzwoni: " + m.caller());
                    else Notes.sent(c, "Nie udało się powiadomić drugiego telefonu", err);
                }
            } finally { done.finish(); }
        };
        if (!waiting) { Sender.EX.execute(job); return; }
        new Thread(() -> {
            try { Thread.sleep(WAIT_MS); } catch (InterruptedException ignored) { }
            boolean go;
            synchronized (LOCK) {
                go = !s.p.getBoolean("ringSent", false) && s.p.getLong("callId", 0) == m.callId
                        && TelephonyManager.EXTRA_STATE_RINGING.equals(s.p.getString("state", ""));
                if (go) s.p.edit().putBoolean("ringSent", true).commit();
            }
            if (go) Sender.EX.execute(job); else done.finish();
        }).start();
    }

    private static String contact(Context c, String number) {
        if (number.isEmpty() || c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "";
        Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
        try (Cursor q = c.getContentResolver().query(u, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) return q.getString(0);
        } catch (RuntimeException ignored) { }
        return "";
    }
}
