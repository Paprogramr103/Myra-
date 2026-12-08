package com.myra.assistant.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolExecutionFailurePolicyTest {
    @Test
    fun securityFailuresExplainThatAndroidBlockedTheAction() {
        val message = toolExecutionFailureMessage(SecurityException("private platform detail"))

        assertTrue(message.contains("Android"))
        assertTrue(message.contains("Permissions"))
        assertFalse(message.contains("private platform detail"))
    }

    @Test
    fun unexpectedFailuresNeverClaimSuccessOrAutomaticallyRetry() {
        val message = toolExecutionFailureMessage(IllegalStateException("internal detail"))

        assertTrue(message.contains("पूरी नहीं हो सकी"))
        assertTrue(message.contains("सफल नहीं बताया"))
        assertTrue(message.contains("अपने-आप दोबारा प्रयास नहीं"))
        assertFalse(message.contains("internal detail"))
    }
}
