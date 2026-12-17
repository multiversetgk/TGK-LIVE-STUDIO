export type StudioNavId =
  | 'home'
  | 'live-studio'
  | 'multi-stream'
  | 'audio-studio'
  | 'video-studio'
  | 'scene-editor'
  | 'overlay-editor'
  | 'chat-studio'
  | 'recordings'
  | 'analytics'
  | 'creator-hub'
  | 'settings'
  | 'scene-collections'
  | 'alert-manager'
  | 'stream-setup'
  | 'destinations'
  | 'live-prisma'
  | 'overlays-prisma'
  | 'dual-layout'
  | 'stream-health'
  | 'studio-library'
  | 'stream-ended';

/* ───────────────────── OVERLAY ANCHOR POINT ───────────────────── */

export type OverlayAnchorPoint =
  | 'TOP_LEFT'
  | 'TOP_CENTER'
  | 'TOP_RIGHT'
  | 'MID_LEFT'
  | 'CENTER'
  | 'MID_RIGHT'
  | 'BOTTOM_LEFT'
  | 'BOTTOM_CENTER'
  | 'BOTTOM_RIGHT';

/* ───────────────────── ALERT SYSTEM TYPES ───────────────────── */

export type AlertType =
  | 'FOLLOW'
  | 'SUBSCRIPTION'
  | 'DONATION'
  | 'CHEER'
  | 'RAID'
  | 'HOST'
  | 'CUSTOM';

export type AlertAnimationType = 'FADE' | 'SLIDE' | 'POP' | 'SHAKE';

export interface AlertConfig {
  id: string;
  type: AlertType;
  label: string;
  enabled: boolean;
  imageUrl: string | null;
  imageFileName: string | null;
  soundUrl: string | null;
  soundFileName: string | null;
  animation: AlertAnimationType;
  durationMs: number;
  holdTimeMs: number;
  fontFamily: string;
  fontSize: number;
  fontColor: string;
  position: OverlayAnchorPoint;
  template: string;
  filterMinAmount?: number;
  filterSubTier?: '1' | '2' | '3' | 'prime';
}

export const DEFAULT_ALERT_CONFIGS: ReadonlyArray<AlertConfig> = [
  {
    id: 'alert-follow',
    type: 'FOLLOW',
    label: 'Follow',
    enabled: true,
    imageUrl: 'bundled://tgk-alerts/follow.gif',
    imageFileName: 'follow.gif',
    soundUrl: 'bundled://tgk-cc0-audio/follow-chime.wav',
    soundFileName: 'follow-chime.wav',
    animation: 'POP',
    durationMs: 800,
    holdTimeMs: 3500,
    fontFamily: 'Inter, system-ui, sans-serif',
    fontSize: 28,
    fontColor: '#22D3EE',
    position: 'TOP_CENTER',
    template: '{{name}} just followed!',
    filterMinAmount: undefined,
    filterSubTier: undefined,
  },
  {
    id: 'alert-subscription',
    type: 'SUBSCRIPTION',
    label: 'Subscription',
    enabled: true,
    imageUrl: 'bundled://tgk-alerts/sub.gif',
    imageFileName: 'sub.gif',
    soundUrl: 'bundled://tgk-cc0-audio/sub-pop.wav',
    soundFileName: 'sub-pop.wav',
    animation: 'SLIDE',
    durationMs: 600,
    holdTimeMs: 4000,
    fontFamily: 'Inter, system-ui, sans-serif',
    fontSize: 28,
    fontColor: '#A855F7',
    position: 'TOP_CENTER',
    template: '{{name}} subscribed {{tier}}!',
    filterMinAmount: undefined,
    filterSubTier: undefined,
  },
  {
    id: 'alert-donation',
    type: 'DONATION',
    label: 'Donation',
    enabled: true,
    imageUrl: 'bundled://tgk-alerts/donation.gif',
    imageFileName: 'donation.gif',
    soundUrl: 'bundled://tgk-cc0-audio/donation-ding.wav',
    soundFileName: 'donation-ding.wav',
    animation: 'SHAKE',
    durationMs: 700,
    holdTimeMs: 4500,
    fontFamily: 'Inter, system-ui, sans-serif',
    fontSize: 28,
    fontColor: '#10B981',
    position: 'TOP_CENTER',
    template: '{{name}} donated {{amount}}! {{message}}',
    filterMinAmount: 1,
    filterSubTier: undefined,
  },
  {
    id: 'alert-cheer',
    type: 'CHEER',
    label: 'Cheer / Bits',
    enabled: true,
    imageUrl: 'bundled://tgk-alerts/cheer.gif',
    imageFileName: 'cheer.gif',
    soundUrl: 'bundled://tgk-cc0-audio/cheer-sparkle.wav',
    soundFileName: 'cheer-sparkle.wav',
    animation: 'POP',
    durationMs: 500,
    holdTimeMs: 3500,
    fontFamily: 'Inter, system-ui, sans-serif',
    fontSize: 26,
    fontColor: '#F59E0B',
    position: 'TOP_CENTER',
    template: '{{name}} cheered {{amount}} bits!',
    filterMinAmount: 100,
    filterSubTier: undefined,
  },
  {
    id: 'alert-raid',
    type: 'RAID',
    label: 'Raid',
    enabled: true,
    imageUrl: 'bundled://tgk-alerts/raid.gif',
    imageFileName: 'raid.gif',
    soundUrl: 'bundled://tgk-cc0-audio/raid-horn.wav',
    soundFileName: 'raid-horn.wav',
    animation: 'SLIDE',
    durationMs: 1000,
    holdTimeMs: 5000,
    fontFamily: 'Inter, system-ui, sans-serif',
    fontSize: 32,
    fontColor: '#EC4899',
    position: 'CENTER',
    template: '{{name}} is raiding with {{amount}} viewers!',
    filterMinAmount: 1,
    filterSubTier: undefined,
  },
  {
    id: 'alert-host',
    type: 'HOST',
    label: 'Host',
    enabled: true,
    imageUrl: 'bundled://tgk-alerts/host.gif',
    imageFileName: 'host.gif',
    soundUrl: 'bundled://tgk-cc0-audio/host-tone.wav',
    soundFileName: 'host-tone.wav',
    animation: 'FADE',
    durationMs: 600,
    holdTimeMs: 4000,
    fontFamily: 'Inter, system-ui, sans-serif',
    fontSize: 26,
    fontColor: '#C084FC',
    position: 'TOP_CENTER',
    template: '{{name}} is hosting with {{amount}} viewers!',
    filterMinAmount: 1,
    filterSubTier: undefined,
  },
];

/* ───────────────────── CREATOR STUDIO PRESETS ───────────────────── */

export type DestinationPlatform =
  | 'YOUTUBE'
  | 'FACEBOOK_LIVE'
  | 'CUSTOM_RTMP'
  | 'FUTURE_ADAPTER';

export type OutputOrientation = 'LANDSCAPE_16_9' | 'PORTRAIT_9_16';

export type DestinationConnectionState =
  | 'IDLE'
  | 'DISCONNECTED'
  | 'VALIDATING'
  | 'CONNECTING'
  | 'LIVE'
  | 'RECONNECTING'
  | 'FAILED'
  | 'ENDED'
  | 'UNSUPPORTED_IN_BROWSER'
  | 'ERROR';

/* ───────────────────── LOW LATENCY MODE TYPES ───────────────────── */

export type LowLatencyMode = 'OFF' | 'LL_HLS' | 'SRT';

export interface SrtConfig {
  mode: 'CALLER' | 'LISTENER' | 'RENDEZVOUS';
  host: string;
  port: number;
  latencyMs: number; // 20-2000ms
  passphrase?: string; // AES-128/256 encryption
  streamId?: string;
}

export interface LlHlsConfig {
  segmentDurationSec: 1 | 2 | 4;
  targetLatencyMs: number; // 2000-10000ms
  partDurationMs: number; // 200-1000ms
  playlistType: 'EVENT' | 'VOD';
  hlsVersion: 7 | 8;
}

