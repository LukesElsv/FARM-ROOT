package com.lks.farmroot.transport

import com.lks.farmroot.core.*
import org.json.JSONArray
import org.json.JSONObject

object Protocol {
    const val DEFAULT_TCP_PORT = 30310
    const val UDP_DISCOVERY_PORT = 30311
    const val BT_SERVICE_NAME = "FARM-ROOT-303100"
    const val BT_UUID_STR = "fa303100-9a7b-4c5d-8e1f-202611250303"
    const val NSD_TYPE = "_farmroot._tcp."

    fun peerDeviceToJson(p: PeerDeviceInfo): JSONObject = JSONObject().apply {
        put("sessionId", p.sessionId)
        put("roleLabel", p.roleLabel)
        put("connected", p.connected)
        put("isDesktop", p.isDesktop)
        put("deviceName", p.deviceName)
        put("romLine", p.romLine)
        put("transportLabel", p.transportLabel)
        put("endpoint", p.endpoint)
        put("appVersion", p.appVersion)
        put("imeiInfo", p.imeiInfo)
        put("simInfo", p.simInfo)
        put("rootInfo", p.rootInfo)
        put("vpnInfo", p.vpnInfo)
    }

    fun peerDeviceFromJson(o: JSONObject?): PeerDeviceInfo {
        if (o == null) return PeerDeviceInfo()
        return PeerDeviceInfo(
            sessionId = o.optString("sessionId", ""),
            roleLabel = o.optString("roleLabel", ""),
            connected = o.optBoolean("connected", false),
            isDesktop = o.optBoolean("isDesktop", false),
            deviceName = o.optString("deviceName", ""),
            romLine = o.optString("romLine", ""),
            transportLabel = o.optString("transportLabel", ""),
            endpoint = o.optString("endpoint", ""),
            appVersion = o.optString("appVersion", "3.03.100"),
            imeiInfo = o.optString("imeiInfo", "—"),
            simInfo = o.optString("simInfo", "—"),
            rootInfo = o.optString("rootInfo", "—"),
            vpnInfo = o.optString("vpnInfo", "—")
        )
    }

    fun snapshotToJson(s: FarmSnapshot): JSONObject {
        val obj = JSONObject()
        obj.put("version", s.version)
        obj.put("scriptInstalled", s.scriptInstalled)
        obj.put("scriptRunning", s.scriptRunning)
        obj.put("paused", s.paused)
        obj.put("adminDisconnected", s.adminDisconnected)
        obj.put("safeMode", s.safeMode)
        obj.put("safeModeError", s.safeModeError)
        obj.put("vpnActive", s.vpnActive)
        obj.put("batteryPercent", s.batteryPercent)
        obj.put("charging", s.charging)
        obj.put("chargeTimeRemainingSec", s.chargeTimeRemainingSec)
        obj.put("language", s.language)
        obj.put("reportIntervalSec", s.reportIntervalSec)
        obj.put("nextReportEpoch", s.nextReportEpoch)
        obj.put("autostartEnabled", s.autostartEnabled)
        obj.put("autostartIntervalSec", s.autostartIntervalSec)
        obj.put("screenOffEnabled", s.screenOffEnabled)
        obj.put("screenOffDelaySec", s.screenOffDelaySec)
        obj.put("bootAutostartEnabled", s.bootAutostartEnabled)
        obj.put("bootAutostartDelaySec", s.bootAutostartDelaySec)

        val qObj = JSONObject()
        qObj.put("enabled", s.quietMode.enabled)
        qObj.put("start", s.quietMode.startHhMm)
        qObj.put("end", s.quietMode.endHhMm)
        qObj.put("activeNow", s.quietMode.activeNow)
        obj.put("quietMode", qObj)

        obj.put("tgBotEnabled", s.tgBotEnabled)
        obj.put("tgToken", s.tgToken)
        obj.put("tgChatId", s.tgChatId)
        obj.put("notifyTelegramEnabled", s.notifyTelegramEnabled)
        obj.put("notifySystemEnabled", s.notifySystemEnabled)
        obj.put("rootAvailable", s.rootAvailable)
        obj.put("rootManager", s.rootManager)
        obj.put("macroLogTail", s.macroLogTail)
        obj.put("macroReport", s.macroReport)
        obj.put("crashLogTail", s.crashLogTail)
        obj.put("verboseLogTail", s.verboseLogTail)
        obj.put("diagReport", s.diagReport)
        obj.put("serverIp", s.serverIp)
        obj.put("serverPort", s.serverPort)
        obj.put("farmDeviceName", s.farmDeviceName)
        obj.put("farmRomFull", s.farmRomFull)
        obj.put("alogsEnabled", s.alogsEnabled)
        obj.put("alogsTail", s.alogsTail)
        obj.put("stayOnWhilePluggedIn", s.stayOnWhilePluggedIn)
        obj.put("farmDeviceInfo", peerDeviceToJson(s.farmDeviceInfo))
        obj.put("adminPeerInfo", peerDeviceToJson(s.adminPeerInfo))
        val adminsArr = JSONArray()
        s.connectedAdmins.forEach { adminsArr.put(peerDeviceToJson(it)) }
        obj.put("connectedAdmins", adminsArr)
        obj.put("timestampMs", s.timestampMs)

        val qArr = JSONArray()
        s.queueOrder.forEach { qArr.put(it) }
        obj.put("queueOrder", qArr)

        val botsArr = JSONArray()
        for (b in s.bots) {
            val bo = JSONObject()
            bo.put("id", b.id)
            bo.put("name", b.name)
            bo.put("icon", b.icon)
            bo.put("domain", b.domain)
            bo.put("enabled", b.enabled)
            bo.put("upgradeable", b.upgradeable)
            bo.put("stock", b.stock)
            val ba = JSONArray()
            for (bt in b.batches) {
                val bto = JSONObject()
                bto.put("id", bt.id)
                bto.put("intervalSec", bt.intervalSec)
                bto.put("xCount", bt.xCount)
                bto.put("command", bt.command)
                bto.put("type", bt.type)
                bto.put("timeHhMm", bt.timeHhMm)
                bto.put("remaining", bt.remaining)
                bto.put("nextTargetEpoch", bt.nextTargetEpoch)
                ba.put(bto)
            }
            bo.put("batches", ba)
            botsArr.put(bo)
        }
        obj.put("bots", botsArr)

        val verArr = JSONArray()
        for (v in s.versions) {
            val vo = JSONObject()
            vo.put("index", v.index)
            vo.put("fileName", v.fileName)
            vo.put("version", v.version)
            vo.put("date", v.date)
            vo.put("sizeBytes", v.sizeBytes)
            verArr.put(vo)
        }
        obj.put("versions", verArr)

        val evArr = JSONArray()
        for (e in s.events) {
            val eo = JSONObject()
            eo.put("id", e.id)
            eo.put("tsEpoch", e.tsEpoch)
            eo.put("severity", e.severity.name)
            eo.put("code", e.code)
            eo.put("title", e.title)
            eo.put("message", e.message)
            evArr.put(eo)
        }
        obj.put("events", evArr)

        val repArr = JSONArray()
        for (r in s.statusReports) {
            val ro = JSONObject()
            ro.put("id", r.id)
            ro.put("tsEpoch", r.tsEpoch)
            ro.put("title", r.title)
            ro.put("body", r.body)
            repArr.put(ro)
        }
        obj.put("statusReports", repArr)
        return obj
    }

