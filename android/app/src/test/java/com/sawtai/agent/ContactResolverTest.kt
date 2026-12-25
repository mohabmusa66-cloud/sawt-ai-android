package com.sawtai.agent

import com.sawtai.agent.agent.ContactResolver
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactResolverTest {

    @Test
    fun formatsEgyptianNumbersForWhatsApp() {
        assertEquals("201001234567", ContactResolver.formatForWhatsApp("01001234567"))
        assertEquals("201112345678", ContactResolver.formatForWhatsApp("+20 111 234 5678"))
        assertEquals("201223456789", ContactResolver.formatForWhatsApp("00201223456789"))
        assertEquals("201555555555", ContactResolver.formatForWhatsApp("٠١٥٥٥٥٥٥٥٥٥"))
        assertEquals("966501234567", ContactResolver.formatForWhatsApp("+966 50 123 4567"))
    }

    @Test
    fun normalizesArabicNamesAndCleansSpokenPrepositions() {
        assertEquals(
            ContactResolver.normalizeArabicName("أحمد السعيد"),
            ContactResolver.normalizeArabicName("احمد سعيد")
        )
        assertEquals("محمد", ContactResolver.cleanSpokenContactName("بمحمد"))
        assertEquals("أحمد", ContactResolver.cleanSpokenContactName("لأحمد"))
        assertEquals("ماما", ContactResolver.cleanSpokenContactName("على ماما"))
        assertEquals("باسم", ContactResolver.cleanSpokenContactName("باسم"))
    }
}
