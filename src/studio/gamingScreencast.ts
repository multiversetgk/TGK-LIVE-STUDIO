export type ScreencastCaptureMode = 'FULL_SCREEN' | 'SELECTED_APP';

export type ScreencastCompositionLayout =
  | 'LANDSCAPE_16_9'
  | 'PORTRAIT_9_16'
  | 'DUAL_INDEPENDENT_9_16_AND_16_9';

export type GamingPerformancePresetId =
  | 'BATTERY_SAVER'
  | 'BALANCED_60FPS'
  | 'COMPETITIVE_ESPORTS'
  | 'DUAL_ORIENTATION_PRO';

export type StreamHealthGrade = 'STANDBY' | 'EXCELLENT' | 'GOOD' | 'DEGRADED' | 'CRITICAL';

export type GamingThermalStatus = 'NOMINAL' | 'MODERATE' | 'SEVERE' | 'CRITICAL';

export type FloatingPanelTab = 'CONTROLS' | 'AUDIO' | 'SCENES' | 'CHAT' | 'STATS';

export type FloatingPanelSnapEdge = 'LEFT' | 'RIGHT';

export type ScreencastFrameOutputMode =
  | 'STANDBY'
  | 'LIVE_GAMEPLAY'
  | 'PRIVACY_SCENE'
  | 'PROTECTED_CONTENT_SLATE';

export interface GamingPerformancePresetSpec {
  id: GamingPerformancePresetId;
  displayName: string;
  resolutionLabel: string;
  targetFps: 30 | 60;
  targetBitrateKbps: number;
  requiredEncoders: 1 | 2;
  lowLatencyMode: boolean;
  summary: string;
}

export const GAMING_PERFORMANCE_PRESETS: Record<
  GamingPerformancePresetId,
  GamingPerformancePresetSpec
> = {
  BATTERY_SAVER: {
    id: 'BATTERY_SAVER',
    displayName: 'Battery Saver',
    resolutionLabel: '1280×720',
    targetFps: 30,
    targetBitrateKbps: 3000,
    requiredEncoders: 1,
    lowLatencyMode: false,
    summary: 'Thermal-first 720p30 profile for extended unplugged sessions.',
  },
  BALANCED_60FPS: {
    id: 'BALANCED_60FPS',
    displayName: 'Balanced 60fps',
    resolutionLabel: '1920×1080',
    targetFps: 60,
    targetBitrateKbps: 6000,
    requiredEncoders: 1,
    lowLatencyMode: false,
    summary: '1080p60 smooth gameplay capture for single-orientation broadcasts.',
  },
  COMPETITIVE_ESPORTS: {
    id: 'COMPETITIVE_ESPORTS',
    displayName: 'Competitive Esports',
    resolutionLabel: '1920×1080',
    targetFps: 60,
    targetBitrateKbps: 8500,
    requiredEncoders: 1,
    lowLatencyMode: true,
    summary: 'High-bitrate CBR with low-latency GOP for fast-motion FPS/MOBA titles.',
  },
  DUAL_ORIENTATION_PRO: {
    id: 'DUAL_ORIENTATION_PRO',
    displayName: 'Dual 16:9 + 9:16 Pro',
    resolutionLabel: '1080p 16:9 + 720p 9:16',
    targetFps: 60,
    targetBitrateKbps: 6000,
    requiredEncoders: 2,
    lowLatencyMode: true,
    summary: 'Independent landscape & vertical OpenGL ES outputs (requires 2 HW encoders).',
  },
};

export interface PrivacyScreenConfig {
  enabled: boolean;
  title: string;
  subtitle: string;
  muteMicDuringPrivacy: boolean;
  muteInternalAudioDuringPrivacy: boolean;
  autoEngageOnProtectedContent: boolean;
}

export interface FloatingPanelPosition {
  normalizedX: number;
  normalizedY: number;
  snappedEdge: FloatingPanelSnapEdge;
}

export interface GamingScreencastCompliance {
  androidApiLevel: number;
  hasMediaProjectionConsent: boolean;
  hasOverlayPermission: boolean;
  hasMicrophonePermission: boolean;
  isProtectedContentDetected: boolean;
  internalAudioPolicyPermitted: boolean;
  lastSystemNotice: string | null;
}

export interface GamingTelemetryInput {
  isActive: boolean;
  targetFps: number;
  gameplayFps: number;
  streamFps: number;
  bitrateKbps: number;
  droppedFrames: number;
  totalFrames: number;
  networkLatencyMs: number;
  thermalStatus: GamingThermalStatus;
  batteryPercent: number;
  isCharging: boolean;
}

export const INITIAL_PRIVACY_SCREEN_CONFIG: PrivacyScreenConfig = {
  enabled: false,
  title: 'PRIVACY SCREEN ACTIVE',
  subtitle: 'Captured gameplay blocked · Stream stays connected',
  muteMicDuringPrivacy: false,
  muteInternalAudioDuringPrivacy: true,
  autoEngageOnProtectedContent: true,
};

export function supportsSelectedAppCapture(androidApiLevel: number): boolean {
  return androidApiLevel >= 34;
}

export function supportsInternalAudioPlaybackCapture(androidApiLevel: number): boolean {
  return androidApiLevel >= 29;
}

