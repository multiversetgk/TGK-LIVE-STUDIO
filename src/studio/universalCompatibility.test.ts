import test from 'node:test';
import assert from 'node:assert/strict';
import {
  PHYSICAL_COMPATIBILITY_TEST_MATRIX,
  REFERENCE_COMPATIBILITY_DEVICES,
  clampRequestedCompatibilitySettings,
  evaluateUniversalCompatibility,
} from './universalCompatibility';

test('classifies entry, mid-range, and flagship devices into PERFORMANCE, BALANCED, and HIGH QUALITY', () => {
  const [entry, midRange, flagship] = REFERENCE_COMPATIBILITY_DEVICES;

  const perf = evaluateUniversalCompatibility(entry);
  assert.equal(perf.recommendedProfile, 'PERFORMANCE');
  assert.equal(perf.resolutionPreset, '540p');
  assert.equal(perf.fps, 30);
  assert.equal(perf.maxPracticalOutputs, 1);
  assert.equal(perf.supportsDualOrientation, false);
  assert.ok(perf.warnings.some((w) => w.code === 'INTERNAL_AUDIO_UNAVAILABLE'));
  assert.ok(perf.warnings.some((w) => w.code === 'SINGLE_ENCODER_LIMIT'));

  const balanced = evaluateUniversalCompatibility(midRange);
  assert.equal(balanced.recommendedProfile, 'BALANCED');
  assert.equal(balanced.resolutionPreset, '1080p');
  assert.equal(balanced.fps, 30);
  assert.equal(balanced.maxPracticalOutputs, 2);
  assert.equal(balanced.supportsDualOrientation, true);

  const high = evaluateUniversalCompatibility(flagship);
  assert.equal(high.recommendedProfile, 'HIGH QUALITY');
  assert.equal(high.resolutionPreset, '1080p');
  assert.equal(high.fps, 60);
  assert.equal(high.maxPracticalOutputs, 4);
  assert.equal(high.supportsDualOrientation, true);
});

test('never forces unsupported resolutions, unsupported 60 FPS, or excessive encoder outputs', () => {
  const entry = REFERENCE_COMPATIBILITY_DEVICES[0];
  const clamped = clampRequestedCompatibilitySettings(entry, {
    resolutionPreset: '1080p',
    fps: 60,
    bitrateKbps: 8000,
    preferHevc: true,
    requestedSimultaneousOutputs: 3,
    requireDualOrientation: true,
  });

  assert.equal(clamped.wasClamped, true);
  assert.equal(clamped.resolutionPreset, '720p');
  assert.equal(clamped.fps, 30);
  assert.equal(clamped.encoder, 'H264_AVC');
  assert.equal(clamped.allowedOutputs, 1);
  assert.equal(clamped.dualOrientationAllowed, false);
  assert.ok(clamped.warnings.some((w) => w.code === 'UNSUPPORTED_RESOLUTION_CLAMPED'));
  assert.ok(clamped.warnings.some((w) => w.code === 'UNSUPPORTED_FPS_CLAMPED'));
  assert.ok(clamped.warnings.some((w) => w.code === 'ENCODER_OUTPUT_CAP_ENFORCED'));
  assert.ok(clamped.warnings.some((w) => w.code === 'DUAL_ORIENTATION_UNSUPPORTED'));
});

test('downgrades warm & low-storage phone to PERFORMANCE with clear blocking storage & thermal warnings', () => {
  const warmEdge = REFERENCE_COMPATIBILITY_DEVICES[3];
  const rec = evaluateUniversalCompatibility(warmEdge);

  assert.equal(rec.recommendedProfile, 'PERFORMANCE');
  assert.equal(rec.supportsDualOrientation, false);
  assert.ok(rec.warnings.some((w) => w.code === 'THERMAL_ELEVATED'));
  assert.ok(
    rec.warnings.some(
      (w) => w.code === 'STORAGE_CRITICAL_LOW' && w.severity === 'BLOCKING',
    ),
  );
});

test('keeps physical Android handset compatibility verification slots honestly pending hardware', () => {
  assert.equal(PHYSICAL_COMPATIBILITY_TEST_MATRIX.length, 3);
  for (const slot of PHYSICAL_COMPATIBILITY_TEST_MATRIX) {
    assert.equal(slot.status, 'PENDING_PHYSICAL_DEVICE_RUN');
  }
});
