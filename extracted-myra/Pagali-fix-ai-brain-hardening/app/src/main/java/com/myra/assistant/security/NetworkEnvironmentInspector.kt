package com.myra.assistant.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Read-only snapshot of the network Android has already assigned to this device.
 *
 * This class reports this device's SSID/MAC only when Android exposes them.
 * It deliberately does not enumerate peer devices, inspect ARP/neighbour
 * tables, open sockets, probe ports, or start a scan.
 */
class NetworkEnvironmentInspector(private val context: Context) {
    private val connectivity = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    fun inspect(): String {
        val manager = connectivity
            ?: return "Android network service is unavailable. No network scan, probe, or connection to another device was attempted."

        val network = manager.activeNetwork
            ?: return "No active network connection is reported by Android. No network scan, probe, or connection to another device was attempted."

        val capabilities = manager.getNetworkCapabilities(network)
        val links = manager.getLinkProperties(network)

        val transport = capabilities?.let(::describeTransport) ?: "Unknown"
        val validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val internet = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

        val wifiInfo = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            capabilities?.transportInfo as? WifiInfo
        } else {
            null
        }
        val reportedSsid = runCatching { wifiInfo?.ssid }.getOrNull()
            ?.takeUnless { it.isNullOrBlank() || it == WifiManager.UNKNOWN_SSID || it == "<unknown ssid>" }
        val reportedMac = runCatching { wifiInfo?.macAddress }.getOrNull()
            ?.takeUnless { it.isNullOrBlank() || it.equals("02:00:00:00:00:00", ignoreCase = true) }

        val lines = mutableListOf(
            "Current device network status (read-only)",
            "Transport: $transport",
            "Internet capability: ${if (internet) "available" else "not reported"}",
            "Android validation: ${if (validated) "validated" else "not validated"}",
            "Wi-Fi SSID: ${reportedSsid ?: "unavailable (Wi-Fi inactive, permission/location restriction, or Android redaction)"}",
            "Device Wi-Fi MAC: ${reportedMac?.plus(" (Android-reported; may be randomized)") ?: "unavailable (Android redaction or device policy)"}",
        )

        links?.let { properties ->
            properties.interfaceName?.takeIf { it.isNotBlank() }?.let {
                lines += "Interface: $it"
            }

            val localAddresses = properties.linkAddresses
                .mapNotNull { address ->
                    address.address?.takeIf { it !is Inet4Address || !it.isLoopbackAddress }
                        ?.hostAddress?.substringBefore('%')
                }
                .distinct()
                .take(MAX_ADDRESSES)
            lines += "Local addresses: ${localAddresses.takeIf { it.isNotEmpty() }?.joinToString() ?: "not exposed by Android"}"

            val suggestedScopes = if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                properties.linkAddresses.mapNotNull(::suggestPrivateIpv4Cidr).distinct().take(3)
            } else {
                emptyList()
            }
            lines += "Suggested private Wi-Fi CIDR (not scanned; explicit confirmation required): ${suggestedScopes.takeIf { it.isNotEmpty() }?.joinToString() ?: "unavailable or outside the supported private /24 to /30 range"}"

            val defaultGateways = properties.routes
                .filter { it.destination?.prefixLength == 0 }
                .mapNotNull { route -> route.gateway?.takeUnless { it.isAnyLocalAddress }?.hostAddress?.substringBefore('%') }
                .distinct()
                .take(MAX_ADDRESSES)
            lines += "Default gateway: ${defaultGateways.takeIf { it.isNotEmpty() }?.joinToString() ?: "not exposed by Android"}"

            val dnsServers = properties.dnsServers
                .map(InetAddress::getHostAddress)
                .map { it.substringBefore('%') }
                .distinct()
                .take(MAX_ADDRESSES)
            lines += "DNS servers: ${dnsServers.takeIf { it.isNotEmpty() }?.joinToString() ?: "not exposed by Android"}"
        } ?: run {
            lines += "Link details: not exposed by Android."
        }

        lines += inspectWifiHotspotStatus()
        lines += "Connected hotspot client list: not exposed to ordinary third-party apps on this device unless the OEM exposes a permitted API."
        lines += "Android SoftApCallback client enumeration is a system API guarded by signature-level NETWORK_SETTINGS/privileged permissions; MYRA cannot request or bypass that permission."
        lines += "Hotspot client count: unavailable; MYRA will not guess from ARP/neighbour caches or scan peers."

        // Make the privacy and no-contact guarantees visible in every generated report.
        lines += "Only this device's current Wi-Fi connection identity is reported when Android exposes it."
        lines += "Other devices' SSIDs and MAC addresses are not enumerated."
        lines += "Other-device discovery: not performed."
        lines += "Other-device scan: not performed."
        lines += "Other-device probe: not performed."
        lines += "Other-device connection: not attempted."
        return lines.joinToString("\n")
    }

    private fun suggestPrivateIpv4Cidr(linkAddress: android.net.LinkAddress): String? {
        val address = linkAddress.address as? Inet4Address ?: return null
        val prefix = linkAddress.prefixLength
        if (prefix !in 24..30) return null
        val octets = address.address.map { it.toInt() and 0xff }
        if (octets.size != 4) return null
        val ip = octets.fold(0) { value, octet -> (value shl 8) or octet }
        val mask = -1 shl (32 - prefix)
        val network = ip and mask
        val first = (network ushr 24) and 0xff
        val second = (network ushr 16) and 0xff
        val third = (network ushr 8) and 0xff
        val fourth = network and 0xff
        val isPrivate = first == 10 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168)
        return if (isPrivate) "$first.$second.$third.$fourth/$prefix" else null
    }

    private fun inspectWifiHotspotStatus(): String {
        if (android.os.Build.VERSION.SDK_INT < 36) {
            return "Wi-Fi hotspot status: unavailable on this Android version through the supported public API; no hidden API or root workaround used."
        }
        return runCatching {
            Android36HotspotInspector.inspect(context)
        }.getOrElse {
            "Wi-Fi hotspot status: unavailable from Android public API (${it.javaClass.simpleName}); no hidden API or peer scan used."
        }
    }

    private fun describeTransport(capabilities: NetworkCapabilities): String {
        val transports = buildList {
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Cellular")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("Bluetooth")
        }
        return transports.takeIf { it.isNotEmpty() }?.joinToString(" + ") ?: "Other/unknown"
    }

    private companion object {
        const val MAX_ADDRESSES = 8
    }
}
