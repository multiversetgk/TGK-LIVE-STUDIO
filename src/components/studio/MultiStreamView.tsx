import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Cpu,
  KeyRound,
  Layers,
  Play,
  Plus,
  RefreshCw,
  RotateCcw,
  Share2,
  ShieldCheck,
  Square,
  Thermometer,
  Trash2,
  Wifi,
} from 'lucide-react';
import {
  CapacityEvaluation,
  DestinationPlatform,
  INITIAL_PLATFORM_ACCOUNTS,
  LowLatencyConfig,
  LowLatencyMode,
  LlHlsConfig,
  OutputOrientation,
  PlatformAccountConnection,
  SrtConfig,
  StreamDestination,
  StudioScene,
  validateDestinationUrl,
} from '../../studio/studioEngine';
import {
  ALL_CANONICAL_OUTPUT_STATUSES,
  CanonicalOutputStatus,
  RESOLUTION_OPTIONS_BY_ORIENTATION,
  ThermalCondition,
  attemptBrowserDestinationStart,
  createFourPlatformMixedPreset,
  disconnectDestination,
  endDestinationBroadcast,
  evaluateDynamicMultiPlatformCapacity,
  normalizeDestinationStatus,
} from '../../studio/dynamicMultiPlatform';

import {
  OAuthProviderId,
  PlatformAuthStatusSnapshot,
} from '../../studio/platformAuth';
import { PlatformLoginPanel } from './PlatformLoginPanel';

interface MultiStreamViewProps {
  destinations: StreamDestination[];
  capacity: CapacityEvaluation;
  scenes?: StudioScene[];
  maxHardwareEncoders?: number;
  onMaxHardwareEncodersChange?: (count: number) => void;
  onReplaceDestinations?: (next: StreamDestination[]) => void;
  onAddDestination: (dest: StreamDestination) => void;
  onRemoveDestination: (id: string) => void;
  onUpdateDestination: (id: string, patch: Partial<StreamDestination>) => void;
  onStartAllSelected: () => void;
  onRetryDestination: (id: string) => void;
  platformAuth?: PlatformAuthStatusSnapshot;
  authBusyProvider?: OAuthProviderId | null;
  authNotice?: string | null;
  onPlatformLogin?: (provider: OAuthProviderId, scopeMode?: 'basic' | 'live') => void;
  onPlatformDisconnect?: (provider: OAuthProviderId) => void;
  onClearAuthNotice?: () => void;
}

const STATUS_BADGE_STYLES: Record<CanonicalOutputStatus, string> = {
  DISCONNECTED: 'border-[#334155] bg-[#11151E] text-[#94A3B8]',
  CONNECTING: 'border-[#F59E0B]/50 bg-[#F59E0B]/15 text-[#FDE68A]',
  LIVE: 'border-[#10B981]/50 bg-[#10B981]/15 text-[#6EE7B7]',
  RECONNECTING: 'border-[#F59E0B]/50 bg-[#F59E0B]/15 text-[#FCD34D]',
  FAILED: 'border-[#F43F5E]/50 bg-[#F43F5E]/15 text-[#FDA4AF]',
  ENDED: 'border-[#8B5CF6]/50 bg-[#8B5CF6]/15 text-[#DDD6FE]',
};

const CAPACITY_LEVEL_STYLES = {
  OPTIMAL: {
    badge: 'border-[#10B981]/40 bg-[#10B981]/15 text-[#6EE7B7]',
    bar: 'bg-[#10B981]',
    label: 'OPTIMAL',
  },
  MODERATE: {
    badge: 'border-[#00E5FF]/40 bg-[#00E5FF]/15 text-[#00E5FF]',
    bar: 'bg-[#00E5FF]',
    label: 'MODERATE',
  },
  HIGH_LOAD: {
    badge: 'border-[#F59E0B]/40 bg-[#F59E0B]/15 text-[#FDE68A]',
    bar: 'bg-[#F59E0B]',
    label: 'HIGH LOAD',
  },
  OVERLOADED: {
    badge: 'border-[#F43F5E]/50 bg-[#F43F5E]/15 text-[#FDA4AF]',
    bar: 'bg-[#F43F5E]',
    label: 'OVERLOADED',
  },
} as const;

