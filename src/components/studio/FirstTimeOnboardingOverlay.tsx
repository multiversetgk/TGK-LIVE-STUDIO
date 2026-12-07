import React, { useState } from 'react';
import {
  ArrowLeft,
  ArrowRight,
  Camera,
  CheckCircle2,
  EyeOff,
  HelpCircle,
  Lock,
  Mic,
  Monitor,
  Play,
  Radio,
  RotateCcw,
  ShieldCheck,
  Sparkles,
  Square,
  X,
} from 'lucide-react';
import { BroadcastPrivacy } from '../../studio/broadcastPrep';
import { StudioExperienceMode } from '../../studio/easyProUx';
import {
  BEGINNER_HELP_TOPICS,
  FIRST_TIME_STEPS,
  FirstTimeStepNumber,
  RememberedOnboardingPreferences,
  evaluatePlatformTestStreamSupport,
  mapQualityTierToAutoSettings,
} from '../../studio/firstTimeExperience';
import { AudioInputDevice, StreamDestination } from '../../studio/studioEngine';
import { CompatibilityProfileTier } from '../../studio/universalCompatibility';

import {
  OAuthProviderId,
  PlatformAuthStatusSnapshot,
} from '../../studio/platformAuth';
import { PlatformLoginPanel } from './PlatformLoginPanel';

interface FirstTimeOnboardingViewProps {
  experienceMode: StudioExperienceMode;
  onExperienceModeChange: (mode: StudioExperienceMode) => void;
  preferences: RememberedOnboardingPreferences;
  destinations: StreamDestination[];
  audioInputs: AudioInputDevice[];
  micLevelDb: number;
  micPermissionStatus: 'UNKNOWN' | 'GRANTED' | 'DENIED';
  onRequestMicPermission: () => void;
  onToggleDestination: (id: string) => void;
  onOpenHelp: () => void;
  onSkip: (draftPrefs: RememberedOnboardingPreferences) => void;
  onComplete: (
    finalPrefs: RememberedOnboardingPreferences,
    launchDestination: 'LIVE_SETUP' | 'HOME',
  ) => void;
  platformAuth?: PlatformAuthStatusSnapshot;
  authBusyProvider?: OAuthProviderId | null;
  authNotice?: string | null;
  onPlatformLogin?: (provider: OAuthProviderId, scopeMode?: 'basic' | 'live') => void;
  onPlatformDisconnect?: (provider: OAuthProviderId) => void;
  onClearAuthNotice?: () => void;
}

const SIMPLE_MIC_OPTIONS = [
  'Built-in Phone Microphone',
  'Wired Headset Microphone',
  'USB-C Microphone',
  'Bluetooth Microphone',
];

const SIMPLE_QUALITY_TIERS: readonly CompatibilityProfileTier[] = [
  'PERFORMANCE',
  'BALANCED',
  'HIGH QUALITY',
];

