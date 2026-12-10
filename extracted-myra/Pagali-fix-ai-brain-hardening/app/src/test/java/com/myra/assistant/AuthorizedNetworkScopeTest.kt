package com.myra.assistant

import com.myra.assistant.security.AuthorizedNetworkScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthorizedNetworkScopeTest {
    @Test
    fun acceptsExplicitlyConfirmedPrivate24Scope() {
        val result = AuthorizedNetworkScope.create("192.168.43.0/24", userConfirmed = true)
        assertTrue(result.isSuccess)
        val scope = result.getOrThrow()
        assertEquals("192.168.43.0", scope.networkAddress)
        assertEquals("192.168.43.1", scope.firstHostAddress)
        assertEquals("192.168.43.254", scope.lastHostAddress)
        assertEquals(254, scope.hostCount)
    }

    @Test
    fun rejectsScopeWithoutExplicitConfirmation() {
        assertFalse(AuthorizedNetworkScope.create("192.168.1.0/24", userConfirmed = false).isSuccess)
    }

    @Test
    fun rejectsPublicAndNonCanonicalScopes() {
        assertFalse(AuthorizedNetworkScope.create("8.8.8.0/24", true).isSuccess)
        assertFalse(AuthorizedNetworkScope.create("192.168.1.12/24", true).isSuccess)
    }

    @Test
    fun rejectsRangesLargerThan254Hosts() {
        assertFalse(AuthorizedNetworkScope.create("10.0.0.0/16", true).isSuccess)
    }

    @Test
    fun rejectsMalformedIpv4AndPrefixes() {
        assertFalse(AuthorizedNetworkScope.create("192.168.1.999/24", true).isSuccess)
        assertFalse(AuthorizedNetworkScope.create("192.168.1.0/31", true).isSuccess)
        assertFalse(AuthorizedNetworkScope.create("192.168.001.0/24", true).isSuccess)
        assertFalse(AuthorizedNetworkScope.create("192.168.+1.0/24", true).isSuccess)
        assertFalse(AuthorizedNetworkScope.create("192.168.1.0/+24", true).isSuccess)
    }

    @Test
    fun acceptsSmallestSupportedPrivateScope() {
        val result = AuthorizedNetworkScope.create("192.168.1.0/30", userConfirmed = true)
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrThrow().hostCount)
    }
}
