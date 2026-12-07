package com.tgk.studio.compatibility

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tgk.studio.core.media.compatibility.AndroidDeviceCompatibilityProbe
import com.tgk.studio.domain.compatibility.RequestedStreamSettings
import com.tgk.studio.domain.compatibility.UniversalCompatibilityEngine
import com.tgk.studio.domain.compatibility.VideoResolution
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical Android Device Instrumentation Probe.
 * Execute across physical Android phones via:
 *   ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.tgk.studio.compatibility.UniversalCompatibilityDeviceProbeTest
 */
@RunWith(AndroidJUnit4::class)
class UniversalCompatibilityDeviceProbeTest {

    @Test
    fun probesRealDeviceHardwareAndProducesValidSafeProfile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val probe = AndroidDeviceCompatibilityProbe(context)
        val snapshot = probe.captureSnapshot()
        val recommendation = UniversalCompatibilityEngine.evaluate(snapshot)

        assertTrue("Expected positive RAM detection", snapshot.totalRamMb > 0)
        assertTrue("Expected >= 1 CPU core", snapshot.cpuCores >= 1)
        assertTrue("Expected >= 1 practical output", recommendation.maxPracticalOutputs >= 1)
        assertTrue(
            "Recommended resolution must be within device supported resolutions",
            recommendation.supportedResolutions.contains(recommendation.resolution),
        )

        val clamped = UniversalCompatibilityEngine.clampRequestedSettings(
            snapshot = snapshot,
            requested = RequestedStreamSettings(
                resolution = VideoResolution.P1080,
                fps = 60,
                bitrateKbps = 9000,
                requestedSimultaneousOutputs = 6,
                requireDualOrientation = true,
            ),
        )
        assertTrue(
            "Clamped outputs must never exceed maxPracticalOutputs",
            clamped.allowedOutputs <= recommendation.maxPracticalOutputs,
        )
    }
}
