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
}
