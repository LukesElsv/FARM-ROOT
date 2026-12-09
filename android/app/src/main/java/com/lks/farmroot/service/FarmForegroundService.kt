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
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.lks.farmroot.core.*
import com.lks.farmroot.data.FarmPaths
import com.lks.farmroot.data.FarmStorage
import com.lks.farmroot.transport.AdminClientManager
import com.lks.farmroot.transport.FarmServerManager
import com.lks.farmroot.transport.Protocol
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File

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
    private var farmWifiLock: WifiManager.WifiLock? = null
    @Volatile private var lastNetSummary: String = ""
    @Volatile private var hadVpnTransport: Boolean = false
    @Volatile private var vpnHealJob: Job? = null
    @Volatile private var bootAutostartInProgress: Boolean = false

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
            val f = FarmPaths.runningLockFile
            if (!f.exists()) return false
            val ageMs = System.currentTimeMillis() - f.lastModified()
            ageMs in 0..90_000L
        } catch (_: Throwable) {
            false
        }
    }

    private fun scheduleReactiveVpnHeal(reason: String) {
        if (prefs.role != DeviceRole.FARM || !prefs.onboardingDone) return
        if (isRecentUserScreenOff()) return
        if (!storage.isHappVpnEnabled()) return
        vpnHealJob?.cancel()
        vpnHealJob = scope.launch {
            delay(2500L)
            if (isActive && !isMacroRunningNow() && !isRecentUserScreenOff()) {
                storage.autoHealHappVpnIfNeeded(reason, minCooldownSec = 35L)
            }
        }
    }

    private fun registerAlogsSystemMonitors() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val act = intent?.action ?: return
                val macro = isMacroRunningNow()
                when (act) {
                    Intent.ACTION_SCREEN_ON -> {
                        lastUserScreenOffMs = 0L
                        if (ALogger.isEnabled) {
                            val role = prefs.role.id.uppercase()
                            ALogger.log("PWR", "[$role] SCREEN_ON (macroRunning=$macro)")
                            if (!macro) {
                                ALogger.log("USER-EXT", "[$role] Экран включён вне макроса (внешнее действие или уведомление)")
                            }
                        }
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        if (!macro) {
                            lastUserScreenOffMs = System.currentTimeMillis()
                            vpnHealJob?.cancel()
                        }
                        if (ALogger.isEnabled) {
                            val role = prefs.role.id.uppercase()
                            ALogger.log("PWR", "[$role] SCREEN_OFF (macroRunning=$macro)")
                            if (macro) {
                                ALogger.log("USER-EXT", "[$role] Экран погас ВО ВРЕМЯ макроса (кнопка питания или таймаут экрана!)")
                            }
                        }
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        lastUserScreenOffMs = 0L
                        if (ALogger.isEnabled) {
                            val role = prefs.role.id.uppercase()
                            if (macro) {
                                ALogger.log("PWR", "[$role] KEYGUARD_UNLOCKED (macroRunning=true, wake_screen)")
                            } else {
                                ALogger.log("PWR", "[$role] KEYGUARD_UNLOCKED (macroRunning=false)")
                                ALogger.log("USER-EXT", "[$role] Экран разблокирован вручную (вне макроса)")
                            }
                        }
                    }
                    @Suppress("DEPRECATION")
                    Intent.ACTION_CLOSE_SYSTEM_DIALOGS -> {
                        if (ALogger.isEnabled) {
                            val role = prefs.role.id.uppercase()
                            val reason = intent.getStringExtra("reason") ?: "unknown"
                            if (reason == "dream" || reason == "lock") {
                                ALogger.log("PWR", "[$role] Системный переход экрана ($reason, macroRunning=$macro)")
                            } else {
                                ALogger.log("USER-EXT", "[$role] Системный жест/кнопка ($reason) — возможен ручной выход в Home/Recents (macroRunning=$macro)")
                            }
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> if (ALogger.isEnabled) ALogger.log("PWR", "[${prefs.role.id.uppercase()}] Кабель питания подключён")
                    Intent.ACTION_POWER_DISCONNECTED -> if (ALogger.isEnabled) ALogger.log("PWR", "[${prefs.role.id.uppercase()}] Кабель питания отключён")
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

    private fun isColorOs(): Boolean = prefs.isColorOsBrain()

    private fun startForegroundCompat() {
        val notif = NotificationHelper.buildServiceNotification(
            this,
            "FARM-ROOT 3.03.100",
            if (prefs.role == DeviceRole.FARM) "Ферма активна (BT + Wi-Fi)" else "Админ-подключение активно"
        )
        if (!isColorOs()) {
            // AOSP brain (NABL4): standard foreground service types
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                if (PermissionHelper.isBluetoothGranted(this)) {
                    type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                }
                if (type != 0) startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif, type)
                else startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif)
            } else {
                startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif)
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val candidates = buildList {
                if (PermissionHelper.isBluetoothGranted(this@FarmForegroundService)) {
                    add(ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                }
                add(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                add(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            }
            var started = false
            for (type in candidates) {
                try {
                    startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif, type)
                    started = true
                    break
                } catch (_: Throwable) {
                }
            }
            if (!started) {
                try { startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif) } catch (_: Throwable) {}
            }
        } else {
            try { startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif) } catch (_: Throwable) {}
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action.orEmpty()
        startForegroundCompat()

        if (action == ACTION_BOOT_AUTOSTART) {
            handleBootAutostart()
        }

        ensureRoleMode()
        if (isColorOs()) {
            ServiceWatchdogReceiver.scheduleNextTick(this)
        }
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

    private fun acquireFarmLocks() {
        try {
            if (farmWakeLock?.isHeld != true) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm != null) {
                    val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "farmroot:farm_engine_lock").apply {
                        setReferenceCounted(false)
                    }
                    wl.acquire()
                    farmWakeLock = wl
                    ALogger.log("PWR", "[FARM] Acquired PARTIAL_WAKE_LOCK (Doze protection)")
                }
            }
        } catch (t: Throwable) {
            ALogger.log("PWR", "[FARM] Failed to acquire wake lock: ${t.message}")
        }
        if (!isColorOs()) return
        try {
            if (farmWifiLock?.isHeld != true) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                if (wm != null) {
                    @Suppress("DEPRECATION")
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    val wfl = wm.createWifiLock(mode, "farmroot:wifi_lock").apply {
                        setReferenceCounted(false)
                    }
                    wfl.acquire()
                    farmWifiLock = wfl
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseFarmLocks() {
        try {
            farmWakeLock?.let { wl -> if (wl.isHeld) wl.release() }
        } catch (_: Throwable) {
        }
        farmWakeLock = null
        try {
            farmWifiLock?.let { wfl -> if (wfl.isHeld) wfl.release() }
        } catch (_: Throwable) {
        }
        farmWifiLock = null
    }

    private fun applyBackgroundKeepAliveViaRoot() {
        scope.launch {
            try {
                if (!isColorOs()) {
                    // AOSP brain (NABL4)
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
                    return@launch
                }
                val happPkg = storage.happPackage()
                RootShell.exec(
                    "for pkg in com.lks.farmroot com.termux $happPkg; do " +
                        "dumpsys deviceidle whitelist +\$pkg >/dev/null 2>&1 || true; " +
                        "am set-standby-bucket \$pkg active >/dev/null 2>&1 || true; " +
                        "cmd activity set-inactive \$pkg false >/dev/null 2>&1 || true; " +
                        "cmd appops set \$pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1 || true; " +
                        "cmd appops set \$pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true; " +
                        "cmd appops set \$pkg START_FOREGROUND allow >/dev/null 2>&1 || true; " +
                        "cmd appops set \$pkg WAKE_LOCK allow >/dev/null 2>&1 || true; " +
                        "cmd appops set \$pkg BOOT_COMPLETED allow >/dev/null 2>&1 || true; " +
                        "cmd appops set \$pkg AUTO_START allow >/dev/null 2>&1 || true; " +
                        "done; " +
                        "for p in \$(pidof com.lks.farmroot com.termux 2>/dev/null) \$(pgrep -f '[f]arm_current|[f]arm_V3|[f]arm_root' 2>/dev/null); do " +
                        "echo -1000 > /proc/\$p/oom_score_adj 2>/dev/null || true; " +
                        "done",
                    8L
                )
            } catch (_: Throwable) {
            }
        }
    }

    fun syncBootAutostartHookAsync() {
        scope.launch {
            try {
                storage.syncRootBootAutostartScript()
            } catch (_: Throwable) {
            }
        }
    }

    fun onFarmResumedAsync() {
        scope.launch {
            try {
                if (prefs.role != DeviceRole.FARM) return@launch
                if (!storage.isScriptProcessAlive()) {
                    storage.startFarmScript()
                }
                if (storage.isHappVpnEnabled() && !storage.isHappVpnActive(allowRootFallback = true)) {
                    storage.autoHealHappVpnIfNeeded("Запуск фермы", minCooldownSec = 10L)
                }
                val snap = storage.buildSnapshot(
                    adminDisconnected = serverManager?.adminDisconnected ?: false,
                    serverIp = FarmServerManager.getLocalIpAddress(),
                    serverPort = Protocol.DEFAULT_TCP_PORT
                )
                FarmRuntimeBus.publishSnapshotIfChanged(snap, FarmRuntimeBus.currentMutationSeq())
                serverManager?.broadcastSnapshot(force = true, prebuilt = snap)
            } catch (_: Throwable) {
            }
        }
    }

    private fun startFarmMode() {
        acquireFarmLocks()
        applyBackgroundKeepAliveViaRoot()
        storage.resumeIfAdminPaused()
        NotificationHelper.clearPinnedAdminDisconnect(this)
        scope.launch {
            if (isColorOs()) {
                try {
                    storage.ensureTermuxInitialized()
                } catch (_: Throwable) {
                }
                try {
                    storage.syncRootBootAutostartScript()
                } catch (_: Throwable) {
                }
            } else {
                storage.syncRootBootAutostartScript()
            }
            val updated = storage.syncBundledV303ScriptIfUpdated()
            storage.ensureInitialStatusReport()
            if (!bootAutostartInProgress && prefs.onboardingDone && !prefs.scriptManuallyStopped && !FarmPaths.safeModeFile.exists()) {
                val alive = storage.isScriptProcessAlive()
                if (updated && alive && !isMacroRunningNow()) {
                    storage.stopFarmScript()
                    prefs.scriptManuallyStopped = false
                    delay(350L)
                    storage.startFarmScript()
                } else if (!alive) {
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
                    acquireFarmLocks()
                    if (nowMs - lastKeepAliveMs > 5 * 60_000L) {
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
                        !isRecentUserScreenOff() &&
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

                    // Watchdog: detect missing/stalled script engine when Farm should be running
                    val hbRaw = try {
                        FarmPaths.heartbeatFile.takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull() ?: 0L
                    } catch (_: Throwable) { 0L }
                    val hbAgeSec = if (hbRaw > 0L) (nowMs / 1000L) - hbRaw else Long.MAX_VALUE
                    if (snapNow.scriptRunning) {
                        wasScriptRunning = true
                    } else if (!bootAutostartInProgress &&
                        prefs.onboardingDone &&
                        !prefs.scriptManuallyStopped &&
                        snapNow.scriptInstalled &&
                        !snapNow.safeMode &&
                        !isMacroRunningNow() &&
                        hbAgeSec >= 55L &&
                        (wasScriptRunning || nowMs - serviceStartedMs > 20_000L) &&
                        nowMs - lastStallRestartMs > 45_000L &&
                        !storage.isScriptProcessAlive()
                    ) {
                        lastStallRestartMs = nowMs
                        val notifyStall = wasScriptRunning
                        wasScriptRunning = false
                        ALogger.log("SYS-ERR", "Script process missing / heartbeat stale (${hbAgeSec}s) -> starting engine")
                        if (notifyStall) {
                            val ev = FarmEvent(
                                id = nowMs,
                                tsEpoch = nowMs / 1000L,
                                severity = Severity.HIGH,
                                code = "ENGINE_STALL",
                                title = "Движок фермы перезапущен",
                                message = "Пульс скрипта пропал (${hbAgeSec}с). Выполнен автоматический перезапуск."
                            )
                            if (seenEventSet.add(ev.id)) {
                                seenEventIds.addLast(ev.id)
                            }
                            storage.recordLocalEvent(ev)
                            FarmRuntimeBus.emitPopup(ev)
                            NotificationHelper.postEventNotification(this@FarmForegroundService, prefs, quietNow, ev)
                            srv.broadcastEvent(ev)
                        }
                        storage.stopFarmScript()
                        prefs.scriptManuallyStopped = false
                        delay(350L)
                        storage.startFarmScript()
                    }

                    // Forced ALOGS streams: TG-bot/XML/User-Ext + macro.log + crashes.log + focus watchdog
                    if (ALogger.isEnabled) {
                        fun tailNewLines(file: File, prevCount: Int, onLine: (String) -> Unit): Int {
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
                            lastTgBotLineCount = tailNewLines(FarmPaths.tgBotsOnlyLogFile, lastTgBotLineCount) { l ->
                                ALogger.logTaggedLine("TG-BOT", l)
                            }
                            lastMacroLineCount = tailNewLines(FarmPaths.macroLogFile, lastMacroLineCount) { l ->
                                ALogger.log("MACRO", l)
                            }
                            lastCrashLineCount = tailNewLines(FarmPaths.crashLogFile, lastCrashLineCount) { l ->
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
                                    val happPkg = storage.happPackage()
                                    val expectedFg = fgPkg == packageName ||
                                        fgPkg.startsWith("org.telegram") ||
                                        fgPkg == happPkg ||
                                        fgPkg.startsWith("com.happproxy") ||
                                        fgPkg.startsWith("com.termux") ||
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
        releaseFarmLocks()
        pollJob?.cancel()
        pollJob = null
        serverManager?.stop()
        serverManager = null
        adminClient?.stop()
        adminClient = null
    }

    private fun currentBootId(): String {
        return try {
            File("/proc/sys/kernel/random/boot_id").takeIf { it.exists() }?.readText()?.trim().orEmpty()
                .ifBlank { (System.currentTimeMillis() - SystemClock.elapsedRealtime()).div(60_000L).toString() }
        } catch (_: Throwable) {
            (System.currentTimeMillis() - SystemClock.elapsedRealtime()).div(60_000L).toString()
        }
    }

    private fun handleBootAutostart() {
        if (prefs.readBootRole() != DeviceRole.FARM || !prefs.readBootAutostartEnabled()) return
        if (!isColorOs()) {
            // AOSP brain (NABL4)
            val delaySec = prefs.readBootAutostartDelaySec().coerceIn(3, 300)
            scope.launch {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "farmroot:boot_autostart")
                try {
                    wl?.acquire((delaySec + 45) * 1000L)
                    delay(delaySec * 1000L)
                    val (vpnOk, vpnMsg) = storage.runHappVpnTaps(1, returnToApp = false)
                    val (ok, msg) = storage.startFarmScript()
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
            return
        }
        val bootId = currentBootId()
        synchronized(bootLock) {
            if (prefs.lastBootIdHandled == bootId) {
                ALogger.log("BOOT", "Skipping duplicate boot autostart for bootId=$bootId")
                return
            }
            prefs.lastBootIdHandled = bootId
        }
        val delaySec = prefs.readBootAutostartDelaySec().coerceIn(3, 300)
        bootAutostartInProgress = true
        scope.launch {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "farmroot:boot_autostart")
            try {
                wl?.acquire((delaySec + 45) * 1000L)
                delay(delaySec * 1000L)
                applyBackgroundKeepAliveViaRoot()
                storage.syncRootBootAutostartScript()
                // 1. Open Happ VPN first if installed & enabled
                val (vpnOk, vpnMsg) = if (storage.isHappVpnEnabled()) {
                    storage.runHappVpnTaps(1, returnToApp = false)
                } else {
                    true to "Happ VPN пропущен"
                }
                // 2. Start farm engine (runs Telegram checks, bots & timers)
                prefs.scriptManuallyStopped = false
                val (ok, msg) = storage.startFarmScript()
                // 3. Ensure app UI is open cleanly
                RootShell.exec("am start -n com.lks.farmroot/.MainActivity >/dev/null 2>&1 || true", 4L)
                val ev = FarmEvent(
                    id = System.currentTimeMillis(),
                    tsEpoch = System.currentTimeMillis() / 1000L,
                    severity = if (ok) Severity.INFO else Severity.HIGH,
                    code = "BOOT_AUTO",
                    title = if (ok) "Автозапуск выполнен" else "Ошибка автозапуска",
                    message = "${if (vpnOk) vpnMsg else vpnMsg} · $msg (${delaySec}с)"
                )
                FarmRuntimeBus.emitPopup(ev)
                NotificationHelper.postEventNotification(
                    this@FarmForegroundService,
                    prefs,
                    storage.isQuietModeActive(),
                    ev
                )
            } finally {
                bootAutostartInProgress = false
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
            val snap = storage.buildSnapshot(
                adminDisconnected = serverManager?.adminDisconnected ?: FarmRuntimeBus.snapshot.value.adminDisconnected,
                serverIp = FarmServerManager.getLocalIpAddress(),
                serverPort = Protocol.DEFAULT_TCP_PORT
            )
            FarmRuntimeBus.snapshot.value = snap
            serverManager?.broadcastSnapshot(force = true, prebuilt = snap)
            res
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!isColorOs()) return
        try {
            if (prefs.readBootOnboardingDone() && prefs.readBootRole() != DeviceRole.UNSET) {
                BootAutostartReceiver.scheduleWatchdogBackup(applicationContext, ACTION_START, 1_200L)
            }
        } catch (_: Throwable) {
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
        if (isColorOs()) {
            try {
                if (prefs.readBootOnboardingDone() && prefs.readBootRole() != DeviceRole.UNSET) {
                    BootAutostartReceiver.scheduleWatchdogBackup(applicationContext, ACTION_START, 2_500L)
                }
            } catch (_: Throwable) {
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.lks.farmroot.action.START"
        const val ACTION_BOOT_AUTOSTART = "com.lks.farmroot.action.BOOT_AUTOSTART"
        const val ACTION_RECONNECT_ADMIN = "com.lks.farmroot.action.RECONNECT_ADMIN"

        private val bootLock = Any()
        @Volatile var lastUserScreenOffMs: Long = 0L
            private set

        fun isRecentUserScreenOff(windowMs: Long = 35_000L): Boolean {
            val ts = lastUserScreenOffMs
            return ts > 0L && (System.currentTimeMillis() - ts) in 0L..windowMs
        }

        @Volatile var activeInstance: FarmForegroundService? = null
            private set

        fun start(context: Context, action: String = ACTION_START): Boolean {
            val i = Intent(context, FarmForegroundService::class.java).apply {
                this.action = action
            }
            return try {
                ContextCompat.startForegroundService(context, i)
                true
            } catch (_: Throwable) {
                try {
                    context.startService(i)
                    true
                } catch (_: Throwable) {
                    false
                }
            }
        }
    }
}
