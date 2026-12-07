import {
  BroadcastEncoderChoice,
  BroadcastOrientationMode,
  BroadcastPrepDraft,
  BroadcastStreamingMode,
} from './broadcastPrep';
import { StreamDestination, StudioScene } from './studioEngine';

export type StudioExperienceMode = 'EASY' | 'PRO';

export type EasySetupStepNumber = 1 | 2 | 3 | 4 | 5 | 6;

export interface EasySetupStepMeta {
  step: EasySetupStepNumber;
  title: string;
  shortLabel: string;
  helperText: string;
}

/**
 * Streamlined 6-step TGK Live mobile setup flow:
 * 1. Choose Camera or Screen
 * 2. Choose streaming destination
 * 3. Select microphone
 * 4. Select video quality
 * 5. Preview
 * 6. Start Live
 */
export const EASY_SETUP_STEPS: readonly EasySetupStepMeta[] = [
  {
    step: 1,
    title: 'Choose Camera or Screen',
    shortLabel: 'Source',
    helperText: 'Pick whether viewers see your camera or your phone screen.',
  },
  {
    step: 2,
    title: 'Choose Streaming Destination',
    shortLabel: 'Platform',
    helperText: 'Select where you want to go live. You can stream to one or more platforms.',
  },
  {
    step: 3,
    title: 'Select Microphone',
    shortLabel: 'Mic',
    helperText: 'Pick your microphone and make sure your voice moves the level bar.',
  },
  {
    step: 4,
    title: 'Select Video Quality',
    shortLabel: 'Quality',
    helperText: 'Auto picks the smoothest video settings for your connection.',
  },
  {
    step: 5,
    title: 'Preview Your Stream',
    shortLabel: 'Preview',
    helperText: 'Check how your stream looks, pick a ready-made scene, and set your title.',
  },
  {
    step: 6,
    title: 'Ready to Start Live',
    shortLabel: 'Go Live',
    helperText: 'Review your quick summary and tap Start Live whenever you are ready.',
  },
];

export type EasyQualityPresetId = 'AUTO' | 'FULL_HD_1080' | 'HD_720' | 'DATA_SAVER_540';

export interface AutoQualityRecommendation {
  presetId: EasyQualityPresetId;
  resolutionPreset: '1080p' | '720p' | '540p';
  fps: 30 | 60;
  bitrateKbps: number;
  encoder: BroadcastEncoderChoice;
  label: string;
  plainExplanation: string;
}

export interface ReadyMadeSceneOption {
  id: string;
  title: string;
  subtitle: string;
  recommendedMode: 'CAMERA' | 'SCREEN_GAME' | 'ANY';
  preferredOrientation: 'LANDSCAPE_16_9' | 'PORTRAIT_9_16';
  sceneKeyword: string;
}

export const READY_MADE_SCENES: readonly ReadyMadeSceneOption[] = [
  {
    id: 'ready-camera-talk',
    title: 'Clean Camera',
    subtitle: 'Full camera view with crisp live badge',
    recommendedMode: 'CAMERA',
    preferredOrientation: 'LANDSCAPE_16_9',
    sceneKeyword: 'Main Camera',
  },
  {
    id: 'ready-gaming-screen',
    title: 'Screen & Gaming',
    subtitle: 'Full-screen gameplay with clean corner branding',
    recommendedMode: 'SCREEN_GAME',
    preferredOrientation: 'LANDSCAPE_16_9',
    sceneKeyword: 'Gameplay',
  },
  {
    id: 'ready-vertical-short',
    title: 'Vertical Live (9:16)',
    subtitle: 'Tall mobile layout for Shorts & vertical feeds',
    recommendedMode: 'ANY',
    preferredOrientation: 'PORTRAIT_9_16',
    sceneKeyword: 'Portrait',
  },
  {
    id: 'ready-starting-soon',
    title: 'Starting Soon',
    subtitle: 'Hold screen while viewers join your stream',
    recommendedMode: 'ANY',
    preferredOrientation: 'LANDSCAPE_16_9',
    sceneKeyword: 'Starting',
  },
];

/**
 * Pure deterministic automatic recommendation engine for Easy Mode.
 * Computes safe resolution, FPS, bitrate, and hardware encoder without exposing jargon.
 */
