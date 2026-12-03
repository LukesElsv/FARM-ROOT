package com.lks.farmroot.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import com.lks.farmroot.core.*
import com.lks.farmroot.service.RelaunchService
import org.json.JSONObject
import java.io.File
import java.net.NetworkInterface
import java.util.Calendar
import java.util.concurrent.atomic.AtomicLong

class FarmStorage(private val context: Context, private val prefs: AppPrefs) {
    private val cmdSeq = AtomicLong(1L)
    private val actionLock = Any()
    @Volatile private var cachedRoot: Pair<Boolean, String>? = null
    @Volatile var connectedAdminPeer: PeerDeviceInfo = PeerDeviceInfo(roleLabel = "Admin", connected = false)
        private set
    @Volatile var connectedAdminsList: List<PeerDeviceInfo> = emptyList()
        private set

    fun updateConnectedAdminsList(list: List<PeerDeviceInfo>) {
        connectedAdminsList = list
        list.firstOrNull()?.let { connectedAdminPeer = it }
            ?: run { connectedAdminPeer = PeerDeviceInfo(roleLabel = "Admin", connected = false) }
    }

    fun updateConnectedAdminInfo(info: PeerDeviceInfo) {
        connectedAdminPeer = info.copy(roleLabel = "Admin", connected = true)
    }

    fun markAdminDisconnectedInfo() {
        connectedAdminPeer = connectedAdminPeer.copy(roleLabel = "Admin", connected = false)
    }

    fun clearConnectedAdminInfo() {
        connectedAdminPeer = PeerDeviceInfo(roleLabel = "Admin", connected = false)
    }

    private fun readText(file: File, default: String = ""): String {
        return try {
            if (file.exists() && file.canRead()) {
                file.readText(Charsets.UTF_8).trim()
            } else {
                default
            }
        } catch (_: Throwable) {
            default
        }
    }

