import React, { useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  ArrowRight,
  Camera,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Cpu,
  Mic,
  MicOff,
  Monitor,
  Radio,
  Sparkles,
  Tv,
  Upload,
  Zap,
} from 'lucide-react';
import {
  BroadcastCategory,
  BroadcastEncoderChoice,
  BroadcastOrientationMode,
  BroadcastPrepDraft,
  BroadcastPrivacy,
  BroadcastStreamingMode,
} from '../../studio/broadcastPrep';
import {
  EASY_SETUP_STEPS,
  EasyQualityPresetId,
  EasySetupStepNumber,
  READY_MADE_SCENES,
  StudioExperienceMode,
  describeOrientationPlain,
  describeSourcePlain,
  recommendEasyStreamQuality,
  validateEasySetupStep,
} from '../../studio/easyProUx';
import {
  AudioBusConfig,
  AudioInputDevice,
  CapacityEvaluation,
  OverlayLayer,
  StreamDestination,
  StudioScene,
} from '../../studio/studioEngine';
import { OverlayCanvasRenderer } from './OverlayCanvasRenderer';

interface BroadcastPrepWizardViewProps {
  experienceMode: StudioExperienceMode;
  onExperienceModeChange: (mode: StudioExperienceMode) => void;
  draft: BroadcastPrepDraft;
  onUpdateDraft: (patch: Partial<BroadcastPrepDraft>) => void;
  destinations: StreamDestination[];
  onToggleDestination: (id: string) => void;
  onOpenMultiStream: () => void;
  capacity: CapacityEvaluation;
  audioInputs: AudioInputDevice[];
  selectedMicId: string;
  onSelectMic: (id: string) => void;
  micLevelDb: number;
  micBus: AudioBusConfig;
  gameBus: AudioBusConfig;
  onUpdateBus: (busId: 'mic' | 'game', patch: Partial<AudioBusConfig>) => void;
  scenes: StudioScene[];
  activeSceneId: string;
  onSelectScene: (sceneId: string) => void;
  overlays: OverlayLayer[];
  activeStream: MediaStream | null;
  captureSource: 'NONE' | 'CAMERA_FRONT' | 'CAMERA_BACK' | 'SCREEN';
  onStartCamera: (facing: 'user' | 'environment') => void;
  onStartScreenCapture: () => void;
  onOneTapQuickSetup: (mode: 'CAMERA' | 'SCREEN_GAME') => void;
  onConfirmAndEnterConsole: () => void;
  onSkipToConsole: () => void;
}

const CATEGORIES: BroadcastCategory[] = [
  'Gaming',
  'Science & Technology',
  'Music',
  'Education',
  'Entertainment',
  'People & Blogs',
];

const PRIVACY_OPTIONS: Array<{ id: BroadcastPrivacy; label: string }> = [
  { id: 'PUBLIC', label: 'Public' },
  { id: 'UNLISTED', label: 'Unlisted' },
  { id: 'PRIVATE', label: 'Private' },
];

const QUALITY_PRESETS: Array<{
  id: EasyQualityPresetId;
  title: string;
  badge: string;
}> = [
  { id: 'AUTO', title: 'Auto (Recommended)', badge: 'Best' },
  { id: 'FULL_HD_1080', title: 'Full HD 1080p', badge: 'Sharp' },
  { id: 'HD_720', title: 'HD 720p', badge: 'Smooth' },
  { id: 'DATA_SAVER_540', title: 'Data Saver 540p', badge: 'Low Data' },
];