export function recommendEasyStreamQuality(params: {
  sourceMode: BroadcastStreamingMode;
  estimatedUploadMbps: number | null;
  maxHardwareEncoders: number;
  selectedPreset?: EasyQualityPresetId;
}): AutoQualityRecommendation {
  const { sourceMode, estimatedUploadMbps, selectedPreset = 'AUTO' } = params;

  if (selectedPreset === 'FULL_HD_1080') {
    const fps: 30 | 60 = sourceMode === 'SCREEN_GAME' ? 60 : 30;
    const bitrateKbps = fps === 60 ? 6000 : 4500;
    return {
      presetId: 'FULL_HD_1080',
      resolutionPreset: '1080p',
      fps,
      bitrateKbps,
      encoder: 'H264_AVC',
      label: `Full HD 1080p · ${fps} FPS`,
      plainExplanation:
        fps === 60
          ? 'Sharp 1080p at 60 FPS for fast gameplay. Best on strong Wi-Fi or 5G.'
          : 'Sharp 1080p clarity for camera talks and studio streams.',
    };
  }

  if (selectedPreset === 'HD_720') {
    const fps: 30 | 60 = sourceMode === 'SCREEN_GAME' ? 60 : 30;
    const bitrateKbps = fps === 60 ? 3500 : 2800;
    return {
      presetId: 'HD_720',
      resolutionPreset: '720p',
      fps,
      bitrateKbps,
      encoder: 'H264_AVC',
      label: `HD 720p · ${fps} FPS`,
      plainExplanation:
        'Balanced HD quality that stays smooth on everyday Wi-Fi and mobile data.',
    };
  }

  if (selectedPreset === 'DATA_SAVER_540') {
    return {
      presetId: 'DATA_SAVER_540',
      resolutionPreset: '540p',
      fps: 30,
      bitrateKbps: 1800,
      encoder: 'H264_AVC',
      label: 'Data Saver 540p · 30 FPS',
      plainExplanation:
        'Uses less data and battery to prevent freezing on weak mobile networks.',
    };
  }

  // AUTO mode: recommend based on measured uplink (or safe default 7 Mbps when browser doesn't report)
  const uplink =
    estimatedUploadMbps !== null && Number.isFinite(estimatedUploadMbps) && estimatedUploadMbps > 0
      ? estimatedUploadMbps
      : 8;

  if (uplink >= 8) {
    const fps: 30 | 60 = sourceMode === 'SCREEN_GAME' ? 60 : 30;
    const bitrateKbps = fps === 60 ? 5500 : 4500;
    return {
      presetId: 'AUTO',
      resolutionPreset: '1080p',
      fps,
      bitrateKbps,
      encoder: 'H264_AVC',
      label: `Auto · 1080p ${fps} FPS`,
      plainExplanation:
        'Automatically selects crisp 1080p with reliable hardware encoding for your connection.',
    };
  }

  if (uplink >= 4) {
    return {
      presetId: 'AUTO',
      resolutionPreset: '720p',
      fps: 30,
      bitrateKbps: 3000,
      encoder: 'H264_AVC',
      label: 'Auto · 720p 30 FPS',
      plainExplanation:
        'Automatically balances clarity and smooth playback for a moderate connection.',
    };
  }

  return {
    presetId: 'AUTO',
    resolutionPreset: '540p',
    fps: 30,
    bitrateKbps: 1800,
    encoder: 'H264_AVC',
    label: 'Auto · 540p 30 FPS',
    plainExplanation:
      'Automatically lowers bandwidth to keep your broadcast live on slower networks.',
  };
}

export interface OneTapSetupResult {
  draft: BroadcastPrepDraft;
  recommendedSceneId: string;
  selectedDestinationIds: string[];
  quality: AutoQualityRecommendation;
}

/**
 * One-Tap Stream Setup for Easy Mode:
 * Immediately configures source, primary destination, mic, Auto video quality,
 * ready-made scene, and jumps straight to Preview (Step 5) ready for Go Live.
 */
