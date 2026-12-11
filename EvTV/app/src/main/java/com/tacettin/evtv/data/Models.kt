package com.tacettin.evtv.data

import kotlinx.serialization.Serializable

/** Kanal listesinin indirildigi adres. filtreGrup doluysa sadece o grup alinir (ornek: "Turkey"). */
@Serializable
data class Kaynak(
    val ad: String,
    val url: String,
    val filtreGrup: String? = null,
    val aktif: Boolean = true,
)

/** Bir kanalin tek bir yayin adresi. Ayni kanalin birden fazla adresi olabilir. */
@Serializable
data class Yayin(
    val url: String,
    val kaynak: String,
    val userAgent: String? = null,
    val referer: String? = null,
)

@Serializable
data class Kanal(
    val anahtar: String,
    val ad: String,
    val logo: String? = null,
    val kategori: String = "Diğer",
    val sira: Int = Int.MAX_VALUE,
    val yayinlar: List<Yayin>,
)

@Serializable
data class Onbellek(
    val kanallar: List<Kanal> = emptyList(),
    /** yayin url -> son kontrolde calisiyor muydu */
    val saglik: Map<String, Boolean> = emptyMap(),
    val guncellemeZamani: Long = 0L,
    val kontrolZamani: Long = 0L,
    val kameralar: List<Kamera> = emptyList(),
    /** kamera url -> sayfa aciliyor mu */
    val kameraSaglik: Map<String, Boolean> = emptyMap(),
)

/** Sehir kamerasi: resmi sayfasi uygulama icinde acilir (tip="web") ya da dogrudan yayin (tip="hls"). */
@Serializable
data class Kamera(
    val ad: String,
    val sehir: String,
    val ulke: String,
    val url: String,
    val tip: String = "web",
)

/** Kamera listesi GitHub'daki dosyadan cekilir; APK yeniden kurulmadan guncellenebilir. */
const val KAMERA_LISTESI_URL =
    "https://raw.githubusercontent.com/Tacettin52/Claude/evtv/EvTV/kameralar.json"

val VARSAYILAN_KAYNAKLAR = listOf(
    Kaynak("iptv-org Türkiye", "https://iptv-org.github.io/iptv/countries/tr.m3u"),
    Kaynak("iptv-org Türkçe", "https://iptv-org.github.io/iptv/languages/tur.m3u"),
    Kaynak(
        "Free-TV",
        "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
        filtreGrup = "Turkey",
    ),
)
