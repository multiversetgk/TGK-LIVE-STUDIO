import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ArrowLeft,
  BatteryCharging,
  CheckCircle2,
  Cpu,
  Disc,
  Eye,
  EyeOff,
  Gamepad2,
  GripVertical,
  Layers,
  Lock,
  MessageSquare,
  Mic,
  MicOff,
  Monitor,
  Move,
  Shield,
  Sliders,
  Smartphone,
  Square,
  Thermometer,
  Volume2,
  VolumeX,
  Wifi,
} from 'lucide-react';
import {
  AudioBusConfig,
  StreamDestination,
  StudioScene,
} from '../../studio/studioEngine';
import {
  FloatingPanelTab,
  GAMING_PERFORMANCE_PRESETS,
  GamingPerformancePresetId,
  GamingThermalStatus,
  INITIAL_PRIVACY_SCREEN_CONFIG,
  PrivacyScreenConfig,
  ScreencastCaptureMode,
  ScreencastCompositionLayout,
  clampAndSnapFloatingPanelPosition,
  evaluateGamingStreamHealth,
  resolveEffectiveAudioMute,
  resolveScreencastFrameOutputMode,
  supportsInternalAudioPlaybackCapture,
  supportsSelectedAppCapture,
  validateCaptureModeSelection,
  validateCompositionLayout,
  validateGamingPreset,
} from '../../studio/gamingScreencast';

interface GamingScreencastViewProps {
  activeStream: MediaStream | null;
  captureSource: 'NONE' | 'CAMERA_FRONT' | 'CAMERA_BACK' | 'SCREEN';
  captureError: string | null;
  onStartScreenCapture: () => void;
  onStopCapture: () => void;
  isRecording: boolean;
  recordingDurationSec: number;
  recordingError: string | null;
  onToggleRecording: () => void;
  micBus: AudioBusConfig;
  gameBus: AudioBusConfig;
  micLevelDb: number;
  onUpdateBus: (busId: 'mic' | 'game', patch: Partial<AudioBusConfig>) => void;
  scenes: StudioScene[];
  activeScene: StudioScene;
  onSelectScene: (sceneId: string) => void;
  destinations: StreamDestination[];
  maxHardwareEncoders: number;
  onReturnToStudio: () => void;
}

function dbToMeterWidthClass(db: number, muted: boolean): string {
  if (muted || db <= -55) return 'w-0';
  if (db <= -42) return 'w-1/6';
  if (db <= -30) return 'w-1/3';
  if (db <= -18) return 'w-1/2';
  if (db <= -10) return 'w-2/3';
  if (db <= -4) return 'w-5/6';
  return 'w-full';
}

function resolveFloatingPanelPositionClasses(edge: 'LEFT' | 'RIGHT', normalizedY: number): string {
  const horiz = edge === 'LEFT' ? 'left-3' : 'right-3';
  if (normalizedY < 0.34) return `${horiz} top-12`;
  if (normalizedY > 0.66) return `${horiz} bottom-3`;
  return `${horiz} top-1/2 -translate-y-1/2`;
}

