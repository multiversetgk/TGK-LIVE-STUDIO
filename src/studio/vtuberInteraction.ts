import { StreamDestination } from './studioEngine';

/* ──────────────────────────── VTUBER STUDIO ──────────────────────────── */

export type VtuberAvatarMode =
  | 'STATIC_2D_PNG'
  | 'PNG_TUBER_VOICE_REACTIVE'
  | 'ANIMATED_GIF'
  | 'EXPANDABLE_3D_RIG';

export type AvatarExpression =
  | 'NEUTRAL'
  | 'HAPPY'
  | 'HYPED'
  | 'SURPRISED'
  | 'FOCUSED'
  | 'SLEEPY';

export type VtuberBackgroundMode =
  | 'TRANSPARENT_OVERLAY'
  | 'SOLID_COLOR'
  | 'CHROMA_GREEN'
  | 'CHROMA_BLUE'
  | 'STUDIO_ROOM'
  | 'CUSTOM_IMAGE';

export type Avatar3DRigFormat = 'VRM_0_X' | 'VRM_1_0' | 'GLTF_2_0' | 'LIVE2D_CUBISM';

export interface AvatarTransform {
  x: number; // 0.05..0.95
  y: number; // 0.05..0.95
  scale: number; // 0.25..2.5
  rotationDeg: number; // -180..180
  flipHorizontal: boolean;
  opacity: number; // 0.1..1.0
}

export interface PngTuberRigConfig {
  idleClosedMouthUrl: string;
  talkingOpenMouthUrl: string | null;
  blinkClosedEyesUrl: string | null;
  talkingBlinkUrl: string | null;
  voiceActivationThresholdDb: number;
  bounceAmplitudePx: number;
  blinkIntervalMs: number;
}

export interface VoiceReactiveAvatarFrame {
  isSpeaking: boolean;
  mouthOpenFactor: number;
  bounceOffsetPx: number;
  scaleSquashY: number;
  headTiltDeg: number;
}

export interface Expandable3DAvatarCapability {
  adapterId: string;
  supportedFormats: Avatar3DRigFormat[];
  runtimeAvailable: boolean;
  blendshapeStandard: string;
  notice: string;
}

export interface VtuberStudioConfig {
  enabled: boolean;
  mode: VtuberAvatarMode;
  activeExpression: AvatarExpression;
  staticPngUrl: string;
  pngTuber: PngTuberRigConfig;
  gifAvatarUrl: string | null;
  gifMaxFps: number;
  expressionImageOverrides: Partial<Record<AvatarExpression, string>>;
  backgroundMode: VtuberBackgroundMode;
  backgroundColorHex: string;
  customBackgroundUrl: string | null;
  transform: AvatarTransform;
}

export const AVATAR_EXPRESSIONS: ReadonlyArray<{
  id: AvatarExpression;
  label: string;
  hotkey: string;
  mouthCurve: number;
  browOffset: number;
  accentHex: string;
}> = [
  { id: 'NEUTRAL', label: 'Neutral', hotkey: '1', mouthCurve: 0.1, browOffset: 0, accentHex: '#00E5FF' },
  { id: 'HAPPY', label: 'Happy', hotkey: '2', mouthCurve: 0.85, browOffset: -3, accentHex: '#22C55E' },
  { id: 'HYPED', label: 'Hyped', hotkey: '3', mouthCurve: 1.0, browOffset: -5, accentHex: '#F59E0B' },
  { id: 'SURPRISED', label: 'Surprised', hotkey: '4', mouthCurve: -0.2, browOffset: -7, accentHex: '#A855F7' },
  { id: 'FOCUSED', label: 'Focused', hotkey: '5', mouthCurve: -0.1, browOffset: 4, accentHex: '#3B82F6' },
  { id: 'SLEEPY', label: 'Sleepy', hotkey: '6', mouthCurve: 0.0, browOffset: 5, accentHex: '#64748B' },
];

export const AVATAR_POSITION_PRESETS: ReadonlyArray<{
  id: string;
  label: string;
  transform: Partial<AvatarTransform>;
}> = [
  { id: 'center-stage', label: 'Center Stage', transform: { x: 0.5, y: 0.58, scale: 1.0, rotationDeg: 0 } },
  { id: 'corner-pip', label: 'Bottom-Right PiP', transform: { x: 0.81, y: 0.72, scale: 0.62, rotationDeg: 0 } },
  { id: 'left-host', label: 'Left Anchor', transform: { x: 0.24, y: 0.64, scale: 0.82, rotationDeg: 0 } },
  { id: 'portrait-bust', label: 'Close-Up Bust', transform: { x: 0.5, y: 0.54, scale: 1.32, rotationDeg: 0 } },
];

