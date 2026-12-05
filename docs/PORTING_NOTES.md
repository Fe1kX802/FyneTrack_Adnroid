# FyneTrack Android — заметки о переносе

## Сопоставление модулей

| iOS | Android |
|---|---|
| `Models.swift` | `Models.kt` |
| `AppStore.swift` | `FyneStore.kt` |
| `Theme.swift` | `Theme.kt` |
| `ContentView.swift` | `MainActivity.kt` / `HomeScreen` |
| `ExpenseEditorView.swift` | `ExpenseEditorScreen` |
| `SettingsView.swift` | `SettingsScreen` |
| `FiltersView.swift` | `FiltersScreen` |
| Analytics panel | `AnalyticsScreen` |
| `ReportView.swift` | `ReportScreen` |
| `NotificationManager.swift` | `NotificationHelper.kt` |
| `QwenAIService.swift` | `ModelManager.kt` + optional `LocalQwenEngine` |

## Текущее состояние

- Уровни важности в интерфейсе называются только «Необязательные», «Желательные» и «Обязательные». Числовые значения 1–3 в существующих записях сохранены, миграция данных не требуется.
- Подключение к банкам не входит в эту сборку. Поля источника операции сохранены в модели данных для совместимости, но интерфейс банковского подключения отсутствует.
- Premium-проверка отключена: доступ ко всем реализованным возможностям открыт всем пользователям. Платёжный SDK не подключён.
- Приложение хранит расходы локально. Облачная синхронизация между iOS и Android не реализована.
- Нативный Qwen runtime опционален. В поставляемом архиве нет llama.kt и соответствующих JNI-библиотек; без них вкладка нейроотчёта скрыта.

## Сборка и проверка

Сборка требует Android SDK Platform 37, Gradle 9.3.1 и JDK 17+. Для распространения через магазин требуется отдельная подписанная release-сборка.


## Release audit update — 2.0.9

- Denied/revoked notification permission is synchronized with the same observable store used by the UI.
- Expense deserialization now isolates malformed rows, loads other valid rows, and stores failed rows as a recovery backup.
- Invalid persisted currency codes fall back to RUB.
- Static audit and model smoke tests are documented in `RUSTORE_RELEASE_AUDIT_RU.md`.
