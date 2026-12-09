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
    @Test
    fun directCallRequestDoesNotClaimThatTheCallConnected() {
        val message = phoneCallInitiationMessage("Amit", "9876543210", null, directCallRequested = true)

        assertTrue(message.contains("कॉल शुरू करने का अनुरोध"))
        assertTrue(message.contains("पुष्टि MYRA नहीं कर सकती"))
        assertFalse(message.contains("कॉल कनेक्ट हो गई"))
    }

    @Test
    fun dialerFallbackClearlySaysThatTheUserMustPlaceTheCall() {
        val message = phoneCallInitiationMessage("Amit", "9876543210", "1", directCallRequested = false)

        assertTrue(message.contains("फोन डायलर खोला गया"))
        assertTrue(message.contains("Call बटन स्वयं दबाएँ"))
        assertTrue(message.contains("MYRA ने कॉल नहीं की है"))
    }

}
