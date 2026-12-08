package com.myra.assistant.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WhatsAppDirectUrlTest {
    @Test
    fun buildsChatUrlWithoutMessage() {
        assertEquals(
            "https://wa.me/919876543210",
            buildWhatsAppDirectUrl("919876543210", ""),
        )
    }

    @Test
    fun encodesDraftMessageAsUtf8AndDoesNotSendIt() {
        val url = buildWhatsAppDirectUrl("919876543210", "Hello world & नमस्ते")
        assertEquals(
            "https://wa.me/919876543210?text=Hello%20world%20%26%20%E0%A4%A8%E0%A4%AE%E0%A4%B8%E0%A5%8D%E0%A4%A4%E0%A5%87",
            url,
        )
    }

    @Test
    fun rejectsNonInternationalOrMalformedNumbers() {
        assertThrows(IllegalArgumentException::class.java) {
            buildWhatsAppDirectUrl("9876543210", "Hi")
        }
    }
}
