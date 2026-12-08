package com.myra.assistant.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerButtonTriggerTest {
    @Test
    fun acceptsOnlyRapidScreenToggleWindow() {
        assertTrue(isRapidScreenToggle(60L))
        assertTrue(isRapidScreenToggle(600L))
        assertTrue(isRapidScreenToggle(250L))
        assertFalse(isRapidScreenToggle(59L))
        assertFalse(isRapidScreenToggle(601L))
        assertFalse(isRapidScreenToggle(0L))
    }
}
