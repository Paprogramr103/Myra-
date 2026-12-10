package com.myra.assistant.security

import android.content.Context
import android.net.TetheringInterface
import android.net.TetheringManager
import androidx.annotation.RequiresApi
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** API 36-only public tethering interface status reader. Does not enumerate clients. */
@RequiresApi(36)
internal object Android36HotspotInspector {
    fun inspect(context: Context): String {
        val manager = context.getSystemService(TetheringManager::class.java)
            ?: return "Wi-Fi hotspot status: Android TetheringManager service unavailable."
        val latch = CountDownLatch(1)
        var wifiInterfaces: List<String>? = null
        val callback = object : TetheringManager.TetheringEventCallback {
            override fun onTetheredInterfacesChanged(interfaces: MutableSet<TetheringInterface>) {
                wifiInterfaces = interfaces
                    .filter { it.getType() == TetheringManager.TETHERING_WIFI }
                    .map { it.getInterface() }
                    .distinct()
                latch.countDown()
            }
        }
        manager.registerTetheringEventCallback(Executor { command -> command.run() }, callback)
        return try {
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
    }
}
