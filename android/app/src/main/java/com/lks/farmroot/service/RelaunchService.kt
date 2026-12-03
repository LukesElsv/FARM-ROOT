package com.lks.farmroot.service

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import com.lks.farmroot.MainActivity

/**
 * Lightweight :relaunch process helper for root-free UI restarts (Type 1 on Admin devices).
 */
class RelaunchService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val targetPid = intent?.getIntExtra(EXTRA_MAIN_PID, -1) ?: -1
        val delayMs = intent?.getLongExtra(EXTRA_DELAY_MS, 2000L) ?: 2000L
        if (targetPid > 0 && targetPid != Process.myPid()) {
            try {
                Process.killProcess(targetPid)
            } catch (_: Throwable) {
            }
        }
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                val launch = Intent(this, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TASK or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
                startActivity(launch)
            } catch (_: Throwable) {
            } finally {
                stopSelf()
            }
        }, delayMs.coerceIn(500L, 10000L))
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_MAIN_PID = "extra_main_pid"
        const val EXTRA_DELAY_MS = "extra_delay_ms"
    }
}

