package com.myra.assistant.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneNumberMatcherTest {
    @Test
    fun matchesFullIndianNumberWithOrWithoutCountryPrefix() {
        assertEquals(
            "Asha",
            PhoneNumberMatcher.matchUniqueContactName(
                "+91 98765 43210",
                listOf("Asha" to "9876543210", "Other" to "9123456789"),
            ),
        )
    }

    @Test
    fun doesNotMatchOnOnlySevenDigitSuffix() {
        assertNull(
            PhoneNumberMatcher.matchUniqueContactName(
                "1234567",
                listOf("First" to "9871234567", "Second" to "8761234567"),
            ),
        )
    }

    @Test
    fun refusesDifferentNamesForSameNumber() {
        assertNull(
            PhoneNumberMatcher.matchUniqueContactName(
                "9876543210",
                listOf("Asha" to "9876543210", "Riya" to "+91 9876543210"),
            ),
        )
    }

    @Test
    fun returnsNullForMissingOrTooShortCallerId() {
        assertNull(PhoneNumberMatcher.matchUniqueContactName(null, listOf("Asha" to "9876543210")))
        assertNull(PhoneNumberMatcher.matchUniqueContactName("123456", listOf("Asha" to "123456")))
    }
}
