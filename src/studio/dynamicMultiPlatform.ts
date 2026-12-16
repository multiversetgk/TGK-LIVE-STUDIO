import {
  DestinationConnectionState,
  LowLatencyConfig,
  LowLatencyMode,
  OutputOrientation,
  PipelineAllocation,
  StreamDestination,
  evaluateOutputCapacity,
  validateDestinationUrl,
} from './studioEngine';

export type ThermalCondition = 'NOMINAL' | 'MODERATE' | 'SEVERE' | 'CRITICAL';

export type DynamicCapacityLevel = 'OPTIMAL' | 'MODERATE' | 'HIGH_LOAD' | 'OVERLOADED';

export type CanonicalOutputStatus =
  | 'DISCONNECTED'
  | 'CONNECTING'
  | 'LIVE'
  | 'RECONNECTING'
  | 'FAILED'
  | 'ENDED';

export const ALL_CANONICAL_OUTPUT_STATUSES: ReadonlyArray<CanonicalOutputStatus> = [
  'DISCONNECTED',
  'CONNECTING',
  'LIVE',
  'RECONNECTING',
  'FAILED',
  'ENDED',
];

export interface ResolutionOption {
  id: '1080p' | '720p' | '540p';
  label: string;
  width: number;
  height: number;
}

export const RESOLUTION_OPTIONS_BY_ORIENTATION: Record<
  OutputOrientation,
  ReadonlyArray<ResolutionOption>
> = {
  LANDSCAPE_16_9: [
    { id: '1080p', label: '1920×1080 (1080p)', width: 1920, height: 1080 },
    { id: '720p', label: '1280×720 (720p)', width: 1280, height: 720 },
    { id: '540p', label: '960×540 (540p)', width: 960, height: 540 },
  ],
  PORTRAIT_9_16: [
    { id: '1080p', label: '1080×1920 (1080p)', width: 1080, height: 1920 },
    { id: '720p', label: '720×1280 (720p)', width: 720, height: 1280 },
    { id: '540p', label: '540×960 (540p)', width: 540, height: 960 },
  ],
};

export interface DynamicCapacityReport {
  level: DynamicCapacityLevel;
  maxHardwareEncoders: number;
  requiredEncoders: number;
  encoderExhausted: boolean;
  encoderUtilizationPercent: number;
  utilizationBarWidthClass: string;
  totalBandwidthKbps: number;
  uploadBandwidthCeilingKbps: number;
  bandwidthUtilizationPercent: number;
  thermalCondition: ThermalCondition;
  thermalHeadroomPercent: number;
  totalDroppedFrames: number;
  sharedGroupCount: number;
  pipelines: PipelineAllocation[];
  warnings: string[];
}

export interface BrowserStartAttemptResult {
  status: Exclude<CanonicalOutputStatus, 'LIVE'>;
  detail: string;
  errorReport: string | null;
}

export function normalizeDestinationStatus(
  status: DestinationConnectionState,
): CanonicalOutputStatus {
  switch (status) {
    case 'IDLE':
    case 'DISCONNECTED':
      return 'DISCONNECTED';
    case 'VALIDATING':
    case 'CONNECTING':
      return 'CONNECTING';
    case 'LIVE':
      return 'LIVE';
    case 'RECONNECTING':
      return 'RECONNECTING';
    case 'ENDED':
      return 'ENDED';
    case 'FAILED':
    case 'UNSUPPORTED_IN_BROWSER':
    case 'ERROR':
      return 'FAILED';
  }
}

export function thermalConditionToHeadroom(condition: ThermalCondition): number {
  switch (condition) {
    case 'NOMINAL':
      return 100;
    case 'MODERATE':
      return 65;
    case 'SEVERE':
      return 30;
    case 'CRITICAL':
      return 10;
  }
}

export function percentToTailwindWidthClass(percent: number): string {
  const clamped = Math.max(0, Math.min(100, Math.round(percent)));
  if (clamped <= 0) return 'w-0';
  if (clamped <= 17) return 'w-1/6';
  if (clamped <= 25) return 'w-1/4';
  if (clamped <= 34) return 'w-1/3';
  if (clamped <= 50) return 'w-1/2';
  if (clamped <= 67) return 'w-2/3';
  if (clamped <= 75) return 'w-3/4';
  if (clamped <= 85) return 'w-5/6';
  return 'w-full';
}

