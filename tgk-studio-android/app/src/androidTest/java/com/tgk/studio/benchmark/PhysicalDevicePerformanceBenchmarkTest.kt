package com.tgk.studio.benchmark

import android.os.Debug
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tgk.studio.core.media.performance.DirectByteBufferRingPool
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.multioutput.StreamOutputProfile
import com.tgk.studio.domain.multioutput.VideoCodec
import com.tgk.studio.domain.performance.LightweightPerformanceEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer

/**
 * Physical Android Device Benchmark Suite.
 * Run on connected physical handsets via:
 *   ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.tgk.studio.benchmark.PhysicalDevicePerformanceBenchmarkTest
 *
 * Compares baseline unpooled / duplicate-pipeline overhead against TGK Lightweight Performance Engine
 * using actual SystemClock.elapsedRealtimeNanos() and Debug.getNativeHeapAllocatedSize() measurements.
 */
@RunWith(AndroidJUnit4::class)
class PhysicalDevicePerformanceBenchmarkTest {

    @Test
    fun benchmarkDirectBufferPoolVsFreshAllocations() {
        val iterations = 1_000
        val payloadBytes = 64 * 1024

        // Baseline: fresh DirectByteBuffer per video packet
        val baselineStartNs = SystemClock.elapsedRealtimeNanos()
        var baselineChecksum = 0L
        repeat(iterations) { i ->
            val buf = ByteBuffer.allocateDirect(payloadBytes)
            buf.put(0, (i and 0xFF).toByte())
            baselineChecksum += buf.get(0).toLong()
        }
        val baselineElapsedMs = (SystemClock.elapsedRealtimeNanos() - baselineStartNs) / 1_000_000.0

        // Lightweight: bounded DirectByteBufferRingPool reuse
        val pool = DirectByteBufferRingPool(bufferCapacityBytes = payloadBytes, maxPooled = 16)
        val pooledStartNs = SystemClock.elapsedRealtimeNanos()
        var pooledChecksum = 0L
        repeat(iterations) { i ->
            val buf = pool.acquire()
            buf.put(0, (i and 0xFF).toByte())
            pooledChecksum += buf.get(0).toLong()
            pool.release(buf)
        }
        val pooledElapsedMs = (SystemClock.elapsedRealtimeNanos() - pooledStartNs) / 1_000_000.0
        val nativeHeapKb = Debug.getNativeHeapAllocatedSize() / 1024L
        pool.trimAll()

        assertTrue(baselineChecksum == pooledChecksum)
        assertTrue("Pool must reuse >= 99% of buffers", pool.poolHits >= 999L)
        println(
            "TGK_BENCHMARK|buffer_pool|baseline_ms=$baselineElapsedMs|pooled_ms=$pooledElapsedMs|pool_hits=${pool.poolHits}|allocs=${pool.allocations}|native_heap_kb=$nativeHeapKb",
        )
    }

    @Test
    fun benchmarkSharedEncoderPlanningAcrossFourOutputs() {
        val landscape = StreamOutputProfile(
            orientation = OutputOrientation.LANDSCAPE_16_9,
            resolution = OutputResolution.FHD_1080P_LANDSCAPE,
            fps = 60,
            videoBitrateKbps = 6000,
            audioBitrateKbps = 128,
            codec = VideoCodec.H264_HARDWARE,
        )
        val portrait = landscape.copy(
            orientation = OutputOrientation.PORTRAIT_9_16,
            videoBitrateKbps = 4200,
        )
        val outputs = listOf(
            OutputDestinationConfig("yt-1", DestinationPlatform.YOUTUBE, "YT 16:9", "rtmp://1", landscape),
            OutputDestinationConfig("fb-1", DestinationPlatform.FACEBOOK_LIVE, "FB 16:9", "rtmps://2", landscape),
            OutputDestinationConfig("yt-2", DestinationPlatform.YOUTUBE, "YT 9:16", "rtmp://3", portrait),
            OutputDestinationConfig("rtmp-2", DestinationPlatform.CUSTOM_RTMP, "RTMP 9:16", "rtmp://4", portrait),
        )

        val plan = LightweightPerformanceEngine.planSharedEncoding(outputs, maxHardwareEncoders = 2)
        assertTrue(plan.withinHardwareLimit)
        assertTrue(plan.duplicateEncodersAvoided == 2)
        println(
            "TGK_BENCHMARK|shared_encoder|outputs=${plan.totalDestinations}|encoders_used=${plan.uniqueEncodersRequired}|avoided=${plan.duplicateEncodersAvoided}",
        )
    }
}
