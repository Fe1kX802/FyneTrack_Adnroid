package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class DemoDataFactoryTest {
    @Test
    fun datasetCoversCurrentAndTwoPreviousMonthsWithSavingsAndOverruns() {
        val today = LocalDate.of(2026, 12, 23)
        val demo = DemoDataFactory.create(today)

        assertEquals(24, demo.expected.size)
        assertEquals(26, demo.actual.size)
        assertEquals(9, demo.categories.size)
        assertTrue(demo.expected.all { it.amountCents > 0L })
        assertTrue(demo.actual.all { it.amountCents > 0L })
        assertTrue(demo.expected.all { it.id.startsWith(DemoDataFactory.ID_PREFIX) })
        assertTrue(demo.actual.all { it.id.startsWith(DemoDataFactory.ID_PREFIX) })
        assertTrue(
            demo.actual.filter { YearMonth.from(requireNotNull(it.nextPaymentDate)) == YearMonth.from(today) }
                .all { !requireNotNull(it.nextPaymentDate).isAfter(today) }
        )

        val stats = ReportStatistics.calculate(demo.expected, demo.actual, YearMonth.from(today), today)
        assertTrue(stats.savingsCategories.isNotEmpty())
        assertTrue(stats.overLimitCategories.isNotEmpty())
        assertTrue(stats.actual > 0L)
        assertTrue(stats.expected > 0L)
        assertTrue(stats.expectedFullMonth > stats.expected)
    }

    @Test
    fun mergingTheSameSeedTwiceDoesNotDuplicateRowsOrRemoveUserRows() {
        val today = LocalDate.of(2026, 12, 23)
        val demo = DemoDataFactory.create(today)
        val userRow = Expense(id = "user-expense", title = "Мой расход", amountCents = 12_345L)
        val firstExpected = DemoDataFactory.mergeMissing(listOf(userRow), demo.expected)
        val secondExpected = DemoDataFactory.mergeMissing(firstExpected, demo.expected)
        val firstActual = DemoDataFactory.mergeMissing(emptyList(), demo.actual)
        val secondActual = DemoDataFactory.mergeMissing(firstActual, demo.actual)

        assertEquals(firstExpected, secondExpected)
        assertEquals(firstActual, secondActual)
        assertTrue(secondExpected.any { it.id == userRow.id })
        assertEquals(demo.expected.size + 1, secondExpected.size)
    }

    @Test
    fun removalOnlyDeletesGeneratedRows() {
        val generated = DemoDataFactory.create(LocalDate.of(2026, 12, 23)).expected
        val userRow = Expense(id = "user-expense", title = "Мой расход", amountCents = 12_345L)
        val remaining = DemoDataFactory.removeGenerated(generated + userRow)

        assertEquals(listOf(userRow), remaining)
        assertFalse(remaining.any { it.id.startsWith(DemoDataFactory.ID_PREFIX) })
    }

    @Test
    fun sameInputProducesStableIdentifiersAndAmounts() {
        val today = LocalDate.of(2026, 12, 23)
        assertEquals(DemoDataFactory.create(today), DemoDataFactory.create(today))
    }
}
