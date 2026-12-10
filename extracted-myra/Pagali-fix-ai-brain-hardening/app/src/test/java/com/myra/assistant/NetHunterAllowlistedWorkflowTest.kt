package com.myra.assistant

import com.myra.assistant.security.NetHunterAllowlistedWorkflow
import org.junit.Assert.*
import org.junit.Test

class NetHunterAllowlistedWorkflowTest {
    @Test fun sqlmapAllowsOnlyConfirmedPrivateLabUrlAndSafeBannerProfile() {
        val task = NetHunterAllowlistedWorkflow.createTask("sqlmap", target = "http://192.168.1.20:8080/item?id=1", userConfirmedExactScope = true).getOrThrow()
        assertEquals("sh", task.arguments.first())
        assertTrue(task.arguments.contains("sqlmap"))
        assertTrue(task.arguments.any { it.contains("MISSING_TOOL") })
        assertTrue(task.arguments.contains("--banner"))
        assertFalse(task.arguments.any { it.contains("dump", true) || it.contains("os-shell") })
        assertTrue(NetHunterAllowlistedWorkflow.createTask("sqlmap", target = "https://example.com", userConfirmedExactScope = true).isFailure)
    }

    @Test fun niktoRequiresPrivateLabAndConfirmation() {
        assertTrue(NetHunterAllowlistedWorkflow.createTask("nikto", target = "http://10.0.0.5:8080", userConfirmedExactScope = true).isSuccess)
        assertTrue(NetHunterAllowlistedWorkflow.createTask("nikto", target = "http://8.8.8.8", userConfirmedExactScope = true).isFailure)
        assertTrue(NetHunterAllowlistedWorkflow.createTask("nikto", target = "http://192.168.1.2", userConfirmedExactScope = false).isFailure)
    }

    @Test fun yaraRequiresLocalRulesAndLocalTargetFile() {
        val task = NetHunterAllowlistedWorkflow.createTask("yara", target = "/sdcard/Download/sample.apk", rulesPath = "/sdcard/Download/myra-rules.yar", userConfirmedExactScope = true).getOrThrow()
        assertTrue(task.arguments.contains("/sdcard/Download/myra-rules.yar"))
        assertTrue(task.arguments.contains("/sdcard/Download/sample.apk"))
        assertTrue(task.arguments.contains("52428800"))
        assertTrue(task.arguments.any { it.contains("TARGET_TOO_LARGE") })
        assertTrue(NetHunterAllowlistedWorkflow.createTask("yara", target = "/sdcard/Download/../private.apk", rulesPath = "/sdcard/Download/rules.yar", userConfirmedExactScope = true).isFailure)
    }

    @Test fun apktoolAndJadxOnlyAcceptLocalApk() {
        assertTrue(NetHunterAllowlistedWorkflow.createTask("apktool", apkPath = "/sdcard/Download/demo.apk", userConfirmedExactScope = true).isSuccess)
        assertTrue(NetHunterAllowlistedWorkflow.createTask("jadx", apkPath = "/sdcard/Download/demo.zip", userConfirmedExactScope = true).isFailure)
        assertTrue(NetHunterAllowlistedWorkflow.createTask("jadx", apkPath = "/sdcard/Download/demo.apk", userConfirmedExactScope = false).isFailure)
    }
    @Test fun rootlessPreflightUsesOnlyFixedAvailabilityChecks() {
        val task = NetHunterAllowlistedWorkflow.createTask("preflight", userConfirmedExactScope = true).getOrThrow()
        assertEquals("nethunter_rootless_preflight", task.id)
        assertEquals("/data/data/com.termux/files/usr/bin/nethunter", task.commandPath)
        assertTrue(task.arguments.contains("sh"))
        assertTrue(task.arguments.any { it.contains("command -v") })
        assertTrue(task.arguments.none { it.contains("rm ") || it.contains("apt install") })
    }

    @Test fun apkAnalysisVerifiesOutputDirectoryAndDoesNotOverwriteExistingResults() {
        val task = NetHunterAllowlistedWorkflow.createTask("jadx", apkPath = "/sdcard/Download/sample.apk", userConfirmedExactScope = true).getOrThrow()
        assertTrue(task.arguments.any { it.contains("OUTPUT_VERIFIED_DIR") })
        assertTrue(task.arguments.any { it.contains("OUTPUT_ALREADY_EXISTS") })
        assertTrue(task.arguments.contains("/sdcard/Download/MyraAnalysis/sample-jadx"))
        assertTrue(task.arguments.contains("209715200"))
        assertTrue(task.arguments.any { it.contains("OUTPUT_VERIFIED_DIR") })
    }

}
