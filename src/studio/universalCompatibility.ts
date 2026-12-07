export type CompatibilityProfileTier = 'PERFORMANCE' | 'BALANCED' | 'HIGH QUALITY';

export type CameraHardwareLevel = 'LEGACY' | 'LIMITED' | 'FULL' | 'LEVEL_3' | 'NONE';

export type CompatibilityWarningSeverity = 'INFO' | 'WARNING' | 'BLOCKING';

export type CompatibilityThermalState =
  | 'NOMINAL'
  | 'LIGHT'
  | 'MODERATE'
  | 'SEVERE'
  | 'CRITICAL';

export type ResolutionPresetId = '540p' | '720p' | '1080p';

export interface EncoderCapability {
  codecName: string;
  codec: 'H264_AVC' | 'H265_HEVC';
  hardwareAccelerated: boolean;
  maxWidth: number;
  maxHeight: number;
  maxFpsAtMaxRes: number;
  maxConcurrentInstances: number;
}

export interface AndroidCompatibilitySnapshot {
  id: string;
  deviceLabel: string;
  categoryLabel: string;
  // 1. Android version
  androidApiLevel: number;
  androidVersionLabel: string;
  // 2. RAM
  totalRamMb: number;
  availableRamMb: number;
  isLowRamDevice: boolean;
  // 3. CPU
  cpuCores: number;
  is64BitCpu: boolean;
  cpuSocModel: string;
  // 4. GPU
  gpuRenderer: string;
  glEsMajorVersion: number;
  // 5. Hardware video encoder
  videoEncoders: EncoderCapability[];
  // 6. Camera capabilities
  camera: {
    hasBackCamera: boolean;
    hasFrontCamera: boolean;
    hardwareLevel: CameraHardwareLevel;
    maxVideoWidth: number;
    maxVideoHeight: number;
    supports60FpsVideo: boolean;
  };
  // 7. Audio devices
  audio: {
    hasBuiltInMic: boolean;
    hasUsbAudioInput: boolean;
    hasWiredHeadset: boolean;
    hasBluetoothAudioInput: boolean;
    supportsInternalPlaybackCapture: boolean;
  };
  // 8. Available storage
  availableStorageMb: number;
  // 9. Thermal status
  thermalState: CompatibilityThermalState;
}

export interface CompatibilityWarning {
  code: string;
  severity: CompatibilityWarningSeverity;
  title: string;
  message: string;
}

export interface UniversalCompatibilityRecommendation {
  recommendedProfile: CompatibilityProfileTier;
  resolutionPreset: ResolutionPresetId;
  fps: 30 | 60;
  bitrateKbps: number;
  encoder: 'H264_AVC' | 'H265_HEVC';
  encoderLabel: string;
  maxPracticalOutputs: number;
  hardwareEncoderInstances: number;
  supportsDualOrientation: boolean;
  supportedResolutions: ResolutionPresetId[];
  warnings: CompatibilityWarning[];
  summaryReason: string;
}

export interface RequestedCompatibilitySettings {
  resolutionPreset: ResolutionPresetId;
  fps: 30 | 60;
  bitrateKbps: number;
  preferHevc?: boolean;
  requestedSimultaneousOutputs: number;
  requireDualOrientation: boolean;
}

export interface ClampedCompatibilityResult {
  resolutionPreset: ResolutionPresetId;
  fps: 30 | 60;
  bitrateKbps: number;
  encoder: 'H264_AVC' | 'H265_HEVC';
  allowedOutputs: number;
  dualOrientationAllowed: boolean;
  wasClamped: boolean;
  warnings: CompatibilityWarning[];
}

export interface PhysicalCompatibilityDeviceSlot {
  tier: CompatibilityProfileTier;
  targetHandsetClass: string;
  androidVersions: string;
  status: 'PENDING_PHYSICAL_DEVICE_RUN';
  adbProbeCommand: string;
  instrumentationCommand: string;
}