export function validateCaptureModeSelection(
  mode: ScreencastCaptureMode,
  androidApiLevel: number,
): { allowed: boolean; error: string | null } {
  if (mode === 'SELECTED_APP' && !supportsSelectedAppCapture(androidApiLevel)) {
    return {
      allowed: false,
      error: `Selected-app screen capture requires Android 14 (API 34+). Current device API: ${androidApiLevel}.`,
    };
  }
  return { allowed: true, error: null };
}

export function validateCompositionLayout(
  layout: ScreencastCompositionLayout,
  maxHardwareEncoders: number,
): { allowed: boolean; error: string | null } {
  if (layout === 'DUAL_INDEPENDENT_9_16_AND_16_9' && maxHardwareEncoders < 2) {
    return {
      allowed: false,
      error: `Independent 9:16 + 16:9 composition requires at least 2 hardware encoders (available: ${maxHardwareEncoders}).`,
    };
  }
  return { allowed: true, error: null };
}

export function validateGamingPreset(
  presetId: GamingPerformancePresetId,
  maxHardwareEncoders: number,
): { allowed: boolean; error: string | null } {
  const spec = GAMING_PERFORMANCE_PRESETS[presetId];
  if (spec.requiredEncoders > maxHardwareEncoders) {
    return {
      allowed: false,
      error: `${spec.displayName} requires ${spec.requiredEncoders} hardware video encoders (available: ${maxHardwareEncoders}).`,
    };
  }
  return { allowed: true, error: null };
}

export function resolveScreencastFrameOutputMode(params: {
  isScreencastActive: boolean;
  privacyScreen: PrivacyScreenConfig;
  isProtectedContentDetected: boolean;
}): ScreencastFrameOutputMode {
  if (params.privacyScreen.enabled) {
    return 'PRIVACY_SCENE';
  }
  if (params.isProtectedContentDetected && params.privacyScreen.autoEngageOnProtectedContent) {
    return 'PROTECTED_CONTENT_SLATE';
  }
  if (!params.isScreencastActive) {
    return 'STANDBY';
  }
  return 'LIVE_GAMEPLAY';
}

export function resolveEffectiveAudioMute(params: {
  frameOutputMode: ScreencastFrameOutputMode;
  privacyScreen: PrivacyScreenConfig;
  micMuted: boolean;
  hasMicrophonePermission: boolean;
  internalAudioMuted: boolean;
  internalAudioPolicyPermitted: boolean;
  androidApiLevel: number;
}): {
  micEffectivelyMuted: boolean;
  internalAudioEffectivelyMuted: boolean;
} {
  const micEffectivelyMuted =
    params.micMuted ||
    !params.hasMicrophonePermission ||
    (params.frameOutputMode === 'PRIVACY_SCENE' && params.privacyScreen.muteMicDuringPrivacy);

  const internalAudioBlockedBySlate =
    (params.frameOutputMode === 'PRIVACY_SCENE' ||
      params.frameOutputMode === 'PROTECTED_CONTENT_SLATE') &&
    params.privacyScreen.muteInternalAudioDuringPrivacy;

  const internalAudioEffectivelyMuted =
    params.internalAudioMuted ||
    !supportsInternalAudioPlaybackCapture(params.androidApiLevel) ||
    !params.internalAudioPolicyPermitted ||
    internalAudioBlockedBySlate;

  return {
    micEffectivelyMuted,
    internalAudioEffectivelyMuted,
  };
}

export function clampAndSnapFloatingPanelPosition(
  normalizedX: number,
  normalizedY: number,
  snapToEdge = true,
): FloatingPanelPosition {
  const clampedX = Math.max(0.04, Math.min(0.96, normalizedX));
  const clampedY = Math.max(0.08, Math.min(0.88, normalizedY));
  const snappedEdge: FloatingPanelSnapEdge = clampedX < 0.5 ? 'LEFT' : 'RIGHT';
  return {
    normalizedX: snapToEdge ? (snappedEdge === 'LEFT' ? 0.04 : 0.96) : clampedX,
    normalizedY: clampedY,
    snappedEdge,
  };
}

export function evaluateGamingStreamHealth(input: GamingTelemetryInput): StreamHealthGrade {
  if (!input.isActive) return 'STANDBY';
  const dropRatio = input.totalFrames <= 0 ? 0 : input.droppedFrames / input.totalFrames;
  const fpsRatio = input.targetFps <= 0 ? 1 : input.streamFps / input.targetFps;

  if (
    input.thermalStatus === 'CRITICAL' ||
    dropRatio >= 0.08 ||
    input.networkLatencyMs >= 250 ||
    fpsRatio < 0.65 ||
    (!input.isCharging && input.batteryPercent <= 5)
  ) {
    return 'CRITICAL';
  }
  if (
    input.thermalStatus === 'SEVERE' ||
    dropRatio >= 0.03 ||
    input.networkLatencyMs >= 130 ||
    fpsRatio < 0.85 ||
    (!input.isCharging && input.batteryPercent <= 12)
  ) {
    return 'DEGRADED';
  }
  if (
    input.thermalStatus === 'MODERATE' ||
    dropRatio >= 0.01 ||
    input.networkLatencyMs >= 70 ||
    fpsRatio < 0.95
  ) {
    return 'GOOD';
  }
  return 'EXCELLENT';
}
