package com.lks.farmroot.ui

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lks.farmroot.core.*
import com.lks.farmroot.data.FarmPaths
import com.lks.farmroot.data.FarmStorage
import com.lks.farmroot.service.FarmForegroundService
import com.lks.farmroot.service.FarmRuntimeBus
import com.lks.farmroot.service.LinkStatus
import com.lks.farmroot.service.PopupMessage
import com.lks.farmroot.transport.FarmServerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONObject

@Immutable
data class UiSettingsState(
    val role: DeviceRole = DeviceRole.UNSET,
    val onboardingDone: Boolean = false,
    val transport: TransportType = TransportType.BLUETOOTH,
    val hasPassword: Boolean = false,
    val wifiHost: String = "",
    val wifiPort: Int = 30310,
    val btAddress: String = "",
    val btName: String = "",
    val themeId: String = "theme-cream",
    val hapticEnabled: Boolean = true,
    val hapticIntensity: Int = 70,
    val powerSave: Boolean = false,
    val language: AppLanguage = AppLanguage.RU,
    val notifySystemEnabled: Boolean = true,
    val bootAutostartEnabled: Boolean = true,
    val bootAutostartDelaySec: Int = 10,
    val osBrainMode: OsBrainMode = OsBrainMode.AUTO,
    val effectiveOsBrain: OsBrainMode = OsBrainMode.AOSP
)

class FarmViewModel(application: Application) : AndroidViewModel(application) {
    private val appCtx = application.applicationContext
    val prefs = AppPrefs(appCtx)
    val haptics = HapticsEngine(appCtx, prefs)
    val storage = FarmStorage(appCtx, prefs)
    val romProfile: RomProfile = RomOptimizer.detect()

    private val _uiSettings = MutableStateFlow(readUiSettings())
    val uiSettings: StateFlow<UiSettingsState> = _uiSettings.asStateFlow()

    val snapshot = FarmRuntimeBus.snapshot
    val linkStatus = FarmRuntimeBus.linkStatus

    private val _activePopups = MutableStateFlow<List<PopupMessage>>(emptyList())
    val activePopups: StateFlow<List<PopupMessage>> = _activePopups.asStateFlow()

    private val _permissions = MutableStateFlow<List<PermissionStatusItem>>(emptyList())
    val permissions: StateFlow<List<PermissionStatusItem>> = _permissions.asStateFlow()

    private val _channelStates = MutableStateFlow<List<NotificationChannelState>>(emptyList())
    val channelStates: StateFlow<List<NotificationChannelState>> = _channelStates.asStateFlow()

    private val _discoveredWifi = MutableStateFlow<List<DiscoveredFarmHost>>(emptyList())
    val discoveredWifi: StateFlow<List<DiscoveredFarmHost>> = _discoveredWifi.asStateFlow()

    private val _pairedBt = MutableStateFlow<List<BtDeviceOption>>(emptyList())
    val pairedBt: StateFlow<List<BtDeviceOption>> = _pairedBt.asStateFlow()

    private val _busyText = MutableStateFlow<String?>(null)
    val busyText: StateFlow<String?> = _busyText.asStateFlow()

    private val _depLog = MutableStateFlow("")
    val depLog: StateFlow<String> = _depLog.asStateFlow()

    private val _localRootCheck = MutableStateFlow<Pair<Boolean, String>?>(null)
    val localRootCheck: StateFlow<Pair<Boolean, String>?> = _localRootCheck.asStateFlow()

    private val heroTapWindowMs = ArrayDeque<Long>()

    val alogsEnabled: StateFlow<Boolean> = ALogger.enabledFlow
    val alogsText: StateFlow<String> = ALogger.textFlow

    val farmFilesDetected: Boolean get() = FarmPaths.detectFarmFilesExist()

    init {
        ALogger.init(appCtx, prefs.alogsEnabled)
        if (prefs.onboardingDone && prefs.role != DeviceRole.UNSET) {
            FarmForegroundService.start(appCtx)
        }
        refreshLocalPermissionsAndChannels()

        viewModelScope.launch {
            FarmRuntimeBus.popups.collect { popup ->
                _activePopups.update { (it + popup).takeLast(4) }
                launch {
                    delay(3000L)
                    _activePopups.update { list ->
                        list.map { if (it.id == popup.id) it.copy(exiting = true) else it }
                    }
                    delay(280L)
                    _activePopups.update { list -> list.filterNot { it.id == popup.id } }
                }
            }
        }

        // Local snapshot refresh when service hasn't populated yet or in onboarding
        viewModelScope.launch(Dispatchers.IO) {
            if (prefs.role == DeviceRole.FARM) {
                val ip = FarmServerManager.getLocalIpAddress()
                FarmRuntimeBus.snapshot.value = storage.buildSnapshot(false, ip, 30310)
            }
        }
    }

