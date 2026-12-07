import { OutputOrientation, OverlayLayer } from './studioEngine';

/**
 * TGK STUDIO — Overlay Screen Settings & Layout Engine
 * Pure deterministic logic for mobile-studio overlay screen preferences,
 * floating HUD widget configuration, Privacy Shield, 9-point anchors,
 * magnetic grid snapping, and 1-tap studio overlay layout presets.
 */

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

export type FloatingWidgetSize = 'COMPACT' | 'STANDARD' | 'LARGE';
export type StageBackdropMode = 'LIVE_FEED' | 'DARK_STUDIO' | 'GAMEPLAY_GRID' | 'CHROMA_GREEN';
export type OverlayScreenOrientationLock = 'AUTO' | 'LOCK_LANDSCAPE' | 'LOCK_PORTRAIT';
export type QuickOverlayLayoutPresetId = 'GAMING_HUD' | 'CAMERA_TALK' | 'SHORTS_VERTICAL' | 'CLEAN_MINIMAL';

export interface OverlayScreenSettings {
  orientationLock: OverlayScreenOrientationLock;
  stageBackdrop: StageBackdropMode;
  showSafeGuides: boolean;
  safeMarginPercent: 0 | 4 | 6 | 10;
  snapToGrid: boolean;
  gridStepPercent: 2 | 5 | 10;
  floatingHudEnabled: boolean;
  floatingHudSize: FloatingWidgetSize;
  floatingHudOpacity: number; // 0.3..1
  floatingHudShowChat: boolean;
  floatingHudAutoDim: boolean;
  privacyShieldActive: boolean;
  privacyShieldMessage: string;
  hideNotificationsWhileLive: boolean;
  showLiveWatermark: boolean;
  touchLockDuringLive: boolean;
}

export const OVERLAY_SCREEN_SETTINGS_STORAGE_KEY = 'tgk_studio_overlay_screen_settings_v1';

export const DEFAULT_OVERLAY_SCREEN_SETTINGS: OverlayScreenSettings = {
  orientationLock: 'AUTO',
  stageBackdrop: 'GAMEPLAY_GRID',
  showSafeGuides: true,
  safeMarginPercent: 6,
  snapToGrid: true,
  gridStepPercent: 5,
  floatingHudEnabled: true,
  floatingHudSize: 'STANDARD',
  floatingHudOpacity: 0.9,
  floatingHudShowChat: true,
  floatingHudAutoDim: true,
  privacyShieldActive: false,
  privacyShieldMessage: 'Screen Paused · Back in a moment',
  hideNotificationsWhileLive: true,
  showLiveWatermark: true,
  touchLockDuringLive: false,
};

