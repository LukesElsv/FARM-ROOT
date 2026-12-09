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
import android.os.PowerManager
import android.os.Process
import com.lks.farmroot.core.*
import com.lks.farmroot.service.FarmForegroundService
import com.lks.farmroot.service.RelaunchService
import org.json.JSONObject
import java.io.File
import java.net.NetworkInterface
import java.util.Calendar
import java.util.concurrent.atomic.AtomicLong

class FarmStorage(private val context: Context, private val prefs: AppPrefs) {
    private val cmdSeq = AtomicLong(1L)
    private val actionLock = Any()
    private val scriptLifecycleLock = Any()
    @Volatile private var cachedRoot: Pair<Boolean, String>? = null
    @Volatile private var lastRootCheckAtMs: Long = 0L
    @Volatile private var termuxReadyConfirmed: Boolean = false
    @Volatile private var cachedVersionsKey: Pair<Long, Int>? = null
    @Volatile private var cachedVersionsList: List<VersionItem> = emptyList()
    @Volatile private var cachedScriptVerMod: Long = -1L
    @Volatile private var cachedScriptVer: String = "V3.03.100"
    @Volatile private var cachedHappInstalled: Boolean? = null
    @Volatile private var happInstalledCheckedAtMs: Long = 0L
    @Volatile private var lastRootVpnCheckAtMs: Long = 0L
    @Volatile private var lastRootVpnActive: Boolean = false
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
            if (file.exists()) {
                if (file.canRead()) {
                    file.readText(Charsets.UTF_8).trim()
                } else if (prefs.role == DeviceRole.FARM && cachedRoot?.first == true) {
                    val safePath = file.absolutePath.replace("'", "'\\''")
                    val res = RootShell.exec("cat '$safePath' 2>/dev/null", 3L)
                    if (res.ok && res.stdout.isNotEmpty()) res.stdout.trim() else default
                } else {
                    default
                }
            } else if (file.parentFile?.canRead() != true && prefs.role == DeviceRole.FARM && cachedRoot?.first == true) {
                val safePath = file.absolutePath.replace("'", "'\\''")
                val res = RootShell.exec("cat '$safePath' 2>/dev/null", 3L)
                if (res.ok && res.stdout.isNotEmpty()) res.stdout.trim() else default
            } else {
                default
            }
        } catch (_: Throwable) {
            default
        }
    }

    private fun readLinesSafe(file: File): List<String> {
        return try {
            if (file.exists()) {
                if (file.canRead()) {
                    file.readLines(Charsets.UTF_8)
                } else if (prefs.role == DeviceRole.FARM && cachedRoot?.first == true) {
                    val safePath = file.absolutePath.replace("'", "'\\''")
                    val res = RootShell.exec("cat '$safePath' 2>/dev/null", 3L)
                    if (res.ok && res.stdout.isNotEmpty()) res.stdout.lines() else emptyList()
                } else {
                    emptyList()
                }
            } else if (file.parentFile?.canRead() != true && prefs.role == DeviceRole.FARM && cachedRoot?.first == true) {
                val safePath = file.absolutePath.replace("'", "'\\''")
                val res = RootShell.exec("cat '$safePath' 2>/dev/null", 3L)
                if (res.ok && res.stdout.isNotEmpty()) res.stdout.lines() else emptyList()
            } else {
                emptyList()
            }
        } catch (_: Throwable) {
            emptyList()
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
        writeTextReliable(file, "$id|$action|$arg1|$arg2\n")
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
            val target = readText(FarmPaths.timersDir, "target_${botId}_b1.txt", "0").toLongOrNull() ?: 0L
            return listOf(BotBatch("b1", interval, 1, cmd, "interval", "", 0, target))
        }
        return readLinesSafe(bf)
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

    private fun readText(dir: File, child: String, default: String = ""): String =
        readText(File(dir, child), default)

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
        val safe = intervalSec.coerceAtLeast(60L)
        val nextEpoch = (System.currentTimeMillis() / 1000L) + safe
        FarmPaths.ensureDirectories()
        writeTextReliable(FarmPaths.reportIntervalFile, "$safe\n")
        writeTextReliable(FarmPaths.nextReportFile, "$nextEpoch\n")
        enqueueScriptCommand("set_report_interval", safe.toString())
    }

    fun buildFullStatusReportText(): String {
        val isEn = (readText(FarmPaths.langFile, prefs.language.code).uppercase() == "EN")
        val nowSec = System.currentTimeMillis() / 1000L
        val scriptVer = readText(FarmPaths.currentScriptFile).let { txt ->
            Regex("""^FARM_VERSION="([^"]+)"""", RegexOption.MULTILINE).find(txt)?.groupValues?.getOrNull(1) ?: "V3.03.100"
        }
        val (sysBat, sysChg, _) = readBatteryFromSystem()
        val fileBat = readText(FarmPaths.batteryFile).toIntOrNull() ?: -1
        val fileChg = readText(FarmPaths.batteryChargeFile, "0") == "1"
        val bat = if (sysBat >= 0) sysBat else fileBat
        val chg = if (sysBat >= 0) sysChg else fileChg
        val batText = buildString {
            if (chg) append("⚡ ")
            if (bat in 0..100) append("${bat}%") else append("?")
        }
        val uptimeSec = try {
            val pidFile = FarmPaths.corePidFile
            if (pidFile.exists()) ((System.currentTimeMillis() - pidFile.lastModified()) / 1000L).coerceAtLeast(0L)
            else android.os.SystemClock.elapsedRealtime() / 1000L
        } catch (_: Throwable) {
            0L
        }
        val upH = uptimeSec / 3600L
        val upM = (uptimeSec % 3600L) / 60L
        val repSec = readText(FarmPaths.reportIntervalFile, "3600").toLongOrNull()?.coerceAtLeast(60L) ?: 3600L
        val repStr = FarmScheduleFormat.formatIntervalHuman(repSec, isEn)
        val bots = readBots()

        fun fmtLeft(target: Long): String {
            if (target <= 0L) return if (isEn) "Ready" else "Готов"
            val diff = target - nowSec
            if (diff <= 0L) return if (isEn) "Ready" else "Готов"
            return "%02d:%02d:%02d".format(diff / 3600L, (diff % 3600L) / 60L, diff % 60L)
        }

        return buildString {
            append(if (isEn) "📊 Status ($scriptVer)" else "📊 Статус ($scriptVer)")
            append("\n🔋 ").append(if (isEn) "Battery: " else "Батарея: ").append(batText)
            append("\n⏱ ").append(if (isEn) "Uptime: ${upH}h ${upM}m" else "Аптайм: ${upH}ч ${upM}м")
            append("\n🔔 ").append(if (isEn) "Report: $repStr" else "Частота отчетов: $repStr")
            append("\n📁 ").append(FarmPaths.dataRoot.absolutePath)
            append("\n\n📋 ").append(if (isEn) "Queue:" else "Очередь:")
            if (bots.isEmpty()) {
                append(if (isEn) "\n(no bots)" else "\n(ботов нет)")
            } else {
                bots.forEachIndexed { idx, bot ->
                    val st = if (bot.enabled) "🟢" else "🔴"
                    append("\n${idx + 1}) $st ${bot.icon} ${bot.name} [📦${bot.batches.size}]")
                    bot.batches.forEach { b ->
                        val bHead = if (b.type == "time") {
                            "  ${b.id}: 🕐 ${b.timeHhMm} x${b.xCount} → ${b.command}"
                        } else {
                            val ivStr = FarmScheduleFormat.formatIntervalHuman(b.intervalSec, isEn)
                            "  ${b.id}: ⏱ $ivStr x${b.xCount} → ${b.command}"
                        }
                        append("\n").append(bHead)
                        if (b.remaining > 0) {
                            append(if (isEn) " · ${b.remaining} left" else " · ост. ${b.remaining}")
                        }
                        append("  ⏳ ").append(fmtLeft(b.nextTargetEpoch))
                    }
                }
            }
            if (bat in 0..5) {
                append(if (isEn) "\n🚨 CRITICAL BATTERY LEVEL!" else "\n🚨 КРИТИЧЕСКИЙ УРОВЕНЬ ЗАРЯДА!")
            }
        }
    }

    fun generateAndSendReportNow(): Pair<Boolean, String> {
        FarmPaths.ensureDirectories()
        val isEn = (readText(FarmPaths.langFile, prefs.language.code).uppercase() == "EN")
        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000L
        val scriptVer = readText(FarmPaths.currentScriptFile).let { txt ->
            Regex("""^FARM_VERSION="([^"]+)"""", RegexOption.MULTILINE).find(txt)?.groupValues?.getOrNull(1) ?: "V3.03.100"
        }
        val title = if (isEn) "📊 Farm Status ($scriptVer)" else "📊 Статус фермы ($scriptVer)"
        val body = buildFullStatusReportText()
        try {
            val repObj = JSONObject()
                .put("id", nowMs)
                .put("ts", nowSec)
                .put("title", title)
                .put("body", body)
                .toString()
            FarmPaths.statusReportsFile.appendText("$repObj\n", Charsets.UTF_8)
        } catch (_: Throwable) {
        }
        appendLocalEvent(Severity.INFO, "REPORT", title, body)
        if (isScriptProcessAlive()) {
            enqueueScriptCommand("send_report_tg_only")
        }
        return true to (if (isEn) "Full status report sent to system" else "Полный отчёт отправлен в систему")
    }

    fun ensureInitialStatusReport() {
        if (prefs.role != DeviceRole.FARM) return
        try {
            FarmPaths.ensureDirectories()
            val rf = FarmPaths.statusReportsFile
            if (!rf.exists() || rf.length() == 0L) {
                val isEn = (readText(FarmPaths.langFile, prefs.language.code).uppercase() == "EN")
                val nowMs = System.currentTimeMillis()
                val nowSec = nowMs / 1000L
                val scriptVer = readText(FarmPaths.currentScriptFile).let { txt ->
                    Regex("""^FARM_VERSION="([^"]+)"""", RegexOption.MULTILINE).find(txt)?.groupValues?.getOrNull(1) ?: "V3.03.100"
                }
                val title = if (isEn) "📊 Farm Status ($scriptVer)" else "📊 Статус фермы ($scriptVer)"
                val body = buildFullStatusReportText()
                val repObj = JSONObject()
                    .put("id", nowMs)
                    .put("ts", nowSec)
                    .put("title", title)
                    .put("body", body)
                    .toString()
                writeTextAtomic(rf, "$repObj\n")
            }
        } catch (_: Throwable) {
        }
    }

    fun readStatusReports(maxCount: Int = 50): List<StatusReportItem> {
        val f = FarmPaths.statusReportsFile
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
                        StatusReportItem(
                            id = stableId,
                            tsEpoch = ts,
                            title = obj.optString("title", "📊 Статус фермы"),
                            body = obj.optString("body", "")
                        )
                    } catch (_: Throwable) {
                        null
                    }
                }
        } catch (_: Throwable) {
            emptyList()
        }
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
            "reports" -> truncateLogFile(FarmPaths.statusReportsFile)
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
                        val code = obj.optString("code", "EVT")
                        val msg = obj.optString("msg", "")
                        if (code == "REPORT" && msg == "Статус фермы обновлён") return@mapNotNull null
                        FarmEvent(
                            id = stableId,
                            tsEpoch = ts,
                            severity = Severity.parse(obj.optString("sev")),
                            code = code,
                            title = obj.optString("title", ""),
                            message = msg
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
        val rawFiles = dir.listFiles { f -> f.isFile && (f.name.endsWith(".txt") || f.name.endsWith(".sh")) }
            ?: return emptyList()
        val cacheKey = dir.lastModified() to rawFiles.size
        if (cachedVersionsKey == cacheKey && cachedVersionsList.isNotEmpty()) {
            return cachedVersionsList
        }
        val files = rawFiles.sortedByDescending { it.lastModified() }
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
        }.also {
            cachedVersionsKey = cacheKey
            cachedVersionsList = it
        }
    }

    fun bundledAssetName(brain: OsBrainMode = prefs.effectiveOsBrain()): String {
        return if (brain == OsBrainMode.COLOROS) {
            "farm/farm_V3.03.100_coloros.txt"
        } else {
            "farm/farm_V3.03.100_aosp.txt"
        }
    }

    fun syncBundledV303ScriptIfUpdated(): Boolean {
        return try {
            FarmPaths.ensureDirectories()
            val brain = prefs.effectiveOsBrain()
            val assetPath = bundledAssetName(brain)
            val bundled = context.assets.open(assetPath).bufferedReader().use { it.readText() }
            val existingV303 = readText(FarmPaths.v303ScriptFile, "")
            if (existingV303 != bundled.trim()) {
                writeTextReliable(FarmPaths.v303ScriptFile, bundled)
            }
            val currentExists = FarmPaths.currentScriptFile.exists()
            val currentTxt = readText(FarmPaths.currentScriptFile, "")
            val isBundledV303 = !currentExists || currentTxt.isBlank() || currentTxt.contains("FARM_VERSION=\"V3.03.100\"")
            if (isBundledV303 && currentTxt != bundled.trim()) {
                writeTextReliable(FarmPaths.currentScriptFile, bundled)
                if (brain == OsBrainMode.COLOROS) {
                    val uid = termuxUid()
                    RootShell.exec(
                        "chmod 755 '${FarmPaths.v303ScriptFile.absolutePath}' '${FarmPaths.currentScriptFile.absolutePath}' 2>/dev/null; " +
                            "if [ -d '$termuxHome' ]; then cp -f '${FarmPaths.v303ScriptFile.absolutePath}' '$termuxHome/farm_root.txt' && " +
                            "chown $uid:$uid '$termuxHome/farm_root.txt' 2>/dev/null; chmod 700 '$termuxHome/farm_root.txt' 2>/dev/null; fi",
                        6L
                    )
                } else {
                    RootShell.exec(
                        "chmod 755 '${FarmPaths.v303ScriptFile.absolutePath}' '${FarmPaths.currentScriptFile.absolutePath}' 2>/dev/null; " +
                            "if [ -d /data/data/com.termux/files/home ]; then cp -f '${FarmPaths.v303ScriptFile.absolutePath}' /data/data/com.termux/files/home/farm_root.txt && chmod 700 /data/data/com.termux/files/home/farm_root.txt; fi",
                        6L
                    )
                }
                ALogger.log("CORE-SYNC", "Updated farm_current.txt from $assetPath (${brain.id})")
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun installOrRestoreScript(forceBrain: OsBrainMode? = null): Pair<Boolean, String> {
        return try {
            FarmPaths.ensureDirectories()
            val brain = forceBrain ?: prefs.effectiveOsBrain()
            val assetPath = bundledAssetName(brain)
            val content = context.assets.open(assetPath).bufferedReader().use { it.readText() }
            writeTextReliable(FarmPaths.v303ScriptFile, content)
            writeTextReliable(FarmPaths.currentScriptFile, content)
            val res = if (brain == OsBrainMode.COLOROS) {
                val uid = termuxUid()
                RootShell.exec(
                    "chmod 755 '${FarmPaths.v303ScriptFile.absolutePath}' '${FarmPaths.currentScriptFile.absolutePath}' 2>/dev/null; " +
                        "if [ -d '$termuxHome' ]; then cp -f '${FarmPaths.v303ScriptFile.absolutePath}' '$termuxHome/farm_root.txt' && " +
                        "chown $uid:$uid '$termuxHome/farm_root.txt' 2>/dev/null; chmod 700 '$termuxHome/farm_root.txt' 2>/dev/null; fi; " +
                        "[ -s '${FarmPaths.currentScriptFile.absolutePath}' ] && echo SCRIPT_OK",
                    6L
                )
            } else {
                RootShell.exec(
                    "chmod 755 '${FarmPaths.v303ScriptFile.absolutePath}' '${FarmPaths.currentScriptFile.absolutePath}' 2>/dev/null; " +
                        "if [ -d /data/data/com.termux/files/home ]; then cp -f '${FarmPaths.v303ScriptFile.absolutePath}' /data/data/com.termux/files/home/farm_root.txt && chmod 700 /data/data/com.termux/files/home/farm_root.txt; fi; " +
                        "[ -s '${FarmPaths.currentScriptFile.absolutePath}' ] && echo SCRIPT_OK",
                    6L
                )
            }
            val ready = FarmPaths.currentScriptFile.exists() || res.stdout.contains("SCRIPT_OK")
            if (ready) {
                val modeTag = if (brain == OsBrainMode.COLOROS) "ColorOS" else "AOSP (база NABL4)"
                true to "Скрипт V3.03.100 [$modeTag] установлен в ${FarmPaths.currentScriptFile.absolutePath}"
            } else {
                false to "Не удалось сохранить скрипт в ${FarmPaths.currentScriptFile.absolutePath} (проверьте права на память и root)"
            }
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
        if (prefs.isAospBrain()) {
            return checkAndInstallDependenciesAosp()
        }
        val sb = StringBuilder()
        val (hasRoot, rootMgr) = RootShell.checkRoot()
        sb.appendLine("Root: ${if (hasRoot) "OK ($rootMgr)" else "не обнаружен"}")
        if (!hasRoot) {
            sb.appendLine("Для установки зависимостей Termux и запуска скрипта требуются root-права.")
            return false to sb.toString().trim()
        }

        val deps = ensureTermuxDependencies(autoInstall = true)
        sb.appendLine(deps.second)
        if (!deps.first) return false to sb.toString().trim()

        val script = if (FarmPaths.currentScriptFile.exists()) FarmPaths.currentScriptFile else FarmPaths.v303ScriptFile
        if (!script.exists()) {
            val (_, msg) = installOrRestoreScript()
            sb.appendLine(msg)
        }
        val bashBin = resolveBashBinary()
        val testCmd = "env -u LD_LIBRARY_PATH PATH=$termuxPrefix/bin:/system/bin:/system/xbin:\$PATH " +
            "HOME=$termuxHome PREFIX=$termuxPrefix TMPDIR=$termuxPrefix/tmp " +
            "FARM_NONINTERACTIVE=1 $bashBin '${FarmPaths.currentScriptFile.absolutePath}' --selftest"
        val testRes = RootShell.exec(testCmd, 40L)
        sb.appendLine("--- Selftest (rc=${testRes.exitCode}) ---")
        sb.appendLine(testRes.stdout.ifEmpty { testRes.stderr })
        return (testRes.exitCode == 0) to sb.toString().trim()
    }

    /**
     * Exact dependency & selftest flow from NABL4 for AOSP / RisingOS / LineageOS systems.
     */
    private fun checkAndInstallDependenciesAosp(): Pair<Boolean, String> {
        val sb = StringBuilder()
        val (hasRoot, rootMgr) = RootShell.checkRoot()
        sb.appendLine("Root: ${if (hasRoot) "OK ($rootMgr)" else "не обнаружен"} [Мозг: AOSP NABL4]")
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
        val testCmd = "env PATH=/data/data/com.termux/files/usr/bin:/system/bin:/system/xbin:\$PATH " +
            "HOME=/data/data/com.termux/files/home FARM_NONINTERACTIVE=1 " +
            "/data/data/com.termux/files/usr/bin/bash '${FarmPaths.currentScriptFile.absolutePath}' --selftest"
        val testRes = RootShell.exec(testCmd, 35L)
        sb.appendLine("--- Selftest (rc=${testRes.exitCode}) ---")
        sb.appendLine(testRes.stdout.ifEmpty { testRes.stderr })
        return (testRes.exitCode == 0) to sb.toString().trim()
    }

    fun isScriptProcessAlive(): Boolean {
        val nowSec = System.currentTimeMillis() / 1000L
        val hb = readText(FarmPaths.heartbeatFile).toLongOrNull() ?: 0L
        if (hb > 0L && (nowSec - hb) in 0L..45L) return true
        if (prefs.role != DeviceRole.FARM) return false
        val res = RootShell.exec("pgrep -f '[f]arm_current|[f]arm_V3|[f]arm_root' >/dev/null 2>&1 && echo ALIVE", 3L)
        return res.ok && res.stdout.contains("ALIVE")
    }

    fun syncRootBootAutostartScript() {
        if (prefs.role != DeviceRole.FARM) return
        val (hasRoot, _) = RootShell.checkRoot()
        if (!hasRoot) return
        // On AOSP brain (NABL4), standard BootAutostartReceiver handles boot cleanly without service.d hook
        if (prefs.isAospBrain()) {
            RootShell.exec("rm -f /data/adb/service.d/99-farmroot-autostart.sh 2>/dev/null || true", 4L)
            return
        }
        val enabled = prefs.onboardingDone && prefs.bootAutostartEnabled
        val delaySec = prefs.bootAutostartDelaySec.coerceIn(3, 300)
        val pkg = context.packageName
        val happPkg = happPackage()
        if (!enabled) {
            RootShell.exec("rm -f /data/adb/service.d/99-farmroot-autostart.sh 2>/dev/null || true", 4L)
            return
        }
        val script = """
            #!/system/bin/sh
            (
              i=0
              while [ "$(getprop sys.boot_completed 2>/dev/null)" != "1" ] && [ "${'$'}i" -lt 120 ]; do
                i=${'$'}((i + 1))
                sleep 1
              done
              j=0
              while [ ! -d /sdcard/farmvers ] && [ ! -d /storage/emulated/0/farmvers ] && [ "${'$'}j" -lt 60 ]; do
                j=${'$'}((j + 1))
                sleep 1
              done
              for p in $pkg com.termux $happPkg; do
                dumpsys deviceidle whitelist +${'$'}p >/dev/null 2>&1 || true
                am set-standby-bucket ${'$'}p active >/dev/null 2>&1 || true
                cmd activity set-inactive ${'$'}p false >/dev/null 2>&1 || true
                cmd appops set ${'$'}p RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true
                cmd appops set ${'$'}p RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true
                cmd appops set ${'$'}p START_FOREGROUND allow >/dev/null 2>&1 || true
                cmd appops set ${'$'}p WAKE_LOCK allow >/dev/null 2>&1 || true
                cmd appops set ${'$'}p BOOT_COMPLETED allow >/dev/null 2>&1 || true
                cmd appops set ${'$'}p AUTO_START allow >/dev/null 2>&1 || true
              done
              sleep $delaySec
              am start-foreground-service -n $pkg/.service.FarmForegroundService -a com.lks.farmroot.action.BOOT_AUTOSTART >/dev/null 2>&1 || \
                am startservice -n $pkg/.service.FarmForegroundService -a com.lks.farmroot.action.BOOT_AUTOSTART >/dev/null 2>&1 || \
                am start -n $pkg/.MainActivity >/dev/null 2>&1 || true
            ) >/dev/null 2>&1 </dev/null &
        """.trimIndent() + "\n"
        val b64 = android.util.Base64.encodeToString(script.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val res = RootShell.exec(
            "if [ -d /data/adb ]; then " +
                "mkdir -p /data/adb/service.d 2>/dev/null; " +
                "echo '$b64' | base64 -d > /data/adb/service.d/99-farmroot-autostart.sh 2>/dev/null && " +
                "chmod 755 /data/adb/service.d/99-farmroot-autostart.sh 2>/dev/null && echo OK; " +
                "fi",
            5L
        )
        ALogger.log("BOOT-ROOT", "syncRootBootAutostartScript enabled=$enabled delay=${delaySec}s ok=${res.stdout.contains("OK")}")
    }

    fun startFarmScript(): Pair<Boolean, String> = synchronized(scriptLifecycleLock) {
        prefs.scriptManuallyStopped = false
        if (!FarmPaths.currentScriptFile.exists()) {
            installOrRestoreScript()
        }
        val scriptPath = FarmPaths.currentScriptFile.absolutePath
        val logPath = File(FarmPaths.logsDir, "app_launch.log").absolutePath
        FarmPaths.ensureDirectories()

        // AOSP Brain: exact proven NABL4 direct Termux bash launch
        if (prefs.isAospBrain()) {
            val cmd = "nohup env PATH=/data/data/com.termux/files/usr/bin:/system/bin:/system/xbin " +
                "HOME=/data/data/com.termux/files/home FARM_NONINTERACTIVE=1 " +
                "/data/data/com.termux/files/usr/bin/bash '$scriptPath' >'$logPath' 2>&1 </dev/null &"
            val res = RootShell.exec(cmd, 5L)
            return@synchronized if (res.ok) {
                ALogger.log("CORE-START", "Launched AOSP (NABL4) engine script")
                true to "Скрипт запущен в фоне"
            } else {
                ALogger.log("CORE-START", "Failed to start AOSP script: ${res.stderr}")
                false to "Не удалось запустить скрипт (проверьте root): ${res.stderr}"
            }
        }

        // ColorOS Brain: Termux bootstrap + cgroup-detached launch wrapper without LD_LIBRARY_PATH conflict
        val bashBin = if (termuxReadyConfirmed) {
            termuxBash
        } else {
            val resolved = resolveBashBinary()
            if (resolved == termuxBash && termuxBashReady()) {
                termuxReadyConfirmed = true
                resolved
            } else if (!termuxBashReady() && resolved == termuxBash) {
                val initPrep = ensureTermuxDependencies(autoInstall = true)
                if (!termuxBashReady()) return@synchronized false to initPrep.second
                termuxReadyConfirmed = true
                termuxBash
            } else {
                resolved
            }
        }
        val launcherPath = File(FarmPaths.stateDir, ".launch_farm_engine.sh").absolutePath
        val uid = termuxUid()
        val launchWrapper = buildString {
            appendLine("#!/system/bin/sh")
            appendLine("echo \$\$ > /sys/fs/cgroup/cgroup.procs 2>/dev/null || true")
            appendLine("echo \$\$ > /dev/cpuctl/cgroup.procs 2>/dev/null || true")
            appendLine("echo \$\$ > /dev/cpuset/cgroup.procs 2>/dev/null || true")
            appendLine("if [ -d '$termuxHome' ]; then")
            appendLine("  cp -f '$scriptPath' '$termuxHome/farm_root.txt' 2>/dev/null || true")
            appendLine("  chown $uid:$uid '$termuxHome/farm_root.txt' 2>/dev/null || true")
            appendLine("  chmod 700 '$termuxHome/farm_root.txt' 2>/dev/null || true")
            appendLine("fi")
            appendLine("export PATH=$termuxPrefix/bin:/system/bin:/system/xbin")
            appendLine("export HOME=$termuxHome")
            appendLine("export PREFIX=$termuxPrefix")
            appendLine("export TMPDIR=$termuxPrefix/tmp")
            appendLine("export FARM_NONINTERACTIVE=1")
            appendLine("unset LD_LIBRARY_PATH")
            appendLine("if command -v setsid >/dev/null 2>&1; then")
            appendLine("  setsid $bashBin '$scriptPath' >'$logPath' 2>&1 </dev/null &")
            appendLine("else")
            appendLine("  nohup $bashBin '$scriptPath' >'$logPath' 2>&1 </dev/null &")
            appendLine("fi")
            appendLine("SPID=\$!")
            appendLine("echo -1000 > /proc/\$SPID/oom_score_adj 2>/dev/null || true")
        }
        writeTextReliable(File(launcherPath), launchWrapper)
        // Never export LD_LIBRARY_PATH=$termuxPrefix/lib globally: Termux's liblzma breaks /system/bin/app_process (uiautomator/am/cmd) on Android 15/16.
        val cmd = "mkdir -p '$termuxHome' '$termuxPrefix/tmp' 2>/dev/null; " +
            "chmod 755 '$launcherPath' 2>/dev/null; " +
            "/system/bin/sh '$launcherPath' >/dev/null 2>&1 </dev/null; " +
            "sleep 0.35; " +
            "pgrep -f '[f]arm_current|[f]arm_V3|[f]arm_root' >/dev/null 2>&1 && echo LAUNCHED_OK || echo LAUNCHED_PENDING"
        val res = RootShell.exec(cmd, 8L)
        if (!res.ok) {
            ALogger.log("CORE-START", "Failed to start script: ${res.stderr}")
            return@synchronized false to "Не удалось запустить скрипт (проверьте root): ${res.stderr}"
        }
        ALogger.log("CORE-START", "Script launch result: ${res.stdout.trim()}")
        true to "Скрипт запущен в фоне"
    }

    fun stopFarmScript(): Pair<Boolean, String> = synchronized(scriptLifecycleLock) {
        prefs.scriptManuallyStopped = true
        val res = RootShell.exec("pkill -9 -f '[f]arm_current|[f]arm_V3|[f]arm_root' 2>/dev/null; true", 5L)
        return@synchronized res.ok to "Процесс скрипта остановлен"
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

    // ------------------------------------------------------------------
    // Termux & Happ VPN environment (ColorOS / AOSP compatible)
    // ------------------------------------------------------------------
    private val termuxPrefix = "/data/data/com.termux/files/usr"
    private val termuxHome = "/data/data/com.termux/files/home"
    private val termuxBash = "$termuxPrefix/bin/bash"

    @Volatile private var termuxUidCache: String? = null
    @Volatile private var suGroupsSupported: Boolean? = null
    @Volatile private var happPkgCache: String? = null
    @Volatile private var happPkgCacheAt: Long = 0L

    private fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    private fun termuxUid(): String {
        termuxUidCache?.let { return it }
        val res = RootShell.exec(
            "stat -c %u /data/data/com.termux/files 2>/dev/null || " +
                "stat -c %u /data/user/0/com.termux/files 2>/dev/null",
            4L
        )
        val uid = res.stdout.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && it.all(Char::isDigit) }
            ?: "u0_a354"
        termuxUidCache = uid
        return uid
    }

    private fun isTermuxInstalled(): Boolean {
        if (PermissionHelper.isPackageInstalled(context, "com.termux")) return true
        val res = RootShell.exec("pm list packages 2>/dev/null | grep -qx 'package:com.termux' && echo YES", 4L)
        return res.stdout.contains("YES")
    }

    private fun termuxBashReady(): Boolean {
        val res = RootShell.exec("[ -x '$termuxBash' ] && echo READY", 4L)
        return res.stdout.contains("READY")
    }

    private fun resolveBashBinary(): String {
        if (termuxBashReady()) return termuxBash
        val res = RootShell.exec("command -v bash 2>/dev/null || true", 3L)
        val sysBash = res.stdout.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("/") }
        return sysBash ?: termuxBash
    }

    fun ensureTermuxInitialized(): Pair<Boolean, String> {
        if (!isTermuxInstalled()) {
            return false to "Termux не установлен. Установите Termux (F-Droid) и повторите."
        }
        if (termuxBashReady()) return true to "Termux готов"
        ALogger.log("TERMUX", "Termux bootstrap missing — launching Termux for first-time initialization")
        RootShell.exec(
            "am start -n com.termux/.app.TermuxActivity >/dev/null 2>&1 || " +
                "monkey -p com.termux -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true",
            8L
        )
        val deadline = System.currentTimeMillis() + 90_000L
        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(1500L)
            } catch (_: InterruptedException) {
                break
            }
            if (termuxBashReady()) {
                try { Thread.sleep(800L) } catch (_: InterruptedException) {}
                ALogger.log("TERMUX", "Termux bootstrap installed successfully")
                return true to "Termux инициализирован"
            }
        }
        return false to "Termux установлен, но окружение не инициализировано. Откройте Termux один раз вручную и повторите."
    }

    private fun suSupportsGroups(uid: String): Boolean {
        suGroupsSupported?.let { return it }
        val res = RootShell.exec("su -g $uid -G 3003 $uid -c id 2>/dev/null", 6L)
        val ok = res.stdout.contains("3003(inet)") || res.stdout.contains("(inet)")
        suGroupsSupported = ok
        return ok
    }

    private fun termuxRunAsApp(command: String, timeoutSec: Long): ShellResult {
        val uid = termuxUid()
        if (suSupportsGroups(uid)) {
            return RootShell.exec("su -g $uid -G 3003 $uid -c ${shQuote(command)}", timeoutSec)
        }
        val asUser = RootShell.exec("su $uid -c ${shQuote(command)}", timeoutSec)
        if (asUser.ok || asUser.stdout.isNotBlank()) return asUser
        return RootShell.exec("su -c ${shQuote(command)}", timeoutSec)
    }

    fun ensureTermuxDependencies(autoInstall: Boolean = true): Pair<Boolean, String> {
        val init = ensureTermuxInitialized()
        if (!init.first) return init

        val required = listOf("bash", "curl", "jq", "timeout")
        fun probe(): List<String> {
            val res = RootShell.exec(
                "export PATH=$termuxPrefix/bin:/system/bin:/system/xbin:\$PATH; " +
                    "for d in bash curl jq timeout; do " +
                    "command -v \$d >/dev/null 2>&1 && echo OK:\$d || echo MISS:\$d; done",
                10L
            )
            return required.filter { dep ->
                res.stdout.lineSequence().any { it.trim() == "MISS:$dep" }
            }
        }

        val missing = probe()
        if (missing.isEmpty()) return true to "Termux: bash, curl, jq, timeout готовы"
        if (!autoInstall) {
            return false to "Не хватает пакетов Termux: ${missing.joinToString(", ")}"
        }

        ALogger.log("TERMUX", "Installing missing Termux packages: ${missing.joinToString(" ")}")
        val uid = termuxUid()
        val pkgs = missing.map { if (it == "timeout") "coreutils" else it }.distinct().joinToString(" ")
        val setupScript = """
            #!/system/bin/sh
            export PREFIX=$termuxPrefix
            export HOME=$termuxHome
            export PATH=$termuxPrefix/bin:/system/bin
            export LD_LIBRARY_PATH=$termuxPrefix/lib
            export TMPDIR=$termuxPrefix/tmp
            mkdir -p "${'$'}TMPDIR" "${'$'}HOME"
            cd "${'$'}HOME" || exit 1
            unset LD_PRELOAD
            export DEBIAN_FRONTEND=noninteractive
            apt-get update -y || true
            apt-get install -y -o Dpkg::Options::=--force-confold -o Dpkg::Options::=--force-confdef $pkgs || true
            pkg install -y $pkgs >/dev/null 2>&1 || true
        """.trimIndent()
        val b64 = android.util.Base64.encodeToString(
            setupScript.toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP
        )
        val setupPath = "$termuxHome/.farm_termux_setup.sh"
        RootShell.exec(
            "echo '$b64' | base64 -d > '$setupPath' 2>/dev/null; " +
                "chown $uid:$uid '$setupPath' 2>/dev/null; chmod 700 '$setupPath' 2>/dev/null",
            8L
        )
        val run = termuxRunAsApp("sh $setupPath", 240L)
        ALogger.log("TERMUX", "apt rc=${run.exitCode} out=${run.stdout.takeLast(160).replace("\n", " ")}")

        val stillMissing = probe()
        return if (stillMissing.isEmpty()) {
            ALogger.log("TERMUX", "Dependencies ready")
            true to "Зависимости Termux готовы: ${required.joinToString(", ")}"
        } else {
            false to "Не удалось установить: ${stillMissing.joinToString(", ")}. Проверьте интернет и повторите проверку."
        }
    }

    fun happPackage(): String {
        if (prefs.isAospBrain()) return "com.happproxy"
        val now = System.currentTimeMillis()
        happPkgCache?.let { if (now - happPkgCacheAt < 60_000L) return it }
        val preferred = listOf(
            "com.happproxy",
            "su.happ.proxyutility",
            "com.happ.proxyutility",
            "com.happ.vpn",
            "org.happ.proxy"
        )
        val pmFound = preferred.firstOrNull { PermissionHelper.isPackageInstalled(context, it) }
        val found = if (pmFound != null) {
            pmFound
        } else {
            val res = RootShell.exec("pm list packages 2>/dev/null | sed 's/^package://'", 6L)
            val packages = res.stdout.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            preferred.firstOrNull { packages.contains(it) }
                ?: packages.firstOrNull { it.contains("happ", true) || it.contains("proxyutility", true) }
                ?: "com.happproxy"
        }
        happPkgCache = found
        happPkgCacheAt = now
        return found
    }

    private fun happActivity(pkg: String): String {
        if (prefs.isAospBrain()) return "com.happproxy/.feature.main.MainActivity"
        val res = RootShell.exec("cmd package resolve-activity --brief $pkg 2>/dev/null | tail -n1", 4L)
        val act = res.stdout.trim()
        return if (act.contains("/")) act else "$pkg/.feature.main.MainActivity"
    }

    fun isHappInstalled(): Boolean {
        if (prefs.isAospBrain()) {
            return PermissionHelper.isPackageInstalled(context, "com.happproxy")
        }
        val now = System.currentTimeMillis()
        cachedHappInstalled?.let { if (now - happInstalledCheckedAtMs < 60_000L) return it }
        val preferred = listOf(
            "com.happproxy",
            "su.happ.proxyutility",
            "com.happ.proxyutility",
            "com.happ.vpn",
            "org.happ.proxy"
        )
        val installed = preferred.any { PermissionHelper.isPackageInstalled(context, it) } ||
            RootShell.exec("pm list packages 2>/dev/null | grep -qiE 'happproxy|proxyutility|happ\\.vpn|happ\\.proxy' && echo YES", 4L)
                .stdout.contains("YES")
        cachedHappInstalled = installed
        happInstalledCheckedAtMs = now
        return installed
    }

    fun isHappVpnEnabled(): Boolean {
        if (prefs.isAospBrain()) {
            return try {
                val v = if (FarmPaths.happVpnEnabledFile.exists()) {
                    FarmPaths.happVpnEnabledFile.readText(Charsets.UTF_8).trim()
                } else ""
                v == "1" || PermissionHelper.isPackageInstalled(context, "com.happproxy")
            } catch (_: Throwable) {
                false
            }
        }
        return try {
            val v = if (FarmPaths.happVpnEnabledFile.exists()) {
                FarmPaths.happVpnEnabledFile.readText(Charsets.UTF_8).trim()
            } else ""
            if (v == "0") false else isHappInstalled()
        } catch (_: Throwable) {
            false
        }
    }

    fun autoHealHappVpnIfNeeded(reason: String, minCooldownSec: Long = 35L): Boolean {
        if (prefs.role != DeviceRole.FARM || !prefs.onboardingDone) return false
        if (!isHappVpnEnabled()) return false
        if (prefs.isColorOsBrain() && FarmForegroundService.isRecentUserScreenOff()) return false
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
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastRootVpnCheckAtMs < 4_000L) {
                return lastRootVpnActive
            }
            val res = RootShell.exec("grep -Eq '^[[:space:]]*(tun|ppp|wg)[0-9]+:' /proc/net/dev && echo TUN_UP", 3L)
            val up = res.ok && res.stdout.contains("TUN_UP")
            lastRootVpnCheckAtMs = nowMs
            lastRootVpnActive = up
            return up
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

    private fun isScreenInteractive(): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isInteractive ?: true
        } catch (_: Throwable) {
            true
        }
    }

    private fun tapHappPowerOnce() {
        val wakeCmd = if (prefs.isAospBrain() || !isScreenInteractive()) {
            "input keyevent 224 >/dev/null 2>&1 || true; wm dismiss-keyguard >/dev/null 2>&1 || true; "
        } else {
            ""
        }
        val cmd = buildString {
            append(wakeCmd)
            append("SZ=\$(wm size 2>/dev/null | grep -o '[0-9]*x[0-9]*' | tail -n1); ")
            append("W=\$(echo \"\$SZ\" | cut -dx -f1); H=\$(echo \"\$SZ\" | cut -dx -f2); ")
            append("[ -z \"\$W\" ] && W=1080; [ -z \"\$H\" ] && H=2400; ")
            append("TX=\$((W / 2)); TY=\$((H * 21 / 100)); ")
            append("input tap \$TX \$TY >/dev/null 2>&1")
        }
        RootShell.exec(cmd, 8L)
    }

    private fun openHappApp() {
        val pkg = happPackage()
        val act = happActivity(pkg)
        val wakeCmd = if (prefs.isAospBrain() || !isScreenInteractive()) {
            "input keyevent 224 >/dev/null 2>&1 || true; wm dismiss-keyguard >/dev/null 2>&1 || true; sleep 0.5; "
        } else {
            ""
        }
        RootShell.exec(
            wakeCmd +
                "am start -n $act >/dev/null 2>&1 || " +
                "monkey -p $pkg -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; " +
                if (prefs.isAospBrain()) "sleep 2.4" else "sleep 2.6",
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
            val pkg = happPackage()
            ALogger.log("HAPP", "Fallback: force-stop $pkg and relaunch")
            RootShell.exec("am force-stop $pkg >/dev/null 2>&1 || true", 4L)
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
            appendLine("pkill -9 -f '[f]arm_current|[f]arm_V3|[f]arm_root' >/dev/null 2>&1 || true")
            appendLine("am force-stop com.lks.farmroot >/dev/null 2>&1 || true")
            appendLine("sleep 2")
            appendLine("am start -n com.lks.farmroot/.MainActivity >/dev/null 2>&1 || true")
            appendLine("nohup env -u LD_LIBRARY_PATH PATH=$termuxPrefix/bin:/system/bin:/system/xbin HOME=$termuxHome PREFIX=$termuxPrefix TMPDIR=$termuxPrefix/tmp FARM_NONINTERACTIVE=1 ${resolveBashBinary()} '$scriptPath' >'$logPath' 2>&1 </dev/null &")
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

        val nowMs = System.currentTimeMillis()
        if (prefs.role == DeviceRole.FARM && (cachedRoot == null || (cachedRoot?.first != true && nowMs - lastRootCheckAtMs > 10_000L))) {
            lastRootCheckAtMs = nowMs
            cachedRoot = RootShell.checkRoot()
        }
        val (rootOk, rootMgr) = cachedRoot ?: (false to "Admin / Not checked")
        val vpnNow = isHappVpnActive(allowRootFallback = rootOk || prefs.role == DeviceRole.FARM)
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

        val scriptMod = try { FarmPaths.currentScriptFile.lastModified() } catch (_: Throwable) { 0L }
        val scriptVer = if (scriptMod > 0L && scriptMod == cachedScriptVerMod) {
            cachedScriptVer
        } else {
            readText(FarmPaths.currentScriptFile).let { txt ->
                Regex("""^FARM_VERSION="([^"]+)"""", RegexOption.MULTILINE).find(txt)?.groupValues?.getOrNull(1) ?: "V3.03.100"
            }.also {
                cachedScriptVerMod = scriptMod
                cachedScriptVer = it
            }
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
            nextReportEpoch = readText(FarmPaths.nextReportFile, "0").toLongOrNull() ?: 0L,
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
            macroLogTail = readTail(FarmPaths.macroLogFile, 160),
            macroReport = readText(FarmPaths.macroReportFile),
            crashLogTail = readTail(FarmPaths.crashLogFile, 160),
            verboseLogTail = readTail(FarmPaths.verboseLogFile, 160),
            diagReport = readText(FarmPaths.diagReportFile),
            versions = readVersions(),
            events = readEvents(40),
            statusReports = readStatusReports(50),
            serverIp = serverIp,
            serverPort = serverPort,
            farmDeviceName = romProf.marketingName,
            farmRomFull = romProf.fullRomLine,
            alogsEnabled = ALogger.isEnabled,
            alogsTail = if (ALogger.isEnabled) ALogger.currentTailText(80) else "",
            stayOnWhilePluggedIn = stayOn,
            farmDeviceInfo = localTech,
            adminPeerInfo = connectedAdminPeer,
            connectedAdmins = connectedAdminsList
        )
    }

    fun executeActionJson(action: String, params: JSONObject): Pair<Boolean, String> {
        ALogger.log("EXEC", "action=$action params=${ALogger.sanitize(params.toString())}")
        // Slow blocking actions execute outside actionLock so quick bot/switch actions never stall
        when (action) {
            "install_script" -> return installOrRestoreScript()
            "install_custom_script" -> return validateAndInstallCustomScript(
                params.optString("fileName", "custom_script.txt"),
                params.optString("content", "")
            )
            "install_deps" -> return checkAndInstallDependencies()
            "start_script" -> return startFarmScript()
            "stop_script" -> return stopFarmScript()
            "reconnect_vpn" -> return runHappVpnTaps(2, returnToApp = true)
            "reboot_ui" -> return rebootUiOnly()
            "reboot_soft" -> return rebootSoft()
            "reboot_hard" -> return rebootHard()
        }
        return synchronized(actionLock) {
            when (action) {
                "pause" -> { pauseFarm(false); true to "Ферма остановлена" }
                "resume" -> {
                    prefs.scriptManuallyStopped = false
                    resumeFarm()
                    FarmForegroundService.activeInstance?.onFarmResumedAsync()
                    true to "Ферма запущена"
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
                FarmForegroundService.activeInstance?.syncBootAutostartHookAsync()
                true to "Автозапуск системы обновлён"
            }
            "set_report_interval" -> {
                setReportInterval(params.optLong("seconds", 3600L))
                true to "Интервал отчётов обновлён"
            }
            "send_report" -> {
                generateAndSendReportNow()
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
            "test_vibrate" -> {
                enqueueScriptCommand("test_vibrate", "600")
                true to "Вибросигнал отправлен"
            }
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
}

