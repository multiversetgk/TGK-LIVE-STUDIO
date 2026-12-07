import test from 'node:test';
import assert from 'node:assert/strict';
import {
  ALL_FEATURE_STATUSES,
  INITIAL_FEATURE_STATUS_REGISTRY,
  TEST_ENVIRONMENTS_MATRIX,
  attemptFeatureStatusTransition,
  evaluateContinuousBuildHealth,
  isValidPhysicalHardwareEvidence,
  runLiveIntegrationAndRegressionAudit,
} from './continuousTesting';

test('supports all 6 required feature statuses and never pre-marks features VERIFIED ON DEVICE', () => {
  assert.deepEqual(ALL_FEATURE_STATUSES, [
    'NOT STARTED',
    'IN DEVELOPMENT',
    'BUILT',
    'TESTED',
    'VERIFIED ON DEVICE',
    'FAILED',
  ]);
  const verifiedOnDevice = INITIAL_FEATURE_STATUS_REGISTRY.filter(
    (f) => f.status === 'VERIFIED ON DEVICE',
  );
  assert.equal(verifiedOnDevice.length, 0);
  assert.equal(TEST_ENVIRONMENTS_MATRIX.length, 7);
});

test('strictly rejects VERIFIED ON DEVICE without valid non-emulator physical hardware proof', () => {
  const gates = runLiveIntegrationAndRegressionAudit();
  const sample = INITIAL_FEATURE_STATUS_REGISTRY[0];

  const missingProof = attemptFeatureStatusTransition({
    feature: sample,
    targetStatus: 'VERIFIED ON DEVICE',
    gates,
    hardwareEvidence: null,
  });
  assert.equal(missingProof.accepted, false);
  assert.equal(missingProof.code, 'HARDWARE_EVIDENCE_REQUIRED');

  const emulatorProof = attemptFeatureStatusTransition({
    feature: sample,
    targetStatus: 'VERIFIED ON DEVICE',
    gates,
    hardwareEvidence: {
      deviceModel: 'sdk_gphone64_arm64',
      androidApiLevel: 35,
      buildFingerprint: 'google/sdk_gphone64_arm64/emu64a:15/AP31/userdebug',
      verifiedAtIsoUtc: '2026-12-04T11:20:00Z',
      testLogReference: 'logs/emulator.log',
      isPhysicalDevice: true,
    },
  });
  assert.equal(emulatorProof.accepted, false);
  assert.equal(emulatorProof.code, 'HARDWARE_EVIDENCE_REQUIRED');

  const realDeviceProof = {
    deviceModel: 'Galaxy S24 Ultra',
    androidApiLevel: 34,
    buildFingerprint: 'samsung/e3qxxx/e3q:14/UP1A.231005.007/S928BXXU:user/release-keys',
    verifiedAtIsoUtc: '2026-12-04T11:25:00Z',
    testLogReference: 'benchmarks/s24ultra-20261204.csv',
    isPhysicalDevice: true,
  };
  assert.equal(isValidPhysicalHardwareEvidence(realDeviceProof), true);

  const accepted = attemptFeatureStatusTransition({
    feature: sample,
    targetStatus: 'VERIFIED ON DEVICE',
    gates,
    hardwareEvidence: realDeviceProof,
  });
  assert.equal(accepted.accepted, true);
  assert.equal(accepted.updatedFeature?.status, 'VERIFIED ON DEVICE');
});

test('all 10 post-feature integration and regression gates pass on current stable build', () => {
  const gates = runLiveIntegrationAndRegressionAudit();
  assert.equal(gates.length, 10);
  for (const gate of gates) {
    assert.equal(gate.outcome, 'PASSED', `Gate #${gate.step} (${gate.title}) failed: ${gate.evidence}`);
  }

  const health = evaluateContinuousBuildHealth(INITIAL_FEATURE_STATUS_REGISTRY, gates);
  assert.equal(health.verdict, 'STABLE_READY_FOR_NEXT_PHASE');
  assert.equal(health.passedGateCount, 10);
  assert.equal(health.countsByStatus['VERIFIED ON DEVICE'], 0);
  assert.equal(health.countsByStatus.FAILED, 0);
});

test('blocks build stability immediately if any existing feature regresses to FAILED', () => {
  const gates = runLiveIntegrationAndRegressionAudit();
  const regressedFeatures = INITIAL_FEATURE_STATUS_REGISTRY.map((f, idx) =>
    idx === 3 ? { ...f, status: 'FAILED' as const, lastRegressionCheck: 'FAIL' as const } : f,
  );
  const health = evaluateContinuousBuildHealth(regressedFeatures, gates);
  assert.equal(health.verdict, 'BLOCKED_REGRESSION_MUST_FIX_FIRST');
  assert.ok(health.failedFeatureNames.includes(INITIAL_FEATURE_STATUS_REGISTRY[3].name));
  assert.ok(health.blockingReason?.includes('Fix all regressions before continuing'));
});

test('blocks TESTED promotion when any of the 10 mandatory gates is incomplete', () => {
  const brokenGates = runLiveIntegrationAndRegressionAudit().map((g) =>
    g.id === 'resource_cleanup' ? { ...g, outcome: 'FAILED' as const } : g,
  );
  const res = attemptFeatureStatusTransition({
    feature: { ...INITIAL_FEATURE_STATUS_REGISTRY[0], status: 'BUILT' },
    targetStatus: 'TESTED',
    gates: brokenGates,
  });
  assert.equal(res.accepted, false);
  assert.equal(res.code, 'GATES_INCOMPLETE');
});
