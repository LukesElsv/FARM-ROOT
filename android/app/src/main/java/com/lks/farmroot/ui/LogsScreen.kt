package com.lks.farmroot.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lks.farmroot.core.*
import com.lks.farmroot.theme.DcsThemeSpec
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    vm: FarmViewModel,
    theme: DcsThemeSpec,
    settings: UiSettingsState,
    snapshot: FarmSnapshot
) {
    val isEn = settings.language == AppLanguage.EN
    val alogsEnabled by vm.alogsEnabled.collectAsState()
    val alogsText by vm.alogsText.collectAsState()
    var subTab by remember { mutableIntStateOf(0) } // 0=Events, 1=Reports, 2=Macro, 3=Crashes, 4=Diag, 5=ErrorHelp, 6=ALOGS
    val sdf = remember { SimpleDateFormat("HH:mm:ss dd.MM", Locale.getDefault()) }

    LaunchedEffect(alogsEnabled) {
        if (!alogsEnabled && subTab == 6) {
            subTab = 0
        }
    }

    val tabs = remember(isEn, alogsEnabled) {
        buildList {
            if (isEn) {
                add("Events" to CosIcon.LOGS)
                add("Reports" to CosIcon.NOTIFICATIONS)
                add("Macro" to CosIcon.TERMINAL)
                add("Crashes" to CosIcon.SHIELD)
                add("Diag" to CosIcon.DIAGNOSTICS)
                add("Errors" to CosIcon.KEY)
            } else {
                add("События" to CosIcon.LOGS)
                add("Отчёты" to CosIcon.NOTIFICATIONS)
                add("Макрос" to CosIcon.TERMINAL)
                add("Краши" to CosIcon.SHIELD)
                add("Диагн." to CosIcon.DIAGNOSTICS)
                add("Ошибки" to CosIcon.KEY)
            }
            if (alogsEnabled) {
                add("ALOGS" to CosIcon.TERMINAL)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, (label, icon) ->
                DcsGlowChip(
                    text = label,
                    selected = subTab == idx,
                    theme = theme,
                    icon = icon,
                    enableSlideAndGlow = false,
                    onClick = {
                        subTab = idx
                        vm.haptics.play(HapticPattern.TAP)
                    }
                )
            }
        }

        val reversedEvents = remember(snapshot.events) { snapshot.events.reversed() }
        val reversedReports = remember(snapshot.statusReports, snapshot.events) {
            val saved = snapshot.statusReports
                .filter { it.body.isNotBlank() && it.body != "Статус фермы обновлён" }
                .reversed()
            if (saved.isNotEmpty()) {
                saved
            } else {
                snapshot.events
                    .filter { it.code == "REPORT" && it.message.isNotBlank() && it.message != "Статус фермы обновлён" }
                    .reversed()
                    .map { ev -> StatusReportItem(ev.id, ev.tsEpoch, ev.title, ev.message) }
            }
        }
        val liveStatusForm = remember(snapshot, isEn) {
            buildLiveStatusReportForm(snapshot, isEn)
        }
        val macroChunks = remember(snapshot.macroLogTail) {
            chunkLogLines(snapshot.macroLogTail)
        }
        val crashChunks = remember(snapshot.crashLogTail) {
            chunkLogLines(snapshot.crashLogTail)
        }
        val verboseChunks = remember(snapshot.verboseLogTail) {
            chunkLogLines(snapshot.verboseLogTail)
        }
        val combinedAlogs = alogsText.ifBlank { snapshot.alogsTail }
        val alogsChunks = remember(combinedAlogs) {
            chunkLogLines(combinedAlogs)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (subTab) {
                0 -> {
                    item(key = "ev_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isEn) "Live Event Feed" else "Журнал событий и попапов",
                                color = theme.text,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                modifier = Modifier.weight(1f)
                            )
                            DcsGlowButton(
                                text = if (isEn) "Clear" else "Очистить",
                                theme = theme,
                                primary = false,
                                icon = CosIcon.DELETE,
                                onClick = { vm.sendAction("clear_logs", JSONObject().put("which", "events")) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                    if (reversedEvents.isEmpty()) {
                        item(key = "ev_empty") {
                            DcsCard(theme = theme) {
                                Text(
                                    text = if (isEn) "No events yet." else "Событий пока нет.",
                                    color = theme.muted,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(reversedEvents, key = { "${it.id}_${it.code}" }) { ev ->
                            val col = severityColor(ev.severity)
                            Surface(
                                modifier = Modifier.dcsTileTouchGlow(16.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = col.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, col.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Surface(shape = RoundedCornerShape(8.dp), color = col) {
                                        Text(
                                            text = ev.code,
                                            color = Color.White,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                                            Text(ev.title, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                            if (ev.tsEpoch > 0L) {
                                                Text(sdf.format(Date(ev.tsEpoch * 1000L)), color = theme.muted, fontSize = 10.5.sp)
                                            }
                                        }
                                        if (ev.message.isNotBlank()) {
                                            Text(ev.message, color = theme.muted, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item(key = "rep_hdr") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isEn) "System Status Reports" else "Отчёты статуса фермы",
                                    color = theme.text,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                DcsGlowButton(
                                    text = if (isEn) "Clear" else "Очистить",
                                    theme = theme,
                                    primary = false,
                                    icon = CosIcon.DELETE,
                                    onClick = { vm.sendAction("clear_logs", JSONObject().put("which", "reports")) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                            DcsGlowButton(
                                text = if (isEn) "Send Full Report Now" else "Сформировать отчёт сейчас",
                                theme = theme,
                                primary = true,
                                icon = CosIcon.NOTIFICATIONS,
                                onClick = { vm.sendAction("send_report") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    item(key = "rep_live_preview") {
                        DcsCard(theme = theme) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isEn) "📊 Live Status Form (V2.9.3.26)" else "📊 Текущая форма отчёта (V2.9.3.26)",
                                    color = theme.accent,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp
                                )
                                HorizontalDivider(color = theme.border)
                                Text(
                                    text = liveStatusForm,
                                    color = theme.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                    if (reversedReports.isEmpty()) {
                        item(key = "rep_empty") {
                            DcsCard(theme = theme, useSurface2 = true) {
                                Text(
                                    text = if (isEn) "No saved report snapshots yet. Tap above to save and push to System Notification."
                                    else "Сохранённых плановых отчётов пока нет. Нажмите «Сформировать отчёт сейчас» для записи и отправки в систему.",
                                    color = theme.muted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(reversedReports, key = { idx, it -> "rep_${idx}_${it.id}_${it.tsEpoch}" }) { _, rep ->
                            DcsCard(theme = theme) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = rep.title.ifBlank { if (isEn) "📊 Farm Status" else "📊 Статус фермы" },
                                            color = theme.accent,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.5.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (rep.tsEpoch > 0L) {
                                            Text(
                                                text = sdf.format(Date(rep.tsEpoch * 1000L)),
                                                color = theme.muted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = theme.border)
                                    Text(
                                        text = rep.body.ifBlank { "—" },
                                        color = theme.text,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item(key = "mac_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isEn) "Macro Log & Report" else "Лог и отчёт макроса",
                                color = theme.text,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                modifier = Modifier.weight(1f)
                            )
                            DcsGlowButton(
                                text = if (isEn) "Clear" else "Очистить",
                                theme = theme,
                                primary = false,
                                icon = CosIcon.DELETE,
                                onClick = { vm.sendAction("clear_logs", JSONObject().put("which", "macro")) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                    if (snapshot.macroReport.isNotBlank()) {
                        item(key = "mac_rep") {
                            DcsCard(theme = theme) {
                                Text(
                                    text = snapshot.macroReport,
                                    color = theme.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                    if (macroChunks.isEmpty()) {
                        item(key = "mac_log_empty") {
                            DcsCard(theme = theme) {
                                Text(
                                    text = if (isEn) "Macro log is empty." else "Лог макроса пуст.",
                                    color = theme.muted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(macroChunks, key = { idx, _ -> "mac_c_$idx" }) { _, chunk ->
                            DcsCard(theme = theme) {
                                Text(
                                    text = chunk,
                                    color = theme.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }

                3 -> {
                    item(key = "cr_hdr") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (isEn) "Crash & Verbose Logs" else "Логи крашей и ядра", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            DcsGlowButton(
                                text = if (isEn) "Clear" else "Очистить",
                                theme = theme,
                                primary = false,
                                icon = CosIcon.DELETE,
                                onClick = { vm.sendAction("clear_logs", JSONObject().put("which", "crash")) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                    if (crashChunks.isEmpty()) {
                        item(key = "cr_empty") {
                            DcsCard(theme = theme) {
                                Text(
                                    text = if (isEn) "No crashes recorded." else "Сбоев не зафиксировано.",
                                    color = theme.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(crashChunks, key = { idx, _ -> "cr_c_$idx" }) { _, chunk ->
                            DcsCard(theme = theme) {
                                Text(
                                    text = chunk,
                                    color = theme.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                    item(key = "vb_hdr") {
                        Text(if (isEn) "Verbose Tail" else "Последние строки verbose.log", color = theme.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (verboseChunks.isEmpty()) {
                        item(key = "vb_empty") {
                            DcsCard(theme = theme) {
                                Text("—", color = theme.muted, fontFamily = FontFamily.Monospace, fontSize = 10.5.sp, modifier = Modifier.padding(14.dp))
                            }
                        }
                    } else {
                        itemsIndexed(verboseChunks, key = { idx, _ -> "vb_c_$idx" }) { _, chunk ->
                            DcsCard(theme = theme) {
                                Text(
                                    text = chunk,
                                    color = theme.muted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }

                4 -> {
                    item(key = "diag_btn") {
                        DcsGlowButton(
                            text = if (isEn) "Run Script Diagnostics" else "Запустить диагностику фермы",
                            theme = theme,
                            primary = true,
                            icon = CosIcon.DIAGNOSTICS,
                            onClick = { vm.sendAction("diag", busyLabel = "Запуск диагностики...") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item(key = "diag_body") {
                        DcsCard(theme = theme) {
                            Text(
                                text = snapshot.diagReport.ifBlank { if (isEn) "No diagnostics report yet." else "Отчёт диагностики пока пуст." },
                                color = theme.text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                5 -> {
                    item(key = "err_hdr") {
                        Text(
                            text = if (isEn) "Error Code Catalog (sorted by severity)" else "Справка по ошибкам (по серьёзности)",
                            color = theme.text,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                    items(ErrorCatalog.allErrors, key = { it.code }) { err ->
                        val col = severityColor(err.severity)
                        var expanded by remember(err.code) { mutableStateOf(false) }
                        DcsCard(theme = theme, modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(shape = RoundedCornerShape(8.dp), color = col) {
                                        Text(
                                            text = "${err.code} · ${if (isEn) err.severity.labelEn else err.severity.labelRu}",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.5.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = if (isEn) err.whatEn else err.whatRu,
                                        color = theme.text,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (expanded) {
                                    Spacer(Modifier.height(4.dp))
                                    Text("❓ ${if (isEn) err.whyEn else err.whyRu}", color = theme.muted, fontSize = 12.sp)
                                    Text("🛠 ${if (isEn) err.fixEn else err.fixRu}", color = theme.accent, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                6 -> {
                    item(key = "alogs_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isEn) "ALOGS · Deep System Log" else "ALOGS · Полный лог обмена",
                                color = theme.accent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            DcsGlowButton(
                                text = if (isEn) "Copy" else "Копировать",
                                theme = theme,
                                primary = true,
                                icon = CosIcon.BACKUP,
                                onClick = { vm.copyAlogs() },
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp)
                            )
                            DcsGlowButton(
                                text = if (isEn) "Clear" else "Очистить",
                                theme = theme,
                                primary = false,
                                icon = CosIcon.DELETE,
                                onClick = { vm.clearAlogs() },
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp)
                            )
                        }
                    }
                    if (alogsChunks.isEmpty()) {
                        item(key = "alogs_empty") {
                            DcsCard(theme = theme) {
                                Text(
                                    text = if (isEn) "Forced ALOGS active. Waiting for App / UI / Power / Net / Focus / Macro / TG-XML / User-Ext logs..."
                                    else "ALOGS активен. Ожидание логов UI / экрана / сети / макросов / XML Telegram и внешних действий...",
                                    color = theme.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(alogsChunks, key = { idx, _ -> "alogs_c_$idx" }) { _, chunk ->
                            DcsCard(theme = theme) {
                                Text(
                                    text = chunk,
                                    color = theme.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun chunkLogLines(raw: String, linesPerChunk: Int = 25): List<String> {
    if (raw.isBlank()) return emptyList()
    return raw.lineSequence()
        .chunked(linesPerChunk)
        .map { it.joinToString("\n") }
        .toList()
}

private fun buildLiveStatusReportForm(snapshot: FarmSnapshot, isEn: Boolean): String {
    val nowSec = System.currentTimeMillis() / 1000L
    val batText = buildString {
        if (snapshot.charging) append("⚡ ")
        if (snapshot.batteryPercent in 0..100) append("${snapshot.batteryPercent}%") else append("?")
    }
    val repStr = FarmScheduleFormat.formatIntervalHuman(snapshot.reportIntervalSec.coerceAtLeast(60L), isEn)
    val nextLeft = if (snapshot.nextReportEpoch > 0L) {
        val d = (snapshot.nextReportEpoch - nowSec).coerceAtLeast(0L)
        "%02d:%02d:%02d".format(d / 3600L, (d % 3600L) / 60L, d % 60L)
    } else "—"

    fun fmtLeft(target: Long): String {
        if (target <= 0L) return if (isEn) "Ready" else "Готов"
        val diff = target - nowSec
        if (diff <= 0L) return if (isEn) "Ready" else "Готов"
        return "%02d:%02d:%02d".format(diff / 3600L, (diff % 3600L) / 60L, diff % 60L)
    }

    return buildString {
        append(if (isEn) "📊 Status (${snapshot.version})" else "📊 Статус (${snapshot.version})")
        append("\n🔋 ").append(if (isEn) "Battery: " else "Батарея: ").append(batText)
        append("\n🔔 ").append(if (isEn) "Report: $repStr (next: $nextLeft)" else "Частота отчетов: $repStr (через $nextLeft)")
        append("\n📁 /sdcard/farmvers/database")
        append("\n\n📋 ").append(if (isEn) "Queue:" else "Очередь:")
        if (snapshot.bots.isEmpty()) {
            append(if (isEn) "\n(no bots)" else "\n(ботов нет)")
        } else {
            snapshot.bots.forEachIndexed { idx, bot ->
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
        if (snapshot.batteryPercent in 0..5) {
            append(if (isEn) "\n🚨 CRITICAL BATTERY LEVEL!" else "\n🚨 КРИТИЧЕСКИЙ УРОВЕНЬ ЗАРЯДА!")
        }
    }
}

