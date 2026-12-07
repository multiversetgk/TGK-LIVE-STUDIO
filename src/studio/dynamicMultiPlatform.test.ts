import test from 'node:test';
import assert from 'node:assert/strict';
import {
  ALL_CANONICAL_OUTPUT_STATUSES,
  attemptBrowserDestinationStart,
  createFourPlatformMixedPreset,
  disconnectDestination,
  endDestinationBroadcast,
  evaluateDynamicMultiPlatformCapacity,
  normalizeDestinationStatus,
} from './dynamicMultiPlatform';
import { StreamDestination, validateDestinationUrl } from './studioEngine';

test('4-platform mixed preset packs YT-A 16:9 + FB 16:9 and YT-B 9:16 + RTMP 9:16 into 2 shared encoders', () => {
  const preset = createFourPlatformMixedPreset();
  assert.equal(preset.length, 4);

  const report = evaluateDynamicMultiPlatformCapacity({
    destinations: preset,
    maxHardwareEncoders: 2,
    uploadBandwidthCeilingKbps: 30000,
    thermalCondition: 'NOMINAL',
  });

  assert.equal(report.requiredEncoders, 2);
  assert.equal(report.encoderExhausted, false);
  assert.equal(report.sharedGroupCount, 2);
  assert.equal(report.pipelines.every((p) => p.shared && p.destinationIds.length === 2), true);
  assert.equal(report.level, 'HIGH_LOAD'); // 2/2 hardware encoders active -> HIGH_LOAD warning, not OVERLOADED
});

test('adding an incompatible 5th Future Adapter exhausts a 2-encoder device and marks capacity OVERLOADED', () => {
  const preset = createFourPlatformMixedPreset();
  const futureAdapter: StreamDestination = {
    id: 'future-kick',
    platform: 'FUTURE_ADAPTER',
    accountLabel: 'Future Adapter · Partner Ingest',
    label: 'Partner 720p30 Relay',
    rtmpUrl: 'rtmps://ingest.partner.example:443/live',
    streamKeySet: true,
    orientation: 'LANDSCAPE_16_9',
    width: 1280,
    height: 720,
    fps: 30,
    bitrateKbps: 3200,
    selected: true,
    status: 'DISCONNECTED',
    statusDetail: 'Configured',
    droppedFrames: 0,
    measuredBandwidthKbps: 0,
  };

  assert.equal(validateDestinationUrl(futureAdapter.platform, futureAdapter.rtmpUrl).valid, true);

  const combined = [...preset, futureAdapter];
  const report = evaluateDynamicMultiPlatformCapacity({
    destinations: combined,
    maxHardwareEncoders: 2,
    uploadBandwidthCeilingKbps: 35000,
    thermalCondition: 'NOMINAL',
  });

  assert.equal(report.requiredEncoders, 3);
  assert.equal(report.encoderExhausted, true);
  assert.equal(report.level, 'OVERLOADED');
  assert.ok(report.warnings.some((w) => w.includes('exhaustion')));

  const startRes = attemptBrowserDestinationStart(futureAdapter, combined, 2, 'NOMINAL');
  assert.equal(startRes.status, 'FAILED');
  assert.ok(startRes.errorReport?.includes('HARDWARE_ENCODER_LIMIT_REACHED'));
});

test('thermal CRITICAL, bandwidth overshoot, and dropped frames drive Dynamic Capacity Indicator to OVERLOADED', () => {
  const preset = createFourPlatformMixedPreset();

  const thermalCritical = evaluateDynamicMultiPlatformCapacity({
    destinations: preset,
    maxHardwareEncoders: 4,
    uploadBandwidthCeilingKbps: 35000,
    thermalCondition: 'CRITICAL',
  });
  assert.equal(thermalCritical.level, 'OVERLOADED');
  assert.equal(thermalCritical.thermalHeadroomPercent, 10);

  const bwOvershoot = evaluateDynamicMultiPlatformCapacity({
    destinations: preset,
    maxHardwareEncoders: 4,
    uploadBandwidthCeilingKbps: 12000,
    thermalCondition: 'NOMINAL',
  });
  assert.equal(bwOvershoot.level, 'OVERLOADED');
  assert.ok(bwOvershoot.warnings.some((w) => w.includes('exceeds available upload ceiling')));

  const withDrops = preset.map((d, i) => (i === 0 ? { ...d, droppedFrames: 75 } : d));
  const dropReport = evaluateDynamicMultiPlatformCapacity({
    destinations: withDrops,
    maxHardwareEncoders: 4,
    uploadBandwidthCeilingKbps: 35000,
    thermalCondition: 'NOMINAL',
  });
  assert.equal(dropReport.totalDroppedFrames, 75);
  assert.equal(dropReport.level, 'OVERLOADED');
});

test('attemptBrowserDestinationStart NEVER fabricates LIVE status and surfaces honest diagnostics', () => {
  const preset = createFourPlatformMixedPreset();
  const ytA = preset[0];

  const attempt = attemptBrowserDestinationStart(ytA, preset, 2, 'NOMINAL');
  assert.equal(attempt.status, 'FAILED');
  assert.notEqual(attempt.status as string, 'LIVE');
  assert.ok(attempt.errorReport?.includes('raw TCP/TLS RTMP sockets'));

  const fbInsecure: StreamDestination = {
    ...preset[2],
    rtmpUrl: 'rtmp://insecure-facebook.example/rtmp/',
  };
  const fbAttempt = attemptBrowserDestinationStart(fbInsecure, preset, 2, 'NOMINAL');
  assert.equal(fbAttempt.status, 'FAILED');
  assert.ok(fbAttempt.errorReport?.includes('rtmps://'));

  const ended = endDestinationBroadcast();
  assert.equal(ended.status, 'ENDED');
  const disconnected = disconnectDestination();
  assert.equal(disconnected.status, 'DISCONNECTED');
});

test('canonical output status normalization covers all 6 requested destination states', () => {
  assert.deepEqual(ALL_CANONICAL_OUTPUT_STATUSES, [
    'DISCONNECTED',
    'CONNECTING',
    'LIVE',
    'RECONNECTING',
    'FAILED',
    'ENDED',
  ]);
  assert.equal(normalizeDestinationStatus('IDLE'), 'DISCONNECTED');
  assert.equal(normalizeDestinationStatus('VALIDATING'), 'CONNECTING');
  assert.equal(normalizeDestinationStatus('UNSUPPORTED_IN_BROWSER'), 'FAILED');
  assert.equal(normalizeDestinationStatus('RECONNECTING'), 'RECONNECTING');
  assert.equal(normalizeDestinationStatus('LIVE'), 'LIVE');
  assert.equal(normalizeDestinationStatus('ENDED'), 'ENDED');
});
