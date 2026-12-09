package com.lks.farmroot.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lks.farmroot.core.*
import com.lks.farmroot.service.PopupMessage
import com.lks.farmroot.theme.DcsThemeSpec
import com.lks.farmroot.theme.DcsThemes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun DcsBackground(
    theme: DcsThemeSpec,
    powerSave: Boolean,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(theme.bg, theme.bg2)))
    ) {
        if (!powerSave) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = theme.accentSoft,
                    radius = size.width * 0.50f,
                    center = Offset(size.width * 0.92f, size.height * 0.06f)
                )
                drawCircle(
                    color = theme.accentSoft,
                    radius = size.width * 0.44f,
                    center = Offset(size.width * 0.08f, size.height * 0.94f)
                )
            }
        }
        content()
    }
}

@Composable
fun DcsCard(
    theme: DcsThemeSpec,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    useSurface2: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.dcsUnderGlow(
            color = theme.accent,
            isDark = theme.isDark,
            cornerRadius = cornerRadius,
            intensity = if (theme.isDark) 0.34f else 0.22f
        ),
        shape = RoundedCornerShape(cornerRadius),
        color = if (useSurface2) theme.surface2 else theme.surface,
        border = BorderStroke(1.dp, if (theme.isDark) theme.accent.copy(alpha = 0.24f) else theme.border),
        shadowElevation = 0.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun DcsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    theme: DcsThemeSpec
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = tween(durationMillis = 110),
        label = "sw"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) theme.accent else theme.surface2,
        animationSpec = tween(durationMillis = 110),
        label = "sw_bg"
    )
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, if (checked) theme.accent else theme.border, CircleShape)
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(21.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
fun SukiHeroCard(
    theme: DcsThemeSpec,
    title: String,
    subtitle: String,
    badges: List<Pair<String, Color>>,
    isAlert: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val cardBg = if (isAlert) Color(0xFFC62828) else theme.accentSoft
    val cardBorder = if (isAlert) Color(0xFFFF8A80) else theme.accent.copy(alpha = 0.48f)
    val textColor = if (isAlert) Color.White else theme.text
    val subColor = if (isAlert) Color.White.copy(alpha = 0.9f) else theme.muted

    val touchState = rememberTouchGlowState()
    val slideState = rememberSlideTargetState()
    val mergedPressed by remember { derivedStateOf { touchState.pressed.value || slideState.slidePressed.value } }
    val scale by animateFloatAsState(
        targetValue = if (mergedPressed && onClick != null) 0.965f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "hero_scale"
    )
    val fingerAlphaState = animateFloatAsState(
        targetValue = if (mergedPressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (mergedPressed) 75 else 220),
        label = "hero_glow"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .dcsUnderGlow(theme.accent, theme.isDark, cornerRadius = 26.dp, intensity = if (theme.isDark) 0.56f else 0.36f)
            .clip(RoundedCornerShape(26.dp))
            .dcsTrackPointerGlow(touchState, true)
            .then(
                if (onClick != null) {
                    Modifier.dcsSlideClickable(enabled = true, slideState = slideState, onClick = onClick)
                } else Modifier
            ),
        shape = RoundedCornerShape(26.dp),
        color = cardBg,
        border = BorderStroke(1.dp, cardBorder)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .dcsFingerGlowState(touchState.touches, slideState.slideTouches, fingerAlphaState, theme, cornerRadius = 26.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
            ) {
                val center = Offset(size.width * 0.88f, size.height * 0.28f)
                val ringColor = if (isAlert) Color.White.copy(alpha = 0.18f) else theme.accent.copy(alpha = 0.20f)
                drawCircle(color = ringColor, radius = 26.dp.toPx(), center = center)
                drawCircle(color = ringColor, radius = 52.dp.toPx(), center = center, style = Stroke(width = 1.5.dp.toPx()))
                drawCircle(color = ringColor, radius = 78.dp.toPx(), center = center, style = Stroke(width = 1.5.dp.toPx()))
                drawCircle(color = ringColor, radius = 104.dp.toPx(), center = center, style = Stroke(width = 1.dp.toPx()))
            }
            Column(modifier = Modifier.padding(20.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    badges.forEach { (label, color) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isAlert) Color.White.copy(alpha = 0.22f) else color.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, if (isAlert) Color.White.copy(alpha = 0.4f) else color.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = label,
                                color = if (isAlert) Color.White else color,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = title,
                    color = textColor,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = subColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

fun severityColor(severity: Severity): Color = when (severity) {
    Severity.INFO -> Color(0xFF2E7D32)
    Severity.MEDIUM -> Color(0xFFD99A00)
    Severity.HIGH -> Color(0xFFEF6C00)
    Severity.CRITICAL -> Color(0xFFD32F2F)
}

@Composable
fun PopupOverlay(
    popups: List<PopupMessage>,
    adminDisconnected: Boolean,
    isFarm: Boolean,
    isEn: Boolean,
    onDismissPopup: (Long) -> Unit,
    onResumeLocally: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = false && isFarm && adminDisconnected,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFFC62828),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isEn) "ADMIN DISCONNECTED" else "АДМИНИСТРАТОР ОТКЛЮЧИЛСЯ",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = if (isEn) {
                                "Farm paused and waiting for next connection."
                            } else {
                                "Ферма приостановила работу и ожидает следующего подключения."
                            },
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = 12.sp
                        )
                    }
                    TextButton(
                        onClick = onResumeLocally,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                    ) {
                        Text(if (isEn) "Resume" else "Запустить", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        popups.forEach { p ->
            key(p.id) {
                val sevCol = severityColor(p.event.severity)
                val touchState = rememberTouchGlowState()
                val pressed = touchState.pressed.value
                val fingerAlphaState = animateFloatAsState(
                    targetValue = if (pressed) 1f else 0f,
                    animationSpec = tween(durationMillis = if (pressed) 75 else 220),
                    label = "popup_finger_glow"
                )
                var dragX by remember { mutableStateOf(0f) }
                val animDragX by animateFloatAsState(dragX, label = "popup_drag")
                val dismissPx = with(LocalDensity.current) { 105.dp.toPx() }
                var appeared by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { appeared = true }

                AnimatedVisibility(
                    visible = appeared && !p.exiting,
                    enter = slideInVertically(
                        initialOffsetY = { -it - 40 },
                        animationSpec = tween(durationMillis = 280)
                    ) + fadeIn(tween(240)),
                    exit = slideOutVertically(
                        targetOffsetY = { -it - 40 },
                        animationSpec = tween(durationMillis = 260)
                    ) + fadeOut(tween(220))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .dcsLayerBlocker(layer = 1)
                            .graphicsLayer {
                                translationX = animDragX
                                alpha = (1f - kotlin.math.abs(animDragX) / (dismissPx * 2.2f)).coerceIn(0.15f, 1f)
                            }
                            .dcsUnderGlow(sevCol, true, cornerRadius = 18.dp, intensity = 0.62f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        sevCol.copy(alpha = 0.62f),
                                        Color(0xFF1A1D24).copy(alpha = 0.72f),
                                        sevCol.copy(alpha = 0.46f)
                                    )
                                )
                            )
                            .border(
                                1.2.dp,
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.48f),
                                        sevCol.copy(alpha = 0.52f)
                                    )
                                ),
                                RoundedCornerShape(18.dp)
                            )
                            .dcsTrackPointerGlow(touchState, true)
                            .dcsFingerGlowState(touchState.touches, null, fingerAlphaState, LocalDcsTheme.current, cornerRadius = 18.dp, forceWhite = true)
                            .pointerInput(p.id) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        if (kotlin.math.abs(dragX) >= dismissPx) {
                                            onDismissPopup(p.id)
                                        } else {
                                            dragX = 0f
                                        }
                                    },
                                    onDragCancel = { dragX = 0f }
                                ) { _, dragAmount ->
                                    dragX += dragAmount
                                }
                            }
                            .clickable { onDismissPopup(p.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = Color.Black.copy(alpha = 0.28f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                            ) {
                                Text(
                                    text = p.event.code,
                                    color = Color.White,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                if (p.event.title.isNotBlank()) {
                                    Text(
                                        text = p.event.title,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (p.event.message.isNotBlank()) {
                                    Text(
                                        text = p.event.message,
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                Icons.Default.Close,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionsChecklistBlock(
    permissions: List<PermissionStatusItem>,
    theme: DcsThemeSpec,
    isEn: Boolean,
    initiallyExpanded: Boolean = true,
    onGrantViaRoot: (() -> Unit)? = null,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefresh()
    }
    val requiredItems = permissions.filter { it.requiredForRole }
    val grantedCount = requiredItems.count { it.granted }

    DcsCard(theme = theme, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isEn) "Permissions & System Access" else "Разрешения и доступы",
                    color = theme.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = if (isEn) "$grantedCount / ${requiredItems.size} required granted"
                    else "Выдано $grantedCount из ${requiredItems.size} обязательных",
                    color = if (grantedCount == requiredItems.size) Color(0xFF2E7D32) else theme.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = theme.muted
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val req = PermissionHelper.runtimePermissionsToRequest()
                        if (req.isNotEmpty()) launcher.launch(req) else onRefresh()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = theme.onAccent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isEn) "Request Runtime Permissions" else "Запросить системные разрешения",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (onGrantViaRoot != null) {
                    OutlinedButton(
                        onClick = onGrantViaRoot,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, theme.accent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isEn) "⚡ Grant All Permissions via Root" else "⚡ Выдать все права через Root",
                            color = theme.accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                permissions.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = theme.surface2,
                        border = BorderStroke(1.dp, if (item.granted) Color(0xFF2E7D32).copy(alpha = 0.45f) else theme.border)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (item.granted) Color(0xFF2E7D32) else theme.accentSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.granted) {
                                    Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                } else {
                                    Text("!", color = theme.accent, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isEn) item.titleEn else item.titleRu,
                                    color = theme.text,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp
                                )
                                Text(
                                    text = if (isEn) item.descEn else item.descRu,
                                    color = theme.muted,
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    when (item.key) {
                                        "notifications" -> NotificationHelper.openAppNotificationSettings(context)
                                        "storage" -> PermissionHelper.openManageAllFiles(context)
                                        "install_packages" -> PermissionHelper.openUnknownAppSourcesSettings(context)
                                        "battery" -> PermissionHelper.openIgnoreBatteryOptimization(context)
                                        "battery_termux" -> {
                                            PermissionHelper.openTermuxBatterySettings(context)
                                            onRefresh()
                                        }
                                        "bluetooth" -> {
                                            val req = PermissionHelper.runtimePermissionsToRequest()
                                            if (req.isNotEmpty()) launcher.launch(req)
                                            else RomOptimizer.openAppDetailsSettings(context)
                                        }
                                        "oem_autostart" -> RomOptimizer.openOemAutostartSettings(context)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, theme.border),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (isEn) "Settings" else "Настройки",
                                    color = theme.accent,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DcsDrawerContent(
    theme: DcsThemeSpec,
    settings: UiSettingsState,
    hasVibrator: Boolean,
    onSelectTheme: (String) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onChangeHapticsIntensity: (Int) -> Unit,
    onPreviewHapticsIntensity: (Int) -> Unit = {},
    onTestHaptics: () -> Unit,
    onTogglePowerSave: (Boolean) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onClose: () -> Unit
) {
    val isEn = settings.language == AppLanguage.EN
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(max = 330.dp)
            .fillMaxWidth(0.86f)
            .background(theme.surface)
            .border(1.dp, theme.border)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = if (isEn) "Design & Haptics" else "Дизайн и вибрация",
                    color = theme.text,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp
                )
                Text(
                    text = "DCS V11.90 · Material Expressive",
                    color = theme.muted,
                    fontSize = 11.5.sp
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = null, tint = theme.text)
            }
        }

        HorizontalDivider(color = theme.border)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Language selector
            Text(
                text = if (isEn) "LANGUAGE" else "ЯЗЫК ИНТЕРФЕЙСА",
                color = theme.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(theme.surface2)
                    .border(1.dp, theme.border, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AppLanguage.entries.forEach { lang ->
                    val active = settings.language == lang
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .dcsTileTouchGlow(cornerRadius = 10.dp) { onSelectLanguage(lang) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) theme.surface else Color.Transparent,
                        shadowElevation = if (active) 2.dp else 0.dp
                    ) {
                        Text(
                            text = if (lang == AppLanguage.RU) "🇷🇺 Русский" else "🇬🇧 English",
                            color = if (active) theme.accent else theme.muted,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            // L-Haptics (DCS)
            Text(
                text = "L-HAPTICS",
                color = theme.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            DcsCard(theme = theme, useSurface2 = true, cornerRadius = 16.dp) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("L-Haptics", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                text = if (isEn) "Tactile feedback inside the app" else "Тактильный отклик внутри приложения",
                                color = theme.muted,
                                fontSize = 11.5.sp
                            )
                        }
                        DcsSwitch(checked = settings.hapticEnabled, onCheckedChange = onToggleHaptics, theme = theme)
                    }
                    var sliderIntensity by remember(settings.hapticIntensity) {
                        mutableFloatStateOf(settings.hapticIntensity.toFloat())
                    }
                    var lastTickStep by remember { mutableIntStateOf(settings.hapticIntensity) }
                    Text(
                        text = (if (isEn) "Intensity: " else "Интенсивность: ") + "${sliderIntensity.roundToInt()}%",
                        color = theme.accent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                    Slider(
                        value = sliderIntensity,
                        onValueChange = { raw ->
                            sliderIntensity = raw
                            val step = raw.roundToInt()
                            if (abs(step - lastTickStep) >= 5) {
                                lastTickStep = step
                                onPreviewHapticsIntensity(step)
                            }
                        },
                        onValueChangeFinished = {
                            onChangeHapticsIntensity(sliderIntensity.roundToInt())
                        },
                        valueRange = 0f..100f,
                        enabled = settings.hapticEnabled,
                        colors = SliderDefaults.colors(
                            thumbColor = theme.accent,
                            activeTrackColor = theme.accent,
                            inactiveTrackColor = theme.border
                        )
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (hasVibrator) (if (isEn) "Vibrator ready" else "Вибромотор активен")
                            else (if (isEn) "No vibrator detected" else "Вибромотор не найден"),
                            color = theme.muted,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        DcsGlowButton(
                            text = if (isEn) "Test" else "Тест",
                            theme = theme,
                            primary = true,
                            onClick = onTestHaptics,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Power save
            DcsCard(theme = theme, useSurface2 = true, cornerRadius = 16.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isEn) "Power-Save UI" else "Энергосбережение",
                            color = theme.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (isEn) "Disables background decor & glows" else "Отключает свечения и декор фона",
                            color = theme.muted,
                            fontSize = 11.5.sp
                        )
                    }
                    DcsSwitch(checked = settings.powerSave, onCheckedChange = onTogglePowerSave, theme = theme)
                }
            }

            // 17 DCS Themes
            Text(
                text = if (isEn) "THEMES (17)" else "ТЕМЫ ОФОРМЛЕНИЯ (17)",
                color = theme.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DcsThemes.all.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { spec ->
                            val active = spec.id == settings.themeId
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .dcsTileTouchGlow(cornerRadius = 14.dp, onClick = { onSelectTheme(spec.id) }),
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) theme.accentSoft else theme.surface2,
                                border = BorderStroke(1.dp, if (active) theme.accent else theme.border)
                            ) {
                                Row(
                                    modifier = Modifier.padding(9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(spec.bg, spec.accent)))
                                            .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                    )
                                    Text(
                                        text = if (isEn) spec.nameEn else spec.nameRu,
                                        color = theme.text,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 13.sp
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        HorizontalDivider(color = theme.border)
        Text(
            text = "FARM-ROOT V3.03.100 · DCS + Expressive",
            color = theme.muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(14.dp)
        )
    }
}

private data class InfoBulletItem(
    val title: String,
    val detail: String
)

@Composable
fun InfoModalDialog(
    theme: DcsThemeSpec,
    rom: RomProfile,
    isEn: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var changelogExpanded by remember { mutableStateOf(true) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    val changelogItems = remember(isEn) {
        if (isEn) {
            listOf(
                InfoBulletItem(
                    "NABL14 · Hidden-Tab Touch Fix & Clear Release Summary",
                    "Fixed an issue where scrolling inside another section (such as System) could trigger hidden buttons from the Home dashboard. Updated this window to compare against the latest GitHub release (NABL9) in plain language."
                ),
                InfoBulletItem(
                    "NABL13 · Two Independent Modes for AOSP and ColorOS",
                    "Separated app system behavior and automation engines into two independent branches: the classic tested NABL4 base for AOSP / RisingOS / LineageOS, and a dedicated ColorOS 16 adaptation for Oppo / OnePlus / Realme. Detected automatically during initial setup with a manual switcher in the Wizard and System tab."
                ),
                InfoBulletItem(
                    "NABL12 · Section Sliding, Fluid Drawer & Single-Tap Tabs",
                    "Restored smooth finger-sliding across the bottom section dock and side settings drawer items, fixed the frozen side drawer so swipe open/close works freely, and fixed double-tap section switching."
                ),
                InfoBulletItem(
                    "NABL11 · Freeze-Free UI, Full Report Form & Engine Stability",
                    "Eliminated 1–4 second interface freezes, guaranteed the full multi-line status report form (as in V2.9.3.26) inside Logs -> Reports, and added hang protection so the core engine does not stall or get killed on dead VPN connections."
                ),
                InfoBulletItem(
                    "NABL10 · Layered Navigation, Report Timers & System Report Alerts",
                    "Sped up section rendering, isolated touches on the bottom bar and popups from buttons underneath, fixed quick presets for report intervals, added full status reports straight to Android system notifications (even without Telegram), and added the Reports tab at the top of Logs."
                ),
                InfoBulletItem(
                    "NABL9 · Current Public GitHub Baseline",
                    "Previous published release featuring one-tap Root permissions, automatic engine start, boot autostart, background sleep/Doze protection, power-button safety, instant UI updates (RS), and Happ VPN / Telegram automation."
                ),
                InfoBulletItem(
                    "Smooth Update & Multi-Admin Support",
                    "Installs cleanly over NABL9 and earlier builds without losing bots or settings, keeping dual Bluetooth/Wi-Fi Multi-Admin control, over-the-air updates, and Quiet Mode."
                )
            )
        } else {
            listOf(
                InfoBulletItem(
                    "NABL14 · Защита от нажатий со скрытых вкладок и понятное сравнение",
                    "Исправлена ошибка, из-за которой в разделе «Система» при прокрутке могли случайно срабатывать кнопки с главной панели («Запустить цикл», «Сбросить таймеры»). Сравнение в окне «О программе» теперь ведётся с последней выложенной сборкой на GitHub (NABL9) и описано простым языком."
                ),
                InfoBulletItem(
                    "NABL13 · Два независимых режима под AOSP и ColorOS",
                    "Логика приложения и скрипта разделена на два отдельных мозга: классическая проверенная основа 4-й сборки (NABL4) для чистых систем (AOSP, RisingOS, LineageOS) и адаптация под ColorOS 16 (Oppo, OnePlus, Realme). При первой настройке система выбирается автоматически, а при необходимости переключается вручную в мастере или в разделе «Система» — при этом ставится нужный движок."
                ),
                InfoBulletItem(
                    "NABL12 · Слайдинг по разделам и меню, живой свайп шторки и 1 нажатие",
                    "Вернули плавное перелистывание пальцем по кнопкам нижней панели разделов и по пунктам бокового бутерброд-меню, разморозили свайп открытия и закрытия меню, и убрали ошибку, из-за которой в раздел приходилось нажимать два раза."
                ),
                InfoBulletItem(
                    "NABL11 · Мгновенная работа без подвисаний, полная форма отчётов и стабильность ядра",
                    "Устранены долгие задержки интерфейса (логирование переведено в фон без тормозов экрана и Bluetooth), в разделе «Логи → Отчёты» всегда отображается полная форма отчёта статуса (как в V2.9.3.26), а движок защищён от зависаний при обрыве VPN и лишних перезапусков."
                ),
                InfoBulletItem(
                    "NABL10 · Изоляция слоёв, пресеты отчётов и отчёты прямо в систему",
                    "Ускорен интерфейс вкладок, разделены слои касаний («бутерброд») между панелью разделов, уведомлениями и экраном, исправлены выбор интервала и таймер до следующего отчёта, настроена отправка полного статуса прямо в уведомления Android (даже без Telegram), а сверху в «Логах» появился отдельный пункт «Отчёты»."
                ),
                InfoBulletItem(
                    "NABL9 · Актуальная базовая сборка на GitHub",
                    "Последний выложенный релиз на GitHub: выдача прав в 1 нажатие, автозапуск движка при старте и после перезагрузки, защита от усыпления в фоне, безопасная кнопка питания, мгновенный отклик интерфейса (RS) и стабильная работа Happ VPN и Telegram."
                ),
                InfoBulletItem(
                    "Обновление без потери данных",
                    "Устанавливается поверх NABL9 и прошлых сборок с сохранением всех ботов и настроек, сохраняя связь нескольких админов по Bluetooth и Wi-Fi, синхронизацию версий и тихий режим."
                )
            )
        }
    }

    val principleSteps = remember(isEn) {
        if (isEn) {
            listOf(
                "Two-layer Farm core: FarmForegroundService keeps the process alive while Termux supervisor launches the --core loop and a 5-second Watchdog monitoring HEARTBEAT.",
                "Unified filesystem DB: all bots, multi-batches, timers, logs, and recovery counters live in /sdcard/farmvers/database/ (backward-compatible with V2.x).",
                "Zero-internet local bus: Android writes atomic commands to app_cmd_queue/*.cmd and tails app_events.jsonl without needing Telegram connectivity.",
                "Farm ↔ Admin link: Admin connects over Bluetooth RFCOMM or Wi-Fi/VPN TCP, receives live state snapshots, event notifications, and dispatches commands & APK sync.",
                "Doze & crash armor: deviceidle whitelist, oom_score_adj = -1000, PARTIAL_WAKE_LOCK, Happ VPN auto-recovery, and 3-stage relaunch escalation keep cycles running 24/7."
            )
        } else {
            listOf(
                "Двухуровневое ядро на ферме: FarmForegroundService удерживает процесс в фоне, а supervisor в Termux запускает цикл --core и 5-секундный Watchdog по файлу heartbeat.txt.",
                "Единая файловая база данных: боты, батчи, таймеры, логи и счётчики сбоев хранятся в /sdcard/farmvers/database/ с полной совместимостью со структурой V2.x.",
                "Локальная шина без интернета: приложение атомарно передаёт команды скрипту через app_cmd_queue/*.cmd и читает события из app_events.jsonl даже без сети и Telegram.",
                "Связь Ферма ↔ Админ: админский телефон подключается по Bluetooth RFCOMM или Wi-Fi/Tailscale TCP, получает живые снимки состояния, пуши и пересылает команды и APK.",
                "Броня от сна и сбоев: deviceidle whitelist, oom_score_adj = -1000, PARTIAL_WAKE_LOCK, автоподъём Happ VPN и 3-уровневая эскалация рестартов удерживают ферму 24/7."
            )
        }
    }

    fun copyContact(label: String, value: String) {
        clipboard.setText(AnnotatedString(value))
        copiedLabel = label
        Toast.makeText(
            context,
            if (isEn) "Copied $label: $value" else "Скопировано ($label): $value",
            Toast.LENGTH_SHORT
        ).show()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SlideInteractionHost {
            DcsCard(
                theme = theme,
                cornerRadius = 24.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 18.dp)
                    .widthIn(max = 620.dp)
                    .heightIn(max = 760.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header row matching DCS Info Modal + NABL8 · RS badge next to version (shown ONLY in Info modal)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isEn) "ABOUT APPLICATION" else "О ПРОГРАММЕ",
                                color = theme.accent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = "FARM-ROOT 3.03.100",
                                color = theme.text,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "NABL14 · RS",
                                color = theme.text,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Default.Close, null, tint = theme.muted)
                            }
                        }
                    }

                    Text(
                        text = if (isEn) {
                            "FARM-ROOT V3.03.100 (NABL14 · RS) is a dual-device automation platform combining the Termux macro engine with a native Jetpack Compose controller for Farm (root) and Admin (non-root) over Bluetooth and Wi-Fi."
                        } else {
                            "FARM-ROOT V3.03.100 (NABL14 · RS) — единая система автоматизации Telegram-ботов, объединяющая обновлённый движок Termux и нативное Android-приложение для телефона-фермы (root) и админского устройства (без root)."
                        },
                        color = theme.text,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )

                    // Changelog panel vs NABL4
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = theme.surface2,
                        border = BorderStroke(1.dp, theme.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { changelogExpanded = !changelogExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                    Text(
                                        text = if (isEn) {
                                            "What's New in V3.03.100 (NABL14 · RS) vs NABL9 (GitHub)"
                                        } else {
                                            "Что нового в V3.03.100 (NABL14 · RS) vs NABL9 (GitHub)"
                                        },
                                    color = theme.accent,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (changelogExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = theme.accent
                                )
                            }
                            if (changelogExpanded) {
                                changelogItems.forEach { item ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "•",
                                            color = theme.accent,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = buildAnnotatedString {
                                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = theme.text)) {
                                                    append(item.title)
                                                    append(". ")
                                                }
                                                withStyle(SpanStyle(color = theme.muted)) {
                                                    append(item.detail)
                                                }
                                            },
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Principle of operation
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = theme.surface2,
                        border = BorderStroke(1.dp, theme.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = if (isEn) "How It Works" else "Принцип работы",
                                color = theme.accent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.5.sp
                            )
                            principleSteps.forEachIndexed { index, stepText ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "${index + 1}.",
                                        color = theme.accent,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.5.sp
                                    )
                                    Text(
                                        text = stepText,
                                        color = theme.text,
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.5.sp
                                    )
                                }
                            }
                        }
                    }

                    // Dashed disclaimer box matching DCS .info-disclaimer
                    val borderColor = theme.border
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(theme.surface2.copy(alpha = 0.55f))
                            .drawBehind {
                                drawRoundRect(
                                    color = borderColor,
                                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                    style = Stroke(
                                        width = 1.2.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                                    )
                                )
                            }
                            .padding(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = if (isEn) "⚠️ Important Notice" else "⚠️ Важное предупреждение",
                                color = theme.accent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = if (isEn) {
                                    "Intended for personal bot-routine automation only. Do not use to violate service rules or store shared credentials on untrusted devices. Disable battery optimization for both FARM-ROOT and Termux on the Farm phone."
                                } else {
                                    "Программа предназначена только для личной автоматизации рутинных сборов. Не передавайте файл tg_config.txt и пароль P2P-транспорта третьим лицам. На телефоне-ферме обязательно отключите оптимизацию батареи для FARM-ROOT и Termux."
                                },
                                color = theme.muted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    // Device & ROM Profile
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = theme.surface2,
                        border = BorderStroke(1.dp, theme.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isEn) "Device & ROM Profile" else "Система и прошивка",
                                color = theme.accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                            Text("${rom.manufacturer} ${rom.model}", color = theme.text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("Android ${rom.androidVersion} (API ${rom.sdkInt}) · ${rom.family}", color = theme.muted, fontSize = 12.sp)
                        }
                    }

                    // Developer / Contacts card ported from DCS .team-card (Sole creator LKS; no co-creator)
                    Text(
                        text = if (isEn) "👤 Developer & Contacts" else "👤 Разработчик и контакты",
                        color = theme.accent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.5.sp
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = theme.accentSoft,
                        border = BorderStroke(1.dp, theme.accent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = theme.surface,
                                    border = BorderStroke(1.dp, theme.border),
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("👑", fontSize = 26.sp)
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Brush.linearGradient(listOf(theme.accent2, theme.accent)))
                                            .padding(horizontal = 12.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = if (isEn) "FOUNDER · DEVELOPER" else "ОСНОВАТЕЛЬ · РАЗРАБОТЧИК",
                                            color = theme.onAccent,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 10.sp,
                                            letterSpacing = 0.6.sp
                                        )
                                    }
                                    Text(
                                        text = "LKS",
                                        color = theme.text,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 17.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            Text(
                                text = if (isEn) {
                                    "Sole author of FARM-ROOT: Termux automation engine, Android Farm/Admin app, P2P transport, and DCS design."
                                } else {
                                    "Единственный автор проекта: движок фермы, Android-приложение (Ферма + Админ), P2P-транспорт и дизайн DCS."
                                },
                                color = theme.text.copy(alpha = 0.9f),
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    Triple("✈️", "Telegram", "@LKSDMD"),
                                    Triple("📧", "Email", "diamondproto.help@gmail.com"),
                                    Triple("🎵", "TikTok", "@lukaelsv")
                                ).forEach { (emoji, label, value) ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = theme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (copiedLabel == label) theme.accent else theme.border
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { copyContact(label, value) }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(emoji, fontSize = 15.sp)
                                            Text(
                                                text = label,
                                                color = theme.text,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp
                                            )
                                            Text(
                                                text = if (copiedLabel == label) {
                                                    if (isEn) "Copied ✓" else "Скопировано ✓"
                                                } else value,
                                                color = theme.accent,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                textAlign = TextAlign.End,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom .info-version signature
                    Text(
                        text = "Version V3.03.100 (NABL14 · RS) BY LKS",
                        color = theme.accent.copy(alpha = 0.92f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )

                    DcsGlowButton(
                        text = if (isEn) "Close" else "Закрыть",
                        theme = theme,
                        primary = true,
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun rememberDcsGlowPulse(): Float = 1f

val LocalDcsTheme = compositionLocalOf { DcsThemes.all.first() }

class SlideTargetEntry(
    val id: String,
    var layer: Int,
    var enabled: Boolean,
    var isClickable: Boolean,
    var triggerOnSlide: Boolean,
    var boundsInRoot: Rect,
    var onClick: () -> Unit,
    val slidePressed: MutableState<Boolean>,
    val slideTouches: MutableState<List<Offset>>
)

class SlideTargetState {
    val slidePressed: MutableState<Boolean> = mutableStateOf(false)
    val slideTouches: MutableState<List<Offset>> = mutableStateOf(emptyList())
}

@Composable
fun rememberSlideTargetState(): SlideTargetState = remember { SlideTargetState() }

val LocalSlideLayer = compositionLocalOf { 0 }

class SlideInteractionController(private val onSlideEnterTick: () -> Unit = {}) {
    private val targets = linkedMapOf<String, SlideTargetEntry>()
    private val activePointerTracks = mutableMapOf<Long, PointerSlideTrack>()
    @Volatile private var suppressClicksUntilMs = 0L
    @Volatile var minActiveLayer: Int = 0
        private set

    fun updateMinActiveLayer(layer: Int) {
        if (minActiveLayer == layer) return
        minActiveLayer = layer
        val it = activePointerTracks.entries.iterator()
        while (it.hasNext()) {
            val tr = it.next().value
            val startEntry = targets[tr.startTargetId]
            if (startEntry == null || startEntry.layer < minActiveLayer) {
                it.remove()
            }
        }
        refreshEntryVisuals()
    }

    private data class PointerSlideTrack(
        val pointerId: Long,
        val startPos: Offset,
        var currentPos: Offset,
        val startTargetId: String,
        val startLayer: Int,
        var currentTargetId: String?,
        var hasSlidAcross: Boolean = false,
        var cancelledByScroll: Boolean = false
    )

    fun registerOrUpdate(
        id: String,
        layer: Int = 0,
        enabled: Boolean,
        isClickable: Boolean,
        triggerOnSlide: Boolean = true,
        bounds: Rect,
        onClick: () -> Unit,
        state: SlideTargetState
    ) {
        val existing = targets[id]
        if (existing != null) {
            existing.layer = layer
            existing.enabled = enabled
            existing.isClickable = isClickable
            existing.triggerOnSlide = triggerOnSlide
            existing.boundsInRoot = bounds
            existing.onClick = onClick
        } else {
            targets[id] = SlideTargetEntry(
                id, layer, enabled, isClickable, triggerOnSlide, bounds, onClick,
                state.slidePressed, state.slideTouches
            )
        }
    }

    fun unregister(id: String) {
        targets.remove(id)
    }

    fun consumeIfSuppressed(): Boolean {
        return System.currentTimeMillis() < suppressClicksUntilMs
    }

    private fun isVisibleBounds(b: Rect): Boolean {
        return b.width > 4f && b.height > 4f && b.right > 2f && b.bottom > 2f
    }

    private fun sameBox(a: Rect, b: Rect): Boolean {
        return abs(a.left - b.left) < 32f &&
            abs(a.top - b.top) < 32f &&
            abs(a.width - b.width) < 32f &&
            abs(a.height - b.height) < 32f
    }

    private fun sameLogicalTarget(a: SlideTargetEntry?, b: SlideTargetEntry?): Boolean {
        if (a == null || b == null) return false
        return a.id == b.id || sameBox(a.boundsInRoot, b.boundsInRoot)
    }

    private fun hitTestBest(posInRoot: Offset, clickableOnly: Boolean, minLayer: Int = minActiveLayer): SlideTargetEntry? {
        var topLayer = Int.MIN_VALUE
        for (entry in targets.values) {
            if (!entry.enabled) continue
            if (entry.layer < 0 || entry.layer < minLayer) continue
            val b = entry.boundsInRoot
            if (!isVisibleBounds(b) || !b.contains(posInRoot)) continue
            if (entry.layer > topLayer) {
                topLayer = entry.layer
            }
        }
        if (topLayer == Int.MIN_VALUE) return null

        var best: SlideTargetEntry? = null
        var bestArea = Float.MAX_VALUE
        for (entry in targets.values) {
            if (!entry.enabled) continue
            if (entry.layer != topLayer) continue
            if (clickableOnly && !entry.isClickable) continue
            val b = entry.boundsInRoot
            if (!isVisibleBounds(b) || !b.contains(posInRoot)) continue
            val area = b.width * b.height
            if (best == null ||
                area < bestArea - 10f ||
                (abs(area - bestArea) <= 10f && entry.isClickable && !best.isClickable)
            ) {
                best = entry
                bestArea = area
            }
        }
        return best
    }

    private fun refreshEntryVisuals() {
        var hasActiveSlide = false
        for (tr in activePointerTracks.values) {
            if (!tr.cancelledByScroll && tr.hasSlidAcross) {
                hasActiveSlide = true
                break
            }
        }
        if (!hasActiveSlide) {
            for (entry in targets.values) {
                if (entry.slidePressed.value) entry.slidePressed.value = false
                if (entry.slideTouches.value.isNotEmpty()) entry.slideTouches.value = emptyList()
            }
            return
        }
        for (entry in targets.values) {
            if (entry.layer < minActiveLayer) {
                if (entry.slidePressed.value) entry.slidePressed.value = false
                if (entry.slideTouches.value.isNotEmpty()) entry.slideTouches.value = emptyList()
                continue
            }
            var matched: MutableList<Offset>? = null
            for (tr in activePointerTracks.values) {
                if (tr.cancelledByScroll || !tr.hasSlidAcross) continue
                val cur = tr.currentTargetId?.let { targets[it] }
                if (cur != null && sameLogicalTarget(entry, cur)) {
                    val b = entry.boundsInRoot
                    val pt = Offset(
                        (tr.currentPos.x - b.left).coerceIn(0f, b.width),
                        (tr.currentPos.y - b.top).coerceIn(0f, b.height)
                    )
                    if (matched == null) matched = mutableListOf(pt) else matched.add(pt)
                }
            }
            if (matched == null) {
                if (entry.slidePressed.value) entry.slidePressed.value = false
                if (entry.slideTouches.value.isNotEmpty()) entry.slideTouches.value = emptyList()
            } else {
                if (!entry.slidePressed.value) entry.slidePressed.value = true
                entry.slideTouches.value = matched
            }
        }
    }

    fun onPointerDown(pointerId: Long, posInRoot: Offset) {
        suppressClicksUntilMs = 0L
        val hit = hitTestBest(posInRoot, clickableOnly = false, minLayer = minActiveLayer) ?: return
        // Leave left screen-edge gesture free so ModalNavigationDrawer swipe-to-open is never intercepted.
        if (minActiveLayer == 0 && hit.layer == 0 && posInRoot.x < 56f) return
        activePointerTracks[pointerId] = PointerSlideTrack(
            pointerId = pointerId,
            startPos = posInRoot,
            currentPos = posInRoot,
            startTargetId = hit.id,
            startLayer = hit.layer,
            currentTargetId = hit.id,
            hasSlidAcross = false
        )
    }

    fun onPointerMove(pointerId: Long, posInRoot: Offset): Boolean {
        val track = activePointerTracks[pointerId] ?: return false
        if (track.cancelledByScroll) return false

        val dx = abs(posInRoot.x - track.startPos.x)
        val dy = abs(posInRoot.y - track.startPos.y)
        if (!track.hasSlidAcross) {
            if (dy > 16f && dy > dx * 1.15f) {
                track.cancelledByScroll = true
                track.currentTargetId = null
                refreshEntryVisuals()
                return false
            }
            if (dx < 6f && dy < 6f) {
                track.currentPos = posInRoot
                return false
            }
        } else {
            val moveDelta = abs(posInRoot.x - track.currentPos.x) + abs(posInRoot.y - track.currentPos.y)
            if (moveDelta < 4f) return true
        }

        val effectiveMinLayer = maxOf(minActiveLayer, track.startLayer)
        val hit = hitTestBest(posInRoot, clickableOnly = false, minLayer = effectiveMinLayer)
        val startEntry = targets[track.startTargetId]
        val prevEntry = track.currentTargetId?.let { targets[it] }

        if (!track.hasSlidAcross) {
            val crossedToDifferentClickable = hit != null &&
                hit.isClickable &&
                !sameLogicalTarget(hit, startEntry)
            if (crossedToDifferentClickable) {
                track.hasSlidAcross = true
                suppressClicksUntilMs = System.currentTimeMillis() + 180L
                onSlideEnterTick()
            }
        } else if (hit != null && hit.isClickable && !sameLogicalTarget(hit, prevEntry)) {
            onSlideEnterTick()
        }

        track.currentTargetId = hit?.id
        track.currentPos = posInRoot
        if (track.hasSlidAcross) {
            refreshEntryVisuals()
            return true
        }
        return false
    }

    fun onPointerUp(pointerId: Long, posInRoot: Offset, cancelled: Boolean): Boolean {
        val track = activePointerTracks.remove(pointerId) ?: return false
        val wasSlide = !cancelled && !track.cancelledByScroll && track.hasSlidAcross
        val effectiveMinLayer = maxOf(minActiveLayer, track.startLayer)
        val targetHit = if (wasSlide) {
            hitTestBest(posInRoot, clickableOnly = true, minLayer = effectiveMinLayer)
                ?: track.currentTargetId?.let { cid ->
                    targets[cid]?.let { t ->
                        if (t.layer >= effectiveMinLayer && t.isClickable) t
                        else hitTestBest(t.boundsInRoot.center, clickableOnly = true, minLayer = effectiveMinLayer)
                    }
                }
        } else null
        refreshEntryVisuals()
        if (wasSlide) {
            suppressClicksUntilMs = System.currentTimeMillis() + 150L
            if (targetHit != null && targetHit.enabled && targetHit.isClickable && targetHit.triggerOnSlide) {
                targetHit.onClick()
            }
            return true
        }
        return false
    }
}

val LocalSlideController = compositionLocalOf<SlideInteractionController?> { null }
private val slideTargetSeq = java.util.concurrent.atomic.AtomicLong(1L)
private fun nextSlideTargetId(prefix: String): String = "${prefix}_${slideTargetSeq.getAndIncrement()}"

@Composable
fun SlideInteractionHost(
    modifier: Modifier = Modifier,
    minActiveLayer: Int = 0,
    onSlideTick: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    val latestOnTick by rememberUpdatedState(onSlideTick)
    val controller = remember { SlideInteractionController { latestOnTick() } }
    SideEffect { controller.updateMinActiveLayer(minActiveLayer) }
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    CompositionLocalProvider(LocalSlideController provides controller) {
        Box(
            modifier = modifier
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        hostOrigin = coords.boundsInRoot().topLeft
                    }
                }
                .pointerInput(controller) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            for (chg in event.changes) {
                                val rootPos = chg.position + hostOrigin
                                when {
                                    chg.pressed && !chg.previousPressed -> {
                                        controller.onPointerDown(chg.id.value, rootPos)
                                    }
                                    chg.pressed && chg.previousPressed -> {
                                        if (controller.onPointerMove(chg.id.value, rootPos)) {
                                            chg.consume()
                                        }
                                    }
                                    !chg.pressed && chg.previousPressed -> {
                                        if (controller.onPointerUp(chg.id.value, rootPos, chg.isConsumed)) {
                                            chg.consume()
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
            content = content
        )
    }
}

@Composable
fun Modifier.dcsLayerBlocker(layer: Int = LocalSlideLayer.current): Modifier {
    val controller = LocalSlideController.current
    val blockerId = remember { nextSlideTargetId("blk") }
    val dummyState = rememberSlideTargetState()
    val isLayerActive = layer >= 0

    DisposableEffect(controller, blockerId, isLayerActive) {
        if (!isLayerActive) controller?.unregister(blockerId)
        onDispose {
            controller?.unregister(blockerId)
        }
    }

    return this
        .onGloballyPositioned { coords ->
            if (coords.isAttached && isLayerActive) {
                controller?.registerOrUpdate(
                    id = blockerId,
                    layer = layer,
                    enabled = true,
                    isClickable = false,
                    triggerOnSlide = false,
                    bounds = coords.boundsInRoot(),
                    onClick = {},
                    state = dummyState
                )
            } else {
                controller?.unregister(blockerId)
            }
        }
}

@Composable
fun Modifier.dcsSlideClickable(
    enabled: Boolean = true,
    triggerOnSlide: Boolean = true,
    slideState: SlideTargetState = rememberSlideTargetState(),
    showIndication: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val controller = LocalSlideController.current
    val slideLayer = LocalSlideLayer.current
    val targetId = remember { nextSlideTargetId("btn") }
    val latestOnClick by rememberUpdatedState(onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val isLayerActive = slideLayer >= 0

    DisposableEffect(controller, targetId, isLayerActive) {
        if (!isLayerActive) controller?.unregister(targetId)
        onDispose {
            controller?.unregister(targetId)
        }
    }

    return this
        .onGloballyPositioned { coords ->
            if (coords.isAttached && isLayerActive) {
                controller?.registerOrUpdate(targetId, slideLayer, enabled, isClickable = true, triggerOnSlide = triggerOnSlide, coords.boundsInRoot(), { latestOnClick() }, slideState)
            } else {
                controller?.unregister(targetId)
            }
        }
        .clickable(
            interactionSource = interactionSource,
            indication = if (showIndication) LocalIndication.current else null,
            enabled = enabled && isLayerActive
        ) {
            if (isLayerActive && (controller == null || (slideLayer >= controller.minActiveLayer && !controller.consumeIfSuppressed()))) {
                latestOnClick()
            }
        }
}

fun Modifier.dcsUnderGlow(
    color: Color,
    isDark: Boolean,
    cornerRadius: Dp = 16.dp,
    intensity: Float = 1f
): Modifier = if (intensity <= 0.02f) this else this.drawBehind {
    val r = cornerRadius.toPx()
    val baseAlpha = ((if (isDark) 0.24f else 0.18f) * intensity).coerceIn(0f, 0.55f)
    drawRoundRect(
        color = color.copy(alpha = baseAlpha),
        topLeft = Offset(-2.dp.toPx(), 1.5.dp.toPx()),
        size = Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()),
        cornerRadius = CornerRadius(r + 2.5.dp.toPx(), r + 2.5.dp.toPx())
    )
}

class TouchGlowState {
    val touches: MutableState<List<Offset>> = mutableStateOf(emptyList())
    val pressed: MutableState<Boolean> = mutableStateOf(false)
}

@Composable
fun rememberTouchGlowState(): TouchGlowState = remember { TouchGlowState() }

fun Modifier.dcsTrackPointerGlow(
    state: TouchGlowState,
    enabled: Boolean = true
): Modifier = if (!enabled) this else this.pointerInput(enabled) {
    awaitPointerEventScope {
        var lastX = Float.NaN
        var lastY = Float.NaN
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val changes = event.changes
            var hasPressed = false
            val maxW = size.width.toFloat()
            val maxH = size.height.toFloat()
            for (i in changes.indices) {
                val chg = changes[i]
                if (chg.pressed &&
                    chg.position.x in -4f..(maxW + 4f) &&
                    chg.position.y in -4f..(maxH + 4f)
                ) {
                    hasPressed = true
                    break
                }
            }
            if (hasPressed && (event.type == PointerEventType.Press || event.type == PointerEventType.Move)) {
                if (!state.pressed.value) state.pressed.value = true
                if (changes.size == 1) {
                    val pos = changes[0].position
                    if (lastX.isNaN() || abs(pos.x - lastX) + abs(pos.y - lastY) >= 3f) {
                        lastX = pos.x
                        lastY = pos.y
                        state.touches.value = listOf(pos)
                    }
                } else {
                    val pts = ArrayList<Offset>(changes.size)
                    for (i in changes.indices) {
                        if (changes[i].pressed) pts.add(changes[i].position)
                    }
                    state.touches.value = pts
                }
            } else if (!hasPressed || event.type == PointerEventType.Exit) {
                lastX = Float.NaN
                lastY = Float.NaN
                if (state.pressed.value) state.pressed.value = false
                if (state.touches.value.isNotEmpty()) state.touches.value = emptyList()
            }
        }
    }
}

fun Modifier.dcsFingerGlowState(
    touchesState: State<List<Offset>>,
    fallbackTouchesState: State<List<Offset>>? = null,
    glowAlphaState: State<Float>,
    theme: DcsThemeSpec,
    cornerRadius: Dp = 15.dp,
    forceWhite: Boolean = false
): Modifier = this.drawWithContent {
    drawContent()
    val glowAlpha = glowAlphaState.value
    if (glowAlpha <= 0.01f) return@drawWithContent
    val primaryTouches = touchesState.value
    val touches = if (primaryTouches.isNotEmpty()) primaryTouches else (fallbackTouchesState?.value ?: emptyList())
    if (touches.isEmpty()) return@drawWithContent

    val r = cornerRadius.toPx()
    val radius = (maxOf(size.width, size.height) * 0.56f).coerceAtLeast(56.dp.toPx())
    val useDarkStyle = theme.isDark || forceWhite
    val primaryGlow = if (useDarkStyle) Color.White else theme.accent

    for (pos in touches) {
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.42f * glowAlpha),
                    primaryGlow.copy(alpha = (if (useDarkStyle) 0.18f else 0.28f) * glowAlpha),
                    Color.Transparent
                ),
                center = pos,
                radius = radius
            ),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(r, r)
        )
    }
    drawRoundRect(
        color = primaryGlow.copy(alpha = (if (useDarkStyle) 0.55f else 0.65f) * glowAlpha),
        topLeft = Offset.Zero,
        size = size,
        cornerRadius = CornerRadius(r, r),
        style = Stroke(width = 1.6.dp.toPx())
    )
}

/**
 * Reusable slide-aware multitouch glow + press feedback modifier for tiles across all 17 themes.
 */
@Composable
fun Modifier.dcsTileTouchGlow(
    cornerRadius: Dp = 14.dp,
    triggerOnSlide: Boolean = true,
    onClick: (() -> Unit)? = null
): Modifier {
    val theme = LocalDcsTheme.current
    val controller = LocalSlideController.current
    val slideLayer = LocalSlideLayer.current
    val tileId = remember { nextSlideTargetId("tile") }
    val isLayerActive = slideLayer >= 0
    val latestOnClick by rememberUpdatedState(onClick)
    val touchState = rememberTouchGlowState()
    val slideState = rememberSlideTargetState()
    val isPressed by remember {
        derivedStateOf { touchState.pressed.value || slideState.slidePressed.value }
    }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) (if (onClick != null) 0.955f else 0.972f) else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessHigh),
        label = "tile_scale"
    )
    val alphaState = animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 0f,
        animationSpec = tween(durationMillis = if (isPressed) 40 else 160),
        label = "tile_glow"
    )

    DisposableEffect(controller, tileId, isLayerActive) {
        if (!isLayerActive) controller?.unregister(tileId)
        onDispose {
            controller?.unregister(tileId)
        }
    }

    return this
        .onGloballyPositioned { coords ->
            if (coords.isAttached && isLayerActive) {
                val fn = latestOnClick
                controller?.registerOrUpdate(
                    id = tileId,
                    layer = slideLayer,
                    enabled = true,
                    isClickable = fn != null,
                    triggerOnSlide = triggerOnSlide,
                    bounds = coords.boundsInRoot(),
                    onClick = { fn?.invoke() },
                    state = slideState
                )
            } else {
                controller?.unregister(tileId)
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .dcsTrackPointerGlow(touchState, true)
        .dcsFingerGlowState(touchState.touches, slideState.slideTouches, alphaState, theme, cornerRadius = cornerRadius)
        .then(
            if (onClick != null && isLayerActive) {
                Modifier.clickable {
                    if (isLayerActive && (controller == null || (slideLayer >= controller.minActiveLayer && !controller.consumeIfSuppressed()))) {
                        latestOnClick?.invoke()
                    }
                }
            } else {
                Modifier
            }
        )
}

@Composable
fun DcsGlowButton(
    text: String = "",
    theme: DcsThemeSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    accentOverride: Color? = null,
    icon: CosIcon? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
) {
    val touchState = rememberTouchGlowState()
    val slideState = rememberSlideTargetState()
    val pressed by remember(enabled) {
        derivedStateOf { enabled && (touchState.pressed.value || slideState.slidePressed.value) }
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessHigh),
        label = "btn_scale"
    )
    val fingerAlphaState = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (pressed) 40 else 160),
        label = "btn_finger_glow"
    )

    val baseAccent = accentOverride ?: theme.accent
    val bgBrush = if (primary) {
        Brush.verticalGradient(listOf(baseAccent, if (accentOverride != null) baseAccent.copy(alpha = 0.85f) else theme.accent2))
    } else {
        Brush.verticalGradient(listOf(theme.surface2, theme.surface))
    }
    val txtColor = if (primary) {
        if (accentOverride != null) Color.White else theme.onAccent
    } else {
        theme.text
    }
    val borderColor = if (primary) {
        Color.White.copy(alpha = if (theme.isDark) 0.24f else 0.34f)
    } else {
        baseAccent.copy(alpha = if (theme.isDark) 0.38f else 0.28f)
    }
    val glowMult = (if (primary) 0.85f else 0.45f) * (if (enabled) 1f else 0.25f)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .dcsUnderGlow(baseAccent, theme.isDark, cornerRadius = 15.dp, intensity = glowMult)
            .clip(RoundedCornerShape(15.dp))
            .background(bgBrush)
            .border(1.dp, borderColor, RoundedCornerShape(15.dp))
            .dcsTrackPointerGlow(touchState, enabled)
            .dcsFingerGlowState(touchState.touches, slideState.slideTouches, fingerAlphaState, theme, cornerRadius = 15.dp, forceWhite = primary)
            .alpha(if (enabled) 1f else 0.55f)
            .dcsSlideClickable(enabled = enabled, slideState = slideState, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (text.isNotEmpty() && icon != null) 7.dp else 0.dp)
        ) {
            if (icon != null) {
                ColorOsIconBadge(icon = icon, size = 20.dp)
            }
            if (text.isNotEmpty()) {
                Text(
                    text = text,
                    color = txtColor,
                    fontWeight = if (primary) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun DcsGlowChip(
    text: String,
    selected: Boolean,
    theme: DcsThemeSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: CosIcon? = null,
    enableSlideAndGlow: Boolean = true
) {
    val touchState = rememberTouchGlowState()
    val slideState = rememberSlideTargetState()
    val pressed by remember(enableSlideAndGlow) {
        derivedStateOf { enableSlideAndGlow && (touchState.pressed.value || slideState.slidePressed.value) }
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessHigh),
        label = "chip_scale"
    )
    val fingerAlphaState = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (pressed) 40 else 160),
        label = "chip_finger_glow"
    )

    val bgColor = if (selected) {
        if (theme.isDark) theme.accent.copy(alpha = 0.28f) else theme.accentSoft
    } else {
        theme.surface2
    }
    val borderColor = if (selected) theme.accent else theme.border
    val textColor = if (selected) {
        if (theme.isDark) theme.text else theme.accent2
    } else {
        theme.text
    }
    Box(
        modifier = modifier
            .heightIn(min = 42.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .dcsUnderGlow(
                color = if (selected) theme.accent else theme.accent.copy(alpha = 0.45f),
                isDark = theme.isDark,
                cornerRadius = 14.dp,
                intensity = if (selected) 0.78f else 0.28f
            )
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(if (selected) 1.4.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .then(
                if (enableSlideAndGlow) {
                    Modifier
                        .dcsTrackPointerGlow(touchState, true)
                        .dcsFingerGlowState(touchState.touches, slideState.slideTouches, fingerAlphaState, theme, cornerRadius = 14.dp)
                        .dcsSlideClickable(enabled = true, slideState = slideState, onClick = onClick)
                } else {
                    Modifier.clickable(onClick = onClick)
                }
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                ColorOsIconBadge(icon = icon, size = 18.dp)
            }
            Text(
                text = text,
                color = textColor,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DcsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    theme: DcsThemeSpec,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }
    val touchState = rememberTouchGlowState()
    val pressed = touchState.pressed.value
    val fingerAlphaState = animateFloatAsState(
        targetValue = if (pressed) 0.92f else 0f,
        animationSpec = tween(durationMillis = if (pressed) 75 else 220),
        label = "tf_finger_glow"
    )
    val borderColor by animateColorAsState(
        targetValue = if (focused) theme.accent else theme.border,
        label = "tf_border"
    )
    val glowIntensity = if (focused) 0.72f else (if (theme.isDark) 0.35f else 0.22f)

    Box(
        modifier = modifier
            .dcsUnderGlow(
                color = if (focused) theme.accent else if (theme.isDark) theme.accent2 else theme.accent.copy(alpha = 0.6f),
                isDark = theme.isDark,
                cornerRadius = 16.dp,
                intensity = glowIntensity
            )
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (focused) theme.surface else theme.surface2,
                        theme.surface2
                    )
                )
            )
            .border(if (focused) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .dcsTrackPointerGlow(touchState, true)
            .dcsFingerGlowState(touchState.touches, null, fingerAlphaState, theme, cornerRadius = 16.dp)
            .clickable(interactionSource = interactionSource, indication = null) {
                focusRequester.requestFocus()
            }
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                color = if (focused) theme.accent else theme.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Box(modifier = Modifier.fillMaxWidth()) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        color = theme.muted.copy(alpha = 0.6f),
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    visualTransformation = visualTransformation,
                    cursorBrush = SolidColor(theme.accent),
                    textStyle = TextStyle(
                        color = theme.text,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { focused = it.isFocused }
                )
            }
        }
    }
}

