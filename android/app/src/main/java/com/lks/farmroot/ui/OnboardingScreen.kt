package com.lks.farmroot.ui

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lks.farmroot.core.*
import com.lks.farmroot.theme.DcsThemeSpec
import com.lks.farmroot.transport.FarmServerManager

@Composable
fun OnboardingScreen(
    vm: FarmViewModel,
    theme: DcsThemeSpec
) {
    val settings by vm.uiSettings.collectAsState()
    val permissions by vm.permissions.collectAsState()
    val rootCheck by vm.localRootCheck.collectAsState()
    val snapshot by vm.snapshot.collectAsState()
    val discoveredWifi by vm.discoveredWifi.collectAsState()
    val pairedBt by vm.pairedBt.collectAsState()
    val depLog by vm.depLog.collectAsState()
    val isEn = settings.language == AppLanguage.EN

    val filesExist = remember { vm.farmFilesDetected }
    var step by remember { mutableIntStateOf(0) } // 0..3

    var chosenRole by remember {
        mutableStateOf(
            if (settings.role != DeviceRole.UNSET) settings.role
            else if (filesExist) DeviceRole.FARM else DeviceRole.ADMIN
        )
    }
    var chosenTransport by remember { mutableStateOf(settings.transport) }
    var password by remember { mutableStateOf("") }
    var wifiHost by remember { mutableStateOf(settings.wifiHost) }
    var wifiPort by remember { mutableStateOf(settings.wifiPort.toString()) }
    var btAddr by remember { mutableStateOf(settings.btAddress) }
    var btName by remember { mutableStateOf(settings.btName) }

    LaunchedEffect(step, chosenRole) {
        vm.prefs.role = chosenRole
        vm.refreshLocalPermissionsAndChannels()
        if (step == 1 && chosenRole == DeviceRole.FARM) {
            vm.checkRootForSetup()
        }
        if (step == 3 && chosenRole == DeviceRole.ADMIN) {
            vm.refreshPairedBtDevices()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        // Header + step dots
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "FARM-ROOT 3.03.100",
                    color = theme.text,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp
                )
                Text(
                    text = if (isEn) "Step ${step + 1} of 4 · Setup Wizard" else "Шаг ${step + 1} из 4 · Мастер настройки",
                    color = theme.muted,
                    fontSize = 12.5.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { i ->
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (i == step) 24.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (i <= step) theme.accent else theme.border)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    if (targetState > initialState) {
                        (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
                    } else {
                        (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
                    }
                },
                label = "onb"
            ) { s ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (s) {
                        0 -> {
                            // Step 1: Role detection & selection
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (filesExist) Color(0xFF2E7D32).copy(alpha = 0.14f) else theme.accentSoft,
                                border = BorderStroke(1.dp, if (filesExist) Color(0xFF2E7D32).copy(alpha = 0.45f) else theme.accent)
                            ) {
                                Text(
                                    text = if (filesExist) {
                                        if (isEn) "Farm files detected on this device (/sdcard/farmvers). Recommended: Farm Device."
                                        else "На устройстве найдены файлы фермы (/sdcard/farmvers). Рекомендуется выбрать: Ферма."
                                    } else {
                                        if (isEn) "No farm files found on this device. Recommended: Admin Device (no root needed)."
                                        else "Файлы фермы не обнаружены. Рекомендуется выбрать: Администрирующее устройство (без root)."
                                    },
                                    color = theme.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }

                            Text(
                                text = if (isEn) "Choose Device Type" else "Выберите тип устройства",
                                color = theme.text,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold
                            )

                            @Composable
                            fun roleCard(
                                role: DeviceRole,
                                title: String,
                                subtitle: String,
                                badge: String?,
                                emoji: String
                            ) {
                                val selected = chosenRole == role
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            chosenRole = role
                                            vm.haptics.play(HapticPattern.SELECT)
                                        },
                                    shape = RoundedCornerShape(22.dp),
                                    color = if (selected) theme.accentSoft else theme.surface,
                                    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) theme.accent else theme.border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(18.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Text(emoji, fontSize = 32.sp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(title, color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                                if (badge != null) {
                                                    Surface(shape = RoundedCornerShape(8.dp), color = theme.accent) {
                                                        Text(
                                                            text = badge,
                                                            color = theme.onAccent,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Text(subtitle, color = theme.muted, fontSize = 12.5.sp, lineHeight = 16.sp)
                                        }
                                    }
                                }
                            }

                            if (filesExist) {
                                roleCard(
                                    DeviceRole.FARM,
                                    if (isEn) "Farm Device" else "Ферма",
                                    if (isEn) "Runs macros, Termux script & hosts Bluetooth/Wi-Fi control." else "Управляет макросами, скриптом Termux и принимает подключения по BT/Wi-Fi.",
                                    if (isEn) "Recommended" else "Рекомендуется",
                                    "🌾"
                                )
                                roleCard(
                                    DeviceRole.ADMIN,
                                    if (isEn) "Admin Device" else "Администрирующее устройство",
                                    if (isEn) "Alternative: remote control without root." else "Альтернатива: удалённое управление фермой (без рут-прав).",
                                    null,
                                    "🎛"
                                )
                            } else {
                                roleCard(
                                    DeviceRole.ADMIN,
                                    if (isEn) "Admin Device" else "Администрирующее устройство",
                                    if (isEn) "Controls the farm remotely via Bluetooth or Wi-Fi. No root required." else "Удалённо управляет фермой по Bluetooth или Wi-Fi. Работает без рут-прав.",
                                    if (isEn) "Recommended" else "Рекомендуется",
                                    "🎛"
                                )
                                roleCard(
                                    DeviceRole.FARM,
                                    if (isEn) "Farm Device" else "Ферма",
                                    if (isEn) "(App will automatically install required farm files & script)" else "(приложение само установит нужные файлы и скрипт V3.03.100)",
                                    null,
                                    "🌾"
                                )
                            }
                        }

                        1 -> {
                            // Step 2: System, Root & Script Check
                            Text(
                                text = if (isEn) "System & Environment Check" else "Проверка системы и окружения",
                                color = theme.text,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            val rom = vm.romProfile
                            DcsCard(theme = theme) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${rom.manufacturer} ${rom.model}", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text("Android ${rom.androidVersion} (API ${rom.sdkInt}) · ${rom.family}", color = theme.accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    HorizontalDivider(color = theme.border, modifier = Modifier.padding(vertical = 4.dp))
                                    val tips = if (isEn) rom.tipsEn else rom.tipsRu
                                    tips.forEach { tip ->
                                        Text("• $tip", color = theme.muted, fontSize = 12.sp, lineHeight = 16.sp)
                                    }
                                }
                            }

                            OsBrainSelectorCard(
                                vm = vm,
                                theme = theme,
                                settings = settings,
                                isEn = isEn,
                                isFarm = chosenRole == DeviceRole.FARM,
                                reinstallOnSelect = chosenRole == DeviceRole.FARM && snapshot.scriptInstalled
                            )

                            if (chosenRole == DeviceRole.FARM) {
                                DcsCard(theme = theme) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        val (rOk, rMgr) = rootCheck ?: (false to (if (isEn) "Checking..." else "Проверка..."))
                                        Text(
                                            text = if (isEn) "Root & Termux Script" else "Root-права и скрипт фермы",
                                            color = theme.text,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                        Text(
                                            text = if (rOk) "✅ Root: $rMgr" else "⚠️ Root: $rMgr",
                                            color = if (rOk) Color(0xFF2E7D32) else Color(0xFFEF6C00),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp
                                        )
                                        Text(
                                            text = if (snapshot.scriptInstalled) "✅ Скрипт V3.03.100 готов" else "📦 Скрипт будет установлен из APK",
                                            color = theme.text,
                                            fontSize = 13.sp
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { vm.checkRootForSetup() },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(if (isEn) "Re-check Root" else "Проверить Root", fontSize = 12.sp)
                                            }
                                            Button(
                                                onClick = { vm.installScriptFromSetup(andStart = false) },
                                                colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = theme.onAccent),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(if (isEn) "Install Script" else "Установить скрипт", fontSize = 12.sp)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { vm.checkAndInstallDepsFromSetup() },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(if (isEn) "Check & Install Termux Deps + Selftest" else "Проверить/доустановить зависимости + тест")
                                        }
                                        if (depLog.isNotBlank()) {
                                            Surface(shape = RoundedCornerShape(12.dp), color = theme.surface2) {
                                                Text(
                                                    text = depLog,
                                                    color = theme.text,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                DcsCard(theme = theme) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = if (isEn) "✅ Root-free Admin Mode" else "✅ Режим администратора без Root",
                                            color = Color(0xFF2E7D32),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                        Text(
                                            text = if (isEn) "Admin mode does not require superuser privileges and works on stock ColorOS, OriginOS, XOS, HiOS, and AOSP."
                                            else "Управляющее устройство работает без root-прав на стоковых ColorOS, OriginOS, XOS, HiOS и AOSP.",
                                            color = theme.muted,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }
                            }
                        }

                        2 -> {
                            // Step 3: Expandable Permissions Checklist
                            Text(
                                text = if (isEn) "Required Permissions" else "Разрешения приложения",
                                color = theme.text,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            PermissionsChecklistBlock(
                                permissions = permissions,
                                theme = theme,
                                isEn = isEn,
                                initiallyExpanded = true,
                                onGrantViaRoot = if (chosenRole == DeviceRole.FARM) ({ vm.grantAllPermissionsViaRoot() }) else null,
                                onRefresh = { vm.refreshLocalPermissionsAndChannels() }
                            )
                        }

                        3 -> {
                            // Step 4: Transport (BT / Wi-Fi) & Password
                            Text(
                                text = if (isEn) "Connection & Security Password" else "Подключение и пароль защиты",
                                color = theme.text,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            DcsCard(theme = theme) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = if (isEn) "Preferred Transport" else "Канал связи",
                                        color = theme.text,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TransportType.entries.forEach { tr ->
                                            val sel = chosenTransport == tr
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        chosenTransport = tr
                                                        vm.haptics.play(HapticPattern.SELECT)
                                                    },
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (sel) theme.accentSoft else theme.surface2,
                                                border = BorderStroke(1.5.dp, if (sel) theme.accent else theme.border)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Text(if (tr == TransportType.BLUETOOTH) "📶 Bluetooth" else "📡 Wi-Fi (LAN)", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                                    Text(
                                                        text = if (tr == TransportType.BLUETOOTH) (if (isEn) "Works without Wi-Fi/CGNAT" else "Без роутера и серого IP")
                                                        else (if (isEn) "Local network TCP" else "Локальная сеть Wi-Fi"),
                                                        color = theme.muted,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (chosenRole == DeviceRole.FARM) {
                                        val localIp = remember { FarmServerManager.getLocalIpAddress() }
                                        Surface(shape = RoundedCornerShape(12.dp), color = theme.surface2) {
                                            Text(
                                                text = if (isEn) {
                                                    "Farm listens on BOTH Bluetooth and Wi-Fi simultaneously (${if (localIp.isNotEmpty()) "$localIp:30310" else "port 30310"})."
                                                } else {
                                                    "Ферма одновременно слушает и Bluetooth, и Wi-Fi (${if (localIp.isNotEmpty()) "$localIp:30310" else "порт 30310"})."
                                                },
                                                color = theme.muted,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    } else {
                                        if (chosenTransport == TransportType.BLUETOOTH) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = if (isEn) "Select Paired Farm Device" else "Выберите сопряжённую ферму",
                                                    color = theme.text,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp
                                                )
                                                TextButton(onClick = { vm.refreshPairedBtDevices() }) {
                                                    Text(if (isEn) "Refresh" else "Обновить", color = theme.accent)
                                                }
                                            }
                                            if (pairedBt.isEmpty()) {
                                                Text(
                                                    text = if (isEn) "No paired BT devices found. Pair phones in Android Bluetooth settings first."
                                                    else "Сопряжённые устройства не найдены. Сопрягите телефоны в настройках Bluetooth.",
                                                    color = theme.muted,
                                                    fontSize = 12.sp
                                                )
                                            } else {
                                                pairedBt.forEach { dev ->
                                                    val sel = btAddr == dev.address
                                                    Surface(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                btAddr = dev.address
                                                                btName = dev.name
                                                                vm.haptics.play(HapticPattern.SELECT)
                                                            },
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = if (sel) theme.accentSoft else theme.surface2,
                                                        border = BorderStroke(1.dp, if (sel) theme.accent else theme.border)
                                                    ) {
                                                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                                            Text(dev.name, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                            Text(dev.address, color = theme.muted, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp)
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = { vm.scanWifiFarms() },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(if (isEn) "Scan Wi-Fi LAN for Farm" else "Найти ферму в Wi-Fi сети")
                                            }
                                            discoveredWifi.forEach { host ->
                                                Surface(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            wifiHost = host.ip
                                                            wifiPort = host.port.toString()
                                                            vm.haptics.play(HapticPattern.SELECT)
                                                        },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = theme.accentSoft,
                                                    border = BorderStroke(1.dp, theme.accent)
                                                ) {
                                                    Text(
                                                        text = "${host.name} · ${host.ip}:${host.port}",
                                                        color = theme.text,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        modifier = Modifier.padding(10.dp)
                                                    )
                                                }
                                            }
                                            DcsTextField(
                                                value = wifiHost,
                                                onValueChange = { wifiHost = it },
                                                label = if (isEn) "Farm IP (e.g. 192.168.1.50)" else "IP фермы (напр. 192.168.1.50)",
                                                placeholder = "192.168.1.50",
                                                theme = theme,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            DcsTextField(
                                                value = wifiPort,
                                                onValueChange = { wifiPort = it.filter { c -> c.isDigit() } },
                                                label = if (isEn) "Port" else "Порт",
                                                placeholder = "30310",
                                                theme = theme,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    DcsTextField(
                                        value = password,
                                        onValueChange = { password = it },
                                        label = if (chosenRole == DeviceRole.FARM) {
                                            if (isEn) "Connection password" else "Пароль подключения"
                                        } else {
                                            if (isEn) "Farm password" else "Пароль фермы"
                                        },
                                        placeholder = "••••",
                                        theme = theme,
                                        visualTransformation = PasswordVisualTransformation(),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            if (step > 0) {
                OutlinedButton(
                    onClick = {
                        step--
                        vm.haptics.play(HapticPattern.TAP)
                    },
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 54.dp)
                ) {
                    Text(if (isEn) "Back" else "Назад", color = theme.text, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            Button(
                onClick = {
                    if (step < 3) {
                        step++
                        vm.haptics.play(HapticPattern.TAP)
                    } else {
                        if (password.isBlank() && !settings.hasPassword) {
                            vm.showLocalPopup(
                                Severity.MEDIUM,
                                "PASS",
                                if (isEn) "Password required" else "Укажите пароль",
                                if (isEn) "Enter a password to protect farm link" else "Задайте пароль для защиты подключения"
                            )
                            vm.haptics.play(HapticPattern.ERROR)
                        } else {
                            if (chosenRole == DeviceRole.FARM && !snapshot.scriptInstalled) {
                                vm.installScriptFromSetup(andStart = true)
                            }
                            vm.finishOnboarding(
                                role = chosenRole,
                                transport = chosenTransport,
                                rawPassword = password,
                                wifiHost = wifiHost,
                                wifiPort = wifiPort.toIntOrNull() ?: 30310,
                                btAddress = btAddr,
                                btName = btName
                            )
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = theme.onAccent),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                modifier = Modifier.weight(1.4f).heightIn(min = 54.dp)
            ) {
                Text(
                    text = if (step < 3) (if (isEn) "Next" else "Далее")
                    else (if (isEn) "Finish Setup" else "Завершить настройку"),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun OsBrainSelectorCard(
    vm: FarmViewModel,
    theme: DcsThemeSpec,
    settings: UiSettingsState,
    isEn: Boolean,
    isFarm: Boolean,
    reinstallOnSelect: Boolean = true
) {
    val autoRecommended = remember { RomOptimizer.recommendedOsBrain() }
    val activeBrain = settings.effectiveOsBrain
    val autoLabel = if (autoRecommended == OsBrainMode.COLOROS) "ColorOS / Oplus" else "AOSP / Stock"

    DcsCard(theme = theme) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorOsIconBadge(CosIcon.SHIELD, size = 22.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isEn) "OS Engine Brain Mode" else "Режим движка и логики ОС",
                        color = theme.text,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = if (isEn) {
                            "Auto-detected: $autoLabel · Active: ${if (activeBrain == OsBrainMode.COLOROS) "ColorOS" else "AOSP (NABL4)"}"
                        } else {
                            "Автоопределено: $autoLabel · Активно: ${if (activeBrain == OsBrainMode.COLOROS) "ColorOS" else "AOSP (NABL4)"}"
                        },
                        color = theme.accent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                val options = listOf(
                    OsBrainMode.AUTO to (if (isEn) "Auto" else "Авто"),
                    OsBrainMode.AOSP to "AOSP (NABL4)",
                    OsBrainMode.COLOROS to "ColorOS"
                )
                options.forEach { (mode, label) ->
                    DcsGlowChip(
                        text = label,
                        selected = settings.osBrainMode == mode,
                        theme = theme,
                        onClick = { vm.setOsBrainMode(mode, reinstallScript = reinstallOnSelect) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Surface(shape = RoundedCornerShape(12.dp), color = theme.surface2, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (activeBrain == OsBrainMode.COLOROS) {
                        if (isEn) {
                            "ColorOS brain: ColorOS 16 / KernelSU Next Termux bootstrap, DirectBoot/service.d armor, dynamic Happ VPN, curl/watchdog timeouts + V2.9.3.26 reports."
                        } else if (isFarm) {
                            "Мозг ColorOS: адаптация под ColorOS 16 / KernelSU Next (Termux, service.d, автопоиск Happ VPN, таймауты watchdog) + полные отчёты V2.9.3.26."
                        } else {
                            "Режим ColorOS выбран. Скрипт настраивается на стороне устройства-фермы."
                        }
                    } else {
                        if (isEn) {
                            "AOSP brain: original NABL4 engine & system logic for AOSP / RisingOS / LineageOS + UI speed & V2.9.3.26 system reports."
                        } else if (isFarm) {
                            "Мозг AOSP: оригинальный движок и системная логика 4-й сборки (NABL4) для AOSP / RisingOS / LineageOS + исправления UI и полных отчётов."
                        } else {
                            "Режим AOSP (NABL4) выбран. Скрипт настраивается на стороне устройства-фермы."
                        }
                    },
                    color = theme.muted,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

