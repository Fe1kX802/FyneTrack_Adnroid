package com.ife1kx.fynetrack

import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale
import java.util.UUID
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

enum class AppTheme(val title: String) { AUTOMATIC("Автоматически"), LIGHT("Светлая"), DARK("Тёмная") }
enum class GradientPreset(val title: String, val accent: Long) {
    ORANGE("Оранжевый", 0xFFE98745), BLUE("Голубой", 0xFF5799D5), PURPLE("Фиолетовый", 0xFF9974D3),
    GREEN("Зелёный", 0xFF58A982), PINK("Розовый", 0xFFD979A0), CYAN("Бирюзовый", 0xFF4EAFB9), SOLID("Однотонный", 0xFF707070)
}
enum class IconColorMode(val title: String) { AUTOMATIC("Автоматически"), LIGHT("Светлая"), DARK("Тёмная"), GRADIENT("В тон градиента") }
enum class NotificationPriority(val title: String) {
    ALL("Все уровни"), MEDIUM_AND_HIGH("Желательные и обязательные"), HIGH_ONLY("Только обязательные");
    fun includes(value: Int) = when (this) { ALL -> value in 1..3; MEDIUM_AND_HIGH -> value >= 2; HIGH_ONLY -> value == 3 }
}
enum class ExpenseSort(val title: String) { ADDED("По добавлению"), HIGHEST("Сначала дорогие"), LOWEST("Сначала дешёвые") }
enum class ExpenseSource(val label: String) { MANUAL("Добавлено вручную"), AUTOMATIC("Добавлено автоматически") }

data class ExpenseCategory(val id: String, val title: String, val symbol: String = "tag") {
    companion object {
        val OTHER = ExpenseCategory("other", "Прочее", "square.grid.2x2")
        val SUBSCRIPTIONS = ExpenseCategory("subscription", "Подписки", "repeat")
        val DEFAULT = listOf(SUBSCRIPTIONS, OTHER)
    }
}

data class Expense(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val amountCents: Long,
    val nextPaymentDate: LocalDate? = null,
    val importance: Int = 2,
    val category: ExpenseCategory = ExpenseCategory.OTHER,
    val createdAt: Long = System.currentTimeMillis(),
    val source: ExpenseSource = ExpenseSource.MANUAL,
    val bankTransactionID: String? = null
)

data class AppSettings(
    val gradientPreset: GradientPreset = GradientPreset.ORANGE,
    val iconColorMode: IconColorMode = IconColorMode.AUTOMATIC,
    val notificationsEnabled: Boolean = false,
    val notificationDays: Int = 3,
    val notificationPriority: NotificationPriority = NotificationPriority.ALL,
    val theme: AppTheme = AppTheme.AUTOMATIC,
    val currency: String = "RUB",
    val swipesEnabled: Boolean = true,
    val categories: List<ExpenseCategory> = ExpenseCategory.DEFAULT,
    val developerModeEnabled: Boolean = false
)

object CurrencyInfo {
    val symbols = mapOf("RUB" to "₽", "USD" to "$", "EUR" to "€", "GBP" to "£", "KZT" to "₸", "BYN" to "Br", "TRY" to "₺", "CNY" to "¥", "AED" to "د.إ", "CHF" to "CHF", "CAD" to "CA$", "AUD" to "A$", "PLN" to "zł", "UAH" to "₴")
    val titles = mapOf(
        "RUB" to "Российский рубль (₽)", "USD" to "Доллар США ($)", "EUR" to "Евро (€)", "GBP" to "Фунт стерлингов (£)",
        "KZT" to "Казахстанский тенге (₸)", "BYN" to "Белорусский рубль (Br)", "TRY" to "Турецкая лира (₺)",
        "CNY" to "Китайский юань (¥)", "AED" to "Дирхам ОАЭ (د.إ)", "CHF" to "Швейцарский франк (CHF)",
        "CAD" to "Канадский доллар (CA$)", "AUD" to "Австралийский доллар (A$)", "PLN" to "Польский злотый (zł)", "UAH" to "Украинская гривна (₴)"
    )
    val codes = titles.keys.toList()
}

