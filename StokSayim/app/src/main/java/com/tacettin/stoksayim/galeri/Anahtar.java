package com.tacettin.stoksayim.galeri;

import android.content.Context;

/** Galeri paylaşımı için erişim anahtarları. */
final class Anahtar {
    private Anahtar() {}

    /** Stok Sayım uygulamaları arasında kullanılan gömülü anahtar. */
    static final String STOK = "300f7131905e11b96351c0608345ab8a";

    /** Galeri Erişim uygulaması çalışan tablet için anahtar (kullanıcı bir kez girer). */
    static String galeri(Context c) {
        return Prefs.get(c).getString("galeri_key", "").trim();
    }
}
