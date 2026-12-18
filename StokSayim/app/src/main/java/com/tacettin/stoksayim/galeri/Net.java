package com.tacettin.stoksayim.galeri;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Telefon tarafı: tabletteki sunucuya istek atar. */
final class Net {
    private Net() {}

    static volatile String host = "";
    static volatile String key = Anahtar.STOK;

    static String base() {
        String h = host;
        return "http://" + (h.contains(":") ? h : h + ":" + ServerService.PORT);
    }

    static HttpURLConnection get(String path) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(base() + path).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(30000);
        c.setRequestProperty("X-Key", key);
        int code = c.getResponseCode();
        if (code == 403) {
            c.disconnect();
            throw new IOException("Erişim anahtarı uyuşmuyor (403)");
        }
        if (code >= 400) {
            c.disconnect();
            throw new IOException("Sunucu hatası " + code);
        }
        return c;
    }

    static String text(String path) throws IOException {
        HttpURLConnection c = get(path);
        try (InputStream in = c.getInputStream()) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    static Bitmap bitmap(String path) throws IOException {
        HttpURLConnection c = get(path);
        try (InputStream in = c.getInputStream()) {
            byte[] data = readAll(in);
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        } finally {
            c.disconnect();
        }
    }

    static String fileUrl(Item it) {
        return base() + "/file?id=" + it.id + "&t=" + it.t + "&key=" + key;
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }
}
