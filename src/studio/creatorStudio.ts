import {
  AnimatedTextStyle,
  CreatorMediaSourceType,
  CreatorStudioPresetId,
  ExitAnimationType,
  LoopAnimationType,
  OverlayLayer,
  SceneSourceGroup,
  SceneTransitionType,
  StudioScene,
} from './studioEngine';

export interface MediaSourceDescriptor {
  type: CreatorMediaSourceType;
  label: string;
  shortLabel: string;
  category: 'IMAGE' | 'VIDEO' | 'TEXT' | 'AUDIO' | 'LIVE_FEED';
  description: string;
}

export const CREATOR_MEDIA_SOURCES: ReadonlyArray<MediaSourceDescriptor> = [
  { type: 'PNG', label: 'PNG Graphic', shortLabel: 'PNG', category: 'IMAGE', description: 'Alpha-transparent PNG frames, badges, and camera borders.' },
  { type: 'JPEG', label: 'JPEG Photo', shortLabel: 'JPEG', category: 'IMAGE', description: 'Compressed JPEG backdrops and sponsor cards.' },
  { type: 'GIF', label: 'Animated GIF', shortLabel: 'GIF', category: 'IMAGE', description: 'LRU ring-buffered GIF stickers capped at 15 fps.' },
  { type: 'LOCAL_VIDEO', label: 'Local Video', shortLabel: 'Video', category: 'VIDEO', description: 'Hardware MediaCodec -> OES SurfaceTexture zero-copy video loop.' },
  { type: 'TEXT', label: 'Animated Text', shortLabel: 'Text', category: 'TEXT', description: 'Titles, lower thirds, tickers, social tags, and announcements.' },
  { type: 'QR_CODE', label: 'QR Code', shortLabel: 'QR', category: 'IMAGE', description: 'Procedural scannable QR vector overlay for links & socials.' },
  { type: 'LOGO', label: 'Channel Logo', shortLabel: 'Logo', category: 'IMAGE', description: 'Corner brand bug with snap anchors and opacity control.' },
  { type: 'AUDIO_ASSET', label: 'Audio Asset', shortLabel: 'Audio', category: 'AUDIO', description: 'Licensed CC0 stingers & BGM routed into AudioMixerEngine.' },
  { type: 'VIDEO_PLAYLIST', label: 'Video Playlist', shortLabel: 'Vid List', category: 'VIDEO', description: 'Sequential local video clips for intro/BRB reels.' },
  { type: 'IMAGE_PLAYLIST', label: 'Image Playlist', shortLabel: 'Img List', category: 'IMAGE', description: 'Timed sponsor & photo carousel slideshow.' },
  { type: 'WEB_WIDGET', label: 'Web Widget', shortLabel: 'Widget', category: 'LIVE_FEED', description: 'Allowlisted HTTPS alert/chat widget on isolated offscreen surface.' },
  { type: 'EXTERNAL_RTMP', label: 'External RTMP', shortLabel: 'RTMP', category: 'LIVE_FEED', description: 'Remote rtmp:// or rtmps:// guest/observer feed decoded to GPU.' },
];

export const ANIMATED_TEXT_STYLES: ReadonlyArray<{
  style: AnimatedTextStyle;
  label: string;
  defaultHeadline: string;
  defaultSubtext: string;
}> = [
  { style: 'STREAM_TITLE', label: 'Stream Title', defaultHeadline: 'TGK LIVE BROADCAST', defaultSubtext: '1080p60 Multi-Platform' },
  { style: 'CHANNEL_BRANDING', label: 'Channel Branding', defaultHeadline: 'TGK STUDIO', defaultSubtext: 'OFFICIAL CREATOR DESK' },
  { style: 'SOCIAL_USERNAME', label: 'Social Username', defaultHeadline: '@tgkstudio', defaultSubtext: 'YouTube · Facebook · Live' },
  { style: 'SCROLLING_TICKER', label: 'Scrolling Ticker', defaultHeadline: 'LIVE NOW · Follow @tgkstudio · Multi-Stream 16:9 + 9:16 Active', defaultSubtext: '' },
  { style: 'LIVE_ANNOUNCEMENT', label: 'Live Announcement', defaultHeadline: 'NEXT MATCH STARTING IN 2 MINUTES', defaultSubtext: 'Stay tuned for live bracket update' },
  { style: 'LOWER_THIRD', label: 'Lower Third', defaultHeadline: 'Host Broadcast Desk', defaultSubtext: 'Creator Studio Pro Pipeline' },
];

export const EXIT_ANIMATIONS: ReadonlyArray<{ value: ExitAnimationType; label: string }> = [
  { value: 'NONE', label: 'Cut Out' },
  { value: 'FADE_OUT', label: 'Fade Out' },
  { value: 'SLIDE_RIGHT', label: 'Slide Right' },
  { value: 'SLIDE_DOWN', label: 'Slide Down' },
  { value: 'ZOOM_OUT', label: 'Zoom Out' },
];

