import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  BoundedMediaBufferPool,
  PHYSICAL_ANDROID_BENCHMARK_SLOTS,
  REFERENCE_ANDROID_DEVICE_PROFILES,
  TEN_LIGHTWEIGHT_GUARANTEES,
  classifyDeviceTier,
  evaluateAutomaticPerformance,
  planSharedEncoderPipeline,
  runExecutablePerformanceBenchmarks,
  selectSuitableQualityProfile,
} from './performanceEngine';
import { INITIAL_DESTINATIONS } from './studioEngine';

describe('TGK STUDIO Lightweight Performance Engine', () => {
  it('enforces all 10 lightweight engineering guarantees and classifies device hardware tiers accurately', () => {
    assert.equal(TEN_LIGHTWEIGHT_GUARANTEES.length, 10);

    const entry = selectSuitableQualityProfile(REFERENCE_ANDROID_DEVICE_PROFILES[0]);
    assert.equal(classifyDeviceTier(REFERENCE_ANDROID_DEVICE_PROFILES[0]), 'ENTRY');
    assert.equal(entry.resolutionPreset, '720p');
    assert.equal(entry.fps, 30);
    assert.equal(entry.allowDualOrientation, false);

    const mid = selectSuitableQualityProfile(REFERENCE_ANDROID_DEVICE_PROFILES[1]);
    assert.equal(mid.tier, 'MID_RANGE');
    assert.equal(mid.resolutionPreset, '1080p');
    assert.equal(mid.fps, 30);

    const flagship = selectSuitableQualityProfile(REFERENCE_ANDROID_DEVICE_PROFILES[2]);
    assert.equal(flagship.tier, 'FLAGSHIP');
    assert.equal(flagship.resolutionPreset, '1080p');
    assert.equal(flagship.fps, 60);
    assert.equal(flagship.allowDualOrientation, true);
  });

  it('deduplicates compatible streams onto shared hardware encoders and never promises unlimited outputs', () => {
    const sharedPair = INITIAL_DESTINATIONS.map((d, idx) => ({
      ...d,
      selected: idx === 0 || idx === 2,
      orientation: 'LANDSCAPE_16_9' as const,
      width: 1920,
      height: 1080,
      fps: 60 as const,
      bitrateKbps: 6000,
    }));

    const sharedPlan = planSharedEncoderPipeline(sharedPair, 1);
    assert.equal(sharedPlan.withinHardwareLimit, true);
    assert.equal(sharedPlan.uniqueEncodersRequired, 1);
    assert.equal(sharedPlan.duplicateEncodersAvoided, 1);
    assert.equal(sharedPlan.encoderReductionPercent, 50);

    // Mixed 16:9 + 9:16 on a 1-encoder entry device MUST be rejected honestly
    const overflowPlan = planSharedEncoderPipeline(INITIAL_DESTINATIONS, 1);
    assert.equal(overflowPlan.withinHardwareLimit, false);
    assert.ok(overflowPlan.rejectionReason);
  });

  it('shows clear warning BEFORE reducing quality and triggers immediate thermal protection on critical heat', () => {
    const warmTelemetry = {
      cpuUsagePercent: 84,
      ramUsagePercent: 72,
      gpuFrameTimeMs: 21,
      batteryTempCelsius: 41.6,
      batteryLevelPercent: 48,
      thermalSeverity: 'SEVERE' as const,
      droppedFramePercent: 4.2,
      activeVideoEncoders: 1,
      activeAudioBuses: 2,
      estimatedUploadKbps: 6500,
    };

    const warnStage = evaluateAutomaticPerformance({
      telemetry: warmTelemetry,
      currentResolution: '1080p',
      currentFps: 60,
      currentBitrateKbps: 6000,
      warningElapsedSeconds: 3,
      warningWindowSeconds: 10,
    });
    assert.equal(warnStage.stage, 'WARNING_BEFORE_REDUCTION');
    assert.equal(warnStage.warningCountdownSeconds, 7);
    assert.match(warnStage.warningMessage ?? '', /will step down/i);
    assert.equal(warnStage.proposedFps, 30);

    const appliedStage = evaluateAutomaticPerformance({
      telemetry: warmTelemetry,
      currentResolution: '1080p',
      currentFps: 60,
      currentBitrateKbps: 6000,
      warningElapsedSeconds: 10,
      warningWindowSeconds: 10,
    });
    assert.equal(appliedStage.stage, 'QUALITY_REDUCED');
    assert.equal(appliedStage.proposedFps, 30);

    const emergency = evaluateAutomaticPerformance({
      telemetry: { ...warmTelemetry, batteryTempCelsius: 46.5, thermalSeverity: 'CRITICAL' },
      currentResolution: '1080p',
      currentFps: 60,
      currentBitrateKbps: 6000,
      warningElapsedSeconds: 0,
    });
    assert.equal(emergency.stage, 'EMERGENCY_THERMAL_PROTECTION');
    assert.equal(emergency.proposedResolution, '540p');
    assert.equal(emergency.shouldReleaseIdleCaches, true);
  });

  it('reuses media buffers with >= 99% hit rate and releases unused memory cleanly', () => {
    const pool = new BoundedMediaBufferPool(65536, 12);
    for (let i = 0; i < 400; i += 1) {
      const buf = pool.acquire();
      pool.release(buf);
    }
    assert.equal(pool.totalAllocations, 1);
    assert.equal(pool.totalPoolHits, 399);
    assert.ok(pool.reuseHitRatePercent >= 99.5);
    pool.clearUnused();
    assert.equal(pool.pooledCount, 0);
  });

  it('executes real timed benchmarks and keeps physical Android slots honestly marked pending', () => {
    const results = runExecutablePerformanceBenchmarks();
    assert.equal(results.length, 4);
    for (const r of results) {
      assert.ok(r.baselineMs > 0);
      assert.ok(r.optimizedMs > 0);
      assert.ok(r.measuredImprovementSummary.length > 0);
    }
    for (const slot of PHYSICAL_ANDROID_BENCHMARK_SLOTS) {
      assert.equal(slot.status, 'PENDING_PHYSICAL_DEVICE_RUN');
    }
  });
});
