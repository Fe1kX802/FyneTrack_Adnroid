# Changelog

Все заметные изменения проекта фиксируются здесь.

## [Unreleased] — 2026-12-06

### Repository
- Исключены из Git готовые APK/AAB, результаты сборки, локальные настройки SDK и IDE-кэши.
- Добавлены `PROJECT_CONTEXT.md` и правила ведения changelog.
- Уточнены Namespace и Application ID в README по Gradle-конфигурации.
- Добавлен корневой `.editorconfig` для единых правил форматирования.
- Уточнено устройство сборочных скриптов: это bootstrap-скрипты Gradle 9.3.1, которым не требуется `gradle-wrapper.jar`.
