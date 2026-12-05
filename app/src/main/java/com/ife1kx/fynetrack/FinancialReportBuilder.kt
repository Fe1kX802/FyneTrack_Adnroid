package com.ife1kx.fynetrack

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/** Builds the same deterministic finance payload as the iOS report generator. */
data class FinancialReport(
    val summary: String,
    val positiveChanges: List<String>,
    val attentionPoints: List<String>,
    val trends: List<String>,
    val recommendations: List<String>,
    val conclusion: String
)

object FinancialReportBuilder {
    fun makePrompt(context: Context, stats: ReportStatistics, currency: String): String {
        fun status(difference: Long) = when { difference < 0 -> "saving"; difference > 0 -> "over_limit"; else -> "on_plan" }
        fun categoryPayload(category: CategoryStats) = JSONObject().apply {
            put("name", category.category.title)
            put("actual_amount", majorUnits(category.actual))
            put("expected_amount", majorUnits(category.expected))
            put("difference_amount", majorUnits(category.difference))
            put("status", status(category.difference))
            put("actual_count", category.actualCount)
            put("expected_count", category.expectedCount)
        }
        val categories = JSONArray().apply { stats.categories.take(30).forEach { put(categoryPayload(it)) } }
        val savings = JSONArray().apply { stats.savingsCategories.take(6).forEach { put(categoryPayload(it)) } }
        val over = JSONArray().apply { stats.overLimitCategories.take(6).forEach { put(categoryPayload(it)) } }
        val progress = JSONObject().apply {
            put("is_partial_month", stats.isPartialMonth)
            put("days_elapsed", stats.daysElapsed)
            put("days_in_month", stats.daysInMonth)
            put("expected_to_date_amount", majorUnits(stats.expected))
            put("actual_to_date_amount", majorUnits(stats.actual))
            put("expected_full_month_amount", majorUnits(stats.expectedFullMonth))
            put("current_status_text", stats.partialPeriodStatusText(currency).orEmpty())
        }
        val totals = JSONObject().apply {
            put("actual_amount", majorUnits(stats.actual))
            put("expected_amount", majorUnits(stats.expected))
            put("difference_amount", majorUnits(stats.difference))
            put("status", stats.overallStatus)
            put("actual_count", stats.actualCount)
            put("expected_count", stats.expectedCount)
        }
        val payload = JSONObject().apply {
            put("schema_version", 2)
            put("period", stats.periodLabel)
            put("period_title", stats.periodTitle)
            put("currency", currency)
            put("money_unit", currency)
            put("difference_definition", "actual minus expected; negative means saving and under plan; positive means overspending and over the user limit; zero means on plan")
            put("overall_status", stats.overallStatus)
            put("period_progress", progress)
            put("totals", totals)
            put("categories", categories)
            put("largest_savings", savings)
            put("over_limit_categories", over)
            put("category_note", "Category status values are authoritative and must never be reclassified. Negative difference means saving; positive difference means overspending. Lists are pre-sorted by deviation size. Totals cover the selected month comparison period only.")
        }
        val masterPrompt = runCatching {
            context.assets.open("FinancialAnalystPrompt.txt").bufferedReader().use { it.readText() }
        }.getOrDefault(DEFAULT_PROMPT)
        return """
            $masterPrompt

            Подготовь развёрнутый отчёт по следующим данным FyneTrack. Все числовые показатели и статусы категорий уже рассчитаны приложением. Никогда не меняй знак отклонения и статус. Отрицательная разница означает экономию, положительная — перерасход. Для текущего незавершённого месяца используй только сопоставимые данные по прошедшим дням и явно укажи, что итог предварительный.
            ${payload.toString(2)}
        """.trimIndent()
    }

    fun validate(raw: String, stats: ReportStatistics, currency: String): FinancialReport {
        val cleaned = raw.replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val decoded = runCatching {
            val first = cleaned.indexOf('{')
            val last = cleaned.lastIndexOf('}')
            require(first >= 0 && last >= first)
            JSONObject(cleaned.substring(first, last + 1))
        }.getOrNull()
        val recommendations = decoded?.optJSONArray("recommendations")?.toStringList().orEmpty().take(5)
        val conclusion = decoded?.optString("conclusion", "").orEmpty().trim()
        val positive = stats.savingsCategories.take(6).map { category ->
            "В категории «${category.category.title}» план составлял ${MoneyFormatter.format(category.expected, currency)}, фактические расходы — ${MoneyFormatter.format(category.actual, currency)}. Экономия составила ${MoneyFormatter.format(safeAbs(category.difference), currency)}."
        }
        val attention = stats.overLimitCategories.take(6).map { category ->
            if (category.expected == 0L) {
                "В категории «${category.category.title}» расходы не были запланированы, однако фактически потрачено ${MoneyFormatter.format(category.actual, currency)}. Это незапланированный расход."
            } else {
                "В категории «${category.category.title}» план составлял ${MoneyFormatter.format(category.expected, currency)}, фактические расходы — ${MoneyFormatter.format(category.actual, currency)}. Лимит превышен на ${MoneyFormatter.format(category.difference, currency)}."
            }
        }
        val trends = stats.partialPeriodStatusText(currency)?.let(::listOf).orEmpty()
        return FinancialReport(
            summary = stats.deterministicSummary(currency),
            positiveChanges = positive,
            attentionPoints = attention,
            trends = trends,
            recommendations = recommendations,
            conclusion = conclusion
        )
    }

    private fun JSONArray.toStringList(): List<String> = buildList {
        for (i in 0 until length()) optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
    }

    private fun majorUnits(cents: Long): String = BigDecimal.valueOf(cents, 2).stripTrailingZeros().toPlainString()
    private fun safeAbs(value: Long): Long = if (value == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(value)

    private const val DEFAULT_PROMPT = """
        ТЫ — ФИНАНСОВЫЙ АНАЛИТИК FYNETRACK.
        Не предлагай покупки, услуги, ремонты, дополнительные траты, увеличение бюджета или расходование экономии. Используй только переданный JSON. Не выдумывай суммы, причины покупок, привычки и финансовые данные.
        Отклонение = фактические расходы минус ожидаемые. Отрицательная разница — экономия; положительная — перерасход; ноль — план соблюдён. Никогда не меняй статусы категорий. Не смешивай largest_savings и over_limit_categories. При нулевом плане и положительном факте это незапланированный расход.
        Для текущего незавершённого месяца используй только сопоставимые данные за прошедшие дни. Укажи, что полной картины пока нет. Не прогнозируй итог месяца. Для завершённого месяца не придумывай динамику относительно других месяцев.
        Верни только JSON с ключами summary, positive_changes, attention_points, trends, recommendations, conclusion. summary: 4–6 предложений. positive_changes и attention_points: до 6 пунктов строго по соответствующим массивам JSON. trends: один пункт для незавершённого месяца, иначе пустой массив. recommendations: до 5 конкретных советов по сокращению/контролю расходов, обоснованных данными; если оснований нет, пустой массив. conclusion: 2–3 предложения.
        Пиши естественно по-русски. Используй слово «затраты», не «потраты». Названия категорий копируй точно. Не повторяй предложения. Без Markdown и текста вне JSON.
    """
}
