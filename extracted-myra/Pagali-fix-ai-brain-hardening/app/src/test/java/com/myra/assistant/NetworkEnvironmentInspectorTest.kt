package com.myra.assistant

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.myra.assistant.security.NetworkEnvironmentInspector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkEnvironmentInspectorTest {

    @Test
    fun inspectionIsReadOnlyAndDoesNotExposeWifiIdentifiers() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val report = NetworkEnvironmentInspector(context).inspect()

        assertTrue(
            "The report must explicitly state that no scan was attempted.",
            report.contains("No scan was attempted.") ||
                report.contains("Security scan: not run."),
        )
        assertFalse(report.contains("SSID", ignoreCase = true))
        assertFalse(report.contains("MAC address", ignoreCase = true))
    }
}
