export type PrimaryTabId = 'home' | 'live' | 'studio' | 'media' | 'profile';

export type StudioSubToolId =
  | 'scenes'
  | 'overlays'
  | 'vtuber'
  | 'audio'
  | 'video'
  | 'multistream'
  | 'chat';

export type ProfileSubSectionId = 'overview' | 'compatibility' | 'performance' | 'qa' | 'analytics' | 'settings';

export type BroadcastStreamingMode =
  | 'CAMERA'
  | 'SCREEN_GAME'
  | 'VTUBER'
  | 'EXTERNAL_VIDEO';

export type BroadcastOrientationMode =
  | 'PORTRAIT_9_16'
  | 'LANDSCAPE_16_9'
  | 'DUAL_INDEPENDENT';

export type BroadcastEncoderChoice = 'H264_AVC' | 'H265_HEVC';

export type BroadcastPrivacy = 'PUBLIC' | 'UNLISTED' | 'PRIVATE';

export type BroadcastCategory =
  | 'Gaming'
  | 'Science & Technology'
  | 'Music'
  | 'Education'
  | 'Entertainment'
  | 'People & Blogs';

export interface BroadcastPrepStepMeta {
  step: 1 | 2 | 3 | 4 | 5 | 6 | 7;
  title: string;
  shortLabel: string;
}

export const BROADCAST_PREP_STEPS: readonly BroadcastPrepStepMeta[] = [
  { step: 1, title: 'Select Streaming Mode', shortLabel: 'Mode' },
  { step: 2, title: 'Select Destinations', shortLabel: 'Targets' },
  { step: 3, title: 'Configure Orientation', shortLabel: 'Layout' },
  { step: 4, title: 'Configure Video', shortLabel: 'Video' },
  { step: 5, title: 'Configure Audio', shortLabel: 'Audio' },
  { step: 6, title: 'Stream Title & Metadata', shortLabel: 'Metadata' },
  { step: 7, title: 'Preview & Confirmation', shortLabel: 'Confirm' },
];

export interface RecentStreamSession {
  id: string;
  title: string;
  mode: BroadcastStreamingMode;
  destinationsSummary: string;
  resolutionSummary: string;
  createdAtLabel: string;
  statusLabel: string;
}

export interface BroadcastPrepDraft {
  step: 1 | 2 | 3 | 4 | 5 | 6 | 7;
  mode: BroadcastStreamingMode;
  externalVideoDetected: boolean;
  vtuberAvatar: string;
  orientationMode: BroadcastOrientationMode;
  resolutionPreset: '1080p' | '720p' | '540p';
  fps: 30 | 60;
  bitrateKbps: number;
  encoder: BroadcastEncoderChoice;
  enableMicrophone: boolean;
  enableInternalAudio: boolean;
  enableExternalAudio: boolean;
  audioMixingEnabled: boolean;
  title: string;
  description: string;
  thumbnailPreset: 'AUTO_LIVE_FRAME' | 'DARK_STUDIO_CARD' | 'CUSTOM_UPLOAD';
  thumbnailDataUrl: string | null;
  category: BroadcastCategory;
  privacy: BroadcastPrivacy;
}

export const INITIAL_BROADCAST_PREP_DRAFT: BroadcastPrepDraft = {
  step: 1,
  mode: 'CAMERA',
  externalVideoDetected: false,
  vtuberAvatar: 'TGK Cyber Avatar Rig',
  orientationMode: 'LANDSCAPE_16_9',
  resolutionPreset: '1080p',
  fps: 60,
  bitrateKbps: 6000,
  encoder: 'H264_AVC',
  enableMicrophone: true,
  enableInternalAudio: false,
  enableExternalAudio: false,
  audioMixingEnabled: true,
  title: 'TGK Live Studio Broadcast',
  description: 'Multi-platform live production powered by TGK STUDIO.',
  thumbnailPreset: 'AUTO_LIVE_FRAME',
  thumbnailDataUrl: null,
  category: 'Gaming',
  privacy: 'PUBLIC',
};

export interface PrepValidationResult {
  valid: boolean;
  error: string | null;
}

export function createDraftForShortcutMode(
  current: BroadcastPrepDraft,
  mode: BroadcastStreamingMode,
): BroadcastPrepDraft {
  return {
    ...current,
    step: 1,
    mode,
    orientationMode: mode === 'VTUBER' ? 'PORTRAIT_9_16' : 'LANDSCAPE_16_9',
    enableInternalAudio: mode === 'SCREEN_GAME' ? true : current.enableInternalAudio,
  };
}

export function validateBroadcastPrepStep(params: {
  draft: BroadcastPrepDraft;
  selectedDestinationsCount: number;
  maxHardwareEncoders: number;
}): PrepValidationResult {
  const { draft, selectedDestinationsCount, maxHardwareEncoders } = params;
  switch (draft.step) {
    case 1:
      if (draft.mode === 'EXTERNAL_VIDEO' && !draft.externalVideoDetected) {
        return {
          valid: false,
          error:
            'No USB-C UVC or HDMI capture card detected. Connect a supported external capture device or select Camera, Screen/Game, or VTuber.',
        };
      }
      return { valid: true, error: null };
    case 2:
      if (selectedDestinationsCount <= 0) {
        return {
          valid: false,
          error: 'Select at least one YouTube, Facebook Page, or Custom RTMP destination.',
        };
      }
      return { valid: true, error: null };
    case 3:
      if (draft.orientationMode === 'DUAL_INDEPENDENT' && maxHardwareEncoders < 2) {
        return {
          valid: false,
          error: `Independent dual 16:9 + 9:16 outputs require at least 2 hardware encoders (device quota: ${maxHardwareEncoders}).`,
        };
      }
      return { valid: true, error: null };
    case 4:
      if (draft.bitrateKbps < 1500 || draft.bitrateKbps > 12000) {
        return { valid: false, error: 'Bitrate must be between 1500 and 12000 kbps.' };
      }
      return { valid: true, error: null };
    case 5:
      if (
        !draft.enableMicrophone &&
        !draft.enableInternalAudio &&
        !draft.enableExternalAudio
      ) {
        return {
          valid: false,
          error: 'Enable at least one audio input (Microphone, Internal Device, or External Audio).',
        };
      }
      return { valid: true, error: null };
    case 6:
      if (draft.title.trim().length < 3) {
        return {
          valid: false,
          error: 'Enter a stream title with at least 3 characters.',
        };
      }
      return { valid: true, error: null };
    case 7:
      if (selectedDestinationsCount <= 0 || draft.title.trim().length < 3) {
        return {
          valid: false,
          error: 'Complete destinations and stream title before confirming broadcast setup.',
        };
      }
      return { valid: true, error: null };
  }
}

export function getRequiredEncodersForOrientation(mode: BroadcastOrientationMode): number {
  return mode === 'DUAL_INDEPENDENT' ? 2 : 1;
}