const RES_DIMENSIONS: Record<ResolutionPresetId, { width: number; height: number; pixels: number }> = {
  '540p': { width: 960, height: 540, pixels: 960 * 540 },
  '720p': { width: 1280, height: 720, pixels: 1280 * 720 },
  '1080p': { width: 1920, height: 1080, pixels: 1920 * 1080 },
};

const ORDERED_RESOLUTIONS: readonly ResolutionPresetId[] = ['540p', '720p', '1080p'];

export function evaluateUniversalCompatibility(
  snapshot: AndroidCompatibilitySnapshot,
): UniversalCompatibilityRecommendation {
  const warnings: CompatibilityWarning[] = [];

  const hwAvc = snapshot.videoEncoders
    .filter((e) => e.hardwareAccelerated && e.codec === 'H264_AVC')
    .sort(
      (a, b) =>
        b.maxWidth * b.maxHeight * b.maxConcurrentInstances -
        a.maxWidth * a.maxHeight * a.maxConcurrentInstances,
    )[0];

  const hwHevc = snapshot.videoEncoders.find(
    (e) => e.hardwareAccelerated && e.codec === 'H265_HEVC',
  );
  const primaryEncoder = hwAvc ?? hwHevc ?? snapshot.videoEncoders[0];

  const hardwareEncoderInstances = Math.max(
    hwAvc?.maxConcurrentInstances ?? 0,
    primaryEncoder ? 1 : 0,
  );

  if (!hwAvc) {
    warnings.push({
      code: 'NO_HW_AVC_ENCODER',
      severity: 'WARNING',
      title: 'Hardware H.264 encoder unavailable',
      message:
        'No dedicated hardware H.264 encoder detected. Resolution and outputs are capped to protect CPU and thermals.',
    });
  }

  // Intersection of camera max video resolution & encoder max resolution (never force unsupported resolutions)
  const maxWidth = Math.min(
    primaryEncoder?.maxWidth ?? 1280,
    snapshot.camera.maxVideoWidth > 0 ? snapshot.camera.maxVideoWidth : 1280,
  );
  const maxHeight = Math.min(
    primaryEncoder?.maxHeight ?? 720,
    snapshot.camera.maxVideoHeight > 0 ? snapshot.camera.maxVideoHeight : 720,
  );

  const supported = ORDERED_RESOLUTIONS.filter(
    (id) => RES_DIMENSIONS[id].width <= maxWidth && RES_DIMENSIONS[id].height <= maxHeight,
  );
  const supportedResolutions: ResolutionPresetId[] = supported.length > 0 ? supported : ['540p'];
  const maxSupportedRes = supportedResolutions[supportedResolutions.length - 1];

  const hardwareSupports60Fps =
    snapshot.camera.supports60FpsVideo &&
    snapshot.camera.hardwareLevel !== 'LEGACY' &&
    (primaryEncoder?.maxFpsAtMaxRes ?? 30) >= 60;

  if (snapshot.androidApiLevel < 29 || !snapshot.audio.supportsInternalPlaybackCapture) {
    warnings.push({
      code: 'INTERNAL_AUDIO_UNAVAILABLE',
      severity: 'INFO',
      title: 'Internal device audio requires Android 10+',
      message: `Android ${snapshot.androidVersionLabel} (API ${snapshot.androidApiLevel}) does not support AudioPlaybackCapture. Microphone and USB audio still work normally.`,
    });
  }

  if (snapshot.glEsMajorVersion < 3) {
    warnings.push({
      code: 'GLES3_UNAVAILABLE',
      severity: 'WARNING',
      title: `Limited GPU shaders (OpenGL ES ${snapshot.glEsMajorVersion})`,
      message: `${snapshot.gpuRenderer} does not report OpenGL ES 3.0+. Heavy overlay shaders are simplified automatically.`,
    });
  }

  if (snapshot.camera.hardwareLevel === 'LEGACY') {
    warnings.push({
      code: 'LEGACY_CAMERA_PIPELINE',
      severity: 'WARNING',
      title: 'Camera2 LEGACY hardware level detected',
      message:
        'Frame rate is stabilized at 30 FPS to maintain reliable autofocus and exposure on this camera pipeline.',
    });
  }

  if (
    snapshot.audio.hasBluetoothAudioInput &&
    !snapshot.audio.hasUsbAudioInput &&
    !snapshot.audio.hasWiredHeadset
  ) {
    warnings.push({
      code: 'BLUETOOTH_SCO_BANDWIDTH',
      severity: 'INFO',
      title: 'Bluetooth microphone mode active',
      message:
        'Bluetooth SCO voice mics are limited to 16 kHz mono and cannot use live headphone monitoring due to echo latency.',
    });
  }

  if (snapshot.availableStorageMb < 500) {
    warnings.push({
      code: 'STORAGE_CRITICAL_LOW',
      severity: 'BLOCKING',
      title: `Critically low storage (${snapshot.availableStorageMb} MB free)`,
      message:
        'Free at least 500 MB before starting local MP4 recording. Live streaming remains available.',
    });
  } else if (snapshot.availableStorageMb < 2048) {
    warnings.push({
      code: 'STORAGE_LOW',
      severity: 'WARNING',
      title: `Low storage (${snapshot.availableStorageMb} MB free)`,
      message:
        'Less than 2 GB free. Use a lower recording bitrate or clear old recordings before long streams.',
    });
  }

  if (snapshot.thermalState === 'SEVERE' || snapshot.thermalState === 'CRITICAL') {
    warnings.push({
      code: 'THERMAL_ELEVATED',
      severity: 'WARNING',
      title: `Elevated thermal status (${snapshot.thermalState})`,
      message:
        'Automatically selecting PERFORMANCE profile to protect battery and avoid thermal shutdown.',
    });
  }

  const isLimitedDevice =
    snapshot.isLowRamDevice ||
    snapshot.totalRamMb <= 4096 ||
    !snapshot.is64BitCpu ||
    snapshot.cpuCores <= 4 ||
    hardwareEncoderInstances <= 1 ||
    !hwAvc ||
    snapshot.glEsMajorVersion < 3 ||
    snapshot.camera.hardwareLevel === 'LEGACY' ||
    snapshot.thermalState === 'SEVERE' ||
    snapshot.thermalState === 'CRITICAL' ||
    maxSupportedRes !== '1080p';

  const isHighQualityDevice =
    !isLimitedDevice &&
    snapshot.totalRamMb >= 8192 &&
    snapshot.availableRamMb >= 2500 &&
    snapshot.cpuCores >= 8 &&
    snapshot.is64BitCpu &&
    hardwareEncoderInstances >= 3 &&
    hardwareSupports60Fps &&
    (snapshot.camera.hardwareLevel === 'FULL' || snapshot.camera.hardwareLevel === 'LEVEL_3') &&
    snapshot.thermalState === 'NOMINAL' &&
    maxSupportedRes === '1080p';

  const recommendedProfile: CompatibilityProfileTier = isLimitedDevice
    ? 'PERFORMANCE'
    : isHighQualityDevice
      ? 'HIGH QUALITY'
      : 'BALANCED';

  const resolutionPreset: ResolutionPresetId =
    recommendedProfile === 'PERFORMANCE'
      ? supportedResolutions.includes('720p') &&
        !snapshot.isLowRamDevice &&
        snapshot.thermalState !== 'CRITICAL'
        ? '720p'
        : '540p'
      : recommendedProfile === 'BALANCED'
        ? supportedResolutions.includes('1080p')
          ? '1080p'
          : maxSupportedRes
        : maxSupportedRes;

  const fps: 30 | 60 =
    recommendedProfile === 'HIGH QUALITY' && hardwareSupports60Fps ? 60 : 30;

  const bitrateKbps =
    resolutionPreset === '540p'
      ? 1800
      : resolutionPreset === '720p'
        ? fps === 60
          ? 4200
          : 2800
        : fps === 60
          ? 6000
          : 4500;

  const maxPracticalOutputs =
    recommendedProfile === 'PERFORMANCE'
      ? Math.min(1, Math.max(1, hardwareEncoderInstances))
      : recommendedProfile === 'BALANCED'
        ? Math.min(2, Math.max(1, hardwareEncoderInstances))
        : Math.min(4, Math.max(1, hardwareEncoderInstances));

  const supportsDualOrientation =
    hardwareEncoderInstances >= 2 &&
    recommendedProfile !== 'PERFORMANCE' &&
    snapshot.thermalState !== 'SEVERE' &&
    snapshot.thermalState !== 'CRITICAL';

  if (hardwareEncoderInstances <= 1) {
    warnings.push({
      code: 'SINGLE_ENCODER_LIMIT',
      severity: 'WARNING',
      title: 'Single hardware encoder detected (1 independent pipeline)',
      message:
        'Simultaneous 16:9 + 9:16 encoding is disabled on this phone. Matching destinations can still share 1 hardware encoder.',
    });
  }

  const summaryReason =
    recommendedProfile === 'PERFORMANCE'
      ? `PERFORMANCE selected for ${snapshot.deviceLabel}: keeps CPU, RAM, single-encoder quota, and temperature safe.`
      : recommendedProfile === 'BALANCED'
        ? `BALANCED selected as the recommended default: sharp ${resolutionPreset} at ${fps} FPS with up to ${maxPracticalOutputs} hardware output pipeline(s).`
        : `HIGH QUALITY unlocked: 64-bit ${snapshot.cpuCores}-core CPU, ${(snapshot.totalRamMb / 1024).toFixed(0)} GB RAM, ${hardwareEncoderInstances} hardware encoders, and 60 FPS camera.`;

  return {
    recommendedProfile,
    resolutionPreset,
    fps,
    bitrateKbps,
    encoder: primaryEncoder?.codec ?? 'H264_AVC',
    encoderLabel: primaryEncoder?.codecName ?? 'Hardware H.264 (AVC)',
    maxPracticalOutputs,
    hardwareEncoderInstances,
    supportsDualOrientation,
    supportedResolutions,
    warnings,
    summaryReason,
  };
}

