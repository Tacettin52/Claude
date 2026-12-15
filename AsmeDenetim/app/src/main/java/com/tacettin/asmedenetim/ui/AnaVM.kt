package com.tacettin.asmedenetim.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tacettin.asmedenetim.data.Api
import com.tacettin.asmedenetim.data.ApiHata
import com.tacettin.asmedenetim.data.Depo
import com.tacettin.asmedenetim.data.Dokuman
import com.tacettin.asmedenetim.data.JSON
import com.tacettin.asmedenetim.data.Ozet
import com.tacettin.asmedenetim.data.hataMetni
import com.tacettin.asmedenetim.work.KontrolWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

class AnaVM(private val app: Application) : AndroidViewModel(app) {
    val depo = Depo(app)

    var oturumAcik by mutableStateOf(depo.token != null)
        private set
    var ozet by mutableStateOf<Ozet?>(depo.ozetJson?.let { runCatching { JSON.decodeFromString(Ozet.serializer(), it) }.getOrNull() })
        private set
    var yukleniyor by mutableStateOf(false)
        private set
    /** Doluyken ekran kilitlenir ve bu mesaj gösterilir */
    var mesgul by mutableStateOf<String?>(null)
        private set

    val mesajlar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    fun mesaj(s: String) { mesajlar.tryEmit(s) }

    init {
        if (oturumAcik) yenile(sessiz = ozet != null)
    }

    private suspend fun cagir(islem: String, vararg ciftler: Pair<String, Any?>): JsonObject {
        val govde = buildJsonObject {
            put("islem", islem)
            depo.token?.let { put("token", it) }
            ciftler.forEach { (k, v) ->
                when (v) {
                    null -> {}
                    is String -> put(k, v)
                    is Number -> put(k, v)
                    is Boolean -> put(k, v)
                    else -> put(k, v.toString())
                }
            }
        }
        try {
            return Api.cagir(depo.url, govde)
        } catch (e: ApiHata) {
            if (e.oturum) yerelCikis()
            throw e
        }
    }

    private fun ozetIsle(o: JsonObject) {
        val oz = JSON.decodeFromJsonElement(Ozet.serializer(), o)
        ozet = oz
        depo.ozetJson = JSON.encodeToString(Ozet.serializer(), oz)
        depo.denetimTarihi = oz.ayarlar.denetimTarihi
        depo.denetimAdi = oz.ayarlar.denetimAdi
        val enSon = oz.bildirimler.maxOfOrNull { it.tarih } ?: 0L
        if (enSon > depo.sonZaman) depo.sonZaman = enSon
        if (depo.sonZaman == 0L) depo.sonZaman = System.currentTimeMillis()
    }

    fun yenile(sessiz: Boolean = false) {
        if (!oturumAcik) return
        viewModelScope.launch {
            if (!sessiz) yukleniyor = true
            try {
                ozetIsle(cagir("ozet"))
            } catch (e: Exception) {
                if (!sessiz) mesaj(hataMetni(e))
            } finally {
                yukleniyor = false
            }
        }
    }

    /** Sunucuda bir işlem yapar, ardından tüm veriyi tazeler */
    fun islem(
        islem: String,
        vararg ciftler: Pair<String, Any?>,
        basari: String? = null,
        mesgulMetin: String = "Kaydediliyor…",
        sonra: () -> Unit = {}
    ) {
        viewModelScope.launch {
            mesgul = mesgulMetin
            try {
                cagir(islem, *ciftler)
                basari?.let { mesaj(it) }
                sonra()
                if (oturumAcik) ozetIsle(cagir("ozet"))
            } catch (e: Exception) {
                mesaj(hataMetni(e))
            } finally {
                mesgul = null
            }
        }
    }

