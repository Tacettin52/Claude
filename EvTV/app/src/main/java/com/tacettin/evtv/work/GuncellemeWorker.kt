package com.tacettin.evtv.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tacettin.evtv.data.Depo
import java.util.concurrent.TimeUnit

/** Arka planda 6 saatte bir listeleri yeniler ve yayinlari dener. */
class GuncellemeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Depo.baslat(applicationContext)
        Depo.guncelle(kontrol = true)
        return Result.success()
    }

    companion object {
        fun planla(context: Context) {
            val istek = PeriodicWorkRequestBuilder<GuncellemeWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("liste-guncelle", ExistingPeriodicWorkPolicy.KEEP, istek)
        }
    }
}
