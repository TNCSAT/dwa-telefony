package pl.dwatelefony;

import android.app.*;
import android.content.Context;
import android.content.Intent;

final class Notes {
    static final int SERVICE_ID = 1, SENT_ID = 2, CALL_ID = 3;
    private static int next = 100;

    static NotificationManager nm(Context c) { return c.getSystemService(NotificationManager.class); }

    static void channels(Context c) {
        NotificationChannel calls = new NotificationChannel("calls", "Dzwoni drugi telefon", NotificationManager.IMPORTANCE_HIGH);
        calls.enableVibration(true);
        calls.setVibrationPattern(new long[]{0, 600, 300, 600, 300, 600});
        nm(c).createNotificationChannel(calls);
        nm(c).createNotificationChannel(new NotificationChannel("texts", "Wiadomości i nieodebrane", NotificationManager.IMPORTANCE_HIGH));
        nm(c).createNotificationChannel(new NotificationChannel("sent", "Przekazano na drugi telefon", NotificationManager.IMPORTANCE_LOW));
        nm(c).createNotificationChannel(new NotificationChannel("service", "Nasłuchiwanie", NotificationManager.IMPORTANCE_LOW));
    }

    static Notification.Builder base(Context c, String channel, String title, String text) {
        PendingIntent pi = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_call).setContentTitle(title)
                .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi).setAutoCancel(true);
    }

    static void sent(Context c, String title, String text) {
        nm(c).notify(SENT_ID, base(c, "sent", title, text).build());
    }

    static void incoming(Context c, Msg m) {
        long age = Math.abs(System.currentTimeMillis() - m.ts);
        switch (m.type) {
            case Msg.RING:
                if (age > 90_000) return; // to już historia; o nieodebranym przyjdzie osobna wiadomość
                nm(c).notify(CALL_ID, base(c, "calls", "Dzwoni telefon: " + m.deviceName, m.caller())
                        .setCategory(Notification.CATEGORY_CALL).setTimeoutAfter(90_000).build());
                break;
            case Msg.ANSWERED:
                nm(c).cancel(CALL_ID);
                break;
            case Msg.MISSED:
                nm(c).cancel(CALL_ID);
                post(c, m, "Nieodebrane: " + m.deviceName, m.caller());
                break;
            case Msg.TEXT:
                post(c, m, m.deviceName, m.text);
                break;
            default:
        }
    }

    private static synchronized void post(Context c, Msg m, String title, String text) {
        nm(c).notify(next++, base(c, "texts", title, text).setWhen(m.ts).setShowWhen(true).build());
    }
}
