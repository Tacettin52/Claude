package com.tacettin.stoksayim

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/** Bir tablo sütunu. [baslik] dışa aktarılan Excel'deki sütun adıdır. */
data class Alan(
    val key: String,
    val baslik: String,
    val etiket: String,
    val hazir: List<String> = emptyList(),
)

const val MIKTAR_BASLIK = "13#QTY_PER_ASSEMBLY"

// Çıktıdaki sütun sırası — kağıttaki tabloyla aynı.
val ALANLAR = listOf(
    Alan("material", "2#MATERIAL", "Malzeme", listOf(
        "NİPEL", "KAPLİN", "DİRSEK", "TEE", "REDÜKSİYON", "FLANŞ", "TAPA", "KEP", "BURÇ",
        "MANŞON", "RAKOR", "BORU", "PROFİL", "SAC", "LAMA", "CİVATA", "SAPLAMA", "SOMUN",
        "PUL", "CONTA", "VANA",
    )),
    Alan("description", "11#DESCRIPTION", "Açıklama", listOf(
        "GALVANİZ", "FNPT x GALVANİZ", "MNPT x GALVANİZ", "BW x DİKİŞLİ", "BW x ÇEKME", "ÇEKME",
        "DİKİŞLİ", "FNPT", "MNPT x FNPT", "CONTA YÜZEYİ PASLI", "KAYNAKTAN KESİLMİŞ",
        "ALTIGEN BAŞLI", "SİYAH", "PASLANMAZ",
    )),
    Alan("type", "12#TYPE", "Tip"),
    Alan("thickness", "14#THICKNESS", "Et kalınlığı (mm)", listOf(
        "2", "2,8", "3", "3,2", "3,6", "3,9", "4", "4,5", "5", "6", "8", "10", "12",
    )),
    Alan("dia", "18#DIA", "Çap (DIA)", listOf(
        "1/4\"", "3/8\"", "1/2\"", "3/4\"", "1\"", "1 1/4\"", "1 1/2\"", "2\"", "2 1/2\"", "3\"",
        "4\"", "5\"", "6\"", "8\"", "10\"", "12\"", "14\"", "16\"", "18\"", "20\"", "24\"",
    )),
    Alan("standard", "21#STANDARD", "Standart", listOf(
        "ASME B16.11", "ASME B16.9", "ASME B16.5", "ASME B16.47", "ASME B36.10", "ASME B36.19",
        "EN 10253-1", "EN 10253-2", "EN 1092-1", "EN 10255", "EN 10025", "API 5L",
    )),
    Alan("grade", "25#GRADE", "Kalite (Grade)", listOf(
        "ASTM A234 WPB", "ASTM A234 WPBW", "ASTM A105", "ASTM A105N", "A182 F304L", "A182 F316L",
        "ASTM A403 WP304L", "ASTM A403 WP316L", "ASTM A106 GR.B", "ASTM A53 GR.B", "API 5L GR.B",
        "S235JR", "S275JR", "S355J2", "P265GH",
    )),
    Alan("group", "23#GROUP_CODE", "Grup kodu", listOf(
        "STD", "XS", "XXS", "SCH 10", "SCH 40", "SCH 80", "SCH 160",
    )),
    Alan("press", "20#PRESS_CLASS", "Basınç sınıfı", listOf(
        "CLASS 150", "CLASS 300", "CLASS 600", "CLASS 900", "CLASS 1500", "CLASS 2000",
        "CLASS 3000", "CLASS 6000", "PN 10", "PN 16", "PN 25", "PN 40",
    )),
    Alan("artno", "31#ART_NO_SUPP", "Art. No / Yüzey", listOf("RF", "RTJ", "FF")),
    Alan("location", "33#LOCATION", "Lokasyon", listOf("KARTEPE")),
)