    fun snapshotFromJson(obj: JSONObject): FarmSnapshot {
        val qObj = obj.optJSONObject("quietMode") ?: JSONObject()
        val quiet = QuietModeConfig(
            enabled = qObj.optBoolean("enabled", false),
            startHhMm = qObj.optString("start", "23:00"),
            endHhMm = qObj.optString("end", "07:00"),
            activeNow = qObj.optBoolean("activeNow", false)
        )

        val queueOrder = mutableListOf<String>()
        obj.optJSONArray("queueOrder")?.let { arr ->
            for (i in 0 until arr.length()) queueOrder.add(arr.optString(i))
        }

        val bots = mutableListOf<BotInfo>()
        obj.optJSONArray("bots")?.let { arr ->
            for (i in 0 until arr.length()) {
                val bo = arr.optJSONObject(i) ?: continue
                val batches = mutableListOf<BotBatch>()
                bo.optJSONArray("batches")?.let { ba ->
                    for (j in 0 until ba.length()) {
                        val bto = ba.optJSONObject(j) ?: continue
                        batches.add(
                            BotBatch(
                                id = bto.optString("id", "b1"),
                                intervalSec = bto.optLong("intervalSec", 3600L),
                                xCount = bto.optInt("xCount", 1),
                                command = bto.optString("command", "/start"),
                                type = bto.optString("type", "interval"),
                                timeHhMm = bto.optString("timeHhMm", ""),
                                remaining = bto.optInt("remaining", 0),
                                nextTargetEpoch = bto.optLong("nextTargetEpoch", 0L)
                            )
                        )
                    }
                }
                bots.add(
                    BotInfo(
                        id = bo.optString("id"),
                        name = bo.optString("name"),
                        icon = bo.optString("icon", "🤖"),
                        domain = bo.optString("domain"),
                        enabled = bo.optBoolean("enabled", true),
                        upgradeable = bo.optBoolean("upgradeable", false),
                        stock = bo.optBoolean("stock", false),
                        batches = batches
                    )
                )
            }
        }

        val versions = mutableListOf<VersionItem>()
        obj.optJSONArray("versions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val vo = arr.optJSONObject(i) ?: continue
                versions.add(
                    VersionItem(
                        index = vo.optInt("index", i + 1),
                        fileName = vo.optString("fileName"),
                        version = vo.optString("version"),
                        date = vo.optString("date"),
                        sizeBytes = vo.optLong("sizeBytes", 0L)
                    )
                )
            }
        }

