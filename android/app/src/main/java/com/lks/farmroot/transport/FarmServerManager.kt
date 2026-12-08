package com.lks.farmroot.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.lks.farmroot.core.*
import com.lks.farmroot.data.FarmStorage
import com.lks.farmroot.service.FarmRuntimeBus
import com.lks.farmroot.service.PendingAdminJoin
import com.lks.farmroot.service.VersionSyncOffer
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.*
import java.net.*
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class FarmServerManager(
    private val context: Context,
    private val prefs: AppPrefs,
    private val storage: FarmStorage
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tcpServer: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var btServer: BluetoothServerSocket? = null
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null

    private val clients = CopyOnWriteArrayList<ClientSession>()
    private val pendingJoinDeferreds = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val pendingJoinKeys = ConcurrentHashMap<String, String>()
    @Volatile var adminDisconnected = false
        private set
    @Volatile private var running = false
    @Volatile private var lastBroadcastSnap: FarmSnapshot? = null
    @Volatile private var lastBroadcastAtMs = 0L

    private fun targetSessionForSync(preferredSessionId: String? = null): ClientSession? {
        val auth = clients.filter { it.authenticated }
        if (auth.isEmpty()) return null
        if (!preferredSessionId.isNullOrBlank()) {
            return auth.firstOrNull { it.sessionId == preferredSessionId }
        }
        return auth.firstOrNull { !it.isDesktopPeer } ?: auth.firstOrNull()
    }

    fun requestVersionSync(sessionId: String? = null): Pair<Boolean, String> {
        val target = targetSessionForSync(sessionId)
            ?: return false to "Администратор не подключён"
        return target.versionSync.sendOffer(storage)
    }

    fun requestPullVersionSync(sessionId: String? = null): Pair<Boolean, String> {
        val target = targetSessionForSync(sessionId)
            ?: return false to "Администратор не подключён"
        return target.versionSync.requestPullFromPeer()
    }

    fun respondVersionSync(offer: VersionSyncOffer, accepted: Boolean) {
        val target = clients.firstOrNull { it.authenticated && it.sessionId == offer.sourceSessionId }
            ?: targetSessionForSync()
        if (target != null) {
            target.versionSync.respondToOffer(offer, accepted)
        } else {
            FarmRuntimeBus.pendingVersionSync.value = null
        }
    }

    fun respondPendingAdminJoin(requestId: String, accepted: Boolean, rememberDevice: Boolean = false) {
        if (accepted && rememberDevice) {
            pendingJoinKeys[requestId]?.let { prefs.addTrustedAdminKey(it) }
        }
        pendingJoinDeferreds.remove(requestId)?.complete(accepted)
        if (FarmRuntimeBus.pendingAdminJoin.value?.requestId == requestId) {
            FarmRuntimeBus.pendingAdminJoin.value = null
        }
    }

    fun disconnectClientSession(sessionId: String): Pair<Boolean, String> {
        val target = clients.firstOrNull { it.sessionId == sessionId }
            ?: return false to "Клиент уже отключён"
        prefs.removeTrustedAdminKey(target.peerKey)
        target.legacyPeerKeys.forEach { prefs.removeTrustedAdminKey(it) }
        val label = "${target.peerName} (${target.channelName})"
        target.sendJson(JSONObject().apply {
            put("type", "kicked")
            put("error", "Отключено администратором на ферме")
        })
        target.kickedByFarm = true
        clients.remove(target)
        target.close()
        ALogger.log("LINK", "Admin disconnected manually by Farm: $label")
        FarmRuntimeBus.emitPopup(
            FarmEvent(
                id = System.currentTimeMillis(),
                tsEpoch = System.currentTimeMillis() / 1000L,
                severity = Severity.MEDIUM,
                code = "KICK",
                title = "Отключено устройство",
                message = label
            )
        )
        updateClientCount()
        checkAdminDisconnect()
        broadcastSnapshot(force = true)
        return true to "Отключён: $label"
    }

    inner class ClientSession(
        val channelName: String,
        private val input: InputStream,
        private val output: OutputStream,
        private val closeFn: () -> Unit
    ) {
        val sessionId: String = UUID.randomUUID().toString().take(8)
        @Volatile var authenticated = false
        @Volatile var kickedByFarm = false
        @Volatile var isDesktopPeer = false
        @Volatile var peerName = "Admin"
        @Volatile var peerKey = ""
        @Volatile var legacyPeerKeys: List<String> = emptyList()
        @Volatile var peerInfo = PeerDeviceInfo(sessionId = sessionId, roleLabel = "Admin")
        @Volatile var lastHeartbeatMs = System.currentTimeMillis()
        private val writer = BufferedWriter(OutputStreamWriter(output, Charsets.UTF_8))
        private val writeLock = Any()
        val versionSync = VersionSyncManager(context, scope, isFarm = true, sourceSessionId = sessionId) { pkt ->
            sendJson(pkt)
        }

        fun sendJson(obj: JSONObject): Boolean {
            return try {
                val line = obj.toString() + "\n"
                synchronized(writeLock) {
                    writer.write(line)
                    writer.flush()
                }
                true
            } catch (_: Throwable) {
                false
            }
        }

        fun close() {
            try { closeFn() } catch (_: Throwable) {}
        }

        suspend fun loop() {
            val nonce = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            sendJson(JSONObject().apply {
                put("type", "hello")
                put("nonce", nonce)
                put("farmName", "${Build.MANUFACTURER} ${Build.MODEL}")
                put("version", "3.03.100")
            })
            val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
            try {
                while (running) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val msg = try { JSONObject(line) } catch (_: Throwable) { continue }
                    lastHeartbeatMs = System.currentTimeMillis()
                    when (msg.optString("type")) {
                        "auth" -> {
                            val proof = msg.optString("proof")
                            val expected = AppPrefs.sha256("$nonce:${prefs.passwordKey}")
                            val passOk = prefs.passwordKey.isEmpty() || proof.equals(expected, ignoreCase = true)
                            if (!passOk) {
                                ALogger.log("LINK-ERR", "Admin auth FAILED via $channelName")
                                sendJson(JSONObject().apply {
                                    put("type", "auth_fail")
                                    put("error", "Неверный пароль фермы")
                                })
                                break
                            }
                            val remotePeer = Protocol.peerDeviceFromJson(msg.optJSONObject("deviceInfo"))
                            val resolvedName = remotePeer.deviceName.ifBlank { msg.optString("adminName", "Admin") }
                            val desktopFlag = msg.optBoolean("isDesktop", remotePeer.isDesktop)
                            val resolvedEndpoint = remotePeer.endpoint.ifBlank { channelName }
                            val clientDeviceId = msg.optString("deviceId").trim()
                            val stableKey = if (clientDeviceId.isNotEmpty()) {
                                "id:$clientDeviceId"
                            } else {
                                "dev:${resolvedName.trim().lowercase()}|${if (desktopFlag) "pc" else "mob"}"
                            }
                            val fallbackDevKey = "dev:${resolvedName.trim().lowercase()}|${if (desktopFlag) "pc" else "mob"}"
                            peerName = resolvedName
                            isDesktopPeer = desktopFlag
                            peerKey = stableKey
                            legacyPeerKeys = listOfNotNull(
                                fallbackDevKey.takeIf { it != stableKey },
                                "$resolvedName|$channelName|$resolvedEndpoint"
                            )

                            val approved = if (prefs.isAdminKeyTrusted(stableKey) || prefs.isAdminKeyTrusted(fallbackDevKey)) {
                                true
                            } else {
                                sendJson(JSONObject().apply {
                                    put("type", "auth_pending")
                                    put("message", "Ожидание подтверждения подключения на ферме...")
                                })
                                val reqId = UUID.randomUUID().toString().take(10)
                                val def = CompletableDeferred<Boolean>()
                                pendingJoinDeferreds[reqId] = def
                                pendingJoinKeys[reqId] = stableKey
                                FarmRuntimeBus.pendingAdminJoin.value = PendingAdminJoin(
                                    requestId = reqId,
                                    deviceName = resolvedName,
                                    romLine = remotePeer.romLine,
                                    transportLabel = channelName,
                                    endpoint = resolvedEndpoint,
                                    appVersion = remotePeer.appVersion,
                                    isDesktop = desktopFlag
                                )
                                val joinEv = FarmEvent(
                                    id = System.currentTimeMillis(),
                                    tsEpoch = System.currentTimeMillis() / 1000L,
                                    severity = Severity.HIGH,
                                    code = "JOIN",
                                    title = "Запрос подключения",
                                    message = "$resolvedName ($channelName · $resolvedEndpoint)"
                                )
                                FarmRuntimeBus.emitPopup(joinEv)
                                NotificationHelper.postEventNotification(context, prefs, storage.isQuietModeActive(), joinEv)
                                val res = withTimeoutOrNull(60_000L) { def.await() } ?: false
                                pendingJoinDeferreds.remove(reqId)
                                pendingJoinKeys.remove(reqId)
                                if (FarmRuntimeBus.pendingAdminJoin.value?.requestId == reqId) {
                                    FarmRuntimeBus.pendingAdminJoin.value = null
                                }
                                res
                            }

                            if (!approved) {
                                ALogger.log("LINK-ERR", "Admin join declined via $channelName: $resolvedName")
                                sendJson(JSONObject().apply {
                                    put("type", "auth_fail")
                                    put("error", "Подключение отклонено на ферме")
                                })
                                break
                            }

                            authenticated = true
                            peerInfo = remotePeer.copy(
                                sessionId = sessionId,
                                roleLabel = if (desktopFlag) "PC Desktop" else "Admin",
                                connected = true,
                                isDesktop = desktopFlag,
                                deviceName = resolvedName,
                                transportLabel = channelName,
                                endpoint = resolvedEndpoint
                            )
                            updateClientCount()
                            ALogger.log("LINK-RX", "Admin auth OK via $channelName: $resolvedName (${remotePeer.romLine}) sid=$sessionId")
                            onAdminAuthenticated()
                            val snap = storage.buildSnapshot(false, getLocalIpAddress(), Protocol.DEFAULT_TCP_PORT)
                            sendJson(JSONObject().apply {
                                put("type", "auth_ok")
                                put("sessionId", sessionId)
                                put("snapshot", Protocol.snapshotToJson(snap))
                            })
                        }
                        "ping" -> {
                            if (authenticated) {
                                sendJson(JSONObject().apply { put("type", "pong") })
                            }
                        }
                        "alogs_push" -> {
                            if (authenticated && ALogger.isEnabled) {
                                val lineText = msg.optString("line")
                                if (lineText.isNotBlank()) ALogger.log("ADMIN", lineText, fromRemote = true)
                            }
                        }
                        "cmd" -> {
                            if (!authenticated) continue
                            val reqId = msg.optString("reqId")
                            val action = msg.optString("action")
                            val params = msg.optJSONObject("params") ?: JSONObject()
                            ALogger.log("LINK-CMD", "RX cmd=$action params=${ALogger.sanitize(params.toString())}")
                            val (ok, message) = storage.executeActionJson(action, params)
                            ALogger.log("LINK-RES", "TX cmd=$action ok=$ok msg=$message")
                            sendJson(JSONObject().apply {
                                put("type", "cmd_result")
                                put("reqId", reqId)
                                put("ok", ok)
                                put("message", message)
                            })
                            broadcastSnapshot(force = true)
                        }
                        "bye" -> break
                        "sync_pull_request", "sync_offer", "sync_response", "sync_script_data", "sync_apk_chunk", "sync_apk_done", "sync_status" -> {
                            if (authenticated) {
                                versionSync.handleMessage(msg.optString("type"), msg, storage)
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                val wasAuth = authenticated
                clients.remove(this)
                close()
                updateClientCount()
                if (wasAuth) checkAdminDisconnect()
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        ALogger.remoteSyncSink = { line ->
            val authClients = clients.filter { it.authenticated }
            if (authClients.isNotEmpty() && ALogger.isEnabled) {
                val pkt = JSONObject().apply {
                    put("type", "alogs_push")
                    put("line", line)
                }
                authClients.forEach { it.sendJson(pkt) }
            }
        }
        scope.launch { runTcpServer() }
        scope.launch { runUdpDiscoveryServer() }
        scope.launch { runBtServer() }
        scope.launch { runHeartbeatWatchdog() }
        registerNsd()
    }

    fun hasConnectedAdmins(): Boolean = clients.any { it.authenticated }

    fun stop() {
        running = false
        ALogger.remoteSyncSink = null
        storage.clearConnectedAdminInfo()
        unregisterNsd()
        try { tcpServer?.close() } catch (_: Throwable) {}
        try { udpSocket?.close() } catch (_: Throwable) {}
        try { btServer?.close() } catch (_: Throwable) {}
        clients.forEach { it.close() }
        clients.clear()
        updateClientCount()
        scope.cancel()
    }

    fun clearDisconnectBannerLocally() {
        adminDisconnected = false
        NotificationHelper.clearPinnedAdminDisconnect(context)
    }

    fun broadcastSnapshot(force: Boolean = false, prebuilt: FarmSnapshot? = null) {
        val seqBefore = FarmRuntimeBus.currentMutationSeq()
        val snap = prebuilt ?: storage.buildSnapshot(adminDisconnected, getLocalIpAddress(), Protocol.DEFAULT_TCP_PORT)
        val localChanged = if (prebuilt != null) false else FarmRuntimeBus.publishSnapshotIfChanged(snap, expectedSeq = seqBefore)
        val authClients = clients.filter { it.authenticated }
        if (authClients.isEmpty()) return
        val nowMs = System.currentTimeMillis()
        val prev = lastBroadcastSnap
        val netChanged = force || prev == null || prev.copy(timestampMs = snap.timestampMs) != snap
        if (!netChanged && !localChanged && nowMs - lastBroadcastAtMs < 15_000L) return
        lastBroadcastSnap = snap
        lastBroadcastAtMs = nowMs
        val pkt = JSONObject().apply {
            put("type", "snapshot")
            put("snapshot", Protocol.snapshotToJson(snap))
        }
        authClients.forEach { c ->
            scope.launch {
                if (!c.sendJson(pkt)) {
                    clients.remove(c)
                    c.close()
                }
            }
        }
    }

    fun broadcastEvent(event: FarmEvent) {
        val authClients = clients.filter { it.authenticated }
        if (authClients.isEmpty()) return
        val pkt = JSONObject().apply {
            put("type", "event")
            put("id", event.id)
            put("tsEpoch", event.tsEpoch)
            put("severity", event.severity.name)
            put("code", event.code)
            put("title", event.title)
            put("message", event.message)
        }
        authClients.forEach { it.sendJson(pkt) }
    }

    private fun onAdminAuthenticated() {
        adminDisconnected = false
        NotificationHelper.clearPinnedAdminDisconnect(context)
        storage.resumeIfAdminPaused()
        updateClientCount()
        val isEn = prefs.language == AppLanguage.EN
        val ev = FarmEvent(
            id = System.currentTimeMillis(),
            tsEpoch = System.currentTimeMillis() / 1000L,
            severity = Severity.INFO,
            code = "LINK",
            title = if (isEn) "Admin connected" else "Администратор подключён",
            message = if (isEn) "Remote control active." else "Удалённое управление активно."
        )
        FarmRuntimeBus.emitPopup(ev)
    }

    private fun checkAdminDisconnect() {
        // Admins are purely a remote console: disconnecting NEVER pauses or affects the Farm.
        adminDisconnected = false
        val anyAuth = clients.any { it.authenticated }
        if (!anyAuth) {
            storage.clearConnectedAdminInfo()
            ALogger.log("LINK", "All admins offline -> farm continues running autonomously")
        }
        updateClientCount()
        broadcastSnapshot()
    }

    private fun updateClientCount() {
        val auth = clients.filter { it.authenticated }
        val list = auth.map { it.peerInfo }
        storage.updateConnectedAdminsList(list)
        FarmRuntimeBus.connectedAdmins.value = list
        FarmRuntimeBus.activeServerClients.value = auth.size
        val peer = if (auth.size <= 1) {
            auth.firstOrNull()?.let { "${it.peerName} (${it.channelName})" } ?: ""
        } else {
            "${auth.size} админ. (${auth.joinToString(", ") { it.peerName }})"
        }
        FarmRuntimeBus.linkStatus.value = FarmRuntimeBus.linkStatus.value.copy(
            connected = auth.isNotEmpty(),
            transportLabel = if (auth.isNotEmpty()) auth.map { it.channelName }.distinct().joinToString(", ") else "Ожидание (BT + Wi-Fi)",
            peerName = peer,
            adminDisconnectedAlert = adminDisconnected
        )
    }

    private suspend fun runHeartbeatWatchdog() {
        while (running) {
            delay(3000L)
            val now = System.currentTimeMillis()
            val timeoutMs = if (FarmRuntimeBus.syncProgress.value.active) 75_000L else 25_000L
            var dropped = false
            for (c in clients) {
                if (c.authenticated && now - c.lastHeartbeatMs > timeoutMs) {
                    clients.remove(c)
                    c.close()
                    dropped = true
                }
            }
            if (dropped) {
                updateClientCount()
                checkAdminDisconnect()
            }
        }
    }

    private suspend fun runTcpServer() {
        while (running) {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(Protocol.DEFAULT_TCP_PORT))
                tcpServer = ss
                while (running) {
                    val sock = ss.accept()
                    sock.tcpNoDelay = true
                    val session = ClientSession("Wi-Fi", sock.getInputStream(), sock.getOutputStream()) {
                        try { sock.close() } catch (_: Throwable) {}
                    }
                    clients.add(session)
                    scope.launch { session.loop() }
                }
            } catch (_: Throwable) {
                delay(3000L)
            }
        }
    }

    private suspend fun runUdpDiscoveryServer() {
        while (running) {
            try {
                val ds = DatagramSocket(Protocol.UDP_DISCOVERY_PORT, InetAddress.getByName("0.0.0.0"))
                ds.broadcast = true
                udpSocket = ds
                val buf = ByteArray(512)
                while (running) {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                    if (text == "FARM_DISCOVER") {
                        val ip = getLocalIpAddress()
                        if (ip.isNotEmpty()) {
                            val reply = JSONObject().apply {
                                put("name", "${Build.MANUFACTURER} ${Build.MODEL}")
                                put("ip", ip)
                                put("port", Protocol.DEFAULT_TCP_PORT)
                                put("version", "3.03.100")
                            }.toString().toByteArray(Charsets.UTF_8)
                            ds.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
                        }
                    }
                }
            } catch (_: Throwable) {
                delay(4000L)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runBtServer() {
        while (running) {
            try {
                if (!PermissionHelper.isBluetoothGranted(context)) {
                    delay(5000L)
                    continue
                }
                val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                val adapter: BluetoothAdapter? = bm?.adapter
                if (adapter == null || !adapter.isEnabled) {
                    delay(5000L)
                    continue
                }
                val srv = adapter.listenUsingRfcommWithServiceRecord(
                    Protocol.BT_SERVICE_NAME,
                    UUID.fromString(Protocol.BT_UUID_STR)
                )
                btServer = srv
                while (running) {
                    val sock: BluetoothSocket = srv.accept()
                    val session = ClientSession("Bluetooth", sock.inputStream, sock.outputStream) {
                        try { sock.close() } catch (_: Throwable) {}
                    }
                    clients.add(session)
                    scope.launch { session.loop() }
                }
            } catch (_: Throwable) {
                try { btServer?.close() } catch (_: Throwable) {}
                delay(4000L)
            }
        }
    }

    private fun registerNsd() {
        try {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val info = NsdServiceInfo().apply {
                serviceName = "FARM-ROOT-${Build.MODEL}"
                serviceType = Protocol.NSD_TYPE
                port = Protocol.DEFAULT_TCP_PORT
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            nsdListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
        }
    }

    private fun unregisterNsd() {
        try {
            val l = nsdListener ?: return
            nsdManager?.unregisterService(l)
            nsdListener = null
        } catch (_: Throwable) {
        }
    }

    companion object {
        fun getLocalIpAddress(): String {
            return try {
                val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<Int, String>>()
                for (iface in ifaces) {
                    if (!iface.isUp || iface.isLoopback) continue
                    val score = if (iface.name.startsWith("wlan", true)) 0 else 1
                    for (addr in iface.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            candidates.add(score to (addr.hostAddress ?: ""))
                        }
                    }
                }
                candidates.sortedBy { it.first }.firstOrNull { it.second.isNotEmpty() }?.second ?: ""
            } catch (_: Throwable) {
                ""
            }
        }
    }
}

