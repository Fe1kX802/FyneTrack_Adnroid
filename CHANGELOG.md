## 2.3.4 — Model download and Android compatibility

- Qwen3-0.6B Q8_0 stays outside the APK and is downloaded on demand from Hugging Face after the user taps the download button.
- Added a free-space check before the ~639 MB download; cancellation now closes the active HTTP connection instead of waiting for the read timeout.
- Expanded compatibility regression tests for Android API 29–37 on ARM64 and the stable Xiaomi/Redmi/POCO launcher entry point.
- Fixed Android SDK setup in release CI: current command-line tools no longer provide the obsolete `tools` package.
- The llama.kt setup now builds its Android OpenCL ICD loader (`libOpenCL.so`) before the Qwen native link step; CI exposes the installed Android CMake toolchain on `PATH`.
- Qwen now produces only recommendations and a conclusion; the application keeps the summary, savings, overruns, and partial-month trend deterministic in Kotlin.
- Added strict Qwen JSON validation, prompt-token budgeting for the 2048-token context, and checks for llama.cpp completion failure/truncation.
- Changed the Qwen native target to baseline ARMv8-A so Snapdragon 685 Cortex-A73/A53 devices such as Redmi Note 12 4G do not require ARMv8.2 DotProd instructions.
- Lowered the RAM admission threshold to 3 GiB reported total RAM plus 1 GiB available RAM to support nominal 4 GB devices with reserved system memory.
- Added regression tests for the pinned llama.kt reflection contract and deterministic report validation.
- Fixed the local Qwen reflection bridge to pass `nUbatch` as an integer and construct the five-argument `ChatMessage` used by the pinned llama.kt API; added an API-contract regression test.
- The release workflow builds and tests both `standard` and `qwen` variants before creating a GitHub compatibility preview.
- Physical smoke tests on Redmi Note 12/12S are still required; unit tests do not replace testing on the handset.

## 2.3.3 — Compatibility preview

- Qwen GGUF remains an on-demand Hugging Face download; the model file is not bundled into the APK. The downloaded file is checked by exact size and SHA-256.
- Added a stable launcher entry for Xiaomi/Redmi/POCO devices to avoid relying on dynamically switched launcher aliases on those launchers.
- Added a RAM headroom check before local inference and a user-visible out-of-memory fallback instead of allowing an inference OOM to crash the app.
- Bumped Android version to 2.3.3 (23300).
- Added compatibility regression tests and a CI workflow for standard and Qwen variants.

# Changelog

Все заметные изменения проекта фиксируются здесь.

## [2.3.2] — 2026-12-09

### Build and Kotlin compatibility
- Исправлено суммирование расходов в аналитике: вместо отсутствующего в Kotlin API `Long.addingReportingOverflow` используется насыщающее сложение через `Math.addExact`.
- Удалены лишние импорты и устаревшие Compose opt-in-аннотации; стрелки заменены на AutoMirrored-иконки.
- Обновлены вызовы `Locale`, `delay` и Canvas rotation API.
- В `SettingsGroup` восстановлен вывод заголовка секции; ранее параметр `title` не использовался.
- Версия повышена до 2.3.2 (`versionCode = 23200`).

## [2.3.0] — 2026-12-06

### Developer mode and diagnostics — 2026-12-06
- Добавлен скрытый вход в режим разработчика: в редакторе нового расхода специальная комбинация суммы и важности включает режим и закрывает редактор без создания/сохранения расхода.
- Добавлен отдельный раздел режима разработчика в настройках и диагностический экран с техническим снимком устройства/приложения, состоянием локального Qwen runtime/модели и количеством записей без их содержимого.
- Добавлена локальная консоль с временными метками и событиями жизненного цикла, хранилища, уведомлений и Qwen; хранится не более 500 строк.
- Добавлены кнопки «Скопировать консоль» и «Очистить». Экспорт не содержит названий расходов, сумм, банковских идентификаторов и других полей самих записей.
- Версия кандидата повышена до 2.3.0 (`versionCode = 23000`).

## [2.2.0] — 2026-12-06

### AI / local reports
- Интегрирован нативный `llama.kt` на базе llama.cpp для локального запуска Qwen3-0.6B Q8_0 GGUF.
- Добавлены отдельные Gradle-варианты standard (Android 8+, multi-ABI, без JNI) и qwen (Android 10+, arm64-v8a, с llama.kt). Базовая сборка не тащит arm64-only native runtime.
- Добавлено разрешение INTERNET для загрузки GGUF-модели по запросу; сама генерация и финансовые данные остаются локальными.
- Загрузка проверяет HTTP-ответ, размер 639,446,688 байт и SHA-256; поддерживаются отмена, временный файл и удаление модели.
- Обновлён reflection bridge под актуальную API llama.kt, отключено reasoning для ускорения формирования отчёта, контекст ограничен 2048 токенами.
- Версия повышена до 2.2.0 (versionCode 22000).

