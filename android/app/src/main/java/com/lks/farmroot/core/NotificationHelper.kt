package com.lks.farmroot.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lks.farmroot.MainActivity

object NotificationHelper {
    const val CH_CRITICAL = "farm_critical"
    const val CH_HIGH = "farm_high"
    const val CH_MEDIUM = "farm_medium"
    const val CH_INFO = "farm_info_v2"
    const val CH_SERVICE = "farm_service_v2"

    const val NOTIF_ID_SERVICE = 1001
    const val NOTIF_ID_ADMIN_DISCONNECT = 1002
    private val nextEventNotifId = java.util.concurrent.atomic.AtomicInteger(2000)
    @Volatile private var channelsInitialized = false

    private data class ChannelSpec(
        val id: String,
        val titleRu: String,
        val titleEn: String,
        val descRu: String,
        val descEn: String,
        val importance: Int,
        val severity: Severity?,
        val color: Int
    )

    private val specs = listOf(
        ChannelSpec(
            CH_CRITICAL,
            "🔴 Критические ошибки и разрыв связи",
            "🔴 Critical errors & Admin disconnect",
            "Критические сбои (E01–E04, E21, E24) и отключение администратора",
            "Critical failures (E01–E04, E21, E24) and Admin disconnect",
            NotificationManager.IMPORTANCE_HIGH,
            Severity.CRITICAL,
            Color.parseColor("#D32F2F")
        ),
        ChannelSpec(
            CH_HIGH,
            "🟠 Высокий приоритет",
            "🟠 High priority alerts",
            "Ошибки сети, root, watchdog и откат (E05–E09, E22, E27, E28)",
            "Network, root, watchdog and rollback alerts",
            NotificationManager.IMPORTANCE_HIGH,
            Severity.HIGH,
            Color.parseColor("#EF6C00")
        ),
        ChannelSpec(
            CH_MEDIUM,
            "🟡 Предупреждения и макросы",
            "🟡 Medium warnings & Macro issues",
            "Повторы команд, пропуски по сети и предупреждения (E10–E15, E23–E30)",
            "Command retries, skips and medium warnings",
            NotificationManager.IMPORTANCE_DEFAULT,
            Severity.MEDIUM,
            Color.parseColor("#F9A825")
        ),
        ChannelSpec(
            CH_INFO,
            "🟢 Информация и отчёты",
            "🟢 Info & Cycle reports",
            "Завершённые сборы, плановые отчёты и информационные уведомления",
            "Completed runs, scheduled reports and info notices",
            NotificationManager.IMPORTANCE_DEFAULT,
            Severity.INFO,
            Color.parseColor("#2E7D32")
        ),
        ChannelSpec(
            CH_SERVICE,
            "⚙️ Фоновая служба подключения",
            "⚙️ Background link service",
            "Постоянное уведомление активного сервера/клиента FARM-ROOT",
            "Persistent notification for active FARM-ROOT transport service",
            NotificationManager.IMPORTANCE_LOW,
            null,
            Color.parseColor("#607D8B")
        )
    )