export function sanitizeOverlayScreenSettings(
  raw: Partial<OverlayScreenSettings> | null | undefined,
): OverlayScreenSettings {
  const base = DEFAULT_OVERLAY_SCREEN_SETTINGS;
  if (!raw || typeof raw !== 'object') return { ...base };

  const safeMargin =
    raw.safeMarginPercent === 0 ||
    raw.safeMarginPercent === 4 ||
    raw.safeMarginPercent === 6 ||
    raw.safeMarginPercent === 10
      ? raw.safeMarginPercent
      : base.safeMarginPercent;

  const gridStep =
    raw.gridStepPercent === 2 || raw.gridStepPercent === 5 || raw.gridStepPercent === 10
      ? raw.gridStepPercent
      : base.gridStepPercent;

  const hudOpacity =
    typeof raw.floatingHudOpacity === 'number' && Number.isFinite(raw.floatingHudOpacity)
      ? Math.max(0.3, Math.min(1, Number(raw.floatingHudOpacity.toFixed(2))))
      : base.floatingHudOpacity;

  const msg =
    typeof raw.privacyShieldMessage === 'string' && raw.privacyShieldMessage.trim().length > 0
      ? raw.privacyShieldMessage.slice(0, 80)
      : base.privacyShieldMessage;

  return {
    orientationLock:
      raw.orientationLock === 'LOCK_LANDSCAPE' || raw.orientationLock === 'LOCK_PORTRAIT'
        ? raw.orientationLock
        : 'AUTO',
    stageBackdrop:
      raw.stageBackdrop === 'LIVE_FEED' ||
      raw.stageBackdrop === 'DARK_STUDIO' ||
      raw.stageBackdrop === 'GAMEPLAY_GRID' ||
      raw.stageBackdrop === 'CHROMA_GREEN'
        ? raw.stageBackdrop
        : base.stageBackdrop,
    showSafeGuides:
      typeof raw.showSafeGuides === 'boolean' ? raw.showSafeGuides : base.showSafeGuides,
    safeMarginPercent: safeMargin,
    snapToGrid: typeof raw.snapToGrid === 'boolean' ? raw.snapToGrid : base.snapToGrid,
    gridStepPercent: gridStep,
    floatingHudEnabled:
      typeof raw.floatingHudEnabled === 'boolean'
        ? raw.floatingHudEnabled
        : base.floatingHudEnabled,
    floatingHudSize:
      raw.floatingHudSize === 'COMPACT' || raw.floatingHudSize === 'LARGE'
        ? raw.floatingHudSize
        : 'STANDARD',
    floatingHudOpacity: hudOpacity,
    floatingHudShowChat:
      typeof raw.floatingHudShowChat === 'boolean'
        ? raw.floatingHudShowChat
        : base.floatingHudShowChat,
    floatingHudAutoDim:
      typeof raw.floatingHudAutoDim === 'boolean'
        ? raw.floatingHudAutoDim
        : base.floatingHudAutoDim,
    privacyShieldActive:
      typeof raw.privacyShieldActive === 'boolean'
        ? raw.privacyShieldActive
        : base.privacyShieldActive,
    privacyShieldMessage: msg,
    hideNotificationsWhileLive:
      typeof raw.hideNotificationsWhileLive === 'boolean'
        ? raw.hideNotificationsWhileLive
        : base.hideNotificationsWhileLive,
    showLiveWatermark:
      typeof raw.showLiveWatermark === 'boolean'
        ? raw.showLiveWatermark
        : base.showLiveWatermark,
    touchLockDuringLive:
      typeof raw.touchLockDuringLive === 'boolean'
        ? raw.touchLockDuringLive
        : base.touchLockDuringLive,
  };
}

export function loadOverlayScreenSettings(): OverlayScreenSettings {
  if (typeof window === 'undefined') return { ...DEFAULT_OVERLAY_SCREEN_SETTINGS };
  try {
    const raw = window.localStorage.getItem(OVERLAY_SCREEN_SETTINGS_STORAGE_KEY);
    if (!raw) return { ...DEFAULT_OVERLAY_SCREEN_SETTINGS };
    return sanitizeOverlayScreenSettings(JSON.parse(raw) as Partial<OverlayScreenSettings>);
  } catch {
    return { ...DEFAULT_OVERLAY_SCREEN_SETTINGS };
  }
}

export function saveOverlayScreenSettings(settings: OverlayScreenSettings): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(
      OVERLAY_SCREEN_SETTINGS_STORAGE_KEY,
      JSON.stringify(sanitizeOverlayScreenSettings(settings)),
    );
  } catch {
    /* ignore storage quota failures */
  }
}

/**
 * Snaps a raw stage coordinate (0..92%) onto either the safe-center alignment line
 * or the configured magnetic grid step.
 */
export function snapCoordinatePercent(
  value: number,
  options: { snapEnabled: boolean; stepPercent: number; maxPercent?: number },
): number {
  const max = options.maxPercent ?? 92;
  const clamped = Math.max(0, Math.min(max, value));
  if (!options.snapEnabled) return Math.round(clamped);
  const step = Math.max(1, options.stepPercent);
  const snapped = Math.round(clamped / step) * step;
  return Math.max(0, Math.min(max, snapped));
}