export const MultiStreamView: React.FC<MultiStreamViewProps> = ({
  destinations,
  capacity,
  scenes = [],
  maxHardwareEncoders,
  onMaxHardwareEncodersChange,
  onReplaceDestinations,
  onAddDestination,
  onRemoveDestination,
  onUpdateDestination,
  onStartAllSelected,
  onRetryDestination,
  platformAuth,
  authBusyProvider = null,
  authNotice = null,
  onPlatformLogin,
  onPlatformDisconnect,
  onClearAuthNotice,
}) => {
  const [viewMode, setViewMode] = useState<'outputs' | 'platforms'>('outputs');
  const [platformAccounts, setPlatformAccounts] = useState<PlatformAccountConnection[]>(
    INITIAL_PLATFORM_ACCOUNTS,
  );
  const [platformNotice, setPlatformNotice] = useState<string | null>(null);

  // Dynamic capacity telemetry controls
  const [uploadCeilingKbps, setUploadCeilingKbps] = useState<number>(30000);
  const [thermalCondition, setThermalCondition] = useState<ThermalCondition>('NOMINAL');
  const [errorReportsById, setErrorReportsById] = useState<Record<string, string>>({});

  // Independent 16:9 Landscape and 9:16 Portrait scene composition targets
  const landscapeScenes = useMemo(
    () => scenes.filter((s) => s.orientation === 'LANDSCAPE_16_9'),
    [scenes],
  );
  const portraitScenes = useMemo(
    () => scenes.filter((s) => s.orientation === 'PORTRAIT_9_16'),
    [scenes],
  );
  const [landscapeSceneId, setLandscapeSceneId] = useState<string>(
    landscapeScenes[0]?.id ?? 'sc-gameplay',
  );
  const [portraitSceneId, setPortraitSceneId] = useState<string>(
    portraitScenes[0]?.id ?? 'sc-vertical',
  );

  // Add destination form state
  const [platform, setPlatform] = useState<DestinationPlatform>('YOUTUBE');
  const [label, setLabel] = useState('');
  const [accountLabel, setAccountLabel] = useState('');
  const [rtmpUrl, setRtmpUrl] = useState('rtmps://a.rtmp.youtube.com/live2');
  const [streamKeyInput, setStreamKeyInput] = useState('');
  const [orientation, setOrientation] = useState<OutputOrientation>('LANDSCAPE_16_9');
  const [resolutionId, setResolutionId] = useState<'1080p' | '720p' | '540p'>('1080p');
  const [fps, setFps] = useState<number>(60);
  const [bitrateKbps, setBitrateKbps] = useState<number>(6000);
  const [formError, setFormError] = useState<string | null>(null);

  const effectiveMaxEncoders = maxHardwareEncoders ?? capacity.maxHardwareEncoders;

  const dynamicCapacity = useMemo(
    () =>
      evaluateDynamicMultiPlatformCapacity({
        destinations,
        maxHardwareEncoders: effectiveMaxEncoders,
        uploadBandwidthCeilingKbps: uploadCeilingKbps,
        thermalCondition,
      }),
    [destinations, effectiveMaxEncoders, uploadCeilingKbps, thermalCondition],
  );

  const pipelineAssignmentById = useMemo(() => {
    const map = new Map<string, { index: number; shared: boolean; peerCount: number }>();
    dynamicCapacity.pipelines.forEach((pipe, idx) => {
      pipe.destinationIds.forEach((id) => {
        map.set(id, {
          index: idx + 1,
          shared: pipe.shared,
          peerCount: pipe.destinationIds.length,
        });
      });
    });
    return map;
  }, [dynamicCapacity.pipelines]);

  const landscapeCount = destinations.filter(
    (d) => d.selected && d.orientation === 'LANDSCAPE_16_9',
  ).length;
  const portraitCount = destinations.filter(
    (d) => d.selected && d.orientation === 'PORTRAIT_9_16',
  ).length;

  const handlePlatformChange = (next: DestinationPlatform) => {
    setPlatform(next);
    setFormError(null);
    if (next === 'YOUTUBE') {
      setRtmpUrl('rtmps://a.rtmp.youtube.com/live2');
    } else if (next === 'FACEBOOK_LIVE') {
      setRtmpUrl('rtmps://live-api-s.facebook.com:443/rtmp/');
    } else if (next === 'FUTURE_ADAPTER') {
      setRtmpUrl('rtmps://ingest.partner-adapter.example:443/app');
    } else {
      setRtmpUrl('rtmps://ingest.custom-relay.example:443/live');
    }
  };

  const handleLoadFourPlatformPreset = () => {
    const preset = createFourPlatformMixedPreset();
    setErrorReportsById({});
    if (onReplaceDestinations) {
      onReplaceDestinations(preset);
    } else {
      preset.forEach((dest) => onAddDestination(dest));
    }
  };

  const handleStartSingleDestination = (dest: StreamDestination) => {
    const result = attemptBrowserDestinationStart(
      dest,
      destinations,
      effectiveMaxEncoders,
      thermalCondition,
    );
    onUpdateDestination(dest.id, {
      selected: true,
      status: result.status,
      statusDetail: result.detail,
    });
    setErrorReportsById((prev) => {
      const next = { ...prev };
      if (result.errorReport) {
        next[dest.id] = result.errorReport;
      } else {
        delete next[dest.id];
      }
      return next;
    });
  };

  const handleValidateAllSelectedHere = () => {
    const selected = destinations.filter((d) => d.selected);
    if (selected.length === 0) {
      onStartAllSelected();
      return;
    }
    const nextErrors: Record<string, string> = { ...errorReportsById };
    for (const dest of selected) {
      const result = attemptBrowserDestinationStart(
        dest,
        destinations,
        effectiveMaxEncoders,
        thermalCondition,
      );
      onUpdateDestination(dest.id, {
        status: result.status,
        statusDetail: result.detail,
      });
      if (result.errorReport) {
        nextErrors[dest.id] = result.errorReport;
      }
    }
    setErrorReportsById(nextErrors);
  };

  const handleEndDestination = (dest: StreamDestination) => {
    const ended = endDestinationBroadcast();
    onUpdateDestination(dest.id, {
      status: ended.status,
      statusDetail: ended.detail,
    });
    setErrorReportsById((prev) => {
      const next = { ...prev };
      delete next[dest.id];
      return next;
    });
  };

  const handleDisconnectDestination = (dest: StreamDestination) => {
    const reset = disconnectDestination();
    onUpdateDestination(dest.id, {
      status: reset.status,
      statusDetail: reset.detail,
    });
    setErrorReportsById((prev) => {
      const next = { ...prev };
      delete next[dest.id];
      return next;
    });
  };

  const handleAdd = (e: React.FormEvent) => {
    e.preventDefault();
    const check = validateDestinationUrl(platform, rtmpUrl);
    if (!check.valid) {
      setFormError(check.reason ?? 'Invalid ingest URL.');
      return;
    }
    if (
      (platform === 'CUSTOM_RTMP' || platform === 'FUTURE_ADAPTER') &&
      !streamKeyInput.trim()
    ) {
      setFormError(
        'Stream key is required for RTMP / Future Adapter outputs (encrypted in Android Keystore on device).',
      );
      return;
    }
    const resPreset =
      RESOLUTION_OPTIONS_BY_ORIENTATION[orientation].find((r) => r.id === resolutionId) ??
      RESOLUTION_OPTIONS_BY_ORIENTATION[orientation][0];

    const trimmedLabel = label.trim() || `${platform.replace('_', ' ')} Output`;

    onAddDestination({
      id: `dest-${Date.now()}`,
      platform,
      accountLabel: accountLabel.trim() || `${platform.replace('_', ' ')} Account`,
      label: trimmedLabel,
      rtmpUrl: rtmpUrl.trim(),
      streamKeySet:
        (platform !== 'CUSTOM_RTMP' && platform !== 'FUTURE_ADAPTER') ||
        streamKeyInput.trim().length > 0,
      orientation,
      width: resPreset.width,
      height: resPreset.height,
      fps,
      bitrateKbps,
      lowLatencyConfig: {
        mode: 'OFF',
        fallbackToRtmp: true,
        rtmpUrl: rtmpUrl.trim(),
      },
      selected: true,
      status: 'DISCONNECTED',
      statusDetail: 'Configured for native Android OutputSessionManager',
      droppedFrames: 0,
      measuredBandwidthKbps: 0,
    });
    setLabel('');
    setAccountLabel('');
    setStreamKeyInput('');
    setFormError(null);
  };

  const handleRevokeAccount = (id: string) => {
    setPlatformAccounts((prev) =>
      prev.map((a) =>
        a.id === id
          ? {
              ...a,
              authState: 'REVOKED',
              grantedScopes: [],
              eligibilityNotes: ['Credentials purged from Android Keystore. Re-authorize on device.'],
            }
          : a,
      ),
    );
    setPlatformNotice('Account marked revoked and Keystore alias cleared.');
  };

  const levelStyle = CAPACITY_LEVEL_STYLES[dynamicCapacity.level];

  return (
    <div className="space-y-6">
      {/* Dynamic Capacity Indicator & Multi-Platform Control Header */}
      <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-4">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <div className="flex flex-wrap items-center gap-2.5">
              <h1 className="text-lg font-semibold text-white">
                Dynamic Multi-Platform Broadcasting
              </h1>
              <span
                className={`inline-flex items-center gap-1.5 rounded-md border px-2.5 py-0.5 font-mono text-[11px] font-semibold ${levelStyle.badge}`}
              >
                <Cpu className="h-3 w-3" />
                <span>CAPACITY: {levelStyle.label}</span>
              </span>
            </div>
            <p className="mt-1 text-xs text-[#94A3B8]">
              Compatible profiles share ONE MediaCodec hardware encoder and fan out packets with zero
              duplicate encoding. Independent 16:9 &amp; 9:16 scenes allocate separate EGL surfaces
              within device limits.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2.5">
            <div className="inline-flex rounded-lg border border-[#262F42] bg-[#11151E] p-1">
              <button
                type="button"
                onClick={() => setViewMode('outputs')}
                className={`rounded-md px-3 py-1.5 text-xs font-semibold cursor-pointer ${
                  viewMode === 'outputs'
                    ? 'bg-[#287BFF] text-white'
                    : 'text-[#94A3B8] hover:text-white'
                }`}
              >
                Output Pipelines
              </button>
              <button
                type="button"
                onClick={() => setViewMode('platforms')}
                className={`rounded-md px-3 py-1.5 text-xs font-semibold cursor-pointer ${
                  viewMode === 'platforms'
                    ? 'bg-[#287BFF] text-white'
                    : 'text-[#94A3B8] hover:text-white'
                }`}
              >
                Connected Platforms
              </button>
            </div>
            <button
              type="button"
              onClick={handleLoadFourPlatformPreset}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#00E5FF]/40 bg-[#00E5FF]/10 px-3 py-2 text-xs font-semibold text-[#00E5FF] hover:bg-[#00E5FF]/20 cursor-pointer"
            >
              <Layers className="h-3.5 w-3.5" />
              <span>Load 4-Platform Mixed Example</span>
            </button>
            <button
              type="button"
              onClick={handleValidateAllSelectedHere}
              className="inline-flex items-center gap-1.5 rounded-lg bg-[#287BFF] px-3.5 py-2 text-xs font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
            >
              <Share2 className="h-3.5 w-3.5" />
              <span>
                Test Start Selected ({destinations.filter((d) => d.selected).length})
              </span>
            </button>
          </div>
        </div>

        {/* Dynamic Capacity Utilization Meter */}
        <div className="space-y-2 border-t border-[#262F42] pt-4">
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
            <span className="font-medium text-[#CBD5E1]">
              Dynamic Capacity Indicator (MediaCodec · Bandwidth · Thermal · Dropped Frames)
            </span>
            <span className="font-mono text-[11px] text-[#94A3B8] tabular-nums">
              Encoders {dynamicCapacity.encoderUtilizationPercent}% · Uplink{' '}
              {dynamicCapacity.bandwidthUtilizationPercent}% · Thermal Headroom{' '}
              {dynamicCapacity.thermalHeadroomPercent}%
            </span>
          </div>
          <div className="h-2 w-full overflow-hidden rounded-full bg-[#11151E] border border-[#232B3D]">
            <div
              className={`h-full rounded-full transition-all duration-300 ${levelStyle.bar} ${dynamicCapacity.utilizationBarWidthClass}`}
            />
          </div>
        </div>

        {/* 4 Telemetry & Constraint Cards */}
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3">
            <div className="flex items-center justify-between text-xs text-[#94A3B8]">
              <span>MediaCodec HW Encoders</span>
              {onMaxHardwareEncodersChange && (
                <select
                  aria-label="Simulated device hardware encoder ceiling"
                  value={effectiveMaxEncoders}
                  onChange={(e) => onMaxHardwareEncodersChange(Number(e.target.value))}
                  className="rounded border border-[#2B354B] bg-[#181D28] px-1.5 py-0.5 font-mono text-[11px] text-[#00E5FF]"
                >
                  <option value={1}>1 HW</option>
                  <option value={2}>2 HW</option>
                  <option value={3}>3 HW</option>
                  <option value={4}>4 HW</option>
                </select>
              )}
            </div>
            <div
              className={`mt-1 font-mono text-base font-semibold tabular-nums ${
                dynamicCapacity.encoderExhausted ? 'text-[#FDA4AF]' : 'text-white'
              }`}
            >
              {dynamicCapacity.requiredEncoders} / {dynamicCapacity.maxHardwareEncoders} Encoders
            </div>
            <div className="mt-0.5 font-mono text-[11px] text-[#00E5FF]">
              {dynamicCapacity.sharedGroupCount} shared packet group(s) ·{' '}
              {destinations.filter((d) => d.selected).length} output(s)
            </div>
          </div>

          <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3">
            <div className="flex items-center justify-between text-xs text-[#94A3B8]">
              <span>Uplink vs Ceiling</span>
              <select
                aria-label="Available upload bandwidth ceiling"
                value={uploadCeilingKbps}
                onChange={(e) => setUploadCeilingKbps(Number(e.target.value))}
                className="rounded border border-[#2B354B] bg-[#181D28] px-1.5 py-0.5 font-mono text-[11px] text-[#CBD5E1]"
              >
                <option value={10000}>10 Mbps</option>
                <option value={20000}>20 Mbps</option>
                <option value={30000}>30 Mbps</option>
                <option value={50000}>50 Mbps</option>
              </select>
            </div>
            <div
              className={`mt-1 font-mono text-base font-semibold tabular-nums ${
                dynamicCapacity.bandwidthUtilizationPercent > 100
                  ? 'text-[#FDA4AF]'
                  : 'text-white'
              }`}
            >
              {(dynamicCapacity.totalBandwidthKbps / 1000).toFixed(1)} /{' '}
              {(uploadCeilingKbps / 1000).toFixed(0)} Mbps
            </div>
            <div className="mt-0.5 font-mono text-[11px] text-[#94A3B8]">
              {dynamicCapacity.bandwidthUtilizationPercent}% uplink utilization
            </div>
          </div>

          <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3">
            <div className="flex items-center justify-between text-xs text-[#94A3B8]">
              <span className="inline-flex items-center gap-1">
                <Thermometer className="h-3 w-3 text-[#00E5FF]" />
                <span>Thermal Status</span>
              </span>
              <select
                aria-label="Device thermal status"
                value={thermalCondition}
                onChange={(e) => setThermalCondition(e.target.value as ThermalCondition)}
                className="rounded border border-[#2B354B] bg-[#181D28] px-1.5 py-0.5 font-mono text-[11px] text-[#CBD5E1]"
              >
                <option value="NOMINAL">NOMINAL</option>
                <option value="MODERATE">MODERATE</option>
                <option value="SEVERE">SEVERE</option>
                <option value="CRITICAL">CRITICAL</option>
              </select>
            </div>
            <div
              className={`mt-1 font-mono text-base font-semibold tabular-nums ${
                thermalCondition === 'CRITICAL'
                  ? 'text-[#FDA4AF]'
                  : thermalCondition === 'SEVERE'
                    ? 'text-[#FDE68A]'
                    : 'text-white'
              }`}
            >
              {thermalCondition} · {dynamicCapacity.thermalHeadroomPercent}%
            </div>
            <div className="mt-0.5 font-mono text-[11px] text-[#94A3B8]">
              Android PowerManager headroom
            </div>
          </div>

          <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3">
            <div className="text-xs text-[#94A3B8]">Dropped Frames (Aggregate)</div>
            <div
              className={`mt-1 font-mono text-base font-semibold tabular-nums ${
                dynamicCapacity.totalDroppedFrames > 0 ? 'text-[#FDE68A]' : 'text-white'
              }`}
            >
              {dynamicCapacity.totalDroppedFrames} frames
            </div>
            <div className="mt-0.5 font-mono text-[11px] text-[#94A3B8]">
              Per-output bounded queue isolation
            </div>
          </div>
        </div>

        {/* Independent Portrait & Landscape Scene Composition */}
        <div className="grid grid-cols-1 gap-3 rounded-lg border border-[#232B3D] bg-[#11151E] p-3.5 md:grid-cols-2">
          <div>
            <div className="flex items-center justify-between text-xs">
              <span className="font-semibold text-white">Landscape 16:9 Scene Composition</span>
              <span className="font-mono text-[11px] text-[#00E5FF]">
                {landscapeCount} active 16:9 output(s)
              </span>
            </div>
            <select
              aria-label="Landscape 16:9 composition scene"
              value={landscapeSceneId}
              onChange={(e) => setLandscapeSceneId(e.target.value)}
              className="mt-1.5 w-full rounded-md border border-[#2B354B] bg-[#181D28] px-2.5 py-1.5 text-xs text-white"
            >
              {(landscapeScenes.length > 0 ? landscapeScenes : scenes).map((scene) => (
                <option key={scene.id} value={scene.id}>
                  {scene.name}
                </option>
              ))}
              {scenes.length === 0 && (
                <option value="sc-gameplay">Gameplay Screen Capture · 16:9</option>
              )}
            </select>
          </div>
          <div>
            <div className="flex items-center justify-between text-xs">
              <span className="font-semibold text-white">Portrait 9:16 Scene Composition</span>
              <span className="font-mono text-[11px] text-[#8B5CF6]">
                {portraitCount} active 9:16 output(s)
              </span>
            </div>
            <select
              aria-label="Portrait 9:16 composition scene"
              value={portraitSceneId}
              onChange={(e) => setPortraitSceneId(e.target.value)}
              className="mt-1.5 w-full rounded-md border border-[#2B354B] bg-[#181D28] px-2.5 py-1.5 text-xs text-white"
            >
              {(portraitScenes.length > 0 ? portraitScenes : scenes).map((scene) => (
                <option key={scene.id} value={scene.id}>
                  {scene.name}
                </option>
              ))}
              {scenes.length === 0 && (
                <option value="sc-vertical">Portrait Vertical · 9:16</option>
              )}
            </select>
          </div>
        </div>

        {/* Dynamic Overload / Capacity Warnings */}
        {dynamicCapacity.warnings.length > 0 && (
          <div className="space-y-2">
            {dynamicCapacity.warnings.map((warn) => (
              <div
                key={warn}
                className={`flex items-start gap-2.5 rounded-lg border p-3 text-xs ${
                  dynamicCapacity.level === 'OVERLOADED'
                    ? 'border-[#F43F5E]/40 bg-[#F43F5E]/10 text-[#FDA4AF]'
                    : 'border-[#F59E0B]/40 bg-[#F59E0B]/10 text-[#FDE68A]'
                }`}
              >
                <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
                <span>{warn}</span>
              </div>
            ))}
          </div>
        )}
      </section>

      {viewMode === 'platforms' ? (
        <section className="space-y-4">
          {platformAuth && onPlatformLogin && onPlatformDisconnect && (
            <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-3">
              <div>
                <h2 className="text-sm font-semibold text-white">
                  Sign in with YouTube &amp; Facebook (Real OAuth 2.0)
                </h2>
                <p className="mt-0.5 text-xs text-[#94A3B8]">
                  Connect your YouTube channel or Facebook Page via official Google &amp; Meta OAuth
                  2.0. Tokens stay on the server—never exposed in browser storage.
                </p>
              </div>
              <PlatformLoginPanel
                authStatus={platformAuth}
                busyProvider={authBusyProvider}
                authNotice={authNotice}
                onLogin={onPlatformLogin}
                onDisconnect={onPlatformDisconnect}
                onClearNotice={onClearAuthNotice}
                defaultGuideOpen
              />
            </div>
          )}

          {platformNotice && (
            <div className="flex items-center justify-between rounded-lg border border-[#00E5FF]/35 bg-[#00E5FF]/10 px-4 py-2.5 text-xs text-[#BAE6FD]">
              <span>{platformNotice}</span>
              <button
                type="button"
                onClick={() => setPlatformNotice(null)}
                className="text-[#94A3B8] hover:text-white cursor-pointer"
              >
                Dismiss
              </button>
            </div>
          )}

          <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
            {platformAccounts.map((acct) => (
              <div
                key={acct.id}
                className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-3"
              >
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-semibold text-white">{acct.displayName}</span>
                      <span className="font-mono text-[11px] text-[#00E5FF]">
                        {acct.platform.replace('_', ' ')}
                      </span>
                    </div>
                    <div className="mt-0.5 text-xs text-[#94A3B8]">{acct.apiStandard}</div>
                  </div>
                  <span
                    className={`font-mono text-[11px] font-semibold ${
                      acct.authState === 'KEYSTORE_CONFIGURED'
                        ? 'text-[#00E5FF]'
                        : acct.authState === 'APP_REVIEW_REQUIRED'
                          ? 'text-[#F59E0B]'
                          : acct.authState === 'REVOKED'
                            ? 'text-[#FDA4AF]'
                            : 'text-[#CBD5E1]'
                    }`}
                  >
                    {acct.authState.replace(/_/g, ' ')}
                  </span>
                </div>

                <div className="grid grid-cols-2 gap-2 rounded-lg border border-[#232B3D] bg-[#11151E] p-3 text-xs">
                  <div>
                    <div className="text-[11px] text-[#64748B]">Keystore Alias</div>
                    <div className="mt-0.5 truncate font-mono text-[11px] text-[#CBD5E1]">
                      {acct.keystoreAlias}
                    </div>
                  </div>
                  <div>
                    <div className="text-[11px] text-[#64748B]">Granted Scopes</div>
                    <div className="mt-0.5 truncate font-mono text-[11px] text-[#00E5FF]">
                      {acct.grantedScopes.length > 0 ? acct.grantedScopes.join(', ') : 'None'}
                    </div>
                  </div>
                </div>

                {acct.missingPermissions.length > 0 && (
                  <div className="rounded-lg border border-[#F59E0B]/40 bg-[#F59E0B]/10 px-3 py-2 text-xs text-[#FDE68A]">
                    Missing / App Review permissions: {acct.missingPermissions.join(', ')}
                  </div>
                )}

                <ul className="space-y-1 text-xs text-[#94A3B8]">
                  {acct.eligibilityNotes.map((note) => (
                    <li key={note}>• {note}</li>
                  ))}
                </ul>

                <div className="flex items-center justify-between border-t border-[#232B3D] pt-3 text-xs">
                  <span className="inline-flex items-center gap-1.5 text-[#94A3B8]">
                    <ShieldCheck className="h-3.5 w-3.5 text-[#00E5FF]" />
                    <span>Zero APK secrets · Redacted logs</span>
                  </span>
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      onClick={() =>
                        setPlatformNotice(
                          `${acct.displayName}: Official OAuth PKCE / Graph authorization executes natively in the Android APK (${acct.apiStandard}). No simulated tokens are invented in browser preview.`,
                        )
                      }
                      className="rounded-md border border-[#2E3950] bg-[#11151E] px-2.5 py-1.5 font-medium text-[#00E5FF] hover:border-[#00E5FF]/50 cursor-pointer"
                    >
                      Verify / Refresh
                    </button>
                    {acct.authState !== 'REVOKED' && (
                      <button
                        type="button"
                        onClick={() => handleRevokeAccount(acct.id)}
                        className="rounded-md border border-[#F43F5E]/40 bg-[#F43F5E]/10 px-2.5 py-1.5 font-medium text-[#FDA4AF] cursor-pointer"
                      >
                        Revoke
                      </button>
                    )}
                  </div>
                </div>
              </div>
            ))}
          </div>
        </section>
      ) : (
        <div className="grid grid-cols-1 gap-6 xl:grid-cols-12">
          {/* Individual Destination Status Cards */}
          <section className="xl:col-span-8 space-y-3">
            {/* Lifecycle State Legend */}
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#232B3D] bg-[#11151E] px-3.5 py-2 text-[11px] text-[#94A3B8]">
              <span>Destination Lifecycle States (Live is never fabricated without real RTMP handshake):</span>
              <div className="flex flex-wrap items-center gap-1.5 font-mono">
                {ALL_CANONICAL_OUTPUT_STATUSES.map((st) => (
                  <span
                    key={st}
                    className={`rounded border px-1.5 py-0.5 text-[10px] font-semibold ${STATUS_BADGE_STYLES[st]}`}
                  >
                    {st}
                  </span>
                ))}
              </div>
            </div>

            {destinations.map((dest) => {
              const pipeInfo = pipelineAssignmentById.get(dest.id);
              const canonicalStatus = normalizeDestinationStatus(dest.status);
              const errorReport = errorReportsById[dest.id];
              const resOptions = RESOLUTION_OPTIONS_BY_ORIENTATION[dest.orientation];
              const currentResId =
                resOptions.find((r) => r.width === dest.width && r.height === dest.height)?.id ??
                resOptions[0].id;

              return (
                <article
                  key={dest.id}
                  className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-3"
                >
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-sm font-semibold text-white">{dest.label}</span>
                        <span className="font-mono text-[11px] text-[#00E5FF]">
                          {dest.platform.replace('_', ' ')}
                        </span>
                        <span
                          className={`rounded border px-2 py-0.5 font-mono text-[10px] font-semibold ${STATUS_BADGE_STYLES[canonicalStatus]}`}
                        >
                          {canonicalStatus}
                        </span>
                        {dest.selected && pipeInfo && (
                          <span className="font-mono text-[11px] text-[#8B5CF6]">
                            {pipeInfo.shared
                              ? `SHARED ENCODER #${pipeInfo.index} (${pipeInfo.peerCount} outputs)`
                              : `DEDICATED ENCODER #${pipeInfo.index}`}
                          </span>
                        )}
                      </div>
                      <div className="mt-0.5 text-xs text-[#94A3B8]">{dest.accountLabel}</div>
                      <div className="mt-1 font-mono text-[11px] text-[#64748B] break-all">
                        {dest.rtmpUrl}
                      </div>
                    </div>

                    <div className="flex shrink-0 flex-wrap items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() =>
                          onUpdateDestination(dest.id, { selected: !dest.selected })
                        }
                        className={`rounded-md border px-2.5 py-1.5 text-xs font-semibold cursor-pointer ${
                          dest.selected
                            ? 'border-[#00E5FF]/50 bg-[#00E5FF]/10 text-[#00E5FF]'
                            : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8]'
                        }`}
                      >
                        {dest.selected ? 'Selected' : 'Enable'}
                      </button>
                      <button
                        type="button"
                        onClick={() => handleStartSingleDestination(dest)}
                        title="Start / Validate Destination"
                        className="inline-flex items-center gap-1 rounded-md border border-[#287BFF]/60 bg-[#287BFF]/15 px-2.5 py-1.5 text-xs font-semibold text-[#93C5FD] hover:bg-[#287BFF]/25 cursor-pointer"
                      >
                        {canonicalStatus === 'FAILED' ? (
                          <>
                            <RefreshCw className="h-3 w-3" />
                            <span>Retry</span>
                          </>
                        ) : (
                          <>
                            <Play className="h-3 w-3" />
                            <span>Start</span>
                          </>
                        )}
                      </button>
                      <button
                        type="button"
                        onClick={() => handleEndDestination(dest)}
                        title="End Broadcast Session"
                        className="inline-flex items-center gap-1 rounded-md border border-[#8B5CF6]/40 bg-[#8B5CF6]/10 px-2 py-1.5 text-xs font-medium text-[#DDD6FE] hover:bg-[#8B5CF6]/20 cursor-pointer"
                      >
                        <Square className="h-3 w-3" />
                        <span>End</span>
                      </button>
                      {canonicalStatus !== 'DISCONNECTED' && (
                        <button
                          type="button"
                          onClick={() => {
                            handleDisconnectDestination(dest);
                            if (canonicalStatus === 'FAILED') {
                              onRetryDestination(dest.id);
                              handleDisconnectDestination(dest);
                            }
                          }}
                          title="Reset to Disconnected"
                          className="rounded-md border border-[#2B354B] bg-[#11151E] p-1.5 text-[#94A3B8] hover:text-white cursor-pointer"
                        >
                          <RotateCcw className="h-3.5 w-3.5" />
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() => onRemoveDestination(dest.id)}
                        title="Remove destination"
                        className="rounded-md border border-[#2B354B] bg-[#11151E] p-1.5 text-[#94A3B8] hover:border-[#F43F5E]/50 hover:text-[#FDA4AF] cursor-pointer"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>

                  {/* Per-destination profile controls: Orientation, Resolution, FPS, Bitrate */}
                  <div className="grid grid-cols-2 gap-2.5 border-t border-[#232B3D] pt-3 sm:grid-cols-4 text-xs">
                    <div>
                      <label className="mb-1 block text-[11px] text-[#64748B]">Orientation</label>
                      <select
                        value={dest.orientation}
                        onChange={(e) => {
                          const nextO = e.target.value as OutputOrientation;
                          const matched =
                            RESOLUTION_OPTIONS_BY_ORIENTATION[nextO].find(
                              (r) => r.id === currentResId,
                            ) ?? RESOLUTION_OPTIONS_BY_ORIENTATION[nextO][0];
                          onUpdateDestination(dest.id, {
                            orientation: nextO,
                            width: matched.width,
                            height: matched.height,
                          });
                        }}
                        className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 text-xs text-white"
                      >
                        <option value="LANDSCAPE_16_9">16:9 Landscape</option>
                        <option value="PORTRAIT_9_16">9:16 Portrait</option>
                      </select>
                    </div>

                    <div>
                      <label className="mb-1 block text-[11px] text-[#64748B]">Resolution</label>
                      <select
                        value={currentResId}
                        onChange={(e) => {
                          const opt = resOptions.find((r) => r.id === e.target.value);
                          if (opt) {
                            onUpdateDestination(dest.id, {
                              width: opt.width,
                              height: opt.height,
                            });
                          }
                        }}
                        className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                      >
                        {resOptions.map((opt) => (
                          <option key={opt.id} value={opt.id}>
                            {opt.width}×{opt.height}
                          </option>
                        ))}
                      </select>
                    </div>

                    <div>
                      <label className="mb-1 block text-[11px] text-[#64748B]">FPS</label>
                      <select
                        value={dest.fps}
                        onChange={(e) =>
                          onUpdateDestination(dest.id, { fps: Number(e.target.value) })
                        }
                        className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                      >
                        <option value={30}>30 fps</option>
                        <option value={60}>60 fps</option>
                      </select>
                    </div>

                    <div>
                      <label className="mb-1 block text-[11px] text-[#64748B]">Bitrate</label>
                      <select
                        value={dest.bitrateKbps}
                        onChange={(e) =>
                          onUpdateDestination(dest.id, { bitrateKbps: Number(e.target.value) })
                        }
                        className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                      >
                        <option value={3200}>3200 kbps</option>
                        <option value={4200}>4200 kbps</option>
                        <option value={6000}>6000 kbps</option>
                        <option value={8000}>8000 kbps</option>
                      </select>
                    </div>
                  </div>

                  {/* Per-destination Custom Encoding Overrides */}
                  <details className="group space-y-2 border-t border-[#232B3D] pt-3">
                    <summary className="flex items-center justify-between cursor-pointer text-xs font-medium text-[#94A3B8] hover:text-white">
                      <span>Custom Encoding Override</span>
                      <span className="text-[#8B5CF6]">▼</span>
                    </summary>
                    <div className="grid grid-cols-2 gap-2 text-xs">
                      <div>
                        <label className="mb-1 block text-[11px] text-[#64748B]">Custom Bitrate (kbps)</label>
                        <input
                          type="number"
                          min={500}
                          max={20000}
                          step={500}
                          placeholder={String(dest.bitrateKbps)}
                          value={dest.customBitrateKbps ?? ''}
                          onChange={(e) => {
                            const v = e.target.value === '' ? undefined : Number(e.target.value);
                            onUpdateDestination(dest.id, { customBitrateKbps: v });
                          }}
                          className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white placeholder:text-[#64748B]"
                        />
                        <span className="text-[10px] text-[#64748B]">Global: {dest.bitrateKbps} kbps</span>
                      </div>
                      <div>
                        <label className="mb-1 block text-[11px] text-[#64748B]">Custom FPS</label>
                        <select
                          value={dest.customFps ?? ''}
                          onChange={(e) => {
                            const v = e.target.value === '' ? undefined : Number(e.target.value);
                            onUpdateDestination(dest.id, { customFps: v });
                          }}
                          className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                        >
                          <option value="">Use Global ({dest.fps})</option>
                          <option value={30}>30 fps</option>
                          <option value={60}>60 fps</option>
                        </select>
                      </div>
                      <div>
                        <label className="mb-1 block text-[11px] text-[#64748B]">Custom Width</label>
                        <input
                          type="number"
                          min={320}
                          max={1920}
                          step={16}
                          placeholder={String(dest.width)}
                          value={dest.customWidth ?? ''}
                          onChange={(e) => {
                            const v = e.target.value === '' ? undefined : Number(e.target.value);
                            onUpdateDestination(dest.id, { customWidth: v });
                          }}
                          className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white placeholder:text-[#64748B]"
                        />
                        <span className="text-[10px] text-[#64748B]">Global: {dest.width}</span>
                      </div>
                      <div>
                        <label className="mb-1 block text-[11px] text-[#64748B]">Custom Height</label>
                        <input
                          type="number"
                          min={320}
                          max={1920}
                          step={16}
                          placeholder={String(dest.height)}
                          value={dest.customHeight ?? ''}
                          onChange={(e) => {
                            const v = e.target.value === '' ? undefined : Number(e.target.value);
                            onUpdateDestination(dest.id, { customHeight: v });
                          }}
                          className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white placeholder:text-[#64748B]"
                        />
                        <span className="text-[10px] text-[#64748B]">Global: {dest.height}</span>
                      </div>
                      <div>
                        <label className="mb-1 block text-[11px] text-[#64748B]">Keyframe Interval</label>
                        <select
                          value={dest.customKeyframeIntervalSec ?? ''}
                          onChange={(e) => {
                            const v = e.target.value === '' ? undefined : Number(e.target.value) as 1 | 2 | 4 | undefined;
                            onUpdateDestination(dest.id, { customKeyframeIntervalSec: v });
                          }}
                          className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                        >
                          <option value="">Use Global</option>
                          <option value={1}>1 sec</option>
                          <option value={2}>2 sec</option>
                          <option value={4}>4 sec</option>
                        </select>
                      </div>
                      <div>
                        <label className="mb-1 block text-[11px] text-[#64748B]">Rate Control</label>
                        <select
                          value={dest.customRateControl ?? ''}
                          onChange={(e) => {
                            const v = e.target.value === '' ? undefined : e.target.value as 'CBR' | 'VBR';
                            onUpdateDestination(dest.id, { customRateControl: v });
                          }}
                          className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                        >
                          <option value="">Use Global</option>
                          <option value="CBR">CBR (Constant)</option>
                          <option value="VBR">VBR (Variable)</option>
                        </select>
                      </div>
                    </div>
                  </details>

                  {/* Low Latency Mode Configuration */}
                  <details className="group space-y-2 border-t border-[#232B3D] pt-3">
                    <summary className="flex items-center justify-between cursor-pointer text-xs font-medium text-[#94A3B8] hover:text-white">
                      <span className="flex items-center gap-1.5">
                        <Wifi className="h-3.5 w-3.5 text-[#00E5FF]" />
                        Low Latency Mode
                      </span>
                      <span className="text-[#8B5CF6]">▼</span>
                    </summary>
                    <div className="space-y-3 text-xs">
                      <div>
                        <label className="mb-1 block text-[11px] text-[#64748B]">Mode</label>
                        <select
                          value={dest.lowLatencyConfig?.mode ?? 'OFF'}
                          onChange={(e) => {
                            const mode = e.target.value as LowLatencyMode;
                            const currentConfig = dest.lowLatencyConfig ?? {
                              mode: 'OFF' as LowLatencyMode,
                              fallbackToRtmp: true,
                              rtmpUrl: dest.rtmpUrl,
                            };
                            onUpdateDestination(dest.id, {
                              lowLatencyConfig: { ...currentConfig, mode },
                            });
                          }}
                          className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 text-xs text-white"
                        >
                          <option value="OFF">Standard RTMP (Default)</option>
                          <option value="LL_HLS">Low-Latency HLS (LL-HLS)</option>
                          <option value="SRT">SRT (Secure Reliable Transport)</option>
                        </select>
                        <p className="mt-1 text-[10px] text-[#64748B]">
                          {dest.lowLatencyConfig?.mode === 'LL_HLS' && 'LL-HLS: 2-5s latency via HTTP. Requires compatible CDN/origin.'}
                          {dest.lowLatencyConfig?.mode === 'SRT' && 'SRT: Sub-second latency with error correction. Requires SRT listener.'}
                          {dest.lowLatencyConfig?.mode === 'OFF' && 'Standard RTMP: 5-30s latency. Broadest compatibility.'}
                        </p>
                      </div>

                      {dest.lowLatencyConfig?.mode === 'LL_HLS' && (
                        <div className="grid grid-cols-2 gap-2 pt-2 border-t border-[#232B3D]">
                          <div>
                            <label className="mb-1 block text-[11px] text-[#64748B]">Segment Duration</label>
                            <select
                              value={dest.lowLatencyConfig.llHls?.segmentDurationSec ?? 2}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    llHls: { ...currentConfig.llHls!, segmentDurationSec: Number(e.target.value) as 1 | 2 | 4 },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            >
                              <option value={1}>1 sec</option>
                              <option value={2}>2 sec</option>
                              <option value={4}>4 sec</option>
                            </select>
                          </div>
                          <div>
                            <label className="mb-1 block text-[11px] text-[#64748B]">Target Latency (ms)</label>
                            <input
                              type="number"
                              min={1000}
                              max={10000}
                              step={500}
                              value={dest.lowLatencyConfig.llHls?.targetLatencyMs ?? 3000}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    llHls: { ...currentConfig.llHls!, targetLatencyMs: Number(e.target.value) },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            />
                          </div>
                          <div>
                            <label className="mb-1 block text-[11px] text-[#64748B]">Part Duration (ms)</label>
                            <input
                              type="number"
                              min={200}
                              max={1000}
                              step={100}
                              value={dest.lowLatencyConfig.llHls?.partDurationMs ?? 200}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    llHls: { ...currentConfig.llHls!, partDurationMs: Number(e.target.value) },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            />
                          </div>
                          <div>
                            <label className="mb-1 block text-[11px] text-[#64748B]">Playlist Type</label>
                            <select
                              value={dest.lowLatencyConfig.llHls?.playlistType ?? 'EVENT'}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    llHls: { ...currentConfig.llHls!, playlistType: e.target.value as 'EVENT' | 'VOD' },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            >
                              <option value="EVENT">EVENT (Live)</option>
                              <option value="VOD">VOD</option>
                            </select>
                          </div>
                        </div>
                      )}

                      {dest.lowLatencyConfig?.mode === 'SRT' && (
                        <div className="grid grid-cols-2 gap-2 pt-2 border-t border-[#232B3D]">
                          <div>
                            <label className="mb-1 block text-[11px] text-[#64748B]">SRT Mode</label>
                            <select
                              value={dest.lowLatencyConfig.srt?.mode ?? 'CALLER'}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    srt: { ...currentConfig.srt!, mode: e.target.value as 'CALLER' | 'LISTENER' | 'RENDEZVOUS' },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            >
                              <option value="CALLER">Caller (Connect to listener)</option>
                              <option value="LISTENER">Listener (Accept connections)</option>
                              <option value="RENDEZVOUS">Rendezvous (Peer-to-peer)</option>
                            </select>
                          </div>
                          <div>
                            <label className="mb-1 block text-[11px] text-[#64748B]">Latency (ms)</label>
                            <input
                              type="number"
                              min={20}
                              max={2000}
                              step={20}
                              value={dest.lowLatencyConfig.srt?.latencyMs ?? 120}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    srt: { ...currentConfig.srt!, latencyMs: Number(e.target.value) },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            />
                          </div>
                          <div>
                            <label className="mb-1 block text-[11px] text-[#64748B]">Host / IP</label>
                            <input
                              type="text"
                              placeholder="e.g. 192.168.1.100 or mysrt.example.com"
                              value={dest.lowLatencyConfig.srt?.host ?? ''}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    srt: { ...currentConfig.srt!, host: e.target.value },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            />
                          </div>
                          <div>
                            <label className="mb-1 block text-[11px] text-[#64748B]">Port</label>
                            <input
                              type="number"
                              min={1}
                              max={65535}
                              value={dest.lowLatencyConfig.srt?.port ?? 5000}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    srt: { ...currentConfig.srt!, port: Number(e.target.value) },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            />
                          </div>
                          <div className="sm:col-span-2">
                            <label className="mb-1 block text-[11px] text-[#64748B]">Passphrase (Optional · AES-128/256)</label>
                            <input
                              type="password"
                              autoComplete="off"
                              placeholder="10-79 characters for encryption"
                              value={dest.lowLatencyConfig.srt?.passphrase ?? ''}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    srt: { ...currentConfig.srt!, passphrase: e.target.value || undefined },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            />
                          </div>
                          <div className="sm:col-span-2">
                            <label className="mb-1 block text-[11px] text-[#64748B]">Stream ID (Optional)</label>
                            <input
                              type="text"
                              placeholder="e.g. #myStream::h=192.168.1.100::p=5000"
                              value={dest.lowLatencyConfig.srt?.streamId ?? ''}
                              onChange={(e) => {
                                const currentConfig = dest.lowLatencyConfig!;
                                onUpdateDestination(dest.id, {
                                  lowLatencyConfig: {
                                    ...currentConfig,
                                    srt: { ...currentConfig.srt!, streamId: e.target.value || undefined },
                                  },
                                });
                              }}
                              className="w-full rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-xs text-white"
                            />
                          </div>
                        </div>
                      )}

                      <div className="pt-2 border-t border-[#232B3D]">
                        <label className="flex items-center gap-2 cursor-pointer">
                          <input
                            type="checkbox"
                            checked={dest.lowLatencyConfig?.fallbackToRtmp ?? true}
                            onChange={(e) => {
                              const currentConfig = dest.lowLatencyConfig ?? {
                                mode: 'OFF' as LowLatencyMode,
                                fallbackToRtmp: true,
                                rtmpUrl: dest.rtmpUrl,
                              };
                              onUpdateDestination(dest.id, {
                                lowLatencyConfig: { ...currentConfig, fallbackToRtmp: e.target.checked },
                              });
                            }}
                            className="rounded border border-[#2B354B] bg-[#11151E] text-[#00E5FF] focus:ring-0"
                          />
                          <span className="text-xs text-[#CBD5E1]">Fallback to RTMP if Low Latency mode fails</span>
                        </label>
                        <div className="mt-1 flex items-center gap-2">
                          <label className="text-[11px] text-[#64748B]">Fallback RTMP URL:</label>
                          <input
                            type="text"
                            value={dest.lowLatencyConfig?.rtmpUrl ?? dest.rtmpUrl}
                            onChange={(e) => {
                              const currentConfig = dest.lowLatencyConfig ?? {
                                mode: 'OFF' as LowLatencyMode,
                                fallbackToRtmp: true,
                                rtmpUrl: dest.rtmpUrl,
                              };
                              onUpdateDestination(dest.id, {
                                lowLatencyConfig: { ...currentConfig, rtmpUrl: e.target.value },
                              });
                            }}
                            className="flex-1 rounded border border-[#2B354B] bg-[#11151E] px-2 py-1.5 font-mono text-[10px] text-white"
                          />
                        </div>
                      </div>
                    </div>
                  </details>

                  {/* Per-destination telemetry & error reporting footer */}
                  <div className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-[#232B3D] bg-[#11151E] px-3 py-2 text-[11px] text-[#94A3B8]">
                    <span className="truncate">{dest.statusDetail}</span>
                    <span className="font-mono tabular-nums text-[#CBD5E1]">
                      Dropped: {dest.droppedFrames} · Measured: {dest.measuredBandwidthKbps} kbps
                    </span>
                  </div>

                  {errorReport && canonicalStatus === 'FAILED' && (
                    <div className="flex items-start gap-2 rounded-lg border border-[#F43F5E]/40 bg-[#F43F5E]/10 px-3 py-2 text-xs text-[#FDA4AF]">
                      <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                      <span>{errorReport}</span>
                    </div>
                  )}
                </article>
              );
            })}
          </section>

          {/* Add Destination Form (Supports YouTube, Facebook Page, Custom RTMP, Future Adapters) */}
          <section className="xl:col-span-4 rounded-xl border border-[#262F42] bg-[#181D28] p-5 h-fit">
            <h2 className="text-sm font-semibold text-white">Add Output Destination</h2>
            <p className="mt-1 text-xs text-[#94A3B8]">
              Bind an additional YouTube account, Facebook Page (RTMPS), Custom RTMP server, or
              Future Platform Adapter plugin.
            </p>

            <form onSubmit={handleAdd} className="mt-4 space-y-3.5 text-xs">
              <div>
                <label className="mb-1 block text-[#94A3B8]">Platform Adapter</label>
                <select
                  value={platform}
                  onChange={(e) => handlePlatformChange(e.target.value as DestinationPlatform)}
                  className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-white"
                >
                  <option value="YOUTUBE">YouTube Live Channel</option>
                  <option value="FACEBOOK_LIVE">Facebook Live Page (RTMPS)</option>
                  <option value="CUSTOM_RTMP">Custom RTMP / RTMPS</option>
                  <option value="FUTURE_ADAPTER">Future Platform Adapter (Plugin)</option>
                </select>
              </div>

              <div>
                <label className="mb-1 block text-[#94A3B8]">Destination Name</label>
                <input
                  type="text"
                  value={label}
                  onChange={(e) => setLabel(e.target.value)}
                  placeholder="e.g. YouTube B · Portrait 9:16"
                  className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-white placeholder-[#475569]"
                />
              </div>

              <div>
                <label className="mb-1 block text-[#94A3B8]">Account / Page Label</label>
                <input
                  type="text"
                  value={accountLabel}
                  onChange={(e) => setAccountLabel(e.target.value)}
                  placeholder="e.g. TGK Esports Channel"
                  className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-white placeholder-[#475569]"
                />
              </div>

              <div>
                <label className="mb-1 block text-[#94A3B8]">Ingest URL</label>
                <input
                  type="text"
                  value={rtmpUrl}
                  onChange={(e) => setRtmpUrl(e.target.value)}
                  className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 font-mono text-[11px] text-white"
                />
              </div>

              {(platform === 'CUSTOM_RTMP' || platform === 'FUTURE_ADAPTER') && (
                <div>
                  <label className="mb-1 flex items-center gap-1.5 text-[#94A3B8]">
                    <KeyRound className="h-3 w-3 text-[#00E5FF]" />
                    <span>Stream Key (Masked · Keystore Encrypted)</span>
                  </label>
                  <input
                    type="password"
                    autoComplete="off"
                    value={streamKeyInput}
                    onChange={(e) => setStreamKeyInput(e.target.value)}
                    placeholder="Enter stream key (never logged)"
                    className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 font-mono text-[11px] text-white placeholder-[#475569]"
                  />
                </div>
              )}

              <div className="grid grid-cols-2 gap-2.5">
                <div>
                  <label className="mb-1 block text-[#94A3B8]">Orientation</label>
                  <select
                    value={orientation}
                    onChange={(e) => setOrientation(e.target.value as OutputOrientation)}
                    className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2 py-2 text-white"
                  >
                    <option value="LANDSCAPE_16_9">16:9 Landscape</option>
                    <option value="PORTRAIT_9_16">9:16 Portrait</option>
                  </select>
                </div>
                <div>
                  <label className="mb-1 block text-[#94A3B8]">Resolution</label>
                  <select
                    value={resolutionId}
                    onChange={(e) =>
                      setResolutionId(e.target.value as '1080p' | '720p' | '540p')
                    }
                    className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2 py-2 font-mono text-white"
                  >
                    {RESOLUTION_OPTIONS_BY_ORIENTATION[orientation].map((opt) => (
                      <option key={opt.id} value={opt.id}>
                        {opt.label}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              <div>
                <label className="mb-1 block text-[#94A3B8]">FPS / Bitrate Profile</label>
                <select
                  value={`${fps}-${bitrateKbps}`}
                  onChange={(e) => {
                    const [f, b] = e.target.value.split('-').map(Number);
                    setFps(f);
                    setBitrateKbps(b);
                  }}
                  className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2 py-2 font-mono text-white"
                >
                  <option value="60-6000">60fps · 6000 kbps (Matches 16:9 Shared)</option>
                  <option value="30-4200">30fps · 4200 kbps (Matches 9:16 Shared)</option>
                  <option value="30-3200">30fps · 3200 kbps (Dedicated Low-BW)</option>
                </select>
              </div>

              {formError && <div className="text-xs text-[#FDA4AF]">{formError}</div>}

              <button
                type="submit"
                className="inline-flex w-full items-center justify-center gap-2 rounded-lg bg-[#287BFF] px-4 py-2.5 text-xs font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
              >
                <Plus className="h-3.5 w-3.5" />
                <span>Add Destination</span>
              </button>
            </form>
          </section>
        </div>
      )}
    </div>
  );
};
