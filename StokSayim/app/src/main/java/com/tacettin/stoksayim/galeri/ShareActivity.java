package com.tacettin.stoksayim.galeri;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Tablet tarafı. Açılınca bir kez dosya izni ister ve paylaşımı kendiliğinden başlatır;
 * sonrasında telefon her zaman doğrudan bağlanabilir (onay sorulmaz).
 */
public class ShareActivity extends Activity {
    private TextView status;
    private Button toggle, battery;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout l = Ui.column(this);
        l.addView(Ui.title(this, "Bu cihazın galerisini paylaş"));
        status = Ui.text(this, "");
        l.addView(status);

        toggle = Ui.button(this, "");
        toggle.setOnClickListener(v -> onToggle());
        l.addView(toggle);

        battery = Ui.button(this, "Pil kısıtlamasını kaldır (önerilir)");
        battery.setOnClickListener(v -> askBattery());
        l.addView(battery);

        l.addView(Ui.text(this, "\nPaylaşım açıkken aynı Wi-Fi'deki diğer telefon/tablette Stok Sayım → Galeri → "
                + "\"Başka cihazın galerisi\" deyip bu cihazı seçmesi yeterli.\n\n"
                + "Paylaşım, siz durdurana kadar arka planda açık kalır (bildirimde görünür). "
                + "İşiniz bitince durdurmanız önerilir; aynı Wi-Fi'de Stok Sayım kurulu herkes galeriyi görebilir."));
        setContentView(Ui.scroll(this, l));

        // Kullanıcı kendisi durdurmadıysa: izinleri iste ve paylaşımı otomatik başlat.
        if (!ServerService.running && !Prefs.get(this).getBoolean("user_stopped", false)) {
            if (hasMediaPerms()) startServer();
            else requestPermissions(perms(), 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean on = ServerService.running;
        if (on) {
            List<String> ips = ServerService.localIps();
            String addr = ips.isEmpty() ? "(Wi-Fi bağlı değil)" : ips.get(0);
            status.setText("Durum: AÇIK ✓\nAdres: " + addr);
        } else {
            status.setText("Durum: KAPALI");
        }
        toggle.setText(on ? "Paylaşımı durdur" : "Paylaşımı başlat");
        battery.setVisibility(ignoringBattery() ? View.GONE : View.VISIBLE);
    }

    private boolean ignoringBattery() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void askBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Ui.toast(this, "Ayarlar açılamadı");
        }
    }

    private void onToggle() {
        if (ServerService.running) {
            Prefs.get(this).edit().putBoolean("autostart", false).putBoolean("user_stopped", true).apply();
            stopService(new Intent(this, ServerService.class));
            status.postDelayed(this::refresh, 300);
            return;
        }
        if (!hasMediaPerms()) {
            requestPermissions(perms(), 1);
            return;
        }
        startServer();
    }

    private void startServer() {
        Prefs.get(this).edit().putBoolean("autostart", true).putBoolean("user_stopped", false).apply();
        Intent i = new Intent(this, ServerService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        status.postDelayed(this::refresh, 800);
        // İlk kurulumda pil kısıtlamasını da bir kez sor; yoksa Android paylaşımı kapatabilir.
        if (!ignoringBattery() && !Prefs.get(this).getBoolean("battery_asked", false)) {
            Prefs.get(this).edit().putBoolean("battery_asked", true).apply();
            askBattery();
        }
    }

    private String[] perms() {
        if (Build.VERSION.SDK_INT >= 33) {
            return new String[]{Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS};
        }
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private boolean hasMediaPerms() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (hasMediaPerms()) {
            startServer();
        } else {
            Ui.toast(this, "Fotoğraf ve video izni gerekli. İzin sorulduğunda \"Tümüne izin ver\" seçin.");
            refresh();
        }
    }
}
