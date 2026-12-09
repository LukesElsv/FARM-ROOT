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
import com.lks.farmroot.core.OsBrainMode
import com.lks.farmroot.core.RootShell

class BootAutostartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val act = intent?.action ?: return
        val prefs = AppPrefs(context)
        prefs.syncBootPrefsSnapshot()
        val isColorOs = prefs.readBootEffectiveOsBrain() == OsBrainMode.COLOROS

        // AOSP brain: exact NABL4 boot triggers without DirectBoot / Alarm / root MainActivity relaunch
        if (!isColorOs) {
            if (act == Intent.ACTION_BOOT_COMPLETED ||
                act == "android.intent.action.QUICKBOOT_POWERON" ||
                act == "com.htc.intent.action.QUICKBOOT_POWERON" ||
                act == Intent.ACTION_MY_PACKAGE_REPLACED
            ) {
                if (prefs.readBootRole() == DeviceRole.FARM && prefs.readBootAutostartEnabled()) {
                    FarmForegroundService.start(context, FarmForegroundService.ACTION_BOOT_AUTOSTART)
                } else if (prefs.readBootRole() != DeviceRole.UNSET && prefs.readBootOnboardingDone()) {
                    FarmForegroundService.start(context, FarmForegroundService.ACTION_START)
                }
            }
            return
        }

        if (act != Intent.ACTION_BOOT_COMPLETED &&
            act != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            act != Intent.ACTION_USER_UNLOCKED &&
            act != "android.intent.action.QUICKBOOT_POWERON" &&
            act != "com.htc.intent.action.QUICKBOOT_POWERON" &&
            act != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val role = prefs.readBootRole()
        val onboarded = prefs.readBootOnboardingDone()
        val bootEnabled = prefs.readBootAutostartEnabled()
        ALogger.log("BOOT", "Receiver action=$act role=${role.id} onboarded=$onboarded bootAutostart=$bootEnabled")

        val shouldBootAutostart = role == DeviceRole.FARM && bootEnabled
        val targetAction = when {
            shouldBootAutostart -> FarmForegroundService.ACTION_BOOT_AUTOSTART
            role != DeviceRole.UNSET && onboarded -> FarmForegroundService.ACTION_START
            else -> return
        }

        val started = FarmForegroundService.start(context, targetAction)
        if (!started || FarmForegroundService.activeInstance == null) {
            scheduleWatchdogBackup(context, targetAction, delayMs = 4_000L)
            if (role == DeviceRole.FARM) {
                val pendingResult = goAsync()
                Thread {
                    try {
                        val safeAct = targetAction
                        val pkg = context.packageName
                        val res = RootShell.exec(
                            "dumpsys deviceidle whitelist +$pkg >/dev/null 2>&1 || true; " +
                                "cmd appops set $pkg START_FOREGROUND allow >/dev/null 2>&1 || true; " +
                                "cmd appops set $pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true; " +
                                "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true; " +
                                "am start-foreground-service -n $pkg/.service.FarmForegroundService -a $safeAct >/dev/null 2>&1 || " +
                                "am start -n $pkg/.MainActivity >/dev/null 2>&1 || true",
                            6L
                        )
                        ALogger.log("BOOT", "Root fallback launch ok=${res.ok}")
                    } catch (_: Throwable) {
                    } finally {
                        pendingResult.finish()
                    }
                }.start()
            }
        }
    }

    companion object {
        fun scheduleWatchdogBackup(context: Context, action: String, delayMs: Long = 5_000L) {
            try {
                val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val i = Intent(context, ServiceWatchdogReceiver::class.java).apply {
                    putExtra(ServiceWatchdogReceiver.EXTRA_TARGET_ACTION, action)
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    4011,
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