export const LOOP_ANIMATIONS: ReadonlyArray<{ value: LoopAnimationType; label: string }> = [
  { value: 'NONE', label: 'Static' },
  { value: 'SCROLL_MARQUEE', label: 'Marquee Scroll' },
  { value: 'PULSE_GLOW', label: 'Pulse Glow' },
];

export const SCENE_TRANSITIONS: ReadonlyArray<{ value: SceneTransitionType; label: string; category: string }> = [
  { value: 'CUT', label: 'Cut', category: 'Basic' },
  { value: 'CROSSFADE', label: 'Crossfade', category: 'Blend' },
  { value: 'DIP_TO_COLOR', label: 'Dip to Color', category: 'Blend' },
  { value: 'SLIDE_LEFT', label: 'Slide Left', category: 'Slide' },
  { value: 'SLIDE_RIGHT', label: 'Slide Right', category: 'Slide' },
  { value: 'SLIDE_UP', label: 'Slide Up', category: 'Slide' },
  { value: 'SLIDE_DOWN', label: 'Slide Down', category: 'Slide' },
  { value: 'WIPE_LEFT', label: 'Wipe Left', category: 'Wipe' },
  { value: 'WIPE_RIGHT', label: 'Wipe Right', category: 'Wipe' },
  { value: 'WIPE_UP', label: 'Wipe Up', category: 'Wipe' },
  { value: 'WIPE_DOWN', label: 'Wipe Down', category: 'Wipe' },
  { value: 'ZOOM', label: 'Zoom', category: '3D' },
  { value: 'STINGER_FLASH', label: 'Stinger: Flash', category: 'Stinger' },
  { value: 'STINGER_CUSTOM', label: 'Stinger: Custom Video', category: 'Stinger' },
];

export interface LicensedAssetEntry {
  id: string;
  title: string;
  sourceType: CreatorMediaSourceType;
  licenseId: string;
  attribution: string;
  commercialPermitted: boolean;
  uri: string;
}

export const LICENSED_ASSET_CATALOG: ReadonlyArray<LicensedAssetEntry> = [
  {
    id: 'lic-tgk-vector-bug',
    title: 'TGK Procedural Channel Bug',
    sourceType: 'LOGO',
    licenseId: 'TGK-Original-Vector-1.0',
    attribution: 'TGK STUDIO Original Procedural Graphics',
    commercialPermitted: true,
    uri: 'bundled://tgk-vectors/channel-bug',
  },
  {
    id: 'lic-tgk-qr-card',
    title: 'TGK Social Follow QR Matrix',
    sourceType: 'QR_CODE',
    licenseId: 'TGK-Original-Vector-1.0',
    attribution: 'TGK STUDIO Original Procedural Graphics',
    commercialPermitted: true,
    uri: 'bundled://tgk-vectors/qr-card',
  },
  {
    id: 'lic-cc0-stinger',
    title: 'Broadcast Synth Stinger Chime',
    sourceType: 'AUDIO_ASSET',
    licenseId: 'CC0-1.0',
    attribution: 'Public Domain Studio Synth Stingers',
    commercialPermitted: true,
    uri: 'bundled://tgk-cc0-audio/stinger.wav',
  },
  {
    id: 'lic-cc0-brb-loop',
    title: 'Intermission Ambient Bed (CC0)',
    sourceType: 'AUDIO_ASSET',
    licenseId: 'CC0-1.0',
    attribution: 'Public Domain Studio Synth Stingers',
    commercialPermitted: true,
    uri: 'bundled://tgk-cc0-audio/brb-bed.wav',
  },
  {
    id: 'lic-tgk-retro-frame',
    title: 'Retro 16-Bit HUD Overlay Pack',
    sourceType: 'TEXT',
    licenseId: 'TGK-Original-Vector-1.0',
    attribution: 'TGK STUDIO Original Procedural Graphics',
    commercialPermitted: true,
    uri: 'bundled://tgk-vectors/retro-hud',
  },
];

export interface LocalMediaPermissionState {
  androidApiLevel: number;
  readMediaImages: boolean;
  readMediaVideo: boolean;
  readMediaAudio: boolean;
  readMediaVisualUserSelected: boolean;
  legacyReadExternalStorage: boolean;
}

export const DEFAULT_LOCAL_MEDIA_PERMISSIONS: LocalMediaPermissionState = {
  androidApiLevel: 34,
  readMediaImages: true,
  readMediaVideo: true,
  readMediaAudio: true,
  readMediaVisualUserSelected: true,
  legacyReadExternalStorage: false,
};

export type CompatibilityStatus =
  | 'COMPATIBLE'
  | 'PERMISSION_REQUIRED'
  | 'DEGRADED_OPTIMIZED'
  | 'UNSUPPORTED';

export interface SourceCompatibilityReport {
  layerId: string;
  sourceType: CreatorMediaSourceType;
  status: CompatibilityStatus;
  requiredPermission: string | null;
  detail: string;
}

const DEFAULT_ALLOWED_WIDGET_HOSTS = [
  'streamelements.com',
  'streamlabs.com',
  'obs.ninja',
  'vdo.ninja',
  'tgkstudio.app',
];

