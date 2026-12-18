package com.tacettin.stoksayim.galeri;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/** Telefon tarafı: aynı ağdaki tableti bul ve doğrudan bağlan (onay gerekmez). */
public class ConnectActivity extends Activity {
    private EditText hostIn;
    private LinearLayout found;
    private TextView status;
    private TextView bekleme;
    private NsdManager nsd;
    private final List<NsdManager.DiscoveryListener> discs = new ArrayList<>();
    private final ArrayDeque<NsdServiceInfo> queue = new ArrayDeque<>();
    private boolean resolving;
    private final Set<String> seen = new HashSet<>();
    /** Her yeni bağlanma denemesinde artar; eski bekleme döngüsü kendini durdurur. */
    private volatile int attempt = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = Ui.column(this);
        l.addView(Ui.title(this, "Başka cihazın galerisi"));
        l.addView(Ui.text(this, "Aynı Wi-Fi'de Stok Sayım kurulu cihazlar (dokunarak galerisini aç):"));
        found = new LinearLayout(this);
        found.setOrientation(LinearLayout.VERTICAL);
        l.addView(found);
        bekleme = Ui.text(this, "(aranıyor…)");
        found.addView(bekleme);

        l.addView(Ui.text(this, "\nYa da adresi elle yazın:"));
        hostIn = Ui.input(this, "Cihaz adresi, ör. 192.168.1.23", false);
        l.addView(hostIn);
        Button go = Ui.button(this, "Bağlan");
        go.setOnClickListener(v -> connect());
        l.addView(go);
        status = Ui.text(this, "");
        l.addView(status);

