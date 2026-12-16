import React, { useState } from 'react';
import {
  Camera,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  Clock,
  Film,
  Heart,
  Layers,
  Mic,
  MicOff,
  Monitor,
  Play,
  Radio,
  Sliders,
  Wifi,
  WifiOff,
  Zap,
} from 'lucide-react';
import {
  BroadcastStreamingMode,
  RecentStreamSession,
} from '../../studio/broadcastPrep';
import {
  READY_MADE_SCENES,
  StudioExperienceMode,
} from '../../studio/easyProUx';
import {
  AudioBusConfig,
  AudioInputDevice,
  CapacityEvaluation,
  LocalRecordingItem,
  StreamDestination,
  StudioScene,
  formatBytes,
  formatDuration,
} from '../../studio/studioEngine';
import {
  OAuthProviderId,
  PlatformAuthStatusSnapshot,
} from '../../studio/platformAuth';
import {
  StudioPermissionId,
  StudioPermissionStateMap,
} from '../../studio/studioPermissions';
import {
  FacebookLogoMark,
  GoogleLogoMark,
  PlatformLoginPanel,
} from './PlatformLoginPanel';
import { StudioPermissionsPanel } from './StudioPermissionsPanel';

interface HomeViewProps {
  experienceMode: StudioExperienceMode;
  onExperienceModeChange: (mode: StudioExperienceMode) => void;
  destinations: StreamDestination[];
  capacity: CapacityEvaluation;
  selectedMic: AudioInputDevice | null;
  micBus: AudioBusConfig;
  recordings: LocalRecordingItem[];
  scenes: StudioScene[];
  activeSceneId: string;
  recentSessions: RecentStreamSession[];
  micLevelDb: number;
  isRecording: boolean;
  onStartStreamingWizard: (mode: BroadcastStreamingMode) => void;
  onOneTapQuickSetup: (mode: 'CAMERA' | 'SCREEN_GAME') => void;
  onOpenMyStudio: () => void;
  onOpenRecordingLibrary: () => void;
  onOpenMultiStream: () => void;
  onOpenSceneEditor: () => void;
  onSelectSavedScene: (sceneId: string) => void;
  onToggleDestination: (id: string) => void;
  quickSetupSummary?: { available: boolean; headline: string; summaryLine: string };
  onResumeQuickSetup?: () => void;
  onReplayOnboarding?: () => void;
  platformAuth?: PlatformAuthStatusSnapshot;
  authBusyProvider?: OAuthProviderId | null;
  authNotice?: string | null;
  authFallbackUrl?: string | null;
  onPlatformLogin?: (provider: OAuthProviderId, scopeMode?: 'basic' | 'live') => void;
  onPlatformDisconnect?: (provider: OAuthProviderId) => void;
  onClearAuthNotice?: () => void;
  permissionStates?: StudioPermissionStateMap;
  onRequestPermission?: (id: StudioPermissionId) => void;
  onRefreshPermissions?: () => void;
  busyPermissionId?: StudioPermissionId | null;
  permissionNotice?: string | null;
}