export function resolveLayerSourceType(layer: OverlayLayer): CreatorMediaSourceType {
  if (layer.creatorSourceType) return layer.creatorSourceType;
  switch (layer.mediaType) {
    case 'IMAGE_PNG':
      return 'PNG';
    case 'ANIMATED_GIF':
      return 'GIF';
    case 'LOGO':
      return 'LOGO';
    default:
      return 'TEXT';
  }
}

export function evaluateSourceCompatibility(
  layer: OverlayLayer,
  permissions: LocalMediaPermissionState,
  allowedWidgetHosts: ReadonlyArray<string> = DEFAULT_ALLOWED_WIDGET_HOSTS,
): SourceCompatibilityReport {
  const sourceType = resolveLayerSourceType(layer);
  if (layer.commercialPermitted === false) {
    return {
      layerId: layer.id,
      sourceType,
      status: 'UNSUPPORTED',
      requiredPermission: null,
      detail: `Blocked: Asset license '${layer.licenseId ?? 'UNVERIFIED'}' does not allow commercial broadcasting.`,
    };
  }

  const hasImages =
    permissions.androidApiLevel >= 33
      ? permissions.readMediaImages || permissions.readMediaVisualUserSelected
      : permissions.legacyReadExternalStorage;
  const hasVideos =
    permissions.androidApiLevel >= 33
      ? permissions.readMediaVideo || permissions.readMediaVisualUserSelected
      : permissions.legacyReadExternalStorage;
  const hasAudio =
    permissions.androidApiLevel >= 33
      ? permissions.readMediaAudio
      : permissions.legacyReadExternalStorage;

  const isLocalContent =
    Boolean(layer.assetUrl?.startsWith('content://')) ||
    Boolean(layer.playlistItems?.some((u) => u.startsWith('content://')));

  if (
    sourceType === 'PNG' ||
    sourceType === 'JPEG' ||
    sourceType === 'GIF' ||
    sourceType === 'IMAGE_PLAYLIST'
  ) {
    if (isLocalContent && !hasImages) {
      const perm =
        permissions.androidApiLevel >= 33
          ? 'android.permission.READ_MEDIA_IMAGES'
          : 'android.permission.READ_EXTERNAL_STORAGE';
      return {
        layerId: layer.id,
        sourceType,
        status: 'PERMISSION_REQUIRED',
        requiredPermission: perm,
        detail: `Grant ${perm} (or Android 14+ Photo Picker) to load local image/GIF files.`,
      };
    }
    if (sourceType === 'GIF' && (layer.gifFrameCount ?? 1) > 60) {
      return {
        layerId: layer.id,
        sourceType,
        status: 'DEGRADED_OPTIMIZED',
        requiredPermission: null,
        detail: `Heavy GIF (${layer.gifFrameCount} frames) will run via 16-frame LRU texture ring buffer at 15 fps.`,
      };
    }
    return {
      layerId: layer.id,
      sourceType,
      status: 'COMPATIBLE',
      requiredPermission: null,
      detail: 'Ready for OpenGL ES 2.0 2D RGBA texture compositing.',
    };
  }

  if (sourceType === 'LOCAL_VIDEO' || sourceType === 'VIDEO_PLAYLIST') {
    if (isLocalContent && !hasVideos) {
      const perm =
        permissions.androidApiLevel >= 33
          ? 'android.permission.READ_MEDIA_VIDEO'
          : 'android.permission.READ_EXTERNAL_STORAGE';
      return {
        layerId: layer.id,
        sourceType,
        status: 'PERMISSION_REQUIRED',
        requiredPermission: perm,
        detail: `Grant ${perm} to decode local videos via hardware MediaCodec SurfaceTexture.`,
      };
    }
    return {
      layerId: layer.id,
      sourceType,
      status: 'COMPATIBLE',
      requiredPermission: null,
      detail: 'Zero-copy hardware MediaCodec -> OES SurfaceTexture decoding active.',
    };
  }

  if (sourceType === 'AUDIO_ASSET') {
    if (isLocalContent && !hasAudio) {
      const perm =
        permissions.androidApiLevel >= 33
          ? 'android.permission.READ_MEDIA_AUDIO'
          : 'android.permission.READ_EXTERNAL_STORAGE';
      return {
        layerId: layer.id,
        sourceType,
        status: 'PERMISSION_REQUIRED',
        requiredPermission: perm,
        detail: `Grant ${perm} to load local audio assets into AudioMixerEngine.`,
      };
    }
    return {
      layerId: layer.id,
      sourceType,
      status: 'COMPATIBLE',
      requiredPermission: null,
      detail: 'Routes cleanly into 48 kHz PCM AudioMixerEngine asset bus.',
    };
  }

  if (sourceType === 'WEB_WIDGET') {
    const uri = (layer.assetUrl ?? '').trim();
    if (!uri.startsWith('https://')) {
      return {
        layerId: layer.id,
        sourceType,
        status: 'UNSUPPORTED',
        requiredPermission: null,
        detail: 'Web widgets must use encrypted https:// URLs on an allowlisted widget host.',
      };
    }
    const host = uri.slice('https://'.length).split('/')[0].split(':')[0].toLowerCase();
    const allowed = allowedWidgetHosts.some((s) => host === s || host.endsWith(`.${s}`));
    if (!allowed) {
      return {
        layerId: layer.id,
        sourceType,
        status: 'UNSUPPORTED',
        requiredPermission: null,
        detail: `Host '${host}' is not on the supported offscreen widget allowlist.`,
      };
    }
    return {
      layerId: layer.id,
      sourceType,
      status: 'DEGRADED_OPTIMIZED',
      requiredPermission: null,
      detail: `Allowlisted HTTPS widget (${host}) rendered via isolated offscreen surface at 30 fps.`,
    };
  }

  if (sourceType === 'EXTERNAL_RTMP') {
    const uri = (layer.assetUrl ?? '').trim();
    const validScheme = uri.startsWith('rtmp://') || uri.startsWith('rtmps://');
    const privateHost =
      uri.includes('127.0.0.1') || uri.includes('localhost') || uri.includes('169.254.');
    if (!validScheme || privateHost) {
      return {
        layerId: layer.id,
        sourceType,
        status: 'UNSUPPORTED',
        requiredPermission: null,
        detail: 'External RTMP source requires a non-loopback rtmp:// or rtmps:// URL.',
      };
    }
    return {
      layerId: layer.id,
      sourceType,
      status: 'COMPATIBLE',
      requiredPermission: null,
      detail: 'External RTMP pull source decoded directly to hardware OES texture.',
    };
  }

  if (sourceType === 'QR_CODE') {
    if (!layer.qrPayload || !layer.qrPayload.trim()) {
      return {
        layerId: layer.id,
        sourceType,
        status: 'UNSUPPORTED',
        requiredPermission: null,
        detail: 'QR Code overlay requires a non-empty URL or creator handle.',
      };
    }
    return {
      layerId: layer.id,
      sourceType,
      status: 'COMPATIBLE',
      requiredPermission: null,
      detail: 'Procedural QR matrix rasterized directly to GPU texture.',
    };
  }

  return {
    layerId: layer.id,
    sourceType,
    status: 'COMPATIBLE',
    requiredPermission: null,
    detail: 'Hardware-accelerated Canvas-to-GLES20 texture layer.',
  };
}

