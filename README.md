# 🌾 FARM-ROOT V3.03.100 (`NABL4 · RS`) — Android App + Termux Automation Engine

[⬇️ English version below](#english-version)

---

## 🇷🇺 Русская версия

> ### 📱 Нативное Android-приложение (`FARM-ROOT_v3.03.100.apk`)
> Вместе с обновлённым скриптом ядра **`farm_V3.03.100.txt`** проект получил полноценный нативный Android-клиент на **Jetpack Compose** в фирменном визуальном стиле **DCS V11.90** (`17` «живых» тем, тактильный отклик `L-Haptics`, скользящие жесты `SlideInteractionHost` и кэшированные иконки).  
> Приложение работает в двух ролях: на **телефоне-ферме (с root)** как локальный контроллер и фоновый сервис выживания, а на **админском устройстве (без root)** — как удалённый пульт управления по Bluetooth или Wi-Fi/VPN.

---

### 📦 Что такое FARM-ROOT V3.03.100 (`NABL4 · RS`)

**FARM-ROOT V3.03.100** — это двухкомпонентная система автоматизации Telegram-ботов на Android:
1. **Движок фермы (`farm_V3.03.100.txt` в Termux):** отвечает за таймеры батчей, очередь сборов, макросы, диагностику, самовосстановление, управление Happ VPN и резервное копирование версий.
2. **Android-приложение `FARM-ROOT` (Kotlin + Compose):** убирает зависимость от консольного интерфейса, добавляет 4-шаговый мастер настройки, визуальный редактор ботов и батчей, потоковый просмотр логов, каталог ошибок `E01–E30`, прямую P2P-связь с админским телефоном и обмен APK-сборками «по воздуху» внутри связки.
3. **Клиент для ПК (`.exe` — в планах / в разработке):** десктопный пульт управления для Windows находится на стадии разработки и финального тестирования, поэтому в текущий релиз не включён.

**Индекс сборки `NABL4 · RS`:** в основном интерфейсе панель версии остаётся чистой, а активные индексы **`NABL4 · RS`** отображаются **исключительно** в плашке информации о приложении (**`i`**) напротив `FARM-ROOT 3.03.100`, где также размещены подробный журнал изменений, схема принципа работы и карточка разработчика.

---

### 🏷️ Система версионирования, индексов сборок и реестр `version_registry.txt`

Начиная с данного релиза в `FARM-ROOT` (а также во всех дальнейших обновлениях текущих проектов и при создании новых проектов) действует единый стандарт учёта сборок, версий и индексов через файл [`version_registry.txt`](./version_registry.txt).

* **Реестр `version_registry.txt`:** для каждой версии создаётся отдельный блок с датой (отделённый пустой строкой от предыдущей версии), номером версии, счётчиком сборки и статусом всех индексов в формате **`Присутствует` / `Отсутствует`** (в файле реестра — `Present` / `Absent`). При выпуске новой версии счётчик сборки сбрасывается и начинается заново, а статусы индексов выставляются с нуля под новую ветку.
* **`NABL<N>` (*Not Available But Large N*, сейчас — `NABL4`):** означает, что на раннем этапе пошаговый автоматический учёт попыток сборки не вёлся, но среди крупных сборок/релизов данной версии по оценке самого разработчика набралось примерно `N` (`4`) попыток до фиксации в реестре. При продолжении работы над текущей версией дальнейшие пересборки повышают этот счётчик.
* **Будущая метка `A<N>`:** стандартный автоматический счётчик сборки для новых версий и сборок с нуля. Показывает точное количество попыток/пересборок, которое ушло на получение версии, готовой к релизу (`A1`, `A2`, `A3`...).
* **`LS` (*Long Support*):** сборки с долгосрочной поддержкой, которые продолжают обслуживаться и получать исправления багов даже после выхода следующего мажорного поколения (вплоть до 7 и более лет). Оптимальный выбор для старых устройств или случаев, когда новая ветка работает медленнее. Если релиз `LS` выходит с 100%-й готовностью без планов на скорое крупное обновление, значение после точки может превышать `100` (`150`, `200` и т.д.). Решение о переводе ветки в `LS` принимает исключительно разработчик/пользователь.
* **`⚡ RS` (*Rabbit Speed*, активен в текущем релизе):** версии с усиленной оптимизацией производительности (в стандартном режиме и/или в режиме энергосбережения), дающей кратный прирост отзывчивости и скорости работы. Добавляется исключительно по итогам пользовательской проверки и подтверждения.
* **`👑 ADM` (*Admin*):** закрытые административные сборки с эксклюзивными инструментами управления и отладки для ограниченного круга пользователей или платного распространения.
* **Правило отображения в UI:** индексы сборок и версий никогда не перегружают главный интерфейс — в приложении и ПК-клиенте они отображаются **только внутри окна информации о программе (`i`)**.

---

### 🚀 Ключевые возможности нового приложения

* **Мастер первичной настройки (4 шага в `OnboardingScreen`):**
  1. Автоматическое определение и выбор роли (`Ферма` / `Админ`).
  2. Проверка системы, root-доступа, зависимостей (`curl`, `jq`) и скрипта ядра.
  3. Интерактивный чеклист системных разрешений (уведомления, наложение поверх окон, доступ ко всем файлам, изменение системных настроек, *не выключать экран на зарядке*, а также **раздельное отключение оптимизации батареи для `FARM-ROOT` и `Termux`**).
  4. Настройка транспорта (Bluetooth RFCOMM / Wi-Fi TCP) и пароля сопряжения.
* **4 основные вкладки (`MainShell`):**
  * **Панель (`Dashboard`):** статус фермы и паузы, состояние подключения Ферма ↔ Админ, батарея, предупреждение об оптимизации батареи, быстрые действия (Запуск цикла, Пауза/Старт, Реконнект Happ VPN, Диагностика, Экстренный стоп), таймеры ближайших ботов с обратным отсчётом до секунды.
  * **Боты (`Bots`):** управление очередью, ручной запуск одного бота, переключение активности и разрешения интервалов, визуальный конструктор батчей (`interval` / `@HH:MM` / `xN` повторов / `rN` разовые и лимитированные батчи) и точечный **«Перенос на 1 цикл»**.
  * **Логи (`Logs`):** раздельные потоки событий (`macro.log`, `macro_report.log`, `crashes.log`, `verbose.log`, `diag_report.log`, локальные события `app_events.jsonl`), интерактивный справочник кодов ошибок **`E01–E30`** (`ErrorCatalog`) и диагностический канал `ALOGS`.
  * **Система (`System`):** верхняя панель **«Подключённые администраторы»** (на ферме, с мгновенным отключением без лишних подтверждений и точечной отправкой APK), выбор одной из `17` тем DCS, переключатель языка `RU/EN`, `L-Haptics`, **Тихий режим (`Quiet Mode`)**, раздельное управление Telegram-ботом и уведомлениями, «Сон экрана», оптимизация под прошивку (`RomOptimizer`), автозапуск при загрузке (`BootAutostartReceiver`), транспорт и прямой **обмен APK (`VersionSyncManager`)**.
* **Адаптивный горизонтальный интерфейс (в стиле WhatsApp на планшетах):** при повороте телефона/планшета в альбомную ориентацию верхняя шапка и нижний док автоматически убираются, а слева открывается компактная панель разделов (`Панель`, `Боты`, `Логи`, `Система`), освобождая 100% высоты экрана под рабочий контент.
* **Нативный мульти-админ + контроль входа:** к одной ферме можно одновременно подключить несколько телефонов-админов и ПК по Bluetooth и Wi-Fi/Tailscale; при подключении нового устройства ферма запрашивает подтверждение (`Принять / Отклонить`, с опцией запоминания до принудительного отключения).
* **Прямая передача и установка сборок APK (`Version Sync`):**
  * Явные разделённые действия: **«Отправить с Фермы → на Админа»** и **«Переустановить с Админа → на Ферму»** (и зеркально на другом телефоне). При запросе с Админа «Переустановить с Фермы → на Админа» передача начинается сразу, не блокируя ферму (удобно, когда фермы нет под рукой), а при отправке **на Ферму** требуется подтверждение на самой ферме.
  * На ферме используется тихая root-установка через `/data/local/tmp/farmroot_sync.apk` (`pm install -r`), на админе — системный установщик через `PackageInstaller.Session` с проверкой `SHA-256`, уникальными именами кэш-файлов и контролем `canRequestPackageInstalls()`.
  * На время передачи, приёма или подтверждения подключения экран фермы удерживается активным (`FLAG_KEEP_SCREEN_ON` + `SCREEN_BRIGHT_WAKE_LOCK`).
* **Десктопный клиент для ПК (`.exe` — в разработке):**
  * Отдельный пульт управления для Windows планируется к релизу в будущих обновлениях: сейчас находится в разработке, ещё не прошёл полное тестирование и в этот релиз не включён.

---

### 🔍 Подробный разбор всех улучшений V3.03.100 (`NABL4 · RS`) по сравнению с `farm_V2.9.2.10` (на уровне кода)

В ветке `V2.9.2.10` (`5025` строк, только Bash + Telegram-бот) система жила целиком внутри Termux и теряла управляемость при падении Telegram API или агрессивном Doze. В **`V3.03.100` (`6785` строк ядра + нативный Android-проект)** доработаны следующие подсистемы:

#### 1. Независимая от Telegram шина `App ↔ Engine` (`process_app_commands` + `FarmStorage`)
* В `V2.9.2.10` любые команды шли только через `tg_poll` (Telegram Bot API). Если VPN отключался или `api.telegram.org` становился недоступен, остановить цикл, проверить логи или поменять таймеры было невозможно.
* В `V3.03.100` добавлен атомарный файловый IPC-мост через `$STATE_DIR`:
  * Приложение пишет команды в `app_cmd_queue/*.cmd` в формате `cid|action|arg1|arg2`, а движок разгребает их в `process_app_commands()` на каждом тике без обращения в сеть (`ping`, `reload_config`, `pause`, `resume`, `run_full`, `run_single`, `delay_bot`, `reset_bot`, `reset_all`, `reconnect_vpn`, `diag`, `reboot_ui`, `reboot_soft`, `reboot_hard`, `exit_safe`, `test_vibrate` и др.).
  * Результаты пишутся в `app_cmd_results/<cid>.json`, а живые события (`emit_app_event`) — в `app_events.jsonl`.
  * `FarmStorage` отслеживает файл активности UI `APP_ACTIVE_FILE` и синхронизирует состояние обоих миров.

#### 2. Двухтелефонный и мульти-админ P2P-транспорт (`Bluetooth` + `Wi-Fi` / VPN `100.x`)
* В `V2.9.2.10` удалённое управление сводилось к одному чату в Telegram.
* В `V3.03.100` реализован собственный протокол (`Protocol.kt`, `FarmServerManager.kt`, `AdminClientManager.kt`):
  * **Нативный мульти-админ без лимитов:** `CopyOnWriteArrayList<ClientSession>` принимает параллельные подключения по **Bluetooth RFCOMM** (`FARM-ROOT-303100`, `BT_UUID = fa303100-9a7b-4c5d-8e1f-202611250303`) и **Wi-Fi / Tailscale TCP** (`DEFAULT_TCP_PORT = 30310`, автопоиск **UDP 30311** / NSD `_farmroot._tcp.`), изолируя `VersionSyncManager` на каждую сессию и синхронизируя `executeActionJson` через `actionLock`.
  * **Подтверждение входа и панель управления админами:** при подключении нового устройства после проверки пароля ферма показывает диалог допуска (`PendingAdminJoin`) с опцией доверия до принудительного отключения, а сверху вкладки «Система» выводится список всех подключённых устройств (`connectedAdmins`) с кнопкой мгновенного отключения без переспроса.
  * **Независимая работа фермы:** подключённые админы работают исключительно как дистанционный пульт управления и мониторинга — при их уходе в офлайн ферма продолжает работать без остановок.
  * **Дозаливка уведомлений на Админа:** канал уведомлений переведён на `farm_info_v2` (`IMPORTANCE_DEFAULT`), исправлены коллизии ID в пределах одной секунды, а при `auth_ok` / получении `snapshot` админ забирает и воспроизводит пропущенные события из `app_events.jsonl`.
  * **ПК-клиент (`.exe`):** находится в разработке и в планах, до конца не протестирован и в текущем релизе не выпускается.

#### 3. Автоматизация Happ VPN (`com.happproxy`) и честная диагностика (`run_self_diagnostics`)
* В `V2.9.2.10` проверка сети ограничивалась фактом доступности Telegram, а кода работы с VPN не было вовсе.
* В `V3.03.100` добавлен полноценный VPN-стек:
  * `is_happ_vpn_active()` проверяет наличие поднятого `tun`-интерфейса (`ip link` / routing) и маршрута.
  * `compute_happ_tap_coords()` вычисляет координаты кнопки подключения с учётом реального разрешения экрана (`wm size` через root), а `wait_happ_vpn_state()` дожидается установки туннеля.
  * `happ_vpn_smart_connect()` и `reconnect_happ_vpn()` поддерживают дожим повторным тапом и жёсткий перезапуск `am force-stop com.happproxy`, если клиент завис.
  * **Исправлен баг диагностики:** ранее при падении Telegram API скрипт мог отдать зелёный код `0` и не запускать починку VPN. Теперь `run_self_diagnostics()` при недоступности Telegram API возвращает код возврата **`2`** (ошибка **`E05`**), а при вызове с `mode=fix` автоматически вызывает `reconnect_happ_vpn 1`.

#### 4. Броня от Deep Doze и усыпления ядра (`make_immortal` + `FarmForegroundService`)
* В `V2.9.2.10` выживаемость держалась на `termux-wake-lock` и базовом 60-секундном watchdog по `heartbeat.txt` — современные прошивки (MIUI/Lineage/ColorOS) усыпляли процесс в Deep Doze до пробуждения экрана.
* В `V3.03.100` защита усилена на всех уровнях:
  * **`make_immortal()`:** добавляет пакеты `com.lks.farmroot`, `com.termux` и `com.happproxy` в `dumpsys deviceidle whitelist`, выставляет `cmd appops set ... RUN_IN_BACKGROUND allow` и `RUN_ANY_IN_BACKGROUND allow`, а всем PID назначает **`oom_score_adj = -1000`**.
  * **`FarmForegroundService`:** удерживает системный `PARTIAL_WAKE_LOCK` (`FarmRoot::ServiceWakeLock`), контролирует таймстамп `heartbeat.txt` и поднимает тревогу `ENGINE_STALL` при зависании цикла более чем на 60 секунд.
  * **`HEARTBEAT_FILE`:** принудительно обновляется перед длительными операциями VPN и рестартов, чтобы Watchdog не убил рабочую сессию.
  * В UI (Шаг 3 онбординга и «Система → Разрешения») добавлены **отдельные проверки оптимизации батареи** и для `FARM-ROOT`, и для `Termux`, а на главной панели выводится предупреждение, если оптимизация не снята.

#### 5. Макросы без помех (`check_fg_interference`), `ALOGS`, «Сон экрана» и часовые пояса
* **Синхронизация часового пояса (`sync_system_timezone`):** в отличие от `V2.9.2.10`, при старте считывается `persist.sys.timezone` / `ro.sys.timezone` и пробрасывается symlink `/system/usr/share/zoneinfo` в Termux, чтобы суточные расписания `@HH:MM` совпадали с часами телефона.
* **Контроль вмешательства в макрос (`check_fg_interference`):** внутри сгенерированного `macro_exec.sh` проверяются `dumpsys power` (`mWakefulness`), текущее активное окно (`mCurrentFocus`) и `mInputShown`. Если пользователь или система погасили экран или перехватили фокус, фиксируется подробное событие.
* **Канал `ALOGS` (`alogs_tg_bots.log`):** выделенный поток логов макроса через `alog_sub()` и `log_tg_bot_only()`, включаемый флагом `ALOGS_FLAG_FILE` без засорения `verbose.log`.
* **Управляемый «Сон экрана»:** в отличие от старых версий, добавлены функции `is_screen_off_enabled`, `get_screen_off_delay`, `set_screen_off_delay`, `schedule_auto_screen_off`, `cancel_auto_screen_off`, `turn_off_screen` и меню настройки точной задержки.
* **Универсальная вибрация (`device_vibrate`):** автоперебор четырёх методов — `cmd vibrator_manager` (современный Android / RisingOS), kernel sysfs (`/sys/class/timed_output/vibrator/enable`, `/sys/class/leds/vibrator`), `termux-vibrate` и root-вызов.

#### 6. Тихий режим (`Quiet Mode`), точечный «Перенос на 1 цикл» и защита мульти-батчей
* **`Quiet Mode` (`is_quiet_mode_active` + `should_send_tg_notify`):** задаётся временное окно тишины (начало/конец в HH:MM с поддержкой перехода через полночь), а в `tg_notify()` учитывается разрешение на отправку и состояние режима. Кроме того, `TG_BOT_ENABLED_FILE` и `NOTIFY_TG_ENABLED_FILE` позволяют независимо отключать опрос TG-бота и TG-уведомления.
* **Исправленный «Перенос на 1 цикл» (`delay_bot`):** в `FarmStorage.delayBot` и `process_app_commands` устранена ошибка накидывания времени поверх текущего остатка — теперь указанное время **перезаписывает** цель на `now + заданное_время` (как в классическом текстовом вводе `handle_bot_input`). Быстрый сдвиг `+15м` на карточке с одним батчем сохранён через явный режим `:add`.
* **Выбор батча через карандашик (`✏️`):** если у бота `2+` батчей, кнопка быстрого сдвига `+15м` на карточке скрывается, а в диалоге редактирования перенос заблокирован, пока пользователь не выберет конкретный батч нажатием `✏️` на его строке (`target_<botId>_<batchId>.txt` + аргумент `<sec>@<batchId>`). Рядом с заголовком батчей добавлена мини-подсказка о возможностях карандаша.

#### 7. Трёхуровневая эскалация сбоев и оптимизация `RS` (Rabbit Speed)
* **Три ступени перезапуска (`trigger_ui_reboot_detached`, `trigger_soft_reboot_detached`, `trigger_hard_reboot_detached`):** через `.relaunch_ui.sh` / `.relaunch_soft.sh` ядро умеет перезапускать отдельно интерфейс, отдельно связку сервис+движок или уходить в root `reboot` со сбросом счётчиков (`reset_recovery_counters`).
* **Расширенная диагностика ошибок:** к кодам `V2.9.2.10` добавлена фиксация `E08` (отказ `input` / root) и полный двуязычный справочник **`E01–E30`** в приложении; добавлен тег `# SAFE_MODE_LOGIC_V2`.
* **Оптимизация интерфейса и отклика (`RS`):**
  * Экраны списка ботов (`BotsScreen`) и логов (`LogsScreen`) переведены на `LazyColumn` со стабильными ключами и модельными `@Immutable` структурами.
  * В `FarmViewModel` добавлено сравнение снимков (`publishSnapshotIfChanged`), чтобы не перерисовывать дерево при идентичных тиках.
  * Иконки `ColorOsIcons` переведены на `drawWithCache`, вибро-отклик `HapticsEngine` вынесен на фоновый `Executors.newSingleThreadExecutor()`, облегчены тени и задержки тача (`DcsComponents`).

---

### ⚙️ Принцип работы системы

1. **Автозапуск и выживание:** после загрузки ОС (`BOOT_COMPLETED`) или обновления APK (`MY_PACKAGE_REPLACED`) `BootAutostartReceiver` запускает `FarmForegroundService`, который поднимает локальный сервер (`FarmServerManager`) и проверяет запуск `farm_current.txt` в root/Termux.
2. **Двухпроцессный демон в Termux:** `supervisor` держит основной цикл `--core` и каждые `5` секунд (`WATCHDOG_TICK`) проверяет свежесть `heartbeat.txt` (`HEARTBEAT_TIMEOUT = 60`). При зависании `--core` перезапускается автоматически.
3. **Планировщик и макро-раннер:** в основном цикле проверяются `APP_CMD_DIR`, статус сети/VPN, `Quiet Mode` и файлы `timers/target_<bot>_<batch>.txt`. Когда время пришло, формируется `macro_exec.sh`, при необходимости просыпается экран/поднимается Happ VPN, выполняется серия команд с учётом `xN`/`rN` и отчёт пишется в `logs/` + `app_events.jsonl`.
4. **Синхронизация с Админом:** телефон-админ держит шифрованный паролем JSON-канал поверх Bluetooth или TCP, мгновенно отображает таймеры и события и позволяет управлять фермой в один тап без root и без Telegram.

---

### 🗂 Структура каталогов базы данных

База полностью обратно совместима с серией `V2.9.x` и располагается в `/sdcard/farmvers/`:
* `versions/farm_current.txt` — активный исполняемый скрипт ядра (зеркалируется в `~/farm_root.txt`);
* `database/bots/<id>/` — карточки ботов (`name.txt`, `icon.txt`, `domain.txt`, `enabled.txt`, `upgradeable.txt`, `batches.txt`);
* `database/queue/order.txt` — порядок ботов в очереди;
* `database/timers/target_<botId>_<batchId>.txt` — целевые метки времени запуска каждого батча;
* `database/logs/` — `macro.log`, `macro_report.log`, `crashes.log`, `verbose.log`, `diag_report.log`, `alogs_tg_bots.log`;
* `database/settings/` — интервалы, настройки `Quiet Mode`, `screen_off_delay`, флаги уведомлений и Happ VPN;
* `database/state/` — `heartbeat.txt`, `app_cmd_queue/`, `app_cmd_results/`, `app_events.jsonl`, `app_active.txt`, `admin_paused.txt`, счётчики `recovery_*`.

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
> Alongside the upgraded **`farm_V3.03.100.txt`** Termux core, this release delivers a native **Jetpack Compose** Android application built with the **DCS V11.90** visual system (`17` live themes, `L-Haptics`, `SlideInteractionHost` touch gestures, and cached vector icons).  
> A single APK operates in two roles: **Farm** (rooted controller + background survival service) and **Admin** (non-root remote controller over Bluetooth or Wi-Fi/VPN).

---

### 📦 Overview of FARM-ROOT V3.03.100 (`NABL4 · RS`)

* **4-Step Onboarding Wizard (`OnboardingScreen`):** role detection (`Farm` / `Admin`), root & dependency check (`curl`, `jq`), expandable Permissions checklist (including separate battery optimization checks for **both** `FARM-ROOT` and `Termux`), and Bluetooth/Wi-Fi transport setup.
* **4 Core Tabs + Landscape Split Mode (`MainShell`):** `Home` (status, live countdowns, battery/Doze banner, VPN reconnect, diagnostics, emergency stop), `Bots` (queue, per-bot runs, multi-batch schedule builder, targeted 1-cycle rescheduling), `Logs` (all log streams, `ALOGS`, and interactive `E01–E30` Error Catalog), and `System` (top **Connected Admins** panel on Farm with instant 1-tap kick, `17` DCS themes, `RU/EN`, `L-Haptics`, Quiet Mode, Screen Sleep, `RomOptimizer`, transport & APK sync). In horizontal orientation, UI adapts into a WhatsApp-tablet split navigation rail on the left to maximize content space.
* **Windows PC Client (`.exe` — Planned / In Development):** a standalone desktop control client for Windows is planned for a future update; it is currently in development, not yet fully tested, and not included in this release.
* **Build Index `NABL4 · RS`:** displayed **exclusively** inside the **`i` (Info)** modal beside `FARM-ROOT 3.03.100`, accompanied by the DCS-styled changelog, "How It Works" breakdown, notice box, device ROM profile, and sole-author contact card (`Version V3.03.100 (NABL4 · RS) BY LKS`).

---

### 🏷️ Versioning, Build Indexes & `version_registry.txt` Standard

Starting with this release, `FARM-ROOT` — as well as all future updates to existing projects and all newly created projects — uses a unified registry file [`version_registry.txt`](./version_registry.txt) to track versions, build counters, and release tags:

* **Unified Registry (`version_registry.txt`):** each version gets a blank-line-separated block with its date, version number, build counter, build outcome status, and index flags in strict English **`Present` / `Absent`** format. Starting a new version resets the build counter and re-evaluates index statuses from scratch.
* **`NABL<N>` (*Not Available But Large N*, currently `NABL4`):** indicates that exact per-attempt build logging was not active earlier, and the developer estimated approximately `N` (`4`) major release attempts for this version prior to registry adoption. Any further rebuilds on the same version increment this counter.
* **Future Standard Label `A<N>`:** automatic build attempt counter for new versions tracked from the start (`A1`, `A2`, `A3`...), recording how many build attempts were needed to produce a release-ready build.
* **`LS` (*Long Support*):** long-term support branches maintained for up to 7+ years even after newer major generations arrive (ideal for older devices or stability-focused setups; post-dot readiness values may surpass `100` to `150`, `200`, etc.). Controlled solely by the developer/user.
* **`⚡ RS` (*Rabbit Speed*, `Present` in this release):** applied only after user verification confirming substantial multi-fold performance/responsiveness improvements (standard mode and/or power-saving mode).
* **`👑 ADM` (*Admin*):** restricted administrative/debugging builds for limited or paid distribution, controlled solely by the developer/user.
* **UI Placement Rule:** build numbers and indexes are rendered **exclusively inside the About / Info (`i`) modal**, keeping all primary screens and headers uncluttered.

---

### 🔍 Code-Level Comparison: `V3.03.100 (NABL4 · RS)` vs `farm_V2.9.2.10`

1. **Offline App ↔ Engine IPC (`process_app_commands` & `FarmStorage`):**
   - `farm_V2.9.2.10` relied solely on Telegram polling (`tg_poll`). `V3.03.100` introduces atomic filesystem IPC via `app_cmd_queue/*.cmd`, JSON results in `app_cmd_results/*.json`, and structured events in `app_events.jsonl` — keeping local control 100% operational even without internet or Telegram.
2. **Native Multi-Admin P2P Transport (`Protocol.kt`, `FarmServerManager`, `AdminClientManager`):**
   - Concurrent multi-admin support over **Bluetooth RFCOMM** (`FARM-ROOT-303100`) and **Wi-Fi / Tailscale TCP (`30310`)** + UDP (`30311`) / NSD (`_farmroot._tcp.`) discovery, with per-session `VersionSyncManager` isolation and synchronized `actionLock` command execution.
   - Farm-side admission confirmation dialog (`PendingAdminJoin`), Connected Admins panel at the top of `System` with instant 1-tap disconnect, independent Farm operation (admins act purely as remote controllers and never pause the Farm when offline), `farm_info_v2` notifications with missed-event replay, while the Windows `.exe` desktop client remains in development/testing and is not yet released.
3. **Hardened Direct APK Version Sync (`VersionSyncManager`):**
   - Dedicated actions (`Send Farm → Admin` / `Reinstall Admin → Farm`), root `pm install -r` via `/data/local/tmp/farmroot_sync.apk` on Farm, `PackageInstaller.Session` with `SHA-256` verification, unique cache filenames, `canRequestPackageInstalls()` check, smart pull confirmation, and bright screen wake-lock (`FLAG_KEEP_SCREEN_ON` + `SCREEN_BRIGHT_WAKE_LOCK`).
4. **Happ VPN Recovery & Honest Diagnostics (`run_self_diagnostics`):**
   - Adds `tun`-interface verification (`is_happ_vpn_active`), dynamic root `wm size` tap calculation (`compute_happ_tap_coords`), `happ_vpn_smart_connect`, `reconnect_happ_vpn`, and `am force-stop com.happproxy` fallback.
   - Fixes diagnostics so unreachable Telegram API exits with code `2` (logging `E05`) instead of returning green `0`, and `mode=fix` triggers `reconnect_happ_vpn 1`.
5. **Deep Doze & Process Survival (`make_immortal` + `FarmForegroundService`):**
   - Native `PARTIAL_WAKE_LOCK`, `dumpsys deviceidle whitelist` & `appops` (`RUN_IN_BACKGROUND`, `RUN_ANY_IN_BACKGROUND`) for `com.lks.farmroot`, `com.termux`, and `com.happproxy`, `oom_score_adj = -1000`, `ENGINE_STALL` monitoring (`HEARTBEAT_TIMEOUT = 60s`), and explicit battery-exemption checks for both `FARM-ROOT` and `Termux`.
6. **Macro Anti-Interference, Screen Sleep & `ALOGS`:**
   - Adds `sync_system_timezone`, `check_fg_interference` (detecting screen-off or window-focus steals mid-macro), isolated `ALOGS` (`alogs_tg_bots.log`), configurable Screen Sleep delay (`screen_off_delay`), `parse_time_hhmm_any`, and 4-driver `device_vibrate`.
7. **Quiet Mode & Targeted Per-Batch 1-Cycle Rescheduling:**
   - Adds scheduled `Quiet Mode` (`is_quiet_mode_active`) and independent TG bot/notification toggles.
   - Fixes `delay_bot` to overwrite the target timestamp to `now + seconds` instead of adding on top of remaining time, hides card `+15m` quick-shift on multi-batch bots, and requires selecting a specific batch via `✏️` before rescheduling (`<sec>@<batchId>`).
8. **3-Stage Relaunch Escalation, `E01–E30` & `RS` UI Optimization:**
   - Detached escalation (`trigger_ui_reboot_detached` → `trigger_soft_reboot_detached` → `trigger_hard_reboot_detached`), `# SAFE_MODE_LOGIC_V2`, `E08` permission detection, `LazyColumn` screens, `drawWithCache` icons, async `HapticsEngine`, and diffed `publishSnapshotIfChanged`.

---

### 👤 Developer & Contacts

* **Sole Author:** `LKS` (`LukesElsv`)
* **Telegram:** [@LKSDMD](https://t.me/LKSDMD)
* **Email:** `diamondproto.help@gmail.com`
* **TikTok:** [@lukaelsv](https://www.tiktok.com/@lukaelsv)

---
*(C) 2026 LukesElsv — FARM-ROOT Project*
