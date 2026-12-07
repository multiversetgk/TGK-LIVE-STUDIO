package com.tgk.studio.domain.audio

import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
enum class AudioDeviceCategory {
    INTERNAL_MIC,
    USB_C_MIC,
    USB_AUDIO_INTERFACE,
    WIRED_HEADSET_MIC,
    BLUETOOTH_MIC,
    INTERNAL_DEVICE_AUDIO,
    UNKNOWN,
}

@Serializable
enum class AudioRoutingMode {
    STANDARD_STUDIO,
    USB_DIRECT_LOW_LATENCY,
    BLUETOOTH_SCO_VOICE,
    GAME_AND_MIC_MIX,
}

@Serializable
enum class AudioFocusStatus {
    GAINED,
    DUCKED,
    LOST_TRANSIENT,
    LOST,
    NOT_REQUESTED,
}

@Serializable
enum class BuiltInAudioPreset {
    VOICE_CLARITY,
    GAMING,
    MUSIC,
}

@Serializable
data class AudioInputDeviceInfo(
    val deviceId: String,
    val androidDeviceId: Int?,
    val displayName: String,
    val category: AudioDeviceCategory,
    val supportedSampleRates: List<Int>,
    val channelCounts: List<Int>,
    val isConnected: Boolean,
    val isSupported: Boolean,
    val limitationNote: String? = null,
)

@Serializable
data class FiveBandEqSettings(
    val band80HzDb: Float = 0f,
    val band250HzDb: Float = 0f,
    val band1kHzDb: Float = 0f,
    val band4kHzDb: Float = 0f,
    val band12kHzDb: Float = 0f,
) {
    fun clamped(): FiveBandEqSettings = copy(
        band80HzDb = band80HzDb.coerceIn(-12f, 12f),
        band250HzDb = band250HzDb.coerceIn(-12f, 12f),
        band1kHzDb = band1kHzDb.coerceIn(-12f, 12f),
        band4kHzDb = band4kHzDb.coerceIn(-12f, 12f),
        band12kHzDb = band12kHzDb.coerceIn(-12f, 12f),
    )
}

@Serializable
data class AudioBusDspConfig(
    val noiseSuppressionEnabled: Boolean = true,
    val noiseGateEnabled: Boolean = false,
    val noiseGateThresholdDb: Float = -42f,
    val compressorEnabled: Boolean = false,
    val compressorThresholdDb: Float = -18f,
    val compressorRatio: Float = 3.0f,
    val eqEnabled: Boolean = false,
    val eq: FiveBandEqSettings = FiveBandEqSettings(),
    val limiterEnabled: Boolean = true,
    val limiterCeilingDb: Float = -1.0f,
)

@Serializable
data class AudioBusState(
    val busId: String,
    val label: String,
    val volumePercent: Int = 100, // 0..150%
    val isMuted: Boolean = false,
    val isSolo: Boolean = false,
    val isMonitoring: Boolean = false,
    val delayMs: Int = 0, // 0..500ms
    val dsp: AudioBusDspConfig = AudioBusDspConfig(),
    val rmsDbfs: Float = -96f,
    val peakDbfs: Float = -96f,
    val isClipping: Boolean = false,
    val isAvailable: Boolean = true,
    val unavailableReason: String? = null,
) {
    val gainLinear: Float
        get() = if (isMuted) 0f else (volumePercent.coerceIn(0, 150) / 100f)
}

@Serializable
data class AudioPresetSnapshot(
    val presetId: String,
    val name: String,
    val builtInOrigin: BuiltInAudioPreset? = null,
    val inputBuses: List<AudioBusState>,
    val masterBus: AudioBusState,
    val avSyncOffsetMs: Int = 0,
)

@Serializable
data class AudioProfile(
    val profileId: String,
    val name: String,
    val preferredMicDeviceId: String? = null,
    val routingMode: AudioRoutingMode = AudioRoutingMode.STANDARD_STUDIO,
    val activePresetName: String = "Voice Clarity",
    val inputBuses: List<AudioBusState> = AudioStudioState.defaultInputBuses(),
    val masterBus: AudioBusState = AudioStudioState.defaultMasterBus(),
    val avSyncOffsetMs: Int = 0,
)

@Serializable
data class AudioClippingWarning(
    val busId: String,
    val busLabel: String,
    val peakDbfs: Float,
    val detectedAtEpochMs: Long,
    val message: String,
)

