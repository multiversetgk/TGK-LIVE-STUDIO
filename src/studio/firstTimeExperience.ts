import { BroadcastPrivacy } from './broadcastPrep';
import { DestinationPlatform } from './studioEngine';
import { CompatibilityProfileTier, ResolutionPresetId } from './universalCompatibility';

export type FirstTimeStepNumber = 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10;

export interface FirstTimeStepMeta {
  step: FirstTimeStepNumber;
  id:
    | 'welcome'
    | 'camera_live'
    | 'screen_live'
    | 'connect_accounts'
    | 'select_microphone'
    | 'test_microphone'
    | 'auto_video_quality'
    | 'show_preview'
    | 'private_test_stream'
    | 'start_and_end';
  shortLabel: string;
  title: string;
  simpleExplanation: string;
  tooltipHint: string;
}

export const FIRST_TIME_STEPS: readonly FirstTimeStepMeta[] = [
  {
    step: 1,
    id: 'welcome',
    shortLabel: 'Welcome',
    title: 'Welcome to TGK STUDIO',
    simpleExplanation:
      'Get your first live stream ready in under a minute. We handle the technical video and audio settings automatically.',
    tooltipHint:
      'You can skip this guided tour anytime, or flip to Pro Mode in the top bar whenever you want full manual controls.',
  },
  {
    step: 2,
    id: 'camera_live',
    shortLabel: 'Camera Live',
    title: 'What is Camera Live?',
    simpleExplanation:
      'Stream directly from your front or back camera — ideal for talking with viewers, vlogs, podcasts, or studio shows.',
    tooltipHint:
      'You can switch between front and back cameras smoothly at any moment while live.',
  },
  {
    step: 3,
    id: 'screen_live',
    shortLabel: 'Screen Live',
    title: 'What is Screen Live?',
    simpleExplanation:
      'Share mobile games or apps straight from your screen, complete with a movable floating control bar and 1-tap Privacy Screen.',
    tooltipHint:
      'Android asks for your permission before screen capture begins, and Privacy Screen hides sensitive alerts instantly.',
  },
  {
    step: 4,
    id: 'connect_accounts',
    shortLabel: 'Accounts',
    title: 'Connect Your Streaming Accounts',
    simpleExplanation:
      'Pick where you want to go live: YouTube, Facebook Page, or a Custom RTMP channel.',
    tooltipHint:
      'Your sign-in tokens and stream keys stay encrypted on device and are never exposed in logs.',
  },
  {
    step: 5,
    id: 'select_microphone',
    shortLabel: 'Microphone',
    title: 'Select Your Microphone',
    simpleExplanation:
      'Choose the microphone viewers will hear — built-in phone mic, wired headset, USB-C mic, or Bluetooth.',
    tooltipHint:
      'Wired headsets and USB-C microphones deliver the cleanest voice without Bluetooth latency or echo.',
  },
  {
    step: 6,
    id: 'test_microphone',
    shortLabel: 'Mic Test',
    title: 'Test Your Microphone',
    simpleExplanation:
      'Tap Test My Mic and say a quick hello. Watch the live voice meter move so you know viewers will hear you clearly.',
    tooltipHint:
      'We only measure real audio from your browser or phone microphone — never fake signal bars.',
  },
  {
    step: 7,
    id: 'auto_video_quality',
    shortLabel: 'Auto Quality',
    title: 'Choose Automatic Video Quality',
    simpleExplanation:
      'No confusing bitrate math needed — pick one simple automatic preset and TGK STUDIO adjusts resolution and frame rate for your device.',
    tooltipHint:
      'Balanced is the recommended default for most phones. Performance keeps older or warm phones cool and smooth.',
  },
  {
    step: 8,
    id: 'show_preview',
    shortLabel: 'Preview',
    title: 'Check Your Stream Preview',
    simpleExplanation:
      'Take a quick look at your mode, active microphone, chosen quality, and destination before going live.',
    tooltipHint:
      'You are not live yet — this preview is completely private to you.',
  },
  {
    step: 9,
    id: 'private_test_stream',
    shortLabel: 'Test Stream',
    title: 'Try a Private or Unlisted Test Stream',
    simpleExplanation:
      'Where your platform permits, run an Unlisted or Private rehearsal stream first so only you can check audio and video.',
    tooltipHint:
      'YouTube supports Unlisted and Private streams natively. Facebook Pages and Custom RTMP depend on page/server visibility rules.',
  },
  {
    step: 10,
    id: 'start_and_end',
    shortLabel: 'Start & End',
    title: 'How to Start and End a Live Stream',
    simpleExplanation:
      'Tap Start Live when ready. When you are done, tap End Stream once to finish cleanly and save your recording.',
    tooltipHint:
      'Your setup is remembered automatically, so next time you can launch in one tap with Quick Setup.',
  },
];

