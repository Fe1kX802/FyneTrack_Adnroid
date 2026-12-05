package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ReportStatisticsTest {
    @Test
    fun partialMonthComparesElapsedDaysAndKeepsFullPlanSeparately() {
        val month = YearMonth.of(2026, 11)
        val category = ExpenseCategory("car", "Автомобиль")
        val expected = listOf(
            Expense(title = "План до текущего дня", amountCents = 5_000, nextPaymentDate = LocalDate.of(2026, 11, 10), category = category),
            Expense(title = "План позже", amountCents = 5_000, nextPaymentDate = LocalDate.of(2026, 11, 24), category = category)
        )
        val actual = listOf(
            Expense(title = "Факт", amountCents = 4_000, nextPaymentDate = LocalDate.of(2026, 11, 15), category = category)
        )

        val stats = ReportStatistics.calculate(expected, actual, month, today = LocalDate.of(2026, 11, 18))

        assertEquals(5_000L, stats.expected)
        assertEquals(10_000L, stats.expectedFullMonth)
        assertEquals(4_000L, stats.actual)
        assertEquals(-1_000L, stats.difference)
        assertTrue(stats.isPartialMonth)
        assertEquals(18, stats.daysElapsed)
    }

    @Test
    fun completedMonthUsesWholeMonthAndFindsOverLimitCategory() {
        val month = YearMonth.of(2026, 10)
        val category = ExpenseCategory("food", "Продукты")
        val expected = listOf(
            Expense(title = "План", amountCents = 10_000, nextPaymentDate = LocalDate.of(2026, 10, 3), category = category)
        )
        val actual = listOf(
            Expense(title = "Факт", amountCents = 12_500, nextPaymentDate = LocalDate.of(2026, 10, 29), category = category)
        )

        val stats = ReportStatistics.calculate(expected, actual, month, today = LocalDate.of(2026, 11, 18))

        assertFalse(stats.isPartialMonth)
        assertEquals(10_000L, stats.expected)
        assertEquals(12_500L, stats.actual)
        assertEquals(2_500L, stats.difference)
        assertEquals("over_limit", stats.overallStatus)
        assertEquals(category.id, stats.overLimitCategories.single().category.id)
        assertTrue(stats.savingsCategories.isEmpty())
    }
    @Test
    fun unplannedActualExpenseIsReportedAsAnOverLimitCategory() {
        val month = YearMonth.of(2026, 11)
        val category = ExpenseCategory("transport", "Транспорт")
        val actual = listOf(
            Expense(title = "Незапланированный расход", amountCents = 3_250, nextPaymentDate = LocalDate.of(2026, 11, 10), category = category)
        )

        val stats = ReportStatistics.calculate(emptyList(), actual, month, today = LocalDate.of(2026, 11, 18))

        assertEquals(0L, stats.expected)
        assertEquals(3_250L, stats.actual)
        assertEquals(3_250L, stats.overLimitCategories.single().difference)
        assertEquals(category.id, stats.overLimitCategories.single().category.id)
    }

}
