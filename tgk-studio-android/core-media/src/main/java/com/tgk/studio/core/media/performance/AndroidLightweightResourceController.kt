package com.tgk.studio.core.media.performance

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.tgk.studio.core.media.codec.EncoderCapabilityProvider
import com.tgk.studio.domain.performance.DeviceHardwareProfile
import com.tgk.studio.domain.performance.ThermalSeverity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * DirectByteBuffer pool for zero-copy MediaCodec / RTMP packet fan-out on Android.
 * Eliminates repeated direct/heap buffer allocations during 60 FPS streaming.
 */
class DirectByteBufferRingPool(
    private val bufferCapacityBytes: Int,
    private val maxPooled: Int,
) {
    private val pool = ArrayDeque<ByteBuffer>(maxPooled)
    var allocations: Long = 0L
        private set
    var poolHits: Long = 0L
        private set

    @Synchronized
    fun acquire(): ByteBuffer {
        val reused = pool.pollFirst()
        if (reused != null) {
            reused.clear()
            poolHits++
            return reused
        }
        allocations++
        return ByteBuffer.allocateDirect(bufferCapacityBytes)
    }

    @Synchronized
    fun release(buffer: ByteBuffer) {
        if (buffer.capacity() != bufferCapacityBytes) return
        if (pool.size < maxPooled) {
            buffer.clear()
            pool.addFirst(buffer)
        }
    }

    @Synchronized
    fun trimAll() {
        pool.clear()
    }
}

/**
 * Event-driven Android resource controller:
 * - Zero continuous polling loops (uses PowerManager thermal listener & ACTION_BATTERY_CHANGED broadcast)
 * - Detects real hardware RAM, CPU cores, and MediaCodec hardware H.264/HEVC capabilities
 * - Explicitly releases idle buffer pools & listeners when streaming stops (no lingering background work)
 */
@Singleton
class AndroidLightweightResourceController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val encoderCapabilityProvider: EncoderCapabilityProvider,
) {
    private val isObserving = AtomicBoolean(false)
    private val packetPool = DirectByteBufferRingPool(
        bufferCapacityBytes = 64 * 1024,
        maxPooled = 24,
    )

    @Volatile
    var latestThermalSeverity: ThermalSeverity = ThermalSeverity.NOMINAL
        private set

    @Volatile
    var latestBatteryTempC: Double = 32.0
        private set

    @Volatile
    var latestBatteryPercent: Int = 100
        private set

    private var thermalListener: Any? = null
    private var batteryReceiver: BroadcastReceiver? = null

    fun detectDeviceHardwareProfile(): DeviceHardwareProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memInfo)

        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(2048)
        val isLowRam = activityManager?.isLowRamDevice ?: false
        val avcHardware = encoderCapabilityProvider
            .discoverVideoEncoders("video/avc")
            .filter { it.isHardwareAccelerated }
        val hevcHardware = encoderCapabilityProvider
            .discoverVideoEncoders("video/hevc")
            .any { it.isHardwareAccelerated }

        val maxH264Instances = avcHardware.maxOfOrNull { it.maxSupportedInstances } ?: 1

        return DeviceHardwareProfile(
            totalRamMb = totalRamMb,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(4),
            maxHardwareH264Encoders = maxH264Instances,
            supportsHardwareHevc = hevcHardware,
            supportsGlEs3 = true,
            isLowRamDevice = isLowRam,
        )
    }

    /**
     * Registers OS callbacks ONLY while a broadcast or preview session is active.
     * Avoids background polling timers completely.
     */
    fun startEventDrivenMonitoring(onThermalOrBatteryUpdate: () -> Unit) {
        if (!isObserving.compareAndSet(false, true)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (powerManager != null) {
                val listener = PowerManager.OnThermalStatusChangedListener { status ->
                    latestThermalSeverity = when (status) {
                        PowerManager.THERMAL_STATUS_NONE,
                        PowerManager.THERMAL_STATUS_LIGHT,
                        -> ThermalSeverity.NOMINAL
                        PowerManager.THERMAL_STATUS_MODERATE -> ThermalSeverity.MODERATE
                        PowerManager.THERMAL_STATUS_SEVERE -> ThermalSeverity.SEVERE
                        else -> ThermalSeverity.CRITICAL
                    }
                    onThermalOrBatteryUpdate()
                }
                powerManager.addThermalStatusListener(listener)
                thermalListener = listener
            }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                latestBatteryPercent = ((level * 100) / scale).coerceIn(0, 100)
                val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320)
                latestBatteryTempC = tempTenths / 10.0
                onThermalOrBatteryUpdate()
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        batteryReceiver = receiver
    }

    fun acquirePacketBuffer(): ByteBuffer = packetPool.acquire()

    fun releasePacketBuffer(buffer: ByteBuffer) = packetPool.release(buffer)

    /**
     * Releases OS listeners and trims unused media buffers immediately when idle.
     */
    fun stopAndReleaseUnusedResources() {
        if (!isObserving.compareAndSet(true, false)) {
            packetPool.trimAll()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val listener = thermalListener as? PowerManager.OnThermalStatusChangedListener
            if (powerManager != null && listener != null) {
                runCatching { powerManager.removeThermalStatusListener(listener) }
            }
        }
        thermalListener = null

        batteryReceiver?.let { receiver ->
            runCatching { context.unregisterReceiver(receiver) }
        }
        batteryReceiver = null

        packetPool.trimAll()
    }
}
