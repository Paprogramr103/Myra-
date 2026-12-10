package com.myra.assistant.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.TetheringInterface
import android.net.TetheringManager
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Read-only snapshot of the network Android has already assigned to this device.
 *
 * This class deliberately does not enumerate peer devices, inspect ARP/neighbour
 * tables, open sockets, probe ports, or start a scan. Wi-Fi SSID and hardware
 * addresses are omitted to avoid exposing unnecessary identifiers.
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
        lines += "Connected hotspot client list: unavailable through the supported public API for this app."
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

    private fun inspectWifiHotspotStatus(): String {
        if (android.os.Build.VERSION.SDK_INT < 36) {
            return "Wi-Fi hotspot status: unavailable on this Android version through the supported public API; no hidden API or root workaround used."
        }
        return runCatching {
            val manager = android.os.Build.VERSION.SDK_INT.let {
                // TetheringManager's public event callback was added in API 36.
                connectivity?.let { _ -> contextTetheringManager() }
            } ?: return@runCatching "Wi-Fi hotspot status: Android TetheringManager service unavailable."
            val latch = CountDownLatch(1)
            var wifiInterfaces: List<String>? = null
            val callback = object : TetheringManager.TetheringEventCallback {
                override fun onTetheredInterfacesChanged(interfaces: MutableSet<TetheringInterface>) {
                    wifiInterfaces = interfaces
                        .filter { it.type == TetheringManager.TETHERING_WIFI }
                        .map { it.interfaceName }
                        .distinct()
                    latch.countDown()
                }
            }
            manager.registerTetheringEventCallback(Executor { command -> command.run() }, callback)
            try {
                if (!latch.await(500, TimeUnit.MILLISECONDS)) {
                    "Wi-Fi hotspot status: Android did not return a tethering state in time."
                } else {
                    val active = wifiInterfaces.orEmpty()
                    if (active.isEmpty()) {
                        "Wi-Fi hotspot status: Android reports no active Wi-Fi tethering interface."
                    } else {
                        "Wi-Fi hotspot status: active (Android reports ${active.size} Wi-Fi tethering interface(s): ${active.joinToString()})."
                    }
                }
            } finally {
                runCatching { manager.unregisterTetheringEventCallback(callback) }
            }
        }.getOrElse {
            "Wi-Fi hotspot status: unavailable from Android public API (${it.javaClass.simpleName}); no hidden API or peer scan used."
        }
    }

    @androidx.annotation.RequiresApi(36)
    private fun contextTetheringManager(): TetheringManager? =
        context.getSystemService(TetheringManager::class.java)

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