    private fun readUiSettings(): UiSettingsState = UiSettingsState(
        role = prefs.role,
        onboardingDone = prefs.onboardingDone,
        transport = prefs.transport,
        hasPassword = prefs.hasPassword(),
        wifiHost = prefs.wifiHost,
        wifiPort = prefs.wifiPort,
        btAddress = prefs.btDeviceAddress,
        btName = prefs.btDeviceName,
        themeId = prefs.themeId,
        hapticEnabled = prefs.hapticEnabled,
        hapticIntensity = prefs.hapticIntensity,
        powerSave = prefs.powerSave,
        language = prefs.language,
        notifySystemEnabled = prefs.notifySystemEnabled,
        bootAutostartEnabled = prefs.bootAutostartEnabled,
        bootAutostartDelaySec = prefs.bootAutostartDelaySec,
        osBrainMode = prefs.osBrainMode,
        effectiveOsBrain = prefs.effectiveOsBrain()
    )

    private fun syncUiSettings() {
        _uiSettings.value = readUiSettings()
    }

    fun dismissPopup(id: Long) {
        _activePopups.update { list ->
            list.map { if (it.id == id) it.copy(exiting = true) else it }
        }
        viewModelScope.launch {
            delay(240L)
            _activePopups.update { it.filterNot { p -> p.id == id } }
        }
    }

    fun showLocalPopup(severity: Severity, code: String, title: String, message: String) {
        val ev = FarmEvent(
            id = System.nanoTime(),
            tsEpoch = System.currentTimeMillis() / 1000L,
            severity = severity,
            code = code,
            title = title,
            message = message
        )
        FarmRuntimeBus.emitPopup(ev)
    }

    fun refreshLocalPermissionsAndChannels() {
        viewModelScope.launch(Dispatchers.IO) {
            val role = if (prefs.role == DeviceRole.UNSET) {
                if (farmFilesDetected) DeviceRole.FARM else DeviceRole.ADMIN
            } else prefs.role
            _permissions.value = PermissionHelper.getChecklist(appCtx, role)
            _channelStates.value = NotificationHelper.readChannelStates(appCtx, prefs)
        }
    }

    fun grantAllPermissionsViaRoot() {
        viewModelScope.launch(Dispatchers.IO) {
            val isEn = prefs.language == AppLanguage.EN
            _busyText.value = if (isEn) "Granting permissions via Root..." else "Выдача прав через Root..."
            val (ok, msg) = PermissionHelper.grantAllPermissionsViaRoot(appCtx, storage.happPackage())
            refreshLocalPermissionsAndChannels()
            if (ok && prefs.onboardingDone && prefs.role != DeviceRole.UNSET) {
                FarmForegroundService.start(appCtx)
            }
            if (prefs.role == DeviceRole.FARM) {
                val ip = FarmServerManager.getLocalIpAddress()
                FarmRuntimeBus.snapshot.value = storage.buildSnapshot(false, ip, 30310)
            }
            _busyText.value = null
            showLocalPopup(
                if (ok) Severity.INFO else Severity.HIGH,
                "PERMS",
                if (ok) (if (isEn) "Permissions Granted" else "Права выданы") else (if (isEn) "Root Unavailable" else "Root недоступен"),
                msg
            )
            haptics.play(if (ok) HapticPattern.SUCCESS else HapticPattern.ERROR)
        }
    }

    fun checkRootForSetup() {
        viewModelScope.launch(Dispatchers.IO) {
            _busyText.value = "Проверка root-прав..."
            val res = RootShell.checkRoot()
            _localRootCheck.value = res
            val ip = FarmServerManager.getLocalIpAddress()
            FarmRuntimeBus.snapshot.value = storage.buildSnapshot(false, ip, 30310)
            _busyText.value = null
            showLocalPopup(
                if (res.first) Severity.INFO else Severity.HIGH,
                "ROOT",
                if (res.first) "Root обнаружен" else "Root недоступен",
                res.second
            )
        }
    }

