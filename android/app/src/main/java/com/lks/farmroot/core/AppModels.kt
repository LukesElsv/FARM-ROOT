package com.lks.farmroot.core

import androidx.compose.runtime.Immutable
import java.util.Calendar

object FarmScheduleFormat {
    /**
     * Parses intervals in the same formats as farm_V3.03.100 (`parse_interval_any`):
     * `0230` (2h 30m), `02:30`, `90m`, `2h`, `5400s`, `<1000` (minutes), `>=1000` (seconds).
     */
    fun parseIntervalFlexible(rawInput: String): Long? {
        val raw = rawInput.trim()
        if (raw.isEmpty()) return null
        val colonMatch = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(raw)
        if (colonMatch != null) {
            val h = colonMatch.groupValues[1].toLongOrNull() ?: return null
            val m = colonMatch.groupValues[2].toLongOrNull() ?: return null
            if (m > 59) return null
            return (h * 3600L + m * 60L).coerceAtLeast(60L)
        }
        if (Regex("^\\d{4}$").matches(raw)) {
            val h = raw.substring(0, 2).toLongOrNull()
            val m = raw.substring(2, 4).toLongOrNull()
            if (h != null && m != null && h <= 23L && m <= 59L) {
                return (h * 3600L + m * 60L).coerceAtLeast(60L)
            }
        }
        val unitMatch = Regex("^(\\d+)([mMhHsSмМчЧсС])$").matchEntire(raw)
        if (unitMatch != null) {
            val n = unitMatch.groupValues[1].toLongOrNull() ?: return null
            val sec = when (unitMatch.groupValues[2].lowercase()) {
                "m", "м" -> n * 60L
                "h", "ч" -> n * 3600L
                "s", "с" -> n
                else -> return null
            }
            return sec.coerceAtLeast(60L)
        }
        val num = raw.toLongOrNull() ?: return null
        val sec = if (num < 1000L) num * 60L else num
        return sec.coerceAtLeast(60L)
    }

    /**
     * Parses time of day in `0230`, `02:30`, `@0230`, or `@02:30` formats -> normalized `HH:MM`.
     */
    fun parseTimeFlexible(rawInput: String): String? {
        val raw = rawInput.trim().removePrefix("@").trim()
        if (raw.isEmpty()) return null
        val (h, m) = when {
            Regex("^\\d{4}$").matches(raw) -> {
                raw.substring(0, 2).toIntOrNull() to raw.substring(2, 4).toIntOrNull()
            }
            Regex("^\\d{1,2}:\\d{2}$").matches(raw) -> {
                val p = raw.split(":")
                p[0].toIntOrNull() to p[1].toIntOrNull()
            }
            else -> return null
        }
        if (h == null || m == null || h !in 0..23 || m !in 0..59) return null
        return "%02d:%02d".format(h, m)
    }

    fun formatIntervalHhmmCompact(sec: Long): String {
        val safe = sec.coerceAtLeast(60L)
        val totalMin = safe / 60L
        val h = (totalMin / 60L).coerceAtMost(99L)
        val m = totalMin % 60L
        return "%02d%02d".format(h, m)
    }

    fun formatTimeCompact(hhMm: String): String {
        val norm = parseTimeFlexible(hhMm) ?: return hhMm.filter { it.isDigit() }.ifEmpty { "0230" }
        return norm.replace(":", "")
    }

    fun formatIntervalHuman(sec: Long, isEn: Boolean): String {
        val h = sec / 3600L
        val m = (sec % 3600L) / 60L
        return if (isEn) {
            if (h > 0) "${h}h ${m}m" else "${m}m"
        } else {
            if (h > 0) "${h}ч ${m}м" else "${m}м"
        }
    }

    fun nextTimeOccurrenceEpoch(rawTime: String, nowEpochSec: Long = System.currentTimeMillis() / 1000L): Long {
        val norm = parseTimeFlexible(rawTime) ?: "12:00"
        val p = norm.split(":")
        val targetH = p[0].toInt()
        val targetM = p[1].toInt()
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowEpochSec * 1000L
            set(Calendar.HOUR_OF_DAY, targetH)
            set(Calendar.MINUTE, targetM)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var target = cal.timeInMillis / 1000L
        if (target <= nowEpochSec) target += 86400L
        return target
    }
}

enum class DeviceRole(val id: String) {
    UNSET("unset"),
    FARM("farm"),
    ADMIN("admin");

    companion object {
        fun fromId(v: String?): DeviceRole = entries.firstOrNull { it.id == v } ?: UNSET
    }
}

enum class OsBrainMode(val id: String) {
    AUTO("auto"),
    AOSP("aosp"),
    COLOROS("coloros");

    companion object {
        fun fromId(v: String?): OsBrainMode = entries.firstOrNull { it.id == v } ?: AUTO
    }
}

enum class TransportType(val id: String) {
    BLUETOOTH("bluetooth"),
    WIFI("wifi");

    companion object {
        fun fromId(v: String?): TransportType = entries.firstOrNull { it.id == v } ?: BLUETOOTH
    }
}

enum class AppLanguage(val code: String) {
    RU("RU"),
    EN("EN");

    companion object {
        fun fromCode(v: String?): AppLanguage = if (v?.uppercase() == "EN") EN else RU
    }
}

enum class Severity(val level: Int, val labelRu: String, val labelEn: String) {
    INFO(1, "Инфо", "Info"),
    MEDIUM(2, "Средняя", "Medium"),
    HIGH(3, "Высокая", "High"),
    CRITICAL(4, "Критично", "Critical");

