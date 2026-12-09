package com.lks.farmroot.ui

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lks.farmroot.core.*
import com.lks.farmroot.service.LinkStatus
import com.lks.farmroot.theme.DcsThemeSpec
import org.json.JSONObject

@Composable
fun DashboardScreen(
    vm: FarmViewModel,
    theme: DcsThemeSpec,
    settings: UiSettingsState,
    snapshot: FarmSnapshot,
    linkStatus: LinkStatus,
    onOpenTab: (AppTab) -> Unit
) {
    val isEn = settings.language == AppLanguage.EN
    val isFarm = settings.role == DeviceRole.FARM
    val context = LocalContext.current
    val alogsEnabled by vm.alogsEnabled.collectAsState()
    var showEmergencyConfirm by remember { mutableStateOf(false) }
    var rebootsExpanded by remember { mutableStateOf(false) }
    var pendingRebootAction by remember { mutableStateOf<String?>(null) }

    val permissions by vm.permissions.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hero") {
            val heroTitle = when {
                !isFarm && !linkStatus.connected -> if (isEn) "Disconnected" else "Нет связи"
                snapshot.safeMode -> if (isEn) "Safe Mode" else "Безопасный режим"
                snapshot.paused -> if (isEn) "Paused" else "Остановлена"
                snapshot.scriptRunning -> if (isEn) "Working" else "Работает"
                else -> if (isEn) "Script Idle" else "Скрипт не запущен"
            }
            val heroSub = when {
                !isFarm && !linkStatus.connected ->
                    if (isEn) "Waiting for ${settings.transport.id} connection to Farm" else "Подключение к ферме (${settings.transport.id})..."
                snapshot.quietMode.activeNow ->
                    if (isEn) "Quiet Mode active (${snapshot.quietMode.startHhMm}–${snapshot.quietMode.endHhMm})"
                    else "Беззвучный режим активен (${snapshot.quietMode.startHhMm}–${snapshot.quietMode.endHhMm})"
                else ->
                    "${snapshot.version} · ${if (snapshot.bots.isEmpty()) "0" else snapshot.bots.count { it.enabled }}/${snapshot.bots.size} " +
                        (if (isEn) "bots enabled" else "ботов активно")
            }
            val badges = buildList {
                add((if (isFarm) "FARM" else "ADMIN") to theme.accent)
                add((if (settings.transport == TransportType.BLUETOOTH) "BT" else "WI-FI") to Color(0xFF1976D2))
                if (isFarm) {
                    add((if (snapshot.rootAvailable) "ROOT" else "NO ROOT") to if (snapshot.rootAvailable) Color(0xFF2E7D32) else Color(0xFFEF6C00))
                } else {
                    add("NO ROOT" to Color(0xFF2E7D32))
                }
                if (snapshot.quietMode.activeNow) {
                    add((if (isEn) "QUIET" else "ТИХИЙ") to Color(0xFF7B1FA2))
                }
                if (alogsEnabled) {
                    add("ALOGS" to Color(0xFF00897B))
                }
            }

            SukiHeroCard(
                theme = theme,
                title = heroTitle,
                subtitle = heroSub,
                badges = badges,
                isAlert = snapshot.safeMode,
                onClick = { vm.registerHeroTap() }
            )
        }

        // Two SukiSU-style metric cards
        item(key = "metrics_row1") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            DcsCard(
                theme = theme,
                modifier = Modifier
                    .weight(1f)
                    .dcsSlideClickable { onOpenTab(AppTab.BOTS) }
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "${snapshot.bots.count { it.enabled }} / ${snapshot.bots.size}",
                        color = theme.text,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isEn) "Active Bots" else "Активных ботов",
                        color = theme.muted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            DcsCard(theme = theme, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val batText = if (snapshot.batteryPercent >= 0) {
                        "${snapshot.batteryPercent}%${if (snapshot.charging) " ⚡" else ""}"
                    } else "—"
                    Text(
                        text = batText,
                        color = if (snapshot.batteryPercent in 1..15 && !snapshot.charging) Color(0xFFD32F2F) else theme.text,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(4.dp))
                    val batSub = when {
                        snapshot.charging && snapshot.batteryPercent >= 100 ->
                            if (isEn) "Charged · unplug cable" else "Заряжена · снимите кабель"
                        snapshot.charging && snapshot.chargeTimeRemainingSec > 0L -> {
                            val hTxt = FarmScheduleFormat.formatIntervalHuman(snapshot.chargeTimeRemainingSec.coerceAtLeast(60L), isEn)
                            if (isEn) "Full in ~$hTxt" else "Зарядка ~$hTxt"
                        }
                        snapshot.charging ->
                            if (isEn) "Charging..." else "Идёт зарядка..."
                        snapshot.batteryPercent in 1..20 ->
                            if (isEn) "Low battery!" else "Разряжается!"
                        else ->
                            if (isEn) "Farm Battery" else "Заряд фермы"
                    }
                    Text(
                        text = batSub,
                        color = if (!snapshot.charging && snapshot.batteryPercent in 1..20) Color(0xFFD32F2F) else theme.muted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        }

        // Second metric row: Happ VPN / TG + Farm Ping ("Отклик от фермы")
        item(key = "metrics_row2") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            DcsCard(theme = theme, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = if (snapshot.vpnActive) "VPN ON" else "VPN OFF",
                        color = if (snapshot.vpnActive) Color(0xFF2E7D32) else Color(0xFFEF6C00),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Happ VPN · ${if (snapshot.tgBotEnabled) "TG ON" else "TG OFF"}",
                        color = theme.muted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            DcsCard(theme = theme, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    val pingStr = when {
                        isFarm -> if (snapshot.scriptRunning) (if (isEn) "Local OK" else "Локально") else (if (isEn) "Idle" else "Ожидание")
                        linkStatus.connected && linkStatus.lastPingMs > 0 -> "${linkStatus.lastPingMs} ms"
                        linkStatus.connected -> "OK"
                        else -> "—"
                    }
                    Text(
                        text = pingStr,
                        color = if (isFarm || linkStatus.connected) theme.accent else theme.muted,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (isEn) "Farm Ping · Adm: ${snapshot.connectedAdmins.size}" else "Отклик от фермы · Адм: ${snapshot.connectedAdmins.size}",
                        color = theme.muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        }

        val appBatMissing = permissions.any { it.key == "battery" && !it.granted }
        val termuxBatMissing = isFarm && permissions.any { it.key == "battery_termux" && !it.granted }
        if (appBatMissing || termuxBatMissing) {
            item(key = "battery_warn") {
            DcsCard(theme = theme, useSurface2 = true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isEn) "⚠️ Battery optimization enabled" else "⚠️ Ограничение батареи активно",
                        color = Color(0xFFEF6C00),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = if (isEn) {
                            "Disable battery optimization so background service & timers do not sleep."
                        } else {
                            "Отключите оптимизацию батареи, чтобы фоновая служба и таймеры не засыпали."
                        },
                        color = theme.muted,
                        fontSize = 11.5.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (appBatMissing) {
                            DcsGlowButton(
                                text = "FARM-ROOT",
                                theme = theme,
                                primary = true,
                                onClick = { PermissionHelper.openIgnoreBatteryOptimization(context) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (termuxBatMissing) {
                            DcsGlowButton(
                                text = "Termux",
                                theme = theme,
                                primary = false,
                                onClick = { PermissionHelper.openTermuxBatterySettings(context) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            }
        }

        // Script not running / missing quick helper on Farm
        if (isFarm && (!snapshot.scriptInstalled || !snapshot.scriptRunning)) {
            item(key = "script_helper") {
            DcsCard(theme = theme, useSurface2 = true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (!snapshot.scriptInstalled) {
                                if (isEn) "Farm script not installed" else "Скрипт фермы не найден"
                            } else {
                                if (isEn) "Termux script is stopped" else "Скрипт фермы остановлен"
                            },
                            color = theme.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = if (isEn) "Tap to restore/launch V3.03.100" else "Нажмите для восстановления/запуска V3.03.100",
                            color = theme.muted,
                            fontSize = 11.5.sp
                        )
                    }
                    DcsGlowButton(
                        text = if (isEn) "Launch" else "Запустить",
                        theme = theme,
                        primary = true,
                        icon = CosIcon.TERMINAL,
                        onClick = {
                            if (!snapshot.scriptInstalled) vm.installScriptFromSetup(andStart = true)
                            else vm.sendAction("start_script", busyLabel = "Запуск скрипта...")
                        }
                    )
                }
            }
            }
        }

        // Central Main Menu Controls
        item(key = "main_controls") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isEn) "MAIN CONTROL" else "ГЛАВНОЕ УПРАВЛЕНИЕ",
                    color = theme.muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )

                // Start / Stop Farm
                DcsGlowButton(
                    text = if (snapshot.paused) {
                        if (isEn) "Start Farm" else "Запустить ферму"
                    } else {
                        if (isEn) "Stop Farm" else "Остановить ферму"
                    },
                    theme = theme,
                    primary = true,
                    accentOverride = if (snapshot.paused) Color(0xFF2E7D32) else null,
                    icon = if (snapshot.paused) CosIcon.PLAY else CosIcon.PAUSE,
                    onClick = {
                        vm.haptics.play(HapticPattern.DEEP)
                        vm.sendAction(if (snapshot.paused) "resume" else "pause")
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                )

                // Full cycle + Emergency stop
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    DcsGlowButton(
                        text = if (isEn) "Full Cycle" else "Полный цикл",
                        theme = theme,
                        primary = false,
                        icon = CosIcon.ROCKET,
                        onClick = {
                            vm.haptics.play(HapticPattern.TAP)
                            vm.sendAction("run_full")
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    )
                    DcsGlowButton(
                        text = if (isEn) "E-Stop" else "Экстр. стоп",
                        theme = theme,
                        primary = true,
                        accentOverride = Color(0xFFD32F2F),
                        icon = CosIcon.EMERGENCY_STOP,
                        onClick = {
                            vm.haptics.play(HapticPattern.ERROR)
                            showEmergencyConfirm = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    )
                }

                // Reset all + Diagnostics
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    DcsGlowButton(
                        text = if (isEn) "Reset Timers" else "Сброс таймеров",
                        theme = theme,
                        primary = false,
                        icon = CosIcon.TIMER_RESET,
                        onClick = {
                            vm.haptics.play(HapticPattern.TAP)
                            vm.sendAction("reset_all")
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    )
                    DcsGlowButton(
                        text = if (isEn) "Diagnostics" else "Диагностика",
                        theme = theme,
                        primary = false,
                        icon = CosIcon.DIAGNOSTICS,
                        onClick = {
                            vm.haptics.play(HapticPattern.TAP)
                            vm.sendAction("diag")
                            onOpenTab(AppTab.LOGS)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    )
                }

                // Manual Happ VPN Reconnect button (both Farm & Admin)
                DcsGlowButton(
                    text = if (isEn) "Reconnect Happ VPN" else "Переподключить Happ VPN",
                    theme = theme,
                    primary = false,
                    icon = CosIcon.VPN,
                    onClick = {
                        vm.haptics.play(HapticPattern.TAP)
                        vm.sendAction("reconnect_vpn", busyLabel = if (isEn) "Reconnecting Happ VPN..." else "Переподключение Happ VPN...")
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                )
            }
        }
        }

        // Quiet Mode Quick Card (from Main Menu)
        item(key = "quiet_mode") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorOsIconBadge(CosIcon.QUIET, size = 24.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        val qStatus = when {
                            snapshot.quietMode.activeNow -> if (isEn) " · Active now" else " · Активен сейчас"
                            snapshot.quietMode.enabled -> if (isEn) " · Scheduled" else " · По расписанию"
                            else -> ""
                        }
                        Text(
                            text = (if (isEn) "Quiet Mode" else "Беззвучный режим") + qStatus,
                            color = theme.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = if (isEn) "Farm runs normally; Telegram & system notifications paused. Popups & logs stay active."
                            else "Ферма работает штатно; уведомления в Telegram и систему не отправляются (только попапы и логи).",
                            color = theme.muted,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        )
                    }
                    DcsSwitch(
                        checked = snapshot.quietMode.enabled,
                        onCheckedChange = { en ->
                            vm.haptics.play(HapticPattern.TOGGLE)
                            vm.sendAction(
                                "set_quiet",
                                JSONObject()
                                    .put("enabled", en)
                                    .put("start", snapshot.quietMode.startHhMm)
                                    .put("end", snapshot.quietMode.endHhMm)
                            )
                        },
                        theme = theme
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    fun pickTime(initial: String, onPicked: (String) -> Unit) {
                        val parts = initial.split(":")
                        val h = parts.getOrNull(0)?.toIntOrNull() ?: 23
                        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
                        TimePickerDialog(context, { _, hh, mm ->
                            onPicked("%02d:%02d".format(hh, mm))
                        }, h, m, true).show()
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .dcsTileTouchGlow(12.dp, triggerOnSlide = false) {
                                pickTime(snapshot.quietMode.startHhMm) { newStart ->
                                    vm.sendAction(
                                        "set_quiet",
                                        JSONObject()
                                            .put("enabled", snapshot.quietMode.enabled)
                                            .put("start", newStart)
                                            .put("end", snapshot.quietMode.endHhMm)
                                    )
                                }
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = theme.surface2,
                        border = BorderStroke(1.dp, theme.border)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(if (isEn) "Starts at" else "Включение", color = theme.muted, fontSize = 11.sp)
                            Text(snapshot.quietMode.startHhMm, color = theme.accent, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .dcsTileTouchGlow(12.dp, triggerOnSlide = false) {
                                pickTime(snapshot.quietMode.endHhMm) { newEnd ->
                                    vm.sendAction(
                                        "set_quiet",
                                        JSONObject()
                                            .put("enabled", snapshot.quietMode.enabled)
                                            .put("start", snapshot.quietMode.startHhMm)
                                            .put("end", newEnd)
                                    )
                                }
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = theme.surface2,
                        border = BorderStroke(1.dp, theme.border)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(if (isEn) "Ends at" else "Отключение", color = theme.muted, fontSize = 11.sp)
                            Text(snapshot.quietMode.endHhMm, color = theme.accent, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
        }

        // Selective run chips
        if (snapshot.bots.isNotEmpty()) {
            item(key = "selective_run") {
            DcsCard(theme = theme) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isEn) "SELECTIVE RUN" else "ВЫБОРОЧНЫЙ ЗАПУСК",
                        color = theme.muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        snapshot.bots.forEach { bot ->
                            DcsGlowChip(
                                text = "${bot.icon} ${bot.name}",
                                selected = bot.enabled,
                                theme = theme,
                                onClick = {
                                    vm.haptics.play(HapticPattern.TAP)
                                    vm.sendAction("run_single", JSONObject().put("botId", bot.id))
                                }
                            )
                        }
                    }
                }
            }
            }
        }

        // Reboot options card
        item(key = "reboots") {
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .dcsTileTouchGlow(12.dp) {
                            vm.haptics.play(HapticPattern.TAP)
                            rebootsExpanded = !rebootsExpanded
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ColorOsIconBadge(CosIcon.REBOOT_SOFT, size = 26.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isEn) "Reboot Options" else "Варианты перезагрузок",
                            color = theme.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = if (isEn) "Use if a bug or glitch occurs" else "Нужно в том случае, если произошёл какой-то баг",
                            color = theme.muted,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        )
                    }
                    ColorOsIconBadge(if (rebootsExpanded) CosIcon.ARROW_UP else CosIcon.ARROW_DOWN, size = 22.dp)
                }

                AnimatedVisibility(visible = rebootsExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        data class RebootOptionUi(
                            val action: String,
                            val icon: CosIcon,
                            val title: String,
                            val subtitle: String,
                            val accent: Color
                        )
                        val options = listOf(
                            RebootOptionUi(
                                action = "reboot_ui",
                                icon = CosIcon.REBOOT_UI,
                                title = if (isEn) "UI Restart" else "Перезагрузка UI",
                                subtitle = if (isEn) "Restarts app in 2s · engine stays on" else "Перезагрузка приложения · движок работает",
                                accent = Color(0xFF34A8FF)
                            ),
                            RebootOptionUi(
                                action = "reboot_soft",
                                icon = CosIcon.REBOOT_SOFT,
                                title = if (isEn) "Full Soft Reboot" else "Полная мягкая перезагрузка",
                                subtitle = if (isEn) "Restarts app & engine · 2s pause" else "Перезапускает приложение и движок · 2с",
                                accent = Color(0xFFFF9F2E)
                            ),
                            RebootOptionUi(
                                action = "reboot_hard",
                                icon = CosIcon.REBOOT_HARD,
                                title = if (isEn) "Hard Reboot" else "Жёсткая перезагрузка",
                                subtitle = if (isEn) "Full phone reboot · auto-boot if enabled" else "Полная перезагрузка телефона",
                                accent = Color(0xFFFF4D5A)
                            )
                        )
                        options.forEach { opt ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .dcsTileTouchGlow(12.dp, triggerOnSlide = false) {
                                        vm.haptics.play(HapticPattern.TAP)
                                        pendingRebootAction = opt.action
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = theme.surface2,
                                border = BorderStroke(1.dp, opt.accent.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ColorOsIconBadge(opt.icon, size = 24.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(opt.title, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                        Text(opt.subtitle, color = theme.muted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        @Composable
        fun infoRow(k: String, v: String) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(k, color = theme.muted, fontSize = 12.5.sp, modifier = Modifier.widthIn(min = 104.dp))
                Text(
                    text = v,
                    color = theme.text,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Card 1: Farm Info (always shown)
        item(key = "farm_info") {
        val farmRomDisplay = snapshot.farmRomFull
            .ifBlank { snapshot.farmDeviceInfo.romLine }
            .ifBlank { if (isFarm) vm.romProfile.fullRomLine else "—" }

        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isEn) "FARM DEVICE" else "ИНФОРМАЦИЯ: ФЕРМА",
                    color = theme.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp
                )
                infoRow(if (isEn) "Script Engine" else "Скрипт фермы", "${snapshot.version} (${if (snapshot.scriptRunning) "ON" else "OFF"})")
                infoRow(
                    if (isEn) "Link Transport" else "Канал связи",
                    if (linkStatus.connected) "${linkStatus.transportLabel} · ${linkStatus.peerName}"
                    else "${settings.transport.id.uppercase()} · ${if (isFarm && snapshot.serverIp.isNotEmpty()) "${snapshot.serverIp}:${snapshot.serverPort}" else (if (isEn) "Waiting" else "Ожидание")}"
                )
                infoRow(
                    if (isEn) "Telegram Bot" else "Telegram-бот",
                    if (snapshot.tgBotEnabled) (if (isEn) "Enabled" else "Включён") else (if (isEn) "Disabled (App-only)" else "Отключён (только UI)")
                )
                infoRow("Happ VPN", if (snapshot.vpnActive) (if (isEn) "Active" else "Активен") else (if (isEn) "Off" else "Выкл"))
                infoRow(if (isEn) "Device & ROM" else "Прошивка", farmRomDisplay)
            }
        }
        }

        // Card 2: Admin Device Info (shown in both Farm and Admin modes)
        item(key = "admin_info") {
        val adminInfo = if (!isFarm) vm.buildLocalDevicePeerInfo(snapshot, linkStatus) else snapshot.adminPeerInfo
        DcsCard(theme = theme) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isEn) "ADMIN DEVICE" else "ИНФОРМАЦИЯ: АДМИНИСТРАТОР",
                    color = theme.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp
                )
                infoRow(
                    if (isEn) "Status" else "Статус связи",
                    if (adminInfo.connected || (!isFarm && linkStatus.connected)) (if (isEn) "Connected" else "Подключён")
                    else if (!isFarm) (if (isEn) "Local (Disconnected)" else "Не подключён к ферме")
                    else (if (isEn) "Not connected" else "Не подключён")
                )
                infoRow(
                    if (isEn) "Channel" else "Канал админа",
                    if (adminInfo.transportLabel.isNotBlank()) "${adminInfo.transportLabel}${if (adminInfo.endpoint.isNotBlank()) " · ${adminInfo.endpoint}" else ""}"
                    else settings.transport.id.uppercase()
                )
                infoRow(
                    if (isEn) "Device & ROM" else "Прошивка",
                    adminInfo.romLine.ifBlank { if (!isFarm) vm.romProfile.fullRomLine else "—" }
                )
            }
        }
        }
    }

    if (showEmergencyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmergencyConfirm = false },
            containerColor = theme.surface,
            titleContentColor = theme.text,
            textContentColor = theme.muted,
            title = { Text(if (isEn) "Emergency Stop?" else "Экстренный стоп?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    if (isEn) "Running macro will be terminated immediately and all timers will be reset."
                    else "Текущий макрос будет немедленно прерван, а все таймеры сброшены."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmergencyConfirm = false
                        vm.sendAction("emergency_stop")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White)
                ) {
                    Text(if (isEn) "Stop Now" else "Остановить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmergencyConfirm = false }) {
                    Text(if (isEn) "Cancel" else "Отмена", color = theme.text)
                }
            }
        )
    }

    pendingRebootAction?.let { act ->
        val (dlgTitle, dlgDesc, accentCol) = when (act) {
            "reboot_ui" -> Triple(
                if (isEn) "UI Restart?" else "Перезагрузка UI?",
                if (isEn) "Kills the app and launches it again in 2s. Farm engine stays running."
                else "Закрывает приложение и через 2 сек запускает снова. Движок остаётся работать.",
                Color(0xFF34A8FF)
            )
            "reboot_soft" -> Triple(
                if (isEn) "Full Soft Reboot?" else "Полная мягкая перезагрузка?",
                if (isEn) "Stops app and engine, then restarts both after 2s."
                else "Останавливает приложение и движок, через 2 сек запускает их снова.",
                Color(0xFFFF9F2E)
            )
            else -> Triple(
                if (isEn) "Hard Reboot?" else "Жёсткая перезагрузка?",
                if (isEn) "Reboots the phone. If autostart is enabled, Happ VPN, engine and app start after delay."
                else "Полная перезагрузка телефона. При включённом автозапуске после задержки включит Happ VPN, движок и приложение.",
                Color(0xFFD32F2F)
            )
        }
        AlertDialog(
            onDismissRequest = { pendingRebootAction = null },
            containerColor = theme.surface,
            titleContentColor = theme.text,
            textContentColor = theme.muted,
            title = { Text(dlgTitle, fontWeight = FontWeight.ExtraBold) },
            text = { Text(dlgDesc) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRebootAction = null
                        vm.haptics.play(if (act == "reboot_hard") HapticPattern.ERROR else HapticPattern.TAP)
                        vm.sendAction(act)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accentCol, contentColor = Color.White)
                ) {
                    Text(if (isEn) "Restart" else "Выполнить")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRebootAction = null }) {
                    Text(if (isEn) "Cancel" else "Отмена", color = theme.text)
                }
            }
        )
    }
}

