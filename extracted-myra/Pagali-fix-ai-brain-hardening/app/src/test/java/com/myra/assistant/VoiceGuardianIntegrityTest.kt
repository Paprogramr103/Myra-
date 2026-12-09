package com.myra.assistant

import com.myra.assistant.security.VoiceGuardianEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class VoiceGuardianIntegrityTest {
    @Test
    fun acceptsOnlyPinnedSha256ModelChecksums() {
        val checksum = "0123456789abcdef".repeat(4)
        assertEquals(checksum, VoiceGuardianEngine.requireTrustedModelChecksum(checksum))
        assertEquals(checksum, VoiceGuardianEngine.requireTrustedModelChecksum(checksum.uppercase()))
    }

    @Test
    fun refusesMissingOrMalformedModelChecksums() {
        listOf(null, "", "not-a-checksum", "0123456789abcdef").forEach { value ->
            try {
                VoiceGuardianEngine.requireTrustedModelChecksum(value)
                fail("Expected untrusted checksum to be rejected: $value")
            } catch (_: IllegalArgumentException) {
                // Expected fail-closed behavior.
            }
        }
    }
}
