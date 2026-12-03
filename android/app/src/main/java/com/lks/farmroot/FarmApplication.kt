package com.lks.farmroot

import android.app.Application
import com.lks.farmroot.core.NotificationHelper

class FarmApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
    }
}