    fun ensureChannels(context: Context, force: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (channelsInitialized && !force) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            if (nm.getNotificationChannel("farm_info") != null) {
                nm.deleteNotificationChannel("farm_info")
            }
            if (nm.getNotificationChannel("farm_service") != null) {
                nm.deleteNotificationChannel("farm_service")
            }
        } catch (_: Throwable) {
        }
        for (spec in specs) {
            val existing = nm.getNotificationChannel(spec.id)
            if (existing == null || force) {
                val ch = NotificationChannel(spec.id, spec.titleRu, spec.importance).apply {
                    description = spec.descRu
                    enableLights(true)
                    lightColor = spec.color
                    if (spec.id == CH_SERVICE) setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
        channelsInitialized = true
    }

    fun channelIdForSeverity(severity: Severity): String = when (severity) {
        Severity.CRITICAL -> CH_CRITICAL
        Severity.HIGH -> CH_HIGH
        Severity.MEDIUM -> CH_MEDIUM
        Severity.INFO -> CH_INFO
    }

    fun readChannelStates(context: Context, prefs: AppPrefs): List<NotificationChannelState> {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val globalOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
        return specs.map { spec ->
            val sysOn = if (!globalOn) {
                false
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = nm.getNotificationChannel(spec.id)
                ch == null || ch.importance != NotificationManager.IMPORTANCE_NONE
            } else {
                true
            }
            NotificationChannelState(
                id = spec.id,
                titleRu = spec.titleRu,
                titleEn = spec.titleEn,
                descRu = spec.descRu,
                descEn = spec.descEn,
                severity = spec.severity,
                systemEnabled = sysOn,
                appEnabled = prefs.isChannelAppEnabled(spec.id)
            )
        }
    }

    fun isCategoryAllowed(context: Context, prefs: AppPrefs, channelId: String): Boolean {
        if (!prefs.notifySystemEnabled) return false
        if (!prefs.isChannelAppEnabled(channelId)) return false
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = nm.getNotificationChannel(channelId)
            if (ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        return true
    }

    fun openChannelSettings(context: Context, channelId: String) {
        ensureChannels(context)
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            openAppNotificationSettings(context)
        }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    fun buildServiceNotification(context: Context, title: String, text: String): Notification {
        ensureChannels(context)
        val pi = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CH_SERVICE)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun postEventNotification(
        context: Context,
        prefs: AppPrefs,
        quietActive: Boolean,
        event: FarmEvent
    ) {
        if (quietActive) {
            ALogger.log("NOTIF", "Skipped [${event.code}] due to quietActive")
            return
        }
        val chId = channelIdForSeverity(event.severity)
        if (!isCategoryAllowed(context, prefs, chId)) {
            ALogger.log("NOTIF", "Skipped [${event.code}] ch=$chId (disabled in app/system)")
            return
        }
        ensureChannels(context)
        val pi = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val spec = specs.firstOrNull { it.id == chId }
        val prio = when (event.severity) {
            Severity.CRITICAL, Severity.HIGH -> NotificationCompat.PRIORITY_HIGH
            Severity.MEDIUM, Severity.INFO -> NotificationCompat.PRIORITY_DEFAULT
        }
        val titleText = if (event.code == "REPORT") event.title.ifBlank { "📊 Статус фермы" }
        else "[${event.code}] ${event.title}"
        val summaryText = if (event.code == "REPORT") {
            event.message.lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("📊") }
                .take(3)
                .joinToString(" · ")
                .ifBlank { event.message }
        } else {
            event.message
        }
        val nid = nextEventNotifId.getAndUpdate { cur -> if (cur >= 2200) 2000 else cur + 1 }
        val notif = NotificationCompat.Builder(context, chId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setColor(spec?.color ?: Color.GRAY)
            .setContentTitle(titleText)
            .setContentText(summaryText)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(titleText)
                    .bigText(event.message)
            )
            .setPriority(prio)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(nid, notif)
            ALogger.log("NOTIF", "Posted [${event.code}] ch=$chId id=$nid")
        } catch (se: SecurityException) {
            ALogger.log("NOTIF", "SecurityException [${event.code}]: ${se.message}")
        }
    }

    fun postPinnedAdminDisconnect(context: Context, prefs: AppPrefs, quietActive: Boolean, isEn: Boolean) {
        if (quietActive) return
        if (!isCategoryAllowed(context, prefs, CH_CRITICAL)) return
        ensureChannels(context)
        val pi = PendingIntent.getActivity(
            context, 2,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (isEn) "Admin disconnected — Farm paused" else "Администратор отключился — ферма на паузе"
        val body = if (isEn) {
            "Farm paused work and is waiting for the administrator to reconnect."
        } else {
            "Ферма приостановила работу и ожидает следующего подключения администратора."
        }
        val notif = NotificationCompat.Builder(context, CH_CRITICAL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setColor(Color.parseColor("#D32F2F"))
            .setColorized(true)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setOngoing(true)
            .setAutoCancel(false)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_ADMIN_DISCONNECT, notif)
        } catch (_: SecurityException) {
        }
    }

    fun clearPinnedAdminDisconnect(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(NOTIF_ID_ADMIN_DISCONNECT)
        } catch (_: Throwable) {
        }
    }
}