        val events = mutableListOf<FarmEvent>()
        obj.optJSONArray("events")?.let { arr ->
            for (i in 0 until arr.length()) {
                val eo = arr.optJSONObject(i) ?: continue
                events.add(
                    FarmEvent(
                        id = eo.optLong("id", i.toLong()),
                        tsEpoch = eo.optLong("tsEpoch", 0L),
                        severity = Severity.parse(eo.optString("severity")),
                        code = eo.optString("code", "EVT"),
                        title = eo.optString("title", ""),
                        message = eo.optString("message", "")
                    )
                )
            }
        }

        val connectedAdmins = mutableListOf<PeerDeviceInfo>()
        obj.optJSONArray("connectedAdmins")?.let { arr ->
            for (i in 0 until arr.length()) {
                connectedAdmins.add(peerDeviceFromJson(arr.optJSONObject(i)))
            }
        }

        val statusReports = mutableListOf<StatusReportItem>()
        obj.optJSONArray("statusReports")?.let { arr ->
            for (i in 0 until arr.length()) {
                val ro = arr.optJSONObject(i) ?: continue
                statusReports.add(
                    StatusReportItem(
                        id = ro.optLong("id", i.toLong()),
                        tsEpoch = ro.optLong("tsEpoch", 0L),
                        title = ro.optString("title", ""),
                        body = ro.optString("body", "")
                    )
                )
            }
        }

        return FarmSnapshot(
            version = obj.optString("version", "V3.03.100"),
            scriptInstalled = obj.optBoolean("scriptInstalled", false),
            scriptRunning = obj.optBoolean("scriptRunning", false),
            paused = obj.optBoolean("paused", false),
            adminDisconnected = obj.optBoolean("adminDisconnected", false),
            safeMode = obj.optBoolean("safeMode", false),
            safeModeError = obj.optString("safeModeError", ""),
            vpnActive = obj.optBoolean("vpnActive", false),
            batteryPercent = obj.optInt("batteryPercent", -1),
            charging = obj.optBoolean("charging", false),
            chargeTimeRemainingSec = obj.optLong("chargeTimeRemainingSec", -1L),
            language = obj.optString("language", "RU"),
            reportIntervalSec = obj.optLong("reportIntervalSec", 3600L),
            nextReportEpoch = obj.optLong("nextReportEpoch", 0L),
            autostartEnabled = obj.optBoolean("autostartEnabled", false),
            autostartIntervalSec = obj.optLong("autostartIntervalSec", 3600L),
            screenOffEnabled = obj.optBoolean("screenOffEnabled", false),
            screenOffDelaySec = obj.optInt("screenOffDelaySec", 10),
            bootAutostartEnabled = obj.optBoolean("bootAutostartEnabled", true),
            bootAutostartDelaySec = obj.optInt("bootAutostartDelaySec", 10),
            quietMode = quiet,
            tgBotEnabled = obj.optBoolean("tgBotEnabled", true),
            tgToken = obj.optString("tgToken", ""),
            tgChatId = obj.optString("tgChatId", ""),
            notifyTelegramEnabled = obj.optBoolean("notifyTelegramEnabled", true),
            notifySystemEnabled = obj.optBoolean("notifySystemEnabled", true),
            rootAvailable = obj.optBoolean("rootAvailable", false),
            rootManager = obj.optString("rootManager", "Unknown"),
            bots = bots,
            queueOrder = queueOrder,
            macroLogTail = obj.optString("macroLogTail", ""),
            macroReport = obj.optString("macroReport", ""),
            crashLogTail = obj.optString("crashLogTail", ""),
            verboseLogTail = obj.optString("verboseLogTail", ""),
            diagReport = obj.optString("diagReport", ""),
            versions = versions,
            events = events,
            statusReports = statusReports,
            serverIp = obj.optString("serverIp", ""),
            serverPort = obj.optInt("serverPort", DEFAULT_TCP_PORT),
            farmDeviceName = obj.optString("farmDeviceName", ""),
            farmRomFull = obj.optString("farmRomFull", ""),
            alogsEnabled = obj.optBoolean("alogsEnabled", false),
            alogsTail = obj.optString("alogsTail", ""),
            stayOnWhilePluggedIn = obj.optInt("stayOnWhilePluggedIn", 0),
            farmDeviceInfo = peerDeviceFromJson(obj.optJSONObject("farmDeviceInfo")),
            adminPeerInfo = peerDeviceFromJson(obj.optJSONObject("adminPeerInfo")),
            connectedAdmins = connectedAdmins,
            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis())
        )
    }
}

