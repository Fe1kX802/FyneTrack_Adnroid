# Changelog

Все заметные изменения проекта фиксируются здесь.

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

