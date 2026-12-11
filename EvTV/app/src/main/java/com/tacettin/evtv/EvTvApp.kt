package com.tacettin.evtv

import android.app.Application
import com.tacettin.evtv.data.Depo
import com.tacettin.evtv.work.GuncellemeWorker

class EvTvApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Depo.baslat(this)
        GuncellemeWorker.planla(this)
    }
}