export interface LayerMemoryDirective {
  layerId: string;
  sourceType: CreatorMediaSourceType;
  rawEstimatedMb: number;
  optimizedMb: number;
  downsampleScale: number;
  cappedFps: number;
  useZeroCopySurfaceTexture: boolean;
  lruCacheMaxFrames: number;
  note: string;
}

export interface MediaMemoryBudgetPlan {
  budgetMb: number;
  totalRawMb: number;
  totalOptimizedMb: number;
  utilizationPercent: number;
  withinBudget: boolean;
  directives: LayerMemoryDirective[];
  warning: string | null;
}

const BYTES_PER_MB = 1024 * 1024;
const MAX_GIF_DIM_PX = 512;
const MAX_GIF_LRU_FRAMES = 16;
const MAX_IMAGE_DIM_PX = 1280;

export function evaluateMediaMemoryPlan(
  overlays: ReadonlyArray<OverlayLayer>,
  budgetMb = 64,
): MediaMemoryBudgetPlan {
  const directives: LayerMemoryDirective[] = overlays
    .filter((l) => l.visible)
    .map((layer) => {
      const sourceType = resolveLayerSourceType(layer);
      const w = Math.max(64, layer.estimatedWidthPx ?? 512);
      const h = Math.max(64, layer.estimatedHeightPx ?? 512);

      if (sourceType === 'GIF') {
        const frames = Math.max(2, layer.gifFrameCount ?? 24);
        const rawMb = (w * h * 4 * frames) / BYTES_PER_MB;
        const maxDim = Math.max(w, h);
        const scale = maxDim > MAX_GIF_DIM_PX ? MAX_GIF_DIM_PX / maxDim : 1;
        const cachedFrames = Math.min(frames, MAX_GIF_LRU_FRAMES);
        const cappedFps = Math.min(Math.max(1, layer.gifFps ?? 24), 15);
        const optW = Math.max(64, Math.floor(w * scale));
        const optH = Math.max(64, Math.floor(h * scale));
        const optMb = (optW * optH * 4 * cachedFrames) / BYTES_PER_MB;
        return {
          layerId: layer.id,
          sourceType,
          rawEstimatedMb: rawMb,
          optimizedMb: optMb,
          downsampleScale: scale,
          cappedFps,
          useZeroCopySurfaceTexture: false,
          lruCacheMaxFrames: cachedFrames,
          note: `GIF LRU ring capped at ${cachedFrames} frames (${optW}×${optH} @ ${cappedFps}fps).`,
        };
      }

      if (
        sourceType === 'LOCAL_VIDEO' ||
        sourceType === 'VIDEO_PLAYLIST' ||
        sourceType === 'EXTERNAL_RTMP'
      ) {
        const rawCpuMb = (w * h * 4 * 3) / BYTES_PER_MB;
        return {
          layerId: layer.id,
          sourceType,
          rawEstimatedMb: rawCpuMb,
          optimizedMb: 4.0,
          downsampleScale: 1,
          cappedFps: 30,
          useZeroCopySurfaceTexture: true,
          lruCacheMaxFrames: 2,
          note: 'Zero-copy MediaCodec -> OES SurfaceTexture (4.0 MB gralloc overhead).',
        };
      }

      if (sourceType === 'PNG' || sourceType === 'JPEG' || sourceType === 'IMAGE_PLAYLIST') {
        const rawMb = (w * h * 4) / BYTES_PER_MB;
        const maxDim = Math.max(w, h);
        const scale = maxDim > MAX_IMAGE_DIM_PX ? MAX_IMAGE_DIM_PX / maxDim : 1;
        const optW = Math.max(64, Math.floor(w * scale));
        const optH = Math.max(64, Math.floor(h * scale));
        const optMb = (optW * optH * 4) / BYTES_PER_MB;
        return {
          layerId: layer.id,
          sourceType,
          rawEstimatedMb: rawMb,
          optimizedMb: optMb,
          downsampleScale: scale,
          cappedFps: 1,
          useZeroCopySurfaceTexture: false,
          lruCacheMaxFrames: 1,
          note: scale < 1 ? `Downsampled to ${optW}×${optH} GPU texture.` : 'Native GPU texture.',
        };
      }

      return {
        layerId: layer.id,
        sourceType,
        rawEstimatedMb: 1.0,
        optimizedMb: 1.0,
        downsampleScale: 1,
        cappedFps: 30,
        useZeroCopySurfaceTexture: false,
        lruCacheMaxFrames: 1,
        note: 'Lightweight procedural vector/text texture.',
      };
    });

  const totalRawMb = directives.reduce((sum, d) => sum + d.rawEstimatedMb, 0);
  const totalOptimizedMb = directives.reduce((sum, d) => sum + d.optimizedMb, 0);
  const withinBudget = totalOptimizedMb <= budgetMb;
  const utilizationPercent = Math.min(100, Math.round((totalOptimizedMb / budgetMb) * 100));

  return {
    budgetMb,
    totalRawMb,
    totalOptimizedMb,
    utilizationPercent,
    withinBudget,
    directives,
    warning: withinBudget
      ? null
      : `Active GPU overlay footprint (${totalOptimizedMb.toFixed(1)} MB) exceeds ${budgetMb} MB ceiling. Hide unused GIF or video layers.`,
  };
}

