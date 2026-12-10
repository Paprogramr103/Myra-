package com.myra.assistant

import com.myra.assistant.security.TermuxAllowlistedWorkflow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxAllowlistedWorkflowTest {
    @Test
    fun createsOnlyFixedNmapHostDiscoveryForConfirmedPrivateScope() {
        val task = TermuxAllowlistedWorkflow
            .createPrivateNetworkHostDiscovery("192.168.43.0/24", true)
            .getOrThrow()

        assertEquals("nmap_private_host_discovery", task.id)
        assertEquals("/data/data/com.termux/files/usr/bin/nmap", task.commandPath)
        assertEquals(listOf("-sn", "-n", "192.168.43.0/24"), task.arguments)
        assertEquals("/data/data/com.termux/files/home", task.workingDirectory)
    }

    @Test
    fun rejectsUnconfirmedAndPublicScopes() {
        assertTrue(
            TermuxAllowlistedWorkflow
                .createPrivateNetworkHostDiscovery("192.168.43.0/24", false)
                .isFailure,
        )
        assertTrue(
            TermuxAllowlistedWorkflow
                .createPrivateNetworkHostDiscovery("8.8.8.0/24", true)
                .isFailure,
        )
    }

    @Test
    fun doesNotAcceptUserSuppliedCommandTextAsExecutable() {
        val result = TermuxAllowlistedWorkflow.createPrivateNetworkHostDiscovery(
            "192.168.43.0/24; id",
            true,
        )
        assertFalse(result.isSuccess)
    }
}
