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
    private const val TERMUX_HOME = "/data/data/com.termux/files/home"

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