export const EXPANDABLE_3D_AVATAR_BRIDGE: Expandable3DAvatarCapability = {
  adapterId: 'tgk-expandable-3d-vrm-gltf-slot',
  supportedFormats: ['VRM_0_X', 'VRM_1_0', 'GLTF_2_0', 'LIVE2D_CUBISM'],
  runtimeAvailable: false,
  blendshapeStandard: 'ARKit 52-Blendshape + VRM Expression Bindings (Avatar3DRigAdapter)',
  notice:
    'Expandable 3D Avatar Architecture is wired via Avatar3DRigAdapter and GlEsVtuberAndEffectsPipeline. Attach an optional native Filament/VRM module on Android to enable live 3D rendering without rewriting 2D PNGTuber/GIF pipelines.',
};

export function clampAvatarTransform(t: AvatarTransform): AvatarTransform {
  return {
    x: Math.max(0.05, Math.min(0.95, t.x)),
    y: Math.max(0.05, Math.min(0.95, t.y)),
    scale: Math.max(0.25, Math.min(2.5, t.scale)),
    rotationDeg: Math.max(-180, Math.min(180, t.rotationDeg)),
    flipHorizontal: Boolean(t.flipHorizontal),
    opacity: Math.max(0.1, Math.min(1.0, t.opacity)),
  };
}

export function evaluateVoiceResponsiveAvatar(params: {
  micLevelDbfs: number;
  thresholdDb: number;
  previousBouncePx: number;
  bounceAmplitudePx: number;
  isBlinking: boolean;
  expression: AvatarExpression;
}): VoiceReactiveAvatarFrame {
  const speaking = params.micLevelDbfs >= params.thresholdDb;
  const span = Math.max(6, 0 - params.thresholdDb);
  const energy = speaking
    ? Math.max(0, Math.min(1, (params.micLevelDbfs - params.thresholdDb) / span))
    : 0;

  const amp = Math.max(0, Math.min(36, params.bounceAmplitudePx));
  const targetBounce = speaking ? amp * (0.4 + 0.6 * energy) : 0;
  const smoothedBounce = params.previousBouncePx + (targetBounce - params.previousBouncePx) * 0.42;
  const mouthOpenFactor = speaking ? Math.max(0, Math.min(1, 0.25 + 0.75 * energy)) : 0;
  const scaleSquashY = speaking ? 1 + energy * 0.045 : 1;

  const exprTiltMap: Record<AvatarExpression, number> = {
    NEUTRAL: 0,
    HAPPY: 3.0,
    HYPED: -4.5,
    SURPRISED: 1.5,
    FOCUSED: -1.5,
    SLEEPY: 5.0,
  };
  const tilt =
    exprTiltMap[params.expression] + (speaking && !params.isBlinking ? energy * 2.5 : 0);

  return {
    isSpeaking: speaking,
    mouthOpenFactor,
    bounceOffsetPx: Math.abs(smoothedBounce),
    scaleSquashY,
    headTiltDeg: Math.max(-15, Math.min(15, tilt)),
  };
}

export function validateAvatarUpload(
  fileName: string,
  mimeType: string,
  sizeBytes: number,
  expectedKind: 'PNG_AVATAR' | 'GIF_AVATAR' | 'CUSTOM_BACKGROUND',
): { valid: boolean; error: string | null } {
  const lower = fileName.toLowerCase();
  if (sizeBytes <= 0) {
    return { valid: false, error: 'Selected file is empty.' };
  }
  if (expectedKind === 'GIF_AVATAR') {
    const isGif = mimeType === 'image/gif' || lower.endsWith('.gif');
    if (!isGif) {
      return { valid: false, error: 'GIF avatar slot requires an animated .gif image.' };
    }
    if (sizeBytes > 15 * 1024 * 1024) {
      return {
        valid: false,
        error: 'Animated GIF exceeds 15 MB memory-optimizer ceiling for mobile GPU textures.',
      };
    }
    return { valid: true, error: null };
  }
  const allowedMimes =
    expectedKind === 'PNG_AVATAR'
      ? ['image/png', 'image/webp']
      : ['image/png', 'image/jpeg', 'image/webp'];
  const allowedExt =
    expectedKind === 'PNG_AVATAR' ? ['.png', '.webp'] : ['.png', '.jpg', '.jpeg', '.webp'];
  const okType =
    allowedMimes.includes(mimeType) || allowedExt.some((ext) => lower.endsWith(ext));
  if (!okType) {
    return {
      valid: false,
      error:
        expectedKind === 'PNG_AVATAR'
          ? '2D / PNGTuber avatar requires transparent PNG or WebP.'
          : 'Background image must be PNG, JPEG, or WebP.',
    };
  }
  if (sizeBytes > 10 * 1024 * 1024) {
    return { valid: false, error: 'Image asset exceeds 10 MB limit.' };
  }
  return { valid: true, error: null };
}