/**
 * Computes exact (xPercent, yPercent) for a 9-point screen anchor while respecting
 * the configured safe-zone margin and layer width/height footprint.
 */
export function computeAnchorPosition(
  anchor: OverlayAnchorPoint,
  layerWidthPercent = 32,
  layerHeightPercent = 16,
  safeMarginPercent = 4,
): { xPercent: number; yPercent: number } {
  const m = Math.max(0, Math.min(12, safeMarginPercent));
  const w = Math.max(8, Math.min(96, layerWidthPercent));
  const h = Math.max(6, Math.min(96, layerHeightPercent));

  const left = m;
  const centerX = Math.max(0, Math.min(92, Math.round((100 - w) / 2)));
  const right = Math.max(0, Math.min(92, Math.round(100 - w - m)));

  const top = m;
  const centerY = Math.max(0, Math.min(92, Math.round((100 - h) / 2)));
  const bottom = Math.max(0, Math.min(92, Math.round(100 - h - m)));

  switch (anchor) {
    case 'TOP_LEFT':
      return { xPercent: left, yPercent: top };
    case 'TOP_CENTER':
      return { xPercent: centerX, yPercent: top };
    case 'TOP_RIGHT':
      return { xPercent: right, yPercent: top };
    case 'MID_LEFT':
      return { xPercent: left, yPercent: centerY };
    case 'CENTER':
      return { xPercent: centerX, yPercent: centerY };
    case 'MID_RIGHT':
      return { xPercent: right, yPercent: centerY };
    case 'BOTTOM_LEFT':
      return { xPercent: left, yPercent: bottom };
    case 'BOTTOM_CENTER':
      return { xPercent: centerX, yPercent: bottom };
    case 'BOTTOM_RIGHT':
      return { xPercent: right, yPercent: bottom };
  }
}

export function duplicateOverlayLayer(
  overlays: ReadonlyArray<OverlayLayer>,
  sourceId: string,
  newId: string,
): OverlayLayer | null {
  const source = overlays.find((l) => l.id === sourceId);
  if (!source) return null;
  const maxZ = overlays.reduce((acc, item) => Math.max(acc, item.zIndex), -1);
  return {
    ...source,
    id: newId,
    title: `${source.title} (Copy)`,
    xPercent: Math.min(88, source.xPercent + 4),
    yPercent: Math.min(88, source.yPercent + 4),
    zIndex: maxZ + 1,
    locked: false,
  };
}

export interface QuickOverlayLayoutPreset {
  id: QuickOverlayLayoutPresetId;
  label: string;
  subtitle: string;
  orientation: OutputOrientation;
  layers: OverlayLayer[];
}

