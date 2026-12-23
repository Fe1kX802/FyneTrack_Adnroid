package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseReadinessTest {
    @Test
    fun expectedHomeSummaryIncludesOnlyTheCurrentMonthWhileActualSummaryIsAllTime() {
        val today = java.time.LocalDate.of(2026, 12, 23)
        val currentMonth = Expense(
            id = "current",
            title = "Текущий месяц",
            amountCents = 100L,
            nextPaymentDate = java.time.LocalDate.of(2026, 12, 5)
        )
        val previousMonth = Expense(
            id = "previous",
            title = "Предыдущий месяц",
            amountCents = 200L,
            nextPaymentDate = java.time.LocalDate.of(2026, 11, 5)
        )
        val undatedCurrentMonth = Expense(
            id = "undated-current",
            title = "Без даты",
            amountCents = 300L,
            createdAt = java.time.LocalDate.of(2026, 12, 10).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        )
        val rows = listOf(currentMonth, previousMonth, undatedCurrentMonth)

        assertEquals(400L, homeSummaryTotal(rows, actual = false, today = today))
        assertEquals(600L, homeSummaryTotal(rows, actual = true, today = today))
    }

    @Test
    fun homeSummaryTotalSaturatesInsteadOfOverflowing() {
        val today = java.time.LocalDate.of(2026, 12, 23)
        val rows = listOf(
            Expense(id = "max", title = "Максимум", amountCents = Long.MAX_VALUE, nextPaymentDate = today),
            Expense(id = "overflow", title = "Переполнение", amountCents = 100L, nextPaymentDate = today)
        )

        assertEquals(Long.MAX_VALUE, homeSummaryTotal(rows, actual = false, today = today))
    }


    @Test
    fun importanceLabelsUsePluralProductTerms() {
        assertEquals("Необязательные", importanceTitle(1))
        assertEquals("Желательные", importanceTitle(2))
        assertEquals("Обязательные", importanceTitle(3))
        assertEquals("Необязательные затраты", importanceSubtitle(1))
        assertEquals("Желательные затраты", importanceSubtitle(2))
        assertEquals("Обязательные затраты", importanceSubtitle(3))
    }

    @Test
    fun notificationPriorityLabelsUseTheSameTerms() {
        assertEquals("Все уровни", NotificationPriority.ALL.title)
        assertEquals("Желательные и обязательные", NotificationPriority.MEDIUM_AND_HIGH.title)
        assertEquals("Только обязательные", NotificationPriority.HIGH_ONLY.title)
        assertTrue(NotificationPriority.ALL.includes(1))
        assertTrue(NotificationPriority.ALL.includes(2))
        assertTrue(NotificationPriority.ALL.includes(3))
        assertFalse(NotificationPriority.MEDIUM_AND_HIGH.includes(1))
        assertTrue(NotificationPriority.MEDIUM_AND_HIGH.includes(2))
        assertTrue(NotificationPriority.MEDIUM_AND_HIGH.includes(3))
        assertFalse(NotificationPriority.HIGH_ONLY.includes(1))
        assertFalse(NotificationPriority.HIGH_ONLY.includes(2))
        assertTrue(NotificationPriority.HIGH_ONLY.includes(3))
    }

    @Test
    fun moneyParsingUsesCentsAndRejectsNonPositiveValues() {
        assertEquals(12345L, MoneyFormatter.parseCents("123,45"))
        assertEquals(100L, MoneyFormatter.parseCents("1"))
        assertNull(MoneyFormatter.parseCents("0"))
        assertNull(MoneyFormatter.parseCents("-10,00"))
        assertNull(MoneyFormatter.parseCents("abc"))
        assertNull(MoneyFormatter.parseCents("92233720368547758,08"))
        assertTrue(CurrencyInfo.codes.all { MoneyFormatter.format(12_345L, it).isNotBlank() })
    }
}