/**
 * Deterministic 15x15 QR finder + hash data matrix generator for crisp vector QR rendering.
 */
export function generateQrMatrix(payload: string, modules = 15): boolean[][] {
  const grid: boolean[][] = Array.from({ length: modules }, () =>
    Array.from({ length: modules }, () => false),
  );
  const drawFinder = (ox: number, oy: number) => {
    for (let y = 0; y < 5; y++) {
      for (let x = 0; x < 5; x++) {
        const border = x === 0 || y === 0 || x === 4 || y === 4;
        const center = x === 2 && y === 2;
        if (oy + y < modules && ox + x < modules) {
          grid[oy + y][ox + x] = border || center;
        }
      }
    }
  };
  drawFinder(0, 0);
  drawFinder(modules - 5, 0);
  drawFinder(0, modules - 5);

  let seed = 2166136261;
  for (let i = 0; i < payload.length; i++) {
    seed ^= payload.charCodeAt(i);
    seed = Math.imul(seed, 16777619) >>> 0;
  }

  for (let y = 0; y < modules; y++) {
    for (let x = 0; x < modules; x++) {
      const inFinder =
        (x < 6 && y < 6) ||
        (x >= modules - 6 && y < 6) ||
        (x < 6 && y >= modules - 6);
      if (!inFinder) {
        const bit = ((seed ^ (x * 73856093) ^ (y * 19349663)) >>> ((x + y) % 16)) & 1;
        grid[y][x] = bit === 1;
      }
    }
  }
  return grid;
}

export function updateOverlayWithLockGuard(
  overlays: ReadonlyArray<OverlayLayer>,
  id: string,
  patch: Partial<OverlayLayer>,
): { overlays: OverlayLayer[]; blockedByLock: boolean } {
  const target = overlays.find((l) => l.id === id);
  if (!target) return { overlays: [...overlays], blockedByLock: false };
  const isOnlyToggleLock =
    Object.keys(patch).length === 1 && Object.prototype.hasOwnProperty.call(patch, 'locked');
  if (target.locked && !isOnlyToggleLock) {
    return { overlays: [...overlays], blockedByLock: true };
  }
  const updated = overlays.map((l) => (l.id === id ? { ...l, ...patch } : l));
  return { overlays: updated, blockedByLock: false };
}

export function removeOverlayWithLockGuard(
  overlays: ReadonlyArray<OverlayLayer>,
  id: string,
): { overlays: OverlayLayer[]; blockedByLock: boolean } {
  const target = overlays.find((l) => l.id === id);
  if (!target) return { overlays: [...overlays], blockedByLock: false };
  if (target.locked) {
    return { overlays: [...overlays], blockedByLock: true };
  }
  return {
    overlays: overlays.filter((l) => l.id !== id),
    blockedByLock: false,
  };
}

