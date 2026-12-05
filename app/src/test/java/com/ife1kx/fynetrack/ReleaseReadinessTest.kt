package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseReadinessTest {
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
