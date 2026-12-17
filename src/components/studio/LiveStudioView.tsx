import React, { useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  Camera,
  ChevronDown,
  ChevronUp,
  Circle,
  MessageSquare,
  Mic,
  MicOff,
  Monitor,
  Radio,
  SlidersHorizontal,
  Square,
  Star,
  VideoOff,
  Wifi,
  WifiOff,
} from 'lucide-react';
import {
  AudioBusConfig,
  AudioInputDevice,
  BroadcastPreflightResult,
  CapacityEvaluation,
  OutputOrientation,
  OverlayLayer,
  StreamDestination,
  StudioNavId,
  StudioScene,
  formatDuration,
} from '../../studio/studioEngine';
import { StudioExperienceMode } from '../../studio/easyProUx';
import { OverlayCanvasRenderer } from './OverlayCanvasRenderer';
import { SceneTransition } from './SceneTransition';

type PreviewMode = 'DUAL' | 'LANDSCAPE' | 'PORTRAIT';

interface NetworkTelemetry {
  online: boolean;
  effectiveType: string | null;
  downlinkMbps: number | null;
  rttMs: number | null;
}

function readNetworkTelemetry(): NetworkTelemetry {
  if (typeof navigator === 'undefined') {
    return { online: true, effectiveType: null, downlinkMbps: null, rttMs: null };
  }
  const conn = (
    navigator as unknown as {
      connection?: {
        effectiveType?: string;
        downlink?: number;
        rtt?: number;
      };
    }
  ).connection;
  return {
    online: navigator.onLine,
    effectiveType: conn?.effectiveType ?? null,
    downlinkMbps: typeof conn?.downlink === 'number' ? conn.downlink : null,
    rttMs: typeof conn?.rtt === 'number' ? conn.rtt : null,
  };
}

interface LiveStudioViewProps {
  experienceMode: StudioExperienceMode;
  onExperienceModeChange: (mode: StudioExperienceMode) => void;
  activeStream: MediaStream | null;
  captureSource: 'NONE' | 'CAMERA_FRONT' | 'CAMERA_BACK' | 'SCREEN';
  captureError: string | null;
  onStartCamera: (facingMode: 'user' | 'environment') => void;
  onStartScreenCapture: () => void;
  onStopCapture: () => void;

  orientation: OutputOrientation;
  onOrientationChange: (o: OutputOrientation) => void;
  resolutionPreset: '1080p' | '720p' | '540p';
  onResolutionChange: (r: '1080p' | '720p' | '540p') => void;
  fps: 30 | 60;
  onFpsChange: (f: 30 | 60) => void;
  bitrateKbps: number;
  onBitrateChange: (b: number) => void;

  audioInputs: AudioInputDevice[];
  selectedMicId: string;
  onSelectMic: (id: string) => void;
  micBus: AudioBusConfig;
  gameBus: AudioBusConfig;
  micLevelDb: number;
  onUpdateBus: (busId: 'mic' | 'game', patch: Partial<AudioBusConfig>) => void;

  destinations: StreamDestination[];
  capacity: CapacityEvaluation;
  preflightResult: BroadcastPreflightResult | null;
  onTriggerGoLive: () => void;
  onClearPreflight: () => void;

  isRecording: boolean;
  recordingDurationSec: number;
  recordingError: string | null;
  onToggleRecording: () => void;
  onAddStreamMarker: (marker: { label: string; type: 'HIGHLIGHT' | 'FUNNY' | 'CLUTCH' | 'FUNNY_MOMENT' | 'EPIC' | 'CUSTOM'; description?: string }) => void;

  overlays: OverlayLayer[];
  activeScene: StudioScene;
  scenes: StudioScene[];
  onSelectScene: (sceneId: string) => void;
  onNavigate: (nav: StudioNavId) => void;
  broadcastTitle?: string;
  streamingModeLabel?: string;
  onOpenWizard?: () => void;
}

const METER_SEGMENTS = 12;

