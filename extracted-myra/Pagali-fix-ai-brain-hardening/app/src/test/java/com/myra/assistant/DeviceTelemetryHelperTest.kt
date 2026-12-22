package com.myra.assistant

import com.myra.assistant.system.DeviceTelemetryHelper
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceTelemetryHelperTest {

    @Test
    fun `reports valid cpu and device storage telemetry`() {
        val context = RuntimeEnvironment.getApplication()
        val status = DeviceTelemetryHelper(context).readSystemStatus(isTorchOn = false)

        assertTrue("CPU core count must be positive", status.cpuCoreCount >= 1)
        assertTrue("Total device storage must not be negative", status.totalStorageMb >= 0L)
        assertTrue("Free device storage must not be negative", status.freeStorageMb >= 0L)
        assertTrue(
            "Free device storage cannot exceed total device storage",
            status.freeStorageMb <= status.totalStorageMb,
        )
        status.cpuLoadAverage1m?.let {
            assertTrue("CPU load average must be finite and non-negative", it.isFinite() && it >= 0.0)
        }
    }
}