/**
 * Strictly enforces real hardware boundaries: never forces unsupported
 * resolutions, unsupported 60 FPS, or encoder counts above device quota.
 */
export function clampRequestedCompatibilitySettings(
  snapshot: AndroidCompatibilitySnapshot,
  requested: RequestedCompatibilitySettings,
): ClampedCompatibilityResult {
  const rec = evaluateUniversalCompatibility(snapshot);
  const warnings: CompatibilityWarning[] = [];
  let wasClamped = false;

  const maxAllowedRes = rec.supportedResolutions[rec.supportedResolutions.length - 1];
  let finalRes = requested.resolutionPreset;
  if (RES_DIMENSIONS[requested.resolutionPreset].pixels > RES_DIMENSIONS[maxAllowedRes].pixels) {
    wasClamped = true;
    finalRes = maxAllowedRes;
    warnings.push({
      code: 'UNSUPPORTED_RESOLUTION_CLAMPED',
      severity: 'WARNING',
      title: `${requested.resolutionPreset} is unsupported on this phone`,
      message: `Clamped from ${requested.resolutionPreset} to ${maxAllowedRes} to stay within camera and MediaCodec limits.`,
    });
  }

  const hwAvc = snapshot.videoEncoders.find(
    (e) => e.hardwareAccelerated && e.codec === 'H264_AVC',
  );
  const hwHevc = snapshot.videoEncoders.find(
    (e) => e.hardwareAccelerated && e.codec === 'H265_HEVC',
  );
  const can60Fps =
    snapshot.camera.supports60FpsVideo &&
    snapshot.camera.hardwareLevel !== 'LEGACY' &&
    (hwAvc?.maxFpsAtMaxRes ?? 30) >= 60;

  let finalFps: 30 | 60 = requested.fps;
  if (requested.fps === 60 && !can60Fps) {
    wasClamped = true;
    finalFps = 30;
    warnings.push({
      code: 'UNSUPPORTED_FPS_CLAMPED',
      severity: 'WARNING',
      title: '60 FPS is unsupported by camera or hardware encoder',
      message: 'Clamped frame rate from 60 FPS to 30 FPS to prevent dropped frames.',
    });
  }

  let encoder: 'H264_AVC' | 'H265_HEVC' = 'H264_AVC';
  if (requested.preferHevc) {
    if (hwHevc) {
      encoder = 'H265_HEVC';
    } else {
      wasClamped = true;
      warnings.push({
        code: 'HEVC_UNSUPPORTED_FALLBACK_AVC',
        severity: 'INFO',
        title: 'Hardware HEVC unavailable — using H.264',
        message: 'Switched to hardware H.264 (AVC) for universal compatibility.',
      });
    }
  }

  const allowedOutputs = Math.max(
    1,
    Math.min(requested.requestedSimultaneousOutputs, rec.maxPracticalOutputs),
  );
  if (requested.requestedSimultaneousOutputs > rec.maxPracticalOutputs) {
    wasClamped = true;
    warnings.push({
      code: 'ENCODER_OUTPUT_CAP_ENFORCED',
      severity: 'BLOCKING',
      title: `Requested ${requested.requestedSimultaneousOutputs} outputs exceeds hardware limit (${rec.maxPracticalOutputs})`,
      message: `Capped independent outputs to ${rec.maxPracticalOutputs} based on detected hardware MediaCodec instances (${rec.hardwareEncoderInstances}).`,
    });
  }

  let dualOrientationAllowed = requested.requireDualOrientation;
  if (requested.requireDualOrientation && !rec.supportsDualOrientation) {
    wasClamped = true;
    dualOrientationAllowed = false;
    warnings.push({
      code: 'DUAL_ORIENTATION_UNSUPPORTED',
      severity: 'WARNING',
      title: 'Dual 16:9 + 9:16 simultaneous encoding is unsupported',
      message: 'Requires at least 2 hardware encoders and nominal thermals. Using single orientation.',
    });
  }

  const maxSafeBitrate =
    finalRes === '540p'
      ? 2500
      : finalRes === '720p'
        ? finalFps === 60
          ? 5000
          : 4000
        : finalFps === 60
          ? 9000
          : 6000;
  const finalBitrate = Math.max(1200, Math.min(requested.bitrateKbps, maxSafeBitrate));
  if (finalBitrate !== requested.bitrateKbps) {
    wasClamped = true;
    warnings.push({
      code: 'BITRATE_CLAMPED_FOR_RESOLUTION',
      severity: 'INFO',
      title: `Bitrate adjusted to ${finalBitrate} kbps`,
      message: `Kept bitrate inside safe ceiling for ${finalRes} ${finalFps} FPS.`,
    });
  }

  return {
    resolutionPreset: finalRes,
    fps: finalFps,
    bitrateKbps: finalBitrate,
    encoder,
    allowedOutputs,
    dualOrientationAllowed,
    wasClamped,
    warnings,
  };
}