@Serializable
data class PersistedAudioPreferences(
    val preferredMicDeviceId: String? = null,
    val preferredMicCategory: AudioDeviceCategory? = null,
    val activeProfileId: String = AudioStudioState.PROFILE_STREAMING,
    val routingMode: AudioRoutingMode = AudioRoutingMode.STANDARD_STUDIO,
    val avSyncOffsetMs: Int = 0,
    val savedPresets: List<AudioPresetSnapshot> = emptyList(),
)

@Serializable
data class DeviceAudioCompatibilityReport(
    val androidApiLevel: Int = 0,
    val hasRecordAudioPermission: Boolean = false,
    val hasBluetoothConnectPermission: Boolean = false,
    val internalAudioPlaybackSupported: Boolean = false,
    val internalAudioNote: String = "Requires Android 10 (API 29+) and active MediaProjection consent.",
    val hardwareNoiseSuppressorAvailable: Boolean = false,
    val usbAudioSupported: Boolean = false,
    val bluetoothScoAvailable: Boolean = false,
    val bluetoothLeAudioSupported: Boolean = false,
    val bluetoothLimitationNote: String = "Bluetooth SCO microphones run at 8–16 kHz mono and disable high-fidelity stereo A2DP playback while active.",
    val activeOutputDeviceName: String = "Built-in Speaker",
    val isHeadphoneMonitoringSafe: Boolean = false,
    val feedbackLoopRiskNote: String = "Monitoring is blocked on built-in speakers to prevent acoustic feedback loops. Connect wired or USB headphones.",
    val warnings: List<String> = emptyList(),
)

