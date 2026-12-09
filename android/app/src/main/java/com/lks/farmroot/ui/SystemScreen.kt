package com.lks.farmroot.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lks.farmroot.BuildConfig
import com.lks.farmroot.core.*
import com.lks.farmroot.theme.DcsThemeSpec
import com.lks.farmroot.transport.FarmServerManager
import org.json.JSONObject

@Composable
fun SystemScreen(
    vm: FarmViewModel,
    theme: DcsThemeSpec,
    settings: UiSettingsState,
    snapshot: FarmSnapshot
) {
    val isEn = settings.language == AppLanguage.EN
    val isFarm = settings.role == DeviceRole.FARM
    val context = LocalContext.current
    val permissions by vm.permissions.collectAsState()
    val channels by vm.channelStates.collectAsState()
    val discoveredWifi by vm.discoveredWifi.collectAsState()
    val pairedBt by vm.pairedBt.collectAsState()
    val depLog by vm.depLog.collectAsState()
    val alogsEnabled by vm.alogsEnabled.collectAsState()
    val linkStatus by vm.linkStatus.collectAsState()
    val connectedAdmins by com.lks.farmroot.service.FarmRuntimeBus.connectedAdmins.collectAsState()
    val syncProgress by com.lks.farmroot.service.FarmRuntimeBus.syncProgress.collectAsState()

    val scriptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importCustomScriptFromUri(uri)
        }
    }

    var tgToken by remember(snapshot.tgToken) { mutableStateOf(snapshot.tgToken) }
    var tgChatId by remember(snapshot.tgChatId) { mutableStateOf(snapshot.tgChatId) }
    var tgBotEnabled by remember(snapshot.tgBotEnabled) { mutableStateOf(snapshot.tgBotEnabled) }

    var linkTransport by remember(settings.transport) { mutableStateOf(settings.transport) }
    var wifiHost by remember(settings.wifiHost) { mutableStateOf(settings.wifiHost) }
    var wifiPort by remember(settings.wifiPort) { mutableStateOf(settings.wifiPort.toString()) }
    var btAddr by remember(settings.btAddress) { mutableStateOf(settings.btAddress) }
    var btName by remember(settings.btName) { mutableStateOf(settings.btName) }
    var loginPassInput by remember { mutableStateOf("") }
    var curFarmPassInput by remember { mutableStateOf("") }
    var newFarmPassInput by remember { mutableStateOf("") }

    var bootDelayInput by remember(snapshot.bootAutostartDelaySec) { mutableStateOf(snapshot.bootAutostartDelaySec.toString()) }
    var autostartCustomInput by remember(snapshot.autostartIntervalSec) {
        mutableStateOf(FarmScheduleFormat.formatIntervalHhmmCompact(snapshot.autostartIntervalSec))
    }
    var showCustomAutostart by remember(snapshot.autostartIntervalSec) {
        mutableStateOf(snapshot.autostartIntervalSec !in listOf(120L, 300L, 600L, 900L, 1800L))
    }
    var reportInput by remember(snapshot.reportIntervalSec) {
        mutableStateOf(FarmScheduleFormat.formatIntervalHhmmCompact(snapshot.reportIntervalSec))
    }
    var showCustomReport by remember(snapshot.reportIntervalSec) {
        mutableStateOf(snapshot.reportIntervalSec !in listOf(300L, 900L, 1800L, 3600L, 7200L))
    }
    var screenDelayInput by remember(snapshot.screenOffDelaySec) { mutableStateOf(snapshot.screenOffDelaySec.toString()) }

    LaunchedEffect(Unit) {
        vm.refreshLocalPermissionsAndChannels()
        if (!isFarm) vm.refreshPairedBtDevices()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isFarm) {
            item(key = "connected_admins") {
            DcsCard(theme = theme) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ColorOsIconBadge(CosIcon.WIFI, size = 24.dp)
                            Text(
                                text = if (isEn) "Connected Admins (${connectedAdmins.size})" else "Подключённые администраторы (${connectedAdmins.size})",
                                color = theme.text,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.5.sp
                            )
                        }
                    }
                    if (connectedAdmins.isEmpty()) {
                        Surface(shape = RoundedCornerShape(12.dp), color = theme.surface2, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (isEn) "No active admin connections (waiting on BT + Wi-Fi)" else "Нет подключённых администраторов (ожидание BT + Wi-Fi)",
                                color = theme.muted,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    } else {
                        connectedAdmins.forEach { adminPeer ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = theme.surface2,
                                border = BorderStroke(1.dp, theme.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(if (adminPeer.isDesktop) "💻" else "📱", fontSize = 20.sp)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = adminPeer.deviceName.ifBlank { adminPeer.roleLabel },
                                            color = theme.text,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp
                                        )
                                        Text(
                                            text = "${adminPeer.transportLabel} · ${adminPeer.endpoint} · v${adminPeer.appVersion}",
                                            color = theme.accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (adminPeer.romLine.isNotBlank()) {
                                            Text(adminPeer.romLine, color = theme.muted, fontSize = 10.5.sp, maxLines = 1)
                                        }
                                    }
                                    if (!adminPeer.isDesktop) {
                                        OutlinedButton(
                                            onClick = { vm.requestPeerVersionSync(adminPeer.sessionId) },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, theme.border),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                        ) {
                                            Text("APK", color = theme.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Button(
                                        onClick = { vm.kickAdminSession(adminPeer.sessionId) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFD32F2F),
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(if (isEn) "Kick" else "Отключить", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        // 1. Device Role Switch
        item(key = "device_role") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (isEn) "Device Role" else "Тип устройства", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(DeviceRole.FARM, DeviceRole.ADMIN).forEach { role ->
                        val active = settings.role == role
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .dcsTileTouchGlow(14.dp, triggerOnSlide = false) { vm.setRoleAndRestartService(role) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) theme.accentSoft else theme.surface2,
                            border = BorderStroke(1.5.dp, if (active) theme.accent else theme.border)
                        ) {
                            Text(
                                text = if (role == DeviceRole.FARM) (if (isEn) "🌾 Farm" else "🌾 Ферма")
                                else (if (isEn) "🎛 Admin" else "🎛 Админ"),
                                color = if (active) theme.accent else theme.text,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                modifier = Modifier.padding(vertical = 10.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
                DcsGlowButton(
                    text = if (isEn) "Run Setup Wizard Again" else "Открыть мастер начальной настройки",
                    theme = theme,
                    primary = false,
                    onClick = { vm.reopenOnboarding() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        }

        // 1b. Dual OS Brain Mode (Auto / AOSP NABL4 / ColorOS)
        item(key = "os_brain_mode") {
            OsBrainSelectorCard(
                vm = vm,
                theme = theme,
                settings = settings,
                isEn = isEn,
                isFarm = isFarm,
                reinstallOnSelect = isFarm
            )
        }

        // 2. Connection & Password (BT + Wi-Fi)
        item(key = "connection") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorOsIconBadge(CosIcon.KEY, size = 24.dp)
                    Text(if (isEn) "Connection & Password" else "Подключение (Bluetooth / Wi-Fi) и пароль", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransportType.entries.forEach { tr ->
                        DcsGlowChip(
                            text = if (tr == TransportType.BLUETOOTH) "Bluetooth" else "Wi-Fi",
                            selected = linkTransport == tr,
                            theme = theme,
                            icon = if (tr == TransportType.BLUETOOTH) CosIcon.BLUETOOTH else CosIcon.WIFI,
                            onClick = { linkTransport = tr },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (isFarm) {
                    val ip = remember(snapshot.serverIp) { snapshot.serverIp.ifBlank { FarmServerManager.getLocalIpAddress() } }
                    Surface(shape = RoundedCornerShape(12.dp), color = theme.surface2) {
                        Text(
                            text = if (isEn) "Listening on BT & Wi-Fi: ${if (ip.isNotEmpty()) "$ip:30310" else "port 30310"}"
                            else "Ферма принимает BT и Wi-Fi: ${if (ip.isNotEmpty()) "$ip:30310" else "порт 30310"}",
                            color = theme.muted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else {
                    if (linkTransport == TransportType.BLUETOOTH) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (btName.isNotBlank()) "Выбрано: $btName ($btAddr)" else "Устройство не выбрано",
                                color = theme.muted,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { vm.refreshPairedBtDevices() }) {
                                Text(if (isEn) "Refresh" else "Обновить", color = theme.accent)
                            }
                        }
                        pairedBt.forEach { dev ->
                            val sel = btAddr == dev.address
                            Surface(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    btAddr = dev.address
                                    btName = dev.name
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) theme.accentSoft else theme.surface2,
                                border = BorderStroke(1.dp, if (sel) theme.accent else theme.border)
                            ) {
                                Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(dev.name, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(dev.address, color = theme.muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                }
                            }
                        }
                    } else {
                        DcsGlowButton(
                            text = if (isEn) "Scan Wi-Fi LAN" else "Найти ферму в Wi-Fi",
                            theme = theme,
                            primary = false,
                            onClick = { vm.scanWifiFarms() },
                            modifier = Modifier.fillMaxWidth()
                        )
                        discoveredWifi.forEach { host ->
                            Surface(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    wifiHost = host.ip
                                    wifiPort = host.port.toString()
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = theme.accentSoft,
                                border = BorderStroke(1.dp, theme.accent)
                            ) {
                                Text("${host.name} · ${host.ip}:${host.port}", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(10.dp))
                            }
                        }
                        DcsTextField(value = wifiHost, onValueChange = { wifiHost = it }, label = "IP фермы", placeholder = "192.168.1.50", theme = theme, modifier = Modifier.fillMaxWidth())
                        DcsTextField(value = wifiPort, onValueChange = { wifiPort = it.filter { c -> c.isDigit() } }, label = "Порт", placeholder = "30310", theme = theme, modifier = Modifier.fillMaxWidth())
                    }
                }

                if (!isFarm) {
                    DcsTextField(
                        value = loginPassInput,
                        onValueChange = { loginPassInput = it },
                        label = if (isEn) "Enter Farm password to connect" else "Введите пароль фермы для входа",
                        placeholder = if (settings.hasPassword) (if (isEn) "•••• (saved — enter to update)" else "•••• (сохранён — введите, чтобы обновить)") else "••••",
                        theme = theme,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                DcsGlowButton(
                    text = if (isFarm) (if (isEn) "Save Link Settings" else "Сохранить подключение")
                    else (if (isEn) "Connect / Save" else "Войти и сохранить"),
                    theme = theme,
                    primary = true,
                    onClick = {
                        vm.updateConnectionSettings(linkTransport, loginPassInput, wifiHost, wifiPort.toIntOrNull() ?: 30310, btAddr, btName)
                        loginPassInput = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = theme.border)

                // Separate "Change Farm Password" block: LOCKED on Admin until authenticated!
                val canChangeFarmPass = isFarm || linkStatus.connected
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = theme.surface2,
                    border = BorderStroke(1.dp, if (canChangeFarmPass) theme.border else Color(0xFFEF6C00).copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (canChangeFarmPass) {
                                if (isEn) "Change Farm Password" else "Изменить пароль на ферме"
                            } else {
                                if (isEn) "🔒 Change Farm Password (Locked)" else "🔒 Изменение пароля фермы (заблокировано)"
                            },
                            color = if (canChangeFarmPass) theme.text else Color(0xFFEF6C00),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        if (!canChangeFarmPass) {
                            Text(
                                text = if (isEn) {
                                    "Locked until successful login with the valid Farm password."
                                } else {
                                    "Заблокировано до факта успешного входа на ферму с верным паролем."
                                },
                                color = theme.muted,
                                fontSize = 11.5.sp
                            )
                        } else {
                            if (isFarm && settings.hasPassword) {
                                DcsTextField(
                                    value = curFarmPassInput,
                                    onValueChange = { curFarmPassInput = it },
                                    label = if (isEn) "Current Farm password" else "Текущий пароль фермы",
                                    placeholder = "••••",
                                    theme = theme,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            DcsTextField(
                                value = newFarmPassInput,
                                onValueChange = { newFarmPassInput = it },
                                label = if (isEn) "New Farm password" else "Новый пароль фермы",
                                placeholder = "••••",
                                theme = theme,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            DcsGlowButton(
                                text = if (isEn) "Change Password on Farm" else "Изменить пароль на ферме",
                                theme = theme,
                                primary = false,
                                enabled = newFarmPassInput.isNotBlank(),
                                onClick = {
                                    vm.changeFarmPassword(curFarmPassInput, newFarmPassInput)
                                    curFarmPassInput = ""
                                    newFarmPassInput = ""
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
        }

        // 3. Telegram Bot Connection
        item(key = "telegram") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorOsIconBadge(CosIcon.TELEGRAM, size = 24.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isEn) "Telegram Bot Connection" else "Подключение Telegram-бота", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text(
                            text = if (isEn) "Works in parallel with the app; can be toggled off" else "Работает параллельно с приложением; можно отключить",
                            color = theme.muted,
                            fontSize = 11.5.sp
                        )
                    }
                    DcsSwitch(
                        checked = tgBotEnabled,
                        onCheckedChange = { en ->
                            tgBotEnabled = en
                            vm.haptics.play(HapticPattern.TOGGLE)
                            vm.sendAction("set_telegram_enabled", JSONObject().put("enabled", en))
                        },
                        theme = theme
                    )
                }
                DcsTextField(
                    value = tgToken,
                    onValueChange = { tgToken = it },
                    label = "Bot Token",
                    placeholder = "123456:ABC...",
                    theme = theme,
                    modifier = Modifier.fillMaxWidth()
                )
                DcsTextField(
                    value = tgChatId,
                    onValueChange = { tgChatId = it },
                    label = "CHAT_ID",
                    placeholder = "123456789",
                    theme = theme,
                    modifier = Modifier.fillMaxWidth()
                )
                DcsGlowButton(
                    text = if (isEn) "Save Telegram Bot Config" else "Сохранить настройки Telegram-бота",
                    theme = theme,
                    primary = true,
                    onClick = {
                        vm.sendAction(
                            "set_telegram",
                            JSONObject()
                                .put("enabled", tgBotEnabled)
                                .put("token", tgToken)
                                .put("chatId", tgChatId)
                                .put("notifyTelegram", snapshot.notifyTelegramEnabled)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        }

        // 4. Notifications Management + Two-Way System Channels
        item(key = "notifications") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorOsIconBadge(CosIcon.NOTIFICATIONS, size = 24.dp)
                    Text(if (isEn) "Notifications Management" else "Управление уведомлениями", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
                Text(
                    text = if (isEn) "In-app popups are always active. Below you control System and Telegram notifications."
                    else "Попапы внутри приложения отключить нельзя. Здесь настраивается отправка в систему и в Telegram-бота.",
                    color = theme.muted,
                    fontSize = 11.5.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isEn) "Send to Android System" else "Отправлять от приложения в систему", color = theme.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    DcsSwitch(checked = settings.notifySystemEnabled, onCheckedChange = { vm.setNotifySystemEnabled(it) }, theme = theme)
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isEn) "Send to Telegram Bot" else "Отправлять в Telegram-бота", color = theme.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    DcsSwitch(
                        checked = snapshot.notifyTelegramEnabled,
                        onCheckedChange = { en -> vm.sendAction("set_notify_tg", JSONObject().put("enabled", en)) },
                        theme = theme
                    )
                }

                HorizontalDivider(color = theme.border)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isEn) "System Notification Channels (2-way sync)" else "Каналы уведомлений Android (по типам)",
                        color = theme.accent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    TextButton(onClick = { vm.refreshLocalPermissionsAndChannels() }) {
                        Text(if (isEn) "Sync" else "Синхр.", fontSize = 12.sp)
                    }
                }
                channels.forEach { ch ->
                    Surface(
                        modifier = Modifier.dcsTileTouchGlow(12.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = theme.surface2,
                        border = BorderStroke(1.dp, theme.border)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(if (isEn) ch.titleEn else ch.titleRu, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                    Text(
                                        text = (if (isEn) "System: " else "Система: ") + (if (ch.systemEnabled) "✅ ON" else "🔴 OFF"),
                                        color = if (ch.systemEnabled) Color(0xFF2E7D32) else Color(0xFFD32F2F),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                DcsSwitch(
                                    checked = ch.appEnabled && ch.systemEnabled,
                                    onCheckedChange = { en ->
                                        vm.setChannelAppEnabled(ch.id, en)
                                        if (en && !ch.systemEnabled) {
                                            NotificationHelper.openChannelSettings(context, ch.id)
                                        }
                                    },
                                    theme = theme
                                )
                            }
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    onClick = { NotificationHelper.openChannelSettings(context, ch.id) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(if (isEn) "Open System Channel Settings →" else "Открыть канал в системе →", color = theme.accent, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // 5. Farm Boot Autostart & Timings
        item(key = "autostart_timings") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorOsIconBadge(CosIcon.POWER_AUTO, size = 24.dp)
                    Text(if (isEn) "Autostart & Timers" else "Автозапуск и интервалы", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
                if (isFarm) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (isEn) "Boot Autostart (Farm only)" else "Автозапуск при включении телефона", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text(if (isEn) "After delay: Happ VPN → engine → app" else "После задержки: Happ VPN → движок → приложение", color = theme.muted, fontSize = 11.5.sp)
                        }
                        DcsSwitch(
                            checked = settings.bootAutostartEnabled,
                            onCheckedChange = { en ->
                                vm.sendAction("set_boot_autostart", JSONObject().put("enabled", en).put("delaySec", bootDelayInput.toIntOrNull() ?: 10))
                            },
                            theme = theme
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        DcsTextField(
                            value = bootDelayInput,
                            onValueChange = { bootDelayInput = it.filter { c -> c.isDigit() } },
                            label = if (isEn) "Boot delay (sec)" else "Задержка старта (сек)",
                            placeholder = "10",
                            theme = theme,
                            modifier = Modifier.weight(1f)
                        )
                        DcsGlowButton(
                            text = if (isEn) "Set" else "Ок",
                            theme = theme,
                            primary = true,
                            onClick = {
                                val d = (bootDelayInput.toIntOrNull() ?: 10).coerceIn(3, 300)
                                bootDelayInput = d.toString()
                                vm.sendAction("set_boot_autostart", JSONObject().put("enabled", settings.bootAutostartEnabled).put("delaySec", d))
                            }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5, 10, 15, 30, 60).forEach { sec ->
                            DcsGlowChip(
                                text = "${sec}с",
                                selected = settings.bootAutostartDelaySec == sec,
                                theme = theme,
                                onClick = {
                                    bootDelayInput = sec.toString()
                                    vm.sendAction("set_boot_autostart", JSONObject().put("enabled", settings.bootAutostartEnabled).put("delaySec", sec))
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    HorizontalDivider(color = theme.border)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ColorOsIconBadge(CosIcon.VPN, size = 24.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (isEn) "Happ VPN Reconnect" else "Переподключение Happ VPN", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text(if (isEn) "Opens Happ and double-taps power" else "Открывает Happ и 2× жмёт кнопку VPN", color = theme.muted, fontSize = 11.5.sp)
                        }
                        DcsGlowButton(
                            text = if (isEn) "Reconnect" else "Обновить",
                            theme = theme,
                            primary = false,
                            icon = CosIcon.VPN,
                            onClick = {
                                vm.sendAction("reconnect_vpn", JSONObject(), busyLabel = if (isEn) "Reconnecting Happ VPN..." else "Переподключение Happ VPN...")
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                    HorizontalDivider(color = theme.border)
                }

                // In-pause autostart (script) with quick presets (2m, 5m, 10m, 15m, 30m) + Custom ("Более")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isEn) "Auto-resume after pause" else "Автовозобновление после паузы", color = theme.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text(
                            text = FarmScheduleFormat.formatIntervalHuman(snapshot.autostartIntervalSec, isEn),
                            color = theme.muted,
                            fontSize = 11.5.sp
                        )
                    }
                    DcsSwitch(
                        checked = snapshot.autostartEnabled,
                        onCheckedChange = { en -> vm.sendAction("set_autostart", JSONObject().put("enabled", en).put("intervalSec", snapshot.autostartIntervalSec)) },
                        theme = theme
                    )
                }
                val autostartPresets = listOf(120L to "2м", 300L to "5м", 600L to "10м", 900L to "15м", 1800L to "30м")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        autostartPresets.forEach { (secVal, labelVal) ->
                            DcsGlowChip(
                                text = labelVal,
                                selected = !showCustomAutostart && snapshot.autostartIntervalSec == secVal,
                                theme = theme,
                                onClick = {
                                    showCustomAutostart = false
                                    autostartCustomInput = FarmScheduleFormat.formatIntervalHhmmCompact(secVal)
                                    vm.sendAction("set_autostart", JSONObject().put("enabled", snapshot.autostartEnabled).put("intervalSec", secVal))
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    DcsGlowChip(
                        text = if (isEn) "More (custom 0230...)" else "Более (ввести своё, напр. 0230)",
                        selected = showCustomAutostart,
                        theme = theme,
                        onClick = { showCustomAutostart = !showCustomAutostart },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (showCustomAutostart) {
                        val parsedAuto = FarmScheduleFormat.parseIntervalFlexible(autostartCustomInput)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DcsTextField(
                                value = autostartCustomInput,
                                onValueChange = { autostartCustomInput = it },
                                label = if (isEn) "Interval (e.g. 0230 = 2h 30m)" else "Интервал (напр. 0230 = 2ч 30м)",
                                placeholder = "0230 / 45m",
                                theme = theme,
                                modifier = Modifier.weight(1f)
                            )
                            DcsGlowButton(
                                text = "Ок",
                                theme = theme,
                                primary = true,
                                enabled = parsedAuto != null,
                                onClick = {
                                    val sec = parsedAuto ?: return@DcsGlowButton
                                    vm.sendAction("set_autostart", JSONObject().put("enabled", snapshot.autostartEnabled).put("intervalSec", sec))
                                }
                            )
                        }
                        Text(
                            text = if (parsedAuto != null) {
                                val hTxt = FarmScheduleFormat.formatIntervalHuman(parsedAuto, isEn)
                                if (isEn) "✓ Auto-resume in $hTxt" else "✓ Возобновление через $hTxt"
                            } else {
                                if (isEn) "⚠️ Format: 0230 (2h 30m), 45m, 2h" else "⚠️ Формат: 0230 (2ч 30м), 45m, 2h"
                            },
                            color = if (parsedAuto != null) (if (theme.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)) else Color(0xFFD32F2F),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Screen sleep
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isEn) "Screen sleep after macro" else "Сон экрана после макроса", color = theme.text, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Text("${snapshot.screenOffDelaySec} сек", color = theme.muted, fontSize = 11.5.sp)
                    }
                    DcsSwitch(
                        checked = snapshot.screenOffEnabled,
                        onCheckedChange = { en -> vm.sendAction("set_screen_sleep", JSONObject().put("enabled", en).put("delaySec", screenDelayInput.toIntOrNull() ?: 10)) },
                        theme = theme
                    )
                }
                if (snapshot.stayOnWhilePluggedIn > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFF9F2E).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color(0xFFFF9F2E).copy(alpha = 0.55f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isEn) {
                                    "⚠️ Android Developer option 'Stay awake while charging' (${snapshot.stayOnWhilePluggedIn}) is ON — screen dims at timeout and won't sleep while plugged in."
                                } else {
                                    "⚠️ В настройках разработчика включено «Не выключать экран при зарядке» (${snapshot.stayOnWhilePluggedIn}) — при кабеле экран тускнеет, но не засыпает."
                                },
                                color = theme.text,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp
                            )
                            DcsGlowButton(
                                text = if (isEn) "Disable Stay Awake" else "Исправить (выкл. Stay Awake)",
                                theme = theme,
                                primary = false,
                                onClick = { vm.sendAction("fix_stay_awake") },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                HorizontalDivider(color = theme.border)

                // Report interval presets (5m, 15m, 30m, 1h, 2h) + Custom 0230 format + Send Report Now
                val curRepHuman = FarmScheduleFormat.formatIntervalHuman(snapshot.reportIntervalSec, isEn)
                val nextRepInfo = if (snapshot.nextReportEpoch > 0L) {
                    val leftSec = (snapshot.nextReportEpoch - (System.currentTimeMillis() / 1000L)).coerceAtLeast(0L)
                    if (leftSec == 0L) (if (isEn) " · due now" else " · скоро")
                    else {
                        val h = leftSec / 3600L
                        val m = (leftSec % 3600L) / 60L
                        val s = leftSec % 60L
                        val tStr = "%02d:%02d:%02d".format(h, m, s)
                        if (isEn) " · next in $tStr" else " · до отчёта $tStr"
                    }
                } else ""
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isEn) "Status Reports (System Notification & Logs)" else "Отчёты статуса (в систему и логи)",
                        color = theme.text,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = (if (isEn) "Every $curRepHuman" else "Сейчас: каждые $curRepHuman") + nextRepInfo,
                        color = theme.muted,
                        fontSize = 11.5.sp
                    )
                    val reportPresets = if (isEn) {
                        listOf(300L to "5m", 900L to "15m", 1800L to "30m", 3600L to "1h", 7200L to "2h")
                    } else {
                        listOf(300L to "5м", 900L to "15м", 1800L to "30м", 3600L to "1ч", 7200L to "2ч")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        reportPresets.forEach { (secVal, labelVal) ->
                            DcsGlowChip(
                                text = labelVal,
                                selected = !showCustomReport && snapshot.reportIntervalSec == secVal,
                                theme = theme,
                                onClick = {
                                    showCustomReport = false
                                    reportInput = FarmScheduleFormat.formatIntervalHhmmCompact(secVal)
                                    vm.haptics.play(HapticPattern.TAP)
                                    vm.sendAction("set_report_interval", JSONObject().put("seconds", secVal))
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    DcsGlowChip(
                        text = if (isEn) "More (custom 0230...)" else "Более (ввести своё, напр. 0230)",
                        selected = showCustomReport,
                        theme = theme,
                        onClick = { showCustomReport = !showCustomReport },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (showCustomReport) {
                        val parsedRep = FarmScheduleFormat.parseIntervalFlexible(reportInput)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DcsTextField(
                                value = reportInput,
                                onValueChange = { reportInput = it },
                                label = if (isEn) "Report interval (0230 = 2h 30m)" else "Интервал отчётов (напр. 0230 = 2ч 30м)",
                                placeholder = "0100 / 0230",
                                theme = theme,
                                modifier = Modifier.weight(1f)
                            )
                            DcsGlowButton(
                                text = "Ок",
                                theme = theme,
                                primary = true,
                                enabled = parsedRep != null,
                                onClick = {
                                    val sec = parsedRep ?: return@DcsGlowButton
                                    vm.haptics.play(HapticPattern.TAP)
                                    vm.sendAction("set_report_interval", JSONObject().put("seconds", sec))
                                }
                            )
                        }
                        Text(
                            text = if (parsedRep != null) {
                                val hTxt = FarmScheduleFormat.formatIntervalHuman(parsedRep, isEn)
                                if (isEn) "✓ Every $hTxt" else "✓ Каждые $hTxt"
                            } else {
                                if (isEn) "⚠️ Format: 0230 (2h 30m), 60m, 2h" else "⚠️ Формат: 0230 (2ч 30м), 60m, 2h"
                            },
                            color = if (parsedRep != null) (if (theme.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)) else Color(0xFFD32F2F),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    DcsGlowButton(
                        text = if (isEn) "Send Full Report Now" else "Отправить отчёт сейчас",
                        theme = theme,
                        primary = false,
                        icon = CosIcon.NOTIFICATIONS,
                        onClick = {
                            vm.haptics.play(HapticPattern.TAP)
                            vm.sendAction("send_report")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        }

        // 6. Script, Dependencies, Safe Mode & Versions
        item(key = "script_versions") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorOsIconBadge(CosIcon.TERMINAL, size = 24.dp)
                    Column {
                        Text(if (isEn) "Script & Versions (Termux)" else "Скрипт, зависимости и версии", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        val activeBrainTxt = if (settings.effectiveOsBrain == OsBrainMode.COLOROS) "ColorOS" else "AOSP (база NABL4)"
                        Text(
                            text = if (isEn) "Active engine brain: $activeBrainTxt" else "Активный мозг скрипта: $activeBrainTxt",
                            color = theme.accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (isFarm) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        DcsGlowButton(
                            text = if (isEn) "Restore & Start" else "Восстановить и запуск",
                            theme = theme,
                            primary = true,
                            icon = CosIcon.PLAY,
                            onClick = { vm.installScriptFromSetup(andStart = true) },
                            modifier = Modifier.weight(1f)
                        )
                        DcsGlowButton(
                            text = if (isEn) "Stop Script" else "Остановить скрипт",
                            theme = theme,
                            primary = false,
                            icon = CosIcon.PAUSE,
                            onClick = { vm.sendAction("stop_script") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    DcsGlowButton(
                        text = if (isEn) "Check/Install Deps & Selftest" else "Проверить/установить зависимости + тест",
                        theme = theme,
                        primary = false,
                        icon = CosIcon.DIAGNOSTICS,
                        onClick = { vm.checkAndInstallDepsFromSetup() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (depLog.isNotBlank()) {
                        Surface(shape = RoundedCornerShape(12.dp), color = theme.surface2) {
                            Text(depLog, color = theme.text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
                if (snapshot.safeMode) {
                    DcsGlowButton(
                        text = if (isEn) "Exit Safe Mode" else "Выйти из безопасного режима",
                        theme = theme,
                        primary = true,
                        accentOverride = Color(0xFFEF6C00),
                        icon = CosIcon.SHIELD,
                        onClick = { vm.sendAction("exit_safe") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                DcsGlowButton(
                    text = if (isEn) "Update Script" else "Обновить скрипт",
                    theme = theme,
                    primary = true,
                    icon = CosIcon.BACKUP,
                    onClick = { scriptPickerLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (isEn) {
                        "Current APK: ${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE}) · pull Farm → Admin starts immediately without blocking on Farm"
                    } else {
                        "Текущий APK: ${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE}) · старые скрипты ниже V3.03 блокируются"
                    },
                    color = theme.muted,
                    fontSize = 11.sp
                )
                DcsGlowButton(
                    text = if (isFarm) {
                        if (isEn) "Send Version: Farm → Admin" else "Отправить с Фермы → на Админа"
                    } else {
                        if (isEn) "Send Version: Admin → Farm" else "Отправить с Админа → на Ферму"
                    },
                    theme = theme,
                    primary = false,
                    enabled = linkStatus.connected && !syncProgress.active,
                    icon = CosIcon.DIAGNOSTICS,
                    onClick = { vm.requestPeerVersionSync() },
                    modifier = Modifier.fillMaxWidth()
                )
                DcsGlowButton(
                    text = if (isFarm) {
                        if (isEn) "Install from Admin → to Farm" else "Переустановить с Админа → на Ферму"
                    } else {
                        if (isEn) "Install from Farm → to Admin" else "Переустановить с Фермы → на Админа"
                    },
                    theme = theme,
                    primary = false,
                    enabled = linkStatus.connected && !syncProgress.active,
                    icon = CosIcon.BACKUP,
                    onClick = { vm.requestPullPeerVersionSync() },
                    modifier = Modifier.fillMaxWidth()
                )
                if (syncProgress.active) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(syncProgress.label, color = theme.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(
                            progress = { (syncProgress.percent.coerceIn(0, 100)) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = theme.accent,
                            trackColor = theme.border
                        )
                    }
                }
                DcsGlowButton(
                    text = if (isEn) "Save Current Script Version" else "Сохранить текущую версию скрипта",
                    theme = theme,
                    primary = false,
                    icon = CosIcon.BACKUP,
                    onClick = { vm.sendAction("save_version") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (snapshot.versions.isNotEmpty()) {
                    Text(if (isEn) "Saved Versions (tap to rollback)" else "Сохранённые версии (откат)", color = theme.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    snapshot.versions.take(8).forEach { v ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .dcsTileTouchGlow(12.dp, triggerOnSlide = false) {
                                    vm.sendAction("rollback", JSONObject().put("index", v.index))
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = theme.surface2,
                            border = BorderStroke(1.dp, theme.border)
                        ) {
                            Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("↩️ ${v.version}", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                Text(v.fileName, color = theme.muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
        }

        // Hidden ALOGS Dual-Device Detailed Hardware & Telecom Diagnostics Card (only visible when unlocked)
        if (alogsEnabled) {
            item(key = "alogs_tech_info") {
            val farmDev = if (isFarm) vm.buildLocalDevicePeerInfo(snapshot, linkStatus) else snapshot.farmDeviceInfo
            val adminDev = if (!isFarm) vm.buildLocalDevicePeerInfo(snapshot, linkStatus) else snapshot.adminPeerInfo
            DcsCard(theme = theme) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColorOsIconBadge(CosIcon.SHIELD, size = 24.dp)
                        Text(
                            text = if (isEn) "Extended Device Info (Farm + Admin)" else "Расширенная информация (Ферма + Админ)",
                            color = theme.accent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                    @Composable
                    fun techBlock(title: String, d: PeerDeviceInfo) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().dcsTileTouchGlow(12.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = theme.surface2,
                            border = BorderStroke(1.dp, theme.border)
                        ) {
                            Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(title, color = theme.accent, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                Text("Устройство: ${d.deviceName.ifBlank { "—" }}", color = theme.text, fontSize = 11.5.sp)
                                Text("Прошивка: ${d.romLine.ifBlank { "—" }}", color = theme.text, fontSize = 11.5.sp)
                                Text("IMEI / ID: ${d.imeiInfo}", color = theme.muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                Text("SIM: ${d.simInfo}", color = theme.muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                Text("Канал: ${d.transportLabel} · ${d.endpoint.ifBlank { "—" }}", color = theme.muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                Text("Root: ${d.rootInfo} · VPN: ${d.vpnInfo}", color = theme.muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }
                        }
                    }
                    techBlock(if (isEn) "🌾 Farm Device" else "🌾 Устройство-Ферма", farmDev)
                    techBlock(if (isEn) "🎛 Admin Device" else "🎛 Устройство-Администратор", adminDev)
                }
            }
            }
        }

        // 8. Expandable Permissions Checklist
        item(key = "permissions_checklist") {
        PermissionsChecklistBlock(
            permissions = permissions,
            theme = theme,
            isEn = isEn,
            initiallyExpanded = false,
            onGrantViaRoot = if (isFarm) ({ vm.grantAllPermissionsViaRoot() }) else null,
            onRefresh = { vm.refreshLocalPermissionsAndChannels() }
        )
        }
    }
}