export const REFERENCE_COMPATIBILITY_DEVICES: readonly AndroidCompatibilitySnapshot[] = [
  {
    id: 'entry-budget-api28',
    deviceLabel: 'Budget Android Phone (3 GB RAM · API 28)',
    categoryLabel: 'PERFORMANCE Profile Reference',
    androidApiLevel: 28,
    androidVersionLabel: '9.0 Pie',
    totalRamMb: 3072,
    availableRamMb: 850,
    isLowRamDevice: true,
    cpuCores: 4,
    is64BitCpu: false,
    cpuSocModel: 'MediaTek MT6739 (32-bit)',
    gpuRenderer: 'PowerVR GE8100',
    glEsMajorVersion: 3,
    videoEncoders: [
      {
        codecName: 'OMX.MTK.VIDEO.ENCODER.AVC',
        codec: 'H264_AVC',
        hardwareAccelerated: true,
        maxWidth: 1280,
        maxHeight: 720,
        maxFpsAtMaxRes: 30,
        maxConcurrentInstances: 1,
      },
    ],
    camera: {
      hasBackCamera: true,
      hasFrontCamera: true,
      hardwareLevel: 'LEGACY',
      maxVideoWidth: 1280,
      maxVideoHeight: 720,
      supports60FpsVideo: false,
    },
    audio: {
      hasBuiltInMic: true,
      hasUsbAudioInput: false,
      hasWiredHeadset: false,
      hasBluetoothAudioInput: true,
      supportsInternalPlaybackCapture: false,
    },
    availableStorageMb: 1200,
    thermalState: 'NOMINAL',
  },
  {
    id: 'midrange-5g-api33',
    deviceLabel: 'Mid-Range 5G Android (8 GB RAM · API 33)',
    categoryLabel: 'BALANCED Profile Reference (Default)',
    androidApiLevel: 33,
    androidVersionLabel: '13',
    totalRamMb: 8192,
    availableRamMb: 3600,
    isLowRamDevice: false,
    cpuCores: 8,
    is64BitCpu: true,
    cpuSocModel: 'Snapdragon 7 Gen 1 (64-bit)',
    gpuRenderer: 'Adreno 644',
    glEsMajorVersion: 3,
    videoEncoders: [
      {
        codecName: 'c2.qti.avc.encoder',
        codec: 'H264_AVC',
        hardwareAccelerated: true,
        maxWidth: 1920,
        maxHeight: 1080,
        maxFpsAtMaxRes: 30,
        maxConcurrentInstances: 2,
      },
    ],
    camera: {
      hasBackCamera: true,
      hasFrontCamera: true,
      hardwareLevel: 'FULL',
      maxVideoWidth: 1920,
      maxVideoHeight: 1080,
      supports60FpsVideo: false,
    },
    audio: {
      hasBuiltInMic: true,
      hasUsbAudioInput: true,
      hasWiredHeadset: false,
      hasBluetoothAudioInput: false,
      supportsInternalPlaybackCapture: true,
    },
    availableStorageMb: 24500,
    thermalState: 'NOMINAL',
  },
  {
    id: 'flagship-pro-api35',
    deviceLabel: 'Flagship Pro Android (12 GB RAM · API 35)',
    categoryLabel: 'HIGH QUALITY Profile Reference',
    androidApiLevel: 35,
    androidVersionLabel: '15',
    totalRamMb: 12288,
    availableRamMb: 6400,
    isLowRamDevice: false,
    cpuCores: 8,
    is64BitCpu: true,
    cpuSocModel: 'Snapdragon 8 Gen 3 (64-bit)',
    gpuRenderer: 'Adreno 750',
    glEsMajorVersion: 3,
    videoEncoders: [
      {
        codecName: 'c2.qti.avc.encoder',
        codec: 'H264_AVC',
        hardwareAccelerated: true,
        maxWidth: 3840,
        maxHeight: 2160,
        maxFpsAtMaxRes: 60,
        maxConcurrentInstances: 4,
      },
      {
        codecName: 'c2.qti.hevc.encoder',
        codec: 'H265_HEVC',
        hardwareAccelerated: true,
        maxWidth: 3840,
        maxHeight: 2160,
        maxFpsAtMaxRes: 60,
        maxConcurrentInstances: 3,
      },
    ],
    camera: {
      hasBackCamera: true,
      hasFrontCamera: true,
      hardwareLevel: 'LEVEL_3',
      maxVideoWidth: 3840,
      maxVideoHeight: 2160,
      supports60FpsVideo: true,
    },
    audio: {
      hasBuiltInMic: true,
      hasUsbAudioInput: true,
      hasWiredHeadset: true,
      hasBluetoothAudioInput: false,
      supportsInternalPlaybackCapture: true,
    },
    availableStorageMb: 86000,
    thermalState: 'NOMINAL',
  },
  {
    id: 'warm-low-storage-edge',
    deviceLabel: 'Warm Mid-Range Phone (Thermal SEVERE · 420 MB Free)',
    categoryLabel: 'Thermal & Storage Protection Edge Case',
    androidApiLevel: 34,
    androidVersionLabel: '14',
    totalRamMb: 8192,
    availableRamMb: 1900,
    isLowRamDevice: false,
    cpuCores: 8,
    is64BitCpu: true,
    cpuSocModel: 'Dimensity 7200 (64-bit)',
    gpuRenderer: 'Mali-G610 MC4',
    glEsMajorVersion: 3,
    videoEncoders: [
      {
        codecName: 'c2.mtk.avc.encoder',
        codec: 'H264_AVC',
        hardwareAccelerated: true,
        maxWidth: 1920,
        maxHeight: 1080,
        maxFpsAtMaxRes: 60,
        maxConcurrentInstances: 2,
      },
    ],
    camera: {
      hasBackCamera: true,
      hasFrontCamera: true,
      hardwareLevel: 'FULL',
      maxVideoWidth: 1920,
      maxVideoHeight: 1080,
      supports60FpsVideo: true,
    },
    audio: {
      hasBuiltInMic: true,
      hasUsbAudioInput: false,
      hasWiredHeadset: true,
      hasBluetoothAudioInput: false,
      supportsInternalPlaybackCapture: true,
    },
    availableStorageMb: 420,
    thermalState: 'SEVERE',
  },
];

