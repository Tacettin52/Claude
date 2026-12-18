package com.tacettin.stoksayim.galeri;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Tek bağlantıda tek istek işleyen küçük HTTP sunucusu.
 * Uç noktalar: /ping /albums /list /thumb /file — hepsi uygulamanın gömülü anahtarını ister
 * (X-Key başlığı veya ?key=); kullanıcıdan onay istenmez.
 */
final class HttpHandler {
    private final Context ctx;

    HttpHandler(Context ctx) {
        this.ctx = ctx;
    }

    void handle(Socket sock) {
        try (Socket s = sock) {
            s.setSoTimeout(60000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = new BufferedOutputStream(s.getOutputStream(), 65536);

            String req = readLine(in);
            if (req == null) return;
            Map<String, String> h = new HashMap<>();
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int c = line.indexOf(':');
                if (c > 0) h.put(line.substring(0, c).trim().toLowerCase(Locale.ROOT), line.substring(c + 1).trim());
            }
            String[] p = req.split(" ");
            if (p.length < 2) return;
            String target = p[1];
            String path = target;
            Map<String, String> q = new HashMap<>();
            int qi = target.indexOf('?');
            if (qi >= 0) {
                path = target.substring(0, qi);
                parseQuery(target.substring(qi + 1), q);
            }

            // Onay yok: sadece bu uygulamanın gömülü anahtarını taşıyan istekler kabul edilir.
            String key = h.containsKey("x-key") ? h.get("x-key") : q.get("key");
            if (!Anahtar.STOK.equals(key)) {
                send(out, 403, "text/plain; charset=utf-8", "forbidden".getBytes(StandardCharsets.UTF_8));
                out.flush();
                return;
            }

            try {
                switch (path) {
                    case "/ping": {
                        JSONObject o = new JSONObject();
                        o.put("name", Build.MANUFACTURER + " " + Build.MODEL);
                        sendJson(out, o.toString());
                        break;
                    }
                    case "/stop": {
                        // Admin bu cihazın paylaşımını uzaktan kapatıyor
                        sendJson(out, "{\"ok\":true}");
                        out.flush();
                        new android.os.Handler(android.os.Looper.getMainLooper())
                                .postDelayed(() -> Paylasim.uzaktanDurdur(ctx), 300);
                        break;
                    }
                    case "/albums":
                        sendJson(out, Media.albums(ctx).toString());
                        break;
                    case "/list":
                        sendJson(out, Media.list(ctx, q.get("bucket"),
                                intOf(q.get("offset"), 0), intOf(q.get("limit"), 100)).toString());
                        break;
                    case "/thumb":
                        thumb(out, q);
                        break;
                    case "/file":
                        file(out, q, h.get("range"));
                        break;
                    default:
                        send(out, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception e) {
                send(out, 500, "text/plain; charset=utf-8", String.valueOf(e).getBytes(StandardCharsets.UTF_8));
            }
            out.flush();
        } catch (Exception ignored) {
            // bağlantı koptu vb.
        }
    }

    private void thumb(OutputStream out, Map<String, String> q) throws IOException {
        long id = Long.parseLong(q.get("id"));
        boolean video = "v".equals(q.get("t"));
        int size = Math.max(64, Math.min(2048, intOf(q.get("s"), 256)));
        Bitmap b = Media.thumbnail(ctx, id, video, size);
        if (b == null) {
            send(out, 404, "text/plain", "no thumb".getBytes(StandardCharsets.UTF_8));
            return;
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, size > 512 ? 88 : 75, bo);
        b.recycle();
        send(out, 200, "image/jpeg", bo.toByteArray());
    }

    private void file(OutputStream out, Map<String, String> q, String range) throws IOException {
        long id = Long.parseLong(q.get("id"));
        boolean video = "v".equals(q.get("t"));
        Uri uri = Media.uri(id, video);
        ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(uri, "r");
        if (pfd == null) {
            send(out, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
            return;
        }
        try (FileInputStream fis = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            long len = pfd.getStatSize();
            String mime = ctx.getContentResolver().getType(uri);
            if (mime == null) mime = "application/octet-stream";
            long start = 0, end = len - 1;
            boolean partial = false;
            if (range != null && len > 0 && range.startsWith("bytes=")) {
                String r = range.substring(6);
                int comma = r.indexOf(',');
                if (comma >= 0) r = r.substring(0, comma);
                int dash = r.indexOf('-');
                try {
                    String a = r.substring(0, dash).trim(), z = r.substring(dash + 1).trim();
                    if (a.isEmpty()) {
                        start = Math.max(0, len - Long.parseLong(z));
                    } else {
                        start = Long.parseLong(a);
                        if (!z.isEmpty()) end = Math.min(len - 1, Long.parseLong(z));
                    }
                    partial = true;
                } catch (Exception e) {
                    start = 0;
                    end = len - 1;
                    partial = false;
                }
                if (start >= len || start > end) {
                    String hd = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + len
                            + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                    out.write(hd.getBytes(StandardCharsets.UTF_8));
                    return;
                }
            }
            StringBuilder hd = new StringBuilder();
            hd.append(partial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
            hd.append("Content-Type: ").append(mime).append("\r\n");
            hd.append("Accept-Ranges: bytes\r\n");
            if (len >= 0) {
                hd.append("Content-Length: ").append(end - start + 1).append("\r\n");
                if (partial) {
                    hd.append("Content-Range: bytes ").append(start).append('-').append(end)
                            .append('/').append(len).append("\r\n");
                }
            }
            hd.append("Connection: close\r\n\r\n");
            out.write(hd.toString().getBytes(StandardCharsets.UTF_8));
            if (start > 0) fis.getChannel().position(start);
            byte[] buf = new byte[65536];
            long remaining = len >= 0 ? end - start + 1 : Long.MAX_VALUE;
            int n;
            while (remaining > 0 && (n = fis.read(buf, 0, (int) Math.min(buf.length, remaining))) > 0) {
                out.write(buf, 0, n);
                remaining -= n;
            }
        }
    }

    private static void sendJson(OutputStream out, String json) throws IOException {
        send(out, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(OutputStream out, int code, String type, byte[] body) throws IOException {
        String status;
        switch (code) {
            case 200: status = "OK"; break;
            case 403: status = "Forbidden"; break;
            case 404: status = "Not Found"; break;
            default: status = "Error";
        }
        String hd = "HTTP/1.1 " + code + " " + status + "\r\nContent-Type: " + type
                + "\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
        out.write(hd.getBytes(StandardCharsets.UTF_8));
        out.write(body);
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) throw new IOException("line too long");
        }
        if (c == -1 && b.size() == 0) return null;
        return b.toString("UTF-8");
    }

    private static void parseQuery(String s, Map<String, String> q) {
        for (String part : s.split("&")) {
            int e = part.indexOf('=');
            try {
                if (e > 0) q.put(URLDecoder.decode(part.substring(0, e), "UTF-8"),
                        URLDecoder.decode(part.substring(e + 1), "UTF-8"));
            } catch (Exception ignored) {
            }
        }
    }

    private static int intOf(String s, int def) {
        try {
            return s == null ? def : Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