        String last = Prefs.get(this).getString("last_host", "");
        hostIn.setText(last);
        setContentView(Ui.scroll(this, l));
    }

    @Override
    protected void onResume() {
        super.onResume();
        startDiscovery();
        tara();
    }

    @Override
    protected void onPause() {
        super.onPause();
        attempt++; // bekleyen onay döngüsünü durdur
        if (nsd != null) {
            for (NsdManager.DiscoveryListener d : discs) {
                try { nsd.stopServiceDiscovery(d); } catch (Exception ignored) { }
            }
        }
        discs.clear();
    }

    private void startDiscovery() {
        nsd = (NsdManager) getSystemService(Context.NSD_SERVICE);
        for (String type : new String[]{ServerService.NSD_TYPE}) {
        NsdManager.DiscoveryListener disc = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String t, int e) { }
            @Override public void onStopDiscoveryFailed(String t, int e) { }
            @Override public void onDiscoveryStarted(String t) { }
            @Override public void onDiscoveryStopped(String t) { }
            @Override public void onServiceLost(NsdServiceInfo s) { }

            @Override
            public void onServiceFound(NsdServiceInfo s) {
                synchronized (queue) {
                    queue.add(s);
                }
                resolveNext();
            }
        };
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, disc);
            discs.add(disc);
        } catch (Exception ignored) {
        }
        }
    }

    /** NsdManager aynı anda tek çözümleme yapabildiği için sırayla çözümlüyoruz. */
    private void resolveNext() {
        NsdServiceInfo next;
        synchronized (queue) {
            if (resolving || queue.isEmpty()) return;
            resolving = true;
            next = queue.poll();
        }
        nsd.resolveService(next, new NsdManager.ResolveListener() {
            @Override
            public void onResolveFailed(NsdServiceInfo s, int e) {
                synchronized (queue) { resolving = false; }
                resolveNext();
            }

            @Override
            public void onServiceResolved(NsdServiceInfo s) {
                if (s.getHost() != null) {
                    String addr = s.getHost().getHostAddress();
                    String name = s.getServiceName().replace("StokSayim-", "");
                    int port = s.getPort() > 0 ? s.getPort() : ServerService.PORT;
                    runOnUiThread(() -> addFound(name, addr + ":" + port));
                }
                synchronized (queue) { resolving = false; }
                resolveNext();
            }
        });
    }

    /**
     * Yedek arama: mDNS duyurusu engellenen ağlarda (Huawei, şirket Wi-Fi'leri)
     * aynı alt ağdaki 254 adresi doğrudan yoklar.
     */
    private void tara() {
        final int my = attempt;
        List<String> ips = ServerService.localIps();
        if (ips.isEmpty()) {
            bekleme.setText("Bu telefon Wi-Fi'ye bağlı değil.");
            return;
        }
        String ben = ips.get(0);
        String onek = ben.substring(0, ben.lastIndexOf('.') + 1);
        bekleme.setText("(aranıyor… " + onek + "x)");
        ExecutorService havuz = Executors.newFixedThreadPool(32);
        AtomicInteger kalan = new AtomicInteger(254);
        for (int i = 1; i <= 254; i++) {
            final String ip = onek + i;
            havuz.execute(() -> {
                try {
                    if (!ip.equals(ben) && my == attempt) {
                        String ad = yokla(ip);
                        if (ad != null) runOnUiThread(() -> addFound(ad, ip + ":" + ServerService.PORT));
                    }
                } finally {
                    if (kalan.decrementAndGet() == 0) runOnUiThread(() -> {
                        if (seen.isEmpty()) bekleme.setText("Cihaz bulunamadı.\n"
                                + "• Diğer telefonda Stok Sayım bir kez açılıp fotoğraf izni verildi mi?\n"
                                + "• İki telefon aynı Wi-Fi'de mi? (misafir ağları cihazları birbirinden ayırır)\n"
                                + "• Huawei/Xiaomi gibi telefonlarda pil tasarrufu uygulamayı kapatmış olabilir: "
                                + "diğer telefonda Stok Sayım'ı bir kez açın, sonra burada geri çıkıp tekrar girin.");
                    });
                }
            });
        }
        havuz.shutdown();
    }

    private static String yokla(String ip) {
        Socket so = new Socket();
        try {
            so.connect(new InetSocketAddress(ip, ServerService.PORT), 400);
        } catch (Exception e) {
            return null;
        } finally {
            try { so.close(); } catch (Exception ignored) { }
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://" + ip + ":" + ServerService.PORT + "/ping").openConnection();
            c.setConnectTimeout(1500);
            c.setReadTimeout(3000);
            c.setRequestProperty("X-Key", Anahtar.STOK);
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream()) {
                String ad = new JSONObject(new String(Net.readAll(in), StandardCharsets.UTF_8)).optString("name");
                return ad.isEmpty() ? ip : ad;
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void addFound(String name, String addr) {
        if (addr == null || addr.indexOf(':') != addr.lastIndexOf(':') || !seen.add(addr)) return; // IPv6'yı atla
        if (seen.size() == 1) found.removeAllViews();
        Button btn = Ui.button(this, name + "   (" + addr + ")");
        btn.setOnClickListener(v -> {
            hostIn.setText(addr);
            connect();
        });
        btn.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Paylaşımı kapat")
                    .setMessage(name + " cihazının galeri paylaşımı kapatılsın mı?\n\n"
                            + "O telefonda Stok Sayım bir sonraki açılışında paylaşım yeniden başlar.")
                    .setPositiveButton("Kapat", (d, w) -> durdur(name, addr, btn))
                    .setNegativeButton("Vazgeç", null)
                    .show();
            return true;
        });
        if (seen.size() == 1) found.addView(Ui.text(this, "Dokun: galeriyi aç · Basılı tut: paylaşımı kapat"));
        found.addView(btn);
    }

    private void connect() {
        String host = hostIn.getText().toString().trim();
        if (host.isEmpty()) {
            status.setText("Cihaz adresi gerekli.");
            return;
        }
        final int my = ++attempt;
        status.setText("Bağlanıyor…");
        new Thread(() -> {
            Net.host = host.contains(":") ? host : host + ":" + ServerService.PORT;
            Net.key = Anahtar.STOK;
            String err;
            try {
                String name = new JSONObject(Net.text("/ping")).optString("name");
                Prefs.get(this).edit().putString("last_host", Net.host).apply();
                ImageLoader.clear();
                runOnUiThread(() -> {
                    if (my != attempt) return;
                    status.setText("Bağlandı: " + name);
                    startActivity(new Intent(this, GalleryActivity.class).putExtra("name", name));
                });
                return;
            } catch (Exception e) {
                err = "Bağlanamadı: " + e.getMessage();
            }
            ui(my, err + "\nKarşı cihazda Stok Sayım kurulu ve izin verilmiş mi, iki cihaz aynı Wi-Fi'de mi?");
        }).start();
    }

    private void durdur(String name, String addr, Button btn) {
        new Thread(() -> {
            HttpURLConnection c = null;
            boolean ok = false;
            try {
                c = (HttpURLConnection) new URL("http://" + addr + "/stop").openConnection();
                c.setConnectTimeout(3000);
                c.setReadTimeout(5000);
                c.setRequestProperty("X-Key", Anahtar.STOK);
                ok = c.getResponseCode() == 200;
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            final boolean basarili = ok;
            runOnUiThread(() -> {
                if (basarili) {
                    btn.setEnabled(false);
                    btn.setText(name + "   (paylaşım kapatıldı)");
                    Ui.toast(this, name + ": paylaşım kapatıldı");
                } else {
                    Ui.toast(this, name + ": kapatılamadı (cihaz yanıt vermiyor ya da eski sürüm)");
                }
            });
        }).start();
    }

    private void ui(int my, String msg) {
        runOnUiThread(() -> {
            if (my == attempt) status.setText(msg);
        });
    }
}
