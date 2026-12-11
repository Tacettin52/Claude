package com.tacettin.evtv.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class Durum(
    val onbellek: Onbellek = Onbellek(),
    val calisiyor: Boolean = false,
    val mesaj: String? = null,
    val ilerleme: Pair<Int, Int>? = null,
)

/** Listeleri indirir, birlestirir, yayinlari dener ve sonucu diske yazar. */
object Depo {

    const val VARSAYILAN_UA =
        "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private lateinit var dizin: File
    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences
    private val kilit = Mutex()

    private val _durum = MutableStateFlow(Durum())
    val durum: StateFlow<Durum> = _durum.asStateFlow()

    private val _favoriler = MutableStateFlow<Set<String>>(emptySet())
    val favoriler: StateFlow<Set<String>> = _favoriler.asStateFlow()

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val kontrolHttp: OkHttpClient by lazy {
        http.newBuilder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS).build()
    }

    fun baslat(context: Context) {
        if (::dizin.isInitialized) return
        appContext = context.applicationContext
        dizin = appContext.filesDir
        prefs = context.applicationContext.getSharedPreferences("evtv", Context.MODE_PRIVATE)
        _favoriler.value = prefs.getStringSet("favoriler", emptySet())!!.toSet()
        val dosya = File(dizin, "onbellek.json")
        if (dosya.exists()) {
            runCatching { json.decodeFromString<Onbellek>(dosya.readText()) }
                .onSuccess { ob -> _durum.update { it.copy(onbellek = ob) } }
        }
    }

    // ---------- Ayarlar ----------

    var olulerGizli: Boolean
        get() = prefs.getBoolean("oluGizle", true)
        set(v) { prefs.edit().putBoolean("oluGizle", v).apply() }

    var sonKanal: String?
        get() = prefs.getString("sonKanal", null)
        set(v) { prefs.edit().putString("sonKanal", v).apply() }

    fun kaynaklar(): List<Kaynak> {
        val s = prefs.getString("kaynaklar", null) ?: return VARSAYILAN_KAYNAKLAR
        return runCatching { json.decodeFromString<List<Kaynak>>(s) }.getOrDefault(VARSAYILAN_KAYNAKLAR)
    }

    fun kaynaklariKaydet(liste: List<Kaynak>) {
        prefs.edit().putString("kaynaklar", json.encodeToString(liste)).apply()
    }

    fun favoriDegistir(anahtar: String) {
        val yeni = _favoriler.value.toMutableSet()
        if (!yeni.add(anahtar)) yeni.remove(anahtar)
        _favoriler.value = yeni
        prefs.edit().putStringSet("favoriler", yeni).apply()
    }

    // ---------- Guncelleme ----------

    /** Listeleri indirir; kontrol=true ise tum yayinlari tek tek dener. */
    suspend fun guncelle(kontrol: Boolean = true) = kilit.withLock {
        withContext(Dispatchers.IO) {
            _durum.update { it.copy(calisiyor = true, mesaj = "Listeler indiriliyor…", ilerleme = null) }
            try {
                val kaynaklar = kaynaklar().filter { it.aktif }
                val hatali = mutableListOf<String>()
                val kayitlar = coroutineScope {
                    kaynaklar.map { k ->
                        async {
                            val metin = indir(k) ?: run {
                                synchronized(hatali) { hatali += k.ad }
                                yedektenOku(k)
                            }
                            if (metin == null) emptyList() else M3uParser.parse(metin, k)
                        }
                    }.awaitAll().flatten()
                }
                val kanallar = birlestir(kayitlar)
                var ob = _durum.value.onbellek.copy(
                    kanallar = kanallar,
                    kameralar = kameraListesi(),
                    guncellemeZamani = System.currentTimeMillis(),
                )
                kaydet(ob)
                _durum.update { it.copy(onbellek = ob) }

                if (kontrol) ob = kameralariDene(yayinlariDene(ob))
                val calisan = ob.kanallar.count { calisiyorMu(it, ob.saglik) }
                val hataMesaji = if (hatali.isEmpty()) "" else " • İndirilemeyen: ${hatali.joinToString()}"
                _durum.update {
                    it.copy(
                        calisiyor = false, ilerleme = null,
                        mesaj = "${ob.kanallar.size} kanal, $calisan çalışıyor$hataMesaji",
                    )
                }
            } catch (e: Exception) {
                _durum.update { it.copy(calisiyor = false, ilerleme = null, mesaj = "Hata: ${e.message}") }
            }
        }
    }

    private fun indir(k: Kaynak): String? = runCatching {
        val istek = Request.Builder().url(k.url).header("User-Agent", VARSAYILAN_UA).build()
        http.newCall(istek).execute().use { c ->
            if (!c.isSuccessful) return null
            val metin = c.body?.string() ?: return null
            if (!metin.contains("#EXTINF")) return null
            File(dizin, "kaynak_${ozet(k.url)}.m3u").writeText(metin)
            metin
        }
    }.getOrNull()

    /** Kaynak o an acilmazsa son basarili indirmeyi kullan. */
    private fun yedektenOku(k: Kaynak): String? =
        File(dizin, "kaynak_${ozet(k.url)}.m3u").takeIf { it.exists() }?.readText()

    private fun ozet(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(12)

    // ---------- Kameralar ----------

    private fun kameraListesi(): List<Kamera> {
        val metin = runCatching {
            val istek = Request.Builder().url(KAMERA_LISTESI_URL).header("User-Agent", VARSAYILAN_UA).build()
            http.newCall(istek).execute().use { c ->
                if (c.isSuccessful) c.body?.string()?.also { File(dizin, "kameralar.json").writeText(it) } else null
            }
        }.getOrNull()
            ?: File(dizin, "kameralar.json").takeIf { it.exists() }?.readText()
            ?: runCatching { appContext.assets.open("kameralar.json").bufferedReader().readText() }.getOrNull()
            ?: return emptyList()
        return runCatching { json.decodeFromString<List<Kamera>>(metin) }.getOrDefault(emptyList())
    }

    fun kameraCalisiyor(k: Kamera, s: Map<String, Boolean>): Boolean = s[k.url] != false

    private suspend fun kameralariDene(ob: Onbellek): Onbellek = coroutineScope {
        if (ob.kameralar.isEmpty()) return@coroutineScope ob
        _durum.update { it.copy(mesaj = "Kameralar kontrol ediliyor…", ilerleme = 0 to ob.kameralar.size) }
        val sayac = AtomicInteger(0)
        val sinir = Semaphore(8)
        val sonuc = ob.kameralar.map { k ->
            async(Dispatchers.IO) {
                val ok = sinir.withPermit {
                    if (k.tip == "hls") dene(Yayin(k.url, "kamera")) else sayfaAciliyor(k.url)
                }
                val n = sayac.incrementAndGet()
                _durum.update { it.copy(ilerleme = n to ob.kameralar.size) }
                k.url to ok
            }
        }.awaitAll().toMap()
        val yeni = ob.copy(kameraSaglik = sonuc)
        kaydet(yeni)
        _durum.update { it.copy(onbellek = yeni) }
        yeni
    }

    /** KVKK sonrasi yayini durduran belediyelerin sayfalarinda gecen ifadeler */
    private val kapaliIfadeler = listOf(
        "erişime kapatılmıştır", "erisime kapatilmistir", "canlı yayınlar durduruldu",
        "yayın duraklatıldı", "canlı yayını, 6698", "doğrultusunda durdurulmuştur",
        "geçici olarak durdurul", "yayınları durdurulmuştur",
    )

    private fun sayfaAciliyor(url: String): Boolean = runCatching {
        val istek = Request.Builder().url(url).header("User-Agent", VARSAYILAN_UA).build()
        kontrolHttp.newCall(istek).execute().use { c ->
            // Bot korumasi (403) sayfa kapali demek degil; sadece bulunamadi / sunucu hatasi sayilir
            if (c.code == 404 || c.code == 410 || c.code >= 500) return false
            if (!c.isSuccessful) return true
            val kaynak = c.body?.source() ?: return true
            kaynak.request(400_000)
            val metin = kaynak.buffer.snapshot(minOf(400_000L, kaynak.buffer.size).toInt())
                .utf8().lowercase(Locale.forLanguageTag("tr"))
            kapaliIfadeler.none { metin.contains(it) }
        }
    }.getOrDefault(false)

    // ---------- Birlestirme ----------

    private val temizleRegex = listOf(
        Regex("""\(\d{3,4}[pi]\)""", RegexOption.IGNORE_CASE),
        Regex("""\[[^]]*]"""),
        Regex("""[ⒼⓈⓎⓉ]"""),
    )

    fun gorunenAd(ham: String): String {
        var s = ham
        temizleRegex.forEach { s = s.replace(it, "") }
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private fun adAnahtari(ad: String): String {
        val tr = gorunenAd(ad).lowercase(Locale.forLanguageTag("tr"))
            .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u')
            .replace('ş', 's').replace('ö', 'o').replace('ç', 'c')
        return tr.replace(Regex("[^a-z0-9]"), "").removeSuffix("hd")
    }

    private fun idAnahtari(id: String): String = id.substringBefore("@").lowercase()

    private fun birlestir(kayitlar: List<HamKayit>): List<Kanal> {
        data class Topla(
            var ad: String, var logo: String?, var kategori: String?, var sira: Int,
            val yayinlar: LinkedHashMap<String, Yayin> = LinkedHashMap(),
        )
        val kanallar = LinkedHashMap<String, Topla>()
        val adDizini = HashMap<String, String>()   // ad anahtari -> kanal anahtari

        for (k in kayitlar) {
            val adK = adAnahtari(k.ad)
            if (adK.isEmpty()) continue
            val anahtar = k.tvgId?.let { idAnahtari(it) }?.let { id ->
                // ayni ad daha once id'siz eklendiyse onu kullan
                if (!kanallar.containsKey(id) && adDizini[adK] != null) adDizini[adK]!! else id
            } ?: adDizini[adK] ?: adK
            adDizini.putIfAbsent(adK, anahtar)

            val kat = kategoriCevir(k.grup)
            val t = kanallar.getOrPut(anahtar) {
                Topla(gorunenAd(k.ad), k.logo, kat, k.sira ?: Int.MAX_VALUE)
            }
            if (t.logo == null) t.logo = k.logo
            if (t.kategori == null || t.kategori == "Diğer") t.kategori = kat ?: t.kategori
            if (k.sira != null && k.sira < t.sira) t.sira = k.sira
            t.yayinlar.putIfAbsent(k.yayin.url, k.yayin)
        }
        return kanallar.map { (anahtar, t) ->
            Kanal(anahtar, t.ad, t.logo, t.kategori ?: "Diğer", t.sira, t.yayinlar.values.toList())
        }.sortedWith(compareBy<Kanal> { it.sira }.thenBy { it.ad.lowercase(Locale.forLanguageTag("tr")) })
    }

    private val kategoriSozluk = mapOf(
        "general" to "Genel", "news" to "Haber", "kids" to "Çocuk", "sports" to "Spor",
        "music" to "Müzik", "documentary" to "Belgesel", "entertainment" to "Eğlence",
        "religious" to "Dini", "movies" to "Film", "series" to "Dizi", "culture" to "Kültür",
        "education" to "Eğitim", "business" to "Ekonomi", "lifestyle" to "Yaşam",
        "cooking" to "Yemek", "travel" to "Gezi", "legislative" to "Meclis", "comedy" to "Komedi",
        "classic" to "Klasik", "animation" to "Animasyon", "weather" to "Hava Durumu",
        "shop" to "Alışveriş", "auto" to "Otomobil", "science" to "Bilim", "family" to "Aile",
        "outdoor" to "Doğa", "relax" to "Rahatlama", "public" to "Kamu",
    )

    private fun kategoriCevir(grup: String?): String? {
        val ilk = grup?.split(";")?.firstOrNull()?.trim()?.lowercase() ?: return null
        if (ilk.isEmpty() || ilk == "undefined") return null
        return kategoriSozluk[ilk]   // ulke adlari (Free-TV "Turkey") kategori sayilmaz
    }

    // ---------- Yayin kontrolu ----------

    fun calisiyorMu(k: Kanal, saglik: Map<String, Boolean>): Boolean =
        k.yayinlar.any { saglik[it.url] != false }

    /** Calisan adresleri one al. */
    fun siraliYayinlar(k: Kanal): List<Yayin> {
        val s = _durum.value.onbellek.saglik
        return k.yayinlar.sortedBy { if (s[it.url] == false) 1 else 0 }
    }

    private suspend fun yayinlariDene(ob: Onbellek): Onbellek = coroutineScope {
        val tumu = ob.kanallar.flatMap { it.yayinlar }
        val sayac = AtomicInteger(0)
        val sinir = Semaphore(10)
        _durum.update { it.copy(mesaj = "Yayınlar kontrol ediliyor…", ilerleme = 0 to tumu.size) }
        val sonuc = tumu.map { y ->
            async(Dispatchers.IO) {
                val ok = sinir.withPermit { dene(y) }
                val n = sayac.incrementAndGet()
                if (n % 5 == 0 || n == tumu.size) _durum.update { it.copy(ilerleme = n to tumu.size) }
                y.url to ok
            }
        }.awaitAll().toMap()
        val yeni = ob.copy(saglik = sonuc, kontrolZamani = System.currentTimeMillis())
        kaydet(yeni)
        _durum.update { it.copy(onbellek = yeni) }
        yeni
    }

    private fun dene(y: Yayin): Boolean = runCatching {
        val b = Request.Builder().url(y.url).header("User-Agent", y.userAgent ?: VARSAYILAN_UA)
        y.referer?.let { b.header("Referer", it) }
        kontrolHttp.newCall(b.build()).execute().use { c ->
            if (!c.isSuccessful) return false
            val tip = c.header("Content-Type").orEmpty().lowercase()
            val kaynak = c.body?.source() ?: return false
            kaynak.request(512)
            val bas = kaynak.buffer.snapshot(minOf(512L, kaynak.buffer.size).toInt()).utf8()
            when {
                bas.contains("#EXTM3U") -> true
                tip.contains("video") || tip.contains("mp2t") || tip.contains("octet-stream") -> true
                tip.contains("html") -> false
                else -> bas.isNotEmpty()
            }
        }
    }.getOrDefault(false)

    /** Oynatici bir adresi acabildiginde ya da acamadiginda sonucu kaydeder. */
    fun saglikBildir(url: String, ok: Boolean) {
        val ob = _durum.value.onbellek
        if (ob.saglik[url] == ok) return
        val yeni = ob.copy(saglik = ob.saglik + (url to ok))
        _durum.update { it.copy(onbellek = yeni) }
        runCatching { kaydet(yeni) }
    }

    private fun kaydet(ob: Onbellek) {
        val gecici = File(dizin, "onbellek.json.tmp")
        gecici.writeText(json.encodeToString(ob))
        gecici.renameTo(File(dizin, "onbellek.json"))
    }
}
