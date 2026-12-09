package com.lks.farmroot.data

import android.os.Environment
import java.io.File

object FarmPaths {
    val sdcardRoot: File
        get() = try {
            Environment.getExternalStorageDirectory()
        } catch (_: Throwable) {
            File("/sdcard")
        }

    val farmversRoot: File get() = File(sdcardRoot, "farmvers")
    val versionsDir: File get() = File(farmversRoot, "versions")
    val dataRoot: File get() = File(farmversRoot, "database")

    val botsDir: File get() = File(dataRoot, "bots")
    val queueDir: File get() = File(dataRoot, "queue")
    val queueFile: File get() = File(queueDir, "order.txt")
    val timersDir: File get() = File(dataRoot, "timers")
    val logsDir: File get() = File(dataRoot, "logs")
    val settingsDir: File get() = File(dataRoot, "settings")
    val stateDir: File get() = File(dataRoot, "state")
    val pendingDir: File get() = File(dataRoot, "pending")
    val collectionsDir: File get() = File(dataRoot, "collections")

    val currentScriptFile: File get() = File(versionsDir, "farm_current.txt")
    val v303ScriptFile: File get() = File(versionsDir, "farm_V3.03.100.txt")

    val tgConfigFile: File get() = File(stateDir, "tg_config.txt")
    val langFile: File get() = File(stateDir, "lang.txt")
    val pauseFile: File get() = File(stateDir, "paused.txt")
    val adminPausedFile: File get() = File(stateDir, "admin_paused.txt")
    val heartbeatFile: File get() = File(stateDir, "heartbeat.txt")
    val corePidFile: File get() = File(stateDir, "core.pid")
    val daemonPidFile: File get() = File(stateDir, "daemon.pid")
    val safeModeFile: File get() = File(stateDir, "safe_mode.txt")
    val safeModeErrorFile: File get() = File(stateDir, "safe_mode_error.txt")
    val batteryFile: File get() = File(stateDir, "battery.txt")
    val batteryChargeFile: File get() = File(stateDir, "battery_charge.txt")

    val reportIntervalFile: File get() = File(settingsDir, "report_interval.txt")
    val nextReportFile: File get() = File(settingsDir, "next_report.txt")
    val autostartEnabledFile: File get() = File(settingsDir, "autostart_enabled.txt")
    val autostartIntervalFile: File get() = File(settingsDir, "autostart_interval.txt")
    val screenOffEnabledFile: File get() = File(settingsDir, "screen_off_enabled.txt")
    val screenOffDelayFile: File get() = File(settingsDir, "screen_off_delay.txt")
    val quietEnabledFile: File get() = File(settingsDir, "quiet_enabled.txt")
    val quietStartFile: File get() = File(settingsDir, "quiet_start.txt")
    val quietEndFile: File get() = File(settingsDir, "quiet_end.txt")
    val notifyTgEnabledFile: File get() = File(settingsDir, "notify_telegram_enabled.txt")
    val tgBotEnabledFile: File get() = File(settingsDir, "tg_bot_enabled.txt")
    val happVpnEnabledFile: File get() = File(settingsDir, "happ_vpn_enabled.txt")
    val vpnLastReconnectTsFile: File get() = File(stateDir, "vpn_last_reconnect_ts.txt")

    val verboseLogFile: File get() = File(logsDir, "verbose.log")
    val crashLogFile: File get() = File(logsDir, "crashes.log")
    val macroLogFile: File get() = File(logsDir, "macro.log")
    val macroReportFile: File get() = File(logsDir, "macro_report.log")
    val diagReportFile: File get() = File(logsDir, "diag_report.log")
    val statusReportsFile: File get() = File(logsDir, "status_reports.jsonl")
    val alogsLogFile: File get() = File(logsDir, "alogs.log")
    val tgBotsOnlyLogFile: File get() = File(logsDir, "alogs_tg_bots.log")
    val alogsFlagFile: File get() = File(stateDir, "alogs_enabled.flag")
    val runningLockFile: File get() = File(stateDir, "running.lock")

    val appCmdDir: File get() = File(stateDir, "app_cmd_queue")
    val appResDir: File get() = File(stateDir, "app_cmd_results")
    val appEventsFile: File get() = File(stateDir, "app_events.jsonl")
    val appActiveFile: File get() = File(stateDir, "app_active.txt")

    fun ensureDirectories() {
        listOf(
            farmversRoot, versionsDir, dataRoot, botsDir, queueDir, timersDir,
            logsDir, settingsDir, stateDir, pendingDir, collectionsDir, appCmdDir, appResDir
        ).forEach { dir ->
            try {
                if (!dir.exists()) dir.mkdirs()
            } catch (_: Throwable) {
            }
        }
    }

    fun detectFarmFilesExist(): Boolean {
        val candidates = listOf(
            farmversRoot,
            versionsDir,
            currentScriptFile,
            botsDir,
            File("/sdcard/farmvers"),
            File("/storage/emulated/0/farmvers")
        )
        return candidates.any { f ->
            try {
                f.exists() && (f.isFile || (f.list()?.isNotEmpty() == true))
            } catch (_: Throwable) {
                false
            }
        }
    }
}