export const BroadcastPrepWizardView: React.FC<BroadcastPrepWizardViewProps> = ({
  experienceMode,
  onExperienceModeChange,
  draft,
  onUpdateDraft,
  destinations,
  onToggleDestination,
  onOpenMultiStream,
  capacity,
  audioInputs,
  selectedMicId,
  onSelectMic,
  micLevelDb,
  micBus,
  gameBus,
  onUpdateBus,
  scenes,
  activeSceneId,
  onSelectScene,
  overlays,
  activeStream,
  captureSource,
  onStartCamera,
  onStartScreenCapture,
  onOneTapQuickSetup,
  onConfirmAndEnterConsole,
  onSkipToConsole,
}) => {
  const isPro = experienceMode === 'PRO';
  const currentStep = Math.min(6, Math.max(1, draft.step)) as EasySetupStepNumber;

  const [stepError, setStepError] = useState<string | null>(null);
  const [selectedQualityPreset, setSelectedQualityPreset] =
    useState<EasyQualityPresetId>('AUTO');
  const [showMoreSources, setShowMoreSources] = useState<boolean>(
    draft.mode === 'VTUBER' || draft.mode === 'EXTERNAL_VIDEO',
  );
  const [showAdvancedAudio, setShowAdvancedAudio] = useState<boolean>(isPro);
  const [showAdvancedQuality, setShowAdvancedQuality] = useState<boolean>(isPro);
  const [showExtraDetails, setShowExtraDetails] = useState<boolean>(false);

  const previewVideoRef = useRef<HTMLVideoElement | null>(null);

  useEffect(() => {
    const el = previewVideoRef.current;
    if (!el) return;
    el.srcObject = activeStream;
    if (activeStream) {
      el.play().catch(() => {
        /* autoplay policy fallback */
      });
    }
  }, [activeStream, currentStep]);

  const selectedDestinations = destinations.filter((d) => d.selected);
  const selectedMic =
    audioInputs.find((d) => d.id === selectedMicId) ?? audioInputs[0] ?? null;
  const meterPercent = Math.max(0, Math.min(100, ((micLevelDb + 60) / 60) * 100));

  const autoRecommendation = recommendEasyStreamQuality({
    sourceMode: draft.mode,
    estimatedUploadMbps: 10,
    maxHardwareEncoders: capacity.maxHardwareEncoders,
    selectedPreset: selectedQualityPreset,
  });

  const handleApplyQualityPreset = (presetId: EasyQualityPresetId) => {
    setSelectedQualityPreset(presetId);
    const rec = recommendEasyStreamQuality({
      sourceMode: draft.mode,
      estimatedUploadMbps: 10,
      maxHardwareEncoders: capacity.maxHardwareEncoders,
      selectedPreset: presetId,
    });
    onUpdateDraft({
      resolutionPreset: rec.resolutionPreset,
      fps: rec.fps,
      bitrateKbps: rec.bitrateKbps,
      encoder: rec.encoder,
    });
    setStepError(null);
  };

  const handleNext = () => {
    const check = validateEasySetupStep({
      step: currentStep,
      draft,
      selectedDestinationsCount: selectedDestinations.length,
      maxHardwareEncoders: capacity.maxHardwareEncoders,
    });
    if (!check.valid) {
      setStepError(check.error);
      return;
    }
    setStepError(null);
    if (currentStep < 6) {
      // In Easy Mode, sync the recommended resolution/FPS/bitrate into the draft when leaving Step 1 or Step 4
      const patch: Partial<BroadcastPrepDraft> = {
        step: (currentStep + 1) as BroadcastPrepDraft['step'],
      };
      if (!isPro && (currentStep === 1 || currentStep === 4)) {
        patch.resolutionPreset = autoRecommendation.resolutionPreset;
        patch.fps = autoRecommendation.fps;
        patch.bitrateKbps = autoRecommendation.bitrateKbps;
        patch.encoder = autoRecommendation.encoder;
      }
      onUpdateDraft(patch);
    }
  };

  const handleBack = () => {
    setStepError(null);
    if (currentStep > 1) {
      onUpdateDraft({ step: (currentStep - 1) as BroadcastPrepDraft['step'] });
    }
  };

  const handleStartLiveNow = () => {
    const check = validateEasySetupStep({
      step: 6,
      draft,
      selectedDestinationsCount: selectedDestinations.length,
      maxHardwareEncoders: capacity.maxHardwareEncoders,
    });
    if (!check.valid) {
      setStepError(check.error);
      return;
    }
    if (!isPro) {
      onUpdateDraft({
        resolutionPreset: autoRecommendation.resolutionPreset,
        fps: autoRecommendation.fps,
        bitrateKbps: autoRecommendation.bitrateKbps,
        encoder: autoRecommendation.encoder,
      });
    }
    setStepError(null);
    onConfirmAndEnterConsole();
  };

  const handleThumbnailUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    if (!file.type.startsWith('image/')) {
      setStepError('Please pick a PNG or JPEG image for your thumbnail.');
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        onUpdateDraft({
          thumbnailPreset: 'CUSTOM_UPLOAD',
          thumbnailDataUrl: reader.result,
        });
        setStepError(null);
      }
    };
    reader.readAsDataURL(file);
  };

  const stepMeta = EASY_SETUP_STEPS[currentStep - 1];

  return (
    <div className="space-y-5 max-w-4xl mx-auto">
      {/* Clean 6-Step Progress Header */}
      <section className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 space-y-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <div className="font-mono text-xs font-semibold text-[#00E5FF]">
              Step {currentStep} of 6 · {isPro ? 'Pro Setup' : 'Easy Setup'}
            </div>
            <h1 className="mt-0.5 text-xl font-semibold text-white">{stepMeta.title}</h1>
            <p className="mt-1 text-xs text-[#94A3B8]">{stepMeta.helperText}</p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {!isPro && currentStep < 5 && (
              <button
                type="button"
                data-testid="wizard-one-tap-btn"
                onClick={() =>
                  onOneTapQuickSetup(
                    draft.mode === 'SCREEN_GAME' ? 'SCREEN_GAME' : 'CAMERA',
                  )
                }
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#00E5FF]/45 bg-[#00E5FF]/10 px-3 py-2 text-xs font-semibold text-[#00E5FF] hover:bg-[#00E5FF]/20 cursor-pointer"
              >
                <Zap className="h-3.5 w-3.5" />
                <span>One-Tap Setup</span>
              </button>
            )}
            <button
              type="button"
              onClick={onSkipToConsole}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#2E3950] bg-[#11151E] px-3 py-2 text-xs font-medium text-[#CBD5E1] hover:border-[#00E5FF]/50 hover:text-white cursor-pointer"
            >
              <Radio className="h-3.5 w-3.5 text-[#00E5FF]" />
              <span>Live Studio</span>
            </button>
          </div>
        </div>

        {/* Interactive 6-Step Bar (compact single-row on mobile to keep source cards above fold) */}
        <div className="grid grid-cols-6 gap-1 sm:gap-1.5">
          {EASY_SETUP_STEPS.map((s) => {
            const active = s.step === currentStep;
            const done = s.step < currentStep;
            return (
              <button
                key={s.step}
                type="button"
                data-testid={`setup-step-tab-${s.step}`}
                onClick={() => {
                  setStepError(null);
                  onUpdateDraft({ step: s.step });
                }}
                className={`rounded-lg border px-1.5 py-1.5 sm:px-2.5 sm:py-2 text-left cursor-pointer ${
                  active
                    ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                    : done
                      ? 'border-[#287BFF]/45 bg-[#287BFF]/10 text-[#CBD5E1]'
                      : 'border-[#232B3D] bg-[#11151E] text-[#94A3B8] hover:text-white'
                }`}
              >
                <div className="font-mono text-[10px] tabular-nums">
                  {done ? '✓' : `0${s.step}`}
                </div>
                <div className="truncate text-[10px] sm:text-xs font-medium">
                  {s.shortLabel}
                </div>
              </button>
            );
          })}
        </div>
      </section>

      {stepError && (
        <div
          role="alert"
          className="flex items-start gap-2.5 rounded-xl border border-[#F59E0B]/50 bg-[#181D28] px-4 py-3 text-xs text-[#FDE68A]"
        >
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-[#F59E0B]" />
          <span>{stepError}</span>
        </div>
      )}

      {/* Active Step Card */}
      <section
        data-testid={`stream-setup-step-${currentStep}`}
        className="rounded-xl border border-[#262F42] bg-[#181D28] p-5 sm:p-6 space-y-5"
      >
        {/* STEP 1: Choose Camera or Screen */}
        {currentStep === 1 && (
          <div className="space-y-4">
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <button
                type="button"
                data-testid="setup-choose-camera"
                onClick={() => {
                  setStepError(null);
                  onUpdateDraft({ mode: 'CAMERA', enableInternalAudio: false });
                }}
                className={`flex flex-col items-start gap-3 rounded-xl border p-5 text-left transition-colors cursor-pointer ${
                  draft.mode === 'CAMERA'
                    ? 'border-[#00E5FF] bg-[#287BFF]/15'
                    : 'border-[#232B3D] bg-[#11151E] hover:border-[#3A4660]'
                }`}
              >
                <div className="flex w-full items-center justify-between">
                  <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-[#00E5FF]/15 text-[#00E5FF]">
                    <Camera className="h-5 w-5" />
                  </div>
                  {draft.mode === 'CAMERA' && (
                    <span className="font-mono text-xs font-semibold text-[#00E5FF]">
                      SELECTED
                    </span>
                  )}
                </div>
                <div>
                  <div className="text-base font-semibold text-white">Camera</div>
                  <p className="mt-1 text-xs leading-relaxed text-[#94A3B8]">
                    Go live using your front or back camera. Great for vlogs, talk shows, music,
                    and live events.
                  </p>
                </div>
              </button>

              <button
                type="button"
                data-testid="setup-choose-screen"
                onClick={() => {
                  setStepError(null);
                  onUpdateDraft({ mode: 'SCREEN_GAME', enableInternalAudio: true });
                }}
                className={`flex flex-col items-start gap-3 rounded-xl border p-5 text-left transition-colors cursor-pointer ${
                  draft.mode === 'SCREEN_GAME'
                    ? 'border-[#00E5FF] bg-[#287BFF]/15'
                    : 'border-[#232B3D] bg-[#11151E] hover:border-[#3A4660]'
                }`}
              >
                <div className="flex w-full items-center justify-between">
                  <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-[#287BFF]/15 text-[#287BFF]">
                    <Monitor className="h-5 w-5" />
                  </div>
                  {draft.mode === 'SCREEN_GAME' && (
                    <span className="font-mono text-xs font-semibold text-[#00E5FF]">
                      SELECTED
                    </span>
                  )}
                </div>
                <div>
                  <div className="text-base font-semibold text-white">Screen</div>
                  <p className="mt-1 text-xs leading-relaxed text-[#94A3B8]">
                    Share mobile games or apps from your screen with game audio and floating
                    controls.
                  </p>
                </div>
              </button>
            </div>

            {/* Expandable More Sources (VTuber & External Capture preserved without cluttering Step 1) */}
            <div className="rounded-lg border border-[#232B3D] bg-[#11151E]">
              <button
                type="button"
                onClick={() => setShowMoreSources((prev) => !prev)}
                aria-expanded={showMoreSources}
                className="flex w-full items-center justify-between px-4 py-3 text-xs font-medium text-[#CBD5E1] hover:text-white cursor-pointer"
              >
                <span>More sources (VTuber Avatar, External USB Capture)</span>
                {showMoreSources ? (
                  <ChevronUp className="h-4 w-4 text-[#94A3B8]" />
                ) : (
                  <ChevronDown className="h-4 w-4 text-[#94A3B8]" />
                )}
              </button>
              {showMoreSources && (
                <div className="grid grid-cols-1 gap-3 border-t border-[#232B3D] p-4 sm:grid-cols-2">
                  <button
                    type="button"
                    onClick={() => {
                      setStepError(null);
                      onUpdateDraft({ mode: 'VTUBER', orientationMode: 'PORTRAIT_9_16' });
                    }}
                    className={`flex items-start gap-3 rounded-lg border p-3.5 text-left cursor-pointer ${
                      draft.mode === 'VTUBER'
                        ? 'border-[#8B5CF6] bg-[#8B5CF6]/15'
                        : 'border-[#2B354B] bg-[#181D28]'
                    }`}
                  >
                    <Sparkles className="mt-0.5 h-4 w-4 shrink-0 text-[#8B5CF6]" />
                    <div>
                      <div className="text-xs font-semibold text-white">VTuber Avatar</div>
                      <div className="mt-0.5 text-[11px] text-[#94A3B8]">
                        Voice-reactive 2D / PNGTuber / GIF character stream.
                      </div>
                    </div>
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      if (!draft.externalVideoDetected) {
                        setStepError(
                          'No USB-C or HDMI capture card detected right now. Choose Camera or Screen instead.',
                        );
                        return;
                      }
                      onUpdateDraft({ mode: 'EXTERNAL_VIDEO' });
                    }}
                    className="flex items-start gap-3 rounded-lg border border-[#2B354B] bg-[#181D28]/60 p-3.5 text-left opacity-80 cursor-pointer"
                  >
                    <Tv className="mt-0.5 h-4 w-4 shrink-0 text-[#94A3B8]" />
                    <div>
                      <div className="text-xs font-semibold text-white">
                        External Capture (No device found)
                      </div>
                      <div className="mt-0.5 text-[11px] text-[#94A3B8]">
                        Connect a USB-C capture card to stream from a console or DSLR.
                      </div>
                    </div>
                  </button>
                </div>
              )}
            </div>
          </div>
        )}

        {/* STEP 2: Choose Streaming Destination */}
        {currentStep === 2 && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
              <span className="text-[#94A3B8]">
                {isPro
                  ? 'Select multiple platforms to multi-stream at the same time.'
                  : 'Pick where you want to stream. You can switch to Pro Mode anytime for multi-streaming.'}
              </span>
              <button
                type="button"
                onClick={onOpenMultiStream}
                className="font-semibold text-[#00E5FF] hover:underline cursor-pointer"
              >
                Add Custom RTMP / Manage →
              </button>
            </div>

            <div className="space-y-2.5">
              {destinations.map((dest) => (
                <label
                  key={dest.id}
                  className={`flex flex-wrap items-center justify-between gap-3 rounded-xl border px-4 py-3.5 text-xs cursor-pointer transition-colors ${
                    dest.selected
                      ? 'border-[#00E5FF] bg-[#287BFF]/15'
                      : 'border-[#232B3D] bg-[#11151E] hover:border-[#3A4660]'
                  }`}
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <input
                      type="checkbox"
                      checked={dest.selected}
                      onChange={() => {
                        setStepError(null);
                        onToggleDestination(dest.id);
                      }}
                      className="h-4 w-4 accent-[#00E5FF]"
                    />
                    <div className="min-w-0">
                      <div className="text-sm font-semibold text-white">{dest.label}</div>
                      <div className="text-xs text-[#94A3B8]">
                        {dest.accountLabel}
                        {isPro && (
                          <span className="font-mono text-[11px] text-[#64748B]">
                            {' '}
                            · {dest.width}×{dest.height}@{dest.fps}fps · {dest.bitrateKbps} kbps
                          </span>
                        )}
                      </div>
                    </div>
                  </div>
                  <span className="font-mono text-xs text-[#00E5FF]">
                    {dest.streamKeySet ? 'Connected' : 'Add Key'}
                  </span>
                </label>
              ))}
            </div>

            {selectedDestinations.length > 1 && !isPro && (
              <div className="rounded-lg border border-[#287BFF]/35 bg-[#11151E] px-4 py-2.5 text-xs text-[#CBD5E1]">
                Multi-streaming to {selectedDestinations.length} platforms is active. TGK Studio
                automatically shares your video encoder whenever settings match to save battery.
              </div>
            )}
          </div>
        )}

        {/* STEP 3: Select Microphone */}
        {currentStep === 3 && (
          <div className="space-y-4 text-xs">
            <div className="rounded-xl border border-[#232B3D] bg-[#11151E] p-4 space-y-3.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <label
                  htmlFor="setup-mic-select"
                  className="text-sm font-semibold text-white"
                >
                  Microphone
                </label>
                <button
                  type="button"
                  onClick={() => onUpdateBus('mic', { muted: !micBus.muted })}
                  className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-semibold cursor-pointer ${
                    micBus.muted
                      ? 'border-[#F43F5E] bg-[#F43F5E]/15 text-[#FDA4AF]'
                      : 'border-[#00E5FF]/50 bg-[#00E5FF]/10 text-[#00E5FF]'
                  }`}
                >
                  {micBus.muted ? (
                    <MicOff className="h-3.5 w-3.5" />
                  ) : (
                    <Mic className="h-3.5 w-3.5" />
                  )}
                  <span>{micBus.muted ? 'Mic Muted' : 'Mic On'}</span>
                </button>
              </div>

              <select
                id="setup-mic-select"
                value={selectedMicId}
                onChange={(e) => onSelectMic(e.target.value)}
                className="w-full rounded-lg border border-[#2B354B] bg-[#181D28] px-3.5 py-2.5 text-sm text-white focus:border-[#00E5FF] focus:outline-none"
              >
                {audioInputs.map((dev) => (
                  <option key={dev.id} value={dev.id} disabled={!dev.available}>
                    {dev.label} {!dev.available ? '(Available on Android App)' : ''}
                  </option>
                ))}
              </select>

              {/* Simple voice test bar */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between text-[11px] text-[#94A3B8]">
                  <span>Voice check — speak normally to test your mic</span>
                  <span className="font-mono text-[#00E5FF] tabular-nums">
                    {micBus.muted ? 'MUTED' : `${micLevelDb.toFixed(0)} dB`}
                  </span>
                </div>
                <div className="h-2.5 w-full overflow-hidden rounded-full bg-[#0B0E14]">
                  <div
                    className="h-full bg-[#00E5FF] transition-all duration-100"
                    style={{ width: `${micBus.muted ? 0 : meterPercent}%` }}
                  />
                </div>
              </div>
            </div>

            {/* Clean Screen/Game Audio toggle */}
            <label className="flex items-center justify-between gap-3 rounded-xl border border-[#232B3D] bg-[#11151E] p-4 cursor-pointer">
              <div>
                <div className="text-sm font-semibold text-white">
                  Include Game &amp; App Audio
                </div>
                <div className="mt-0.5 text-xs text-[#94A3B8]">
                  Captures in-game sound along with your voice on Android 10+.
                </div>
              </div>
              <input
                type="checkbox"
                checked={draft.enableInternalAudio}
                onChange={(e) => onUpdateDraft({ enableInternalAudio: e.target.checked })}
                className="h-4 w-4 accent-[#00E5FF]"
              />
            </label>

            {/* Expandable Advanced Audio Controls */}
            <div className="rounded-xl border border-[#232B3D] bg-[#11151E]">
              <button
                type="button"
                onClick={() => setShowAdvancedAudio((prev) => !prev)}
                aria-expanded={showAdvancedAudio}
                className="flex w-full items-center justify-between px-4 py-3 text-xs font-medium text-[#CBD5E1] hover:text-white cursor-pointer"
              >
                <span>Advanced audio volume &amp; noise filter (Pro)</span>
                {showAdvancedAudio ? (
                  <ChevronUp className="h-4 w-4 text-[#94A3B8]" />
                ) : (
                  <ChevronDown className="h-4 w-4 text-[#94A3B8]" />
                )}
              </button>

              {showAdvancedAudio && (
                <div className="space-y-4 border-t border-[#232B3D] p-4">
                  <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                    <div>
                      <div className="mb-1 flex justify-between">
                        <span className="text-[#CBD5E1]">Mic Volume</span>
                        <span className="font-mono text-[#00E5FF] tabular-nums">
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
                    <div>
                      <div className="mb-1 flex justify-between">
                        <span className="text-[#CBD5E1]">Game / App Volume</span>
                        <span className="font-mono text-[#8B5CF6] tabular-nums">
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
                  </div>
                  <label className="flex items-center justify-between gap-3 cursor-pointer">
                    <span className="text-[#CBD5E1]">
                      Background Noise Reduction &amp; Voice Clarity
                    </span>
                    <input
                      type="checkbox"
                      checked={draft.audioMixingEnabled}
                      onChange={(e) =>
                        onUpdateDraft({ audioMixingEnabled: e.target.checked })
                      }
                      className="h-4 w-4 accent-[#00E5FF]"
                    />
                  </label>
                </div>
              )}
            </div>
          </div>
        )}

        {/* STEP 4: Select Video Quality */}
        {currentStep === 4 && (
          <div className="space-y-4 text-xs">
            {/* Simple 1-tap Quality Cards */}
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              {QUALITY_PRESETS.map((preset) => {
                const active = selectedQualityPreset === preset.id;
                const previewRec = recommendEasyStreamQuality({
                  sourceMode: draft.mode,
                  estimatedUploadMbps: 10,
                  maxHardwareEncoders: capacity.maxHardwareEncoders,
                  selectedPreset: preset.id,
                });
                return (
                  <button
                    key={preset.id}
                    type="button"
                    data-testid={`quality-preset-${preset.id}`}
                    onClick={() => handleApplyQualityPreset(preset.id)}
                    className={`flex flex-col items-start gap-1.5 rounded-xl border p-4 text-left transition-colors cursor-pointer ${
                      active
                        ? 'border-[#00E5FF] bg-[#287BFF]/15'
                        : 'border-[#232B3D] bg-[#11151E] hover:border-[#3A4660]'
                    }`}
                  >
                    <div className="flex w-full items-center justify-between">
                      <span className="text-sm font-semibold text-white">{preset.title}</span>
                      <span className="font-mono text-[11px] text-[#00E5FF]">
                        {preset.badge}
                      </span>
                    </div>
                    <div className="font-mono text-[11px] text-[#CBD5E1] tabular-nums">
                      {previewRec.resolutionPreset} · {previewRec.fps} FPS · Auto bitrate
                    </div>
                    <p className="text-[11px] leading-relaxed text-[#94A3B8]">
                      {previewRec.plainExplanation}
                    </p>
                  </button>
                );
              })}
            </div>

            {/* Simple Screen Shape Picker (Wide vs Vertical) */}
            <div className="rounded-xl border border-[#232B3D] bg-[#11151E] p-4 space-y-2.5">
              <div className="text-xs font-semibold text-white">Video Shape</div>
              <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-3">
                {(
                  [
                    ['LANDSCAPE_16_9', 'Wide (16:9)', 'YouTube & desktop'],
                    ['PORTRAIT_9_16', 'Vertical (9:16)', 'Mobile & Shorts'],
                    ...(isPro
                      ? ([
                          ['DUAL_INDEPENDENT', 'Both (16:9 + 9:16)', 'Needs 2 encoders'],
                        ] as const)
                      : []),
                  ] as Array<[BroadcastOrientationMode, string, string]>
                ).map(([modeId, label, sub]) => {
                  const active = draft.orientationMode === modeId;
                  return (
                    <button
                      key={modeId}
                      type="button"
                      onClick={() => {
                        setStepError(null);
                        onUpdateDraft({ orientationMode: modeId });
                      }}
                      className={`rounded-lg border px-3 py-2.5 text-left cursor-pointer ${
                        active
                          ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-white'
                          : 'border-[#2B354B] bg-[#181D28] text-[#CBD5E1]'
                      }`}
                    >
                      <div className="text-xs font-semibold">{label}</div>
                      <div className="text-[11px] text-[#94A3B8]">{sub}</div>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Expandable Pro Video Controls (Manual Bitrate, Manual FPS, Encoder) */}
            <div className="rounded-xl border border-[#232B3D] bg-[#11151E]">
              <button
                type="button"
                data-testid="toggle-pro-video-settings"
                onClick={() => setShowAdvancedQuality((prev) => !prev)}
                aria-expanded={showAdvancedQuality}
                className="flex w-full items-center justify-between px-4 py-3 text-xs font-medium text-[#CBD5E1] hover:text-white cursor-pointer"
              >
                <span>Manual bitrate, FPS &amp; encoder settings (Pro)</span>
                {showAdvancedQuality ? (
                  <ChevronUp className="h-4 w-4 text-[#94A3B8]" />
                ) : (
                  <ChevronDown className="h-4 w-4 text-[#94A3B8]" />
                )}
              </button>

              {showAdvancedQuality && (
                <div className="grid grid-cols-1 gap-4 border-t border-[#232B3D] p-4 sm:grid-cols-2">
                  <div className="space-y-3">
                    <div>
                      <label className="mb-1.5 block text-[#94A3B8]">Frame Rate (FPS)</label>
                      <div className="grid grid-cols-2 gap-2">
                        {([30, 60] as const).map((val) => (
                          <button
                            key={val}
                            type="button"
                            onClick={() => onUpdateDraft({ fps: val })}
                            className={`rounded-lg border py-2 font-mono font-semibold cursor-pointer ${
                              draft.fps === val
                                ? 'border-[#287BFF] bg-[#287BFF]/20 text-white'
                                : 'border-[#2B354B] bg-[#181D28] text-[#94A3B8]'
                            }`}
                          >
                            {val} FPS
                          </button>
                        ))}
                      </div>
                    </div>

                    <div>
                      <div className="mb-1.5 flex items-center justify-between">
                        <span className="text-[#94A3B8]">Manual Bitrate</span>
                        <span className="font-mono text-white tabular-nums">
                          {draft.bitrateKbps} kbps
                        </span>
                      </div>
                      <input
                        type="range"
                        min={1500}
                        max={10000}
                        step={250}
                        value={draft.bitrateKbps}
                        onChange={(e) =>
                          onUpdateDraft({ bitrateKbps: Number(e.target.value) })
                        }
                        className="w-full accent-[#00E5FF]"
                      />
                    </div>
                  </div>

                  <div className="space-y-3">
                    <label className="block text-[#94A3B8]">Video Encoder</label>
                    <div className="space-y-2">
                      {(
                        [
                          ['H264_AVC', 'Hardware H.264 (Recommended)'],
                          ['H265_HEVC', 'Hardware H.265 / HEVC'],
                        ] as Array<[BroadcastEncoderChoice, string]>
                      ).map(([encId, encLabel]) => (
                        <button
                          key={encId}
                          type="button"
                          onClick={() => onUpdateDraft({ encoder: encId })}
                          className={`flex w-full items-center justify-between rounded-lg border px-3 py-2 text-left cursor-pointer ${
                            draft.encoder === encId
                              ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-[#00E5FF]'
                              : 'border-[#2B354B] bg-[#181D28] text-[#CBD5E1]'
                          }`}
                        >
                          <span>{encLabel}</span>
                          <Cpu className="h-3.5 w-3.5" />
                        </button>
                      ))}
                    </div>
                    {!isPro && (
                      <button
                        type="button"
                        onClick={() => onExperienceModeChange('PRO')}
                        className="text-[11px] font-medium text-[#00E5FF] hover:underline cursor-pointer"
                      >
                        Turn on Pro Mode to keep manual settings open →
                      </button>
                    )}
                  </div>
                </div>
              )}
            </div>
          </div>
        )}

        {/* STEP 5: Preview (Live Feed + Ready-Made Scene + Stream Title) */}
        {currentStep === 5 && (
          <div className="grid grid-cols-1 gap-5 lg:grid-cols-12 text-xs">
            {/* Live Preview Surface */}
            <div className="lg:col-span-7 space-y-3">
              <div className="relative aspect-video w-full overflow-hidden rounded-xl border border-[#262F42] bg-[#07090E]">
                {activeStream ? (
                  <video
                    ref={previewVideoRef}
                    muted
                    playsInline
                    autoPlay
                    className="h-full w-full object-cover"
                  />
                ) : (
                  <div className="flex h-full w-full flex-col items-center justify-center px-4 text-center">
                    <div className="flex h-11 w-11 items-center justify-center rounded-full border border-[#28334A] bg-[#141925] text-[#00E5FF]">
                      {draft.mode === 'SCREEN_GAME' ? (
                        <Monitor className="h-5 w-5" />
                      ) : (
                        <Camera className="h-5 w-5" />
                      )}
                    </div>
                    <div className="mt-3 text-sm font-semibold text-white">
                      {draft.mode === 'SCREEN_GAME'
                        ? 'Screen Preview Ready'
                        : 'Camera Preview Ready'}
                    </div>
                    <p className="mt-1 max-w-xs text-xs text-[#94A3B8]">
                      Turn on your {draft.mode === 'SCREEN_GAME' ? 'screen' : 'camera'} below to
                      check your framing before going live.
                    </p>
                  </div>
                )}
                <OverlayCanvasRenderer overlays={overlays} />
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => onStartCamera('user')}
                  className={`rounded-lg border px-3 py-2 text-xs font-medium cursor-pointer ${
                    captureSource === 'CAMERA_FRONT'
                      ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                      : 'border-[#2B354B] bg-[#11151E] text-[#CBD5E1] hover:text-white'
                  }`}
                >
                  Front Camera
                </button>
                <button
                  type="button"
                  onClick={() => onStartCamera('environment')}
                  className={`rounded-lg border px-3 py-2 text-xs font-medium cursor-pointer ${
                    captureSource === 'CAMERA_BACK'
                      ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                      : 'border-[#2B354B] bg-[#11151E] text-[#CBD5E1] hover:text-white'
                  }`}
                >
                  Back Camera
                </button>
                <button
                  type="button"
                  onClick={onStartScreenCapture}
                  className={`rounded-lg border px-3 py-2 text-xs font-medium cursor-pointer ${
                    captureSource === 'SCREEN'
                      ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                      : 'border-[#2B354B] bg-[#11151E] text-[#CBD5E1] hover:text-white'
                  }`}
                >
                  Share Screen
                </button>
              </div>
            </div>

            {/* Stream Title + Ready-Made Scene + Expandable Extra Details */}
            <div className="lg:col-span-5 space-y-4">
              <div>
                <label
                  htmlFor="setup-stream-title"
                  className="mb-1.5 block text-xs font-semibold text-white"
                >
                  Stream Title
                </label>
                <input
                  id="setup-stream-title"
                  type="text"
                  value={draft.title}
                  onChange={(e) => {
                    setStepError(null);
                    onUpdateDraft({ title: e.target.value });
                  }}
                  placeholder="Give your stream a title"
                  className="w-full rounded-lg border border-[#2B354B] bg-[#11151E] px-3.5 py-2.5 text-sm text-white placeholder:text-[#64748B] focus:border-[#00E5FF] focus:outline-none"
                />
              </div>

              <div className="space-y-2">
                <div className="text-xs font-semibold text-white">Ready-Made Scene</div>
                <div className="grid grid-cols-2 gap-2">
                  {READY_MADE_SCENES.map((preset) => {
                    const exactMatch = scenes.find((s) =>
                      s.name.toLowerCase().includes(preset.sceneKeyword.toLowerCase()),
                    );
                    const active = Boolean(exactMatch && exactMatch.id === activeSceneId);
                    return (
                      <button
                        key={preset.id}
                        type="button"
                        onClick={() => {
                          const target = exactMatch ?? scenes[0];
                          if (target) onSelectScene(target.id);
                        }}
                        className={`rounded-lg border px-2.5 py-2 text-left cursor-pointer ${
                          active
                            ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-white'
                            : 'border-[#232B3D] bg-[#11151E] text-[#CBD5E1]'
                        }`}
                      >
                        <div className="truncate text-xs font-semibold">{preset.title}</div>
                      </button>
                    );
                  })}
                </div>
              </div>

              {/* Expandable Description, Category, Privacy & Thumbnail */}
              <div className="rounded-lg border border-[#232B3D] bg-[#11151E]">
                <button
                  type="button"
                  onClick={() => setShowExtraDetails((prev) => !prev)}
                  aria-expanded={showExtraDetails}
                  className="flex w-full items-center justify-between px-3.5 py-2.5 text-xs font-medium text-[#CBD5E1] hover:text-white cursor-pointer"
                >
                  <span>Description, privacy &amp; thumbnail (optional)</span>
                  {showExtraDetails ? (
                    <ChevronUp className="h-4 w-4 text-[#94A3B8]" />
                  ) : (
                    <ChevronDown className="h-4 w-4 text-[#94A3B8]" />
                  )}
                </button>

                {showExtraDetails && (
                  <div className="space-y-3 border-t border-[#232B3D] p-3.5">
                    <textarea
                      rows={2}
                      value={draft.description}
                      onChange={(e) => onUpdateDraft({ description: e.target.value })}
                      placeholder="Short stream description"
                      className="w-full rounded-lg border border-[#2B354B] bg-[#181D28] px-3 py-2 text-xs text-white placeholder:text-[#64748B]"
                    />
                    <div className="grid grid-cols-2 gap-2">
                      <select
                        value={draft.category}
                        onChange={(e) =>
                          onUpdateDraft({
                            category: e.target.value as BroadcastCategory,
                          })
                        }
                        className="rounded-lg border border-[#2B354B] bg-[#181D28] px-2.5 py-2 text-white"
                      >
                        {CATEGORIES.map((c) => (
                          <option key={c} value={c}>
                            {c}
                          </option>
                        ))}
                      </select>
                      <select
                        value={draft.privacy}
                        onChange={(e) =>
                          onUpdateDraft({
                            privacy: e.target.value as BroadcastPrivacy,
                          })
                        }
                        className="rounded-lg border border-[#2B354B] bg-[#181D28] px-2.5 py-2 text-white"
                      >
                        {PRIVACY_OPTIONS.map((p) => (
                          <option key={p.id} value={p.id}>
                            {p.label}
                          </option>
                        ))}
                      </select>
                    </div>
                    <label className="flex w-full items-center justify-center gap-2 rounded-lg border border-[#2E3950] bg-[#181D28] px-3 py-2 font-medium text-[#00E5FF] hover:border-[#00E5FF]/50 cursor-pointer">
                      <Upload className="h-3.5 w-3.5" />
                      <span>
                        {draft.thumbnailDataUrl
                          ? 'Thumbnail Uploaded (Replace)'
                          : 'Upload Thumbnail Image'}
                      </span>
                      <input
                        type="file"
                        accept="image/png,image/jpeg"
                        onChange={handleThumbnailUpload}
                        className="hidden"
                      />
                    </label>
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* STEP 6: Start Live */}
        {currentStep === 6 && (
          <div className="space-y-5 text-xs">
            <div className="flex items-center gap-2.5">
              <CheckCircle2 className="h-5 w-5 text-[#00E5FF]" />
              <div>
                <div className="text-base font-semibold text-white">
                  {draft.title || 'Live Broadcast'}
                </div>
                <div className="text-xs text-[#94A3B8]">
                  Everything looks good. Tap Start Live below to open your live broadcast controls.
                </div>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
              <SummaryTile label="Source" value={describeSourcePlain(draft.mode)} />
              <SummaryTile
                label="Platforms"
                value={
                  selectedDestinations.length === 0
                    ? 'None'
                    : selectedDestinations.length === 1
                      ? selectedDestinations[0].label
                      : `${selectedDestinations[0].label} +${selectedDestinations.length - 1}`
                }
              />
              <SummaryTile
                label="Microphone"
                value={
                  micBus.muted
                    ? 'Muted'
                    : selectedMic?.label.split('(')[0].trim() || 'Default Mic'
                }
              />
              <SummaryTile
                label="Video Quality"
                value={
                  isPro
                    ? `${draft.resolutionPreset} · ${draft.fps} FPS · ${draft.bitrateKbps} kbps`
                    : `${autoRecommendation.resolutionPreset} · ${autoRecommendation.fps} FPS`
                }
              />
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#232B3D] bg-[#11151E] px-4 py-3 text-xs text-[#94A3B8]">
              <span>
                Shape: <strong className="text-white">{describeOrientationPlain(draft.orientationMode)}</strong>
              </span>
              <span>
                Privacy: <strong className="text-white">{draft.privacy}</strong>
              </span>
              <span>
                Category: <strong className="text-white">{draft.category}</strong>
              </span>
            </div>
          </div>
        )}

        {/* Clean Step Footer Navigation */}
        <div className="flex items-center justify-between gap-3 border-t border-[#262F42] pt-4">
          <button
            type="button"
            onClick={handleBack}
            disabled={currentStep === 1}
            className="inline-flex min-h-[42px] items-center gap-1.5 rounded-lg border border-[#2E3950] bg-[#11151E] px-4 py-2 text-xs font-semibold text-[#CBD5E1] disabled:opacity-40 cursor-pointer"
          >
            <ArrowLeft className="h-3.5 w-3.5" />
            <span>Back</span>
          </button>

          {currentStep < 6 ? (
            <button
              type="button"
              data-testid="setup-next-step-btn"
              onClick={handleNext}
              className="inline-flex min-h-[42px] items-center gap-1.5 rounded-lg bg-[#287BFF] px-5 py-2 text-xs font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
            >
              <span>{currentStep === 5 ? 'Continue to Start Live' : 'Next'}</span>
              <ArrowRight className="h-3.5 w-3.5" />
            </button>
          ) : (
            <button
              type="button"
              data-testid="setup-start-live-final-btn"
              onClick={handleStartLiveNow}
              className="inline-flex min-h-[44px] items-center gap-2 rounded-lg bg-[#00E5FF] px-6 py-2.5 text-sm font-bold text-[#0B0E14] hover:bg-[#33ECFF] cursor-pointer"
            >
              <Radio className="h-4 w-4" />
              <span>Start Live</span>
            </button>
          )}
        </div>
      </section>
    </div>
  );
};

const SummaryTile: React.FC<{ label: string; value: string }> = ({ label, value }) => (
  <div className="rounded-lg border border-[#232B3D] bg-[#11151E] p-3">
    <div className="text-[11px] text-[#94A3B8]">{label}</div>
    <div className="mt-1 truncate text-xs font-semibold text-white">{value}</div>
  </div>
);
