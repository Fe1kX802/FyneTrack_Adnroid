package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class FinancialReportBuilderTest {
    @Test
    fun modelOnlyAddsRecommendationsAndConclusionToDeterministicReport() {
        val month = YearMonth.of(2026, 10)
        val savingCategory = ExpenseCategory("food", "Продукты")
        val overCategory = ExpenseCategory("transport", "Транспорт")
        val expected = listOf(
            Expense(
                title = "План питания",
                amountCents = 10_000,
                nextPaymentDate = LocalDate.of(2026, 10, 5),
                category = savingCategory
            ),
            Expense(
                title = "План транспорта",
                amountCents = 5_000,
                nextPaymentDate = LocalDate.of(2026, 10, 5),
                category = overCategory
            )
        )
        val actual = listOf(
            Expense(
                title = "Факт питания",
                amountCents = 7_000,
                nextPaymentDate = LocalDate.of(2026, 10, 20),
                category = savingCategory
            ),
            Expense(
                title = "Факт транспорта",
                amountCents = 6_500,
                nextPaymentDate = LocalDate.of(2026, 10, 20),
                category = overCategory
            )
        )
        val stats = ReportStatistics.calculate(
            expected,
            actual,
            month,
            today = LocalDate.of(2026, 11, 1)
        )

        val report = FinancialReportBuilder.validate(
            """{"recommendations":["Проверять затраты на транспорт перед поездками."],"conclusion":"Главный приоритет — контроль транспорта."}""",
            stats,
            "RUB"
        )

        assertEquals(stats.deterministicSummary("RUB"), report.summary)
        assertEquals(1, report.positiveChanges.size)
        assertTrue(report.positiveChanges.single().contains("Продукты"))
        assertEquals(1, report.attentionPoints.size)
        assertTrue(report.attentionPoints.single().contains("Транспорт"))
        assertEquals(listOf("Проверять затраты на транспорт перед поездками."), report.recommendations)
        assertEquals("Главный приоритет — контроль транспорта.", report.conclusion)
    }

    @Test
    fun malformedModelJsonIsRejectedInsteadOfShowingAnEmptySuccess() {
        val stats = ReportStatistics.calculate(
            emptyList(),
            emptyList(),
            YearMonth.of(2026, 10),
            today = LocalDate.of(2026, 11, 1)
        )

        val error = runCatching {
            FinancialReportBuilder.validate(
                """{"recommendations":[]}""",
                stats,
                "RUB"
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertTrue(error?.message.orEmpty().contains("заключения"))
    }

    @Test
    fun emptyRecommendationsAreAValidModelResultWhenConclusionExists() {
        val stats = ReportStatistics.calculate(
            emptyList(),
            emptyList(),
            YearMonth.of(2026, 10),
            today = LocalDate.of(2026, 11, 1)
        )

        val report = FinancialReportBuilder.validate(
            """{"recommendations":[],"conclusion":"Данных для дополнительных советов недостаточно."}""",
            stats,
            "RUB"
        )

        assertTrue(report.recommendations.isEmpty())
        assertEquals("Данных для дополнительных советов недостаточно.", report.conclusion)
    }

    @Test
    fun shortAdvisorPromptsExcludeUnderBudgetCategoriesAndUnsafeRepliesUseRules() {
        val month = YearMonth.of(2026, 12)
        val food = ExpenseCategory("food", "Продукты")
        val transport = ExpenseCategory("transport", "Транспорт")
        fun row(category: ExpenseCategory, amount: Long) = Expense(
            title = "test", category = category, amountCents = amount,
            nextPaymentDate = LocalDate.of(2026, 12, 1)
        )
        val stats = ReportStatistics.calculate(
            listOf(row(food, 300_000), row(transport, 200_000)),
            listOf(row(food, 240_000), row(transport, 310_000)),
            month, today = LocalDate.of(2027, 1, 1)
        )
        val prompts = FinancialReportBuilder.advisorPrompts(stats, "RUB")
        assertEquals(2, prompts.size)
        assertTrue(prompts.first().contains("Транспорт"))
        assertTrue(prompts.none { it.contains("Продукты") })
        val good = FinancialReportBuilder.advisorReport(
            listOf("Сравнивайте доступные маршруты.", "Главный приоритет — контроль транспорта."),
            stats, "RUB"
        )
        assertEquals(0, good.ruleFallbackCount)
        assertTrue(good.recommendations.single().contains("Сравнивайте"))
        val unsafe = FinancialReportBuilder.advisorReport(
            listOf("Улучшить транспортное состояние.", "Общий план затрат превышен, но приоритет контроля был удовлетворен."),
            stats, "RUB"
        )
        assertEquals(2, unsafe.ruleFallbackCount)
        assertTrue(unsafe.recommendations.single().contains("правило приложения"))
        assertTrue(!unsafe.recommendations.single().contains("Увеличить"))
        assertEquals(stats.deterministicSummary("RUB"), unsafe.summary)
    }

    @Test
    fun noOverspendingHasNoAdviceAndPartialPeriodRemainsExplicit() {
        val month = YearMonth.of(2027, 1)
        val stats = ReportStatistics.calculate(emptyList(), emptyList(), month, today = LocalDate.of(2027, 1, 1))
        assertEquals(1, FinancialReportBuilder.advisorPrompts(stats, "RUB").size)
        val report = FinancialReportBuilder.advisorReport(
            listOf("Пока недостаточно данных."), stats, "RUB"
        )
        assertTrue(report.recommendations.isEmpty())
        assertTrue(report.conclusion.startsWith("Оценка предварительная."))
    }
}
