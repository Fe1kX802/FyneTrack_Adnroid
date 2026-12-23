package com.ife1kx.fynetrack

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class FyneStore(context: Context) {
    private val prefs = context.getSharedPreferences("FyneTrack", Context.MODE_PRIVATE)
    var expenses by mutableStateOf(loadExpenses("FyneTrack.expenses.v1")); private set
    var actualExpenses by mutableStateOf(loadExpenses("FyneTrack.actualExpenses.v1")); private set
    var settings by mutableStateOf(loadSettings()); private set
    // Premium is enabled for every user in this build.
    val hasPremiumAccess: Boolean get() = true

    init {
        DeveloperConsole.initialize(context)
        DeveloperConsole.record("INFO", "Storage", "Store initialized; expectedCount=${expenses.size}, actualCount=${actualExpenses.size}")
    }

    fun addOrUpdate(expense: Expense, isActual: Boolean = false) {
        DeveloperConsole.record("INFO", "Expenses", if (isActual) "Actual expense saved" else "Expected expense saved")
        if (isActual) actualExpenses = (actualExpenses.filterNot { it.id == expense.id } + expense)
        else expenses = (expenses.filterNot { it.id == expense.id } + expense)
        persistExpenses(if (isActual) "FyneTrack.actualExpenses.v1" else "FyneTrack.expenses.v1", if (isActual) actualExpenses else expenses)
    }
    fun delete(expense: Expense, isActual: Boolean = false) {
        DeveloperConsole.record("INFO", "Expenses", if (isActual) "Actual expense deleted" else "Expected expense deleted")
        if (isActual) actualExpenses = actualExpenses.filterNot { it.id == expense.id }
        else expenses = expenses.filterNot { it.id == expense.id }
        persistExpenses(if (isActual) "FyneTrack.actualExpenses.v1" else "FyneTrack.expenses.v1", if (isActual) actualExpenses else expenses)
    }
    fun addDemoData(today: LocalDate = LocalDate.now()): DemoDataSeedResult {
        val demo = DemoDataFactory.create(today)
        val updatedExpected = DemoDataFactory.mergeMissing(expenses, demo.expected)
        val updatedActual = DemoDataFactory.mergeMissing(actualExpenses, demo.actual)
        val expectedAdded = updatedExpected.size - expenses.size
        val actualAdded = updatedActual.size - actualExpenses.size
        if (expectedAdded > 0) {
            expenses = updatedExpected
            persistExpenses("FyneTrack.expenses.v1", expenses)
        }
        if (actualAdded > 0) {
            actualExpenses = updatedActual
            persistExpenses("FyneTrack.actualExpenses.v1", actualExpenses)
        }

        val knownCategoryIds = settings.categories.mapTo(HashSet()) { it.id }
        val addedCategories = demo.categories.filterNot { it.id in knownCategoryIds }
        if (addedCategories.isNotEmpty()) {
            updateSettings(settings.copy(categories = settings.categories + addedCategories))
        }
        DeveloperConsole.record("INFO", "DeveloperMode", "Demo data added: expected=$expectedAdded actual=$actualAdded categories=${addedCategories.size}")
        return DemoDataSeedResult(expectedAdded, actualAdded, addedCategories.size)
    }

    fun removeDemoData(): DemoDataRemovalResult {
        val updatedExpected = DemoDataFactory.removeGenerated(expenses)
        val updatedActual = DemoDataFactory.removeGenerated(actualExpenses)
        val expectedRemoved = expenses.size - updatedExpected.size
        val actualRemoved = actualExpenses.size - updatedActual.size
        if (expectedRemoved > 0) {
            expenses = updatedExpected
            persistExpenses("FyneTrack.expenses.v1", expenses)
        }
        if (actualRemoved > 0) {
            actualExpenses = updatedActual
            persistExpenses("FyneTrack.actualExpenses.v1", actualExpenses)
        }

        val usedCategoryIds = (updatedExpected + updatedActual).mapTo(HashSet()) { it.category.id }
        val updatedCategories = settings.categories.filterNot { it.id.startsWith("demo_") && it.id !in usedCategoryIds }
        val categoriesRemoved = settings.categories.size - updatedCategories.size
        if (categoriesRemoved > 0) updateSettings(settings.copy(categories = updatedCategories))
        DeveloperConsole.record("INFO", "DeveloperMode", "Demo data removed: expected=$expectedRemoved actual=$actualRemoved categories=$categoriesRemoved")
        return DemoDataRemovalResult(expectedRemoved, actualRemoved, categoriesRemoved)
    }

    fun updateSettings(updated: AppSettings) {
        DeveloperConsole.record("INFO", "Settings", "Application settings updated")
        if (settings.developerModeEnabled != updated.developerModeEnabled) DeveloperConsole.record("INFO", "DeveloperMode", if (updated.developerModeEnabled) "Developer mode enabled" else "Developer mode disabled")
        settings = updated.copy(notificationDays = updated.notificationDays.coerceIn(1, 21), categories = updated.categories.ifEmpty { ExpenseCategory.DEFAULT })
        prefs.edit().putString("FyneTrack.settings.v1", JSONObject().apply {
            put("gradientPreset", settings.gradientPreset.name.lowercase())
            put("iconColorMode", settings.iconColorMode.name.lowercase())
            put("notificationsEnabled", settings.notificationsEnabled)
            put("notificationDays", settings.notificationDays)
            put("notificationPriority", settings.notificationPriority.name)
            put("theme", settings.theme.name.lowercase())
            put("currency", settings.currency)
            put("swipesEnabled", settings.swipesEnabled)
            put("developerModeEnabled", settings.developerModeEnabled)
            put("categories", JSONArray().apply { settings.categories.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("symbol", it.symbol)) } })
        }.toString()).apply()
    }

    private fun loadExpenses(key: String): List<Expense> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        val array = try {
            JSONArray(raw)
        } catch (e: Exception) {
            // Keep a recovery copy instead of silently overwriting unreadable user data later.
            prefs.edit().putString("$key.recovery_backup", raw).apply()
            Log.e("FyneTrack", "Не удалось прочитать $key. Исходные данные сохранены в recovery_backup.", e)
            DeveloperConsole.record("ERROR", "Storage", "Failed to decode $key; recovery backup created (${e::class.java.simpleName})")
            return emptyList()
        }

        val loaded = ArrayList<Expense>(array.length())
        val damagedRows = JSONArray()
        for (i in 0 until array.length()) {
            val rawRow = array.opt(i)
            val parsed = runCatching {
                val o = rawRow as? JSONObject ?: error("Запись $i не является JSON-объектом")
                val title = o.optString("title").trim()
                val amount = o.optLong("amountCents", 0L)
                require(title.isNotEmpty()) { "Пустое название расхода" }
                require(amount > 0L) { "Некорректная сумма расхода" }
                val date = if (o.isNull("nextPaymentDate")) null else LocalDate.parse(o.getString("nextPaymentDate"))
                val category = o.optJSONObject("category")?.let {
                    ExpenseCategory(
                        id = it.optString("id", "other").ifBlank { "other" },
                        title = it.optString("title", "Прочее").ifBlank { "Прочее" },
                        symbol = it.optString("symbol", "tag").ifBlank { "tag" }
                    )
                } ?: ExpenseCategory.OTHER
                Expense(
                    id = o.optString("id").takeUnless { it.isBlank() || it == "null" } ?: java.util.UUID.randomUUID().toString(),
                    title = title,
                    amountCents = amount,
                    nextPaymentDate = date,
                    importance = o.optInt("importance", 2).coerceIn(1, 3),
                    category = category,
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    source = runCatching { ExpenseSource.valueOf(o.optString("source", "MANUAL").uppercase()) }.getOrDefault(ExpenseSource.MANUAL),
                    bankTransactionID = o.optString("bankTransactionID").takeIf { it.isNotBlank() && it != "null" }
                )
            }
            parsed.onSuccess(loaded::add).onFailure {
                damagedRows.put(rawRow)
                Log.e("FyneTrack", "Пропущена повреждённая запись $i в $key; остальные записи загружены.", it)
                DeveloperConsole.record("WARN", "Storage", "Skipped malformed expense row $i in $key (${it::class.java.simpleName})")
            }
        }
        if (damagedRows.length() > 0) {
            prefs.edit().putString("$key.recovery_backup", damagedRows.toString()).apply()
        }
        return loaded
    }

    private fun persistExpenses(key: String, rows: List<Expense>) {
        val json = JSONArray().apply { rows.forEach { e -> put(JSONObject().apply {
            put("id", e.id); put("title", e.title); put("amountCents", e.amountCents)
            put("nextPaymentDate", e.nextPaymentDate?.toString() ?: JSONObject.NULL); put("importance", e.importance)
            put("category", JSONObject().put("id", e.category.id).put("title", e.category.title).put("symbol", e.category.symbol))
            put("createdAt", e.createdAt); put("source", e.source.name); put("bankTransactionID", e.bankTransactionID ?: JSONObject.NULL)
        }) } }
        prefs.edit().putString(key, json.toString()).apply()
    }
    private fun loadSettings(): AppSettings {
        val raw = prefs.getString("FyneTrack.settings.v1", null) ?: return AppSettings()
        return try {
            val o = JSONObject(raw)
            val categories = o.optJSONArray("categories")?.let { a ->
                buildList {
                    for (i in 0 until a.length()) {
                        runCatching {
                            val item = a.getJSONObject(i)
                            val id = item.optString("id").trim()
                            val title = item.optString("title").trim()
                            require(id.isNotEmpty() && title.isNotEmpty())
                            ExpenseCategory(id, title, item.optString("symbol", "tag").ifBlank { "tag" })
                        }.onSuccess(::add).onFailure {
                            Log.e("FyneTrack", "Пропущена повреждённая пользовательская категория $i.", it)
                        }
                    }
                }.distinctBy { it.id }
            } ?: ExpenseCategory.DEFAULT
            AppSettings(
                gradientPreset = enumValue(o.optString("gradientPreset"), GradientPreset.ORANGE),
                iconColorMode = enumValue(o.optString("iconColorMode"), IconColorMode.AUTOMATIC),
                notificationsEnabled = o.optBoolean("notificationsEnabled", false), notificationDays = o.optInt("notificationDays", 3).coerceIn(1, 21),
                notificationPriority = enumValue(o.optString("notificationPriority"), NotificationPriority.ALL),
                theme = enumValue(o.optString("theme"), AppTheme.AUTOMATIC),
                currency = o.optString("currency", "RUB").takeIf { it in CurrencyInfo.codes } ?: "RUB",
                swipesEnabled = o.optBoolean("swipesEnabled", true),
                categories = categories.ifEmpty { ExpenseCategory.DEFAULT },
                developerModeEnabled = o.optBoolean("developerModeEnabled", false)
            )
        } catch (e: Exception) { Log.e("FyneTrack", "Не удалось прочитать настройки. Исходные данные оставлены нетронутыми.", e); DeveloperConsole.record("ERROR", "Storage", "Settings decode failed; defaults used (${e::class.java.simpleName})"); AppSettings() }
    }
    private inline fun <reified T : Enum<T>> enumValue(value: String, fallback: T): T = enumValues<T>().firstOrNull { it.name.replace("_", "").equals(value.replace("_", ""), true) } ?: fallback
}