/* ─────────────────────────── UNIFIED LIVE CHAT ─────────────────────────── */

export type ChatPlatformSource = 'YOUTUBE' | 'FACEBOOK_LIVE';
export type ChatModerationAction =
  | 'DELETE_MESSAGE'
  | 'TIMEOUT_USER_300S'
  | 'BAN_USER'
  | 'HIDE_COMMENT';

export type ChatFontFamily =
  | 'Plus Jakarta Sans'
  | 'Outfit'
  | 'DM Sans'
  | 'JetBrains Mono'
  | 'Bricolage Grotesque';

export interface UnifiedChatMessage {
  id: string;
  platform: ChatPlatformSource;
  accountLabel: string;
  authorName: string;
  authorId: string;
  text: string;
  publishedAtIso: string;
  isModerator: boolean;
  isSupporter: boolean;
  isHighlighted: boolean;
}

export interface ChatOverlayStyleConfig {
  enabled: boolean;
  messageOpacity: number; // 0.2..1.0
  fontFamily: ChatFontFamily;
  fontSizePx: number; // 11..24
  textColorHex: string;
  authorAccentHex: string;
  backgroundColorHex: string;
  highlightBorderHex: string;
  maxVisibleMessages: number; // 2..10
  showPlatformBadges: boolean;
  alignRight: boolean;
}

export const DEFAULT_CHAT_OVERLAY_STYLE: ChatOverlayStyleConfig = {
  enabled: true,
  messageOpacity: 0.88,
  fontFamily: 'Plus Jakarta Sans',
  fontSizePx: 14,
  textColorHex: '#F8FAFC',
  authorAccentHex: '#00E5FF',
  backgroundColorHex: '#0B0E14',
  highlightBorderHex: '#8B5CF6',
  maxVisibleMessages: 6,
  showPlatformBadges: true,
  alignRight: false,
};

export function clampChatOverlayStyle(style: ChatOverlayStyleConfig): ChatOverlayStyleConfig {
  return {
    ...style,
    messageOpacity: Math.max(0.2, Math.min(1.0, style.messageOpacity)),
    fontSizePx: Math.max(11, Math.min(24, Math.round(style.fontSizePx))),
    maxVisibleMessages: Math.max(2, Math.min(10, Math.round(style.maxVisibleMessages))),
  };
}

export interface PlatformChatReadiness {
  platform: ChatPlatformSource;
  title: string;
  configuredAccounts: number;
  connected: boolean;
  statusLabel: string;
  apiEndpointSummary: string;
  supportedModeration: ChatModerationAction[];
  policyNote: string;
}

export function buildPlatformChatReadiness(
  destinations: StreamDestination[],
): PlatformChatReadiness[] {
  const ytCount = destinations.filter((d) => d.platform === 'YOUTUBE').length;
  const fbCount = destinations.filter((d) => d.platform === 'FACEBOOK_LIVE').length;
  return [
    {
      platform: 'YOUTUBE',
      title: 'YouTube Live Chat API v3',
      configuredAccounts: ytCount,
      connected: false,
      statusLabel: ytCount > 0 ? 'Awaiting Active liveChatId' : 'No Channel Linked',
      apiEndpointSummary: 'liveChatMessages.list · liveChatMessages.delete · liveChatBans.insert',
      supportedModeration: ['DELETE_MESSAGE', 'TIMEOUT_USER_300S', 'BAN_USER'],
      policyNote:
        'Connects automatically on Android via OAuth 2.0 PKCE once a YouTube Live broadcast is bound. Zero simulated messages.',
    },
    {
      platform: 'FACEBOOK_LIVE',
      title: 'Meta Graph Live Comments API',
      configuredAccounts: fbCount,
      connected: false,
      statusLabel: fbCount > 0 ? 'App Review & Live Video Required' : 'No Page Linked',
      apiEndpointSummary: 'GET /{live-video-id}/comments · POST /{comment-id} (is_hidden)',
      supportedModeration: ['HIDE_COMMENT', 'DELETE_MESSAGE'],
      policyNote:
        'Requires Meta App Review (`pages_read_engagement`, `pages_manage_engagement`) and an active Page Live Video ID.',
    },
  ];
}

