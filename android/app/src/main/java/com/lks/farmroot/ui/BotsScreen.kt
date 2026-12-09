package com.lks.farmroot.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.window.Dialog
import com.lks.farmroot.core.*
import com.lks.farmroot.theme.DcsThemeSpec
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun BotsScreen(
    vm: FarmViewModel,
    theme: DcsThemeSpec,
    settings: UiSettingsState,
    snapshot: FarmSnapshot
) {
    val isEn = settings.language == AppLanguage.EN
    var showAddBot by remember { mutableStateOf(false) }
    var editingBot by remember { mutableStateOf<BotInfo?>(null) }

    fun formatInterval(sec: Long): String = FarmScheduleFormat.formatIntervalHuman(sec, isEn)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColorOsIconBadge(CosIcon.BOTS, size = 24.dp)
                        Text(
                            text = if (isEn) "Bots & Queue" else "Боты и очередь",
                            color = theme.text,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = if (isEn) "Tap a bot to edit batches · xN = repeats/run · rN = runs left"
                        else "Нажмите на бота для настройки · xN = повторов/запуск · rN = осталось запусков",
                        color = theme.muted,
                        fontSize = 11.5.sp
                    )
                }
                DcsGlowButton(
                    text = if (isEn) "+ Add" else "+ Добавить",
                    theme = theme,
                    primary = true,
                    onClick = {
                        vm.haptics.play(HapticPattern.TAP)
                        showAddBot = true
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        if (snapshot.bots.isEmpty()) {
            item(key = "empty") {
                DcsCard(theme = theme) {
                    Text(
                        text = if (isEn) "No bots found yet." else "Боты пока не добавлены.",
                        color = theme.muted,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        }

        itemsIndexed(snapshot.bots, key = { _, bot -> bot.id }) { idx, bot ->
            DcsCard(theme = theme, modifier = Modifier.fillMaxWidth().clickable { editingBot = bot }) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(bot.icon, fontSize = 26.sp)
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("#${idx + 1} ${bot.name}", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (bot.enabled) Color(0xFF2E7D32).copy(alpha = 0.16f) else Color(0xFFD32F2F).copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = if (bot.enabled) "ON" else "OFF",
                                        color = if (bot.enabled) (if (theme.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)) else (if (theme.isDark) Color(0xFFEF9A9A) else Color(0xFFD32F2F)),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text("@${bot.domain}", color = theme.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                        DcsSwitch(
                            checked = bot.enabled,
                            onCheckedChange = {
                                vm.haptics.play(HapticPattern.TAP)
                                vm.sendAction("toggle_bot", JSONObject().put("botId", bot.id))
                            },
                            theme = theme
                        )
                    }

                    // Batches list
                    if (bot.batches.isEmpty()) {
                        Surface(shape = RoundedCornerShape(12.dp), color = theme.surface2, modifier = Modifier.dcsTileTouchGlow(12.dp)) {
                            Text(
                                text = if (isEn) "No active batches (one-shot completed)" else "Нет активных команд (одноразовые выполнены)",
                                color = theme.muted,
                                fontSize = 12.sp,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        bot.batches.forEach { batch ->
                            val remTag = when {
                                batch.remaining == 1 -> if (isEn) " · ⚡ 1-shot" else " · ⚡ разовая"
                                batch.remaining > 1 -> if (isEn) " · 🔄 ${batch.remaining} left" else " · 🔄 ост. ${batch.remaining}"
                                else -> ""
                            }
                            Surface(shape = RoundedCornerShape(12.dp), color = theme.surface2, modifier = Modifier.dcsTileTouchGlow(12.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${batch.id}: ${if (batch.type == "time") "🕐 ${batch.timeHhMm}" else "⏱ ${formatInterval(batch.intervalSec)}"} x${batch.xCount} → ${batch.command}$remTag",
                                        color = theme.text,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    BotBatchCountdownText(
                                        targetEpoch = batch.nextTargetEpoch,
                                        isEn = isEn,
                                        color = theme.accent
                                    )
                                }
                            }
                        }
                    }

                    // Quick actions row with glowing ColorOS 16 icon buttons (only bot avatar stays emoji!)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        DcsGlowButton(
                            text = "",
                            theme = theme,
                            primary = false,
                            icon = CosIcon.PLAY,
                            onClick = {
                                vm.haptics.play(HapticPattern.TAP)
                                vm.sendAction("run_single", JSONObject().put("botId", bot.id))
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                        )
                        if (bot.batches.size <= 1) {
                            DcsGlowButton(
                                text = "+15м",
                                theme = theme,
                                primary = false,
                                onClick = {
                                    vm.haptics.play(HapticPattern.TAP)
                                    vm.sendAction(
                                        "delay_bot",
                                        JSONObject().put("botId", bot.id).put("seconds", 900).put("mode", "add")
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                        DcsGlowButton(
                            text = "",
                            theme = theme,
                            primary = false,
                            icon = CosIcon.TIMER_RESET,
                            onClick = {
                                vm.haptics.play(HapticPattern.TAP)
                                vm.sendAction("reset_bot", JSONObject().put("botId", bot.id))
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        DcsGlowButton(
                            text = "",
                            theme = theme,
                            primary = false,
                            icon = CosIcon.ARROW_UP,
                            onClick = {
                                vm.haptics.play(HapticPattern.TAP)
                                vm.sendAction("move_queue", JSONObject().put("botId", bot.id).put("up", true))
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                        )
                        DcsGlowButton(
                            text = "",
                            theme = theme,
                            primary = false,
                            icon = CosIcon.ARROW_DOWN,
                            onClick = {
                                vm.haptics.play(HapticPattern.TAP)
                                vm.sendAction("move_queue", JSONObject().put("botId", bot.id).put("up", false))
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }

    if (showAddBot) {
        AddBotWizardDialog(
            theme = theme,
            isEn = isEn,
            onDismiss = { showAddBot = false },
            onSave = { name, icon, domain, batches ->
                val arr = JSONArray()
                batches.forEachIndexed { idx, b ->
                    arr.put(
                        JSONObject()
                            .put("id", "b${idx + 1}")
                            .put("command", b.command)
                            .put("intervalSec", b.intervalSec)
                            .put("xCount", b.xCount)
                            .put("type", b.type)
                            .put("timeHhMm", b.timeHhMm)
                            .put("remaining", b.remaining)
                    )
                }
                val first = batches.first()
                vm.sendAction(
                    "add_bot",
                    JSONObject()
                        .put("name", name)
                        .put("icon", icon)
                        .put("domain", domain)
                        .put("command", first.command)
                        .put("intervalSec", first.intervalSec)
                        .put("xCount", first.xCount)
                        .put("type", first.type)
                        .put("timeHhMm", first.timeHhMm)
                        .put("remaining", first.remaining)
                        .put("batches", arr)
                )
                showAddBot = false
            }
        )
    }

    editingBot?.let { bot ->
        val freshBot = snapshot.bots.firstOrNull { it.id == bot.id } ?: bot
        var dialogNowEpoch by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
        LaunchedEffect(freshBot.id) {
            while (true) {
                dialogNowEpoch = System.currentTimeMillis() / 1000L
                delay(1000L)
            }
        }
        EditBotDialog(
            bot = freshBot,
            theme = theme,
            isEn = isEn,
            nowEpoch = dialogNowEpoch,
            onDismiss = { editingBot = null },
            onSaveMeta = { name, icon, domain ->
                vm.sendAction(
                    "edit_bot_meta",
                    JSONObject()
                        .put("botId", freshBot.id)
                        .put("name", name)
                        .put("icon", icon)
                        .put("domain", domain)
                )
            },
            onSaveBatch = { bid, cmd, ivSec, xCnt, type, timeHhMm, rem ->
                vm.sendAction(
                    "save_batch",
                    JSONObject()
                        .put("botId", freshBot.id)
                        .put("batchId", bid.orEmpty())
                        .put("command", cmd)
                        .put("intervalSec", ivSec)
                        .put("xCount", xCnt)
                        .put("type", type)
                        .put("timeHhMm", timeHhMm)
                        .put("remaining", rem)
                )
            },
            onDeleteBatch = { bid ->
                vm.sendAction("delete_batch", JSONObject().put("botId", freshBot.id).put("batchId", bid))
            },
            onDelayBot = { sec, batchId ->
                val payload = JSONObject()
                    .put("botId", freshBot.id)
                    .put("seconds", sec)
                if (!batchId.isNullOrBlank()) {
                    payload.put("batchId", batchId)
                }
                vm.sendAction("delay_bot", payload)
            },
            onDeleteBot = {
                vm.sendAction("delete_bot", JSONObject().put("botId", freshBot.id))
                editingBot = null
            }
        )
    }
}

@Composable
private fun BotBatchCountdownText(
    targetEpoch: Long,
    isEn: Boolean,
    color: Color
) {
    var nowEpoch by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(targetEpoch) {
        while (true) {
            nowEpoch = System.currentTimeMillis() / 1000L
            delay(1000L)
        }
    }
    val text = if (targetEpoch <= 0L) {
        if (isEn) "Ready" else "Готов"
    } else {
        val diff = targetEpoch - nowEpoch
        if (diff <= 0L) {
            if (isEn) "Ready" else "Готов"
        } else {
            "%02d:%02d:%02d".format(diff / 3600L, (diff % 3600L) / 60L, diff % 60L)
        }
    }
    Text(
        text = text,
        color = color,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp
    )
}

private enum class BatchUiMode {
    INTERVAL,
    TIME,
    XTIMES
}

private data class WizardBatchDraft(
    var command: String = "/start",
    var mode: BatchUiMode = BatchUiMode.INTERVAL,
    var subType: String = "interval",
    var scheduleVal: String = "0100",
    var xCountStr: String = "1",
    var remStr: String = "0"
) {
    fun toBotBatchOrNull(id: String): BotBatch? {
        val finalType = if (mode == BatchUiMode.TIME || (mode == BatchUiMode.XTIMES && subType == "time")) "time" else "interval"
        val finalRem = if (mode == BatchUiMode.XTIMES) (remStr.toIntOrNull() ?: 1).coerceAtLeast(1) else 0
        val parsedTime = if (finalType == "time") FarmScheduleFormat.parseTimeFlexible(scheduleVal) ?: return null else ""
        val parsedSec = if (finalType == "interval") FarmScheduleFormat.parseIntervalFlexible(scheduleVal) ?: return null else 0L
        return BotBatch(
            id = id,
            intervalSec = parsedSec,
            xCount = (xCountStr.toIntOrNull() ?: 1).coerceAtLeast(1),
            command = command.trim().ifEmpty { "/start" },
            type = finalType,
            timeHhMm = parsedTime,
            remaining = finalRem,
            nextTargetEpoch = 0L
        )
    }
}

/**
 * Shared bot-style schedule editor block matching the original Telegram bot flow:
 * 3 modes (`Интервал` / `По времени` / `Одноразовая / X-раз`) with colonless `0230` format + `xN`/`rN` hints.
 */
@Composable
private fun BatchScheduleEditor(
    theme: DcsThemeSpec,
    isEn: Boolean,
    mode: BatchUiMode,
    onModeChange: (BatchUiMode) -> Unit,
    subType: String,
    onSubTypeChange: (String) -> Unit,
    valueInput: String,
    onValueChange: (String) -> Unit,
    xCountStr: String,
    onXCountChange: (String) -> Unit,
    remStr: String,
    onRemChange: (String) -> Unit
) {
    val isTimeSub = mode == BatchUiMode.TIME || (mode == BatchUiMode.XTIMES && subType == "time")
    val parsedInterval = if (!isTimeSub) FarmScheduleFormat.parseIntervalFlexible(valueInput) else null
    val parsedTime = if (isTimeSub) FarmScheduleFormat.parseTimeFlexible(valueInput) else null
    val remInt = remStr.toIntOrNull() ?: if (mode == BatchUiMode.XTIMES) 1 else 0
    val okGreen = if (theme.isDark) Color(0xFF81C784) else Color(0xFF2E7D32)
    val errRed = if (theme.isDark) Color(0xFFEF9A9A) else Color(0xFFD32F2F)

    Text(
        text = if (isEn) "Schedule Mode (same as Telegram bot)" else "Режим расписания (как в Telegram-боте)",
        color = theme.muted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DcsGlowChip(
                text = if (isEn) "⏱ Interval" else "⏱ Интервал",
                selected = mode == BatchUiMode.INTERVAL,
                theme = theme,
                onClick = {
                    onModeChange(BatchUiMode.INTERVAL)
                    onSubTypeChange("interval")
                    onRemChange("0")
                },
                modifier = Modifier.weight(1f)
            )
            DcsGlowChip(
                text = if (isEn) "🕐 At Time" else "🕐 По времени",
                selected = mode == BatchUiMode.TIME,
                theme = theme,
                onClick = {
                    onModeChange(BatchUiMode.TIME)
                    onSubTypeChange("time")
                    onRemChange("0")
                },
                modifier = Modifier.weight(1f)
            )
        }
        DcsGlowChip(
            text = if (isEn) "⚡ One-shot / X-times" else "⚡ Одноразовая / X-разовая",
            selected = mode == BatchUiMode.XTIMES,
            theme = theme,
            onClick = {
                onModeChange(BatchUiMode.XTIMES)
                if ((remStr.toIntOrNull() ?: 0) <= 0) onRemChange("1")
            },
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (mode == BatchUiMode.XTIMES) {
        Text(
            text = if (isEn) "Trigger basis for One-shot / X-times:" else "Как запускать одноразовую / X-разовую команду:",
            color = theme.muted,
            fontSize = 11.5.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DcsGlowChip(
                text = if (isEn) "⏱ After interval" else "⏱ Через интервал",
                selected = subType != "time",
                theme = theme,
                onClick = { onSubTypeChange("interval") },
                modifier = Modifier.weight(1f)
            )
            DcsGlowChip(
                text = if (isEn) "🕐 At time" else "🕐 В время суток",
                selected = subType == "time",
                theme = theme,
                onClick = { onSubTypeChange("time") },
                modifier = Modifier.weight(1f)
            )
        }
    }

    DcsTextField(
        value = valueInput,
        onValueChange = onValueChange,
        label = if (isTimeSub) {
            if (isEn) "Time without colon (e.g. 0230 or 02:30)" else "Время суток (без двоеточия 0230 или 02:30)"
        } else {
            if (isEn) "Interval without colon (0230 = 2h 30m)" else "Интервал (0230 = 2ч 30м)"
        },
        placeholder = if (isTimeSub) "0230" else "0230 / 90m / 2h",
        theme = theme,
        modifier = Modifier.fillMaxWidth()
    )

    val previewText: String
    val previewOk: Boolean
    if (isTimeSub) {
        if (parsedTime != null) {
            previewOk = true
            previewText = if (mode == BatchUiMode.XTIMES) {
                if (isEn) "✓ Runs at $parsedTime ($remInt× total, then deletes)"
                else "✓ Сработает в $parsedTime (всего $remInt раз, затем удалится)"
            } else {
                if (isEn) "✓ Runs daily at $parsedTime"
                else "✓ Ежедневно в $parsedTime"
            }
        } else {
            previewOk = false
            previewText = if (isEn) "⚠️ Enter HHMM without colon (0230) or HH:MM (02:30)"
            else "⚠️ Введите ЧЧММ без двоеточия (0230) или ЧЧ:ММ (02:30)"
        }
    } else {
        if (parsedInterval != null) {
            previewOk = true
            val human = FarmScheduleFormat.formatIntervalHuman(parsedInterval, isEn)
            previewText = if (mode == BatchUiMode.XTIMES) {
                if (isEn) "✓ Every $human ($remInt× total, then deletes)"
                else "✓ Через каждые $human (всего $remInt раз, затем удалится)"
            } else {
                if (isEn) "✓ Repeats every $human"
                else "✓ Каждые $human"
            }
        } else {
            previewOk = false
            previewText = if (isEn) "⚠️ Examples: 0230 (2h 30m), 0030 (30m), 90m, 2h"
            else "⚠️ Примеры: 0230 (2ч 30м), 0030 (30м), 90m, 2h"
        }
    }
    Text(
        text = previewText,
        color = if (previewOk) okGreen else errRed,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        DcsTextField(
            value = xCountStr,
            onValueChange = { onXCountChange(it.filter { c -> c.isDigit() }) },
            label = if (isEn) "xN (repeats)" else "xN (повторы)",
            placeholder = "1",
            theme = theme,
            modifier = Modifier.weight(1f)
        )
        if (mode == BatchUiMode.XTIMES) {
            DcsTextField(
                value = remStr,
                onValueChange = { onRemChange(it.filter { c -> c.isDigit() }) },
                label = if (isEn) "rN (total runs)" else "rN (сколько раз)",
                placeholder = "1",
                theme = theme,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (mode == BatchUiMode.XTIMES) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("1" to (if (isEn) "1 (one-shot)" else "1 (разовая)"), "2" to "2×", "3" to "3×", "5" to "5×").forEach { (v, lbl) ->
                DcsGlowChip(
                    text = lbl,
                    selected = remStr == v,
                    theme = theme,
                    onClick = { onRemChange(v) },
                    modifier = Modifier.weight(if (v == "1") 1.8f else 1f)
                )
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = theme.surface2,
        border = BorderStroke(1.dp, theme.border)
    ) {
        Text(
            text = if (isEn) {
                "xN — how many times to send the command in one trigger (default 1).\nrN — execution limit: 0 = unlimited (∞), 1 = one-shot (auto-removes after running), N = runs N times."
            } else {
                "xN — сколько раз подряд отправить команду при одном срабатывании (обычно 1).\nrN — всего запусков: 0 = бесконечно (∞), 1 = одноразовая (выполнится 1 раз и удалится), N = N раз."
            },
            color = theme.muted,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            modifier = Modifier.fillMaxWidth().padding(10.dp)
        )
    }
}

/**
 * Step-by-step interactive Add-Bot Wizard modeled after farm_V2.9.3.26 Telegram bot wizard:
 * Step 0: Emoji, Name, @username
 * Step 1: How many command batches (1, 2, 3...)
 * Step 2: Configure each batch b1..bN step by step (command, mode, colonless 0230, xN, rN)
 * Step 3: Preview all batches, reorder ⬆️/⬇️, edit or add extra, then Save!
 */
@Composable
private fun AddBotWizardDialog(
    theme: DcsThemeSpec,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String, List<BotBatch>) -> Unit
) {
    var wizardStep by remember { mutableStateOf(0) } // 0=profile, 1=count, 2=batch editor, 3=review
    var icon by remember { mutableStateOf("🤖") }
    var name by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }

    var batchCountStr by remember { mutableStateOf("1") }
    val drafts = remember { mutableStateListOf(WizardBatchDraft()) }
    var activeBatchIdx by remember { mutableStateOf(0) }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun ensureDraftCount(targetCount: Int) {
        val safe = targetCount.coerceIn(1, 20)
        while (drafts.size < safe) drafts.add(WizardBatchDraft(command = "/cmd${drafts.size + 1}"))
        while (drafts.size > safe) drafts.removeAt(drafts.lastIndex)
    }

    Dialog(onDismissRequest = onDismiss) {
        DcsCard(theme = theme, cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Wizard header + step badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isEn) "➕ Add Bot Wizard" else "➕ Мастер добавления бота",
                        color = theme.text,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = theme.accentSoft,
                        border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = if (isEn) "Step ${wizardStep + 1}/4" else "Шаг ${wizardStep + 1}/4",
                            color = theme.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                when (wizardStep) {
                    0 -> {
                        Text(
                            text = if (isEn) "Enter bot display name, emoji, and Telegram @username:"
                            else "Укажите эмодзи, название и @username бота в Telegram:",
                            color = theme.muted,
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DcsTextField(
                                value = icon,
                                onValueChange = { icon = it },
                                label = "Emoji",
                                placeholder = "🤖",
                                theme = theme,
                                modifier = Modifier.width(86.dp)
                            )
                            DcsTextField(
                                value = name,
                                onValueChange = { name = it; validationError = null },
                                label = if (isEn) "Bot Name" else "Название",
                                placeholder = if (isEn) "Chicks" else "Цыплята",
                                theme = theme,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        DcsTextField(
                            value = domain,
                            onValueChange = { domain = it; validationError = null },
                            label = "Username (@bot)",
                            placeholder = "@myfarmbot",
                            theme = theme,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    1 -> {
                        Text(
                            text = if (isEn) "How many scheduled commands (batches) will this bot have?"
                            else "Сколько команд (батчей) будет у этого бота?",
                            color = theme.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (isEn) "The wizard configures each command one by one — no complex manual syntax!"
                            else "Мастер настроит каждую команду по очереди — не нужно вручную писать длинную строку!",
                            color = theme.muted,
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("1", "2", "3", "4").forEach { n ->
                                DcsGlowChip(
                                    text = n,
                                    selected = batchCountStr == n,
                                    theme = theme,
                                    onClick = { batchCountStr = n; validationError = null },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        DcsTextField(
                            value = batchCountStr,
                            onValueChange = { batchCountStr = it.filter { c -> c.isDigit() }; validationError = null },
                            label = if (isEn) "Exact count (1..20)" else "Точное количество (1..20)",
                            placeholder = "1",
                            theme = theme,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    2 -> {
                        val cur = drafts.getOrElse(activeBatchIdx) { WizardBatchDraft() }
                        fun updateCurrent(transform: (WizardBatchDraft) -> WizardBatchDraft) {
                            drafts[activeBatchIdx] = transform(drafts[activeBatchIdx])
                            validationError = null
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = theme.accentSoft,
                            border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = if (isEn) "Command b${activeBatchIdx + 1} (${activeBatchIdx + 1} of ${drafts.size})"
                                else "Настройка команды b${activeBatchIdx + 1} (${activeBatchIdx + 1} из ${drafts.size})",
                                color = theme.accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }

                        DcsTextField(
                            value = cur.command,
                            onValueChange = { txt -> updateCurrent { it.copy(command = txt) } },
                            label = if (isEn) "Command (e.g. /claim)" else "Команда (напр. /claim или Крол)",
                            placeholder = "/claim",
                            theme = theme,
                            modifier = Modifier.fillMaxWidth()
                        )

                        BatchScheduleEditor(
                            theme = theme,
                            isEn = isEn,
                            mode = cur.mode,
                            onModeChange = { m -> updateCurrent { it.copy(mode = m) } },
                            subType = cur.subType,
                            onSubTypeChange = { st -> updateCurrent { it.copy(subType = st) } },
                            valueInput = cur.scheduleVal,
                            onValueChange = { v -> updateCurrent { it.copy(scheduleVal = v) } },
                            xCountStr = cur.xCountStr,
                            onXCountChange = { x -> updateCurrent { it.copy(xCountStr = x) } },
                            remStr = cur.remStr,
                            onRemChange = { r -> updateCurrent { it.copy(remStr = r) } }
                        )
                    }

                    3 -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = theme.surface2,
                            border = BorderStroke(1.dp, theme.border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(icon.ifBlank { "🤖" }, fontSize = 24.sp)
                                Column {
                                    Text(name, color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                    Text("@${domain.trim().removePrefix("@")}", color = theme.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }

                        Text(
                            text = if (isEn) "Configured commands (${drafts.size}) · Use ⬆️/⬇️ to reorder:"
                            else "Готовые команды (${drafts.size}) · Порядок можно менять ⬆️/⬇️:",
                            color = theme.muted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )

                        drafts.forEachIndexed { idx, d ->
                            val preview = d.toBotBatchOrNull("b${idx + 1}")
                            val schedLabel = if (preview == null) "⚠️"
                            else if (preview.type == "time") "🕐 ${preview.timeHhMm}"
                            else "⏱ ${FarmScheduleFormat.formatIntervalHuman(preview.intervalSec, isEn)}"
                            val remLabel = when {
                                preview == null -> ""
                                preview.remaining == 1 -> if (isEn) " · ⚡ 1-shot" else " · ⚡ разовая"
                                preview.remaining > 1 -> if (isEn) " · 🔄 r${preview.remaining}" else " · 🔄 ост. ${preview.remaining}"
                                else -> ""
                            }

                            Surface(
                                modifier = Modifier.dcsTileTouchGlow(14.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = theme.surface2,
                                border = BorderStroke(1.dp, theme.border)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("b${idx + 1} · ${d.command}", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text("$schedLabel · x${d.xCountStr.ifBlank { "1" }}$remLabel", color = theme.muted, fontSize = 11.5.sp)
                                    }
                                    if (idx > 0) {
                                        DcsGlowButton(
                                            text = "",
                                            theme = theme,
                                            primary = false,
                                            icon = CosIcon.ARROW_UP,
                                            onClick = {
                                                val tmp = drafts[idx - 1]
                                                drafts[idx - 1] = drafts[idx]
                                                drafts[idx] = tmp
                                            },
                                            contentPadding = PaddingValues(6.dp)
                                        )
                                    }
                                    if (idx < drafts.lastIndex) {
                                        DcsGlowButton(
                                            text = "",
                                            theme = theme,
                                            primary = false,
                                            icon = CosIcon.ARROW_DOWN,
                                            onClick = {
                                                val tmp = drafts[idx + 1]
                                                drafts[idx + 1] = drafts[idx]
                                                drafts[idx] = tmp
                                            },
                                            contentPadding = PaddingValues(6.dp)
                                        )
                                    }
                                    DcsGlowButton(
                                        text = "",
                                        theme = theme,
                                        primary = false,
                                        icon = CosIcon.EDIT,
                                        onClick = {
                                            activeBatchIdx = idx
                                            wizardStep = 2
                                        },
                                        contentPadding = PaddingValues(6.dp)
                                    )
                                }
                            }
                        }

                        DcsGlowButton(
                            text = if (isEn) "+ Add one more command" else "+ Добавить ещё команду",
                            theme = theme,
                            primary = false,
                            onClick = {
                                drafts.add(WizardBatchDraft(command = "/cmd${drafts.size + 1}"))
                                activeBatchIdx = drafts.lastIndex
                                wizardStep = 2
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError.orEmpty(),
                        color = if (theme.isDark) Color(0xFFEF9A9A) else Color(0xFFD32F2F),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Navigation buttons
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DcsGlowButton(
                        text = if (wizardStep == 0) (if (isEn) "Cancel" else "Отмена") else (if (isEn) "Back" else "Назад"),
                        theme = theme,
                        primary = false,
                        onClick = {
                            validationError = null
                            when (wizardStep) {
                                0 -> onDismiss()
                                1 -> wizardStep = 0
                                2 -> {
                                    if (activeBatchIdx > 0) activeBatchIdx-- else wizardStep = 1
                                }
                                3 -> {
                                    activeBatchIdx = drafts.lastIndex.coerceAtLeast(0)
                                    wizardStep = 2
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    DcsGlowButton(
                        text = when (wizardStep) {
                            0 -> if (isEn) "Next" else "Далее"
                            1 -> if (isEn) "Configure" else "Настроить"
                            2 -> if (activeBatchIdx < drafts.lastIndex) (if (isEn) "Next → b${activeBatchIdx + 2}" else "Далее → b${activeBatchIdx + 2}")
                            else (if (isEn) "Review" else "Готово")
                            else -> if (isEn) "💾 Save Bot" else "💾 Сохранить бота"
                        },
                        theme = theme,
                        primary = true,
                        onClick = {
                            when (wizardStep) {
                                0 -> {
                                    if (name.isBlank() || domain.isBlank()) {
                                        validationError = if (isEn) "Enter bot name and @username" else "Укажите имя и @username бота"
                                    } else {
                                        validationError = null
                                        wizardStep = 1
                                    }
                                }
                                1 -> {
                                    val cnt = batchCountStr.toIntOrNull()
                                    if (cnt == null || cnt !in 1..20) {
                                        validationError = if (isEn) "Enter count 1..20" else "Введите число от 1 до 20"
                                    } else {
                                        ensureDraftCount(cnt)
                                        activeBatchIdx = 0
                                        validationError = null
                                        wizardStep = 2
                                    }
                                }
                                2 -> {
                                    val cur = drafts[activeBatchIdx]
                                    if (cur.toBotBatchOrNull("b${activeBatchIdx + 1}") == null) {
                                        validationError = if (isEn) "Check interval/time format (e.g. 0230)" else "Проверьте формат интервала/времени (напр. 0230)"
                                    } else {
                                        validationError = null
                                        if (activeBatchIdx < drafts.lastIndex) {
                                            activeBatchIdx++
                                        } else {
                                            wizardStep = 3
                                        }
                                    }
                                }
                                3 -> {
                                    val built = drafts.mapIndexedNotNull { idx, d -> d.toBotBatchOrNull("b${idx + 1}") }
                                    if (built.size != drafts.size || built.isEmpty()) {
                                        validationError = if (isEn) "Some batch has invalid parameters" else "У одного из батчей неверный формат"
                                    } else {
                                        onSave(
                                            name.trim(),
                                            icon.trim().ifEmpty { "🤖" },
                                            domain.trim(),
                                            built
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1.3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun EditBotDialog(
    bot: BotInfo,
    theme: DcsThemeSpec,
    isEn: Boolean,
    nowEpoch: Long,
    onDismiss: () -> Unit,
    onSaveMeta: (String, String, String) -> Unit,
    onSaveBatch: (String?, String, Long, Int, String, String, Int) -> Unit,
    onDeleteBatch: (String) -> Unit,
    onDelayBot: (Long, String?) -> Unit,
    onDeleteBot: () -> Unit
) {
    var name by remember(bot.id) { mutableStateOf(bot.name) }
    var icon by remember(bot.id) { mutableStateOf(bot.icon) }
    var domain by remember(bot.id) { mutableStateOf(bot.domain) }

    var delayInput by remember { mutableStateOf("0030") }
    var delayErr by remember { mutableStateOf<String?>(null) }
    var delayBatchId by remember(bot.id) { mutableStateOf<String?>(null) }

    var batchCmd by remember { mutableStateOf("/claim") }
    var mode by remember { mutableStateOf(BatchUiMode.INTERVAL) }
    var subType by remember { mutableStateOf("interval") }
    var scheduleVal by remember { mutableStateOf("0100") }
    var batchX by remember { mutableStateOf("1") }
    var batchRem by remember { mutableStateOf("0") }
    var editBatchId by remember { mutableStateOf<String?>(null) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    val resolvedDelayBatchId: String? = when {
        bot.batches.size <= 1 -> bot.batches.firstOrNull()?.id
        delayBatchId != null && bot.batches.any { it.id == delayBatchId } -> delayBatchId
        else -> null
    }
    val selectedDelayBatch = resolvedDelayBatchId?.let { target -> bot.batches.firstOrNull { it.id == target } }
    val canDelayBatch = selectedDelayBatch != null

    fun formatBatchLeft(targetEpoch: Long): String {
        if (targetEpoch <= 0L) return if (isEn) "Ready" else "Готов"
        val diff = targetEpoch - nowEpoch
        if (diff <= 0L) return if (isEn) "Ready" else "Готов"
        val h = diff / 3600
        val m = (diff % 3600) / 60
        val s = diff % 60
        return "%02d:%02d:%02d".format(h, m, s)
    }

    Dialog(onDismissRequest = onDismiss) {
        SlideInteractionHost {
        DcsCard(theme = theme, cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("${bot.icon} ${bot.name} (ID ${bot.id})", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DcsTextField(value = icon, onValueChange = { icon = it }, label = "Emoji", theme = theme, modifier = Modifier.width(80.dp))
                    DcsTextField(value = name, onValueChange = { name = it }, label = if (isEn) "Name" else "Имя", theme = theme, modifier = Modifier.weight(1f))
                }
                DcsTextField(value = domain, onValueChange = { domain = it }, label = "Username", theme = theme, modifier = Modifier.fillMaxWidth())
                DcsGlowButton(
                    text = if (isEn) "Save Bot Info" else "Сохранить данные бота",
                    theme = theme,
                    primary = true,
                    onClick = { onSaveMeta(name, icon, domain) },
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = theme.border)
                // Delay 1 cycle section (from V2.9.3.26)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = theme.surface2,
                    border = BorderStroke(1.dp, theme.border),
                    modifier = Modifier.fillMaxWidth().dcsTileTouchGlow(14.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isEn) "⏳ Reschedule Next Run (1 Cycle)" else "⏳ Перенос на 1 цикл",
                            color = theme.accent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.5.sp
                        )
                        if (bot.batches.size > 1) {
                            Text(
                                text = if (selectedDelayBatch != null) {
                                    if (isEn) {
                                        "Selected batch: ${selectedDelayBatch.id} (${selectedDelayBatch.command})"
                                    } else {
                                        "Выбран батч: ${selectedDelayBatch.id} (${selectedDelayBatch.command})"
                                    }
                                } else {
                                    if (isEn) {
                                        "Tap ✏️ on a batch below to select which batch to reschedule"
                                    } else {
                                        "Нажмите ✏️ у нужного батча ниже, чтобы выбрать его для переноса"
                                    }
                                },
                                color = if (selectedDelayBatch != null) theme.text else Color(0xFFEF6C00),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        } else if (selectedDelayBatch != null) {
                            Text(
                                text = "${selectedDelayBatch.id} · ${selectedDelayBatch.command}",
                                color = theme.muted,
                                fontSize = 11.5.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(900L to "15м", 1800L to "30м", 3600L to "1ч", 7200L to "2ч").forEach { (sec, lbl) ->
                                DcsGlowChip(
                                    text = lbl,
                                    selected = canDelayBatch && FarmScheduleFormat.parseIntervalFlexible(delayInput) == sec,
                                    theme = theme,
                                    onClick = {
                                        if (!canDelayBatch) {
                                            delayErr = if (isEn) "Tap ✏️ on a batch below first" else "Сначала нажмите ✏️ на нужном батче ниже"
                                            return@DcsGlowChip
                                        }
                                        delayInput = FarmScheduleFormat.formatIntervalHhmmCompact(sec)
                                        delayErr = null
                                        onDelayBot(sec, resolvedDelayBatchId)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DcsTextField(
                                value = delayInput,
                                onValueChange = { delayInput = it; delayErr = null },
                                label = if (isEn) "New wait (0030 = 30m)" else "Новое время (0230 = 2ч30м)",
                                placeholder = "0030",
                                theme = theme,
                                modifier = Modifier.weight(1f)
                            )
                            DcsGlowButton(
                                text = if (isEn) "Set" else "Перенести",
                                theme = theme,
                                primary = false,
                                onClick = {
                                    if (!canDelayBatch) {
                                        delayErr = if (isEn) "Tap ✏️ on a batch below first" else "Сначала нажмите ✏️ на нужном батче ниже"
                                        return@DcsGlowButton
                                    }
                                    val sec = FarmScheduleFormat.parseIntervalFlexible(delayInput)
                                    if (sec == null) {
                                        delayErr = if (isEn) "Invalid format (use 0030, 30m, 2h)" else "Неверный формат (0030, 30m, 2h)"
                                    } else {
                                        delayErr = null
                                        onDelayBot(sec, resolvedDelayBatchId)
                                    }
                                }
                            )
                        }
                        if (delayErr != null) {
                            Text(delayErr.orEmpty(), color = Color(0xFFD32F2F), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                HorizontalDivider(color = theme.border)
                Text(if (isEn) "Command Batches" else "Батчи команд", color = theme.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    text = if (isEn) {
                        "✏️ Pencil on a batch: select it for 1-cycle reschedule, or edit command, schedule & xCount"
                    } else {
                        "✏️ Карандаш на батче: выбрать батч для переноса на 1 цикл, изменить команду, расписание и xCount"
                    },
                    color = theme.muted,
                    fontSize = 11.5.sp
                )

                bot.batches.forEach { b ->
                    val remLabel = when {
                        b.remaining == 1 -> if (isEn) " · ⚡ 1-shot" else " · ⚡ разовая"
                        b.remaining > 1 -> if (isEn) " · 🔄 r${b.remaining}" else " · 🔄 ост. ${b.remaining}"
                        else -> ""
                    }
                    val isBatchSelected = resolvedDelayBatchId == b.id || editBatchId == b.id
                    Surface(
                        modifier = Modifier.dcsTileTouchGlow(12.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isBatchSelected && bot.batches.size > 1) theme.accentSoft.copy(alpha = 0.45f) else theme.surface2,
                        border = BorderStroke(
                            if (isBatchSelected && bot.batches.size > 1) 1.5.dp else 1.dp,
                            if (isBatchSelected && bot.batches.size > 1) theme.accent else theme.border
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${b.id} · ${b.command} · ⏳ ${formatBatchLeft(b.nextTargetEpoch)}",
                                    color = theme.text,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    "${if (b.type == "time") "🕐 ${b.timeHhMm}" else "⏱ ${FarmScheduleFormat.formatIntervalHuman(b.intervalSec, isEn)}"} · x${b.xCount}$remLabel",
                                    color = theme.muted,
                                    fontSize = 11.5.sp
                                )
                            }
                            DcsGlowButton(
                                text = "",
                                theme = theme,
                                primary = false,
                                icon = CosIcon.EDIT,
                                onClick = {
                                    delayBatchId = b.id
                                    delayErr = null
                                    editBatchId = b.id
                                    batchCmd = b.command
                                    subType = if (b.type == "time") "time" else "interval"
                                    mode = when {
                                        b.remaining > 0 -> BatchUiMode.XTIMES
                                        b.type == "time" -> BatchUiMode.TIME
                                        else -> BatchUiMode.INTERVAL
                                    }
                                    scheduleVal = if (b.type == "time") {
                                        FarmScheduleFormat.formatTimeCompact(b.timeHhMm.ifBlank { "14:00" })
                                    } else {
                                        FarmScheduleFormat.formatIntervalHhmmCompact(b.intervalSec)
                                    }
                                    batchX = b.xCount.toString()
                                    batchRem = b.remaining.toString()
                                    errMsg = null
                                },
                                contentPadding = PaddingValues(7.dp)
                            )
                            if (bot.batches.size > 1) {
                                DcsGlowButton(
                                    text = "",
                                    theme = theme,
                                    primary = false,
                                    icon = CosIcon.DELETE,
                                    onClick = { onDeleteBatch(b.id) },
                                    contentPadding = PaddingValues(7.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = theme.border, thickness = 1.5.dp)

                // Distinct visual container so "Create New Batch" vs "Editing Batch" is unmistakable
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (editBatchId == null) theme.accentSoft.copy(alpha = 0.45f) else Color(0xFFEF6C00).copy(alpha = 0.14f),
                    border = BorderStroke(
                        1.5.dp,
                        if (editBatchId == null) theme.accent.copy(alpha = 0.55f) else Color(0xFFEF6C00)
                    ),
                    modifier = Modifier.fillMaxWidth().dcsTileTouchGlow(16.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (editBatchId == null) {
                                        if (isEn) "➕ CREATE NEW BATCH" else "➕ СОЗДАТЬ НОВЫЙ БАТЧ"
                                    } else {
                                        if (isEn) "✏️ EDITING BATCH $editBatchId" else "✏️ РЕДАКТИРОВАНИЕ $editBatchId"
                                    },
                                    color = if (editBatchId == null) theme.accent else Color(0xFFEF6C00),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = if (editBatchId == null) {
                                        if (isEn) "Adds a new separate command below existing batches" else "Добавляет новую отдельную команду к этому боту"
                                    } else {
                                        if (isEn) "Editing selected batch; tap Cancel to switch back to New" else "Изменяется выбранный батч (нажмите «Сброс» для создания нового)"
                                    },
                                    color = theme.muted,
                                    fontSize = 11.sp
                                )
                            }
                            if (editBatchId != null) {
                                TextButton(onClick = { editBatchId = null }) {
                                    Text(if (isEn) "New" else "Сброс", color = theme.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }

                        DcsTextField(
                            value = batchCmd,
                            onValueChange = { batchCmd = it },
                            label = if (isEn) "Command" else "Команда",
                            placeholder = "/claim",
                            theme = theme,
                            modifier = Modifier.fillMaxWidth()
                        )

                        BatchScheduleEditor(
                            theme = theme,
                            isEn = isEn,
                            mode = mode,
                            onModeChange = { mode = it },
                            subType = subType,
                            onSubTypeChange = { subType = it },
                            valueInput = scheduleVal,
                            onValueChange = { scheduleVal = it; errMsg = null },
                            xCountStr = batchX,
                            onXCountChange = { batchX = it },
                            remStr = batchRem,
                            onRemChange = { batchRem = it }
                        )

                        if (errMsg != null) {
                            Text(
                                text = errMsg.orEmpty(),
                                color = if (theme.isDark) Color(0xFFEF9A9A) else Color(0xFFD32F2F),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        DcsGlowButton(
                            text = if (editBatchId == null) (if (isEn) "Create New Batch" else "Создать новый батч")
                            else (if (isEn) "Update Batch" else "Сохранить изменения батча"),
                            theme = theme,
                            primary = true,
                            onClick = {
                                val finalType = if (mode == BatchUiMode.TIME || (mode == BatchUiMode.XTIMES && subType == "time")) "time" else "interval"
                                val finalRem = if (mode == BatchUiMode.XTIMES) (batchRem.toIntOrNull() ?: 1).coerceAtLeast(1) else 0
                                val parsedTime = if (finalType == "time") FarmScheduleFormat.parseTimeFlexible(scheduleVal) else ""
                                val parsedSec = if (finalType == "interval") FarmScheduleFormat.parseIntervalFlexible(scheduleVal) else 0L
                                if ((finalType == "time" && parsedTime == null) || (finalType == "interval" && parsedSec == null)) {
                                    errMsg = if (isEn) "Invalid time/interval format" else "Неверный формат времени/интервала"
                                    return@DcsGlowButton
                                }
                                errMsg = null
                                onSaveBatch(
                                    editBatchId,
                                    batchCmd,
                                    parsedSec ?: 0L,
                                    (batchX.toIntOrNull() ?: 1).coerceAtLeast(1),
                                    finalType,
                                    parsedTime ?: "",
                                    finalRem
                                )
                                editBatchId = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                HorizontalDivider(color = theme.border)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DcsGlowButton(
                        text = if (isEn) "Delete Bot" else "Удалить бота",
                        theme = theme,
                        primary = true,
                        accentOverride = Color(0xFFD32F2F),
                        onClick = onDeleteBot,
                        modifier = Modifier.weight(1f)
                    )
                    DcsGlowButton(
                        text = if (isEn) "Close" else "Закрыть",
                        theme = theme,
                        primary = false,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        }
    }
}