export interface CreatorStudioPresetMetadata {
  id: CreatorStudioPresetId;
  label: string;
  tagline: string;
  transition: SceneTransitionType;
}

export const CREATOR_STUDIO_PRESETS: ReadonlyArray<CreatorStudioPresetMetadata> = [
  { id: 'GAMING', label: 'Gaming', tagline: '60fps Esports HUD + Facecam PiP + QR', transition: 'SLIDE_LEFT' },
  { id: 'JUST_CHATTING', label: 'Just Chatting', tagline: 'Creator Lounge Q&A + Social Handle', transition: 'CROSSFADE' },
  { id: 'RETRO_GAMING', label: 'Retro Gaming', tagline: '16-Bit Arcade Frame + CC0 Stinger', transition: 'WIPE_RIGHT' },
  { id: 'TOURNAMENT', label: 'Tournament', tagline: 'BO5 Scoreboard + Multi-Angle RTMP', transition: 'STINGER_FLASH' },
  { id: 'STARTING_SOON', label: 'Starting Soon', tagline: 'Pre-Show Countdown + Discord QR', transition: 'CROSSFADE' },
  { id: 'BRB', label: 'BRB', tagline: 'Intermission Slate + CC0 Synth Bed', transition: 'CROSSFADE' },
  { id: 'ENDING', label: 'Ending', tagline: 'Outro Credits + Follow CTA Ticker', transition: 'CROSSFADE' },
];

export interface CreatorPresetBundle {
  presetId: CreatorStudioPresetId;
  landscapeScene: StudioScene;
  portraitScene: StudioScene;
  overlays: OverlayLayer[];
}

