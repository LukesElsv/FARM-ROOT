package com.lks.farmroot.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    var subTab by remember { mutableIntStateOf(0) } // 0=Events, 1=Macro, 2=Crashes, 3=Diag, 4=ErrorHelp, 5=ALOGS
    val sdf = remember { SimpleDateFormat("HH:mm:ss dd.MM", Locale.getDefault()) }

    LaunchedEffect(alogsEnabled) {
        if (!alogsEnabled && subTab == 5) {
            subTab = 0
        }
    }

    val tabs = remember(isEn, alogsEnabled) {
        buildList {
            if (isEn) {
                add("Events" to CosIcon.LOGS)
                add("Macro" to CosIcon.TERMINAL)
                add("Crashes" to CosIcon.SHIELD)
                add("Diag" to CosIcon.DIAGNOSTICS)
                add("Errors" to CosIcon.NOTIFICATIONS)
            } else {
                add("События" to CosIcon.LOGS)
                add("Макрос" to CosIcon.TERMINAL)
                add("Краши" to CosIcon.SHIELD)
                add("Диагн." to CosIcon.DIAGNOSTICS)
                add("Ошибки" to CosIcon.NOTIFICATIONS)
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
                    item(key = "mac_log") {
                        DcsCard(theme = theme) {
                            Text(
                                text = snapshot.macroLogTail.ifBlank { if (isEn) "Macro log is empty." else "Лог макроса пуст." },
                                color = theme.text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                2 -> {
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
                    item(key = "cr_body") {
                        DcsCard(theme = theme) {
                            Text(
                                text = snapshot.crashLogTail.ifBlank { if (isEn) "No crashes recorded." else "Сбоев не зафиксировано." },
                                color = theme.text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                    item(key = "vb_hdr") {
                        Text(if (isEn) "Verbose Tail" else "Последние строки verbose.log", color = theme.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    item(key = "vb_body") {
                        DcsCard(theme = theme) {
                            Text(
                                text = snapshot.verboseLogTail.ifBlank { "—" },
                                color = theme.muted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                3 -> {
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

                4 -> {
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

                5 -> {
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
                    item(key = "alogs_body") {
                        val combinedAlogs = alogsText.ifBlank { snapshot.alogsTail }
                        DcsCard(theme = theme) {
                            Text(
                                text = combinedAlogs.ifBlank {
                                    if (isEn) "Forced ALOGS active. Waiting for App / UI / Power / Net / Focus / Macro / TG-XML / User-Ext logs..."
                                    else "ALOGS активен. Ожидание логов UI / экрана / сети / макросов / XML Telegram и внешних действий..."
                                },
                                color = theme.text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

