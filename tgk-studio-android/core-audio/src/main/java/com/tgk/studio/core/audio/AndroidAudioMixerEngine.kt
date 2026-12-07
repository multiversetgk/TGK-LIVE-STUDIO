package com.tgk.studio.core.audio

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.audio.AudioBusDspConfig
import com.tgk.studio.domain.audio.AudioBusState
import com.tgk.studio.domain.audio.AudioClippingWarning
import com.tgk.studio.domain.audio.AudioDeviceCategory
import com.tgk.studio.domain.audio.AudioFocusStatus
import com.tgk.studio.domain.audio.AudioInputDeviceInfo
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.domain.audio.AudioPresetSnapshot
import com.tgk.studio.domain.audio.AudioProfile
import com.tgk.studio.domain.audio.AudioRoutingMode
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.audio.BuiltInAudioPreset
import com.tgk.studio.domain.audio.DeviceAudioCompatibilityReport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class MicFailoverResolution(
    val activeDeviceId: String?,
    val didFallbackOnDisconnect: Boolean,
    val didRestorePreferred: Boolean,
)

/**
 * Pure Kotlin helper for microphone disconnection failover, preferred device restoration,
 * and 4-channel solo-in-place channel activation masks.
 */
object AudioDeviceFailoverPolicy {
    fun resolveActiveMicrophone(
        connectedDevices: List<AudioInputDeviceInfo>,
        currentSelectedId: String?,
        preferredDeviceId: String?,
    ): MicFailoverResolution {
        val eligible = connectedDevices.filter {
            it.isConnected && it.isSupported && it.category != AudioDeviceCategory.INTERNAL_DEVICE_AUDIO
        }
        val preferred = preferredDeviceId?.let { pref -> eligible.firstOrNull { it.deviceId == pref } }
        if (preferred != null) {
            return MicFailoverResolution(
                activeDeviceId = preferred.deviceId,
                didFallbackOnDisconnect = false,
                didRestorePreferred = currentSelectedId != null && currentSelectedId != preferred.deviceId,
            )
        }
        val currentStillConnected = currentSelectedId?.let { cur -> eligible.firstOrNull { it.deviceId == cur } }
        if (currentStillConnected != null) {
            return MicFailoverResolution(
                activeDeviceId = currentStillConnected.deviceId,
                didFallbackOnDisconnect = false,
                didRestorePreferred = false,
            )
        }
        val fallback = eligible.firstOrNull()?.deviceId
        return MicFailoverResolution(
            activeDeviceId = fallback,
            didFallbackOnDisconnect = currentSelectedId != null && currentSelectedId != fallback,
            didRestorePreferred = false,
        )
    }

    fun computeChannelActiveMask(buses: List<AudioBusState>): Map<String, Boolean> {
        val anySolo = buses.any { it.isSolo }
        return buses.associate { bus ->
            bus.busId to (!bus.isMuted && (!anySolo || bus.isSolo))
        }
    }
}

/**
 * Native Android Professional Audio Console Engine (`AudioMixerEngine`).
 *
 * - 4 independent input channels: Microphone, Internal Gameplay Audio, External Audio (USB/Line),
 *   and Media Playback (BGM/Clips) routed into a Master Program Bus.
 * - Independent per-channel real-time 16-bit PCM DSP (Delay, Noise Gate, 5-Band EQ, Compressor,
 *   Limiter) + hardware NoiseSuppressor + automatic pre-limiter clipping detection.
 * - Preserves user audio preferences (preferred mic, active profile, routing mode, A/V sync)
 *   in SharedPreferences and handles USB/headset hot-plug disconnect failover & auto-restore.
 * - Respects Android routing, Bluetooth SCO, and API 29+ AudioPlaybackCapture policies honestly.
 */
@Singleton
class AndroidAudioMixerEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : AudioMixerEngine {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val micDspProcessor = AudioBusDspProcessor()
    private val internalDspProcessor = AudioBusDspProcessor()
    private val externalDspProcessor = AudioBusDspProcessor()
    private val mediaDspProcessor = AudioBusDspProcessor()
    private val masterDspProcessor = AudioBusDspProcessor()

    private val _state = MutableStateFlow(loadInitialStateFromPrefs())
    override val state: StateFlow<AudioStudioState> = _state.asStateFlow()

