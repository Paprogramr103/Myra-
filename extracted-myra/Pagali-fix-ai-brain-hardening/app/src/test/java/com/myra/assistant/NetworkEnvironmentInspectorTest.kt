package com.myra.assistant

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.myra.assistant.security.NetworkEnvironmentInspector
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkEnvironmentInspectorTest {

    @Test
    fun inspectionReportStatesPrivacyAndNoContactGuarantees() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val report = NetworkEnvironmentInspector(context).inspect()

        assertTrue(report.contains("Wi-Fi SSID:"))
        assertTrue(report.contains("Device Wi-Fi MAC:"))
        assertTrue(report.contains("Only this device's current Wi-Fi connection identity"))
        assertTrue(report.contains("Other devices' SSIDs and MAC addresses are not enumerated."))
        assertTrue(report.contains("Other-device discovery: not performed."))
        assertTrue(report.contains("Other-device scan: not performed."))
        assertTrue(report.contains("Other-device probe: not performed."))
        assertTrue(report.contains("Other-device connection: not attempted."))
        assertTrue(report.contains("Connected hotspot client list: not exposed"))
        assertTrue(report.contains("Hotspot client count: unavailable"))
        assertTrue(report.contains("Wi-Fi hotspot status: unavailable on this Android version"))
    }
}
