# FyneTrack Android — Project Context

## Project

Нативное Android-приложение FyneTrack для учёта ожидаемых и фактических расходов. Реализация на Kotlin с Jetpack Compose; WebView не используется.

- Repository: `Fe1kX802/FyneTrack_Adnroid`
- Main branch: `main`
- Current source version: `2.0.9` (`versionCode = 20900`)
- Namespace: `com.ife1kx.fynetrack`
- Application ID: `ru.ife1kx.fynetrack`
- minSdk: 26; compileSdk/targetSdk: 37
- Java compatibility: 17
- Android Gradle Plugin: 9.1.1
- Kotlin: 2.4.21
- Gradle distribution: 9.3.1

## Architecture and files

- `app/src/main/java/com/ife1kx/fynetrack/MainActivity.kt` — Compose UI и основной пользовательский сценарий.
- `Models.kt` — модели расходов, настроек, категорий, валют и вспомогательные типы.
- `FyneStore.kt` — локальное состояние и сохранение данных.
- `Theme.kt` — оформление и цветовые темы.
- `NotificationHelper.kt` — локальные напоминания.
- `LauncherIconManager.kt` — переключение activity-alias для иконок.
- `FinancialReportBuilder.kt` — построение статистического отчёта.
- `ModelManager.kt` — необязательная интеграция локальной модели; runtime llama.kt в текущей поставке отсутствует.
- `app/src/main/AndroidManifest.xml` — разрешения, MainActivity, aliases и receivers.
- `app/src/test` — JUnit unit-тесты.
- `docs/PORTING_NOTES.md` — соответствие компонентов iOS и Android.
- `docs/RUSTORE_RELEASE_AUDIT_RU.md` — аудит версии 2.0.9 и известные release-блокеры.

## Product behavior and current limitations

- Ожидаемые и реальные расходы хранятся раздельно.
- Суммы хранятся в целых копейках.
- Уровни важности: «Необязательные», «Желательные», «Обязательные».
- Есть категории, фильтры, сортировка, поиск, 14 валют отображения, темы и варианты иконки.
- Напоминания локальные; используются AlarmManager и NotificationCompat.
- Данные хранятся локально в приватном хранилище приложения. Межустройственная синхронизация не реализована.
- Банковская интеграция, автоматический импорт операций, платёжный SDK и Premium-проверка отсутствуют.
- Нейроотчёт отключён в поставке 2.0.9, так как нативный llama.kt/JNI runtime не включён. Статистический отчёт работает отдельно.
- Release keystore не хранится в репозитории.
- Политика конфиденциальности остаётся черновиком; перед публикацией нужна публичная HTTPS-страница и ссылка в карточке/приложении.

## Build system

Проект использует Gradle 9.3.1, Android Gradle Plugin 9.1.1 и Kotlin 2.4.21.

В репозитории есть собственные bootstrap-скрипты `gradlew` и `gradlew.bat`. Это **не стандартный Gradle Wrapper**: скрипты сами скачивают архив Gradle 9.3.1 и запускают его. Поэтому `gradle-wrapper.jar` здесь не требуется.

- macOS/Linux: `./gradlew assembleDebug` (скрипт должен иметь executable bit) или `sh ./gradlew assembleDebug`.
- Windows: `gradlew.bat assembleDebug`.
- Unit-тесты: `./gradlew testDebugUnitTest` или соответствующая команда для Windows.
- Скрипт macOS/Linux требует `curl` или `wget`, а также `unzip`.
- Windows-скрипт использует PowerShell `Invoke-WebRequest` и `Expand-Archive`.
- При первом запуске скачивается дистрибутив Gradle; требуется интернет. Дальше используется локальный кэш в `~/.gradle/fyne-track-wrapper` (Windows: `%USERPROFILE%\.gradle\fyne-track-wrapper`).

Версия Gradle прописана отдельно в `gradlew`, `gradlew.bat` и `gradle/wrapper/gradle-wrapper.properties`. При обновлении Gradle все три значения нужно синхронизировать. Android Studio может использовать distribution URL из properties при Gradle Sync.

## Build and verification

1. Открыть папку проекта в Android Studio.
2. Установить Android SDK Platform 37 и JDK 17+.
3. Выполнить Gradle Sync.
4. Запустить `testDebugUnitTest`.
5. Проверить приложение на эмуляторе и физическом устройстве.
6. Для магазина собрать подписанный APK/AAB собственным release keystore.

Полная Gradle-сборка и тестирование на физическом устройстве в рамках repository maintenance не выполнялись.

## Known inconsistencies / follow-up

- README ранее указывал Application ID `com.ife1kx.fynetrack`, но Gradle-конфигурация задаёт `ru.ife1kx.fynetrack`. В документации зафиксировано значение из Gradle; перед публикацией сверить с RuStore Console и существующей опубликованной записью, не менять applicationId без необходимости.
- В RuStore 2.0.9 была отклонена по сообщению о невозможности запуска на Redmi Note 12S. Наличие ABI в APK само по себе не доказывает совместимость. Причина не установлена; нужна диагностика logcat с целевого устройства и реальная проверка запуска.
- Статический аудит не заменяет полную Gradle-сборку и тестирование на физическом устройстве.

## Working rules

- Не коммитить непосредственно в `main`; каждую задачу выполнять в отдельной ветке и открывать PR.
- Перед изменениями читать этот файл, `CHANGELOG.md` и `README.md`.
- После каждой задачи обновлять `CHANGELOG.md` и при необходимости этот файл.
- Версионирование: обычное изменение — последняя цифра +1; существенный фикс — средняя цифра +1; глобальное изменение — первая цифра +1.
- Имена архивов: `FyneTrack-Android-[версия].zip`.