export function buildOneTapStreamSetup(params: {
  sourceMode: 'CAMERA' | 'SCREEN_GAME';
  currentDraft: BroadcastPrepDraft;
  destinations: StreamDestination[];
  scenes: StudioScene[];
  estimatedUploadMbps: number | null;
  maxHardwareEncoders: number;
}): OneTapSetupResult {
  const {
    sourceMode,
    currentDraft,
    destinations,
    scenes,
    estimatedUploadMbps,
    maxHardwareEncoders,
  } = params;

  const quality = recommendEasyStreamQuality({
    sourceMode,
    estimatedUploadMbps,
    maxHardwareEncoders,
    selectedPreset: 'AUTO',
  });

  // Pick already-selected destinations, or default to the first destination so the user is never stuck
  const currentlySelected = destinations.filter((d) => d.selected);
  const chosenDestinations =
    currentlySelected.length > 0
      ? [currentlySelected[0]]
      : destinations.length > 0
        ? [destinations[0]]
        : [];

  const orientationMode: BroadcastOrientationMode =
    chosenDestinations[0]?.orientation === 'PORTRAIT_9_16'
      ? 'PORTRAIT_9_16'
      : 'LANDSCAPE_16_9';

  // Pick best matching ready-made scene
  const matchedScene =
    scenes.find((s) =>
      sourceMode === 'SCREEN_GAME'
        ? /game|screen/i.test(s.name)
        : /camera|main/i.test(s.name),
    ) ?? scenes[0];

  const defaultTitle =
    currentDraft.title.trim().length >= 3
      ? currentDraft.title
      : sourceMode === 'SCREEN_GAME'
        ? 'Live Gameplay Stream'
        : 'Live Camera Stream';

  return {
    draft: {
      ...currentDraft,
      step: 5,
      mode: sourceMode,
      orientationMode,
      resolutionPreset: quality.resolutionPreset,
      fps: quality.fps,
      bitrateKbps: quality.bitrateKbps,
      encoder: quality.encoder,
      enableMicrophone: true,
      enableInternalAudio: sourceMode === 'SCREEN_GAME',
      title: defaultTitle,
    },
    recommendedSceneId: matchedScene?.id ?? 'scene-main-cam',
    selectedDestinationIds: chosenDestinations.map((d) => d.id),
    quality,
  };
}

export function validateEasySetupStep(params: {
  step: EasySetupStepNumber;
  draft: BroadcastPrepDraft;
  selectedDestinationsCount: number;
  maxHardwareEncoders: number;
}): { valid: boolean; error: string | null } {
  const { step, draft, selectedDestinationsCount, maxHardwareEncoders } = params;

  switch (step) {
    case 1:
      if (draft.mode === 'EXTERNAL_VIDEO' && !draft.externalVideoDetected) {
        return {
          valid: false,
          error:
            'No external USB capture card was found. Pick Camera or Screen to continue.',
        };
      }
      return { valid: true, error: null };
    case 2:
      if (selectedDestinationsCount <= 0) {
        return {
          valid: false,
          error: 'Pick at least one platform (such as YouTube or Facebook) to stream to.',
        };
      }
      return { valid: true, error: null };
    case 3:
      if (
        !draft.enableMicrophone &&
        !draft.enableInternalAudio &&
        !draft.enableExternalAudio
      ) {
        return {
          valid: false,
          error: 'Turn on your Microphone or Screen Audio so viewers can hear your stream.',
        };
      }
      return { valid: true, error: null };
    case 4:
      if (draft.orientationMode === 'DUAL_INDEPENDENT' && maxHardwareEncoders < 2) {
        return {
          valid: false,
          error:
            'Streaming Portrait and Landscape at the same time needs a device with 2 video encoders. Choose Landscape or Portrait instead.',
        };
      }
      if (draft.bitrateKbps < 1500 || draft.bitrateKbps > 12000) {
        return {
          valid: false,
          error: 'Bitrate must stay between 1,500 and 12,000 kbps.',
        };
      }
      return { valid: true, error: null };
    case 5:
      if (draft.title.trim().length < 3) {
        return {
          valid: false,
          error: 'Add a short stream title (at least 3 characters) before going live.',
        };
      }
      return { valid: true, error: null };
    case 6:
      if (selectedDestinationsCount <= 0) {
        return {
          valid: false,
          error: 'Choose at least one platform in Step 2 before starting live.',
        };
      }
      if (draft.title.trim().length < 3) {
        return {
          valid: false,
          error: 'Enter a stream title in Step 5 before starting live.',
        };
      }
      return { valid: true, error: null };
  }
}

export function describeSourcePlain(mode: BroadcastStreamingMode): string {
  switch (mode) {
    case 'CAMERA':
      return 'Camera';
    case 'SCREEN_GAME':
      return 'Screen & Games';
    case 'VTUBER':
      return 'VTuber Avatar';
    case 'EXTERNAL_VIDEO':
      return 'External Capture';
  }
}

export function describeOrientationPlain(mode: BroadcastOrientationMode): string {
  switch (mode) {
    case 'LANDSCAPE_16_9':
      return 'Wide (16:9)';
    case 'PORTRAIT_9_16':
      return 'Vertical (9:16)';
    case 'DUAL_INDEPENDENT':
      return 'Wide + Vertical (Dual)';
  }
}
