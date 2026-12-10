package com.myra.assistant

import com.myra.assistant.security.TermuxAllowlistedWorkflow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxAllowlistedWorkflowTest {
    @Test
    fun createsBoundedTopTwentyTcpScanOnlyForConfirmedPrivateRange() {
        val task = TermuxAllowlistedWorkflow
            .createPrivateNetworkTopPortScan("192.168.43.0/24", true)
            .getOrThrow()
        assertEquals("/data/data/com.termux/files/usr/bin/nmap", task.commandPath)
        assertEquals(
            listOf("-sT", "-n", "--top-ports", "20", "--max-retries", "1", "--host-timeout", "30s", "-T2", "192.168.43.0/24"),
            task.arguments,
        )
        assertTrue(TermuxAllowlistedWorkflow.createPrivateNetworkTopPortScan("8.8.8.0/24", true).isFailure)
        assertTrue(TermuxAllowlistedWorkflow.createPrivateNetworkTopPortScan("192.168.43.0/24", false).isFailure)
        assertTrue(TermuxAllowlistedWorkflow.createPrivateNetworkTopPortScan("192.168.43.0/16", true).isFailure)
    }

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
    @Test
    fun clamAvDownloadsScanRequiresConfirmationAndIsReadOnlyAndBounded() {
        assertTrue(TermuxAllowlistedWorkflow.createClamAvDownloadsScan(false).isFailure)
        val task = TermuxAllowlistedWorkflow.createClamAvDownloadsScan(true).getOrThrow()
        assertEquals("/data/data/com.termux/files/usr/bin/clamscan", task.commandPath)
        assertEquals(
            listOf("--recursive", "--infected", "--no-summary", "--max-filesize=50M", "--max-scansize=200M", "--max-files=2000", "/sdcard/Download"),
            task.arguments,
        )
        assertTrue(task.arguments.none { it.contains("delete", ignoreCase = true) || it.contains("quarantine", ignoreCase = true) })
    }

    @Test
    fun securityToolVersionProfilesAreFixedAndNeverAcceptTargetsOrCommands() {
        val profiles = listOf(
            "nmap-version" to "/data/data/com.termux/files/usr/bin/nmap",
            "sqlmap-version" to "/data/data/com.termux/files/usr/bin/sqlmap",
            "nikto-version" to "/data/data/com.termux/files/usr/bin/nikto",
            "yara-version" to "/data/data/com.termux/files/usr/bin/yara",
            "clamav-version" to "/data/data/com.termux/files/usr/bin/clamscan",
            "apktool-version" to "/data/data/com.termux/files/usr/bin/apktool",
            "jadx-version" to "/data/data/com.termux/files/usr/bin/jadx",
        )
        profiles.forEach { (profile, expectedPath) ->
            val task = TermuxAllowlistedWorkflow.createToolVersionCheck(profile).getOrThrow()
            assertEquals(expectedPath, task.commandPath)
            assertTrue(task.arguments.isNotEmpty())
            assertTrue(task.arguments.all { it.startsWith("-") })
            assertTrue(task.targetScope.contains("no target or file", ignoreCase = true))
        }
        assertTrue(TermuxAllowlistedWorkflow.createToolVersionCheck("sqlmap https://example.com").isFailure)
        assertTrue(TermuxAllowlistedWorkflow.createToolVersionCheck("shell").isFailure)
    }

    @Test
    fun localDiagnosticsExposeOnlyFixedReadOnlyProfiles() {
        val interfaces = TermuxAllowlistedWorkflow.createLocalNetworkDiagnostics("interfaces").getOrThrow()
        assertEquals("/data/data/com.termux/files/usr/bin/ip", interfaces.commandPath)
        assertEquals(listOf("-brief", "address"), interfaces.arguments)
        assertEquals("local device only", interfaces.targetScope)

        val routes = TermuxAllowlistedWorkflow.createLocalNetworkDiagnostics("routes").getOrThrow()
        assertEquals(listOf("route", "show"), routes.arguments)

        val linkStats = TermuxAllowlistedWorkflow.createLocalNetworkDiagnostics("link-stats").getOrThrow()
        assertEquals(listOf("-s", "link"), linkStats.arguments)
        assertEquals("local device only", linkStats.targetScope)
    }

    @Test
    fun localDiagnosticsRejectUnknownProfiles() {
        assertTrue(TermuxAllowlistedWorkflow.createLocalNetworkDiagnostics("shell").isFailure)
        assertTrue(TermuxAllowlistedWorkflow.createLocalNetworkDiagnostics("nmap").isFailure)
    }

    @Test
    fun termuxPreflightReportsAvailabilityForFixedAllowlistedBinaries() {
        val task = TermuxAllowlistedWorkflow.createToolVersionCheck("termux-preflight").getOrThrow()
        assertEquals("/data/data/com.termux/files/usr/bin/sh", task.commandPath)
        assertTrue(task.arguments.any { it.contains("command -v") })
        assertTrue(task.arguments.any { it.contains("nethunter") })
        assertTrue(task.arguments.none { it.contains("apt install") || it.contains("rm ") })
    }

}
