export interface ValidationResult {
  valid: boolean;
  code: string | null;
  reason: string | null;
}

const CONTROL_CHAR_PATTERN = /[\r\n\u0000-\u001f\u007f]/;

export function isPrivateOrMetadataHost(host: string): boolean {
  const normalized = host.trim().toLowerCase();
  if (
    !normalized ||
    normalized === 'localhost' ||
    normalized === '127.0.0.1' ||
    normalized === '::1' ||
    normalized === '0.0.0.0' ||
    normalized === '169.254.169.254' ||
    normalized === 'metadata.google.internal' ||
    normalized.endsWith('.local') ||
    normalized.endsWith('.internal')
  ) {
    return true;
  }

  const ipv4 = normalized.split('.');
  if (ipv4.length === 4 && ipv4.every((part) => /^\d+$/.test(part) && Number(part) <= 255)) {
    const [a, b] = ipv4.map(Number);
    if (a === 10 || a === 127 || a === 0) return true;
    if (a === 169 && b === 254) return true;
    if (a === 192 && b === 168) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
  }
  return false;
}

export function validateSecureIngestUrl(
  rawUrl: string,
  options: { requireTls?: boolean } = {},
): ValidationResult {
  const trimmed = rawUrl.trim();
  if (!trimmed || trimmed.length > 512 || CONTROL_CHAR_PATTERN.test(trimmed)) {
    return {
      valid: false,
      code: 'INVALID_RTMP_URL_FORMAT',
      reason: 'Ingest URL is empty, too long, or contains illegal control characters.',
    };
  }

  let parsed: URL;
  try {
    parsed = new URL(trimmed);
  } catch {
    return {
      valid: false,
      code: 'MALFORMED_RTMP_URI',
      reason: 'Ingest URL is not a valid URI.',
    };
  }

  const scheme = parsed.protocol.toLowerCase();
  if (options.requireTls && scheme !== 'rtmps:') {
    return {
      valid: false,
      code: 'RTMPS_REQUIRED',
      reason: 'Encrypted rtmps:// transport is required for this platform.',
    };
  }
  if (scheme !== 'rtmp:' && scheme !== 'rtmps:') {
    return {
      valid: false,
      code: 'INVALID_RTMP_SCHEME',
      reason: 'Ingest URL must begin with rtmp:// or rtmps://.',
    };
  }

  if (isPrivateOrMetadataHost(parsed.hostname)) {
    return {
      valid: false,
      code: 'SSRF_PRIVATE_HOST_BLOCKED',
      reason: 'Loopback, link-local metadata, and private RFC1918 ingest hosts are blocked.',
    };
  }

  return { valid: true, code: null, reason: null };
}

export function validateHttpsApiRequest(
  rawUrl: string,
  allowedHosts: ReadonlyArray<string>,
  payloadBytes = 0,
  maxPayloadBytes = 2 * 1024 * 1024,
): ValidationResult {
  if (payloadBytes > maxPayloadBytes) {
    return {
      valid: false,
      code: 'PAYLOAD_TOO_LARGE',
      reason: `Payload (${payloadBytes} bytes) exceeds ${maxPayloadBytes} byte cap.`,
    };
  }
  if (!rawUrl.trim() || CONTROL_CHAR_PATTERN.test(rawUrl)) {
    return {
      valid: false,
      code: 'INVALID_API_URL',
      reason: 'API URL is empty or contains illegal characters.',
    };
  }
  let parsed: URL;
  try {
    parsed = new URL(rawUrl);
  } catch {
    return { valid: false, code: 'MALFORMED_API_URI', reason: 'API URL could not be parsed.' };
  }

  if (parsed.protocol.toLowerCase() !== 'https:') {
    return { valid: false, code: 'HTTPS_REQUIRED', reason: 'Production API calls require HTTPS.' };
  }
  if (isPrivateOrMetadataHost(parsed.hostname)) {
    return {
      valid: false,
      code: 'SSRF_API_HOST_BLOCKED',
      reason: 'Private/loopback/metadata API hosts are blocked.',
    };
  }
  const host = parsed.hostname.toLowerCase();
  if (
    allowedHosts.length > 0 &&
    !allowedHosts.some((a) => host === a.toLowerCase() || host.endsWith(`.${a.toLowerCase()}`))
  ) {
    return {
      valid: false,
      code: 'UNTRUSTED_API_HOST',
      reason: `API host '${host}' is not on the authorized allowlist.`,
    };
  }
  return { valid: true, code: null, reason: null };
}

