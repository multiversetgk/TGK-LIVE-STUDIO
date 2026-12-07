/**
 * TGK STUDIO — Broadcast Permissions & Readiness Engine
 * Covers every runtime and system permission required for mobile live
 * streaming (Camera, Mic, Screen/MediaProjection, Floating Overlay, Media,
 * Notifications/Foreground Service, Bluetooth Audio, Battery Optimization).
 */

export type StudioPermissionId =
  | 'camera'
  | 'microphone'
  | 'screen_capture'
  | 'floating_overlay'
  | 'media_storage'
  | 'notifications_foreground'
  | 'bluetooth_audio'
  | 'battery_unrestricted';

export type PermissionRuntimeState =
  | 'GRANTED'
  | 'PROMPT'
  | 'DENIED'
  | 'ANDROID_NATIVE_ONLY'
  | 'UNAVAILABLE';

export interface StudioPermissionSpec {
  id: StudioPermissionId;
  title: string;
  shortLabel: string;
  category: 'ESSENTIAL' | 'SCREEN_GAME' | 'BACKGROUND_PRO';
  purpose: string;
  studioFeatureScope: string;
  androidPermissions: string[];
  webSupported: boolean;
  requiredForCameraLive: boolean;
  requiredForScreenLive: boolean;
}

export const STUDIO_PERMISSION_SPECS: ReadonlyArray<StudioPermissionSpec> = [
  {
    id: 'camera',
    title: 'Camera Access',
    shortLabel: 'Camera',
    category: 'ESSENTIAL',
    purpose: 'Front/back live camera capture, studio filters, and VTuber face/PIP framing.',
    studioFeatureScope: 'TGK Camera Live & Dual-Camera PIP',
    androidPermissions: [
      'android.permission.CAMERA',
      'android.permission.FOREGROUND_SERVICE_CAMERA',
    ],
    webSupported: true,
    requiredForCameraLive: true,
    requiredForScreenLive: false,
  },
  {
    id: 'microphone',
    title: 'Microphone & Audio Input',
    shortLabel: 'Microphone',
    category: 'ESSENTIAL',
    purpose: 'Live voice capture, noise suppression, dBFS metering, and multi-bus audio mixer.',
    studioFeatureScope: 'TGK Voice Mixer, Noise Gate & Mic Test',
    androidPermissions: [
      'android.permission.RECORD_AUDIO',
      'android.permission.MODIFY_AUDIO_SETTINGS',
      'android.permission.FOREGROUND_SERVICE_MICROPHONE',
    ],
    webSupported: true,
    requiredForCameraLive: true,
    requiredForScreenLive: true,
  },
  {
    id: 'screen_capture',
    title: 'Screen Broadcast (MediaProjection)',
    shortLabel: 'Screen Cast',
    category: 'SCREEN_GAME',
    purpose: 'Captures mobile gameplay, apps, and internal device audio during Screen Live.',
    studioFeatureScope: 'TGK Screencast & Internal Game Audio (Android 10+)',
    androidPermissions: ['android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION'],
    webSupported: true,
    requiredForCameraLive: false,
    requiredForScreenLive: true,
  },
  {
    id: 'floating_overlay',
    title: 'Draw Over Other Apps (Floating Widget)',
    shortLabel: 'Floating HUD',
    category: 'SCREEN_GAME',
    purpose: 'Shows floating live control bubble, quick mic mute, and live viewer chat over games.',
    studioFeatureScope: 'TGK Floating Control Bar & Live Chat Bubble',
    androidPermissions: ['android.permission.SYSTEM_ALERT_WINDOW'],
    webSupported: false,
    requiredForCameraLive: false,
    requiredForScreenLive: true,
  },
  {
    id: 'media_storage',
    title: 'Photos, Videos & Audio Media',
    shortLabel: 'Media & Files',
    category: 'ESSENTIAL',
    purpose: 'Loads PNG/GIF overlays, VTuber avatars, BGM tracks, and saves local MP4 recordings.',
    studioFeatureScope: 'TGK My Studio Overlays, Music & Local Recording Save',
    androidPermissions: [
      'android.permission.READ_MEDIA_IMAGES',
      'android.permission.READ_MEDIA_VIDEO',
      'android.permission.READ_MEDIA_AUDIO',
      'android.permission.READ_MEDIA_VISUAL_USER_SELECTED',
    ],
    webSupported: true,
    requiredForCameraLive: false,
    requiredForScreenLive: false,
  },
  {
    id: 'notifications_foreground',
    title: 'Notifications & Live Foreground Service',
    shortLabel: 'Notifications',
    category: 'BACKGROUND_PRO',
    purpose: 'Displays ongoing live/recording controls and prevents Android from closing your stream.',
    studioFeatureScope: 'TGK Ongoing Live Status Bar Notification (Android 13+/14+)',
    androidPermissions: [
      'android.permission.POST_NOTIFICATIONS',
      'android.permission.FOREGROUND_SERVICE',
      'android.permission.FOREGROUND_SERVICE_DATA_SYNC',
    ],
    webSupported: true,
    requiredForCameraLive: true,
    requiredForScreenLive: true,
  },
  {
    id: 'bluetooth_audio',
    title: 'Bluetooth & External Audio Devices',
    shortLabel: 'Bluetooth Mic',
    category: 'BACKGROUND_PRO',
    purpose: 'Detects wireless headsets, USB-C mics, and routes monitoring safely without echo.',
    studioFeatureScope: 'TGK External Mic & Headset Auto-Routing',
    androidPermissions: ['android.permission.BLUETOOTH_CONNECT'],
    webSupported: false,
    requiredForCameraLive: false,
    requiredForScreenLive: false,
  },
  {
    id: 'battery_unrestricted',
    title: 'Unrestricted Background Battery',
    shortLabel: 'Battery Guard',
    category: 'BACKGROUND_PRO',
    purpose: 'Prevents Android Doze mode from throttling encoder bitrate during long streams.',
    studioFeatureScope: 'TGK Long-Duration Broadcast Stability Mode',
    androidPermissions: [
      'android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS',
      'android.permission.WAKE_LOCK',
    ],
    webSupported: false,
    requiredForCameraLive: false,
    requiredForScreenLive: false,
  },
];

