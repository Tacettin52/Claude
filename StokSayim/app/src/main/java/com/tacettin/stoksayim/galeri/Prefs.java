package com.tacettin.stoksayim.galeri;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    private Prefs() {}

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences("galeri", Context.MODE_PRIVATE);
    }
}
