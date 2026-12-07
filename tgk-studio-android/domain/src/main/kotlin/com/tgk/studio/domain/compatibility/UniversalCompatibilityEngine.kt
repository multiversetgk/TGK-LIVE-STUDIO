package com.tgk.studio.domain.compatibility

/**
 * Three automatic device compatibility profiles for TGK STUDIO.
 */
enum class CompatibilityProfileTier(val displayLabel: String) {
    PERFORMANCE("PERFORMANCE"),
    BALANCED("BALANCED"),
    HIGH_QUALITY("HIGH QUALITY"),
}

enum class CameraHardwareSupportLevel {
    LEGACY,
    LIMITED,
    FULL,
    LEVEL_3,
    NONE,
}

enum class CompatibilityWarningSeverity {
    INFO,
    WARNING,
    BLOCKING,
}

enum class ThermalState {
    NOMINAL,
    LIGHT,
    MODERATE,
    SEVERE,
    CRITICAL,
}

data class VideoResolution(
    val width: Int,
    val height: Int,
    val label: String,
) {
    val pixelCount: Int get() = width * height

    companion object {
        val P540 = VideoResolution(960, 540, "540p")
        val P720 = VideoResolution(1280, 720, "720p")
        val P1080 = VideoResolution(1920, 1080, "1080p")
    }
}

data class HardwareVideoEncoderCapability(
    val codecName: String,
    val mimeType: String,
    val isHardwareAccelerated: Boolean,
    val maxWidth: Int,
    val maxHeight: Int,
    val maxFpsAtMaxRes: Int,
    val maxConcurrentInstances: Int,
)

data class CameraHardwareCapability(
    val hasBackCamera: Boolean,
    val hasFrontCamera: Boolean,
    val hardwareLevel: CameraHardwareSupportLevel,
    val maxVideoWidth: Int,
    val maxVideoHeight: Int,
    val supports60FpsVideo: Boolean,
)

data class AudioHardwareCapability(
    val hasBuiltInMic: Boolean,
    val hasUsbAudioInput: Boolean,
    val hasWiredHeadset: Boolean,
    val hasBluetoothAudioInput: Boolean,
    val supportsInternalPlaybackCapture: Boolean,
)

/**
 * Complete snapshot of all 9 detected Android device capabilities.
 */
data class AndroidDeviceCapabilitySnapshot(
    val deviceLabel: String,
    val androidApiLevel: Int,
    val androidVersionLabel: String,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowRamDevice: Boolean,
    val cpuCores: Int,
    val is64BitCpu: Boolean,
    val cpuSocModel: String,
    val gpuRenderer: String,
    val glEsMajorVersion: Int,
    val videoEncoders: List<HardwareVideoEncoderCapability>,
    val camera: CameraHardwareCapability,
    val audio: AudioHardwareCapability,
    val availableStorageMb: Long,
    val thermalState: ThermalState,
)

data class CompatibilityWarning(
    val code: String,
    val severity: CompatibilityWarningSeverity,
    val title: String,
    val message: String,
)

data class RequestedStreamSettings(
    val resolution: VideoResolution,
    val fps: Int,
    val bitrateKbps: Int,
    val preferHevc: Boolean = false,
    val requestedSimultaneousOutputs: Int = 1,
    val requireDualOrientation: Boolean = false,
)

data class UniversalCompatibilityRecommendation(
    val recommendedProfile: CompatibilityProfileTier,
    val resolution: VideoResolution,
    val fps: Int,
    val bitrateKbps: Int,
    val recommendedEncoderMime: String,
    val recommendedEncoderName: String,
    val maxPracticalOutputs: Int,
    val supportsDualOrientation: Boolean,
    val warnings: List<CompatibilityWarning>,
    val supportedResolutions: List<VideoResolution>,
    val summaryReason: String,
)

data class ClampedStreamSettingsResult(
    val resolution: VideoResolution,
    val fps: Int,
    val bitrateKbps: Int,
    val encoderMime: String,
    val allowedOutputs: Int,
    val dualOrientationAllowed: Boolean,
    val wasClamped: Boolean,
    val warnings: List<CompatibilityWarning>,
)