export type StudioPermissionStateMap = Record<StudioPermissionId, PermissionRuntimeState>;

export function buildInitialStudioPermissionStates(): StudioPermissionStateMap {
  return {
    camera: 'PROMPT',
    microphone: 'PROMPT',
    screen_capture: 'PROMPT',
    floating_overlay: 'ANDROID_NATIVE_ONLY',
    media_storage: 'GRANTED',
    notifications_foreground: 'PROMPT',
    bluetooth_audio: 'ANDROID_NATIVE_ONLY',
    battery_unrestricted: 'ANDROID_NATIVE_ONLY',
  };
}

export interface StudioReadinessSummary {
  grantedCount: number;
  webActionableTotal: number;
  androidNativeCount: number;
  cameraLiveReady: boolean;
  screenLiveReady: boolean;
  missingForCamera: string[];
  missingForScreen: string[];
}

export function evaluateStudioPermissionReadiness(
  states: StudioPermissionStateMap,
): StudioReadinessSummary {
  let grantedCount = 0;
  let webActionableTotal = 0;
  let androidNativeCount = 0;
  const missingForCamera: string[] = [];
  const missingForScreen: string[] = [];

  for (const spec of STUDIO_PERMISSION_SPECS) {
    const st = states[spec.id];
    if (spec.webSupported) {
      webActionableTotal += 1;
      if (st === 'GRANTED') grantedCount += 1;
    } else {
      androidNativeCount += 1;
    }

    if (spec.requiredForCameraLive && spec.webSupported && st !== 'GRANTED') {
      if (spec.id !== 'notifications_foreground') {
        missingForCamera.push(spec.shortLabel);
      }
    }
    if (spec.requiredForScreenLive && spec.webSupported && st !== 'GRANTED') {
      if (spec.id !== 'notifications_foreground') {
        missingForScreen.push(spec.shortLabel);
      }
    }
  }

  return {
    grantedCount,
    webActionableTotal,
    androidNativeCount,
    cameraLiveReady: missingForCamera.length === 0,
    screenLiveReady: missingForScreen.length === 0,
    missingForCamera,
    missingForScreen,
  };
}

export async function probeBrowserStudioPermissions(
  current: StudioPermissionStateMap,
): Promise<StudioPermissionStateMap> {
  const next: StudioPermissionStateMap = { ...current };
  if (typeof navigator === 'undefined') return next;

  const hasMediaDevices = Boolean(navigator.mediaDevices?.getUserMedia);
  const hasDisplayMedia = Boolean(navigator.mediaDevices?.getDisplayMedia);

  if (!hasMediaDevices) {
    next.camera = 'UNAVAILABLE';
    next.microphone = 'UNAVAILABLE';
  }
  if (!hasDisplayMedia) {
    next.screen_capture = 'UNAVAILABLE';
  }

  if (navigator.permissions?.query) {
    const mapState = (s: PermissionState): PermissionRuntimeState =>
      s === 'granted' ? 'GRANTED' : s === 'denied' ? 'DENIED' : 'PROMPT';

    try {
      const cam = await navigator.permissions.query({ name: 'camera' as PermissionName });
      next.camera = mapState(cam.state);
    } catch {
      /* browser does not expose camera query */
    }
    try {
      const mic = await navigator.permissions.query({ name: 'microphone' as PermissionName });
      next.microphone = mapState(mic.state);
    } catch {
      /* browser does not expose microphone query */
    }
  }

  if (typeof Notification !== 'undefined') {
    next.notifications_foreground =
      Notification.permission === 'granted'
        ? 'GRANTED'
        : Notification.permission === 'denied'
          ? 'DENIED'
          : 'PROMPT';
  } else {
    next.notifications_foreground = 'UNAVAILABLE';
  }

  return next;
}