export const HomeView: React.FC<HomeViewProps> = ({
  experienceMode,
  onExperienceModeChange,
  destinations,
  capacity,
  selectedMic,
  micBus,
  recordings,
  scenes,
  activeSceneId,
  recentSessions,
  micLevelDb,
  isRecording,
  onStartStreamingWizard,
  onOneTapQuickSetup,
  onOpenMyStudio,
  onOpenRecordingLibrary,
  onOpenMultiStream,
  onOpenSceneEditor,
  onSelectSavedScene,
  onToggleDestination,
  quickSetupSummary,
  onResumeQuickSetup,
  onReplayOnboarding,
  platformAuth,
  authBusyProvider = null,
  authNotice = null,
  authFallbackUrl = null,
  onPlatformLogin,
  onPlatformDisconnect,
  onClearAuthNotice,
  permissionStates,
  onRequestPermission,
  onRefreshPermissions,
  busyPermissionId = null,
  permissionNotice = null,
}) => {
  const [showDeviceDetails, setShowDeviceDetails] = useState<boolean>(
    experienceMode === 'PRO',
  );
  const [favoriteSceneIds, setFavoriteSceneIds] = useState<string[]>([
    scenes[0]?.id ?? 'scene-main',
  ]);

  const selectedDestinations = destinations.filter((d) => d.selected);
  const isOnline = typeof navigator !== 'undefined' ? navigator.onLine : true;
  const isPro = experienceMode === 'PRO';

  const toggleFavorite = (id: string) => {
    setFavoriteSceneIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id],
    );
  };

  return (
    <div className="space-y-6">
      {/* Remembered Quick Setup Banner (when saved preferences exist) */}
      {quickSetupSummary?.available && onResumeQuickSetup && (
        <section
          data-testid="home-quick-setup-card"
          className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-[#7C3AED]/45 bg-[#121024] px-4 py-3 text-xs"
        >
          <div className="min-w-0">
            <div className="font-bold text-white">{quickSetupSummary.headline}</div>
            <div className="mt-0.5 text-[11px] text-[#94A3B8]">
              {quickSetupSummary.summaryLine}
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2 shrink-0">
            <button
              type="button"
              data-testid="home-resume-saved-setup-btn"
              onClick={onResumeQuickSetup}
              className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] px-4 py-1.5 text-xs font-bold text-white hover:opacity-90 cursor-pointer"
            >
              <Zap className="h-3.5 w-3.5" />
              <span>Quick Setup</span>
            </button>
            {onReplayOnboarding && (
              <button
                type="button"
                onClick={onReplayOnboarding}
                className="rounded-xl border border-[#2A2E45] bg-[#141726] px-3 py-2 text-xs font-semibold text-[#CBD5E1] hover:text-white cursor-pointer"
              >
                Replay Guide
              </button>
            )}
          </div>
        </section>
      )}

      {/* TGK 5.0 Unified Synthwave Neon Hero Banner (matching TGK RETRO X reference) */}
      <section
        data-testid="tgk-hero-banner"
        className="tgk-hero-grid relative overflow-hidden rounded-2xl border border-[#2E2450] p-5 sm:p-7"
      >
        {/* Pure Vector Synthwave Perspective Grid & Broadcast Wireframe Art */}
        <svg
          aria-hidden="true"
          viewBox="0 0 960 260"
          preserveAspectRatio="none"
          className="pointer-events-none absolute inset-0 h-full w-full opacity-80"
        >
          <defs>
            <linearGradient id="tgkGridStroke" x1="0%" y1="0%" x2="100%" y2="0%">
              <stop offset="0%" stopColor="#22D3EE" stopOpacity="0.45" />
              <stop offset="50%" stopColor="#A855F7" stopOpacity="0.55" />
              <stop offset="100%" stopColor="#EC4899" stopOpacity="0.45" />
            </linearGradient>
            <linearGradient id="tgkHorizonGlow" x1="0%" y1="0%" x2="0%" y2="100%">
              <stop offset="0%" stopColor="#A855F7" stopOpacity="0.0" />
              <stop offset="50%" stopColor="#A855F7" stopOpacity="0.35" />
              <stop offset="100%" stopColor="#08090F" stopOpacity="0.0" />
            </linearGradient>
          </defs>
          {/* Horizon Glow */}
          <rect x="0" y="95" width="960" height="46" fill="url(#tgkHorizonGlow)" />
          {/* Perspective Floor Grid */}
          {[120, 145, 175, 210, 250].map((y) => (
            <line
              key={y}
              x1="0"
              y1={y}
              x2="960"
              y2={y}
              stroke="url(#tgkGridStroke)"
              strokeWidth="1"
              strokeOpacity="0.45"
            />
          ))}
          {[-240, -80, 80, 240, 400, 560, 720, 880, 1040, 1200].map((x, idx) => (
            <line
              key={idx}
              x1={480 + (x - 480) * 0.28}
              y1="115"
              x2={x}
              y2="260"
              stroke="url(#tgkGridStroke)"
              strokeWidth="1"
              strokeOpacity="0.42"
            />
          ))}
          {/* Subtle Neon Broadcast Camera + Signal Rings on Right */}
          <g transform="translate(690, 40)" className="opacity-25 sm:opacity-75">
            <rect
              x="20"
              y="38"
              width="148"
              height="96"
              rx="22"
              fill="none"
              stroke="#A855F7"
              strokeWidth="2.4"
            />
            <circle cx="94" cy="86" r="32" fill="none" stroke="#22D3EE" strokeWidth="2.4" />
            <circle cx="94" cy="86" r="14" fill="none" stroke="#EC4899" strokeWidth="2" />
            <path
              d="M168 68 L212 48 L212 124 L168 104 Z"
              fill="none"
              stroke="#22D3EE"
              strokeWidth="2.2"
              strokeLinejoin="round"
            />
            <path
              d="M52 24 C74 10, 114 10, 136 24"
              fill="none"
              stroke="#EC4899"
              strokeWidth="2"
              strokeLinecap="round"
            />
            <path
              d="M32 10 C68 -10, 120 -10, 156 10"
              fill="none"
              stroke="#A855F7"
              strokeWidth="1.8"
              strokeLinecap="round"
              strokeOpacity="0.7"
            />
          </g>
        </svg>

        <div className="relative z-10 flex flex-col gap-5 lg:flex-row lg:items-end lg:justify-between">
          <div className="space-y-2 max-w-xl">
            <div className="flex flex-wrap items-center gap-2 text-xs text-[#CBD5E1]">
              <span className="font-mono font-semibold text-[#22D3EE]">
                {isPro ? 'PRO MODE' : 'EASY MODE'}
              </span>
              <span aria-hidden="true" className="text-[#64748B]">
                ·
              </span>
              <span>TGK Studio Live Workflow</span>
              <span aria-hidden="true" className="text-[#64748B]">
                ·
              </span>
              <span>
                {selectedDestinations.length === 0
                  ? 'Standby'
                  : `${selectedDestinations.length} Platform${selectedDestinations.length > 1 ? 's' : ''} Active`}
              </span>
            </div>

            <h1 className="text-3xl font-extrabold tracking-tight text-white sm:text-4xl">
              TGK LIVE{' '}
              <span className="text-[#00E5FF] drop-shadow-[0_0_12px_rgba(0,229,255,0.55)]">
                X
              </span>
            </h1>

            <p className="font-mono text-[10px] font-semibold tracking-[0.1em] text-[#F472B6] sm:text-xs sm:tracking-[0.18em]">
              PROFESSIONAL EDITION · POWERED BY TGK LIVE
            </p>
          </div>

          {/* Right Quick Readiness & Mode Control */}
          <div className="flex flex-wrap items-center gap-2.5 shrink-0">
            <button
              type="button"
              data-testid="home-one-tap-setup-btn"
              onClick={() => onOneTapQuickSetup('CAMERA')}
              className="inline-flex min-h-[44px] items-center gap-2 rounded-xl border border-[#22D3EE]/55 bg-[#081A24]/90 px-4 py-2 text-xs font-bold text-[#22D3EE] hover:bg-[#0D2837] cursor-pointer"
            >
              <Zap className="h-4 w-4" />
              <span>One-Tap Setup</span>
            </button>
            <button
              type="button"
              onClick={() => onExperienceModeChange(isPro ? 'EASY' : 'PRO')}
              className="inline-flex min-h-[44px] items-center gap-1.5 rounded-xl border border-[#7C3AED]/55 bg-[#16102B]/90 px-4 py-2 text-xs font-bold text-[#E9D5FF] hover:bg-[#211740] cursor-pointer"
            >
              <span>{isPro ? 'Switch to Easy' : 'Switch to Pro'}</span>
            </button>
          </div>
        </div>
      </section>

      {/* Signature 2x2 Action Button Grid (Directly Matching TGK RETRO 5.0 Reference) */}
      <section aria-label="Quick launch broadcast actions" className="grid grid-cols-2 gap-3 sm:gap-4">
        {/* Top-Left: Purple Outlined Pill Button -> Start Live */}
        <button
          type="button"
          data-testid="home-start-live-btn"
          onClick={() => onStartStreamingWizard('CAMERA')}
          className="group flex min-h-[58px] items-center justify-center gap-2.5 rounded-2xl border border-[#7C3AED]/70 bg-[#120F24] px-4 py-3.5 text-sm font-bold text-[#E9D5FF] transition-all hover:border-[#A855F7] hover:bg-[#191434] cursor-pointer"
        >
          <Radio className="h-4 w-4 text-[#C084FC] transition-transform group-hover:scale-110" />
          <span className="truncate">Start Live</span>
        </button>

        {/* Top-Right: Teal/Cyan Outlined Pill Button -> Screen Live */}
        <button
          type="button"
          data-testid="home-shortcut-screen"
          onClick={() => onStartStreamingWizard('SCREEN_GAME')}
          className="group flex min-h-[58px] items-center justify-center gap-2.5 rounded-2xl border border-[#0891B2]/70 bg-[#0A1B24] px-4 py-3.5 text-sm font-bold text-[#22D3EE] transition-all hover:border-[#22D3EE] hover:bg-[#0D2532] cursor-pointer"
        >
          <Monitor className="h-4 w-4 text-[#22D3EE] transition-transform group-hover:scale-110" />
          <span className="truncate">Screen Live</span>
        </button>

        {/* Bottom-Left: Vibrant Purple-to-Magenta Gradient CTA -> Camera Live */}
        <button
          type="button"
          data-testid="home-shortcut-camera"
          onClick={() => onStartStreamingWizard('CAMERA')}
          className="group flex min-h-[58px] items-center justify-center gap-2.5 rounded-2xl bg-gradient-to-r from-[#8B5CF6] via-[#C026D3] to-[#EC4899] px-4 py-3.5 text-sm font-bold text-white shadow-[0_6px_24px_rgba(192,38,211,0.32)] transition-opacity hover:opacity-95 cursor-pointer"
        >
          <Camera className="h-4 w-4 text-white transition-transform group-hover:scale-110" />
          <span className="truncate">Camera Live</span>
        </button>

        {/* Bottom-Right: Sleek Dark Outlined Button -> My Studio */}
        <button
          type="button"
          data-testid="home-shortcut-my-studio"
          onClick={onOpenMyStudio}
          className="group flex min-h-[58px] items-center justify-center gap-2.5 rounded-2xl border border-[#2B2F45] bg-[#121420] px-4 py-3.5 text-sm font-bold text-white transition-colors hover:border-[#7C3AED]/70 hover:bg-[#181B2C] cursor-pointer"
        >
          <Sliders className="h-4 w-4 text-[#FBBF24] transition-transform group-hover:scale-110" />
          <span className="truncate">My Studio</span>
        </button>
      </section>

      {/* Instant Above-the-Fold Google / YouTube & Facebook Account Sign-In Strip */}
      {platformAuth && onPlatformLogin && (
        <section
          data-testid="home-quick-social-login"
          aria-label="Quick Google and Facebook account sign-in"
          className="rounded-2xl border border-[#282447] bg-[#11131E] p-3.5 sm:p-4 space-y-2.5"
        >
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
            <span className="font-bold text-white">Sign in with Google or Facebook</span>
            <span className="font-mono text-[11px] text-[#34D399]">
              {platformAuth.youtube || platformAuth.facebook
                ? 'Account Connected'
                : platformAuth.youtubeConfigured && platformAuth.facebookConfigured
                  ? 'OAuth Live & Ready'
                  : 'Connect Streaming Accounts'}
            </span>
          </div>
          <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
            <button
              type="button"
              data-testid="home-quick-google-btn"
              disabled={authBusyProvider === 'youtube'}
              onClick={() => onPlatformLogin('youtube', 'live')}
              className={`inline-flex min-h-[44px] items-center justify-center gap-2 rounded-xl px-4 py-2 text-xs font-extrabold transition-opacity cursor-pointer ${
                platformAuth.youtube
                  ? 'border border-[#10B981]/50 bg-[#10B981]/15 text-[#6EE7B7]'
                  : 'bg-white text-[#11131E] hover:bg-[#F1F5F9]'
              }`}
            >
              <GoogleLogoMark className="h-4 w-4 shrink-0" />
              <span className="truncate">
                {platformAuth.youtube
                  ? `Google: ${platformAuth.youtube.title}`
                  : authBusyProvider === 'youtube'
                    ? 'Opening Google...'
                    : 'Continue with Google / YouTube'}
              </span>
            </button>

            <button
              type="button"
              data-testid="home-quick-facebook-btn"
              disabled={authBusyProvider === 'facebook'}
              onClick={() => onPlatformLogin('facebook', 'live')}
              className={`inline-flex min-h-[44px] items-center justify-center gap-2 rounded-xl px-4 py-2 text-xs font-extrabold transition-opacity cursor-pointer ${
                platformAuth.facebook
                  ? 'border border-[#10B981]/50 bg-[#10B981]/15 text-[#6EE7B7]'
                  : 'bg-[#1877F2] text-white hover:bg-[#1565D8]'
              }`}
            >
              <FacebookLogoMark className="h-4 w-4 shrink-0" />
              <span className="truncate">
                {platformAuth.facebook
                  ? `Facebook: ${platformAuth.facebook.name}`
                  : authBusyProvider === 'facebook'
                    ? 'Opening Facebook...'
                    : 'Continue with Facebook'}
              </span>
            </button>
          </div>
        </section>
      )}

      {/* Live Status Strip + Expandable Device Details */}
      <section className="rounded-2xl border border-[#22263A] bg-[#11131E] px-4 py-3.5 sm:px-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-[#CBD5E1]">
            <span className="inline-flex items-center gap-1.5">
              {micBus.muted ? (
                <MicOff className="h-3.5 w-3.5 text-[#F87171]" />
              ) : (
                <Mic className="h-3.5 w-3.5 text-[#22D3EE]" />
              )}
              <span>{micBus.muted ? 'Mic muted' : 'Mic ready'}</span>
            </span>
            <span className="inline-flex items-center gap-1.5">
              {isOnline ? (
                <Wifi className="h-3.5 w-3.5 text-[#22D3EE]" />
              ) : (
                <WifiOff className="h-3.5 w-3.5 text-[#F87171]" />
              )}
              <span>{isOnline ? 'Internet connected' : 'Offline'}</span>
            </span>
            <span className="text-[#94A3B8]">
              {selectedDestinations.length === 0
                ? 'No platform selected'
                : `${selectedDestinations.length} platform${selectedDestinations.length > 1 ? 's' : ''} ready`}
            </span>
          </div>

          <button
            type="button"
            onClick={() => setShowDeviceDetails((prev) => !prev)}
            aria-expanded={showDeviceDetails}
            className="inline-flex min-h-[34px] items-center gap-1 rounded-xl border border-[#2A2E45] bg-[#171A29] px-3 py-1.5 text-xs font-semibold text-[#CBD5E1] hover:text-white whitespace-nowrap shrink-0 cursor-pointer"
          >
            <span>Device Details</span>
            {showDeviceDetails ? (
              <ChevronUp className="h-3.5 w-3.5" />
            ) : (
              <ChevronDown className="h-3.5 w-3.5" />
            )}
          </button>
        </div>

        {showDeviceDetails && (
          <div className="mt-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
            <div className="rounded-xl border border-[#22263A] bg-[#0B0D16] p-3 text-xs">
              <div className="text-[#94A3B8]">Microphone</div>
              <div className="mt-1 truncate font-bold text-white">
                {selectedMic?.label ?? 'System Default Mic'}
              </div>
              <div className="mt-0.5 font-mono text-[11px] text-[#64748B] tabular-nums">
                {micBus.muted
                  ? 'Muted'
                  : `${micLevelDb.toFixed(0)} dBFS · ${Math.round(micBus.volume * 100)}%`}
              </div>
            </div>

            <div className="rounded-xl border border-[#22263A] bg-[#0B0D16] p-3 text-xs">
              <div className="text-[#94A3B8]">Estimated Upload</div>
              <div className="mt-1 font-mono font-bold text-white tabular-nums">
                {(capacity.totalBandwidthKbps / 1000).toFixed(1)} Mbps
              </div>
              <div className="mt-0.5 text-[11px] text-[#64748B]">
                {isOnline ? 'Connection ready' : 'Check network'}
              </div>
            </div>

            <div className="rounded-xl border border-[#22263A] bg-[#0B0D16] p-3 text-xs">
              <div className="text-[#94A3B8]">Video Encoders</div>
              <div className="mt-1 font-mono font-bold text-white tabular-nums">
                {capacity.requiredEncoders} / {capacity.maxHardwareEncoders} used
              </div>
              <div
                className={`mt-0.5 text-[11px] ${
                  capacity.withinLimit ? 'text-[#22D3EE]' : 'text-[#F87171]'
                }`}
              >
                {capacity.withinLimit ? 'Device capacity OK' : 'Too many streams selected'}
              </div>
            </div>

            <div className="rounded-xl border border-[#22263A] bg-[#0B0D16] p-3 text-xs">
              <div className="text-[#94A3B8]">Saved Recordings</div>
              <div className="mt-1 font-mono font-bold text-white tabular-nums">
                {recordings.length} clip{recordings.length === 1 ? '' : 's'}
              </div>
              <div className="mt-0.5 text-[11px] text-[#64748B]">
                {isRecording ? 'Recording active' : 'Ready to record'}
              </div>
            </div>
          </div>
        )}
      </section>

      {/* TGK Live Studio Permissions & Readiness Center */}
      {permissionStates && onRequestPermission && onRefreshPermissions && (
        <StudioPermissionsPanel
          permissionStates={permissionStates}
          onRequestPermission={onRequestPermission}
          onRefreshPermissions={onRefreshPermissions}
          busyPermissionId={busyPermissionId}
          permissionNotice={permissionNotice}
        />
      )}

      {/* Main Content Grid: Continue Streaming / Ready-Made Scene Cards + Connected Platforms */}
      <div className="grid grid-cols-1 gap-6 xl:grid-cols-12">
        {/* Left Column: CONTINUE STREAMING — Iconic TGK 5.0 Vertical Cards with Coral-Red CTA */}
        <section className="xl:col-span-6 space-y-4">
          <div className="flex items-center justify-between gap-2 px-0.5">
            <div className="flex items-center gap-2 text-xs font-bold tracking-[0.14em] text-[#CBD5E1]">
              <span>CONTINUE STREAMING</span>
              <span aria-hidden="true" className="text-[#64748B]">
                ·
              </span>
              <span className="font-mono text-[#22D3EE] tabular-nums">
                {scenes.length} Scenes
              </span>
            </div>
            <button
              type="button"
              onClick={onOpenSceneEditor}
              className="inline-flex items-center gap-0.5 text-xs font-bold text-[#C084FC] hover:text-[#E9D5FF] cursor-pointer"
            >
              <span>Library ({scenes.length})</span>
              <ChevronRight className="h-3.5 w-3.5" />
            </button>
          </div>

          <div className="space-y-3.5">
            {(isPro ? scenes.slice(0, 4) : READY_MADE_SCENES.slice(0, 3)).map((item) => {
              const isSceneObj = 'sources' in item;
              const matchedScene = isSceneObj
                ? item
                : scenes.find((s) =>
                    s.name.toLowerCase().includes(item.sceneKeyword.toLowerCase()),
                  ) ?? scenes[0];

              const cardId = isSceneObj ? item.id : item.id;
              const title = isSceneObj ? item.name : item.title;
              const tag = isSceneObj
                ? item.orientation === 'LANDSCAPE_16_9'
                  ? '16:9 HD'
                  : '9:16 VERT'
                : item.sceneKeyword.toUpperCase().slice(0, 8);
              const specLine = isSceneObj
                ? `${item.sources.length} Source(s) · ${item.captureMode.replace(/_/g, ' ')}`
                : item.subtitle;
              const isActive = matchedScene?.id === activeSceneId;
              const isFav = favoriteSceneIds.includes(cardId);

              return (
                <article
                  key={cardId}
                  data-testid={`home-stream-card-${cardId}`}
                  className={`rounded-2xl border p-4 sm:p-5 transition-colors ${
                    isActive
                      ? 'border-[#7C3AED]/60 bg-[#131424]'
                      : 'border-[#23263A] bg-[#11131E] hover:border-[#343854]'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="inline-flex items-center rounded-lg border border-[#E9453A]/45 bg-[#2A1418] px-2.5 py-0.5 font-mono text-[10px] font-bold tracking-wider text-[#F87171]">
                      {tag}
                    </span>
                    <button
                      type="button"
                      aria-label={`Favorite ${title}`}
                      onClick={() => toggleFavorite(cardId)}
                      className="flex h-9 w-9 items-center justify-center rounded-xl text-[#94A3B8] hover:bg-[#1B1E30] hover:text-[#EC4899] cursor-pointer"
                    >
                      <Heart
                        className={`h-4 w-4 ${
                          isFav ? 'fill-[#EC4899] text-[#EC4899]' : ''
                        }`}
                      />
                    </button>
                  </div>

                  <div className="mt-2.5">
                    <h3 className="text-base font-bold text-white sm:text-lg">{title}</h3>
                    <p className="mt-0.5 text-xs text-[#94A3B8]">{specLine}</p>
                  </div>

                  <button
                    type="button"
                    onClick={() => {
                      if (matchedScene) onSelectSavedScene(matchedScene.id);
                    }}
                    className="mt-4 inline-flex min-h-[46px] w-full items-center justify-center gap-2 rounded-xl bg-[#E9453A] px-4 py-2.5 text-xs font-extrabold tracking-[0.08em] text-white shadow-[0_6px_18px_rgba(233,69,58,0.28)] transition-colors hover:bg-[#D8392F] cursor-pointer"
                  >
                    <Play className="h-3.5 w-3.5 fill-current" />
                    <span>{isActive ? 'CONTINUE LIVE' : 'START SCENE'}</span>
                  </button>
                </article>
              );
            })}
          </div>
        </section>

        {/* Right Column: Connected Platforms (YouTube & Facebook OAuth) + Recent Streams */}
        <div className="xl:col-span-6 space-y-6">
          <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 sm:p-5 space-y-4">
            <div className="flex items-center justify-between gap-3 border-b border-[#1F2337] pb-3.5">
              <div>
                <h2 className="text-sm font-bold tracking-wide text-white">
                  CONNECTED PLATFORMS
                </h2>
                <p className="mt-0.5 text-xs text-[#94A3B8]">
                  Sign in with YouTube or Facebook and select destinations.
                </p>
              </div>
              <button
                type="button"
                onClick={onOpenMultiStream}
                className="rounded-xl border border-[#7C3AED]/55 bg-[#181330] px-3 py-1.5 text-xs font-bold text-[#C084FC] hover:text-white whitespace-nowrap cursor-pointer"
              >
                Add / Manage
              </button>
            </div>

            {platformAuth && onPlatformLogin && onPlatformDisconnect && (
              <PlatformLoginPanel
                authStatus={platformAuth}
                busyProvider={authBusyProvider}
                authNotice={authNotice}
                authFallbackUrl={authFallbackUrl}
                onLogin={onPlatformLogin}
                onDisconnect={onPlatformDisconnect}
                onClearNotice={onClearAuthNotice}
                compact
              />
            )}

            <div className="space-y-2.5">
              {destinations.map((dest) => (
                <div
                  key={dest.id}
                  className={`flex flex-wrap items-center justify-between gap-3 rounded-xl border px-4 py-3 text-xs ${
                    dest.selected
                      ? 'border-[#7C3AED]/65 bg-[#181330]'
                      : 'border-[#21253A] bg-[#0B0D16]'
                  }`}
                >
                  <div className="min-w-0">
                    <div className="font-bold text-white">{dest.label}</div>
                    <div className="mt-0.5 text-[#94A3B8]">
                      {dest.accountLabel}
                      {isPro && (
                        <span className="font-mono text-[11px] text-[#64748B]">
                          {' '}
                          · {dest.orientation === 'LANDSCAPE_16_9' ? '16:9' : '9:16'} ·{' '}
                          {dest.bitrateKbps} kbps
                        </span>
                      )}
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() => onToggleDestination(dest.id)}
                    className={`min-h-[36px] rounded-xl px-3.5 py-1.5 text-xs font-bold cursor-pointer ${
                      dest.selected
                        ? 'bg-gradient-to-r from-[#8B5CF6] to-[#EC4899] text-white'
                        : 'border border-[#2A2E45] bg-[#151828] text-[#CBD5E1] hover:text-white'
                    }`}
                  >
                    {dest.selected ? 'Selected' : 'Select'}
                  </button>
                </div>
              ))}
            </div>
          </section>

          {/* Recent Streams & Recordings */}
          <section className="rounded-2xl border border-[#23263A] bg-[#11131E] p-4 sm:p-5 space-y-3.5">
            <div className="flex items-center justify-between border-b border-[#1F2337] pb-3">
              <div className="flex items-center gap-2">
                <Clock className="h-4 w-4 text-[#22D3EE]" />
                <h2 className="text-sm font-bold tracking-wide text-white">RECENT STREAMS</h2>
              </div>
              <button
                type="button"
                onClick={onOpenRecordingLibrary}
                className="inline-flex items-center gap-1 text-xs font-bold text-[#C084FC] hover:text-[#E9D5FF] cursor-pointer"
              >
                <Film className="h-3.5 w-3.5" />
                <span>Recordings ({recordings.length})</span>
              </button>
            </div>

            {recentSessions.length === 0 && recordings.length === 0 ? (
              <div className="rounded-xl border border-dashed border-[#2A2E45] bg-[#0B0D16] p-4 text-center text-xs">
                <div className="font-semibold text-[#CBD5E1]">No recent streams yet</div>
                <p className="mt-1 text-[#94A3B8]">
                  Tap Start Live or Camera Live above — your broadcasts and MP4 clips will appear
                  here.
                </p>
              </div>
            ) : (
              <div className="space-y-2.5">
                {recentSessions.slice(0, 3).map((sess) => (
                  <div
                    key={sess.id}
                    className="rounded-xl border border-[#21253A] bg-[#0B0D16] px-3.5 py-2.5 text-xs"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="truncate font-bold text-white">{sess.title}</span>
                      <span className="font-mono text-[11px] text-[#22D3EE] shrink-0">
                        {sess.statusLabel}
                      </span>
                    </div>
                    <div className="mt-0.5 text-[11px] text-[#94A3B8]">
                      {sess.resolutionSummary} · {sess.destinationsSummary}
                    </div>
                  </div>
                ))}
                {recordings.slice(0, 2).map((rec) => (
                  <div
                    key={rec.id}
                    className="flex items-center justify-between rounded-xl border border-[#21253A] bg-[#0B0D16] px-3.5 py-2.5 text-xs"
                  >
                    <div className="min-w-0">
                      <div className="truncate font-semibold text-white">{rec.title}</div>
                      <div className="font-mono text-[11px] text-[#94A3B8] tabular-nums">
                        {rec.resolution} · {formatDuration(rec.durationSec)} ·{' '}
                        {formatBytes(rec.sizeBytes)}
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={onOpenRecordingLibrary}
                      className="text-xs font-bold text-[#C084FC] hover:underline cursor-pointer"
                    >
                      Open
                    </button>
                  </div>
                ))}
              </div>
            )}
          </section>

          {/* Compact Studio Tools Strip (echoing the bottom Consoles strip in reference) */}
          <section className="space-y-2.5">
            <div className="px-0.5 text-xs font-bold tracking-[0.14em] text-[#CBD5E1]">
              STUDIO MODULES
            </div>
            <div className="grid grid-cols-2 gap-3">
              <button
                type="button"
                onClick={onOpenSceneEditor}
                className="flex items-center justify-between rounded-2xl border border-[#3B1F35] bg-[#160F1B] px-4 py-3.5 text-left hover:border-[#EC4899]/60 cursor-pointer"
              >
                <div>
                  <div className="text-sm font-extrabold text-white">SCENES</div>
                  <div className="text-[11px] text-[#94A3B8]">{scenes.length} layouts</div>
                </div>
                <Layers className="h-5 w-5 text-[#EC4899]" />
              </button>
              <button
                type="button"
                onClick={onOpenMyStudio}
                className="flex items-center justify-between rounded-2xl border border-[#1B3347] bg-[#0E1722] px-4 py-3.5 text-left hover:border-[#22D3EE]/60 cursor-pointer"
              >
                <div>
                  <div className="text-sm font-extrabold text-white">VTUBER</div>
                  <div className="text-[11px] text-[#94A3B8]">Overlays &amp; FX</div>
                </div>
                <Sliders className="h-5 w-5 text-[#22D3EE]" />
              </button>
            </div>
          </section>
        </div>
      </div>
    </div>
  );
};
