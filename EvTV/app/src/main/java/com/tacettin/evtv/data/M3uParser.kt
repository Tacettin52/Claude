package com.tacettin.evtv.data

/** M3U dosyasindaki tek bir kayit (henuz birlestirilmemis). */
data class HamKayit(
    val ad: String,
    val tvgId: String?,
    val logo: String?,
    val grup: String?,
    val sira: Int?,
    val yayin: Yayin,
)

object M3uParser {

    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")

    fun parse(metin: String, kaynak: Kaynak): List<HamKayit> {
        val sonuc = mutableListOf<HamKayit>()
        var attrs: Map<String, String> = emptyMap()
        var ad: String? = null
        var ua: String? = null
        var ref: String? = null

        for (hamSatir in metin.lineSequence()) {
            val satir = hamSatir.trim()
            when {
                satir.isEmpty() -> Unit
                satir.startsWith("#EXTINF", ignoreCase = true) -> {
                    val virgul = enDisVirgul(satir)
                    val bas = if (virgul >= 0) satir.substring(0, virgul) else satir
                    attrs = attrRegex.findAll(bas).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    ad = if (virgul >= 0) satir.substring(virgul + 1).trim() else attrs["tvg-name"]
                    ua = attrs["http-user-agent"] ?: attrs["user-agent"]
                    ref = attrs["http-referrer"] ?: attrs["http-referer"]
                }
                satir.startsWith("#EXTVLCOPT", ignoreCase = true) -> {
                    val deger = satir.substringAfter(":")
                    when {
                        deger.startsWith("http-user-agent=") -> ua = deger.substringAfter("=")
                        deger.startsWith("http-referrer=") || deger.startsWith("http-referer=") ->
                            ref = deger.substringAfter("=")
                    }
                }
                satir.startsWith("#") -> Unit
                else -> {
                    val isim = ad
                    if (isim != null && (satir.startsWith("http://") || satir.startsWith("https://"))) {
                        // "url|User-Agent=..." bicimi
                        val parcalar = satir.split("|", limit = 2)
                        var u = ua
                        var r = ref
                        if (parcalar.size == 2) {
                            parcalar[1].split("&").forEach { p ->
                                val k = p.substringBefore("=").lowercase()
                                val v = p.substringAfter("=")
                                if (k == "user-agent") u = v
                                if (k == "referer" || k == "referrer") r = v
                            }
                        }
                        val grup = attrs["group-title"]
                        if (kaynak.filtreGrup == null || grup.equals(kaynak.filtreGrup, ignoreCase = true)) {
                            sonuc += HamKayit(
                                ad = isim,
                                tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() },
                                logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                                grup = grup,
                                sira = attrs["tvg-chno"]?.toIntOrNull(),
                                yayin = Yayin(parcalar[0], kaynak.ad, u, r),
                            )
                        }
                    }
                    ad = null; attrs = emptyMap(); ua = null; ref = null
                }
            }
        }
        return sonuc
    }

    /** Tirnak icinde olmayan son virgul: kanal adi ondan sonra gelir. */
    private fun enDisVirgul(s: String): Int {
        var tirnak = false
        var son = -1
        for (i in s.indices) {
            when (s[i]) {
                '"' -> tirnak = !tirnak
                ',' -> if (!tirnak) { son = i; break }
            }
        }
        return son
    }
}