export interface LowLatencyConfig {
  mode: LowLatencyMode;
  srt?: SrtConfig;
  llHls?: LlHlsConfig;
  // Fallback to standard RTMP if LL fails
  fallbackToRtmp: boolean;
  rtmpUrl: string;
}

/* ───────────────────── STREAM DESTINATION ───────────────────── */

export interface StreamDestination {
  id: string;
  platform: DestinationPlatform;
  accountLabel: string;
  label: string;
  rtmpUrl: string;
  streamKeySet: boolean;
  orientation: OutputOrientation;
  width: number;
  height: number;
  fps: number;
  bitrateKbps: number;
  // Per-destination encoding overrides (optional - uses global if not set)
  customBitrateKbps?: number;
  customFps?: number;
  customWidth?: number;
  customHeight?: number;
  customKeyframeIntervalSec?: 1 | 2 | 4;
  customRateControl?: 'CBR' | 'VBR';
  // Low Latency Mode
  lowLatencyConfig?: LowLatencyConfig;
  selected: boolean;
  status: DestinationConnectionState;
  statusDetail: string;
  droppedFrames: number;
  measuredBandwidthKbps: number;
}

export interface PipelineAllocation {
  profileKey: string;
  orientation: OutputOrientation;
  width: number;
  height: number;
  fps: number;
  bitrateKbps: number;
  destinationIds: string[];
  shared: boolean;
}

export interface CapacityEvaluation {
  maxHardwareEncoders: number;
  requiredEncoders: number;
  withinLimit: boolean;
  pipelines: PipelineAllocation[];
  totalBandwidthKbps: number;
  advisory: string | null;
}

export type AudioInputCategory =
  | 'INTERNAL_MIC'
  | 'USB_C_MIC'
  | 'USB_AUDIO_INTERFACE'
  | 'WIRED_HEADSET_MIC'
  | 'BLUETOOTH_MIC'
  | 'INTERNAL_DEVICE_AUDIO';

export type AudioRoutingMode =
  | 'AUTOMATIC'
  | 'BUILT_IN_MIC'
  | 'USB_AUDIO'
  | 'WIRED_HEADSET'
  | 'BLUETOOTH_SCO_VOICE';

export interface AudioInputDevice {
  id: string;
  label: string;
  category: AudioInputCategory;
  available: boolean;
  sampleRateHz: number;
  channels: number;
  limitationNote: string | null;
}

export interface FiveBandEq {
  low80HzDb: number;
  lowMid250HzDb: number;
  mid1kHzDb: number;
  highMid4kHzDb: number;
  high12kHzDb: number;
}

export interface AudioBusConfig {
  id: 'mic' | 'game';
  label: string;
  volume: number; // 0..1.5
  muted: boolean;
  noiseSuppression: boolean;
  noiseGateEnabled: boolean;
  noiseGateThresholdDb: number; // -60..-10
  compressorEnabled: boolean;
  compressorThresholdDb: number; // -36..-6
  compressorRatio: number; // 1.5..8
  eqEnabled: boolean;
  eq: FiveBandEq;
  delayMs: number; // 0..500
}

export interface MonitoringSafetyResult {
  allowed: boolean;
  reason: string;
}

export type OverlayMediaType = 'TEXT' | 'LOGO' | 'IMAGE_PNG' | 'ANIMATED_GIF';
export type OverlayTransition = 'NONE' | 'FADE' | 'SLIDE_LEFT' | 'SLIDE_UP' | 'SCALE_POP';

export type CreatorMediaSourceType =
  | 'PNG'
  | 'JPEG'
  | 'GIF'
  | 'LOCAL_VIDEO'
  | 'TEXT'
  | 'QR_CODE'
  | 'LOGO'
  | 'AUDIO_ASSET'
  | 'VIDEO_PLAYLIST'
  | 'IMAGE_PLAYLIST'
  | 'WEB_WIDGET'
  | 'EXTERNAL_RTMP';

export type AnimatedTextStyle =
  | 'STREAM_TITLE'
  | 'CHANNEL_BRANDING'
  | 'SOCIAL_USERNAME'
  | 'SCROLLING_TICKER'
  | 'LIVE_ANNOUNCEMENT'
  | 'LOWER_THIRD'
  | 'ALERT_POP'
  | 'PROGRESS_BAR'
  | 'CHAT';

export type ExitAnimationType = 'NONE' | 'FADE_OUT' | 'SLIDE_RIGHT' | 'SLIDE_DOWN' | 'ZOOM_OUT';
export type LoopAnimationType = 'NONE' | 'SCROLL_MARQUEE' | 'PULSE_GLOW';
export type SceneTransitionType = 
  | 'CUT' 
  | 'CROSSFADE' 
  | 'SLIDE_LEFT' 
  | 'SLIDE_RIGHT' 
  | 'SLIDE_UP' 
  | 'SLIDE_DOWN' 
  | 'WIPE_LEFT' 
  | 'WIPE_RIGHT' 
  | 'WIPE_UP' 
  | 'WIPE_DOWN' 
  | 'ZOOM' 
  | 'DIP_TO_COLOR' 
  | 'STINGER_FLASH' 
  | 'STINGER_CUSTOM';
export type CreatorStudioPresetId =
  | 'GAMING'
  | 'JUST_CHATTING'
  | 'RETRO_GAMING'
  | 'TOURNAMENT'
  | 'STARTING_SOON'
  | 'BRB'
  | 'ENDING';

export interface SceneSourceGroup {
  id: string;
  name: string;
  sourceIds: string[];
  visible: boolean;
}

export interface OverlayLayer {
  id: string;
  title: string;
  kind: 'LOWER_THIRD' | 'WATERMARK' | 'TICKER' | 'GRAPHIC' | 'TEXT_BANNER';
  mediaType: OverlayMediaType;
  content: string;
  subtext: string;
  assetUrl: string | null;
  assetFileName: string | null;
  visible: boolean;
  xPercent: number; // 0..100
  yPercent: number; // 0..100
  opacity: number; // 0..1
  scale: number; // 0.25..2.5
  rotationDeg: number; // -180..180
  transition: OverlayTransition;
  zIndex: number;
  widthPercent?: number; // 5..100
  heightPercent?: number; // 5..100
  locked?: boolean;
  creatorSourceType?: CreatorMediaSourceType;
  animatedTextStyle?: AnimatedTextStyle;
  exitTransition?: ExitAnimationType;
  loopAnimation?: LoopAnimationType;
  qrPayload?: string;
  playlistItems?: string[];
  licenseId?: string;
  licenseAttribution?: string;
  commercialPermitted?: boolean;
  estimatedWidthPx?: number;
  estimatedHeightPx?: number;
  gifFrameCount?: number;
  gifFps?: number;
}

export type SceneSourceKind =
  | 'FRONT_CAMERA'
  | 'BACK_CAMERA'
  | 'SCREEN_CAPTURE'
  | 'PNG_GIF_GRAPHIC'
  | 'TEXT_BANNER'
  | 'MICROPHONE_BUS'
  | 'COLOR_SLATE';

export interface SceneSource {
  id: string;
  kind: SceneSourceKind;
  label: string;
  enabled: boolean;
}

export interface StudioScene {
  id: string;
  name: string;
  orientation: OutputOrientation;
  captureMode: 'CAMERA' | 'SCREEN_CAPTURE' | 'STANDBY';
  description: string;
  sources: SceneSource[];
  overlayIds: string[];
  transition?: SceneTransitionType;
  transitionDurationMs?: number;
  stingerVideoUrl?: string;      // WebM/MP4 with alpha for custom stingers
  stingerAudioUrl?: string;      // Optional separate audio
  stingerOffsetMs?: number;      // When to cut (ms from stinger start)
  sourceGroups?: SceneSourceGroup[];
  presetOrigin?: CreatorStudioPresetId;
}

export interface SavedSceneProfile {
  id: string;
  name: string;
  savedAtIso: string;
  activeSceneId: string;
  scenes: StudioScene[];
}

