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

        assertTrue(report.contains("Wi-Fi SSID: intentionally omitted."))
        assertTrue(report.contains("Device MAC address: intentionally omitted."))
        assertTrue(report.contains("Other-device discovery: not performed."))
        assertTrue(report.contains("Other-device scan: not performed."))
        assertTrue(report.contains("Other-device probe: not performed."))
        assertTrue(report.contains("Other-device connection: not attempted."))
        assertTrue(report.contains("Connected hotspot client list: not exposed"))
        assertTrue(report.contains("Hotspot client count: unavailable"))
    }
}