    private fun writeTextAtomic(file: File, content: String) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp.${System.currentTimeMillis()}")
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Throwable) {
            try {
                file.parentFile?.mkdirs()
                file.writeText(content, Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
    }

    private fun readTail(file: File, maxLines: Int = 80): String {
        return try {
            if (!file.exists() || !file.canRead()) return ""
            val len = file.length()
            if (len == 0L) return ""
            val text = if (len > 260_000L) {
                file.inputStream().use { fis ->
                    fis.skip(len - 260_000L)
                    fis.readBytes().toString(Charsets.UTF_8)
                }
            } else {
                file.readText(Charsets.UTF_8)
            }
            text.lines().takeLast(maxLines).joinToString("\n").trim()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun writeTextReliable(file: File, content: String) {
        writeTextAtomic(file, content)
        val expected = content.trim()
        if (prefs.role == DeviceRole.FARM && readText(file) != expected) {
            val safePath = file.absolutePath.replace("'", "'\\''")
            val b64 = android.util.Base64.encodeToString(content.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
            RootShell.exec(
                "mkdir -p \"\$(dirname '$safePath')\" 2>/dev/null; echo '$b64' | base64 -d > '$safePath' 2>/dev/null && chmod 666 '$safePath' 2>/dev/null || true",
                3L
            )
        }
    }

    fun touchAppActive() {
        val nowSec = System.currentTimeMillis() / 1000L
        try {
            FarmPaths.stateDir.mkdirs()
            FarmPaths.appActiveFile.writeText("$nowSec\n", Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    fun isQuietModeActive(): Boolean {
        val enabled = readText(FarmPaths.quietEnabledFile, "0") == "1"
        if (!enabled) return false
        val startStr = readText(FarmPaths.quietStartFile, "23:00")
        val endStr = readText(FarmPaths.quietEndFile, "07:00")
        val stMin = parseHhMmMinutes(startStr) ?: (23 * 60)
        val enMin = parseHhMmMinutes(endStr) ?: (7 * 60)
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return when {
            stMin == enMin -> true
            stMin < enMin -> nowMin in stMin until enMin
            else -> nowMin >= stMin || nowMin < enMin
        }
    }

    private fun parseHhMmMinutes(raw: String): Int? {
        val parts = raw.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun readQuietConfig(): QuietModeConfig {
        val en = readText(FarmPaths.quietEnabledFile, "0") == "1"
        val st = readText(FarmPaths.quietStartFile, "23:00").ifEmpty { "23:00" }
        val ed = readText(FarmPaths.quietEndFile, "07:00").ifEmpty { "07:00" }
        return QuietModeConfig(en, st, ed, isQuietModeActive())
    }

    fun setQuietMode(enabled: Boolean, startHhMm: String, endHhMm: String) {
        FarmPaths.ensureDirectories()
        writeTextReliable(FarmPaths.quietEnabledFile, if (enabled) "1\n" else "0\n")
        writeTextReliable(FarmPaths.quietStartFile, "${startHhMm.trim()}\n")
        writeTextReliable(FarmPaths.quietEndFile, "${endHhMm.trim()}\n")
        ALogger.log("QUIET", "enabled=$enabled start=$startHhMm end=$endHhMm activeNow=${isQuietModeActive()}")
        enqueueScriptCommand("reload_config")
    }

    fun setTelegramBotEnabled(enabled: Boolean) {
        FarmPaths.ensureDirectories()
        writeTextReliable(FarmPaths.tgBotEnabledFile, if (enabled) "1\n" else "0\n")
        ALogger.log("TG-CFG", "tgBotEnabled=$enabled")
        enqueueScriptCommand("reload_config")
    }

    fun setTelegramSettings(enabled: Boolean, token: String, chatId: String, notifyTelegram: Boolean) {
        FarmPaths.ensureDirectories()
        writeTextReliable(FarmPaths.tgBotEnabledFile, if (enabled) "1\n" else "0\n")
        writeTextReliable(FarmPaths.notifyTgEnabledFile, if (notifyTelegram) "1\n" else "0\n")
        if (token.isNotBlank() || chatId.isNotBlank()) {
            writeTextReliable(FarmPaths.tgConfigFile, "TOKEN=${token.trim()}\nCHAT_ID=${chatId.trim()}\n")
        }
        ALogger.log("TG-CFG", "setTelegram enabled=$enabled notifyTg=$notifyTelegram hasToken=${token.isNotBlank()} hasChat=${chatId.isNotBlank()}")
        enqueueScriptCommand("reload_config")
    }

    fun setNotifyTelegramEnabled(enabled: Boolean) {
        FarmPaths.ensureDirectories()
        writeTextReliable(FarmPaths.notifyTgEnabledFile, if (enabled) "1\n" else "0\n")
        ALogger.log("TG-CFG", "notifyTelegramEnabled=$enabled")
        enqueueScriptCommand("reload_config")
    }

    fun setLanguage(lang: String) {
        val norm = if (lang.uppercase() == "EN") "EN" else "RU"
        prefs.language = AppLanguage.fromCode(norm)
        FarmPaths.ensureDirectories()
        writeTextAtomic(FarmPaths.langFile, "$norm\n")
        enqueueScriptCommand("reload_config")
    }

    fun pauseFarm(dueToAdminDisconnect: Boolean = false) {
        FarmPaths.ensureDirectories()
        val now = System.currentTimeMillis() / 1000L
        writeTextAtomic(FarmPaths.pauseFile, "$now\n")
        if (dueToAdminDisconnect) {
            writeTextAtomic(FarmPaths.adminPausedFile, "$now\n")
        }
        enqueueScriptCommand("pause")
    }

    fun resumeFarm() {
        FarmPaths.pauseFile.delete()
        FarmPaths.adminPausedFile.delete()
        enqueueScriptCommand("resume")
    }

    fun resumeIfAdminPaused(): Boolean {
        if (FarmPaths.adminPausedFile.exists()) {
            FarmPaths.adminPausedFile.delete()
            FarmPaths.pauseFile.delete()
            enqueueScriptCommand("resume")
            return true
        }
        return false
    }

    fun enqueueScriptCommand(action: String, arg1: String = "", arg2: String = ""): String {
        FarmPaths.ensureDirectories()
        val id = "${System.currentTimeMillis()}_${cmdSeq.getAndIncrement()}"
        val file = File(FarmPaths.appCmdDir, "$id.cmd")
        writeTextAtomic(file, "$id|$action|$arg1|$arg2\n")
        return id
    }

    fun getQueueOrder(): List<String> {
        val raw = readText(FarmPaths.queueFile)
        val fromOrder = raw.split(Regex("\\s+")).filter { it.matches(Regex("\\d+")) }.distinct()
        val existingIds = FarmPaths.botsDir.listFiles()
            ?.filter { it.isDirectory && it.name.matches(Regex("\\d+")) }
            ?.map { it.name }
            ?.sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
            ?: emptyList()
        val merged = (fromOrder.filter { it in existingIds } + existingIds.filter { it !in fromOrder })
        if (merged != fromOrder && merged.isNotEmpty()) {
            writeTextAtomic(FarmPaths.queueFile, merged.joinToString(" ") + "\n")
        }
        return merged
    }

    fun moveBotInQueue(botId: String, up: Boolean) {
        val q = getQueueOrder().toMutableList()
        val idx = q.indexOf(botId)
        if (idx < 0) return
        if (up && idx > 0) {
            val tmp = q[idx - 1]; q[idx - 1] = q[idx]; q[idx] = tmp
        } else if (!up && idx < q.size - 1) {
            val tmp = q[idx + 1]; q[idx + 1] = q[idx]; q[idx] = tmp
        }
        writeTextAtomic(FarmPaths.queueFile, q.joinToString(" ") + "\n")
    }

    fun readBots(): List<BotInfo> {
        val order = getQueueOrder()
        return order.mapNotNull { id ->
            val dir = File(FarmPaths.botsDir, id)
            if (!dir.exists()) return@mapNotNull null
            val name = readText(File(dir, "name.txt"), "Bot $id")
            val icon = readText(File(dir, "icon.txt"), "🤖")
            val domain = readText(File(dir, "domain.txt"))
            val enabled = readText(File(dir, "enabled.txt"), "1") == "1"
            val upgradeable = readText(File(dir, "upgradeable.txt"), if (id == "1") "1" else "0") == "1"
            val stock = readText(File(dir, "stock.txt"), if (id in listOf("1", "2", "3")) "1" else "0") == "1"
            val batches = readBatchesForBot(id, dir)
            BotInfo(id, name, icon, domain, enabled, upgradeable, stock, batches)
        }
    }

    private fun readBatchesForBot(botId: String, dir: File): List<BotBatch> {
        val bf = File(dir, "batches.txt")
        if (!bf.exists()) {
            val interval = readText(File(dir, "interval.txt"), "3600").toLongOrNull() ?: 3600L
            val cmd = readText(File(dir, "cmd.txt"), "/start")
            val target = readText(File(FarmPaths.timersDir, "target_${botId}_b1.txt")).toLongOrNull() ?: 0L
            return listOf(BotBatch("b1", interval, 1, cmd, "interval", "", 0, target))
        }
        return bf.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() && it.contains("|") }
            .mapNotNull { line ->
                val p = line.split("|")
                if (p.size < 4) return@mapNotNull null
                val bid = p[0].trim()
                val interval = p.getOrNull(1)?.toLongOrNull() ?: 3600L
                val xCount = p.getOrNull(2)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val cmd = p.getOrNull(3)?.trim().orEmpty().ifEmpty { "/start" }
                val type = if (p.getOrNull(4)?.trim() == "time") "time" else "interval"
                val hhmm = p.getOrNull(5)?.trim().orEmpty()
                val rem = p.getOrNull(6)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                val target = readText(File(FarmPaths.timersDir, "target_${botId}_${bid}.txt")).toLongOrNull() ?: 0L
                BotBatch(bid, interval, xCount, cmd, type, hhmm, rem, target)
            }
    }

    fun toggleBot(botId: String) {
        val f = File(FarmPaths.botsDir, "$botId/enabled.txt")
        val cur = readText(f, "1") == "1"
        writeTextAtomic(f, if (cur) "0\n" else "1\n")
    }

    fun toggleUpgradeable(botId: String) {
        val f = File(FarmPaths.botsDir, "$botId/upgradeable.txt")
        val cur = readText(f, "1") == "1"
        writeTextAtomic(f, if (cur) "0\n" else "1\n")
    }

    fun updateBotMeta(botId: String, name: String, icon: String, domain: String) {
        val dir = File(FarmPaths.botsDir, botId)
        if (!dir.exists()) return
        if (name.isNotBlank()) writeTextAtomic(File(dir, "name.txt"), "${name.trim()}\n")
        if (icon.isNotBlank()) writeTextAtomic(File(dir, "icon.txt"), "${icon.trim()}\n")
        if (domain.isNotBlank()) writeTextAtomic(File(dir, "domain.txt"), "${domain.trim().removePrefix("@")}\n")
    }

    fun delayBot(botId: String, seconds: Long, addOnTop: Boolean = false, batchId: String = "") {
        val now = System.currentTimeMillis() / 1000L
        val safeSeconds = seconds.coerceAtLeast(60L)
        val targetBatch = batchId.trim()
        val dir = File(FarmPaths.botsDir, botId)
        val batches = readBatchesForBot(botId, dir)
        val matching = if (targetBatch.isNotEmpty()) batches.filter { it.id == targetBatch } else batches
        matching.forEach { b ->
            val target = if (addOnTop) {
                maxOf(now, b.nextTargetEpoch) + safeSeconds
            } else {
                now + safeSeconds
            }
            writeTextAtomic(File(FarmPaths.timersDir, "target_${botId}_${b.id}.txt"), "$target\n")
        }
    }

    fun addBot(
        name: String,
        icon: String,
        domain: String,
        command: String,
        intervalSec: Long,
        xCount: Int,
        type: String,
        timeHhMm: String,
        remaining: Int,
        explicitBatches: List<BotBatch>? = null
    ): String {
        FarmPaths.ensureDirectories()
        val ids = getQueueOrder().mapNotNull { it.toIntOrNull() }
        val nextId = maxOf(3, ids.maxOrNull() ?: 3) + 1
        val idStr = nextId.toString()
        val dir = File(FarmPaths.botsDir, idStr)
        dir.mkdirs()
        writeTextAtomic(File(dir, "name.txt"), "${name.trim()}\n")
        writeTextAtomic(File(dir, "icon.txt"), "${icon.trim().ifEmpty { "🤖" }}\n")
        writeTextAtomic(File(dir, "domain.txt"), "${domain.trim().removePrefix("@")}\n")
        writeTextAtomic(File(dir, "enabled.txt"), "1\n")
        writeTextAtomic(File(dir, "upgradeable.txt"), "1\n")
        writeTextAtomic(File(dir, "stock.txt"), "0\n")

        val batchesToSave = if (!explicitBatches.isNullOrEmpty()) {
            explicitBatches.mapIndexed { idx, rawB ->
                val normType = if (rawB.type == "time") "time" else "interval"
                val normTime = if (normType == "time") (FarmScheduleFormat.parseTimeFlexible(rawB.timeHhMm) ?: "12:00") else ""
                val normInterval = if (normType == "time") 0L else rawB.intervalSec.coerceAtLeast(60L)
                BotBatch(
                    id = "b${idx + 1}",
                    intervalSec = normInterval,
                    xCount = rawB.xCount.coerceAtLeast(1),
                    command = rawB.command.trim().ifEmpty { "/start" },
                    type = normType,
                    timeHhMm = normTime,
                    remaining = rawB.remaining.coerceAtLeast(0),
                    nextTargetEpoch = 0L
                )
            }
        } else {
            val normType = if (type == "time") "time" else "interval"
            val normTime = if (normType == "time") (FarmScheduleFormat.parseTimeFlexible(timeHhMm) ?: "12:00") else ""
            val normInterval = if (normType == "time") 0L else intervalSec.coerceAtLeast(60L)
            listOf(
                BotBatch(
                    id = "b1",
                    intervalSec = normInterval,
                    xCount = xCount.coerceAtLeast(1),
                    command = command.trim().ifEmpty { "/start" },
                    type = normType,
                    timeHhMm = normTime,
                    remaining = remaining.coerceAtLeast(0),
                    nextTargetEpoch = 0L
                )
            )
        }

        val first = batchesToSave.first()
        writeTextAtomic(File(dir, "cmd.txt"), "${first.command}\n")
        writeTextAtomic(File(dir, "interval.txt"), "${first.intervalSec.coerceAtLeast(60L)}\n")
        val content = batchesToSave.joinToString("\n") { b ->
            "${b.id}|${b.intervalSec}|${b.xCount}|${b.command}|${b.type}|${b.timeHhMm}|${b.remaining}"
        } + "\n"
        writeTextAtomic(File(dir, "batches.txt"), content)

        val nowSec = System.currentTimeMillis() / 1000L
        batchesToSave.forEach { b ->
            val targetSec = if (b.type == "time") {
                FarmScheduleFormat.nextTimeOccurrenceEpoch(b.timeHhMm, nowSec)
            } else {
                nowSec + b.intervalSec
            }
            writeTextAtomic(File(FarmPaths.timersDir, "target_${idStr}_${b.id}.txt"), "$targetSec\n")
        }

        val q = (getQueueOrder() + idStr).distinct()
        writeTextAtomic(FarmPaths.queueFile, q.joinToString(" ") + "\n")
        enqueueScriptCommand("reset_bot", idStr)
        return idStr
    }

    fun deleteBot(botId: String) {
        val dir = File(FarmPaths.botsDir, botId)
        val stock = readText(File(dir, "stock.txt"), if (botId in listOf("1", "2", "3")) "1" else "0") == "1"
        if (stock) {
            writeTextAtomic(File(FarmPaths.stateDir, "stock_removed_$botId.txt"), "1\n")
        }
        dir.deleteRecursively()
        FarmPaths.timersDir.listFiles()?.filter { it.name.startsWith("target_${botId}_") || it.name == "target_${botId}.txt" }
            ?.forEach { it.delete() }
        val q = getQueueOrder().filter { it != botId }
        writeTextAtomic(FarmPaths.queueFile, q.joinToString(" ") + "\n")
    }

    fun addOrUpdateBatch(botId: String, batchId: String?, command: String, intervalSec: Long, xCount: Int, type: String, timeHhMm: String, remaining: Int) {
        val dir = File(FarmPaths.botsDir, botId)
        if (!dir.exists()) return
        val existing = readBatchesForBot(botId, dir).toMutableList()
        val targetId = if (batchId.isNullOrBlank()) {
            val maxN = existing.mapNotNull { it.id.removePrefix("b").toIntOrNull() }.maxOrNull() ?: 0
            "b${maxN + 1}"
        } else batchId
        val normType = if (type == "time") "time" else "interval"
        val normTime = if (normType == "time") (FarmScheduleFormat.parseTimeFlexible(timeHhMm) ?: "12:00") else ""
        val normInterval = if (normType == "time") 0L else intervalSec.coerceAtLeast(60L)
        val newBatch = BotBatch(
            id = targetId,
            intervalSec = normInterval,
            xCount = xCount.coerceAtLeast(1),
            command = command.trim().ifEmpty { "/start" },
            type = normType,
            timeHhMm = normTime,
            remaining = remaining.coerceAtLeast(0),
            nextTargetEpoch = 0L
        )
        val idx = existing.indexOfFirst { it.id == targetId }
        if (idx >= 0) existing[idx] = newBatch else existing.add(newBatch)
        val content = existing.joinToString("\n") { b ->
            "${b.id}|${b.intervalSec}|${b.xCount}|${b.command}|${b.type}|${b.timeHhMm}|${b.remaining}"
        } + "\n"
        writeTextAtomic(File(dir, "batches.txt"), content)
        val nowSec = System.currentTimeMillis() / 1000L
        val targetSec = if (normType == "time") {
            FarmScheduleFormat.nextTimeOccurrenceEpoch(normTime, nowSec)
        } else {
            nowSec + normInterval
        }
        writeTextAtomic(File(FarmPaths.timersDir, "target_${botId}_${targetId}.txt"), "$targetSec\n")
        existing.firstOrNull()?.let { first ->
            writeTextAtomic(File(dir, "interval.txt"), "${first.intervalSec.coerceAtLeast(60L)}\n")
            writeTextAtomic(File(dir, "cmd.txt"), "${first.command}\n")
        }
        enqueueScriptCommand("reset_batch", botId, targetId)
    }

    fun deleteBatch(botId: String, batchId: String) {
        val dir = File(FarmPaths.botsDir, botId)
        if (!dir.exists()) return
        val remaining = readBatchesForBot(botId, dir).filter { it.id != batchId }
        if (remaining.isEmpty()) return // keep at least 1 batch
        val content = remaining.joinToString("\n") { b ->
            "${b.id}|${b.intervalSec}|${b.xCount}|${b.command}|${b.type}|${b.timeHhMm}|${b.remaining}"
        } + "\n"
        writeTextAtomic(File(dir, "batches.txt"), content)
        File(FarmPaths.timersDir, "target_${botId}_${batchId}.txt").delete()
    }

    fun setAutostart(enabled: Boolean, intervalSec: Long) {
        FarmPaths.ensureDirectories()
        writeTextAtomic(FarmPaths.autostartEnabledFile, if (enabled) "1\n" else "0\n")
        writeTextAtomic(FarmPaths.autostartIntervalFile, "${intervalSec.coerceAtLeast(60L)}\n")
    }

    fun setScreenSleep(enabled: Boolean, delaySec: Int) {
        FarmPaths.ensureDirectories()
        writeTextAtomic(FarmPaths.screenOffEnabledFile, if (enabled) "1\n" else "0\n")
        writeTextAtomic(FarmPaths.screenOffDelayFile, "${delaySec.coerceIn(1, 3600)}\n")
    }

    fun setReportInterval(intervalSec: Long) {
        FarmPaths.ensureDirectories()
        writeTextAtomic(FarmPaths.reportIntervalFile, "${intervalSec.coerceAtLeast(60L)}\n")
        enqueueScriptCommand("reload_config")
    }

    private fun truncateLogFile(file: File) {
        try {
            file.parentFile?.mkdirs()
            if (file.exists()) {
                java.io.FileOutputStream(file, false).use { it.write(ByteArray(0)) }
            } else {
                writeTextAtomic(file, "")
            }
        } catch (_: Throwable) {
        }
        if (prefs.role == DeviceRole.FARM) {
            val safePath = file.absolutePath.replace("'", "'\\''")
            RootShell.exec(": > '$safePath' 2>/dev/null || rm -f '$safePath' 2>/dev/null", 3L)
        }
    }

    fun clearLogs(which: String) {
        when (which) {
            "crash" -> {
                truncateLogFile(FarmPaths.crashLogFile)
                truncateLogFile(FarmPaths.verboseLogFile)
            }
            "macro" -> {
                truncateLogFile(FarmPaths.macroLogFile)
                truncateLogFile(FarmPaths.macroReportFile)
            }
            "verbose" -> truncateLogFile(FarmPaths.verboseLogFile)
            "events" -> truncateLogFile(FarmPaths.appEventsFile)
        }
    }

    fun readEvents(maxCount: Int = 60): List<FarmEvent> {
        val f = FarmPaths.appEventsFile
        if (!f.exists() || !f.canRead()) return emptyList()
        return try {
            f.readLines(Charsets.UTF_8)
                .takeLast(maxCount)
                .mapNotNull { line ->
                    if (line.isBlank()) return@mapNotNull null
                    try {
                        val obj = JSONObject(line)
                        val ts = obj.optLong("ts", 0L)
                        val explicitId = obj.optLong("id", 0L)
                        val stableId = if (explicitId > 0L) explicitId else ts * 1000L + (kotlin.math.abs(line.hashCode()) % 1000)
                        FarmEvent(
                            id = stableId,
                            tsEpoch = ts,
                            severity = Severity.parse(obj.optString("sev")),
                            code = obj.optString("code", "EVT"),
                            title = obj.optString("title", ""),
                            message = obj.optString("msg", "")
                        )
                    } catch (_: Throwable) {
                        null
                    }
                }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun readVersions(): List<VersionItem> {
        val dir = FarmPaths.versionsDir
        if (!dir.exists()) return emptyList()
        val files = dir.listFiles { f -> f.isFile && (f.name.endsWith(".txt") || f.name.endsWith(".sh")) }
            ?.sortedByDescending { it.lastModified() }
            ?: return emptyList()
        return files.mapIndexed { idx, file ->
            var ver = file.nameWithoutExtension
            var date = ""
            try {
                file.bufferedReader().use { r ->
                    repeat(20) {
                        val l = r.readLine() ?: return@repeat
                        if (l.startsWith("FARM_VERSION=")) {
                            ver = l.substringAfter("=").trim().trim('"', '\'')
                        } else if (l.startsWith("# FARM_META")) {
                            val d = Regex("\\|date=([^|]+)").find(l)?.groupValues?.getOrNull(1)
                            if (!d.isNullOrBlank()) date = d
                        }
                    }
                }
            } catch (_: Throwable) {
            }
            VersionItem(idx + 1, file.name, ver, date, file.length())
        }
    }

    fun syncBundledV303ScriptIfUpdated(): Boolean {
        return try {
            FarmPaths.ensureDirectories()
            val bundled = context.assets.open("farm/farm_V3.03.100.txt").bufferedReader().use { it.readText() }
            val existingV303 = if (FarmPaths.v303ScriptFile.exists()) {
                try { FarmPaths.v303ScriptFile.readText(Charsets.UTF_8) } catch (_: Throwable) { "" }
            } else ""
            if (existingV303 != bundled) {
                writeTextAtomic(FarmPaths.v303ScriptFile, bundled)
            }
            val currentExists = FarmPaths.currentScriptFile.exists()
            val currentTxt = if (currentExists) {
                try { FarmPaths.currentScriptFile.readText(Charsets.UTF_8) } catch (_: Throwable) { "" }
            } else ""
            val isBundledV303 = !currentExists || currentTxt.contains("FARM_VERSION=\"V3.03.100\"")
            if (isBundledV303 && currentTxt != bundled) {
                writeTextAtomic(FarmPaths.currentScriptFile, bundled)
                RootShell.exec(
                    "chmod 755 '${FarmPaths.v303ScriptFile.absolutePath}' '${FarmPaths.currentScriptFile.absolutePath}' 2>/dev/null; " +
                        "if [ -d /data/data/com.termux/files/home ]; then cp -f '${FarmPaths.v303ScriptFile.absolutePath}' /data/data/com.termux/files/home/farm_root.txt && chmod 700 /data/data/com.termux/files/home/farm_root.txt; fi",
                    6L
                )
                ALogger.log("CORE-SYNC", "Updated farm_current.txt from bundled V3.03.100 asset")
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun installOrRestoreScript(): Pair<Boolean, String> {
        return try {
            FarmPaths.ensureDirectories()
            val content = context.assets.open("farm/farm_V3.03.100.txt").bufferedReader().use { it.readText() }
            writeTextAtomic(FarmPaths.v303ScriptFile, content)
            writeTextAtomic(FarmPaths.currentScriptFile, content)
            RootShell.exec(
                "chmod 755 '${FarmPaths.v303ScriptFile.absolutePath}' '${FarmPaths.currentScriptFile.absolutePath}' 2>/dev/null; " +
                    "if [ -d /data/data/com.termux/files/home ]; then cp -f '${FarmPaths.v303ScriptFile.absolutePath}' /data/data/com.termux/files/home/farm_root.txt && chmod 700 /data/data/com.termux/files/home/farm_root.txt; fi",
                6L
            )
            true to "Скрипт FARM-ROOT V3.03.100 установлен в ${FarmPaths.currentScriptFile.absolutePath}"
        } catch (t: Throwable) {
            false to "Ошибка установки скрипта: ${t.message}"
        }
    }

    fun validateAndInstallCustomScript(fileName: String, content: String): Pair<Boolean, String> {
        if (content.isBlank() || content.length < 500) {
            return false to "Файл пустой или слишком маленький и не является скриптом FARM-ROOT."
        }
        if (content.length > 4 * 1024 * 1024) {
            return false to "Файл слишком большой (> 4 МБ)."
        }

        val verLineMatch = Regex("""FARM_VERSION=["']?([^"'\r\n]+)["']?""").find(content)
        val detectedVer = verLineMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (detectedVer.isEmpty()) {
            return false to "В файле не найдена строка версии FARM_VERSION=... Загрузка отклонена."
        }

        val verNums = Regex("""[Vv]?(\d+)\.(\d+)(?:\.(\d+))?(?:\.(\d+))?""").find(detectedVer)
        val major = verNums?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val minor = verNums?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        if (major < 3 || (major == 3 && minor < 3)) {
            return false to "Устаревшая версия скрипта ($detectedVer). Это приложение требует скрипт не ниже V3.03.x с поддержкой моста."
        }

        val requiredMarkers = listOf("APP_CMD_DIR", "APP_EVENTS_FILE", "process_app_commands", "emit_app_event")
        val missingMarkers = requiredMarkers.filter { !content.contains(it) }
        if (missingMarkers.isNotEmpty()) {
            return false to "Скрипт $detectedVer не совместим с приложением (отсутствуют: ${missingMarkers.joinToString(", ")})."
        }

        return try {
            FarmPaths.ensureDirectories()
            val cleanName = fileName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                .ifBlank { "farm_${detectedVer}.txt" }
                .let { if (it.endsWith(".txt") || it.endsWith(".sh")) it else "$it.txt" }
            val tmpFile = File(FarmPaths.stateDir, ".upload_check.tmp")
            writeTextReliable(tmpFile, content)
            if (!tmpFile.exists() || tmpFile.length() == 0L) {
                return false to "Не удалось записать временный файл на /sdcard."
            }

            // Verify shell syntax using bash -n (prefer Termux bash) before replacing current script
            val synCmd = "B=/data/data/com.termux/files/usr/bin/bash; [ -x \"\$B\" ] || B=\$(command -v bash 2>/dev/null || command -v sh); " +
                "\"\$B\" -n '${tmpFile.absolutePath}' 2>&1 && echo SYNTAX_OK"
            val synRes = RootShell.exec(synCmd, 8L)
            if (synRes.ok && !synRes.stdout.contains("SYNTAX_OK") && synRes.stdout.isNotBlank()) {
                tmpFile.delete()
                return false to "Синтаксическая ошибка в скрипте:\n${synRes.stdout.take(180)}"
            }
            tmpFile.delete()

            val targetFile = File(FarmPaths.versionsDir, cleanName)
            writeTextReliable(targetFile, content)
            writeTextReliable(FarmPaths.currentScriptFile, content)
            if (!targetFile.exists() || !FarmPaths.currentScriptFile.exists()) {
                return false to "Не удалось сохранить скрипт в ${FarmPaths.versionsDir.absolutePath}"
            }

            RootShell.exec(
                "chmod 755 '${targetFile.absolutePath}' '${FarmPaths.currentScriptFile.absolutePath}' 2>/dev/null; " +
                    "if [ -d /data/data/com.termux/files/home ]; then cp -f '${FarmPaths.currentScriptFile.absolutePath}' /data/data/com.termux/files/home/farm_root.txt && chmod 700 /data/data/com.termux/files/home/farm_root.txt; fi",
                6L
            )

            val hb = readText(FarmPaths.heartbeatFile).toLongOrNull() ?: 0L
            val wasRunning = hb > 0L && (System.currentTimeMillis() / 1000L - hb) < 75L
            if (wasRunning) {
                stopFarmScript()
                Thread.sleep(350)
                startFarmScript()
            }
            ALogger.log("UPDATE", "Installed custom script $cleanName ($detectedVer), restarted=$wasRunning")
            true to "Скрипт $detectedVer ($cleanName) проверен и установлен"
        } catch (t: Throwable) {
            false to "Ошибка загрузки скрипта: ${t.message}"
        }
    }

    fun checkAndInstallDependencies(): Pair<Boolean, String> {
        val sb = StringBuilder()
        val (hasRoot, rootMgr) = RootShell.checkRoot()
        sb.appendLine("Root: ${if (hasRoot) "OK ($rootMgr)" else "не обнаружен"}")
        if (!hasRoot) {
            sb.appendLine("Для установки зависимостей Termux и запуска скрипта требуются root-права.")
            return false to sb.toString().trim()
        }
        val checkCmd = "export PATH=/data/data/com.termux/files/usr/bin:/system/bin:\$PATH; " +
            "for d in bash curl jq timeout; do command -v \$d >/dev/null 2>&1 && echo \"OK:\$d\" || echo \"MISS:\$d\"; done"
        val res = RootShell.exec(checkCmd, 8L)
        sb.appendLine(res.stdout.ifEmpty { res.stderr })

        val missing = res.stdout.lines().filter { it.startsWith("MISS:") }.map { it.removePrefix("MISS:") }
        if (missing.isNotEmpty()) {
            val pkgs = missing.map { if (it == "timeout") "coreutils" else it }.distinct().joinToString(" ")
            sb.appendLine("Установка отсутствующих пакетов Termux: $pkgs ...")
            val installCmd = "TUID=\$(stat -c %u /data/data/com.termux/files/usr 2>/dev/null); " +
                "if [ -n \"\$TUID\" ] && [ -d /data/data/com.termux/files/usr ]; then " +
                "su \$TUID -c \"PATH=/data/data/com.termux/files/usr/bin:/system/bin PREFIX=/data/data/com.termux/files/usr HOME=/data/data/com.termux/files/home pkg update -y && PATH=/data/data/com.termux/files/usr/bin:/system/bin PREFIX=/data/data/com.termux/files/usr HOME=/data/data/com.termux/files/home pkg install -y $pkgs\"; " +
                "fi"
            val instRes = RootShell.exec(installCmd, 60L)
            sb.appendLine(instRes.stdout.lines().takeLast(6).joinToString("\n"))
        }

        val script = if (FarmPaths.currentScriptFile.exists()) FarmPaths.currentScriptFile else FarmPaths.v303ScriptFile
        if (!script.exists()) {
            val (_, msg) = installOrRestoreScript()
            sb.appendLine(msg)
        }
        val testCmd = "PATH=/data/data/com.termux/files/usr/bin:/system/bin:\$PATH HOME=/data/data/com.termux/files/home FARM_NONINTERACTIVE=1 /data/data/com.termux/files/usr/bin/bash '${FarmPaths.currentScriptFile.absolutePath}' --selftest"
        val testRes = RootShell.exec(testCmd, 20L)
        sb.appendLine("--- Selftest (rc=${testRes.exitCode}) ---")
        sb.appendLine(testRes.stdout.ifEmpty { testRes.stderr })
        return (testRes.exitCode == 0) to sb.toString().trim()
    }

    fun startFarmScript(): Pair<Boolean, String> {
        if (!FarmPaths.currentScriptFile.exists()) {
            installOrRestoreScript()
        }
        val scriptPath = FarmPaths.currentScriptFile.absolutePath
        val logPath = File(FarmPaths.logsDir, "app_launch.log").absolutePath
        FarmPaths.ensureDirectories()
        val cmd = "nohup env PATH=/data/data/com.termux/files/usr/bin:/system/bin:/system/xbin " +
            "HOME=/data/data/com.termux/files/home FARM_NONINTERACTIVE=1 " +
            "/data/data/com.termux/files/usr/bin/bash '$scriptPath' >'$logPath' 2>&1 </dev/null &"
        val res = RootShell.exec(cmd, 5L)
        return if (res.ok) {
            true to "Скрипт запущен в фоне"
        } else {
            false to "Не удалось запустить скрипт (проверьте root): ${res.stderr}"
        }
    }

    fun stopFarmScript(): Pair<Boolean, String> {
        val res = RootShell.exec("pkill -9 -f 'farm_current|farm_V3|farm_root' 2>/dev/null; true", 5L)
        return res.ok to "Процесс скрипта остановлен"
    }

    fun recordLocalEvent(ev: FarmEvent) {
        try {
            FarmPaths.ensureDirectories()
            val line = JSONObject()
                .put("id", ev.id)
                .put("ts", ev.tsEpoch)
                .put("sev", ev.severity.name)
                .put("code", ev.code)
                .put("title", ev.title)
                .put("msg", ev.message)
                .toString()
            FarmPaths.appEventsFile.appendText("$line\n", Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    private fun appendLocalEvent(sev: Severity, code: String, title: String, msg: String) {
        try {
            FarmPaths.ensureDirectories()
            val nowSec = System.currentTimeMillis() / 1000L
            val eid = nowSec * 1000L + (System.currentTimeMillis() % 1000L)
            val line = JSONObject()
                .put("id", eid)
                .put("ts", nowSec)
                .put("sev", sev.name)
                .put("code", code)
                .put("title", title)
                .put("msg", msg)
                .toString()
            FarmPaths.appEventsFile.appendText("$line\n", Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    private val vpnLock = Any()
    private val vpnIfaceRegex = Regex("^(tun|ppp|wg)\\d+$")

    fun isHappVpnEnabled(): Boolean {
        return try {
            val v = if (FarmPaths.happVpnEnabledFile.exists()) {
                FarmPaths.happVpnEnabledFile.readText(Charsets.UTF_8).trim()
            } else ""
            v != "0"
        } catch (_: Throwable) {
            true
        }
    }

    fun autoHealHappVpnIfNeeded(reason: String, minCooldownSec: Long = 35L): Boolean {
        if (prefs.role != DeviceRole.FARM || !prefs.onboardingDone) return false
        if (!isHappVpnEnabled()) return false
        val paused = FarmPaths.pauseFile.exists() || FarmPaths.adminPausedFile.exists()
        if (paused) return false
        if (FarmPaths.runningLockFile.exists()) {
            val age = System.currentTimeMillis() - FarmPaths.runningLockFile.lastModified()
            if (age in 0..90_000L) return false
        }
        if (isHappVpnActive(allowRootFallback = true)) return true
        val nowSec = System.currentTimeMillis() / 1000L
        val lastSec = try {
            FarmPaths.vpnLastReconnectTsFile.takeIf { it.exists() }
                ?.readText(Charsets.UTF_8)?.trim()?.toLongOrNull() ?: 0L
        } catch (_: Throwable) { 0L }
        if (nowSec - lastSec < minCooldownSec) return false
        ALogger.log("HAPP-AUTO", "Auto-reconnect triggered: $reason (age=${nowSec - lastSec}s)")
        appendLocalEvent(Severity.INFO, "VPN", "Автовключение Happ VPN", reason)
        return runHappVpnTaps(1, returnToApp = true).first
    }

    fun isHappVpnActive(allowRootFallback: Boolean = false): Boolean {
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            if (ifaces != null) {
                for (ni in ifaces) {
                    if (ni.isUp && vpnIfaceRegex.matches(ni.name.orEmpty())) {
                        return true
                    }
                }
            }
        } catch (_: Throwable) {
        }
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                @Suppress("DEPRECATION")
                for (net in cm.allNetworks) {
                    val caps = cm.getNetworkCapabilities(net)
                    val ifName = cm.getLinkProperties(net)?.interfaceName.orEmpty()
                    if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true &&
                        vpnIfaceRegex.matches(ifName)
                    ) {
                        return true
                    }
                }
            }
        } catch (_: Throwable) {
        }
        if (allowRootFallback && prefs.role == DeviceRole.FARM) {
            val res = RootShell.exec("grep -Eq '^[[:space:]]*(tun|ppp|wg)[0-9]+:' /proc/net/dev && echo TUN_UP", 3L)
            if (res.ok && res.stdout.contains("TUN_UP")) return true
        }
        return false
    }

    /**
     * Reads Happ screen capture button circle pixel color.
     * Measured on Happ UI: OFF = dark blue (B~125..135), ON = bright purple/blue (B~225..235).
     * Returns null if screenshot unavailable, true if bright/ON, false if dark/OFF.
     */
    private fun isHappButtonLitByScreenshot(): Boolean? {
        val shotFile = File(FarmPaths.stateDir, ".happ_btn_chk.png")
        return try {
            FarmPaths.ensureDirectories()
            val safe = shotFile.absolutePath.replace("'", "'\\''")
            val res = RootShell.exec("screencap -p '$safe' 2>/dev/null && echo OK", 5L)
            if (!res.ok || !res.stdout.contains("OK") || !shotFile.exists() || shotFile.length() < 1000L) {
                null
            } else {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                val bmp = BitmapFactory.decodeFile(shotFile.absolutePath, opts) ?: return null
                try {
                    val x = (bmp.width * 0.50f).toInt().coerceIn(0, bmp.width - 1)
                    // Sample lower and upper clear ring points of Happ power button (avoiding center power icon/timer text)
                    val y1 = (bmp.height * 0.270f).toInt().coerceIn(0, bmp.height - 1)
                    val y2 = (bmp.height * 0.233f).toInt().coerceIn(0, bmp.height - 1)
                    val p1 = bmp.getPixel(x, y1)
                    val p2 = bmp.getPixel(x, y2)
                    val bAvg = (AndroidColor.blue(p1) + AndroidColor.blue(p2)) / 2
                    val rAvg = (AndroidColor.red(p1) + AndroidColor.red(p2)) / 2
                    bAvg >= 175 && (bAvg - rAvg) >= 95
                } finally {
                    bmp.recycle()
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            try { shotFile.delete() } catch (_: Throwable) {}
        }
    }

    private fun isHappConfirmedOn(): Boolean {
        val tun = isHappVpnActive()
        val btn = isHappButtonLitByScreenshot()
        return if (btn != null) tun && btn else tun
    }

    private fun waitForVpnState(targetOn: Boolean, timeoutMs: Long, checkScreenshot: Boolean = false): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val state = if (checkScreenshot) isHappConfirmedOn() else isHappVpnActive(allowRootFallback = true)
            if (state == targetOn) return true
            try {
                Thread.sleep(900L)
            } catch (_: InterruptedException) {
                break
            }
        }
        return (if (checkScreenshot) isHappConfirmedOn() else isHappVpnActive(allowRootFallback = true)) == targetOn
    }

    private fun tapHappPowerOnce() {
        val cmd = buildString {
            append("input keyevent 224 >/dev/null 2>&1 || true; ")
            append("wm dismiss-keyguard >/dev/null 2>&1 || true; ")
            append("SZ=\$(wm size 2>/dev/null | grep -o '[0-9]*x[0-9]*' | tail -n1); ")
            append("W=\$(echo \"\$SZ\" | cut -dx -f1); H=\$(echo \"\$SZ\" | cut -dx -f2); ")
            append("[ -z \"\$W\" ] && W=1080; [ -z \"\$H\" ] && H=2400; ")
            append("TX=\$((W / 2)); TY=\$((H * 21 / 100)); ")
            append("input tap \$TX \$TY >/dev/null 2>&1")
        }
        RootShell.exec(cmd, 8L)
    }

    private fun openHappApp() {
        RootShell.exec(
            "input keyevent 224 >/dev/null 2>&1 || true; " +
                "wm dismiss-keyguard >/dev/null 2>&1 || true; " +
                "sleep 0.5; " +
                "am start -n com.happproxy/.feature.main.MainActivity >/dev/null 2>&1 || " +
                "monkey -p com.happproxy -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; " +
                "sleep 2.4",
            10L
        )
    }

    fun runHappVpnTaps(taps: Int, returnToApp: Boolean = true): Pair<Boolean, String> = synchronized(vpnLock) {
        val (hasRoot, _) = RootShell.checkRoot()
        if (!hasRoot) {
            ALogger.log("HAPP", "Aborted: root unavailable")
            return@synchronized false to "Для управления Happ VPN требуются root-права"
        }
        val cleanTaps = taps.coerceIn(1, 2)
        ALogger.log("HAPP", "Start runHappVpnTaps(taps=$cleanTaps) initTun=${isHappVpnActive(true)}")

        if (cleanTaps == 1 && isHappVpnActive(allowRootFallback = true)) {
            appendLocalEvent(Severity.INFO, "VPN_BOOT", "Happ VPN уже активен", "Туннель tun0 активен — нажатие не требуется")
            ALogger.log("HAPP", "Skip tap: tun0 already UP")
            return@synchronized true to "Happ VPN уже включён"
        }
        try {
            writeTextAtomic(FarmPaths.vpnLastReconnectTsFile, "${System.currentTimeMillis() / 1000L}\n")
        } catch (_: Throwable) {
        }

        openHappApp()
        val btnBefore = isHappButtonLitByScreenshot()
        val tunBefore = isHappVpnActive(allowRootFallback = true)
        val initiallyOn = tunBefore || (btnBefore == true)
        ALogger.log("HAPP", "Happ opened: tunBefore=$tunBefore btnLit=$btnBefore initiallyOn=$initiallyOn")

        var finalOn: Boolean
        if (cleanTaps == 1) {
            if (initiallyOn) {
                finalOn = isHappVpnActive(allowRootFallback = true)
                if (!finalOn) {
                    tapHappPowerOnce()
                    waitForVpnState(true, 6500L, checkScreenshot = true)
                    finalOn = isHappVpnActive(allowRootFallback = true)
                }
            } else {
                tapHappPowerOnce()
                waitForVpnState(true, 6500L, checkScreenshot = true)
                finalOn = isHappVpnActive(allowRootFallback = true)
                if (!finalOn && isHappButtonLitByScreenshot() != true) {
                    ALogger.log("HAPP", "Boot fallback 2nd tap because tun/btn not ON yet")
                    tapHappPowerOnce()
                    waitForVpnState(true, 5000L, checkScreenshot = true)
                    finalOn = isHappVpnActive(allowRootFallback = true)
                }
            }
        } else if (!initiallyOn) {
            // Currently OFF -> 1 tap to turn ON (verify tunnel + button color)
            tapHappPowerOnce()
            waitForVpnState(true, 6500L, checkScreenshot = true)
            finalOn = isHappVpnActive(allowRootFallback = true)
            if (!finalOn && isHappButtonLitByScreenshot() != true) {
                tapHappPowerOnce()
                waitForVpnState(true, 5000L, checkScreenshot = true)
                finalOn = isHappVpnActive(allowRootFallback = true)
            }
        } else {
            // Currently ON -> tap OFF, verify tunnel drops & button darkens, then tap ON & verify tunnel + bright button
            tapHappPowerOnce()
            waitForVpnState(false, 5000L, checkScreenshot = false)
            try { Thread.sleep(1200L) } catch (_: InterruptedException) {}
            if (isHappVpnActive(allowRootFallback = true) || isHappButtonLitByScreenshot() == true) {
                ALogger.log("HAPP", "Still ON after 1st tap -> retry disconnect tap")
                tapHappPowerOnce()
                waitForVpnState(false, 4000L, checkScreenshot = false)
                try { Thread.sleep(1000L) } catch (_: InterruptedException) {}
            }
            tapHappPowerOnce()
            waitForVpnState(true, 6500L, checkScreenshot = true)
            finalOn = isHappVpnActive(allowRootFallback = true)
            if (!finalOn && isHappButtonLitByScreenshot() != true) {
                ALogger.log("HAPP", "Still OFF after reconnect tap -> fallback tap")
                tapHappPowerOnce()
                waitForVpnState(true, 5000L, checkScreenshot = true)
                finalOn = isHappVpnActive(allowRootFallback = true)
            }
        }

        if (!finalOn) {
            ALogger.log("HAPP", "Fallback: force-stop com.happproxy and relaunch")
            RootShell.exec("am force-stop com.happproxy >/dev/null 2>&1 || true", 4L)
            try { Thread.sleep(1200L) } catch (_: InterruptedException) {}
            openHappApp()
            if (isHappVpnActive(allowRootFallback = true)) {
                finalOn = true
            } else {
                tapHappPowerOnce()
                waitForVpnState(true, 6500L, checkScreenshot = true)
                finalOn = isHappVpnActive(allowRootFallback = true)
            }
        }

        if (finalOn) {
            try { Thread.sleep(1500L) } catch (_: InterruptedException) {}
        }

        val btnFinal = isHappButtonLitByScreenshot()
        RootShell.exec(
            "rm -f '${FarmPaths.stateDir.absolutePath}/net_check_cache.txt' '${FarmPaths.stateDir.absolutePath}/net_check_ts.txt' 2>/dev/null" +
                if (returnToApp) "; am start -n com.lks.farmroot/.MainActivity >/dev/null 2>&1 || true" else "",
            6L
        )
        ALogger.log("HAPP", "Finished runHappVpnTaps finalOn=$finalOn btnFinal=$btnFinal")

        val code = if (cleanTaps == 1) (if (finalOn) "VPN_BOOT" else "VPN_ERR") else (if (finalOn) "VPN" else "VPN_ERR")
        val title = when {
            finalOn && cleanTaps == 1 -> "Happ VPN включён"
            finalOn -> "Happ VPN переподключён"
            else -> "Happ VPN не подключился"
        }
        val detail = if (finalOn) "Туннель и кнопка Happ проверены: активен" else "Туннель tun0 не поднялся после проверки"
        appendLocalEvent(if (finalOn) Severity.INFO else Severity.HIGH, code, title, detail)
        return@synchronized finalOn to title
    }

    fun rebootUiOnly(): Pair<Boolean, String> {
        appendLocalEvent(Severity.INFO, "REBOOT_UI", "Перезагрузка UI", "Перезапуск приложения через 2с (движок работает)")
        val (hasRoot, _) = RootShell.checkRoot()
        if (hasRoot) {
            FarmPaths.ensureDirectories()
            val shFile = File(FarmPaths.stateDir, ".relaunch_ui.sh")
            val scriptBody = buildString {
                appendLine("#!/system/bin/sh")
                appendLine("echo \$\$ > /sys/fs/cgroup/cgroup.procs 2>/dev/null || true")
                appendLine("echo \$\$ > /dev/cpuctl/cgroup.procs 2>/dev/null || true")
                appendLine("echo \$\$ > /dev/cpuset/cgroup.procs 2>/dev/null || true")
                appendLine("sleep 0.5")
                appendLine("am force-stop com.lks.farmroot >/dev/null 2>&1 || true")
                appendLine("sleep 2")
                appendLine("am start -n com.lks.farmroot/.MainActivity >/dev/null 2>&1 || true")
            }
            writeTextAtomic(shFile, scriptBody)
            RootShell.exec(
                "chmod 755 '${shFile.absolutePath}' 2>/dev/null; nohup /system/bin/sh '${shFile.absolutePath}' >/dev/null 2>&1 </dev/null &",
                4L
            )
            return true to "Перезагрузка UI (движок остаётся активным)..."
        }
        return try {
            val i = Intent(context, RelaunchService::class.java).apply {
                putExtra(RelaunchService.EXTRA_MAIN_PID, Process.myPid())
                putExtra(RelaunchService.EXTRA_DELAY_MS, 2000L)
            }
            context.startService(i)
            true to "Перезапуск приложения через 2 сек..."
        } catch (t: Throwable) {
            false to "Не удалось перезапустить UI: ${t.message}"
        }
    }

    fun rebootSoft(): Pair<Boolean, String> {
        val (hasRoot, _) = RootShell.checkRoot()
        if (!hasRoot) return false to "Для перезапуска движка требуются root-права"
        appendLocalEvent(Severity.HIGH, "REBOOT_SOFT", "Полная мягкая перезагрузка", "Перезапуск приложения и движка через 2с")
        FarmPaths.ensureDirectories()
        if (!FarmPaths.currentScriptFile.exists()) {
            installOrRestoreScript()
        }
        val shFile = File(FarmPaths.stateDir, ".relaunch_soft.sh")
        val scriptPath = FarmPaths.currentScriptFile.absolutePath
        val logPath = File(FarmPaths.logsDir, "app_launch.log").absolutePath
        val scriptBody = buildString {
            appendLine("#!/system/bin/sh")
            appendLine("echo \$\$ > /sys/fs/cgroup/cgroup.procs 2>/dev/null || true")
            appendLine("echo \$\$ > /dev/cpuctl/cgroup.procs 2>/dev/null || true")
            appendLine("echo \$\$ > /dev/cpuset/cgroup.procs 2>/dev/null || true")
            appendLine("sleep 0.5")
            appendLine("pkill -9 -f 'farm_current|farm_V3|farm_root' >/dev/null 2>&1 || true")
            appendLine("am force-stop com.lks.farmroot >/dev/null 2>&1 || true")
            appendLine("sleep 2")
            appendLine("am start -n com.lks.farmroot/.MainActivity >/dev/null 2>&1 || true")
            appendLine("nohup env PATH=/data/data/com.termux/files/usr/bin:/system/bin:/system/xbin HOME=/data/data/com.termux/files/home FARM_NONINTERACTIVE=1 /data/data/com.termux/files/usr/bin/bash '$scriptPath' >'$logPath' 2>&1 </dev/null &")
            appendLine("sleep 1")
        }
        writeTextAtomic(shFile, scriptBody)
        RootShell.exec(
            "chmod 755 '${shFile.absolutePath}' 2>/dev/null; nohup /system/bin/sh '${shFile.absolutePath}' >/dev/null 2>&1 </dev/null &",
            4L
        )
        return true to "Перезапуск приложения и движка через 2 сек..."
    }

    fun rebootHard(): Pair<Boolean, String> {
        val (hasRoot, _) = RootShell.checkRoot()
        if (!hasRoot) return false to "Для перезагрузки телефона требуются root-права"
        appendLocalEvent(Severity.CRITICAL, "REBOOT_HARD", "Жёсткая перезагрузка", "Полная перезагрузка телефона...")
        val res = RootShell.exec(
            "nohup /system/bin/sh -c 'sleep 0.8; sync; svc power reboot || reboot' >/dev/null 2>&1 </dev/null &",
            4L
        )
        return if (res.ok) true to "Телефон перезагружается..." else false to "Ошибка перезагрузки: ${res.stderr}"
    }

    fun readBatteryFromSystem(): Triple<Int, Boolean, Long> {
        return try {
            val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val pct = if (lvl >= 0 && scale > 0) (lvl * 100) / scale else -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            var remainSec = -1L
            if (charging) {
                if (pct >= 100 || status == BatteryManager.BATTERY_STATUS_FULL) {
                    remainSec = 0L
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                        val ms = bm?.computeChargeTimeRemaining() ?: -1L
                        if (ms > 0L) remainSec = ms / 1000L
                    }
                    if (remainSec <= 0L && pct in 1..99) {
                        // Conservative fallback estimate (~75s per %) if kernel doesn't report coulomb rate
                        remainSec = (100 - pct) * 75L
                    }
                }
            }
            Triple(pct, charging, remainSec)
        } catch (_: Throwable) {
            Triple(-1, false, -1L)
        }
    }

    fun buildSnapshot(adminDisconnected: Boolean, serverIp: String, serverPort: Int): FarmSnapshot {
        val nowSec = System.currentTimeMillis() / 1000L
        val hb = readText(FarmPaths.heartbeatFile).toLongOrNull() ?: 0L
        val scriptRunning = hb > 0L && (nowSec - hb) < 75L
        val scriptInstalled = FarmPaths.currentScriptFile.exists() || FarmPaths.v303ScriptFile.exists()

        val tgCfg = readText(FarmPaths.tgConfigFile)
        var token = ""
        var chatId = ""
        tgCfg.lines().forEach { l ->
            when {
                l.startsWith("TOKEN=") -> token = l.removePrefix("TOKEN=").trim()
                l.startsWith("CHAT_ID=") -> chatId = l.removePrefix("CHAT_ID=").trim()
            }
        }

        val (sysBat, sysChg, sysRemainSec) = readBatteryFromSystem()
        val fileBat = readText(FarmPaths.batteryFile).toIntOrNull() ?: -1
        val fileChg = readText(FarmPaths.batteryChargeFile, "0") == "1"
        val bat = if (sysBat >= 0) sysBat else fileBat
        val chg = if (sysBat >= 0) sysChg else fileChg
        val chargeRemainSec = if (sysBat >= 0) {
            sysRemainSec
        } else if (chg && bat in 1..99) {
            (100 - bat) * 75L
        } else if (chg && bat >= 100) {
            0L
        } else {
            -1L
        }

        if (prefs.role == DeviceRole.FARM && cachedRoot == null) {
            cachedRoot = RootShell.checkRoot()
        }
        val (rootOk, rootMgr) = cachedRoot ?: (false to "Admin / Not checked")
        val vpnNow = isHappVpnActive(allowRootFallback = false)
        val romProf = RomOptimizer.detect()
        val localTech = RomOptimizer.collectTechInfo(
            context = context,
            roleLabel = if (prefs.role == DeviceRole.FARM) "Farm" else "Admin",
            connected = true,
            transportLabel = if (prefs.role == DeviceRole.FARM) "BT + Wi-Fi" else prefs.transport.id.uppercase(),
            endpoint = if (serverIp.isNotBlank()) "$serverIp:$serverPort" else prefs.btDeviceName.ifBlank { prefs.btDeviceAddress },
            hasRoot = rootOk,
            rootManager = rootMgr,
            vpnActive = vpnNow,
            includeSensitiveImei = ALogger.isEnabled
        )

        val scriptVer = readText(FarmPaths.currentScriptFile).let { txt ->
            Regex("""^FARM_VERSION="([^"]+)"""", RegexOption.MULTILINE).find(txt)?.groupValues?.getOrNull(1) ?: "V3.03.100"
        }
        val stayOn = try {
            android.provider.Settings.Global.getInt(
                context.contentResolver,
                android.provider.Settings.Global.STAY_ON_WHILE_PLUGGED_IN,
                0
            )
        } catch (_: Throwable) {
            0
        }

        return FarmSnapshot(
            version = scriptVer,
            scriptInstalled = scriptInstalled,
            scriptRunning = scriptRunning,
            paused = FarmPaths.pauseFile.exists(),
            adminDisconnected = adminDisconnected,
            safeMode = FarmPaths.safeModeFile.exists(),
            safeModeError = readText(FarmPaths.safeModeErrorFile),
            vpnActive = vpnNow,
            batteryPercent = bat,
            charging = chg,
            chargeTimeRemainingSec = chargeRemainSec,
            language = readText(FarmPaths.langFile, prefs.language.code),
            reportIntervalSec = readText(FarmPaths.reportIntervalFile, "3600").toLongOrNull() ?: 3600L,
            autostartEnabled = readText(FarmPaths.autostartEnabledFile, "0") == "1",
            autostartIntervalSec = readText(FarmPaths.autostartIntervalFile, "3600").toLongOrNull() ?: 3600L,
            screenOffEnabled = readText(FarmPaths.screenOffEnabledFile, "0") == "1",
            screenOffDelaySec = readText(FarmPaths.screenOffDelayFile, "10").toIntOrNull() ?: 10,
            bootAutostartEnabled = prefs.bootAutostartEnabled,
            bootAutostartDelaySec = prefs.bootAutostartDelaySec,
            quietMode = readQuietConfig(),
            tgBotEnabled = readText(FarmPaths.tgBotEnabledFile, "1") != "0",
            tgToken = token,
            tgChatId = chatId,
            notifyTelegramEnabled = readText(FarmPaths.notifyTgEnabledFile, "1") != "0",
            notifySystemEnabled = prefs.notifySystemEnabled,
            rootAvailable = rootOk,
            rootManager = rootMgr,
            bots = readBots(),
            queueOrder = getQueueOrder(),
            macroLogTail = readTail(FarmPaths.macroLogFile, 400),
            macroReport = readText(FarmPaths.macroReportFile),
            crashLogTail = readTail(FarmPaths.crashLogFile, 400),
            verboseLogTail = readTail(FarmPaths.verboseLogFile, 400),
            diagReport = readText(FarmPaths.diagReportFile),
            versions = readVersions(),
            events = readEvents(40),
            serverIp = serverIp,
            serverPort = serverPort,
            farmDeviceName = romProf.marketingName,
            farmRomFull = romProf.fullRomLine,
            alogsEnabled = ALogger.isEnabled,
            alogsTail = if (ALogger.isEnabled) ALogger.currentText() else "",
            stayOnWhilePluggedIn = stayOn,
            farmDeviceInfo = localTech,
            adminPeerInfo = connectedAdminPeer,
            connectedAdmins = connectedAdminsList
        )
    }

    fun executeActionJson(action: String, params: JSONObject): Pair<Boolean, String> = synchronized(actionLock) {
        ALogger.log("EXEC", "action=$action params=${ALogger.sanitize(params.toString())}")
        return@synchronized when (action) {
            "pause" -> { pauseFarm(false); true to "Ферма остановлена" }
            "resume" -> {
                if (prefs.role == DeviceRole.FARM && !isHappVpnActive()) {
                    runHappVpnTaps(1, returnToApp = true)
                }
                resumeFarm()
                true to if (isHappVpnActive()) "Ферма и Happ VPN запущены" else "Ферма запущена"
            }
            "run_full" -> {
                enqueueScriptCommand("run_full")
                true to "Запущен полный цикл"
            }
            "run_single" -> {
                val id = params.optString("botId")
                enqueueScriptCommand("run_single", id)
                true to "Запущен бот #$id"
            }
            "emergency_stop" -> {
                enqueueScriptCommand("emergency_stop")
                true to "Экстренный стоп отправлен"
            }
            "reset_all" -> {
                enqueueScriptCommand("reset_all")
                true to "Все таймеры сброшены"
            }
            "reset_bot" -> {
                val id = params.optString("botId")
                enqueueScriptCommand("reset_bot", id)
                true to "Таймер бота #$id сброшен"
            }
            "delay_bot" -> {
                val id = params.optString("botId")
                val batchId = params.optString("batchId").trim()
                val sec = if (params.has("seconds")) {
                    params.optLong("seconds", 1800L)
                } else {
                    params.optLong("minutes", 30L) * 60L
                }.coerceAtLeast(60L)
                val addMode = params.optString("mode") == "add"
                delayBot(id, sec, addOnTop = addMode, batchId = batchId)
                val arg2 = buildString {
                    append(sec)
                    if (addMode) append(":add")
                    if (batchId.isNotEmpty()) append("@").append(batchId)
                }
                enqueueScriptCommand("delay_bot", id, arg2)
                val human = FarmScheduleFormat.formatIntervalHuman(sec, prefs.language == AppLanguage.EN)
                val scope = if (batchId.isNotEmpty()) " ($batchId)" else ""
                true to if (addMode) {
                    "Таймер бота #$id$scope сдвинут на +$human"
                } else {
                    "Таймер бота #$id$scope перенесён на $human"
                }
            }
            "toggle_bot" -> {
                toggleBot(params.optString("botId"))
                true to "Статус бота обновлён"
            }
            "toggle_upgradeable" -> {
                toggleUpgradeable(params.optString("botId"))
                true to "Разрешение интервала переключено"
            }
            "edit_bot_meta" -> {
                updateBotMeta(
                    params.optString("botId"),
                    params.optString("name"),
                    params.optString("icon"),
                    params.optString("domain")
                )
                true to "Данные бота обновлены"
            }
            "add_bot" -> {
                val arr = params.optJSONArray("batches")
                val parsedBatches = if (arr != null && arr.length() > 0) {
                    (0 until arr.length()).map { i ->
                        val o = arr.getJSONObject(i)
                        BotBatch(
                            id = o.optString("id", "b${i + 1}"),
                            intervalSec = o.optLong("intervalSec", 3600L),
                            xCount = o.optInt("xCount", 1),
                            command = o.optString("command", "/start"),
                            type = o.optString("type", "interval"),
                            timeHhMm = o.optString("timeHhMm", ""),
                            remaining = o.optInt("remaining", 0),
                            nextTargetEpoch = 0L
                        )
                    }
                } else null
                val newId = addBot(
                    params.optString("name"),
                    params.optString("icon", "🤖"),
                    params.optString("domain"),
                    params.optString("command", "/start"),
                    params.optLong("intervalSec", 3600L),
                    params.optInt("xCount", 1),
                    params.optString("type", "interval"),
                    params.optString("timeHhMm", ""),
                    params.optInt("remaining", 0),
                    parsedBatches
                )
                true to "Добавлен бот #$newId"
            }
            "delete_bot" -> {
                deleteBot(params.optString("botId"))
                true to "Бот удалён"
            }
            "save_batch" -> {
                addOrUpdateBatch(
                    params.optString("botId"),
                    params.optString("batchId").ifBlank { null },
                    params.optString("command", "/start"),
                    params.optLong("intervalSec", 3600L),
                    params.optInt("xCount", 1),
                    params.optString("type", "interval"),
                    params.optString("timeHhMm", ""),
                    params.optInt("remaining", 0)
                )
                true to "Батч сохранён"
            }
            "delete_batch" -> {
                deleteBatch(params.optString("botId"), params.optString("batchId"))
                true to "Батч удалён"
            }
            "move_queue" -> {
                moveBotInQueue(params.optString("botId"), params.optBoolean("up", true))
                true to "Очередь обновлена"
            }
            "set_quiet" -> {
                setQuietMode(
                    params.optBoolean("enabled", false),
                    params.optString("start", "23:00"),
                    params.optString("end", "07:00")
                )
                true to "Беззвучный режим обновлён"
            }
            "set_telegram" -> {
                setTelegramSettings(
                    params.optBoolean("enabled", true),
                    params.optString("token"),
                    params.optString("chatId"),
                    params.optBoolean("notifyTelegram", true)
                )
                true to "Настройки Telegram сохранены"
            }
            "set_telegram_enabled" -> {
                setTelegramBotEnabled(params.optBoolean("enabled", true))
                true to if (params.optBoolean("enabled", true)) "Telegram-бот включён" else "Telegram-бот выключен"
            }
            "set_alogs" -> {
                val en = params.optBoolean("enabled", false)
                ALogger.setEnabled(context, en, "SYNC")
                true to if (en) "ALOGS включён" else "ALOGS выключен и очищен"
            }
            "clear_alogs" -> {
                ALogger.clear(context)
                true to "ALOGS очищен"
            }
            "set_notify_tg" -> {
                setNotifyTelegramEnabled(params.optBoolean("enabled", true))
                true to "Уведомления Telegram обновлены"
            }
            "set_autostart" -> {
                setAutostart(params.optBoolean("enabled", false), params.optLong("intervalSec", 3600L))
                true to "Автозапуск после паузы обновлён"
            }
            "set_screen_sleep" -> {
                setScreenSleep(params.optBoolean("enabled", false), params.optInt("delaySec", 10))
                true to "Сон экрана обновлён"
            }
            "set_boot_autostart" -> {
                prefs.bootAutostartEnabled = params.optBoolean("enabled", true)
                prefs.bootAutostartDelaySec = params.optInt("delaySec", 10)
                true to "Автозапуск системы обновлён"
            }
            "set_report_interval" -> {
                setReportInterval(params.optLong("seconds", 3600L))
                true to "Интервал отчётов обновлён"
            }
            "set_lang" -> {
                setLanguage(params.optString("lang", "RU"))
                true to "Язык обновлён"
            }
            "diag" -> {
                enqueueScriptCommand("diag")
                true to "Диагностика запущена"
            }
            "save_version" -> {
                enqueueScriptCommand("save_version")
                true to "Сохранение текущей версии..."
            }
            "rollback" -> {
                val idx = params.optInt("index", 1)
                enqueueScriptCommand("rollback", idx.toString())
                true to "Откат на версию #$idx..."
            }
            "exit_safe" -> {
                enqueueScriptCommand("exit_safe")
                true to "Выход из безопасного режима..."
            }
            "clear_logs" -> {
                clearLogs(params.optString("which", "crash"))
                true to "Логи очищены"
            }
            "install_script" -> installOrRestoreScript()
            "install_custom_script" -> validateAndInstallCustomScript(
                params.optString("fileName", "custom_script.txt"),
                params.optString("content", "")
            )
            "install_deps" -> checkAndInstallDependencies()
            "start_script" -> startFarmScript()
            "stop_script" -> stopFarmScript()
            "test_vibrate" -> {
                enqueueScriptCommand("test_vibrate", "600")
                true to "Вибросигнал отправлен"
            }
            "reconnect_vpn" -> runHappVpnTaps(2, returnToApp = true)
            "reboot_ui" -> rebootUiOnly()
            "reboot_soft" -> rebootSoft()
            "reboot_hard" -> rebootHard()
            "fix_stay_awake" -> {
                val res = RootShell.exec("settings put global stay_on_while_plugged_in 0", 4L)
                if (res.ok) true to "Режим «Не выключать экран при зарядке» отключён"
                else false to "Не удалось изменить настройку (нужен root)"
            }
            "set_farm_password" -> {
                val curKey = params.optString("currentPasswordKey", "")
                val newKey = params.optString("newPasswordKey", "")
                val existingKey = prefs.passwordKey
                if (existingKey.isNotEmpty() && !curKey.equals(existingKey, ignoreCase = true)) {
                    false to "Неверный текущий пароль фермы"
                } else {
                    prefs.passwordKey = newKey
                    ALogger.log("AUTH", "Farm password updated via authenticated request (hasPass=${newKey.isNotEmpty()})")
                    true to if (newKey.isEmpty()) "Пароль фермы снят" else "Пароль на ферме обновлён"
                }
            }
            else -> false to "Неизвестная команда: $action"
        }
    }
}