export interface SceneCollection {
  id: string;
  name: string;
  sceneIds: string[];
  createdAt: string;
  isActive: boolean;
}

export const INITIAL_SCENE_COLLECTIONS: SceneCollection[] = [
  {
    id: 'sc-coll-gaming',
    name: 'Gaming',
    sceneIds: [],
    createdAt: new Date().toISOString(),
    isActive: true,
  },
  {
    id: 'sc-coll-chatting',
    name: 'Just Chatting',
    sceneIds: [],
    createdAt: new Date().toISOString(),
    isActive: false,
  },
  {
    id: 'sc-coll-irl',
    name: 'IRL',
    sceneIds: [],
    createdAt: new Date().toISOString(),
    isActive: false,
  },
];

export function createSceneCollection(
  collections: ReadonlyArray<SceneCollection>,
  params: {
    id: string;
    name: string;
    sceneIds?: string[];
  },
): SceneCollection[] {
  const trimmedName = params.name.trim();
  if (!trimmedName) return [...collections];

  const created: SceneCollection = {
    id: params.id,
    name: trimmedName,
    sceneIds: params.sceneIds ?? [],
    createdAt: new Date().toISOString(),
    isActive: collections.length === 0,
  };
  return [...collections, created];
}

export function deleteSceneCollection(
  collections: ReadonlyArray<SceneCollection>,
  collectionId: string,
): SceneCollection[] {
  const filtered = collections.filter((c) => c.id !== collectionId);
  if (filtered.length === collections.length) return [...collections];

  const hasActive = filtered.some((c) => c.isActive);
  if (!hasActive && filtered.length > 0) {
    const updated = [...filtered];
    updated[0] = { ...updated[0], isActive: true };
    return updated;
  }
  return filtered;
}

export function switchSceneCollection(
  collections: ReadonlyArray<SceneCollection>,
  collectionId: string,
): SceneCollection[] {
  return collections.map((c) => ({
    ...c,
    isActive: c.id === collectionId,
  }));
}

export function addSceneToCollection(
  collections: ReadonlyArray<SceneCollection>,
  collectionId: string,
  sceneId: string,
): SceneCollection[] {
  return collections.map((c) =>
    c.id === collectionId && !c.sceneIds.includes(sceneId)
      ? { ...c, sceneIds: [...c.sceneIds, sceneId] }
      : c,
  );
}

export function removeSceneFromCollection(
  collections: ReadonlyArray<SceneCollection>,
  collectionId: string,
  sceneId: string,
): SceneCollection[] {
  return collections.map((c) =>
    c.id === collectionId
      ? { ...c, sceneIds: c.sceneIds.filter((id) => id !== sceneId) }
      : c,
  );
}

export function getScenesInCollection(
  scenes: ReadonlyArray<StudioScene>,
  collections: ReadonlyArray<SceneCollection>,
  collectionId: string,
): StudioScene[] {
  const collection = collections.find((c) => c.id === collectionId);
  if (!collection) return [];
  return scenes.filter((s) => collection.sceneIds.includes(s.id));
}

export function getActiveCollection(
  collections: ReadonlyArray<SceneCollection>,
): SceneCollection | undefined {
  return collections.find((c) => c.isActive);
}

export function renameSceneCollection(
  collections: ReadonlyArray<SceneCollection>,
  collectionId: string,
  newName: string,
): SceneCollection[] {
  const trimmed = newName.trim();
  if (!trimmed) return [...collections];
  return collections.map((c) =>
    c.id === collectionId ? { ...c, name: trimmed } : c,
  );
}

export interface VideoStudioConfig {
  colorSpace: 'BT709_SDR' | 'BT2020_HLG';
  keyframeIntervalSec: 1 | 2 | 4;
  rateControl: 'CBR' | 'VBR';
  hardwareEncoderCodec: 'H264_AVC' | 'H265_HEVC';
  mirrorFrontCamera: boolean;
  lowLightBoost: boolean;
  stabilization: 'OFF' | 'STANDARD' | 'CINEMATIC';
}

export interface LocalRecordingItem {
  id: string;
  title: string;
  createdAtIso: string;
  durationSec: number;
  resolution: string;
  fps: number;
  sizeBytes: number;
  mimeType: string;
  blobUrl: string | null;
  streamMarkers?: StreamMarker[];
}

export interface StreamMarker {
  id: string;
  label: string;
  description?: string;
  timestampSec: number;    // seconds from stream start
  createdAtIso: string;
  type: 'HIGHLIGHT' | 'FUNNY' | 'CLUTCH' | 'FUNNY_MOMENT' | 'EPIC' | 'CUSTOM';
  color: string;           // hex color for marker dot
}

