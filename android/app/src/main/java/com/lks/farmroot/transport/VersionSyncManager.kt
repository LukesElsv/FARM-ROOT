package com.lks.farmroot.transport

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Base64
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.lks.farmroot.BuildConfig
import com.lks.farmroot.core.ALogger
import com.lks.farmroot.core.PermissionHelper
import com.lks.farmroot.core.RootShell
import com.lks.farmroot.core.Severity
import com.lks.farmroot.data.FarmPaths
import com.lks.farmroot.data.FarmStorage
import com.lks.farmroot.service.FarmRuntimeBus
import com.lks.farmroot.service.VersionSyncOffer
import com.lks.farmroot.service.VersionSyncProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

class VersionSyncManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isFarm: Boolean,
    private val sourceSessionId: String = "",
    private val sendJson: (JSONObject) -> Boolean
) {
    @Volatile private var activeOfferId: String = ""
    @Volatile private var lastPullRequestedAtMs: Long = 0L
    @Volatile private var pendingApkStream: FileOutputStream? = null
    @Volatile private var pendingApkFile: File? = null
    @Volatile private var pendingOfferIdForRx: String = ""
    @Volatile private var expectedApkBytes: Long = 0L
    @Volatile private var expectedApkSha256: String = ""
    @Volatile private var transferScreenLock: PowerManager.WakeLock? = null
    @Volatile private var installReceiverRegistered: Boolean = false

    private val installAction: String = "${context.packageName}.ACTION_SYNC_INSTALL_COMMIT"

    private fun resolveLiveApkFile(): File {
        val livePath = try {
            context.packageManager.getApplicationInfo(context.packageName, 0).sourceDir
        } catch (_: Throwable) {
            context.applicationInfo.sourceDir
        }
        return File(livePath)
    }

    private fun sha256File(file: File): String {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(16384)
            file.inputStream().use { ins ->
                while (true) {
                    val r = ins.read(buf)
                    if (r <= 0) break
                    md.update(buf, 0, r)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Throwable) {
            ""
        }
    }

    private fun cleanupOldSyncCacheFiles(keepFile: File? = null) {
        try {
            context.cacheDir.listFiles()?.forEach { child ->
                if (child.name.startsWith("sync_update") && child.name.endsWith(".apk") && child.absolutePath != keepFile?.absolutePath) {
                    child.delete()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun ensureInstallReceiverRegistered() {
        if (installReceiverRegistered) return
        synchronized(this) {
            if (installReceiverRegistered) return
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                    ALogger.log("SYNC-APK", "PackageInstaller status=$status msg=$msg")
                    when (status) {
                        PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                            @Suppress("DEPRECATION")
                            val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                            } else {
                                intent.getParcelableExtra(Intent.EXTRA_INTENT)
                            }
                            if (confirmIntent != null) {
                                try {
                                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    ctx.startActivity(confirmIntent)
                                } catch (t: Throwable) {
                                    ALogger.log("SYNC-ERR", "confirmIntent start failed: ${t.message}")
                                    pendingApkFile?.let { openAndroidInstallerLegacy(it) }
                                }
                            }
                        }
                        PackageInstaller.STATUS_SUCCESS -> {
                            cleanupOldSyncCacheFiles(null)
                            FarmRuntimeBus.emitPopup(
                                com.lks.farmroot.core.FarmEvent(
                                    id = System.currentTimeMillis(),
                                    tsEpoch = System.currentTimeMillis() / 1000L,
                                    severity = Severity.INFO,
                                    code = "SYNC_APK",
                                    title = "Обновление установлено",
                                    message = "Приложение обновлено до актуальной сборки"
                                )
                            )
                        }
                        PackageInstaller.STATUS_FAILURE_ABORTED -> {
                            FarmRuntimeBus.emitPopup(
                                com.lks.farmroot.core.FarmEvent(
                                    id = System.currentTimeMillis(),
                                    tsEpoch = System.currentTimeMillis() / 1000L,
                                    severity = Severity.MEDIUM,
                                    code = "SYNC_APK",
                                    title = "Установка отменена",
                                    message = "Пользователь отменил установку обновления"
                                )
                            )
                        }
                        else -> {
                            FarmRuntimeBus.emitPopup(
                                com.lks.farmroot.core.FarmEvent(
                                    id = System.currentTimeMillis(),
                                    tsEpoch = System.currentTimeMillis() / 1000L,
                                    severity = Severity.HIGH,
                                    code = "SYNC_APK",
                                    title = "Ошибка установки APK ($status)",
                                    message = msg.ifBlank { "Система отклонила пакет обновления" }
                                )
                            )
                        }
                    }
                }
            }
            ContextCompat.registerReceiver(
                context.applicationContext,
                receiver,
                IntentFilter(installAction),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            installReceiverRegistered = true
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireTransferScreenLock() {
        if (!isFarm) return
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = transferScreenLock ?: pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "farmroot:sync_screen_lock"
            ).apply { setReferenceCounted(false) }.also { transferScreenLock = it }
            wl.acquire(5 * 60_000L)
            ALogger.log("SYNC", "Farm screen sleep lock acquired for transfer")
        } catch (_: Throwable) {
        }
    }

    private fun releaseTransferScreenLock() {
        try {
            transferScreenLock?.let { wl ->
                if (wl.isHeld) {
                    wl.release()
                    ALogger.log("SYNC", "Farm screen sleep lock released")
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun readLocalScriptContent(storage: FarmStorage?): Pair<String, String> {
        val current = FarmPaths.currentScriptFile
        if (isFarm && current.exists() && current.canRead()) {
            val txt = current.readText(Charsets.UTF_8)
            val ver = parseVersionTag(txt).ifBlank { "V3.03.100" }
            return "farm_${ver}.txt" to txt
        }
        val synced = File(context.filesDir, "synced_script.txt")
        if (synced.exists() && synced.canRead()) {
            val txt = synced.readText(Charsets.UTF_8)
            val ver = parseVersionTag(txt).ifBlank { "V3.03.100" }
            return "farm_${ver}.txt" to txt
        }
        val assetTxt = context.assets.open("farm/farm_V3.03.100.txt").bufferedReader().use { it.readText() }
        val ver = parseVersionTag(assetTxt).ifBlank { "V3.03.100" }
        return "farm_${ver}.txt" to assetTxt
    }

    private fun parseVersionTag(content: String): String {
        return Regex("""FARM_VERSION=["']?([^"'\r\n]+)["']?""").find(content)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    fun sendOffer(storage: FarmStorage?, isPullResponse: Boolean = false): Pair<Boolean, String> {
        val offerId = UUID.randomUUID().toString().take(12)
        activeOfferId = offerId
        val (scriptName, scriptContent) = readLocalScriptContent(storage)
        val scriptVer = parseVersionTag(scriptContent).ifBlank { "V3.03.100" }
        val apkFile = resolveLiveApkFile()
        val apkSize = if (apkFile.exists()) apkFile.length() else 0L
        val apkSha256 = if (apkFile.exists()) sha256File(apkFile) else ""

        val pkt = JSONObject().apply {
            put("type", "sync_offer")
            put("offerId", offerId)
            put("isPullResponse", isPullResponse)
            put("fromRoleLabel", if (isFarm) "Ферма" else "Администратор")
            put("isFromFarm", isFarm)
            put("appVersion", BuildConfig.VERSION_NAME)
            put("appVersionCode", BuildConfig.VERSION_CODE.toLong())
            put("scriptVersion", scriptVer)
            put("scriptFileName", scriptName)
            put("apkSizeBytes", apkSize)
            put("apkSha256", apkSha256)
            put("scriptBytes", scriptContent.toByteArray(Charsets.UTF_8).size)
        }
        val ok = sendJson(pkt)
        ALogger.log("SYNC", "TX sync_offer offer=$offerId pull=$isPullResponse app=${BuildConfig.VERSION_NAME}#${BuildConfig.VERSION_CODE} sha=${apkSha256.take(8)} script=$scriptVer ok=$ok")
        return if (ok) {
            true to "Предложение обновления отправлено (${BuildConfig.VERSION_NAME} #${BuildConfig.VERSION_CODE} · $scriptVer). Ожидание..."
        } else {
            false to "Нет активного соединения со второй стороной"
        }
    }

    fun requestPullFromPeer(): Pair<Boolean, String> {
        lastPullRequestedAtMs = System.currentTimeMillis()
        val pkt = JSONObject().apply {
            put("type", "sync_pull_request")
            put("fromRoleLabel", if (isFarm) "Ферма" else "Администратор")
        }
        val ok = sendJson(pkt)
        ALogger.log("SYNC", "TX sync_pull_request ok=$ok")
        return if (ok) {
            true to "Запрос актуальной сборки отправлен. Передача начнётся автоматически..."
        } else {
            lastPullRequestedAtMs = 0L
            false to "Нет активного соединения со второй стороной"
        }
    }

    fun respondToOffer(offer: VersionSyncOffer, accepted: Boolean) {
        FarmRuntimeBus.pendingVersionSync.value = null
        val pkt = JSONObject().apply {
            put("type", "sync_response")
            put("offerId", offer.offerId)
            put("accepted", accepted)
        }
        sendJson(pkt)
        ALogger.log("SYNC", "TX sync_response offer=${offer.offerId} accepted=$accepted")
        if (!accepted) {
            releaseTransferScreenLock()
            FarmRuntimeBus.syncProgress.value = VersionSyncProgress()
        } else {
            acquireTransferScreenLock()
            FarmRuntimeBus.syncProgress.value = VersionSyncProgress(
                active = true,
                label = "Ожидание пакета синхронизации...",
                percent = 2
            )
        }
    }

    fun handleMessage(type: String, msg: JSONObject, storage: FarmStorage?) {
        when (type) {
            "sync_pull_request" -> {
                val requester = msg.optString("fromRoleLabel")
                ALogger.log("SYNC", "RX sync_pull_request from=$requester")
                FarmRuntimeBus.emitPopup(
                    com.lks.farmroot.core.FarmEvent(
                        id = System.currentTimeMillis(),
                        tsEpoch = System.currentTimeMillis() / 1000L,
                        severity = Severity.INFO,
                        code = "SYNC",
                        title = "Передача сборки (${requester})",
                        message = "Отправка ${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE}) по запросу"
                    )
                )
                sendOffer(storage, isPullResponse = true)
            }

            "sync_offer" -> {
                val offer = VersionSyncOffer(
                    offerId = msg.optString("offerId"),
                    fromRoleLabel = msg.optString("fromRoleLabel", if (isFarm) "Администратор" else "Ферма"),
                    appVersion = msg.optString("appVersion", BuildConfig.VERSION_NAME),
                    appVersionCode = msg.optLong("appVersionCode", 0L),
                    scriptVersion = msg.optString("scriptVersion", "V3.03.100"),
                    apkSizeBytes = msg.optLong("apkSizeBytes", 0L),
                    scriptBytes = msg.optInt("scriptBytes", 0),
                    isFromFarm = msg.optBoolean("isFromFarm", !isFarm),
                    sourceSessionId = sourceSessionId
                )
                val isPullResponse = msg.optBoolean("isPullResponse", false)
                val pullAgeMs = System.currentTimeMillis() - lastPullRequestedAtMs
                val initiatedPullHere = isPullResponse && lastPullRequestedAtMs > 0L && pullAgeMs in 0L..45_000L
                expectedApkSha256 = msg.optString("apkSha256", "")
                ALogger.log("SYNC", "RX sync_offer from=${offer.fromRoleLabel} app=${offer.appVersion}#${offer.appVersionCode} pullResp=$isPullResponse autoAccept=$initiatedPullHere")
                if (initiatedPullHere) {
                    lastPullRequestedAtMs = 0L
                    respondToOffer(offer, accepted = true)
                } else {
                    acquireTransferScreenLock()
                    FarmRuntimeBus.pendingVersionSync.value = offer
                    FarmRuntimeBus.emitPopup(
                        com.lks.farmroot.core.FarmEvent(
                            id = System.currentTimeMillis(),
                            tsEpoch = System.currentTimeMillis() / 1000L,
                            severity = Severity.HIGH,
                            code = "SYNC",
                            title = "Синхронизация от: ${offer.fromRoleLabel}",
                            message = "Приложение ${offer.appVersion} (#${offer.appVersionCode}) · Скрипт ${offer.scriptVersion}"
                        )
                    )
                }
            }

            "sync_response" -> {
                val offerId = msg.optString("offerId")
                val accepted = msg.optBoolean("accepted", false)
                ALogger.log("SYNC", "RX sync_response offer=$offerId accepted=$accepted")
                if (!accepted) {
                    releaseTransferScreenLock()
                    FarmRuntimeBus.syncProgress.value = VersionSyncProgress()
                    FarmRuntimeBus.emitPopup(
                        com.lks.farmroot.core.FarmEvent(
                            id = System.currentTimeMillis(),
                            tsEpoch = System.currentTimeMillis() / 1000L,
                            severity = Severity.MEDIUM,
                            code = "SYNC",
                            title = "Синхронизация отменена",
                            message = "Вторая сторона отклонила запрос обновления"
                        )
                    )
                    return
                }
                if (offerId == activeOfferId || activeOfferId.isBlank()) {
                    streamPackageToPeer(offerId, storage)
                }
            }

            "sync_script_data" -> {
                val name = msg.optString("fileName", "farm_sync.txt")
                val content = msg.optString("content", "")
                val ver = msg.optString("scriptVersion", parseVersionTag(content))
                ALogger.log("SYNC", "RX sync_script_data $name ($ver, ${content.length} chars)")
                if (isFarm && storage != null) {
                    val (ok, resMsg) = storage.validateAndInstallCustomScript(name, content)
                    FarmRuntimeBus.emitPopup(
                        com.lks.farmroot.core.FarmEvent(
                            id = System.currentTimeMillis(),
                            tsEpoch = System.currentTimeMillis() / 1000L,
                            severity = if (ok) Severity.INFO else Severity.HIGH,
                            code = "SYNC_SH",
                            title = if (ok) "Скрипт синхронизирован" else "Ошибка скрипта",
                            message = resMsg
                        )
                    )
                } else {
                    // Admin side: check compatibility & cache synced script copy
                    val verNums = Regex("""[Vv]?(\d+)\.(\d+)""").find(ver)
                    val maj = verNums?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val min = verNums?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                    if (maj >= 3 && (maj > 3 || min >= 3) && content.contains("process_app_commands")) {
                        try {
                            File(context.filesDir, "synced_script.txt").writeText(content, Charsets.UTF_8)
                            FarmRuntimeBus.emitPopup(
                                com.lks.farmroot.core.FarmEvent(
                                    id = System.currentTimeMillis(),
                                    tsEpoch = System.currentTimeMillis() / 1000L,
                                    severity = Severity.INFO,
                                    code = "SYNC_SH",
                                    title = "Скрипт $ver сохранён",
                                    message = "Локальная копия скрипта обновлена у администратора"
                                )
                            )
                        } catch (_: Throwable) {}
                    }
                }
            }

            "sync_apk_chunk" -> {
                val seq = msg.optInt("seq", 0)
                val total = msg.optInt("total", 1).coerceAtLeast(1)
                val b64 = msg.optString("b64", "")
                val offerId = msg.optString("offerId", pendingOfferIdForRx).ifBlank { System.currentTimeMillis().toString() }
                if (seq == 0) {
                    acquireTransferScreenLock()
                    closePendingApkStream()
                    expectedApkBytes = msg.optLong("totalBytes", 0L)
                    pendingOfferIdForRx = offerId
                    val cleanOffer = offerId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                    val f = File(context.cacheDir, "sync_update_${cleanOffer}.apk")
                    cleanupOldSyncCacheFiles(f)
                    if (f.exists()) f.delete()
                    pendingApkFile = f
                    pendingApkStream = FileOutputStream(f, false)
                }
                val bytes = try { Base64.decode(b64, Base64.DEFAULT) } catch (_: Throwable) { ByteArray(0) }
                if (bytes.isNotEmpty()) {
                    try {
                        pendingApkStream?.write(bytes)
                    } catch (_: Throwable) {}
                }
                val pct = (((seq + 1) * 100f) / total).toInt().coerceIn(1, 99)
                FarmRuntimeBus.syncProgress.value = VersionSyncProgress(
                    active = true,
                    label = "Загрузка новой версии приложения ($pct%)...",
                    percent = pct
                )
            }

            "sync_apk_done" -> {
                val totalBytes = msg.optLong("totalBytes", expectedApkBytes)
                val expectedSha = msg.optString("apkSha256", expectedApkSha256)
                val appVer = msg.optString("appVersion", "")
                val appCode = msg.optLong("appVersionCode", 0L)
                val file = pendingApkFile
                closePendingApkStream()
                releaseTransferScreenLock()
                FarmRuntimeBus.syncProgress.value = VersionSyncProgress()
                if (file == null || !file.exists() || file.length() < 1_000_000L || (totalBytes > 0L && file.length() != totalBytes)) {
                    ALogger.log("SYNC-ERR", "APK incomplete size=${file?.length()} expected=$totalBytes")
                    FarmRuntimeBus.emitPopup(
                        com.lks.farmroot.core.FarmEvent(
                            id = System.currentTimeMillis(),
                            tsEpoch = System.currentTimeMillis() / 1000L,
                            severity = Severity.HIGH,
                            code = "SYNC_APK",
                            title = "Ошибка передачи APK",
                            message = "Получено ${file?.length() ?: 0} из $totalBytes байт"
                        )
                    )
                    return
                }
                val actualSha = sha256File(file)
                if (expectedSha.isNotBlank() && !actualSha.equals(expectedSha, ignoreCase = true)) {
                    ALogger.log("SYNC-ERR", "APK SHA256 mismatch expected=$expectedSha actual=$actualSha")
                    FarmRuntimeBus.emitPopup(
                        com.lks.farmroot.core.FarmEvent(
                            id = System.currentTimeMillis(),
                            tsEpoch = System.currentTimeMillis() / 1000L,
                            severity = Severity.HIGH,
                            code = "SYNC_APK",
                            title = "Повреждённый APK",
                            message = "Контрольная сумма SHA-256 не совпала. Повторите передачу."
                        )
                    )
                    return
                }
                ALogger.log("SYNC", "APK received OK (${file.length()} bytes, ver=$appVer#$appCode sha=${actualSha.take(8)})")
                triggerApkInstall(file, "$appVer #$appCode".trim())
            }

            "sync_status" -> {
                val ok = msg.optBoolean("ok", true)
                if (!ok) releaseTransferScreenLock()
                val text = msg.optString("message", "")
                if (text.isNotBlank()) {
                    FarmRuntimeBus.emitPopup(
                        com.lks.farmroot.core.FarmEvent(
                            id = System.currentTimeMillis(),
                            tsEpoch = System.currentTimeMillis() / 1000L,
                            severity = if (ok) Severity.INFO else Severity.HIGH,
                            code = "SYNC",
                            title = if (ok) "Синхронизация" else "Ошибка синхронизации",
                            message = text
                        )
                    )
                }
            }
        }
    }

    private fun streamPackageToPeer(offerId: String, storage: FarmStorage?) {
        acquireTransferScreenLock()
        scope.launch(Dispatchers.IO) {
            try {
                FarmRuntimeBus.syncProgress.value = VersionSyncProgress(true, "Отправка скрипта...", 5)
                val (scriptName, scriptContent) = readLocalScriptContent(storage)
                val scriptVer = parseVersionTag(scriptContent).ifBlank { "V3.03.100" }
                sendJson(JSONObject().apply {
                    put("type", "sync_script_data")
                    put("offerId", offerId)
                    put("fileName", scriptName)
                    put("scriptVersion", scriptVer)
                    put("content", scriptContent)
                })

                val apkFile = resolveLiveApkFile()
                if (!apkFile.exists() || apkFile.length() <= 0L) {
                    sendJson(JSONObject().apply {
                        put("type", "sync_status")
                        put("ok", false)
                        put("message", "Не найден APK установленного приложения")
                    })
                    FarmRuntimeBus.syncProgress.value = VersionSyncProgress()
                    return@launch
                }

                val totalBytes = apkFile.length()
                val apkSha256 = sha256File(apkFile)
                val chunkSize = 36 * 1024
                val totalChunks = ((totalBytes + chunkSize - 1) / chunkSize).toInt().coerceAtLeast(1)
                val buf = ByteArray(chunkSize)
                var seq = 0
                apkFile.inputStream().use { ins ->
                    while (true) {
                        val read = ins.read(buf)
                        if (read <= 0) break
                        val b64 = Base64.encodeToString(buf, 0, read, Base64.NO_WRAP)
                        val sent = sendJson(JSONObject().apply {
                            put("type", "sync_apk_chunk")
                            put("offerId", offerId)
                            put("seq", seq)
                            put("total", totalChunks)
                            put("totalBytes", totalBytes)
                            put("b64", b64)
                        })
                        if (!sent) throw IllegalStateException("Канал разорван при передаче APK")
                        seq++
                        val pct = ((seq * 100f) / totalChunks).toInt().coerceIn(5, 99)
                        FarmRuntimeBus.syncProgress.value = VersionSyncProgress(
                            active = true,
                            label = "Отправка обновления ($pct%)...",
                            percent = pct
                        )
                    }
                }
                sendJson(JSONObject().apply {
                    put("type", "sync_apk_done")
                    put("offerId", offerId)
                    put("totalBytes", totalBytes)
                    put("apkSha256", apkSha256)
                    put("appVersion", BuildConfig.VERSION_NAME)
                    put("appVersionCode", BuildConfig.VERSION_CODE.toLong())
                })
                FarmRuntimeBus.syncProgress.value = VersionSyncProgress()
                FarmRuntimeBus.emitPopup(
                    com.lks.farmroot.core.FarmEvent(
                        id = System.currentTimeMillis(),
                        tsEpoch = System.currentTimeMillis() / 1000L,
                        severity = Severity.INFO,
                        code = "SYNC",
                        title = "Пакет отправлен",
                        message = "Приложение ${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE}) и скрипт $scriptVer переданы"
                    )
                )
            } catch (t: Throwable) {
                FarmRuntimeBus.syncProgress.value = VersionSyncProgress()
                ALogger.log("SYNC-ERR", "Send failed: ${t.message}")
                FarmRuntimeBus.emitPopup(
                    com.lks.farmroot.core.FarmEvent(
                        id = System.currentTimeMillis(),
                        tsEpoch = System.currentTimeMillis() / 1000L,
                        severity = Severity.HIGH,
                        code = "SYNC_ERR",
                        title = "Сбой отправки",
                        message = t.message ?: "Ошибка передачи"
                    )
                )
            } finally {
                releaseTransferScreenLock()
            }
        }
    }

    private fun triggerApkInstall(apkFile: File, appVer: String) {
        if (isFarm) {
            // Try clean silent root install + relaunch first, fall back to standard installer
            scope.launch(Dispatchers.IO) {
                val (hasRoot, _) = RootShell.checkRoot()
                if (hasRoot) {
                    FarmPaths.ensureDirectories()
                    val dst = File(FarmPaths.stateDir, "sync_update.apk")
                    try {
                        apkFile.copyTo(dst, overwrite = true)
                        val safe = dst.absolutePath.replace("'", "'\\''")
                        val sh = File(FarmPaths.stateDir, ".sync_install_apk.sh")
                        sh.writeText(
                            "#!/system/bin/sh\n" +
                                "sleep 0.6\n" +
                                "cp -f '$safe' /data/local/tmp/farmroot_sync.apk && chmod 644 /data/local/tmp/farmroot_sync.apk && " +
                                "pm install -r -d /data/local/tmp/farmroot_sync.apk >/sdcard/farmvers/database/logs/apk_sync_install.log 2>&1\n" +
                                "rm -f /data/local/tmp/farmroot_sync.apk '$safe' 2>/dev/null || true\n" +
                                "am start -n com.lks.farmroot/.MainActivity >/dev/null 2>&1 || true\n",
                            Charsets.UTF_8
                        )
                        RootShell.exec("chmod 755 '${sh.absolutePath}'; nohup /system/bin/sh '${sh.absolutePath}' >/dev/null 2>&1 </dev/null &", 4L)
                        FarmRuntimeBus.emitPopup(
                            com.lks.farmroot.core.FarmEvent(
                                id = System.currentTimeMillis(),
                                tsEpoch = System.currentTimeMillis() / 1000L,
                                severity = Severity.INFO,
                                code = "SYNC_APK",
                                title = "Установка APK $appVer...",
                                message = "Обновление и перезапуск фермы"
                            )
                        )
                        return@launch
                    } catch (_: Throwable) {
                    }
                }
                openAndroidInstallerSession(apkFile)
            }
        } else {
            openAndroidInstallerSession(apkFile)
        }
    }

    private fun openAndroidInstallerSession(apkFile: File) {
        if (!PermissionHelper.canInstallPackages(context)) {
            ALogger.log("SYNC-ERR", "Missing REQUEST_INSTALL_PACKAGES permission")
            FarmRuntimeBus.emitPopup(
                com.lks.farmroot.core.FarmEvent(
                    id = System.currentTimeMillis(),
                    tsEpoch = System.currentTimeMillis() / 1000L,
                    severity = Severity.HIGH,
                    code = "SYNC_APK",
                    title = "Нужно разрешение на установку APK",
                    message = "Включите «Установка неизвестных приложений» для FARM-ROOT — сборка уже загружена"
                )
            )
            PermissionHelper.openUnknownAppSourcesSettings(context)
            return
        }
        scope.launch(Dispatchers.IO) {
            var session: PackageInstaller.Session? = null
            try {
                ensureInstallReceiverRegistered()
                val pi = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                val sessionId = pi.createSession(params)
                val activeSession = pi.openSession(sessionId)
                session = activeSession
                activeSession.openWrite("base.apk", 0L, apkFile.length()).use { out ->
                    apkFile.inputStream().use { ins ->
                        ins.copyTo(out, 65536)
                    }
                    activeSession.fsync(out)
                }
                val statusIntent = Intent(installAction).setPackage(context.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val piSender = PendingIntent.getBroadcast(context, sessionId, statusIntent, flags).intentSender
                activeSession.commit(piSender)
                activeSession.close()
                session = null
                ALogger.log("SYNC-APK", "PackageInstaller session $sessionId committed (${apkFile.name}, ${apkFile.length()}B)")
            } catch (t: Throwable) {
                try { session?.abandon() } catch (_: Throwable) {}
                ALogger.log("SYNC-ERR", "Session installer failed, fallback ACTION_VIEW: ${t.message}")
                openAndroidInstallerLegacy(apkFile)
            }
        }
    }

    private fun openAndroidInstallerLegacy(apkFile: File) {
        try {
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        } catch (t: Throwable) {
            ALogger.log("SYNC-ERR", "openAndroidInstallerLegacy failed: ${t.message}")
            FarmRuntimeBus.emitPopup(
                com.lks.farmroot.core.FarmEvent(
                    id = System.currentTimeMillis(),
                    tsEpoch = System.currentTimeMillis() / 1000L,
                    severity = Severity.HIGH,
                    code = "SYNC_APK",
                    title = "Не удалось открыть установщик",
                    message = t.message ?: "Разрешите установку из этого источника"
                )
            )
        }
    }

    private fun closePendingApkStream() {
        try { pendingApkStream?.flush() } catch (_: Throwable) {}
        try { pendingApkStream?.close() } catch (_: Throwable) {}
        pendingApkStream = null
    }
}