data class AudioStudioState(
    val inputDevices: List<AudioInputDeviceInfo> = emptyList(),
    val selectedMicDeviceId: String? = null,
    val preferredMicDeviceId: String? = null,
    val routingMode: AudioRoutingMode = AudioRoutingMode.STANDARD_STUDIO,
    val inputBuses: List<AudioBusState> = defaultInputBuses(),
    val masterBus: AudioBusState = defaultMasterBus(),
    val avSyncOffsetMs: Int = 0, // -250..+250ms
    val monitoringEnabled: Boolean = false,
    val monitoringBlockedReason: String? = null,
    val audioFocusStatus: AudioFocusStatus = AudioFocusStatus.NOT_REQUESTED,
    val compatibility: DeviceAudioCompatibilityReport = DeviceAudioCompatibilityReport(),
    val profiles: List<AudioProfile> = defaultProfiles(),
    val activeProfileId: String = PROFILE_STREAMING,
    val activeBuiltInPreset: BuiltInAudioPreset? = BuiltInAudioPreset.VOICE_CLARITY,
    val savedPresets: List<AudioPresetSnapshot> = emptyList(),
    val clippingWarning: AudioClippingWarning? = null,
    val lastSystemNotice: String? = null,
) {
    companion object {
        const val BUS_MICROPHONE = "bus_mic"
        const val BUS_INTERNAL_AUDIO = "bus_internal_game"
        const val BUS_EXTERNAL_AUDIO = "bus_external_audio"
        const val BUS_MEDIA_PLAYBACK = "bus_media_playback"
        const val BUS_MASTER = "bus_master"

        const val PROFILE_STREAMING = "profile_streaming"
        const val PROFILE_GAMING = "profile_gaming"
        const val PROFILE_MUSIC = "profile_music"

        const val CLIPPING_THRESHOLD_DBFS = -0.5f

        fun defaultInputBuses(): List<AudioBusState> = listOf(
            AudioBusState(
                busId = BUS_MICROPHONE,
                label = "Microphone",
                volumePercent = 100,
                dsp = AudioBusDspConfig(
                    noiseSuppressionEnabled = true,
                    noiseGateEnabled = true,
                    noiseGateThresholdDb = -42f,
                    compressorEnabled = true,
                    compressorThresholdDb = -18f,
                    compressorRatio = 3.0f,
                    eqEnabled = true,
                    eq = FiveBandEqSettings(band80HzDb = -3f, band250HzDb = -1.5f, band1kHzDb = 0.5f, band4kHzDb = 2.5f, band12kHzDb = 1.5f),
                ),
            ),
            AudioBusState(
                busId = BUS_INTERNAL_AUDIO,
                label = "Internal Gameplay Audio",
                volumePercent = 82,
                isAvailable = false,
                unavailableReason = "Requires Android 10+ (API 29) and active MediaProjection consent.",
                dsp = AudioBusDspConfig(
                    noiseSuppressionEnabled = false,
                    noiseGateEnabled = false,
                    compressorEnabled = false,
                    limiterEnabled = true,
                    limiterCeilingDb = -2.0f,
                ),
            ),
            AudioBusState(
                busId = BUS_EXTERNAL_AUDIO,
                label = "External Audio (USB / Line)",
                volumePercent = 90,
                isAvailable = false,
                unavailableReason = "Connect a class-compliant USB-C audio interface or external input.",
                dsp = AudioBusDspConfig(
                    noiseSuppressionEnabled = false,
                    noiseGateEnabled = false,
                    compressorEnabled = true,
                    compressorThresholdDb = -16f,
                    compressorRatio = 2.0f,
                    limiterEnabled = true,
                    limiterCeilingDb = -1.5f,
                ),
            ),
            AudioBusState(
                busId = BUS_MEDIA_PLAYBACK,
                label = "Media Playback (BGM / Clips)",
                volumePercent = 70,
                isAvailable = true,
                dsp = AudioBusDspConfig(
                    noiseSuppressionEnabled = false,
                    noiseGateEnabled = false,
                    compressorEnabled = false,
                    limiterEnabled = true,
                    limiterCeilingDb = -2.0f,
                ),
            ),
        )

        fun defaultMasterBus(): AudioBusState = AudioBusState(
            busId = BUS_MASTER,
            label = "Master Program Bus",
            volumePercent = 100,
            dsp = AudioBusDspConfig(
                noiseSuppressionEnabled = false,
                noiseGateEnabled = false,
                compressorEnabled = true,
                compressorThresholdDb = -10f,
                compressorRatio = 2.0f,
                limiterEnabled = true,
                limiterCeilingDb = -1.0f,
            ),
        )

        fun defaultProfiles(): List<AudioProfile> = listOf(
            AudioProfile(
                profileId = PROFILE_STREAMING,
                name = "Live Broadcast",
                activePresetName = "Voice Clarity",
                inputBuses = buildPresetBuses(BuiltInAudioPreset.VOICE_CLARITY),
                masterBus = defaultMasterBus(),
            ),
            AudioProfile(
                profileId = PROFILE_GAMING,
                name = "Gaming Screencast",
                routingMode = AudioRoutingMode.GAME_AND_MIC_MIX,
                activePresetName = "Gaming",
                inputBuses = buildPresetBuses(BuiltInAudioPreset.GAMING),
                masterBus = defaultMasterBus(),
            ),
            AudioProfile(
                profileId = PROFILE_MUSIC,
                name = "Studio Music",
                routingMode = AudioRoutingMode.USB_DIRECT_LOW_LATENCY,
                activePresetName = "Music",
                inputBuses = buildPresetBuses(BuiltInAudioPreset.MUSIC),
                masterBus = defaultMasterBus().copy(
                    dsp = defaultMasterBus().dsp.copy(
                        compressorRatio = 1.6f,
                        compressorThresholdDb = -12f,
                        limiterCeilingDb = -0.8f,
                    ),
                ),
            ),
        )

        fun buildPresetBuses(preset: BuiltInAudioPreset, currentBuses: List<AudioBusState> = defaultInputBuses()): List<AudioBusState> {
            return currentBuses.map { bus ->
                when (preset) {
                    BuiltInAudioPreset.VOICE_CLARITY -> when (bus.busId) {
                        BUS_MICROPHONE -> bus.copy(
                            volumePercent = 105,
                            dsp = bus.dsp.copy(
                                noiseSuppressionEnabled = true,
                                noiseGateEnabled = true,
                                noiseGateThresholdDb = -40f,
                                compressorEnabled = true,
                                compressorThresholdDb = -18f,
                                compressorRatio = 3.5f,
                                eqEnabled = true,
                                eq = FiveBandEqSettings(band80HzDb = -4.0f, band250HzDb = -2.0f, band1kHzDb = 0.5f, band4kHzDb = 3.5f, band12kHzDb = 2.0f),
                                limiterEnabled = true,
                                limiterCeilingDb = -1.0f,
                            ),
                        )
                        BUS_INTERNAL_AUDIO -> bus.copy(volumePercent = 55)
                        BUS_MEDIA_PLAYBACK -> bus.copy(volumePercent = 45)
                        else -> bus
                    }

                    BuiltInAudioPreset.GAMING -> when (bus.busId) {
                        BUS_MICROPHONE -> bus.copy(
                            volumePercent = 100,
                            dsp = bus.dsp.copy(
                                noiseSuppressionEnabled = true,
                                noiseGateEnabled = true,
                                noiseGateThresholdDb = -42f,
                                compressorEnabled = true,
                                compressorThresholdDb = -16f,
                                compressorRatio = 3.0f,
                                eqEnabled = true,
                                eq = FiveBandEqSettings(band80HzDb = -2.5f, band250HzDb = -1.0f, band1kHzDb = 1.0f, band4kHzDb = 2.5f, band12kHzDb = 1.0f),
                                limiterEnabled = true,
                                limiterCeilingDb = -1.0f,
                            ),
                        )
                        BUS_INTERNAL_AUDIO -> bus.copy(
                            volumePercent = 82,
                            dsp = bus.dsp.copy(
                                compressorEnabled = true,
                                compressorThresholdDb = -14f,
                                compressorRatio = 2.2f,
                                limiterEnabled = true,
                                limiterCeilingDb = -1.5f,
                            ),
                        )
                        BUS_MEDIA_PLAYBACK -> bus.copy(volumePercent = 60)
                        else -> bus
                    }

                    BuiltInAudioPreset.MUSIC -> when (bus.busId) {
                        BUS_MICROPHONE -> bus.copy(
                            volumePercent = 95,
                            dsp = bus.dsp.copy(
                                noiseSuppressionEnabled = false,
                                noiseGateEnabled = false,
                                compressorEnabled = true,
                                compressorThresholdDb = -14f,
                                compressorRatio = 1.8f,
                                eqEnabled = true,
                                eq = FiveBandEqSettings(band80HzDb = 1.5f, band250HzDb = 0.5f, band1kHzDb = 0.0f, band4kHzDb = 1.0f, band12kHzDb = 2.5f),
                                limiterEnabled = true,
                                limiterCeilingDb = -0.8f,
                            ),
                        )
                        BUS_EXTERNAL_AUDIO -> bus.copy(
                            volumePercent = 100,
                            dsp = bus.dsp.copy(
                                noiseSuppressionEnabled = false,
                                noiseGateEnabled = false,
                                compressorEnabled = true,
                                compressorThresholdDb = -12f,
                                compressorRatio = 1.6f,
                                eqEnabled = true,
                                eq = FiveBandEqSettings(band80HzDb = 1.0f, band250HzDb = 0.0f, band1kHzDb = 0.0f, band4kHzDb = 0.5f, band12kHzDb = 1.5f),
                            ),
                        )
                        BUS_MEDIA_PLAYBACK -> bus.copy(volumePercent = 92)
                        else -> bus
                    }
                }
            }
        }
    }
}

