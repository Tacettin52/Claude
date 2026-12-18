package com.tacettin.stoksayim.galeri;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Rol ve paylaşım yönetimi.
 * Admin olmayan cihazlar galerisini aynı Wi-Fi'deki admin cihazına açar (arka planda, kurulumda bir kez izin).
 * Admin cihaz diğer cihazların galerisini görür/indirir; kendisi paylaşım yapmaz.
 */
public final class Paylasim {
    private Paylasim() {}

    private static final String ADMIN_HASH = "3b3c7132a79116fcecb78e872f3252b1c2dd582edaadbc67e6585f4f7333af6d";

    public static boolean admin(Context c) {
        return Prefs.get(c).getBoolean("admin", false);
    }

    /** Şifre doğruysa bu cihazı admin yapar ve paylaşımı kapatır. */
    public static boolean adminGiris(Context c, String sifre) {
        if (!ADMIN_HASH.equals(sha256("stoksayim:" + sifre.trim()))) return false;
        Prefs.get(c).edit().putBoolean("admin", true).apply();
        c.stopService(new Intent(c, ServerService.class));
        return true;
    }

    public static void adminCikis(Context c) {
        Prefs.get(c).edit().putBoolean("admin", false).apply();
        baslat(c);
    }

    public static String[] izinler() {
        if (Build.VERSION.SDK_INT >= 33) {
            return new String[]{Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO};
        }
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    public static boolean izinVar(Context c) {
        if (Build.VERSION.SDK_INT >= 33) {
            return c.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                    && c.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
        }
        return c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** Uygulama açılınca: admin uzaktan kapattıysa bile paylaşımı yeniden açar. */
    public static void ac(Context c) {
        Prefs.get(c).edit().putBoolean("durduruldu", false).apply();
        baslat(c);
    }

    /** Admin uzaktan kapattı: uygulama bir sonraki açılışına kadar paylaşım yok (yeniden başlatmada da). */
    static void uzaktanDurdur(Context c) {
        Prefs.get(c).edit().putBoolean("durduruldu", true).apply();
        c.stopService(new Intent(c, ServerService.class));
    }

    /** Admin değilse, izin verilmişse ve uzaktan kapatılmadıysa paylaşım servisini başlatır. */
    public static void baslat(Context c) {
        if (admin(c) || !izinVar(c) || ServerService.running) return;
        if (Prefs.get(c).getBoolean("durduruldu", false)) return;
        try {
            Intent i = new Intent(c, ServerService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception ignored) {
        }
    }

    private static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