/**
 * Canonical 4-platform mixed orientation example:
 * - YouTube A (Landscape 16:9, 1080p60) + Facebook Page (Landscape 16:9, 1080p60) -> Shared Encoder #1
 * - YouTube B (Portrait 9:16, 1080x1920@30) + Custom RTMP (Portrait 9:16, 1080x1920@30) -> Shared Encoder #2
 * Total: 4 simultaneous platform outputs packed into 2 hardware MediaCodec encoders.
 */
const defaultLowLatencyConfig = (rtmpUrl: string): LowLatencyConfig => ({
  mode: 'OFF' as LowLatencyMode,
  fallbackToRtmp: true,
  rtmpUrl,
});

export function createFourPlatformMixedPreset(): StreamDestination[] {
  return [
    {
      id: 'yt-a-landscape',
      platform: 'YOUTUBE',
      accountLabel: 'YouTube Account A · Main Gaming',
      label: 'YouTube A · Landscape 16:9',
      rtmpUrl: 'rtmps://a.rtmp.youtube.com/live2',
      streamKeySet: true,
      orientation: 'LANDSCAPE_16_9',
      width: 1920,
      height: 1080,
      fps: 60,
      bitrateKbps: 6000,
      lowLatencyConfig: defaultLowLatencyConfig('rtmps://a.rtmp.youtube.com/live2'),
      selected: true,
      status: 'DISCONNECTED',
      statusDetail: 'Ready · Shares 16:9 1080p60 encoder with Facebook Page',
      droppedFrames: 0,
      measuredBandwidthKbps: 0,
    },
    {
      id: 'yt-b-portrait',
      platform: 'YOUTUBE',
      accountLabel: 'YouTube Account B · Vertical Shorts',
      label: 'YouTube B · Portrait 9:16',
      rtmpUrl: 'rtmps://a.rtmp.youtube.com/live2',
      streamKeySet: true,
      orientation: 'PORTRAIT_9_16',
      width: 1080,
      height: 1920,
      fps: 30,
      bitrateKbps: 4200,
      lowLatencyConfig: defaultLowLatencyConfig('rtmps://a.rtmp.youtube.com/live2'),
      selected: true,
      status: 'DISCONNECTED',
      statusDetail: 'Ready · Shares 9:16 1080p30 encoder with Custom RTMP',
      droppedFrames: 0,
      measuredBandwidthKbps: 0,
    },
    {
      id: 'fb-page-landscape',
      platform: 'FACEBOOK_LIVE',
      accountLabel: 'Facebook Page · TGK Gaming Live',
      label: 'Facebook Page · Landscape 16:9',
      rtmpUrl: 'rtmps://live-api-s.facebook.com:443/rtmp/',
      streamKeySet: true,
      orientation: 'LANDSCAPE_16_9',
      width: 1920,
      height: 1080,
      fps: 60,
      bitrateKbps: 6000,
      lowLatencyConfig: defaultLowLatencyConfig('rtmps://live-api-s.facebook.com:443/rtmp/'),
      selected: true,
      status: 'DISCONNECTED',
      statusDetail: 'Ready · Shares 16:9 1080p60 encoder with YouTube A',
      droppedFrames: 0,
      measuredBandwidthKbps: 0,
    },
    {
      id: 'rtmp-portrait',
      platform: 'CUSTOM_RTMP',
      accountLabel: 'Custom RTMP · Vertical Relay',
      label: 'Custom RTMP · Portrait 9:16',
      rtmpUrl: 'rtmps://ingest.vertical-relay.example:443/live',
      streamKeySet: true,
      orientation: 'PORTRAIT_9_16',
      width: 1080,
      height: 1920,
      fps: 30,
      bitrateKbps: 4200,
      lowLatencyConfig: defaultLowLatencyConfig('rtmps://ingest.vertical-relay.example:443/live'),
      selected: true,
      status: 'DISCONNECTED',
      statusDetail: 'Ready · Shares 9:16 1080p30 encoder with YouTube B',
      droppedFrames: 0,
      measuredBandwidthKbps: 0,
    },
  ];
}