export interface PlatformTestStreamSupport {
  platform: DestinationPlatform;
  label: string;
  supportsPrivateOrUnlisted: boolean;
  recommendedPrivacy: BroadcastPrivacy;
  explanation: string;
}

export interface RememberedOnboardingPreferences {
  hasCompletedOnboarding: boolean;
  wasSkipped: boolean;
  preferredMode: 'CAMERA' | 'SCREEN_GAME';
  preferredMicLabel: string;
  preferredQualityTier: CompatibilityProfileTier;
  preferredPrivacy: BroadcastPrivacy;
  selectedDestinationIds: string[];
  micTestChecked: boolean;
  updatedAtIso: string | null;
}

export const ONBOARDING_PREFS_STORAGE_KEY = 'tgk_studio_first_time_prefs_v1';

export const DEFAULT_ONBOARDING_PREFS: RememberedOnboardingPreferences = {
  hasCompletedOnboarding: false,
  wasSkipped: false,
  preferredMode: 'CAMERA',
  preferredMicLabel: 'Built-in Phone Microphone',
  preferredQualityTier: 'BALANCED',
  preferredPrivacy: 'UNLISTED',
  selectedDestinationIds: ['yt-main'],
  micTestChecked: false,
  updatedAtIso: null,
};

export interface HelpTopic {
  id: string;
  question: string;
  answer: string;
}

export const BEGINNER_HELP_TOPICS: readonly HelpTopic[] = [
  {
    id: 'camera-vs-screen',
    question: 'Should I choose Camera Live or Screen Live?',
    answer:
      'Pick Camera Live to stream yourself talking, vlogging, or hosting. Pick Screen Live to stream mobile games or apps with a 1-tap Privacy Screen.',
  },
  {
    id: 'private-test',
    question: 'How do I practice without notifying subscribers?',
    answer:
      'Select YouTube and choose Unlisted or Private in Step 9 (or in Stream Setup). Only you — or people with your link — can view an Unlisted test.',
  },
  {
    id: 'start-end',
    question: 'How do I start and cleanly end a live stream?',
    answer:
      'Tap Start Live to begin. When you finish, tap End Stream once — TGK STUDIO closes your stream safely and keeps any local recording in the Media tab.',
  },
  {
    id: 'easy-vs-pro',
    question: 'When should I switch to Pro Mode?',
    answer:
      'Stay in Easy Mode for automatic bitrate, resolution, and ready-made scenes. Flip the Easy | Pro toggle in the top bar anytime for manual bitrate, 16:9 + 9:16 dual streaming, and full audio mixer controls.',
  },
];

export function evaluatePlatformTestStreamSupport(
  platform: DestinationPlatform,
): PlatformTestStreamSupport {
  if (platform === 'YOUTUBE') {
    return {
      platform,
      label: 'YouTube',
      supportsPrivateOrUnlisted: true,
      recommendedPrivacy: 'UNLISTED',
      explanation:
        'Supports Unlisted (link-only) and Private test streams natively via YouTube Live API.',
    };
  }
  if (platform === 'FACEBOOK_LIVE') {
    return {
      platform,
      label: 'Facebook Page',
      supportsPrivateOrUnlisted: false,
      recommendedPrivacy: 'PUBLIC',
      explanation:
        'Facebook Pages publish publicly by default; private tests require Page Test Broadcast permission.',
    };
  }
  return {
    platform,
    label: 'Custom RTMP',
    supportsPrivateOrUnlisted: false,
    recommendedPrivacy: 'PUBLIC',
    explanation:
      'RTMP endpoints do not expose a universal privacy flag — control visibility on your RTMP server.',
  };
}

