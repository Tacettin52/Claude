package com.tacettin.stoksayim.galeri;

import android.content.Intent;

import org.json.JSONObject;

/** Uzak galerideki bir fotoğraf veya video. */
final class Item {
    long id;
    String t;      // "i" fotoğraf, "v" video
    String name;
    String mime;
    long date;     // ms
    long size;     // bayt

    boolean isVideo() {
        return "v".equals(t);
    }

    static Item from(JSONObject o) {
        Item it = new Item();
        it.id = o.optLong("id");
        it.t = o.optString("t", "i");
        it.name = o.optString("name", "galeri_" + it.id);
        it.mime = o.optString("mime", it.isVideo() ? "video/mp4" : "image/jpeg");
        it.date = o.optLong("date");
        it.size = o.optLong("size");
        return it;
    }

    void put(Intent i) {
        i.putExtra("id", id).putExtra("t", t).putExtra("name", name)
                .putExtra("mime", mime).putExtra("date", date).putExtra("size", size);
    }

    static Item from(Intent i) {
        Item it = new Item();
        it.id = i.getLongExtra("id", 0);
        it.t = i.getStringExtra("t");
        it.name = i.getStringExtra("name");
        it.mime = i.getStringExtra("mime");
        it.date = i.getLongExtra("date", 0);
        it.size = i.getLongExtra("size", 0);
        return it;
    }
}
