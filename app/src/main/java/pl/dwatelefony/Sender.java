package pl.dwatelefony;

import android.content.Context;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class Sender {
    /** Jeden wątek, żeby „dzwoni” zawsze wyszło przed „odebrane”. */
    static final ExecutorService EX = Executors.newSingleThreadExecutor();

    /** Wywoływać poza głównym wątkiem. Zwraca null, gdy się udało, inaczej opis błędu. */
    static String sendNow(Context ctx, Msg m) {
        Store s = new Store(ctx);
        String code = s.code();
        if (code.isEmpty()) return "telefony nie są sparowane";
        try {
            m.nonce = Crypto.nonce();
            m.deviceId = s.deviceId();
            m.deviceName = s.name();
            if (m.ts == 0) m.ts = System.currentTimeMillis();
            Net.post(s.server(), Crypto.topic(code), Crypto.encrypt(code, m.pack()));
            return null;
        } catch (Exception e) {
            return e.getMessage() == null ? e.toString() : e.getMessage();
        }
    }
}