// Excel'de isteğe bağlı ek sütunlar
val EK_ALANLAR = listOf(
    Alan("unit", "BIRIM", "Birim", listOf("ADET", "METRE", "KG", "BOY", "TAKIM")),
    Alan("stokKodu", "IFS_STOK_KODU", "IFS stok kodu"),
    Alan("note", "NOT", "Not"),
)
const val IFS_TANIM_BASLIK = "IFS_TANIM"

/** Malzemeye göre tip önerileri. */
val TIP_ONERI: Map<String, List<String>> = mapOf(
    "NİPEL" to listOf("NPT F", "MNPT", "NPT M", "BW"),
    "KAPLİN" to listOf("FULL", "HALF"),
    "DİRSEK" to listOf("90 LR", "45 LR", "90 SR", "180 LR"),
    "TEE" to listOf("EQUAL", "REDUCING"),
    "REDÜKSİYON" to listOf("KONSANTRİK", "EKSANTRİK"),
    "FLANŞ" to listOf("WN", "SLİP ON", "KÖR", "DÜZ", "SOCKET WELD", "LAP JOINT", "THREADED"),
    "TAPA" to listOf("KÖR", "ALTIGEN"),
    "KEP" to listOf("NPT F", "BW"),
    "BURÇ" to listOf("MNPT x FNPT"),
    "BORU" to listOf("DİKİŞSİZ", "DİKİŞLİ"),
    "PROFİL" to listOf("HEA", "HEB", "IPE", "NPU", "NPI", "KÖŞEBENT", "KUTU", "U"),
    "CİVATA" to listOf("ALTIGEN", "İMBUS"),
    "VANA" to listOf("KÜRESEL", "SÜRGÜLÜ", "GLOB", "ÇEK VALF", "KELEBEK"),
    "CONTA" to listOf("SPİRAL SARGILI", "KLINGERIT", "RTJ"),
)

/** Aynı kalem mi diye karşılaştırırken kullanılan alanlar. */
val KARSILASTIRMA = ALANLAR.map { it.key } + "unit"

data class Kalem(
    val id: String = UUID.randomUUID().toString(),
    val miktar: String,
    val alan: Map<String, String>,
    val zaman: Long = System.currentTimeMillis(),
) {
    fun d(key: String) = alan[key].orEmpty().trim()
    val birim get() = d("unit").ifEmpty { "ADET" }
    val baslik get() = listOf(d("material"), d("type"), d("dia")).filter { it.isNotEmpty() }.joinToString(" · ")
    val altBaslik
        get() = listOf(
            d("description"), d("standard"),
            d("thickness").let { if (it.isEmpty()) "" else "t=$it" },
            d("grade"), d("group"), d("press"), d("artno"),
        ).filter { it.isNotEmpty() }.joinToString(" · ")
}

data class Sayim(
    val id: String = UUID.randomUUID().toString(),
    val ad: String,
    val lokasyon: String,
    val tarih: Long = System.currentTimeMillis(),
    val kalemler: List<Kalem> = emptyList(),
)