export function validateChatModerationAction(params: {
  platform: ChatPlatformSource;
  connected: boolean;
  action: ChatModerationAction;
}): { allowed: boolean; reason: string } {
  if (!params.connected) {
    return {
      allowed: false,
      reason: `Cannot execute ${params.action}: ${params.platform} live chat session is not connected to an authorized broadcast.`,
    };
  }
  const youtubeSupported: ChatModerationAction[] = [
    'DELETE_MESSAGE',
    'TIMEOUT_USER_300S',
    'BAN_USER',
  ];
  const facebookSupported: ChatModerationAction[] = ['HIDE_COMMENT', 'DELETE_MESSAGE'];
  const allowedList = params.platform === 'YOUTUBE' ? youtubeSupported : facebookSupported;
  if (!allowedList.includes(params.action)) {
    return {
      allowed: false,
      reason: `${params.action} is not exposed by the official ${params.platform} API.`,
    };
  }
  return { allowed: true, reason: 'Permitted by official platform moderation API.' };
}

/* ─────────────────────────── LIVE EFFECTS STUDIO ─────────────────────────── */

export type CameraFilterPresetId =
  | 'NONE'
  | 'CINEMATIC_TEAL_ORANGE'
  | 'CYBER_NEON'
  | 'NOIR_MONOCHROME'
  | 'WARM_STUDIO'
  | 'VIVID_GAMING'
  | 'SOFT_PORTRAIT';

export type BackgroundEffectId =
  | 'NONE'
  | 'STUDIO_BLUR'
  | 'BOKEH_DEPTH'
  | 'CHROMA_GREEN_KEY'
  | 'CUSTOM_IMAGE_REPLACE'
  | 'TGK_GRID_STAGE';

export type AnimatedReactionId =
  | 'HYPE_BURST'
  | 'GG_WAVE'
  | 'APPLAUSE_SPARKS'
  | 'SHIELD_PULSE'
  | 'STAR_SHOWER';

export type CustomTgkEffectId =
  | 'TGK_HOLO_SCANLINE'
  | 'TGK_CHROMA_EDGE'
  | 'TGK_BROADCAST_FRAME'
  | 'TGK_AUDIO_REACTIVE_RING';

export type AnimatedTextTemplateId =
  | 'HYPE_BANNER'
  | 'BREAKING_NEWS_TICKER'
  | 'GOAL_PROGRESS_CARD'
  | 'CREATOR_LOWER_THIRD'
  | 'COUNTDOWN_SLATE'
  | 'SHOUTOUT_POPUP';

export interface AnimatedStickerItem {
  id: string;
  key: 'tgk_bolt' | 'victory_crown' | 'on_air_pulse' | 'gg_spark' | 'sub_badge' | 'eq_wave';
  label: string;
  x: number;
  y: number;
  scale: number;
  active: boolean;
}

export interface AnimatedTextTemplateConfig {
  templateId: AnimatedTextTemplateId;
  headline: string;
  subtext: string;
  accentHex: string;
  visible: boolean;
}

export interface LiveEffectsConfig {
  cameraFilter: CameraFilterPresetId;
  cameraFilterIntensity: number; // 0..1
  backgroundEffect: BackgroundEffectId;
  stickers: AnimatedStickerItem[];
  activeCustomTgkEffects: CustomTgkEffectId[];
  textTemplate: AnimatedTextTemplateConfig;
}

export const CAMERA_FILTERS: ReadonlyArray<{ id: CameraFilterPresetId; label: string }> = [
  { id: 'NONE', label: 'Natural (Off)' },
  { id: 'CINEMATIC_TEAL_ORANGE', label: 'Cinematic Teal' },
  { id: 'CYBER_NEON', label: 'TGK Cyber Neon' },
  { id: 'NOIR_MONOCHROME', label: 'Broadcast Noir' },
  { id: 'WARM_STUDIO', label: 'Warm Key Light' },
  { id: 'VIVID_GAMING', label: 'Vivid Esports' },
  { id: 'SOFT_PORTRAIT', label: 'Soft Portrait' },
];