export function buildQuickOverlayLayoutPreset(
  presetId: QuickOverlayLayoutPresetId,
): QuickOverlayLayoutPreset {
  switch (presetId) {
    case 'GAMING_HUD':
      return {
        id: 'GAMING_HUD',
        label: 'Gaming HUD',
        subtitle: 'Corner brand + Live chat box + Follow ticker',
        orientation: 'LANDSCAPE_16_9',
        layers: [
          {
            id: 'ov-gaming-brand',
            title: 'TGK Gaming Bug',
            kind: 'WATERMARK',
            mediaType: 'LOGO',
            creatorSourceType: 'LOGO',
            animatedTextStyle: 'CHANNEL_BRANDING',
            content: 'TGK STUDIO',
            subtext: 'LIVE 60FPS',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 4,
            yPercent: 5,
            widthPercent: 22,
            heightPercent: 12,
            opacity: 0.94,
            scale: 1,
            rotationDeg: 0,
            transition: 'FADE',
            exitTransition: 'FADE_OUT',
            loopAnimation: 'NONE',
            zIndex: 3,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
          {
            id: 'ov-gaming-chat',
            title: 'Live Chat Widget',
            kind: 'GRAPHIC',
            mediaType: 'TEXT',
            creatorSourceType: 'WEB_WIDGET',
            content: 'Live Chat Feed',
            subtext: 'YouTube + Facebook Unified',
            assetUrl: 'https://tgkstudio.app/widgets/chat-box',
            assetFileName: null,
            visible: true,
            xPercent: 68,
            yPercent: 60,
            widthPercent: 28,
            heightPercent: 24,
            opacity: 0.9,
            scale: 1,
            rotationDeg: 0,
            transition: 'SLIDE_LEFT',
            exitTransition: 'FADE_OUT',
            loopAnimation: 'NONE',
            zIndex: 2,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
          {
            id: 'ov-gaming-social',
            title: 'Creator Tag',
            kind: 'LOWER_THIRD',
            mediaType: 'TEXT',
            creatorSourceType: 'TEXT',
            animatedTextStyle: 'SOCIAL_USERNAME',
            content: '@tgkstudio',
            subtext: 'Subscribe & Like',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 4,
            yPercent: 74,
            widthPercent: 32,
            heightPercent: 12,
            opacity: 0.95,
            scale: 1,
            rotationDeg: 0,
            transition: 'SLIDE_LEFT',
            exitTransition: 'SLIDE_RIGHT',
            loopAnimation: 'NONE',
            zIndex: 1,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
          {
            id: 'ov-gaming-ticker',
            title: 'Match Ticker',
            kind: 'TICKER',
            mediaType: 'TEXT',
            creatorSourceType: 'TEXT',
            animatedTextStyle: 'SCROLLING_TICKER',
            content: 'LIVE GAMEPLAY · Drop your squad tag in chat · Powered by TGK STUDIO 5.0',
            subtext: '',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 0,
            yPercent: 90,
            widthPercent: 100,
            heightPercent: 10,
            opacity: 0.92,
            scale: 1,
            rotationDeg: 0,
            transition: 'SLIDE_UP',
            exitTransition: 'SLIDE_DOWN',
            loopAnimation: 'SCROLL_MARQUEE',
            zIndex: 0,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
        ],
      };

    case 'CAMERA_TALK':
      return {
        id: 'CAMERA_TALK',
        label: 'Camera Talk',
        subtitle: 'Host lower third + Follow QR + Studio badge',
        orientation: 'LANDSCAPE_16_9',
        layers: [
          {
            id: 'ov-talk-brand',
            title: 'Studio Corner Bug',
            kind: 'WATERMARK',
            mediaType: 'LOGO',
            creatorSourceType: 'LOGO',
            animatedTextStyle: 'CHANNEL_BRANDING',
            content: 'TGK LIVE',
            subtext: 'CREATOR DESK',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 4,
            yPercent: 5,
            widthPercent: 22,
            heightPercent: 12,
            opacity: 0.95,
            scale: 1,
            rotationDeg: 0,
            transition: 'FADE',
            exitTransition: 'FADE_OUT',
            loopAnimation: 'NONE',
            zIndex: 2,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
          {
            id: 'ov-talk-qr',
            title: 'Channel Follow QR',
            kind: 'GRAPHIC',
            mediaType: 'IMAGE_PNG',
            creatorSourceType: 'QR_CODE',
            content: 'Scan to Follow',
            subtext: '@tgkstudio',
            qrPayload: 'https://tgkstudio.app/@tgkstudio',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 80,
            yPercent: 6,
            widthPercent: 16,
            heightPercent: 24,
            opacity: 0.96,
            scale: 1,
            rotationDeg: 0,
            transition: 'SCALE_POP',
            exitTransition: 'ZOOM_OUT',
            loopAnimation: 'NONE',
            zIndex: 1,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
          {
            id: 'ov-talk-lower',
            title: 'Host Lower Third',
            kind: 'LOWER_THIRD',
            mediaType: 'TEXT',
            creatorSourceType: 'TEXT',
            animatedTextStyle: 'LOWER_THIRD',
            content: 'TGK STUDIO Live Q&A',
            subtext: 'Ask your questions in chat',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 4,
            yPercent: 78,
            widthPercent: 46,
            heightPercent: 14,
            opacity: 0.96,
            scale: 1,
            rotationDeg: 0,
            transition: 'SLIDE_LEFT',
            exitTransition: 'FADE_OUT',
            loopAnimation: 'NONE',
            zIndex: 0,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
        ],
      };

    case 'SHORTS_VERTICAL':
      return {
        id: 'SHORTS_VERTICAL',
        label: 'Vertical 9:16',
        subtitle: 'Safe-zone layout for Mobile Live & Shorts',
        orientation: 'PORTRAIT_9_16',
        layers: [
          {
            id: 'ov-vert-brand',
            title: 'Vertical Top Badge',
            kind: 'WATERMARK',
            mediaType: 'LOGO',
            creatorSourceType: 'LOGO',
            animatedTextStyle: 'CHANNEL_BRANDING',
            content: 'TGK LIVE',
            subtext: '9:16 VERTICAL',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 6,
            yPercent: 6,
            widthPercent: 46,
            heightPercent: 10,
            opacity: 0.95,
            scale: 1,
            rotationDeg: 0,
            transition: 'FADE',
            exitTransition: 'FADE_OUT',
            loopAnimation: 'NONE',
            zIndex: 2,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
          {
            id: 'ov-vert-title',
            title: 'Vertical Topic Card',
            kind: 'LOWER_THIRD',
            mediaType: 'TEXT',
            creatorSourceType: 'TEXT',
            animatedTextStyle: 'STREAM_TITLE',
            content: 'LIVE MOBILE STREAM',
            subtext: 'Follow @tgkstudio',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 6,
            yPercent: 72,
            widthPercent: 86,
            heightPercent: 12,
            opacity: 0.95,
            scale: 1,
            rotationDeg: 0,
            transition: 'SLIDE_UP',
            exitTransition: 'FADE_OUT',
            loopAnimation: 'NONE',
            zIndex: 1,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
        ],
      };

    case 'CLEAN_MINIMAL':
    default:
      return {
        id: 'CLEAN_MINIMAL',
        label: 'Clean Minimal',
        subtitle: 'Subtle brand watermark only',
        orientation: 'LANDSCAPE_16_9',
        layers: [
          {
            id: 'ov-clean-brand',
            title: 'TGK Minimal Bug',
            kind: 'WATERMARK',
            mediaType: 'LOGO',
            creatorSourceType: 'LOGO',
            animatedTextStyle: 'CHANNEL_BRANDING',
            content: 'TGK STUDIO',
            subtext: 'LIVE',
            assetUrl: null,
            assetFileName: null,
            visible: true,
            xPercent: 4,
            yPercent: 6,
            widthPercent: 20,
            heightPercent: 10,
            opacity: 0.85,
            scale: 0.95,
            rotationDeg: 0,
            transition: 'FADE',
            exitTransition: 'FADE_OUT',
            loopAnimation: 'NONE',
            zIndex: 0,
            locked: false,
            licenseId: 'TGK-Original-Vector-1.0',
            commercialPermitted: true,
          },
        ],
      };
  }
}

export const QUICK_OVERLAY_LAYOUT_PRESETS: ReadonlyArray<{
  id: QuickOverlayLayoutPresetId;
  label: string;
  subtitle: string;
}> = [
  { id: 'GAMING_HUD', label: 'Gaming HUD', subtitle: 'Brand + Chat + Ticker' },
  { id: 'CAMERA_TALK', label: 'Camera Talk', subtitle: 'Lower Third + QR' },
  { id: 'SHORTS_VERTICAL', label: 'Vertical 9:16', subtitle: 'Mobile Shorts Safe' },
  { id: 'CLEAN_MINIMAL', label: 'Clean Minimal', subtitle: 'Watermark Only' },
];