/**
 * Universal Android Compatibility Engine.
 *
 * Inspects all 9 hardware/system capabilities, classifies devices into
 * PERFORMANCE / BALANCED / HIGH QUALITY, automatically recommends safe
 * resolution/FPS/bitrate/encoder/max outputs, never forces unsupported
 * resolutions or encoder counts, and produces clear compatibility warnings.
 */
object UniversalCompatibilityEngine {

    private val orderedResolutions = listOf(
        VideoResolution.P540,
        VideoResolution.P720,
        VideoResolution.P1080,
    )

    fun evaluate(snapshot: AndroidDeviceCapabilitySnapshot): UniversalCompatibilityRecommendation {
        val warnings = mutableListOf<CompatibilityWarning>()

        val hwAvc = snapshot.videoEncoders
            .filter { it.isHardwareAccelerated && it.mimeType.equals("video/avc", ignoreCase = true) }
            .maxByOrNull { it.maxWidth * it.maxHeight * it.maxConcurrentInstances }

        val hwHevc = snapshot.videoEncoders
            .filter { it.isHardwareAccelerated && it.mimeType.equals("video/hevc", ignoreCase = true) }
            .maxByOrNull { it.maxWidth * it.maxHeight }

        val primaryEncoder = hwAvc ?: hwHevc ?: snapshot.videoEncoders.firstOrNull()

        val hardwareEncoderInstances = (hwAvc?.maxConcurrentInstances ?: 0).coerceAtLeast(
            if (primaryEncoder != null) 1 else 0,
        )

        if (hwAvc == null) {
            warnings += CompatibilityWarning(
                code = "NO_HW_AVC_ENCODER",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "Hardware H.264 encoder unavailable",
                message = "No dedicated hardware H.264 encoder was reported. Resolution and outputs are capped to prevent overheating.",
            )
        }

        // Compute true intersection of encoder max resolution and camera max resolution.
        val maxSupportedWidth = minOf(
            primaryEncoder?.maxWidth ?: VideoResolution.P720.width,
            snapshot.camera.maxVideoWidth.takeIf { it > 0 } ?: VideoResolution.P720.width,
        )
        val maxSupportedHeight = minOf(
            primaryEncoder?.maxHeight ?: VideoResolution.P720.height,
            snapshot.camera.maxVideoHeight.takeIf { it > 0 } ?: VideoResolution.P720.height,
        )

        val supportedResolutions = orderedResolutions.filter {
            it.width <= maxSupportedWidth && it.height <= maxSupportedHeight
        }.ifEmpty { listOf(VideoResolution.P540) }

        val maxSupportedResolution = supportedResolutions.last()

        val hardwareSupports60Fps =
            snapshot.camera.supports60FpsVideo &&
                (primaryEncoder?.maxFpsAtMaxRes ?: 30) >= 60

        // API / OS capability checks
        if (snapshot.androidApiLevel < 29 || !snapshot.audio.supportsInternalPlaybackCapture) {
            warnings += CompatibilityWarning(
                code = "INTERNAL_AUDIO_UNAVAILABLE",
                severity = CompatibilityWarningSeverity.INFO,
                title = "Internal device audio requires Android 10+",
                message = "Android ${snapshot.androidVersionLabel} (API ${snapshot.androidApiLevel}) cannot capture internal game/app audio via AudioPlaybackCapture. Microphone audio works normally.",
            )
        }

        if (snapshot.glEsMajorVersion < 3) {
            warnings += CompatibilityWarning(
                code = "GLES3_UNAVAILABLE",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "Limited GPU shader support (OpenGL ES ${snapshot.glEsMajorVersion})",
                message = "GPU (${snapshot.gpuRenderer}) does not report OpenGL ES 3.0+. Complex multi-layer effects are simplified to keep frame pacing steady.",
            )
        }

        if (snapshot.camera.hardwareLevel == CameraHardwareSupportLevel.LEGACY) {
            warnings += CompatibilityWarning(
                code = "LEGACY_CAMERA_PIPELINE",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "Basic Camera2 LEGACY hardware level",
                message = "Camera hardware reports LEGACY level. Frame rate is stabilized at 30 FPS for reliable exposure and focus.",
            )
        }

        if (snapshot.audio.hasBluetoothAudioInput && !snapshot.audio.hasUsbAudioInput && !snapshot.audio.hasWiredHeadset) {
            warnings += CompatibilityWarning(
                code = "BLUETOOTH_SCO_BANDWIDTH",
                severity = CompatibilityWarningSeverity.INFO,
                title = "Bluetooth microphone bandwidth limit",
                message = "Bluetooth SCO microphones run at 16 kHz mono and cannot use live headphone monitoring due to echo latency.",
            )
        }

        if (snapshot.availableStorageMb < 500) {
            warnings += CompatibilityWarning(
                code = "STORAGE_CRITICAL_LOW",
                severity = CompatibilityWarningSeverity.BLOCKING,
                title = "Critically low storage (${snapshot.availableStorageMb} MB free)",
                message = "Less than 500 MB free. Local MP4 recording should be disabled until space is freed; live streaming remains available.",
            )
        } else if (snapshot.availableStorageMb < 2048) {
            warnings += CompatibilityWarning(
                code = "STORAGE_LOW",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "Low storage for local recording (${snapshot.availableStorageMb} MB free)",
                message = "Less than 2 GB free. Use lower recording bitrates or clear old recordings before long sessions.",
            )
        }

        if (snapshot.thermalState == ThermalState.SEVERE || snapshot.thermalState == ThermalState.CRITICAL) {
            warnings += CompatibilityWarning(
                code = "THERMAL_ELEVATED",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "Device temperature elevated (${snapshot.thermalState.name})",
                message = "Automatically selecting PERFORMANCE profile to protect battery and prevent thermal shutdown.",
            )
        }

        // Determine automatic profile tier: PERFORMANCE, BALANCED, or HIGH QUALITY
        val isLimitedDevice =
            snapshot.isLowRamDevice ||
                snapshot.totalRamMb <= 4096 ||
                !snapshot.is64BitCpu ||
                snapshot.cpuCores <= 4 ||
                hardwareEncoderInstances <= 1 ||
                hwAvc == null ||
                snapshot.glEsMajorVersion < 3 ||
                snapshot.camera.hardwareLevel == CameraHardwareSupportLevel.LEGACY ||
                snapshot.thermalState == ThermalState.SEVERE ||
                snapshot.thermalState == ThermalState.CRITICAL ||
                maxSupportedResolution.pixelCount < VideoResolution.P1080.pixelCount

        val isHighCapabilityDevice =
            !isLimitedDevice &&
                snapshot.totalRamMb >= 8192 &&
                snapshot.availableRamMb >= 2500 &&
                snapshot.cpuCores >= 8 &&
                snapshot.is64BitCpu &&
                hardwareEncoderInstances >= 3 &&
                hardwareSupports60Fps &&
                (snapshot.camera.hardwareLevel == CameraHardwareSupportLevel.FULL ||
                    snapshot.camera.hardwareLevel == CameraHardwareSupportLevel.LEVEL_3) &&
                snapshot.thermalState == ThermalState.NOMINAL &&
                maxSupportedResolution == VideoResolution.P1080

        val profile = when {
            isLimitedDevice -> CompatibilityProfileTier.PERFORMANCE
            isHighCapabilityDevice -> CompatibilityProfileTier.HIGH_QUALITY
            else -> CompatibilityProfileTier.BALANCED
        }

        val targetResolution = when (profile) {
            CompatibilityProfileTier.PERFORMANCE ->
                if (supportedResolutions.contains(VideoResolution.P720) && !snapshot.isLowRamDevice && snapshot.thermalState != ThermalState.CRITICAL) {
                    VideoResolution.P720
                } else {
                    VideoResolution.P540
                }
            CompatibilityProfileTier.BALANCED ->
                if (supportedResolutions.contains(VideoResolution.P1080)) VideoResolution.P1080 else maxSupportedResolution
            CompatibilityProfileTier.HIGH_QUALITY -> maxSupportedResolution
        }

        val targetFps = when (profile) {
            CompatibilityProfileTier.PERFORMANCE -> 30
            CompatibilityProfileTier.BALANCED -> 30
            CompatibilityProfileTier.HIGH_QUALITY -> if (hardwareSupports60Fps) 60 else 30
        }

        val targetBitrateKbps = when {
            targetResolution == VideoResolution.P540 -> 1800
            targetResolution == VideoResolution.P720 && targetFps == 30 -> 2800
            targetResolution == VideoResolution.P720 && targetFps == 60 -> 4200
            targetResolution == VideoResolution.P1080 && targetFps == 30 -> 4500
            else -> 6000
        }

        // Never assume every phone supports the same number of encoders
        val maxPracticalOutputs = when (profile) {
            CompatibilityProfileTier.PERFORMANCE -> minOf(1, hardwareEncoderInstances.coerceAtLeast(1))
            CompatibilityProfileTier.BALANCED -> minOf(2, hardwareEncoderInstances.coerceAtLeast(1))
            CompatibilityProfileTier.HIGH_QUALITY -> minOf(4, hardwareEncoderInstances.coerceAtLeast(1))
        }

        val supportsDualOrientation =
            hardwareEncoderInstances >= 2 &&
                profile != CompatibilityProfileTier.PERFORMANCE &&
                snapshot.thermalState != ThermalState.SEVERE &&
                snapshot.thermalState != ThermalState.CRITICAL

        if (hardwareEncoderInstances <= 1) {
            warnings += CompatibilityWarning(
                code = "SINGLE_ENCODER_LIMIT",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "Single hardware encoder detected (1 active pipeline)",
                message = "Simultaneous dual-orientation (16:9 + 9:16) is disabled on this phone. Matching outputs can still share 1 hardware encoder.",
            )
        }

        val summaryReason = when (profile) {
            CompatibilityProfileTier.PERFORMANCE ->
                "PERFORMANCE selected to protect stability on constrained RAM, single-encoder, legacy camera, or warm thermal conditions."
            CompatibilityProfileTier.BALANCED ->
                "BALANCED selected as the recommended default: crisp ${targetResolution.label} at ${targetFps} FPS with steady thermals and up to $maxPracticalOutputs hardware pipeline(s)."
            CompatibilityProfileTier.HIGH_QUALITY ->
                "HIGH QUALITY unlocked: ample RAM, ${snapshot.cpuCores}-core 64-bit CPU, $hardwareEncoderInstances hardware encoders, and 60 FPS camera support."
        }

        return UniversalCompatibilityRecommendation(
            recommendedProfile = profile,
            resolution = targetResolution,
            fps = targetFps,
            bitrateKbps = targetBitrateKbps,
            recommendedEncoderMime = primaryEncoder?.mimeType ?: "video/avc",
            recommendedEncoderName = primaryEncoder?.codecName ?: "Hardware H.264 (Fallback Safe)",
            maxPracticalOutputs = maxPracticalOutputs,
            supportsDualOrientation = supportsDualOrientation,
            warnings = warnings,
            supportedResolutions = supportedResolutions,
            summaryReason = summaryReason,
        )
    }