export const FirstTimeOnboardingView: React.FC<FirstTimeOnboardingViewProps> = ({
  experienceMode,
  onExperienceModeChange,
  preferences,
  destinations,
  audioInputs,
  micLevelDb,
  micPermissionStatus,
  onRequestMicPermission,
  onToggleDestination,
  onOpenHelp,
  onSkip,
  onComplete,
  platformAuth,
  authBusyProvider = null,
  authNotice = null,
  onPlatformLogin,
  onPlatformDisconnect,
  onClearAuthNotice,
}) => {
  const [stepNum, setStepNum] = useState<FirstTimeStepNumber>(1);
  const [draft, setDraft] = useState<RememberedOnboardingPreferences>(() => ({
    ...preferences,
  }));
  const [tooltipOpen, setTooltipOpen] = useState<boolean>(false);

  const stepMeta = FIRST_TIME_STEPS[stepNum - 1];
  const selectedDestinations = destinations.filter((d) => d.selected);
  const activeQuality = mapQualityTierToAutoSettings(draft.preferredQualityTier);

  const micChoices = Array.from(
    new Set([
      ...audioInputs.filter((a) => a.available).map((a) => a.label),
      ...SIMPLE_MIC_OPTIONS,
    ]),
  ).slice(0, 5);

  const micMeterPercent = Math.max(0, Math.min(100, Math.round(((micLevelDb + 60) / 60) * 100)));

  const goNext = () => {
    setTooltipOpen(false);
    if (stepNum < 10) setStepNum((stepNum + 1) as FirstTimeStepNumber);
  };

  const goBack = () => {
    setTooltipOpen(false);
    if (stepNum > 1) setStepNum((stepNum - 1) as FirstTimeStepNumber);
  };

  const finish = (launchTo: 'LIVE_SETUP' | 'HOME') => {
    const selectedIds = destinations.filter((d) => d.selected).map((d) => d.id);
    onComplete(
      {
        ...draft,
        hasCompletedOnboarding: true,
        wasSkipped: false,
        selectedDestinationIds: selectedIds.length > 0 ? selectedIds : ['yt-main'],
        updatedAtIso: new Date().toISOString(),
      },
      launchTo,
    );
  };

  const handleSkipNow = () => {
    onSkip({
      ...draft,
      wasSkipped: true,
      updatedAtIso: new Date().toISOString(),
    });
  };

  const uniquePlatformSupports = Array.from(
    new Map(
      selectedDestinations.map((d) => [
        d.platform,
        evaluatePlatformTestStreamSupport(d.platform),
      ]),
    ).values(),
  );
  const anySupportsPrivate = uniquePlatformSupports.some(
    (sup) => sup.supportsPrivateOrUnlisted,
  );

  return (
    <div
      data-testid="first-time-onboarding"
      className="min-h-screen bg-[#0B0E14] text-[#F1F5F9] flex flex-col"
    >
      {/* Top Bar: Brand, Easy/Pro Toggle (Always Available), Help, Skip */}
      <header className="border-b border-[#1F2737] bg-[#11151E] px-4 py-3 sm:px-6">
        <div className="mx-auto flex max-w-4xl flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg border border-[#00E5FF]/40 bg-[#287BFF]/15 text-[#00E5FF]">
              <Radio className="h-4 w-4" />
            </div>
            <div>
              <div className="font-mono text-xs font-bold tracking-wider text-white">
                TGK STUDIO
              </div>
              <div className="text-[11px] text-[#94A3B8]">
                Quick Start Guide · Step {stepNum} of 10
              </div>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {/* Pro Mode always available */}
            <div
              role="group"
              aria-label="Onboarding experience mode"
              className="inline-flex items-center rounded-lg border border-[#262F42] bg-[#141925] p-0.5"
            >
              <button
                type="button"
                data-testid="onboarding-mode-easy"
                onClick={() => onExperienceModeChange('EASY')}
                className={`rounded-md px-2.5 py-1 text-[11px] font-semibold cursor-pointer ${
                  experienceMode === 'EASY'
                    ? 'bg-[#00E5FF] text-[#0B0E14]'
                    : 'text-[#94A3B8] hover:text-white'
                }`}
              >
                Easy
              </button>
              <button
                type="button"
                data-testid="onboarding-mode-pro"
                onClick={() => onExperienceModeChange('PRO')}
                className={`rounded-md px-2.5 py-1 text-[11px] font-semibold cursor-pointer ${
                  experienceMode === 'PRO'
                    ? 'bg-[#8B5CF6] text-white'
                    : 'text-[#94A3B8] hover:text-white'
                }`}
              >
                Pro
              </button>
            </div>

            <button
              type="button"
              data-testid="onboarding-help-btn"
              onClick={onOpenHelp}
              className="inline-flex min-h-[34px] items-center gap-1.5 rounded-lg border border-[#262F42] bg-[#181D28] px-3 py-1.5 text-xs font-medium text-[#CBD5E1] hover:text-white cursor-pointer"
            >
              <HelpCircle className="h-3.5 w-3.5 text-[#00E5FF]" />
              <span>Help</span>
            </button>

            <button
              type="button"
              data-testid="onboarding-skip-btn"
              onClick={handleSkipNow}
              className="inline-flex min-h-[34px] items-center rounded-lg px-3 py-1.5 text-xs font-medium text-[#94A3B8] hover:bg-[#181D28] hover:text-white cursor-pointer"
            >
              Skip
            </button>
          </div>
        </div>
      </header>

      {/* Main Guided Card */}
      <main className="flex-1 px-4 py-6 sm:px-6">
        <div className="mx-auto max-w-3xl space-y-5">
          {/* 10-Step Progress Indicator */}
          <div className="space-y-2">
            <div className="flex items-center justify-between text-xs">
              <span className="font-mono text-[#00E5FF]">
                STEP {stepNum} / 10 · {stepMeta.shortLabel.toUpperCase()}
              </span>
              <span className="text-[#94A3B8]">
                {experienceMode === 'PRO' ? 'Pro Mode active' : 'Easy Mode (beginner-friendly)'}
              </span>
            </div>
            <div className="grid grid-cols-10 gap-1.5" aria-label="Setup progress">
              {FIRST_TIME_STEPS.map((s) => (
                <button
                  key={s.step}
                  type="button"
                  aria-label={`Go to step ${s.step}: ${s.shortLabel}`}
                  onClick={() => {
                    setTooltipOpen(false);
                    setStepNum(s.step);
                  }}
                  className={`h-2 rounded-sm cursor-pointer ${
                    s.step === stepNum
                      ? 'bg-[#00E5FF]'
                      : s.step < stepNum
                        ? 'bg-[#287BFF]'
                        : 'bg-[#232B3D]'
                  }`}
                />
              ))}
            </div>
          </div>

          {/* Step Card */}
          <section className="rounded-2xl border border-[#262F42] bg-[#181D28] p-5 sm:p-7 space-y-5">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="space-y-1.5 max-w-xl">
                <h1 className="text-xl font-semibold text-white sm:text-2xl">
                  {stepMeta.title}
                </h1>
                <p className="text-sm leading-relaxed text-[#CBD5E1]">
                  {stepMeta.simpleExplanation}
                </p>
              </div>

              {/* Plain-Language Tooltip Toggle */}
              <button
                type="button"
                data-testid="onboarding-tooltip-toggle"
                aria-expanded={tooltipOpen}
                onClick={() => setTooltipOpen((v) => !v)}
                className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium cursor-pointer shrink-0 ${
                  tooltipOpen
                    ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                    : 'border-[#2B354B] bg-[#11151E] text-[#94A3B8] hover:text-white'
                }`}
              >
                <HelpCircle className="h-3.5 w-3.5" />
                <span>{tooltipOpen ? 'Hide Tip' : 'Simple Tip'}</span>
              </button>
            </div>

            {tooltipOpen && (
              <div
                data-testid="onboarding-tooltip-box"
                role="note"
                className="rounded-xl border border-[#00E5FF]/40 bg-[#11151E] p-3.5 text-xs leading-relaxed text-[#E2E8F0]"
              >
                <span className="font-semibold text-[#00E5FF]">Tip: </span>
                {stepMeta.tooltipHint}
              </div>
            )}

            {/* Step-Specific Simple Interactive Content */}
            {stepNum === 1 && (
              <div className="space-y-4">
                {platformAuth && onPlatformLogin && onPlatformDisconnect && (
                  <div className="rounded-2xl border border-[#2A2447] bg-[#0F111D] p-4 space-y-2.5">
                    <div className="text-xs font-bold text-white">
                      Quick Account Sign-In (Optional)
                    </div>
                    <PlatformLoginPanel
                      authStatus={platformAuth}
                      busyProvider={authBusyProvider}
                      authNotice={authNotice}
                      onLogin={onPlatformLogin}
                      onDisconnect={onPlatformDisconnect}
                      onClearNotice={onClearAuthNotice}
                      compact
                      hideGuide
                    />
                  </div>
                )}
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-3 text-xs">
                  <InfoTile
                    icon={<Camera className="h-4 w-4 text-[#00E5FF]" />}
                    title="Camera & Screen Live"
                    desc="Stream yourself or mobile games in a few taps."
                  />
                  <InfoTile
                    icon={<Sparkles className="h-4 w-4 text-[#8B5CF6]" />}
                    title="Automatic Quality"
                    desc="No confusing bitrate or encoder setup required."
                  />
                  <InfoTile
                    icon={<Lock className="h-4 w-4 text-[#287BFF]" />}
                    title="Private Test Stream"
                    desc="Practice safely on YouTube Unlisted before going public."
                  />
                </div>
              </div>
            )}

            {stepNum === 2 && (
              <div className="rounded-xl border border-[#232B3D] bg-[#11151E] p-4 space-y-4">
                <div className="flex items-start gap-3">
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-[#00E5FF]/15 text-[#00E5FF]">
                    <Camera className="h-5 w-5" />
                  </div>
                  <div className="space-y-1 text-xs">
                    <div className="font-semibold text-white">Best for talking, vlogs &amp; shows</div>
                    <p className="text-[#94A3B8]">
                      Uses your front or back camera with clear audio, clean overlays, and automatic
                      smoothness for your phone.
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  data-testid="choose-camera-live-btn"
                  onClick={() => setDraft((prev) => ({ ...prev, preferredMode: 'CAMERA' }))}
                  className={`inline-flex items-center gap-2 rounded-lg border px-4 py-2 text-xs font-semibold cursor-pointer ${
                    draft.preferredMode === 'CAMERA'
                      ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                      : 'border-[#2B354B] bg-[#181D28] text-white hover:border-[#00E5FF]/50'
                  }`}
                >
                  <CheckCircle2 className="h-3.5 w-3.5" />
                  <span>
                    {draft.preferredMode === 'CAMERA'
                      ? 'Selected: Start with Camera Live'
                      : 'Choose Camera Live as My Default'}
                  </span>
                </button>
              </div>
            )}

            {stepNum === 3 && (
              <div className="rounded-xl border border-[#232B3D] bg-[#11151E] p-4 space-y-4">
                <div className="flex items-start gap-3">
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-[#8B5CF6]/15 text-[#A78BFA]">
                    <Monitor className="h-5 w-5" />
                  </div>
                  <div className="space-y-1 text-xs">
                    <div className="font-semibold text-white">Best for mobile gaming &amp; app demos</div>
                    <p className="text-[#94A3B8]">
                      Captures your screen with a movable floating control bar and a 1-tap Privacy
                      Screen to hide notifications or logins instantly.
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  data-testid="choose-screen-live-btn"
                  onClick={() => setDraft((prev) => ({ ...prev, preferredMode: 'SCREEN_GAME' }))}
                  className={`inline-flex items-center gap-2 rounded-lg border px-4 py-2 text-xs font-semibold cursor-pointer ${
                    draft.preferredMode === 'SCREEN_GAME'
                      ? 'border-[#00E5FF] bg-[#00E5FF]/15 text-[#00E5FF]'
                      : 'border-[#2B354B] bg-[#181D28] text-white hover:border-[#00E5FF]/50'
                  }`}
                >
                  <CheckCircle2 className="h-3.5 w-3.5" />
                  <span>
                    {draft.preferredMode === 'SCREEN_GAME'
                      ? 'Selected: Start with Screen Live'
                      : 'Choose Screen Live as My Default'}
                  </span>
                </button>
              </div>
            )}

            {stepNum === 4 && (
              <div className="space-y-3">
                {platformAuth && onPlatformLogin && onPlatformDisconnect && (
                  <PlatformLoginPanel
                    authStatus={platformAuth}
                    busyProvider={authBusyProvider}
                    authNotice={authNotice}
                    onLogin={onPlatformLogin}
                    onDisconnect={onPlatformDisconnect}
                    onClearNotice={onClearAuthNotice}
                    compact
                  />
                )}
                <div className="space-y-2">
                {destinations.map((dest) => (
                  <div
                    key={dest.id}
                    className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[#232B3D] bg-[#11151E] px-4 py-3 text-xs"
                  >
                    <div>
                      <div className="font-semibold text-white">{dest.label}</div>
                      <div className="text-[11px] text-[#94A3B8]">{dest.accountLabel}</div>
                    </div>
                    <button
                      type="button"
                      onClick={() => onToggleDestination(dest.id)}
                      className={`rounded-lg px-3.5 py-1.5 text-xs font-semibold cursor-pointer ${
                        dest.selected
                          ? 'bg-[#00E5FF]/15 text-[#00E5FF] border border-[#00E5FF]/45'
                          : 'bg-[#181D28] text-[#94A3B8] border border-[#2B354B] hover:text-white'
                      }`}
                    >
                      {dest.selected ? 'Connected' : 'Select'}
                    </button>
                  </div>
                ))}
                </div>
              </div>
            )}

            {stepNum === 5 && (
              <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 text-xs">
                {micChoices.map((micLabel) => {
                  const active = draft.preferredMicLabel === micLabel;
                  return (
                    <button
                      key={micLabel}
                      type="button"
                      onClick={() =>
                        setDraft((prev) => ({ ...prev, preferredMicLabel: micLabel }))
                      }
                      className={`flex items-center gap-3 rounded-xl border p-3.5 text-left cursor-pointer ${
                        active
                          ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-white'
                          : 'border-[#232B3D] bg-[#11151E] text-[#CBD5E1] hover:border-[#287BFF]/60'
                      }`}
                    >
                      <Mic className="h-4 w-4 shrink-0 text-[#00E5FF]" />
                      <span className="font-medium">{micLabel}</span>
                    </button>
                  );
                })}
              </div>
            )}

            {stepNum === 6 && (
              <div className="rounded-xl border border-[#232B3D] bg-[#11151E] p-4 space-y-4 text-xs">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <div className="font-semibold text-white">Selected: {draft.preferredMicLabel}</div>
                    <div className="text-[11px] text-[#94A3B8]">
                      {micPermissionStatus === 'GRANTED'
                        ? 'Live microphone input active — speak normally to test.'
                        : micPermissionStatus === 'DENIED'
                          ? 'Microphone permission was blocked by browser — allow mic access to test live audio.'
                          : 'Tap Test My Mic to check real audio input.'}
                    </div>
                  </div>
                  <button
                    type="button"
                    data-testid="onboarding-test-mic-btn"
                    onClick={() => {
                      onRequestMicPermission();
                      setDraft((prev) => ({ ...prev, micTestChecked: true }));
                    }}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-[#287BFF] px-3.5 py-2 font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
                  >
                    <Mic className="h-3.5 w-3.5" />
                    <span>{micPermissionStatus === 'GRANTED' ? 'Mic Active' : 'Test My Mic'}</span>
                  </button>
                </div>

                {/* Live discrete voice meter (zero decorative animation) */}
                <div className="space-y-1.5">
                  <div className="flex items-center justify-between text-[11px] text-[#94A3B8]">
                    <span>Live Voice Level</span>
                    <span className="font-mono tabular-nums">
                      {micPermissionStatus === 'GRANTED' ? `${micLevelDb.toFixed(0)} dBFS` : 'Waiting for mic'}
                    </span>
                  </div>
                  <div className="grid grid-cols-12 gap-1">
                    {Array.from({ length: 12 }).map((_, i) => {
                      const threshold = (i + 1) * (100 / 12);
                      const lit = micPermissionStatus === 'GRANTED' && micMeterPercent >= threshold;
                      return (
                        <div
                          key={i}
                          className={`h-2.5 rounded-xs ${
                            lit
                              ? i >= 10
                                ? 'bg-[#F43F5E]'
                                : i >= 7
                                  ? 'bg-[#F59E0B]'
                                  : 'bg-[#00E5FF]'
                              : 'bg-[#1F2737]'
                          }`}
                        />
                      );
                    })}
                  </div>
                </div>
              </div>
            )}

            {stepNum === 7 && (
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-3 text-xs">
                {SIMPLE_QUALITY_TIERS.map((tier) => {
                  const cfg = mapQualityTierToAutoSettings(tier);
                  const active = draft.preferredQualityTier === tier;
                  return (
                    <button
                      key={tier}
                      type="button"
                      data-testid={`onboarding-quality-${tier.replace(/\s+/g, '-')}`}
                      onClick={() =>
                        setDraft((prev) => ({ ...prev, preferredQualityTier: tier }))
                      }
                      className={`rounded-xl border p-4 text-left space-y-1.5 cursor-pointer ${
                        active
                          ? 'border-[#00E5FF] bg-[#00E5FF]/10'
                          : 'border-[#232B3D] bg-[#11151E] hover:border-[#287BFF]/60'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-1">
                        <span className="font-semibold text-white">{cfg.friendlyLabel}</span>
                      </div>
                      <p className="text-[11px] leading-relaxed text-[#94A3B8]">
                        {cfg.friendlySummary}
                      </p>
                      <div className="pt-1 font-mono text-[11px] text-[#00E5FF]">
                        {cfg.resolutionPreset} · {cfg.fps} FPS (Auto)
                      </div>
                    </button>
                  );
                })}
              </div>
            )}

            {stepNum === 8 && (
              <div className="rounded-xl border border-[#232B3D] bg-[#0F131C] p-5 space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="inline-flex items-center gap-1.5 rounded-md bg-[#181D28] px-2.5 py-1 font-mono text-[11px] text-[#00E5FF]">
                    <EyeOff className="h-3.5 w-3.5" />
                    <span>PRIVATE PREVIEW — NOT LIVE</span>
                  </span>
                  <span className="font-mono text-xs text-[#94A3B8]">
                    {activeQuality.resolutionPreset} · {activeQuality.fps} FPS Auto
                  </span>
                </div>

                <div className="flex aspect-video w-full flex-col items-center justify-center rounded-xl border border-[#262F42] bg-[#141925] p-6 text-center">
                  {draft.preferredMode === 'SCREEN_GAME' ? (
                    <Monitor className="h-10 w-10 text-[#A78BFA]" />
                  ) : (
                    <Camera className="h-10 w-10 text-[#00E5FF]" />
                  )}
                  <div className="mt-3 text-sm font-semibold text-white">
                    {draft.preferredMode === 'SCREEN_GAME'
                      ? 'Screen Live Preview Ready'
                      : 'Camera Live Preview Ready'}
                  </div>
                  <p className="mt-1 max-w-md text-xs text-[#94A3B8]">
                    Mic: {draft.preferredMicLabel} · Quality: {activeQuality.friendlyLabel} ·{' '}
                    {selectedDestinations.length} platform(s) selected
                  </p>
                </div>
              </div>
            )}

            {stepNum === 9 && (
              <div className="space-y-4 text-xs">
                <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-3">
                  {(
                    [
                      {
                        value: 'UNLISTED' as BroadcastPrivacy,
                        title: 'Unlisted Test Stream',
                        desc: 'Recommended for first test — only people with your link can watch.',
                      },
                      {
                        value: 'PRIVATE' as BroadcastPrivacy,
                        title: 'Private Test Stream',
                        desc: 'Only visible to your signed-in account (where supported).',
                      },
                      {
                        value: 'PUBLIC' as BroadcastPrivacy,
                        title: 'Public Live Stream',
                        desc: 'Visible immediately to all viewers on your channel.',
                      },
                    ] as const
                  ).map((opt) => {
                    const active = draft.preferredPrivacy === opt.value;
                    return (
                      <button
                        key={opt.value}
                        type="button"
                        data-testid={`onboarding-privacy-${opt.value}`}
                        onClick={() =>
                          setDraft((prev) => ({ ...prev, preferredPrivacy: opt.value }))
                        }
                        className={`rounded-xl border p-3.5 text-left space-y-1 cursor-pointer ${
                          active
                            ? 'border-[#00E5FF] bg-[#00E5FF]/10 text-white'
                            : 'border-[#232B3D] bg-[#11151E] text-[#CBD5E1]'
                        }`}
                      >
                        <div className="font-semibold text-white">{opt.title}</div>
                        <div className="text-[11px] text-[#94A3B8]">{opt.desc}</div>
                      </button>
                    );
                  })}
                </div>

                {/* Honest Platform Privacy Support Matrix */}
                <div
                  data-testid="onboarding-platform-privacy-notes"
                  className="rounded-xl border border-[#232B3D] bg-[#11151E] p-3.5 space-y-2"
                >
                  <div className="font-semibold text-white">
                    Platform Test-Stream Support ({anySupportsPrivate ? 'Unlisted/Private Ready' : 'Check Platform Rules'})
                  </div>
                  {(uniquePlatformSupports.length > 0
                    ? uniquePlatformSupports
                    : [
                        evaluatePlatformTestStreamSupport('YOUTUBE'),
                        evaluatePlatformTestStreamSupport('FACEBOOK_LIVE'),
                        evaluatePlatformTestStreamSupport('CUSTOM_RTMP'),
                      ]
                  ).map((sup) => (
                    <div
                      key={sup.platform}
                      className="flex items-start justify-between gap-3 border-t border-[#1F2737] pt-2 text-[11px]"
                    >
                      <div>
                        <span className="font-semibold text-white">{sup.label}: </span>
                        <span className="text-[#94A3B8]">{sup.explanation}</span>
                      </div>
                      <span
                        className={`shrink-0 font-mono ${
                          sup.supportsPrivateOrUnlisted ? 'text-[#00E5FF]' : 'text-[#F59E0B]'
                        }`}
                      >
                        {sup.supportsPrivateOrUnlisted ? 'PERMITTED' : 'PLATFORM RULE'}
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            )}

            {stepNum === 10 && (
              <div className="space-y-4 text-xs">
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                  <div className="rounded-xl border border-[#287BFF]/45 bg-[#11151E] p-4 space-y-2">
                    <div className="inline-flex items-center gap-2 font-semibold text-white">
                      <Play className="h-4 w-4 text-[#00E5FF]" />
                      <span>1. How to Start Live</span>
                    </div>
                    <p className="text-[#94A3B8] leading-relaxed">
                      Tap the blue <strong className="text-white">Start Live</strong> button once.
                      TGK STUDIO checks your microphone and connection, then starts your broadcast
                      smoothly.
                    </p>
                  </div>
                  <div className="rounded-xl border border-[#F43F5E]/40 bg-[#11151E] p-4 space-y-2">
                    <div className="inline-flex items-center gap-2 font-semibold text-white">
                      <Square className="h-4 w-4 text-[#F43F5E]" />
                      <span>2. How to End Live</span>
                    </div>
                    <p className="text-[#94A3B8] leading-relaxed">
                      When finished, tap <strong className="text-white">End Stream</strong> once.
                      TGK STUDIO stops the broadcast cleanly, frees battery/encoders, and keeps any
                      local recording in your Media tab.
                    </p>
                  </div>
                </div>

                <div className="flex items-center gap-2 rounded-xl border border-[#00E5FF]/35 bg-[#00E5FF]/10 px-4 py-3 text-[#E2E8F0]">
                  <ShieldCheck className="h-4 w-4 shrink-0 text-[#00E5FF]" />
                  <span>
                    Preferences saved for next time: <strong>{draft.preferredMode === 'SCREEN_GAME' ? 'Screen Live' : 'Camera Live'}</strong> ·{' '}
                    <strong>{activeQuality.friendlyLabel}</strong> ·{' '}
                    <strong>{draft.preferredPrivacy}</strong>.
                  </span>
                </div>
              </div>
            )}

            {/* Footer Controls */}
            <div className="flex flex-wrap items-center justify-between gap-3 border-t border-[#232B3D] pt-4">
              {stepNum > 1 ? (
                <button
                  type="button"
                  data-testid="onboarding-back-btn"
                  onClick={goBack}
                  className="inline-flex min-h-[40px] items-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#11151E] px-4 py-2 text-xs font-semibold text-[#CBD5E1] hover:text-white cursor-pointer"
                >
                  <ArrowLeft className="h-3.5 w-3.5" />
                  <span>Back</span>
                </button>
              ) : (
                <button
                  type="button"
                  onClick={handleSkipNow}
                  className="text-xs text-[#94A3B8] hover:text-white cursor-pointer"
                >
                  Skip for now — go straight to Home
                </button>
              )}

              {stepNum < 10 ? (
                <button
                  type="button"
                  data-testid="onboarding-next-btn"
                  onClick={goNext}
                  className="inline-flex min-h-[42px] items-center gap-2 rounded-lg bg-[#287BFF] px-5 py-2.5 text-xs font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
                >
                  <span>{stepNum === 1 ? 'Start Quick Guide' : 'Continue'}</span>
                  <ArrowRight className="h-3.5 w-3.5" />
                </button>
              ) : (
                <div className="flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    data-testid="onboarding-finish-home-btn"
                    onClick={() => finish('HOME')}
                    className="inline-flex min-h-[42px] items-center gap-1.5 rounded-lg border border-[#2B354B] bg-[#11151E] px-4 py-2.5 text-xs font-semibold text-white hover:border-[#00E5FF] cursor-pointer"
                  >
                    <span>Save &amp; Open Home</span>
                  </button>
                  <button
                    type="button"
                    data-testid="onboarding-finish-launch-btn"
                    onClick={() => finish('LIVE_SETUP')}
                    className="inline-flex min-h-[42px] items-center gap-2 rounded-lg bg-[#287BFF] px-5 py-2.5 text-xs font-semibold text-white hover:bg-[#1E6CE8] cursor-pointer"
                  >
                    <Radio className="h-3.5 w-3.5" />
                    <span>
                      {draft.preferredPrivacy === 'UNLISTED'
                        ? 'Launch Unlisted Test Setup'
                        : 'Launch My Stream Setup'}
                    </span>
                  </button>
                </div>
              )}
            </div>
          </section>
        </div>
      </main>
    </div>
  );
};

export const BeginnerHelpDrawer: React.FC<{
  open: boolean;
  onClose: () => void;
  onReplayOnboarding: () => void;
  experienceMode: StudioExperienceMode;
  onExperienceModeChange: (mode: StudioExperienceMode) => void;
}> = ({ open, onClose, onReplayOnboarding, experienceMode, onExperienceModeChange }) => {
  if (!open) return null;

  return (
    <div
      data-testid="beginner-help-modal"
      role="dialog"
      aria-modal="true"
      aria-label="TGK Studio Quick Help"
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4"
    >
      <div className="w-full max-w-lg rounded-2xl border border-[#262F42] bg-[#141925] p-5 space-y-4">
        <div className="flex items-center justify-between border-b border-[#232B3D] pb-3">
          <div className="flex items-center gap-2">
            <HelpCircle className="h-4 w-4 text-[#00E5FF]" />
            <h2 className="text-sm font-semibold text-white">TGK STUDIO Quick Help</h2>
          </div>
          <button
            type="button"
            aria-label="Close help"
            data-testid="close-help-btn"
            onClick={onClose}
            className="rounded-lg p-1.5 text-[#94A3B8] hover:bg-[#181D28] hover:text-white cursor-pointer"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="space-y-3 max-h-[55vh] overflow-y-auto pr-1">
          {BEGINNER_HELP_TOPICS.map((topic) => (
            <div
              key={topic.id}
              className="rounded-xl border border-[#232B3D] bg-[#11151E] p-3.5 space-y-1 text-xs"
            >
              <div className="font-semibold text-white">{topic.question}</div>
              <p className="leading-relaxed text-[#94A3B8]">{topic.answer}</p>
            </div>
          ))}
        </div>

        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#232B3D] pt-3">
          <button
            type="button"
            data-testid="replay-onboarding-btn"
            onClick={() => {
              onClose();
              onReplayOnboarding();
            }}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#00E5FF]/45 bg-[#00E5FF]/10 px-3.5 py-2 text-xs font-semibold text-[#00E5FF] hover:bg-[#00E5FF]/20 cursor-pointer"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            <span>Replay First-Time Guide</span>
          </button>

          <button
            type="button"
            onClick={() =>
              onExperienceModeChange(experienceMode === 'EASY' ? 'PRO' : 'EASY')
            }
            className="rounded-lg border border-[#2B354B] bg-[#181D28] px-3.5 py-2 text-xs font-semibold text-white hover:border-[#8B5CF6] cursor-pointer"
          >
            {experienceMode === 'EASY' ? 'Switch to Pro Mode' : 'Switch to Easy Mode'}
          </button>
        </div>
      </div>
    </div>
  );
};

const InfoTile: React.FC<{ icon: React.ReactNode; title: string; desc: string }> = ({
  icon,
  title,
  desc,
}) => (
  <div className="rounded-xl border border-[#232B3D] bg-[#11151E] p-3.5 space-y-1.5">
    <div className="flex items-center gap-2 font-semibold text-white">
      {icon}
      <span>{title}</span>
    </div>
    <p className="text-[11px] leading-relaxed text-[#94A3B8]">{desc}</p>
  </div>
);