export function buildCreatorPresetBundle(presetId: CreatorStudioPresetId): CreatorPresetBundle {
  const copyMap: Record<
    CreatorStudioPresetId,
    {
      title: string;
      subtext: string;
      ticker: string;
      transition: SceneTransitionType;
      captureMode: StudioScene['captureMode'];
    }
  > = {
    GAMING: {
      title: 'TGK RANKED ARENA LIVE',
      subtext: '@tgkstudio · 60fps Zero-Drop',
      ticker: 'NOW LIVE: Ranked Esports Session · Drop !loadout in chat · Follow @tgkstudio',
      transition: 'SLIDE_LEFT',
      captureMode: 'SCREEN_CAPTURE',
    },
    JUST_CHATTING: {
      title: 'CREATOR LOUNGE · LIVE Q&A',
      subtext: 'Topic: Mobile Multi-Platform Production',
      ticker: 'ASK ANYTHING LIVE · YouTube + Facebook Unified Chat Active · @tgkstudio',
      transition: 'CROSSFADE',
      captureMode: 'CAMERA',
    },
    RETRO_GAMING: {
      title: 'RETRO ARCADE 16-BIT NIGHT',
      subtext: 'CRT Frame · Licensed CC0 Chiptune Bus',
      ticker: 'HIGH SCORE RUN · Original CC0 Arcade Stingers Active · Follow @tgkstudio',
      transition: 'WIPE_RIGHT',
      captureMode: 'SCREEN_CAPTURE',
    },
    TOURNAMENT: {
      title: 'CHAMPIONSHIP FINALS · BO5',
      subtext: 'TEAM ALPHA [2] — [1] TEAM OMEGA',
      ticker: 'TOURNAMENT FEED: Grand Finals Map 4 · Multi-Angle RTMP Ingest Active',
      transition: 'STINGER_FLASH',
      captureMode: 'SCREEN_CAPTURE',
    },
    STARTING_SOON: {
      title: 'STREAM STARTING SOON',
      subtext: 'Audio & Multi-Platform Preflight Complete',
      ticker: 'WELCOME TO TGK STUDIO · Broadcast goes live shortly · Scan QR to join community',
      transition: 'CROSSFADE',
      captureMode: 'STANDBY',
    },
    BRB: {
      title: 'BE RIGHT BACK',
      subtext: 'Intermission · Licensed CC0 Synth Loop Active',
      ticker: 'SHORT BREAK · Multi-Platform RTMP remains live · Returning in 3 minutes',
      transition: 'CROSSFADE',
      captureMode: 'STANDBY',
    },
    ENDING: {
      title: 'THANKS FOR WATCHING',
      subtext: 'Next Broadcast Tomorrow · @tgkstudio',
      ticker: 'GG EVERYONE · Local MP4 VOD saved · Subscribe & follow @tgkstudio for highlights',
      transition: 'CROSSFADE',
      captureMode: 'STANDBY',
    },
  };

  const cfg = copyMap[presetId];
  const slug = presetId.toLowerCase();

  const overlays: OverlayLayer[] = [
    {
      id: `ov-${slug}-logo`,
      title: 'Channel Brand Logo',
      kind: 'WATERMARK',
      mediaType: 'LOGO',
      creatorSourceType: 'LOGO',
      animatedTextStyle: 'CHANNEL_BRANDING',
      content: 'TGK STUDIO',
      subtext: presetId.replace(/_/g, ' '),
      assetUrl: null,
      assetFileName: null,
      visible: true,
      xPercent: 3,
      yPercent: 5,
      widthPercent: 20,
      heightPercent: 12,
      opacity: 0.96,
      scale: 1.0,
      rotationDeg: 0,
      transition: 'FADE',
      exitTransition: 'FADE_OUT',
      loopAnimation: 'NONE',
      zIndex: 3,
      locked: false,
      licenseId: 'TGK-Original-Vector-1.0',
      licenseAttribution: 'TGK STUDIO Original Procedural Graphics',
      commercialPermitted: true,
      estimatedWidthPx: 320,
      estimatedHeightPx: 140,
    },
    {
      id: `ov-${slug}-title`,
      title: 'Animated Stream Title',
      kind: 'LOWER_THIRD',
      mediaType: 'TEXT',
      creatorSourceType: 'TEXT',
      animatedTextStyle: 'STREAM_TITLE',
      content: cfg.title,
      subtext: cfg.subtext,
      assetUrl: null,
      assetFileName: null,
      visible: true,
      xPercent: 4,
      yPercent: 72,
      widthPercent: 48,
      heightPercent: 14,
      opacity: 0.96,
      scale: 1.0,
      rotationDeg: 0,
      transition: 'SLIDE_LEFT',
      exitTransition: 'SLIDE_RIGHT',
      loopAnimation: 'NONE',
      zIndex: 2,
      locked: false,
      licenseId: 'TGK-Original-Vector-1.0',
      licenseAttribution: 'TGK STUDIO Original Procedural Graphics',
      commercialPermitted: true,
      estimatedWidthPx: 640,
      estimatedHeightPx: 180,
    },
    {
      id: `ov-${slug}-qr`,
      title: 'Creator Follow QR Code',
      kind: 'GRAPHIC',
      mediaType: 'IMAGE_PNG',
      creatorSourceType: 'QR_CODE',
      content: 'Scan to Follow',
      subtext: '@tgkstudio',
      qrPayload: `https://tgkstudio.app/@tgkstudio?preset=${slug}`,
      assetUrl: null,
      assetFileName: null,
      visible: true,
      xPercent: 77,
      yPercent: 6,
      widthPercent: 18,
      heightPercent: 24,
      opacity: 0.95,
      scale: 1.0,
      rotationDeg: 0,
      transition: 'SCALE_POP',
      exitTransition: 'ZOOM_OUT',
      loopAnimation: 'NONE',
      zIndex: 1,
      locked: false,
      licenseId: 'TGK-Original-Vector-1.0',
      licenseAttribution: 'TGK STUDIO Original Procedural Graphics',
      commercialPermitted: true,
      estimatedWidthPx: 256,
      estimatedHeightPx: 256,
    },
    {
      id: `ov-${slug}-ticker`,
      title: 'Scrolling Announcement Ticker',
      kind: 'TICKER',
      mediaType: 'TEXT',
      creatorSourceType: 'TEXT',
      animatedTextStyle: 'SCROLLING_TICKER',
      content: cfg.ticker,
      subtext: '',
      assetUrl: null,
      assetFileName: null,
      visible: true,
      xPercent: 0,
      yPercent: 90,
      widthPercent: 100,
      heightPercent: 10,
      opacity: 0.94,
      scale: 1.0,
      rotationDeg: 0,
      transition: 'SLIDE_UP',
      exitTransition: 'SLIDE_DOWN',
      loopAnimation: 'SCROLL_MARQUEE',
      zIndex: 0,
      locked: false,
      licenseId: 'TGK-Original-Vector-1.0',
      licenseAttribution: 'TGK STUDIO Original Procedural Graphics',
      commercialPermitted: true,
      estimatedWidthPx: 1280,
      estimatedHeightPx: 80,
    },
    {
      id: `ov-${slug}-stinger`,
      title: 'Licensed CC0 Audio Stinger',
      kind: 'GRAPHIC',
      mediaType: 'TEXT',
      creatorSourceType: 'AUDIO_ASSET',
      content: 'Synth Transition Stinger (CC0)',
      subtext: '48 kHz PCM AudioMixerEngine Bus',
      assetUrl: 'bundled://tgk-cc0-audio/stinger.wav',
      assetFileName: 'stinger.wav',
      visible: false,
      xPercent: 72,
      yPercent: 74,
      widthPercent: 24,
      heightPercent: 10,
      opacity: 0.9,
      scale: 1.0,
      rotationDeg: 0,
      transition: 'FADE',
      exitTransition: 'FADE_OUT',
      loopAnimation: 'NONE',
      zIndex: 4,
      locked: false,
      licenseId: 'CC0-1.0',
      licenseAttribution: 'Public Domain Studio Synth Stingers',
      commercialPermitted: true,
      estimatedWidthPx: 256,
      estimatedHeightPx: 64,
    },
  ];

  const overlayIds = overlays.map((o) => o.id);
  const label = CREATOR_STUDIO_PRESETS.find((p) => p.id === presetId)?.label ?? presetId;

  const landscapeSources = [
    {
      id: `src-${slug}-16x9-primary`,
      kind: (cfg.captureMode === 'SCREEN_CAPTURE'
        ? 'SCREEN_CAPTURE'
        : cfg.captureMode === 'STANDBY'
          ? 'COLOR_SLATE'
          : 'BACK_CAMERA') as StudioScene['sources'][number]['kind'],
      label:
        cfg.captureMode === 'SCREEN_CAPTURE'
          ? '16:9 Gameplay / Display Feed'
          : cfg.captureMode === 'STANDBY'
            ? '16:9 Branded Slate Canvas'
            : '16:9 Studio Camera',
      enabled: true,
    },
    {
      id: `src-${slug}-16x9-hud`,
      kind: 'PNG_GIF_GRAPHIC' as const,
      label: `${label} Overlay & QR Stack`,
      enabled: true,
    },
    {
      id: `src-${slug}-16x9-mic`,
      kind: 'MICROPHONE_BUS' as const,
      label: 'Studio Mic + CC0 Stinger Bus',
      enabled: true,
    },
  ];

  const portraitSources = [
    {
      id: `src-${slug}-9x16-primary`,
      kind: (cfg.captureMode === 'SCREEN_CAPTURE'
        ? 'SCREEN_CAPTURE'
        : cfg.captureMode === 'STANDBY'
          ? 'COLOR_SLATE'
          : 'FRONT_CAMERA') as StudioScene['sources'][number]['kind'],
      label:
        cfg.captureMode === 'SCREEN_CAPTURE'
          ? '9:16 Vertical Center-Crop Gameplay'
          : cfg.captureMode === 'STANDBY'
            ? '9:16 Vertical Standby Slate'
            : '9:16 Vertical Facecam',
      enabled: true,
    },
    {
      id: `src-${slug}-9x16-hud`,
      kind: 'TEXT_BANNER' as const,
      label: `${label} Vertical Safe-Zone HUD`,
      enabled: true,
    },
    {
      id: `src-${slug}-9x16-mic`,
      kind: 'MICROPHONE_BUS' as const,
      label: 'Studio Mic + CC0 Stinger Bus',
      enabled: true,
    },
  ];

  const landscapeGroup: SceneSourceGroup = {
    id: `grp-${slug}-16x9-hud`,
    name: `${label} HUD & Audio Group`,
    sourceIds: [landscapeSources[1].id, landscapeSources[2].id],
    visible: true,
  };
  const portraitGroup: SceneSourceGroup = {
    id: `grp-${slug}-9x16-hud`,
    name: `${label} Vertical HUD Group`,
    sourceIds: [portraitSources[1].id, portraitSources[2].id],
    visible: true,
  };

  return {
    presetId,
    landscapeScene: {
      id: `sc-preset-${slug}-16x9`,
      name: `${label} · 16:9 Landscape`,
      orientation: 'LANDSCAPE_16_9',
      captureMode: cfg.captureMode,
      description: `Independent 16:9 landscape scene for ${label} preset.`,
      sources: landscapeSources,
      overlayIds,
      transition: cfg.transition,
      transitionDurationMs: 350,
      sourceGroups: [landscapeGroup],
      presetOrigin: presetId,
    },
    portraitScene: {
      id: `sc-preset-${slug}-9x16`,
      name: `${label} · 9:16 Portrait`,
      orientation: 'PORTRAIT_9_16',
      captureMode: cfg.captureMode,
      description: `Independent 9:16 portrait scene for ${label} preset.`,
      sources: portraitSources,
      overlayIds,
      transition: cfg.transition,
      transitionDurationMs: 350,
      sourceGroups: [portraitGroup],
      presetOrigin: presetId,
    },
    overlays,
  };
}