    fun giris(url: String, kullaniciAdi: String, sifre: String, kayit: Boolean, ad: String, ekipKodu: String) {
        viewModelScope.launch {
            mesgul = if (kayit) "Kayıt olunuyor…" else "Giriş yapılıyor…"
            try {
                depo.url = url
                depo.token = null
                val r = if (kayit) cagir(
                    "kayit", "ad" to ad, "kullaniciAdi" to kullaniciAdi, "sifre" to sifre, "ekipKodu" to ekipKodu
                ) else cagir("giris", "kullaniciAdi" to kullaniciAdi, "sifre" to sifre)
                depo.token = r["token"]!!.jsonPrimitive.content
                depo.kullaniciAdi = kullaniciAdi
                ozetIsle(cagir("ozet"))
                oturumAcik = true
                KontrolWorker.planla(app)
            } catch (e: Exception) {
                depo.token = null
                mesaj(hataMetni(e))
            } finally {
                mesgul = null
            }
        }
    }

    fun cikis() {
        viewModelScope.launch {
            runCatching { cagir("cikis") }
            yerelCikis()
        }
    }

    private fun yerelCikis() {
        depo.oturumuKapat()
        KontrolWorker.iptal(app)
        ozet = null
        oturumAcik = false
    }

    // ------------------------------------------------------------ dokümanlar

    data class SeciliDosya(val uri: Uri, val ad: String, val mime: String, val boyut: Long)

    fun dosyaBilgisi(uri: Uri): SeciliDosya {
        val cr = app.contentResolver
        var ad = "dosya"
        var boyut = -1L
        cr.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) ad = c.getString(i) ?: ad
                val j = c.getColumnIndex(OpenableColumns.SIZE)
                if (j >= 0 && !c.isNull(j)) boyut = c.getLong(j)
            }
        }
        return SeciliDosya(uri, ad, cr.getType(uri) ?: "application/octet-stream", boyut)
    }

    fun yukle(sekmeId: String, dosya: SeciliDosya, ad: String, aciklama: String) {
        viewModelScope.launch {
            mesgul = "Yükleniyor: $ad"
            try {
                val veri = withContext(Dispatchers.IO) {
                    val bayt = app.contentResolver.openInputStream(dosya.uri)?.use { it.readBytes() }
                        ?: throw ApiHata("Dosya okunamadı")
                    if (bayt.size > MAKS_BOYUT) throw ApiHata("Dosya çok büyük (en fazla 30 MB)")
                    Base64.encodeToString(bayt, Base64.NO_WRAP)
                }
                cagir("dokumanYukle", "sekmeId" to sekmeId, "ad" to ad, "mime" to dosya.mime, "aciklama" to aciklama, "veri" to veri)
                mesaj("Yüklendi: $ad")
                ozetIsle(cagir("ozet"))
            } catch (e: Exception) {
                mesaj(hataMetni(e))
            } catch (e: OutOfMemoryError) {
                mesaj("Dosya bu telefon için çok büyük")
            } finally {
                mesgul = null
            }
        }
    }

    private fun yerelDosya(d: Dokuman): File {
        val guvenliAd = d.ad.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "dosya" }
        return File(File(app.cacheDir, "indirilen/${d.id}"), guvenliAd)
    }

    /** İndirir (gerekirse) ve uygun uygulamada açar ya da paylaşır */
    fun ac(d: Dokuman, paylas: Boolean = false) {
        viewModelScope.launch {
            val f = yerelDosya(d)
            try {
                if (!f.exists() || f.length() == 0L) {
                    mesgul = "İndiriliyor: ${d.ad}"
                    val r = cagir("dokumanIndir", "id" to d.id)
                    val bayt = Base64.decode(r["veri"]!!.jsonPrimitive.content, Base64.DEFAULT)
                    withContext(Dispatchers.IO) {
                        f.parentFile?.mkdirs()
                        f.writeBytes(bayt)
                    }
                }
                val uri = FileProvider.getUriForFile(app, app.packageName + ".dosyalar", f)
                val mime = d.mime.ifBlank { "application/octet-stream" }
                val niyet = if (paylas) {
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Paylaş"
                    )
                } else {
                    Intent.createChooser(
                        Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Şununla aç"
                    )
                }
                app.startActivity(niyet.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                f.delete()
                mesaj(hataMetni(e))
            } finally {
                mesgul = null
            }
        }
    }

    companion object {
        const val MAKS_BOYUT = 30L * 1024 * 1024
    }
}