export const BACKGROUND_EFFECTS: ReadonlyArray<{
  id: BackgroundEffectId;
  label: string;
  engineNote: string;
}> = [
  { id: 'NONE', label: 'Original', engineNote: 'Direct passthrough' },
  { id: 'STUDIO_BLUR', label: 'Studio Blur', engineNote: 'GLES Gaussian / ML Kit Segmentation' },
  { id: 'BOKEH_DEPTH', label: 'Bokeh Depth', engineNote: 'Shallow aperture background bokeh' },
  { id: 'CHROMA_GREEN_KEY', label: 'Chroma Key', engineNote: 'HSV green-screen alpha shader' },
  { id: 'CUSTOM_IMAGE_REPLACE', label: 'Studio Room', engineNote: 'Custom backdrop replacement' },
  { id: 'TGK_GRID_STAGE', label: 'TGK Grid Stage', engineNote: 'Procedural perspective horizon stage' },
];

export const CUSTOM_TGK_EFFECTS: ReadonlyArray<{
  id: CustomTgkEffectId;
  label: string;
  description: string;
}> = [
  { id: 'TGK_HOLO_SCANLINE', label: 'TGK Holo Scanline', description: 'Subtle horizontal broadcast scanlines' },
  { id: 'TGK_CHROMA_EDGE', label: 'TGK Chroma Edge', description: 'Cyan/cobalt chromatic rim frame' },
  { id: 'TGK_BROADCAST_FRAME', label: 'TGK Live Frame', description: 'Precision corner reticles & studio safe guides' },
  { id: 'TGK_AUDIO_REACTIVE_RING', label: 'Audio-Reactive Halo', description: 'Dynamic ring scaled live by mic dBFS' },
];

export const ANIMATED_REACTIONS: ReadonlyArray<{
  id: AnimatedReactionId;
  label: string;
  colorHex: string;
}> = [
  { id: 'HYPE_BURST', label: 'Hype Burst', colorHex: '#00E5FF' },
  { id: 'GG_WAVE', label: 'GG Wave', colorHex: '#22C55E' },
  { id: 'APPLAUSE_SPARKS', label: 'Applause Sparks', colorHex: '#F59E0B' },
  { id: 'SHIELD_PULSE', label: 'TGK Shield Pulse', colorHex: '#3B82F6' },
  { id: 'STAR_SHOWER', label: 'Star Shower', colorHex: '#A855F7' },
];

export const ANIMATED_TEXT_TEMPLATES: ReadonlyArray<{
  id: AnimatedTextTemplateId;
  label: string;
  defaultHeadline: string;
  defaultSubtext: string;
}> = [
  {
    id: 'CREATOR_LOWER_THIRD',
    label: 'Creator Lower Third',
    defaultHeadline: 'TGK STUDIO LIVE',
    defaultSubtext: 'Pro Multi-Platform Broadcast · 1080p60',
  },
  {
    id: 'HYPE_BANNER',
    label: 'Hype Stream Banner',
    defaultHeadline: 'MAIN EVENT STARTING NOW',
    defaultSubtext: 'YouTube & Facebook Live Dual Format',
  },
  {
    id: 'BREAKING_NEWS_TICKER',
    label: 'Live News Ticker',
    defaultHeadline: 'LIVE BROADCAST UPDATE',
    defaultSubtext: 'Custom RTMP · Low-Latency Hardware Encoder Active · Subscribe & Follow',
  },
  {
    id: 'GOAL_PROGRESS_CARD',
    label: 'Stream Goal Card',
    defaultHeadline: 'SESSION MILESTONE TRACKER',
    defaultSubtext: 'Verified platform stats sync automatically when live',
  },
  {
    id: 'COUNTDOWN_SLATE',
    label: 'Countdown Slate',
    defaultHeadline: 'BROADCAST BEGINS SHORTLY',
    defaultSubtext: 'Audio & Scene Checks Complete · Stand By',
  },
  {
    id: 'SHOUTOUT_POPUP',
    label: 'Creator Shoutout',
    defaultHeadline: 'FEATURED CREATOR SPOTLIGHT',
    defaultSubtext: 'TGK Studio Collaborative Stream',
  },
];