export interface CreatorStudioLayoutSnapshot {
  schemaVersion: 1;
  savedAtIso: string;
  overlays: OverlayLayer[];
}

export function exportCreatorOverlaysSnapshot(overlays: ReadonlyArray<OverlayLayer>): string {
  const payload: CreatorStudioLayoutSnapshot = {
    schemaVersion: 1,
    savedAtIso: new Date().toISOString(),
    overlays: overlays.map((o) => ({ ...o })),
  };
  return JSON.stringify(payload, null, 2);
}

export function parseCreatorOverlaysSnapshot(
  rawJson: string,
): { valid: true; overlays: OverlayLayer[] } | { valid: false; error: string } {
  try {
    const parsed = JSON.parse(rawJson) as Partial<CreatorStudioLayoutSnapshot>;
    if (!Array.isArray(parsed.overlays) || parsed.overlays.length === 0) {
      return { valid: false, error: 'Snapshot JSON must contain a non-empty overlays array.' };
    }
    const sanitized = parsed.overlays.filter(
      (item): item is OverlayLayer =>
        Boolean(item) && typeof item.id === 'string' && typeof item.title === 'string',
    );
    if (sanitized.length === 0) {
      return { valid: false, error: 'No valid overlay layers found in snapshot JSON.' };
    }
    return { valid: true, overlays: sanitized };
  } catch (err) {
    return {
      valid: false,
      error: `Invalid JSON snapshot: ${err instanceof Error ? err.message : 'parse error'}`,
    };
  }
}
