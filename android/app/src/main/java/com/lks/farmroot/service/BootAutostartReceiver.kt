package com.lks.farmroot.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lks.farmroot.core.AppPrefs
import com.lks.farmroot.core.DeviceRole

class BootAutostartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val act = intent?.action ?: return
        if (act == Intent.ACTION_BOOT_COMPLETED ||
            act == "android.intent.action.QUICKBOOT_POWERON" ||
            act == "com.htc.intent.action.QUICKBOOT_POWERON" ||
            act == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val prefs = AppPrefs(context)
            if (prefs.readBootRole() == DeviceRole.FARM && prefs.readBootAutostartEnabled()) {
                FarmForegroundService.start(context, FarmForegroundService.ACTION_BOOT_AUTOSTART)
            } else if (prefs.role != DeviceRole.UNSET && prefs.onboardingDone) {
                FarmForegroundService.start(context, FarmForegroundService.ACTION_START)
            }
        }
    }
}