export function evaluateDynamicMultiPlatformCapacity(params: {
  destinations: ReadonlyArray<StreamDestination>;
  maxHardwareEncoders: number;
  uploadBandwidthCeilingKbps: number;
  thermalCondition: ThermalCondition;
}): DynamicCapacityReport {
  const base = evaluateOutputCapacity(params.destinations, params.maxHardwareEncoders);
  const selected = params.destinations.filter((d) => d.selected);
  const totalDroppedFrames = selected.reduce((sum, d) => sum + Math.max(0, d.droppedFrames), 0);
  const thermalHeadroomPercent = thermalConditionToHeadroom(params.thermalCondition);
  const encoderExhausted = !base.withinLimit;

  const encoderUtilizationPercent =
    params.maxHardwareEncoders > 0
      ? Math.round((base.requiredEncoders / params.maxHardwareEncoders) * 100)
      : 100;

  const bandwidthUtilizationPercent =
    params.uploadBandwidthCeilingKbps > 0
      ? Math.round((base.totalBandwidthKbps / params.uploadBandwidthCeilingKbps) * 100)
      : 0;

  const warnings: string[] = [];
  if (encoderExhausted) {
    warnings.push(
      `MediaCodec hardware encoder exhaustion: ${base.requiredEncoders} unique profiles requested across a ${params.maxHardwareEncoders}-encoder device ceiling. Align resolution, FPS, and bitrate across same-orientation outputs to share encoded packets.`,
    );
  }
  if (params.thermalCondition === 'CRITICAL') {
    warnings.push(
      'CRITICAL thermal status (10% headroom): Android ThermalStatusListener blocks allocating additional hardware encoders.',
    );
  } else if (params.thermalCondition === 'SEVERE') {
    warnings.push(
      'SEVERE thermal load (30% headroom): Step secondary destinations to 720p30 or consolidate profiles.',
    );
  }
  if (
    params.uploadBandwidthCeilingKbps > 0 &&
    base.totalBandwidthKbps > params.uploadBandwidthCeilingKbps
  ) {
    warnings.push(
      `Aggregate uplink (${(base.totalBandwidthKbps / 1000).toFixed(1)} Mbps) exceeds available upload ceiling (${(params.uploadBandwidthCeilingKbps / 1000).toFixed(1)} Mbps).`,
    );
  } else if (bandwidthUtilizationPercent >= 85) {
    warnings.push(
      `Uplink utilization is ${bandwidthUtilizationPercent}% (${(base.totalBandwidthKbps / 1000).toFixed(1)} / ${(params.uploadBandwidthCeilingKbps / 1000).toFixed(1)} Mbps).`,
    );
  }
  if (totalDroppedFrames >= 60) {
    warnings.push(
      `High dropped frames detected (${totalDroppedFrames} frames across active outputs).`,
    );
  } else if (totalDroppedFrames > 0) {
    warnings.push(`${totalDroppedFrames} dropped frame(s) recorded across active outputs.`);
  }

  let level: DynamicCapacityLevel = 'OPTIMAL';
  if (
    encoderExhausted ||
    params.thermalCondition === 'CRITICAL' ||
    (params.uploadBandwidthCeilingKbps > 0 &&
      base.totalBandwidthKbps > params.uploadBandwidthCeilingKbps) ||
    totalDroppedFrames >= 60
  ) {
    level = 'OVERLOADED';
  } else if (
    params.thermalCondition === 'SEVERE' ||
    encoderUtilizationPercent >= 100 ||
    bandwidthUtilizationPercent >= 85 ||
    totalDroppedFrames >= 15
  ) {
    level = 'HIGH_LOAD';
  } else if (
    params.thermalCondition === 'MODERATE' ||
    encoderUtilizationPercent >= 50 ||
    bandwidthUtilizationPercent >= 50
  ) {
    level = 'MODERATE';
  }

  const peakUtilization = Math.max(
    encoderUtilizationPercent,
    bandwidthUtilizationPercent,
    100 - thermalHeadroomPercent,
  );

  return {
    level,
    maxHardwareEncoders: params.maxHardwareEncoders,
    requiredEncoders: base.requiredEncoders,
    encoderExhausted,
    encoderUtilizationPercent,
    utilizationBarWidthClass: percentToTailwindWidthClass(peakUtilization),
    totalBandwidthKbps: base.totalBandwidthKbps,
    uploadBandwidthCeilingKbps: params.uploadBandwidthCeilingKbps,
    bandwidthUtilizationPercent,
    thermalCondition: params.thermalCondition,
    thermalHeadroomPercent,
    totalDroppedFrames,
    sharedGroupCount: base.pipelines.filter((p) => p.shared).length,
    pipelines: base.pipelines,
    warnings,
  };
}