fun sayi(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

fun bicim(d: Double): String =
    if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString()
    else String.format(Locale.US, "%.3f", d).trimEnd('0').trimEnd('.').replace('.', ',')

fun ayniKalem(a: Map<String, String>, b: Map<String, String>): Boolean =
    KARSILASTIRMA.all { k ->
        val x = a[k].orEmpty().trim().ifEmpty { if (k == "unit") "ADET" else "" }
        val y = b[k].orEmpty().trim().ifEmpty { if (k == "unit") "ADET" else "" }
        x.equals(y, ignoreCase = true)
    }

/** IFS'te stok tanımı olarak kullanılabilecek tek satırlık açıklama. */
fun ifsTanim(a: Map<String, String>): String {
    val p = mutableListOf<String>()
    fun ek(k: String) {
        val v = a[k].orEmpty().trim()
        if (v.isNotEmpty()) p += if (k == "thickness" && v.first().isDigit()) "T=$v" else v
    }
    listOf("material", "type", "dia", "description", "thickness", "group", "press", "artno", "standard", "grade")
        .forEach { ek(it) }
    return p.joinToString(" ")
}

object Depo {
    private var dosya: File? = null
    val sayimlar = mutableStateListOf<Sayim>()
    var sonLokasyon by mutableStateOf("KARTEPE")
    var admin by mutableStateOf(false)

    fun yukle(ctx: Context) {
        if (dosya != null) return
        val f = File(ctx.filesDir, "sayimlar.json")
        dosya = f
        if (!f.exists()) return
        runCatching {
            val root = JSONObject(f.readText())
            sonLokasyon = root.optString("sonLokasyon", "KARTEPE")
            val arr = root.optJSONArray("sayimlar") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ka = o.optJSONArray("kalemler") ?: JSONArray()
                val kalemler = (0 until ka.length()).map { j ->
                    val k = ka.getJSONObject(j)
                    val ao = k.optJSONObject("alan") ?: JSONObject()
                    val m = mutableMapOf<String, String>()
                    ao.keys().forEach { key -> m[key] = ao.optString(key) }
                    Kalem(k.getString("id"), k.optString("miktar"), m, k.optLong("zaman"))
                }
                sayimlar += Sayim(o.getString("id"), o.optString("ad"), o.optString("lokasyon"), o.optLong("tarih"), kalemler)
            }
        }
    }

    private fun kaydet() {
        val f = dosya ?: return
        val arr = JSONArray()
        sayimlar.forEach { s ->
            val ka = JSONArray()
            s.kalemler.forEach { k ->
                val ao = JSONObject()
                k.alan.forEach { (key, v) -> if (v.isNotBlank()) ao.put(key, v) }
                ka.put(JSONObject().put("id", k.id).put("miktar", k.miktar).put("zaman", k.zaman).put("alan", ao))
            }
            arr.put(
                JSONObject().put("id", s.id).put("ad", s.ad).put("lokasyon", s.lokasyon)
                    .put("tarih", s.tarih).put("kalemler", ka)
            )
        }
        val root = JSONObject().put("surum", 1).put("sonLokasyon", sonLokasyon).put("sayimlar", arr)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(f)) { f.writeText(root.toString()); tmp.delete() }
    }

    fun sayim(id: String) = sayimlar.firstOrNull { it.id == id }

    fun sayimEkle(ad: String, lokasyon: String): Sayim {
        val s = Sayim(ad = ad.trim(), lokasyon = lokasyon.trim())
        sayimlar.add(0, s)
        sonLokasyon = lokasyon.trim()
        kaydet()
        return s
    }

    fun sayimGuncelle(s: Sayim) {
        val i = sayimlar.indexOfFirst { it.id == s.id }
        if (i >= 0) { sayimlar[i] = s; kaydet() }
    }

    fun sayimSil(id: String) { sayimlar.removeAll { it.id == id }; kaydet() }

    fun kalemEkle(sayimId: String, k: Kalem) {
        val s = sayim(sayimId) ?: return
        sayimGuncelle(s.copy(kalemler = s.kalemler + k))
    }

    fun kalemGuncelle(sayimId: String, k: Kalem) {
        val s = sayim(sayimId) ?: return
        sayimGuncelle(s.copy(kalemler = s.kalemler.map { if (it.id == k.id) k else it }))
    }

    fun kalemSil(sayimId: String, kalemId: String) {
        val s = sayim(sayimId) ?: return
        sayimGuncelle(s.copy(kalemler = s.kalemler.filterNot { it.id == kalemId }))
    }

    /** Daha önce girilmiş değerler, en çok kullanılan önce. */
    fun ogrenilen(key: String, material: String? = null): List<String> =
        sayimlar.asSequence().flatMap { it.kalemler.asSequence() }
            .filter { material == null || it.d("material").equals(material, true) }
            .map { it.d(key) }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }.toList()
}
