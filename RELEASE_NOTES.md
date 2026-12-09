# 🌾 FARM-ROOT V3.03.100 (`NABL14 · RS`) vs `NABL9` (GitHub) — Release Notes

> **Версия приложения:** `3.03.100` (`versionCode: 303112 → 303117`)  
> **Сравнение:** актуальная сборка **`NABL14 · RS`** относительно последнего актуального релиза **`NABL9 · RS`** на GitHub (`commit fffd294`)  
> **Активные индексы (`version_registry.txt`):** `NABL: Present` (`NABL14`), `RS: Present` (`⚡ Rabbit Speed`), `LS: Absent`, `ADM: Absent`, `A: Absent`  
> **Артефакты релиза:** `FARM-ROOT_v3.03.100.apk`, `assets/farm/farm_V3.03.100_aosp.txt`, `assets/farm/farm_V3.03.100_coloros.txt`  
> **Совместимость:** Два независимых режима — классический AOSP/RisingOS/LineageOS (мозг от `NABL4` с фиксами отчётов/UI) и адаптированный ColorOS 16 / Android 16 (OnePlus PJE110, Oppo, Realme, KernelSU Next).

[⬇️ English version below](#english-version)

---

## 🇷🇺 Русская версия

### 🏷️ Маркировка сборки и индексы (`version_registry.txt`)

* **`NABL14`** (*Not Available But Large N*) — 14-я крупная сборка версии `V3.03.100` (`versionCode 303117`, устанавливается поверх актуального релиза на GitHub **`NABL9`** `#303112` и всех промежуточных сборок).
* **`⚡ RS` (*Rabbit Speed* — `Present`)** — оптимизация быстродействия и мгновенной отзывчивости UI (асинхронный `ALogger`, кэширование, оптимистичные обновления, пошаговый `LazyColumn`, сохранение вкладок без лагов).
* **`LS` (*Long Support*)** — `Absent` | **`👑 ADM` (*Admin*)** — `Absent` | **`A<N>`** — `Absent`.

---

### 🔧 Пошаговые изменения относительно актуального релиза `NABL9` (GitHub `fffd294`)

#### 1. `[NABL10]` Ускорение вкладок, послойная изоляция, интервалы и полные отчёты в систему
* **Перевод экранов на `LazyColumn` и фоновый IO (`DashboardScreen.kt`, `SystemScreen.kt`, `FarmViewModel.kt`, `NotificationHelper.kt`, `FarmStorage.kt`):**
  * Переведены `DashboardScreen` и `SystemScreen` с тяжёлого `Column + verticalScroll` на ленивый рендер `LazyColumn`.
  * Обновление системных разрешений (`refreshLocalPermissionsAndChannels`) и списка Bluetooth-устройств (`refreshPairedBtDevices`) вынесено в `Dispatchers.IO`.
  * В `NotificationHelper` добавлено кэширование `channelsInitialized`, чтобы каналы уведомлений не пересоздавались при каждом переходе.
  * В `FarmStorage.readText()` и `readLinesSafe()` убраны лишние `RootShell.exec("cat ...")` вызовы для несуществующих файлов в читаемых каталогах `/sdcard`.
  * В `AppModels.kt` добавлена поддержка кириллицы (`м`, `ч`, `с`) в `parseIntervalFlexible`, модель `StatusReportItem` и поля `FarmSnapshot.nextReportEpoch` / `statusReports`.
* **Надёжные интервалы отчётов (`SystemScreen.kt`, `FarmStorage.kt`, `FarmViewModel.kt`, `farm_V3.03.100*.txt`):**
  * В `SystemScreen` добавлены пресеты (`5м`, `15м`, `30м`, `1ч`, `2ч`), ручной ввод и живой обратный отсчёт до следующего отчёта; в `FarmPaths` добавлены `nextReportFile` (`next_report.txt`) и `statusReportsFile` (`status_reports.jsonl`).
  * В `process_app_commands()` скрипта добавлена команда `set_report_interval` с немедленным пересчётом `NEXT_REPORT` и записью в `DASHBOARD_NEXT_REPORT_FILE`.
* **Полные многострочные отчёты в систему (`NotificationHelper.kt`, `Protocol.kt`, `LogsScreen.kt`, `farm_V3.03.100*.txt`):**
  * В `LogsScreen` добавлена отдельная верхняя вкладка **«Отчёты»** с кнопками ручной отправки и очистки.
  * Функция `generate_report()` сохраняет полный отчёт `build_status_text()` в `status_reports.jsonl` и отправляет его через `emit_app_event` без потери переносов строк (`jq -cn` / `awk`), а `NotificationHelper.postEventNotification()` выводит его в системное уведомление Android через `BigTextStyle` даже при выключенном Telegram-боте.
  * В `Protocol.kt` добавлена сериализация `nextReportEpoch` и `statusReports` для синхронизации между Фермой и Админом.

#### 2. `[NABL11]` Устранение UI-фризов (1–4с), гарантированная форма отчётов `V2.9.3.26` и стабилизация ядра
* **Устранение блокировок главного потока (`ALogger.kt`, `MainShell.kt`, `BotsScreen.kt`, `LogsScreen.kt`, `DcsComponents.kt`, `RomOptimizer.kt`):**
  * Выявлены кадры по `1100–3950 мс` в `dumpsys gfxinfo`: причина — синхронная запись `ALogger.log()` с главного UI-потока на `/sdcard` (FUSE) и отправка в `remoteSyncSink` по Bluetooth RFCOMM сокету под `writeLock`.
  * `ALogger.kt` полностью переписан на неблокирующую очередь `ConcurrentLinkedQueue` + выделенный однопоточный `ExecutorService` (`farm-alogs-io`) + троттлинг UI StateFlow (300 мс) + `currentTailText(80)`.
  * В `FarmStorage` ограничены размеры `alogsTail` (80 строк) и остальных хвостовых логов (160 строк).
  * В `MainShell.kt` добавлен `TabHostContent` с удержанием открытых вкладок в памяти, убрана `AnimatedVisibility` у `FloatingPillNavBar`, в `DcsComponents.kt` `UUID.randomUUID()` (`SecureRandom`) заменён на `AtomicLong`, в `RomOptimizer.kt` SIM-статус закэширован на 30с, в `BotsScreen.kt` 1-секундный тик изолирован внутри `BotBatchCountdownText`, в `LogsScreen.kt` лог-текст разбит по 25 строк на элемент `LazyColumn`.
* **Полная форма отчётов `V2.9.3.26` (`FarmStorage.kt`, `FarmForegroundService.kt`, `LogsScreen.kt`, движок):**
  * Отфильтрована устаревшая короткая заглушка `"Статус фермы обновлён"` в `readEvents()`.
  * Добавлены `buildFullStatusReportText()`, `ensureInitialStatusReport()` и `generateAndSendReportNow()` в `FarmStorage`, автовызов `ensureInitialStatusReport()` при старте `startFarmMode()`, а также `generate_report` при запуске `--core`.
  * Сверху во вкладке `Логи → Отчёты` выведена живая карточка полной формы отчёта статуса формата `V2.9.3.26`.
* **Устранение серийных зависаний `E06` и убийств watchdog (`farm_V3.03.100_coloros.txt`):**
  * Обнаружены зависания `63–146с` из-за блокирующего DNS-резолва `curl` на мёртвом VPN и зависаний `dumpsys` / `pm list packages` / `su`.
  * Все вызовы `curl` (таймауты на уровне `timeout 12/15/20/25`), `dumpsys`, `su -c` и `pm list packages` (кэширование на 120с) обёрнуты в строгие лимиты времени.
  * Добавлены `touch_heartbeat <stage>` и `CORE_STAGE_FILE` внутри `wait_happ_vpn_state`, `reconnect_happ_vpn` и цикла `--core`, `HEARTBEAT_TIMEOUT` увеличен до `90с` с мягким `TERM -> KILL`, `LOW_BAT_COOLDOWN` увеличен до `600с`.

#### 3. `[NABL12]` Восстановление слайдинга разделов и бутерброд-меню, разморозка шторки и 1-тап переход
* **Восстановлен слайдинг и 1-тап на `FloatingPillNavBar` (`MainShell.kt`):**
  * Возвращены `key(item.tab)`, `rememberSlideTargetState()`, `slideState.slideTouches` и `.dcsSlideClickable(..., triggerOnSlide = true, showIndication = false)` на все 4 кнопки панели разделов.
* **Исправление статичного зависания шторки и слайдинга в ней (`DcsComponents.kt`, `MainShell.kt`):**
  * Убрано безусловное поглощение событий `PointerEventPass.Main` в `dcsLayerBlocker` и снят `.dcsLayerBlocker` с `DcsDrawerContent`, так как это блокировало жесты `ModalNavigationDrawer`.
  * Выстроена строгая 3-уровневая изоляция слоёв: вкладки — слой `0`, `FloatingPillNavBar` / `PopupOverlay` — слой `1`, открытая шторка `DcsDrawerContent` — слой `2`, модальные диалоги и `busyText` — слой `3`.
  * Языковые кнопки (`🇷🇺 Русский` / `🇬🇧 English`) в шторке переведены на `dcsTileTouchGlow`.
  * В `SlideInteractionController` убран агрессивный перехват `dx > 20f` без смены кликабельной цели (ломавший свайп шторки/попапов и вызывавший ложную блокировку второго тапа), добавлен сброс `suppressClicksUntilMs` в `onPointerDown`, учёт `startLayer`, свободная зона левого края (`posInRoot.x < 56f` на слое `0`) для свайпа открытия шторки, и очистка свечения в `dcsTrackPointerGlow` при выходе пальца за границы элемента.

#### 4. `[NABL13]` Архитектура «Два мозга ОС» (`AOSP (NABL4)` vs `ColorOS`)
* **Раздельные движки в APK (`assets/farm/farm_V3.03.100_aosp.txt` и `farm_V3.03.100_coloros.txt`):**
  * `farm_V3.03.100_aosp.txt` (`# FARM_OS_BRAIN=AOSP`): чистая проверенная основа 4-й сборки (`3cfd9aa`, `NABL4`), в которую перенесены только общие исправления приложения и отчётов (`STATUS_REPORTS_FILE`, многострочный `emit_app_event`, `build_status_text`, `generate_report` + автоотчёт при запуске, `set_report_interval`, `send_report`, подавление ложной `E04` без TG).
  * `farm_V3.03.100_coloros.txt` (`# FARM_OS_BRAIN=COLOROS`): движок с полной адаптацией под ColorOS 16 / KernelSU Next.
* **Две независимые ветки системного кода в приложении (`AppModels.kt`, `RomOptimizer.kt`, `AppPrefs.kt`, `FarmStorage.kt`, `BootAutostartReceiver.kt`, `FarmForegroundService.kt`, `VersionSyncManager.kt`):**
  * Добавлен `OsBrainMode` (`AUTO`, `AOSP`, `COLOROS`) с DirectBoot-хранением (`bootPrefs`) и `RomOptimizer.recommendedOsBrain()`.
  * При активном мозге `AOSP`: вызываются оригинальные ветки `NABL4` (установка `pkg install` через `su $TUID`, запуск через `nohup`, пакет `com.happproxy`, типы FGS `CONNECTED_DEVICE | DATA_SYNC`, классический `BootAutostartReceiver` без `service.d` и без `ServiceWatchdogReceiver`).
  * При активном мозге `COLOROS`: работают все адаптации ColorOS 16 (KernelSU/Termux группа `3003`, `unset LD_LIBRARY_PATH`, cgroup-отвязанный wrapper, `DirectBoot`, `/data/adb/service.d`, `SPECIAL_USE` FGS, `WifiLock`, автопоиск пакетов Happ VPN).
* **Автоопределение и ручное переключение (`OnboardingScreen.kt`, `SystemScreen.kt`, `FarmViewModel.kt`):**
  * На Шаге 2 мастера настройки (`OnboardingScreen`) и в разделе `Система` (`SystemScreen`) добавлена карточка `OsBrainSelectorCard` и индикатор активного мозга, а `FarmViewModel.setOsBrainMode()` при переключении автоматически устанавливает нужный скрипт и перезапускает движок.

#### 5. `[NABL14]` Устранение утечки нажатий скрытых вкладок + актуализация описаний относительно `NABL9`
* **Исправлена критическая утечка нажатий скрытых вкладок (`DcsComponents.kt`, `MainShell.kt`):**
  * **Корневая причина:** в `TabHostContent` при переключении с `DASHBOARD` на `SYSTEM` скрытая вкладка пропускала стадию `measure()` через `layout(0, 0) {}`, поэтому `.onGloballyPositioned` на её кнопках не вызывался заново и цели в `SlideInteractionController.targets` оставались со старым `layer = 0` и координатами на экране. При пролистывании `SystemScreen` палец попадал в призрачные кнопки `DASHBOARD` (например, `run_full` и `reset_all`).
  * **Решение:** в `dcsLayerBlocker`, `dcsSlideClickable` и `dcsTileTouchGlow` добавлена реактивная выгрузка из контроллера через `DisposableEffect(controller, id, isLayerActive)` и проверку `isLayerActive = slideLayer >= 0` (при переключении вкладки цели скрытой вкладки мгновенно удаляются через `unregister`), в `SlideInteractionController.hitTestBest` добавлен жёсткий фильтр `entry.layer < 0`, усилена отсечка вертикального скролла от слайда (`dy > 16f && dy > dx * 1.15f`), а в `TabHostContent` добавлен `.zIndex(...)` и блокировка `PointerEventPass.Initial` при `!active`.
* **Актуализация `InfoModalDialog` и `RELEASE_NOTES.md` по правилу `versioning_rules.md`:**
  * Базой сравнения выставлен последний актуальный релиз на GitHub (`NABL9`).
  * Описание в окне «О программе» (`InfoModalDialog`) переписано простым пользовательским языком без перегрузки кодом, а в `RELEASE_NOTES.md` сохранена полная техническая детализация сборок `NABL10`–`NABL14`.

---

<a name="english-version"></a>
## 🇬🇧 English Version

### 🏷️ Build Versioning & Indexes (`version_registry.txt`)

* **Version:** `3.03.100` (`versionCode: 303112 → 303117`) · **Comparison:** **`NABL14 · RS`** vs latest GitHub release **`NABL9 · RS`** (`commit fffd294`)
* **Indexes:** `NABL: Present` (`NABL14`), `RS: Present` (`⚡ Rabbit Speed`), `LS: Absent`, `ADM: Absent`, `A: Absent`
* **Artifacts:** `FARM-ROOT_v3.03.100.apk`, `assets/farm/farm_V3.03.100_aosp.txt`, `assets/farm/farm_V3.03.100_coloros.txt`

### 🔧 Technical Changelog (`NABL14 · RS` vs `NABL9` on GitHub)

1. **`[NABL10]` Section Speed, Layer Isolation, Report Intervals & Full System Notifications:**
   * Converted `DashboardScreen` and `SystemScreen` to `LazyColumn`; moved `refreshLocalPermissionsAndChannels()` and `refreshPairedBtDevices()` onto `Dispatchers.IO`; cached `NotificationHelper.channelsInitialized`; eliminated redundant `su cat` spawns in `FarmStorage.readText()` / `readLinesSafe()`.
   * Added report presets (`5m`–`2h`), custom parser with Cyrillic support (`AppModels.parseIntervalFlexible`), live countdown (`nextReportEpoch`), and `set_report_interval` command in the shell engine resetting `NEXT_REPORT`.
   * Preserved newlines in `emit_app_event()`, wrote full `V2.9.3.26` multi-line `build_status_text()` reports to `status_reports.jsonl`, rendered them via `BigTextStyle` system notifications even when Telegram is off, synced them via `Protocol.kt`, and added the **Reports** tab in `LogsScreen`.
2. **`[NABL11]` Zero-Freeze UI (1–4s Fix), V2.9.3.26 Reports Form & Watchdog Stability:**
   * Replaced blocking Main-Thread disk/Bluetooth socket writes in `ALogger.kt` with `ConcurrentLinkedQueue` + single background `farm-alogs-io` executor + 300ms throttled UI emissions + `currentTailText(80)`.
   * Added persistent `TabHostContent` in `MainShell.kt`, removed `AnimatedVisibility` layout thrashing on `FloatingPillNavBar`, replaced `UUID.randomUUID()` with `AtomicLong` in `DcsComponents.kt`, cached 30s SIM lookups in `RomOptimizer.kt`, isolated 1s bot countdowns in `BotBatchCountdownText` (`BotsScreen.kt`), and chunked log rendering by 25 lines in `LogsScreen.kt`.
   * Filtered legacy `"Статус фермы обновлён"` stubs in `FarmStorage.readEvents()`, added `ensureInitialStatusReport()` at startup, and placed a live `V2.9.3.26` form card at the top of `Logs -> Reports`.
   * Hardened `farm_V3.03.100_coloros.txt` against 63–146s `E06` hangs: added explicit `timeout` guards on `curl`, `dumpsys`, `su -c`, and cached `pm list packages`; added `touch_heartbeat <stage>` + `CORE_STAGE_FILE` inside `wait_happ_vpn_state` / `reconnect_happ_vpn`; raised `HEARTBEAT_TIMEOUT` to `90s` (`TERM -> KILL`) and `LOW_BAT_COOLDOWN` to `600s`.
3. **`[NABL12]` Nav Bar Slide, Unfrozen Burger Drawer & Single-Tap Tabs:**
   * Restored `key(item.tab)`, `rememberSlideTargetState()`, `slideState.slideTouches`, and `.dcsSlideClickable(..., triggerOnSlide = true, showIndication = false)` on `FloatingPillNavBar`.
   * Removed Main-pass event consumption from `dcsLayerBlocker` and detached `dcsLayerBlocker` from `DcsDrawerContent`, establishing clean 3-tier layering (`0 = tabs`, `1 = navbar/popups`, `2 = open drawer`, `3 = modals`), upgrading drawer language toggles to `dcsTileTouchGlow`, and updating `SlideInteractionController` (removed aggressive `dx > 20f` non-target hijack, cleared `suppressClicksUntilMs` on `onPointerDown`, enforced `startLayer`, kept left screen edge free for drawer swipe-open, and cleared out-of-bounds glow in `dcsTrackPointerGlow`).
4. **`[NABL13]` Dual OS Brain Architecture (`AOSP NABL4` vs `ColorOS`):**
   * Packaged two independent engines: `farm_V3.03.100_aosp.txt` (exact `NABL4` base `3cfd9aa` with only app/report `V2.9.3.26` fixes ported) and `farm_V3.03.100_coloros.txt` (ColorOS 16 / KernelSU Next adaptation).
   * Branched OS-specific system code across `AppModels.kt` (`OsBrainMode`), `RomOptimizer.kt` (`recommendedOsBrain()`), `AppPrefs.kt` (DirectBoot `bootPrefs` support), `FarmStorage.kt` (`checkAndInstallDependenciesAosp()`, `nohup` launch vs wrapper, Happ resolution, `service.d`), `BootAutostartReceiver.kt`, `FarmForegroundService.kt` (`startForegroundCompat()`, `applyBackgroundKeepAliveViaRoot()`, `ServiceWatchdogReceiver`, `handleBootAutostart()`), and `VersionSyncManager.kt`.
   * Added `OsBrainSelectorCard` in Onboarding Step 2 and `SystemScreen` + automatic engine re-installation via `FarmViewModel.setOsBrainMode()`.
5. **`[NABL14]` Hidden-Tab Ghost Click Elimination & NABL9 Baseline Alignment:**
   * Fixed ghost clicks from hidden tabs (e.g., `DASHBOARD` buttons triggering while scrolling `SYSTEM`) caused by `TabHostContent` skipping child `measure()` and leaving stale `layer = 0` bounds in `SlideInteractionController.targets`: added `isLayerActive = slideLayer >= 0` reactive unregistration in `DisposableEffect` across `dcsLayerBlocker`, `dcsSlideClickable`, and `dcsTileTouchGlow`, enforced `entry.layer < 0` exclusion in `hitTestBest`, tightened scroll cancellation (`dy > 16f && dy > dx * 1.15f`), and added `.zIndex(...)` + `!active` pointer blocking in `TabHostContent`.
   * Aligned `InfoModalDialog` and `RELEASE_NOTES.md` baseline against the actual latest GitHub release (`NABL9`), keeping `InfoModalDialog` in plain user-friendly wording and `RELEASE_NOTES.md` in full technical detail.
