package com.lks.farmroot.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.lks.farmroot.core.*
import com.lks.farmroot.data.FarmStorage
import com.lks.farmroot.transport.AdminClientManager
import com.lks.farmroot.transport.FarmServerManager
import com.lks.farmroot.transport.Protocol
import kotlinx.coroutines.*
import org.json.JSONObject

class FarmForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: AppPrefs
    private lateinit var storage: FarmStorage

    private var serverManager: FarmServerManager? = null
    private var adminClient: AdminClientManager? = null
    private var pollJob: Job? = null
    private var currentMode: DeviceRole = DeviceRole.UNSET
    private var lastDischargingThreshold = 101
    private var fullChargeNotified = false
    private var systemEventReceiver: BroadcastReceiver? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var farmWakeLock: PowerManager.WakeLock? = null
    @Volatile private var lastNetSummary: String = ""
    @Volatile private var hadVpnTransport: Boolean = false
    @Volatile private var vpnHealJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        prefs = AppPrefs(this)
        ALogger.init(this, prefs.alogsEnabled)
        storage = FarmStorage(this, prefs)
        NotificationHelper.ensureChannels(this)
        activeInstance = this
        registerAlogsSystemMonitors()
    }

    private fun isMacroRunningNow(): Boolean {
        return try {
            val f = com.lks.farmroot.data.FarmPaths.runningLockFile
            if (!f.exists()) return false
            val ageMs = System.currentTimeMillis() - f.lastModified()
            ageMs in 0..90_000L
        } catch (_: Throwable) {
            false
        }
    }

    private fun scheduleReactiveVpnHeal(reason: String) {
        if (prefs.role != DeviceRole.FARM || !prefs.onboardingDone) return
        if (!storage.isHappVpnEnabled()) return
        vpnHealJob?.cancel()
        vpnHealJob = scope.launch {
            delay(2500L)
            if (isActive && !isMacroRunningNow()) {
                storage.autoHealHappVpnIfNeeded(reason, minCooldownSec = 35L)
            }
        }
    }

    private fun registerAlogsSystemMonitors() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (!ALogger.isEnabled) return
                val act = intent?.action ?: return
                val macro = isMacroRunningNow()
                val role = prefs.role.id.uppercase()
                when (act) {
                    Intent.ACTION_SCREEN_ON -> {
                        ALogger.log("PWR", "[$role] SCREEN_ON (macroRunning=$macro)")
                        if (!macro) {
                            ALogger.log("USER-EXT", "[$role] Экран включён вне макроса (внешнее действие или уведомление)")
                        }
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        ALogger.log("PWR", "[$role] SCREEN_OFF (macroRunning=$macro)")
                        if (macro) {
                            ALogger.log("USER-EXT", "[$role] Экран погас ВО ВРЕМЯ макроса (кнопка питания или таймаут экрана!)")
                        }
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        if (macro) {
                            ALogger.log("PWR", "[$role] KEYGUARD_UNLOCKED (macroRunning=true, wake_screen)")
                        } else {
                            ALogger.log("PWR", "[$role] KEYGUARD_UNLOCKED (macroRunning=false)")
                            ALogger.log("USER-EXT", "[$role] Экран разблокирован вручную (вне макроса)")
                        }
                    }
                    @Suppress("DEPRECATION")
                    Intent.ACTION_CLOSE_SYSTEM_DIALOGS -> {
                        val reason = intent.getStringExtra("reason") ?: "unknown"
                        if (reason == "dream" || reason == "lock") {
                            ALogger.log("PWR", "[$role] Системный переход экрана ($reason, macroRunning=$macro)")
                        } else {
                            ALogger.log("USER-EXT", "[$role] Системный жест/кнопка ($reason) — возможен ручной выход в Home/Recents (macroRunning=$macro)")
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> ALogger.log("PWR", "[$role] Кабель питания подключён")
                    Intent.ACTION_POWER_DISCONNECTED -> ALogger.log("PWR", "[$role] Кабель питания отключён")
                }
            }
        }
        systemEventReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            @Suppress("DEPRECATION")
            addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        try {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        } catch (_: Throwable) {
        }

        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            hadVpnTransport = storage.isHappVpnActive(allowRootFallback = false)
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (ALogger.isEnabled) {
                        ALogger.log("NET", "Сеть доступна ($network)")
                    }
                }

                override fun onLost(network: Network) {
                    val wasVpn = hadVpnTransport
                    lastNetSummary = "LOST"
                    if (ALogger.isEnabled) {
                        ALogger.log("NET", "Сеть ПОТЕРЯНА ($network) — обрыв Wi-Fi / LTE / VPN")
                    }
                    if (wasVpn && !storage.isHappVpnActive(allowRootFallback = false)) {
                        hadVpnTransport = false
                        scheduleReactiveVpnHeal("Мост VPN отключился")
                    }
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val hasVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                        storage.isHappVpnActive(allowRootFallback = false)
                    val prevVpn = hadVpnTransport
                    hadVpnTransport = hasVpn
                    val parts = buildList {
                        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WIFI")
                        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("CELL")
                        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
                        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) add("OK") else add("NO_INET")
                    }.joinToString("+")
                    if (parts != lastNetSummary) {
                        lastNetSummary = parts
                        if (ALogger.isEnabled) {
                            ALogger.log("NET", "Состояние сети: [$parts]")
                        }
                    }
                    if (prevVpn && !hasVpn) {
                        scheduleReactiveVpnHeal("Обрыв VPN-моста [$parts]")
                    }
                }
            }
            netCallback = cb
            cm?.registerDefaultNetworkCallback(cb)
        } catch (_: Throwable) {
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action.orEmpty()
        val notif = NotificationHelper.buildServiceNotification(
            this,
            "FARM-ROOT 3.03.100",
            if (prefs.role == DeviceRole.FARM) "Ферма активна (BT + Wi-Fi)" else "Админ-подключение активно"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                0
            }
            if (type != 0) startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif, type)
            else startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif)
        } else {
            startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif)
        }

        if (action == ACTION_BOOT_AUTOSTART) {
            handleBootAutostart()
        }

        ensureRoleMode()
        if (action == ACTION_RECONNECT_ADMIN) {
            adminClient?.reconnectNow()
        }
        return START_STICKY
    }

    fun ensureRoleMode() {
        val role = prefs.role
        if (role != currentMode) {
            stopModeManagers()
            currentMode = role
            when (role) {
                DeviceRole.FARM -> startFarmMode()
                DeviceRole.ADMIN -> startAdminMode()
                DeviceRole.UNSET -> {}
            }
        }
    }

    private fun acquireFarmWakeLock() {
        try {
            if (farmWakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "farmroot:farm_engine_lock").apply {
                setReferenceCounted(false)
            }
            wl.acquire()
            farmWakeLock = wl
            ALogger.log("PWR", "[FARM] Acquired PARTIAL_WAKE_LOCK (Doze protection)")
        } catch (t: Throwable) {
            ALogger.log("PWR", "[FARM] Failed to acquire wake lock: ${t.message}")
        }
    }

    private fun releaseFarmWakeLock() {
        try {
            farmWakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
        } catch (_: Throwable) {
        }
        farmWakeLock = null
    }

    private fun applyBackgroundKeepAliveViaRoot() {
        scope.launch {
            try {
                RootShell.exec(
                    "for pkg in com.lks.farmroot com.termux com.happproxy; do " +
                        "dumpsys deviceidle whitelist +\$pkg >/dev/null 2>&1 || true; " +
                        "cmd appops set \$pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true; " +
                        "cmd appops set \$pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true; " +
                        "done; " +
                        "for p in \$(pidof com.lks.farmroot com.termux 2>/dev/null); do " +
                        "echo -1000 > /proc/\$p/oom_score_adj 2>/dev/null || true; " +
                        "done",
                    6L
                )
            } catch (_: Throwable) {
            }
        }
    }

    private fun startFarmMode() {
        acquireFarmWakeLock()
        applyBackgroundKeepAliveViaRoot()
        storage.resumeIfAdminPaused()
        NotificationHelper.clearPinnedAdminDisconnect(this)
        scope.launch {
            if (storage.syncBundledV303ScriptIfUpdated()) {
                val snap = storage.buildSnapshot(false, "", 0)
                if (snap.scriptRunning && !snap.paused && !isMacroRunningNow()) {
                    storage.stopFarmScript()
                    delay(400L)
                    storage.startFarmScript()
                }
            }
        }
        val srv = FarmServerManager(this, prefs, storage)
        serverManager = srv
        srv.start()

        var lastTgBotLineCount = 0
        var lastMacroLineCount = 0
        var lastCrashLineCount = 0
        var lastObservedFg = ""
        val serviceStartedMs = System.currentTimeMillis()
        var lastKeepAliveMs = serviceStartedMs
        var lastVpnAutoCheckMs = 0L
        var wasScriptRunning = false
        var lastStallRestartMs = 0L
        val seenEventIds = ArrayDeque<Long>()
        val seenEventSet = HashSet<Long>()
        storage.readEvents(40).forEach { ev ->
            if (ev.id <= prefs.lastSeenEventId && seenEventSet.add(ev.id)) {
                seenEventIds.addLast(ev.id)
            }
        }

        pollJob = scope.launch {
            while (isActive) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                val screenInteractive = try { pm?.isInteractive ?: true } catch (_: Throwable) { true }
                val hasAdmins = srv.hasConnectedAdmins()
                val nowMs = System.currentTimeMillis()
                try {
                    acquireFarmWakeLock()
                    if (nowMs - lastKeepAliveMs > 30 * 60_000L) {
                        lastKeepAliveMs = nowMs
                        applyBackgroundKeepAliveViaRoot()
                    }
                    storage.touchAppActive()
                    srv.broadcastSnapshot()
                    val snapNow = FarmRuntimeBus.snapshot.value
                    val quietNow = storage.isQuietModeActive()

                    if (prefs.onboardingDone &&
                        !snapNow.paused &&
                        !snapNow.safeMode &&
                        storage.isHappVpnEnabled() &&
                        !snapNow.vpnActive &&
                        !isMacroRunningNow() &&
                        nowMs - lastVpnAutoCheckMs > 15_000L
                    ) {
                        lastVpnAutoCheckMs = nowMs
                        scope.launch {
                            storage.autoHealHappVpnIfNeeded("Автопроверка: Happ VPN выключен", minCooldownSec = 45L)
                        }
                    }

                    // Watchdog: detect stalled/frozen script engine when Farm should be running
                    val hbRaw = try {
                        com.lks.farmroot.data.FarmPaths.heartbeatFile.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull() ?: 0L
                    } catch (_: Throwable) { 0L }
                    val hbAgeSec = if (hbRaw > 0L) (nowMs / 1000L) - hbRaw else Long.MAX_VALUE
                    if (snapNow.scriptRunning) {
                        wasScriptRunning = true
                    } else if (prefs.onboardingDone &&
                        snapNow.scriptInstalled &&
                        !snapNow.paused &&
                        !snapNow.safeMode &&
                        !isMacroRunningNow() &&
                        hbAgeSec >= 60L &&
                        (wasScriptRunning || nowMs - serviceStartedMs > 60_000L) &&
                        nowMs - lastStallRestartMs > 90_000L
                    ) {
                        lastStallRestartMs = nowMs
                        wasScriptRunning = false
                        ALogger.log("SYS-ERR", "Script heartbeat stale/missing (${hbAgeSec}s >= 60s) while Farm active -> restarting engine")
                        val ev = FarmEvent(
                            id = nowMs,
                            tsEpoch = nowMs / 1000L,
                            severity = Severity.HIGH,
                            code = "ENGINE_STALL",
                            title = "Движок фермы не отвечает",
                            message = "Пульс скрипта пропал (>60с). Выполняется автоматический перезапуск."
                        )
                        if (seenEventSet.add(ev.id)) {
                            seenEventIds.addLast(ev.id)
                        }
                        storage.recordLocalEvent(ev)
                        FarmRuntimeBus.emitPopup(ev)
                        NotificationHelper.postEventNotification(this@FarmForegroundService, prefs, quietNow, ev)
                        srv.broadcastEvent(ev)
                        storage.stopFarmScript()
                        delay(500L)
                        storage.startFarmScript()
                    }

                    // Forced ALOGS streams: TG-bot/XML/User-Ext + macro.log + crashes.log + focus watchdog
                    if (ALogger.isEnabled) {
                        fun tailNewLines(file: java.io.File, prevCount: Int, onLine: (String) -> Unit): Int {
                            if (!file.exists() || !file.canRead()) return 0
                            val all = file.readLines(Charsets.UTF_8)
                            val startIdx = if (all.size < prevCount) 0 else prevCount
                            if (all.size > startIdx) {
                                all.subList(startIdx, all.size).forEach { l ->
                                    if (l.isNotBlank()) onLine(l)
                                }
                            }
                            return all.size
                        }
                        try {
                            lastTgBotLineCount = tailNewLines(com.lks.farmroot.data.FarmPaths.tgBotsOnlyLogFile, lastTgBotLineCount) { l ->
                                ALogger.logTaggedLine("TG-BOT", l)
                            }
                            lastMacroLineCount = tailNewLines(com.lks.farmroot.data.FarmPaths.macroLogFile, lastMacroLineCount) { l ->
                                ALogger.log("MACRO", l)
                            }
                            lastCrashLineCount = tailNewLines(com.lks.farmroot.data.FarmPaths.crashLogFile, lastCrashLineCount) { l ->
                                ALogger.log("SYS-ERR", l)
                            }
                            if (screenInteractive && isMacroRunningNow()) {
                                val fgOut = RootShell.exec(
                                    "dumpsys window displays 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | head -n 2",
                                    2L
                                ).stdout.replace("\n", " ").trim()
                                val pkgMatch = Regex("""([a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+)/""").find(fgOut)
                                val fgPkg = pkgMatch?.groupValues?.get(1).orEmpty()
                                if (fgPkg.isNotBlank() && fgPkg != lastObservedFg) {
                                    lastObservedFg = fgPkg
                                    ALogger.log("FG", "Focus -> $fgPkg | raw=${fgOut.take(140)}")
                                    val expectedFg = fgPkg == packageName ||
                                        fgPkg.startsWith("org.telegram") ||
                                        fgPkg.startsWith("com.happproxy") ||
                                        fgPkg.contains("inputmethod") ||
                                        fgPkg == "android"
                                    if (isMacroRunningNow() && !expectedFg) {
                                        ALogger.log(
                                            "USER-EXT",
                                            "ВМЕШАТЕЛЬСТВО: во время макроса фокус ушёл на '$fgPkg' (сворачивание/шторка/стороннее окно)"
                                        )
                                    }
                                }
                            }
                        } catch (_: Throwable) {
                        }
                    } else {
                        lastTgBotLineCount = 0
                        lastMacroLineCount = 0
                        lastCrashLineCount = 0
                        lastObservedFg = ""
                    }

                    // Battery discharge & full-charge alerts -> Popup + Android System + Telegram
                    val bat = snapNow.batteryPercent
                    val chg = snapNow.charging
                    if (bat in 0..100) {
                        if (chg) {
                            lastDischargingThreshold = 101
                            if (bat >= 100 && !fullChargeNotified) {
                                fullChargeNotified = true
                                val ev = FarmEvent(
                                    id = System.currentTimeMillis(),
                                    tsEpoch = System.currentTimeMillis() / 1000L,
                                    severity = Severity.INFO,
                                    code = "BAT_FULL",
                                    title = "Ферма полностью заряжена (100%)",
                                    message = "Можно отсоединить кабель питания."
                                )
                                if (seenEventSet.add(ev.id)) seenEventIds.addLast(ev.id)
                                storage.recordLocalEvent(ev)
                                FarmRuntimeBus.emitPopup(ev)
                                NotificationHelper.postEventNotification(this@FarmForegroundService, prefs, quietNow, ev)
                                srv.broadcastEvent(ev)
                                storage.enqueueScriptCommand("battery_tg_notify", "🔋 Ферма заряжена (100%)! Можно отсоединить кабель питания.")
                            } else if (bat <= 95) {
                                fullChargeNotified = false
                            }
                        } else {
                            if (bat <= 95) fullChargeNotified = false
                            val threshold = when {
                                bat <= 10 -> 10
                                bat <= 15 -> 15
                                bat <= 25 -> 25
                                else -> 101
                            }
                            if (threshold < lastDischargingThreshold) {
                                lastDischargingThreshold = threshold
                                val sev = when (threshold) {
                                    10 -> Severity.CRITICAL
                                    15 -> Severity.HIGH
                                    else -> Severity.MEDIUM
                                }
                                val ev = FarmEvent(
                                    id = System.currentTimeMillis(),
                                    tsEpoch = System.currentTimeMillis() / 1000L,
                                    severity = sev,
                                    code = "BAT_LOW",
                                    title = "Ферма разряжается ($bat%)",
                                    message = if (bat <= 10) "Критически низкий заряд! Подключите зарядку немедленно."
                                    else "Низкий заряд батареи, рекомендуется подключить кабель."
                                )
                                if (seenEventSet.add(ev.id)) seenEventIds.addLast(ev.id)
                                storage.recordLocalEvent(ev)
                                FarmRuntimeBus.emitPopup(ev)
                                NotificationHelper.postEventNotification(this@FarmForegroundService, prefs, quietNow, ev)
                                srv.broadcastEvent(ev)
                                storage.enqueueScriptCommand(
                                    "battery_tg_notify",
                                    "🪫 Внимание: ферма разряжается ($bat%)! Подключите зарядку."
                                )
                            } else if (bat > 30) {
                                lastDischargingThreshold = 101
                            }
                        }
                    }

                    // Poll new events from script
                    val events = storage.readEvents(40)
                    val maxId = events.maxOfOrNull { it.id } ?: 0L
                    if (events.isEmpty() || maxId < prefs.lastSeenEventId) {
                        prefs.lastSeenEventId = 0L
                        seenEventIds.clear()
                        seenEventSet.clear()
                    }
                    val lastId = prefs.lastSeenEventId
                    val minRecentTs = (nowMs / 1000L) - 15L
                    val fresh = events.filter { ev ->
                        if (seenEventSet.contains(ev.id)) false
                        else ev.id > lastId || ev.tsEpoch >= minRecentTs
                    }
                    if (fresh.isNotEmpty()) {
                        val newMax = fresh.maxOf { it.id }
                        if (newMax > prefs.lastSeenEventId) prefs.lastSeenEventId = newMax
                        for (ev in fresh) {
                            if (seenEventSet.add(ev.id)) {
                                seenEventIds.addLast(ev.id)
                                while (seenEventIds.size > 200) {
                                    seenEventSet.remove(seenEventIds.removeFirst())
                                }
                            }
                            ALogger.log("EVENT", "${ev.severity.name} [${ev.code}] ${ev.title} | ${ev.message}")
                            FarmRuntimeBus.emitPopup(ev)
                            NotificationHelper.postEventNotification(this@FarmForegroundService, prefs, quietNow, ev)
                            srv.broadcastEvent(ev)
                        }
                    }
                } catch (_: Throwable) {
                }
                val delayMs = when {
                    ALogger.isEnabled -> 1500L
                    screenInteractive || hasAdmins -> 2000L
                    else -> 5000L
                }
                delay(delayMs)
            }
        }
    }

    private fun startAdminMode() {
        val cli = AdminClientManager(this, prefs)
        adminClient = cli
        cli.startAutoConnect()
    }

    private fun stopModeManagers() {
        releaseFarmWakeLock()
        pollJob?.cancel()
        pollJob = null
        serverManager?.stop()
        serverManager = null
        adminClient?.stop()
        adminClient = null
    }

    private fun handleBootAutostart() {
        if (prefs.readBootRole() != DeviceRole.FARM || !prefs.readBootAutostartEnabled()) return
        val delaySec = prefs.readBootAutostartDelaySec().coerceIn(3, 300)
        scope.launch {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "farmroot:boot_autostart")
            try {
                wl?.acquire((delaySec + 45) * 1000L)
                delay(delaySec * 1000L)
                // 1. Open Happ VPN first and tap Power button once before starting checks & engine
                val (vpnOk, vpnMsg) = storage.runHappVpnTaps(1, returnToApp = false)
                // 2. Start farm engine (runs Telegram checks, bots & timers)
                val (ok, msg) = storage.startFarmScript()
                // 3. Ensure app UI is open cleanly
                RootShell.exec("am start -n com.lks.farmroot/.MainActivity >/dev/null 2>&1 || true", 4L)
                val ev = FarmEvent(
                    id = System.currentTimeMillis(),
                    tsEpoch = System.currentTimeMillis() / 1000L,
                    severity = if (ok) Severity.INFO else Severity.HIGH,
                    code = "BOOT_AUTO",
                    title = if (ok) "Автозапуск выполнен" else "Ошибка автозапуска",
                    message = "${if (vpnOk) "Happ VPN включён" else vpnMsg} · $msg (${delaySec}с)"
                )
                FarmRuntimeBus.emitPopup(ev)
                NotificationHelper.postEventNotification(
                    this@FarmForegroundService,
                    prefs,
                    storage.isQuietModeActive(),
                    ev
                )
            } finally {
                try { if (wl?.isHeld == true) wl.release() } catch (_: Throwable) {}
            }
        }
    }

    fun getAdminClient(): AdminClientManager? = adminClient
    fun getServerManager(): FarmServerManager? = serverManager

    suspend fun dispatchLocalAction(action: String, params: JSONObject = JSONObject()): Pair<Boolean, String> {
        return withContext(Dispatchers.IO) {
            val res = storage.executeActionJson(action, params)
            if (action == "resume") {
                serverManager?.clearDisconnectBannerLocally()
            }
            FarmRuntimeBus.snapshot.value = storage.buildSnapshot(
                adminDisconnected = FarmRuntimeBus.snapshot.value.adminDisconnected,
                serverIp = FarmServerManager.getLocalIpAddress(),
                serverPort = Protocol.DEFAULT_TCP_PORT
            )
            serverManager?.broadcastSnapshot()
            res
        }
    }

    override fun onDestroy() {
        activeInstance = null
        try {
            systemEventReceiver?.let { unregisterReceiver(it) }
        } catch (_: Throwable) {
        }
        systemEventReceiver = null
        try {
            netCallback?.let { cb ->
                (getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.unregisterNetworkCallback(cb)
            }
        } catch (_: Throwable) {
        }
        netCallback = null
        stopModeManagers()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.lks.farmroot.action.START"
        const val ACTION_BOOT_AUTOSTART = "com.lks.farmroot.action.BOOT_AUTOSTART"
        const val ACTION_RECONNECT_ADMIN = "com.lks.farmroot.action.RECONNECT_ADMIN"

        @Volatile var activeInstance: FarmForegroundService? = null
            private set

        fun start(context: Context, action: String = ACTION_START) {
            val i = Intent(context, FarmForegroundService::class.java).apply {
                this.action = action
            }
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (_: Throwable) {
                try { context.startService(i) } catch (_: Throwable) {}
            }
        }
    }
}

