# 🌾 FARM-ROOT V3.03.100 (`NABL14 · RS`) — Android App + Termux Automation Engine

[⬇️ English version below](#english-version)

---

## 🇷🇺 Русская версия

> ### 📱 Нативное Android-приложение (`FARM-ROOT_v3.03.100.apk`)
> **FARM-ROOT** — это двухкомпонентная система автоматизации Telegram-ботов на Android в фирменном визуальном стиле **DCS V11.90** (`17` «живых» тем, тактильный отклик `L-Haptics`, скользящие жесты и кэшированные векторные иконки).  
> Один и тот же APK работает в двух ролях: на **телефоне-ферме (с root)** как локальный контроллер и фоновый сервис, а на **админском телефоне (без root)** — как удалённый пульт управления по Bluetooth или Wi-Fi/Tailscale.  
> **Клиент для ПК (`.exe` — в планах / в разработке):** отдельное приложение для Windows сейчас разрабатывается и проходит тестирование, поэтому в текущий релиз не входит.

---

### 🔄 Краткое сравнение с прошлой версией (`V2.9.2.10` → `V3.03.100`)

* **Полноценное приложение вместо терминала:** нативный интерфейс на Jetpack Compose с 4-шаговым мастером настройки, визуальным конструктором ботов/батчей и планшетным горизонтальным режимом.
* **Автономное управление без интернета и Telegram:** добавлена локальная шина `App ↔ Engine` — запуск, пауза, перенос таймеров и просмотр логов работают даже при недоступности Telegram API.
* **Мульти-админ P2P и независимость фермы:** одновременное подключение нескольких админских устройств по Bluetooth и Wi-Fi/TCP без паузы фермы при уходе админов в офлайн, плюс прямой обмен APK-сборками «по воздуху».
* **Надёжное автовосстановление Happ VPN и защита от сна:** автоматический подъём VPN при обрыве моста и перед запуском ботов (даже без TG-бота), `PARTIAL_WAKE_LOCK`, `oom_score_adj = -1000` и контроль оптимизации батареи.
* **Интерактивный справочник `E01–E30`, Тихий режим и оптимизация `RS`:** точечный перенос конкретных батчей, отладочный канал `ALOGS`, ускоренная отрисовка списков/иконок и единый реестр версий `version_registry.txt`.

---

### 🧭 Подробное описание всех функций приложения (что делает, как и для чего)

#### 1. Мастер первичной настройки (4 шага)
Помогает быстро развернуть ферму или подключить админский телефон с нуля без ручной правки конфигов:
1. **Выбор роли и оформления:** определяет устройство (`Ферма` с root или `Админ` без root), позволяет сразу выбрать язык (`RU/EN`) и тему оформления DCS.
2. **Проверка окружения:** проверяет наличие root-доступа, утилит Termux (`curl`, `jq`), распаковывает и проверяет скрипт ядра (`--selftest`).
3. **Системные разрешения:** пошагово проверяет и выдаёт права на уведомления, наложение поверх окон, доступ ко всем файлам, изменение настроек экрана и **раздельное отключение оптимизации батареи для `FARM-ROOT` и `Termux`**, чтобы система не усыпляла ферму ночью.
4. **Настройка связи:** выбор канала подключения (`Bluetooth RFCOMM` или `Wi-Fi / Tailscale TCP`), автопоиск фермы в локальной сети и установка пароля доступа.

#### 2. Вкладка «Главная / Панель» (`Dashboard`)
Главный пульт быстрого контроля состояния фермы в реальном времени:
* **Карточки телеметрии:** показывают состояние работы (`Активна` / `На паузе`), статус скрипта и связи (`Ферма ↔ Админ`), **отклик от фермы (RTT в мс)**, количество подключённых админов, статус **Happ VPN** и Telegram-бота, уровень заряда и расчётное время до `100%` зарядки.
* **Предупреждение о батарее:** автоматически сигнализирует, если на устройстве не отключена оптимизация энергопотребления.
* **Кнопки быстрого управления:**
  * **Старт / Пауза** — запускает или ставит на паузу автоматическое выполнение циклов.
  * **Полный цикл** — немедленно запускает последовательный прогон всех включённых ботов.
  * **Переподключить Happ VPN** — вручную проверяет и перезапускает клиент Happ VPN до поднятия `tun`-туннеля.
  * **Диагностика** — запускает комплексную самопроверку сети, Telegram API, VPN, прав и зависимостей.
  * **Экстренный стоп** — моментально прерывает выполняемый макрос и ставит ферму в безопасное состояние.
* **Ближайшие таймеры:** отображает список ближайших к запуску ботов и батчей с обратным отсчётом до секунды.

#### 3. Вкладка «Боты» (`Bots`)
Центр управления очередью, ботами и сложными расписаниями:
* **Мастер добавления бота (`+ Добавить`):** в 4 шага создаёт карточку нового бота (имя, эмодзи, `@username`, количество и тип команд) без ручного создания файлов.
* **Карточки ботов и очередь:** позволяют включать/выключать бота (`ON/OFF`), менять порядок в очереди и запускать любого бота вручную одной кнопкой.
* **Конструктор батчей (команд):** у каждого бота может быть несколько независимых расписаний (`b1`, `b2`...):
  * `⏱ Интервал` — запуск каждые `N` минут/часов (`02:30`, `45m`, `2h`);
  * `🕐 По времени` — запуск в фиксированное время суток (`@09:00`, `@21:30`) с учётом часового пояса устройства;
  * `⚡ Одноразовая / X-разовая` — выполнение заданное число раз (`xN` повторов за раз, `rN` оставшихся циклов) с автоматическим удалением после завершения.
* **Точечный «Перенос на 1 цикл» и сброс таймеров:** позволяет сдвинуть время запуска на `+15м` (для однобатчевых ботов) или задать точное время ожидания; при наличии 2+ батчей перенос разблокируется только после выбора конкретного батча через `✏️`, чтобы случайно не сбить остальные расписания.

#### 4. Вкладка «Логи» (`Logs`)
Инструмент контроля выполнения команд и поиска причин сбоев:
* **Потоковые журналы и отчёты:** раздельное чтение логов локальных событий (`app_events`), **системных отчётов статуса (`status_reports.jsonl` — отдельная вкладка «Отчёты» сверху)**, выполнения макросов (`macro.log`), отчётов сборов (`macro_report.log`), ошибок и перезапусков (`crashes.log`), подробного журнала (`verbose.log`), диагностики (`diag_report.log`) и отладочного канала **`ALOGS`** (фокус окон, нажатия, состояние сети, Happ VPN). Полный отчёт статуса фермы (формата `V2.9.3.26`) автоматически отправляется напрямую в системные уведомления Android даже без Telegram.
* **Справочник кодов ошибок `E01–E30`:** встроенный каталог с расшифровкой каждого кода, вероятной причиной и пошаговой инструкцией по устранению.

#### 5. Вкладка «Система» (`System`)
Все настройки устройства, безопасности, связи и обслуживания:
* **Подключённые администраторы (на ферме) и допуск:** при подключении нового админа ферма запрашивает подтверждение (`Принять / Отклонить`) с опцией **«Запомнить до принудительного отключения»** (привязка по уникальному идентификатору устройства). Сверху вкладки отображается список всех активных админов с кнопкой мгновенного отключения. Админы работают строго как пульт — их отключение никогда не останавливает работу фермы.
* **Защита пароля:** при настройке подключения на админе вводится только пароль для входа; блок **«Изменение пароля на ферме»** заблокирован до факта успешной авторизации.
* **Темы, язык и отклик:** выбор из `17` тем DCS, переключение `RU/EN`, настройка вибро-отклика `L-Haptics`, а в горизонтальном режиме на планшетах и экранах интерфейс перестраивается в двухпанельный макет с левым меню.
* **Тихий режим (`Quiet Mode`) и «Сон экрана»:** настройка ночного/тихого окна без уведомлений, раздельное управление Telegram-ботом и Telegram-уведомлениями, а также автоматическое выключение экрана после макроса с настраиваемой задержкой.
* **Обмен APK и скриптами (`Version Sync`):** прямая передача APK по P2P между Фермой и Админом с проверкой `SHA-256` (root-установка на ферме и системный `PackageInstaller` на админе), а также загрузка пользовательского скрипта.
* **Обслуживание и защита от Doze:** кнопки трёхуровневого перезапуска (только UI / мягкий перезапуск с движком / жёсткая перезагрузка телефона), автозапуск после загрузки ОС и снятие системных ограничений под прошивку.

#### 6. Окно информации о приложении (`i`)
Содержит краткую справку, схему работы, карточку разработчика и **является единственным местом в интерфейсе**, где отображается актуальный индекс сборки и активные метки версии (сейчас — `NABL14 · RS`).

---

### 🏷️ Система версионирования, индексов сборок и реестр `version_registry.txt`

Начиная с данного релиза в `FARM-ROOT` (а также во всех дальнейших обновлениях текущих проектов и при создании новых проектов) действует единый стандарт учёта сборок, версий и индексов через файл [`version_registry.txt`](./version_registry.txt).

* **Реестр `version_registry.txt`:** для каждой версии создаётся отдельный блок с датой (отделённый пустой строкой от предыдущей версии), номером версии, счётчиком сборки и статусом всех индексов в формате **`Присутствует` / `Отсутствует`**. При выпуске новой версии счётчик сборки сбрасывается и начинается заново, а статусы индексов выставляются с нуля под новую ветку.
* **`NABL<N>` (*Not Available But Large N*, сейчас — `NABL14`):** означает, что на раннем этапе пошаговый автоматический учёт попыток сборки не вёлся, но среди крупных сборок/релизов данной версии по оценке самого разработчика набралось примерно `N` (`4`) попыток до фиксации в реестре. При продолжении работы над текущей версией дальнейшие пересборки повышают этот счётчик.
* **Будущая метка `A<N>`:** стандартный автоматический счётчик сборки для новых версий и сборок с нуля. Показывает точное количество попыток/пересборок, которое ушло на получение версии, готовой к релизу (`A1`, `A2`, `A3`...).
* **`LS` (*Long Support*):** сборки с долгосрочной поддержкой, которые продолжают обслуживаться и получать исправления багов даже после выхода следующего мажорного поколения (вплоть до 7 и более лет). Оптимальный выбор для старых устройств или случаев, когда новая ветка работает медленнее. Если релиз `LS` выходит со 100%-й готовностью без планов на скорое крупное обновление, значение после точки может превышать `100` (`150`, `200` и т.д.). Решение о переводе ветки в `LS` принимает исключительно разработчик/пользователь.
* **`⚡ RS` (*Rabbit Speed*, в текущем релизе — `Присутствует`):** версии с усиленной оптимизацией производительности (в стандартном режиме и/или в режиме энергосбережения), дающей кратный прирост отзывчивости и скорости работы. Добавляется исключительно по итогам пользовательской проверки и подтверждения.
* **`👑 ADM` (*Admin*, в текущем релизе — `Отсутствует`):** закрытые административные сборки с эксклюзивными инструментами управления и отладки для ограниченного круга пользователей или платного распространения.
* **Правило отображения в UI:** индексы сборок и версий никогда не перегружают главный интерфейс — в приложении они отображаются **только внутри окна информации о программе (`i`)**.

---

### 🗂 Структура каталогов базы данных

База полностью обратно совместима с серией `V2.9.x` и располагается в `/sdcard/farmvers/`:
* `versions/farm_current.txt` — активный исполняемый скрипт ядра (зеркалируется в `~/farm_root.txt`);
* `database/bots/<id>/` — карточки ботов (`name.txt`, `icon.txt`, `domain.txt`, `enabled.txt`, `upgradeable.txt`, `batches.txt`);
* `database/queue/order.txt` — порядок ботов в очереди;
* `database/timers/target_<botId>_<batchId>.txt` — целевые метки времени запуска каждого батча;
* `database/logs/` — `macro.log`, `macro_report.log`, `crashes.log`, `verbose.log`, `diag_report.log`, `alogs_tg_bots.log`;
* `database/settings/` — интервалы, настройки `Quiet Mode`, `screen_off_delay`, флаги уведомлений и Happ VPN;
* `database/state/` — `heartbeat.txt`, `app_cmd_queue/`, `app_cmd_results/`, `app_events.jsonl`, `app_active.txt`, счётчики `recovery_*`.

---

### ⚠️ Важное предупреждение

* Программа предназначена **исключительно для личной автоматизации** ваших собственных рутинных сборов и тестирования.
* Не передавайте посторонним токен Telegram-бота (`tg_config.txt`) и пароль P2P-транспорта.
* На телефоне-ферме root-доступ и отключение оптимизации батареи (для `FARM-ROOT`, `Termux` и `Happ VPN`) обязательны для стабильной круглосуточной работы в фоне.

---

### 👤 Разработчик и контакты

* **Автор проекта:** `LKS` (`LukesElsv`) — движок фермы, Android-приложение (Ферма + Админ), P2P-транспорт и дизайн DCS.
* **Telegram:** [@LKSDMD](https://t.me/LKSDMD)
* **Email:** `diamondproto.help@gmail.com`
* **TikTok:** [@lukaelsv](https://www.tiktok.com/@lukaelsv)

---

<a name="english-version"></a>
## 🇬🇧 English Version

> ### 📱 Native Android Application (`FARM-ROOT_v3.03.100.apk`)
> **FARM-ROOT** is a dual-component Telegram bot automation platform for Android built with the **DCS V11.90** visual system (`17` live themes, `L-Haptics`, touch gestures, and cached vector icons).  
> A single APK operates in two roles: **Farm** (rooted local controller + background survival service) and **Admin** (non-root remote console over Bluetooth or Wi-Fi/Tailscale).  
> **Windows PC Client (`.exe` — Planned / In Development):** a standalone desktop client is currently in development and not yet fully tested, so it is not included in this release.

---

### 🔄 Quick Comparison vs Previous Generation (`V2.9.2.10` → `V3.03.100`)

* **Native App Instead of Terminal:** Jetpack Compose UI with a 4-step setup wizard, visual bot/batch editor, and adaptive tablet landscape layout.
* **Offline Control Without Telegram:** atomic local IPC bus (`App ↔ Engine`) allows starting/pausing, shifting timers, and reading logs even when Telegram API is unreachable.
* **Multi-Admin P2P & Farm Independence:** simultaneous admin connections over Bluetooth/Wi-Fi without pausing the Farm when admins go offline, plus direct over-the-air APK sharing.
* **Automatic Happ VPN Recovery & Doze Armor:** automatic VPN restoration on bridge drop and before bot runs (even with Telegram bot disabled), `PARTIAL_WAKE_LOCK`, `oom_score_adj = -1000`, and battery-exemption checks.
* **Error Catalog `E01–E30`, Quiet Mode & `RS` Speed:** per-batch 1-cycle rescheduling, isolated `ALOGS` diagnostics, optimized lists/icons, and unified `version_registry.txt` tracking.

---

### 🧭 Feature Guide (What Every Module Does & Why)

1. **4-Step Onboarding Wizard (`OnboardingScreen`):**
   * Auto-detects role (`Farm` vs `Admin`) and lets you pick language (`RU/EN`) & DCS theme;
   * Verifies root, Termux utilities (`curl`, `jq`), and installs/self-tests the core script;
   * Checks permissions including **separate battery optimization exemptions** for `FARM-ROOT` and `Termux`;
   * Configures Bluetooth RFCOMM or Wi-Fi/Tailscale TCP transport and pairing password.
2. **Dashboard (`DashboardScreen`):**
   * Real-time telemetry cards: Farm status (`Active`/`Paused`), engine/link state, **Farm Ping (RTT ms)**, connected admins count, **Happ VPN** & TG bot status, battery level & estimated time to `100%`, plus battery optimization warnings.
   * Quick actions: **Start / Pause**, **Full Cycle**, **Reconnect Happ VPN**, **Run Diagnostics**, and **Emergency Stop**, followed by live 1-second countdowns for upcoming bots.
3. **Bots & Schedules (`BotsScreen`):**
   * 4-step **Add Bot Wizard**, queue ordering, `ON/OFF` switches, and 1-tap single-bot runs;
   * Multi-batch schedule builder (`⏱ Interval`, `🕐 At Time @HH:MM`, `⚡ One-shot / X-times xN / rN`);
   * Safe **1-Cycle Reschedule** (`+15m` quick shift for single-batch bots; multi-batch bots require selecting the exact batch via `✏️`).
4. **Logs & Diagnostics (`LogsScreen`):**
   * Separate log streams (`app_events`, **dedicated `Reports` tab with full status reports**, `macro.log`, `macro_report.log`, `crashes.log`, `verbose.log`, `diag_report.log`, and `ALOGS`) plus the interactive **`E01–E30` Error Catalog** with causes and fixes. Full multi-line status reports (`V2.9.3.26` format) are delivered directly into Android system notifications even without Telegram.
5. **System & Security (`SystemScreen`):**
   * **Connected Admins & Trust:** admission prompt (`Accept / Reject` with persistent *"Trust until manual disconnect"*), instant 1-tap kick on Farm, and independent Farm operation (admins never pause the Farm when offline);
   * **Locked Password Change:** Admin settings only accept the login password; changing the Farm's password stays locked until login succeeds;
   * **Themes, Quiet Mode & Screen Sleep:** `17` DCS themes, `RU/EN`, `L-Haptics`, scheduled `Quiet Mode`, independent TG bot & TG notification toggles, and configurable Screen Sleep delay;
   * **Over-the-Air APK Sync (`Version Sync`):** direct `SHA-256`-verified APK transfer (`Farm ↔ Admin`), custom script installation, 3-stage relaunch escalation (UI / Soft / Hard), `RomOptimizer`, and `BootAutostartReceiver`.
6. **About Modal (`i`):**
   * Displays architecture summary, developer card, and is the **only place in the UI** showing build indexes and release tags (`NABL14 · RS`).

---

### 🏷️ Versioning, Build Indexes & `version_registry.txt` Standard

Starting with this release, `FARM-ROOT` — as well as all future updates to existing projects and all newly created projects — uses [`version_registry.txt`](./version_registry.txt) to track versions, build counters, and release tags:

* **Unified Registry (`version_registry.txt`):** each version gets a blank-line-separated block with its date, version number, build counter, build outcome status, and index flags in **`Present` / `Absent`** format. Starting a new version resets the build counter and re-evaluates index statuses from scratch.
* **`NABL<N>` (*Not Available But Large N*, currently `NABL14`):** indicates that exact per-attempt build logging was not active earlier, and the developer estimated approximately `N` (`4`) major release attempts for this version prior to registry adoption. Further rebuilds on the same version increment this counter.
* **Future Standard Label `A<N>`:** automatic build attempt counter for new versions tracked from the start (`A1`, `A2`, `A3`...), recording how many build attempts were needed to produce a release-ready build.
* **`LS` (*Long Support*, currently `Absent`):** long-term support branches maintained for up to 7+ years even after newer major generations arrive (ideal for older devices or stability-focused setups; post-dot readiness values may surpass `100` to `150`, `200`, etc.). Controlled solely by the developer/user.
* **`⚡ RS` (*Rabbit Speed*, currently `Present`):** applied only after user verification confirming substantial multi-fold performance/responsiveness improvements (standard mode and/or power-saving mode).
* **`👑 ADM` (*Admin*, currently `Absent`):** restricted administrative/debugging builds for limited or paid distribution, controlled solely by the developer/user.
* **UI Placement Rule:** build numbers and indexes are rendered **exclusively inside the About / Info (`i`) modal**, keeping all primary screens and headers uncluttered.

---

### 👤 Developer & Contacts

* **Sole Author:** `LKS` (`LukesElsv`)
* **Telegram:** [@LKSDMD](https://t.me/LKSDMD)
* **Email:** `diamondproto.help@gmail.com`
* **TikTok:** [@lukaelsv](https://www.tiktok.com/@lukaelsv)

---
*(C) 2026 LukesElsv — FARM-ROOT Project*
