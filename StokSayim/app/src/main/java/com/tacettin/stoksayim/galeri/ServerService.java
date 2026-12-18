package com.tacettin.stoksayim.galeri;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import com.tacettin.stoksayim.R;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tablette arka planda çalışan paylaşım sunucusu (ön plan servisi, bildirimle). */
public class ServerService extends Service {
    public static final int PORT = 8766;
    static final String NSD_TYPE = "_stokgaleri._tcp";
    static volatile boolean running;

    private ServerSocket server;
    private ExecutorService pool;
    private NsdManager nsd;
    private NsdManager.RegistrationListener reg;
    private WifiManager.WifiLock wifiLock;
    private PowerManager.WakeLock wakeLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            // specialUse: Android 15'teki dataSync 6 saat sınırına takılmasın
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(1, n);
        }
        if (!running) startServer();
        return START_STICKY;
    }

    private Notification buildNotification() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            // En düşük önem: ses yok, durum çubuğunda simge yok, listede en altta katlanmış durur.
            NotificationChannel ch = new NotificationChannel("sessiz", "Stok Sayım",
                    NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.deleteNotificationChannel("srv");
            nm.createNotificationChannel(ch);
            b = new Notification.Builder(this, "sessiz");
        } else {
            b = new Notification.Builder(this);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, com.tacettin.stoksayim.MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        List<String> ips = localIps();
        String addr = ips.isEmpty() ? "Wi-Fi bağlı değil" : ips.get(0) + ":" + PORT;
        return b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Stok Sayım çalışıyor")
                .setContentText(addr)
                .setContentIntent(pi)
                .setOngoing(true)
                .setPriority(Notification.PRIORITY_MIN)
                .setShowWhen(false)
                .build();
    }

    private void startServer() {
        try {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(PORT));
        } catch (IOException e) {
            running = false;
            stopSelf();
            return;
        }
        running = true;
        pool = Executors.newFixedThreadPool(8);
        final ServerSocket ss = server;
        Thread t = new Thread(() -> {
            while (running) {
                try {
                    Socket s = ss.accept();
                    pool.execute(() -> new HttpHandler(getApplicationContext()).handle(s));
                } catch (Exception e) {
                    if (!running || ss.isClosed()) break;
                }
            }
        }, "stokgaleri-accept");
        t.start();

        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "galeri:wifi");
            wifiLock.acquire();
        }
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "galeri:cpu");
            wakeLock.acquire();
        }
        registerNsd();
    }

    private void registerNsd() {
        try {
            NsdServiceInfo info = new NsdServiceInfo();
            info.setServiceName("StokSayim-" + Build.MODEL);
            info.setServiceType(NSD_TYPE);
            info.setPort(PORT);
            nsd = (NsdManager) getSystemService(Context.NSD_SERVICE);
            reg = new NsdManager.RegistrationListener() {
                @Override public void onRegistrationFailed(NsdServiceInfo s, int e) { }
                @Override public void onUnregistrationFailed(NsdServiceInfo s, int e) { }
                @Override public void onServiceRegistered(NsdServiceInfo s) { }
                @Override public void onServiceUnregistered(NsdServiceInfo s) { }
            };
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, reg);
        } catch (Exception ignored) {
            reg = null;
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        if (pool != null) pool.shutdownNow();
        if (nsd != null && reg != null) {
            try { nsd.unregisterService(reg); } catch (Exception ignored) { }
        }
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    static List<String> localIps() {
        List<String> r = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) r.add(a.getHostAddress());
                }
            }
        } catch (Exception ignored) {
        }
        return r;
    }
}