    /**
     * Enforces strict hardware ceilings: NEVER forces unsupported resolutions,
     * unsupported 60 FPS, or encoder counts above device capabilities.
     */
    fun clampRequestedSettings(
        snapshot: AndroidDeviceCapabilitySnapshot,
        requested: RequestedStreamSettings,
    ): ClampedStreamSettingsResult {
        val base = evaluate(snapshot)
        val warnings = mutableListOf<CompatibilityWarning>()
        var wasClamped = false

        val maxAllowedRes = base.supportedResolutions.last()
        val finalRes = if (requested.resolution.pixelCount > maxAllowedRes.pixelCount) {
            wasClamped = true
            warnings += CompatibilityWarning(
                code = "UNSUPPORTED_RESOLUTION_CLAMPED",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "${requested.resolution.label} is not supported on this device",
                message = "Clamped video output from ${requested.resolution.label} to ${maxAllowedRes.label} to match camera and hardware encoder limits.",
            )
            maxAllowedRes
        } else {
            requested.resolution
        }

        val hwAvc = snapshot.videoEncoders.firstOrNull {
            it.isHardwareAccelerated && it.mimeType.equals("video/avc", ignoreCase = true)
        }
        val hwHevc = snapshot.videoEncoders.firstOrNull {
            it.isHardwareAccelerated && it.mimeType.equals("video/hevc", ignoreCase = true)
        }
        val can60Fps =
            snapshot.camera.supports60FpsVideo &&
                (hwAvc?.maxFpsAtMaxRes ?: 30) >= 60 &&
                snapshot.camera.hardwareLevel != CameraHardwareSupportLevel.LEGACY

        val finalFps = if (requested.fps > 30 && !can60Fps) {
            wasClamped = true
            warnings += CompatibilityWarning(
                code = "UNSUPPORTED_FPS_CLAMPED",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "${requested.fps} FPS is not supported by camera or encoder",
                message = "Clamped frame rate from ${requested.fps} FPS to 30 FPS to avoid dropped frames.",
            )
            30
        } else {
            requested.fps.coerceIn(24, 60)
        }

        val encoderMime = if (requested.preferHevc && hwHevc != null) {
            "video/hevc"
        } else {
            if (requested.preferHevc && hwHevc == null) {
                wasClamped = true
                warnings += CompatibilityWarning(
                    code = "HEVC_UNSUPPORTED_FALLBACK_AVC",
                    severity = CompatibilityWarningSeverity.INFO,
                    title = "Hardware HEVC unavailable — using H.264",
                    message = "This phone does not report a hardware HEVC encoder. Switched to hardware H.264 (AVC).",
                )
            }
            "video/avc"
        }

        val allowedOutputs = requested.requestedSimultaneousOutputs.coerceIn(1, base.maxPracticalOutputs)
        if (requested.requestedSimultaneousOutputs > base.maxPracticalOutputs) {
            wasClamped = true
            warnings += CompatibilityWarning(
                code = "ENCODER_OUTPUT_CAP_ENFORCED",
                severity = CompatibilityWarningSeverity.BLOCKING,
                title = "Requested ${requested.requestedSimultaneousOutputs} outputs exceeds safe limit (${base.maxPracticalOutputs})",
                message = "Capped independent encoder outputs to ${base.maxPracticalOutputs} based on detected hardware MediaCodec instances.",
            )
        }

        val dualAllowed = if (requested.requireDualOrientation && !base.supportsDualOrientation) {
            wasClamped = true
            warnings += CompatibilityWarning(
                code = "DUAL_ORIENTATION_UNSUPPORTED",
                severity = CompatibilityWarningSeverity.WARNING,
                title = "Simultaneous 16:9 + 9:16 is not supported on this device",
                message = "Requires at least 2 hardware video encoders and nominal thermals. Using single orientation.",
            )
            false
        } else {
            requested.requireDualOrientation
        }

        val safeMaxBitrate = when {
            finalRes == VideoResolution.P540 -> 2500
            finalRes == VideoResolution.P720 && finalFps <= 30 -> 4000
            finalRes == VideoResolution.P720 -> 5000
            finalFps <= 30 -> 6000
            else -> 9000
        }
        val finalBitrate = requested.bitrateKbps.coerceIn(1200, safeMaxBitrate)
        if (finalBitrate != requested.bitrateKbps) {
            wasClamped = true
            warnings += CompatibilityWarning(
                code = "BITRATE_CLAMPED_FOR_RESOLUTION",
                severity = CompatibilityWarningSeverity.INFO,
                title = "Bitrate adjusted to $finalBitrate kbps",
                message = "Adjusted bitrate to fit ${finalRes.label} at ${finalFps} FPS cleanly without encoder stalls.",
            )
        }

        return ClampedStreamSettingsResult(
            resolution = finalRes,
            fps = finalFps,
            bitrateKbps = finalBitrate,
            encoderMime = encoderMime,
            allowedOutputs = allowedOutputs,
            dualOrientationAllowed = dualAllowed,
            wasClamped = wasClamped,
            warnings = warnings,
        )
    }
}
