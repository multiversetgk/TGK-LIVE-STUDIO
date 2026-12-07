import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import {
  PerHostRateLimiter,
  evaluateDeviceReliabilityAction,
  isBackendEntitlementTrustworthy,
  scrubSensitiveLogLine,
  validateHttpsApiRequest,
  validateSecureIngestUrl,
} from './productionSecurity.ts';

describe('TGK STUDIO Production Security Hardening', () => {
  it('blocks SSRF private/loopback/metadata ingest URLs and enforces RTMPS when required', () => {
    assert.equal(validateSecureIngestUrl('rtmp://127.0.0.1/live').code, 'SSRF_PRIVATE_HOST_BLOCKED');
    assert.equal(
      validateSecureIngestUrl('rtmp://169.254.169.254/latest/meta-data').code,
      'SSRF_PRIVATE_HOST_BLOCKED',
    );
    assert.equal(
      validateSecureIngestUrl('rtmp://192.168.0.50/live').code,
      'SSRF_PRIVATE_HOST_BLOCKED',
    );
    assert.equal(
      validateSecureIngestUrl('rtmp://live-api-s.facebook.com:443/rtmp/', { requireTls: true }).code,
      'RTMPS_REQUIRED',
    );
    assert.equal(
      validateSecureIngestUrl('rtmps://live-api-s.facebook.com:443/rtmp/', { requireTls: true })
        .valid,
      true,
    );
  });

  it('validates HTTPS API allowlist and payload size ceiling', () => {
    const allowlist = ['googleapis.com', 'graph.facebook.com'];
    assert.equal(
      validateHttpsApiRequest('http://www.googleapis.com/youtube/v3/live', allowlist).code,
      'HTTPS_REQUIRED',
    );
    assert.equal(
      validateHttpsApiRequest('https://evil.example.net/steal', allowlist).code,
      'UNTRUSTED_API_HOST',
    );
    assert.equal(
      validateHttpsApiRequest(
        'https://www.googleapis.com/youtube/v3/liveBroadcasts',
        allowlist,
        5 * 1024 * 1024,
      ).code,
      'PAYLOAD_TOO_LARGE',
    );
    assert.equal(
      validateHttpsApiRequest('https://www.googleapis.com/youtube/v3/liveBroadcasts', allowlist)
        .valid,
      true,
    );
  });

  it('enforces per-host token bucket rate limiting and refills over time', () => {
    let clockMs = 10_000;
    const limiter = new PerHostRateLimiter(2, 1, () => clockMs);

    assert.equal(limiter.tryAcquire('googleapis.com'), true);
    assert.equal(limiter.tryAcquire('googleapis.com'), true);
    assert.equal(limiter.tryAcquire('googleapis.com'), false);

    // Different host has its own isolated bucket
    assert.equal(limiter.tryAcquire('graph.facebook.com'), true);

    // After 1 second, 1 token refills
    clockMs += 1000;
    assert.equal(limiter.tryAcquire('googleapis.com'), true);
  });

  it('scrubs RTMP stream keys, Bearer tokens, refresh tokens, and purchase tokens from logs', () => {
    const raw =
      'Push failed rtmps://a.rtmp.youtube.com/live2/secret-key-42 Authorization: Bearer jwt.abc.def {"purchaseToken":"gp_secret_99","refresh_token":"rt_secret_11"}';
    const clean = scrubSensitiveLogLine(raw);
    assert.equal(clean.includes('secret-key-42'), false);
    assert.equal(clean.includes('jwt.abc.def'), false);
    assert.equal(clean.includes('gp_secret_99'), false);
    assert.equal(clean.includes('rt_secret_11'), false);
    assert.ok(clean.includes('[REDACTED_STREAM_KEY]'));
    assert.ok(clean.includes('[REDACTED_TOKEN]'));
  });

  it('rejects client-only, unsigned, or expired entitlement verdicts (no client-side payment trust)', () => {
    const now = 1_750_000_000_000;
    assert.equal(
      isBackendEntitlementTrustworthy(
        {
          entitled: true,
          verifiedByBackend: false,
          serverSignaturePresent: true,
          expiresAtEpochMs: now + 60_000,
        },
        now,
      ),
      false,
    );
    assert.equal(
      isBackendEntitlementTrustworthy(
        {
          entitled: true,
          verifiedByBackend: true,
          serverSignaturePresent: false,
          expiresAtEpochMs: now + 60_000,
        },
        now,
      ),
      false,
    );
    assert.equal(
      isBackendEntitlementTrustworthy(
        {
          entitled: true,
          verifiedByBackend: true,
          serverSignaturePresent: true,
          expiresAtEpochMs: now + 60_000,
        },
        now,
      ),
      true,
    );
  });
});

describe('TGK STUDIO Production Reliability Coordinator', () => {
  const nominal = {
    thermal: 'NOMINAL' as const,
    batteryPercent: 85,
    isCharging: false,
    batteryTempC: 34,
    memoryPressure: 'NORMAL' as const,
    networkLost: false,
    networkJustRestored: false,
    externalAudioDisconnected: false,
  };

  it('handles thermal protection, critical battery, memory pressure, network recovery, and audio disconnect', () => {
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, thermal: 'MODERATE' }),
      'STEP_DOWN_BITRATE_25_PERCENT',
    );
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, thermal: 'SEVERE' }),
      'STEP_DOWN_RESOLUTION_AND_FPS',
    );
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, thermal: 'CRITICAL' }),
      'GRACEFUL_BROADCAST_SHUTDOWN',
    );
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, batteryPercent: 4, isCharging: false }),
      'GRACEFUL_BROADCAST_SHUTDOWN',
    );
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, batteryTempC: 49 }),
      'GRACEFUL_BROADCAST_SHUTDOWN',
    );
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, memoryPressure: 'CRITICAL' }),
      'TRIM_OVERLAY_AND_PREVIEW_CACHES',
    );
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, networkLost: true }),
      'PAUSE_AND_AWAIT_NETWORK_RECOVERY',
    );
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, networkJustRestored: true }),
      'TRIGGER_OUTPUT_RECONNECT',
    );
    assert.equal(
      evaluateDeviceReliabilityAction({ ...nominal, externalAudioDisconnected: true }),
      'FALLBACK_TO_INTERNAL_MIC_AND_DISABLE_MONITORING',
    );
  });
});