export const LiveStudioView: React.FC<LiveStudioViewProps> = ({
  experienceMode,
  onExperienceModeChange,
  activeStream,
  captureSource,
  captureError,
  onStartCamera,
  onStartScreenCapture,
  onStopCapture,
  orientation,
  onOrientationChange,
  resolutionPreset,
  onResolutionChange,
  fps,
  onFpsChange,
  bitrateKbps,
  onBitrateChange,
  audioInputs,
  selectedMicId,
  onSelectMic,
  micBus,
  gameBus,
  micLevelDb,
  onUpdateBus,
  destinations,
  capacity,
  preflightResult,
  onTriggerGoLive,
  onClearPreflight,
  onAddStreamMarker,
  isRecording,
  recordingDurationSec,
  recordingError,
  onToggleRecording,
  overlays,
  activeScene,
  scenes,
  onSelectScene,
  onNavigate,
  broadcastTitle,
  streamingModeLabel,
  onOpenWizard,
}) => {
  const isPro = experienceMode === 'PRO';
  const [showChatPanel, setShowChatPanel] = useState<boolean>(true);
  const [showAudioDrawer, setShowAudioDrawer] = useState<boolean>(isPro);
  const [showSettingsDrawer, setShowSettingsDrawer] = useState<boolean>(isPro);
  const [previewMode, setPreviewMode] = useState<PreviewMode>(
    isPro ? 'DUAL' : orientation === 'PORTRAIT_9_16' ? 'PORTRAIT' : 'LANDSCAPE',
  );
  const [network, setNetwork] = useState<NetworkTelemetry>(readNetworkTelemetry);

  // Scene Transition State
  const [prevScene, setPrevScene] = useState<StudioScene | null>(null);
  const [transitioning, setTransitioning] = useState(false);
  const [transitionComplete, setTransitionComplete] = useState(true);

  // Handle scene selection with transition
  const handleSelectScene = (sceneId: string) => {
    const targetScene = scenes.find((s) => s.id === sceneId);
    if (!targetScene || targetScene.id === activeScene.id) return;

    if (targetScene.transition && targetScene.transition !== 'CUT') {
      setPrevScene(activeScene);
      setTransitioning(true);
      setTransitionComplete(false);
      // Allow transition to complete before actually switching
      setTimeout(() => {
        onSelectScene(sceneId);
      }, (targetScene.transitionDurationMs ?? 350) + 50);
    } else {
      onSelectScene(sceneId);
    }
  };

  const onTransitionComplete = () => {
    setTransitioning(false);
    setPrevScene(null);
    setTransitionComplete(true);
  };

  const landscapeVideoRef = useRef<HTMLVideoElement | null>(null);
  const portraitVideoRef = useRef<HTMLVideoElement | null>(null);

  // Sync default preview mode cleanly when switching Easy vs Pro
  useEffect(() => {
    if (!isPro) {
      setPreviewMode(orientation === 'PORTRAIT_9_16' ? 'PORTRAIT' : 'LANDSCAPE');
    } else {
      setShowAudioDrawer(true);
      setShowSettingsDrawer(true);
    }
  }, [isPro, orientation]);

  useEffect(() => {
    for (const ref of [landscapeVideoRef, portraitVideoRef]) {
      const el = ref.current;
      if (!el) continue;
      el.srcObject = activeStream;
      if (activeStream) {
        el.play().catch(() => {
          /* autoplay policy safe fallback */
        });
      }
    }
  }, [activeStream, previewMode]);

  useEffect(() => {
    const update = () => setNetwork(readNetworkTelemetry());
    window.addEventListener('online', update);
    window.addEventListener('offline', update);
    return () => {
      window.removeEventListener('online', update);
      window.removeEventListener('offline', update);
    };
  }, []);

  const selectedDestinations = destinations.filter((d) => d.selected);
  const totalDroppedFrames = destinations.reduce((sum, d) => sum + d.droppedFrames, 0);
  const activeSegments = micBus.muted
    ? 0
    : Math.max(
        0,
        Math.min(METER_SEGMENTS, Math.round(((micLevelDb + 60) / 60) * METER_SEGMENTS)),
      );

  const dimensionsLabel =
    orientation === 'LANDSCAPE_16_9'
      ? resolutionPreset === '1080p'
        ? '1920×1080'
        : resolutionPreset === '720p'
          ? '1280×720'
          : '960×540'
      : resolutionPreset === '1080p'
        ? '1080×1920'
        : resolutionPreset === '720p'
          ? '720×1280'
          : '540×960';

  const networkLabel = !network.online
    ? 'Offline'
    : network.downlinkMbps !== null
      ? `${network.effectiveType?.toUpperCase() ?? 'ONLINE'} · ${network.downlinkMbps.toFixed(1)} Mbps`
      : 'Online';

  const isCameraActive =
    captureSource === 'CAMERA_FRONT' || captureSource === 'CAMERA_BACK';

  return (
    <div className="space-y-4">
      {/* Pro Mode Telemetry Strip (hidden on main screen in Easy Mode to keep view uncluttered) */}
      {isPro && (
        <section className="grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-6">
          <TelemetryTile
            label="FPS & Bitrate"
            value={`${fps} FPS · ${(bitrateKbps / 1000).toFixed(1)}M`}
            sub={dimensionsLabel}
            accent="text-[#00E5FF]"
          />
          <TelemetryTile
            label="Dropped Frames"
            value={`${totalDroppedFrames}`}
            sub={totalDroppedFrames === 0 ? '0.0% frame loss' : 'Encoder pressure'}
            accent={totalDroppedFrames === 0 ? 'text-white' : 'text-[#F59E0B]'}
          />
          <TelemetryTile
            label="Recording"
            value={isRecording ? `REC ${formatDuration(recordingDurationSec)}` : 'Standby'}
            sub={isRecording ? 'Saving local clip' : 'Press Record'}
            accent={isRecording ? 'text-[#F43F5E]' : 'text-[#CBD5E1]'}
          />
          <TelemetryTile
            label="Network"
            value={networkLabel}
            sub={network.rttMs !== null ? `Ping ${network.rttMs} ms` : 'Link active'}
            accent={network.online ? 'text-[#00E5FF]' : 'text-[#F43F5E]'}
          />
          <TelemetryTile
            label="Microphone"
            value={micBus.muted ? 'MUTED' : `${micLevelDb.toFixed(0)} dBFS`}
            sub={`Gain ${Math.round(micBus.volume * 100)}%`}
            accent={micBus.muted ? 'text-[#FDA4AF]' : 'text-[#8B5CF6]'}
          />
          <TelemetryTile
            label="Platforms"
            value={`${selectedDestinations.length} Active`}
            sub={`${capacity.requiredEncoders}/${capacity.maxHardwareEncoders} Encoders`}
            accent={capacity.withinLimit ? 'text-white' : 'text-[#F43F5E]'}
          />
        </section>
      )}

      <div className="grid grid-cols-1 gap-6 xl:grid-cols-12">
        {/* Primary Live Stage + Controls */}
        <div className="xl:col-span-8 space-y-4">
          <section className="overflow-hidden rounded-xl border border-[#262F42] bg-[#0F131C]">
            {/* Stage Header */}
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#262F42] bg-[#141925] px-4 py-2.5 text-xs">
              <div className="flex items-center gap-2 min-w-0">
                <span className="truncate font-semibold text-white">
                  {broadcastTitle || activeScene.name}
                </span>
                <span className="text-[#64748B]">·</span>
                <span className="font-mono text-[#00E5FF] tabular-nums">
                  {resolutionPreset} {fps}fps
                </span>
                {isRecording && (
                  <span className="font-mono font-semibold text-[#F43F5E] tabular-nums">
                    · REC {formatDuration(recordingDurationSec)}
                  </span>
                )}
              </div>

              {isPro ? (
                <div className="flex items-center gap-1 rounded-lg border border-[#262F42] bg-[#0B0E14] p-0.5">
                  {(
                    [
                      ['DUAL', 'Dual 16:9 + 9:16'],
                      ['LANDSCAPE', '16:9'],
                      ['PORTRAIT', '9:16'],
                    ] as const
                  ).map(([mode, label]) => (
                    <button
                      key={mode}
                      type="button"
                      onClick={() => setPreviewMode(mode)}
                      className={`rounded-md px-2.5 py-1 text-[11px] font-semibold transition-colors cursor-pointer ${
                        previewMode === mode
                          ? 'bg-[#287BFF]/25 text-[#00E5FF]'
                          : 'text-[#94A3B8] hover:text-white'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              ) : (
                <span className="text-xs text-[#94A3B8]">
                  {network.online ? 'Connected' : 'Offline'} ·{' '}
                  {selectedDestinations.length} platform
                  {selectedDestinations.length === 1 ? '' : 's'}
                </span>
              )}
            </div>

            {/* Live Preview Canvas */}
            <div className="bg-[#07090E] p-4">
              <div
                className={`grid gap-4 items-center justify-items-center ${
                  previewMode === 'DUAL' ? 'grid-cols-1 md:grid-cols-12' : 'grid-cols-1'
                }`}
              >
                {previewMode !== 'PORTRAIT' && (
                  <div
                    className={`w-full ${
                      previewMode === 'DUAL' ? 'md:col-span-8' : 'max-w-[780px]'
                    }`}
                  >
                    {isPro && (
                      <div className="mb-1.5 flex items-center justify-between font-mono text-[11px]">
                        <span className="text-[#00E5FF]">WIDE 16:9</span>
                        <span className="text-[#64748B] tabular-nums">
                          {dimensionsLabel} · {fps} FPS
                        </span>
                      </div>
                    )}
                    <div className="relative aspect-video w-full overflow-hidden rounded-lg border border-[#262F42] bg-[#0B0E14]">
                      {activeStream ? (
                        <video
                          ref={landscapeVideoRef}
                          muted
                          playsInline
                          autoPlay
                          className="h-full w-full object-cover"
                        />
                      ) : (
                        <EmptyPreviewSurface compact={false} />
                      )}
                      {transitioning && prevScene ? (
                        <SceneTransition
                          fromScene={prevScene}
                          toScene={activeScene}
                          overlays={<OverlayCanvasRenderer overlays={overlays} />}
                          onComplete={onTransitionComplete}
                        />
                      ) : (
                        <OverlayCanvasRenderer overlays={overlays} />
                      )}
                    </div>
                  </div>
                )}

                {previewMode !== 'LANDSCAPE' && (
                  <div
                    className={`flex flex-col items-center ${
                      previewMode === 'DUAL' ? 'md:col-span-4 w-full' : 'w-full'
                    }`}
                  >
                    {isPro && (
                      <div className="mb-1.5 flex w-full max-w-[235px] items-center justify-between font-mono text-[11px]">
                        <span className="text-[#8B5CF6]">VERTICAL 9:16</span>
                        <span className="text-[#64748B] tabular-nums">1080×1920</span>
                      </div>
                    )}
                    <div
                      className={`relative aspect-[9/16] overflow-hidden rounded-lg border border-[#262F42] bg-[#0B0E14] ${
                        previewMode === 'DUAL'
                          ? 'w-full max-w-[220px]'
                          : 'h-[380px] sm:h-[420px]'
                      }`}
                    >
                      {activeStream ? (
                        <video
                          ref={portraitVideoRef}
                          muted
                          playsInline
                          autoPlay
                          className="h-full w-full object-cover"
                        />
                      ) : (
                        <EmptyPreviewSurface compact={previewMode === 'DUAL'} />
                      )}
                      <OverlayCanvasRenderer overlays={overlays} compact />
                    </div>
                  </div>
                )}
              </div>
            </div>

            {/* Clean, Familiar Broadcast Control Bar */}
            <div className="flex flex-wrap items-center justify-between gap-2.5 border-t border-[#262F42] bg-[#141925] px-4 py-3">
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  data-testid="live-console-start-btn"
                  onClick={onTriggerGoLive}
                  className="inline-flex min-h-[40px] items-center gap-2 rounded-lg bg-[#287BFF] px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-[#1E6CE8] cursor-pointer"
                >
                  <Radio className="h-3.5 w-3.5" />
                  <span>Start Live</span>
                </button>

                {preflightResult && (
                  <button
                    type="button"
                    onClick={onClearPreflight}
                    className="inline-flex min-h-[40px] items-center gap-1.5 rounded-lg border border-[#F43F5E]/45 bg-[#F43F5E]/10 px-3 py-2 text-xs font-semibold text-[#FDA4AF] hover:bg-[#F43F5E]/20 cursor-pointer"
                  >
                    <Square className="h-3 w-3 fill-current" />
                    <span>End</span>
                  </button>
                )}

                <button
                  type="button"
                  onClick={() => onUpdateBus('mic', { muted: !micBus.muted })}
                  className={`inline-flex min-h-[40px] items-center gap-1.5 rounded-lg border px-3 py-2 text-xs font-semibold cursor-pointer ${
                    micBus.muted
                      ? 'border-[#F43F5E] bg-[#F43F5E]/15 text-[#FDA4AF]'
                      : 'border-[#2E3950] bg-[#181D28] text-[#00E5FF]'
                  }`}
                >
                  {micBus.muted ? (
                    <MicOff className="h-3.5 w-3.5" />
                  ) : (
                    <Mic className="h-3.5 w-3.5" />
                  )}
                  <span>{micBus.muted ? 'Unmute' : 'Mic'}</span>
                </button>

                <button
                  type="button"
                  onClick={() =>
                    isCameraActive ? onStopCapture() : onStartCamera('user')
                  }
                  className={`inline-flex min-h-[40px] items-center gap-1.5 rounded-lg border px-3 py-2 text-xs font-semibold cursor-pointer ${
                    isCameraActive
                      ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-[#00E5FF]'
                      : 'border-[#2E3950] bg-[#181D28] text-[#CBD5E1]'
                  }`}
                >
                  {isCameraActive ? (
                    <Camera className="h-3.5 w-3.5" />
                  ) : (
                    <VideoOff className="h-3.5 w-3.5" />
                  )}
                  <span>{isCameraActive ? 'Camera On' : 'Camera'}</span>
                </button>

                <button
                  type="button"
                  onClick={onStartScreenCapture}
                  className={`inline-flex min-h-[40px] items-center gap-1.5 rounded-lg border px-3 py-2 text-xs font-semibold cursor-pointer ${
                    captureSource === 'SCREEN'
                      ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-[#00E5FF]'
                      : 'border-[#2E3950] bg-[#181D28] text-[#CBD5E1]'
                  }`}
                >
                  <Monitor className="h-3.5 w-3.5" />
                  <span>Screen</span>
                </button>

                <button
                  type="button"
                  onClick={onToggleRecording}
                  className={`inline-flex min-h-[40px] items-center gap-1.5 rounded-lg border px-3 py-2 text-xs font-semibold cursor-pointer ${
                    isRecording
                      ? 'border-[#F43F5E] bg-[#F43F5E]/15 text-[#FDA4AF]'
                      : 'border-[#2E3950] bg-[#181D28] text-[#CBD5E1]'
                  }`}
                >
                  {isRecording ? (
                    <Square className="h-3.5 w-3.5 fill-current" />
                  ) : (
                    <Circle className="h-3.5 w-3.5 text-[#F43F5E]" />
                  )}
                  <span>{isRecording ? 'Stop Rec' : 'Record'}</span>
                </button>

                {isRecording && (
                  <button
                    type="button"
                    onClick={() => onAddStreamMarker({ label: 'Highlight', type: 'HIGHLIGHT' })}
                    className="inline-flex min-h-[40px] items-center gap-1.5 rounded-lg border border-[#F59E0B]/50 bg-[#F59E0B]/15 px-3 py-2 text-xs font-semibold text-[#FDE68A] hover:bg-[#F59E0B]/25 cursor-pointer"
                    title="Add Highlight Marker"
                  >
                    <Star className="h-3.5 w-3.5" />
                    <span>Marker</span>
                  </button>
                )}
              </div>

              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => setShowChatPanel((prev) => !prev)}
                  className={`inline-flex min-h-[38px] items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-semibold cursor-pointer ${
                    showChatPanel
                      ? 'border-[#8B5CF6] bg-[#8B5CF6]/15 text-[#C4B5FD]'
                      : 'border-[#2E3950] bg-[#181D28] text-[#94A3B8]'
                  }`}
                >
                  <MessageSquare className="h-3.5 w-3.5" />
                  <span>Chat</span>
                </button>
                {onOpenWizard && (
                  <button
                    type="button"
                    onClick={onOpenWizard}
                    className="inline-flex min-h-[38px] items-center gap-1 rounded-lg border border-[#2B354B] bg-[#181D28] px-3 py-1.5 text-xs font-medium text-[#00E5FF] hover:border-[#00E5FF]/50 cursor-pointer"
                  >
                    <SlidersHorizontal className="h-3.5 w-3.5" />
                    <span>Setup</span>
                  </button>
                )}
              </div>
            </div>
          </section>

          {/* Honest Preflight / Capture / Recording Feedback */}
          {(preflightResult || captureError || recordingError) && (
            <div className="rounded-xl border border-[#2E3950] bg-[#181D28] p-4 space-y-2">
              {preflightResult && (
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-start gap-2.5">
                    <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-[#F59E0B]" />
                    <div className="space-y-1 text-xs">
                      <div className="font-semibold text-white">
                        {preflightResult.valid
                          ? 'Stream Check Passed · Ready on Android App'
                          : 'Fix Before Going Live'}
                      </div>
                      <p className="leading-relaxed text-[#CBD5E1]">{preflightResult.notice}</p>
                      {preflightResult.errors.length > 0 && (
                        <ul className="list-disc pl-4 text-[#FDA4AF] space-y-0.5">
                          {preflightResult.errors.map((err) => (
                            <li key={err}>{err}</li>
                          ))}
                        </ul>
                      )}
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={onClearPreflight}
                    className="text-xs text-[#94A3B8] hover:text-white cursor-pointer"
                  >
                    Dismiss
                  </button>
                </div>
              )}
              {captureError && (
                <div className="text-xs text-[#FDA4AF]">Camera/Screen: {captureError}</div>
              )}
              {recordingError && (
                <div className="text-xs text-[#FDA4AF]">Recording: {recordingError}</div>
              )}
            </div>
          )}

          {/* Simple 1-Tap Scene Switcher */}
          <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4">
            <div className="mb-3 flex items-center justify-between">
              <h2 className="text-xs font-semibold text-white">Scenes</h2>
              <button
                type="button"
                onClick={() => onNavigate('scene-editor')}
                className="text-xs font-medium text-[#00E5FF] hover:underline cursor-pointer"
              >
                Edit Scenes →
              </button>
            </div>
            <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-4">
              {scenes.map((scene) => {
                const active = scene.id === activeScene.id;
                return (
                  <button
                    key={scene.id}
                    type="button"
                    onClick={() => handleSelectScene(scene.id)}
                    className={`rounded-lg border px-3 py-2.5 text-left transition-colors cursor-pointer ${
                      active
                        ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-white'
                        : 'border-[#232B3D] bg-[#11151E] text-[#CBD5E1] hover:border-[#3A4660]'
                    }`}
                    disabled={transitioning}
                    style={{ opacity: transitioning && !active ? 0.6 : 1 }}
                  >
                    <div className="flex items-center justify-between">
                      <span className="truncate text-xs font-semibold">{scene.name}</span>
                      {scene.transition && scene.transition !== 'CUT' && (
                        <span className="ml-2 px-1.5 py-0.5 rounded text-[9px] font-mono bg-[#8B5CF6]/20 text-[#E9D5FF]">
                          {scene.transition}
                        </span>
                      )}
                    </div>
                    <div className="mt-0.5 text-[11px] text-[#94A3B8]">
                      {scene.orientation === 'LANDSCAPE_16_9' ? 'Wide 16:9' : 'Vertical 9:16'}
                    </div>
                  </button>
                );
              })}
            </div>
          </section>
        </div>

        {/* Right Rail: Platforms + Expandable Audio & Video Settings + Chat */}
        <div className="xl:col-span-4 space-y-4">
          {/* Connected Platforms Card */}
          <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-2.5">
            <div className="flex items-center justify-between border-b border-[#262F42] pb-2.5">
              <div className="flex items-center gap-2">
                {network.online ? (
                  <Wifi className="h-4 w-4 text-[#00E5FF]" />
                ) : (
                  <WifiOff className="h-4 w-4 text-[#F43F5E]" />
                )}
                <h2 className="text-sm font-semibold text-white">Streaming To</h2>
              </div>
              <button
                type="button"
                onClick={() => onNavigate('multi-stream')}
                className="text-xs font-medium text-[#00E5FF] hover:underline cursor-pointer"
              >
                Edit
              </button>
            </div>
            {selectedDestinations.length === 0 ? (
              <p className="text-xs text-[#94A3B8]">
                No platform selected yet. Tap Edit to pick YouTube, Facebook, or RTMP.
              </p>
            ) : (
              <div className="space-y-2">
                {selectedDestinations.map((dest) => (
                  <div
                    key={dest.id}
                    className="flex items-center justify-between rounded-lg border border-[#232B3D] bg-[#11151E] px-3 py-2 text-xs"
                  >
                    <div className="min-w-0">
                      <div className="truncate font-medium text-white">{dest.label}</div>
                      {isPro && (
                        <div className="font-mono text-[11px] text-[#64748B] tabular-nums">
                          {dest.orientation === 'LANDSCAPE_16_9' ? '16:9' : '9:16'} ·{' '}
                          {dest.bitrateKbps} kbps
                        </div>
                      )}
                    </div>
                    <span className="font-mono text-[11px] text-[#00E5FF] shrink-0">
                      {dest.status === 'UNSUPPORTED_IN_BROWSER' ? 'ANDROID' : 'READY'}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </section>

          {/* Expandable Audio & Microphone Drawer */}
          <section className="rounded-xl border border-[#262F42] bg-[#181D28]">
            <button
              type="button"
              onClick={() => setShowAudioDrawer((prev) => !prev)}
              aria-expanded={showAudioDrawer}
              className="flex w-full items-center justify-between px-4 py-3.5 text-left cursor-pointer"
            >
              <div>
                <h2 className="text-sm font-semibold text-white">Microphone &amp; Audio</h2>
                <div className="text-[11px] text-[#94A3B8]">
                  {micBus.muted
                    ? 'Microphone muted'
                    : `Mic active · ${Math.round(micBus.volume * 100)}%`}
                </div>
              </div>
              {showAudioDrawer ? (
                <ChevronUp className="h-4 w-4 text-[#94A3B8]" />
              ) : (
                <ChevronDown className="h-4 w-4 text-[#94A3B8]" />
              )}
            </button>

            {showAudioDrawer && (
              <div className="space-y-3.5 border-t border-[#262F42] p-4 text-xs">
                <div>
                  <label className="mb-1 block text-[#94A3B8]">Microphone</label>
                  <select
                    value={selectedMicId}
                    onChange={(e) => onSelectMic(e.target.value)}
                    className="w-full rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-xs text-white focus:border-[#00E5FF] focus:outline-none"
                  >
                    {audioInputs.map((dev) => (
                      <option key={dev.id} value={dev.id} disabled={!dev.available}>
                        {dev.label} {!dev.available ? '(Android App)' : ''}
                      </option>
                    ))}
                  </select>
                </div>

                {/* 12-Segment Mic Activity Meter (Zero inline styles) */}
                <div className="grid grid-cols-12 gap-1" aria-label="Microphone audio level">
                  {Array.from({ length: METER_SEGMENTS }).map((_, idx) => {
                    const lit = idx < activeSegments;
                    const colorClass = !lit
                      ? 'bg-[#11151E]'
                      : idx >= 10
                        ? 'bg-[#F43F5E]'
                        : idx >= 7
                          ? 'bg-[#8B5CF6]'
                          : 'bg-[#00E5FF]';
                    return (
                      <div key={idx} className={`h-2 rounded-sm ${colorClass}`} />
                    );
                  })}
                </div>

                <div className="space-y-1.5">
                  <div className="flex items-center justify-between">
                    <span className="font-medium text-white">Mic Volume</span>
                    <span className="font-mono text-[#94A3B8] tabular-nums">
                      {Math.round(micBus.volume * 100)}%
                    </span>
                  </div>
                  <input
                    type="range"
                    min={0}
                    max={150}
                    value={Math.round(micBus.volume * 100)}
                    onChange={(e) =>
                      onUpdateBus('mic', { volume: Number(e.target.value) / 100 })
                    }
                    className="w-full accent-[#00E5FF]"
                  />
                </div>

                {isPro && (
                  <div className="space-y-1.5">
                    <div className="flex items-center justify-between">
                      <span className="font-medium text-white">Game / App Audio</span>
                      <span className="font-mono text-[#94A3B8] tabular-nums">
                        {Math.round(gameBus.volume * 100)}%
                      </span>
                    </div>
                    <input
                      type="range"
                      min={0}
                      max={150}
                      value={Math.round(gameBus.volume * 100)}
                      onChange={(e) =>
                        onUpdateBus('game', { volume: Number(e.target.value) / 100 })
                      }
                      className="w-full accent-[#8B5CF6]"
                    />
                  </div>
                )}
              </div>
            )}
          </section>

          {/* Expandable Video Quality & Mode Drawer */}
          <section className="rounded-xl border border-[#262F42] bg-[#181D28]">
            <button
              type="button"
              onClick={() => setShowSettingsDrawer((prev) => !prev)}
              aria-expanded={showSettingsDrawer}
              className="flex w-full items-center justify-between px-4 py-3.5 text-left cursor-pointer"
            >
              <div>
                <h2 className="text-sm font-semibold text-white">Video Quality</h2>
                <div className="text-[11px] text-[#94A3B8]">
                  {isPro
                    ? `${resolutionPreset} · ${fps} FPS · ${bitrateKbps} kbps`
                    : `Auto (${resolutionPreset} · ${fps} FPS)`}
                </div>
              </div>
              {showSettingsDrawer ? (
                <ChevronUp className="h-4 w-4 text-[#94A3B8]" />
              ) : (
                <ChevronDown className="h-4 w-4 text-[#94A3B8]" />
              )}
            </button>

            {showSettingsDrawer && (
              <div className="space-y-3 border-t border-[#262F42] p-4 text-xs">
                <div className="grid grid-cols-2 gap-2">
                  {(['LANDSCAPE_16_9', 'PORTRAIT_9_16'] as const).map((o) => (
                    <button
                      key={o}
                      type="button"
                      onClick={() => onOrientationChange(o)}
                      className={`rounded-md border py-2 font-medium cursor-pointer ${
                        orientation === o
                          ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-[#00E5FF]'
                          : 'border-[#232B3D] bg-[#11151E] text-[#CBD5E1]'
                      }`}
                    >
                      {o === 'LANDSCAPE_16_9' ? 'Wide 16:9' : 'Vertical 9:16'}
                    </button>
                  ))}
                </div>

                {isPro ? (
                  <>
                    <div className="grid grid-cols-2 gap-2.5">
                      <select
                        value={resolutionPreset}
                        onChange={(e) =>
                          onResolutionChange(e.target.value as '1080p' | '720p' | '540p')
                        }
                        className="rounded-md border border-[#2B354B] bg-[#11151E] px-2.5 py-2 text-xs text-white"
                      >
                        <option value="1080p">1080p Full HD</option>
                        <option value="720p">720p HD</option>
                        <option value="540p">540p Data Saver</option>
                      </select>
                      <div className="grid grid-cols-2 gap-1.5">
                        {([30, 60] as const).map((val) => (
                          <button
                            key={val}
                            type="button"
                            onClick={() => onFpsChange(val)}
                            className={`rounded-md border py-2 font-mono font-medium cursor-pointer ${
                              fps === val
                                ? 'border-[#287BFF] bg-[#287BFF]/20 text-white'
                                : 'border-[#232B3D] bg-[#11151E] text-[#94A3B8]'
                            }`}
                          >
                            {val}
                          </button>
                        ))}
                      </div>
                    </div>

                    <div>
                      <div className="mb-1 flex items-center justify-between">
                        <span className="text-[#94A3B8]">Manual Bitrate</span>
                        <span className="font-mono text-white tabular-nums">
                          {bitrateKbps} kbps
                        </span>
                      </div>
                      <input
                        type="range"
                        min={1500}
                        max={10000}
                        step={250}
                        value={bitrateKbps}
                        onChange={(e) => onBitrateChange(Number(e.target.value))}
                        className="w-full accent-[#00E5FF]"
                      />
                    </div>
                  </>
                ) : (
                  <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3 text-[#94A3B8] space-y-2">
                    <p>
                      Easy Mode manages bitrate and encoder settings automatically so your stream
                      stays smooth.
                    </p>
                    <button
                      type="button"
                      onClick={() => onExperienceModeChange('PRO')}
                      className="font-semibold text-[#00E5FF] hover:underline cursor-pointer"
                    >
                      Unlock manual controls (Pro Mode) →
                    </button>
                  </div>
                )}

                {streamingModeLabel && (
                  <div className="text-[11px] text-[#64748B]">
                    Capture mode: {streamingModeLabel}
                  </div>
                )}
              </div>
            )}
          </section>

          {/* Docked Live Chat Panel */}
          {showChatPanel && (
            <section
              data-testid="live-studio-chat-panel"
              className="rounded-xl border border-[#262F42] bg-[#181D28] p-4 space-y-2.5"
            >
              <div className="flex items-center justify-between border-b border-[#262F42] pb-2.5">
                <div className="flex items-center gap-2">
                  <MessageSquare className="h-3.5 w-3.5 text-[#8B5CF6]" />
                  <h2 className="text-xs font-semibold text-white">Live Chat</h2>
                </div>
                <button
                  type="button"
                  onClick={() => onNavigate('chat-studio')}
                  className="text-xs font-medium text-[#00E5FF] hover:underline cursor-pointer"
                >
                  Customize
                </button>
              </div>
              <div className="rounded-lg border border-dashed border-[#232B3D] bg-[#11151E] p-3 text-xs text-[#94A3B8]">
                <div className="font-medium text-white">Waiting for live viewers</div>
                <p className="mt-1 text-[11px] leading-relaxed">
                  Real YouTube and Facebook comments appear here automatically when your stream is
                  live.
                </p>
              </div>
            </section>
          )}
        </div>
      </div>
    </div>
  );
};

const TelemetryTile: React.FC<{
  label: string;
  value: string;
  sub: string;
  accent: string;
}> = ({ label, value, sub, accent }) => (
  <div className="rounded-xl border border-[#262F42] bg-[#181D28] px-3.5 py-3">
    <div className="text-[11px] text-[#94A3B8] truncate">{label}</div>
    <div className={`mt-1 font-mono text-sm font-semibold tabular-nums truncate ${accent}`}>
      {value}
    </div>
    <div className="mt-0.5 font-mono text-[10px] text-[#64748B] truncate">{sub}</div>
  </div>
);

const EmptyPreviewSurface: React.FC<{
  compact: boolean;
}> = ({ compact }) => (
  <div className="flex h-full w-full flex-col items-center justify-center px-4 text-center">
    <div className="flex h-10 w-10 items-center justify-center rounded-full border border-[#28334A] bg-[#141925] text-[#00E5FF]">
      <Camera className="h-4 w-4" />
    </div>
    <p className={`mt-2.5 font-semibold text-white ${compact ? 'text-[11px]' : 'text-xs sm:text-sm'}`}>
      {compact ? 'Vertical Preview' : 'Preview Ready'}
    </p>
    {!compact && (
      <p className="mt-1 max-w-[260px] text-xs text-[#94A3B8]">
        Tap Camera or Screen below to see your live preview.
      </p>
    )}
  </div>
);
