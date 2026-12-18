package com.tacettin.stoksayim.galeri;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

/** Seçilen dosyaları telefona indirir: Resimler/Galeri ve Filmler/Galeri klasörlerine. */
final class Downloader {
    private Downloader() {}

    interface Listener {
        void onProgress(String msg);

        void onDone(int ok, int fail, String lastError);
    }

    private static final ExecutorService exec = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());

    static void download(Context ctx, List<Item> list, Listener l) {
        Context app = ctx.getApplicationContext();
        exec.execute(() -> {
            int ok = 0, fail = 0;
            String err = null;
            for (int i = 0; i < list.size(); i++) {
                Item it = list.get(i);
                final String prefix = "İndiriliyor " + (i + 1) + "/" + list.size();
                main.post(() -> l.onProgress(prefix));
                try {
                    save(app, it, pct -> main.post(() -> l.onProgress(prefix + "  %" + pct)));
                    ok++;
                } catch (Exception e) {
                    fail++;
                    err = e.getMessage();
                }
            }
            final int o = ok, f = fail;
            final String le = err;
            main.post(() -> l.onDone(o, f, le));
        });
    }

    private static void save(Context c, Item it, IntConsumer progress) throws IOException {
        HttpURLConnection con = Net.get("/file?id=" + it.id + "&t=" + it.t);
        try (InputStream in = con.getInputStream()) {
            long len = con.getContentLengthLong();
            String mime = it.mime != null ? it.mime : (it.isVideo() ? "video/mp4" : "image/jpeg");
            String name = it.name != null ? it.name : "galeri_" + it.id;
            String dirName = it.isVideo() ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES;

            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver cr = c.getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, dirName + "/StokSayim");
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                if (it.date > 0) v.put(MediaStore.MediaColumns.DATE_TAKEN, it.date);
                Uri col = it.isVideo()
                        ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
                Uri out = cr.insert(col, v);
                if (out == null) throw new IOException("Kaydedilemedi");
                try (OutputStream os = cr.openOutputStream(out)) {
                    if (os == null) throw new IOException("Kaydedilemedi");
                    copy(in, os, len, progress);
                } catch (IOException e) {
                    cr.delete(out, null, null);
                    throw e;
                }
                v.clear();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(out, v, null, null);
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(dirName), "StokSayim");
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                File f = unique(dir, name);
                try (OutputStream os = new FileOutputStream(f)) {
                    copy(in, os, len, progress);
                } catch (IOException e) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                    throw e;
                }
                MediaScannerConnection.scanFile(c, new String[]{f.getAbsolutePath()}, new String[]{mime}, null);
            }
        } finally {
            con.disconnect();
        }
    }

    private static void copy(InputStream in, OutputStream os, long len, IntConsumer progress) throws IOException {
        byte[] buf = new byte[65536];
        long done = 0;
        int last = -1, n;
        while ((n = in.read(buf)) > 0) {
            os.write(buf, 0, n);
            done += n;
            if (len > 0) {
                int pct = (int) (done * 100 / len);
                if (pct != last && pct % 5 == 0) {
                    last = pct;
                    progress.accept(pct);
                }
            }
        }
        if (len > 0 && done < len) throw new IOException("Bağlantı yarıda kesildi");
    }

    private static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; ; i++) {
            f = new File(dir, base + "_" + i + ext);
            if (!f.exists()) return f;
        }
    }
}