export const INITIAL_LIVE_EFFECTS: LiveEffectsConfig = {
  cameraFilter: 'NONE',
  cameraFilterIntensity: 0.75,
  backgroundEffect: 'NONE',
  stickers: [
    { id: 'stk-bolt', key: 'tgk_bolt', label: 'TGK Neon Bolt', x: 0.85, y: 0.2, scale: 1.0, active: false },
    { id: 'stk-crown', key: 'victory_crown', label: 'Victory Crown', x: 0.5, y: 0.14, scale: 1.0, active: false },
    { id: 'stk-onair', key: 'on_air_pulse', label: 'On-Air Pulse', x: 0.14, y: 0.14, scale: 0.95, active: false },
    { id: 'stk-gg', key: 'gg_spark', label: 'GG Spark', x: 0.84, y: 0.78, scale: 1.0, active: false },
    { id: 'stk-eq', key: 'eq_wave', label: 'Audio EQ Bars', x: 0.16, y: 0.8, scale: 1.0, active: false },
  ],
  activeCustomTgkEffects: ['TGK_BROADCAST_FRAME'],
  textTemplate: {
    templateId: 'CREATOR_LOWER_THIRD',
    headline: 'TGK STUDIO LIVE',
    subtext: 'Interactive VTuber & Multi-Platform Broadcast',
    accentHex: '#00E5FF',
    visible: false,
  },
};

export function resolveCanvasFilterCss(preset: CameraFilterPresetId, intensity: number): string {
  const t = Math.max(0, Math.min(1, intensity));
  if (preset === 'NONE' || t <= 0.01) return 'none';
  switch (preset) {
    case 'CINEMATIC_TEAL_ORANGE':
      return `contrast(${(1 + 0.18 * t).toFixed(2)}) saturate(${(1 + 0.2 * t).toFixed(2)}) hue-rotate(${(-8 * t).toFixed(1)}deg)`;
    case 'CYBER_NEON':
      return `contrast(${(1 + 0.24 * t).toFixed(2)}) saturate(${(1 + 0.45 * t).toFixed(2)}) hue-rotate(${(14 * t).toFixed(1)}deg)`;
    case 'NOIR_MONOCHROME':
      return `grayscale(${t.toFixed(2)}) contrast(${(1 + 0.3 * t).toFixed(2)})`;
    case 'WARM_STUDIO':
      return `sepia(${(0.28 * t).toFixed(2)}) saturate(${(1 + 0.18 * t).toFixed(2)}) brightness(${(1 + 0.05 * t).toFixed(2)})`;
    case 'VIVID_GAMING':
      return `contrast(${(1 + 0.2 * t).toFixed(2)}) saturate(${(1 + 0.55 * t).toFixed(2)})`;
    case 'SOFT_PORTRAIT':
      return `brightness(${(1 + 0.07 * t).toFixed(2)}) contrast(${(1 - 0.08 * t).toFixed(2)}) saturate(${(1 + 0.1 * t).toFixed(2)})`;
  }
}

export interface ReactionParticle {
  id: number;
  x: number;
  y: number;
  vx: number;
  vy: number;
  size: number;
  color: string;
  life: number;
  maxLife: number;
  glyph: string;
}

export function createReactionParticles(
  type: AnimatedReactionId,
  width: number,
  height: number,
  seed = 1,
): ReactionParticle[] {
  const meta = ANIMATED_REACTIONS.find((r) => r.id === type) ?? ANIMATED_REACTIONS[0];
  const glyphMap: Record<AnimatedReactionId, string> = {
    HYPE_BURST: '⚡',
    GG_WAVE: 'GG',
    APPLAUSE_SPARKS: '✦',
    SHIELD_PULSE: '◆',
    STAR_SHOWER: '★',
  };
  const particles: ReactionParticle[] = [];
  let s = Math.max(1, Math.floor(seed));
  const nextRand = () => {
    s = (s * 1664525 + 1013904223) % 4294967296;
    return s / 4294967296;
  };
  for (let i = 0; i < 18; i++) {
    particles.push({
      id: i,
      x: width * (0.15 + nextRand() * 0.7),
      y: height * (0.68 + nextRand() * 0.25),
      vx: (nextRand() - 0.5) * 2.2,
      vy: -(2.4 + nextRand() * 3.2),
      size: 14 + nextRand() * 14,
      color: meta.colorHex,
      life: 0,
      maxLife: 55 + Math.floor(nextRand() * 35),
      glyph: glyphMap[type],
    });
  }
  return particles;
}