object MoneyFormatter {
    fun format(cents: Long, currency: String): String {
        val code = if (currency in CurrencyInfo.codes) currency else "RUB"
        return try {
            val nf = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("ru-RU"))
            nf.currency = Currency.getInstance(code)
            nf.maximumFractionDigits = 2
            nf.minimumFractionDigits = if (cents % 100L == 0L) 0 else 2
            nf.format(java.math.BigDecimal.valueOf(cents, 2))
        } catch (_: Exception) { "${"%.2f".format(Locale.US, cents / 100.0)} ${CurrencyInfo.symbols[code] ?: code}" }
    }
    fun parseCents(value: String): Long? {
        val cleaned = value.replace(" ", "").replace(" ", "").replace(',', '.')
        val amount = cleaned.toBigDecimalOrNull() ?: return null
        if (amount <= java.math.BigDecimal.ZERO) return null
        return try { amount.multiply(java.math.BigDecimal(100)).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact().takeIf { it > 0 } } catch (_: Exception) { null }
    }
}

fun importanceTitle(value: Int) = when (value) { 3 -> "Обязательные"; 2 -> "Желательные"; else -> "Необязательные" }
fun importanceSubtitle(value: Int) = when (value) { 3 -> "Обязательные затраты"; 2 -> "Желательные затраты"; else -> "Необязательные затраты" }
fun LocalDate.russianShort(): String = format(DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru")))
fun LocalDate.russianFull(): String = format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru")))
fun YearMonth.russianTitle(): String = atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru"))).replaceFirstChar { it.uppercase(Locale.forLanguageTag("ru")) }

data class CategoryStats(
    val category: ExpenseCategory,
    val expected: Long,
    val actual: Long,
    val expectedCount: Int = 0,
    val actualCount: Int = 0
) {
    val difference: Long get() = saturatedDifference(actual, expected)
}

data class ReportStatistics(
    val expected: Long,
    val actual: Long,
    val difference: Long,
    val expectedCount: Int,
    val actualCount: Int,
    val categories: List<CategoryStats>,
    val isPartialMonth: Boolean,
    val expectedFullMonth: Long,
    val daysElapsed: Int,
    val daysInMonth: Int,
    val periodTitle: String,
    val periodLabel: String
) {
    val savingsCategories: List<CategoryStats>
        get() = categories.filter { it.difference < 0 }.sortedByDescending { safeAbs(it.difference) }
    val overLimitCategories: List<CategoryStats>
        get() = categories.filter { it.difference > 0 }.sortedByDescending { it.difference }
    val overallStatus: String
        get() = when { difference < 0 -> "saving"; difference > 0 -> "over_limit"; else -> "on_plan" }
    fun partialPeriodStatusText(currency: String): String? {
            if (!isPartialMonth) return null
            val dayText = "$daysElapsed из $daysInMonth дней"
            if (expected == 0L && actual == 0L) {
                return "$periodTitle ещё продолжается: прошло $dayText. Пока недостаточно данных, чтобы оценить динамику расходов. Полной картины за месяц ещё нет."
            }
            val direction = when {
                difference < 0 -> "положительная: фактические расходы ниже плана на ${MoneyFormatter.format(safeAbs(difference), currency)}" 
                difference > 0 -> "отрицательная: фактические расходы выше плана на ${MoneyFormatter.format(difference, currency)}" 
                else -> "нейтральная: фактические расходы соответствуют плану"
            }
            return "$periodTitle ещё продолжается: прошло $dayText. Текущая динамика за прошедшую часть месяца — $direction. Это предварительная оценка, полной картины за месяц пока нет."
        }
    fun deterministicSummary(currency: String): String {
        val comparison = when {
            difference < 0 -> "Фактические расходы ниже плана на ${MoneyFormatter.format(safeAbs(difference), currency)} — это экономия."
            difference > 0 -> "Фактические расходы выше плана на ${MoneyFormatter.format(difference, currency)} — лимит превышен."
            else -> "Фактические расходы соответствуют плану."
        }
        val base = "За $periodTitle ожидаемые расходы за сопоставимый период составили ${MoneyFormatter.format(expected, currency)}, фактические — ${MoneyFormatter.format(actual, currency)}. $comparison"
        return base + (partialPeriodStatusText(currency)?.let { " $it" } ?: "")
    }

    companion object {
        fun calculate(expectedRows: List<Expense>, actualRows: List<Expense>, month: YearMonth, today: LocalDate = LocalDate.now()): ReportStatistics {
            val currentMonth = month == YearMonth.from(today)
            val start = month.atDay(1)
            val comparisonEnd = if (currentMonth) today.plusDays(1) else month.atEndOfMonth().plusDays(1)
            fun expenseDate(expense: Expense) = expense.nextPaymentDate ?: Instant.ofEpochMilli(expense.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
            fun inMonth(expense: Expense) = expenseDate(expense) >= start && expenseDate(expense) < month.atEndOfMonth().plusDays(1)
            fun inPeriod(expense: Expense) = expenseDate(expense) >= start && expenseDate(expense) < comparisonEnd
            val monthExpected = expectedRows.filter(::inMonth)
            val expected = expectedRows.filter(::inPeriod)
            val actual = actualRows.filter(::inPeriod)
            val allCategories = (expected.map { it.category } + actual.map { it.category }).distinctBy { it.id }
            val cats = allCategories.map { category ->
                val expectedInCategory = expected.filter { it.category.id == category.id }
                val actualInCategory = actual.filter { it.category.id == category.id }
                CategoryStats(category, saturatedSum(expectedInCategory.map { it.amountCents }), saturatedSum(actualInCategory.map { it.amountCents }), expectedInCategory.size, actualInCategory.size)
            }.sortedByDescending { safeAbs(it.difference) }
            val periodTitle = month.atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru"))).replaceFirstChar { it.uppercase(Locale.forLanguageTag("ru")) }
            return ReportStatistics(
                expected = saturatedSum(expected.map { it.amountCents }),
                actual = saturatedSum(actual.map { it.amountCents }),
                difference = saturatedDifference(saturatedSum(actual.map { it.amountCents }), saturatedSum(expected.map { it.amountCents })),
                expectedCount = expected.size,
                actualCount = actual.size,
                categories = cats,
                isPartialMonth = currentMonth,
                expectedFullMonth = saturatedSum(monthExpected.map { it.amountCents }),
                daysElapsed = if (currentMonth) today.dayOfMonth else month.lengthOfMonth(),
                daysInMonth = month.lengthOfMonth(),
                periodTitle = periodTitle,
                periodLabel = "%04d-%02d".format(Locale.US, month.year, month.monthValue)
            )
        }

        private fun saturatedSum(values: List<Long>): Long = values.fold(0L) { total, value ->
            try { Math.addExact(total, value) } catch (_: ArithmeticException) { if (value >= 0) Long.MAX_VALUE else Long.MIN_VALUE }
        }
        private fun saturatedDifference(lhs: Long, rhs: Long): Long {
            return try { Math.subtractExact(lhs, rhs) } catch (_: ArithmeticException) { if (lhs >= 0 && rhs < 0) Long.MAX_VALUE else Long.MIN_VALUE }
        }
        private fun safeAbs(value: Long): Long = if (value == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(value)
    }
}

private fun saturatedDifference(lhs: Long, rhs: Long): Long {
    return try { Math.subtractExact(lhs, rhs) } catch (_: ArithmeticException) { if (lhs >= 0 && rhs < 0) Long.MAX_VALUE else Long.MIN_VALUE }
}
private fun safeAbs(value: Long): Long = if (value == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(value)

fun safeAbsoluteLong(value: Long): Long = if (value == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(value)

fun homeSummaryTotal(rows: List<Expense>, actual: Boolean, today: LocalDate = LocalDate.now()): Long {
    val currentMonth = YearMonth.from(today)
    return rows.asSequence()
        .filter { expense ->
            actual || YearMonth.from(
                expense.nextPaymentDate
                    ?: Instant.ofEpochMilli(expense.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
            ) == currentMonth
        }
        .fold(0L) { total, expense ->
            try {
                Math.addExact(total, expense.amountCents)
            } catch (_: ArithmeticException) {
                Long.MAX_VALUE
            }
        }
}
