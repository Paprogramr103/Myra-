package com.myra.assistant.security

/**
 * Safety gate for MYRA's future local-network diagnostics.
 *
 * This class does not perform network activity. It only validates a user-confirmed
 * IPv4 CIDR scope before a scanner may be constructed by a separate execution layer.
 * Public, multicast, link-local and oversized ranges are deliberately rejected.
 */
data class AuthorizedNetworkScope private constructor(
    val networkAddress: String,
    val prefixLength: Int,
    val firstHostAddress: String,
    val lastHostAddress: String,
    val hostCount: Int,
) {
    companion object {
        private const val MAX_HOSTS = 254L

        fun create(cidr: String, userConfirmed: Boolean): Result<AuthorizedNetworkScope> = runCatching {
            require(userConfirmed) { "Explicit user confirmation is required before scanning." }
            val parts = cidr.trim().split("/")
            require(parts.size == 2) { "Enter an IPv4 CIDR scope such as 192.168.1.0/24." }
            val ip = parseIpv4(parts[0])
            require(parts[1].matches(Regex("(0|[1-9][0-9]?)"))) {
                "CIDR prefix must contain decimal digits only."
            }
            val prefix = parts[1].toIntOrNull()
                ?: throw IllegalArgumentException("CIDR prefix must be a number.")
            require(prefix in 24..30) { "Only IPv4 private scopes from /24 through /30 are supported (maximum 254 hosts)." }

            val mask = (-1L shl (32 - prefix)) and 0xFFFF_FFFFL
            val network = ip and mask
            val broadcast = network or (mask xor 0xFFFF_FFFFL)
            val hosts = broadcast - network - 1L
            require(hosts in 1..MAX_HOSTS) { "Scope is too large; maximum supported size is 254 hosts." }
            require(isPrivateRfc1918(network) && isPrivateRfc1918(broadcast)) {
                "Only RFC1918 private IPv4 ranges (10/8, 172.16/12, 192.168/16) are allowed."
            }
            require(ip == network) { "Enter the canonical network address, not a device address." }

            AuthorizedNetworkScope(
                networkAddress = formatIpv4(network),
                prefixLength = prefix,
                firstHostAddress = formatIpv4(network + 1),
                lastHostAddress = formatIpv4(broadcast - 1),
                hostCount = hosts.toInt(),
            )
        }

        private fun parseIpv4(value: String): Long {
            val octets = value.split(".")
            require(octets.size == 4) { "A valid IPv4 address is required." }
            return octets.fold(0L) { result, octet ->
                require(octet.matches(Regex("(0|[1-9][0-9]{0,2})"))) {
                    "IPv4 octets must contain decimal digits only, without signs or leading zeroes."
                }
                val number = octet.toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid IPv4 octet.")
                require(number in 0..255 && (octet == "0" || !octet.startsWith("0"))) {
                    "Invalid IPv4 octet."
                }
                (result shl 8) or number.toLong()
            }
        }

        private fun isPrivateRfc1918(ip: Long): Boolean {
            val first = (ip ushr 24).toInt()
            val second = ((ip ushr 16) and 0xFF).toInt()
            return first == 10 ||
                (first == 172 && second in 16..31) ||
                (first == 192 && second == 168)
        }

        private fun formatIpv4(ip: Long): String =
            listOf(24, 16, 8, 0).joinToString(".") { shift ->
                ((ip ushr shift) and 0xFF).toString()
            }
    }
}