## [2.1.0] — 2026-12-06

### Repository
- Исключены из Git готовые APK/AAB, результаты сборки, локальные настройки SDK и IDE-кэши.
- Добавлены `PROJECT_CONTEXT.md` и правила ведения changelog.
- Уточнены Namespace и Application ID в README по Gradle-конфигурации.
- Добавлен корневой `.editorconfig` для единых правил форматирования.
- Уточнено устройство Gradle bootstrap-скриптов: `gradle-wrapper.jar` не требуется.

### Developer tooling
- Добавлен Bash-скрипт для получения актуального состояния ветки `main` с GitHub с пропуском обновления, если чистая локальная копия уже актуальна.
- Обновление выполняется через временный clone и замену каталога проекта; локальные изменения и неотслеживаемые файлы в каталоге проекта удаляются.

### Documentation / maintenance memory — 2026-12-06
- Полностью расширен PROJECT_CONTEXT: архитектура, хранение и recovery JSON, жесты/UI, уведомления, launcher aliases, AI remnants, ограничения Premium/банков/синхронизации, история исправлений и release checklist.
- Зафиксирована подтверждённая конфигурация applicationId `ru.ife1kx.fynetrack` отдельно от namespace `com.ife1kx.fynetrack`; отмечено устаревшее значение в старом release audit.
- Добавлены диагностические заметки по отказу RuStore на Redmi Note 12S; причина остаётся неизвестной, launcher alias указан только как гипотеза.


### Startup reliability
- Перенесено переключение launcher `activity-alias` из Compose `LaunchedEffect` в `MainActivity.onStop()`: компоненты больше не переключаются во время первого запуска Activity.
- Добавлено отдельное тестирование сопоставления режимов иконок с launcher alias.
- Версия кандидата следующего релиза повышена до 2.1.0 (versionCode 21000).
- Причина отказа RuStore на Redmi Note 12S всё ещё не подтверждена; физическое тестирование и Logcat обязательны.


## [Unreleased]

### Reports UI — 2026-12-07
- Кнопка информации на главном экране открывает отчёт напрямую; промежуточный экран аналитики убран из навигации.
- Подробная аналитика перенесена под основной блок «Статистика»: уровни важности, потенциальная экономия с выбором расходов и сравнение ожидаемых/фактических затрат.
- Переключатель нейроотчёта стал заметнее и получил плавно вращающуюся многоцветную градиентную окантовку.
- Android versionName повышен до 2.3.1, versionCode — до 23100.


- CI release preview workflow builds and tests both Android flavors before publishing debug-signed test APKs.

- Release CI fetches the main branch explicitly before building both APK flavors.

- CI source retrieval switched to the GitHub branch archive to avoid Git checkout ref-fetch failures.


### Дополнение к кандидату 2.3.4
- В режиме разработчика добавлен расчёт и вывод фактического SHA-256 файла Qwen с размером файла и копированием контрольной суммы.
- Добавлен идемпотентный генератор тестовых расходов за текущий и два предыдущих месяца и отдельное удаление записей, помеченных генератором.
- Системные уведомления больше не планируются при отсутствии разрешения Android 13+; при его отзыве во время срабатывания receiver не падает.
- Агрегат на главном экране использует насыщающее сложение, чтобы большие суммы не переполняли Long.

- Уточнена домашняя сумма ожидаемых затрат: учитывается только текущий месяц, а сумма фактических затрат по-прежнему включает всю историю.

## 2.3.5 — кандидат к релизу
- Подготовка Qwen использует инструменты выбранного NDK, контролирует pin, сгенерированные заголовки и нативную библиотеку; неполная Qwen-сборка блокируется.
- Загрузка модели закреплена за проверенной ревизией и защищена от конкурентного доступа; прекращается при уходе с экрана, проверяет точный размер и SHA-256.
- Генерация сериализована, учитывает отмену и ограничение контекста. Обычная статистика остаётся доступной при ошибке движка.
- CI дополнительно собирает неподписанные Standard/Qwen release APK; добавлен локальный сценарий подписанной production-сборки, без публикации.
- Настройки содержат информацию о конфиденциальности и ссылку при заданном HTTPS URL; модель исключена из системного backup.
- Лицензии нативных компонентов включены в Qwen APK и доступны в настройках.
- Исправлены launcher-alias: applicationId и namespace различаются, ранее переключение иконки могло обращаться к несуществующему компоненту при уходе с экрана.
- Реальная проверка GGUF выявила невалидный JSON и советы увеличить лимит. Формирование нейроотчёта переведено на короткие запросы по одной категории, проверку ответа и обозначенный fallback.