/**
 * Validates starting an individual destination in the browser preview.
 * NEVER fabricates a LIVE status — returns FAILED with the exact validation,
 * hardware capacity, thermal, or browser-RTMP transport reason.
 */
export function attemptBrowserDestinationStart(
  destination: StreamDestination,
  allDestinations: ReadonlyArray<StreamDestination>,
  maxHardwareEncoders: number,
  thermalCondition: ThermalCondition,
): BrowserStartAttemptResult {
  const urlCheck = validateDestinationUrl(destination.platform, destination.rtmpUrl);
  if (!urlCheck.valid) {
    const msg = urlCheck.reason ?? 'Invalid RTMP/RTMPS ingest URL.';
    return {
      status: 'FAILED',
      detail: `URL validation failed: ${msg}`,
      errorReport: msg,
    };
  }

  if (!destination.streamKeySet) {
    const msg = 'Missing stream key (must be encrypted in Android Keystore before connecting).';
    return {
      status: 'FAILED',
      detail: 'Stream key required in Android Keystore',
      errorReport: msg,
    };
  }

  const withTargetSelected = allDestinations.map((d) =>
    d.id === destination.id ? { ...d, selected: true } : d,
  );
  const cap = evaluateOutputCapacity(withTargetSelected, maxHardwareEncoders);
  if (!cap.withinLimit) {
    const msg = `HARDWARE_ENCODER_LIMIT_REACHED: Needs ${cap.requiredEncoders} encoders, device allows ${maxHardwareEncoders}. Match an active profile to share packets.`;
    return {
      status: 'FAILED',
      detail: 'Blocked by MediaCodec hardware encoder limit',
      errorReport: msg,
    };
  }

  if (thermalCondition === 'CRITICAL') {
    const msg = 'THERMAL_OVERLOAD_PROTECTION: Device thermal status is CRITICAL; encoder start blocked.';
    return {
      status: 'FAILED',
      detail: 'Blocked by thermal protection',
      errorReport: msg,
    };
  }

  const assignedPipeline = cap.pipelines.find((p) => p.destinationIds.includes(destination.id));
  const encoderTag = assignedPipeline?.shared
    ? `Shared MediaCodec (${assignedPipeline.destinationIds.length} outputs)`
    : 'Dedicated MediaCodec';

  return {
    status: 'FAILED',
    detail: `Preflight OK (${encoderTag}) · Browser cannot open raw RTMP/RTMPS sockets`,
    errorReport: `Preflight validated (${encoderTag}), but browsers cannot open raw TCP/TLS RTMP sockets. Run the native Android APK (:core-network RtmpSocketTransport) to establish a real LIVE stream.`,
  };
}

export function endDestinationBroadcast(): {
  status: 'ENDED';
  detail: string;
} {
  return {
    status: 'ENDED',
    detail: 'Broadcast session ended cleanly · Encoder reference released',
  };
}

export function disconnectDestination(): {
  status: 'DISCONNECTED';
  detail: string;
} {
  return {
    status: 'DISCONNECTED',
    detail: 'Disconnected · Ready for next broadcast session',
  };
}
