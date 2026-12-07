package com.tgk.studio.core.media.compatibility

import android.app.ActivityManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.MediaRecorder
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import com.tgk.studio.domain.compatibility.AndroidDeviceCapabilitySnapshot
import com.tgk.studio.domain.compatibility.AudioHardwareCapability
import com.tgk.studio.domain.compatibility.CameraHardwareCapability
import com.tgk.studio.domain.compatibility.CameraHardwareSupportLevel
import com.tgk.studio.domain.compatibility.HardwareVideoEncoderCapability
import com.tgk.studio.domain.compatibility.ThermalState

/**
 * Real Android system hardware probe collecting all 9 compatibility signals on device:
 * Android version, RAM, CPU, GPU, Hardware Video Encoders, Camera2 capabilities,
 * Audio devices, Available Storage, and Thermal Status.
 */
class AndroidDeviceCompatibilityProbe(
    private val context: Context,
) {
    fun captureSnapshot(gpuRendererHint: String = "Hardware GPU"): AndroidDeviceCapabilitySnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val glEsMajor = (am.deviceConfigurationInfo.reqGlEsVersion and 0xFFFF0000.toInt()) shr 16

        val statFs = StatFs(context.filesDir.absolutePath)
        val availableStorageMb = statFs.availableBytes / (1024L * 1024L)

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.ifBlank { Build.HARDWARE }
        } else {
            Build.HARDWARE
        }

        return AndroidDeviceCapabilitySnapshot(
            deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidApiLevel = Build.VERSION.SDK_INT,
            androidVersionLabel = Build.VERSION.RELEASE ?: "API ${Build.VERSION.SDK_INT}",
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            isLowRamDevice = am.isLowRamDevice,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
            is64BitCpu = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty(),
            cpuSocModel = socModel,
            gpuRenderer = gpuRendererHint,
            glEsMajorVersion = glEsMajor.coerceAtLeast(2),
            videoEncoders = probeHardwareEncoders(),
            camera = probeCameraCapabilities(),
            audio = probeAudioCapabilities(),
            availableStorageMb = availableStorageMb,
            thermalState = probeThermalState(),
        )
    }

    private fun probeHardwareEncoders(): List<HardwareVideoEncoderCapability> {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val results = mutableListOf<HardwareVideoEncoderCapability>()
        val targetMimes = setOf("video/avc", "video/hevc")

        for (info in list.codecInfos) {
            if (!info.isEncoder) continue
            val isHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated && !info.isSoftwareOnly
            } else {
                val lower = info.name.lowercase()
                !lower.startsWith("omx.google.") && !lower.startsWith("c2.android.")
            }

            for (mime in info.supportedTypes) {
                if (mime.lowercase() !in targetMimes) continue
                val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
                val videoCaps = caps.videoCapabilities ?: continue
                val maxW = videoCaps.supportedWidths.upper
                val maxH = videoCaps.supportedHeights.upper
                val maxFps = runCatching {
                    videoCaps.getSupportedFrameRatesFor(
                        minOf(1920, maxW),
                        minOf(1080, maxH),
                    ).upper.toInt()
                }.getOrDefault(30)
                val maxInstances = caps.maxSupportedInstances.coerceAtLeast(1)

                results += HardwareVideoEncoderCapability(
                    codecName = info.name,
                    mimeType = mime.lowercase(),
                    isHardwareAccelerated = isHardware,
                    maxWidth = maxW,
                    maxHeight = maxH,
                    maxFpsAtMaxRes = maxFps,
                    maxConcurrentInstances = maxInstances,
                )
            }
        }
        return results
    }

    private fun probeCameraCapabilities(): CameraHardwareCapability {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return CameraHardwareCapability(
                hasBackCamera = false,
                hasFrontCamera = false,
                hardwareLevel = CameraHardwareSupportLevel.NONE,
                maxVideoWidth = 0,
                maxVideoHeight = 0,
                supports60FpsVideo = false,
            )

        var hasBack = false
        var hasFront = false
        var bestLevel = CameraHardwareSupportLevel.LEGACY
        var maxW = 1280
        var maxH = 720
        var supports60 = false

        val ids = runCatching { cm.cameraIdList }.getOrDefault(emptyArray())
        for (id in ids) {
            val chars = runCatching { cm.getCameraCharacteristics(id) }.getOrNull() ?: continue
            when (chars.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_BACK -> hasBack = true
                CameraCharacteristics.LENS_FACING_FRONT -> hasFront = true
            }
            val level = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> CameraHardwareSupportLevel.LEVEL_3
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> CameraHardwareSupportLevel.FULL
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> CameraHardwareSupportLevel.LIMITED
                else -> CameraHardwareSupportLevel.LEGACY
            }
            if (level.ordinal > bestLevel.ordinal) {
                bestLevel = level
            }

            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val sizes = map?.getOutputSizes(MediaRecorder::class.java).orEmpty()
            for (sz in sizes) {
                if (sz.width * sz.height > maxW * maxH) {
                    maxW = sz.width
                    maxH = sz.height
                }
            }
            val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty()
            if (fpsRanges.any { it.upper >= 60 }) {
                supports60 = true
            }
        }

        return CameraHardwareCapability(
            hasBackCamera = hasBack,
            hasFrontCamera = hasFront,
            hardwareLevel = if (!hasBack && !hasFront) CameraHardwareSupportLevel.NONE else bestLevel,
            maxVideoWidth = maxW,
            maxVideoHeight = maxH,
            supports60FpsVideo = supports60,
        )
    }

    private fun probeAudioCapabilities(): AudioHardwareCapability {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val inputs = am.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val hasBuiltIn = inputs.any { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
        val hasUsb = inputs.any {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        val hasWired = inputs.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
        val hasBt = inputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }

        return AudioHardwareCapability(
            hasBuiltInMic = hasBuiltIn,
            hasUsbAudioInput = hasUsb,
            hasWiredHeadset = hasWired,
            hasBluetoothAudioInput = hasBt,
            supportsInternalPlaybackCapture = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
        )
    }

    private fun probeThermalState(): ThermalState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ThermalState.NOMINAL
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> ThermalState.NOMINAL
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalState.LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalState.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalState.SEVERE
            else -> ThermalState.CRITICAL
        }
    }
}