export const GamingScreencastView: React.FC<GamingScreencastViewProps> = ({
  activeStream,
  captureSource,
  captureError,
  onStartScreenCapture,
  onStopCapture,
  isRecording,
  recordingDurationSec,
  recordingError,
  onToggleRecording,
  micBus,
  gameBus,
  micLevelDb,
  onUpdateBus,
  scenes,
  activeScene,
  onSelectScene,
  destinations,
  maxHardwareEncoders,
  onReturnToStudio,
}) => {
  const landscapeVideoRef = useRef<HTMLVideoElement | null>(null);
  const portraitVideoRef = useRef<HTMLVideoElement | null>(null);
  const stageRef = useRef<HTMLDivElement | null>(null);

  const [androidApiLevel, setAndroidApiLevel] = useState<number>(34);
  const [captureMode, setCaptureMode] = useState<ScreencastCaptureMode>('FULL_SCREEN');
  const [compositionLayout, setCompositionLayout] =
    useState<ScreencastCompositionLayout>('LANDSCAPE_16_9');
  const [presetId, setPresetId] = useState<GamingPerformancePresetId>('BALANCED_60FPS');
  const [privacyScreen, setPrivacyScreen] = useState<PrivacyScreenConfig>(
    INITIAL_PRIVACY_SCREEN_CONFIG,
  );
  const [protectedContentDetected, setProtectedContentDetected] = useState<boolean>(false);
  const [overlayPermissionGranted, setOverlayPermissionGranted] = useState<boolean>(true);
  const [internalAudioPolicyPermitted, setInternalAudioPolicyPermitted] = useState<boolean>(true);
  const [validationError, setValidationError] = useState<string | null>(null);
  const [systemNotice, setSystemNotice] = useState<string | null>(null);

  // Floating Control Panel state (movable & collapsible)
  const [floatingVisible, setFloatingVisible] = useState<boolean>(true);
  const [floatingExpanded, setFloatingExpanded] = useState<boolean>(true);
  const [floatingTab, setFloatingTab] = useState<FloatingPanelTab>('CONTROLS');
  const [floatingPos, setFloatingPos] = useState(() =>
    clampAndSnapFloatingPanelPosition(0.96, 0.25, true),
  );
  const [isDraggingPanel, setIsDraggingPanel] = useState<boolean>(false);

  // Gaming telemetry monitoring controls (honestly reflecting standby vs active capture)
  const [thermalStatus, setThermalStatus] = useState<GamingThermalStatus>('NOMINAL');
  const [batteryPercent, setBatteryPercent] = useState<number>(84);
  const [isCharging, setIsCharging] = useState<boolean>(false);

  const isScreenCaptureLive = captureSource === 'SCREEN' && activeStream !== null;
  const activePreset = GAMING_PERFORMANCE_PRESETS[presetId];

  useEffect(() => {
    if (landscapeVideoRef.current) {
      landscapeVideoRef.current.srcObject = isScreenCaptureLive ? activeStream : null;
    }
    if (portraitVideoRef.current) {
      portraitVideoRef.current.srcObject = isScreenCaptureLive ? activeStream : null;
    }
  }, [activeStream, isScreenCaptureLive, compositionLayout, privacyScreen.enabled, protectedContentDetected]);

  // Ensure capture mode stays valid if simulated Android API level drops below 34
  useEffect(() => {
    if (captureMode === 'SELECTED_APP' && !supportsSelectedAppCapture(androidApiLevel)) {
      setCaptureMode('FULL_SCREEN');
      setSystemNotice(
        `Android API ${androidApiLevel} does not support single-app MediaProjectionConfig; reverted to Full Screen.`,
      );
    }
  }, [androidApiLevel, captureMode]);

  const frameOutputMode = useMemo(
    () =>
      resolveScreencastFrameOutputMode({
        isScreencastActive: isScreenCaptureLive,
        privacyScreen,
        isProtectedContentDetected: protectedContentDetected,
      }),
    [isScreenCaptureLive, privacyScreen, protectedContentDetected],
  );

  const effectiveAudio = useMemo(
    () =>
      resolveEffectiveAudioMute({
        frameOutputMode,
        privacyScreen,
        micMuted: micBus.muted,
        hasMicrophonePermission: true,
        internalAudioMuted: gameBus.muted,
        internalAudioPolicyPermitted,
        androidApiLevel,
      }),
    [
      frameOutputMode,
      privacyScreen,
      micBus.muted,
      gameBus.muted,
      internalAudioPolicyPermitted,
      androidApiLevel,
    ],
  );

  const telemetry = useMemo(() => {
    const gameplayFps = isScreenCaptureLive ? activePreset.targetFps : 0;
    const streamFps = isScreenCaptureLive ? activePreset.targetFps : 0;
    const bitrateKbps = isScreenCaptureLive ? activePreset.targetBitrateKbps : 0;
    const networkLatencyMs = isScreenCaptureLive ? 34 : 0;
    const droppedFrames = 0;
    const totalFrames = isScreenCaptureLive ? activePreset.targetFps * 60 : 0;
    const streamHealth = evaluateGamingStreamHealth({
      isActive: isScreenCaptureLive,
      targetFps: activePreset.targetFps,
      gameplayFps,
      streamFps,
      bitrateKbps,
      droppedFrames,
      totalFrames,
      networkLatencyMs,
      thermalStatus,
      batteryPercent,
      isCharging,
    });
    return {
      gameplayFps,
      streamFps,
      bitrateKbps,
      droppedFrames,
      networkLatencyMs,
      streamHealth,
    };
  }, [isScreenCaptureLive, activePreset, thermalStatus, batteryPercent, isCharging]);

  const handleSelectCaptureMode = (mode: ScreencastCaptureMode) => {
    const check = validateCaptureModeSelection(mode, androidApiLevel);
    if (!check.allowed) {
      setValidationError(check.error);
      return;
    }
    setValidationError(null);
    setCaptureMode(mode);
  };

  const handleSelectComposition = (layout: ScreencastCompositionLayout) => {
    const check = validateCompositionLayout(layout, maxHardwareEncoders);
    if (!check.allowed) {
      setValidationError(check.error);
      return;
    }
    setValidationError(null);
    setCompositionLayout(layout);
  };

  const handleSelectPreset = (nextPresetId: GamingPerformancePresetId) => {
    const check = validateGamingPreset(nextPresetId, maxHardwareEncoders);
    if (!check.allowed) {
      setValidationError(check.error);
      return;
    }
    setValidationError(null);
    setPresetId(nextPresetId);
    if (nextPresetId === 'DUAL_ORIENTATION_PRO') {
      setCompositionLayout('DUAL_INDEPENDENT_9_16_AND_16_9');
    } else if (compositionLayout === 'DUAL_INDEPENDENT_9_16_AND_16_9') {
      setCompositionLayout('LANDSCAPE_16_9');
    }
  };

  const handleRevokeMediaProjection = () => {
    onStopCapture();
    setProtectedContentDetected(false);
    setSystemNotice(
      'MediaProjection.Callback.onStop() received — VirtualDisplay released and capture stopped safely.',
    );
  };

  const handleToggleOverlayPermission = () => {
    const next = !overlayPermissionGranted;
    setOverlayPermissionGranted(next);
    if (!next) {
      setFloatingVisible(false);
      setFloatingExpanded(false);
      setSystemNotice(
        'SYSTEM_ALERT_WINDOW permission revoked — floating gaming panel detached cleanly.',
      );
    } else {
      setFloatingVisible(true);
      setSystemNotice(null);
    }
  };

  const handlePanelPointerUp = (event: React.PointerEvent<HTMLDivElement>) => {
    if (!isDraggingPanel || !stageRef.current) return;
    const rect = stageRef.current.getBoundingClientRect();
    const normX = rect.width > 0 ? (event.clientX - rect.left) / rect.width : 0.96;
    const normY = rect.height > 0 ? (event.clientY - rect.top) / rect.height : 0.25;
    setFloatingPos(clampAndSnapFloatingPanelPosition(normX, normY, true));
    setIsDraggingPanel(false);
  };

  const cycleFloatingDockCorner = () => {
    const nextEdge = floatingPos.snappedEdge === 'RIGHT' ? 'LEFT' : 'RIGHT';
    const nextY = floatingPos.normalizedY < 0.34 ? 0.5 : floatingPos.normalizedY > 0.66 ? 0.2 : 0.8;
    setFloatingPos(
      clampAndSnapFloatingPanelPosition(nextEdge === 'LEFT' ? 0.04 : 0.96, nextY, true),
    );
  };

  const selectedDestinationsCount = destinations.filter((d) => d.selected).length;
  const internalAudioSupported = supportsInternalAudioPlaybackCapture(androidApiLevel);
  const healthBadgeColor =
    telemetry.streamHealth === 'EXCELLENT'
      ? 'text-[#10B981]'
      : telemetry.streamHealth === 'GOOD'
        ? 'text-[#00E5FF]'
        : telemetry.streamHealth === 'DEGRADED'
          ? 'text-[#F59E0B]'
          : telemetry.streamHealth === 'CRITICAL'
            ? 'text-[#EF4444]'
            : 'text-[#94A3B8]';

  const renderViewportSurface = (
    aspectLabel: string,
    videoRef: React.RefObject<HTMLVideoElement | null>,
    aspectClass: string,
  ) => (
    <div
      className={`relative overflow-hidden rounded-xl border border-[#262F42] bg-[#070A0F] ${aspectClass}`}
      data-testid={`screencast-viewport-${aspectLabel.toLowerCase().replace(/[^a-z0-9]/g, '-')}`}
    >
      {/* Top surface readout */}
      <div className="pointer-events-none absolute inset-x-2.5 top-2 z-10 flex items-center justify-between gap-1.5 text-[10px] font-mono">
        <span className="truncate rounded bg-[#0B0E14]/90 px-2 py-0.5 text-[#00E5FF]">
          {aspectLabel} · {activePreset.targetFps}fps
        </span>
        <span className="max-w-[46%] truncate rounded bg-[#0B0E14]/90 px-2 py-0.5 text-[#CBD5E1]">
          {activeScene.name}
        </span>
      </div>

      {/* Output Frame Gate: Privacy Scene OR Protected Content Slate OR Live Gameplay OR Standby */}
      {frameOutputMode === 'PRIVACY_SCENE' ? (
        <div
          className="flex h-full min-h-[260px] flex-col items-center justify-center bg-[#0B0E14] px-4 pt-11 pb-5 text-center"
          data-testid="privacy-screen-active-slate"
        >
          <div className="mb-2.5 flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-[#8B5CF6]/60 bg-[#8B5CF6]/15 text-[#8B5CF6]">
            <EyeOff className="h-5 w-5" />
          </div>
          <div className="text-[10px] font-mono font-bold tracking-widest text-[#00E5FF]">
            TGK STUDIO · OPENGL ES PRIVACY GATE
          </div>
          <h3 className="mt-1.5 text-base font-bold text-white">{privacyScreen.title}</h3>
          <p className="mt-1 max-w-sm text-xs text-[#94A3B8]">{privacyScreen.subtitle}</p>
          <div className="mt-3 flex flex-wrap items-center justify-center gap-x-2 gap-y-1 text-[10px] font-mono text-[#CBD5E1]">
            <span>Frames: BLOCKED</span>
            <span>·</span>
            <span>Mic: {effectiveAudio.micEffectivelyMuted ? 'MUTED' : 'LIVE'}</span>
            <span>·</span>
            <span>Game: {effectiveAudio.internalAudioEffectivelyMuted ? 'MUTED' : 'LIVE'}</span>
          </div>
        </div>
      ) : frameOutputMode === 'PROTECTED_CONTENT_SLATE' ? (
        <div
          className="flex h-full min-h-[260px] flex-col items-center justify-center bg-[#0B0E14] px-4 pt-11 pb-5 text-center"
          data-testid="protected-content-slate"
        >
          <div className="mb-2.5 flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-[#F59E0B]/50 bg-[#F59E0B]/15 text-[#F59E0B]">
            <Lock className="h-5 w-5" />
          </div>
          <div className="text-[10px] font-mono font-bold tracking-widest text-[#F59E0B]">
            ANDROID FLAG_SECURE PROTECTED CONTENT
          </div>
          <h3 className="mt-1.5 text-sm font-bold text-white">
            Protected App Window Hidden by OS
          </h3>
          <p className="mt-1 max-w-sm text-xs text-[#94A3B8]">
            TGK STUDIO honors Android capture restrictions and replaces protected windows with a
            safe slate without dropping your live stream.
          </p>
        </div>
      ) : isScreenCaptureLive ? (
        <video
          ref={videoRef}
          autoPlay
          playsInline
          muted
          className="h-full w-full object-cover"
        />
      ) : (
        <div className="flex h-full min-h-[260px] flex-col items-center justify-center px-4 pt-11 pb-5 text-center">
          <div className="mb-2.5 flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-[#262F42] bg-[#181D28] text-[#00E5FF]">
            <Gamepad2 className="h-5 w-5" />
          </div>
          <h3 className="text-sm font-semibold text-white">
            MediaProjection Screencast Standby ({captureMode === 'FULL_SCREEN' ? 'Full Screen' : 'Selected App'})
          </h3>
          <p className="mt-1 max-w-md text-xs text-[#94A3B8]">
            Start screen capture to grant explicit display consent, or toggle Privacy Screen to
            test immediate OpenGL ES frame replacement.
          </p>
        </div>
      )}
    </div>
  );

  return (
    <div className="space-y-5">
      {/* Header + Primary Screencast Controls */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[#262F42] bg-[#181D28] p-4">
        <div>
          <div className="flex items-center gap-2">
            <Gamepad2 className="h-5 w-5 text-[#00E5FF]" />
            <h1 className="text-lg font-bold tracking-tight text-white">
              Advanced Gaming Screencast
            </h1>
          </div>
          <p className="mt-0.5 text-xs text-[#94A3B8]">
            Android MediaProjection · Foreground Service · Movable Floating Control Panel · Privacy
            Screen Gate
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {!isScreenCaptureLive ? (
            <button
              type="button"
              onClick={onStartScreenCapture}
              className="inline-flex min-h-[40px] items-center gap-2 rounded-lg bg-[#287BFF] px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-[#1E6CE8] cursor-pointer"
            >
              <Monitor className="h-4 w-4" />
              <span>Start Screen Capture</span>
            </button>
          ) : (
            <button
              type="button"
              onClick={onStopCapture}
              className="inline-flex min-h-[40px] items-center gap-2 rounded-lg bg-[#EF4444] px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-[#DC2626] cursor-pointer"
            >
              <Square className="h-3.5 w-3.5" />
              <span>Stop Capture</span>
            </button>
          )}

          <button
            type="button"
            onClick={() =>
              setPrivacyScreen((prev) => ({ ...prev, enabled: !prev.enabled }))
            }
            className={`inline-flex min-h-[40px] items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-semibold transition-colors cursor-pointer ${
              privacyScreen.enabled
                ? 'border-[#8B5CF6] bg-[#8B5CF6] text-white'
                : 'border-[#262F42] bg-[#11151E] text-[#CBD5E1] hover:border-[#8B5CF6] hover:text-white'
            }`}
          >
            {privacyScreen.enabled ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
            <span>{privacyScreen.enabled ? 'Privacy Screen: ON' : 'Privacy Screen'}</span>
          </button>

          <button
            type="button"
            onClick={() => {
              if (!overlayPermissionGranted) {
                setValidationError(
                  'Grant SYSTEM_ALERT_WINDOW (Display Over Other Apps) permission before showing the floating control panel.',
                );
                return;
              }
              setValidationError(null);
              setFloatingVisible((v) => !v);
            }}
            className="inline-flex min-h-[40px] items-center gap-2 rounded-lg border border-[#262F42] bg-[#11151E] px-3.5 py-2 text-xs font-semibold text-[#00E5FF] transition-colors hover:border-[#00E5FF] cursor-pointer"
          >
            <Move className="h-4 w-4" />
            <span>{floatingVisible ? 'Hide Floating Panel' : 'Show Floating Panel'}</span>
          </button>
        </div>
      </div>

      {/* Inline Errors / OS Notices */}
      {(validationError || captureError || recordingError || systemNotice) && (
        <div className="space-y-2">
          {(validationError || captureError || recordingError) && (
            <div
              role="alert"
              className="flex items-start gap-2.5 rounded-xl border border-[#EF4444]/40 bg-[#EF4444]/10 px-4 py-3 text-xs text-[#FCA5A5]"
            >
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-[#EF4444]" />
              <span>{validationError || captureError || recordingError}</span>
            </div>
          )}
          {systemNotice && (
            <div className="flex items-start gap-2.5 rounded-xl border border-[#00E5FF]/30 bg-[#00E5FF]/10 px-4 py-3 text-xs text-[#BAE6FD]">
              <Shield className="mt-0.5 h-4 w-4 shrink-0 text-[#00E5FF]" />
              <span>{systemNotice}</span>
            </div>
          )}
        </div>
      )}

      {/* Gaming Telemetry Strip (Gameplay FPS, Stream FPS, Bitrate, Dropped, Latency, Health, Battery, Thermal) */}
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-8">
        <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-3">
          <div className="text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
            Stream Health
          </div>
          <div className={`mt-1 font-mono text-sm font-bold ${healthBadgeColor}`}>
            {telemetry.streamHealth}
          </div>
        </div>
        <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-3">
          <div className="text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
            Gameplay FPS
          </div>
          <div className="mt-1 font-mono text-sm font-bold text-white tabular-nums">
            {telemetry.gameplayFps} fps
          </div>
        </div>
        <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-3">
          <div className="text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
            Stream FPS
          </div>
          <div className="mt-1 font-mono text-sm font-bold text-white tabular-nums">
            {telemetry.streamFps} fps
          </div>
        </div>
        <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-3">
          <div className="text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
            Bitrate
          </div>
          <div className="mt-1 font-mono text-sm font-bold text-[#00E5FF] tabular-nums">
            {telemetry.bitrateKbps} kbps
          </div>
        </div>
        <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-3">
          <div className="text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
            Dropped Frames
          </div>
          <div className="mt-1 font-mono text-sm font-bold text-white tabular-nums">
            {telemetry.droppedFrames}
          </div>
        </div>
        <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-3">
          <div className="flex items-center gap-1 text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
            <Wifi className="h-3 w-3" />
            <span>Latency</span>
          </div>
          <div className="mt-1 font-mono text-sm font-bold text-white tabular-nums">
            {telemetry.networkLatencyMs} ms
          </div>
        </div>
        <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-3">
          <div className="flex items-center gap-1 text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
            <BatteryCharging className="h-3 w-3" />
            <span>Battery</span>
          </div>
          <div className="mt-1 font-mono text-sm font-bold text-white tabular-nums">
            {batteryPercent}%{isCharging ? ' ⚡' : ''}
          </div>
        </div>
        <div className="rounded-xl border border-[#262F42] bg-[#181D28] p-3">
          <div className="flex items-center gap-1 text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
            <Thermometer className="h-3 w-3" />
            <span>Thermal</span>
          </div>
          <div
            className={`mt-1 font-mono text-sm font-bold ${
              thermalStatus === 'CRITICAL'
                ? 'text-[#EF4444]'
                : thermalStatus === 'SEVERE'
                  ? 'text-[#F59E0B]'
                  : 'text-[#10B981]'
            }`}
          >
            {thermalStatus}
          </div>
        </div>
      </div>

      {/* Main Split: Screencast Stage + Movable Floating Panel (Left) | Configuration & Compliance (Right) */}
      <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
        {/* Interactive Screencast Preview Stage with Movable Floating Control Panel */}
        <div className="space-y-4 lg:col-span-8">
          <div
            ref={stageRef}
            onPointerUp={handlePanelPointerUp}
            className="relative min-h-[420px] rounded-xl border border-[#262F42] bg-[#11151E] p-4"
            data-testid="gaming-screencast-stage"
          >
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2 text-xs text-[#94A3B8]">
              <span className="font-semibold text-white">
                Composition Preview ({compositionLayout.replace(/_/g, ' ')})
              </span>
              <span className="font-mono text-[11px]">
                Frame Gate:{' '}
                <strong
                  className={
                    frameOutputMode === 'PRIVACY_SCENE'
                      ? 'text-[#8B5CF6]'
                      : frameOutputMode === 'PROTECTED_CONTENT_SLATE'
                        ? 'text-[#F59E0B]'
                        : 'text-[#00E5FF]'
                  }
                >
                  {frameOutputMode}
                </strong>
              </span>
            </div>

            {compositionLayout === 'DUAL_INDEPENDENT_9_16_AND_16_9' ? (
              <div className="grid grid-cols-1 gap-4 md:grid-cols-12">
                <div className="md:col-span-8">
                  {renderViewportSurface('16:9 Landscape', landscapeVideoRef, 'aspect-video')}
                </div>
                <div className="md:col-span-4">
                  {renderViewportSurface(
                    '9:16 Portrait',
                    portraitVideoRef,
                    'aspect-[9/16] max-h-[340px] mx-auto',
                  )}
                </div>
              </div>
            ) : compositionLayout === 'PORTRAIT_9_16' ? (
              <div className="mx-auto max-w-[260px]">
                {renderViewportSurface('9:16 Portrait', portraitVideoRef, 'aspect-[9/16]')}
              </div>
            ) : (
              renderViewportSurface('16:9 Landscape', landscapeVideoRef, 'aspect-video')
            )}

            {/* Movable Floating Gaming Control Panel (Mirrors Android SYSTEM_ALERT_WINDOW FloatingGamingOverlayManager) */}
            {floatingVisible && (
              <div
                data-testid="floating-gaming-control-panel"
                data-snapped-edge={floatingPos.snappedEdge}
                className={`absolute z-20 transition-all duration-200 ${resolveFloatingPanelPositionClasses(
                  floatingPos.snappedEdge,
                  floatingPos.normalizedY,
                )}`}
              >
                {!floatingExpanded ? (
                  <button
                    type="button"
                    onClick={() => setFloatingExpanded(true)}
                    className={`inline-flex min-h-[44px] items-center gap-2 rounded-full border bg-[#0B0E14]/95 px-3.5 py-2 text-xs font-bold text-white shadow-xl backdrop-blur cursor-pointer ${
                      privacyScreen.enabled ? 'border-[#8B5CF6]' : 'border-[#00E5FF]'
                    }`}
                  >
                    <span
                      className={`h-2.5 w-2.5 rounded-full ${
                        privacyScreen.enabled
                          ? 'bg-[#8B5CF6]'
                          : isRecording
                            ? 'bg-[#EF4444]'
                            : 'bg-[#00E5FF]'
                      }`}
                    />
                    <span>{privacyScreen.enabled ? 'PRIVACY' : 'TGK FLOAT'}</span>
                    <span className="font-mono text-[10px] text-[#94A3B8]">
                      {telemetry.streamFps}fps
                    </span>
                  </button>
                ) : (
                  <div className="w-[280px] max-w-[calc(100vw-3rem)] rounded-xl border border-[#00E5FF]/60 bg-[#0B0E14]/95 p-3 shadow-2xl backdrop-blur">
                    {/* Draggable Header Bar */}
                    <div
                      onPointerDown={() => setIsDraggingPanel(true)}
                      className="mb-2.5 flex items-center justify-between gap-2 border-b border-[#1F2737] pb-2 select-none"
                    >
                      <div className="flex items-center gap-1.5 text-[11px] font-bold tracking-wide text-[#00E5FF]">
                        <GripVertical className="h-3.5 w-3.5 cursor-grab" />
                        <span>FLOATING PANEL</span>
                      </div>
                      <div className="flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={cycleFloatingDockCorner}
                          title="Move panel to opposite edge"
                          aria-label="Move floating panel edge"
                          className="rounded border border-[#262F42] bg-[#181D28] px-1.5 py-0.5 text-[10px] font-mono text-[#CBD5E1] hover:text-white cursor-pointer"
                        >
                          {floatingPos.snappedEdge}
                        </button>
                        <button
                          type="button"
                          onClick={() => setFloatingExpanded(false)}
                          className="rounded border border-[#262F42] bg-[#181D28] px-1.5 py-0.5 text-[10px] text-[#94A3B8] hover:text-white cursor-pointer"
                        >
                          Min
                        </button>
                      </div>
                    </div>

                    {/* 5 Floating Dock Tabs */}
                    <div className="mb-2.5 grid grid-cols-5 gap-1">
                      {(
                        [
                          { id: 'CONTROLS', label: 'Ctrl' },
                          { id: 'AUDIO', label: 'Audio' },
                          { id: 'SCENES', label: 'Scene' },
                          { id: 'CHAT', label: 'Chat' },
                          { id: 'STATS', label: 'Stats' },
                        ] as const
                      ).map((tab) => (
                        <button
                          key={tab.id}
                          type="button"
                          onClick={() => setFloatingTab(tab.id)}
                          className={`rounded-md py-1.5 text-[10px] font-semibold transition-colors cursor-pointer ${
                            floatingTab === tab.id
                              ? 'bg-[#287BFF] text-white'
                              : 'bg-[#181D28] text-[#94A3B8] hover:text-white'
                          }`}
                        >
                          {tab.label}
                        </button>
                      ))}
                    </div>

                    {/* Active Floating Panel Tab Body */}
                    {floatingTab === 'CONTROLS' && (
                      <div className="space-y-2">
                        <div className="grid grid-cols-2 gap-2">
                          <button
                            type="button"
                            onClick={onToggleRecording}
                            className={`inline-flex min-h-[36px] items-center justify-center gap-1.5 rounded-lg text-[11px] font-semibold cursor-pointer ${
                              isRecording
                                ? 'bg-[#EF4444] text-white'
                                : 'bg-[#181D28] text-[#CBD5E1] hover:text-white'
                            }`}
                          >
                            <Disc className="h-3.5 w-3.5" />
                            <span>
                              {isRecording ? `Stop (${recordingDurationSec}s)` : 'Record'}
                            </span>
                          </button>

                          <button
                            type="button"
                            onClick={() => onUpdateBus('mic', { muted: !micBus.muted })}
                            className={`inline-flex min-h-[36px] items-center justify-center gap-1.5 rounded-lg text-[11px] font-semibold cursor-pointer ${
                              effectiveAudio.micEffectivelyMuted
                                ? 'bg-[#F59E0B] text-[#0B0E14]'
                                : 'bg-[#181D28] text-[#CBD5E1] hover:text-white'
                            }`}
                          >
                            {effectiveAudio.micEffectivelyMuted ? (
                              <MicOff className="h-3.5 w-3.5" />
                            ) : (
                              <Mic className="h-3.5 w-3.5" />
                            )}
                            <span>
                              {effectiveAudio.micEffectivelyMuted ? 'Mic Muted' : 'Mic Live'}
                            </span>
                          </button>
                        </div>

                        <button
                          type="button"
                          onClick={() =>
                            setPrivacyScreen((prev) => ({ ...prev, enabled: !prev.enabled }))
                          }
                          className={`inline-flex min-h-[36px] w-full items-center justify-center gap-1.5 rounded-lg text-[11px] font-bold cursor-pointer ${
                            privacyScreen.enabled
                              ? 'bg-[#8B5CF6] text-white'
                              : 'bg-[#287BFF] text-white hover:bg-[#1E6CE8]'
                          }`}
                        >
                          {privacyScreen.enabled ? (
                            <EyeOff className="h-3.5 w-3.5" />
                          ) : (
                            <Eye className="h-3.5 w-3.5" />
                          )}
                          <span>
                            {privacyScreen.enabled
                              ? 'Disable Privacy Screen'
                              : 'Enable Privacy Screen'}
                          </span>
                        </button>
                      </div>
                    )}

                    {floatingTab === 'AUDIO' && (
                      <div className="space-y-2.5 text-[11px]">
                        <div>
                          <div className="mb-1 flex items-center justify-between text-[#CBD5E1]">
                            <span>Mic Volume</span>
                            <span className="font-mono text-[#00E5FF]">
                              {Math.round(micBus.volume * 100)}%
                            </span>
                          </div>
                          <input
                            type="range"
                            aria-label="Floating panel microphone volume"
                            min={0}
                            max={150}
                            value={Math.round(micBus.volume * 100)}
                            onChange={(e) =>
                              onUpdateBus('mic', { volume: Number(e.target.value) / 100 })
                            }
                            className="w-full accent-[#00E5FF]"
                          />
                        </div>
                        <div>
                          <div className="mb-1 flex items-center justify-between text-[#CBD5E1]">
                            <span>Internal Game Audio</span>
                            <span className="font-mono text-[#8B5CF6]">
                              {internalAudioSupported && internalAudioPolicyPermitted
                                ? `${Math.round(gameBus.volume * 100)}%`
                                : 'Blocked'}
                            </span>
                          </div>
                          <input
                            type="range"
                            aria-label="Floating panel internal game audio volume"
                            min={0}
                            max={150}
                            disabled={!internalAudioSupported || !internalAudioPolicyPermitted}
                            value={Math.round(gameBus.volume * 100)}
                            onChange={(e) =>
                              onUpdateBus('game', { volume: Number(e.target.value) / 100 })
                            }
                            className="w-full accent-[#8B5CF6] disabled:opacity-40"
                          />
                        </div>
                        <div className="grid grid-cols-2 gap-1.5">
                          <button
                            type="button"
                            onClick={() => onUpdateBus('mic', { muted: !micBus.muted })}
                            className="rounded-md bg-[#181D28] py-1.5 text-[10px] font-semibold text-white cursor-pointer"
                          >
                            {micBus.muted ? 'Unmute Mic' : 'Mute Mic'}
                          </button>
                          <button
                            type="button"
                            onClick={() => onUpdateBus('game', { muted: !gameBus.muted })}
                            className="rounded-md bg-[#181D28] py-1.5 text-[10px] font-semibold text-white cursor-pointer"
                          >
                            {gameBus.muted ? 'Unmute Game' : 'Mute Game'}
                          </button>
                        </div>
                      </div>
                    )}

                    {floatingTab === 'SCENES' && (
                      <div className="space-y-1.5">
                        {scenes.slice(0, 4).map((scene) => {
                          const active = scene.id === activeScene.id;
                          return (
                            <button
                              key={scene.id}
                              type="button"
                              onClick={() => onSelectScene(scene.id)}
                              className={`flex w-full items-center justify-between rounded-lg px-2.5 py-2 text-left text-[11px] font-medium cursor-pointer ${
                                active
                                  ? 'bg-[#287BFF] text-white'
                                  : 'bg-[#181D28] text-[#CBD5E1] hover:text-white'
                              }`}
                            >
                              <span className="truncate">{scene.name}</span>
                              {active && <span className="font-mono text-[9px]">LIVE</span>}
                            </button>
                          );
                        })}
                      </div>
                    )}

                    {floatingTab === 'CHAT' && (
                      <div className="rounded-lg border border-[#1F2737] bg-[#181D28] p-2.5 text-[11px] text-[#94A3B8]">
                        <div className="mb-1 flex items-center gap-1.5 font-semibold text-white">
                          <MessageSquare className="h-3.5 w-3.5 text-[#00E5FF]" />
                          <span>Unified Live Chat</span>
                        </div>
                        <p className="leading-relaxed">
                          {selectedDestinationsCount} destination(s) selected. Authorized YouTube
                          Live Chat &amp; Meta Graph Live Comments stream directly into this dock on
                          Android.
                        </p>
                      </div>
                    )}

                    {floatingTab === 'STATS' && (
                      <div className="space-y-1.5 rounded-lg border border-[#1F2737] bg-[#181D28] p-2.5 font-mono text-[10px]">
                        <div className="flex justify-between">
                          <span className="text-[#94A3B8]">Health</span>
                          <span className={healthBadgeColor}>{telemetry.streamHealth}</span>
                        </div>
                        <div className="flex justify-between">
                          <span className="text-[#94A3B8]">Game / Stream FPS</span>
                          <span className="text-white">
                            {telemetry.gameplayFps} / {telemetry.streamFps}
                          </span>
                        </div>
                        <div className="flex justify-between">
                          <span className="text-[#94A3B8]">Bitrate / RTT</span>
                          <span className="text-[#00E5FF]">
                            {telemetry.bitrateKbps} kbps · {telemetry.networkLatencyMs}ms
                          </span>
                        </div>
                        <div className="flex justify-between">
                          <span className="text-[#94A3B8]">Battery / Thermal</span>
                          <span className="text-white">
                            {batteryPercent}% · {thermalStatus}
                          </span>
                        </div>
                      </div>
                    )}

                    {/* Return to TGK Studio Action */}
                    <button
                      type="button"
                      onClick={onReturnToStudio}
                      className="mt-2.5 inline-flex min-h-[34px] w-full items-center justify-center gap-1.5 rounded-lg border border-[#262F42] bg-[#181D28] text-[11px] font-semibold text-[#00E5FF] transition-colors hover:border-[#00E5FF] cursor-pointer"
                    >
                      <ArrowLeft className="h-3.5 w-3.5" />
                      <span>Return to TGK Studio</span>
                    </button>
                  </div>
                )}
              </div>
            )}
          </div>

          {/* Separate Microphone & Internal Device Audio Metering Deck */}
          <div className="grid grid-cols-1 gap-4 rounded-xl border border-[#262F42] bg-[#181D28] p-4 sm:grid-cols-2">
            <div className="space-y-2">
              <div className="flex items-center justify-between text-xs">
                <span className="inline-flex items-center gap-1.5 font-semibold text-white">
                  {effectiveAudio.micEffectivelyMuted ? (
                    <MicOff className="h-4 w-4 text-[#F59E0B]" />
                  ) : (
                    <Mic className="h-4 w-4 text-[#00E5FF]" />
                  )}
                  <span>Microphone Bus (AudioRecord)</span>
                </span>
                <span className="font-mono text-[#00E5FF]">
                  {effectiveAudio.micEffectivelyMuted ? 'MUTED' : `${Math.round(micLevelDb)} dBFS`}
                </span>
              </div>
              <div className="h-2 overflow-hidden rounded-full bg-[#0B0E14]">
                <div
                  className={`h-full rounded-full bg-[#00E5FF] transition-all ${dbToMeterWidthClass(
                    micLevelDb,
                    effectiveAudio.micEffectivelyMuted,
                  )}`}
                />
              </div>
              <div className="flex items-center gap-3">
                <input
                  type="range"
                  aria-label="Screencast microphone gain"
                  min={0}
                  max={150}
                  value={Math.round(micBus.volume * 100)}
                  onChange={(e) => onUpdateBus('mic', { volume: Number(e.target.value) / 100 })}
                  className="flex-1 accent-[#00E5FF]"
                />
                <span className="w-10 text-right font-mono text-xs text-[#CBD5E1]">
                  {Math.round(micBus.volume * 100)}%
                </span>
              </div>
            </div>

            <div className="space-y-2">
              <div className="flex items-center justify-between text-xs">
                <span className="inline-flex items-center gap-1.5 font-semibold text-white">
                  {effectiveAudio.internalAudioEffectivelyMuted ? (
                    <VolumeX className="h-4 w-4 text-[#F59E0B]" />
                  ) : (
                    <Volume2 className="h-4 w-4 text-[#8B5CF6]" />
                  )}
                  <span>Internal Device Audio (API 29+)</span>
                </span>
                <span className="font-mono text-[#8B5CF6]">
                  {!internalAudioSupported
                    ? 'API < 29'
                    : !internalAudioPolicyPermitted
                      ? 'APP RESTRICTED'
                      : effectiveAudio.internalAudioEffectivelyMuted
                        ? 'MUTED'
                        : 'READY'}
                </span>
              </div>
              <div className="h-2 overflow-hidden rounded-full bg-[#0B0E14]">
                <div
                  className={`h-full rounded-full bg-[#8B5CF6] transition-all ${dbToMeterWidthClass(
                    isScreenCaptureLive ? -20 : -60,
                    effectiveAudio.internalAudioEffectivelyMuted,
                  )}`}
                />
              </div>
              <div className="flex items-center gap-3">
                <input
                  type="range"
                  aria-label="Screencast internal device audio gain"
                  min={0}
                  max={150}
                  disabled={!internalAudioSupported || !internalAudioPolicyPermitted}
                  value={Math.round(gameBus.volume * 100)}
                  onChange={(e) => onUpdateBus('game', { volume: Number(e.target.value) / 100 })}
                  className="flex-1 accent-[#8B5CF6] disabled:opacity-40"
                />
                <span className="w-10 text-right font-mono text-xs text-[#CBD5E1]">
                  {Math.round(gameBus.volume * 100)}%
                </span>
              </div>
            </div>
          </div>
        </div>

        {/* Right Control Column: Capture Mode, Dual Composition, Presets, Privacy & Android Compliance */}
        <div className="space-y-4 lg:col-span-4">
          {/* Capture Mode & Orientation Composition */}
          <div className="space-y-3 rounded-xl border border-[#262F42] bg-[#181D28] p-4">
            <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wider text-white">
              <Smartphone className="h-4 w-4 text-[#00E5FF]" />
              <span>Capture Mode &amp; Composition</span>
            </div>

            <div className="grid grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => handleSelectCaptureMode('FULL_SCREEN')}
                className={`rounded-lg border px-3 py-2 text-xs font-semibold transition-colors cursor-pointer ${
                  captureMode === 'FULL_SCREEN'
                    ? 'border-[#287BFF] bg-[#287BFF] text-white'
                    : 'border-[#262F42] bg-[#11151E] text-[#94A3B8] hover:text-white'
                }`}
              >
                Full Screen
              </button>
              <button
                type="button"
                onClick={() => handleSelectCaptureMode('SELECTED_APP')}
                className={`rounded-lg border px-3 py-2 text-xs font-semibold transition-colors cursor-pointer ${
                  captureMode === 'SELECTED_APP'
                    ? 'border-[#287BFF] bg-[#287BFF] text-white'
                    : 'border-[#262F42] bg-[#11151E] text-[#94A3B8] hover:text-white'
                }`}
              >
                Selected App (API 34+)
              </button>
            </div>

            <div className="grid grid-cols-3 gap-2">
              {(
                [
                  { id: 'LANDSCAPE_16_9', label: '16:9' },
                  { id: 'PORTRAIT_9_16', label: '9:16' },
                  { id: 'DUAL_INDEPENDENT_9_16_AND_16_9', label: 'Dual 9:16+16:9' },
                ] as const
              ).map((opt) => (
                <button
                  key={opt.id}
                  type="button"
                  onClick={() => handleSelectComposition(opt.id)}
                  className={`rounded-lg border px-2 py-2 text-[11px] font-semibold transition-colors cursor-pointer ${
                    compositionLayout === opt.id
                      ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                      : 'border-[#262F42] bg-[#11151E] text-[#94A3B8] hover:text-white'
                  }`}
                >
                  {opt.label}
                </button>
              ))}
            </div>
          </div>

          {/* Performance Presets */}
          <div className="space-y-2.5 rounded-xl border border-[#262F42] bg-[#181D28] p-4">
            <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wider text-white">
              <Cpu className="h-4 w-4 text-[#00E5FF]" />
              <span>Performance Presets</span>
            </div>
            <div className="space-y-2">
              {(Object.keys(GAMING_PERFORMANCE_PRESETS) as GamingPerformancePresetId[]).map(
                (id) => {
                  const p = GAMING_PERFORMANCE_PRESETS[id];
                  const active = presetId === id;
                  return (
                    <button
                      key={id}
                      type="button"
                      onClick={() => handleSelectPreset(id)}
                      className={`w-full rounded-lg border p-2.5 text-left transition-colors cursor-pointer ${
                        active
                          ? 'border-[#00E5FF] bg-[#00E5FF]/10'
                          : 'border-[#262F42] bg-[#11151E] hover:border-[#3A4660]'
                      }`}
                    >
                      <div className="flex items-center justify-between text-xs font-semibold text-white">
                        <span>{p.displayName}</span>
                        <span className="font-mono text-[10px] text-[#00E5FF]">
                          {p.targetFps}fps · {p.targetBitrateKbps} kbps
                        </span>
                      </div>
                      <p className="mt-0.5 text-[11px] text-[#94A3B8]">{p.summary}</p>
                    </button>
                  );
                },
              )}
            </div>
          </div>

          {/* Privacy Screen Settings & Android Capture Compliance */}
          <div className="space-y-3 rounded-xl border border-[#262F42] bg-[#181D28] p-4">
            <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wider text-white">
              <Shield className="h-4 w-4 text-[#8B5CF6]" />
              <span>Privacy &amp; Android Compliance</span>
            </div>

            <div className="space-y-2 text-xs">
              <label className="flex items-center justify-between gap-2 text-[#CBD5E1]">
                <span>Mute Mic during Privacy Screen</span>
                <input
                  type="checkbox"
                  checked={privacyScreen.muteMicDuringPrivacy}
                  onChange={(e) =>
                    setPrivacyScreen((prev) => ({
                      ...prev,
                      muteMicDuringPrivacy: e.target.checked,
                    }))
                  }
                  className="h-4 w-4 accent-[#8B5CF6]"
                />
              </label>

              <label className="flex items-center justify-between gap-2 text-[#CBD5E1]">
                <span>Mute Game Audio during Privacy</span>
                <input
                  type="checkbox"
                  checked={privacyScreen.muteInternalAudioDuringPrivacy}
                  onChange={(e) =>
                    setPrivacyScreen((prev) => ({
                      ...prev,
                      muteInternalAudioDuringPrivacy: e.target.checked,
                    }))
                  }
                  className="h-4 w-4 accent-[#8B5CF6]"
                />
              </label>
            </div>

            <div className="border-t border-[#262F42] pt-3 space-y-2 text-[11px]">
              <div className="flex items-center justify-between">
                <span className="text-[#94A3B8]">Simulated Android API</span>
                <select
                  aria-label="Simulated Android API Level"
                  value={androidApiLevel}
                  onChange={(e) => setAndroidApiLevel(Number(e.target.value))}
                  className="rounded border border-[#262F42] bg-[#11151E] px-2 py-1 font-mono text-[11px] text-white"
                >
                  <option value={35}>API 35 (Android 15)</option>
                  <option value={34}>API 34 (Android 14)</option>
                  <option value={33}>API 33 (Android 13)</option>
                  <option value={28}>API 28 (Android 9)</option>
                </select>
              </div>

              <div className="flex items-center justify-between">
                <span className="text-[#94A3B8]">Thermal Monitor State</span>
                <select
                  aria-label="Thermal Monitor State"
                  value={thermalStatus}
                  onChange={(e) => setThermalStatus(e.target.value as GamingThermalStatus)}
                  className="rounded border border-[#262F42] bg-[#11151E] px-2 py-1 font-mono text-[11px] text-white"
                >
                  <option value="NOMINAL">NOMINAL</option>
                  <option value="MODERATE">MODERATE</option>
                  <option value="SEVERE">SEVERE</option>
                  <option value="CRITICAL">CRITICAL</option>
                </select>
              </div>

              <div className="grid grid-cols-2 gap-1.5 pt-1">
                <button
                  type="button"
                  onClick={() => setProtectedContentDetected((v) => !v)}
                  className={`rounded-lg border px-2 py-1.5 text-[10px] font-semibold cursor-pointer ${
                    protectedContentDetected
                      ? 'border-[#F59E0B] bg-[#F59E0B]/20 text-[#FCD34D]'
                      : 'border-[#262F42] bg-[#11151E] text-[#CBD5E1]'
                  }`}
                >
                  {protectedContentDetected ? 'Clear FLAG_SECURE' : 'Test FLAG_SECURE'}
                </button>
                <button
                  type="button"
                  onClick={handleToggleOverlayPermission}
                  className="rounded-lg border border-[#262F42] bg-[#11151E] px-2 py-1.5 text-[10px] font-semibold text-[#CBD5E1] cursor-pointer"
                >
                  {overlayPermissionGranted ? 'Revoke Overlay Perm' : 'Grant Overlay Perm'}
                </button>
                <button
                  type="button"
                  onClick={() => setInternalAudioPolicyPermitted((v) => !v)}
                  className="rounded-lg border border-[#262F42] bg-[#11151E] px-2 py-1.5 text-[10px] font-semibold text-[#CBD5E1] cursor-pointer"
                >
                  {internalAudioPolicyPermitted ? 'Restrict Game Audio' : 'Allow Game Audio'}
                </button>
                <button
                  type="button"
                  onClick={handleRevokeMediaProjection}
                  className="rounded-lg border border-[#EF4444]/40 bg-[#EF4444]/10 px-2 py-1.5 text-[10px] font-semibold text-[#FCA5A5] cursor-pointer"
                >
                  Revoke Projection
                </button>
              </div>

              <div className="flex items-center justify-between pt-1 text-[10px] text-[#94A3B8]">
                <span className="inline-flex items-center gap-1">
                  <CheckCircle2 className="h-3.5 w-3.5 text-[#10B981]" />
                  <span>HW Encoders: {maxHardwareEncoders}</span>
                </span>
                <span className="inline-flex items-center gap-1">
                  <Activity className="h-3.5 w-3.5 text-[#00E5FF]" />
                  <span>
                    <Sliders className="inline h-3 w-3 mr-0.5" />
                    <Layers className="inline h-3 w-3 mr-0.5" />
                    Battery {batteryPercent}%
                  </span>
                </span>
              </div>
              <div className="flex items-center justify-between gap-2 pt-0.5">
                <label className="text-[10px] text-[#94A3B8]" htmlFor="gaming-battery-range">
                  Battery Level
                </label>
                <input
                  id="gaming-battery-range"
                  type="range"
                  min={5}
                  max={100}
                  value={batteryPercent}
                  onChange={(e) => setBatteryPercent(Number(e.target.value))}
                  className="w-28 accent-[#00E5FF]"
                />
                <button
                  type="button"
                  onClick={() => setIsCharging((c) => !c)}
                  className="rounded border border-[#262F42] bg-[#11151E] px-1.5 py-0.5 text-[10px] text-[#CBD5E1] cursor-pointer"
                >
                  {isCharging ? 'AC' : 'BAT'}
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