export const PHYSICAL_COMPATIBILITY_TEST_MATRIX: readonly PhysicalCompatibilityDeviceSlot[] = [
  {
    tier: 'PERFORMANCE',
    targetHandsetClass: 'Entry Android (3–4 GB RAM · 1 HW Encoder · e.g. Moto G / Galaxy A05)',
    androidVersions: 'Android 9–12 (API 28–31)',
    status: 'PENDING_PHYSICAL_DEVICE_RUN',
    adbProbeCommand: './scripts/collect_device_compatibility.sh',
    instrumentationCommand:
      './gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.tgk.studio.compatibility.UniversalCompatibilityDeviceProbeTest',
  },
  {
    tier: 'BALANCED',
    targetHandsetClass: 'Mid-Range Android (6–8 GB RAM · 2 HW Encoders · e.g. Pixel 7a / Galaxy A54)',
    androidVersions: 'Android 12–14 (API 31–34)',
    status: 'PENDING_PHYSICAL_DEVICE_RUN',
    adbProbeCommand: './scripts/collect_device_compatibility.sh',
    instrumentationCommand:
      './gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.tgk.studio.compatibility.UniversalCompatibilityDeviceProbeTest',
  },
  {
    tier: 'HIGH QUALITY',
    targetHandsetClass: 'Flagship Android (12+ GB RAM · 3–4 HW Encoders · e.g. Pixel 8 Pro / S24 Ultra)',
    androidVersions: 'Android 14–15 (API 34–35)',
    status: 'PENDING_PHYSICAL_DEVICE_RUN',
    adbProbeCommand: './scripts/collect_device_compatibility.sh',
    instrumentationCommand:
      './gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.tgk.studio.compatibility.UniversalCompatibilityDeviceProbeTest',
  },
];