    companion object {
        fun parse(s: String?): Severity = when (s?.uppercase()?.trim()) {
            "CRITICAL" -> CRITICAL
            "HIGH" -> HIGH
            "MEDIUM", "WARN" -> MEDIUM
            else -> INFO
        }
    }
}

@Immutable
data class BotBatch(
    val id: String,
    val intervalSec: Long,
    val xCount: Int,
    val command: String,
    val type: String, // "interval" or "time"
    val timeHhMm: String,
    val remaining: Int,
    val nextTargetEpoch: Long
)

@Immutable
data class BotInfo(
    val id: String,
    val name: String,
    val icon: String,
    val domain: String,
    val enabled: Boolean,
    val upgradeable: Boolean,
    val stock: Boolean,
    val batches: List<BotBatch>
)

@Immutable
data class StatusReportItem(
    val id: Long,
    val tsEpoch: Long,
    val title: String,
    val body: String
)

@Immutable
data class FarmEvent(
    val id: Long,
    val tsEpoch: Long,
    val severity: Severity,
    val code: String,
    val title: String,
    val message: String
)

@Immutable
data class VersionItem(
    val index: Int, // 1-based index matching rollback_by_index
    val fileName: String,
    val version: String,
    val date: String,
    val sizeBytes: Long
)

@Immutable
data class ErrorDoc(
    val code: String,
    val severity: Severity,
    val whatRu: String,
    val whyRu: String,
    val fixRu: String,
    val whatEn: String,
    val whyEn: String,
    val fixEn: String
)

@Immutable
data class PermissionStatusItem(
    val key: String,
    val titleRu: String,
    val titleEn: String,
    val descRu: String,
    val descEn: String,
    val granted: Boolean,
    val requiredForRole: Boolean,
    val optional: Boolean = false
)

@Immutable
data class RomProfile(
    val manufacturer: String,
    val model: String,
    val marketingName: String,
    val displayId: String,
    val androidVersion: String,
    val sdkInt: Int,
    val family: String,
    val fullRomLine: String,
    val isAospLike: Boolean,
    val tipsRu: List<String>,
    val tipsEn: List<String>
)

@Immutable
data class PeerDeviceInfo(
    val sessionId: String = "",
    val roleLabel: String = "",
    val connected: Boolean = false,
    val isDesktop: Boolean = false,
    val deviceName: String = "",
    val romLine: String = "",
    val transportLabel: String = "",
    val endpoint: String = "",
    val appVersion: String = "3.03.100",
    val imeiInfo: String = "—",
    val simInfo: String = "—",
    val rootInfo: String = "—",
    val vpnInfo: String = "—"
)

@Immutable
data class NotificationChannelState(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val descRu: String,
    val descEn: String,
    val severity: Severity?,
    val systemEnabled: Boolean,
    val appEnabled: Boolean
)

@Immutable
data class QuietModeConfig(
    val enabled: Boolean = false,
    val startHhMm: String = "23:00",
    val endHhMm: String = "07:00",
    val activeNow: Boolean = false
)

@Immutable
data class FarmSnapshot(
    val version: String = "V3.03.100",
    val scriptInstalled: Boolean = false,
    val scriptRunning: Boolean = false,
    val paused: Boolean = false,
    val adminDisconnected: Boolean = false,
    val safeMode: Boolean = false,
    val safeModeError: String = "",
    val vpnActive: Boolean = false,
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    val chargeTimeRemainingSec: Long = -1L,
    val language: String = "RU",
    val reportIntervalSec: Long = 3600L,
    val nextReportEpoch: Long = 0L,
    val autostartEnabled: Boolean = false,
    val autostartIntervalSec: Long = 3600L,
    val screenOffEnabled: Boolean = false,
    val screenOffDelaySec: Int = 10,
    val bootAutostartEnabled: Boolean = true,
    val bootAutostartDelaySec: Int = 10,
    val quietMode: QuietModeConfig = QuietModeConfig(),
    val tgBotEnabled: Boolean = true,
    val tgToken: String = "",
    val tgChatId: String = "",
    val notifyTelegramEnabled: Boolean = true,
    val notifySystemEnabled: Boolean = true,
    val rootAvailable: Boolean = false,
    val rootManager: String = "Unknown",
    val bots: List<BotInfo> = emptyList(),
    val queueOrder: List<String> = emptyList(),
    val macroLogTail: String = "",
    val macroReport: String = "",
    val crashLogTail: String = "",
    val verboseLogTail: String = "",
    val diagReport: String = "",
    val versions: List<VersionItem> = emptyList(),
    val events: List<FarmEvent> = emptyList(),
    val statusReports: List<StatusReportItem> = emptyList(),
    val serverIp: String = "",
    val serverPort: Int = 30310,
    val farmDeviceName: String = "",
    val farmRomFull: String = "",
    val alogsEnabled: Boolean = false,
    val alogsTail: String = "",
    val stayOnWhilePluggedIn: Int = 0,
    val farmDeviceInfo: PeerDeviceInfo = PeerDeviceInfo(roleLabel = "Farm"),
    val adminPeerInfo: PeerDeviceInfo = PeerDeviceInfo(roleLabel = "Admin"),
    val connectedAdmins: List<PeerDeviceInfo> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class DiscoveredFarmHost(
    val name: String,
    val ip: String,
    val port: Int,
    val version: String
)

data class BtDeviceOption(
    val name: String,
    val address: String,
    val bonded: Boolean
)

enum class AppTab {
    DASHBOARD,
    BOTS,
    LOGS,
    SYSTEM
}

