package com.tgk.studio.reliability

import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.tgk.studio.domain.reliability.BatteryHealthSnapshot
import com.tgk.studio.domain.reliability.BroadcastReliabilityCoordinator
import com.tgk.studio.domain.reliability.MemoryPressureLevel
import com.tgk.studio.domain.reliability.NetworkLinkState
import com.tgk.studio.domain.reliability.ReliabilityActionKind
import com.tgk.studio.domain.reliability.ReliabilityDirective
import com.tgk.studio.domain.reliability.ThermalProtectionLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native Android OS bridge monitoring thermal headroom, battery level/temperature,
 * memory trim callbacks, and live ConnectivityManager network availability.
 */
@Singleton
class AndroidDeviceReliabilityMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val coordinator = BroadcastReliabilityCoordinator()

    private val started = AtomicBoolean(false)
    private var directiveListener: ((ReliabilityDirective) -> Unit)? = null

    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320)
            val tempC = tempTenths / 10.0f

            val directive = coordinator.onBatteryUpdated(
                BatteryHealthSnapshot(
                    levelPercent = pct,
                    isCharging = charging,
                    temperatureCelsius = tempC,
                ),
            )
            emitIfActionable(directive)
        }
    }

    private val memoryCallbacks = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(newConfig: Configuration) = Unit

        @Deprecated("Deprecated in API 34, kept for API 29-33 low-memory callbacks")
        override fun onLowMemory() {
            emitIfActionable(coordinator.onMemoryPressure(MemoryPressureLevel.CRITICAL))
        }

        override fun onTrimMemory(level: Int) {
            val mapped = when {
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> MemoryPressureLevel.CRITICAL
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> MemoryPressureLevel.LOW
                else -> MemoryPressureLevel.NORMAL
            }
            emitIfActionable(coordinator.onMemoryPressure(mapped))
        }
    }

    fun startMonitoring(onDirective: (ReliabilityDirective) -> Unit) {
        directiveListener = onDirective
        if (!started.compareAndSet(false, true)) return

        // 1. Thermal status listener (Android 10+ / API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val listener = PowerManager.OnThermalStatusChangedListener { rawStatus ->
                val mapped = when (rawStatus) {
                    PowerManager.THERMAL_STATUS_NONE -> ThermalProtectionLevel.NOMINAL
                    PowerManager.THERMAL_STATUS_LIGHT -> ThermalProtectionLevel.LIGHT
                    PowerManager.THERMAL_STATUS_MODERATE -> ThermalProtectionLevel.MODERATE
                    PowerManager.THERMAL_STATUS_SEVERE -> ThermalProtectionLevel.SEVERE
                    PowerManager.THERMAL_STATUS_CRITICAL -> ThermalProtectionLevel.CRITICAL
                    else -> ThermalProtectionLevel.EMERGENCY
                }
                emitIfActionable(coordinator.onThermalStatusChanged(mapped))
            }
            thermalListener = listener
            runCatching { pm.addThermalStatusListener(listener) }
        }

        // 2. Battery level & temperature monitor
        runCatching {
            context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }

        // 3. Low-memory callback registration
        runCatching { context.registerComponentCallbacks(memoryCallbacks) }

        // 4. Network connectivity loss & recovery monitor
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = cm.getNetworkCapabilities(network)
                val unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
                val link = if (unmetered) {
                    NetworkLinkState.CONNECTED_UNMETERED
                } else {
                    NetworkLinkState.CONNECTED_METERED
                }
                emitIfActionable(coordinator.onNetworkStateChanged(link))
            }

            override fun onLost(network: Network) {
                emitIfActionable(coordinator.onNetworkStateChanged(NetworkLinkState.LOST))
            }
        }
        networkCallback = callback
        runCatching { cm.registerDefaultNetworkCallback(callback) }
    }

    fun stopMonitoring() {
        if (!started.compareAndSet(true, false)) return
        directiveListener = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            thermalListener?.let { listener ->
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                runCatching { pm.removeThermalStatusListener(listener) }
            }
        }
        thermalListener = null

        runCatching { context.unregisterReceiver(batteryReceiver) }
        runCatching { context.unregisterComponentCallbacks(memoryCallbacks) }

        networkCallback?.let { cb ->
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
    }

    private fun emitIfActionable(directive: ReliabilityDirective) {
        if (directive.action != ReliabilityActionKind.NONE) {
            directiveListener?.invoke(directive)
        }
    }
}
