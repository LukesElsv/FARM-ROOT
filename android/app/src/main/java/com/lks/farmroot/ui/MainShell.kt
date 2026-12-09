package com.lks.farmroot.ui

import android.app.Activity
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import com.lks.farmroot.core.*
import com.lks.farmroot.service.FarmRuntimeBus
import com.lks.farmroot.theme.DcsThemeSpec
import com.lks.farmroot.theme.DcsThemes
import kotlinx.coroutines.launch

@Composable
fun MainShell(vm: FarmViewModel) {
    val settings by vm.uiSettings.collectAsState()
    val snapshot by vm.snapshot.collectAsState()
    val linkStatus by vm.linkStatus.collectAsState()
    val popups by vm.activePopups.collectAsState()
    val busyText by vm.busyText.collectAsState()

    val theme = remember(settings.themeId) { DcsThemes.byId(settings.themeId) }
    val isEn = settings.language == AppLanguage.EN

    val view = LocalView.current
    val cfg = LocalConfiguration.current
    val isLandscape = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE || cfg.screenWidthDp > cfg.screenHeightDp + 100
    val pendingSync by FarmRuntimeBus.pendingVersionSync.collectAsState()
    val pendingAdminJoin by FarmRuntimeBus.pendingAdminJoin.collectAsState()
    val connectedAdmins by FarmRuntimeBus.connectedAdmins.collectAsState()
    val syncProgress by FarmRuntimeBus.syncProgress.collectAsState()
    val keepScreenOnForSync = syncProgress.active
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !theme.isDark
                controller.isAppearanceLightNavigationBars = !theme.isDark
            }
        }
        DisposableEffect(view, keepScreenOnForSync) {
            val window = (view.context as? Activity)?.window
            if (keepScreenOnForSync) {
                window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            onDispose {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var showInfoModal by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    BackHandler(enabled = drawerState.isOpen || showInfoModal || currentTab != AppTab.DASHBOARD) {
        when {
            showInfoModal -> {
                vm.logUiNavigation("InfoModal closed (Back)")
                showInfoModal = false
            }
            drawerState.isOpen -> {
                vm.logUiNavigation("Drawer closed (Back)")
                scope.launch { drawerState.close() }
            }
            currentTab != AppTab.DASHBOARD -> {
                vm.logUiNavigation("Tab ${currentTab.name} -> DASHBOARD (Back)")
                currentTab = AppTab.DASHBOARD
            }
        }
    }

    val themeColorScheme = remember(theme) {
        if (theme.isDark) {
            darkColorScheme(
                primary = theme.accent,
                onPrimary = theme.onAccent,
                secondary = theme.accent,
                onSecondary = theme.onAccent,
                secondaryContainer = theme.accentSoft,
                onSecondaryContainer = theme.text,
                background = theme.bg,
                onBackground = theme.text,
                surface = theme.surface,
                onSurface = theme.text,
                surfaceVariant = theme.surface2,
                onSurfaceVariant = theme.muted,
                outline = theme.border
            )
        } else {
            lightColorScheme(
                primary = theme.accent,
                onPrimary = theme.onAccent,
                secondary = theme.accent,
                onSecondary = theme.onAccent,
                secondaryContainer = theme.accentSoft,
                onSecondaryContainer = theme.text,
                background = theme.bg,
                onBackground = theme.text,
                surface = theme.surface,
                onSurface = theme.text,
                surfaceVariant = theme.surface2,
                onSurfaceVariant = theme.muted,
                outline = theme.border
            )
        }
    }

    val drawerOverlayActive = drawerState.currentValue != DrawerValue.Closed ||
        drawerState.targetValue != DrawerValue.Closed ||
        drawerState.isOpen
    val modalOverlayActive = busyText != null ||
        pendingSync != null ||
        syncProgress.active ||
        pendingAdminJoin != null ||
        showInfoModal
    val minActiveSlideLayer = when {
        modalOverlayActive -> 3
        drawerOverlayActive -> 2
        else -> 0
    }

    MaterialTheme(colorScheme = themeColorScheme) {
    CompositionLocalProvider(LocalDcsTheme provides theme) {
    SlideInteractionHost(
        minActiveLayer = minActiveSlideLayer,
        onSlideTick = { vm.haptics.slideTick() }
    ) {
    DcsBackground(theme = theme, powerSave = settings.powerSave) {
        if (!settings.onboardingDone || settings.role == DeviceRole.UNSET) {
            Box(modifier = Modifier.fillMaxSize()) {
                OnboardingScreen(vm = vm, theme = theme)
                Box(modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding()) {
                    PopupOverlay(
                        popups = popups,
                        adminDisconnected = false,
                        isFarm = false,
                        isEn = isEn,
                        onDismissPopup = { vm.dismissPopup(it) },
                        onResumeLocally = {}
                    )
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    CompositionLocalProvider(LocalSlideLayer provides 2) {
                        DcsDrawerContent(
                            theme = theme,
                            settings = settings,
                            hasVibrator = vm.haptics.hasVibrator(),
                            onSelectTheme = { vm.setTheme(it) },
                            onToggleHaptics = { vm.setHapticsEnabled(it) },
                            onChangeHapticsIntensity = { vm.setHapticsIntensity(it) },
                            onPreviewHapticsIntensity = { vm.previewHapticsIntensity(it) },
                            onTestHaptics = { vm.testHaptics() },
                            onTogglePowerSave = { vm.setPowerSave(it) },
                            onSelectLanguage = { vm.setLanguage(it) },
                            onClose = { scope.launch { drawerState.close() } }
                        )
                    }
                }
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (isLandscape) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .displayCutoutPadding()
                        ) {
                            LandscapeSidebarRail(
                                theme = theme,
                                isEn = isEn,
                                isFarm = settings.role == DeviceRole.FARM,
                                connected = linkStatus.connected,
                                adminsCount = connectedAdmins.size,
                                currentTab = currentTab,
                                botsCount = snapshot.bots.size,
                                eventsCount = snapshot.events.count { it.severity == Severity.CRITICAL || it.severity == Severity.HIGH },
                                onOpenDrawer = {
                                    vm.haptics.play(HapticPattern.DRAWER)
                                    vm.logUiNavigation("Drawer opened")
                                    scope.launch { drawerState.open() }
                                },
                                onOpenInfo = {
                                    vm.haptics.play(HapticPattern.TAP)
                                    vm.logUiNavigation("InfoModal opened")
                                    showInfoModal = true
                                },
                                onSelectTab = { tab ->
                                    if (tab != currentTab) {
                                        vm.logUiNavigation("Tab ${currentTab.name} -> ${tab.name}")
                                    }
                                    currentTab = tab
                                    vm.haptics.play(HapticPattern.TAP)
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(theme.border)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                TabHostContent(
                                    currentTab = currentTab,
                                    vm = vm,
                                    theme = theme,
                                    settings = settings,
                                    snapshot = snapshot,
                                    linkStatus = linkStatus,
                                    onOpenTab = { tab ->
                                        if (tab != currentTab) {
                                            vm.logUiNavigation("Tab ${currentTab.name} -> ${tab.name} (Quick)")
                                        }
                                        currentTab = tab
                                    }
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .padding(top = 6.dp, end = 12.dp)
                        ) {
                            CompositionLocalProvider(LocalSlideLayer provides 1) {
                                PopupOverlay(
                                    popups = popups,
                                    adminDisconnected = snapshot.adminDisconnected,
                                    isFarm = settings.role == DeviceRole.FARM,
                                    isEn = isEn,
                                    onDismissPopup = { vm.dismissPopup(it) },
                                    onResumeLocally = { vm.sendAction("resume") }
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                        ) {
                            // Top Header Bar (DCS style + SukiSU version pill)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .dcsTileTouchGlow(14.dp) {
                                            vm.haptics.play(HapticPattern.DRAWER)
                                            vm.logUiNavigation("Drawer opened")
                                            scope.launch { drawerState.open() }
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = theme.surface,
                                    border = BorderStroke(1.dp, theme.border),
                                    shadowElevation = 2.dp
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Menu, contentDescription = "Menu", tint = theme.text)
                                    }
                                }

                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "FARM-ROOT",
                                        color = theme.text,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 19.sp,
                                        letterSpacing = 0.2.sp
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = theme.accentSoft,
                                        border = BorderStroke(1.dp, theme.border)
                                    ) {
                                        Text(
                                            text = "3.03.100",
                                            color = theme.accent,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                // Info button ("i" from DCS)
                                Surface(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .dcsTileTouchGlow(14.dp) {
                                            vm.haptics.play(HapticPattern.TAP)
                                            vm.logUiNavigation("InfoModal opened")
                                            showInfoModal = true
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = theme.surface,
                                    border = BorderStroke(1.dp, theme.border),
                                    shadowElevation = 2.dp
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("i", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                    }
                                }
                            }

                            // Main screen content (keeps visited tabs alive with zero re-composition lag)
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                TabHostContent(
                                    currentTab = currentTab,
                                    vm = vm,
                                    theme = theme,
                                    settings = settings,
                                    snapshot = snapshot,
                                    linkStatus = linkStatus,
                                    onOpenTab = { tab ->
                                        if (tab != currentTab) {
                                            vm.logUiNavigation("Tab ${currentTab.name} -> ${tab.name} (Quick)")
                                        }
                                        currentTab = tab
                                    }
                                )
                            }
                        }

                        // Top Disappearing Color-Coded Popups + Admin Disconnect Red Banner (Layer 1)
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = 62.dp)
                        ) {
                            CompositionLocalProvider(LocalSlideLayer provides 1) {
                                PopupOverlay(
                                    popups = popups,
                                    adminDisconnected = snapshot.adminDisconnected,
                                    isFarm = settings.role == DeviceRole.FARM,
                                    isEn = isEn,
                                    onDismissPopup = { vm.dismissPopup(it) },
                                    onResumeLocally = { vm.sendAction("resume") }
                                )
                            }
                        }

                        // SukiSU-Style Floating Pill Bottom Navigation Dock (Isolated Sandwich Layer 1)
                        CompositionLocalProvider(LocalSlideLayer provides 1) {
                            FloatingPillNavBar(
                                theme = theme,
                                currentTab = currentTab,
                                isEn = isEn,
                                botsCount = snapshot.bots.size,
                                eventsCount = snapshot.events.count { it.severity == Severity.CRITICAL || it.severity == Severity.HIGH },
                                onSelect = { tab ->
                                    if (tab != currentTab) {
                                        vm.logUiNavigation("Tab ${currentTab.name} -> ${tab.name}")
                                    }
                                    currentTab = tab
                                    vm.haptics.play(HapticPattern.TAP)
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }

        if (busyText != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                contentAlignment = Alignment.Center
            ) {
                DcsCard(theme = theme, cornerRadius = 20.dp) {
                    Row(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = theme.accent, modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                        Text(busyText.orEmpty(), color = theme.text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }

        if (pendingSync != null) {
            val offer = pendingSync!!
            val apkMb = String.format(java.util.Locale.US, "%.1f", offer.apkSizeBytes / (1024f * 1024f))
            Dialog(onDismissRequest = { vm.respondPeerVersionSync(offer, accepted = false) }) {
                DcsCard(theme = theme, cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = if (isEn) "Version Sync Request" else "Синхронизация версий",
                            color = theme.text,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = if (isEn) {
                                "From ${offer.fromRoleLabel}: App ${offer.appVersion} (${apkMb} MB) & Script ${offer.scriptVersion}."
                            } else {
                                "От стороны «${offer.fromRoleLabel}» получено предложение обновить приложение и скрипт до версии:"
                            },
                            color = theme.muted,
                            fontSize = 13.sp
                        )
                        Surface(shape = RoundedCornerShape(14.dp), color = theme.surface2, border = BorderStroke(1.dp, theme.border)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Приложение: ${offer.appVersion} (#${offer.appVersionCode}, $apkMb МБ)", color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("Скрипт: ${offer.scriptVersion}", color = theme.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            DcsGlowButton(
                                text = if (isEn) "Cancel" else "Отменить",
                                theme = theme,
                                primary = false,
                                onClick = { vm.respondPeerVersionSync(offer, accepted = false) },
                                modifier = Modifier.weight(1f)
                            )
                            DcsGlowButton(
                                text = if (isEn) "Accept" else "Принять",
                                theme = theme,
                                primary = true,
                                onClick = { vm.respondPeerVersionSync(offer, accepted = true) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        } else if (syncProgress.active) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                DcsCard(theme = theme, cornerRadius = 20.dp, modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth()) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(syncProgress.label, color = theme.text, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        LinearProgressIndicator(
                            progress = { (syncProgress.percent.coerceIn(0, 100)) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = theme.accent,
                            trackColor = theme.border
                        )
                    }
                }
            }
        }

        if (pendingAdminJoin != null) {
            val joinReq = pendingAdminJoin!!
            var rememberDevice by remember(joinReq.requestId) { mutableStateOf(false) }
            Dialog(onDismissRequest = { vm.respondPendingAdminJoin(joinReq.requestId, accepted = false) }) {
                DcsCard(theme = theme, cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (isEn) "Admin Connection Request" else "Запрос подключения админа",
                            color = theme.text,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.5.sp
                        )
                        Surface(shape = RoundedCornerShape(14.dp), color = theme.surface2, border = BorderStroke(1.dp, theme.border)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${if (joinReq.isDesktop) "💻" else "📱"} ${joinReq.deviceName}",
                                    color = theme.text,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "${joinReq.transportLabel} · ${joinReq.endpoint}",
                                    color = theme.accent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (joinReq.romLine.isNotBlank()) {
                                    Text(joinReq.romLine, color = theme.muted, fontSize = 11.5.sp)
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { rememberDevice = !rememberDevice }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(checked = rememberDevice, onCheckedChange = { rememberDevice = it })
                            Text(
                                text = if (isEn) "Trust until manually disconnected" else "Запомнить до принудительного отключения",
                                color = theme.text,
                                fontSize = 12.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            DcsGlowButton(
                                text = if (isEn) "Decline" else "Отклонить",
                                theme = theme,
                                primary = false,
                                onClick = { vm.respondPendingAdminJoin(joinReq.requestId, accepted = false) },
                                modifier = Modifier.weight(1f)
                            )
                            DcsGlowButton(
                                text = if (isEn) "Allow" else "Принять",
                                theme = theme,
                                primary = true,
                                onClick = { vm.respondPendingAdminJoin(joinReq.requestId, accepted = true, rememberDevice = rememberDevice) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (showInfoModal) {
            InfoModalDialog(
                theme = theme,
                rom = vm.romProfile,
                isEn = isEn,
                onDismiss = { showInfoModal = false }
            )
        }
    }
    }
    }
    }
}

@Composable
private fun LandscapeSidebarRail(
    theme: DcsThemeSpec,
    isEn: Boolean,
    isFarm: Boolean,
    connected: Boolean,
    adminsCount: Int,
    currentTab: AppTab,
    botsCount: Int,
    eventsCount: Int,
    onOpenDrawer: () -> Unit,
    onOpenInfo: () -> Unit,
    onSelectTab: (AppTab) -> Unit
) {
    data class NavItem(val tab: AppTab, val label: String, val icon: CosIcon, val badge: Int)
    val items = listOf(
        NavItem(AppTab.DASHBOARD, if (isEn) "Home" else "Панель", CosIcon.HOME, 0),
        NavItem(AppTab.BOTS, if (isEn) "Bots" else "Боты", CosIcon.BOTS, botsCount),
        NavItem(AppTab.LOGS, if (isEn) "Logs" else "Логи", CosIcon.LOGS, eventsCount),
        NavItem(AppTab.SYSTEM, if (isEn) "System" else "Система", CosIcon.SETTINGS, 0)
    )

    Column(
        modifier = Modifier
            .width(214.dp)
            .fillMaxHeight()
            .background(theme.surface.copy(alpha = 0.88f))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Compact header inside left WhatsApp-style rail
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                modifier = Modifier
                    .size(34.dp)
                    .dcsTileTouchGlow(10.dp, onClick = onOpenDrawer),
                shape = RoundedCornerShape(10.dp),
                color = theme.surface2,
                border = BorderStroke(1.dp, theme.border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Menu, contentDescription = "Menu", tint = theme.text, modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("FARM-ROOT", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 13.5.sp, maxLines = 1)
                Text("v3.03.100", color = theme.accent, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
            Surface(
                modifier = Modifier
                    .size(34.dp)
                    .dcsTileTouchGlow(10.dp, onClick = onOpenInfo),
                shape = RoundedCornerShape(10.dp),
                color = theme.surface2,
                border = BorderStroke(1.dp, theme.border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("i", color = theme.text, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
            }
        }

        // Compact role + connection status pill
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = theme.surface2,
            border = BorderStroke(1.dp, theme.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (isFarm) {
                    if (isEn) "🌾 Farm · $adminsCount admin(s)" else "🌾 Ферма · адм.: $adminsCount"
                } else {
                    val st = if (connected) (if (isEn) "Online" else "В сети") else (if (isEn) "Offline" else "Нет связи")
                    if (isEn) "🎛 Admin · $st" else "🎛 Админ · $st"
                },
                color = if (connected || (isFarm && adminsCount > 0)) theme.accent else theme.muted,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                maxLines = 1
            )
        }

        HorizontalDivider(color = theme.border)

        items.forEach { item ->
            val active = currentTab == item.tab
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .dcsTileTouchGlow(14.dp) { onSelectTab(item.tab) },
                shape = RoundedCornerShape(14.dp),
                color = if (active) theme.accentSoft else Color.Transparent,
                border = if (active) BorderStroke(1.2.dp, theme.accent) else BorderStroke(1.dp, theme.border.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ColorOsIconBadge(
                        icon = item.icon,
                        size = 22.dp,
                        modifier = Modifier.alpha(if (active) 1f else 0.78f)
                    )
                    Text(
                        text = item.label,
                        color = if (active) theme.accent else theme.text,
                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    if (item.badge > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) theme.accent else theme.surface2)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (item.badge > 99) "99+" else item.badge.toString(),
                                color = if (active) theme.onAccent else theme.muted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingPillNavBar(
    theme: DcsThemeSpec,
    currentTab: AppTab,
    isEn: Boolean,
    botsCount: Int,
    eventsCount: Int,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    data class NavItem(val tab: AppTab, val label: String, val icon: CosIcon, val badge: Int)
    val items = listOf(
        NavItem(AppTab.DASHBOARD, if (isEn) "Home" else "Панель", CosIcon.HOME, 0),
        NavItem(AppTab.BOTS, if (isEn) "Bots" else "Боты", CosIcon.BOTS, botsCount),
        NavItem(AppTab.LOGS, if (isEn) "Logs" else "Логи", CosIcon.LOGS, eventsCount),
        NavItem(AppTab.SYSTEM, if (isEn) "System" else "Система", CosIcon.SETTINGS, 0)
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .dcsLayerBlocker(layer = 1)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {},
        shape = RoundedCornerShape(32.dp),
        color = theme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, theme.border),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                key(item.tab) {
                    val active = currentTab == item.tab
                    val slideState = rememberSlideTargetState()
                    val touchState = rememberTouchGlowState()
                    val pressed by remember {
                        derivedStateOf { touchState.pressed.value || slideState.slidePressed.value }
                    }
                    val fingerAlphaState = androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (pressed) 0.95f else 0f,
                        animationSpec = androidx.compose.animation.core.tween(if (pressed) 60 else 160),
                        label = "nav_glow"
                    )
                    val navScale by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (pressed) 0.93f else 1f,
                        animationSpec = androidx.compose.animation.core.tween(80),
                        label = "nav_scale"
                    )
                    val bg by animateColorAsState(
                        targetValue = if (active) theme.accentSoft else Color.Transparent,
                        animationSpec = androidx.compose.animation.core.tween(110),
                        label = "nav_bg"
                    )
                    Surface(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = navScale
                                scaleY = navScale
                            }
                            .clip(RoundedCornerShape(24.dp))
                            .dcsTrackPointerGlow(touchState, true)
                            .dcsFingerGlowState(touchState.touches, slideState.slideTouches, fingerAlphaState, theme, cornerRadius = 24.dp)
                            .dcsSlideClickable(
                                enabled = true,
                                triggerOnSlide = true,
                                slideState = slideState,
                                showIndication = false
                            ) { onSelect(item.tab) },
                        shape = RoundedCornerShape(24.dp),
                        color = bg
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (active) 16.dp else 14.dp,
                                vertical = 10.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box {
                                ColorOsIconBadge(
                                    icon = item.icon,
                                    size = 24.dp,
                                    modifier = Modifier.alpha(if (active) 1f else 0.72f)
                                )
                                if (item.badge > 0 && !active) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 5.dp, y = (-3).dp)
                                            .size(15.dp)
                                            .clip(CircleShape)
                                            .background(theme.accent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (item.badge > 9) "9+" else item.badge.toString(),
                                            color = theme.onAccent,
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                            if (active) {
                                Text(
                                    text = item.label,
                                    color = theme.accent,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1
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
private fun TabHostContent(
    currentTab: AppTab,
    vm: FarmViewModel,
    theme: DcsThemeSpec,
    settings: UiSettingsState,
    snapshot: FarmSnapshot,
    linkStatus: com.lks.farmroot.service.LinkStatus,
    onOpenTab: (AppTab) -> Unit
) {
    val visitedTabs = remember { mutableStateListOf(AppTab.DASHBOARD) }
    val alreadyVisited = visitedTabs.contains(currentTab)
    SideEffect {
        if (!visitedTabs.contains(currentTab)) {
            visitedTabs.add(currentTab)
        }
    }
    val tabsToCompose = remember(visitedTabs.size, currentTab) {
        if (alreadyVisited) visitedTabs.toList() else visitedTabs + currentTab
    }
    Box(modifier = Modifier.fillMaxSize()) {
        tabsToCompose.forEach { tab ->
            key(tab) {
                val active = tab == currentTab
                CompositionLocalProvider(LocalSlideLayer provides if (active) 0 else -10) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (active) 1f else 0f)
                            .pointerInput(active) {
                                if (!active) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            }
                            .layout { measurable, constraints ->
                                if (active) {
                                    val placeable = measurable.measure(constraints)
                                    layout(placeable.width, placeable.height) {
                                        placeable.place(0, 0)
                                    }
                                } else {
                                    layout(0, 0) {}
                                }
                            }
                    ) {
                        when (tab) {
                            AppTab.DASHBOARD -> DashboardScreen(
                                vm = vm,
                                theme = theme,
                                settings = settings,
                                snapshot = snapshot,
                                linkStatus = linkStatus,
                                onOpenTab = onOpenTab
                            )
                            AppTab.BOTS -> BotsScreen(
                                vm = vm,
                                theme = theme,
                                settings = settings,
                                snapshot = snapshot
                            )
                            AppTab.LOGS -> LogsScreen(
                                vm = vm,
                                theme = theme,
                                settings = settings,
                                snapshot = snapshot
                            )
                            AppTab.SYSTEM -> SystemScreen(
                                vm = vm,
                                theme = theme,
                                settings = settings,
                                snapshot = snapshot
                            )
                        }
                    }
                }
            }
        }
    }
}