export function mapQualityTierToAutoSettings(tier: CompatibilityProfileTier): {
  resolutionPreset: ResolutionPresetId;
  fps: 30 | 60;
  bitrateKbps: number;
  friendlyLabel: string;
  friendlySummary: string;
} {
  if (tier === 'PERFORMANCE') {
    return {
      resolutionPreset: '720p',
      fps: 30,
      bitrateKbps: 2800,
      friendlyLabel: 'Auto Smooth (Performance)',
      friendlySummary: 'Best for older phones or weak Wi-Fi — keeps streams cool and steady.',
    };
  }
  if (tier === 'HIGH QUALITY') {
    return {
      resolutionPreset: '1080p',
      fps: 60,
      bitrateKbps: 6000,
      friendlyLabel: 'Auto Crisp (High Quality)',
      friendlySummary: 'Sharp 1080p 60 FPS for flagship phones and fast upload speeds.',
    };
  }
  return {
    resolutionPreset: '1080p',
    fps: 30,
    bitrateKbps: 4500,
    friendlyLabel: 'Auto Recommended (Balanced)',
    friendlySummary: 'Recommended default for most phones — sharp picture without overheating.',
  };
}

export function shouldShowFirstTimeOnboarding(
  prefs: RememberedOnboardingPreferences,
  urlSearch = '',
): boolean {
  if (typeof urlSearch === 'string' && /[?&]autostart=1(?:&|$)/.test(urlSearch)) {
    return false;
  }
  return !prefs.hasCompletedOnboarding && !prefs.wasSkipped;
}

export function buildQuickSetupSummary(prefs: RememberedOnboardingPreferences): {
  available: boolean;
  headline: string;
  summaryLine: string;
} {
  const available = prefs.hasCompletedOnboarding || prefs.wasSkipped;
  const modeLabel = prefs.preferredMode === 'SCREEN_GAME' ? 'Screen Live' : 'Camera Live';
  const quality = mapQualityTierToAutoSettings(prefs.preferredQualityTier).friendlyLabel;
  const privacyLabel =
    prefs.preferredPrivacy === 'UNLISTED'
      ? 'Unlisted Test'
      : prefs.preferredPrivacy === 'PRIVATE'
        ? 'Private Test'
        : 'Public Live';
  return {
    available,
    headline: `Quick Setup (${modeLabel})`,
    summaryLine: `${modeLabel} · ${quality} · ${prefs.preferredMicLabel} · ${privacyLabel}`,
  };
}

export function loadRememberedOnboardingPrefs(): RememberedOnboardingPreferences {
  try {
    if (typeof window === 'undefined' || !window.localStorage) return DEFAULT_ONBOARDING_PREFS;
    const raw = window.localStorage.getItem(ONBOARDING_PREFS_STORAGE_KEY);
    if (!raw) return DEFAULT_ONBOARDING_PREFS;
    const parsed = JSON.parse(raw) as Partial<RememberedOnboardingPreferences>;
    return {
      ...DEFAULT_ONBOARDING_PREFS,
      ...parsed,
      selectedDestinationIds:
        Array.isArray(parsed.selectedDestinationIds) && parsed.selectedDestinationIds.length > 0
          ? parsed.selectedDestinationIds
          : DEFAULT_ONBOARDING_PREFS.selectedDestinationIds,
    };
  } catch {
    return DEFAULT_ONBOARDING_PREFS;
  }
}

export function saveRememberedOnboardingPrefs(prefs: RememberedOnboardingPreferences): void {
  try {
    if (typeof window === 'undefined' || !window.localStorage) return;
    window.localStorage.setItem(ONBOARDING_PREFS_STORAGE_KEY, JSON.stringify(prefs));
  } catch {
    // Ignore storage quota errors in restricted iframe sandboxes
  }
}