    fun installScriptFromSetup(andStart: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val isEn = prefs.language == AppLanguage.EN
            val brain = prefs.effectiveOsBrain()
            _busyText.value = if (isEn) "Installing V3.03.100 (${brain.name})..." else "Установка V3.03.100 (${if (brain == OsBrainMode.COLOROS) "ColorOS" else "AOSP"})..."
            val (ok, msg) = storage.installOrRestoreScript(brain)
            if (ok && andStart) {
                storage.startFarmScript()
            }
            val ip = FarmServerManager.getLocalIpAddress()
            FarmRuntimeBus.snapshot.value = storage.buildSnapshot(false, ip, 30310)
            _busyText.value = null
            showLocalPopup(if (ok) Severity.INFO else Severity.CRITICAL, "SCRIPT", "Скрипт V3.03.100", msg)
        }
    }

    fun setOsBrainMode(mode: OsBrainMode, reinstallScript: Boolean = true) {
        val prevEffective = prefs.effectiveOsBrain()
        prefs.osBrainMode = mode
        val nextEffective = prefs.effectiveOsBrain()
        syncUiSettings()
        haptics.play(HapticPattern.SELECT)
        ALogger.log("OS-BRAIN", "Selected mode=${mode.id} effective=${nextEffective.id} (prev=${prevEffective.id})")

        if (prefs.role != DeviceRole.FARM) return
        if (!reinstallScript && prevEffective == nextEffective) return

        viewModelScope.launch(Dispatchers.IO) {
            val isEn = prefs.language == AppLanguage.EN
            val brainLabel = if (nextEffective == OsBrainMode.COLOROS) "ColorOS" else "AOSP (база NABL4)"
            _busyText.value = if (isEn) "Switching engine to $brainLabel..." else "Установка движка: $brainLabel..."
            val wasRunning = storage.isScriptProcessAlive()
            if (wasRunning && prefs.onboardingDone) {
                storage.stopFarmScript()
                delay(300L)
            }
            val (ok, msg) = storage.installOrRestoreScript(nextEffective)
            storage.syncRootBootAutostartScript()
            if (ok && wasRunning && prefs.onboardingDone) {
                storage.startFarmScript()
            }
            val ip = FarmServerManager.getLocalIpAddress()
            FarmRuntimeBus.snapshot.value = storage.buildSnapshot(false, ip, 30310)
            _busyText.value = null
            showLocalPopup(
                if (ok) Severity.INFO else Severity.HIGH,
                "OS_BRAIN",
                if (isEn) "Engine Mode: $brainLabel" else "Режим движка: $brainLabel",
                msg
            )
        }
    }

    fun checkAndInstallDepsFromSetup() {
        viewModelScope.launch(Dispatchers.IO) {
            _busyText.value = "Проверка зависимостей и selftest..."
            val (ok, report) = storage.checkAndInstallDependencies()
            _depLog.value = report
            _busyText.value = null
            showLocalPopup(
                if (ok) Severity.INFO else Severity.HIGH,
                "DEPS",
                if (ok) "Зависимости и тест пройдены" else "Проверьте вывод",
                report.lines().lastOrNull().orEmpty()
            )
        }
    }

    fun setTheme(themeId: String) {
        prefs.themeId = themeId
        syncUiSettings()
        haptics.play(HapticPattern.SELECT)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.hapticEnabled = enabled
        syncUiSettings()
        if (enabled) haptics.play(HapticPattern.TOGGLE)
    }

    fun setHapticsIntensity(value: Int) {
        val clamped = value.coerceIn(0, 100)
        prefs.hapticIntensity = clamped
        syncUiSettings()
        haptics.tick(clamped)
    }

    fun previewHapticsIntensity(value: Int) {
        haptics.tick(value.coerceIn(0, 100))
    }

    fun importCustomScriptFromUri(uri: android.net.Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val isEn = prefs.language == AppLanguage.EN
            _busyText.value = if (isEn) "Validating script..." else "Проверка и загрузка скрипта..."
            try {
                var displayName = "custom_farm.txt"
                appCtx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) displayName = c.getString(idx) ?: displayName
                    }
                }
                val lower = displayName.lowercase()
                if (!lower.endsWith(".txt") && !lower.endsWith(".sh")) {
                    _busyText.value = null
                    showLocalPopup(
                        Severity.HIGH,
                        "SCRIPT",
                        if (isEn) "Unsupported file" else "Неверный формат файла",
                        if (isEn) "Select a .txt or .sh FARM-ROOT script" else "Выберите скрипт .txt или .sh ($displayName)"
                    )
                    haptics.play(HapticPattern.ERROR)
                    return@launch
                }
                val content = appCtx.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }.orEmpty()
                _busyText.value = null
                sendAction(
                    "install_custom_script",
                    JSONObject().put("fileName", displayName).put("content", content),
                    busyLabel = if (isEn) "Installing script..." else "Установка скрипта..."
                )
            } catch (t: Throwable) {
                _busyText.value = null
                showLocalPopup(Severity.HIGH, "SCRIPT", "Ошибка чтения файла", t.message ?: "Неизвестная ошибка")
                haptics.play(HapticPattern.ERROR)
            }
        }
    }

    fun requestPeerVersionSync(sessionId: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val svc = FarmForegroundService.activeInstance
            val (ok, msg) = if (prefs.role == DeviceRole.FARM) {
                svc?.getServerManager()?.requestVersionSync(sessionId) ?: (false to "Сервер фермы не активен")
            } else {
                svc?.getAdminClient()?.requestVersionSync() ?: (false to "Клиент админа не активен")
            }
            showLocalPopup(
                if (ok) Severity.INFO else Severity.MEDIUM,
                "SYNC",
                if (ok) "Отправка версии" else "Нет соединения",
                msg
            )
            haptics.play(if (ok) HapticPattern.SELECT else HapticPattern.ERROR)
        }
    }

    fun kickAdminSession(sessionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val svc = FarmForegroundService.activeInstance
            val (ok, msg) = svc?.getServerManager()?.disconnectClientSession(sessionId)
                ?: (false to "Сервер фермы не активен")
            if (ok) {
                val ip = FarmServerManager.getLocalIpAddress()
                FarmRuntimeBus.publishSnapshotIfChanged(
                    storage.buildSnapshot(
                        adminDisconnected = svc?.getServerManager()?.adminDisconnected ?: false,
                        serverIp = ip,
                        serverPort = 30310
                    )
                )
            }
            showLocalPopup(
                if (ok) Severity.INFO else Severity.MEDIUM,
                "LINK",
                if (ok) "Админ отключён" else "Ошибка",
                msg
            )
            haptics.play(if (ok) HapticPattern.TOGGLE else HapticPattern.ERROR)
        }
    }

    fun respondPendingAdminJoin(requestId: String, accepted: Boolean, rememberDevice: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            FarmForegroundService.activeInstance?.getServerManager()
                ?.respondPendingAdminJoin(requestId, accepted, rememberDevice)
            haptics.play(if (accepted) HapticPattern.SUCCESS else HapticPattern.TOGGLE)
        }
    }

    fun requestPullPeerVersionSync() {
        viewModelScope.launch(Dispatchers.IO) {
            val svc = FarmForegroundService.activeInstance
            val (ok, msg) = if (prefs.role == DeviceRole.FARM) {
                svc?.getServerManager()?.requestPullVersionSync() ?: (false to "Сервер фермы не активен")
            } else {
                svc?.getAdminClient()?.requestPullVersionSync() ?: (false to "Клиент админа не активен")
            }
            showLocalPopup(
                if (ok) Severity.INFO else Severity.MEDIUM,
                "SYNC",
                if (ok) "Запрос версии" else "Нет соединения",
                msg
            )
            haptics.play(if (ok) HapticPattern.SELECT else HapticPattern.ERROR)
        }
    }

    fun respondPeerVersionSync(offer: com.lks.farmroot.service.VersionSyncOffer, accepted: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val svc = FarmForegroundService.activeInstance
            if (prefs.role == DeviceRole.FARM) {
                svc?.getServerManager()?.respondVersionSync(offer, accepted)
            } else {
                svc?.getAdminClient()?.respondVersionSync(offer, accepted)
            }
            haptics.play(if (accepted) HapticPattern.SUCCESS else HapticPattern.TOGGLE)
        }
    }

    fun testHaptics() {
        haptics.play(HapticPattern.DEEP)
    }

    fun setPowerSave(enabled: Boolean) {
        prefs.powerSave = enabled
        syncUiSettings()
        haptics.play(HapticPattern.TOGGLE)
    }

    fun setLanguage(lang: AppLanguage) {
        prefs.language = lang
        syncUiSettings()
        haptics.play(HapticPattern.SELECT)
        if (prefs.role == DeviceRole.FARM) {
            viewModelScope.launch(Dispatchers.IO) { storage.setLanguage(lang.code) }
        } else {
            sendAction("set_lang", JSONObject().put("lang", lang.code))
        }
    }

    fun setRoleAndRestartService(role: DeviceRole) {
        val roleChanged = prefs.role != role && prefs.role != DeviceRole.UNSET
        prefs.role = role
        if (roleChanged) {
            prefs.onboardingDone = false
        }
        syncUiSettings()
        refreshLocalPermissionsAndChannels()
        if (prefs.onboardingDone) {
            FarmForegroundService.start(appCtx)
            FarmForegroundService.activeInstance?.ensureRoleMode()
        } else {
            FarmForegroundService.activeInstance?.ensureRoleMode()
        }
    }

    fun finishOnboarding(
        role: DeviceRole,
        transport: TransportType,
        rawPassword: String,
        wifiHost: String,
        wifiPort: Int,
        btAddress: String,
        btName: String
    ) {
        prefs.role = role
        prefs.transport = transport
        if (rawPassword.isNotBlank()) prefs.setRawPassword(rawPassword)
        prefs.wifiHost = wifiHost
        prefs.wifiPort = wifiPort
        prefs.btDeviceAddress = btAddress
        prefs.btDeviceName = btName
        prefs.onboardingDone = true
        syncUiSettings()
        if (role == DeviceRole.FARM) {
            viewModelScope.launch(Dispatchers.IO) {
                storage.syncBundledV303ScriptIfUpdated()
                PermissionHelper.grantAllPermissionsViaRoot(appCtx, storage.happPackage())
                storage.syncRootBootAutostartScript()
                refreshLocalPermissionsAndChannels()
                FarmForegroundService.start(appCtx)
                FarmForegroundService.activeInstance?.ensureRoleMode()
            }
        } else {
            FarmForegroundService.start(appCtx)
            FarmForegroundService.activeInstance?.ensureRoleMode()
            FarmForegroundService.start(appCtx, FarmForegroundService.ACTION_RECONNECT_ADMIN)
        }
        haptics.play(HapticPattern.SUCCESS)
    }

    fun reopenOnboarding() {
        prefs.onboardingDone = false
        syncUiSettings()
    }

    fun updateConnectionSettings(
        transport: TransportType,
        rawPassword: String,
        wifiHost: String,
        wifiPort: Int,
        btAddress: String,
        btName: String
    ) {
        prefs.transport = transport
        if (prefs.role == DeviceRole.ADMIN && rawPassword.isNotBlank()) {
            prefs.setRawPassword(rawPassword)
        }
        prefs.wifiHost = wifiHost
        prefs.wifiPort = wifiPort
        prefs.btDeviceAddress = btAddress
        prefs.btDeviceName = btName
        syncUiSettings()
        if (prefs.role == DeviceRole.ADMIN) {
            FarmForegroundService.start(appCtx, FarmForegroundService.ACTION_RECONNECT_ADMIN)
        }
        showLocalPopup(Severity.INFO, "LINK", "Подключение обновлено", "Настройки транспорта сохранены")
        haptics.play(HapticPattern.SUCCESS)
    }

    fun changeFarmPassword(currentRaw: String, newRaw: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val isEn = prefs.language == AppLanguage.EN
            val newHash = if (newRaw.isEmpty()) "" else AppPrefs.sha256("farmroot:$newRaw")
            if (prefs.role == DeviceRole.FARM) {
                val curHash = if (currentRaw.isEmpty()) "" else AppPrefs.sha256("farmroot:$currentRaw")
                if (prefs.hasPassword() && !curHash.equals(prefs.passwordKey, ignoreCase = true)) {
                    showLocalPopup(
                        Severity.HIGH,
                        "AUTH",
                        if (isEn) "Wrong current password" else "Неверный текущий пароль",
                        if (isEn) "Enter the valid current password first" else "Введите действующий пароль фермы"
                    )
                    haptics.play(HapticPattern.ERROR)
                    return@launch
                }
                prefs.passwordKey = newHash
                syncUiSettings()
                showLocalPopup(
                    Severity.INFO,
                    "AUTH",
                    if (isEn) "Password updated" else "Пароль фермы обновлён",
                    if (newRaw.isEmpty()) (if (isEn) "Password cleared" else "Пароль снят") else (if (isEn) "New password saved on Farm" else "Новый пароль сохранён на ферме")
                )
                haptics.play(HapticPattern.SUCCESS)
            } else {
                val cli = FarmForegroundService.activeInstance?.getAdminClient()
                if (cli == null || !linkStatus.value.connected) {
                    showLocalPopup(
                        Severity.HIGH,
                        "AUTH",
                        if (isEn) "Not authenticated" else "Вход не выполнен",
                        if (isEn) "Connect to Farm with valid password first" else "Сначала подключитесь к ферме с верным паролем"
                    )
                    haptics.play(HapticPattern.ERROR)
                    return@launch
                }
                val curKey = if (currentRaw.isNotBlank()) AppPrefs.sha256("farmroot:$currentRaw") else prefs.passwordKey
                val (ok, msg) = cli.sendCommand(
                    "set_farm_password",
                    JSONObject().put("currentPasswordKey", curKey).put("newPasswordKey", newHash)
                )
                if (ok) {
                    prefs.passwordKey = newHash
                    syncUiSettings()
                }
                showLocalPopup(
                    if (ok) Severity.INFO else Severity.HIGH,
                    "AUTH",
                    if (ok) (if (isEn) "Farm password changed" else "Пароль фермы изменён") else (if (isEn) "Error" else "Ошибка"),
                    msg
                )
                haptics.play(if (ok) HapticPattern.SUCCESS else HapticPattern.ERROR)
            }
        }
    }

    fun setNotifySystemEnabled(enabled: Boolean) {
        prefs.notifySystemEnabled = enabled
        syncUiSettings()
        haptics.play(HapticPattern.TOGGLE)
    }

    fun setChannelAppEnabled(channelId: String, enabled: Boolean) {
        prefs.setChannelAppEnabled(channelId, enabled)
        refreshLocalPermissionsAndChannels()
        haptics.play(HapticPattern.TOGGLE)
    }

    fun scanWifiFarms() {
        viewModelScope.launch(Dispatchers.IO) {
            _busyText.value = "Поиск фермы в Wi-Fi сети..."
            val cli = FarmForegroundService.activeInstance?.getAdminClient()
                ?: com.lks.farmroot.transport.AdminClientManager(appCtx, prefs)
            val hosts = cli.discoverWifiHosts()
            _discoveredWifi.value = hosts
            _busyText.value = null
            if (hosts.isEmpty()) {
                showLocalPopup(Severity.MEDIUM, "WIFI", "Фермы не найдены", "Проверьте Wi-Fi или введите IP вручную")
            } else {
                showLocalPopup(Severity.INFO, "WIFI", "Найдено устройств: ${hosts.size}", hosts.first().ip)
            }
        }
    }

    fun refreshPairedBtDevices() {
        viewModelScope.launch(Dispatchers.IO) {
            val cli = FarmForegroundService.activeInstance?.getAdminClient()
                ?: com.lks.farmroot.transport.AdminClientManager(appCtx, prefs)
            _pairedBt.value = cli.listPairedBtDevices()
        }
    }

    fun registerHeroTap() {
        val now = System.currentTimeMillis()
        while (heroTapWindowMs.isNotEmpty() && now - heroTapWindowMs.first() > 10_000L) {
            heroTapWindowMs.removeFirst()
        }
        heroTapWindowMs.addLast(now)
        if (heroTapWindowMs.size >= 10) {
            heroTapWindowMs.clear()
            val next = !ALogger.isEnabled
            ALogger.setEnabled(appCtx, next, prefs.role.id.uppercase())
            haptics.play(if (next) HapticPattern.SUCCESS else HapticPattern.TOGGLE)
            showLocalPopup(
                if (next) Severity.HIGH else Severity.INFO,
                "ALOGS",
                if (next) "Режим ALOGS активирован" else "ALOGS выключен и очищен",
                if (next) "Форсированное логирование и скрытая инфо-панель включены" else "Обычный режим логов восстановлен"
            )
            sendAction("set_alogs", JSONObject().put("enabled", next), silent = true)
        } else if (heroTapWindowMs.size >= 7) {
            haptics.tick()
        }
    }

    fun clearAlogs() {
        ALogger.clear(appCtx)
        sendAction("clear_alogs", JSONObject(), silent = true)
        showLocalPopup(Severity.INFO, "ALOGS", "ALOGS очищен", "Журнал сброшен")
    }

    fun copyAlogs() {
        val cm = appCtx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        val text = ALogger.currentText().ifBlank { "ALOGS empty" }
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("FARM-ROOT ALOGS", text))
        haptics.play(HapticPattern.SUCCESS)
        showLocalPopup(Severity.INFO, "ALOGS", "Скопировано", "Лог ALOGS помещён в буфер обмена")
    }

    fun buildLocalDevicePeerInfo(snapshot: FarmSnapshot, linkStatus: LinkStatus): PeerDeviceInfo {
        val role = if (prefs.role == DeviceRole.FARM) "Farm" else "Admin"
        val endpoint = if (prefs.role == DeviceRole.FARM) {
            if (snapshot.serverIp.isNotBlank()) "${snapshot.serverIp}:${snapshot.serverPort}" else "BT + Wi-Fi"
        } else {
            if (prefs.transport == TransportType.WIFI) FarmServerManager.getLocalIpAddress().ifBlank { prefs.wifiHost } else prefs.btDeviceAddress
        }
        return RomOptimizer.collectTechInfo(
            context = appCtx,
            roleLabel = role,
            connected = if (prefs.role == DeviceRole.FARM) true else linkStatus.connected,
            transportLabel = if (prefs.role == DeviceRole.FARM) "BT + Wi-Fi" else prefs.transport.id.uppercase(),
            endpoint = endpoint,
            hasRoot = prefs.role == DeviceRole.FARM && snapshot.rootAvailable,
            rootManager = if (prefs.role == DeviceRole.FARM) snapshot.rootManager else "Admin (no root)",
            vpnActive = prefs.role == DeviceRole.FARM && snapshot.vpnActive,
            includeSensitiveImei = ALogger.isEnabled
        )
    }

    fun logUiNavigation(event: String) {
        ALogger.log("UI-NAV", event)
    }

    private fun applyOptimisticAction(action: String, params: JSONObject) {
        val cur = FarmRuntimeBus.snapshot.value
        val nowSec = System.currentTimeMillis() / 1000L
        val next: FarmSnapshot? = when (action) {
            "toggle_bot" -> {
                val id = params.optString("botId")
                cur.copy(bots = cur.bots.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })
            }
            "toggle_upgradeable" -> {
                val id = params.optString("botId")
                cur.copy(bots = cur.bots.map { if (it.id == id) it.copy(upgradeable = !it.upgradeable) else it })
            }
            "move_queue" -> {
                val id = params.optString("botId")
                val up = params.optBoolean("up", true)
                val botsList = cur.bots.toMutableList()
                val idx = botsList.indexOfFirst { it.id == id }
                if (idx >= 0) {
                    if (up && idx > 0) {
                        val tmp = botsList[idx - 1]; botsList[idx - 1] = botsList[idx]; botsList[idx] = tmp
                    } else if (!up && idx < botsList.size - 1) {
                        val tmp = botsList[idx + 1]; botsList[idx + 1] = botsList[idx]; botsList[idx] = tmp
                    }
                    cur.copy(bots = botsList, queueOrder = botsList.map { it.id })
                } else null
            }
            "delete_bot" -> {
                val id = params.optString("botId")
                cur.copy(
                    bots = cur.bots.filterNot { it.id == id },
                    queueOrder = cur.queueOrder.filterNot { it == id }
                )
            }
            "pause" -> cur.copy(paused = true)
            "resume" -> cur.copy(paused = false, adminDisconnected = false)
            "set_quiet" -> {
                val en = params.optBoolean("enabled", cur.quietMode.enabled)
                val st = params.optString("start", cur.quietMode.startHhMm)
                val ed = params.optString("end", cur.quietMode.endHhMm)
                cur.copy(quietMode = cur.quietMode.copy(enabled = en, startHhMm = st, endHhMm = ed))
            }
            "set_notify_tg" -> cur.copy(notifyTelegramEnabled = params.optBoolean("enabled", cur.notifyTelegramEnabled))
            "set_telegram_enabled" -> cur.copy(tgBotEnabled = params.optBoolean("enabled", cur.tgBotEnabled))
            "set_autostart" -> cur.copy(
                autostartEnabled = params.optBoolean("enabled", cur.autostartEnabled),
                autostartIntervalSec = params.optLong("intervalSec", cur.autostartIntervalSec).coerceAtLeast(60L)
            )
            "set_screen_sleep" -> cur.copy(
                screenOffEnabled = params.optBoolean("enabled", cur.screenOffEnabled),
                screenOffDelaySec = params.optInt("delaySec", cur.screenOffDelaySec).coerceIn(1, 3600)
            )
            "set_boot_autostart" -> {
                val en = params.optBoolean("enabled", prefs.bootAutostartEnabled)
                val d = params.optInt("delaySec", prefs.bootAutostartDelaySec).coerceIn(3, 300)
                prefs.bootAutostartEnabled = en
                prefs.bootAutostartDelaySec = d
                syncUiSettings()
                cur.copy(bootAutostartEnabled = en, bootAutostartDelaySec = d)
            }
            "set_report_interval" -> {
                val sec = params.optLong("seconds", cur.reportIntervalSec).coerceAtLeast(60L)
                cur.copy(
                    reportIntervalSec = sec,
                    nextReportEpoch = nowSec + sec
                )
            }
            "delay_bot" -> {
                val id = params.optString("botId")
                val batchId = params.optString("batchId").trim()
                val sec = if (params.has("seconds")) params.optLong("seconds", 1800L)
                else params.optLong("minutes", 30L) * 60L
                val safeSec = sec.coerceAtLeast(60L)
                val addMode = params.optString("mode") == "add"
                cur.copy(bots = cur.bots.map { bot ->
                    if (bot.id != id) bot
                    else bot.copy(batches = bot.batches.map { b ->
                        if (batchId.isNotEmpty() && b.id != batchId) b
                        else b.copy(nextTargetEpoch = if (addMode) maxOf(nowSec, b.nextTargetEpoch) + safeSec else nowSec + safeSec)
                    })
                })
            }
            "reset_bot" -> {
                val id = params.optString("botId")
                cur.copy(bots = cur.bots.map { bot ->
                    if (bot.id != id) bot
                    else bot.copy(batches = bot.batches.map { b ->
                        val tgt = if (b.type == "time") FarmScheduleFormat.nextTimeOccurrenceEpoch(b.timeHhMm, nowSec)
                        else nowSec + b.intervalSec
                        b.copy(nextTargetEpoch = tgt)
                    })
                })
            }
            "reset_all" -> cur.copy(bots = cur.bots.map { bot ->
                bot.copy(batches = bot.batches.map { b ->
                    val tgt = if (b.type == "time") FarmScheduleFormat.nextTimeOccurrenceEpoch(b.timeHhMm, nowSec)
                    else nowSec + b.intervalSec
                    b.copy(nextTargetEpoch = tgt)
                })
            })
            else -> null
        }
        if (next != null) {
            FarmRuntimeBus.beginOptimisticMutation()
            FarmRuntimeBus.snapshot.value = next.copy(timestampMs = System.currentTimeMillis())
        }
    }

    fun sendAction(action: String, params: JSONObject = JSONObject(), busyLabel: String? = null, silent: Boolean = false) {
        applyOptimisticAction(action, params)
        viewModelScope.launch(Dispatchers.IO) {
            if (busyLabel != null) _busyText.value = busyLabel
            val paramText = ALogger.sanitize(params.toString())
            if (action in setOf("pause", "resume", "emergency_stop", "reset_all", "reset_bot", "run_full", "run_single", "delay_bot")) {
                ALogger.log("USER-APP", "Manual action=$action params=$paramText")
            } else {
                ALogger.log("UI-ACT", "sendAction=$action params=$paramText")
            }
            val svc = FarmForegroundService.activeInstance
            val (ok, msg) = if (prefs.role == DeviceRole.FARM) {
                if (svc != null) {
                    svc.dispatchLocalAction(action, params)
                } else {
                    val res = storage.executeActionJson(action, params)
                    FarmRuntimeBus.snapshot.value = storage.buildSnapshot(false, FarmServerManager.getLocalIpAddress(), 30310)
                    res
                }
            } else {
                val cli = svc?.getAdminClient()
                if (cli != null) cli.sendCommand(action, params)
                else false to "Служба не активна"
            }
            ALogger.log("UI-ACT-RES", "action=$action ok=$ok msg=$msg")
            if (busyLabel != null) _busyText.value = null
            if (!silent) {
                showLocalPopup(
                    if (ok) Severity.INFO else Severity.MEDIUM,
                    action.uppercase(),
                    if (ok) "Выполнено" else "Внимание",
                    msg
                )
                haptics.play(if (ok) HapticPattern.SUCCESS else HapticPattern.ERROR)
            }
        }
    }
}

