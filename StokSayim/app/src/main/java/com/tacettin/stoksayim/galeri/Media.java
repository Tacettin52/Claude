package com.tacettin.stoksayim.galeri;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Size;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Paylaşan cihazdaki fotoğraf/video kayıtlarını MediaStore'dan okur. */
final class Media {
    private Media() {}

    private static final Uri FILES = MediaStore.Files.getContentUri("external");
    private static final String TYPE = MediaStore.Files.FileColumns.MEDIA_TYPE;
    private static final String SEL = "(" + TYPE + "=" + MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
            + " OR " + TYPE + "=" + MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO + ")";
    private static final String ORDER = MediaStore.Files.FileColumns.DATE_ADDED + " DESC";

    static Uri uri(long id, boolean video) {
        return ContentUris.withAppendedId(video
                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
    }

    /** Albümler (klasörler), en son eklenen fotoğrafı olan en üstte. */
    static JSONArray albums(Context c) throws JSONException {
        LinkedHashMap<String, String> names = new LinkedHashMap<>();
        HashMap<String, Integer> counts = new HashMap<>();
        try (Cursor cur = c.getContentResolver().query(FILES,
                new String[]{"bucket_id", "bucket_display_name"}, SEL, null, ORDER)) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    String id = cur.getString(0);
                    if (id == null) continue;
                    if (!names.containsKey(id)) {
                        String n = cur.getString(1);
                        names.put(id, n == null ? "?" : n);
                    }
                    counts.put(id, counts.getOrDefault(id, 0) + 1);
                }
            }
        }
        JSONArray arr = new JSONArray();
        for (Map.Entry<String, String> e : names.entrySet()) {
            JSONObject o = new JSONObject();
            o.put("id", e.getKey());
            o.put("name", e.getValue());
            o.put("count", counts.get(e.getKey()));
            arr.put(o);
        }
        return arr;
    }

    static JSONObject list(Context c, String bucket, int offset, int limit) throws JSONException {
        String sel = SEL;
        String[] args = null;
        if (bucket != null && !bucket.isEmpty()) {
            sel += " AND bucket_id=?";
            args = new String[]{bucket};
        }
        String[] proj = {
                MediaStore.Files.FileColumns._ID,
                TYPE,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATE_ADDED,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.MIME_TYPE
        };
        JSONObject res = new JSONObject();
        JSONArray items = new JSONArray();
        try (Cursor cur = c.getContentResolver().query(FILES, proj, sel, args, ORDER)) {
            int total = cur == null ? 0 : cur.getCount();
            res.put("total", total);
            if (cur != null && offset < total && cur.moveToPosition(offset)) {
                int n = 0;
                do {
                    JSONObject o = new JSONObject();
                    o.put("id", cur.getLong(0));
                    o.put("t", cur.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO ? "v" : "i");
                    o.put("name", cur.getString(2));
                    o.put("date", cur.getLong(3) * 1000L);
                    o.put("size", cur.getLong(4));
                    o.put("mime", cur.getString(5));
                    items.put(o);
                    n++;
                } while (n < limit && cur.moveToNext());
            }
        }
        res.put("items", items);
        return res;
    }

    static Bitmap thumbnail(Context c, long id, boolean video, int size) {
        ContentResolver cr = c.getContentResolver();
        Uri u = uri(id, video);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                return cr.loadThumbnail(u, new Size(size, size), null);
            }
            if (video) {
                return MediaStore.Video.Thumbnails.getThumbnail(cr, id,
                        MediaStore.Video.Thumbnails.MINI_KIND, null);
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = cr.openInputStream(u)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= size) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            Bitmap b;
            try (InputStream in = cr.openInputStream(u)) {
                b = BitmapFactory.decodeStream(in, null, o2);
            }
            if (b == null) return null;
            int rot = 0;
            try (InputStream in = cr.openInputStream(u)) {
                int ori = new ExifInterface(in).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (ori == ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
            } catch (Exception ignored) {
            }
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (r != b) b.recycle();
                b = r;
            }
            return b;
        } catch (Exception e) {
            return null;
        }
    }
}
