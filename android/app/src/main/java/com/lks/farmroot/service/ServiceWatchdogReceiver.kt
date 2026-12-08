package com.lks.farmroot.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.lks.farmroot.core.ALogger
import com.lks.farmroot.core.AppPrefs
import com.lks.farmroot.core.DeviceRole
import com.lks.farmroot.core.RootShell

class ServiceWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = AppPrefs(context)
        val role = prefs.readBootRole()
        val onboarded = prefs.readBootOnboardingDone()
        if (role == DeviceRole.UNSET || (!onboarded && !(role == DeviceRole.FARM && prefs.readBootAutostartEnabled()))) {
            return
        }
        scheduleNextTick(context)
        if (FarmForegroundService.activeInstance != null) {
            return
        }
        val targetAction = intent?.getStringExtra(EXTRA_TARGET_ACTION)
            ?.takeIf { it.isNotBlank() }
            ?: FarmForegroundService.ACTION_START
        ALogger.log("WATCHDOG", "Service missing -> reviving ($targetAction)")
        val ok = FarmForegroundService.start(context, targetAction)
        if (!ok && role == DeviceRole.FARM) {
            val pendingResult = goAsync()
            Thread {
                try {
                    val pkg = context.packageName
                    RootShell.exec(
                        "dumpsys deviceidle whitelist +$pkg >/dev/null 2>&1 || true; " +
                            "cmd appops set $pkg START_FOREGROUND allow >/dev/null 2>&1 || true; " +
                            "am start-foreground-service -n $pkg/.service.FarmForegroundService -a $targetAction >/dev/null 2>&1 || " +
                            "am start -n $pkg/.MainActivity >/dev/null 2>&1 || true",
                        6L
                    )
                } catch (_: Throwable) {
                } finally {
                    pendingResult.finish()
                }
            }.start()
        }
    }

    companion object {
        const val EXTRA_TARGET_ACTION = "extra_target_action"
        private const val WATCHDOG_INTERVAL_MS = 3 * 60_000L

        fun scheduleNextTick(context: Context, delayMs: Long = WATCHDOG_INTERVAL_MS) {
            try {
                val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val i = Intent(context, ServiceWatchdogReceiver::class.java)
                val pi = PendingIntent.getBroadcast(
                    context,
                    4012,
                    i,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val triggerAt = SystemClock.elapsedRealtime() + delayMs
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            } catch (_: Throwable) {
            }
        }
    }
}