export function scrubSensitiveLogLine(raw: string): string {
  return raw
    .replace(/(rtmps?:\/\/[^/\s]+\/[^/\s]+\/)([^\s?&#]+)/gi, '$1[REDACTED_STREAM_KEY]')
    .replace(/(Bearer\s+)([A-Za-z0-9\-._~+/]+=*)/gi, '$1[REDACTED_TOKEN]')
    .replace(
      /([?&](?:access_token|refresh_token|id_token|client_secret|stream_key|key)=)([^&\s]+)/gi,
      '$1[REDACTED]',
    )
    .replace(
      /("(?:access_token|refresh_token|client_secret|streamKey|purchaseToken)"\s*:\s*")([^"]+)(")/gi,
      '$1[REDACTED]$3',
    );
}

export interface BackendEntitlementVerdict {
  entitled: boolean;
  verifiedByBackend: boolean;
  serverSignaturePresent: boolean;
  expiresAtEpochMs: number;
}

export function isBackendEntitlementTrustworthy(
  verdict: BackendEntitlementVerdict,
  nowEpochMs: number,
): boolean {
  return (
    verdict.entitled &&
    verdict.verifiedByBackend &&
    verdict.serverSignaturePresent &&
    verdict.expiresAtEpochMs > nowEpochMs
  );
}

export class PerHostRateLimiter {
  private readonly buckets = new Map<string, { tokens: number; lastMs: number }>();

  constructor(
    private readonly capacity: number,
    private readonly refillPerSec: number,
    private readonly nowMs: () => number = () => Date.now(),
  ) {}

  tryAcquire(host: string): boolean {
    const key = host.toLowerCase();
    const now = this.nowMs();
    const current = this.buckets.get(key) ?? { tokens: this.capacity, lastMs: now };
    const elapsedSec = Math.max(0, (now - current.lastMs) / 1000);
    const refilled = Math.min(this.capacity, current.tokens + elapsedSec * this.refillPerSec);

    if (refilled >= 1) {
      this.buckets.set(key, { tokens: refilled - 1, lastMs: now });
      return true;
    }
    this.buckets.set(key, { tokens: refilled, lastMs: now });
    return false;
  }
}

export type ReliabilityDirectiveAction =
  | 'NONE'
  | 'STEP_DOWN_BITRATE_25_PERCENT'
  | 'STEP_DOWN_RESOLUTION_AND_FPS'
  | 'TRIM_OVERLAY_AND_PREVIEW_CACHES'
  | 'PAUSE_AND_AWAIT_NETWORK_RECOVERY'
  | 'TRIGGER_OUTPUT_RECONNECT'
  | 'FALLBACK_TO_INTERNAL_MIC_AND_DISABLE_MONITORING'
  | 'GRACEFUL_BROADCAST_SHUTDOWN';

export function evaluateDeviceReliabilityAction(input: {
  thermal: 'NOMINAL' | 'LIGHT' | 'MODERATE' | 'SEVERE' | 'CRITICAL';
  batteryPercent: number;
  isCharging: boolean;
  batteryTempC: number;
  memoryPressure: 'NORMAL' | 'LOW' | 'CRITICAL';
  networkLost: boolean;
  networkJustRestored: boolean;
  externalAudioDisconnected: boolean;
}): ReliabilityDirectiveAction {
  if (
    input.thermal === 'CRITICAL' ||
    input.batteryTempC >= 48 ||
    (!input.isCharging && input.batteryPercent <= 5)
  ) {
    return 'GRACEFUL_BROADCAST_SHUTDOWN';
  }
  if (input.networkLost) return 'PAUSE_AND_AWAIT_NETWORK_RECOVERY';
  if (input.networkJustRestored) return 'TRIGGER_OUTPUT_RECONNECT';
  if (input.externalAudioDisconnected) return 'FALLBACK_TO_INTERNAL_MIC_AND_DISABLE_MONITORING';
  if (input.thermal === 'SEVERE') return 'STEP_DOWN_RESOLUTION_AND_FPS';
  if (input.memoryPressure === 'CRITICAL' || input.memoryPressure === 'LOW') {
    return 'TRIM_OVERLAY_AND_PREVIEW_CACHES';
  }
  if (input.thermal === 'MODERATE' || (!input.isCharging && input.batteryPercent <= 10)) {
    return 'STEP_DOWN_BITRATE_25_PERCENT';
  }
  return 'NONE';
}