/**
 * Pure domain contract for TGK STUDIO's Professional Audio Console.
 * Manages 4 independent input channels (Microphone, Internal Gameplay, External Audio,
 * Media Playback) feeding a Master output bus with real DSP processing, solo/mute,
 * per-channel monitoring, presets, profiles, automatic clipping warnings, and persisted preferences.
 */
interface AudioMixerEngine {
    val state: StateFlow<AudioStudioState>

    fun refreshDevicesAndCompatibility()
    fun selectMicrophone(deviceId: String): TgkResult<Unit>
    fun setRoutingMode(mode: AudioRoutingMode): TgkResult<Unit>
    fun setBusVolume(busId: String, volumePercent: Int)
    fun setBusMuted(busId: String, muted: Boolean)
    fun setBusSolo(busId: String, solo: Boolean)
    fun setBusMonitoring(busId: String, enabled: Boolean): TgkResult<Unit>
    fun setBusDelayMs(busId: String, delayMs: Int)
    fun setAvSyncOffsetMs(offsetMs: Int)
    fun updateBusDsp(busId: String, transform: (AudioBusDspConfig) -> AudioBusDspConfig)
    fun applyBuiltInPreset(preset: BuiltInAudioPreset)
    fun saveCustomPreset(name: String): TgkResult<AudioPresetSnapshot>
    fun loadSavedPreset(presetId: String): TgkResult<Unit>
    fun switchAudioProfile(profileId: String): TgkResult<Unit>
    fun createAudioProfile(name: String): TgkResult<AudioProfile>
    fun dismissClippingWarning()
    fun autoTrimClippingBus(busId: String)
    fun setMonitoringEnabled(enabled: Boolean): TgkResult<Unit>
    fun requestAudioFocus(): TgkResult<Unit>
    fun abandonAudioFocus()
    fun onPermissionsUpdated()
    fun release()
}
