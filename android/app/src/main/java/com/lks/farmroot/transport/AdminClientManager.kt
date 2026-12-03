package com.lks.farmroot.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import com.lks.farmroot.core.*
import com.lks.farmroot.service.FarmRuntimeBus
import com.lks.farmroot.service.LinkStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.*
import java.net.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class AdminClientManager(
    private val context: Context,
    private val prefs: AppPrefs
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reqSeq = AtomicLong(1L)
    private val pendingCmds = ConcurrentHashMap<String, CompletableDeferred<Pair<Boolean, String>>>()

    @Volatile private var running = false
    @Volatile private var connected = false
    @Volatile private var writer: BufferedWriter? = null
    private val writeLock = Any()
    private var closeCurrent: (() -> Unit)? = null
    private var connectJob: Job? = null
    private val connectMutex = Mutex()
    @Volatile private var lastPingSentMs = 0L
    private val seenAdminEventIds = LinkedHashSet<Long>()
    private val versionSync = VersionSyncManager(context, scope, isFarm = false) { sendJson(it) }

    fun requestVersionSync(): Pair<Boolean, String> {
        if (!connected) return false to "Нет подключения к ферме"
        return versionSync.sendOffer(null)
    }

    fun requestPullVersionSync(): Pair<Boolean, String> {
        if (!connected) return false to "Нет подключения к ферме"
        return versionSync.requestPullFromPeer()
    }

    fun respondVersionSync(offer: com.lks.farmroot.service.VersionSyncOffer, accepted: Boolean) {
        versionSync.respondToOffer(offer, accepted)
    }

    fun startAutoConnect() {
        if (running) return
        running = true
        ALogger.remoteSyncSink = { line ->
            if (connected && ALogger.isEnabled) {
                sendJson(JSONObject().apply {
                    put("type", "alogs_push")
                    put("line", line)
                })
            }
        }
        connectJob = scope.launch {
            while (running) {
                if (!connected) {
                    val hasTarget = (prefs.transport == TransportType.WIFI && prefs.wifiHost.isNotBlank()) ||
                        (prefs.transport == TransportType.BLUETOOTH && prefs.btDeviceAddress.isNotBlank())
                    if (hasTarget) {
                        connectMutex.withLock {
                            if (running && !connected) connectOnce()
                        }
                    }
                }
                delay(4000L)
            }
        }
    }

    fun reconnectNow() {
        scope.launch {
            disconnectCurrent(sendBye = false)
            connectMutex.withLock {
                if (running && !connected) connectOnce()
            }
        }
    }

    fun stop() {
        running = false
        ALogger.remoteSyncSink = null
        connectJob?.cancel()
        disconnectCurrent(sendBye = true)
        scope.cancel()
    }

    private fun disconnectCurrent(sendBye: Boolean) {
        if (sendBye && connected) {
            try { sendJson(JSONObject().apply { put("type", "bye") }) } catch (_: Throwable) {}
        }
        connected = false
        writer = null
        try { closeCurrent?.invoke() } catch (_: Throwable) {}
        closeCurrent = null
        pendingCmds.values.forEach { it.complete(false to "Соединение разорвано") }
        pendingCmds.clear()
        FarmRuntimeBus.linkStatus.value = LinkStatus(connected = false, transportLabel = prefs.transport.id)
    }

    private fun sendJson(obj: JSONObject): Boolean {
        val w = writer ?: return false
        return try {
            val line = obj.toString() + "\n"
            synchronized(writeLock) {
                w.write(line)
                w.flush()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun sendCommand(action: String, params: JSONObject = JSONObject()): Pair<Boolean, String> {
        if (!connected) return false to "Нет подключения к ферме"
        val reqId = "r_${reqSeq.getAndIncrement()}"
        val def = CompletableDeferred<Pair<Boolean, String>>()
        pendingCmds[reqId] = def
        val ok = sendJson(JSONObject().apply {
            put("type", "cmd")
            put("reqId", reqId)
            put("action", action)
            put("params", params)
        })
        ALogger.log("LINK-TX", "cmd=$action req=$reqId params=${ALogger.sanitize(params.toString())}")
        if (!ok) {
            pendingCmds.remove(reqId)
            return false to "Ошибка отправки команды"
        }
        return withTimeoutOrNull(25_000L) { def.await() } ?: run {
            pendingCmds.remove(reqId)
            ALogger.log("LINK-ERR", "Command timeout: $action")
            false to "Таймаут ответа от фермы"
        }
    }

    private suspend fun connectOnce() {
        when (prefs.transport) {
            TransportType.WIFI -> connectTcp(prefs.wifiHost, prefs.wifiPort)
            TransportType.BLUETOOTH -> connectBt(prefs.btDeviceAddress)
        }
    }

    private suspend fun connectTcp(host: String, port: Int) {
        if (host.isBlank()) return
        try {
            FarmRuntimeBus.linkStatus.value = LinkStatus(false, "Wi-Fi", "$host:$port", "")
            val sock = Socket()
            sock.connect(InetSocketAddress(host, port), 5000)
            sock.tcpNoDelay = true
            sock.soTimeout = 90_000
            handleStream("Wi-Fi", "$host:$port", sock.getInputStream(), sock.getOutputStream()) {
                try { sock.close() } catch (_: Throwable) {}
            }
        } catch (t: Throwable) {
            FarmRuntimeBus.linkStatus.value = LinkStatus(false, "Wi-Fi", "$host:$port", t.message ?: "Недоступно")
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectBt(address: String) {
        if (address.isBlank() || !PermissionHelper.isBluetoothGranted(context)) return
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = bm?.adapter
        if (adapter == null || !adapter.isEnabled) {
            FarmRuntimeBus.linkStatus.value = LinkStatus(false, "Bluetooth", address, "Bluetooth выключен")
            return
        }
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            val dev: BluetoothDevice = adapter.getRemoteDevice(address)
            val peerName = try { dev.name ?: address } catch (_: Throwable) { address }
            FarmRuntimeBus.linkStatus.value = LinkStatus(false, "Bluetooth", peerName, "")
            var sock: BluetoothSocket? = null
            try {
                sock = dev.createRfcommSocketToServiceRecord(UUID.fromString(Protocol.BT_UUID_STR))
                sock.connect()
            } catch (_: Throwable) {
                try { sock?.close() } catch (_: Throwable) {}
                val m = dev.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                sock = m.invoke(dev, 1) as BluetoothSocket
                sock.connect()
            }
            val finalSock = sock!!
            handleStream("Bluetooth", peerName, finalSock.inputStream, finalSock.outputStream) {
                try { finalSock.close() } catch (_: Throwable) {}
            }
        } catch (t: Throwable) {
            FarmRuntimeBus.linkStatus.value = LinkStatus(false, "Bluetooth", address, t.message ?: "BT ошибка")
        }
    }

    private fun markAdminEventSeen(id: Long) {
        synchronized(seenAdminEventIds) {
            seenAdminEventIds.add(id)
            while (seenAdminEventIds.size > 200) {
                val it = seenAdminEventIds.iterator()
                if (it.hasNext()) {
                    it.next()
                    it.remove()
                }
            }
        }
    }

    private fun isAdminEventSeen(id: Long): Boolean = synchronized(seenAdminEventIds) {
        seenAdminEventIds.contains(id)
    }

    private fun processSnapshotEventsOnAdmin(snap: FarmSnapshot) {
        val events = snap.events
        if (events.isEmpty()) return
        val maxId = events.maxOf { it.id }
        val nowSec = System.currentTimeMillis() / 1000L
        val lastId = prefs.lastSeenAdminEventId
        if (lastId == 0L || maxId < lastId) {
            // First connect or farm log rotated/cleared: only notify events from the last 60s, baseline the rest
            val baselineEvents = events.filter { nowSec - it.tsEpoch > 60L }
            baselineEvents.forEach { markAdminEventSeen(it.id) }
            prefs.lastSeenAdminEventId = baselineEvents.maxOfOrNull { it.id } ?: maxId
            val freshInit = events.filter { nowSec - it.tsEpoch in 0L..60L && !isAdminEventSeen(it.id) }
            if (freshInit.isNotEmpty()) {
                prefs.lastSeenAdminEventId = maxId
                for (ev in freshInit) {
                    markAdminEventSeen(ev.id)
                    FarmRuntimeBus.emitPopup(ev)
                    NotificationHelper.postEventNotification(context, prefs, snap.quietMode.activeNow, ev)
                }
            }
            return
        }
        val minRecentTs = nowSec - 15L
        val missed = events.filter { ev ->
            !isAdminEventSeen(ev.id) &&
                (ev.id > lastId || ev.tsEpoch >= minRecentTs) &&
                (ev.tsEpoch <= 0L || nowSec - ev.tsEpoch <= 12 * 3600L)
        }
        if (missed.isNotEmpty()) {
            prefs.lastSeenAdminEventId = maxOf(lastId, missed.maxOf { it.id })
            for (ev in missed) {
                markAdminEventSeen(ev.id)
                FarmRuntimeBus.emitPopup(ev)
                NotificationHelper.postEventNotification(context, prefs, snap.quietMode.activeNow, ev)
            }
        }
    }

    private suspend fun handleStream(
        transportLabel: String,
        peerLabel: String,
        input: InputStream,
        output: OutputStream,
        closer: () -> Unit
    ) {
        closeCurrent = closer
        writer = BufferedWriter(OutputStreamWriter(output, Charsets.UTF_8))
        val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
        var pingJob: Job? = null
        try {
            while (running) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val msg = try { JSONObject(line) } catch (_: Throwable) { continue }
                when (msg.optString("type")) {
                    "hello" -> {
                        val nonce = msg.optString("nonce")
                        val proof = AppPrefs.sha256("$nonce:${prefs.passwordKey}")
                        val localTech = RomOptimizer.collectTechInfo(
                            context = context,
                            roleLabel = "Admin",
                            connected = true,
                            transportLabel = transportLabel,
                            endpoint = if (prefs.transport == TransportType.WIFI) FarmServerManager.getLocalIpAddress() else prefs.btDeviceAddress,
                            hasRoot = false,
                            rootManager = "Admin",
                            vpnActive = false,
                            includeSensitiveImei = true
                        )
                        ALogger.log("LINK-TX", "Auth -> ${peerLabel} (${localTech.romLine})")
                        sendJson(JSONObject().apply {
                            put("type", "auth")
                            put("proof", proof)
                            put("deviceId", prefs.localDeviceId)
                            put("adminName", localTech.deviceName)
                            put("deviceInfo", Protocol.peerDeviceToJson(localTech))
                        })
                    }
                    "auth_pending" -> {
                        val infoMsg = msg.optString("message", "Ожидание подтверждения подключения на ферме...")
                        ALogger.log("LINK-RX", "Auth pending: $infoMsg")
                        FarmRuntimeBus.linkStatus.value = LinkStatus(false, transportLabel, peerLabel, infoMsg)
                    }
                    "kicked" -> {
                        val err = msg.optString("error", "Отключено с фермы")
                        ALogger.log("LINK-ERR", "Kicked by farm: $err")
                        FarmRuntimeBus.linkStatus.value = LinkStatus(false, transportLabel, peerLabel, err)
                        FarmRuntimeBus.emitPopup(
                            FarmEvent(
                                id = System.currentTimeMillis(),
                                tsEpoch = System.currentTimeMillis() / 1000L,
                                severity = Severity.HIGH,
                                code = "KICK",
                                title = "Сессия завершена",
                                message = err
                            )
                        )
                        break
                    }
                    "auth_ok" -> {
                        connected = true
                        msg.optJSONObject("snapshot")?.let {
                            val snap = Protocol.snapshotFromJson(it)
                            if (snap.alogsEnabled != ALogger.isEnabled) {
                                ALogger.setEnabled(context, snap.alogsEnabled, "FARM_SYNC")
                            }
                            FarmRuntimeBus.publishSnapshotIfChanged(snap)
                            processSnapshotEventsOnAdmin(snap)
                        }
                        ALogger.log("LINK-RX", "Auth OK ($transportLabel · $peerLabel)")
                        FarmRuntimeBus.linkStatus.value = LinkStatus(true, transportLabel, peerLabel, "")
                        pingJob?.cancel()
                        pingJob = scope.launch {
                            while (running && connected) {
                                delay(3000L)
                                lastPingSentMs = System.currentTimeMillis()
                                if (!sendJson(JSONObject().apply { put("type", "ping") })) break
                            }
                        }
                    }
                    "pong" -> {
                        if (lastPingSentMs > 0L) {
                            val rtt = (System.currentTimeMillis() - lastPingSentMs).coerceAtLeast(1L)
                            FarmRuntimeBus.linkStatus.value = FarmRuntimeBus.linkStatus.value.copy(lastPingMs = rtt)
                        }
                    }
                    "auth_fail" -> {
                        val err = msg.optString("error", "Неверный пароль")
                        ALogger.log("LINK-ERR", "Auth fail: $err")
                        FarmRuntimeBus.linkStatus.value = LinkStatus(false, transportLabel, peerLabel, err)
                        FarmRuntimeBus.emitPopup(
                            FarmEvent(
                                id = System.currentTimeMillis(),
                                tsEpoch = System.currentTimeMillis() / 1000L,
                                severity = Severity.CRITICAL,
                                code = "AUTH",
                                title = "Ошибка авторизации",
                                message = err
                            )
                        )
                        break
                    }
                    "snapshot" -> {
                        msg.optJSONObject("snapshot")?.let {
                            val snap = Protocol.snapshotFromJson(it)
                            if (snap.alogsEnabled != ALogger.isEnabled) {
                                ALogger.setEnabled(context, snap.alogsEnabled, "FARM_SYNC")
                            }
                            FarmRuntimeBus.publishSnapshotIfChanged(snap)
                            processSnapshotEventsOnAdmin(snap)
                        }
                    }
                    "alogs_push" -> {
                        if (ALogger.isEnabled) {
                            val lineText = msg.optString("line")
                            if (lineText.isNotBlank()) ALogger.log("FARM", lineText, fromRemote = true)
                        }
                    }
                    "event" -> {
                        val ev = FarmEvent(
                            id = msg.optLong("id", System.currentTimeMillis()),
                            tsEpoch = msg.optLong("tsEpoch", System.currentTimeMillis() / 1000L),
                            severity = Severity.parse(msg.optString("severity")),
                            code = msg.optString("code", "EVT"),
                            title = msg.optString("title", ""),
                            message = msg.optString("message", "")
                        )
                        if (ev.id > prefs.lastSeenAdminEventId) {
                            prefs.lastSeenAdminEventId = ev.id
                        }
                        if (!isAdminEventSeen(ev.id)) {
                            markAdminEventSeen(ev.id)
                            FarmRuntimeBus.emitPopup(ev)
                            val snap = FarmRuntimeBus.snapshot.value
                            NotificationHelper.postEventNotification(context, prefs, snap.quietMode.activeNow, ev)
                        }
                    }
                    "cmd_result" -> {
                        val reqId = msg.optString("reqId")
                        pendingCmds.remove(reqId)?.complete(
                            msg.optBoolean("ok", false) to msg.optString("message", "")
                        )
                    }
                    "sync_pull_request", "sync_offer", "sync_response", "sync_script_data", "sync_apk_chunk", "sync_apk_done", "sync_status" -> {
                        versionSync.handleMessage(msg.optString("type"), msg, null)
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            pingJob?.cancel()
            disconnectCurrent(sendBye = false)
        }
    }

    @SuppressLint("MissingPermission")
    fun listPairedBtDevices(): List<BtDeviceOption> {
        if (!PermissionHelper.isBluetoothGranted(context)) return emptyList()
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter ?: return emptyList()
            adapter.bondedDevices.orEmpty().map { dev ->
                BtDeviceOption(
                    name = dev.name ?: dev.address,
                    address = dev.address,
                    bonded = true
                )
            }.sortedBy { it.name.lowercase() }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun discoverWifiHosts(timeoutMs: Long = 2200L): List<DiscoveredFarmHost> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, DiscoveredFarmHost>()
        var ds: DatagramSocket? = null
        try {
            ds = DatagramSocket()
            ds.broadcast = true
            ds.soTimeout = 400
            val probe = "FARM_DISCOVER".toByteArray(Charsets.UTF_8)
            val targets = mutableSetOf("255.255.255.255")
            try {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().forEach { ni ->
                    if (ni.isUp && !ni.isLoopback) {
                        ni.interfaceAddresses.forEach { ia ->
                            ia.broadcast?.hostAddress?.let { targets.add(it) }
                        }
                    }
                }
            } catch (_: Throwable) {}
            for (t in targets) {
                try {
                    ds.send(DatagramPacket(probe, probe.size, InetAddress.getByName(t), Protocol.UDP_DISCOVERY_PORT))
                } catch (_: Throwable) {}
            }
            val start = System.currentTimeMillis()
            val buf = ByteArray(1024)
            while (System.currentTimeMillis() - start < timeoutMs) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val obj = JSONObject(String(pkt.data, 0, pkt.length, Charsets.UTF_8))
                    val ip = obj.optString("ip").ifBlank { pkt.address.hostAddress.orEmpty() }
                    val port = obj.optInt("port", Protocol.DEFAULT_TCP_PORT)
                    if (ip.isNotBlank()) {
                        found["$ip:$port"] = DiscoveredFarmHost(
                            name = obj.optString("name", "Farm"),
                            ip = ip,
                            port = port,
                            version = obj.optString("version", "3.03.100")
                        )
                    }
                } catch (_: SocketTimeoutException) {
                }
            }
        } catch (_: Throwable) {
        } finally {
            try { ds?.close() } catch (_: Throwable) {}
        }
        found.values.toList()
    }
}