export function createStreamMarker(
  label: string,
  timestampSec: number,
  options?: { description?: string; type?: StreamMarker['type']; color?: string }
): StreamMarker {
  const types: StreamMarker['type'][] = ['HIGHLIGHT', 'FUNNY', 'CLUTCH', 'FUNNY_MOMENT', 'EPIC', 'CUSTOM'];
  const colors: Record<StreamMarker['type'], string> = {
    HIGHLIGHT: '#F59E0B',
    FUNNY: '#EC4899',
    CLUTCH: '#10B981',
    FUNNY_MOMENT: '#F59E0B',
    EPIC: '#8B5CF6',
    CUSTOM: '#22D3EE',
  };
  return {
    id: `marker-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    label,
    description: options?.description,
    timestampSec,
    createdAtIso: new Date().toISOString(),
    type: options?.type ?? 'HIGHLIGHT',
    color: options?.color ?? colors[options?.type ?? 'HIGHLIGHT'],
  };
}

export function addStreamMarkerToRecording(
  recordings: LocalRecordingItem[],
  recordingId: string,
  marker: StreamMarker
): LocalRecordingItem[] {
  return recordings.map((r) =>
    r.id === recordingId
      ? { ...r, streamMarkers: [...(r.streamMarkers ?? []), marker].sort((a, b) => a.timestampSec - b.timestampSec) }
      : r
  );
}

export function removeStreamMarkerFromRecording(
  recordings: LocalRecordingItem[],
  recordingId: string,
  markerId: string
): LocalRecordingItem[] {
  return recordings.map((r) =>
    r.id === recordingId
      ? { ...r, streamMarkers: (r.streamMarkers ?? []).filter((m) => m.id !== markerId) }
      : r
  );
}

export function updateStreamMarkerInRecording(
  recordings: LocalRecordingItem[],
  recordingId: string,
  markerId: string,
  patch: Partial<StreamMarker>
): LocalRecordingItem[] {
  return recordings.map((r) =>
    r.id === recordingId
      ? { ...r, streamMarkers: (r.streamMarkers ?? []).map((m) => (m.id === markerId ? { ...m, ...patch } : m)) }
      : r
  );
}

export function formatMarkerTime(sec: number): string {
  const h = Math.floor(sec / 3600).toString().padStart(2, '0');
  const m = Math.floor((sec % 3600) / 60).toString().padStart(2, '0');
  const s = (sec % 60).toString().padStart(2, '0');
  return `${h}:${m}:${s}`;
}

export type StreamMarkerType = StreamMarker['type'];

export interface BroadcastPreflightResult {
  valid: boolean;
  canTransmitFromBrowser: boolean;
  errors: string[];
  notice: string;
}

export type PlatformAuthState =
  | 'OAUTH_REQUIRED_ON_DEVICE'
  | 'TOKEN_EXPIRING'
  | 'APP_REVIEW_REQUIRED'
  | 'KEYSTORE_CONFIGURED'
  | 'REVOKED';

export interface PlatformAccountConnection {
  id: string;
  platform: DestinationPlatform;
  displayName: string;
  accountIdentifier: string;
  apiStandard: string;
  authState: PlatformAuthState;
  grantedScopes: string[];
  missingPermissions: string[];
  eligibilityNotes: string[];
  tokenExpiresInMin: number | null;
  keystoreAlias: string;
}

export const INITIAL_VIDEO_CONFIG: VideoStudioConfig = {
  colorSpace: 'BT709_SDR',
  keyframeIntervalSec: 2,
  rateControl: 'CBR',
  hardwareEncoderCodec: 'H264_AVC',
  mirrorFrontCamera: true,
  lowLightBoost: false,
  stabilization: 'STANDARD',
};

export const INITIAL_PLATFORM_ACCOUNTS: PlatformAccountConnection[] = [
  {
    id: 'acct-yt-1',
    platform: 'YOUTUBE',
    displayName: 'YouTube · Primary Channel',
    accountIdentifier: 'UC_tgk_primary',
    apiStandard: 'YouTube Data API v3 + Live Streaming API (AppAuth PKCE)',
    authState: 'OAUTH_REQUIRED_ON_DEVICE',
    grantedScopes: ['youtube', 'youtube.force-ssl'],
    missingPermissions: [],
    eligibilityNotes: [
      'Multi-account OAuth 2.0 PKCE sign-in runs natively on Android with zero APK client secrets.',
    ],
    tokenExpiresInMin: null,
    keystoreAlias: 'tgk_tok_youtube_primary',
  },
  {
    id: 'acct-yt-2',
    platform: 'YOUTUBE',
    displayName: 'YouTube · Vertical / Shorts Channel',
    accountIdentifier: 'UC_tgk_vertical',
    apiStandard: 'YouTube Data API v3 + Live Streaming API (AppAuth PKCE)',
    authState: 'OAUTH_REQUIRED_ON_DEVICE',
    grantedScopes: ['youtube', 'youtube.force-ssl'],
    missingPermissions: [],
    eligibilityNotes: [
      'Independently authorized Google account with isolated Android Keystore token alias.',
    ],
    tokenExpiresInMin: null,
    keystoreAlias: 'tgk_tok_youtube_vertical',
  },
  {
    id: 'acct-fb-1',
    platform: 'FACEBOOK_LIVE',
    displayName: 'Facebook Page · TGK Gaming Live',
    accountIdentifier: 'page_tgk_gaming',
    apiStandard: 'Meta Graph API v21.0 (Authorized Pages)',
    authState: 'APP_REVIEW_REQUIRED',
    grantedScopes: ['pages_show_list', 'pages_read_engagement'],
    missingPermissions: ['publish_video'],
    eligibilityNotes: [
      'Meta requires App Review approval for publish_video and eligible Pages (minimum Page age & 100 followers).',
    ],
    tokenExpiresInMin: null,
    keystoreAlias: 'tgk_tok_facebook_live_page_tgk_gaming',
  },
  {
    id: 'acct-rtmp-1',
    platform: 'CUSTOM_RTMP',
    displayName: 'Primary Backup Relay (RTMP/RTMPS)',
    accountIdentifier: 'rtmp://ingest.example.net/live',
    apiStandard: 'Custom RTMP / RTMPS · Android Keystore AES-256-GCM',
    authState: 'KEYSTORE_CONFIGURED',
    grantedScopes: ['rtmp', 'rtmps'],
    missingPermissions: [],
    eligibilityNotes: [
      'Stream keys are encrypted via Android Keystore and strictly redacted from all logs.',
    ],
    tokenExpiresInMin: null,
    keystoreAlias: 'tgk_rtmp_key_backup_relay',
  },
];

export function redactSensitiveSecret(raw: string): string {
  return raw
    .replace(/(rtmps?:\/\/[^/\s]+\/[^/\s]+\/)([^\s?&#]+)/gi, '$1[REDACTED_STREAM_KEY]')
    .replace(/(Bearer\s+)([A-Za-z0-9\-._~+/]+=*)/gi, '$1[REDACTED_TOKEN]')
    .replace(/([?&](?:stream_key|key|access_token|refresh_token|token)=)([^&\s]+)/gi, '$1[REDACTED]');
}

export const STUDIO_NAV_ITEMS: ReadonlyArray<{
  id: StudioNavId;
  label: string;
  shortLabel: string;
  group: 'studio' | 'production' | 'creator';
}> = [
  { id: 'home', label: 'Home', shortLabel: 'Home', group: 'studio' },
  { id: 'live-studio', label: 'Live Studio', shortLabel: 'Live', group: 'studio' },
  { id: 'multi-stream', label: 'Multi-Stream', shortLabel: 'Multi', group: 'studio' },
  { id: 'audio-studio', label: 'Audio Studio', shortLabel: 'Audio', group: 'studio' },
  { id: 'video-studio', label: 'Video Studio', shortLabel: 'Video', group: 'production' },
  { id: 'scene-editor', label: 'Scene Editor', shortLabel: 'Scenes', group: 'production' },
  { id: 'overlay-editor', label: 'Overlay Editor', shortLabel: 'Overlays', group: 'production' },
  { id: 'chat-studio', label: 'Chat Studio', shortLabel: 'Chat', group: 'production' },
  { id: 'recordings', label: 'Recording Library', shortLabel: 'Rec', group: 'creator' },
  { id: 'analytics', label: 'Analytics', shortLabel: 'Stats', group: 'creator' },
  { id: 'creator-hub', label: 'Creator Hub', shortLabel: 'Hub', group: 'creator' },
  { id: 'settings', label: 'Settings', shortLabel: 'Settings', group: 'creator' },
  { id: 'alert-manager', label: 'Alert Manager', shortLabel: 'Alerts', group: 'creator' },
];

export const INITIAL_DESTINATIONS: StreamDestination[] = [
  {
    id: 'yt-main',
    platform: 'YOUTUBE',
    accountLabel: 'YouTube · Primary Channel',
    label: 'YouTube Live 1080p60',
    rtmpUrl: 'rtmps://a.rtmp.youtube.com/live2',
    streamKeySet: true,
    orientation: 'LANDSCAPE_16_9',
    width: 1920,
    height: 1080,
    fps: 60,
    bitrateKbps: 6000,
    lowLatencyConfig: {
      mode: 'OFF',
      fallbackToRtmp: true,
      rtmpUrl: 'rtmps://a.rtmp.youtube.com/live2',
    },
    selected: true,
    status: 'IDLE',
    statusDetail: 'Ready for native Android RTMP transport',
    droppedFrames: 0,
    measuredBandwidthKbps: 0,
  },
  {
    id: 'yt-shorts',
    platform: 'YOUTUBE',
    accountLabel: 'YouTube · Vertical / Shorts Account',
    label: 'YouTube Vertical 9:16',
    rtmpUrl: 'rtmps://a.rtmp.youtube.com/live2',
    streamKeySet: true,
    orientation: 'PORTRAIT_9_16',
    width: 1080,
    height: 1920,
    fps: 30,
    bitrateKbps: 4200,
    lowLatencyConfig: {
      mode: 'OFF',
      fallbackToRtmp: true,
      rtmpUrl: 'rtmps://a.rtmp.youtube.com/live2',
    },
    selected: true,
    status: 'IDLE',
    statusDetail: 'Ready (dedicated portrait encoder)',
    droppedFrames: 0,
    measuredBandwidthKbps: 0,
  },
  {
    id: 'fb-page',
    platform: 'FACEBOOK_LIVE',
    accountLabel: 'Facebook Page · TGK Gaming Live',
    label: 'Facebook Live RTMPS',
    rtmpUrl: 'rtmps://live-api-s.facebook.com:443/rtmp/',
    streamKeySet: true,
    orientation: 'LANDSCAPE_16_9',
    width: 1920,
    height: 1080,
    fps: 60,
    bitrateKbps: 6000,
    lowLatencyConfig: {
      mode: 'OFF',
      fallbackToRtmp: true,
      rtmpUrl: 'rtmps://live-api-s.facebook.com:443/rtmp/',
    },
    selected: false,
    status: 'IDLE',
    statusDetail: 'Shares 1080p60 landscape encoder when enabled',
    droppedFrames: 0,
    measuredBandwidthKbps: 0,
  },
  {
    id: 'rtmp-backup',
    platform: 'CUSTOM_RTMP',
    accountLabel: 'Custom RTMP Ingest',
    label: 'Primary Backup Relay',
    rtmpUrl: 'rtmp://ingest.example.net/live',
    streamKeySet: false,
    orientation: 'LANDSCAPE_16_9',
    width: 1280,
    height: 720,
    fps: 30,
    bitrateKbps: 3200,
    lowLatencyConfig: {
      mode: 'OFF',
      fallbackToRtmp: true,
      rtmpUrl: 'rtmp://ingest.example.net/live',
    },
    selected: false,
    status: 'IDLE',
    statusDetail: 'Stream key required in Android Keystore',
    droppedFrames: 0,
    measuredBandwidthKbps: 0,
  },
];

export const INITIAL_AUDIO_BUSES: Record<'mic' | 'game', AudioBusConfig> = {
  mic: {
    id: 'mic',
    label: 'Microphone Bus',
    volume: 1.0,
    muted: false,
    noiseSuppression: true,
    noiseGateEnabled: true,
    noiseGateThresholdDb: -42,
    compressorEnabled: true,
    compressorThresholdDb: -18,
    compressorRatio: 3.0,
    eqEnabled: true,
    eq: {
      low80HzDb: -2,
      lowMid250HzDb: -1,
      mid1kHzDb: 0.5,
      highMid4kHzDb: 2.0,
      high12kHzDb: 1.0,
    },
    delayMs: 0,
  },
  game: {
    id: 'game',
    label: 'Internal / Game Audio Bus',
    volume: 0.72,
    muted: false,
    noiseSuppression: false,
    noiseGateEnabled: false,
    noiseGateThresholdDb: -50,
    compressorEnabled: false,
    compressorThresholdDb: -14,
    compressorRatio: 2.0,
    eqEnabled: false,
    eq: {
      low80HzDb: 0,
      lowMid250HzDb: 0,
      mid1kHzDb: 0,
      highMid4kHzDb: 0,
      high12kHzDb: 0,
    },
    delayMs: 0,
  },
};

export const INITIAL_OVERLAYS: OverlayLayer[] = [
  {
    id: 'ov-brand',
    title: 'TGK Studio Logo Bug',
    kind: 'WATERMARK',
    mediaType: 'LOGO',
    content: 'TGK STUDIO',
    subtext: 'LIVE PRODUCTION',
    assetUrl: null,
    assetFileName: null,
    visible: true,
    xPercent: 4,
    yPercent: 6,
    opacity: 0.95,
    scale: 1.0,
    rotationDeg: 0,
    transition: 'FADE',
    zIndex: 2,
  },
  {
    id: 'ov-lower-third',
    title: 'Host Lower Third',
    kind: 'LOWER_THIRD',
    mediaType: 'TEXT',
    content: 'TGK STUDIO Broadcast Desk',
    subtext: 'Multi-Platform 16:9 + 9:16 Pipeline',
    assetUrl: null,
    assetFileName: null,
    visible: true,
    xPercent: 4,
    yPercent: 78,
    opacity: 0.96,
    scale: 1.0,
    rotationDeg: 0,
    transition: 'SLIDE_LEFT',
    zIndex: 1,
  },
  {
    id: 'ov-ticker',
    title: 'Schedule Ticker',
    kind: 'TICKER',
    mediaType: 'TEXT',
    content: 'YouTube + Facebook Live + Custom RTMP · Hardware MediaCodec Encoding',
    subtext: '',
    assetUrl: null,
    assetFileName: null,
    visible: false,
    xPercent: 0,
    yPercent: 90,
    opacity: 0.92,
    scale: 1.0,
    rotationDeg: 0,
    transition: 'SLIDE_UP',
    zIndex: 0,
  },
];

export const INITIAL_SCENES: StudioScene[] = [
  {
    id: 'sc-main-cam',
    name: 'Main Camera · 16:9',
    orientation: 'LANDSCAPE_16_9',
    captureMode: 'CAMERA',
    description: 'Primary wide-angle camera with logo bug and host lower third.',
    sources: [
      { id: 'src-cam-main', kind: 'BACK_CAMERA', label: 'Primary Camera 16:9', enabled: true },
      { id: 'src-mic-main', kind: 'MICROPHONE_BUS', label: 'Studio Microphone DSP', enabled: true },
    ],
    overlayIds: ['ov-brand', 'ov-lower-third'],
  },
  {
    id: 'sc-gameplay',
    name: 'Gameplay Screen Capture',
    orientation: 'LANDSCAPE_16_9',
    captureMode: 'SCREEN_CAPTURE',
    description: 'Android MediaProjection / browser display capture with clean HUD.',
    sources: [
      { id: 'src-screen-gp', kind: 'SCREEN_CAPTURE', label: 'Display / Gameplay Feed', enabled: true },
      { id: 'src-cam-pip', kind: 'FRONT_CAMERA', label: 'Facecam PiP Source', enabled: true },
      { id: 'src-mic-gp', kind: 'MICROPHONE_BUS', label: 'Commentary Mic + Game Audio', enabled: true },
    ],
    overlayIds: ['ov-brand'],
  },
  {
    id: 'sc-vertical',
    name: 'Portrait Vertical · 9:16',
    orientation: 'PORTRAIT_9_16',
    captureMode: 'CAMERA',
    description: 'Independent 9:16 portrait scene for YouTube Vertical & mobile audiences.',
    sources: [
      { id: 'src-cam-vert', kind: 'FRONT_CAMERA', label: 'Portrait Front Camera', enabled: true },
      { id: 'src-mic-vert', kind: 'MICROPHONE_BUS', label: 'Studio Microphone DSP', enabled: true },
    ],
    overlayIds: ['ov-brand', 'ov-lower-third'],
  },
  {
    id: 'sc-standby',
    name: 'Pre-Show Standby',
    orientation: 'LANDSCAPE_16_9',
    captureMode: 'STANDBY',
    description: 'Safe holding canvas while checking microphone levels and RTMP targets.',
    sources: [
      { id: 'src-slate-stby', kind: 'COLOR_SLATE', label: 'TGK Dark Slate Canvas', enabled: true },
      { id: 'src-banner-stby', kind: 'TEXT_BANNER', label: 'Starting Soon Banner', enabled: true },
    ],
    overlayIds: ['ov-brand', 'ov-ticker'],
  },
];

/* ───────────────────── SCENE EDITOR PURE REDUCERS ───────────────────── */

export function createStudioScene(
  scenes: ReadonlyArray<StudioScene>,
  params: {
    id: string;
    name: string;
    orientation: OutputOrientation;
    captureMode: StudioScene['captureMode'];
    description?: string;
  },
): StudioScene[] {
  const trimmedName = params.name.trim();
  if (!trimmedName) return [...scenes];
  const defaultSource: SceneSource =
    params.captureMode === 'SCREEN_CAPTURE'
      ? { id: `src-${params.id}-1`, kind: 'SCREEN_CAPTURE', label: 'Display Capture', enabled: true }
      : params.captureMode === 'STANDBY'
        ? { id: `src-${params.id}-1`, kind: 'COLOR_SLATE', label: 'Standby Slate', enabled: true }
        : { id: `src-${params.id}-1`, kind: 'FRONT_CAMERA', label: 'Camera Feed', enabled: true };

  const created: StudioScene = {
    id: params.id,
    name: trimmedName,
    orientation: params.orientation,
    captureMode: params.captureMode,
    description:
      params.description?.trim() ||
      `Custom ${params.orientation === 'LANDSCAPE_16_9' ? '16:9' : '9:16'} broadcast scene.`,
    sources: [
      defaultSource,
      { id: `src-${params.id}-mic`, kind: 'MICROPHONE_BUS', label: 'Microphone Bus', enabled: true },
    ],
    overlayIds: [],
  };
  return [...scenes, created];
}

export function duplicateStudioScene(
  scenes: ReadonlyArray<StudioScene>,
  sourceSceneId: string,
  newSceneId: string,
): StudioScene[] {
  const target = scenes.find((s) => s.id === sourceSceneId);
  if (!target) return [...scenes];
  const copy: StudioScene = {
    ...target,
    id: newSceneId,
    name: `${target.name} (Copy)`,
    sources: target.sources.map((src, idx) => ({
      ...src,
      id: `${newSceneId}-src-${idx}`,
    })),
    overlayIds: [...target.overlayIds],
  };
  return [...scenes, copy];
}

export function renameStudioScene(
  scenes: ReadonlyArray<StudioScene>,
  sceneId: string,
  newName: string,
): StudioScene[] {
  const trimmed = newName.trim();
  if (!trimmed) return [...scenes];
  return scenes.map((s) => (s.id === sceneId ? { ...s, name: trimmed } : s));
}

export function addSceneSource(
  scenes: ReadonlyArray<StudioScene>,
  sceneId: string,
  source: SceneSource,
): StudioScene[] {
  return scenes.map((s) =>
    s.id === sceneId ? { ...s, sources: [...s.sources, source] } : s,
  );
}

export function removeSceneSource(
  scenes: ReadonlyArray<StudioScene>,
  sceneId: string,
  sourceId: string,
): StudioScene[] {
  return scenes.map((s) =>
    s.id === sceneId
      ? { ...s, sources: s.sources.filter((src) => src.id !== sourceId) }
      : s,
  );
}

export function createSavedSceneProfile(params: {
  id: string;
  name: string;
  activeSceneId: string;
  scenes: ReadonlyArray<StudioScene>;
}): SavedSceneProfile {
  return {
    id: params.id,
    name: params.name.trim() || 'Untitled Studio Profile',
    savedAtIso: new Date().toISOString(),
    activeSceneId: params.activeSceneId,
    scenes: params.scenes.map((s) => ({
      ...s,
      sources: s.sources.map((src) => ({ ...src })),
      overlayIds: [...s.overlayIds],
    })),
  };
}

/* ───────────────────── OVERLAY EDITOR PURE REDUCERS ───────────────────── */

export function validateOverlayImageFile(
  fileName: string,
  mimeType: string,
  sizeBytes: number,
): { valid: boolean; mediaType: 'IMAGE_PNG' | 'ANIMATED_GIF' | null; error: string | null } {
  const lowerName = fileName.toLowerCase();
  const isPng = mimeType === 'image/png' || lowerName.endsWith('.png');
  const isGif = mimeType === 'image/gif' || lowerName.endsWith('.gif');
  if (!isPng && !isGif) {
    return {
      valid: false,
      mediaType: null,
      error: 'Only PNG (.png) and animated GIF (.gif) graphic overlays are accepted.',
    };
  }
  if (sizeBytes <= 0 || sizeBytes > 10 * 1024 * 1024) {
    return {
      valid: false,
      mediaType: null,
      error: 'Graphic overlay size must be between 1 byte and 10 MB.',
    };
  }
  return {
    valid: true,
    mediaType: isGif ? 'ANIMATED_GIF' : 'IMAGE_PNG',
    error: null,
  };
}

export function clampOverlayTransform(layer: OverlayLayer): OverlayLayer {
  return {
    ...layer,
    xPercent: Math.max(0, Math.min(95, layer.xPercent)),
    yPercent: Math.max(0, Math.min(95, layer.yPercent)),
    opacity: Math.max(0, Math.min(1, layer.opacity)),
    scale: Math.max(0.25, Math.min(2.5, layer.scale)),
    rotationDeg: Math.max(-180, Math.min(180, layer.rotationDeg)),
  };
}

export function moveOverlayLayer(
  layers: ReadonlyArray<OverlayLayer>,
  layerId: string,
  direction: 'UP' | 'DOWN',
): OverlayLayer[] {
  const sorted = [...layers].sort((a, b) => a.zIndex - b.zIndex);
  const idx = sorted.findIndex((l) => l.id === layerId);
  if (idx === -1) return sorted;

  const targetIdx = direction === 'UP' ? idx + 1 : idx - 1;
  if (targetIdx < 0 || targetIdx >= sorted.length) return sorted;

  const swapped = [...sorted];
  const temp = swapped[idx];
  swapped[idx] = swapped[targetIdx];
  swapped[targetIdx] = temp;

  return swapped.map((layer, index) => ({ ...layer, zIndex: index }));
}

export function snapLogoCorner(
  corner: 'TOP_LEFT' | 'TOP_RIGHT' | 'BOTTOM_LEFT' | 'BOTTOM_RIGHT',
): { xPercent: number; yPercent: number } {
  switch (corner) {
    case 'TOP_LEFT':
      return { xPercent: 4, yPercent: 6 };
    case 'TOP_RIGHT':
      return { xPercent: 72, yPercent: 6 };
    case 'BOTTOM_LEFT':
      return { xPercent: 4, yPercent: 78 };
    case 'BOTTOM_RIGHT':
      return { xPercent: 72, yPercent: 78 };
  }
}

/* ───────────────────── CAPACITY, AUDIO & PREFLIGHT ───────────────────── */

export function evaluateOutputCapacity(
  destinations: ReadonlyArray<StreamDestination>,
  maxHardwareEncoders = 2,
): CapacityEvaluation {
  const active = destinations.filter((d) => d.selected);
  const grouped = new Map<string, PipelineAllocation>();

  for (const dest of active) {
    // Use custom per-destination settings if provided, otherwise fall back to global
    const width = dest.customWidth ?? dest.width;
    const height = dest.customHeight ?? dest.height;
    const fps = dest.customFps ?? dest.fps;
    const bitrateKbps = dest.customBitrateKbps ?? dest.bitrateKbps;
    
    const key = `${dest.orientation}:${width}x${height}@${fps}:${bitrateKbps}`;
    const existing = grouped.get(key);
    if (existing) {
      existing.destinationIds.push(dest.id);
      existing.shared = existing.destinationIds.length > 1;
    } else {
      grouped.set(key, {
        profileKey: key,
        orientation: dest.orientation,
        width,
        height,
        fps,
        bitrateKbps,
        destinationIds: [dest.id],
        shared: false,
      });
    }
  }

  const pipelines = Array.from(grouped.values());
  const requiredEncoders = pipelines.length;
  const withinLimit = requiredEncoders <= maxHardwareEncoders;
  const totalBandwidthKbps = active.reduce((sum, d) => sum + (d.customBitrateKbps ?? d.bitrateKbps) + 128, 0);

  let advisory: string | null = null;
  if (!withinLimit) {
    advisory = `Requested ${requiredEncoders} unique video encoder profiles, exceeding hardware quota (${maxHardwareEncoders}). Match resolution, FPS, and bitrate across same-orientation outputs to share an encoder.`;
  } else if (totalBandwidthKbps > 14000) {
    advisory = `Aggregate bitrate (${(totalBandwidthKbps / 1000).toFixed(1)} Mbps) is high for mobile uplink. Consider stepping secondary outputs to 720p30 at 3500 kbps.`;
  }

  return {
    maxHardwareEncoders,
    requiredEncoders,
    withinLimit,
    pipelines,
    totalBandwidthKbps,
    advisory,
  };
}

export function evaluateMonitoringSafety(params: {
  wiredOrUsbHeadphonesConnected: boolean;
  routingMode: AudioRoutingMode;
  activeInputCategory: AudioInputCategory;
}): MonitoringSafetyResult {
  if (!params.wiredOrUsbHeadphonesConnected) {
    return {
      allowed: false,
      reason: 'Blocked: Connect wired or USB-C headphones to prevent acoustic feedback loop.',
    };
  }
  if (
    params.routingMode === 'BLUETOOTH_SCO_VOICE' ||
    params.activeInputCategory === 'BLUETOOTH_MIC'
  ) {
    return {
      allowed: false,
      reason:
        'Blocked: Bluetooth SCO duplex audio introduces high latency and echo risk (16 kHz mono limit).',
    };
  }
  return {
    allowed: true,
    reason: 'Safe: Headphone isolation active. Low-latency direct monitoring available.',
  };
}

export function validateDestinationUrl(
  platform: DestinationPlatform,
  rtmpUrl: string,
): { valid: boolean; reason: string | null } {
  const trimmed = rtmpUrl.trim();
  if (!trimmed) {
    return { valid: false, reason: 'Ingest URL is required.' };
  }
  if (platform === 'FACEBOOK_LIVE' && !trimmed.startsWith('rtmps://')) {
    return { valid: false, reason: 'Facebook Live requires encrypted rtmps:// transport.' };
  }
  if (!trimmed.startsWith('rtmp://') && !trimmed.startsWith('rtmps://')) {
    return { valid: false, reason: 'Ingest URL must begin with rtmp:// or rtmps://.' };
  }
  return { valid: true, reason: null };
}

export function validateBroadcastPreflight(
  destinations: ReadonlyArray<StreamDestination>,
  maxHardwareEncoders = 2,
): BroadcastPreflightResult {
  const selected = destinations.filter((d) => d.selected);
  const errors: string[] = [];

  if (selected.length === 0) {
    errors.push('Select at least one streaming destination in Multi-Stream.');
  }

  for (const dest of selected) {
    const urlCheck = validateDestinationUrl(dest.platform, dest.rtmpUrl);
    if (!urlCheck.valid && urlCheck.reason) {
      errors.push(`${dest.label}: ${urlCheck.reason}`);
    }
    if (!dest.streamKeySet) {
      errors.push(
        `${dest.label}: Stream key is missing (stored encrypted in Android Keystore on device).`,
      );
    }
  }

  const capacity = evaluateOutputCapacity(selected, maxHardwareEncoders);
  if (!capacity.withinLimit && capacity.advisory) {
    errors.push(capacity.advisory);
  }

  return {
    valid: errors.length === 0,
    canTransmitFromBrowser: false,
    errors,
    notice:
      errors.length === 0
        ? `Preflight passed (${selected.length} output${selected.length === 1 ? '' : 's'}, ${capacity.requiredEncoders}/${capacity.maxHardwareEncoders} hardware encoder${capacity.requiredEncoders === 1 ? '' : 's'}). Direct RTMP/RTMPS sockets require the native Android APK (:core-network RtmpClient) because browsers cannot open raw TCP/TLS RTMP sockets. Camera/Screen preview, Web Audio metering, and Local Recording work live here.`
        : 'Fix preflight validation issues before starting broadcast.',
  };
}

export function classifyBrowserAudioDevice(label: string): AudioInputCategory {
  const lower = label.toLowerCase();
  if (
    lower.includes('interface') ||
    lower.includes('scarlett') ||
    lower.includes('focusrite') ||
    lower.includes('rode') ||
    lower.includes('yamaha')
  ) {
    return 'USB_AUDIO_INTERFACE';
  }
  if (lower.includes('usb')) {
    return 'USB_C_MIC';
  }
  if (
    lower.includes('bluetooth') ||
    lower.includes('airpods') ||
    lower.includes('buds') ||
    lower.includes('hands-free')
  ) {
    return 'BLUETOOTH_MIC';
  }
  if (lower.includes('headset') || lower.includes('wired') || lower.includes('trrs')) {
    return 'WIRED_HEADSET_MIC';
  }
  return 'INTERNAL_MIC';
}

export function formatDuration(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds));
  const hrs = Math.floor(s / 3600);
  const mins = Math.floor((s % 3600) / 60);
  const secs = s % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${pad(hrs)}:${pad(mins)}:${pad(secs)}`;
}

export function formatBytes(bytes: number): string {
  if (bytes <= 0) return '0 B';
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

// ============================================
// VOICE ROOM / CO-STREAM SYSTEM
// ============================================

export type VoiceRoomRole = 'HOST' | 'CO_HOST' | 'SPEAKER' | 'LISTENER' | 'SUBSCRIBER';
export type VoiceRoomPermission = 'SPEAK' | 'MUTE_OTHERS' | 'KICK' | 'BAN' | 'MANAGE_INVITES' | 'MANAGE_ROOM';
export type VoiceRoomState = 'IDLE' | 'ACTIVE' | 'ENDED';
export type VoiceRoomAccessType = 'PUBLIC' | 'SUBSCRIBERS_ONLY' | 'INVITE_ONLY' | 'CUSTOM_LIST';

export interface VoiceRoomParticipant {
  id: string;
  userId: string;
  username: string;
  avatarUrl?: string;
  role: VoiceRoomRole;
  isMuted: boolean;
  isDeafened: boolean;
  isStreamer: boolean;
  isSubscriber: boolean;
  joinedAt: string;
  lastActiveAt: string;
  platform?: 'YOUTUBE' | 'FACEBOOK' | 'TWITCH' | 'CUSTOM';
  platformUserId?: string;
  permissions: VoiceRoomPermission[];
  connectionQuality: 'EXCELLENT' | 'GOOD' | 'FAIR' | 'POOR';
  audioLevel: number; // 0-100
}

export interface VoiceRoomInvite {
  id: string;
  roomId: string;
  code: string; // Short invite code (e.g., "TGK-ABC123")
  fullUrl: string; // Full invite URL
  createdBy: string;
  createdAt: string;
  expiresAt?: string;
  maxUses: number;
  currentUses: number;
  role: VoiceRoomRole;
  isRevoked: boolean;
  allowedUsers?: string[]; // Specific user IDs if CUSTOM_LIST
  description?: string;
}

export interface VoiceRoomSettings {
  name: string;
  description?: string;
  accessType: VoiceRoomAccessType;
  maxParticipants: number;
  subscriberOnly: boolean;
  requireInvite: boolean;
  recordSession: boolean;
  autoMuteOnJoin: boolean;
  enableTextChat: boolean;
  enableReactions: boolean;
  defaultRole: VoiceRoomRole;
  coHostPermissions: VoiceRoomPermission[];
  speakerPermissions: VoiceRoomPermission[];
  listenerPermissions: VoiceRoomPermission[];
  bannedUsers: string[];
  customAllowedUsers: string[];
}

export interface VoiceRoom {
  id: string;
  hostId: string;
  hostName: string;
  hostAvatarUrl?: string;
  state: VoiceRoomState;
  settings: VoiceRoomSettings;
  participants: VoiceRoomParticipant[];
  invites: VoiceRoomInvite[];
  createdAt: string;
  startedAt?: string;
  endedAt?: string;
  recordingUrl?: string;
  totalParticipants: number;
  peakParticipants: number;
  sessionDurationSec: number;
}

export interface VoiceRoomSignalingMessage {
  type: 'OFFER' | 'ANSWER' | 'ICE_CANDIDATE' | 'JOIN' | 'LEAVE' | 'MUTE' | 'UNMUTE' | 'KICK' | 'BAN' | 'ROLE_CHANGE' | 'PERMISSION_CHANGE' | 'ROOM_STATE' | 'PARTICIPANT_LIST' | 'TEXT_MESSAGE' | 'REACTION' | 'ERROR';
  from: string;
  to?: string; // undefined = broadcast to all
  roomId: string;
  payload: any;
  timestamp: string;
  sequenceId: number;
}

export interface VoiceRoomTextMessage {
  id: string;
  roomId: string;
  userId: string;
  username: string;
  avatarUrl?: string;
  role: VoiceRoomRole;
  content: string;
  type: 'TEXT' | 'SYSTEM' | 'ANNOUNCEMENT' | 'REACTION';
  timestamp: string;
  replyToId?: string;
  reactions: Map<string, string[]>; // emoji -> userIds
}

export interface VoiceRoomReaction {
  id: string;
  roomId: string;
  userId: string;
  emoji: string;
  targetType: 'MESSAGE' | 'USER' | 'ROOM';
  targetId: string;
  timestamp: string;
}

// Initial/default values
export const DEFAULT_VOICE_ROOM_SETTINGS: VoiceRoomSettings = {
  name: 'TGK Voice Room',
  description: 'Join the conversation!',
  accessType: 'SUBSCRIBERS_ONLY',
  maxParticipants: 50,
  subscriberOnly: true,
  requireInvite: false,
  recordSession: false,
  autoMuteOnJoin: true,
  enableTextChat: true,
  enableReactions: true,
  defaultRole: 'LISTENER',
  coHostPermissions: ['SPEAK', 'MUTE_OTHERS', 'KICK', 'MANAGE_INVITES', 'MANAGE_ROOM'],
  speakerPermissions: ['SPEAK'],
  listenerPermissions: [],
  bannedUsers: [],
  customAllowedUsers: [],
};

export const VOICE_ROOM_ROLE_PERMISSIONS: Record<VoiceRoomRole, VoiceRoomPermission[]> = {
  HOST: ['SPEAK', 'MUTE_OTHERS', 'KICK', 'BAN', 'MANAGE_INVITES', 'MANAGE_ROOM'],
  CO_HOST: ['SPEAK', 'MUTE_OTHERS', 'KICK', 'MANAGE_INVITES', 'MANAGE_ROOM'],
  SPEAKER: ['SPEAK'],
  LISTENER: [],
  SUBSCRIBER: ['SPEAK'], // Subscribers can speak by default
};

export function createVoiceRoom(
  hostId: string,
  hostName: string,
  hostAvatarUrl: string | undefined,
  settings: Partial<VoiceRoomSettings> = {}
): VoiceRoom {
  const mergedSettings = { ...DEFAULT_VOICE_ROOM_SETTINGS, ...settings };
  return {
    id: `vr-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
    hostId,
    hostName,
    hostAvatarUrl,
    state: 'IDLE',
    settings: mergedSettings,
    participants: [],
    invites: [],
    createdAt: new Date().toISOString(),
    totalParticipants: 0,
    peakParticipants: 0,
    sessionDurationSec: 0,
  };
}

export function createVoiceRoomInvite(
  roomId: string,
  roomCode: string,
  createdBy: string,
  options: {
    expiresAt?: string;
    maxUses?: number;
    role?: VoiceRoomRole;
    description?: string;
    allowedUsers?: string[];
  } = {}
): VoiceRoomInvite {
  const baseUrl = typeof window !== 'undefined' ? window.location.origin : 'https://tgkstudio.app';
  return {
    id: `vri-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    roomId,
    code: roomCode,
    fullUrl: `${baseUrl}/voice/${roomCode}`,
    createdBy,
    createdAt: new Date().toISOString(),
    expiresAt: options.expiresAt,
    maxUses: options.maxUses ?? 10,
    currentUses: 0,
    role: options.role ?? 'LISTENER',
    isRevoked: false,
    allowedUsers: options.allowedUsers,
    description: options.description,
  };
}

export function getParticipantPermissions(
  participant: VoiceRoomParticipant,
  settings: VoiceRoomSettings
): VoiceRoomPermission[] {
  const rolePerms = VOICE_ROOM_ROLE_PERMISSIONS[participant.role] ?? [];
  const customPerms = participant.permissions ?? [];
  return [...new Set([...rolePerms, ...customPerms])];
}

export function canParticipantPerform(
  participant: VoiceRoomParticipant,
  permission: VoiceRoomPermission,
  settings: VoiceRoomSettings
): boolean {
  const perms = getParticipantPermissions(participant, settings);
  return perms.includes(permission);
}

export function addParticipantToRoom(
  room: VoiceRoom,
  userId: string,
  username: string,
  avatarUrl: string | undefined,
  role: VoiceRoomRole = 'LISTENER',
  isSubscriber: boolean = false,
  isStreamer: boolean = false
): VoiceRoom {
  const existingIndex = room.participants.findIndex((p) => p.userId === userId);
  if (existingIndex !== -1) {
    const updated = [...room.participants];
    updated[existingIndex] = {
      ...updated[existingIndex],
      role,
      isSubscriber,
      isStreamer,
      lastActiveAt: new Date().toISOString(),
    };
    return { ...room, participants: updated };
  }

  const newParticipant: VoiceRoomParticipant = {
    id: `vrp-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
    userId,
    username,
    avatarUrl,
    role,
    isMuted: room.settings.autoMuteOnJoin,
    isDeafened: false,
    isStreamer,
    isSubscriber,
    joinedAt: new Date().toISOString(),
    lastActiveAt: new Date().toISOString(),
    permissions: VOICE_ROOM_ROLE_PERMISSIONS[role] ?? [],
    connectionQuality: 'EXCELLENT',
    audioLevel: 0,
  };

  const updatedParticipants = [...room.participants, newParticipant];
  const total = updatedParticipants.length;
  const peak = Math.max(room.peakParticipants, total);

  return {
    ...room,
    participants: updatedParticipants,
    totalParticipants: total,
    peakParticipants: peak,
  };
}

export function removeParticipantFromRoom(
  room: VoiceRoom,
  userId: string
): VoiceRoom {
  return {
    ...room,
    participants: room.participants.filter((p) => p.userId !== userId),
    totalParticipants: room.participants.length - 1,
  };
}

export function updateParticipantRole(
  room: VoiceRoom,
  userId: string,
  newRole: VoiceRoomRole
): VoiceRoom {
  return {
    ...room,
    participants: room.participants.map((p) =>
      p.userId === userId
        ? { ...p, role: newRole, permissions: VOICE_ROOM_ROLE_PERMISSIONS[newRole] ?? [] }
        : p
    ),
  };
}

export function muteParticipant(
  room: VoiceRoom,
  userId: string,
  muted: boolean
): VoiceRoom {
  return {
    ...room,
    participants: room.participants.map((p) =>
      p.userId === userId ? { ...p, isMuted: muted } : p
    ),
  };
}

export function banUserFromRoom(
  room: VoiceRoom,
  userId: string,
  bannedBy: string
): VoiceRoom {
  const updatedSettings = {
    ...room.settings,
    bannedUsers: [...new Set([...room.settings.bannedUsers, userId])],
  };
  return {
    ...room,
    settings: updatedSettings,
    participants: room.participants.filter((p) => p.userId !== userId),
    totalParticipants: room.totalParticipants - 1,
  };
}

export function startVoiceRoom(room: VoiceRoom): VoiceRoom {
  return {
    ...room,
    state: 'ACTIVE',
    startedAt: new Date().toISOString(),
  };
}

export function endVoiceRoom(room: VoiceRoom): VoiceRoom {
  const endedAt = new Date().toISOString();
  const startedAt = room.startedAt ?? room.createdAt;
  const duration = Math.floor((new Date(endedAt).getTime() - new Date(startedAt).getTime()) / 1000);
  return {
    ...room,
    state: 'ENDED',
    endedAt,
    sessionDurationSec: duration,
  };
}

export function formatVoiceRoomDuration(sec: number): string {
  const h = Math.floor(sec / 3600).toString().padStart(2, '0');
  const m = Math.floor((sec % 3600) / 60).toString().padStart(2, '0');
  const s = (sec % 60).toString().padStart(2, '0');
  return `${h}:${m}:${s}`;
}

export function generateInviteCode(): string {
  const chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789';
  let result = 'TGK-';
  for (let i = 0; i < 6; i++) {
    result += chars.charAt(Math.floor(Math.random() * chars.length));
  }
  return result;
}

export type VoiceRoomEventType =
  | 'PARTICIPANT_JOINED'
  | 'PARTICIPANT_LEFT'
  | 'PARTICIPANT_MUTED'
  | 'PARTICIPANT_UNMUTED'
  | 'PARTICIPANT_KICKED'
  | 'PARTICIPANT_BANNED'
  | 'ROLE_CHANGED'
  | 'ROOM_STARTED'
  | 'ROOM_ENDED'
  | 'INVITE_CREATED'
  | 'INVITE_USED'
  | 'INVITE_REVOKED'
  | 'MESSAGE_SENT'
  | 'REACTION_ADDED'
  | 'ROOM_SETTINGS_CHANGED';

export interface VoiceRoomEvent {
  id: string;
  type: VoiceRoomEventType;
  roomId: string;
  actorId: string;
  actorName: string;
  targetId?: string;
  targetName?: string;
  payload?: any;
  timestamp: string;
}
