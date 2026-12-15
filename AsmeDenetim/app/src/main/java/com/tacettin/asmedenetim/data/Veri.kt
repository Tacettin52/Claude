package com.tacettin.asmedenetim.data

import android.content.Context
import com.tacettin.asmedenetim.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

// ------------------------------------------------------------------ modeller

@Serializable
data class Kullanici(
    val id: String,
    val ad: String = "",
    val kullaniciAdi: String = "",
    val rol: String = "uye"
) {
    val yonetici get() = rol == "yonetici"
}

@Serializable
data class Ayarlar(
    val denetimTarihi: String = "",
    val denetimAdi: String = "ASME Denetimi",
    val ekipKodu: String? = null
)

@Serializable
data class Sekme(val id: String, val ad: String = "", val sira: Int = 0)

@Serializable
data class Dokuman(
    val id: String,
    val sekmeId: String = "",
    val ad: String = "",
    val mime: String = "",
    val boyut: Long = 0,
    val aciklama: String = "",
    val yukleyenId: String = "",
    val tarih: Long = 0
)

@Serializable
data class Gorev(
    val id: String,
    val baslik: String = "",
    val aciklama: String = "",
    val atananId: String = "",
    val olusturanId: String = "",
    val sonTarih: String = "",
    val oncelik: String = "normal",
    val durum: String = "yapilacak",
    val olusturma: Long = 0,
    val guncelleme: Long = 0
)

@Serializable
data class Bildirim(
    val id: String,
    val hedef: String = "*",
    val baslik: String = "",
    val mesaj: String = "",
    val gonderenId: String = "",
    val tarih: Long = 0
)

@Serializable
data class Ozet(
    val ben: Kullanici,
    val ayarlar: Ayarlar = Ayarlar(),
    val kullanicilar: List<Kullanici> = emptyList(),
    val sekmeler: List<Sekme> = emptyList(),
    val dokumanlar: List<Dokuman> = emptyList(),
    val gorevler: List<Gorev> = emptyList(),
    val bildirimler: List<Bildirim> = emptyList()
) {
    fun kullaniciAdi(id: String): String =
        if (id.isBlank()) "Atanmamış" else kullanicilar.firstOrNull { it.id == id }?.ad ?: "Silinmiş kullanıcı"
}

val JSON = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

// ------------------------------------------------------------------ sunucu

class ApiHata(mesaj: String, val oturum: Boolean = false) : Exception(mesaj)

object Api {
    private val istemci = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun cagir(url: String, govde: JsonObject): JsonObject = withContext(Dispatchers.IO) {
        if (url.isBlank()) throw ApiHata("Sunucu adresi girilmemiş")
        val istek = Request.Builder()
            .url(url.trim())
            .post(govde.toString().toRequestBody("text/plain; charset=utf-8".toMediaType()))
            .build()
        val yanit = try {
            istemci.newCall(istek).execute()
        } catch (e: IllegalArgumentException) {
            throw ApiHata("Sunucu adresi geçersiz")
        }
        yanit.use { r ->
            val metin = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw ApiHata("Sunucu hatası (${r.code}). Adresi kontrol edin.")
            val nesne = try {
                JSON.parseToJsonElement(metin).jsonObject
            } catch (e: Exception) {
                throw ApiHata("Sunucu yanıtı okunamadı. Adresin /exec ile bittiğini ve dağıtımda erişimin \"Herkes\" olduğunu kontrol edin.")
            }
            if (nesne["ok"]?.jsonPrimitive?.booleanOrNull != true) {
                val h = nesne["hata"]?.jsonPrimitive?.contentOrNull ?: "Bilinmeyen hata"
                throw ApiHata(h.removePrefix("OTURUM: "), h.startsWith("OTURUM:"))
            }
            nesne
        }
    }
}

fun hataMetni(e: Throwable): String = when (e) {
    is ApiHata -> e.message ?: "Hata"
    is IOException -> "Bağlantı kurulamadı. İnternet bağlantınızı kontrol edin."
    else -> e.message ?: e.javaClass.simpleName
}

// ------------------------------------------------------------------ yerel kayıt

class Depo(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("asme", Context.MODE_PRIVATE)

    var url: String
        get() = p.getString("url", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.SUNUCU
        set(v) = p.edit().putString("url", v.trim()).apply()

    var token: String?
        get() = p.getString("token", null)
        set(v) = p.edit().putString("token", v).apply()

    var kullaniciAdi: String
        get() = p.getString("kullaniciAdi", "") ?: ""
        set(v) = p.edit().putString("kullaniciAdi", v).apply()

    /** Sunucu saatine göre en son görülen bildirim zamanı */
    var sonZaman: Long
        get() = p.getLong("sonZaman", 0L)
        set(v) = p.edit().putLong("sonZaman", v).apply()

    /** Günlük geri sayım hatırlatmasının en son gösterildiği gün (yyyy-MM-dd) */
    var sonGun: String
        get() = p.getString("sonGun", "") ?: ""
        set(v) = p.edit().putString("sonGun", v).apply()

    var denetimTarihi: String
        get() = p.getString("denetimTarihi", "") ?: ""
        set(v) = p.edit().putString("denetimTarihi", v).apply()

    var denetimAdi: String
        get() = p.getString("denetimAdi", "ASME Denetimi") ?: "ASME Denetimi"
        set(v) = p.edit().putString("denetimAdi", v).apply()

    var ozetJson: String?
        get() = p.getString("ozet", null)
        set(v) = p.edit().putString("ozet", v).apply()

    fun oturumuKapat() {
        p.edit().remove("token").remove("ozet").remove("sonZaman").apply()
    }
}
