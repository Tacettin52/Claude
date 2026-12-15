package com.tacettin.asmedenetim.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tacettin.asmedenetim.R
import com.tacettin.asmedenetim.data.Api
import com.tacettin.asmedenetim.data.ApiHata
import com.tacettin.asmedenetim.data.Bildirim
import com.tacettin.asmedenetim.data.Depo
import com.tacettin.asmedenetim.data.JSON
import com.tacettin.asmedenetim.ui.MainActivity
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

object Bildirimci {
    const val KANAL = "asme_genel"

    fun kanalOlustur(ctx: Context) {
        val kanal = NotificationChannel(KANAL, "Denetim bildirimleri", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Görev atamaları, yeni dokümanlar, duyurular ve geri sayım"
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(kanal)
    }

    fun goster(ctx: Context, baslik: String, metin: String, id: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val ac = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("sekme", "bildirimler"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, KANAL)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle(baslik)
            .setContentText(metin)
            .setStyle(NotificationCompat.BigTextStyle().bigText(metin))
            .setColor(0xFF0D2847.toInt())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(ac)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
        }
    }
}

/** 15 dakikada bir sunucuyu yoklar: yeni bildirimleri gösterir, günde bir kez geri sayım hatırlatır. */
class KontrolWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val depo = Depo(applicationContext)
        val token = depo.token ?: return Result.success()
        try {
            val r = Api.cagir(depo.url, buildJsonObject {
                put("islem", "yeniler")
                put("token", token)
                put("sonZaman", depo.sonZaman)
            })
            val simdi = r["simdi"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
            val liste = r["bildirimler"]?.let { JSON.decodeFromJsonElement(ListSerializer(Bildirim.serializer()), it) }.orEmpty()
            if (depo.sonZaman > 0) {
                liste.forEach { Bildirimci.goster(applicationContext, it.baslik, it.mesaj, it.id.hashCode()) }
            }
            depo.sonZaman = maxOf(depo.sonZaman, simdi)
            r["denetimTarihi"]?.jsonPrimitive?.contentOrNull?.let { depo.denetimTarihi = it }
            r["denetimAdi"]?.jsonPrimitive?.contentOrNull?.let { depo.denetimAdi = it }
        } catch (e: ApiHata) {
            if (e.oturum) depo.oturumuKapat()
        } catch (_: Exception) {
        }
        // Sabah geri sayım bildirimi artık sunucudan herkese gönderiliyor.
        return Result.success()
    }

    companion object {
        private val ag = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun planla(ctx: Context) {
            val wm = WorkManager.getInstance(ctx)
            wm.enqueueUniquePeriodicWork(
                "asme_kontrol", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<KontrolWorker>(15, TimeUnit.MINUTES).setConstraints(ag).build()
            )
        }

        /** Uygulama kapanırken hemen bir kontrol daha (az önce gelenleri kaçırmamak için) */
        fun simdiKontrol(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "asme_hemen", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<KontrolWorker>().setConstraints(ag)
                    .setInitialDelay(2, TimeUnit.MINUTES).build()
            )
        }

        fun iptal(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork("asme_kontrol")
            WorkManager.getInstance(ctx).cancelUniqueWork("asme_hemen")
        }

        fun gunlukHatirlatma(ctx: Context, depo: Depo) {
            val tarih = runCatching { LocalDate.parse(depo.denetimTarihi) }.getOrNull() ?: return
            val bugun = LocalDate.now()
            if (depo.sonGun == bugun.toString() || LocalTime.now().hour < 8) return
            val kalan = ChronoUnit.DAYS.between(bugun, tarih)
            if (kalan < 0) return
            val metin = when (kalan) {
                0L -> "Denetim bugün! Başarılar."
                1L -> "Denetime yarın! Son kontrolleri yapın."
                else -> "Denetime $kalan gün kaldı."
            }
            Bildirimci.goster(ctx, depo.denetimAdi, metin, 777)
            depo.sonGun = bugun.toString()
        }
    }
}
