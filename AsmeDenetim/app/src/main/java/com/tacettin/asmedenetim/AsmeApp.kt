package com.tacettin.asmedenetim

import android.app.Application
import com.tacettin.asmedenetim.data.Depo
import com.tacettin.asmedenetim.work.Bildirimci
import com.tacettin.asmedenetim.work.KontrolWorker

class AsmeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Bildirimci.kanalOlustur(this)
        if (Depo(this).token != null) KontrolWorker.planla(this)
    }
}
