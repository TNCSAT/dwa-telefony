package pl.dwatelefony;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private Store s;
    private LinearLayout root;
    private TextView status;

    private final Runnable tick = new Runnable() {
        @Override public void run() { showStatus(); h.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        s = new Store(this);
        Notes.channels(this);
        ScrollView sv = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        root.setPadding(p, p, p, p);
        sv.addView(root);
        setContentView(sv);
        build();
    }

    @Override protected void onResume() { super.onResume(); ListenService.sync(this); h.post(tick); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    private void build() {
        root.removeAllViews();
        status = text("", 16);
        if (s.code().isEmpty()) buildPairing(); else buildMain();
        showStatus();
    }

    private void buildPairing() {
        head("Połącz dwa telefony");
        text("Na pierwszym telefonie utwórz kod. Na drugim wpisz ten sam kod.", 16);
        button("Utwórz kod na tym telefonie", v -> { s.pair(Crypto.newCode()); build(); });
        head("Mam już kod");
        EditText e = edit("XXXX-XXXX-…", 60);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        button("Połącz", v -> {
            String c = Crypto.normalize(e.getText().toString());
            if (c == null) { toast("Kod powinien mieć 32 znaki. Sprawdź, czy nie ma literówki."); return; }
            s.pair(c);
            build();
        });
    }

    private void buildMain() {
        head("Co robi ten telefon");
        toggle("Powiadamia drugi, gdy ktoś tu dzwoni", s.send(), on -> {
            s.p.edit().putBoolean("send", on).apply();
            if (on) askPermissions();
        });
        toggle("Pokazuje, gdy dzwoni drugi telefon", s.receive(), on -> {
            s.p.edit().putBoolean("receive", on).apply();
            if (on) askPermissions();
            ListenService.sync(this);
        });
        text("Nazwa tego telefonu", 14);
        EditText name = edit("np. Telefon A", 40);
        name.setText(s.name());
        button("Zapisz nazwę", v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) { toast("Wpisz nazwę"); return; }
            s.p.edit().putString("name", n).apply();
            toast("Zapisano");
        });

        head("Wiadomość do drugiego telefonu");
        EditText msg = edit("Treść", 500);
        button("Wyślij", v -> {
            String t = msg.getText().toString().trim();
            send(t.isEmpty() ? "Test połączenia – działa!" : t);
            msg.setText("");
        });

        head("Ustawienia");
        button("Nadaj uprawnienia", v -> askPermissions());
        button("Pozwól działać w tle", v -> battery());
        button("Pokaż kod parowania", v -> showCode());
        button("Rozłącz telefony", v -> new AlertDialog.Builder(this).setTitle("Rozłączyć?")
                .setMessage("Ten telefon przestanie wysyłać i odbierać informacje.")
                .setPositiveButton("Rozłącz", (d, w) -> {
                    s.p.edit().remove("code").putBoolean("send", false).putBoolean("receive", false).apply();
                    ListenService.sync(this);
                    build();
                }).setNegativeButton("Anuluj", null).show());
    }

    private void showCode() {
        new AlertDialog.Builder(this).setTitle("Kod parowania")
                .setMessage(s.code() + "\n\nKto zna ten kod, może odczytać wiadomości. Najbezpieczniej przepisz go ręcznie.")
                .setPositiveButton("Zamknij", null)
                .setNeutralButton("Kopiuj", (d, w) -> getSystemService(ClipboardManager.class)
                        .setPrimaryClip(ClipData.newPlainText("kod", s.code()))).show();
    }

    private void send(String t) {
        Msg m = new Msg();
        m.type = Msg.TEXT;
        m.text = t;
        Context c = getApplicationContext();
        Sender.EX.execute(() -> {
            String err = Sender.sendNow(c, m);
            h.post(() -> toast(err == null ? "Wysłano" : "Nie wysłano: " + err));
        });
    }

    private void askPermissions() {
        List<String> want = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) want.add(Manifest.permission.POST_NOTIFICATIONS);
        if (s.send()) {
            want.add(Manifest.permission.READ_PHONE_STATE);
            want.add(Manifest.permission.READ_CALL_LOG);
            want.add(Manifest.permission.READ_CONTACTS);
        }
        want.removeIf(x -> checkSelfPermission(x) == PackageManager.PERMISSION_GRANTED);
        if (want.isEmpty()) toast("Uprawnienia są nadane");
        else requestPermissions(want.toArray(new String[0]), 1);
    }

    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        super.onRequestPermissionsResult(r, p, g);
        for (int i = 0; i < g.length; i++) {
            if (g[i] == PackageManager.PERMISSION_GRANTED || shouldShowRequestPermissionRationale(p[i])) continue;
            new AlertDialog.Builder(this).setTitle("Brakuje uprawnienia")
                    .setMessage("System nie pokazał pytania. Włącz je w ustawieniach aplikacji → Uprawnienia. "
                            + "Jeśli są zablokowane, wybierz w menu ⋮ „Zezwól na ustawienia z ograniczeniami”.")
                    .setPositiveButton("Otwórz ustawienia", (d, w) -> startActivity(new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("Później", null).show();
            return;
        }
    }

    @SuppressLint("BatteryLife")
    private void battery() {
        if (getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) { toast("Już włączone"); return; }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    private void showStatus() {
        if (s.code().isEmpty()) { status.setText("Telefony niesparowane"); return; }
        StringBuilder t = new StringBuilder();
        if (s.send()) {
            t.append(checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED
                    ? "⚠ Wysyłanie: brak uprawnienia do stanu telefonu\n" : "✓ Wysyłanie włączone\n");
        }
        t.append(Store.status);
        if (!Notes.nm(this).areNotificationsEnabled()) t.append("\n⚠ Powiadomienia są zablokowane");
        if (!getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) t.append("\n⚠ Włącz „Pozwól działać w tle”");
        if (!Store.lastEvent.isEmpty()) t.append("\nOstatnio: ").append(Store.lastEvent);
        status.setText(t);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private <T extends View> T add(T v, int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(top);
        root.addView(v, l);
        return v;
    }

    private TextView text(String t, int sp) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        return add(v, 8);
    }

    private void head(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(20);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        add(v, 28);
    }

    private EditText edit(String hint, int max) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        return add(e, 4);
    }

    private void button(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        b.setMinHeight(dp(52));
        add(b, 8);
    }

    private interface OnToggle { void set(boolean on); }

    private void toggle(String t, boolean on, OnToggle l) {
        Switch w = new Switch(this);
        w.setText(t);
        w.setTextSize(16);
        w.setMinHeight(dp(52));
        w.setChecked(on);
        w.setOnCheckedChangeListener((b, v) -> l.set(v));
        add(w, 4);
    }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }
}
