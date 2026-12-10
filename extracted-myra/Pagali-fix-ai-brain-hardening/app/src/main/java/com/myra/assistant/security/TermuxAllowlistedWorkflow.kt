package com.myra.assistant.security

/**
 * Fixed Termux command profiles. No user-supplied executable, shell string, or arbitrary
 * argument list is accepted by this registry.
 */
data class TermuxTaskSpec(
    val id: String,
    val title: String,
    val commandPath: String,
    val arguments: List<String>,
    val workingDirectory: String,
    val targetScope: String,
)

object TermuxAllowlistedWorkflow {
    private const val TERMUX_NMAP = "/data/data/com.termux/files/usr/bin/nmap"
    private const val TERMUX_IP = "/data/data/com.termux/files/usr/bin/ip"
    private const val TERMUX_HOME = "/data/data/com.termux/files/home"
    private const val TERMUX_BIN = "/data/data/com.termux/files/usr/bin"


    fun createLocalNetworkDiagnostics(profile: String): Result<TermuxTaskSpec> = runCatching {
        val normalized = profile.trim().lowercase()
        val args = when (normalized) {
            "interfaces" -> listOf("-brief", "address")
            "routes" -> listOf("route", "show")
            "link-stats" -> listOf("-s", "link")
            else -> error("केवल interfaces, routes या link-stats allowlisted Termux profile स्वीकार हैं।")
        }
        TermuxTaskSpec(
            id = "termux_local_${normalized}",
            title = when (normalized) {
                "interfaces" -> "Read local interface addresses"
                "routes" -> "Read local route table"
                else -> "Read local interface counters"
            },
            commandPath = TERMUX_IP,
            arguments = args,
            workingDirectory = TERMUX_HOME,
            targetScope = "local device only",
        )
    }

    /**
     * Read-only bounded ClamAV scan of the shared Download directory.
     * Requires explicit user confirmation and Termux shared-storage setup.
     * No quarantine, delete, or repair action is ever requested.
     */
    fun createClamAvDownloadsScan(userConfirmed: Boolean): Result<TermuxTaskSpec> = runCatching {
        require(userConfirmed) { "Downloads scan के लिए स्पष्ट user confirmation आवश्यक है।" }
        TermuxTaskSpec(
            id = "clamav_read_only_downloads_scan",
            title = "Read-only ClamAV scan of Downloads",
            commandPath = "$TERMUX_BIN/clamscan",
            arguments = listOf(
                "--recursive", "--infected", "--no-summary",
                "--max-filesize=50M", "--max-scansize=200M", "--max-files=2000",
                "/sdcard/Download",
            ),
            workingDirectory = TERMUX_HOME,
            targetScope = "read-only /sdcard/Download; maximum 2000 files, 50 MB per file, 200 MB total scan size",
        )
    }

    /**
     * Version-only checks for installed security/static-analysis tools.
     * These profiles never accept a target, file path, shell, or custom arguments.
     */
    fun createToolVersionCheck(profile: String): Result<TermuxTaskSpec> = runCatching {
        val normalized = profile.trim().lowercase()
        val (binary, args, title) = when (normalized) {
            "termux-preflight" -> Triple(
                "/data/data/com.termux/files/usr/bin/sh",
                listOf("-c", "for t in nmap sqlmap nikto yara clamscan apktool jadx nethunter; do if command -v \"\$t\" >/dev/null 2>&1; then printf 'AVAILABLE %s: ' \"\$t\"; command -v \"\$t\"; else printf 'MISSING %s\\n' \"\$t\"; fi; done"),
                "Check Termux tools and NetHunter launcher",
            )
            "nmap-version" -> Triple("$TERMUX_BIN/nmap", listOf("--version"), "Check Nmap installation")
            "sqlmap-version" -> Triple("$TERMUX_BIN/sqlmap", listOf("--version"), "Check SQLMap installation")
            "nikto-version" -> Triple("$TERMUX_BIN/nikto", listOf("-Version"), "Check Nikto installation")
            "yara-version" -> Triple("$TERMUX_BIN/yara", listOf("--version"), "Check YARA installation")
            "clamav-version" -> Triple("$TERMUX_BIN/clamscan", listOf("--version"), "Check ClamAV installation")
            "apktool-version" -> Triple("$TERMUX_BIN/apktool", listOf("--version"), "Check Apktool installation")
            "jadx-version" -> Triple("$TERMUX_BIN/jadx", listOf("--version"), "Check JADX installation")
            else -> error("केवल allowlisted tool version profiles स्वीकार हैं।")
        }
        TermuxTaskSpec(
            id = "termux_tool_$normalized",
            title = title,
            commandPath = binary,
            arguments = args,
            workingDirectory = TERMUX_HOME,
            targetScope = "local Termux tool version only; no target or file is accessed",
        )
    }

    /**
     * Bounded TCP connect scan of the top 20 ports on a confirmed private RFC1918 range.
     * No version detection, scripts, exploit checks, or arbitrary port list is accepted.
     */
    fun createPrivateNetworkTopPortScan(
        cidr: String,
        userConfirmedExactScope: Boolean,
    ): Result<TermuxTaskSpec> = runCatching {
        val scope = AuthorizedNetworkScope.create(cidr, userConfirmedExactScope).getOrThrow()
        TermuxTaskSpec(
            id = "nmap_private_top20_tcp",
            title = "Authorized private-network top-20 TCP port check",
            commandPath = TERMUX_NMAP,
            arguments = listOf(
                "-sT", "-n", "--top-ports", "20", "--max-retries", "1",
                "--host-timeout", "30s", "-T2",
                "${scope.networkAddress}/${scope.prefixLength}",
            ),
            workingDirectory = TERMUX_HOME,
            targetScope = "${scope.networkAddress}/${scope.prefixLength}",
        )
    }

    fun createPrivateNetworkHostDiscovery(
        cidr: String,
        userConfirmedExactScope: Boolean,
    ): Result<TermuxTaskSpec> = runCatching {
        val scope = AuthorizedNetworkScope.create(cidr, userConfirmedExactScope).getOrThrow()
        TermuxTaskSpec(
            id = "nmap_private_host_discovery",
            title = "Authorized private-network host discovery",
            commandPath = TERMUX_NMAP,
            arguments = listOf("-sn", "-n", "${scope.networkAddress}/${scope.prefixLength}"),
            workingDirectory = TERMUX_HOME,
            targetScope = "${scope.networkAddress}/${scope.prefixLength}",
        )
    }
}
