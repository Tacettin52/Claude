package com.tacettin.stoksayim.galeri;

import android.app.Activity;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/** Telefon tarafı: aynı ağdaki tableti bul ve doğrudan bağlan (onay gerekmez). */
public class ConnectActivity extends Activity {
    private EditText hostIn;
    private LinearLayout found;
    private TextView status;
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
        found.addView(Ui.text(this, "(aranıyor…)"));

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

    private void addFound(String name, String addr) {
        if (addr == null || addr.indexOf(':') != addr.lastIndexOf(':') || !seen.add(addr)) return; // IPv6'yı atla
        if (seen.size() == 1) found.removeAllViews();
        Button btn = Ui.button(this, name + "   (" + addr + ")");
        btn.setOnClickListener(v -> {
            hostIn.setText(addr);
            connect();
        });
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

    private void ui(int my, String msg) {
        runOnUiThread(() -> {
            if (my == attempt) status.setText(msg);
        });
    }
}
