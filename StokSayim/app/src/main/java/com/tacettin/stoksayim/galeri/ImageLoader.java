package com.tacettin.stoksayim.galeri;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Küçük resimleri arka planda indirip bellekte önbelleğe alır. */
final class ImageLoader {
    private ImageLoader() {}

    private static final LruCache<String, Bitmap> cache =
            new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 8)) {
                @Override
                protected int sizeOf(String k, Bitmap b) {
                    return b.getByteCount();
                }
            };
    private static final ExecutorService exec = Executors.newFixedThreadPool(4);
    private static final Handler main = new Handler(Looper.getMainLooper());

    static void clear() {
        cache.evictAll();
    }

    static void load(ImageView iv, String path) {
        iv.setTag(path);
        Bitmap b = cache.get(path);
        if (b != null) {
            iv.setImageBitmap(b);
            return;
        }
        iv.setImageDrawable(null);
        exec.execute(() -> {
            if (!path.equals(iv.getTag())) return; // hücre başka resme geçti
            Bitmap bm;
            try {
                bm = Net.bitmap(path);
            } catch (Exception e) {
                bm = null;
            }
            if (bm == null) return;
            cache.put(path, bm);
            final Bitmap f = bm;
            main.post(() -> {
                if (path.equals(iv.getTag())) iv.setImageBitmap(f);
            });
        });
    }
}
