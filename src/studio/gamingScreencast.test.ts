import test from 'node:test';
import assert from 'node:assert/strict';
import {
  INITIAL_PRIVACY_SCREEN_CONFIG,
  clampAndSnapFloatingPanelPosition,
  evaluateGamingStreamHealth,
  resolveEffectiveAudioMute,
  resolveScreencastFrameOutputMode,
  validateCaptureModeSelection,
  validateCompositionLayout,
  validateGamingPreset,
} from './gamingScreencast';

test('selected app capture enforces Android 14 (API 34+) requirement', () => {
  const api33 = validateCaptureModeSelection('SELECTED_APP', 33);
  assert.equal(api33.allowed, false);
  assert.ok(api33.error?.includes('API 34'));

  const api34 = validateCaptureModeSelection('SELECTED_APP', 34);
  assert.equal(api34.allowed, true);
  assert.equal(api34.error, null);
});

test('independent 9:16 + 16:9 dual composition and Dual Pro preset require 2 hardware encoders', () => {
  assert.equal(validateCompositionLayout('DUAL_INDEPENDENT_9_16_AND_16_9', 1).allowed, false);
  assert.equal(validateCompositionLayout('DUAL_INDEPENDENT_9_16_AND_16_9', 2).allowed, true);

  assert.equal(validateGamingPreset('DUAL_ORIENTATION_PRO', 1).allowed, false);
  assert.equal(validateGamingPreset('DUAL_ORIENTATION_PRO', 2).allowed, true);
  assert.equal(validateGamingPreset('COMPETITIVE_ESPORTS', 1).allowed, true);
});

test('privacy screen and FLAG_SECURE protected content replace captured frames immediately', () => {
  assert.equal(
    resolveScreencastFrameOutputMode({
      isScreencastActive: true,
      privacyScreen: INITIAL_PRIVACY_SCREEN_CONFIG,
      isProtectedContentDetected: false,
    }),
    'LIVE_GAMEPLAY',
  );

  assert.equal(
    resolveScreencastFrameOutputMode({
      isScreencastActive: true,
      privacyScreen: { ...INITIAL_PRIVACY_SCREEN_CONFIG, enabled: true },
      isProtectedContentDetected: false,
    }),
    'PRIVACY_SCENE',
  );

  assert.equal(
    resolveScreencastFrameOutputMode({
      isScreencastActive: true,
      privacyScreen: INITIAL_PRIVACY_SCREEN_CONFIG,
      isProtectedContentDetected: true,
    }),
    'PROTECTED_CONTENT_SLATE',
  );
});

test('audio mute resolution respects privacy screen, API 29 internal audio, and mic permission', () => {
  const duringPrivacy = resolveEffectiveAudioMute({
    frameOutputMode: 'PRIVACY_SCENE',
    privacyScreen: {
      ...INITIAL_PRIVACY_SCREEN_CONFIG,
      enabled: true,
      muteMicDuringPrivacy: false,
      muteInternalAudioDuringPrivacy: true,
    },
    micMuted: false,
    hasMicrophonePermission: true,
    internalAudioMuted: false,
    internalAudioPolicyPermitted: true,
    androidApiLevel: 34,
  });
  assert.equal(duringPrivacy.micEffectivelyMuted, false);
  assert.equal(duringPrivacy.internalAudioEffectivelyMuted, true);

  const micRevokedAndApi28 = resolveEffectiveAudioMute({
    frameOutputMode: 'LIVE_GAMEPLAY',
    privacyScreen: INITIAL_PRIVACY_SCREEN_CONFIG,
    micMuted: false,
    hasMicrophonePermission: false,
    internalAudioMuted: false,
    internalAudioPolicyPermitted: true,
    androidApiLevel: 28,
  });
  assert.equal(micRevokedAndApi28.micEffectivelyMuted, true);
  assert.equal(micRevokedAndApi28.internalAudioEffectivelyMuted, true);
});

test('floating control panel clamps coordinates and snaps to left or right edge', () => {
  const leftSnap = clampAndSnapFloatingPanelPosition(0.18, 0.42, true);
  assert.equal(leftSnap.snappedEdge, 'LEFT');
  assert.equal(leftSnap.normalizedX, 0.04);

  const rightSnap = clampAndSnapFloatingPanelPosition(0.84, 1.2, true);
  assert.equal(rightSnap.snappedEdge, 'RIGHT');
  assert.equal(rightSnap.normalizedX, 0.96);
  assert.equal(rightSnap.normalizedY, 0.88);
});

test('gaming stream health grades telemetry deterministically', () => {
  assert.equal(
    evaluateGamingStreamHealth({
      isActive: false,
      targetFps: 60,
      gameplayFps: 0,
      streamFps: 0,
      bitrateKbps: 0,
      droppedFrames: 0,
      totalFrames: 0,
      networkLatencyMs: 0,
      thermalStatus: 'NOMINAL',
      batteryPercent: 80,
      isCharging: false,
    }),
    'STANDBY',
  );

  assert.equal(
    evaluateGamingStreamHealth({
      isActive: true,
      targetFps: 60,
      gameplayFps: 120,
      streamFps: 60,
      bitrateKbps: 8500,
      droppedFrames: 1,
      totalFrames: 3600,
      networkLatencyMs: 28,
      thermalStatus: 'NOMINAL',
      batteryPercent: 76,
      isCharging: true,
    }),
    'EXCELLENT',
  );

  assert.equal(
    evaluateGamingStreamHealth({
      isActive: true,
      targetFps: 60,
      gameplayFps: 60,
      streamFps: 54,
      bitrateKbps: 5200,
      droppedFrames: 140,
      totalFrames: 3600,
      networkLatencyMs: 145,
      thermalStatus: 'MODERATE',
      batteryPercent: 34,
      isCharging: false,
    }),
    'DEGRADED',
  );

  assert.equal(
    evaluateGamingStreamHealth({
      isActive: true,
      targetFps: 60,
      gameplayFps: 45,
      streamFps: 32,
      bitrateKbps: 2800,
      droppedFrames: 400,
      totalFrames: 3600,
      networkLatencyMs: 290,
      thermalStatus: 'CRITICAL',
      batteryPercent: 4,
      isCharging: false,
    }),
    'CRITICAL',
  );
});