    private var activeFocusRequest: AudioFocusRequest? = null
    private var attachedNoiseSuppressor: NoiseSuppressor? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val mapped = when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> AudioFocusStatus.GAINED
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> AudioFocusStatus.DUCKED
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> AudioFocusStatus.LOST_TRANSIENT
            AudioManager.AUDIOFOCUS_LOSS -> AudioFocusStatus.LOST
            else -> AudioFocusStatus.NOT_REQUESTED
        }
        _state.update { current ->
            current.copy(
                audioFocusStatus = mapped,
                lastSystemNotice = when (mapped) {
                    AudioFocusStatus.DUCKED -> "Audio focus ducked by another Android app."
                    AudioFocusStatus.LOST_TRANSIENT -> "Audio focus temporarily interrupted (incoming call or system alert)."
                    AudioFocusStatus.LOST -> "Audio focus lost to another media app."
                    else -> current.lastSystemNotice
                },
            )
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevicesAndCompatibility()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevicesAndCompatibility()
        }
    }

    init {
        audioManager?.registerAudioDeviceCallback(deviceCallback, mainHandler)
        refreshDevicesAndCompatibility()
    }

    /**
     * Mixes all 4 independent PCM input channels (Microphone, Internal Gameplay, External Audio,
     * Media Playback) with per-channel DSP, Solo-in-Place, Mute, Master Limiter, and Automatic
     * Clipping Warning detection.
     */
    fun processAndMixMasterFrame(
        micPcm: ShortArray?,
        internalAudioPcm: ShortArray?,
        externalAudioPcm: ShortArray? = null,
        mediaPlaybackPcm: ShortArray? = null,
    ): ShortArray {
        val snap = _state.value
        val activeMask = AudioDeviceFailoverPolicy.computeChannelActiveMask(snap.inputBuses)
        val frameLength = listOfNotNull(micPcm, internalAudioPcm, externalAudioPcm, mediaPlaybackPcm)
            .maxOfOrNull { it.size } ?: 0
        if (frameLength == 0) return ShortArray(0)

        fun runBus(busId: String, pcm: ShortArray?, processor: AudioBusDspProcessor): ProcessedAudioFrame {
            val bus = snap.inputBuses.firstOrNull { it.busId == busId }
            val active = pcm != null && bus != null && bus.isAvailable && (activeMask[busId] == true)
            return if (active && bus != null) {
                processor.processBlock(
                    input = pcm!!,
                    gainLinear = bus.gainLinear,
                    delayMs = bus.delayMs,
                    config = bus.dsp,
                )
            } else {
                ProcessedAudioFrame(ShortArray(frameLength), -96f, -96f, -96f, false)
            }
        }

        val micProcessed = runBus(AudioStudioState.BUS_MICROPHONE, micPcm, micDspProcessor)
        val internalProcessed = runBus(AudioStudioState.BUS_INTERNAL_AUDIO, internalAudioPcm, internalDspProcessor)
        val externalProcessed = runBus(AudioStudioState.BUS_EXTERNAL_AUDIO, externalAudioPcm, externalDspProcessor)
        val mediaProcessed = runBus(AudioStudioState.BUS_MEDIA_PLAYBACK, mediaPlaybackPcm, mediaDspProcessor)

        val summed = AudioPcmMixer.mix(
            listOf(
                MixerInputChannel(micProcessed.samples, gainDb = 0f, isMuted = false),
                MixerInputChannel(internalProcessed.samples, gainDb = 0f, isMuted = false),
                MixerInputChannel(externalProcessed.samples, gainDb = 0f, isMuted = false),
                MixerInputChannel(mediaProcessed.samples, gainDb = 0f, isMuted = false),
            ),
        )

        val masterBus = snap.masterBus
        val masterProcessed = masterDspProcessor.processBlock(
            input = summed,
            gainLinear = masterBus.gainLinear,
            delayMs = masterBus.delayMs,
            config = masterBus.dsp,
        )

        val processedById = mapOf(
            AudioStudioState.BUS_MICROPHONE to micProcessed,
            AudioStudioState.BUS_INTERNAL_AUDIO to internalProcessed,
            AudioStudioState.BUS_EXTERNAL_AUDIO to externalProcessed,
            AudioStudioState.BUS_MEDIA_PLAYBACK to mediaProcessed,
        )

        val clippingSource: Pair<AudioBusState, ProcessedAudioFrame>? = when {
            masterProcessed.isClipping -> masterBus to masterProcessed
            else -> snap.inputBuses.firstNotNullOfOrNull { bus ->
                val frame = processedById[bus.busId]
                if (frame != null && frame.isClipping) bus to frame else null
            }
        }

        _state.update { current ->
            current.copy(
                inputBuses = current.inputBuses.map { bus ->
                    val frame = processedById[bus.busId]
                    if (frame != null) {
                        bus.copy(
                            rmsDbfs = frame.rmsDbfs,
                            peakDbfs = frame.peakDbfs,
                            isClipping = frame.isClipping,
                        )
                    } else {
                        bus
                    }
                },
                masterBus = current.masterBus.copy(
                    rmsDbfs = masterProcessed.rmsDbfs,
                    peakDbfs = masterProcessed.peakDbfs,
                    isClipping = masterProcessed.isClipping,
                ),
                clippingWarning = clippingSource?.let { (bus, frame) ->
                    AudioClippingWarning(
                        busId = bus.busId,
                        busLabel = bus.label,
                        peakDbfs = frame.preLimiterPeakDbfs,
                        detectedAtEpochMs = System.currentTimeMillis(),
                        message = "Clipping detected on ${bus.label} (${"%.1f".format(frame.preLimiterPeakDbfs)} dBFS). Reduce fader gain or tap Auto-Trim.",
                    )
                } ?: current.clippingWarning,
            )
        }

        return masterProcessed.samples
    }

    fun bindHardwareNoiseSuppressor(audioSessionId: Int, enabled: Boolean) {
        releaseHardwareNoiseSuppressor()
        if (!enabled || !NoiseSuppressor.isAvailable()) return
        runCatching {
            NoiseSuppressor.create(audioSessionId)?.apply {
                this.enabled = true
                attachedNoiseSuppressor = this
            }
        }
    }

    private fun releaseHardwareNoiseSuppressor() {
        runCatching { attachedNoiseSuppressor?.release() }
        attachedNoiseSuppressor = null
    }

    override fun refreshDevicesAndCompatibility() {
        val hasMicPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        val hasBtPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val rawInputs = audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS).orEmpty()
        val rawOutputs = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()

        val mappedInputs = mutableListOf<AudioInputDeviceInfo>()
        for (dev in rawInputs) {
            val category = classifyInputDevice(dev)
            if (category == AudioDeviceCategory.UNKNOWN) continue
            val isBluetooth = category == AudioDeviceCategory.BLUETOOTH_MIC
            val limitation = when (category) {
                AudioDeviceCategory.BLUETOOTH_MIC -> if (!hasBtPerm) {
                    "Grant BLUETOOTH_CONNECT permission to route Bluetooth microphones."
                } else {
                    "Bluetooth SCO mic is limited to 8–16 kHz mono and pauses stereo A2DP playback."
                }
                AudioDeviceCategory.USB_AUDIO_INTERFACE -> "External class-compliant USB audio interface connected."
                else -> null
            }

            mappedInputs += AudioInputDeviceInfo(
                deviceId = "android-in-${dev.id}",
                androidDeviceId = dev.id,
                displayName = formatDeviceName(dev, category),
                category = category,
                supportedSampleRates = dev.sampleRates.toList().ifEmpty { listOf(48_000) },
                channelCounts = dev.channelCounts.toList().ifEmpty { listOf(1, 2) },
                isConnected = true,
                isSupported = !isBluetooth || hasBtPerm,
                limitationNote = limitation,
            )
        }

        val hasExternalUsbInterface = mappedInputs.any {
            it.category == AudioDeviceCategory.USB_AUDIO_INTERFACE && it.isConnected
        }

        val internalSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        mappedInputs += AudioInputDeviceInfo(
            deviceId = "android-internal-playback",
            androidDeviceId = null,
            displayName = "Internal Device / Game Audio",
            category = AudioDeviceCategory.INTERNAL_DEVICE_AUDIO,
            supportedSampleRates = listOf(48_000),
            channelCounts = listOf(2),
            isConnected = internalSupported,
            isSupported = internalSupported && hasMicPerm,
            limitationNote = if (internalSupported) {
                "Captures apps allowing AudioPlaybackCapture during active MediaProjection."
            } else {
                "Unsupported on Android API ${Build.VERSION.SDK_INT} (requires Android 10 / API 29+)."
            },
        )

        val hasWiredHeadphones = rawOutputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }
        val hasUsbHeadsetOut = rawOutputs.any {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        val isBtScoSelected = _state.value.routingMode == AudioRoutingMode.BLUETOOTH_SCO_VOICE
        val (monitoringSafe, feedbackReason) = AudioFeedbackLoopGuard.evaluateMonitoringSafety(
            hasWiredHeadphones = hasWiredHeadphones,
            hasUsbHeadsetOutput = hasUsbHeadsetOut,
            isBluetoothScoActive = isBtScoSelected,
        )

        val activeOutputName = when {
            hasUsbHeadsetOut -> "USB-C Audio Output"
            hasWiredHeadphones -> "Wired Headphones / Headset"
            rawOutputs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP } -> "Bluetooth A2DP Output"
            else -> "Built-in Device Speaker"
        }

        val warnings = mutableListOf<String>()
        if (!hasMicPerm) warnings += "Microphone permission (RECORD_AUDIO) is not granted."
        if (!hasBtPerm) warnings += "Bluetooth permission (BLUETOOTH_CONNECT) is required for Bluetooth mic enumeration."
        if (!internalSupported) warnings += "Internal game audio capture is unavailable below Android 10."
        if (!NoiseSuppressor.isAvailable()) warnings += "Hardware Acoustic NoiseSuppressor is not exposed; software noise gate remains active."
        if (!monitoringSafe && feedbackReason != null) warnings += feedbackReason

        val compat = DeviceAudioCompatibilityReport(
            androidApiLevel = Build.VERSION.SDK_INT,
            hasRecordAudioPermission = hasMicPerm,
            hasBluetoothConnectPermission = hasBtPerm,
            internalAudioPlaybackSupported = internalSupported,
            hardwareNoiseSuppressorAvailable = NoiseSuppressor.isAvailable(),
            usbAudioSupported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST),
            bluetoothScoAvailable = audioManager?.isBluetoothScoAvailableOffCall ?: false,
            bluetoothLeAudioSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                rawInputs.any { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET },
            activeOutputDeviceName = activeOutputName,
            isHeadphoneMonitoringSafe = monitoringSafe,
            feedbackLoopRiskNote = feedbackReason ?: "Wired/USB headphones connected — safe for zero-feedback monitoring.",
            warnings = warnings,
        )

        _state.update { current ->
            val failover = AudioDeviceFailoverPolicy.resolveActiveMicrophone(
                connectedDevices = mappedInputs,
                currentSelectedId = current.selectedMicDeviceId,
                preferredDeviceId = current.preferredMicDeviceId,
            )
            val activeDeviceName = mappedInputs.firstOrNull { it.deviceId == failover.activeDeviceId }?.displayName

            val safeMonitoringEnabled = if (current.monitoringEnabled && !monitoringSafe) false else current.monitoringEnabled
            val updatedNotice = when {
                current.monitoringEnabled && !monitoringSafe ->
                    "Monitoring automatically disabled to prevent speaker feedback loop."
                failover.didFallbackOnDisconnect ->
                    "Audio input disconnected — switched safely to ${activeDeviceName ?: "fallback input"}."
                failover.didRestorePreferred ->
                    "Preferred microphone reconnected — restored ${activeDeviceName ?: "saved input"}."
                else -> current.lastSystemNotice
            }

            current.copy(
                inputDevices = mappedInputs,
                selectedMicDeviceId = failover.activeDeviceId,
                monitoringEnabled = safeMonitoringEnabled,
                monitoringBlockedReason = if (!monitoringSafe) feedbackReason else null,
                compatibility = compat,
                lastSystemNotice = updatedNotice,
                inputBuses = current.inputBuses.map { bus ->
                    val safeBusMon = if (!monitoringSafe) false else bus.isMonitoring
                    when (bus.busId) {
                        AudioStudioState.BUS_MICROPHONE -> bus.copy(
                            isMonitoring = safeBusMon,
                            isAvailable = hasMicPerm,
                            unavailableReason = if (hasMicPerm) null else "Grant RECORD_AUDIO permission to enable microphone capture.",
                        )
                        AudioStudioState.BUS_INTERNAL_AUDIO -> bus.copy(
                            isMonitoring = safeBusMon,
                            isAvailable = internalSupported && hasMicPerm,
                            unavailableReason = when {
                                !internalSupported -> "Unsupported below Android 10 (API 29)."
                                !hasMicPerm -> "Grant RECORD_AUDIO permission and start Screen Capture."
                                else -> null
                            },
                        )
                        AudioStudioState.BUS_EXTERNAL_AUDIO -> bus.copy(
                            isMonitoring = safeBusMon,
                            isAvailable = hasExternalUsbInterface && hasMicPerm,
                            unavailableReason = if (hasExternalUsbInterface) null else "Connect an external USB audio interface to activate.",
                        )
                        else -> bus.copy(isMonitoring = safeBusMon)
                    }
                },
            )
        }
    }

    override fun selectMicrophone(deviceId: String): TgkResult<Unit> {
        val device = _state.value.inputDevices.firstOrNull { it.deviceId == deviceId }
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "AUDIO_DEVICE_NOT_FOUND",
                    userMessage = "Selected audio input device is no longer connected.",
                    field = "deviceId",
                ),
            )
        if (!device.isSupported) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "AUDIO_DEVICE_UNSUPPORTED",
                    userMessage = device.limitationNote ?: "Selected audio input is unsupported on this device.",
                ),
            )
        }

        val targetRouting = when (device.category) {
            AudioDeviceCategory.BLUETOOTH_MIC -> AudioRoutingMode.BLUETOOTH_SCO_VOICE
            AudioDeviceCategory.USB_C_MIC, AudioDeviceCategory.USB_AUDIO_INTERFACE -> AudioRoutingMode.USB_DIRECT_LOW_LATENCY
            else -> AudioRoutingMode.STANDARD_STUDIO
        }

        _state.update {
            it.copy(
                selectedMicDeviceId = device.deviceId,
                preferredMicDeviceId = device.deviceId,
                routingMode = targetRouting,
                lastSystemNotice = device.limitationNote ?: "Active microphone switched to ${device.displayName}.",
            )
        }
        persistPreferences()
        applyAndroidRouting(targetRouting, device.androidDeviceId)
        refreshDevicesAndCompatibility()
        return TgkResult.Success(Unit)
    }

    override fun setRoutingMode(mode: AudioRoutingMode): TgkResult<Unit> {
        if (mode == AudioRoutingMode.BLUETOOTH_SCO_VOICE && !_state.value.compatibility.bluetoothScoAvailable) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "BLUETOOTH_SCO_UNAVAILABLE",
                    userMessage = "Bluetooth SCO voice microphone routing is not available on this device.",
                ),
            )
        }
        _state.update { it.copy(routingMode = mode) }
        persistPreferences()
        val selectedAndroidId = _state.value.inputDevices
            .firstOrNull { it.deviceId == _state.value.selectedMicDeviceId }
            ?.androidDeviceId
        applyAndroidRouting(mode, selectedAndroidId)
        refreshDevicesAndCompatibility()
        return TgkResult.Success(Unit)
    }

    override fun setBusVolume(busId: String, volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 150)
        _state.update { current ->
            if (busId == AudioStudioState.BUS_MASTER) {
                current.copy(masterBus = current.masterBus.copy(volumePercent = clamped))
            } else {
                current.copy(
                    inputBuses = current.inputBuses.map {
                        if (it.busId == busId) it.copy(volumePercent = clamped) else it
                    },
                )
            }
        }
        syncActiveProfileSnapshot()
    }

    override fun setBusMuted(busId: String, muted: Boolean) {
        _state.update { current ->
            if (busId == AudioStudioState.BUS_MASTER) {
                current.copy(masterBus = current.masterBus.copy(isMuted = muted))
            } else {
                current.copy(
                    inputBuses = current.inputBuses.map {
                        if (it.busId == busId) it.copy(isMuted = muted) else it
                    },
                )
            }
        }
        syncActiveProfileSnapshot()
    }

    override fun setBusSolo(busId: String, solo: Boolean) {
        _state.update { current ->
            current.copy(
                inputBuses = current.inputBuses.map {
                    if (it.busId == busId) it.copy(isSolo = solo) else it
                },
            )
        }
        syncActiveProfileSnapshot()
    }

    override fun setBusMonitoring(busId: String, enabled: Boolean): TgkResult<Unit> {
        if (enabled && !_state.value.compatibility.isHeadphoneMonitoringSafe) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "FEEDBACK_LOOP_PREVENTED",
                    userMessage = _state.value.compatibility.feedbackLoopRiskNote,
                ),
            )
        }
        _state.update { current ->
            val updatedBuses = current.inputBuses.map {
                if (it.busId == busId) it.copy(isMonitoring = enabled) else it
            }
            current.copy(
                inputBuses = updatedBuses,
                monitoringEnabled = enabled || updatedBuses.any { it.isMonitoring },
                monitoringBlockedReason = null,
            )
        }
        return TgkResult.Success(Unit)
    }

    override fun setBusDelayMs(busId: String, delayMs: Int) {
        val clamped = delayMs.coerceIn(0, AudioBusDspProcessor.MAX_DELAY_MS)
        _state.update { current ->
            if (busId == AudioStudioState.BUS_MASTER) {
                current.copy(masterBus = current.masterBus.copy(delayMs = clamped))
            } else {
                current.copy(
                    inputBuses = current.inputBuses.map {
                        if (it.busId == busId) it.copy(delayMs = clamped) else it
                    },
                )
            }
        }
        syncActiveProfileSnapshot()
    }

    override fun setAvSyncOffsetMs(offsetMs: Int) {
        _state.update { it.copy(avSyncOffsetMs = offsetMs.coerceIn(-250, 250)) }
        persistPreferences()
        syncActiveProfileSnapshot()
    }

    override fun updateBusDsp(busId: String, transform: (AudioBusDspConfig) -> AudioBusDspConfig) {
        _state.update { current ->
            if (busId == AudioStudioState.BUS_MASTER) {
                current.copy(masterBus = current.masterBus.copy(dsp = transform(current.masterBus.dsp)))
            } else {
                current.copy(
                    inputBuses = current.inputBuses.map {
                        if (it.busId == busId) it.copy(dsp = transform(it.dsp)) else it
                    },
                )
            }
        }
        syncActiveProfileSnapshot()
    }

    override fun applyBuiltInPreset(preset: BuiltInAudioPreset) {
        _state.update { current ->
            val updatedBuses = AudioStudioState.buildPresetBuses(preset, current.inputBuses)
            val updatedMaster = when (preset) {
                BuiltInAudioPreset.MUSIC -> current.masterBus.copy(
                    dsp = current.masterBus.dsp.copy(compressorRatio = 1.6f, limiterCeilingDb = -0.8f),
                )
                else -> current.masterBus.copy(
                    dsp = current.masterBus.dsp.copy(compressorRatio = 2.0f, limiterCeilingDb = -1.0f),
                )
            }
            current.copy(
                inputBuses = updatedBuses,
                masterBus = updatedMaster,
                activeBuiltInPreset = preset,
                lastSystemNotice = "Applied ${preset.name.replace('_', ' ')} audio preset.",
            )
        }
        syncActiveProfileSnapshot()
    }

    override fun saveCustomPreset(name: String): TgkResult<AudioPresetSnapshot> {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            return TgkResult.Failure(TgkError.Validation("PRESET_NAME_BLANK", "Enter a preset name.", "name"))
        }
        val snap = _state.value
        val created = AudioPresetSnapshot(
            presetId = "ap-${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            builtInOrigin = snap.activeBuiltInPreset,
            inputBuses = snap.inputBuses,
            masterBus = snap.masterBus,
            avSyncOffsetMs = snap.avSyncOffsetMs,
        )
        _state.update {
            it.copy(
                savedPresets = listOf(created) + it.savedPresets,
                lastSystemNotice = "Saved custom audio preset '$trimmed'.",
            )
        }
        return TgkResult.Success(created)
    }

    override fun loadSavedPreset(presetId: String): TgkResult<Unit> {
        val target = _state.value.savedPresets.firstOrNull { it.presetId == presetId }
            ?: return TgkResult.Failure(TgkError.Validation("PRESET_NOT_FOUND", "Preset not found.", "presetId"))
        _state.update { current ->
            current.copy(
                inputBuses = target.inputBuses,
                masterBus = target.masterBus,
                avSyncOffsetMs = target.avSyncOffsetMs,
                activeBuiltInPreset = target.builtInOrigin,
                lastSystemNotice = "Loaded saved preset '${target.name}'.",
            )
        }
        syncActiveProfileSnapshot()
        return TgkResult.Success(Unit)
    }

    override fun switchAudioProfile(profileId: String): TgkResult<Unit> {
        val target = _state.value.profiles.firstOrNull { it.profileId == profileId }
            ?: return TgkResult.Failure(TgkError.Validation("PROFILE_NOT_FOUND", "Audio profile not found.", "profileId"))
        _state.update { current ->
            current.copy(
                activeProfileId = target.profileId,
                routingMode = target.routingMode,
                inputBuses = target.inputBuses,
                masterBus = target.masterBus,
                avSyncOffsetMs = target.avSyncOffsetMs,
                lastSystemNotice = "Switched to '${target.name}' audio profile.",
            )
        }
        persistPreferences()
        refreshDevicesAndCompatibility()
        return TgkResult.Success(Unit)
    }

    override fun createAudioProfile(name: String): TgkResult<AudioProfile> {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            return TgkResult.Failure(TgkError.Validation("PROFILE_NAME_BLANK", "Enter an audio profile name.", "name"))
        }
        val current = _state.value
        val profile = AudioProfile(
            profileId = "prof-${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            preferredMicDeviceId = current.preferredMicDeviceId,
            routingMode = current.routingMode,
            activePresetName = current.activeBuiltInPreset?.name ?: "Custom",
            inputBuses = current.inputBuses,
            masterBus = current.masterBus,
            avSyncOffsetMs = current.avSyncOffsetMs,
        )
        _state.update {
            it.copy(
                profiles = it.profiles + profile,
                activeProfileId = profile.profileId,
                lastSystemNotice = "Created audio profile '$trimmed'.",
            )
        }
        persistPreferences()
        return TgkResult.Success(profile)
    }

    override fun dismissClippingWarning() {
        _state.update { current ->
            current.copy(
                clippingWarning = null,
                inputBuses = current.inputBuses.map { it.copy(isClipping = false) },
                masterBus = current.masterBus.copy(isClipping = false),
            )
        }
    }

    override fun autoTrimClippingBus(busId: String) {
        _state.update { current ->
            if (busId == AudioStudioState.BUS_MASTER) {
                val trimmed = (current.masterBus.volumePercent - 15).coerceAtLeast(25)
                current.copy(
                    masterBus = current.masterBus.copy(volumePercent = trimmed, isClipping = false),
                    clippingWarning = null,
                    lastSystemNotice = "Auto-trimmed Master Program Bus to $trimmed% to prevent clipping.",
                )
            } else {
                current.copy(
                    inputBuses = current.inputBuses.map { bus ->
                        if (bus.busId == busId) {
                            bus.copy(volumePercent = (bus.volumePercent - 15).coerceAtLeast(25), isClipping = false)
                        } else {
                            bus
                        }
                    },
                    clippingWarning = null,
                    lastSystemNotice = "Auto-trimmed channel gain by -15% to clear clipping.",
                )
            }
        }
        syncActiveProfileSnapshot()
    }

    override fun setMonitoringEnabled(enabled: Boolean): TgkResult<Unit> {
        if (!enabled) {
            _state.update { current ->
                current.copy(
                    monitoringEnabled = false,
                    inputBuses = current.inputBuses.map { it.copy(isMonitoring = false) },
                )
            }
            return TgkResult.Success(Unit)
        }
        val compat = _state.value.compatibility
        if (!compat.isHeadphoneMonitoringSafe) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "FEEDBACK_LOOP_PREVENTED",
                    userMessage = compat.feedbackLoopRiskNote,
                ),
            )
        }
        _state.update { it.copy(monitoringEnabled = true, monitoringBlockedReason = null) }
        return TgkResult.Success(Unit)
    }

    override fun requestAudioFocus(): TgkResult<Unit> {
        val am = audioManager ?: return TgkResult.Failure(
            TgkError.Hardware(code = "AUDIO_MANAGER_UNAVAILABLE", userMessage = "Android AudioManager unavailable."),
        )
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
            .build()
        activeFocusRequest = req
        val granted = am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        _state.update {
            it.copy(audioFocusStatus = if (granted) AudioFocusStatus.GAINED else AudioFocusStatus.LOST)
        }
        return if (granted) {
            TgkResult.Success(Unit)
        } else {
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "AUDIO_FOCUS_DENIED",
                    userMessage = "Android denied audio focus because another high-priority call or app owns audio.",
                ),
            )
        }
    }

    override fun abandonAudioFocus() {
        activeFocusRequest?.let { req ->
            audioManager?.abandonAudioFocusRequest(req)
        }
        activeFocusRequest = null
        _state.update { it.copy(audioFocusStatus = AudioFocusStatus.NOT_REQUESTED) }
    }

    override fun onPermissionsUpdated() {
        refreshDevicesAndCompatibility()
    }

    override fun release() {
        releaseHardwareNoiseSuppressor()
        abandonAudioFocus()
        runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
    }

    private fun loadInitialStateFromPrefs(): AudioStudioState {
        val preferredMic = prefs.getString(KEY_PREFERRED_MIC, null)
        val activeProfile = prefs.getString(KEY_ACTIVE_PROFILE, AudioStudioState.PROFILE_STREAMING)
            ?: AudioStudioState.PROFILE_STREAMING
        val routingName = prefs.getString(KEY_ROUTING_MODE, AudioRoutingMode.STANDARD_STUDIO.name)
        val routingMode = runCatching { AudioRoutingMode.valueOf(routingName ?: "") }
            .getOrDefault(AudioRoutingMode.STANDARD_STUDIO)
        val avSync = prefs.getInt(KEY_AV_SYNC_MS, 0).coerceIn(-250, 250)
        return AudioStudioState(
            preferredMicDeviceId = preferredMic,
            activeProfileId = activeProfile,
            routingMode = routingMode,
            avSyncOffsetMs = avSync,
        )
    }

    private fun persistPreferences() {
        val s = _state.value
        prefs.edit()
            .putString(KEY_PREFERRED_MIC, s.preferredMicDeviceId)
            .putString(KEY_ACTIVE_PROFILE, s.activeProfileId)
            .putString(KEY_ROUTING_MODE, s.routingMode.name)
            .putInt(KEY_AV_SYNC_MS, s.avSyncOffsetMs)
            .apply()
    }

    private fun syncActiveProfileSnapshot() {
        _state.update { current ->
            current.copy(
                profiles = current.profiles.map { prof ->
                    if (prof.profileId == current.activeProfileId) {
                        prof.copy(
                            preferredMicDeviceId = current.preferredMicDeviceId,
                            routingMode = current.routingMode,
                            inputBuses = current.inputBuses,
                            masterBus = current.masterBus,
                            avSyncOffsetMs = current.avSyncOffsetMs,
                        )
                    } else {
                        prof
                    }
                },
            )
        }
    }

    private fun applyAndroidRouting(mode: AudioRoutingMode, androidDeviceId: Int?) {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (mode == AudioRoutingMode.BLUETOOTH_SCO_VOICE) {
                val target = am.availableCommunicationDevices.firstOrNull {
                    it.id == androidDeviceId ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                if (target != null) {
                    runCatching { am.setCommunicationDevice(target) }
                }
            } else {
                runCatching { am.clearCommunicationDevice() }
            }
        }
    }

    private fun classifyInputDevice(device: AudioDeviceInfo): AudioDeviceCategory = when (device.type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> AudioDeviceCategory.INTERNAL_MIC
        AudioDeviceInfo.TYPE_USB_HEADSET -> AudioDeviceCategory.USB_C_MIC
        AudioDeviceInfo.TYPE_USB_DEVICE -> AudioDeviceCategory.USB_AUDIO_INTERFACE
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioDeviceCategory.WIRED_HEADSET_MIC
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioDeviceCategory.BLUETOOTH_MIC
        else -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            ) {
                AudioDeviceCategory.BLUETOOTH_MIC
            } else {
                AudioDeviceCategory.UNKNOWN
            }
        }
    }

    private fun formatDeviceName(device: AudioDeviceInfo, category: AudioDeviceCategory): String {
        val product = device.productName?.toString()?.trim().orEmpty()
        val fallback = when (category) {
            AudioDeviceCategory.INTERNAL_MIC -> "Built-in Device Microphone"
            AudioDeviceCategory.USB_C_MIC -> "USB-C Microphone"
            AudioDeviceCategory.USB_AUDIO_INTERFACE -> "External USB Audio Interface"
            AudioDeviceCategory.WIRED_HEADSET_MIC -> "Wired Headset Microphone"
            AudioDeviceCategory.BLUETOOTH_MIC -> "Bluetooth Audio Input"
            AudioDeviceCategory.INTERNAL_DEVICE_AUDIO -> "Internal Device Audio"
            AudioDeviceCategory.UNKNOWN -> "Audio Input"
        }
        return if (product.isNotBlank() && !product.equals("Android", ignoreCase = true)) {
            "$product ($fallback)"
        } else {
            fallback
        }
    }

    companion object {
        private const val PREFS_NAME = "tgk_audio_console_prefs"
        private const val KEY_PREFERRED_MIC = "preferred_mic_device_id"
        private const val KEY_ACTIVE_PROFILE = "active_profile_id"
        private const val KEY_ROUTING_MODE = "routing_mode"
        private const val KEY_AV_SYNC_MS = "av_sync_offset_ms"
    }
}
