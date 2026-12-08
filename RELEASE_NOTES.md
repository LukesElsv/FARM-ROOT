# 🌾 FARM-ROOT V3.03.100 (`NABL9 · RS`) vs `NABL4` (GitHub) — Release Notes

> **Версия приложения:** `3.03.100` (`versionCode: 303107 → 303112`)  
> **Сравнение:** актуальная сборка **`NABL9 · RS`** относительно 4-й публичной сборки **`NABL4`** на GitHub  
> **Активные индексы (`version_registry.txt`):** `NABL: Present` (`NABL9`), `RS: Present` (`⚡ Rabbit Speed`), `LS: Absent`, `ADM: Absent`, `A: Absent`  
> **Артефакты релиза:** `FARM-ROOT_v3.03.100.apk`, `farm_V3.03.100.txt`  
> **Совместимость:** ColorOS 16 / Android 16 (OnePlus PJE110, KernelSU Next) + полная совместимость с AOSP / RisingOS / LineageOS / MIUI / OriginOS (Magisk / APatch / без root для Админа).

[⬇️ English version below](#english-version)

---

## 🇷🇺 Русская версия

### 🏷️ Маркировка сборки и индексы (`version_registry.txt`)

* **`NABL9`** (*Not Available But Large N*) — 9-я крупная сборка версии `V3.03.100` (`versionCode 303112`, устанавливается поверх `NABL4` `#303107`).
* **`⚡ RS` (*Rabbit Speed* — `Present`)** — оптимизация быстродействия и мгновенной отзывчивости UI (оптимистичные обновления, кэширование системных `getprop`, единый проход построения снимка состояния).
* **`LS` (*Long Support*)** — `Absent` | **`👑 ADM` (*Admin*)** — `Absent` | **`A<N>`** — `Absent`.

---

### ⚠️ Примечание о багах сна, потухания экрана и автозапуска на ColorOS 16

> **[Маркировка области: СОН / ЭКРАН / COLOROS 16]**  
> Проблемы с **реакцией кнопки питания / потуханием экрана**, **блокировкой системного автозапуска** и **уходом фоновой службы в сон** проявились в ряде специфических багов прошивки **ColorOS 16 (Android 16)** (OnePlus PJE110 + KernelSU Next, Oplus App Freezer и ограничения `BOOT_COMPLETED` / `DATA_SYNC` в Android 15/16).  
> Все исправления реализованы без поломки **AOSP / RisingOS / LineageOS** — используются стандартные Android API и универсальный root-интерфейс (`/data/adb/service.d/`, `appops`, `deviceidle`, `standby-bucket`).

---

### 🔧 Полный список изменений на уровне кода (`NABL9` vs `NABL4`)

#### 1. `[COLOROS 16 + AOSP]` Адаптация под Android 16, права доступа и Termux без конфликта библиотек
* **Защита от вылета `EACCES` на старте:** на Android 15/16 до выдачи `MANAGE_EXTERNAL_STORAGE` чтение/запись в `/sdcard/farmvers` безопасно перехватываются без краша при первом открытии мастера настройки.
* **`PermissionHelper.grantAllPermissionsViaRoot()`**: добавлена выдача прав в 1 нажатие через Root (`pm grant` для `POST_NOTIFICATIONS`, `BLUETOOTH_*`, `ACCESS_*_LOCATION`, `*_EXTERNAL_STORAGE`; `cmd appops set` для `MANAGE_EXTERNAL_STORAGE`, `REQUEST_INSTALL_PACKAGES`, `ACCESS_RESTRICTED_SETTINGS`, `RUN_IN_BACKGROUND`, `RUN_ANY_IN_BACKGROUND`, `START_FOREGROUND`, `WAKE_LOCK`, `BOOT_COMPLETED`, `AUTO_START`; `dumpsys deviceidle whitelist`, `am set-standby-bucket active`, `cmd activity set-inactive false` для `com.lks.farmroot`, `com.termux` и пакета Happ).
* **`RomOptimizer.openOemAutostartSettings()`**: для ColorOS на устройстве с root добавлен запуск `com.oplus.battery/com.oplus.startupapp.view.StartupAppListActivity` через `RootShell.exec` (обход `OPLUS_COMPONENT_SAFE`) с сохранением fallback-списка для MIUI/AOSP.
* **`FarmStorage.kt` (`ensureTermuxInitialized`, `ensureTermuxDependencies`, `termuxRunAsApp`, `startFarmScript`)**:
  * Автозапуск `com.termux/.app.TermuxActivity` при отсутствии bootstrap и установка `bash`, `curl`, `jq`, `coreutils` от UID Termux с группой `inet` (`3003`) и fallback для Magisk/AOSP.
  * Глобально убран экспорт `LD_LIBRARY_PATH=$termuxPrefix/lib` (`env -u LD_LIBRARY_PATH` / `unset LD_LIBRARY_PATH`), чтобы `liblzma` из Termux не ломал `/system/bin/app_process` (`uiautomator`, `am`, `cmd`) на Android 15/16.

#### 2. `[СОН / ЭКРАН / COLOROS 16]` Кнопка питания, потухание экрана и WakeLock
* **`VersionSyncManager.kt` (`acquireTransferScreenLock`)**: заменён устаревший `PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP` на `PowerManager.PARTIAL_WAKE_LOCK` (`"farmroot:sync_transfer_lock"`), чтобы передача обновлений не удерживала экран и не будила дисплей.
* **`MainShell.kt` (`keepScreenOnForSync`)**: `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON` ограничивается только активной передачей чанков (`syncProgress.active == true`).
* **`FarmForegroundService.kt` (`registerAlogsSystemMonitors`, `scheduleReactiveVpnHeal`, `pollJob`)**:
  * Мониторинг `ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` работает постоянно; при ручном выключении экрана вне макроса сохраняется `lastUserScreenOffMs`, а `isRecentUserScreenOff(35_000L)` на 35 секунд блокирует реактивное пробуждение Happ VPN (`vpnHealJob?.cancel()`).
* **`FarmStorage.kt` (`isHappInstalled`, `isHappVpnEnabled`, `openHappApp`, `tapHappPowerOnce`) и `farm_V3.03.100.txt` (`is_happ_vpn_enabled`, `happ_vpn_smart_connect`)**:
  * `isHappVpnEnabled()` проверяет наличие установленного пакета Happ в системе.
  * `input keyevent 224` отправляется только при реально погашенном экране (`!PowerManager.isInteractive` / `!is_screen_on`).

#### 3. `[АВТОЗАПУСК / COLOROS 16 / ANDROID 15-16]` Надёжный автозапуск при старте ОС
* **`AppPrefs.kt` (`cePrefsOrNull`, `bootPrefs`, `syncBootPrefsSnapshot`, `lastBootIdHandled`)**:
  * Защищён доступ к CE `SharedPreferences` при `DirectBoot` (`UserManager.isUserUnlocked`), ключевые параметры дублируются в Device Protected Storage (`createDeviceProtectedStorageContext()`).
* **`AndroidManifest.xml` и `BootAutostartReceiver.kt`**:
  * Добавлены `android:directBootAware="true"`, `LOCKED_BOOT_COMPLETED`, `USER_UNLOCKED`, `AlarmManager.setAndAllowWhileIdle()` fallback через `ServiceWatchdogReceiver` и root fallback `am start-foreground-service` через `goAsync()`.
  * В `FarmForegroundService.handleBootAutostart()` добавлена дедупликация по `/proc/sys/kernel/random/boot_id`.
* **`FarmStorage.syncRootBootAutostartScript()`**:
  * Автоматически создаёт `/data/adb/service.d/99-farmroot-autostart.sh` (KernelSU Next / Magisk / APatch), который ждёт `sys.boot_completed=1` и `/sdcard/farmvers`, выставляет whitelist/appops/`standby-bucket active` и запускает `FarmForegroundService` (`ACTION_BOOT_AUTOSTART`).

#### 4. `[СОН / ФОНОВАЯ СТАБИЛЬНОСТЬ / COLOROS 16]` Защита от засыпания и убийства процесса
* **`AndroidManifest.xml` и `FarmForegroundService.kt` (`startForegroundCompat`, `onTaskRemoved`, `onDestroy`)**:
  * Добавлены `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` (`PROPERTY_SPECIAL_USE_FGS_SUBTYPE`), `android:stopWithTask="false"` и приоритет FGS `CONNECTED_DEVICE` → `SPECIAL_USE` → `DATA_SYNC` (без 6-часового дневного лимита `DATA_SYNC` на Android 15/16).
  * Переопределён `onTaskRemoved()` и добавлен перезапуск в `onDestroy()` через `BootAutostartReceiver.scheduleWatchdogBackup()`.
* **`ServiceWatchdogReceiver.kt`**: периодический `AlarmManager`-сторож каждые 3 минуты проверяет `FarmForegroundService.activeInstance` и восстанавливает службу при убийстве системой.
* **`NotificationHelper.kt`**: канал службы переведён на `CH_SERVICE = "farm_service_v2"` с `IMPORTANCE_LOW` (`PRIORITY_LOW`) вместо `IMPORTANCE_MIN`.
* **`FarmForegroundService.kt` (`acquireFarmLocks`, `applyBackgroundKeepAliveViaRoot`) и `farm_V3.03.100.txt` (`make_immortal`)**:
  * Добавлен `WifiManager.WifiLock` (`WIFI_MODE_FULL_LOW_LATENCY` / `WIFI_MODE_FULL_HIGH_PERF`) в пару к `PARTIAL_WAKE_LOCK`.
  * Keep-alive интервал сокращён с 30 минут до **5 минут**: выставляются `am set-standby-bucket active`, `cmd activity set-inactive false` и `oom_score_adj = -1000` для `com.lks.farmroot`, `com.termux` и PID-ов движка.

#### 5. `[СКОРОСТЬ RS]` Мгновенный отклик UI и оптимизация снимков
* **`FarmViewModel.kt` (`applyOptimisticAction`, `sendAction`) и `FarmRuntimeBus.kt` (`mutationSeq`)**:
  * Синхронное оптимистичное обновление `FarmRuntimeBus.snapshot.value` до запуска IO-задачи для `toggle_bot`, `toggle_upgradeable`, `move_queue`, `delete_bot`, `pause`, `resume`, `set_*`, `delay_bot`, `reset_*` с защитой от перезаписи фоновым опросом через `mutationSeq`.
* **`RomOptimizer.detect()`**: кэширование `RomProfile` (убраны повторные вызовы `getprop`).
* **`FarmStorage.kt`, `FarmForegroundService.dispatchLocalAction()`, `FarmServerManager.broadcastSnapshot()`**:
  * Убрано двойное построение `FarmSnapshot` за счёт передачи `prebuilt`; закэшированы `readVersions()`, `scriptVer` и 4-секундный root-кэш проверки `tun`.
  * Медленные операции (`install_*`, `start_script`, `stop_script`, `reconnect_vpn`, `reboot_*`) вынесены из `actionLock`, а `resume` не блокируется синхронными тапами Happ VPN.
* **`DcsComponents.kt` (`DcsSwitch`)**: ускорена анимация до `tween(110)`.

#### 6. `[АВТОЗАПУСК ДВИЖКА]` Автоматический старт скрипта без ручного запуска
* **`FarmForegroundService.kt` (`startFarmMode`, `onFarmResumedAsync`, `pollJob`)**:
  * `startFarmMode()` сразу проверяет `isScriptProcessAlive()` и автоматически запускает скрипт при старте фермы (если `!prefs.scriptManuallyStopped`).
  * Команда `resume` через `onFarmResumedAsync()` также гарантированно поднимает скрипт.
* **`FarmStorage.kt` (`startFarmScript`, `stopFarmScript`, `isScriptProcessAlive`)**:
  * Запуск через cgroup-отвязанный wrapper (`/sys/fs/cgroup/cgroup.procs`, `/dev/cpuctl/cgroup.procs`, `/dev/cpuset/cgroup.procs` + `setsid` + `oom_score_adj = -1000`), кэш готовности Termux (`termuxReadyConfirmed`) и флаг ручной остановки `scriptManuallyStopped`.

#### 7. `[TELEGRAM / HAPP VPN / UI]` Надёжная отправка и исправления интерфейса (vs `NABL4`)
* **Happ VPN (`FarmStorage.kt` + `farm_V3.03.100.txt`)**: динамический поиск пакета (`su.happ.proxyutility`, `com.happ.proxyutility`, `com.happproxy`, `com.happ.vpn`, `org.happ.proxy`), резолв Activity, проверка `tun`/`ppp`/`wg` в `/proc/net/dev`, адаптивные координаты по `wm size` и проверка цвета кольца кнопки по скриншоту (`isHappButtonLitByScreenshot`).
* **Telegram (`farm_V3.03.100.txt`)**: `find_tg_ui_coords()` бьёт в правый край кнопки `Send` (без перекрытия `EditText`), пересчитывает координаты после клавиатуры, повторяет `tg://resolve` для кириллицы, а `dump_tg_ui()` использует `timeout` + fallback для `uiautomator`.
* **UI и диагностика**: исправлен горизонтальный скролл вкладок в `LogsScreen.kt`, изолирован слой касаний `ModalNavigationDrawer` (`LocalSlideLayer` / `minActiveLayer`), убрана ложная ошибка `E04` при выключенном/ненастроенном TG-боте, добавлено авто-открытие мастера настройки при смене роли устройства.

---

<a name="english-version"></a>
## 🇬🇧 English Version

### 🏷️ Build Versioning & Indexes (`version_registry.txt`)

* **Version:** `3.03.100` (`versionCode: 303107 → 303112`) · **Comparison:** **`NABL9 · RS`** vs **`NABL4`** (GitHub release)
* **Indexes:** `NABL: Present` (`NABL9`), `RS: Present` (`⚡ Rabbit Speed`), `LS: Absent`, `ADM: Absent`, `A: Absent`
* **Artifacts:** `FARM-ROOT_v3.03.100.apk`, `farm_V3.03.100.txt`

### ⚠️ Note on Sleep, Screen-Off & Autostart Bugs on ColorOS 16

> **[Tag: SLEEP / SCREEN / COLOROS 16]**  
> Issues with **power button screen-off**, **OS boot autostart**, and **background service sleeping/killing** occurred in a set of **ColorOS 16 / Android 16** behaviors (OnePlus PJE110 + KernelSU Next, Oplus App Freezer, and Android 15/16 `BOOT_COMPLETED` / `DATA_SYNC` FGS limits). Full **AOSP / RisingOS / LineageOS / Magisk / APatch** compatibility is preserved using standard Android APIs and universal root hooks.

### 🔧 Code-Level Changes (`NABL9` vs `NABL4`)

1. **[COLOROS 16 + AOSP] Android 16 Adaptation & Clean Termux:**
   * Startup `EACCES` guard before storage permission grant; 1-tap `PermissionHelper.grantAllPermissionsViaRoot()` (`pm grant`, `appops`, `deviceidle whitelist`, `set-standby-bucket active`, `set-inactive false`); root-assisted `StartupAppListActivity` launch in `RomOptimizer.openOemAutostartSettings()`.
   * Termux auto-initialization (`ensureTermuxInitialized`), `inet` (`3003`) group package installation (`ensureTermuxDependencies`), and `env -u LD_LIBRARY_PATH` so Termux `liblzma` never breaks `/system/bin/app_process` (`uiautomator`, `am`, `cmd`).
2. **[SLEEP / SCREEN / COLOROS 16] Power Button & WakeLock Safety:**
   * `VersionSyncManager.acquireTransferScreenLock()`: `SCREEN_BRIGHT_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP` → `PARTIAL_WAKE_LOCK`.
   * `MainShell.kt`: `FLAG_KEEP_SCREEN_ON` scoped strictly to `syncProgress.active == true`.
   * `FarmForegroundService.kt`: `ACTION_SCREEN_OFF` sets `lastUserScreenOffMs`, blocking reactive Happ VPN wake-ups for 35s (`isRecentUserScreenOff`).
   * `FarmStorage.kt` & `farm_V3.03.100.txt`: `isHappVpnEnabled()` verifies Happ package installation; `input keyevent 224` runs only when the display is actually off (`!isInteractive` / `!is_screen_on`).
3. **[BOOT AUTOSTART / COLOROS 16 / ANDROID 15-16]:**
   * `AppPrefs.kt`: `cePrefsOrNull()` (`UserManager.isUserUnlocked` guard), DE storage (`bootPrefs`) mirror, and `boot_id` deduplication (`lastBootIdHandled`).
   * `AndroidManifest.xml` & `BootAutostartReceiver.kt`: `directBootAware="true"`, `LOCKED_BOOT_COMPLETED`, `USER_UNLOCKED`, `AlarmManager` fallback via `ServiceWatchdogReceiver`, and root `am start-foreground-service` fallback.
   * `FarmStorage.syncRootBootAutostartScript()`: manages `/data/adb/service.d/99-farmroot-autostart.sh` for KernelSU Next / Magisk / APatch.
4. **[SLEEP / ANTI-KILL ARMOR / COLOROS 16]:**
   * `AndroidManifest.xml` & `FarmForegroundService.kt`: `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`, `android:stopWithTask="false"`, `CONNECTED_DEVICE` → `SPECIAL_USE` → `DATA_SYNC` priority, `onTaskRemoved()` / `onDestroy()` revival, `WifiManager.WifiLock`, and 3-min `ServiceWatchdogReceiver` `AlarmManager` ticks.
   * `NotificationHelper.kt`: `CH_SERVICE = "farm_service_v2"` with `IMPORTANCE_LOW` (`PRIORITY_LOW`).
   * `applyBackgroundKeepAliveViaRoot()` (every 5 min) & `make_immortal`: `am set-standby-bucket active`, `cmd activity set-inactive false`, `BOOT_COMPLETED`/`AUTO_START` appops, and `oom_score_adj = -1000` for app, Termux, and engine PIDs.
5. **[RS UI SPEED]:**
   * `FarmViewModel.applyOptimisticAction()` & `FarmRuntimeBus.mutationSeq` for instant UI updates without poll-loop revert.
   * Cached `RomOptimizer.detect()`, single-pass `buildSnapshot(prebuilt)` in `dispatchLocalAction()`, cached `readVersions()` / `scriptVer` / 4s root `tun` check, non-blocking `resume`, and `tween(110)` in `DcsSwitch`.
6. **[AUTO ENGINE LAUNCH]:**
   * `FarmForegroundService.startFarmMode()` & `onFarmResumedAsync()` launch the script immediately (`!prefs.scriptManuallyStopped`); `FarmStorage.startFarmScript()` uses a cgroup-detached wrapper (`/sys/fs/cgroup/cgroup.procs`, `/dev/cpuctl/cgroup.procs`, `/dev/cpuset/cgroup.procs`, `setsid`, `oom_score_adj = -1000`).
7. **[TELEGRAM / HAPP VPN / UI vs `NABL4`]:**
   * Dynamic Happ package/activity resolution, `/proc/net/dev` `tun` check, `wm size` adaptive taps, and `isHappButtonLitByScreenshot()` ring verification.
   * `find_tg_ui_coords()` right-edge `Send` tap, keyboard-shift coordinate refresh, Cyrillic `tg://resolve` retry, `uiautomator` timeouts, `LogsScreen` horizontal tab scroll fix, `ModalNavigationDrawer` layer isolation, clean diagnostics without false `E04`, and auto-onboarding on Role switch.
